"""Eine Zahlung ueber PayPal Checkout zu einer Shop-Bestellung - in der Manager-SQLite.

``zustand`` (zahlung_takt_service):
  offen       bei PayPal angelegt, der Kaeufer hat noch nicht bestaetigt
  einzug      der Einzug ist BEGONNEN, sein Ausgang noch nicht bekannt
  pruefung    eingezogen, aber PayPal haelt das Geld noch zurueck (PENDING)
  bezahlt     Geld da, Bestellung als bezahlt verbucht
  abgelehnt / abgelaufen / abgebrochen   vorbei, ohne dass Geld floss - wird nie eingezogen
  klaerung    Geld oder Angaben passen nicht - der Betreiber muss nachsehen
  gesperrt    gar nicht erst angelegt: Die Vorpruefung hielt sie auf (paypal_id leer)

KEINE DATEN DES ZAHLERS: Name, Mailadresse und PayPal-Konto liefert PayPal mit, gespeichert
werden nur die Kennungen der Zahlung, Betrag und Zeiten.
"""
from datetime import datetime

from sqlalchemy import Boolean, DateTime, Integer, String
from sqlalchemy.orm import Mapped, mapped_column

from app.db.base import Base


class ShopZahlung(Base):
    __tablename__ = "shop_zahlungen"

    id: Mapped[int] = mapped_column(primary_key=True)
    nummer: Mapped[str] = mapped_column(String(16), index=True)
    paypal_id: Mapped[str | None] = mapped_column(String(40), unique=True, nullable=True,
                                                  default=None)
    capture_id: Mapped[str] = mapped_column(String(40), default="")
    link: Mapped[str] = mapped_column(String(200), default="")
    betrag_cent: Mapped[int] = mapped_column(Integer, default=0)
    zustand: Mapped[str] = mapped_column(String(16), default="offen", index=True)
    angelegt_am: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    geprueft_am: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True, default=None)
    naechste_am: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True, default=None)
    # Gesetzt und gespeichert, BEVOR der Einzug hinausgeht: Nach einem Abbruch fragt der Takt
    # erst PayPal, wie er ausging.
    einzug_am: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True, default=None)
    gemeldet: Mapped[bool] = mapped_column(Boolean, default=False)
    fehler: Mapped[str] = mapped_column(String(300), default="")
