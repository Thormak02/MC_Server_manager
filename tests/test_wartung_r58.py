"""Wartungspause eines Freimarken-Servers [R58, Nutzerentscheid 22.12.2026].

Nur tmp_path: Prozess, Datenbank und stop_server sind Attrappen. Der Antwort-Faden und der
Sleep-Proxy laufen mit echtem Socket auf 127.0.0.1.
"""
from __future__ import annotations

import itertools
import json
import shutil
import socket
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import MagicMock

import pytest

from app.services import eingang_service as E
from app.services import mc_protocol as mp
from app.services import wartung_service as W

UUID = "0f8fad5b-d9cb-469f-a165-70867728950e"
NAMEN = ("Mueller", "Zuhause", "Diamant", "Bei Mueller")


@pytest.fixture()
def daten(tmp_path, monkeypatch):
    """Datenordner (Eingang, Export, live-start.log) im Probeordner; Prozess aus."""
    import app.core.config as config
    from app.services import process_service

    monkeypatch.setenv("MCSM_DATA_DIR", str(tmp_path / "daten"))
    config.get_settings.cache_clear()
    zaehler = itertools.count(1)
    # Zwei Exporte in derselben Sekunde hiessen sonst gleich.
    monkeypatch.setattr(W, "_stempel", lambda: f"20261222-12{next(zaehler):04d}")
    monkeypatch.setattr(process_service, "is_running", lambda sid: False)
    monkeypatch.setattr(process_service, "find_process_ids_for_server_path", lambda p: [])
    gestoppt: list = []
    monkeypatch.setattr(process_service, "stop_server",
                        lambda db, server, uid, **k: gestoppt.append(k) or (True, "gestoppt"))
    monkeypatch.setattr(W, "texte", lambda db: ("MOTD-Probe", "Trenn-Probe"))
    _db_antwortet(monkeypatch)
    yield SimpleNamespace(wurzel=tmp_path / "daten", gestoppt=gestoppt)
    W.anzeigen_alle_aus()
    W._VORBEREITUNG.clear()
    config.get_settings.cache_clear()


def _db_antwortet(monkeypatch):
    from app.services import freimarken_db_service

    zeilen = {
        "parzellen": [{"id": 3, "art": "ladeneinheit", "x": 10, "z": -4, "eigentuemer": UUID,
                       "name": "Haus Mueller"}],
        "grundstuecke": [{"id": 9, "von_x": 0, "von_z": 0, "bis_x": 15, "bis_z": 15,
                          "eigentuemer": UUID}],
        "kistenshop": [{"schild_x": 1, "schild_y": 64, "schild_z": 2, "kiste_x": 1,
                        "kiste_y": 63, "kiste_z": 2, "besitzer": UUID,
                        "warenname": "Diamant"}],
        "heimat_punkte": [{"art": "heim", "x": 1.6, "y": 64.0, "z": -2.2, "besitzer": UUID,
                           "name": "Zuhause"}],
        "ladenmiete": [{"einheit": "laden-3", "mieter": UUID}],
        "hausmiete": [{"haus": "haus-7", "mieter": UUID, "schildtext": "Bei Mueller"}],
    }

    def frage(server, sql, werte=None, *, grenze=500):
        tabelle = sql.split(" FROM ")[1].split()[0]
        return zeilen[tabelle]

    monkeypatch.setattr(freimarken_db_service, "frage", frage)


def _server(tmp_path: Path, *, sleep: bool = True, port: int | None = None, sid: int = 581):
    basis = tmp_path / "srv"
    welt = basis / "world" / "dimensions" / "freimarken" / "altfurt"
    (welt / "region").mkdir(parents=True)
    (welt / "region" / "r.0.0.mca").write_bytes(b"alt" * 100)
    (welt / "level.dat").write_bytes(b"lvl")
    (basis / "world" / "session.lock").write_bytes(b"\xe2\x98\x83")
    (basis / "server.properties").write_text("level-name=world\nserver-ip=127.0.0.1\n",
                                             encoding="utf-8", newline="\n")
    return SimpleNamespace(id=sid, name="Probe Server", base_path=str(basis),
                           freimarken_enabled=True, sleep_enabled=sleep, port=port,
                           status="stopped")


def _welt(server) -> Path:
    return W.weltordner(server)


def _liefere(server, *, basis: str, aendern: bytes = b"neu" * 100,
             halb: bool = False) -> dict:
    """Eine Ruecklieferung in data/eingang/wartung, wie der NAS-Spiegel sie ablegt."""
    eingang = W.eingang_wartung()
    if eingang.exists():
        shutil.rmtree(eingang)
    export = Path((W.lies_zustand(server) or {}).get("export") or "")
    quelle = export / W.WELT if export.name else _welt(server)
    shutil.copytree(quelle, eingang / W.WELT)
    (eingang / W.WELT / "region" / "r.0.0.mca").write_bytes(aendern)
    (eingang / W.WELT / W.LOCK).write_bytes(b"x")  # gehoert nicht in die Live-Welt
    abdruck = E.ordner_abdruck(eingang)
    (eingang / E.MARKE).write_text(abdruck + "\nbasis: " + basis + "\n", encoding="utf-8")
    if halb:
        (eingang / W.WELT / "level.dat").unlink()
    return {"abdruck": abdruck}


def _beginne(server):
    ok, satz = W.beginne(None, server, minuten=5, user_id=1, faden=False)
    assert ok, satz
    zustand = W.lies_zustand(server)
    assert zustand["phase"] == "bereit", zustand
    return zustand


# ------------------------------------------------------------------ Zustand

def test_zustand_rund(tmp_path):
    server = _server(tmp_path)
    assert not W.in_wartung(server) and W.lies_zustand(server) is None
    W.schreibe_zustand(server, {"seit": "2026-12-22 10:00:00", "stempel": "s",
                                "export": "x", "basis": "abc", "phase": "bereit"})
    assert W.in_wartung(server)
    assert W.lies_zustand(server)["basis"] == "abc"
    W._merke(server, "eingespielt", {"abdruck": "a1", "am": "jetzt"})
    W._merke(server, "eingespielt", {"abdruck": "a1", "am": "spaeter"})
    assert [e["am"] for e in W.lies_merker(server)["eingespielt"]] == ["spaeter"]
    W._loesche_zustand(server)
    assert not W.in_wartung(server)
    assert W.lies_merker(server)["eingespielt"], "der Merker uebersteht das Ende der Pause"


# ------------------------------------------------------------------ Beginnen

def test_beginne_bei_gestopptem_server(tmp_path, daten):
    server = _server(tmp_path)
    zustand = _beginne(server)
    assert not daten.gestoppt, "ein gestoppter Server wird nicht noch einmal gestoppt"
    export = Path(zustand["export"])
    assert export.parent == daten.wurzel / "backups" / "wartung"
    assert export.name.startswith("probe-server-")
    assert zustand["basis"] == E.ordner_abdruck(_welt(server))
    assert export.name.endswith(zustand["stempel"]), "der Zustand nennt den Exportstempel"
    assert E.ordner_abdruck(export / W.WELT) == zustand["basis"]
    marke = E.vollstaendig(export)
    assert marke is not None and marke["basis"] == zustand["basis"], "Marke zuletzt, passend"
    roh = (export / W.BESITZ).read_text(encoding="utf-8")
    for verboten in (UUID, "eigentuemer", "besitzer", "mieter", "warenname", *NAMEN):
        assert verboten not in roh, verboten
    besitz = json.loads(roh)
    assert besitz["parzellen"] == [{"id": 3, "art": "ladeneinheit", "x": 10, "z": -4}]
    assert besitz["heimat_punkte"] == [{"art": "heim", "x": 2, "y": 64, "z": -2}]
    assert besitz["ladenmiete"] == [{"einheit": "laden-3"}]
    assert besitz["hausmiete"] == [{"haus": "haus-7"}]
    assert W.anzeige_texte(server.id) == ("MOTD-Probe", "Trenn-Probe")
    assert W.uebersicht(server)["phase"] == "bereit"
    from app.services import live_start_service

    protokoll = live_start_service.protokoll_datei().read_text(encoding="utf-8")
    assert "Wartungspause: Export fertig" in protokoll
    ok, satz = W.beginne(None, server, minuten=5, user_id=1, faden=False)
    assert not ok and "schon" in satz


def test_beginne_laufend_warnt_und_stoppt(tmp_path, daten, monkeypatch):
    from app.services import process_service

    server = _server(tmp_path)
    laeuft = {"ja": True}
    gesagt: list[str] = []
    monkeypatch.setattr(process_service, "is_running", lambda sid: laeuft["ja"])
    monkeypatch.setattr(process_service, "_send_server_message",
                        lambda srv, text: gesagt.append(text))

    def stop(db, srv, uid, **k):
        laeuft["ja"] = False
        daten.gestoppt.append(k)
        return True, "Server gestoppt."

    monkeypatch.setattr(process_service, "stop_server", stop)
    ok, _satz = W.beginne(None, server, minuten=0, user_id=1, faden=False)
    assert ok
    assert gesagt and "Wartungspause" in gesagt[0]
    assert daten.gestoppt == [{"graceful_timeout_seconds": W.STOPP_FRIST}]
    assert W.lies_zustand(server)["phase"] == "bereit"


def test_warnpunkte_vorlauf_eine_minute_zehn_sekunden(monkeypatch):
    from app.services import process_service

    gesagt: list[str] = []
    gewartet: list[float] = []
    monkeypatch.setattr(process_service, "_send_server_message",
                        lambda srv, text: gesagt.append(text))
    abbruch = SimpleNamespace(wait=lambda s: gewartet.append(s) or False)
    W._warne_und_warte(SimpleNamespace(id=1), 5, abbruch)
    assert gewartet == [0, 240, 50, 10]
    assert [t.split(" - ")[0] for t in gesagt] == [
        "Wartungspause in 5 Minuten", "Wartungspause in 1 Minute",
        "Wartungspause in 10 Sekunden"]


def test_datenbank_stumm_export_geht_trotzdem(tmp_path, daten, monkeypatch):
    from app.services import freimarken_db_service

    def stumm(*a, **k):
        raise freimarken_db_service.FreimarkenDbFehler("weg")

    monkeypatch.setattr(freimarken_db_service, "frage", stumm)
    server = _server(tmp_path)
    zustand = _beginne(server)
    besitz = json.loads((Path(zustand["export"]) / W.BESITZ).read_text(encoding="utf-8"))
    assert "fehler" in besitz and "parzellen" not in besitz


def test_beenden_bricht_die_vorbereitung_ab(tmp_path, daten, monkeypatch):
    """Abbruch waehrend der Warnung: kein Stopp, kein Zustand, Spieler hoeren es."""
    from app.services import process_service

    server = _server(tmp_path)
    gesagt: list[str] = []
    monkeypatch.setattr(process_service, "is_running", lambda sid: True)
    monkeypatch.setattr(process_service, "_send_server_message",
                        lambda srv, text: gesagt.append(text))
    import threading
    import time

    # faden=False in einem eigenen Faden: der echte Faden laese den Server aus der Datenbank.
    lauf = threading.Thread(target=W.beginne, args=(None, server),
                            kwargs={"minuten": 5, "user_id": 1, "faden": False})
    lauf.start()
    for _ in range(100):
        if gesagt:
            break
        time.sleep(0.02)
    assert W.in_wartung(server) and server.id in W._VORBEREITUNG
    ok, satz = W.beende_ohne_ruecklieferung(server)
    assert ok and not W.in_wartung(server)
    lauf.join(timeout=5)
    assert not lauf.is_alive() and server.id not in W._VORBEREITUNG
    assert not daten.gestoppt, "abgebrochen vor dem Stopp: der Server laeuft weiter"
    assert any("entfaellt" in t for t in gesagt)
    assert not W.in_wartung(server), "der Faden schreibt den Zustand nicht wieder"


# ------------------------------------------------------------------ Startsperre

class _Weiter(Exception):
    """Der Start ist ueber die Sperre hinaus gelaufen."""


def _start_attrappen(monkeypatch, tmp_path):
    from app.services import modpack_service, process_service

    def weiter(*a, **k):
        raise _Weiter()

    monkeypatch.setattr(process_service, "is_running", lambda sid: False)
    monkeypatch.setattr(process_service, "find_process_ids_for_server_path", lambda p: [])
    monkeypatch.setattr(modpack_service, "get_pending_install", weiter)
    server = _server(tmp_path, sid=582)
    W.schreibe_zustand(server, {"phase": "bereit", "basis": "b", "seit": "s"})
    return process_service, server


def test_startsperre_lehnt_automatische_starts_ab(tmp_path, daten, monkeypatch):
    process_service, server = _start_attrappen(monkeypatch, tmp_path)
    gerufen: list = []
    monkeypatch.setattr(W, "vor_dem_start", lambda srv: gerufen.append(srv) or (True, [], ""))
    db = MagicMock()
    assert process_service.start_server(db, server, None) == (False, W.SPERRE)
    assert process_service.start_server(db, server, 7, von_hand=False) == (False, W.SPERRE)
    server.status = "running"

    def stop(db, srv, uid, **k):
        srv.status = "restarting"
        return True, "gestoppt"

    monkeypatch.setattr(process_service, "stop_server", stop)
    assert process_service.restart_server(db, server, 7, von_hand=False) == (False, W.SPERRE)
    assert server.status == "stopped", "eine Absage laesst keinen Neustart-Zustand haengen"
    assert process_service.restart_server(db, server, None) == (False, W.SPERRE)
    assert not gerufen, "automatische Starts spielen nie etwas ein"


def test_startsperre_laesst_den_start_von_hand_zu(tmp_path, daten, monkeypatch):
    process_service, server = _start_attrappen(monkeypatch, tmp_path)
    gerufen: list = []
    monkeypatch.setattr(W, "vor_dem_start",
                        lambda srv: gerufen.append(srv) or (True, ["eingespielt"], "ok"))
    with pytest.raises(_Weiter):
        process_service.start_server(MagicMock(), server, 7)
    assert gerufen == [server]
    monkeypatch.setattr(W, "vor_dem_start", lambda srv: (False, ["passt nicht"], "passt nicht"))
    server.status = "stopped"
    assert process_service.start_server(MagicMock(), server, 7) == (False, "passt nicht")
    assert server.status == "stopped"


def test_ohne_wartung_bleibt_der_start_wie_er_war(tmp_path, daten, monkeypatch):
    process_service, server = _start_attrappen(monkeypatch, tmp_path)
    W._loesche_zustand(server)
    W.anzeige_an(server, "MOTD-Probe", "Trenn-Probe")  # Zustand von Hand geloescht
    with pytest.raises(_Weiter):
        process_service.start_server(MagicMock(), server, None)
    assert W.anzeige_texte(server.id) is None, "vor jedem Start ist die Anzeige weg"


# ------------------------------------------------------------------ Einspielen

def test_einspielen_bei_passender_basis(tmp_path, daten):
    server = _server(tmp_path)
    zustand = _beginne(server)
    lieferung = _liefere(server, basis=zustand["basis"])
    assert W.ruecklieferung_stand(server)["stand"] == "bereit"
    darf, zeilen, satz = W.vor_dem_start(server)
    assert darf, satz
    welt = _welt(server)
    assert (welt / "region" / "r.0.0.mca").read_bytes() == b"neu" * 100
    assert not (welt / W.LOCK).exists(), "session.lock der Lieferung kommt nicht mit"
    beiseite = list(Path(server.base_path).glob("altfurt-vor-wartung-*"))
    assert len(beiseite) == 1
    assert (beiseite[0] / "region" / "r.0.0.mca").read_bytes() == b"alt" * 100
    assert not list(Path(server.base_path).glob("altfurt-einspielen-*")), "Zwischenkopie weg"
    gemerkt = W.lies_merker(server)["eingespielt"]
    assert [e["abdruck"] for e in gemerkt] == [lieferung["abdruck"]]
    assert gemerkt[0]["welt"] == E.ordner_abdruck(welt)
    assert not W.in_wartung(server) and W.anzeige_texte(server.id) is None
    assert W.ruecklieferung_stand(server)["stand"] == "eingespielt"
    # [R59] Der Ausloeser fuer die Bundschilder im Plugin: der Abdruck der Ruecklieferung.
    stand = Path(server.base_path) / W.RUECKGABE_STAND
    assert stand.read_text(encoding="utf-8").strip() == lieferung["abdruck"]


def test_nie_zweimal_einspielen(tmp_path, daten):
    server = _server(tmp_path)
    zustand = _beginne(server)
    _liefere(server, basis=zustand["basis"])
    assert W.vor_dem_start(server)[0]
    eingespielt = E.ordner_abdruck(_welt(server))
    # Der NAS-Spiegel laesst die Lieferung liegen; die naechste Pause sieht sie wieder.
    _beginne(server)
    darf, _zeilen, satz = W.vor_dem_start(server)
    assert darf and "ohne Aenderung" in satz and "schon eingespielt" in satz
    assert E.ordner_abdruck(_welt(server)) == eingespielt
    assert len(list(Path(server.base_path).glob("altfurt-vor-wartung-*"))) == 1


def test_verworfen_bleibt_verworfen(tmp_path, daten):
    server = _server(tmp_path)
    zustand = _beginne(server)
    _liefere(server, basis=zustand["basis"])
    ok, satz = W.beende_ohne_ruecklieferung(server)
    assert ok and "verworfen" in satz and not W.in_wartung(server)
    assert W.anzeige_texte(server.id) is None
    # Neue Pause, Live-Welt unveraendert: dieselbe Basis - die Lieferung passte, ist aber
    # verworfen.
    assert _beginne(server)["basis"] == zustand["basis"]
    assert W.ruecklieferung_stand(server)["stand"] == "verworfen"
    darf, _zeilen, satz = W.vor_dem_start(server)
    assert darf and "verworfen" in satz
    assert (_welt(server) / "region" / "r.0.0.mca").read_bytes() == b"alt" * 100


def test_falsche_basis_abgelehnt(tmp_path, daten):
    server = _server(tmp_path)
    _beginne(server)
    _liefere(server, basis="f" * 64)
    assert W.ruecklieferung_stand(server)["stand"] == "passt_nicht"
    darf, _zeilen, satz = W.vor_dem_start(server)
    assert not darf and "passt nicht" in satz and "beenden ohne Ruecklieferung" in satz
    assert (_welt(server) / "region" / "r.0.0.mca").read_bytes() == b"alt" * 100
    assert W.in_wartung(server) and W.anzeige_texte(server.id) is not None


def test_veraenderte_live_welt_abgelehnt(tmp_path, daten):
    server = _server(tmp_path)
    zustand = _beginne(server)
    _liefere(server, basis=zustand["basis"])
    (_welt(server) / "region" / "r.0.0.mca").write_bytes(b"handarbeit")
    darf, _zeilen, satz = W.vor_dem_start(server)
    assert not darf and "veraendert" in satz
    assert (_welt(server) / "region" / "r.0.0.mca").read_bytes() == b"handarbeit"
    assert W.in_wartung(server)


def test_halbe_marke_kommt_noch_an(tmp_path, daten):
    server = _server(tmp_path)
    zustand = _beginne(server)
    _liefere(server, basis=zustand["basis"], halb=True)
    assert W.ruecklieferung_stand(server)["stand"] == "kommt_an"
    darf, _zeilen, satz = W.vor_dem_start(server)
    assert not darf and "kommt noch an" in satz
    assert W.in_wartung(server)
    # Dateien ganz ohne Marke: ebenso "kommt an", nicht "keine".
    (W.eingang_wartung() / E.MARKE).unlink()
    assert not W.vor_dem_start(server)[0]


def test_ohne_ruecklieferung_endet_die_pause(tmp_path, daten):
    server = _server(tmp_path)
    _beginne(server)
    assert W.ruecklieferung_stand(server)["stand"] == "keine"
    darf, _zeilen, satz = W.vor_dem_start(server)
    assert darf and "keine Ruecklieferung" in satz
    assert not W.in_wartung(server)
    assert (_welt(server) / "region" / "r.0.0.mca").read_bytes() == b"alt" * 100


# ------------------------------------------------------------------ Anzeige

def _handshake(next_state: int, port: int) -> bytes:
    nutzlast = (mp.encode_varint(0x00) + mp.encode_varint(769) + mp.encode_string("localhost")
                + int(port).to_bytes(2, "big") + mp.encode_varint(next_state))
    return mp.encode_varint(len(nutzlast)) + nutzlast


def _paket(nutzlast: bytes) -> bytes:
    return mp.encode_varint(len(nutzlast)) + nutzlast


def _lies_paket(verbindung: socket.socket) -> bytes:
    puffer = b""
    while True:
        try:
            laenge, anfang = mp.read_varint(puffer, 0)
            if len(puffer) >= anfang + laenge:
                return puffer[anfang:anfang + laenge]
        except mp.IncompletePacket:
            pass
        stueck = verbindung.recv(4096)
        assert stueck, "Verbindung zu frueh zu"
        puffer += stueck


def _frage_status(port: int) -> tuple[dict, int]:
    with socket.create_connection(("127.0.0.1", port), timeout=5) as verbindung:
        verbindung.sendall(_handshake(mp.NEXT_STATE_STATUS, port) + _paket(b"\x00"))
        antwort = _lies_paket(verbindung)
        assert antwort[0] == 0x00
        text, _ = mp._read_string(antwort, 1)
        verbindung.sendall(_paket(b"\x01" + (4711).to_bytes(8, "big", signed=True)))
        pong = _lies_paket(verbindung)
    assert pong[0] == 0x01
    return json.loads(text), int.from_bytes(pong[1:9], "big", signed=True)


def _versuche_login(port: int) -> str:
    with socket.create_connection(("127.0.0.1", port), timeout=5) as verbindung:
        verbindung.sendall(_handshake(mp.NEXT_STATE_LOGIN, port)
                           + _paket(b"\x00" + mp.encode_string("Probe") + b"\x00" * 16))
        antwort = _lies_paket(verbindung)
    assert antwort[0] == 0x00
    return json.loads(mp._read_string(antwort, 1)[0])["text"]


def _freier_port() -> int:
    with socket.socket() as probe:
        probe.bind(("127.0.0.1", 0))
        return probe.getsockname()[1]


def test_antwort_faden_motd_und_trennmeldung(tmp_path, daten):
    port = _freier_port()
    server = _server(tmp_path, sleep=False, port=port, sid=583)
    satz = W.anzeige_an(server, "MOTD-Probe", "Trenn-Probe")
    try:
        assert f"Port {port}" in satz
        status, pong = _frage_status(port)
        assert status["description"]["text"] == "MOTD-Probe"
        assert status["version"] == {"name": "Wartungspause", "protocol": 769}
        assert status["players"]["online"] == 0 and status["players"]["max"] == 0
        assert pong == 4711
        assert _versuche_login(port) == "Trenn-Probe"
    finally:
        W.anzeige_aus(server.id)
    with socket.socket() as probe:
        probe.bind(("127.0.0.1", port))  # Port frei fuer den Serverstart


def test_sleep_proxy_weckt_in_der_wartung_nicht(tmp_path, daten, monkeypatch,
                                                _never_really_start_a_server):
    from app.services import sleep_proxy_service as sp

    monkeypatch.setattr(sp, "_log", lambda *a, **k: None)
    monkeypatch.setattr(sp.process_service, "is_running", lambda sid: False)
    geweckt: list[int] = []
    monkeypatch.setattr(sp, "_wake_server", lambda sid, client, **k: geweckt.append(sid))
    server = _server(tmp_path, sleep=True, sid=584)
    W.anzeige_an(server, "MOTD-Probe", "Trenn-Probe")
    oeffentlich = sp.find_free_port()
    assert sp.start_proxy(server.id, oeffentlich, sp.find_free_port())
    try:
        assert _versuche_login(oeffentlich) == "Trenn-Probe"
        status, _pong = _frage_status(oeffentlich)
        assert status["description"]["text"] == "MOTD-Probe"
    finally:
        sp.stop_proxy(server.id)
        W.anzeige_aus(server.id)
    assert geweckt == [] and _never_really_start_a_server == []


def test_lobby_haelt_den_spieler_nicht_fest(tmp_path, daten):
    from app.services import lobby_service

    server = _server(tmp_path, sid=585)
    W.schreibe_zustand(server, {"phase": "bereit"})
    urteil = lobby_service._hard_join_verdict(server, "Probe")
    assert not urteil.ok and urteil.code == "wartung" and not urteil.retry


# ------------------------------------------------------------------ Oberflaeche

def _anmelden(client, rolle, name):
    from app.core.security import hash_password
    from app.db.session import SessionLocal
    from app.models.user import User

    with SessionLocal() as db:
        db.add(User(username=name, password_hash=hash_password("Egal12345!"), role=rolle,
                    is_active=True))
        db.commit()
    assert client.post("/login", data={"username": name, "password": "Egal12345!"},
                       follow_redirects=False).status_code == 303


def test_betriebsseite_und_rechte(client, tmp_path, monkeypatch):
    from app.db.session import SessionLocal
    from app.models.server import Server

    monkeypatch.setattr(W, "eingang_wartung", lambda: tmp_path / "eingang" / "wartung")
    with SessionLocal() as db:
        server = Server(name="wartung-probe", slug="wartung-probe", server_type="paper",
                        mc_version="26.3", base_path=str(tmp_path / "srv"), port=25981,
                        status="stopped", start_mode="command",
                        start_command="java -jar server.jar", freimarken_enabled=True)
        db.add(server)
        db.commit()
        server_id = server.id
    gerufen: list = []
    monkeypatch.setattr(W, "beginne", lambda db, srv, *, minuten, user_id:
                        gerufen.append((srv.id, minuten)) or (True, "beginnt"))
    _anmelden(client, "admin", "verwalter")
    assert client.get("/freimarken/betrieb").status_code == 200
    assert client.post(f"/freimarken/betrieb/wartung/{server_id}/beginnen",
                       data={"minuten": "3"}, follow_redirects=False).status_code == 403
    client.post("/logout")
    _anmelden(client, "super_admin", "chef")
    seite = client.get("/freimarken/betrieb").text
    assert "Wartungspause: wartung-probe" in seite and "keine Wartungspause" in seite
    assert "Wartungspause beginnen" in seite and 'name="minuten"' in seite
    antwort = client.post(f"/freimarken/betrieb/wartung/{server_id}/beginnen",
                          data={"minuten": "3"}, follow_redirects=False)
    assert antwort.status_code == 303 and gerufen == [(server_id, "3")]
    beendet = client.post(f"/freimarken/betrieb/wartung/{server_id}/beenden",
                          follow_redirects=False)
    assert beendet.status_code == 303
