from __future__ import annotations

import shutil
import zipfile
from datetime import datetime
from pathlib import Path

from sqlalchemy import desc, select
from sqlalchemy.orm import Session

from app.models.backup import Backup
from app.models.restore_history import RestoreHistory
from app.models.server import Server
from app.services import audit_service, datenbanksicherung_service
from app.services.app_setting_service import get_backup_storage_root
from app.services.log_maske import geschwaerzter_dateistrom, ist_archiv, ist_protokolldatei
from app.services.process_service import is_running, send_console_command, start_server, stop_server


_BACKUP_SCOPES = {"full", "world", "config"}
_PRE_ACTIONS = {"none", "save_all", "stop_start"}

# Welche Umfaenge einen Abzug der PLUGIN-DATENBANK mitnehmen [26.11.2026].
#
# "world" nicht, und das ist kein Vergessen: Eine Weltsicherung meint das
# GELAENDE - Chunks, Gebautes, uid.dat. Die Spielerdaten liegen ganz woanders,
# und wer "nur die Welt" waehlt, hat sich fuer eine schnelle, kleine Sicherung
# entschieden. Die Spalte datenbank_hinweis bleibt dann NULL - "die Frage
# stellte sich nicht".
UMFAENGE_MIT_DATENBANK = {"full", "config"}


def _safe_name(value: str) -> str:
    sanitized = "".join(ch if ch.isalnum() or ch in {"-", "_", "."} else "-" for ch in value.strip())
    sanitized = sanitized.strip("-_.")
    return sanitized or "backup"


def _server_base(server: Server) -> Path:
    path = Path(server.base_path).expanduser().resolve()
    if not path.exists() or not path.is_dir():
        raise ValueError(f"Serverordner nicht gefunden: {path}")
    return path


def _backup_folder_for_server(db: Session, server: Server) -> Path:
    root = get_backup_storage_root(db)
    root.mkdir(parents=True, exist_ok=True)
    target = (root / f"server-{server.id}-{_safe_name(server.slug)}").resolve()
    target.mkdir(parents=True, exist_ok=True)
    return target


def _ohne_manager_ordner(server_base: Path, paths: list[Path]) -> list[Path]:
    """Alles ausser dem Ordner, in dem die Wiederherstellung den Abzug ablegt.

    OHNE DIESEN AUSSCHLUSS WUECHSE JEDE SICHERUNG um den Abzug der vorigen:
    Die Wiederherstellung entpackt ``_manager/freimarken-datenbank.sql`` in
    den Serverordner, und die naechste Vollsicherung nimmt ihn als Datei des
    Servers mit - neben dem frischen Abzug. Nach zehn Laeufen lagen zehn alte
    Abzuege im Archiv, jeder mit allen Spielerdaten.

    AM ENDE DER SAMMLUNG und nicht in einem Zweig: Der Ausschluss gilt fuer
    jeden Umfang, auch fuer den naechsten, den jemand dazubaut.
    """
    ordner = (server_base / datenbanksicherung_service.ORDNER_IM_ARCHIV).resolve()
    behalten = []
    for file in paths:
        try:
            if file.resolve().is_relative_to(ordner):
                continue
        except (OSError, ValueError):
            pass
        behalten.append(file)
    return behalten


def _iter_backup_files(server_base: Path, scope: str) -> list[Path]:
    normalized = scope if scope in _BACKUP_SCOPES else "full"
    paths: list[Path] = []

    if normalized == "full":
        for file in server_base.rglob("*"):
            if file.is_file():
                paths.append(file)
        return _ohne_manager_ordner(server_base, paths)

    if normalized == "world":
        # Den Weltnamen NICHT fest verdrahten: er steht in server.properties (level-name).
        # Mit "world" als Konstante bekam ein Server mit level-name=lobby ein Welt-Backup
        # OHNE eine einzige Weltdatei - und das faellt erst auf, wenn man es braucht.
        from app.services.transfer_service import weltname_aus_ordner

        level = weltname_aus_ordner(server_base)
        candidates = [level, f"{level}_nether", f"{level}_the_end"]
        if level != "world":
            # Eine frueher unter dem Standardnamen angelegte Welt kann noch daneben liegen.
            candidates += ["world", "world_nether", "world_the_end"]
        for name in candidates:
            folder = server_base / name
            if folder.exists() and folder.is_dir():
                for file in folder.rglob("*"):
                    if file.is_file():
                        paths.append(file)
        for config_file in ("server.properties", "eula.txt"):
            file = server_base / config_file
            if file.exists() and file.is_file():
                paths.append(file)
        return _ohne_manager_ordner(server_base, paths)

    # config
    for name in ("config", "plugins", "mods"):
        folder = server_base / name
        if folder.exists() and folder.is_dir():
            for file in folder.rglob("*"):
                if file.is_file():
                    paths.append(file)
    for config_file in (
        "server.properties",
        "eula.txt",
        "whitelist.json",
        "ops.json",
        "banned-players.json",
        "banned-ips.json",
    ):
        file = server_base / config_file
        if file.exists() and file.is_file():
            paths.append(file)
    return _ohne_manager_ordner(server_base, paths)


def _write_zip(server_base: Path, files: list[Path], destination_zip: Path,
               zusatz: dict[str, Path] | None = None) -> tuple[int, int, int]:
    """Schreibt das Archiv. ``zusatz`` sind Dateien AUSSERHALB des Serverordners.

    Der Abzug der Plugin-Datenbank liegt in einem Wegwerfordner, nicht im
    Serverordner - ``relative_to(server_base)`` wuerfe dort. Sein Archivname
    kommt darum als Schluessel herein.
    """
    destination_zip.parent.mkdir(parents=True, exist_ok=True)
    size_bytes = 0
    written_files = 0
    skipped_files = 0
    destination_zip_resolved = destination_zip.resolve()
    with zipfile.ZipFile(destination_zip, mode="w", compression=zipfile.ZIP_DEFLATED) as archive:
        for file in files:
            if not file.exists() or not file.is_file():
                continue
            try:
                file_resolved = file.resolve()
                if file_resolved == destination_zip_resolved:
                    skipped_files += 1
                    continue
                relative = file.relative_to(server_base).as_posix()
                # Gefragt mit dem Archivnamen UND dem AUFGELOESTEN Pfad, wie die
                # Dateiansicht (file_service.ist_serverprotokoll): rglob folgt einer
                # Junction, und crash-reports/ laege sonst unter einem anderen Namen
                # roh im Archiv.
                try:
                    aufgeloest = file_resolved.relative_to(server_base.resolve()).as_posix()
                except ValueError:
                    aufgeloest = file_resolved.name
                # ZUERST DIE ARCHIVFRAGE, wie beim Dateidownload [01.12.2026, Gutachten r1
                # Fund 1]: Ein Archiv geht Byte fuer Byte hinein. Zeilenweise durch die
                # Schwaerzung wurde eine ungepackt gespeicherte .zip in logs/ (oder eine
                # x.log.zip irgendwo) mit jeder Zeile, die wie ein Code aussah, kuerzer -
                # Pruefsumme und Groessen stimmten nicht mehr, und nach dem
                # Wiederherstellen liess sie sich nicht mehr oeffnen. Ein Log IN einem
                # Archiv kommt damit roh in die Sicherung. Das ist derselbe Kreis wie
                # bei Dateidownload und Logseite: Ein Archiv gibt es dort nur mit dem
                # Recht, Dateien zu bearbeiten, und die Sicherung herunterladen darf
                # seit Punkt 36 auch nur, wer dieses Recht hat.
                archiv = ist_archiv(relative) or ist_archiv(aufgeloest)
                if not archiv and (ist_protokolldatei(relative)
                                   or ist_protokolldatei(aufgeloest)):
                    # Protokolle geschwaerzt, wie auf jedem anderen Weg hinaus: In
                    # latest.log steht ein nicht eingeloester Gutscheincode im Klartext
                    # (Fund nB-2, Lobby ohne Plugin), und die Sicherung liegt dauerhaft
                    # auf der NAS. Ein Log, das kein Archiv ist, bekommt auch mit
                    # Dateirecht niemand roh (Dateidownload und Logseite schwaerzen fuer
                    # jeden). EINE Regel - ist_protokolldatei wie bei Dateiansicht und
                    # Dateidownload; ein gepacktes Log (.log.gz, .log.1.gz) wird
                    # entpackt, geschwaerzt und wieder gepackt. Alles andere geht Byte
                    # fuer Byte hinein.
                    eintrag = zipfile.ZipInfo.from_file(file_resolved, arcname=relative)
                    eintrag.compress_type = zipfile.ZIP_DEFLATED
                    with archive.open(eintrag, "w", force_zip64=True) as ziel:
                        for stueck in geschwaerzter_dateistrom(file_resolved):
                            ziel.write(stueck)
                else:
                    archive.write(file_resolved, arcname=relative)
                try:
                    size_bytes += file_resolved.stat().st_size
                except OSError:
                    pass
                written_files += 1
            except (OSError, ValueError):
                skipped_files += 1
                continue
        for archivname, quelle in (zusatz or {}).items():
            try:
                archive.write(quelle.resolve(), arcname=archivname)
                size_bytes += quelle.stat().st_size
                written_files += 1
            except (OSError, ValueError):
                # GEZAEHLT und nicht verschwiegen: Ein Abzug, der nicht ins
                # Archiv kam, ist genau der Fall, in dem die Sicherung
                # vollstaendig AUSSIEHT und keine ist.
                skipped_files += 1
                continue
    return size_bytes, written_files, skipped_files


def list_backups_for_server(db: Session, server_id: int) -> list[Backup]:
    return list(
        db.scalars(
            select(Backup)
            .where(Backup.server_id == server_id)
            .order_by(desc(Backup.created_at))
        ).all()
    )


def list_restore_history_for_server(db: Session, server_id: int) -> list[RestoreHistory]:
    return list(
        db.scalars(
            select(RestoreHistory)
            .where(RestoreHistory.server_id == server_id)
            .order_by(desc(RestoreHistory.restored_at))
        ).all()
    )


def get_backup(db: Session, backup_id: int) -> Backup | None:
    return db.get(Backup, backup_id)


def create_backup(
    db: Session,
    *,
    server: Server,
    initiated_by_user_id: int | None,
    backup_scope: str = "full",
    pre_action: str = "none",
    backup_type: str = "manual",
    custom_name: str | None = None,
) -> Backup:
    scope = backup_scope.strip().lower() if backup_scope else "full"
    if scope not in _BACKUP_SCOPES:
        raise ValueError("Ungueltiger Backup-Scope. Erlaubt: full/world/config.")
    action = pre_action.strip().lower() if pre_action else "none"
    if action not in _PRE_ACTIONS:
        raise ValueError("Ungueltige Backup-Pre-Action. Erlaubt: none/save_all/stop_start.")

    base = _server_base(server)
    now = datetime.now()
    backup_label = _safe_name(custom_name or f"{server.slug}-{scope}-{now:%Y%m%d-%H%M%S}")
    target_dir = _backup_folder_for_server(db, server)
    zip_path = (target_dir / f"{backup_label}.zip").resolve()

    backup = Backup(
        server_id=server.id,
        backup_name=backup_label,
        backup_type=backup_type,
        storage_path=str(zip_path),
        created_by_user_id=initiated_by_user_id,
        status="running",
    )
    db.add(backup)
    db.commit()
    db.refresh(backup)

    was_running = is_running(server.id)
    previous_status = server.status
    try:
        server.status = "backup_running"
        db.add(server)
        db.commit()

        if was_running and action == "save_all":
            send_console_command(db, server, "save-all flush", initiated_by_user_id)
        if was_running and action == "stop_start":
            stop_server(db, server, initiated_by_user_id, force=False)

        files = _iter_backup_files(base, scope)
        # Falls Backup-Zielordner innerhalb des Serverordners liegt, Ziel-Dateien ausschliessen.
        target_dir = zip_path.parent.resolve()
        if target_dir.is_relative_to(base):
            files = [f for f in files if not f.is_relative_to(target_dir)]
        if not files:
            raise ValueError("Keine Dateien fuer dieses Backup gefunden.")

        # DER ABZUG DER PLUGIN-DATENBANK [26.11.2026]. Sie liegt nicht im
        # Serverordner, und darum lag sie bis heute in keiner Sicherung.
        #
        # EIN FEHLSCHLAG HIER LAESST DIE SICHERUNG GELINGEN, und das ist eine
        # Entscheidung: Eine Dateisicherung ohne Datenbank ist viel besser als
        # keine. Sie darf nur nicht AUSSEHEN wie eine vollstaendige - dafuer
        # steht der Satz in backup.datenbank_hinweis, und der Betreiber liest
        # ihn in der Liste.
        zusatz: dict[str, Path] = {}
        hinweis: str | None = None
        wegwerf: Path | None = None
        if scope in UMFAENGE_MIT_DATENBANK:
            import tempfile

            wegwerf = Path(tempfile.mkdtemp(prefix="mcm-dbabzug-"))
            abzug = wegwerf / "freimarken-datenbank.sql"
            gelungen, hinweis = datenbanksicherung_service.schreibe_abzug(
                abzug)
            if gelungen:
                zusatz[datenbanksicherung_service.NAME_IM_ARCHIV] = abzug

        try:
            size_bytes, written_files, skipped_files = _write_zip(
                base, files, zip_path, zusatz)
        finally:
            # DER ABZUG LIEGT DANACH NUR NOCH IM ARCHIV: Ein vergessener
            # Wegwerfordner traegt alle Spielerdaten im Klartext, und zwar
            # dort, wo niemand ihn sucht.
            if wegwerf is not None:
                shutil.rmtree(wegwerf, ignore_errors=True)
        if written_files <= 0:
            raise ValueError("Keine lesbaren Dateien fuer dieses Backup gefunden.")

        backup.size_bytes = size_bytes
        backup.datenbank_hinweis = hinweis
        backup.status = "success"
        db.add(backup)
        db.commit()
        db.refresh(backup)

        audit_service.log_action(
            db,
            action="backup.create",
            user_id=initiated_by_user_id,
            server_id=server.id,
            details=(
                f"backup_id={backup.id} scope={scope} pre_action={action} "
                f"size={size_bytes} written={written_files} skipped={skipped_files}"
                # Der Satz gehoert MIT ins Protokoll: Wer in drei Monaten
                # fragt, ob eine Sicherung die Datenbank hatte, liest hier
                # nach - und nicht in einer Spalte, die inzwischen ueberschrieben
                # sein kann.
                + (f" datenbank={hinweis}" if hinweis else "")
            ),
        )
        return backup
    except Exception as exc:
        backup.status = "error"
        backup.size_bytes = None
        db.add(backup)
        db.commit()
        raise ValueError(f"Backup fehlgeschlagen: {exc}") from exc
    finally:
        if action == "stop_start" and was_running and not is_running(server.id):
            start_server(db, server, initiated_by_user_id)
        if server.status == "backup_running":
            server.status = previous_status if previous_status != "backup_running" else "stopped"
            db.add(server)
            db.commit()


def delete_backup(db: Session, *, backup: Backup, initiated_by_user_id: int | None) -> None:
    path = Path(backup.storage_path).expanduser().resolve()
    # Die ZIP-Datei nur entfernen, wenn KEINE andere Backup-Zeile mehr darauf zeigt.
    # Beim Server-Duplizieren werden Backups nur als Pointer (gleicher storage_path) uebernommen -
    # ein Loeschen des Klons (oder der Quelle) darf die noch referenzierte Datei nicht mitloeschen.
    other = db.scalars(
        select(Backup).where(
            Backup.storage_path == backup.storage_path,
            Backup.id != backup.id,
        )
    ).first()
    if other is None and path.exists() and path.is_file():
        path.unlink()

    audit_service.log_action(
        db,
        action="backup.delete",
        user_id=initiated_by_user_id,
        server_id=backup.server_id,
        details=f"backup_id={backup.id} name={backup.backup_name}",
    )
    db.delete(backup)
    db.commit()


def _clear_directory_contents(target: Path) -> None:
    for child in target.iterdir():
        if child.is_dir():
            shutil.rmtree(child)
        else:
            child.unlink()


def restore_backup(
    db: Session,
    *,
    server: Server,
    backup: Backup,
    initiated_by_user_id: int | None,
    stop_if_running: bool = True,
    start_after_restore: bool = False,
    notes: str | None = None,
) -> RestoreHistory:
    path = Path(backup.storage_path).expanduser().resolve()
    if not path.exists() or not path.is_file():
        raise ValueError("Backup-Datei nicht gefunden.")

    was_running = is_running(server.id)
    if was_running and not stop_if_running:
        raise ValueError("Server laeuft noch. Fuer Restore muss der Server gestoppt sein.")

    restore_row = RestoreHistory(
        server_id=server.id,
        backup_id=backup.id,
        restored_by_user_id=initiated_by_user_id,
        status="running",
        notes=notes,
    )
    db.add(restore_row)
    db.commit()
    db.refresh(restore_row)

    base = _server_base(server)
    previous_status = server.status
    try:
        server.status = "backup_running"
        db.add(server)
        db.commit()

        if was_running:
            stop_server(db, server, initiated_by_user_id, force=False)

        temp_dir = (base.parent / f".restore_tmp_{server.id}_{int(datetime.now().timestamp())}").resolve()
        if temp_dir.exists():
            shutil.rmtree(temp_dir)
        temp_dir.mkdir(parents=True, exist_ok=True)

        try:
            with zipfile.ZipFile(path, mode="r") as archive:
                archive.extractall(temp_dir)

            _clear_directory_contents(base)

            for item in temp_dir.iterdir():
                destination = base / item.name
                shutil.move(str(item), str(destination))
        finally:
            if temp_dir.exists():
                shutil.rmtree(temp_dir, ignore_errors=True)

        # DER ABZUG WIRD NICHT EINGESPIELT, und der Grund steht im Kopf von
        # datenbanksicherung_service: Das Schema gehoert ALLEN Servern
        # gemeinsam. Ein Wiederherstellen, das es stillschweigend
        # ueberschreibt, nimmt dem zweiten Server seinen Stand, waehrend der
        # Betreiber den ersten zurueckholt.
        #
        # GENANNT WIRD ER ABER: Eine Datei, die niemand erwaehnt, findet
        # niemand - und dann glaubt der Betreiber, die Datenbank sei mit
        # zurueckgekommen.
        liegt = base / datenbanksicherung_service.NAME_IM_ARCHIV
        if liegt.is_file():
            befehl = datenbanksicherung_service.einspielbefehl(str(liegt))
            restore_row.notes = ((notes or "")
                                 + " | Die Plugin-Datenbank wurde NICHT eingespielt"
                                   " - sie gehoert allen Servern gemeinsam. Der"
                                   " Abzug liegt in "
                                 + datenbanksicherung_service.NAME_IM_ARCHIV
                                 + (". Einspielen mit: " + befehl
                                    if befehl else "."))

        restore_row.status = "success"
        db.add(restore_row)
        db.commit()
        db.refresh(restore_row)

        if start_after_restore and (was_running or stop_if_running):
            start_server(db, server, initiated_by_user_id)

        audit_service.log_action(
            db,
            action="backup.restore",
            user_id=initiated_by_user_id,
            server_id=server.id,
            details=f"backup_id={backup.id} start_after_restore={start_after_restore}",
        )
        return restore_row
    except Exception as exc:
        restore_row.status = "error"
        restore_row.notes = (notes or "") + f" | Fehler: {exc}"
        db.add(restore_row)
        db.commit()
        raise ValueError(f"Restore fehlgeschlagen: {exc}") from exc
    finally:
        if server.status == "backup_running":
            server.status = previous_status if previous_status != "backup_running" else "stopped"
            db.add(server)
            db.commit()
