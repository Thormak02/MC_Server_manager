"""Was ein Modpack verlangt und der Manager nicht so laden konnte, wie das Pack es nennt.

``weg`` sagt, was daraus wurde: leer = fehlt noch; ``gleich`` / ``version`` = kam von Modrinth
(dieselbe Datei / dieselbe Version); ``hochgeladen``; ``andere`` = von Hand, andere Fassung.
"""
from datetime import datetime

from sqlalchemy import Boolean, DateTime, ForeignKey, Integer, String
from sqlalchemy.orm import Mapped, mapped_column

from app.db.base import Base


class FehlenderInhalt(Base):
    __tablename__ = "fehlende_inhalte"

    id: Mapped[int] = mapped_column(primary_key=True)
    server_id: Mapped[int] = mapped_column(ForeignKey("servers.id", ondelete="CASCADE"), index=True)
    content_type: Mapped[str] = mapped_column(String(32), default="mod")
    name: Mapped[str] = mapped_column(String(255))
    fassung: Mapped[str] = mapped_column(String(255), default="")
    datei: Mapped[str] = mapped_column(String(255), default="")
    sha1: Mapped[str] = mapped_column(String(40), default="")
    groesse: Mapped[int] = mapped_column(Integer, default=0)
    link: Mapped[str] = mapped_column(String(512), default="")
    projekt_id: Mapped[str] = mapped_column(String(64), default="")
    datei_id: Mapped[str] = mapped_column(String(64), default="")
    pflicht: Mapped[bool] = mapped_column(Boolean, default=True)
    weg: Mapped[str] = mapped_column(String(16), default="")
    # "Trotzdem starten": Die Zeile bleibt offen, haelt den Start aber nicht mehr auf.
    freigegeben: Mapped[bool] = mapped_column(Boolean, default=False)
    angelegt_am: Mapped[datetime] = mapped_column(DateTime(timezone=True))
