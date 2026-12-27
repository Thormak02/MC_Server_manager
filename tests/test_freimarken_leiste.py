"""Die EINE Leiste des Freimarken-Bereichs und der EINE Server [R62].

Die wichtigste Probe ruft je Rolle jedes Ziel der gerenderten Leiste wirklich auf: Eine
Leiste, die ihre Stufen selbst noch einmal behauptet, waere mit einer falschen Stufe gruen.
"""
from __future__ import annotations

import re

import pytest

KENNWORT = "Egal12345!"
CONFIG = ("datenbank:\n  url: jdbc:mariadb://localhost:3306/freimarken\n"
          "  benutzer: probe\n  passwort: probe\nlaeden:\n  grundpreis: 100\n")


def _server(db, tmp_path, slug, *, port, freimarken=True):
    from app.models.server import Server

    basis = tmp_path / slug
    (basis / "plugins" / "Freimarken").mkdir(parents=True)
    (basis / "server.properties").write_text("level-name=world\n", encoding="utf-8")
    (basis / "plugins" / "Freimarken" / "config.yml").write_text(CONFIG, encoding="utf-8")
    server = Server(name=slug, slug=slug, server_type="paper", mc_version="26.3",
                    base_path=str(basis), port=port, status="stopped",
                    start_mode="command", start_command="java -jar server.jar",
                    freimarken_enabled=freimarken)
    db.add(server)
    db.commit()
    db.refresh(server)
    return server


def _anmelden(client, rolle, *, sieht=()):
    from app.core.security import hash_password
    from app.db.session import SessionLocal
    from app.models.server_permission import ServerPermission
    from app.models.user import User

    with SessionLocal() as db:
        person = User(username="p-" + rolle, password_hash=hash_password(KENNWORT),
                      role=rolle, is_active=True)
        db.add(person)
        db.commit()
        for server_id in sieht:
            db.add(ServerPermission(user_id=person.id, server_id=server_id, can_view=True))
        db.commit()
    assert client.post("/login", data={"username": "p-" + rolle, "password": KENNWORT},
                       follow_redirects=False).status_code == 303


@pytest.fixture()
def ohne_spieldatenbank(monkeypatch):
    """Keine Probe wartet auf eine echte Datenbank - sie lehnt sofort ab."""
    from app.services import freimarken_db_service as fdb

    def abgelehnt(server, sql, werte=None, *, grenze=500):
        raise fdb.FreimarkenDbFehler("Die Freimarken-Datenbank ist nicht erreichbar.")

    monkeypatch.setattr(fdb, "frage", abgelehnt)


def _leiste(html: str) -> str:
    treffer = re.findall(r'<nav class="card fm-leiste".*?</nav>', html, re.S)
    assert len(treffer) == 1, f"{len(treffer)} Leisten statt einer"
    return treffer[0]


def _ziele(html: str) -> list[str]:
    return re.findall(r'<a class="fm-(?:knopf|seite)[^"]*" href="([^"]+)"', _leiste(html))


# ------------------------------------------------------------------- Das Modell

def _eintraege(gruppen):
    return [e["ziel"] for g in gruppen for e in g["eintraege"]]


def test_jede_katalogseite_steht_genau_einmal_in_der_leiste():
    from app.services import freimarken_leiste_service as fl
    from app.services import freimarken_service as fs

    gruppen = fl.gruppen_fuer("super_admin", 7)
    ziele = _eintraege(gruppen)
    assert len(ziele) == len(set(ziele)), "ein Ziel steht doppelt"
    for seite in fs.seiten():
        assert ziele.count(f"/freimarken/7/{seite['schluessel']}") == 1, seite["schluessel"]
    # Heute ist jede eingeordnet; wird das rot, gehoert die neue Seite in eine Gruppe.
    assert fl.AUFFANG not in {g["schluessel"] for g in gruppen}


def test_eine_neue_katalogseite_faellt_in_die_auffanggruppe():
    from app.services import freimarken_leiste_service as fl

    seiten = [{"schluessel": "wirtschaft", "name": "Wirtschaft"},
              {"schluessel": "ganz_neu", "name": "Ganz neu"}]
    gruppen = {g["schluessel"]: g for g in fl.gruppen_fuer("moderator", 7, seiten=seiten)}
    assert [(e["ziel"], e["name"]) for e in gruppen[fl.AUFFANG]["eintraege"]] == [
        ("/freimarken/7/ganz_neu", "Ganz neu")]


def test_kein_name_steht_zweimal():
    """'Betrieb' gab es doppelt - in EINER Leiste ist das nicht zu unterscheiden."""
    from app.services import freimarken_leiste_service as fl

    namen = [e["name"] for g in fl.gruppen_fuer("super_admin", 7) for e in g["eintraege"]]
    assert len(namen) == len(set(namen))
    assert "Betrieb-Einstellungen" in namen and "Start und Wartung" in namen


@pytest.mark.parametrize("pfad,ziel", [
    ("/freimarken", "/freimarken"), ("/freimarken/betrieb", "/freimarken/betrieb"),
    ("/freimarken/7/betrieb", "/freimarken/7/betrieb"), ("/servers/7", "/servers/7"),
    ("/servers/7/console", "/servers/7/console"), ("/wiki/seite/start", "/wiki"),
    ("/dsgvo/auskunft", "/dsgvo"), ("/bestellungen", "/bestellungen"),
])
def test_genau_ein_eintrag_ist_aktiv(pfad, ziel):
    from app.services import freimarken_leiste_service as fl

    gruppen = fl.gruppen_fuer("super_admin", 7, pfad)
    assert [e["ziel"] for g in gruppen for e in g["eintraege"] if e["aktiv"]] == [ziel]
    assert sum(g["aktiv"] for g in gruppen) == 1


def test_die_leiste_wirft_nie(monkeypatch):
    from types import SimpleNamespace

    from app.services import freimarken_leiste_service as fl

    def kaputt(*_a, **_k):
        raise RuntimeError("weg")

    monkeypatch.setattr(fl, "leiste", kaputt)
    assert fl.leiste_oder_nichts(SimpleNamespace(role="admin"), "/freimarken") is None
    assert fl.leiste_oder_nichts(None, "/freimarken") is None


# ------------------------------------------------------------ Rollen, wirklich aufgerufen

ERWARTET = {
    # Rolle: (muss dabei sein, darf nicht dabei sein) - {} steht fuer den Server
    "view_only": (("/servers/{}", "/servers/{}/console", "/servers/{}/files"),
                  ("/freimarken", "/wiki", "/freimarken/{}/konten", "/servers/{}/vorlage",
                   "/bestellungen", "/shop")),
    "moderator": (("/freimarken", "/wiki", "/entbannungen", "/fehlerberichte", "/freimarken/{}/konten",
                   "/servers/{}/console"),
                  ("/shop", "/dsgvo", "/bestellungen", "/freimarken/betrieb",
                   "/servers/{}/vorlage")),
    "admin": (("/bestellungen", "/freimarken/betrieb", "/freimarken/{}/betrieb"),
              ("/shop", "/dsgvo", "/servers/{}/vorlage")),
    "super_admin": (("/shop", "/dsgvo", "/bestellungen", "/servers/{}/vorlage"), ()),
}


@pytest.mark.parametrize("rolle", list(ERWARTET))
def test_kein_eintrag_fuehrt_ins_403(client, tmp_path, rolle, ohne_spieldatenbank):
    from app.db.session import SessionLocal

    with SessionLocal() as db:
        server_id = _server(db, tmp_path, "der-eine", port=25900).id
    _anmelden(client, rolle, sieht=[server_id])

    ziele = _ziele(client.get(f"/servers/{server_id}").text)
    da, fehlt = ERWARTET[rolle]
    for muster in da:
        assert muster.format(server_id) in ziele, muster
    for muster in fehlt:
        assert muster.format(server_id) not in ziele, muster
    assert len(ziele) == len(set(ziele))
    for ziel in ziele:
        antwort = client.get(ziel, follow_redirects=False)
        assert antwort.status_code == 200, (rolle, ziel, antwort.status_code)
        # Auf jeder Seite dieselbe Leiste - nur die aktive Seite wandert.
        assert _ziele(antwort.text) == ziele, (rolle, ziel)


@pytest.mark.parametrize("rolle", ["moderator", "admin", "super_admin"])
def test_auch_ohne_server_fuehrt_jeder_eintrag_irgendwohin(client, rolle, ohne_spieldatenbank):
    _anmelden(client, rolle)
    ziele = _ziele(client.get("/freimarken").text)
    assert "/freimarken" in ziele and not any("/servers/" in ziel for ziel in ziele)
    for ziel in ziele:
        assert client.get(ziel, follow_redirects=False).status_code == 200, (rolle, ziel)


def test_ohne_sicht_auf_den_server_keine_serverlinks(client, tmp_path, ohne_spieldatenbank):
    from app.db.session import SessionLocal

    with SessionLocal() as db:
        server_id = _server(db, tmp_path, "unsichtbar", port=25901).id
    _anmelden(client, "admin")
    seite = client.get("/freimarken").text
    assert _ziele(seite) == ["/freimarken", "/freimarken/betrieb", "/entbannungen",
                             "/fehlerberichte", "/bestellungen", "/wiki"]
    assert "Kein Zugriff auf den Freimarken-Server" in seite and "unsichtbar" not in seite
    assert client.get(f"/freimarken/{server_id}/konten").status_code == 403


def test_ein_gewoehnlicher_server_behaelt_seine_leiste(client, tmp_path):
    from app.db.session import SessionLocal

    with SessionLocal() as db:
        _server(db, tmp_path, "der-eine", port=25902)
        anderer = _server(db, tmp_path, "normal", port=25903, freimarken=False).id
    _anmelden(client, "super_admin")
    seite = client.get(f"/servers/{anderer}/console").text
    assert "fm-leiste" not in seite and "/freimarken/" not in seite
    leiste = re.search(r'<nav class="server-nav".*?</nav>', seite, re.S).group(0)
    assert re.findall(r'href="([^"]*)"', leiste) == [
        f"/servers/{anderer}" + teil for teil in (
            "", "/console", "/logs", "/schedules", "/backups", "/content", "/access",
            "/files", "/vorlage")]
    assert f"/servers/{anderer}/duplicate" in client.get(f"/servers/{anderer}").text
    # Und jeder Reiter dieser Leiste steht auch in der des Freimarken-Servers.
    from app.services.freimarken_leiste_service import GRUPPEN

    server_gruppe = {z for s, _, e in GRUPPEN if s == "server"
                     for art, z, _, _ in e if art == "server"}
    assert server_gruppe == {h[len(f"/servers/{anderer}"):]
                             for h in re.findall(r'href="([^"]*)"', leiste)}


def test_das_menue_leuchtet_auf_der_konsole_des_freimarken_servers(client, tmp_path):
    from app.db.session import SessionLocal

    with SessionLocal() as db:
        server_id = _server(db, tmp_path, "der-eine", port=25904).id
    _anmelden(client, "super_admin")
    seite = client.get(f"/servers/{server_id}/console").text
    assert '<a href="/freimarken" class="active">Freimarken</a>' in seite
    assert '<a href="/dashboard" class="">' in seite
    assert "server-nav" not in seite, "keine zweite Leiste"


# ---------------------------------------------------------------- Genau ein Server

def _anlage(name, pfad, **mehr):
    return {"name": name, "server_type": "vanilla", "mc_version": "1.20.1",
            "target_path": str(pfad), **mehr}


def test_das_formular_legt_keinen_zweiten_an(client, tmp_path):
    from sqlalchemy import select

    from app.db.session import SessionLocal
    from app.models.server import Server

    _anmelden(client, "super_admin")
    assert 'name="freimarken_enabled"' in client.get("/servers/create?freimarken=1").text
    antwort = client.post("/servers/create", data=_anlage(
        "erster", tmp_path / "erster", freimarken_enabled="1"), follow_redirects=False)
    assert antwort.headers["location"].startswith("/freimarken/")

    formular = client.get("/servers/create?freimarken=1").text
    assert 'name="freimarken_enabled"' not in formular
    # Ein altes Formular im Browser schickt das Feld trotzdem.
    antwort = client.post("/servers/create", data=_anlage(
        "zweiter", tmp_path / "zweiter", freimarken_enabled="1"), follow_redirects=False)
    assert antwort.status_code == 303
    assert "Es gibt schon einen Freimarken-Server (erster)" in client.get(
        antwort.headers["location"]).text
    assert not (tmp_path / "zweiter").exists(), "abgewiesen VOR Ordner und Download"

    # Ein gewoehnlicher Server geht weiter.
    antwort = client.post("/servers/create", data=_anlage("normal", tmp_path / "normal"),
                          follow_redirects=False)
    assert antwort.headers["location"].startswith("/servers/")
    with SessionLocal() as db:
        assert {s.name: s.freimarken_enabled for s in db.scalars(select(Server))} == {
            "erster": True, "normal": False}


def test_create_server_weist_den_zweiten_selbst_ab(client, tmp_path):
    """Der Riegel sitzt im Dienst, nicht nur im Formular."""
    from app.db.session import SessionLocal
    from app.schemas.server import ServerCreate
    from app.services.server_service import create_server

    def daten(name, freimarken):
        return ServerCreate(name=name, server_type="paper", mc_version="26.3",
                            base_path=str(tmp_path / name), port=25910,
                            freimarken_enabled=freimarken)

    with SessionLocal() as db:
        create_server(db, daten("a", True))
        with pytest.raises(ValueError, match="schon einen Freimarken-Server"):
            create_server(db, daten("b", True))
        create_server(db, daten("c", False))


def test_der_import_macht_keinen_freimarken_server(client, tmp_path):
    from app.db.session import SessionLocal
    from app.schemas.server import ServerImportConfirm
    from app.services.server_service import create_server_from_import

    assert "freimarken_enabled" not in ServerImportConfirm.model_fields
    with SessionLocal() as db:
        _server(db, tmp_path, "der-eine", port=25911)
        neu = create_server_from_import(db, ServerImportConfirm(
            name="importiert", base_path=str(tmp_path / "importiert"), server_type="paper"))
        assert neu.freimarken_enabled is False


def test_bei_zweien_gilt_der_aelteste(client, tmp_path, ohne_spieldatenbank):
    from app.db.session import SessionLocal

    with SessionLocal() as db:
        # Der Name des aelteren steht im Alphabet hinten - es zaehlt die id.
        erster = _server(db, tmp_path, "zz-alt", port=25912).id
        zweiter = _server(db, tmp_path, "aa-neu", port=25913).id
    _anmelden(client, "super_admin")
    seite = client.get("/freimarken").text
    assert f"/servers/{erster}/console" in _ziele(seite)
    assert f"/servers/{zweiter}" not in _ziele(seite)
    assert "älteste (zz-alt)" in seite.replace("\n        ", " ")
    assert f'<a href="/servers/{zweiter}">aa-neu</a>' in seite
    # Der andere bleibt erreichbar und loeschbar - mit der gewoehnlichen Serverleiste.
    detail = client.get(f"/servers/{zweiter}").text
    assert "fm-leiste" not in detail and "server-nav" in detail
    assert f"/servers/{zweiter}/delete" in detail


# ------------------------------------------------------- Keine Auswahl bei einem Server

def test_seiten_ohne_serverauswahl_schicken_ihn_trotzdem_mit(client, tmp_path):
    """Ein leeres server_id loeschte den Shop-Server - das Feld muss versteckt mit."""
    from app.db.session import SessionLocal
    from app.services import shop_service

    with SessionLocal() as db:
        server_id = _server(db, tmp_path, "der-eine", port=25914).id
    _anmelden(client, "super_admin")
    for pfad in ("/shop", "/dsgvo"):
        seite = client.get(pfad).text
        assert f'<input type="hidden" name="server_id" value="{server_id}">' in seite, pfad
        assert '<select id="shop-server"' not in seite
        assert '<select name="server_id"' not in seite
    assert "Noch kein Shop-Server eingetragen" in client.get("/shop").text
    client.post("/shop/takt", data={"server_id": str(server_id)}, follow_redirects=False)
    with SessionLocal() as db:
        assert shop_service.shop_server(db).id == server_id
    assert "Noch kein Shop-Server eingetragen" not in client.get("/shop").text
    betrieb = client.get("/freimarken/betrieb").text
    assert "<h2>Wartungspause</h2>" in betrieb and "der-eine" not in betrieb
