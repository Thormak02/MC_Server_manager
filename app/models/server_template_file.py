"""Eine Datei-Vorlage, die zu einem Server-Template gehoert.

Ein Template legte bis zum 11.12.2026 nur fest, WIE ein Server entsteht (Typ, Version,
RAM, Port). Datei-Vorlagen legen dazu fest, was in seinen Konfigurationsdateien steht -
server.properties, spigot.yml, bukkit.yml und andere. Angewendet werden sie von
``datei_vorlage_service``: beim Erstellen von selbst, an einem bestehenden Server nur
nach Vorschau und Bestaetigung.
"""

from __future__ import annotations

from sqlalchemy import ForeignKey, Integer, String, Text, UniqueConstraint
from sqlalchemy.orm import Mapped, mapped_column

from app.db.base import Base


class ServerTemplateFile(Base):
    __tablename__ = "server_template_files"
    __table_args__ = (UniqueConstraint("template_id", "rel_path", name="uq_template_file_path"),)

    id: Mapped[int] = mapped_column(primary_key=True)
    template_id: Mapped[int] = mapped_column(
        Integer,
        ForeignKey("server_templates.id", ondelete="CASCADE"),
        index=True,
    )
    # Pfad relativ zum Serverordner, immer mit "/" (z.B. "config/paper-global.yml").
    rel_path: Mapped[str] = mapped_column(String(255))
    content: Mapped[str] = mapped_column(Text, default="")
