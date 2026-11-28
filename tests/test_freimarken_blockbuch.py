"""Die Blockbuchseite des Managers: was gefragt wird und was NICHT gefragt wird.

Die tragende Probe dieser Datei ist ``test_ein_unbekannter_name_sucht_gar_nicht``.
Alle anderen pruefen, dass die richtige Frage gestellt wird; jene prueft, dass bei
einem unaufloesbaren Namen KEINE gestellt wird. Ohne sie faellt die Bedingung
``spieler = :spieler`` weg, und die Seite zeigte die neuesten Zeilen ALLER Spieler
unter der Ueberschrift einer Suche nach einem einzelnen - die schlimmste Form einer
falschen Auskunft, die ein Blockbuch geben kann.
"""
from __future__ import annotations

from datetime import datetime, timedelta, timezone

import pytest

from app.services import freimarken_blockbuch_service as bb


def _server(tmp_path, *, slug="bb", port=25800):
    from app.models.server import Server

    basis = tmp_path / slug
    (basis / "plugins" / "Freimarken").mkdir(parents=True, exist_ok=True)
    return Server(name=slug, slug=slug, server_type="paper", mc_version="26.3",
                  base_path=str(basis), port=port, status="stopped",
                  start_mode="command", start_command="java -jar server.jar",
                  freimarken_enabled=True)


def _mit_namen(server, kennung, name):
    """Eine Weissliste schreiben - dort stehen Kennung und Name nebeneinander."""
    import json
    from pathlib import Path

    datei = Path(str(server.base_path)) / "whitelist.json"
    datei.write_text(json.dumps([{"uuid": kennung, "name": name}]),
                     encoding="utf-8")


def _horch(monkeypatch, zeilen=None, *, welten=("freimarken:marktstadt",),
           taten=("setzen", "abbauen")):
    """``frage`` ersetzen und MITSCHREIBEN, was gefragt wurde.

    Die Mitschrift ist der Zweck: Was die Seite anzeigt, laesst sich auch mit einer
    falschen Abfrage richtig aussehen lassen. Geprueft wird darum die FRAGE.

    Mitgeschrieben wird VOR dem Antworten - eine Attrappe, die erst danach notiert,
    sieht einen werfenden Aufruf nicht.
    """
    from app.services import freimarken_db_service as fdb
    from app.services import freimarken_spieldaten_service as sp

    mitschrift: list[tuple[str, dict]] = []

    def gefaelscht(server, sql, werte=None, *, grenze=500):
        eine = " ".join(sql.split())
        # Die GRENZE des Lesers kommt mit in die Mitschrift: Sie ist die zweite
        # Zahl, die neben der des SQL steht, und zwei Zahlen fuer dieselbe Sache
        # laufen auseinander, wenn niemand sie aneinanderbindet.
        mitschrift.append((eine, dict(werte or {}), grenze))
        if eine.startswith("SELECT DISTINCT welt"):
            return [{"welt": w} for w in welten]
        if eine.startswith("SELECT DISTINCT tat"):
            return [{"tat": t} for t in taten]
        if eine.startswith("SELECT id, zeitpunkt, spieler"):
            return list(zeilen or [])
        raise AssertionError("Unerwartete Abfrage: " + eine[:110])

    monkeypatch.setattr(fdb, "frage", gefaelscht)
    monkeypatch.setattr(bb.fdb, "frage", gefaelscht)
    monkeypatch.setattr(sp.fdb, "frage", gefaelscht)
    return mitschrift


def _hauptfragen(mitschrift):
    """(sql, werte) der Hauptabfragen - die Lesegrenze holt _lesegrenzen."""
    return [(sql, werte) for sql, werte, _ in mitschrift
            if sql.startswith("SELECT id, zeitpunkt, spieler")]


def _lesegrenzen(mitschrift):
    return [grenze for sql, _, grenze in mitschrift
            if sql.startswith("SELECT id, zeitpunkt, spieler")]


def _zeile(nummer, *, wann=None, spieler="aaaaaaaa-1111-4111-8111-111111111111",
           welt="freimarken:marktstadt", x=10, y=64, z=20, tat="abbauen",
           gelungen=1, block="stone"):
    return {"id": nummer,
            "zeitpunkt": wann or datetime(2026, 11, 28, 10, 0, tzinfo=timezone.utc),
            "spieler": spieler, "welt": welt, "x": x, "y": y, "z": z,
            "tat": tat, "gelungen": gelungen, "block": block}


# ------------------------------------------------ Die Kennung und ihr Rueckfall

def test_ein_unbekannter_name_sucht_gar_nicht(monkeypatch, tmp_path):
    """DIE TRAGENDE PROBE: Ohne Kennung wird keine Hauptabfrage gestellt.

    Faellt der Riegel, bleibt die Bedingung ``spieler = :spieler`` weg - und die
    Seite zeigt die neuesten Zeilen ALLER Spieler unter der Ueberschrift einer Suche
    nach einem einzelnen. Darum werden drei Dinge geprueft: dass es gesagt wird, dass
    nichts zurueckkommt, und dass gar nicht gefragt wurde.
    """
    server = _server(tmp_path)
    mitschrift = _horch(monkeypatch, [_zeile(1), _zeile(2)])

    stand = bb.stand(server, spieler="Niemand")

    assert stand["unaufloesbar"] is True
    assert stand["zeilen"] == []
    assert stand["klagen"], "die Seite muss SAGEN, warum nichts kommt"
    assert "kennt dieser Server nicht" in stand["klagen"][0]
    # UND GAR NICHT GEFRAGT. Ohne diese Zeile waere die Probe auch gruen, wenn die
    # Abfrage ohne Spielerbedingung liefe und ihre Zeilen nur verworfen wuerden -
    # dann stuende bei der naechsten Aenderung wieder alles da.
    assert _hauptfragen(mitschrift) == []


def test_eine_kennung_wird_durchgelassen(monkeypatch, tmp_path):
    """Eine aus dem Protokoll kopierte Kennung muss ohne Namensdatei gehen."""
    server = _server(tmp_path)
    kennung = "AAAAAAAA-1111-4111-8111-111111111111"
    mitschrift = _horch(monkeypatch, [_zeile(1)])

    stand = bb.stand(server, spieler=kennung)

    assert stand["unaufloesbar"] is False
    sql, werte = _hauptfragen(mitschrift)[0]
    assert "spieler = :spieler" in sql
    # KLEINGESCHRIEBEN: Die Spalte fuehrt sie klein, und ein Vergleich mit Grossbuchstaben
    # findet unter einer binaeren Sortierfolge nichts.
    assert werte["spieler"] == kennung.lower()


def test_ein_name_aus_der_weissliste_wird_aufgeloest(monkeypatch, tmp_path):
    server = _server(tmp_path)
    kennung = "bbbbbbbb-2222-4222-8222-222222222222"
    _mit_namen(server, kennung, "Anna")
    mitschrift = _horch(monkeypatch, [_zeile(1, spieler=kennung)])

    stand = bb.stand(server, spieler="anna")

    assert stand["unaufloesbar"] is False
    assert _hauptfragen(mitschrift)[0][1]["spieler"] == kennung
    assert stand["zeilen"][0]["name"] == "Anna"


def test_eine_unbekannte_kennung_bekommt_ihr_kuerzel(monkeypatch, tmp_path):
    """Eine leere Zelle saehe wie ein Fehler aus - der Rueckfall ist nie leer."""
    server = _server(tmp_path)
    _horch(monkeypatch, [_zeile(1, spieler="cccccccc-3333-4333-8333-333333333333")])

    stand = bb.stand(server)

    assert stand["zeilen"][0]["name"] == "cccccccc"


# ------------------------------------------------ Der Ort und sein Umkreis

def test_der_umkreis_gilt_waagrecht_und_nicht_in_der_hoehe(monkeypatch, tmp_path):
    """X und Z bekommen eine Spanne, Y nicht - wie der Rueckweg im Spiel rechnet.

    Eine Spanne ueber die Hoehe waere eine Saeule und keine Flaeche. Die Probe haelt
    beide Richtungen in einem Satz: zwei Spannen, eine Gleichheit.
    """
    server = _server(tmp_path)
    mitschrift = _horch(monkeypatch, [_zeile(1)])

    bb.stand(server, welt="freimarken:marktstadt", x=100, y=64, z=-50, umkreis=8)

    sql, werte = _hauptfragen(mitschrift)[0]
    assert "x BETWEEN :x_von AND :x_bis" in sql
    assert "z BETWEEN :z_von AND :z_bis" in sql
    assert "y = :y" in sql, "die Hoehe bleibt ganz: " + sql
    assert (werte["x_von"], werte["x_bis"]) == (92, 108)
    assert (werte["z_von"], werte["z_bis"]) == (-58, -42)
    assert werte["y"] == 64


def test_ein_umkreis_ohne_ort_wird_beklagt_und_faellt_weg(monkeypatch, tmp_path):
    """Ein Umkreis ohne X und Z sucht nirgends - und darf nicht stumm wirken."""
    server = _server(tmp_path)
    mitschrift = _horch(monkeypatch, [_zeile(1)])

    stand = bb.stand(server, umkreis=32)

    assert stand["klagen"], "das stille Ignorieren waere das Schlimmere"
    assert "ohne X und Z" in stand["klagen"][0]
    sql, _ = _hauptfragen(mitschrift)[0]
    assert "BETWEEN" not in sql


def test_ein_vertipper_sucht_nicht_am_nullpunkt(monkeypatch, tmp_path):
    """``x=abc`` ist KEINE Null.

    Eine 0 ist eine gueltige Koordinate. Wuerde Unsinn als 0 gelesen, suchte die
    Seite am Nullpunkt der Welt und zeigte eine Liste, die mit der Frage nichts zu
    tun hat.
    """
    server = _server(tmp_path)
    mitschrift = _horch(monkeypatch, [_zeile(1)])

    bb.stand(server, x="abc", z="")

    sql, werte = _hauptfragen(mitschrift)[0]
    assert "x = :x" not in sql
    assert "x" not in werte
    assert bb._zahl("abc") is None
    assert bb._zahl("0") == 0, "eine echte Null bleibt eine Null"


def test_ein_zu_grosser_umkreis_wird_gekappt_und_gesagt(monkeypatch, tmp_path):
    server = _server(tmp_path)
    mitschrift = _horch(monkeypatch, [_zeile(1)])

    stand = bb.stand(server, x=0, z=0, umkreis=99999)

    assert stand["klagen"]
    werte = _hauptfragen(mitschrift)[0][1]
    assert werte["x_bis"] == bb.HOECHSTER_UMKREIS


# ------------------------------------------------ Die Zeit

def test_die_zeit_kommt_von_hier_und_ist_naiv(monkeypatch, tmp_path):
    """``:seit`` wird gerechnet, nicht ``NOW()`` - und naiv uebergeben.

    ``NOW()`` waere die Zeit des Datenbankservers in SEINER Zone, und
    ``blockbuch.zeitpunkt`` steht in UTC. Naiv, weil die Spalte genau so daliegt.
    """
    server = _server(tmp_path)
    mitschrift = _horch(monkeypatch, [_zeile(1)])
    jetzt = datetime(2026, 11, 28, 12, 0, tzinfo=timezone.utc)

    bb.stand(server, minuten=90, jetzt=jetzt)

    sql, werte = _hauptfragen(mitschrift)[0]
    assert "NOW()" not in sql
    assert "zeitpunkt >= :seit" in sql
    assert werte["seit"] == datetime(2026, 11, 28, 10, 30)
    assert werte["seit"].tzinfo is None, "die Spalte liegt naiv in UTC da"


def test_ohne_minuten_gibt_es_keine_zeitgrenze(monkeypatch, tmp_path):
    server = _server(tmp_path)
    mitschrift = _horch(monkeypatch, [_zeile(1)])

    bb.stand(server)

    sql, werte = _hauptfragen(mitschrift)[0]
    assert "zeitpunkt >=" not in sql
    assert "seit" not in werte


# ------------------------------------------------ Die Grenze

def test_abgeschnitten_wird_nicht_geraten(monkeypatch, tmp_path):
    """Genau an der Grenze ist nichts abgeschnitten - und eine mehr sagt es.

    Ein Vergleich ``zeilen|length >= grenze`` behauptet genau bei 200 Treffern einen
    Rest, den es nicht gibt. Darum fragt der Dienst eine Zeile MEHR und weiss es,
    statt es zu raten. Die Probe haelt beide Seiten der Kante.
    """
    server = _server(tmp_path)

    genau = [_zeile(n) for n in range(5)]
    _horch(monkeypatch, genau)
    stand = bb.stand(server, grenze=5)
    assert stand["abgeschnitten"] is False
    assert len(stand["zeilen"]) == 5

    eine_mehr = [_zeile(n) for n in range(6)]
    _horch(monkeypatch, eine_mehr)
    stand = bb.stand(server, grenze=5)
    assert stand["abgeschnitten"] is True
    assert len(stand["zeilen"]) == 5, "gezeigt werden nur so viele wie erlaubt"


def test_gefragt_wird_eine_zeile_mehr(monkeypatch, tmp_path):
    server = _server(tmp_path)
    mitschrift = _horch(monkeypatch, [_zeile(1)])

    bb.stand(server, grenze=7)

    assert _hauptfragen(mitschrift)[0][1]["grenze"] == 8


# ------------------------------------------------ Die uebrigen Felder

def test_nur_abgewiesen_fragt_nach_gelungen_null(monkeypatch, tmp_path):
    """Kolben und Fluessigkeit stehen nur als abgewiesene im Buch."""
    server = _server(tmp_path)
    mitschrift = _horch(monkeypatch, [_zeile(1, gelungen=0, tat="kolben")])

    stand = bb.stand(server, nur_abgewiesen=True)

    assert "gelungen = 0" in _hauptfragen(mitschrift)[0][0]
    assert stand["zeilen"][0]["gelungen"] is False


def test_die_reihenfolge_nennt_auch_die_id(monkeypatch, tmp_path):
    """Zwei Zeilen desselben Augenblicks brauchen eine feste Reihenfolge.

    ``DATETIME(3)`` hat Millisekunden, und eine Sprengung setzt Dutzende Zeilen in
    denselben Augenblick. Ohne die ``id`` gaebe dieselbe Frage zweimal eine andere
    Liste - und ein Moderator, der zweimal hinsieht, misstraut der Seite.
    """
    server = _server(tmp_path)
    mitschrift = _horch(monkeypatch, [_zeile(1)])

    bb.stand(server)

    assert "ORDER BY zeitpunkt DESC, id DESC" in _hauptfragen(mitschrift)[0][0]


def test_die_welten_kommen_aus_dem_buch_die_taten_nicht(monkeypatch, tmp_path):
    """Welten aus dem BUCH, Taten aus der geschlossenen Liste - der Grund ist der
    INDEX.

    Eine Welt, die seit einer Woche nicht mehr in der ``config.yml`` steht, hat
    ihre Zeilen noch, und eine Auswahlliste ohne sie macht sie unerreichbar -
    darum wird gefragt. ``welt`` ist dabei die fuehrende Spalte von
    ix_blockbuch_ort.

    ``tat`` steht in KEINEM Index [Fund des Gegenlesens 28.11.2026]: Ein
    ``SELECT DISTINCT tat`` liest die groesste Tabelle dieses Projekts ganz, und
    zwar bei JEDEM Aufruf der Seite - auch bei einem ohne Suche. Die Liste ist
    ausserdem geschlossen; sie zu erfragen holt nur, was ohnehin feststeht.
    """
    server = _server(tmp_path)
    mitschrift = _horch(monkeypatch, [_zeile(1)],
                        welten=("freimarken:altfurt", "freimarken:vogtei"))

    stand = bb.stand(server)

    assert stand["welten"] == ["freimarken:altfurt", "freimarken:vogtei"]
    assert stand["taten"] == list(bb.TATEN)
    # DIE TRAGENDE ZEILE: Die teure Abfrage wird gar nicht gestellt.
    assert not [sql for sql, _, _ in mitschrift
                if "DISTINCT tat" in sql], "tat hat keinen Index"


def test_die_frage_kommt_mit_zurueck(monkeypatch, tmp_path):
    """Das Formular behaelt seine Werte - sonst zwingt es zum Neutippen."""
    server = _server(tmp_path)
    _horch(monkeypatch, [_zeile(1)])

    stand = bb.stand(server, welt="freimarken:marktstadt", x=5, z=-7, umkreis=16,
                     tat="setzen", minuten=60, nur_abgewiesen=True)

    gefragt = stand["gefragt"]
    assert gefragt["welt"] == "freimarken:marktstadt"
    assert (gefragt["x"], gefragt["z"], gefragt["umkreis"]) == (5, -7, 16)
    assert gefragt["tat"] == "setzen"
    assert gefragt["minuten"] == 60
    assert gefragt["nur_abgewiesen"] is True
    # Eine NICHT gestellte Frage bleibt leer und wird nicht zu einer 0: Das Feld soll
    # leer aussehen und nicht wie eine Angabe.
    assert gefragt["y"] == ""


def test_jede_abfrage_ist_ein_select(monkeypatch, tmp_path):
    """Der Riegel sitzt in der Naht - diese Probe haelt, dass er nie greifen muss."""
    server = _server(tmp_path)
    mitschrift = _horch(monkeypatch, [_zeile(1)])

    bb.stand(server, welt="freimarken:marktstadt", x=1, y=2, z=3, umkreis=4,
             tat="setzen", minuten=5, nur_abgewiesen=True)

    assert mitschrift, "ohne Abfrage prueft diese Probe nichts"
    for sql, _, _grenze in mitschrift:
        assert sql.startswith("SELECT "), sql


def test_ohne_angabe_kommen_die_neuesten(monkeypatch, tmp_path):
    """Die Frage, die es im Spiel nicht gibt: kein Ort, kein Name, keine Zeit."""
    server = _server(tmp_path)
    mitschrift = _horch(monkeypatch, [_zeile(1), _zeile(2)])

    stand = bb.stand(server)

    sql, _ = _hauptfragen(mitschrift)[0]
    assert "WHERE" not in sql
    assert stand["gefiltert"] is False
    assert len(stand["zeilen"]) == 2


def test_eine_gestellte_frage_ohne_treffer_ist_nicht_dasselbe_wie_keine(
        monkeypatch, tmp_path):
    """``gefiltert`` trennt "nichts gefunden" von "Buch ist leer".

    Die Vorlage sagt im einen Fall "zu dieser Suche steht nichts im Blockbuch" und im
    anderen "das Blockbuch ist leer". Ohne die Unterscheidung liest ein Moderator bei
    einer erfolglosen Suche, der Server zeichne nichts auf.
    """
    server = _server(tmp_path)
    _horch(monkeypatch, [])

    mit = bb.stand(server, welt="freimarken:marktstadt")
    ohne = bb.stand(server)

    assert mit["zeilen"] == [] and mit["gefiltert"] is True
    assert ohne["zeilen"] == [] and ohne["gefiltert"] is False


@pytest.mark.parametrize("minuten", [0, -5, bb.HOECHSTE_MINUTEN + 1])
def test_eine_unbrauchbare_minutenzahl_setzt_keine_grenze(monkeypatch, tmp_path,
                                                          minuten):
    server = _server(tmp_path)
    mitschrift = _horch(monkeypatch, [_zeile(1)])

    bb.stand(server, minuten=minuten)

    assert "zeitpunkt >=" not in _hauptfragen(mitschrift)[0][0]


def test_das_zeitfenster_an_der_oberen_kante_gilt_noch(monkeypatch, tmp_path):
    """Genau 30 Tage sind erlaubt, einer mehr nicht - die Kante selbst.

    Die Probe darueber prueft ``HOECHSTE_MINUTEN + 1``; ohne diese hier waere ein
    ``>`` statt ``>=`` nicht zu unterscheiden.
    """
    server = _server(tmp_path)
    mitschrift = _horch(monkeypatch, [_zeile(1)])
    jetzt = datetime(2026, 11, 28, 12, 0, tzinfo=timezone.utc)

    stand = bb.stand(server, minuten=bb.HOECHSTE_MINUTEN, jetzt=jetzt)

    assert stand["klagen"] == []
    werte = _hauptfragen(mitschrift)[0][1]
    assert werte["seit"] == (jetzt - timedelta(minutes=bb.HOECHSTE_MINUTEN)).replace(
        tzinfo=None)

def test_die_zwei_grenzen_haengen_aneinander(monkeypatch, tmp_path):
    """SELBST GEFUNDEN beim Lesen von ``frage``: Dort holt ``fetchmany(grenze)``
    mit einem EIGENEN Vorgabemass von 500.

    Gibt der Dienst seine Zahl nicht weiter, sind es zwei Grenzen fuer dieselbe
    Sache. Bei einer Grenze ueber 500 fragte das SQL mehr, als der Leser holt,
    und ``abgeschnitten`` waere FALSCH - eine Liste, der Zeilen fehlen und die
    sich fuer vollstaendig ausgibt. Keine andere Probe sieht das: Die Attrappe
    nimmt ``grenze`` an und koennte es ignorieren.
    """
    server = _server(tmp_path)
    mitschrift = _horch(monkeypatch, [_zeile(1)])

    bb.stand(server, grenze=600)

    sql, werte = _hauptfragen(mitschrift)[0]
    assert werte["grenze"] == 601
    # DIE TRAGENDE ZEILE: dieselbe Zahl auch am Leser.
    assert _lesegrenzen(mitschrift) == [601]

# --------------------------------------------- Nach dem Gegenlesen (28.11.2026)

def test_die_tatenliste_ist_die_des_plugins():
    """TAFEL gegen ``Blocktat``: geerntet, nicht abgeschrieben.

    Die Liste steht als Text im Dienst, weil sie geschlossen ist - aber sie darf
    nicht von der des Plugins abweichen. Der erste Entwurf dieser Datei schrieb
    "bis zu sieben" und vergass BENUTZEN; dieselbe Bauart wie
    ``test_die_strafarten_sind_die_des_plugins`` in der Moderationsdatei.
    """
    import re
    from pathlib import Path

    quelle = Path("freimarken/core/src/main/java/de/freimarken/kern/Blocktat.java").read_text(encoding="utf-8")
    # Die Aufzaehlungswerte: ein Grossname am Zeilenanfang mit seinem Wort.
    gefunden = re.findall(r'^\s+([A-Z_]+)\("([a-z]+)"', quelle, re.M)
    assert len(gefunden) >= 8, "die Aufzaehlung wurde nicht gelesen: " + str(gefunden)

    assert [wort for _, wort in gefunden] == list(bb.TATEN)


def test_ein_filter_ohne_index_bekommt_ein_fenster(monkeypatch, tmp_path):
    """``tat`` und ``gelungen`` stehen in keinem Index.

    Ohne Welt, ohne Spieler und ohne Zeit liefe eine Suche nach ihnen bis zum
    Tabellenende - auf der groessten Tabelle dieses Projekts bekommt der Moderator
    dann nach fuenf Sekunden einen Datenbankfehler statt einer Antwort. Die Seite
    setzt darum ein Fenster UND sagt es.
    """
    server = _server(tmp_path)
    mitschrift = _horch(monkeypatch, [_zeile(1)])
    jetzt = datetime(2026, 11, 28, 12, 0, tzinfo=timezone.utc)

    stand = bb.stand(server, nur_abgewiesen=True, jetzt=jetzt)

    sql, werte = _hauptfragen(mitschrift)[0]
    assert "zeitpunkt >= :seit" in sql
    assert werte["seit"] == datetime(2026, 11, 27, 12, 0)
    assert stand["klagen"], "ein stilles Fenster waere ein unbestellter Ausschnitt"


def test_mit_welt_bleibt_das_fenster_weg(monkeypatch, tmp_path):
    """Die Gegenrichtung: Wer eine Welt waehlt, traegt den Index selbst.

    Ohne diese Probe waere die darueber auch gruen, wenn JEDE Suche ein Fenster
    bekaeme - und dann saehe niemand mehr als einen Tag zurueck.
    """
    server = _server(tmp_path)
    mitschrift = _horch(monkeypatch, [_zeile(1)])

    stand = bb.stand(server, welt="freimarken:marktstadt", nur_abgewiesen=True)

    assert "zeitpunkt >=" not in _hauptfragen(mitschrift)[0][0]
    assert stand["klagen"] == []


def test_ohne_jeden_filter_bleibt_das_fenster_weg(monkeypatch, tmp_path):
    """Die neuesten Zeilen laufen ueber ix_blockbuch_zeit - die braucht kein Fenster."""
    server = _server(tmp_path)
    mitschrift = _horch(monkeypatch, [_zeile(1)])

    stand = bb.stand(server)

    assert "zeitpunkt >=" not in _hauptfragen(mitschrift)[0][0]
    assert stand["klagen"] == []


def test_der_gekappte_umkreis_bleibt_im_feld(monkeypatch, tmp_path):
    """Was der Mensch getippt hat, steht nach der Suche noch da.

    Im ersten Entwurf wurde der beklagte Wert auf 0 gesetzt und verschwand damit
    aus dem Feld - er sah seine Eingabe weg, ohne zu wissen, womit gesucht wurde.
    """
    server = _server(tmp_path)
    mitschrift = _horch(monkeypatch, [_zeile(1)])

    stand = bb.stand(server, x=0, z=0, umkreis=99999)

    assert stand["gefragt"]["umkreis"] == 99999, "die EINGABE bleibt stehen"
    assert _hauptfragen(mitschrift)[0][1]["x_bis"] == bb.HOECHSTER_UMKREIS
    assert stand["klagen"], "und es wird gesagt, womit wirklich gesucht wurde"


def test_zurueckgenommen_steht_in_der_zeile(monkeypatch, tmp_path):
    """Diese Seite schickt zum Rueckweg im Spiel - sie muss zeigen, was schon zurueck
    ist.

    Fuer das Plugin ist die Spalte tragend: Der Rueckweg fuehrt
    ``AND zurueckgenommen = 0`` als Riegel gegen den zweiten Lauf. Eine Seite, die
    sie nicht zeigt, laesst eine schon gerollte Zeile wie eine stehende aussehen.
    """
    server = _server(tmp_path)
    zeile = _zeile(1)
    zeile["zurueckgenommen"] = 1
    mitschrift = _horch(monkeypatch, [zeile])

    stand = bb.stand(server)

    assert "zurueckgenommen" in _hauptfragen(mitschrift)[0][0], "gefragt wird sie"
    assert stand["zeilen"][0]["zurueckgenommen"] is True


def test_ein_unbekannter_name_klagt_nicht_ueber_eine_suche(monkeypatch, tmp_path):
    """Bei einem unaufloesbaren Namen wird nicht gesucht - also auch nicht darueber
    geklagt.

    Sonst stuenden auf der Seite nebeneinander "gesucht wird in den letzten 1440
    Minuten" und "es wurde nicht gesucht".
    """
    server = _server(tmp_path)
    _horch(monkeypatch, [_zeile(1)])

    stand = bb.stand(server, spieler="Niemand", nur_abgewiesen=True, umkreis=99999)

    assert stand["unaufloesbar"] is True
    assert len(stand["klagen"]) == 1
    assert "kennt dieser Server nicht" in stand["klagen"][0]


@pytest.mark.parametrize("roh,erwartet", [
    ("1", True), ("on", True), ("true", True), ("ja", True), ("JA", True),
    ("", False), ("0", False), ("nein", False), (None, False),
])
def test_was_als_angehakt_zaehlt(roh, erwartet):
    """``bool("0")`` ist wahr - eine URL, die den Haken abschalten soll, schaltete
    ihn ein."""
    assert bb.haken_an(roh) is erwartet

# ------------------------------------------------ Die Seite selbst

def test_die_seite_laeuft_fuer_einen_moderator(client, tmp_path):
    """Lesen ist Moderatorensache - wie bei Strafen, Besitz und Konten.

    Diese Probe ruft die SEITE auf und nicht den Dienst: Ein Fehler in der
    Vorlage zeigte sich sonst erst im Browser.
    """
    from tests.test_freimarken_seiten import _aufbau

    server_id = _aufbau(client, tmp_path, name="bbseite", port=25820,
                        rolle="moderator")

    antwort = client.get("/freimarken/" + str(server_id) + "/blockbuch")

    # NUR der Ausgang, wie bei der Moderationsseite: Dieser Probeserver hat keine
    # datenbank.url, und ohne sie endet die Vorlage VOR dem Blockbuchblock - es
    # gibt dann nichts zu suchen. Dass der Block selbst rendert, haelt die Probe
    # darunter.
    assert antwort.status_code == 200


def test_ohne_datenbank_sagt_die_seite_warum(client, tmp_path):
    """Leer ist ein gueltiger Zustand, aber keine Antwort.

    Die ``config.yml`` dieser Probe hat eine leere ``datenbank.url``. Eine leere
    Tabelle liest sich hier als "da hat niemand etwas angefasst" - und das ist
    die eine Auskunft, die ein Blockbuch nie geben darf, wenn es gar nicht
    gelesen hat.

    GEHALTEN WIRD DAS VON DER VORLAGE und nicht vom Router - dieselbe Lage wie
    bei der Moderationsseite: Bei einem Lesefehler endet sie vor dem Block, und
    zwar fuer jede Quelle ausser ``spieldaten`` (dort muss das Korrekturformular
    stehenbleiben). Nimmt jemand diese Seite in jene Ausnahme hinein, wird diese
    Probe rot.
    """
    from tests.test_freimarken_seiten import _aufbau

    server_id = _aufbau(client, tmp_path, name="bbohnedb", port=25821)

    antwort = client.get("/freimarken/" + str(server_id) + "/blockbuch")

    assert antwort.status_code == 200
    assert "speichert nichts" in antwort.text
    assert "Das Blockbuch ist leer" not in antwort.text, \
        "ohne Datenbank darf die Seite nichts ueber das Buch behaupten"
    assert "Zu dieser Suche steht nichts" not in antwort.text


def test_die_seite_steht_im_menue(client, tmp_path):
    """Die Leiste leitet sich aus dem Katalog ab - ein Eintrag genuegt."""
    from tests.test_freimarken_seiten import _aufbau

    server_id = _aufbau(client, tmp_path, name="bbmenue", port=25822)

    antwort = client.get("/freimarken/" + str(server_id) + "/protokoll")

    assert "Blockbuch" in antwort.text

def test_der_block_rendert_und_maskiert(client, tmp_path, monkeypatch):
    """Die Vorlage wirklich ausfuehren - und pruefen, dass sie maskiert.

    Ohne Datenbank endet die Vorlage vor dem Block, und die Proben darueber
    sehen ihn nie. Hier wird ``stand`` abgesetzt, damit der Block laeuft: Ein
    vertippter Name, ein fehlendes ``endif`` oder eine Klasse, die es nicht gibt,
    faellt sonst erst im Browser auf.

    DIE TRAGENDE ZEILE ist die letzte: Ein Blockname kommt aus der Datenbank des
    Plugins und koennte spitze Klammern tragen. Steht er unmaskiert in der Seite,
    ist das eine fremde Eingabe, die als HTML ausgefuehrt wird.
    """
    from tests.test_freimarken_seiten import _aufbau
    from app.services import freimarken_blockbuch_service as dienst

    boeser = "<script>alert(1)</script>"

    def abgesetzt(server, **wie):
        return {
            "zeilen": [{"id": 7, "zeitpunkt": datetime(2026, 11, 28, 9, 30,
                                                       tzinfo=timezone.utc),
                        "spieler": "aaaaaaaa-1111-4111-8111-111111111111",
                        "name": boeser, "welt": "freimarken:marktstadt",
                        "x": -12, "y": -61, "z": 34, "tat": "kolben",
                        "gelungen": False, "block": "piston",
                        "zurueckgenommen": True}],
            "grenze": 200, "abgeschnitten": True,
            "klagen": ["eine Klage, die dastehen muss"],
            "unaufloesbar": False,
            "welten": ["freimarken:marktstadt"], "taten": list(dienst.TATEN),
            "gefragt": {"welt": "", "x": "", "y": "", "z": "", "umkreis": "",
                        "spieler": "", "tat": "", "minuten": "",
                        "nur_abgewiesen": False},
            "gefiltert": False,
        }

    monkeypatch.setattr(dienst, "stand", abgesetzt)
    server_id = _aufbau(client, tmp_path, name="bbrender", port=25823,
                        rolle="moderator")

    antwort = client.get("/freimarken/" + str(server_id) + "/blockbuch")

    assert antwort.status_code == 200
    assert "Suchen" in antwort.text, "das Formular ist der Sinn der Seite"
    assert "kolben" in antwort.text and "piston" in antwort.text
    assert "abgewiesen" in antwort.text
    assert "zurueckgenommen" in antwort.text, \
        "eine schon gerollte Zeile muss als solche dastehen"
    assert "eine Klage, die dastehen muss" in antwort.text
    assert "Mehr als 200 Zeilen" in antwort.text
    # UND MASKIERT. Der Name kommt aus der Plugin-Datenbank.
    assert boeser not in antwort.text, "ungemaskiert waere das fremdes HTML"
    assert "&lt;script&gt;" in antwort.text
