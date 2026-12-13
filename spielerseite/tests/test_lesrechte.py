"""Die Leseliste (``lesrechte.json``) gegen jeden Lesesatz der Seite - in beiden Richtungen.

Aus der Liste baut der Betrieb die GRANT-Sätze. Liest ein Satz eine Spalte, die nicht in
der Liste steht, scheitert er im Betrieb mit "SELECT command denied"; steht eine Spalte in
der Liste, die nie gelesen wird, hat der Benutzer der Seite ein Recht, das er nicht braucht.
"""
from __future__ import annotations

import json
import re

import pytest

from spielerseite import lesrechte
from spielerseite.einstellungen import WURZEL
from spielerseite.tests.hilfen import sql_konstanten
from spielerseite.tests.sqlzerlegung import Unzerlegbar, zerlege, zerlege_woerter
from spielerseite.tests.test_grenzen import ERWARTETE_SQL

# Plan 12b.6 und Auftrag: diese Tabellen NIE, und bei strafen und team diese Spalten nie.
# Eine eigene Liste hier, nicht aus lesrechte.json gelesen - sonst prüfte die Liste sich selbst.
# kistenshop seit 11.12.2026 (B40, Markt von außen; Nutzer 12.12.) nur noch spaltenweise: nie die
# Kistenstelle, nie der Warenname - und die Freigaben (kistenshop_freigabe) gar nicht.
NIE_TABELLEN = {"abholfach", "blockbuch", "kistenshop_freigabe", "ladenmiete",
                "buchungen", "goldbuchungen"}
NIE_SPALTEN = {"strafen": {"von_wem", "aufgehoben_von", "aufhebungsgrund"},
               "team": {"vergeben_am", "vergeber"},
               "kistenshop": {"kiste_x", "kiste_y", "kiste_z", "warenname"},
               "termine": {"angelegt_von"},
               "termin_preise": {"vergeben_von"},
               # Das Brett nennt im Spiel keinen Geber - die Seite auch nicht (auftragsbrett.py).
               # "vermerk" und "grund" heißen anderswo lesbare Spalten (meldungen, strafen) -
               # gegen auftraege und gedenken hält sie test_auftragsbrett.py einzeln.
               "auftraege": {"geber", "nehmer", "entschieden_von", "gebuehr", "rest",
                             "geber_ungelesen", "nehmer_ungelesen"},
               # Wer entschied und warum abgelehnt wurde, ist Sache des Teams und des Stifters.
               "gedenken": {"entschieden_von", "preis", "platz"},
               "hausmiete": {"kaution", "version"},
               "mitglied_einstellung": {"abzeichen", "erinnert_am"}}


def _saetze() -> dict[str, str]:
    saetze = {}
    for name, satz in sql_konstanten("SQL_").items():
        saetze[name] = satz.format(platzhalter=":k0, :k1") if "{platzhalter}" in satz else satz
    return saetze


def _gelesen() -> dict[str, set[str]]:
    gelesen: dict[str, set[str]] = {}
    for name, satz in _saetze().items():
        for tabelle, spalte in zerlege(satz).spalten:
            gelesen.setdefault(tabelle, set()).add(spalte)
    return gelesen


# --- der Zerleger selbst: jede Gestalt einmal -------------------------------------------

GESTALTEN = [
    ("nur FROM, ohne Präfix",
     "SELECT a, b FROM t WHERE c = :x ORDER BY a LIMIT :grenze",
     {("t", "a"), ("t", "b"), ("t", "c")}),
    ("Tabellenpräfix ohne Alias",
     "SELECT t.a FROM t WHERE t.b IS NULL",
     {("t", "a"), ("t", "b")}),
    ("JOIN mit Alias ohne AS, Bedingung im ON",
     "SELECT x.a, y.b FROM t1 x JOIN t2 y ON y.k = x.k",
     {("t1", "a"), ("t2", "b"), ("t2", "k"), ("t1", "k")}),
    ("LEFT JOIN mit AS",
     "SELECT x.a FROM t1 AS x LEFT JOIN t2 AS y ON y.k = x.id WHERE y.z > 0",
     {("t1", "a"), ("t2", "k"), ("t1", "id"), ("t2", "z")}),
    ("Unterabfrage in der Spaltenliste mit Bezug nach aussen",
     "SELECT p.id, (SELECT COUNT(h.pid) FROM h1 h WHERE h.pid = p.id) AS stufe FROM p1 p",
     {("p1", "id"), ("h1", "pid")}),
    ("Unterabfrage im WHERE (NOT IN)",
     "SELECT k.s FROM k1 k WHERE k.s NOT IN (SELECT q.kasse FROM q1 q WHERE q.kasse IS NOT NULL)",
     {("k1", "s"), ("q1", "kasse")}),
    ("Ergebnisname zählt in ORDER BY und HAVING nicht als Spalte",
     "SELECT s, SUM(v) AS wert FROM t GROUP BY s HAVING wert > 0 ORDER BY wert DESC, s",
     {("t", "s"), ("t", "v")}),
    ("Dasselbe Wort im WHERE IST eine Spalte",
     "SELECT a AS b FROM t WHERE b = 1",
     {("t", "a"), ("t", "b")}),
    ("Text und Platzhalter sind keine Spalten",
     "SELECT a FROM t WHERE art = 'BANN' AND z > :jetzt",
     {("t", "a"), ("t", "art"), ("t", "z")}),
    ("CASE und Funktionen",
     "SELECT COALESCE(SUM(CASE WHEN tag = :h THEN sek END), 0) AS heute FROM t",
     {("t", "tag"), ("t", "sek")}),
    ("derselbe Alias in zwei Unterabfragen für dieselbe Tabelle",
     "SELECT s.id, (SELECT COUNT(a.id) FROM g1 a WHERE a.sid = s.id) AS n, "
     "(SELECT MIN(a.preis) FROM g1 a WHERE a.sid = s.id) AS m FROM s1 s",
     {("s1", "id"), ("g1", "id"), ("g1", "sid"), ("g1", "preis")}),
]


@pytest.mark.parametrize("satz, erwartet", [(g[1], g[2]) for g in GESTALTEN],
                         ids=[g[0] for g in GESTALTEN])
def test_zerleger_trifft_jede_gestalt(satz, erwartet):
    assert zerlege(satz).spalten == erwartet


VERSTOESSE = [
    ("Spalte ohne Alias bei zwei Tabellen", "SELECT a FROM t1 x JOIN t2 y ON y.k = x.k",
     "ohne Alias"),
    ("unbekannter Alias", "SELECT z.a FROM t1 x", "Unbekannter Alias"),
    ("SELECT *", "SELECT * FROM t", "jede Spalte"),
    ("COUNT(*)", "SELECT COUNT(*) AS n FROM t", "jede Spalte"),
    ("x.* bei zwei Tabellen", "SELECT x.* FROM t1 x JOIN t2 y ON y.k = x.k", "keine Spalte"),
    ("Komma-Verbund", "SELECT x.a FROM t1 x, t2 y", "Komma"),
    ("abgeleitete Tabelle", "SELECT d.a FROM (SELECT a FROM t) d", "Abgeleitete"),
    ("Schemaname", "SELECT a FROM freimarken.t", "Schemaname"),
    ("Alias für zwei Tabellen", "SELECT a.x FROM t1 a JOIN t2 a ON a.k = a.k", "zwei Tabellen"),
    ("Ergebnisname ohne AS bei zwei Tabellen",
     "SELECT COUNT(x.a) zahl FROM t1 x JOIN t2 y ON y.k = x.k", "ohne Alias"),
]


@pytest.mark.parametrize("satz, grund", [(v[1], v[2]) for v in VERSTOESSE],
                         ids=[v[0] for v in VERSTOESSE])
def test_zerleger_weist_unklare_saetze_ab(satz, grund):
    with pytest.raises(Unzerlegbar, match=grund):
        zerlege(satz)


# --- die Liste gegen die Sätze -----------------------------------------------------------

def test_jeder_lesesatz_wird_zerlegt():
    saetze = _saetze()
    # Gegen die NAMEN und gegen die ZAHL - eine Tafel, die nichts sieht, wäre sonst grün.
    assert set(saetze) == ERWARTETE_SQL
    # Y47-B: 60 - chronik.SQL_CHRONIK_SIEGE (die Siege mit eigener Grenze).
    assert len(saetze) == 60
    gestalten = {"JOIN": 0, "Unterabfrage": 0, "mehrere Tabellen": 0}
    for satz in saetze.values():
        z = zerlege(satz)
        assert z.spalten, satz
        gestalten["JOIN"] += " JOIN " in satz
        gestalten["Unterabfrage"] += "(SELECT " in satz
        gestalten["mehrere Tabellen"] += len(z.tabellen) > 1
    # Die Gestalten, die der Zerleger oben einzeln zeigt, kommen in den echten Sätzen vor.
    # termine.SQL_TERMINE (Unterabfrage) und SQL_TERMIN_PREISE (JOIN) sind die neuesten.
    # 41c: profil.SQL_EHE (JOIN) und staedte.SQL_STADT_BUENDNIS (JOIN und Unterabfrage).
    # 42j: staedte.SQL_STAEDTE_BUENDNIS (JOIN, zwei Tabellen) - der Bündnisname je Stadt,
    # aus SQL_STAEDTE herausgezogen; dessen Unterabfrage auf buendnis_mitglied fiel weg.
    assert gestalten == {"JOIN": 10, "Unterabfrage": 8, "mehrere Tabellen": 15}


def test_nichts_wird_gelesen_was_nicht_in_der_liste_steht():
    liste = lesrechte.lade()
    fehlt = sorted(t + "." + s for t, spalten in _gelesen().items() for s in spalten
                   if s not in liste.get(t, ()))
    assert fehlt == []


def test_nichts_steht_in_der_liste_was_nicht_gelesen_wird():
    gelesen = _gelesen()
    zuviel = sorted(t + "." + s for t, spalten in lesrechte.lade().items() for s in spalten
                    if s not in gelesen.get(t, set()))
    assert zuviel == []
    assert set(lesrechte.lade()) == set(gelesen)


def test_jede_spalte_der_liste_legt_das_plugin_an():
    """Gegen die Schemaschritte im Quelltext - ``test_echtes_probenschema`` braucht MariaDB."""
    text = (WURZEL / "freimarken" / "daten" / "src" / "main" / "java" / "de" / "freimarken"
            / "daten" / "Datenbank.java").read_text(encoding="utf-8")
    angelegt: dict[str, set[str]] = {}
    for schritt in text.split('"""')[1::2]:
        kopf = re.match(r"\s*(?:CREATE TABLE(?: IF NOT EXISTS)?|ALTER TABLE) ([a-z_]+)", schritt)
        if kopf:
            angelegt.setdefault(kopf[1], set()).update(re.findall(
                r"^ +(?:ADD COLUMN IF NOT EXISTS )?([a-z_]+)\b", schritt, re.M))
    fehlt = sorted(t + "." + s for t, spalten in lesrechte.lade().items() for s in spalten
                   if s not in angelegt.get(t, set()))
    assert fehlt == []


def test_gesperrte_tabellen_und_spalten_fehlen_in_der_liste():
    liste = lesrechte.lade()
    assert not NIE_TABELLEN & set(liste)
    for tabelle, verboten in NIE_SPALTEN.items():
        assert tabelle in liste, tabelle          # sonst prüfte die Zeile darunter nichts
        assert not verboten & set(liste[tabelle]), tabelle


def test_kein_satz_nennt_eine_gesperrte_spalte_oder_tabelle():
    """Unabhängig vom Zerleger: die Wörter jedes Satzes, roh durchsucht."""
    verboten = NIE_TABELLEN | {s for spalten in NIE_SPALTEN.values() for s in spalten}
    treffer, gelesen = [], 0
    for name, satz in _saetze().items():
        woerter = {text.lower() for art, text in zerlege_woerter(satz) if art == "wort"}
        gelesen += 1
        treffer += [name + ": " + w for w in sorted(woerter & verboten)]
    assert treffer == []
    assert gelesen == 60


# --- die Datei selbst ---------------------------------------------------------------------

def test_datei_ist_einfaches_json_fuer_powershell():
    roh = lesrechte.DATEI.read_bytes()
    # Nur ASCII: Windows PowerShell 5.1 liest eine Datei ohne Angabe als ANSI, und ein
    # Umlaut käme dort verstümmelt an. Kein BOM, keine CR.
    assert roh == roh.decode("ascii").encode("ascii")
    assert b"\r" not in roh
    daten = json.loads(roh)
    assert set(daten) == {"zweck", "tabellen"}
    assert list(daten["tabellen"]) == sorted(daten["tabellen"])
    for spalten in daten["tabellen"].values():
        assert spalten == sorted(spalten)


@pytest.mark.parametrize("inhalt, grund", [
    ('{"tabellen": {}}', "leer"),
    ('{"tabellen": {"Kassen": ["mark"]}}', "kein Tabellenname"),
    ('{"tabellen": {"kassen": ["mark", "mark"]}}', "doppelt"),
    ('{"tabellen": {"kassen": []}}', "Namensliste"),
    ('{"tabellen": {"kassen": ["mark; DROP"]}}', "Namensliste"),
])
def test_lade_weist_kaputte_listen_ab(tmp_path, inhalt, grund):
    datei = tmp_path / "lesrechte.json"
    datei.write_text(inhalt, encoding="utf-8")
    with pytest.raises(ValueError, match=grund):
        lesrechte.lade(datei)


def test_namen_sind_nur_kleine_woerter():
    # Daraus entstehen GRANT-Sätze: Ein Name mit Sonderzeichen wäre dort Text im Satz.
    for tabelle, spalten in lesrechte.lade().items():
        for name in (tabelle, *spalten):
            assert re.fullmatch(r"[a-z][a-z0-9_]*", name), name
