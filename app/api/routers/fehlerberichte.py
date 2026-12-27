"""Fehlerberichte der Spieler (/bugreport) - ansehen und bearbeiten ab Moderator.

Logik: ``fehlerbericht_service``. Das Tor steht in DIESEM Modul (tests/test_login_barrier.py
verfolgt nur Helfer des eigenen Moduls).
"""
from __future__ import annotations

from typing import Annotated

from fastapi import APIRouter, Depends, Form, HTTPException, Request, status
from fastapi.responses import HTMLResponse, RedirectResponse
from sqlalchemy.orm import Session

from app.core.constants import UserRole
from app.core.permissions import has_minimum_role
from app.db.session import get_db
from app.models.user import User
from app.services import audit_service, fehlerbericht_service
from app.services import freimarken_db_service as fdb
from app.services.auth_service import get_current_user_from_session
from app.services.server_service import can_view_server, der_freimarken_server
from app.web.routes.pages import build_context, push_flash, templates

router = APIRouter(include_in_schema=False)


def _tor(request: Request, db: Session) -> User | None:
    """``None`` heisst "nicht angemeldet", 403 "zu niedrige Rolle"."""
    user = get_current_user_from_session(request, db)
    if user is None:
        return None
    if not has_minimum_role(user.role, UserRole.MODERATOR.value):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")
    return user


def _server(db: Session, user: User):
    server = der_freimarken_server(db)
    return server if server is not None and can_view_server(db, user, server) else None


@router.get("/fehlerberichte", response_class=HTMLResponse)
def fehlerberichte_seite(request: Request, welche: str = "offen", db: Session = Depends(get_db)):
    current_user = _tor(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    welche = welche if welche in fehlerbericht_service.FILTER else "offen"
    server = _server(db, current_user)
    berichte, fehler = [], ""
    if server is None:
        fehler = "Es gibt keinen Freimarken-Server, den du sehen darfst."
    else:
        try:
            berichte = fehlerbericht_service.liste(db, server, welche)
        except fdb.FreimarkenDbFehler as f:
            fehler = str(f)
    return templates.TemplateResponse(
        request, "fehlerberichte.html",
        build_context(request, current_user=current_user, page_title="Fehlerberichte",
                      berichte=berichte, fehler=fehler, welche=welche,
                      staende=fehlerbericht_service.STAENDE,
                      grenze=fehlerbericht_service.GRENZE,
                      antwort_hoechstens=fehlerbericht_service.ANTWORT_HOECHSTENS,
                      notiz_hoechstens=fehlerbericht_service.NOTIZ_HOECHSTENS))


@router.post("/fehlerberichte/{nummer}")
def fehlerbericht_bearbeiten(
    request: Request, nummer: int, melder: Annotated[str, Form()],
    stand: Annotated[str, Form()], antwort: Annotated[str, Form()] = "",
    notiz: Annotated[str, Form()] = "", welche: Annotated[str, Form()] = "offen",
    db: Session = Depends(get_db),
):
    current_user = _tor(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    server = _server(db, current_user)
    if server is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Not found")
    try:
        ok, satz = fehlerbericht_service.bearbeite(
            db, server, nummer=nummer, melder=melder, stand=stand, antwort=antwort,
            notiz=notiz, bearbeiter=current_user.username)
    except fdb.FreimarkenDbFehler as f:
        ok, satz = False, str(f)
    if ok:
        audit_service.log_action(db, action=fehlerbericht_service.AKTION,
                                 user_id=current_user.id, server_id=server.id,
                                 details=f"Bericht {nummer}: {stand}")
    push_flash(request, satz, "success" if ok else "error")
    ziel = "/fehlerberichte" + ("?welche=erledigt" if welche == "erledigt" else "")
    return RedirectResponse(url=ziel, status_code=303)
