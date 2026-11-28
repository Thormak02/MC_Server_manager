"""Kopfzeilen und Same-Origin-Prüfung - für JEDE Antwort und JEDEN POST.

Beides sind reine ASGI-Schichten um die ganze App. So gelten sie auch für statische
Dateien, für 404-Seiten, für die 403-Absage der Herkunftsprüfung und für den Notfall
eines Programmfehlers - nicht nur für die Routen, an die jemand gedacht hat.

SAME-ORIGIN FÜR JEDEN POST, AUCH VOR DER ANMELDUNG
Der Manager prüft nur, wenn eine Sitzung besteht. Hier ist schon die Code-Eingabe ein
POST ohne Sitzung - ungeprüft ließe sie sich von einer fremden Seite aus auslösen
(Login-CSRF: Der Besucher säße danach in einer fremden Sitzung). Darum:

- Trägt die Anfrage ``Origin``, muss es GENAU die eingestellte Herkunft sein
  (``FMS_ADRESSE``). ``Origin: null`` passt auf nichts.
- Fehlt ``Origin``, muss der ``Referer`` von dort stammen.
- Fehlt beides, gibt es 403.
Verglichen wird mit der Einstellung, nicht mit der Adresse der Anfrage: Hinter Caddy
käme sonst ``http`` gegen ``https``.
"""
from __future__ import annotations

import logging
from collections.abc import Iterable

from starlette.datastructures import Headers, MutableHeaders
from starlette.responses import PlainTextResponse
from starlette.types import ASGIApp, Message, Receive, Scope, Send

from spielerseite.einstellungen import herkunft_von

log = logging.getLogger("spielerseite")

CSP = "default-src 'self'; frame-ancestors 'none'; form-action 'self'; base-uri 'none'"

GRUNDKOPF = (
    ("Content-Security-Policy", CSP),
    ("X-Content-Type-Options", "nosniff"),
    ("Referrer-Policy", "same-origin"),
)

PRIVAT = "private, no-store"

SICHERE_METHODEN = frozenset({"GET", "HEAD", "OPTIONS"})

SATZ_FREMD = ("Diese Anfrage kam nicht von dieser Seite – öffne die Seite neu und schick "
              "das Formular von dort ab.")
SATZ_PROGRAMMFEHLER = ("Auf der Seite ist ein Fehler aufgetreten – versuch es gleich "
                       "noch einmal.")


def herkunft_passt(origin: str | None, referer: str | None, erwartet: str) -> bool:
    if origin is not None:
        return herkunft_von(origin) == erwartet
    if referer:
        return herkunft_von(referer) == erwartet
    return False


class GleicheHerkunft:
    """Weist jeden POST (jede nicht sichere Methode) ab, der nicht von hier kommt."""

    def __init__(self, app: ASGIApp, *, herkunft: str) -> None:
        self.app = app
        self.herkunft = herkunft

    async def __call__(self, scope: Scope, receive: Receive, send: Send) -> None:
        if scope["type"] == "http" and scope["method"].upper() not in SICHERE_METHODEN:
            kopf = Headers(scope=scope)
            if not herkunft_passt(kopf.get("origin"), kopf.get("referer"), self.herkunft):
                await PlainTextResponse(SATZ_FREMD, status_code=403)(scope, receive, send)
                return
        await self.app(scope, receive, send)


class Kopfzeilen:
    """Setzt die Sicherheitskopfzeilen auf jede Antwort; private Seiten werden nie
    zwischengespeichert. Fängt einen Programmfehler ab, damit auch dessen Antwort die
    Kopfzeilen trägt und kein Innenleben zeigt."""

    def __init__(self, app: ASGIApp, *, private_pfade: Iterable[str]) -> None:
        self.app = app
        self.privat = frozenset(private_pfade)

    async def __call__(self, scope: Scope, receive: Receive, send: Send) -> None:
        if scope["type"] != "http":
            await self.app(scope, receive, send)
            return
        privat = scope["path"] in self.privat
        gestartet = False

        async def senden(nachricht: Message) -> None:
            nonlocal gestartet
            if nachricht["type"] == "http.response.start":
                gestartet = True
                kopf = MutableHeaders(scope=nachricht)
                for name, wert in GRUNDKOPF:
                    kopf[name] = wert
                if privat:
                    kopf["Cache-Control"] = PRIVAT
            await send(nachricht)

        try:
            await self.app(scope, receive, senden)
        except Exception:  # noqa: BLE001 - die Antwort darf nie ohne Kopfzeilen gehen
            log.exception("Programmfehler bei %s %s", scope.get("method"), scope.get("path"))
            if not gestartet:
                await PlainTextResponse(SATZ_PROGRAMMFEHLER, status_code=500)(
                    scope, receive, senden)
