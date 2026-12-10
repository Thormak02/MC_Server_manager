"""Streitfaelle, Gedenk-Antraege, Stadtfeste - nur lesend aus der Plugin-Datenbank [P23].

Die Datenbank ist hier eine Attrappe von ``freimarken_db_service.frage``. Damit ein
Tippfehler in einem Spaltennamen trotzdem auffaellt (es gibt keine echte Datenbank in den
Proben), prueft eine Tafel jede gelesene Spalte gegen das Schema in Datenbank.java.
"""
from __future__ import annotations

import re
from datetime import datetime, timezone
from pathlib import Path
from types import SimpleNamespace

import pytest

DATENBANK_JAVA = (Path(__file__).resolve().parents[1] / "freimarken" / "daten" / "src"
                  / "main" / "java" / "de" / "freimarken" / "daten" / "Datenbank.java")

GEBER = "11111111-2222-4333-8444-555555555555"
NEHMER = "66666666-7777-4888-8999-aaaaaaaaaaaa"
TEAM = "bbbbbbbb-cccc-4ddd-8eee-ffffffffffff"
AM = datetime(2026, 12, 9, 18, 0, tzinfo=timezone.utc)


def _zeilen():
    return {
        "auftraege": [
            {"id": 7, "geber": GEBER, "nehmer": NEHMER, "text": "Mauer bauen",
             "belohnung": 500, "rest": 0, "gebuehr": 25, "zustand": "entschieden",
             "eingestellt": AM, "frist": AM, "fertig_am": AM, "entschieden_von": TEAM,
             "vermerk": "geteilt"},
            {"id": 9, "geber": GEBER, "nehmer": NEHMER, "text": "Turm decken",
             "belohnung": 800, "rest": 800, "gebuehr": 40, "zustand": "streit",
             "eingestellt": AM, "frist": AM, "fertig_am": AM, "entschieden_von": None,
             "vermerk": "schief"},
        ],
        "gedenken": [
            {"id": 3, "art": "statue", "stifter": GEBER, "vorlage": "ritter", "text": "Friedrich",
             "preis": 9000, "platz": None, "zustand": "beantragt", "beantragt": AM,
             "entschieden": None, "entschieden_von": None, "grund": None},
            {"id": 2, "art": "tafel", "stifter": NEHMER, "vorlage": None, "text": "Johann",
             "preis": 3000, "platz": "p1", "zustand": "neu_im_plugin", "beantragt": AM,
             "entschieden": AM, "entschieden_von": TEAM, "grund": "passt"},
        ],
        "stadtfeste": [
            {"id": 1, "kasse": GEBER, "stadt": "Altfurt", "paket": "gross", "preis": 20000,
             "welt": "citybuild", "x": 10, "y": 64, "z": -20, "beginn": AM, "ende": AM,
             "zustand": "geplant", "termin": None},
        ],
    }


@pytest.fixture
def db_attrappe(monkeypatch):
    from app.services import freimarken_db_service as fdb
    from app.services import freimarken_spieldaten_service as spieldaten

    gelesen: list[str] = []
    daten = _zeilen()

    def frage(_server, sql, werte=None, *, grenze=500):
        assert sql.lstrip().upper().startswith("SELECT"), sql
        gelesen.append(sql)
        tabelle = re.search(r"\bFROM\s+(\w+)", sql).group(1)
        return [dict(z) for z in daten[tabelle]][:grenze]

    monkeypatch.setattr(fdb, "frage", frage)
    monkeypatch.setattr(spieldaten, "namen", lambda _s: {GEBER: "Wilhelm", TEAM: "Johann"})
    return gelesen


def _server():
    return SimpleNamespace(id=1, name="cb", base_path="")


def test_der_stand_nennt_offene_zuerst_mit_namen_und_woertern(db_attrappe):
    from app.services import freimarken_vorgaenge_service as vg

    stand = vg.stand(_server())

    streit = stand["streitfaelle"]
    assert [z["id"] for z in streit] == [7, 9]  # Reihenfolge macht die Datenbank (ORDER BY)
    offen = next(z for z in streit if z["offen"])
    assert offen["id"] == 9 and offen["zustand_wort"].startswith("offen")
    assert offen["geber_name"] == "Wilhelm"
    assert offen["nehmer_name"] == NEHMER[:8], "unbekannt: die ersten acht Zeichen"
    assert offen["entschieden_von_name"] == ""
    assert streit[0]["entschieden_von_name"] == "Johann"

    gedenken = {z["id"]: z for z in stand["gedenken"]}
    assert gedenken[3]["offen"] and gedenken[3]["art_wort"] == "Statue"
    assert gedenken[3]["grund"] == ""
    assert gedenken[2]["zustand_wort"] == "(neu_im_plugin)", "unbekannt faellt nicht stumm"

    fest = stand["feste"][0]
    assert fest["offen"] and fest["ort"] == "citybuild 10 64 -20"
    assert stand["offen"] == {"streitfaelle": 1, "gedenken": 1, "feste": 1}
    assert all("ORDER BY" in sql for sql in db_attrappe)


def test_ohne_plugin_datenbank_wirft_der_stand_den_lesefehler(monkeypatch):
    from app.services import freimarken_db_service as fdb
    from app.services import freimarken_vorgaenge_service as vg

    def kaputt(*_a, **_k):
        raise fdb.FreimarkenDbFehler("keine datenbank.url")

    monkeypatch.setattr(fdb, "frage", kaputt)
    with pytest.raises(fdb.FreimarkenDbFehler):
        vg.stand(_server())


def _spalten_im_schema() -> dict[str, set[str]]:
    quelle = DATENBANK_JAVA.read_text(encoding="utf-8", errors="ignore")
    spalten: dict[str, set[str]] = {}
    for treffer in re.finditer(r"CREATE TABLE IF NOT EXISTS (\w+) \((.*?)\) ENGINE", quelle,
                               re.S):
        namen = spalten.setdefault(treffer.group(1), set())
        for zeile in treffer.group(2).splitlines():
            wort = re.match(r"\s*(\w+)\s+[A-Z]", zeile)
            if wort and wort.group(1) not in ("PRIMARY", "KEY", "UNIQUE", "CONSTRAINT"):
                namen.add(wort.group(1))
    for treffer in re.finditer(r"ALTER TABLE (\w+)(.*?)\"\"\"", quelle, re.S):
        for spalte in re.findall(r"ADD COLUMN IF NOT EXISTS (\w+)", treffer.group(2)):
            spalten.setdefault(treffer.group(1), set()).add(spalte)
    return spalten


def test_jede_gelesene_spalte_steht_im_schema_des_plugins(db_attrappe):
    from app.services import freimarken_vorgaenge_service as vg

    if not DATENBANK_JAVA.is_file():
        pytest.skip("Quelltext des Plugins fehlt")
    vg.stand(_server())
    schema = _spalten_im_schema()
    assert len(db_attrappe) == 3
    for sql in db_attrappe:
        teile = re.match(r"\s*SELECT (.*?) FROM (\w+)", sql, re.S)
        tabelle = teile.group(2)
        gelesen = {s.strip() for s in teile.group(1).split(",")}
        assert tabelle in schema, tabelle
        assert gelesen <= schema[tabelle], (tabelle, gelesen - schema[tabelle])


# ------------------------------------------------------------ Die Seite selbst [P24]

def test_die_seite_zeigt_die_drei_listen_ab_moderator(client, tmp_path, db_attrappe):
    """Verdrahtet ueber ``quelle: vorgaenge``: Namen, Woerter, Zeiten in UTC. Die
    Reihenfolge (offene zuerst) macht das SQL - die Attrappe sortiert nicht."""
    from tests.test_freimarken_seiten import _aufbau

    _zeilen_ = db_attrappe  # noqa: F841 - die Attrappe muss stehen
    server_id = _aufbau(client, tmp_path, name="vorgang", port=25790, rolle="moderator")

    antwort = client.get("/freimarken/" + str(server_id) + "/vorgaenge")

    assert antwort.status_code == 200, antwort.text[:500]
    text = antwort.text
    for erwartet in ("Streitfaelle", "Gedenk-Antraege", "Stadtfeste", "Turm decken",
                     "Wilhelm", "offen (wartet auf das Team)",
                     "beantragt (wartet auf das Team)", "(neu_im_plugin)", "Altfurt",
                     "citybuild 10 64 -20", "09.12.2026 18:00 UTC"):
        assert erwartet in text, erwartet
    assert "<form" not in text.split("<h2>Vorgaenge</h2>", 1)[1], "nur zur Anzeige"


def test_ein_spielertext_mit_markup_wird_escaped(client, tmp_path, monkeypatch):
    from app.services import freimarken_db_service as fdb
    from app.services import freimarken_spieldaten_service as spieldaten
    from tests.test_freimarken_seiten import _aufbau

    daten = _zeilen()
    daten["auftraege"][1]["text"] = "<script>alert(1)</script>"

    def frage(_server, sql, werte=None, *, grenze=500):
        return [dict(z) for z in daten[re.search(r"\bFROM\s+(\w+)", sql).group(1)]]

    monkeypatch.setattr(fdb, "frage", frage)
    monkeypatch.setattr(spieldaten, "namen", lambda _s: {})
    server_id = _aufbau(client, tmp_path, name="vorgangxss", port=25791)

    antwort = client.get("/freimarken/" + str(server_id) + "/vorgaenge")

    assert antwort.status_code == 200
    assert "<script>alert(1)</script>" not in antwort.text
    assert "&lt;script&gt;" in antwort.text


def test_die_seite_mit_leerer_datenbank(client, tmp_path, monkeypatch):
    """Leere Tabellen sind ein gueltiger Stand: Je Liste ein Satz, alle Zahlen 0."""
    from app.services import freimarken_db_service as fdb
    from tests.test_freimarken_seiten import _aufbau

    monkeypatch.setattr(fdb, "frage", lambda *_a, **_k: [])
    server_id = _aufbau(client, tmp_path, name="vorgangleer", port=25792)

    antwort = client.get("/freimarken/" + str(server_id) + "/vorgaenge")

    assert antwort.status_code == 200, antwort.text[:500]
    for erwartet in ("Kein Dienstauftrag steht im Streit", "Es gibt keinen Gedenk-Antrag",
                     "Es ist kein Stadtfest gebucht"):
        assert erwartet in antwort.text, erwartet


def test_ohne_datenbank_sagt_die_seite_warum_und_nicht_nichts_offen(client, tmp_path):
    """Die config.yml der Probe hat keine datenbank.url: FreimarkenDbFehler wird zur
    Meldung auf der Seite (200), und die Listen behaupten NICHT 'nichts offen'."""
    from tests.test_freimarken_seiten import _aufbau

    server_id = _aufbau(client, tmp_path, name="vorgangohnedb", port=25793)

    antwort = client.get("/freimarken/" + str(server_id) + "/vorgaenge")

    assert antwort.status_code == 200
    assert "speichert nichts" in antwort.text
    for satz in ("Kein Dienstauftrag", "keinen Gedenk-Antrag", "kein Stadtfest"):
        assert satz not in antwort.text, satz


def test_die_seite_steht_im_menue(client, tmp_path):
    from tests.test_freimarken_seiten import _aufbau

    server_id = _aufbau(client, tmp_path, name="vorgangmenue", port=25794)

    antwort = client.get("/freimarken/" + str(server_id) + "/protokoll")

    assert "/freimarken/" + str(server_id) + "/vorgaenge" in antwort.text


# ------------------------------------------------- Die Grenze wird genannt [P25, Pruefer 24]

def _viele_gedenken(anzahl: int) -> list[dict]:
    return [{"id": 1000 + i, "art": "tafel", "stifter": GEBER, "vorlage": None,
             "text": "alt" + str(i), "preis": 3000, "platz": None, "zustand": "abgelehnt",
             "beantragt": AM, "entschieden": AM, "entschieden_von": TEAM, "grund": "nein"}
            for i in range(anzahl)]


@pytest.mark.parametrize("mehr", [0, 1])
def test_eine_abgeschnittene_liste_sagt_es_genau_ab_grenze_plus_eins(client, tmp_path,
                                                                     monkeypatch, mehr):
    """Genau GRENZE Zeilen: kein Hinweis (es fehlt nichts). GRENZE + 1: Hinweis, und es
    werden nur GRENZE gezeigt. Gefragt wird eine Zeile mehr, auch im SQL (LIMIT)."""
    from app.services import freimarken_db_service as fdb
    from app.services import freimarken_spieldaten_service as spieldaten
    from app.services import freimarken_vorgaenge_service as vg
    from tests.test_freimarken_seiten import _aufbau

    daten = _zeilen()
    daten["gedenken"] = _viele_gedenken(vg.GRENZE + mehr)
    gefragt: list[tuple] = []

    def frage(_server, sql, werte=None, *, grenze=500):
        gefragt.append((sql, dict(werte or {}), grenze))
        return [dict(z) for z in daten[re.search(r"\bFROM\s+(\w+)", sql).group(1)]][:grenze]

    monkeypatch.setattr(fdb, "frage", frage)
    monkeypatch.setattr(spieldaten, "namen", lambda _s: {})

    stand = vg.stand(_server())
    assert len(stand["gedenken"]) == vg.GRENZE
    assert stand["abgeschnitten"] == {"streitfaelle": False, "gedenken": bool(mehr),
                                      "feste": False}
    for sql, werte, grenze in gefragt:
        assert "LIMIT :grenze" in sql and werte["grenze"] == grenze == vg.GRENZE + 1

    server_id = _aufbau(client, tmp_path, name="vorganggrenze" + str(mehr),
                        port=25795 + mehr)
    text = client.get("/freimarken/" + str(server_id) + "/vorgaenge").text
    hinweis = "Mehr als " + str(vg.GRENZE) + " Zeilen"
    assert (hinweis in text) is bool(mehr)
    assert text.count(hinweis) == mehr, "nur unter der abgeschnittenen Liste"


def test_mehr_offene_als_die_grenze_heisst_oder_mehr(client, tmp_path, monkeypatch):
    """Sind mehr als GRENZE Antraege offen, ist auch die Zahl der offenen nur eine
    Untergrenze - die Tafel sagt 'oder mehr'."""
    from app.services import freimarken_db_service as fdb
    from app.services import freimarken_spieldaten_service as spieldaten
    from app.services import freimarken_vorgaenge_service as vg
    from tests.test_freimarken_seiten import _aufbau

    daten = _zeilen()
    daten["gedenken"] = [dict(z, zustand="beantragt", entschieden=None)
                         for z in _viele_gedenken(vg.GRENZE + 1)]

    def frage(_server, sql, werte=None, *, grenze=500):
        return [dict(z) for z in daten[re.search(r"\bFROM\s+(\w+)", sql).group(1)]][:grenze]

    monkeypatch.setattr(fdb, "frage", frage)
    monkeypatch.setattr(spieldaten, "namen", lambda _s: {})
    server_id = _aufbau(client, tmp_path, name="vorgangodermehr", port=25797)

    text = client.get("/freimarken/" + str(server_id) + "/vorgaenge").text

    assert str(vg.GRENZE) + " oder mehr" in text
    assert text.count("oder mehr") == 1, "nur bei der abgeschnittenen Liste"
