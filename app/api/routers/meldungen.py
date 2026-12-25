"""Einstellungen -> Sicherheit (Postfach, Mails des Managers) und -> Meldungen. Super-Admin.

Ueber das eine Postfach gehen auch die Mails des Shops, und der oeffnet nur mit einem geprueften:
Jede Aenderung hier nimmt "Postfach bereit" zurueck. Wieder bereit macht es die Testmail auf der
Shop-Seite (/shop/meldeweg/test).
"""
from __future__ import annotations

import secrets
from typing import Annotated

from fastapi import APIRouter, Depends, Form, HTTPException, Request
from fastapi.concurrency import run_in_threadpool
from fastapi.responses import HTMLResponse, RedirectResponse
from sqlalchemy.orm import Session

from app.core.constants import UserRole
from app.db.session import get_db
from app.services import audit_service, benachrichtigung_service, meldung_service, shop_service
from app.services.auth_service import get_current_user_from_session
from app.web.routes.pages import build_context, push_flash, templates

router = APIRouter(include_in_schema=False)


def _super_admin(request: Request, db: Session):
    user = get_current_user_from_session(request, db)
    if user is not None and user.role != UserRole.SUPER_ADMIN.value:
        raise HTTPException(status_code=403, detail="Nur ein Super Admin darf das einstellen.")
    return user


def _zurueck(request: Request, reiter: str, satz: str, art: str = "success") -> RedirectResponse:
    push_flash(request, satz, art)
    return RedirectResponse(url="/settings#" + reiter, status_code=303)


async def _nicht_mehr_bereit() -> str:
    """Leer = zurueckgenommen. Scheitert es, hielte die Seite den Shop mit einem ungeprueften
    Postfach offen - das sagt der Satz dann."""
    ok, grund = await run_in_threadpool(shop_service.setze_postfach_bereit, False)
    return "" if ok else " Postfach bereit ließ sich nicht zurücknehmen: " + grund


@router.post("/settings/postfach")
async def postfach(request: Request, db: Session = Depends(get_db)):
    user = _super_admin(request, db)
    if user is None:
        return RedirectResponse(url="/login", status_code=303)
    form = await request.form()
    werte = {feld: str(form.get(feld) or "") for feld in meldung_service.FELDER if feld in form}
    try:
        geaendert, satz = meldung_service.speichere(db, werte)
    except meldung_service.MeldewegFehler as fehler:
        return _zurueck(request, "sicherheit", str(fehler), "error")
    if geaendert:
        satz += await _nicht_mehr_bereit() or (
            " Das Postfach hat sich geändert: Der Shop braucht dafür eine neue Testmail, du "
            "sendest sie auf der Shop-Seite.")
    audit_service.log_action(db, action=shop_service.AKTION_MELDEWEG, user_id=user.id,
                             details="gespeichert, postfach geaendert="
                                     + ("ja" if geaendert else "nein"))
    return _zurueck(request, "sicherheit", satz)


@router.post("/settings/geheimnis")
async def geheimnis(request: Request, db: Session = Depends(get_db)):
    """Kennwort des Postfachs, Kanal oder Token eintragen. Der Klartext geht nur an den Dienst."""
    user = _super_admin(request, db)
    if user is None:
        return RedirectResponse(url="/login", status_code=303)
    form = await request.form()
    name = str(form.get("name") or "")
    reiter = "meldungen" if name.startswith("ntfy") else "sicherheit"
    loeschen = str(form.get("loeschen") or "") == "true"
    if not loeschen and not str(form.get("wert") or "").strip():
        # Leer hiesse fuer den Dienst "entfernen" - und dann ginge keine Mail mehr hinaus.
        return _zurueck(request, reiter, "Das Feld war leer, es bleibt beim bisherigen Eintrag.",
                        "error")
    try:
        maske = meldung_service.setze_geheimnis(
            db, name, "" if loeschen else str(form.get("wert") or ""))
    except meldung_service.MeldewegFehler as fehler:
        return _zurueck(request, reiter, str(fehler), "error")
    satz = "Entfernt." if not maske else "Gespeichert: " + maske
    if name == "smtp_kennwort":
        satz += await _nicht_mehr_bereit() or (
            " Der Shop braucht jetzt eine neue Testmail, du sendest sie auf der Shop-Seite."
            if maske else "")
    audit_service.log_action(db, action=shop_service.AKTION_MELDEWEG, user_id=user.id,
                             details=name + (" entfernt" if not maske else " gesetzt"))
    return _zurueck(request, reiter, satz)


@router.post("/settings/mailname")
def mailname(request: Request, name: Annotated[str, Form()] = "", db: Session = Depends(get_db)):
    user = _super_admin(request, db)
    if user is None:
        return RedirectResponse(url="/login", status_code=303)
    try:
        gilt = meldung_service.setze_absender_manager(db, name)
    except meldung_service.MeldewegFehler as fehler:
        return _zurueck(request, "sicherheit", str(fehler), "error")
    audit_service.log_action(db, action="settings.mailname", user_id=user.id, details=gilt)
    return _zurueck(request, "sicherheit", "Die Mails des Managers kommen jetzt von „" + gilt + "“.")


@router.post("/settings/mailtest")
async def mailtest(request: Request, db: Session = Depends(get_db)):
    """Eine Testmail des Managers an die eigene Adresse - mit Ergebnis sofort."""
    user = _super_admin(request, db)
    if user is None:
        return RedirectResponse(url="/login", status_code=303)
    if not user.mail:
        return _zurueck(request, "sicherheit",
                        "Bei deinem Konto steht noch keine Mailadresse (Mein Konto).", "error")
    ok, satz = await run_in_threadpool(
        meldung_service.sende_mail, db, user.mail, "Testmail vom Server-Manager",
        "Diese Mail hast du im Manager unter Einstellungen, Sicherheit angefordert.\n\n"
        "Kommt sie an, kommen auch die Codes für die Anmeldung an.\n")
    return _zurueck(request, "sicherheit",
                    "Testmail an dich gesendet. Überprüfe auch deinen Spam-Ordner." if ok else satz,
                    "success" if ok else "error")


@router.post("/settings/meldungen")
async def meldungen(request: Request, db: Session = Depends(get_db)):
    user = _super_admin(request, db)
    if user is None:
        return RedirectResponse(url="/login", status_code=303)
    form = await request.form()
    try:
        meldung_service.speichere(db, {"an": str(form.get("an") or ""),
                                       "ntfy_server": str(form.get("ntfy_server") or "")})
    except meldung_service.MeldewegFehler as fehler:
        return _zurueck(request, "meldungen", str(fehler), "error")
    benachrichtigung_service.speichere(db, {str(w) for w in form.getlist("an_bei")})
    audit_service.log_action(db, action="settings.meldungen", user_id=user.id,
                             details=" ".join(sorted(str(w) for w in form.getlist("an_bei"))))
    # Ein angehakter Weg, den es nicht gibt, waere eine stille Luecke.
    werte = meldung_service.einstellungen(db)
    gewaehlt = {str(w).rpartition(".")[2] for w in form.getlist("an_bei")}
    fehlt = []
    if "mail" in gewaehlt and not (werte["an"] and werte["postfach_eingerichtet"]):
        fehlt.append("Mails kommen noch nicht an: Es fehlt "
                     + ("das Postfach (Sicherheit)." if werte["an"] else "die Adresse."))
    if "handy" in gewaehlt and not werte["ntfy_eingerichtet"]:
        fehlt.append("Aufs Handy geht noch nichts: Verbinde es unten.")
    return _zurueck(request, "meldungen", " ".join(["Meldungen gespeichert.", *fehlt]),
                    "info" if fehlt else "success")


@router.post("/settings/handy", response_class=HTMLResponse)
def handy_verbinden(request: Request, db: Session = Depends(get_db)):
    """Einen neuen, nicht erratbaren Kanal anlegen und EINMAL zeigen.

    Der Kanalname ist das Geheimnis: Wer ihn kennt, liest mit. Darum erzeugt ihn der Manager,
    und darum steht er nur in dieser einen Antwort - weder im Cookie noch im Protokoll.
    """
    user = _super_admin(request, db)
    if user is None:
        return RedirectResponse(url="/login", status_code=303)
    kanal = "mcsm-" + secrets.token_urlsafe(18)
    try:
        meldung_service.setze_geheimnis(db, "ntfy_kanal", kanal)
    except meldung_service.MeldewegFehler as fehler:
        return _zurueck(request, "meldungen", str(fehler), "error")
    audit_service.log_action(db, action="settings.handy", user_id=user.id, details="neuer Kanal")
    server = str(meldung_service.einstellungen(db)["ntfy_server"])
    antwort = templates.TemplateResponse(
        request, "handy_verbinden.html",
        build_context(request, current_user=user, page_title="Handy verbinden", kanal=kanal,
                      server=server, eigener_server=server != meldung_service.STANDARD_NTFY,
                      link="ntfy://" + server.removeprefix("https://") + "/" + kanal))
    antwort.headers["Cache-Control"] = "no-store"
    return antwort


@router.post("/settings/handy/trennen")
def handy_trennen(request: Request, db: Session = Depends(get_db)):
    user = _super_admin(request, db)
    if user is None:
        return RedirectResponse(url="/login", status_code=303)
    meldung_service.setze_geheimnis(db, "ntfy_kanal", "")
    audit_service.log_action(db, action="settings.handy", user_id=user.id, details="getrennt")
    return _zurueck(request, "meldungen", "Aufs Handy geht nichts mehr.")


@router.post("/settings/meldungen/test")
async def testmeldung(request: Request, db: Session = Depends(get_db)):
    user = _super_admin(request, db)
    if user is None:
        return RedirectResponse(url="/login", status_code=303)
    ok, satz = await run_in_threadpool(meldung_service.melde, "Testmeldung vom Server-Manager",
                                       "So kommen die Meldungen des Managers bei dir an.", db=db)
    return _zurueck(request, "meldungen", satz, "success" if ok else "error")
