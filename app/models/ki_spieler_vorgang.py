from datetime import datetime

from sqlalchemy import (Boolean, DateTime, Float, Index, Integer, String,
                        UniqueConstraint, func)
from sqlalchemy.orm import Mapped, mapped_column

from app.db.base import Base


class KiSpielerVorgang(Base):
    """Eine Frage an die Spieler-Auskunft, wie der Manager sie bearbeitet hat.

    DAS ARBEITSBUCH DES TAKTS (ki_spieler_takt_service), fuer beide Kanaele:

    * Der Manager schreibt nicht ins Spielschema (Plan 12a.2 Regel 2). Was er aus dessen
      ``ki_fragen`` schon bearbeitet hat, merkt er sich HIER - wie es
      bundesprojekte_takt_service mit seinen gemeldeten Projekten vormacht.
    * Die Zeile entsteht VOR dem Aufruf beim Anbieter (Zustand ``in_arbeit``), und der
      Schluessel (Kanal, Server, Nummer) ist eindeutig. Ein Neustart mitten im Lauf findet
      sie wieder und ruft NICHT ein zweites Mal - die Frage wird ``stoerung`` (zaehlt nicht).
    * Grundlage der Grenzen je Spieler und Tag ueber BEIDE Kanaele (Entwurf 5.4, 10.4):
      ``zaehlt`` nach 10.4, ``in_arbeit`` vorlaeufig mit.

    KEIN FRAGE- UND KEIN ANTWORTTEXT: Die Texte liegen nur in den Fragetabellen von Seite
    und Plugin (Entwurf 6.4). Hier stehen Kennung, Zeiten, Zustand und Verbrauch - und auch
    das nur 30 Tage (der Takt loescht danach).
    """

    __tablename__ = "ki_spieler_vorgaenge"

    id: Mapped[int] = mapped_column(primary_key=True)
    kanal: Mapped[str] = mapped_column(String(8))
    """"seite" oder "chat"."""

    server_id: Mapped[int] = mapped_column(Integer, default=0)
    """Beim Chat der Freimarken-Server (die Nummern zaehlt jedes Spielschema fuer sich),
    bei der Seite 0. Kein Fremdschluessel: 0 ist kein Server."""

    nummer: Mapped[str] = mapped_column(String(32))
    spieler: Mapped[str] = mapped_column(String(36), index=True)
    gestellt_am: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    """Zeit der Frage (von Seite bzw. Plugin) - sie bestimmt den Kalendertag."""

    zustand: Mapped[str] = mapped_column(String(16), default="in_arbeit", index=True)
    zaehlt: Mapped[bool] = mapped_column(Boolean, default=True)

    modell: Mapped[str] = mapped_column(String(64), default="")
    tokens_ein: Mapped[int] = mapped_column(Integer, default=0)
    tokens_aus: Mapped[int] = mapped_column(Integer, default=0)
    cache_lesen: Mapped[int] = mapped_column(Integer, default=0)
    cache_schreiben: Mapped[int] = mapped_column(Integer, default=0)
    kosten_cent: Mapped[float] = mapped_column(Float, default=0.0)

    angelegt_am: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now())
    entschieden_am: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True, default=None)
    zugestellt_am: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True, default=None)
    """Seite: ``ki_antworten`` geschrieben. Chat: Konsolenzeile gesendet. Fehlt es bei
    einem entschiedenen Vorgang, versucht der naechste Takt die Zustellung erneut."""

    __table_args__ = (
        UniqueConstraint("kanal", "server_id", "nummer", name="uq_ki_spieler_vorgang"),
        Index("ix_ki_spieler_vorgang_tag", "gestellt_am", "zaehlt"),
    )
