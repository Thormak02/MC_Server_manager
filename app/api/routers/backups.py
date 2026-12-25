from pathlib import Path
from typing import Annotated

from fastapi import APIRouter, Depends, Form, HTTPException, Request, status
from fastapi.responses import FileResponse, HTMLResponse, JSONResponse, RedirectResponse
from sqlalchemy.orm import Session

from app.db.session import get_db
from app.services import (
    audit_service,
    backup_auftrag_service,
    backup_aufbewahrung_service,
    backup_service,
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


def _require_user(request: Request, db: Session):
    user = get_current_user_from_session(request, db)
    if user is None:
        return None
    return user


def _to_bool(raw: str | None) -> bool:
    if raw is None:
        return False
    return raw.strip().lower() in {"1", "true", "on", "yes"}


async def _safe_json_body(request: Request) -> dict[str, object]:
    try:
        payload = await request.json()
    except Exception:
        return {}
    if isinstance(payload, dict):
        return payload
    return {}


@router.get("/servers/{server_id}/backups", response_class=HTMLResponse)
def backups_page(
    request: Request,
    server_id: int,
    db: Session = Depends(get_db),
):
    current_user = _require_user(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    server = get_server_by_id(db, server_id)
    if server is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Server not found")
    if not can_view_server(db, current_user, server):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")

    backups = backup_service.list_backups_for_server(db, server.id)
    restore_history = backup_service.list_restore_history_for_server(db, server.id)
    auftrag = backup_auftrag_service.auftrag_fuer(server.id)
    regel = backup_aufbewahrung_service.lade_regel(db, server.id)
    # Vorschau auch bei ausgeschalteter Regel - dann mit "wenn eingeschaltet".
    vorschau = backup_aufbewahrung_service.vorschau(db, server.id, regel)
    # Eine Zeile "running" OHNE laufenden Auftrag ist von einem Absturz oder
    # Neustart des Managers stehen geblieben - nicht "laeuft noch".
    # laufende_ids traegt auch synchrone Laeufe (Zeitplan, Uebernahme, KI, JSON-API);
    # server.status ist der Rueckhalt, falls ein anderer Prozess schreibt.
    laufende_ids = backup_auftrag_service.laufende_backup_ids()
    unterbrochen_ids = {b.id for b in backups
                        if b.status == "running" and b.id not in laufende_ids
                        and not (auftrag is not None and auftrag.aktiv)
                        and server.status != "backup_running"}

    return templates.TemplateResponse(
        request,
        "backups.html",
        build_context(
            request,
            current_user=current_user,
            page_title=f"Backups: {server.name}",
            server=server,
            backups=backups,
            restore_history=restore_history,
            can_manage=can_control_server(db, current_user, server),
            darf_herunterladen=can_edit_server_files(db, current_user, server),
            auftrag=auftrag.als_dict() if auftrag is not None else None,
            regel=regel,
            vorschau=vorschau,
            typen_text=backup_aufbewahrung_service.TYPEN_TEXT,
            unterbrochen_ids=unterbrochen_ids,
            laufende_ids=laufende_ids,
        ),
    )


@router.post("/servers/{server_id}/backups/create")
def create_backup_action(
    request: Request,
    server_id: int,
    backup_scope: Annotated[str, Form()] = "full",
    pre_action: Annotated[str, Form()] = "none",
    backup_name: Annotated[str | None, Form()] = None,
    db: Session = Depends(get_db),
):
    current_user = _require_user(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    server = get_server_by_id(db, server_id)
    if server is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Server not found")
    if not can_control_server(db, current_user, server):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")

    # IM HINTERGRUND [11.12.2026]: Die Seite kommt sofort zurueck und zeigt den
    # Fortschrittsbalken, statt dass der Tab minutenlang laedt.
    try:
        backup_auftrag_service.starte(
            server,
            user_id=current_user.id,
            backup_scope=backup_scope,
            pre_action=pre_action,
            custom_name=(backup_name or "").strip() or None,
        )
    except ValueError as exc:
        push_flash(request, str(exc), "error")
        return RedirectResponse(url=f"/servers/{server_id}/backups", status_code=303)

    push_flash(request, "Das Backup läuft. Den Fortschritt siehst du oben.",
               "success")
    return RedirectResponse(url=f"/servers/{server_id}/backups", status_code=303)


@router.post("/servers/{server_id}/backups/abbrechen")
def cancel_backup_action(
    request: Request,
    server_id: int,
    kennung: Annotated[str | None, Form()] = None,
    db: Session = Depends(get_db),
):
    current_user = _require_user(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    server = get_server_by_id(db, server_id)
    if server is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Server not found")
    if not can_control_server(db, current_user, server):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")

    if backup_auftrag_service.abbrechen(server.id, (kennung or "").strip() or None):
        push_flash(request, "Abbruch angefordert. Er greift nach der aktuellen Datei.",
                   "success")
    else:
        push_flash(request, "Gerade läuft kein Backup, das du abbrechen könntest.",
                   "error")
    return RedirectResponse(url=f"/servers/{server_id}/backups", status_code=303)


@router.get("/api/servers/{server_id}/backups/fortschritt", response_class=JSONResponse)
def api_backup_progress(
    request: Request,
    server_id: int,
    db: Session = Depends(get_db),
):
    current_user = _require_user(request, db)
    if current_user is None:
        return JSONResponse(status_code=401, content={"detail": "Not authenticated"})
    server = get_server_by_id(db, server_id)
    if server is None:
        return JSONResponse(status_code=404, content={"detail": "Server not found"})
    if not can_view_server(db, current_user, server):
        return JSONResponse(status_code=403, content={"detail": "Forbidden"})

    auftrag = backup_auftrag_service.auftrag_fuer(server.id)
    return JSONResponse({"auftrag": auftrag.als_dict() if auftrag is not None else None})


@router.post("/servers/{server_id}/backups/aufbewahrung")
def save_retention_action(
    request: Request,
    server_id: int,
    aktiv: Annotated[str | None, Form()] = None,
    neueste: Annotated[str | None, Form()] = "0",
    taeglich: Annotated[str | None, Form()] = "0",
    woechentlich: Annotated[str | None, Form()] = "0",
    typen: Annotated[list[str] | None, Form()] = None,
    db: Session = Depends(get_db),
):
    current_user = _require_user(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    server = get_server_by_id(db, server_id)
    if server is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Server not found")
    if not can_control_server(db, current_user, server):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")

    try:
        regel = backup_aufbewahrung_service.regel_aus_eingabe(
            aktiv=_to_bool(aktiv), neueste=neueste or "0", taeglich=taeglich or "0",
            woechentlich=woechentlich or "0", typen=typen or [])
        backup_aufbewahrung_service.speichere_regel(db, server.id, regel)
    except ValueError as exc:
        push_flash(request, str(exc), "error")
        return RedirectResponse(url=f"/servers/{server_id}/backups#aufbewahrung",
                                status_code=303)

    audit_service.log_action(
        db,
        action="backup.aufbewahrung_update",
        user_id=current_user.id,
        server_id=server.id,
        details=(f"aktiv={regel.aktiv} neueste={regel.neueste} taeglich={regel.taeglich} "
                 f"woechentlich={regel.woechentlich} typen={','.join(regel.typen)}"),
    )
    if regel.aktiv:
        push_flash(request, "Aufbewahrung gespeichert und eingeschaltet. Sie greift nach "
                            "dem nächsten gelungenen Backup oder mit \"Jetzt löschen\".",
                   "success")
    else:
        push_flash(request, "Aufbewahrung gespeichert - ausgeschaltet, es wird nichts "
                            "gelöscht.", "success")
    return RedirectResponse(url=f"/servers/{server_id}/backups#aufbewahrung",
                            status_code=303)


@router.post("/servers/{server_id}/backups/aufbewahrung/anwenden")
def apply_retention_action(
    request: Request,
    server_id: int,
    ids: Annotated[list[str] | None, Form()] = None,
    db: Session = Depends(get_db),
):
    current_user = _require_user(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    server = get_server_by_id(db, server_id)
    if server is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Server not found")
    if not can_control_server(db, current_user, server):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")

    # Nur was die Seite zur Bestaetigung GEZEIGT hat (Vorschau der gespeicherten
    # Regel) - ohne IDs faellt nichts.
    gezeigt = {int(x) for x in (ids or []) if str(x).strip().isdigit()}
    ergebnis = backup_aufbewahrung_service.anwenden(
        db, server, user_id=current_user.id, ausloeser="von_hand", nur_ids=gezeigt)
    text = ergebnis.meldung
    if ergebnis.uebersprungen:
        text += " Übersprungen: " + "; ".join(
            f"{name} ({grund})" for name, grund in ergebnis.uebersprungen[:5])
    push_flash(request, text, "error" if ergebnis.uebersprungen else "success")
    return RedirectResponse(url=f"/servers/{server_id}/backups#aufbewahrung",
                            status_code=303)


@router.get("/api/servers/{server_id}/backups/aufbewahrung/vorschau",
            response_class=JSONResponse)
def api_retention_preview(
    request: Request,
    server_id: int,
    neueste: str = "0",
    taeglich: str = "0",
    woechentlich: str = "0",
    typen: str = "",
    db: Session = Depends(get_db),
):
    """Vorschau fuer die Werte IM FORMULAR, noch ungespeichert. Nur lesend."""
    current_user = _require_user(request, db)
    if current_user is None:
        return JSONResponse(status_code=401, content={"detail": "Not authenticated"})
    server = get_server_by_id(db, server_id)
    if server is None:
        return JSONResponse(status_code=404, content={"detail": "Server not found"})
    if not can_view_server(db, current_user, server):
        return JSONResponse(status_code=403, content={"detail": "Forbidden"})

    try:
        regel = backup_aufbewahrung_service.regel_aus_eingabe(
            aktiv=False, neueste=neueste, taeglich=taeglich, woechentlich=woechentlich,
            typen=[t for t in typen.split(",") if t])
    except ValueError as exc:
        return JSONResponse(status_code=400, content={"detail": str(exc)})
    weg = backup_aufbewahrung_service.vorschau(db, server.id, regel)
    return JSONResponse({"items": [
        {
            "id": b.id,
            "backup_name": b.backup_name,
            "backup_type": b.backup_type,
            "created_at": b.created_at.isoformat() if b.created_at else None,
            "size_bytes": b.size_bytes,
        }
        for b in weg
    ]})


@router.get("/servers/{server_id}/backups/{backup_id}/download")
def download_backup_action(
    request: Request,
    server_id: int,
    backup_id: int,
    db: Session = Depends(get_db),
):
    current_user = _require_user(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    server = get_server_by_id(db, server_id)
    if server is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Server not found")
    if not can_view_server(db, current_user, server):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")
    # SICHERUNGEN NUR MIT DATEIRECHT [01.12.2026, Punkt 36, Entscheidung des
    # Betreibers]. Eine Vollsicherung traegt jede Datei des Serverordners, auch ein
    # Archiv mit einem ungeschwaerzten Log darin (die Protokolle selbst schwaerzt
    # _write_zip, in ein Archiv sieht es nicht hinein). Wer die Dateien selbst nicht
    # holen darf, holt sie auch nicht gesammelt.
    if not can_edit_server_files(db, current_user, server):
        push_flash(request, "Backups herunterladen darf nur, wer Dateien bearbeiten darf. "
                            "Sie enthalten den ganzen Serverordner.", "error")
        return RedirectResponse(url=f"/servers/{server_id}/backups", status_code=303)

    backup = backup_service.get_backup(db, backup_id)
    if backup is None or backup.server_id != server.id:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Dieses Backup gibt es nicht mehr.")

    path = Path(backup.storage_path).expanduser().resolve()
    if not path.exists() or not path.is_file():
        push_flash(request, "Backup-Datei nicht gefunden.", "error")
        return RedirectResponse(url=f"/servers/{server_id}/backups", status_code=303)
    return FileResponse(path=str(path), filename=path.name, media_type="application/zip")


@router.post("/servers/{server_id}/backups/{backup_id}/restore")
def restore_backup_action(
    request: Request,
    server_id: int,
    backup_id: int,
    confirm_restore: Annotated[str | None, Form()] = None,
    stop_if_running: Annotated[str | None, Form()] = None,
    start_after_restore: Annotated[str | None, Form()] = None,
    notes: Annotated[str | None, Form()] = None,
    db: Session = Depends(get_db),
):
    current_user = _require_user(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    server = get_server_by_id(db, server_id)
    if server is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Server not found")
    if not can_control_server(db, current_user, server):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")

    if not _to_bool(confirm_restore):
        push_flash(request, "Bitte bestätige das Zurückspielen.", "error")
        return RedirectResponse(url=f"/servers/{server_id}/backups", status_code=303)

    backup = backup_service.get_backup(db, backup_id)
    if backup is None or backup.server_id != server.id:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Dieses Backup gibt es nicht mehr.")

    try:
        backup_service.restore_backup(
            db,
            server=server,
            backup=backup,
            initiated_by_user_id=current_user.id,
            stop_if_running=_to_bool(stop_if_running),
            start_after_restore=_to_bool(start_after_restore),
            notes=(notes or "").strip() or None,
        )
    except ValueError as exc:
        push_flash(request, str(exc), "error")
        return RedirectResponse(url=f"/servers/{server_id}/backups", status_code=303)

    push_flash(request, "Backup zurückgespielt.", "success")
    return RedirectResponse(url=f"/servers/{server_id}/backups", status_code=303)


@router.post("/servers/{server_id}/backups/{backup_id}/delete")
def delete_backup_action(
    request: Request,
    server_id: int,
    backup_id: int,
    db: Session = Depends(get_db),
):
    current_user = _require_user(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    server = get_server_by_id(db, server_id)
    if server is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Server not found")
    if not can_control_server(db, current_user, server):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")

    backup = backup_service.get_backup(db, backup_id)
    if backup is None or backup.server_id != server.id:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Dieses Backup gibt es nicht mehr.")

    try:
        backup_service.delete_backup(db, backup=backup, initiated_by_user_id=current_user.id)
    except ValueError as exc:
        push_flash(request, str(exc), "error")
        return RedirectResponse(url=f"/servers/{server_id}/backups", status_code=303)
    push_flash(request, "Backup gelöscht.", "success")
    return RedirectResponse(url=f"/servers/{server_id}/backups", status_code=303)


@router.get("/api/servers/{server_id}/backups", response_class=JSONResponse)
def api_list_backups(
    request: Request,
    server_id: int,
    db: Session = Depends(get_db),
):
    current_user = _require_user(request, db)
    if current_user is None:
        return JSONResponse(status_code=401, content={"detail": "Not authenticated"})

    server = get_server_by_id(db, server_id)
    if server is None:
        return JSONResponse(status_code=404, content={"detail": "Server not found"})
    if not can_view_server(db, current_user, server):
        return JSONResponse(status_code=403, content={"detail": "Forbidden"})

    items = backup_service.list_backups_for_server(db, server.id)
    payload = [
        {
            "id": item.id,
            "backup_name": item.backup_name,
            "backup_type": item.backup_type,
            "storage_path": item.storage_path,
            "created_at": item.created_at.isoformat() if item.created_at else None,
            "created_by_user_id": item.created_by_user_id,
            "size_bytes": item.size_bytes,
            "status": item.status,
        }
        for item in items
    ]
    return JSONResponse({"items": payload})


@router.post("/api/servers/{server_id}/backups", response_class=JSONResponse)
async def api_create_backup(
    request: Request,
    server_id: int,
    db: Session = Depends(get_db),
):
    current_user = _require_user(request, db)
    if current_user is None:
        return JSONResponse(status_code=401, content={"detail": "Not authenticated"})

    server = get_server_by_id(db, server_id)
    if server is None:
        return JSONResponse(status_code=404, content={"detail": "Server not found"})
    if not can_control_server(db, current_user, server):
        return JSONResponse(status_code=403, content={"detail": "Forbidden"})

    payload = await _safe_json_body(request)
    scope = str(payload.get("backup_scope", "full") or "full")
    pre_action = str(payload.get("pre_action", "none") or "none")
    backup_name = str(payload.get("backup_name", "") or "").strip() or None

    try:
        backup = backup_service.create_backup(
            db,
            server=server,
            initiated_by_user_id=current_user.id,
            backup_scope=scope,
            pre_action=pre_action,
            backup_type="manual",
            custom_name=backup_name,
        )
    except ValueError as exc:
        return JSONResponse(status_code=400, content={"detail": str(exc)})

    return JSONResponse(
        {
            "id": backup.id,
            "backup_name": backup.backup_name,
            "status": backup.status,
            "size_bytes": backup.size_bytes,
        }
    )


@router.delete("/api/backups/{backup_id}", response_class=JSONResponse)
def api_delete_backup(
    request: Request,
    backup_id: int,
    db: Session = Depends(get_db),
):
    current_user = _require_user(request, db)
    if current_user is None:
        return JSONResponse(status_code=401, content={"detail": "Not authenticated"})

    backup = backup_service.get_backup(db, backup_id)
    if backup is None:
        return JSONResponse(status_code=404, content={"detail": "Backup not found"})

    server = get_server_by_id(db, backup.server_id)
    if server is None:
        return JSONResponse(status_code=404, content={"detail": "Server not found"})
    if not can_control_server(db, current_user, server):
        return JSONResponse(status_code=403, content={"detail": "Forbidden"})

    try:
        backup_service.delete_backup(db, backup=backup, initiated_by_user_id=current_user.id)
    except ValueError as exc:
        return JSONResponse(status_code=409, content={"detail": str(exc)})
    return JSONResponse({"status": "ok"})


@router.post("/api/backups/{backup_id}/restore", response_class=JSONResponse)
async def api_restore_backup(
    request: Request,
    backup_id: int,
    db: Session = Depends(get_db),
):
    current_user = _require_user(request, db)
    if current_user is None:
        return JSONResponse(status_code=401, content={"detail": "Not authenticated"})

    backup = backup_service.get_backup(db, backup_id)
    if backup is None:
        return JSONResponse(status_code=404, content={"detail": "Backup not found"})

    server = get_server_by_id(db, backup.server_id)
    if server is None:
        return JSONResponse(status_code=404, content={"detail": "Server not found"})
    if not can_control_server(db, current_user, server):
        return JSONResponse(status_code=403, content={"detail": "Forbidden"})

    payload = await _safe_json_body(request)
    stop_if_running = bool(payload.get("stop_if_running", True))
    start_after_restore = bool(payload.get("start_after_restore", False))
    notes = str(payload.get("notes", "") or "").strip() or None

    try:
        restore = backup_service.restore_backup(
            db,
            server=server,
            backup=backup,
            initiated_by_user_id=current_user.id,
            stop_if_running=stop_if_running,
            start_after_restore=start_after_restore,
            notes=notes,
        )
    except ValueError as exc:
        return JSONResponse(status_code=400, content={"detail": str(exc)})

    return JSONResponse(
        {
            "id": restore.id,
            "status": restore.status,
            "restored_at": restore.restored_at.isoformat() if restore.restored_at else None,
            "notes": restore.notes,
        }
    )
