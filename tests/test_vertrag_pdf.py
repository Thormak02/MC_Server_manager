"""Die Vertragsunterlagen als PDF (vertrag_pdf): vollstaendig, lesbar, umgebrochen."""
from __future__ import annotations

import re
from pathlib import Path

import pytest

from app.services import gutschein_pdf as g
from app.services import vertrag_pdf

RECHT = Path(__file__).resolve().parents[1] / "spielerseite" / "recht"
FASSUNGEN = sorted(p.name for p in RECHT.iterdir() if p.is_dir() and (p / "agb.txt").is_file())
GRUND = {"nummer": "FM-ABCDEFGH", "angaben": [("Artikel", "25 Goldmark")],
         "erklaerungen": ["Du hast zugestimmt."], "fassung": "2026-01-01",
         "texte": [("Allgemeine Geschäftsbedingungen", "## § 1\n\nEin Satz.")],
         "betreiber": "Probebetrieb\nProbeweg 1"}


def text_aus(daten: bytes) -> str:
    """Der Text des PDF in Lesefolge, Zeilen mit einem Leerzeichen verbunden."""
    stuecke = re.findall(rb"\(((?:\\.|[^()\\])*)\) Tj", daten)
    return " ".join(re.sub(rb"\\(.)", rb"\1", s).decode("cp1252") for s in stuecke)


def _seiten(daten: bytes) -> int:
    return len(re.findall(rb"/Type /Page\b(?!s)", daten))


def ohne_fuss(text: str) -> str:
    """Ein Absatz ueber den Seitenwechsel haengt so wieder zusammen."""
    return re.sub(r" ?Die Freimarken, Bestellung FM-ABCDEFGH Seite \d+ von \d+", "", text)


@pytest.mark.parametrize("fassung", FASSUNGEN)
def test_jede_zeile_der_rechtstexte_steht_im_pdf(fassung):
    texte = [(datei, (RECHT / fassung / datei).read_text(encoding="utf-8"))
             for datei in ("agb.txt", "widerruf.txt", "widerrufsformular.txt")]
    daten = vertrag_pdf.baue(**{**GRUND, "fassung": fassung, "texte": texte})
    alles = ohne_fuss(text_aus(daten))
    gezaehlt = 0
    for _, text in texte:
        for zeile in text.splitlines():
            soll = " ".join(zeile.removeprefix("## ").removeprefix("- ").split())
            assert soll in alles, soll[:80]
            gezaehlt += bool(soll)
    assert gezaehlt > 50 and _seiten(daten) >= 5


def test_aufbau_und_seitenzahlen():
    daten = vertrag_pdf.baue(**GRUND)
    assert daten.startswith(b"%PDF-1.") and daten.rstrip().endswith(b"%%EOF")
    assert _seiten(daten) == 2 and b"/Count 2" in daten
    alles = text_aus(daten)
    assert "Seite 1 von 2" in alles and "Seite 2 von 2" in alles
    assert "25 Goldmark" in alles and "Du hast zugestimmt." in alles and "Probeweg 1" in alles
    stelle = int(re.search(rb"startxref\s+(\d+)", daten).group(1))
    assert daten[stelle:stelle + 4] == b"xref"
    for nummer, ab in enumerate(re.findall(rb"(\d{10}) 00000 n", daten), 1):
        assert daten[int(ab):].startswith(b"%d 0 obj" % nummer), nummer
    assert daten == vertrag_pdf.baue(**GRUND), "gleiche Eingabe, gleiche Bytes"


def test_langer_text_laeuft_ueber_seiten_und_nie_ueber_den_rand():
    lang = "\n\n".join(["## Abschnitt", "Wort " * 400, "- " + "W" * 300] * 12)
    daten = vertrag_pdf.baue(**{**GRUND, "texte": [("Lang", lang)],
                                "angaben": [("Gruß", "W" * 200)]})
    assert _seiten(daten) > 4
    zeilen = re.findall(
        rb"/F(\d) ([\d.]+) Tf.*?([\d.]+) ([\d.]+) (?:Td|Tm).*?\(((?:\\.|[^()\\])*)\) Tj",
        daten, re.S)
    assert len(zeilen) > 300
    for _, _, x, y, _ in zeilen:
        assert 0 < float(x) < g.SEITE_B and 30 <= float(y) < g.SEITE_H - 40


def test_doppelter_titel_faellt_weg_und_der_paragraf_bleibt_bei_seiner_zahl():
    daten = vertrag_pdf.baue(**{**GRUND, "texte": [
        ("Widerrufsbelehrung", "## Widerrufsbelehrung\n\nInhalt.")]})
    # Einmal in der Uebersicht der ersten Seite, einmal als Titel.
    assert text_aus(daten).count("Widerrufsbelehrung") == 2
    for breite in range(60, 200, 3):
        zeilen = g._umbruch("Das gilt nach § 327r BGB und (z. B. hier) nach §§ 1 ff.", "H", 9, breite)
        assert not any(z.endswith(("§", "z.")) for z in zeilen), zeilen
