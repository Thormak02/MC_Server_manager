"""Bilder der Spielerseite: Manifest, Dateien, Wiki-Muster, Vorlagen, MIME und Cache."""
from __future__ import annotations

import json
import re
from pathlib import Path

import pytest

from spielerseite import bilder as B
from spielerseite import wikitexte as W
from spielerseite.tests.hilfen import PAKET, baue

ORDNER = PAKET / "statisch" / "bilder"
MANIFEST = json.loads((ORDNER / "bilder.json").read_text(encoding="utf-8"))
NAME = re.compile(r"(titel|orte)/[a-z0-9_]+(-600|-2560|-3840)?\.webp|gegenstand/[a-z0-9_]+(-64)?\.webp")
HOECHSTENS = 12 * 1024 * 1024


def _erwartet() -> set[str]:
    namen = {"bilder.json"}
    for art in ("titel", "orte"):
        for schluessel in MANIFEST[art]:
            namen |= {f"{art}/{schluessel}.webp", f"{art}/{schluessel}-600.webp"}
            namen |= {f"{art}/{schluessel}-{b}.webp"
                      for b in MANIFEST[art][schluessel].get("weitere", [])}
    for kennung in MANIFEST["gegenstand"]:
        namen |= {f"gegenstand/{kennung}.webp", f"gegenstand/{kennung}-64.webp"}
    return namen


# --- Manifest und Dateien -------------------------------------------------------------------

def test_manifest_und_dateien_decken_sich():
    da = {p.relative_to(ORDNER).as_posix() for p in ORDNER.rglob("*") if p.is_file()}
    assert da == _erwartet()
    for name in da - {"bilder.json"}:
        assert NAME.fullmatch(name), name


def test_manifest_ist_gueltig_und_wird_ganz_geladen():
    bestand = B.lade()
    for art in ("titel", "orte"):
        for schluessel, e in MANIFEST[art].items():
            assert set(e) - {"weitere"} == {"breite", "hoehe", "v_breite", "v_hoehe", "alt", "unterschrift"}
            assert e["alt"].strip() and e["unterschrift"].strip(), schluessel
            assert e["v_breite"] == 600 and e["breite"] >= 800, schluessel
            assert (art, schluessel) in bestand.bilder, schluessel
    assert set(bestand.gegenstaende) == set(MANIFEST["gegenstand"])
    assert set(bestand.karte) == set(MANIFEST["karte"])
    assert "titel_abend" in MANIFEST["titel"]
    assert set(MANIFEST) == {"titel", "orte", "gegenstand", "karte"}


def test_manifest_verraet_nichts():
    """Es liegt öffentlich unter /statisch: keine Koordinaten, keine Hilfsfelder."""
    text = (ORDNER / "bilder.json").read_text(encoding="utf-8")
    assert not re.search(r"-?\d{1,4}\s*/\s*-?\d{1,3}\s*/\s*-?\d{1,4}", text)
    for feld in ('"ort"', '"motiv"', '"auch"', '"quelle"', '"welt"', '"bytes"'):
        assert feld not in text, feld


def test_jede_datei_ist_webp_und_die_summe_bleibt_klein():
    summe = 0
    for p in ORDNER.rglob("*.webp"):
        kopf = p.read_bytes()[:12]
        assert kopf[:4] == b"RIFF" and kopf[8:12] == b"WEBP", p.name
        summe += p.stat().st_size
    assert summe <= HOECHSTENS


def test_titelbild_der_startseite_reicht_fuer_breite_bildschirme():
    """1600 Pixel wurden auf einem 2560er Bildschirm sichtbar hochgezogen (24.12.2026)."""
    bild = B.titel("titel_abend")
    assert bild is not None and bild.weitere == (2560, 3840)
    assert bild.srcset == ("/statisch/bilder/titel/titel_abend-600.webp 600w, "
                           "/statisch/bilder/titel/titel_abend.webp 1600w, "
                           "/statisch/bilder/titel/titel_abend-2560.webp 2560w, "
                           "/statisch/bilder/titel/titel_abend-3840.webp 3840w")
    assert bild.srcset in baue().client.get("/").text


def test_fehlende_weitere_fassung_wird_nicht_angeboten(tmp_path: Path):
    (tmp_path / "titel").mkdir()
    for name in ("a", "a-600", "a-2560"):
        (tmp_path / "titel" / f"{name}.webp").write_bytes(b"RIFF0000WEBP")
    e = {"breite": 1600, "hoehe": 992, "v_breite": 600, "v_hoehe": 372, "alt": "A",
         "unterschrift": "U", "weitere": [2560, 3840, "x"]}
    assert B.baue({"titel": {"a": e}}, tmp_path).bilder[("titel", "a")].weitere == (2560,)


def test_kaputtes_manifest_gibt_keine_bilder(tmp_path: Path):
    (tmp_path / "orte").mkdir()
    (tmp_path / "orte" / "a.webp").write_bytes(b"RIFF0000WEBP")
    (tmp_path / "orte" / "a-600.webp").write_bytes(b"RIFF0000WEBP")
    gut = {"breite": 1200, "hoehe": 744, "v_breite": 600, "v_hoehe": 372, "alt": "A",
           "unterschrift": "U"}
    bestand = B.baue({"orte": {"a": gut, "../b": gut, "c": gut, "A": gut,
                               "d": dict(gut, alt="")},
                      "karte": {"Ort": "a", "Weg": "../b"}}, tmp_path)
    assert list(bestand.bilder) == [("orte", "a")]
    assert bestand.karte == {"Ort": "a"}
    assert B.baue("kein dict", tmp_path) is B.LEER
    (tmp_path / "bilder.json").write_text("{kaputt", encoding="utf-8")
    assert B.lade(tmp_path / "bilder.json") is B.LEER


# --- Wiki-Muster ----------------------------------------------------------------------------

def _seite(text: str) -> list[W.Block]:
    return W.bloecke(text)


def test_bildzeile_wird_figur_mehrere_eine_galerie():
    b = _seite("![Der Markt](/statisch/bilder/orte/ankunft.webp)")
    assert [x.art for x in b] == ["bild"]
    assert b[0].bilder[0].alt == "Der Markt"
    assert b[0].bilder[0].unterschrift == MANIFEST["orte"]["ankunft"]["unterschrift"]
    b = _seite('![A](/statisch/bilder/orte/ankunft.webp "Eigene Zeile")\n'
               "![B](/statisch/bilder/titel/titel_stadt.webp)")
    assert [x.art for x in b] == ["galerie"]
    assert [w.unterschrift for w in b[0].bilder][0] == "Eigene Zeile"


@pytest.mark.parametrize("zeile", [
    "![x](javascript:alert(1))",
    "![x](/statisch/../x.webp)",
    "![x](/statisch/bilder/orte/../../main.py)",
    "![x](http://boese.probe/a.webp)",
    "![x](//boese.probe/a.webp)",
    "![x](/statisch/bilder/orte/gibt_es_nicht.webp)",
    "![x](/statisch/bilder/orte/ankunft.png)",
    "![x](/statisch/bilder/fremd/ankunft.webp)",
    "![](/statisch/bilder/orte/ankunft.webp)",
    '![x"onerror="a](/statisch/bilder/orte/ankunft.webp)',
    "![x](data:image/webp;base64,AAAA)",
])
def test_fremde_oder_kaputte_bildzeile_faellt_weg(zeile):
    b = _seite(zeile)
    assert all(x.art not in ("bild", "galerie") for x in b), zeile
    assert "!" not in W._klartext(b)
    for x in b:
        assert all(t.art != "verweis" for t in x.teile), zeile


def test_ikone_nur_fuer_bekannte_gegenstaende():
    teile = W.teile("Mit ![Sattel](/statisch/bilder/gegenstand/saddle.webp) reiten")
    assert [t.art for t in teile] == ["text", "ikon", "text"]
    assert teile[1].ziel == "saddle" and teile[1].text == "Sattel"
    for fremd in ("![Sattel](/statisch/bilder/gegenstand/gibt_es_nicht.webp)",
                  "![Sattel](/statisch/bilder/gegenstand/../saddle.webp)",
                  "![Sattel](/statisch/bilder/orte/ankunft.webp)",
                  "![Sattel](javascript:x)"):
        teile = W.teile("a " + fremd + " b")
        assert all(t.art == "text" for t in teile), fremd
        assert "Sattel" in W.klar(teile) and "!" not in W.klar(teile)


def test_bilder_im_html_nur_mit_festem_praefix(tmp_path, monkeypatch):
    (tmp_path / "probe.md").write_text(
        "---\ntitel: Probe\nkategorie: Probe\nreihenfolge: 1\n---\n"
        "## Kopf\n\n![Der Markt](/statisch/bilder/orte/ankunft.webp)\n\n"
        "Text mit ![Sattel](/statisch/bilder/gegenstand/saddle.webp) und "
        "![x](javascript:alert(1)) und ![y](/statisch/../x.webp).\n\n"
        "![A](/statisch/bilder/orte/hafen.webp)\n![B](/statisch/bilder/orte/kontor.webp)\n",
        encoding="utf-8")
    monkeypatch.setattr(W, "ORDNER", tmp_path)
    monkeypatch.setattr(W.lade, "__defaults__", (tmp_path,))
    seite = baue().client.get("/wiki/probe").text
    assert '<figure class="wiki-bild">' in seite
    assert '<div class="wiki-galerie">' in seite
    assert 'src="/statisch/bilder/gegenstand/saddle-64.webp"' in seite
    assert "javascript:" not in seite and "/statisch/../" not in seite
    for ziel in re.findall(r'src="([^"]*)"', seite):
        assert ziel.startswith("/") and not ziel.startswith("//"), ziel
    for ziel in re.findall(r'href="([^"]*)"', seite):
        assert ziel[:1] in ("/", "#") and not ziel.startswith("//"), ziel
    for ziel in re.findall(r'srcset="([^"]*)"', seite):
        for teil in ziel.split(","):
            assert teil.strip().startswith("/statisch/bilder/"), teil
    for img in re.findall(r"<img [^>]*>", seite):
        if "wappen.svg" in img:
            continue
        assert 'width="' in img and 'height="' in img and 'alt="' in img, img
        assert 'loading="lazy"' in img and 'decoding="async"' in img, img


def test_jede_bildzeile_der_echten_seiten_gilt():
    muster = re.compile(r"!\[[^\]]*\]\([^)]*\)")
    for p in sorted(W.ORDNER.glob("*.md")):
        for zeile in p.read_text(encoding="utf-8").split("\n"):
            for treffer in muster.findall(zeile):
                if zeile.strip() == treffer:
                    m = W.MUSTER_BILDZEILE.fullmatch(treffer)
                    assert m, (p.name, treffer)
                    assert B.hole(m.group("schluessel"), m.group("ordner")), (p.name, treffer)
                else:
                    m = re.fullmatch(r"!\[([^\]|\"]+)\]\(/statisch/bilder/gegenstand/"
                                     r"([a-z0-9_]+)\.webp\)", treffer)
                    assert m and B.gegenstand(m.group(2)), (p.name, treffer)


def test_vorlagen_setzen_srcset_nur_auf_bilder():
    for p in (PAKET / "vorlagen").glob("*.html"):
        for wert in re.findall(r'srcset="([^"]*)"', p.read_text(encoding="utf-8")):
            if re.fullmatch(r"\{\{ [a-z]+\.srcset \}\}", wert):
                continue                                  # bilder.Bild.srcset, oben geprüft
            for teil in wert.split(","):
                assert teil.strip().startswith("/statisch/bilder/"), (p.name, teil)


# --- Seiten, MIME und Cache -----------------------------------------------------------------

def test_startseite_zeigt_titelbild_zuerst_geladen():
    seite = baue().client.get("/").text
    img = re.search(r'<img src="/statisch/bilder/titel/titel_abend\.webp"[^>]*>', seite)
    assert img, "Titelbild fehlt"
    assert 'loading="eager"' in img.group(0) and 'fetchpriority="high"' in img.group(0)
    assert 'width="1600"' in img.group(0) and 'height="992"' in img.group(0)


def test_altfurt_zeigt_ortsbilder():
    seite = baue().client.get("/altfurt").text
    assert 'src="/statisch/bilder/titel/titel_stadt.webp"' in seite
    assert 'src="/statisch/bilder/orte/buergeramt-600.webp"' in seite


def test_bild_kommt_als_webp_mit_cache():
    client = baue().client
    antwort = client.get("/statisch/bilder/orte/ankunft-600.webp")
    assert antwort.status_code == 200
    assert antwort.headers["content-type"] == "image/webp"
    assert antwort.headers["cache-control"] == "public, max-age=86400"
    assert antwort.headers["x-content-type-options"] == "nosniff"
    fehlt = client.get("/statisch/bilder/orte/gibt_es_nicht.webp")
    assert fehlt.status_code == 404
    assert fehlt.headers.get("cache-control") != "public, max-age=86400"
    assert client.get("/statisch/css/seite.css").headers.get("cache-control") is None


@pytest.mark.parametrize("pfad, ort", [
    ("/ranglisten", "regatta_start"), ("/termine", "gauklerturm_start"),
    ("/bundesprojekte", "spendenhalle"), ("/auftragsbrett", "zunfthaus"),
    ("/chronik/wirtschaft", "muenzhaus")])
def test_43g_die_bisher_bildlosen_seiten_zeigen_ein_vorhandenes_ortsbild(pfad, ort):
    assert ort in MANIFEST["orte"], "nur Bilder aus dem Bestand"
    seite = baue().client.get(pfad).text
    assert f'src="/statisch/bilder/orte/{ort}.webp"' in seite, pfad


def test_43g_der_bestand_merkt_eine_neue_datei_ohne_neues_manifest(tmp_path):
    (tmp_path / "orte").mkdir()
    manifest = tmp_path / "bilder.json"
    manifest.write_text("{}", encoding="utf-8")
    vorher = B.kennung(manifest)
    (tmp_path / "orte" / "neu.webp").write_bytes(b"x")
    import os
    os.utime(tmp_path / "orte", ns=(1, 2_000_000_000_000_000_000))
    assert B.kennung(manifest) != vorher


def test_die_app_beschreibung_nennt_symbole_die_es_gibt():
    """statisch/manifest.json: damit laesst sich die Seite auf dem Startbildschirm ablegen."""
    import json
    from pathlib import Path

    statisch = Path(__file__).resolve().parents[1] / "statisch"
    daten = json.loads((statisch / "manifest.json").read_text(encoding="utf-8"))
    assert daten["name"] == "Die Freimarken" and daten["start_url"] == "/"
    for bild in daten["icons"]:
        roh = (statisch / bild["src"].removeprefix("/statisch/")).read_bytes()
        seite = int(bild["sizes"].split("x")[0])
        assert roh[:4] == b"\x89PNG" and int.from_bytes(roh[16:20], "big") == seite
