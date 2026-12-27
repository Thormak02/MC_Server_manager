"""Fehlerberichte (/bugreport) im Manager: Liste, Bearbeitung und der Rueckweg ins Spiel."""
from __future__ import annotations

from datetime import datetime, timedelta

import pytest

from tests.test_freimarken_leiste import _anmelden, _server

ANNA = "11111111-aaaa-4aaa-8aaa-111111111111"


@pytest.fixture()
def spiel(monkeypatch):
    """Die Tabelle des Plugins als Liste und eine Konsole, die mitschreibt."""
    from app.services import freimarken_db_service as fdb
    from app.services import freimarken_spieldaten_service, process_service

    welt = {"zeilen": [], "konsole": [], "laeuft": True}

    def bericht(nummer, text, stand="OFFEN", antwort=""):
        welt["zeilen"].append({
            "nummer": nummer, "melder": ANNA, "text": text, "welt": "freimarken:altfurt",
            "x": 10, "y": -60, "z": -20, "umgebung": "Freimarken 1, Modus survival",
            "gemeldet_am": datetime(2026, 12, 27, 11, 0), "stand": stand, "antwort": antwort,
            "geaendert_am": None})

    def frage(server, sql, werte=None, *, grenze=500):
        assert sql.startswith("SELECT ") and "fehlerberichte" in sql, sql
        treffer = [dict(z) for z in welt["zeilen"]]
        if "nummer = :nummer" in sql:
            treffer = [z for z in treffer if z["nummer"] == werte["nummer"]
                       and z["melder"] == werte["melder"]]
        if "stand IN" in sql:
            treffer = [z for z in treffer if z["stand"] in ("OFFEN", "IN_ARBEIT")
                       or z["nummer"] in (werte or {}).values()]
        return (treffer[::-1] if "DESC" in sql else treffer)[:grenze]

    def sende(db, server, zeile, user_id, *, system_fallback=True, leise=""):
        welt["konsole"].append((zeile, leise))
        return True, "ok"

    monkeypatch.setattr(fdb, "frage", frage)
    monkeypatch.setattr(freimarken_spieldaten_service, "namen", lambda server: {ANNA: "Anna"})
    monkeypatch.setattr(process_service, "is_running", lambda server_id: welt["laeuft"])
    monkeypatch.setattr(process_service, "send_console_command", sende)
    welt["bericht"] = bericht
    return welt


@pytest.fixture()
def server_id(client, tmp_path):
    from app.db.session import SessionLocal

    with SessionLocal() as db:
        return _server(db, tmp_path, "stadt", port=25971).id


def _speichere(client, nummer=1, **mehr):
    daten = {"melder": ANNA, "stand": "BEHOBEN", "antwort": "", "notiz": "", **mehr}
    return client.post(f"/fehlerberichte/{nummer}", data=daten, follow_redirects=False)


def _takt():
    from app.services import fehlerbericht_service

    fehlerbericht_service.takt()


def test_nur_das_team_sieht_die_seite(client, server_id, spiel):
    assert client.get("/fehlerberichte", follow_redirects=False).headers["location"].startswith("/login")
    assert _speichere(client).headers["location"].startswith("/login")
    _anmelden(client, "view_only", sieht=[server_id])
    assert client.get("/fehlerberichte").status_code == 403
    assert _speichere(client).status_code == 403
    assert spiel["konsole"] == []


def test_offene_aelteste_zuerst_und_spielertext_bleibt_text(client, server_id, spiel):
    spiel["bericht"](1, "Das Tor <script>klemmt</script>")
    spiel["bericht"](2, "Der Shop klemmt")
    spiel["bericht"](3, "Laengst fertig", stand="BEHOBEN")
    _anmelden(client, "moderator", sieht=[server_id])
    seite = client.get("/fehlerberichte").text
    assert "<script>klemmt" not in seite and "&lt;script&gt;klemmt" in seite
    assert seite.index("Das Tor") < seite.index("Der Shop") and "Laengst fertig" not in seite
    assert "Anna" in seite and "27.12.2026, 12:00" in seite
    assert "/execute in freimarken:altfurt run tp @s 10 -60 -20" in seite
    erledigt = client.get("/fehlerberichte?welche=erledigt").text
    assert "Laengst fertig" in erledigt and "Der Shop" not in erledigt


def test_die_antwort_geht_sofort_und_wird_nachgeprueft(client, server_id, spiel):
    spiel["bericht"](1, "Das Tor klemmt")
    _anmelden(client, "moderator", sieht=[server_id])
    antwort = _speichere(client, antwort="Schön\n gemeldet", notiz="Zeile 1\nZeile 2")
    assert antwort.headers["location"] == "/fehlerberichte"
    # Dieselbe Nutzlast haelt FehlerbuchTest im Plugin fest.
    assert spiel["konsole"] == [("freimarken bugreport 1 " + ANNA
                                 + " QkVIT0JFTgpTY2jDtm4gZ2VtZWxkZXQ", "bugreport 1")]
    seite = client.get("/fehlerberichte?welche=erledigt").text
    assert "Noch nicht im Spiel angekommen" in seite and "Zeile 1\nZeile 2" in seite
    _takt()
    assert len(spiel["konsole"]) == 1, "nicht jede Minute doppelt"

    spiel["zeilen"][0].update(stand="BEHOBEN", antwort="Schön gemeldet")
    _takt()
    seite = client.get("/fehlerberichte?welche=erledigt").text
    assert "Noch nicht" not in seite and "Schön gemeldet" in seite
    # Nur die Notiz geaendert: Im Spiel gibt es nichts zu tun.
    _speichere(client, antwort="Schön gemeldet", notiz="neu")
    _takt()
    assert len(spiel["konsole"]) == 1


def test_ein_stehender_server_bekommt_sie_nach_dem_start(client, server_id, spiel, monkeypatch):
    from app.services import fehlerbericht_service as fs

    spiel["bericht"](1, "Das Tor klemmt")
    spiel["laeuft"] = False
    _anmelden(client, "moderator", sieht=[server_id])
    _speichere(client)
    _takt()
    assert spiel["konsole"] == []
    assert "nächsten Start" in client.get("/fehlerberichte").text
    spiel["laeuft"] = True
    _takt()
    assert len(spiel["konsole"]) == 1
    # Kam sie nicht an, kommt sie nach einer Minute noch einmal.
    echt = fs._jetzt
    monkeypatch.setattr(fs, "_jetzt", lambda: echt() + timedelta(seconds=61))
    _takt()
    assert len(spiel["konsole"]) == 2


def test_unfug_aendert_nichts(client, server_id, spiel):
    spiel["bericht"](1, "Das Tor klemmt")
    _anmelden(client, "moderator", sieht=[server_id])
    for nummer, mehr in ((1, {"stand": "WEG"}), (9, {}), (1, {"melder": "x' OR 1=1"}),
                         (1, {"antwort": "x" * 257})):
        _speichere(client, nummer, **mehr)
    assert spiel["konsole"] == []
    assert "Das Tor klemmt" in client.get("/fehlerberichte").text


def test_uebersicht_zaehlt_offene_ohne_das_schon_erledigte(client, server_id, spiel):
    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.services import fehlerbericht_service as fs

    spiel["bericht"](1, "Das Tor klemmt")
    spiel["bericht"](2, "Der Shop klemmt", stand="IN_ARBEIT")
    _anmelden(client, "moderator", sieht=[server_id])
    with SessionLocal() as db:
        assert fs.offene_zahl(db, db.get(Server, server_id)) == 2
    spiel["laeuft"] = False
    _speichere(client)
    with SessionLocal() as db:
        assert fs.offene_zahl(db, db.get(Server, server_id)) == 1


def test_wieder_geoeffnet_bei_gestopptem_server(client, server_id, spiel):
    """Das Plugin fuehrt ihn noch als behoben - er steht trotzdem bei den offenen."""
    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.services import fehlerbericht_service as fs

    spiel["bericht"](1, "Das Tor klemmt", stand="BEHOBEN")
    spiel["laeuft"] = False
    _anmelden(client, "moderator", sieht=[server_id])
    _speichere(client, stand="IN_ARBEIT", welche="erledigt")
    assert "Das Tor klemmt" in client.get("/fehlerberichte").text
    assert "Das Tor klemmt" not in client.get("/fehlerberichte?welche=erledigt").text
    with SessionLocal() as db:
        assert fs.offene_zahl(db, db.get(Server, server_id)) == 1


def test_ohne_die_tabelle_steht_ein_satz_da(client, server_id, monkeypatch):
    from app.services import freimarken_db_service as fdb

    def fehlt(*a, **k):
        raise fdb.FreimarkenDbFehler("Die Tabelle gibt es noch nicht.")

    monkeypatch.setattr(fdb, "frage", fehlt)
    _anmelden(client, "moderator", sieht=[server_id])
    antwort = client.get("/fehlerberichte")
    assert antwort.status_code == 200 and "gibt es noch nicht" in antwort.text
