from fastapi import APIRouter, Depends, HTTPException, Request, status
from fastapi.responses import HTMLResponse, JSONResponse, RedirectResponse
from sqlalchemy import select
from sqlalchemy.exc import SQLAlchemyError
from sqlalchemy.orm import Session

from app.db.session import get_db
from app.models.installed_content import InstalledContent
from app.models.server_modpack_state import ServerModpackState
from app.services import (
    ai_changelog_service,
    ai_provider_service,
    ai_service,
    audit_service,
    content_service,
    fehlende_service,
)
from app.services.auth_service import get_current_user_from_session
from app.services.server_service import (
    can_control_server,
    can_edit_server_files,
    can_view_server,
    get_server_by_id,
)
from app.web.routes.pages import build_context, push_flash, templates


router = APIRouter(include_in_schema=False)


def _ensure_user(request: Request, db: Session):
    user = get_current_user_from_session(request, db)
    if user is None:
        return None
    return user


def _ensure_server_access(db: Session, user, server_id: int):
    server = get_server_by_id(db, server_id)
    if server is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Server nicht gefunden.")
    if not can_view_server(db, user, server):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Dafür fehlen dir die Rechte.")
    return server


def _parse_categories(raw: str | None) -> list[str]:
    if not raw:
        return []
    tokens = [token.strip() for token in str(raw).split(",")]
    return [token for token in tokens if token]


def _normalize_paging(offset: int, limit: int) -> tuple[int, int]:
    normalized_offset = max(0, int(offset))
    normalized_limit = max(1, min(int(limit), 50))
    return normalized_offset, normalized_limit


def _empty_search_payload(offset: int, limit: int) -> dict:
    return {
        "results": [],
        "offset": offset,
        "limit": limit,
        "total": 0,
        "has_more": False,
    }


def _is_content_type_supported_for_server(server, content_type: str) -> bool:
    normalized_content_type = (content_type or "").strip().lower()
    if normalized_content_type not in {"mod", "plugin", "modpack"}:
        return True
    return content_service._expected_server_loader(server, normalized_content_type) is not None


@router.get("/servers/{server_id}/content", response_class=HTMLResponse)
def server_content_page(request: Request, server_id: int, db: Session = Depends(get_db)):
    try:
        current_user = _ensure_user(request, db)
        if current_user is None:
            return RedirectResponse(url="/login", status_code=303)
        server = _ensure_server_access(db, current_user, server_id)
        can_manage = can_control_server(db, current_user, server)
        adopt_synced = False
        if can_manage:
            # "Automatisch beim Laden": manuell hinzugefuegte Dateien einem Upstream-Projekt
            # zuordnen (Modrinth-Hash / CurseForge-Fingerprint). Best-effort und idempotent -
            # pro Datei nur einmal Netzwerk-Lookup; darf die Seite nie blockieren/crashen.
            try:
                content_service.auto_adopt_local_content(db, server, current_user.id)
                adopt_synced = True   # auto_adopt hat bereits synchronisiert -> kein zweiter Scan
            except Exception:
                db.rollback()
        try:
            installed = content_service.list_installed_content(db, server, skip_sync=adopt_synced)
        except SQLAlchemyError as exc:
            installed = []
            push_flash(request, f"Inhalte konnten nicht geladen werden: {exc}", "error")
        default_content_type = content_service._default_content_type(server)
        is_modpack_server = db.scalar(
            select(ServerModpackState.id).where(
                ServerModpackState.server_id == server.id
            )
        ) is not None

        context = build_context(
            request,
            current_user=current_user,
            page_title=f"Mods & Inhalte: {server.name}",
            server=server,
            installed=installed,
            default_content_type=default_content_type,
            can_manage=can_manage,
            is_modpack_server=is_modpack_server,
            fehlende=fehlende_service.ansicht(db, server),
            can_edit_files=can_edit_server_files(db, current_user, server),
            can_control=can_control_server(db, current_user, server),
        )
        template = templates.get_template("server_content.html")
        rendered = template.render(context)
        return HTMLResponse(rendered)
    except Exception as exc:  # pragma: no cover
        return HTMLResponse(
            f"<h1>Fehler beim Laden der Inhalte</h1><pre>{exc}</pre>",
            status_code=500,
        )


@router.get("/api/content/search", response_class=JSONResponse)
def content_search(
    request: Request,
    provider: str,
    query: str = "",
    server_id: int | None = None,
    mc_version: str | None = None,
    loader: str | None = None,
    content_type: str = "mod",
    release_channel: str = "all",
    sort_by: str = "relevance",
    categories: str | None = None,
    offset: int = 0,
    limit: int = 20,
    db: Session = Depends(get_db),
):
    current_user = _ensure_user(request, db)
    if current_user is None:
        return JSONResponse(status_code=401, content={"detail": "Bitte neu anmelden."})

    provider = provider.strip().lower()
    offset, limit = _normalize_paging(offset, limit)
    if server_id is not None:
        server = _ensure_server_access(db, current_user, server_id)
        if not _is_content_type_supported_for_server(server, content_type):
            return JSONResponse(_empty_search_payload(offset, limit))
        server_loader = content_service._expected_server_loader(server, content_type)
        if server_loader:
            loader = server_loader
        server_mc_version = content_service._expected_server_mc_version(server)
        if server_mc_version:
            mc_version = server_mc_version

    if provider == "modrinth":
        try:
            results = content_service.search_modrinth(
                query,
                mc_version,
                loader,
                content_type,
                release_channel,
                sort_by,
                _parse_categories(categories),
            )
        except Exception as exc:
            return JSONResponse(status_code=400, content={"detail": str(exc)})
    elif provider == "curseforge":
        try:
            results = content_service.search_curseforge(
                query,
                mc_version,
                loader,
                content_type,
                release_channel,
                sort_by,
                _parse_categories(categories),
            )
        except ValueError as exc:
            return JSONResponse(status_code=400, content={"detail": str(exc)})
        except Exception as exc:
            return JSONResponse(
                status_code=502,
                content={"detail": f"Suche bei CurseForge fehlgeschlagen: {exc}"},
            )
    elif provider == "bukkit":
        try:
            results = content_service.search_bukkit(
                query,
                mc_version,
                loader,
                content_type,
                release_channel,
                sort_by,
                _parse_categories(categories),
            )
        except ValueError as exc:
            return JSONResponse(status_code=400, content={"detail": str(exc)})
    else:
        raise HTTPException(status_code=400, detail="Unbekannte Quelle.")

    total = len(results)
    page = results[offset : offset + limit]
    has_more = offset + len(page) < total
    return JSONResponse(
        {
            "results": page,
            "offset": offset,
            "limit": limit,
            "total": total,
            "has_more": has_more,
        }
    )


@router.get("/api/content/categories", response_class=JSONResponse)
def content_categories(
    request: Request,
    provider: str,
    content_type: str = "mod",
    db: Session = Depends(get_db),
):
    current_user = _ensure_user(request, db)
    if current_user is None:
        return JSONResponse(status_code=401, content={"detail": "Bitte neu anmelden."})

    normalized_provider = provider.strip().lower()
    try:
        if normalized_provider == "modrinth":
            categories = content_service.list_modrinth_categories(content_type)
        elif normalized_provider == "curseforge":
            categories = content_service.list_curseforge_categories(content_type)
        elif normalized_provider == "bukkit":
            categories = content_service.list_bukkit_categories(content_type)
        else:
            return JSONResponse(status_code=400, content={"detail": "Unbekannte Quelle."})
    except ValueError as exc:
        return JSONResponse(status_code=400, content={"detail": str(exc)})
    return JSONResponse({"categories": categories})


@router.get("/api/content/filter-options", response_class=JSONResponse)
def content_filter_options(
    request: Request,
    provider: str,
    content_type: str = "mod",
    server_id: int | None = None,
    db: Session = Depends(get_db),
):
    current_user = _ensure_user(request, db)
    if current_user is None:
        return JSONResponse(status_code=401, content={"detail": "Bitte neu anmelden."})

    normalized_provider = provider.strip().lower()
    server = None
    if server_id is not None:
        server = _ensure_server_access(db, current_user, server_id)
    try:
        if normalized_provider == "modrinth":
            categories = content_service.list_modrinth_categories(content_type)
            mc_versions = content_service.list_modrinth_game_versions()
            loaders = content_service.list_modrinth_loader_types()
        elif normalized_provider == "curseforge":
            categories = content_service.list_curseforge_categories(content_type)
            mc_versions = content_service.list_curseforge_game_versions()
            loaders = content_service.list_curseforge_loader_types(content_type)
        elif normalized_provider == "bukkit":
            categories = content_service.list_bukkit_categories(content_type)
            mc_versions = content_service.list_bukkit_game_versions()
            loaders = content_service.list_bukkit_loader_types(content_type)
        else:
            return JSONResponse(status_code=400, content={"detail": "Unbekannte Quelle."})
    except ValueError as exc:
        return JSONResponse(status_code=400, content={"detail": str(exc)})
    except Exception as exc:
        return JSONResponse(
            status_code=502,
            content={"detail": f"Filter-Optionen konnten nicht geladen werden: {exc}"},
        )

    if server is not None:
        if not _is_content_type_supported_for_server(server, content_type):
            return JSONResponse(
                {
                    "categories": [],
                    "mc_versions": [],
                    "loaders": [],
                }
            )
        server_loader = content_service._expected_server_loader(server, content_type)
        if server_loader:
            loaders = [server_loader]
        server_mc_version = content_service._expected_server_mc_version(server)
        if server_mc_version:
            mc_versions = [server_mc_version]

    return JSONResponse(
        {
            "categories": categories,
            "mc_versions": mc_versions,
            "loaders": loaders,
        }
    )


@router.get("/api/content/modrinth/versions", response_class=JSONResponse)
def modrinth_versions(
    request: Request,
    project_id: str,
    server_id: int | None = None,
    mc_version: str | None = None,
    loader: str | None = None,
    content_type: str = "mod",
    release_channel: str = "all",
    db: Session = Depends(get_db),
):
    current_user = _ensure_user(request, db)
    if current_user is None:
        return JSONResponse(status_code=401, content={"detail": "Bitte neu anmelden."})

    if server_id is not None:
        server = _ensure_server_access(db, current_user, server_id)
        if not _is_content_type_supported_for_server(server, content_type):
            return JSONResponse({"versions": []})
        server_loader = content_service._expected_server_loader(server, content_type)
        if server_loader:
            loader = server_loader
        server_mc_version = content_service._expected_server_mc_version(server)
        if server_mc_version:
            mc_version = server_mc_version

    try:
        versions = content_service.list_modrinth_versions(
            project_id,
            mc_version,
            loader,
            release_channel,
        )
    except Exception as exc:
        return JSONResponse(status_code=400, content={"detail": str(exc)})
    return JSONResponse({"versions": versions})


@router.get("/api/content/curseforge/versions", response_class=JSONResponse)
def curseforge_versions(
    request: Request,
    project_id: int,
    server_id: int | None = None,
    mc_version: str | None = None,
    loader: str | None = None,
    content_type: str = "mod",
    release_channel: str = "all",
    db: Session = Depends(get_db),
):
    current_user = _ensure_user(request, db)
    if current_user is None:
        return JSONResponse(status_code=401, content={"detail": "Bitte neu anmelden."})

    if server_id is not None:
        server = _ensure_server_access(db, current_user, server_id)
        if not _is_content_type_supported_for_server(server, content_type):
            return JSONResponse({"versions": []})
        server_loader = content_service._expected_server_loader(server, content_type)
        if server_loader:
            loader = server_loader
        server_mc_version = content_service._expected_server_mc_version(server)
        if server_mc_version:
            mc_version = server_mc_version

    try:
        versions = content_service.list_curseforge_versions(
            project_id,
            mc_version,
            loader,
            content_type,
            release_channel,
        )
    except ValueError as exc:
        return JSONResponse(status_code=400, content={"detail": str(exc)})
    except Exception as exc:
        return JSONResponse(
            status_code=502,
            content={"detail": f"Versionen von CurseForge nicht abrufbar: {exc}"},
        )
    return JSONResponse({"versions": versions})


@router.get("/api/content/bukkit/versions", response_class=JSONResponse)
def bukkit_versions(
    request: Request,
    project_id: int,
    server_id: int | None = None,
    mc_version: str | None = None,
    loader: str | None = None,
    content_type: str = "plugin",
    release_channel: str = "all",
    db: Session = Depends(get_db),
):
    current_user = _ensure_user(request, db)
    if current_user is None:
        return JSONResponse(status_code=401, content={"detail": "Bitte neu anmelden."})

    if server_id is not None:
        server = _ensure_server_access(db, current_user, server_id)
        if not _is_content_type_supported_for_server(server, content_type):
            return JSONResponse({"versions": []})
        server_loader = content_service._expected_server_loader(server, content_type)
        if server_loader:
            loader = server_loader
        server_mc_version = content_service._expected_server_mc_version(server)
        if server_mc_version:
            mc_version = server_mc_version

    try:
        versions = content_service.list_bukkit_versions(
            project_id,
            mc_version,
            loader,
            release_channel,
        )
    except ValueError as exc:
        return JSONResponse(status_code=400, content={"detail": str(exc)})
    return JSONResponse({"versions": versions})


@router.get("/api/servers/{server_id}/content", response_class=JSONResponse)
def list_server_content(request: Request, server_id: int, db: Session = Depends(get_db)):
    current_user = _ensure_user(request, db)
    if current_user is None:
        return JSONResponse(status_code=401, content={"detail": "Bitte neu anmelden."})
    server = _ensure_server_access(db, current_user, server_id)
    items = content_service.list_installed_content(db, server)

    payload = []
    for item in items:
        payload.append(
            {
                "id": item.id,
                "provider_name": item.provider_name,
                "content_type": item.content_type,
                "external_project_id": item.external_project_id,
                "external_version_id": item.external_version_id,
                "name": item.name,
                "version_label": item.version_label,
                "file_name": item.file_name,
                "declared_mc_version": item.declared_mc_version,
                "local_adopt_state": item.local_adopt_state,
                "installed_at": item.installed_at.isoformat() if item.installed_at else None,
            }
        )

    return JSONResponse({"items": payload})


@router.post("/api/servers/{server_id}/content/install", response_class=JSONResponse)
async def install_content(request: Request, server_id: int, db: Session = Depends(get_db)):
    current_user = _ensure_user(request, db)
    if current_user is None:
        return JSONResponse(status_code=401, content={"detail": "Bitte neu anmelden."})
    server = _ensure_server_access(db, current_user, server_id)
    if not can_control_server(db, current_user, server):
        raise HTTPException(status_code=403, detail="Dafür fehlen dir die Rechte.")

    payload = await request.json()
    provider = str(payload.get("provider", "")).strip().lower()
    project_id = str(payload.get("project_id", "")).strip()
    version_id = str(payload.get("version_id", "")).strip()
    content_type = str(payload.get("content_type", "mod")).strip().lower()

    if not project_id or not version_id:
        raise HTTPException(status_code=400, detail="Projekt und Version fehlen.")

    if content_type == "resourcepack":
        # Resource/Texture Packs werden ueber server.properties gesetzt.
        try:
            entry = content_service.set_server_resource_pack(
                db, server, provider, project_id, version_id, current_user.id
            )
        except ValueError as exc:
            db.rollback()
            return JSONResponse(status_code=400, content={"detail": str(exc)})
        return JSONResponse(
            {
                "id": entry.id,
                "name": entry.name,
                "version_label": entry.version_label,
                "file_name": entry.file_name,
                "auto_installed": [],
            }
        )

    auto_installed: list[InstalledContent] = []
    if provider == "modrinth":
        try:
            entry = content_service.install_modrinth(
                db,
                server,
                project_id,
                version_id,
                content_type,
                current_user.id,
                _auto_installed=auto_installed,
            )
        except ValueError as exc:
            db.rollback()
            return JSONResponse(status_code=400, content={"detail": str(exc)})
    elif provider == "curseforge":
        try:
            entry = content_service.install_curseforge(
                db,
                server,
                int(project_id),
                int(version_id),
                content_type,
                current_user.id,
                _auto_installed=auto_installed,
            )
        except ValueError as exc:
            db.rollback()
            return JSONResponse(status_code=400, content={"detail": str(exc)})
    elif provider == "bukkit":
        try:
            entry = content_service.install_bukkit(
                db,
                server,
                int(project_id),
                int(version_id),
                content_type,
                current_user.id,
            )
        except ValueError as exc:
            db.rollback()
            return JSONResponse(status_code=400, content={"detail": str(exc)})
    else:
        raise HTTPException(status_code=400, detail="Unbekannte Quelle.")

    return JSONResponse(
        {
            "id": entry.id,
            "name": entry.name,
            "version_label": entry.version_label,
            "file_name": entry.file_name,
            "auto_installed": [
                {
                    "id": item.id,
                    "name": item.name,
                    "version_label": item.version_label,
                    "file_name": item.file_name,
                    "provider_name": item.provider_name,
                }
                for item in auto_installed
            ],
        }
    )


@router.post(
    "/api/servers/{server_id}/content/update-all",
    response_class=JSONResponse,
)
async def update_all_content(
    request: Request, server_id: int, db: Session = Depends(get_db)
):
    current_user = _ensure_user(request, db)
    if current_user is None:
        return JSONResponse(status_code=401, content={"detail": "Bitte neu anmelden."})
    server = _ensure_server_access(db, current_user, server_id)
    if not can_control_server(db, current_user, server):
        raise HTTPException(status_code=403, detail="Dafür fehlen dir die Rechte.")

    try:
        payload = await request.json()
    except Exception:
        payload = {}
    release_channel = (
        str((payload or {}).get("release_channel") or "release").strip().lower()
        or "release"
    )
    requested_type = str((payload or {}).get("content_type") or "").strip().lower()
    # Resource Packs (server.properties) werden nicht per Bulk aktualisiert.
    if requested_type in {"mod", "plugin", "datapack"}:
        content_types = {requested_type}
    else:
        content_types = {"mod", "plugin"}

    try:
        notes, warnings = content_service.bulk_update_installed_content(
            db,
            server,
            current_user.id,
            release_channel=release_channel,
            content_types=content_types,
        )
    except Exception as exc:
        db.rollback()
        return JSONResponse(status_code=400, content={"detail": str(exc)})

    return JSONResponse(
        {"updated": len(notes), "notes": notes, "warnings": warnings}
    )


@router.post("/api/servers/{server_id}/content/adopt", response_class=JSONResponse)
async def adopt_content(request: Request, server_id: int, db: Session = Depends(get_db)):
    """Manuell hinzugefuegte (provider='local') Dateien einem Upstream-Projekt zuordnen,
    damit sie Versionen laden + aktualisiert werden koennen. Optional {content_id} fuer EINE Zeile;
    ``recheck`` erzwingt einen erneuten Versuch auch fuer bereits als 'unmatched' markierte."""
    current_user = _ensure_user(request, db)
    if current_user is None:
        return JSONResponse(status_code=401, content={"detail": "Bitte neu anmelden."})
    server = _ensure_server_access(db, current_user, server_id)
    if not can_control_server(db, current_user, server):
        raise HTTPException(status_code=403, detail="Dafür fehlen dir die Rechte.")

    try:
        payload = await request.json()
    except Exception:
        payload = {}
    raw_content_id = (payload or {}).get("content_id")
    try:
        content_id = int(raw_content_id) if raw_content_id is not None else None
    except (TypeError, ValueError):
        content_id = None

    try:
        result = content_service.auto_adopt_local_content(
            db, server, current_user.id, content_id=content_id, recheck=True
        )
    except Exception as exc:
        db.rollback()
        return JSONResponse(status_code=400, content={"detail": str(exc)})
    return JSONResponse(result)


@router.post("/api/servers/{server_id}/content/vt-update", response_class=JSONResponse)
async def vt_update_content(request: Request, server_id: int, db: Session = Depends(get_db)):
    """Installierte VanillaTweaks-Datapacks auf die aktuelle Katalog-Version bringen.
    Optional {content_id} fuer EINE Zeile; sonst alle VT-Datapacks des Servers."""
    current_user = _ensure_user(request, db)
    if current_user is None:
        return JSONResponse(status_code=401, content={"detail": "Bitte neu anmelden."})
    server = _ensure_server_access(db, current_user, server_id)
    if not can_control_server(db, current_user, server):
        raise HTTPException(status_code=403, detail="Dafür fehlen dir die Rechte.")

    try:
        payload = await request.json()
    except Exception:
        payload = {}
    raw_content_id = (payload or {}).get("content_id")
    try:
        content_id = int(raw_content_id) if raw_content_id is not None else None
    except (TypeError, ValueError):
        content_id = None

    from app.services import vanillatweaks_service as vt

    rows = db.scalars(
        select(InstalledContent).where(
            InstalledContent.server_id == server.id,
            InstalledContent.provider_name == "vanillatweaks",
            InstalledContent.content_type == "datapack",
        )
    ).all()
    if content_id is not None:
        rows = [r for r in rows if r.id == content_id]

    notes: list[str] = []
    warnings: list[str] = []
    for row in rows:
        try:
            updated, note = vt.update_installed_vt(db, server, row, current_user.id)
            if updated:
                notes.append(note)
            elif note:
                warnings.append(note)
        except Exception as exc:  # noqa: BLE001
            db.rollback()
            warnings.append(f"{row.name}: {exc}")
    return JSONResponse({"updated": len(notes), "notes": notes, "warnings": warnings})


@router.get(
    "/api/servers/{server_id}/vanillatweaks/categories",
    response_class=JSONResponse,
)
def vanillatweaks_categories(
    request: Request,
    server_id: int,
    type: str = "datapacks",
    db: Session = Depends(get_db),
):
    current_user = _ensure_user(request, db)
    if current_user is None:
        return JSONResponse(status_code=401, content={"detail": "Bitte neu anmelden."})
    server = _ensure_server_access(db, current_user, server_id)

    from app.services import vanillatweaks_service as vt

    try:
        # Aufloesen statt nur abbilden: so bekommt der Nutzer die Packs der Gruppe, die
        # VT fuer seine Serverversion wirklich hat - oder eine klare Meldung.
        version = vt.resolve_vt_version(server.mc_version)
        categories = vt.list_categories(type, version)
    except ValueError as exc:
        return JSONResponse(status_code=400, content={"detail": str(exc)})
    except Exception as exc:
        return JSONResponse(
            status_code=502,
            content={"detail": f"Vanilla Tweaks nicht erreichbar: {exc}"},
        )
    return JSONResponse({"version": version, "categories": categories})


@router.post(
    "/api/servers/{server_id}/vanillatweaks/install",
    response_class=JSONResponse,
)
async def vanillatweaks_install(
    request: Request, server_id: int, db: Session = Depends(get_db)
):
    current_user = _ensure_user(request, db)
    if current_user is None:
        return JSONResponse(status_code=401, content={"detail": "Bitte neu anmelden."})
    server = _ensure_server_access(db, current_user, server_id)
    if not can_control_server(db, current_user, server):
        raise HTTPException(status_code=403, detail="Dafür fehlen dir die Rechte.")

    try:
        payload = await request.json()
    except Exception:
        payload = {}
    pack_type = str((payload or {}).get("type") or "datapacks").strip().lower()
    selection = (payload or {}).get("packs") or {}
    if not isinstance(selection, dict) or not selection:
        raise HTTPException(status_code=400, detail="Keine Packs ausgewählt")

    from app.services import vanillatweaks_service as vt

    try:
        if pack_type == "resourcepacks":
            entry = vt.install_resourcepack(db, server, selection, current_user.id)
            return JSONResponse(
                {"installed": 1, "notes": [entry.name], "warnings": []}
            )
        notes, warnings = vt.install_datapacks(
            db, server, pack_type, selection, current_user.id
        )
    except ValueError as exc:
        db.rollback()
        return JSONResponse(status_code=400, content={"detail": str(exc)})
    except Exception as exc:
        db.rollback()
        return JSONResponse(
            status_code=502, content={"detail": f"Vanilla Tweaks Fehler: {exc}"}
        )
    return JSONResponse(
        {"installed": len(notes), "notes": notes, "warnings": warnings}
    )


@router.delete("/api/servers/{server_id}/content/{content_id}", response_class=JSONResponse)
def delete_content(request: Request, server_id: int, content_id: int, db: Session = Depends(get_db)):
    current_user = _ensure_user(request, db)
    if current_user is None:
        return JSONResponse(status_code=401, content={"detail": "Bitte neu anmelden."})
    server = _ensure_server_access(db, current_user, server_id)
    if not can_control_server(db, current_user, server):
        raise HTTPException(status_code=403, detail="Dafür fehlen dir die Rechte.")

    content = db.get(InstalledContent, content_id)
    if content is None or content.server_id != server.id:
        raise HTTPException(status_code=404, detail="Inhalt nicht gefunden.")

    try:
        content_service.delete_installed_content(db, server, content, current_user.id)
    except ValueError as exc:
        db.rollback()
        return JSONResponse(status_code=400, content={"detail": str(exc)})
    return JSONResponse({"status": "ok"})


# -------------------------------------------------- KI-Changelog-Zusammenfassung

@router.post("/api/servers/{server_id}/content/ki-changelog", response_class=JSONResponse)
async def content_ki_changelog(
    request: Request, server_id: int, db: Session = Depends(get_db)
):
    """Was aendert sich, wenn dieser Eintrag auf diese Version geht?

    Verlangt dieselben Rechte wie das Anwenden einer Version: die Antwort bereitet eine
    Entscheidung vor, die nur treffen kann, wer sie auch ausfuehren darf.
    """
    current_user = _ensure_user(request, db)
    if current_user is None:
        return JSONResponse(status_code=401, content={"detail": "Bitte neu anmelden."})
    server = _ensure_server_access(db, current_user, server_id)
    if not can_control_server(db, current_user, server):
        raise HTTPException(status_code=403, detail="Dafür fehlen dir die Rechte.")

    try:
        payload = await request.json()
    except Exception:  # noqa: BLE001
        payload = {}
    try:
        content_id = int((payload or {}).get("content_id") or 0)
    except (TypeError, ValueError):
        content_id = 0
    version_id = str((payload or {}).get("version_id") or "").strip()
    version_label = str((payload or {}).get("version_label") or "").strip()

    if not content_id or not version_id:
        return JSONResponse(status_code=400,
                            content={"detail": "Eintrag und Version fehlen."})

    eintrag = db.get(InstalledContent, content_id)
    if eintrag is None or eintrag.server_id != server.id:
        return JSONResponse(status_code=404, content={"detail": "Eintrag nicht gefunden."})

    try:
        ergebnis = ai_changelog_service.berichte(
            db, user=current_user, server=server, eintrag=eintrag,
            ziel_version_id=version_id, ziel_version_label=version_label)
    except ValueError as exc:
        return JSONResponse(status_code=400, content={"detail": str(exc)})
    except ai_service.KiAbgelehnt as exc:
        return JSONResponse(status_code=409, content={"detail": str(exc), "abgelehnt": True})
    except ai_provider_service.KiFehler as exc:
        return JSONResponse(status_code=502, content={"detail": str(exc)})

    # Ein Lauf ohne KI-Aufruf (kein Changelog hinterlegt) ist nichts, was ins Protokoll
    # gehoert - es hat nichts gekostet und keine Daten verlassen das Haus.
    if not ergebnis.get("ohne_ki"):
        audit_service.log_action(
            db, action="ai.changelog", user_id=current_user.id, server_id=server.id,
            details=f"inhalt={eintrag.name or eintrag.external_project_id} "
                    f"ziel={ergebnis.get('ziel')} "
                    f"empfehlung={ergebnis.get('empfehlung')} "
                    f"modell={ergebnis.get('modell')}")
    return JSONResponse(ergebnis)
