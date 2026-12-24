"""Bilder der Spielerseite: Titel-, Orts- und Gegenstandsbilder unter ``statisch/bilder/``.

ABLAGE
- ``titel/<schluessel>.webp`` (1600 breit) und ``orte/<schluessel>.webp`` (1200 breit), je mit
  einer Vorschau ``<schluessel>-600.webp``
- ``gegenstand/<id>.webp`` (128) und ``gegenstand/<id>-64.webp``
- ``bilder.json``: Maße, Alt-Text und Unterschrift je Bild, Name je Gegenstand und unter
  ``karte`` die Zuordnung Ortsname der Karte -> Schlüssel. Die Datei ist öffentlich (sie
  liegt unter /statisch) und enthält darum nichts außer diesen Angaben.

SICHER
Ein Schlüssel gilt nur, wenn er ``MUSTER_SCHLUESSEL`` folgt, im Manifest steht und seine
Dateien existieren. Die Vorlagen setzen den Pfad immer hinter das feste Präfix
``/statisch/bilder/``; ein Bild aus einer fremden Quelle gibt es nicht. Die Maße kommen
aus dem Manifest (kein Pillow zur Laufzeit), damit die Seite beim Laden nicht springt.

Das Manifest wird nur neu gelesen, wenn sich Zeit oder Größe geändert haben.
"""
from __future__ import annotations

import json
import re
import threading
from dataclasses import dataclass
from pathlib import Path
from typing import Any

ORDNER = Path(__file__).resolve().parent / "statisch" / "bilder"
MANIFEST = ORDNER / "bilder.json"
MUSTER_SCHLUESSEL = re.compile(r"[a-z0-9_]{1,64}")
ARTEN = ("titel", "orte")


@dataclass(frozen=True)
class Bild:
    ordner: str          # "titel" oder "orte"
    schluessel: str
    breite: int
    hoehe: int
    v_breite: int
    v_hoehe: int
    alt: str
    unterschrift: str
    # Groessere Fassungen fuer breite und hochaufloesende Bildschirme: <schluessel>-<breite>.webp
    weitere: tuple[int, ...] = ()

    @property
    def pfad(self) -> str:
        """Relativ zu ``/statisch/bilder/``."""
        return f"{self.ordner}/{self.schluessel}.webp"

    @property
    def vorschau(self) -> str:
        return f"{self.ordner}/{self.schluessel}-600.webp"

    @property
    def srcset(self) -> str:
        """Alle Fassungen mit ihrer Breite - der Browser nimmt die passende."""
        fassungen = [(self.vorschau, self.v_breite), (self.pfad, self.breite)]
        fassungen += [(f"{self.ordner}/{self.schluessel}-{b}.webp", b) for b in self.weitere]
        return ", ".join(f"/statisch/bilder/{pfad} {b}w" for pfad, b in fassungen)


@dataclass(frozen=True)
class Bestand:
    bilder: dict[tuple[str, str], Bild]
    gegenstaende: dict[str, str]          # id -> deutscher Name
    karte: dict[str, str]                 # Ortsname -> Schlüssel unter orte/


LEER = Bestand({}, {}, {})


def _zahl(wert: Any) -> int | None:
    return wert if isinstance(wert, int) and not isinstance(wert, bool) and 0 < wert <= 4000 else None


def _text(wert: Any) -> str:
    return wert.strip() if isinstance(wert, str) else ""


def baue(daten: Any, ordner: Path = ORDNER) -> Bestand:
    if not isinstance(daten, dict):
        return LEER
    bilder: dict[tuple[str, str], Bild] = {}
    for art in ARTEN:
        eintraege = daten.get(art)
        if not isinstance(eintraege, dict):
            continue
        for schluessel, e in eintraege.items():
            if not isinstance(schluessel, str) or not MUSTER_SCHLUESSEL.fullmatch(schluessel):
                continue
            if not isinstance(e, dict):
                continue
            masse = [_zahl(e.get(k)) for k in ("breite", "hoehe", "v_breite", "v_hoehe")]
            alt = _text(e.get("alt"))
            if None in masse or not alt:
                continue
            roh_weitere = e.get("weitere")
            weitere = tuple(b for b in (roh_weitere if isinstance(roh_weitere, list) else [])
                            if _zahl(b) and (ordner / art / f"{schluessel}-{b}.webp").is_file())
            bild = Bild(art, schluessel, *masse, alt=alt,  # type: ignore[misc]
                        unterschrift=_text(e.get("unterschrift")), weitere=weitere)
            if (ordner / bild.pfad).is_file() and (ordner / bild.vorschau).is_file():
                bilder[(art, schluessel)] = bild
    gegenstaende: dict[str, str] = {}
    roh = daten.get("gegenstand")
    if isinstance(roh, dict):
        for kennung, e in roh.items():
            if not isinstance(kennung, str) or not MUSTER_SCHLUESSEL.fullmatch(kennung):
                continue
            name = _text(e.get("name")) if isinstance(e, dict) else ""
            if name and (ordner / "gegenstand" / f"{kennung}.webp").is_file() \
                    and (ordner / "gegenstand" / f"{kennung}-64.webp").is_file():
                gegenstaende[kennung] = name
    karte: dict[str, str] = {}
    roh = daten.get("karte")
    if isinstance(roh, dict):
        for name, schluessel in roh.items():
            if isinstance(name, str) and isinstance(schluessel, str) \
                    and ("orte", schluessel) in bilder:
                karte[name] = schluessel
    return Bestand(bilder, gegenstaende, karte)


_sperre = threading.Lock()
_stand: dict[Path, tuple[tuple, Bestand]] = {}


def kennung(manifest: Path = MANIFEST) -> tuple:
    try:
        st = manifest.stat()
    except OSError:
        return ()
    # Auch die Ordner: Wer eine Datei dazulegt oder entfernt, aendert die Zeit des Ordners -
    # das Manifest allein bliebe gleich, und der Bestand zeigte weiter das Alte.
    ordner = []
    for unter in (*ARTEN, "gegenstand"):
        try:
            ordner.append((manifest.parent / unter).stat().st_mtime_ns)
        except OSError:
            ordner.append(0)
    return (st.st_mtime_ns, st.st_size, *ordner)


def lade(manifest: Path = MANIFEST) -> Bestand:
    stand = kennung(manifest)
    if not stand:
        return LEER
    with _sperre:
        alt = _stand.get(manifest)
        if alt is not None and alt[0] == stand:
            return alt[1]
    try:
        bestand = baue(json.loads(manifest.read_text(encoding="utf-8")), manifest.parent)
    except (OSError, UnicodeDecodeError, ValueError):
        bestand = LEER
    with _sperre:
        _stand[manifest] = (stand, bestand)
    return bestand


def hole(schluessel: str, art: str = "orte") -> Bild | None:
    """Ein Titel- oder Ortsbild, sonst ``None`` (dann zeigt die Vorlage keins)."""
    return lade().bilder.get((art, schluessel))


def titel(schluessel: str) -> Bild | None:
    return hole(schluessel, "titel")


def zum_ort(name: str) -> Bild | None:
    """Das Bild zu einem Ortsnamen der Karte (``karte.json``), sonst ``None``."""
    schluessel = lade().karte.get(name)
    return hole(schluessel) if schluessel else None


def gegenstand(kennung_: str) -> str | None:
    """Der deutsche Name eines Gegenstands mit Bild, sonst ``None``."""
    return lade().gegenstaende.get(kennung_)
