"""Startbereitschaft des Citybuild-Betriebs [40a, 11.12.2026].

WAS HIER ZUSAMMENKOMMT, und warum in EINEM Dienst: Fuenf kleine Betriebsregeln, die alle
an denselben Stellen haengen (vor dem Start eines Freimarken-Servers, am Zustandswechsel
eines Servers, im Leerlauftakt) und alle im Manager einstellbar sind. Jede Regel steht
genau einmal hier; die Aufrufer rufen nur.

  * Anti-Xray [40a-2]: Erze bringen ueber die Lohntafel Mark (diamond_ore, ancient_debris
    ...), ein X-Ray-Client waere damit eine Gelddruckmaschine. Paper hat das Gegenmittel
    eingebaut (``anticheat.anti-xray`` in ``config/paper-world-defaults.yml``). Die
    versteckten Bloecke kommen aus der LOHNTAFEL des Servers (``*.abbauen`` mit
    ``*_ore``/``ancient_debris``) - eine zweite Liste neben der Tafel liefe auseinander.
  * log-ips [40a-3]: in der server.properties eines Freimarken-Servers. Seit dem Entscheid
    vom 24.12.2026 ab Werk ``true``: Die IP-Adressen der Spieler werden mitgeschrieben.
  * Loeschfrist fuer Logs [40a-3]: Session-Logs des Managers (auch auf der NAS, wenn der
    Manager direkt dorthin schreibt; der Spiegel-Task spiegelt Loeschungen mit /MIR) und
    die gedrehten Logs im Serverordner (``logs/*.log.gz``). ``latest.log`` nie.
  * Servermeldungen [40a-4]: Absturz, Start und Stopp ueber ``meldung_service.melde`` -
    immer in einem eigenen Faden, denn der Aufrufer ist oft die Leseschleife der Konsole,
    und ein SMTP-Aufbau wartet bis zur Frist.
  * Rueckweg vor einem Plugin-Wechsel [40a-6]: Vor dem ersten Einsatz eines NEUEN Jars
    ein Abzug der Plugin-Datenbank und eine Kopie des alten Jars - ausserhalb von
    ``plugins/`` (sonst laedt Paper es mit), im Sicherungsspeicher, nur die letzten N.

DIE EINSTELLUNGEN liegen in ``app_settings`` unter ``betrieb.<name>``; ``EINSTELLUNGEN``
nennt je Name Art, Vorgabe und Grenzen. Fehlt eine Zeile, gilt die Vorgabe.

NICHTS HIER LOESCHT SPIELDATEN, und der Startcheck aendert nichts: Er NENNT, was vor dem
ersten Live-Start fehlt (Team-Wiki ``erster-live-start``).
"""
from __future__ import annotations

import hashlib
import logging
import os
import re
import shutil
import threading
import time
from datetime import datetime, timedelta
from pathlib import Path
from typing import Any

from sqlalchemy import select
from sqlalchemy.orm import Session

from app.models.app_setting import AppSetting

LOG = logging.getLogger(__name__)

PRAEFIX = "betrieb."

# Name -> (Art, Vorgabe, kleinster, groesster Wert, Satz fuer die Seite).
EINSTELLUNGEN: dict[str, tuple[str, Any, int, int, str]] = {
    "log_frist_tage": ("zahl", 30, 0, 3650,
                       "Logs mit IP-Adressen und Chat nach so vielen Tagen loeschen (0 = nie)"),
    # Frueher "log_ips_aus" mit der Gegenrichtung. Neuer Name, damit ein gespeicherter alter
    # Wert nicht als Gegenteil gelesen wird.
    "log_ips": ("schalter", True, 0, 1,
                "IP-Adressen der Spieler im Serverprotokoll speichern (ab dem naechsten Start)"),
    # Probephase [C59]: ersetzt die Whitelist-Handarbeit des Wikis (whitelist on/add/off).
    "probephase": ("schalter", False, 0, 1,
                   "Probephase: nur Spieler der Liste duerfen beitreten (Whitelist)"),
    "probephase_namen": ("text", "", 0, 0,
                         "Probephase: Minecraft-Namen der Liste, durch Komma getrennt"),
    "anti_xray": ("schalter", True, 0, 1,
                  "Paper-Anti-Xray fuer Freimarken-Server setzen (vor jedem Start)"),
    "anti_xray_modus": ("zahl", 2, 1, 3, "Anti-Xray engine-mode (1, 2 oder 3)"),
    "anti_xray_hoehe": ("zahl", 256, -64, 320, "Anti-Xray max-block-height"),
    "anti_xray_ab_lohn": ("zahl", 0, 0, 1_000_000,
                          "Erz verstecken ab diesem Lohn in der Lohntafel (0 = jedes Erz)"),
    # Netherrack, Basalt, Schwarzstein, Endstein [Pruefer 40]: In Modus 2 verschleiert
    # Paper nur die Ersatz- und versteckten Bloecke. Fehlte Netherrack, blieben die
    # Nether-Erze (ancient_debris, hoechster Lohn) per X-Ray an ihrer Stelle sichtbar.
    "anti_xray_ersatz": ("text", "stone, deepslate, andesite, diorite, granite, tuff, dirt, "
                         "gravel, calcite, smooth_basalt, netherrack, basalt, blackstone, "
                         "end_stone", 0, 0,
                         "Anti-Xray replacement-blocks (durch Komma getrennt)"),
    "meldung_absturz": ("schalter", True, 0, 1, "Meldung (Mail/ntfy) bei Absturz eines Servers"),
    "meldung_start": ("schalter", False, 0, 1, "Meldung, wenn ein Server gestartet ist"),
    "meldung_stopp": ("schalter", False, 0, 1, "Meldung, wenn ein Server gestoppt wurde"),
    "jar_abzug": ("schalter", True, 0, 1,
                  "Vor einem neuen Freimarken-Jar: Datenbankabzug und altes Jar aufheben"),
    "jar_abzug_behalten": ("zahl", 3, 1, 50, "So viele Rueckweg-Staende behalten"),
    # Wartungspause [R58]: was Spieler sehen, solange der Server fuer Arbeiten an Altfurt
    # aus ist, und wie lange vorher gewarnt wird (wartung_service).
    "wartung_motd": ("text", "Wartungspause - wir sind bald zurueck", 0, 0,
                     "Wartungspause: Text in der Serverliste (MOTD)"),
    "wartung_meldung": ("text", "Wartungspause - der Server ist bald wieder da. Bitte "
                        "spaeter erneut verbinden.", 0, 0,
                        "Wartungspause: Trennmeldung beim Beitreten"),
    "wartung_vorlauf_minuten": ("zahl", 5, 0, 120,
                                "Wartungspause: Warnung so viele Minuten vor dem Stopp"),
}

# Die Erze, falls die Lohntafel keines nennt oder nicht lesbar ist.
ERZE_RUECKFALL = ("coal_ore", "deepslate_coal_ore", "copper_ore", "deepslate_copper_ore",
                  "iron_ore", "deepslate_iron_ore", "gold_ore", "deepslate_gold_ore",
                  "redstone_ore", "deepslate_redstone_ore", "lapis_ore",
                  "deepslate_lapis_ore", "emerald_ore", "deepslate_emerald_ore",
                  "diamond_ore", "deepslate_diamond_ore", "nether_quartz_ore",
                  "nether_gold_ore", "ancient_debris")

PAPER_WELT = "config/paper-world-defaults.yml"
SERVER_PROPERTIES = "server.properties"
PLUGIN_CONFIG = "plugins/Freimarken/config.yml"
RUECKWEG_ORDNER = "freimarken-rueckweg"
RUECKWEG_ABZUG = "freimarken-datenbank.sql"
RUECKWEG_ABZUG_FEHLT = "ABZUG-FEHLT.txt"
JAR_ALT_VOR, JAR_ALT_NACH = "Freimarken-vorher-", ".jar.alt"


class BetriebFehler(Exception):
    """Der Text geht an den Nutzer."""


# ------------------------------------------------------------------ Einstellungen

def _zeile(db: Session, name: str) -> AppSetting | None:
    return db.scalar(select(AppSetting).where(AppSetting.key == PRAEFIX + name))


def lies(db: Session, name: str) -> Any:
    """Der Wert einer Einstellung - oder ihre Vorgabe."""
    art, vorgabe, kleinst, groesst, _ = EINSTELLUNGEN[name]
    zeile = _zeile(db, name)
    roh = zeile.value if zeile is not None and zeile.value is not None else None
    if roh is None:
        return vorgabe
    if art == "schalter":
        return roh.strip() == "1"
    if art == "zahl":
        try:
            return min(max(int(roh), kleinst), groesst)
        except ValueError:
            return vorgabe
    return roh


def alle(db: Session) -> dict[str, Any]:
    return {name: lies(db, name) for name in EINSTELLUNGEN}


def speichere(db: Session, form: dict[str, str]) -> str:
    """Alle Felder pruefen, dann schreiben. Ein Schalter fehlt im Formular = aus."""
    neu: dict[str, str] = {}
    for name, (art, _vorgabe, kleinst, groesst, satz) in EINSTELLUNGEN.items():
        roh = str(form.get(name) or "").strip()
        if art == "schalter":
            neu[name] = "1" if roh in ("1", "on", "true", "ja") else "0"
        elif art == "zahl":
            try:
                zahl = int(roh)
            except ValueError as fehler:
                raise BetriebFehler(satz + ": eine ganze Zahl.") from fehler
            if not kleinst <= zahl <= groesst:
                raise BetriebFehler(f"{satz}: zwischen {kleinst} und {groesst}.")
            neu[name] = str(zahl)
        else:
            if len(roh) > 2000 or any(z in roh for z in "\r\n"):
                raise BetriebFehler(satz + ": zu lang oder mit Umbruch.")
            neu[name] = roh
    for name, wert in neu.items():
        zeile = _zeile(db, name)
        if zeile is None:
            zeile = AppSetting(key=PRAEFIX + name, value=wert)
        else:
            zeile.value = wert
        db.add(zeile)
    db.commit()
    satz = "Betriebseinstellungen gespeichert."
    _gueltig, ungueltig = zerlege_namen(neu.get("probephase_namen", ""))
    if ungueltig:
        satz += (" Ungueltige Namen der Probephase ausgelassen (3 bis 16 Zeichen: Buchstaben, "
                 "Ziffern, Unterstrich): " + ", ".join(ungueltig[:10]))
    return satz


# ------------------------------------------------------- vor dem Start [40a-2/3]

def _lohntafel_erze(config_pfad: Path, ab_lohn: int) -> list[str]:
    """Erze aus jeder ``abbauen``-Tafel unter ``loehne`` der Plugin-config.yml."""
    import yaml

    try:
        daten = yaml.safe_load(config_pfad.read_text(encoding="utf-8", errors="replace"))
    except (OSError, yaml.YAMLError):
        return []
    gefunden: list[str] = []

    def gehe(knoten: Any, unter_loehnen: bool) -> None:
        if not isinstance(knoten, dict):
            return
        for schluessel, wert in knoten.items():
            name = str(schluessel)
            if unter_loehnen and name == "abbauen" and isinstance(wert, dict):
                for block, lohn in wert.items():
                    block = str(block)
                    if not (block.endswith("_ore") or block == "ancient_debris"):
                        continue
                    try:
                        betrag = int(lohn)
                    except (TypeError, ValueError):
                        continue
                    if betrag >= ab_lohn and block not in gefunden:
                        gefunden.append(block)
            else:
                gehe(wert, unter_loehnen or name == "loehne")

    gehe(daten, False)
    return gefunden


def anti_xray_werte(db: Session, server) -> dict[str, Any]:
    """Was in ``anticheat.anti-xray`` gehoert - aus Einstellung und Lohntafel."""
    basis = Path(str(server.base_path))
    erze = _lohntafel_erze(basis / PLUGIN_CONFIG, int(lies(db, "anti_xray_ab_lohn")))
    ersatz = [teil.strip() for teil in str(lies(db, "anti_xray_ersatz")).split(",")
              if teil.strip()]
    return {
        "enabled": True,
        "engine-mode": int(lies(db, "anti_xray_modus")),
        "max-block-height": int(lies(db, "anti_xray_hoehe")),
        "hidden-blocks": erze or list(ERZE_RUECKFALL),
        "replacement-blocks": ersatz,
    }


def setze_anti_xray(db: Session, server) -> str:
    """``anticheat.anti-xray`` in ``config/paper-world-defaults.yml`` setzen.

    FEHLT DIE DATEI (allererster Start), legt der Manager sie an - NUR mit dem Abschnitt
    ``anticheat.anti-xray`` und OHNE ``_version``. Annahme (wird live gemessen): Ohne
    ``_version`` migriert Paper nicht, sondern ergaenzt die fehlenden Vorgaben selbst.
    Eine echte Paper-Datei traegt ``_version`` - ungemessen ist, ob Paper das Fehlen als
    "sehr alt" liest und Migrationen auf die Minimaldatei anwendet. Der Probeserver muss
    vor dem Live-Gang zeigen: (a) Paper startet fehlerfrei, (b) ``anticheat.anti-xray``
    steht danach unveraendert da, (c) ``_version`` ist ergaenzt, (d) die uebrigen
    Vorgaben sind vollstaendig. So greift Anti-Xray schon im ersten Start. Andere
    Schluessel einer vorhandenen Datei bleiben stehen.
    """
    import yaml

    pfad = Path(str(server.base_path)) / PAPER_WELT
    angelegt = not pfad.is_file()
    if angelegt:
        daten = {}
    else:
        try:
            daten = yaml.safe_load(pfad.read_text(encoding="utf-8", errors="replace")) or {}
        except (OSError, yaml.YAMLError) as fehler:
            return "Anti-Xray nicht gesetzt: " + PAPER_WELT + " unlesbar (" + type(fehler).__name__ + ")."
        if not isinstance(daten, dict):
            return "Anti-Xray nicht gesetzt: " + PAPER_WELT + " hat keine Abschnitte."
    anticheat = daten.get("anticheat")
    if not isinstance(anticheat, dict):
        anticheat = {}
    xray = anticheat.get("anti-xray")
    if not isinstance(xray, dict):
        xray = {}
    soll = anti_xray_werte(db, server)
    if all(xray.get(k) == v for k, v in soll.items()):
        return ""
    xray.update(soll)
    anticheat["anti-xray"] = xray
    daten["anticheat"] = anticheat
    # ATOMAR [Pruefer 40]: Ein abgebrochenes Schreiben (Platte voll, Freigabe weg)
    # liesse sonst eine halbe YAML zurueck, und Paper setzte alle Weltwerte zurueck.
    neu = pfad.with_name(pfad.name + ".tmp")
    try:
        pfad.parent.mkdir(parents=True, exist_ok=True)
        with open(neu, "w", encoding="utf-8", newline="\n") as datei:
            datei.write(yaml.safe_dump(daten, sort_keys=False, allow_unicode=True))
        os.replace(neu, pfad)
    except OSError as fehler:
        try:
            neu.unlink(missing_ok=True)
        except OSError:
            pass
        return "Anti-Xray nicht gesetzt: " + str(fehler)
    return ("Anti-Xray " + ("angelegt" if angelegt else "gesetzt") + " (engine-mode " + str(soll["engine-mode"]) + ", "
            + str(len(soll["hidden-blocks"])) + " versteckte Bloecke).")


def setze_log_ips(server, an: bool) -> str:
    from app.services import properties_service

    pfad = Path(str(server.base_path)) / SERVER_PROPERTIES
    soll = "true" if an else "false"
    if properties_service.lies_wert(pfad, "log-ips") == soll:
        return ""
    warnung = properties_service.schreibe_wert(pfad, "log-ips", soll)
    return warnung or ("log-ips=" + soll + " gesetzt (IP-Adressen werden "
                       + ("" if an else "nicht ") + "gespeichert).")


# ------------------------------------------------------------- Probephase [C59]
#
# WARUM EIN MERKER: ``white-list=false`` beim Ausschalten darf nur zuruecknehmen, was der
# Manager selbst gesetzt hat. Hat der Betreiber die Whitelist von Hand eingeschaltet, bleibt
# sie. Der Merker liegt im Serverordner und sagt: "die Whitelist kommt von der Probephase".

PROBEPHASE_MERKER = "freimarken-probephase.txt"
NAME_MUSTER = re.compile(r"^[A-Za-z0-9_]{3,16}$")
BEREIT_FRIST_SEKUNDEN = 1200.0  # Altfurt-Einspielen und Weltgenerierung brauchen oft laenger
BEREIT_TAKT_SEKUNDEN = 2.0
# Zwischen vor_dem_start und dem Prozessstart liegen nur Sekunden (Bauseite und Eingang
# laufen VORHER); eine grosszuegige Frist, falls der Start dazwischen scheitert.
ANLAUF_FRIST_SEKUNDEN = 300.0


def zerlege_namen(roh: str) -> tuple[list[str], list[str]]:
    """(gueltige, ungueltige) Namen; Dubletten (Gross/Klein egal) nur einmal."""
    gueltig: list[str] = []
    ungueltig: list[str] = []
    gesehen: set[str] = set()
    for teil in str(roh or "").split(","):
        name = teil.strip()
        if not name:
            continue
        if not NAME_MUSTER.match(name):
            ungueltig.append(name)
        elif name.lower() not in gesehen:
            gesehen.add(name.lower())
            gueltig.append(name)
    return gueltig, ungueltig


MERKER_AN = "Whitelist von der Probephase gesetzt (Manager).\n"


def _merker(server) -> Path:
    return Path(str(server.base_path)) / PROBEPHASE_MERKER


def _whitelist_an(pfad: Path) -> bool:
    """white-list wie Paper es liest (Boolean.parseBoolean: Gross/Klein egal, kein strip)."""
    from app.services import properties_service

    return (properties_service.lies_wert(pfad, "white-list") or "").lower() == "true"


def setze_probephase(db: Session, server) -> str:
    """Vor dem Start: Whitelist nach dem Schalter setzen oder (nur mit Merker) zuruecknehmen.

    DER MERKER HEISST "DIE WHITELIST GEHOERT DEM MANAGER" [R59-Pruefung]. Er entsteht VOR
    dem Schreiben - ein Schreibfehler laesst ihn stehen, und der naechste Start versucht es
    wieder, statt die eigene Whitelist zu vergessen. Ohne Merker bei schon gesetzter
    Whitelist gehoert sie dem Betreiber: Dann fasst der Manager weder white-list noch
    enforce-whitelist an. Weg kommt der Merker nur hier, beim Ausschalten, und erst, wenn
    beide Werte auf der Platte false sind."""
    from app.services import properties_service

    pfad = Path(str(server.base_path)) / SERVER_PROPERTIES
    merker = _merker(server)
    if lies(db, "probephase"):
        schon = _whitelist_an(pfad)
        if schon and not merker.is_file():
            return ("Probephase an: Die Whitelist war schon an (vom Betreiber) - bleibt "
                    "unberuehrt; eingetragen werden nur die Namen.")
        if not merker.is_file():
            merker.write_text(MERKER_AN, encoding="utf-8", newline="\n")
        warnung = ""
        for schluessel in ("white-list", "enforce-whitelist"):
            if properties_service.lies_wert(pfad, schluessel) != "true":
                warnung = properties_service.schreibe_wert(pfad, schluessel, "true") or warnung
        return warnung or "Probephase an: white-list=true, enforce-whitelist=true."
    if not merker.is_file():
        return ""
    warnung = ""
    for schluessel in ("white-list", "enforce-whitelist"):
        warnung = properties_service.schreibe_wert(pfad, schluessel, "false") or warnung
    if warnung:
        # Merker bleibt: die Whitelist ist noch an und gehoert weiter der Probephase.
        return warnung
    try:
        merker.unlink()
    except OSError:
        pass
    return "Probephase aus: white-list=false, enforce-whitelist=false."


def _whitelist_namen(server) -> set[str]:
    import json

    try:
        daten = json.loads((Path(str(server.base_path)) / "whitelist.json")
                           .read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return set()
    if not isinstance(daten, list):
        return set()
    return {str(e.get("name") or "").lower() for e in daten if isinstance(e, dict)}


def trage_namen_ein(db: Session, server) -> list[str]:
    """Fehlende Namen per Konsole ``whitelist add``. Nie Namen entfernen. Gibt die gesendeten."""
    from app.services import process_service

    gueltig, _ = zerlege_namen(str(lies(db, "probephase_namen")))
    da = _whitelist_namen(server)
    gesendet: list[str] = []
    for name in gueltig:
        if name.lower() in da:
            continue
        ok, _antwort = process_service.send_console_command(
            db, server, "whitelist add " + name, None)
        if ok:
            gesendet.append(name)
    return gesendet


def wende_probephase_an(db: Session, server, *, abschalten: bool = True) -> str:
    """Einstellung wurde gespeichert, der Server laeuft: sofort per Konsole anwenden.

    Es zaehlt der MERKER, nicht server.properties [R59-Pruefung]: Waehrend des Starts stellt
    Paper Konsolenbefehle zurueck, die Platte sagt dann nicht, was gilt. Die Platte zieht
    immer der naechste Start nach (setze_probephase) - auch enforce-whitelist."""
    from app.services import process_service

    if not getattr(server, "freimarken_enabled", False):
        return ""
    if not process_service.is_running(server.id):
        status = str(getattr(server, "status", "") or "")
        if status == "starting":
            # Zwischen vor_dem_start und dem Prozess [R59-Pruefung]: Der Faden gleicht nach
            # "Done" ab (whitelist on/off und Namen).
            starte_namenseintrag(server)
            return "Probephase: Server startet gerade - wird nach dem Start angewendet"
        if status == "running":
            return ("Probephase: Server laeuft ausserhalb des Managers - greift beim "
                    "naechsten Start")
        return ""

    merker = _merker(server)
    if lies(db, "probephase"):
        if not merker.is_file():
            schon = _whitelist_an(Path(str(server.base_path)) / SERVER_PROPERTIES)
            if schon:
                # Die Whitelist des Betreibers: nichts schalten, nur die Namen eintragen.
                namen = trage_namen_ein(db, server)
                return ("Probephase an (Whitelist des Betreibers bleibt)"
                        + (" (" + str(len(namen)) + " Namen gesendet)" if namen else ""))
            merker.write_text(MERKER_AN, encoding="utf-8", newline="\n")
        ok, _antwort = process_service.send_console_command(db, server, "whitelist on", None)
        if not ok:
            return "Probephase: whitelist on nicht gesendet - greift beim naechsten Start"
        namen = trage_namen_ein(db, server)
        return "Probephase an" + (" (" + str(len(namen)) + " Namen gesendet)" if namen else "")
    # "whitelist off" nur, wenn wirklich ausgeschaltet wurde (abschalten) [R59-Pruefung]:
    # Sonst naehme jedes Speichern einer anderen Einstellung eine von Hand wieder gesetzte
    # Whitelist zurueck.
    if merker.is_file() and abschalten:
        ok, _antwort = process_service.send_console_command(db, server, "whitelist off", None)
        # Der Merker BLEIBT: Erst der naechste Start schreibt white-list=false und
        # enforce-whitelist=false auf die Platte und raeumt ihn dann weg.
        if not ok:
            return "Probephase aus: whitelist off nicht gesendet - greift beim naechsten Start"
        return "Probephase aus (server.properties folgt beim naechsten Start)"
    return ""


def wende_probephase_an_laufende(db: Session, *, abschalten: bool = True) -> list[str]:
    """Nach dem Speichern: jeden laufenden Freimarken-Server anpassen. Wirft nicht."""
    from app.models.server import Server

    saetze: list[str] = []
    for server in db.scalars(select(Server).where(Server.freimarken_enabled.is_(True))):
        try:
            satz = wende_probephase_an(db, server, abschalten=abschalten)
        except Exception as fehler:  # noqa: BLE001
            satz = "Probephase nicht angewendet (" + type(fehler).__name__ + ")"
        if satz:
            saetze.append(server.name + ": " + satz)
    return saetze


_NAMEN_FAEDEN: dict[int, int] = {}
_NAMEN_SPERRE = threading.Lock()


def _nach_bereitmeldung(server_id: int, nummer: int | None = None) -> None:
    """Faden: wartet auf 'Done' des Servers, traegt dann die fehlenden Namen ein.

    Wartet zuerst, bis der Prozess da ist (hoechstens ANLAUF_FRIST_SEKUNDEN). Endet, sobald
    der Prozess danach nicht mehr laeuft oder ein neuerer Faden fuer den Server gestartet
    wurde. Gibt er nach der Frist auf, steht das in der Server-Konsole: sonst
    sperrt enforce-whitelist alle Probespieler aus, ohne dass jemand es erfaehrt.
    """
    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.services import process_service
    from app.services.console_service import console_service

    jetzt = time.monotonic()
    ende = jetzt + BEREIT_FRIST_SEKUNDEN
    anlauf = jetzt + ANLAUF_FRIST_SEKUNDEN
    lief = False
    while True:
        if nummer is not None and _NAMEN_FAEDEN.get(server_id) != nummer:
            return
        if process_service.is_server_ready(server_id):
            break
        # Der Faden startet in vor_dem_start, also VOR dem Prozess [R59-Pruefung]: "laeuft
        # nicht" heisst erst dann "beendet", wenn er einmal lief. Kam er in der Anlauffrist
        # nie an, ist der Start gescheitert - dann gibt es nichts einzutragen.
        if process_service.is_running(server_id):
            lief = True
        elif lief or time.monotonic() >= anlauf:
            return
        if time.monotonic() >= ende:
            console_service.append_output(
                server_id, "[Manager] Probephase: Server nicht rechtzeitig bereit - "
                "Whitelist und Namen nicht abgeglichen (Einstellung unter \"Start und "
                "Wartung\" erneut speichern).")
            return
        time.sleep(BEREIT_TAKT_SEKUNDEN)
    with SessionLocal() as db:
        server = db.get(Server, server_id)
        if server is not None:
            # [R59-Pruefung] Ganz abgleichen, nicht nur Namen: "whitelist on", falls das
            # Schreiben vor dem Start scheiterte (sonst waere der Server offen), "whitelist
            # off", falls im Startfenster ausgeschaltet wurde. Ein Fehler steht in der
            # Konsole - still aufgeben hiesse: Probespieler ausgesperrt, niemand erfaehrt es.
            try:
                satz = wende_probephase_an(db, server)
            except Exception as fehler:  # noqa: BLE001
                satz = "nicht abgeglichen (" + type(fehler).__name__ + ")"
            if "nicht" in satz:
                console_service.append_output(
                    server_id, "[Manager] Probephase: " + satz
                    + " - Einstellung unter \"Start und Wartung\" erneut speichern.")


def starte_namenseintrag(server) -> None:
    with _NAMEN_SPERRE:
        nummer = _NAMEN_FAEDEN.get(server.id, 0) + 1
        _NAMEN_FAEDEN[server.id] = nummer
    threading.Thread(target=_nach_bereitmeldung, args=(server.id, nummer), daemon=True,
                     name="probephase-namen-" + str(server.id)).start()


def vor_dem_start(db: Session, server) -> list[str]:
    """Haken in process_service.start_server: Der Server ist aus. Wirft nicht."""
    if not getattr(server, "freimarken_enabled", False):
        return []
    zeilen: list[str] = []
    for an, schritt in (("log_ips", lambda: setze_log_ips(server, bool(lies(db, "log_ips")))),
                        ("anti_xray", lambda: setze_anti_xray(db, server)),
                        ("probephase", lambda: setze_probephase(db, server))):
        try:
            # Die Probephase laeuft auch bei "aus": nur sie nimmt ihre Whitelist zurueck.
            # log_ips ebenso: "aus" heisst log-ips=false, nicht "Datei in Ruhe lassen".
            if an in ("probephase", "log_ips") or lies(db, an):
                satz = schritt()
                if satz:
                    zeilen.append(satz)
        except Exception as fehler:  # noqa: BLE001 - darf den Start nie verhindern
            zeilen.append(an + " nicht gesetzt (" + type(fehler).__name__ + ").")
    if lies(db, "probephase") or _merker(server).is_file():
        starte_namenseintrag(server)
    return zeilen


# ---------------------------------------------------------- Loeschfrist [40a-3]

_LETZTES_LOESCHEN = 0.0
LOESCH_TAKT = 3600.0


def _alt(pfad: Path, grenze: float) -> bool:
    try:
        return pfad.is_file() and pfad.stat().st_mtime < grenze
    except OSError:
        return False


def _weg(pfad: Path) -> bool:
    try:
        pfad.unlink()
        return True
    except OSError:
        return False


def loesche_alte_logs(db: Session, *, jetzt: datetime | None = None) -> int:
    """Logs aelter als die Frist loeschen. Gibt die Zahl der geloeschten Dateien.

    Session-Logs des Managers (lokal UND im zentralen Log-Ordner, falls der Manager
    direkt dorthin schreibt) und die gedrehten Logs jedes Servers (``logs/*.log.gz``,
    ``logs/*.log`` ausser ``latest.log``). Sicherungen bleiben unberuehrt.
    """
    from app.models.server import Server
    from app.services import central_storage_service

    tage = int(lies(db, "log_frist_tage"))
    if tage <= 0:
        return 0
    grenze = ((jetzt or datetime.now()) - timedelta(days=tage)).timestamp()
    weg = 0
    ordner: list[Path] = [central_storage_service._local_logs_dir()]
    try:
        zentral = central_storage_service.logs_dir()
        if zentral.resolve() != ordner[0].resolve():
            ordner.append(zentral)
    except Exception:  # noqa: BLE001
        pass
    for basis in ordner:
        for datei in basis.glob("server_*/session-*.log"):
            if _alt(datei, grenze) and _weg(datei):
                weg += 1
    # Die GEDREHTEN Proxy-Logs (Verbindungen samt IP) [Pruefer 40]. Die aktive
    # velocity.log/viaproxy.log heisst anders und bleibt; gedreht wird beim Start.
    for basis, muster in _proxy_log_orte(ordner):
        for datei in basis.glob(muster):
            if _alt(datei, grenze) and _weg(datei):
                weg += 1
    for server in db.scalars(select(Server)).all():
        logs = Path(str(server.base_path)) / "logs"
        if not logs.is_dir():
            continue
        for datei in list(logs.glob("*.log.gz")) + list(logs.glob("*.log")):
            if datei.name == "latest.log":
                continue
            if _alt(datei, grenze) and _weg(datei):
                weg += 1
    return weg


def _proxy_log_orte(log_ordner: list[Path]) -> list[tuple[Path, str]]:
    """Wo gedrehte Proxy-Logs liegen: zentral (velocity/) und in den Arbeitsordnern."""
    return [(basis / "velocity", "velocity-*.log") for basis in log_ordner]         + _proxy_arbeitsordner()


def _proxy_arbeitsordner() -> list[tuple[Path, str]]:
    """Die Arbeitsordner beider Proxys (Rueckfall von velocity.log, viaproxy.log)."""
    try:
        from app.core.config import get_settings

        daten = get_settings().data_dir
        return [(daten / "velocity", "velocity-*.log"), (daten / "viaproxy", "viaproxy-*.log")]
    except Exception:  # noqa: BLE001
        return []


def drehe_log(pfad: Path) -> None:
    """Eine Logdatei vor dem Start ihres Prozesses beiseitelegen [Pruefer 40].

    ``velocity.log`` und ``viaproxy.log`` werden mit "ab" endlos angehaengt - ihr Alter
    ist immer frisch, eine Frist griffe nie. Gedreht heisst die Datei
    ``<name>-<zeit>.log`` und faellt unter ``loesche_alte_logs``. Wirft nie.
    """
    try:
        if pfad.is_file() and pfad.stat().st_size > 0:
            zeit = datetime.now().strftime("%Y%m%d-%H%M%S")
            pfad.rename(pfad.with_name(pfad.stem + "-" + zeit + pfad.suffix))
    except OSError:
        LOG.warning("Log %s nicht gedreht", pfad.name, exc_info=True)


def maybe_loesche_alte_logs() -> None:
    """Gedrosselt fuer den Leerlauftakt (einmal je Stunde). Wirft nie."""
    global _LETZTES_LOESCHEN
    jetzt = time.monotonic()
    if _LETZTES_LOESCHEN and jetzt - _LETZTES_LOESCHEN < LOESCH_TAKT:
        return
    _LETZTES_LOESCHEN = jetzt
    try:
        from app.db.session import SessionLocal

        with SessionLocal() as db:
            zahl = loesche_alte_logs(db)
        if zahl:
            LOG.info("Loeschfrist: %s alte Logdateien entfernt", zahl)
    except Exception:  # noqa: BLE001
        LOG.warning("Loeschfrist fuer Logs gescheitert", exc_info=True)


# ------------------------------------------------------- Servermeldungen [40a-4]

# Art -> (Schalter, Titel, Satz). Nur Servername und Ereignis - ntfy ist ein fremder Dienst.
EREIGNISSE: dict[str, tuple[str, str, str]] = {
    "absturz": ("meldung_absturz", "Server abgestuerzt",
                "{name} ist abgestuerzt (Exit-Code {code})."),
    "start": ("meldung_start", "Server gestartet", "{name} laeuft."),
    "stopp": ("meldung_stopp", "Server gestoppt", "{name} wurde gestoppt."),
}


def _sende(titel: str, text: str) -> None:
    try:
        from app.services import meldung_service

        meldung_service.melde(titel, text)
    except Exception:  # noqa: BLE001 - eine Meldung darf nichts stoeren
        LOG.warning("Servermeldung gescheitert", exc_info=True)


def _starte_meldefaden(titel: str, text: str) -> None:
    """Die Stelle, die die Proben ersetzen (conftest): Ein echter Faden ueberlebte die
    Probe und spraeche mit einer abgeraeumten Datenbank."""
    threading.Thread(target=_sende, args=(titel, text), daemon=True,
                     name="mcsm-servermeldung").start()


def melde_server(db: Session, server, art: str, *, code: int | None = None) -> bool:
    """Meldet ein Ereignis, wenn sein Schalter an ist. ``True``, wenn gesendet wird."""
    try:
        schalter, titel, satz = EREIGNISSE[art]
        if not lies(db, schalter):
            return False
        name = str(getattr(server, "name", "") or "Server")
        _starte_meldefaden(titel + ": " + name,
                           satz.format(name=name, code="?" if code is None else code))
        return True
    except Exception:  # noqa: BLE001 - darf den Zustandswechsel nie stoeren
        LOG.warning("Servermeldung nicht angestossen", exc_info=True)
        return False


# ------------------------------------------------- Rueckweg vor Jar-Wechsel [40a-6]

def _abdruck(pfad: Path) -> str:
    zahl = hashlib.sha256()
    with open(pfad, "rb") as datei:
        for block in iter(lambda: datei.read(1 << 20), b""):
            zahl.update(block)
    return zahl.hexdigest()


def rueckweg_wurzel(db: Session) -> Path:
    from app.services.app_setting_service import get_backup_storage_root

    return get_backup_storage_root(db) / RUECKWEG_ORDNER


def _server_zum_slug(db: Session, slug: str):
    from app.models.server import Server

    treffer = db.scalar(select(Server).where(Server.slug == slug))
    if treffer is None and slug.isdigit():
        treffer = db.get(Server, int(slug))
    return treffer


def _ordner_veraltet(ordner: Path, neu: str) -> bool:
    """Ist das ein Rueckweg-Ordner eines FRUEHEREN Wechsels auf dasselbe Jar?

    Ja, sobald ein Server, dessen altes Jar schon darin liegt, jetzt wieder ein anderes
    Jar als ``neu`` traegt: Er ist zurueckgegangen. Beim ersten Wechsel traegt jeder
    Server mit altem Jar im Ordner bereits das neue.
    """
    from app.db.session import SessionLocal
    from app.services.freimarken_einrichtung_service import PLUGIN_DATEI, PLUGIN_ORDNER

    with SessionLocal() as db:
        for alt in ordner.glob(JAR_ALT_VOR + "*" + JAR_ALT_NACH):
            slug = alt.name[len(JAR_ALT_VOR):-len(JAR_ALT_NACH)]
            server = _server_zum_slug(db, slug)
            if server is None:
                continue
            jetzt = Path(str(server.base_path)) / PLUGIN_ORDNER / PLUGIN_DATEI
            if jetzt.is_file() and _abdruck(jetzt) != neu:
                return True
    return False


def sichere_vor_jarwechsel(neues_jar: Path, *, server=None,
                           altes_jar: Path | None = None) -> str:
    """Vor dem ersten Einsatz eines neuen Jars: Abzug der Plugin-Datenbank und altes Jar.

    EIN ORDNER JE NEUEM JAR (``<zeit>-<abdruck>``): Die Datenbank teilen sich alle
    Freimarken-Server, ein Abzug reicht - der zweite Server findet den Ordner und legt
    nur sein altes Jar dazu. Gerufen vor dem SchemaLauf (ohne Server) und vor jedem
    Kopieren nach ``plugins/`` (mit Server); wer zuerst kommt, zieht den Abzug.

    Scheitert der Abzug, laeuft der Wechsel trotzdem - aber der Satz sagt es laut.
    Gibt den Satz fuer Konsole/Protokoll ("" = nichts zu tun). Wirft nie.
    """
    try:
        from app.db.session import SessionLocal
        from app.services import datenbanksicherung_service

        with SessionLocal() as db:
            if not lies(db, "jar_abzug"):
                return ""
            behalten = int(lies(db, "jar_abzug_behalten"))
            wurzel = rueckweg_wurzel(db)
        if not neues_jar.is_file():
            return ""
        neu = _abdruck(neues_jar)
        alt_da = altes_jar is not None and altes_jar.is_file()
        if server is not None and not alt_da:
            return ""  # Ersteinrichtung: es gibt keinen Stand, zu dem man zurueckkehrte
        if alt_da and _abdruck(altes_jar) == neu:
            return ""
        vorhanden = sorted(wurzel.glob("*-" + neu[:12])) if wurzel.is_dir() else []
        # WIEDERHOLTER WECHSEL [Pruefer 40]: Hatte ein Server schon einmal von diesem
        # Ordner aus gewechselt und traegt jetzt wieder ein ANDERES Jar (Rueckweg), ist
        # der Abzug darin alt - ein frischer Ordner bekommt einen frischen Abzug.
        ordner = vorhanden[-1] if vorhanden and not _ordner_veraltet(vorhanden[-1], neu) \
            else wurzel / (datetime.now().strftime("%Y%m%d-%H%M%S-%f") + "-" + neu[:12])
        ordner.mkdir(parents=True, exist_ok=True)
        teile: list[str] = []
        if alt_da:
            slug = str(getattr(server, "slug", "") or getattr(server, "id", "server"))
            ziel = ordner / (JAR_ALT_VOR + slug + JAR_ALT_NACH)
            if not ziel.is_file():
                shutil.copy2(altes_jar, ziel)
                teile.append("altes Jar aufgehoben")
        abzug = ordner / RUECKWEG_ABZUG
        fehlt = ordner / RUECKWEG_ABZUG_FEHLT
        if fehlt.is_file():
            # Der erste Versuch scheiterte, und der Wechsel lief weiter [Pruefer 40]:
            # Ein Abzug JETZT truege womoeglich schon das gehobene Schema.
            teile.append("ACHTUNG: KEIN Datenbankabzug von vor dem Wechsel ("
                         + RUECKWEG_ABZUG_FEHLT + ")")
        elif not abzug.is_file():
            ok, satz = datenbanksicherung_service.schreibe_abzug(abzug)
            if not ok:
                fehlt.write_text(str(satz) + "\n", encoding="utf-8", newline="\n")
            teile.append("Datenbankabzug gezogen" if ok
                         else "ACHTUNG: KEIN Datenbankabzug vor dem Plugin-Wechsel - " + satz)
        for alt in sorted(p for p in wurzel.iterdir() if p.is_dir())[:-behalten]:
            shutil.rmtree(alt, ignore_errors=True)
        if not teile:
            return ""
        return " Rueckweg (" + ordner.name + "): " + ", ".join(teile) + "."
    except Exception as fehler:  # noqa: BLE001 - der Wechsel selbst soll laufen
        LOG.warning("Rueckweg vor Jar-Wechsel gescheitert", exc_info=True)
        return " ACHTUNG: Rueckweg vor dem Plugin-Wechsel gescheitert (" + type(fehler).__name__ + ")."


# ------------------------------------------------------------- Startcheck [40a-5]

def _punkt(stufe: str, titel: str, text: str) -> dict[str, str]:
    return {"stufe": stufe, "titel": titel, "text": text}


def _erwartete_spieltabellen() -> list[str]:
    import json

    from app.services.freimarken_einrichtung_service import WURZEL

    try:
        daten = json.loads((Path(WURZEL) / "spielerseite" / "lesrechte.json").read_text(
            encoding="utf-8"))
        return sorted(daten.get("tabellen", {}).keys())
    except (OSError, ValueError):
        return []


def _welten_ohne_anzeigename(config_pfad: Path) -> list[str] | None:
    import yaml

    try:
        daten = yaml.safe_load(config_pfad.read_text(encoding="utf-8", errors="replace"))
    except (OSError, yaml.YAMLError):
        return None
    welten = (daten or {}).get("welten") if isinstance(daten, dict) else None
    if not isinstance(welten, dict):
        return None
    return [str(name) for name, eintrag in welten.items()
            if isinstance(eintrag, dict) and not str(eintrag.get("anzeigename") or "").strip()]


def startcheck(db: Session, server) -> list[dict[str, str]]:
    """Was vor dem ersten Live-Start fehlt - nur lesen, nichts aendern."""
    import json

    from app.services import (freimarken_db_service, global_access_service,
                              properties_service, spielerseite_db_service)

    punkte: list[dict[str, str]] = []
    basis = Path(str(server.base_path))

    # 1. Spielschema: Tabellen und Schemastand.
    erwartet = _erwartete_spieltabellen()
    try:
        zeilen = freimarken_db_service.frage(
            server, "SELECT table_name AS t FROM information_schema.tables"
                    " WHERE table_schema = DATABASE()", grenze=2000)
        da = {str(z.get("t") or z.get("T") or "").lower() for z in zeilen}
        fehlt = [t for t in erwartet if t.lower() not in da]
        stand = "?"
        if "schema_stand" in da:
            stand = str(freimarken_db_service.frage(
                server, "SELECT COALESCE(MAX(schritt), 0) AS s FROM schema_stand")[0]["s"])
        if fehlt:
            punkte.append(_punkt("fehler", "Spielschema",
                                 f"Schemastand {stand}; es fehlen {len(fehlt)} Tabellen, die "
                                 "die Spielerseite liest: " + ", ".join(fehlt[:12])
                                 + (" ..." if len(fehlt) > 12 else "")
                                 + ". Plugin einmal starten (oder SchemaLauf), dann "
                                   "datenbank_einrichten.ps1."))
        else:
            punkte.append(_punkt("ok", "Spielschema", f"Schemastand {stand}, alle "
                                 f"{len(erwartet)} Tabellen der Spielerseite da."))
    except Exception as fehler:  # noqa: BLE001
        punkte.append(_punkt("fehler", "Spielschema", "nicht lesbar: " + str(fehler)[:300]))

    # 2. Spielerseite.
    if not spielerseite_db_service.pfad_zugang().is_file():
        punkte.append(_punkt("warnung", "Spielerseite",
                             "manager_zugang.properties fehlt - datenbank_einrichten.ps1 "
                             "ist noch nicht gelaufen."))
    else:
        ok, satz = spielerseite_db_service.pruefe_verbindung()
        punkte.append(_punkt("ok" if ok else "fehler", "Spielerseite", satz))

    # 3. Anzeigenamen der Welten.
    ohne = _welten_ohne_anzeigename(basis / PLUGIN_CONFIG)
    if ohne is None:
        punkte.append(_punkt("warnung", "Welten", "config.yml fehlt oder ist unlesbar."))
    elif ohne:
        punkte.append(_punkt("warnung", "Welten", "ohne anzeigename: " + ", ".join(ohne)
                             + " - welten.<welt>.anzeigename in config.yml nachtragen."))
    else:
        punkte.append(_punkt("ok", "Welten", "jede Welt hat einen anzeigename."))

    # 4. Op-Liste. Feste Operatoren des Managers kommen jede Minute zurueck.
    try:
        ops = json.loads((basis / "ops.json").read_text(encoding="utf-8"))
    except (OSError, ValueError):
        ops = []
    fest = {str(e.get("identity", "")).lower(): e.get("fest")
            for e in global_access_service.liste(db, "ops")}
    namen = []
    for eintrag in ops if isinstance(ops, list) else []:
        name = str(eintrag.get("name") or "?")
        herkunft = fest.get(name.lower())
        namen.append(name + (" (fest verdrahtet)" if herkunft is True
                             else " (Manager-Liste)" if herkunft is False else ""))
    punkte.append(_punkt("warnung" if namen else "ok", "Operatoren",
                         ("ops.json: " + ", ".join(namen) + ". Vor dem Start pruefen; wer "
                          "in der Op-Liste des Managers steht, kommt nach einem deop "
                          "sofort zurueck - dort zuerst entfernen.") if namen
                         else "ops.json ist leer."))

    # 5. Whitelist, log-ips, Anti-Xray.
    eigenschaften = properties_service.lies_alle(basis / SERVER_PROPERTIES) \
        if (basis / SERVER_PROPERTIES).is_file() else {}
    punkte.append(_punkt("info", "Whitelist",
                         "white-list=" + str(eigenschaften.get("white-list", "?"))
                         + " (fuer eine Whitelist-Phase: true; zur Eroeffnung: false)."))
    namen_ok, namen_schlecht = zerlege_namen(str(lies(db, "probephase_namen")))
    punkte.append(_punkt("info", "Probephase",
                         ("an (" + str(len(namen_ok)) + " Namen)" if lies(db, "probephase")
                          else "aus")
                         + ("; ungueltige Namen ausgelassen: " + ", ".join(namen_schlecht[:10])
                            if namen_schlecht else "")))
    log_ips = eigenschaften.get("log-ips")
    soll = "true" if lies(db, "log_ips") else "false"
    punkte.append(_punkt("ok" if log_ips == soll else "warnung", "log-ips",
                         "log-ips=" + str(log_ips or "nicht gesetzt (Paper: true)")
                         + ("" if log_ips == soll
                            else " - der naechste Start setzt log-ips=" + soll + ".")))
    welt = basis / PAPER_WELT
    xray_an = False
    if welt.is_file():
        import yaml

        try:
            daten = yaml.safe_load(welt.read_text(encoding="utf-8", errors="replace")) or {}
            xray_an = bool(((daten.get("anticheat") or {}).get("anti-xray") or {}).get("enabled"))
        except Exception:  # noqa: BLE001
            xray_an = False
    # Die Hoehe nennen [Pruefer 40]: Ueber max-block-height bleibt jedes Erz sichtbar -
    # Smaragderz liegt meist im Gebirge weit ueber 64.
    hoehe = ("an; versteckt bis max-block-height " + str(lies(db, "anti_xray_hoehe"))
             + " - Erze darueber (Smaragd im Gebirge) bleiben sichtbar, hoeher kostet TPS.")
    punkte.append(_punkt("ok" if xray_an else "warnung", "Anti-Xray",
                         hoehe if xray_an else ("aus - " + (
                             "wird vor dem naechsten Start gesetzt, wenn der Schalter an ist."
                             if welt.is_file() else
                             PAPER_WELT + " fehlt noch: der Manager legt sie vor dem "
                             "ersten Start mit Anti-Xray an, wenn der Schalter an ist."))))
    punkte.append(_punkt("info", "Testdaten",
                         "Live gibt es keine Testdaten (Spieltests liefen auf dem "
                         "Probeserver) - der Manager loescht nichts selbst."))
    punkte += _automatik(basis)
    return punkte


def _automatik(basis: Path) -> list[dict[str, str]]:
    """Der Stand jeder Live-Start-Automatik [E41] - nur lesen."""
    punkte: list[dict[str, str]] = []
    try:
        from app.services import freimarken_einrichtung_service as fe
        from app.services import spielerseite_bereitstellung_service as sb

        stand = sb.repo_stand()
        try:
            plugin = (basis / fe.STAND_DATEI).read_text(encoding="utf-8").strip()
        except OSError:
            plugin = ""
        punkte.append(_punkt("ok" if stand and plugin == stand else "info",
                             "Automatik: Plugin",
                             "Jar auf dem Stand des Managers." if stand and plugin == stand
                             else "neues Jar wird nach dem Update gebaut und vor dem naechsten "
                                  "Start eingelegt (kein Neustart eines laufenden Servers)."))
        letzter = sb.letzter_lauf()
        ok = letzter.get("stand") == stand and letzter.get("ergebnis") == 0
        punkte.append(_punkt("ok" if ok else "warnung", "Automatik: Datenbankrechte",
                             ("Bereitstellung (datenbank_einrichten.ps1 samt rechte_bausteine, "
                              "Caddyfile mit caddy validate) fuer diesen Stand gelungen.") if ok
                             else ("Bereitstellung fuer diesen Stand noch offen oder "
                                   "gescheitert (Code " + str(letzter.get("ergebnis", "?"))
                                   + ", data/logs/spielerseite-bereitstellung.log); laeuft "
                                   "nur, wenn der Manager als SYSTEM laeuft.")))
    except Exception as fehler:  # noqa: BLE001
        punkte.append(_punkt("warnung", "Automatik", "nicht lesbar: " + type(fehler).__name__))
    try:
        from app.core.config import get_settings

        werte = get_settings()
        punkte.append(_punkt("ok" if werte.wiki_startseiten_importieren else "warnung",
                             "Automatik: Team-Wiki",
                             "an - beim Start des Managers fehlende Seiten anlegen, "
                             "unbearbeitete nachziehen." if werte.wiki_startseiten_importieren
                             else "aus (wiki_startseiten_importieren) - nur der Knopf im Wiki."))
        punkte.append(_punkt("ok" if werte.bluemap_einrichten else "warnung",
                             "Automatik: BlueMap",
                             "an - vor jedem Start und alle fuenf Minuten." if
                             werte.bluemap_einrichten else "aus (bluemap_einrichten)."))
    except Exception as fehler:  # noqa: BLE001
        punkte.append(_punkt("warnung", "Automatik", "nicht lesbar: " + type(fehler).__name__))
    try:
        from app.services import live_start_service

        server = type("S", (), {"base_path": str(basis), "name": basis.name})()
        for titel, text in live_start_service.stand(server):
            punkte.append(_punkt("info", "Automatik: " + titel, text))
    except Exception as fehler:  # noqa: BLE001
        punkte.append(_punkt("warnung", "Automatik: Bauseite",
                             "nicht lesbar: " + type(fehler).__name__))
    return punkte


# Die Originale fuer Proben, die den echten Weg pruefen (conftest ersetzt sie).
ORIGINAL = {"sichere_vor_jarwechsel": sichere_vor_jarwechsel, "drehe_log": drehe_log,
            "_starte_meldefaden": _starte_meldefaden}
