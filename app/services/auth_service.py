from datetime import datetime, timezone

from fastapi import Request
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.core.security import hash_password, verify_password
from app.models.anmeldung import UserSitzung
from app.models.user import User
from app.services import anmeldung_service, security_service

SESSION_USER_ID_KEY = "user_id"
SESSION_ROLE_KEY = "role"
SESSION_TOKEN_KEY = "sitzung"

# Fuer einen Namen, den es nicht gibt, wird gegen diesen Hash geprueft: Die Antwort dauert
# dann genauso lang und verraet nicht, welche Benutzer es gibt.
_LEERER_HASH: list[str] = []


def authenticate_credentials(db: Session, username: str, password: str) -> User | None:
    user = db.scalar(select(User).where(User.username == username))
    if not user:
        if not _LEERER_HASH:
            _LEERER_HASH.append(hash_password("niemand"))
        verify_password(password, _LEERER_HASH[0])
        return None
    if not verify_password(password, user.password_hash):
        return None
    return user


def set_logged_in_session(request: Request, user: User, token: str) -> None:
    request.session.clear()
    request.session[SESSION_USER_ID_KEY] = user.id
    request.session[SESSION_ROLE_KEY] = user.role
    request.session[SESSION_TOKEN_KEY] = token


def clear_session(request: Request) -> None:
    request.session.clear()


def sitzung_von(request: Request, db: Session) -> tuple[UserSitzung | None, int]:
    """Die Zeile dieser Anmeldung und die Sekunden bis zum Abmelden - ohne sie zu verlaengern."""
    return anmeldung_service.pruefe_sitzung(db, request.session.get(SESSION_USER_ID_KEY),
                                            request.session.get(SESSION_TOKEN_KEY))


def get_current_user_from_session(request: Request, db: Session) -> User | None:
    if request.session.get(SESSION_USER_ID_KEY) is None:
        return None
    sitzung, rest = sitzung_von(request, db)
    if sitzung is None:
        request.session.clear()
        return None
    user = db.get(User, sitzung.user_id)
    if rest <= 0:
        frist = anmeldung_service.frist_minuten(db)
        anmeldung_service.beende_sitzung(db, sitzung)
        security_service.record_session_timeout(
            db,
            user_id=sitzung.user_id,
            username=user.username if user else None,
            ip_address=request.client.host if request.client else None,
            idle_seconds=frist * 60 - rest,
        )
        request.session.clear()
        request.session["_flash"] = {
            "message": "Du wurdest abgemeldet, weil " + anmeldung_service.FRISTEN[frist]
                       + " lang nichts bedient wurde.", "kind": "info"}
        return None
    if user is None or not user.is_active:
        request.session.clear()
        return None
    if anmeldung_service.ist_bedienung(request):
        anmeldung_service.merke_bedienung(db, sitzung)
    return user


def touch_last_login(db: Session, user: User) -> None:
    user.last_login_at = datetime.now(timezone.utc)
    db.add(user)
    db.commit()
