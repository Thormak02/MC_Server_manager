from pathlib import Path
import shutil
from time import sleep
from typing import Annotated

from fastapi import APIRouter, Depends, Form, HTTPException, Request, status
from fastapi.responses import HTMLResponse, JSONResponse, RedirectResponse
from sqlalchemy import delete
from sqlalchemy.orm import Session

from app.core.constants import UserRole
from app.db.session import get_db
from app.models.installed_content import InstalledContent
from app.models.scheduled_job import ScheduledJob
from app.models.server_permission import ServerPermission
from app.models.server_modpack_state import ServerModpackState
from app.schemas.server import ServerImportConfirm
from app.services import (
    audit_service,
    backup_service,
    content_service,
    modpack_service,
    modpack_update_service,
    transfer_service,
)
from app.services.auth_service import get_current_user_from_session
from app.services.java_profile_service import list_java_profiles
from app.services.memory_settings_service import validate_memory_bounds
from app.services.process_service import (
    get_start_progress,
    get_online_player_names,
    get_player_counts,
    queue_restart,
    refresh_runtime_states,
    start_server,
    stop_server,
    terminate_processes_for_server_path,
)
from app.services.server_import_service import analyze_directory, import_server
from app.services.server_service import (
    can_edit_server_files,
    can_control_server,
    can_view_server,
    duplicate_server,
    get_server_by_id,
    list_servers_for_user,
    read_max_players,
    read_motd,
    motd_zerlegen,
    motd_bauen,
    rename_server,
    sleep_delay_to_seconds,
    sync_server_settings_to_files,
    update_server_settings,
    validate_max_players,
)
from app.services.provisioning_service import ProvisioningService
from app.web.routes.pages import build_context, push_flash, templates


router = APIRouter(include_in_schema=False)
provisioning_service = ProvisioningService()
_RUNTIME_VERSION_CHANGE_TYPES = {"vanilla", "paper", "spigot", "bukkit"}
_MODPACK_UPDATE_CANDIDATE_TYPES = {"forge", "neoforge", "fabric", "quilt"}


def _to_optional_int(raw: str | None) -> int | None:
    if raw is None:
        return None
    stripped = raw.strip()
    if not stripped:
        return None
    return int(stripped)


def _to_bool(raw: str | None) -> bool:
    if raw is None:
        return False
    normalized = raw.strip().lower()
    return normalized in {"1", "true", "on", "yes"}


def _normalize_confirm_name(raw: str | None) -> str:
    if raw is None:
        return ""
    cleaned = raw.replace("\u00a0", " ").replace("\u200b", " ")
    return " ".join(cleaned.strip().split())


def _matches_confirm_name(confirm_name: str | None, server_name: str) -> bool:
    expected = _normalize_confirm_name(server_name).casefold()
    provided = _normalize_confirm_name(confirm_name).casefold()
    if provided == expected:
        return True
    if ":" in provided:
        _, tail = provided.split(":", 1)
        if tail.strip() == expected:
            return True
    return False


def _require_logged_in(request: Request, db: Session):
    current_user = get_current_user_from_session(request, db)
    if current_user is None:
        return None
    return current_user


def _redirect_to_referer(request: Request, fallback: str = "/dashboard") -> RedirectResponse:
    referer = request.headers.get("referer")
    if referer and referer.startswith(("http://", "https://")):
        return RedirectResponse(url=referer, status_code=303)
    return RedirectResponse(url=fallback, status_code=303)


_MODPACK_GESPERRT = {"starting", "running", "stopping", "restarting", "backup_running",
                     "provisioning"}


def _runtime_version_change_block_reason(db: Session, server) -> str | None:
    if (server.server_type or "").strip().lower() not in _RUNTIME_VERSION_CHANGE_TYPES:
        return (
            "Minecraft-Version kann nur bei Vanilla/Plugin-Servern (vanilla, paper, spigot, bukkit) "
            "geändert werden."
        )
    modpack_state = modpack_service.get_server_modpack_state(db, server.id)
    if modpack_state is not None:
        return (
            "Minecraft-Version ist für Modpack-Server gesperrt. "
            "Bitte Modpack-Update verwenden."
        )
    return None


@router.get("/servers/import", response_class=HTMLResponse)
def server_import_page(
    request: Request,
    db: Session = Depends(get_db),
):
    current_user = _require_logged_in(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    if current_user.role != UserRole.SUPER_ADMIN.value:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")

    return templates.TemplateResponse(
        request,
        "server_import.html",
        build_context(request, current_user=current_user, page_title="Server importieren"),
    )


@router.post("/servers/import/analyze", response_class=HTMLResponse)
def server_import_analyze(
    request: Request,
    base_path: Annotated[str, Form()],
    db: Session = Depends(get_db),
):
    current_user = _require_logged_in(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    if current_user.role != UserRole.SUPER_ADMIN.value:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")

    try:
        preview = analyze_directory(base_path)
    except ValueError as exc:
        push_flash(request, str(exc), "error")
        return templates.TemplateResponse(
            request,
            "server_import.html",
            build_context(request, current_user=current_user, page_title="Server importieren"),
        )

    return templates.TemplateResponse(
        request,
        "server_import.html",
        build_context(
            request,
            current_user=current_user,
            page_title="Server importieren",
            preview=preview,
        ),
    )


@router.post("/servers/import/confirm")
def server_import_confirm(
    request: Request,
    name: Annotated[str, Form()],
    base_path: Annotated[str, Form()],
    server_type: Annotated[str, Form()],
    mc_version: Annotated[str, Form()],
    start_mode: Annotated[str, Form()],
    start_command: Annotated[str | None, Form()] = None,
    start_bat_path: Annotated[str | None, Form()] = None,
    loader_version: Annotated[str | None, Form()] = None,
    java_profile_id: Annotated[str | None, Form()] = None,
    memory_min_mb: Annotated[str | None, Form()] = None,
    memory_max_mb: Annotated[str | None, Form()] = None,
    port: Annotated[str | None, Form()] = None,
    db: Session = Depends(get_db),
):
    current_user = _require_logged_in(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    if current_user.role != UserRole.SUPER_ADMIN.value:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")

    try:
        parsed_memory_min_mb, parsed_memory_max_mb = validate_memory_bounds(
            _to_optional_int(memory_min_mb),
            _to_optional_int(memory_max_mb),
        )
        payload = ServerImportConfirm(
            name=name.strip(),
            base_path=base_path.strip(),
            server_type=server_type.strip().lower(),
            mc_version=mc_version.strip() or "unknown",
            start_mode=start_mode.strip().lower(),
            start_command=(start_command or "").strip() or None,
            start_bat_path=(start_bat_path or "").strip() or None,
            loader_version=(loader_version or "").strip() or None,
            java_profile_id=_to_optional_int(java_profile_id),
            memory_min_mb=parsed_memory_min_mb,
            memory_max_mb=parsed_memory_max_mb,
            port=_to_optional_int(port),
        )
    except ValueError as exc:
        push_flash(request, str(exc), "error")
        return RedirectResponse(url="/servers/import", status_code=303)

    try:
        server = import_server(db, payload)
    except ValueError as exc:
        push_flash(request, str(exc), "error")
        return RedirectResponse(url="/servers/import", status_code=303)

    audit_service.log_action(
        db,
        action="server.import",
        user_id=current_user.id,
        server_id=server.id,
        details=f"path={server.base_path} type={server.server_type}",
    )
    push_flash(request, f"Server '{server.name}' wurde importiert.", "success")
    return RedirectResponse(url=f"/servers/{server.id}", status_code=303)


@router.get("/servers/{server_id}", response_class=HTMLResponse)
def server_detail_page(
    request: Request,
    server_id: int,
    db: Session = Depends(get_db),
):
    current_user = _require_logged_in(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    server = get_server_by_id(db, server_id)
    if server is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Server not found")
    if not can_view_server(db, current_user, server):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")

    refresh_runtime_states(db, [server])
    db.refresh(server)
    players_current, players_max = get_player_counts(server)
    online_players = get_online_player_names(server.id)
    version_change_block_reason = _runtime_version_change_block_reason(db, server)
    has_modpack_state = modpack_service.get_server_modpack_state(db, server.id) is not None
    has_pending_modpack_install = modpack_service.get_pending_install(db, server.id) is not None
    normalized_server_type = (server.server_type or "").strip().lower()
    has_modpack_update = (
        has_modpack_state
        or has_pending_modpack_install
        or normalized_server_type in _MODPACK_UPDATE_CANDIDATE_TYPES
    )

    from urllib.parse import urlsplit

    from app.services.app_setting_service import (
        get_network_domain,
        get_network_mode,
        get_public_base_url,
    )

    network_mode = get_network_mode(db)
    # Verbindungsadresse: konfigurierte Netzwerk-Domain bevorzugt, sonst Host aus
    # der oeffentlichen Basis-URL, sonst Platzhalter im Template.
    network_connect_host = get_network_domain(db) or None
    if not network_connect_host:
        public_base = get_public_base_url(db)
        network_connect_host = urlsplit(public_base).hostname if public_base else None

    from app.services import hub_capture_service, hub_replay_service

    hub_capture = hub_capture_service.capture_status(server.id)
    hub_has_replay = hub_replay_service.has_replay(server.slug)

    return templates.TemplateResponse(
        request,
        "server_detail.html",
        build_context(
            request,
            current_user=current_user,
            page_title=f"Server: {server.name}",
            server=server,
            can_control=can_control_server(db, current_user, server),
            can_edit_files=can_edit_server_files(db, current_user, server),
            java_profiles=list_java_profiles(db),
            players_current=players_current,
            players_max=players_max,
            # Fuers Eingabefeld der konfigurierte Wert AUS DER DATEI - players_max ist
            # der Wert, mit dem der Server gestartet ist, und haengt nach einer
            # Aenderung bis zum Neustart hinterher.
            configured_max_players=read_max_players(server),
            motd_zeilen=motd_zerlegen(read_motd(server)),
            motd_hex=_motd_hex(server),
            modpack_anzeige=_modpack_anzeige(db, server),
            fehlende=_fehlende(db, server),
            online_players=online_players,
            can_change_mc_version=version_change_block_reason is None,
            version_change_block_reason=version_change_block_reason,
            has_modpack_update=has_modpack_update,
            network_connect_host=network_connect_host,
            network_mode=network_mode,
            hub_capture=hub_capture,
            hub_has_replay=hub_has_replay,
            # Moegliche Quellen fuer "Daten uebernehmen" - alle sichtbaren Server ausser
            # diesem. Was davon tatsaechlich geht, sagt die Vorschau beim Auswaehlen.
            transfer_sources=[
                other for other in list_servers_for_user(db, current_user)
                if other.id != server.id
            ],
        ),
    )


@router.get("/api/servers/{server_id}/players", response_class=JSONResponse)
def server_players_live(
    request: Request,
    server_id: int,
    db: Session = Depends(get_db),
):
    current_user = _require_logged_in(request, db)
    if current_user is None:
        return JSONResponse(status_code=401, content={"detail": "Not authenticated"})

    server = get_server_by_id(db, server_id)
    if server is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Server not found")
    if not can_view_server(db, current_user, server):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")

    refresh_runtime_states(db, [server])
    db.refresh(server)
    players_current, players_max = get_player_counts(server)
    online_players = get_online_player_names(server.id)
    return JSONResponse(
        {
            "server_id": server.id,
            "status": server.status,
            "players_current": players_current if players_current is not None else 0,
            "players_max": players_max,
            "online_players": online_players,
        }
    )


@router.get("/api/servers/{server_id}/start-progress", response_class=JSONResponse)
def server_start_progress(
    request: Request,
    server_id: int,
    db: Session = Depends(get_db),
):
    current_user = _require_logged_in(request, db)
    if current_user is None:
        return JSONResponse(status_code=401, content={"detail": "Not authenticated"})

    server = get_server_by_id(db, server_id)
    if server is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Server not found")
    if not can_view_server(db, current_user, server):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")

    payload = get_start_progress(server.id)
    payload["server_id"] = server.id
    payload["server_status"] = server.status
    return JSONResponse(payload)


@router.get("/api/servers/{server_id}/modpack/state", response_class=JSONResponse)
def server_modpack_state(
    request: Request,
    server_id: int,
    include_latest: bool = False,
    release_channel: str | None = None,
    db: Session = Depends(get_db),
):
    current_user = _require_logged_in(request, db)
    if current_user is None:
        return JSONResponse(status_code=401, content={"detail": "Not authenticated"})

    server = get_server_by_id(db, server_id)
    if server is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Server not found")
    if not can_control_server(db, current_user, server):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")

    payload = modpack_service.build_modpack_state_payload(
        db,
        server=server,
        include_latest=include_latest,
        release_channel=release_channel,
    )
    return JSONResponse(payload)


@router.get("/api/servers/{server_id}/modpack/versions", response_class=JSONResponse)
def server_modpack_versions(
    request: Request,
    server_id: int,
    release_channel: str | None = None,
    db: Session = Depends(get_db),
):
    current_user = _require_logged_in(request, db)
    if current_user is None:
        return JSONResponse(status_code=401, content={"detail": "Not authenticated"})

    server = get_server_by_id(db, server_id)
    if server is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Server not found")
    if not can_control_server(db, current_user, server):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")

    state = modpack_service.get_server_modpack_state(db, server.id)
    if state is None:
        return JSONResponse(status_code=404, content={"detail": "Kein Modpack für diesen Server hinterlegt."})
    try:
        versions = modpack_service.list_modpack_update_versions(
            server=server,
            state=state,
            release_channel=release_channel,
        )
    except ValueError as exc:
        return JSONResponse(status_code=400, content={"detail": str(exc)})
    except Exception as exc:
        return JSONResponse(status_code=500, content={"detail": f"Versionsabfrage fehlgeschlagen: {exc}"})

    return JSONResponse({"versions": versions})


@router.post("/api/servers/{server_id}/modpack/update", response_class=JSONResponse)
def server_modpack_update(
    request: Request,
    server_id: int,
    target_version_id: Annotated[str | None, Form()] = None,
    reference_override: Annotated[str | None, Form()] = None,
    apply_now: Annotated[str | None, Form()] = None,
    db: Session = Depends(get_db),
):
    current_user = _require_logged_in(request, db)
    if current_user is None:
        return JSONResponse(status_code=401, content={"detail": "Not authenticated"})

    server = get_server_by_id(db, server_id)
    if server is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Server not found")
    if not can_control_server(db, current_user, server):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")

    apply_immediately = _to_bool(apply_now)
    if apply_immediately and server.status in _MODPACK_GESPERRT:
        return JSONResponse(
            status_code=400,
            content={"detail": "Sofortiges Update ist nur im gestoppten Zustand möglich."},
        )

    try:
        preview = modpack_service.queue_modpack_update_for_server(
            db,
            server=server,
            requested_by_user_id=current_user.id,
            target_version_id=(target_version_id or "").strip() or None,
            reference_override=(reference_override or "").strip() or None,
        )
    except ValueError as exc:
        return JSONResponse(status_code=400, content={"detail": str(exc)})
    except Exception as exc:
        return JSONResponse(status_code=500, content={"detail": f"Update konnte nicht vorbereitet werden: {exc}"})

    payload: dict[str, object] = {
        "queued": True,
        "applied": False,
        "preview_token": preview.token,
        "pack_name": preview.pack_name,
    }

    if apply_immediately:
        fehler = _wende_modpack_an(db, server, current_user.id, payload)
        if fehler is not None:
            return fehler

    payload["modpack_state"] = modpack_service.build_modpack_state_payload(
        db,
        server=server,
        include_latest=False,
    )
    return JSONResponse(payload)


def _wende_modpack_an(db: Session, server, user_id: int, payload: dict) -> JSONResponse | None:
    """Das vorgemerkte Update sofort einspielen. None: gelungen oder es wartet auf ein Ja."""
    try:
        install_result = modpack_service.run_pending_install_for_server(
            db,
            server=server,
            initiated_by_user_id=user_id,
        )
    except modpack_update_service.ModpackWartetAufFreigabe:
        return None
    except modpack_update_service.ModpackZurueckgerollt as exc:
        return JSONResponse(status_code=400, content={"detail": (
            f"Update nicht eingespielt, der bisherige Stand ist wieder da: {exc}")})
    except ValueError as exc:
        return JSONResponse(status_code=400, content={"detail": str(exc)})
    except Exception as exc:
        return JSONResponse(status_code=500, content={"detail": f"Update-Installation fehlgeschlagen: {exc}"})
    if install_result is not None:
        payload["applied"] = True
        payload["install_result"] = install_result.model_dump()
    return None


def _modpack_server(request: Request, server_id: int, db: Session):
    """(Benutzer, Server) oder die Absage - fuer die drei kurzen Wege unten."""
    current_user = _require_logged_in(request, db)
    if current_user is None:
        return None, JSONResponse(status_code=401, content={"detail": "Not authenticated"})
    server = get_server_by_id(db, server_id)
    if server is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Server not found")
    if not can_control_server(db, current_user, server):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")
    return current_user, server


@router.post("/api/servers/{server_id}/modpack/freigabe", response_class=JSONResponse)
def server_modpack_freigabe(
    request: Request,
    server_id: int,
    behalten: Annotated[list[str] | None, Form()] = None,
    versionswechsel_ok: Annotated[str | None, Form()] = None,
    apply_now: Annotated[str | None, Form()] = None,
    db: Session = Depends(get_db),
):
    """Das Ja zu einem vorgemerkten Update: welche eigenen Mods bleiben, und ob der Wechsel
    von Minecraft oder Loader in Ordnung geht."""
    current_user, server = _modpack_server(request, server_id, db)
    if current_user is None:
        return server
    sofort = _to_bool(apply_now)
    if sofort and server.status in _MODPACK_GESPERRT:
        return JSONResponse(status_code=400, content={
            "detail": "Sofortiges Update ist nur im gestoppten Zustand möglich."})
    try:
        modpack_update_service.gib_frei(
            db, server, behalten=behalten or [], versionswechsel_ok=_to_bool(versionswechsel_ok))
    except (ValueError, FileNotFoundError) as exc:
        return JSONResponse(status_code=400, content={"detail": str(exc)})
    payload: dict[str, object] = {"queued": True, "applied": False}
    if sofort:
        fehler = _wende_modpack_an(db, server, current_user.id, payload)
        if fehler is not None:
            return fehler
    return JSONResponse(payload)


@router.post("/api/servers/{server_id}/modpack/verwerfen", response_class=JSONResponse)
def server_modpack_verwerfen(request: Request, server_id: int, db: Session = Depends(get_db)):
    current_user, server = _modpack_server(request, server_id, db)
    if current_user is None:
        return server
    if modpack_update_service.laeuft(server.id):
        return JSONResponse(status_code=400, content={"detail": "Das Update läuft gerade."})
    if not modpack_update_service.hat_bestand(server):
        # Bei einem frischen Import ist das die Installation selbst, kein Update.
        return JSONResponse(status_code=400, content={
            "detail": "Hier ist noch nichts installiert - es gibt kein Update zu verwerfen."})
    modpack_service.delete_pending_install_for_server(db, server.id)
    return JSONResponse({"verworfen": True})


@router.post("/api/servers/{server_id}/modpack/kanal", response_class=JSONResponse)
def server_modpack_kanal(
    request: Request,
    server_id: int,
    release_channel: Annotated[str, Form()],
    db: Session = Depends(get_db),
):
    current_user, server = _modpack_server(request, server_id, db)
    if current_user is None:
        return server
    try:
        return JSONResponse({"release_channel": modpack_service.setze_kanal(
            db, server, release_channel)})
    except ValueError as exc:
        return JSONResponse(status_code=400, content={"detail": str(exc)})


@router.get("/servers/{server_id}/version-options")
def server_version_options(
    request: Request,
    server_id: int,
    channel: str = "release",
    db: Session = Depends(get_db),
):
    current_user = _require_logged_in(request, db)
    if current_user is None:
        return JSONResponse(status_code=401, content={"detail": "Not authenticated"})

    server = get_server_by_id(db, server_id)
    if server is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Server not found")
    if not can_control_server(db, current_user, server):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")
    lock_reason = _runtime_version_change_block_reason(db, server)
    if lock_reason is not None:
        return JSONResponse({"versions": [], "locked_reason": lock_reason})

    versions = provisioning_service.list_versions(server.server_type, channel=channel)
    return JSONResponse({"versions": [version.model_dump() for version in versions]})


@router.get("/servers/{server_id}/loader-version-options")
def server_loader_version_options(
    request: Request,
    server_id: int,
    mc_version: str,
    channel: str = "all",
    db: Session = Depends(get_db),
):
    current_user = _require_logged_in(request, db)
    if current_user is None:
        return JSONResponse(status_code=401, content={"detail": "Not authenticated"})

    server = get_server_by_id(db, server_id)
    if server is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Server not found")
    if not can_control_server(db, current_user, server):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")
    lock_reason = _runtime_version_change_block_reason(db, server)
    if lock_reason is not None:
        return JSONResponse({"versions": [], "locked_reason": lock_reason})

    versions = provisioning_service.list_loader_versions(server.server_type, mc_version, channel=channel)
    return JSONResponse({"versions": [version.model_dump() for version in versions]})


@router.post("/servers/{server_id}/start")
def start_server_action(
    request: Request,
    server_id: int,
    db: Session = Depends(get_db),
):
    current_user = _require_logged_in(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    server = get_server_by_id(db, server_id)
    if server is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Server not found")
    if not can_control_server(db, current_user, server):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")

    ok, message = start_server(db, server, current_user.id)
    push_flash(request, message, "success" if ok else "error")
    return _redirect_to_referer(request, fallback=f"/servers/{server_id}")


@router.post("/servers/{server_id}/hub/capture")
def hub_capture_action(request: Request, server_id: int, db: Session = Depends(get_db)):
    """Config-Capture fuers Universal-Hub-Spoofing starten (Server startet kurz neu)."""
    current_user = _require_logged_in(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    server = get_server_by_id(db, server_id)
    if server is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Server not found")
    if not can_control_server(db, current_user, server):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")

    from app.services import hub_capture_service

    ok, message = hub_capture_service.start_capture_for_server(server_id, current_user.id)
    push_flash(request, message, "success" if ok else "error")
    return _redirect_to_referer(request, fallback=f"/servers/{server_id}")


@router.get("/servers/{server_id}/hub/capture/status", response_class=JSONResponse)
def hub_capture_status_action(request: Request, server_id: int, db: Session = Depends(get_db)):
    current_user = _require_logged_in(request, db)
    if current_user is None:
        return JSONResponse({"capture": None}, status_code=401)
    from app.services import hub_capture_service

    return JSONResponse({"capture": hub_capture_service.capture_status(server_id)})


@router.post("/servers/{server_id}/stop")
def stop_server_action(
    request: Request,
    server_id: int,
    force: Annotated[bool, Form()] = False,
    db: Session = Depends(get_db),
):
    current_user = _require_logged_in(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    server = get_server_by_id(db, server_id)
    if server is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Server not found")
    if not can_control_server(db, current_user, server):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")

    ok, message = stop_server(db, server, current_user.id, force=force)
    if ok:
        from app.services import sleep_proxy_service

        if sleep_proxy_service.halte_an(db, server):
            message = "Server gestoppt. Er bleibt aus, bis du ihn startest oder schlafen legst."
    push_flash(request, message, "success" if ok else "error")
    return _redirect_to_referer(request, fallback=f"/servers/{server_id}")


@router.post("/servers/{server_id}/restart")
def restart_server_action(
    request: Request,
    server_id: int,
    delay_seconds: Annotated[str | None, Form()] = None,
    warning_message: Annotated[str | None, Form()] = None,
    db: Session = Depends(get_db),
):
    current_user = _require_logged_in(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    server = get_server_by_id(db, server_id)
    if server is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Server not found")
    if not can_control_server(db, current_user, server):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")

    ok, message = queue_restart(
        db,
        server,
        current_user.id,
        delay_seconds=_to_optional_int(delay_seconds) or 0,
        warning_message=(warning_message or "").strip() or None,
        source="manual_action",
    )
    push_flash(request, message, "success" if ok else "error")
    return _redirect_to_referer(request, fallback=f"/servers/{server_id}")


@router.post("/servers/{server_id}/sleep")
def sleep_server_action(
    request: Request,
    server_id: int,
    db: Session = Depends(get_db),
):
    current_user = _require_logged_in(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    server = get_server_by_id(db, server_id)
    if server is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Server not found")
    if not can_control_server(db, current_user, server):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")

    from app.services import sleep_proxy_service

    ok, message = sleep_proxy_service.sleep_server(db, server, current_user.id)
    push_flash(request, message, "success" if ok else "error")
    return _redirect_to_referer(request, fallback=f"/servers/{server_id}")


@router.post("/servers/{server_id}/rename")
def rename_server_action(
    request: Request,
    server_id: int,
    name: Annotated[str, Form()],
    db: Session = Depends(get_db),
):
    """Server umbenennen - eigener Endpunkt, bewusst NICHT Teil der Einstellungen.

    Die Einstellungen-Route traegt Schalter als Checkboxen (auto_restart,
    auto_start_with_manager, sleep_enabled, die Gateway-Flags). Ein Formular, das
    nur den Namen schickt, liefert diese Felder gar nicht mit - ueber /settings
    wuerden sie dadurch samt und sonders auf "aus" gesetzt.
    """
    current_user = _require_logged_in(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    server = get_server_by_id(db, server_id)
    if server is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Server not found")
    if not can_control_server(db, current_user, server):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")

    try:
        renamed, message = rename_server(
            db, server, name, initiated_by_user_id=current_user.id
        )
    except ValueError as exc:
        push_flash(request, str(exc), "error")
        return RedirectResponse(url=f"/servers/{server_id}", status_code=303)

    push_flash(request, message, "success" if renamed else "info")
    return RedirectResponse(url=f"/servers/{server_id}", status_code=303)


def _motd_hex(server) -> bool:
    """Eigene Farben im MOTD-Editor nur, wo der Server sie umsetzt (motd_service)."""
    from app.services.motd_service import motd_hex_moeglich

    return motd_hex_moeglich(server.server_type, server.mc_version)


def _fehlende(db: Session, server):
    from app.services import fehlende_service

    return fehlende_service.ansicht(db, server)


def _modpack_anzeige(db, server) -> dict | None:
    """Installierte Modpack-Version fuer die Kopfzeile - oder None (nichts anzeigen)."""
    from app.services.modpack_anzeige_service import modpack_version

    try:
        return modpack_version(db, server.id)
    except Exception:  # noqa: BLE001 - Zusatzanzeige darf die Seite nie kippen
        return None


def _motd_aus_formular(server, zeile1: str | None, zeile2: str | None) -> str | None:
    """Die MOTD aus den beiden Formularfeldern - oder None, wenn keines dabei war.

    ``None`` laesst den vorhandenen Wert in Ruhe; sonst wuerde ein Speichern von
    anderer Stelle die MOTD leeren. Kommt nur EINES der beiden Felder, wird das andere
    aus dem vorhandenen Wert gefuellt - sonst leert ein Formular, das nur eine Zeile
    kennt, still die zweite.
    """
    if zeile1 is None and zeile2 is None:
        return None
    vorhanden = motd_zerlegen(read_motd(server))
    return motd_bauen(
        zeile1 if zeile1 is not None else vorhanden[0],
        zeile2 if zeile2 is not None else vorhanden[1],
    )


@router.post("/servers/{server_id}/settings")
def update_server_settings_action(
    request: Request,
    server_id: int,
    mc_version: Annotated[str | None, Form()] = None,
    loader_version: Annotated[str | None, Form()] = None,
    java_profile_id: Annotated[str | None, Form()] = None,
    memory_min_mb: Annotated[str | None, Form()] = None,
    memory_max_mb: Annotated[str | None, Form()] = None,
    port: Annotated[str | None, Form()] = None,
    max_players: Annotated[str | None, Form()] = None,
    motd_zeile1: Annotated[str | None, Form()] = None,
    motd_zeile2: Annotated[str | None, Form()] = None,
    auto_restart: Annotated[str | None, Form()] = None,
    auto_start_with_manager: Annotated[str | None, Form()] = None,
    sleep_enabled: Annotated[str | None, Form()] = None,
    sleep_delay_seconds: Annotated[str | None, Form()] = None,
    sleep_delay_value: Annotated[str | None, Form()] = None,
    sleep_delay_unit: Annotated[str | None, Form()] = None,
    start_mode: Annotated[str | None, Form()] = None,
    start_command: Annotated[str | None, Form()] = None,
    start_bat_path: Annotated[str | None, Form()] = None,
    gateway_enabled: Annotated[str | None, Form()] = None,
    gateway_hostname: Annotated[str | None, Form()] = None,
    gateway_is_default: Annotated[str | None, Form()] = None,
    db: Session = Depends(get_db),
):
    current_user = _require_logged_in(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    server = get_server_by_id(db, server_id)
    if server is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Server not found")
    if not can_control_server(db, current_user, server):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")
    is_super_admin = current_user.role == UserRole.SUPER_ADMIN.value

    target_mc_version = (mc_version or "").strip() or server.mc_version
    raw_loader_version = (loader_version or "").strip()
    if raw_loader_version:
        target_loader_version = raw_loader_version
    elif target_mc_version != server.mc_version:
        target_loader_version = None
    else:
        target_loader_version = server.loader_version or None
    version_changed = (
        target_mc_version != server.mc_version
        or target_loader_version != (server.loader_version or None)
    )
    if version_changed and server.status in {"starting", "running", "stopping", "restarting"}:
        push_flash(
            request,
            "Version kann nur im gestoppten Zustand geändert werden.",
            "error",
        )
        return RedirectResponse(url=f"/servers/{server_id}", status_code=303)
    if version_changed:
        lock_reason = _runtime_version_change_block_reason(db, server)
        if lock_reason is not None:
            push_flash(request, lock_reason, "error")
            return RedirectResponse(url=f"/servers/{server_id}", status_code=303)

    try:
        parsed_memory_min_mb, parsed_memory_max_mb = validate_memory_bounds(
            _to_optional_int(memory_min_mb),
            _to_optional_int(memory_max_mb),
        )
        parsed_max_players = validate_max_players(max_players)
    except ValueError as exc:
        push_flash(request, str(exc), "error")
        return RedirectResponse(url=f"/servers/{server_id}", status_code=303)

    _, sync_warnings = update_server_settings(
        db,
        server,
        mc_version=target_mc_version,
        loader_version=target_loader_version,
        java_profile_id=_to_optional_int(java_profile_id),
        memory_min_mb=parsed_memory_min_mb,
        memory_max_mb=parsed_memory_max_mb,
        port=_to_optional_int(port),
        auto_restart=_to_bool(auto_restart),
        max_players=parsed_max_players,
        motd=_motd_aus_formular(server, motd_zeile1, motd_zeile2),
        auto_start_with_manager=_to_bool(auto_start_with_manager),
        sleep_enabled=_to_bool(sleep_enabled),
        sleep_delay_seconds=(
            sleep_delay_to_seconds(
                _to_optional_int(sleep_delay_value), sleep_delay_unit
            )
            if _to_optional_int(sleep_delay_value) is not None
            else _to_optional_int(sleep_delay_seconds)
        ),
        start_mode=(start_mode or "").strip().lower() or None,
        start_command=(start_command or "").strip() or None,
        start_bat_path=(start_bat_path or "").strip() or None,
        # Gateway-Routing wirkt global (Alias/Lobby) -> nur Super-Admins duerfen es
        # setzen; sonst bleiben die bestehenden Werte.
        gateway_enabled=(
            _to_bool(gateway_enabled) if is_super_admin else server.gateway_enabled
        ),
        gateway_hostname=(gateway_hostname if is_super_admin else server.gateway_hostname),
        gateway_is_default=(
            _to_bool(gateway_is_default) if is_super_admin else server.gateway_is_default
        ),
    )
    reprovision_notes: list[str] = []
    if version_changed:
        try:
            reprovision_notes = provisioning_service.reprovision_existing_server(
                server,
                mc_version=target_mc_version,
                loader_version=target_loader_version,
            )
            sync_warnings.extend(sync_server_settings_to_files(server))
            db.add(server)
            db.commit()
            db.refresh(server)
            # ALLE Inhaltsarten nachziehen, nicht nur Plugins: Mods, Datapacks und
            # Resourcepacks binden genauso an die Minecraft-Version und luden nach
            # einem Versionswechsel sonst nicht mehr.
            plugin_notes, plugin_warnings = content_service.auto_update_content_for_server_version(
                db,
                server,
                current_user.id,
                release_channel="release",
            )
            reprovision_notes.extend(plugin_notes)
            sync_warnings.extend(plugin_warnings)
            # Datapacks GEHOEREN dazu. auto_update_plugins_for_server_version filtert auf
            # content_type == "plugin" - beim Sprung 1.21.11 -> 26.2 blieben dadurch alle
            # VanillaTweaks-Packs auf der alten Gruppe stehen und luden auf dem neuen
            # Server nicht mehr, ohne dass irgendetwas davon berichtet haette.
            dp_notes, dp_warnings = content_service.auto_update_datapacks_for_server_version(
                db, server, current_user.id
            )
            reprovision_notes.extend(dp_notes)
            sync_warnings.extend(dp_warnings)
        except Exception as exc:
            db.rollback()
            push_flash(
                request,
                f"Version gespeichert, Runtime-Update fehlgeschlagen: {exc}",
                "error",
            )
            return RedirectResponse(url=f"/servers/{server_id}", status_code=303)

    audit_service.log_action(
        db,
        action="server.settings_update",
        user_id=current_user.id,
        server_id=server.id,
        details="Servereinstellungen aktualisiert",
    )
    if sync_warnings:
        push_flash(
            request,
            "Servereinstellungen gespeichert, aber nicht alles konnte in Dateien synchronisiert werden: "
            + " | ".join(sync_warnings),
            "info",
        )
    elif reprovision_notes:
        push_flash(
            request,
            "Servereinstellungen gespeichert. " + " | ".join(reprovision_notes),
            "info",
        )
    else:
        push_flash(request, "Servereinstellungen gespeichert.", "success")
    return RedirectResponse(url=f"/servers/{server_id}", status_code=303)


@router.post("/servers/{server_id}/delete")
def delete_server_action(
    request: Request,
    server_id: int,
    confirm_name: Annotated[str, Form()],
    confirm_delete: Annotated[str | None, Form()] = None,
    keep_folder: Annotated[str | None, Form()] = None,
    db: Session = Depends(get_db),
):
    current_user = _require_logged_in(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    if current_user.role != UserRole.SUPER_ADMIN.value:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")

    server = get_server_by_id(db, server_id)
    if server is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Server not found")

    # Falls dieser Server gerade als Klon kopiert wird: Kopie sauber abbrechen und warten, bis der
    # Kopier-Thread wirklich gestoppt hat (sonst sperren offene Datei-Handles das Loeschen).
    from app.services import server_service as _svc

    if _svc.is_clone_copy_active(server.id):
        _svc.request_cancel_duplication(server.id)
        _svc.wait_for_duplication_to_stop(server.id, timeout=8.0)

    if not _matches_confirm_name(confirm_name, server.name):
        push_flash(request, "Servername stimmt nicht überein.", "error")
        return RedirectResponse(url=f"/servers/{server_id}", status_code=303)

    if not _to_bool(confirm_delete):
        push_flash(request, "Bitte die Bestätigung aktivieren.", "error")
        return RedirectResponse(url=f"/servers/{server_id}", status_code=303)

    # WICHTIG: Der DB-Eintrag muss am Ende IMMER verschwinden - kein Aufraeum-Schritt (Prozess
    # stoppen, Ordner/Backups loeschen, Sleep-Proxy) darf das Loeschen verhindern. Alle
    # potenziell werfenden Schritte sind daher gekapselt; die DB-Bereinigung laeuft garantiert.
    base_path_str = server.base_path
    delete_folder = not _to_bool(keep_folder)

    # Laufende Hintergrund-Sicherung abbrechen und auf ihren Faden warten - er raeumt
    # die halbe ZIP und seine Zeile selbst weg (sonst bliebe ein verwaistes Archiv
    # mit allen Weltdaten im Sicherungsordner). Darf nie werfen.
    try:
        from app.services import backup_auftrag_service

        backup_auftrag_service.abbrechen_und_warten(server.id, timeout=30.0)
    except Exception:  # noqa: BLE001
        pass

    # Laufenden Prozess best-effort stoppen (darf nie werfen).
    try:
        if can_control_server(db, current_user, server):
            stop_server(db, server, current_user.id, force=True)
    except Exception:
        pass

    from app.services import favorit_service, fehlende_service

    favorit_service.vergiss(db, server_id=server.id)
    fehlende_service.vergiss(db, server.id)

    folder_warning: str | None = None
    if delete_folder and base_path_str:
        try:
            base_path = Path(base_path_str).expanduser().resolve()
            if base_path.exists() and base_path.is_dir() and base_path.parent != base_path:
                try:
                    terminate_processes_for_server_path(base_path)
                except Exception:
                    pass
                last_exc: Exception | None = None
                for _ in range(3):
                    try:
                        shutil.rmtree(base_path)
                        last_exc = None
                        break
                    except Exception as exc:
                        last_exc = exc
                        sleep(1)
                if last_exc is not None:
                    shutil.rmtree(base_path, ignore_errors=True)
                    if base_path.exists():
                        folder_warning = str(last_exc)
        except Exception as exc:  # noqa: BLE001 - Ordnerfehler darf das Loeschen nie stoppen
            folder_warning = str(exc)

    # Backups (best-effort einzeln) + Pending-Modpack aufraeumen.
    try:
        for backup in backup_service.list_backups_for_server(db, server.id):
            try:
                backup_service.delete_backup(db, backup=backup, initiated_by_user_id=current_user.id)
            except Exception:
                pass
    except Exception:
        pass
    try:
        modpack_service.delete_pending_install_for_server(db, server.id, discard_preview_archive=True)
    except Exception:
        pass

    # DB-Bereinigung - garantiert, auch wenn oben etwas schiefging.
    db.execute(delete(InstalledContent).where(InstalledContent.server_id == server.id))
    db.execute(delete(ServerModpackState).where(ServerModpackState.server_id == server.id))
    db.execute(delete(ServerPermission).where(ServerPermission.server_id == server.id))
    db.execute(delete(ScheduledJob).where(ScheduledJob.server_id == server.id))
    db.delete(server)
    db.commit()
    try:
        # Verlauf/Lag-Berichte liegen in eigener Datei; die id kann wiederkommen.
        from app.services import monitoring_service

        monitoring_service.vergiss_server(server_id)
    except Exception:
        pass

    audit_service.log_action(
        db,
        action="server.delete",
        user_id=current_user.id,
        server_id=server_id,
        details=f"path={base_path_str} delete_folder={delete_folder} folder_ok={folder_warning is None}",
    )

    # Eventuell laufenden Sleep-Proxy dieses Servers stoppen (Port freigeben).
    try:
        from app.services import sleep_proxy_service

        sleep_proxy_service.stop_proxy(server_id)
    except Exception:
        pass

    if folder_warning:
        push_flash(
            request,
            f"Server gelöscht - der Ordner konnte nicht vollständig entfernt werden "
            f"({folder_warning}). Bitte Reste manuell löschen.",
            "error",
        )
    elif delete_folder:
        push_flash(request, "Server und Ordner wurden gelöscht.", "success")
    else:
        push_flash(request, "Server wurde gelöscht. Ordner wurde behalten.", "success")
    return RedirectResponse(url="/dashboard", status_code=303)


@router.get("/api/servers/{server_id}/transfer-preview", response_class=JSONResponse)
def server_transfer_preview(
    request: Request,
    server_id: int,
    source_id: int,
    db: Session = Depends(get_db),
):
    """Was wuerde eine Uebernahme von `source_id` nach `server_id` bedeuten?

    Liefert Groesse, Strukturwechsel, Migrationshinweise und Blocker, damit der Dialog das
    anzeigen kann, BEVOR etwas kopiert wird."""
    current_user = _require_logged_in(request, db)
    if current_user is None:
        return JSONResponse(status_code=401, content={"detail": "Not authenticated"})
    if current_user.role != UserRole.SUPER_ADMIN.value:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")

    ziel = get_server_by_id(db, server_id)
    quelle = get_server_by_id(db, source_id)
    if ziel is None or quelle is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Server not found")
    if not can_view_server(db, current_user, ziel) or not can_view_server(db, current_user, quelle):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")

    refresh_runtime_states(db, [quelle, ziel])
    try:
        return JSONResponse(transfer_service.vorschau(quelle, ziel))
    except Exception as exc:  # noqa: BLE001 - ein unlesbarer Ordner darf den Dialog nicht leeren
        return JSONResponse({"blocker": [f"Vorschau nicht möglich: {exc}"], "hinweise": [],
                             "moeglichkeiten": {}, "quelle": {}, "ziel": {}})


@router.post("/servers/{server_id}/transfer")
def server_transfer_action(
    request: Request,
    server_id: int,
    source_id: Annotated[str, Form()],
    welt: Annotated[str | None, Form()] = None,
    spielerdaten: Annotated[str | None, Form()] = None,
    configs: Annotated[str | None, Form()] = None,
    erweiterungen: Annotated[str | None, Form()] = None,
    zusatzwelten: Annotated[str | None, Form()] = None,
    zugangslisten: Annotated[str | None, Form()] = None,
    inhalte_aktualisieren: Annotated[str | None, Form()] = None,
    db: Session = Depends(get_db),
):
    """Welt/Configs/Plugins von einem anderen Server uebernehmen (server_id ist das ZIEL)."""
    current_user = _require_logged_in(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    if current_user.role != UserRole.SUPER_ADMIN.value:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")

    ziel = get_server_by_id(db, server_id)
    if ziel is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Server not found")

    try:
        quell_id = int((source_id or "").strip())
    except ValueError:
        push_flash(request, "Bitte einen Quellserver auswählen.", "error")
        return RedirectResponse(url=f"/servers/{server_id}", status_code=303)

    quelle = get_server_by_id(db, quell_id)
    if quelle is None:
        push_flash(request, "Quellserver nicht gefunden.", "error")
        return RedirectResponse(url=f"/servers/{server_id}", status_code=303)
    if not can_view_server(db, current_user, quelle):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")

    refresh_runtime_states(db, [quelle, ziel])
    try:
        transfer_service.uebertrage(
            db, quelle=quelle, ziel=ziel,
            welt=_to_bool(welt), spielerdaten=_to_bool(spielerdaten),
            configs=_to_bool(configs), erweiterungen=_to_bool(erweiterungen),
            zusatzwelten=_to_bool(zusatzwelten),
            zugangslisten=_to_bool(zugangslisten),
            inhalte_aktualisieren=_to_bool(inhalte_aktualisieren),
            user_id=current_user.id,
        )
    except ValueError as exc:
        push_flash(request, str(exc), "error")
        return RedirectResponse(url=f"/servers/{server_id}", status_code=303)
    except Exception as exc:  # noqa: BLE001
        db.rollback()
        push_flash(request, f"Übernahme fehlgeschlagen: {exc}", "error")
        return RedirectResponse(url=f"/servers/{server_id}", status_code=303)

    push_flash(
        request,
        f"Daten von „{quelle.name}“ werden übernommen. Der Zielserver wird vorher "
        f"automatisch gesichert; den Fortschritt siehst du hier auf der Seite.",
        "success",
    )
    return RedirectResponse(url=f"/servers/{server_id}", status_code=303)


@router.post("/servers/{server_id}/duplicate")
def duplicate_server_action(
    request: Request,
    server_id: int,
    db: Session = Depends(get_db),
):
    """Server 1:1 duplizieren (neuer Name/Port, Netzwerk aus, Tasks pausiert)."""
    current_user = _require_logged_in(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    if current_user.role != UserRole.SUPER_ADMIN.value:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")

    server = get_server_by_id(db, server_id)
    if server is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Server not found")

    try:
        clone = duplicate_server(db, server, current_user.id)
    except ValueError as exc:
        push_flash(request, str(exc), "error")
        return RedirectResponse(url=f"/servers/{server_id}", status_code=303)
    except Exception as exc:  # noqa: BLE001 - z.B. seltener Namens-/Port-Konflikt bei Parallelaufruf
        db.rollback()
        push_flash(request, f"Duplizieren fehlgeschlagen: {exc}", "error")
        return RedirectResponse(url=f"/servers/{server_id}", status_code=303)

    push_flash(
        request,
        f"Kopie „{clone.name}“ wird erstellt (Ordner wird kopiert). "
        "Netzwerk ist aus, geplante Tasks sind pausiert.",
        "success",
    )
    return RedirectResponse(url=f"/servers/{clone.id}", status_code=303)
