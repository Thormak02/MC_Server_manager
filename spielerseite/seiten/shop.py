"""Der Shop ohne Abo - Sortiment, Bestellstrecke, eigene Bestellungen, QR-Bild, Rechtstexte.

ÖFFENTLICH: ``/shop`` (Sortiment, Preise, Kostenbalken - über den Zwischenspeicher),
``/shop/qr.png`` und die Rechtstexte ``/agb``, ``/widerruf``, ``/widerruf/formular``.

NUR FÜR VERKNÜPFTE KONTEN (in ``main.PRIVATE_PFADE``, nie zwischengespeichert):
``/shop/bestellen`` (Formular), ``/shop/uebersicht`` (Übersicht zum Korrigieren, mit den
vier Kästchen), ``/shop/bestellt`` (legt an, dann 303 auf die Liste) und
``/shop/bestellungen``. Jede prüft zuerst die Sitzung (``konto._angemeldet``) - nie das
bloße Cookie, das die Navigation zeigt. Der Käufer ist IMMER der Spieler der Sitzung. Aus
der Anfrage kommen nur seine Angaben: Artikel, gesehener Preis, Betrag, Mail und - beim
Geschenk - der Name des Empfängers; dessen Kennung löst die Seite selbst auf und vergleicht
sie vor dem Anlegen mit der gezeigten. Die Übersicht zieht die Bestellnummer und schickt
sie mit dem Stand des Artikels im Formular mit; eine zweimal abgeschickte Übersicht legt so
nur EINE Bestellung an. Mit der Nummer gehen ihr Zeichen und ihre Ausgabezeit mit
(``shop.pruefe_zeichen``): Angelegt wird nur unter einer Nummer, die die Seite DIESEM
Spieler ausgegeben hat. Eine Bestellnummer steht nie in der Adresse.

Ob der Shop offen ist, sagt ``shop.pruefe_offen`` - für den Knopf im GET und vor der
Annahme im POST; dort riegelt der Satz selbst noch einmal (``EIGEN_BESTELLUNG_ANLEGEN``).
"""
from __future__ import annotations

import logging
from typing import Any

from fastapi import APIRouter, Form
from starlette.requests import Request
from starlette.responses import HTMLResponse, RedirectResponse, Response

from spielerseite import rechtstexte as RT
from spielerseite import shop as S
from spielerseite.anzeige import datum_in
from spielerseite.darstellung import zeige
from spielerseite.datenbank import DatenFehler
from spielerseite.laufzeit import von
from spielerseite.namen import bekannter_name, kennung_zum_namen
from spielerseite.seiten.konto import _angemeldet
from spielerseite.uhr import ganze_sekunden

log = logging.getLogger("spielerseite.shop")

router = APIRouter()

# Was die Vorlage des Formulars braucht, auch wenn sie nur einen Satz zeigt.
_LEERES_FORMULAR: dict[str, Any] = {"artikel": None, "werte": {}, "oeffnung": None,
                                    "einstellungen": None, "absage": "", "fehler": "",
                                    "unbekannt": ""}


def _formular(request: Request, *, status_code: int = 200, **werte: Any) -> HTMLResponse:
    kontext = {**_LEERES_FORMULAR, **werte}
    return zeige(request, "shop_bestellen.html", titel="Bestellen", status_code=status_code,
                 **kontext)


def _werte(artikel: str = "", preis: str = "", betrag: str = "", empfaenger_name: str = "",
           mail: str = "") -> dict[str, str]:
    return {"artikel": artikel, "preis": preis, "betrag": betrag,
            "empfaenger_name": empfaenger_name, "mail": mail}


# --- öffentlich -------------------------------------------------------------------------------

@router.get("/shop", response_class=HTMLResponse)
def shop(request: Request) -> HTMLResponse:
    laufzeit = von(request)
    leser = laufzeit.oeffentlich
    try:
        einstellungen = S.lies_einstellungen(leser)
        sortiment = S.lies_sortiment(leser)
        balken = S.kostenbalken(leser, einstellungen, jetzt=laufzeit.uhr(),
                                zone=laufzeit.einstellungen.zone)
    except DatenFehler as fehler:
        log.warning("Shop nicht lesbar: %s", fehler.genauer)
        return zeige(request, "shop.html", titel="Shop", fehler=fehler.satz)
    oeffnung = S.pruefe_offen(einstellungen, laufzeit.einstellungen.recht_ordner)
    return zeige(request, "shop.html", titel="Shop", einstellungen=einstellungen,
                 sortiment=sortiment, oeffnung=oeffnung, balken=balken)


@router.get("/shop/qr.png")
def qr(request: Request) -> Response:
    """Nur ein PNG (Magic Bytes), sonst 404. Eigener Cache-Kopf: Der Browser fragt jedes Mal
    nach und bekommt bei gleichem Bild 304 - ein neues QR gilt sofort."""
    try:
        bild = S.qr_bild(von(request).quelle)
    except DatenFehler as fehler:
        log.warning("QR-Bild nicht lesbar: %s", fehler.genauer)
        bild = None
    if bild is None:
        return zeige(request, "fehler.html", titel="Nicht gefunden", status_code=404,
                     satz="Es gibt hier kein QR-Bild.")
    daten, etag = bild
    kopf = {"Cache-Control": "no-cache", "ETag": etag}
    if request.headers.get("if-none-match") == etag:
        return Response(status_code=304, headers=kopf)
    return Response(content=daten, media_type="image/png", headers=kopf)


# --- Bestellen --------------------------------------------------------------------------------

def _kopf(request: Request) -> tuple[dict[str, Any] | None, S.Oeffnung]:
    """Die Einstellungen FRISCH (nicht aus dem Zwischenspeicher) und die Öffnung daraus."""
    laufzeit = von(request)
    einstellungen = S.lies_einstellungen(laufzeit.quelle)
    return einstellungen, S.pruefe_offen(einstellungen, laufzeit.einstellungen.recht_ordner)


@router.get("/shop/bestellen", response_class=HTMLResponse)
def bestellen(request: Request, artikel: str = "") -> Response:
    sitzung, sonst = _angemeldet(request, "shop_bestellen.html", "Bestellen")
    if sitzung is None:
        assert sonst is not None
        return sonst
    laufzeit = von(request)
    try:
        einstellungen, oeffnung = _kopf(request)
        zeile = S.lies_artikel(laufzeit.quelle, artikel)
        mail = S.letzte_mail(laufzeit.quelle, sitzung.spieler) if zeile else ""
    except DatenFehler as fehler:
        log.warning("Bestellformular nicht lesbar: %s", fehler.genauer)
        return _formular(request, fehler=fehler.satz)
    if zeile is None:
        return _formular(request, status_code=404, unbekannt=S.SATZ_ARTIKEL)
    werte = _werte(artikel=zeile["artikel"], preis=str(zeile["preis_cent"]), mail=mail)
    return _formular(request, artikel=zeile, werte=werte, oeffnung=oeffnung,
                     einstellungen=einstellungen)


@router.post("/shop/bestellen", response_class=HTMLResponse)
def bestellen_aendern(request: Request, artikel: str = Form(""), betrag: str = Form(""),
                      empfaenger_name: str = Form(""), mail: str = Form("")) -> Response:
    """"Angaben ändern" aus der Übersicht: dasselbe Formular, mit den Angaben vorbelegt -
    und mit dem AKTUELLEN Preis."""
    sitzung, sonst = _angemeldet(request, "shop_bestellen.html", "Bestellen")
    if sitzung is None:
        assert sonst is not None
        return sonst
    laufzeit = von(request)
    try:
        einstellungen, oeffnung = _kopf(request)
        zeile = S.lies_artikel(laufzeit.quelle, artikel)
    except DatenFehler as fehler:
        log.warning("Bestellformular nicht lesbar: %s", fehler.genauer)
        return _formular(request, fehler=fehler.satz)
    if zeile is None:
        return _formular(request, status_code=404, unbekannt=S.SATZ_ARTIKEL)
    werte = _werte(artikel=zeile["artikel"], preis=str(zeile["preis_cent"]),
                   betrag=betrag[:12], empfaenger_name=empfaenger_name[:16], mail=mail[:254])
    return _formular(request, artikel=zeile, werte=werte, oeffnung=oeffnung,
                     einstellungen=einstellungen)


def _empfaenger(request: Request, ich: str, angaben: S.Angaben
                ) -> tuple[dict[str, Any] | None, str]:
    """Wer bekommt es? Ohne Namen der Käufer selbst; sonst der jüngste Träger des Namens.
    Ein unbekannter Name ist eine Absage."""
    quelle = von(request).quelle
    if not angaben.empfaenger_name:
        return {"kennung": ich, "name": bekannter_name(quelle, ich), "geschenk": False}, ""
    gefunden = kennung_zum_namen(quelle, angaben.empfaenger_name)
    if gefunden is None:
        return None, S.SATZ_UNBEKANNT
    kennung, name = gefunden
    return {"kennung": kennung, "name": name, "geschenk": kennung != ich}, ""


def _vorlauf(request: Request, ich: str, form: dict[str, str]):
    """Gemeinsam für Übersicht und Anlegen: frische Einstellungen, Artikel, Prüfung der
    Angaben, Empfänger. Gibt ``(daten, antwort)`` - genau eins davon ist None."""
    laufzeit = von(request)
    einstellungen, oeffnung = _kopf(request)
    zeile = S.lies_artikel(laufzeit.quelle, form.get("artikel", ""))
    if zeile is None:
        return None, _formular(request, status_code=404, unbekannt=S.SATZ_ARTIKEL)
    werte = _werte(artikel=zeile["artikel"], preis=str(zeile["preis_cent"]),
                   betrag=form.get("betrag", "")[:12],
                   empfaenger_name=form.get("empfaenger_name", "")[:16],
                   mail=form.get("mail", "")[:254])
    formular = dict(artikel=zeile, werte=werte, oeffnung=oeffnung, einstellungen=einstellungen)
    if not oeffnung.offen:
        return None, _formular(request, status_code=409, **formular)
    angaben, absage = S.pruefe_angaben(form, zeile, einstellungen or {})
    if angaben is None:
        return None, _formular(request, status_code=400, absage=absage, **formular)
    empfaenger, absage = _empfaenger(request, ich, angaben)
    if empfaenger is None:
        return None, _formular(request, status_code=400, absage=absage, **formular)
    if zeile["art"] == "mitgliedschaft":
        # Der Stufenwechsel, freundlich vorab - den Riegel trägt der Anlegesatz.
        laufend = S.andere_stufe(laufzeit.quelle, ich=ich, empfaenger=empfaenger["kennung"],
                                 stufe=zeile["stufe"], jetzt=laufzeit.uhr())
        if laufend is not None:
            stufe, bis = laufend
            absage = S.satz_stufenwechsel(
                stufe=laufzeit.einstellungen.abzeichen(stufe),
                bis=datum_in(laufzeit.einstellungen.zone)(bis) if bis is not None else "",
                name=empfaenger["name"] if empfaenger["geschenk"] else "")
            return None, _formular(request, status_code=409, absage=absage, **formular)
    return {"ich": ich, "einstellungen": einstellungen, "oeffnung": oeffnung,
            "artikel": zeile, "angaben": angaben, "empfaenger": empfaenger,
            "formular": formular}, None


def _uebersicht(request: Request, daten: dict[str, Any], *, status_code: int = 200,
                absage: str = "", ausgegeben: tuple[str, int] | None = None) -> HTMLResponse:
    """Die Übersicht - mit der Nummer, unter der ``/shop/bestellt`` anlegt: neu gezogen,
    oder die schon gezeigte, wenn die Übersicht wegen einer Absage noch einmal kommt
    (``ausgegeben``: Nummer und Ausgabezeit). Die Ausgabezeit bleibt dabei die erste - eine
    Absage verlängert die Frist der Nummer nicht."""
    laufzeit = von(request)
    nummer, ausgabe = ausgegeben or (S.neue_nummer(), ganze_sekunden(laufzeit.uhr()))
    angaben: S.Angaben = daten["angaben"]
    betrag = S.betrag_text(angaben.betrag) if daten["artikel"]["art"] == S.KAFFEEKASSE else ""
    return zeige(request, "shop_uebersicht.html", titel="Bestellung prüfen",
                 status_code=status_code, artikel=daten["artikel"], angaben=angaben,
                 betrag=betrag, empfaenger=daten["empfaenger"], oeffnung=daten["oeffnung"],
                 einstellungen=daten["einstellungen"], absage=absage, nummer=nummer,
                 ausgabe=ausgabe, zeichen=S.nummernzeichen(laufzeit.schluessel, ich=daten["ich"],
                                                           nummer=nummer, ausgabe=ausgabe))


@router.post("/shop/uebersicht", response_class=HTMLResponse)
def uebersicht(request: Request, artikel: str = Form(""), preis: str = Form(""),
               betrag: str = Form(""), empfaenger_name: str = Form(""),
               mail: str = Form("")) -> Response:
    sitzung, sonst = _angemeldet(request, "shop_bestellen.html", "Bestellen")
    if sitzung is None:
        assert sonst is not None
        return sonst
    form = {"artikel": artikel, "preis": preis, "betrag": betrag,
            "empfaenger_name": empfaenger_name, "mail": mail}
    try:
        daten, antwort = _vorlauf(request, sitzung.spieler, form)
    except DatenFehler as fehler:
        log.warning("Bestelluebersicht nicht lesbar: %s", fehler.genauer)
        return _formular(request, fehler=fehler.satz)
    if daten is None:
        return antwort
    return _uebersicht(request, daten)


@router.post("/shop/bestellt", response_class=HTMLResponse)
def bestellt(request: Request, artikel: str = Form(""), preis: str = Form(""),
             betrag: str = Form(""), empfaenger_name: str = Form(""), mail: str = Form(""),
             empfaenger: str = Form(""), fassung: str = Form(""),
             kenntnis: str = Form(""), beginn: str = Form(""), erloeschen: str = Form(""),
             volljaehrig: str = Form(""), nummer: str = Form(""),
             stand: str = Form(""), zeichen: str = Form(""),
             ausgabe: str = Form("")) -> Response:
    sitzung, sonst = _angemeldet(request, "shop_bestellen.html", "Bestellen")
    if sitzung is None:
        assert sonst is not None
        return sonst
    laufzeit = von(request)
    ich = sitzung.spieler
    form = {"artikel": artikel, "preis": preis, "betrag": betrag,
            "empfaenger_name": empfaenger_name, "mail": mail}
    try:
        daten, antwort = _vorlauf(request, ich, form)
        if daten is None:
            return antwort
        # Die Nummer der Übersicht - nur in der Form, die die Seite selbst zieht, und nur
        # mit dem Zeichen, unter dem sie sie MIR vor höchstens NUMMER_GILT ausgegeben hat.
        gezeigt = S.pruefe_nummer(nummer)
        if gezeigt is None or not S.pruefe_zeichen(laufzeit.schluessel, ich=ich,
                                                     nummer=gezeigt, ausgabe=ausgabe,
                                                     zeichen=zeichen, jetzt=laufzeit.uhr()):
            return _uebersicht(request, daten, status_code=400, absage=S.SATZ_NUMMER)
        ausgegeben = (gezeigt, int(ausgabe))
        # Dieselbe Person, die die Übersicht gezeigt hat - sonst noch einmal bestätigen.
        if empfaenger != daten["empfaenger"]["kennung"]:
            return _uebersicht(request, daten, status_code=409, absage=S.SATZ_EMPFAENGER_ANDERS,
                               ausgegeben=ausgegeben)
        if fassung != daten["oeffnung"].fassung:
            return _uebersicht(request, daten, status_code=409, absage=S.SATZ_FASSUNG_ANDERS,
                               ausgegeben=ausgegeben)
        if not all(feld == "ja" for feld in (kenntnis, beginn, erloeschen, volljaehrig)):
            return _uebersicht(request, daten, status_code=400, absage=S.SATZ_ZUSTIMMUNG,
                               ausgegeben=ausgegeben)
        # Der gezeigte Stand des Artikels. Fehlt er oder ist er verdorben, legt der Satz
        # nicht an - wie bei einem geänderten Artikel.
        gesehen = S.stand_aus(stand)
        angelegt = None if gesehen is None else S.lege_an(
            laufzeit.quelle, ich=ich, angaben=daten["angaben"],
            empfaenger=daten["empfaenger"]["kennung"],
            empfaenger_name=daten["empfaenger"]["name"][:16],
            fassung=daten["oeffnung"].fassung,
            paypal_link=str(daten["einstellungen"]["paypal_link"]),
            jetzt=laufzeit.uhr(), nummer=gezeigt, stand=gesehen)
    except DatenFehler as fehler:
        log.warning("Bestellung nicht angelegt: %s", fehler.genauer)
        return _formular(request, fehler=fehler.satz)
    if angelegt is None:
        # Ein Riegel im Satz griff: Preis, Stand des Artikels, Angebot, Öffnung, Stufenwechsel
        # oder die Grenze offener Bestellungen. Das Formular zeigt den aktuellen Stand.
        return _formular(request, status_code=409, absage=S.SATZ_RIEGEL, **daten["formular"])
    log.info("Bestellung angelegt")
    return RedirectResponse("/shop/bestellungen", status_code=303)


@router.get("/shop/bestellungen", response_class=HTMLResponse)
def bestellungen(request: Request) -> Response:
    sitzung, sonst = _angemeldet(request, "shop_bestellungen.html", "Deine Bestellungen")
    if sitzung is None:
        assert sonst is not None
        return sonst
    laufzeit = von(request)
    try:
        einstellungen = S.lies_einstellungen(laufzeit.quelle)
        liste, gekuerzt = S.eigene_bestellungen(laufzeit.quelle, sitzung.spieler)
    except DatenFehler as fehler:
        log.warning("Bestellungen nicht lesbar: %s", fehler.genauer)
        return zeige(request, "shop_bestellungen.html", titel="Deine Bestellungen",
                     fehler=fehler.satz)
    name = S.paypal_name((einstellungen or {}).get("paypal_link"))
    for eintrag in liste:
        eintrag["zahllink"] = (S.zahllink(name, eintrag["preis_cent"])
                               if name and eintrag["zu_zahlen"] else "")
    return zeige(request, "shop_bestellungen.html", titel="Deine Bestellungen",
                 bestellungen=liste, gekuerzt=gekuerzt, einstellungen=einstellungen,
                 qr=bool(einstellungen and einstellungen.get("qr_geaendert_am")))


# --- Rechtstexte ------------------------------------------------------------------------------

RECHTSTEXTE = {
    "/agb": ("agb.txt", "Allgemeine Geschäftsbedingungen"),
    "/widerruf": ("widerruf.txt", "Widerrufsbelehrung"),
    "/widerruf/formular": ("widerrufsformular.txt", "Muster-Widerrufsformular"),
}


def _rechtstext(request: Request, pfad: str) -> HTMLResponse:
    """Die geltende Fassung - oder, ohne sie, der Entwurf mit dem Banner "nicht in Kraft".
    Die Platzhalter kommen aus shop_einstellungen."""
    datei, titel = RECHTSTEXTE[pfad]
    laufzeit = von(request)
    try:
        einstellungen = S.lies_einstellungen(laufzeit.oeffentlich)
    except DatenFehler as fehler:
        log.warning("Rechtstext ohne Einstellungen: %s", fehler.genauer)
        return zeige(request, "rechtstext.html", titel=titel, fehler=fehler.satz)
    ordner = laufzeit.einstellungen.recht_ordner
    fassung = str((einstellungen or {}).get("fassung") or "")
    gilt = RT.fassung_gilt(fassung, ordner)
    text = RT.lies(ordner, fassung if gilt else RT.ENTWURF, datei)
    werte = {name: str((einstellungen or {}).get(name) or "") for name in RT.PLATZHALTER}
    return zeige(request, "rechtstext.html", titel=titel, entwurf=not gilt,
                 fassung=fassung if gilt else "",
                 bloecke=RT.bloecke(text, werte) if text is not None else None)


@router.get("/agb", response_class=HTMLResponse)
def agb(request: Request) -> HTMLResponse:
    return _rechtstext(request, "/agb")


@router.get("/widerruf", response_class=HTMLResponse)
def widerruf(request: Request) -> HTMLResponse:
    return _rechtstext(request, "/widerruf")


@router.get("/widerruf/formular", response_class=HTMLResponse)
def widerrufsformular(request: Request) -> HTMLResponse:
    return _rechtstext(request, "/widerruf/formular")
