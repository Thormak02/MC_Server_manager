"""[26.12.2026] Die abgewiesenen Bundschilder am Markt: Barren und Freigabeliste kommen vor dem
Start einmal in die vorhandene config.yml - in der Form, in der sie auf dem Server steht."""
from __future__ import annotations

from pathlib import Path

import yaml

from app.services import live_start_service as L

JAR = (Path(__file__).resolve().parents[1] / "freimarken" / "paper" / "src" / "main"
       / "resources" / "config.yml")
BARREN = ["bundesmarkt.herkunft." + b + "_ingot" for b in ("copper", "gold", "iron")]
FREI = "bundesmarkt.ankauf-ohne-lohn"
LISTE = "bundesmarkt.grundpreise"
LIVE = ("bundesmarkt:\n"
        "  tagesdeckel: 0\n"
        "  ankauf-hoechstens-lohn-prozent: 100\n"
        "  herkunft:\n"
        "    ancient_debris:\n"
        "    - ancient_debris\n"
        "    sweet_berries:\n"
        "    - sweet_berry_bush\n"
        "# danach\n"
        "zeit:\n"
        "  zone: Europe/Berlin\n")


def _liste():
    liste = L.entfalte_nachtraege(
        [e for e in L.lies_nachtraege() if e["pfad"] in {*BARREN, FREI, LISTE}],
        JAR.read_text(encoding="utf-8"))
    assert [e["pfad"] for e in liste] == [*BARREN, FREI, LISTE]
    return liste


def test_vorhandene_datei_bekommt_barren_und_freigabeliste():
    neu, dazu, meldungen, vermerkt = L.nachtrage_einmalig(LIVE, _liste(), set())
    assert sorted(dazu) == sorted([*BARREN, FREI, LISTE]) and meldungen == []
    assert sorted(vermerkt) == sorted([*BARREN, FREI, LISTE])
    markt = yaml.safe_load(neu)["bundesmarkt"]
    jar = yaml.safe_load(JAR.read_text(encoding="utf-8"))["bundesmarkt"]
    assert markt["ankauf-ohne-lohn"] == jar["ankauf-ohne-lohn"]
    assert len(markt["ankauf-ohne-lohn"]) == 28
    assert markt["grundpreise"] == jar["grundpreise"]
    assert markt["grundpreise"]["diamond"] == 100 and markt["grundpreise"]["stone"] == 0.4
    assert markt["herkunft"]["iron_ingot"] == ["iron_ore", "deepslate_iron_ore"]
    assert markt["herkunft"]["ancient_debris"] == ["ancient_debris"]
    assert markt["ankauf-hoechstens-lohn-prozent"] == 100
    assert yaml.safe_load(neu)["zeit"] == {"zone": "Europe/Berlin"}


def test_leere_liste_wird_einmal_ersetzt_eigene_bleibt():
    leer = LIVE.replace("  herkunft:\n", "  ankauf-ohne-lohn: []\n  herkunft:\n")
    neu, dazu, _, _ = L.nachtrage_einmalig(leer, _liste(), set())
    assert FREI in dazu and "leather" in yaml.safe_load(neu)["bundesmarkt"]["ankauf-ohne-lohn"]
    eigen = LIVE.replace("  herkunft:\n", "  ankauf-ohne-lohn: [leather]\n  herkunft:\n")
    neu, dazu, _, _ = L.nachtrage_einmalig(eigen, _liste(), set())
    assert FREI not in dazu
    assert yaml.safe_load(neu)["bundesmarkt"]["ankauf-ohne-lohn"] == ["leather"]
    # Wer sie danach wieder leert, behaelt es.
    wieder, dazu, _, _ = L.nachtrage_einmalig(leer, _liste(), {*BARREN, FREI, LISTE})
    assert wieder == leer and dazu == []


def test_jede_ware_hoechstens_einmal_und_nie_neben_einem_lohn():
    """Eine Freigabe neben einem Lohn waere wirkungslos und irrefuehrend."""
    markt = yaml.safe_load(JAR.read_text(encoding="utf-8"))["bundesmarkt"]
    frei = markt["ankauf-ohne-lohn"]
    assert len(set(frei)) == len(frei) and not set(frei) & set(markt["herkunft"])


def test_preisliste_ohne_kreislauf_beim_handwerk():
    """Aus einer Ware wird durch Handwerk nie eine, fuer die der Bund mehr zahlt als fuer die
    Zutaten - sonst waere die Werkbank die beste Arbeit. Und der Smaragd bleibt unten: Ein
    Dorfbewohner gibt ihn fuer 32 Stoecke (vier Staemme)."""
    p = yaml.safe_load(JAR.read_text(encoding="utf-8"))["bundesmarkt"]["grundpreise"]
    assert 4 * p["oak_planks"] < p["oak_log"]
    assert p["bread"] < 3 * p["wheat"]
    assert p["lantern"] < 8 / 9 * p["iron_ingot"]
    assert p["white_wool"] < 4 * p["string"]
    assert p["emerald"] <= 15 < 26 * p["potato"]
    assert p["diamond"] == max(p.values()) == 100


ERZE = ["wolken.erze." + n + "-prozent" for n in ("grund", "je-stufe", "hoechst")]
RUTE = "spezialwerkzeuge.arten.wuenschelrute.reparatur-je-punkt"
ALT = ("wolken:\n  erze:\n    # Wie oft\n    grund-prozent: 15  # Kommentar bleibt\n"
       "    je-stufe-prozent: 2\n    hoechst-prozent: 40\n"
       "spezialwerkzeuge:\n  arten:\n    wuenschelrute:\n      reparatur-je-punkt: 40\n")


def _ersetzungen(vorgabe=None):
    return L.entfalte_nachtraege([e for e in L.lies_nachtraege() if "statt" in e],
                                 vorgabe or JAR.read_text(encoding="utf-8"))


def test_alte_vorgabe_wird_einmal_ersetzt():
    """[27.12.2026] Weniger Erz aus dem Generator, teurere Wuenschelrute - auch auf einem
    Server, in dessen Datei die alten Zahlen stehen."""
    liste = _ersetzungen()
    assert [e["pfad"] for e in liste] == [*ERZE, RUTE]
    neu, dazu, meldungen, vermerkt = L.nachtrage_einmalig(ALT, liste, set())
    assert len(dazu) == len(vermerkt) == 4 and meldungen == []
    assert "    grund-prozent: 10  # Kommentar bleibt\n    je-stufe-prozent: 1\n" in neu
    assert "    hoechst-prozent: 20\n" in neu and "reparatur-je-punkt: 200\n" in neu
    # Stellt der Betreiber es danach zurueck, bleibt es dabei.
    assert L.nachtrage_einmalig(ALT, liste, set(vermerkt))[0] == ALT


def test_eigener_wert_und_fehlende_zeile_bleiben():
    eigen = ALT.replace("grund-prozent: 15", "grund-prozent: 25").replace(
        "    hoechst-prozent: 40\n", "")
    neu, dazu, _, vermerkt = L.nachtrage_einmalig(eigen, _ersetzungen(), set())
    assert "grund-prozent: 25" in neu and "hoechst-prozent" not in neu
    assert len(dazu) == 2 and len(vermerkt) == 4


def test_altes_jar_ersetzt_nichts_und_vermerkt_nichts():
    neu, dazu, _, vermerkt = L.nachtrage_einmalig(ALT, _ersetzungen(ALT), set())
    assert neu == ALT and dazu == [] and vermerkt == []
