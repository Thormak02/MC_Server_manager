"""Registrieren, Anmelden, Code aus der Mail, Passwort vergessen.

DER WEG
- ``/registrieren``: Adresse und Passwort - das Konto entsteht erst mit dem Code aus der Mail.
- ``/anmelden``: Ein bestätigtes Gerät ist mit dem Passwort sofort drin, ein neues braucht
  einmal den Code.
- ``/anmelden/vergessen``: Code und neues Passwort zusammen auf der Code-Seite; danach sind
  alle anderen Geräte abgemeldet.
- ``/anmelden/gast``: nur Adresse und Code, ohne Passwort - für eine Bestellung im Shop. Gibt es
  noch kein Konto, entsteht eines ohne Passwort. Ein Konto MIT Passwort kommt hier nicht hinein:
  Der Code allein wäre sonst ein zweiter, schwächerer Weg daran vorbei.
- ``/anmelden/code``: die Eingabe für alle vier. Welcher Vorgang läuft, sagt das Cookie
  ``fm_vorgang``, nie die Adresse.

Das Ziel (``weiter``) reist durch alle Schritte und wird überall neu geprüft (``ziel.py``).
Registrieren, Gast und "Passwort vergessen" antworten für jede Adresse gleich.
"""
from __future__ import annotations

import hashlib
import hmac
import logging
from datetime import timedelta
from typing import Any

from fastapi import APIRouter, Form
from starlette.requests import Request
from starlette.responses import HTMLResponse, RedirectResponse, Response

from spielerseite import kennwort as K
from spielerseite import konten, vorgaenge
from spielerseite import shop as S
from spielerseite.bremse import schluessel
from spielerseite.darstellung import zeige
from spielerseite.datenbank import DatenFehler, Doppelt
from spielerseite.laufzeit import Laufzeit, von
from spielerseite.sitzung import COOKIE
from spielerseite.verknuepfung import wartezeit_minuten
from spielerseite.ziel import mit_weiter, sicher

log = logging.getLogger("spielerseite.anmeldung")

router = APIRouter()

NACH_ANMELDUNG = "/profil"

SATZ_FALSCH = "Mailadresse oder Passwort stimmt nicht."
SATZ_KEINE_MAILS = ("Die Seite kann gerade keine Mails verschicken – ohne den Code aus der Mail "
                    "geht es hier nicht weiter. Versuch es später noch einmal.")
SATZ_SCHON_DA = ("Für diese Mailadresse gibt es inzwischen ein Konto – melde dich damit an.")
SATZ_JETZT_MIT_PASSWORT = "Dieses Konto hat inzwischen ein Passwort – melde dich damit an."
SATZ_MAIL_GESCHEITERT = ("Die Mail mit dem Code ließ sich nicht zustellen. Prüfe die Adresse "
                         "und fang noch einmal an.")


def _adresse(request: Request) -> str:
    return request.client.host if request.client else "unbekannt"


def _minuten(anzahl: int) -> str:
    return str(anzahl) + (" Minute" if anzahl == 1 else " Minuten")


def _zu_oft(laufzeit: Laufzeit) -> str:
    return ("Zu viele Versuche – warte "
            + _minuten(wartezeit_minuten(laufzeit.anmeldebremse.fenster)) + " und versuch es "
            "noch einmal.")


def _seite(request: Request, vorlage: str, titel: str, *, status_code: int = 200,
           **werte: Any) -> HTMLResponse:
    kontext: dict[str, Any] = {"mail": "", "weiter": "", "absage": "",
                               "kennwort_mindestens": K.MINDESTENS,
                               "kennwort_hoechstens": K.HOECHSTENS,
                               "code_minuten": _minuten(von(request).einstellungen.code_minuten)}
    kontext.update(werte)
    return zeige(request, vorlage, titel=titel, status_code=status_code, **kontext)


def _anmelden(request: Request, **werte: Any) -> HTMLResponse:
    return _seite(request, "anmelden.html", "Anmelden", **{
        "gast": _gast_moeglich(request, str(werte.get("weiter") or "")), **werte})


def _gast(request: Request, **werte: Any) -> HTMLResponse:
    return _seite(request, "gast.html", "Als Gast bestellen", **werte)


def _gast_moeglich(request: Request, weiter: str) -> bool:
    """Steht "Als Gast bestellen" auf der Anmeldeseite? Nur auf dem Weg in den Shop, und nur wenn
    die geltenden AGB es erlauben. Über den Zwischenspeicher, wie jede öffentliche Seite."""
    if weiter != "/shop" and not weiter.startswith("/shop/"):
        return False
    laufzeit = von(request)
    try:
        oeffnung = S.pruefe_offen(S.lies_einstellungen(laufzeit.oeffentlich),
                                  laufzeit.einstellungen.recht_ordner)
    except DatenFehler:
        return False
    return oeffnung.offen and S.gastkauf_offen(oeffnung.fassung)


def _registrieren(request: Request, **werte: Any) -> HTMLResponse:
    return _seite(request, "registrieren.html", "Konto erstellen", **werte)


def _vergessen(request: Request, **werte: Any) -> HTMLResponse:
    return _seite(request, "passwort_vergessen.html", "Passwort vergessen", **werte)


def _schon_drin(request: Request, weiter: str) -> Response | None:
    """Wer angemeldet ist, braucht keine Anmeldeseite."""
    token = request.cookies.get(COOKIE)
    if token is None or von(request).sitzungen.pruefe(token) is None:
        return None
    return RedirectResponse(sicher(weiter) or NACH_ANMELDUNG, status_code=303)


def mails_gehen(laufzeit: Laufzeit) -> bool:
    """Steht das Postfach des Managers? Er sagt es in den Einstellungen des Shops."""
    zeile = S.lies_einstellungen(laufzeit.quelle)
    return bool(zeile and zeile["postfach_bereit"])


# --- Code anfordern ---------------------------------------------------------------------------

def _fordere_an(laufzeit: Laufzeit, **werte: Any) -> tuple[str, str]:
    """(Token des Vorgangs, "") - oder ("", Satz). Eine Anforderung nach der anderen."""
    with vorgaenge.ANFORDERN:
        return _fordere_einen_an(laufzeit, **werte)


def _fordere_einen_an(laufzeit: Laufzeit, *, zweck: str, mail: str, konto: str = "",
                      kennwort: str = "", weiter: str = "",
                      am_eigenen_geraet: bool = False) -> tuple[str, str]:
    """Hier entscheidet sich, welche Mail geht. ``am_eigenen_geraet``: Dieser Browser ist für
    das Konto bestätigt - dann gelten die Grenzen nicht, die ein Fremder füllen könnte."""
    quelle, e, jetzt = laufzeit.quelle, laufzeit.einstellungen, laufzeit.uhr()
    if not mails_gehen(laufzeit):
        return "", SATZ_KEINE_MAILS
    absage = "" if am_eigenen_geraet else vorgaenge.darf_senden(quelle, e, mail, zweck, jetzt)
    if absage:
        return "", absage
    art: str | None = vorgaenge.MAIL_GERAET
    wirksam = True
    if zweck != vorgaenge.GERAET:
        vorhanden = konten.zur_mail(quelle, mail)
        if zweck == vorgaenge.REGISTRIEREN:
            wirksam = vorhanden is None
            art = vorgaenge.MAIL_REGISTRIEREN if wirksam else vorgaenge.MAIL_VORHANDEN
            kennwort = kennwort if wirksam else ""
        elif zweck == vorgaenge.GAST:
            wirksam = vorhanden is None or not vorhanden.kennwort
            art = vorgaenge.MAIL_GAST if wirksam else vorgaenge.MAIL_VORHANDEN
            konto = vorhanden.konto if vorhanden and wirksam else ""
        else:
            wirksam = vorhanden is not None
            art = vorgaenge.MAIL_KENNWORT if wirksam else None
            konto = vorhanden.konto if vorhanden else ""
    return vorgaenge.beginne(quelle, e, zweck=zweck, mail=mail, jetzt=jetzt, art=art,
                             konto=konto, kennwort=kennwort, weiter=weiter,
                             wirksam=wirksam), ""


def _zum_code(laufzeit: Laufzeit, token: str) -> Response:
    antwort = RedirectResponse("/anmelden/code", status_code=303)
    # Länger als der Code gilt: Danach sagt die Seite noch, dass er abgelaufen ist.
    vorgaenge.setze_cookie(antwort, vorgaenge.COOKIE_VORGANG, token, vorgaenge.AUFBEWAHREN,
                           sicher_=laufzeit.sitzungen.cookie_sicher)
    return antwort


def _eigenes_geraet(request: Request, mail: str) -> bool:
    laufzeit = von(request)
    token = request.cookies.get(konten.COOKIE_GERAET)
    konto = konten.zur_mail(laufzeit.quelle, mail) if token else None
    return konto is not None and konten.bekanntes_geraet(
        laufzeit.quelle, token, konto.konto, laufzeit.uhr(),
        laufzeit.einstellungen.geraet_tage) is not None


def _mit_mailbremse(request: Request, *, klartext: str = "", kennwort: str = "",
                    **werte: str) -> tuple[str, str]:
    """``_fordere_an`` hinter zwei Bremsen: je Anschluss, und je Anschluss und Adresse über
    einen Tag. Jede Anforderung zählt, nicht nur eine falsche."""
    laufzeit = von(request)
    adresse = _adresse(request)
    paar = "codes:" + hmac.new(
        laufzeit.schluessel, (schluessel(adresse) + " " + vorgaenge.zaehlt_fuer(werte["mail"])
                              ).encode("utf-8"), hashlib.sha256).hexdigest()
    if laufzeit.mailbremse.versuch(adresse) is not None:
        return "", _zu_oft(laufzeit)
    try:
        if laufzeit.codebremse.versuch(paar) is not None:
            return "", vorgaenge.SATZ_ZU_VIELE
        try:
            return _fordere_an(laufzeit, kennwort=K.hashe(klartext) if klartext else kennwort,
                               am_eigenen_geraet=_eigenes_geraet(request, werte["mail"]), **werte)
        finally:
            laufzeit.codebremse.fertig(paar, True)
    finally:
        laufzeit.mailbremse.fertig(adresse, True)


# --- Registrieren und vergessen ---------------------------------------------------------------

@router.get("/registrieren", response_class=HTMLResponse)
def registrieren(request: Request, weiter: str = "") -> Response:
    try:
        return _schon_drin(request, weiter) or _registrieren(request, weiter=sicher(weiter))
    except DatenFehler as fehler:
        log.warning("Registrieren nicht moeglich: %s", fehler.genauer)
        return _registrieren(request, weiter=sicher(weiter), fehler=fehler.satz)


@router.post("/registrieren")
def registrieren_absenden(request: Request, mail: str = Form(""), kennwort: str = Form(""),
                          weiter: str = Form("")) -> Response:
    werte = {"mail": mail.strip()[:S.MAIL_HOECHSTENS], "weiter": sicher(weiter)}
    adresse = S.pruefe_mail(mail)
    if adresse is None:
        return _registrieren(request, **werte, status_code=400,
                             absage="Bitte gib eine gültige Mailadresse ein.")
    adresse = adresse.lower()
    absage = K.pruefe_neu(kennwort, adresse)
    if absage:
        return _registrieren(request, **werte, absage=absage, status_code=400)
    try:
        token, absage = _mit_mailbremse(request, zweck=vorgaenge.REGISTRIEREN, mail=adresse,
                                        klartext=kennwort, weiter=weiter)
    except DatenFehler as fehler:
        log.warning("Registrieren gescheitert: %s", fehler.genauer)
        return _registrieren(request, **werte, fehler=fehler.satz, status_code=503)
    if absage:
        return _registrieren(request, **werte, absage=absage, status_code=429)
    return _zum_code(von(request), token)


@router.get("/anmelden/vergessen", response_class=HTMLResponse)
def vergessen(request: Request, weiter: str = "") -> HTMLResponse:
    return _vergessen(request, weiter=sicher(weiter))


@router.post("/anmelden/vergessen")
def vergessen_absenden(request: Request, mail: str = Form(""),
                       weiter: str = Form("")) -> Response:
    werte = {"mail": mail.strip()[:S.MAIL_HOECHSTENS], "weiter": sicher(weiter)}
    adresse = S.pruefe_mail(mail)
    if adresse is None:
        return _vergessen(request, **werte, status_code=400,
                          absage="Bitte gib eine gültige Mailadresse ein.")
    try:
        token, absage = _mit_mailbremse(request, zweck=vorgaenge.KENNWORT, mail=adresse.lower(),
                                        weiter=weiter)
    except DatenFehler as fehler:
        log.warning("Passwort vergessen gescheitert: %s", fehler.genauer)
        return _vergessen(request, **werte, fehler=fehler.satz, status_code=503)
    if absage:
        return _vergessen(request, **werte, absage=absage, status_code=429)
    return _zum_code(von(request), token)


@router.get("/anmelden/gast", response_class=HTMLResponse)
def gast(request: Request, weiter: str = "") -> Response:
    try:
        return _schon_drin(request, weiter) or _gast(request, weiter=sicher(weiter))
    except DatenFehler as fehler:
        log.warning("Gastseite nicht moeglich: %s", fehler.genauer)
        return _gast(request, weiter=sicher(weiter), fehler=fehler.satz)


@router.post("/anmelden/gast")
def gast_absenden(request: Request, mail: str = Form(""), weiter: str = Form("")) -> Response:
    werte = {"mail": mail.strip()[:S.MAIL_HOECHSTENS], "weiter": sicher(weiter)}
    adresse = S.pruefe_mail(mail)
    if adresse is None:
        return _gast(request, **werte, status_code=400,
                     absage="Bitte gib eine gültige Mailadresse ein.")
    try:
        token, absage = _mit_mailbremse(request, zweck=vorgaenge.GAST, mail=adresse.lower(),
                                        weiter=weiter)
    except DatenFehler as fehler:
        log.warning("Gastanmeldung gescheitert: %s", fehler.genauer)
        return _gast(request, **werte, fehler=fehler.satz, status_code=503)
    if absage:
        return _gast(request, **werte, absage=absage, status_code=429)
    return _zum_code(von(request), token)


# --- Anmelden ---------------------------------------------------------------------------------

@router.get("/anmelden", response_class=HTMLResponse)
def anmelden(request: Request, weiter: str = "") -> Response:
    try:
        return _schon_drin(request, weiter) or _anmelden(request, weiter=sicher(weiter))
    except DatenFehler as fehler:
        log.warning("Sitzung nicht pruefbar: %s", fehler.genauer)
        return _anmelden(request, weiter=sicher(weiter), fehler=fehler.satz)


@router.post("/anmelden")
def anmelden_absenden(request: Request, mail: str = Form(""), kennwort: str = Form(""),
                      weiter: str = Form("")) -> Response:
    werte = {"mail": mail.strip()[:S.MAIL_HOECHSTENS], "weiter": sicher(weiter)}
    adresse = S.pruefe_mail(mail)
    if adresse is None or not kennwort:
        return _anmelden(request, **werte, absage=SATZ_FALSCH, status_code=400)
    try:
        return _pruefe_anmeldung(request, adresse.lower(), kennwort, werte)
    except DatenFehler as fehler:
        log.warning("Anmelden gescheitert: %s", fehler.genauer)
        return _anmelden(request, **werte, fehler=fehler.satz, status_code=503)


def _pruefe_anmeldung(request: Request, mail: str, kennwort: str,
                      werte: dict[str, str]) -> Response:
    """Die Bremsen stehen VOR dem Rechnen des Hashes. Ein bestätigtes Gerät dieses Kontos geht
    an der Bremse je Konto vorbei - sonst sperrte ein Fremder mit falschen Passwörtern den
    Inhaber aus."""
    laufzeit = von(request)
    quelle, jetzt = laufzeit.quelle, laufzeit.uhr()
    anschluss = _adresse(request)
    zaehler = "konto:" + hashlib.sha256(mail.encode("ascii")).hexdigest()
    if laufzeit.anmeldebremse.versuch(anschluss) is not None:
        return _anmelden(request, **werte, absage=_zu_oft(laufzeit), status_code=429)
    falsch = gezaehlt = False
    try:
        konto = konten.zur_mail(quelle, mail)
        geraet = konten.bekanntes_geraet(
            quelle, request.cookies.get(konten.COOKIE_GERAET), konto.konto, jetzt,
            laufzeit.einstellungen.geraet_tage) if konto else None
        if geraet is None:
            if laufzeit.kontobremse.versuch(zaehler) is not None:
                return _anmelden(request, **werte, absage=_zu_oft(laufzeit), status_code=429)
            gezaehlt = True
        falsch = not K.pruefe(kennwort, konto.kennwort if konto else None)
    finally:
        laufzeit.anmeldebremse.fertig(anschluss, falsch)
        if gezaehlt:
            laufzeit.kontobremse.fertig(zaehler, falsch)
    if falsch or konto is None:
        return _anmelden(request, **werte, absage=SATZ_FALSCH, status_code=400)
    if geraet is not None:
        konten.beruehre_geraet(quelle, geraet, jetzt)
        return _melde_an(request, konto.konto, geraet, request.cookies[konten.COOKIE_GERAET],
                         werte["weiter"])
    token, absage = _fordere_an(laufzeit, zweck=vorgaenge.GERAET, mail=mail, konto=konto.konto,
                                weiter=werte["weiter"])
    if absage:
        return _anmelden(request, **werte, absage=absage, status_code=429)
    return _zum_code(laufzeit, token)


def _melde_an(request: Request, konto: str, geraet: str, geraetetoken: str,
              weiter: str) -> Response:
    """Neue Sitzung, Cookies, weiter zum Ziel. Eine ältere Sitzung in diesem Browser endet."""
    laufzeit = von(request)
    token = laufzeit.sitzungen.lege_an(konto, geraet)
    try:
        laufzeit.sitzungen.beende(request.cookies.get(COOKIE))
    except DatenFehler as fehler:
        log.warning("Alte Sitzung nicht beendet: %s", fehler.genauer)
    antwort = RedirectResponse(sicher(weiter) or NACH_ANMELDUNG, status_code=303)
    ist_sicher = laufzeit.sitzungen.cookie_sicher
    laufzeit.sitzungen.setze_cookie(antwort, token)
    vorgaenge.setze_cookie(antwort, konten.COOKIE_GERAET, geraetetoken,
                           timedelta(days=laufzeit.einstellungen.geraet_tage), sicher_=ist_sicher)
    vorgaenge.loesche_cookie(antwort, vorgaenge.COOKIE_VORGANG, sicher_=ist_sicher)
    return antwort


# --- Der Code ---------------------------------------------------------------------------------

def _code(request: Request, vorgang: vorgaenge.Vorgang | None, **werte: Any) -> HTMLResponse:
    return _seite(request, "anmelden_code.html", "Code eingeben", **{
        "zweck": vorgang.zweck if vorgang else "", "mail": vorgang.mail if vorgang else "",
        "weiter": vorgang.weiter if vorgang else "",
        "laeuft": bool(vorgang and vorgang.laeuft), **werte})


def _vorgang(request: Request) -> vorgaenge.Vorgang | None:
    laufzeit = von(request)
    return vorgaenge.hole(laufzeit.quelle, request.cookies.get(vorgaenge.COOKIE_VORGANG),
                          laufzeit.uhr(), laufzeit.einstellungen.code_versuche)


@router.get("/anmelden/code", response_class=HTMLResponse)
def code(request: Request, neu: str = "") -> Response:
    try:
        vorgang = _vorgang(request)
        if vorgang is None or not vorgang.laeuft:
            # Zurück-Taste oder zweiter Klick nach dem Erfolg: Es ist alles getan.
            fertig = _schon_drin(request, vorgang.weiter if vorgang else "")
            if fertig is not None:
                return fertig
        # Beim vergessenen Passwort steht es nicht da: Es verriete, dass es das Konto gibt.
        gescheitert = (vorgang is not None and vorgang.laeuft
                       and vorgang.zweck != vorgaenge.KENNWORT
                       and vorgaenge.mail_gescheitert(von(request).quelle, vorgang.auftrag))
    except DatenFehler as fehler:
        log.warning("Vorgang nicht lesbar: %s", fehler.genauer)
        return _code(request, None, fehler=fehler.satz, status_code=503)
    return _code(request, vorgang, absage=SATZ_MAIL_GESCHEITERT if gescheitert else "",
                 neu=neu == "1")


@router.post("/anmelden/code")
def code_absenden(request: Request, code: str = Form(""), kennwort: str = Form("")) -> Response:
    laufzeit = von(request)
    quelle, jetzt = laufzeit.quelle, laufzeit.uhr()
    token = request.cookies.get(vorgaenge.COOKIE_VORGANG) or ""
    try:
        vorgang = _vorgang(request)
        if vorgang is None or not vorgang.laeuft:
            return _schon_drin(request, vorgang.weiter if vorgang else "") or _code(
                request, vorgang, absage=vorgaenge.SATZ_CODE_ENDE, status_code=400)
        neues = ""
        if vorgang.zweck == vorgaenge.KENNWORT:
            # Vor dem Code: Ein zu kurzes Passwort soll ihn nicht verbrauchen.
            absage = K.pruefe_neu(kennwort, vorgang.mail)
            if absage:
                return _code(request, vorgang, absage=absage, eingabe=code[:12],
                             status_code=400)
        ausgang = vorgaenge.loese_ein(quelle, token, code, jetzt,
                                      laufzeit.einstellungen.code_versuche)
        if ausgang is not vorgaenge.Ausgang.RICHTIG:
            satz = {vorgaenge.Ausgang.FORM: vorgaenge.SATZ_CODE_FORM,
                    vorgaenge.Ausgang.FALSCH: vorgaenge.SATZ_CODE_FALSCH,
                    vorgaenge.Ausgang.ENDE: vorgaenge.SATZ_CODE_ENDE}[ausgang]
            return _code(request, _vorgang(request), absage=satz, status_code=400)
        if vorgang.zweck == vorgaenge.KENNWORT:
            neues = K.hashe(kennwort)
        return _nach_dem_code(request, vorgang, neues)
    except Doppelt:
        # Zwei Registrierungen derselben Adresse zugleich: Die erste hat gewonnen.
        return _anmelden(request, mail=vorgang.mail, weiter=vorgang.weiter, absage=SATZ_SCHON_DA,
                         status_code=409)
    except DatenFehler as fehler:
        log.warning("Code nicht verarbeitet: %s", fehler.genauer)
        return _code(request, None, fehler=fehler.satz, status_code=503)


def _nach_dem_code(request: Request, vorgang: vorgaenge.Vorgang, neues: str) -> Response:
    laufzeit = von(request)
    quelle, jetzt = laufzeit.quelle, laufzeit.uhr()
    konto = vorgang.konto
    if vorgang.zweck == vorgaenge.REGISTRIEREN or (vorgang.zweck == vorgaenge.GAST and not konto):
        konto = konten.lege_an(quelle, vorgang.mail, vorgang.kennwort, jetzt)
    else:
        vorhanden = konten.lies(quelle, konto)
        if vorhanden is None:
            # Inzwischen gelöscht.
            return _anmelden(request, absage=SATZ_FALSCH, status_code=400)
        if vorgang.zweck == vorgaenge.GAST and vorhanden.kennwort:
            # Inzwischen hat es ein Passwort - dann gilt auch hier nur noch das.
            return _anmelden(request, mail=vorgang.mail, weiter=vorgang.weiter,
                             absage=SATZ_JETZT_MIT_PASSWORT, status_code=409)
    if vorgang.zweck == vorgaenge.KENNWORT:
        # Erst alles beenden, dann das neue Passwort: Bricht es dazwischen ab, ist niemand mehr
        # angemeldet - andersherum bliebe ein Fremder drin, und der Inhaber wüsste es nicht.
        vorgaenge.schliesse_alle(quelle, konto)
        konten.melde_alle_ab(quelle, konto)
        konten.setze_kennwort(quelle, konto, neues, jetzt)
        vorgaenge.reihe_mail_ein(quelle, vorgaenge.MAIL_KENNWORT_GEAENDERT, vorgang.mail, jetzt)
    geraet, geraetetoken = konten.bestaetige_geraet(
        quelle, request.cookies.get(konten.COOKIE_GERAET), konto,
        konten.bezeichnung(request.headers.get("user-agent")), jetzt)
    return _melde_an(request, konto, geraet, geraetetoken, vorgang.weiter)


@router.post("/anmelden/code/neu")
def code_neu(request: Request) -> Response:
    """Ein neuer Code zum selben Vorgang; der alte gilt ab dann nicht mehr. Geht es nur noch
    mit dem Passwort weiter (abgelaufene Registrierung), beginnt man von vorn."""
    laufzeit = von(request)
    alt = request.cookies.get(vorgaenge.COOKIE_VORGANG) or ""
    try:
        vorgang = _vorgang(request)
        if vorgang is None or not vorgang.laeuft:
            return _code(request, vorgang, absage=vorgaenge.SATZ_CODE_ENDE, status_code=400)
        token, absage = _mit_mailbremse(request, zweck=vorgang.zweck, mail=vorgang.mail,
                                        konto=vorgang.konto, kennwort=vorgang.kennwort,
                                        weiter=vorgang.weiter)
        if absage:
            return _code(request, vorgang, absage=absage, status_code=429)
        vorgaenge.schliesse(laufzeit.quelle, alt)
    except DatenFehler as fehler:
        log.warning("Neuer Code gescheitert: %s", fehler.genauer)
        return _code(request, None, fehler=fehler.satz, status_code=503)
    antwort = _zum_code(laufzeit, token)
    antwort.headers["location"] = "/anmelden/code?neu=1"
    return antwort
