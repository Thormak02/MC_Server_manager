"""Die Schaltflächen "Vertrag widerrufen" und "Verträge hier kündigen" (Logik: vertrag.py).

Die Wörter auf den vier Knöpfen gibt das Gesetz vor (Paragraf 356a und 312k BGB) - sie
stehen in den Vorlagen und werden dort nicht umformuliert. Der Widerruf hat zwei Schritte,
die Kündigung führt unmittelbar auf ihre Bestätigungsseite.
"""
from __future__ import annotations

import logging

from fastapi import APIRouter, Form
from starlette.requests import Request
from starlette.responses import HTMLResponse

from spielerseite import vertrag as V
from spielerseite.darstellung import zeige
from spielerseite.datenbank import DatenFehler
from spielerseite.laufzeit import von

log = logging.getLogger("spielerseite.vertrag")

router = APIRouter()

TITEL = {V.WIDERRUF: "Vertrag widerrufen", V.KUENDIGUNG: "Verträge hier kündigen"}
VORLAGEN = {V.WIDERRUF: "vertrag_widerrufen.html", V.KUENDIGUNG: "vertrag_kuendigen.html"}
LEER = dict.fromkeys(("name", "nummer", "mail", "weise", "grund", "zum"), "")


def _formular(request: Request, art: str, werte: dict[str, str], *, absage: str = "",
              pruefen: V.Erklaerung | None = None, status_code: int = 200) -> HTMLResponse:
    return zeige(request, VORLAGEN[art], titel=TITEL[art], werte={**LEER, **werte}, absage=absage,
                 pruefen=pruefen, status_code=status_code)


def _gib_ab(request: Request, art: str, werte: dict[str, str]) -> HTMLResponse:
    erklaerung, satz = V.pruefe(werte, art)
    if erklaerung is None:
        return _formular(request, art, werte, absage=satz, status_code=400)
    laufzeit = von(request)
    adresse = request.client.host if request.client else "unbekannt"
    try:
        ergebnis = V.gib_ab(laufzeit.quelle, laufzeit.vertragsbremse, adresse, erklaerung,
                           laufzeit.uhr())
    except DatenFehler as fehler:
        log.warning("Erklaerung nicht angelegt: %s", fehler.genauer)
        return _formular(request, art, werte, absage=fehler.satz, status_code=503)
    if ergebnis.ausgang in (V.Ausgang.UNBEKANNT, V.Ausgang.GESPERRT):
        status = 429 if ergebnis.ausgang is V.Ausgang.GESPERRT else 400
        return _formular(request, art, werte, absage=ergebnis.satz, status_code=status)
    return zeige(request, "vertrag_eingang.html", titel=TITEL[art], erklaerung=erklaerung,
                 neu=ergebnis.ausgang is V.Ausgang.EINGEGANGEN, am=ergebnis.am,
                 weise=V.WEISEN.get(erklaerung.weise, ""))


@router.get("/vertrag/widerrufen", response_class=HTMLResponse)
def widerrufen(request: Request) -> HTMLResponse:
    return _formular(request, V.WIDERRUF, {})


@router.post("/vertrag/widerrufen", response_class=HTMLResponse)
def widerruf_pruefen(request: Request, name: str = Form(""), nummer: str = Form(""),
                     mail: str = Form("")) -> HTMLResponse:
    werte = {"name": name, "nummer": nummer, "mail": mail}
    erklaerung, satz = V.pruefe(werte, V.WIDERRUF)
    return _formular(request, V.WIDERRUF, werte, absage=satz, pruefen=erklaerung,
                     status_code=200 if erklaerung is not None else 400)


@router.post("/vertrag/widerrufen/bestaetigen", response_class=HTMLResponse)
def widerruf_bestaetigen(request: Request, name: str = Form(""), nummer: str = Form(""),
                         mail: str = Form("")) -> HTMLResponse:
    return _gib_ab(request, V.WIDERRUF, {"name": name, "nummer": nummer, "mail": mail})


@router.get("/vertrag/kuendigen", response_class=HTMLResponse)
def kuendigen(request: Request) -> HTMLResponse:
    return _formular(request, V.KUENDIGUNG, {})


@router.post("/vertrag/kuendigen", response_class=HTMLResponse)
def kuendigung_abgeben(request: Request, name: str = Form(""), nummer: str = Form(""),
                       mail: str = Form(""), weise: str = Form(""), grund: str = Form(""),
                       zum: str = Form("")) -> HTMLResponse:
    return _gib_ab(request, V.KUENDIGUNG, {"name": name, "nummer": nummer, "mail": mail,
                                           "weise": weise, "grund": grund, "zum": zum})
