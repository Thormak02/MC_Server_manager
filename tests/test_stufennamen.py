"""Stufennamen: Manager liest sie aus der sprache.yml, die Spielerseite aus FMS_STUFENNAMEN."""
from __future__ import annotations

from types import SimpleNamespace

from app.services import freimarken_spieldaten_service as S
from spielerseite.einstellungen import Einstellungen


def _server(tmp_path, text):
    ordner = tmp_path / "plugins" / "Freimarken"
    ordner.mkdir(parents=True)
    if text is not None:
        (ordner / "sprache.yml").write_text(text, encoding="utf-8")
    return SimpleNamespace(base_path=str(tmp_path))


def test_manager_liest_die_namen_aus_der_sprachdatei(tmp_path):
    s = _server(tmp_path, "beruf:\n  stufe:\n    name:\n      1: Lehrling\n      2: Geselle\n")
    namen = S.berufsstufen_namen(s)
    assert namen[1] == "Lehrling" and namen[2] == "Geselle"
    assert namen[3] == S.BERUFSSTUFEN_NAMEN[3]


def test_manager_faellt_ohne_datei_zurueck(tmp_path):
    assert S.berufsstufen_namen(_server(tmp_path, None)) == S.BERUFSSTUFEN_NAMEN


def test_spielerseite_nimmt_vorgabe_und_unbekannte_nummer_als_stufe_n():
    e = Einstellungen.model_construct(stufennamen={1: "Geselle", 2: "Meister"})
    assert e.stufenname(2) == "Meister"
    assert e.stufenname(9) == "Stufe 9"


def test_spielerseite_kennt_keine_eigene_fertigkeitskurve():
    # 42j-n: Die Kurve steht nur noch im Plugin (fertigkeiten.kurve); die Spielerseite liest
    # sie aus fertigkeit_kurve. Eine zweite Vorgabe in den Einstellungen waere wieder ein
    # zweiter Ort, der bei jeder Kurvenaenderung nachgezogen werden muesste.
    felder = set(Einstellungen.model_fields)
    assert not {f for f in felder if f.startswith("fertigkeit")}, felder
    assert not hasattr(Einstellungen, "fertigkeitsstufe")
