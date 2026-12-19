"""Der Takt der Spieler-Auskunft: Fragen beider Kanaele lesen, beantworten, zustellen.

docs/entwurf_ki_assistent.md Abschnitte 2, 5, 6.4 und 10 (R56, eingefroren).

ALLE 3 SEKUNDEN beim Planer (``coalesce``, ``max_instances=1``). Je Lauf hoechstens
PARALLEL Aufrufe nebeneinander, jeder mit 30 s Zeitlimit; was darueber hinaus wartet, kommt
im naechsten Lauf. In die Faeden geht NUR der HTTP-Aufruf - Schranken, Buchung und
Zustellung laufen der Reihe nach im Faden des Takts, mit EINER Datenbanksitzung.

ZWEI KANAELE, EIN ABLAUF:

* **Seite** (Seitenschema ueber spielerseite_db_service): neue Fragen sind Zeilen in
  ``ki_fragen`` ohne Zeile in ``ki_antworten``. Die Antwort ist eine neue Zeile in
  ``ki_antworten`` (Schreiber: Manager). Dazu ``ki_einstellungen`` Soll gegen Ist.
* **Chat** (Spielschema ueber freimarken_db_service, NUR SELECT): neue Fragen sind Zeilen
  in ``ki_fragen`` mit ``zustand = 'offen'``. Die Antwort geht ueber die Konsole:
  ``freimarken ki-antwort <nummer> <nutzlast>`` (10.3) mit der leisen Variante von
  ``send_console_command`` - Audit nur "ki-antwort #<nummer>". Laeuft der Server nicht,
  warten die Fragen (kein Aufruf); das Plugin setzt beim Start offene auf "verfallen".

NEUSTART MITTEN IM LAUF verdoppelt nichts: Jede Frage bekommt VOR dem Aufruf ihre Zeile in
``ki_spieler_vorgaenge`` (eindeutig je Kanal, Server, Nummer). Steht beim naechsten Lauf
noch eine Zeile "in_arbeit", stammt sie aus einem abgebrochenen Lauf - sie wird
``stoerung`` (zaehlt nicht), nie ein zweiter Aufruf. Der Antworttext steht NIE in der
Manager-Datenbank; eine noch nicht zugestellte Antwort haelt der Takt nur im Speicher.
Nach einem Neustart wird daraus ``stoerung``. Eine doppelt gesendete Konsolenzeile
ignoriert das Plugin (10.3: Zustand nicht mehr "offen").

AUS HEISST AUS (wie der Shop-Takt): Ist die Funktion aus (``ai.aktiv``, Funktion oder beide
Kanaele), fragt der Takt weder Seiten- noch Spielschema ab. Zwei Ausnahmen, beide hinter
einem Merker im Manager (ab Werk, wenn die Auskunft nie an war, gibt es keine
Ausnahme): (1) Beim Wechsel von an nach aus schreibt er EINMAL ``an = 0``
in ``ki_einstellungen`` und beantwortet die offenen Fragen beider Kanaele mit
``geschlossen`` (Merker ``ki_spieler.an`` in app_settings); (2) das Loeschen nach 30 Tagen
laeuft auch
ausgeschaltet, sobald das eigene Arbeitsbuch alte Zeilen hat - hoechstens einmal je Stunde;
(3) ``ki_einstellungen.erklaerung`` bleibt "1", solange Fragen gespeichert sind - ist das
Arbeitsbuch leer, fragt der Takt die Fragetabellen hoechstens einmal je Stunde, bevor er
"0" schreibt (``_erklaerung_im_aus``).

FRAGENUMMERN sind Text: Seite "KI-" und 8 Zeichen (bis 16), Chat die Ziffern des Plugins.
Jede wird gegen ``ki_spieler_service.MUSTER_NUMMER`` geprueft, bevor sie irgendwo eingesetzt
wird; eine falsche bekommt keinen Vorgang und keine Antwort.

LOESCHEN NACH 30 TAGEN (Entscheidung 9.1/8, Entwurf 6.4): Der Manager loescht, was er
schreibt - ``ki_antworten`` (nach ``beantwortet_am``) und sein Arbeitsbuch. ``ki_fragen``
der Seite raeumt spielerseite/aufraeumen.py, die des Plugins das Plugin.
"""
from __future__ import annotations

import base64
import logging
import re
import threading
from concurrent.futures import ThreadPoolExecutor, wait
from datetime import datetime, timedelta, timezone
from typing import Any

from sqlalchemy import delete, select
from sqlalchemy.orm import Session

from app.models.ki_spieler_vorgang import KiSpielerVorgang
from app.services import ki_spieler_service as kss

JOB_ID = "ki_spieler_takt"
TAKT_SEKUNDEN = 3
PARALLEL = 3
FRAGEN_JE_LAUF = 50
AUFBEWAHRUNG = timedelta(days=30)
AUFRAEUMEN_ALLE = timedelta(hours=1)
EINSTELLUNGEN_GELTEN = timedelta(seconds=60)
MERKER_AN = "ki_spieler.an"
# Was zuletzt als ki_einstellungen.erklaerung geschrieben wurde - im Aus wird nur bei
# einer Aenderung geschrieben, und die Fragetabellen fragt der Takt hoechstens stuendlich.
MERKER_ERKLAERUNG = "ki_spieler.erklaerung"
ERKLAERUNG_PRUEFEN_ALLE = timedelta(hours=1)
NUTZLAST_HOECHSTENS = 2000
MUSTER_NUTZLAST = re.compile(r"[A-Za-z0-9_-]{1,2000}")
BEFEHL = "freimarken ki-antwort {nummer} {nutzlast}"

log = logging.getLogger("ki_spieler_takt")

_SCHLOSS = threading.Lock()
# Entschieden, noch nicht zugestellt: Vorgang-ID -> Ergebnis. NUR im Speicher - der
# Antworttext gehoert nicht in die Manager-Datenbank.
_AUSSTEHEND: dict[int, kss.Ergebnis] = {}
_GESPIEGELT: dict[str, Any] = {"soll": None, "am": None}
_AUFGERAEUMT: dict[str, Any] = {"am": None}
_ERKLAERUNG_GEPRUEFT: dict[str, Any] = {"am": None}


def zuruecksetzen() -> None:
    """Den Speicher des Takts leeren (Proben; nach einem Neustart ist er ohnehin leer)."""
    with _SCHLOSS:
        _AUSSTEHEND.clear()
        _GESPIEGELT.update(soll=None, am=None)
        _AUFGERAEUMT.update(am=None)
        _ERKLAERUNG_GEPRUEFT.update(am=None)


# ------------------------------------------------------------------- Planer

def melde_beim_planer_an() -> None:
    """Den Takt beim Planer eintragen - aufgerufen im lifespan nach start_scheduler."""
    from apscheduler.triggers.interval import IntervalTrigger

    from app.tasks.scheduler import get_scheduler

    get_scheduler().add_job(_planer_lauf, IntervalTrigger(seconds=TAKT_SEKUNDEN),
                            id=JOB_ID, replace_existing=True, coalesce=True,
                            max_instances=1)


def _planer_lauf() -> None:
    planer_takt()


def planer_takt() -> None:
    """Was der Planer ruft. Das Netz in tests/conftest.py ersetzt GENAU diesen Namen."""
    takt()


# --------------------------------------------------------------------- Lauf

def _jetzt() -> datetime:
    return datetime.now(timezone.utc)


def takt() -> dict[str, Any]:
    """Ein Lauf. Gibt einen Bericht zurueck (fuer Proben), wirft nie."""
    from app.db.session import SessionLocal
    from app.services import ai_settings_service

    bericht: dict[str, Any] = {"an": False, "fragen": 0, "aufrufe": 0, "zugestellt": 0,
                               "fehler": []}
    try:
        with SessionLocal() as db:
            # Erst die vier Schalter (alle 3 s), die ganzen Einstellungen nur, wenn an.
            an = ai_settings_service.spieler_auskunft_an(db)
            einstellungen = ai_settings_service.hole_einstellungen(db) if an else {}
            for name, schritt in (("aufraeumen", lambda: _raeume_auf(db, an, bericht)),
                                  ("abschalten", lambda: None if an else
                                   _abschalten(db, None, bericht)),
                                  ("erklaerung", lambda: None if an else
                                   _erklaerung_im_aus(db, bericht))):
                try:
                    schritt()
                except Exception as fehler:  # noqa: BLE001 - ein Schritt nimmt nie den Takt mit
                    db.rollback()
                    bericht["fehler"].append(name + ": " + _satz(fehler))
            if not an:
                return bericht
            bericht["an"] = True
            # Der Merker steht auf 1, BEVOR irgendetwas nach aussen geht, und faellt erst im
            # Aus auf 0, wenn an = 0 geschrieben und die offenen Fragen geschlossen sind.
            # Ein Abbruch dazwischen laesst ihn auf 1: dann raeumt das Aus einmal zu viel
            # auf, nie einmal zu wenig.
            _merke(db, "1")
            for name, schritt in (("einstellungen", _spiegle_einstellungen),
                                  ("verwaiste", _verwaiste),
                                  ("fragen", _bearbeite_neue)):
                try:
                    schritt(db, einstellungen, bericht)
                except Exception as fehler:  # noqa: BLE001
                    db.rollback()
                    bericht["fehler"].append(name + ": " + _satz(fehler))
    except Exception as fehler:  # noqa: BLE001
        bericht["fehler"].append("takt: " + _satz(fehler))
    for satz in bericht["fehler"]:
        log.warning("Spieler-Auskunft: %s", satz)
    return bericht


def _satz(fehler: Exception) -> str:
    """Der Satz zu einer Stoerung - die eigenen Fehler tragen einen deutschen Satz, sonst
    nur die Art (ein fremder Fehlertext koennte einen Fragetext enthalten)."""
    from app.services import freimarken_db_service as fdb
    from app.services import spielerseite_db_service as sdb

    if isinstance(fehler, (sdb.SpielerseiteDbFehler, fdb.FreimarkenDbFehler,
                           kss.KiSpielerFehler)):
        return str(fehler)
    return type(fehler).__name__


# ---------------------------------------------------------- Einstellungen

def soll_einstellungen(db: Session, einstellungen: dict) -> dict[str, str]:
    """``ki_einstellungen`` der Seite (10.1): an, tagesgrenze, tagesgrenze_mitglied, pause -
    und ``erklaerung`` (Abweichung von 10.1, vom Koordinator freigegeben): "1", wenn die
    Auskunft an ist (global, Funktion und mindestens ein Kanal) ODER noch Fragen gespeichert
    sind. Dann zeigt die Datenschutzerklaerung der Seite ihren Abschnitt - auch wenn nur
    der Chat an ist oder nach dem Abschalten noch Daten liegen. Ob Fragen liegen, sagt hier
    das eigene Arbeitsbuch (es lebt so lange wie die Fragen); im Aus prueft
    ``_erklaerung_im_aus`` die Fragetabellen selbst, bevor es "0" schreibt."""
    werte = kss.werte(einstellungen)
    an = kss.funktion_an(einstellungen) and any(kss.kanal_an(einstellungen, k)
                                                for k in kss.KANAELE)
    return {"an": "1" if kss.kanal_an(einstellungen, "seite") else "0",
            "tagesgrenze": str(int(werte["tagesgrenze"])),
            "tagesgrenze_mitglied": str(int(werte["tagesgrenze_mitglied"])),
            "pause": "1" if kss.deckel_erreicht(db, einstellungen) else "0",
            "erklaerung": "1" if an or _eigene_zeilen(db) else "0"}


def _eigene_zeilen(db: Session) -> bool:
    return db.scalar(select(KiSpielerVorgang.id).limit(1)) is not None


def _fragen_gespeichert(db: Session) -> bool | None:
    """Liegen in den Fragetabellen von Seite oder Plugin noch Fragen? None: unbekannt (die
    Seite ist nicht erreichbar - dann bleibt der Schluessel, wie er ist). Ein Plugin ohne
    Zugang oder ohne Tabelle zaehlt als leer: Von dort kann der Manager nie eine Frage
    bekommen haben."""
    from app.services import freimarken_db_service as fdb
    from app.services import shop_service
    from app.services import spielerseite_db_service as sdb

    try:
        if sdb.lies("SELECT nummer FROM ki_fragen LIMIT 1", grenze=1):
            return True
    except sdb.SpielerseiteDbFehler:
        return None
    for server in shop_service.freimarken_server(db):
        try:
            if fdb.frage(server, "SELECT nummer FROM ki_fragen LIMIT 1", grenze=1):
                return True
        except fdb.FreimarkenDbFehler:
            continue
    return False


def _erklaerung_im_aus(db: Session, bericht: dict, *, jetzt: datetime | None = None) -> None:
    """``erklaerung`` im Aus: "1", solange Fragen gespeichert sind, danach "0".

    Ohne Abfrage, solange das Arbeitsbuch Zeilen hat (dann ist es "1") oder die Auskunft nie
    an war (ab Werk fehlt die Zeile, und das heisst "0"). Ist das Arbeitsbuch leer, fragt
    der Takt die Fragetabellen hoechstens einmal je Stunde - auch damit Fragen auffallen, die
    das Plugin noch annahm, waehrend der Manager aus war.
    """
    merker = _merker(db, MERKER_ERKLAERUNG)
    if merker is None and _merker(db, MERKER_AN) is None:
        return
    if _eigene_zeilen(db):
        soll = "1"
    else:
        bezug = jetzt or _jetzt()
        with _SCHLOSS:
            zuletzt = _ERKLAERUNG_GEPRUEFT["am"]
            if zuletzt is not None and bezug - zuletzt < ERKLAERUNG_PRUEFEN_ALLE:
                return
            _ERKLAERUNG_GEPRUEFT["am"] = bezug
        gespeichert = _fragen_gespeichert(db)
        if gespeichert is None:
            return
        soll = "1" if gespeichert else "0"
    if soll == merker:
        return
    _schreibe_soll({"erklaerung": soll})
    _merke(db, soll, MERKER_ERKLAERUNG)


def _schreibe_soll(soll: dict[str, str]) -> int:
    """Soll gegen Ist - geschrieben wird nur, was abweicht. Rueckgabe: geaenderte Zeilen."""
    from app.services import spielerseite_db_service as sdb

    ist = {str(z["schluessel"]): str(z["wert"])
           for z in sdb.lies("SELECT schluessel, wert FROM ki_einstellungen", grenze=100)}
    zeit = sdb.fuer_datenbank()
    saetze = []
    for schluessel, wert in sorted(soll.items()):
        if schluessel not in ist:
            saetze.append(("INSERT INTO ki_einstellungen (schluessel, wert, geaendert_am) "
                           "VALUES (:schluessel, :wert, :zeit)",
                           {"schluessel": schluessel, "wert": wert, "zeit": zeit}))
        elif ist[schluessel] != wert:
            saetze.append(("UPDATE ki_einstellungen SET wert = :wert, geaendert_am = :zeit "
                           "WHERE schluessel = :schluessel",
                           {"schluessel": schluessel, "wert": wert, "zeit": zeit}))
    if saetze:
        sdb.schreibe_alle(saetze)
    return len(saetze)


def _merker(db: Session, schluessel: str) -> str | None:
    from app.services.app_setting_service import _get_setting_row

    zeile = _get_setting_row(db, schluessel)
    return zeile.value if zeile is not None else None


def _merke(db: Session, wert: str, schluessel: str = MERKER_AN) -> None:
    from app.services.app_setting_service import _set_or_clear

    if _merker(db, schluessel) != wert:
        _set_or_clear(db, schluessel, wert)


def _spiegle_einstellungen(db: Session, einstellungen: dict, bericht: dict) -> None:
    soll = soll_einstellungen(db, einstellungen)
    jetzt = _jetzt()
    with _SCHLOSS:
        gleich = (_GESPIEGELT["soll"] == soll and _GESPIEGELT["am"] is not None
                  and jetzt - _GESPIEGELT["am"] < EINSTELLUNGEN_GELTEN)
    if gleich:
        return
    _schreibe_soll(soll)
    _merke(db, soll["erklaerung"], MERKER_ERKLAERUNG)
    with _SCHLOSS:
        _GESPIEGELT.update(soll=soll, am=jetzt)


def _abschalten(db: Session, einstellungen: dict | None, bericht: dict) -> None:
    """Der Wechsel von an nach aus - EINMAL, hinter dem Merker. Sonst keine Abfrage."""
    from app.services import ai_settings_service
    from app.services.app_setting_service import _get_setting_row

    zeile = _get_setting_row(db, MERKER_AN)
    if (zeile.value if zeile else "") != "1":
        return
    if einstellungen is None:
        einstellungen = ai_settings_service.hole_einstellungen(db)
    _verwaiste(db, einstellungen, bericht)
    for frage in _neue_fragen(db, bericht):
        vorgang = kss.lege_vorgang_an(db, frage, "geschlossen")
        if vorgang is not None:
            _zustellen(db, db.get(KiSpielerVorgang, vorgang), kss.Ergebnis("geschlossen"),
                       bericht)
    soll = soll_einstellungen(db, einstellungen)
    soll["an"] = "0"
    _schreibe_soll(soll)
    _merke(db, soll["erklaerung"], MERKER_ERKLAERUNG)
    _merke(db, "0")
    with _SCHLOSS:
        _GESPIEGELT.update(soll=None, am=None)


# ----------------------------------------------------------------- Fragen

def _zeit(wert: Any) -> datetime | None:
    from app.services import spielerseite_db_service as sdb

    return sdb.als_zeit(wert)


def _bekannt(db: Session, kanal: str, server_id: int, nummern: list[str]) -> set[str]:
    if not nummern:
        return set()
    return set(db.scalars(select(KiSpielerVorgang.nummer).where(
        KiSpielerVorgang.kanal == kanal, KiSpielerVorgang.server_id == int(server_id),
        KiSpielerVorgang.nummer.in_(nummern))))


def _mit_gueltiger_nummer(kanal: str, zeilen: list[dict], bericht: dict) -> list[dict]:
    """Nur Zeilen, deren Nummer (als TEXT gelesen) dem festen Muster des Kanals folgt."""
    gut = []
    for zeile in zeilen:
        roh = zeile.get("nummer")
        nummer = roh if isinstance(roh, str) else (str(roh) if isinstance(roh, int)
                                                    and kanal == "chat" else None)
        if nummer is not None and kss.nummer_gueltig(kanal, nummer):
            gut.append(dict(zeile, nummer=nummer))
        else:
            bericht["uebergangen"] = int(bericht.get("uebergangen") or 0) + 1
    return gut


def _neue_fragen(db: Session, bericht: dict) -> list[kss.Frage]:
    """Die offenen Fragen beider Kanaele, die noch keinen Vorgang haben - aelteste zuerst."""
    from app.services import freimarken_db_service as fdb
    from app.services import process_service, shop_service
    from app.services import spielerseite_db_service as sdb

    fragen: list[kss.Frage] = []
    try:
        zeilen = sdb.lies("SELECT f.nummer, f.spieler, f.text, f.gestellt_am FROM ki_fragen f "
                          "LEFT JOIN ki_antworten a ON a.nummer = f.nummer "
                          "WHERE a.nummer IS NULL ORDER BY f.gestellt_am",
                          grenze=FRAGEN_JE_LAUF)
    except sdb.SpielerseiteDbFehler as fehler:
        bericht["fehler"].append("seite: " + str(fehler))
        zeilen = []
    # Jede Nummer an ihr festes Muster, BEVOR sie irgendwo eingesetzt wird (auch in die
    # Abfrage des Arbeitsbuchs). Eine falsche bleibt ohne Vorgang und ohne Antwort; der Wert
    # selbst geht in kein Protokoll.
    zeilen = _mit_gueltiger_nummer("seite", zeilen, bericht)
    bekannt = _bekannt(db, "seite", 0, [str(z["nummer"]) for z in zeilen])
    for z in zeilen:
        zeit = _zeit(z.get("gestellt_am"))
        if str(z["nummer"]) in bekannt or zeit is None:
            continue
        fragen.append(kss.Frage("seite", 0, str(z["nummer"]), str(z["spieler"]),
                                str(z.get("text") or ""), zeit))
    for server in shop_service.freimarken_server(db):
        if not process_service.is_running(server.id):
            continue  # Chat-Fragen warten auf den Server
        try:
            zeilen = fdb.frage(server, "SELECT nummer, spieler, text, gestellt_am, zustand "
                                       "FROM ki_fragen WHERE zustand = 'offen' ORDER BY nummer",
                               grenze=FRAGEN_JE_LAUF)
        except fdb.FreimarkenDbFehler:
            continue  # kein Zugang oder aelteres Plugin ohne Tabelle: nichts zu tun
        zeilen = _mit_gueltiger_nummer("chat", zeilen, bericht)
        bekannt = _bekannt(db, "chat", server.id, [str(z["nummer"]) for z in zeilen])
        for z in zeilen:
            zeit = _zeit(z.get("gestellt_am"))
            if str(z["nummer"]) in bekannt or zeit is None:
                continue
            fragen.append(kss.Frage("chat", int(server.id), str(z["nummer"]),
                                    str(z["spieler"]), str(z.get("text") or ""), zeit))
    fragen.sort(key=lambda f: (f.gestellt_am, f.kanal, f.server_id, f.nummer))
    return fragen


def _bearbeite_neue(db: Session, einstellungen: dict, bericht: dict) -> None:
    from app.services import ai_settings_service, ki_wissen_service

    fragen = _neue_fragen(db, bericht)
    bericht["fragen"] += len(fragen)
    if not fragen:
        return
    mitglied: dict[str, bool] = {}
    wissen = None
    wissen_fehlt = False
    schluessel: str | None = None
    namensserver = None
    aufrufe: list[kss.Aufruf] = []

    def ohne_aufruf(frage: kss.Frage, zustand: str) -> None:
        vorgang = kss.lege_vorgang_an(db, frage, zustand)
        if vorgang is not None:
            _zustellen(db, db.get(KiSpielerVorgang, vorgang), kss.Ergebnis(zustand), bericht)

    for frage in fragen:
        if len(aufrufe) >= PARALLEL:
            break      # der Rest kommt im naechsten Lauf, in derselben Reihenfolge
        if kss.kanal_an(einstellungen, frage.kanal) and frage.spieler not in mitglied:
            mitglied[frage.spieler] = kss.ist_mitglied(frage.spieler)
        zustand = kss.schranke(db, frage, einstellungen,
                               mitglied=mitglied.get(frage.spieler, False))
        if zustand:
            ohne_aufruf(frage, zustand)
            continue
        if wissen is None and not wissen_fehlt:
            try:
                wissen = ki_wissen_service.lade(db)
                namensserver = ki_wissen_service.wissens_server(db)
            except ki_wissen_service.WissenFehler as fehler:
                wissen_fehlt = True
                bericht["fehler"].append("wissen: " + str(fehler))
        if wissen is None or not einstellungen.get("schluessel_hinterlegt"):
            ohne_aufruf(frage, "stoerung")
            continue
        if schluessel is None:
            try:
                schluessel = ai_settings_service.hole_schluessel(db)
            except Exception:  # noqa: BLE001 - nicht entschluesselbar: Stoerung, kein Text
                schluessel = ""
        if not schluessel:
            ohne_aufruf(frage, "stoerung")
            continue
        namen = kss.bekannte_namen(namensserver, kss.kandidaten(frage.text, wissen.woerter))
        aufruf = kss.reserviere_aufruf(db, frage, einstellungen, wissen, namen=namen)
        if aufruf == "":
            continue
        if isinstance(aufruf, str):
            _zustellen(db, _vorgang_zu(db, frage), kss.Ergebnis(aufruf), bericht)
            continue
        aufrufe.append(aufruf)

    if not aufrufe:
        return
    bericht["aufrufe"] += len(aufrufe)
    anbieter = str(einstellungen.get("anbieter") or "anthropic")
    pool = ThreadPoolExecutor(max_workers=PARALLEL, thread_name_prefix="ki-auskunft")
    try:
        zukunft = {pool.submit(kss.stelle, aufruf, schluessel or "", anbieter): aufruf
                   for aufruf in aufrufe}
        fertig, _ = wait(list(zukunft), timeout=kss.ZEITLIMIT_SEKUNDEN + 15)
    finally:
        # Nicht warten: Ein Faden, der ueber das Zeitlimit haengt, bleibt "in_arbeit" und
        # wird im naechsten Lauf zur Stoerung - nie ein zweiter Aufruf.
        pool.shutdown(wait=False)
    for zukunft_, aufruf in zukunft.items():
        if zukunft_ not in fertig:
            continue
        ergebnis = kss.werte_aus(db, aufruf, einstellungen, wissen)
        _zustellen(db, db.get(KiSpielerVorgang, aufruf.vorgang_id), ergebnis, bericht)


def _vorgang_zu(db: Session, frage: kss.Frage) -> KiSpielerVorgang | None:
    return db.scalar(select(KiSpielerVorgang).where(
        KiSpielerVorgang.kanal == frage.kanal,
        KiSpielerVorgang.server_id == int(frage.server_id),
        KiSpielerVorgang.nummer == str(frage.nummer)))


# --------------------------------------------------------------- Zustellung

def nutzlast(ergebnis: kss.Ergebnis) -> str:
    """Base64URL ohne Auffuellung von ``<zustand>\\n<seite>\\n<antwort>`` (10.3).

    Seite leer oder EIN Wiki-Name; Antwort leer ausser bei ``beantwortet``, hoechstens 350
    Zeichen und eine Zeile. Ueber 2.000 Zeichen wird die Antwort gekuerzt, bis es passt.
    """
    seite = ergebnis.seiten[0] if ergebnis.seiten else ""
    if seite and not kss.MUSTER_SEITE.fullmatch(seite):
        seite = ""
    antwort = ergebnis.antwort if ergebnis.zustand == "beantwortet" else ""
    antwort = " ".join(str(antwort or "").split())[:kss.LAENGE_ANTWORT["chat"]]
    while True:
        roh = (ergebnis.zustand + "\n" + seite + "\n" + antwort).encode("utf-8")
        kodiert = base64.urlsafe_b64encode(roh).rstrip(b"=").decode("ascii")
        if len(kodiert) <= NUTZLAST_HOECHSTENS or not antwort:
            return kodiert
        antwort = antwort[:-20]


def befehl(nummer: str, ergebnis: kss.Ergebnis) -> str:
    teil = nutzlast(ergebnis)
    if not kss.nummer_gueltig("chat", nummer) or not MUSTER_NUTZLAST.fullmatch(teil):
        raise kss.KiSpielerFehler("Ungueltige Nummer oder Nutzlast fuer ki-antwort.")
    return BEFEHL.format(nummer=nummer, nutzlast=teil)


def _zustellen(db: Session, zeile: KiSpielerVorgang | None, ergebnis: kss.Ergebnis,
               bericht: dict) -> bool:
    """Seite: Zeile in ki_antworten. Chat: Konsolenzeile. True: zugestellt (oder nicht
    mehr zustellbar); False: spaeter erneut (der Text bleibt bis dahin im Speicher)."""
    if zeile is None:
        return False
    with _SCHLOSS:
        _AUSSTEHEND[int(zeile.id)] = ergebnis
    try:
        if zeile.kanal == "seite":
            erledigt = _zustellen_seite(zeile, ergebnis)
        else:
            erledigt = _zustellen_chat(db, zeile, ergebnis)
    except Exception as fehler:  # noqa: BLE001 - naechster Lauf versucht es erneut
        bericht["fehler"].append("zustellen: " + _satz(fehler))
        return False
    if erledigt:
        zeile.zugestellt_am = _jetzt()
        db.add(zeile)
        db.commit()
        with _SCHLOSS:
            _AUSSTEHEND.pop(int(zeile.id), None)
        bericht["zugestellt"] += 1
    return erledigt


def _zustellen_seite(zeile: KiSpielerVorgang, ergebnis: kss.Ergebnis) -> bool:
    from app.services import spielerseite_db_service as sdb

    if not kss.nummer_gueltig("seite", zeile.nummer):
        return True    # nie eingesetzt (kommt ueber das Einlesen ohnehin nicht herein)
    if sdb.lies("SELECT nummer FROM ki_antworten WHERE nummer = :nummer",
                {"nummer": zeile.nummer}, grenze=1):
        return True    # schon da (ein frueherer Lauf) - nichts ueberschreiben
    sdb.schreibe("INSERT INTO ki_antworten (nummer, zustand, antwort, seiten, beantwortet_am) "
                 "VALUES (:nummer, :zustand, :antwort, :seiten, :zeit)",
                 {"nummer": zeile.nummer, "zustand": ergebnis.zustand,
                  "antwort": ergebnis.antwort if ergebnis.zustand == "beantwortet" else "",
                  "seiten": ",".join(ergebnis.seiten[:kss.SEITEN_HOECHSTENS["seite"]]),
                  "zeit": sdb.fuer_datenbank()})
    return True


def _zustellen_chat(db: Session, zeile: KiSpielerVorgang, ergebnis: kss.Ergebnis) -> bool:
    from app.models.server import Server
    from app.services import process_service

    server = db.get(Server, int(zeile.server_id))
    if server is None or not kss.nummer_gueltig("chat", zeile.nummer):
        log.warning("Spieler-Auskunft: Chat-Antwort #%s nicht zustellbar (Server fehlt).",
                    zeile.nummer)
        return True
    if not process_service.is_running(server.id):
        return False
    ok, _ = process_service.send_console_command(
        db, server, befehl(zeile.nummer, ergebnis), None, system_fallback=True,
        leise="ki-antwort #" + zeile.nummer)
    return bool(ok)


def _verwaiste(db: Session, einstellungen: dict, bericht: dict) -> None:
    """Vorgaenge ohne Abschluss: "in_arbeit" aus einem abgebrochenen Lauf wird Stoerung
    (kein zweiter Aufruf); entschiedene, nicht zugestellte werden erneut zugestellt."""
    for zeile in list(db.scalars(select(KiSpielerVorgang).where(
            KiSpielerVorgang.zugestellt_am.is_(None)).order_by(KiSpielerVorgang.id))):
        with _SCHLOSS:
            ergebnis = _AUSSTEHEND.get(int(zeile.id))
        if zeile.zustand == kss.IN_ARBEIT:
            kss.entscheide(db, zeile.id, "stoerung")
            ergebnis = kss.Ergebnis("stoerung")
        elif ergebnis is None:
            if zeile.zustand == "beantwortet":
                # Der Text ist mit dem Neustart verloren - lieber "nicht moeglich, zaehlt
                # nicht" als eine leere Antwort.
                kss.entscheide(db, zeile.id, "stoerung")
                ergebnis = kss.Ergebnis("stoerung")
            else:
                ergebnis = kss.Ergebnis(zeile.zustand)
        _zustellen(db, zeile, ergebnis, bericht)


# --------------------------------------------------------------- Loeschen

def _raeume_auf(db: Session, an: bool, bericht: dict, *, jetzt: datetime | None = None) -> None:
    """Zeilen und Texte nach 30 Tagen - hoechstens einmal je Stunde. Ausgeschaltet nur,
    wenn das eigene Arbeitsbuch alte Zeilen hat (sonst keine Abfrage nach aussen)."""
    from app.services import spielerseite_db_service as sdb

    bezug = jetzt or _jetzt()
    with _SCHLOSS:
        zuletzt = _AUFGERAEUMT["am"]
        if zuletzt is not None and bezug - zuletzt < AUFRAEUMEN_ALLE:
            return
        _AUFGERAEUMT["am"] = bezug
    grenze = bezug - AUFBEWAHRUNG
    alt = db.scalar(select(KiSpielerVorgang.id).where(
        KiSpielerVorgang.gestellt_am < grenze).limit(1)) is not None
    if not an and not alt:
        return
    try:
        sdb.schreibe("DELETE FROM ki_antworten WHERE beantwortet_am < :grenze",
                     {"grenze": sdb.fuer_datenbank(grenze)})
        seite_geraeumt = True
    except sdb.SpielerseiteDbFehler as fehler:
        bericht["fehler"].append("aufraeumen: " + str(fehler))
        seite_geraeumt = False
    bedingung = KiSpielerVorgang.gestellt_am < grenze
    if not seite_geraeumt:
        # Die Zeilen der Seite bleiben, bis ki_antworten wirklich geleert ist - sonst
        # fehlte beim naechsten Versuch der Anlass dazu.
        bedingung = bedingung & (KiSpielerVorgang.kanal != "seite")
    db.execute(delete(KiSpielerVorgang).where(bedingung))
    db.commit()
