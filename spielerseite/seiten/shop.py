"""Der Shop ohne Abo - Sortiment, Bestellstrecke, eigene Bestellungen, QR-Bild, Rechtstexte.

ÖFFENTLICH, alle über den Zwischenspeicher: ``/shop`` (Sortiment, Preise, Kostenbalken),
``/shop/qr.png`` und die Rechtstexte ``/agb``, ``/widerruf``, ``/widerruf/formular``.

NUR FÜR KONTEN MIT VERKNÜPFTEM MINECRAFT-KONTO (in ``main.PRIVATE_PFADE``, nie zwischengespeichert):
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
    nach und bekommt bei gleichem Bild 304. Gelesen wird über den Zwischenspeicher wie jede
    öffentliche Seite - eine Flut von Anfragen hält so nicht die Verbindungen des eigenen
    Schemas besetzt, die Anmeldung und Bestellstrecke brauchen. Ein neues QR gilt darum
    nach höchstens einer Frist (``FMS_ZWISCHENSPEICHER_SEKUNDEN``); so lange kommt noch das
    alte Bild, nach dem ersten Hochladen auch noch 404."""
    try:
        bild = S.qr_bild(von(request).oeffentlich)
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
        mail = (S.letzte_mail(laufzeit.quelle, sitzung.spieler) or sitzung.mail) if zeile else ""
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
    Ein unbekannter Name ist eine Absage.

    Ob es ein Geschenk ist, entscheidet die Kennung KLEIN verglichen - wie der Riegel gegen
    ausgeblendete Abzeichen in ``_vorlauf``. Der eigene Name ist kein Geschenk, auch wenn
    ``spielernamen`` die Kennung anders schreibt; dann gilt die Kennung der Sitzung."""
    quelle = von(request).quelle
    if not angaben.empfaenger_name:
        return {"kennung": ich, "name": bekannter_name(quelle, ich), "geschenk": False}, ""
    gefunden = kennung_zum_namen(quelle, angaben.empfaenger_name)
    if gefunden is None:
        return None, S.SATZ_UNBEKANNT
    kennung, name = gefunden
    geschenk = kennung.lower() != ich.lower()
    return {"kennung": kennung if geschenk else ich, "name": name, "geschenk": geschenk}, ""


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
        # Hat der Empfänger dem Abzeichen widersprochen (FMS_ABZEICHEN_AUSGEBLENDET),
        # bekommt er keine Mitgliedschaft geschenkt: EINE Absage für jedes solche Geschenk,
        # gefragt VOR andere_stufe. Sonst verrieten 409 und Satz des Stufenwechsels jedem
        # verknüpften Konto, ob und welche Mitgliedschaft bei ihm läuft. /shop/bestellt
        # läuft ebenfalls hier durch und erreicht den Anlegesatz so nie.
        # Ein ausgeblendeter NAME heißt öffentlich "ein Mitspieler"; an einer eigenen Absage
        # wäre er zu erkennen. Darum gilt für ihn, was für jeden gilt.
        ohne_geschenk = (laufzeit.einstellungen.abzeichen_ausgeblendet
                         - laufzeit.einstellungen.namen_ausgeblendet)
        if empfaenger["geschenk"] and empfaenger["kennung"].lower() in ohne_geschenk:
            return None, _formular(request, status_code=400, absage=S.SATZ_KEIN_MITGLIED_GESCHENK,
                                   **formular)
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


def _rechtstext(request: Request, pfad: str, verlangt: str = "") -> HTMLResponse:
    """Die geltende Fassung - oder, ohne sie, der Entwurf mit dem Banner "nicht in Kraft".
    Die Platzhalter kommen aus shop_einstellungen.

    ``?fassung=`` tragen die Links in den Kästchen der Übersicht: Die Seite zeigt dann genau
    diese Fassung, wenn sie freigegeben ist und ihre Prüfsummen stimmen
    (``rechtstexte.fassung_gilt``) - auch eine, die gerade nicht gilt, dann mit einem
    Hinweis (``_hinweis``). Gefragt wird nur nach einer gültigen Fassung - der
    Zwischenspeicher bekommt so höchstens einen Schlüssel je Eintrag der Tafel. Ein
    unbekannter oder ungültiger Wert zeigt die geltende Fassung; in einen Pfad kommt der
    Parameter nur, wenn er ein Name der Tafel ist."""
    datei, titel = RECHTSTEXTE[pfad]
    laufzeit = von(request)
    ordner = laufzeit.einstellungen.recht_ordner
    verlangt_gilt = RT.fassung_gilt(verlangt, ordner)
    try:
        einstellungen = S.lies_einstellungen(laufzeit.oeffentlich)
        hinweis = _hinweis(laufzeit.oeffentlich, verlangt, einstellungen) if verlangt_gilt else ""
    except DatenFehler as fehler:
        log.warning("Rechtstext ohne Einstellungen: %s", fehler.genauer)
        return zeige(request, "rechtstext.html", titel=titel, fehler=fehler.satz)
    if verlangt_gilt:
        fassung, gilt = verlangt, True
    else:
        fassung = str((einstellungen or {}).get("fassung") or "")
        gilt = RT.fassung_gilt(fassung, ordner)
    text = RT.lies(ordner, fassung if gilt else RT.ENTWURF, datei)
    werte = {name: str((einstellungen or {}).get(name) or "") for name in RT.PLATZHALTER}
    return zeige(request, "rechtstext.html", titel=titel, entwurf=not gilt,
                 fassung=fassung if gilt else "", hinweis=hinweis,
                 bloecke=RT.bloecke(text, werte) if text is not None else None)


def _hinweis(leser: Any, verlangt: str, einstellungen: dict[str, Any] | None) -> str:
    """Der Hinweis zu einer gültigen, verlangten Fassung: "" (sie gilt), "ersetzt" (sie galt
    und gilt nicht mehr) oder "nicht_geltend" (sie gilt derzeit nicht).

    JE ANFRAGE GEGEN DIE GELTENDE: Steht die verlangte Fassung in den Einstellungen, gibt es
    keinen Hinweis - die Einstellungen kommen aus demselben Zwischenspeicher wie ``/agb``
    ohne Parameter, ein Hinweis ist also nie älter als die geltende Fassung der Seite.
    Steht dort eine andere, fragt ``shop.ist_geltende_fassung`` je Fassung nach; sagt das
    "gilt", gibt es ebenfalls keinen. Diese Frage kann einen Hinweis nur WEGNEHMEN: Gleich
    nach einem Wechsel hielten die Einstellungen die eben zugestimmte Fassung sonst noch
    für eine andere. Eine Antwort je Fassung, die älter ist als der Wechsel, macht so keinen
    Hinweis, den die Einstellungen nicht auch tragen. Stammen BEIDE noch von vor dem
    Wechsel, steht höchstens eine Frist lang der Hinweis zur vorigen Lage - so lange, wie
    ``/agb`` ohne Parameter auch noch die vorige Fassung zeigt.

    "NICHT MEHR" NUR, WAS GEGOLTEN HAT: Welche Fassung vor welcher galt, trägt weder der
    Name (frei wählbar, "etwa das Datum") noch die Reihenfolge der Tafel (ein Eintrag kommt
    irgendwo hinzu, und nach einem Rückwechsel ist die neuere die frühere). Verlässlich ist
    eine Bestellung unter ihr - der Anlegesatz nimmt nur die geltende Fassung -, und für
    genau die steht der Text da. Eine freigegebene, nie geltende Fassung bekommt den
    neutralen Satz."""
    geltende = str((einstellungen or {}).get("fassung") or "")
    if verlangt == geltende or S.ist_geltende_fassung(leser, verlangt):
        return ""
    return "ersetzt" if S.unter_fassung_bestellt(leser, verlangt) else "nicht_geltend"


@router.get("/agb", response_class=HTMLResponse)
def agb(request: Request, fassung: str = "") -> HTMLResponse:
    return _rechtstext(request, "/agb", fassung)


@router.get("/widerruf", response_class=HTMLResponse)
def widerruf(request: Request, fassung: str = "") -> HTMLResponse:
    return _rechtstext(request, "/widerruf", fassung)


@router.get("/widerruf/formular", response_class=HTMLResponse)
def widerrufsformular(request: Request, fassung: str = "") -> HTMLResponse:
    return _rechtstext(request, "/widerruf/formular", fassung)
