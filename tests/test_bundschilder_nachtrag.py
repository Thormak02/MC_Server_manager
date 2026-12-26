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
        [e for e in L.lies_nachtraege() if e["pfad"] in {*BARREN, FREI}],
        JAR.read_text(encoding="utf-8"))
    assert [e["pfad"] for e in liste] == [*BARREN, FREI]
    return liste


def test_vorhandene_datei_bekommt_barren_und_freigabeliste():
    neu, dazu, meldungen, vermerkt = L.nachtrage_einmalig(LIVE, _liste(), set())
    assert sorted(dazu) == sorted([*BARREN, FREI]) and meldungen == []
    assert sorted(vermerkt) == sorted([*BARREN, FREI])
    markt = yaml.safe_load(neu)["bundesmarkt"]
    jar = yaml.safe_load(JAR.read_text(encoding="utf-8"))["bundesmarkt"]
    assert markt["ankauf-ohne-lohn"] == jar["ankauf-ohne-lohn"]
    assert len(markt["ankauf-ohne-lohn"]) == 28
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
    wieder, dazu, _, _ = L.nachtrage_einmalig(leer, _liste(), {*BARREN, FREI})
    assert wieder == leer and dazu == []


def test_jede_ware_hoechstens_einmal_und_nie_neben_einem_lohn():
    """Eine Freigabe neben einem Lohn waere wirkungslos und irrefuehrend."""
    markt = yaml.safe_load(JAR.read_text(encoding="utf-8"))["bundesmarkt"]
    frei = markt["ankauf-ohne-lohn"]
    assert len(set(frei)) == len(frei) and not set(frei) & set(markt["herkunft"])
