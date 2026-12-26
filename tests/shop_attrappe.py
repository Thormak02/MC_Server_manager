"""Attrappen fuer die Shop-Proben: das Schema der Spielerseite, die Plugin-Tabellen der
Freischaltungen und Goldbuchungen und eine Konsole, die wie das Plugin antwortet.

DAS SCHEMA DER SEITE ALS SQLITE IM SPEICHER, mit den Spalten aus dem Vertrag (Abschnitt
3) und denselben NOT-NULL-Regeln wie spielerseite/schema.py. Die Saetze des Managers
LAUFEN wirklich - ein bedingtes UPDATE mit falscher Zeilenzahl faellt hier auf.

DIE KONSOLE schreibt wie das Plugin: Eine Freischaltung legt ihren Beleg in
``freischaltungen`` an, ein zweites Mal mit derselben Nummer nicht, und bucht bei Gold
danach die Gutschrift in ``goldbuchungen`` (``bucht = False``: Beleg ohne Gold). Was
gesendet wurde, steht in ``gesendet`` - VOR der Wirkung mitgeschrieben. Ob der Prozess
laeuft (``process_service.is_running``), sagt ``laeuft``.
"""
from __future__ import annotations

import base64
import hashlib
import json
import sqlite3
from datetime import datetime, timedelta, timezone

from sqlalchemy import create_engine
from sqlalchemy.pool import StaticPool

SCHEMA_SEITE = (
    "CREATE TABLE shop_einstellungen (schluessel TEXT NOT NULL PRIMARY KEY,"
    " offen INTEGER NOT NULL, paypal_link TEXT NOT NULL, qr_png BLOB NULL,"
    " qr_geaendert_am TEXT NULL, bearbeitungszeit TEXT NOT NULL,"
    " monatskosten_cent INTEGER NOT NULL, max_offene INTEGER NOT NULL,"
    " kaffee_min_cent INTEGER NOT NULL, kaffee_max_cent INTEGER NOT NULL,"
    " fassung TEXT NOT NULL, postfach_bereit INTEGER NOT NULL,"
    " betreiber_name TEXT NOT NULL, betreiber_anschrift TEXT NOT NULL,"
    " betreiber_mail TEXT NOT NULL, betreiber_telefon TEXT NOT NULL,"
    " geaendert_am TEXT NOT NULL)",
    "CREATE TABLE shop_sortiment (artikel TEXT NOT NULL PRIMARY KEY, art TEXT NOT NULL,"
    " name TEXT NOT NULL, inhalt TEXT NOT NULL, preis_cent INTEGER NOT NULL,"
    " goldmark INTEGER NOT NULL, tage INTEGER NOT NULL, stufe TEXT NOT NULL,"
    " rechte TEXT NOT NULL, verschenkbar INTEGER NOT NULL, aktiv INTEGER NOT NULL,"
    " reihenfolge INTEGER NOT NULL, geaendert_am TEXT NOT NULL)",
    "CREATE TABLE bestellungen (nummer TEXT NOT NULL PRIMARY KEY, spieler TEXT NOT NULL,"
    " empfaenger TEXT NOT NULL, empfaenger_name TEXT NOT NULL, artikel TEXT NOT NULL,"
    " art TEXT NOT NULL, name TEXT NOT NULL, inhalt TEXT NOT NULL,"
    " preis_cent INTEGER NOT NULL, goldmark INTEGER NOT NULL, tage INTEGER NOT NULL,"
    " stufe TEXT NOT NULL, rechte TEXT NOT NULL, mail TEXT NOT NULL, fassung TEXT NOT NULL,"
    " zustimmung_beginn INTEGER NOT NULL, zustimmung_erloeschen INTEGER NOT NULL,"
    " zustimmung_alter INTEGER NOT NULL, angelegt_am TEXT NOT NULL)",
    "CREATE TABLE bestellstand (nummer TEXT NOT NULL PRIMARY KEY, zustand TEXT NOT NULL,"
    " bezahlt_am TEXT NULL, freigeschaltet_am TEXT NULL, geaendert_am TEXT NOT NULL)",
    "CREATE TABLE mitglieder_spiegel (spieler TEXT NOT NULL PRIMARY KEY,"
    " stufe TEXT NOT NULL, bis TEXT NOT NULL)",
    "CREATE TABLE vertragserklaerungen (nummer TEXT NOT NULL, art TEXT NOT NULL,"
    " weise TEXT NOT NULL, grund TEXT NOT NULL, zum TEXT NOT NULL, name TEXT NOT NULL,"
    " mail TEXT NOT NULL, eingegangen_am TEXT NOT NULL, PRIMARY KEY (nummer, art))",
    "CREATE TABLE impressum (schluessel TEXT NOT NULL PRIMARY KEY, inhalt TEXT NOT NULL,"
    " geaendert_am TEXT NOT NULL)",
    "CREATE TABLE entbannungsantraege (nummer TEXT NOT NULL PRIMARY KEY,"
    " spieler TEXT NOT NULL, name TEXT NOT NULL, strafe INTEGER NOT NULL,"
    " text TEXT NOT NULL, eingegangen_am TEXT NOT NULL)",
    "CREATE TABLE entbannungsstand (nummer TEXT NOT NULL PRIMARY KEY, zustand TEXT NOT NULL,"
    " antwort TEXT NOT NULL, bearbeiter TEXT NOT NULL, geaendert_am TEXT NOT NULL)",
    # Spieler-Auskunft, Schritte 12-14 (docs/entwurf_ki_assistent.md 10.1).
    "CREATE TABLE ki_fragen (nummer TEXT NOT NULL PRIMARY KEY, spieler TEXT NOT NULL,"
    " text TEXT NOT NULL, gestellt_am TEXT NOT NULL)",
    "CREATE TABLE ki_antworten (nummer TEXT NOT NULL PRIMARY KEY, zustand TEXT NOT NULL,"
    " antwort TEXT NOT NULL, seiten TEXT NOT NULL, beantwortet_am TEXT NOT NULL)",
    "CREATE TABLE ki_einstellungen (schluessel TEXT NOT NULL PRIMARY KEY,"
    " wert TEXT NOT NULL, geaendert_am TEXT NOT NULL)",
    "CREATE TABLE webkonten (konto TEXT NOT NULL PRIMARY KEY, mail TEXT NOT NULL UNIQUE,"
    " spieler TEXT NULL UNIQUE, angelegt_am DATETIME NOT NULL, verknuepft_am DATETIME NULL)",
    "CREATE TABLE mail_auftraege (auftrag TEXT NOT NULL PRIMARY KEY, art TEXT NOT NULL,"
    " mail TEXT NOT NULL, code TEXT NOT NULL, angelegt_am DATETIME NOT NULL,"
    " gueltig_bis DATETIME NOT NULL)",
    "CREATE TABLE mail_stand (auftrag TEXT NOT NULL PRIMARY KEY, zustand TEXT NOT NULL,"
    " versuche INTEGER NOT NULL, wieder_am DATETIME NULL, geaendert_am DATETIME NOT NULL)",
    "CREATE TABLE bestell_angaben (nummer TEXT NOT NULL PRIMARY KEY, konto TEXT NOT NULL,"
    " geschenk INTEGER NOT NULL, fuer TEXT NOT NULL, von TEXT NOT NULL,"
    " von_gast INTEGER NOT NULL, gruss TEXT NOT NULL, angelegt_am DATETIME NOT NULL)",
    "CREATE TABLE zahlwuensche (nummer TEXT NOT NULL PRIMARY KEY, vorgang TEXT NOT NULL UNIQUE,"
    " rueckweg TEXT NOT NULL, angefragt_am DATETIME NOT NULL, rueckkehr_am DATETIME NULL)",
    "CREATE TABLE zahlungen (nummer TEXT NOT NULL PRIMARY KEY, zustand TEXT NOT NULL,"
    " link TEXT NOT NULL, wunsch_am DATETIME NOT NULL, geaendert_am DATETIME NOT NULL)",
    "CREATE TABLE zahlweg (schluessel TEXT NOT NULL PRIMARY KEY, an INTEGER NOT NULL,"
    " geaendert_am DATETIME NOT NULL)",
)

SCHEMA_PLUGIN = (
    "CREATE TABLE freischaltungen (bestellung TEXT NOT NULL PRIMARY KEY,"
    " art TEXT NOT NULL, spieler TEXT NULL, code_hash TEXT NULL,"
    " goldmark INTEGER NOT NULL, am TEXT NOT NULL)",
    "CREATE TABLE goldbuchungen (id INTEGER NOT NULL PRIMARY KEY, spieler TEXT NOT NULL,"
    " zeitpunkt TEXT NOT NULL, grund TEXT NOT NULL, betrag INTEGER NOT NULL,"
    " stand_nachher INTEGER NOT NULL)",
    # Wie Datenbank.java Schritt 87/88 [Teil 8 M1]: der Beleg je (beleg, knoten) und das
    # Recht je (spieler, knoten) mit GENAU dem gesendeten Ende.
    "CREATE TABLE mitgliedsbelege (beleg TEXT NOT NULL, knoten TEXT NOT NULL,"
    " spieler TEXT NOT NULL, bis TEXT NOT NULL, am TEXT NOT NULL,"
    " PRIMARY KEY (beleg, knoten))",
    "CREATE TABLE mitgliedsrechte (spieler TEXT NOT NULL, knoten TEXT NOT NULL,"
    " bis TEXT NOT NULL, beleg TEXT NOT NULL, geaendert_am TEXT NOT NULL,"
    " PRIMARY KEY (spieler, knoten))",
    "CREATE TABLE geschenk_gruesse (bestellung TEXT NOT NULL PRIMARY KEY, spieler TEXT NOT NULL,"
    " geschenk INTEGER NOT NULL, was TEXT NOT NULL, von TEXT NOT NULL, gast INTEGER NOT NULL,"
    " gruss TEXT NOT NULL, am TEXT NOT NULL, gelesen TEXT NULL)",
)

# Kennungen der Proben - erfunden, Version 4.
KAEUFER = "aaaaaaaa-1111-4111-8111-111111111111"
BESCHENKT = "bbbbbbbb-2222-4222-8222-222222222222"

# Die Rechte zweier Mitgliedschaften, wie die Seite sie in bestellungen.rechte kopiert.
# Hier ausgeschrieben und nicht aus der Werksvorgabe gelesen: Eine Probe haengt nicht an
# der Vorgabe.
RECHTE_FOERDERER = ("freimarken.extra.parzellen.2 freimarken.extra.gruppe.1"
                    " freimarken.welt.vogtei")
RECHTE_STIFTER = ("freimarken.extra.parzellen.4 freimarken.extra.gruppe.2"
                  " freimarken.welt.vogtei")


def mailadresse(name: str) -> str:
    """Eine Probenadresse aus Teilen - eine fertige Adresse steht nie im Quelltext."""
    return name + chr(64) + "beispiel.invalid"


def zeit_text(wann: datetime | None = None) -> str:
    zeit = wann or datetime.now(timezone.utc)
    return zeit.astimezone(timezone.utc).replace(tzinfo=None).isoformat(" ")


def baue_seite(monkeypatch):
    """Die Attrappe des Seitenschemas - ``sdb._engine_holen`` zeigt danach auf sie."""
    from app.services import spielerseite_db_service as sdb

    # Zeiten gehen als Text hinein, wie bei MariaDB als naive UTC-Zeit. Der eingebaute
    # Wandler von sqlite3 ist seit 3.12 abgekuendigt; dieser hier tut dasselbe.
    monkeypatch.setitem(sqlite3.adapters, (datetime, sqlite3.PrepareProtocol),
                        lambda d: d.isoformat(" "))
    engine = create_engine("sqlite://", poolclass=StaticPool,
                           connect_args={"check_same_thread": False})
    with engine.begin() as verbindung:
        for satz in SCHEMA_SEITE:
            verbindung.exec_driver_sql(satz)
    monkeypatch.setattr(sdb, "_engine_holen", lambda: (engine, None))
    return engine


def gib_frei(monkeypatch, recht, *fassungen: str):
    """Die Tafel ``freigaben.json`` der Proben - mit dem SHA-256 jeder Datei, wie sie JETZT
    im Ordner der Fassung liegt; ``shop_service.PFAD_FREIGABEN`` zeigt danach auf sie.
    Wer eine Datei danach aendert, ruft das noch einmal - sonst gilt die Fassung nicht mehr,
    genau wie auf der Seite. Gerechnet mit hashlib, nicht ueber den Dienst."""
    from app.services import shop_service

    tafel = {fassung: {datei.name: hashlib.sha256(datei.read_bytes()).hexdigest()
                       for datei in sorted((recht / fassung).iterdir()) if datei.is_file()}
             for fassung in fassungen}
    pfad = recht / "freigaben.json"
    pfad.write_text(json.dumps({"fassungen": tafel}), encoding="utf-8", newline=chr(10))
    monkeypatch.setattr(shop_service, "PFAD_FREIGABEN", pfad)
    return pfad


def zeilen(engine, sql: str, werte: dict | None = None) -> list[dict]:
    with engine.connect() as verbindung:
        ergebnis = verbindung.exec_driver_sql(sql, werte or {})
        spalten = list(ergebnis.keys())
        return [dict(zip(spalten, z)) for z in ergebnis.fetchall()]


def lege_bestellung(engine, nummer: str, *, art: str = "goldmark", preis: int = 500,
                    goldmark: int = 25, tage: int = 0, stufe: str = "", rechte: str = "",
                    artikel: str = "gold_5", empfaenger: str = BESCHENKT,
                    empfaenger_name: str = "Bertha", mail: str | None = None,
                    fassung: str = "2026-12-01", spieler: str = KAEUFER) -> None:
    """Eine Bestellung, wie die Seite sie anlegt - an der Seite vorbei eingetragen."""
    with engine.begin() as verbindung:
        verbindung.exec_driver_sql(
            "INSERT INTO bestellungen VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?,"
            " ?, ?, ?, ?)",
            (nummer, spieler, empfaenger, empfaenger_name, artikel, art,
             "Artikel " + artikel, "Inhalt von " + artikel, preis, goldmark, tage, stufe,
             rechte, mail or mailadresse("kaeufer"), fassung, 1, 1, 1, zeit_text()))


def lege_angaben(engine, nummer: str, *, konto: str = "k" * 32, geschenk: int = 1,
                 fuer: str = "", von: str = "", von_gast: int = 0, gruss: str = "") -> None:
    """Die Zeile in bestell_angaben, die die Seite VOR der Bestellung schreibt."""
    with engine.begin() as verbindung:
        verbindung.exec_driver_sql(
            "INSERT INTO bestell_angaben VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            (nummer, konto, geschenk, fuer, von, von_gast, gruss, zeit_text()))


def lege_artikel(engine, artikel: str, *, art: str, rechte: str = "", preis: int = 500,
                 goldmark: int = 0, tage: int = 0, stufe: str = "") -> None:
    with engine.begin() as verbindung:
        verbindung.exec_driver_sql(
            "INSERT INTO shop_sortiment VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 1, 1, 10, ?)",
            (artikel, art, "Artikel " + artikel, "Inhalt", preis, goldmark, tage, stufe,
             rechte, zeit_text()))


class Plugin:
    """Die Plugin-Tabelle freischaltungen und eine Konsole, die wie das Plugin handelt."""

    def __init__(self, monkeypatch):
        from app.services import freimarken_db_service as fdb
        from app.services import process_service

        self.db = sqlite3.connect(":memory:", check_same_thread=False)
        for satz in SCHEMA_PLUGIN:
            self.db.execute(satz)
        self.laeuft = True
        self.schreibt = True
        self.bucht = True
        self.gesendet: list[dict] = []
        self.reihe: list[tuple[str, str]] | None = None
        # Die Nachrichten an die Empfaenger, getrennt von den Freischaltungen.
        self.geschenke: list[dict] = []

        def frage(server, sql, werte=None, *, grenze=500):
            # Derselbe Riegel wie das Original - eine Schreibprobe faellt hier auf.
            assert sql.strip().lower().startswith("select"), sql
            zeiger = self.db.execute(sql.strip(), werte or {})
            spalten = [b[0] for b in zeiger.description]
            return [dict(zip(spalten, z)) for z in zeiger.fetchmany(grenze)]

        def sende(db, server, befehl, user_id, *, system_fallback=True, leise=""):
            if befehl.startswith("freimarken geschenk "):
                return self.nimm_geschenk(befehl, leise)
            self.gesendet.append({"befehl": befehl, "user_id": user_id,
                                  "system_fallback": system_fallback,
                                  "server_id": server.id})
            if self.reihe is not None:
                self.reihe.append(("konsole", befehl))
            if not self.laeuft:
                return False, "Server ist nicht aktiv."
            teile = befehl.split(" ")
            if self.schreibt and teile[:2] == ["freimarken", "freischaltung"]:
                art, nummer, wert, gold = teile[2], teile[3], teile[4], int(teile[5])
                if not self.db.execute("SELECT 1 FROM freischaltungen WHERE bestellung = ?",
                                       (nummer,)).fetchall():
                    self.db.execute(
                        "INSERT INTO freischaltungen VALUES (?, ?, ?, ?, ?, ?)",
                        (nummer, art, wert if art == "gold" else None,
                         wert if art == "gutschein" else None, gold, zeit_text()))
                    self.db.commit()
                    # Wie Freischaltung.gold: ERST der Beleg, DANN die Gutschrift.
                    if art == "gold" and self.bucht:
                        self.buche(wert, gold, "goldkauf")
            if self.schreibt and teile[:3] == ["freimarken", "mitglied", "setze"]:
                self.setze_mitglied(teile[3], teile[4], teile[5], int(teile[6]))
            return True, "Gesendet."

        monkeypatch.setattr(fdb, "frage", frage)
        monkeypatch.setattr(process_service, "send_console_command", sende)
        monkeypatch.setattr(process_service, "is_running", lambda server_id: self.laeuft)

    def nimm_geschenk(self, befehl: str, leise: str) -> tuple[bool, str]:
        """Wie GeschenkNutzlast im Plugin: fuenf Zeilen, Base64URL ohne Auffuellung."""
        if not self.laeuft:
            return False, "Server ist nicht aktiv."
        _, _, nummer, spieler, nutzlast = befehl.split(" ")
        roh = base64.urlsafe_b64decode(nutzlast + "=" * (-len(nutzlast) % 4)).decode("utf-8")
        geschenk, was, von, gast, gruss = roh.split(chr(10))
        self.geschenke.append({"nummer": nummer, "spieler": spieler, "geschenk": geschenk,
                               "was": was, "von": von, "gast": gast, "gruss": gruss,
                               "leise": leise})
        if self.schreibt:
            self.db.execute("INSERT OR IGNORE INTO geschenk_gruesse VALUES (?, ?, ?, ?, ?, ?, ?,"
                            " ?, NULL)", (nummer, spieler, int(geschenk), was, von, int(gast),
                                          gruss, zeit_text()))
            self.db.commit()
        return True, "Gesendet."

    def setze_mitglied(self, beleg: str, spieler: str, knoten: str, bis: int) -> str:
        """Wie Mitgliedsablage.setze: NEU schreibt Beleg und Recht (genau dieses Ende, kein
        Maximum), GLEICH und ABWEICHEND aendern nichts."""
        # fromtimestamp wirft unter Windows fuer das Jahr 9999 - darum gerechnet.
        ende = zeit_text(datetime(1970, 1, 1, tzinfo=timezone.utc) + timedelta(seconds=bis))
        da = self.db.execute("SELECT spieler, bis FROM mitgliedsbelege WHERE beleg = ?"
                             " AND knoten = ?", (beleg, knoten)).fetchall()
        if da:
            return "GLEICH" if da[0] == (spieler, ende) else "ABWEICHEND"
        self.db.execute("INSERT INTO mitgliedsbelege VALUES (?, ?, ?, ?, ?)",
                        (beleg, knoten, spieler, ende, zeit_text()))
        self.db.execute("INSERT OR REPLACE INTO mitgliedsrechte VALUES (?, ?, ?, ?, ?)",
                        (spieler, knoten, ende, beleg, zeit_text()))
        self.db.commit()
        return "NEU"

    def mitgliedsrechte(self) -> dict[str, datetime]:
        """Knoten -> Ende, wie das Plugin sie fuehrt (ein Spieler je Probe genuegt)."""
        return {k: datetime.fromisoformat(b).replace(tzinfo=timezone.utc)
                for k, b in self.db.execute("SELECT knoten, bis FROM mitgliedsrechte")}

    def buche(self, spieler: str, betrag: int, grund: str,
              wann: datetime | None = None) -> None:
        """Eine Zeile in goldbuchungen - wie MariaKasse sie schreibt (Stand hier egal)."""
        self.db.execute("INSERT INTO goldbuchungen (spieler, zeitpunkt, grund, betrag,"
                        " stand_nachher) VALUES (?, ?, ?, ?, ?)",
                        (spieler, zeit_text(wann), grund, betrag, betrag))
        self.db.commit()

    def belege(self) -> list[tuple]:
        return self.db.execute("SELECT bestellung, art, spieler, code_hash, goldmark "
                               "FROM freischaltungen ORDER BY bestellung").fetchall()

    def befehle(self) -> list[str]:
        return [g["befehl"] for g in self.gesendet]
