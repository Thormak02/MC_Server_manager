"""Der Entbannungsantrag - ``/entbannung`` (abgeben) und ``/entbannung/stand`` (Antwort lesen).

Beide ohne Anmeldung (ein Gebannter kommt an keinen Code), beide nur, wenn
``entbannung_offen`` gesetzt ist. Logik und Riegel: ``entbannung.py``. Jeder POST geht durch
die Same-Origin-Prüfung der Seite (``sicherheit.GleicheHerkunft``) wie jedes Formular hier.
"""
from __future__ import annotations

import logging

from fastapi import APIRouter, Form
from starlette.requests import Request
from starlette.responses import HTMLResponse

from spielerseite import entbannung as E
from spielerseite.darstellung import zeige
from spielerseite.datenbank import DatenFehler
from spielerseite.laufzeit import von

log = logging.getLogger("spielerseite.entbannung")

router = APIRouter()

TITEL = "Entbannung beantragen"
SATZ_ZU = ("Entbannungsanträge nimmt die Seite gerade nicht an. Schreib dem Betreiber, seine "
           "Adresse steht im Impressum.")


def _formular(request: Request, *, werte: dict[str, str] | None = None, absage: str = "",
              stand: E.Stand | None = None, stand_absage: str = "",
              status_code: int = 200) -> HTMLResponse:
    e = von(request).einstellungen
    return zeige(request, "entbannung.html", titel=TITEL, offen=e.entbannung_offen,
                 zu=SATZ_ZU, werte={"name": "", "text": "", **(werte or {})}, absage=absage,
                 stand=stand, stand_absage=stand_absage,
                 hoechstens=e.entbannung_text_hoechstens, status_code=status_code)


def _adresse(request: Request) -> str:
    return request.client.host if request.client else "unbekannt"


@router.get("/entbannung", response_class=HTMLResponse)
def formular(request: Request) -> HTMLResponse:
    return _formular(request)


@router.post("/entbannung", response_class=HTMLResponse)
def abgeben(request: Request, name: str = Form(""), text: str = Form("")) -> HTMLResponse:
    laufzeit = von(request)
    e = laufzeit.einstellungen
    werte = {"name": name[:16], "text": text[:e.entbannung_text_hoechstens]}
    if not e.entbannung_offen:
        return _formular(request, werte=werte, status_code=403)
    antrag, satz = E.pruefe({"name": name, "text": text}, e.entbannung_text_hoechstens)
    if antrag is None:
        return _formular(request, werte=werte, absage=satz, status_code=400)
    try:
        ergebnis = E.gib_ab(laufzeit.quelle, laufzeit.antragsbremse, _adresse(request), antrag,
                            laufzeit.uhr(), offene_hoechstens=e.entbannung_offene_hoechstens,
                            je_bann_hoechstens=e.entbannung_je_bann_hoechstens)
    except DatenFehler as fehler:
        log.warning("Entbannungsantrag nicht angelegt: %s", fehler.genauer)
        return _formular(request, werte=werte, absage=fehler.satz, status_code=503)
    if ergebnis.ausgang is not E.Ausgang.EINGEGANGEN:
        status = 429 if ergebnis.ausgang is E.Ausgang.GESPERRT else 400
        return _formular(request, werte=werte, absage=ergebnis.satz, status_code=status)
    return zeige(request, "entbannung_eingang.html", titel=TITEL, nummer=ergebnis.nummer,
                 antrag=antrag, am=laufzeit.uhr())


@router.post("/entbannung/stand", response_class=HTMLResponse)
def stand(request: Request, nummer: str = Form("")) -> HTMLResponse:
    laufzeit = von(request)
    if not laufzeit.einstellungen.entbannung_offen:
        return _formular(request, status_code=403)
    geprueft = E.pruefe_nummer(nummer)
    if geprueft is None:
        return _formular(request, stand_absage=E.SATZ_NUMMER, status_code=400)
    try:
        gefunden, satz = E.lies_stand(laufzeit.quelle, laufzeit.antragsbremse,
                                      _adresse(request), geprueft)
    except DatenFehler as fehler:
        log.warning("Stand eines Entbannungsantrags nicht lesbar: %s", fehler.genauer)
        return _formular(request, stand_absage=fehler.satz, status_code=503)
    if gefunden is None:
        status = 400 if satz == E.SATZ_UNBEKANNT else 429
        return _formular(request, stand_absage=satz, status_code=status)
    return _formular(request, stand=gefunden)
