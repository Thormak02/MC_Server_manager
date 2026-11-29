# Startet die Spielerseite der Freimarken (Plan 12b.6) - eigener Prozess, eigenes venv.
#
#   python -m uvicorn spielerseite.main:app --host 127.0.0.1 --port 8001
#          --proxy-headers --forwarded-allow-ips 127.0.0.1 --http httptools
#          --no-access-log --log-level error
#
# Warum jede Angabe:
#   --host 127.0.0.1      Von aussen nur ueber Caddy (deploy/Caddyfile), nie direkt.
#   --proxy-headers und --forwarded-allow-ips 127.0.0.1
#                         Hinter Caddy ist die Gegenstelle immer 127.0.0.1. Erst mit
#                         beiden nimmt uvicorn die Besucheradresse aus X-Forwarded-For -
#                         sonst zaehlt die Bremse der Code-Eingabe alle Besucher als einen.
#                         Vertraut wird nur 127.0.0.1, also nur Caddy.
#   --http httptools      Der Parser fuer HTTP, fest eingestellt. Ohne die Angabe naehme
#                         uvicorn httptools nur, wenn es sich laden laesst, sonst h11 (so
#                         steht es in uvicorn/protocols/http/auto.py); die Zusage zu
#                         --log-level error unten gilt fuer httptools, mit h11 nicht in jedem
#                         Fall. httptools kommt mit uvicorn[standard] aus
#                         spielerseite/requirements.txt (laut den Paketangaben von uvicorn
#                         0.35 auch unter Windows). Laesst es sich nicht laden, endet uvicorn
#                         gleich beim Start mit Code 1 und dem Grund in uvicorn.err.log
#                         (gemessen), statt still h11 zu nehmen.
#   --no-access-log       Die Datenschutzerklaerung der Seite sagt: keine Zugriffsprotokolle.
#   --log-level error     stderr ist uvicorn.err.log, und das hat bis zum naechsten Start von
#                         uvicorn keine Grenze. Auf INFO schriebe uvicorn auch ohne
#                         Zugriffsprotokoll je WebSocket-Versuch Zeilen mit Besucheradresse und
#                         Pfad samt Abfrage. Auf WARNING schriebe es je Anfrage eine Zeile, die
#                         sein Parser abweist (eine Methode, die er nicht kennt, CONNECT, rohe
#                         Nicht-ASCII-Bytes im Ziel - Caddy reicht all das weiter) oder die
#                         einen Upgrade-Kopf ohne websocket traegt. Auf ERROR bleibt je Anfrage
#                         nur ein Programmfehler der Seite, nachdem ihre Antwort begonnen hat:
#                         eine Zeile "ASGI callable returned without completing response."
#                         ohne Adresse und Pfad (im Quelltext nachgelesen: httptools und
#                         websockets). Gemessen an uvicorn 0.35 mit diesen Argumenten: FOOBAR,
#                         CONNECT, rohe Bytes in Abfrage und Pfad, Upgrade: foo, ein
#                         WebSocket-Handschlag und ein gewoehnliches GET schreiben auf ERROR
#                         keine Zeile (mit warning die meisten je eine).
#
# NIE "app.main" in der Kommandozeile: Die Stopp- und Neustartwege des Managers
# (scripts/restart_startup_task.ps1, "scripts/Manager stoppen.bat") beenden jeden
# python-Prozess, auf den 'uvicorn' und 'app\.main' passen, und "Manager starten.bat"
# hielte den Manager sonst fuer laufend. Die Probe spielerseite/tests/test_betrieb.py
# haelt diese Muster gegen die Kommandozeile unten; dazu prueft das Skript selbst vor
# jedem Start.
#
# Eigenes venv .venv-spielerseite aus spielerseite/requirements.txt, nicht das .venv des
# Managers. Fehlt es, wird es angelegt - dafuer braucht das Konto Schreibrecht im
# Repo-Ordner. Das eingeschraenkte Konto der geplanten Aufgabe hat es nicht; darum legt
# install_spielerseite_task.ps1 das venv vorher an (-NurEinrichten), und
# deploy_from_github.ps1 haelt es nach jedem Update aktuell.
#
# Vor dem Start prueft das Skript das Konto (-OhneRechteprobe schaltet das ab, etwa fuer
# einen Probelauf von Hand): Laeuft es als SYSTEM oder mit Adminrechten, kann es die
# Zugangsdaten des Managers lesen oder in den Repo-Ordner schreiben, startet die Seite
# NICHT. Ebenso, wenn es im Ordner von Caddy (-CaddyOrdner) schreiben kann: Caddy laeuft
# als SYSTEM, die Dienst-exe nssm.exe liegt dort und startet caddy.exe mit dem Caddyfile.
# Liegt die Dienst-exe woanders, gibt install_spielerseite_task.ps1 ihren Ordner mit
# (-CaddyDienstOrdner); dort gilt dieselbe Probe. Gibt es einen Ordner nicht, wird dort
# nichts gemessen. Die Seite ist von aussen erreichbar; eine Luecke darin soll nicht an die
# Rechte des Managers oder von Caddy kommen (Plan 12b.1).
#
# Protokolle in data\spielerseite\protokoll\ - nirgends ein Seitenaufruf:
#   seite.log         Die Meldungen der Seite selbst (spielerseite/main.py richtet es ein):
#                     hoechstens 1 MB, dann rollt es nach seite.log.1 (eine Vorgaengerdatei).
#                     Ein Programmfehler steht dort nur mit Methode, Schablone der Route, Art
#                     und Stelle (spielerseite/sicherheit.py), ohne Meldung und Traceback.
#   bibliotheken.log  Die Warnungen fremder Bibliotheken (eigener Handler an der Wurzel,
#                     ebenfalls main.py): eigene Grenze, hoechstens 1 MB und eine
#                     Vorgaengerdatei - ein Schwall davon rollt seite.log nicht hinaus.
#   uvicorn.err.log   Nur Fehler von uvicorn selbst (--log-level error, siehe oben); ein Lauf
#                     ohne Stoerung laesst sie leer, auch Start und Stopp stehen nicht darin.
#                     Dass Caddy jede Anfrage mit Upgrade-Kopf selbst beantwortet
#                     (deploy/Caddyfile), nimmt der Seite nur Arbeit ab; klein haelt die
#                     Datei die Stufe. Laesst sich seite.log nicht oeffnen, stehen hier die
#                     Warnungen und Fehler der Seite und die Warnungen fremder Bibliotheken;
#                     die INFO-Zeilen der Seite (etwa zum angelegten Schema) gehen dann
#                     verloren. main.py haengt dann gar nichts an, auch nicht fuer
#                     bibliotheken.log. Laesst sich nur bibliotheken.log nicht oeffnen,
#                     stehen hier nur die Warnungen fremder Bibliotheken.
#   uvicorn.out.log   Bleibt leer (kein Zugriffsprotokoll). Beide bei jedem Start neu, die
#                     vorige bleibt als *.vorher.log.
#   start.log         Dieses Skript: jeder Start von uvicorn und jedes Ende, das es selbst
#                     erlebt (Absturz, Startfehler). Ist die Datei groesser als 1 MB, legt es
#                     sie vor der naechsten Zeile als start.log.vorher beiseite (eine
#                     Vorgaengerdatei). Ein Stopp ueber die Aufgabe
#                     (spielerseite_neustarten.ps1, also auch ein Update) oder ein
#                     Rechnerneustart steht nicht darin: Dabei endet dieses Skript vor uvicorn.
# Endet uvicorn, startet das Skript es nach 10 Sekunden neu.
[CmdletBinding()]
param(
    [int]$Port = 8001,
    # Nur das venv anlegen bzw. aus requirements.txt aktualisieren, nichts starten.
    [switch]$NurEinrichten,
    [switch]$OhneRechteprobe,
    # Ordner von caddy.exe und Caddyfile; die geplante Aufgabe bekommt ihn von
    # install_spielerseite_task.ps1.
    [string]$CaddyOrdner = "C:\caddy",
    # Ordner der Dienst-exe von Caddy, wenn er NICHT in -CaddyOrdner liegt (die geplante
    # Aufgabe bekommt ihn dann von install_spielerseite_task.ps1); leer: keiner.
    [string]$CaddyDienstOrdner = "",
    # Python, aus dem das venv entsteht. Leer: das Python, auf dem das .venv des Managers
    # beruht (home in .venv\pyvenv.cfg), sonst "python".
    [string]$PythonExe = ""
)

$ErrorActionPreference = "Stop"

$repoRoot        = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot "..")).ProviderPath
$venvOrdner      = Join-Path $repoRoot ".venv-spielerseite"
$venvPython      = Join-Path $repoRoot ".venv-spielerseite\Scripts\python.exe"
$anforderungen   = Join-Path $repoRoot "spielerseite\requirements.txt"
$protokollOrdner = Join-Path $repoRoot "data\spielerseite\protokoll"
$startProtokoll  = Join-Path $protokollOrdner "start.log"
$ausLog          = Join-Path $protokollOrdner "uvicorn.out.log"
$fehlerLog       = Join-Path $protokollOrdner "uvicorn.err.log"

if ($Port -lt 1024 -or $Port -gt 65535 -or $Port -eq 8000 -or $Port -eq 8100) {
    throw "Port $Port geht nicht: 1024 bis 65535, und nicht 8000 (Manager) oder 8100 (BlueMap)."
}

# Die Argumente von uvicorn - an GENAU dieser einen Stelle. Die Probe liest diesen Block,
# und danach laesst sie die Liste nur zweimal lesen: von Start-Process und in der
# Kommandozeile. Jede weitere Nennung ist ein Befund; was der Leser nicht sieht, steht bei
# ihm (spielerseite/tests/hilfen.py, starter_argumente).
$uvicornArgumente = @(
    "-m", "uvicorn", "spielerseite.main:app",
    "--host", "127.0.0.1",
    "--port", "$Port",
    "--proxy-headers",
    "--forwarded-allow-ips", "127.0.0.1",
    "--http", "httptools",
    "--no-access-log",
    "--log-level", "error"
)

function Schreibe-Start([string]$text) {
    $zeile = (Get-Date -Format "yyyy-MM-dd HH:mm:ss") + "  " + $text
    Write-Host $zeile
    try {
        if ((Test-Path -LiteralPath $startProtokoll) -and (Get-Item -LiteralPath $startProtokoll).Length -gt 1MB) {
            Move-Item -LiteralPath $startProtokoll -Destination ($startProtokoll + ".vorher") -Force
        }
        Add-Content -LiteralPath $startProtokoll -Value $zeile -Encoding UTF8
    } catch { }
}

function Finde-Basispython {
    if (-not [string]::IsNullOrWhiteSpace($PythonExe)) { return $PythonExe }
    $konfiguration = Join-Path $repoRoot ".venv\pyvenv.cfg"
    if (Test-Path -LiteralPath $konfiguration) {
        foreach ($zeile in @(Get-Content -LiteralPath $konfiguration)) {
            if ($zeile -match '^\s*home\s*=\s*(.+?)\s*$') {
                $kandidat = Join-Path $Matches[1] "python.exe"
                if (Test-Path -LiteralPath $kandidat) { return $kandidat }
            }
        }
    }
    return "python"
}

function Richte-VenvEin {
    # pip schreibt Hinweise auf den Fehlerkanal; entschieden wird am Rueckgabewert.
    $ErrorActionPreference = "Continue"
    if (-not (Test-Path -LiteralPath $venvPython)) {
        $basis = Finde-Basispython
        Write-Host "Lege .venv-spielerseite an (Python: $basis) ..."
        & $basis -m venv $venvOrdner
        if ($LASTEXITCODE -ne 0 -or -not (Test-Path -LiteralPath $venvPython)) {
            throw "Das venv .venv-spielerseite liess sich nicht anlegen (Python: $basis)."
        }
    }
    & $venvPython -m pip install --disable-pip-version-check --no-input -r $anforderungen
    if ($LASTEXITCODE -ne 0) {
        throw "pip install -r spielerseite\requirements.txt ist gescheitert (Code $LASTEXITCODE)."
    }
}

function Pruefe-Konto {
    # Gemessen, nicht gerechnet: Das Konto versucht, was es nicht koennen darf.
    $ich = [Security.Principal.WindowsIdentity]::GetCurrent()
    if ($ich.User.Value -eq "S-1-5-18") { "laeuft als SYSTEM" }
    $rolle = New-Object Security.Principal.WindowsPrincipal($ich)
    if ($rolle.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
        "laeuft mit Administratorrechten"
    }
    foreach ($geheim in @("data\freimarken\datenbank.properties", ".env", "data\mc_server_manager.db")) {
        $pfad = Join-Path $repoRoot $geheim
        try {
            $strom = [System.IO.File]::Open($pfad, [System.IO.FileMode]::Open,
                [System.IO.FileAccess]::Read, [System.IO.FileShare]::ReadWrite)
            $strom.Dispose()
            "kann $geheim lesen"
        } catch { }
    }
    foreach ($ordner in @("data\freimarken", "managed_servers")) {
        $pfad = Join-Path $repoRoot $ordner
        try {
            if ([System.IO.Directory]::Exists($pfad)) {
                [void][System.IO.Directory]::GetFileSystemEntries($pfad)
                "kann den Inhalt von $ordner lesen"
            }
        } catch { }
    }
    $probe = Join-Path $repoRoot ("schreibprobe-" + [guid]::NewGuid().ToString("N") + ".tmp")
    try {
        [System.IO.File]::WriteAllText($probe, "")
        Remove-Item -LiteralPath $probe -Force -ErrorAction SilentlyContinue
        "kann in den Repo-Ordner schreiben"
    } catch { }
    # Dieselbe Probe in jedem Ordner, aus dem der Dienst caddy als SYSTEM startet.
    foreach ($ort in @(
            @{ Ordner = $CaddyOrdner; Satz = "kann in den Caddy-Ordner $CaddyOrdner schreiben" },
            @{ Ordner = $CaddyDienstOrdner; Satz = "kann in den Ordner der Dienst-exe von Caddy $CaddyDienstOrdner schreiben" })) {
        if ([string]::IsNullOrWhiteSpace($ort.Ordner) -or -not [System.IO.Directory]::Exists($ort.Ordner)) { continue }
        $probe = Join-Path $ort.Ordner ("schreibprobe-" + [guid]::NewGuid().ToString("N") + ".tmp")
        try {
            [System.IO.File]::WriteAllText($probe, "")
            Remove-Item -LiteralPath $probe -Force -ErrorAction SilentlyContinue
            $ort.Satz
        } catch { }
    }
}

if ($NurEinrichten) {
    Richte-VenvEin
    Write-Host ".venv-spielerseite ist eingerichtet."
    exit 0
}

if (-not (Test-Path -LiteralPath $venvPython)) { Richte-VenvEin }
New-Item -ItemType Directory -Force -Path $protokollOrdner | Out-Null

$kommandozeile = '"' + $venvPython + '" ' + ($uvicornArgumente -join " ")
if ($kommandozeile -match 'app\.main') {
    Schreibe-Start "ABBRUCH: Die Kommandozeile enthaelt app.main - die Stoppwege des Managers wuerden die Spielerseite beenden: $kommandozeile"
    exit 1
}

if (-not $OhneRechteprobe) {
    $befunde = @(Pruefe-Konto)
    if ($befunde.Count -gt 0) {
        $wer = [Security.Principal.WindowsIdentity]::GetCurrent().Name
        Schreibe-Start ("ABBRUCH: Das Konto $wer ist nicht eingeschraenkt genug: " + ($befunde -join "; ") +
            ". Abhilfe: scripts\install_spielerseite_task.ps1 setzt die Dateirechte.")
        exit 1
    }
}

Set-Location -LiteralPath $repoRoot
$env:PYTHONUNBUFFERED = "1"
# Das Konto darf im Repo-Ordner nicht schreiben; ohne diese Zeile versuchte Python es
# bei jedem Start fuer __pycache__.
$env:PYTHONDONTWRITEBYTECODE = "1"

while ($true) {
    foreach ($log in @($ausLog, $fehlerLog)) {
        if (Test-Path -LiteralPath $log) {
            Move-Item -LiteralPath $log -Destination ($log -replace '\.log$', '.vorher.log') -Force -ErrorAction SilentlyContinue
        }
    }
    Schreibe-Start "Start: $kommandozeile"
    try {
        $prozess = Start-Process -FilePath $venvPython -ArgumentList $uvicornArgumente -WorkingDirectory $repoRoot -NoNewWindow -PassThru -Wait -RedirectStandardOutput $ausLog -RedirectStandardError $fehlerLog
        Schreibe-Start "uvicorn endete mit Code $($prozess.ExitCode); neuer Start in 10 Sekunden."
    } catch {
        Schreibe-Start "uvicorn liess sich nicht starten: $($_.Exception.Message); neuer Versuch in 10 Sekunden."
    }
    Start-Sleep -Seconds 10
}
