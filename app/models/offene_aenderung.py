"""Dateien, die bei laufendem Server geaendert wurden - sie wirken erst nach dem Neustart."""
from datetime import datetime

from sqlalchemy import DateTime, ForeignKey, String
from sqlalchemy.orm import Mapped, mapped_column

from app.db.base import Base


class OffeneAenderung(Base):
    __tablename__ = "offene_aenderungen"

    server_id: Mapped[int] = mapped_column(ForeignKey("servers.id", ondelete="CASCADE"),
                                           primary_key=True)
    pfad: Mapped[str] = mapped_column(String(512), primary_key=True)
    am: Mapped[datetime] = mapped_column(DateTime(timezone=True))
