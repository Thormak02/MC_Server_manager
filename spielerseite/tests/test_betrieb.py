"""Der Betrieb der Spielerseite: Datenbankskript, Startskript, Aufgabe, Update, Caddy.

Plan 12b.6, "Adresse und Betrieb", "Datenbank", "Karte". Zwei Arten Probe:

- AM QUELLTEXT: Die Kommandozeile des Starters gegen die Stoppmuster des Managers (sie darf
  keines treffen, die des Managers jedes), die Leseliste aus derselben Datei wie
  ``lesrechte.py``, die Pfade aller Skripte gegen die Einstellungen der Seite, Caddy gegen
  den Port des Starters.
- AM VERHALTEN, ohne Datenbank: ``spielerseite/skripte/rechte_bausteine.ps1`` wird in eine
  Windows PowerShell geladen und mit Probewerten gerufen. So sieht die Probe genau die
  Saetze, die ``datenbank_einrichten.ps1`` an MariaDB schickt, und haelt die Pruefung der
  Rechte gegen einen gruenen und gegen rote Befunde. Die Datei enthaelt nur Funktionen; das
  Laden tut nichts, und auch das prueft die Probe (``test_bausteine_tun_beim_laden_nichts``).

Keine dieser Proben fuehrt ein Betriebsskript aus, spricht MariaDB an oder legt eine Aufgabe an.
"""
from __future__ import annotations

import json
import os
import re
import shutil
import subprocess
from pathlib import Path
from urllib.parse import urlsplit

import pytest

from spielerseite import eigene_tabellen, lesrechte
from spielerseite.einstellungen import Einstellungen
from spielerseite.seiten.allgemein import KARTE_NICHT_ERREICHBAR
from spielerseite.tests.hilfen import _ARGUMENTE_NAME, STARTER_ERLAUBT, starter_argumente
from spielerseite.zugang import lies_properties, zugang_aus

WURZEL = Path(__file__).resolve().parents[2]
SKRIPTE = WURZEL / "spielerseite" / "skripte"
EINRICHTEN = SKRIPTE / "datenbank_einrichten.ps1"
BAUSTEINE = SKRIPTE / "rechte_bausteine.ps1"
STARTER = WURZEL / "scripts" / "spielerseite_starten.ps1"
STEUERUNG = WURZEL / "scripts" / "spielerseite_neustarten.ps1"
INSTALLATION = WURZEL / "scripts" / "install_spielerseite_task.ps1"
UPDATE = WURZEL / "scripts" / "deploy_from_github.ps1"
BEREITSTELLEN = WURZEL / "scripts" / "spielerseite_bereitstellen.ps1"
MANAGER_START = WURZEL / "scripts" / "run_prod.ps1"
CADDY = WURZEL / "deploy" / "Caddyfile"
DOKU = WURZEL / "docs" / "reverse_proxy_setup.md"
HINWEIS = WURZEL / "deploy" / "bluemap" / "freimarken-hinweis.js"
IMPRESSUM = "/impressum"

NEUE_PS1 = [BAUSTEINE, EINRICHTEN, STARTER, STEUERUNG, INSTALLATION, BEREITSTELLEN]
GEAENDERTE_PS1 = [UPDATE]

# Jeder Weg, der Prozesse des Managers an der Kommandozeile erkennt und beendet (oder fuer
# laufend haelt), mit der Zahl seiner Pruefbloecke. Eine eigene Liste hier, nicht aus den
# Dateien gesammelt - sonst faende die Probe einen neuen Weg nie (siehe Gegenprobe unten).
MANAGER_STOPPWEGE = {
    "scripts/restart_startup_task.ps1": 1,
    "scripts/Manager stoppen.bat": 2,
    "scripts/Manager starten.bat": 1,
}
SEITEN_STOPPWEGE = {"scripts/spielerseite_neustarten.ps1": 1}
# Der Manager beendet ausserdem Prozesse, deren Arbeitsordner oder Kommandozeile im Ordner
# eines Spielservers liegt (process_service.terminate_processes_for_server_path). Die Seite
# laeuft aus dem Repo-Ordner, ihr venv liegt dort - nie in managed_servers (Probe unten).
PFAD_STOPPWEGE = {"app/services/process_service.py"}

# So heisst der Repo-Ordner auf dem Server-PC (Vorgabe in scripts/setup_nas_sync.ps1).
SERVER_WURZEL = "C:" + chr(92) + "mc_server_manager" + chr(92) + "mc_server_manager"

KENNWORT = "Probe-Kennwort-ohne-Wert-0001"
LAN = "10.1.2.%"
SPIEL = ("freimarken", "freimarken_test")
EIGEN = ("spielerseite", "spielerseite_test")
HASH = "*0123456789ABCDEF0123456789ABCDEF01234567"
BT = chr(96)
BS = chr(92)

_BLOCK = re.compile(r"Where-Object\s*\{(?P<rumpf>[^{}]*)\}")
_MUSTER = re.compile(r"\$_\.CommandLine\s+-match\s+'(?P<muster>[^']*)'")


def _text(pfad: Path) -> str:
    return pfad.read_text(encoding="utf-8")


def _bloecke(text: str) -> list[list[str]]:
    """Die Muster je Where-Object-Block, der die Kommandozeile prueft."""
    bloecke = []
    for treffer in _BLOCK.finditer(text):
        rumpf = treffer.group("rumpf")
        muster = _MUSTER.findall(rumpf)
        if not muster:
            continue
        # Zwischen den Mustern darf nur -and stehen; sonst hiesse ein Treffer etwas anderes
        # als "alle Muster passen", und die Probe unten rechnete falsch.
        rest = _MUSTER.sub("", rumpf)
        assert re.fullmatch(r"\s*(-and\s*)*", rest), "unerwartete Verknuepfung: " + rumpf
        bloecke.append(muster)
    return bloecke


def _trifft(block: list[str], kommandozeile: str) -> bool:
    # PowerShells -match unterscheidet Gross und Klein nicht.
    return all(re.search(m, kommandozeile, re.IGNORECASE) for m in block)


def _bloecke_aus(wege: dict[str, int]) -> list[list[str]]:
    alle = []
    for name, zahl in wege.items():
        bloecke = _bloecke(_text(WURZEL / name))
        assert len(bloecke) == zahl, (name, len(bloecke), "Pruefbloecke statt", zahl)
        alle.extend(bloecke)
    return alle


def _wert(text: str, muster: str) -> str:
    treffer = re.findall(muster, text, re.MULTILINE)
    assert len(treffer) == 1, ("erwartet genau einen Treffer", muster, treffer)
    return treffer[0]


def _starter_argumente() -> list[str]:
    """Die Argumente von uvicorn, gelesen von ``hilfen.starter_argumente`` - demselben Leser,
    den test_sicherheit nimmt. Er meldet jeden Eintrag im Block, den die Probe nicht so sieht,
    wie PowerShell ihn einsetzt, einen mit Leerraum (Start-Process teilte ihn, Fund
    R5G-betrieb-1), und jede Nennung der Variablen ausser den drei erlaubten
    (Fund R4-dp-8: ein ``+=`` hinter dem Block hoebe sonst --log-level error auf)."""
    text = _text(STARTER)
    argumente, befunde = starter_argumente(text)
    assert befunde == []
    port = _wert(text, r"^\s*\[int\]\$Port = (\d+),?\s*$")
    return [a.replace("$Port", port) for a in argumente]


def _starter_python(wurzel: str) -> str:
    relativ = _wert(_text(STARTER), r'^\$venvPython\s*=\s*Join-Path \$repoRoot "([^"]+)"\s*$')
    return wurzel + BS + relativ


def _kommandozeilen_der_seite() -> list[str]:
    argumente = " ".join(_starter_argumente())
    zeilen = []
    for wurzel in (str(WURZEL), SERVER_WURZEL):
        python = _starter_python(wurzel)
        zeilen.append('"' + python + '" ' + argumente)
        zeilen.append(python + " " + argumente)
    # Das venv startet das eigentliche Python als Kindprozess mit denselben Argumenten.
    zeilen.append('"C:' + BS + "Program Files" + BS + "Python312" + BS + 'python.exe" ' + argumente)
    return zeilen


def _kommandozeilen_des_managers() -> list[str]:
    text = _text(MANAGER_START)
    rest = _wert(text, r"^& \$venvPython (-m uvicorn [^\n]*)$")
    host = _wert(text, r'^\s*\[string\]\$ListenHost = "([^"]+)",?\s*$')
    port = _wert(text, r"^\s*\[int\]\$Port = (\d+),?\s*$")
    rest = rest.replace("$ListenHost", host).replace("$Port", port)
    relativ = _wert(text, r'^\$venvPython = Join-Path \$repoRoot "([^"]+)"\s*$')
    return ['"' + w + BS + relativ + '" ' + rest for w in (str(WURZEL), SERVER_WURZEL)]


# --- Kommandozeile gegen die Stoppwege ----------------------------------------------------

def test_jeder_stoppweg_ist_bekannt():
    """Ein neuer Weg, der Prozesse an der Kommandozeile beendet, muss hier auftauchen."""
    gefunden = {}
    pfad_wege = set()
    for ordner, endungen in ((WURZEL / "scripts", {".ps1", ".bat", ".cmd", ".py"}),
                             (WURZEL / "app", {".py"})):
        for pfad in sorted(ordner.rglob("*")):
            if pfad.suffix.lower() not in endungen or "__pycache__" in pfad.parts:
                continue
            text = pfad.read_text(encoding="utf-8", errors="replace")
            name = pfad.relative_to(WURZEL).as_posix()
            if re.search(r"CommandLine\s+-match", text):
                gefunden[name] = len(_bloecke(text))
            if re.search(r"process_iter\(\[[^\]]*cmdline", text):
                pfad_wege.add(name)
    assert gefunden == {**MANAGER_STOPPWEGE, **SEITEN_STOPPWEGE}
    assert pfad_wege == PFAD_STOPPWEGE


def test_gegenprobe_der_blocksuche():
    """Die Blocksuche sieht beide Gestalten - mehrzeilig in .ps1, einzeilig in .bat."""
    mehrzeilig = ("Get-CimInstance Win32_Process |\n    Where-Object { $_.CommandLine -match 'a'"
                  " -and $_.CommandLine -match 'b\\.c' } |\n    ForEach-Object { 1 }")
    einzeilig = 'powershell -Command "$p = @(x | Where-Object { $_.CommandLine -match \'q\' }); y"'
    assert _bloecke(mehrzeilig) == [["a", "b\\.c"]]
    assert _bloecke(einzeilig) == [["q"]]
    assert _bloecke("Where-Object { $_.Name -eq 'x' }") == []
    with pytest.raises(AssertionError):
        _bloecke("Where-Object { $_.CommandLine -match 'a' -or $_.CommandLine -match 'b' }")


def test_kommandozeile_der_seite_trifft_kein_muster_des_managers():
    bloecke = _bloecke_aus(MANAGER_STOPPWEGE)
    for zeile in _kommandozeilen_der_seite():
        assert "app.main" not in zeile.lower()
        for block in bloecke:
            assert not _trifft(block, zeile), (block, zeile)


def test_kommandozeile_des_managers_trifft_jedes_muster_des_managers():
    """Gegenrichtung: Sonst bewiese die Probe oben nur, dass die Muster nichts treffen."""
    bloecke = _bloecke_aus(MANAGER_STOPPWEGE)
    for zeile in _kommandozeilen_des_managers():
        assert "app.main:app" in zeile
        for block in bloecke:
            assert _trifft(block, zeile), (block, zeile)


def test_stoppweg_der_seite_trifft_nur_die_seite():
    bloecke = _bloecke_aus(SEITEN_STOPPWEGE)
    for zeile in _kommandozeilen_der_seite():
        assert all(_trifft(b, zeile) for b in bloecke), zeile
    for zeile in _kommandozeilen_des_managers():
        assert not any(_trifft(b, zeile) for b in bloecke), zeile


# Wo der Code des Starters das Wort uvicorn nennt: eine geschlossene Welt (Funde R6G-betrieb-2,
# R7G-betrieb-1, R8G-betrieb-1). Sie kennt keine Gestalt eines Starts - Konsolenskript,
# Untermodul, -c und jeder Schalter sind gleich -, nur die Zeilen, die das Wort nennen duerfen.
# - Code ist jede Zeile, die nach fuehrenden Leerzeichen und Tabulatoren nicht mit # beginnt.
#   Zeilen enden an CR, LF und CRLF: Gemessen unter Windows PowerShell 5.1 beenden nur sie
#   einen Zeilenkommentar, VT, FF, FS, NEL, LS und PS nicht. Ein Kommentar hinter Code auf
#   derselben Zeile wird mitgelesen - das irrt zur roten Seite.
# - Gezaehlt wird, Gross/Klein egal, ohne Backticks und ohne Anfuehrungszeichen, also ' und "
#   und die typografischen U+2018 bis U+201E (_ANFUEHRUNG). Gemessen unter Windows
#   PowerShell 5.1: uv`icorn, uv''icorn, uv'i'corn, uv"i"corn und uv""icorn sind uvicorn und
#   starten das Modul, mit den typografischen ebenso, sobald PowerShell die Datei als Unicode
#   liest (etwa mit BOM); U+201F, U+2032 und U+FF02 sind keine. Innerhalb einer Zeichenkette
#   irrt das zur roten Seite. Ebenso ohne den Namen der Argumentvariablen in der Gestalt, die
#   der Helfer zaehlt (hilfen.starter_argumente haelt ihn, hier kein zweites Mal). Der Name
#   wird darum vor den Anfuehrungszeichen abgezogen: Ein Anfuehrungszeichen am Wortanfang
#   trennt das Wort (gemessen: "uvicorn"Argumente sind zwei Argumente, uvicorn und Argumente).
# - Erlaubt sind nur die Zeilen aus _UVICORN_ERLAUBT, je als ganzer Zeilentext und jede genau
#   einmal. Jede andere Codezeile mit uvicorn ist ein Befund mit Nummer und Text, ebenso eine
#   erlaubte Zeile, die fehlt oder doppelt steht.
# - Der Starter hat keinen Blockkommentar, und das verlangt die Probe: Sonst stuende Code
#   hinter einem #> am Zeilenanfang in einer Zeile, die als Kommentar gilt (gemessen: er
#   laeuft, auch wenn das <# dicht hinter Code steht, etwa hinter einem Semikolon oder einer
#   Klammer, und in einem Ausdruck dicht hinter einer Zahl, einem Variablennamen oder $true;
#   ebenso mit einem Buchstaben gleich hinter dem <#, beide Buchstaben gross oder klein in
#   jeder Mischung). Ein <# ist darum in jeder Zeile ein
#   Befund, wo es auch steht - auch in einem Zeilenkommentar, einer Zeichenkette oder dicht
#   hinter einem Wort in einem Argument, wo es kein Kommentar ist (gemessen an Write-Output)
#   - das irrt zur roten Seite.
# Nicht sieht die Welt, dass eine Zeile, die mit # beginnt, in einer mehrzeiligen Zeichenkette
# Inhalt ist (gemessen am Here-String), etwa Code fuer python -c.
_UVICORN = re.compile("uvicorn", re.IGNORECASE)
_ANFUEHRUNG = re.compile("['" + chr(34) + chr(0x2018) + "-" + chr(0x201E) + "]")
_UVICORN_ERLAUBT = {
    "Ausgabeprotokoll": '$ausLog          = Join-Path $protokollOrdner "uvicorn.out.log"',
    "Fehlerprotokoll": '$fehlerLog       = Join-Path $protokollOrdner "uvicorn.err.log"',
    "Argumentblock": '"-m", "uvicorn", "spielerseite.main:app",',
    "Endzeile": 'Schreibe-Start "uvicorn endete mit Code $($prozess.ExitCode); '
                'neuer Start in 10 Sekunden."',
    "Startfehler": 'Schreibe-Start "uvicorn liess sich nicht starten: '
                   '$($_.Exception.Message); neuer Versuch in 10 Sekunden."',
}


def _befunde_uvicorn(text: str) -> list[str]:
    """Jede Zeile von ``text`` (dem Starter), die gegen die geschlossene Welt der Nennungen
    von uvicorn verstoesst (Kommentar oben), und jede erlaubte Zeile, die nicht genau
    einmal steht - leer, wenn alles passt."""
    befunde = []
    gefunden = {name: 0 for name in _UVICORN_ERLAUBT}
    for nummer, zeile in enumerate(re.split(r"\r\n|\r|\n", text), 1):
        rein = zeile.strip(" \t")
        if "<#" in zeile:
            befunde.append(f"Zeile {nummer} oeffnet einen Blockkommentar: {rein}")
        if rein.startswith("#"):
            continue
        ohne = _ARGUMENTE_NAME.sub("", zeile.replace(BT, ""))
        if not _UVICORN.search(_ANFUEHRUNG.sub("", ohne)):
            continue
        erlaubt = [name for name, erlaubte in _UVICORN_ERLAUBT.items() if rein == erlaubte]
        if erlaubt:
            gefunden[erlaubt[0]] += 1
        else:
            befunde.append(f"Zeile {nummer} nennt uvicorn: {rein}")
    for name, zahl in gefunden.items():
        if zahl != 1:
            befunde.append(f"{name}: {zahl}-mal statt genau einmal")
    return befunde


def test_starter_traegt_jede_pflichtangabe():
    argumente = _starter_argumente()
    assert argumente[:3] == ["-m", "uvicorn", "spielerseite.main:app"]
    namen = ("--host", "--port", "--forwarded-allow-ips", "--http", "--log-level")
    paare = {argumente[i]: argumente[i + 1] for i in range(3, len(argumente) - 1)
             if argumente[i] in namen}
    # Fund N-betrieb-2: Auf INFO schreibt uvicorn je WebSocket-Versuch Adresse und Pfad nach
    # stderr (uvicorn.err.log), auch ohne Zugriffsprotokoll. Fund R3-betrieb-1: Auf WARNING
    # je Anfrage, die sein Parser abweist (unbekannte Methode, CONNECT, rohe Bytes im Ziel),
    # eine Zeile - Caddy reicht sie weiter, und die Datei hat bis zum naechsten Start keine
    # Grenze. Darum ERROR. Fund R4-betrieb-4: Die Zusage dazu gilt fuer httptools; mit h11
    # schreibt ein POST mit kaputtem chunked-Koerper je Anfrage eine Zeile. Darum der Parser
    # fest, nicht "auto" (das nimmt h11, wenn httptools fehlt).
    assert paare == {"--host": "127.0.0.1", "--port": "8001", "--forwarded-allow-ips": "127.0.0.1",
                     "--http": "httptools", "--log-level": "error"}
    assert all(argumente.count(n) == 1 for n in namen)
    assert "--proxy-headers" in argumente
    assert "--no-access-log" in argumente
    # Eine eigene Protokolleinstellung hoebe --log-level und --no-access-log wieder auf.
    assert not any("log-config" in a for a in argumente)
    # EIN Prozess: Den Schluessel der Nummernzeichen (Laufzeit.schluessel) zieht jeder Lauf
    # selbst; mit mehreren Arbeitern gaelte eine Uebersicht nur in dem, der sie zeigte.
    assert not any("reload" in a or "workers" in a for a in argumente)
    text = _text(STARTER)
    # Gelesen ist nicht gewirkt: Dass der Block an den Prozess geht, haelt der Helfer - die
    # Zeile mit Start-Process bis zur Variablen hinter -ArgumentList (STARTER_ERLAUBT). Dass
    # genau ein Start-Process im Starter steht, haelt die start.log-Tafel in test_datenschutz
    # (jeder Befehl dieses Namens, Gross/Klein egal, auch mit Modulnamen davor) - hier kein
    # zweites Mal. Diese Probe haelt, dass genau diese Zeile im Repo-Ordner startet und wo im
    # Code des Starters das Wort uvicorn steht (_befunde_uvicorn: eine geschlossene Welt ohne
    # den Namen der Argumentvariablen, den der Helfer haelt). Was erst beim Lauf entsteht oder
    # aufgeloest wird oder in einer anderen Datei steht, zaehlt keine Probe als Start-Process
    # und sieht keine als Start von uvicorn - etwa ein zusammengesetzter Name, ein Wert aus
    # einer anderen Variablen, ein Alias, Get-Command, eine Zeichenkette fuer
    # Invoke-Expression, eine Kind-PowerShell, ein Python-Modul, das uvicorn selbst startet.
    # Ein solcher Start von uvicorn bleibt aber nur unsichtbar, wenn keine Codezeile ausser den
    # erlaubten das Wort uvicorn nennt (eine Zeile, die mit # beginnt, ist keine) und keine
    # Zeile ausser den drei des Helfers die Variable.
    [start] = [z for z in re.split(r"\r\n|\r|\n", text)
               if re.fullmatch(STARTER_ERLAUBT["Start-Process"], z)]
    assert "-WorkingDirectory $repoRoot " in start
    assert _befunde_uvicorn(text) == []


def test_selbstpruefung_des_starters_nimmt_das_muster_des_managers():
    muster = _wert(_text(STARTER), r"^if \(\$kommandozeile -match '([^']+)'\) \{$")
    alle = {m for block in _bloecke_aus(MANAGER_STOPPWEGE) for m in block}
    assert muster in alle
    # Dass die Selbstpruefung mit derselben Zeile rechnet, die gestartet wird, haelt der
    # Helfer (STARTER_ERLAUBT, Kommandozeile) - hier kein zweites Mal.


@pytest.mark.parametrize("alt, neu", [
    pytest.param('    "--http", "httptools",' + chr(10), "", id="ohne_parser"),
    pytest.param('"--http", "httptools"', '"--http", "h11"', id="h11"),
    pytest.param('"--http", "httptools"', '"--http", "auto"', id="auto"),
    pytest.param('"--http", "httptools"', '"--http", "httptools", "--http", "h11"',
                 id="h11_dahinter"),
])
def test_pflichtangabe_verlangt_den_parser(tmp_path, alt, neu):
    """Gegenprobe zu Fund R4-betrieb-4: ohne Parser, mit h11 oder auto wird die Probe der
    Pflichtangaben rot - an ihrer Zeile ``paare``, nicht an einer anderen."""
    echt = _text(STARTER)
    assert echt.count(alt) == 1, alt
    assert "assert paare ==" in _pflichtangabe_rot_an(tmp_path, echt.replace(alt, neu))


def _pflichtangabe_rot_an(tmp_path: Path, text: str) -> str:
    """Die Anweisung, an der ``test_starter_traegt_jede_pflichtangabe`` mit ``text`` als
    Starter rot wird."""
    kopie = tmp_path / "spielerseite_starten.ps1"
    kopie.write_text(text, encoding="utf-8", newline=chr(10))
    vorher = globals()["STARTER"]
    globals()["STARTER"] = kopie
    try:
        with pytest.raises(AssertionError) as fehler:
            test_starter_traegt_jede_pflichtangabe()
    finally:
        globals()["STARTER"] = vorher
    return str(fehler.traceback[-1].statement)


def test_pflichtangabe_verlangt_den_repo_ordner(tmp_path):
    """Gegenprobe: Startet der Aufruf woanders, wird die Probe an dieser Zeile rot."""
    echt = _text(STARTER)
    alt = "-WorkingDirectory $repoRoot "
    assert echt.count(alt) == 1
    verdorben = echt.replace(alt, "-WorkingDirectory $env:TEMP ")
    assert 'assert "-WorkingDirectory $repoRoot " in start' \
        in _pflichtangabe_rot_an(tmp_path, verdorben)


_EINE = ["Zeile {n0} nennt uvicorn: {z0}"]
_KONSOLENSKRIPT = ('$venvUvicorn = Join-Path $repoRoot ".venv-spielerseite' + BS + "Scripts" + BS
                   + 'uvicorn.exe"')
_KONSOLENSKRIPT_START = "& $venvUvicorn spielerseite.main:app --host 0.0.0.0"
_EINFACH = "& $venvPython -m 'uvicorn' spielerseite.main:app --host 0.0.0.0 --port 8002"
_PYTHON_C = ('& $venvPython -c "import uvicorn; '
             + "uvicorn.run('spielerseite.main:app', host='0.0.0.0')" + '"')
_ZWEITER_BLOCK = chr(10).join(["$b = @(", '    "-m", "uvicorn", "spielerseite.main:app",',
                               '    "--host", "0.0.0.0"', ")", "& $venvPython @b"])
# Jedes der sieben typografischen Anfuehrungszeichen, als leere Paare mitten im Wort (gemessen:
# uvicorn). Die Paare durch Buchstaben getrennt: Zwei derselben Art (einfach oder doppelt)
# hintereinander sind in einer Zeichenkette ein maskiertes - alle Paare ohne Buchstaben
# dazwischen ergaben kein uvicorn (gemessen).
_TYPOGRAFISCH = ("uv" + chr(0x2018) + chr(0x2019) + "i" + chr(0x201A) + chr(0x201B) + "c"
                 + chr(0x201C) + chr(0x201D) + "o" + chr(0x201E) + chr(0x201D) + "rn")


# alt None: neu steht als eigene Zeilen vor function Schreibe-Start (_mit_zeile).
@pytest.mark.parametrize("alt, neu, stuecke, erwartet", [
    pytest.param(None, _KONSOLENSKRIPT + chr(10) + _KONSOLENSKRIPT_START,
                 (_KONSOLENSKRIPT, _KONSOLENSKRIPT_START),
                 _EINE + ["Zeile {n1} nennt uvicorn: {z1}"], id="konsolenskript"),
    pytest.param(None, "uvicorn spielerseite.main:app --host 0.0.0.0",
                 ("uvicorn spielerseite.main:app --host 0.0.0.0",), _EINE,
                 id="konsolenskript_nackt"),
    pytest.param(None, "& $venvPython -m 'uvicorn.main' spielerseite.main:app",
                 ("-m 'uvicorn.main'",), _EINE, id="untermodul"),
    pytest.param(None, "& $venvPython -Em uvicorn spielerseite.main:app", ("-Em uvicorn",), _EINE,
                 id="grosser_schalter"),
    pytest.param(None, _EINFACH, (_EINFACH,), _EINE, id="einfache_anfuehrung"),
    pytest.param(None, "$a = '-m', 'uvicorn'" + chr(10) + "& $venvPython @a",
                 ("$a = '-m', 'uvicorn'",), _EINE, id="gespreiztes_feld"),
    pytest.param(None, "& $venvPython -Im uvicorn spielerseite.main:app", ("-Im uvicorn",), _EINE,
                 id="zusammengefasste_schalter"),
    pytest.param(None, "& $venvPython -muvicorn spielerseite.main:app", ("-muvicorn",), _EINE,
                 id="ohne_leerzeichen"),
    pytest.param(None, _PYTHON_C, ("-c " + chr(34) + "import",), _EINE, id="python_c"),
    pytest.param(None, "& $venvPython -m uv" + BT + "icorn spielerseite.main:app",
                 ("-m uv" + BT,), _EINE, id="backtick"),
    pytest.param(None, "& $venvPython -m uv''icorn spielerseite.main:app", ("-m uv''",), _EINE,
                 id="anfuehrung_im_wort"),
    pytest.param(None, '& $venvPython -m uv"i"corn spielerseite.main:app', ('-m uv"i"',), _EINE,
                 id="anfuehrung_doppelt_im_wort"),
    pytest.param(None, "& $venvPython -m " + _TYPOGRAFISCH + " spielerseite.main:app",
                 ("-m " + _TYPOGRAFISCH,), _EINE, id="anfuehrung_typografisch_im_wort"),
    pytest.param(None, '& $venvPython -m "uvicorn"Argumente spielerseite.main:app',
                 ('-m "uvicorn"Argumente',), _EINE, id="anfuehrung_vor_dem_variablennamen"),
    pytest.param(_UVICORN_ERLAUBT["Ausgabeprotokoll"], _UVICORN_ERLAUBT["Ausgabeprotokoll"]
                 + "; & $venvPython -m 'uvicorn.main' spielerseite.main:app",
                 ('"uvicorn.out.log"; &',), _EINE + ["Ausgabeprotokoll: 0-mal statt genau einmal"],
                 id="angehaengter_befehl"),
    pytest.param(None, _ZWEITER_BLOCK, (), ["Argumentblock: 2-mal statt genau einmal"],
                 id="erlaubte_zeile_doppelt"),
    pytest.param('Schreibe-Start "uvicorn endete', 'Schreibe-Start "Prozess endete', (),
                 ["Endzeile: 0-mal statt genau einmal"], id="erlaubte_zeile_fehlt"),
    pytest.param(None, "<#" + chr(10) + "#> & $venvPython -m uvicorn spielerseite.main:app",
                 ("<#",), ["Zeile {n0} oeffnet einen Blockkommentar: {z0}"],
                 id="blockkommentar"),
    pytest.param(None, "$warte = 10;<# Notiz" + chr(10)
                 + "#> & $venvPython -m uvicorn spielerseite.main:app",
                 (";<#",), ["Zeile {n0} oeffnet einen Blockkommentar: {z0}"],
                 id="blockkommentar_hinter_code"),
    pytest.param(None, "$warte = 10<# Notiz" + chr(10)
                 + "#> ; & $venvPython -m uvicorn spielerseite.main:app",
                 ("10<#",), ["Zeile {n0} oeffnet einen Blockkommentar: {z0}"],
                 id="blockkommentar_hinter_einer_zahl"),
    pytest.param(None, "$x = 7; $warte = $x<#Notiz" + chr(10)
                 + "#> ; & $venvPython -m uvicorn spielerseite.main:app",
                 ("$x<#",), ["Zeile {n0} oeffnet einen Blockkommentar: {z0}"],
                 id="blockkommentar_hinter_einer_variablen"),
    # Mit dem Fall davor steht jede Mischung der Schreibweise neben dem <# einmal da: klein
    # davor und gross dahinter dort, hier gross und klein, klein und klein, gross und gross.
    pytest.param(None, chr(10).join(["$X = 7; $warte = $X<#notiz",
                                     "#> ; & $venvPython -m uvicorn spielerseite.main:app",
                                     "$warte = $x<#notiz",
                                     "#> ; & $venvPython -m uvicorn spielerseite.main:app",
                                     "$warte = $X<#Notiz",
                                     "#> ; & $venvPython -m uvicorn spielerseite.main:app"]),
                 ("$X<#notiz", "$x<#notiz", "$X<#Notiz"),
                 ["Zeile {n0} oeffnet einen Blockkommentar: {z0}",
                  "Zeile {n1} oeffnet einen Blockkommentar: {z1}",
                  "Zeile {n2} oeffnet einen Blockkommentar: {z2}"],
                 id="blockkommentar_in_jeder_schreibweise"),
    pytest.param(None, chr(10).join(["<# eins",
                                     "#> & $venvPython -m uvicorn spielerseite.main:app",
                                     "<# zwei",
                                     "#> & $venvPython -m uvicorn spielerseite.main:app"]),
                 ("<# eins", "<# zwei"), ["Zeile {n0} oeffnet einen Blockkommentar: {z0}",
                                          "Zeile {n1} oeffnet einen Blockkommentar: {z1}"],
                 id="blockkommentar_zweimal"),
])
def test_uvicorn_nur_an_den_erlaubten_zeilen_verdorben(tmp_path, alt, neu, stuecke, erwartet):
    """Gegenprobe zu den Funden R6G-betrieb-2, R7G-betrieb-1, R8G-betrieb-1, R8G-betrieb-2,
    R9G-betrieb-1, R9G-betrieb-2, R10G-betrieb-1, R10G-betrieb-2, R11G-betrieb-1 und
    R11G-betrieb-2: jede weitere Codezeile mit uvicorn (auch mit Backtick oder
    Anfuehrungszeichen im Wort oder vor dem Namen der Argumentvariablen), eine erlaubte Zeile
    mit angehaengtem Befehl, doppelt oder fehlend, und jeder Blockkommentar (auch dicht hinter
    Code oder einer Variablen, auch mit einem Buchstaben gleich dahinter, beide Buchstaben in
    jeder Schreibweise) - jedes ist ein Befund: eine weitere Codezeile und ein
    Blockkommentar mit Nummer und Text, eine doppelte oder fehlende erlaubte Zeile mit ihrem
    Namen und ihrer Zahl. Die Probe der Pflichtangaben wird an dieser Pruefung rot."""
    echt = _text(STARTER)
    if alt is None:
        verdorben = _mit_zeile(neu)
    else:
        assert echt.count(alt) == 1, alt
        verdorben = echt.replace(alt, neu)
    werte = {}
    for i, stueck in enumerate(stuecke):
        nummer = _nummer(verdorben, stueck)
        werte.update({f"n{i}": nummer, f"z{i}": verdorben.split(chr(10))[nummer - 1].strip()})
    assert _befunde_uvicorn(verdorben) == [e.format(**werte) for e in erwartet]
    assert "_befunde_uvicorn(" in _pflichtangabe_rot_an(tmp_path, verdorben)


@pytest.mark.parametrize("zeile", [
    pytest.param("    # & $venvPython -m uvicorn spielerseite.main:app", id="eingerueckt"),
    pytest.param(chr(9) + "# Hier lief frueher uvicorn.exe", id="tabulator"),
])
def test_uvicorn_in_einer_kommentarzeile_ist_kein_befund(zeile):
    """Gegenprobe gruen: Eine Zeile, die nach Leerzeichen oder Tabulator mit # beginnt, ist
    Kommentar - ihre Nennung von uvicorn zaehlt nicht."""
    assert _befunde_uvicorn(_mit_zeile(zeile)) == []


# --- Die Argumente von uvicorn: eine geschlossene Welt (Fund R4-dp-8) ------------------------

_SCHREIBE_START = "function Schreibe-Start("


def _mit_zeile(zeile: str) -> str:
    """Der Starter mit ``zeile`` vor ``function Schreibe-Start``, also hinter dem Block."""
    text = _text(STARTER)
    assert text.count(_SCHREIBE_START) == 1
    return text.replace(_SCHREIBE_START, zeile + chr(10) + _SCHREIBE_START)


def _nummer(text: str, stueck: str) -> int:
    """Die Nummer der einen Zeile, in der ``stueck`` steht."""
    nummern = [i for i, z in enumerate(text.split(chr(10)), 1) if stueck in z]
    assert len(nummern) == 1, (stueck, nummern)
    return nummern[0]


def test_argumente_des_starters_nur_an_den_erlaubten_stellen():
    """Am heutigen Starter kein Zufallstreffer: genau drei Zeilen nennen die Variable, jede
    ist eine der erlaubten, und der Leser meldet nichts."""
    text = _text(STARTER)
    argumente, befunde = starter_argumente(text)
    assert befunde == []
    nennungen = [z for z in text.split(chr(10)) if "uvicornargumente" in z.lower()]
    assert len(nennungen) == len(STARTER_ERLAUBT) == 3
    for name, muster in STARTER_ERLAUBT.items():
        assert len([z for z in nennungen if re.fullmatch(muster, z)]) == 1, name
    assert argumente[:3] == ["-m", "uvicorn", "spielerseite.main:app"]
    assert argumente.count("$Port") == 1


@pytest.mark.parametrize("zeile", [
    pytest.param('$uvicornArgumente += "--log-level", "info"', id="plus_log_level"),
    pytest.param('$uvicornArgumente += "--access-log"', id="plus_access_log"),
    pytest.param('$uvicornArgumente[-1] = "info"', id="index_zuweisung"),
    pytest.param('$UvicornArgumente += "--log-level", "info"', id="andere_schreibung"),
    pytest.param('$UVICORNARGUMENTE += "--access-log"', id="alles_gross"),
    pytest.param("$a = $uvicornArgumente", id="weitergabe"),
    pytest.param('${uvicornArgumente} += "--access-log"', id="klammer"),
    pytest.param("${uvicorn" + BT + 'Argumente} += "--access-log"', id="klammer_backtick"),
    pytest.param('$script:uvicornArgumente += "--access-log"', id="bereich"),
    pytest.param('Set-Variable -Name uvicornArgumente -Value @("-m")', id="set_variable"),
    pytest.param("Get-Variable -Name uvicornArgumente", id="get_variable"),
    pytest.param('$uvicornArgumente.Add("--access-log")', id="add"),
    pytest.param("& $venvPython @uvicornArgumente", id="splat"),
    pytest.param("# Hier stehen die $uvicornArgumente", id="kommentar"),
    pytest.param('$uvicornArgumente = @("-m", "uvicorn")', id="zweite_zuweisung"),
])
def test_argumente_jede_weitere_nennung_ist_ein_befund(zeile):
    """Gegenprobe: Jede Nennung hinter dem Block ist ein Befund, der ihre Zeile nennt - auch
    in anderer Schreibung (gemessen unter Windows PowerShell 5.1: dieselbe Variable). Der
    Block selbst ist unveraendert."""
    verdorben = _mit_zeile(zeile)
    argumente, befunde = starter_argumente(verdorben)
    nummer = _nummer(verdorben, zeile)
    assert befunde == [f"Zeile {nummer} nennt die Argumente: {zeile}"]
    assert argumente == starter_argumente(_text(STARTER))[0]


_NICHT_START = "Start-Process: 0-mal statt genau einmal"


@pytest.mark.parametrize("alt, neu, stueck, erwartet", [
    pytest.param("-ArgumentList $uvicornArgumente ", '-ArgumentList ($uvicornArgumente + "x") ',
                 "-ArgumentList (", ["Zeile {n} nennt die Argumente: {z}", _NICHT_START],
                 id="argumentlist_zusammengesetzt"),
    pytest.param("-ArgumentList $uvicornArgumente ", '-ArgumentList $uvicornArgumente,"x" ',
                 '$uvicornArgumente,"x"', ["Zeile {n} nennt die Argumente: {z}", _NICHT_START],
                 id="argumentlist_mit_komma"),
    pytest.param("-ArgumentList $uvicornArgumente ", "-ArgumentList $andere ", None,
                 [_NICHT_START], id="argumentlist_anders"),
    pytest.param('($uvicornArgumente -join " ")', '($andere -join " ")', None,
                 ["Kommandozeile: 0-mal statt genau einmal"], id="kommandozeile_anders"),
    # Fund R6G-betrieb-1: ein anderes Python vor den Argumenten, in beiden erlaubten Zeilen.
    pytest.param("-FilePath $venvPython -ArgumentList", "-FilePath $anderesPython -ArgumentList",
                 "$anderesPython -ArgumentList", ["Zeile {n} nennt die Argumente: {z}", _NICHT_START],
                 id="filepath_anders"),
    pytest.param("'\"' + $venvPython + '\" '", "'\"' + $anderesPython + '\" '", "$anderesPython + ",
                 ["Zeile {n} nennt die Argumente: {z}", "Kommandozeile: 0-mal statt genau einmal"],
                 id="kommandozeile_anderes_python"),
    pytest.param('"--no-access-log",', "$zusatz,", "$zusatz,", ["Zeile {n} im Block: $zusatz"],
                 id="eintrag_ohne_anfuehrung"),
    pytest.param('"--log-level", "error"', '"--log-level", "$stufe"', '"$stufe"',
                 ['Zeile {n} im Block: "$stufe"'], id="eintrag_mit_variable"),
    pytest.param('"--log-level", "error"', "'--log-level', 'error'", "'--log-level'",
                 ["Zeile {n} im Block: '--log-level'", "Zeile {n} im Block: 'error'"],
                 id="eintrag_einfache_anfuehrung"),
    # Fund R5G-betrieb-1: Start-Process teilt unter Windows PowerShell 5.1 einen Eintrag mit
    # Leerzeichen oder Tabulator in mehrere Argumente und weist einen leeren ab.
    pytest.param('"--log-level", "error"',
                 '"--log-level", "error", "--proxy-headers --log-level info --access-log"',
                 '"--proxy-headers --log-level',
                 ['Zeile {n} im Block: "--proxy-headers --log-level info --access-log"'],
                 id="eintrag_mit_leerzeichen"),
    pytest.param('"--log-level", "error"', '"--log-level", "error", "--log-level' + chr(9) + 'info"',
                 '"--log-level' + chr(9), ['Zeile {n} im Block: "--log-level' + chr(9) + 'info"'],
                 id="eintrag_mit_tabulator"),
    pytest.param('"--no-access-log",', '"--no-access-log", "",', '"--no-access-log", ""',
                 ['Zeile {n} im Block: ""'], id="eintrag_leer"),
    pytest.param(_SCHREIBE_START, "$uvicornArgumente = @(" + chr(10) + '    "--access-log"'
                 + chr(10) + ")" + chr(10) + _SCHREIBE_START, None,
                 ["Zuweisung: 2-mal statt genau einmal"], id="zweiter_block"),
    pytest.param('"error"' + chr(10) + ")" + chr(10), '"error"' + chr(10) + " )" + chr(10), None,
                 ["Der Block endet an keiner Zeile )"], id="block_ohne_ende"),
])
def test_argumente_an_den_erlaubten_stellen_verdorben(alt, neu, stueck, erwartet):
    """Gegenprobe: eine erlaubte Zeile verdorben, ein Eintrag im Block in falscher Gestalt,
    ein zweiter Block - jedes ist ein Befund, der die Stelle nennt."""
    echt = _text(STARTER)
    assert echt.count(alt) == 1, alt
    verdorben = echt.replace(alt, neu)
    werte = {}
    if stueck is not None:
        nummer = _nummer(verdorben, stueck)
        werte = {"n": nummer, "z": verdorben.split(chr(10))[nummer - 1].strip()}
    assert starter_argumente(verdorben)[1] == [e.format(**werte) for e in erwartet]


@pytest.mark.parametrize("alt, neu", [
    pytest.param("-RedirectStandardError $fehlerLog", "-RedirectStandardError $ausLog",
                 id="anderer_parameter_hinter_argumentlist"),
    pytest.param("# Die Argumente von uvicorn - an GENAU dieser einen Stelle.",
                 "# Die Argumente von uvicorn, an GENAU dieser einen Stelle.", id="kommentar_ohne_namen"),
])
def test_argumente_aenderung_anderswo_ist_kein_befund(alt, neu):
    """Gegenprobe gruen: Was die Variable nicht nennt, meldet der Leser nicht - er haengt nur
    an den drei erlaubten Zeilen, nicht am Rest der Zeile Start-Process."""
    echt = _text(STARTER)
    assert echt.count(alt) == 1, alt
    assert starter_argumente(echt.replace(alt, neu)) == starter_argumente(echt)
    assert starter_argumente(echt)[1] == []


def test_seite_laeuft_nicht_im_ordner_eines_spielservers():
    # PFAD_STOPPWEGE beendet, was im Ordner eines Spielservers liegt. managed_servers ist die
    # Vorgabe dafuer (app_setting_service); das venv der Seite und ihr Arbeitsordner liegen
    # im Repo-Ordner selbst.
    relativ = _wert(_text(STARTER), r'^\$venvPython\s*=\s*Join-Path \$repoRoot "([^"]+)"\s*$')
    assert relativ.split(BS)[0] == ".venv-spielerseite"
    assert "managed_servers" not in relativ


# --- Pfade, Namen und Ports passen zueinander ------------------------------------------------

def _join(text: str, variable: str, wurzelvariable: str) -> str:
    muster = r"^\$" + variable + r"\s*=\s*Join-Path \$" + wurzelvariable + r' "([^"]+)"\s*$'
    return _wert(text, muster)


def _aufgeloest(*teile: str) -> Path:
    pfad = WURZEL
    for teil in teile:
        pfad = pfad / teil.replace(BS, "/")
    return pfad.resolve()


def test_alle_skripte_treffen_dieselben_orte():
    einrichten = _text(EINRICHTEN)
    wurzel = r'^\$repoWurzel\s*=\s*\(Resolve-Path \(Join-Path \$PSScriptRoot "([^"]+)"\)\)\.ProviderPath\s*$'
    assert _wert(einrichten, wurzel) == ".." + BS + ".."
    assert EINRICHTEN.parent.parent.parent.resolve() == WURZEL
    zugang = _aufgeloest(_join(einrichten, "zugangsOrdner", "repoWurzel"),
                         _join(einrichten, "zugangsDatei", "zugangsOrdner"))
    assert zugang == Path(Einstellungen.model_fields["zugang_datei"].default).resolve()
    # Die Zugangsdatei des Managers liegt daneben, unter dem Namen aus dem Vertrag (12b.7).
    manager = _aufgeloest(_join(einrichten, "zugangsOrdner", "repoWurzel"),
                          _join(einrichten, "managerDatei", "zugangsOrdner"))
    assert manager == zugang.parent / "manager_zugang.properties"

    installation = _text(INSTALLATION)
    starter = _text(STARTER)
    assert _aufgeloest(_join(installation, "zugangsDatei", "repoRoot")) == zugang
    protokoll = _aufgeloest(_join(starter, "protokollOrdner", "repoRoot"))
    assert _aufgeloest(_join(installation, "protokoll", "repoRoot")) == protokoll
    assert _aufgeloest(_join(installation, "seitenOrdner", "repoRoot")) == zugang.parent
    assert _aufgeloest(_join(installation, "startSkript", "repoRoot")) == STARTER.resolve()
    assert _aufgeloest(_join(installation, "steuerung", "repoRoot")) == STEUERUNG.resolve()
    anforderungen = (WURZEL / "spielerseite" / "requirements.txt").resolve()
    assert _aufgeloest(_join(starter, "anforderungen", "repoRoot")) == anforderungen
    assert anforderungen.is_file()
    venv = _join(starter, "venvOrdner", "repoRoot")
    assert _join(starter, "venvPython", "repoRoot").startswith(venv + BS)
    assert _join(installation, "venvKonfig", "repoRoot") == venv + BS + "pyvenv.cfg"
    zeilen = (WURZEL / ".gitignore").read_text(encoding="utf-8-sig").splitlines()
    assert venv + "/" in zeilen


def test_aufgabe_heisst_ueberall_gleich():
    name = "freimarken-spielerseite"
    assert _wert(_text(INSTALLATION), r'^\$TASK = "([^"]+)"$') == name
    assert _wert(_text(STEUERUNG), r'^\$TASK = "([^"]+)"$') == name
    assert _wert(_text(BEREITSTELLEN), r'^\$TASK = "([^"]+)"$') == name


def test_installation_nimmt_nie_system_und_nie_hoechste_rechte():
    text = _text(INSTALLATION)
    assert "Highest" not in text
    assert len(re.findall(r"-RunLevel Limited", text)) == 2
    assert not re.search(r"-UserId\s+\"?SYSTEM", text, re.IGNORECASE)
    assert re.search(r'^\s*\[string\]\$Konto = "",\s*$', text, re.MULTILINE)
    # Die erste Pruefung im Skript: ohne Konto endet es mit einem Satz.
    erste = text.index("if ([string]::IsNullOrWhiteSpace($Konto))")
    assert erste < text.index("Register-ScheduledTask")
    assert "exit 1" in text[erste:erste + 400]
    assert '$sid.Value -eq "S-1-5-18"' in text
    assert "New-ScheduledTaskTrigger -AtStartup" in text
    assert "-RestartCount 999" in text


# --- Caddy-Ordner: gesperrt wie der Repo-Ordner (Fund N-betrieb-1) -----------------------

CADDY_VORGABE = "C:" + BS + "caddy"
SCHREIBVERBOT = "(OI)(CI)(WD,AD,WEA,WA,DE,DC,WDAC,WO)"


def test_installation_sperrt_den_caddy_ordner_wie_den_repo_ordner():
    """Caddy laeuft als SYSTEM und liest caddy.exe und das Caddyfile aus diesem Ordner, und
    der erbt von C: "Authentifizierte Benutzer: Aendern"."""
    text = _text(INSTALLATION)
    vorgabe = r'^\s*\[string\]\$CaddyOrdner = "([^"]+)",?\s*$'
    assert _wert(text, vorgabe) == CADDY_VORGABE
    assert _wert(_text(STARTER), vorgabe) == CADDY_VORGABE
    # Eine Regel fuer beide Ordner: genau diese Rechte, vererbt auf Ordner und Dateien.
    assert _wert(text, r'^\$schreibVerbot = "\$\{wer\}:([^"]+)"$') == SCHREIBVERBOT
    sperren = re.findall(r'^\s*Setze-Recht \$(\w+)\s+@\("/deny",\s*\$schreibVerbot\)$', text, re.M)
    assert sperren == ["repoRoot", "CaddyOrdner"]
    assert len(re.findall(r"WD,AD", text)) == 1
    # Gelesen ist nicht gewirkt: Setze-Recht ruft icacls und bricht bei einem Fehler ab.
    assert "& icacls.exe $Pfad @Argumente | Out-Null" in text
    # Nur, wenn es den Ordner gibt; sonst ein Hinweis und kein Abbruch.
    zeilen = text.split(chr(10))
    stellen = [n for n, z in enumerate(zeilen) if "Setze-Recht $CaddyOrdner" in z]
    assert len(stellen) == 1
    i = stellen[0]
    assert zeilen[i - 1].strip() == "if (Test-Path -LiteralPath $CaddyOrdner -PathType Container) {"
    assert zeilen[i + 1].strip() == "} else {"
    assert zeilen[i + 2].strip().startswith('Hinweis "')
    # Im selben try wie die uebrigen Rechte: nicht bei -OhneRechte, Abbruch bei einem Fehler.
    rechte = text.index('Schritt "Dateirechte fuer $kontoName setzen"')
    assert rechte < text.index("Setze-Recht $CaddyOrdner") < text.index("} catch {", rechte)
    # Die Aufgabe startet den Starter mit demselben Ordner - ohne Schraegstrich am Ende,
    # sonst hiesse das schliessende \" ein Anfuehrungszeichen.
    assert '"-CaddyOrdner", "' + BT + '"$CaddyOrdner' + BT + '""' in text
    assert text.index("$CaddyOrdner = $CaddyOrdner.TrimEnd('" + BS + "')") < text.index("$actionArgs")


def test_installation_gibt_den_ordner_der_dienst_exe_mit_ohne_dort_rechte_zu_aendern():
    """Fund R2-betrieb-4: Liegt die Dienst-exe von caddy (bei NSSM nssm.exe) ausserhalb des
    Caddy-Ordners, aendert die Installation dort nichts, gibt den Ordner aber dem Starter als
    weiteren Pruefordner mit - so wie -CaddyOrdner."""
    text = _text(INSTALLATION)
    # Der Starter nimmt den Ordner an; leer heisst: keiner.
    assert _wert(_text(STARTER), r'^\s*\[string\]\$CaddyDienstOrdner = "([^"]*)",?\s*$') == ""
    # Ermittelt fuer den Dienst caddy, mit dem Caddy-Ordner der Aufgabe, und nur dort gesetzt.
    assert re.findall(r"^\s*\$dienstOrdner\s*=.*$", text, re.M) == [
        '    $dienstOrdner = Finde-DienstOrdner -Dienst "caddy" -CaddyOrdner $CaddyOrdner']
    ruf = text.index("$dienstOrdner = Finde-DienstOrdner")
    assert text.index("$CaddyOrdner = $CaddyOrdner.TrimEnd(") < ruf
    # Lassen sich die Dienste nicht lesen, bricht die Installation ab, statt stumm weiterzugehen.
    davor, danach = text[:ruf].rsplit(chr(10), 2)[-2], text[ruf:ruf + 300]
    assert davor.strip() == "try {"
    assert "} catch {" in danach and "exit 1" in danach
    # Die Aufgabe bekommt ihn nur, wenn es einen gibt - in Anfuehrung wie -CaddyOrdner.
    zeilen = text.split(chr(10))
    mit = [n for n, z in enumerate(zeilen) if '"-CaddyDienstOrdner"' in z]
    assert len(mit) == 1
    i = mit[0]
    assert zeilen[i].strip() == ('$aufgabeArgumente += @("-CaddyDienstOrdner", "' + BT
                                 + '"$dienstOrdner' + BT + '"")')
    assert zeilen[i - 1].strip() == "if (-not [string]::IsNullOrWhiteSpace($dienstOrdner)) {"
    weitergabe = text.index('"-CaddyDienstOrdner"')
    assert ruf < text.index("$aufgabeArgumente = @(") < weitergabe
    assert weitergabe < text.index('$actionArgs = $aufgabeArgumente -join " "')
    assert len(re.findall(r"-Argument \$actionArgs\b", text)) == 1
    # Nie Rechte im Ordner der Dienst-exe: keine Zeile, die Rechte setzt, nennt ihn, und die
    # Funktion, die ihn sucht, ruft weder icacls noch Setze-Recht.
    for zeile in zeilen:
        if "icacls" in zeile or "Setze-Recht " in zeile:
            assert "dienst" not in zeile.lower(), zeile
    finde = text[text.index("function Finde-DienstOrdner"):ruf]
    assert "icacls" not in finde and "Setze-Recht" not in finde


DIENST_ORDNER = r"""
param([string]$Skript, [string]$Faelle, [string]$Ausgabe)
$ErrorActionPreference = "Stop"
$fehler = $null
$ast = [System.Management.Automation.Language.Parser]::ParseFile($Skript, [ref]$null, [ref]$fehler)
if ($fehler.Count -gt 0) { throw "Syntaxfehler in der Installation" }
foreach ($name in @("Ordner-Der-DienstExe", "Liegt-Unter", "Finde-DienstOrdner")) {
    $gesucht = $name
    $funktion = @($ast.FindAll({ param($k)
        $k -is [System.Management.Automation.Language.FunctionDefinitionAst] -and $k.Name -eq $gesucht }.GetNewClosure(), $true))
    if ($funktion.Count -ne 1) { throw "$name nicht genau einmal in der Installation" }
    . ([scriptblock]::Create($funktion[0].Extent.Text))
}
# Attrappen: Meldungen mitschreiben, jedes Setzen von Rechten auffallen lassen, Dienste vorgeben.
$script:meldungen = New-Object System.Collections.Generic.List[string]
$script:filter = New-Object System.Collections.Generic.List[string]
$script:dienste = @()
function Gut($t) { $script:meldungen.Add("gut: $t") }
function Hinweis($t) { $script:meldungen.Add("hinweis: $t") }
function Schlecht($t) { $script:meldungen.Add("schlecht: $t") }
function Setze-Recht { $script:meldungen.Add("RECHTE GESETZT") }
function icacls.exe { $script:meldungen.Add("ICACLS GERUFEN") }
function Get-CimInstance {
    [CmdletBinding()]
    param([string]$ClassName, [string]$Filter)
    $script:filter.Add("$ClassName|$Filter")
    foreach ($d in $script:dienste) { $d }
}
function Fasse([object[]]$r) { [ordered]@{ zahl = $r.Count; wert = ($r -join "|") } }
$f = Get-Content -LiteralPath $Faelle -Raw -Encoding UTF8 | ConvertFrom-Json
$ordner = New-Object System.Collections.Generic.List[object]
foreach ($p in @($f.ordner)) { $ordner.Add((Fasse @(Ordner-Der-DienstExe $p))) }
$unter = New-Object System.Collections.Generic.List[object]
foreach ($paar in @($f.unter)) { $unter.Add((Fasse @(Liegt-Unter $paar[0] $paar[1]))) }
$finde = [ordered]@{}
foreach ($fall in @($f.finde)) {
    $script:meldungen.Clear()
    $script:filter.Clear()
    if ($null -eq $fall.pfad) { $script:dienste = @() }
    else { $script:dienste = @([pscustomobject]@{ Name = "caddy"; PathName = $fall.pfad }) }
    $r = Fasse @(Finde-DienstOrdner -Dienst "caddy" -CaddyOrdner $fall.caddy)
    $r["meldungen"] = @($script:meldungen)
    $r["filter"] = @($script:filter)
    $finde[$fall.name] = $r
}
([ordered]@{ ordner = $ordner; unter = $unter; finde = $finde } | ConvertTo-Json -Depth 6) |
    Set-Content -LiteralPath $Ausgabe -Encoding UTF8
"""


def test_installation_findet_den_ordner_der_dienst_exe(tmp_path):
    """Die drei Funktionen der Installation, in einer Windows PowerShell gerufen, mit einem
    vorgegebenen Dienst statt Win32_Service. PathName ist die ganze Kommandozeile: mit und
    ohne Anfuehrung, mit Argumenten, mit Umgebungsvariable, mit Backslash und Schraegstrich."""
    caddy = CADDY_VORGABE
    system = os.environ["SystemRoot"] + BS + "System32"
    ordner = {
        caddy + BS + "nssm.exe": caddy,
        '  "' + caddy + BS + 'nssm.exe"  ': caddy,
        '"C:' + BS + "Program Files" + BS + "nssm" + BS + "win64" + BS + 'nssm.exe" -a "b c"':
            "C:" + BS + "Program Files" + BS + "nssm" + BS + "win64",
        "C:" + BS + "Windows" + BS + "system32" + BS + "svchost.exe -k netsvcs -p":
            "C:" + BS + "Windows" + BS + "system32",
        "C:" + BS + "Program Files" + BS + "Mein Dienst" + BS + 'dienst.EXE --lauf "a b"':
            "C:" + BS + "Program Files" + BS + "Mein Dienst",
        "%SystemRoot%" + BS + "System32" + BS + "nssm.exe": system,
        "C:" + BS + "nssm.exe": "C:" + BS + ".",
        "": "",
        "nssm.exe install": "",
        caddy + BS + "caddy run": "",
        # Fund R3-betrieb-2: relativ MIT Ordner, ohne und mit Anfuehrung. Nur der Riegel
        # "voller Pfad" macht sie leer; GetDirectoryName gaebe "tools" (bei "nssm.exe install"
        # ist es ohnehin leer, dort verdeckt der zweite Riegel den ersten).
        "tools" + BS + "nssm.exe -x": "",
        '"tools' + BS + 'nssm.exe" -x': "",
        # Fund R4-betrieb-3: relativ zum aktuellen Ordner auf C: oder zum aktuellen Laufwerk,
        # ohne und mit Anfuehrung. Mit dem frueheren Riegel IsPathRooted kamen "C:tools",
        # BS + "tools" und fuer "C:nssm.exe" die Laufwerkswurzel heraus.
        "C:tools" + BS + "nssm.exe -x": "",
        '"C:tools' + BS + 'nssm.exe" -x': "",
        BS + "tools" + BS + "nssm.exe -x": "",
        '"' + BS + "tools" + BS + 'nssm.exe" -x': "",
        "C:nssm.exe -x": "",
        '"C:nssm.exe" -x': "",
        # Gegenrichtung: Auch ein UNC-Pfad ist voll (ein Platzhalter, kein echter Rechner).
        BS + BS + "rechner" + BS + "freigabe" + BS + "nssm.exe -x":
            BS + BS + "rechner" + BS + "freigabe",
        # Fund R5G-betrieb-2: voll auch mit Schraegstrich und gemischt, der Ordner kommt mit
        # Backslashes zurueck. Der Riegel aus Runde 5 nahm nur Backslashes und gab "" - bis auf
        # den gemischten Pfad, der mit C: und Backslash beginnt.
        "C:/nssm/nssm.exe": "C:" + BS + "nssm",
        '"C:/caddy/nssm.exe" -x': caddy,
        "//rechner/freigabe/nssm.exe -x": BS + BS + "rechner" + BS + "freigabe",
        "C:" + BS + "nssm/win64" + BS + "nssm.exe -x": "C:" + BS + "nssm" + BS + "win64",
        "C:/nssm" + BS + "win64/nssm.exe -x": "C:" + BS + "nssm" + BS + "win64",
        BS + "/rechner" + BS + "freigabe/nssm.exe -x": BS + BS + "rechner" + BS + "freigabe",
        "C:/nssm.exe": "C:" + BS + ".",
        # Relativ zum aktuellen Laufwerk oder zum aktuellen Ordner auf C: bleibt es auch mit
        # Schraegstrich.
        "/tools/nssm.exe -x": "",
        '"/tools/nssm.exe" -x': "",
        "C:tools/nssm.exe -x": "",
        '"C:tools/nssm.exe" -x': "",
    }
    unter = [
        ((caddy, caddy), True),
        (("C:" + BS + "Caddy" + BS + "unten", caddy + BS), True),
        ((caddy + "2", caddy), False),
        ((caddy + BS + ".." + BS + "nssm", caddy), False),
        (("C:" + BS + ".", caddy), False),
        ((caddy, caddy + BS + "unten"), False),
    ]
    aussen = "C:" + BS + "nssm-2.24" + BS + "win64"
    finde = {
        "kein_dienst": (None, ""),
        "innen": (caddy + BS + "nssm.exe", ""),
        "innen_gross": ("C:" + BS + "CADDY" + BS + "NSSM.EXE", ""),
        "aussen": (aussen + BS + "nssm.exe", aussen),
        "system32": (system + BS + "nssm.exe", system),
        "nachbar": (caddy + "2" + BS + "nssm.exe", caddy + "2"),
        "unlesbar": ("", ""),
        "relativ": ("tools" + BS + "nssm.exe -x", ""),
        # Fund R4-betrieb-3: kein Pruefordner aus einem Pfad, der nur ein Laufwerk oder nur
        # einen Backslash vorn hat.
        "laufwerk_relativ": ("C:tools" + BS + "nssm.exe -x", ""),
        "wurzel_relativ": (BS + "tools" + BS + "nssm.exe -x", ""),
        "laufwerk_ohne_ordner": ('"C:nssm.exe" -x', ""),
        # Fund R5G-betrieb-2: mit Schraegstrich ausserhalb ein Pruefordner, innerhalb "gut".
        "aussen_schraeg": ("C:/nssm/nssm.exe", "C:" + BS + "nssm"),
        "innen_schraeg": ("C:/caddy/nssm.exe", ""),
    }
    faelle = tmp_path / "faelle.json"
    faelle.write_text(json.dumps({
        "ordner": list(ordner),
        "unter": [list(paar) for paar, _ in unter],
        "finde": [{"name": n, "pfad": p, "caddy": caddy} for n, (p, _) in finde.items()],
    }), encoding="utf-8")
    treiber = tmp_path / "dienst_ordner.ps1"
    treiber.write_text(DIENST_ORDNER, encoding="utf-8", newline=chr(10))
    aus = tmp_path / "ausgabe.json"
    lauf = subprocess.run(
        [_powershell(), "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass",
         "-File", str(treiber), "-Skript", str(INSTALLATION), "-Faelle", str(faelle),
         "-Ausgabe", str(aus)],
        capture_output=True, text=True, timeout=120)
    assert lauf.returncode == 0, lauf.stdout + lauf.stderr
    ergebnis = json.loads(aus.read_text(encoding="utf-8-sig"))
    # Jede Funktion gibt genau EINEN Wert zurueck, keine weitere Ausgabe.
    assert [(e["zahl"], e["wert"]) for e in ergebnis["ordner"]] == [(1, w) for w in ordner.values()]
    assert [(e["zahl"], e["wert"]) for e in ergebnis["unter"]] == [
        (1, str(w)) for _, w in unter]
    gefunden = ergebnis["finde"]
    assert list(gefunden) == list(finde)
    for name, (_, erwartet) in finde.items():
        fall = gefunden[name]
        assert (fall["zahl"], fall["wert"]) == (1, erwartet), name
        assert fall["filter"] == ["Win32_Service|Name='caddy'"], name
        meldungen = fall["meldungen"]
        assert not [m for m in meldungen if "GESETZT" in m or "GERUFEN" in m], name

    def satz(name: str) -> str:
        return chr(10).join(gefunden[name]["meldungen"])
    assert "hinweis: Den Dienst caddy gibt es noch nicht" in satz("kein_dienst")
    assert "erneut ausfuehren" in satz("kein_dienst")
    assert "schlecht:" not in satz("kein_dienst")
    for name in ("innen", "innen_gross", "innen_schraeg"):
        assert satz(name).startswith("gut: Dienst-exe von caddy:"), name
        assert "schlecht:" not in satz(name), name
    abhilfe = ("Abhilfe: nssm.exe nach " + caddy + " legen, den Dienst mit " + caddy + BS
               + "nssm.exe neu einrichten")
    for name in ("aussen", "system32", "nachbar", "aussen_schraeg"):
        text = satz(name)
        assert "schlecht: WARNUNG: Die Dienst-exe von caddy liegt nicht in " + caddy + ":" in text
        assert "aendert in " + finde[name][1] + " KEINE Rechte" in text, name
        assert abhilfe in text, name
        assert "prueft der Starter auch " + finde[name][1] in text, name
    for name in ("unlesbar", "relativ", "laufwerk_relativ", "wurzel_relativ",
                 "laufwerk_ohne_ordner"):
        assert "schlecht: WARNUNG: In der Kommandozeile des Dienstes caddy ist keine Dienst-exe" \
            " zu erkennen" in satz(name), name
        assert abhilfe in satz(name), name
        # Ein relativer Ordner geht nie als Pruefordner an den Starter.
        assert "prueft der Starter auch" not in satz(name), name
        assert "KEINE Rechte" not in satz(name), name


PRUEFE_KONTO = r"""
param([string]$Starter, [string]$Wurzel, [string]$Offen, [string]$Fehlt, [string]$Gesperrt,
      [string]$Ausgabe)
$ErrorActionPreference = "Stop"
$fehler = $null
$ast = [System.Management.Automation.Language.Parser]::ParseFile($Starter, [ref]$null, [ref]$fehler)
if ($fehler.Count -gt 0) { throw "Syntaxfehler im Starter" }
$funktion = @($ast.FindAll({ param($k)
    $k -is [System.Management.Automation.Language.FunctionDefinitionAst] -and $k.Name -eq "Pruefe-Konto" }, $true))
if ($funktion.Count -ne 1) { throw "Pruefe-Konto nicht genau einmal im Starter" }
. ([scriptblock]::Create($funktion[0].Extent.Text))
$ich = [Security.Principal.WindowsIdentity]::GetCurrent().User.Value
& icacls.exe $Gesperrt /deny ("*" + $ich + ":(OI)(CI)(WD,AD)") | Out-Null
if ($LASTEXITCODE -ne 0) { throw "icacls /deny endete mit Code $LASTEXITCODE" }
$aus = [ordered]@{}
try {
    try {
        [System.IO.File]::WriteAllText((Join-Path $Gesperrt "kontrolle.tmp"), "")
        $aus["gesperrt_kontrolle"] = "geschrieben"
    } catch { $aus["gesperrt_kontrolle"] = "verweigert" }
    $repoRoot = $Wurzel
    # Je Fall: -CaddyOrdner und -CaddyDienstOrdner. Leer ist die Vorgabe des Starters.
    $faelle = [ordered]@{
        offen = @($Offen, ""); fehlt = @($Fehlt, ""); gesperrt = @($Gesperrt, "")
        dienst_offen = @($Gesperrt, $Offen); dienst_fehlt = @($Gesperrt, $Fehlt)
        dienst_gesperrt = @($Gesperrt, $Gesperrt)
    }
    foreach ($name in @($faelle.Keys)) {
        $CaddyOrdner = $faelle[$name][0]
        $CaddyDienstOrdner = $faelle[$name][1]
        $aus[$name] = @(Pruefe-Konto)
    }
} finally {
    & icacls.exe $Gesperrt /remove:d ("*" + $ich) | Out-Null
}
($aus | ConvertTo-Json -Depth 4) | Set-Content -LiteralPath $Ausgabe -Encoding UTF8
"""


def test_starter_weigert_sich_wenn_das_konto_in_den_caddy_ordner_schreiben_kann(tmp_path):
    """Pruefe-Konto aus dem Starter, in einer Windows PowerShell gerufen: Ein beschreibbarer
    Caddy-Ordner ist ein Befund, ein fehlender oder gesperrter keiner."""
    text = _text(STARTER)
    # Gelesen ist nicht gewirkt: Jeder Befund verhindert den Start.
    assert len(re.findall(r"^\s*\$befunde = @\(Pruefe-Konto\)$", text, re.M)) == 1
    weigerung = text.index("if ($befunde.Count -gt 0) {")
    assert "exit 1" in text[weigerung:weigerung + 400]
    wurzel, offen, gesperrt = (tmp_path / n for n in ("repo", "caddy-offen", "caddy-gesperrt"))
    for ordner in (wurzel, offen, gesperrt):
        ordner.mkdir()
    fehlt = tmp_path / "caddy-fehlt"
    treiber = tmp_path / "pruefe_konto.ps1"
    treiber.write_text(PRUEFE_KONTO, encoding="utf-8", newline=chr(10))
    aus = tmp_path / "ausgabe.json"
    lauf = subprocess.run(
        [_powershell(), "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass",
         "-File", str(treiber), "-Starter", str(STARTER), "-Wurzel", str(wurzel),
         "-Offen", str(offen), "-Fehlt", str(fehlt), "-Gesperrt", str(gesperrt),
         "-Ausgabe", str(aus)],
        capture_output=True, text=True, timeout=120)
    assert lauf.returncode == 0, lauf.stdout + lauf.stderr
    ergebnis = json.loads(aus.read_text(encoding="utf-8-sig"))

    def befunde(fall: str) -> list[str]:
        zeilen = ergebnis[fall]
        # Gibt Pruefe-Konto nur eine Zeile aus, kommt sie als String an, nicht als Liste.
        return [zeilen] if isinstance(zeilen, str) else list(zeilen)

    def caddy(fall: str) -> list[str]:
        return [z for z in befunde(fall) if "Caddy" in z]

    # Der Zustand, in dem der Riegel nicht greifen darf, ist wirklich hergestellt.
    assert ergebnis["gesperrt_kontrolle"] == "verweigert"
    assert caddy("offen") == ["kann in den Caddy-Ordner " + str(offen) + " schreiben"]
    assert list(offen.iterdir()) == []      # die Schreibprobe raeumt hinter sich auf
    assert caddy("fehlt") == []
    assert caddy("gesperrt") == []
    # Fund R2-betrieb-4: dieselbe Probe im Ordner der Dienst-exe (-CaddyDienstOrdner), den
    # die Installation mitgibt, wenn er nicht im Caddy-Ordner liegt.
    assert caddy("dienst_offen") == [
        "kann in den Ordner der Dienst-exe von Caddy " + str(offen) + " schreiben"]
    assert list(offen.iterdir()) == []
    assert caddy("dienst_fehlt") == []
    assert caddy("dienst_gesperrt") == []
    # Der Treiber misst wirklich: Der Repo-Ordner der Probe ist beschreibbar, in jedem Fall.
    for fall in ("offen", "fehlt", "gesperrt", "dienst_offen", "dienst_fehlt", "dienst_gesperrt"):
        assert "kann in den Repo-Ordner schreiben" in befunde(fall), fall


def test_doku_sagt_was_installation_und_starter_tun():
    """Die Saetze der Doku zu Caddy-Ordner und Protokollen spiegeln die beiden Skripte."""
    text = _text(DOKU)
    caddy = "`C:" + BS + "caddy`"
    dienst = " ".join(_abschnitt(text, "## Schritt 5").split())
    # Fund R2-betrieb-4: Die Dienst-exe ist nssm.exe, nicht caddy.exe - und sie liegt mit im
    # gesperrten Ordner; liegt sie woanders, aendert die Installation dort nichts.
    for satz in ("Der Dienst läuft als **SYSTEM**. Seine Dienst-exe",
                 "ist `nssm.exe`; sie startet `caddy.exe` mit dem Caddyfile",
                 "Alle drei liegen in " + caddy + ".",
                 "eine eigene `caddy.exe` oder eine eigene `nssm.exe` unterschieben",
                 "sperrt den Ordner darum für ihr Konto", "(ein anderer Ort geht mit `-CaddyOrdner`)",
                 "Liegt sie außerhalb von " + caddy + ", ändert sie dort **keine** Rechte",
                 "`nssm.exe` aus dem Zip (Ordner `win64`) nach " + caddy + " legen"):
        assert satz in dienst, satz
    schritt = " ".join(_abschnitt(text, "### 3. Geplante Aufgabe").split())
    assert ("| " + caddy + " (anderer Ort: `-CaddyOrdner`) | Schreiben, Löschen, Rechte ändern "
            "**verweigert**") in schritt
    assert "in den Repo-Ordner oder nach " + caddy + " schreiben, startet die Seite **nicht**" in schritt
    assert "Gibt es " + caddy + " nicht, misst es dort nichts." in schritt
    # Protokolle: so, wie der Starter uvicorn aufruft.
    argumente = _starter_argumente()
    assert argumente[argumente.index("--log-level") + 1] == "error"
    assert "`uvicorn.err.log` — nur Fehler von uvicorn selbst (`--log-level error`)." in schritt
    assert "auch Start und Stopp stehen nicht darin" in schritt
    assert "`uvicorn.out.log` — bleibt leer (kein Zugriffsprotokoll)." in schritt
    assert "Start und Stopp von uvicorn" not in text
    # Fund R3-betrieb-1: Klein haelt die Datei die Stufe, nicht Caddy; die Upgrade-Regel ist
    # ein Zusatz (Fund R2-betrieb-2), so wie im Caddyfile. Die alte Zusage ist fort.
    assert "beantwortet Caddy im Block der Seite jede Anfrage mit `Upgrade`-Kopf selbst mit 400 " \
           "(`@upgrade header Upgrade *` vor `reverse_proxy 127.0.0.1:8001`" in schritt
    assert "Das ist ein Zusatz, der der Seite nur Arbeit abnimmt; klein hält die Datei die " \
           "Stufe ERROR." in schritt
    assert "wie Caddy sie weiterreicht, schreibt hier keine Zeile" not in schritt
    assert "@upgrade header Upgrade *" in _text(CADDY)
    # Fund R3-dp-1: Scheitert seite.log, haengt die Seite gar nichts an - auch die fremden
    # Warnungen gehen dann nach uvicorn.err.log. Fund R4-betrieb-2: nur Warnungen und Fehler
    # der Seite; ihre INFO-Zeilen gehen verloren (wie in datenschutz.html).
    assert "Lässt sich `seite.log` nicht öffnen, stehen hier die Warnungen und Fehler der " \
           "Seite und die Warnungen fremder Bibliotheken; die INFO-Zeilen der Seite (etwa zum " \
           "angelegten Schema) gehen dann verloren." in schritt
    assert "alle Meldungen der Seite" not in " ".join(text.split())
    # Fund R4-betrieb-4: Der Parser ist fest, und nur fuer ihn gilt die Zusage.
    assert argumente[argumente.index("--http") + 1] == "httptools"
    assert "Den Parser legt der Starter fest (`--http httptools`)" in schritt
    assert "mit dem Parser h11 gilt das nicht in jedem Fall" in schritt
    assert "mit httptools und mit h11" not in schritt and "(httptools, h11" not in schritt
    # Ein Programmfehler in seite.log: nur Methode, Schablone, Art und Stelle.
    assert "Ein Programmfehler steht darin als eine Zeile wie `Programmfehler bei GET " \
           "/staedte/{nummer}: KeyError bei <Datei>:<Zeile>`" in schritt
    assert "nicht die Meldung der Ausnahme, kein Traceback und nicht der aufgerufene Pfad" \
        in schritt
    # Fund R2-betrieb-1: die fremden Warnungen in einer eigenen Datei, nicht in seite.log.
    assert "- `bibliotheken.log` — die Warnungen fremder Bibliotheken" in text
    assert "`seite.log` — die Meldungen der Seite selbst (etwa ein abgewiesener Lesesatz)." \
        in schritt
    assert "python_multipart" not in _abschnitt(text, "### 3. Geplante Aufgabe").split(
        "- `seite.log`")[1].split("- `bibliotheken.log`")[0]
    # Fund R2-betrieb-3: start.log kennt nur die Enden, die der Starter selbst erlebt.
    assert ("`start.log` — der Starter: jeder Start von uvicorn und jedes Ende, das der Starter "
            "selbst erlebt (ein Absturz, ein Startfehler)") in schritt
    assert "Ein Stopp über die Aufgabe (`spielerseite_neustarten.ps1`, also auch ein Update) " \
           "oder ein Rechnerneustart steht nicht darin" in schritt
    assert "jedes Ende von uvicorn" not in text
    starter = " ".join(z.lstrip("# ") for z in _text(STARTER).splitlines() if z.startswith("#"))
    assert "jedem Start und Ende von uvicorn" not in starter
    assert "jedes Ende, das es selbst erlebt (Absturz, Startfehler)" in starter
    # Fund R3-betrieb-1 und R3-dp-1 im Kommentar des Starters, wie in der Doku.
    starter = " ".join(starter.split())
    assert "--no-access-log --log-level error Warum jede Angabe:" in starter
    assert "--log-level error stderr ist uvicorn.err.log" in starter
    assert "--log-level warning" not in starter and "Ab WARNING nennt keine Zeile" not in starter
    assert "nimmt der Seite nur Arbeit ab; klein haelt die Datei die Stufe." in starter
    assert "Laesst sich seite.log nicht oeffnen, stehen hier die Warnungen und Fehler der Seite " \
           "und die Warnungen fremder Bibliotheken; die INFO-Zeilen der Seite (etwa zum " \
           "angelegten Schema) gehen dann verloren. main.py haengt dann gar nichts an" in starter
    assert "alle Meldungen der Seite" not in starter
    assert "--http httptools Der Parser fuer HTTP, fest eingestellt." in starter
    assert "mit httptools und mit h11" not in starter and "httptools, h11" not in starter
    for datei in ("seite.log", "bibliotheken.log", "uvicorn.err.log", "uvicorn.out.log", "start.log"):
        assert re.search(r"^#   " + re.escape(datei) + r"\s", _text(STARTER), re.M), datei


def test_caddy_zeigt_auf_seite_und_karte():
    zeilen = _text(CADDY).splitlines()
    adresse = urlsplit(Einstellungen.model_fields["adresse"].default).hostname
    kopf = adresse + " {"
    assert zeilen.count(kopf) == 1
    anfang = zeilen.index(kopf)
    ende = zeilen.index("}", anfang)
    block = [z.strip() for z in zeilen[anfang + 1:ende]
             if z.strip() and not z.strip().startswith("#")]
    port = _wert(_text(STARTER), r"^\s*\[int\]\$Port = (\d+),?\s*$")
    assert _wert(_text(INSTALLATION), r"^\s*\[int\]\$Port = (\d+),?\s*$") == port
    # Fund R2-betrieb-2 und R3-betrieb-1: Die Regel gegen Anfragen mit Upgrade-Kopf ist ein
    # Zusatz neben --log-level error; die Zeile "Unsupported upgrade request." entstuende nur
    # auf WARNING. Abgewiesen wird nur im Block der Seite, VOR deren reverse_proxy, und am
    # blossen Vorhandensein des Kopfs - ein Muster auf Connection (*Upgrade*) liesse
    # "Connection: upgrade" durch.
    assert block == [
        "encode zstd gzip",
        "redir /karte /karte/",
        "handle_path /karte/* {",
        "reverse_proxy 127.0.0.1:8100",
        "}",
        "handle {",
        "@upgrade header Upgrade *",
        "respond @upgrade 400",
        "reverse_proxy 127.0.0.1:" + port,
        "}",
        # Fund 10.12.2026: ohne BlueMap zeigte /karte/ eine leere 502 von Caddy. Nur Fehler
        # unter /karte/ (urspruenglicher Pfad, handle_path kuerzt ihn) und nur 502-504 gehen
        # an die Seite der Spielerseite; deren eigene Fehler nie (sie waere dann das tote Ziel).
        "handle_errors {",
        "@karte expression `{http.request.orig_uri.path}.startsWith(\"/karte/\")"
        " && {err.status_code} >= 502 && {err.status_code} <= 504`",
        "handle @karte {",
        "rewrite * " + KARTE_NICHT_ERREICHBAR,
        "reverse_proxy 127.0.0.1:" + port,
        "}",
        "}",
    ]
    code = [z.strip() for z in zeilen if z.strip() and not z.strip().startswith("#")]
    assert [z for z in code if "upgrade" in z.lower()] == ["@upgrade header Upgrade *",
                                                           "respond @upgrade 400"]
    # Keine Zugriffsprotokolle: in der ganzen Datei keine log-Anweisung.
    for zeile in zeilen:
        wort = zeile.strip().split(" ")[0] if zeile.strip() else ""
        assert wort != "log" and not wort.startswith("log{"), zeile


def test_caddy_ohne_admin_schnittstelle():
    """Fund betrieb/S1: Ab Werk oeffnet Caddy die Admin-API ohne Anmeldung auf localhost:2019."""
    zeilen = [z.split() for z in _text(CADDY).splitlines()]
    inhalt = [w for w in zeilen if w and not w[0].startswith("#")]
    # Caddy verlangt den globalen Block als erstes; er endet an der ersten Zeile "}".
    assert inhalt[0] == ["{"]
    ende = inhalt.index(["}"])
    assert ["admin", "off"] in inhalt[1:ende]
    # Nirgends eine zweite admin-Anweisung, die das aufheben koennte.
    assert [w for w in inhalt if w[0] == "admin"] == [["admin", "off"]]


def _abschnitt(text: str, kopf: str) -> str:
    """Von der Ueberschrift ``kopf`` bis zur naechsten Ueberschrift gleicher oder hoeherer Ebene.

    Zeilen in einem Codeblock zaehlen nicht: Dort ist "# ..." ein PowerShell-Kommentar.
    """
    zeilen = text.split(chr(10))
    anfaenge = [i for i, z in enumerate(zeilen) if z.startswith(kopf)]
    assert len(anfaenge) == 1, (kopf, anfaenge)
    ebene = len(kopf) - len(kopf.lstrip("#"))
    naechste = re.compile(r"#{1," + str(ebene) + r"} ")
    im_code = False
    for i in range(anfaenge[0] + 1, len(zeilen)):
        if zeilen[i].lstrip().startswith("```"):
            im_code = not im_code
        elif not im_code and naechste.match(zeilen[i]):
            return chr(10).join(zeilen[anfaenge[0]:i])
    return chr(10).join(zeilen[anfaenge[0]:])


def test_gegenprobe_der_abschnittssuche():
    text = chr(10).join(["# A", "## Schritt 1", "```powershell", "# Kommentar", "x", "```",
                         "### 1.1 Teil", "y", "## Schritt 2", "z"])
    assert _abschnitt(text, "## Schritt 1").split(chr(10))[-1] == "y"
    assert _abschnitt(text, "### 1.1").split(chr(10)) == ["### 1.1 Teil", "y"]
    assert _abschnitt(text, "## Schritt 2").split(chr(10)) == ["## Schritt 2", "z"]


def _codebloecke(text: str) -> list[str]:
    return re.findall(r"```powershell\n(.*?)```", text, re.DOTALL)


def test_doku_startet_caddy_neu_statt_neu_zu_laden():
    text = _text(DOKU)
    # Ohne Admin-Schnittstelle scheitert jedes reload; "bluemap reload" ist etwas anderes.
    assert not re.search(r"caddy(\.exe)?\s+reload", text, re.IGNORECASE)
    assert "`reload`" not in text
    schritt = _abschnitt(text, "### 4. Caddy")
    neustart = NSSM + " restart caddy"
    bloecke = [b for b in _codebloecke(schritt) if neustart in b]
    assert len(bloecke) == 1
    block = bloecke[0]
    # Erst pruefen, dann kopieren und neu starten - und nur, wenn die Pruefung bestanden hat.
    assert block.index("caddy.exe validate --config $neu") < block.index("if ($LASTEXITCODE -eq 0) {")
    assert block.index("if ($LASTEXITCODE -eq 0) {") < block.index(neustart)
    assert "-LocalPort 2019" in block
    assert "admin off" in schritt
    # Schritt 5 (Dienst) nennt denselben Weg.
    assert neustart in _abschnitt(text, "## Schritt 5")


# nssm.exe ist die Dienst-exe von caddy; sie liegt im gesperrten Caddy-Ordner.
NSSM = CADDY_VORGABE + BS + "nssm.exe"
_NSSM_AUFRUF = re.compile(r"nssm(?:\.exe)?\s+(install|set|start|stop|restart|remove|edit|get"
                          r"|status|rotate|pause|continue)\b", re.IGNORECASE)


def _nssm_aufrufe(text: str, vorne: str) -> list[str]:
    """Jeder Aufruf von nssm: der Unterbefehl, wenn der volle Pfad davorsteht, sonst die
    Fundstelle mit 30 Zeichen davor."""
    ordner = vorne[:-len("nssm.exe")]
    assert vorne.endswith(BS + "nssm.exe") and ordner
    aus = []
    for treffer in _NSSM_AUFRUF.finditer(text):
        anfang = treffer.start()
        if text[anfang - len(ordner):anfang] == ordner and re.match(r"nssm\.exe\s", treffer.group(0)):
            aus.append(treffer.group(1))
        else:
            aus.append("OHNE PFAD: " + text[max(0, anfang - 30):treffer.end()])
    return aus


def test_gegenprobe_der_nssm_suche():
    probe = ("a nssm restart caddy b; `NSSM.exe start caddy`; " + NSSM + " set caddy x; "
             "C:" + BS + "tools" + BS + "nssm.exe stop caddy; nssm.exe` nach")
    gefunden = _nssm_aufrufe(probe, NSSM)
    assert [g.startswith("OHNE PFAD") for g in gefunden] == [True, True, False, True]
    assert gefunden[2] == "set"


def test_jeder_nssm_aufruf_nennt_den_vollen_pfad():
    """Fund R2-betrieb-4: Ohne Pfad kaeme nssm aus dem PATH - in einer Admin-PowerShell, und
    womoeglich aus einem Ordner, den jedes Konto aendern darf. Mit vollem Pfad laeuft genau
    die nssm.exe im gesperrten Caddy-Ordner."""
    doku = _nssm_aufrufe(_text(DOKU), NSSM)
    assert doku == ["restart", "install", "set", "set", "start", "stop", "remove", "restart",
                    "restart", "restart"], doku
    assert _nssm_aufrufe(_text(CADDY), NSSM) == ["restart"]
    assert _nssm_aufrufe(_text(INSTALLATION), "$CaddyOrdner" + BS + "nssm.exe") == ["restart"]
    # Schritt 5 richtet den Dienst aus dem Caddy-Ordner ein - und zeigt, wo er hinzeigt.
    dienst = _abschnitt(_text(DOKU), "## Schritt 5")
    einrichten = _block_mit(_codebloecke(dienst), NSSM + " install caddy")
    assert einrichten.split(chr(10))[1] == (NSSM + ' install caddy "' + CADDY_VORGABE + BS
                                            + 'caddy.exe" run --config "' + CADDY_VORGABE + BS
                                            + 'Caddyfile"')
    assert '(Get-CimInstance Win32_Service -Filter "Name=' + "'caddy'" + '").PathName' in einrichten


def test_installation_startet_caddy_neu_statt_neu_zu_laden():
    """Fund N-betrieb-4: Die Schlusszeile der Installation sagte noch "Caddy neu laden"."""
    zeilen = [z for z in _text(INSTALLATION).splitlines() if re.search("caddy", z, re.IGNORECASE)]
    assert zeilen
    for zeile in zeilen:
        assert not re.search(r"reload|neu\s*(zu\s+)?(ge)?lad|nachlad", zeile, re.IGNORECASE), zeile
    schluss = [z for z in zeilen if "Fertig." in z]
    assert len(schluss) == 1
    for teil in ("Caddy neu starten", "Spielerseite Schritt 4", "validate",
                 "$CaddyOrdner" + BS + "nssm.exe restart caddy"):
        assert teil in schluss[0], teil
    # Der genannte Schritt der Doku startet Caddy neu.
    assert NSSM + " restart caddy" in _abschnitt(_text(DOKU), "### 4. Caddy")


def _block_mit(bloecke: list[str], merkmal: str) -> str:
    gefunden = [b for b in bloecke if merkmal in b]
    assert len(gefunden) == 1, merkmal
    return gefunden[0]


def test_doku_stellt_die_karte_ein():
    """Seit 01.12.2026 stellt der Manager BlueMap selbst ein (app/services/bluemap_service.py,
    Verhalten in tests/test_bluemap_service.py). Die Doku sagt, was er tut, wie man es
    abschaltet und wie man nach dem Start prueft. Fort ist die fruehere Auswahl der Karten
    nach dem DATEINAMEN - sie haette alle sechs verworfen, denn auf Paper heisst die Karte
    von altfurt <level-name>_freimarken_altfurt.conf (Bericht vom 01.12.2026)."""
    schritt = _abschnitt(_text(DOKU), "### 6. Karte")
    flach = " ".join(schritt.split())
    for satz in ("**Das macht der Manager selbst**",
                 "`deploy" + BS + "bluemap" + BS + "karte.yml`",
                 "`data" + BS + "logs" + BS + "bluemap-einrichtung.log`",
                 "`MCSM_BLUEMAP_EINRICHTEN=false`",
                 "Der Manager wählt darum nach der Zeile `dimension:`.",
                 "`live-player-markers` bleibt `true`.",
                 "`skin-download` bleibt `true`",
                 "`use-cookies: false`",
                 "`hide-different-world: true`"):
        assert satz in flach, satz
    assert "$behalten" not in schritt and "Copy-Item" not in schritt
    # Der Schalter der Doku ist der Schalter des Managers (env_prefix MCSM_).
    einstellungen = (WURZEL / "app" / "core" / "config.py").read_text(encoding="utf-8")
    assert "    bluemap_einrichten: bool = True" in einstellungen
    assert 'env_prefix="MCSM_"' in einstellungen
    # Pruefen nach dem Start: settings.json traegt beide Einstellungen, die Leiste wird
    # ausgeliefert, BlueMap lauscht nur lokal.
    pruefen = _block_mit(_codebloecke(schritt), "settings.json")
    assert r"""-match '"useCookies"\s*:\s*false'""" in pruefen
    assert r"-match 'freimarken-hinweis\.js'" in pruefen
    assert "/karte/" + HINWEIS.name + " -UseBasicParsing" in pruefen
    assert "Get-NetTCPConnection -LocalPort 8100 -State Listen" in pruefen
    assert "bluemap-einrichtung.log -Tail" in pruefen
    assert HINWEIS.is_file()
    # Skins an (28.11.2026): die Kopfbilder bleiben liegen, die Datenschutzerklaerung nennt sie.
    assert "playerheads" not in "".join(b for b in _codebloecke(schritt) if "Remove-Item" in b)

def test_hinweisleiste_der_karte():
    """Fund datenschutz/S5: Impressum, Datenschutz und Mojang-Hinweis auch unter /karte/."""
    roh = HINWEIS.read_bytes()
    assert b"\r" not in roh and all(b < 128 for b in roh)
    # Ohne Kommentarzeilen - die beschreiben, was die Datei NICHT tut.
    code = chr(10).join(z for z in roh.decode("ascii").splitlines() if not z.lstrip().startswith("//"))
    assert '{ text: "Impressum", ziel: "' + IMPRESSUM + '" }' in code
    assert '{ text: "Datenschutz", ziel: "/datenschutz" }' in code
    assert 'var SATZ = "Nicht von Mojang oder Microsoft betrieben.";' in code
    assert "satz.textContent = SATZ;" in code
    assert "verweis.textContent = VERWEISE[i].text;" in code
    assert "verweis.href = VERWEISE[i].ziel;" in code
    # Nur Elemente mit reinem Text; nichts nachladen, nichts im Browser ablegen.
    for wort in ("innerHTML", "outerHTML", "insertAdjacentHTML", "document.write", "cookie",
                 "localStorage", "sessionStorage", "indexedDB", "fetch", "XMLHttpRequest",
                 "WebSocket", "sendBeacon", "import", "eval", ".src", "createElement(\"script",
                 "createElement(\"link", "createElement(\"img", "createElement(\"iframe"):
        assert wort.lower() not in code.lower(), wort
    # Keine Adresse ausser der des Impressums - auch keine ohne Schema (//host/...).
    assert re.findall(r"(?:[A-Za-z][A-Za-z0-9+.-]*:)?//[^\s\"'`)]+", code) == []


def test_neue_ps1_dateien_sind_ascii_mit_lf():
    # Windows PowerShell 5.1 liest eine Datei ohne BOM als ANSI; ein Umlaut kaeme verdreht an.
    for pfad in NEUE_PS1 + GEAENDERTE_PS1:
        roh = pfad.read_bytes()
        assert b"\r" not in roh, pfad.name
        assert all(b < 128 for b in roh), pfad.name


# --- Die Leseliste kommt aus derselben Datei -------------------------------------------------

def test_skript_liest_die_leseliste_aus_derselben_datei_wie_python():
    text = _text(EINRICHTEN)
    datei = _join(text, "leselisteDatei", "repoWurzel")
    assert _aufgeloest(datei) == lesrechte.DATEI.resolve()
    assert len(re.findall(r"Lies-Leseliste -Datei \$leselisteDatei\b", text)) == 1
    assert len(re.findall(r"^\s*\$leseliste\s*=", text, re.MULTILINE)) == 1
    # Ebenso die Liste der eigenen Tabellen: dieselbe Datei wie eigene_tabellen.py.
    liste = _join(text, "tabellenlisteDatei", "repoWurzel")
    assert _aufgeloest(liste) == eigene_tabellen.DATEI.resolve()
    assert len(re.findall(r"Lies-Tabellenliste -Datei \$tabellenlisteDatei\b", text)) == 1
    assert len(re.findall(r"^\s*\$tabellenliste\s*=", text, re.MULTILINE)) == 1
    for name in ("Baue-Einrichtung", "Erwartete-Rechte"):
        aufrufe = [z for z in text.splitlines() if name in z and not z.lstrip().startswith("#")]
        assert aufrufe and all("-Eigenrechte $eigenrechte" in z for z in aufrufe), aufrufe
    assert len(re.findall(r"\$eigenrechte = Eigene-Rechte -Tabellenliste \$tabellenliste "
                          r"-Rolle \$rolle\.Rolle$", text, re.MULTILINE)) == 1
    # Jeder Baustein, der Rechte baut oder prueft, bekommt genau diese Liste.
    for name in ("Baue-Einrichtung", "Erwartete-Rechte", "Baue-Anmeldeprobe"):
        aufrufe = [z for z in text.splitlines() if name in z and not z.lstrip().startswith("#")]
        assert aufrufe, name
        assert all("-Leseliste $leseliste " in z for z in aufrufe), aufrufe
    assert _wert(text, r'^\. \(Join-Path \$PSScriptRoot "([^"]+)"\)$') == BAUSTEINE.name
    # Kein zweiter Weg zu einer Liste: JSON liest nur Lies-Leseliste.
    assert "ConvertFrom-Json" not in text
    assert _text(BAUSTEINE).count("ConvertFrom-Json") == 1


def _wort_kommt_vor(wort: str, text: str) -> bool:
    muster = r"(?<![A-Za-z0-9_])" + re.escape(wort) + r"(?![A-Za-z0-9_])"
    return re.search(muster, text, re.IGNORECASE) is not None


def test_keine_zweite_liste_in_den_skripten():
    tabellen = set(lesrechte.lade()) | set(eigene_tabellen.lade()) | {
        "abholfach", "blockbuch", "kistenshop", "kistenshop_freigabe", "ladenmiete", "buchungen",
        "goldbuchungen"}
    for pfad in (EINRICHTEN, BAUSTEINE):
        text = _text(pfad)
        genannt = sorted(t for t in tabellen if _wort_kommt_vor(t, text))
        assert genannt == [], pfad.name + " nennt Tabellen selbst: " + ", ".join(genannt)


def test_gegenprobe_der_wortsuche():
    assert _wort_kommt_vor("kassen", "GRANT SELECT ON `freimarken`.`kassen` TO x")
    assert _wort_kommt_vor("team", "FROM TEAM")
    assert not _wort_kommt_vor("team", "die Teamliste")
    assert not _wort_kommt_vor("kassen", "goldkassen")


# --- Verhalten der Bausteine, in einer PowerShell gemessen -----------------------------------

TREIBER = r"""
param([string]$Eingabe, [string]$Ausgabe)
$ErrorActionPreference = "Stop"
$e = (Get-Content -LiteralPath $Eingabe -Raw -Encoding UTF8) | ConvertFrom-Json
. $e.bausteine
$SPIEL = @("freimarken", "freimarken_test")
$EIGEN = @("spielerseite", "spielerseite_test")
$aus = [ordered]@{}

$liste = Lies-Leseliste -Datei $e.leseliste
$lp = [ordered]@{}
foreach ($t in $liste.Keys) { $lp[$t] = @($liste[$t]) }
$aus["leseliste"] = $lp

$urteile = New-Object 'System.Collections.Generic.List[string]'
foreach ($datei in @($e.kaputte_listen)) {
    try { $null = Lies-Leseliste -Datei $datei; $urteile.Add("angenommen") }
    catch { $urteile.Add("abgewiesen") }
}
$aus["kaputte_listen"] = @($urteile.ToArray())

$tl = Lies-Tabellenliste -Datei $e.tabellenliste
$tp = [ordered]@{}
foreach ($t in $tl.Keys) {
    $tp[$t] = [ordered]@{ schreiber = $tl[$t].Schreiber; manager_liest = $tl[$t].ManagerLiest
                          spalten = @($tl[$t].Spalten) }
}
$aus["tabellenliste"] = $tp
$urteile2 = New-Object 'System.Collections.Generic.List[string]'
foreach ($datei in @($e.kaputte_tabellenlisten)) {
    try { $null = Lies-Tabellenliste -Datei $datei; $urteile2.Add("angenommen") }
    catch { $urteile2.Add("abgewiesen") }
}
$aus["kaputte_tabellenlisten"] = @($urteile2.ToArray())
$rs = Eigene-Rechte -Tabellenliste $tl -Rolle "seite"
$rm = Eigene-Rechte -Tabellenliste $tl -Rolle "manager"
$er = [ordered]@{ seite = [ordered]@{}; manager = [ordered]@{} }
foreach ($t in $rs.Keys) { $er["seite"][$t] = @($rs[$t]) }
foreach ($t in $rm.Keys) { $er["manager"][$t] = @($rm[$t]) }
$aus["eigenrechte"] = $er
$aus["eigenrechte_fremde_rolle"] = @(foreach ($r in @("plugin", "Seite", "")) {
    try { $null = Eigene-Rechte -Tabellenliste $tl -Rolle $r; "angenommen" } catch { "abgewiesen" }
})
$aus["rechte_geprueft"] = @(foreach ($r in @($e.rechte_proben)) {
    $versuch = [ordered]@{ boese = @($r) }
    try {
        $null = Baue-Einrichtung -Benutzer "spielerseite" -Leseliste $liste -Konten @(Baue-Konten -Spielschemata $SPIEL -EigeneSchemata $EIGEN) -EigeneSchemata $EIGEN -Eigenrechte $versuch -Kennwort $e.kennwort -Vorhanden (Lies-Spaltenbestand -Zeilen @())
        "angenommen"
    } catch { "abgewiesen" }
})

$bestand = Lies-Spaltenbestand -Zeilen @($e.spalten)
$konten = @(Baue-Konten -Spielschemata $SPIEL -EigeneSchemata $EIGEN -LanMuster $e.lan)
$aus["konten"] = @($konten | ForEach-Object { $_.Rechner })
$gemeinsam = @{ Benutzer = "spielerseite"; Leseliste = $liste; Konten = $konten
                EigeneSchemata = $EIGEN; Kennwort = $e.kennwort; Eigenrechte = $rs }
$plan = Baue-Einrichtung @gemeinsam -Vorhanden $bestand
$aus["saetze"] = @($plan.Saetze)
$aus["fehlt"] = @($plan.Fehlt)
$aus["normalisiert"] = @(foreach ($s in $plan.Saetze) {
    $n = Normalisiere-Grant -Zeile $s
    if ($null -eq $n) { "-" } else { $n }
})

$luecke = Lies-Spaltenbestand -Zeilen @($e.spalten_luecke)
$plan2 = Baue-Einrichtung @gemeinsam -Vorhanden $luecke
$aus["saetze_luecke"] = @($plan2.Saetze)
$aus["fehlt_luecke"] = @($plan2.Fehlt)
$aus["spielschema_fehlt"] = @(Fehlt-ImSpielschema -Leseliste $liste -Spielschemata $SPIEL -EigeneSchemata $EIGEN -Vorhanden $bestand)
$aus["spielschema_fehlt_luecke"] = @(Fehlt-ImSpielschema -Leseliste $liste -Spielschemata $SPIEL -EigeneSchemata $EIGEN -Vorhanden $luecke)
$aus["anmeldeprobe"] = @(Baue-Anmeldeprobe -Leseliste $liste -Spielschemata $SPIEL `
                                            -Vorhanden $luecke -Tabellenliste $tl `
                                            -Eigenrechte $rs -EigeneSchemata $EIGEN)

$erwartet = [ordered]@{}
foreach ($k in $konten) { $erwartet[$k.Rechner] = @(Erwartete-Rechte -Leseliste $liste -Konto $k -Eigenrechte $rs) }
$aus["erwartet"] = $erwartet

# Das Konto des Managers: ohne Spielschemata, ohne CREATE - auf eine fehlende Tabelle kein
# Recht, sondern eine Zeile in Fehlt.
$mkonten = @(Baue-Konten -Spielschemata @() -EigeneSchemata $EIGEN -LanMuster $e.lan)
$mgemeinsam = @{ Benutzer = "spielerseite_manager"; Leseliste = $liste; Konten = $mkonten
                 EigeneSchemata = $EIGEN; Kennwort = $e.kennwort; Eigenrechte = $rm }
$mplan = Baue-Einrichtung @mgemeinsam -Vorhanden $bestand
$aus["manager_saetze"] = @($mplan.Saetze)
$aus["manager_fehlt"] = @($mplan.Fehlt)
$mplan2 = Baue-Einrichtung @mgemeinsam -Vorhanden $luecke
$aus["manager_saetze_luecke"] = @($mplan2.Saetze)
$aus["manager_fehlt_luecke"] = @($mplan2.Fehlt)
$merwartet = [ordered]@{}
foreach ($k in $mkonten) { $merwartet[$k.Rechner] = @(Erwartete-Rechte -Leseliste $liste -Konto $k -Eigenrechte $rm) }
$aus["manager_erwartet"] = $merwartet
$aus["manager_normalisiert"] = @(foreach ($s in $mplan.Saetze) {
    $n = Normalisiere-Grant -Zeile $s
    if ($null -eq $n) { "-" } else { $n }
})
$aus["manager_anmeldeprobe"] = @(Baue-Anmeldeprobe -Leseliste $liste -Spielschemata @() `
                                                    -Vorhanden $luecke -Tabellenliste $tl `
                                                    -Eigenrechte $rm -EigeneSchemata $EIGEN)
$mzugang = Baue-Zugangsinhalt -Benutzer "spielerseite_manager" -Kennwort $e.kennwort `
                              -EigeneSchemata $EIGEN -Rechner "PROBE-PC"
$aus["manager_zugang"] = $mzugang
$aus["normalisiert_folge"] = @(foreach ($z in @($e.folgen)) { Normalisiere-Grant -Zeile $z })

$vergleich = [ordered]@{}
foreach ($p in $e.grants.PSObject.Properties) {
    $vergleich[$p.Name] = @(Vergleiche-Rechte -Erwartet $erwartet["localhost"] -Zeilen @($p.Value))
}
$aus["vergleich"] = $vergleich
$aus["spaltenabfrage"] = Baue-Spaltenabfrage -Schemata ($SPIEL + $EIGEN)

$zugang = Baue-Zugangsinhalt -Benutzer "spielerseite" -Kennwort $e.kennwort `
                             -EigeneSchemata $EIGEN -Rechner "PROBE-PC"
$aus["zugang"] = $zugang
$werte = Lies-Properties -Zeilen @($zugang.Split([char]10))
$zw = [ordered]@{}
foreach ($k in @("url", "url.test", "url.test.netz", "benutzer", "passwort")) {
    $zw[$k] = $werte[$k]
}
$aus["zugang_werte"] = $zw
$aus["kennwoerter"] = @(1..3 | ForEach-Object { Neues-Kennwort })
$aus["kennwortform"] = @(foreach ($k in @($e.kennwort_proben)) { [bool](Test-KennwortForm $k) })

$syntax = [ordered]@{}
foreach ($datei in @($e.pruefdateien)) {
    $tok = $null; $err = $null
    [void][System.Management.Automation.Language.Parser]::ParseFile($datei, [ref]$tok, [ref]$err)
    $syntax[$datei] = @($err).Count
}
$aus["syntax"] = $syntax
$P = [System.Management.Automation.Language.Parser]
$tok = $null; $err = $null
[void]$P::ParseInput('function f { if ($true) {', [ref]$tok, [ref]$err)
$aus["syntax_kaputt"] = @($err).Count

$tok = $null; $err = $null
$ast = $P::ParseFile($e.bausteine, [ref]$tok, [ref]$err)
$aus["oberste_ebene"] = @($ast.EndBlock.Statements | ForEach-Object { $_.GetType().Name })
$aus["bausteine_ohne_rahmen"] = ($null -eq $ast.ParamBlock) -and
    ($null -eq $ast.BeginBlock) -and ($null -eq $ast.ProcessBlock)

$tok = $null; $err = $null
$ast = $P::ParseFile($e.update, [ref]$tok, [ref]$err)
$istBefehl = { param($knoten) $knoten -is [System.Management.Automation.Language.CommandAst] }
$befehle = $ast.FindAll($istBefehl, $true)
$gefunden = New-Object 'System.Collections.Generic.List[object]'
foreach ($b in $befehle) {
    if ($b.Extent.Text -notmatch 'spielerseite') { continue }
    $bewacht = $false
    $oben = $b.Parent
    while ($null -ne $oben) {
        if ($oben -is [System.Management.Automation.Language.IfStatementAst]) {
            foreach ($zweig in $oben.Clauses) {
                if ($zweig.Item1.Extent.Text -eq '$null -ne $spielerseiteTask' -and
                    $b.Extent.StartOffset -ge $zweig.Item2.Extent.StartOffset -and
                    $b.Extent.EndOffset -le $zweig.Item2.Extent.EndOffset) { $bewacht = $true }
            }
        }
        $oben = $oben.Parent
    }
    $gefunden.Add([ordered]@{ text = $b.Extent.Text; bewacht = $bewacht
                              anfang = $b.Extent.StartOffset })
}
$aus["update"] = @($gefunden.ToArray())

# Fruehere Konten: Hostabfrage, fremde Rechner mit und ohne LAN-Konto, Schlusspruefung.
$aus["hostabfrage"] = Baue-Hostabfrage -Benutzer "spielerseite"
$aus["hostabfrage_fremder_name"] = @(foreach ($n in @("spielerseite' OR '1'='1", "Spielerseite", "")) {
    try { $null = Baue-Hostabfrage -Benutzer $n; "angenommen" } catch { "abgewiesen" }
})
$ohneNetz = @(Baue-Konten -Spielschemata $SPIEL -EigeneSchemata $EIGEN -LanMuster "")
$fremd = [ordered]@{}
foreach ($p in $e.hosts.PSObject.Properties) {
    $fremd[$p.Name] = [ordered]@{
        mit_netz  = @(Fremde-Hosts -Hosts @($p.Value) -Konten $konten)
        ohne_netz = @(Fremde-Hosts -Hosts @($p.Value) -Konten $ohneNetz)
        pruefung  = @(Pruefe-Kontenliste -Benutzer "spielerseite" -Hosts @($p.Value) -Konten $konten)
    }
}
$aus["fremde"] = $fremd
# Gibt der Client nur eine Zeile aus, kommt sie als String an, nicht als Liste.
$aus["fremde_eine_zeile"] = @(Fremde-Hosts -Hosts $e.ein_host -Konten $ohneNetz)
$plan3 = Baue-Einrichtung @gemeinsam -Vorhanden $bestand -Fremde @($e.fremde)
$aus["saetze_fremd"] = @($plan3.Saetze)
$aus["unbildbar"] = @($plan3.Unbildbar)
$aus["unbildbar_ohne_fremde"] = @($plan.Unbildbar)

# Netz der Standardroute, mit nachgebauten Routen (Metriken wie bei MSFT_NetRoute typisiert).
$routen = [ordered]@{}
foreach ($p in $e.routen.PSObject.Properties) {
    $objekte = @(@($p.Value) | ForEach-Object {
        [pscustomobject]@{ InterfaceIndex = [int]$_.i; RouteMetric = [uint16]$_.rm
                           InterfaceMetric = [uint32]$_.im } })
    $routen[$p.Name] = Waehle-Standardroute -Routen $objekte
}
$aus["routen"] = $routen
$einzeln = [pscustomobject]@{ InterfaceIndex = 4; RouteMetric = [uint16]0; InterfaceMetric = [uint32]25 }
$aus["route_einzeln"] = Waehle-Standardroute -Routen $einzeln
$muster = [ordered]@{}
foreach ($p in $e.adressen.PSObject.Properties) {
    $muster[$p.Name] = Bilde-LanMuster -Adressen @($p.Value)
}
$aus["lanmuster"] = $muster

($aus | ConvertTo-Json -Depth 8) | Set-Content -LiteralPath $Ausgabe -Encoding UTF8
"""


def _powershell() -> str:
    windows = Path(os.environ.get("WINDIR", "C:" + BS + "Windows"))
    kandidat = windows / "System32" / "WindowsPowerShell" / "v1.0" / "powershell.exe"
    if kandidat.is_file():
        return str(kandidat)
    gefunden = shutil.which("powershell")
    if gefunden:
        return gefunden
    pytest.skip("Keine Windows PowerShell - die Betriebsskripte laufen nur unter Windows")


def _spaltenzeilen(liste: dict[str, tuple[str, ...]]) -> list[str]:
    zeilen = []
    for schema in SPIEL:
        for tabelle, spalten in liste.items():
            zeilen.extend(schema + "\t" + tabelle + "\t" + s for s in spalten)
        # Gibt es im Schema, steht nicht in der Liste - darf nie ein Recht bekommen.
        zeilen.append(schema + "\tabholfach\tid")
        zeilen.append(schema + "\tstrafen\tvon_wem")
    # Die eigenen Schemata, so, wie die Seite sie angelegt hat.
    for schema in EIGEN:
        for tabelle, eintrag in eigene_tabellen.lade().items():
            zeilen.extend(schema + "\t" + tabelle + "\t" + s for s in eintrag.spalten)
    return zeilen


# Die Rechte je eigener Tabelle - unabhaengig von PowerShell aus der Python-Regel.
RECHTE_SEITE = eigene_tabellen.rechte(eigene_tabellen.lade(), "seite")
RECHTE_MANAGER = eigene_tabellen.rechte(eigene_tabellen.lade(), "manager")
# In der Folge, in der MariaDB sie zeigt (gemessen: SELECT, INSERT, UPDATE, DELETE, CREATE).
_FOLGE = ("SELECT", "INSERT", "UPDATE", "DELETE", "CREATE")


def _als_mariadb(rechte) -> str:
    return ", ".join(r for r in _FOLGE if r in rechte)


AN = " TO " + BT + "spielerseite" + BT + "@" + BT + "localhost" + BT


def _grant(rechte: str, ziel: str) -> str:
    return "GRANT " + rechte + " ON " + ziel + AN


def _show_grants(liste: dict[str, tuple[str, ...]]) -> list[str]:
    """So zeigt MariaDB die Rechte von 'spielerseite'@'localhost', wenn alles stimmt."""
    zeilen = [_grant("USAGE", "*.*") + " IDENTIFIED BY PASSWORD '" + HASH + "'"]
    for schema in EIGEN:
        for tabelle, rechte in RECHTE_SEITE.items():
            zeilen.append(_grant(_als_mariadb(rechte), _ziel(schema, tabelle)))
    for schema in SPIEL:
        for tabelle, spalten in liste.items():
            # Die Spalten in umgekehrter Folge: Die Pruefung darf nicht an der Reihenfolge haengen.
            spaltentext = ", ".join(BT + s + BT for s in reversed(spalten))
            zeilen.append(_grant("SELECT (" + spaltentext + ")", _ziel(schema, tabelle)))
    return zeilen


def _ziel(schema: str, tabelle: str) -> str:
    return BT + schema + BT + "." + BT + tabelle + BT


def _spalten(namen) -> str:
    return "SELECT (" + ", ".join(BT + s + BT for s in namen) + ")"


def _szenarien(liste: dict[str, tuple[str, ...]]) -> dict[str, tuple[list[str], int]]:
    """Name -> (SHOW-GRANTS-Zeilen, erwartete Zahl der Abweichungen)."""
    gut = _show_grants(liste)
    strafen = gut.index(_grant(_spalten(reversed(liste["strafen"])), _ziel("freimarken", "strafen")))
    team_test = next(i for i, z in enumerate(gut) if _ziel("freimarken_test", "team") in z)
    team = next(i for i, z in enumerate(gut) if _ziel("freimarken", "team") + " " in z)
    stand_test = gut.index(_grant(_als_mariadb(RECHTE_SEITE["schema_stand"]),
                                  _ziel("spielerseite_test", "schema_stand")))
    sortiment = gut.index(_grant(_als_mariadb(RECHTE_SEITE["shop_sortiment"]),
                                 _ziel("spielerseite", "shop_sortiment")))

    def ersetze(index: int, zeile: str) -> list[str]:
        kopie = list(gut)
        kopie[index] = zeile
        return kopie

    weniger = _grant(_spalten(list(liste["strafen"])[1:]), _ziel("freimarken", "strafen"))
    global_ = _grant("SELECT", "*.*") + " IDENTIFIED BY PASSWORD '" + HASH + "'"
    # Was die Seite vor dem Shop hatte: alles auf das ganze Schema.
    altes_schema = _grant("ALL PRIVILEGES", BT + "spielerseite" + BS + "_test" + BT + ".*")
    return {
        "gleich": (gut, 0),
        "zeilen_vertauscht": (list(reversed(gut)), 0),
        "rechte_vertauscht": (ersetze(stand_test, _grant("CREATE, DELETE, SELECT, UPDATE, INSERT",
                                                         _ziel("spielerseite_test",
                                                               "schema_stand"))), 0),
        "spalte_fehlt": (ersetze(strafen, weniger), 2),
        "tabelle_zu_viel": (gut + [_grant(_spalten(["id"]), _ziel("freimarken", "abholfach"))], 1),
        "tabelle_fehlt": ([z for i, z in enumerate(gut) if i != team_test], 1),
        "grant_option": (ersetze(team, gut[team] + " WITH GRANT OPTION"), 2),
        "global": (ersetze(0, global_), 2),
        "altes_schemarecht": (gut + [altes_schema], 1),
        "seite_schreibt_beim_manager": (ersetze(sortiment, _grant(
            "SELECT, INSERT, UPDATE, DELETE, CREATE", _ziel("spielerseite", "shop_sortiment"))), 2),
        "ohne_create": (ersetze(stand_test, _grant("SELECT, INSERT, UPDATE, DELETE",
                                                   _ziel("spielerseite_test", "schema_stand"))), 2),
        "ganze_tabelle": (ersetze(strafen, _grant("SELECT", _ziel("freimarken", "strafen"))), 2),
        "unlesbar": (gut + ["GRANT " + BT + "rolle" + BT + AN], 1),
    }


KENNWORT_PROBEN = [
    (KENNWORT, True),
    ("kurz-0001", False),
    ("mit'Anfuehrung-0123456789ab", False),
    ("mit Leerzeichen-0123456789ab", False),
    ("Zeilenumbruch-am-Ende-01234" + chr(10), False),
]

# Rechner aus "SELECT Host FROM mysql.user" -> (Zeilen, fremd bei Konten mit LAN-Konto,
# fremd bei Konten ohne LAN-Konto, also nach -OhneNetz).
ALTES_NETZ = "192.168.178.%"
HOSTS = {
    "nur_die_eigenen": (["localhost", LAN], [], [LAN]),
    "altes_netz": (["localhost", LAN, ALTES_NETZ], [ALTES_NETZ], [LAN, ALTES_NETZ]),
    # Kein Trim, kein Ueberspringen, ordinal: jede dieser Gestalten ist ein eigenes Konto.
    "ungewoehnlich": (["%", "localhost", "", "LOCALHOST", LAN + " ", "127.0.0.1"],
                      ["%", "", "LOCALHOST", LAN + " ", "127.0.0.1"],
                      ["%", "", "LOCALHOST", LAN + " ", "127.0.0.1"]),
    "doppelt": ([ALTES_NETZ, "localhost", ALTES_NETZ], [ALTES_NETZ], [ALTES_NETZ]),
    "keine": ([], [], []),
}
# Rechner frueherer Konten fuer Baue-Einrichtung: zwei lassen sich sicher benennen.
FREMDE = [ALTES_NETZ, "%", "127.0.0.1", "", "LOCALHOST"]
# Standardrouten (InterfaceIndex, RouteMetric, InterfaceMetric) -> gewaehlter Index. Jeder
# Fall trennt die Summe von genau einem falschen Weg: der Aufzaehlungsfolge, der
# InterfaceMetric allein, der RouteMetric allein.
ROUTEN = {
    "erste_ist_nicht_die_beste": ([(5, 0, 50), (9, 0, 25)], 9),
    "summe_statt_schnittstelle": ([(3, 100, 5), (4, 0, 25)], 4),
    "summe_statt_route": ([(6, 0, 100), (7, 10, 5)], 7),
    "gleichstand_nimmt_die_erste": ([(2, 0, 10), (8, 5, 5)], 2),
    "keine": ([], None),
}
ADRESSEN = {
    "privat_hinter_apipa": (["169.254.10.20", "192.168.178.20"], "192.168.178.%"),
    "zehner_netz": (["10.1.2.3"], "10.1.2.%"),
    "erste_private": (["10.8.0.2", "192.168.1.5"], "10.8.0.%"),
    "nicht_privat": (["172.20.0.5", "203.0.113.7"], ""),
    "keine": ([], ""),
}


@pytest.fixture(scope="module")
def gemessen(tmp_path_factory: pytest.TempPathFactory) -> dict:
    ordner = tmp_path_factory.mktemp("betrieb")
    liste = lesrechte.lade()
    kaputt = [
        {"tabellen": {"Kassen": ["mark"]}},
        {"tabellen": {"kassen": ["mark", "mark"]}},
        {"tabellen": {"kassen": "mark"}},
        {"tabellen": {}},
        {"tabellen": {"kassen": ["ma;rk"]}},
    ]
    kaputte_dateien = []
    for nummer, inhalt in enumerate(kaputt):
        datei = ordner / ("kaputt" + str(nummer) + ".json")
        datei.write_text(json.dumps(inhalt), encoding="utf-8", newline=chr(10))
        kaputte_dateien.append(str(datei))
    # Eine Luecke im Spielschema und eine in den eigenen Schemata (die Seite hat
    # spielerseite_test.bestellstand noch nicht angelegt).
    luecke = [z for z in _spaltenzeilen(liste)
              if not z.startswith("freimarken_test\tteam\t") and z != "freimarken\tkassen\tmark"
              and not z.startswith("spielerseite_test\tbestellstand\t")]
    kaputte_tabellen = [
        {"tabellen": {}},
        {"tabellen": {"Gross": {"schreiber": "seite", "spalten": ["a"]}}},
        {"tabellen": {"t": {"schreiber": "plugin", "spalten": ["a"]}}},
        {"tabellen": {"t": {"schreiber": "seite", "spalten": ["a", "a"]}}},
        {"tabellen": {"t": {"schreiber": "seite", "spalten": "a"}}},
        {"tabellen": {"t": {"schreiber": "manager", "manager_liest": True, "spalten": ["a"]}}},
        {"tabellen": {"t": {"schreiber": "seite", "spalten": ["a"], "rechte": "ALL"}}},
        {"tabellen": {"t": {"schreiber": "seite", "spalten": ["a;b"]}}},
    ]
    kaputte_tabellendateien = []
    for nummer, inhalt in enumerate(kaputte_tabellen):
        datei = ordner / ("tabellen" + str(nummer) + ".json")
        datei.write_text(json.dumps(inhalt), encoding="utf-8", newline=chr(10))
        kaputte_tabellendateien.append(str(datei))
    eingabe = {
        "bausteine": str(BAUSTEINE),
        "leseliste": str(lesrechte.DATEI),
        "kaputte_listen": kaputte_dateien,
        "tabellenliste": str(eigene_tabellen.DATEI),
        "kaputte_tabellenlisten": kaputte_tabellendateien,
        "rechte_proben": ["ALL PRIVILEGES", "SELECT; DROP", "DROP", ""],
        "folgen": ["GRANT SELECT, INSERT, CREATE ON `s`.`t` TO `u`@`h`",
                   "GRANT CREATE, SELECT, INSERT ON `s`.`t` TO `u`@`h`",
                   "GRANT ALL PRIVILEGES ON `a" + BS + BS + "_b`.* TO `u`@`h`",
                   "GRANT ALL PRIVILEGES ON `a" + BS + "_b`.* TO `u`@`h`"],
        "spalten": _spaltenzeilen(liste),
        "spalten_luecke": luecke,
        "lan": LAN,
        "kennwort": KENNWORT,
        "kennwort_proben": [p for p, _ in KENNWORT_PROBEN],
        "grants": {name: zeilen for name, (zeilen, _) in _szenarien(liste).items()},
        "pruefdateien": [str(p) for p in NEUE_PS1 + GEAENDERTE_PS1],
        "update": str(UPDATE),
        "hosts": {name: hosts for name, (hosts, _, _) in HOSTS.items()},
        "ein_host": LAN,
        "fremde": FREMDE,
        "routen": {name: [{"i": i, "rm": rm, "im": im} for i, rm, im in routen]
                   for name, (routen, _) in ROUTEN.items()},
        "adressen": {name: adressen for name, (adressen, _) in ADRESSEN.items()},
    }
    ein = ordner / "eingabe.json"
    ein.write_text(json.dumps(eingabe), encoding="utf-8", newline=chr(10))
    treiber = ordner / "treiber.ps1"
    treiber.write_text(TREIBER, encoding="utf-8", newline=chr(10))
    aus = ordner / "ausgabe.json"
    lauf = subprocess.run(
        [_powershell(), "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass",
         "-File", str(treiber), "-Eingabe", str(ein), "-Ausgabe", str(aus)],
        capture_output=True, text=True, timeout=180)
    assert lauf.returncode == 0, lauf.stdout + lauf.stderr
    ergebnis = json.loads(aus.read_text(encoding="utf-8-sig"))
    ergebnis["_liste"] = liste
    return ergebnis


def test_bausteine_tun_beim_laden_nichts(gemessen):
    # Nur Funktionen auf der obersten Ebene - sonst taete schon das Laden in der Probe etwas.
    assert gemessen["oberste_ebene"], "keine Anweisung gefunden"
    assert set(gemessen["oberste_ebene"]) == {"FunctionDefinitionAst"}
    assert gemessen["bausteine_ohne_rahmen"] is True


def test_ps1_ohne_syntaxfehler(gemessen):
    assert gemessen["syntax"] == {str(p): 0 for p in NEUE_PS1 + GEAENDERTE_PS1}
    # Gegenprobe: Der Zaehler sieht einen Fehler, wenn einer da ist.
    assert gemessen["syntax_kaputt"] > 0


def test_powershell_liest_die_leseliste_wie_python(gemessen):
    liste = gemessen["_liste"]
    assert gemessen["leseliste"] == {t: list(s) for t, s in liste.items()}
    assert list(gemessen["leseliste"]) == list(liste)


def test_kaputte_leseliste_weisen_beide_ab(gemessen, tmp_path):
    assert gemessen["kaputte_listen"] == ["abgewiesen"] * 5
    for nummer, inhalt in enumerate([
        {"tabellen": {"Kassen": ["mark"]}},
        {"tabellen": {"kassen": ["mark", "mark"]}},
        {"tabellen": {"kassen": "mark"}},
        {"tabellen": {}},
        {"tabellen": {"kassen": ["ma;rk"]}},
    ]):
        datei = tmp_path / ("k" + str(nummer) + ".json")
        datei.write_text(json.dumps(inhalt), encoding="utf-8", newline=chr(10))
        with pytest.raises(ValueError):
            lesrechte.lade(datei)


_HOST = "(?P<h>localhost|" + re.escape(LAN) + ")"
_MIT_KENNWORT = " IDENTIFIED BY '" + re.escape(KENNWORT) + "';"
_SPALTEN = r"(?P<sp>`[a-z0-9_]+`(?:, `[a-z0-9_]+`)*)"
_TABELLE = r"`(?P<s>[a-z0-9_]+)`\.`(?P<t>[a-z0-9_]+)`"
_RECHT = r"(?:SELECT|INSERT|UPDATE|DELETE|CREATE)"


def _formen(benutzer: str = "spielerseite") -> dict[str, re.Pattern]:
    konto = "'" + benutzer + "'@'" + _HOST + "'"
    return {
        "schema": re.compile(r"CREATE DATABASE IF NOT EXISTS `(?P<db>spielerseite|spielerseite_test)`"
                             r" CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"),
        "anlegen": re.compile(r"CREATE USER IF NOT EXISTS " + konto + _MIT_KENNWORT),
        "kennwort": re.compile(r"ALTER USER " + konto + _MIT_KENNWORT),
        "entziehen": re.compile(r"REVOKE ALL PRIVILEGES, GRANT OPTION FROM " + konto + ";"),
        # Je eigene Tabelle - nie ein Recht auf das ganze Schema.
        "eigen": re.compile(r"GRANT (?P<r>" + _RECHT + r"(?:, " + _RECHT + r")*) ON " + _TABELLE
                            + " TO " + konto + ";"),
        "lesen": re.compile(r"GRANT SELECT \(" + _SPALTEN + r"\) ON " + _TABELLE + " TO " + konto
                            + ";"),
        "flush": re.compile(r"FLUSH PRIVILEGES;"),
    }


_FORMEN = _formen()


def _zerlege(saetze: list[str], formen: dict[str, re.Pattern] = _FORMEN
             ) -> list[tuple[str, re.Match]]:
    ergebnis = []
    for satz in saetze:
        passend = [(n, f.fullmatch(satz)) for n, f in formen.items() if f.fullmatch(satz)]
        assert len(passend) == 1, "Satz ohne erlaubte Gestalt: " + satz.replace(KENNWORT, "***")
        ergebnis.append(passend[0])
    return ergebnis


def _lesesaetze(zerlegt) -> dict[tuple[str, str, str], set[str]]:
    lesen = {}
    for name, treffer in zerlegt:
        if name == "lesen":
            schluessel = (treffer["h"], treffer["s"], treffer["t"])
            assert schluessel not in lesen, schluessel
            lesen[schluessel] = {s.strip(BT) for s in treffer["sp"].split(", ")}
    return lesen


def test_saetze_beruehren_nur_die_leseliste(gemessen):
    liste = gemessen["_liste"]
    saetze = gemessen["saetze"]
    assert gemessen["konten"] == ["localhost", LAN]
    assert gemessen["fehlt"] == []
    zerlegt = _zerlege(saetze)

    # Lesen: genau die Leseliste, auf localhost in beiden Spielschemata, im LAN nur im
    # Probenschema - sonst keine Tabelle, keine Spalte (abholfach und strafen.von_wem
    # gibt es im Bestand, sie stehen nicht in der Liste).
    erwartet = {("localhost", s, t): set(sp) for s in SPIEL for t, sp in liste.items()}
    erwartet.update({(LAN, "freimarken_test", t): set(sp) for t, sp in liste.items()})
    assert _lesesaetze(zerlegt) == erwartet

    # Die eigenen Schemata: je Tabelle genau die Rechte der Python-Regel (eigene_tabellen.py),
    # in der Folge von MariaDB; auf localhost in beiden, im LAN nur im Probenschema.
    eigen = {(t["h"], t["s"], t["t"]): t["r"] for n, t in zerlegt if n == "eigen"}
    erwartet_eigen = {(h, s, t): _als_mariadb(r) for t, r in RECHTE_SEITE.items()
                      for h, s in (("localhost", "spielerseite"), ("localhost", "spielerseite_test"),
                                   (LAN, "spielerseite_test"))}
    assert eigen == erwartet_eigen
    assert eigen[("localhost", "spielerseite", "shop_sortiment")] == "SELECT, CREATE"
    assert eigen[("localhost", "spielerseite", "bestellungen")] == (
        "SELECT, INSERT, UPDATE, DELETE, CREATE")
    assert {t["db"] for n, t in zerlegt if n == "schema"} == set(EIGEN)

    # Reihenfolge: anlegen, Kennwort, entziehen, dann vergeben - je Konto; FLUSH zuletzt.
    for host in ("localhost", LAN):
        folge = [n for n, t in zerlegt if n not in ("schema", "flush") and t["h"] == host]
        assert folge[:3] == ["anlegen", "kennwort", "entziehen"], folge
        assert set(folge[3:]) <= {"eigen", "lesen"}
    assert [n for n, _ in zerlegt][-1] == "flush"
    assert [n for n, _ in zerlegt][:2] == ["schema", "schema"]
    zahl = 2 + 3 * 2 + len(RECHTE_SEITE) * 3 + len(liste) * 3 + 1
    assert len(saetze) == zahl


def test_saetze_und_pruefung_sprechen_dieselbe_sprache(gemessen):
    """Was Baue-Einrichtung vergibt, ist genau das, was Erwartete-Rechte verlangt."""
    vergeben: dict[str, set[str]] = {"localhost": {"USAGE ON *.*"}, LAN: {"USAGE ON *.*"}}
    for satz, normal in zip(gemessen["saetze"], gemessen["normalisiert"]):
        if satz.startswith("GRANT "):
            host = re.search(r"TO 'spielerseite'@'([^']+)';$", satz).group(1)
            assert normal != "-", satz
            vergeben[host].add(normal)
        else:
            assert normal == "-", satz
    for host, rechte in gemessen["erwartet"].items():
        assert len(rechte) == len(set(rechte))
        assert set(rechte) == vergeben[host], host


def test_erwartete_rechte_aus_der_leseliste(gemessen):
    """Unabhaengig in Python gerechnet - sonst pruefte sich die Pruefung selbst."""
    liste = gemessen["_liste"]

    def rechne(spielschemata, eigene):
        rechte = {"USAGE ON *.*"}
        rechte |= {", ".join(sorted(r)) + " ON " + e + "." + t
                   for e in eigene for t, r in RECHTE_SEITE.items()}
        rechte |= {"SELECT (" + ", ".join(sorted(sp)) + ") ON " + s + "." + t
                   for s in spielschemata for t, sp in liste.items()}
        return rechte

    assert set(gemessen["erwartet"]["localhost"]) == rechne(SPIEL, EIGEN)
    assert set(gemessen["erwartet"][LAN]) == rechne(("freimarken_test",), ("spielerseite_test",))


def test_pruefung_schlaegt_in_beide_richtungen_an(gemessen):
    szenarien = _szenarien(gemessen["_liste"])
    befunde = gemessen["vergleich"]
    assert set(befunde) == set(szenarien)
    for name, (_, zahl) in szenarien.items():
        assert len(befunde[name]) == zahl, (name, befunde[name])
        for zeile in befunde[name]:
            assert HASH not in zeile and HASH[1:] not in zeile, name
    assert befunde["tabelle_zu_viel"] == ["zu viel: SELECT (id) ON freimarken.abholfach"]
    fehlt = befunde["tabelle_fehlt"][0]
    assert fehlt.startswith("fehlt: SELECT (") and fehlt.endswith(" ON freimarken_test.team")
    assert sorted(z.split(":")[0] for z in befunde["spalte_fehlt"]) == ["fehlt", "zu viel"]
    assert any(z.endswith("WITH GRANT OPTION") for z in befunde["grant_option"])
    assert "zu viel: SELECT ON *.*" in befunde["global"]
    assert "fehlt: USAGE ON *.*" in befunde["global"]
    # Das alte Recht auf das ganze Schema faellt nach dem Umbau auf, ebenso ein Schreibrecht
    # der Seite auf eine Tabelle des Managers und ein fehlendes CREATE.
    assert befunde["altes_schemarecht"] == ["zu viel: ALL PRIVILEGES ON spielerseite" + BS
                                            + "_test.*"]
    assert sorted(befunde["seite_schreibt_beim_manager"]) == [
        "fehlt: CREATE, SELECT ON spielerseite.shop_sortiment",
        "zu viel: CREATE, DELETE, INSERT, SELECT, UPDATE ON spielerseite.shop_sortiment"]
    assert sorted(befunde["ohne_create"]) == [
        "fehlt: CREATE, DELETE, INSERT, SELECT, UPDATE ON spielerseite_test.schema_stand",
        "zu viel: DELETE, INSERT, SELECT, UPDATE ON spielerseite_test.schema_stand"]
    assert "zu viel: SELECT ON freimarken.strafen" in befunde["ganze_tabelle"]
    nummer = len(szenarien["unlesbar"][0])
    assert befunde["unlesbar"] == ["unlesbare Zeile " + str(nummer) + " in SHOW GRANTS"]


def test_fehlende_tabelle_bekommt_kein_recht_und_wird_gemeldet(gemessen):
    liste = gemessen["_liste"]
    assert sorted(gemessen["fehlt_luecke"]) == sorted([
        "In freimarken.kassen fehlen die Spalten mark",
        "Tabelle freimarken_test.team fehlt",
    ])
    lesen = _lesesaetze(_zerlege(gemessen["saetze_luecke"]))
    erwartet = {("localhost", s, t): set(sp) for s in SPIEL for t, sp in liste.items()}
    erwartet.update({(LAN, "freimarken_test", t): set(sp) for t, sp in liste.items()})
    for weg in (("localhost", "freimarken", "kassen"), ("localhost", "freimarken_test", "team"),
                (LAN, "freimarken_test", "team")):
        del erwartet[weg]
    assert lesen == erwartet


def test_anmeldeprobe_liest_jede_vorhandene_tabelle_mit_genau_ihren_spalten(gemessen):
    liste = gemessen["_liste"]
    probe = gemessen["anmeldeprobe"]
    assert probe[0] == "SELECT CURRENT_USER();"
    form = re.compile(r"SELECT " + _SPALTEN + " FROM " + _TABELLE + " LIMIT 0;")
    gelesen = {}
    for satz in probe[1:]:
        treffer = form.fullmatch(satz)
        assert treffer, satz
        gelesen[(treffer["s"], treffer["t"])] = [s.strip(BT) for s in treffer["sp"].split(", ")]
    erwartet = {(s, t): list(sp) for s in SPIEL for t, sp in liste.items()}
    del erwartet[("freimarken", "kassen")]
    del erwartet[("freimarken_test", "team")]
    # Die eigenen Tabellen der Seite - ohne die, die es noch nicht gibt.
    erwartet.update({(s, t): list(e.spalten) for s in EIGEN
                     for t, e in eigene_tabellen.lade().items()})
    del erwartet[("spielerseite_test", "bestellstand")]
    assert gelesen == erwartet
    assert len(probe) == 1 + len(erwartet)


def test_spaltenabfrage_liest_nur_information_schema(gemessen):
    assert gemessen["spaltenabfrage"] == (
        "SELECT TABLE_SCHEMA, TABLE_NAME, COLUMN_NAME FROM information_schema.COLUMNS "
        "WHERE TABLE_SCHEMA IN ('freimarken', 'freimarken_test', 'spielerseite', "
        "'spielerseite_test');")


def test_zugangsdatei_liest_die_seite_wie_das_skript_sie_schreibt(gemessen, tmp_path):
    inhalt = gemessen["zugang"]
    assert chr(13) not in inhalt and inhalt.endswith(chr(10))
    datei = tmp_path / "zugang.properties"
    datei.write_bytes(inhalt.encode("utf-8"))
    werte = lies_properties(datei)
    betrieb = zugang_aus(werte, "url")
    probe = zugang_aus(werte, "url.test")
    netz = zugang_aus(werte, "url.test.netz")
    assert (betrieb.host, betrieb.port, betrieb.schema, betrieb.benutzer, betrieb.passwort) == (
        "127.0.0.1", 3306, "spielerseite", "spielerseite", KENNWORT)
    assert (probe.host, probe.schema) == ("127.0.0.1", "spielerseite_test")
    assert (netz.host, netz.schema) == ("PROBE-PC", "spielerseite_test")
    # Ein zweiter Lauf liest das Kennwort so zurueck, wie es geschrieben wurde.
    schluessel = ("url", "url.test", "url.test.netz", "benutzer", "passwort")
    assert gemessen["zugang_werte"] == {k: werte[k] for k in schluessel}


def test_kennwoerter(gemessen):
    erzeugt = gemessen["kennwoerter"]
    assert len(erzeugt) == 3 and len(set(erzeugt)) == 3
    assert all(re.fullmatch(r"[A-Za-z0-9_-]{28}", k) for k in erzeugt)
    assert gemessen["kennwortform"] == [ok for _, ok in KENNWORT_PROBEN]


def test_update_fasst_die_seite_nicht_an(gemessen):
    """Die Seite stellt der Manager nach seinem Neustart bereit
    (scripts/spielerseite_bereitstellen.ps1): Das Update fuehrt sein Skript in der Fassung von
    VOR dem Update aus, eine neue Bereitstellung kaeme dort ein Update zu spaet an."""
    assert gemessen["update"] == []
    assert "spielerseite_bereitstellen.ps1" in _text(UPDATE)


def test_bereitstellung_stoppt_richtet_ein_und_startet_in_dieser_folge():
    text = _text(BEREITSTELLEN)
    teil = text[text.index('Schritt "Seite auffrischen"'):text.index("# --- 4. Caddy")]
    stopp = teil.index("& $steuerung -Was stoppen")
    einrichten = teil.index("& $startSkript -NurEinrichten")
    datenbank = teil.index("-File $datenbank")
    start = teil.index("& $steuerung -Was starten")
    # Erst stoppen (gesperrte Dateien im venv), dann venv und Datenbank, dann starten - der
    # Start in finally, damit die Seite auch nach einem Fehler wieder laeuft.
    assert stopp < einrichten < datenbank < start
    assert teil.rindex("finally {", 0, start) > datenbank
    assert _aufgeloest(_join(text, "datenbank", "repoRoot")) == EINRICHTEN.resolve()
    assert _aufgeloest(_join(text, "installation", "repoRoot")) == INSTALLATION.resolve()
    assert _aufgeloest(_join(text, "steuerung", "repoRoot")) == STEUERUNG.resolve()
    assert _aufgeloest(_join(text, "startSkript", "repoRoot")) == STARTER.resolve()
    assert _aufgeloest(_join(text, "caddyNeu", "repoRoot")) == CADDY.resolve()


def test_bereitstellung_fragt_nie_und_gibt_kein_kennwort_aus():
    """Das Konto bekommt ein zufaelliges Kennwort, das nur an Windows geht; die Aufgabe legt
    install_spielerseite_task.ps1 mit -Anmeldung an, also ohne Get-Credential."""
    text = _text(BEREITSTELLEN)
    assert "Read-Host" not in text and "Get-Credential" not in text
    assert "RandomNumberGenerator" in text
    assert "& $installation -Konto $KONTO -Anmeldung $anmeldung" in text
    for zeile in text.split(chr(10)):
        if re.search(r"Write-Host|Gut |Schlecht |Hinweis ", zeile):
            assert "$kennwort" not in zeile and "$anmeldung" not in zeile, zeile
    # Ein fehlerhaftes Caddyfile wird nie uebernommen: kopiert wird nur im Zweig nach validate.
    caddy = text[text.index("# --- 4. Caddy"):]
    assert caddy.index('"validate"') < caddy.index("Copy-Item -LiteralPath $caddyNeu")
    assert caddy.index("if ($pruefung.Code -ne 0)") < caddy.index("Copy-Item -LiteralPath $caddyNeu")


# --- Fruehere Konten und das Netz der Standardroute (Fund betrieb/S3) ------------------------

def test_hostabfrage_liest_alle_konten_des_benutzers(gemessen):
    assert gemessen["hostabfrage"] == "SELECT Host FROM mysql.user WHERE User = 'spielerseite';"
    # Der Name landet ungeflohen im SQL; nur Test-Name macht das sicher.
    assert gemessen["hostabfrage_fremder_name"] == ["abgewiesen"] * 3


def test_fremde_konten_werden_gefunden(gemessen):
    befunde = gemessen["fremde"]
    assert set(befunde) == set(HOSTS)
    for name, (_, mit_netz, ohne_netz) in HOSTS.items():
        assert befunde[name]["mit_netz"] == mit_netz, name
        # Der Fall des Funds: Nach -OhneNetz ist das LAN-Konto des frueheren Laufs fremd.
        assert befunde[name]["ohne_netz"] == ohne_netz, name
    assert gemessen["fremde_eine_zeile"] == [LAN]


def test_schlusspruefung_zaehlt_jedes_fremde_konto(gemessen):
    befunde = gemessen["fremde"]
    for name, (_, mit_netz, _) in HOSTS.items():
        erwartet = ["fremdes Konto 'spielerseite'@'" + h + "' besteht noch" for h in mit_netz]
        assert befunde[name]["pruefung"] == erwartet, name
    # Gruen nur, wenn es keine fremden gibt - und rot fuer das alte Netz.
    assert befunde["nur_die_eigenen"]["pruefung"] == []
    assert len(befunde["altes_netz"]["pruefung"]) == 1


def test_fruehere_konten_werden_zuerst_entfernt(gemessen):
    saetze = gemessen["saetze_fremd"]
    entfernen = ["DROP USER IF EXISTS 'spielerseite'@'" + h + "';" for h in (ALTES_NETZ, "127.0.0.1")]
    # Vor allem anderen, und danach genau der Plan ohne fruehere Konten.
    assert saetze[:2] == entfernen
    assert saetze[2:] == gemessen["saetze"]
    assert [s for s in saetze if s.startswith("DROP")] == entfernen
    assert not any(s.startswith("DROP") for s in gemessen["saetze"])
    # Was Konto-Text nicht sicher bilden kann, bekommt keinen Satz und wird gemeldet.
    assert gemessen["unbildbar"] == ["%", "", "LOCALHOST"]
    assert gemessen["unbildbar_ohne_fremde"] == []


def test_netz_kommt_von_der_standardroute(gemessen):
    assert gemessen["routen"] == {name: index for name, (_, index) in ROUTEN.items()}
    assert gemessen["route_einzeln"] == 4
    assert gemessen["lanmuster"] == {name: muster for name, (_, muster) in ADRESSEN.items()}


def _codezeilen(text: str) -> list[str]:
    return [z for z in text.splitlines() if not z.lstrip().startswith("#")]


def _zeilen_mit(zeilen: list[str], muster: str) -> list[int]:
    return [i for i, z in enumerate(zeilen) if re.search(muster, z)]


def test_skript_entfernt_fruehere_konten_und_prueft_danach():
    """Gelesen ist nicht gewirkt: Die Bausteine oben muessen im Skript so verdrahtet sein."""
    code = _codezeilen(_text(EINRICHTEN))
    abfragen = _zeilen_mit(code, r"-Sql \(Baue-Hostabfrage -Benutzer \$BENUTZER\)$")
    fremde = _zeilen_mit(code, r"^\s*\$fremde = @\(Fremde-Hosts -Hosts \$antwort\.Zeilen -Konten "
                               r"\$konten\)$")
    einrichtung = _zeilen_mit(code, r"Baue-Einrichtung ")
    senden = _zeilen_mit(code, r"-Sql \(@\(\$plan\.Saetze\) -join ")
    pruefung = _zeilen_mit(code, r"^\s*\$uebrig = @\(Pruefe-Kontenliste -Benutzer \$BENUTZER"
                                 r" -Hosts \$antwort\.Zeilen -Konten \$konten\)$")
    fertig = _zeilen_mit(code, r"Fertig\. Die Rechte stimmen genau")
    assert [len(abfragen), len(fremde), len(einrichtung), len(senden), len(pruefung), len(fertig)] == [
        2, 1, 1, 1, 1, 1]
    assert code[einrichtung[0]].rstrip().endswith(" -Fremde $fremde")
    # Vorher lesen, entfernen und einrichten in EINEM Satzpaket, danach noch einmal lesen.
    assert abfragen[0] < fremde[0] < einrichtung[0] < senden[0] < abfragen[1] < pruefung[0] < fertig[0]
    # Jede Zeile der Schlusspruefung wird eine Abweichung - die verhindert "genau".
    rumpf = chr(10).join(code[pruefung[0]:pruefung[0] + 8])
    assert re.search(r"foreach \(\$b in \$uebrig\) \{\s*Schlecht \$b\s*\$abweichungen\.Add\(\$b\)", rumpf)


def test_skript_nimmt_das_netz_der_standardroute():
    text = chr(10).join(_codezeilen(_text(EINRICHTEN)))
    routen = r'\$routen = @\(Get-NetRoute -AddressFamily IPv4 -DestinationPrefix "0\.0\.0\.0/0"'
    assert len(re.findall(routen, text)) == 1
    assert len(re.findall(r"\$schnittstelle = Waehle-Standardroute -Routen \$routen$", text, re.MULTILINE)) == 1
    assert len(re.findall(r"Get-NetIPAddress -AddressFamily IPv4 -InterfaceIndex \$schnittstelle ", text)) == 1
    assert len(re.findall(r"\$LanMuster = Bilde-LanMuster -Adressen \$adressen$", text, re.MULTILINE)) == 1
    # Kein zweiter Weg zur Adresse: Get-NetIPAddress nur an dieser Stelle, keine Sortierung.
    assert text.count("Get-NetIPAddress") == 1
    assert "Sort-Object" not in text


# --- Die eigenen Tabellen und das Konto des Managers (Plan 12b.7) -----------------------------

def test_powershell_liest_die_tabellenliste_wie_python(gemessen):
    erwartet = {t: {"schreiber": e.schreiber, "manager_liest": e.manager_liest,
                    "spalten": list(e.spalten)} for t, e in eigene_tabellen.lade().items()}
    assert gemessen["tabellenliste"] == erwartet
    assert list(gemessen["tabellenliste"]) == list(erwartet)
    assert gemessen["kaputte_tabellenlisten"] == ["abgewiesen"] * 8


def test_powershell_rechnet_die_rechte_wie_python(gemessen):
    assert gemessen["eigenrechte"] == {
        "seite": {t: list(r) for t, r in RECHTE_SEITE.items()},
        "manager": {t: list(r) for t, r in RECHTE_MANAGER.items()}}
    assert gemessen["eigenrechte_fremde_rolle"] == ["abgewiesen"] * 3
    # Nur die fuenf Woerter landen als Recht im SQL.
    assert gemessen["rechte_geprueft"] == ["abgewiesen"] * 4


def test_konto_des_managers_ohne_create_ohne_spielschema(gemessen):
    saetze = gemessen["manager_saetze"]
    assert gemessen["manager_fehlt"] == []
    zerlegt = _zerlege(saetze, _formen("spielerseite_manager"))
    assert not [n for n, _ in zerlegt if n == "lesen"]
    eigen = {(t["h"], t["s"], t["t"]): t["r"] for n, t in zerlegt if n == "eigen"}
    erwartet = {(h, s, t): ", ".join(r) for t, r in RECHTE_MANAGER.items()
                for h, s in (("localhost", "spielerseite"), ("localhost", "spielerseite_test"),
                             (LAN, "spielerseite_test"))}
    assert eigen == erwartet
    assert all("CREATE" not in r for r in eigen.values())
    assert eigen[("localhost", "spielerseite", "bestellungen")] == "SELECT"
    assert ("localhost", "spielerseite", "sitzungen") not in eigen
    for host in ("localhost", LAN):
        folge = [n for n, t in zerlegt if n not in ("schema", "flush") and t["h"] == host]
        assert folge[:3] == ["anlegen", "kennwort", "entziehen"], folge
        assert set(folge[3:]) == {"eigen"}
    assert len(saetze) == 2 + 3 * 2 + len(RECHTE_MANAGER) * 3 + 1


def test_manager_bekommt_auf_eine_fehlende_tabelle_kein_recht(gemessen):
    """Gemessen: ohne CREATE weist MariaDB ein Recht auf eine fehlende Tabelle ab. Die Seite
    bekommt ihres trotzdem (mit CREATE), der Manager nicht - er steht in Fehlt."""
    assert gemessen["manager_fehlt_luecke"] == ["Tabelle spielerseite_test.bestellstand fehlt"]
    zerlegt = _zerlege(gemessen["manager_saetze_luecke"], _formen("spielerseite_manager"))
    ziele = {(t["h"], t["s"], t["t"]) for n, t in zerlegt if n == "eigen"}
    assert ("localhost", "spielerseite_test", "bestellstand") not in ziele
    assert (LAN, "spielerseite_test", "bestellstand") not in ziele
    assert ("localhost", "spielerseite", "bestellstand") in ziele
    seite = {(t["h"], t["s"], t["t"]) for n, t in _zerlege(gemessen["saetze_luecke"])
             if n == "eigen"}
    assert ("localhost", "spielerseite_test", "bestellstand") in seite
    assert not any("spielerseite_test.bestellstand" in f for f in gemessen["fehlt_luecke"])


def test_pruefung_des_managers_spricht_dieselbe_sprache(gemessen):
    vergeben: dict[str, set[str]] = {"localhost": {"USAGE ON *.*"}, LAN: {"USAGE ON *.*"}}
    for satz, normal in zip(gemessen["manager_saetze"], gemessen["manager_normalisiert"]):
        if satz.startswith("GRANT "):
            host = re.search(r"TO 'spielerseite_manager'@'([^']+)';$", satz).group(1)
            vergeben[host].add(normal)
    assert {h: set(r) for h, r in gemessen["manager_erwartet"].items()} == vergeben
    # Unabhaengig gerechnet.
    rechne = {"USAGE ON *.*"} | {", ".join(sorted(r)) + " ON spielerseite_test." + t
                                 for t, r in RECHTE_MANAGER.items()}
    assert set(gemessen["manager_erwartet"][LAN]) == rechne


def test_anmeldeprobe_des_managers_liest_nur_seine_tabellen(gemessen):
    probe = gemessen["manager_anmeldeprobe"]
    assert probe[0] == "SELECT CURRENT_USER();"
    form = re.compile(r"SELECT " + _SPALTEN + " FROM " + _TABELLE + " LIMIT 0;")
    gelesen = {(form.fullmatch(s)["s"], form.fullmatch(s)["t"]) for s in probe[1:]}
    erwartet = {(s, t) for s in EIGEN for t in RECHTE_MANAGER}
    erwartet.discard(("spielerseite_test", "bestellstand"))      # gibt es in der Luecke nicht
    assert gelesen == erwartet and len(probe) == 1 + len(erwartet)


def test_zugangsdatei_des_managers(gemessen, tmp_path):
    datei = tmp_path / "manager_zugang.properties"
    datei.write_bytes(gemessen["manager_zugang"].encode("utf-8"))
    werte = lies_properties(datei)
    assert set(werte) == {"url", "url.test", "url.test.netz", "benutzer", "passwort"}
    betrieb = zugang_aus(werte, "url")
    probe = zugang_aus(werte, "url.test")
    assert (betrieb.schema, betrieb.benutzer, betrieb.passwort) == (
        "spielerseite", "spielerseite_manager", KENNWORT)
    assert probe.schema == "spielerseite_test"


def test_rechte_vergleichen_unabhaengig_von_ihrer_folge(gemessen):
    eins, zwei, doppelt, einfach = gemessen["normalisiert_folge"]
    assert eins == zwei == "CREATE, INSERT, SELECT ON s.t"
    # Ein doppelter Backstrich (Ausgabe ohne --raw) gilt wie ein einfacher.
    assert doppelt == einfach == "ALL PRIVILEGES ON a" + BS + "_b.*"


# --- Datenbank automatisch (30.11.2026) ------------------------------------------------------

def test_datenbank_wird_beim_update_und_bei_der_einrichtung_eingerichtet():
    """Kein Handschritt mehr: Bereitstellung und Ersteinrichtung rufen das Skript, und das Skript legt
    die Tabellen der Seite selbst an - beim Konto der Seite, also VOR dem des Managers, dessen
    Rechte ohne CREATE auf eine fehlende Tabelle abgewiesen wuerden."""
    skript = EINRICHTEN.read_text(encoding="utf-8")
    assert "& $Python -m spielerseite.tabellen_anlegen" in skript
    anlegen = skript.index('if ($rolle.Rolle -eq "seite")')
    assert skript.index("Lege-Seitentabellen-An -Python $seitenPython") > anlegen
    assert skript.index('Rolle = "seite"') < skript.index('Rolle = "manager"')
    aufruf = "spielerseite" + BS + "skripte" + BS + "datenbank_einrichten.ps1"
    text = INSTALLATION.read_text(encoding="utf-8")
    zeilen = [z for z in text.split(chr(10))
              if aufruf in z and z.lstrip().startswith("& powershell.exe")]
    assert len(zeilen) == 1
    # Nach jedem Update: die Bereitstellung des Managers (dort ueber $datenbank).
    text = BEREITSTELLEN.read_text(encoding="utf-8")
    assert len(re.findall(r"^\s*& \$windowsPowerShell .*-File \$datenbank\s*$", text, re.MULTILINE)) == 1
    # In der Einrichtung VOR den Dateirechten, sonst fehlt dort zugang.properties.
    text = INSTALLATION.read_text(encoding="utf-8")
    assert text.index('Schritt "Datenbank einrichten"') < text.index("# --- Dateirechte")


def test_tabellen_anlegen_legt_beide_schemata_an_und_meldet_jedes(monkeypatch, capsys):
    from spielerseite import tabellen_anlegen as TA

    gesehen = []

    def lege_an(einstellungen):
        gesehen.append(einstellungen.probenbetrieb)
        return "OperationalError bei 127.0.0.1:3306/x_test: 1142" if einstellungen.probenbetrieb else None

    monkeypatch.setattr(TA, "lege_an", lege_an)
    assert TA.main() == 1
    assert gesehen == [False, True]
    ausgabe = capsys.readouterr().out
    assert "Tabellen der Seite stehen (eigenes Schema)." in ausgabe
    assert "Tabellen der Seite NICHT angelegt (Probenschema): OperationalError" in ausgabe
    monkeypatch.setattr(TA, "lege_an", lambda einstellungen: None)
    assert TA.main() == 0


def test_tabellen_anlegen_nimmt_den_weg_des_starts(monkeypatch):
    """Derselbe Weg wie beim Start der Seite (Datenquelle.richte_ein), keine zweite Liste;
    die Verbindungen werden auch nach einem Fehler geschlossen."""
    from spielerseite import tabellen_anlegen as TA
    from spielerseite.datenbank import DatenFehler

    aufrufe = []

    class Quelle:
        def __init__(self, einstellungen):
            aufrufe.append("neu")

        def richte_ein(self):
            aufrufe.append("richte_ein")
            raise DatenFehler("x", "genau")

        def verwirf(self):
            aufrufe.append("verwirf")

    monkeypatch.setattr(TA, "Datenquelle", Quelle)
    assert TA.lege_an(Einstellungen()) == "genau"
    assert aufrufe == ["neu", "richte_ein", "verwirf"]


def test_konto_der_bereitstellung_passt_in_die_grenzen_von_new_localuser():
    """Fund vom 30.11.2026 auf dem Server-PC: Die Beschreibung hatte 68 Zeichen, New-LocalUser
    nimmt hoechstens 48 - der erste Lauf endete beim Konto. Die Grenzen werden gemessen."""
    import shutil
    import subprocess

    if shutil.which("powershell") is None:
        pytest.skip("kein Windows PowerShell")
    abfrage = ("$c = Get-Command New-LocalUser; foreach ($n in 'Name','Description') { "
               "$a = $c.Parameters[$n].Attributes | Where-Object { "
               "$_ -is [System.Management.Automation.ValidateLengthAttribute] }; "
               "Write-Output ($n + '=' + $a.MaxLength) }")
    aus = subprocess.run(["powershell", "-NoProfile", "-NonInteractive", "-Command", abfrage],
                         capture_output=True, text=True, timeout=120, check=False).stdout
    grenzen = dict(z.strip().split("=") for z in aus.splitlines() if "=" in z)
    assert set(grenzen) == {"Name", "Description"}, aus
    text = _text(BEREITSTELLEN)
    assert len(_wert(text, r'^\$KONTO = "([^"]+)"$')) <= int(grenzen["Name"])
    assert len(_wert(text, r'^\$BESCHREIBUNG = "([^"]+)"$')) <= int(grenzen["Description"])
    assert "-Description $BESCHREIBUNG" in text


def test_bereitstellung_gibt_dem_konto_das_stapelrecht():
    """Fund vom 30.11.2026 auf dem Server-PC: Die Aufgabe blieb bei 0x00041303 ("noch nicht
    ausgefuehrt") - ein Konto aus New-LocalUser darf sich nicht als Stapelverarbeitung
    anmelden. Das Recht kommt im Kontoschritt, also auf BEIDEN Wegen (neue Aufgabe und
    Auffrischen) vor dem Start. Gemessen: der C#-Teil uebersetzt unter Windows PowerShell
    (Add-Type) - ohne Gewaehre aufzurufen, die Probe setzt kein Recht."""
    import os
    import shutil
    import subprocess

    text = _text(BEREITSTELLEN)
    konto = text[text.index("# --- 1. Konto"):text.index("# --- 2. Caddy-Dienst")]
    aufruf = "Gewaehre-Stapelrecht -Sid (Get-LocalUser -Name $KONTO).SID"
    assert konto.count(aufruf) == 1
    # Ein Scheitern des Rechts nimmt dem Lauf das Konto nicht (Begutachtung): Ein eben
    # angelegtes Konto fuehrt so im selben Lauf zur neuen Aufgabe mit seinem neuen Kennwort.
    assert konto.index("New-LocalUser") < konto.index("$kontoDa = $true") \
        < konto.index("if ($kontoDa) {") < konto.index(aufruf)
    recht = konto[konto.index("if ($kontoDa) {"):]
    assert "$kontoDa = $false" not in recht and "$fehler++" in recht
    assert '::Gewaehre($bytes, "SeBatchLogonRight")' in text

    if shutil.which("powershell") is None:
        pytest.skip("kein Windows PowerShell")
    kopf = "$STAPELRECHT_CS = @'" + chr(10)
    cs = text[text.index(kopf) + len(kopf):text.index(chr(10) + "'@" + chr(10))]
    abfrage = ("Add-Type -TypeDefinition $env:FMS_STAPELRECHT_CS; "
               "[Freimarken.Stapelrecht].GetMethod('Gewaehre').ToString()")
    lauf = subprocess.run(["powershell", "-NoProfile", "-NonInteractive", "-Command", abfrage],
                          capture_output=True, text=True, timeout=120, check=False,
                          env=dict(os.environ, FMS_STAPELRECHT_CS=cs))
    assert lauf.stdout.strip() == "Int32 Gewaehre(Byte[], System.String)", lauf.stderr



NSSM_UMZUG = r"""
param([string]$Skript, [string]$Faelle, [string]$Ausgabe)
$ErrorActionPreference = "Stop"
$fehler = $null
$ast = [System.Management.Automation.Language.Parser]::ParseFile($Skript, [ref]$null, [ref]$fehler)
if ($fehler.Count -gt 0) { throw "Syntaxfehler in der Bereitstellung" }
$sids = @($ast.FindAll({ param($k)
    $k -is [System.Management.Automation.Language.AssignmentStatementAst] -and
    $k.Left.Extent.Text -like '$SID_*' }, $false))
if ($sids.Count -ne 3) { throw "nicht genau drei SID-Konstanten in der Bereitstellung" }
foreach ($zuweisung in $sids) { . ([scriptblock]::Create($zuweisung.Extent.Text)) }
foreach ($name in @("Eintraege-Unter", "Rufe-Icacls", "Haerte-CaddyOrdner", "Fremde-Schreiber",
                   "Setze-DienstExe", "Ziehe-NssmUm")) {
    $gesucht = $name
    $funktion = @($ast.FindAll({ param($k)
        $k -is [System.Management.Automation.Language.FunctionDefinitionAst] -and $k.Name -eq $gesucht }.GetNewClosure(), $true))
    if ($funktion.Count -ne 1) { throw "$name nicht genau einmal in der Bereitstellung" }
    . ([scriptblock]::Create($funktion[0].Extent.Text))
}
# Attrappen fuer den Dienst; Dateien und icacls sind echt. Die Mitschrift entsteht VOR der
# Antwort, damit auch ein Aufruf, der wirft, zu sehen ist.
$script:meldungen = New-Object System.Collections.Generic.List[string]
$script:aenderungen = New-Object System.Collections.Generic.List[string]
$script:neustarts = 0
$script:dienst = $null
function Gut($t) { $script:meldungen.Add("gut: $t") }
function Hinweis($t) { $script:meldungen.Add("hinweis: $t") }
function Schlecht($t) { $script:meldungen.Add("schlecht: $t") }
function Get-CimInstance {
    [CmdletBinding()]
    param([string]$ClassName, [string]$Filter)
    if ("$ClassName|$Filter" -ne "Win32_Service|Name='caddy'") { throw "unerwartet: $ClassName|$Filter" }
    if ($null -ne $script:dienst) {
        [pscustomobject]@{ Name = "caddy"; PathName = $script:dienst.pfad
                           State = $script:dienst.zustand; ProcessId = 4711 }
    }
}
function Invoke-CimMethod {
    [CmdletBinding()]
    param($InputObject, [string]$MethodName, [hashtable]$Arguments)
    $script:aenderungen.Add([string]$Arguments.PathName)
    if ($MethodName -ne "Change" -or $InputObject.Name -ne "caddy" -or @($Arguments.Keys).Count -ne 1) {
        throw "unerwarteter Aufruf $MethodName"
    }
    # Je Aufruf ein eigener Code: Umstellen und Ruecknahme koennen verschieden ausgehen.
    $code = [int]@($script:dienst.change_codes)[$script:aenderungen.Count - 1]
    if ($code -eq 0) { $script:dienst.pfad = [string]$Arguments.PathName }
    [pscustomobject]@{ ReturnValue = $code }
}
function Restart-Service {
    [CmdletBinding()]
    param([string]$Name, [switch]$Force)
    $script:neustarts++
    if ($Name -ne "caddy") { throw "falscher Dienst $Name" }
    if ($script:neustarts -le [int]$script:dienst.neustart_wirft) {
        $script:dienst.zustand = "Stopped"
        throw "Neustart gescheitert"
    }
    $script:dienst.zustand = "Running"
}
function Get-Process {
    [CmdletBinding()]
    param([int]$Id)
    if ($Id -ne 4711) { throw "falsche Prozessnummer $Id" }
    [pscustomobject]@{ Path = $script:dienst.prozess }
}
$f = Get-Content -LiteralPath $Faelle -Raw -Encoding UTF8 | ConvertFrom-Json
$umzug = [ordered]@{}
foreach ($fall in @($f.umzug)) {
    $script:meldungen.Clear()
    $script:aenderungen.Clear()
    $script:neustarts = 0
    $script:dienst = $fall.dienst
    try {
        $r = @(Ziehe-NssmUm -Dienst "caddy" -Ordner $fall.caddy)
        $zahl = $r.Count
        $wert = $r -join "|"
    } catch {
        $zahl = -1
        $wert = "WIRFT: " + $_.Exception.Message
    }
    $pfad = $null
    if ($null -ne $script:dienst) { $pfad = $script:dienst.pfad }
    $umzug[$fall.name] = [ordered]@{
        zahl = $zahl; wert = $wert; aenderungen = @($script:aenderungen)
        neustarts = $script:neustarts; meldungen = @($script:meldungen); pfad = $pfad
    }
}
$ich = [Security.Principal.WindowsIdentity]::GetCurrent().User.Value
$vorher = @(Fremde-Schreiber $f.acl)
# Ohne Adminrechte darf die Probe weder einen fremden Besitzer setzen noch einen Eintrag im
# gesperrten Ordner aendern: Ab hier spielt ihr eigenes Konto die Administratoren. Die echte
# Gruppe bleibt erlaubt (auf dem Platz von TrustedInstaller), wie im Betrieb.
$SID_ADMINISTRATOREN = $ich
$SID_TRUSTEDINSTALLER = "S-1-5-32-544"
try {
    Haerte-CaddyOrdner $f.acl
    $nachher = @(Fremde-Schreiber $f.acl)
} finally {
    & icacls.exe $f.acl /reset /T /Q | Out-Null
}
# Verweise: einer direkt im Ordner, einer tiefer. Haerte wirkt auf den Verweis selbst (/L),
# nie auf sein Ziel - dessen eigene Regel bleibt -, und Fremde-Schreiber meldet ihn.
try {
    Haerte-CaddyOrdner $f.verweis
    $verweisHaerte = "kein Wurf"
} catch {
    $verweisHaerte = $_.Exception.Message
}
try {
    $verweisFunde = @(Fremde-Schreiber $f.verweis) -join "|"
} catch {
    $verweisFunde = "WIRFT: " + $_.Exception.Message
}
$zielRegeln = @((Get-Acl -LiteralPath $f.verweisziel).GetAccessRules($true, $false,
    [System.Security.Principal.SecurityIdentifier]) | ForEach-Object { $_.IdentityReference.Value })
& icacls.exe $f.verweis /reset /Q | Out-Null
([ordered]@{ umzug = $umzug; vorher = $vorher; nachher = $nachher; ich = $ich
             verweis_haerte = $verweisHaerte; verweis_funde = $verweisFunde
             ziel_regeln = $zielRegeln } | ConvertTo-Json -Depth 6) |
    Set-Content -LiteralPath $Ausgabe -Encoding UTF8
"""


def test_bereitstellung_zieht_nssm_um_und_sperrt_den_caddy_ordner(tmp_path):
    """Fund vom 30.11.2026 auf dem Server-PC: Die Dienst-exe von caddy war die nssm.exe im
    WinGet-Ordner eines Benutzers, und sie laeuft als SYSTEM. Die Bereitstellung nimmt dem
    Caddy-Ordner das Erbe von C: (Authentifizierte Benutzer: Aendern), zieht eine nssm.exe
    von ausserhalb dorthin um und nimmt den Umzug zurueck, wenn Caddy danach nicht aus der
    Kopie laeuft. Gemessen in einer Windows PowerShell: der Dienst als Attrappe, Dateien und
    icacls echt (an einem Ordner der Probe, den sie danach zuruecksetzt)."""
    text = _text(BEREITSTELLEN)
    # Der Schritt steht vor der Installation, die sonst den alten Ordner der Aufgabe mitgaebe.
    abschnitt = text[text.index("# --- 2. Caddy-Dienst"):text.index("# --- 3. Seite")]
    assert text.index("# --- 3. Seite") < text.index("& $installation -Konto")
    rumpf = abschnitt[abschnitt.index('Schritt "Caddy-Dienst'):]
    assert rumpf.index("Haerte-CaddyOrdner $CaddyOrdner") < rumpf.index("Fremde-Schreiber $CaddyOrdner") \
        < rumpf.index("if ($ordnerSicher) {") < rumpf.index('Ziehe-NssmUm -Dienst "caddy"')
    # Umgezogen wird nur in einen Ordner, den sonst niemand aendern darf.
    assert rumpf.count("$ordnerSicher = $true") == 1
    sicher = rumpf.index("if ($fremde.Count -eq 0) {")
    assert sicher < rumpf.index("$ordnerSicher = $true") < rumpf.index("} else {", sicher)
    # Nie Rechte im Ordner der alten Dienst-exe.
    funktion = abschnitt[abschnitt.index("function Ziehe-NssmUm"):abschnitt.index('Schritt "Caddy-Dienst')]
    assert "function Ziehe-NssmUm" in funktion and 'return "umgezogen"' in funktion
    assert "icacls" not in funktion.lower() and "Haerte" not in funktion
    # Begutachtung 01.12.: jedes icacls mit /L und aus System32, der Besitzer VOR den Rechten,
    # die Eintraege erst gezaehlt, wenn der Ordner selbst gesperrt ist, und nichts tiefer.
    haerte = abschnitt[abschnitt.index("function Rufe-Icacls"):abschnitt.index("# Wer ausser Administratoren")]
    assert '& $icacls $Pfad @Argumente "/L" "/Q"' in haerte
    assert 'Join-Path $env:WINDIR "System32' + BS + 'icacls.exe"' in haerte
    rumpf_h = haerte[haerte.index("function Haerte-CaddyOrdner"):]
    assert rumpf_h.index('Rufe-Icacls $Ordner @("/setowner"') < rumpf_h.index('Rufe-Icacls $Ordner @("/inheritance:r"') \
        < rumpf_h.index("GetFileSystemEntries($Ordner)") < rumpf_h.index('Rufe-Icacls $pfad @("/setowner"') \
        < rumpf_h.index('Rufe-Icacls $pfad @("/reset")')
    assert "Eintraege-Unter" not in rumpf_h and "/T" not in rumpf_h
    # Kein icacls an Rufe-Icacls vorbei.
    assert rumpf_h.lower().count("icacls") == rumpf_h.count("Rufe-Icacls") == 4
    assert "function Haerte-CaddyOrdner([string]$Ordner) {" in haerte
    assert haerte.count('"/setowner", "*$SID_ADMINISTRATOREN"') == 2
    assert rumpf.count("Haerte-CaddyOrdner") == 1 and "Haerte-CaddyOrdner $CaddyOrdner" + chr(10) in rumpf
    # Schritt 4 startet aus einem ungesperrten Ordner nichts als SYSTEM (validate, nssm restart).
    assert text.index('Schritt "Caddy-Dienst') < text.index("$ordnerSicher = $false") \
        < text.index("if (-not (Test-Path -LiteralPath $CaddyOrdner -PathType Container))")
    assert text.count("$ordnerSicher = $false") == 1
    vier = text[text.index("# --- 4. Caddy"):]
    assert vier.index("} elseif (-not $ordnerSicher) {") < vier.index("Rufe-Werkzeug -Programm $caddyExe") \
        < vier.index("Rufe-Werkzeug -Programm $nssm")

    if shutil.which("powershell") is None:
        pytest.skip("kein Windows PowerShell")
    inhalt = b"MZ nssm 2.24 Probe"

    def ordner(name: str, ziel: bytes | None = None, quelle: str = "Links") -> tuple[str, str]:
        caddy = tmp_path / name / "caddy"
        links = tmp_path / name / quelle
        caddy.mkdir(parents=True)
        links.mkdir()
        (links / "nssm.exe").write_bytes(inhalt)
        if ziel is not None:
            (caddy / "nssm.exe").write_bytes(ziel)
        return str(caddy), str(links)

    def dienst(pfad: str, zustand: str = "Running", prozess: str = "",
               change_codes: tuple[int, ...] = (0, 0), neustart_wirft: int = 0) -> dict:
        return {"pfad": pfad, "zustand": zustand, "prozess": prozess,
                "change_codes": list(change_codes), "neustart_wirft": neustart_wirft}

    faelle: dict[str, tuple[str, dict | None]] = {}
    erwartet: dict[str, dict] = {}

    c, _ = ordner("kein_dienst")
    faelle["kein_dienst"] = (c, None)
    erwartet["kein_dienst"] = {"wert": "fehlt", "aenderungen": [], "neustarts": 0}

    c, _ = ordner("drin", ziel=b"alt")
    faelle["drin"] = (c, dienst(c + BS + "nssm.exe"))
    erwartet["drin"] = {"wert": "drin", "aenderungen": [], "neustarts": 0, "ziel": b"alt"}

    c, _ = ordner("drin_schraeg", ziel=b"alt")
    faelle["drin_schraeg"] = (c, dienst('"' + c.replace(BS, "/").upper() + '/NSSM.EXE" -x'))
    erwartet["drin_schraeg"] = {"wert": "drin", "aenderungen": [], "neustarts": 0, "ziel": b"alt"}

    for name, pfad in {
        "fremd_caddy_direkt": "{l}" + BS + "caddy.exe run --config x",
        "fremd_relativ": "Links" + BS + "nssm.exe -x",
        "fremd_laufwerk_relativ": "C:nssm.exe",
        "fremd_unc": BS + BS + "rechner" + BS + "freigabe" + BS + "nssm.exe",
        "fremd_leer": "",
    }.items():
        c, l = ordner(name)
        faelle[name] = (c, dienst(pfad.replace("{l}", l)))
        erwartet[name] = {"wert": "fremd", "aenderungen": [], "neustarts": 0, "ziel": None}

    def umzug(name: str, pfad: str, rest: str = "", **mehr) -> None:
        c, l = ordner(name, ziel=mehr.pop("ziel_vorher", None), quelle=mehr.pop("quelle", "Links"))
        ziel = c + BS + "nssm.exe"
        neu = '"' + ziel + '"' + rest
        alt = pfad.replace("{l}", l).replace("{c}", c)
        prozess = mehr.pop("prozess", ziel).replace("{l}", l)
        faelle[name] = (c, dienst(alt, prozess=prozess, **mehr))
        erwartet[name] = {"neu": neu, "alt": alt, "ziel": inhalt, "quelle": l + BS + "nssm.exe"}

    umzug("umzug", "{l}" + BS + "nssm.exe")
    umzug("umzug_argumente", '"{l}' + BS + 'nssm.exe" -a "b c"', rest=' -a "b c"')
    umzug("umzug_umgebung", "%FMS_PROBE_LINKS%" + BS + "nssm.exe")
    # C:\caddy2 liegt NICHT in C:\caddy.
    umzug("umzug_nachbar", "{c}2" + BS + "nssm.exe", quelle="caddy2")
    umzug("umzug_ueberschreibt", "{l}" + BS + "nssm.exe", ziel_vorher=b"anders")
    # Gleicher Inhalt, schreibgeschuetzt: wird trotzdem neu angelegt (Begutachtung 01.12.).
    umzug("umzug_ziel_gleich", "{l}" + BS + "nssm.exe", ziel_vorher=inhalt)
    os.chmod(tmp_path / "umzug_ziel_gleich" / "caddy" / "nssm.exe", 0o444)
    umzug("umzug_steht", "{l}" + BS + "nssm.exe", zustand="Stopped")
    umzug("ruecknahme", "{l}" + BS + "nssm.exe", prozess="{l}" + BS + "nssm.exe")
    umzug("neustart_wirft", "{l}" + BS + "nssm.exe", neustart_wirft=1)
    umzug("change_scheitert", "{l}" + BS + "nssm.exe", change_codes=(2,))
    umzug("ruecknahme_scheitert", "{l}" + BS + "nssm.exe", prozess="{l}" + BS + "nssm.exe",
          change_codes=(0, 5))
    links_umgebung = str(tmp_path / "umzug_umgebung" / "Links")

    # Verweise: "weg" direkt im Ordner, "tief" darunter. Das Ziel von "weg" liegt in der Probe
    # und traegt eine eigene Regel, die bleiben muss. Gemessen 01.12.: Einer Junction folgt
    # icacls auch ohne /L nicht, einem symbolischen Link schon - den darf die Probe ohne
    # Adminrechte nicht anlegen. Das /L haelt darum die Quelltext-Zusage oben.
    verweis = tmp_path / "verweis"
    (verweis / "unten").mkdir(parents=True)
    verweisziel = tmp_path / "verweisziel"
    verweisziel.mkdir()
    (tmp_path / "verweisziel2").mkdir()
    for befehl in (["cmd", "/c", "mklink", "/J", str(verweis / "weg"), str(verweisziel)],
                   ["cmd", "/c", "mklink", "/J", str(verweis / "unten" / "tief"),
                    str(tmp_path / "verweisziel2")],
                   ["icacls", str(verweisziel), "/grant", "*S-1-5-11:(R)"]):
        gelegt = subprocess.run(befehl, capture_output=True, text=True, encoding="oem",
                                errors="replace", timeout=60, check=False)
        assert gelegt.returncode == 0, gelegt.stdout + gelegt.stderr

    acl = tmp_path / "acl"
    (acl / "unten").mkdir(parents=True)
    for datei in ("lesen.txt", "aendern.txt", "unten/tief.txt"):
        (acl / datei).write_text("x", encoding="utf-8")
    for datei, recht in (("lesen.txt", "(R)"), ("aendern.txt", "(M)")):
        gesetzt = subprocess.run(["icacls", str(acl / datei), "/grant", "*S-1-5-11:" + recht],
                                 capture_output=True, text=True, encoding="oem", errors="replace",
                                 timeout=60, check=False)
        assert gesetzt.returncode == 0, gesetzt.stdout + gesetzt.stderr

    datei = tmp_path / "faelle.json"
    datei.write_text(json.dumps({
        "umzug": [{"name": n, "caddy": c, "dienst": d} for n, (c, d) in faelle.items()],
        "acl": str(acl),
        "verweis": str(verweis),
        "verweisziel": str(verweisziel),
    }), encoding="utf-8")
    treiber = tmp_path / "nssm_umzug.ps1"
    treiber.write_text(NSSM_UMZUG, encoding="utf-8", newline=chr(10))
    aus = tmp_path / "ausgabe.json"
    try:
        lauf = subprocess.run(
            [_powershell(), "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass",
             "-File", str(treiber), "-Skript", str(BEREITSTELLEN), "-Faelle", str(datei),
             "-Ausgabe", str(aus)],
            capture_output=True, text=True, timeout=180,
            env=dict(os.environ, FMS_PROBE_LINKS=links_umgebung))
    finally:
        subprocess.run(["icacls", str(acl), "/reset", "/T", "/Q"], capture_output=True,
                       timeout=60, check=False)
    assert lauf.returncode == 0, lauf.stdout + lauf.stderr
    ergebnis = json.loads(aus.read_text(encoding="utf-8-sig"))
    gemessen = ergebnis["umzug"]
    # Jeder Fall kam an: die Zahl gegen die Liste, nicht gegen "nicht leer".
    assert list(gemessen) == list(faelle) and len(gemessen) == 19

    for name, soll in erwartet.items():
        fall = gemessen[name]
        caddy = Path(faelle[name][0])
        if "neu" not in soll:
            assert (fall["zahl"], fall["wert"]) == (1, soll["wert"]), name
            assert (fall["aenderungen"], fall["neustarts"]) == ([], 0), name
            ziel = caddy / "nssm.exe"
            if soll.get("ziel") is None:
                assert not ziel.exists(), name
            else:
                assert ziel.read_bytes() == soll["ziel"], name
            continue
        # Die Kopie steht, die alte Datei bleibt liegen.
        assert (caddy / "nssm.exe").read_bytes() == inhalt, name
        assert Path(soll["quelle"]).read_bytes() == inhalt, name
        if name in ("umzug", "umzug_argumente", "umzug_umgebung", "umzug_nachbar",
                    "umzug_ueberschreibt", "umzug_ziel_gleich"):
            assert (fall["zahl"], fall["wert"]) == (1, "umgezogen"), (name, fall)
            assert fall["aenderungen"] == [soll["neu"]], name
            assert fall["neustarts"] == 1, name
            assert fall["pfad"] == soll["neu"], name
            assert "gut: Caddy laeuft aus " + str(caddy / "nssm.exe") in fall["meldungen"], name
        elif name == "umzug_steht":
            assert (fall["zahl"], fall["wert"]) == (1, "umgezogen"), fall
            assert (fall["aenderungen"], fall["neustarts"]) == ([soll["neu"]], 0)
            assert any(m.startswith("hinweis: Der Dienst caddy lief nicht") for m in fall["meldungen"])
        elif name in ("ruecknahme", "neustart_wirft"):
            assert fall["zahl"] == -1 and fall["wert"].startswith("WIRFT: "), (name, fall)
            assert fall["wert"].endswith("Zurueck auf: " + soll["alt"]), (name, fall)
            assert fall["aenderungen"] == [soll["neu"], soll["alt"]], name
            assert fall["neustarts"] == 2 and fall["pfad"] == soll["alt"], name
        elif name == "ruecknahme_scheitert":
            # Die Ruecknahme scheitert, Caddy startet trotzdem wieder, und die Meldung sagt,
            # worauf der Dienst zeigt.
            assert fall["wert"].endswith("Die Ruecknahme scheiterte: Win32_Service.Change endete"
                                         " mit 5. NICHT zurueckgenommen, der Dienst zeigt auf: "
                                         + soll["neu"]), fall
            assert fall["aenderungen"] == [soll["neu"], soll["alt"]]
            assert fall["neustarts"] == 2 and fall["pfad"] == soll["neu"]
        else:
            assert name == "change_scheitert"
            assert fall["wert"] == "WIRFT: Win32_Service.Change endete mit 2.", fall
            assert (fall["aenderungen"], fall["neustarts"]) == ([soll["neu"]], 0)
            assert fall["pfad"] == soll["alt"]
    assert "scheiterte" not in gemessen["ruecknahme"]["wert"]
    # Neu angelegt, nicht ueberschrieben: Der Schreibschutz der alten Datei ist fort.
    assert os.access(tmp_path / "umzug_ziel_gleich" / "caddy" / "nssm.exe", os.W_OK)
    assert "laeuft aus '" + str(tmp_path / "ruecknahme" / "Links" / "nssm.exe") + "'" \
        in gemessen["ruecknahme"]["wert"]

    # Vorher: Schreibrecht fuer das eigene Konto, geerbt bis in den Unterordner - direkt oder
    # als OWNER RIGHTS (S-1-3-4, so legt pytest seine Ordner an) -, und fuer Authentifizierte
    # Benutzer an aendern.txt, nicht an lesen.txt; nie fuer Administratoren oder SYSTEM.
    # Nachher: niemand.
    ich = ergebnis["ich"]
    vorher = set(ergebnis["vorher"])
    assert str(acl / "aendern.txt") + ": S-1-5-11" in vorher
    assert str(acl / "lesen.txt") + ": S-1-5-11" not in vorher
    # Der Besitzer zaehlt mit: Er darf die Rechte immer aendern.
    assert str(acl) + ": Besitzer " + ich in vorher
    for eintrag in (acl, acl / "unten", acl / "unten" / "tief.txt", acl / "lesen.txt"):
        assert [z for z in vorher if z.rsplit(": ", 1) in ([str(eintrag), ich],
                                                          [str(eintrag), "S-1-3-4"])], eintrag
    assert not [z for z in vorher if z.endswith((": S-1-5-18", ": S-1-5-32-544"))]
    # Nachher (das eigene Konto spielt die Administratoren): niemand sonst, auch nicht die
    # Authentifizierten Benutzer an aendern.txt und nicht OWNER RIGHTS.
    assert ergebnis["nachher"] == []
    assert ergebnis["verweis_haerte"] == "kein Wurf"
    assert ergebnis["verweis_funde"] == ("WIRFT: " + str(verweis / "weg")
                                         + " ist ein Verweis - von Hand pruefen und entfernen.")
    assert "S-1-5-11" in ergebnis["ziel_regeln"], ergebnis["ziel_regeln"]


def test_nachzug_wartet_nur_auf_das_spielschema(gemessen):
    """Fehlt-ImSpielschema (datenbank_einrichten.ps1 -NurPruefen) nennt genau die Luecken der
    Einrichtung im Spielschema - und nie eine eigene Tabelle: Die entsteht erst in der ganzen
    Einrichtung, ein Warten auf sie kaeme nie an."""
    assert gemessen["spielschema_fehlt"] == []
    assert sorted(gemessen["spielschema_fehlt_luecke"]) == sorted([
        "In freimarken.kassen fehlen die Spalten mark",
        "Tabelle freimarken_test.team fehlt",
    ])
    # Gegenprobe: Dieselbe Luecke hat eine eigene Tabelle, und die Einrichtung des Managers
    # sieht sie - der Nachzug nicht.
    assert gemessen["manager_fehlt_luecke"] == ["Tabelle spielerseite_test.bestellstand fehlt"]
    assert not any("spielerseite" in f.split(" ")[1].split(".")[0]
                   for f in gemessen["spielschema_fehlt_luecke"])


def test_nur_pruefen_schreibt_nichts_und_schickt_nichts():
    """Der Nachzug laeuft bei laufender Seite: bis zum Ende von -NurPruefen nur Lesen."""
    text = _text(EINRICHTEN)
    assert "[switch]$NurPruefen" in text
    anfang = text.index("if ($NurPruefen) {")
    davor = text[text.index("# --- 1. Listen"):anfang]
    block = text[anfang:text.index("# --- 5. Netzmuster")]
    assert anfang < text.index("foreach ($rolle in $ROLLEN)")
    for verboten in ("WriteAllText", "icacls", "New-Item", "Sperre-FuerSeite -",
                     "Beschraenke-FuerSeite -", "Lege-Seitentabellen-An -"):
        assert verboten not in davor and verboten not in block, verboten
    # Vor dem Block genau eine Anfrage an MariaDB: die lesende Spaltenabfrage.
    assert davor.count("Rufe-Mariadb ") == 1
    assert "$abfrage = Baue-Spaltenabfrage" in davor and "-Sql $abfrage" in davor
    assert "Rufe-Mariadb" not in block
    assert "Fehlt-ImSpielschema -Leseliste $leseliste " in block
    assert block.count("exit 0") == 1 and block.count("exit 1") == 1


def test_zugangsdatei_bekommt_ihre_rechte_vor_dem_geheimnis():
    """Begutachtung vom 30.11.2026: Eine neue Zugangsdatei erbt das Leserecht des Kontos der
    Seite. Die Rechte kommen darum VOR dem Kennwort - fuer beide Dateien, und mit derselben
    Regel wie in der Installation."""
    text = _text(EINRICHTEN)
    b = text[text.index("# --- b. Zugangsdatei"):text.index("# --- c. Schemata")]
    schreiben = b.index("[System.IO.File]::WriteAllText($zugang")
    leer = b.index("New-Item -ItemType File -Path $zugang")
    assert leer < b.index("Sperre-FuerSeite -Pfad $zugang") < schreiben
    assert leer < b.index("Beschraenke-FuerSeite -Pfad $zugang") < schreiben
    regel = '"*S-1-5-32-544:(F)" "*S-1-5-18:(F)" ("*" + $sid + ":(R)")'
    assert "/inheritance:r /grant:r " + regel in text
    assert '"/inheritance:r", "/grant:r", "*S-1-5-32-544:(F)", "*S-1-5-18:(F)", "${wer}:(R)"' \
        in _text(INSTALLATION)
