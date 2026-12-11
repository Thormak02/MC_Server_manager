"""Modpack-Version im Dashboard und in der Server-Detailansicht - wie die MC-Version.

Quelle ist allein ``pack_version`` aus server_modpack_states. Fehlt sie, steht nichts da:
weder die neueste bekannte Version beim Anbieter (das waere ein Update, das nie lief)
noch eine nackte CurseForge-Dateinummer.
"""

import re


def _login(client):
    antwort = client.post("/login", data={"username": "admin", "password": "admin123!"},
                          follow_redirects=False)
    assert antwort.status_code == 303


def _server_anlegen(client, tmp_path, name, port):
    ordner = tmp_path / name.replace(" ", "-").lower()
    ordner.mkdir(parents=True, exist_ok=True)
    (ordner / "start.bat").write_text("@echo off\n", encoding="utf-8")
    (ordner / "server.properties").write_text(
        f"level-name=world\nmax-players=20\nmotd=Alt\nserver-port={port}\n", encoding="utf-8")
    antwort = client.post("/servers/import/confirm", data={
        "name": name, "base_path": str(ordner), "server_type": "neoforge",
        "mc_version": "1.21.1", "start_mode": "bat",
        "start_bat_path": str(ordner / "start.bat"), "start_command": "",
    }, follow_redirects=False)
    assert antwort.status_code == 303
    return int(re.search(r"/servers/(\d+)", antwort.headers["location"]).group(1))


def _stand(server_id, **felder):
    import app.db.session as dbs
    from app.models.server_modpack_state import ServerModpackState

    with dbs.SessionLocal() as db:
        db.add(ServerModpackState(server_id=server_id, source="modrinth", **felder))
        db.commit()


def test_service_liefert_nur_server_mit_version(client, tmp_path):
    import app.db.session as dbs
    from app.services.modpack_anzeige_service import modpack_version, modpack_versionen

    _login(client)
    mit = _server_anlegen(client, tmp_path, "Pack Mit", 25601)
    ohne = _server_anlegen(client, tmp_path, "Pack Ohne", 25602)
    leer = _server_anlegen(client, tmp_path, "Pack Leer", 25603)
    _stand(mit, pack_name="All the Mods 10", pack_version="2.41")
    _stand(ohne, pack_name="Kein Stand", pack_version=None,
           last_known_version_label="9.99", current_version_id="123456")
    _ = leer   # gar kein Stand

    with dbs.SessionLocal() as db:
        alle = modpack_versionen(db, [mit, ohne, leer])
        assert alle == {mit: {"version": "2.41", "name": "All the Mods 10"}}
        assert modpack_version(db, ohne) is None
        assert modpack_versionen(db, []) == {}


def test_dashboard_und_detail_zeigen_die_version(client, tmp_path):
    _login(client)
    mit = _server_anlegen(client, tmp_path, "Pack Anzeige", 25611)
    _stand(mit, pack_name="ATM", pack_version="2.41")

    dashboard = client.get("/dashboard")
    assert dashboard.status_code == 200
    assert "Modpack 2.41" in dashboard.text

    detail = client.get(f"/servers/{mit}")
    assert detail.status_code == 200
    assert "Modpack-Version" in detail.text
    assert ">2.41<" in detail.text


def test_vorgemerkte_version_gilt_nicht_als_installiert(client, tmp_path):
    """queue_pending_install schreibt pack_version schon beim Vormerken auf die NEUE
    Version. Solange vorgemerkt ist (oder nach Verwerfen pending_version_id stehen
    bleibt), ist die installierte Version unbekannt - dann lieber nichts zeigen."""
    import app.db.session as dbs
    from app.models.pending_modpack_install import PendingModpackInstall
    from app.services.modpack_anzeige_service import modpack_versionen

    _login(client)
    offen = _server_anlegen(client, tmp_path, "Pack Offen", 25631)
    verworfen = _server_anlegen(client, tmp_path, "Pack Verworfen", 25632)
    fertig = _server_anlegen(client, tmp_path, "Pack Fertig", 25633)
    _stand(offen, pack_name="ATM", pack_version="3.00")
    _stand(verworfen, pack_name="ATM", pack_version="3.10", pending_version_id="v310")
    _stand(fertig, pack_name="ATM", pack_version="2.41", pending_version_id=None)
    with dbs.SessionLocal() as db:
        db.add(PendingModpackInstall(server_id=offen, preview_token="tok-offen-1",
                                     pack_name="ATM"))
        db.commit()
        assert modpack_versionen(db, [offen, verworfen, fertig]) == {
            fertig: {"version": "2.41", "name": "ATM"}}

    assert "Modpack 3.00" not in client.get("/dashboard").text
    detail = client.get(f"/servers/{verworfen}")
    assert detail.status_code == 200
    assert ">3.10<" not in detail.text


def test_ohne_version_wird_nichts_angezeigt(client, tmp_path):
    _login(client)
    ohne = _server_anlegen(client, tmp_path, "Pack Nichts", 25621)
    _stand(ohne, pack_name="ATM", pack_version="",
           last_known_version_label="9.99", current_version_id="5550123")

    dashboard = client.get("/dashboard")
    assert "modpack-version" not in dashboard.text
    assert "9.99" not in dashboard.text

    detail = client.get(f"/servers/{ohne}")
    assert "Modpack-Version" not in detail.text
    assert "5550123" not in detail.text
