"""Geraete, Sitzungen und Einmalcodes der Anmeldung am Manager (app/services/anmeldung_service).

Von jedem Token und jedem Code liegt hier nur der Hash. Alle Zeiten sind UTC.
"""
from datetime import datetime

from sqlalchemy import DateTime, ForeignKey, Integer, String, UniqueConstraint
from sqlalchemy.orm import Mapped, mapped_column

from app.db.base import Base


class UserGeraet(Base):
    """Ein Browser eines Benutzers. ``vertraut_bis`` steht erst nach einem Code darin."""

    __tablename__ = "user_geraete"
    __table_args__ = (UniqueConstraint("user_id", "token_hash", name="uq_user_geraet_token"),)

    id: Mapped[int] = mapped_column(primary_key=True)
    user_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True)
    token_hash: Mapped[str] = mapped_column(String(64), index=True)
    name: Mapped[str] = mapped_column(String(64), default="")
    ip_address: Mapped[str | None] = mapped_column(String(64), nullable=True)
    angelegt_am: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    zuletzt_am: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    vertraut_bis: Mapped[datetime | None] = mapped_column(DateTime(timezone=True), nullable=True)


class UserSitzung(Base):
    """Eine Anmeldung. Das Cookie traegt nur ihr Token; ist die Zeile weg, ist sie zu Ende."""

    __tablename__ = "user_sitzungen"

    id: Mapped[int] = mapped_column(primary_key=True)
    user_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True)
    geraet_id: Mapped[int] = mapped_column(ForeignKey("user_geraete.id", ondelete="CASCADE"),
                                           index=True)
    token_hash: Mapped[str] = mapped_column(String(64), unique=True)
    angelegt_am: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    # Die letzte echte Bedienung - Abfragen im Hintergrund aendern sie nicht.
    bedient_am: Mapped[datetime] = mapped_column(DateTime(timezone=True))


class UserAnmeldecode(Base):
    """Ein verschickter Code samt dem Vorgang, zu dem er gehoert."""

    __tablename__ = "user_anmeldecodes"

    id: Mapped[int] = mapped_column(primary_key=True)
    user_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True)
    vorgang_hash: Mapped[str] = mapped_column(String(64), unique=True)
    zweck: Mapped[str] = mapped_column(String(16))
    mail: Mapped[str] = mapped_column(String(254), default="")
    # Leer, solange keiner verschickt ist - dann passt auch keiner.
    code_hash: Mapped[str] = mapped_column(String(64), default="")
    gueltig_bis: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    versuche: Mapped[int] = mapped_column(Integer, default=0)
    verschickt: Mapped[int] = mapped_column(Integer, default=0)


class UserNotfallcode(Base):
    """Einer der zehn Codes fuer den Tag, an dem keine Mail ankommt. Gilt einmal."""

    __tablename__ = "user_notfallcodes"

    id: Mapped[int] = mapped_column(primary_key=True)
    user_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True)
    code_hash: Mapped[str] = mapped_column(String(64))
    angelegt_am: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    benutzt_am: Mapped[datetime | None] = mapped_column(DateTime(timezone=True), nullable=True)
