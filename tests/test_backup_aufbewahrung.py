"""Aufbewahrungsregeln fuer Sicherungen [11.12.2026].

Vorgabe aus, das neueste bleibt, laufende/fehlerhafte bleiben, Tage in Ortszeit,
NAS nicht erreichbar heisst nichts loeschen, Audit je Loeschung.
"""

from __future__ import annotations

from datetime import datetime, timedelta, timezone
from pathlib import Path
from types import SimpleNamespace

import pytest


# ------------------------------------------------------------ reine Auswahl

def _b(nummer: int, zeit: datetime, typ: str = "scheduled", status: str = "success"):
    return SimpleNamespace(id=nummer, created_at=zeit, backup_type=typ, status=status,
                           backup_name=f"b{nummer}")


def _regel(**werte):
    from app.services.backup_aufbewahrung_service import Regel

    werte.setdefault("typen", ["scheduled"])
    return Regel(aktiv=True, **werte)


def _utc(lokal: datetime) -> datetime:
    """Eine Ortszeit so, wie SQLite sie zurueckgibt: naiv, als UTC."""
    return lokal.astimezone(timezone.utc).replace(tzinfo=None)


def _ids(liste):
    return sorted(b.id for b in liste)


def test_n_neueste_behalten():
    from app.services.backup_aufbewahrung_service import zu_loeschen

    basis = datetime(2026, 12, 1, 12, 0)
    alle = [_b(i, basis + timedelta(hours=i)) for i in range(1, 6)]
    assert _ids(zu_loeschen(alle, _regel(neueste=2))) == [1, 2, 3]


def test_ohne_zahl_wird_nichts_geloescht():
    from app.services.backup_aufbewahrung_service import Regel, zu_loeschen

    basis = datetime(2026, 12, 1, 12, 0)
    alle = [_b(i, basis + timedelta(hours=i)) for i in range(1, 6)]
    assert zu_loeschen(alle, Regel(aktiv=True, typen=["scheduled"])) == []


def test_das_neueste_bleibt_immer_auch_wenn_es_anderer_art_ist():
    from app.services.backup_aufbewahrung_service import zu_loeschen

    basis = datetime(2026, 12, 1, 12, 0)
    alle = [_b(1, basis), _b(2, basis + timedelta(hours=1)),
            _b(3, basis + timedelta(hours=2), typ="manual")]
    # Woechentlich 1: nur die neueste geplante der Woche bleibt; das manuelle
    # (neueste insgesamt) ist ohnehin nicht dabei und bleibt.
    assert _ids(zu_loeschen(alle, _regel(woechentlich=1))) == [1]


def test_laufende_fehlerhafte_und_fremde_arten_bleiben():
    from app.services.backup_aufbewahrung_service import zu_loeschen

    basis = datetime(2026, 11, 1, 12, 0)
    alle = [
        _b(1, basis, status="running"),
        _b(2, basis + timedelta(days=1), status="error"),
        _b(3, basis + timedelta(days=2), typ="manual"),
        _b(4, basis + timedelta(days=3), typ="auto"),
        _b(5, basis + timedelta(days=4)),
        _b(6, basis + timedelta(days=5)),
        _b(7, basis + timedelta(days=6)),
    ]
    assert _ids(zu_loeschen(alle, _regel(neueste=1))) == [5, 6]
    # Was gerade geschrieben wird, ist nie Kandidat.
    assert _ids(zu_loeschen(alle, _regel(neueste=1), laufend={6})) == [5]
    # Mit manuellen: das manuelle faellt auch.
    assert _ids(zu_loeschen(alle, _regel(neueste=1, typen=["scheduled", "manual"]))) \
        == [3, 5, 6]


def test_taeglich_rechnet_in_ortszeit():
    """00:30 Uhr gehoert zum neuen Tag - auch wenn es in UTC noch der alte ist."""
    from app.services.backup_aufbewahrung_service import zu_loeschen

    versatz = datetime.now().astimezone().utcoffset()
    if not versatz or versatz <= timedelta(0):
        pytest.skip("Probe braucht eine Ortszeit oestlich von UTC")
    ort = datetime.now().astimezone().tzinfo
    c = _b(1, _utc(datetime(2026, 12, 5, 12, 0, tzinfo=ort)))     # Tag 0 mittags
    a = _b(2, _utc(datetime(2026, 12, 6, 0, 30, tzinfo=ort)))     # Tag 1 frueh
    b = _b(3, _utc(datetime(2026, 12, 6, 10, 0, tzinfo=ort)))     # Tag 1 vormittags
    # In Ortszeit: Tag 1 = {a, b} -> b bleibt, a geht; Tag 0 = {c} -> c bleibt.
    # (In UTC laege a am Tag 0, und c fiele weg.)
    assert _ids(zu_loeschen([a, b, c], _regel(taeglich=2))) == [2]


def test_taeglich_und_woechentlich_zusammen():
    from app.services.backup_aufbewahrung_service import zu_loeschen

    alle = []
    nummer = 0
    start = datetime(2026, 10, 1, 3, 0)   # vier Wochen lang zwei pro Tag
    for tag in range(28):
        for stunde in (0, 6):
            nummer += 1
            alle.append(_b(nummer, start + timedelta(days=tag, hours=stunde)))
    weg = zu_loeschen(alle, _regel(taeglich=3, woechentlich=4))
    bleibt = {b.id for b in alle} - {b.id for b in weg}
    # 3 Tage (je eine) + bis 4 Wochen (je eine, teils dieselbe) - weniger als 8.
    assert 4 <= len(bleibt) <= 7
    assert max(b.id for b in alle) in bleibt


def test_regel_mit_nullen_wird_abgelehnt():
    from app.services.backup_aufbewahrung_service import regel_aus_eingabe

    with pytest.raises(ValueError, match="mindestens eine Zahl"):
        regel_aus_eingabe(aktiv=True, neueste="0", taeglich="", woechentlich="0",
                          typen=["scheduled"])
    with pytest.raises(ValueError, match="Art"):
        regel_aus_eingabe(aktiv=True, neueste="3", taeglich="0", woechentlich="0",
                          typen=[])
    with pytest.raises(ValueError, match="ganze Zahl"):
        regel_aus_eingabe(aktiv=True, neueste="drei", taeglich="0", woechentlich="0",
                          typen=["scheduled"])
    # Ausgeschaltet darf alles 0 sein.
    regel_aus_eingabe(aktiv=False, neueste="0", taeglich="0", woechentlich="0", typen=[])


# ------------------------------------------------------------ mit Datenbank

def _server_mit_sicherungen(tmp_path: Path, slug: str, port: int, anzahl: int = 5):
    from app.db.session import SessionLocal
    from app.models.backup import Backup
    from app.models.server import Server
    from app.services.app_setting_service import set_backup_storage_root

    basis = tmp_path / slug
    (basis / "world").mkdir(parents=True, exist_ok=True)
    (basis / "world" / "level.dat").write_bytes(b"x" * 64)
    (basis / "server.properties").write_text("level-name=world\n", encoding="utf-8",
                                             newline="\n")
    ziel = tmp_path / "sicherungen" / slug
    ziel.mkdir(parents=True, exist_ok=True)
    with SessionLocal() as db:
        set_backup_storage_root(db, str(tmp_path / "sicherungen"))
        server = Server(name=slug, slug=slug, server_type="paper", mc_version="26.3",
                        base_path=str(basis), port=port, status="stopped",
                        start_mode="command", start_command="java -jar server.jar")
        db.add(server)
        db.commit()
        db.refresh(server)
        start = datetime(2026, 11, 1, 12, 0)
        for i in range(anzahl):
            datei = ziel / f"alt-{i}.zip"
            datei.write_bytes(b"PK")
            db.add(Backup(server_id=server.id, backup_name=f"alt-{i}",
                          backup_type="scheduled", storage_path=str(datei),
                          created_at=start + timedelta(days=i), size_bytes=2,
                          status="success"))
        db.commit()
        return server.id, ziel


def _speichere(server_id: int, **werte):
    from app.db.session import SessionLocal
    from app.services import backup_aufbewahrung_service as a

    with SessionLocal() as db:
        a.speichere_regel(db, server_id, a.regel_aus_eingabe(**werte))


def _namen(server_id: int) -> list[str]:
    from app.db.session import SessionLocal
    from app.models.backup import Backup

    with SessionLocal() as db:
        return sorted(b.backup_name for b in
                      db.query(Backup).filter(Backup.server_id == server_id).all())


def test_vorgabe_aus_loescht_nichts(client, tmp_path):
    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.services import backup_aufbewahrung_service as a

    sid, ziel = _server_mit_sicherungen(tmp_path, "auf-aus", 25911)
    with SessionLocal() as db:
        assert a.lade_regel(db, sid).aktiv is False
        ergebnis = a.anwenden(db, db.get(Server, sid))
    assert ergebnis.geloescht == []
    assert len(_namen(sid)) == 5
    assert len(list(ziel.glob("*.zip"))) == 5


def test_anwenden_loescht_mit_audit_je_loeschung(client, tmp_path):
    from app.db.session import SessionLocal
    from app.models.audit_log import AuditLog
    from app.models.server import Server
    from app.services import backup_aufbewahrung_service as a

    sid, ziel = _server_mit_sicherungen(tmp_path, "auf-an", 25912)
    _speichere(sid, aktiv=True, neueste="2", taeglich="0", woechentlich="0",
               typen=["scheduled"])
    with SessionLocal() as db:
        ergebnis = a.anwenden(db, db.get(Server, sid), user_id=None, ausloeser="probe")
        protokoll = db.query(AuditLog).filter(AuditLog.action == "backup.delete").all()
    assert sorted(ergebnis.geloescht) == ["alt-0", "alt-1", "alt-2"]
    assert _namen(sid) == ["alt-3", "alt-4"]
    assert sorted(p.name for p in ziel.glob("*.zip")) == ["alt-3.zip", "alt-4.zip"]
    assert len(protokoll) == 3
    assert all("grund=aufbewahrung" in p.details for p in protokoll)


def test_nas_nicht_erreichbar_loescht_nichts(client, tmp_path, monkeypatch):
    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.services import backup_aufbewahrung_service as a
    from app.services import central_storage_service

    sid, ziel = _server_mit_sicherungen(tmp_path, "auf-nas", 25913)
    _speichere(sid, aktiv=True, neueste="1", taeglich="0", woechentlich="0",
               typen=["scheduled"])
    monkeypatch.setattr(central_storage_service, "is_usable", lambda pfad: False)
    with SessionLocal() as db:
        ergebnis = a.anwenden(db, db.get(Server, sid))
    assert ergebnis.geloescht == []
    assert "nicht erreichbar" in ergebnis.meldung
    assert len(_namen(sid)) == 5, "keine Zeile darf ohne ihre Datei verschwinden"


def test_unerreichbarer_ordner_wird_uebersprungen(client, tmp_path):
    """Eine alte Sicherung am frueheren Ort (Ordner weg): Zeile bleibt."""
    from app.db.session import SessionLocal
    from app.models.backup import Backup
    from app.models.server import Server
    from app.services import backup_aufbewahrung_service as a

    sid, _ = _server_mit_sicherungen(tmp_path, "auf-ordner", 25914)
    with SessionLocal() as db:
        aelteste = db.query(Backup).filter(Backup.backup_name == "alt-0").one()
        aelteste.storage_path = str(tmp_path / "gibtsnicht" / "alt-0.zip")
        db.commit()
    _speichere(sid, aktiv=True, neueste="2", taeglich="0", woechentlich="0",
               typen=["scheduled"])
    with SessionLocal() as db:
        ergebnis = a.anwenden(db, db.get(Server, sid))
    assert sorted(ergebnis.geloescht) == ["alt-1", "alt-2"]
    assert ergebnis.uebersprungen and ergebnis.uebersprungen[0][0] == "alt-0"
    assert "alt-0" in _namen(sid)


def test_greift_nach_jeder_gelungenen_sicherung(client, tmp_path, monkeypatch):
    """Die eine Stelle: create_backup ruft die Aufbewahrung - auch fuer den Zeitplan."""
    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.services import backup_service, datenbanksicherung_service

    monkeypatch.setattr(datenbanksicherung_service, "schreibe_abzug",
                        lambda ziel: (False, "Probe"))
    sid, _ = _server_mit_sicherungen(tmp_path, "auf-haken", 25915)
    _speichere(sid, aktiv=True, neueste="2", taeglich="0", woechentlich="0",
               typen=["scheduled"])
    with SessionLocal() as db:
        neu = backup_service.create_backup(db, server=db.get(Server, sid),
                                           initiated_by_user_id=None,
                                           backup_scope="world", backup_type="scheduled",
                                           custom_name="neu")
        assert neu.status == "success"
    assert _namen(sid) == ["alt-4", "neu"]


def test_kaputte_regel_gilt_als_aus(client, tmp_path):
    from app.db.session import SessionLocal
    from app.models.app_setting import AppSetting
    from app.services import backup_aufbewahrung_service as a

    sid, _ = _server_mit_sicherungen(tmp_path, "auf-kaputt", 25916)
    with SessionLocal() as db:
        db.add(AppSetting(key=a.SCHLUESSEL.format(sid), value="{kein json"))
        db.commit()
        assert a.lade_regel(db, sid).aktiv is False


def _anmelden(client, slug: str, server_id: int, *, steuern: bool) -> None:
    from app.core.security import hash_password
    from app.db.session import SessionLocal
    from app.models.server_permission import ServerPermission
    from app.models.user import User

    with SessionLocal() as db:
        person = User(username=slug, password_hash=hash_password("Egal12345!"),
                      role="super_admin" if steuern else "view_only", is_active=True)
        db.add(person)
        db.commit()
        db.refresh(person)
        db.add(ServerPermission(user_id=person.id, server_id=server_id, can_view=True,
                                can_console=steuern, can_restart=steuern,
                                can_edit_files=steuern, can_manage=steuern))
        db.commit()
    assert client.post("/login", data={"username": slug, "password": "Egal12345!"},
                       follow_redirects=False).status_code == 303


def test_seite_formular_vorschau_und_audit(client, tmp_path):
    from app.db.session import SessionLocal
    from app.models.audit_log import AuditLog
    from app.services import backup_aufbewahrung_service as a

    sid, _ = _server_mit_sicherungen(tmp_path, "auf-seite", 25917)
    _anmelden(client, "auf-seite", sid, steuern=True)

    seite = client.get(f"/servers/{sid}/backups").text
    assert "<h2>Aufbewahrung</h2>" in seite
    assert "ausgeschaltet" in seite

    # Nullen mit "aktiv": abgelehnt, nichts gespeichert.
    client.post(f"/servers/{sid}/backups/aufbewahrung",
                data={"aktiv": "true", "neueste": "0", "taeglich": "0",
                      "woechentlich": "0", "typen": ["scheduled"]},
                follow_redirects=False)
    with SessionLocal() as db:
        assert a.lade_regel(db, sid).aktiv is False

    antwort = client.post(f"/servers/{sid}/backups/aufbewahrung",
                          data={"aktiv": "true", "neueste": "3", "taeglich": "0",
                                "woechentlich": "0", "typen": ["scheduled", "manual"]},
                          follow_redirects=False)
    assert antwort.status_code == 303
    with SessionLocal() as db:
        regel = a.lade_regel(db, sid)
        assert regel.aktiv and regel.neueste == 3 and regel.typen == ["scheduled", "manual"]
        assert db.query(AuditLog).filter(
            AuditLog.action == "backup.aufbewahrung_update").count() == 1

    seite = client.get(f"/servers/{sid}/backups").text
    assert "eingeschaltet" in seite and "alt-0" in seite and "alt-1" in seite

    vorschau = client.get(f"/api/servers/{sid}/backups/aufbewahrung/vorschau",
                          params={"neueste": "4", "typen": "scheduled"}).json()
    assert [b["backup_name"] for b in vorschau["items"]] == ["alt-0"]
    assert _namen(sid) == [f"alt-{i}" for i in range(5)], "Vorschau loescht nichts"

    # Anwenden schickt die IDs mit, die die Seite zur gespeicherten Regel zeigt.
    import re

    gezeigt = re.findall(r'name="ids" value="(\d+)"', seite)
    client.post(f"/servers/{sid}/backups/aufbewahrung/anwenden",
                data={"ids": gezeigt}, follow_redirects=False)
    assert _namen(sid) == ["alt-2", "alt-3", "alt-4"]


def test_nur_ansehen_darf_die_regel_nicht_aendern(client, tmp_path):
    from app.db.session import SessionLocal
    from app.services import backup_aufbewahrung_service as a

    sid, _ = _server_mit_sicherungen(tmp_path, "auf-recht", 25918)
    _anmelden(client, "auf-recht", sid, steuern=False)
    assert client.post(f"/servers/{sid}/backups/aufbewahrung",
                       data={"aktiv": "true", "neueste": "1", "typen": ["scheduled"]},
                       follow_redirects=False).status_code == 403
    assert client.post(f"/servers/{sid}/backups/aufbewahrung/anwenden",
                       follow_redirects=False).status_code == 403
    with SessionLocal() as db:
        assert a.lade_regel(db, sid).aktiv is False
    assert len(_namen(sid)) == 5
