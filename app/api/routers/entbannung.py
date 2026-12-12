"""Entbannungsantraege von der Spielerseite (40g) - lesen und beantworten ab Moderator.

Logik: ``entbannung_service``. Aufgehoben wird ein Bann nur im Plugin (``/strafe
aufheben``); "Annehmen" schickt genau diesen Befehl an die Konsole des Servers, zu dem die
Spielerseite gehoert (``shop_service.shop_server`` - dieselbe Stelle wie Freischaltung und
Mitgliedschaft; die Bannnummer stammt aus dessen Datenbank). Eine freie Serverwahl gibt es
nicht: Auf einem anderen Server traefe dieselbe Nummer einen fremden Bann. Ohne Shop-Server
oder ohne Konsolenrecht (``send_console_command`` prueft es) bleibt der Befehl zum Kopieren.

Die Tore stehen in DIESEM Modul und rufen get_current_user_from_session - die
Waechterprobe tests/test_login_barrier.py verfolgt nur Helfer des eigenen Moduls.
"""
from __future__ import annotations

from fastapi import APIRouter, Depends, HTTPException, Request, status
from fastapi.responses import HTMLResponse, RedirectResponse
from sqlalchemy.orm import Session
from starlette.concurrency import run_in_threadpool

from app.core.constants import UserRole
from app.core.permissions import has_minimum_role
from app.db.session import get_db
from app.models.user import User
from app.services import audit_service, entbannung_service, shop_service
from app.services import spielerseite_db_service as sdb
from app.services.auth_service import get_current_user_from_session
from app.services.server_service import can_view_server
from app.web.routes.pages import build_context, push_flash, templates

router = APIRouter(include_in_schema=False)


def _tor(request: Request, db: Session) -> User | None:
    """``None`` heisst "nicht angemeldet" (Umleitung auf /login), 403 "zu niedrige Rolle"."""
    user = get_current_user_from_session(request, db)
    if user is None:
        return None
    if not has_minimum_role(user.role, UserRole.MODERATOR.value):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")
    return user


def _befehl_server(db: Session, user: User):
    """Der EINE Server fuer "strafe aufheben": der Shop-Server, sofern der Bearbeiter ihn
    sehen darf - sonst None (dann nur Befehl zeigen)."""
    server = shop_service.shop_server(db)
    return server if server is not None and can_view_server(db, user, server) else None


@router.get("/entbannungen", response_class=HTMLResponse)
def entbannungen_seite(request: Request, db: Session = Depends(get_db)):
    current_user = _tor(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    fehler = ""
    antraege: list[dict] = []
    try:
        antraege = entbannung_service.liste()
    except sdb.SpielerseiteDbFehler as f:
        fehler = str(f)
    return templates.TemplateResponse(
        "entbannungen.html",
        build_context(request, current_user=current_user, page_title="Entbannungsantraege",
                      antraege=antraege, fehler=fehler,
                      befehl_server=_befehl_server(db, current_user)),
    )


@router.post("/entbannungen/antworten")
async def entbannung_antworten(request: Request, db: Session = Depends(get_db)):
    current_user = _tor(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    form = await request.form()
    nummer = str(form.get("nummer") or "")
    zustand = str(form.get("zustand") or "")
    antwort = str(form.get("antwort") or "")
    server = None
    if zustand == "angenommen" and str(form.get("senden") or "") == "ja":
        server = _befehl_server(db, current_user)
    try:
        ok, satz, befehl = await run_in_threadpool(
            entbannung_service.antworte, db, nummer=nummer, zustand=zustand, antwort=antwort,
            bearbeiter=current_user.username, user_id=current_user.id, server=server)
    except sdb.SpielerseiteDbFehler as f:
        ok, satz, befehl = False, str(f), ""
    if ok:
        audit_service.log_action(
            db, action=entbannung_service.AKTION, user_id=current_user.id,
            server_id=server.id if server is not None else None,
            details=zustand + ": " + nummer.strip().upper()
            + (" | Befehl: " + befehl if befehl else ""))
    if befehl:
        satz = satz + " " + befehl
    push_flash(request, satz, "success" if ok else "error")
    return RedirectResponse(url="/entbannungen", status_code=303)
