"""Start und Datenschutz.

Die Startseite liest zwei Kennzahlen über den Zwischenspeicher. Fehlt die Datenbank,
erscheint sie trotzdem - ohne die Zahlen und mit dem Satz an ihrer Stelle.

DIE DATENSCHUTZERKLÄRUNG nennt jede Frist und Größe, die der Code einhält, und keine davon
steht als Ziffer in der Vorlage: ``fristen`` rechnet sie aus den Einstellungen und den
Konstanten. Die Konstanten liest sie bei JEDEM Aufruf aus dem Modul, das sie festlegt
(``aufraeumen.BREMSE_TAKT_SEKUNDEN``, nicht ein importierter Name) - eine geänderte Zahl
ändert den Text mit, und die Proben können sie verstellen (``test_datenschutz.py``).

- Einzahl und Mehrzahl entstehen hier ("1 Tag", "nach 14 Tagen").
- Eine Dauer steht in Minuten, wenn sie in ganzen Minuten aufgeht, sonst in Sekunden - nie
  gerundet: Eine Frist, die auf der Seite kürzer stünde als im Code, wäre eine falsche
  Zusage.
- Wo es die Größe für einen Fall nicht gibt, steht None, und die Vorlage hat einen eigenen
  Satz: ohne Zwischenspeicher (0 Sekunden) und ohne Grenze von seite.log oder
  bibliotheken.log, jede für sich (Größe oder Zahl der älteren Dateien 0 - dann rollt
  ``RotatingFileHandler`` nie, und die Datei wächst).
"""
from __future__ import annotations

import logging
from typing import Any

from fastapi import APIRouter
from starlette.requests import Request
from starlette.responses import HTMLResponse, RedirectResponse, Response

from spielerseite import aufraeumen, auskunft, bremse, shop, vorgaenge, weltkarten, zahlung
from spielerseite.anzeige import zahl
from spielerseite.darstellung import zeige
from spielerseite.datenbank import DatenFehler
from spielerseite.einstellungen import Einstellungen
from spielerseite.laufzeit import von
from spielerseite.rechtstexte import bloecke
from spielerseite.ueberblick import lies_kennzahlen

log = logging.getLogger("spielerseite.start")

router = APIRouter()


@router.get("/", response_class=HTMLResponse)
def start(request: Request) -> HTMLResponse:
    laufzeit = von(request)
    try:
        kennzahlen = lies_kennzahlen(laufzeit.oeffentlich)
    except DatenFehler as fehler:
        log.warning("Kennzahlen nicht lesbar: %s", fehler.genauer)
        return zeige(request, "start.html", titel="Willkommen", kennzahlen=None,
                     spieladresse=laufzeit.einstellungen.spieladresse_gezeigt, fehler=fehler.satz)
    return zeige(request, "start.html", titel="Willkommen", kennzahlen=kennzahlen,
                 spieladresse=laufzeit.einstellungen.spieladresse_gezeigt)


def auskunft_an(request: Request) -> bool:
    """Nennen die Datenschutzerklärungen die Auskunft (KI-Fragen)? Ja, solange die Seite
    fragt ODER der Manager ``erklaerung`` setzt - auch wenn nur der Chat an ist oder nach
    dem Abschalten noch Fragen gespeichert sind (``Schalter.in_erklaerung``). Sonst bleibt
    ihr Text, wie er ohne Auskunft ist. Gelesen über den Zwischenspeicher wie jede
    öffentliche Seite; antwortet die Datenbank nicht, gilt der zuletzt frisch gelesene Stand
    (``Laufzeit.auskunft_erklaerung``) - eine Störung schaltet den Abschnitt weder ein noch
    aus. Der Wert aus dem Zwischenspeicher kann eine Frist alt sein; er überschreibt den
    gemerkten Stand darum nicht."""
    laufzeit = von(request)
    try:
        return auskunft.lies_schalter(laufzeit.oeffentlich).in_erklaerung
    except DatenFehler as fehler:
        log.warning("Schalter der Auskunft nicht lesbar, es gilt der letzte Stand: %s",
                    fehler.genauer)
        return laufzeit.auskunft_erklaerung


@router.get("/datenschutz", response_class=HTMLResponse)
def datenschutz(request: Request) -> HTMLResponse:
    einstellungen = von(request).einstellungen
    return zeige(request, "datenschutz.html", titel="Datenschutz",
                 adresse=einstellungen.adresse, auskunft_an=auskunft_an(request),
                 gast=_gastkauf(request), checkout=_checkout(request),
                 zahlvorgang_tage=zahlung.AUFBEWAHRUNG.days, **fristen(einstellungen))


def _checkout(request: Request) -> bool:
    """Zahlt man gerade über PayPal Checkout? Dann beschreibt Abschnitt 14 diesen Weg mit."""
    try:
        zeile = shop.lies_einstellungen(von(request).oeffentlich)
        return zahlung.gilt(zahlung.lies_an(von(request).oeffentlich),
                            (zeile or {}).get("fassung"))
    except DatenFehler:
        return False


def _gastkauf(request: Request) -> bool:
    """Sagen die geltenden AGB, dass auch Gäste bestellen? Dann sagt es Abschnitt 14 auch."""
    try:
        zeile = shop.lies_einstellungen(von(request).oeffentlich)
    except DatenFehler:
        return False
    return shop.gastkauf_offen(str((zeile or {}).get("fassung") or ""))


# 'seite' (eigener Text) vor 'haupt' (Kopie der Hauptseite) - absteigend sortiert.
EIGEN_IMPRESSUM = "SELECT inhalt FROM impressum WHERE inhalt <> '' ORDER BY schluessel DESC"


@router.get("/impressum", response_class=HTMLResponse)
def impressum(request: Request) -> Response:
    """Der Text aus dem Manager. Nur bis er das erste Mal da ist - oder ohne Datenbank -
    geht es zur Hauptseite."""
    laufzeit = von(request)
    try:
        zeilen = laufzeit.oeffentlich.frage_eigen(EIGEN_IMPRESSUM, {}, grenze=1)
    except DatenFehler as fehler:
        log.warning("Impressum nicht lesbar: %s", fehler.genauer)
        zeilen = []
    inhalt = str(zeilen[0]["inhalt"]).strip() if zeilen else ""
    if not inhalt:
        return RedirectResponse(laufzeit.einstellungen.impressum, status_code=302)
    return zeige(request, "impressum.html", titel="Impressum", bloecke=bloecke(inhalt, {}))


@router.get("/datenschutz/spielserver", response_class=HTMLResponse)
def datenschutz_spielserver(request: Request) -> HTMLResponse:
    return zeige(request, "datenschutz_spielserver.html", titel="Datenschutz auf dem Server",
                 auskunft_an=auskunft_an(request))


@router.get("/regeln", response_class=HTMLResponse)
def regeln(request: Request) -> HTMLResponse:
    return zeige(request, "regeln.html", titel="Nutzungsregeln")


@router.get("/karten", response_class=HTMLResponse)
def karten(request: Request) -> HTMLResponse:
    """Jede Welt mit ihrer eigenen Karte - ohne Datenbank."""
    return zeige(request, "karten.html", titel="Weltkarten", altfurt=weltkarten.ALTFURT,
                 bauwelten=weltkarten.BAUWELTEN, farmwelten=weltkarten.FARMWELTEN,
                 vorsilbe=von(request).einstellungen.karten_vorsilbe)


# Antwortet BlueMap unter /karte/ nicht (502-504), holt Caddy diese Seite (handle_errors in
# deploy/Caddyfile) - statt einer leeren 502 von Caddy. Die Adresse im Browser bleibt /karte/.
KARTE_NICHT_ERREICHBAR = "/karte-nicht-erreichbar"


@router.get(KARTE_NICHT_ERREICHBAR, response_class=HTMLResponse)
def karte_nicht_erreichbar(request: Request) -> HTMLResponse:
    return zeige(request, "fehler.html", titel="Karte", status_code=503,
                 satz="Die Karte ist gerade nicht erreichbar – der Spielserver läuft nicht "
                      "oder die Karte wird noch erstellt.")


def _menge(wert: int, einzahl: str, mehrzahl: str) -> str:
    return zahl(wert) + " " + (einzahl if wert == 1 else mehrzahl)


def tage(wert: int) -> str:
    """"1 Tag", "60 Tage" - für "bis zu ..." und "... nach der Einlösung"."""
    return _menge(wert, "Tag", "Tage")


def tagen(wert: int) -> str:
    """Dativ: "nach 1 Tag", "nach 14 Tagen"."""
    return _menge(wert, "Tag", "Tagen")


def dauer(sekunden: int) -> str:
    """Ganze Minuten als Minuten, sonst Sekunden - nie gerundet."""
    if sekunden % 60 == 0:
        return _menge(sekunden // 60, "Minute", "Minuten")
    return _menge(sekunden, "Sekunde", "Sekunden")


def groesse(byte: int) -> str:
    """Wie ``PROTOKOLL_GROESSE`` zählt: 1 MB sind 1.000.000 Byte."""
    if byte % 1_000_000 == 0:
        return zahl(byte // 1_000_000) + " MB"
    if byte % 1000 == 0:
        return zahl(byte // 1000) + " kB"
    return zahl(byte) + " Byte"


def grenze(byte: int, aeltere: int) -> tuple[str | None, str | None]:
    """Größe und ältere Dateien einer rollenden Datei als Text - ``(None, None)``, wenn sie
    nie rollt: Ist eins von beiden 0, wächst die Datei ohne Grenze."""
    if byte > 0 and aeltere > 0:
        return groesse(byte), ("eine ältere Datei" if aeltere == 1
                               else zahl(aeltere) + " ältere Dateien")
    return None, None


def fristen(einstellungen: Einstellungen) -> dict[str, Any]:
    """Jede Zahl der Datenschutzerklärung - bei jedem Aufruf neu gelesen."""
    # Erst hier: main bindet die Seiten ein, ein Import oben schlösse den Kreis.
    from spielerseite import main

    e = einstellungen
    protokoll_groesse, protokoll_aeltere = grenze(main.PROTOKOLL_GROESSE,
                                                  main.PROTOKOLL_VORGAENGER)
    bibliotheken_groesse, bibliotheken_aeltere = grenze(main.BIBLIOTHEKEN_GROESSE,
                                                        main.BIBLIOTHEKEN_VORGAENGER)
    return {
        "leerlauf_tagen": tagen(e.sitzung_leerlauf_tage),
        "hoechstdauer_tage": tage(e.sitzung_hoechstdauer_tage),
        "hoechstdauer_tagen": tagen(e.sitzung_hoechstdauer_tage),
        "codes_tage": tage(e.codes_aufbewahren_tage),
        # Das Konto (konten.py, vorgaenge.py).
        "geraet_tage": tage(e.geraet_tage),
        "geraet_tagen": tagen(e.geraet_tage),
        "code_minuten": dauer(e.code_minuten * 60),
        "vorgang_dauer": tage(vorgaenge.AUFBEWAHREN.days),
        "stornierte_tage": tage(e.stornierte_loeschen_tage),
        # 44m-n: None = aus; dann sagt der Text, dass der Betreiber leert.
        "belege_jahre": (None if e.belege_aufbewahren_jahre <= 0 else
                         _menge(e.belege_aufbewahren_jahre, "Jahr", "Jahre")),
        "entbannung_tage": tage(e.entbannung_antwort_tage),
        # Die Fragen an die Auskunft (auskunft.py); der Abschnitt steht nur, wenn sie an ist.
        "auskunft_tage": tage(auskunft.AUFBEWAHRUNG.days),
        "auskunft_tagen": tagen(auskunft.AUFBEWAHRUNG.days),
        "entbannung_offen": e.entbannung_offen,
        "bremse_fenster": dauer(e.bremse_fenster_sekunden),
        "bremse_takt": dauer(aufraeumen.BREMSE_TAKT_SEKUNDEN),
        "eigen_takt": dauer(aufraeumen.EIGEN_TAKT_SEKUNDEN),
        "ipv6_praefix": bremse.IPV6_PRAEFIX,
        "zwischenspeicher": (dauer(e.zwischenspeicher_sekunden)
                             if e.zwischenspeicher_sekunden > 0 else None),
        "protokoll_groesse": protokoll_groesse,
        "protokoll_aeltere": protokoll_aeltere,
        "bibliotheken_groesse": bibliotheken_groesse,
        "bibliotheken_aeltere": bibliotheken_aeltere,
    }
