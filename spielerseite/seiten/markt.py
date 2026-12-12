"""Der Markt von außen - ``GET /markt`` und ``GET /markt?ware=<gegenstand>``, öffentlich."""
from __future__ import annotations

import logging

from fastapi import APIRouter
from starlette.requests import Request
from starlette.responses import HTMLResponse

from spielerseite import markt as M
from spielerseite.darstellung import zeige
from spielerseite.datenbank import DatenFehler
from spielerseite.laufzeit import von

log = logging.getLogger("spielerseite.markt")

router = APIRouter()


@router.get("/markt", response_class=HTMLResponse)
def markt(request: Request, ware: str = "") -> HTMLResponse:
    laufzeit = von(request)
    gesucht = M.gesucht_aus(ware)
    try:
        daten = M.lies_markt(laufzeit.oeffentlich, gesucht,
                             hoechstens=laufzeit.einstellungen.listen_hoechstens,
                             einstellungen=laufzeit.einstellungen)
    except DatenFehler as fehler:
        log.warning("Markt nicht lesbar: %s", fehler.genauer)
        return zeige(request, "markt.html", titel="Markt", markt=None, eingabe=gesucht,
                     fehler=fehler.satz)
    return zeige(request, "markt.html", titel="Markt", markt=daten, eingabe=gesucht)
