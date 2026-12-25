"""Mein Konto: Mailadresse, Passwort, Geraete und Notfallcodes des angemeldeten Benutzers.

Dazu die zwei Adressen, ueber die eine offene Seite erfaehrt, wann sie abgemeldet wird
(static/js/sitzung.js), und die Einstellung dieser Zeit. Was den Zugang selbst aendert -
Adresse, Passwort, Notfallcodes -, verlangt das aktuelle Passwort: Ein kurz unbeaufsichtigter
Rechner soll nicht reichen, um ein Konto zu uebernehmen.
"""
from __future__ import annotations

import threading
from datetime import datetime, timedelta, timezone
from typing import Annotated

from fastapi import APIRouter, Depends, Form, HTTPException, Request
from fastapi.responses import HTMLResponse, JSONResponse, RedirectResponse
from sqlalchemy import func, select
from sqlalchemy.orm import Session

from app.api.routers.auth import setze_geraet
from app.core.constants import UserRole
from app.core.security import verify_password
from app.db.session import get_db
from app.models.security_event import SecurityEvent
from app.models.user import User
from app.services import anmeldung_service as anmeldung
from app.services import audit_service, security_service, user_service
from app.services.auth_service import (
    get_current_user_from_session,
    set_logged_in_session,
    sitzung_von,
)
from app.services.meldung_service import ist_mailadresse
from app.web.routes.pages import build_context, push_flash, templates

router = APIRouter(include_in_schema=False)

FALSCHES_PASSWORT = "konto_password_failed"
VERSUCHE = 8
_IN_PRUEFUNG: set[int] = set()
_RIEGEL = threading.Lock()


def _zurueck() -> RedirectResponse:
    return RedirectResponse(url="/konto", status_code=303)


def _passwort_stimmt(request: Request, db: Session, user: User, passwort: str) -> bool:
    """Prueft das aktuelle Passwort und sagt im Fehlerfall auf der Seite, was los ist."""
    with _RIEGEL:
        # Eine Pruefung je Benutzer zur selben Zeit, sonst zaehlte die Grenze nicht.
        if user.id in _IN_PRUEFUNG:
            push_flash(request, "Das ging zu schnell. Bitte noch einmal.", "error")
            return False
        _IN_PRUEFUNG.add(user.id)
    try:
        return _pruefe_passwort(request, db, user, passwort)
    finally:
        with _RIEGEL:
            _IN_PRUEFUNG.discard(user.id)


def _pruefe_passwort(request: Request, db: Session, user: User, passwort: str) -> bool:
    seit = datetime.now(timezone.utc) - timedelta(minutes=15)
    falsche = db.scalar(select(func.count(SecurityEvent.id)).where(
        SecurityEvent.event_type == FALSCHES_PASSWORT, SecurityEvent.user_id == user.id,
        SecurityEvent.created_at >= seit)) or 0
    if falsche >= VERSUCHE:
        push_flash(request, "Zu viele falsche Passwörter. Versuche es in einer Viertelstunde "
                            "noch einmal.", "error")
        return False
    if verify_password(passwort, user.password_hash):
        return True
    security_service.log_security_event(db, event_type=FALSCHES_PASSWORT, user_id=user.id,
                                        username=user.username,
                                        ip_address=anmeldung.adresse_von(request))
    push_flash(request, "Das aktuelle Passwort stimmt nicht.", "error")
    return False


def _seite(request: Request, db: Session, user: User, **mehr) -> HTMLResponse:
    sitzung, _rest = sitzung_von(request, db)
    wechsel = anmeldung.vorgang(db, request.session.get("mailwechsel"), ("mailwechsel",))
    if wechsel is not None and wechsel.user_id != user.id:
        wechsel = None
    antwort = templates.TemplateResponse(
        request, "konto.html",
        build_context(request, current_user=user, page_title="Mein Konto",
                      geraete=[{"id": g.id, "name": g.name, "ip": g.ip_address or "",
                                "zuletzt": anmeldung.ortszeit(g.zuletzt_am),
                                "vertraut_bis": (anmeldung.ortszeit(g.vertraut_bis)
                                                 if anmeldung.ist_vertraut(g) else ""),
                                "dieses": sitzung is not None and sitzung.geraet_id == g.id}
                               for g in anmeldung.geraete(db, user.id)],
                      wechsel=wechsel.mail if wechsel is not None else "",
                      notfallcodes_uebrig=anmeldung.notfallcodes_uebrig(db, user.id),
                      postfach=anmeldung.postfach_da(db), **mehr))
    antwort.headers["Cache-Control"] = "no-store"
    return antwort


@router.get("/konto", response_class=HTMLResponse)
def konto_page(request: Request, db: Session = Depends(get_db)):
    user = get_current_user_from_session(request, db)
    if user is None:
        return RedirectResponse(url="/login", status_code=303)
    return _seite(request, db, user)


@router.post("/konto/mail")
def mail_aendern(request: Request, mail: Annotated[str, Form()],
                 passwort: Annotated[str, Form()], db: Session = Depends(get_db)):
    user = get_current_user_from_session(request, db)
    if user is None:
        return RedirectResponse(url="/login", status_code=303)
    mail = mail.strip()
    if not _passwort_stimmt(request, db, user, passwort):
        return _zurueck()
    if not ist_mailadresse(mail):
        push_flash(request, "Das ist keine Mailadresse.", "error")
        return _zurueck()
    if not anmeldung.postfach_da(db):
        anmeldung.setze_mail(db, user, mail, bestaetigt=False)
        push_flash(request, "Gespeichert. Bestätigt wird die Adresse bei der ersten Anmeldung "
                            "mit Code.", "success")
        return _zurueck()
    token = anmeldung.beginne_vorgang(db, user, "mailwechsel", mail)
    ok, satz = anmeldung.schicke_code(db, anmeldung.vorgang(db, token, ("mailwechsel",)), user,
                                      request)
    if ok:
        request.session["mailwechsel"] = token
    else:
        push_flash(request, satz, "error")
    return _zurueck()


@router.post("/konto/mail/code")
def mail_bestaetigen(request: Request, code: Annotated[str, Form()],
                     db: Session = Depends(get_db)):
    user = get_current_user_from_session(request, db)
    if user is None:
        return RedirectResponse(url="/login", status_code=303)
    zeile = anmeldung.vorgang(db, request.session.get("mailwechsel"), ("mailwechsel",))
    if zeile is None or zeile.user_id != user.id:
        request.session.pop("mailwechsel", None)
        push_flash(request, "Dieser Code ist abgelaufen. Trag die Adresse noch einmal ein.",
                   "error")
        return _zurueck()
    neu, bisher = zeile.mail, user.mail
    if not anmeldung.pruefe_code(db, zeile, code):
        uebrig = anmeldung.versuche_uebrig(db, zeile)
        if not uebrig:
            request.session.pop("mailwechsel", None)
        push_flash(request, "Der Code stimmt nicht."
                   + ("" if uebrig else " Trag die Adresse noch einmal ein."), "error")
        return _zurueck()
    request.session.pop("mailwechsel", None)
    anmeldung.setze_mail(db, user, neu, bestaetigt=True)
    audit_service.log_action(db, action="konto.mail_geaendert", user_id=user.id,
                             details=f"ip={anmeldung.adresse_von(request)}")
    if bisher and bisher.lower() != neu.lower():
        anmeldung.benachrichtige(db, "mail_geaendert", user, bisher, request)
    push_flash(request, "Die Adresse ist gespeichert. Codes gehen ab jetzt dorthin.", "success")
    return _zurueck()


@router.post("/konto/mail/abbrechen")
def mail_abbrechen(request: Request, db: Session = Depends(get_db)):
    user = get_current_user_from_session(request, db)
    if user is None:
        return RedirectResponse(url="/login", status_code=303)
    request.session.pop("mailwechsel", None)
    return _zurueck()


@router.post("/konto/passwort")
def passwort_aendern(request: Request, passwort: Annotated[str, Form()],
                     neu: Annotated[str, Form()], neu2: Annotated[str, Form()],
                     db: Session = Depends(get_db)):
    user = get_current_user_from_session(request, db)
    if user is None:
        return RedirectResponse(url="/login", status_code=303)
    if neu != neu2:
        push_flash(request, "Die beiden neuen Passwörter sind nicht gleich.", "error")
        return _zurueck()
    if not _passwort_stimmt(request, db, user, passwort):
        return _zurueck()
    try:
        user_service.reset_password(db, user, neu)
    except ValueError as exc:
        push_flash(request, str(exc), "error")
        return _zurueck()
    sitzung, _rest = sitzung_von(request, db)
    antwort = _zurueck()
    anmeldung.melde_ueberall_ab(db, user.id, ausser=sitzung.geraet_id if sitzung else None)
    if sitzung is not None:
        token, geraet = anmeldung.erneuere_sitzung(db, sitzung)
        set_logged_in_session(request, user, token)
        setze_geraet(antwort, geraet)
    audit_service.log_action(db, action="konto.passwort_geaendert", user_id=user.id,
                             details=f"ip={anmeldung.adresse_von(request)}")
    anmeldung.benachrichtige(db, "kennwort_geaendert", user, user.mail, request)
    push_flash(request, "Dein Passwort ist geändert. Alle anderen Geräte sind abgemeldet.",
               "success")
    return antwort


@router.get("/konto/notfallcodes")
def notfallcodes_adresse(request: Request, db: Session = Depends(get_db)):
    """Die Codes gibt es nur als Antwort auf das Formular; wer die Adresse neu laedt oder nach
    dem Anmelden hierher zurueckkommt, landet auf der Kontoseite."""
    if get_current_user_from_session(request, db) is None:
        return RedirectResponse(url="/login", status_code=303)
    return _zurueck()


@router.post("/konto/notfallcodes", response_class=HTMLResponse)
def notfallcodes_erstellen(request: Request, passwort: Annotated[str, Form()],
                           db: Session = Depends(get_db)):
    user = get_current_user_from_session(request, db)
    if user is None:
        return RedirectResponse(url="/login", status_code=303)
    if not _passwort_stimmt(request, db, user, passwort):
        return _zurueck()
    codes = anmeldung.neue_notfallcodes(db, user.id)
    audit_service.log_action(db, action="konto.notfallcodes_erstellt", user_id=user.id,
                             details=f"ip={anmeldung.adresse_von(request)}")
    # Keine Weiterleitung: Die Codes stehen nur in dieser einen Antwort.
    return _seite(request, db, user, neue_codes=codes)


@router.post("/konto/geraete/{geraet_id}/entfernen")
def geraet_entfernen(request: Request, geraet_id: int, db: Session = Depends(get_db)):
    user = get_current_user_from_session(request, db)
    if user is None:
        return RedirectResponse(url="/login", status_code=303)
    if anmeldung.entferne_geraet(db, user.id, geraet_id):
        audit_service.log_action(db, action="konto.geraet_entfernt", user_id=user.id,
                                 details=f"geraet={geraet_id}")
        push_flash(request, "Das Gerät ist abgemeldet und braucht beim nächsten Mal einen Code.",
                   "success")
    return _zurueck()


@router.post("/konto/geraete/andere")
def andere_abmelden(request: Request, db: Session = Depends(get_db)):
    user = get_current_user_from_session(request, db)
    if user is None:
        return RedirectResponse(url="/login", status_code=303)
    sitzung, _rest = sitzung_von(request, db)
    anmeldung.melde_ueberall_ab(db, user.id, ausser=sitzung.geraet_id if sitzung else None)
    audit_service.log_action(db, action="konto.andere_abgemeldet", user_id=user.id)
    push_flash(request, "Alle anderen Geräte sind abgemeldet.", "success")
    return _zurueck()


# ------------------------------------------------------------------ Zeit bis zum Abmelden

@router.get("/api/sitzung")
def sitzung_lesen(request: Request, db: Session = Depends(get_db)):
    """Wie viele Sekunden noch bleiben. Verlaengert nichts (``ist_bedienung``)."""
    if get_current_user_from_session(request, db) is None:
        return JSONResponse(status_code=401, content={"detail": "Not authenticated"})
    _sitzung, rest = sitzung_von(request, db)
    return JSONResponse({"rest": rest}, headers={"Cache-Control": "no-store"})


@router.post("/api/sitzung")
def sitzung_verlaengern(request: Request, db: Session = Depends(get_db)):
    """Das Zeichen der Seite, dass jemand tippt oder klickt."""
    if get_current_user_from_session(request, db) is None:
        return JSONResponse(status_code=401, content={"detail": "Not authenticated"})
    _sitzung, rest = sitzung_von(request, db)
    return JSONResponse({"rest": rest}, headers={"Cache-Control": "no-store"})


@router.post("/settings/abmelden")
def frist_setzen(request: Request, minuten: Annotated[int, Form()],
                 db: Session = Depends(get_db)):
    user = get_current_user_from_session(request, db)
    if user is None:
        return RedirectResponse(url="/login", status_code=303)
    if user.role != UserRole.SUPER_ADMIN.value:
        raise HTTPException(status_code=403, detail="Nur Super Admin darf das einstellen.")
    try:
        anmeldung.setze_frist(db, minuten)
    except ValueError as exc:
        push_flash(request, str(exc), "error")
        return RedirectResponse(url="/settings#sicherheit", status_code=303)
    audit_service.log_action(db, action="settings.abmelden_nach", user_id=user.id,
                             details=f"minuten={minuten}")
    push_flash(request, "Abgemeldet wird ab jetzt nach " + anmeldung.FRISTEN[minuten]
               + " ohne Bedienung.", "success")
    return RedirectResponse(url="/settings#sicherheit", status_code=303)
