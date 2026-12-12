"""Das Team-Wiki im Manager (/wiki).

RECHTE
* Lesen, Suchen, Versionen ansehen: ab Moderator. View-Only sieht nichts (403).
* Anlegen, Bearbeiten, Loeschen, Wiederherstellen, Import: ab Admin.

Die Inhalte liegen in der Manager-Datenbank und nicht im Repo (das ist oeffentlich).
Die Tore stehen in DIESEM Modul und rufen get_current_user_from_session - die
Waechterprobe tests/test_login_barrier.py verfolgt nur Helfer des eigenen Moduls.
"""
from __future__ import annotations

from fastapi import APIRouter, Depends, HTTPException, Request, status
from fastapi.responses import HTMLResponse, RedirectResponse
from sqlalchemy.orm import Session

from app.core.constants import UserRole
from app.core.permissions import has_minimum_role
from app.db.session import get_db
from app.models.user import User
from app.services import audit_service
from app.services import wiki_service as ws
from app.services.auth_service import get_current_user_from_session
from app.services.wiki_markdown import rendern
from app.web.routes.pages import build_context, push_flash, templates

router = APIRouter(include_in_schema=False)


def _tor(request: Request, db: Session, mindestens: str) -> User | None:
    """``None`` heisst "nicht angemeldet" (Umleitung auf /login), 403 "zu niedrige Rolle"."""
    user = get_current_user_from_session(request, db)
    if user is None:
        return None
    if not has_minimum_role(user.role, mindestens):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")
    return user


def _fuer_lesen(request: Request, db: Session) -> User | None:
    return _tor(request, db, UserRole.MODERATOR.value)


def _fuer_bearbeiten(request: Request, db: Session) -> User | None:
    return _tor(request, db, UserRole.ADMIN.value)


def _darf_bearbeiten(user: User) -> bool:
    return has_minimum_role(user.role, UserRole.ADMIN.value)


def _zurueck(request: Request, satz: str, art: str, ziel: str) -> RedirectResponse:
    push_flash(request, satz, art)
    return RedirectResponse(url=ziel, status_code=303)


def _seite_oder_404(db: Session, slug: str, *, auch_geloescht: bool = False):
    seite = ws.hole(db, slug)
    if seite is None or (seite.geloescht_am is not None and not auch_geloescht):
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Not found")
    return seite


def _audit(db: Session, aktion: str, user: User, details: str) -> None:
    audit_service.log_action(db, action=aktion, user_id=user.id, details=details[:500])


# ------------------------------------------------------------------- Lesen

@router.get("/wiki", response_class=HTMLResponse)
def wiki_start(request: Request, db: Session = Depends(get_db)):
    current_user = _fuer_lesen(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    suche = str(request.query_params.get("q") or "")[:100]
    kategorie = str(request.query_params.get("kategorie") or "")
    if kategorie not in ws.KATEGORIEN:
        kategorie = ""
    darf = _darf_bearbeiten(current_user)
    seiten = ws.liste(db, suche=suche, kategorie=kategorie)
    geloescht = [s for s in ws.liste(db, mit_geloeschten=True) if s.geloescht_am] if darf else []
    return templates.TemplateResponse(
        "wiki.html",
        build_context(request, current_user=current_user, page_title="Team-Wiki",
                      seiten=seiten, suche=suche, kategorie=kategorie,
                      kategorien=ws.KATEGORIEN, darf_bearbeiten=darf, geloescht=geloescht,
                      ausschnitt=ws.ausschnitt, import_ordner=ws.ORDNER_NAME),
    )


@router.get("/wiki/seite/{slug}", response_class=HTMLResponse)
def wiki_seite(slug: str, request: Request, db: Session = Depends(get_db)):
    current_user = _fuer_lesen(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    darf = _darf_bearbeiten(current_user)
    seite = _seite_oder_404(db, slug, auch_geloescht=darf)
    return templates.TemplateResponse(
        "wiki_seite.html",
        build_context(request, current_user=current_user, page_title=seite.titel,
                      seite=seite, html_inhalt=rendern(seite.inhalt), darf_bearbeiten=darf,
                      fassung=None,
                      neue_fassung=darf and ws.neue_fassung_verfuegbar(db, seite)),
    )


@router.get("/wiki/seite/{slug}/versionen", response_class=HTMLResponse)
def wiki_versionen(slug: str, request: Request, db: Session = Depends(get_db)):
    current_user = _fuer_lesen(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    seite = _seite_oder_404(db, slug, auch_geloescht=_darf_bearbeiten(current_user))
    return templates.TemplateResponse(
        "wiki_versionen.html",
        build_context(request, current_user=current_user, page_title="Versionen",
                      seite=seite, versionen=ws.versionen(db, seite),
                      darf_bearbeiten=_darf_bearbeiten(current_user)),
    )


@router.get("/wiki/seite/{slug}/versionen/{nummer}", response_class=HTMLResponse)
def wiki_fassung(slug: str, nummer: int, request: Request, db: Session = Depends(get_db)):
    current_user = _fuer_lesen(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    darf = _darf_bearbeiten(current_user)
    seite = _seite_oder_404(db, slug, auch_geloescht=darf)
    fassung = ws.version(db, seite, nummer)
    if fassung is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Not found")
    return templates.TemplateResponse(
        "wiki_seite.html",
        build_context(request, current_user=current_user, page_title=fassung.titel,
                      seite=seite, html_inhalt=rendern(fassung.inhalt), darf_bearbeiten=darf,
                      fassung=fassung),
    )


# ------------------------------------------------------------------- Schreiben

def _editor(request: Request, user: User, *, seite=None, werte: dict | None = None,
            fehler: str = "", status_code: int = 200):
    return templates.TemplateResponse(
        "wiki_bearbeiten.html",
        build_context(request, current_user=user,
                      page_title="Seite bearbeiten" if seite else "Neue Seite",
                      seite=seite, werte=werte or {}, fehler=fehler,
                      kategorien=ws.KATEGORIEN),
        status_code=status_code,
    )


@router.get("/wiki/neu", response_class=HTMLResponse)
def wiki_neu(request: Request, db: Session = Depends(get_db)):
    current_user = _fuer_bearbeiten(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    kategorie = str(request.query_params.get("kategorie") or "")
    return _editor(request, current_user, werte={"kategorie": kategorie})


@router.post("/wiki/neu")
async def wiki_neu_speichern(request: Request, db: Session = Depends(get_db)):
    current_user = _fuer_bearbeiten(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    form = await request.form()
    werte = {k: str(form.get(k) or "") for k in ("slug", "titel", "kategorie", "inhalt")}
    try:
        seite = ws.anlegen(db, slug=werte["slug"], titel=werte["titel"],
                           kategorie=werte["kategorie"], inhalt=werte["inhalt"],
                           autor=current_user.username)
    except ws.WikiFehler as fehler:
        db.rollback()
        return _editor(request, current_user, werte=werte, fehler=str(fehler),
                       status_code=400)
    _audit(db, ws.AKTION_ANGELEGT, current_user, "angelegt: " + seite.slug)
    return _zurueck(request, "Seite angelegt.", "success", "/wiki/seite/" + seite.slug)


@router.get("/wiki/seite/{slug}/bearbeiten", response_class=HTMLResponse)
def wiki_bearbeiten(slug: str, request: Request, db: Session = Depends(get_db)):
    current_user = _fuer_bearbeiten(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    seite = _seite_oder_404(db, slug)
    return _editor(request, current_user, seite=seite,
                   werte={"titel": seite.titel, "kategorie": seite.kategorie,
                          "inhalt": seite.inhalt, "basis_version": seite.version})


@router.post("/wiki/seite/{slug}/bearbeiten")
async def wiki_bearbeiten_speichern(slug: str, request: Request, db: Session = Depends(get_db)):
    current_user = _fuer_bearbeiten(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    seite = _seite_oder_404(db, slug)
    form = await request.form()
    # Waehrend des Wartens auf das Formular kann ein anderer Admin gespeichert haben:
    # frisch lesen, sonst prueft aendern() basis_version gegen eine veraltete Kopie.
    db.refresh(seite)
    werte = {k: str(form.get(k) or "") for k in ("titel", "kategorie", "inhalt", "basis_version")}
    try:
        basis = int(werte["basis_version"] or 0)
    except ValueError:
        basis = -1
    try:
        geaendert = ws.aendern(db, seite, titel=werte["titel"], kategorie=werte["kategorie"],
                               inhalt=werte["inhalt"], autor=current_user.username,
                               basis_version=basis)
    except ws.WikiFehler as fehler:
        db.rollback()
        return _editor(request, current_user, seite=seite, werte=werte, fehler=str(fehler),
                       status_code=400)
    if not geaendert:
        return _zurueck(request, "Keine Aenderung.", "info", "/wiki/seite/" + slug)
    _audit(db, ws.AKTION_GEAENDERT, current_user, f"geaendert: {slug} (Fassung {seite.version})")
    return _zurueck(request, "Gespeichert.", "success", "/wiki/seite/" + slug)


@router.post("/wiki/seite/{slug}/loeschen")
def wiki_loeschen(slug: str, request: Request, db: Session = Depends(get_db)):
    current_user = _fuer_bearbeiten(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    seite = _seite_oder_404(db, slug)
    try:
        if not ws.loeschen(db, seite, current_user.username):
            return _zurueck(request, "Die Seite war schon geloescht.", "info", "/wiki")
    except ws.WikiFehler as fehler:
        return _zurueck(request, str(fehler), "error", "/wiki/seite/" + slug)
    _audit(db, ws.AKTION_GELOESCHT, current_user, "geloescht: " + slug)
    return _zurueck(request, "Seite geloescht. Wiederherstellen geht unten auf der Wiki-Startseite.",
                    "success", "/wiki")


@router.post("/wiki/seite/{slug}/wiederherstellen")
def wiki_wiederherstellen(slug: str, request: Request, db: Session = Depends(get_db)):
    current_user = _fuer_bearbeiten(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    seite = _seite_oder_404(db, slug, auch_geloescht=True)
    try:
        if not ws.wiederherstellen(db, seite, current_user.username):
            return _zurueck(request, "Die Seite war nicht geloescht.", "info",
                            "/wiki/seite/" + slug)
    except ws.WikiFehler as fehler:
        return _zurueck(request, str(fehler), "error", "/wiki/seite/" + slug)
    _audit(db, ws.AKTION_WIEDERHERGESTELLT, current_user, "wiederhergestellt: " + slug)
    return _zurueck(request, "Seite wiederhergestellt.", "success", "/wiki/seite/" + slug)


@router.post("/wiki/seite/{slug}/versionen/{nummer}/tilgen")
def wiki_fassung_tilgen(slug: str, nummer: int, request: Request, db: Session = Depends(get_db)):
    """Den Text einer alten Fassung endgueltig leeren (nur Admin). Das Audit nennt Seite
    und Nummer, nie den getilgten Text."""
    current_user = _fuer_bearbeiten(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    seite = _seite_oder_404(db, slug, auch_geloescht=True)
    ziel = "/wiki/seite/" + slug + "/versionen"
    try:
        getilgt = ws.fassung_tilgen(db, seite, nummer)
    except ws.WikiFehler as fehler:
        db.rollback()
        return _zurueck(request, str(fehler), "error", ziel)
    if not getilgt:
        return _zurueck(request, f"Fassung {nummer} war schon getilgt.", "info", ziel)
    _audit(db, ws.AKTION_GETILGT, current_user, f"Fassung {nummer} getilgt: {slug}")
    return _zurueck(request, f"Fassung {nummer} getilgt.", "success", ziel)


@router.post("/wiki/import")
def wiki_import(request: Request, db: Session = Depends(get_db)):
    current_user = _fuer_bearbeiten(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    ergebnis = ws.importieren(db, ws.import_ordner(), current_user.username)
    angelegt, vorhanden, fehler = (ergebnis["angelegt"], ergebnis["vorhanden"],
                                   ergebnis["fehler"])
    if angelegt:
        _audit(db, ws.AKTION_IMPORT, current_user, "importiert: " + ", ".join(angelegt))
    satz = f"Import: {len(angelegt)} angelegt, {len(vorhanden)} schon vorhanden (unveraendert)."
    # [E41] Unbearbeitete Seiten zieht der Import nach; bearbeitete melden eine neue Fassung.
    if ergebnis["nachgezogen"]:
        satz += " Nachgezogen: " + ", ".join(ergebnis["nachgezogen"]) + "."
    if ergebnis["neue_fassung"]:
        satz += (" Neue Fassung verfuegbar (vom Team bearbeitet, nicht ueberschrieben): "
                 + ", ".join(ergebnis["neue_fassung"]) + ".")
    if fehler:
        satz += " Fehler: " + "; ".join(fehler[:5])
    return _zurueck(request, satz, "error" if fehler else "success", "/wiki")
