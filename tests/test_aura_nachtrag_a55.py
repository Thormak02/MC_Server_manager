"""Die Aura im Stand kommt beim Update in eine vorhandene config.yml [R55 A55].

Der allgemeine Abgleich des Live-Starts (Schritt 2) traegt jeden Schluessel nach, der seit
dem zuletzt gesehenen Jar NEU ist - den Abschnitt ``muenzhaus.kosmetik.aura`` UND den
Werksposten ``aura-funken``. Anders als die Heimatplaetze (I44) braucht die Aura darum
keinen Einmal-Nachtrag: Sie ist neuer als der Merker des Managers.
"""
from __future__ import annotations

import re
from pathlib import Path

import yaml

from app.services import live_start_service as L


def _echte_vorgabe() -> str:
    return (Path(__file__).resolve().parents[1] / "freimarken" / "paper" / "src" / "main"
            / "resources" / "config.yml").read_text(encoding="utf-8")


def _alte_datei(vorgabe: str) -> str:
    """Die Vorgabe ohne den Abschnitt aura: und ohne den Posten aura-funken."""
    alt = re.sub(r"\n    # DIE AURA IM STAND.*?      stillstand-ms: 1000\n", "\n", vorgabe,
                 flags=re.S)
    return re.sub(r"\n      # DIE AURA IM STAND.*?        preis: 5\n", "\n", alt, flags=re.S)


def test_55a_14_update_traegt_abschnitt_und_posten_nach(tmp_path):
    # Ohne Lieferung (tmp_path): Was config-altfurt.yml der Lieferung setzt, nimmt der
    # Abgleich zusaetzlich aus - gemessen wird hier nur die Regel des Plugins.
    vorgabe = _echte_vorgabe()
    alt = _alte_datei(vorgabe)
    kosmetik = yaml.safe_load(alt)["muenzhaus"]["kosmetik"]
    assert "aura" not in kosmetik and "aura-funken" not in kosmetik["posten"], "Vorbereitung"
    alle = set(L._alle_pfade(yaml.compose(vorgabe), []))
    bekannt = {p for p in alle if not (p.startswith("muenzhaus.kosmetik.aura")
                                       or ".aura-funken" in p)}
    assert alle - bekannt, "die Aura ist neu gegenueber dem alten Jar"
    bau, sammlungen = L.ausnahmen(tmp_path)
    einmal = [m.split(".") for m in L._einmal_pfade(L.lies_nachtraege())]
    neu, dazu = L.ergaenze_schluessel(alt, vorgabe, bekannt,
                                      lambda p: L.ausgenommen(p, bau, sammlungen)
                                      or any(L._passt(p, m) for m in einmal))
    assert set(dazu) == {"muenzhaus.kosmetik.aura", "muenzhaus.kosmetik.posten.aura-funken"}
    danach = yaml.safe_load(neu)["muenzhaus"]["kosmetik"]
    assert danach["aura"] == {"anzahl": 4, "takt-ticks": 10, "stillstand-ms": 1000}
    assert danach["posten"]["aura-funken"] == {"art": "aura", "partikel": "electric_spark",
                                               "preis": 5}
    assert "# DIE AURA IM STAND" in neu, "der Kommentar kommt mit"
    # DIE GEGENRICHTUNG: Hat der Manager das Jar mit der Aura schon gesehen, kommt nichts
    # wieder - ein gestrichener Posten bleibt gestrichen.
    _neu2, dazu2 = L.ergaenze_schluessel(alt, vorgabe, alle,
                                         lambda p: L.ausgenommen(p, bau, sammlungen))
    assert dazu2 == []


def test_55a_15_aura_steht_in_keiner_leihe_der_vorgabe():
    stufen = yaml.safe_load(_echte_vorgabe())["mitgliedschaft"]["stufen"]
    assert stufen, "Vorbereitung"
    for stufe in stufen:
        assert "aura-funken" not in (stufe.get("leihe") or []), stufe["name"]
