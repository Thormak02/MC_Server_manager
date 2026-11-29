"""Bausteine der Shop-Proben: Rechtstexte im Probenordner, ein offener Shop, Artikel.

Die Rechtstexte liegen in ``tmp_path`` und nie unter ``spielerseite/recht/``: Die Proben
hängen nicht an den echten Entwürfen, und die Tafel der Freigaben (``FREIGEGEBEN``) setzt
jede Probe selbst (``monkeypatch``). Jede Zahl, auf die sich eine Probe verlässt, steht hier
oder in der Probe - nicht in einer Vorgabe ab Werk.

Keine Mailadresse als Text im Paket (test_grenzen): Die Adressen der Proben entstehen aus
Teilen.
"""
from __future__ import annotations

from datetime import datetime
from pathlib import Path
from typing import Any, Iterable

import pytest

from spielerseite import rechtstexte as RT
from spielerseite.tests.hilfen import START, Aufbau, baue, naiv

FASSUNG = "2026-12-01"
AT = chr(64)
MAIL = "kaeufer" + AT + "probe.example"
BETREIBER_MAIL = "betreiber" + AT + "probe.example"
PAYPAL = "https://paypal.me/ProbeKasse"

TEXTE = {
    "agb.txt": ("## Geltung\n\nVertragspartner ist {betreiber_name}.\n{betreiber_anschrift}\n\n"
                "- erster Punkt\n- zweiter Punkt\n\nBereitstellung {bearbeitungszeit}.\n"),
    "widerruf.txt": "## Widerrufsrecht\n\nSie haben vierzehn Tage.\nZweite Zeile.\n",
    "widerrufsformular.txt": ("## Muster-Widerrufsformular\n\nAn {betreiber_name}, "
                              "{betreiber_mail}, {betreiber_telefon}\n"),
}

EINSTELLUNGEN: dict[str, Any] = dict(
    schluessel="shop", offen=1, paypal_link=PAYPAL, qr_png=None, qr_geaendert_am=None,
    bearbeitungszeit="binnen zweier Tage", monatskosten_cent=2000, max_offene=3,
    kaffee_min_cent=100, kaffee_max_cent=10000, fassung=FASSUNG, postfach_bereit=1,
    betreiber_name="Probe Betreiber", betreiber_anschrift="Probeweg Eins\nProbestadt",
    betreiber_mail=BETREIBER_MAIL, betreiber_telefon="", geaendert_am=naiv(START))


def artikel(kennung: str, **anders: Any) -> dict[str, Any]:
    zeile: dict[str, Any] = dict(artikel=kennung, art="goldmark", name="Goldmark " + kennung,
                                 inhalt="Goldmark auf dein Konto", preis_cent=1000, goldmark=55,
                                 tage=0, stufe="", rechte="", verschenkbar=1, aktiv=1,
                                 reihenfolge=1, geaendert_am=naiv(START))
    zeile.update(anders)
    return zeile


SORTIMENT = [
    artikel("gold10"),
    artikel("gutschein5", art="gutschein", name="Gutschein", inhalt="Ein Code zum Weitergeben",
            preis_cent=500, goldmark=25, verschenkbar=0, reihenfolge=2),
    artikel("foerderer", art="mitgliedschaft", name="Förderer", inhalt="Zuschlag\nAbzeichen",
            preis_cent=1050, goldmark=0, tage=30, stufe="foerderer",
            rechte="freimarken.extra.parzellen.2", reihenfolge=3),
    artikel("kaffee", art="kaffeekasse", name="Kaffeekasse", inhalt="", preis_cent=0,
            goldmark=0, verschenkbar=0, reihenfolge=4),
]


def rechtsordner(wurzel: Path, *, fassungen: Iterable[str] = (FASSUNG,)) -> Path:
    """Ein Ordner mit Entwurf und Fassungen - Dateien in UTF-8 mit LF."""
    ordner = wurzel / "recht"
    for name in (RT.ENTWURF, *fassungen):
        (ordner / name).mkdir(parents=True)
        for datei, text in TEXTE.items():
            vorne = "ENTWURF " if name == RT.ENTWURF else ""
            (ordner / name / datei).write_text(vorne + text, encoding="utf-8", newline=chr(10))
    return ordner


def tafel(ordner: Path, fassung: str = FASSUNG) -> dict[str, str]:
    return {datei: RT.summe(ordner / fassung / datei) for datei in RT.DATEIEN}


def gib_frei(monkeypatch: pytest.MonkeyPatch, ordner: Path, fassung: str = FASSUNG) -> None:
    monkeypatch.setattr(RT, "FREIGEGEBEN", {fassung: tafel(ordner, fassung)})


def offener_shop(tmp_path: Path, monkeypatch: pytest.MonkeyPatch, *, quelle: Any = None,
                 einstellungen: dict[str, Any] | None = None,
                 sortiment: Iterable[dict[str, Any]] = SORTIMENT, **anders: Any) -> Aufbau:
    """Ein Shop, in dem jede Bedingung zum Öffnen erfüllt ist - die Proben verderben je eine."""
    ordner = rechtsordner(tmp_path)
    gib_frei(monkeypatch, ordner)
    a = baue(quelle=quelle, recht_ordner=ordner, **anders)
    a.quelle.eigen.lege("shop_einstellungen", {**EINSTELLUNGEN, **(einstellungen or {})})
    for zeile in sortiment:
        a.quelle.eigen.lege("shop_sortiment", zeile)
    return a


def bestellung(nummer: str, spieler: str, *, preis_cent: int = 1000,
               angelegt: datetime = START, **anders: Any) -> dict[str, Any]:
    """Eine Zeile in ``bestellungen``, an der Seite vorbei."""
    zeile: dict[str, Any] = dict(
        nummer=nummer, spieler=spieler, empfaenger=spieler, empfaenger_name="", artikel="gold10",
        art="goldmark", name="Goldmark gold10", inhalt="", preis_cent=preis_cent, goldmark=55,
        tage=0, stufe="", rechte="", mail=MAIL, fassung=FASSUNG, zustimmung_beginn=1,
        zustimmung_erloeschen=1, zustimmung_alter=1, angelegt_am=naiv(angelegt))
    zeile.update(anders)
    return zeile


def stand(nummer: str, zustand: str, *, geaendert: datetime = START,
          bezahlt: datetime | None = None) -> dict[str, Any]:
    """Eine Zeile in ``bestellstand`` (schreibt sonst der Manager)."""
    return dict(nummer=nummer, zustand=zustand,
                bezahlt_am=naiv(bezahlt) if bezahlt is not None else None,
                freigeschaltet_am=None, geaendert_am=naiv(geaendert))
