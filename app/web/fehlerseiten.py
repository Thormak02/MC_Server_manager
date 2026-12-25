"""Verstaendliche Fehlerseiten - aber nur dort, wo ein Mensch eine Seite aufruft.

Skripte, ``/api/`` und die Proben erwarten weiter JSON mit ``detail``; sie bekommen es
unveraendert. Eine Seite ist es, wenn der Browser ein Dokument laedt (``Sec-Fetch-Dest``)
oder, bei aelteren Browsern, ausdruecklich HTML verlangt.
"""
from __future__ import annotations

import logging

from fastapi import FastAPI, Request
from fastapi.exception_handlers import (
    http_exception_handler,
    request_validation_exception_handler,
)
from fastapi.exceptions import RequestValidationError
from fastapi.responses import HTMLResponse, JSONResponse, Response
from starlette.exceptions import HTTPException

LOG = logging.getLogger("fehlerseite")

# Titel und Satz je Statuscode.
TEXTE: dict[int, tuple[str, str]] = {
    400: ("Das hat so nicht geklappt", "Der Manager konnte mit der Eingabe nichts anfangen."),
    401: ("Bitte melde dich an", "Diese Seite siehst du erst nach der Anmeldung."),
    403: ("Dafür fehlt dir das Recht",
          "Dein Konto darf das nicht. Ein Super Admin kann es unter Benutzer freigeben."),
    404: ("Das gibt es hier nicht",
          "Vielleicht wurde es gelöscht oder umbenannt, oder die Adresse hat einen Tippfehler."),
    405: ("Diese Adresse ist keine Seite",
          "Dahinter steckt ein Knopf. Geh zurück und benutze ihn dort."),
    409: ("Das geht gerade nicht", "Es läuft schon etwas anderes. Versuche es gleich noch einmal."),
    413: ("Die Datei ist zu groß", "Der Manager nimmt sie so nicht an."),
    422: ("Eine Angabe fehlt oder passt nicht",
          "Geh zurück und prüfe das Formular. Deine Eingaben stehen meist noch da."),
    500: ("Da ist etwas schiefgelaufen",
          "Der Fehler steht im Protokoll des Managers. Versuche es noch einmal; bleibt er, "
          "sag dem Betreiber Bescheid."),
}
# Englische Saetze aus den Routen, die nicht mehr sagen als der Titel.
_FLOSKELN = {"not found", "forbidden", "server not found", "method not allowed",
             "not authenticated", "bad request", "internal server error", "unauthorized"}


def ist_seitenaufruf(request: Request) -> bool:
    if request.url.path.startswith(("/api/", "/static/")):
        return False
    ziel = request.headers.get("sec-fetch-dest")
    if ziel:
        return ziel == "document"
    return "text/html" in request.headers.get("accept", "")


def _benutzer(request: Request):
    """Fuer die Seitenleiste. Ohne Datenbank oder Sitzung kommt die Seite eben ohne sie."""
    try:
        from app.db.session import SessionLocal
        from app.services.auth_service import get_current_user_from_session

        with SessionLocal() as db:
            user = get_current_user_from_session(request, db)
            if user is not None:
                db.expunge(user)
            return user
    except Exception:  # noqa: BLE001 - eine Fehlerseite darf nicht selbst scheitern
        return None


def seite(request: Request, code: int, detail: object = "", *, mit_leiste: bool = True) -> Response:
    from app.web.routes.pages import templates

    titel, satz = TEXTE.get(code) or TEXTE[500 if code >= 500 else 400]
    genauer = detail.strip() if isinstance(detail, str) else ""
    if genauer.lower().rstrip(".") in _FLOSKELN:
        genauer = ""
    return templates.TemplateResponse(
        request, "fehler.html",
        {"request": request, "current_user": _benutzer(request) if mit_leiste else None,
         "flash": None, "role_labels": _rollen(), "page_title": titel, "code": code,
         "satz": satz, "genauer": genauer},
        status_code=code)


def _rollen() -> dict[str, str]:
    from app.core.constants import ROLE_LABELS

    return ROLE_LABELS


def richte_ein(app: FastAPI) -> None:
    @app.exception_handler(HTTPException)
    async def _http(request: Request, exc: HTTPException) -> Response:
        if not ist_seitenaufruf(request) or exc.status_code < 400:
            return await http_exception_handler(request, exc)
        antwort = seite(request, exc.status_code, exc.detail)
        antwort.headers.update(exc.headers or {})
        return antwort

    @app.exception_handler(RequestValidationError)
    async def _pruefung(request: Request, exc: RequestValidationError) -> Response:
        if not ist_seitenaufruf(request):
            return await request_validation_exception_handler(request, exc)
        return seite(request, 422)

    @app.exception_handler(Exception)
    async def _alles(request: Request, exc: Exception) -> Response:
        # Starlette wirft den Fehler danach weiter - er landet also im Protokoll.
        if ist_seitenaufruf(request):
            try:
                return seite(request, 500, mit_leiste=False)
            except Exception:  # noqa: BLE001
                LOG.exception("Fehlerseite nicht darstellbar")
                return HTMLResponse("<h1>Da ist etwas schiefgelaufen</h1>", status_code=500)
        return JSONResponse({"detail": "Internal Server Error"}, status_code=500)
