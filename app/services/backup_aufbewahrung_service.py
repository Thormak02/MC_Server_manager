"""Aufbewahrungsregeln fuer Sicherungen, je Server [11.12.2026].

Alte Sicherungen fressen den Platz auf dem Sicherungsziel (oft die NAS). Die Regel
sagt, welche bleiben; alles andere loescht der Manager nach jeder gelungenen
Sicherung (und auf Knopfdruck).

VORGABE AUS: Ohne ausdrueckliches Einschalten wird NICHTS geloescht. Eine
Loeschregel, die von selbst greift, kostet beim ersten Irrtum die Sicherung,
die man gerade gebraucht haette.

Behalten wird die VEREINIGUNG aus
  - den N neuesten,
  - je Tag die neueste, fuer die letzten D Tage mit einer Sicherung,
  - je Kalenderwoche die neueste, fuer die letzten W Wochen mit einer Sicherung.
Tage und Wochen in ORTSZEIT: created_at steht als UTC in der Datenbank, und eine
Sicherung um 00:30 Uhr gehoert zum neuen Tag, nicht zum alten.

NIE geloescht werden:
  - die neueste gelungene Sicherung des Servers (gleich welchen Typs),
  - alles, was nicht "success" ist (laufend, Fehler) und alles, was gerade
    geschrieben wird,
  - Typen, die die Regel nicht einschliesst (Vorgabe: nur geplante),
  - Sicherungen mit Restore-Historie (sonst verschwaende deren Eintrag mit).

NAS-ZIEL: delete_backup loescht die Zeile auch, wenn die Datei fehlt. Ist das Ziel
gerade nicht erreichbar, saehe JEDE Datei "fehlend" aus - die Zeilen waeren weg,
die Dateien verwaist. Darum vor dem Lauf eine Schreibprobe aufs Ziel, und je
Sicherung muss ihr Ordner erreichbar sein; sonst wird sie uebersprungen.

Gespeichert als AppSetting (JSON) - keine neue Tabelle.
"""

from __future__ import annotations

import json
import logging
import threading
from dataclasses import asdict, dataclass, field
from datetime import datetime, timezone
from pathlib import Path

from sqlalchemy import select
from sqlalchemy.orm import Session

from app.models.app_setting import AppSetting
from app.models.backup import Backup
from app.models.server import Server

_LOG = logging.getLogger(__name__)
_SCHLOSS = threading.Lock()

SCHLUESSEL = "backup_aufbewahrung_server_{}"
TYPEN = ("scheduled", "manual", "auto")
TYPEN_TEXT = {
    "scheduled": "geplante (Zeitplan)",
    "manual": "manuelle",
    "auto": "automatische (z. B. vor einer Welt-Uebernahme)",
}
VORGABE_TYPEN = ("scheduled",)
_HOECHSTWERT = 1000


@dataclass
class Regel:
    aktiv: bool = False
    neueste: int = 0
    taeglich: int = 0
    woechentlich: int = 0
    typen: list[str] = field(default_factory=lambda: list(VORGABE_TYPEN))

    def text(self) -> str:
        teile = []
        if self.neueste:
            teile.append(f"{self.neueste} neueste")
        if self.taeglich:
            teile.append(f"{self.taeglich} taeglich")
        if self.woechentlich:
            teile.append(f"{self.woechentlich} woechentlich")
        return " + ".join(teile) or "keine"


@dataclass
class Ergebnis:
    geloescht: list[str] = field(default_factory=list)
    uebersprungen: list[tuple[str, str]] = field(default_factory=list)
    meldung: str = ""


# ------------------------------------------------------------ Regel laden/sichern

def _zahl(roh, name: str) -> int:
    try:
        wert = int(str(roh).strip() or "0")
    except (TypeError, ValueError):
        raise ValueError(f"{name}: bitte eine ganze Zahl angeben.") from None
    if wert < 0 or wert > _HOECHSTWERT:
        raise ValueError(f"{name}: erlaubt sind 0 bis {_HOECHSTWERT}.")
    return wert


def regel_aus_eingabe(*, aktiv: bool, neueste, taeglich, woechentlich,
                      typen) -> Regel:
    regel = Regel(
        aktiv=bool(aktiv),
        neueste=_zahl(neueste, "Neueste behalten"),
        taeglich=_zahl(taeglich, "Taeglich behalten"),
        woechentlich=_zahl(woechentlich, "Woechentlich behalten"),
        typen=[t for t in TYPEN if t in set(typen or [])],
    )
    pruefe(regel)
    return regel


def pruefe(regel: Regel) -> None:
    if not regel.aktiv:
        return
    if regel.neueste + regel.taeglich + regel.woechentlich <= 0:
        raise ValueError("Eine eingeschaltete Regel braucht mindestens eine Zahl "
                         "groesser 0 - sonst bliebe nur die neueste Sicherung.")
    if not regel.typen:
        raise ValueError("Mindestens eine Art von Sicherungen auswaehlen.")


def lade_regel(db: Session, server_id: int) -> Regel:
    zeile = db.scalar(select(AppSetting).where(
        AppSetting.key == SCHLUESSEL.format(server_id)))
    if zeile is None or not (zeile.value or "").strip():
        return Regel()
    try:
        roh = json.loads(zeile.value)
        regel = Regel(
            aktiv=bool(roh.get("aktiv", False)),
            neueste=max(0, int(roh.get("neueste", 0) or 0)),
            taeglich=max(0, int(roh.get("taeglich", 0) or 0)),
            woechentlich=max(0, int(roh.get("woechentlich", 0) or 0)),
            typen=[t for t in TYPEN if t in set(roh.get("typen") or [])],
        )
        pruefe(regel)
        return regel
    except Exception:  # noqa: BLE001
        # Eine kaputte Regel loescht NICHTS - sie gilt als ausgeschaltet.
        _LOG.warning("Aufbewahrungsregel fuer Server %s unlesbar - gilt als aus.",
                     server_id)
        return Regel()


def speichere_regel(db: Session, server_id: int, regel: Regel) -> None:
    pruefe(regel)
    wert = json.dumps(asdict(regel), separators=(",", ":"))
    schluessel = SCHLUESSEL.format(server_id)
    zeile = db.scalar(select(AppSetting).where(AppSetting.key == schluessel))
    if zeile is None:
        db.add(AppSetting(key=schluessel, value=wert))
    else:
        zeile.value = wert
        db.add(zeile)
    db.commit()


def entferne_regel(db: Session, server_id: int) -> None:
    zeile = db.scalar(select(AppSetting).where(
        AppSetting.key == SCHLUESSEL.format(server_id)))
    if zeile is not None:
        db.delete(zeile)
        db.commit()


# ------------------------------------------------------------ Auswahl (rein)

def _ortszeit(wert: datetime) -> datetime:
    """created_at kommt aus SQLite naiv zurueck, steht aber als UTC drin."""
    if wert.tzinfo is None:
        wert = wert.replace(tzinfo=timezone.utc)
    return wert.astimezone()


def zu_loeschen(backups: list[Backup], regel: Regel, *,
                laufend: set[int] | frozenset[int] = frozenset(),
                geschuetzt: set[int] | frozenset[int] = frozenset()) -> list[Backup]:
    """Welche Sicherungen die Regel loeschen wuerde - neueste zuerst.

    Rein: liest nur die Zeilen, fasst nichts an. Auch fuer die Vorschau einer
    AUSGESCHALTETEN Regel nutzbar (dann zeigt die Seite "wenn eingeschaltet").

    ``geschuetzt``: zaehlen normal mit, fallen aber nie - Sicherungen mit
    Restore-Historie (deren Eintraege verschwaenden per CASCADE mit).
    """
    gelungen = [b for b in backups
                if b.status == "success" and b.id not in laufend
                and b.created_at is not None]
    gelungen.sort(key=lambda b: (_ortszeit(b.created_at), b.id), reverse=True)
    if not gelungen:
        return []
    if regel.neueste + regel.taeglich + regel.woechentlich <= 0:
        return []   # ohne Zahl keine Regel - nichts loeschen

    erlaubt = set(regel.typen)
    kandidaten = [b for b in gelungen if b.backup_type in erlaubt]
    behalten: set[int] = {gelungen[0].id}
    if kandidaten:
        behalten.add(kandidaten[0].id)
    for b in kandidaten[:regel.neueste]:
        behalten.add(b.id)

    tage: set = set()
    wochen: set = set()
    for b in kandidaten:
        zeit = _ortszeit(b.created_at)
        tag = zeit.date()
        if tag not in tage:
            tage.add(tag)
            if len(tage) <= regel.taeglich:
                behalten.add(b.id)
        woche = tuple(zeit.isocalendar())[:2]
        if woche not in wochen:
            wochen.add(woche)
            if len(wochen) <= regel.woechentlich:
                behalten.add(b.id)

    return [b for b in kandidaten if b.id not in behalten and b.id not in geschuetzt]


def _alle_backups(db: Session, server_id: int) -> list[Backup]:
    return list(db.scalars(select(Backup).where(Backup.server_id == server_id)).all())


def _mit_restore_historie(db: Session, backups: list[Backup]) -> set[int]:
    """Sicherungen, aus denen schon wiederhergestellt wurde. Der Fremdschluessel
    restore_history.backup_id loescht per CASCADE - die Automatik nahm sonst der
    Restore-Historie still ihre Eintraege. Von Hand loeschen geht weiter."""
    from app.models.restore_history import RestoreHistory

    ids = [b.id for b in backups]
    if not ids:
        return set()
    return set(db.scalars(select(RestoreHistory.backup_id).where(
        RestoreHistory.backup_id.in_(ids))).all())


def _laufend() -> set[int]:
    try:
        from app.services import backup_auftrag_service

        return backup_auftrag_service.laufende_backup_ids()
    except Exception:  # noqa: BLE001
        return set()


def vorschau(db: Session, server_id: int, regel: Regel | None = None) -> list[Backup]:
    regel = regel if regel is not None else lade_regel(db, server_id)
    alle = _alle_backups(db, server_id)
    return zu_loeschen(alle, regel, laufend=_laufend(),
                       geschuetzt=_mit_restore_historie(db, alle))


# ------------------------------------------------------------ Anwenden

def _ziel_erreichbar(db: Session) -> bool:
    from app.services import central_storage_service
    from app.services.app_setting_service import get_backup_storage_root

    try:
        return central_storage_service.is_usable(get_backup_storage_root(db))
    except Exception:  # noqa: BLE001
        return False


def anwenden(db: Session, server: Server, *, user_id: int | None = None,
             ausloeser: str = "automatisch", fertig_id: int | None = None,
             nur_ids: set[int] | None = None) -> Ergebnis:
    """Loescht, was die GESPEICHERTE Regel nicht behaelt. Ausgeschaltet: nichts.

    ``fertig_id``: die eben gelungene Sicherung. Ihr Hintergrundauftrag steht in
    diesem Moment noch auf "packen" - ohne Ausnahme zaehlte sie als laufend, und
    es bliebe eine Sicherung zu viel stehen.

    ``nur_ids`` (Knopf "Jetzt anwenden"): die Sicherungen, die die Seite dem
    Betreiber zur Bestaetigung GEZEIGT hat. Geloescht wird nur die Schnittmenge
    mit der gespeicherten Regel - zeigte die Seite eine Vorschau ungespeicherter
    Werte oder einen aelteren Stand, faellt nichts, was er nicht gesehen hat.
    """
    ergebnis = Ergebnis()
    regel = lade_regel(db, server.id)
    if not regel.aktiv:
        ergebnis.meldung = "Aufbewahrung ist ausgeschaltet - nichts geloescht."
        return ergebnis

    with _SCHLOSS:
        laufend = _laufend() - ({fertig_id} if fertig_id is not None else set())
        alle = _alle_backups(db, server.id)
        weg = zu_loeschen(alle, regel, laufend=laufend,
                          geschuetzt=_mit_restore_historie(db, alle))
        if nur_ids is not None:
            weg = [b for b in weg if b.id in nur_ids]
        if not weg:
            ergebnis.meldung = "Nichts zu loeschen."
            return ergebnis
        if not _ziel_erreichbar(db):
            ergebnis.uebersprungen = [(b.backup_name, "Sicherungsziel nicht erreichbar")
                                      for b in weg]
            ergebnis.meldung = ("Sicherungsziel nicht erreichbar (NAS?) - nichts "
                                "geloescht, damit keine Dateien verwaisen.")
            _LOG.warning("Aufbewahrung Server %s: Ziel nicht erreichbar.", server.id)
            return ergebnis

        from app.services import backup_service

        grund = f"aufbewahrung[{regel.text()}] {ausloeser}".replace(" ", "_")
        for b in weg:
            name = b.backup_name
            try:
                ordner = Path(b.storage_path).expanduser().parent
                if not ordner.is_dir():
                    ergebnis.uebersprungen.append((name, "Ordner nicht erreichbar"))
                    continue
                backup_service.delete_backup(db, backup=b, initiated_by_user_id=user_id,
                                             grund=grund)
                ergebnis.geloescht.append(name)
            except Exception as exc:  # noqa: BLE001 - eine Datei haelt die anderen nicht auf
                db.rollback()
                ergebnis.uebersprungen.append((name, str(exc) or exc.__class__.__name__))

    teile = [f"{len(ergebnis.geloescht)} alte Sicherung(en) geloescht"]
    if ergebnis.uebersprungen:
        teile.append(f"{len(ergebnis.uebersprungen)} uebersprungen")
    ergebnis.meldung = ", ".join(teile) + "."
    return ergebnis


def nach_sicherung(db: Session, server: Server, *,
                   fertig_id: int | None = None) -> Ergebnis:
    return anwenden(db, server, user_id=None, ausloeser="nach_sicherung",
                    fertig_id=fertig_id)
