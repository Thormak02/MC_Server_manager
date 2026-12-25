"""Datei-Vorlage eines Templates an einem BESTEHENDEN Server anwenden.

Zwei Schritte und nie einer: GET zeigt, was sich aendern wuerde (je Datei Werte bzw.
Unterschied), POST schreibt - aber nur mit Haekchen "bestaetigt" und nur, solange die
Dateien noch so aussehen wie in der Vorschau (``stand``). Rechte wie bei den Templates:
nur Super-Admins.
"""

from __future__ import annotations

from typing import Annotated

from fastapi import APIRouter, Depends, Form, HTTPException, Request, status
from fastapi.responses import HTMLResponse, RedirectResponse
from sqlalchemy.orm import Session

from app.core.constants import UserRole
from app.db.session import get_db
from app.services import audit_service, datei_vorlage_service, template_service
from app.services.auth_service import get_current_user_from_session
from app.services.server_service import get_server_by_id
from app.web.routes.pages import build_context, push_flash, templates

router = APIRouter(include_in_schema=False)

_LAEUFT = {"starting", "running", "stopping", "restarting"}


def _require_super_admin(request: Request, db: Session):
    user = get_current_user_from_session(request, db)
    if user is None:
        return None
    if user.role != UserRole.SUPER_ADMIN.value:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")
    return user


def _server_oder_404(db: Session, server_id: int):
    server = get_server_by_id(db, server_id)
    if server is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Server not found")
    return server


def _template_id(roh: str | None) -> int | None:
    text = (roh or "").strip()
    return int(text) if text.isdigit() else None


@router.get("/servers/{server_id}/vorlage", response_class=HTMLResponse)
def vorlage_seite(
    request: Request,
    server_id: int,
    template_id: str | None = None,
    db: Session = Depends(get_db),
):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    server = _server_oder_404(db, server_id)

    alle = template_service.list_templates(db)
    gewaehlt_id = _template_id(template_id)
    if gewaehlt_id is None and template_id is None:
        standard = template_service.get_default_template(db, server.server_type)
        gewaehlt_id = standard.id if standard else None
    template = template_service.get_template(db, gewaehlt_id) if gewaehlt_id else None

    plan: list[dict] = []
    stand = ""
    fehler = ""
    dateien: dict[str, str] = {}
    if template is not None:
        dateien = datei_vorlage_service.vorlage_dateien(db, template)
        try:
            plan = datei_vorlage_service.plane(server, dateien)
            stand = datei_vorlage_service.stand_von(plan)
        except (OSError, datei_vorlage_service.DateiVorlageFehler) as exc:
            fehler = str(exc)

    return templates.TemplateResponse(
        request,
        "server_vorlage.html",
        build_context(
            request,
            current_user=current_user,
            page_title=f"Vorlage anwenden - {server.name}",
            server=server,
            alle_templates=alle,
            template=template,
            plan=plan,
            stand=stand,
            fehler=fehler,
            hat_dateien=bool(dateien),
            hat_aenderungen=any(e["status"] != "gleich" for e in plan),
            laeuft=(server.status or "") in _LAEUFT,
        ),
    )


@router.post("/servers/{server_id}/vorlage")
def vorlage_anwenden(
    request: Request,
    server_id: int,
    template_id: Annotated[str, Form()],
    stand: Annotated[str, Form()],
    bestaetigt: Annotated[str | None, Form()] = None,
    dateien: Annotated[list[str], Form()] = [],  # noqa: B006 - FastAPI kopiert den Standard
    db: Session = Depends(get_db),
):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    server = _server_oder_404(db, server_id)
    tid = _template_id(template_id)
    zurueck = f"/servers/{server.id}/vorlage" + (f"?template_id={tid}" if tid else "")

    template = template_service.get_template(db, tid) if tid else None
    if template is None:
        push_flash(request, "Vorlage nicht gefunden.", "error")
        return RedirectResponse(url=f"/servers/{server.id}/vorlage", status_code=303)
    if not bestaetigt:
        push_flash(request, "Bitte die Vorschau prüfen und das Anwenden bestätigen.", "error")
        return RedirectResponse(url=zurueck, status_code=303)
    auswahl = {d for d in dateien if d}
    if not auswahl:
        push_flash(request, "Keine Datei ausgewählt - nichts geändert.", "error")
        return RedirectResponse(url=zurueck, status_code=303)

    try:
        geschrieben, warnungen = datei_vorlage_service.wende_an(
            server,
            datei_vorlage_service.vorlage_dateien(db, template),
            auswahl=auswahl,
            erwarteter_stand=stand,
        )
    except (OSError, datei_vorlage_service.DateiVorlageFehler) as exc:
        push_flash(request, f"Vorlage nicht angewendet: {exc}", "error")
        return RedirectResponse(url=zurueck, status_code=303)

    from app.services import explorer_service

    explorer_service.merke_aenderung(db, server, geschrieben)
    audit_service.log_action(
        db,
        action="server.template_files_apply",
        user_id=current_user.id,
        server_id=server.id,
        details=f"template={template.name} dateien={','.join(geschrieben) or '-'}",
    )
    teile = []
    if geschrieben:
        teile.append("Vorlage '" + template.name + "' angewendet: " + ", ".join(geschrieben) + ".")
    else:
        teile.append("Nichts zu ändern.")
    if warnungen:
        teile.append(" | ".join(warnungen))
    if (server.status or "") in _LAEUFT:
        teile.append("Der Server läuft - die Änderungen wirken nach einem Neustart.")
    push_flash(request, " ".join(teile), "error" if warnungen else "success")
    return RedirectResponse(url=zurueck, status_code=303)
