"""Öffentliche Seiten ohne Daten: Start (Platzhalter) und Datenschutz."""
from __future__ import annotations

from fastapi import APIRouter
from starlette.requests import Request
from starlette.responses import HTMLResponse

from spielerseite.darstellung import zeige
from spielerseite.laufzeit import von

router = APIRouter()


@router.get("/", response_class=HTMLResponse)
def start(request: Request) -> HTMLResponse:
    return zeige(request, "start.html", titel="Willkommen")


@router.get("/datenschutz", response_class=HTMLResponse)
def datenschutz(request: Request) -> HTMLResponse:
    einstellungen = von(request).einstellungen
    return zeige(request, "datenschutz.html", titel="Datenschutz",
                 leerlauf_tage=einstellungen.sitzung_leerlauf_tage,
                 hoechstdauer_tage=einstellungen.sitzung_hoechstdauer_tage,
                 codes_tage=einstellungen.codes_aufbewahren_tage,
                 bremse_minuten=max(1, round(einstellungen.bremse_fenster_sekunden / 60)),
                 adresse=einstellungen.adresse)
