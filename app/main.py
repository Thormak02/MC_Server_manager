from contextlib import asynccontextmanager
from pathlib import Path

from fastapi import FastAPI
from fastapi.staticfiles import StaticFiles
from starlette.middleware.sessions import SessionMiddleware

from app.api.routers.ai_agent import router as ai_agent_router
from app.api.routers.auth import router as auth_router
from app.api.routers.avatars import router as avatars_router
from app.api.routers.backups import router as backups_router
from app.api.routers.console import router as console_router
from app.api.routers.content import router as content_router
from app.api.routers.dashboard import router as dashboard_router
from app.api.routers.explorer import router as explorer_router
from app.api.routers.fehlende import router as fehlende_router
from app.api.routers.fehlerberichte import router as fehlerberichte_router
from app.api.routers.files import router as files_router
from app.api.routers.freimarken import router as freimarken_router
from app.api.routers.konto import router as konto_router
from app.api.routers.java_profiles import router as java_profiles_router
from app.api.routers.meldungen import router as meldungen_router
from app.api.routers.modpacks import router as modpacks_router
from app.api.routers.monitoring import router as monitoring_router
from app.api.routers.provisioning import router as provisioning_router
from app.api.routers.schedules import router as schedules_router
from app.api.routers.security_events import router as security_events_router
from app.api.routers.servers import router as servers_router
from app.api.routers.shop import router as shop_router
from app.api.routers.server_templates import router as server_templates_router
from app.api.routers.datei_vorlagen import router as datei_vorlagen_router
from app.api.routers.entbannung import router as entbannung_router
from app.api.routers.dsgvo import router as dsgvo_router
from app.api.routers.system_status import router as system_status_router
from app.api.routers.users import router as users_router
from app.api.routers.wiki import router as wiki_router
from app.core.config import get_settings
from app.db.init_db import init_db
from app.middleware.anmeldung import RuecksprungMiddleware, SichereCookiesMiddleware
from app.middleware.csrf import CSRFSameOriginMiddleware
from app.services.schedule_service import sync_all_jobs
from app.services import gateway_service, hub_lobby_service, lobby_api_service, presence_bridge_service, proxy_service, sleep_proxy_service, viaproxy_service
from app.services.process_service import (
    reconcile_runtime_states_on_manager_startup,
    shutdown_all_managed_processes,
    start_servers_marked_for_manager_startup,
)
from app.tasks.scheduler import shutdown_scheduler, start_scheduler
from app.web.routes.pages import router as page_router
from app.websocket.console_ws import router as console_ws_router


@asynccontextmanager
async def lifespan(app: FastAPI):
    # Startup
    init_db()
    # Das Team-Wiki: fehlende Startseiten aus app/assets/wiki_team anlegen (nie
    # ueberschreiben). Ein Fehler wird nur protokolliert, der Start geht weiter.
    from app.services import wiki_service

    wiki_service.importiere_beim_start()
    reconcile_runtime_states_on_manager_startup()
    # Riss ein Modpack-Update mit dem Manager ab, kommt der alte Stand sofort zurueck.
    try:
        from app.services import modpack_update_service

        modpack_update_service.raeume_beim_managerstart()
    except Exception:  # noqa: BLE001 - der naechste Serverstart versucht es wieder
        pass
    # Lobby-Plugin automatisch neu bauen, wenn der Quelltext neuer ist als das gebaute Jar
    # (typisch nach einem Update/Deploy) -> kein vergessener Handklick "Lobby-Plugin bauen".
    from app.services import plugin_build_service
    plugin_build_service.maybe_autobuild_plugin()
    start_scheduler()
    sync_all_jobs()
    # Der Shop-Takt (alle 60 s). Eingetragen wird er immer; ab Werk tut er nichts, bis
    # er auf der Seite /shop eingeschaltet ist (shop.takt_an).
    from app.services import shop_takt_service

    shop_takt_service.melde_beim_planer_an()
    # Die Mails zum Konto der Spielerseite (alle 5 s): Codes fuer Registrierung, neues Geraet
    # und neues Passwort. Ohne Postfach oder ohne Spielerseite tut der Takt nichts.
    from app.services import seitenmail_service

    seitenmail_service.melde_beim_planer_an()
    # Zahlungen ueber PayPal Checkout (alle 3 s): Der Kaeufer wartet auf der Spielerseite. Ohne
    # eingerichtetes PayPal tut der Takt nichts.
    from app.services import zahlung_takt_service

    zahlung_takt_service.melde_beim_planer_an()
    # Der Melder der Bundesprojekte (alle 300 s): sagt dem Betreiber, wenn eines sein Ziel
    # erreicht hat. Meldet nur, wenn ein Meldeweg eingerichtet ist.
    from app.services import bundesprojekte_takt_service

    bundesprojekte_takt_service.melde_beim_planer_an()
    # Die Spieler-Auskunft (alle 3 s): Fragen von Spielerseite und Chat an die KI. Ab Werk
    # aus (ai.funktion.spieler_assistent und beide Kanaele) - dann fragt sie keine
    # Datenbank der Seite oder des Plugins ab.
    from app.services import ki_spieler_takt_service

    ki_spieler_takt_service.melde_beim_planer_an()
    # Die Karte (BlueMap) der Freimarken-Server: setzt ihre Dateien nach dem ersten Start
    # und laedt sie neu (alle 5 Minuten, sonst tut er nichts).
    from app.services import bluemap_service

    bluemap_service.melde_beim_planer_an()
    # Monitoring (jede Minute): Verlauf CPU/RAM/Spieler, TPS bei Paper/Purpur/Spigot,
    # Lag-Berichte. Weckt nichts, misst nur laufende Server.
    from app.services import monitoring_service

    monitoring_service.melde_beim_planer_an()
    # Papierkorb des Datei-Explorers: nachts weg, was aelter als sieben Tage ist.
    from app.services import explorer_service

    explorer_service.melde_beim_planer_an()
    # Gateway passend zum Netzwerk-Modus aufsetzen (vor dem Autostart, damit
    # Gateway-Server ihren internen Port bekommen, bevor der MC-Prozess bindet).
    gateway_service.reconcile_gateway()
    # Universal-Lobby (Python-Hub) hinter dem Gateway aufsetzen (gated hinter
    # hub_lobby_enabled; Default aus -> No-op, keine Regression).
    hub_lobby_service.reconcile_hub_lobby()
    # ViaProxy (Cross-Version-Uebersetzer vor dem Hub) aufsetzen (gated hinter
    # viaproxy_enabled; Default aus -> kein Prozess).
    viaproxy_service.reconcile_viaproxy()
    # Velocity (echter Proxy als Eingang) aufsetzen (gated hinter network_mode==velocity;
    # Default 'off'/'gateway' -> kein Prozess).
    proxy_service.reconcile_velocity()
    # Presence-Bridge-TCP-Endpoint (fuer das Paper-Avatar-Plugin) aufsetzen (gated hinter
    # presence_bridge_enabled; Default aus).
    presence_bridge_service.reconcile_presence_bridge()
    # Lobby-API: das Lobby-Plugin fragt hier VOR jedem Transfer nach, ob der Spieler auf
    # dem Ziel landen darf. Muss laufen, bevor Server starten - sonst waere die erste
    # Pruefung ungeprueft (fail-open) und jemand flaeche doch aus der Lobby.
    lobby_api_service.reconcile_lobby_api()
    # Laeuft oben ein Auto-Build des Lobby-Plugins, erst ihn abwarten. Sonst starten die
    # Server mit dem Jar der VORIGEN Fassung, und danach ist die Datei gesperrt - die Lobby
    # bliebe bis zum naechsten Neustart von Hand auf dem alten Stand, waehrend ihre frisch
    # geschriebene config.yml schon neue Felder enthaelt.
    if not plugin_build_service.warte_auf_build():
        print("[plugin-build] Build dauert ungewoehnlich lange - die Server starten mit dem "
              "vorhandenen Jar. Die Lobby braucht danach einen Neustart.")
    # Wartungspause [R58]: Anzeige (MOTD, Trennmeldung) fuer Server in Wartung wieder an,
    # eine unterbrochene Vorbereitung fortsetzen - vor dem Autostart, den die Startsperre
    # fuer diese Server abweist.
    from app.services import wartung_service

    wartung_service.anzeigen_beim_start()
    start_servers_marked_for_manager_startup()
    sleep_proxy_service.reconcile_proxies()
    sleep_proxy_service.start_idle_monitor()
    # Wache fuer die fest hinterlegten Operatoren: faengt ein Deop ab, das ohne die
    # uebliche Konsolenmeldung passiert (z.B. durch ein Rechte-Plugin). Das
    # Sofort-Zurueck-Oppen bei einem gewoehnlichen /deop laeuft dagegen direkt aus
    # der Konsolenauswertung heraus.
    from app.services import global_access_service

    global_access_service.starte_waechter()
    # Die Spielerseite (Konto, venv, Datenbank, Aufgabe, Caddyfile) stellt der Manager
    # selbst bereit - nach jedem Update, im Hintergrund, nur als SYSTEM.
    from app.services import spielerseite_bereitstellung_service

    spielerseite_bereitstellung_service.starte_beim_managerstart()
    try:
        yield
    finally:
        # Shutdown
        gateway_service.stop_gateway()
        hub_lobby_service.stop_hub_lobby()
        viaproxy_service.stop_viaproxy()
        proxy_service.stop_velocity()
        presence_bridge_service.stop_plugin_server()
        lobby_api_service.stop_server()
        sleep_proxy_service.shutdown_all()
        wartung_service.anzeigen_alle_aus()
        shutdown_all_managed_processes(preserve_for_restart=True)
        shutdown_scheduler()


def create_app() -> FastAPI:
    settings = get_settings()
    # /docs, /redoc und /openapi.json sind bei FastAPI standardmaessig offen - und zwar
    # OHNE Anmeldung, weil FastAPI sie selbst registriert und nur CSRF- und
    # Session-Middleware davorliegen. Bei einer aus dem Internet erreichbaren
    # Verwaltungsoberflaeche heisst das: jeder kann die komplette API-Struktur samt
    # Parametern auslesen. Deshalb nur im Debug-Betrieb an.
    api_docs = settings.debug
    app = FastAPI(
        title=settings.app_name,
        debug=settings.debug,
        lifespan=lifespan,
        docs_url="/docs" if api_docs else None,
        redoc_url="/redoc" if api_docs else None,
        openapi_url="/openapi.json" if api_docs else None,
    )

    app.add_middleware(
        CSRFSameOriginMiddleware,
        enabled=settings.csrf_protection_enabled,
    )
    app.add_middleware(RuecksprungMiddleware)
    app.add_middleware(
        SessionMiddleware,
        secret_key=settings.secret_key,
        session_cookie=settings.session_cookie_name,
        max_age=settings.session_max_age_seconds,
        same_site="lax",
        https_only=False,
    )
    # Zuletzt, also ganz aussen: Sie sieht auch das Cookie der SessionMiddleware.
    app.add_middleware(SichereCookiesMiddleware)

    static_dir = Path(__file__).resolve().parent / "web" / "static"
    app.mount("/static", StaticFiles(directory=str(static_dir)), name="static")

    # Oeffentlich (ohne Login) ausgelieferte, selbst-gehostete Resource Packs.
    # Clients laden hierueber den ueber server.properties gesetzten Pack.
    resourcepacks_dir = settings.data_dir / "resourcepacks"
    resourcepacks_dir.mkdir(parents=True, exist_ok=True)
    app.mount(
        "/resourcepacks",
        StaticFiles(directory=str(resourcepacks_dir)),
        name="resourcepacks",
    )

    from app.web.fehlerseiten import richte_ein as richte_fehlerseiten_ein

    richte_fehlerseiten_ein(app)

    app.include_router(page_router)
    app.include_router(ai_agent_router)
    app.include_router(auth_router)
    app.include_router(avatars_router)
    app.include_router(backups_router)
    app.include_router(console_router)
    app.include_router(content_router)
    app.include_router(dashboard_router)
    app.include_router(fehlende_router)
    app.include_router(fehlerberichte_router)
    app.include_router(explorer_router)
    app.include_router(files_router)
    app.include_router(freimarken_router)
    app.include_router(java_profiles_router)
    app.include_router(konto_router)
    app.include_router(meldungen_router)
    app.include_router(modpacks_router)
    app.include_router(monitoring_router)
    app.include_router(provisioning_router)
    app.include_router(schedules_router)
    app.include_router(security_events_router)
    app.include_router(servers_router)
    app.include_router(shop_router)
    app.include_router(server_templates_router)
    app.include_router(datei_vorlagen_router)
    app.include_router(entbannung_router)
    app.include_router(dsgvo_router)
    app.include_router(system_status_router)
    app.include_router(users_router)
    app.include_router(wiki_router)
    app.include_router(console_ws_router)

    return app


app = create_app()
