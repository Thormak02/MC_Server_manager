"""Das Auftragsbrett - ``GET /auftragsbrett``, öffentlich."""
from __future__ import annotations

import logging

from fastapi import APIRouter
from starlette.requests import Request
from starlette.responses import HTMLResponse

from spielerseite import auftragsbrett as A
from spielerseite.darstellung import zeige
from spielerseite.datenbank import DatenFehler
from spielerseite.laufzeit import von

log = logging.getLogger("spielerseite.auftragsbrett")

router = APIRouter()


@router.get("/auftragsbrett", response_class=HTMLResponse)
def auftragsbrett(request: Request) -> HTMLResponse:
    laufzeit = von(request)
    try:
        auftraege, gekuerzt = A.lies_auftraege(
            laufzeit.oeffentlich, stichzeit=laufzeit.oeffentlich.stichzeit(laufzeit.uhr()),
            hoechstens=laufzeit.einstellungen.listen_hoechstens)
    except DatenFehler as fehler:
        log.warning("Auftragsbrett nicht lesbar: %s", fehler.genauer)
        return zeige(request, "auftragsbrett.html", titel="Auftragsbrett", auftraege=[],
                     gekuerzt=False, fehler=fehler.satz)
    return zeige(request, "auftragsbrett.html", titel="Auftragsbrett", auftraege=auftraege,
                 gekuerzt=gekuerzt)
