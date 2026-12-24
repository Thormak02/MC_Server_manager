"""Die Auskunft - ``/fragen`` (fragen, Tagesrest, Meine Fragen) und ``/fragen/<nummer>``.

Nur verknüpfte Spieler fragen; die Kennung kommt IMMER aus der Sitzung. Ein Besucher sieht
auf ``/fragen`` einen Hinweis zum Verknüpfen und das Wiki, keine Daten. Logik und Riegel:
``auskunft.py``. Der POST geht wie jedes Formular durch die Same-Origin-Prüfung
(``sicherheit.GleicheHerkunft``) und die Körpergrenze.

``/fragen/<nummer>`` zeigt nur die EIGENE Frage: Eine fremde Nummer bekommt dieselbe 404
wie eine unbekannte - der Satz fragt nach Nummer UND Kennung. Solange die Frage offen ist,
lädt sich die Seite ohne Skript neu (meta refresh), bis ``auskunft.GEDULD`` vorbei ist.
Der Pfad trägt die Nummer und steht darum nicht in ``main.PRIVATE_PFADE`` (genauer
Vergleich); die Antworten setzen ``Cache-Control: private, no-store`` selbst.
"""
from __future__ import annotations

import logging

from fastapi import APIRouter, Form
from starlette.requests import Request
from starlette.responses import HTMLResponse, RedirectResponse, Response

from spielerseite import auskunft as A
from spielerseite.darstellung import zeige
from spielerseite.datenbank import DatenFehler
from spielerseite.laufzeit import Laufzeit, von
from spielerseite.sicherheit import PRIVAT
from spielerseite.seiten.konto import zur_anmeldung
from spielerseite.sitzung import COOKIE, Anmeldung, Sitzung

log = logging.getLogger("spielerseite.fragen")

router = APIRouter()

TITEL = "Auskunft"
SATZ_UNBEKANNT = "Diese Frage gibt es nicht (mehr)."


def _privat(antwort: Response) -> Response:
    antwort.headers["Cache-Control"] = PRIVAT
    return antwort


def _anmeldung(request: Request) -> Anmeldung | None:
    """Das angemeldete Konto oder None; ein Datenbankfehler geht als DatenFehler weiter."""
    token = request.cookies.get(COOKIE)
    return von(request).sitzungen.pruefe(token) if token else None


def _sitzung(anmeldung: Anmeldung | None) -> Sitzung | None:
    """Der verknüpfte Spieler dazu - fragen kann nur, wer verknüpft ist."""
    if anmeldung is None or anmeldung.spieler is None:
        return None
    return Sitzung(spieler=anmeldung.spieler, konto=anmeldung.konto, mail=anmeldung.mail)


def _zur_verknuepfung(request: Request, anmeldung: Anmeldung | None) -> Response:
    return _privat(zur_anmeldung(request, anmeldung))


def _merke(laufzeit: Laufzeit, schalter: A.Schalter) -> A.Schalter:
    """Jedes frische Lesen der Schalter (an der Quelle) frischt die Navigation auf."""
    laufzeit.auskunft_an = schalter.an
    laufzeit.auskunft_erklaerung = schalter.in_erklaerung
    return schalter


def _seite(request: Request, *, status_code: int = 200, **werte) -> HTMLResponse:
    kontext = {"besucher": False, "schalter": None, "stand": None, "meine": [],
               "text": "", "absage": "", "hoechstens": A.HOECHSTENS_ZEICHEN,
               "aufbewahrung_tage": A.AUFBEWAHRUNG.days, "frage": None, "neu_laden": 0,
               "dauert": False, "kurz": A.ZUSTAND_KURZ, "geschlossen": A.SATZ_GESCHLOSSEN,
               "pause": A.SATZ_PAUSE, "tagesgrenze": "", "fusszeile": A.FUSSZEILE,
               "satz_wartet": A.SATZ_WARTET, "satz_dauert": A.SATZ_DAUERT,
               "meine_hoechstens": A.MEINE_HOECHSTENS}
    kontext.update(werte)
    return zeige(request, "fragen.html", titel=TITEL, status_code=status_code, **kontext)


def _ansicht(request: Request, sitzung: Sitzung, *, text: str = "", absage: str = "",
             status_code: int = 200) -> Response:
    """Formular, Tagesrest und Meine Fragen des Spielers der Sitzung - frisch gelesen."""
    laufzeit = von(request)
    jetzt = laufzeit.uhr()
    try:
        stand = A.lies_tagesstand(laufzeit.quelle, sitzung.spieler, jetzt=jetzt,
                                  einstellungen=laufzeit.einstellungen)
        meine = A.meine_fragen(laufzeit.quelle, sitzung.spieler, jetzt=jetzt)
    except DatenFehler as fehler:
        log.warning("Auskunft nicht lesbar: %s", fehler.genauer)
        return _privat(_seite(request, fehler=fehler.satz, status_code=503))
    _merke(laufzeit, stand.schalter)
    return _privat(_seite(request, schalter=stand.schalter, stand=stand, meine=meine,
                          text=text, absage=absage,
                          tagesgrenze=A.satz_tagesgrenze(stand.grenze),
                          status_code=status_code))


@router.get("/fragen", response_class=HTMLResponse)
def fragen(request: Request) -> Response:
    laufzeit = von(request)
    try:
        sitzung = _sitzung(_anmeldung(request))
        if sitzung is None:
            # Ein Besucher: nur ob die Auskunft offen ist - über den Zwischenspeicher, wie jede
            # öffentliche Seite. Der Wert kann eine Frist alt sein und wird nicht gemerkt.
            schalter = A.lies_schalter(laufzeit.oeffentlich)
            return _privat(_seite(request, besucher=True, schalter=schalter))
    except DatenFehler as fehler:
        log.warning("Auskunft nicht lesbar: %s", fehler.genauer)
        return _privat(_seite(request, besucher=True, fehler=fehler.satz))
    return _ansicht(request, sitzung)


@router.post("/fragen")
def fragen_absenden(request: Request, text: str = Form("")) -> Response:
    laufzeit = von(request)
    try:
        anmeldung = _anmeldung(request)
        sitzung = _sitzung(anmeldung)
    except DatenFehler as fehler:
        log.warning("Sitzung nicht pruefbar: %s", fehler.genauer)
        return _privat(_seite(request, besucher=True, fehler=fehler.satz, status_code=503))
    if sitzung is None:
        return _zur_verknuepfung(request, anmeldung)
    geprueft, satz = A.pruefe(text)
    if geprueft is None:
        return _ansicht(request, sitzung, text=text, absage=satz, status_code=400)
    adresse = request.client.host if request.client else "unbekannt"
    try:
        ergebnis = A.stelle(laufzeit.quelle, laufzeit.fragebremse, adresse, sitzung.spieler,
                            geprueft, laufzeit.uhr(), laufzeit.einstellungen)
    except DatenFehler as fehler:
        log.warning("Frage nicht angelegt: %s", fehler.genauer)
        return _privat(_seite(request, text=text, fehler=fehler.satz, status_code=503))
    if ergebnis.ausgang is not A.Ausgang.EINGEGANGEN:
        status = {A.Ausgang.GESPERRT: 429, A.Ausgang.TAGESGRENZE: 429}.get(ergebnis.ausgang, 403)
        return _ansicht(request, sitzung, text=text, absage=ergebnis.satz, status_code=status)
    return _privat(RedirectResponse("/fragen/" + ergebnis.nummer, status_code=303))


@router.get("/fragen/{nummer}", response_class=HTMLResponse)
def frage(request: Request, nummer: str) -> Response:
    laufzeit = von(request)
    try:
        anmeldung = _anmeldung(request)
        sitzung = _sitzung(anmeldung)
        if sitzung is None:
            return _zur_verknuepfung(request, anmeldung)
        geprueft = A.pruefe_nummer(nummer)
        gefunden = None
        if geprueft is not None:
            jetzt = laufzeit.uhr()

            def grenze() -> int:
                schalter = _merke(laufzeit, A.lies_schalter(laufzeit.quelle))
                return A.tagesgrenze(laufzeit.quelle, sitzung.spieler, schalter, jetzt=jetzt,
                                     einstellungen=laufzeit.einstellungen)

            gefunden = A.lies_frage(laufzeit.quelle, sitzung.spieler, geprueft, grenze=grenze)
    except DatenFehler as fehler:
        log.warning("Frage nicht lesbar: %s", fehler.genauer)
        return _privat(_seite(request, fehler=fehler.satz, status_code=503))
    if gefunden is None:
        # Unbekannt, kaputt oder fremd - dieselbe Antwort, kein Hinweis auf eine Existenz.
        return _privat(zeige(request, "fehler.html", titel="Nicht gefunden", status_code=404,
                             satz=SATZ_UNBEKANNT))
    wartet = A.wartet_noch(gefunden, laufzeit.uhr())
    return _privat(_seite(request, frage=gefunden,
                          neu_laden=int(A.NEU_LADEN.total_seconds()) if wartet else 0,
                          dauert=gefunden.offen and not wartet))
