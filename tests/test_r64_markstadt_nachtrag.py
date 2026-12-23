"""R64: In der Markstadt erscheint von selbst nichts - die zwei Spielregeln kommen auf einem
bestehenden Server einmal dazu, die Eintraege der anderen Welten bleiben."""
from __future__ import annotations

from pathlib import Path

import yaml

from app.services import live_start_service as L

PFADE = ["weltschutz.spielregeln.markstadt." + r for r in ("spawn_mobs", "spawn_monsters")]
JAR = (Path(__file__).resolve().parents[1] / "freimarken" / "paper" / "src" / "main"
       / "resources" / "config.yml")
LIVE = ("weltschutz:\n"
        "  spielregeln:\n"
        "    markstadt:\n"
        "      spawn_patrols: false\n"
        "      spawn_wardens: false\n"
        "    hafenwerder:\n"
        "      spawn_patrols: false\n"
        "# danach\n"
        "ankunft:\n"
        "  an: true\n")


def _liste():
    return L.entfalte_nachtraege([e for e in L.lies_nachtraege() if e["pfad"] in PFADE],
                                 JAR.read_text(encoding="utf-8"))


def test_r64_regeln_kommen_einmal_dazu():
    liste = _liste()
    assert [e["wert"] for e in liste] == [False, False]
    neu, dazu, meldungen, vermerkt = L.nachtrage_einmalig(LIVE, liste, set())
    assert dazu == PFADE and vermerkt == PFADE and meldungen == []
    regeln = yaml.safe_load(neu)["weltschutz"]["spielregeln"]
    assert regeln["markstadt"] == {"spawn_patrols": False, "spawn_wardens": False,
                                   "spawn_mobs": False, "spawn_monsters": False}
    assert regeln["hafenwerder"] == {"spawn_patrols": False}
    assert "# danach\n" in neu
    # Wer die Zeilen danach streicht, bekommt sie nicht wieder.
    assert L.nachtrage_einmalig(LIVE, liste, set(PFADE))[:2] == (LIVE, [])


def test_r64_eigener_wert_bleibt():
    eigen = LIVE.replace("    markstadt:\n",
                         "    markstadt:\n      spawn_mobs: true\n      spawn_monsters: true\n")
    neu, dazu, _, vermerkt = L.nachtrage_einmalig(eigen, _liste(), set())
    assert neu == eigen and dazu == [] and vermerkt == PFADE
