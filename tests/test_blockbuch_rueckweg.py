"""Blockbuch im Manager: Moderator sucht, nur ein Admin rollt zurueck [12.12.2026].

Zwei Riegel an zwei Wegen zur selben Tat, und beide werden hier gefragt:

* die Konsole - ``stufe_fuer_befehl`` stuft ``freimarken blockbuch zurueck`` (auch als
  ``fm``, hinter ``execute ... run`` und mit Namensraum) auf Admin; die Suche bleibt frei;
* die Seite - ``POST /freimarken/<id>/blockbuch/zurueck`` weist einen Moderator mit 403
  ab und sendet fuer einen Admin genau die Zeile, die das Plugin liest.
"""
from __future__ import annotations

import pytest

from app.services import freimarken_blockbuch_service as bb


@pytest.mark.parametrize("befehl", [
    "freimarken blockbuch zurueck 5 60 bei altfurt 1 2 3",
    "freimarken blockbuch zurueck 5 60 bei altfurt 1 2 3 bestaetigen",
    "/fm blockbuch zurueck 5 60",
    "freimarken:freimarken blockbuch zurueck 5 60",
    "FREIMARKEN Blockbuch ZURUECK 5 60",
    "execute as @a run freimarken blockbuch zurueck 5 60",
    "return run fm blockbuch zurueck 5 60 bei altfurt 1 2 3 bestaetigen",
])
def test_zurueckrollen_ist_admin_sache(befehl):
    from app.services.process_service import STUFE_ADMIN, stufe_fuer_befehl

    stufe, grund = stufe_fuer_befehl(befehl)
    assert stufe == STUFE_ADMIN, befehl
    assert "zurueck" in grund


@pytest.mark.parametrize("befehl", [
    "freimarken blockbuch",
    "freimarken blockbuch 1 2 3",
    "fm blockbuch Anna",
    "say freimarken blockbuch zurueck",     # in einer Chatnachricht
    "freimarken zurueck blockbuch",          # andere Reihenfolge ist kein Zweig
])
def test_die_suche_bleibt_frei(befehl):
    from app.services.process_service import stufe_fuer_befehl

    assert stufe_fuer_befehl(befehl) == ("", ""), befehl


def test_die_zeile_ist_die_des_plugins():
    assert bb.rueckroll_befehl(welt="freimarken:altfurt", x="-10", y="-61", z="7",
                               radius="12", minuten="90") == \
        "freimarken blockbuch zurueck 12 90 bei altfurt -10 -61 7"
    assert bb.rueckroll_befehl(welt="altfurt", x=1, y=2, z=3, radius=4, minuten=5,
                               bestaetigen=True, spieler="Anna_1") == \
        "freimarken blockbuch zurueck 4 5 bei altfurt 1 2 3 bestaetigen Anna_1"


@pytest.mark.parametrize("felder", [
    {"welt": "", "x": 1, "y": 2, "z": 3, "radius": 4, "minuten": 5},
    {"welt": "alt furt", "x": 1, "y": 2, "z": 3, "radius": 4, "minuten": 5},
    {"welt": "altfurt", "x": "a", "y": 2, "z": 3, "radius": 4, "minuten": 5},
    {"welt": "altfurt", "x": 1, "y": 2, "z": 3, "radius": 0, "minuten": 5},
    {"welt": "altfurt", "x": 1, "y": 2, "z": 3, "radius": 4, "minuten": -1},
    {"welt": "altfurt", "x": 1, "y": 2, "z": 3, "radius": 4, "minuten": 5,
     "bestaetigen": True, "spieler": "Anna\nop X"},
])
def test_unlesbares_geht_nicht_an_die_konsole(felder):
    with pytest.raises(bb.RueckwegFehler):
        bb.rueckroll_befehl(**felder)


def _nutzer(db, rolle, name):
    from app.core.security import hash_password
    from app.models.user import User

    person = User(username=name, password_hash=hash_password("Egal12345!"),
                  role=rolle, is_active=True)
    db.add(person)
    db.commit()
    db.refresh(person)
    return person


def _aufbau(client, tmp_path, *, rolle, name, port, konsole=True):
    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.models.server_permission import ServerPermission

    basis = tmp_path / name
    (basis / "plugins" / "Freimarken").mkdir(parents=True, exist_ok=True)
    (basis / "server.properties").write_text("level-name=world\n", encoding="utf-8")
    with SessionLocal() as db:
        person = _nutzer(db, rolle, name)
        server = Server(name=name, slug=name, server_type="paper", mc_version="26.3",
                        base_path=str(basis), port=port, status="stopped",
                        start_mode="command", start_command="java -jar server.jar",
                        freimarken_enabled=True)
        db.add(server)
        db.commit()
        db.refresh(server)
        db.add(ServerPermission(user_id=person.id, server_id=server.id, can_view=True,
                                can_console=konsole, can_restart=False,
                                can_edit_files=False, can_manage=False))
        db.commit()
        server_id = server.id
    assert client.post("/login", data={"username": name, "password": "Egal12345!"},
                       follow_redirects=False).status_code == 303
    return server_id


FORMULAR = {"welt": "freimarken:altfurt", "x": "1", "y": "-61", "z": "3",
            "radius": "8", "minuten": "60", "grund": "Grief 44m-probe"}


def _gesendet(monkeypatch):
    from app.services import process_service

    zeilen: list[str] = []

    def senden(db, server, befehl, user_id, **_):
        zeilen.append(befehl)
        return True, "Befehl gesendet."

    monkeypatch.setattr(process_service, "send_console_command", senden)
    return zeilen


def test_moderator_rollt_nicht_zurueck(client, tmp_path, monkeypatch):
    zeilen = _gesendet(monkeypatch)
    server_id = _aufbau(client, tmp_path, rolle="moderator", name="44m-mod", port=25941)
    antwort = client.post(f"/freimarken/{server_id}/blockbuch/zurueck", data=FORMULAR,
                          follow_redirects=False)
    assert antwort.status_code == 403
    assert zeilen == []


def test_admin_ohne_konsolenrecht_rollt_nicht_zurueck(client, tmp_path, monkeypatch):
    zeilen = _gesendet(monkeypatch)
    server_id = _aufbau(client, tmp_path, rolle="admin", name="44m-adm-ohne",
                        port=25942, konsole=False)
    antwort = client.post(f"/freimarken/{server_id}/blockbuch/zurueck", data=FORMULAR,
                          follow_redirects=False)
    assert antwort.status_code == 403
    assert zeilen == []


def test_admin_sendet_vorschau_und_bestaetigung(client, tmp_path, monkeypatch):
    zeilen = _gesendet(monkeypatch)
    server_id = _aufbau(client, tmp_path, rolle="admin", name="44m-adm", port=25943)
    antwort = client.post(f"/freimarken/{server_id}/blockbuch/zurueck", data=FORMULAR,
                          follow_redirects=False)
    assert antwort.status_code == 303
    client.post(f"/freimarken/{server_id}/blockbuch/zurueck",
                data=dict(FORMULAR, bestaetigen="1", spieler="Anna"),
                follow_redirects=False)
    assert zeilen == ["freimarken blockbuch zurueck 8 60 bei altfurt 1 -61 3",
                      "freimarken blockbuch zurueck 8 60 bei altfurt 1 -61 3 bestaetigen Anna"]


def test_moderator_kommt_auch_ueber_die_konsole_nicht_durch(client, tmp_path):
    """Der zweite Weg zur selben Tat: die Konsolenseite. Abgewiesen VOR dem Senden (der
    Server laeuft nicht - sonst hiesse die Absage "nicht aktiv") und protokolliert."""
    from sqlalchemy import select

    from app.db.session import SessionLocal
    from app.models.audit_log import AuditLog
    from app.models.server import Server
    from app.services.process_service import send_console_command

    with SessionLocal() as db:
        person = _nutzer(db, "moderator", "44m-mod-konsole")
        basis = tmp_path / "44m-k"
        basis.mkdir()
        server = Server(name="44m-k", slug="44m-k", server_type="paper", mc_version="26.3",
                        base_path=str(basis), port=25944, status="running",
                        start_mode="command", start_command="java -jar server.jar")
        db.add(server)
        db.commit()
        db.refresh(server)
        ok, meldung = send_console_command(
            db, server, "fm blockbuch zurueck 8 60 bei altfurt 1 2 3 bestaetigen", person.id)
        abgewiesen = list(db.scalars(select(AuditLog).where(
            AuditLog.action == "server.console_command_denied")))
        ok_suche, meldung_suche = send_console_command(
            db, server, "fm blockbuch Anna", person.id)

    assert ok is False and "Admin-Rechte" in meldung
    assert any("blockbuch zurueck" in (e.details or "") for e in abgewiesen)
    assert "Admin-Rechte" not in meldung_suche
