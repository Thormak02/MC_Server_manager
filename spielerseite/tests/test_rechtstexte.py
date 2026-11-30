"""Die Rechtstexte (AGB, Widerrufsbelehrung, Muster-Widerrufsformular) und die Abzeichen.

Die Texte liegen in einem Probenordner (``shophilfen.rechtsordner``). Nur die Proben unter
"Die echten Dateien" lesen ``spielerseite/recht/`` selbst: die Naht zum Format der Entwürfe,
die Tafel der Freigaben und die Zeilenenden im Checkout.
"""
from __future__ import annotations

import re
import shutil
import subprocess
from datetime import timedelta
from html import unescape
from pathlib import Path

import pytest

from spielerseite import abzeichen as AB
from spielerseite import ranglisten as R
from spielerseite import rechtstexte as RT
from spielerseite import staedte as ST
from spielerseite.datenbank import SATZ_NICHT_ERREICHBAR, DatenFehler
from spielerseite.tests.hilfen import SPIELER_A, SPIELER_B, START, baue, hinweise, naiv, verknuepfe
from spielerseite.tests.shophilfen import (BETREIBER_MAIL, EINSTELLUNGEN, FASSUNG, gib_frei,
                                           rechtsordner)

SEITEN = {"/agb": "agb.txt", "/widerruf": "widerruf.txt",
          "/widerruf/formular": "widerrufsformular.txt"}
BANNER = "Entwurf – nicht in Kraft."


def _aufbau(tmp_path, monkeypatch, *, freigeben: bool, **einstellungen):
    ordner = rechtsordner(tmp_path)
    if freigeben:
        gib_frei(monkeypatch, ordner)
    a = baue(recht_ordner=ordner, zwischenspeicher_sekunden=0)
    a.quelle.eigen.lege("shop_einstellungen", {**EINSTELLUNGEN, **einstellungen})
    return a, ordner


@pytest.mark.parametrize("pfad", sorted(SEITEN))
def test_ohne_freigabe_der_entwurf_mit_banner(tmp_path, monkeypatch, pfad):
    a, _ = _aufbau(tmp_path, monkeypatch, freigeben=False)
    html = a.client.get(pfad).text
    assert BANNER in html and "ENTWURF" in html and "Fassung " + FASSUNG not in html


@pytest.mark.parametrize("pfad", sorted(SEITEN))
def test_geltende_fassung_ohne_banner(tmp_path, monkeypatch, pfad):
    a, _ = _aufbau(tmp_path, monkeypatch, freigeben=True)
    html = a.client.get(pfad).text
    assert BANNER not in html and "ENTWURF" not in html
    assert "Fassung " + FASSUNG in html


def test_eine_veraenderte_datei_macht_die_fassung_zum_entwurf(tmp_path, monkeypatch):
    a, ordner = _aufbau(tmp_path, monkeypatch, freigeben=True)
    (ordner / FASSUNG / "widerruf.txt").write_text("nachträglich", encoding="utf-8")
    for pfad in SEITEN:
        assert BANNER in a.client.get(pfad).text, pfad


def test_platzhalter_aus_den_einstellungen_und_ohne_wert_ein_vermerk(tmp_path, monkeypatch):
    a, _ = _aufbau(tmp_path, monkeypatch, freigeben=True)
    agb = a.client.get("/agb").text
    assert "Vertragspartner ist Probe Betreiber." in agb
    assert "Probeweg Eins\nProbestadt" in agb and "Bereitstellung binnen zweier Tage." in agb
    formular = a.client.get("/widerruf/formular").text
    assert "An Probe Betreiber, " + BETREIBER_MAIL + ", " + RT.OHNE_WERT in formular
    assert "{betreiber" not in agb + formular


def test_ohne_einstellungen_alle_platzhalter_ohne_wert(tmp_path, monkeypatch):
    ordner = rechtsordner(tmp_path)
    a = baue(recht_ordner=ordner)
    html = a.client.get("/agb").text
    assert BANNER in html and "Vertragspartner ist " + RT.OHNE_WERT + "." in html


def test_aufbau_ueberschrift_absatz_und_liste():
    text = ("## Titel\n\nerste Zeile\nzweite Zeile\n\n- eins\n- zwei\n\n## Zweiter\nText {x}\n"
            "danach {betreiber_name}")
    bloecke = RT.bloecke(text, {"betreiber_name": "## kein Titel\n- kein Punkt"})
    assert [(b.art, b.zeilen) for b in bloecke] == [
        ("ueberschrift", ["Titel"]),
        ("absatz", ["erste Zeile", "zweite Zeile"]),
        ("liste", ["eins", "zwei"]),
        ("ueberschrift", ["Zweiter"]),
        # Ein Wert bildet keine Überschrift und keinen Punkt; unbekannte Platzhalter bleiben.
        ("absatz", ["Text {x}", "danach ## kein Titel\n- kein Punkt"]),
    ]


def test_text_erscheint_maskiert(tmp_path, monkeypatch):
    a, ordner = _aufbau(tmp_path, monkeypatch, freigeben=False,
                        betreiber_name="<script>alert(1)</script>")
    (ordner / RT.ENTWURF / "agb.txt").write_text("<b>fett</b> {betreiber_name}\n",
                                                 encoding="utf-8")
    html = a.client.get("/agb").text
    assert "<b>fett</b>" not in html and "&lt;b&gt;fett&lt;/b&gt;" in html
    assert "<script>alert" not in html


def test_ohne_datei_ein_satz_und_ohne_datenbank_kein_text(tmp_path, monkeypatch):
    a = baue(zwischenspeicher_sekunden=0)                     # Ordner gibt es nicht
    assert "Dieser Text steht noch nicht bereit." in a.client.get("/agb").text
    a.quelle.eigen_fehler = DatenFehler(SATZ_NICHT_ERREICHBAR, "Probe")
    antwort = a.client.get("/widerruf")
    assert antwort.status_code == 200 and hinweise(antwort.text) == [SATZ_NICHT_ERREICHBAR]


def test_lies_nimmt_nur_bekannte_dateien_und_geltende_fassungen(tmp_path, monkeypatch):
    ordner = rechtsordner(tmp_path)
    assert RT.lies(ordner, RT.ENTWURF, "agb.txt").startswith("ENTWURF")
    assert RT.lies(ordner, FASSUNG, "agb.txt") is None          # nicht freigegeben
    assert RT.lies(ordner, RT.ENTWURF, "../" + FASSUNG + "/agb.txt") is None
    gib_frei(monkeypatch, ordner)
    assert RT.lies(ordner, FASSUNG, "agb.txt").startswith("## Geltung")


# --- Die echten Dateien unter spielerseite/recht/ ------------------------------------------------

ECHTER_ORDNER = Path(RT.__file__).resolve().parent / "recht"
PRUEFZEILE = "PRUEFEN LASSEN:"


@pytest.mark.parametrize("pfad", sorted(SEITEN))
def test_die_echten_entwuerfe_erscheinen_ganz(pfad):
    """Die Naht zum Format der Rechtstexte: Jede Zeile der ECHTEN Entwurfsdatei kommt an,
    jede Überschrift als h2, jeder Punkt als li, jeder Platzhalter gefüllt. Die Erwartung
    setzt die Probe selbst ein - nicht über ``RT.bloecke``."""
    werte = {**EINSTELLUNGEN, "betreiber_telefon": "0123 456"}
    a = baue(recht_ordner=ECHTER_ORDNER, zwischenspeicher_sekunden=0)
    a.quelle.eigen.lege("shop_einstellungen", werte)
    antwort = a.client.get(pfad)
    assert antwort.status_code == 200
    artikel = antwort.text.split('<article class="blatt text rechtstext">')[1]
    artikel = artikel.split("</article>")[0]
    assert BANNER in artikel

    zeilen = [z for z in (ECHTER_ORDNER / RT.ENTWURF / SEITEN[pfad]).read_text(
        encoding="utf-8").split("\n") if z.strip()]
    assert artikel.count("<h2>") == sum(z.startswith("## ") for z in zeilen) > 0
    assert artikel.count('<li class="zeilen">') == sum(z.startswith("- ") for z in zeilen)
    lesbar = unescape(artikel)
    for zeile in zeilen:
        inhalt = zeile[3:] if zeile.startswith("## ") else (
            zeile[2:] if zeile.startswith("- ") else zeile)
        for name in RT.PLATZHALTER:
            inhalt = inhalt.replace("{" + name + "}", str(werte[name]))
        assert inhalt.strip() in lesbar, zeile[:60]
    assert "{" not in lesbar and RT.OHNE_WERT not in lesbar


def _maengel_der_freigabe(ordner: Path, fassung: str) -> list[str]:
    """Was gegen eine eingetragene Freigabe spricht - LIESMICH.md, Schritte 1 und 4."""
    maengel = [] if RT.fassung_gilt(fassung, ordner) else [fassung + ": Ordner oder SHA-256"]
    for datei in RT.DATEIEN:
        pfad = ordner / fassung / datei
        if pfad.is_file() and any(z.startswith(PRUEFZEILE) for z in
                                  pfad.read_text(encoding="utf-8").split("\n")):
            maengel.append(fassung + "/" + datei + ": " + PRUEFZEILE)
    return maengel


def test_jede_freigegebene_fassung_liegt_unveraendert_und_ohne_pruefzeile():
    """Die Tafel gegen die ECHTEN Ordner: Wer eine Datei einer Fassung nachträglich ändert
    oder eine Fassung mit offener Prüfzeile einträgt, macht diese Probe rot."""
    maengel = [m for fassung in RT.FREIGEGEBEN
               for m in _maengel_der_freigabe(ECHTER_ORDNER, fassung)]
    assert maengel == []


def test_der_echte_entwurf_waere_keine_freigabe(tmp_path, monkeypatch):
    """Gegenprobe zur Tafelprobe: der echte Entwurf als Fassung, mit passender Tafel -
    die Hashes stimmen, aber jede Datei trägt eine Prüfzeile. Die setzt die Probe selbst:
    Der echte Entwurf hat seit der Freigabe vom 30.11.2026 keine mehr."""
    ordner = tmp_path / "recht"
    shutil.copytree(ECHTER_ORDNER / RT.ENTWURF, ordner / FASSUNG)
    for datei in RT.DATEIEN:
        pfad = ordner / FASSUNG / datei
        pfad.write_bytes(pfad.read_bytes() + (PRUEFZEILE + " Probe" + chr(10)).encode("utf-8"))
    gib_frei(monkeypatch, ordner)
    assert _maengel_der_freigabe(ordner, FASSUNG) == [
        FASSUNG + "/" + datei + ": " + PRUEFZEILE for datei in RT.DATEIEN]
    (ordner / FASSUNG / "agb.txt").write_bytes(b"geaendert\n")
    assert _maengel_der_freigabe(ordner, FASSUNG)[0] == FASSUNG + ": Ordner oder SHA-256"


@pytest.mark.skipif(shutil.which("git") is None, reason="kein git auf diesem Rechner")
def test_die_rechtstexte_bleiben_im_checkout_lf():
    """Die Tafel hasht die Bytes. Ein Checkout mit core.autocrlf=true machte aus LF ein CRLF -
    der Hash passte nicht mehr, und der Shop bliebe still zu. .gitattributes hält den Ordner
    auf LF, auch für eine künftige Fassung."""
    wurzel = ECHTER_ORDNER.parents[1]
    pfade = ["spielerseite/recht/entwurf/agb.txt", "spielerseite/recht/2026-12-01/widerruf.txt"]
    ergebnis = subprocess.run(["git", "check-attr", "eol", "--", *pfade], cwd=wurzel,
                              capture_output=True, text=True, timeout=30, check=True)
    assert ergebnis.stdout.split("\n")[:2] == [p + ": eol: lf" for p in pfade]


@pytest.mark.parametrize("pfad", ["/", "/shop", "/agb", "/datenschutz", "/gibt-es-nicht"])
def test_fuss_verweist_auf_agb_und_widerruf(pfad):
    fuss = baue().client.get(pfad).text.split('<footer class="fuss">')[1]
    assert 'href="/agb">AGB</a>' in fuss and 'href="/widerruf">Widerruf</a>' in fuss


def test_navigation_kennt_den_shop():
    html = baue().client.get("/shop").text
    assert '<a href="/shop" aria-current="page">Shop</a>' in html


# --- Abzeichen ----------------------------------------------------------------------------------

def _mitglieder(a, **bis):
    zeilen = {"A": (SPIELER_A, "foerderer"), "B": (SPIELER_B, "stifter")}
    for schluessel, zeit in bis.items():
        spieler, stufe = zeilen[schluessel]
        a.quelle.eigen.lege("mitglieder_spiegel", {"spieler": spieler, "stufe": stufe,
                                                    "bis": naiv(zeit)})


def _abzeichen(html: str) -> list[str]:
    return re.findall(r'<span class="abzeichen">([^<]+)</span>', html)


def test_rangliste_zeigt_laufende_abzeichen():
    a = baue()
    a.quelle.spiel[R.SQL_RANG_VERMOEGEN] = [{"spieler": SPIELER_A, "wert": 5},
                                            {"spieler": SPIELER_B, "wert": 3}]
    # A läuft noch, B ist gerade abgelaufen (bis genau zur Stichzeit).
    _mitglieder(a, A=START + timedelta(days=1), B=START)
    assert _abzeichen(a.client.get("/ranglisten?liste=vermoegen").text) == ["Förderer"]


def test_ohne_mitgliedschaft_keine_zeile_veraendert():
    a = baue()
    a.quelle.spiel[R.SQL_RANG_VERMOEGEN] = [{"spieler": SPIELER_A, "wert": 5}]
    html = a.client.get("/ranglisten?liste=vermoegen").text
    assert _abzeichen(html) == [] and "<td>11111111</td>" in html


def test_stadtseiten_zeigen_abzeichen():
    a = baue()
    a.quelle.spiel[ST.SQL_STAEDTE] = [{"id": 7, "name": "Ort", "eigentuemer": SPIELER_A,
                                      "erworben_am": naiv(START), "buerger": 1, "frei": 0,
                                      "ab_preis": None}]
    a.quelle.spiel[ST.SQL_STADT] = [{"id": 7, "name": "Ort", "eigentuemer": SPIELER_A,
                                    "erworben_am": naiv(START), "regeln": None}]
    a.quelle.spiel[ST.SQL_STADT_BUERGER] = [{"spieler": SPIELER_B, "grundstuecke": 2}]
    _mitglieder(a, A=START + timedelta(days=3), B=START + timedelta(days=3))
    assert _abzeichen(a.client.get("/staedte").text) == ["Förderer"]
    assert _abzeichen(a.client.get("/staedte/7").text) == ["Förderer", "Stifter"]


def test_abzeichen_ohne_datenbank_die_liste_trotzdem():
    a = baue()
    a.quelle.spiel[R.SQL_RANG_VERMOEGEN] = [{"spieler": SPIELER_A, "wert": 5}]
    a.quelle.eigen_fehler_bei[AB.EIGEN_ABZEICHEN] = DatenFehler(SATZ_NICHT_ERREICHBAR, "Probe")
    antwort = a.client.get("/ranglisten?liste=vermoegen")
    assert antwort.status_code == 200 and hinweise(antwort.text) == []
    assert '<td class="zahlspalte">5</td>' in antwort.text


def test_abzeichen_fragt_mit_der_stichzeit_ueber_den_zwischenspeicher():
    a = baue(zwischenspeicher_sekunden=60)
    a.quelle.spiel[R.SQL_RANG_VERMOEGEN] = [{"spieler": SPIELER_A, "wert": 5}]
    a.client.get("/ranglisten?liste=vermoegen")
    a.uhr.vor(seconds=20)
    a.client.get("/ranglisten?liste=vermoegen")
    fragen = [z for z in a.quelle.aufrufe if z[1] == AB.EIGEN_ABZEICHEN]
    assert len(fragen) == 1
    assert fragen[0][2] == {"jetzt": naiv(START), "grenze": AB.HOECHSTENS} == {
        "jetzt": naiv(START), "grenze": fragen[0][3]}


def test_profil_zeigt_die_eigene_mitgliedschaft():
    a = baue()
    verknuepfe(a, SPIELER_A)
    assert _abzeichen(a.client.get("/profil").text) == []
    _mitglieder(a, A=START + timedelta(days=12))
    html = a.client.get("/profil").text
    assert _abzeichen(html) == ["Förderer"]
    assert "Förderer bis 22.03.2026, 15:30 Uhr" in html


def test_unbekannte_stufe_mit_grossem_anfang():
    e = baue(abzeichen_namen={}).einstellungen
    assert (e.abzeichen("foerderer"), e.abzeichen(""), e.abzeichen(None)) == ("Foerderer", "", "")


def test_ausgeblendetes_abzeichen_fehlt_oeffentlich():
    """nD-3: Zwei laufende Mitgliedschaften, B ausgeblendet (groß geschrieben eingetragen,
    wie ein Betreiber es abtippen mag) - die öffentlichen Seiten zeigen nur A. B's eigenes
    Profil zeigt seine Mitgliedschaft weiter. Gegenrichtung: ohne Liste beide."""
    for liste, erwartet in (("", {SPIELER_A: "Förderer", SPIELER_B: "Stifter"}),
                            (SPIELER_B.upper() + ", ", {SPIELER_A: "Förderer"})):
        a = baue(abzeichen_ausgeblendet=liste)
        _mitglieder(a, A=START + timedelta(days=3), B=START + timedelta(days=3))
        assert AB.abzeichen_fuer(a.quelle, [SPIELER_A, SPIELER_B], jetzt=START,
                                 einstellungen=a.einstellungen) == erwartet, liste
        a.quelle.spiel[ST.SQL_STADT] = [{"id": 7, "name": "Ort", "eigentuemer": SPIELER_A,
                                        "erworben_am": naiv(START), "regeln": None}]
        a.quelle.spiel[ST.SQL_STADT_BUERGER] = [{"spieler": SPIELER_B, "grundstuecke": 2}]
        assert _abzeichen(a.client.get("/staedte/7").text) == list(erwartet.values()), liste
        verknuepfe(a, SPIELER_B)
        assert _abzeichen(a.client.get("/profil").text) == ["Stifter"], liste


def test_ausgeblendete_kennungen_kommen_als_komma_liste_aus_der_umgebung(monkeypatch):
    """FMS_ABZEICHEN_AUSGEBLENDET: Komma-Liste, Leerraum und Leeres fallen weg, groß wird
    klein (so stehen die Kennungen in mitglieder_spiegel); leer heißt niemand, und etwas
    anderes als eine Kennung hält die Seite an, statt still nichts auszublenden."""
    from pydantic import ValidationError
    from spielerseite.einstellungen import Einstellungen
    monkeypatch.setenv("FMS_ABZEICHEN_AUSGEBLENDET", " " + SPIELER_A.upper() + " ,," + SPIELER_B)
    assert Einstellungen(_env_file=None).abzeichen_ausgeblendet == {SPIELER_A, SPIELER_B}
    monkeypatch.setenv("FMS_ABZEICHEN_AUSGEBLENDET", "")
    assert Einstellungen(_env_file=None).abzeichen_ausgeblendet == frozenset()
    monkeypatch.setenv("FMS_ABZEICHEN_AUSGEBLENDET", SPIELER_A + ",Anna")
    with pytest.raises(ValidationError, match="FMS_ABZEICHEN_AUSGEBLENDET"):
        Einstellungen(_env_file=None)
