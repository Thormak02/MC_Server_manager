"""Angepinnte Server auf dem Dashboard - je Benutzer, ohne Einfluss auf Rechte."""
from __future__ import annotations

from sqlalchemy import delete, select
from sqlalchemy.orm import Session

from app.models.user_favorit import UserFavorit


def ids(db: Session, user_id: int) -> set[int]:
    return set(db.scalars(select(UserFavorit.server_id).where(UserFavorit.user_id == user_id)))


def setze(db: Session, user_id: int, server_id: int, an: bool) -> None:
    """Ein- oder ausschalten; zweimal dasselbe aendert nichts."""
    vorhanden = db.get(UserFavorit, (user_id, server_id))
    if an and vorhanden is None:
        db.add(UserFavorit(user_id=user_id, server_id=server_id))
    elif not an and vorhanden is not None:
        db.delete(vorhanden)
    db.commit()


def vergiss(db: Session, *, user_id: int | None = None, server_id: int | None = None) -> None:
    """Vor dem Loeschen eines Benutzers oder Servers: SQLite vergibt Nummern neu."""
    if user_id is not None:
        db.execute(delete(UserFavorit).where(UserFavorit.user_id == user_id))
    if server_id is not None:
        db.execute(delete(UserFavorit).where(UserFavorit.server_id == server_id))
