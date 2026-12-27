"""Zwei kleine Schichten um die Anmeldung, je an EINER Stelle fuer alle Routen."""
from __future__ import annotations

from urllib.parse import quote, urlsplit

from starlette.datastructures import Headers, MutableHeaders

from app.services.anmeldung_service import sicheres_ziel


class RuecksprungMiddleware:
    """Schickt eine Route jemanden zu ``/login``, merkt sich die Adresse, woher er kam.

    Rund dreissig Routen antworten ohne Anmeldung mit ``303 /login``. Hier bekommt jede davon
    ``?weiter=`` angehaengt: bei einer Seite ihre eigene Adresse, bei einem Formular die der
    Seite, auf der es stand. Liegt innerhalb der SessionMiddleware.
    """

    def __init__(self, app):
        self.app = app

    async def __call__(self, scope, receive, send):
        if scope["type"] != "http" or scope["path"].startswith(("/login", "/logout")):
            await self.app(scope, receive, send)
            return

        async def antworte(nachricht):
            if nachricht["type"] == "http.response.start" and nachricht["status"] in (302, 303):
                kopf = MutableHeaders(raw=nachricht["headers"])
                if kopf.get("location") == "/login":
                    ziel = sicheres_ziel(_herkunft(scope))
                    if ziel:
                        kopf["location"] = "/login?weiter=" + quote(ziel, safe="/")
                    if scope["method"] not in ("GET", "HEAD") and "session" in scope:
                        scope["session"]["_flash"] = {
                            "message": "Du warst nicht mehr angemeldet. Deine letzte Eingabe "
                                       "wurde nicht ausgeführt.", "kind": "error"}
            await send(nachricht)

        await self.app(scope, receive, antworte)


def _herkunft(scope) -> str:
    kopf = Headers(scope=scope)
    if scope["method"] in ("GET", "HEAD"):
        if kopf.get("sec-fetch-mode") not in (None, "navigate"):
            return ""
        if scope["path"] == "/dashboard" and not kopf.get("referer"):
            # Frisch geoeffnet (Adresszeile, Lesezeichen, App): kein Ziel, sondern der Anfang.
            # Dann darf static/js/login.js die zuletzt benutzte Seite einsetzen.
            return ""
        abfrage = scope.get("query_string", b"").decode("latin-1")
        pfad = quote(scope["path"], safe="/:@!$&'()*+,;=~")
        return pfad + ("?" + abfrage if abfrage else "")
    try:
        seite = urlsplit(kopf.get("referer", ""))
    except ValueError:
        return ""
    if not seite.netloc or seite.netloc.lower() != kopf.get("host", "").lower():
        return ""
    return seite.path + ("?" + seite.query if seite.query else "")


class SichereCookiesMiddleware:
    """Ueber https bekommt jedes Cookie ``Secure``. Fest einschalten geht nicht: Am Server-PC
    und im Heimnetz laeuft der Manager ueber http, dort verwuerfe der Browser sie."""

    def __init__(self, app):
        self.app = app

    async def __call__(self, scope, receive, send):
        if scope["type"] != "http" or scope.get("scheme") != "https":
            await self.app(scope, receive, send)
            return

        async def antworte(nachricht):
            if nachricht["type"] == "http.response.start":
                nachricht["headers"] = [
                    (name, wert + b"; Secure") if name.lower() == b"set-cookie"
                    and b"; secure" not in wert.lower() else (name, wert)
                    for name, wert in nachricht["headers"]]
            await send(nachricht)

        await self.app(scope, receive, antworte)
