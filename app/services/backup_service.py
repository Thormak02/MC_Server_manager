from __future__ import annotations

import shutil
import threading
import zipfile
from datetime import datetime
from pathlib import Path

from sqlalchemy import desc, select
from sqlalchemy.orm import Session

from app.models.backup import Backup
from app.models.restore_history import RestoreHistory
from app.models.server import Server
from app.services import audit_service, benachrichtigung_service, datenbanksicherung_service
from app.services.app_setting_service import get_backup_storage_root
from app.services.log_maske import geschwaerzter_dateistrom, ist_archiv, ist_protokolldatei
from app.services.process_service import is_running, send_console_command, start_server, stop_server


_BACKUP_SCOPES = {"full", "world", "config"}
_PRE_ACTIONS = {"none", "save_all", "stop_start"}

# ZEILEN, DIE GERADE GESCHRIEBEN WERDEN - aus JEDEM Weg (Hintergrund, Zeitplan,
# Uebernahme, KI, JSON-API) [11.12.2026, Pruefer B36]. Ohne dieses Register galt
# eine synchrone Sicherung auf der Seite als "unterbrochen", und delete_backup
# liess die Zeile loeschen, waehrend ihr ZIP noch wuchs.
_SCHREIBT_SCHLOSS = threading.Lock()
_SCHREIBT: set[int] = set()


def schreibende_backup_ids() -> set[int]:
    with _SCHREIBT_SCHLOSS:
        return set(_SCHREIBT)


def _freier_zip_pfad(db: Session, ordner: Path, name: str) -> Path:
    """Ein ZIP-Pfad, den weder eine Datei noch eine Zeile belegt [11.12.2026].

    zipfile "w" kuerzt eine vorhandene Datei sofort: Zweimal "pre-update" (oder ein
    Zeitplan mit festem Namen) ueberschrieb die aeltere Sicherung, und deren
    success-Zeile zeigte danach auf das neue (oder bei Abbruch ein halbes) Archiv.
    Die Zeilenpruefung zaehlt mit, weil Klone dieselben Pfade teilen.
    """
    for nummer in range(1, 10000):
        stamm = name if nummer == 1 else f"{name}-{nummer}"
        pfad = (ordner / f"{stamm}.zip").resolve()
        belegt = db.scalar(select(Backup.id).where(Backup.storage_path == str(pfad)))
        if not pfad.exists() and belegt is None:
            return pfad
    raise ValueError("Kein freier Dateiname für dieses Backup - bitte anderen Namen wählen.")


def _kein_hintergrundlauf(server_id: int) -> None:
    """Wirft ValueError, solange fuer den Server eine Hintergrund-Sicherung laeuft."""
    from app.services import backup_auftrag_service

    if backup_auftrag_service.laeuft(server_id):
        raise ValueError("Es läuft gerade eine Sicherung dieses Servers - bitte "
                         "warten, bis sie fertig ist.")


class BackupAbgebrochen(Exception):
    """Der Betreiber hat die laufende Sicherung abgebrochen.

    KEIN ValueError: _write_zip faengt ValueError je Datei als "uebersprungen" -
    ein Abbruch muss durch die Schleife hindurch bis create_backup.
    """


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
    from app.services.code_geheimnis_service import ist_geheimnisdatei
    from app.services.manager_ordner import ALLE
    from app.services.modpack_update_service import ABLAGE

    # Papierkorb, Vorgemerktes und halbe Uploads: Muell und Dinge, die noch gar nicht gelten.
    eigene = [server_base / name for name in ALLE]
    # Die Ablage alter Packdateien (modpack_update_service) ist selbst schon eine Kopie: Mit
    # ihr laege jeder Mod-Satz bis zu dreimal in jeder Sicherung.
    ablage = server_base / ABLAGE
    ordner = (server_base / datenbanksicherung_service.ORDNER_IM_ARCHIV).resolve()
    behalten = []
    for file in paths:
        # [S48] Das Codegeheimnis nie in eine Sicherung: Daneben liegt der Abzug der
        # Datenbank, und beides zusammen machte die Codes wieder durchprobierbar. Nach einer
        # Wiederherstellung legt der Live-Start es aus data/freimarken/ wieder hin.
        if ist_geheimnisdatei(file) or file.is_relative_to(ablage) \
                or any(file.is_relative_to(o) for o in eigene):
            continue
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
               zusatz: dict[str, Path] | None = None,
               fortschritt=None, abbruch=None) -> tuple[int, int, int]:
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
        for nummer, file in enumerate(files):
            # Fortschritt VOR der Datei: "nummer" Dateien sind erledigt. Ein Abbruch
            # greift zwischen zwei Dateien - eine grosse Datei mitten im Schreiben
            # laesst sich nicht sauber unterbrechen.
            if fortschritt is not None:
                fortschritt.datei(nummer)
            if abbruch is not None and abbruch.is_set():
                raise BackupAbgebrochen("Sicherung abgebrochen.")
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
    if fortschritt is not None:
        fortschritt.datei(len(files))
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
    fortschritt=None,
    abbruch=None,
) -> Backup:
    """``fortschritt``/``abbruch`` kommen nur vom Hintergrundlauf
    (backup_auftrag_service); alle anderen Wege rufen ohne sie und laufen wie
    bisher."""
    scope = backup_scope.strip().lower() if backup_scope else "full"
    if scope not in _BACKUP_SCOPES:
        raise ValueError("Ungültiger Backup-Scope. Erlaubt: full/world/config.")
    action = pre_action.strip().lower() if pre_action else "none"
    if action not in _PRE_ACTIONS:
        raise ValueError("Ungültige Backup-Pre-Action. Erlaubt: none/save_all/stop_start.")

    base = _server_base(server)
    from app.services import modpack_update_service

    if modpack_update_service.laeuft(server.id):
        raise ValueError("Das Modpack wird gerade aktualisiert - bitte danach sichern.")
    from app.services import explorer_transfer_service

    if explorer_transfer_service.entpackt_gerade(server.id):
        raise ValueError("Gerade wird ein ZIP entpackt - bitte danach sichern.")
    # Sonst laege nach einem Abriss ein halb getauschtes Pack in der Sicherung.
    if not is_running(server.id):
        modpack_update_service.raeume_vor_dem_start(db, server)
    if fortschritt is None:
        # Zeitplan, Uebernahme, KI und die JSON-API laufen synchron - waehrend
        # eines Hintergrundlaufs schriebe sonst ein zweiter Lauf daneben, und
        # beide setzten sich server.status gegenseitig zurueck.
        _kein_hintergrundlauf(server.id)
    now = datetime.now()
    backup_label = _safe_name(custom_name or f"{server.slug}-{scope}-{now:%Y%m%d-%H%M%S}")
    target_dir = _backup_folder_for_server(db, server)
    zip_path = _freier_zip_pfad(db, target_dir, backup_label)
    backup_label = zip_path.stem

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
    if fortschritt is not None:
        fortschritt.angelegt(backup)

    was_running = is_running(server.id)
    previous_status = server.status
    # Als Wert gemerkt: Nach einem Abbruch ist die Zeile geloescht, und backup.id
    # liesse sich im finally nicht mehr lesen.
    register_id = backup.id
    try:
        with _SCHREIBT_SCHLOSS:
            _SCHREIBT.add(register_id)
        server.status = "backup_running"
        db.add(server)
        db.commit()

        if fortschritt is not None:
            fortschritt.phase("vorbereiten")
        if was_running and action == "save_all":
            send_console_command(db, server, "save-all flush", initiated_by_user_id)
        if was_running and action == "stop_start":
            stop_server(db, server, initiated_by_user_id, force=False)

        if fortschritt is not None:
            fortschritt.phase("sammeln")
        files = _iter_backup_files(base, scope)
        # Falls Backup-Zielordner innerhalb des Serverordners liegt, Ziel-Dateien ausschliessen.
        target_dir = zip_path.parent.resolve()
        if target_dir.is_relative_to(base):
            files = [f for f in files if not f.is_relative_to(target_dir)]
        if not files:
            raise ValueError("Keine Dateien für dieses Backup gefunden.")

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
        if abbruch is not None and abbruch.is_set():
            raise BackupAbgebrochen("Sicherung abgebrochen.")
        if scope in UMFAENGE_MIT_DATENBANK:
            import tempfile

            if fortschritt is not None:
                fortschritt.phase("datenbank")
            wegwerf = Path(tempfile.mkdtemp(prefix="mcm-dbabzug-"))
            abzug = wegwerf / "freimarken-datenbank.sql"
            gelungen, hinweis = datenbanksicherung_service.schreibe_abzug(
                abzug)
            if gelungen:
                zusatz[datenbanksicherung_service.NAME_IM_ARCHIV] = abzug
            # DAS SCHEMA DER SPIELERSEITE [40a-1]: Bestellungen und
            # Vertragserklaerungen, beides aufbewahrungspflichtig. NUR bei einem
            # Freimarken-Server - die Bestelldaten (Mail, Name) gehoeren nicht in
            # die Sicherung eines fremden Servers. Ohne Spielerseite (None) kein
            # Satz; sonst haengt der Satz am Hinweis des Plugin-Abzugs.
            #
            # NICHT IN DIE ZIP [Pruefer 40, hoch]: Die Zip laedt jeder mit
            # Dateirecht auf DIESEN Server herunter, und nach einer
            # Wiederherstellung laege der Abzug im Serverordner. Kundendaten
            # sieht im Manager erst ein Admin (/bestellungen). Darum liegt der
            # Abzug NEBEN der Zip im Sicherungsspeicher, ohne Web-Download.
            if getattr(server, "freimarken_enabled", False):
                seite_ok, seite_satz = (
                    datenbanksicherung_service.schreibe_abzug_spielerseite(
                        seitenabzug_pfad(zip_path)))
                if seite_satz:
                    hinweis = ((hinweis + " ") if hinweis else "") + seite_satz

        try:
            if fortschritt is not None:
                fortschritt.dateien(files)
                fortschritt.phase("packen")
            size_bytes, written_files, skipped_files = _write_zip(
                base, files, zip_path, zusatz, fortschritt=fortschritt,
                abbruch=abbruch)
        finally:
            # DER ABZUG LIEGT DANACH NUR NOCH IM ARCHIV: Ein vergessener
            # Wegwerfordner traegt alle Spielerdaten im Klartext, und zwar
            # dort, wo niemand ihn sucht.
            if wegwerf is not None:
                shutil.rmtree(wegwerf, ignore_errors=True)
        if written_files <= 0:
            raise ValueError("Keine lesbaren Dateien für dieses Backup gefunden.")

        backup.uebersprungen = skipped_files      # nur im Speicher, fuer den Aufrufer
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
        # AUFBEWAHRUNG an EINER Stelle: Hier laufen alle Wege vorbei - manuell,
        # Zeitplan, Uebernahme, KI. Ein Fehler darin laesst die Sicherung
        # gelingen; sie ist geschrieben und gebucht.
        try:
            from app.services import backup_aufbewahrung_service

            backup_aufbewahrung_service.nach_sicherung(db, server, fertig_id=backup.id)
        except Exception:  # noqa: BLE001
            import logging

            logging.getLogger(__name__).exception(
                "Aufbewahrung nach Sicherung %s fehlgeschlagen", backup.id)
        benachrichtigung_service.melde_ereignis(
            db, "backup_fertig", "Backup fertig: " + server.name,
            f"{backup.backup_name}, {size_bytes / 1048576:.0f} MB.")
        return backup
    except BackupAbgebrochen:
        # Abgebrochen ist kein Fehler: Die halbe ZIP kommt weg (sie ist nach dem
        # with in _write_zip geschlossen), die Zeile auch - eine Sicherung, die
        # es nicht gibt, soll nicht in der Liste stehen. Das Protokoll behaelt sie.
        try:
            teil = Path(backup.storage_path)
            andere = db.scalars(select(Backup).where(
                Backup.storage_path == backup.storage_path,
                Backup.id != backup.id)).first()
            if andere is None and teil.is_file():
                teil.unlink()
            if andere is None:
                _loesche_seitenabzug(teil)
        except OSError:
            pass
        audit_service.log_action(
            db,
            action="backup.cancel",
            user_id=initiated_by_user_id,
            server_id=server.id,
            details=f"backup_id={backup.id} name={backup.backup_name} scope={scope}",
        )
        db.delete(backup)
        db.commit()
        raise
    except Exception as exc:
        # Eine gescheiterte Sicherung behaelt keinen Seitenabzug [Pruefer 40]: Er
        # stuende ohne Zeile, die ihn nennt, im Speicher.
        _loesche_seitenabzug(zip_path)
        backup.status = "error"
        backup.size_bytes = None
        db.add(backup)
        db.commit()
        # Ohne den Grund: Er kann Pfade nennen, und ntfy ist ein fremder Dienst.
        benachrichtigung_service.melde_ereignis(
            db, "backup_fehler", "Backup fehlgeschlagen: " + server.name,
            f"{backup.backup_name} wurde nicht fertig. Der Grund steht im Manager unter Backups.")
        fehler = ValueError(f"Backup fehlgeschlagen: {exc}")
        fehler.gemeldet = True      # der Zeitplan meldet sonst selbst (schedule_service)
        raise fehler from exc
    finally:
        with _SCHREIBT_SCHLOSS:
            _SCHREIBT.discard(register_id)
        if action == "stop_start" and was_running and not is_running(server.id):
            # Wiederanlauf, kein Start von Hand: in einer Wartungspause bleibt er aus [R58].
            start_server(db, server, initiated_by_user_id, von_hand=False)
        if server.status == "backup_running":
            server.status = previous_status if previous_status != "backup_running" else "stopped"
            db.add(server)
            db.commit()


SEITENABZUG_ENDUNG = ".spielerseite.sql"


def seitenabzug_pfad(zip_pfad) -> Path:
    """Wo der Abzug der Spielerseite zu einer Sicherung liegt: NEBEN der Zip [40a-1].

    Nicht im Archiv: Die Zip darf laden, wer Dateirecht auf den Server hat - die
    Bestelldaten sieht im Manager erst ein Admin. Kein Web-Weg fuehrt zu dieser Datei.
    """
    pfad = Path(str(zip_pfad))
    return pfad.with_name(pfad.stem + SEITENABZUG_ENDUNG)


def _loesche_seitenabzug(zip_pfad) -> None:
    try:
        seitenabzug_pfad(zip_pfad).unlink(missing_ok=True)
    except OSError:
        pass


def delete_backup(db: Session, *, backup: Backup, initiated_by_user_id: int | None,
                  grund: str | None = None) -> None:
    from app.services import backup_auftrag_service

    if backup.id in backup_auftrag_service.laufende_backup_ids():
        raise ValueError("Diese Sicherung wird gerade geschrieben - erst abbrechen "
                         "oder warten.")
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
    if other is None:
        _loesche_seitenabzug(path)

    audit_service.log_action(
        db,
        action="backup.delete",
        user_id=initiated_by_user_id,
        server_id=backup.server_id,
        details=f"backup_id={backup.id} name={backup.backup_name}"
                + (f" grund={grund}" if grund else ""),
    )
    db.delete(backup)
    db.commit()


def _clear_directory_contents(target: Path) -> None:
    """Der Papierkorb bleibt: Was jemand geloescht hat, holt er auch nach einer
    Wiederherstellung noch zurueck. Vorgemerktes galt dem alten Stand und geht."""
    from app.services.manager_ordner import PAPIERKORB

    for child in target.iterdir():
        if child.name == PAPIERKORB:
            continue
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
    # Ein Restore leert den Serverordner - waehrend eine Sicherung ihn liest,
    # wuerde sie still unvollstaendig und trotzdem "success".
    _kein_hintergrundlauf(server.id)
    from app.services.manager_ordner import ist_manager_ordner
    from app.services.server_service import is_active_duplication_source

    if is_active_duplication_source(server.id):
        raise ValueError("An den Dateien dieses Servers wird gerade gearbeitet (Kopie, "
                         "Übernahme oder Modpack-Update) - bitte warten.")

    was_running = is_running(server.id)
    if was_running and not stop_if_running:
        raise ValueError("Server läuft noch. Für Restore muss der Server gestoppt sein.")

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
                if ist_manager_ordner(item.name):
                    continue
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
                                   " - sie gehört allen Servern gemeinsam. Der"
                                   " Abzug liegt in "
                                 + datenbanksicherung_service.NAME_IM_ARCHIV
                                 + (". Einspielen mit: " + befehl
                                    if befehl else "."))
        # Dasselbe fuer das Schema der Spielerseite [40a-1] - eingespielt wird
        # als root, denn der Abzug traegt DROP TABLE. Er liegt NEBEN der Zip im
        # Sicherungsspeicher, nie im Serverordner [Pruefer 40].
        seite = seitenabzug_pfad(path)
        if seite.is_file():
            befehl = datenbanksicherung_service.einspielbefehl_spielerseite(str(seite))
            restore_row.notes = ((restore_row.notes or notes or "")
                                 + " | Die Datenbank der Spielerseite wurde NICHT"
                                   " eingespielt. Der Abzug liegt im"
                                   " Sicherungsspeicher neben der Zip ("
                                 + seite.name + ")"
                                 + (". Erst die Seite starten (legt die Tabellen an),"
                                    " dann einspielen mit: " + befehl
                                    if befehl else "."))

        restore_row.status = "success"
        db.add(restore_row)
        db.commit()
        db.refresh(restore_row)

        if start_after_restore and (was_running or stop_if_running):
            # Wiederanlauf, kein Start von Hand: in einer Wartungspause bleibt er aus [R58].
            start_server(db, server, initiated_by_user_id, von_hand=False)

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
