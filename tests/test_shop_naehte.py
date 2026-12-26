"""Die Naehte des Shops ohne Abo zwischen Manager, Spielerseite und Plugin.

Kein Code wird geteilt; die Teile treffen sich an Tabellen, Dateien und Konsolenzeilen.
Diese Proben halten die Seite des Managers gegen die DATEIEN der anderen Teile:

* die SQLite-Attrappe der Proben (tests/shop_attrappe.py) gegen die Schemaschritte der
  Seite (spielerseite/schema.py) und deren Spaltenvertrag (spielerseite/eigene_tabellen.json)
  - sonst liefen alle Shop-Proben gruen gegen ein Schema, das es so nicht gibt;
* die Plugin-Tabelle der Attrappe gegen Datenbank.java;
* die weisse Liste des Dienstes gegen die Schreiber im Spaltenvertrag;
* Pfad und Schluessel der Zugangsdatei gegen das Einrichtungsskript;
* die Konsolenzeilen gegen die Probe 44r des Plugins (dasselbe Beispiel, abgeschrieben);
* Zahllink und Frist der stornierten Bestellungen gegen die Seite.

Gelesen wird zeilenweise und GEZAEHLT: Ein Leser, der eine Tabelle uebersieht, macht
sonst jeden Vergleich still gruen.
"""
from __future__ import annotations

import json
import re
import sqlite3
from pathlib import Path
from types import SimpleNamespace

import pytest

import shop_attrappe as sa

WURZEL = Path(__file__).resolve().parents[1]
SCHEMA_SEITE = WURZEL / "spielerseite" / "schema.py"
SPALTENVERTRAG = WURZEL / "spielerseite" / "eigene_tabellen.json"
DATENBANK_JAVA = (WURZEL / "freimarken" / "daten" / "src" / "main" / "java" / "de"
                  / "freimarken" / "daten" / "Datenbank.java")
SKRIPTE = WURZEL / "spielerseite" / "skripte"

_KOPF = re.compile(r"^CREATE TABLE IF NOT EXISTS ([a-z_]+) \($")
# AUTO_INCREMENT kennt nur das Plugin (goldbuchungen.id); die Seite verbietet es.
_SPALTE = re.compile(r"^([a-z_]+)\s+[A-Z]+(?:\(\d+\))?\s+(NOT NULL|NULL)(?: AUTO_INCREMENT| UNIQUE)?,?$")


def _tabellen_aus_ddl(text: str) -> dict[str, list[tuple[str, bool]]]:
    """Je CREATE TABLE die Spalten in ihrer Folge, mit "darf NULL sein" - Zeile fuer Zeile."""
    tabellen: dict[str, list[tuple[str, bool]]] = {}
    offen: list[tuple[str, bool]] | None = None
    for roh in text.split(chr(10)):
        zeile = roh.strip()
        kopf = _KOPF.match(zeile)
        if kopf:
            offen = tabellen.setdefault(kopf.group(1), [])
            continue
        if offen is None:
            continue
        if zeile.startswith(")"):
            offen = None
            continue
        spalte = _SPALTE.match(zeile)
        if spalte:
            offen.append((spalte.group(1), spalte.group(2) == "NULL"))
    return tabellen


def _tabellen_der_attrappe(saetze) -> dict[str, list[tuple[str, bool]]]:
    verbindung = sqlite3.connect(":memory:")
    try:
        for satz in saetze:
            verbindung.execute(satz)
        namen = [z[0] for z in verbindung.execute(
            "SELECT name FROM sqlite_master WHERE type = 'table' ORDER BY name")]
        return {name: [(z[1], z[3] == 0) for z in
                       verbindung.execute("PRAGMA table_info(" + name + ")")]
                for name in namen}
    finally:
        verbindung.close()


def _spaltenvertrag() -> dict:
    return json.loads(SPALTENVERTRAG.read_text(encoding="utf-8"))["tabellen"]


# ------------------------------------------------------------- Tabellen der Seite

def test_der_leser_findet_jede_tabelle_der_seite():
    """Die Schemaschritte nennen genau die Tabellen des Spaltenvertrags, in seiner Folge."""
    gelesen = _tabellen_aus_ddl(SCHEMA_SEITE.read_text(encoding="utf-8"))
    vertrag = _spaltenvertrag()

    assert sorted(gelesen) == sorted(vertrag)
    # 26: dazu die Konten und ihre Mails (15 bis 21), bestell_angaben (22) und PayPal Checkout
    # (23 bis 25).
    assert len(gelesen) == 26
    for name, spalten in gelesen.items():
        assert [s for s, _ in spalten] == vertrag[name]["spalten"], name


def test_die_attrappe_hat_die_spalten_der_seite():
    """Name, Folge und NULL-Erlaubnis jeder Spalte - wie spielerseite/schema.py."""
    seite = _tabellen_aus_ddl(SCHEMA_SEITE.read_text(encoding="utf-8"))
    attrappe = _tabellen_der_attrappe(sa.SCHEMA_SEITE)

    assert len(attrappe) == 19
    for name, spalten in attrappe.items():
        assert spalten == seite[name], name


def test_die_weisse_liste_ist_die_des_spaltenvertrags():
    """Der Manager schreibt genau die Tabellen, deren Schreiber er ist, und liest dazu nur
    die mit manager_liest - dieselbe Datei gibt dem Konto seine Rechte."""
    from app.services import spielerseite_db_service as sdb

    vertrag = _spaltenvertrag()
    schreibt = {n for n, t in vertrag.items() if t["schreiber"] == "manager"}
    liest = schreibt | {n for n, t in vertrag.items() if t.get("manager_liest")}

    assert sdb.TABELLEN_SCHREIBEN == schreibt
    assert sdb.TABELLEN_LESEN == liest
    assert set(_tabellen_der_attrappe(sa.SCHEMA_SEITE)) == liest


# ------------------------------------------------------------ Tabelle des Plugins

def test_die_plugintabellen_der_attrappe_sind_die_des_plugins():
    """Belege UND Goldbuchungen: Der Takt liest beide (Gutschrift zum Goldmark-Beleg)."""
    plugin = _tabellen_aus_ddl(DATENBANK_JAVA.read_text(encoding="utf-8"))
    attrappe = _tabellen_der_attrappe(sa.SCHEMA_PLUGIN)

    # [P21] Seit Teil 8 P1 liest der Takt auch mitgliedsbelege, die Seite mitgliedsrechte.
    # [24.12.2026] geschenk_gruesse: Kam die Nachricht an den Empfaenger im Plugin an?
    assert list(attrappe) == ["freischaltungen", "geschenk_gruesse", "goldbuchungen",
                              "mitgliedsbelege", "mitgliedsrechte"]
    for name, zahl in (("freischaltungen", 6), ("geschenk_gruesse", 9), ("goldbuchungen", 6),
                       ("mitgliedsbelege", 5), ("mitgliedsrechte", 5)):
        assert attrappe[name] == plugin[name], name
        assert len(plugin[name]) == zahl, name
    assert plugin["goldbuchungen"][0] == ("id", False), "die Spalte mit AUTO_INCREMENT"


def test_der_takt_fragt_die_gutschrift_mit_dem_grund_des_plugins():
    """'goldkauf' ist Buchungsgrund.GOLDKAUF, 'betreiber_goldgutschrift' der Grund von
    freimarken goldgeld - abgeschrieben aus Buchungsgrund.java, nicht geraten."""
    from app.services import shop_takt_service as takt

    java = (WURZEL / "freimarken" / "core" / "src" / "main" / "java" / "de" / "freimarken"
            / "kern" / "Buchungsgrund.java").read_text(encoding="utf-8")
    gefunden = {name: re.findall(r'^\s*' + name + r'\("([a-z_]+)", Richtung\.EINNAHME\)',
                                 java, re.M)
                for name in ("GOLDKAUF", "BETREIBER_GOLDGUTSCHRIFT")}
    assert gefunden == {"GOLDKAUF": ["goldkauf"],
                        "BETREIBER_GOLDGUTSCHRIFT": ["betreiber_goldgutschrift"]}
    assert takt.GRUENDE_GUTSCHRIFT == ("goldkauf", "betreiber_goldgutschrift")


# ------------------------------------------------------------------ Zugangsdatei

def test_die_zugangsdatei_hat_pfad_und_form_des_einrichtungsskripts(tmp_path, monkeypatch):
    """Pfad aus datenbank_einrichten.ps1, Zeilen aus Baue-Zugangsinhalt (rechte_bausteine.ps1)
    - mit den Werten eingesetzt, die das Skript dem Konto des Managers gibt."""
    from app.services import spielerseite_db_service as sdb

    skript = (SKRIPTE / "datenbank_einrichten.ps1").read_text(encoding="utf-8")
    ordner = re.findall(r'\$zugangsOrdner\s*=\s*Join-Path \$repoWurzel "data.([a-z_]+)"', skript)
    datei = re.findall(r'\$managerDatei\s*=\s*Join-Path \$zugangsOrdner "([a-z_.]+)"', skript)
    konto = re.findall(r'Benutzer = "([a-z_]+)"; Rolle = "manager"; Datei = \$managerDatei',
                       skript)
    assert (ordner, datei, konto) == (["spielerseite"], ["manager_zugang.properties"],
                                      ["spielerseite_manager"])
    assert sdb.pfad_zugang().parts[-2:] == ("spielerseite", "manager_zugang.properties")

    bausteine = (SKRIPTE / "rechte_bausteine.ps1").read_text(encoding="utf-8")
    vorlage = re.findall(r'\$zeilen\.Add\("([a-z.]+=[^"]*)"\)', bausteine)
    assert {z.split("=", 1)[0] for z in vorlage} >= {"url", "url.test", "benutzer", "passwort"}
    werte = {"$betrieb": "spielerseite", "$probe": "spielerseite_test",
             "${Rechner}": "rechner", "$Benutzer": konto[0], "$Kennwort": "K" * 28}
    zeilen = []
    for zeile in vorlage:
        for platz, wert in werte.items():
            zeile = zeile.replace(platz, wert)
        zeilen.append(zeile)
    pfad = tmp_path / datei[0]
    pfad.write_text(chr(10).join(zeilen) + chr(10), encoding="utf-8", newline=chr(10))
    monkeypatch.setattr(sdb, "pfad_zugang", lambda: pfad)

    betrieb = sdb.lies_zugang()
    probe = sdb.lies_zugang(test=True)
    assert (betrieb.schema, betrieb.benutzer, betrieb.passwort) == (
        "spielerseite", "spielerseite_manager", "K" * 28)
    assert probe.schema == "spielerseite_test"


# ---------------------------------------------------------------- Konsolenzeilen

ANNA = "0f8fad5b-d9cb-469f-a165-70867728950e"
HASH = "7cf629bb82226bfb6356859edb341b8f36a74d8997c4fe385dbef6dc85c5c4bb"


def test_die_konsolenzeilen_sind_die_der_pluginprobe(monkeypatch):
    """Wortgleich die Zeilen, die FreimarkenBefehlTest 44r tippt (abgeschrieben, wie das
    gemeinsame Gutscheinbeispiel). Der Gutscheincode ist das Beispiel aus Vertrag 10."""
    from app.services import shop_service as shop
    from app.services import shop_takt_service as takt

    gold = SimpleNamespace(nummer="FM-ABCD2345", art="goldmark", empfaenger=ANNA, goldmark=55)
    zeile, erwartet = takt._befehl_und_erwartung(None, gold)
    assert zeile == "freimarken freischaltung gold FM-ABCD2345 " + ANNA + " 55"
    assert erwartet == {"art": "gold", "spieler": ANNA, "goldmark": 55}

    monkeypatch.setattr(shop, "gutschein_geheimnis", lambda db: b"probe")
    monkeypatch.setattr(shop, "leite_code_ab", lambda geheimnis, nummer: "ABCDEFGHJKLMNPQR")
    gutschein = SimpleNamespace(nummer="FM-WXYZ6789", art="gutschein", empfaenger=ANNA,
                                goldmark=25)
    zeile, erwartet = takt._befehl_und_erwartung(None, gutschein)
    assert zeile == "freimarken freischaltung gutschein FM-WXYZ6789 " + HASH + " 25"
    assert erwartet == {"art": "gutschein", "code_hash": HASH, "goldmark": 25}


# ------------------------------------------------------- Zahllink, Frist der Seite

@pytest.mark.parametrize("link", ["https://paypal.me/Probe1",
                                  "https://www.paypal.com/paypalme/Probe1"])
def test_der_zahllink_hat_die_form_der_seite(link):
    """Dieselbe Form wie spielerseite/shop.py zahllink: paypal.me/<name>/<betrag>EUR."""
    from app.services import shop_service as shop

    assert shop.zahllink(link, 1000) == "https://paypal.me/Probe1/10EUR"
    assert shop.zahllink(link, 1050) == "https://paypal.me/Probe1/10.50EUR"


def test_die_frist_der_stornierten_ist_ab_werk_die_der_seite():
    """Der Datenschutz der Seite sagt fuer die Kopie im Manager dieselbe Frist zu."""
    from app.services import shop_service as shop

    text = (WURZEL / "spielerseite" / "einstellungen.py").read_text(encoding="utf-8")
    seite = re.findall(r"stornierte_loeschen_tage: int = Field\(default=(\d+)", text)
    assert len(seite) == 1
    assert shop.frist_storniert_tage() == int(seite[0])


def test_manager_und_seite_lesen_dieselbe_tafel_der_freigaben():
    """Punkt 17: Die Seite oeffnet den Shop nur mit einer Fassung aus ihrer Tafel; der
    Manager bot frueher jeden Ordner an. Jetzt lesen beide recht/freigaben.json - die
    Seite neben rechtstexte.py, der Manager unter seinem RECHT_ORDNER -, und mit den
    echten Dateien gilt die freigegebene Fassung im Manager wie auf der Seite."""
    from app.services import shop_service as shop

    seite = (WURZEL / "spielerseite" / "rechtstexte.py").read_text(encoding="utf-8")
    assert len(re.findall(r'^PFAD_FREIGABEN = Path\(__file__\)\.resolve\(\)\.parent / "recht"'
                          r' / "freigaben\.json"$', seite, re.M)) == 1
    assert len(re.findall(r"^FREIGEGEBEN: dict\[str, dict\[str, str\]\] = "
                          r"lies_freigaben\(PFAD_FREIGABEN\)$", seite, re.M)) == 1
    assert shop.PFAD_FREIGABEN == WURZEL / "spielerseite" / "recht" / "freigaben.json"
    tafel = json.loads(shop.PFAD_FREIGABEN.read_text(encoding="utf-8"))["fassungen"]
    assert shop.freigaben() == tafel
    assert sorted(shop.fassungen()) == [
        "2026-11-30", "2026-12-04", "2026-12-24", "2026-12-25"]


# ------------------------------------------------------- Kaestchen (c) und Mailzeile

SATZ_ERLOESCHEN = ("Eine Mitgliedschaft ist außerdem vollständig erbracht, wenn ihre "
                   "Laufzeit endet; damit erlischt {wessen} Widerrufsrecht.")


def test_das_kaestchen_und_die_vertragsmail_nennen_dasselbe_erloeschen():
    """Kaestchen (c) der Uebersicht (Ich-Form) und die Zeile der Vertragsmail (Du-Form)
    tragen WORTGLEICH denselben Satz zum Erloeschen bei einer Mitgliedschaft. Die Mail
    bestaetigt, was der Kaeufer angekreuzt hat - ein anderer Satz bestaetigte etwas
    anderes."""
    from app.services import shop_service as shop

    seite = (WURZEL / "spielerseite" / "vorlagen" / "shop_uebersicht.html").read_text(
        encoding="utf-8")
    mail = str((shop.mailtexte().get("zustimmungen") or {}).get("erloeschen") or "")

    assert seite.count(SATZ_ERLOESCHEN.format(wessen="mein")) == 1
    assert mail.endswith(" " + SATZ_ERLOESCHEN.format(wessen="dein")), mail[-120:]
