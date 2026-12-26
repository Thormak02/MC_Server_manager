from sqlalchemy import delete, inspect, select, text, update

from app.core.config import get_settings
from app.core.constants import UserRole
from app.core.security import hash_password
from app.db.base import Base
from app.db.session import SessionLocal, engine
from app.models.anmeldung import (  # noqa: F401
    UserAnmeldecode,
    UserGeraet,
    UserNotfallcode,
    UserSitzung,
)
from app.models.audit_log import AuditLog  # noqa: F401
from app.models.ai_chat import AiChat, AiChatMessage  # noqa: F401
from app.models.ai_usage import AiUsage  # noqa: F401
from app.models.app_setting import AppSetting  # noqa: F401
from app.models.backup import Backup  # noqa: F401
from app.models.fehlender_inhalt import FehlenderInhalt
from app.models.file_usage import FileUsage  # noqa: F401
from app.models.offene_aenderung import OffeneAenderung
from app.models.freimarken_mitgliedschaft import (  # noqa: F401
    FreimarkenMitgliedschaft,
)
from app.models.global_access import GlobalAccessEntry  # noqa: F401
from app.models.installed_content import InstalledContent  # noqa: F401
from app.models.java_profile import JavaProfile  # noqa: F401
# Neue Tabelle ki_spieler_vorgaenge (Spieler-Auskunft): legt create_all an; Spalten fuer
# einen spaeteren Nachtrag bekaemen hier ein _ensure_...-Muster wie die anderen.
from app.models.ki_spieler_vorgang import KiSpielerVorgang  # noqa: F401
from app.models.job_history import JobHistory  # noqa: F401
from app.models.pending_modpack_install import PendingModpackInstall  # noqa: F401
from app.models.platform_setting import PlatformSetting  # noqa: F401
from app.models.restore_history import RestoreHistory  # noqa: F401
from app.models.security_event import SecurityEvent  # noqa: F401
from app.models.scheduled_job import ScheduledJob  # noqa: F401
from app.models.server import Server  # noqa: F401
from app.models.server_modpack_state import ServerModpackState  # noqa: F401
from app.models.server_permission import ServerPermission  # noqa: F401
from app.models.server_template import ServerTemplate  # noqa: F401
from app.models.server_template_file import ServerTemplateFile  # noqa: F401
from app.models.shop_bestellung import ShopBestellung  # noqa: F401
from app.models.shop_erklaerung import ShopErklaerung  # noqa: F401
from app.models.shop_zahlung import ShopZahlung  # noqa: F401
from app.models.wiki_seite import WikiSeite, WikiVersion  # noqa: F401
from app.models.user import User
from app.models.user_favorit import UserFavorit
from app.services.app_setting_service import (
    ensure_backup_storage_initialized,
    ensure_server_storage_initialized,
)
from app.services.java_runtime_service import sync_detected_java_profiles


def init_db() -> None:
    settings = get_settings()
    settings.ensure_data_dir()
    Base.metadata.create_all(bind=engine)
    _ensure_user_schema()
    _ensure_server_schema()
    _ensure_installed_content_schema()
    _ensure_backup_schema()
    _ensure_modpack_state_schema()
    _ensure_scheduled_job_schema()
    _ensure_shop_schema()
    _ensure_wiki_schema()
    _migrate_gateway_settings_to_network()
    _normalize_runtime_states()
    _cleanup_orphaned_server_relations()
    _seed_super_admin()
    _ensure_server_storage_root()


def _migrate_gateway_settings_to_network() -> None:
    """Alte Gateway-Einstellungen auf die neuen Netzwerk-Schluessel umbenennen,
    damit bereits konfigurierte Werte (Port/Domain) erhalten bleiben.

    Das alte Gateway-System wurde durch das Velocity-Netzwerk ersetzt.
    """
    from app.models.app_setting import AppSetting

    renames = {"gateway_port": "network_port", "gateway_domain": "network_domain"}
    drop_keys = ("gateway_enabled",)  # ohne Nachfolger -> entfernen
    with SessionLocal() as db:
        for old_key, new_key in renames.items():
            old = db.scalar(select(AppSetting).where(AppSetting.key == old_key))
            if old is None:
                continue
            new = db.scalar(select(AppSetting).where(AppSetting.key == new_key))
            if new is None and (old.value or "").strip():
                db.add(AppSetting(key=new_key, value=old.value))
            db.delete(old)
        for key in drop_keys:
            row = db.scalar(select(AppSetting).where(AppSetting.key == key))
            if row is not None:
                db.delete(row)
        db.commit()


def _seed_super_admin() -> None:
    settings = get_settings()
    with SessionLocal() as db:
        existing = db.scalar(
            select(User).where(User.username == settings.initial_superadmin_username)
        )
        if existing:
            return
        # Wer diesen Benutzer durch einen eigenen ersetzt und geloescht hat, will ihn nicht nach
        # dem naechsten Start mit dem Passwort aus der .env wieder haben.
        if db.scalar(select(User.id).where(User.role == UserRole.SUPER_ADMIN.value,
                                           User.is_active.is_(True)).limit(1)):
            return

        user = User(
            username=settings.initial_superadmin_username,
            password_hash=hash_password(settings.initial_superadmin_password),
            role=UserRole.SUPER_ADMIN.value,
            is_active=True,
        )
        db.add(user)
        db.commit()


def _ensure_user_schema() -> None:
    """Die Mailadresse der Benutzer. Ohne Rueckfall: Fehlt die Spalte, scheitert jede
    Anmeldung - dann soll der Start den Grund nennen."""
    with engine.begin() as conn:
        # Erst eine Abfrage: Danach kennt die Verbindung den heutigen Stand der Tabelle.
        conn.execute(text("SELECT id FROM users LIMIT 1"))
        spalten = {spalte["name"] for spalte in inspect(conn).get_columns("users")}
        if "mail" not in spalten:
            conn.execute(text("ALTER TABLE users ADD COLUMN mail VARCHAR(254)"))
        if "mail_bestaetigt_am" not in spalten:
            conn.execute(text("ALTER TABLE users ADD COLUMN mail_bestaetigt_am DATETIME"))


def _ensure_server_schema() -> None:
    inspector = inspect(engine)
    try:
        columns = {column["name"] for column in inspector.get_columns("servers")}
    except Exception:
        return

    migrations = [
        (
            "auto_start_with_manager",
            "ALTER TABLE servers "
            "ADD COLUMN auto_start_with_manager BOOLEAN NOT NULL DEFAULT 0",
        ),
        (
            "sleep_enabled",
            "ALTER TABLE servers "
            "ADD COLUMN sleep_enabled BOOLEAN NOT NULL DEFAULT 0",
        ),
        (
            "bleibt_aus",
            "ALTER TABLE servers "
            "ADD COLUMN bleibt_aus BOOLEAN NOT NULL DEFAULT 0",
        ),
        (
            "sleep_delay_seconds",
            "ALTER TABLE servers "
            "ADD COLUMN sleep_delay_seconds INTEGER NOT NULL DEFAULT 300",
        ),
        (
            "sleep_internal_port",
            "ALTER TABLE servers ADD COLUMN sleep_internal_port INTEGER",
        ),
        (
            "gateway_enabled",
            "ALTER TABLE servers ADD COLUMN gateway_enabled BOOLEAN NOT NULL DEFAULT 0",
        ),
        (
            "gateway_hostname",
            "ALTER TABLE servers ADD COLUMN gateway_hostname VARCHAR(255)",
        ),
        (
            "gateway_is_default",
            "ALTER TABLE servers ADD COLUMN gateway_is_default BOOLEAN NOT NULL DEFAULT 0",
        ),
        # Der erste Name muss ZEICHENGLEICH zur Modellspalte sein. Passt er nicht, steht
        # dieser Eintrag bei jedem Start erneut in pending, und das zweite ALTER wirft
        # "duplicate column name" aus dem engine.begin()-Block darunter - der hat kein
        # try, also startet die Anwendung dann nicht mehr.
        (
            "freimarken_enabled",
            "ALTER TABLE servers ADD COLUMN freimarken_enabled BOOLEAN NOT NULL DEFAULT 0",
        ),
    ]

    pending = [(name, sql) for name, sql in migrations if name not in columns]
    if not pending:
        return

    with engine.begin() as conn:
        for _name, sql in pending:
            conn.execute(text(sql))


def _ensure_installed_content_schema() -> None:
    """Neue Spalten fuer die Zuordnung manuell hinzugefuegter Inhalte idempotent nachziehen.

    SQLite kennt keine Migrations-Framework hier - dasselbe ALTER-falls-fehlt-Muster wie
    _ensure_server_schema. Bei einer frisch angelegten DB (create_all) sind die Spalten schon da.
    """
    inspector = inspect(engine)
    try:
        columns = {column["name"] for column in inspector.get_columns("installed_content")}
    except Exception:
        return

    migrations = [
        ("file_sha1", "ALTER TABLE installed_content ADD COLUMN file_sha1 VARCHAR(40)"),
        ("file_sha512", "ALTER TABLE installed_content ADD COLUMN file_sha512 VARCHAR(128)"),
        ("local_adopt_state", "ALTER TABLE installed_content ADD COLUMN local_adopt_state VARCHAR(16)"),
        ("declared_mc_version", "ALTER TABLE installed_content ADD COLUMN declared_mc_version VARCHAR(64)"),
    ]

    pending = [(name, sql) for name, sql in migrations if name not in columns]
    if not pending:
        return

    with engine.begin() as conn:
        for _name, sql in pending:
            conn.execute(text(sql))


def _ensure_modpack_state_schema() -> None:
    """``release_channel`` nachziehen - dasselbe ALTER-falls-fehlt-Muster."""
    try:
        columns = {column["name"]
                   for column in inspect(engine).get_columns("server_modpack_states")}
    except Exception:  # noqa: BLE001 - Tabelle noch nicht da
        return
    if "release_channel" in columns:
        return
    with engine.begin() as conn:
        conn.execute(text(
            "ALTER TABLE server_modpack_states ADD COLUMN release_channel VARCHAR(16)"))


def _ensure_backup_schema() -> None:
    """``datenbank_hinweis`` nachziehen - dasselbe ALTER-falls-fehlt-Muster.

    Bestehende Sicherungen behalten NULL, und das ist richtig: Fuer sie ist
    nicht nachvollziehbar, ob eine Plugin-Datenbank dabei war - sie war es
    naemlich nie. Ein nachtraeglich gesetztes "ja" waere eine Zusage ueber
    eine Datei, die niemand mehr pruefen kann.
    """
    inspector = inspect(engine)
    try:
        columns = {column["name"]
                   for column in inspector.get_columns("backups")}
    except Exception:  # noqa: BLE001 - Tabelle noch nicht da
        return
    if "datenbank_hinweis" in columns:
        return
    with engine.begin() as conn:
        conn.execute(text(
            "ALTER TABLE backups ADD COLUMN datenbank_hinweis TEXT"))


def _ensure_scheduled_job_schema() -> None:
    """``created_by_user_id`` nachziehen - dasselbe ALTER-falls-fehlt-Muster wie oben.

    Bestehende Jobs behalten NULL. Das ist Absicht: fuer sie ist nicht nachvollziehbar,
    wer sie angelegt hat, und ein Befehl mit Admin-Vorbehalt wird deshalb bei der
    Ausfuehrung abgewiesen (siehe process_service._darf_befehl). Besser ein Job, der
    einmal laut scheitert, als einer, der stillschweigend Operator-Rechte vergibt.
    """
    inspector = inspect(engine)
    try:
        columns = {column["name"] for column in inspector.get_columns("scheduled_jobs")}
    except Exception:  # noqa: BLE001 - Tabelle noch nicht da
        return
    if "created_by_user_id" in columns:
        return
    with engine.begin() as conn:
        conn.execute(text(
            "ALTER TABLE scheduled_jobs ADD COLUMN created_by_user_id INTEGER"))


def _ensure_wiki_schema() -> None:
    """Eindeutigkeit (seite_id, version) auch in einer wiki_versionen-Tabelle nachziehen,
    die vor dem UniqueConstraint im Modell entstand (create_all aendert keine Tabelle).
    Liegen schon doppelte Fassungen vor, bleibt es beim Versionsschutz im ORM."""
    inspector = inspect(engine)
    try:
        eindeutig = [u["column_names"] for u in inspector.get_unique_constraints("wiki_versionen")]
        eindeutig += [i["column_names"] for i in inspector.get_indexes("wiki_versionen")
                      if i.get("unique")]
    except Exception:  # noqa: BLE001 - Tabelle noch nicht da
        return
    if any(sorted(spalten) == ["seite_id", "version"] for spalten in eindeutig):
        return
    try:
        with engine.begin() as conn:
            conn.execute(text("CREATE UNIQUE INDEX IF NOT EXISTS uq_wiki_version_seite "
                              "ON wiki_versionen (seite_id, version)"))
    except Exception:  # noqa: BLE001 - doppelte Altfassungen: Index bleibt weg
        return


def _ensure_shop_schema() -> None:
    """``storno_mail_am``, ``storno_fehlversuche`` und ``storno_fehlversuch_am`` nachziehen -
    dasselbe ALTER-falls-fehlt-Muster wie oben, je Spalte fuer sich.

    Was VOR diesem Nachtrag storniert wurde, bekommt keine Mail mehr: Der Takt schickte
    sonst beim ersten Lauf jedem Kaeufer einer alten Stornierung eine Nachricht, womoeglich
    Wochen danach. Diese Belege tragen darum ihren Stornozeitpunkt auch als Stempel der
    Mail - "erledigt", nicht "gesendet" (die Liste der Bestellungen sagt es so); das UPDATE
    laeuft nur im selben Zug wie das ALTER.
    """
    inspector = inspect(engine)
    try:
        columns = {column["name"]
                   for column in inspector.get_columns("shop_bestellungen")}
    except Exception:  # noqa: BLE001 - Tabelle noch nicht da
        return
    if "storno_mail_am" not in columns:
        with engine.begin() as conn:
            conn.execute(text(
                "ALTER TABLE shop_bestellungen ADD COLUMN storno_mail_am DATETIME"))
            conn.execute(text(
                "UPDATE shop_bestellungen SET storno_mail_am = storniert_am "
                "WHERE storniert_am IS NOT NULL"))
    if "storno_fehlversuche" not in columns:
        with engine.begin() as conn:
            conn.execute(text("ALTER TABLE shop_bestellungen ADD COLUMN "
                              "storno_fehlversuche INTEGER NOT NULL DEFAULT 0"))
    if "storno_fehlversuch_am" not in columns:
        # NULL fuer jeden alten Beleg: Ein angefangener Fehlversuch wartet keinen Abstand ab.
        with engine.begin() as conn:
            conn.execute(text("ALTER TABLE shop_bestellungen ADD COLUMN "
                              "storno_fehlversuch_am DATETIME"))
    # [09.12.2026, Teil 8 P2] Erinnerungs- und Ablaufmail, Ruecknahme - NULL fuer jeden
    # alten Beleg. Die Mails gehen nur in ihrem Zeitfenster hinaus, also nie Wochen spaeter.
    for spalte in ("erinnerung_mail_am", "ablauf_mail_am", "zurueckgenommen_am",
                   "mitgliedsmail_fehlversuch_am"):
        if spalte not in columns:
            with engine.begin() as conn:
                conn.execute(text("ALTER TABLE shop_bestellungen ADD COLUMN "
                                  + spalte + " DATETIME"))
    # [P21] Fehlversuche der Mails "erinnerung"/"abgelaufen" - wie storno_fehlversuche.
    if "mitgliedsmail_fehlversuche" not in columns:
        with engine.begin() as conn:
            conn.execute(text("ALTER TABLE shop_bestellungen ADD COLUMN "
                              "mitgliedsmail_fehlversuche INTEGER NOT NULL DEFAULT 0"))
    # [P23] Hinweis ohne Fehlercharakter (Vorziehen) - leer fuer jeden alten Beleg.
    if "hinweis" not in columns:
        with engine.begin() as conn:
            conn.execute(text("ALTER TABLE shop_bestellungen ADD COLUMN "
                              "hinweis VARCHAR(300) NOT NULL DEFAULT ''"))
    # [P24] Die vom Vorziehen geaenderten Knoten einer Ruecknahme - leer fuer jeden alten
    # Beleg (dort greift weiter die Zeitgrenze in _knoten_laufender_plaene).
    if "vorgezogene_knoten" not in columns:
        with engine.begin() as conn:
            conn.execute(text("ALTER TABLE shop_bestellungen ADD COLUMN "
                              "vorgezogene_knoten TEXT NOT NULL DEFAULT ''"))
    # [24.12.2026] Gastkauf und Geschenke. Leer fuer jede alte Bestellung - ohne konto geht auch
    # keine Nachricht ins Spiel, sonst bekaemen sie alle Kaeufer von frueher nachtraeglich.
    for spalte, art in (("zahlung_zugelassen", "BOOLEAN NOT NULL DEFAULT 0"),
                        ("konto", "VARCHAR(32) NOT NULL DEFAULT ''"),
                        ("geschenk", "BOOLEAN NOT NULL DEFAULT 0"),
                        ("geschenk_fuer", "VARCHAR(40) NOT NULL DEFAULT ''"),
                        ("geschenk_von", "VARCHAR(40) NOT NULL DEFAULT ''"),
                        ("geschenk_von_gast", "BOOLEAN NOT NULL DEFAULT 0"),
                        ("gruss", "VARCHAR(200) NOT NULL DEFAULT ''"),
                        ("nachricht_am", "DATETIME"),
                        ("nachricht_versuche", "INTEGER NOT NULL DEFAULT 0")):
        if spalte not in columns:
            with engine.begin() as conn:
                conn.execute(text("ALTER TABLE shop_bestellungen ADD COLUMN "
                                  + spalte + " " + art))


def _normalize_runtime_states() -> None:
    with SessionLocal() as db:
        db.execute(
            update(Server)
            .where(
                Server.status.in_(
                    [
                        "running",
                        "starting",
                        "stopping",
                        "restarting",
                        "backup_running",
                    ]
                )
            )
            .values(status="stopped")
        )
        # 'provisioning' = ein beim Neustart unterbrochenes Duplizieren -> der Ordner ist nur
        # halb kopiert. NICHT als 'stopped' (= startbereit) ausgeben, sondern als 'error'
        # kennzeichnen, damit niemand einen unvollstaendigen Server startet.
        db.execute(
            update(Server)
            .where(Server.status == "provisioning")
            .values(status="error")
        )
        db.commit()


def _cleanup_orphaned_server_relations() -> None:
    with SessionLocal() as db:
        server_ids = select(Server.id)
        db.execute(delete(UserFavorit).where(~UserFavorit.server_id.in_(server_ids)))
        db.execute(delete(FehlenderInhalt).where(~FehlenderInhalt.server_id.in_(server_ids)))
        db.execute(delete(OffeneAenderung).where(~OffeneAenderung.server_id.in_(server_ids)))
        db.execute(delete(UserFavorit).where(~UserFavorit.user_id.in_(select(User.id))))
        job_ids = select(ScheduledJob.id)
        backup_ids = select(Backup.id)
        db.execute(delete(InstalledContent).where(~InstalledContent.server_id.in_(server_ids)))
        db.execute(delete(ServerPermission).where(~ServerPermission.server_id.in_(server_ids)))
        db.execute(delete(ScheduledJob).where(~ScheduledJob.server_id.in_(server_ids)))
        db.execute(delete(Backup).where(~Backup.server_id.in_(server_ids)))
        db.execute(delete(RestoreHistory).where(~RestoreHistory.server_id.in_(server_ids)))
        db.execute(delete(RestoreHistory).where(~RestoreHistory.backup_id.in_(backup_ids)))
        db.execute(delete(JobHistory).where(~JobHistory.scheduled_job_id.in_(job_ids)))
        db.execute(delete(PendingModpackInstall).where(~PendingModpackInstall.server_id.in_(server_ids)))
        db.execute(delete(ServerModpackState).where(~ServerModpackState.server_id.in_(server_ids)))
        db.commit()


def _ensure_server_storage_root() -> None:
    with SessionLocal() as db:
        ensure_server_storage_initialized(db)
        ensure_backup_storage_initialized(db)
        try:
            sync_detected_java_profiles(db, force=True)
        except Exception:
            # Auto-Erkennung darf den App-Start nicht blockieren.
            pass
