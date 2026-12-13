"""Chronik und Wirtschaftsbericht - ``GET /chronik`` und ``GET /chronik/wirtschaft``, beide
öffentlich."""
from __future__ import annotations

import logging

from fastapi import APIRouter
from starlette.requests import Request
from starlette.responses import HTMLResponse

from spielerseite import chronik as C
from spielerseite import wirtschaft as W
from spielerseite.darstellung import zeige
from spielerseite.datenbank import DatenFehler
from spielerseite.laufzeit import von

log = logging.getLogger("spielerseite.chronik")

router = APIRouter()


@router.get("/chronik", response_class=HTMLResponse)
def chronik(request: Request) -> HTMLResponse:
    laufzeit = von(request)
    try:
        monate, gekuerzt, siege_gekuerzt = C.lies_chronik(
            laufzeit.oeffentlich, einstellungen=laufzeit.einstellungen)
    except DatenFehler as fehler:
        log.warning("Chronik nicht lesbar: %s", fehler.genauer)
        return zeige(request, "chronik.html", titel="Chronik", monate=[], gekuerzt=False,
                     siege_gekuerzt=False, fehler=fehler.satz)
    return zeige(request, "chronik.html", titel="Chronik", monate=monate, gekuerzt=gekuerzt,
                 hoechstens=laufzeit.einstellungen.chronik_eintraege,
                 siege_gekuerzt=siege_gekuerzt, siege=laufzeit.einstellungen.chronik_siege)


@router.get("/chronik/wirtschaft", response_class=HTMLResponse)
def wirtschaft(request: Request) -> HTMLResponse:
    laufzeit = von(request)
    try:
        daten = W.lies_bericht(laufzeit.oeffentlich, jetzt=laufzeit.uhr(),
                               einstellungen=laufzeit.einstellungen)
    except DatenFehler as fehler:
        log.warning("Wirtschaftsbericht nicht lesbar: %s", fehler.genauer)
        return zeige(request, "wirtschaft.html", titel="Wirtschaft", daten=None,
                     fehler=fehler.satz)
    return zeige(request, "wirtschaft.html", titel="Wirtschaft", daten=daten)
