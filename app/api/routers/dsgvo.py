"""DSGVO-Auskunft je Spieler (40g) - nur Super-Admin. Logik: ``dsgvo_service``.

Jede Auskunft braucht eine Bestaetigung (Identitaet des Antragstellers geprueft) und steht
im Audit-Log - mit der Eingabe und der Zahl der Fundstellen, nie mit den Daten selbst.
Geloescht wird hier nichts; die Seite zeigt den Loeschplan als Trockenlauf.

Die Tore stehen in DIESEM Modul und rufen get_current_user_from_session - die
Waechterprobe tests/test_login_barrier.py verfolgt nur Helfer des eigenen Moduls.
"""
from __future__ import annotations

import json

from fastapi import APIRouter, Depends, HTTPException, Request, status
from fastapi.responses import HTMLResponse, RedirectResponse, Response
from sqlalchemy.orm import Session

from app.core.constants import UserRole
from app.core.permissions import has_minimum_role
from app.db.session import get_db
from app.models.user import User
from app.services import audit_service, dsgvo_service
from app.services import freimarken_db_service as fdb
from app.services.auth_service import get_current_user_from_session
from app.services.server_service import get_server_by_id, list_servers_for_user
from app.web.routes.pages import build_context, push_flash, templates

router = APIRouter(include_in_schema=False)


def _tor(request: Request, db: Session) -> User | None:
    user = get_current_user_from_session(request, db)
    if user is None:
        return None
    if not has_minimum_role(user.role, UserRole.SUPER_ADMIN.value):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")
    return user


def _seite(request: Request, db: Session, user: User, *, ergebnis=None, eingabe: str = "",
           server_id: int | None = None, status_code: int = 200):
    server_liste = [s for s in list_servers_for_user(db, user)
                    if getattr(s, "freimarken_enabled", False)]
    return templates.TemplateResponse(
        "dsgvo.html",
        build_context(request, current_user=user, page_title="Datenschutz-Auskunft",
                      server_liste=server_liste, ergebnis=ergebnis, eingabe=eingabe,
                      server_id=server_id),
        status_code=status_code)


@router.get("/dsgvo", response_class=HTMLResponse)
def dsgvo_seite(request: Request, db: Session = Depends(get_db)):
    current_user = _tor(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    return _seite(request, db, current_user)


@router.post("/dsgvo/auskunft")
async def dsgvo_auskunft(request: Request, db: Session = Depends(get_db)):
    current_user = _tor(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    form = await request.form()
    eingabe = str(form.get("eingabe") or "").strip()[:64]
    roh = str(form.get("server_id") or "").strip()
    server = get_server_by_id(db, int(roh)) if roh.isdigit() else None
    if server is None or not getattr(server, "freimarken_enabled", False):
        push_flash(request, "Bitte einen Freimarken-Server waehlen.", "error")
        return RedirectResponse(url="/dsgvo", status_code=303)
    if str(form.get("bestaetigt") or "") != "ja":
        push_flash(request, "Erst bestaetigen, dass die Identitaet des Antragstellers "
                            "geprueft ist.", "error")
        return RedirectResponse(url="/dsgvo", status_code=303)
    try:
        ergebnis = dsgvo_service.auskunft(db, server, eingabe)
    except ValueError as fehler:
        push_flash(request, str(fehler), "error")
        return RedirectResponse(url="/dsgvo", status_code=303)
    except fdb.FreimarkenDbFehler as fehler:
        push_flash(request, "Plugin-Datenbank nicht lesbar: " + str(fehler), "error")
        return RedirectResponse(url="/dsgvo", status_code=303)
    fundstellen = sum(e["zeilen"] for e in ergebnis["plan"])
    als_datei = str(form.get("format") or "") == "json"
    audit_service.log_action(
        db, action=dsgvo_service.AKTION, user_id=current_user.id, server_id=server.id,
        details=("Auskunft" + (" (Datei)" if als_datei else "") + " zu " + eingabe
                 + ": " + str(len(ergebnis["kennungen"])) + " Kennung(en), "
                 + str(fundstellen) + " Zeilen"))
    if als_datei:
        inhalt = json.dumps(ergebnis, ensure_ascii=False, indent=2, default=str)
        return Response(content=inhalt, media_type="application/json",
                        headers={"Content-Disposition": "attachment; filename=auskunft.json",
                                 "Cache-Control": "no-store"})
    return _seite(request, db, current_user, ergebnis=ergebnis, eingabe=eingabe,
                  server_id=server.id)
