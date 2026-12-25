import json
from datetime import datetime, timezone

from apscheduler.triggers.cron import CronTrigger
from apscheduler.triggers.date import DateTrigger
from apscheduler.triggers.interval import IntervalTrigger
from sqlalchemy import desc, select
from sqlalchemy.orm import Session

from app.db.session import SessionLocal
from app.models.job_history import JobHistory
from app.models.scheduled_job import ScheduledJob
from app.models.server import Server
from app.services import audit_service, backup_service
from app.services.process_service import (
    is_running,
    queue_restart,
    send_console_command,
    start_server,
    stop_server,
)
from app.tasks.scheduler import get_scheduler


_ALLOWED_JOB_TYPES = {"start", "stop", "restart", "command", "backup"}


def _scheduler_job_id(job_id: int) -> str:
    return f"scheduled_job_{job_id}"


_WOCHENTAGE = ("sun", "mon", "tue", "wed", "thu", "fri", "sat")


def _wochentage_mit_namen(ausdruck: str) -> str:
    """Zahlen im Wochentagsfeld in Namen uebersetzen.

    Cron zaehlt 0 = Sonntag, APScheduler 0 = Montag, und ``from_crontab`` rechnet das nicht um:
    "0 4 * * 1" lief bis zum 25.12.2026 dienstags statt montags. Namen sind eindeutig. Bereiche
    und Schritte werden ausgeschrieben; was keine Zahl ist, bleibt, wie es ist.
    """
    felder = ausdruck.split()
    if len(felder) != 5 or not any(z.isdigit() for z in felder[4]):
        return ausdruck
    tage: list[str] = []
    for teil in felder[4].split(","):
        bereich, _, schritt = teil.partition("/")
        von, strich, bis = bereich.partition("-")
        if bereich == "*":
            von, bis, strich = "0", "6", "-"
        if not von.isdigit() or (strich and not bis.isdigit()) or (schritt and not schritt.isdigit()):
            tage.append(teil)
            continue
        anfang = int(von)
        ende = int(bis) if strich else (6 if schritt else anfang)
        weite = int(schritt or 1)
        if anfang > 7 or ende > 7 or weite < 1 or ende < anfang:
            raise ValueError("Der Wochentag liegt zwischen 0 (Sonntag) und 6 (Samstag).")
        tage.extend(_WOCHENTAGE[tag % 7] for tag in range(anfang, ende + 1, weite))
    return " ".join(felder[:4] + [",".join(dict.fromkeys(tage))])


def _backup_mit_meldung(db: Session, *, server: Server, **angaben):
    """Nachts sieht niemand zu: Auch ein Backup, das gar nicht erst beginnt (Speicher nicht
    erreichbar, Modpack-Update laeuft), meldet sich. Was unterwegs scheitert, hat
    ``create_backup`` schon gemeldet."""
    try:
        return backup_service.create_backup(db, server=server, **angaben)
    except Exception as exc:
        if not getattr(exc, "gemeldet", False):
            from app.services import benachrichtigung_service

            db.rollback()
            benachrichtigung_service.melde_ereignis(
                db, "backup_fehler", "Backup fehlgeschlagen: " + server.name,
                "Das geplante Backup konnte nicht beginnen. Der Grund steht im Manager unter "
                "Zeitpläne.")
        raise


def _parse_trigger(schedule_expression: str):
    normalized = schedule_expression.strip()
    lowered = normalized.lower()
    if lowered.startswith("once:"):
        raw_value = normalized.split(":", 1)[1].strip()
        if not raw_value:
            raise ValueError("Einmaliger Termin braucht ein Datum/Uhrzeit (YYYY-MM-DDTHH:MM).")
        try:
            run_at = datetime.fromisoformat(raw_value)
        except ValueError as exc:
            raise ValueError(
                "Ungültiges once-Datum. Erwartet: once:YYYY-MM-DDTHH:MM"
            ) from exc
        return DateTrigger(run_date=run_at)

    if lowered.startswith("interval:"):
        raw_value = normalized.split(":", 1)[1].strip()
        seconds = int(raw_value)
        if seconds <= 0:
            raise ValueError("Intervall muss > 0 Sekunden sein.")
        return IntervalTrigger(seconds=seconds)

    try:
        return CronTrigger.from_crontab(_wochentage_mit_namen(normalized))
    except ValueError as exc:
        raise ValueError(
            "Ungültiger Zeitplan. Erlaubt: once:YYYY-MM-DDTHH:MM, "
            "5-feld Cron (z.B. '0 4 * * *') oder interval:<sekunden>."
        ) from exc


def _job_payload(job: ScheduledJob) -> dict[str, object]:
    if not job.command_payload:
        return {}
    try:
        return json.loads(job.command_payload)
    except json.JSONDecodeError:
        return {}


def list_jobs_for_server(db: Session, server_id: int) -> list[ScheduledJob]:
    return list(
        db.scalars(
            select(ScheduledJob)
            .where(ScheduledJob.server_id == server_id)
            .order_by(ScheduledJob.id.asc())
        ).all()
    )


def list_job_history_for_server(db: Session, server_id: int, *, limit: int = 120) -> list[JobHistory]:
    safe_limit = max(1, min(limit, 1000))
    stmt = (
        select(JobHistory)
        .join(ScheduledJob, ScheduledJob.id == JobHistory.scheduled_job_id)
        .where(ScheduledJob.server_id == server_id)
        .order_by(desc(JobHistory.started_at))
        .limit(safe_limit)
    )
    return list(db.scalars(stmt).all())


def _sync_single_job(db: Session, job: ScheduledJob) -> None:
    scheduler = get_scheduler()
    scheduler_id = _scheduler_job_id(job.id)

    if not job.is_enabled:
        scheduler.remove_job(scheduler_id) if scheduler.get_job(scheduler_id) else None
        job.next_run_at = None
        db.add(job)
        db.commit()
        return

    trigger = _parse_trigger(job.schedule_expression)
    scheduler.add_job(
        _run_job_by_id,
        trigger=trigger,
        args=[job.id],
        id=scheduler_id,
        replace_existing=True,
        coalesce=True,
        max_instances=1,
    )
    scheduled = scheduler.get_job(scheduler_id)
    job.next_run_at = scheduled.next_run_time if scheduled else None
    db.add(job)
    db.commit()


def sync_all_jobs() -> None:
    with SessionLocal() as db:
        jobs = list(db.scalars(select(ScheduledJob)).all())
        for job in jobs:
            _sync_single_job(db, job)


def create_job(
    db: Session,
    *,
    server_id: int,
    job_type: str,
    schedule_expression: str,
    command_payload: dict[str, object] | None = None,
    is_enabled: bool = True,
    created_by_user_id: int | None = None,
) -> ScheduledJob:
    normalized_job_type = job_type.strip().lower()
    if normalized_job_type not in _ALLOWED_JOB_TYPES:
        raise ValueError(f"Ungültiger Job-Typ: {job_type}")
    _parse_trigger(schedule_expression)

    # Den Befehl schon beim Anlegen pruefen, nicht erst nachts bei der Ausfuehrung.
    # Ohne das konnte sich jeder mit can_console per Zeitplan Operator-Rechte
    # verschaffen: der Job lief mit initiated_by_user_id=None, und das heisst fuer
    # process_service "der Manager selbst" - die Admin-Sperre griff dort nie.
    #
    # Gefragt wird DIESELBE Funktion, die der Lauf durchsetzt (_darf_befehl), mit
    # system_fallback=False: ``None`` heisst hier "unbekannt", nicht "der Manager selbst".
    # Bis zum 01.12.2026 fragte diese Stelle nur die Rolle "Admin" - ein Admin legte
    # "lp user X parent addtemp vip 7d" an, der Job wurde angenommen und scheiterte bei
    # jedem Lauf, weil LuckPerms seit Punkt 27 Sache des Super-Admins ist (Gutachten g1
    # Fund 3).
    if normalized_job_type == "command":
        from app.services.process_service import _darf_befehl

        absage = _darf_befehl(db, created_by_user_id,
                              str((command_payload or {}).get("command") or ""),
                              system_fallback=False)
        if absage:
            raise ValueError(absage)

    job = ScheduledJob(
        server_id=server_id,
        job_type=normalized_job_type,
        schedule_expression=schedule_expression.strip(),
        command_payload=json.dumps(command_payload or {}, ensure_ascii=False),
        is_enabled=is_enabled,
        created_by_user_id=created_by_user_id,
    )
    db.add(job)
    db.commit()
    db.refresh(job)
    _sync_single_job(db, job)
    return job


def delete_job(db: Session, job: ScheduledJob) -> None:
    scheduler = get_scheduler()
    scheduler_id = _scheduler_job_id(job.id)
    if scheduler.get_job(scheduler_id):
        scheduler.remove_job(scheduler_id)
    db.delete(job)
    db.commit()


def get_job(db: Session, job_id: int) -> ScheduledJob | None:
    return db.get(ScheduledJob, job_id)


def set_job_enabled(db: Session, job: ScheduledJob, enabled: bool) -> ScheduledJob:
    job.is_enabled = enabled
    db.add(job)
    db.commit()
    db.refresh(job)
    _sync_single_job(db, job)
    return job


def run_job_now(db: Session, job: ScheduledJob) -> tuple[bool, str]:
    return _execute_job(db, job)


def _run_job_by_id(job_id: int) -> None:
    with SessionLocal() as db:
        job = db.get(ScheduledJob, job_id)
        if not job or not job.is_enabled:
            return
        _execute_job(db, job)
        scheduler_job = get_scheduler().get_job(_scheduler_job_id(job.id))
        job.next_run_at = scheduler_job.next_run_time if scheduler_job else None
        if job.schedule_expression.strip().lower().startswith("once:") and job.next_run_at is None:
            job.is_enabled = False
        db.add(job)
        db.commit()


def _record_job_history_start(db: Session, job: ScheduledJob) -> JobHistory:
    row = JobHistory(
        scheduled_job_id=job.id,
        started_at=datetime.now(timezone.utc),
        status="running",
    )
    db.add(row)
    db.commit()
    db.refresh(row)
    return row


def _record_job_history_finish(
    db: Session,
    row: JobHistory,
    *,
    status: str,
    message: str,
) -> None:
    row.finished_at = datetime.now(timezone.utc)
    row.status = status
    row.message = message
    db.add(row)
    db.commit()


def _execute_job(db: Session, job: ScheduledJob) -> tuple[bool, str]:
    server = db.get(Server, job.server_id)
    if server is None:
        return False, "Server nicht gefunden."

    payload = _job_payload(job)
    job_type = job.job_type.lower()
    history = _record_job_history_start(db, job)

    try:
        if job_type == "start":
            ok, message = start_server(db, server, initiated_by_user_id=None)
        elif job_type == "stop":
            ok, message = stop_server(db, server, initiated_by_user_id=None, force=False)
        elif job_type == "restart":
            # Ein geplanter Restart ERNEUERT einen laufenden Server. Auf einem gestoppten
            # wuerde er ihn hochfahren und damit Autostart und Gateway-Einstellung
            # ueberfahren, die jemand bewusst abgeschaltet hat - ein stillgelegter Server
            # stand so jeden Morgen wieder da. Wer einen taeglichen Start will, nimmt den
            # eigenen Job-Typ "start".
            if not is_running(server.id):
                ok, message = True, "Server läuft nicht - geplanter Restart übersprungen."
            else:
                ok, message = queue_restart(
                    db,
                    server,
                    initiated_by_user_id=None,
                    delay_seconds=int(payload.get("delay_seconds", 0) or 0),
                    warning_message=str(payload.get("warning_message", "") or ""),
                    source="scheduled_job",
                )
        elif job_type == "command":
            command = str(payload.get("command", "") or "")
            # Mit den Rechten DESSEN, der den Job angelegt hat - nicht als "Manager
            # selbst". Sonst waere der Zeitplan der Weg an der Admin-Sperre vorbei, und
            # zwar dauerhaft: der Job laeuft danach jede Nacht weiter.
            ok, message = send_console_command(
                db, server, command,
                initiated_by_user_id=job.created_by_user_id,
                system_fallback=False)
        elif job_type == "backup":
            scope = str(payload.get("backup_scope", "full") or "full")
            pre_action = str(payload.get("pre_action", "none") or "none")
            backup = _backup_mit_meldung(
                db,
                server=server,
                initiated_by_user_id=None,
                backup_scope=scope,
                pre_action=pre_action,
                backup_type="scheduled",
                custom_name=str(payload.get("backup_name", "") or "") or None,
            )
            ok, message = True, f"Backup erstellt: {backup.backup_name}"
        else:
            ok, message = False, f"Unbekannter Job-Typ: {job.job_type}"
    except Exception as exc:
        ok, message = False, str(exc)

    job.last_run_at = datetime.now(timezone.utc)
    db.add(job)
    db.commit()

    _record_job_history_finish(
        db,
        history,
        status="success" if ok else "error",
        message=message,
    )
    audit_service.log_action(
        db,
        action="scheduled_job.execute",
        server_id=server.id,
        details=f"job_id={job.id} type={job.job_type} ok={ok} msg={message}",
    )
    return ok, message
