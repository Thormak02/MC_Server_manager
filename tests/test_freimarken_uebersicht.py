"""Die Uebersicht /freimarken [R62]: jede Zahl einzeln, nie eine erfundene 0, nie lange."""
from __future__ import annotations

import re
import time

import pytest

from tests.test_freimarken_leiste import _anmelden, _server


@pytest.fixture(autouse=True)
def _frisch(monkeypatch):
    from app.services import freimarken_uebersicht_service as fu

    monkeypatch.setattr(fu, "_RUHT_BIS", {})
    monkeypatch.setattr(fu, "_STARTCHECK", {})


@pytest.fixture()
def spiel(monkeypatch):
    """Eine Spieldatenbank aus festen Antworten; ``gefragt`` zaehlt mit."""
    from app.services import freimarken_db_service as fdb

    gefragt: list[str] = []

    def frage(server, sql, werte=None, *, grenze=500):
        gefragt.append(sql)
        for stueck, zeilen in (
            ("AS eins", [{"eins": 1}]),
            ("FROM strafen", [{"dauerhaft": 1, "befristet": 0, "gesamt": 1}]),
            ("FROM meldungen", [{"offen": 3, "gesamt": 9}]),
            ("FROM fehlerberichte", [{"nummer": 1, "melder": "a"}, {"nummer": 2, "melder": "a"}]),
            ("FROM auftraege", [{"streitfaelle": 2, "gedenken": 0}]),
            ("FROM spielernamen", [{"zahl": 1234}]),
            ("FROM parzellen", [{"art": "parzelle", "zahl": 40}, {"art": "gruppe", "zahl": 5},
                                {"art": "wolke", "zahl": 2}]),
            ("SUM(CASE WHEN LOWER(spieler)", [{"summe": 1500000, "treuhand": 7}]),
        ):
            if stueck in sql:
                return zeilen
        return [{"zahl": 0}] if "COUNT(*)" in sql else []

    monkeypatch.setattr(fdb, "frage", frage)
    return gefragt


def _einer(tmp_path, port=25950):
    from app.db.session import SessionLocal

    with SessionLocal() as db:
        return _server(db, tmp_path, "welt", port=port).id


def _werte(html: str) -> dict[str, str]:
    """Name -> Wert aus allen Kacheln, ohne Markup."""
    raus = {}
    for block in re.findall(r'<a class="fm-aufgabe.*?</a>', html, re.S):
        name, wert = re.findall(r"<span[^>]*>(.*?)</span>", block, re.S)
        raus[re.sub(r"<br>.*", "", name, flags=re.S).strip()] = wert.strip()
    return raus


def test_die_zahlen_stehen_da(client, tmp_path, spiel, monkeypatch):
    from app.services import entbannung_service, shop_takt_service

    monkeypatch.setattr(entbannung_service, "offene_zahl", lambda: 4)
    monkeypatch.setattr(shop_takt_service, "offene_bestellungen", lambda: 6)
    server_id = _einer(tmp_path)
    _anmelden(client, "super_admin")
    seite = client.get("/freimarken").text
    werte = _werte(seite)
    assert werte["Offene Bestellungen"] == "6" and werte["Entbannungsanträge"] == "4"
    assert werte["Meldungen von Spielern"] == "3" and werte["Streitfälle"] == "2"
    assert werte["Fehlerberichte"] == "2"
    assert werte["Gedenk-Anträge"] == "0", "eine echte 0 bleibt eine 0"
    assert werte["Spieler"] == "1.234"
    assert werte["Belegte Parzellen"] == "40", "das Grundstück zählt seine Felder nicht doppelt"
    assert werte["Geld im Umlauf"] == "1.500.000 Mark"
    assert werte["Probephase"] == "aus" and werte["Wartungspause"] == "nein"
    assert werte["Letztes Backup"] == "noch keins"
    assert werte["Offene Punkte vor der Eröffnung"] == "noch nicht geprüft"
    assert f'action="/servers/{server_id}/start"' in seite
    assert "Gestoppt" in seite and "/stop" not in seite


def test_tote_spieldatenbank_heisst_nicht_erreichbar(client, tmp_path, monkeypatch):
    """Nie eine 0 - und nach der ersten Absage keine zweite Frage."""
    from app.services import freimarken_db_service as fdb

    gefragt = []

    def tot(server, sql, werte=None, *, grenze=500):
        gefragt.append(sql)
        raise fdb.FreimarkenDbFehler("Die Freimarken-Datenbank ist nicht erreichbar.")

    monkeypatch.setattr(fdb, "frage", tot)
    _einer(tmp_path)
    _anmelden(client, "super_admin")
    antwort = client.get("/freimarken")
    assert antwort.status_code == 200
    werte = _werte(antwort.text)
    for name in ("Meldungen von Spielern", "Streitfälle", "Gedenk-Anträge", "Spieler",
                 "Belegte Parzellen", "Geld im Umlauf", "Entbannungsanträge"):
        assert werte[name] == "nicht erreichbar", name
    assert werte["Offene Bestellungen"] == "unbekannt (Shop-Takt aus)"
    assert werte["Probephase"] == "aus", "der Rest bleibt"
    assert len(gefragt) == 1


def test_eine_fehlende_tabelle_kostet_nur_ihre_zahl(client, tmp_path, spiel, monkeypatch):
    from app.services import freimarken_db_service as fdb
    from app.services import freimarken_vorgaenge_service as fv

    def fehlt(server):
        raise fdb.FreimarkenDbFehler("fehlt eine Tabelle")

    monkeypatch.setattr(fv, "offene_zahlen", fehlt)
    _einer(tmp_path)
    _anmelden(client, "super_admin")
    werte = _werte(client.get("/freimarken").text)
    assert werte["Streitfälle"] == "nicht erreichbar" and werte["Spieler"] == "1.234"


def test_haengende_datenbanken_addieren_sich_nicht(client, tmp_path, monkeypatch):
    """Zwei stumme Datenbanken zusammen eine Frist - und danach Ruhe statt neuer Fristen."""
    from app.services import entbannung_service
    from app.services import freimarken_db_service as fdb
    from app.services import freimarken_uebersicht_service as fu

    monkeypatch.setattr(fu, "FRIST_SEKUNDEN", 0.4)
    gefragt = []

    def stumm(*_a, **_k):
        gefragt.append(1)
        time.sleep(1.5)
        raise fdb.FreimarkenDbFehler("antwortet nicht")

    monkeypatch.setattr(fdb, "frage", stumm)
    monkeypatch.setattr(entbannung_service, "offene_zahl", stumm)
    _einer(tmp_path)
    _anmelden(client, "super_admin")
    beginn = time.monotonic()
    seite = client.get("/freimarken").text
    gebraucht = time.monotonic() - beginn
    # 0,4 s Frist, nicht 2 x 1,5 s; der Rest ist die Seite selbst.
    assert gebraucht < 1.4, gebraucht
    assert _werte(seite)["Spieler"] == "nicht erreichbar"
    assert len(gefragt) == 2
    client.get("/freimarken")
    assert len(gefragt) == 2, "waehrend der Ruhe wird nicht noch einmal gefragt"


def test_ein_laufender_takt_heisst_nie_aus(client, tmp_path, spiel, monkeypatch):
    """Nach dem Start des Managers und bei haengendem Takt fehlt der Wert, obwohl er an ist."""
    from app.db.session import SessionLocal
    from app.services import shop_service, shop_takt_service

    monkeypatch.setattr(shop_takt_service, "offene_bestellungen", lambda: None)
    _einer(tmp_path)
    with SessionLocal() as db:
        shop_service.setze_takt(db, True)
        db.commit()
    _anmelden(client, "super_admin")
    werte = _werte(client.get("/freimarken").text)
    assert werte["Offene Bestellungen"] == "unbekannt (kein aktueller Wert)"


def test_ohne_server_ein_ruhiger_leerzustand(client):
    _anmelden(client, "super_admin")
    seite = client.get("/freimarken").text
    assert "Noch kein Freimarken-Server" in seite
    assert "/servers/create?freimarken=1" in seite and "Spielzahlen" not in seite
    client.post("/logout")
    _anmelden(client, "moderator")
    seite = client.get("/freimarken").text
    assert "nur der Super-Admin" in seite and "/servers/create" not in seite


def test_ein_moderator_sieht_nur_was_er_oeffnen_darf(client, tmp_path, spiel, monkeypatch):
    from app.services import shop_takt_service

    monkeypatch.setattr(shop_takt_service, "offene_bestellungen", lambda: 6)
    server_id = _einer(tmp_path)
    _anmelden(client, "moderator", sieht=[server_id])
    seite = client.get("/freimarken").text
    werte = _werte(seite)
    for name in ("Offene Bestellungen", "Probephase", "Wartungspause",
                 "Offene Punkte vor der Eroeffnung"):
        assert name not in werte, name
    assert werte["Meldungen von Spielern"] == "3"
    # Ohne Steuerrecht kein Knopf - dieselbe Frage wie in der Route.
    assert f"/servers/{server_id}/start" not in seite
    for ziel in re.findall(r'<a class="fm-aufgabe[^"]*" href="([^"]+)"', seite):
        assert client.get(ziel).status_code == 200, ziel


def test_steuern_fuehrt_zurueck_zur_uebersicht(client, tmp_path, spiel, monkeypatch):
    from app.api.routers import servers

    gerufen = []
    monkeypatch.setattr(servers, "start_server",
                        lambda db, server, user_id: (gerufen.append(server.id), (True, "ok"))[1])
    server_id = _einer(tmp_path)
    _anmelden(client, "super_admin")
    antwort = client.post(f"/servers/{server_id}/start", follow_redirects=False,
                          headers={"referer": "http://testserver/freimarken"})
    assert antwort.headers["location"] == "http://testserver/freimarken"
    assert gerufen == [server_id]


def test_ein_laufender_server_zeigt_stoppen_und_neustarten(client, tmp_path, spiel, monkeypatch):
    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.services import process_service

    monkeypatch.setattr(process_service, "refresh_runtime_states", lambda db, server: None)
    monkeypatch.setattr(process_service, "is_running", lambda server_id: True)
    monkeypatch.setattr(process_service, "get_player_counts", lambda server: (5, 60))
    server_id = _einer(tmp_path)
    with SessionLocal() as db:
        db.get(Server, server_id).status = "running"
        db.commit()
    _anmelden(client, "super_admin")
    seite = client.get("/freimarken").text
    assert "Läuft</p>" in seite and "5 von 60 Spielern online" in seite
    assert f"/servers/{server_id}/stop" in seite and f"/servers/{server_id}/restart" in seite
    assert f"/servers/{server_id}/start" not in seite


def test_fremder_prozess_ergibt_keine_erfundene_null(client, tmp_path, spiel, monkeypatch):
    """Laeuft der Server ausserhalb dieses Managers, kennt der die Spielerzahl nicht."""
    from app.services import process_service

    monkeypatch.setattr(process_service, "find_process_ids_for_server_path", lambda pfad: [4711])
    server_id = _einer(tmp_path)
    _anmelden(client, "super_admin")
    seite = client.get("/freimarken").text
    assert "Läuft</p>" in seite and f"/servers/{server_id}/stop" in seite
    assert "Spielerzahl unbekannt" in seite and "Spielern online" not in seite, "nie 0 von N"


def test_steht_der_server_sind_es_wirklich_null(client, tmp_path, spiel, monkeypatch):
    from app.services import process_service

    monkeypatch.setattr(process_service, "find_process_ids_for_server_path", lambda pfad: [])
    _einer(tmp_path)
    _anmelden(client, "super_admin")
    assert re.search(r"<p>0 von \S+ Spielern online", client.get("/freimarken").text)


def test_backup_probephase_und_startcheck(client, tmp_path, spiel, monkeypatch):
    from datetime import datetime, timedelta, timezone

    from app.db.session import SessionLocal
    from app.models.app_setting import AppSetting
    from app.models.backup import Backup
    from app.services import betrieb_service

    server_id = _einer(tmp_path)
    jetzt = datetime.now(timezone.utc)
    with SessionLocal() as db:
        for tage, stand in ((3, "success"), (1, "error")):
            db.add(Backup(server_id=server_id, backup_name=stand, storage_path="x",
                          status=stand, created_at=jetzt - timedelta(days=tage)))
        db.commit()
    monkeypatch.setattr(betrieb_service, "startcheck", lambda db, server: [
        {"stufe": "fehler", "titel": "a", "text": ""}, {"stufe": "ok", "titel": "b", "text": ""},
        {"stufe": "warnung", "titel": "c", "text": ""}])
    _anmelden(client, "super_admin")
    with SessionLocal() as db:
        for name, wert in (("probephase", "1"), ("probephase_namen", "Anna_1, Bert_2")):
            db.add(AppSetting(key=betrieb_service.PRAEFIX + name, value=wert))
        db.commit()
    vorher = _werte(client.get("/freimarken").text)
    assert vorher["Offene Punkte vor der Eröffnung"] == "noch nicht geprüft", \
        "die Übersicht rechnet den teuren Startcheck nie selbst"
    client.get("/freimarken/betrieb?pruefen=1")
    werte = _werte(client.get("/freimarken").text)
    assert werte["Offene Punkte vor der Eröffnung"].startswith("2 (Stand ")
    assert werte["Probephase"] == "an - 2 Namen auf der Liste"
    erwartet = (jetzt - timedelta(days=3)).astimezone().strftime("%d.%m.%Y %H:%M")
    assert werte["Letztes Backup"] == erwartet + " - das letzte ist gescheitert"


def test_ein_zugang_liest_die_config_nur_einmal(tmp_path, monkeypatch):
    from types import SimpleNamespace

    from app.services import freimarken_db_service as fdb

    gelesen = []
    zugang = fdb.Zugang("h", 1, "s", "b", "p")
    monkeypatch.setattr(fdb, "lies_zugang", lambda s: gelesen.append(s.base_path) or zugang)
    server, anderer = SimpleNamespace(base_path="a"), SimpleNamespace(base_path="b")
    with fdb.ein_zugang(server):
        assert fdb._zugang_fuer(server) is zugang and fdb._zugang_fuer(server) is zugang
        assert gelesen == ["a"]
        fdb._zugang_fuer(anderer)
        assert gelesen == ["a", "b"], "nie den Zugang eines anderen Servers"
    fdb._zugang_fuer(server)
    assert gelesen == ["a", "b", "a"], "nach dem Block gilt wieder die Datei"
