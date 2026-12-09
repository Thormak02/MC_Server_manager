"""Das Wappen auf dem Profil: eigener Pfad, image/png, Grenze, Cache, nie HTML aus der Datenbank."""
from __future__ import annotations

import ast
import re

from spielerseite import profil as P
from spielerseite import wappen as W
from spielerseite.datenbank import SATZ_NICHT_ERREICHBAR, DatenFehler
from spielerseite.tests.hilfen import SPIELER_A, SPIELER_B, baue, verknuepfe
from spielerseite.tests.test_seiten import PNG, _utc, _zwei_spieler


def _mit_wappen(spieler=SPIELER_A):
    a = baue(quelle=_zwei_spieler())
    verknuepfe(a, spieler)
    return a


def test_profil_zeigt_das_wappen_ueber_den_eigenen_pfad():
    a = _mit_wappen()
    seite = a.client.get("/profil").text
    treffer = re.findall(r'<img class="wappenbild" src="(/profil/wappen\.png\?v=\d+)"', seite)
    assert len(treffer) == 1, seite[:300]
    # Die Adresse trägt nie eine Kennung - die Kennung kommt aus der Sitzung.
    assert SPIELER_A not in treffer[0] and SPIELER_B not in treffer[0]


def test_profil_ohne_wappen_zeigt_kein_bild():
    a = baue()
    verknuepfe(a, SPIELER_A)
    assert "wappenbild" not in a.client.get("/profil").text


def test_wappen_kommt_als_png_mit_cache_und_nosniff():
    a = _mit_wappen()
    antwort = a.client.get("/profil/wappen.png")
    assert antwort.status_code == 200
    assert antwort.headers["content-type"] == "image/png"
    assert antwort.content == PNG + b"A"            # das eigene, nicht das von B
    assert antwort.headers["cache-control"] == "private, max-age=86400"
    assert antwort.headers["x-content-type-options"] == "nosniff"
    assert "default-src 'self'" in antwort.headers["content-security-policy"]


def test_wappen_fragt_mit_der_kennung_der_sitzung_und_der_grenze():
    a = _mit_wappen(SPIELER_B)
    # Ein Kennungsparameter in der Adresse ändert nichts.
    antwort = a.client.get("/profil/wappen.png", params={"ich": SPIELER_A, "spieler": SPIELER_A})
    assert antwort.content == PNG + b"B"
    fragen = a.quelle.gefragt(W.SQL_WAPPEN_BILD)
    assert [f[2] for f in fragen] == [{"ich": SPIELER_B, "hoechst": W.HOECHSTE_BYTES}]
    assert fragen[0][3] == 1


def test_ohne_sitzung_oder_ohne_wappen_gibt_es_404_ohne_zwischenspeicher():
    a = baue(quelle=_zwei_spieler())
    antwort = a.client.get("/profil/wappen.png")
    assert antwort.status_code == 404 and antwort.headers["cache-control"] == "private, no-store"
    assert a.quelle.gefragt(W.SQL_WAPPEN_BILD) == []
    leer = baue()
    verknuepfe(leer, SPIELER_A)
    antwort = leer.client.get("/profil/wappen.png")
    assert antwort.status_code == 404 and antwort.headers["cache-control"] == "private, no-store"
    assert antwort.headers["content-type"].startswith("text/plain")


def test_zu_grosses_bild_kommt_nicht_durch():
    a = baue(quelle=_zwei_spieler())
    verknuepfe(a, SPIELER_A)
    a.quelle.lege("wappen", {"traeger": "gross", "bild": PNG + b"x" * W.HOECHSTE_BYTES,
                             "geaendert": _utc(2026, 3, 1, 9)})
    # Die Datenbank lässt es schon weg (LENGTH im Satz) - und die Seite prüft die Länge noch einmal.
    zeilen = a.quelle.frage(W.SQL_WAPPEN_BILD, {"ich": "gross", "hoechst": W.HOECHSTE_BYTES},
                            grenze=1)
    assert zeilen == []
    assert W.png_oder_nichts(PNG + b"x" * W.HOECHSTE_BYTES) is None
    assert W.png_oder_nichts(PNG + b"x" * 100) is not None


def test_nur_ein_png_wird_ausgeliefert():
    for roh in (b"<html><script>alert(1)</script></html>", b"GIF89a", b"", None, "text",
                b"\x89PNG"):
        assert W.png_oder_nichts(roh) is None, roh
    a = baue()
    verknuepfe(a, SPIELER_A)
    a.quelle.spiel[W.SQL_WAPPEN_BILD] = [{"bild": b"<script>alert(1)</script>"}]
    antwort = a.client.get("/profil/wappen.png")
    assert antwort.status_code == 404 and b"<script>" not in antwort.content
    a.quelle.spiel[W.SQL_WAPPEN_BILD] = [{"bild": PNG + b"<script>"}]
    antwort = a.client.get("/profil/wappen.png")
    assert antwort.headers["content-type"] == "image/png"      # nur als Bild, nie als Seite


def test_datenbankstoerung_gibt_503_und_keinen_zwischenspeicher():
    a = baue()
    verknuepfe(a, SPIELER_A)
    a.quelle.spiel[W.SQL_WAPPEN_BILD] = DatenFehler(SATZ_NICHT_ERREICHBAR, "weg")
    antwort = a.client.get("/profil/wappen.png")
    assert antwort.status_code == 503 and antwort.headers["cache-control"] == "private, no-store"
    assert "weg" not in antwort.text


def test_profil_ohne_datenbank_antwort_fuer_wappen_zeigt_trotzdem_die_seite():
    a = baue()
    verknuepfe(a, SPIELER_A)
    a.quelle.spiel[P.SQL_WAPPEN] = [{"geaendert": _utc(2026, 2, 1, 9)}]
    assert 'class="wappenbild"' in a.client.get("/profil").text


def test_wappen_modul_schreibt_nie_und_bettet_nichts_ein():
    """Quelltexttafel: kein Schreibsatz, kein HTML-Bau, kein data:-Bild im Modul und im Profil."""
    text = W.__file__
    quelle = open(text, encoding="utf-8").read()
    baum = ast.parse(quelle)
    assert any(isinstance(n, ast.FunctionDef) and n.name == "lies_wappen_bild" for n in baum.body)
    for verboten in ("INSERT", "UPDATE ", "DELETE", "<img", "data:image", "base64"):
        assert verboten not in quelle, verboten
