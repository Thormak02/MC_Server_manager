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
               zeitraum: str | None = None, strecke: str = "") -> HTMLResponse:
    laufzeit = von(request)
    if liste == "bestzeiten":
        return _bestzeiten(request, zeitraum or R.VORGABE_BESTZEITEN_ZEITRAUM, strecke)
    zeitraum = zeitraum or R.VORGABE_ZEITRAUM
    gewaehlt = R.NACH_SCHLUESSEL.get(liste)
    spanne = R.ZEITRAUM_NACH_SCHLUESSEL.get(zeitraum)
    kopf = dict(titel="Ranglisten", listen=R.LISTEN, zeitraeume=R.ZEITRAEUME,
                plaetze=laufzeit.einstellungen.ranglisten_plaetze,
                bestzeiten_plaetze=laufzeit.einstellungen.bestzeiten_plaetze)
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


def _bestzeiten(request: Request, zeitraum: str, strecke: str) -> HTMLResponse:
    """Die Bestzeiten der Rennen: je Strecke Wochenbeste und Allzeit. Die Strecken kommen
    aus der Datenbank; ein Name, der dort nicht steht, ist eine 404 und kommt nie in eine
    Abfrage."""
    laufzeit = von(request)
    gewaehlt = R.NACH_SCHLUESSEL["bestzeiten"]
    kopf = dict(titel="Ranglisten", listen=R.LISTEN, zeitraeume=R.ZEITRAEUME,
                plaetze=laufzeit.einstellungen.ranglisten_plaetze, liste=gewaehlt,
                bestzeiten_plaetze=laufzeit.einstellungen.bestzeiten_plaetze,
                bestzeit_zeitraeume=R.BESTZEITEN_ZEITRAEUME, strecken=[], strecke="",
                streckentitel=R.streckentitel(),
                bestzeit_zeitraum=zeitraum, zeitraum=None, zeilen=[], unbekannt="")
    if zeitraum not in dict(R.BESTZEITEN_ZEITRAEUME):
        return zeige(request, "ranglisten.html", status_code=404, **{**kopf, "unbekannt": SATZ_UNBEKANNT})
    try:
        strecken = R.lies_strecken(laufzeit.oeffentlich, einstellungen=laufzeit.einstellungen)
        kopf["strecken"] = strecken
        if strecke and strecke not in strecken:
            return zeige(request, "ranglisten.html", status_code=404,
                         **{**kopf, "unbekannt": SATZ_UNBEKANNT})
        strecke = strecke or (strecken[0] if strecken else "")
        kopf["strecke"] = strecke
        if strecke:
            kopf["zeilen"] = R.lies_bestzeiten(
                laufzeit.oeffentlich, strecke, zeitraum, jetzt=laufzeit.uhr(),
                stichzeit=laufzeit.oeffentlich.stichzeit(laufzeit.uhr()),
                einstellungen=laufzeit.einstellungen)
    except DatenFehler as fehler:
        log.warning("Bestzeiten nicht lesbar: %s", fehler.genauer)
        return zeige(request, "ranglisten.html", **{**kopf, "zeilen": [], "fehler": fehler.satz})
    return zeige(request, "ranglisten.html", **kopf)
