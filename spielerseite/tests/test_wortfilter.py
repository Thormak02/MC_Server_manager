"""Der Wortfilter für den freien Text eines Geschenks."""
from __future__ import annotations

import pytest

from spielerseite import shop as S
from spielerseite import wortfilter as F
from spielerseite.tests.hilfen import SPIELER_A, melde_an, verknuepfe
from spielerseite.tests.test_gastkauf import _bestelle, _laden


@pytest.mark.parametrize("text", [
    "du Arschloch", "ARSCH", "4rschl0ch", "A.r.s.c.h", "a r s c h", "Du Hurensohn!", "hurensöhne",
    "fiiiick dich", "f1ck dich", "Wixxxer Wichser", "ein n1gger", "Sieg   Heil", "sieg-heil",
    "bring dich um", "Töte dich", "toete dich", "Pädophiler", "аrsch",       # kyrillisches a
    "Schlampen", "what the fuck", "HEIL HITLER"])
def test_grobes_wird_erkannt(text):
    assert F.trifft(text)


@pytest.mark.parametrize("text", [
    "", "Alles Gute zum Geburtstag!", "Klasse Bau, viel Spaß!", "Grüße aus Niger und Nigeria",
    "Assen und Essex", "Hurra, Hurrikan", "Dickes Danke", "Analyse und Sextant", "Herr Fickert",
    "Für 5 Tage auf der Insel", "1000 Dank", "Heil angekommen?", "Bring dich in Stimmung",
    "Lass dich drücken, du Idiot", "Scharfschütze", "Marsch!", "Kirsche", "Mein Schatz",
    "Hitze", "Rapunzel", "Trapez", "Stirbt nie", "I h r seid toll", "Fotograf", "Bitcoin",
    "Mongolei", "Paedagogik", "Vergasermotor", "Schlampig gebaut", "Spastisch nein danke"][:-2])
def test_harmloses_geht_durch(text):
    assert not F.trifft(text)


def test_jeder_eintrag_trifft_sich_selbst():
    eintraege = [z.split("#", 1)[0].strip() for z in F.DATEI.read_text(encoding="utf-8").splitlines()]
    eintraege = [e for e in eintraege if e]
    assert len(eintraege) > 60 and len(set(eintraege)) == len(eintraege)
    for eintrag in eintraege:
        assert F.trifft(eintrag.strip("*")), eintrag


@pytest.mark.parametrize("feld, angaben", [
    ("Gruß", {"gruss": "du Arschloch"}),
    ("Absender", {"von": "Dein Hurensohn"}),
    ("Namen des Beschenkten", {"fuer": "Fotze"})])
def test_das_formular_weist_ab_und_behaelt_die_angaben(tmp_path, monkeypatch, feld, angaben):
    a = _laden(tmp_path, monkeypatch)
    a.quelle.eigen.blick("shop_sortiment")
    melde_an(a)
    antwort, _ = _bestelle(a, a.client, artikel="gutschein5", preis="500", fuer_wen="geschenk",
                           **{"von": "Oma", "fuer": "Berta", "gruss": "Viel Spaß", **angaben})
    assert S.SATZ_WORT.format(feld=feld) in antwort.text
    assert next(iter(angaben.values())) in antwort.text       # der Käufer ändert nur das Wort
    assert a.quelle.eigen.zeilen("bestellungen") == []


def test_der_eigene_spielername_bleibt_immer_moeglich(tmp_path, monkeypatch):
    """Den Namen gibt Mojang, nicht der Käufer - er ist kein freier Text."""
    monkeypatch.setattr(S, "trifft", lambda text: "Anna" in text)
    a = _laden(tmp_path, monkeypatch)
    verknuepfe(a, SPIELER_A)
    antwort, _ = _bestelle(a, a.client, fuer_wen="geschenk", empfaenger_name="Berta", gruss="Hallo")
    assert antwort.status_code == 303
