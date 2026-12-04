from datetime import datetime

from sqlalchemy import DateTime, String
from sqlalchemy.orm import Mapped, mapped_column

from app.db.base import Base


class ShopErklaerung(Base):
    """Ein Widerruf oder eine Kuendigung von der Spielerseite - die Kopie des Managers.

    Die Erklaerung schreibt die SEITE (``vertragserklaerungen``). Was der Manager damit tut
    - Eingang bestaetigt, Betreiber benachrichtigt -, steht hier in Zeitstempeln. Wie
    ShopBestellung liegt die Tabelle in der Manager-SQLite und entsteht per create_all.
    """

    __tablename__ = "shop_erklaerungen"

    nummer: Mapped[str] = mapped_column(String(16), primary_key=True)
    art: Mapped[str] = mapped_column(String(16), primary_key=True)
    weise: Mapped[str] = mapped_column(String(20), default="")
    grund: Mapped[str] = mapped_column(String(300), default="")
    zum: Mapped[str] = mapped_column(String(10), default="")
    name: Mapped[str] = mapped_column(String(80), default="")
    mail: Mapped[str] = mapped_column(String(254), default="")
    eingegangen_am: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    bestaetigt_am: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True, default=None)
    gemeldet_am: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True, default=None)
    # Wann die Bestaetigung zuletzt scheiterte - der naechste Versuch wartet einen Abstand ab.
    fehlversuch_am: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True, default=None)
