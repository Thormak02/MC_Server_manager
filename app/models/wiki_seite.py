from datetime import datetime

from sqlalchemy import DateTime, ForeignKey, Integer, String, Text, UniqueConstraint
from sqlalchemy.orm import Mapped, mapped_column

from app.db.base import Base


class WikiSeite(Base):
    """Eine Seite des Team-Wikis (Moderatoren und Admins).

    WARUM IN DER DATENBANK UND NICHT IM REPO: Das Repo ist oeffentlich, die Wiki-Inhalte
    sind Betriebswissen des Teams. Die Tabelle entsteht per create_all in der
    Manager-SQLite - keine Spaltenmigration noetig, solange sie neu ist.

    Loeschen ist WEICH (geloescht_am): Der Verlauf bleibt lesbar, ein Admin kann die
    Seite zurueckholen, und der Import legt eine geloeschte Seite nicht wieder an.
    """

    __tablename__ = "wiki_seiten"

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    slug: Mapped[str] = mapped_column(String(80), unique=True, index=True)
    titel: Mapped[str] = mapped_column(String(160))
    kategorie: Mapped[str] = mapped_column(String(60), default="")
    inhalt: Mapped[str] = mapped_column(Text, default="")
    # Die laufende Fassung; jede Aenderung zaehlt hoch und legt eine WikiVersion an.
    version: Mapped[int] = mapped_column(Integer, default=1)
    erstellt_von: Mapped[str] = mapped_column(String(80), default="")
    erstellt_am: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    geaendert_von: Mapped[str] = mapped_column(String(80), default="")
    geaendert_am: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    geloescht_am: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True, default=None)
    geloescht_von: Mapped[str] = mapped_column(String(80), default="")

    # Versionsschutz: Jedes UPDATE traegt "WHERE version = <geladene Fassung>". Hat
    # inzwischen jemand anders gespeichert, trifft es keine Zeile und SQLAlchemy wirft
    # StaleDataError - statt die fremde Fassung stumm zu ueberschreiben. Hochgezaehlt
    # wird weiter von Hand (wiki_service), daher version_id_generator=False.
    __mapper_args__ = {"version_id_col": version, "version_id_generator": False}


class WikiVersion(Base):
    """Eine Fassung einer Wiki-Seite: wer, wann, was. Der Name ist ein Schnappschuss -
    er bleibt lesbar, auch wenn das Benutzerkonto spaeter geloescht wird."""

    __tablename__ = "wiki_versionen"
    # Eine Fassungsnummer je Seite nur einmal (gilt fuer neu angelegte Tabellen).
    __table_args__ = (UniqueConstraint("seite_id", "version", name="uq_wiki_version_seite"),)

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    seite_id: Mapped[int] = mapped_column(
        ForeignKey("wiki_seiten.id", ondelete="CASCADE"), index=True)
    version: Mapped[int] = mapped_column(Integer)
    titel: Mapped[str] = mapped_column(String(160))
    kategorie: Mapped[str] = mapped_column(String(60), default="")
    inhalt: Mapped[str] = mapped_column(Text, default="")
    # angelegt | geaendert | geloescht | wiederhergestellt | importiert
    aktion: Mapped[str] = mapped_column(String(20), default="geaendert")
    autor: Mapped[str] = mapped_column(String(80), default="")
    zeitpunkt: Mapped[datetime] = mapped_column(DateTime(timezone=True))
