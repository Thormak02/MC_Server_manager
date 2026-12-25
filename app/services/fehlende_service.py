"""Mods, die ein Modpack verlangt und die weder CurseForge noch Modrinth herausgibt.

``merke`` haelt nach dem Import fest, was fehlt und was von Modrinth kam. Solange eine Pflicht-Mod
fehlt, haelt ``start_server`` jeden Start an - auch Autostart, Aufwecken und Zeitplan, denn ein
Pack ohne sie startet nicht oder laesst niemanden hinein. Der Betreiber laedt die Dateien selbst
und zieht sie in den Manager; ``nimm_datei`` nimmt nur an, was auf der Liste steht. Oder er
startet trotzdem (``gib_frei``).

Wer die Datei auf anderem Weg in den Ordner legt, wird ebenso erkannt (``pruefe_ordner``).
"""
from __future__ import annotations

import hashlib
import logging
import os
import re
import uuid
from dataclasses import asdict
from datetime import datetime, timezone
from pathlib import Path

from sqlalchemy import delete, select
from sqlalchemy.orm import Session

from app.models.fehlender_inhalt import FehlenderInhalt
from app.models.installed_content import InstalledContent
from app.models.server import Server

LOG = logging.getLogger(__name__)
HOECHSTENS = 1024 ** 3          # Eine Mod ist nie groesser; der Weg ist nicht fuer Welten.


class NichtGesucht(ValueError):
    """Die Datei steht auf keiner Liste. ``fast``: die Zeile, zu der nur der Name passt."""

    def __init__(self, satz: str, fast: FehlenderInhalt | None = None) -> None:
        super().__init__(satz)
        self.fast = fast


def zeile(gesucht, *, pflicht: bool, weg: str = "") -> dict[str, object]:
    """Ein Eintrag fuer ``merke`` aus modrinth_ersatz_service.Gesucht."""
    return {**asdict(gesucht), "pflicht": pflicht, "weg": weg}


def merke(db: Session, server: Server, zeilen: list[dict[str, object]]) -> None:
    """Die Liste dieses Imports. Sie ersetzt die vorige: Es gilt, was das neue Pack verlangt.
    Ohne commit - der Aufrufer schreibt sie zusammen mit dem Rest oder gar nicht."""
    db.execute(delete(FehlenderInhalt).where(FehlenderInhalt.server_id == server.id))
    jetzt = datetime.now(timezone.utc)
    for z in zeilen:
        db.add(FehlenderInhalt(
            server_id=server.id, content_type=str(z["content_type"]),
            name=(str(z["name"]) or "CurseForge-Projekt " + str(z["projekt_id"]))[:255],
            fassung=str(z["fassung"])[:255], datei=str(z["datei"])[:255],
            sha1=str(z["sha1"])[:40], groesse=int(z["groesse"] or 0), link=str(z["link"])[:512],
            projekt_id=str(z["projekt_id"])[:64], datei_id=str(z["datei_id"])[:64],
            pflicht=bool(z["pflicht"]), weg=str(z["weg"]), angelegt_am=jetzt))


def vergiss(db: Session, server_id: int) -> None:
    db.execute(delete(FehlenderInhalt).where(FehlenderInhalt.server_id == server_id))


def alle(db: Session, server_id: int) -> list[FehlenderInhalt]:
    return list(db.scalars(select(FehlenderInhalt).where(FehlenderInhalt.server_id == server_id)
                           .order_by(FehlenderInhalt.pflicht.desc(), FehlenderInhalt.name)))


def offene(db: Session, server_id: int) -> list[FehlenderInhalt]:
    return [z for z in alle(db, server_id) if not z.weg]


def ansicht(db: Session, server: Server) -> dict[str, object] | None:
    """Fuer die Karte auf der Serverseite; ``None``, wenn es nichts zu sagen gibt."""
    if not alle(db, server.id):
        return None
    pruefe_ordner(db, server)
    zeilen = alle(db, server.id)
    offen = [z for z in zeilen if not z.weg]
    return {"offen": offen, "sperrt": any(z.pflicht and not z.freigegeben for z in offen),
            "gleich": [z for z in zeilen if z.weg == "gleich"],
            "version": [z for z in zeilen if z.weg == "version"],
            "von_hand": [z for z in zeilen if z.weg in ("hochgeladen", "andere")]}


def startsperre(db: Session, server: Server) -> str:
    """Leer = darf starten. Sonst der Satz fuer den, der es versucht hat."""
    if not any(z.pflicht and not z.freigegeben for z in offene(db, server.id)):
        return ""
    pruefe_ordner(db, server)
    fehlt = [z for z in offene(db, server.id) if z.pflicht and not z.freigegeben]
    if not fehlt:
        return ""
    namen = ", ".join(z.name for z in fehlt[:3]) + (" und weitere" if len(fehlt) > 3 else "")
    wort = "Eine Mod fehlt" if len(fehlt) == 1 else f"{len(fehlt)} Mods fehlen"
    return (f"{wort} noch: {namen}. Lade sie auf der Seite Details hoch oder starte dort "
            "trotzdem.")


def gib_frei(db: Session, server: Server) -> int:
    zeilen = [z for z in offene(db, server.id) if not z.freigegeben]
    for z in zeilen:
        z.freigegeben = True
    db.commit()
    return len(zeilen)


# ------------------------------------------------------------------ Dateien erkennen

def _ordner(server: Server, content_type: str) -> Path:
    from app.services.content_service import _target_dir

    return _target_dir(server, content_type)


def _sha1(pfad: Path) -> str:
    h = hashlib.sha1()
    with pfad.open("rb") as datei:
        for stueck in iter(lambda: datei.read(1 << 20), b""):
            h.update(stueck)
    return h.hexdigest()


def _name_norm(name: str) -> str:
    """``mod (1).jar`` ist dieselbe Datei wie ``mod.jar`` - so nennt der Browser die zweite."""
    return re.sub(r"\s*\(\d+\)(?=\.[a-z0-9]+$)", "", Path(name or "").name.strip().lower())


def _passend(zeilen: list[FehlenderInhalt], name: str, sha1: str, groesse: int
             ) -> tuple[FehlenderInhalt | None, FehlenderInhalt | None]:
    """(passt, passt nur dem Namen nach)."""
    treffer = next((z for z in zeilen if z.sha1 and z.sha1 == sha1), None)
    if treffer is not None:
        return treffer, None
    gleich = next((z for z in zeilen if z.datei and _name_norm(z.datei) == _name_norm(name)), None)
    # Ohne Summe von CurseForge bleibt nur Name und Groesse.
    if gleich is not None and not gleich.sha1 and gleich.groesse in (0, groesse):
        return gleich, None
    return None, gleich


def _hake_ab(db: Session, server: Server, z: FehlenderInhalt, pfad: Path, weg: str,
             user_id: int | None) -> None:
    from app.services import modpack_update_service as mus

    z.weg = weg
    db.execute(delete(InstalledContent).where(InstalledContent.server_id == server.id,
                                              InstalledContent.file_name == pfad.name))
    db.add(InstalledContent(
        server_id=server.id, provider_name="curseforge", content_type=z.content_type,
        external_project_id=z.projekt_id, external_version_id=z.datei_id if weg != "andere" else "",
        name=z.name, version_label=z.fassung or None, file_name=pfad.name,
        installed_by_user_id=user_id))
    # Sie gehoert zum Pack: Das naechste Update raeumt sie weg, statt nach ihr zu fragen.
    basis = Path(server.base_path).expanduser().resolve()
    bestand = mus.lies_manifest(basis)
    if bestand is not None:
        try:
            bestand[pfad.resolve().relative_to(basis).as_posix()] = mus._summe(pfad)
            mus.schreibe_manifest(basis, bestand, version_id=mus.manifest_version(basis))
        except (OSError, ValueError):
            LOG.warning("Bestandsliste nicht ergaenzt", exc_info=True)
    db.commit()


def pruefe_ordner(db: Session, server: Server) -> int:
    """Liegt eine gesuchte Datei schon im Ordner? Gelesen wird nur, was nach Name oder Groesse
    in Frage kommt."""
    erkannt = 0
    for z in offene(db, server.id):
        try:
            ordner = _ordner(server, z.content_type)
            if not ordner.is_dir():
                continue
            for pfad in ordner.iterdir():
                if not pfad.is_file() or pfad.name.endswith(".teil"):
                    continue
                groesse = pfad.stat().st_size
                name_passt = z.datei and _name_norm(pfad.name) == _name_norm(z.datei)
                if not name_passt and not (z.sha1 and z.groesse and groesse == z.groesse):
                    continue
                passt, _fast = _passend([z], pfad.name, _sha1(pfad) if z.sha1 else "", groesse)
                if passt is not None:
                    _hake_ab(db, server, z, pfad, "hochgeladen", None)
                    erkannt += 1
                    break
        except (OSError, ValueError):
            LOG.warning("Ordner von Server %s nicht geprueft", server.id, exc_info=True)
    return erkannt


def bereit(server: Server) -> str:
    """Darf gerade jemand Dateien in mods legen? Leer = ja, sonst der Grund."""
    from app.services import modpack_update_service as mus
    from app.services import process_service

    if process_service.is_running(server.id) or server.status in {
            "running", "starting", "stopping", "restarting", "backup_running", "provisioning"}:
        return "Der Server arbeitet gerade. Stoppe ihn, dann lade die Mod hoch."
    if mus.laeuft(server.id):
        return "Gerade wird das Modpack eingespielt. Bitte warte einen Moment."
    return ""


def nimm_datei(db: Session, server: Server, halb: Path, name: str, *, trotzdem: bool,
               user_id: int | None) -> FehlenderInhalt:
    """Eine fertig hochgeladene Datei (``halb``) an ihren Platz bringen - oder abweisen."""
    zeilen = offene(db, server.id)
    passt, fast = _passend(zeilen, name, _sha1(halb), halb.stat().st_size)
    weg = "hochgeladen"
    if passt is None:
        if fast is None:
            raise NichtGesucht(f"{Path(name).name} steht nicht auf der Liste.")
        if not trotzdem:
            raise NichtGesucht(
                f"{Path(name).name} heißt richtig, ist aber eine andere Fassung als die, die das "
                "Pack verlangt.", fast)
        passt, weg = fast, "andere"
    from app.services.content_service import _safe_file_name

    ziel = _ordner(server, passt.content_type) / _safe_file_name(passt.datei or name)
    ziel.parent.mkdir(parents=True, exist_ok=True)
    os.replace(halb, ziel)
    _hake_ab(db, server, passt, ziel, weg, user_id)
    return passt


def zwischenablage(server: Server) -> Path:
    """Wohin eine Datei waehrend des Hochladens kommt - gleiches Laufwerk, kein Mod-Name."""
    ordner = _ordner(server, "mod")
    ordner.mkdir(parents=True, exist_ok=True)
    return ordner / f"{uuid.uuid4().hex}.teil"


def versuche_erneut(db: Session, server: Server, user_id: int | None) -> tuple[int, int]:
    """Alles Offene noch einmal laden. Rueckgabe: (geschafft, noch offen)."""
    from app.services import content_service, modrinth_ersatz_service

    geschafft = 0
    for z in offene(db, server.id):
        gesucht = None
        try:
            eintrag = content_service.install_curseforge(
                db, server, int(z.projekt_id), int(z.datei_id), z.content_type, user_id,
                resolve_dependencies=False, enforce_compatibility=False)
            _hake_ab(db, server, z, _ordner(server, z.content_type) / eintrag.file_name,
                     "hochgeladen", user_id)
            geschafft += 1
            continue
        except content_service.CurseforgeNichtLadbar as fehler:
            gesucht = fehler.gesucht
        except Exception:  # noqa: BLE001 - bleibt offen
            db.rollback()
            LOG.warning("Erneuter Versuch fuer %s gescheitert", z.name, exc_info=True)
            continue
        if modrinth_ersatz_service.ersetze(db, server, gesucht, user_id=user_id, zeile=z):
            geschafft += 1
    return geschafft, len(offene(db, server.id))
