from datetime import datetime
from typing import TYPE_CHECKING

from sqlalchemy import Boolean, DateTime, ForeignKey, Integer, String, func
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.core.constants import DEFAULT_SERVER_STATUS
from app.db.base import Base

if TYPE_CHECKING:
    from app.models.server_permission import ServerPermission


class Server(Base):
    __tablename__ = "servers"

    id: Mapped[int] = mapped_column(primary_key=True)
    name: Mapped[str] = mapped_column(String(128), unique=True)
    slug: Mapped[str] = mapped_column(String(128), unique=True, index=True)
    server_type: Mapped[str] = mapped_column(String(32))
    mc_version: Mapped[str] = mapped_column(String(32))
    loader_version: Mapped[str | None] = mapped_column(String(32), nullable=True)
    base_path: Mapped[str] = mapped_column(String(512))
    start_mode: Mapped[str] = mapped_column(String(32), default="command")
    start_command: Mapped[str | None] = mapped_column(String(1024), nullable=True)
    start_bat_path: Mapped[str | None] = mapped_column(String(512), nullable=True)
    java_profile_id: Mapped[int | None] = mapped_column(
        ForeignKey("java_profiles.id", ondelete="SET NULL"),
        nullable=True,
    )
    memory_min_mb: Mapped[int | None] = mapped_column(Integer, nullable=True)
    memory_max_mb: Mapped[int | None] = mapped_column(Integer, nullable=True)
    port: Mapped[int | None] = mapped_column(Integer, nullable=True)
    status: Mapped[str] = mapped_column(String(32), default=DEFAULT_SERVER_STATUS)
    auto_restart: Mapped[bool] = mapped_column(Boolean, default=False)
    auto_start_with_manager: Mapped[bool] = mapped_column(Boolean, default=False)
    # On-Demand-/Sleep-Modus: Server schlaeft bei 0 Spielern und wird vom
    # Sleep-Proxy beim Verbindungsversuch geweckt. sleep_internal_port ist der
    # Port, auf dem der echte MC-Server laeuft, waehrend der Proxy den
    # oeffentlichen `port` belegt.
    sleep_enabled: Mapped[bool] = mapped_column(Boolean, default=False)
    # Von Hand gestoppt: Ein Server mit Schlafmodus bleibt aus, statt beim naechsten Beitritt
    # aufzuwachen - bis ihn jemand startet oder schlafen legt (sleep_proxy_service).
    bleibt_aus: Mapped[bool] = mapped_column(Boolean, default=False)
    sleep_delay_seconds: Mapped[int] = mapped_column(Integer, default=300)
    sleep_internal_port: Mapped[int | None] = mapped_column(Integer, nullable=True)
    # Gateway-Routing: Server ist ueber das Gateway per Hostname-Alias erreichbar
    # (transparente Weiterleitung, jeder Typ/jede Version, Direktverbindung bleibt).
    # Genau ein Server darf Default/Lobby (Apex-Route) sein.
    gateway_enabled: Mapped[bool] = mapped_column(Boolean, default=False)
    gateway_hostname: Mapped[str | None] = mapped_column(String(255), nullable=True)
    gateway_is_default: Mapped[bool] = mapped_column(Boolean, default=False)

    # Dieser Server wird im Freimarken-Bereich bedient und NICHT im Dashboard gelistet.
    #
    # Ein eigenes Feld und nicht die Frage, ob plugins/Freimarken/config.yml da ist:
    # Jene Datei legt das PLUGIN beim ersten Start an. Ein frisch erstellter Server haette
    # sie nicht - er waere aus dem Dashboard schon verschwunden und im Freimarken-Bereich
    # noch nicht angekommen, also nirgends. Die Zugehoerigkeit entsteht beim Erstellen.
    #
    # Sie ist auf der normalen Serverseite NICHT aenderbar: update_server_settings setzt
    # jedes Feld bedingungslos, und ein Wert mit Vorgabe False loeschte sie bei jedem
    # Speichern. Wer sie umstellen will, braucht einen eigenen Weg mit eigener Meldung.
    freimarken_enabled: Mapped[bool] = mapped_column(Boolean, default=False)

    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        server_default=func.now(),
    )

    permissions: Mapped[list["ServerPermission"]] = relationship(
        back_populates="server",
        cascade="all, delete-orphan",
    )
