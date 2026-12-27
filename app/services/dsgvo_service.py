"""DSGVO-Werkzeug (40g): Auskunft je Spieler und Loeschplan als Trockenlauf.

AUSKUNFT (Art. 15): Alle Zeilen, die eine Spielerkennung (UUID) tragen - im Plugin, in der
Spielerseite und im Manager. Im Plugin findet das Werkzeug die Spalten SELBST: jede
``char(36)``-Spalte aus ``information_schema`` des Plugin-Schemas. Eine neue Tabelle des
Plugins kommt also ohne Nachtrag hier mit. Gelesen wird nur ueber
``freimarken_db_service.frage`` (nur SELECT) und ``spielerseite_db_service.lies`` (weisse
Liste) - der Manager schreibt die Spieldaten nie direkt (Plan 12a.2 Regel 2).

DRITTDATEN (Art. 15 Abs. 4): Jede fremde Kennung und die Felder, die einer anderen Person
gehoeren (Abschnitt ``drittdaten`` im Loeschplan), sind in der Auskunft geschwaerzt - in der
Seite UND in der Datei. Ein Name, der auf mehrere Kennungen passt, gibt keine Auskunft: Dann
braucht es die UUID. Eine Tabelle mit ``GRENZE`` Zeilen steht als gekuerzt in ``stoerungen``.

LOESCHPLAN (Art. 17): Je gefundener Tabelle die Regel aus ``app/assets/dsgvo_loeschplan.yml``
(loeschen, pseudonymisieren, behalten). Eine Tabelle ohne Regel ist "pruefen", nie
"loeschen". Ausgefuehrt wird hier NICHTS: Fuer das Plugin braucht es einen Befehl im Plugin,
fuer die Tabellen der Seite einen Loeschauftrag, den die Seite selbst ausfuehrt (eine
Tabelle, ein Schreiber). Beides ist noch nicht gebaut.

SPIELER-AUSKUNFT (KI): Plugin ``ki_fragen``/``ki_hinweis`` kommen ueber ihre char(36)-Spalte
von selbst mit; die Seite (``ki_fragen``, ``ki_antworten`` ueber die Nummer) und das
Arbeitsbuch des Managers (``ki_spieler_vorgaenge``) stehen hier ausdruecklich.

Nicht erfasst und darum als Hinweis in jeder Auskunft: Serverprotokolle und Chat (Name und
Adresse in den Logdateien des Servers, auch in deren Sicherungen), die Sitzungen und
eingeloesten Codes der Seite (nur Hashes, der Manager liest sie nicht) und das Audit-Log des
Managers (nennt Spieler nur in Freitext).
"""
from __future__ import annotations

import re
from datetime import date, datetime
from pathlib import Path
from typing import Any

import yaml

from app.services import freimarken_db_service as fdb
from app.services import spielerseite_db_service as sdb

PLAN_DATEI = Path(__file__).resolve().parents[1] / "assets" / "dsgvo_loeschplan.yml"
REGELN = ("loeschen", "pseudonymisieren", "behalten")
GRENZE = 1000
SPALTEN_GRENZE = 3000
AKTION = "dsgvo.auskunft"

MUSTER_KENNUNG = re.compile(r"[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
MUSTER_NAME = re.compile(r"[A-Za-z0-9_]{1,16}")
_BEZEICHNER = re.compile(r"[a-z][a-z0-9_]{0,63}")

SQL_UUID_SPALTEN = (
    "SELECT table_name AS tabelle, column_name AS spalte FROM information_schema.columns "
    "WHERE table_schema = DATABASE() AND data_type = 'char' "
    "AND character_maximum_length = 36 ORDER BY table_name, ordinal_position")
SQL_KENNUNG_ZUM_NAMEN = ("SELECT spieler, name, zuletzt FROM spielernamen "
                         "WHERE LOWER(name) = :name ORDER BY zuletzt DESC LIMIT 5")

# Die Tabellen der Spielerseite, die der Manager lesen darf, mit ihren Kennungsspalten.
SEITE: dict[str, tuple[str, ...]] = {
    "bestellungen": ("spieler", "empfaenger"),
    "mitglieder_spiegel": ("spieler",),
    "entbannungsantraege": ("spieler",),
}
# Bestellungen gehoeren dem KONTO. Wer als Gast kaufte und erst danach verknuepfte, steht in
# keiner Kennungsspalte dieser Kaeufe - gefunden werden sie ueber sein Konto.
SQL_KONTO_NUMMERN = ("SELECT a.nummer FROM bestell_angaben a "
                     "JOIN webkonten w ON w.konto = a.konto WHERE w.spieler = :k")
SQL_SEITE_ERKLAERUNGEN = (
    "SELECT v.*, b.spieler AS besteller FROM vertragserklaerungen v "
    "JOIN bestellungen b ON b.nummer = v.nummer "
    "WHERE b.spieler = :k OR b.empfaenger = :k LIMIT :grenze")
# Absender, Gruss und Konto einer Bestellung. Die Kennungen kommen aus der Bestellung mit, damit
# die Schwaerzung weiss, wem die Zeile gehoert.
SQL_SEITE_ANGABEN = (
    "SELECT a.*, b.spieler, b.empfaenger FROM bestell_angaben a "
    "JOIN bestellungen b ON b.nummer = a.nummer "
    "WHERE b.spieler = :k OR b.empfaenger = :k LIMIT :grenze")
SQL_SEITE_ENTBANNUNGSSTAND = (
    "SELECT s.* FROM entbannungsstand s JOIN entbannungsantraege a ON a.nummer = s.nummer "
    "WHERE a.spieler = :k LIMIT :grenze")
# Spieler-Auskunft (Seitenschema, Schritte 12-13): die Fragen tragen die Kennung, die
# Antworten nur die Nummer. JEDE fuer sich und ZULETZT gefragt: Fehlen die Schritte noch
# (aelteres Schema), soll das nicht die uebrigen Seitendaten der Auskunft kosten.
SEITE_KI: tuple[tuple[str, str], ...] = (
    ("ki_fragen", "SELECT * FROM ki_fragen WHERE spieler = :k LIMIT :grenze"),
    ("ki_antworten", "SELECT a.* FROM ki_antworten a JOIN ki_fragen f ON f.nummer = a.nummer "
                     "WHERE f.spieler = :k LIMIT :grenze"),
    # Das Konto der Spielerseite (Schritt 15): Mailadresse, Spieler, Zeiten.
    ("bestell_angaben", SQL_SEITE_ANGABEN),
    ("webkonten", "SELECT * FROM webkonten WHERE spieler = :k LIMIT :grenze"),
)

HINWEISE = (
    "Serverprotokolle (logs/ des Servers und ihre Sicherungen) enthalten Name, Chat und "
    "Adresse - von Hand nach dem Namen durchsuchen.",
    "Sitzungen und eingelöste Codes der Spielerseite liegen nur als Hash vor; der Manager "
    "liest sie nicht. Sie verfallen nach den Fristen der Datenschutzerklärung.",
    "Zum Konto der Spielerseite gehören ausserdem Geräte (Browser, System, Zeiten), Sitzungen "
    "und das Passwort als Hash; der Manager liest sie nicht. Die Geräte sieht der Inhaber "
    "selbst unter /konto, dort löscht er das Konto auch. Ein Konto ohne verknüpftes "
    "Minecraft-Konto findet diese Suche nicht, auch nicht seine Bestellungen: Dort in der Liste "
    "der Bestellungen nach der Mailadresse sehen.",
    "Das Audit-Log des Managers nennt Spieler nur in Freitext.",
)


def lade_plan(datei: Path = PLAN_DATEI) -> dict[str, dict[str, str]]:
    roh = yaml.safe_load(datei.read_text(encoding="utf-8")) or {}
    regeln = roh.get("regeln") or {}
    plan: dict[str, dict[str, str]] = {}
    for schluessel, eintrag in regeln.items():
        regel = str((eintrag or {}).get("regel") or "")
        if regel not in REGELN:
            raise ValueError("Unbekannte Regel bei " + str(schluessel) + ": " + regel)
        plan[str(schluessel)] = {"regel": regel, "grund": str(eintrag.get("grund") or "")}
    return plan


def lade_drittdaten(datei: Path = PLAN_DATEI) -> dict[str, Any]:
    """``{"ersatz": str, "felder": {feld: (eigentuemerspalte, ...)}}`` aus dem Loeschplan."""
    roh = (yaml.safe_load(datei.read_text(encoding="utf-8")) or {}).get("drittdaten") or {}
    felder = {str(f): tuple(str(s) for s in (spalten or ()))
              for f, spalten in (roh.get("felder") or {}).items()}
    return {"ersatz": str(roh.get("ersatz") or "(geschwaerzt)"), "felder": felder}


# Eine Bestellnummer irgendwo im Text. Wer sie kennt, kann den Kauf ohne Anmeldung widerrufen
# oder kuendigen (spielerseite/vertrag.py) - sie gehoert allein dem Kaeufer.
MUSTER_BESTELLNUMMER = re.compile(r"FM-[0-9A-Z]{8}")
# Nur in diesen Tabellen sagt die Zeile, wer der Kaeufer ist. In den Tabellen des Plugins ist
# "spieler" der Empfaenger, und in der Mitgliederliste steht der Beleg neben dem Beschenkten.
_KAEUFERSPALTEN = {"bestellungen": ("spieler",), "bestell_angaben": ("spieler",),
                   "shop_bestellungen": ("spieler",), "vertragserklaerungen": ("besteller",)}


def schwaerze(zeile: dict[str, Any], kennung: str, dritte: dict[str, Any],
              tabelle: str = "", eigene: frozenset[str] = frozenset()) -> dict[str, Any]:
    """Eine Zeile ohne Daten anderer Personen: fremde Kennungen und fremde Felder. ``eigene``
    sind die Bestellungen, die dem Konto dieser Person gehoeren (``_kontobestellungen``)."""
    ersatz = dritte["ersatz"]
    ergebnis: dict[str, Any] = {}
    kaeuferspalten = _KAEUFERSPALTEN.get(tabelle, ())
    # Wem die Zeile gehoert: beim Kauf als Gast sagt es das Konto, nicht die leere Spalte.
    gehoert = {s for s, w in zeile.items() if str(w or "").strip().lower() == kennung}
    if kaeuferspalten and str(zeile.get("nummer") or "") in eigene:
        gehoert.update(kaeuferspalten)
    ist_kaeufer = any(s in gehoert for s in kaeuferspalten)
    eigene_nummer = str(zeile.get("nummer") or "") if ist_kaeufer else ""
    for spalte, wert in zeile.items():
        if isinstance(wert, str) and MUSTER_KENNUNG.fullmatch(wert.strip().lower()) \
                and wert.strip().lower() != kennung:
            ergebnis[spalte] = ersatz
            continue
        eigner = dritte["felder"].get(tabelle + "." + spalte, dritte["felder"].get(spalte))
        if eigner is not None and wert not in (None, "") and not any(
                s in gehoert for s in eigner):
            ergebnis[spalte] = ersatz
            continue
        if isinstance(wert, str):
            # Auch mitten im Text ("Wartet auf FM-..." nennt die Nummer eines anderen).
            wert = MUSTER_BESTELLNUMMER.sub(
                lambda t: t.group(0) if t.group(0) == eigene_nummer else ersatz, wert)
        ergebnis[spalte] = wert
    return ergebnis


def regel_fuer(plan: dict[str, dict[str, str]], schema: str, tabelle: str) -> dict[str, str]:
    return plan.get(schema + "." + tabelle, {"regel": "pruefen",
                                             "grund": "keine Regel im Löschplan"})


def uuid_spalten(server) -> dict[str, list[str]]:
    """``{tabelle: [spalte, ...]}`` - jede char(36)-Spalte des Plugin-Schemas."""
    ergebnis: dict[str, list[str]] = {}
    for z in fdb.frage(server, SQL_UUID_SPALTEN, grenze=SPALTEN_GRENZE):
        tabelle = str(z.get("tabelle") or z.get("TABLE_NAME") or "")
        spalte = str(z.get("spalte") or z.get("COLUMN_NAME") or "")
        if _BEZEICHNER.fullmatch(tabelle) and _BEZEICHNER.fullmatch(spalte):
            ergebnis.setdefault(tabelle, []).append(spalte)
    return ergebnis


def kennungen_zu(server, eingabe: str) -> list[str]:
    """Eine Kennung bleibt eine; ein Name wird ueber spielernamen aufgeloest."""
    roh = (eingabe or "").strip()
    if MUSTER_KENNUNG.fullmatch(roh.lower()):
        return [roh.lower()]
    if not MUSTER_NAME.fullmatch(roh):
        raise ValueError("Bitte eine Spielerkennung (UUID) oder einen Spielernamen angeben.")
    treffer = fdb.frage(server, SQL_KENNUNG_ZUM_NAMEN, {"name": roh.lower()}, grenze=5)
    if len(treffer) > 1:
        # spielernamen haelt je Spieler den zuletzt gesehenen Namen - nach einer Umbenennung
        # tragen zwei Personen denselben. Eine Auskunft gilt EINER Person: UUID verlangen.
        raise ValueError("Der Name passt auf mehrere Spieler - bitte die UUID angeben: " + "; ".join(
            str(z["spieler"]) + " (zuletzt " + str(_wert(z.get("zuletzt"))) + ")"
            for z in treffer))
    return [str(z["spieler"]) for z in treffer]


def _wert(v: Any) -> Any:
    if isinstance(v, (datetime, date)):
        return v.isoformat()
    if isinstance(v, (bytes, bytearray)):
        return "<" + str(len(v)) + " Bytes>"
    return v


def _zeilen(zeilen: list[dict[str, Any]], kennung: str, dritte: dict[str, Any], *,
            wo: str, stoerungen: list[str],
            eigene: frozenset[str] = frozenset()) -> list[dict[str, Any]]:
    if len(zeilen) >= GRENZE:
        stoerungen.append("Gekürzt auf " + str(GRENZE) + " Zeilen: " + wo
                          + " - Rest von Hand nachlesen.")
    tabelle = wo.rsplit(".", 1)[-1]
    return [schwaerze({k: _wert(v) for k, v in z.items()}, kennung, dritte, tabelle, eigene)
            for z in zeilen]


def _plugin(server, kennung: str, spalten: dict[str, list[str]], dritte: dict[str, Any],
            stoerungen: list[str]) -> dict[str, list]:
    gefunden: dict[str, list] = {}
    for tabelle, namen in sorted(spalten.items()):
        bedingung = " OR ".join("`" + s + "` = :k" for s in namen)
        satz = "SELECT * FROM `" + tabelle + "` WHERE " + bedingung + " LIMIT :grenze"
        zeilen = fdb.frage(server, satz, {"k": kennung, "grenze": GRENZE}, grenze=GRENZE)
        if zeilen:
            gefunden[tabelle] = _zeilen(zeilen, kennung, dritte, wo="freimarken." + tabelle,
                                        stoerungen=stoerungen)
    return gefunden


def _kontobestellungen(kennung: str, stoerungen: list[str]) -> frozenset[str]:
    """Die Nummern aller Bestellungen, die dem Seitenkonto dieses Spielers gehoeren."""
    try:
        zeilen = sdb.lies(SQL_KONTO_NUMMERN + " LIMIT :grenze",
                          {"k": kennung, "grenze": GRENZE}, grenze=GRENZE)
    except sdb.SpielerseiteDbFehler as fehler:
        stoerungen.append("Spielerseite, Bestellungen des Kontos: " + str(fehler))
        return frozenset()
    return frozenset(str(z["nummer"]) for z in zeilen)


def _seite(kennung: str, dritte: dict[str, Any], stoerungen: list[str],
           eigene: frozenset[str] = frozenset()) -> tuple[dict[str, list], str]:
    gefunden: dict[str, list] = {}

    def mit_konto(satz: str) -> str:
        # Nur wenn es solche Kaeufe gibt - dann sind die Tabellen auch da und lesbar.
        return satz.replace("b.empfaenger = :k", "b.empfaenger = :k OR b.nummer IN ("
                            + SQL_KONTO_NUMMERN + ")") if eigene else satz

    try:
        for tabelle, namen in SEITE.items():
            bedingung = " OR ".join(s + " = :k" for s in namen)
            if tabelle == "bestellungen" and eigene:
                bedingung += " OR nummer IN (" + SQL_KONTO_NUMMERN + ")"
            zeilen = sdb.lies("SELECT * FROM " + tabelle + " WHERE " + bedingung
                              + " LIMIT :grenze", {"k": kennung, "grenze": GRENZE},
                              grenze=GRENZE)
            if zeilen:
                gefunden[tabelle] = _zeilen(zeilen, kennung, dritte,
                                            wo="spielerseite." + tabelle, stoerungen=stoerungen,
                                            eigene=eigene)
        for tabelle, satz in (("vertragserklaerungen", SQL_SEITE_ERKLAERUNGEN),
                              ("entbannungsstand", SQL_SEITE_ENTBANNUNGSSTAND)):
            zeilen = sdb.lies(mit_konto(satz), {"k": kennung, "grenze": GRENZE}, grenze=GRENZE)
            if zeilen:
                gefunden[tabelle] = _zeilen(zeilen, kennung, dritte,
                                            wo="spielerseite." + tabelle, stoerungen=stoerungen,
                                            eigene=eigene)
    except sdb.SpielerseiteDbFehler as fehler:
        return gefunden, str(fehler)
    for tabelle, satz in SEITE_KI:
        try:
            zeilen = sdb.lies(mit_konto(satz), {"k": kennung, "grenze": GRENZE}, grenze=GRENZE)
        except sdb.SpielerseiteDbFehler as fehler:
            stoerungen.append("Spielerseite " + tabelle + ": " + str(fehler))
            continue
        if zeilen:
            gefunden[tabelle] = _zeilen(zeilen, kennung, dritte,
                                        wo="spielerseite." + tabelle, stoerungen=stoerungen,
                                        eigene=eigene)
    return gefunden, ""


def _manager(db, kennung: str, dritte: dict[str, Any],
             eigene: frozenset[str] = frozenset()) -> dict[str, list]:
    from sqlalchemy import or_

    from app.models.shop_bestellung import ShopBestellung

    from app.models.fehler_ticket import FehlerTicket
    from app.models.ki_spieler_vorgang import KiSpielerVorgang

    gefunden: dict[str, list] = {}
    belege = db.query(ShopBestellung).filter(or_(ShopBestellung.spieler == kennung,
                                                 ShopBestellung.empfaenger == kennung,
                                                 ShopBestellung.nummer.in_(eigene))).all()
    if belege:
        spalten = [c.name for c in ShopBestellung.__table__.columns]
        gefunden["shop_bestellungen"] = [
            schwaerze({s: _wert(getattr(b, s)) for s in spalten}, kennung, dritte,
                      "shop_bestellungen", eigene) for b in belege]
    # Das Arbeitsbuch der Spieler-Auskunft: Kennung, Zeiten, Zustand, Verbrauch - kein Text.
    vorgaenge = db.query(KiSpielerVorgang).filter(
        KiSpielerVorgang.spieler == kennung).limit(GRENZE).all()
    if vorgaenge:
        spalten = [c.name for c in KiSpielerVorgang.__table__.columns]
        gefunden["ki_spieler_vorgaenge"] = [
            schwaerze({s: _wert(getattr(v, s)) for s in spalten}, kennung, dritte,
                      "ki_spieler_vorgaenge") for v in vorgaenge]
    # Die Bearbeitung seiner Fehlerberichte (/bugreport), mit Antwort und Notiz.
    tickets = db.query(FehlerTicket).filter(FehlerTicket.melder == kennung).limit(GRENZE).all()
    if tickets:
        spalten = [c.name for c in FehlerTicket.__table__.columns]
        gefunden["fehler_tickets"] = [
            schwaerze({s: _wert(getattr(t, s)) for s in spalten}, kennung, dritte,
                      "fehler_tickets") for t in tickets]
    return gefunden


def auskunft(db, server, eingabe: str, *, plan: dict | None = None) -> dict[str, Any]:
    """Alles, was zu dieser Eingabe gespeichert ist, mit dem Loeschplan je Tabelle."""
    plan = lade_plan() if plan is None else plan
    dritte = lade_drittdaten()
    kennungen = kennungen_zu(server, eingabe)
    spalten = uuid_spalten(server)
    ergebnis: dict[str, Any] = {"eingabe": eingabe.strip(), "kennungen": kennungen,
                                "erstellt_am": sdb.fuer_datenbank().isoformat() + "Z",
                                "daten": {}, "plan": [], "stoerungen": [],
                                "hinweise": list(HINWEISE)}
    for kennung in kennungen:
        teile = {"freimarken": _plugin(server, kennung, spalten, dritte,
                                       ergebnis["stoerungen"])}
        eigene = _kontobestellungen(kennung, ergebnis["stoerungen"])
        teile["spielerseite"], stoerung = _seite(kennung, dritte, ergebnis["stoerungen"], eigene)
        if stoerung:
            ergebnis["stoerungen"].append("Spielerseite: " + stoerung)
        teile["manager"] = _manager(db, kennung, dritte, eigene)
        ergebnis["daten"][kennung] = teile
        for schema, tabellen in teile.items():
            for tabelle, zeilen in tabellen.items():
                eintrag = regel_fuer(plan, schema, tabelle)
                ergebnis["plan"].append({"kennung": kennung, "schema": schema,
                                         "tabelle": tabelle, "zeilen": len(zeilen),
                                         **eintrag})
    return ergebnis
