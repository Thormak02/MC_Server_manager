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

EIN GRÖSSTER KÖRPER FÜR JEDEN POST
Nach der Herkunft prüft dieselbe Schicht die Größe des Körpers: höchstens
``HOECHSTER_KOERPER`` Bytes, sonst 413 mit der Fehlerseite - bevor eine Route oder der
Formparser ihn sieht. Ein zu großes ``Content-Length`` wird abgewiesen, ohne ein Byte zu
lesen. Ohne Angabe (chunked) liest die Schicht den Körper selbst, bricht ab, sobald er
die Grenze überschreitet, und reicht ihn sonst unverändert weiter. Aus dem Formparser
heraus ginge das nicht: FastAPI macht aus jedem Fehler beim Lesen ein 400. Das ist die
EINE Grenze; das Caddyfile setzt keine zweite, sonst verdeckt die eine die andere.
"""
from __future__ import annotations

import logging
from collections.abc import Iterable

from starlette.datastructures import Headers, MutableHeaders
from starlette.requests import Request
from starlette.responses import PlainTextResponse
from starlette.types import ASGIApp, Message, Receive, Scope, Send

from spielerseite.aufraeumen import _stelle
from spielerseite.darstellung import zeige
from spielerseite.einstellungen import herkunft_von

log = logging.getLogger("spielerseite")

CSP = "default-src 'self'; frame-ancestors 'none'; form-action 'self'; base-uri 'none'"

GRUNDKOPF = (
    ("Content-Security-Policy", CSP),
    ("X-Content-Type-Options", "nosniff"),
    ("Referrer-Policy", "same-origin"),
)

PRIVAT = "private, no-store"
# Bilder unter /statisch/bilder/ dürfen Browser und Caddy einen Tag lang behalten.
BILD_PFAD = "/statisch/bilder/"
BILD_CACHE = "public, max-age=86400"

SICHERE_METHODEN = frozenset({"GET", "HEAD", "OPTIONS"})

# Der größte Körper, den die Seite annimmt. Die Code-Eingabe braucht unter 100 Byte, das
# größte Formular (die Bestellung, shop_uebersicht.html) mit allen Feldern voll und jedem
# Zeichen als %XX unter 1.500 (test_shop.py rechnet es nach). Ohne Grenze läse der
# Formparser jeden Körper ganz ein: urlencoded rechnet er quadratisch im Eventloop,
# Dateiteile legt er auf die Platte - auf dem Rechner, den sich die Seite mit Datenbank und
# Spielserver teilt.
HOECHSTER_KOERPER = 4096

SATZ_FREMD = ("Diese Anfrage kam nicht von dieser Seite – öffne die Seite neu und schick "
              "das Formular von dort ab.")
SATZ_PROGRAMMFEHLER = ("Auf der Seite ist ein Fehler aufgetreten – versuch es gleich "
                       "noch einmal.")
SATZ_ZU_GROSS = ("Diese Anfrage ist zu groß für die Seite – schick das Formular so ab, wie "
                 "die Seite es zeigt.")


def herkunft_passt(origin: str | None, referer: str | None, erwartet: str) -> bool:
    if origin is not None:
        return herkunft_von(origin) == erwartet
    if referer:
        return herkunft_von(referer) == erwartet
    return False


def _angegebene_laenge(wert: str | None) -> int | None:
    """Das ``Content-Length`` als Zahl - oder None, wenn es fehlt oder keine Zahl ist (dann
    zählt die Schicht selbst)."""
    if wert is None:
        return None
    try:
        return int(wert)
    except ValueError:
        return None


async def _lies_begrenzt(receive: Receive) -> tuple[list[Message], bool]:
    """Die Nachrichten des Körpers bis zu seinem Ende - und ob er in die Grenze passt.
    Gelesen wird nur bis zum ersten Byte über der Grenze."""
    nachrichten: list[Message] = []
    gelesen = 0
    while True:
        nachricht = await receive()
        nachrichten.append(nachricht)
        if nachricht["type"] != "http.request":
            return nachrichten, True          # etwa http.disconnect: die App sieht es selbst
        gelesen += len(nachricht.get("body", b""))
        if gelesen > HOECHSTER_KOERPER:
            return nachrichten, False
        if not nachricht.get("more_body", False):
            return nachrichten, True


def _wiedergabe(nachrichten: list[Message], receive: Receive) -> Receive:
    """Gibt die schon gelesenen Nachrichten der Reihe nach heraus, danach das Original."""
    vorrat = list(nachrichten)

    async def empfange() -> Message:
        if vorrat:
            return vorrat.pop(0)
        return await receive()

    return empfange


class GleicheHerkunft:
    """Weist jeden POST (jede nicht sichere Methode) ab, der nicht von hier kommt - und
    jeden, dessen Körper größer ist als ``HOECHSTER_KOERPER``."""

    def __init__(self, app: ASGIApp, *, herkunft: str) -> None:
        self.app = app
        self.herkunft = herkunft

    async def __call__(self, scope: Scope, receive: Receive, send: Send) -> None:
        if scope["type"] == "http" and scope["method"].upper() not in SICHERE_METHODEN:
            kopf = Headers(scope=scope)
            if not herkunft_passt(kopf.get("origin"), kopf.get("referer"), self.herkunft):
                await PlainTextResponse(SATZ_FREMD, status_code=403)(scope, receive, send)
                return
            laenge = _angegebene_laenge(kopf.get("content-length"))
            if laenge is not None and laenge > HOECHSTER_KOERPER:
                await _zu_gross(scope, receive, send)
                return
            nachrichten, passt = await _lies_begrenzt(receive)
            if not passt:
                await _zu_gross(scope, receive, send)
                return
            receive = _wiedergabe(nachrichten, receive)
        await self.app(scope, receive, send)


async def _zu_gross(scope: Scope, receive: Receive, send: Send) -> None:
    antwort = zeige(Request(scope), "fehler.html", titel="Zu groß", status_code=413,
                    satz=SATZ_ZU_GROSS)
    await antwort(scope, receive, send)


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
        bild = scope["path"].startswith(BILD_PFAD)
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
                elif bild and nachricht["status"] in (200, 304):
                    kopf["Cache-Control"] = BILD_CACHE
            await send(nachricht)

        try:
            await self.app(scope, receive, senden)
        except Exception as fehler:  # noqa: BLE001 - die Antwort darf nie ohne Kopfzeilen gehen
            # Nur Art und Stelle, weder die Meldung noch ein Traceback: Trüge die Ausnahme
            # einen Wert (etwa eine Adresse, die die Bremse als Schlüssel führt), stünde er
            # sonst im Protokoll. Statt des Pfads (er wäre ein Seitenaufruf) die Schablone der
            # Route, die FastAPI beim Routing in den scope legt - ohne Route kein Pfad.
            schablone = getattr(scope.get("route"), "path", None)
            log.error("Programmfehler bei %s %s: %s bei %s", scope.get("method"),
                      schablone if isinstance(schablone, str) else "(keine Route)",
                      type(fehler).__name__, _stelle(fehler))
            if not gestartet:
                await PlainTextResponse(SATZ_PROGRAMMFEHLER, status_code=500)(
                    scope, receive, senden)
