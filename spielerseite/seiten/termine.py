"""Der Kalender - ``GET /termine``, öffentlich."""
from __future__ import annotations

import logging

from fastapi import APIRouter
from starlette.requests import Request
from starlette.responses import HTMLResponse

from spielerseite import termine as T
from spielerseite.darstellung import zeige
from spielerseite.datenbank import DatenFehler
from spielerseite.laufzeit import von

log = logging.getLogger("spielerseite.termine")

router = APIRouter()


@router.get("/termine", response_class=HTMLResponse)
def termine(request: Request) -> HTMLResponse:
    laufzeit = von(request)
    try:
        daten = T.lies_termine(laufzeit.oeffentlich,
                               stichzeit=laufzeit.oeffentlich.stichzeit(laufzeit.uhr()),
                               einstellungen=laufzeit.einstellungen)
    except DatenFehler as fehler:
        log.warning("Termine nicht lesbar: %s", fehler.genauer)
        return zeige(request, "termine.html", titel="Termine", daten=None, fehler=fehler.satz)
    return zeige(request, "termine.html", titel="Termine", daten=daten)
