"""Die Datenschutzerklärung sagt, was Code und Betrieb wirklich tun - mit DEREN Zahlen.

Zwei Arten von Proben:

- ZAHLEN: Die Seite wird mit verstellten Einstellungen und Konstanten gerendert (keine
  davon gleich der Vorgabe ab Werk), und jede Zahl steht dann im Text - mit ihrer Einheit
  und an ihrem Platz. Danach darf im Text KEINE andere Zahl übrig sein als Paragraphen,
  Abschnittsnummern und das Datum des Stands: So fällt eine feste Ziffer auf. Die
  Tafel ``test_jede_frist_aus_dem_quelltext_steht_im_text`` zieht die Fristen aus dem
  Quelltext (Name mit Zeiteinheit) und verstellt jede einzeln; eine neue Frist, die den
  Text nicht erreicht, macht sie rot.
- NAHT: Was der Text über Karte, Namensauflösung, Protokolle, Cookie und den Code beim
  Spielserver sagt, hängt an einer Einstellung außerhalb der Seite (Doku, Caddyfile,
  Starter) oder an einer Stelle im Code (Seite oder Plugin). Die Proben lesen beides und
  halten es zusammen; wo sie Quelltext lesen, prüft eine Gegenprobe an verdorbenen
  Abschriften, dass jede Prüfung anschlägt.

Die erwarteten Sätze sind von Hand geschrieben, nie aus ``allgemein.fristen`` geholt
(Notiz erwartung-aus-dem-gepruefen).
"""
from __future__ import annotations

import ast
import importlib
import json
import logging
import re
import subprocess
from contextlib import contextmanager
from datetime import timedelta
from logging.handlers import RotatingFileHandler
from pathlib import Path

import pytest
from starlette.responses import RedirectResponse

from spielerseite import aufraeumen, bremse, datenbank, main, schema, vorgaenge
from spielerseite import verknuepfung as V
from spielerseite.einstellungen import WURZEL, Einstellungen
from spielerseite.namen import AUSGEBLENDET, anzeigename
from spielerseite.sitzung import COOKIE, neues_token
from spielerseite.tests.hilfen import (CODE, PAKET, SPIELER_A, baue, gilt_bis, sende,
                                       starter_argumente)
from spielerseite.tests.test_betrieb import _powershell
from spielerseite.zugang import Zugang

# Was als Ziffer im Text stehen darf, ohne aus dem Kontext zu kommen.
_OHNE_KONTEXT = re.compile(
    r"(?:Art\.|Abs\.|Nr\.|§)\s*\d+"         # Paragraphen
    r"|Abschnitt\s+\d+"                    # Verweise auf Abschnitte
    r"|Stand: \d{2}\.\d{2}\.\d{4}"         # das Datum des Stands
    r"|IPv[46]\b")
_ZAHL = re.compile(r"\d+(?:\.\d{3})*")


def _seite(**einstellungen) -> str:
    return baue(**einstellungen).client.get("/datenschutz").text


def _text(html: str) -> str:
    """Der Text der Erklärung - ohne Kopf und Fuß, ohne Tags, ohne Abschnittsnummern."""
    treffer = re.search(r"<article\b[^>]*>(.*?)</article>", html, re.S)
    assert treffer, "keine Erklärung auf der Seite"
    inhalt = re.sub(r"<h2>\d+\. ", "<h2>", treffer.group(1))
    return " ".join(re.sub(r"<[^>]+>", " ", inhalt).split())


def _zahlen(text: str) -> set[int]:
    """Jede Zahl, die nicht Paragraph, Verweis oder Stand ist."""
    rest = _OHNE_KONTEXT.sub(" ", text)
    return {int(z.replace(".", "")) for z in _ZAHL.findall(rest)}


def _abschnitte(html: str) -> dict[int, str]:
    """``{Nummer: Text}`` je Abschnitt, aus den Überschriften gelesen."""
    inhalt = re.search(r"<article\b[^>]*>(.*?)</article>", html, re.S).group(1)
    teile = re.split(r"<h2>(\d+)\. ", inhalt)
    return {int(teile[i]): " ".join(re.sub(r"<[^>]+>", " ", teile[i + 1]).split())
            for i in range(1, len(teile), 2)}


def _verstelle(monkeypatch: pytest.MonkeyPatch, **werte: int) -> None:
    orte = {"BREMSE_TAKT_SEKUNDEN": aufraeumen, "EIGEN_TAKT_SEKUNDEN": aufraeumen,
            "IPV6_PRAEFIX": bremse, "PROTOKOLL_GROESSE": main, "PROTOKOLL_VORGAENGER": main,
            "BIBLIOTHEKEN_GROESSE": main, "BIBLIOTHEKEN_VORGAENGER": main}
    for name, wert in werte.items():
        monkeypatch.setattr(orte[name], name, wert)


# --- Zahlen ---------------------------------------------------------------------------------

def test_jede_zahl_im_text_kommt_aus_dem_kontext(monkeypatch):
    _verstelle(monkeypatch, BREMSE_TAKT_SEKUNDEN=180, EIGEN_TAKT_SEKUNDEN=1800,
               IPV6_PRAEFIX=56, PROTOKOLL_GROESSE=250_000, PROTOKOLL_VORGAENGER=2,
               BIBLIOTHEKEN_GROESSE=7_000_000, BIBLIOTHEKEN_VORGAENGER=6)
    text = _text(_seite(sitzung_leerlauf_tage=9, sitzung_hoechstdauer_tage=33,
                        codes_aufbewahren_tage=4, bremse_fenster_sekunden=1260,
                        zwischenspeicher_sekunden=45, stornierte_loeschen_tage=11,
                        entbannung_antwort_tage=13,
                        belege_aufbewahren_jahre=17,
                        geraet_tage=88, code_minuten=14))
    for satz in (
            # Sitzung und Cookie
            "spätestens nach 9 Tagen ohne Nutzung und in jedem Fall nach 33 Tagen.",
            "Das Sitzungscookie behält Ihr Browser bis zu 33 Tage ab der Anmeldung.",
            # Das Konto: Geräte und Codes per Mail
            "bis zu 88 Tage ab der letzten Anmeldung", "Er gilt 14 Minuten.",
            "bis Sie sie abmelden, sonst 88 Tage nach der letzten Anmeldung und spätestens "
            "30 Minuten danach",
            "sobald der Code nicht mehr gilt, spätestens 3 Minuten danach",
            "Das Cookie behält Ihr Browser bis zu 33 Tage",
            "löscht sie spätestens 30 Minuten später aus ihrer Datenbank",
            # Codes
            "Eingelöste Codes aus dem Spiel: 4 Tage nach der Einlösung; spätestens 30 Minuten danach",
            # Bremse
            "das /56-Netz",
            "bis Ihre letzte falsche Eingabe 21 Minuten zurückliegt; spätestens 3 Minuten "
            "nach Ablauf dieser Frist ist sie gelöscht",
            "bis Ihre letzte falsche Eingabe 21 Minuten zurückliegt, gelöscht spätestens "
            "3 Minuten danach",
            # Protokoll und Zwischenspeicher
            "Die Datei wird höchstens 250 kB groß",
            "hebt daneben höchstens 2 ältere Dateien auf",
            "Die Seite hält sie bei höchstens 7 MB und hebt daneben höchstens 6 ältere "
            "Dateien auf",
            "Betriebsprotokoll: bis neuere Meldungen es ablösen",
            "die Datei der Programmbibliotheken, bis neuere Meldungen sie ablösen",
            "zeigt jeden Abzug höchstens 45 Sekunden lang",
            # Shop: stornierte, nie bezahlte Bestellungen
            "die Seite löscht sie 11 Tage nach der Stornierung aus ihrer Datenbank, spätestens "
            "30 Minuten danach",
            # Entbannungsantrag (40g)
            "Ein beantworteter Antrag bleibt 13 Tage nach der Antwort lesbar"):
        assert satz in text, satz
    # Die Sätze für den Fall ohne Wert stehen hier NICHT (die andere Richtung halten
    # test_ohne_wert_steht_ein_eigener_satz und test_jede_protokolldatei_mit_und_ohne_grenze).
    for satz in ("nicht begrenzt", "ohne Grenze", "bei jedem Aufruf neu ab"):
        assert satz not in text, satz
    # Keine Zahl, die nicht aus dem Kontext kommt - und keine fehlt.
    assert _zahlen(text) == {9, 33, 4, 1260 // 60, 180 // 60, 1800 // 60, 56, 250, 2, 7, 6, 45,
                             11, 13, 17, 88, 14,
                             vorgaenge.AUFBEWAHREN.days}


def test_einzahl(monkeypatch):
    _verstelle(monkeypatch, BREMSE_TAKT_SEKUNDEN=60, EIGEN_TAKT_SEKUNDEN=60,
               PROTOKOLL_GROESSE=1, PROTOKOLL_VORGAENGER=1, BIBLIOTHEKEN_GROESSE=1,
               BIBLIOTHEKEN_VORGAENGER=1)
    text = _text(_seite(sitzung_leerlauf_tage=1, sitzung_hoechstdauer_tage=1,
                        codes_aufbewahren_tage=1, bremse_fenster_sekunden=60,
                        zwischenspeicher_sekunden=1, stornierte_loeschen_tage=1,
                        geraet_tage=1, code_minuten=1))
    for satz in ("spätestens nach 1 Tag ohne Nutzung und in jedem Fall nach 1 Tag.",
                 "bis zu 1 Tag ab der Anmeldung", "Er gilt 1 Minute.",
                 "Eingelöste Codes aus dem Spiel: 1 Tag nach der Einlösung",
                 "1 Minute zurückliegt; spätestens 1 Minute nach Ablauf",
                 "spätestens 1 Minute später",
                 "höchstens 1 Byte groß",
                 "hebt daneben höchstens eine ältere Datei auf, jede noch ältere",
                 "Die Seite hält sie bei höchstens 1 Byte und hebt daneben höchstens eine "
                 "ältere Datei auf;",
                 "höchstens 1 Sekunde lang",
                 "die Seite löscht sie 1 Tag nach der Stornierung"):
        assert satz in text, satz
    falsch = re.findall(r"\b1 (?:Tage|Tagen|Minuten|Sekunden)\b|ältere Dateien", text)
    assert falsch == []


def test_eine_frist_wird_nie_gerundet(monkeypatch):
    """Eine Dauer, die nicht in Minuten aufgeht, steht in Sekunden; eine Größe, die nicht in
    MB aufgeht, in kB - sonst stünde auf der Seite eine kürzere Frist als im Code."""
    _verstelle(monkeypatch, BREMSE_TAKT_SEKUNDEN=90, EIGEN_TAKT_SEKUNDEN=5400,
               IPV6_PRAEFIX=48, PROTOKOLL_GROESSE=1_500_000, PROTOKOLL_VORGAENGER=3,
               BIBLIOTHEKEN_GROESSE=2_500_000, BIBLIOTHEKEN_VORGAENGER=7)
    text = _text(_seite(sitzung_leerlauf_tage=8, sitzung_hoechstdauer_tage=31,
                        codes_aufbewahren_tage=5, bremse_fenster_sekunden=125,
                        zwischenspeicher_sekunden=45, stornierte_loeschen_tage=12,
                        entbannung_antwort_tage=16,
                        belege_aufbewahren_jahre=19,
                        geraet_tage=87, code_minuten=13))
    for satz in ("125 Sekunden zurückliegt; spätestens 90 Sekunden nach Ablauf",
                 "spätestens 90 Minuten später",
                 "höchstens 1.500 kB groß",
                 "hält sie bei höchstens 2.500 kB und"):
        assert satz in text, satz
    # Gerundet stünde hier 2 (Minuten) oder 1 bzw. 2 oder 3 (Stunden, MB).
    assert _zahlen(text) == {8, 31, 5, 125, 90, 48, 1500, 3, 2500, 7, 45, 12, 16, 19, 87, 13,
                             vorgaenge.AUFBEWAHREN.days}


def test_ohne_wert_steht_ein_eigener_satz():
    """Ohne Zwischenspeicher (0 Sekunden) ein eigener Satz und keine 0 (Notiz
    gerechneter-wert-ohne-fall). Die Protokolldateien ohne Grenze hält
    ``test_jede_protokolldatei_mit_und_ohne_grenze``."""
    text = _text(_seite(zwischenspeicher_sekunden=0))
    assert ("Die öffentlichen Listen fragt sie bei jedem Aufruf neu ab und merkt sich "
            "davon nichts.") in text
    assert 0 not in _zahlen(text)
    assert "zeigt jeden Abzug" not in text


# Die Sätze je Protokolldatei, mit den Werten aus _GRENZEN. Jeder steht für sich: Keiner
# stützt sich auf die Grenze der anderen Datei (Fund R3-dp-2, "Auch sie ...").
_GRENZEN = {"PROTOKOLL_GROESSE": 250_000, "PROTOKOLL_VORGAENGER": 2,
            "BIBLIOTHEKEN_GROESSE": 8_000_000, "BIBLIOTHEKEN_VORGAENGER": 6}
_SEITE_BEGRENZT = ("Die Datei wird höchstens 250 kB groß; dann beginnt die Seite eine neue und "
                   "hebt daneben höchstens 2 ältere Dateien auf, jede noch ältere löscht sie.")
_SEITE_OHNE = "Ihre Größe ist nicht begrenzt."
_BIBLIOTHEKEN_BEGRENZT = ("Die Seite hält sie bei höchstens 8 MB und hebt daneben höchstens "
                          "6 ältere Dateien auf; neuere Meldungen lösen dort die ältesten ab.")
_BIBLIOTHEKEN_OHNE = "Die Größe dieser Datei ist nicht begrenzt."


@pytest.mark.parametrize("ohne", [
    pytest.param({}, id="beide_begrenzt"),
    pytest.param({"PROTOKOLL_GROESSE": 0}, id="seite_ohne_groesse"),
    pytest.param({"PROTOKOLL_VORGAENGER": 0}, id="seite_ohne_aeltere"),
    pytest.param({"BIBLIOTHEKEN_GROESSE": 0}, id="bibliotheken_ohne_groesse"),
    pytest.param({"BIBLIOTHEKEN_VORGAENGER": 0}, id="bibliotheken_ohne_aeltere"),
    pytest.param({"PROTOKOLL_GROESSE": 0, "BIBLIOTHEKEN_VORGAENGER": 0}, id="beide_ohne"),
    pytest.param({"PROTOKOLL_VORGAENGER": 0, "BIBLIOTHEKEN_GROESSE": 0},
                 id="beide_ohne_andersherum"),
])
def test_jede_protokolldatei_mit_und_ohne_grenze(monkeypatch, ohne):
    """seite.log und bibliotheken.log, jede mit und ohne Grenze - alle vier Paare, und jede
    Hälfte der Bedingung (Größe ODER ältere Dateien 0) für jede Datei. Gemessen: Ist eins
    von beiden 0, rollt RotatingFileHandler nie, und die Datei wächst."""
    _verstelle(monkeypatch, **{**_GRENZEN, **ohne})
    seite_begrenzt = not {"PROTOKOLL_GROESSE", "PROTOKOLL_VORGAENGER"} & set(ohne)
    bibliotheken_begrenzt = not {"BIBLIOTHEKEN_GROESSE", "BIBLIOTHEKEN_VORGAENGER"} & set(ohne)
    html = _seite()
    abschnitte = _abschnitte(html)
    betrieb = abschnitte[3]
    # Jeder Satz an seiner Datei: der von seite.log vor bibliotheken.log, der von
    # bibliotheken.log vor der Datei des Webservers.
    anfang = betrieb.index("Protokolldatei seite.log")
    mitte = betrieb.index("Warnungen und Fehler der Programmbibliotheken")
    ende = betrieb.index("Fehler ihres Webservers (uvicorn)")
    assert anfang < mitte < ende
    seite_teil, bibliotheken_teil = betrieb[anfang:mitte], betrieb[mitte:ende]
    assert (_SEITE_BEGRENZT in seite_teil, _SEITE_OHNE in seite_teil) == (
        seite_begrenzt, not seite_begrenzt)
    assert (_BIBLIOTHEKEN_BEGRENZT in bibliotheken_teil,
            _BIBLIOTHEKEN_OHNE in bibliotheken_teil) == (
        bibliotheken_begrenzt, not bibliotheken_begrenzt)
    # Kein Satz zu einer Grenze anderswo, und keiner, der sich auf eine andere stützt.
    for satz in (_SEITE_BEGRENZT, _SEITE_OHNE, _BIBLIOTHEKEN_BEGRENZT, _BIBLIOTHEKEN_OHNE):
        assert betrieb.count(satz) <= 1, satz
    assert betrieb.count("begrenzt") == (not seite_begrenzt) + (not bibliotheken_begrenzt)
    for stuetze in ("Auch sie", "auch sie", "ebenfalls begrenzt", "ebenfalls nicht begrenzt",
                    "wie seite.log", "Anders als"):
        assert stuetze not in betrieb, stuetze
    assert ("Betriebsprotokoll: "
            + ("bis neuere Meldungen es ablösen" if seite_begrenzt else "ohne Grenze")
            + "; die Datei der Programmbibliotheken"
            + (", bis neuere Meldungen sie ablösen" if bibliotheken_begrenzt else " ohne Grenze")
            + "; die Datei des Webservers bis zum übernächsten Start der Seite.") \
        in abschnitte[8]
    # Keine 0, und die Zahlen einer Grenze nur, wo es sie gibt (die übrigen Werte ab Werk
    # nennen weder 250, 2, 8 noch 6 - die Fälle beide_ohne halten das).
    zahlen = _zahlen(_text(html))
    assert 0 not in zahlen
    assert {250, 2} & zahlen == ({250, 2} if seite_begrenzt else set())
    assert {8, 6} & zahlen == ({8, 6} if bibliotheken_begrenzt else set())


# --- Die Tafel: jede Frist aus dem Quelltext --------------------------------------------------

_EINHEIT = re.compile(r"_(SEKUNDEN|MINUTEN|STUNDEN|TAGE|WOCHEN)$", re.IGNORECASE)

# Die Untergrenze, damit ein kaputtes Muster nicht still nichts findet. Neue Fristen findet
# die Tafel selbst; sie gehören NICHT hierher.
_MINDESTENS_EINSTELLUNGEN = {"sitzung_leerlauf_tage", "sitzung_hoechstdauer_tage",
                             "codes_aufbewahren_tage", "bremse_fenster_sekunden",
                             "zwischenspeicher_sekunden"}
_MINDESTENS_KONSTANTEN = {"spielerseite.aufraeumen.BREMSE_TAKT_SEKUNDEN",
                          "spielerseite.aufraeumen.EIGEN_TAKT_SEKUNDEN"}


def _namen(ziel: ast.expr) -> list[str]:
    if isinstance(ziel, ast.Name):
        return [ziel.id]
    if isinstance(ziel, (ast.Tuple, ast.List)):
        return [name for teil in ziel.elts for name in _namen(teil)]
    return []


def _fristkonstanten(paket: Path = PAKET) -> list[tuple[str, str]]:
    """``(Modul, NAME)`` jeder Modulkonstante unter spielerseite/ (ohne die Proben), deren
    Name eine Zeiteinheit trägt - mit und ohne Typangabe, auch mehrfach und entpackt."""
    gefunden = []
    for pfad in sorted(paket.rglob("*.py")):
        teile = pfad.relative_to(paket).with_suffix("").parts
        if teile[0] == "tests":
            continue
        modul = ".".join(("spielerseite",) + tuple(t for t in teile if t != "__init__"))
        for knoten in ast.parse(pfad.read_text(encoding="utf-8")).body:
            if isinstance(knoten, ast.Assign):
                ziele = knoten.targets
            elif isinstance(knoten, ast.AnnAssign):
                ziele = [knoten.target]
            else:
                continue
            for ziel in ziele:
                for name in _namen(ziel):
                    if _EINHEIT.search(name):
                        gefunden.append((modul, name))
    return gefunden


def _fristeinstellungen() -> list[str]:
    return [name for name in Einstellungen.model_fields if _EINHEIT.search(name)]


def _verstellt(name: str) -> int:
    # 77 in der Einheit des Namens; Sekunden als 77 volle Minuten.
    return 77 * 60 if name.lower().endswith("_sekunden") else 77


def _pruefe_verstellt(name: str, vorher: str, nachher: str) -> None:
    assert nachher != vorher, name + " erreicht den Text nicht"
    assert 77 in _zahlen(nachher) and 77 not in _zahlen(vorher), name
    if name.lower().endswith(("_sekunden", "_minuten")):
        assert "77 Minuten" in nachher, name
    if name.lower().endswith("_tage"):
        assert "77 Tag" in nachher, name


def test_jede_frist_aus_dem_quelltext_steht_im_text(monkeypatch):
    konstanten = _fristkonstanten()
    einstellungen = _fristeinstellungen()
    assert {m + "." + n for m, n in konstanten} >= _MINDESTENS_KONSTANTEN
    assert set(einstellungen) >= _MINDESTENS_EINSTELLUNGEN

    vorher = _text(_seite())
    for name in einstellungen:
        assert Einstellungen.model_fields[name].annotation in (int, float), name
        _pruefe_verstellt(name, vorher, _text(_seite(**{name: _verstellt(name)})))
    for modulname, name in konstanten:
        modul = importlib.import_module(modulname)
        wert = getattr(modul, name)
        assert isinstance(wert, (int, float)) and not isinstance(wert, bool), name
        with monkeypatch.context() as m:
            m.setattr(modul, name, _verstellt(name))
            _pruefe_verstellt(modulname + "." + name, vorher, _text(_seite()))


def test_die_tafel_sieht_jede_gestalt_der_zuweisung(tmp_path):
    """Mit und ohne Typangabe, mehrfach, entpackt, groß und klein; nicht in einer Funktion
    und nicht in den Proben - gegen ein nachgebautes Paket gehalten."""
    paket = tmp_path / "paket"
    (paket / "tests").mkdir(parents=True)
    (paket / "unter").mkdir()
    zeilen = ["X_SEKUNDEN = 1", "Y_TAGE: int = 2", "ANZAHL = 3", "A_TAGE = B_TAGE = 4",
              "(C_MINUTEN, D_STUNDEN) = (5, 6)", "[E_WOCHEN] = [7]", "def f():",
              "    Z_TAGE = 8", ""]
    (paket / "a.py").write_text(chr(10).join(zeilen), encoding="utf-8")
    (paket / "unter" / "__init__.py").write_text("w_minuten = 9" + chr(10), encoding="utf-8")
    (paket / "tests" / "t.py").write_text("P_TAGE = 10" + chr(10), encoding="utf-8")
    assert sorted(_fristkonstanten(paket)) == [
        ("spielerseite.a", "A_TAGE"), ("spielerseite.a", "B_TAGE"),
        ("spielerseite.a", "C_MINUTEN"), ("spielerseite.a", "D_STUNDEN"),
        ("spielerseite.a", "E_WOCHEN"), ("spielerseite.a", "X_SEKUNDEN"),
        ("spielerseite.a", "Y_TAGE"), ("spielerseite.unter", "w_minuten")]


# --- Naht: was der Text sagt, und wo es eingestellt ist ---------------------------------------

def test_karte_steht_so_im_text_wie_die_doku_sie_einstellt():
    """Fund datenschutz/S1 und S4: Der Manager stellt BlueMap ein, der Text beschreibt es.

    Seit 01.12.2026 stellt der MANAGER BlueMap ein (app/services/bluemap_service.py) und
    nicht mehr eine Anleitung in der Doku. Die Naht haengt darum an seiner Tafel
    EINSTELLUNGEN, gelesen ueber den Syntaxbaum (ohne den Manager zu laden); was sie auf
    dem Server bewirkt, pruefen tests/test_bluemap_service.py.

    Dazu N-datenschutz-1 und -2: das berechtigte Interesse in Abschnitt 7, der Verweis
    darauf in Abschnitt 9 und die Speicherdauer der Kopfbilder in Abschnitt 8. Was BlueMap
    mit dem Kopfbild tut (ersetzen beim Beitritt, löschen nur ohne Skin von Mojang), ist an
    der Quelle von 5.29 nachgelesen (``PlayerSkinUpdater.updateSkin``): Nennt karte.yml
    eine andere Fassung, wird diese Probe rot, und der Satz ist neu zu prüfen.
    """
    quelle = (WURZEL / "app" / "services" / "bluemap_service.py").read_text(encoding="utf-8")
    tafeln = {}
    for knoten in ast.parse(quelle).body:
        if isinstance(knoten, ast.AnnAssign) and isinstance(knoten.target, ast.Name):
            tafeln[knoten.target.id] = knoten.value
    einstellungen = ast.literal_eval(tafeln["EINSTELLUNGEN"])
    assert einstellungen["plugin.conf"] == {"live-player-markers": "true",
                                            "hide-different-world": "true",
                                            "skin-download": "true"}
    assert einstellungen["webapp.conf"]["use-cookies"] == "false"
    assert einstellungen["webserver.conf"]["ip"] == '"127.0.0.1"'
    assert "file" in ast.literal_eval(tafeln["AUSKOMMENTIEREN"])["webserver.conf"]
    karte = (WURZEL / "deploy" / "bluemap" / "karte.yml").read_text(encoding="utf-8")
    assert re.search(r'^fassung: "5\.29"$', karte, re.M)
    doku = (WURZEL / "docs" / "reverse_proxy_setup.md").read_text(encoding="utf-8")
    for satz in ("`live-player-markers` bleibt `true`",
                 "### 6. Karte: BlueMap 5.29",
                 "Das Bild ist öffentlich abrufbar und bleibt liegen."):
        assert satz in doku, satz
    abschnitte = _abschnitte(_seite())
    karte = abschnitte[7]
    for satz in ("Positionen der gerade eingeloggten Spieler",
                 "sein Name, seine Minecraft-Kennung (UUID), seine Position und seine "
                 "Blickrichtung – nur für die Welten, zu denen es eine Karte gibt",
                 "Wer in einer anderen Welt oder nicht im Spiel ist, erscheint dort nicht.",
                 "ruft der Server beim Beitritt eines Spielers dessen Skin bei Mojang ab und "
                 "übermittelt dafür seine Minecraft-Kennung (UUID)",
                 "Das Kopfbild ist danach unter der UUID öffentlich abrufbar",
                 "Die Karte speichert nichts in Ihrem Browser.",
                 "Der Webserver der Karte schreibt kein Zugriffsprotokoll.",
                 "Rechtsgrundlage ist Art. 6 Abs. 1 lit. f DSGVO; das berechtigte Interesse "
                 "ist, dass Mitspieler sehen, wer gerade wo spielt, und einander am Kopfbild "
                 "erkennen."):
        assert satz in karte, satz
    assert "(Abschnitt 7, dort auch Rechtsgrundlage und berechtigtes Interesse)" \
        in abschnitte[9]
    for satz in ("Kopfbilder der Karte: ohne Frist.",
                 "BlueMap ersetzt ein Kopfbild bei einem späteren Beitritt des Spielers und "
                 "entfernt es von sich aus nur, wenn es dabei von Mojang keinen Skin bekommt.",
                 "Auf Wunsch löscht der Betreiber es (Abschnitt 11)."):
        assert satz in abschnitte[8], satz


def test_namensaufloesung_nennt_den_cname_der_doku():
    """Fund datenschutz/S6: Cloudflare UND No-IP; Abschnitt 9 verweist auf Abschnitt 4."""
    doku = (WURZEL / "docs" / "reverse_proxy_setup.md").read_text(encoding="utf-8")
    ziel = re.search(r"`\*\.mc` → \*\*CNAME\*\* → `([^`]+)`", doku)
    assert ziel and ziel.group(1).endswith(".ddns.net")
    abschnitte = _abschnitte(_seite())
    dns = abschnitte[4]
    assert dns.startswith("Namensauflösung (Cloudflare und No-IP)")
    assert "Cloudflare, Inc. (USA)" in dns and "No-IP (USA)" in dns
    assert ziel.group(1) in dns
    assert "läuft nicht über Cloudflare und nicht über No-IP" in dns
    assert "Beide sehen nur die Anfrage zur Namensauflösung" in dns
    empfaenger = abschnitte[9]
    # Seit dem Shop (Plan 12b.7) gibt es Empfänger: PayPal und der Mailanbieter.
    assert empfaenger.startswith("Empfänger und Drittländer Außer beim Shop und bei den Mails "
                                 "zu Ihrem Konto gibt die Seite keine Daten an Dritte weiter.")
    assert "Beteiligt sind sonst nur die Namensauflösung (Abschnitt 4) und, für die " \
        "Kopfbilder der Karte, Mojang" in empfaenger
    assert "Beim Shop kommen PayPal und der Mailanbieter des Betreibers hinzu (Abschnitt 14)." \
        in empfaenger
    assert "übermittelt der Server dorthin seine Minecraft-Kennung" in empfaenger
    assert "außer Cloudflare" not in empfaenger and "bei Cloudflare" not in empfaenger


STARTER = WURZEL / "scripts" / "spielerseite_starten.ps1"
_DREHEN = r"Move-Item -LiteralPath $log -Destination ($log -replace '\.log$', '.vorher.log') -Force"


def _befunde_starter(starter: str) -> list[str]:
    """Was am Starter den Sätzen über Zugriffsprotokolle und die Datei des Webservers
    widerspricht - leer, wenn alles passt.

    Die Datei des Webservers ist stderr. Auf jeder Stufe unter ERROR schriebe uvicorn dort
    Zeilen je Anfrage: auf INFO je WebSocket-Versuch mit Besucheradresse und Pfad (N-betrieb-2),
    auf WARNING je Anfrage, die sein Parser abweist (Fund R3-betrieb-1). Darum genau EINE
    Stufe, und die ist ``error`` - auch eine zweite Angabe dahinter (uvicorn nimmt die
    letzte) oder ``--log-level=...`` hebt sie auf; ebenso ``--access-log`` hinter
    ``--no-access-log``. Die Argumente liest ``hilfen.starter_argumente``; dessen Befunde
    stehen hier mit (Fund R4-dp-8): Eine Zeile, die die Liste hinter dem Block ändert (etwa
    mit ``+=`` oder an einem Element), ginge an der Prüfung des Blocks vorbei an uvicorn.
    Die Datei wird vor JEDEM Start beiseitegelegt, sonst gälte "bis zum übernächsten
    Start" nicht. Die übrigen Pflichtangaben der Argumentliste hält
    ``test_betrieb.test_starter_traegt_jede_pflichtangabe``.
    """
    argumente, gebrauch = starter_argumente(starter)
    befunde = ["Argumente des Starters: " + befund for befund in gebrauch]
    if "--no-access-log" not in argumente or "--access-log" in argumente:
        befunde.append("Zugriffsprotokoll nicht abgeschaltet")
    stufen = [argumente[i + 1] for i in range(len(argumente) - 1)
              if argumente[i] == "--log-level"]
    stufen += [a.split("=", 1)[1] for a in argumente if a.startswith("--log-level=")]
    if stufen != ["error"]:
        befunde.append("kein --log-level error")
    if not re.search(r'^\$fehlerLog\s*=\s*Join-Path \$protokollOrdner "uvicorn\.err\.log"$',
                     starter, re.M):
        befunde.append("stderr heißt nicht uvicorn.err.log")
    schleife = starter[starter.find("while ($true) {"):] if "while ($true) {" in starter else ""
    start = schleife.find("Start-Process ")
    drehen = re.search(r"foreach \(\$log in @\(([^)]*)\)\) \{", schleife)
    if not (drehen and "$fehlerLog" in drehen.group(1).split(", ")
            and 0 <= schleife.find(_DREHEN) < start):
        befunde.append("stderr wird nicht vor jedem Start beiseitegelegt")
    zeile = schleife[start:schleife.find(chr(10), start)] if start >= 0 else ""
    if "-RedirectStandardError $fehlerLog" not in zeile:
        befunde.append("stderr geht nicht in uvicorn.err.log")
    return befunde


def test_protokolle_wie_starter_caddyfile_und_seite_sie_fuehren():
    """Kein Zugriffsprotokoll bei uvicorn, Caddy und der Karte; seite.log und
    bibliotheken.log heißen so; die Datei des Webservers beginnt bei jedem Start neu, die
    vorige bleibt einen Start lang. Was start.log enthält, hält
    ``test_startprotokoll_wie_der_starter_es_schreibt``; dass bibliotheken.log eine eigene,
    begrenzte Datei ist, ``test_seite_log_und_bibliotheken_log_getrennt_begrenzt_sonst_stderr``.
    """
    assert _befunde_starter(STARTER.read_text(encoding="utf-8")) == []
    caddy = (WURZEL / "deploy" / "Caddyfile").read_text(encoding="utf-8")
    anweisungen = [z.split()[0] for z in caddy.splitlines()
                   if z.strip() and not z.strip().startswith("#")]
    assert len(anweisungen) >= 10 and "log" not in anweisungen
    assert main.PROTOKOLL_DATEI.name == "seite.log"
    assert main.BIBLIOTHEKEN_NAME == "bibliotheken.log"
    abschnitte = _abschnitte(_seite())
    betrieb = abschnitte[3]
    for satz in ("Weder die Seite noch der vorgeschaltete Webserver (Caddy) noch der "
                 "Webserver der Karte schreiben Protokolle über Seitenaufrufe.",
                 # Fund R3-dp-4: auch die INFO-Zeile der Einrichtung steht in seite.log.
                 "Meldungen der Seite selbst – etwa, dass die Datenbank nicht erreichbar war "
                 "oder ihre Tabellen angelegt wurden – schreibt sie in ihre Protokolldatei "
                 "seite.log",
                 "Seitenaufrufe stehen darin nicht, ebenso wenig IP-Adressen, Codes oder "
                 "Sitzungsschlüssel;",
                 # Ein Programmfehler: Methode, Schablone, Art und Stelle (sicherheit.py,
                 # Kopfzeilen; gemessen in test_sicherheit.py an einer echten Zeile).
                 "bei einem Programmfehler steht dort nur die Methode der Anfrage (etwa GET), "
                 "die allgemeine Form der betroffenen Unterseite – etwa /staedte/{nummer}",
                 ", nicht welche Stadt – und Art und Stelle des Fehlers im Programm.",
                 "Warnungen und Fehler der Programmbibliotheken, mit denen die Seite läuft – "
                 "etwa zu einem Formular, das nach seinem Ende noch Daten trägt –, stehen in "
                 "einer eigenen Datei bibliotheken.log",
                 # Fund R3-betrieb-1: Auf ERROR schreibt uvicorn keine Zeile mehr zu einer
                 # Anfrage, die er nicht versteht; je Anfrage bleibt nur der Abbruch.
                 "Fehler ihres Webservers (uvicorn) – etwa wenn eine Antwort der Seite mitten "
                 "im Senden abbricht – stehen in einer dritten Datei, ebenfalls ohne "
                 "Seitenaufrufe und IP-Adressen;",
                 # Fund R3-dp-1: Scheitert seite.log, hängt main.py auch für bibliotheken.log
                 # nichts an. Ohne Handler gehen nur Warnungen und Fehler nach stderr.
                 "dorthin gehen auch die Warnungen und Fehler der Seite, wenn sie seite.log "
                 "nicht öffnen kann, und die der Programmbibliotheken, wenn sich seite.log oder "
                 "bibliotheken.log nicht öffnen lässt.",
                 "Eine feste Größe hat diese Datei nicht; sie beginnt bei jedem Start der Seite "
                 "neu, die vorige hebt das Startprogramm bis zum nächsten Start auf."):
        assert satz in betrieb, satz
    # Die alten Zusagen: Bibliotheken in seite.log, zwei Dateien, jedes Ende in start.log,
    # nur Fehler und Warnungen in seite.log, Warnungen von uvicorn, eine Grenze von
    # bibliotheken.log, die sich auf seite.log stützt, die ganze Unterseite beim Fehler.
    for alt in ("der Seite und der Programmbibliotheken", "zweiten Datei",
                "wann die Seite startet und endet", "Fehler und Warnungen der Seite selbst",
                "Warnungen und Fehler ihres Webservers", "eine Anfrage, die er nicht versteht",
                "Auch sie ist in der Größe begrenzt", "welche Unterseite betroffen war",
                "die Meldungen der Seite, wenn sie seite.log nicht öffnen kann"):
        assert alt not in betrieb, alt
    # Abschnitt 8 wie Abschnitt 3 (Fund R3-dp-1): Was nach stderr geht, bleibt so lange wie
    # die Datei des Webservers.
    assert ("die Datei der Programmbibliotheken, bis neuere Meldungen sie ablösen; die Datei "
            "des Webservers bis zum übernächsten Start der Seite. Das gilt auch für die "
            "Meldungen, die dorthin gehen, wenn sich seite.log oder bibliotheken.log nicht "
            "öffnen lässt (Abschnitt 3).") in abschnitte[8]
    assert "die Datei der Programmbibliotheken, bis neuere Meldungen sie ablösen; die Datei " \
        "des Webservers bis zum übernächsten Start der Seite (Abschnitt 3)" not in abschnitte[8]
    # Das Beispiel der Schablone gibt es als Route.
    assert "/staedte/{nummer}" in {getattr(r, "path", None) for r in main.app.routes}


# Jede Zeile, die der Starter nach start.log schreibt - mit der Rolle, die der Satz in
# Abschnitt 3 ihr gibt. Eine neue Zeile macht die Probe rot: erst den Satz prüfen.
_STARTZEILEN = {
    "Start: $kommandozeile": "startet",
    "uvicorn endete mit Code": "endet",
    "uvicorn liess sich nicht starten": "laeuft nicht an",
    "ABBRUCH: Die Kommandozeile enthaelt app.main": "laeuft nicht an",
    "ABBRUCH: Das Konto $wer ist nicht eingeschraenkt genug": "laeuft nicht an",
}
# Was eine Zeile von start.log einsetzen darf: nichts davon stammt von einem Besucher.
_STARTANGABEN = {"kommandozeile", "prozess.ExitCode", "_.Exception.Message", "wer", "befunde"}
# Eine geschlossene Welt (Fund R4-dp-3): Nur Knoten dieser Arten dürfen in den Argumenten
# eines Aufrufs von Schreibe-Start stehen - ein Mitglied nur mit festem Namen und auf einer
# Variable (oder einem solchen Mitglied), also nicht statisch. Jeder andere Knoten des
# Parsers ist ein Befund, mit Art und Text. Die fünf Zeilen des Starters brauchen genau diese
# Arten.
_IM_AUFRUF = ["StringConstantExpressionAst", "ExpandableStringExpressionAst",
              "VariableExpressionAst", "MemberExpressionAst", "SubExpressionAst",
              "ParenExpressionAst", "StatementBlockAst", "PipelineAst", "CommandExpressionAst",
              "BinaryExpressionAst"]
# Ebenso die Operatoren (Fund R8G-dp-1): Ein BinaryExpressionAst ist nach seiner Art erlaubt,
# sein Operator nur aus dieser Liste - in den Argumenten eines Aufrufs von Schreibe-Start und
# im Rumpf außerhalb der Bedingungen der if (deren ganzer Text ist gehalten). Jeder andere ist
# ein Befund mit Operator und Text, etwa -f oder -as mit einem Typnamen als Zeichenkette: Das
# macht beim Lauf aus einem festen Pfad ein Zertifikat aus der Datei, und start.log bekommt
# dessen Inhalt samt Zeilenumbrüchen (gemessen unter Windows PowerShell 5.1). Im Rumpf gilt
# dasselbe für den Operator jeder Zuweisung, AssignmentStatementAst (Fund R9G-dp-1): Erlaubt
# ist dort nur das einfache Gleichheitszeichen; etwa *= vervielfacht die Zeile (gemessen). In
# den Argumenten eines Aufrufs ist eine Zuweisung schon nach ihrer Art ein fremder Knoten. Der
# Operator heißt wie sein Token beim Parser (Plus für +, Equals für =). Die fünf Zeilen und
# der Rumpf brauchen genau diese.
_OPERATOREN_IM_AUFRUF = {"Join", "Plus"}
_OPERATOREN_IM_RUMPF = {"Equals", "Plus"}
# Der Rumpf von Schreibe-Start, ebenso geschlossen (Fund R4-dp-4): die Knotenarten und
# Variablen, die er heute hat; seine Befehle und Mitglieder mit ihrem ganzen Text, wie er
# heute dasteht (Fund R5G-dp-1: nach dem Namen allein ging ein Move-Item auf start.log
# durch), jeder Befehl höchstens einmal; genau EIN Schreiben nach start.log, das aus
# _RUMPF_SCHREIBEN; und die Bedingung jedes if mit ihrem ganzen Text, genau die aus
# _RUMPF_BEDINGUNGEN - darin die Grenze, ab der start.log beiseitegelegt wird (der
# Kopfkommentar des Starters nennt sie). Ein neuer Text macht die Probe rot, auch einer, der
# sich nur in Leerraum oder Groß/Klein unterscheidet, und ein Befehl mit einem Modulnamen
# davor (sein Text ist ein anderer): erst den Satz prüfen.
_IM_RUMPF = ["AssignmentStatementAst", "BinaryExpressionAst", "CatchClauseAst", "CommandAst",
             "CommandExpressionAst", "CommandParameterAst", "ConstantExpressionAst",
             "IfStatementAst", "MemberExpressionAst", "NamedBlockAst", "ParameterAst",
             "ParenExpressionAst", "PipelineAst", "ScriptBlockAst", "StatementBlockAst",
             "StringConstantExpressionAst", "TryStatementAst", "TypeConstraintAst",
             "VariableExpressionAst"]
_RUMPF_VARIABLEN = {"text", "zeile", "startProtokoll"}
_RUMPF_SCHREIBEN = "Add-Content -LiteralPath $startProtokoll -Value $zeile -Encoding UTF8"
_RUMPF_BEFEHLE = (
    'Get-Date -Format "yyyy-MM-dd HH:mm:ss"',
    "Write-Host $zeile",
    "Test-Path -LiteralPath $startProtokoll",
    "Get-Item -LiteralPath $startProtokoll",
    'Move-Item -LiteralPath $startProtokoll -Destination ($startProtokoll + ".vorher") -Force',
    _RUMPF_SCHREIBEN,
)
_RUMPF_MITGLIEDER = ("(Get-Item -LiteralPath $startProtokoll).Length",)
_RUMPF_BEDINGUNGEN = ("(Test-Path -LiteralPath $startProtokoll) -and "
                      "(Get-Item -LiteralPath $startProtokoll).Length -gt 1MB",)
# Die Parameterliste von Schreibe-Start, ebenso geschlossen: der Text jedes ParameterAst in
# der Klammer hinter dem Namen, wie er heute dasteht, in dieser Reihenfolge. Ein Typ oder eine
# Vorgabe bringt sonst eine Quelle hinein (Docstring von _befunde_rumpf). Ein param-Block im
# Rumpf ist ein ParamBlockAst, also ein fremder Knoten; beides zugleich ist ein Syntaxfehler
# (gemessen: OnlyOneParameterListAllowed).
_RUMPF_PARAMETER = ("[string]$text",)
# Die erste Anweisung des end-Blocks mit ihrem ganzen Text, wie sie heute dasteht (Fund
# R10G-dp-1; warum, Docstring von _befunde_rumpf).
_RUMPF_ZUWEISUNG = '$zeile = (Get-Date -Format "yyyy-MM-dd HH:mm:ss") + "  " + $text'

# Liest jede Abschrift mit dem Parser von Windows PowerShell (Fund R3-dp-3: eine Textsuche
# sah den Aufruf ohne Leerzeichen, die geschweifte Variable, die Folgezeile nach -f und die
# einfache Anfuehrung nicht). Je Datei:
# - je Befehl namens Schreibe-Start (Gross/Klein egal, auch hinter einem Aufrufoperator): der
#   Text seiner Argumente, sein Aufrufoperator (InvocationOperator des CommandAst, gemessen:
#   Unknown ohne, Dot fuer den Punkt, Ampersand fuer &; Fund R11G-dp-1, R11G-dp-2), die
#   eingesetzten Variablen (mit Mitgliedern, Bereich und Laufwerk, wie
#   PowerShell sie schreibt), die Arten seiner Knoten, jeder aeusserste Knoten einer Art
#   ausserhalb von _IM_AUFRUF, Operator und Text jedes BinaryExpressionAst (Fund R8G-dp-1)
#   und jede Zeichenkette, deren Wert einen Zeilenumbruch traegt (Fund R4-dp-5; der Wert,
#   also auch ein Umbruch aus einer Escape-Folge). Mit einem Modulnamen davor ist es kein
#   solcher Befehl, auch in der Schleife nicht: So erreicht ein Aufruf die Funktion des
#   Starters nicht (gemessen unter Windows PowerShell 5.1: CommandNotFoundException) und
#   schreibt keine Zeile;
# - je Definition einer Funktion Schreibe-Start (auch mit Bereich davor, Fund R4-dp-7): den
#   Text jedes ParameterAst ihrer Parameterliste, ihre Variablen, den Text jedes Befehls,
#   jedes Mitglieds (Fund R5G-dp-1) und der Bedingung jedes if, Knotenarten, die aeussersten
#   Knoten ausserhalb von _IM_RUMPF (ein Mitglied dort nur mit einem Text aus
#   _RUMPF_MITGLIEDER), Operator und Text jedes BinaryExpressionAst und jedes
#   AssignmentStatementAst (Fund R9G-dp-1), der nicht in der Bedingung eines if liegt, die
#   Zeilenumbrueche, den Text der ersten Anweisung ihres end-Blocks (Fund R10G-dp-1,
#   Erste-Anweisung) und die Namen der anderen Bloecke mit Anweisungen (Fund R11G-dp-1,
#   R11G-dp-2, Bloecke-MitAnweisungen);
# - die Pfadvariable ausserhalb dieser Funktionen ausser ihrer Zuweisung, und die
#   Zeichenketten mit dem Dateinamen, in jeder Anfuehrung;
# - wie oft ein Befehl namens Start-Process (Gross/Klein egal, auch mit einem Modulnamen
#   davor, Fund R6G-dp-1) in der Datei steht;
# - je Endlosschleife die Aufrufe von Schreibe-Start, die eine Anweisung direkt in ihrem
#   Rumpf sind (Fund R4-dp-6), und ihr Start-Process (ebenso mit Modulnamen): ob es wartet
#   (-Wait ohne Wert oder mit $true, Fund R4-dp-2), an welcher Anweisung des Rumpfs es steht,
#   die Art jedes Knotens auf dem Weg dorthin, der weder Pipeline noch Zuweisung noch try oder
#   dessen Rumpf-Block ist (Fund R5G-dp-2), und welcher Aufruf im selben Block gleich danach
#   steht.
# Nicht sieht die Tafel Umleitungen, die erst beim Lauf aufgeloest werden, etwa: einen Alias
# auf die Funktion oder auf Start-Process, das Laufwerk function:, Get-Variable, Get-Command
# mit Platzhalter, einen zusammengesetzten Dateinamen, ein eingebundenes anderes Skript (Fund
# R4-dp-7); ebenso keinen Start von uvicorn ohne Start-Process, etwa ueber & oder .NET.
_STARTLOG_AST = r"""
using namespace System.Management.Automation.Language
param([string]$Liste, [string]$Ausgabe)
$ErrorActionPreference = "Stop"

function Ist-SchreibeStart([string]$name) {
    return ($name -replace '^(?:global|script|local|private):', '') -eq "Schreibe-Start"
}

# Der Name eines Befehls ohne Modulnamen davor (Fund R6G-dp-1): alles bis zum letzten
# Backslash faellt weg. Ein Befehl ohne festen Namen (etwa & $variable) heisst "".
function Name-OhneModul($befehl) {
    $name = [string]$befehl.GetCommandName()
    return $name.Substring($name.LastIndexOf([char]92) + 1)
}

function Liegt-InSchreibeStart($knoten) {
    $oben = $knoten.Parent
    while ($null -ne $oben) {
        if ($oben -is [FunctionDefinitionAst] -and (Ist-SchreibeStart $oben.Name)) { return $true }
        $oben = $oben.Parent
    }
    return $false
}

# Ist der Knoten von einer zugelassenen Art? Die Art genau, nicht abgeleitet: Ein
# Methodenaufruf ist in .NET auch ein Mitglied. Ein Mitglied im Aufruf ($mitglieder ist
# $null) nur mit festem Namen auf einer Variable oder einem solchen Mitglied; im Rumpf nur
# mit einem Text aus $mitglieder, Gross/Klein genau (Fund R5G-dp-1: Name UND Ausdruck davor).
# Ein statisches Mitglied steht auf einem Typ (TypeExpressionAst); das schliesst im Aufruf
# die Regel "auf einer Variable" aus, im Rumpf die Liste der Texte - eine eigene Frage danach
# liesse sich nicht pruefen.
function Ist-Erlaubt($k, [string[]]$typen, $mitglieder) {
    $typ = $k.GetType().Name
    if ($typen -notcontains $typ) { return $false }
    if ($typ -ne "MemberExpressionAst") { return $true }
    if ($null -ne $mitglieder) { return $mitglieder -ccontains $k.Extent.Text }
    if ($k.Member.GetType().Name -ne "StringConstantExpressionAst") { return $false }
    return @("VariableExpressionAst", "MemberExpressionAst") -contains $k.Expression.GetType().Name
}

# Die aeussersten Knoten unter $wurzel (ohne sie selbst), die nicht zugelassen sind: "Art Text".
function Fremde-Knoten($wurzel, [string[]]$typen, $mitglieder) {
    foreach ($k in @($wurzel.FindAll({ param($x) $true }, $true))) {
        if ([object]::ReferenceEquals($k, $wurzel) -or (Ist-Erlaubt $k $typen $mitglieder)) { continue }
        $innen = $false
        $oben = $k.Parent
        while ($null -ne $oben -and -not [object]::ReferenceEquals($oben, $wurzel)) {
            if (-not (Ist-Erlaubt $oben $typen $mitglieder)) { $innen = $true }
            $oben = $oben.Parent
        }
        if (-not $innen) { $k.GetType().Name + " " + $k.Extent.Text }
    }
}

# Jeder Knoten unter $wurzel, dessen Art genau in $arten steht (BinaryExpressionAst, im Rumpf
# auch AssignmentStatementAst) und der weder einer der Knoten aus $ausser ist noch in einem
# davon liegt: "Operator Text", der Operator mit dem Namen seines Tokens (etwa Plus, Equals).
function Operatoren-Unter($wurzel, $ausser, [string[]]$arten) {
    foreach ($k in @($wurzel.FindAll({ param($x) $true }, $true))) {
        if ($arten -notcontains $k.GetType().Name) { continue }
        $drin = $false
        $oben = $k
        while ($null -ne $oben) {
            foreach ($a in @($ausser)) { if ([object]::ReferenceEquals($oben, $a)) { $drin = $true } }
            $oben = $oben.Parent
        }
        if (-not $drin) { [string]$k.Operator + " " + $k.Extent.Text }
    }
}

function Arten-Unter($wurzel) {
    $wurzel.FindAll({ param($x) $true }, $true) |
        Where-Object { -not [object]::ReferenceEquals($_, $wurzel) } |
        ForEach-Object { $_.GetType().Name } | Sort-Object -Unique
}

# Die erste Anweisung eines Rumpfs: die erste seines end-Blocks (ohne Namen oder benannt);
# ohne end-Block oder ohne Anweisung darin $null. Die anderen Bloecke zaehlen hier nicht,
# Bloecke-MitAnweisungen nennt sie.
function Erste-Anweisung($rumpf) {
    if ($null -ne $rumpf.EndBlock -and @($rumpf.EndBlock.Statements).Count -gt 0) {
        return $rumpf.EndBlock.Statements[0].Extent.Text
    }
    return $null
}

# Die Namen der Bloecke eines Rumpfs ausser end, deren NamedBlockAst Anweisungen hat
# (Statements; ein trap steht in Traps): dynamicparam, begin, process.
function Bloecke-MitAnweisungen($rumpf) {
    if ($null -ne $rumpf.DynamicParamBlock -and @($rumpf.DynamicParamBlock.Statements).Count -gt 0) {
        "dynamicparam"
    }
    if ($null -ne $rumpf.BeginBlock -and @($rumpf.BeginBlock.Statements).Count -gt 0) { "begin" }
    if ($null -ne $rumpf.ProcessBlock -and @($rumpf.ProcessBlock.Statements).Count -gt 0) {
        "process"
    }
}

function Umbrueche-In($wurzel) {
    $wurzel.FindAll({ param($x)
        ($x -is [StringConstantExpressionAst] -or $x -is [ExpandableStringExpressionAst]) -and
        $x.Value -match '[\r\n]' }, $true) | ForEach-Object { $_.Extent.Text }
}

function Name-DerAngabe($variable) {
    $name = $variable.VariablePath.UserPath
    $knoten = $variable
    while ($knoten.Parent -is [MemberExpressionAst] -and
           [object]::ReferenceEquals($knoten.Parent.Expression, $knoten) -and
           $knoten.Parent.Member -is [StringConstantExpressionAst]) {
        $knoten = $knoten.Parent
        $name = $name + "." + $knoten.Member.Value
    }
    return $name
}

$eingabe = Get-Content -LiteralPath $Liste -Raw -Encoding UTF8 | ConvertFrom-Json
$imAufruf = [string[]]@($eingabe.im_aufruf)
$imRumpf = [string[]]@($eingabe.im_rumpf)
$rumpfMitglieder = [string[]]@($eingabe.rumpf_mitglieder)
# Die Knotenarten, deren Operator gelesen wird: im Aufruf BinaryExpressionAst, im Rumpf dazu
# AssignmentStatementAst (Fund R9G-dp-1).
$aufrufOperatoren = [string[]]@("BinaryExpressionAst")
$rumpfOperatoren = [string[]]@("BinaryExpressionAst", "AssignmentStatementAst")
$aus = [ordered]@{}
foreach ($fall in $eingabe.dateien.PSObject.Properties) {
    $tok = $null; $err = $null
    $ast = [Parser]::ParseFile($fall.Value, [ref]$tok, [ref]$err)
    $befehle = @($ast.FindAll({ param($k) $k -is [CommandAst] }, $true))
    $aufrufe = New-Object System.Collections.Generic.List[object]
    foreach ($b in @($befehle | Where-Object { $_.GetCommandName() -eq "Schreibe-Start" })) {
        $argumente = @($b.CommandElements | Select-Object -Skip 1 |
            ForEach-Object { $_.Extent.Text })
        $angaben = @($b.FindAll({ param($k) $k -is [VariableExpressionAst] }, $true) |
            ForEach-Object { Name-DerAngabe $_ })
        $aufrufe.Add([ordered]@{ text = ($argumente -join " "); anfang = $b.Extent.StartOffset
                                 operator = [string]$b.InvocationOperator
                                 angaben = $angaben; arten = @(Arten-Unter $b)
                                 fremd = @(Fremde-Knoten $b $imAufruf $null)
                                 operatoren = @(Operatoren-Unter $b @() $aufrufOperatoren)
                                 umbrueche = @(Umbrueche-In $b) })
    }
    $funktionen = New-Object System.Collections.Generic.List[object]
    foreach ($d in @($ast.FindAll({ param($k) $k -is [FunctionDefinitionAst] }, $true) |
                     Where-Object { Ist-SchreibeStart $_.Name })) {
        $bedingungen = @($d.FindAll({ param($k) $k -is [IfStatementAst] }, $true) |
            ForEach-Object { $_.Clauses } | ForEach-Object { $_.Item1 })
        $funktionen.Add([ordered]@{
            parameter = @(@($d.Parameters) | Where-Object { $null -ne $_ } |
                ForEach-Object { $_.Extent.Text })
            variablen = @($d.FindAll({ param($k) $k -is [VariableExpressionAst] }, $true) |
                ForEach-Object { $_.VariablePath.UserPath })
            befehle = @($d.FindAll({ param($k) $k -is [CommandAst] }, $true) |
                ForEach-Object { $_.Extent.Text })
            mitglieder = @($d.FindAll({ param($k) $k.GetType().Name -eq "MemberExpressionAst" }, $true) |
                ForEach-Object { $_.Extent.Text })
            bedingungen = @($bedingungen | ForEach-Object { $_.Extent.Text })
            arten = @(Arten-Unter $d)
            fremd = @(Fremde-Knoten $d $imRumpf $rumpfMitglieder)
            operatoren = @(Operatoren-Unter $d $bedingungen $rumpfOperatoren)
            umbrueche = @(Umbrueche-In $d)
            erste = (Erste-Anweisung $d.Body)
            bloecke = @(Bloecke-MitAnweisungen $d.Body) })
    }
    $anderswo = @($ast.FindAll({ param($k) $k -is [VariableExpressionAst] }, $true) |
        Where-Object {
            $ohneBereich = ($_.VariablePath.UserPath -replace '^(?:script|global|local|private|variable):', '')
            -not $_.VariablePath.IsDriveQualified -and $ohneBereich -eq "startProtokoll" -and
            -not (Liegt-InSchreibeStart $_) -and
            -not ($_.Parent -is [AssignmentStatementAst] -and
                  [object]::ReferenceEquals($_.Parent.Left, $_)) } |
        ForEach-Object { $_.Parent.Extent.Text })
    $namen = @($ast.FindAll({ param($k)
        ($k -is [StringConstantExpressionAst] -or $k -is [ExpandableStringExpressionAst]) -and
        $k.Value -match 'start\.log' }, $true) | ForEach-Object { $_.Extent.Text })
    $schleifen = New-Object System.Collections.Generic.List[object]
    $endlos = @($ast.FindAll({ param($k)
        $k -is [WhileStatementAst] -and $k.Condition.Extent.Text -eq '$true' }, $true))
    foreach ($w in $endlos) {
        $anweisungen = @($w.Body.Statements)
        $direkt = New-Object System.Collections.Generic.List[object]
        for ($j = 0; $j -lt $anweisungen.Count; $j++) {
            $s = $anweisungen[$j]
            if ($s -is [PipelineAst] -and $s.PipelineElements.Count -eq 1 -and
                $s.PipelineElements[0] -is [CommandAst] -and
                $s.PipelineElements[0].GetCommandName() -eq "Schreibe-Start") {
                $direkt.Add([ordered]@{ anfang = $s.PipelineElements[0].Extent.StartOffset
                                        stelle = $j })
            }
        }
        $prozesse = New-Object System.Collections.Generic.List[object]
        foreach ($p in @($w.Body.FindAll({ param($k) $k -is [CommandAst] }, $true) |
                         Where-Object { (Name-OhneModul $_) -eq "Start-Process" })) {
            # -Wait:$false ist ein ausgeschalteter Schalter: Start-Process kehrt sofort zurueck.
            $wait = @($p.CommandElements | Where-Object {
                $_ -is [CommandParameterAst] -and $_.ParameterName -eq "Wait" })
            $wartet = $wait.Count -eq 1 -and
                ($null -eq $wait[0].Argument -or $wait[0].Argument.Extent.Text -eq '$true')
            # Auf dem Weg hinauf zum Rumpf der Schleife: jede Art ausser Pipeline, Zuweisung,
            # try und dem Rumpf-Block von try (nicht catch, nicht finally), Fund R5G-dp-2.
            $weg = New-Object System.Collections.Generic.List[string]
            $oben = $p
            while ($null -ne $oben.Parent -and -not [object]::ReferenceEquals($oben.Parent, $w.Body)) {
                $oben = $oben.Parent
                $art = $oben.GetType().Name
                $tryRumpf = $art -eq "StatementBlockAst" -and
                    $oben.Parent.GetType().Name -eq "TryStatementAst" -and
                    [object]::ReferenceEquals($oben.Parent.Body, $oben)
                $erlaubt = @("PipelineAst", "AssignmentStatementAst", "TryStatementAst") -contains $art
                if (-not ($tryRumpf -or $erlaubt)) { $weg.Add($art) }
            }
            $stelle = -1
            for ($j = 0; $j -lt $anweisungen.Count; $j++) {
                if ([object]::ReferenceEquals($anweisungen[$j], $oben)) { $stelle = $j }
            }
            $anweisung = $p
            while ($null -ne $anweisung.Parent -and
                   -not ($anweisung.Parent -is [StatementBlockAst])) {
                $anweisung = $anweisung.Parent
            }
            $danach = -1
            if ($null -ne $anweisung.Parent) {
                # Nicht $liste: PowerShell unterscheidet Gross und Klein nicht, und der
                # Parameter $Liste ist ein [string].
                $geschwister = @($anweisung.Parent.Statements)
                $i = -1
                for ($j = 0; $j -lt $geschwister.Count; $j++) {
                    if ([object]::ReferenceEquals($geschwister[$j], $anweisung)) { $i = $j }
                }
                if ($i -ge 0 -and $i + 1 -lt $geschwister.Count) {
                    $folge = $geschwister[$i + 1]
                    if ($folge -is [PipelineAst] -and $folge.PipelineElements.Count -eq 1 -and
                        $folge.PipelineElements[0] -is [CommandAst] -and
                        $folge.PipelineElements[0].GetCommandName() -eq "Schreibe-Start") {
                        $danach = $folge.PipelineElements[0].Extent.StartOffset
                    }
                }
            }
            $prozesse.Add([ordered]@{ anfang = $p.Extent.StartOffset; wartet = $wartet
                                      danach = $danach; stelle = $stelle; weg = @($weg.ToArray()) })
        }
        $schleifen.Add([ordered]@{ prozesse = @($prozesse.ToArray()); direkt = @($direkt.ToArray()) })
    }
    $aus[$fall.Name] = [ordered]@{
        fehler = @($err).Count; aufrufe = @($aufrufe.ToArray())
        funktionen = @($funktionen.ToArray()); anderswo = $anderswo
        namen = $namen; schleifen = @($schleifen.ToArray())
        start_process = @($befehle | Where-Object { (Name-OhneModul $_) -eq "Start-Process" }).Count
    }
}
($aus | ConvertTo-Json -Depth 8) | Set-Content -LiteralPath $Ausgabe -Encoding UTF8
"""


def _lies_starter(texte: dict[str, str], ordner: Path) -> dict[str, dict]:
    """Jeden Text als Starter mit dem Parser lesen - alle in EINEM Aufruf von PowerShell."""
    ordner.mkdir(parents=True, exist_ok=True)
    liste = {}
    for name, text in texte.items():
        datei = ordner / (name + ".ps1")
        datei.write_text(text, encoding="utf-8", newline=chr(10))
        liste[name] = str(datei)
    (ordner / "liste.json").write_text(json.dumps({"dateien": liste, "im_aufruf": _IM_AUFRUF,
                                                   "im_rumpf": _IM_RUMPF,
                                                   "rumpf_mitglieder": _RUMPF_MITGLIEDER}),
                                       encoding="utf-8")
    treiber = ordner / "startlog_ast.ps1"
    treiber.write_text(_STARTLOG_AST, encoding="utf-8", newline=chr(10))
    aus = ordner / "ausgabe.json"
    lauf = subprocess.run(
        [_powershell(), "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass",
         "-File", str(treiber), "-Liste", str(ordner / "liste.json"), "-Ausgabe", str(aus)],
        capture_output=True, text=True, timeout=180)
    assert lauf.returncode == 0, lauf.stdout + lauf.stderr
    gelesen = json.loads(aus.read_text(encoding="utf-8-sig"))
    # Jeder Text ist gelesen, keiner still ausgefallen.
    assert list(gelesen) == list(texte)
    return gelesen


def _zeile_von(text: str) -> str:
    """Welche Zeile aus _STARTZEILEN ein Aufruf mit diesen Argumenten schreibt - "?" für
    keine oder mehrere."""
    rumpf = text.lstrip("( \t\r\n")
    rumpf = rumpf[1:] if rumpf[:1] in ("\"", "'") else rumpf
    treffer = [anfang for anfang in _STARTZEILEN if rumpf.startswith(anfang)]
    return treffer[0] if len(treffer) == 1 else "?"


_UMBRUCH = "Zeilenumbruch in einer Zeile von start.log: "
_RUMPF = "Rumpf von Schreibe-Start: "


def _fremde_operatoren(gelesen: dict, erlaubt: set[str]) -> list[str]:
    """Jedes "Operator Text" eines Aufrufs oder einer Definition (gelesen von
    ``_lies_starter``), dessen Operator nicht in ``erlaubt`` steht."""
    return [o for o in gelesen["operatoren"] if o.split(" ", 1)[0] not in erlaubt]


def _befunde_rumpf(funktion: dict) -> list[str]:
    """Was eine Definition von Schreibe-Start anders hat als der Rumpf heute (Fund R4-dp-4,
    R5G-dp-1, R8G-dp-1, R9G-dp-1, R10G-dp-1, R11G-dp-1, R11G-dp-2) - leer, wenn der Text
    jedes ParameterAst ihrer Parameterliste genau ``_RUMPF_PARAMETER`` ist, kein Block außer
    ihrem end-Block Anweisungen hat, der Text der ersten Anweisung dieses end-Blocks genau
    ``_RUMPF_ZUWEISUNG`` ist, sie nur die Variablen des heutigen Rumpfs nennt, nur Befehle
    mit dem Text aus ``_RUMPF_BEFEHLE`` (jeden höchstens einmal, ``_RUMPF_SCHREIBEN`` genau
    einmal) und nur Knoten der Arten aus ``_IM_RUMPF`` (ein param-Block ist ein ParamBlockAst,
    also keiner davon), ein Mitglied nur mit dem Text aus ``_RUMPF_MITGLIEDER``, außerhalb der
    Bedingungen als Operator jedes BinaryExpressionAst und jedes AssignmentStatementAst nur
    einen aus ``_OPERATOREN_IM_RUMPF``, als Bedingungen von ``if`` genau die aus
    ``_RUMPF_BEDINGUNGEN`` (darin die Grenze ``1MB``, ab der start.log beiseitegelegt wird),
    und wenn kein Wert einer Zeichenkette einen Zeilenumbruch trägt.

    Die Parameterliste mit ihrem ganzen Text, weil ein Typ oder eine Vorgabe dort eine Quelle
    hineinbringt: etwa ein zweiter Parameter ``$zeile`` vom Typ X509Certificate2 mit einem
    festen Pfad als Vorgabe, die Zuweisung an ``$zeile`` gestrichen - start.log bekommt dann
    den Inhalt der Datei, 18 Zeilen (gemessen unter Windows PowerShell 5.1).

    Alle Anweisungen im end-Block, ohne Namen wie heute oder benannt (Fund R11G-dp-1,
    R11G-dp-2): Ein dynamicparam-, begin- oder process-Block mit Anweisungen ist ein Befund
    mit seinem Namen. Ob ein solcher Block vor dem end-Block läuft, hängt am Aufruf: Der
    dynamicparam-Block läuft in dieser Funktion nicht, der process-Block nicht bei leerer
    Pipeline. Mit einem Punkt vor dem Aufruf liest der end-Block ``$zeile`` dann aus dem
    Bereich des Aufrufers (gemessen unter Windows PowerShell 5.1: mit der Zuweisung allein in
    einem dieser beiden Blöcke bekommt start.log den Inhalt einer Datei von der Skriptebene).
    Was grün bleibt und was zur roten Seite irrt, steht an der Prüfung.

    Die erste Anweisung des end-Blocks mit ihrem ganzen Text, auch im Leerraum (Fund
    R10G-dp-1). Sonst liest der Rumpf ``$zeile`` aus dem Bereich des Aufrufers - wenn die
    Zuweisung fehlt oder hinter dem ``try`` steht oder ihr Ausdruck ``$zeile`` liest: Mit
    ``$zeile`` aus einer Datei auf Skriptebene bekommt start.log deren Inhalt (gemessen unter
    Windows PowerShell 5.1). Ohne end-Block oder ohne Anweisung darin gibt es keine erste.

    Nicht hält sie, wie die übrigen Teile angeordnet sind und welche festen Werte sie außerhalb
    von Parameterliste, erster Anweisung, Befehl, Mitglied und Bedingung tragen: etwa ob
    ``Move-Item`` im Block des ``if`` steht oder davor, oder einen festen Pfad, den eine
    spätere Zuweisung ``$startProtokoll`` gibt. Das reicht: Vor der ersten Anweisung des
    end-Blocks läuft keine andere (die übrigen Blöcke haben keine), danach hat ``$zeile`` den
    Wert aus ``Get-Date`` und ``$text``, und jedes spätere Lesen im end-Block trifft ihn
    (gemessen: mit ``$zeile`` auf Skriptebene schreibt der umgeordnete Rest nur die eine
    Zeile). Und keines der übrigen Teile bringt eine Quelle außer den erlaubten Variablen und
    Befehlen hinein: Ohne Umwandlung im Ausdruck (ein Typ davor ist ein fremder Knoten) und
    mit nur den Operatoren aus ``_OPERATOREN_IM_RUMPF`` bleibt ein fester Wert der Text, der
    dasteht."""
    befunde = []
    if funktion["parameter"] != list(_RUMPF_PARAMETER):
        befunde.append(_RUMPF + "andere Parameter: " + (", ".join(funktion["parameter"])
                                                         or "keine"))
    # Alle Anweisungen im end-Block, die erste davon die Zuweisung (Docstring). Grün bleiben,
    # gemessen harmlos (mit $zeile auf Skriptebene schreibt der Rumpf je Aufruf die eine
    # Zeile, nicht deren Wert - an jeder Art Aufrufstelle des Starters, ohne Aufrufoperator,
    # mit und ohne Pipeline davor, auch einer leeren): ein ausdrücklicher end-Block mit
    # demselben Inhalt, davor ein leerer begin-, process- oder dynamicparam-Block. Ein Befund
    # ist jeder dieser drei Blöcke mit Anweisungen, auch wo er gemessen harmlos wäre (etwa die
    # Zuweisung allein im begin-Block, der auch bei leerer Pipeline läuft), ein filter statt
    # function (der Parser legt den Rumpf dann in den process-Block, ein end-Block fehlt) und
    # ein end-Block ohne Anweisung (etwa der ganze Rumpf in process), obwohl der Rumpf dann
    # beim Aufruf ohne Pipeline gemessen dieselbe Zeile schreibt - das irrt zur roten Seite.
    # Nicht gezählt wird ein trap in einem dieser Blöcke (er steht in Traps, nicht in
    # Statements, gemessen): Er ist schon nach seiner Art ein fremder Knoten.
    bloecke = funktion["bloecke"]
    if bloecke:
        befunde.append(_RUMPF + "Anweisungen außerhalb des end-Blocks: " + ", ".join(bloecke))
    if funktion["erste"] != _RUMPF_ZUWEISUNG:
        befunde.append(_RUMPF + "erste Anweisung ist nicht die Zuweisung an $zeile: "
                       + (funktion["erste"] or "keine"))
    fremd = sorted(set(funktion["variablen"]) - _RUMPF_VARIABLEN)
    if fremd:
        befunde.append(_RUMPF + "fremde Variable " + ", ".join(fremd))
    befehle = funktion["befehle"]
    fremd = [b for b in befehle if b not in _RUMPF_BEFEHLE]
    if fremd:
        befunde.append(_RUMPF + "fremder Befehl " + ", ".join(fremd))
    mehrfach = sorted({b for b in befehle if b in _RUMPF_BEFEHLE and befehle.count(b) > 1})
    if mehrfach:
        befunde.append(_RUMPF + "Befehl mehrfach " + ", ".join(mehrfach))
    if funktion["fremd"]:
        befunde.append(_RUMPF + "fremder Knoten " + ", ".join(funktion["fremd"]))
    fremd = _fremde_operatoren(funktion, _OPERATOREN_IM_RUMPF)
    if fremd:
        befunde.append(_RUMPF + "fremder Operator " + ", ".join(fremd))
    if funktion["umbrueche"]:
        befunde.append(_RUMPF + "Zeilenumbruch " + ", ".join(funktion["umbrueche"]))
    if funktion["bedingungen"] != list(_RUMPF_BEDINGUNGEN):
        befunde.append(_RUMPF + "andere Bedingungen: "
                       + (" | ".join(funktion["bedingungen"]) or "keine"))
    # Höchstens einmal hält "mehrfach"; hier nur, dass es dasteht.
    if _RUMPF_SCHREIBEN not in befehle:
        befunde.append(_RUMPF + "schreibt $zeile nicht nach $startProtokoll")
    return befunde


def _befunde_startlog(gelesen: dict) -> list[str]:
    """Was am Starter (gelesen von ``_lies_starter``) dem Satz über start.log widerspricht -
    leer, wenn alles passt.

    Der Satz: wann das Startprogramm die Seite startet, wann sie endet, während es selbst
    noch läuft (etwa bei einem Absturz), und warum sie nicht anläuft - ohne Angaben über
    Besucher. Ein Stopp über die Aufgabe beendet den Starter VOR uvicorn (Fund
    R2-betrieb-3); darum sagt der Satz nicht "jedes Ende", und die Endzeile muss gleich
    hinter ``Start-Process -Wait`` im Starter selbst stehen. Die Startzeile steht direkt im
    Rumpf der Schleife: In einer Bedingung hielte sie nicht jeden Start fest. Ebenso steht
    Start-Process genau einmal im Starter (gezählt auch mit einem Modulnamen davor, Fund
    R6G-dp-1), in der Schleife hinter der Startzeile, und auf dem Weg hinauf zu ihrem Rumpf
    nur in seiner eigenen Anweisung und in try (Fund R5G-dp-2): In einer inneren Schleife,
    einer Bedingung, einem Skriptblock, in catch, finally oder trap stünde nicht vor jedem
    Start die Startzeile, oder sie stünde ohne Start da.
    """
    if gelesen["fehler"]:
        return ["der Starter hat Syntaxfehler"]
    befunde = []
    aufrufe = gelesen["aufrufe"]
    for aufruf in aufrufe:
        # Jeder Aufruf ohne Aufrufoperator, eine geschlossene Welt (Fund R11G-dp-1,
        # R11G-dp-2): Mit einem Punkt davor läuft der Rumpf im Bereich des Aufrufers, und was
        # er liest, ehe er es setzt, kommt von dort (gemessen unter Windows PowerShell 5.1: mit
        # der Zuweisung allein im dynamicparam-Block bekommt start.log den Inhalt einer Datei
        # von der Skriptebene). Ein & davor ist ebenso ein Befund, obwohl der heutige Rumpf
        # damit gemessen dieselbe Zeile schreibt wie ohne - das irrt zur roten Seite.
        if aufruf["operator"] != "Unknown":
            befunde.append("Aufrufoperator " + aufruf["operator"] + " vor Schreibe-Start: "
                           + _zeile_von(aufruf["text"]))
        fremd = sorted(set(aufruf["angaben"]) - _STARTANGABEN) + aufruf["fremd"]
        if fremd:
            befunde.append("fremde Angabe in start.log: " + ", ".join(fremd))
        fremd = _fremde_operatoren(aufruf, _OPERATOREN_IM_AUFRUF)
        if fremd:
            befunde.append("fremder Operator in start.log: " + ", ".join(fremd))
        if aufruf["umbrueche"]:
            befunde.append(_UMBRUCH + ", ".join(aufruf["umbrueche"]))
    # Jede bekannte Zeile genau einmal, keine andere.
    if sorted(_zeile_von(a["text"]) for a in aufrufe) != sorted(_STARTZEILEN):
        befunde.append("start.log hat andere Zeilen als der Satz kennt")
    funktionen = gelesen["funktionen"]
    if len(funktionen) != 1:
        befunde.append("Schreibe-Start ist %d-mal definiert statt genau einmal" % len(funktionen))
    for funktion in funktionen:
        befunde += _befunde_rumpf(funktion)
    # Geschrieben wird nur in Schreibe-Start; außerhalb steht nur die Zuweisung des Pfads,
    # und der Dateiname steht nur dort.
    if gelesen["anderswo"] or len(gelesen["namen"]) != 1:
        befunde.append("start.log wird außerhalb von Schreibe-Start geschrieben")
    if gelesen["start_process"] != 1:
        befunde.append("Start-Process steht %d-mal im Starter statt genau einmal"
                       % gelesen["start_process"])
    schleifen = gelesen["schleifen"]
    schleife = schleifen[0] if len(schleifen) == 1 else {"prozesse": [], "direkt": []}
    prozesse = schleife["prozesse"]
    for prozess in prozesse:
        if prozess["weg"]:
            befunde.append("der Start steht nicht direkt im Rumpf der Endlosschleife: "
                           + ", ".join(prozess["weg"]))
    vorher = {d["anfang"] for d in schleife["direkt"]
              if len(prozesse) == 1 and 0 <= d["stelle"] < prozesse[0]["stelle"]}
    start = [a for a in aufrufe if a["anfang"] in vorher
             and _STARTZEILEN.get(_zeile_von(a["text"])) == "startet"]
    if not (len(prozesse) == 1 and len(start) == 1):
        befunde.append("die Startzeile steht nicht vor dem Start")
    else:
        danach = [a for a in aufrufe if a["anfang"] == prozesse[0]["danach"]]
        if not (prozesse[0]["wartet"] and len(danach) == 1
                and _STARTZEILEN.get(_zeile_von(danach[0]["text"])) == "endet"):
            befunde.append("die Endzeile folgt nicht dem Ende von uvicorn im Starter")
    return befunde


_ZEILENENDE = chr(10)
_BS = chr(92)
_VOR_SET_LOCATION = "Set-Location -LiteralPath $repoRoot"
_SCHLEIFENENDE = "    Start-Sleep -Seconds 10" + _ZEILENENDE + "}"
_STARTZEILE = '    Schreibe-Start "Start: $kommandozeile"' + _ZEILENENDE
_DREHSCHLEIFE = "    foreach ($log in @($ausLog, $fehlerLog)) {"
_SCHREIBEN = "        " + _RUMPF_SCHREIBEN
_ZWEITE_FUNKTION_DAVOR = "function Finde-Basispython {"
_ANDERSWO = "start.log wird außerhalb von Schreibe-Start geschrieben"
_ANDERE_ZEILEN = "start.log hat andere Zeilen als der Satz kennt"


def _davor(anker: str, zeile: str) -> tuple[str, str]:
    """Eine neue Zeile vor ``anker`` - als Ersetzung."""
    return anker, zeile + _ZEILENENDE + anker


def _neue_zeile_in_der_schleife(zeile: str) -> tuple[str, str]:
    return _SCHLEIFENENDE, "    " + zeile + _ZEILENENDE + _SCHLEIFENENDE


_START = "        $prozess = Start-Process"
_NACH_ENDZEILE = 'neuer Start in 10 Sekunden."' + _ZEILENENDE
_WEG = "der Start steht nicht direkt im Rumpf der Endlosschleife: "
_ZEILE_IM_RUMPF = '+ "  " + $text'
_OHNE_BEDINGUNG = _RUMPF + "andere Bedingungen: keine"
_ENDZEILE = '"uvicorn endete mit Code $($prozess.ExitCode); neuer Start in 10 Sekunden."'
_ALS_ZERTIFIKAT = ('"C:/fest/probe.cer" -as '
                   '"System.Security.Cryptography.X509Certificates.X509Certificate2"')
_KOPF = "function Schreibe-Start([string]$text) {"
_ZUWEISUNG_IM_RUMPF = ('    $zeile = (Get-Date -Format "yyyy-MM-dd HH:mm:ss") ' + _ZEILE_IM_RUMPF
                       + _ZEILENENDE)
_ZERTIFIKAT_PARAMETER = ("[System.Security.Cryptography.X509Certificates.X509Certificate2]$zeile"
                         ' = "C:/fest/probe.cer"')
_RUMPF_SCHLUSS = "    } catch { }" + _ZEILENENDE + "}" + _ZEILENENDE
_ZEILE_AUF_SKRIPTEBENE = '$zeile = Get-Content -LiteralPath "C:/fest/geheim.txt" -Raw'
_ERSTE = _RUMPF + "erste Anweisung ist nicht die Zuweisung an $zeile: "
_BLOECKE = _RUMPF + "Anweisungen außerhalb des end-Blocks: "
_KONTOZEILE = 'Schreibe-Start ("ABBRUCH: Das Konto'
_PUNKT = "Aufrufoperator Dot vor Schreibe-Start: "
_PUNKT_START = (_STARTZEILE, "    . " + _STARTZEILE.lstrip(" "))


def _vor_dem_rumpfschluss(zeilen: str) -> tuple[str, str]:
    """``zeilen`` hinter das try von Schreibe-Start, vor die Klammer, die den Rumpf schließt -
    als Ersetzung."""
    return _RUMPF_SCHLUSS, "    } catch { }" + _ZEILENENDE + zeilen + "}" + _ZEILENENDE


def _end_block_hinter(vorher: str) -> list[tuple[str, str]]:
    """Der Rumpf in einem end-Block hinter ``vorher`` und ``$zeile`` aus einer Datei auf
    Skriptebene - als Ersetzungen."""
    return [_davor(_KOPF, _ZEILE_AUF_SKRIPTEBENE),
            (_KOPF, _KOPF + _ZEILENENDE + "    " + vorher + _ZEILENENDE + "    end {"),
            _vor_dem_rumpfschluss("    }" + _ZEILENENDE)]


def _zuweisung_allein_im(block: str) -> list[tuple[str, str]]:
    """Die Zuweisung an ``$zeile`` allein im Block ``block``, der Rest des Rumpfs in einem
    end-Block dahinter, und ``$zeile`` aus einer Datei auf Skriptebene - als Ersetzungen."""
    return [(_ZUWEISUNG_IM_RUMPF, "")] + _end_block_hinter(
        block + " {" + _ZEILENENDE + _ZUWEISUNG_IM_RUMPF + "    }")


def _um_den_start(kopf: str, fuss: str) -> list[tuple[str, str]]:
    """``kopf`` vor Start-Process und ``fuss`` hinter die Endzeile - als Ersetzungen."""
    return [(_START, "        " + kopf + _ZEILENENDE + _START),
            (_NACH_ENDZEILE, _NACH_ENDZEILE + "        " + fuss + _ZEILENENDE)]


# Je Gestalt, die die Tafel halten soll, eine verdorbene Abschrift mit ihren Befunden.
_STARTLOG_FAELLE = [
    pytest.param([("-PassThru -Wait ", "-PassThru ")],
                 ["die Endzeile folgt nicht dem Ende von uvicorn im Starter"], id="ohne_wait"),
    # Eingesetzte Angaben: $name, ${name}, $env:X, ${env:X}, in der Folgezeile nach + und
    # nach -f, und ein eingesetzter Befehl.
    pytest.param([('"Start: $kommandozeile"', '"Start: $kommandozeile $besucher"')],
                 ["fremde Angabe in start.log: besucher"], id="fremde_angabe"),
    pytest.param([('"Start: $kommandozeile"', '"Start: $kommandozeile ${besucher}"')],
                 ["fremde Angabe in start.log: besucher"], id="geschweift"),
    pytest.param([('"Start: $kommandozeile"', '"Start: $kommandozeile ${env:BESUCHER}"')],
                 ["fremde Angabe in start.log: env:BESUCHER"], id="geschweift_umgebung"),
    pytest.param([('". Abhilfe:', '$env:BESUCHER + ". Abhilfe:')],
                 ["fremde Angabe in start.log: env:BESUCHER"], id="fremde_angabe_folgezeile"),
    pytest.param([('setzt die Dateirechte.")',
                   'setzt die Dateirechte. {0}" -f' + _ZEILENENDE + "            $besucher)")],
                 ["fremde Angabe in start.log: besucher",
                  'fremder Operator in start.log: Format ". Abhilfe: scripts' + _BS
                  + 'install_spielerseite_task.ps1 setzt die Dateirechte. {0}" -f' + _ZEILENENDE
                  + "            $besucher"], id="folgezeile_nach_f"),
    pytest.param([('"Start: $kommandozeile"',
                   '"Start: $kommandozeile $(Get-Content C:' + _BS + 'besucher.txt)"')],
                 ["fremde Angabe in start.log: CommandAst Get-Content C:" + _BS + "besucher.txt"],
                 id="eingesetzter_befehl"),
    # Geschlossene Welt der Argumente (Fund R4-dp-3): .NET-Aufrufe, statische Mitglieder,
    # Skriptblöcke, Umwandlungen, ein Mitglied ohne festen Namen oder nicht auf einer
    # Variable; dazu eine erlaubte Gestalt außerhalb einer Zeichenkette (grün).
    pytest.param([('"Start: $kommandozeile"',
                   "\"Start: $kommandozeile $([Environment]::GetEnvironmentVariable('BESUCHER'))\"")],
                 ["fremde Angabe in start.log: InvokeMemberExpressionAst "
                  "[Environment]::GetEnvironmentVariable('BESUCHER')"], id="dotnet_umgebung"),
    pytest.param([('"Start: $kommandozeile"',
                   "(\"Start: $kommandozeile \" + [IO.File]::ReadAllText('C:" + _BS
                   + "besucher.txt'))")],
                 ["fremde Angabe in start.log: InvokeMemberExpressionAst [IO.File]::ReadAllText('C:"
                  + _BS + "besucher.txt')"], id="dotnet_plus"),
    pytest.param([('"Start: $kommandozeile"', '"Start: $kommandozeile $({ 1 }.Invoke())"')],
                 ["fremde Angabe in start.log: InvokeMemberExpressionAst { 1 }.Invoke()"],
                 id="skriptblock"),
    pytest.param([('"Start: $kommandozeile"', '"Start: $kommandozeile $([Environment]::UserName)"')],
                 ["fremde Angabe in start.log: MemberExpressionAst [Environment]::UserName"],
                 id="statisches_mitglied"),
    pytest.param([('"Start: $kommandozeile"', '("Start: $kommandozeile" + [char]10 + "Gestoppt")')],
                 ["fremde Angabe in start.log: ConvertExpressionAst [char]10"], id="umwandlung"),
    pytest.param([('"Start: $kommandozeile"',
                   '"Start: $kommandozeile $($kommandozeile.(' + "'Length'" + '))"')],
                 ["fremde Angabe in start.log: MemberExpressionAst $kommandozeile.('Length')"],
                 id="mitglied_ohne_festen_namen"),
    pytest.param([('"Start: $kommandozeile"', "\"Start: $kommandozeile $('BESUCHER'.Length)\"")],
                 ["fremde Angabe in start.log: MemberExpressionAst 'BESUCHER'.Length"],
                 id="mitglied_auf_zeichenkette"),
    pytest.param([('"uvicorn endete mit Code $($prozess.ExitCode); neuer Start in 10 Sekunden."',
                   '("uvicorn endete mit Code " + $prozess.ExitCode + "; neuer Start in 10 '
                   'Sekunden.")')],
                 [], id="klammer_und_plus"),
    # Die Operatoren, geschlossen (Fund R8G-dp-1): -as mit einem Typnamen als Zeichenkette und
    # -f; auch tief in einer Summe.
    pytest.param([(_ENDZEILE, "(" + _ENDZEILE + " + (" + _ALS_ZERTIFIKAT + "))")],
                 ["fremder Operator in start.log: As " + _ALS_ZERTIFIKAT],
                 id="aufruf_operator_as"),
    pytest.param([(_ENDZEILE, '("uvicorn endete mit Code {0}; neuer Start in 10 Sekunden." -f '
                   "$prozess.ExitCode)")],
                 ['fremder Operator in start.log: Format "uvicorn endete mit Code {0}; neuer '
                  'Start in 10 Sekunden." -f $prozess.ExitCode'], id="aufruf_operator_f"),
    # Ein Zeilenumbruch im Wert einer Zeichenkette schriebe eine zweite Zeile (Fund R4-dp-5);
    # ein Umbruch nur im Quelltext nicht (grün).
    pytest.param([('"Start: $kommandozeile"', '"Start: $kommandozeile`nGestoppt"')],
                 [_UMBRUCH + '"Start: $kommandozeile`nGestoppt"'], id="umbruch_im_text"),
    pytest.param([('($befunde -join "; ")', '($befunde -join "`n")')],
                 [_UMBRUCH + '"`n"'], id="umbruch_im_verbinder"),
    pytest.param([('Schreibe-Start "uvicorn liess sich nicht starten: $($_.Exception.Message); '
                   'neuer Versuch in 10 Sekunden."',
                   'Schreibe-Start ("uvicorn liess sich nicht starten: " +' + _ZEILENENDE
                   + '            $_.Exception.Message + "; neuer Versuch in 10 Sekunden.")')],
                 [], id="umbruch_nur_im_quelltext"),
    # Neue Zeilen: mit Leerzeichen, ohne (Klammer), klein geschrieben, über & (dazu der Befund
    # des Aufrufoperators), doppelt.
    pytest.param([_neue_zeile_in_der_schleife('Schreibe-Start "Gestoppt"')],
                 [_ANDERE_ZEILEN], id="neue_zeile"),
    pytest.param([_neue_zeile_in_der_schleife('Schreibe-Start("Gestoppt")')],
                 [_ANDERE_ZEILEN], id="neue_zeile_ohne_leerzeichen"),
    pytest.param([_davor(_VOR_SET_LOCATION, 'Schreibe-Start("Besucher $besucher")')],
                 ["fremde Angabe in start.log: besucher", _ANDERE_ZEILEN],
                 id="neue_zeile_ohne_leerzeichen_mit_besucher"),
    pytest.param([_neue_zeile_in_der_schleife("schreibe-start 'Gestoppt'")],
                 [_ANDERE_ZEILEN], id="neue_zeile_klein"),
    pytest.param([_neue_zeile_in_der_schleife("& 'Schreibe-Start' 'Gestoppt'")],
                 ["Aufrufoperator Ampersand vor Schreibe-Start: ?", _ANDERE_ZEILEN],
                 id="neue_zeile_ueber_aufrufoperator"),
    pytest.param([_neue_zeile_in_der_schleife('Schreibe-Start "uvicorn endete mit Code 0"')],
                 [_ANDERE_ZEILEN], id="bekannte_zeile_doppelt"),
    # Mit einem Modulnamen davor erreicht ein Aufruf Schreibe-Start nicht (gemessen:
    # CommandNotFoundException); die Zeile fehlt dann in start.log.
    pytest.param([('Schreibe-Start "uvicorn liess sich nicht starten',
                   "Foo" + _BS + 'Schreibe-Start "uvicorn liess sich nicht starten')],
                 [_ANDERE_ZEILEN], id="zeile_mit_modulnamen"),
    # Schreiben außerhalb von Schreibe-Start: über die Variable (auch mit Bereich und als
    # Umleitung) und über den Namen in jeder Anführung.
    pytest.param([_davor(_VOR_SET_LOCATION, 'Add-Content -LiteralPath $startProtokoll -Value "x"')],
                 [_ANDERSWO], id="anderswo"),
    pytest.param([_davor(_VOR_SET_LOCATION, '"x" >> $startProtokoll')],
                 [_ANDERSWO], id="anderswo_umleitung"),
    pytest.param([_davor(_VOR_SET_LOCATION, '"x" >> $script:startProtokoll')],
                 [_ANDERSWO], id="anderswo_mit_bereich"),
    pytest.param([_davor(_VOR_SET_LOCATION, "Add-Content -LiteralPath (Join-Path $protokollOrdner "
                                            "'start.log') -Value \"Besucher $besucher\"")],
                 [_ANDERSWO], id="anderswo_einfach_zitiert"),
    pytest.param([_davor(_VOR_SET_LOCATION, 'Set-Content -LiteralPath (Join-Path $protokollOrdner '
                                            '"START.LOG") -Value "x"')],
                 [_ANDERSWO], id="anderswo_doppelt_zitiert_gross"),
    pytest.param([_davor(_VOR_SET_LOCATION, "Out-File -FilePath (Join-Path $protokollOrdner "
                                            "start.log) -InputObject x")],
                 [_ANDERSWO], id="anderswo_ohne_anfuehrung"),
    pytest.param([_davor(_VOR_SET_LOCATION, '"x" > "$protokollOrdner' + _BS + 'start.log"')],
                 [_ANDERSWO], id="anderswo_umleitung_eingesetzt"),
    pytest.param([_davor(_VOR_SET_LOCATION, '"x" | Out-File -Append -FilePath (Join-Path '
                                            "$protokollOrdner @'" + _ZEILENENDE + "start.log"
                                            + _ZEILENENDE + "'@)")],
                 [_ANDERSWO], id="anderswo_here_string"),
    pytest.param([('    Schreibe-Start "Start: $kommandozeile"' + _ZEILENENDE, ""),
                  ('        Schreibe-Start "uvicorn endete',
                   '        Schreibe-Start "Start: $kommandozeile"' + _ZEILENENDE
                   + '        Schreibe-Start "uvicorn endete')],
                 ["die Startzeile steht nicht vor dem Start"], id="startzeile_danach"),
    # Die Startzeile direkt im Rumpf der Schleife, nicht in einer Bedingung (Fund R4-dp-6);
    # weiter vorn im Rumpf ist sie richtig (grün).
    pytest.param([(_STARTZEILE, '    if ($erster) { Schreibe-Start "Start: $kommandozeile" }'
                   + _ZEILENENDE)],
                 ["die Startzeile steht nicht vor dem Start"], id="startzeile_bedingt"),
    pytest.param([(_STARTZEILE, "    if ($erster) {" + _ZEILENENDE + "    " + _STARTZEILE
                   + "    }" + _ZEILENENDE)],
                 ["die Startzeile steht nicht vor dem Start"], id="startzeile_bedingt_mehrzeilig"),
    pytest.param([(_STARTZEILE, ""), _davor("    Start-Sleep -Seconds 10", _STARTZEILE[:-1])],
                 ["die Startzeile steht nicht vor dem Start"], id="startzeile_nach_dem_start"),
    pytest.param([(_STARTZEILE, ""), _davor(_DREHSCHLEIFE, _STARTZEILE[:-1])],
                 [], id="startzeile_vor_dem_beiseitelegen"),
    # -Wait wartet nur ohne Wert oder mit $true (Fund R4-dp-2).
    pytest.param([("-PassThru -Wait ", "-PassThru -Wait:$false ")],
                 ["die Endzeile folgt nicht dem Ende von uvicorn im Starter"], id="wait_false"),
    pytest.param([("-PassThru -Wait ", "-PassThru -Wait:$true ")], [], id="wait_true"),
    # Der Rumpf von Schreibe-Start, geschlossen (Fund R4-dp-4): eine Angabe in $zeile, ein
    # zweites Schreiben, ein fremder Befehl, keines, ein .NET-Aufruf, ein Umbruch; ohne die
    # Ausgabe auf die Konsole ist er richtig (grün).
    pytest.param([(_ZEILE_IM_RUMPF, _ZEILE_IM_RUMPF + ' + " " + $env:BESUCHER')],
                 [_ERSTE + _RUMPF_ZUWEISUNG + ' + " " + $env:BESUCHER',
                  _RUMPF + "fremde Variable env:BESUCHER"], id="rumpf_fremde_angabe"),
    pytest.param([(_SCHREIBEN, _SCHREIBEN + _ZEILENENDE + _SCHREIBEN)],
                 [_RUMPF + "Befehl mehrfach " + _RUMPF_SCHREIBEN], id="rumpf_zweites_schreiben"),
    pytest.param([(_SCHREIBEN, _SCHREIBEN + _ZEILENENDE + "        Add-Content -LiteralPath "
                   "$startProtokoll -Value $env:BESUCHER -Encoding UTF8")],
                 [_RUMPF + "fremde Variable env:BESUCHER",
                  _RUMPF + "fremder Befehl Add-Content -LiteralPath $startProtokoll -Value "
                  "$env:BESUCHER -Encoding UTF8"], id="rumpf_zweites_schreiben_mit_besucher"),
    pytest.param([(_SCHREIBEN, _SCHREIBEN + _ZEILENENDE
                   + "        Out-File -FilePath $startProtokoll -Append -InputObject $zeile")],
                 [_RUMPF + "fremder Befehl Out-File -FilePath $startProtokoll -Append "
                  "-InputObject $zeile"], id="rumpf_fremder_befehl"),
    pytest.param([(_SCHREIBEN + _ZEILENENDE, "")],
                 [_RUMPF + "schreibt $zeile nicht nach $startProtokoll"],
                 id="rumpf_ohne_schreiben"),
    pytest.param([(_SCHREIBEN, _SCHREIBEN + _ZEILENENDE
                   + "        [IO.File]::AppendAllText($startProtokoll, [Environment]::UserName)")],
                 [_RUMPF + "fremder Knoten InvokeMemberExpressionAst "
                  "[IO.File]::AppendAllText($startProtokoll, [Environment]::UserName)"],
                 id="rumpf_dotnet"),
    pytest.param([(_ZEILE_IM_RUMPF, _ZEILE_IM_RUMPF + ' + "`nGestoppt"')],
                 [_ERSTE + _RUMPF_ZUWEISUNG + ' + "`nGestoppt"',
                  _RUMPF + 'Zeilenumbruch "`nGestoppt"'], id="rumpf_umbruch"),
    pytest.param([("    Write-Host $zeile" + _ZEILENENDE, "")], [], id="rumpf_ohne_konsole"),
    # Ein erlaubter Befehl nur mit seinem ganzen Text, jeder höchstens einmal (Fund R5G-dp-1):
    # Move-Item einer fremden Datei auf start.log, Get-Item auf eine Umgebungsvariable in der
    # Zeile und davor, ein zweites Test-Path.
    pytest.param([(_SCHREIBEN, _SCHREIBEN + _ZEILENENDE + "        Move-Item -LiteralPath C:"
                   + _BS + "besucher.txt -Destination $startProtokoll -Force")],
                 [_RUMPF + "fremder Befehl Move-Item -LiteralPath C:" + _BS
                  + "besucher.txt -Destination $startProtokoll -Force"],
                 id="rumpf_move_auf_startlog"),
    pytest.param([(_ZEILE_IM_RUMPF, _ZEILE_IM_RUMPF + ' + " " + (Get-Item env:BESUCHER).Value')],
                 [_ERSTE + _RUMPF_ZUWEISUNG + ' + " " + (Get-Item env:BESUCHER).Value',
                  _RUMPF + "fremder Befehl Get-Item env:BESUCHER",
                  _RUMPF + "fremder Knoten MemberExpressionAst (Get-Item env:BESUCHER).Value"],
                 id="rumpf_get_item_env"),
    pytest.param([_davor("    $zeile = (Get-Date",
                         "    $text = $text + (Get-Item -LiteralPath env:BESUCHER).Value")],
                 [_ERSTE + "$text = $text + (Get-Item -LiteralPath env:BESUCHER).Value",
                  _RUMPF + "fremder Befehl Get-Item -LiteralPath env:BESUCHER",
                  _RUMPF + "fremder Knoten MemberExpressionAst "
                  "(Get-Item -LiteralPath env:BESUCHER).Value"], id="rumpf_get_item_env_vorher"),
    pytest.param([("(Test-Path -LiteralPath $startProtokoll) -and",
                   "(Test-Path -LiteralPath $startProtokoll) -and "
                   "(Test-Path -LiteralPath $startProtokoll) -and")],
                 [_RUMPF + "Befehl mehrfach Test-Path -LiteralPath $startProtokoll",
                  _RUMPF + "andere Bedingungen: (Test-Path -LiteralPath $startProtokoll) -and "
                  "(Test-Path -LiteralPath $startProtokoll) -and "
                  "(Get-Item -LiteralPath $startProtokoll).Length -gt 1MB"],
                 id="rumpf_zweites_test_path"),
    # Die Bedingung des if mit ihrem ganzen Text, darin die Grenze, ab der start.log
    # beiseitegelegt wird; ein Befehl mit Modulnamen davor hat einen anderen Text.
    pytest.param([("-gt 1MB)", "-gt 100MB)")],
                 [_RUMPF + "andere Bedingungen: (Test-Path -LiteralPath $startProtokoll) -and "
                  "(Get-Item -LiteralPath $startProtokoll).Length -gt 100MB"],
                 id="rumpf_andere_grenze"),
    pytest.param([("(Test-Path -LiteralPath $startProtokoll) -and (Get-Item", "(Get-Item")],
                 [_RUMPF + "andere Bedingungen: (Get-Item -LiteralPath $startProtokoll).Length "
                  "-gt 1MB"], id="rumpf_bedingung_ohne_test_path"),
    pytest.param([(_SCHREIBEN, "        Microsoft.PowerShell.Management" + _BS + _RUMPF_SCHREIBEN)],
                 [_RUMPF + "fremder Befehl Microsoft.PowerShell.Management" + _BS
                  + _RUMPF_SCHREIBEN, _RUMPF + "schreibt $zeile nicht nach $startProtokoll"],
                 id="rumpf_befehl_mit_modulnamen"),
    # Ein Mitglied nur mit dem Namen UND auf dem Ausdruck von heute (Fund R5G-dp-1).
    pytest.param([(_ZEILE_IM_RUMPF, _ZEILE_IM_RUMPF
                   + ' + " " + (Get-Item -LiteralPath $startProtokoll).FullName')],
                 [_ERSTE + _RUMPF_ZUWEISUNG
                  + ' + " " + (Get-Item -LiteralPath $startProtokoll).FullName',
                  _RUMPF + "Befehl mehrfach Get-Item -LiteralPath $startProtokoll",
                  _RUMPF + "fremder Knoten MemberExpressionAst "
                  "(Get-Item -LiteralPath $startProtokoll).FullName"],
                 id="rumpf_fremdes_mitglied"),
    pytest.param([(_ZEILE_IM_RUMPF, _ZEILE_IM_RUMPF + ' + " " + $text.Length')],
                 [_ERSTE + _RUMPF_ZUWEISUNG + ' + " " + $text.Length',
                  _RUMPF + "fremder Knoten MemberExpressionAst $text.Length"],
                 id="rumpf_laenge_auf_anderem"),
    # Die Operatoren außerhalb der Bedingungen (Fund R8G-dp-1): -as mit einem Typnamen als
    # Zeichenkette in der Zeile und im Block des if.
    pytest.param([(_ZEILE_IM_RUMPF, _ZEILE_IM_RUMPF + " + (" + _ALS_ZERTIFIKAT + ")")],
                 [_ERSTE + _RUMPF_ZUWEISUNG + " + (" + _ALS_ZERTIFIKAT + ")",
                  _RUMPF + "fremder Operator As " + _ALS_ZERTIFIKAT], id="rumpf_operator_as"),
    pytest.param([_davor("            Move-Item -LiteralPath $startProtokoll",
                         "            $zeile = $zeile + (" + _ALS_ZERTIFIKAT + ")")],
                 [_RUMPF + "fremder Operator As " + _ALS_ZERTIFIKAT],
                 id="rumpf_operator_as_im_if"),
    # Der Operator jeder Zuweisung im Rumpf (Fund R9G-dp-1): *= und += hinter der Zuweisung an
    # $zeile, *= auch im Block des if.
    pytest.param([(_ZEILE_IM_RUMPF, _ZEILE_IM_RUMPF + _ZEILENENDE + "    $zeile *= 3")],
                 [_RUMPF + "fremder Operator MultiplyEquals $zeile *= 3"],
                 id="rumpf_zuweisung_mal"),
    pytest.param([(_ZEILE_IM_RUMPF, _ZEILE_IM_RUMPF + _ZEILENENDE + '    $zeile += " x"')],
                 [_RUMPF + 'fremder Operator PlusEquals $zeile += " x"'],
                 id="rumpf_zuweisung_plus"),
    pytest.param([_davor("            Move-Item -LiteralPath $startProtokoll",
                         "            $zeile *= 3")],
                 [_RUMPF + "fremder Operator MultiplyEquals $zeile *= 3"],
                 id="rumpf_zuweisung_mal_im_if"),
    # Die Parameterliste mit ihrem ganzen Text: ein zweiter Parameter mit Typ und Vorgabe (die
    # Zuweisung an $zeile gestrichen), ein anderer Typ, eine Vorgabe, ein param-Block im Rumpf.
    pytest.param([(_KOPF, "function Schreibe-Start([string]$text, " + _ZERTIFIKAT_PARAMETER
                   + ") {"), (_ZUWEISUNG_IM_RUMPF, "")],
                 [_RUMPF + "andere Parameter: [string]$text, " + _ZERTIFIKAT_PARAMETER,
                  _ERSTE + "Write-Host $zeile"],
                 id="rumpf_zweiter_parameter"),
    pytest.param([(_KOPF, "function Schreibe-Start([object]$text) {")],
                 [_RUMPF + "andere Parameter: [object]$text"], id="rumpf_parameter_anderer_typ"),
    pytest.param([(_KOPF, 'function Schreibe-Start([string]$text = "Start") {')],
                 [_RUMPF + 'andere Parameter: [string]$text = "Start"'],
                 id="rumpf_parameter_mit_vorgabe"),
    pytest.param([(_KOPF, "function Schreibe-Start {" + _ZEILENENDE + "    param([string]$text)")],
                 [_RUMPF + "andere Parameter: keine",
                  _RUMPF + "fremder Knoten ParamBlockAst param([string]$text)"],
                 id="rumpf_param_block"),
    # Die erste Anweisung des end-Blocks mit ihrem ganzen Text (Fund R10G-dp-1). Mit $zeile
    # aus einer Datei auf Skriptebene schreibt der Rumpf sonst deren Inhalt (gemessen): die
    # Zuweisung gestrichen, hinter dem try, ein Ausdruck, der $zeile liest. Dazu ein Trenner,
    # der nur im Leerraum anders ist, und eine zweite Zuweisung davor in derselben Anweisung
    # (beide irren zur roten Seite, gemessen).
    pytest.param([_davor(_KOPF, _ZEILE_AUF_SKRIPTEBENE), (_ZUWEISUNG_IM_RUMPF, "")],
                 [_ERSTE + "Write-Host $zeile"], id="rumpf_zuweisung_gestrichen"),
    pytest.param([_davor(_KOPF, _ZEILE_AUF_SKRIPTEBENE), (_ZUWEISUNG_IM_RUMPF, ""),
                  _vor_dem_rumpfschluss(_ZUWEISUNG_IM_RUMPF)],
                 [_ERSTE + "Write-Host $zeile"], id="rumpf_zuweisung_hinter_dem_try"),
    pytest.param([_davor(_KOPF, _ZEILE_AUF_SKRIPTEBENE),
                  (_ZEILE_IM_RUMPF, _ZEILE_IM_RUMPF + " + $zeile")],
                 [_ERSTE + _RUMPF_ZUWEISUNG + " + $zeile"], id="rumpf_zuweisung_liest_zeile"),
    pytest.param([(_ZEILE_IM_RUMPF, '+ " " + $text')],
                 [_ERSTE + '$zeile = (Get-Date -Format "yyyy-MM-dd HH:mm:ss") + " " + $text'],
                 id="rumpf_zuweisung_anderer_leerraum"),
    pytest.param([(_ZUWEISUNG_IM_RUMPF, "    $text = " + _RUMPF_ZUWEISUNG + _ZEILENENDE)],
                 [_ERSTE + "$text = " + _RUMPF_ZUWEISUNG], id="rumpf_zuweisung_verkettet"),
    # Alle Anweisungen im end-Block (Fund R11G-dp-1, R11G-dp-2), je mit $zeile aus einer Datei
    # auf Skriptebene: das Schreiben in einem begin-Block hinter dem end-Block oder in einem
    # process-Block davor; die Zuweisung allein im dynamicparam-Block, je ohne und mit Punkt
    # vor der Startzeile, allein im process-Block mit leerer Pipeline vor der Zeile ABBRUCH
    # Konto, ebenso ohne und mit Punkt (mit Punkt bekommt start.log in beiden den Inhalt der
    # Datei, gemessen), und allein im begin-Block. Ohne Datei auf Skriptebene der ganze Rumpf
    # in process, auch mit leerem end-Block, und ein filter. Die Zuweisung allein im
    # begin-Block, der ganze Rumpf in process und der filter irren zur roten Seite (gemessen,
    # Kommentar an der Prüfung). Ein leerer begin-, process- oder dynamicparam-Block vor dem
    # end-Block ist richtig (grün), auch mit $zeile auf Skriptebene.
    pytest.param([_davor(_KOPF, _ZEILE_AUF_SKRIPTEBENE), (_SCHREIBEN + _ZEILENENDE, ""),
                  (_KOPF, _KOPF + _ZEILENENDE + "    end {"),
                  _vor_dem_rumpfschluss("    }" + _ZEILENENDE + "    begin {" + _ZEILENENDE
                                        + _SCHREIBEN + _ZEILENENDE + "    }" + _ZEILENENDE)],
                 [_BLOECKE + "begin"], id="rumpf_schreiben_im_begin_hinter_dem_end"),
    pytest.param([_davor(_KOPF, _ZEILE_AUF_SKRIPTEBENE), (_SCHREIBEN + _ZEILENENDE, ""),
                  (_KOPF, _KOPF + _ZEILENENDE + "    process {" + _ZEILENENDE + _SCHREIBEN
                   + _ZEILENENDE + "    }" + _ZEILENENDE + "    end {"),
                  _vor_dem_rumpfschluss("    }" + _ZEILENENDE)],
                 [_BLOECKE + "process"], id="rumpf_schreiben_im_process_vor_dem_end"),
    pytest.param(_zuweisung_allein_im("dynamicparam"),
                 [_BLOECKE + "dynamicparam", _ERSTE + "Write-Host $zeile"],
                 id="rumpf_zuweisung_allein_im_dynamicparam"),
    pytest.param(_zuweisung_allein_im("dynamicparam") + [_PUNKT_START],
                 [_PUNKT + "Start: $kommandozeile", _BLOECKE + "dynamicparam",
                  _ERSTE + "Write-Host $zeile"],
                 id="rumpf_zuweisung_allein_im_dynamicparam_punkt_vor_der_startzeile"),
    pytest.param(_zuweisung_allein_im("process") + [(_KONTOZEILE, "@() | " + _KONTOZEILE)],
                 [_BLOECKE + "process", _ERSTE + "Write-Host $zeile"],
                 id="rumpf_zuweisung_allein_im_process_leere_pipeline"),
    pytest.param(_zuweisung_allein_im("process") + [(_KONTOZEILE, "@() | . " + _KONTOZEILE)],
                 [_PUNKT + "ABBRUCH: Das Konto $wer ist nicht eingeschraenkt genug",
                  _BLOECKE + "process", _ERSTE + "Write-Host $zeile"],
                 id="rumpf_zuweisung_allein_im_process_leere_pipeline_punkt"),
    pytest.param(_zuweisung_allein_im("begin"),
                 [_BLOECKE + "begin", _ERSTE + "Write-Host $zeile"],
                 id="rumpf_zuweisung_allein_im_begin"),
    pytest.param([(_KOPF, _KOPF + _ZEILENENDE + "    process {"),
                  _vor_dem_rumpfschluss("    }" + _ZEILENENDE)],
                 [_BLOECKE + "process", _ERSTE + "keine"], id="rumpf_im_process_block"),
    pytest.param([(_KOPF, _KOPF + _ZEILENENDE + "    process {"),
                  _vor_dem_rumpfschluss("    }" + _ZEILENENDE + "    end { }" + _ZEILENENDE)],
                 [_BLOECKE + "process", _ERSTE + "keine"], id="rumpf_leerer_end_block"),
    pytest.param([(_KOPF, _KOPF.replace("function ", "filter ", 1))],
                 [_BLOECKE + "process", _ERSTE + "keine"], id="rumpf_filter"),
    pytest.param(_end_block_hinter("begin { }"), [], id="rumpf_end_block_hinter_leerem_begin"),
    pytest.param(_end_block_hinter("process { }"), [],
                 id="rumpf_end_block_hinter_leerem_process"),
    pytest.param(_end_block_hinter("dynamicparam { }"), [],
                 id="rumpf_end_block_hinter_leerem_dynamicparam"),
    # Jeder Aufruf von Schreibe-Start ohne Aufrufoperator (Fund R11G-dp-1, R11G-dp-2), je am
    # heutigen Rumpf: ein Punkt vor der Startzeile in der Schleife und vor der Zeile ABBRUCH
    # Konto, ein & vor dem ersten Aufruf im Starter (irrt zur roten Seite, gemessen).
    pytest.param([_PUNKT_START], [_PUNKT + "Start: $kommandozeile"],
                 id="punkt_vor_der_startzeile"),
    pytest.param([(_KONTOZEILE, ". " + _KONTOZEILE)],
                 [_PUNKT + "ABBRUCH: Das Konto $wer ist nicht eingeschraenkt genug"],
                 id="punkt_vor_der_zeile_abbruch_konto"),
    pytest.param([('    Schreibe-Start "ABBRUCH: Die Kommandozeile',
                   '    & Schreibe-Start "ABBRUCH: Die Kommandozeile')],
                 ["Aufrufoperator Ampersand vor Schreibe-Start: "
                  "ABBRUCH: Die Kommandozeile enthaelt app.main"],
                 id="ampersand_vor_dem_ersten_aufruf"),
    # Genau eine Funktion Schreibe-Start (Fund R4-dp-7), auch mit Bereich gezählt; eine
    # Funktion anderen Namens ist keine (grün). Die zweite hat kein if, also auch nicht die
    # Bedingung des Rumpfs, und als erste Anweisung das Schreiben.
    pytest.param([_davor(_ZWEITE_FUNKTION_DAVOR, "function Schreibe-Start([string]$text) { "
                         + _RUMPF_SCHREIBEN + " }")],
                 ["Schreibe-Start ist 2-mal definiert statt genau einmal",
                  _ERSTE + _RUMPF_SCHREIBEN, _OHNE_BEDINGUNG],
                 id="zweite_definition"),
    pytest.param([_davor(_ZWEITE_FUNKTION_DAVOR, "function script:Schreibe-Start([string]$text) "
                         "{ " + _RUMPF_SCHREIBEN + " }")],
                 ["Schreibe-Start ist 2-mal definiert statt genau einmal",
                  _ERSTE + _RUMPF_SCHREIBEN, _OHNE_BEDINGUNG],
                 id="zweite_definition_mit_bereich"),
    pytest.param([_davor(_ZWEITE_FUNKTION_DAVOR, "function Schreibe-Start([string]$text) { "
                         'Add-Content -LiteralPath $startProtokoll -Value ("Besucher " + '
                         "$env:BESUCHER) }")],
                 ["Schreibe-Start ist 2-mal definiert statt genau einmal",
                  _ERSTE + 'Add-Content -LiteralPath $startProtokoll -Value ("Besucher " + '
                  "$env:BESUCHER)",
                  _RUMPF + "fremde Variable env:BESUCHER",
                  _RUMPF + "fremder Befehl Add-Content -LiteralPath $startProtokoll -Value "
                  '("Besucher " + $env:BESUCHER)', _OHNE_BEDINGUNG,
                  _RUMPF + "schreibt $zeile nicht nach $startProtokoll"],
                 id="zweite_definition_mit_besucher"),
    pytest.param([_davor(_ZWEITE_FUNKTION_DAVOR,
                         "function Schreibe-Notiz([string]$text) { Write-Host $text }")],
                 [], id="andere_funktion"),
    # Start-Process genau einmal, und auf dem Weg zum Rumpf der Schleife nur seine Anweisung
    # und try mit seinem Rumpf-Block (Fund R5G-dp-2); ein inneres try ist richtig (grün).
    pytest.param(_um_den_start("foreach ($versuch in 1..3) {", "}"),
                 [_WEG + "StatementBlockAst, ForEachStatementAst"],
                 id="start_in_innerer_schleife"),
    pytest.param(_um_den_start("for (;;) {", "}"),
                 [_WEG + "StatementBlockAst, ForStatementAst"], id="start_for"),
    pytest.param(_um_den_start("while ($versuch -lt 3) {", "}"),
                 [_WEG + "StatementBlockAst, WhileStatementAst"], id="start_while"),
    pytest.param(_um_den_start("do {", "} while ($true)"),
                 [_WEG + "StatementBlockAst, DoWhileStatementAst"], id="start_do_while"),
    pytest.param(_um_den_start("do {", "} until ($prozess.ExitCode -eq 0)"),
                 [_WEG + "StatementBlockAst, DoUntilStatementAst"], id="start_do_until"),
    pytest.param(_um_den_start("if (Test-Path -LiteralPath $venvPython) {", "}"),
                 [_WEG + "StatementBlockAst, IfStatementAst"], id="start_bedingt"),
    pytest.param(_um_den_start("switch ($true) { default {", "} }"),
                 [_WEG + "StatementBlockAst, SwitchStatementAst"], id="start_switch"),
    pytest.param(_um_den_start("& {", "}"),
                 [_WEG + "NamedBlockAst, ScriptBlockAst, ScriptBlockExpressionAst, CommandAst",
                  "die Endzeile folgt nicht dem Ende von uvicorn im Starter"],
                 id="start_im_skriptblock"),
    pytest.param(_um_den_start("try { } catch {", "}"),
                 [_WEG + "StatementBlockAst, CatchClauseAst"], id="start_im_catch"),
    pytest.param(_um_den_start("try { } finally {", "}"),
                 [_WEG + "StatementBlockAst"], id="start_im_finally"),
    pytest.param(_um_den_start("trap {", "}"),
                 [_WEG + "StatementBlockAst, TrapStatementAst"], id="start_in_trap"),
    pytest.param(_um_den_start("try {", "} catch { }"), [], id="start_im_inneren_try"),
    # Der zweite klein geschrieben: gezählt wird ohne Groß/Klein.
    pytest.param([_davor(_VOR_SET_LOCATION, "start-process -FilePath $venvPython "
                                            "-ArgumentList $uvicornArgumente -NoNewWindow")],
                 ["Start-Process steht 2-mal im Starter statt genau einmal"], id="zweiter_start"),
    # Mit einem Modulnamen davor ist es derselbe Befehl (Fund R6G-dp-1): ein zweiter, klein
    # geschrieben, vor der Schleife; einer in einer inneren Schleife hinter der Endzeile; der
    # echte mit Modulnamen ist richtig (grün).
    pytest.param([_davor(_VOR_SET_LOCATION, "microsoft.powershell.management" + _BS
                         + "start-process -FilePath $venvPython -ArgumentList $uvicornArgumente "
                         "-NoNewWindow")],
                 ["Start-Process steht 2-mal im Starter statt genau einmal"],
                 id="zweiter_start_mit_modulnamen"),
    pytest.param([(_NACH_ENDZEILE, _NACH_ENDZEILE + "        foreach ($v in 1..2) { "
                   "Microsoft.PowerShell.Management" + _BS + "Start-Process -FilePath $venvPython "
                   "-ArgumentList $uvicornArgumente -WorkingDirectory $repoRoot -NoNewWindow -Wait }"
                   + _ZEILENENDE)],
                 ["Start-Process steht 2-mal im Starter statt genau einmal",
                  _WEG + "StatementBlockAst, ForEachStatementAst",
                  "die Startzeile steht nicht vor dem Start"],
                 id="zweiter_start_mit_modulnamen_in_innerer_schleife"),
    pytest.param([("$prozess = Start-Process",
                   "$prozess = Microsoft.PowerShell.Management" + _BS + "Start-Process")],
                 [], id="start_mit_modulnamen"),
]
# Die Zahl der Fälle steht hier, nicht aus der Liste gerechnet: Ein Fall, der wegfällt oder
# übersprungen wird, macht test_startlog_faelle_vollzaehlig rot (Notiz
# uebersprungener-fall-sieht-gehalten-aus).
_STARTLOG_FALLZAHL = {"rot": 98, "gruen": 11}


@pytest.fixture(scope="module")
def startlog_gelesen(tmp_path_factory):
    """Der echte Starter und jede Abschrift aus _STARTLOG_FAELLE, in einem Lauf gelesen;
    dazu je Fall die Ersetzungen, deren Stelle nicht genau einmal dasteht."""
    echt = STARTER.read_text(encoding="utf-8")
    texte, fehlend = {"echt": echt}, {}
    for fall in _STARTLOG_FAELLE:
        ersetzungen = fall.values[0]
        verdorben, fehlend[fall.id] = echt, []
        for alt, neu in ersetzungen:
            if verdorben.count(alt) != 1:
                fehlend[fall.id].append(alt)
            verdorben = verdorben.replace(alt, neu)
        texte[fall.id] = verdorben
    return _lies_starter(texte, tmp_path_factory.mktemp("starter")), fehlend


def test_startprotokoll_wie_der_starter_es_schreibt(startlog_gelesen):
    """Fund R2-betrieb-3: start.log hat nur die Enden, die der Starter selbst erlebt."""
    gelesen, _ = startlog_gelesen
    assert _befunde_startlog(gelesen["echt"]) == []
    # Gelesen ist nicht gewirkt: jeder Aufruf gefunden, jede bekannte Zeile genau einmal.
    assert len(gelesen["echt"]["aufrufe"]) == len(_STARTZEILEN)
    # Die geschlossenen Welten sind nicht weiter als nötig: Die fünf Zeilen brauchen jede
    # erlaubte Art und jeden erlaubten Operator, der Rumpf jede erlaubte Art, jeden erlaubten
    # Operator und jede Variable; jeden erlaubten Befehl und jedes erlaubte Mitglied hat er
    # genau einmal, im Text gleich.
    assert set().union(*(a["arten"] for a in gelesen["echt"]["aufrufe"])) == set(_IM_AUFRUF)
    assert {o.split(" ", 1)[0] for a in gelesen["echt"]["aufrufe"] for o in a["operatoren"]} \
        == _OPERATOREN_IM_AUFRUF
    [funktion] = gelesen["echt"]["funktionen"]
    assert set(funktion["arten"]) == set(_IM_RUMPF)
    assert {o.split(" ", 1)[0] for o in funktion["operatoren"]} == _OPERATOREN_IM_RUMPF
    assert set(funktion["variablen"]) == _RUMPF_VARIABLEN
    assert sorted(funktion["befehle"]) == sorted(_RUMPF_BEFEHLE)
    assert sorted(funktion["mitglieder"]) == sorted(_RUMPF_MITGLIEDER)
    betrieb = _abschnitte(_seite())[3]
    assert ("Daneben hält das Startprogramm fest, wann es die Seite startet, wann sie endet, "
            "während es selbst noch läuft (etwa bei einem Absturz), und warum sie nicht "
            "anläuft – ohne Angaben über Besucher.") in betrieb


@pytest.mark.parametrize("ersetzungen, befunde", _STARTLOG_FAELLE)
def test_startlogpruefung_schlaegt_an_jeder_stelle_an(startlog_gelesen, request, ersetzungen,
                                                      befunde):
    """Gegenprobe: Jede Prüfung in ``_befunde_startlog`` meldet ihre verdorbene Abschrift -
    und nur sie."""
    gelesen, fehlend = startlog_gelesen
    fall = request.node.callspec.id
    assert fehlend[fall] == [], "die Stelle steht nicht genau einmal da: " + repr(fehlend[fall])
    assert gelesen[fall] != gelesen["echt"]
    assert _befunde_startlog(gelesen[fall]) == befunde


def test_startlog_faelle_vollzaehlig(startlog_gelesen):
    """Jeder Fall ist gelesen, keiner trägt eine Marke (etwa skip), und es sind so viele rote
    und grüne, wie ``_STARTLOG_FALLZAHL`` sagt."""
    gelesen, _ = startlog_gelesen
    namen = [fall.id for fall in _STARTLOG_FAELLE]
    assert len(set(namen)) == len(namen)
    assert list(gelesen) == ["echt"] + namen
    assert [fall.marks for fall in _STARTLOG_FAELLE] == [()] * len(namen)
    assert {"rot": sum(1 for fall in _STARTLOG_FAELLE if fall.values[1]),
            "gruen": sum(1 for fall in _STARTLOG_FAELLE if not fall.values[1])} \
        == _STARTLOG_FALLZAHL


_STUFE = '"--log-level", "error"'


@pytest.mark.parametrize("alt, neu, befund", [
    pytest.param(_STUFE, '"--log-level", "warning"', "kein --log-level error",
                 id="log_level_warning"),
    pytest.param(_STUFE, '"--log-level", "info"', "kein --log-level error", id="log_level_info"),
    pytest.param(_STUFE, _STUFE + "," + _ZEILENENDE + '    "--log-level", "info"',
                 "kein --log-level error", id="log_level_zweimal"),
    pytest.param(_STUFE, _STUFE + "," + _ZEILENENDE + '    "--log-level=warning"',
                 "kein --log-level error", id="log_level_mit_gleichheitszeichen"),
    pytest.param('"--no-access-log",', '', "Zugriffsprotokoll nicht abgeschaltet",
                 id="mit_zugriffsprotokoll"),
    pytest.param('"--no-access-log",', '"--no-access-log", "--access-log",',
                 "Zugriffsprotokoll nicht abgeschaltet", id="zugriffsprotokoll_wieder_an"),
    pytest.param("@($ausLog, $fehlerLog)", "@($ausLog)",
                 "stderr wird nicht vor jedem Start beiseitegelegt", id="ohne_drehen"),
    pytest.param("-RedirectStandardError $fehlerLog", "-RedirectStandardError $ausLog",
                 "stderr geht nicht in uvicorn.err.log", id="stderr_anderswo"),
    pytest.param('"uvicorn.err.log"', '"uvicorn.fehler.log"',
                 "stderr heißt nicht uvicorn.err.log", id="anderer_name"),
])
def test_starterpruefung_schlaegt_an_jeder_stelle_an(alt, neu, befund):
    """Gegenprobe: Jede Prüfung in ``_befunde_starter`` meldet ihre verdorbene Abschrift -
    und nur sie."""
    echt = STARTER.read_text(encoding="utf-8")
    assert echt.count(alt) == 1, "die Stelle steht nicht genau einmal da: " + alt
    verdorben = echt.replace(alt, neu)
    assert _befunde_starter(verdorben) == [befund]


@pytest.mark.parametrize("zusatz", [
    pytest.param('$uvicornArgumente += "--log-level", "info"', id="plus_log_level"),
    pytest.param('$uvicornArgumente += "--access-log"', id="plus_access_log"),
    pytest.param('$uvicornArgumente[-1] = "info"', id="index_zuweisung"),
])
def test_starterpruefung_sieht_die_argumente_hinter_dem_block(zusatz):
    """Gegenprobe zu Fund R4-dp-8: Eine Zeile hinter dem Block, die die Liste ändert, ist ein
    Befund - die Prüfung des Blocks allein sähe sie nicht (dort steht weiter ``error``)."""
    echt = STARTER.read_text(encoding="utf-8")
    anker = "function Schreibe-Start("
    assert echt.count(anker) == 1
    verdorben = echt.replace(anker, zusatz + _ZEILENENDE + anker)
    nummer = verdorben.split(_ZEILENENDE).index(zusatz) + 1
    assert _befunde_starter(verdorben) == [
        "Argumente des Starters: Zeile %d nennt die Argumente: %s" % (nummer, zusatz)]


# Ein Zugang nur für die Probe: Keiner der Werte darf in seite.log stehen.
_PROBENZUGANG = Zugang(host="probehost7.invalid", port=3399, schema="eigen_test",
                       benutzer="probenutzer7", passwort="probekennwort7")


class _AttrappenEngine:
    """Was ``Datenquelle`` von einer Engine braucht: ``connect()`` als Kontextmanager."""

    @contextmanager
    def connect(self):
        yield object()

    def dispose(self) -> None:
        pass


def _richte_eigenes_schema_ein(monkeypatch: pytest.MonkeyPatch, schritte: int) -> None:
    """Der Weg beim Start der Seite: ``Datenquelle.richte_ein`` über ``_sorge_fuer_tabellen``
    und ``_engine`` - mit einer Attrappe statt der Engine und einem ``schema.migriere``, das
    ``schritte`` ausgeführte Schritte meldet. Eine frische Datenquelle je Aufruf, denn eine
    eingerichtete richtet nicht erneut ein."""
    monkeypatch.setattr(schema, "migriere", lambda ziel, jetzt: schritte)
    monkeypatch.setattr(datenbank, "create_engine", lambda *a, **k: _AttrappenEngine())
    quelle = datenbank.Datenquelle(
        zugaenge=lambda: (_PROBENZUGANG.mit_schema("spiel_test"), _PROBENZUGANG))
    try:
        quelle.richte_ein()
    finally:
        quelle.verwirf()


def test_seite_log_und_bibliotheken_log_getrennt_begrenzt_sonst_stderr(tmp_path, monkeypatch):
    """Abschnitt 3 und 8 (Fund R2-betrieb-1): seite.log nimmt nur die Seite, die Warnungen
    der Bibliotheken gehen in eine EIGENE Datei bibliotheken.log - und die rollt wirklich
    (Größe UND ältere Datei über 0; sonst wüchse sie, und "begrenzt" wie "bis neuere
    Meldungen sie ablösen" wären falsch). Lässt sich bibliotheken.log nicht öffnen, hängt
    an der Wurzel nichts. Lässt sich seite.log nicht öffnen, hängt nirgends etwas - auch
    dann nicht, wenn der Ordner beschreibbar ist und bibliotheken.log sich öffnen ließe
    (Fund R3-dp-1): Dann gehen die Warnungen und Fehler der Seite UND der Bibliotheken über
    ``logging.lastResort`` nach stderr, also in die Datei des Webservers.

    Schließt jeden Handler, der an Seite oder Wurzel neu hängt, und prüft, dass beide
    danach wie vorher sind (Notiz probe-hinterlaesst-zustand)."""
    wurzel, seite = logging.getLogger(), logging.getLogger("spielerseite")

    def zustand():
        return list(wurzel.handlers), list(seite.handlers), seite.level, seite.propagate

    def neu(vorher):
        return ([h for h in seite.handlers if h not in vorher[1]],
                [h for h in wurzel.handlers if h not in vorher[0]])

    def raeume(vorher):
        an_seite, an_wurzel = neu(vorher)
        for logger, handler in [(seite, h) for h in an_seite] + [(wurzel, h) for h in an_wurzel]:
            logger.removeHandler(handler)
            handler.close()
        seite.setLevel(vorher[2])
        seite.propagate = vorher[3]

    vorher = zustand()
    try:
        handler = main.richte_protokoll_ein(tmp_path / "seite.log")
        an_seite, an_wurzel = neu(vorher)
        assert an_seite == [handler] and handler not in wurzel.handlers
        assert len(an_wurzel) == 1
        fremde = an_wurzel[0]
        assert isinstance(handler, RotatingFileHandler) and isinstance(fremde, RotatingFileHandler)
        assert Path(fremde.baseFilename) == tmp_path / "bibliotheken.log"
        assert (handler.maxBytes, handler.backupCount) == (main.PROTOKOLL_GROESSE,
                                                           main.PROTOKOLL_VORGAENGER)
        assert fremde.maxBytes == main.BIBLIOTHEKEN_GROESSE > 0
        assert fremde.backupCount == main.BIBLIOTHEKEN_VORGAENGER > 0
        # Das Beispiel des Textes: die Warnung von python_multipart zu Daten nach dem Ende.
        logging.getLogger("python_multipart.multipart").warning("Probe: Bibliothek")
        logging.getLogger("spielerseite.probe").warning("Probe: Seite")
        # Fund R3-dp-4 und R4-dp-9: Das Beispiel "ihre Tabellen angelegt wurden" kommt über
        # den echten Weg als INFO-Zeile an - mit Schema und Zahl, ohne Kennwort, Host und
        # Benutzer des Zugangs; ohne ausgeführten Schritt kommt keine Zeile.
        vorher_log = (tmp_path / "seite.log").read_text(encoding="utf-8")
        _richte_eigenes_schema_ein(monkeypatch, schritte=3)
        seite_log = (tmp_path / "seite.log").read_text(encoding="utf-8")
        assert seite_log.startswith(vorher_log)
        [einrichtung] = seite_log[len(vorher_log):].splitlines()
        assert re.fullmatch(r"\d{4}-\d\d-\d\d \d\d:\d\d:\d\d,\d{3} INFO spielerseite\.datenbank: "
                            r"Eigenes Schema eigen_test: 3 Schritt\(e\) ausgefuehrt", einrichtung)
        for geheim in (_PROBENZUGANG.passwort, _PROBENZUGANG.host, _PROBENZUGANG.benutzer):
            assert geheim not in seite_log, geheim
        _richte_eigenes_schema_ein(monkeypatch, schritte=0)
        assert (tmp_path / "seite.log").read_text(encoding="utf-8") == seite_log
        bibliotheken_log = (tmp_path / "bibliotheken.log").read_text(encoding="utf-8")
        assert "Probe: Seite" in seite_log and "Probe: Bibliothek" not in seite_log
        assert "Probe: Bibliothek" in bibliotheken_log and "Probe: Seite" not in bibliotheken_log
    finally:
        raeume(vorher)
    assert zustand() == vorher

    # bibliotheken.log lässt sich nicht öffnen (ein Ordner an ihrer Stelle): seite.log hängt,
    # an der Wurzel nichts.
    ordner = tmp_path / "ohne_bibliotheken"
    (ordner / "bibliotheken.log").mkdir(parents=True)
    try:
        handler = main.richte_protokoll_ein(ordner / "seite.log")
        assert handler is not None and neu(vorher) == ([handler], [])
    finally:
        raeume(vorher)
    assert zustand() == vorher

    # Der Ordner fehlt (an seiner Stelle eine Datei): nirgends ein Handler.
    (tmp_path / "belegt").write_text("keine Ordner", encoding="utf-8")
    assert main.richte_protokoll_ein(tmp_path / "belegt" / "seite.log") is None
    assert zustand() == vorher

    # Fund R3-dp-1: Der Ordner ist beschreibbar, nur seite.log lässt sich nicht öffnen (ein
    # Ordner an ihrer Stelle). Auch dann hängt nirgends etwas, und bibliotheken.log entsteht
    # nicht - obwohl sie sich öffnen ließe (unten gemessen).
    ordner = tmp_path / "ohne_seite"
    (ordner / "seite.log").mkdir(parents=True)
    try:
        assert main.richte_protokoll_ein(ordner / "seite.log") is None
        assert neu(vorher) == ([], [])
        logging.getLogger("python_multipart.multipart").warning("Probe: Bibliothek")
        assert sorted(p.name for p in ordner.iterdir()) == ["seite.log"]
    finally:
        raeume(vorher)
    assert zustand() == vorher
    (ordner / "bibliotheken.log").write_text("öffenbar", encoding="utf-8")
    assert (ordner / "bibliotheken.log").read_text(encoding="utf-8") == "öffenbar"
    assert logging.lastResort is not None and logging.lastResort.level == logging.WARNING


# --- Naht: der Code beim Spielserver (Plugin) ------------------------------------------------

_PLUGIN = {
    "ablage": "daten/src/main/java/de/freimarken/daten/MariaVerknuepfungen.java",
    "regel": "core/src/main/java/de/freimarken/kern/Verknuepfung.java",
    "raeumung": "paper/src/main/java/de/freimarken/paper/Verknuepfraeumung.java",
    "takt": "paper/src/main/java/de/freimarken/paper/Spielzeitwache.java",
}


def _plugin_quellen() -> dict[str, str]:
    return {name: (WURZEL / "freimarken" / pfad).read_text(encoding="utf-8")
            for name, pfad in _PLUGIN.items()}


def _rumpf(quelle: str, kopf: str) -> str:
    """Die Methode, die mit dieser Zeile beginnt - bis zu ihrer schließenden Klammer auf
    Klassentiefe (vier Leerzeichen), am Muster gesucht und nicht am Nachbarn."""
    anfang = quelle.find(chr(10) + kopf + chr(10))
    ende = quelle.find(chr(10) + "    }" + chr(10), anfang + 1) if anfang >= 0 else -1
    return quelle[anfang:ende] if ende > anfang else ""


def _befunde_plugin(q: dict[str, str]) -> list[str]:
    """Was im Plugin dem Satz "Code beim Minecraft-Server" in Abschnitt 8 widerspricht.

    Der Satz sagt: ersetzt beim nächsten /verknuepfen desselben Spielers, sonst gelöscht
    beim ersten Aufräumen nach Ablauf; aufgeräumt wird einmal am Tag und nach jedem
    Start, nur solange der Server läuft.
    """
    befunde = []
    ablage = q["ablage"]
    if not re.search(r'LOESCHEN_JE_SPIELER =\s*"DELETE FROM verknuepfcodes WHERE spieler = \?";',
                     ablage):
        befunde.append("ablage: kein DELETE je Spieler")
    if not re.search(r'RAEUMEN = "DELETE FROM verknuepfcodes WHERE gilt_bis <= \?";', ablage):
        befunde.append("ablage: kein DELETE nach Ablauf")
    ersetze = _rumpf(ablage, "    public void ersetze(Verknuepfeintrag eintrag) {")
    weg = ersetze.find("prepareStatement(LOESCHEN_JE_SPIELER)")
    if not 0 <= weg < ersetze.find("prepareStatement(EINFUEGEN)"):
        befunde.append("ablage: der neue Code ersetzt den alten nicht")
    raeumen = _rumpf(ablage, "    public int raeumeAb(Instant jetzt) {")
    if "prepareStatement(RAEUMEN)" not in raeumen:
        befunde.append("ablage: das Aufräumen löscht nicht nach Ablauf")
    stelle_aus = _rumpf(q["regel"],
                        "    public Ausstellung stelleAus(UUID spieler, Instant jetzt) {")
    if "ablage.ersetze(" not in stelle_aus:
        befunde.append("regel: /verknuepfen ersetzt nicht")
    raeumung = q["raeumung"]
    im_takt = _rumpf(raeumung, "    Ergebnis imTakt() {")
    if not (re.search(r"LocalDate heute = Tagesgrenze\.tagVon\(", im_takt)
            and re.search(r"if \(heute\.equals\(zuletzt\)\) \{\s*return Ergebnis\.nichtsZuTun\(\);",
                          im_takt)
            and "raeume(jetzt)" in im_takt):
        befunde.append("raeumung: nicht einmal am Tag")
    # Der Merker lebt nur im Arbeitsspeicher, ohne Startwert, und nur imTakt setzt ihn:
    # Darum räumt der erste Takt nach jedem Start.
    if not (re.search(r"^    private LocalDate zuletzt;$", raeumung, re.M)
            and len(re.findall(r"\bzuletzt\s*=(?!=)", raeumung)) == 1
            and "zuletzt = heute;" in im_takt):
        befunde.append("raeumung: nicht nach jedem Start")
    takt = q["takt"]
    # Seit H49 (Spielzeit-Zwischenstand) ruft der Zeitgeber teilschlag, und jeder
    # teile-te Teilschlag ist der volle schlag() - derselbe Zeitgeber, derselbe Faden.
    starte = _rumpf(takt, "    void starte() {")
    teil = _rumpf(takt, "    private void teilschlag() {")
    zeitgeber_schlaegt = (".runTaskTimer(plugin, this::schlag" in starte
                          or (".runTaskTimer(plugin, this::teilschlag" in starte
                              and (chr(10) + "        schlag();") in teil))
    if not ("verknuepfraeumung.imTakt();" in _rumpf(takt, "    private void schlag() {")
            and zeitgeber_schlaegt
            and "zeitgeber.cancel();" in _rumpf(takt, "    void beende() {")):
        befunde.append("takt: nicht im Takt des laufenden Servers")
    return befunde


def test_code_beim_spielserver_wie_das_plugin_ihn_ersetzt_und_raeumt():
    """N-datenschutz-1, zweiter Teil: Abschnitt 8 nennt die Speicherdauer der Prüfsumme beim
    Spielserver so, wie das Plugin sie hält - und nicht "täglich" allein, denn der Lauf
    hängt am Spielzeittakt und läuft nur mit dem Server."""
    assert _befunde_plugin(_plugin_quellen()) == []
    speicherdauer = _abschnitte(_seite())[8]
    for satz in ("Code beim Minecraft-Server: Die Prüfsumme, die der Server mit Ihrer "
                 "Minecraft-Kennung ablegt (Abschnitt 5), ersetzt er, sobald Sie mit "
                 "/verknuepfen einen neuen Code anfordern; sonst löscht er sie beim ersten "
                 "Aufräumen nach Ablauf des Codes.",
                 "Er räumt einmal am Tag und nach jedem Start auf, aber nur, solange er "
                 "läuft."):
        assert satz in speicherdauer, satz


@pytest.mark.parametrize("datei, alt, neu, befund", [
    pytest.param("ablage", "WHERE spieler = ?", "WHERE code_hash = ?",
                 "ablage: kein DELETE je Spieler", id="loeschen_je_hash"),
    pytest.param("ablage", "WHERE gilt_bis <= ?", "WHERE ausgestellt_am <= ?",
                 "ablage: kein DELETE nach Ablauf", id="raeumen_nach_ausstellung"),
    pytest.param("ablage", "c.prepareStatement(LOESCHEN_JE_SPIELER)",
                 "c.prepareStatement(JE_SPIELER)",
                 "ablage: der neue Code ersetzt den alten nicht", id="ersetze_ohne_loeschen"),
    pytest.param("ablage", "datenbank.verbindung().prepareStatement(RAEUMEN)",
                 "datenbank.verbindung().prepareStatement(JE_HASH)",
                 "ablage: das Aufräumen löscht nicht nach Ablauf", id="raeumt_nicht"),
    pytest.param("regel", "ablage.ersetze(", "ablage.lege(",
                 "regel: /verknuepfen ersetzt nicht", id="stelle_aus_ohne_ersetzen"),
    pytest.param("raeumung", "if (heute.equals(zuletzt)) {", "if (heute == null) {",
                 "raeumung: nicht einmal am Tag", id="ohne_tagesschranke"),
    pytest.param("raeumung", "    private LocalDate zuletzt;",
                 "    private LocalDate zuletzt = LocalDate.MIN;",
                 "raeumung: nicht nach jedem Start", id="merker_mit_startwert"),
    pytest.param("takt", "                verknuepfraeumung.imTakt();", "",
                 "takt: nicht im Takt des laufenden Servers", id="nicht_im_takt"),
    pytest.param("takt", "        teilschlag = 0;" + chr(10) + "        schlag();",
                 "        teilschlag = 0;",
                 "takt: nicht im Takt des laufenden Servers", id="teilschlag_ohne_schlag"),
])
def test_pluginpruefung_schlaegt_an_jeder_stelle_an(datei, alt, neu, befund):
    """Gegenprobe: Jede Prüfung in ``_befunde_plugin`` meldet ihre verdorbene Abschrift -
    und nur sie."""
    quellen = _plugin_quellen()
    verdorben = quellen[datei].replace(alt, neu)
    assert verdorben != quellen[datei], "die Abschrift ist nicht verdorben: " + alt
    assert _befunde_plugin({**quellen, datei: verdorben}) == [befund]


def test_cookie_lebt_so_lange_wie_der_text_sagt():
    """Fund datenschutz/S3: Max-Age des Cookies ist die Höchstdauer, und die nennt der Text."""
    a = baue(sitzung_leerlauf_tage=9, sitzung_hoechstdauer_tage=33)
    antwort = RedirectResponse("/")
    a.laufzeit.sitzungen.setze_cookie(antwort, neues_token())
    kopf = antwort.headers["set-cookie"]
    assert kopf.startswith(COOKIE + "=")
    assert "Max-Age=" + str(33 * 86400) in kopf
    text = _text(a.client.get("/datenschutz").text)
    assert "Das Sitzungscookie behält Ihr Browser bis zu 33 Tage ab der Anmeldung." in text
    assert "ist das Cookie danach wirkungslos" in text


def test_bremse_merkt_bei_ipv6_nur_das_netz_das_der_text_nennt():
    netz = bremse.schluessel("2001:db8:1:2:3:4:5:6")
    assert netz.endswith("/" + str(bremse.IPV6_PRAEFIX)) and "3:4:5:6" not in netz
    assert "das /" + str(bremse.IPV6_PRAEFIX) + "-Netz" in _text(_seite())


def test_oeffentliche_listen_vollstaendig_und_der_kennungsanfang():
    """Fund datenschutz/S7: die Stadtseite ganz, und ohne Namen der Anfang der Kennung."""
    angezeigt = anzeigename(SPIELER_A, None)
    assert 0 < len(angezeigt) < len(SPIELER_A) and SPIELER_A.startswith(angezeigt)
    daten = _abschnitte(_seite())[6]
    for satz in ("die Bannliste mit Spielername, Grund und Zeitraum des Banns",
                 "die Teamliste mit Spielernamen und Aufgabe",
                 "Punkte und Stufe der Inseln in Wolkenwerder",
                 "das Städteverzeichnis mit Name, Besitzer und Gründungsdatum jeder Stadt",
                 "je Stadt eine Seite mit Besitzer, Gründungsdatum und den Regeln der Stadt",
                 "mit jedem Bürger und der Zahl seiner Grundstücke dort",
                 "mit den freien Grundstücken samt Größe, Preis und anbietendem Spieler",
                 "die Termine des Teams mit der Zahl der Anmeldungen und, nach dem Termin, den "
                 "Gewinnern mit Spielernamen und Preis; dazu die letzten Sieger des "
                 "Angelwettbewerbs mit Spielernamen und Punkten;",
                 "die Chronik mit Gründung und Auflösung von Freistädten, gelaufenen Terminen "
                 "und Bestleistungen, diese mit Spielernamen und Punkten;",
                 "der Wirtschaftsbericht mit Wochensummen, die mehrere Spieler zusammenfassen, "
                 "und mittleren Preisen aus den Kistenshops – ohne einzelne Konten und ohne "
                 "Namen;",
                 "auf der Startseite nur zwei Zahlen",
                 "Ist ein Spielername noch nicht bekannt, erscheint stattdessen der Anfang "
                 "seiner Minecraft-Kennung."):
        assert satz in daten, satz


def test_widerspruch_gegen_den_namen_hat_seinen_schalter():
    """Was Abschnitt 11 zusagt, tut namen_ausgeblendet (test_kalender hält es auf jeder Seite)."""
    abschnitte = _abschnitte(_seite())
    assert (
        "Nach einem Widerspruch gegen die Nennung Ihres Spielernamens zeigen die Ranglisten, das "
        "Städteverzeichnis, die Stadtseiten, die Termine und die Chronik statt des Namens "
        "„" + AUSGEBLENDET + "“, ohne Abzeichen. Für die Bann- und die Teamliste und für die "
        "Live-Karte (Abschnitt 7) gilt das nicht."
    ) in abschnitte[11]
    assert "namen_ausgeblendet" in Einstellungen.model_fields
    assert ("Auf Wunsch entfernt der Betreiber einen Eintrag oder einen Termin oder blendet Ihren "
            "Namen aus (Abschnitt 11).") in abschnitte[8]


# --- Shop und Bestellungen (Plan 12b.7) -------------------------------------------------------

def test_shop_abschnitt_steht_hinten_und_nennt_was_der_vertrag_verlangt():
    """Abschnitt 14 HINTEN, damit die gepinnten Nummern 1 bis 13 bleiben (15, der
    Entbannungsantrag, kam danach - ebenfalls hinten)."""
    abschnitte = _abschnitte(_seite())
    assert sorted(abschnitte) == list(range(1, 16))
    shop = abschnitte[14]
    assert shop.startswith("Shop und Bestellungen")
    for satz in (
            "eine Bestellnummer, Ihr Konto und, wenn verknüpft, Ihre Minecraft-Kennung (UUID), "
            "Kennung und Spielername des Empfängers (bei einem Geschenk der des Beschenkten, sonst "
            "Ihre), der Artikel mit Inhalt und Preis, die bestätigte Mailadresse Ihres Kontos, der "
            "Zeitpunkt der Bestellung, die Fassung der Vertragsbedingungen",
            # Gastkauf und Geschenke (24.12.2026)
            "der Absender (Ihr Spielername oder ein freier Name; bei „anonym“ keiner), Ihr Gruß",
            "Ihre Mailadresse und die Bestellnummer erfährt der Beschenkte nie.",
            "Ihre Bestätigungen (Beginn vor Ablauf der Widerrufsfrist",
            "Rechtsgrundlage ist Art. 6 Abs. 1 lit. b DSGVO",
            "ntfy bekommt dabei nur Bestellnummer, Art und Betrag – keine Mailadresse, keinen "
            "Namen, keine Kennung und keinen Code.",
            "als eigener Verantwortlicher",
            "Auftragsverarbeiter nach Art. 28 DSGVO",
            "öffentlich in den Ranglisten, im Städteverzeichnis und auf den Stadtseiten",
            "Das Abzeichen ist Teil der Leistung",
            "Rechtsgrundlage ist Art. 6 Abs. 1 lit. f DSGVO",
            "Art. 6 Abs. 1 lit. c DSGVO in Verbindung mit § 147 AO",
            "das gilt auch, wenn sie danach storniert wurde",
            "die Seite löscht sie 40 Tage nach der Stornierung",
            # m2-F1: Nach dem Aufgeben der Stornomail zählt die Frist der Kopie ab dem
            # letzten Versuch (app/services/shop_takt_service._raeume_auf).
            "gelingt das auch nach mehreren Versuchen nicht, zählt die Frist ab dem letzten "
            "Versuch."):
        assert satz in shop, satz
    # Die zwei Sätze, die mit dem Shop falsch geworden wären, sind berichtigt.
    assert "keine Mailadresse." not in abschnitte[2]
    assert ("Eine Mailadresse verlangt sie für ein Konto (Abschnitt 5), für eine Bestellung im "
            "Shop und für einen Widerruf oder eine Kündigung (Abschnitt 14).") in abschnitte[2]
    assert not abschnitte[9].startswith("Empfänger und Drittländer Die Seite gibt keine Daten")
    # Das Abzeichen steht auch bei den öffentlichen Listen und im Profil.
    assert "das Abzeichen einer laufenden Mitgliedschaft (Abschnitt 14)" in abschnitte[6]
    assert "Shop und Bestellungen: wie in Abschnitt 14 beschrieben." in abschnitte[8]
    assert "Entbannungsantrag: wie in Abschnitt 15 beschrieben." in abschnitte[8]
    assert abschnitte[15].startswith("Entbannungsantrag")
    assert "Stand: 24.12.2026" in _text(_seite())


def test_gastkauf_steht_erst_da_wenn_die_agb_ihn_erlauben(monkeypatch):
    from spielerseite import shop
    from spielerseite.tests.shophilfen import EINSTELLUNGEN

    for gesperrt in (False, True):
        a = baue()
        a.quelle.eigen.lege("shop_einstellungen", EINSTELLUNGEN)
        monkeypatch.setattr(shop, "FASSUNGEN_NUR_VERKNUEPFT",
                            frozenset({EINSTELLUNGEN["fassung"]} if gesperrt else ()))
        text = _abschnitte(a.client.get("/datenschutz").text)[14]
        assert ("Als Gast bestätigen Sie nur Ihre Mailadresse" in text) is not gesperrt
        assert ("mit verknüpftem Minecraft-Konto" in text) is gesperrt


def test_beim_geschenk_traegt_lit_f_mit_widerspruch():
    """seite-4: Der Beschenkte ist nicht Vertragspartner - für seine Kennung, seinen Namen
    und sein Abzeichen trägt lit. b nicht. Genannt wird lit. f mit dem Widerspruch aus
    Abschnitt 11; zugesagt wird nur, was es gibt: Das Ausblenden ist die Einstellung
    abzeichen_ausgeblendet (nD-3; was sie bewirkt, hält test_rechtstexte)."""
    abschnitte = _abschnitte(_seite())
    shop = abschnitte[14]
    for satz in (
            "Bei einem Geschenk ist der Beschenkte nicht Vertragspartner: Seine Kennung und "
            "seinen Spielernamen verarbeitet die Seite nach Art. 6 Abs. 1 lit. f DSGVO, das "
            "berechtigte Interesse ist, das Geschenk des Käufers zu erfüllen. Der Beschenkte "
            "kann dem widersprechen (Abschnitt 11, per Mail an den Betreiber).",
            "Das Abzeichen ist Teil der Leistung (Art. 6 Abs. 1 lit. b DSGVO). Bei einem "
            "Geschenk trägt es der Beschenkte; für ihn ist die Rechtsgrundlage Art. 6 Abs. 1 "
            "lit. f DSGVO, das berechtigte Interesse ist, das Geschenk des Käufers zu "
            "erfüllen. Widerspricht er (Abschnitt 11, per Mail an den Betreiber), trägt der "
            "Betreiber seine Kennung in die Einstellungen der Seite ein; danach erscheint "
            "sein Abzeichen nicht mehr öffentlich."):
        assert satz in shop, satz
    assert "lit. b DSGVO); bei einem Geschenk trägt es der Beschenkte" not in shop
    assert "von Hand aus" not in shop and "Schalter" not in shop
    assert "abzeichen_ausgeblendet" in Einstellungen.model_fields
    # Der Verweis zeigt auf etwas, das dort steht.
    assert abschnitte[11].startswith("Ihre Rechte")
    assert ("Einer Verarbeitung, die auf Art. 6 Abs. 1 lit. f DSGVO beruht, können Sie aus "
            "Gründen, die sich aus Ihrer besonderen Situation ergeben, jederzeit "
            "widersprechen") in abschnitte[11]


def test_shop_saetze_haengen_an_ihren_stellen_im_code():
    """Was Abschnitt 14 über die Seite sagt, tut ihr Code: die Grenze offener Bestellungen im
    Anlegesatz, keine Löschung bezahlter, die Vorbelegung der Mail, und das Löschen im Takt."""
    from spielerseite import shop
    assert "< e.max_offene" in shop.EIGEN_BESTELLUNG_ANLEGEN
    assert "t.bezahlt_am IS NULL" in shop.EIGEN_STORNIERTE_LOESCHEN
    assert "t.zustand = 'storniert'" in shop.EIGEN_STORNIERTE_LOESCHEN
    assert "AS mail" not in shop.EIGEN_BESTELLUNG_ANLEGEN and not hasattr(shop, "EIGEN_LETZTE_MAIL")
    takt = (PAKET / "aufraeumen.py").read_text(encoding="utf-8")
    assert "raeume_stornierte_auf, laufzeit.quelle, laufzeit.uhr," in takt
    assert "laufzeit.einstellungen.stornierte_loeschen_tage)" in takt
    assert '_einmal("der stornierten Bestellungen", stornierte, im_faden=True)' in takt
