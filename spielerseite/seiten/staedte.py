"""Das Städteverzeichnis - ``GET /staedte`` und ``GET /staedte/{nummer}``.

Die Nummer ist ``parzellen.id`` der Stadt. Was nicht nur aus Ziffern besteht, ist keine
Nummer und wird gar nicht erst gefragt (eine 404 ohne Abfrage - und ohne einen Eintrag im
Zwischenspeicher). Eine Nummer ohne aktive Freistadt ist ebenfalls eine 404 mit einem Satz.
"""
from __future__ import annotations

import logging
import re

from fastapi import APIRouter
from starlette.requests import Request
from starlette.responses import HTMLResponse

from spielerseite import staedte as S
from spielerseite.darstellung import zeige
from spielerseite.datenbank import DatenFehler
from spielerseite.laufzeit import von

log = logging.getLogger("spielerseite.staedte")

router = APIRouter()

# Höchstens 18 Ziffern: Mehr passt nicht in BIGINT, und eine längere Zahl ist keine Nummer.
MUSTER_NUMMER = re.compile(r"[0-9]{1,18}")

SATZ_UNBEKANNT = "Diese Freistadt gibt es nicht – oder nicht mehr."


@router.get("/staedte", response_class=HTMLResponse)
def verzeichnis(request: Request) -> HTMLResponse:
    laufzeit = von(request)
    try:
        staedte, gekuerzt = S.lies_verzeichnis(
            laufzeit.oeffentlich, hoechstens=laufzeit.einstellungen.listen_hoechstens,
            stichzeit=laufzeit.oeffentlich.stichzeit(laufzeit.uhr()),
            einstellungen=laufzeit.einstellungen)
    except DatenFehler as fehler:
        log.warning("Staedteverzeichnis nicht lesbar: %s", fehler.genauer)
        return zeige(request, "staedte.html", titel="Freistädte", staedte=[],
                     gekuerzt=False, fehler=fehler.satz)
    return zeige(request, "staedte.html", titel="Freistädte", staedte=staedte,
                 gekuerzt=gekuerzt)


@router.get("/staedte/{nummer}", response_class=HTMLResponse)
def stadt(request: Request, nummer: str) -> HTMLResponse:
    if not MUSTER_NUMMER.fullmatch(nummer):
        return _unbekannt(request)
    laufzeit = von(request)
    try:
        daten = S.lies_stadt(laufzeit.oeffentlich, int(nummer),
                             hoechstens=laufzeit.einstellungen.listen_hoechstens,
                             stichzeit=laufzeit.oeffentlich.stichzeit(laufzeit.uhr()),
                             einstellungen=laufzeit.einstellungen)
    except DatenFehler as fehler:
        log.warning("Stadt nicht lesbar: %s", fehler.genauer)
        return zeige(request, "stadt.html", titel="Freistadt", stadt=None,
                     fehler=fehler.satz)
    if daten is None:
        return _unbekannt(request)
    return zeige(request, "stadt.html", titel=daten["name"], stadt=daten)


def _unbekannt(request: Request) -> HTMLResponse:
    return zeige(request, "fehler.html", titel="Nicht gefunden", status_code=404,
                 satz=SATZ_UNBEKANNT)
