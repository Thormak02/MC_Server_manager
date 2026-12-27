"""Die Uebersicht des Freimarken-Bereichs (/freimarken) [R62].

Vier Teile, alle vom Nutzer gewaehlt: Status und Steuerung, was zu tun ist, die
Betriebslage, Spielzahlen. Jede Zahl wird EINZELN und fehlertolerant geholt: Was nicht
lesbar ist, steht als "nicht erreichbar" da - nie als 0, denn "0 offene Meldungen" hiesse,
es gebe nichts zu tun.

WAS WER SIEHT folgt der Zielseite: Bestellungen und Betrieb ab Admin (shop.py,
freimarken.py), alles aus der Spieldatenbank nur mit Sicht auf den Server - dieselben Zahlen
stehen auf Konten, Strafen und Vorgaenge, die ein Moderator schon immer lesen darf.

ZWEI FREMDE DATENBANKEN (Spiel, Spielerseite) koennen haengen. Darum fragt je Datenbank ein
eigener Faden, beide zugleich, und die Seite wartet hoechstens FRIST_SEKUNDEN auf sie. Die
erste Frage ist jeweils eine Probe: Antwortet die Datenbank nicht, wird keine zweite
gestellt - fuenf Fristen hintereinander waeren sonst vierzig Sekunden. Eine Datenbank, die
gehaengt hat, wird RUHE_SEKUNDEN lang nicht noch einmal gefragt.
"""
from __future__ import annotations

import logging
import threading
import time
from collections.abc import Callable
from contextlib import AbstractContextManager, nullcontext
from datetime import datetime, timezone
from types import SimpleNamespace
from typing import Any

from sqlalchemy import select
from sqlalchemy.orm import Session

from app.core.constants import UserRole
from app.core.permissions import has_minimum_role
from app.models.backup import Backup

LOG = logging.getLogger(__name__)

FRIST_SEKUNDEN = 4.0
RUHE_SEKUNDEN = 20.0
# Ab hier gilt eine gescheiterte Frage als "haengt" - eine Absage in Millisekunden (falsches
# Kennwort, keine config.yml) kostet nichts und darf beim naechsten Laden neu versucht werden.
HAENGT_AB_SEKUNDEN = 1.0

NICHT_ERREICHBAR = "nicht erreichbar"
UNBEKANNT = "unbekannt"

_SCHLOSS = threading.Lock()
_RUHT_BIS: dict[str, tuple[float, str]] = {}
# server_id -> (wann, offene Punkte): der letzte Startcheck. Nur im Speicher - nach einem
# Neustart des Managers steht dort wieder "noch nicht geprueft".
_STARTCHECK: dict[int, tuple[datetime, int]] = {}


# ------------------------------------------------------------------ Startcheck

def merke_startcheck(server_id: int, punkte: list[dict[str, str]]) -> None:
    """Das Ergebnis fuer die Uebersicht aufheben. Der Startcheck selbst laeuft nur auf
    Knopfdruck (Start und Wartung) - fuer eine Uebersicht ist er zu teuer."""
    offen = sum(1 for p in punkte if p.get("stufe") in ("fehler", "warnung"))
    with _SCHLOSS:
        _STARTCHECK[int(server_id)] = (datetime.now(timezone.utc), offen)


# ------------------------------------------------------------------ Fremde Datenbanken

# Eine Datenbank: ein Rahmen (Zugang oeffnen) und die Fragen, die erste heisst "probe".
Block = tuple[Callable[[], AbstractContextManager], dict[str, Callable[[], Any]]]


def _merke_stoerung(fehler: Exception, name: str, ablage: dict[str, Any]) -> None:
    """Nur die Saetze der eigenen Dienste gehen an die Seite; eine fremde Meldung koennte
    eine Adresse mit Kennwort tragen."""
    from app.services.freimarken_db_service import FreimarkenDbFehler
    from app.services.spielerseite_db_service import SpielerseiteDbFehler

    bekannt = isinstance(fehler, (FreimarkenDbFehler, SpielerseiteDbFehler))
    if not bekannt:
        LOG.warning("Übersicht: %s nicht lesbar (%s)", name, type(fehler).__name__)
    ablage.setdefault("stoerung", str(fehler) if bekannt else "Nicht lesbar.")


def _frage_block(block: Block, ablage: dict[str, Any]) -> None:
    """Die Fragen der Reihe nach. Scheitert der Rahmen, die Probe oder haengt eine Frage,
    ist Schluss; eine einzelne fehlende Tabelle kostet nur ihre eigene Zahl."""
    rahmen, fragen = block
    beginn = time.monotonic()
    try:
        with rahmen():
            for name, hole in fragen.items():
                if name != "probe" and time.monotonic() - beginn > FRIST_SEKUNDEN:
                    return   # die Seite wartet laengst nicht mehr
                begonnen = time.monotonic()
                try:
                    ablage[name] = hole()
                except Exception as fehler:  # noqa: BLE001 - eine Kachel reisst nie die Seite mit
                    _merke_stoerung(fehler, name, ablage)
                    if name == "probe" or time.monotonic() - begonnen > HAENGT_AB_SEKUNDEN:
                        return
    except Exception as fehler:  # noqa: BLE001
        _merke_stoerung(fehler, "Zugang", ablage)


def _frage_datenbanken(bloecke: dict[str, Block]) -> dict[str, dict]:
    """Je Datenbank ein Faden, alle zugleich, mit EINER gemeinsamen Frist."""
    ablagen: dict[str, dict[str, Any]] = {}
    faeden: list[tuple[str, threading.Thread, float]] = []
    jetzt = time.monotonic()
    for schluessel, block in bloecke.items():
        with _SCHLOSS:
            ruht_bis, grund = _RUHT_BIS.get(schluessel, (0.0, ""))
        if jetzt < ruht_bis:
            ablagen[schluessel] = {"stoerung": grund}
            continue
        ablagen[schluessel] = {}

        def lauf(schluessel: str = schluessel, block: Block = block) -> None:
            beginn = time.monotonic()
            _frage_block(block, ablagen[schluessel])
            if "probe" not in ablagen[schluessel] \
                    and time.monotonic() - beginn > HAENGT_AB_SEKUNDEN:
                _lass_ruhen(schluessel, ablagen[schluessel].get("stoerung", ""))

        faden = threading.Thread(target=lauf, daemon=True, name="uebersicht-" + schluessel)
        faden.start()
        faeden.append((schluessel, faden, jetzt))
    raus: dict[str, dict] = {}
    for schluessel, faden, beginn in faeden:
        faden.join(max(0.0, FRIST_SEKUNDEN - (time.monotonic() - beginn)))
        if faden.is_alive():
            satz = f"Die Datenbank antwortet nicht innerhalb von {FRIST_SEKUNDEN:.0f} Sekunden."
            _lass_ruhen(schluessel, satz)
            raus[schluessel] = {**ablagen[schluessel], "stoerung": satz}
    # Eine KOPIE: Der Faden, der die Frist gerissen hat, schreibt noch in seine Ablage.
    return {s: raus.get(s) or dict(a) for s, a in ablagen.items()}


def _lass_ruhen(schluessel: str, grund: str) -> None:
    with _SCHLOSS:
        _RUHT_BIS[schluessel] = (time.monotonic() + RUHE_SEKUNDEN, grund)


def _offene_berichte(server: Any) -> int:
    # Eigene Sitzung: Die Abfragen laufen in einem Faden neben der Seite.
    from app.db.session import SessionLocal
    from app.services import fehlerbericht_service

    with SessionLocal() as db:
        return fehlerbericht_service.offene_zahl(db, server)


def _spielblock(server: Any) -> Block:
    from app.services import (freimarken_db_service, freimarken_moderation_service,
                              freimarken_spieldaten_service, freimarken_vorgaenge_service)

    return (lambda: freimarken_db_service.ein_zugang(server), {
        "probe": lambda: freimarken_db_service.frage(server, "SELECT 1 AS eins", grenze=1),
        "moderation": lambda: freimarken_moderation_service.zahlen(server),
        "vorgaenge": lambda: freimarken_vorgaenge_service.offene_zahlen(server),
        "fehlerberichte": lambda: _offene_berichte(server),
        "spieler": lambda: freimarken_spieldaten_service.spielerzahl(server),
        "besitz": lambda: freimarken_spieldaten_service.zusammenfassung(server),
    })


# ------------------------------------------------------------------ Die vier Teile

def _status(db: Session, user: Any, server: Any) -> dict[str, Any]:
    from app.services import process_service, wartung_service
    from app.services.freimarken_leiste_service import zustand
    from app.services.server_service import can_control_server

    try:
        process_service.refresh_runtime_states(db, [server])
        db.refresh(server)
    except Exception:  # noqa: BLE001 - dann steht der letzte bekannte Stand da
        LOG.exception("Übersicht: Laufstatus nicht abgeglichen")
        db.rollback()
    try:
        spieler, hoechstens = process_service.get_player_counts(server)
    except Exception:  # noqa: BLE001
        spieler, hoechstens = None, None
    eigener = process_service.is_running(server.id)
    laeuft = eigener or server.status in ("running", "starting", "restarting", "stopping")
    if laeuft and not eigener:
        # Der Prozess gehoert nicht diesem Manager (Manager neu gestartet, von Hand
        # gestartet): get_player_counts sagt dann fest 0 - wahr ist "weiss ich nicht".
        spieler = None
    return {**zustand(server), "laeuft": laeuft, "spieler": spieler, "hoechstens": hoechstens,
            "version": f"{server.server_type} {server.mc_version}",
            "in_wartung": wartung_service.in_wartung(server),
            "darf_steuern": can_control_server(db, user, server)}


def _zeile(name: str, wert: Any, ziel: str, *, sonst: str = NICHT_ERREICHBAR) -> dict[str, Any]:
    """Eine Zeile unter "Was zu tun ist". ``wert`` None heisst: nicht zu erfahren."""
    return {"name": name, "ziel": ziel, "bekannt": wert is not None,
            "wert": wert if wert is not None else sonst, "wartet": bool(wert)}


def _aufgaben(db: Session, rolle: str, server: Any, spiel: dict,
              seite: dict) -> list[dict[str, Any]]:
    from app.services import shop_service
    from app.services.shop_takt_service import offene_bestellungen

    zeilen: list[dict[str, Any]] = []
    if has_minimum_role(rolle, UserRole.ADMIN.value):
        # Der Zwischenwert des Takts. None heisst: Takt aus, noch kein Lauf seit dem Start
        # des Managers oder stehengeblieben - "aus" steht nur da, wenn er wirklich aus ist.
        grund = "kein aktueller Wert" if shop_service.takt_an(db) else "Shop-Takt aus"
        zeilen.append(_zeile("Offene Bestellungen", offene_bestellungen(), "/bestellungen",
                             sonst=f"{UNBEKANNT} ({grund})"))
    zeilen.append(_zeile("Entbannungsanträge", seite.get("entbannungen"), "/entbannungen"))
    if server is not None:
        basis = f"/freimarken/{server.id}/"
        vorgaenge = spiel.get("vorgaenge") or {}
        zeilen += [
            _zeile("Meldungen von Spielern",
                   (spiel.get("moderation") or {}).get("meldungen_offen"), basis + "strafen"),
            _zeile("Fehlerberichte", spiel.get("fehlerberichte"), "/fehlerberichte"),
            _zeile("Streitfälle", vorgaenge.get("streitfaelle"), basis + "vorgaenge"),
            _zeile("Gedenk-Anträge", vorgaenge.get("gedenken"), basis + "vorgaenge"),
        ]
    return zeilen


def _ortszeit(wert: datetime) -> str:
    """Zeitpunkte des Managers stehen in UTC, SQLite gibt sie ohne Kennzeichen zurueck."""
    if wert.tzinfo is None:
        wert = wert.replace(tzinfo=timezone.utc)
    return wert.astimezone().strftime("%d.%m.%Y %H:%M")


def _backup(db: Session, server: Any) -> tuple[str, str]:
    abfrage = select(Backup).where(Backup.server_id == server.id).order_by(
        Backup.created_at.desc(), Backup.id.desc()).limit(1)
    letztes = db.scalar(abfrage.where(Backup.status != "running"))
    gelungen = db.scalar(abfrage.where(Backup.status == "success"))
    if gelungen is None:
        return "noch keins" + (" - das letzte ist gescheitert" if letztes else ""), "warnung"
    text = _ortszeit(gelungen.created_at)
    if letztes is not None and letztes.id != gelungen.id and letztes.status == "error":
        return text + " - das letzte ist gescheitert", "warnung"
    return text, "ok"


def _probephase(db: Session) -> tuple[str, str]:
    from app.services import betrieb_service

    if not betrieb_service.lies(db, "probephase"):
        return "aus", "ok"
    namen, _ = betrieb_service.zerlege_namen(str(betrieb_service.lies(db, "probephase_namen")))
    return f"an - {len(namen)} Namen auf der Liste", "info"


def _wartung(server: Any) -> tuple[str, str]:
    # Nicht wartung_service.uebersicht: Die rechnet waehrend der Pause den Hash der Welt.
    from app.services import wartung_service

    if not wartung_service.in_wartung(server):
        return "nein", "ok"
    phase = str((wartung_service.lies_zustand(server) or {}).get("phase") or "")
    return (wartung_service.PHASEN.get(phase, "Zustand unlesbar"),
            "warnung" if phase in ("", "fehler") else "info")


def _startcheck(server: Any) -> tuple[str, str]:
    with _SCHLOSS:
        gemerkt = _STARTCHECK.get(server.id)
    if gemerkt is None:
        return "noch nicht geprüft", "info"
    wann, offen = gemerkt
    stand = " (Stand " + _ortszeit(wann) + ")"
    return ("keine" + stand, "ok") if not offen else (str(offen) + stand, "warnung")


def _betriebslage(db: Session, rolle: str, server: Any) -> list[dict[str, str]]:
    betrieb = "/freimarken/betrieb"
    teile: list[tuple[str, str, Callable[[], tuple[str, str]]]] = []
    if has_minimum_role(rolle, UserRole.ADMIN.value):
        teile += [("Probephase", betrieb, lambda: _probephase(db)),
                  ("Wartungspause", betrieb, lambda: _wartung(server))]
    teile.append(("Letztes Backup", f"/servers/{server.id}/backups",
                  lambda: _backup(db, server)))
    if has_minimum_role(rolle, UserRole.ADMIN.value):
        teile.append(("Offene Punkte vor der Eröffnung", betrieb + "?pruefen=1",
                      lambda: _startcheck(server)))
    zeilen = []
    for name, ziel, hole in teile:
        try:
            text, stufe = hole()
        except Exception:  # noqa: BLE001 - eine Zeile reisst nie die Seite mit
            LOG.exception("Übersicht: %s nicht lesbar", name)
            text, stufe = "nicht lesbar", "warnung"
        zeilen.append({"name": name, "ziel": ziel, "text": text, "stufe": stufe})
    return zeilen


def _tausender(zahl: Any) -> str:
    return f"{int(zahl):,}".replace(",", ".")


def _spielzahlen(server: Any, spiel: dict) -> list[dict[str, Any]]:
    from app.services.freimarken_spieldaten_service import ARTEN

    besitz = spiel.get("besitz")
    parzellen = geld = None
    if besitz is not None:
        # Nur die Art "parzelle": Eine Zeile je Rasterfeld, das jemandem gehoert. Die Zeile
        # eines zusammengelegten Grundstuecks zaehlte seine Felder sonst doppelt.
        parzellen = sum(int(z.get("zahl") or 0) for z in besitz["nach_art"]
                        if z.get("art") == ARTEN["parzelle"])
        geld = besitz["mark_gesamt"]
    basis = f"/freimarken/{server.id}/"
    return [{"name": name, "ziel": basis + ziel, "zusatz": zusatz, "bekannt": wert is not None,
             "wert": _tausender(wert) + einheit if wert is not None else NICHT_ERREICHBAR}
            for name, wert, einheit, ziel, zusatz in (
                ("Spieler", spiel.get("spieler"), "", "konten", "waren je auf dem Server"),
                ("Belegte Parzellen", parzellen, "", "besitz", ""),
                ("Geld im Umlauf", geld, " Mark", "konten", "Spieler und Stadtkassen"))]


# ------------------------------------------------------------------ Zusammen

def sammle(db: Session, user: Any) -> dict[str, Any]:
    """Alles fuer die Seite. Wirft nicht, nur weil eine fremde Datenbank steht."""
    from app.services import entbannung_service
    from app.services.server_service import can_view_server, freimarken_server_liste

    alle = freimarken_server_liste(db)
    der_eine = alle[0] if alle else None
    server = der_eine if der_eine is not None and can_view_server(db, user, der_eine) else None
    status = _status(db, user, server) if server is not None else None

    bloecke: dict[str, Block] = {
        "seite": (nullcontext, {"probe": entbannung_service.offene_zahl})}
    if server is not None:
        # Eine Abschrift ohne Sitzung: Die Faeden duerfen das ORM-Objekt nicht anfassen.
        bloecke["spiel"] = _spielblock(SimpleNamespace(
            id=server.id, name=server.name, slug=server.slug, base_path=server.base_path))
    ergebnis = _frage_datenbanken(bloecke)
    seite = {"entbannungen": ergebnis["seite"].get("probe"),
             "stoerung": ergebnis["seite"].get("stoerung", "")}
    spiel = ergebnis.get("spiel", {})

    return {
        "server": server,
        "gibt_es": der_eine is not None,
        "darf_einrichten": user.role == UserRole.SUPER_ADMIN.value,
        "weitere": [s for s in alle[1:] if can_view_server(db, user, s)],
        "status": status,
        "aufgaben": _aufgaben(db, user.role, server, spiel, seite),
        "aufgaben_stoerung": seite["stoerung"],
        "lage": _betriebslage(db, user.role, server) if server is not None else [],
        "spielzahlen": _spielzahlen(server, spiel) if server is not None else [],
        "spiel_stoerung": spiel.get("stoerung", ""),
    }
