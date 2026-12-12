"""Bannliste und Teamliste - ``GET /bannliste`` und ``GET /team``, beide öffentlich."""
from __future__ import annotations

import logging

from fastapi import APIRouter
from starlette.requests import Request
from starlette.responses import HTMLResponse

from spielerseite import aushang as A
from spielerseite.darstellung import zeige
from spielerseite.datenbank import DatenFehler
from spielerseite.laufzeit import von

log = logging.getLogger("spielerseite.aushang")

router = APIRouter()


@router.get("/bannliste", response_class=HTMLResponse)
def bannliste(request: Request) -> HTMLResponse:
    laufzeit = von(request)
    try:
        banne, gekuerzt = A.lies_bannliste(
            laufzeit.oeffentlich, stichzeit=laufzeit.oeffentlich.stichzeit(laufzeit.uhr()),
            hoechstens=laufzeit.einstellungen.listen_hoechstens)
    except DatenFehler as fehler:
        log.warning("Bannliste nicht lesbar: %s", fehler.genauer)
        return zeige(request, "bannliste.html", titel="Bannliste", banne=[], gekuerzt=False,
                     fehler=fehler.satz, entbannung=laufzeit.einstellungen.entbannung_offen)
    return zeige(request, "bannliste.html", titel="Bannliste", banne=banne, gekuerzt=gekuerzt,
                 entbannung=laufzeit.einstellungen.entbannung_offen)


@router.get("/team", response_class=HTMLResponse)
def team(request: Request) -> HTMLResponse:
    laufzeit = von(request)
    try:
        mitglieder, gekuerzt = A.lies_team(laufzeit.oeffentlich,
                                           hoechstens=laufzeit.einstellungen.listen_hoechstens)
    except DatenFehler as fehler:
        log.warning("Teamliste nicht lesbar: %s", fehler.genauer)
        return zeige(request, "team.html", titel="Team", team=[], gekuerzt=False,
                     fehler=fehler.satz)
    return zeige(request, "team.html", titel="Team", team=mitglieder, gekuerzt=gekuerzt)
