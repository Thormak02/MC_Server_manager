"""Die Bundesprojekte - ``GET /bundesprojekte``, oeffentlich."""
from __future__ import annotations

import logging

from fastapi import APIRouter
from starlette.requests import Request
from starlette.responses import HTMLResponse

from spielerseite import bundesprojekte as B
from spielerseite.darstellung import zeige
from spielerseite.datenbank import DatenFehler
from spielerseite.laufzeit import von

log = logging.getLogger("spielerseite.bundesprojekte")

router = APIRouter()


@router.get("/bundesprojekte", response_class=HTMLResponse)
def bundesprojekte(request: Request) -> HTMLResponse:
    laufzeit = von(request)
    try:
        daten = B.lies_projekte(laufzeit.oeffentlich, einstellungen=laufzeit.einstellungen)
    except DatenFehler as fehler:
        log.warning("Bundesprojekte nicht lesbar: %s", fehler.genauer)
        return zeige(request, "bundesprojekte.html", titel="Bundesprojekte", laufend=[],
                     geschichte=[], fehler=fehler.satz)
    return zeige(request, "bundesprojekte.html", titel="Bundesprojekte",
                 laufend=daten["laufend"], geschichte=daten["geschichte"])
