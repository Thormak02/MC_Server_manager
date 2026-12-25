"""Monitoring je Server: Verlauf, Lag-Berichte, Einstellungen, Absturzanalyse.

Rechte wie die Nachbarn in servers.py: Lesen verlangt can_view_server, die Einstellungen
can_control_server (wie die Servereinstellungen) und stehen im Audit-Log.
"""
from __future__ import annotations

from typing import Annotated

from fastapi import APIRouter, Depends, Form, HTTPException, Request, status
from fastapi.responses import JSONResponse, RedirectResponse
from sqlalchemy.orm import Session

from app.db.session import get_db
from app.services import audit_service, crash_analyse_service, monitoring_service
from app.services.auth_service import get_current_user_from_session
from app.services.server_service import can_control_server, can_view_server, get_server_by_id
from app.web.routes.pages import push_flash

router = APIRouter(include_in_schema=False)


def _server_oder_fehler(request: Request, db: Session, server_id: int, *, steuern: bool = False):
    user = get_current_user_from_session(request, db)
    if user is None:
        return None, None
    server = get_server_by_id(db, server_id)
    if server is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Server not found")
    erlaubt = (can_control_server if steuern else can_view_server)(db, user, server)
    if not erlaubt:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")
    return user, server


@router.get("/api/servers/{server_id}/monitoring", response_class=JSONResponse)
def monitoring_verlauf(
    request: Request,
    server_id: int,
    zeitraum: str = "24h",
    db: Session = Depends(get_db),
):
    user, server = _server_oder_fehler(request, db, server_id)
    if user is None:
        return JSONResponse(status_code=401, content={"detail": "Not authenticated"})
    daten = monitoring_service.verlauf(server.id, zeitraum)
    daten.update(
        server_id=server.id,
        tps_moeglich=bool(monitoring_service.tps_befehle(server.server_type)),
        ram_max_mb=server.memory_max_mb,
        einstellungen=monitoring_service.lies_einstellungen(server.id),
        lag=monitoring_service.lag_zustand(server.id),
        berichte=monitoring_service.lag_berichte(server.id),
        darf_steuern=can_control_server(db, user, server),
    )
    return JSONResponse(daten)


@router.get("/api/servers/{server_id}/monitoring/absturz", response_class=JSONResponse)
def monitoring_absturz(
    request: Request,
    server_id: int,
    db: Session = Depends(get_db),
):
    user, server = _server_oder_fehler(request, db, server_id)
    if user is None:
        return JSONResponse(status_code=401, content={"detail": "Not authenticated"})
    daten = crash_analyse_service.analysiere_server(server.base_path)
    daten["server_id"] = server.id
    return JSONResponse(daten)


@router.post("/servers/{server_id}/monitoring/einstellungen")
def monitoring_einstellungen(
    request: Request,
    server_id: int,
    tps_an: Annotated[str | None, Form()] = None,
    tps_minuten: Annotated[str | None, Form()] = None,
    schwelle: Annotated[str | None, Form()] = None,
    lag_minuten: Annotated[str | None, Form()] = None,
    db: Session = Depends(get_db),
):
    user, server = _server_oder_fehler(request, db, server_id, steuern=True)
    if user is None:
        return RedirectResponse(url="/login", status_code=303)
    ziel = f"/servers/{server.id}#monitoring"
    try:
        werte = monitoring_service.pruefe_einstellungen(tps_an, tps_minuten, schwelle,
                                                        lag_minuten)
    except ValueError as exc:
        push_flash(request, f"Lag-Warnung nicht gespeichert: {exc}", "error")
        return RedirectResponse(url=ziel, status_code=303)
    monitoring_service.speichere_einstellungen(server.id, werte)
    audit_service.log_action(
        db, action="server.monitoring_settings", user_id=user.id, server_id=server.id,
        details=(f"tps_an={werte['tps_an']} tps_minuten={werte['tps_minuten']}"
                 f" schwelle={werte['schwelle']} lag_minuten={werte['lag_minuten']}"))
    push_flash(request, "Lag-Warnung gespeichert.", "success")
    return RedirectResponse(url=ziel, status_code=303)
