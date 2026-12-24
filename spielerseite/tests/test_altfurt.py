"""Die Altfurt-Karte (``seiten/altfurt.py``, ``vorlagen/altfurt.html``, ``statisch/js/altfurt.js``).

Die Proben mit eigenen Daten legen ihre karte.json in tmp_path und biegen ``A.KARTE`` dorthin
um - nie die echte Datei unter statisch/altfurt/. Eine Probe liest die echte Datei, damit
ein neu geschriebenes karte.json die Seite nicht unbemerkt bricht.
"""
from __future__ import annotations

import html as htmllib
import json
import re
from pathlib import Path
from typing import Any

import pytest

from spielerseite.seiten import altfurt as A
from spielerseite.tests.hilfen import PAKET, baue, hinweise

SKRIPT = PAKET / "statisch" / "js" / "altfurt.js"


def _rahmen(von: int = -180, bis: int = 179, bild: str = "karte.png", je: int = 1) -> dict:
    return {"von": [von, von], "bis": [bis, bis], "bild": bild, "blockJePixel": je}


def _karte(tmp_path: Path, monkeypatch: pytest.MonkeyPatch, orte: list[Any],
           umland: list[Any] | None = None, **mehr: Any) -> Path:
    daten = {"stadt": _rahmen(), "umland": {**_rahmen(-720, 719, "umland.png", 4),
                                            "orte": umland or []},
             "orte": orte, **mehr}
    datei = tmp_path / "karte.json"
    datei.write_text(json.dumps(daten), encoding="utf-8")
    monkeypatch.setattr(A, "KARTE", datei)
    return datei


def _marken(seite: str) -> list[str]:
    """Die Marken der Karte in der Folge der Seite, als ihr Name (title)."""
    svg = seite.split('<svg class="karte-ebene"')[1].split("</svg>")[0]
    return [htmllib.unescape(t) for t in re.findall(r"<title>([^<]*)</title>", svg)]


# --- die echte Datei ----------------------------------------------------------------------

def test_echte_karte_zeigt_jedes_portal_mit_zielwelt():
    daten = json.loads(A.KARTE.read_text(encoding="utf-8"))
    portale = [o for o in daten["orte"] if o.get("art") == "portal"]
    assert portale
    a = baue()
    antwort = a.client.get("/altfurt")
    assert antwort.status_code == 200
    seite = antwort.text
    assert '<img src="/statisch/altfurt/karte.png" width="360" height="360"' in seite
    assert 'viewBox="-180 -180 360 360"' in seite
    tabelle = seite.split('id="karte-portale-titel"')[1].split("</table>")[0]
    for p in portale:
        assert "<code>" + p["ziel"] + "</code>" in tabelle, p["ziel"]
        assert htmllib.escape(p["text"], quote=False) in tabelle
    # Jeder Ort der Datei hat eine Marke - nichts fällt still weg.
    assert len(_marken(seite)) == len(daten["orte"])
    # Jede Art der Datei steht in der Legende.
    legende = seite.split('id="karte-legende-titel"')[1].split("</section>")[0]
    assert legende.count('class="karte-schalter"') == len({o["art"] for o in daten["orte"]})


def test_echtes_umland():
    daten = json.loads(A.KARTE.read_text(encoding="utf-8"))
    seite = baue().client.get("/altfurt?ansicht=umland").text
    assert '<img src="/statisch/altfurt/umland.png" width="416" height="416"' in seite
    assert 'viewBox="-832 -832 1664 1664"' in seite
    namen = _marken(seite)
    assert namen[0] == "Altfurt – zur Stadtkarte"        # der Stadtrahmen führt zurück
    assert namen[1:] == [o["name"] for o in daten["umland"]["orte"]]
    assert '<a href="/altfurt?ansicht=umland" aria-current="page">Umland</a>' in seite


def test_bilder_und_skript_werden_ausgeliefert():
    a = baue()
    for pfad in ("/statisch/altfurt/karte.png", "/statisch/altfurt/umland.png"):
        antwort = a.client.get(pfad)
        assert antwort.status_code == 200 and antwort.headers["content-type"] == "image/png"
    antwort = a.client.get("/statisch/js/altfurt.js")
    assert antwort.status_code == 200
    # Die Seite schickt nosniff: Mit einem anderen Typ (etwa text/plain aus der Windows-
    # Registry) liefe das Skript im Browser nicht.
    assert re.fullmatch(r"(?:text|application)/javascript(?:;.*)?",
                        antwort.headers["content-type"]), antwort.headers["content-type"]


# --- Navigation ---------------------------------------------------------------------------

def test_navigation_und_startseite_verweisen_auf_altfurt():
    a = baue()
    seite = a.client.get("/altfurt").text
    assert '<a href="/altfurt" aria-current="page">Altfurt</a>' in seite
    assert '<a href="/altfurt" aria-current="page">Stadt</a>' in seite
    start = a.client.get("/").text
    assert '<h3><a href="/altfurt">Altfurt</a></h3>' in start
    assert start.count('href="/altfurt"') == 3              # Navigation, Knopf und Tafel


def test_unbekannte_ansicht_ist_404():
    antwort = baue().client.get("/altfurt?ansicht=nether")
    assert antwort.status_code == 404
    assert hinweise(antwort.text) == [A.SATZ_UNBEKANNT]
    assert "karte-ebene" not in antwort.text


# --- eigene Daten -------------------------------------------------------------------------

def test_kasten_und_punkt_in_bloecken(tmp_path, monkeypatch):
    _karte(tmp_path, monkeypatch, [
        {"art": "gebaeude", "name": "Haus", "kasten": [5, 4, -3, -2], "text": "Ein Haus."},
        {"art": "angeln", "name": "Steg", "punkt": [-7, 3]},
    ])
    seite = baue().client.get("/altfurt").text
    # Kasten: beide Ecken eingeschlossen, gleich in welcher Folge sie stehen.
    assert '<rect class="karte-form karte-flaeche" x="-3" y="-2" width="9" height="7"/>' in seite
    assert 'data-lage="x 1, z 1"' in seite
    # Punkt: Mitte seines Blocks.
    assert '<circle class="karte-form" cx="-6.5" cy="3.5" r="4.5"/>' in seite
    assert 'data-lage="x -7, z 3"' in seite
    assert 'viewBox="-180 -180 360 360"' in seite and 'width="360" height="360"' in seite


def test_portal_zeigt_zielwelt_und_beschriftung(tmp_path, monkeypatch):
    _karte(tmp_path, monkeypatch, [
        {"id": "p1", "art": "portal", "name": "Portal: Kornmark", "punkt": [1, 1],
         "ziel": "kornmark", "text": "Zur Farmwelt."},
        {"id": "p2", "art": "portal", "name": "Tor", "punkt": [2, 2], "ziel": "end",
         "zielname": "Das Ende"},
        {"id": "p3", "art": "portal", "name": "Altes Tor", "punkt": [3, 3]},
    ])
    seite = baue().client.get("/altfurt").text
    assert 'href="#ort-p1"' in seite and 'data-ziel="Kornmark"' in seite
    assert 'data-ziel="Das Ende"' in seite
    assert re.search(r'<text class="karte-schrift"[^>]*>Kornmark</text>', seite)
    assert re.search(r'<text class="karte-schrift"[^>]*>Das Ende</text>', seite)
    assert re.search(r'<text class="karte-schrift"[^>]*>Altes Tor</text>', seite)
    zeilen = re.findall(r'<tr id="(ort-p\d)"><td class="karte-ziel"><strong>([^<]*)</strong>'
                        r'(?: <code>([^<]*)</code>)?</td>', seite)
    assert zeilen == [("ort-p1", "Kornmark", "kornmark"), ("ort-p2", "Das Ende", "end"),
                      ("ort-p3", "Altes Tor", "")]


def test_rundgang_mit_nummern_in_ihrer_folge(tmp_path, monkeypatch):
    _karte(tmp_path, monkeypatch, [
        {"art": "rundgang", "nr": 2, "name": "Zwei", "punkt": [4, 4]},
        {"art": "rundgang", "nr": 1, "name": "Eins", "punkt": [0, 0]},
        {"art": "rundgang", "nr": 3, "name": "Drei", "punkt": [-4, 4]},
    ])
    seite = baue().client.get("/altfurt").text
    assert '<polyline class="karte-rundweg" points="0.5,0.5 4.5,4.5 -3.5,4.5"/>' in seite
    assert re.findall(r'<text class="karte-nr"[^>]*>(\d+)</text>', seite) == ["1", "2", "3"]
    assert _marken(seite) == ["Eins", "Zwei", "Drei"]


def test_unbekannte_art_neutral_und_in_der_legende(tmp_path, monkeypatch):
    _karte(tmp_path, monkeypatch, [
        {"art": "schmiede", "name": "Esse", "punkt": [0, 0]},
        {"art": "rennen", "name": "Start", "punkt": [1, 1]},
        {"art": "<b>fett</b>", "name": "Komisch", "punkt": [2, 2]},
    ], arten={"schmiede": "Schmieden"})
    seite = baue().client.get("/altfurt").text
    assert '<g class="karte-art-sonst" data-art="schmiede">' in seite
    assert '<g class="karte-art-rennen" data-art="rennen">' in seite
    assert '<g class="karte-art-sonst" data-art="&lt;b&gt;fett&lt;/b&gt;">' in seite
    legende = seite.split('id="karte-legende-titel"')[1].split("</section>")[0]
    namen = re.findall(r"</span><span>([^<]*)</span>", legende)
    # Bekannte Arten zuerst (ARTEN), dann neue in ihrer Folge; der Name aus "arten" gilt.
    assert namen == ["Rennstarts", "Schmieden", "&lt;b&gt;fett&lt;/b&gt;"]
    assert "<b>fett</b>" not in seite


def test_werte_aus_der_datei_nur_als_text(tmp_path, monkeypatch):
    boese = '<script>alert(1)</script>" onmouseover="x'
    _karte(tmp_path, monkeypatch, [
        {"id": '"><x', "art": "portal", "name": boese, "text": boese, "ziel": boese,
         "punkt": [0, 0]},
    ], umland=[{"name": boese, "punkt": [0, 0]}])
    for pfad in ("/altfurt", "/altfurt?ansicht=umland"):
        seite = baue().client.get(pfad).text
        assert "<script>alert" not in seite and 'onmouseover="x' not in seite
        assert "&lt;script&gt;alert(1)&lt;/script&gt;&#34; onmouseover=&#34;x" in seite
        assert 'href="#ort-1"' in seite or 'href="#umland-1"' in seite  # Kennung ersetzt


@pytest.mark.parametrize("roh", [
    "kein Objekt", {"punkt": [0, 0]}, {"name": "", "punkt": [0, 0]},
    {"name": 7, "punkt": [0, 0]}, {"name": "Ohne Lage"}, {"name": "B", "punkt": [True, 0]},
    {"name": "C", "punkt": [0]}, {"name": "D", "kasten": [0, 0, 1]},
    {"name": "E", "punkt": ["1", 2]}, {"name": "F", "punkt": [1e40, 0]},
    {"name": "G", "punkt": None},
])
def test_kaputter_ort_faellt_weg(tmp_path, monkeypatch, roh):
    _karte(tmp_path, monkeypatch, [roh, {"art": "gebaeude", "name": "Gut", "kasten": [0, 0, 1, 1]}])
    antwort = baue().client.get("/altfurt")
    assert antwort.status_code == 200
    assert _marken(antwort.text) == ["Gut"]


def test_nan_in_der_datei(tmp_path, monkeypatch):
    datei = tmp_path / "karte.json"
    datei.write_text('{"stadt": {"von": [-180, -180], "bis": [179, 179]}, "orte": ['
                     '{"name": "N", "punkt": [NaN, 0]}, {"name": "I", "punkt": [Infinity, 0]},'
                     '{"name": "Gut", "punkt": [1.4, 2.6]}]}', encoding="utf-8")
    monkeypatch.setattr(A, "KARTE", datei)
    seite = baue().client.get("/altfurt").text
    assert _marken(seite) == ["Gut"] and 'data-lage="x 1, z 3"' in seite


def test_gleiche_kennung_bekommt_eine_eigene_sprungmarke(tmp_path, monkeypatch):
    _karte(tmp_path, monkeypatch, [
        {"id": "a", "name": "Eins", "punkt": [0, 0]},
        {"id": "a", "name": "Zwei", "punkt": [1, 1]},
        {"id": "a b", "name": "Drei", "punkt": [2, 2]},
    ])
    seite = baue().client.get("/altfurt").text
    marken = re.findall(r'<a class="karte-ort" href="#([^"]+)"', seite)
    assert marken == ["ort-a", "ort-2", "ort-3"]
    for kennung in marken:                      # ohne Skript springt die Marke dorthin
        assert seite.count('id="' + kennung + '"') == 1


def test_gleiche_orte_ein_eintrag_in_der_liste(tmp_path, monkeypatch):
    _karte(tmp_path, monkeypatch, [
        {"art": "angeln", "name": "Angelplatz", "text": "Hier.", "punkt": [0, 0]},
        {"art": "angeln", "name": "Angelplatz", "text": "Hier.", "punkt": [5, 5]},
    ])
    seite = baue().client.get("/altfurt").text
    liste = seite.split('id="karte-orte-titel"')[1].split("</section>")[0]
    assert liste.count("<li>") == 1
    assert re.findall(r'<span class="karte-lage" id="([^"]+)">([^<]*)</span>', liste) == [
        ("ort-1", "x 0, z 0"), ("ort-2", "x 5, z 5")]


@pytest.mark.parametrize("inhalt", [None, "", "{kaputt", "[]", '{"orte": []}',
                                    '{"stadt": {"von": [5, 5], "bis": [0, 0]}}'])
def test_fehlende_oder_kaputte_datei_zeigt_den_satz(tmp_path, monkeypatch, inhalt):
    datei = tmp_path / "karte.json"
    if inhalt is not None:
        datei.write_text(inhalt, encoding="utf-8")
    monkeypatch.setattr(A, "KARTE", datei)
    antwort = baue().client.get("/altfurt")
    assert antwort.status_code == 200
    assert hinweise(antwort.text) == [A.SATZ_FEHLT]
    assert "karte-ebene" not in antwort.text


def test_ohne_umland_zeigt_nur_das_umland_den_satz(tmp_path, monkeypatch):
    datei = tmp_path / "karte.json"
    datei.write_text(json.dumps({"stadt": _rahmen(), "orte": [
        {"art": "portal", "name": "Portal: X", "ziel": "x", "punkt": [0, 0]}]}),
        encoding="utf-8")
    monkeypatch.setattr(A, "KARTE", datei)
    a = baue()
    assert hinweise(a.client.get("/altfurt").text) == []
    umland = a.client.get("/altfurt?ansicht=umland")
    assert umland.status_code == 200 and hinweise(umland.text) == [A.SATZ_FEHLT]
    assert "<code>x</code>" in umland.text           # die Portale stehen trotzdem da


def test_neue_datei_wird_gelesen(tmp_path, monkeypatch):
    datei = _karte(tmp_path, monkeypatch, [{"name": "Alt", "punkt": [0, 0]}])
    a = baue()
    assert _marken(a.client.get("/altfurt").text) == ["Alt"]
    datei.write_text(json.dumps({"stadt": _rahmen(), "orte": [
        {"name": "Neu", "punkt": [0, 0]}, {"name": "Dazu", "punkt": [1, 1]}]}),
        encoding="utf-8")
    assert _marken(a.client.get("/altfurt").text) == ["Neu", "Dazu"]


def test_bildname_nur_wenn_er_taugt(tmp_path, monkeypatch):
    datei = tmp_path / "karte.json"
    datei.write_text(json.dumps({"stadt": {**_rahmen(), "bild": "../../geheim.png"},
                                 "orte": []}), encoding="utf-8")
    monkeypatch.setattr(A, "KARTE", datei)
    seite = baue().client.get("/altfurt").text
    assert '<img src="/statisch/altfurt/karte.png"' in seite and "geheim" not in seite


# --- das Skript ---------------------------------------------------------------------------

def test_skript_setzt_nur_text():
    text = SKRIPT.read_text(encoding="utf-8")
    for verboten in ("innerHTML", "outerHTML", "insertAdjacentHTML", "document.write",
                     "eval(", "Function(", "setAttribute(\"style\"", "setAttribute('style'",
                     "localStorage", "sessionStorage", "fetch(", "XMLHttpRequest", "http:",
                     "https:"):
        assert verboten not in text, verboten
    assert "textContent" in text


def test_vorlage_laedt_genau_das_eigene_skript():
    seite = baue().client.get("/altfurt").text
    menue = '<script src="/statisch/js/menue.js" defer>'          # auf jeder Seite (base.html)
    assert re.findall(r"<script[^>]*>", seite) == [
        menue, '<script src="/statisch/js/altfurt.js" defer>']
    assert re.findall(r"<script[^>]*>", baue().client.get("/").text) == [menue]
