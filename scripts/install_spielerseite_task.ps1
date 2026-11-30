# Geplante Aufgabe "freimarken-spielerseite" einrichten (Plan 12b.6, "Adresse und Betrieb").
#
# Vorbild: scripts/install_startup_task.ps1 (Manager). Anders als dort:
#   - Die Aufgabe laeuft NICHT als SYSTEM, sondern unter einem eingeschraenkten Konto, das
#     hier angegeben werden muss. Die Spielerseite ist von aussen erreichbar; eine Luecke
#     darin soll nicht die Rechte des Managers haben (Plan 12b.1).
#   - Sie startet scripts/spielerseite_starten.ps1 (eigenes venv, 127.0.0.1, eigener Port).
#   - Sie setzt die Dateirechte, die das Konto braucht, und nimmt ihm, was es nicht
#     braucht (Abschnitt "Dateirechte" unten).
#
# Das Konto:
#   - ein eigenes lokales Konto ohne Adminrechte (empfohlen). Das Skript fragt nach dessen
#     Kennwort; Windows legt es in der Aufgabe ab, damit sie beim Systemstart ohne
#     Anmeldung laeuft.
#   - oder LOKALER DIENST: -Konto S-1-5-19 (ohne Kennwort; teilt sich die Rechte dann aber
#     mit jedem anderen Dienst unter diesem Konto).
#   SYSTEM und Mitglieder der Administratoren werden abgewiesen.
#
# Ausfuehren in einer Admin-PowerShell im Repo-Ordner, zum Beispiel:
#   powershell -NoProfile -ExecutionPolicy Bypass -File scripts\install_spielerseite_task.ps1 -Konto spielerseite
#
# Wiederholbar: Ein zweiter Lauf stoppt die laufende Seite, setzt Aufgabe und Rechte neu
# und startet sie wieder.
[CmdletBinding()]
param(
    # Name (z.B. "spielerseite" oder "RECHNER\spielerseite") oder SID (z.B. "S-1-5-19").
    [string]$Konto = "",
    [int]$Port = 8001,
    # Anmeldedaten des Kontos; fehlen sie, fragt das Skript.
    [System.Management.Automation.PSCredential]$Anmeldung = $null,
    # Dateirechte nicht anfassen (dann startet die Seite nur, wenn sie schon stimmen).
    [switch]$OhneRechte,
    # Python, aus dem .venv-spielerseite entsteht, falls es fehlt (siehe spielerseite_starten.ps1).
    [string]$PythonExe = "",
    # Ordner von caddy.exe und Caddyfile (docs/reverse_proxy_setup.md, Schritt 4 und 5).
    [string]$CaddyOrdner = "C:\caddy"
)

$ErrorActionPreference = "Stop"
$TASK = "freimarken-spielerseite"

function Schritt($text)  { Write-Host "`n==> $text" -ForegroundColor Cyan }
function Gut($text)      { Write-Host "    $text" -ForegroundColor Green }
function Hinweis($text)  { Write-Host "    $text" -ForegroundColor Yellow }
function Schlecht($text) { Write-Host "    $text" -ForegroundColor Red }

if ([string]::IsNullOrWhiteSpace($Konto)) {
    Write-Host "Ohne Konto keine Aufgabe: Bitte mit -Konto das eingeschraenkte Windows-Konto angeben, unter dem die Spielerseite laufen soll (nicht SYSTEM, kein Administrator)." -ForegroundColor Red
    exit 1
}

$istAdmin = ([Security.Principal.WindowsPrincipal] `
    [Security.Principal.WindowsIdentity]::GetCurrent()
    ).IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
if (-not $istAdmin) {
    Write-Host "Dieses Skript braucht eine Admin-PowerShell." -ForegroundColor Red
    exit 1
}

if ($Port -lt 1024 -or $Port -gt 65535 -or $Port -eq 8000 -or $Port -eq 8100) {
    Write-Host "Port $Port geht nicht: 1024 bis 65535, und nicht 8000 (Manager) oder 8100 (BlueMap)." -ForegroundColor Red
    exit 1
}

$repoRoot      = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot "..")).ProviderPath
$startSkript   = Join-Path $repoRoot "scripts\spielerseite_starten.ps1"
$steuerung     = Join-Path $repoRoot "scripts\spielerseite_neustarten.ps1"
$venvKonfig    = Join-Path $repoRoot ".venv-spielerseite\pyvenv.cfg"
$datenOrdner   = Join-Path $repoRoot "data"
$seitenOrdner  = Join-Path $repoRoot "data\spielerseite"
$protokoll     = Join-Path $repoRoot "data\spielerseite\protokoll"
$zugangsDatei  = Join-Path $repoRoot "data\spielerseite\zugang.properties"
$managerEnv    = Join-Path $repoRoot ".env"
$managerZugang = Join-Path $repoRoot "data\spielerseite\manager_zugang.properties"
$serverOrdner  = Join-Path $repoRoot "managed_servers"
$windowsPowerShell = Join-Path $env:WINDIR "System32\WindowsPowerShell\v1.0\powershell.exe"
# Ohne Schraegstrich am Ende: In "C:\caddy\" der Aufgabe hiesse \" ein Anfuehrungszeichen.
$CaddyOrdner = $CaddyOrdner.TrimEnd('\')

foreach ($pfad in @($startSkript, $steuerung, $windowsPowerShell)) {
    if (-not (Test-Path -LiteralPath $pfad)) { Schlecht "Nicht gefunden: $pfad"; exit 1 }
}

# --- Konto pruefen --------------------------------------------------------------------
Schritt "Konto pruefen"
try {
    if ($Konto -match '^\*?(S-1-[0-9-]+)$') {
        $sid = New-Object System.Security.Principal.SecurityIdentifier($Matches[1])
    } else {
        $sid = (New-Object System.Security.Principal.NTAccount($Konto)).Translate([System.Security.Principal.SecurityIdentifier])
    }
    $kontoName = $sid.Translate([System.Security.Principal.NTAccount]).Value
} catch {
    Schlecht "Das Konto '$Konto' gibt es auf diesem Rechner nicht."
    exit 1
}
$dienstkonto = @("S-1-5-19", "S-1-5-20") -contains $sid.Value
if ($sid.Value -eq "S-1-5-18") {
    Schlecht "SYSTEM ist kein eingeschraenktes Konto - die Seite darf fast nichts (Plan 12b.1)."
    exit 1
}
if (-not $dienstkonto -and -not $sid.IsAccountSid()) {
    Schlecht "'$kontoName' ist kein Benutzerkonto (sondern z.B. eine Gruppe)."
    exit 1
}
if (-not $dienstkonto) {
    # Ueber die SID der Gruppe, nicht ihren Namen: Der heisst je nach Sprache anders.
    $adminGruppe = (New-Object System.Security.Principal.SecurityIdentifier("S-1-5-32-544")).Translate([System.Security.Principal.NTAccount]).Value.Split("\")[-1]
    $istMitglied = $false
    try {
        $gruppe = [ADSI]("WinNT://./" + $adminGruppe + ",group")
        foreach ($mitglied in @($gruppe.Invoke("Members"))) {
            $roh = $mitglied.GetType().InvokeMember("objectSid", "GetProperty", $null, $mitglied, $null)
            $mitgliedSid = New-Object System.Security.Principal.SecurityIdentifier($roh, 0)
            if ($mitgliedSid.Value -eq $sid.Value) { $istMitglied = $true }
        }
    } catch {
        Schlecht "Die Mitglieder der Gruppe $adminGruppe liessen sich nicht lesen: $($_.Exception.Message)"
        exit 1
    }
    if ($istMitglied) {
        Schlecht "'$kontoName' ist Mitglied der $adminGruppe - das ist kein eingeschraenktes Konto."
        exit 1
    }
}
Gut "Konto: $kontoName ($($sid.Value))"
Hinweis "Geprueft ist die direkte Mitgliedschaft bei den Administratoren; eine Domaenengruppe darin nicht."

# --- venv -------------------------------------------------------------------------------
Schritt "venv .venv-spielerseite einrichten"
& $steuerung -Was stoppen | Out-Null
try {
    & $startSkript -Port $Port -NurEinrichten -PythonExe $PythonExe
    if ($LASTEXITCODE -ne 0) { throw "spielerseite_starten.ps1 -NurEinrichten endete mit Code $LASTEXITCODE." }
} catch {
    Schlecht "Das venv liess sich nicht einrichten: $($_.Exception.Message)"
    exit 1
}
$basis = ""
foreach ($zeile in @(Get-Content -LiteralPath $venvKonfig)) {
    if ($zeile -match '^\s*home\s*=\s*(.+?)\s*$') { $basis = $Matches[1] }
}
# Das venv startet das Python unter "home"; das Konto muss es also lesen und ausfuehren
# duerfen. Ein Python, das nur fuer einen Benutzer installiert ist, liegt in dessen Profil,
# und dort hat ein anderes Konto keinen Zutritt.
$profilOrdner = Join-Path $env:SystemDrive "Users"
if ($basis -like "$profilOrdner\*" -and $basis -notlike "$profilOrdner\Public\*") {
    Schlecht "Das venv beruht auf einem Python im Profil eines Benutzers: $basis"
    Schlecht "Das Konto $kontoName darf es nicht ausfuehren. Abhilfe: Python fuer alle Benutzer"
    Schlecht "installieren (winget install --id Python.Python.3.12 --scope machine), den Ordner"
    Schlecht ".venv-spielerseite loeschen und dieses Skript mit -PythonExe und dem Pfad zu"
    Schlecht "dessen python.exe erneut starten."
    exit 1
}
Gut "Python des venv: $basis"

# --- Datenbank --------------------------------------------------------------------------
# Schemata, Konten, Rechte und die Tabellen der Seite in EINEM Lauf
# (spielerseite\skripte\datenbank_einrichten.ps1), VOR den Dateirechten: Erst dann gibt es
# zugang.properties und manager_zugang.properties fuer die Zeilen unten. Ein Fehler haelt
# die Einrichtung nicht auf; jedes Update ueber den Manager ruft das Skript erneut. Am Ende
# endet die Installation dann mit Code 2 (die Seite laeuft, die Datenbank nicht ganz).
Schritt "Datenbank einrichten"
& powershell.exe -NoProfile -ExecutionPolicy Bypass -File (Join-Path $repoRoot "spielerseite\skripte\datenbank_einrichten.ps1")
$datenbankCode = $LASTEXITCODE
if ($datenbankCode -eq 0) {
    Gut "Datenbank vollstaendig eingerichtet"
} else {
    Hinweis "datenbank_einrichten.ps1 endete mit Code $LASTEXITCODE (Ausgabe oben); das naechste"
    Hinweis "Update ueber den Manager ruft es erneut."
}

# --- Dateirechte ------------------------------------------------------------------------
#
# Was das Konto braucht:
#   Repo-Ordner              Lesen und Ausfuehren (Code, Startskript, .venv-spielerseite)
#   data\spielerseite        Lesen (.env der Seite, zugang.properties)
#   data\spielerseite\protokoll  Aendern (Ausgabe von uvicorn, start.log, seite.log,
#                            bibliotheken.log)
# Was es NICHT darf - ausdruecklich verweigert, nur fuer dieses Konto:
#   Repo-Ordner              Schreiben, Loeschen, Rechte oder Besitz aendern. Ein Ordner
#                            direkt unter C:\ erbt sonst "Authentifizierte Benutzer: Aendern",
#                            und eine Luecke in der Seite koennte Skripte umschreiben, die
#                            der Manager als SYSTEM ausfuehrt.
#   data\ (ausser data\spielerseite)  Inhalte lesen - dort liegen root.passwort, die
#                            Datenbank des Managers und was er sonst dort ablegt.
#   managed_servers\         Inhalte lesen - dort liegen die Spielserver des Managers, und
#                            in plugins\Freimarken\config.yml steht das Kennwort des
#                            Plugin-Benutzers mit allen Rechten auf das Spielschema.
#                            Liegen Server woanders, gilt das dort genauso (von Hand).
#   .env im Repo-Ordner      Inhalt lesen - das Geheimnis des Managers.
#   Caddy-Ordner             Dasselbe wie beim Repo-Ordner. Caddy laeuft als Dienst unter
#   (-CaddyOrdner)           SYSTEM: Die Dienst-exe nssm.exe liegt dort und startet caddy.exe
#                            mit dem Caddyfile, das die Admin-Schnittstelle abschaltet
#                            ("admin off"). Auch dieser Ordner erbt von C:\ "Authentifizierte
#                            Benutzer: Aendern"; das Konto koennte sonst Caddy eine eigene
#                            Konfiguration, eine eigene caddy.exe oder eine eigene nssm.exe
#                            unterschieben. Fehlt der Ordner, sagt es ein Hinweis. Liegt die
#                            Dienst-exe woanders, siehe "Dienst-exe von Caddy" unten.
# Eine ausdrueckliche Erlaubnis an einem Unterordner geht einer geerbten Verweigerung vor;
# darum wirkt die Erlaubnis auf data\spielerseite trotz der Verweigerung auf data\.
# zugang.properties lesen nur Administratoren, SYSTEM und dieses Konto.
function Setze-Recht {
    param([string]$Pfad, [string[]]$Argumente)
    & icacls.exe $Pfad @Argumente | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "icacls $Pfad $($Argumente -join ' ') endete mit Code $LASTEXITCODE." }
    Gut ("{0}  {1}" -f $Pfad, ($Argumente -join " "))
}

New-Item -ItemType Directory -Force -Path $protokoll | Out-Null
$wer = "*" + $sid.Value
# Schreiben, Anhaengen, Attribute, Loeschen, Unterordner loeschen, Rechte und Besitzer
# aendern - vererbt auf Ordner und Dateien. Eine Regel fuer Repo- und Caddy-Ordner.
$schreibVerbot = "${wer}:(OI)(CI)(WD,AD,WEA,WA,DE,DC,WDAC,WO)"
if ($OhneRechte) {
    Hinweis "Dateirechte werden nicht angefasst (-OhneRechte)."
} else {
    Schritt "Dateirechte fuer $kontoName setzen"
    try {
        Setze-Recht $repoRoot     @("/grant", "${wer}:(OI)(CI)(RX)")
        Setze-Recht $repoRoot     @("/deny",  $schreibVerbot)
        Setze-Recht $datenOrdner  @("/deny",  "${wer}:(OI)(CI)(RD)")
        Setze-Recht $seitenOrdner @("/grant", "${wer}:(OI)(CI)(RX)")
        Setze-Recht $protokoll    @("/grant", "${wer}:(OI)(CI)(M)")
        if (Test-Path -LiteralPath $serverOrdner) {
            Setze-Recht $serverOrdner @("/deny", "${wer}:(OI)(CI)(RD)")
        }
        if (Test-Path -LiteralPath $managerEnv) {
            Setze-Recht $managerEnv @("/deny", "${wer}:(RD)")
        }
        # Der Zugang des Managers: data\spielerseite vererbt Leserecht, und mit dieser Datei
        # haette das Konto die Rechte des Managers. Dieselbe Sperre setzt
        # datenbank_einrichten.ps1 bei jedem Update.
        if (Test-Path -LiteralPath $managerZugang) {
            Setze-Recht $managerZugang @("/deny", "${wer}:(RD)")
        }
        if (Test-Path -LiteralPath $zugangsDatei) {
            Setze-Recht $zugangsDatei @("/inheritance:r", "/grant:r", "*S-1-5-32-544:(F)", "*S-1-5-18:(F)", "${wer}:(R)")
        } else {
            Hinweis "zugang.properties fehlt noch - der Schritt 'Datenbank einrichten' oben nennt den"
            Hinweis "Grund; danach dieses Skript erneut, damit die Datei nur fuer $kontoName lesbar wird."
        }
        if (Test-Path -LiteralPath $CaddyOrdner -PathType Container) {
            Setze-Recht $CaddyOrdner @("/deny", $schreibVerbot)
        } else {
            Hinweis "Den Caddy-Ordner $CaddyOrdner gibt es nicht - dort ist nichts gesperrt. Liegt Caddy"
            Hinweis "woanders, dieses Skript mit -CaddyOrdner erneut; kommt Caddy erst noch, danach erneut."
        }
    } catch {
        Schlecht $_.Exception.Message
        exit 1
    }
}

# --- Dienst-exe von Caddy ---------------------------------------------------------------
#
# Der Dienst caddy laeuft als SYSTEM. Seine Dienst-exe (bei NSSM nssm.exe, nicht caddy.exe)
# startet der Dienststeuerungsmanager bei jedem Start des Dienstes. Kann das Konto in ihrem
# Ordner schreiben, kann es sie umbenennen und eine eigene hinlegen (eine laufende exe laesst
# sich nicht ueberschreiben, aber umbenennen). Liegt sie in $CaddyOrdner, deckt die Sperre
# oben sie mit. Liegt sie woanders, aendert dieses Skript dort KEINE Rechte - das koennte
# System32 oder der Ordner eines fremden Programms sein -, warnt deutlich und gibt den Ordner
# dem Starter als weiteren Pruefordner mit (-CaddyDienstOrdner, wie -CaddyOrdner): Kann das
# Konto dort schreiben, startet die Seite nicht.

# Der Ordner der Dienst-exe aus PathName von Win32_Service, ohne Backslash am Ende; leer,
# wenn keine exe mit vollem Pfad zu erkennen ist. PathName ist die ganze Kommandozeile:
# "C:\a b\x.exe" -arg, C:\a\x.exe -arg oder, ohne Anfuehrung, C:\a b\x.exe -arg.
function Ordner-Der-DienstExe([string]$PfadName) {
    $zeile = [Environment]::ExpandEnvironmentVariables([string]$PfadName).Trim()
    if ($zeile -match '^"([^"]+)"') {
        $exe = $Matches[1]
    } elseif ($zeile -match '^(.+?\.exe)(\s|$)') {
        $exe = $Matches[1]
    } else {
        return ""
    }
    # Voll heisst hier: Laufwerk mit Trenner (C:\... oder C:/...) oder zwei Trenner vorn (UNC,
    # \\rechner\freigabe oder //rechner/freigabe); jeder Trenner ist ein Backslash oder ein
    # Schraegstrich, auch gemischt. GetDirectoryName gibt den Ordner dann mit Backslashes.
    # IsPathRooted genuegte nicht: Es ist auch fuer C:tools\x.exe (relativ zum aktuellen
    # Ordner auf C:) und \tools\x.exe (relativ zum aktuellen Laufwerk) wahr, und der Starter
    # loeste solch einen Ordner gegen seinen eigenen Arbeitsordner auf; mit Schraegstrich
    # (C:tools/x.exe, /tools/x.exe) ebenso.
    if ($exe -notmatch '^([A-Za-z]:[\\/]|[\\/]{2})') { return "" }
    try {
        $ordner = [System.IO.Path]::GetDirectoryName($exe)
    } catch { return "" }
    if ([string]::IsNullOrWhiteSpace($ordner)) { return "" }
    $ordner = $ordner.TrimEnd('\')
    # Ein Laufwerk selbst: "C:" hiesse "der aktuelle Ordner auf C:", und "C:\" in der Aufgabe
    # endete mit \" (ein Anfuehrungszeichen).
    if ($ordner -match '^[A-Za-z]:$') { $ordner += '\.' }
    return $ordner
}

# Liegt der Ordner $Pfad in $Ordner oder darunter? Ohne Ruecksicht auf Gross und Klein, auf
# ".." und den Schraegstrich am Ende; C:\caddy2 liegt NICHT in C:\caddy.
function Liegt-Unter([string]$Pfad, [string]$Ordner) {
    try {
        $innen = [System.IO.Path]::GetFullPath($Pfad).TrimEnd('\') + '\'
        $aussen = [System.IO.Path]::GetFullPath($Ordner).TrimEnd('\') + '\'
    } catch { return $false }
    return $innen.StartsWith($aussen, [System.StringComparison]::OrdinalIgnoreCase)
}

# Der Ordner, den der Starter zusaetzlich pruefen soll: der Ordner der Dienst-exe von
# $Dienst, wenn er NICHT in $CaddyOrdner liegt, sonst leer. Aendert nirgends Rechte und sagt,
# was es findet.
function Finde-DienstOrdner([string]$Dienst, [string]$CaddyOrdner) {
    $gefunden = @(Get-CimInstance -ClassName Win32_Service -Filter "Name='$Dienst'" -ErrorAction Stop)
    if ($gefunden.Count -eq 0) {
        Hinweis "Den Dienst $Dienst gibt es noch nicht - seine Dienst-exe ist nicht geprueft. Nach dem"
        Hinweis "Einrichten (docs\reverse_proxy_setup.md, Schritt 5) dieses Skript erneut ausfuehren."
        return ""
    }
    $pfadName = [string]$gefunden[0].PathName
    $ordner = Ordner-Der-DienstExe $pfadName
    $abhilfe = "Abhilfe: nssm.exe nach $CaddyOrdner legen, den Dienst mit $CaddyOrdner\nssm.exe neu einrichten (docs\reverse_proxy_setup.md, Schritt 5) und dieses Skript erneut ausfuehren."
    if ([string]::IsNullOrWhiteSpace($ordner)) {
        Schlecht "WARNUNG: In der Kommandozeile des Dienstes $Dienst ist keine Dienst-exe zu erkennen: $pfadName"
        Schlecht $abhilfe
        return ""
    }
    if (Liegt-Unter $ordner $CaddyOrdner) {
        Gut "Dienst-exe von ${Dienst}: $pfadName (in $CaddyOrdner)"
        return ""
    }
    Schlecht "WARNUNG: Die Dienst-exe von $Dienst liegt nicht in ${CaddyOrdner}: $pfadName"
    Schlecht "Sie laeuft als SYSTEM. Dieses Skript aendert in $ordner KEINE Rechte."
    Schlecht $abhilfe
    Hinweis "Bis dahin prueft der Starter auch $ordner - kann das Konto dort schreiben, startet die Seite nicht."
    return $ordner
}

Schritt "Dienst-exe von Caddy pruefen"
try {
    $dienstOrdner = Finde-DienstOrdner -Dienst "caddy" -CaddyOrdner $CaddyOrdner
} catch {
    Schlecht "Die Dienste liessen sich nicht lesen: $($_.Exception.Message)"
    exit 1
}

# --- Aufgabe ----------------------------------------------------------------------------
Schritt "Geplante Aufgabe '$TASK' anlegen"
$aufgabeArgumente = @(
    "-NoProfile",
    "-NonInteractive",
    "-ExecutionPolicy", "Bypass",
    "-File", "`"$startSkript`"",
    "-Port", "$Port",
    "-CaddyOrdner", "`"$CaddyOrdner`""
)
if (-not [string]::IsNullOrWhiteSpace($dienstOrdner)) {
    $aufgabeArgumente += @("-CaddyDienstOrdner", "`"$dienstOrdner`"")
}
$actionArgs = $aufgabeArgumente -join " "

$action = New-ScheduledTaskAction -Execute $windowsPowerShell -Argument $actionArgs -WorkingDirectory $repoRoot
$trigger = New-ScheduledTaskTrigger -AtStartup
$settings = New-ScheduledTaskSettingsSet `
    -AllowStartIfOnBatteries `
    -DontStopIfGoingOnBatteries `
    -StartWhenAvailable `
    -MultipleInstances IgnoreNew `
    -ExecutionTimeLimit (New-TimeSpan -Hours 0) `
    -RestartCount 999 `
    -RestartInterval (New-TimeSpan -Minutes 1)

if ($dienstkonto) {
    $principal = New-ScheduledTaskPrincipal -UserId $kontoName -LogonType ServiceAccount -RunLevel Limited
    Register-ScheduledTask -TaskName $TASK -Action $action -Trigger $trigger -Settings $settings `
        -Principal $principal -Force | Out-Null
} else {
    if ($null -eq $Anmeldung) {
        $Anmeldung = Get-Credential -UserName $kontoName -Message "Kennwort des Kontos $kontoName fuer die geplante Aufgabe $TASK"
    }
    if ($null -eq $Anmeldung) { Schlecht "Ohne Kennwort des Kontos keine Aufgabe."; exit 1 }
    Register-ScheduledTask -TaskName $TASK -Action $action -Trigger $trigger -Settings $settings `
        -User $kontoName -Password $Anmeldung.GetNetworkCredential().Password -RunLevel Limited -Force | Out-Null
}
Gut "Aufgabe '$TASK' unter $kontoName, beim Systemstart, Neustart bei Absturz"

# --- Starten und pruefen ------------------------------------------------------------------
Schritt "Starten und pruefen"
& $steuerung -Was starten
$ok = $false
foreach ($versuch in 1..40) {
    Start-Sleep -Milliseconds 750
    try {
        $antwort = Invoke-WebRequest -Uri "http://127.0.0.1:$Port/" -UseBasicParsing -TimeoutSec 3
        if ($antwort.StatusCode -eq 200) { $ok = $true; break }
    } catch { }
}
if (-not $ok) {
    Schlecht "Die Seite antwortet nach 30 Sekunden nicht auf http://127.0.0.1:$Port/."
    $info = Get-ScheduledTaskInfo -TaskName $TASK -ErrorAction SilentlyContinue
    if ($info) { Schlecht ("Letztes Ergebnis der Aufgabe: 0x{0:X8}" -f $info.LastTaskResult) }
    foreach ($datei in @("start.log", "seite.log", "bibliotheken.log", "uvicorn.err.log")) {
        $pfad = Join-Path $protokoll $datei
        if (Test-Path -LiteralPath $pfad) {
            Hinweis "--- $datei (Ende) ---"
            Get-Content -LiteralPath $pfad -Tail 15 | ForEach-Object { Hinweis $_ }
        }
    }
    Hinweis "Meldet die Aufgabe einen Anmeldefehler, fehlt dem Konto womoeglich das Recht"
    Hinweis "'Anmelden als Stapelverarbeitungsauftrag' (secpol.msc)."
    exit 1
}
Gut "Die Seite antwortet auf http://127.0.0.1:$Port/"
if ($Port -ne 8001) {
    Hinweis "Port $Port statt 8001: in deploy\Caddyfile den Block der Spielerseite anpassen."
}
if ($datenbankCode -ne 0) {
    Write-Host "`nDie Seite laeuft, die Datenbank ist aber nicht vollstaendig eingerichtet (Code $datenbankCode, Ausgabe oben)." -ForegroundColor Yellow
    exit 2
}
Write-Host "`nFertig. Naechster Schritt: Caddy neu starten - docs\reverse_proxy_setup.md, Spielerseite Schritt 4 (validate, nach $CaddyOrdner kopieren, $CaddyOrdner\nssm.exe restart caddy)." -ForegroundColor Green
exit 0
