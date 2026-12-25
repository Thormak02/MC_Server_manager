import logging
from typing import Annotated

from fastapi import APIRouter, Depends, Form, HTTPException, Request, status
from fastapi.responses import HTMLResponse, JSONResponse, RedirectResponse
from sqlalchemy.orm import Session

from app.core.constants import UserRole
from app.db.session import get_db
from app.schemas.java_profile import JavaProfileCreate
from app.services import (
    ai_budget_service,
    ai_provider_service,
    ai_service,
    ai_settings_service,
    audit_service,
)
from app.services import anmeldung_service, benachrichtigung_service, meldung_service
from app.services.auth_service import get_current_user_from_session
from app.services.app_setting_service import (
    clear_backup_storage_override,
    clear_public_base_url_override,
    clear_server_storage_override,
    get_backup_storage_root,
    get_backup_storage_source,
    get_network_domain,
    get_network_domain_source,
    get_network_mode,
    get_network_mode_source,
    get_network_port,
    get_network_port_source,
    get_public_base_url,
    get_public_base_url_source,
    get_server_storage_root,
    get_server_storage_source,
    set_backup_storage_root,
    set_network_domain,
    set_network_mode,
    set_network_port,
    set_public_base_url,
    set_server_storage_root,
)
from app.services.java_profile_service import (
    create_java_profile,
    delete_java_profile,
    list_java_profiles,
    set_default_java_profile,
)
from app.services.java_runtime_service import (
    install_java_from_adoptium,
    install_java_with_winget,
    sync_detected_java_profiles,
)
from app.services.platform_settings_service import (
    get_provider_settings,
    list_platform_settings,
    update_provider_settings,
)
from app.services.update_service import (
    get_manager_update_status,
    trigger_manager_restart,
    trigger_manager_update,
)
from app.web.routes.pages import build_context, push_flash, templates


router = APIRouter(include_in_schema=False)
log = logging.getLogger(__name__)


def _require_super_admin(request: Request, db: Session):
    user = get_current_user_from_session(request, db)
    if user is None:
        return None
    if user.role != UserRole.SUPER_ADMIN.value:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")
    return user


def _to_bool(raw: str | bool | None) -> bool:
    if isinstance(raw, bool):
        return raw
    if raw is None:
        return False
    return raw.strip().lower() in {"1", "true", "on", "yes"}


# ------------------------------------------------------- Spieler-Auskunft (Reiter KI)

def _ki_teil(db: Session, name: str, aufruf):
    """Ein Dienstaufruf fuer den Block Spieler-Auskunft - oder None, wenn er scheitert.

    Die Seite schreibt dann "nicht lesbar" statt eines 500. Der Fehlertext geht weder an
    die Seite noch ins Log, nur seine Art: Er kann aus einer fremden Datenbank stammen.
    """
    try:
        return aufruf()
    except Exception as fehler:  # noqa: BLE001 - jeder Grund fuehrt zur gleichen Zeile
        db.rollback()
        log.warning("Spieler-Auskunft: %s nicht lesbar (%s).", name, type(fehler).__name__)
        return None


def _plugin_ki_schalter(server) -> bool | None:
    """``ki_assistent.an`` laut config.yml dieses Servers: True, False - oder None (nicht
    lesbar oder nicht gesetzt).

    Die Datei traegt die Zugangsdaten der Spieldatenbank. Gelesen wird sie mit dem Leser
    des Konfigurationseditors (wie ``lies_zugang`` es bei jeder Abfrage tut); weiter geht
    NUR dieser eine Wahrheitswert - kein anderer Wert und kein Fehlertext (eine Meldung
    des YAML-Lesers zitiert Zeilen der Datei).
    """
    import yaml

    from app.services import freimarken_service

    try:
        geladen = yaml.safe_load(freimarken_service.lies_datei(
            server, freimarken_service.PFAD_CONFIG))
    except Exception:  # noqa: BLE001 - fehlt, gesperrt, kaputt: alles "nicht lesbar"
        return None
    abschnitt = geladen.get("ki_assistent") if isinstance(geladen, dict) else None
    wert = abschnitt.get("an") if isinstance(abschnitt, dict) else None
    return wert if isinstance(wert, bool) else None


def _berlin(zeit) -> str:
    from app.services import ki_spieler_service

    if zeit is None:
        return "-"
    return ki_spieler_service.utc(zeit).astimezone(ki_spieler_service.ZONE).strftime(
        "%d.%m. %H:%M")


def _ki_auskunft(db: Session, current_user, einstellungen: dict) -> dict:
    """Was der Block Spieler-Auskunft zeigt. Jeder Teil fuer sich: Scheitert ein Dienst
    (Datenbank der Seite nicht erreichbar o. ae.), steht dort None - "nicht lesbar".

    Die letzten Fragen (mit Fragetext) holt NUR diese Seite, und nur fuer Admins
    (Entscheidung 9.1/8); sie gehen in kein Flash, kein Audit und kein Log.
    """
    from app.services import ki_spieler_service as kss
    from app.services import ki_wissen_service, shop_service

    werte = kss.werte(einstellungen)
    chat_an = kss.kanal_an(einstellungen, "chat")
    auskunft_an = _ki_teil(db, "Schalter",
                           lambda: ai_settings_service.spieler_auskunft_an(db)) is True

    def wissen() -> dict:
        stand = dict(ki_wissen_service.stand())
        stand["gebaut_text"] = _berlin(stand.get("gebaut_am")) if stand.get("gebaut_am") \
            else None
        return stand

    def abweichungen() -> dict:
        server = ki_wissen_service.wissens_server(db)
        if server is None:
            return {"server": None, "liste": []}
        return {"server": server.name, "liste": kss.mitglieds_abweichungen(server)}

    def plugin() -> list[dict]:
        zeilen = []
        for server in shop_service.freimarken_server(db):
            an = _plugin_ki_schalter(server)
            zeilen.append({"server": server.name, "an": an,
                           "ungleich": an is not None and an != chat_an})
        return zeilen

    def fragen() -> list[dict]:
        return [{"zeit": _berlin(f.get("gestellt_am")), "kanal": f.get("kanal"),
                 "zustand": f.get("zustand"), "frage": f.get("frage")}
                for f in kss.letzte_fragen(db, grenze=20)]

    darf_fragen = current_user.role in {UserRole.SUPER_ADMIN.value, UserRole.ADMIN.value}
    return {
        "werte": werte,
        "chat_an": chat_an,
        "modelle": ai_settings_service.modelle_fuer(kss.FUNKTION),
        "modell": ai_settings_service.modell_fuer(einstellungen, kss.FUNKTION),
        "verbrauch": _ki_teil(db, "Verbrauch", lambda: kss.verbrauch_monat(db, einstellungen)),
        "heute": _ki_teil(db, "Fragen heute", lambda: kss.fragen_heute(db)),
        "cache": _ki_teil(db, "Cache", lambda: kss.cache_trefferquote(db)),
        "wissen": _ki_teil(db, "Wissensstand", wissen),
        # Der Abgleich fragt Spiel- UND Seiten-Datenbank - nur bei eingeschalteter Auskunft
        # (ab Werk aus heisst: keine Abfrage fremder Datenbanken, auch nicht von hier).
        "abweichungen": (_ki_teil(db, "Mitglieds-Abweichungen", abweichungen)
                         if auskunft_an else {"aus": True}),
        "plugin": _ki_teil(db, "Plugin-Schalter", plugin),
        "darf_fragen": darf_fragen,
        "fragen": _ki_teil(db, "Letzte Fragen", fragen) if darf_fragen else None,
    }


@router.get("/settings", response_class=HTMLResponse)
def settings_page(
    request: Request,
    db: Session = Depends(get_db),
):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    from app.services import global_access_service

    profiles = list_java_profiles(db)
    server_storage_root = str(get_server_storage_root(db))
    server_storage_source = get_server_storage_source(db)
    backup_storage_root = str(get_backup_storage_root(db))
    backup_storage_source = get_backup_storage_source(db)
    from app.services.app_setting_service import (
        get_central_storage_root, get_nas_password, get_nas_user,
    )

    central_storage_root = get_central_storage_root(db)
    nas_user = get_nas_user(db)
    nas_password_set = bool(get_nas_password(db))
    public_base_url = get_public_base_url(db)
    public_base_url_source = get_public_base_url_source(db)
    network_port = get_network_port(db)
    network_port_source = get_network_port_source(db)
    network_domain = get_network_domain(db)
    network_domain_source = get_network_domain_source(db)
    network_mode = get_network_mode(db)
    network_mode_source = get_network_mode_source(db)
    from app.services import gateway_service
    from app.services.app_setting_service import get_dispatcher_enabled

    dispatcher_enabled = get_dispatcher_enabled(db)
    gateway_status = gateway_service.gateway_status_runtime()
    from app.services import hub_lobby_service, viaproxy_service
    from app.services.app_setting_service import (
        get_hub_lobby_enabled, get_hub_lobby_port, get_hub_lobby_vanilla_port,
        get_hub_lobby_replay, get_hub_lobby_vanilla_replay,
        get_viaproxy_enabled, get_viaproxy_port,
        get_velocity_kick_existing,
        get_presence_bridge_enabled,
        get_hub_name, get_hub_motd, get_hub_max_players,
        get_hub_whitelist_enabled, get_hub_whitelist,
    )

    universal_lobby = {
        "hub_enabled": get_hub_lobby_enabled(db),
        "hub_port": get_hub_lobby_port(db),
        "hub_vanilla_port": get_hub_lobby_vanilla_port(db),
        "hub_replay": get_hub_lobby_replay(db),
        "hub_vanilla_replay": get_hub_lobby_vanilla_replay(db),
        "viaproxy_enabled": get_viaproxy_enabled(db),
        "velocity_kick_existing": get_velocity_kick_existing(db),
        "viaproxy_port": get_viaproxy_port(db),
        "presence_bridge_enabled": get_presence_bridge_enabled(db),
        "hub_running": hub_lobby_service.is_running(),
        "viaproxy_running": viaproxy_service.is_running(),
        "hub_name": get_hub_name(db),
        "hub_motd": get_hub_motd(db),
        "hub_motd_zeilen": _netz_motd_zeilen(get_hub_motd(db)),
        "hub_max_players": get_hub_max_players(db),
        "hub_whitelist_enabled": get_hub_whitelist_enabled(db),
        "hub_whitelist": get_hub_whitelist(db),
    }
    from app.services import plugin_build_service, proxy_service
    from app.services.app_setting_service import get_velocity_version

    velocity_running = proxy_service.is_running()
    velocity_version = get_velocity_version(db)
    velocity_installed_version = proxy_service.installed_velocity_version()
    velocity_via_plugins = proxy_service.installed_via_plugins()
    velocity_log_tail = proxy_service.log_tail(80)
    from app.services import presence_bridge_service
    bridge_status = presence_bridge_service.bridge_status()
    from app.services import hub_lobby_service
    hub_world_status = hub_lobby_service.hub_world_status()
    plugin_build_status = plugin_build_service.last_build_status()
    plugin_building = plugin_build_service.is_building()
    platform_settings = list_platform_settings(db, include_secrets=False)
    manager_update_status = get_manager_update_status(fetch_remote=False)
    # Haengengebliebene KI-Vorbuchungen aufraeumen, bevor die Liste angezeigt wird: sonst
    # stehen sie fuer immer auf "laeuft" und sehen nach einem Dauerlauf aus. Der Verbrauch
    # ist davon unabhaengig, den uebergeht verbrauch_monat_cent ohnehin.
    ai_budget_service.raeume_haengende_auf(db)
    ki_aufrufe = ai_budget_service.letzte_aufrufe(db, grenze=25)
    ki_einstellungen = ai_settings_service.hole_einstellungen(db)
    ki_auskunft = _ki_auskunft(db, current_user, ki_einstellungen)
    return templates.TemplateResponse(
        request,
        "settings.html",
        build_context(
            request,
            current_user=current_user,
            page_title="Einstellungen",
            abmelde_fristen=anmeldung_service.FRISTEN,
            meldeweg=meldung_service.einstellungen(db),
            mailname=meldung_service.absender_manager(db),
            meldungen=benachrichtigung_service.tabelle(db),
            abmelde_frist=anmeldung_service.frist_minuten(db),
            profiles=profiles,
            server_storage_root=server_storage_root,
            server_storage_source=server_storage_source,
            backup_storage_root=backup_storage_root,
            central_storage_root=central_storage_root,
            nas_user=nas_user,
            nas_password_set=nas_password_set,
            backup_storage_source=backup_storage_source,
            public_base_url=public_base_url,
            public_base_url_source=public_base_url_source,
            network_port=network_port,
            network_port_source=network_port_source,
            network_domain=network_domain,
            network_domain_source=network_domain_source,
            network_mode=network_mode,
            network_mode_source=network_mode_source,
            dispatcher_enabled=dispatcher_enabled,
            universal_lobby=universal_lobby,
            globale_listen=global_access_service.alle_listen(db),
            ki=ai_settings_service.hole_einstellungen(db),
            ki_budget=ai_budget_service.budget_stand(
                db, ai_settings_service.hole_einstellungen(db)),
            ki_funktionen=ai_settings_service.FUNKTIONEN,
            ki_modelle=ai_provider_service.MODELLE,
            ki_anbieter_hinweis=ai_provider_service.hole_anbieter().schluessel_hinweis,
            ki_aufrufe=ki_aufrufe,
            ki_auskunft=ki_auskunft,
            velocity_running=velocity_running,
            velocity_version=velocity_version,
            velocity_installed_version=velocity_installed_version,
            velocity_via_plugins=velocity_via_plugins,
            velocity_log_tail=velocity_log_tail,
            bridge_status=bridge_status,
            hub_world_status=hub_world_status,
            plugin_build_status=plugin_build_status,
            plugin_building=plugin_building,
            gateway_status=gateway_status,
            platform_settings=platform_settings,
            manager_update_status=manager_update_status,
        ),
    )


@router.post("/settings/network")
def update_network_settings_action(
    request: Request,
    network_mode: Annotated[str | None, Form()] = None,
    network_port: Annotated[str | None, Form()] = None,
    network_domain: Annotated[str | None, Form()] = None,
    dispatcher_enabled: Annotated[bool, Form()] = False,
    db: Session = Depends(get_db),
):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    try:
        raw_port = (network_port or "").strip()
        if raw_port:
            set_network_port(db, int(raw_port))
        set_network_domain(db, network_domain)
        from app.services.app_setting_service import set_dispatcher_enabled

        set_dispatcher_enabled(db, dispatcher_enabled)
        mode = set_network_mode(db, network_mode or "off")
    except (ValueError, TypeError) as exc:
        push_flash(request, str(exc), "error")
        return RedirectResponse(url="/settings", status_code=303)

    # Front-Door sofort an den neuen Modus angleichen. Gateway und Velocity teilen sich
    # den network_port -> den VERLIERER zuerst stoppen, dann den Gewinner binden.
    try:
        from app.services import gateway_service, proxy_service

        if mode == "velocity":
            gateway_service.reconcile_gateway()       # Modus!=gateway -> Gateway stoppt, Port frei
            proxy_service.reconcile_velocity_async()  # Velocity im Hintergrund hochziehen
        else:
            proxy_service.stop_velocity()             # schnell: Velocity aus, Port frei
            gateway_service.reconcile_gateway()       # Gateway bindet (falls mode==gateway)
    except Exception:  # noqa: BLE001
        pass
    # Lobby-Plugin-config an die (evtl. geaenderte) Domain angleichen.
    try:
        from app.services import lobby_service

        lobby_service.sync_lobby_plugin(db)
    except Exception:  # noqa: BLE001
        pass

    audit_service.log_action(
        db,
        action="settings.network_update",
        user_id=current_user.id,
        details=f"mode={mode} port={raw_port or '(unverändert)'}",
    )
    push_flash(request, "Netzwerk gespeichert (Modus: "
               + {"off": "Aus", "gateway": "Nur Gateway", "velocity": "Alles zusammen"}.get(mode, mode)
               + ").", "success")
    return RedirectResponse(url="/settings", status_code=303)


@router.post("/settings/lobby/auto-create")
def auto_create_lobby_action(request: Request, db: Session = Depends(get_db)):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    from app.services import lobby_service

    try:
        ok, message, server_id = lobby_service.create_auto_lobby(
            db, initiated_by_user_id=current_user.id
        )
    except Exception as exc:  # noqa: BLE001
        push_flash(request, f"Die Lobby konnte nicht angelegt werden: {exc}", "error")
        return RedirectResponse(url="/settings", status_code=303)

    push_flash(request, message, "success" if ok else "error")
    if ok and server_id:
        return RedirectResponse(url=f"/servers/{server_id}", status_code=303)
    return RedirectResponse(url="/settings", status_code=303)


@router.post("/settings/velocity/auto-create")
def auto_create_velocity_action(request: Request, db: Session = Depends(get_db)):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    from app.services import lobby_service

    try:
        ok, message, server_id = lobby_service.create_velocity_lobby(
            db, initiated_by_user_id=current_user.id
        )
    except Exception as exc:  # noqa: BLE001
        push_flash(request, f"Velocity-Einrichtung fehlgeschlagen: {exc}", "error")
        return RedirectResponse(url="/settings", status_code=303)

    push_flash(request, message, "success" if ok else "error")
    if ok and server_id:
        return RedirectResponse(url=f"/servers/{server_id}", status_code=303)
    return RedirectResponse(url="/settings", status_code=303)


@router.post("/settings/velocity/restart")
def restart_velocity_action(request: Request, db: Session = Depends(get_db)):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    from app.services import app_setting_service, proxy_service

    if app_setting_service.get_network_mode(db) != "velocity":
        push_flash(request, "Velocity läuft nur im Modus \"Alles zusammen\". Stelle zuerst den Modus um.", "error")
        return RedirectResponse(url="/settings", status_code=303)

    proxy_service.restart_velocity_async()
    push_flash(
        request,
        "Velocity wird neu gestartet und lädt die neuesten Via-Plugins. Das dauert bis zu "
        "30 Sekunden. Lade die Seite dann neu; die Versionen stehen unter Velocity-Diagnose.",
        "success",
    )
    return RedirectResponse(url="/settings", status_code=303)


@router.post("/settings/lobby/build-plugin")
def build_lobby_plugin_action(request: Request, db: Session = Depends(get_db)):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    from app.services import plugin_build_service

    started = plugin_build_service.run_build_async(user_id=current_user.id)
    if started:
        push_flash(
            request,
            "Das Lobby-Plugin wird gebaut, das dauert etwa eine Minute. Lade die Seite dann neu. "
            "Klappt es, wird es verteilt; starte danach die Lobby neu.",
            "success",
        )
    else:
        push_flash(request, "Das Plugin wird schon gebaut. Bitte auf das Ergebnis warten.", "error")
    return RedirectResponse(url="/settings", status_code=303)


@router.post("/settings/lobby/deploy-world")
def deploy_lobby_world_action(request: Request, db: Session = Depends(get_db)):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    from app.services import lobby_service

    ok, message = lobby_service.deploy_lobby_world(db, overwrite=True)
    push_flash(request, message, "success" if ok else "error")
    return RedirectResponse(url="/settings", status_code=303)


@router.post("/settings/hub/rebake")
def rebake_hub_world_action(request: Request, db: Session = Depends(get_db)):
    """Hub neu starten -> backt die live Lobby-Welt frisch (nach /setworldspawn + Bauen). Zeigt
    danach, ob die gebackene Welt oder die Plattform serviert wird - und bei Fallback WARUM."""
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    from app.services import app_setting_service, hub_lobby_service, lobby_service, world_bake_service

    if not app_setting_service.get_hub_lobby_enabled(db):
        push_flash(request, "Der Hub ist aus. Er läuft nur im Modus \"Alles zusammen\".", "error")
        return RedirectResponse(url="/settings", status_code=303)

    hub_lobby_service.restart_hub_lobby()
    st = hub_lobby_service.hub_world_status()
    if st.get("baked"):
        push_flash(
            request,
            f"Hub-Welt neu gebaut ({st['chunk_packets']} Chunks um Spawn {st.get('origin')}). "
            f"Verbinde dich mit Mods neu, dann siehst du die Lobby-Welt statt der Steinplatte.",
            "success",
        )
    else:
        lwd = lobby_service.default_lobby_world_dir()
        if not lwd:
            why = ("keine Lobby-Welt gefunden. Lade erst die mitgelieferte Lobby-Welt und starte die Lobby.")
        else:
            from app.services import audit_service, hub_service

            diag = world_bake_service.diagnose_lobby_bake(lwd, radius=hub_service._BAKE_RADIUS)
            # Volle Diagnose ins Audit-Log (per DB-Snapshot remote lesbar).
            try:
                audit_service.log_action(
                    db, action="hub.bake_diagnose", user_id=current_user.id, server_id=None,
                    details=(f"dir={diag.get('world_dir')} level_dat={diag.get('level_dat')} "
                             f"dv={diag.get('data_version')} spawn={diag.get('spawn')} "
                             f"explicit={diag.get('spawn_explicit')} center={diag.get('center_chunk')} "
                             f"region={diag.get('region_file')}({diag.get('region_exists')}) "
                             f"chunks={diag.get('chunks_baked')} err={diag.get('error')} "
                             f"region_count={diag.get('region_count')} "
                             f"region_sample={diag.get('region_sample')} "
                             f"subdirs={diag.get('world_subdirs')} "
                             f"spawn_hits={diag.get('spawn_hits')}"))
            except Exception:  # noqa: BLE001 - Diagnose-Log darf den Request nie kippen
                pass
            if not diag.get("level_dat"):
                why = "keine level.dat gefunden. Lade die mitgelieferte Lobby-Welt noch einmal."
            elif not diag.get("spawn_explicit"):
                why = (f"KEIN Welt-Spawn in level.dat (DataVersion {diag.get('data_version')}). In der Lobby "
                       "/setworldspawn + /save-all ausführen, dann erneut backen.")
            elif diag.get("chunks_baked", 0) == 0:
                why = (f"Spawn {diag.get('spawn')} gesetzt, aber 0 Chunks um Chunk {diag.get('center_chunk')} "
                       f"(Region {diag.get('region_file')} vorhanden={diag.get('region_exists')}) - "
                       "leerer Bereich oder Region gesperrt (Lobby läuft).")
            else:
                why = (f"Spawn + {diag.get('chunks_baked')} Chunks lesbar - aber Hub-Bake dennoch "
                       "fehlgeschlagen. Bitte melden.")
        push_flash(request, f"Der Hub zeigt nur die Steinplatte: {why}", "error")
    return RedirectResponse(url="/settings", status_code=303)


@router.post("/settings/hub/auto-create")
def auto_create_hub_action(request: Request, db: Session = Depends(get_db)):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    from app.services import hub_setup_service

    try:
        ok, message = hub_setup_service.create_auto_hub(
            db, initiated_by_user_id=current_user.id
        )
    except Exception as exc:  # noqa: BLE001
        push_flash(request, f"Hub-Einrichtung fehlgeschlagen: {exc}", "error")
        return RedirectResponse(url="/settings", status_code=303)

    push_flash(request, message, "success" if ok else "error")
    return RedirectResponse(url="/settings", status_code=303)


@router.post("/hub/start")
def hub_start_action(request: Request, db: Session = Depends(get_db)):
    return _set_hub_running(request, db, enabled=True)


@router.post("/hub/stop")
def hub_stop_action(request: Request, db: Session = Depends(get_db)):
    return _set_hub_running(request, db, enabled=False)


def _set_hub_running(request: Request, db: Session, *, enabled: bool):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    from app.services import app_setting_service as A

    A.set_hub_lobby_enabled(db, enabled)
    running = enabled
    try:
        from app.services import gateway_service, hub_lobby_service

        hub_lobby_service.reconcile_hub_lobby()
        gateway_service.reconcile_gateway()
        running = hub_lobby_service.is_running()
    except Exception:  # noqa: BLE001
        pass

    audit_service.log_action(
        db,
        action="hub.start" if enabled else "hub.stop",
        user_id=current_user.id,
        details=f"running={running}",
    )
    if enabled:
        msg = "Universal-Hub gestartet." if running else (
            "Universal-Hub aktiviert, Listener läuft aber (noch) nicht - meist fehlt ein Replay.")
    else:
        msg = "Universal-Hub gestoppt."
    push_flash(request, msg, "success" if (running or not enabled) else "error")
    return RedirectResponse(url="/dashboard", status_code=303)


@router.post("/settings/lobby/sync-plugin")
def sync_lobby_plugin_action(request: Request, db: Session = Depends(get_db)):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    from app.services import lobby_service

    try:
        ok, message = lobby_service.sync_lobby_plugin(db)
    except Exception as exc:  # noqa: BLE001
        push_flash(request, f"Das Server-Menü konnte nicht erzeugt werden: {exc}", "error")
        return RedirectResponse(url="/settings", status_code=303)

    push_flash(request, message, "success" if ok else "error")
    return RedirectResponse(url="/settings", status_code=303)


@router.post("/settings/lobby/install-multiversion")
def install_multiversion_action(request: Request, db: Session = Depends(get_db)):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    from sqlalchemy import select

    from app.models.server import Server
    from app.services import viaversion_service

    lobby = db.scalar(select(Server).where(Server.gateway_is_default.is_(True)))
    if lobby is None:
        push_flash(request, "Es gibt noch keine Lobby. Lege zuerst die Paper-Lobby an.", "error")
        return RedirectResponse(url="/settings", status_code=303)

    try:
        ok, message = viaversion_service.install_multiversion(lobby.base_path, lobby.mc_version)
    except Exception as exc:  # noqa: BLE001
        push_flash(request, f"ViaVersion konnte nicht installiert werden: {exc}", "error")
        return RedirectResponse(url="/settings", status_code=303)

    if ok:
        message += " Lobby neu starten, damit die Plugins laden."
    push_flash(request, message, "success" if ok else "error")
    return RedirectResponse(url="/settings", status_code=303)


def _netz_motd_zeilen(motd: str | None) -> list[str]:
    """Die Netzwerk-MOTD als zwei Zeilen fuer den Editor."""
    from app.services.server_service import motd_zerlegen

    return motd_zerlegen(motd or "")


def _netz_motd_aus_formular(vorhanden: str | None, zeile1: str | None,
                            zeile2: str | None) -> str:
    """Zwei Editor-Zeilen zu EINER MOTD - mit denselben Regeln wie beim Server
    (keine fremden Zeilentrenner). Fehlt ein Feld, bleibt dessen alte Zeile."""
    from app.services.server_service import motd_bauen, motd_zerlegen

    alt = motd_zerlegen(vorhanden or "")
    return motd_bauen(
        zeile1 if zeile1 is not None else alt[0],
        zeile2 if zeile2 is not None else alt[1],
    )


@router.post("/settings/universal-lobby")
def update_universal_lobby_action(
    request: Request,
    hub_lobby_enabled: Annotated[bool, Form()] = False,
    hub_lobby_port: Annotated[str | None, Form()] = None,
    hub_lobby_vanilla_port: Annotated[str | None, Form()] = None,
    hub_lobby_replay: Annotated[str | None, Form()] = None,
    hub_lobby_vanilla_replay: Annotated[str | None, Form()] = None,
    viaproxy_enabled: Annotated[bool, Form()] = False,
    velocity_kick_existing: Annotated[str | None, Form()] = None,
    viaproxy_port: Annotated[str | None, Form()] = None,
    presence_bridge_enabled: Annotated[bool, Form()] = False,
    hub_name: Annotated[str | None, Form()] = None,
    hub_motd: Annotated[str | None, Form()] = None,
    hub_motd_zeile1: Annotated[str | None, Form()] = None,
    hub_motd_zeile2: Annotated[str | None, Form()] = None,
    hub_max_players: Annotated[str | None, Form()] = None,
    hub_whitelist_enabled: Annotated[bool, Form()] = False,
    hub_whitelist: Annotated[str | None, Form()] = None,
    db: Session = Depends(get_db),
):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    from app.services import app_setting_service as A

    # Der MOTD-Editor schickt zwei Zeilen; das alte Einzelfeld ``hub_motd`` gilt weiter.
    if hub_motd_zeile1 is not None or hub_motd_zeile2 is not None:
        hub_motd = _netz_motd_aus_formular(A.get_hub_motd(db), hub_motd_zeile1, hub_motd_zeile2)

    try:
        if (hub_lobby_port or "").strip():
            A.set_hub_lobby_port(db, int(hub_lobby_port))
        if (hub_lobby_vanilla_port or "").strip():
            A.set_hub_lobby_vanilla_port(db, int(hub_lobby_vanilla_port))
        if (viaproxy_port or "").strip():
            A.set_viaproxy_port(db, int(viaproxy_port))
        if (hub_max_players or "").strip():
            A.set_hub_max_players(db, int(hub_max_players))
        A.set_hub_lobby_replay(db, hub_lobby_replay)
        A.set_hub_lobby_vanilla_replay(db, hub_lobby_vanilla_replay)
        A.set_hub_name(db, hub_name)
        A.set_hub_motd(db, hub_motd)
        A.set_hub_whitelist(db, hub_whitelist)
        A.set_hub_whitelist_enabled(db, hub_whitelist_enabled)
        A.set_hub_lobby_enabled(db, hub_lobby_enabled)
        A.set_viaproxy_enabled(db, viaproxy_enabled)
        if velocity_kick_existing is not None:
            A.set_velocity_kick_existing(db, velocity_kick_existing == "ersetzen")
        A.set_presence_bridge_enabled(db, presence_bridge_enabled)
    except (ValueError, TypeError) as exc:
        push_flash(request, str(exc), "error")
        return RedirectResponse(url="/settings", status_code=303)

    # Sofort anwenden: Hub-Listener, ViaProxy-Prozess und Gateway-Routen angleichen.
    try:
        from app.services import gateway_service, hub_lobby_service, viaproxy_service

        hub_lobby_service.reconcile_hub_lobby()
        viaproxy_service.reconcile_viaproxy()
        gateway_service.reconcile_gateway()
    except Exception:  # noqa: BLE001
        pass

    audit_service.log_action(
        db,
        action="settings.universal_lobby_update",
        user_id=current_user.id,
        details=f"hub={hub_lobby_enabled} viaproxy={viaproxy_enabled}",
    )
    push_flash(request, "Universal-Lobby-Einstellungen gespeichert.", "success")
    return RedirectResponse(url="/settings", status_code=303)


@router.post("/settings/server-storage")
def update_server_storage_action(
    request: Request,
    server_storage_root: Annotated[str | None, Form()] = None,
    reset_to_default: Annotated[bool, Form()] = False,
    db: Session = Depends(get_db),
):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    try:
        if reset_to_default:
            new_path = clear_server_storage_override(db)
            source = get_server_storage_source(db)
            push_flash(
                request,
                f"Ordner für neue Server zurückgesetzt: {new_path}",
                "success",
            )
            audit_service.log_action(
                db,
                action="settings.server_storage_reset",
                user_id=current_user.id,
                details=f"path={new_path}",
            )
            return RedirectResponse(url="/settings", status_code=303)

        raw = (server_storage_root or "").strip()
        if not raw:
            raise ValueError("Bitte einen gültigen Pfad angeben oder Zurücksetzen nutzen.")
        new_path = set_server_storage_root(db, raw)
    except ValueError as exc:
        push_flash(request, str(exc), "error")
        return RedirectResponse(url="/settings", status_code=303)

    audit_service.log_action(
        db,
        action="settings.server_storage_update",
        user_id=current_user.id,
        details=f"path={new_path}",
    )
    push_flash(request, f"Ordner für neue Server gespeichert: {new_path}", "success")
    return RedirectResponse(url="/settings", status_code=303)


@router.post("/settings/backup-storage")
def update_backup_storage_action(
    request: Request,
    backup_storage_root: Annotated[str | None, Form()] = None,
    reset_to_default: Annotated[bool, Form()] = False,
    db: Session = Depends(get_db),
):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    try:
        if reset_to_default:
            new_path = clear_backup_storage_override(db)
            source = get_backup_storage_source(db)
            push_flash(
                request,
                f"Backup-Ordner zurückgesetzt: {new_path}",
                "success",
            )
            audit_service.log_action(
                db,
                action="settings.backup_storage_reset",
                user_id=current_user.id,
                details=f"path={new_path}",
            )
            return RedirectResponse(url="/settings", status_code=303)

        raw = (backup_storage_root or "").strip()
        if not raw:
            raise ValueError("Bitte einen gültigen Pfad angeben oder Zurücksetzen nutzen.")
        new_path = set_backup_storage_root(db, raw)
    except ValueError as exc:
        push_flash(request, str(exc), "error")
        return RedirectResponse(url="/settings", status_code=303)

    audit_service.log_action(
        db,
        action="settings.backup_storage_update",
        user_id=current_user.id,
        details=f"path={new_path}",
    )
    push_flash(request, f"Backup-Ordner gespeichert: {new_path}", "success")
    return RedirectResponse(url="/settings", status_code=303)


@router.post("/settings/central-storage")
def update_central_storage_action(
    request: Request,
    central_storage_root: Annotated[str | None, Form()] = None,
    action: Annotated[str | None, Form()] = None,  # save | test | clear
    nas_user: Annotated[str | None, Form()] = None,
    nas_password: Annotated[str | None, Form()] = None,
    db: Session = Depends(get_db),
):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    from pathlib import Path

    from app.services import app_setting_service as A
    from app.services import central_storage_service

    raw = (central_storage_root or "").strip()

    if action == "clear":
        A.set_central_storage_root(db, None)
        A.set_nas_user(db, None)
        A.set_nas_password(db, None)
        try:
            A.clear_backup_storage_override(db)  # Backups zurueck auf Standard/lokal
        except Exception:  # noqa: BLE001
            pass
        audit_service.log_action(db, action="settings.central_storage_clear",
                                 user_id=current_user.id, details="cleared")
        push_flash(request, "Zentrales Verzeichnis entfernt. Logs und Backups bleiben wieder auf diesem PC.", "success")
        return RedirectResponse(url="/settings", status_code=303)

    # NAS-Anmeldung fuer test + save speichern (Passwort leer = beibehalten), damit die
    # Schreibprobe/Verbindung sie sofort nutzt.
    A.set_nas_user(db, (nas_user or "").strip() or None)
    if (nas_password or "").strip():
        A.set_nas_password(db, nas_password)

    if action == "test":
        ok, msg = central_storage_service.probe_now(raw)
        push_flash(request, msg, "success" if ok else "error")
        return RedirectResponse(url="/settings", status_code=303)

    if not raw:
        A.set_central_storage_root(db, None)
        try:
            A.clear_backup_storage_override(db)
        except Exception:  # noqa: BLE001
            pass
        push_flash(request, "Kein Pfad angegeben. Alles bleibt auf diesem PC (data/).", "success")
        return RedirectResponse(url="/settings", status_code=303)

    ok, msg = central_storage_service.probe_now(raw)
    # Pfad merken: Logs faellt bei Nicht-Erreichbarkeit automatisch auf lokal zurueck.
    A.set_central_storage_root(db, raw)
    backups_path = "(lokal - kein NAS-Schreibzugriff)"
    if ok:
        # Backups NUR auf die NAS zeigen, wenn wirklich beschreibbar (fuer Backups gibt es
        # keinen Auto-Fallback - sonst wuerden Backups auf ein totes Ziel schreiben).
        backups_path = str(Path(raw) / "backups")
        try:
            A.set_backup_storage_root(db, backups_path)
        except Exception:  # noqa: BLE001
            backups_path = "(Backup-Pfad manuell setzen)"
    audit_service.log_action(db, action="settings.central_storage_update",
                             user_id=current_user.id, details=f"root={raw} probe_ok={ok}")
    if ok:
        push_flash(request, (f"NAS-Verzeichnis aktiv. Logs -> {raw}\\logs, "
                             f"Backups -> {backups_path}, DB-Snapshots -> {raw}\\db-snapshots."), "success")
    else:
        push_flash(request, (f"Pfad gespeichert, aber der Manager kann dort nicht schreiben: {msg}. "
                             "Logs bleiben auf diesem PC, der Backup-Ordner wurde nicht umgestellt. "
                             "Meist fehlt dem Windows-Dienst die Anmeldung am NAS."), "error")
    return RedirectResponse(url="/settings", status_code=303)


@router.post("/settings/public-url")
def update_public_url_action(
    request: Request,
    public_base_url: Annotated[str | None, Form()] = None,
    reset_to_default: Annotated[bool, Form()] = False,
    db: Session = Depends(get_db),
):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    try:
        if reset_to_default:
            new_url = clear_public_base_url_override(db)
            source = get_public_base_url_source(db)
            push_flash(
                request,
                f"Öffentliche Adresse zurückgesetzt: {new_url or 'leer'}",
                "success",
            )
            audit_service.log_action(
                db,
                action="settings.public_url_reset",
                user_id=current_user.id,
                details=f"url={new_url}",
            )
            return RedirectResponse(url="/settings", status_code=303)

        new_url = set_public_base_url(db, public_base_url or "")
    except ValueError as exc:
        push_flash(request, str(exc), "error")
        return RedirectResponse(url="/settings", status_code=303)

    audit_service.log_action(
        db,
        action="settings.public_url_update",
        user_id=current_user.id,
        details=f"url={new_url}",
    )
    push_flash(request, f"Öffentliche Adresse gespeichert: {new_url}", "success")
    return RedirectResponse(url="/settings", status_code=303)


@router.post("/settings/platform/{provider_name}")
def update_platform_settings_action(
    request: Request,
    provider_name: str,
    enabled: Annotated[str | None, Form()] = None,
    api_key: Annotated[str | None, Form()] = None,
    clear_api_key: Annotated[str | None, Form()] = None,
    user_agent: Annotated[str | None, Form()] = None,
    db: Session = Depends(get_db),
):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    provider = (provider_name or "").strip().lower()
    updates: dict[str, object] = {"enabled": _to_bool(enabled)}
    if provider == "curseforge":
        normalized_key = (api_key or "").strip()
        if _to_bool(clear_api_key):
            updates["api_key"] = ""
        elif normalized_key:
            updates["api_key"] = normalized_key
    elif provider == "modrinth":
        updates["user_agent"] = (user_agent or "").strip()
    else:
        push_flash(request, "Unbekannter Provider.", "error")
        return RedirectResponse(url="/settings", status_code=303)

    try:
        update_provider_settings(db, provider_name=provider, updates=updates)
    except ValueError as exc:
        push_flash(request, str(exc), "error")
        return RedirectResponse(url="/settings", status_code=303)

    audit_service.log_action(
        db,
        action="settings.platform_update",
        user_id=current_user.id,
        details=f"provider={provider}",
    )
    push_flash(request, f"{ {'modrinth': 'Modrinth', 'curseforge': 'CurseForge'}.get(provider, provider)} gespeichert.", "success")
    return RedirectResponse(url="/settings", status_code=303)


@router.post("/settings/manager-update/check")
def check_manager_update_action(
    request: Request,
    db: Session = Depends(get_db),
):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    status_info = get_manager_update_status(fetch_remote=True)
    if status_info.ok:
        kind = "success" if not status_info.has_update else "info"
    else:
        kind = "error"
    push_flash(request, status_info.message, kind)
    audit_service.log_action(
        db,
        action="settings.manager_update_check",
        user_id=current_user.id,
        details=(
            f"ok={status_info.ok} branch={status_info.branch} "
            f"ahead={status_info.ahead_count} behind={status_info.behind_count} dirty={status_info.dirty}"
        ),
    )
    return RedirectResponse(url="/settings", status_code=303)


@router.post("/settings/manager-update/apply")
def apply_manager_update_action(
    request: Request,
    force: str = Form(default=""),
    db: Session = Depends(get_db),
):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    force_flag = force.strip().lower() in {"1", "true", "on", "yes"}
    ok, message = trigger_manager_update(force=force_flag)
    push_flash(request, message, "success" if ok else "error")
    audit_service.log_action(
        db,
        action="settings.manager_update_apply",
        user_id=current_user.id,
        details=f"ok={ok} force={force_flag} message={message}",
    )
    return RedirectResponse(url="/settings", status_code=303)


@router.post("/settings/manager/restart")
def restart_manager_action(
    request: Request,
    db: Session = Depends(get_db),
):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    ok, message = trigger_manager_restart()
    push_flash(request, message, "success" if ok else "error")
    audit_service.log_action(
        db,
        action="settings.manager_restart",
        user_id=current_user.id,
        details=f"ok={ok} message={message}",
    )
    return RedirectResponse(url="/settings", status_code=303)


@router.get("/api/platform-settings", response_class=JSONResponse)
def api_platform_settings(
    request: Request,
    db: Session = Depends(get_db),
):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return JSONResponse(status_code=401, content={"detail": "Not authenticated"})
    return JSONResponse({"providers": list_platform_settings(db, include_secrets=False)})


@router.patch("/api/platform-settings/{provider_name}", response_class=JSONResponse)
async def api_update_platform_settings(
    request: Request,
    provider_name: str,
    db: Session = Depends(get_db),
):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return JSONResponse(status_code=401, content={"detail": "Not authenticated"})

    try:
        payload = await request.json()
    except Exception:
        payload = {}
    if not isinstance(payload, dict):
        return JSONResponse(status_code=400, content={"detail": "JSON body muss ein Objekt sein."})

    if "enabled" in payload:
        payload["enabled"] = _to_bool(payload.get("enabled"))

    try:
        updated = update_provider_settings(
            db,
            provider_name=provider_name,
            updates=payload,
        )
    except ValueError as exc:
        return JSONResponse(status_code=400, content={"detail": str(exc)})

    audit_service.log_action(
        db,
        action="settings.platform_update",
        user_id=current_user.id,
        details=f"provider={provider_name}",
    )
    return JSONResponse({"provider": provider_name, "settings": updated})


@router.post("/settings/java-profiles")
def create_java_profile_action(
    request: Request,
    name: Annotated[str, Form()],
    java_path: Annotated[str, Form()],
    version_label: Annotated[str | None, Form()] = None,
    description: Annotated[str | None, Form()] = None,
    is_default: Annotated[bool, Form()] = False,
    db: Session = Depends(get_db),
):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    try:
        profile = create_java_profile(
            db,
            JavaProfileCreate(
                name=name,
                java_path=java_path,
                version_label=version_label,
                description=description,
                is_default=is_default,
            ),
        )
    except ValueError as exc:
        push_flash(request, str(exc), "error")
        return RedirectResponse(url="/settings", status_code=303)

    audit_service.log_action(
        db,
        action="java_profile.create",
        user_id=current_user.id,
        details=f"profile={profile.name}",
    )
    push_flash(request, f"Java-Profil '{profile.name}' angelegt.", "success")
    return RedirectResponse(url="/settings", status_code=303)


@router.post("/settings/java-profiles/discover")
def discover_java_profiles_action(
    request: Request,
    db: Session = Depends(get_db),
):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    try:
        detected, created, updated = sync_detected_java_profiles(db, force=True)
    except Exception as exc:
        push_flash(request, f"Java-Erkennung fehlgeschlagen: {exc}", "error")
        return RedirectResponse(url="/settings", status_code=303)

    audit_service.log_action(
        db,
        action="java_profile.discover",
        user_id=current_user.id,
        details=f"detected={detected} created={created} updated={updated}",
    )
    push_flash(
        request,
        f"Java-Suche fertig: {detected} gefunden, {created} neu, {updated} aktualisiert.",
        "success",
    )
    return RedirectResponse(url="/settings", status_code=303)


@router.post("/settings/java-profiles/install")
def install_java_action(
    request: Request,
    major_version: Annotated[str, Form()] = "21",
    distribution: Annotated[str, Form()] = "temurin",
    db: Session = Depends(get_db),
):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    try:
        major = int((major_version or "").strip())
    except ValueError:
        push_flash(request, "Ungültige Java-Version.", "error")
        return RedirectResponse(url="/settings", status_code=303)

    distro = (distribution or "temurin").strip().lower()
    # Temurin direkt von Adoptium ziehen (kein winget/Adminrechte noetig, laeuft
    # auch als Dienst). winget bleibt Fallback fuer andere Distributionen.
    if distro == "temurin":
        ok, message, _java_exe = install_java_from_adoptium(major)
        if not ok:
            winget_ok, winget_msg = install_java_with_winget(
                major_version=major, distribution=distro
            )
            if winget_ok:
                ok, message = True, winget_msg
            else:
                message = f"{message} (winget-Fallback: {winget_msg})"
    else:
        ok, message = install_java_with_winget(major_version=major, distribution=distro)

    if not ok:
        push_flash(request, message, "error")
        return RedirectResponse(url="/settings", status_code=303)

    try:
        detected, created, updated = sync_detected_java_profiles(db, force=True)
    except Exception:
        detected, created, updated = 0, 0, 0

    audit_service.log_action(
        db,
        action="java_profile.install",
        user_id=current_user.id,
        details=f"major={major} distribution={distribution} detected={detected} created={created} updated={updated}",
    )
    push_flash(
        request,
        f"{message} Java-Suche: {detected} gefunden, {created} neu, {updated} aktualisiert.",
        "success",
    )
    return RedirectResponse(url="/settings", status_code=303)


@router.post("/settings/java-profiles/{profile_id}/default")
def set_default_java_profile_action(
    request: Request,
    profile_id: int,
    db: Session = Depends(get_db),
):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    try:
        profile = set_default_java_profile(db, profile_id)
    except ValueError as exc:
        push_flash(request, str(exc), "error")
        return RedirectResponse(url="/settings", status_code=303)

    audit_service.log_action(
        db,
        action="java_profile.set_default",
        user_id=current_user.id,
        details=f"profile={profile.name}",
    )
    push_flash(request, f"'{profile.name}' ist jetzt Standardprofil.", "success")
    return RedirectResponse(url="/settings", status_code=303)


@router.post("/settings/java-profiles/{profile_id}/delete")
def delete_java_profile_action(
    request: Request,
    profile_id: int,
    db: Session = Depends(get_db),
):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    try:
        delete_java_profile(db, profile_id)
    except ValueError as exc:
        push_flash(request, str(exc), "error")
        return RedirectResponse(url="/settings", status_code=303)

    audit_service.log_action(
        db,
        action="java_profile.delete",
        user_id=current_user.id,
        details=f"profile_id={profile_id}",
    )
    push_flash(request, "Java-Profil gelöscht.", "success")
    return RedirectResponse(url="/settings", status_code=303)


@router.post("/settings/global-access/add")
def global_access_add(
    request: Request,
    list_key: Annotated[str, Form()],
    identity: Annotated[str, Form()],
    op_level: Annotated[str | None, Form()] = None,
    reason: Annotated[str | None, Form()] = None,
    db: Session = Depends(get_db),
):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    from app.services import global_access_service

    try:
        eintrag = global_access_service.hinzufuegen(
            db, list_key, identity, op_level=op_level, reason=reason
        )
    except ValueError as exc:
        push_flash(request, str(exc), "error")
        return RedirectResponse(url="/settings", status_code=303)

    audit_service.log_action(
        db, action="global_access.add", user_id=current_user.id,
        details=f"{list_key}: {eintrag.identity}",
    )
    push_flash(
        request,
        f"'{eintrag.identity}' managerweit eingetragen. Wirkt auf jedem Server "
        "beim nächsten Start.",
        "success",
    )
    return RedirectResponse(url="/settings", status_code=303)


@router.post("/settings/global-access/remove")
def global_access_remove(
    request: Request,
    list_key: Annotated[str, Form()],
    identity: Annotated[str, Form()],
    db: Session = Depends(get_db),
):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    from app.services import global_access_service

    try:
        entfernt = global_access_service.entfernen(db, list_key, identity)
    except ValueError as exc:
        push_flash(request, str(exc), "error")
        return RedirectResponse(url="/settings", status_code=303)

    if entfernt:
        audit_service.log_action(
            db, action="global_access.remove", user_id=current_user.id,
            details=f"{list_key}: {identity}",
        )
        push_flash(
            request,
            f"'{identity}' aus der managerweiten Liste entfernt. Auf den Servern "
            "bleibt der Eintrag bestehen, bis er dort entfernt wird.",
            "success",
        )
    else:
        push_flash(request, f"'{identity}' war nicht eingetragen.", "info")
    return RedirectResponse(url="/settings", status_code=303)


@router.post("/settings/global-access/apply")
def global_access_apply(request: Request, db: Session = Depends(get_db)):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    from app.services import global_access_service

    erledigt, warnungen = global_access_service.auf_alle_server_anwenden(db)
    meldung = f"Managerweite Listen auf {erledigt} gestoppte(n) Server geschrieben."
    if warnungen:
        meldung += " " + " | ".join(warnungen)
    push_flash(request, meldung, "info" if warnungen else "success")
    return RedirectResponse(url="/settings", status_code=303)


@router.post("/settings/ki")
def settings_ki_speichern(
    request: Request,
    aktiv: Annotated[str | None, Form()] = None,
    themensperre: Annotated[str | None, Form()] = None,
    namen_ersetzen: Annotated[str | None, Form()] = None,
    monatsbudget_dollar: Annotated[str | None, Form()] = None,
    warnschwelle_prozent: Annotated[str | None, Form()] = None,
    limit_stunde: Annotated[str | None, Form()] = None,
    limit_tag: Annotated[str | None, Form()] = None,
    agent_max_schritte: Annotated[str | None, Form()] = None,
    agent_max_tokens: Annotated[str | None, Form()] = None,
    agent_auto_runden: Annotated[str | None, Form()] = None,
    funktion_crash_analyse: Annotated[str | None, Form()] = None,
    funktion_config_assistent: Annotated[str | None, Form()] = None,
    funktion_changelog: Annotated[str | None, Form()] = None,
    funktion_agent: Annotated[str | None, Form()] = None,
    modell_crash_analyse: Annotated[str | None, Form()] = None,
    modell_config_assistent: Annotated[str | None, Form()] = None,
    modell_changelog: Annotated[str | None, Form()] = None,
    modell_agent: Annotated[str | None, Form()] = None,
    funktion_spieler_assistent: Annotated[str | None, Form()] = None,
    modell_spieler_assistent: Annotated[str | None, Form()] = None,
    spieler_assistent_kanal_seite: Annotated[str | None, Form()] = None,
    spieler_assistent_kanal_chat: Annotated[str | None, Form()] = None,
    spieler_assistent_tagesgrenze: Annotated[str | None, Form()] = None,
    spieler_assistent_tagesgrenze_mitglied: Annotated[str | None, Form()] = None,
    spieler_assistent_tagesdeckel_alle: Annotated[str | None, Form()] = None,
    spieler_assistent_deckel_dollar: Annotated[str | None, Form()] = None,
    db: Session = Depends(get_db),
):
    """KI-Einstellungen speichern. Nur Super-Admin: hier haengt echtes Geld dran."""
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    def _zahl(rohwert: str | None, standard: int) -> int:
        try:
            return int(str(rohwert).strip())
        except (TypeError, ValueError):
            return standard

    def _ganz(rohwert: str | None) -> int | None:
        # Leer oder unlesbar -> None: dann bleibt der gespeicherte Wert stehen. Die 0
        # bleibt eine 0 (beim Deckel der Auskunft heisst sie Pause).
        try:
            return int(str(rohwert).strip())
        except (TypeError, ValueError):
            return None

    # Spieler-Auskunft: nur die Modelle aus modelle_fuer. Ein gesperrtes (Opus) oder
    # unbekanntes wird abgewiesen und nie gespeichert; das bisherige Modell bleibt. Der
    # Name einer unbekannten Eingabe geht nicht in die Meldung.
    vorab: list[str] = []
    auskunft_modelle = ai_settings_service.modelle_fuer("spieler_assistent")
    auskunft_modell = (modell_spieler_assistent or "").strip() or None
    if auskunft_modell is not None and auskunft_modell not in auskunft_modelle:
        bekannt = ai_provider_service.MODELLE.get(auskunft_modell)
        vorab.append(
            "Spieler-Auskunft: " + (bekannt["anzeige"] + " ist für diese Funktion gesperrt"
                                    if bekannt else "unbekanntes Modell abgewiesen")
            + " (wählbar: " + ", ".join(a["anzeige"] for a in auskunft_modelle.values())
            + ") - das bisherige Modell bleibt.")
        auskunft_modell = None
    deckel_dollar = _ganz(spieler_assistent_deckel_dollar)

    werte = {
        "aktiv": _to_bool(aktiv),
        "themensperre": _to_bool(themensperre),
        "namen_ersetzen": _to_bool(namen_ersetzen),
        "monatsbudget_cent": _zahl(monatsbudget_dollar, 200) * 100,
        "warnschwelle": _zahl(warnschwelle_prozent, 80) / 100.0,
        "limit_stunde": _zahl(limit_stunde, 40),
        "limit_tag": _zahl(limit_tag, 200),
        # Leer oder unlesbar -> None: dann bleibt der gespeicherte Wert stehen.
        "agent_max_schritte": agent_max_schritte,
        "agent_max_tokens": agent_max_tokens,
        "agent_auto_runden": agent_auto_runden,
        "funktion_crash_analyse": _to_bool(funktion_crash_analyse),
        "funktion_config_assistent": _to_bool(funktion_config_assistent),
        "funktion_changelog": _to_bool(funktion_changelog),
        "funktion_agent": _to_bool(funktion_agent),
        "modell_crash_analyse": modell_crash_analyse,
        "modell_config_assistent": modell_config_assistent,
        "modell_changelog": modell_changelog,
        "modell_agent": modell_agent,
        "funktion_spieler_assistent": _to_bool(funktion_spieler_assistent),
        "modell_spieler_assistent": auskunft_modell,
        "spieler_assistent_kanal_seite": _to_bool(spieler_assistent_kanal_seite),
        "spieler_assistent_kanal_chat": _to_bool(spieler_assistent_kanal_chat),
        "spieler_assistent_tagesgrenze": _ganz(spieler_assistent_tagesgrenze),
        "spieler_assistent_tagesgrenze_mitglied": _ganz(spieler_assistent_tagesgrenze_mitglied),
        "spieler_assistent_tagesdeckel_alle": _ganz(spieler_assistent_tagesdeckel_alle),
        "spieler_assistent_deckel_cent": None if deckel_dollar is None else deckel_dollar * 100,
    }
    meldungen = vorab + ai_settings_service.speichere(db, werte)
    # Ins Audit nur Schalter, Zahlen und ein geprueftes Modell - nie ein Fragetext.
    audit_service.log_action(db, action="settings.ai_update", user_id=current_user.id,
                             details=f"aktiv={werte['aktiv']} "
                                     f"budget_cent={werte['monatsbudget_cent']} "
                                     f"auskunft={werte['funktion_spieler_assistent']} "
                                     f"seite={werte['spieler_assistent_kanal_seite']} "
                                     f"chat={werte['spieler_assistent_kanal_chat']} "
                                     f"modell={auskunft_modell or '-'} "
                                     f"grenzen={werte['spieler_assistent_tagesgrenze']}/"
                                     f"{werte['spieler_assistent_tagesgrenze_mitglied']}/"
                                     f"{werte['spieler_assistent_tagesdeckel_alle']} "
                                     f"deckel_cent={werte['spieler_assistent_deckel_cent']}")
    push_flash(request, "KI-Einstellungen gespeichert." + (" " + " ".join(meldungen)
                                                           if meldungen else ""),
               "warning" if meldungen else "success")
    return RedirectResponse(url="/settings#ki", status_code=303)


@router.post("/settings/ki/schluessel")
def settings_ki_schluessel(
    request: Request,
    api_key: Annotated[str | None, Form()] = None,
    pruefen: Annotated[str | None, Form()] = None,
    loeschen: Annotated[str | None, Form()] = None,
    db: Session = Depends(get_db),
):
    """Schluessel eintragen, pruefen oder entfernen.

    Der Klartext wird nur an ai_settings_service.setze_schluessel weitergegeben und
    nirgends protokolliert - auch nicht im Audit-Log."""
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    if _to_bool(loeschen):
        ai_settings_service.loesche_schluessel(db)
        audit_service.log_action(db, action="settings.ai_key_removed",
                                 user_id=current_user.id)
        push_flash(request, "Der API-Schlüssel wurde entfernt.", "success")
        return RedirectResponse(url="/settings#ki", status_code=303)

    if _to_bool(pruefen) and not (api_key or "").strip():
        ok, meldung = ai_service.pruefe_verbindung(db, user=current_user)
        push_flash(request, meldung, "success" if ok else "error")
        return RedirectResponse(url="/settings#ki", status_code=303)

    roh = (api_key or "").strip()
    if not roh:
        push_flash(request, "Es wurde kein Schlüssel eingegeben.", "error")
        return RedirectResponse(url="/settings#ki", status_code=303)

    try:
        maske = ai_settings_service.setze_schluessel(db, roh)
    except Exception as exc:  # noqa: BLE001 - z.B. DPAPI nicht verfuegbar
        push_flash(request, f"Der Schlüssel konnte nicht sicher gespeichert werden: {exc}",
                   "error")
        return RedirectResponse(url="/settings#ki", status_code=303)

    audit_service.log_action(db, action="settings.ai_key_set", user_id=current_user.id,
                             details=f"maske={maske}")
    meldung = f"Schlüssel verschlüsselt gespeichert ({maske})."
    if _to_bool(pruefen):
        ok, pruefmeldung = ai_service.pruefe_verbindung(db, user=current_user)
        push_flash(request, f"{meldung} {pruefmeldung}", "success" if ok else "error")
    else:
        push_flash(request, meldung, "success")
    return RedirectResponse(url="/settings#ki", status_code=303)
