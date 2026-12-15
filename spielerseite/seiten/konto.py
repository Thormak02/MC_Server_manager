"""Verknüpfen, Profil, eigene Meldungen, Abmelden - alles, was an EINEM Spieler hängt.

Die Kennung, nach der gefragt wird, kommt IMMER aus der Sitzung. Keine Route nimmt eine
Kennung, einen Namen oder eine Nummer aus der Anfrage entgegen.
"""
from __future__ import annotations

import logging

from fastapi import APIRouter, Form
from starlette.requests import Request
from starlette.responses import HTMLResponse, PlainTextResponse, RedirectResponse, Response

from spielerseite.darstellung import zeige
from spielerseite.datenbank import DatenFehler
from spielerseite.laufzeit import von
from spielerseite.meldungen import lies_meldungen
from spielerseite.profil import lies_profil
from spielerseite.sitzung import COOKIE, Sitzung
from spielerseite.verknuepfung import Ausgang, loese_ein, nimm_zurueck
from spielerseite.wappen import lies_wappen_bild

log = logging.getLogger("spielerseite.konto")

router = APIRouter()


def _angemeldet(request: Request, vorlage: str, titel: str
                ) -> tuple[Sitzung | None, Response | None]:
    """Die geltende Sitzung - oder die Antwort, die statt der Seite geht."""
    laufzeit = von(request)
    token = request.cookies.get(COOKIE)
    try:
        sitzung = laufzeit.sitzungen.pruefe(token)
    except DatenFehler as fehler:
        log.warning("Sitzung nicht pruefbar: %s", fehler.genauer)
        return None, zeige(request, vorlage, titel=titel, fehler=fehler.satz)
    if sitzung is None:
        umleitung = RedirectResponse("/verknuepfen", status_code=303)
        if token is not None:
            laufzeit.sitzungen.loesche_cookie(umleitung)
        return None, umleitung
    return sitzung, None


@router.get("/verknuepfen", response_class=HTMLResponse)
def verknuepfen(request: Request) -> HTMLResponse:
    return zeige(request, "verknuepfen.html", titel="Konto verknüpfen", absage="")


@router.post("/verknuepfen")
def verknuepfen_absenden(request: Request, code: str = Form("")) -> Response:
    """Nach dem festgeschriebenen Eintrag in eingeloeste_codes darf nichts mehr den Code
    verbrennen: Scheitert die Sitzung, wird die Einlösung zurückgenommen; scheitert nur
    das Beenden der alten Sitzung, geht es trotzdem weiter."""
    laufzeit = von(request)
    adresse = request.client.host if request.client else "unbekannt"
    try:
        ablage, geteilt, frueher = laufzeit.geheimnisse()
        ergebnis = loese_ein(code, adresse, quelle=laufzeit.quelle, bremse=laufzeit.bremse,
                             uhr=laufzeit.uhr, geheimnis=ablage, geteilt=geteilt,
                             frueher=frueher)
    except DatenFehler as fehler:
        log.warning("Verknuepfen gescheitert: %s", fehler.genauer)
        return zeige(request, "verknuepfen.html", titel="Konto verknüpfen", absage="",
                     fehler=fehler.satz)

    if ergebnis.ausgang is not Ausgang.VERKNUEPFT or not ergebnis.spieler:
        status = 429 if ergebnis.ausgang is Ausgang.GESPERRT else 400
        return zeige(request, "verknuepfen.html", titel="Konto verknüpfen",
                     absage=ergebnis.satz, status_code=status)

    try:
        token = laufzeit.sitzungen.lege_an(ergebnis.spieler)
    except DatenFehler as fehler:
        log.warning("Sitzung nicht angelegt, die Einloesung wird zurueckgenommen: %s",
                    fehler.genauer)
        try:
            nimm_zurueck(laufzeit.quelle, ergebnis)
        except DatenFehler as zweiter:
            log.warning("Einloesung nicht zurueckgenommen: %s", zweiter.genauer)
        return zeige(request, "verknuepfen.html", titel="Konto verknüpfen", absage="",
                     fehler=fehler.satz)

    # Eine ältere Sitzung in diesem Browser endet: kein zweites gültiges Token. Scheitert
    # das, bleibt ihre Zeile bis zum Takt (aufraeumen.py) - der Code ist dann schon
    # eingelöst, und die neue Sitzung steht.
    try:
        laufzeit.sitzungen.beende(request.cookies.get(COOKIE))
    except DatenFehler as fehler:
        log.warning("Alte Sitzung nicht beendet: %s", fehler.genauer)
    antwort = RedirectResponse("/profil", status_code=303)
    laufzeit.sitzungen.setze_cookie(antwort, token)
    return antwort


@router.post("/abmelden")
def abmelden(request: Request) -> Response:
    laufzeit = von(request)
    try:
        laufzeit.sitzungen.beende(request.cookies.get(COOKIE))
    except DatenFehler as fehler:
        # Das Cookie geht trotzdem; die Zeile löscht der Takt nach dem Leerlauf.
        log.warning("Abmelden ohne Datenbank: %s", fehler.genauer)
    antwort = RedirectResponse("/", status_code=303)
    laufzeit.sitzungen.loesche_cookie(antwort)
    return antwort


@router.get("/profil", response_class=HTMLResponse)
def profil(request: Request) -> Response:
    sitzung, sonst = _angemeldet(request, "profil.html", "Dein Profil")
    if sitzung is None:
        assert sonst is not None
        return sonst
    laufzeit = von(request)
    try:
        daten = lies_profil(laufzeit.quelle, sitzung.spieler, jetzt=laufzeit.uhr(),
                            einstellungen=laufzeit.einstellungen)
    except DatenFehler as fehler:
        log.warning("Profil nicht lesbar: %s", fehler.genauer)
        return zeige(request, "profil.html", titel="Dein Profil", fehler=fehler.satz)
    return zeige(request, "profil.html", titel="Dein Profil", profil=daten)


@router.get("/profil/wappen.png")
def wappen(request: Request) -> Response:
    """Das eigene Wappen als PNG - nie HTML aus der Datenbank. Die Kennung kommt aus der
    Sitzung. Die Adresse trägt ``?v=<Änderungszeit>``, darum darf der Browser das Bild
    lange behalten; wird das Wappen geändert, ändert sich die Adresse."""
    laufzeit = von(request)
    try:
        sitzung = laufzeit.sitzungen.pruefe(request.cookies.get(COOKIE))
        bild = None if sitzung is None else lies_wappen_bild(laufzeit.quelle, sitzung.spieler)
    except DatenFehler as fehler:
        log.warning("Wappen nicht lesbar: %s", fehler.genauer)
        return PlainTextResponse("Das Wappen ist gerade nicht lesbar.", status_code=503,
                                 headers={"Cache-Control": "private, no-store"})
    if bild is None:
        return PlainTextResponse("Kein Wappen.", status_code=404,
                                 headers={"Cache-Control": "private, no-store"})
    return Response(bild, media_type="image/png",
                    headers={"Cache-Control": "private, max-age=86400",
                             "Content-Disposition": "inline"})


@router.get("/meldungen", response_class=HTMLResponse)
def meldungen(request: Request) -> Response:
    sitzung, sonst = _angemeldet(request, "meldungen.html", "Deine Meldungen")
    if sitzung is None:
        assert sonst is not None
        return sonst
    laufzeit = von(request)
    try:
        liste, gekuerzt = lies_meldungen(laufzeit.quelle, sitzung.spieler)
    except DatenFehler as fehler:
        log.warning("Meldungen nicht lesbar: %s", fehler.genauer)
        return zeige(request, "meldungen.html", titel="Deine Meldungen", fehler=fehler.satz)
    return zeige(request, "meldungen.html", titel="Deine Meldungen", meldungen=liste,
                 gekuerzt=gekuerzt)
