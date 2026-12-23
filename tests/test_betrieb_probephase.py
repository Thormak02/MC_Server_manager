"""Probephase [C59]: Whitelist per Schalter im Betrieb statt von Hand.

Der Serverprozess ist gemockt (process_service); geprueft wird, was in server.properties,
im Merker und an der Konsole ankommt.
"""
from __future__ import annotations

import json
from pathlib import Path

import pytest

from test_betrieb_startbereit import _server


def _speichern(db, b, **aenderung):
    werte = {k: str(int(v)) if isinstance(v, bool) else str(v) for k, v in b.alle(db).items()}
    werte.update({k: str(int(v)) if isinstance(v, bool) else str(v)
                  for k, v in aenderung.items()})
    return b.speichere(db, werte)


def _props(server, schluessel):
    from app.services import properties_service

    return properties_service.lies_wert(Path(server.base_path) / "server.properties", schluessel)


def _ohne_faden(monkeypatch, b):
    gestartet = []
    monkeypatch.setattr(b, "starte_namenseintrag", lambda server: gestartet.append(server.id))
    return gestartet


def test_c59_an_setzt_properties_und_merker(tmp_path, client, monkeypatch):
    from app.services import betrieb_service as b

    server, db = _server(tmp_path, "pp-an", 25981)
    gestartet = _ohne_faden(monkeypatch, b)
    try:
        _speichern(db, b, probephase=True, probephase_namen="Ana, Bob_2")
        b.vor_dem_start(db, server)
    finally:
        db.close()
    assert _props(server, "white-list") == "true"
    assert _props(server, "enforce-whitelist") == "true"
    assert (Path(server.base_path) / b.PROBEPHASE_MERKER).is_file()
    assert gestartet == [server.id]


def test_c59_aus_ohne_merker_laesst_betreiber_whitelist(tmp_path, client, monkeypatch):
    from app.services import betrieb_service as b

    server, db = _server(tmp_path, "pp-fremd", 25982)
    _ohne_faden(monkeypatch, b)
    (Path(server.base_path) / "server.properties").write_text(
        "level-name=world\nwhite-list=true\n", encoding="utf-8", newline="\n")
    try:
        b.vor_dem_start(db, server)  # Schalter aus (Vorgabe)
    finally:
        db.close()
    assert _props(server, "white-list") == "true"


def test_c59_aus_mit_merker_schaltet_ab(tmp_path, client, monkeypatch):
    from app.services import betrieb_service as b

    server, db = _server(tmp_path, "pp-ab", 25983)
    _ohne_faden(monkeypatch, b)
    try:
        _speichern(db, b, probephase=True)
        b.vor_dem_start(db, server)
        _speichern(db, b, probephase=False)
        b.vor_dem_start(db, server)
    finally:
        db.close()
    assert _props(server, "white-list") == "false"
    assert _props(server, "enforce-whitelist") == "false"
    assert not (Path(server.base_path) / b.PROBEPHASE_MERKER).exists()


def test_c59_betreiber_whitelist_bekommt_keinen_merker(tmp_path, client, monkeypatch):
    from app.services import betrieb_service as b

    server, db = _server(tmp_path, "pp-eigen", 25984)
    _ohne_faden(monkeypatch, b)
    (Path(server.base_path) / "server.properties").write_text(
        "white-list=true\n", encoding="utf-8", newline="\n")
    try:
        _speichern(db, b, probephase=True)
        b.vor_dem_start(db, server)
        _speichern(db, b, probephase=False)
        b.vor_dem_start(db, server)
    finally:
        db.close()
    assert _props(server, "white-list") == "true"


def test_c59_namenspruefung(tmp_path, client):
    from app.services import betrieb_service as b

    gut, schlecht = b.zerlege_namen("Ana, bob_2,ana, xy, Ein Name, tolleraberviel_zulangerName, ,Ok_12")
    assert gut == ["Ana", "bob_2", "Ok_12"]
    assert schlecht == ["xy", "Ein Name", "tolleraberviel_zulangerName"]
    server, db = _server(tmp_path, "pp-namen", 25985)
    try:
        satz = _speichern(db, b, probephase_namen="Ana, xy")
    finally:
        db.close()
    assert "xy" in satz and "ausgelassen" in satz


class _Konsole:
    def __init__(self, laeuft=True):
        self.befehle: list[str] = []
        self.laeuft = laeuft

    def installiere(self, monkeypatch):
        from app.services import process_service

        monkeypatch.setattr(process_service, "send_console_command",
                            lambda db, server, befehl, uid, **kw: (self.befehle.append(befehl)
                                                                   or (True, "ok")))
        monkeypatch.setattr(process_service, "is_running", lambda sid: self.laeuft)
        monkeypatch.setattr(process_service, "is_server_ready", lambda sid: self.laeuft)


def test_c59_nach_bereitmeldung_nur_fehlende_namen(tmp_path, client, monkeypatch):
    from app.services import betrieb_service as b

    konsole = _Konsole()
    konsole.installiere(monkeypatch)
    server, db = _server(tmp_path, "pp-bereit", 25986)
    (Path(server.base_path) / "whitelist.json").write_text(
        json.dumps([{"uuid": "x", "name": "ANA"}]), encoding="utf-8")
    monkeypatch.setattr(b, "BEREIT_TAKT_SEKUNDEN", 0.01)
    try:
        _speichern(db, b, probephase=True, probephase_namen="Ana, Bob_2")
        b._nach_bereitmeldung(server.id)
    finally:
        db.close()
    # Nach "Done" gleicht der Faden ganz ab: whitelist on (Merker entsteht), dann die Namen.
    assert konsole.befehle == ["whitelist on", "whitelist add Bob_2"]


def test_c59_speichern_bei_laufendem_server_wendet_sofort_an(tmp_path, client, monkeypatch):
    from app.services import betrieb_service as b

    konsole = _Konsole()
    konsole.installiere(monkeypatch)
    server, db = _server(tmp_path, "pp-live", 25987)
    merker = Path(server.base_path) / b.PROBEPHASE_MERKER
    try:
        _speichern(db, b, probephase=True, probephase_namen="Ana")
        assert b.wende_probephase_an_laufende(db)
        assert konsole.befehle == ["whitelist on", "whitelist add Ana"]
        assert merker.is_file()
        konsole.befehle.clear()
        _speichern(db, b, probephase=False)
        b.wende_probephase_an_laufende(db)
        assert konsole.befehle == ["whitelist off"]
        # [R59-Pruefung] Der Merker bleibt: Erst der naechste Start nimmt white-list und
        # enforce-whitelist auf der Platte zurueck und raeumt ihn weg.
        assert merker.read_text(encoding="utf-8") == b.MERKER_AN
        konsole.befehle.clear()
        _speichern(db, b, probephase=True)  # wieder an: der Merker zaehlt, nicht die Platte
        b.wende_probephase_an_laufende(db)
        # Die Attrappe fuehrt keine whitelist.json: der Name geht erneut hinaus.
        assert konsole.befehle == ["whitelist on", "whitelist add Ana"]
    finally:
        db.close()


def test_r59_aus_im_laufbetrieb_dann_start_nimmt_alles_zurueck(tmp_path, client, monkeypatch):
    """Live ausgeschaltet, danach Neustart: white-list UND enforce-whitelist werden false,
    der Merker ist danach weg."""
    from app.services import betrieb_service as b

    konsole = _Konsole()
    konsole.installiere(monkeypatch)
    _ohne_faden(monkeypatch, b)
    server, db = _server(tmp_path, "pp-live-neu", 25995)
    merker = Path(server.base_path) / b.PROBEPHASE_MERKER
    try:
        _speichern(db, b, probephase=True, probephase_namen="Ana")
        b.vor_dem_start(db, server)
        assert _props(server, "enforce-whitelist") == "true"
        _speichern(db, b, probephase=False)
        b.wende_probephase_an_laufende(db)
        konsole.laeuft = False
        b.vor_dem_start(db, server)
    finally:
        db.close()
    assert _props(server, "white-list") == "false"
    assert _props(server, "enforce-whitelist") == "false"
    assert not merker.exists()


def test_r59_gescheiterter_konsolenbefehl_aendert_den_merker_nicht(tmp_path, client,
                                                                   monkeypatch):
    from app.services import betrieb_service as b, process_service

    konsole = _Konsole()
    konsole.installiere(monkeypatch)
    monkeypatch.setattr(process_service, "send_console_command",
                        lambda *a, **k: (False, "Befehl konnte nicht gesendet werden"))
    server, db = _server(tmp_path, "pp-live-kaputt", 25996)
    merker = Path(server.base_path) / b.PROBEPHASE_MERKER
    try:
        _speichern(db, b, probephase=True)
        assert "nicht gesendet" in b.wende_probephase_an(db, server)
        # Der Merker entsteht VOR dem Befehl: Der naechste Start setzt die Whitelist sicher.
        assert merker.read_text(encoding="utf-8") == b.MERKER_AN
        _speichern(db, b, probephase=False)
        assert "nicht gesendet" in b.wende_probephase_an(db, server)
        assert merker.read_text(encoding="utf-8") == b.MERKER_AN
    finally:
        db.close()


def test_r59_betreiber_whitelist_im_laufbetrieb_nur_namen(tmp_path, client, monkeypatch):
    from app.services import betrieb_service as b

    konsole = _Konsole()
    konsole.installiere(monkeypatch)
    server, db = _server(tmp_path, "pp-live-schon", 25997)
    (Path(server.base_path) / "server.properties").write_text(
        "white-list=true\n", encoding="utf-8", newline="\n")
    try:
        _speichern(db, b, probephase=True, probephase_namen="Ana")
        b.wende_probephase_an(db, server)
    finally:
        db.close()
    assert konsole.befehle == ["whitelist add Ana"]
    assert not (Path(server.base_path) / b.PROBEPHASE_MERKER).exists()


def test_r59_betreiber_whitelist_beim_start_bleibt_ganz_unberuehrt(tmp_path, client,
                                                                    monkeypatch):
    """[R59-Pruefung] Ohne Merker bei schon gesetzter Whitelist: auch enforce-whitelist bleibt,
    wie der Betreiber es hatte - auch nach dem Ausschalten."""
    from app.services import betrieb_service as b

    server, db = _server(tmp_path, "pp-eigen-enforce", 25980)
    _ohne_faden(monkeypatch, b)
    (Path(server.base_path) / "server.properties").write_text(
        "white-list=true\nenforce-whitelist=false\n", encoding="utf-8", newline="\n")
    try:
        _speichern(db, b, probephase=True)
        b.vor_dem_start(db, server)
        assert _props(server, "enforce-whitelist") == "false"
        _speichern(db, b, probephase=False)
        b.vor_dem_start(db, server)
    finally:
        db.close()
    assert _props(server, "white-list") == "true"
    assert _props(server, "enforce-whitelist") == "false"


def test_c59_startcheck_zeile(tmp_path, client):
    from app.services import betrieb_service as b

    server, db = _server(tmp_path, "pp-check", 25988)
    try:
        _speichern(db, b, probephase=True, probephase_namen="Ana, Bob_2")
        punkte = {p["titel"]: p for p in b.startcheck(db, server)}
    finally:
        db.close()
    assert punkte["Probephase"]["text"].startswith("an (2 Namen)")
    assert "Whitelist" in punkte


def test_c59_laufend_anschalten_mit_betreiber_whitelist_ohne_merker(tmp_path, client, monkeypatch):
    from app.services import betrieb_service as b

    konsole = _Konsole()
    konsole.installiere(monkeypatch)
    server, db = _server(tmp_path, "pp-live-eigen", 25989)
    (Path(server.base_path) / "server.properties").write_text(
        "white-list=true\n", encoding="utf-8", newline="\n")
    merker = Path(server.base_path) / b.PROBEPHASE_MERKER
    try:
        _speichern(db, b, probephase=True)
        b.wende_probephase_an_laufende(db)
        assert not merker.exists()
        konsole.befehle.clear()
        _speichern(db, b, probephase=False)
        b.wende_probephase_an_laufende(db)
        assert konsole.befehle == []  # die Whitelist gehoert dem Betreiber
    finally:
        db.close()


def test_c59_ohne_freimarken_und_nicht_laufend_nichts(tmp_path, client, monkeypatch):
    from app.services import betrieb_service as b

    konsole = _Konsole()
    konsole.installiere(monkeypatch)
    server, db = _server(tmp_path, "pp-frei", 25990, freimarken=False)
    try:
        _speichern(db, b, probephase=True, probephase_namen="Ana")
        assert b.wende_probephase_an(db, server) == ""
        assert b.vor_dem_start(db, server) == []
        assert _props(server, "white-list") is None
        server.freimarken_enabled = True
        konsole.laeuft = False
        assert b.wende_probephase_an(db, server) == ""
        assert konsole.befehle == []
    finally:
        db.close()


def test_c59_schreibfehler_setzt_keinen_merker(tmp_path, client, monkeypatch):
    from app.services import betrieb_service as b, properties_service

    server, db = _server(tmp_path, "pp-fehler", 25991)
    merker = Path(server.base_path) / b.PROBEPHASE_MERKER
    try:
        _speichern(db, b, probephase=True)
        monkeypatch.setattr(properties_service, "schreibe_wert", lambda *a, **k: "kaputt")
        assert b.setze_probephase(db, server) == "kaputt"
        # [R59-Pruefung] Der Merker steht VOR dem Schreiben: Ein Schreibfehler laesst den
        # Manager zustaendig, der naechste Start versucht es wieder.
        assert merker.is_file()
        merker.unlink()
        # Aus mit Merker, aber Schreibfehler: Merker bleibt.
        merker.write_text("x\n", encoding="utf-8", newline="\n")
        _speichern(db, b, probephase=False)
        assert b.setze_probephase(db, server) == "kaputt"
        assert merker.is_file()
    finally:
        db.close()


def test_c59_faden_gibt_nach_frist_auf_und_meldet(tmp_path, client, monkeypatch):
    from app.services import betrieb_service as b
    from app.services.console_service import console_service

    konsole = _Konsole()
    konsole.installiere(monkeypatch)
    from app.services import process_service
    monkeypatch.setattr(process_service, "is_server_ready", lambda sid: False)
    monkeypatch.setattr(b, "BEREIT_FRIST_SEKUNDEN", 0.05)
    monkeypatch.setattr(b, "BEREIT_TAKT_SEKUNDEN", 0.01)
    server, db = _server(tmp_path, "pp-frist", 25992)
    try:
        _speichern(db, b, probephase=True, probephase_namen="Ana")
        b._nach_bereitmeldung(server.id)
    finally:
        db.close()
    assert konsole.befehle == []
    assert any("Probephase" in z for z in console_service.get_recent_lines(server.id, 5))


def test_c59_faden_endet_wenn_server_aus_ist(tmp_path, client, monkeypatch):
    from app.services import betrieb_service as b, process_service

    konsole = _Konsole(laeuft=False)
    konsole.installiere(monkeypatch)
    monkeypatch.setattr(b, "BEREIT_FRIST_SEKUNDEN", 30.0)
    monkeypatch.setattr(b, "ANLAUF_FRIST_SEKUNDEN", 0.05)
    monkeypatch.setattr(b, "BEREIT_TAKT_SEKUNDEN", 0.01)
    server, db = _server(tmp_path, "pp-aus", 25993)
    try:
        _speichern(db, b, probephase=True, probephase_namen="Ana")
        b._nach_bereitmeldung(server.id)  # kam nie an: endet nach der Anlauffrist
    finally:
        db.close()
    assert konsole.befehle == []


def test_r59_faden_wartet_bis_der_prozess_da_ist(tmp_path, client, monkeypatch):
    """[R59-Pruefung] Der Faden startet in vor_dem_start, VOR Popen und dem Eintrag in die
    Registry. Er darf "laeuft nicht" dann nicht als "beendet" lesen."""
    from app.services import betrieb_service as b, process_service

    konsole = _Konsole()
    konsole.installiere(monkeypatch)
    takte = {"n": 0}

    def laeuft(sid):
        takte["n"] += 1
        return takte["n"] > 3  # erst nach drei Takten registriert

    monkeypatch.setattr(process_service, "is_running", laeuft)
    monkeypatch.setattr(process_service, "is_server_ready", lambda sid: takte["n"] > 6)
    monkeypatch.setattr(b, "BEREIT_TAKT_SEKUNDEN", 0.01)
    server, db = _server(tmp_path, "pp-anlauf", 25998)
    try:
        _speichern(db, b, probephase=True, probephase_namen="Ana")
        b._nach_bereitmeldung(server.id)
    finally:
        db.close()
    assert konsole.befehle == ["whitelist on", "whitelist add Ana"]


@pytest.mark.parametrize("fall", ["zu_spaet", "gescheitert"])
def test_r62_die_konsole_nennt_die_seite_wie_die_leiste(tmp_path, client, monkeypatch, fall):
    """Die Probephase steht auf "Start und Wartung" - "Betrieb-Einstellungen" ist eine
    andere Seite, dort gibt es sie nicht."""
    from app.services import betrieb_service as b, process_service
    from app.services.console_service import console_service
    from app.services.freimarken_leiste_service import GRUPPEN

    def kaputt(db, server):
        raise RuntimeError

    zeilen: list[str] = []
    monkeypatch.setattr(console_service, "append_output", lambda sid, text: zeilen.append(text))
    monkeypatch.setattr(process_service, "is_running", lambda sid: True)
    monkeypatch.setattr(process_service, "is_server_ready", lambda sid: fall == "gescheitert")
    monkeypatch.setattr(b, "BEREIT_FRIST_SEKUNDEN", 0)
    monkeypatch.setattr(b, "wende_probephase_an", kaputt)
    server, db = _server(tmp_path, "pp-seite-" + fall[:3], 25977)
    try:
        b._nach_bereitmeldung(server.id)
    finally:
        db.close()
    name = next(titel for _, _, eintraege in GRUPPEN
                for _, ziel, titel, _ in eintraege if ziel == "/freimarken/betrieb")
    assert len(zeilen) == 1 and f'unter "{name}" erneut speichern' in zeilen[0]


def test_r59_schreibfehler_vor_dem_start_bleibt_nicht_offen(tmp_path, client, monkeypatch):
    """[R59-Pruefung] Scheitert das Schreiben von white-list vor dem Start, setzt der Faden
    nach Done die Whitelist per Konsole - der Server bleibt nicht offen."""
    from app.services import betrieb_service as b, properties_service

    konsole = _Konsole()
    konsole.installiere(monkeypatch)
    monkeypatch.setattr(b, "BEREIT_TAKT_SEKUNDEN", 0.01)
    server, db = _server(tmp_path, "pp-offen", 25979)
    echt = properties_service.schreibe_wert
    try:
        _speichern(db, b, probephase=True)
        monkeypatch.setattr(properties_service, "schreibe_wert", lambda *a, **k: "kaputt")
        assert b.setze_probephase(db, server) == "kaputt"
        monkeypatch.setattr(properties_service, "schreibe_wert", echt)
        b._nach_bereitmeldung(server.id)
    finally:
        db.close()
    assert konsole.befehle[0] == "whitelist on"


def test_r59_im_startfenster_ausgeschaltet_whitelist_off_nach_done(tmp_path, client,
                                                                     monkeypatch):
    from app.services import betrieb_service as b

    konsole = _Konsole(laeuft=False)
    konsole.installiere(monkeypatch)
    gestartet = _ohne_faden(monkeypatch, b)
    server, db = _server(tmp_path, "pp-fenster", 25978)
    try:
        _speichern(db, b, probephase=True)
        b.vor_dem_start(db, server)  # Merker entsteht, Faden startet
        server.status = "starting"
        _speichern(db, b, probephase=False)
        satz = b.wende_probephase_an(db, server)  # noch kein Prozess
        assert "startet gerade" in satz and len(gestartet) == 2
        konsole.laeuft = True
        monkeypatch.setattr(b, "BEREIT_TAKT_SEKUNDEN", 0.01)
        b._nach_bereitmeldung(server.id)  # der echte Faden nach Done
    finally:
        db.close()
    assert konsole.befehle == ["whitelist off"]


def test_r59_extern_laufender_server_meldet_statt_still(tmp_path, client, monkeypatch):
    from app.services import betrieb_service as b

    konsole = _Konsole(laeuft=False)
    konsole.installiere(monkeypatch)
    server, db = _server(tmp_path, "pp-extern", 25977)
    try:
        _speichern(db, b, probephase=True)
        server.status = "running"
        assert "ausserhalb des Managers" in b.wende_probephase_an(db, server)
        server.status = "stopped"
        assert b.wende_probephase_an(db, server) == ""
    finally:
        db.close()
    assert konsole.befehle == []


def test_r59_whitelist_gross_geschrieben_gilt_als_an(tmp_path, client, monkeypatch):
    """Paper liest white-list=TRUE als an (Boolean.parseBoolean): eine Betreiber-Whitelist."""
    from app.services import betrieb_service as b

    server, db = _server(tmp_path, "pp-gross", 25976)
    _ohne_faden(monkeypatch, b)
    (Path(server.base_path) / "server.properties").write_text(
        "white-list=TRUE\n", encoding="utf-8", newline="\n")
    try:
        _speichern(db, b, probephase=True)
        b.vor_dem_start(db, server)
        _speichern(db, b, probephase=False)
        b.vor_dem_start(db, server)
    finally:
        db.close()
    assert not (Path(server.base_path) / b.PROBEPHASE_MERKER).exists()
    assert _props(server, "white-list") == "TRUE"


def test_r59_faden_endet_wenn_der_prozess_wieder_endet(tmp_path, client, monkeypatch):
    from app.services import betrieb_service as b, process_service
    from app.services.console_service import console_service

    konsole = _Konsole()
    konsole.installiere(monkeypatch)
    takte = {"n": 0}

    def laeuft(sid):
        takte["n"] += 1
        return 2 <= takte["n"] <= 4  # kommt an, stirbt vor "Done"

    monkeypatch.setattr(process_service, "is_running", laeuft)
    monkeypatch.setattr(process_service, "is_server_ready", lambda sid: False)
    monkeypatch.setattr(b, "BEREIT_TAKT_SEKUNDEN", 0.01)
    monkeypatch.setattr(b, "ANLAUF_FRIST_SEKUNDEN", 30.0)
    server, db = _server(tmp_path, "pp-stirbt", 25999)
    vorher = list(console_service.get_recent_lines(server.id, 50))
    try:
        _speichern(db, b, probephase=True, probephase_namen="Ana")
        b._nach_bereitmeldung(server.id)  # endet, sonst haengt der Test
    finally:
        db.close()
    assert konsole.befehle == []
    assert list(console_service.get_recent_lines(server.id, 50)) == vorher, "keine Fristmeldung"


def test_c59_vor_dem_start_startet_echten_faden(tmp_path, client, monkeypatch):
    from app.services import betrieb_service as b

    server, db = _server(tmp_path, "pp-faden", 25994)
    aufrufe = []
    monkeypatch.setattr(b, "_nach_bereitmeldung",
                        lambda sid, nummer=None: aufrufe.append((sid, nummer)))
    try:
        _speichern(db, b, probephase=True)
        b.vor_dem_start(db, server)
        b.vor_dem_start(db, server)
    finally:
        db.close()
    import time
    for _ in range(100):
        if len(aufrufe) == 2:
            break
        time.sleep(0.02)
    assert [n for _s, n in aufrufe] == [aufrufe[0][1], aufrufe[0][1] + 1]
    assert b._NAMEN_FAEDEN[server.id] == aufrufe[1][1]


def test_r59_speichern_schaltet_nur_beim_wechsel_ab(client, monkeypatch):
    """[R59-Pruefung] Das Speichern einer anderen Einstellung sendet kein "whitelist off";
    nur der Wechsel an -> aus tut es. Ist die Probephase aus und bleibt aus: gar nichts."""
    from test_betrieb_startbereit import _anmelden

    from app.db.session import SessionLocal
    from app.services import betrieb_service as b

    aufrufe = []
    monkeypatch.setattr(b, "wende_probephase_an_laufende",
                        lambda db, abschalten=True: aufrufe.append(abschalten) or [])
    _anmelden(client, "super_admin", "chef")
    with SessionLocal() as db:
        werte = {k: str(int(v)) if isinstance(v, bool) else str(v)
                 for k, v in b.alle(db).items()}

    def speichern(**aenderung):
        werte.update(aenderung)
        antwort = client.post("/freimarken/betrieb/einstellungen", data=werte,
                              follow_redirects=False)
        assert antwort.status_code == 303

    speichern(probephase="0", log_frist_tage="14")
    assert aufrufe == []
    speichern(probephase="1")
    speichern(log_frist_tage="15")
    speichern(probephase="0")
    speichern(log_frist_tage="16")
    assert aufrufe == [False, False, True]


def test_r59_faden_meldet_einen_fehler_in_der_konsole(tmp_path, client, monkeypatch):
    from app.services import betrieb_service as b
    from app.services.console_service import console_service

    konsole = _Konsole()
    konsole.installiere(monkeypatch)
    monkeypatch.setattr(b, "BEREIT_TAKT_SEKUNDEN", 0.01)

    def kaputt(db, server, **kw):
        raise RuntimeError("weg")

    monkeypatch.setattr(b, "wende_probephase_an", kaputt)
    server, db = _server(tmp_path, "pp-faden-fehler", 25975)
    try:
        _speichern(db, b, probephase=True, probephase_namen="Ana")
        b._nach_bereitmeldung(server.id)  # wirft nicht
    finally:
        db.close()
    zeilen = console_service.get_recent_lines(server.id, 5)
    assert any("Probephase: nicht abgeglichen (RuntimeError)" in z for z in zeilen)


def test_r59_whitelist_json_ohne_liste(tmp_path, client):
    from app.services import betrieb_service as b

    server, db = _server(tmp_path, "pp-json-null", 25974)
    db.close()
    (Path(server.base_path) / "whitelist.json").write_text("null", encoding="utf-8")
    assert b._whitelist_namen(server) == set()
