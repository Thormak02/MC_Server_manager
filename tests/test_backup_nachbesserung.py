"""Nachbesserung Backups mit Fortschritt und Aufbewahrung [11.12.2026, Pruefer B36].

1. "Jetzt anwenden" loescht nur, was die Seite zur GESPEICHERTEN Regel angezeigt hat.
2. Eine synchrone Sicherung (Zeitplan, Uebernahme, KI, JSON-API) ist nicht
   "unterbrochen" und laesst sich waehrend des Schreibens nicht loeschen.
3. Server loeschen bricht eine Hintergrund-Sicherung ab und wartet auf sie.
4. Gleicher Name ueberschreibt kein vorhandenes ZIP.
5. Sicherungen mit Restore-Historie nimmt die Aufbewahrung aus.
"""

from __future__ import annotations

import re
import threading
import time
from datetime import datetime, timedelta
from pathlib import Path
from types import SimpleNamespace

from tests.test_backup_aufbewahrung import (
    _anmelden,
    _namen,
    _server_mit_sicherungen,
    _speichere,
)


def _ohne_datenbankabzug(monkeypatch):
    from app.services import datenbanksicherung_service

    monkeypatch.setattr(datenbanksicherung_service, "schreibe_abzug",
                        lambda ziel: (False, "Probe"))


# ------------------------------------------------------------ 1. Anwenden

def test_anwenden_loescht_nur_die_angezeigten_ids(client, tmp_path):
    """Gespeichert neueste=2 (alt-0..2 fielen). Die Seite hat aber nur alt-0
    gezeigt (z. B. weil die Bestaetigung zu einem anderen Stand gehoerte) -
    dann darf auch nur alt-0 gehen."""
    from app.db.session import SessionLocal
    from app.models.backup import Backup

    sid, _ = _server_mit_sicherungen(tmp_path, "nb-ids", 25931)
    _anmelden(client, "nb-ids", sid, steuern=True)
    _speichere(sid, aktiv=True, neueste="2", taeglich="0", woechentlich="0",
               typen=["scheduled"])
    with SessionLocal() as db:
        alt0 = db.query(Backup).filter(Backup.backup_name == "alt-0").one().id

    # Ohne mitgeschickte IDs: nichts (alter Client, leere Bestaetigung).
    client.post(f"/servers/{sid}/backups/aufbewahrung/anwenden", follow_redirects=False)
    assert len(_namen(sid)) == 5

    client.post(f"/servers/{sid}/backups/aufbewahrung/anwenden",
                data={"ids": [str(alt0), "999999"]}, follow_redirects=False)
    assert _namen(sid) == ["alt-1", "alt-2", "alt-3", "alt-4"]


def test_seite_traegt_die_ids_der_gespeicherten_regel_und_sperrt_bei_aenderung(
        client, tmp_path):
    from app.db.session import SessionLocal
    from app.models.backup import Backup

    sid, _ = _server_mit_sicherungen(tmp_path, "nb-seite", 25932)
    _anmelden(client, "nb-seite", sid, steuern=True)
    _speichere(sid, aktiv=True, neueste="3", taeglich="0", woechentlich="0",
               typen=["scheduled"])
    seite = client.get(f"/servers/{sid}/backups").text
    with SessionLocal() as db:
        erwartet = sorted(b.id for b in db.query(Backup).filter(
            Backup.backup_name.in_(["alt-0", "alt-1"])).all())
    formular = seite[seite.index('id="aufbewahrung-anwenden-form"'):]
    formular = formular[:formular.index("</form>")]
    assert sorted(int(x) for x in re.findall(r'name="ids" value="(\d+)"', formular)) \
        == erwartet
    # Die JS-Sperre ist da: abweichende Formularwerte blenden Anwenden aus.
    assert 'id="aufbewahrung-anwenden-gesperrt"' in seite


# ------------------------------------------------------------ 2. synchron laufend

def test_synchrone_sicherung_ist_nicht_unterbrochen_und_nicht_loeschbar(
        client, tmp_path, monkeypatch):
    from app.db.session import SessionLocal
    from app.models.backup import Backup
    from app.models.server import Server
    from app.services import backup_service

    _ohne_datenbankabzug(monkeypatch)
    sid, _ = _server_mit_sicherungen(tmp_path, "nb-sync", 25933, anzahl=1)
    _anmelden(client, "nb-sync", sid, steuern=True)
    gesehen: dict[str, object] = {}
    echt = backup_service._write_zip

    def mitten_drin(*args, **kwargs):
        with SessionLocal() as andere:
            zeile = andere.query(Backup).filter(Backup.backup_name == "sync-lauf").one()
            gesehen["seite"] = client.get(f"/servers/{sid}/backups").text
            try:
                backup_service.delete_backup(andere, backup=zeile, initiated_by_user_id=None)
                gesehen["geloescht"] = True
            except ValueError as exc:
                gesehen["abgelehnt"] = str(exc)
            antwort = client.post(f"/servers/{sid}/backups/{zeile.id}/delete",
                                  follow_redirects=False)
            gesehen["formular"] = antwort.status_code
        return echt(*args, **kwargs)

    monkeypatch.setattr(backup_service, "_write_zip", mitten_drin)
    with SessionLocal() as db:
        neu = backup_service.create_backup(db, server=db.get(Server, sid),
                                           initiated_by_user_id=None,
                                           backup_scope="world", backup_type="scheduled",
                                           custom_name="sync-lauf")
        assert neu.status == "success"
    assert "geloescht" not in gesehen, "die laufende Zeile darf nicht weg"
    assert "geschrieben" in gesehen["abgelehnt"]
    assert "sync-lauf" in _namen(sid)
    assert ">unterbrochen<" not in gesehen["seite"]
    assert "wird gerade geschrieben" in gesehen["seite"]
    # Nach dem Lauf ist sie nicht mehr gesperrt.
    from app.services import backup_auftrag_service
    assert neu.id not in backup_auftrag_service.laufende_backup_ids()


def test_liegengebliebene_zeile_ist_weiter_unterbrochen(client, tmp_path):
    from app.db.session import SessionLocal
    from app.models.backup import Backup

    sid, ziel = _server_mit_sicherungen(tmp_path, "nb-rest", 25934, anzahl=1)
    _anmelden(client, "nb-rest", sid, steuern=True)
    with SessionLocal() as db:
        db.add(Backup(server_id=sid, backup_name="halb", backup_type="manual",
                      storage_path=str(ziel / "halb.zip"), status="running"))
        db.commit()
    assert ">unterbrochen<" in client.get(f"/servers/{sid}/backups").text


# ------------------------------------------------------------ 3. Server loeschen

def test_abbrechen_und_warten_beendet_den_faden(monkeypatch):
    from app.services import backup_auftrag_service as b

    los = threading.Event()

    def arbeite(auftrag, scope, action, name):
        auftrag.stand = "packen"
        los.set()
        while not auftrag.abbruch.is_set():
            time.sleep(0.01)
        time.sleep(0.05)
        auftrag.stand = "abgebrochen"
        auftrag.beendet = time.time()

    monkeypatch.setattr(b, "_arbeite", arbeite)
    monkeypatch.setattr(b.backup_service, "_server_base", lambda server: Path("."))
    server = SimpleNamespace(id=987654, status="stopped")
    auftrag = b.starte(server, user_id=None)
    assert los.wait(2)
    assert b.abbrechen_und_warten(server.id, timeout=5.0) is True
    assert not auftrag.faden.is_alive()
    assert auftrag.stand == "abgebrochen"
    # Ohne Auftrag: nichts zu tun.
    assert b.abbrechen_und_warten(123456789, timeout=0.1) is False


def test_server_loeschen_bricht_hintergrundsicherung_ab(client, tmp_path, monkeypatch):
    from app.services import backup_auftrag_service as b

    sid, _ = _server_mit_sicherungen(tmp_path, "nb-weg", 25935, anzahl=1)
    _anmelden(client, "nb-weg", sid, steuern=True)
    aufrufe: list[int] = []
    monkeypatch.setattr(b, "abbrechen_und_warten",
                        lambda server_id, timeout=30.0: aufrufe.append(server_id) or False)
    antwort = client.post(f"/servers/{sid}/delete",
                          data={"confirm_name": "nb-weg", "confirm_delete": "true",
                                "keep_folder": "true"},
                          follow_redirects=False)
    assert antwort.status_code == 303
    assert aufrufe == [sid]


# ------------------------------------------------------------ 4. eindeutiger Name

def test_gleicher_name_ueberschreibt_kein_zip(client, tmp_path, monkeypatch):
    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.services import backup_service

    _ohne_datenbankabzug(monkeypatch)
    sid, _ = _server_mit_sicherungen(tmp_path, "nb-name", 25936, anzahl=0)
    with SessionLocal() as db:
        erste = backup_service.create_backup(db, server=db.get(Server, sid),
                                             initiated_by_user_id=None,
                                             backup_scope="world", custom_name="pre-update")
        pfad1 = Path(erste.storage_path)
        inhalt1 = pfad1.read_bytes()
        zweite = backup_service.create_backup(db, server=db.get(Server, sid),
                                              initiated_by_user_id=None,
                                              backup_scope="world", custom_name="pre-update")
        pfad2 = Path(zweite.storage_path)
    assert pfad1 != pfad2
    assert pfad1.read_bytes() == inhalt1
    assert pfad2.is_file()
    assert zweite.backup_name == pfad2.stem


# ------------------------------------------------------------ 5. Restore-Historie

def test_reine_auswahl_schont_geschuetzte():
    from app.services.backup_aufbewahrung_service import Regel, zu_loeschen

    basis = datetime(2026, 12, 1, 12, 0)
    alle = [SimpleNamespace(id=i, created_at=basis + timedelta(hours=i),
                            backup_type="scheduled", status="success",
                            backup_name=f"b{i}") for i in range(1, 6)]
    regel = Regel(aktiv=True, neueste=2, typen=["scheduled"])
    assert sorted(b.id for b in zu_loeschen(alle, regel, geschuetzt={2})) == [1, 3]


def test_sicherung_mit_restore_historie_bleibt(client, tmp_path):
    from app.db.session import SessionLocal
    from app.models.backup import Backup
    from app.models.restore_history import RestoreHistory
    from app.models.server import Server
    from app.services import backup_aufbewahrung_service as a

    sid, _ = _server_mit_sicherungen(tmp_path, "nb-restore", 25937)
    with SessionLocal() as db:
        alt1 = db.query(Backup).filter(Backup.backup_name == "alt-1").one()
        db.add(RestoreHistory(server_id=sid, backup_id=alt1.id, status="success"))
        db.commit()
    _speichere(sid, aktiv=True, neueste="2", taeglich="0", woechentlich="0",
               typen=["scheduled"])
    with SessionLocal() as db:
        assert sorted(b.backup_name for b in a.vorschau(db, sid)) == ["alt-0", "alt-2"]
        a.anwenden(db, db.get(Server, sid))
        assert db.query(RestoreHistory).filter(RestoreHistory.server_id == sid).count() == 1
    assert _namen(sid) == ["alt-1", "alt-3", "alt-4"]
