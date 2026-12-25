"""Gutscheincodes in den Befehlszeilen der Serverausgabe (Reparaturrunde 1, R2 Teil B).

Funde manager_web-1, takt-1 und plugin-2 (Manager-Seite): Paper schreibt
"<Name> issued server command: /gutschein <CODE>" VOR der Ausfuehrung auf stdout und in
latest.log. Wird der Code dann nicht eingeloest (Abklingzeit, Stoerung, vertippter
Befehlsname, Lobby ohne Freimarken), steht ein gueltiger Code in Konsole, Logseite,
Download, Mitschnitt auf der NAS und im KI-Auszug - lesbar ab view_only.

Die Beispiele MIT Befehlsmarke sind aus dem Reparaturvertrag abgeschrieben und stehen
wortgleich in der Suite des Plugins - test_die_befehlszeilen_wie_im_plugin liest sie dort
und haelt es. Jeder Weg hat seine EIGENE Probe, damit ein vergessener Anschluss rot wird
und nicht von einem zweiten Weg verdeckt:

* Konsolenpuffer und Websocket (console_service.append_output)
* Mitschnitt data/logs/server_<id>/session-*.log (process_service._stream_output)
* Logdatei-Leser fuer Logseite und KI-Auszug (log_service.read_log_file/lies_fuer_analyse)
* Download auf der Logseite und in der Dateiliste (log_maske.geschwaerzter_dateistrom)
* Dateiansicht (file_service.read_text_file)
* alles, was an die KI geht (ai_privacy_service.saeubere)

Seit dem 01.12.2026 (Punkt 33, Entscheidung des Betreibers) schwaerzt der Manager einen
Codeblock in JEDER Zeile, auch im Chat - Regel 3 in log_maske. Die Zeilen ohne Marke
stehen darum mit in BEISPIELE: So laeuft jeder Weg oben auch mit einer Chatzeile.
"""
import gzip
import io
import random
import re
from pathlib import Path

import pytest

# (Eingabe, Ausgabe) - abgeschrieben aus reparatur1.md R2. Die Zeilen MIT Befehlsmarke
# stehen in derselben Reihenfolge in BefehlszeileTest.java (Plugin) und muessen dort
# dasselbe ergeben - test_die_befehlszeilen_wie_im_plugin liest sie aus dem Quelltext und
# haelt beides. Die Zeilen OHNE Marke weichen mit Absicht ab: Die Zeile "[Server] ..."
# laesst das Plugin stehen, hier schwaerzt sie seit dem 01.12.2026 Regel 3; den Chat
# faengt das Plugin selbst ab (Gutscheinwache).
BEISPIELE = [
    ("Anna issued server command: /gutschein ABCD-EFGH-JKLM-NPQR",
     "Anna issued server command: /gutschein ****"),
    ("Anna issued server command: /GUTSCHEIN abcd efgh jklm npqr",
     "Anna issued server command: /GUTSCHEIN ****"),
    ("Anna issued server command: /freimarken:gutschein 23456789WXYZ2345",
     "Anna issued server command: /freimarken:gutschein ****"),
    ("Anna issued server command: /gutscheine ABCD-EFGH-JKLM-NPQR",
     "Anna issued server command: /gutscheine ****"),
    # /frage traegt den Fragetext an die Auskunft [19.12.2026, R56] - nie ins Protokoll.
    ("Anna issued server command: /frage Wie kaufe ich eine Parzelle?",
     "Anna issued server command: /frage ****"),
    ("Anna issued server command: /freimarken:frage ok",
     "Anna issued server command: /freimarken:frage ****"),
    ("Anna issued server command: /FRAGE wo wohnt Bob?",
     "Anna issued server command: /FRAGE ****"),
    ("Anna issued server command: /frage", "Anna issued server command: /frage"),
    ("Anna issued server command: /fragen Bob", "Anna issued server command: /fragen Bob"),
    # Seit dem 01.12.2026 trennen nur Leerzeichen und Strich - die zwei Zeichen, die
    # /gutschein herausnimmt. Mit Punkten nimmt /gutschein den Code nicht an.
    ("Anna issued server command: /msg Bob ABCD.EFGH.JKLM.NPQR",
     "Anna issued server command: /msg Bob ABCD.EFGH.JKLM.NPQR"),
    # Die Fenster-Vereinigung auch in Regel 2 (Gutachten g1, Fund 2): Schon "AnnaBert
    # ABCD-EFGH" hat die Form, und von links genommen blieb "****-JKLM-NPQR" stehen.
    ("Anna issued server command: /msg AnnaBert ABCD-EFGH-JKLM-NPQR",
     "Anna issued server command: /msg ****"),
    # Die UUID-Ausnahme gilt auch dort - sonst waere Regel 2 nicht mehr idempotent.
    ("Anna issued server command: /msg Bob 2345abcd-6789-abcd-ef23-456789abcdef",
     "Anna issued server command: /msg Bob 2345abcd-6789-abcd-ef23-456789abcdef"),
    ("Anna issued server command: /gutschein",
     "Anna issued server command: /gutschein"),
    ("Anna issued server command: /restart",
     "Anna issued server command: /restart"),
    ("Anna issued server command: /geld",
     "Anna issued server command: /geld"),
    ("[Server] ABCD-EFGH-JKLM-NPQR",
     "[Server] ****"),
    # REGEL 3 - Zeilen ohne Marke, Ausgabe ausgeschrieben. Ein Code im Chat, so wie
    # Paper eine unsignierte Nachricht schreibt:
    ("[Not Secure] <Thormak02> mein gutschein ist abcd efgh jklm npqr danke",
     "[Not Secure] <Thormak02> mein gutschein ist **** danke"),
    # Die spitze Klammer trennt nicht - der Name im Chatkopf bleibt stehen. Mit
    # "[Not Secure]" davor, wie Paper eine unsignierte Zeile schreibt. Die KI-Saeuberung
    # liest den Namen dort als Spieler, so wie direkt hinter dem Zeitkopf (Gutachten r3
    # Fund 4) - die Proben mit namen_ersetzen rechnen das aus.
    ("[Not Secure] <Anna> ABCD-EFGH-JKLM-NPQR",
     "[Not Secure] <Anna> ****"),
    # Die Gegenrichtung: in einer UUID steht kein Code. Diese hier traegt zwei Fenster
    # (2345abcd-6789-abcd und ef23-456789abcdef) und bleibt trotzdem ganz.
    ("UUID of player Anna is 2345abcd-6789-abcd-ef23-456789abcdef",
     "UUID of player Anna is 2345abcd-6789-abcd-ef23-456789abcdef"),
    # Ein Zeichen, das nur Java als Zeilenende liest, ist weder Ende noch Leerraum:
    # Regel 1 greift nicht - wortgleich in BefehlszeileTest (Pattern.UNIX_LINES).
    ("Anna issued server command: /gutschein\u2028",
     "Anna issued server command: /gutschein\u2028"),
    ("Anna issued server command: /gutschein\u0085",
     "Anna issued server command: /gutschein\u0085"),
    ("Anna issued server command: /gutschein\u2029",
     "Anna issued server command: /gutschein\u2029"),
]
GESCHWAERZT = [(ein, aus) for ein, aus in BEISPIELE if ein != aus]
UNVERAENDERT = [ein for ein, aus in BEISPIELE if ein == aus]

# So beginnt eine Zeile, wie Paper sie auf stdout und in latest.log schreibt.
KOPF = "[12:34:56 INFO]: "

# Jede Gestalt, in der ein Code aus den Beispielen im Klartext stehen koennte.
CODES = ["ABCD-EFGH-JKLM-NPQR", "abcd efgh jklm npqr", "23456789WXYZ2345",
         "ABCDEFGHJKLMNPQR"]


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


# ------------------------------------------------------------------ wortgleich mit dem Plugin
#
# Die Zusage "wortgleich" stand bis zum 01.12.2026 nur im Kopf zweier Dateien. Seit Regel 3
# wich ein Beispiel ab, und keine Probe sah es. Jetzt liest diese Datei den Quelltext des
# Plugins (kein Java-Lauf) und haelt beides: dasselbe Muster, und fuer jede Zeile MIT
# Befehlsmarke dasselbe Ergebnis.

_KERN = Path(__file__).resolve().parents[1] / "freimarken" / "core" / "src"
BEFEHLSZEILE_JAVA = _KERN / "main" / "java" / "de" / "freimarken" / "kern" / "Befehlszeile.java"
BEFEHLSZEILE_TEST_JAVA = (_KERN / "test" / "java" / "de" / "freimarken" / "kern"
                          / "BefehlszeileTest.java")

# Ein Stueck Java: ein Zeichenkettenliteral, ein Name, ein Zeichen der Liste, Leerraum
# oder ein Zeilenkommentar. Was sonst im Block steht, laesst den Leser scheitern.
_JAVA_STUECK = re.compile(r'"(?:[^"\\]|\\.)*"|[A-Za-z_]\w*|[{},+]|\s+|//[^\n]*')
_JAVA_FLUCHT = {"n": "\n", "t": "\t", "r": "\r", '"': '"', "'": "'", "\\": "\\"}


def _java_text(literal: str) -> str:
    """Der Wert eines Java-Literals mit Anfuehrungszeichen - \\uXXXX und die einfachen
    Fluchtfolgen. Eine andere Fluchtfolge wirft, statt still falsch zu lesen."""
    def ersetze(treffer):
        folge = treffer.group(1)
        if folge.startswith("u"):
            return chr(int(folge[1:], 16))
        return _JAVA_FLUCHT[folge]
    return re.sub(r"\\(u[0-9a-fA-F]{4}|.)", ersetze, literal[1:-1])


def _java_konstante(quelltext: str, deklaration: str) -> str:
    """Alle Literale zwischen der Deklaration und ihrem Semikolon, verbunden."""
    stelle = quelltext.index(deklaration + " =")
    ende = quelltext.index(";", stelle)
    return "".join(_java_text(lit) for lit in
                   re.findall(r'"(?:[^"\\]|\\.)*"', quelltext[stelle:ende]))


def _beispiele_aus_befehlszeiletest() -> tuple[list[tuple[str, str]], int]:
    """Die Paare aus BEISPIELE in BefehlszeileTest.java - und, unabhaengig davon
    gezaehlt, wie viele Zeilen dort mit "{" beginnen."""
    text = BEFEHLSZEILE_TEST_JAVA.read_text(encoding="utf-8")
    namen = {"ANNA": _java_konstante(text, "private static final String ANNA")}
    kopf = "private static final String[][] BEISPIELE = {"
    anfang = text.index(kopf) + len(kopf)
    block = text[anfang:text.index("\n    };", anfang)]
    eintraege = sum(1 for zeile in block.splitlines() if zeile.strip().startswith("{"))

    paare: list[tuple[str, str]] = []
    teile: list[str] | None = None
    wert = ""
    stelle = 0
    for stueck in _JAVA_STUECK.finditer(block):
        assert stueck.start() == stelle, "unlesbar ab: " + block[stelle:stelle + 40]
        stelle = stueck.end()
        zeichen = stueck.group()
        if zeichen.isspace() or zeichen.startswith("//") or zeichen == "+":
            continue
        if zeichen == "{":
            assert teile is None, "verschachtelt: " + block[stueck.start():][:40]
            teile, wert = [], ""
        elif zeichen in ",}" and teile is not None:
            teile.append(wert)
            wert = ""
            if zeichen == "}":
                assert len(teile) == 2, teile
                paare.append((teile[0], teile[1]))
                teile = None
        elif zeichen == ",":
            continue    # das Komma zwischen zwei Paaren
        elif zeichen.startswith('"'):
            wert += _java_text(zeichen)
        else:
            wert += namen[zeichen]
    assert stelle == len(block) and teile is None
    return paare, eintraege


def _mit_marke(zeile: str) -> bool:
    return "issued server command:" in zeile.lower()


def test_das_muster_ist_wortgleich_mit_dem_plugin():
    """Block, Fenster und UUID - Zeichen fuer Zeichen derselbe Mustertext wie in
    Befehlszeile.java. Laeuft eine Seite weg (etwa ein Trenner mehr), ist diese Probe rot
    und nicht erst ein Code, der nur auf einer Seite stehen bleibt."""
    from app.services import log_maske

    java = BEFEHLSZEILE_JAVA.read_text(encoding="utf-8")
    muster = _java_konstante(java, "private static final String CODEMUSTER")
    assert muster == log_maske._CODEBLOCK_MUSTER
    assert _java_konstante(java, "static final Pattern UUID") == log_maske._UUID.pattern
    # Und beide setzen ihn gleich zusammen.
    assert 'CODEBLOCK = Pattern.compile("(?i)" + CODEMUSTER)' in java
    assert 'Pattern.compile("(?i)(?=(" + CODEMUSTER + "))")' in java
    assert log_maske._CODEBLOCK.pattern == "(?i)" + muster
    assert log_maske._CODEFENSTER.pattern == "(?i)(?=(" + muster + "))"
    # Nur Leerzeichen und Strich trennen - die zwei Zeichen, die /gutschein herausnimmt.
    assert "[ -]{0,3}" in muster


def test_die_befehlszeilen_wie_im_plugin():
    """Punkt 30: Fuer jede Zeile MIT Befehlsmarke ergibt der Manager dasselbe wie das
    Plugin, gelesen aus BefehlszeileTest.java. Zeilen ohne Marke laesst das Plugin
    stehen; hier gilt Regel 3, und die Beispiele dafuer stehen oben in BEISPIELE."""
    from app.services.log_maske import schwaerze_befehlszeile

    paare, eintraege = _beispiele_aus_befehlszeiletest()
    # Gegen die ZAHL der Zeilen, die dort mit "{" beginnen - ein Leser, der ein Paar
    # verliert, meldet sonst gruen.
    assert len(paare) == eintraege
    mit = [(ein, aus) for ein, aus in paare if _mit_marke(ein)]
    ohne = [(ein, aus) for ein, aus in paare if not _mit_marke(ein)]
    for ein, aus in mit:
        assert schwaerze_befehlszeile(ein) == aus, ein
    for ein, aus in ohne:
        assert ein == aus, "das Plugin laesst eine Zeile ohne Marke stehen: " + ein
    # Dieselben Befehlszeilen in beiden Suiten, in derselben Reihenfolge.
    assert [ein for ein, _ in mit] == [ein for ein, _ in BEISPIELE if _mit_marke(ein)]
    assert len(mit) == 18 and len(ohne) == 1, (len(mit), len(ohne))


# Regel 3 (Zeilen ohne Marke, 01.12.2026) - Ausgabe ausgeschrieben.
REGEL3 = [
    # Ein Wort aus vier Codezeichen HINTER dem Code: von links genommen bliebe "ABCD".
    ("ABCD-EFGH-JKLM-NPQR habe ich", "**** ich"),
    ("habe ABCD-EFGH-JKLM-NPQR", "****"),
    # Zwei Codes, durch ein Leerzeichen getrennt, sind EIN Fenster-Zug.
    ("ABCD-EFGH-JKLM-NPQR WXYZ-2345-6789-ABCD.", "****."),
    # Eine UUID bleibt, ein Code daneben nicht.
    ("Anna 2345abcd-6789-abcd-ef23-456789abcdef ABCDEFGHJKLMNPQR",
     "Anna 2345abcd-6789-abcd-ef23-456789abcdef ****"),
    # Was keine UUID ist (13 statt 12 Zeichen am Ende), schuetzt nichts.
    ("id 2345abcd-6789-abcd-ef23-456789abcdeff", "id ****-ef23-456789abcdeff"),
    # Ein Wort aus vier Codezeichen, nur durch ein Leerzeichen getrennt, geht mit.
    ("Anna ABCD-EFGH-JKLM-NPQR", "****"),
    # Der Preis der Entscheidung, gemessen an den Mitschnitten der NAS: ein CamelCase-Name
    # aus 16 Zeichen. Angenommen und NICHT weiter eingeengt.
    ("[BetterHappyGhast] Loading", "[****] Loading"),
    # Was vor dem 01.12.2026 getroffen wurde und es nicht mehr wird: Punkt und
    # Schraegstrich im Stacktrace, Komma und Doppelpunkt im Satz (Gutachten g4, Fund 2).
    ("\tat java.base/java.lang.Thread.run(Thread.java:1583)",
     "\tat java.base/java.lang.Thread.run(Thread.java:1583)"),
    ("ganz egal, auch wenn du willst", "ganz egal, auch wenn du willst"),
    ("ganz kurz: wann kann ich kommen", "ganz kurz: wann kann ich kommen"),
    # Und was nie getroffen wird: Zeit, Version, Adresse, kurze Woerter.
    ("[12:34:56 INFO]: Done (3.2s)! For help, type \"help\"",
     "[12:34:56 INFO]: Done (3.2s)! For help, type \"help\""),
    ("[12:34:56 INFO]: Starting minecraft server version 26.3",
     "[12:34:56 INFO]: Starting minecraft server version 26.3"),
]


@pytest.mark.parametrize("eingabe, ausgabe", REGEL3)
def test_regel_3_schwaerzt_jede_zeile(eingabe, ausgabe):
    """Punkt 33: Ein Code ohne Schraegstrich im Chat stand roh in Konsole, Log,
    Mitschnitt und KI-Auszug. Der Manager schwaerzt seither jede Zeile."""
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
               "\n", ":", "_",
               # Regel 3: eine UUID, ein Chatkopf
               "2345abcd-6789-abcd-ef23-456789abcdef", "<Anna> ", "AnnaBert "]
    zufall = random.Random(20261129)
    geprueft = 0
    ohne_marke_geschwaerzt = 0
    for _ in range(4000):
        zeile = "".join(zufall.choice(stuecke) for _ in range(zufall.randint(1, 14)))
        einmal = schwaerze_befehlszeile(zeile)
        assert schwaerze_befehlszeile(einmal) == einmal, repr(zeile)
        assert einmal.count("\n") == zeile.count("\n"), repr(zeile)
        geprueft += 1
        if einmal != zeile and "command" not in zeile.lower():
            ohne_marke_geschwaerzt += 1
    assert geprueft == 4000
    # Die Probe muss Regel 3 auch WIRKLICH treffen, sonst prueft sie sie nicht.
    assert ohne_marke_geschwaerzt >= 100, ohne_marke_geschwaerzt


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


def test_die_sicherung_nimmt_ein_archiv_byte_fuer_byte(tmp_path):
    """Gutachten r1 Fund 1: Die Sicherung schickte ein Archiv in logs/ - und seit ".log."
    eine x.log.zip ueberall - zeilenweise durch die Schwaerzung. Eine ungepackt
    gespeicherte .zip mit einer Zeile, die wie ein Code aussieht, wurde kuerzer und liess
    sich nach dem Wiederherstellen nicht mehr oeffnen. Jetzt geht ein Archiv Byte fuer
    Byte hinein, wie beim Dateidownload; latest.log daneben bleibt geschwaerzt."""
    import io
    import zipfile

    from app.services.backup_service import _iter_backup_files, _write_zip

    basis = tmp_path / "srv-sicherung"
    (basis / "logs").mkdir(parents=True)
    roh = "".join(KOPF + ein + "\n" for ein, _ in GESCHWAERZT)
    (basis / "logs" / "latest.log").write_text(roh, encoding="utf-8", newline="\n")
    archive = ["logs/alt.zip", "x.log.zip"]
    for name in archive:
        # Ungepackt gespeichert (ZIP_STORED, die Vorgabe von writestr): Die Zeilen stehen
        # lesbar darin - nur so faende eine zeilenweise Schwaerzung dort einen Code.
        with zipfile.ZipFile(basis / name, "w") as gepackt:
            gepackt.writestr("latest.log", roh)
        assert CODES[0].encode("ascii") in (basis / name).read_bytes(), name
    ziel = tmp_path / "sicherung.zip"

    _, geschrieben, uebersprungen = _write_zip(basis, _iter_backup_files(basis, "full"), ziel)

    assert (geschrieben, uebersprungen) == (3, 0)
    with zipfile.ZipFile(ziel) as sicherung:
        for name in archive:
            inhalt = sicherung.read(name)
            assert inhalt == (basis / name).read_bytes(), name
            with zipfile.ZipFile(io.BytesIO(inhalt)) as wieder:
                assert wieder.read("latest.log").decode("utf-8") == roh, name
        neu = sicherung.read("logs/latest.log").decode("utf-8")
    assert neu == "".join(KOPF + aus + "\n" for _, aus in GESCHWAERZT)


@pytest.mark.parametrize("name", ["logs/latest.log.old.gz", "latest.log.1.gz"])
def test_die_sicherung_schwaerzt_ein_gepacktes_umbenanntes_log(tmp_path, name):
    """Gutachten r1 Fund 2, der Weg der Sicherung: Seit sie Archive Byte fuer Byte nimmt,
    haengt an ist_archiv, ob ein gepacktes Log geschwaerzt hineinkommt. Entpackt,
    geschwaerzt und wieder gepackt, wie ein .log.gz."""
    import zipfile

    from app.services.backup_service import _write_zip

    basis = tmp_path / "srv-sicherung-gz"
    datei = basis / name
    datei.parent.mkdir(parents=True)
    roh = "".join(KOPF + ein + "\n" for ein, _ in GESCHWAERZT)
    datei.write_bytes(gzip.compress(roh.encode("utf-8")))
    ziel = tmp_path / "sicherung.zip"

    _, geschrieben, uebersprungen = _write_zip(basis, [datei], ziel)

    assert (geschrieben, uebersprungen) == (1, 0)
    with zipfile.ZipFile(ziel) as sicherung:
        neu = gzip.decompress(sicherung.read(name)).decode("utf-8")
    assert neu == "".join(KOPF + aus + "\n" for _, aus in GESCHWAERZT)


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


# ------------------------------------------------------------------ Archive (Punkt 36)

@pytest.mark.parametrize("pfad, archiv", [
    ("export.zip", True), ("EXPORT.ZIP", True), ("logs/alt.zip", True),
    ("welt.tar", True), ("welt.tar.gz", True), ("welt.tgz", True), ("welt.7z", True),
    ("welt.rar", True), ("alt.gz", True), ("welt.tar.xz", True), ("welt.tar.bz2", True),
    ("welt.tar.zst", True),
    ("export.zip.", True), ("export.zip ", True), ("export.zip:strom", True),
    ("plugins\\Sicherung\\x.zip", True),
    # Die Gegenrichtung: ein gepacktes Log schwaerzt der Dateistrom selbst.
    ("logs/2026-11-28-1.log.gz", False), ("alt.LOG.GZ", False),
    ("server.properties", False), ("plugins/x.jar", False), ("export.zipx", False),
    ("logs/latest.log", False), ("", False),
    # Gutachten r1 Fund 2: auch ein gepacktes Log mit ".log." im Namen (ist_protokolldatei)
    # ist keins - rotiert, umbenannt, von BungeeCord.
    ("latest.log.1.gz", False), ("logs/latest.log.old.gz", False),
    ("proxy.log.0.gz", False), ("LATEST.LOG.BAK.GZ", False), ("latest.log.1.gz.", False),
    # Traegt der Name ohne .gz selbst eine Archivendung, bleibt es ein Archiv - auch mit
    # ".log." davor, auch mit einem Punkt dazwischen, den Windows fallen laesst.
    ("x.log.tar.gz", True), ("logs/x.tar.gz", True), ("x.log.gz.gz", True),
    ("x.log.zip.gz", True), ("x.log.tar..gz", True), ("x.log.zip", True),
    ("logs/x.gz", True),
    # Gutachten m1 Fund 1: Gefragt wird nur die Namensregel, nicht die Ordnerregel - ein
    # gepackter logs-Ordner (tar czf logs.gz logs) ist ein Archiv, wo er auch liegt.
    ("logs.gz", True), ("crash-reports.gz", True), ("logs/logs.gz", True),
    ("LOGS .gz", True), ("Crash-Reports.gz", True), ("crash-reports/logs.gz", True),
])
def test_ist_archiv(pfad, archiv):
    from app.services.log_maske import ist_archiv

    assert ist_archiv(pfad) is archiv


def _archivserver(client, tmp_path, *, rolle="moderator", dateirecht=False):
    """Ein Server mit Archiven und Protokollen; angemeldet ist ein Nutzer, der ihn
    sehen darf - mit oder ohne das Recht, Dateien zu bearbeiten."""
    import zipfile

    from app.core.security import hash_password
    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.models.server_permission import ServerPermission
    from app.models.user import User

    basis = tmp_path / "srv-archiv"
    (basis / "logs").mkdir(parents=True)
    roh = "".join(KOPF + ein + "\n" for ein, _ in GESCHWAERZT)
    (basis / "logs" / "latest.log").write_text(roh, encoding="utf-8", newline="\n")
    (basis / "logs" / "2026-11-28-1.log.gz").write_bytes(gzip.compress(roh.encode("utf-8")))
    # Ungepackt gespeichert (ZIP_STORED, die Vorgabe von writestr): Der Code steht darin
    # lesbar, also faellt ein zeilenweise geschwaerzter Download am Inhalt auf.
    with zipfile.ZipFile(basis / "logs" / "alt.zip", "w") as archiv:
        archiv.writestr("latest.log", roh)
    (basis / "crash-reports").mkdir()
    with zipfile.ZipFile(basis / "crash-reports" / "x.zip", "w") as archiv:
        archiv.writestr("crash-2026-11-30.txt", roh)
    (basis / "welt.tar.gz").write_bytes(gzip.compress(roh.encode("utf-8")))
    (basis / "welt.7z").write_bytes(b"7z\xbc\xaf\x27\x1c" + roh.encode("utf-8"))
    (basis / "liesmich.txt").write_text("nur Text\n", encoding="utf-8", newline="\n")
    name = f"archiv-{rolle}-{int(dateirecht)}"
    with SessionLocal() as db:
        server = Server(name=name, slug=name, server_type="paper", mc_version="26.3",
                        base_path=str(basis), port=25992, status="stopped",
                        start_mode="command", start_command="java -jar server.jar")
        person = User(username=name, password_hash=hash_password("Egal12345!"),
                      role=rolle, is_active=True)
        db.add_all([server, person])
        db.commit()
        db.add(ServerPermission(user_id=person.id, server_id=server.id, can_view=True,
                                can_edit_files=dateirecht))
        db.commit()
        sid = server.id
    antwort = client.post("/login", data={"username": name, "password": "Egal12345!"},
                          follow_redirects=False)
    assert antwort.status_code == 303
    return sid, basis, roh


@pytest.mark.parametrize("pfad", ["logs/alt.zip", "welt.tar.gz", "welt.7z",
                                  "WELT.7Z", "logs/../welt.tar.gz"])
def test_ein_archiv_gibt_es_nur_mit_dateirecht(client, tmp_path, pfad):
    """Punkt 36: Ein Log in einem Archiv ging roh hinaus, an jeden, der den Server nur
    sehen darf - in ein Archiv sieht die Schwaerzung nicht hinein. Auch die .zip in
    logs/ nicht: Dort lief sie zeilenweise durch den Dateistrom, und im gepackten Inhalt
    steht keine Zeile."""
    sid, _, _ = _archivserver(client, tmp_path)
    antwort = client.get(f"/servers/{sid}/files/download", params={"path": pfad},
                         follow_redirects=False)
    assert antwort.status_code == 303, "das Archiv ging hinaus"
    assert "content-disposition" not in antwort.headers


@pytest.mark.parametrize("pfad", ["logs/alt.zip", "welt.tar.gz", "welt.7z"])
def test_mit_dateirecht_kommt_das_archiv_unveraendert(client, tmp_path, pfad):
    """Die Gegenrichtung: Wer Dateien bearbeiten darf, bekommt das Archiv - Byte fuer
    Byte, wie es auf der Platte liegt."""
    sid, basis, _ = _archivserver(client, tmp_path, dateirecht=True)
    antwort = client.get(f"/servers/{sid}/files/download", params={"path": pfad})
    assert antwort.status_code == 200
    assert antwort.content == (basis / pfad).read_bytes()


@pytest.mark.parametrize("pfad", ["logs/latest.log", "logs/2026-11-28-1.log.gz",
                                  "liesmich.txt"])
def test_ohne_dateirecht_bleibt_der_uebrige_download(client, tmp_path, pfad):
    """Gesperrt ist das ARCHIV, nicht der Download: Protokolle kommen geschwaerzt (auch
    das .log.gz), jede andere Datei wie bisher."""
    sid, basis, _ = _archivserver(client, tmp_path)
    antwort = client.get(f"/servers/{sid}/files/download", params={"path": pfad})
    assert antwort.status_code == 200
    inhalt = antwort.content
    if pfad.endswith(".gz"):
        inhalt = gzip.decompress(inhalt)
    if pfad.startswith("logs/"):
        assert inhalt.decode("utf-8") == "".join(KOPF + aus + "\n" for _, aus in GESCHWAERZT)
    else:
        assert inhalt == (basis / pfad).read_bytes()


# ------------------------------------------- Archive ueber die Logseite (g1 Fund 1)

@pytest.mark.parametrize("schluessel", ["server:alt.zip", "crash:x.zip"])
def test_die_logseite_gibt_ein_archiv_nur_mit_dateirecht(client, tmp_path, schluessel):
    """Gutachten g1 Fund 1: Der Download der Logseite verlangte nur das Leserecht, und
    die Regel aus Punkt 36 stand nur am Dateidownload. logs/ listet jede Datei; eine
    .zip aus crash-reports/ ist nicht gelistet und kam trotzdem ueber den Schluessel."""
    sid, _, _ = _archivserver(client, tmp_path)
    antwort = client.get(f"/servers/{sid}/logs/download", params={"file": schluessel},
                         follow_redirects=False)
    assert antwort.status_code == 303, "das Archiv ging hinaus"
    assert "content-disposition" not in antwort.headers


@pytest.mark.parametrize("schluessel, pfad", [("server:alt.zip", "logs/alt.zip"),
                                              ("crash:x.zip", "crash-reports/x.zip")])
def test_mit_dateirecht_gibt_die_logseite_das_archiv_unveraendert(client, tmp_path,
                                                                   schluessel, pfad):
    """Die Gegenrichtung, Byte fuer Byte wie beim Dateidownload. Die .zip ist ungepackt
    gespeichert: zeilenweise geschwaerzt kaeme sie veraendert und kaputt an."""
    sid, basis, _ = _archivserver(client, tmp_path, dateirecht=True)
    antwort = client.get(f"/servers/{sid}/logs/download", params={"file": schluessel})
    assert antwort.status_code == 200
    assert antwort.content == (basis / pfad).read_bytes()


@pytest.mark.parametrize("schluessel", ["server:latest.log", "server:2026-11-28-1.log.gz"])
def test_ohne_dateirecht_bleibt_der_logdownload(client, tmp_path, schluessel):
    """Gesperrt ist das Archiv, nicht die Logseite: Ein Log bekommt auch ein Moderator
    ohne Dateirecht - geschwaerzt."""
    sid, _, _ = _archivserver(client, tmp_path)
    antwort = client.get(f"/servers/{sid}/logs/download", params={"file": schluessel})
    assert antwort.status_code == 200
    inhalt = antwort.content
    if schluessel.endswith(".gz"):
        inhalt = gzip.decompress(inhalt)
    assert inhalt.decode("utf-8") == "".join(KOPF + aus + "\n" for _, aus in GESCHWAERZT)


def _laufzeit_hier(tmp_path, monkeypatch):
    """Die Logliste legt den Laufzeitordner an - nicht im echten data/logs."""
    from app.services import central_storage_service

    laufzeit = tmp_path / "laufzeitlogs"
    laufzeit.mkdir(exist_ok=True)
    monkeypatch.setattr(central_storage_service, "logs_dir", lambda: laufzeit)


@pytest.mark.parametrize("dateirecht", [False, True])
def test_die_logansicht_fragt_dieselbe_regel(client, tmp_path, monkeypatch, dateirecht):
    """Der zweite Weg durch log_service._resolve_log_file: die Anzeige. Ohne Dateirecht
    die Absage und kein Downloadknopf, mit Dateirecht beides umgekehrt - die Seite gibt
    das Recht DIESES Nutzers mit."""
    from app.services.log_maske import ARCHIV_NUR_MIT_DATEIRECHT

    _laufzeit_hier(tmp_path, monkeypatch)
    sid, _, _ = _archivserver(client, tmp_path, dateirecht=dateirecht)
    seite = client.get(f"/servers/{sid}/logs", params={"file": "server:alt.zip"})
    assert seite.status_code == 200
    assert (ARCHIV_NUR_MIT_DATEIRECHT in seite.text) is not dateirecht
    assert ("Logdatei herunterladen" in seite.text) is dateirecht


@pytest.mark.parametrize("dateirecht", [False, True])
def test_die_ki_vorschau_fragt_dieselbe_regel(client, tmp_path, monkeypatch, dateirecht):
    """Der dritte Weg: der KI-Auszug."""
    from app.services.log_maske import ARCHIV_NUR_MIT_DATEIRECHT

    _laufzeit_hier(tmp_path, monkeypatch)
    sid, _, _ = _archivserver(client, tmp_path, dateirecht=dateirecht)
    antwort = client.get(f"/api/servers/{sid}/logs/ki-vorschau",
                         params={"file": "server:alt.zip"})
    if dateirecht:
        assert antwort.status_code == 200, antwort.text
    else:
        assert antwort.status_code == 400
        assert antwort.json()["detail"] == ARCHIV_NUR_MIT_DATEIRECHT


@pytest.mark.parametrize("dateirecht", [False, True])
def test_das_agentwerkzeug_fragt_dieselbe_regel(client, tmp_path, monkeypatch, dateirecht):
    """Der vierte Weg: das Agent-Werkzeug log_ansehen, mit dem Recht des Nutzers, fuer
    den der Agent arbeitet."""
    from sqlalchemy import select

    from app.db.session import SessionLocal
    from app.models.user import User
    from app.services import ai_agent_service as aas
    from app.services.log_maske import ARCHIV_NUR_MIT_DATEIRECHT

    _laufzeit_hier(tmp_path, monkeypatch)
    sid, _, _ = _archivserver(client, tmp_path, dateirecht=dateirecht)
    with SessionLocal() as db:
        person = db.scalar(select(User).where(
            User.username == f"archiv-moderator-{int(dateirecht)}"))
        ergebnis = aas._fuehre_lesend_aus(db, person, "log_ansehen",
                                          {"server_id": sid, "logdatei": "server:alt.zip"})
    if dateirecht:
        assert "fehler" not in ergebnis, ergebnis
        assert ergebnis.get("ausschnitt")
    else:
        assert ergebnis == {"fehler": ARCHIV_NUR_MIT_DATEIRECHT}


# --------------------------------------- Umbenannte Logs (g1 Fund 4, ".log." im Namen)

@pytest.mark.parametrize("pfad, protokoll", [
    ("latest.log.bak", True), ("server.log.1", True), ("latest.log.old", True),
    ("plugins/X/latest.log.bak", True), ("LATEST.LOG.OLD", True),
    ("latest.log.bak:strom", True), ("latest.log.bak.", True),
    # Wie bisher:
    ("latest.log", True), ("alt.log.gz", True), ("logs/irgendwas.txt", True),
    ("crash-reports/crash.txt", True),
    # Die Gegenrichtung: "log" ohne Punkt davor ist kein Protokoll.
    ("catalog.json", False), ("blog.txt", False), ("changelog.md", False),
    ("plugins/LogBlock/config.yml", False), ("logback.xml", False),
    ("log4j2.xml", False), ("server.properties", False), ("", False),
])
def test_ist_protokolldatei(pfad, protokoll):
    from app.services.log_maske import ist_protokolldatei

    assert ist_protokolldatei(pfad) is protokoll


@pytest.mark.parametrize("name", ["latest.log.bak", "server.log.1"])
def test_ein_umbenanntes_log_geht_geschwaerzt_hinaus(client, tmp_path, monkeypatch, name):
    """Ende zu Ende: Ein umbenanntes Log im Serverordner ging roh ueber den
    Dateidownload hinaus, an jeden mit Leserecht."""
    sid, erwartet = _anmelden_mit_server(client, tmp_path, monkeypatch)
    roh = "".join(KOPF + ein + "\n" for ein, _ in GESCHWAERZT)
    (tmp_path / "srv-seite" / name).write_text(roh, encoding="utf-8", newline="\n")
    antwort = client.get(f"/servers/{sid}/files/download", params={"path": name})
    assert antwort.status_code == 200
    assert antwort.content.decode("utf-8") == erwartet


# ------------------------------- Gepackte umbenannte Logs (Gutachten r1 Fund 2)

@pytest.mark.parametrize("dateirecht", [False, True])
@pytest.mark.parametrize("route, anfrage, pfad", [
    ("files/download", "latest.log.1.gz", "latest.log.1.gz"),
    ("files/download", "logs/latest.log.old.gz", "logs/latest.log.old.gz"),
    ("logs/download", "server:latest.log.old.gz", "logs/latest.log.old.gz"),
])
def test_ein_gepacktes_umbenanntes_log_kommt_geschwaerzt(client, tmp_path, dateirecht,
                                                         route, anfrage, pfad):
    """Gepackt galt latest.log.1.gz als Archiv: Ohne Dateirecht gab es die Datei gar
    nicht, mit Dateirecht kam sie ueber Dateidownload und Logseite ROH heraus, mit Code.
    Logansicht und Sicherung schwaerzten dieselbe Datei. Jetzt kommt sie auf jedem Weg
    und fuer beide geschwaerzt, wie ein .log.gz."""
    sid, basis, roh = _archivserver(client, tmp_path, dateirecht=dateirecht)
    (basis / pfad).write_bytes(gzip.compress(roh.encode("utf-8")))
    schluessel = "path" if route == "files/download" else "file"
    antwort = client.get(f"/servers/{sid}/{route}", params={schluessel: anfrage},
                         follow_redirects=False)
    assert antwort.status_code == 200, "die Datei ging nicht hinaus"
    assert (gzip.decompress(antwort.content).decode("utf-8")
            == "".join(KOPF + aus + "\n" for _, aus in GESCHWAERZT))


def test_die_logansicht_zeigt_ein_gepacktes_umbenanntes_log(client, tmp_path, monkeypatch):
    """Der Weg, der schon schwaerzte, bleibt offen - jetzt auch ohne Dateirecht."""
    _laufzeit_hier(tmp_path, monkeypatch)
    sid, basis, roh = _archivserver(client, tmp_path)
    (basis / "logs" / "latest.log.old.gz").write_bytes(gzip.compress(roh.encode("utf-8")))
    seite = client.get(f"/servers/{sid}/logs", params={"file": "server:latest.log.old.gz"})
    assert seite.status_code == 200
    _kein_code(seite.text)
    assert "Anna issued server command: /gutschein ****" in seite.text


# ------------------------------- Gepackter logs-Ordner (Gutachten m1 Fund 1)

def _gepackter_logordner(roh: str) -> bytes:
    """Wie ``tar czf logs.gz logs``: latest.log und ein .log.gz in einem gepackten tar.
    Das tar traegt latest.log ungepackt, der Code steht darin also lesbar - zeilenweise
    geschwaerzt kaeme die Datei veraendert an, und das .log.gz darin saehe niemand."""
    import tarfile

    puffer = io.BytesIO()
    text = roh.encode("utf-8")
    with tarfile.open(fileobj=puffer, mode="w:gz") as tar:
        for name, daten in (("logs/latest.log", text),
                            ("logs/2026-11-28-1.log.gz", gzip.compress(text))):
            eintrag = tarfile.TarInfo(name)
            eintrag.size = len(daten)
            tar.addfile(eintrag, io.BytesIO(daten))
    return puffer.getvalue()


@pytest.mark.parametrize("dateirecht", [False, True])
@pytest.mark.parametrize("route, anfrage, pfad", [
    ("files/download", "logs.gz", "logs.gz"),
    ("files/download", "crash-reports.gz", "crash-reports.gz"),
    ("files/download", "logs/logs.gz", "logs/logs.gz"),
    ("logs/download", "server:logs.gz", "logs/logs.gz"),
])
def test_ein_gepackter_logordner_ist_ein_archiv(client, tmp_path, dateirecht, route,
                                                anfrage, pfad):
    """ist_archiv fragte ist_protokolldatei mit dem blossen Namen ohne ".gz", und dort
    ist das erste Pfadstueck der Ordner: logs.gz galt als gepacktes Protokoll. Ohne
    Dateirecht ging es im Serverordner roh per FileResponse hinaus, mit jedem Log darin;
    in logs/ kam es zeilenweise "geschwaerzt" - fuer jeden, und mit Dateirecht kaputt.
    Jetzt ist es ein Archiv: ohne Dateirecht abgelehnt, mit Byte fuer Byte."""
    sid, basis, roh = _archivserver(client, tmp_path, dateirecht=dateirecht)
    (basis / pfad).write_bytes(_gepackter_logordner(roh))
    schluessel = "path" if route == "files/download" else "file"
    antwort = client.get(f"/servers/{sid}/{route}", params={schluessel: anfrage},
                         follow_redirects=False)
    if dateirecht:
        assert antwort.status_code == 200, "das Archiv ging nicht hinaus"
        assert antwort.content == (basis / pfad).read_bytes()
    else:
        assert antwort.status_code == 303, "der gepackte logs-Ordner ging hinaus"
        assert "content-disposition" not in antwort.headers


def test_die_sicherung_nimmt_einen_gepackten_logordner_byte_fuer_byte(tmp_path):
    """Der Weg der Sicherung: logs/logs.gz lief als gepacktes Protokoll durch die
    zeilenweise Schwaerzung - das tar darin verlor mit jeder kuerzeren Zeile seine
    Groessenangaben. Als Archiv geht es Byte fuer Byte hinein, wie jedes andere."""
    import tarfile
    import zipfile

    from app.services.backup_service import _write_zip

    basis = tmp_path / "srv-sicherung-tar"
    datei = basis / "logs" / "logs.gz"
    datei.parent.mkdir(parents=True)
    roh = "".join(KOPF + ein + "\n" for ein, _ in GESCHWAERZT)
    datei.write_bytes(_gepackter_logordner(roh))
    ziel = tmp_path / "sicherung.zip"

    _, geschrieben, uebersprungen = _write_zip(basis, [datei], ziel)

    assert (geschrieben, uebersprungen) == (1, 0)
    with zipfile.ZipFile(ziel) as sicherung:
        inhalt = sicherung.read("logs/logs.gz")
    assert inhalt == datei.read_bytes()
    with tarfile.open(fileobj=io.BytesIO(inhalt), mode="r:gz") as tar:
        assert tar.extractfile("logs/latest.log").read().decode("utf-8") == roh


def _sicherung(sid, tmp_path):
    from app.db.session import SessionLocal
    from app.models.backup import Backup

    datei = tmp_path / "sicherung-archiv.zip"
    datei.write_bytes(b"PK\x05\x06" + b"\x00" * 18)
    with SessionLocal() as db:
        eintrag = Backup(server_id=sid, backup_name="sicherung-archiv",
                         backup_type="manual", storage_path=str(datei), status="ok")
        db.add(eintrag)
        db.commit()
        return eintrag.id, datei


def test_eine_sicherung_gibt_es_nur_mit_dateirecht(client, tmp_path):
    """Punkt 36: Eine Vollsicherung traegt jede Datei des Serverordners, auch ein Archiv
    mit einem ungeschwaerzten Log darin. Herunterladen durfte sie, wer den Server nur
    sieht. Die Seite zeigt den Knopf dann auch nicht."""
    sid, _, _ = _archivserver(client, tmp_path)
    nummer, _ = _sicherung(sid, tmp_path)

    antwort = client.get(f"/servers/{sid}/backups/{nummer}/download", follow_redirects=False)
    assert antwort.status_code == 303, "die Sicherung ging hinaus"
    assert "content-disposition" not in antwort.headers
    seite = client.get(f"/servers/{sid}/backups")
    assert seite.status_code == 200
    assert "sicherung-archiv" in seite.text
    assert f"/backups/{nummer}/download" not in seite.text


def test_mit_dateirecht_kommt_die_sicherung(client, tmp_path):
    sid, _, _ = _archivserver(client, tmp_path, dateirecht=True)
    nummer, datei = _sicherung(sid, tmp_path)

    antwort = client.get(f"/servers/{sid}/backups/{nummer}/download")
    assert antwort.status_code == 200
    assert antwort.content == datei.read_bytes()
    seite = client.get(f"/servers/{sid}/backups")
    assert f"/backups/{nummer}/download" in seite.text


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
    from app.services.ai_privacy_service import saeubere, uebersetze_zurueck

    text = "\n".join(KOPF + ein for ein, _ in BEISPIELE)
    sauber, bericht = saeubere(text, namen_ersetzen=namen_ersetzen)
    # "UUID of player Anna" macht Anna zu einem Spieler; die Zuordnung kommt zurueck,
    # damit die Antwort lesbar wird - hier, damit der Vergleich den Code prueft.
    assert bool(bericht["namen"]) == namen_ersetzen
    sauber = uebersetze_zurueck(sauber, bericht["namen"])
    assert sauber == "\n".join(KOPF + aus for _, aus in BEISPIELE)
    assert bericht["geheimnisse"] == len(GESCHWAERZT)


FOLGEZEILE = "[12:00:02 WARN]: java.lang.IllegalStateException: Folgezeile"


@pytest.mark.parametrize("namen_ersetzen", [False, True])
@pytest.mark.parametrize("daten", [
    {"ausschnitt": KOPF + "Anna issued server command: /gutschein ****\n" + FOLGEZEILE},
    {"zeilen": [KOPF + "Anna issued server command: /gutschein ****", FOLGEZEILE],
     "quelle": "server:latest.log"},
    # Seit Regel 3 schwaerzt auch die Folgezeile einen Codeblock - die Grenze zwischen
    # den Zeilen zeigt jetzt die UUID: Regel 3 laesst sie ganz, Regel 2 (im Blob hinter
    # der /msg-Marke) nicht.
    {"inhalt": KOPF + "Anna issued server command: /msg Bob hallo\n" + FOLGEZEILE
     + " 2345abcd-6789-abcd-ef23-456789abcdef"},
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

    # Mit namen_ersetzen sind Thormak02 und Anna Spieler: Beide stehen in GESCHWAERZT im
    # Chatkopf hinter "[Not Secure]" (Gutachten r3 Fund 4), Thormak02 zuerst. Die
    # Platzhalter sind ausgeschrieben und nicht aus der Saeuberung geholt. "Anna" steht
    # in den Ausgaben nur als ganzes Wort - kaeme ein "Annabel" dazu, wuerde die Probe
    # rot und nicht still gruen.
    def _erwartet(aus: str) -> str:
        if namen_ersetzen:
            aus = aus.replace("Thormak02", "Spieler1").replace("Anna", "Spieler2")
        return KOPF + aus

    assert sauber["zeilen"] == [_erwartet(aus) for _, aus in GESCHWAERZT] + [FOLGEZEILE]
    assert sauber["inhalt"] == "\n".join(_erwartet(aus) for _, aus in GESCHWAERZT)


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


@pytest.mark.parametrize("zeile, spieler", [
    # Gutachten r3 Fund 4: So schreibt Paper eine unsignierte Chatzeile. Steht ein Name
    # im Auszug nur in solchen Zeilen, ging er unersetzt an die KI.
    (KOPF + "[Not Secure] <Brocken> hallo", True),
    (KOPF + "<Brocken> hallo", True),
    # Die Gegenrichtung: Das Muster bleibt an die Form der Zeile gebunden. Eine spitze
    # Klammer mitten im Satz oder hinter einer anderen Marke ist kein Chatkopf - "say
    # <Brocken> hallo" schreibt "[Server] <Brocken> hallo".
    (KOPF + "hallo <Brocken>", False),
    (KOPF + "[Server] <Brocken> hallo", False),
])
def test_der_chatkopf_macht_den_spieler_kenntlich(zeile, spieler):
    from app.services.ai_privacy_service import saeubere

    sauber, bericht = saeubere(zeile, namen_ersetzen=True)
    if spieler:
        assert bericht["namen"] == {"Spieler1": "Brocken"}
        assert sauber == zeile.replace("<Brocken>", "<Spieler1>")
    else:
        assert bericht["namen"] == {}
        assert sauber == zeile


@pytest.mark.parametrize("daten", [
    {"inhalt": "[12:00:00 INFO]: Zeile mit \"Zitat\"\n" * 900, "gekürzt": False},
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
    assert "(gekürzt)" in text or len(gelesen["dateien"]) < len(daten["dateien"])
