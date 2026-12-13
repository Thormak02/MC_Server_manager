"""Die Werksposten der weiteren Heimatpunkte kommen live einmal nach [I44-Nacharbeit]."""
from __future__ import annotations

from pathlib import Path

import yaml

from app.services import live_start_service as L

PFADE = ("muenzhaus.kosmetik.posten.heimatplatz-eins",
         "muenzhaus.kosmetik.posten.heimatplatz-zwei")

LIVE = """\
muenzhaus:
  kosmetik:
    posten:
      titel-wanderer:
        art: titel
        preis: 2
    anzeige:
      chat: true
"""


def _echte_vorgabe() -> str:
    return (Path(__file__).resolve().parents[1] / "freimarken" / "paper" / "src" / "main"
            / "resources" / "config.yml").read_text(encoding="utf-8")


def _konkret() -> list[dict]:
    eintraege = [e for e in L.lies_nachtraege() if e["pfad"] in PFADE]
    return L.entfalte_nachtraege(eintraege, _echte_vorgabe())


def test_44i_n2_liste_im_repo_nimmt_die_posten_aus_dem_jar():
    eintraege = {e["pfad"]: e for e in L.lies_nachtraege()}
    for pfad in PFADE:
        assert eintraege[pfad].get("aus-vorgabe") is True and "wert" not in eintraege[pfad]
        assert eintraege[pfad]["im-eintrag"] == "muenzhaus.kosmetik.posten"
    werte = {e["pfad"]: e["wert"] for e in _konkret()}
    assert werte == {PFADE[0]: {"art": "heimatplatz", "preis": 5},
                     PFADE[1]: {"art": "heimatplatz", "preis": 8}}


def test_44i_n3_nachtrag_einmal_und_gestrichen_bleibt_gestrichen():
    liste = _konkret()
    neu, dazu, meldungen, vermerkt = L.nachtrage_einmalig(LIVE, liste, set())
    assert dazu == list(PFADE) and meldungen == []
    posten = yaml.safe_load(neu)["muenzhaus"]["kosmetik"]["posten"]
    assert posten["heimatplatz-eins"] == {"art": "heimatplatz", "preis": 5}
    assert posten["heimatplatz-zwei"] == {"art": "heimatplatz", "preis": 8}
    assert posten["titel-wanderer"] == {"art": "titel", "preis": 2}, "Eigenes bleibt"
    assert yaml.safe_load(neu)["muenzhaus"]["kosmetik"]["anzeige"] == {"chat": True}
    # Der Betreiber streicht sie wieder: Mit dem Vermerk kommen sie nicht wieder.
    wieder, dazu2, _m, _v = L.nachtrage_einmalig(LIVE, liste, set(vermerkt))
    assert wieder == LIVE and dazu2 == []
    # Der allgemeine Abgleich laesst die Pfade aus (sie sind Einmal-Nachtraege).
    assert set(PFADE) <= L._einmal_pfade(liste)
