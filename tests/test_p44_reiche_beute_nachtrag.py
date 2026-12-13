"""P44 Nacharbeit: Reiche Beute des Jaegers kommt live einmal an (auch-wenn-leer)."""
from __future__ import annotations

from pathlib import Path

import yaml

from app.services import live_start_service as L

PFAD = "fertigkeiten.berufe.jaeger"
JAR = (Path(__file__).resolve().parents[1] / "freimarken" / "paper" / "src" / "main"
       / "resources" / "config.yml")

LIVE = ("fertigkeiten:\n"
        "  an: true\n"
        "  berufe:\n"
        "    bergmann: []\n"
        "    jaeger: []\n"
        "    baumeister: []\n"
        "# danach\n"
        "verdienst:\n"
        "  an: true\n")


def _liste():
    return L.entfalte_nachtraege([e for e in L.lies_nachtraege() if e["pfad"] == PFAD],
                                 JAR.read_text(encoding="utf-8"))


def test_44pn_repo_eintrag_nimmt_den_jaeger_aus_dem_jar():
    liste = _liste()
    assert len(liste) == 1 and liste[0]["auch-wenn-leer"] is True
    jar = yaml.safe_load(JAR.read_text(encoding="utf-8"))
    assert liste[0]["wert"] == jar["fertigkeiten"]["berufe"]["jaeger"]
    assert liste[0]["wert"][0]["art"] == "reiche-beute"


def test_44pn_leeres_wird_einmal_ersetzt_rest_bleibt():
    liste = _liste()
    neu, dazu, meldungen, vermerkt = L.nachtrage_einmalig(LIVE, liste, set())
    assert dazu == [PFAD] and vermerkt == [PFAD] and meldungen == []
    daten = yaml.safe_load(neu)
    assert daten["fertigkeiten"]["berufe"]["jaeger"] == liste[0]["wert"]
    # Nur der Jaeger: Nachbarn und alles danach unveraendert.
    assert daten["fertigkeiten"]["berufe"]["bergmann"] == []
    assert daten["fertigkeiten"]["berufe"]["baumeister"] == []
    assert daten["verdienst"] == {"an": True}
    assert "    bergmann: []\n" in neu and "    baumeister: []\n# danach\n" in neu
    # Einmal: vermerkt heisst nie wieder, auch wenn er wieder [] setzt.
    zurueck, dazu, meldungen, vermerkt = L.nachtrage_einmalig(LIVE, liste, {PFAD})
    assert zurueck == LIVE and dazu == [] and vermerkt == []


def test_44pn_eigener_wert_bleibt_ohne_schalter_nichts():
    liste = _liste()
    eigen = LIVE.replace("    jaeger: []\n", "    jaeger:\n      - art: reiche-beute\n"
                         "        an: false\n")
    neu, dazu, meldungen, vermerkt = L.nachtrage_einmalig(eigen, liste, set())
    assert neu == eigen and dazu == [] and vermerkt == [PFAD]
    # Ohne den Schalter bleibt ein [] wie bisher stehen (nur vermerkt).
    ohne = [dict(liste[0])]
    ohne[0].pop("auch-wenn-leer")
    neu, dazu, meldungen, vermerkt = L.nachtrage_einmalig(LIVE, ohne, set())
    assert neu == LIVE and dazu == [] and vermerkt == [PFAD]
    # Fehlt der Schluessel ganz, traegt der gewoehnliche Weg ihn nach.
    fehlt = LIVE.replace("    jaeger: []\n", "")
    neu, dazu, meldungen, vermerkt = L.nachtrage_einmalig(fehlt, liste, set())
    assert dazu == [PFAD] and yaml.safe_load(neu)["fertigkeiten"]["berufe"]["jaeger"] \
        == liste[0]["wert"]
    # Ein altes Jar (Wert selbst []): nichts tun, nicht vermerken - der naechste Start mit
    # dem neuen Jar traegt nach.
    alt = [dict(liste[0], wert=[])]
    neu, dazu, meldungen, vermerkt = L.nachtrage_einmalig(LIVE, alt, set())
    assert neu == LIVE and dazu == [] and vermerkt == []
    # Mit Kommentar hinter dem [] wird ebenfalls ersetzt.
    kommentar = LIVE.replace("    jaeger: []\n", "    jaeger: []  # aus\n")
    neu, dazu, meldungen, vermerkt = L.nachtrage_einmalig(kommentar, liste, set())
    assert dazu == [PFAD] and "# aus" not in neu
