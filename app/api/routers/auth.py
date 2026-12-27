"""Anmelden und Abmelden. Was gilt und warum, steht in ``anmeldung_service``.

Zwischen Passwort und Code ist noch niemand angemeldet: Die Sitzung traegt dann nur das Token
des Vorgangs (``anmeldung``) und das Ziel danach (``weiter``), aber keine ``user_id``.
"""
from typing import Annotated
from urllib.parse import quote

from fastapi import APIRouter, Depends, Form, Request
from fastapi.responses import HTMLResponse, RedirectResponse
from sqlalchemy.orm import Session

from app.db.session import get_db
from app.models.user import User
from app.services import anmeldung_service as anmeldung
from app.services import audit_service, security_service
from app.services.auth_service import (
    authenticate_credentials,
    clear_session,
    get_current_user_from_session,
    set_logged_in_session,
    sitzung_von,
    touch_last_login,
)
from app.services.meldung_service import absender_manager, ist_mailadresse
from app.web.routes.pages import build_context, push_flash, templates


router = APIRouter(include_in_schema=False)

ZWECKE = ("geraet", "mail")


def _zur_anmeldung(weiter: str = "") -> RedirectResponse:
    return RedirectResponse(url="/login" + ("?weiter=" + quote(weiter, safe="/") if weiter else ""),
                            status_code=303)


def setze_geraet(antwort, token: str) -> None:
    antwort.set_cookie(anmeldung.cookie_geraet(), token, httponly=True, samesite="lax",
                       max_age=anmeldung.GERAET_TAGE * 86400)


def _melde_an(request: Request, db: Session, user: User, *, weg: str) -> RedirectResponse:
    """Fertig angemeldet. ``weg`` sagt im Protokoll, was neben dem Passwort galt."""
    weiter = anmeldung.sicheres_ziel(request.session.get("weiter"))
    token, geraet = anmeldung.starte_sitzung(db, request, user,
                                             bestaetigt=weg in ("mailcode", "notfallcode"))
    set_logged_in_session(request, user, token)
    touch_last_login(db, user)
    adresse = anmeldung.adresse_von(request)
    security_service.record_login_success(db, user_id=user.id, username=user.username,
                                          ip_address=adresse)
    audit_service.log_action(db, action="auth.login_success", user_id=user.id,
                             details=f"ip={adresse} weg={weg}")
    antwort = RedirectResponse(url=weiter or "/dashboard", status_code=303)
    setze_geraet(antwort, geraet)
    return antwort


@router.get("/login", response_class=HTMLResponse)
def login_page(
    request: Request,
    weiter: str = "",
    db: Session = Depends(get_db),
):
    # "Zurueck zur Anmeldung" auf der Code-Seite: Das Ziel steht noch in der Sitzung.
    ziel = (anmeldung.sicheres_ziel(weiter)
            or anmeldung.sicheres_ziel(request.session.get("weiter")))
    if get_current_user_from_session(request, db):
        return RedirectResponse(url=ziel or "/dashboard", status_code=303)
    return templates.TemplateResponse(
        request,
        "login.html",
        build_context(request, page_title="Anmelden", weiter=ziel),
    )


@router.post("/login")
def login_action(
    request: Request,
    username: Annotated[str, Form()],
    password: Annotated[str, Form()],
    weiter: Annotated[str, Form()] = "",
    db: Session = Depends(get_db),
):
    name = username.strip()
    ziel = anmeldung.sicheres_ziel(weiter)
    adresse = anmeldung.adresse_von(request)
    vor_ort = anmeldung.ist_vor_ort(request)
    if not name or not password:
        push_flash(request, "Benutzername oder Passwort stimmt nicht.", "error")
        return _zur_anmeldung(ziel)
    wer = {"username": name, "ip_address": adresse,
           "bekannt": vor_ort or anmeldung.kennt_geraet(db, request, name)}
    allowed, reason = security_service.beginne_versuch(db, **wer)
    if not allowed:
        security_service.log_security_event(db, event_type="login_blocked", username=name,
                                            ip_address=adresse, details=reason)
        audit_service.log_action(db, action="auth.login_blocked_rate_limit",
                                 details=f"username={name} ip={adresse}")
        push_flash(request, reason or "Die Anmeldung ist gerade gesperrt.", "error")
        return _zur_anmeldung(ziel)

    try:
        user = authenticate_credentials(db, name, password)
        if user is None:
            security_service.record_login_failed(
                db, username=name, ip_address=adresse,
                details=security_service.BEKANNT if wer["bekannt"] else None)
    finally:
        security_service.beende_versuch(**wer)
    if user is None:
        audit_service.log_action(db, action="auth.login_failed",
                                 details=f"username={name} ip={adresse}")
        push_flash(request, "Benutzername oder Passwort stimmt nicht.", "error")
        return _zur_anmeldung(ziel)

    if not user.is_active:
        security_service.log_security_event(db, event_type="login_blocked_inactive",
                                            user_id=user.id, username=user.username,
                                            ip_address=adresse)
        audit_service.log_action(db, action="auth.login_blocked_inactive", user_id=user.id,
                                 details=f"ip={adresse}")
        push_flash(request, "Dieser Benutzer ist gesperrt.", "error")
        return _zur_anmeldung(ziel)

    clear_session(request)
    request.session["weiter"] = ziel
    if anmeldung.ist_vertraut(anmeldung.geraet_von(db, request, user.id)):
        return _melde_an(request, db, user, weg="geraet")
    if vor_ort:
        return _melde_an(request, db, user, weg="server-pc")
    if not anmeldung.postfach_da(db):
        return _melde_an(request, db, user, weg="ohne-postfach")

    if not user.mail:
        request.session["anmeldung"] = anmeldung.beginne_vorgang(db, user, "mail")
        return RedirectResponse(url="/login/mail", status_code=303)
    token = anmeldung.beginne_vorgang(db, user, "geraet", user.mail)
    request.session["anmeldung"] = token
    ok, satz = anmeldung.schicke_code(db, anmeldung.vorgang(db, token, ZWECKE), user, request)
    if not ok:
        push_flash(request, satz, "error")
    return RedirectResponse(url="/login/code", status_code=303)


def _offen(request: Request, db: Session):
    """``(Vorgang, Benutzer)`` der halben Anmeldung - oder ``(None, None)``."""
    zeile = anmeldung.vorgang(db, request.session.get("anmeldung"), ZWECKE)
    user = db.get(User, zeile.user_id) if zeile is not None else None
    if user is None or not user.is_active:
        return None, None
    return zeile, user


def _verfallen(request: Request) -> RedirectResponse:
    weiter = anmeldung.sicheres_ziel(request.session.get("weiter"))
    clear_session(request)
    push_flash(request, "Diese Anmeldung ist abgelaufen. Bitte melde dich noch einmal an.",
               "error")
    return _zur_anmeldung(weiter)


@router.get("/login/mail", response_class=HTMLResponse)
def mail_page(request: Request, db: Session = Depends(get_db)):
    """Wer noch keine Adresse hinterlegt hat, tut es nach dem Passwort."""
    zeile, user = _offen(request, db)
    if zeile is None:
        return _verfallen(request)
    if user.mail:
        return RedirectResponse(url="/login/code", status_code=303)
    return templates.TemplateResponse(
        request, "login_mail.html",
        build_context(request, page_title="Mailadresse hinterlegen", mail=zeile.mail))


@router.post("/login/mail")
def mail_action(request: Request, mail: Annotated[str, Form()], db: Session = Depends(get_db)):
    zeile, user = _offen(request, db)
    if zeile is None:
        return _verfallen(request)
    if user.mail or zeile.zweck != "mail":
        return RedirectResponse(url="/login/code", status_code=303)
    mail = mail.strip()
    if not ist_mailadresse(mail):
        push_flash(request, "Das ist keine Mailadresse.", "error")
        return RedirectResponse(url="/login/mail", status_code=303)
    # Der Code an die vorige Adresse darf diese hier nicht bestaetigen.
    zeile.mail = mail
    zeile.code_hash = ""
    db.commit()
    ok, satz = anmeldung.schicke_code(db, zeile, user, request)
    if not ok:
        push_flash(request, satz, "error")
        return RedirectResponse(url="/login/mail", status_code=303)
    return RedirectResponse(url="/login/code", status_code=303)


@router.get("/login/code", response_class=HTMLResponse)
def code_page(request: Request, db: Session = Depends(get_db)):
    zeile, user = _offen(request, db)
    if zeile is None:
        return _verfallen(request)
    if not zeile.mail:
        return RedirectResponse(url="/login/mail", status_code=303)
    return templates.TemplateResponse(
        request, "login_code.html",
        build_context(request, page_title="Code eingeben", mail=anmeldung.verdecke(zeile.mail),
                      minuten=anmeldung.CODE_MINUTEN, tage=anmeldung.GERAET_TAGE,
                      neue_adresse=zeile.zweck == "mail", absender=absender_manager(db)))


@router.post("/login/code")
def code_action(request: Request, code: Annotated[str, Form()], db: Session = Depends(get_db)):
    zeile, user = _offen(request, db)
    if zeile is None:
        return _verfallen(request)
    zweck, mail = zeile.zweck, zeile.mail
    art = anmeldung.pruefe_code(db, zeile, code)
    adresse = anmeldung.adresse_von(request)
    if not art:
        security_service.log_security_event(db, event_type="login_code_failed", user_id=user.id,
                                            username=user.username, ip_address=adresse)
        uebrig = anmeldung.versuche_uebrig(db, zeile)
        if not uebrig:
            return _verfallen(request)
        push_flash(request, "Der Code stimmt nicht. Noch " + (
            "ein Versuch." if uebrig == 1 else str(uebrig) + " Versuche."), "error")
        return RedirectResponse(url="/login/code", status_code=303)
    if art == "mail" and zweck == "mail":
        # Hat inzwischen jemand anders die erste Adresse hinterlegt, gilt jene.
        db.refresh(user)
        if user.mail:
            return _verfallen(request)
        anmeldung.setze_mail(db, user, mail, bestaetigt=True)
        audit_service.log_action(db, action="auth.mail_hinterlegt", user_id=user.id,
                                 details=f"ip={adresse}")
    elif art == "mail" and user.mail == mail and user.mail_bestaetigt_am is None:
        anmeldung.setze_mail(db, user, mail, bestaetigt=True)
    antwort = _melde_an(request, db, user, weg="mailcode" if art == "mail" else "notfallcode")
    if art == "notfall":
        anmeldung.benachrichtige(db, "notfallcode", user, user.mail, request)
        push_flash(request, "Mit einem Notfallcode angemeldet. Übrig sind noch "
                   + str(anmeldung.notfallcodes_uebrig(db, user.id)) + ".", "info")
    return antwort


@router.post("/login/code/neu")
def neuer_code_action(request: Request, db: Session = Depends(get_db)):
    zeile, user = _offen(request, db)
    if zeile is None:
        return _verfallen(request)
    if not zeile.mail:
        return RedirectResponse(url="/login/mail", status_code=303)
    ok, satz = anmeldung.schicke_code(db, zeile, user, request)
    push_flash(request, "Ein neuer Code ist unterwegs. Der alte gilt nicht mehr." if ok else satz,
               "success" if ok else "error")
    return RedirectResponse(url="/login/code", status_code=303)


@router.post("/logout")
def logout_action(
    request: Request,
    db: Session = Depends(get_db),
):
    current_user = get_current_user_from_session(request, db)
    if current_user:
        audit_service.log_action(
            db,
            action="auth.logout",
            user_id=current_user.id,
        )
        sitzung, _rest = sitzung_von(request, db)
        if sitzung is not None:
            anmeldung.beende_sitzung(db, sitzung)
    clear_session(request)
    push_flash(request, "Du bist abgemeldet.", "info")
    return RedirectResponse(url="/login", status_code=303)
