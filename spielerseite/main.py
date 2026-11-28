"""Einstieg der Spielerseite: ``uvicorn spielerseite.main:app`` auf 127.0.0.1:8001.

Die App-Fabrik ist die des Managers OHNE dessen Lebenslauf: kein Serverstart, kein
Gateway, kein Stoppen von Prozessen - die Seite ist öffentlich und darf fast nichts
(Plan 12b.1). Ihr eigener Lebenslauf legt nur die eigenen Tabellen an; scheitert das
(Datenbank aus, Zugangsdatei fehlt), startet die Seite trotzdem und versucht es beim
ersten Gebrauch erneut.

Keine API-Doku: ``/docs``, ``/redoc`` und ``/openapi.json`` gibt es nicht.

Die Kommandozeile des Prozesses darf das Muster des Managers (``app`` Punkt ``main``)
nicht enthalten - dessen Stopp- und Neustartwege beenden jeden passenden Prozess.
``spielerseite.main`` trifft es nicht.
"""
from __future__ import annotations

import logging
from contextlib import asynccontextmanager
from pathlib import Path
from typing import AsyncIterator

from fastapi import FastAPI
from starlette.concurrency import run_in_threadpool
from starlette.exceptions import HTTPException as StarletteHTTPException
from starlette.requests import Request
from starlette.responses import Response
from starlette.staticfiles import StaticFiles

from spielerseite import seiten
from spielerseite.bremse import Bremse
from spielerseite.darstellung import baue_vorlagen, zeige
from spielerseite.datenbank import DatenFehler, Datenquelle, Quelle
from spielerseite.einstellungen import Einstellungen
from spielerseite.laufzeit import Laufzeit
from spielerseite.sicherheit import GleicheHerkunft, Kopfzeilen
from spielerseite.sitzung import Sitzungen
from spielerseite.uhr import Uhr, systemuhr

log = logging.getLogger("spielerseite")

STATISCH = Path(__file__).resolve().parent / "statisch"

# Seiten mit den Daten EINES Spielers: nie zwischenspeichern (Cache-Control private,
# no-store). Die Code-Eingabe und das Abmelden setzen bzw. löschen das Sitzungscookie.
PRIVATE_PFADE = ("/profil", "/meldungen", "/verknuepfen", "/abmelden")


def create_app(einstellungen: Einstellungen | None = None, *, quelle: Quelle | None = None,
               uhr: Uhr | None = None) -> FastAPI:
    einstellungen = einstellungen or Einstellungen()
    uhr = uhr or systemuhr
    eigene_quelle = quelle is None
    if quelle is None:
        quelle = Datenquelle(einstellungen, uhr=uhr)

    @asynccontextmanager
    async def lebenslauf(_app: FastAPI) -> AsyncIterator[None]:
        richte_ein = getattr(quelle, "richte_ein", None)
        if callable(richte_ein):
            try:
                await run_in_threadpool(richte_ein)
            except DatenFehler as fehler:
                log.warning("Eigene Tabellen nicht angelegt (spaeter erneut): %s",
                            fehler.genauer)
        yield
        verwirf = getattr(quelle, "verwirf", None)
        if eigene_quelle and callable(verwirf):
            verwirf()

    app = FastAPI(title=einstellungen.seitenname, docs_url=None, redoc_url=None,
                  openapi_url=None, lifespan=lebenslauf)
    app.state.laufzeit = Laufzeit(
        einstellungen=einstellungen,
        quelle=quelle,
        uhr=uhr,
        bremse=Bremse(fenster_sekunden=einstellungen.bremse_fenster_sekunden,
                      je_adresse=einstellungen.bremse_je_adresse,
                      gesamt=einstellungen.bremse_gesamt,
                      adressen_hoechstens=einstellungen.bremse_adressen_hoechstens,
                      uhr=uhr),
        sitzungen=Sitzungen(quelle, einstellungen, uhr),
        vorlagen=baue_vorlagen(einstellungen),
    )

    app.mount("/statisch", StaticFiles(directory=str(STATISCH)), name="statisch")
    for router in seiten.ALLE:
        app.include_router(router)

    @app.exception_handler(StarletteHTTPException)
    async def http_fehler(request: Request, fehler: StarletteHTTPException) -> Response:
        if fehler.status_code == 404:
            return zeige(request, "fehler.html", titel="Nicht gefunden", status_code=404,
                         satz="Diese Seite gibt es nicht – vielleicht hilft die "
                              "Navigation oben weiter.")
        if fehler.status_code == 405:
            return zeige(request, "fehler.html", titel="Nicht erlaubt", status_code=405,
                         satz="So lässt sich diese Seite nicht aufrufen.")
        return zeige(request, "fehler.html", titel="Fehler", status_code=fehler.status_code,
                     satz="Diese Anfrage kann die Seite nicht beantworten.")

    # Die zuletzt angemeldete Schicht liegt aussen: Kopfzeilen umschliessen alles,
    # auch die 403-Absage der Herkunftsprüfung.
    app.add_middleware(GleicheHerkunft, herkunft=einstellungen.herkunft)
    app.add_middleware(Kopfzeilen, private_pfade=PRIVATE_PFADE)
    return app


app = create_app()
