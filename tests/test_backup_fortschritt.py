"""Manuelle Sicherung im Hintergrund: Fortschritt, Abbruch, Sperre, Rechte [11.12.2026]."""

from __future__ import annotations

import threading
import zipfile
from pathlib import Path

import pytest


def _server(tmp_path: Path, slug: str, port: int) -> int:
    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.services.app_setting_service import set_backup_storage_root

    basis = tmp_path / slug
    (basis / "world").mkdir(parents=True, exist_ok=True)
    for i in range(6):
        (basis / "world" / f"r.{i}.mca").write_bytes(b"x" * (1000 * (i + 1)))
    (basis / "server.properties").write_text("level-name=world\n", encoding="utf-8",
                                             newline="\n")
    with SessionLocal() as db:
        # Sicherungen in den Probeordner - nie ins echte data/backups.
        set_backup_storage_root(db, str(tmp_path / "sicherungen"))
        server = Server(name=slug, slug=slug, server_type="paper", mc_version="26.3",
                        base_path=str(basis), port=port, status="stopped",
                        start_mode="command", start_command="java -jar server.jar")
        db.add(server)
        db.commit()
        db.refresh(server)
        return server.id


def _anmelden(client, slug: str, server_id: int, *, rolle: str = "super_admin",
              steuern: bool = True) -> None:
    from app.core.security import hash_password
    from app.db.session import SessionLocal
    from app.models.server_permission import ServerPermission
    from app.models.user import User

    with SessionLocal() as db:
        person = User(username=slug, password_hash=hash_password("Egal12345!"),
                      role=rolle, is_active=True)
        db.add(person)
        db.commit()
        db.refresh(person)
        db.add(ServerPermission(user_id=person.id, server_id=server_id,
                                can_view=True, can_console=steuern, can_restart=steuern,
                                can_edit_files=steuern, can_manage=steuern))
        db.commit()
    assert client.post("/login", data={"username": slug, "password": "Egal12345!"},
                       follow_redirects=False).status_code == 303


@pytest.fixture(autouse=True)
def _leeres_verzeichnis():
    """Jede Probe hat eine frische DB, Server-IDs wiederholen sich - das
    Auftragsverzeichnis im Speicher darf keinen alten Auftrag mitbringen."""
    from app.services import backup_auftrag_service

    backup_auftrag_service._AUFTRAEGE.clear()
    yield
    for auftrag in list(backup_auftrag_service._AUFTRAEGE.values()):
        auftrag.abbruch.set()
        if auftrag.faden is not None:
            auftrag.faden.join(10)
    backup_auftrag_service._AUFTRAEGE.clear()


@pytest.fixture()
def ohne_abzug(monkeypatch):
    from app.services import datenbanksicherung_service

    monkeypatch.setattr(datenbanksicherung_service, "schreibe_abzug",
                        lambda ziel: (False, "Probe: kein Abzug"))


def test_hintergrundlauf_erreicht_100_prozent(client, tmp_path, ohne_abzug):
    from app.db.session import SessionLocal
    from app.models.backup import Backup
    from app.models.server import Server
    from app.services import backup_auftrag_service

    sid = _server(tmp_path, "fort-voll", 25901)
    with SessionLocal() as db:
        server = db.get(Server, sid)
        auftrag = backup_auftrag_service.starte(server, user_id=None, backup_scope="full")
    auftrag.faden.join(30)

    assert auftrag.stand == "fertig", auftrag.meldung
    assert auftrag.prozent() == 100.0
    assert auftrag.dateien_gesamt == 7
    assert auftrag.bytes_fertig == auftrag.bytes_gesamt > 21000
    with SessionLocal() as db:
        backup = db.get(Backup, auftrag.backup_id)
        assert backup.status == "success"
        with zipfile.ZipFile(backup.storage_path) as archiv:
            assert "world/r.5.mca" in archiv.namelist()


def test_abbruch_raeumt_halbe_datei_und_zeile_weg(client, tmp_path, monkeypatch):
    """Abbruch waehrend des Datenbankabzugs: greift vor der ersten Datei."""
    from app.db.session import SessionLocal
    from app.models.audit_log import AuditLog
    from app.models.backup import Backup
    from app.models.server import Server
    from app.services import backup_auftrag_service, datenbanksicherung_service

    im_abzug = threading.Event()
    frei = threading.Event()

    def _haengt(ziel):
        im_abzug.set()
        frei.wait(10)
        return False, "Probe"

    monkeypatch.setattr(datenbanksicherung_service, "schreibe_abzug", _haengt)
    sid = _server(tmp_path, "fort-abbruch", 25902)
    with SessionLocal() as db:
        server = db.get(Server, sid)
        auftrag = backup_auftrag_service.starte(server, user_id=None, backup_scope="full")
        assert im_abzug.wait(10)
        assert auftrag.stand == "datenbank"
        # Zweiter Start, waehrend der erste laeuft: gesperrt.
        with pytest.raises(ValueError, match="bereits"):
            backup_auftrag_service.starte(server, user_id=None)
    assert backup_auftrag_service.abbrechen(sid, "falsche-kennung") is False
    assert backup_auftrag_service.abbrechen(sid, auftrag.kennung) is True
    frei.set()
    auftrag.faden.join(30)

    assert auftrag.stand == "abgebrochen", auftrag.meldung
    with SessionLocal() as db:
        assert db.get(Backup, auftrag.backup_id) is None
        protokoll = db.query(AuditLog).filter(AuditLog.action == "backup.cancel").all()
        assert protokoll and f"backup_id={auftrag.backup_id}" in protokoll[-1].details
    ordner = tmp_path / "sicherungen"
    assert not list(ordner.rglob("*.zip")), "die halbe ZIP muss weg sein"
    assert backup_auftrag_service.laeuft(sid) is False


def test_waehrend_des_laufs_kein_restore_keine_zweite_sicherung(client, tmp_path,
                                                                 monkeypatch):
    """Restore leerte den Ordner, den die Sicherung gerade liest - sie endete
    still unvollstaendig als success, und die Aufbewahrung loeschte danach
    womoeglich die vollstaendigen."""
    from app.db.session import SessionLocal
    from app.models.backup import Backup
    from app.models.server import Server
    from app.services import backup_auftrag_service, backup_service, datenbanksicherung_service

    sid = _server(tmp_path, "fort-sperre", 25908)
    # Eine fertige Sicherung, die man wiederherstellen koennte.
    monkeypatch.setattr(datenbanksicherung_service, "schreibe_abzug",
                        lambda ziel: (False, "Probe"))
    with SessionLocal() as db:
        alt = backup_service.create_backup(db, server=db.get(Server, sid),
                                           initiated_by_user_id=None, backup_scope="full")
        alt_id = alt.id

    im_abzug = threading.Event()
    frei = threading.Event()

    def _haengt(ziel):
        im_abzug.set()
        frei.wait(10)
        return False, "Probe"

    monkeypatch.setattr(datenbanksicherung_service, "schreibe_abzug", _haengt)
    _anmelden(client, "fort-sperre", sid)
    with SessionLocal() as db:
        auftrag = backup_auftrag_service.starte(db.get(Server, sid), user_id=None)
    try:
        assert im_abzug.wait(10)
        antwort = client.post(f"/servers/{sid}/backups/{alt_id}/restore",
                              data={"confirm_restore": "true", "stop_if_running": "true"},
                              follow_redirects=False)
        assert antwort.status_code == 303
        assert (tmp_path / "fort-sperre" / "world" / "r.5.mca").is_file(), \
            "der Serverordner bleibt unberuehrt"
        assert client.post(f"/api/backups/{alt_id}/restore", json={}).status_code == 400
        assert client.post(f"/api/servers/{sid}/backups", json={}).status_code == 400
        assert client.post(f"/servers/{sid}/backups/{auftrag.backup_id}/delete",
                           follow_redirects=False).status_code == 303
        assert "Zurückspielen und Löschen erst nach" in client.get(f"/servers/{sid}/backups").text
    finally:
        frei.set()
        auftrag.faden.join(30)
    assert auftrag.stand == "fertig", auftrag.meldung
    with SessionLocal() as db:
        assert db.get(Backup, auftrag.backup_id).status == "success"
        assert db.query(Backup).filter(Backup.server_id == sid).count() == 2


def test_aufbewahrung_nach_hintergrundlauf_behaelt_genau_n(client, tmp_path, ohne_abzug):
    """Der eben fertige Auftrag steht noch auf "packen" - er darf nicht als
    laufend zaehlen, sonst bliebe eine Sicherung zu viel."""
    from app.db.session import SessionLocal
    from app.models.backup import Backup
    from app.models.server import Server
    from app.services import backup_auftrag_service, backup_service
    from app.services import backup_aufbewahrung_service as a

    sid = _server(tmp_path, "fort-n", 25909)
    with SessionLocal() as db:
        for _ in range(3):
            backup_service.create_backup(db, server=db.get(Server, sid),
                                         initiated_by_user_id=None, backup_scope="world")
        a.speichere_regel(db, sid, a.regel_aus_eingabe(
            aktiv=True, neueste="2", taeglich="0", woechentlich="0", typen=["manual"]))
        auftrag = backup_auftrag_service.starte(db.get(Server, sid), user_id=None,
                                                backup_scope="world",
                                                custom_name="hintergrund")
    auftrag.faden.join(30)
    assert auftrag.stand == "fertig", auftrag.meldung
    with SessionLocal() as db:
        namen = [b.backup_name for b in db.query(Backup).filter(Backup.server_id == sid)]
    assert len(namen) == 2 and "hintergrund" in namen, namen


def test_abbruch_mitten_im_packen(client, tmp_path, ohne_abzug):
    """Direkt an create_backup: Abbruch nach der zweiten Datei."""
    from app.db.session import SessionLocal
    from app.models.backup import Backup
    from app.models.server import Server
    from app.services import backup_service

    class _Bricht:
        def __init__(self):
            self.ereignis = threading.Event()

        def angelegt(self, backup):
            self.backup_id = backup.id

        def phase(self, name):
            pass

        def dateien(self, files):
            pass

        def datei(self, nummer):
            if nummer >= 2:
                self.ereignis.set()

    sid = _server(tmp_path, "fort-packen", 25903)
    beobachter = _Bricht()
    with SessionLocal() as db:
        server = db.get(Server, sid)
        with pytest.raises(backup_service.BackupAbgebrochen):
            backup_service.create_backup(db, server=server, initiated_by_user_id=None,
                                         backup_scope="world", fortschritt=beobachter,
                                         abbruch=beobachter.ereignis)
        assert db.get(Backup, beobachter.backup_id) is None
        assert db.get(Server, sid).status == "stopped"
    assert not list((tmp_path / "sicherungen").rglob("*.zip"))


def test_ohne_haken_laeuft_create_backup_wie_bisher(client, tmp_path, ohne_abzug):
    """Zeitplan, Uebernahme und KI rufen ohne fortschritt/abbruch."""
    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.services import backup_service

    sid = _server(tmp_path, "fort-alt", 25904)
    with SessionLocal() as db:
        backup = backup_service.create_backup(db, server=db.get(Server, sid),
                                              initiated_by_user_id=None,
                                              backup_scope="full", backup_type="scheduled")
        assert backup.status == "success"


def test_formular_startet_im_hintergrund_und_seite_zeigt_balken(
        client, tmp_path, ohne_abzug):
    from app.services import backup_auftrag_service

    sid = _server(tmp_path, "fort-route", 25905)
    _anmelden(client, "fort-route", sid)
    antwort = client.post(f"/servers/{sid}/backups/create",
                          data={"backup_scope": "full", "pre_action": "none"},
                          follow_redirects=False)
    assert antwort.status_code == 303
    auftrag = backup_auftrag_service.auftrag_fuer(sid)
    assert auftrag is not None
    auftrag.faden.join(30)

    daten = client.get(f"/api/servers/{sid}/backups/fortschritt").json()
    assert daten["auftrag"]["stand"] == "fertig"
    assert daten["auftrag"]["prozent"] == 100.0
    seite = client.get(f"/servers/{sid}/backups").text
    assert 'id="backup-fortschritt"' in seite
    assert "Backup erstellt" in seite


def test_nur_ansehen_darf_weder_starten_noch_abbrechen(client, tmp_path, ohne_abzug):
    sid = _server(tmp_path, "fort-recht", 25906)
    _anmelden(client, "fort-recht", sid, rolle="view_only", steuern=False)

    assert client.post(f"/servers/{sid}/backups/create", data={"backup_scope": "full"},
                       follow_redirects=False).status_code == 403
    assert client.post(f"/servers/{sid}/backups/abbrechen", data={"kennung": "x"},
                       follow_redirects=False).status_code == 403
    assert client.get(f"/api/servers/{sid}/backups/fortschritt").status_code == 200


def test_falscher_umfang_wird_sofort_gemeldet(client, tmp_path):
    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.services import backup_auftrag_service

    sid = _server(tmp_path, "fort-falsch", 25907)
    with SessionLocal() as db:
        with pytest.raises(ValueError, match="Scope"):
            backup_auftrag_service.starte(db.get(Server, sid), user_id=None,
                                          backup_scope="alles")
    assert backup_auftrag_service.auftrag_fuer(sid) is None
