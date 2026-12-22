"""Eingang: Lieferungen vom NAS auf den Server-PC [R58, Nutzerentscheid 22.12.2026].

Der Manager laeuft als SYSTEM und erreicht das NAS nicht (WinError 1312, siehe
``scripts/setup_nas_sync.ps1``). Die geplante Aufgabe des NAS-Abgleichs laeuft als Benutzer
und spiegelt darum ``<NAS-Logordner>\\eingang`` nach ``data/eingang``. Der Spiegel kann
jederzeit halb sein - robocopy kopiert Datei fuer Datei, und eine Freigabe kann mitten im
Kopieren ankommen. Darum gilt eine Lieferung erst, wenn ihre Fertig-Marke ``fertig.txt`` den
Abdruck genau des Inhalts nennt, der daneben liegt. Die Marke schreibt
``scripts/eingang_freigeben.py`` als Letztes.

Unterordner: ``altfurt`` (die ganze Bauseite, wie ``data/altfurt``) und ``wartung`` (die
Ruecklieferung einer Wartungspause, mit der Zeile ``basis: <abdruck>`` der Live-Welt, aus der
sie entstand).

Der Abdruck ist EINE Regel fuer Bauseite, Eingang und Wartung (``ordner_abdruck``): Pfad und
Inhalt jeder Datei, nicht Zeitstempel - eine neu kopierte, gleiche Lieferung gilt als gleich.
"""
from __future__ import annotations

import hashlib
import shutil
import threading
from pathlib import Path

from app.core.config import get_settings

MARKE = "fertig.txt"
# Werkzeug, Zwischenstaende und die Marke selbst zaehlen nicht zum Abdruck.
OHNE = ("werkzeug", "__pycache__", MARKE)
# Zwei Starts gleichzeitig duerften die Lieferung nicht doppelt umbenennen.
_SPERRE = threading.Lock()


def eingang_ordner() -> Path:
    return Path(get_settings().data_dir) / "eingang"


def ordner_abdruck(ordner: Path) -> str:
    """Pfad und Inhalt jeder Datei unter ``ordner`` (ohne ``OHNE`` und ``.pyc``)."""
    ordner = Path(ordner)
    summe = hashlib.sha256()
    for datei in sorted(p for p in ordner.rglob("*") if p.is_file()):
        teile = datei.relative_to(ordner).parts
        if any(t in OHNE for t in teile) or datei.suffix == ".pyc":
            continue
        summe.update(("/".join(teile) + "|").encode("utf-8"))
        with datei.open("rb") as rein:
            for stueck in iter(lambda: rein.read(1 << 20), b""):
                summe.update(stueck)
    return summe.hexdigest()


def lies_marke(ordner: Path) -> dict[str, str] | None:
    """``fertig.txt``: erste Zeile der Abdruck, danach Zeilen ``schluessel: wert``.

    None ohne Marke oder mit leerer erster Zeile."""
    try:
        zeilen = (Path(ordner) / MARKE).read_text(encoding="utf-8").splitlines()
    except (OSError, UnicodeDecodeError):
        return None
    if not zeilen or not zeilen[0].strip():
        return None
    marke = {"abdruck": zeilen[0].strip()}
    for zeile in zeilen[1:]:
        schluessel, trenner, wert = zeile.partition(":")
        if trenner and schluessel.strip() and schluessel.strip() != "abdruck":
            marke[schluessel.strip()] = wert.strip()
    return marke


def vollstaendig(ordner: Path) -> dict[str, str] | None:
    """Die Marke, wenn der Inhalt genau ihr entspricht - sonst None (keine Marke, halb
    gespiegelt oder nach der Freigabe noch veraendert)."""
    marke = lies_marke(ordner)
    if marke is None or ordner_abdruck(ordner) != marke["abdruck"]:
        return None
    return marke


def uebernimm_bauseite() -> list[str]:
    """Die Altfurt-Lieferung aus ``eingang/altfurt`` nach ``data/altfurt`` - nur mit gueltiger
    Fertig-Marke und nur, wenn sie von der bisherigen abweicht. Zeilen fuer Konsole und
    Protokoll; wirft nie."""
    with _SPERRE:
        try:
            return _uebernimm_bauseite()
        except Exception as fehler:  # noqa: BLE001 - der Start darf nie an der Lieferung haengen
            return ["Eingang: Altfurt-Lieferung nicht uebernommen (" + type(fehler).__name__
                    + ": " + str(fehler)[:120] + ")."]


def _uebernimm_bauseite() -> list[str]:
    from app.services import live_start_service as L

    quelle = eingang_ordner() / L.BAUSEITE_ORDNER
    if not quelle.is_dir():
        return []
    marke = lies_marke(quelle)
    if marke is None:
        return ["Eingang: Altfurt-Lieferung ohne Fertig-Marke - nicht uebernommen."]
    if ordner_abdruck(quelle) != marke["abdruck"]:
        return ["Eingang: Altfurt-Lieferung noch unvollstaendig (Spiegel laeuft) - bisherige "
                "Lieferung bleibt."]
    if marke["abdruck"] == L.bauseite_abdruck(L.bauseite_ordner()):
        return []
    ziel = L.bauseite_ordner()
    neu = ziel.with_name(ziel.name + ".neu")
    vorher = ziel.with_name(ziel.name + "-vorher")
    if neu.exists():  # Rest eines abgebrochenen Laufs
        shutil.rmtree(neu)
    shutil.copytree(quelle, neu, ignore=shutil.ignore_patterns("werkzeug", "__pycache__", "*.pyc"))
    # Die Kopie muss genau der Marke entsprechen, bevor sie die Lieferung ersetzt.
    if ordner_abdruck(neu) != marke["abdruck"]:
        shutil.rmtree(neu, ignore_errors=True)
        return ["Eingang: Altfurt-Lieferung beim Kopieren veraendert - bisherige Lieferung bleibt."]
    hinweis = ""
    if ziel.exists():
        if vorher.exists():
            shutil.rmtree(vorher)
            hinweis = ", aeltere Vorfassung entfernt"
        ziel.rename(vorher)
        hinweis += ", bisherige als " + vorher.name + " behalten"
    neu.rename(ziel)
    kurz = marke["abdruck"][:12]
    return ["Eingang: Altfurt-Lieferung uebernommen (Abdruck " + kurz + hinweis + ")."]
