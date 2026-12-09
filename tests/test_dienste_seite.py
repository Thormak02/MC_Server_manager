"""Die Datenseite "dienste": Bankfaecher, Schmied, Verzierungen (nur SELECT, ohne Namen in Summen)."""
from __future__ import annotations

import sqlite3
from datetime import datetime, timedelta, timezone
from types import SimpleNamespace

import pytest

K1 = "11111111-0000-4000-8000-000000000001"


@pytest.fixture
def plugindb(monkeypatch):
    from app.services import freimarken_db_service as fdb
    from app.services import freimarken_spieldaten_service as sp

    db = sqlite3.connect(":memory:")
    db.executescript(
        "CREATE TABLE bankfaecher (id INTEGER PRIMARY KEY, spieler TEXT, nr INTEGER,"
        " groesse TEXT, ausfaelle INTEGER, geraeumt_am TEXT);"
        "CREATE TABLE bankfach_schuld (spieler TEXT PRIMARY KEY, betrag INTEGER);"
        "CREATE TABLE buchungen (id INTEGER PRIMARY KEY, spieler TEXT, zeitpunkt TEXT,"
        " grund TEXT, betrag INTEGER);"
        "CREATE TABLE verzierung_frei (spieler TEXT, muster TEXT, PRIMARY KEY (spieler, muster));"
        "CREATE TABLE berufsstufen (spieler TEXT, beruf TEXT, stufe INTEGER, gekauft_am TEXT,"
        " PRIMARY KEY (spieler, beruf));"
        "CREATE TABLE werkzeuge (nummer INTEGER PRIMARY KEY, besitzer TEXT, art TEXT,"
        " generation INTEGER, abnutzung INTEGER, gekauft_am TEXT, geaendert_am TEXT);"
        "CREATE TABLE werbung (id INTEGER PRIMARY KEY, art TEXT, spieler TEXT, bis TEXT,"
        " entfernt TEXT);"
        "CREATE TABLE hausmiete (haus TEXT PRIMARY KEY, mieter TEXT, gesperrt INTEGER,"
        " gekuendigt INTEGER);"
        "CREATE TABLE haus_schuld (spieler TEXT PRIMARY KEY, betrag INTEGER);")
    gefragt: list[str] = []

    def gefaelscht(server, sql, werte=None, *, grenze=500):
        gefragt.append(sql.strip())
        zeiger = db.execute(sql.strip(), werte or {})
        spalten = [b[0] for b in zeiger.description]
        return [dict(zip(spalten, z)) for z in zeiger.fetchmany(grenze)]

    monkeypatch.setattr(sp.fdb, "frage", gefaelscht)
    monkeypatch.setattr(sp, "namen", lambda server: {K1: "Clara"})
    yield db, gefragt
    db.close()


def _server():
    return SimpleNamespace(id=7, name="stadt", base_path=".")


def _vor(tage):
    return (datetime.now(timezone.utc) - timedelta(days=tage)).replace(tzinfo=None).isoformat(" ")


def test_leere_tabellen_ergeben_nullen_ohne_fehler(plugindb):
    from app.services import freimarken_spieldaten_service as sp

    d = sp.dienste(_server())

    assert d["faecher"]["gesamt"] == 0 and d["faecher"]["schuld_summe"] == 0
    assert d["schuldner"] == [] and d["verzierungen"] == []
    assert [z["anzahl"] for z in d["schmied"]] == [0] * 7


def test_zahlen_und_nur_select(plugindb):
    from app.services import freimarken_spieldaten_service as sp

    db, gefragt = plugindb
    db.executemany("INSERT INTO bankfaecher VALUES (?,?,?,?,?,?)", [
        (1, K1, 1, "klein", 0, None), (2, K1, 2, "klein", 2, None),
        (3, "x", 1, "gross", 0, _vor(3)), (4, "y", 1, "gross", 0, _vor(60))])
    db.execute("INSERT INTO bankfach_schuld VALUES (?,?)", (K1, 40))
    db.executemany("INSERT INTO buchungen VALUES (?,?,?,?,?)", [
        (1, K1, _vor(1), "schmied_reparatur", -30), (2, K1, _vor(2), "schmied_reparatur", -20),
        (3, K1, _vor(9), "schmied_reparatur", -99), (4, K1, _vor(1), "gehalt", 5),
        (5, K1, _vor(1), "werkzeug_kauf", -40000), (6, K1, _vor(2), "werkzeug_ersatz", -10000)])
    db.execute("INSERT INTO verzierung_frei VALUES (?,?)", (K1, "streifen"))

    d = sp.dienste(_server())

    assert d["faecher"]["gesamt"] == 2 and d["faecher"]["gesperrt"] == 1
    assert d["faecher"]["geraeumt"] == 1 and d["faecher"]["schuld_summe"] == 40
    assert d["schuldner"][0]["name"] == "Clara"
    rep = d["schmied"][0]
    assert rep["anzahl"] == 2 and rep["summe"] == 50
    nach = {z["grund"]: (z["anzahl"], z["summe"]) for z in d["schmied"]}
    assert nach["werkzeug_kauf"] == (1, 40000) and nach["werkzeug_ersatz"] == (1, 10000)
    assert d["verzierungen"] == [{"muster": "streifen", "anzahl": 1}]
    assert all(s.lower().startswith("select") for s in gefragt)


def test_fehlende_tabelle_laesst_die_uebrigen_stehen(plugindb):
    from app.services import freimarken_spieldaten_service as sp

    db, _ = plugindb
    db.execute("DROP TABLE verzierung_frei")
    import app.services.freimarken_spieldaten_service as m
    orig = m.fdb.frage

    def wrap(server, sql, werte=None, *, grenze=500):
        try:
            return orig(server, sql, werte, grenze=grenze)
        except sqlite3.OperationalError as e:
            raise m.fdb.FreimarkenDbFehler(str(e))
    m.fdb.frage = wrap
    try:
        d = sp.dienste(_server())
    finally:
        m.fdb.frage = orig

    assert d["verzierungen"] is None and d["faecher"] is not None


def test_berufsstufen_und_werkzeuge(plugindb):
    from app.services import freimarken_spieldaten_service as sp

    db, gefragt = plugindb
    db.executemany("INSERT INTO berufsstufen VALUES (?,?,?,?)", [
        (K1, "jaeger", 1, _vor(1)), (K1, "bauer", 3, _vor(1)), ("x", "bauer", 1, _vor(1))])
    db.executemany("INSERT INTO werkzeuge VALUES (?,?,?,?,?,?,?)", [
        (1, K1, "ruten", 1, 0, _vor(1), _vor(1)), (2, "x", "ruten", 1, 0, _vor(1), _vor(1)),
        (3, K1, "stab", 1, 0, _vor(1), _vor(1))])
    db.executemany("INSERT INTO buchungen VALUES (?,?,?,?,?)", [
        (1, K1, _vor(1), "berufsstufe", -25000), (2, K1, _vor(2), "berufsstufe", -60000),
        (3, K1, _vor(9), "berufsstufe", -99), (4, K1, _vor(1), "werkzeug_kauf", -40000),
        (5, K1, _vor(2), "werkzeug_ersatz", -10000)])

    d = sp.dienste(_server())

    assert [(s["name"], s["anzahl"]) for s in d["berufsstufen"]["je_stufe"]] == [
        ("Geselle", 2), ("Meister", 0), ("Altmeister", 1)]
    assert (d["berufsstufen"]["anzahl"], d["berufsstufen"]["summe"]) == (2, 85000)
    assert d["werkzeuge"]["je_art"] == [{"art": "ruten", "anzahl": 2}, {"art": "stab", "anzahl": 1}]
    assert d["werkzeuge"]["gesamt"] == 3
    assert [(e["grund"], e["anzahl"], e["summe"]) for e in d["werkzeuge"]["einnahmen"]] == [
        ("werkzeug_kauf", 1, 40000), ("werkzeug_ersatz", 1, 10000)]
    assert all(s.lower().startswith("select") for s in gefragt)


def test_marktwerbung_laufende_und_einnahmen(plugindb):
    from app.services import freimarken_spieldaten_service as sp

    db, gefragt = plugindb
    db.executemany("INSERT INTO werbung VALUES (?,?,?,?,?)", [
        (1, "markt", K1, _vor(-2), None), (2, "markt", K1, _vor(1), None),
        (3, "aushang", K1, _vor(-1), None), (4, "aushang", K1, _vor(-1), K1)])
    db.executemany("INSERT INTO buchungen VALUES (?,?,?,?,?)", [
        (1, K1, _vor(1), "werbung", -40), (2, K1, _vor(9), "werbung", -99)])

    d = sp.dienste(_server())

    assert d["werbung"] == {"markt": 1, "aushang": 1, "anzahl": 1, "summe": 40, "tage": 7}
    assert all(s.lower().startswith("select") for s in gefragt)


def test_marktwerbung_ohne_tabelle_bleibt_leer(plugindb):
    from app.services import freimarken_spieldaten_service as sp
    import app.services.freimarken_spieldaten_service as m

    db, _ = plugindb
    db.execute("DROP TABLE werbung")
    orig = m.fdb.frage

    def wrap(server, sql, werte=None, *, grenze=500):
        try:
            return orig(server, sql, werte, grenze=grenze)
        except sqlite3.OperationalError as e:
            raise m.fdb.FreimarkenDbFehler(str(e))
    m.fdb.frage = wrap
    try:
        d = sp.dienste(_server())
    finally:
        m.fdb.frage = orig

    assert d["werbung"] is None and d["faecher"] is not None


def test_schmied_gruende_stehen_im_buchungsgrund():
    """Jeder Grund der Liste ist ein Schluessel aus Buchungsgrund.java - ein Tippfehler zeigte
    sonst stumm 0, und ein neuer Schmied-Grund im Plugin bliebe der Seite unbekannt."""
    import re
    from pathlib import Path

    from app.services import freimarken_spieldaten_service as sp

    quelle = (Path(__file__).resolve().parents[1] / "freimarken" / "core" / "src" / "main"
              / "java" / "de" / "freimarken" / "kern" / "Buchungsgrund.java").read_text(
        encoding="utf-8")
    schluessel = set(re.findall(r'^    [A-Z_]+\("([a-z_]+)", Richtung', quelle, re.M))
    assert set(sp.SCHMIED_GRUENDE) <= schluessel
    schmied = {k for k in schluessel if k.startswith(("schmied_", "werkzeug_"))}
    assert schmied == set(sp.SCHMIED_GRUENDE)


def test_haeuser_je_stufe_schuld_und_buchungen(plugindb, tmp_path):
    from app.services import freimarken_spieldaten_service as sp

    db, _ = plugindb
    ordner = tmp_path / "plugins" / "Freimarken"
    ordner.mkdir(parents=True)
    (ordner / "config.yml").write_text(
        "hausmiete:"+chr(10)+"  haeuser:"+chr(10)+"    a: {stufe: hof}"+chr(10)+"    b: {stufe: hof}"+chr(10)+"    c: {stufe: patrizier}"+chr(10), encoding="utf-8")
    db.executescript(
        "INSERT INTO hausmiete VALUES ('a', 'x', 0, 0), ('c', 'y', 1, 1);"
        "INSERT INTO haus_schuld VALUES ('x', 300), ('y', 200);")
    db.execute("INSERT INTO buchungen (spieler, zeitpunkt, grund, betrag) VALUES (?, ?, ?, ?)",
               ("x", _vor(1), "haus_miete", -500))
    db.execute("INSERT INTO buchungen (spieler, zeitpunkt, grund, betrag) VALUES (?, ?, ?, ?)",
               ("x", _vor(30), "haus_miete", -900))

    h = sp.dienste(SimpleNamespace(id=7, name="stadt", base_path=str(tmp_path)))["haeuser"]

    assert h["vermietet"] == 2 and h["gesamt"] == 3
    assert h["schuld_zahl"] == 2 and h["schuld_summe"] == 500
    assert {z["stufe"]: (z["vermietet"], z["gesperrt"], z["gekuendigt"])
            for z in h["je_stufe"]} == {"hof": (1, 0, 0), "patrizier": (1, 1, 1)}
    assert [(e["grund"], e["anzahl"], e["summe"]) for e in h["einnahmen"]] == [
        ("haus_miete", 1, 500), ("haus_kaution", 0, 0), ("haus_kaution_zurueck", 0, 0)]


def test_haus_gruende_stehen_im_buchungsgrund():
    import re
    from pathlib import Path

    from app.services import freimarken_spieldaten_service as sp

    quelle = (Path(__file__).resolve().parents[1] / "freimarken" / "core" / "src" / "main"
              / "java" / "de" / "freimarken" / "kern" / "Buchungsgrund.java").read_text(
        encoding="utf-8")
    schluessel = set(re.findall(r'^    [A-Z_]+\("([a-z_]+)", Richtung', quelle, re.M))
    assert set(sp.HAUS_GRUENDE) == {k for k in schluessel if k.startswith("haus_")}
