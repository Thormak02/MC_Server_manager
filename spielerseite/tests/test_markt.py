"""Der Markt von außen - ``GET /markt`` (Probenkennungen 40b-py).

Gegen die Probenbank: Die Suche läuft über die Kennung im Muster und nie über den
Warennamen des Schildes; die Reihenfolge ist die des Spiels (``Warensuche``).
"""
from __future__ import annotations

import html as htmllib
import re

from spielerseite import lesrechte
from spielerseite import markt as M
from spielerseite.datenbank import SATZ_NICHT_ERREICHBAR, DatenFehler
from spielerseite.tests.hilfen import SPIELER_A, baue, hinweise
from spielerseite.tests.probenbank import Probenbank
from spielerseite.tests.test_auftragsbrett import muster


def _shop(x: int, ware: str, *, kauf: int = 0, ankauf: int = 0, menge: int = 1,
          besitzer: str | None = None) -> dict:
    # Kistenstelle und Warenname liest die Seite nicht - die Probenbank kennt sie darum
    # auch nicht (sie legt nur Spalten der Leseliste an).
    return {"welt": "freimarken:altfurt", "schild_x": x, "schild_y": 64, "schild_z": 0,
            "besitzer": besitzer, "menge": menge, "kaufpreis": kauf,
            "verkaufpreis": ankauf, "ware": muster("minecraft:" + ware)}


def _zeilen(seite: str) -> list[list[str]]:
    rumpf = "".join(re.findall(r"<tbody>(.*?)</tbody>", seite, re.S))
    return [[" ".join(htmllib.unescape(re.sub(r"<[^>]+>", " ", z)).split())
             for z in re.findall(r"<td[^>]*>(.*?)</td>", zeile, re.S)]
            for zeile in re.findall(r"<tr>(.*?)</tr>", rumpf, re.S)]


def _seite(pfad: str, *zeilen: dict, **einstellungen) -> str:
    bank = Probenbank()
    bank.lege("spielernamen", {"spieler": SPIELER_A, "name": "Anna"})
    bank.lege("kistenshop", *zeilen)
    antwort = baue(quelle=bank, **einstellungen).client.get(pfad)
    assert antwort.status_code == 200
    return antwort.text


def test_40b_py1_suche_billigster_zuerst_dann_ankauf_fremde_ware_nicht():
    seite = _seite("/markt?ware=DIAMOND",
                   _shop(1, "diamond", kauf=10),
                   _shop(2, "diamond", kauf=20, menge=4, besitzer=SPIELER_A),
                   _shop(3, "diamond", ankauf=7),
                   _shop(4, "stone", kauf=1))
    assert _zeilen(seite) == [
        ["altfurt 2/64/0", "Anna", "4", "20 Mark", "–"],
        ["altfurt 1/64/0", "Bund", "1", "10 Mark", "–"],
        ["altfurt 3/64/0", "Bund", "1", "–", "7 Mark"],
    ]


def test_40b_py2_ohne_suchwort_die_liste_der_gegenstaende_und_boeses_wort():
    seite = _seite("/markt", _shop(1, "diamond", kauf=10), _shop(2, "diamond", kauf=5),
                   _shop(3, "oak_log", ankauf=1))
    assert '<a href="/markt?ware=diamond">Diamond</a>' in seite
    assert '<a href="/markt?ware=oak_log">Oak Log</a>' in seite
    assert "(2)" in seite
    # Ein Wort, das keine Kennung ist, wird nicht gesucht und nicht zurückgespiegelt.
    boese = _seite("/markt?ware=%3Cscript%3E", _shop(1, "diamond", kauf=10))
    assert "<script>" not in boese and "&lt;script&gt;" not in boese


def test_40b_py3_kein_treffer_gekuerzt_und_kaputtes_muster():
    kaputt = _shop(9, "diamond", kauf=1)
    kaputt["ware"] = "kaputt"
    assert "Gerade handelt kein Shop Elytra." in _seite("/markt?ware=elytra",
                                                         _shop(1, "diamond", kauf=1), kaputt)
    seite = _seite("/markt?ware=diamond", _shop(1, "diamond", kauf=1),
                   _shop(2, "diamond", kauf=2), _shop(3, "diamond", kauf=3), kaputt,
                   listen_hoechstens=2)
    assert [z[0] for z in _zeilen(seite)] == ["altfurt 1/64/0", "altfurt 2/64/0"]
    assert "Gezeigt sind die ersten 2 Shops" in seite


def test_40b_py4_leserechte_ohne_kiste_freigaben_und_warenname():
    spalten = set(lesrechte.lade()["kistenshop"])
    assert not spalten & {"kiste_x", "kiste_y", "kiste_z", "warenname"}
    assert "kistenshop_freigabe" not in lesrechte.lade()


def test_40b_py5_grenze_und_stoerung():
    a = baue()
    a.client.get("/markt?ware=diamond")
    [aufruf] = a.quelle.gefragt(M.SQL_SHOPS)
    assert aufruf[2]["grenze"] == aufruf[3] == M.SHOPS_HOECHST + 1
    b = baue()
    b.quelle.spiel[M.SQL_SHOPS] = DatenFehler(SATZ_NICHT_ERREICHBAR, "Probe")
    antwort = b.client.get("/markt")
    assert antwort.status_code == 200
    assert hinweise(antwort.text) == [SATZ_NICHT_ERREICHBAR]


def test_40b_py6_navigation():
    antwort = baue().client.get("/markt")
    assert '<a href="/markt" aria-current="page">Markt</a>' in antwort.text


def test_40b_py7_muster_wird_je_inhalt_nur_einmal_gelesen(monkeypatch):
    gelesen: list = []
    echt = M.ware_aus_muster

    def zaehlend(muster):
        gelesen.append(muster)
        return echt(muster)

    monkeypatch.setattr(M, "ware_aus_muster", zaehlend)
    M._ware.cache_clear()
    zeilen = (_shop(1, "diamond", kauf=10), _shop(2, "diamond", kauf=5),
              _shop(3, "oak_log", ankauf=1))
    for _ in range(3):
        _seite("/markt?ware=diamond", *zeilen)
    # Zwei verschiedene Muster, drei Aufrufe: ohne Merker wären es neun Läufe.
    assert len(gelesen) == 2
    M._ware.cache_clear()
