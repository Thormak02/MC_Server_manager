"""Entbannungsantraege im Manager (40g): lesen und beantworten ab Moderator; Annehmen
schickt "strafe aufheben" ueber send_console_command, nie in die Tabelle des Plugins."""
from __future__ import annotations

import pytest

import shop_attrappe as sa

NUMMER = "EB-ABCDEFGH"
SPIELER = "11111111-aaaa-4aaa-8aaa-111111111111"


def _anmelden(client, rolle, name):
    from app.core.security import hash_password
    from app.db.session import SessionLocal
    from app.models.user import User

    with SessionLocal() as db:
        person = User(username=name, password_hash=hash_password("Egal12345!"), role=rolle,
                      is_active=True)
        db.add(person)
        db.commit()
        nummer = person.id
    assert client.post("/login", data={"username": name, "password": "Egal12345!"},
                       follow_redirects=False).status_code == 303
    return nummer


def _server(tmp_path, name="stadt", port=25932, *, shop=True):
    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.services import shop_service

    with SessionLocal() as db:
        server = Server(name=name, slug=name, server_type="paper", mc_version="26.3",
                        base_path=str(tmp_path / name), port=port, status="running",
                        start_mode="command", start_command="x", freimarken_enabled=True)
        db.add(server)
        db.commit()
        if shop:
            shop_service.setze_shop_server(db, server.id)
            db.commit()
        return server.id


@pytest.fixture
def seite(monkeypatch):
    engine = sa.baue_seite(monkeypatch)
    with engine.begin() as v:
        v.exec_driver_sql(
            "INSERT INTO entbannungsantraege VALUES (?, ?, ?, ?, ?, ?)",
            (NUMMER, SPIELER, "Anna", 7, "<script>x</script>\nBitte", sa.zeit_text()))
    return engine


def _stand(engine):
    return sa.zeilen(engine, "SELECT * FROM entbannungsstand")


@pytest.mark.parametrize("pfad", ["/entbannungen"])
def test_40g_ohne_anmeldung_zur_anmeldung(client, pfad):
    antwort = client.get(pfad, follow_redirects=False)
    assert antwort.status_code == 303 and antwort.headers["location"].split("?")[0] == "/login"


def test_40g_view_only_sieht_nichts(client, seite):
    _anmelden(client, "view_only", "gast")
    assert client.get("/entbannungen", follow_redirects=False).status_code == 403
    assert client.post("/entbannungen/antworten", data={"nummer": NUMMER, "zustand":
                       "abgelehnt"}, follow_redirects=False).status_code == 403
    assert _stand(seite) == []


def test_40g_moderator_liest_maskiert_und_lehnt_ab(client, seite):
    _anmelden(client, "moderator", "mod")
    text = client.get("/entbannungen").text
    assert NUMMER in text and "&lt;script&gt;" in text and "<script>x" not in text
    assert 'href="/entbannungen"' in text
    antwort = client.post("/entbannungen/antworten", data={
        "nummer": NUMMER, "zustand": "abgelehnt", "antwort": "Noch\nnicht"},
        follow_redirects=False)
    assert antwort.status_code == 303
    zeile, = _stand(seite)
    assert (zeile["zustand"], zeile["antwort"], zeile["bearbeiter"]) == (
        "abgelehnt", "Noch nicht", "mod")
    # Ein zweites Mal aendert nichts.
    client.post("/entbannungen/antworten", data={"nummer": NUMMER, "zustand": "angenommen"})
    assert [z["zustand"] for z in _stand(seite)] == ["abgelehnt"]


def test_40g_annehmen_sendet_strafe_aufheben(client, seite, monkeypatch, tmp_path):
    plugin = sa.Plugin(monkeypatch)
    server_id = _server(tmp_path)
    _anmelden(client, "super_admin", "chef")
    client.post("/entbannungen/antworten", data={
        "nummer": NUMMER, "zustand": "angenommen", "antwort": "Willkommen", "senden": "ja"})
    assert [g["server_id"] for g in plugin.gesendet] == [server_id]
    assert [g["befehl"] for g in plugin.gesendet] == [
        "strafe aufheben 7 Entbannungsantrag " + NUMMER + " angenommen"]
    assert [z["zustand"] for z in _stand(seite)] == ["angenommen"]
    from app.db.session import SessionLocal
    from app.models.audit_log import AuditLog

    with SessionLocal() as db:
        assert [a.details for a in db.query(AuditLog).filter(
            AuditLog.action == "entbannung.antwort")] == [
            "angenommen: " + NUMMER + " | Befehl: strafe aufheben 7 Entbannungsantrag "
            + NUMMER + " angenommen"]


def test_40g_annehmen_ohne_server_zeigt_den_befehl(client, seite, monkeypatch):
    plugin = sa.Plugin(monkeypatch)
    _anmelden(client, "moderator", "mod")
    client.post("/entbannungen/antworten", data={"nummer": NUMMER, "zustand": "angenommen",
                                                 "server_id": ""}, follow_redirects=False)
    assert plugin.gesendet == []
    seite_text = client.get("/entbannungen").text
    assert "strafe aufheben 7 Entbannungsantrag " + NUMMER in seite_text


def test_40g_annehmen_geht_nur_an_den_shop_server(client, seite, monkeypatch, tmp_path):
    # Zwei Freimarken-Server: "aaa" steht alphabetisch vorn, die Bannnummer stammt aber aus
    # der Datenbank des Shop-Servers "zzz". Auch eine eingeschleuste server_id zaehlt nicht.
    plugin = sa.Plugin(monkeypatch)
    fremd = _server(tmp_path, "aaa", 25934, shop=False)
    shop_id = _server(tmp_path, "zzz", 25935)
    _anmelden(client, "super_admin", "chef")
    seite_text = client.get("/entbannungen").text
    assert "Konsole von zzz" in seite_text and ">aaa<" not in seite_text
    client.post("/entbannungen/antworten", data={
        "nummer": NUMMER, "zustand": "angenommen", "senden": "ja", "server_id": str(fremd)})
    assert [g["server_id"] for g in plugin.gesendet] == [shop_id]


def test_40g_ohne_shop_server_nur_befehl(client, seite, monkeypatch, tmp_path):
    plugin = sa.Plugin(monkeypatch)
    _server(tmp_path, "aaa", 25936, shop=False)
    _anmelden(client, "super_admin", "chef")
    assert "Kein Shop-Server gesetzt" in client.get("/entbannungen").text
    client.post("/entbannungen/antworten", data={
        "nummer": NUMMER, "zustand": "angenommen", "senden": "ja"}, follow_redirects=False)
    assert plugin.gesendet == []
    assert "strafe aufheben 7" in client.get("/entbannungen").text


def test_40g_verwerfen_sendet_nichts(client, seite, monkeypatch, tmp_path):
    plugin = sa.Plugin(monkeypatch)
    _server(tmp_path)
    _anmelden(client, "moderator", "mod")
    client.post("/entbannungen/antworten", data={"nummer": NUMMER, "zustand": "verworfen",
                                                 "senden": "ja"})
    assert plugin.gesendet == [] and [z["zustand"] for z in _stand(seite)] == ["verworfen"]


def test_40g_verwaiste_antworten_raeumt_der_takt(client, seite):
    from app.services import entbannung_service

    with seite.begin() as v:
        v.exec_driver_sql("INSERT INTO entbannungsstand VALUES (?, ?, ?, ?, ?)",
                          ("EB-ZZZZZZZZ", "abgelehnt", "", "mod", sa.zeit_text()))
    _anmelden(client, "moderator", "mod")
    client.get("/entbannungen")
    assert len(_stand(seite)) == 1  # GET schreibt nicht
    assert entbannung_service.raeume_verwaiste_auf() == 1
    assert _stand(seite) == []


def test_40g_saetze_bestehen_die_weisse_liste():
    from app.services import entbannung_service as es
    from app.services import spielerseite_db_service as sdb

    for satz in (es.SQL_LISTE, es.SQL_EINER, es.SQL_OFFENE_ZAHL):
        sdb.pruefe_satz(satz, schreiben=False)
    for satz in (es.SQL_ANTWORTEN, es.SQL_VERWAISTE_LOESCHEN):
        sdb.pruefe_satz(satz, schreiben=True)
