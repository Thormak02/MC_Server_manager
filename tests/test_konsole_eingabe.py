"""Konsole als Kommandofenster: Eingabe in der Konsole, Senden per fetch mit JSON-Antwort.

Geprueft wird die Server-Seite davon: Die Vorlage zeigt die Eingabezeile nur, wer
senden darf; der alte POST liefert mit ``Accept: application/json`` JSON statt
Umleitung und Flash, ohne den Kopf bleibt er wie er war; die Rechte sind dieselben.
"""


def _login(client, name="admin", passwort="admin123!"):
    antwort = client.post("/login", data={"username": name, "password": passwort},
                          follow_redirects=False)
    assert antwort.status_code == 303


def _nutzer(db, rolle, name):
    from app.core.security import hash_password
    from app.models.user import User

    person = User(username=name, password_hash=hash_password("Egal12345!"),
                  role=rolle, is_active=True)
    db.add(person)
    db.commit()
    db.refresh(person)
    return person


def _server(db, tmp_path, *, slug, port):
    from app.models.server import Server

    basis = tmp_path / slug
    basis.mkdir(parents=True, exist_ok=True)
    (basis / "server.properties").write_text(
        f"level-name=world\nserver-port={port}\n", encoding="utf-8")
    server = Server(name=slug, slug=slug, server_type="paper", mc_version="26.3",
                    base_path=str(basis), port=port, status="stopped",
                    start_mode="command", start_command="java -jar server.jar")
    db.add(server)
    db.commit()
    db.refresh(server)
    return server


def _nur_ansehen(db, person, server):
    from app.models.server_permission import ServerPermission

    db.add(ServerPermission(user_id=person.id, server_id=server.id, can_view=True,
                            can_console=False, can_restart=False, can_manage=False))
    db.commit()


JSON = {"Accept": "application/json"}


def test_admin_tippt_in_der_konsole_ohne_extra_feld(client, tmp_path):
    from app.db.session import SessionLocal

    with SessionLocal() as db:
        server_id = _server(db, tmp_path, slug="konsole-zeile", port=25811).id
    _login(client)

    seite = client.get(f"/servers/{server_id}/console")
    assert seite.status_code == 200
    html = seite.text
    assert 'id="console-command"' in html
    assert 'id="konsole-zeile"' in html
    assert "konsole-pausiert" in html
    assert "css/console.css" in html
    assert "js/console.js" in html
    # Das alte Formular "Befehl, z.B. say Hallo" mit Senden-Knopf darunter ist weg;
    # ein Knopf bleibt nur fuer Browser ohne JavaScript.
    assert "Befehl, z.B. say Hallo" not in html
    vor_noscript = html.split("<noscript>")[0]
    assert ">Senden</button>" not in vor_noscript


def test_json_post_antwortet_ohne_umleitung_und_ohne_flash(client, tmp_path):
    from app.db.session import SessionLocal

    with SessionLocal() as db:
        server_id = _server(db, tmp_path, slug="konsole-json", port=25812).id
    _login(client)

    antwort = client.post(f"/servers/{server_id}/console/command",
                          data={"command": "say hallo"}, headers=JSON,
                          follow_redirects=False)
    assert antwort.status_code == 200
    daten = antwort.json()
    assert daten["ok"] is False
    assert "nicht aktiv" in daten["meldung"]

    # Die Meldung ging per JSON zurueck - sie darf nicht beim naechsten Aufruf
    # noch einmal als Hinweis auftauchen.
    seite = client.get(f"/servers/{server_id}/console")
    assert "Server ist nicht aktiv" not in seite.text


def test_ohne_json_kopf_bleibt_der_alte_weg(client, tmp_path):
    from app.db.session import SessionLocal

    with SessionLocal() as db:
        server_id = _server(db, tmp_path, slug="konsole-alt", port=25813).id
    _login(client)

    antwort = client.post(f"/servers/{server_id}/console/command",
                          data={"command": "say hallo"}, follow_redirects=False)
    assert antwort.status_code == 303
    assert antwort.headers["location"].endswith(f"/servers/{server_id}/console")


def test_wer_nur_ansehen_darf_bekommt_keine_eingabe_und_kein_senden(client, tmp_path):
    from app.db.session import SessionLocal

    with SessionLocal() as db:
        server = _server(db, tmp_path, slug="konsole-lesen", port=25814)
        person = _nutzer(db, "moderator", "konsole-leser")
        _nur_ansehen(db, person, server)
        server_id = server.id
    _login(client, "konsole-leser", "Egal12345!")

    seite = client.get(f"/servers/{server_id}/console")
    assert seite.status_code == 200
    assert 'id="console-output"' in seite.text
    assert 'id="console-command"' not in seite.text

    antwort = client.post(f"/servers/{server_id}/console/command",
                          data={"command": "say hallo"}, headers=JSON,
                          follow_redirects=False)
    assert antwort.status_code == 403


def test_json_post_ohne_anmeldung_gibt_401(client, tmp_path):
    from app.db.session import SessionLocal

    with SessionLocal() as db:
        server_id = _server(db, tmp_path, slug="konsole-anon", port=25815).id

    antwort = client.post(f"/servers/{server_id}/console/command",
                          data={"command": "say hallo"}, headers=JSON,
                          follow_redirects=False)
    assert antwort.status_code == 401


def test_absage_kommt_auch_im_json_und_steht_im_buch(client, tmp_path):
    """Ein Moderator mit Konsolenrecht schickt einen Admin-Befehl: Absage im JSON,
    Eintrag im Audit-Log - derselbe Weg wie beim Formular."""
    from sqlalchemy import select

    from app.db.session import SessionLocal
    from app.models.audit_log import AuditLog
    from app.models.server_permission import ServerPermission

    with SessionLocal() as db:
        server = _server(db, tmp_path, slug="konsole-absage", port=25816)
        person = _nutzer(db, "moderator", "konsole-mod")
        db.add(ServerPermission(user_id=person.id, server_id=server.id, can_view=True,
                                can_console=True))
        db.commit()
        server_id = server.id
    _login(client, "konsole-mod", "Egal12345!")

    antwort = client.post(f"/servers/{server_id}/console/command",
                          data={"command": "op Jemand"}, headers=JSON,
                          follow_redirects=False)
    assert antwort.status_code == 200
    daten = antwort.json()
    assert daten["ok"] is False
    assert "Admin-Rechte" in daten["meldung"]

    with SessionLocal() as db:
        eintraege = list(db.scalars(select(AuditLog).where(
            AuditLog.action == "server.console_command_denied",
            AuditLog.server_id == server_id)))
    assert eintraege


def test_websocket_schickt_so_viel_vorgeschichte_wie_die_seite_zeigt():
    """Die Seite leert ihre Ausgabe beim Verbinden und baut sie aus der Vorgeschichte
    des Websockets neu auf - beide Zahlen muessen gleich sein."""
    import inspect

    from app.api.routers import console as console_router
    from app.websocket import console_ws

    assert "limit_lines=400" in inspect.getsource(console_router.console_page)
    assert "limit=400" in inspect.getsource(console_ws.console_websocket)


def test_seite_gibt_console_js_die_nutzer_id_fuer_den_verlauf(client, tmp_path):
    """Der Verlauf im Browser haengt an Nutzer UND Server (console.js)."""
    from sqlalchemy import select

    from app.db.session import SessionLocal
    from app.models.user import User

    with SessionLocal() as db:
        server_id = _server(db, tmp_path, slug="konsole-nutzer", port=25817).id
        admin_id = db.scalar(select(User.id).where(User.username == "admin"))
    _login(client)

    html = client.get(f"/servers/{server_id}/console").text
    assert f"window.MCSM_CONSOLE_USER_ID = {admin_id};" in html


def test_websocket_ohne_anmeldung_schliesst_ohne_textzeile(client, tmp_path):
    """Ohne Anmeldung kommt sofort 1008 und keine Zeile vorweg - console.js leert die
    Ausgabe bei der ersten Nachricht, eine Textzeile loeschte die Vorgeschichte."""
    import pytest
    from starlette.websockets import WebSocketDisconnect

    from app.db.session import SessionLocal

    with SessionLocal() as db:
        server_id = _server(db, tmp_path, slug="konsole-ws-anon", port=25818).id

    with client.websocket_connect(f"/ws/servers/{server_id}/console") as ws:
        with pytest.raises(WebSocketDisconnect) as fehler:
            ws.receive_text()
    assert fehler.value.code == 1008
