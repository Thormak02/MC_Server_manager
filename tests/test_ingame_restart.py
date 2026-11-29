"""Der Neustart im Spiel: nur die echte Befehlszeile eines Operators (Fund nB-3).

Paper schreibt "<Name> issued server command: /restart" VOR jeder Rechtepruefung auf
stdout. Die Erkennung suchte das Muster irgendwo in der Zeile und fragte nicht nach dem
Absender: Jeder Spieler loeste per Chat, per /msg oder mit einem neugierigen /restart einen
Neustart aus - nach jedem Neustart wieder.

Die Zeilen sind gebaut wie die echte Konsolenzeile (Vorspann "[HH:MM:SS INFO]: ", ohne ANSI
und ohne Prompt, so steht sie im Mitschnitt des Managers).
"""
import io
import json
import re
from pathlib import Path

import pytest

KOPF = "[12:34:56 INFO]: "
SID = 990_201


def _ops(ordner: Path, *namen: str) -> Path:
    (ordner / "ops.json").write_text(
        json.dumps([{"uuid": "00000000-0000-0000-0000-00000000000" + str(i), "name": n,
                     "level": 4, "bypassesPlayerLimit": False}
                    for i, n in enumerate(namen)]),
        encoding="utf-8")
    return ordner


def _erkannt(zeile: str, ordner: Path | None) -> bool:
    from app.services.process_service import _looks_like_ingame_restart

    return _looks_like_ingame_restart(zeile, server_id=SID, server_ordner=ordner)


# Anna ist Op. Keine dieser Zeilen ist ihr /restart.
FALSCH = [
    # Chat, auch mit dem Vermerk der Signaturpruefung davor
    KOPF + "<Anna> issued server command: /restart",
    KOPF + "[Not Secure] <Anna> wer hat issued server command: /restart getippt?",
    # /msg mit dem Text als Nachricht
    KOPF + "Bob issued server command: /msg Anna issued server command: /restart",
    # /msg mit eingebettetem Vorspann und dem Namen eines Ops
    KOPF + "Bob issued server command: /msg Anna ]: Anna issued server command: /restart",
    # Chat mit eingebettetem Vorspann
    KOPF + "<Bob> ]: Anna issued server command: /restart",
    # hinter restart steht noch etwas
    KOPF + "Anna issued server command: /restart jetzt",
    KOPF + "Anna issued server command: /restarted",
    # ohne den Vorspann des Servers
    "Anna issued server command: /restart",
    # die gestrichene Form ohne Quelle
    KOPF + "Anna executed command: /restart",
]


@pytest.mark.parametrize("zeile", FALSCH)
def test_keine_dieser_zeilen_ist_ein_restart(tmp_path, zeile):
    assert not _erkannt(zeile + "\n", _ops(tmp_path, "Anna"))


@pytest.mark.parametrize("zeile", [
    KOPF + "Anna issued server command: /restart",
    KOPF + "anna issued server command: /restart\r\n",        # Gross/Klein egal
    KOPF + "Anna issued server command: /RESTART  ",
    KOPF + "Anna issued server command: /bukkit:restart",      # mit Namensraum
    KOPF + ".Kiesel issued server command: /restart",          # Bedrock-Punkt
])
def test_die_befehlszeile_eines_ops_ist_ein_restart(tmp_path, zeile):
    assert _erkannt(zeile, _ops(tmp_path, "ANNA", ".Kiesel"))


def test_die_befehlszeile_eines_nicht_ops_ist_keiner(tmp_path):
    """Paper verweigert ihm den Befehl - der Manager darf ihn dann nicht ausfuehren."""
    assert not _erkannt(KOPF + "Bob issued server command: /restart", _ops(tmp_path, "Anna"))


def test_ein_fester_operator_braucht_die_datei_nicht(tmp_path):
    from app.services.global_access_service import geschuetzte_ops

    name = geschuetzte_ops()[0]["name"]
    assert not (tmp_path / "ops.json").exists()
    assert _erkannt(KOPF + name.upper() + " issued server command: /restart", tmp_path)


@pytest.mark.parametrize("inhalt", [None, "{kaputt", '{"name": "Anna"}'])
def test_ohne_lesbare_ops_datei_kein_neustart_und_eine_zeile(client, tmp_path, inhalt):
    """ops.json fehlt, ist kaputt oder hat die falsche Gestalt: kein Neustart, und EINE
    Zeile im Protokoll, damit ein Betreiber, dessen /restart nichts tut, den Grund findet."""
    from app.db.session import SessionLocal
    from app.models.audit_log import AuditLog

    if inhalt is not None:
        (tmp_path / "ops.json").write_text(inhalt, encoding="utf-8")
    assert not _erkannt(KOPF + "Anna issued server command: /restart", tmp_path)
    with SessionLocal() as db:
        zeilen = db.query(AuditLog).filter(
            AuditLog.action == "server.ingame_restart_ignored").all()
    assert len(zeilen) == 1
    assert zeilen[0].server_id == SID
    assert "name=Anna" in (zeilen[0].details or "")
    assert "ops.json" in (zeilen[0].details or "")


def test_eine_andere_zeile_liest_die_datei_nicht(tmp_path, monkeypatch):
    """Die Datei wird erst gelesen, wenn das Muster passt - jede Zeile des Servers geht
    durch diese Pruefung."""
    from app.services import process_service

    gelesen = []
    echt = Path.read_text

    def _zaehle(self, *a, **kw):
        gelesen.append(self.name)
        return echt(self, *a, **kw)

    monkeypatch.setattr(Path, "read_text", _zaehle)
    ordner = _ops(tmp_path, "Anna")
    gelesen.clear()
    for zeile in FALSCH + [KOPF + "Done (3.2s)! For help, type \"help\""]:
        process_service._looks_like_ingame_restart(zeile, server_id=SID,
                                                   server_ordner=ordner)
    assert gelesen == []
    assert process_service._looks_like_ingame_restart(
        KOPF + "Anna issued server command: /restart", server_id=SID, server_ordner=ordner)
    assert gelesen == ["ops.json"]


class _Prozess:
    """Ein Serverprozess, der nur Zeilen ausgibt - kein echter Start."""

    def __init__(self, zeilen):
        self.stdout = io.StringIO("".join(zeilen))

    def wait(self, timeout=None):
        return 0

    def poll(self):
        return 0


def test_der_konsolenleser_startet_nur_fuer_den_op_neu(tmp_path, monkeypatch):
    """Ende zu Ende durch _stream_output: der Serverordner kommt dort an."""
    from app.services import process_service
    from app.services.console_service import console_service

    neustarts = []
    monkeypatch.setattr(process_service, "request_restart_by_server_id",
                        lambda server_id, **kw: neustarts.append((server_id, kw.get("source"))))
    zeilen = [z + "\n" for z in FALSCH]
    zeilen += [KOPF + "Bob issued server command: /restart\n",
               KOPF + "Anna issued server command: /restart\n"]
    console_service._lines.pop(SID, None)
    try:
        process_service._stream_output(SID, _Prozess(zeilen), tmp_path / "session.log",
                                       _ops(tmp_path, "Anna"))
    finally:
        console_service._lines.pop(SID, None)
    assert neustarts == [(SID, "ingame_command")]


def test_der_start_reicht_den_serverordner_an_den_leser():
    """Ohne den Ordner fehlt die ops.json - dann gaebe es nie einen Neustart im Spiel."""
    import app.services.process_service as process_service

    quelle = Path(process_service.__file__).read_text(encoding="utf-8")
    treffer = re.findall(r"target=_stream_output,\s*(?:#[^\n]*\n\s*)*args=\(([^)]*)\)",
                         quelle)
    assert treffer == ["server.id, process, log_file_path, base_path"]
