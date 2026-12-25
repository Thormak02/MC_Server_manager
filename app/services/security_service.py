import threading
from datetime import datetime, timedelta, timezone

from sqlalchemy import and_, desc, func, or_, select
from sqlalchemy.orm import Session

from app.core.config import get_settings
from app.models.security_event import SecurityEvent


SATZ_GESPERRT = "Zu viele falsche Anmeldungen. Bitte versuche es in einer Viertelstunde noch einmal."


def _effective_ip(ip_address: str | None) -> str | None:
    settings = get_settings()
    if not settings.security_log_ip:
        return None
    return (ip_address or "").strip() or None


def log_security_event(
    db: Session,
    *,
    event_type: str,
    user_id: int | None = None,
    username: str | None = None,
    ip_address: str | None = None,
    details: str | None = None,
) -> SecurityEvent:
    row = SecurityEvent(
        event_type=event_type.strip().lower(),
        user_id=user_id,
        username=(username or "").strip() or None,
        ip_address=_effective_ip(ip_address),
        details=details,
    )
    db.add(row)
    db.commit()
    db.refresh(row)
    return row


# Steht vorn in den Einzelheiten, wenn der Versuch von einem bekannten Geraet kam.
BEKANNT = "bekanntes Geraet"

# Versuche, deren Passwort gerade geprueft wird. Ohne sie zaehlten vierzig gleichzeitige
# Anmeldungen alle denselben Stand und bekaemen vierzig Versuche statt acht.
_LAUFEND: list[tuple[str, str | None, bool]] = []
_LAUFEND_RIEGEL = threading.Lock()


def beginne_versuch(db: Session, *, username: str, ip_address: str | None,
                    bekannt: bool = False) -> tuple[bool, str | None]:
    """Wie ``is_login_allowed``, und merkt den Versuch vor. Nach einem Ja gehoert dazu immer
    ``beende_versuch`` - erst nachdem ein Fehlversuch eingetragen ist."""
    ip = _effective_ip(ip_address)
    with _LAUFEND_RIEGEL:
        laufend = sum(
            1 for name, adresse, kennt in _LAUFEND
            if (ip and adresse == ip) or (name == username and (not bekannt or (not ip and kennt))))
        erlaubt, grund = is_login_allowed(db, username=username, ip_address=ip_address,
                                          bekannt=bekannt, laufend=laufend)
        if erlaubt:
            _LAUFEND.append((username, ip, bekannt))
    return erlaubt, grund


def beende_versuch(*, username: str, ip_address: str | None, bekannt: bool = False) -> None:
    with _LAUFEND_RIEGEL:
        eintrag = (username, _effective_ip(ip_address), bekannt)
        if eintrag in _LAUFEND:
            _LAUFEND.remove(eintrag)


def _gemeint(username: str, ip_address: str | None, bekannt: bool) -> list:
    """Wessen Fehlversuche zaehlen: die dieser Adresse und die unter diesem Namen. Auf einem
    bekannten Geraet nur die der Adresse - sonst sperrte jeder Fremde den Admin aus, indem er
    achtmal ein falsches Passwort zu dessen Namen schickt."""
    effective_ip = _effective_ip(ip_address)
    if not effective_ip:
        if bekannt:
            return [and_(SecurityEvent.username == username,
                         SecurityEvent.details.startswith(BEKANNT))]
        return [SecurityEvent.username == username]
    if bekannt:
        return [SecurityEvent.ip_address == effective_ip]
    return [SecurityEvent.username == username, SecurityEvent.ip_address == effective_ip]


def _is_locked(
    db: Session,
    *,
    username: str,
    ip_address: str | None,
    lockout_seconds: int,
    bekannt: bool = False,
) -> bool:
    if lockout_seconds <= 0:
        return False

    since = datetime.now(timezone.utc) - timedelta(seconds=lockout_seconds)
    stmt = (
        select(SecurityEvent)
        .where(SecurityEvent.event_type == "login_locked")
        .where(SecurityEvent.created_at > since)
        .where(or_(*_gemeint(username, ip_address, bekannt)))
        .limit(1)
    )
    return db.scalar(stmt) is not None


def _count_recent_failures(
    db: Session,
    *,
    username: str,
    ip_address: str | None,
    window_seconds: int,
    bekannt: bool = False,
) -> int:
    if window_seconds <= 0:
        return 0
    since = datetime.now(timezone.utc) - timedelta(seconds=window_seconds)
    stmt = (
        select(func.count(SecurityEvent.id))
        .where(SecurityEvent.event_type == "login_failed")
        .where(SecurityEvent.created_at >= since)
        .where(or_(*_gemeint(username, ip_address, bekannt)))
    )
    return int(db.scalar(stmt) or 0)


def is_login_allowed(
    db: Session,
    *,
    username: str,
    ip_address: str | None,
    bekannt: bool = False,
    laufend: int = 0,
) -> tuple[bool, str | None]:
    settings = get_settings()
    normalized_username = (username or "").strip()
    if not normalized_username:
        return True, None

    if _is_locked(
        db,
        username=normalized_username,
        ip_address=ip_address,
        lockout_seconds=max(0, settings.login_lockout_seconds),
        bekannt=bekannt,
    ):
        return False, SATZ_GESPERRT

    attempts = max(0, settings.login_rate_limit_max_attempts)
    if attempts == 0:
        return True, None

    failures = _count_recent_failures(
        db,
        username=normalized_username,
        ip_address=ip_address,
        window_seconds=max(0, settings.login_rate_limit_window_seconds),
        bekannt=bekannt,
    )
    if failures + laufend < attempts:
        return True, None
    if failures < attempts:
        # Noch steht nicht fest, ob die laufenden falsch sind - abweisen, aber nicht sperren.
        return False, SATZ_GESPERRT

    log_security_event(
        db,
        event_type="login_locked",
        username=normalized_username,
        ip_address=ip_address,
        details=(BEKANNT + " " if bekannt else "")
        + f"failures={failures} window={settings.login_rate_limit_window_seconds}s",
    )
    return False, SATZ_GESPERRT


def record_login_failed(
    db: Session,
    *,
    username: str,
    ip_address: str | None,
    details: str | None = None,
) -> SecurityEvent:
    return log_security_event(
        db,
        event_type="login_failed",
        username=username,
        ip_address=ip_address,
        details=details,
    )


def record_login_success(
    db: Session,
    *,
    user_id: int | None,
    username: str | None,
    ip_address: str | None,
) -> SecurityEvent:
    return log_security_event(
        db,
        event_type="login_success",
        user_id=user_id,
        username=username,
        ip_address=ip_address,
    )


def record_session_timeout(
    db: Session,
    *,
    user_id: int | None,
    username: str | None,
    ip_address: str | None,
    idle_seconds: int,
) -> SecurityEvent:
    return log_security_event(
        db,
        event_type="session_timeout",
        user_id=user_id,
        username=username,
        ip_address=ip_address,
        details=f"idle_seconds={idle_seconds}",
    )


def list_security_events(
    db: Session,
    *,
    limit: int = 200,
    user_id: int | None = None,
    username: str | None = None,
    event_type: str | None = None,
    ip_address: str | None = None,
) -> list[SecurityEvent]:
    safe_limit = max(1, min(limit, 2000))
    stmt = select(SecurityEvent).order_by(desc(SecurityEvent.created_at))
    if user_id is not None:
        stmt = stmt.where(SecurityEvent.user_id == user_id)
    if username and username.strip():
        stmt = stmt.where(SecurityEvent.username.ilike(f"%{username.strip()}%"))
    if event_type and event_type.strip():
        stmt = stmt.where(SecurityEvent.event_type.ilike(f"%{event_type.strip().lower()}%"))
    if ip_address and ip_address.strip():
        stmt = stmt.where(SecurityEvent.ip_address == ip_address.strip())
    return list(db.scalars(stmt.limit(safe_limit)).all())

