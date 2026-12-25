from functools import lru_cache
from pathlib import Path

from pydantic import Field
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    app_name: str = "MC Server Manager"
    debug: bool = False

    secret_key: str = Field(
        default="CHANGE_ME_IN_ENV",
        description="Secret used to sign web sessions.",
    )
    session_cookie_name: str = "mcsm_session"
    # So lange behaelt der Browser das Cookie. Wann jemand abgemeldet wird, steht in den
    # Einstellungen des Managers (anmeldung_service.frist_minuten), nicht hier.
    session_max_age_seconds: int = 60 * 60 * 24 * 7
    csrf_protection_enabled: bool = True
    security_log_ip: bool = True
    login_rate_limit_window_seconds: int = 300
    login_rate_limit_max_attempts: int = 8
    login_lockout_seconds: int = 900
    password_min_length: int = 10
    password_require_uppercase: bool = True
    password_require_lowercase: bool = True
    password_require_digit: bool = True

    data_dir: Path = Path("data")
    database_url: str | None = None

    initial_superadmin_username: str = "admin"
    initial_superadmin_password: str = "admin123!"

    scheduler_timezone: str = "Europe/Berlin"
    ingame_restart_delay_seconds: int = 30
    ingame_restart_warning_message: str = (
        "Server restartet in {seconds} Sekunden aufgrund /restart."
    )
    provisioning_offline_mode: bool = False
    # Die Spielerseite stellt der Manager nach jedem Update selbst bereit (nur als SYSTEM,
    # app/services/spielerseite_bereitstellung_service.py). Aus: nur noch von Hand.
    spielerseite_bereitstellen: bool = True
    # Die Karte (BlueMap) auf Freimarken-Servern richtet der Manager selbst ein: vor jedem
    # Start und alle fuenf Minuten (app/services/bluemap_service.py). Aus: nur noch von Hand.
    bluemap_einrichten: bool = True
    # Fehlende Startseiten des Team-Wikis legt der Manager bei jedem Start selbst an
    # (app/services/wiki_service.py, importiere_beim_start). Aus: nur der Knopf im Wiki.
    wiki_startseiten_importieren: bool = True
    default_server_root: str | None = None
    default_backup_root: str | None = None
    # Oeffentliche Basis-URL des Managers, unter der Clients selbst-gehostete
    # Resource Packs herunterladen (z.B. http://thormakmc.ddns.net:8000).
    # Bei Domain-Wechsel nur hier anpassen.
    public_base_url: str | None = None
    # Bereich, aus dem freie Server-Ports automatisch vergeben werden, wenn bei
    # der Erstellung kein Port angegeben wird. Standard: Minecraft-Konvention
    # (25565+), fern von ueblichen Diensten und dem Manager-Port.
    server_port_range_start: int = 25565
    server_port_range_end: int = 25999
    # Netzwerk (Gateway): EIN gemeinsamer MC-Eingangspunkt (Hostname-Router). Der
    # oeffentliche Port und die Anzeige-/Basisdomain (`<name>.<domain>`) sind auch
    # in den Einstellungen editierbar (UI ueberschreibt ENV).
    network_port: int = 25565
    network_domain: str | None = None
    modrinth_enabled: bool = True
    curseforge_enabled: bool = True
    curseforge_api_key: str | None = None
    modrinth_user_agent: str = "mc-server-manager/1.0"
    tls_ca_bundle_path: str | None = None
    tls_skip_verify: bool = False

    model_config = SettingsConfigDict(
        env_file=".env",
        env_prefix="MCSM_",
        case_sensitive=False,
        extra="ignore",
    )

    @property
    def resolved_database_url(self) -> str:
        if self.database_url:
            return self.database_url
        db_path = (self.data_dir / "mc_server_manager.db").resolve()
        return f"sqlite:///{db_path}"

    def ensure_data_dir(self) -> None:
        self.data_dir.mkdir(parents=True, exist_ok=True)


@lru_cache(maxsize=1)
def get_settings() -> Settings:
    settings = Settings()
    settings.ensure_data_dir()
    return settings
