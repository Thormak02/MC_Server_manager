"""Die Ranglisten - ``GET /ranglisten?liste=...&zeitraum=...``.

Die Auswahl kommt aus der Adresse, aber nur als SCHLÜSSEL einer festen Tafel
(``ranglisten.LISTEN`` und ``ZEITRAEUME``); ein unbekannter Schlüssel ist eine 404 und
kommt nie in eine Abfrage. Gelesen wird über den Zwischenspeicher.
"""
from __future__ import annotations

import logging

from fastapi import APIRouter
from starlette.requests import Request
from starlette.responses import HTMLResponse

from spielerseite import ranglisten as R
from spielerseite.darstellung import zeige
from spielerseite.datenbank import DatenFehler
from spielerseite.laufzeit import von

log = logging.getLogger("spielerseite.ranglisten")

router = APIRouter()

SATZ_UNBEKANNT = "Diese Rangliste gibt es nicht – oben stehen alle, die es gibt."


@router.get("/ranglisten", response_class=HTMLResponse)
def ranglisten(request: Request, liste: str = R.VORGABE_LISTE,
               zeitraum: str = R.VORGABE_ZEITRAUM) -> HTMLResponse:
    laufzeit = von(request)
    gewaehlt = R.NACH_SCHLUESSEL.get(liste)
    spanne = R.ZEITRAUM_NACH_SCHLUESSEL.get(zeitraum)
    kopf = dict(titel="Ranglisten", listen=R.LISTEN, zeitraeume=R.ZEITRAEUME,
                plaetze=laufzeit.einstellungen.ranglisten_plaetze)
    if gewaehlt is None or spanne is None:
        return zeige(request, "ranglisten.html", status_code=404, liste=None,
                     zeitraum=None, zeilen=[], unbekannt=SATZ_UNBEKANNT, **kopf)
    try:
        zeilen = R.lies_rangliste(laufzeit.oeffentlich, gewaehlt, spanne,
                                  jetzt=laufzeit.uhr(),
                                  stichzeit=laufzeit.oeffentlich.stichzeit(laufzeit.uhr()),
                                  einstellungen=laufzeit.einstellungen)
    except DatenFehler as fehler:
        log.warning("Rangliste nicht lesbar: %s", fehler.genauer)
        return zeige(request, "ranglisten.html", liste=gewaehlt, zeitraum=spanne, zeilen=[],
                     unbekannt="", fehler=fehler.satz, **kopf)
    return zeige(request, "ranglisten.html", liste=gewaehlt, zeitraum=spanne, zeilen=zeilen,
                 unbekannt="", **kopf)
