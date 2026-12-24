"""Konto, Verknüpfen, Profil, eigene Meldungen, Abmelden - alles, was an EINEM Menschen hängt.

ZWEI WÄCHTER: ``_mit_konto`` verlangt nur ein angemeldetes Konto (Verknüpfen, Konto),
``_angemeldet`` dazu ein verknüpftes Minecraft-Konto (Profil, Meldungen, Bestellstrecke,
Auskunft) - seine ``Sitzung`` trägt darum immer einen Spieler. Wer noch nicht so weit ist,
kommt zur Anmeldung oder zum Verknüpfen und danach hierher zurück (``ziel.py``).

Die Kennung, nach der gefragt wird, kommt IMMER aus der Sitzung. Keine Route nimmt eine
Kennung, einen Namen oder eine Nummer aus der Anfrage entgegen.
"""
from __future__ import annotations

import logging
from typing import Any

from fastapi import APIRouter, Form
from starlette.requests import Request
from starlette.responses import HTMLResponse, PlainTextResponse, RedirectResponse, Response

from spielerseite import kennwort as K
from spielerseite import konten, vorgaenge
from spielerseite.darstellung import zeige
from spielerseite.datenbank import DatenFehler
from spielerseite.laufzeit import von
from spielerseite.meldungen import lies_meldungen
from spielerseite.profil import lies_profil
from spielerseite.namen import name_von
from spielerseite.sitzung import COOKIE, Anmeldung, Sitzung
from spielerseite.verknuepfung import Ausgang, loese_ein, nimm_zurueck
from spielerseite.wappen import lies_wappen_bild
from spielerseite.ziel import der_anfrage, mit_weiter, sicher

log = logging.getLogger("spielerseite.konto")

router = APIRouter()


SATZ_KENNWORT_FALSCH = "Dein bisheriges Passwort stimmt nicht."
SATZ_LOESCHEN_HAKEN = "Setz bitte das Häkchen, wenn du dein Konto wirklich löschen willst."
SATZ_LOESCHEN_FALSCH = "Das Passwort stimmt nicht – dein Konto besteht weiter."
# Was nach einer Aktion auf /konto steht - nur diese Schlüssel, nie Text aus der Adresse.
FERTIG = {
    "passwort": "Dein Passwort ist gespeichert. Alle anderen Geräte sind abgemeldet.",
    "geraet": "Das Gerät ist abgemeldet und braucht beim nächsten Anmelden wieder einen Code.",
    "geraete": "Alle anderen Geräte sind abgemeldet.",
    "getrennt": "Dein Minecraft-Konto ist nicht mehr verknüpft.",
}


def zur_anmeldung(request: Request, anmeldung: Anmeldung | None) -> Response:
    """Die Umleitung für alle, denen etwas fehlt: ohne Anmeldung zu ``/anmelden``, ohne
    Verknüpfung zu ``/verknuepfen`` - beide Male mit dem Weg zurück."""
    laufzeit = von(request)
    weiter = der_anfrage(request, laufzeit.einstellungen.herkunft)
    if anmeldung is not None:
        return RedirectResponse(mit_weiter("/verknuepfen", weiter), status_code=303)
    umleitung = RedirectResponse(mit_weiter("/anmelden", weiter), status_code=303)
    if request.cookies.get(COOKIE) is not None:
        laufzeit.sitzungen.loesche_cookie(umleitung)
    return umleitung


def _mit_konto(request: Request, vorlage: str, titel: str
               ) -> tuple[Anmeldung | None, Response | None]:
    """Das angemeldete Konto - oder die Antwort, die statt der Seite geht."""
    laufzeit = von(request)
    try:
        anmeldung = laufzeit.sitzungen.pruefe(request.cookies.get(COOKIE))
    except DatenFehler as fehler:
        log.warning("Sitzung nicht pruefbar: %s", fehler.genauer)
        return None, zeige(request, vorlage, titel=titel, fehler=fehler.satz)
    if anmeldung is None:
        return None, zur_anmeldung(request, None)
    return anmeldung, None


def _angemeldet(request: Request, vorlage: str, titel: str
                ) -> tuple[Sitzung | None, Response | None]:
    """Der verknüpfte Spieler - oder die Antwort, die statt der Seite geht."""
    anmeldung, sonst = _mit_konto(request, vorlage, titel)
    if anmeldung is None:
        return None, sonst
    if anmeldung.spieler is None:
        return None, zur_anmeldung(request, anmeldung)
    return Sitzung(spieler=anmeldung.spieler, konto=anmeldung.konto, mail=anmeldung.mail), None


# --- Verknüpfen -------------------------------------------------------------------------------

def _verknuepfen(request: Request, *, status_code: int = 200, **werte: Any) -> HTMLResponse:
    kontext: dict[str, Any] = {"absage": "", "weiter": "", "verknuepft": False}
    kontext.update(werte)
    return zeige(request, "verknuepfen.html", titel="Minecraft-Konto verknüpfen",
                 status_code=status_code, **kontext)


@router.get("/verknuepfen", response_class=HTMLResponse)
def verknuepfen(request: Request, weiter: str = "") -> Response:
    anmeldung, sonst = _mit_konto(request, "verknuepfen.html", "Minecraft-Konto verknüpfen")
    if anmeldung is None:
        assert sonst is not None
        return sonst
    return _verknuepfen(request, weiter=sicher(weiter), verknuepft=anmeldung.spieler is not None)


@router.post("/verknuepfen")
def verknuepfen_absenden(request: Request, code: str = Form(""),
                         weiter: str = Form("")) -> Response:
    """Nach dem festgeschriebenen Eintrag in eingeloeste_codes darf nichts mehr den Code
    verbrennen: Scheitert das Verknüpfen, wird die Einlösung zurückgenommen."""
    anmeldung, sonst = _mit_konto(request, "verknuepfen.html", "Minecraft-Konto verknüpfen")
    if anmeldung is None:
        assert sonst is not None
        return sonst
    laufzeit = von(request)
    werte = {"weiter": sicher(weiter), "verknuepft": anmeldung.spieler is not None}
    adresse = request.client.host if request.client else "unbekannt"
    try:
        ablage, geteilt, frueher = laufzeit.geheimnisse()
        ergebnis = loese_ein(code, adresse, quelle=laufzeit.quelle, bremse=laufzeit.bremse,
                             uhr=laufzeit.uhr, geheimnis=ablage, geteilt=geteilt,
                             frueher=frueher)
    except DatenFehler as fehler:
        log.warning("Verknuepfen gescheitert: %s", fehler.genauer)
        return _verknuepfen(request, **werte, fehler=fehler.satz)
    if ergebnis.ausgang is not Ausgang.VERKNUEPFT or not ergebnis.spieler:
        status = 429 if ergebnis.ausgang is Ausgang.GESPERRT else 400
        return _verknuepfen(request, **werte, absage=ergebnis.satz, status_code=status)

    def melde(mail: str) -> None:
        try:
            vorgaenge.reihe_mail_ein(laufzeit.quelle, vorgaenge.MAIL_VERKNUEPFUNG_WEG, mail,
                                     laufzeit.uhr())
        except DatenFehler as fehler:
            log.warning("Nachricht an das bisherige Konto nicht eingereiht: %s", fehler.genauer)

    try:
        konten.verknuepfe(laufzeit.quelle, anmeldung.konto, ergebnis.spieler, laufzeit.uhr(),
                          melde)
    except DatenFehler as fehler:
        log.warning("Nicht verknuepft, die Einloesung wird zurueckgenommen: %s", fehler.genauer)
        try:
            nimm_zurueck(laufzeit.quelle, ergebnis)
        except DatenFehler as zweiter:
            log.warning("Einloesung nicht zurueckgenommen: %s", zweiter.genauer)
        return _verknuepfen(request, **werte, fehler=fehler.satz)
    return RedirectResponse(sicher(weiter) or "/profil", status_code=303)


# --- Das Konto --------------------------------------------------------------------------------

def _konto_seite(request: Request, anmeldung: Anmeldung, *, status_code: int = 200,
                 **werte: Any) -> HTMLResponse:
    laufzeit = von(request)
    try:
        konto = konten.lies(laufzeit.quelle, anmeldung.konto)
        liste = konten.geraete(laufzeit.quelle, anmeldung.konto)
        name = name_von(laufzeit.quelle, anmeldung.spieler) if anmeldung.spieler else ""
    except DatenFehler as fehler:
        log.warning("Konto nicht lesbar: %s", fehler.genauer)
        return zeige(request, "konto.html", titel="Dein Konto", fehler=fehler.satz)
    kontext: dict[str, Any] = {
        # Nicht "konto": So heißt in base.html schon der Eintrag im Menü.
        "mein": konto, "geraete": liste, "dieses": anmeldung.geraet, "spielername": name,
        "geraet_tage": laufzeit.einstellungen.geraet_tage, "fertig": "", "absage_passwort": "",
        "absage_loeschen": "", "kennwort_mindestens": K.MINDESTENS,
        "kennwort_hoechstens": K.HOECHSTENS}
    kontext.update(werte)
    return zeige(request, "konto.html", titel="Dein Konto", status_code=status_code, **kontext)


def _fertig(was: str) -> Response:
    return RedirectResponse("/konto?fertig=" + was, status_code=303)


def _hat_kennwort(request: Request, anmeldung: Anmeldung) -> bool:
    konto = konten.lies(von(request).quelle, anmeldung.konto)
    return bool(konto and konto.kennwort)


def _kennwort_stimmt(request: Request, anmeldung: Anmeldung, kennwort: str) -> str:
    """"" oder der Satz. Gebremst wie die Anmeldung - eine offene Sitzung ist kein Freibrief,
    das Passwort durchzuprobieren."""
    laufzeit = von(request)
    adresse = request.client.host if request.client else "unbekannt"
    if laufzeit.anmeldebremse.versuch(adresse) is not None:
        return "Zu viele Versuche – warte eine Weile und versuch es noch einmal."
    falsch = False
    try:
        konto = konten.lies(laufzeit.quelle, anmeldung.konto)
        falsch = not K.pruefe(kennwort, konto.kennwort if konto else None)
    finally:
        laufzeit.anmeldebremse.fertig(adresse, falsch)
    return SATZ_KENNWORT_FALSCH if falsch else ""


@router.get("/konto", response_class=HTMLResponse)
def konto(request: Request, fertig: str = "") -> Response:
    anmeldung, sonst = _mit_konto(request, "konto.html", "Dein Konto")
    if anmeldung is None:
        assert sonst is not None
        return sonst
    return _konto_seite(request, anmeldung, fertig=FERTIG.get(fertig, ""))


@router.post("/konto/passwort")
def konto_passwort(request: Request, bisher: str = Form(""), neu: str = Form("")) -> Response:
    anmeldung, sonst = _mit_konto(request, "konto.html", "Dein Konto")
    if anmeldung is None:
        assert sonst is not None
        return sonst
    laufzeit = von(request)
    absage = K.pruefe_neu(neu, anmeldung.mail)
    try:
        # Ein Gastkonto hat noch keines - dann legt es hier sein erstes fest.
        if not absage and _hat_kennwort(request, anmeldung):
            absage = _kennwort_stimmt(request, anmeldung, bisher)
        if absage:
            return _konto_seite(request, anmeldung, absage_passwort=absage, status_code=400)
        fertig = K.hashe(neu)
        # Erst die anderen abmelden, dann das neue Passwort (siehe anmeldung._nach_dem_code).
        vorgaenge.schliesse_alle(laufzeit.quelle, anmeldung.konto)
        konten.melde_andere_ab(laufzeit.quelle, anmeldung.konto, anmeldung.geraet,
                               request.cookies[COOKIE])
        konten.setze_kennwort(laufzeit.quelle, anmeldung.konto, fertig, laufzeit.uhr())
        vorgaenge.reihe_mail_ein(laufzeit.quelle, vorgaenge.MAIL_KENNWORT_GEAENDERT,
                                 anmeldung.mail, laufzeit.uhr())
    except DatenFehler as fehler:
        log.warning("Passwort nicht geaendert: %s", fehler.genauer)
        return zeige(request, "konto.html", titel="Dein Konto", fehler=fehler.satz,
                     status_code=503)
    return _fertig("passwort")


@router.post("/konto/geraet")
def konto_geraet(request: Request, geraet: str = Form("")) -> Response:
    """Ein Gerät abmelden. Die Nummer kommt aus dem Formular, das Konto aus der Sitzung - ein
    fremdes Gerät trifft der Satz nicht."""
    anmeldung, sonst = _mit_konto(request, "konto.html", "Dein Konto")
    if anmeldung is None:
        assert sonst is not None
        return sonst
    laufzeit = von(request)
    try:
        konten.melde_geraet_ab(laufzeit.quelle, anmeldung.konto, geraet[:32])
    except DatenFehler as fehler:
        log.warning("Geraet nicht abgemeldet: %s", fehler.genauer)
        return zeige(request, "konto.html", titel="Dein Konto", fehler=fehler.satz,
                     status_code=503)
    if geraet == anmeldung.geraet:
        antwort = RedirectResponse("/", status_code=303)
        laufzeit.sitzungen.loesche_cookie(antwort)
        return antwort
    return _fertig("geraet")


@router.post("/konto/geraete")
def konto_geraete(request: Request) -> Response:
    anmeldung, sonst = _mit_konto(request, "konto.html", "Dein Konto")
    if anmeldung is None:
        assert sonst is not None
        return sonst
    try:
        konten.melde_andere_ab(von(request).quelle, anmeldung.konto, anmeldung.geraet,
                               request.cookies[COOKIE])
    except DatenFehler as fehler:
        log.warning("Geraete nicht abgemeldet: %s", fehler.genauer)
        return zeige(request, "konto.html", titel="Dein Konto", fehler=fehler.satz,
                     status_code=503)
    return _fertig("geraete")


@router.post("/konto/trennen")
def konto_trennen(request: Request) -> Response:
    anmeldung, sonst = _mit_konto(request, "konto.html", "Dein Konto")
    if anmeldung is None:
        assert sonst is not None
        return sonst
    try:
        konten.loese_verknuepfung(von(request).quelle, anmeldung.konto)
    except DatenFehler as fehler:
        log.warning("Verknuepfung nicht geloest: %s", fehler.genauer)
        return zeige(request, "konto.html", titel="Dein Konto", fehler=fehler.satz,
                     status_code=503)
    return _fertig("getrennt")


@router.post("/konto/loeschen")
def konto_loeschen(request: Request, kennwort: str = Form(""), sicher_: str = Form(
        "", alias="sicher")) -> Response:
    anmeldung, sonst = _mit_konto(request, "konto.html", "Dein Konto")
    if anmeldung is None:
        assert sonst is not None
        return sonst
    laufzeit = von(request)
    try:
        if _hat_kennwort(request, anmeldung):
            absage = _kennwort_stimmt(request, anmeldung, kennwort)
        else:
            absage = "" if sicher_ == "ja" else SATZ_LOESCHEN_HAKEN
        if absage:
            return _konto_seite(request, anmeldung, status_code=400, absage_loeschen=(
                SATZ_LOESCHEN_FALSCH if absage == SATZ_KENNWORT_FALSCH else absage))
        konten.loesche(laufzeit.quelle, anmeldung.konto, anmeldung.mail)
    except DatenFehler as fehler:
        log.warning("Konto nicht ganz geloescht: %s", fehler.genauer)
        return zeige(request, "konto.html", titel="Dein Konto", fehler=fehler.satz,
                     status_code=503)
    antwort = zeige(request, "konto_geloescht.html", titel="Konto gelöscht", angemeldet=False)
    laufzeit.sitzungen.loesche_cookie(antwort)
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
        spieler = sitzung.spieler if sitzung is not None else None
        bild = lies_wappen_bild(laufzeit.quelle, spieler) if spieler else None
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
