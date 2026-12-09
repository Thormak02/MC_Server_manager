"""Das Spieler-Wiki: Seiten, Suche, sichere Darstellung und die Dateien selbst."""
from __future__ import annotations

import re
from pathlib import Path

import pytest

from spielerseite import wikitexte as W
from spielerseite.tests.hilfen import baue

DATEIEN = sorted(W.ORDNER.glob("*.md"))


def _text(html: str) -> str:
    return re.sub(r"\s+", " ", re.sub(r"<[^>]+>", " ", html))


# --- Die echten Dateien -----------------------------------------------------------------------

def test_es_gibt_seiten_und_jede_hat_einen_kopf():
    assert len(DATEIEN) >= 10
    for p in DATEIEN:
        assert W.MUSTER_NAME.fullmatch(p.stem), p.name
        kopf, rumpf = W.kopf_und_rumpf(p.read_text(encoding="utf-8"), p.name)
        for pflicht in W.PFLICHT:
            assert kopf.get(pflicht), (p.name, pflicht)
        int(kopf["reihenfolge"])
        assert rumpf.strip(), p.name


def test_jede_datei_wird_geladen():
    wiki = W.lade()
    assert sorted(wiki.seiten) == sorted(p.stem for p in DATEIEN)


def test_dateien_in_utf8_ohne_cr():
    for p in DATEIEN:
        roh = p.read_bytes()
        roh.decode("utf-8")
        assert b"\r" not in roh, p.name


def test_jeder_wikiverweis_fuehrt_auf_eine_seite():
    wiki = W.lade()
    for s in wiki.reihe:
        for b in s.bloecke:
            stuecke = list(b.teile) + [t for p in b.punkte for t in p]
            stuecke += [t for z in b.kopf for t in z] + [t for r in b.zeilen for z in r for t in z]
            for t in stuecke:
                if t.art == "verweis" and t.ziel.startswith("/wiki/"):
                    ziel = t.ziel[len("/wiki/"):].split("#")[0]
                    assert ziel in wiki.seiten, (s.name, t.ziel)


def test_jeder_verweis_in_den_dateien_ist_einer():
    """Ein [Wort](Ziel) mit fremdem Ziel würde still zu Text - in den echten Dateien nicht."""
    for p in DATEIEN:
        for wort, ziel in re.findall(r"\[([^\]]+)\]\(([^)\s]+)\)", p.read_text(encoding="utf-8")):
            assert W._ziel_gilt(ziel), (p.name, ziel)


VERBOTEN = [
    (re.compile(r"\b\d{1,3}\.\d{1,3}\.\d{1,3}\.\d{1,3}\b"), "IP-Adresse"),
    (re.compile(r"[A-Za-z]:[\\/]"), "Laufwerkspfad"),
    (re.compile(r"\\\\"), "UNC-Pfad"),
    (re.compile(r"(?i)" + "friedrich" + "nas" + r"|localhost|\bnas\b|passwort|password"
                r"|\.properties|\.env\b"), "Betriebsinterna"),
    (re.compile(r"(?i)freimarken\.[a-z]+\.[a-z]"), "Rechtename"),
    # Befehle des Teams - als Befehl geschrieben (`/team`); die Seite /team darf verlinkt sein.
    (re.compile(r"`/(strafe|meldung|einsehen|portal|team|bundesprojekt)\b"), "Team-Befehl"),
    (re.compile(r"/jagd (liste|neu|zuruecksetzen)|/freimarken (geld|goldgeld|besitz|neuladen)"),
     "Team-Zweig"),
    (re.compile(r"-?\d{1,4}\s*/\s*-?\d{1,3}\s*/\s*-?\d{1,4}"), "Koordinate"),
    (re.compile(r"(?i)\b[xyz]\s*[=:]\s*-?\d"), "Koordinate"),
]


@pytest.mark.parametrize("pfad", DATEIEN, ids=lambda p: p.stem)
def test_keine_verbotenen_muster(pfad: Path):
    text = pfad.read_text(encoding="utf-8")
    for muster, was in VERBOTEN:
        assert not muster.search(text), (pfad.name, was, muster.search(text).group(0))


# --- Die Seiten ------------------------------------------------------------------------------

def test_uebersicht_zeigt_jede_seite_und_jede_kategorie():
    wiki = W.lade()
    seite = baue().client.get("/wiki")
    assert seite.status_code == 200
    for s in wiki.reihe:
        assert f'href="/wiki/{s.name}"' in seite.text
    for k in wiki.kategorien:
        assert k.name in _text(seite.text)


def test_jede_seite_oeffnet():
    client = baue().client
    for s in W.lade().reihe:
        antwort = client.get("/wiki/" + s.name)
        assert antwort.status_code == 200, s.name
        assert s.titel.replace("&", "&amp;") in antwort.text


def test_menue_nennt_das_wiki():
    seite = baue().client.get("/")
    assert '<a href="/wiki">Wiki</a>' in seite.text
    unterseite = baue().client.get("/wiki/erste-schritte")
    assert '<a href="/wiki" aria-current="page">Wiki</a>' in unterseite.text


@pytest.mark.parametrize("pfad", ["/wiki/gibtsnicht", "/wiki/..%2Fmain", "/wiki/ERSTE-SCHRITTE",
                                  "/wiki/erste_schritte", "/wiki/%2e%2e"])
def test_unbekannte_seite_ist_404(pfad):
    antwort = baue().client.get(pfad)
    assert antwort.status_code == 404
    assert "Diese Wiki-Seite gibt es nicht" in antwort.text or "Nicht gefunden" in antwort.text


def test_blaettern_und_seitenleiste():
    wiki = W.lade()
    zweite = wiki.reihe[1]
    seite = baue().client.get("/wiki/" + zweite.name).text
    assert f'href="/wiki/{wiki.reihe[0].name}"' in seite
    assert f'href="/wiki/{wiki.reihe[2].name}"' in seite


# --- Suche -----------------------------------------------------------------------------------

def test_suche_findet_mit_und_ohne_umlaut():
    client = baue().client
    for wort in ("Fähigkeit", "Faehigkeit", "FÄHIGKEIT"):
        seite = client.get("/wiki", params={"q": wort})
        assert seite.status_code == 200
        assert 'href="/wiki/berufe"' in seite.text, wort
        assert "<mark>" in seite.text


def test_suche_ohne_treffer_sagt_es():
    seite = baue().client.get("/wiki", params={"q": "quarkwolkenzz"})
    assert "Dazu steht nichts im Wiki" in seite.text


def test_suche_maskiert_die_anfrage_und_kuerzt_sie():
    seite = baue().client.get("/wiki", params={"q": '<script>alert(1)</script>' + "x" * 300})
    assert seite.status_code == 200
    assert "<script>alert" not in seite.text
    assert "&lt;script&gt;" in seite.text
    assert "x" * 81 not in seite.text


def test_suche_mehrere_woerter_alle_noetig():
    wiki = W.lade()
    alle = W.suche(wiki, "Mark")
    beide = W.suche(wiki, "Mark Schmied")
    assert beide and len(beide) <= len(alle)
    for t in beide:
        g = W.falte(t.seite.klartext)
        assert "mark" in g and "schmied" in g


# --- Sicherheit des Zerlegens -------------------------------------------------------------------

BOESE = """---
titel: Böse <b>Seite</b>
kategorie: Probe
reihenfolge: 1
kurz: <img src=x onerror=alert(1)>
---
## Kopf <script>alert(1)</script>

Text <img src=x onerror=alert(2)> und **<i>fett</i>** und `<code>` und
[klick](javascript:alert(3)) und [weg](//boese.probe/x) und [gut](/wiki/probe#kopf)
und [daten](data:text/html,x) und [anker](#kopf).

- <a href="https://boese.probe">Liste</a>

| <th>a</th> | b |
|---|---|
| <td onclick=x>1</td> | 2 |

> <style>body{}</style>
"""


def test_nichts_aus_der_datei_wird_html(tmp_path, monkeypatch):
    (tmp_path / "probe.md").write_text(BOESE, encoding="utf-8")
    monkeypatch.setattr(W, "ORDNER", tmp_path)
    monkeypatch.setattr(W.lade, "__defaults__", (tmp_path,))
    client = baue().client
    seite = client.get("/wiki/probe").text
    for verboten in ("<script>alert", "<img src=x", "<i>fett", "<b>Seite", "<style>",
                     "javascript:", 'href="//boese', "data:text", 'href="https://boese',
                     "onclick=x>", "<th>a</th>"):
        assert verboten not in seite, verboten
    assert "&lt;script&gt;" in seite
    assert '<a href="/wiki/probe#kopf">gut</a>' in seite
    assert '<a href="#kopf">anker</a>' in seite
    # Die abgewiesenen Verweise bleiben als bloßer Text stehen
    assert "klick" in seite and "weg" in seite
    uebersicht = client.get("/wiki", params={"q": "onerror"}).text
    assert "<img" not in uebersicht.replace('<img src="/statisch/wappen.svg"', "")


def test_kopf_fehlt_oder_kaputt():
    with pytest.raises(W.WikiFehler):
        W.lies_seite("a", "kein Kopf")
    with pytest.raises(W.WikiFehler):
        W.lies_seite("a", "---\ntitel: A\nkategorie: B\n---\nText")
    with pytest.raises(W.WikiFehler):
        W.lies_seite("a", "---\ntitel: A\nkategorie: B\nreihenfolge: zehn\n---\nText")


def test_kaputte_datei_faellt_weg_der_rest_bleibt(tmp_path):
    (tmp_path / "gut.md").write_text("---\ntitel: Gut\nkategorie: K\nreihenfolge: 1\n---\nJa",
                                     encoding="utf-8")
    (tmp_path / "kaputt.md").write_text("ohne Kopf", encoding="utf-8")
    (tmp_path / "Gross.md").write_text("---\ntitel: G\nkategorie: K\nreihenfolge: 2\n---\nJa",
                                       encoding="utf-8")
    assert list(W.lade(tmp_path).seiten) == ["gut"]


def test_bloecke_der_reihe_nach():
    b = W.bloecke("## Eins\n\nA\nB\n\n- x\n  weiter\n- y\n\n1. a\n2. b\n\n| k | l |\n|---|---|\n"
                  "| 1 | 2 |\n\n> Achtung\n> zwei\n\n### Zwei\n## Eins")
    assert [x.art for x in b] == ["h2", "absatz", "liste", "zahlliste", "tabelle", "hinweis",
                                  "h3", "h2"]
    assert W.klar(b[1].teile) == "A B"
    assert W.klar(b[2].punkte[0]) == "x weiter"
    assert [W.klar(z) for z in b[4].zeilen[0]] == ["1", "2"]
    assert W.klar(b[5].teile) == "Achtung zwei"
    assert b[0].anker == "eins" and b[7].anker == "eins-2"


def test_anker_ohne_umlaute():
    assert W.bloecke("## Grundstücke & Größe")[0].anker == "grundstuecke-groesse"
