"""Die Liste der Mods, die ein Modpack verlangt und der Manager nicht laden konnte."""
from __future__ import annotations

import shutil

from fastapi import APIRouter, Depends, HTTPException, Request
from fastapi.concurrency import run_in_threadpool
from fastapi.responses import JSONResponse, RedirectResponse
from sqlalchemy.orm import Session

from app.db.session import get_db
from app.services import audit_service, fehlende_service
from app.services.auth_service import get_current_user_from_session
from app.services.process_service import start_server
from app.services.server_service import (
    can_control_server,
    can_edit_server_files,
    get_server_by_id,
)
from app.web.routes.pages import push_flash

router = APIRouter(include_in_schema=False)


def _server(request: Request, db: Session, server_id: int, darf):
    user = get_current_user_from_session(request, db)
    if user is None:
        return None, None
    server = get_server_by_id(db, server_id)
    if server is None:
        raise HTTPException(status_code=404, detail="Server not found")
    if not darf(db, user, server):
        raise HTTPException(status_code=403, detail="Forbidden")
    return user, server


@router.put("/api/servers/{server_id}/fehlende/datei")
async def datei_nehmen(request: Request, server_id: int, name: str, trotzdem: bool = False,
                       db: Session = Depends(get_db)):
    """Der Koerper ist die Datei. Sie geht in Stuecken auf die Platte und wird erst zur Mod,
    wenn sie auf der Liste steht."""
    user, server = _server(request, db, server_id, can_edit_server_files)
    if user is None:
        return JSONResponse(status_code=401, content={"detail": "Not authenticated"})
    grund = fehlende_service.bereit(server)
    if grund:
        return JSONResponse(status_code=409, content={"detail": grund})
    if not name.lower().endswith((".jar", ".zip")):
        return JSONResponse(status_code=400, content={"detail": "Eine Mod ist eine .jar-Datei."})
    halb = fehlende_service.zwischenablage(server)
    try:
        frei = shutil.disk_usage(halb.parent).free
        gelesen = 0
        with halb.open("wb") as ziel:
            async for stueck in request.stream():
                gelesen += len(stueck)
                if gelesen > fehlende_service.HOECHSTENS or gelesen > frei - 256 * 1024 ** 2:
                    return JSONResponse(status_code=413, content={
                        "detail": "Die Datei ist zu groß, oder auf dem Laufwerk ist kein Platz."})
                await run_in_threadpool(ziel.write, stueck)
        if not gelesen:
            return JSONResponse(status_code=400, content={"detail": "Die Datei ist leer."})
        zeile = await run_in_threadpool(
            fehlende_service.nimm_datei, db, server, halb, name, trotzdem=trotzdem,
            user_id=user.id)
    except fehlende_service.NichtGesucht as fehler:
        return JSONResponse(status_code=409, content={"detail": str(fehler),
                                                      "andere_fassung": fehler.fast is not None})
    except ValueError as fehler:
        return JSONResponse(status_code=400, content={"detail": str(fehler)})
    except OSError:
        return JSONResponse(status_code=500, content={
            "detail": "Die Datei ließ sich nicht speichern. Ist sie gerade geöffnet?"})
    finally:
        halb.unlink(missing_ok=True)
    audit_service.log_action(db, action="modpack.mod_nachgereicht", user_id=user.id,
                             server_id=server.id, details=f"mod={zeile.name} datei={zeile.datei} "
                                                          f"weg={zeile.weg}")
    return JSONResponse({"id": zeile.id, "name": zeile.name,
                         "offen": len(fehlende_service.offene(db, server.id))})


@router.post("/servers/{server_id}/fehlende/erneut")
def erneut(request: Request, server_id: int, db: Session = Depends(get_db)):
    user, server = _server(request, db, server_id, can_edit_server_files)
    if user is None:
        return RedirectResponse(url="/login", status_code=303)
    grund = fehlende_service.bereit(server)
    if grund:
        push_flash(request, grund, "error")
    else:
        geschafft, offen = fehlende_service.versuche_erneut(db, server, user.id)
        push_flash(request, f"{geschafft} geladen, {offen} fehlen noch." if offen
                   else "Alles da. Du kannst den Server starten.",
                   "success" if geschafft or not offen else "info")
    return RedirectResponse(url=f"/servers/{server_id}", status_code=303)


@router.post("/servers/{server_id}/fehlende/freigeben")
def trotzdem_starten(request: Request, server_id: int, db: Session = Depends(get_db)):
    user, server = _server(request, db, server_id, can_control_server)
    if user is None:
        return RedirectResponse(url="/login", status_code=303)
    zahl = fehlende_service.gib_frei(db, server)
    audit_service.log_action(db, action="modpack.start_ohne_mods", user_id=user.id,
                             server_id=server.id, details=f"offen={zahl}")
    ok, satz = start_server(db, server, user.id)
    push_flash(request, satz, "success" if ok else "error")
    return RedirectResponse(url=f"/servers/{server_id}", status_code=303)
