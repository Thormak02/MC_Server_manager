"""Gutscheincodes in den Befehlszeilen der Serverausgabe (Reparaturrunde 1, R2 Teil B).

Funde manager_web-1, takt-1 und plugin-2 (Manager-Seite): Paper schreibt
"<Name> issued server command: /gutschein <CODE>" VOR der Ausfuehrung auf stdout und in
latest.log. Wird der Code dann nicht eingeloest (Abklingzeit, Stoerung, vertippter
Befehlsname, Lobby ohne Freimarken), steht ein gueltiger Code in Konsole, Logseite,
Download, Mitschnitt auf der NAS und im KI-Auszug - lesbar ab view_only.

Die Beispiele sind aus dem Reparaturvertrag abgeschrieben, wortgleich mit der Suite des
Plugins. Jeder Weg hat seine EIGENE Probe, damit ein vergessener Anschluss rot wird und
nicht von einem zweiten Weg verdeckt:

* Konsolenpuffer und Websocket (console_service.append_output)
* Mitschnitt data/logs/server_<id>/session-*.log (process_service._stream_output)
* Logdatei-Leser fuer Logseite und KI-Auszug (log_service.read_log_file/lies_fuer_analyse)
* Download auf der Logseite und in der Dateiliste (log_maske.geschwaerzter_dateistrom)
* Dateiansicht (file_service.read_text_file)
* alles, was an die KI geht (ai_privacy_service.saeubere)
"""
import gzip
import io
import random

import pytest

# (Eingabe, Ausgabe) - abgeschrieben aus reparatur1.md R2.
BEISPIELE = [
    ("Anna issued server command: /gutschein ABCD-EFGH-JKLM-NPQR",
     "Anna issued server command: /gutschein ****"),
    ("Anna issued server command: /GUTSCHEIN abcd efgh jklm npqr",
     "Anna issued server command: /GUTSCHEIN ****"),
    ("Anna issued server command: /freimarken:gutschein 23456789WXYZ2345",
     "Anna issued server command: /freimarken:gutschein ****"),
    ("Anna issued server command: /gutscheine ABCD-EFGH-JKLM-NPQR",
     "Anna issued server command: /gutscheine ****"),
    ("Anna issued server command: /msg Bob ABCD.EFGH.JKLM.NPQR",
     "Anna issued server command: /msg Bob ****"),
    ("Anna issued server command: /gutschein",
     "Anna issued server command: /gutschein"),
    ("Anna issued server command: /restart",
     "Anna issued server command: /restart"),
    ("Anna issued server command: /geld",
     "Anna issued server command: /geld"),
    ("[Server] ABCD-EFGH-JKLM-NPQR",
     "[Server] ABCD-EFGH-JKLM-NPQR"),
]
GESCHWAERZT = [(ein, aus) for ein, aus in BEISPIELE if ein != aus]
UNVERAENDERT = [ein for ein, aus in BEISPIELE if ein == aus]

# So beginnt eine Zeile, wie Paper sie auf stdout und in latest.log schreibt.
KOPF = "[12:34:56 INFO]: "

# Jede Gestalt, in der ein Code aus den Beispielen im Klartext stehen koennte.
CODES = ["ABCD-EFGH-JKLM-NPQR", "abcd efgh jklm npqr", "23456789WXYZ2345",
         "ABCD.EFGH.JKLM.NPQR", "ABCDEFGHJKLMNPQR"]


def _ohne_zeitstempel(zeile: str) -> str:
    """console_service setzt "[HH:MM:SS] " davor."""
    return zeile.split("] ", 1)[1]


# ------------------------------------------------------------------ die Regel selbst

@pytest.mark.parametrize("eingabe, ausgabe", BEISPIELE)
def test_die_beispiele_aus_dem_vertrag(eingabe, ausgabe):
    from app.services.log_maske import schwaerze_befehlszeile

    assert schwaerze_befehlszeile(eingabe) == ausgabe


@pytest.mark.parametrize("eingabe, ausgabe", BEISPIELE)
def test_der_kopf_der_paperzeile_bleibt_stehen(eingabe, ausgabe):
    from app.services.log_maske import schwaerze_befehlszeile

    assert schwaerze_befehlszeile(KOPF + eingabe) == KOPF + ausgabe


@pytest.mark.parametrize("eingabe, ausgabe", BEISPIELE)
def test_die_beispiele_sind_idempotent(eingabe, ausgabe):
    from app.services.log_maske import schwaerze_befehlszeile

    assert schwaerze_befehlszeile(schwaerze_befehlszeile(eingabe)) == ausgabe


# Die weiteren Faelle mit Ausgabe - WORTGLEICH in BefehlszeileTest (Plugin, Test 3, 4
# und 6): "im Rest" heisst hinter der ERSTEN Marke, und Gross/Klein gilt nur fuer ASCII
# (langes s und Kelvinzeichen sind kein S und kein K).
KANTEN = [
    ("[12:34:56 INFO]: Anna issued server command: /gutschein ABCD-EFGH-JKLM-NPQR",
     "[12:34:56 INFO]: Anna issued server command: /gutschein ****"),
    ("Anna ISSUED SERVER COMMAND: /msg Bob ABCD-EFGH-JKLM-NPQR",
     "Anna ISSUED SERVER COMMAND: /msg Bob ****"),
    ("ABCDEFGHJKLMNPQR issued server command: /msg Bob ABCDEFGHJKLMNPQR",
     "ABCDEFGHJKLMNPQR issued server command: /msg Bob ****"),
    ("Anna issued server command: /gutschein ABCD-EFGH",
     "Anna issued server command: /gutschein ****"),
    ("Anna issued server command: /Freimarken:Gutschein abcd",
     "Anna issued server command: /Freimarken:Gutschein ****"),
    ("Anna issued server command: /hilfe gutschein",
     "Anna issued server command: /hilfe gutschein"),
    ("Anna issued server command: /gutscheinliste x",
     "Anna issued server command: /gutscheinliste x"),
    ("Anna issued server command: /msg Bob \u017fBCD-EFGH-JKLM-NPQR",
     "Anna issued server command: /msg Bob \u017fBCD-EFGH-JKLM-NPQR"),
    ("Anna issued server command: /msg Bob \u212aBCD-EFGH-JKLM-NPQR",
     "Anna issued server command: /msg Bob \u212aBCD-EFGH-JKLM-NPQR"),
    ("Anna issued server command: /gut\u017fchein x",
     "Anna issued server command: /gut\u017fchein x"),
]


@pytest.mark.parametrize("eingabe, ausgabe", KANTEN)
def test_die_kanten_wie_im_plugin(eingabe, ausgabe):
    from app.services.log_maske import schwaerze_befehlszeile

    assert schwaerze_befehlszeile(eingabe) == ausgabe
    assert schwaerze_befehlszeile(ausgabe) == ausgabe


def test_idempotent_auch_fuer_zufaellige_zeilen():
    """schwaerze(schwaerze(x)) == schwaerze(x) - sonst schwaerzt ein zweiter Weg (Lesen
    nach dem Schreiben) eine schon geschwaerzte Zeile weiter, und das Plugin, dessen
    Filter auf genau dieser Gleichheit beruht, liefe in eine Schleife."""
    from app.services.log_maske import schwaerze_befehlszeile

    stuecke = ["issued server command: ", "ISSUED SERVER COMMAND:", "/", "gutschein",
               "GUTSCHEIN", "freimarken:", "ABCD", "efgh", "2345", "WXYZ", "-", " ",
               ".", "  ", "\t", "x", "I", "O", "0", "1", "****", "/msg Bob ", "\r",
               "\n", ":", "_"]
    zufall = random.Random(20261129)
    geprueft = 0
    for _ in range(4000):
        zeile = "".join(zufall.choice(stuecke) for _ in range(zufall.randint(1, 14)))
        einmal = schwaerze_befehlszeile(zeile)
        assert schwaerze_befehlszeile(einmal) == einmal, repr(zeile)
        assert einmal.count("\n") == zeile.count("\n"), repr(zeile)
        geprueft += 1
    assert geprueft == 4000


@pytest.mark.parametrize("ende", ["\n", "\r\n"])
def test_das_zeilenende_bleibt_und_zaehlt_nicht_als_rest(ende):
    """Ein Umbruch hinter '/gutschein' ist kein 'danach folgt noch etwas'."""
    from app.services.log_maske import schwaerze_befehlszeile

    for eingabe, ausgabe in BEISPIELE:
        assert schwaerze_befehlszeile(eingabe + ende) == ausgabe + ende
    mehrere = ende.join(ein for ein, _ in BEISPIELE) + ende
    assert schwaerze_befehlszeile(mehrere) == ende.join(aus for _, aus in BEISPIELE) + ende


def _anna_ist_op(ordner):
    """Der Neustart im Spiel gilt nur fuer einen Operator (tests/test_ingame_restart.py)."""
    (ordner / "ops.json").write_text('[{"uuid": "x", "name": "Anna", "level": 4}]',
                                     encoding="utf-8")
    return ordner


def test_die_restart_erkennung_geht_weiter(tmp_path):
    """process_service erkennt den Neustart im Spiel an genau dieser Befehlszeile."""
    from app.services.log_maske import schwaerze_befehlszeile
    from app.services.process_service import _looks_like_ingame_restart

    zeile = schwaerze_befehlszeile(KOPF + "Anna issued server command: /restart\n")
    assert _looks_like_ingame_restart(zeile, server_id=990_100,
                                      server_ordner=_anna_ist_op(tmp_path))


# ------------------------------------------------------------------ Konsole

def test_der_konsolenpuffer_traegt_keinen_code():
    """Konsolenseite (400 Zeilen ab can_view), Logseite 'Aktuelle Sitzung' und der
    KI-Auszug lesen alle ueber get_console_lines aus diesem Puffer."""
    from app.services.console_service import console_service
    from app.services.log_service import get_console_lines

    sid = 990_101
    console_service._lines.pop(sid, None)
    try:
        for eingabe, _ in BEISPIELE:
            console_service.append_output(sid, KOPF + eingabe + "\n")
        zeilen = [_ohne_zeitstempel(z) for z in get_console_lines(sid, limit_lines=50)]
    finally:
        console_service._lines.pop(sid, None)
    assert zeilen == [KOPF + aus for _, aus in BEISPIELE]


def test_der_websocket_bekommt_die_geschwaerzte_zeile():
    import asyncio
    import threading

    from app.services.console_service import ConsoleService, WebSocketSubscription

    class _Socket:
        def __init__(self):
            self.texte = []

        async def send_text(self, text):
            self.texte.append(text)

    dienst = ConsoleService()
    schleife = asyncio.new_event_loop()
    faden = threading.Thread(target=schleife.run_forever, daemon=True)
    faden.start()
    socket = _Socket()
    dienst._sockets[7].add(WebSocketSubscription(websocket=socket, loop=schleife))
    try:
        for eingabe, _ in BEISPIELE:
            dienst.append_output(7, KOPF + eingabe)
    finally:
        schleife.call_soon_threadsafe(schleife.stop)
        faden.join(5)
        schleife.close()
    assert [_ohne_zeitstempel(t) for t in socket.texte] == [KOPF + aus for _, aus in BEISPIELE]


class _Prozess:
    """Ein Serverprozess, der nur Zeilen ausgibt - kein echter Start."""

    def __init__(self, zeilen):
        self.stdout = io.StringIO("".join(zeilen))

    def wait(self, timeout=None):
        return 0

    def poll(self):
        return 0


def test_der_mitschnitt_auf_der_platte_traegt_keinen_code(tmp_path, monkeypatch):
    """_stream_output schreibt session-*.log; der Sync-Task spiegelt es auf die NAS.

    Dieselbe Probe haelt: der Puffer ist geschwaerzt, und der /restart im Spiel wird
    weiter erkannt (genau einmal)."""
    from app.services import process_service
    from app.services.console_service import console_service

    neustarts = []
    monkeypatch.setattr(process_service, "request_restart_by_server_id",
                        lambda server_id, **kw: neustarts.append((server_id, kw.get("source"))))
    sid = 990_102
    console_service._lines.pop(sid, None)
    mitschnitt = tmp_path / "session-test.log"
    try:
        process_service._stream_output(
            sid, _Prozess([KOPF + ein + "\n" for ein, _ in BEISPIELE]), mitschnitt,
            _anna_ist_op(tmp_path))
        puffer = [_ohne_zeitstempel(z) for z in console_service.get_recent_lines(sid, 50)]
    finally:
        console_service._lines.pop(sid, None)

    erwartet = [KOPF + aus for _, aus in BEISPIELE]
    assert mitschnitt.read_text(encoding="utf-8").split("\n") == erwartet + [""]
    assert puffer == erwartet
    assert neustarts == [(sid, "ingame_command")]


# ------------------------------------------------------------------ Logdateien

def _logserver(tmp_path):
    from app.models.server import Server

    basis = tmp_path / "srv"
    (basis / "logs").mkdir(parents=True)
    text = "".join(KOPF + ein + "\n" for ein, _ in BEISPIELE)
    (basis / "logs" / "latest.log").write_text(text, encoding="utf-8", newline="\n")
    (basis / "logs" / "2026-11-28-1.log.gz").write_bytes(gzip.compress(text.encode("utf-8")))
    return Server(id=990_103, name="maske", slug="maske", server_type="paper",
                  mc_version="26.3", base_path=str(basis), port=25990)


@pytest.mark.parametrize("schluessel", ["server:latest.log", "server:2026-11-28-1.log.gz"])
def test_der_logdatei_leser_schwaerzt(tmp_path, schluessel):
    """Logseite (read_log_file) und KI-Auszug (lies_fuer_analyse) - auch aus einem
    rotierten .log.gz und fuer einen Server ohne Plugin (die Lobby)."""
    from app.services.log_service import lies_fuer_analyse, read_log_file

    server = _logserver(tmp_path)
    erwartet = [KOPF + aus for _, aus in BEISPIELE]
    zeilen, _ = read_log_file(server, schluessel, limit_lines=100)
    assert zeilen == erwartet
    zeilen, _, gesamt = lies_fuer_analyse(server, schluessel)
    assert zeilen == erwartet
    assert gesamt == len(BEISPIELE)


def test_der_dateistrom_laesst_fremde_bytes_unberuehrt(tmp_path):
    """Nur eine geschwaerzte Zeile wird neu kodiert. Alles andere geht Byte fuer Byte
    hinaus - auch CRLF und Bytes, die kein UTF-8 sind."""
    from app.services.log_maske import geschwaerzter_dateistrom

    fremd = b"[12:00:00 INFO]: kaputt \xff\xfe hier\r\n[12:00:01 INFO]: Done (3.2s)!\r\n"
    roh = (fremd + (KOPF + GESCHWAERZT[0][0] + "\r\n").encode("utf-8") + fremd)
    erwartet = (fremd + (KOPF + GESCHWAERZT[0][1] + "\r\n").encode("utf-8") + fremd)
    datei = tmp_path / "latest.log"
    datei.write_bytes(roh)
    assert b"".join(geschwaerzter_dateistrom(datei, block=7)) == erwartet
    gepackt = tmp_path / "alt.log.gz"
    gepackt.write_bytes(gzip.compress(roh))
    assert gzip.decompress(b"".join(geschwaerzter_dateistrom(gepackt, block=7))) == erwartet


def test_die_sicherung_traegt_keinen_code(tmp_path):
    """Fund nB-2: Das ZIP der Sicherung nahm logs/latest.log roh mit - herunterladen darf
    es, wer den Server nur SEHEN darf. Protokolle geschwaerzt (auch das .log.gz), jede
    andere Datei Byte fuer Byte; level.dat traegt dieselbe Zeile und bleibt trotzdem
    gleich, weil sie kein Protokoll ist (EINE Regel: ist_protokolldatei)."""
    import zipfile
    from pathlib import Path

    from app.services.backup_service import _iter_backup_files, _write_zip

    basis = Path(_logserver(tmp_path).base_path)
    (basis / "world").mkdir()
    level = (bytes(range(256)) + (KOPF + GESCHWAERZT[0][0] + "\n").encode("utf-8")
             + b"\x00\xff\xfe")
    (basis / "world" / "level.dat").write_bytes(level)
    ziel = tmp_path / "sicherung.zip"

    _, geschrieben, uebersprungen = _write_zip(basis, _iter_backup_files(basis, "full"), ziel)

    assert (geschrieben, uebersprungen) == (3, 0)
    erwartet = "".join(KOPF + aus + "\n" for _, aus in BEISPIELE)
    with zipfile.ZipFile(ziel) as archiv:
        assert sorted(archiv.namelist()) == ["logs/2026-11-28-1.log.gz", "logs/latest.log",
                                             "world/level.dat"]
        neu = archiv.read("logs/latest.log").decode("utf-8")
        alt = gzip.decompress(archiv.read("logs/2026-11-28-1.log.gz")).decode("utf-8")
        assert archiv.read("world/level.dat") == level
    assert neu == erwartet
    assert alt == erwartet
    assert "Anna issued server command: /gutschein ****" in neu
    for ein, _ in GESCHWAERZT:
        assert KOPF + ein not in neu + alt, ein


def test_die_sicherung_fragt_wie_die_dateiansicht_mit_dem_aufgeloesten_pfad(tmp_path):
    """Naht Sicherung/Dateiansicht: Die Dateiansicht fragt ist_protokolldatei mit dem
    AUFGELOESTEN Pfad (file_service.ist_serverprotokoll), die Sicherung fragte nur mit dem
    Archivnamen. Ueber eine Junction im Serverordner (rglob folgt ihr) lag crash-reports/
    so unter einem anderen Namen roh im Archiv. Nachgestellt mit einem Umweg ueber "..":
    der Name liegt nicht in crash-reports/, die Datei schon. Gegenrichtung: eine Notiz in
    world/ mit denselben Zeilen bleibt byte-gleich."""
    import zipfile
    from pathlib import Path

    from app.services.backup_service import _write_zip

    basis = Path(_logserver(tmp_path).base_path)
    (basis / "crash-reports").mkdir()
    (basis / "world").mkdir()
    roh = "".join(KOPF + ein + "\n" for ein, _ in BEISPIELE)
    (basis / "crash-reports" / "crash-2026-11-29.txt").write_text(roh, encoding="utf-8",
                                                                  newline="\n")
    (basis / "world" / "notiz.txt").write_text(roh, encoding="utf-8", newline="\n")
    umweg = basis / "world" / ".." / "crash-reports" / "crash-2026-11-29.txt"
    ziel = tmp_path / "sicherung.zip"

    _, geschrieben, uebersprungen = _write_zip(basis, [umweg, basis / "world" / "notiz.txt"],
                                               ziel)

    assert (geschrieben, uebersprungen) == (2, 0)
    with zipfile.ZipFile(ziel) as archiv:
        absturz = [n for n in archiv.namelist() if n.endswith("crash-2026-11-29.txt")]
        assert len(absturz) == 1, archiv.namelist()
        neu = archiv.read(absturz[0]).decode("utf-8")
        assert archiv.read("world/notiz.txt").decode("utf-8") == roh
    assert neu == "".join(KOPF + aus + "\n" for _, aus in BEISPIELE)
    assert "Anna issued server command: /gutschein ****" in neu


# ------------------------------------------------------------------ Seiten und Downloads

def _anmelden_mit_server(client, tmp_path, monkeypatch):
    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.services import central_storage_service

    # Die Logseite legt den Laufzeitordner an - nicht im echten data/logs.
    laufzeit = tmp_path / "laufzeitlogs"
    laufzeit.mkdir()
    monkeypatch.setattr(central_storage_service, "logs_dir", lambda: laufzeit)

    basis = tmp_path / "srv-seite"
    (basis / "logs").mkdir(parents=True)
    text = "".join(KOPF + ein + "\n" for ein, _ in GESCHWAERZT)
    (basis / "logs" / "latest.log").write_text(text, encoding="utf-8", newline="\n")
    (basis / "logs" / "2026-11-28-1.log.gz").write_bytes(gzip.compress(text.encode("utf-8")))
    with SessionLocal() as db:
        server = Server(name="maske-seite", slug="maske-seite", server_type="paper",
                        mc_version="26.3", base_path=str(basis), port=25991,
                        status="stopped", start_mode="command",
                        start_command="java -jar server.jar")
        db.add(server)
        db.commit()
        sid = server.id
    antwort = client.post("/login", data={"username": "admin", "password": "admin123!"},
                          follow_redirects=False)
    assert antwort.status_code == 303
    return sid, "".join(KOPF + aus + "\n" for _, aus in GESCHWAERZT)


def _kein_code(text: str) -> None:
    for code in CODES:
        assert code not in text, code


def test_die_logseite_zeigt_keinen_code(client, tmp_path, monkeypatch):
    sid, _ = _anmelden_mit_server(client, tmp_path, monkeypatch)
    antwort = client.get(f"/servers/{sid}/logs", params={"file": "server:latest.log"})
    assert antwort.status_code == 200
    _kein_code(antwort.text)
    assert "Anna issued server command: /gutschein ****" in antwort.text


@pytest.mark.parametrize("schluessel", ["server:latest.log", "server:2026-11-28-1.log.gz"])
def test_der_download_der_logseite_ist_geschwaerzt(client, tmp_path, monkeypatch, schluessel):
    """Vorher ging die Datei roh hinaus (FileResponse) - ein Klick neben der Logseite."""
    sid, erwartet = _anmelden_mit_server(client, tmp_path, monkeypatch)
    antwort = client.get(f"/servers/{sid}/logs/download", params={"file": schluessel})
    assert antwort.status_code == 200
    inhalt = antwort.content
    if schluessel.endswith(".gz"):
        inhalt = gzip.decompress(inhalt)
    assert inhalt.decode("utf-8") == erwartet
    assert schluessel.split(":", 1)[1] in antwort.headers.get("content-disposition", "")


def test_die_dateiansicht_zeigt_keinen_code(client, tmp_path, monkeypatch):
    """Die Dateiliste nimmt jeden Pfad im Serverordner, also auch logs/latest.log -
    ohne Schwaerzung dort waere die der Logseite einen Umweg weit umgangen."""
    sid, _ = _anmelden_mit_server(client, tmp_path, monkeypatch)
    antwort = client.get(f"/servers/{sid}/files",
                         params={"file": "logs/latest.log", "mode": "raw"})
    assert antwort.status_code == 200
    _kein_code(antwort.text)
    assert "/gutschein ****" in antwort.text


@pytest.mark.parametrize("pfad", ["logs/latest.log", "logs/2026-11-28-1.log.gz",
                                  "logs/../logs/latest.log"])
def test_der_dateidownload_eines_logs_ist_geschwaerzt(client, tmp_path, monkeypatch, pfad):
    sid, erwartet = _anmelden_mit_server(client, tmp_path, monkeypatch)
    antwort = client.get(f"/servers/{sid}/files/download", params={"path": pfad})
    assert antwort.status_code == 200
    inhalt = antwort.content
    if pfad.endswith(".gz"):
        inhalt = gzip.decompress(inhalt)
    assert inhalt.decode("utf-8") == erwartet


def test_die_ki_vorschau_zeigt_keinen_code(client, tmp_path, monkeypatch):
    """Ende zu Ende: was an die KI ginge. Hier halten ZWEI Riegel (Leser und
    saeubere); jeder hat oben seine eigene Probe."""
    sid, _ = _anmelden_mit_server(client, tmp_path, monkeypatch)
    antwort = client.get(f"/api/servers/{sid}/logs/ki-vorschau",
                         params={"file": "server:latest.log"})
    assert antwort.status_code == 200, antwort.text
    _kein_code(antwort.text)
    assert "/gutschein ****" in antwort.json()["text"]


# ------------------------------------------------------------------ KI

@pytest.mark.parametrize("namen_ersetzen", [False, True])
def test_saeubere_schwaerzt_den_code(namen_ersetzen):
    """Fund manager_web-1: saeubere gab die Zeile vorher unveraendert zurueck.

    Gilt fuer jeden Text, der hinausgeht - auch fuer eine Datei, die der Agent liest,
    oder eine Zeile, die jemand ins Fragefeld kopiert."""
    from app.services.ai_privacy_service import saeubere

    text = "\n".join(KOPF + ein for ein, _ in BEISPIELE)
    sauber, bericht = saeubere(text, namen_ersetzen=namen_ersetzen)
    assert sauber == "\n".join(KOPF + aus for _, aus in BEISPIELE)
    assert bericht["geheimnisse"] == len(GESCHWAERZT)


FOLGEZEILE = "[12:00:02 WARN]: java.lang.IllegalStateException: Folgezeile"


@pytest.mark.parametrize("namen_ersetzen", [False, True])
@pytest.mark.parametrize("daten", [
    {"ausschnitt": KOPF + "Anna issued server command: /gutschein ****\n" + FOLGEZEILE},
    {"zeilen": [KOPF + "Anna issued server command: /gutschein ****", FOLGEZEILE],
     "quelle": "server:latest.log"},
    {"inhalt": KOPF + "Anna issued server command: /msg Bob hallo\n" + FOLGEZEILE
     + " ABCDEFGHJKLMNPQR"},
])
def test_das_werkzeugergebnis_bleibt_ganz(daten, namen_ersetzen):
    """Fund nB-4: Der Agent packt sein Ergebnis in EINE JSON-Zeile, und ai_service
    saeuberte sie als Text. Regel 1 schnitt hinter der ersten '/gutschein ****'-Zeile alles
    ab (das JSON war danach kaputt), Regel 2 schwaerzte nach einer /msg-Zeile jeden
    16er-Block im ganzen Rest. Auf dem Shop-Server steht die erste Zeile nach jeder
    Einloesung im Log."""
    import json

    from app.services.ai_agent_service import _ergebnis_text
    from app.services.ai_service import _saeubere_block

    block = _saeubere_block({"type": "tool_result", "tool_use_id": "t1",
                             "content": _ergebnis_text(daten)}, namen_ersetzen)
    assert block["tool_use_id"] == "t1"
    assert json.loads(block["content"]) == daten


@pytest.mark.parametrize("namen_ersetzen", [False, True])
def test_ein_rohcode_im_json_wird_trotzdem_geschwaerzt(namen_ersetzen):
    """Der Verlauf kommt aus dem Browser - ein tool_result muss nicht durch _ergebnis_text
    gegangen sein. Jeder Text darin wird einzeln geschwaerzt."""
    import json

    from app.services.ai_service import _saeubere_block

    roh = {"zeilen": [KOPF + ein for ein, _ in GESCHWAERZT] + [FOLGEZEILE],
           "inhalt": "\n".join(KOPF + ein for ein, _ in GESCHWAERZT)}
    block = _saeubere_block({"type": "tool_result",
                             "content": json.dumps(roh, ensure_ascii=False)},
                            namen_ersetzen)
    _kein_code(block["content"])
    sauber = json.loads(block["content"])
    assert sauber["zeilen"] == [KOPF + aus for _, aus in GESCHWAERZT] + [FOLGEZEILE]
    assert sauber["inhalt"] == "\n".join(KOPF + aus for _, aus in GESCHWAERZT)


def test_kein_json_geht_wie_bisher_als_text():
    from app.services.ai_service import _saeubere_block

    block = _saeubere_block({"type": "tool_result",
                             "content": KOPF + GESCHWAERZT[0][0] + "\n" + FOLGEZEILE},
                            False)
    assert block["content"] == KOPF + GESCHWAERZT[0][1] + "\n" + FOLGEZEILE


def test_namen_gelten_fuer_das_ganze_ergebnis():
    """Je Text gesaeubert, aber die Namen ueber die GANZE Struktur gesucht: Derselbe Name
    bekommt in jedem Text denselben Platzhalter, auch wo er nur einmal als Spieler
    erkennbar ist - so, wie es im einen Blob vorher auch war."""
    import json

    from app.services.ai_service import _saeubere_block

    roh = {"zeilen": [KOPF + "Kiesel joined the game", "Kiesel hat eine Kiste geoeffnet",
                      KOPF + "<Brocken> hallo Kiesel"]}
    block = _saeubere_block({"type": "tool_result", "content": json.dumps(roh)}, True)
    sauber = json.loads(block["content"])
    assert sauber == {"zeilen": [KOPF + "Spieler1 joined the game",
                                 "Spieler1 hat eine Kiste geoeffnet",
                                 KOPF + "<Spieler2> hallo Spieler1"]}


@pytest.mark.parametrize("daten", [
    {"inhalt": "[12:00:00 INFO]: Zeile mit \"Zitat\"\n" * 900, "gekuerzt": False},
    {"dateien": [{"pfad": f"plugins/ordner-{i:05d}/einstellungen.yml", "groesse": i}
                 for i in range(600)]},
])
def test_das_gekuerzte_ergebnis_bleibt_json(daten):
    """_ergebnis_text kuerzte den FERTIGEN Text - danach war es kein JSON mehr, und
    ai_service fiele beim Versand auf den Blob zurueck."""
    import json

    from app.services.ai_agent_service import MAX_ERGEBNIS, _ergebnis_text

    assert len(json.dumps(daten, ensure_ascii=False)) > MAX_ERGEBNIS
    text = _ergebnis_text(daten)
    assert len(text) <= MAX_ERGEBNIS
    gelesen = json.loads(text)
    assert set(gelesen) == set(daten)
    assert "(gekuerzt)" in text or len(gelesen["dateien"]) < len(daten["dateien"])
