"""G50: Hochwald-Sicherungen gegen Kolben und Fluessigkeit - das leere hochwald: [] der
alten Lieferung wird live einmal durch die Vorgabe des Jars ersetzt (auch-wenn-leer)."""
from __future__ import annotations

from pathlib import Path

import yaml

from app.services import live_start_service as L

PFAD = "weltregeln.welten.hochwald"
JAR = (Path(__file__).resolve().parents[1] / "freimarken" / "paper" / "src" / "main"
       / "resources" / "config.yml")

LIVE = ("weltregeln:\n"
        "  regeln: []\n"
        "  welten:\n"
        "    kornmark: []\n"
        "    hochwald: []  # Freibau\n"
        "    nether: []\n"
        "# danach\n"
        "weltschutz:\n"
        "  besitz: [explosion]\n")


def _liste():
    return L.entfalte_nachtraege([e for e in L.lies_nachtraege() if e["pfad"] == PFAD],
                                 JAR.read_text(encoding="utf-8"))


def test_g50_eintrag_nimmt_kolben_und_fluessigkeit_aus_dem_jar():
    liste = _liste()
    assert len(liste) == 1 and liste[0]["auch-wenn-leer"] is True
    assert liste[0]["wert"] == ["kolben", "fluessigkeit"]
    jar = yaml.safe_load(JAR.read_text(encoding="utf-8"))
    assert jar["weltregeln"]["welten"]["hochwald"] == ["kolben", "fluessigkeit"]


def test_g50_leeres_wird_einmal_ersetzt_nachbarn_bleiben():
    liste = _liste()
    neu, dazu, meldungen, vermerkt = L.nachtrage_einmalig(LIVE, liste, set())
    assert dazu == [PFAD] and vermerkt == [PFAD] and meldungen == []
    welten = yaml.safe_load(neu)["weltregeln"]["welten"]
    assert welten["hochwald"] == ["kolben", "fluessigkeit"]
    assert welten["kornmark"] == [] and welten["nether"] == []
    assert "    kornmark: []\n" in neu and "    nether: []\n# danach\n" in neu
    # Einmal: wer es danach wieder auf [] setzt, behaelt es.
    zurueck, dazu, meldungen, vermerkt = L.nachtrage_einmalig(LIVE, liste, {PFAD})
    assert zurueck == LIVE and dazu == []


def test_g50_eigener_wert_bleibt():
    liste = _liste()
    eigen = LIVE.replace("hochwald: []  # Freibau", "hochwald: [explosion]")
    neu, dazu, meldungen, vermerkt = L.nachtrage_einmalig(eigen, liste, set())
    assert neu == eigen and dazu == [] and vermerkt == [PFAD]
