from datetime import datetime

from sqlalchemy import DateTime, ForeignKey, Integer, String, UniqueConstraint
from sqlalchemy.orm import Mapped, mapped_column

from app.db.base import Base


class FehlerTicket(Base):
    """Was das Team aus einem Fehlerbericht (/bugreport) gemacht hat - in der Manager-SQLite.

    Den Bericht selbst schreibt das Plugin in SEINE Datenbank, der Manager liest ihn dort nur
    (fehlerbericht_service). Eine Zeile hier entsteht mit der ersten Bearbeitung.
    ``zugestellt_am`` leer heisst: Stand und Antwort sind noch nicht im Spiel angekommen, der
    Takt schickt sie.
    """

    __tablename__ = "fehler_tickets"
    __table_args__ = (UniqueConstraint("server_id", "nummer", "melder"),)

    id: Mapped[int] = mapped_column(primary_key=True)
    server_id: Mapped[int] = mapped_column(ForeignKey("servers.id", ondelete="CASCADE"), index=True)
    nummer: Mapped[int] = mapped_column(Integer)
    melder: Mapped[str] = mapped_column(String(36), index=True)
    stand: Mapped[str] = mapped_column(String(16), default="OFFEN")
    antwort: Mapped[str] = mapped_column(String(256), default="")
    notiz: Mapped[str] = mapped_column(String(2000), default="")
    bearbeiter: Mapped[str] = mapped_column(String(80), default="")
    geaendert_am: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    gesendet_am: Mapped[datetime | None] = mapped_column(DateTime(timezone=True), default=None)
    zugestellt_am: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), default=None, index=True)
