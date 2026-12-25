"""Bundesprojekte im Manager: die Datenseite (nur SELECT) und der Melder (einmal, ohne Namen)."""
from __future__ import annotations

import sqlite3
from datetime import datetime, timezone
from types import SimpleNamespace

import pytest

K1 = "11111111-0000-4000-8000-000000000001"
K2 = "22222222-0000-4000-8000-000000000002"


def _zeit(tag: int) -> datetime:
    return datetime(2026, 12, tag, tzinfo=timezone.utc)


@pytest.fixture
def plugindb(monkeypatch, tmp_path):
    """``frage`` gegen SQLite im Speicher - die Saetze des Dienstes laufen wirklich."""
    from app.services import freimarken_db_service as fdb
    from app.services import freimarken_spieldaten_service as sp

    db = sqlite3.connect(":memory:")
    db.executescript(
        "CREATE TABLE bundesprojekte (id INTEGER PRIMARY KEY, schluessel TEXT, name TEXT,"
        " beschreibung TEXT, ziel INTEGER, stand INTEGER, zustand TEXT, erstattet INTEGER,"
        " eroeffnet_am TEXT, erreicht_am TEXT, beendet_am TEXT);"
        "CREATE TABLE bundesprojekt_spenden (projekt_id INTEGER, spieler TEXT, summe INTEGER,"
        " anzahl INTEGER, zuletzt_am TEXT, PRIMARY KEY (projekt_id, spieler));")
    gefragt: list[str] = []

    def gefaelscht(server, sql, werte=None, *, grenze=500):
        gefragt.append(sql.strip())
        zeiger = db.execute(sql.strip(), werte or {})
        spalten = [beschreibung[0] for beschreibung in zeiger.description]
        return [dict(zip(spalten, zeile)) for zeile in zeiger.fetchmany(grenze)]

    monkeypatch.setattr(fdb, "frage", gefaelscht)
    monkeypatch.setattr(sp.fdb, "frage", gefaelscht)
    yield db, gefragt
    db.close()


def _server(tmp_path):
    return SimpleNamespace(id=7, name="stadt", base_path=str(tmp_path))


def test_datenseite_stand_prozent_spender_und_nur_select(plugindb, tmp_path):
    from app.services import freimarken_spieldaten_service as sp

    plugindb, gefragt = plugindb
    plugindb.executemany("INSERT INTO bundesprojekte VALUES (?,?,?,?,?,?,?,?,?,?,?)", [
        (1, "tor", "Stadttor", "x", 1000, 1300, "erreicht", 0, "2026-12-01", "2026-12-05", None),
        (2, "turm", "Turm", "y", 5000, 500, "offen", 0, "2026-12-03", None, None)])
    plugindb.executemany("INSERT INTO bundesprojekt_spenden VALUES (?,?,?,?,?)", [
        (1, K1, 300, 1, "2026-12-02"), (1, K2, 1000, 2, "2026-12-04")])

    zeilen = sp.bundesprojekte(_server(tmp_path))

    assert [z["name"] for z in zeilen] == ["Turm", "Stadttor"]        # neueste zuerst
    tor = zeilen[1]
    assert tor["prozent"] == 130 and tor["spender_zahl"] == 2
    assert [s["summe"] for s in tor["spender"]] == [1000, 300]
    assert zeilen[0]["prozent"] == 10 and zeilen[0]["spender"] == []
    assert all(s.lower().startswith("select") for s in gefragt)


def test_datenseite_ohne_ziel_teilt_nicht_durch_null(plugindb, tmp_path):
    from app.services import freimarken_spieldaten_service as sp

    plugindb = plugindb[0]
    plugindb.execute("INSERT INTO bundesprojekte VALUES (1,'a','A','',0,0,'offen',0,"
                     "'2026-12-01',NULL,NULL)")
    assert sp.bundesprojekte(_server(tmp_path))[0]["prozent"] is None


def test_datenseite_ist_eine_seite_des_katalogs():
    from app.services import freimarken_service

    seite = freimarken_service.seite("projekte")
    assert seite and seite["quelle"] == "spieldaten"


# ------------------------------------------------------------------- Melder

def _projekt(nummer, zustand="erreicht", erreicht=5):
    return {"id": nummer, "schluessel": "p" + str(nummer), "name": "Stadttor", "ziel": 1000,
            "stand": 1300, "zustand": zustand, "erstattet": False,
            "erreicht_am": _zeit(erreicht) if erreicht else None,
            "spender": [{"kennung": K1, "name": "Clara", "summe": 1300}]}


@pytest.fixture
def melder(client, monkeypatch):
    from app.services import bundesprojekte_takt_service as takt
    from app.services import freimarken_spieldaten_service as sp
    from app.services import meldung_service, shop_service

    zustand = SimpleNamespace(projekte=[], ok=True, meldungen=[])
    monkeypatch.setattr(shop_service, "freimarken_server",
                        lambda db: [SimpleNamespace(id=7, name="stadt")])
    monkeypatch.setattr(sp, "bundesprojekte", lambda server: list(zustand.projekte))

    def melde(titel, inhalt, *, db=None, ereignis=None):
        assert ereignis == "betrieb"
        zustand.meldungen.append((titel, inhalt))
        return zustand.ok, "Probe"

    monkeypatch.setattr(meldung_service, "melde", melde)
    zustand.takt = takt.takt
    return zustand


def test_meldet_einmal_nicht_zweimal_und_ohne_namen(melder):
    melder.projekte = [_projekt(1)]

    erster = melder.takt()
    zweiter = melder.takt()

    assert erster["gemeldet"] == 1 and zweiter["gemeldet"] == 0
    [(titel, inhalt)] = melder.meldungen
    assert titel == "Bundesprojekt erreicht"
    assert "Stadttor" in inhalt and "1300 von 1000 Mark" in inhalt
    assert "Clara" not in inhalt and K1 not in inhalt


def test_gescheiterte_meldung_wird_wiederholt(melder):
    melder.projekte = [_projekt(1)]
    melder.ok = False
    assert melder.takt()["gemeldet"] == 0
    melder.ok = True
    assert melder.takt()["gemeldet"] == 1
    assert len(melder.meldungen) == 2
    assert melder.takt()["gemeldet"] == 0


def test_nur_erreichte_und_ein_zweites_projekt_wird_einzeln_gemeldet(melder):
    melder.projekte = [_projekt(1, "offen", None), _projekt(2, "gebaut")]
    assert melder.takt()["gemeldet"] == 0
    melder.projekte = [_projekt(1), _projekt(2, "gebaut")]
    assert melder.takt()["gemeldet"] == 1
    melder.projekte = [_projekt(1), _projekt(3, erreicht=9)]
    assert melder.takt()["gemeldet"] == 1


def test_gemerkt_wird_im_manager_und_vergessen_nach_dem_bau(melder):
    from app.db.session import SessionLocal
    from app.services.bundesprojekte_takt_service import schluessel
    from app.services.app_setting_service import _get_setting_row

    melder.projekte = [_projekt(1)]
    melder.takt()
    with SessionLocal() as db:
        assert _get_setting_row(db, schluessel(7)).value.startswith("1:2026-12-05")
    melder.projekte = [_projekt(1, "gebaut")]
    melder.takt()
    with SessionLocal() as db:
        assert _get_setting_row(db, schluessel(7)) is None


def test_ein_lesefehler_des_plugins_ist_kein_fehler_des_melders(melder, monkeypatch):
    from app.services import freimarken_db_service as fdb
    from app.services import freimarken_spieldaten_service as sp

    def kaputt(server):
        raise fdb.FreimarkenDbFehler("nicht erreichbar")

    monkeypatch.setattr(sp, "bundesprojekte", kaputt)
    bericht = melder.takt()
    assert bericht["gemeldet"] == 0 and bericht["fehler"] == [] and melder.meldungen == []
