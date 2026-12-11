# Spielerseite vollstaendig und ohne Rueckfrage bereitstellen (Plan 12b.6, 12b.7).
#
# Ruft der Manager selbst auf (app/services/spielerseite_bereitstellung_service.py), als
# SYSTEM, beim ersten Start mit einem neuen Repo-Stand - also nach jedem Update. Wiederholbar;
# von Hand nur zur Kontrolle, in einer Admin-PowerShell im Repo-Ordner:
#   powershell -NoProfile -ExecutionPolicy Bypass -File scripts\spielerseite_bereitstellen.ps1
#
#   1. Konto: das lokale Konto "spielerseite", kein Administrator. Fehlt es, entsteht es mit
#      einem zufaelligen Kennwort. Das Kennwort steht nirgends: Es geht nur an Windows (Konto
#      und geplante Aufgabe), und jede Neuanlage der Aufgabe setzt ein neues. Dazu bekommt
#      es das Recht "Anmelden als Stapelverarbeitungsauftrag" - ohne das startet die Aufgabe nie.
#   2. Caddy-Dienst: Den Caddy-Ordner duerfen nur Administratoren und SYSTEM aendern, und
#      liegt die Dienst-exe als nssm.exe woanders, zieht sie in den Caddy-Ordner um.
#   3. Seite: Fehlt die Aufgabe (oder -Neu), richtet install_spielerseite_task.ps1 alles ein:
#      venv, Datenbank, Dateirechte, Aufgabe, Start und Pruefung. Sonst: Seite stoppen, venv
#      auffrischen, Datenbank (spielerseite\skripte\datenbank_einrichten.ps1), Seite starten.
#   4. Caddy: Weicht deploy\Caddyfile von der Datei ab, die der Dienst liest
#      (<CaddyOrdner>\Caddyfile), erst validate, dann kopieren (die bisherige bleibt als
#      Caddyfile.vorher) und den Dienst neu starten. Ein fehlerhaftes Caddyfile wird nicht
#      uebernommen; Caddy laeuft dann unveraendert weiter.
#
# -NurAuffrischen: nur Seite stoppen, venv auffrischen, Seite starten - ohne Konto, Datenbank
# und Caddy. Das ruft der Manager gleich nach einem Update, wenn die volle Bereitstellung noch
# auf die Tabellen des Spielservers wartet: Sonst liefe bis dahin der ALTE Prozess mit den
# NEUEN Vorlagen (Jinja liest sie neu) - die Navigation nennt dann Seiten, die der alte Code
# nicht kennt (404 auf /wiki am 10.12.2026, 15:47 bis 16:03). Fehlt die Aufgabe, tut es nichts.
#
# Exit 0: alles steht. Exit 1: ein Schritt ist gescheitert; die Ausgabe nennt ihn. Der
# Manager meldet das und versucht es bei seinem naechsten Start erneut.

param(
    # Die Aufgabe neu anlegen, auch wenn es sie gibt (neues Kennwort, Dateirechte neu).
    [switch]$Neu,
    # Nur neu starten mit frischem venv (siehe oben); schliesst -Neu aus.
    [switch]$NurAuffrischen,
    [string]$CaddyOrdner = "C:\caddy"
)

$ErrorActionPreference = "Stop"
$TASK = "freimarken-spielerseite"
$KONTO = "spielerseite"

function Schritt($text)  { Write-Host "`n==> $text" }
function Gut($text)      { Write-Host "    $text" }
function Hinweis($text)  { Write-Host "    HINWEIS: $text" }
function Schlecht($text) { Write-Host "    FEHLER: $text" }

$istAdmin = ([Security.Principal.WindowsPrincipal] `
    [Security.Principal.WindowsIdentity]::GetCurrent()
    ).IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
if (-not $istAdmin) {
    Schlecht "Dieses Skript braucht Administratorrechte (der Manager laeuft als SYSTEM)."
    exit 1
}

$repoRoot     = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot "..")).ProviderPath
$installation = Join-Path $repoRoot "scripts\install_spielerseite_task.ps1"
$startSkript  = Join-Path $repoRoot "scripts\spielerseite_starten.ps1"
$steuerung    = Join-Path $repoRoot "scripts\spielerseite_neustarten.ps1"
$datenbank    = Join-Path $repoRoot "spielerseite\skripte\datenbank_einrichten.ps1"
$caddyNeu     = Join-Path $repoRoot "deploy\Caddyfile"
$windowsPowerShell = Join-Path $env:WINDIR "System32\WindowsPowerShell\v1.0\powershell.exe"
# Ohne Schraegstrich am Ende, wie in install_spielerseite_task.ps1.
$CaddyOrdner = $CaddyOrdner.TrimEnd('\')
$fehler = 0

function Pruefe-Antwort {
    # Bis 30 Sekunden auf die gestartete Seite warten; gibt $true zurueck, wenn sie antwortet.
    foreach ($versuch in 1..40) {
        Start-Sleep -Milliseconds 750
        try {
            $antwort = Invoke-WebRequest -Uri "http://127.0.0.1:8001/" -UseBasicParsing -TimeoutSec 3
            if ($antwort.StatusCode -eq 200) { return $true }
        } catch { }
    }
    return $false
}

if ($NurAuffrischen) {
    Schritt "Seite neu starten (neuer Code, ohne Datenbank)"
    if ($Neu -or $null -eq (Get-ScheduledTask -TaskName $TASK -ErrorAction SilentlyContinue)) {
        Hinweis "Nichts getan - die Aufgabe $TASK richtet erst die ganze Bereitstellung ein."
        exit 0
    }
    try {
        & $steuerung -Was stoppen
        & $startSkript -NurEinrichten
        if ($LASTEXITCODE -ne 0) {
            Schlecht "spielerseite_starten.ps1 -NurEinrichten endete mit Code $LASTEXITCODE."
            $fehler++
        }
    } catch {
        Schlecht $_.Exception.Message
        $fehler++
    } finally {
        & $steuerung -Was starten
    }
    if (Pruefe-Antwort) {
        Gut "Die Seite antwortet auf http://127.0.0.1:8001/"
    } else {
        Schlecht "Die Seite antwortet nach 30 Sekunden nicht (data\spielerseite\protokoll)."
        $fehler++
    }
    if ($fehler -gt 0) { exit 1 }
    exit 0
}

function Neues-Kennwort {
    # 32 Zeichen aus dem Zufallsgenerator des Systems; vorn je eine Zeichenart, damit jede
    # Kennwortrichtlinie (gross, klein, Ziffer, Sonderzeichen) erfuellt ist.
    $zeichen = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
    $bytes = New-Object byte[] 32
    $zufall = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $zufall.GetBytes($bytes) } finally { $zufall.Dispose() }
    $rest = -join ($bytes | ForEach-Object { $zeichen[$_ % $zeichen.Length] })
    return ConvertTo-SecureString ("Aa7-" + $rest) -AsPlainText -Force
}

function Rufe-Werkzeug {
    # Ein Programm mit Argumenten; seine Ausgabe auf stderr darf das Skript nicht abbrechen
    # (Stop und 2>&1 in PowerShell 5.1), darum hier Continue.
    param([Parameter(Mandatory = $true)][string]$Programm, [string[]]$Argumente = @())
    $ErrorActionPreference = "Continue"
    $roh = @(& $Programm @Argumente 2>&1)
    $code = $LASTEXITCODE
    $zeilen = @($roh | ForEach-Object { [string]$_ } | Where-Object { $_.Trim() })
    return [pscustomobject]@{ Code = $code; Zeilen = $zeilen }
}

# Das Recht "Anmelden als Stapelverarbeitungsauftrag" (SeBatchLogonRight). Eine geplante
# Aufgabe mit Kennwort meldet ihr Konto als Stapelverarbeitung an; fehlt das Recht, startet
# sie nie. Fund vom 30.11.2026 auf dem Server-PC: Get-ScheduledTaskInfo blieb bei 0x00041303
# ("noch nicht ausgefuehrt"), kein start.log - ein Konto aus New-LocalUser hat das Recht
# nicht. LsaAddAccountRights fuegt nur dieses eine Recht hinzu und laesst alle anderen
# stehen; ein zweiter Aufruf aendert nichts.
$STAPELRECHT_CS = @'
using System;
using System.Runtime.InteropServices;

namespace Freimarken
{
    public static class Stapelrecht
    {
        [StructLayout(LayoutKind.Sequential)]
        private struct LSA_UNICODE_STRING
        {
            public ushort Length;
            public ushort MaximumLength;
            public IntPtr Buffer;
        }

        [StructLayout(LayoutKind.Sequential)]
        private struct LSA_OBJECT_ATTRIBUTES
        {
            public int Length;
            public IntPtr RootDirectory;
            public IntPtr ObjectName;
            public uint Attributes;
            public IntPtr SecurityDescriptor;
            public IntPtr SecurityQualityOfService;
        }

        [DllImport("advapi32.dll")]
        private static extern uint LsaOpenPolicy(IntPtr systemName, ref LSA_OBJECT_ATTRIBUTES attributes,
            uint access, out IntPtr handle);

        [DllImport("advapi32.dll")]
        private static extern uint LsaAddAccountRights(IntPtr handle, byte[] sid,
            LSA_UNICODE_STRING[] rights, uint count);

        [DllImport("advapi32.dll")]
        private static extern uint LsaClose(IntPtr handle);

        [DllImport("advapi32.dll")]
        private static extern int LsaNtStatusToWinError(uint status);

        // POLICY_CREATE_ACCOUNT (0x10) und POLICY_LOOKUP_NAMES (0x800)
        private const uint ZUGRIFF = 0x00000810;

        // 0 oder der Windows-Fehlercode
        public static int Gewaehre(byte[] sid, string recht)
        {
            LSA_OBJECT_ATTRIBUTES attribute = new LSA_OBJECT_ATTRIBUTES();
            attribute.Length = Marshal.SizeOf(typeof(LSA_OBJECT_ATTRIBUTES));
            IntPtr handle;
            uint status = LsaOpenPolicy(IntPtr.Zero, ref attribute, ZUGRIFF, out handle);
            if (status != 0) return LsaNtStatusToWinError(status);
            LSA_UNICODE_STRING[] rechte = new LSA_UNICODE_STRING[1];
            rechte[0].Buffer = Marshal.StringToHGlobalUni(recht);
            rechte[0].Length = (ushort)(recht.Length * 2);
            rechte[0].MaximumLength = (ushort)((recht.Length + 1) * 2);
            try
            {
                status = LsaAddAccountRights(handle, sid, rechte, 1);
                return status == 0 ? 0 : LsaNtStatusToWinError(status);
            }
            finally
            {
                Marshal.FreeHGlobal(rechte[0].Buffer);
                LsaClose(handle);
            }
        }
    }
}
'@

function Gewaehre-Stapelrecht {
    param([Parameter(Mandatory = $true)][System.Security.Principal.SecurityIdentifier]$Sid)
    if (-not ("Freimarken.Stapelrecht" -as [type])) {
        Add-Type -TypeDefinition $STAPELRECHT_CS
    }
    $bytes = New-Object byte[] $Sid.BinaryLength
    $Sid.GetBinaryForm($bytes, 0)
    return [Freimarken.Stapelrecht]::Gewaehre($bytes, "SeBatchLogonRight")
}

# --- 1. Konto ----------------------------------------------------------------------------
Schritt "Konto $KONTO"
$kennwort = $null
$kontoDa = $false
# Die Beschreibung hoechstens 48 Zeichen (gemessen: ValidateLength von New-LocalUser).
$BESCHREIBUNG = "Spielerseite der Freimarken (vom Manager)"
try {
    $benutzer = Get-LocalUser -Name $KONTO -ErrorAction SilentlyContinue
    if ($null -eq $benutzer) {
        $kennwort = Neues-Kennwort
        New-LocalUser -Name $KONTO -Password $kennwort -PasswordNeverExpires -UserMayNotChangePassword `
            -Description $BESCHREIBUNG | Out-Null
        Gut "angelegt, mit zufaelligem Kennwort"
    } else {
        Gut "vorhanden"
    }
    # Nicht auf dem Anmeldebildschirm: Mit diesem Konto meldet sich niemand an.
    $anmeldeliste = "HKLM:\SOFTWARE\Microsoft\Windows NT\CurrentVersion\Winlogon\SpecialAccounts\UserList"
    if (-not (Test-Path -LiteralPath $anmeldeliste)) { New-Item -Path $anmeldeliste -Force | Out-Null }
    New-ItemProperty -Path $anmeldeliste -Name $KONTO -Value 0 -PropertyType DWord -Force | Out-Null
    $kontoDa = $true
} catch {
    Schlecht "Das Konto liess sich nicht anlegen: $($_.Exception.Message)"
    $fehler++
}
# Ein Scheitern hier nimmt dem Lauf das Konto nicht: Ein eben angelegtes Konto fuehrt so im
# selben Lauf zur neuen Aufgabe mit seinem neuen Kennwort.
if ($kontoDa) {
    try {
        $rechtCode = Gewaehre-Stapelrecht -Sid (Get-LocalUser -Name $KONTO).SID
        if ($rechtCode -ne 0) { throw "Windows-Fehler $rechtCode" }
        Gut "darf sich als Stapelverarbeitung anmelden (das braucht die geplante Aufgabe)"
    } catch {
        Schlecht "Das Recht 'Anmelden als Stapelverarbeitungsauftrag' liess sich nicht setzen: $($_.Exception.Message)"
        $fehler++
    }
}

# --- 2. Caddy-Dienst ---------------------------------------------------------------------
#
# Fund vom 30.11.2026 auf dem Server-PC: Die Dienst-exe von caddy war die nssm.exe im
# WinGet-Ordner eines Benutzers. Was der Dienst als SYSTEM startet, darf nur aendern, wer
# ohnehin Administrator ist. Darum bei jedem Lauf:
#   a. Der Caddy-Ordner gehoert den Administratoren und erbt nichts mehr von C:\ (dort
#      "Authentifizierte Benutzer: Aendern", das traefe auch Dienstkonten): Administratoren
#      und SYSTEM Vollzugriff, Benutzer Lesen und Ausfuehren. Eine ausdrueckliche Verweigerung
#      (das Konto der Seite) bleibt stehen. Seine direkten Eintraege gehoeren danach ebenfalls
#      den Administratoren und erben nur noch. Darf danach noch jemand anderes schreiben, ist
#      ein anderer Besitzer oder ein Verweis darin, ist das ein Fehler: Dann zieht nichts um,
#      und Schritt 4 startet von dort nichts als SYSTEM.
#   b. Ist die Dienst-exe eine nssm.exe ausserhalb, kommt sie als Kopie nach
#      <CaddyOrdner>\nssm.exe, der Dienst zeigt dorthin und startet einmal neu. Laeuft er danach
#      nicht aus der Kopie, bekommt er seine alte Kommandozeile zurueck. NSSM liest seine
#      Einstellungen aus der Registry des Dienstes, nicht aus seinem Ordner. Die alte Datei
#      bleibt liegen, sie gehoert der Paketverwaltung, die sie installiert hat.
# Eine Dienst-exe, die nicht nssm.exe heisst, bleibt, wo sie ist: Wie ein anderes Programm
# seine Einstellungen findet, weiss dieses Skript nicht. Die Installation prueft dann ihren
# Ordner (Finde-DienstOrdner). Die Aufgabe prueft einen frueheren Ordner bis zu ihrer
# naechsten Neuanlage mit; das schadet nicht.

$SID_ADMINISTRATOREN = "S-1-5-32-544"
$SID_SYSTEM = "S-1-5-18"
$SID_TRUSTEDINSTALLER = "S-1-5-80-956008885-3418522649-1831038044-1853292631-2271478464"

# Alle Dateien und Ordner unter $Ordner, Eltern vor Kindern, ohne einem Verweis zu folgen:
# Ein Verweis wirft. icacls /T und Get-ChildItem -Recurse folgen ihnen womoeglich.
function Eintraege-Unter([string]$Ordner) {
    $offen = New-Object System.Collections.Generic.Stack[string]
    $offen.Push($Ordner)
    while ($offen.Count -gt 0) {
        foreach ($pfad in [System.IO.Directory]::GetFileSystemEntries($offen.Pop())) {
            $art = [System.IO.File]::GetAttributes($pfad)
            if ($art -band [System.IO.FileAttributes]::ReparsePoint) {
                throw "$pfad ist ein Verweis - von Hand pruefen und entfernen."
            }
            $pfad
            if ($art -band [System.IO.FileAttributes]::Directory) { $offen.Push($pfad) }
        }
    }
}

# icacls aus System32 (nicht aus dem PATH), immer mit /L: Ist $Pfad ein Verweis, wirkt es auf
# den Verweis selbst und nie auf sein Ziel - auch wenn er erst nach dem Aufzaehlen entstand.
function Rufe-Icacls([string]$Pfad, [string[]]$Argumente) {
    $icacls = Join-Path $env:WINDIR "System32\icacls.exe"
    & $icacls $Pfad @Argumente "/L" "/Q" | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "icacls $Pfad $($Argumente -join ' ') endete mit Code $LASTEXITCODE." }
}

# Erst der Ordner selbst: Danach kann darin niemand sonst mehr anlegen, umbenennen oder
# loeschen. DANN seine direkten Eintraege, aufgezaehlt erst jetzt: je zuerst der Besitzer
# (wer einen Eintrag vorher anlegte, gaebe sich als Besitzer sonst jederzeit wieder Rechte),
# dann nur noch Erben. Tiefer aendert dieses Skript nichts - Unterordner erben, und was dort
# noch eigene Rechte, einen fremden Besitzer oder einen Verweis hat, meldet Fremde-Schreiber
# zum Entfernen von Hand.
function Haerte-CaddyOrdner([string]$Ordner) {
    if ([System.IO.File]::GetAttributes($Ordner) -band [System.IO.FileAttributes]::ReparsePoint) {
        throw "$Ordner ist ein Verweis - keine Rechte gesetzt."
    }
    Rufe-Icacls $Ordner @("/setowner", "*$SID_ADMINISTRATOREN")
    Rufe-Icacls $Ordner @("/inheritance:r", "/grant:r", "*${SID_ADMINISTRATOREN}:(OI)(CI)(F)", "*${SID_SYSTEM}:(OI)(CI)(F)", "*S-1-5-32-545:(OI)(CI)(RX)", "/remove:g", "*S-1-5-11")
    foreach ($pfad in [System.IO.Directory]::GetFileSystemEntries($Ordner)) {
        Rufe-Icacls $pfad @("/setowner", "*$SID_ADMINISTRATOREN")
        Rufe-Icacls $pfad @("/reset")
    }
}

# Wer ausser Administratoren, SYSTEM und TrustedInstaller darf den Ordner oder etwas darin
# aendern? Je Fund eine Zeile "Pfad: SID" oder "Pfad: Besitzer SID" (ein Besitzer darf die
# Rechte immer aendern); leer heisst niemand. Schreiben heisst hier: Daten, Anhaengen,
# Attribute, Loeschen, Rechte, Besitz - und die allgemeinen Rechte GENERIC_ALL und
# GENERIC_WRITE, die in vererbbaren Eintraegen stehen. Ein Verweis wirft (Eintraege-Unter).
function Fremde-Schreiber([string]$Ordner) {
    $erlaubt = @($SID_ADMINISTRATOREN, $SID_SYSTEM, $SID_TRUSTEDINSTALLER)
    $schreiben = 0x500D0156
    $funde = New-Object System.Collections.Generic.List[string]
    $ziele = @($Ordner) + @(Eintraege-Unter $Ordner)
    foreach ($ziel in $ziele) {
        $acl = Get-Acl -LiteralPath $ziel
        $besitzer = $acl.GetOwner([System.Security.Principal.SecurityIdentifier]).Value
        if ($erlaubt -notcontains $besitzer) { $funde.Add("${ziel}: Besitzer $besitzer") }
        foreach ($regel in $acl.GetAccessRules($true, $true, [System.Security.Principal.SecurityIdentifier])) {
            if ([string]$regel.AccessControlType -ne "Allow") { continue }
            if (([int]$regel.FileSystemRights -band $schreiben) -eq 0) { continue }
            $sid = $regel.IdentityReference.Value
            if ($erlaubt -contains $sid) { continue }
            $funde.Add("${ziel}: $sid")
        }
    }
    return $funde
}

function Setze-DienstExe([string]$Dienst, [string]$Kommandozeile) {
    $objekt = @(Get-CimInstance -ClassName Win32_Service -Filter "Name='$Dienst'" -ErrorAction Stop)
    if ($objekt.Count -ne 1) { throw "Den Dienst $Dienst gibt es nicht mehr." }
    $antwort = Invoke-CimMethod -InputObject $objekt[0] -MethodName Change -Arguments @{ PathName = $Kommandozeile } -ErrorAction Stop
    if ($antwort.ReturnValue -ne 0) { throw "Win32_Service.Change endete mit $($antwort.ReturnValue)." }
}

# Rueckgabe: "fehlt" (kein Dienst), "drin" (die Dienst-exe liegt schon im Ordner), "fremd"
# (keine nssm.exe mit vollem lokalem Pfad - nichts geaendert) oder "umgezogen". Wirft, wenn
# der Umzug scheitert; die Meldung sagt, ob der Dienst wieder seine alte Kommandozeile hat.
# Nur in einem Ordner rufen, den Haerte-CaddyOrdner gesperrt hat.
function Ziehe-NssmUm([string]$Dienst, [string]$Ordner) {
    $gefunden = @(Get-CimInstance -ClassName Win32_Service -Filter "Name='$Dienst'" -ErrorAction Stop)
    if ($gefunden.Count -eq 0) { return "fehlt" }
    $alt = [string]$gefunden[0].PathName
    $zeile = [Environment]::ExpandEnvironmentVariables($alt).Trim()
    if ($zeile -match '^"([^"]+)"(.*)$') {
        $exe = $Matches[1]; $rest = [string]$Matches[2]
    } elseif ($zeile -match '^(.+?\.exe)(\s.*)?$') {
        $exe = $Matches[1]; $rest = [string]$Matches[2]
    } else {
        return "fremd"
    }
    if ($exe -notmatch '^[A-Za-z]:[\\/]' -or [System.IO.Path]::GetFileName($exe) -ne "nssm.exe") {
        return "fremd"
    }
    $exe = [System.IO.Path]::GetFullPath($exe)
    $innen = [System.IO.Path]::GetFullPath($Ordner).TrimEnd('\') + '\'
    if ($exe.StartsWith($innen, [System.StringComparison]::OrdinalIgnoreCase)) { return "drin" }

    $ziel = Join-Path ([System.IO.Path]::GetFullPath($Ordner)) "nssm.exe"
    $hash = (Get-FileHash -LiteralPath $exe -Algorithm SHA256 -ErrorAction Stop).Hash
    $vorhanden = Get-Item -LiteralPath $ziel -Force -ErrorAction SilentlyContinue
    if ($null -ne $vorhanden -and $vorhanden.LinkType) {
        throw "$ziel ist ein Verweis ($($vorhanden.LinkType)) - nichts umgezogen."
    }
    # Ein vorhandenes Ziel wird geloescht und neu angelegt, nie ueberschrieben: Eine neue Datei
    # hat keinen frueheren Besitzer und keinen Griff, den jemand vor der Sperre geoeffnet hat.
    # Schreibgeschuetzt laesst sie sich sonst nicht loeschen.
    if ($null -ne $vorhanden) {
        [System.IO.File]::SetAttributes($ziel, [System.IO.FileAttributes]::Normal)
        [System.IO.File]::Delete($ziel)
    }
    # File.Copy folgt einem Verweis an der Quelle (WinGet legt in Links einen an) und kopiert
    # die Datei selbst.
    [System.IO.File]::Copy($exe, $ziel, $false)
    if ((Get-FileHash -LiteralPath $ziel -Algorithm SHA256).Hash -ne $hash) {
        throw "Die Kopie $ziel weicht von $exe ab - nichts umgezogen."
    }
    $neu = '"' + $ziel + '"' + $rest
    Setze-DienstExe $Dienst $neu
    Gut "Dienst $Dienst startet jetzt $neu (vorher: $alt)"
    if ([string]$gefunden[0].State -ne "Running") {
        Hinweis "Der Dienst $Dienst lief nicht; er startet beim naechsten Mal aus $ziel."
        return "umgezogen"
    }
    try {
        Restart-Service -Name $Dienst -Force -ErrorAction Stop
        $jetzt = @(Get-CimInstance -ClassName Win32_Service -Filter "Name='$Dienst'" -ErrorAction Stop)
        if ($jetzt.Count -ne 1 -or [string]$jetzt[0].State -ne "Running") {
            throw "Der Dienst laeuft nach dem Neustart nicht."
        }
        $programm = [string](Get-Process -Id $jetzt[0].ProcessId -ErrorAction Stop).Path
        if (-not [string]::Equals($programm, $ziel, [System.StringComparison]::OrdinalIgnoreCase)) {
            throw "Der Dienst laeuft aus '$programm', nicht aus $ziel."
        }
    } catch {
        # Umstellen und Neustart je fuer sich: Scheitert das Umstellen, startet Caddy trotzdem
        # wieder (aus der Kopie), statt bis zum naechsten Lauf zu stehen.
        $grund = $_.Exception.Message
        $zurueck = $false
        try {
            Setze-DienstExe $Dienst $alt
            $zurueck = $true
        } catch {
            $grund += " Die Ruecknahme scheiterte: $($_.Exception.Message)"
        }
        try {
            Restart-Service -Name $Dienst -Force -ErrorAction Stop
        } catch {
            $grund += " Der Neustart danach scheiterte: $($_.Exception.Message)"
        }
        if ($zurueck) { throw "$grund Zurueck auf: $alt" }
        throw "$grund NICHT zurueckgenommen, der Dienst zeigt auf: $neu"
    }
    Gut "Caddy laeuft aus $ziel"
    return "umgezogen"
}

Schritt "Caddy-Dienst ($CaddyOrdner)"
# Nur wenn der Ordner gesperrt ist, startet dieses Skript von dort etwas als SYSTEM (hier und
# in Schritt 4).
$ordnerSicher = $false
if (-not (Test-Path -LiteralPath $CaddyOrdner -PathType Container)) {
    Hinweis "Den Ordner $CaddyOrdner gibt es nicht - Rechte und Dienst-exe nicht geprueft."
} else {
    try {
        Haerte-CaddyOrdner $CaddyOrdner
        $fremde = @(Fremde-Schreiber $CaddyOrdner)
        if ($fremde.Count -eq 0) {
            Gut "$CaddyOrdner aendern nur Administratoren und SYSTEM"
            $ordnerSicher = $true
        } else {
            Schlecht "In $CaddyOrdner duerfen noch andere schreiben (von Hand entfernen):"
            $fremde | ForEach-Object { Schlecht "  $_" }
            $fehler++
        }
    } catch {
        Schlecht "Die Rechte auf $CaddyOrdner liessen sich nicht setzen: $($_.Exception.Message)"
        $fehler++
    }
    if ($ordnerSicher) {
        try {
            switch (Ziehe-NssmUm -Dienst "caddy" -Ordner $CaddyOrdner) {
                "fehlt" { Hinweis "Den Dienst caddy gibt es nicht - keine Dienst-exe umzuziehen." }
                "drin"  { Gut "Die Dienst-exe von caddy liegt in $CaddyOrdner" }
                "fremd" { Hinweis "Die Dienst-exe von caddy ist keine nssm.exe mit vollem Pfad - sie bleibt, wo sie ist." }
            }
        } catch {
            Schlecht "Die Dienst-exe von caddy liess sich nicht umziehen: $($_.Exception.Message)"
            $fehler++
        }
    } else {
        Hinweis "Die Dienst-exe zieht nicht in einen Ordner um, den andere aendern duerfen."
    }
}

# --- 3. Seite ----------------------------------------------------------------------------
$aufgabe = Get-ScheduledTask -TaskName $TASK -ErrorAction SilentlyContinue
if (-not $kontoDa) {
    Schritt "Seite: ohne Konto nicht eingerichtet"
} elseif ($null -eq $aufgabe -or $Neu -or $null -ne $kennwort) {
    Schritt "Seite einrichten (Aufgabe $TASK neu)"
    if ($null -eq $kennwort) {
        $kennwort = Neues-Kennwort
        Set-LocalUser -Name $KONTO -Password $kennwort
        Gut "neues zufaelliges Kennwort fuer $KONTO"
    }
    $anmeldung = New-Object System.Management.Automation.PSCredential(($env:COMPUTERNAME + "\" + $KONTO), $kennwort)
    try {
        & $installation -Konto $KONTO -Anmeldung $anmeldung -CaddyOrdner $CaddyOrdner
        $code = $LASTEXITCODE
    } catch {
        Schlecht $_.Exception.Message
        $code = 1
    }
    if ($code -ne 0) {
        Schlecht "install_spielerseite_task.ps1 endete mit Code $code (Ausgabe oben)."
        $fehler++
    }
} else {
    Schritt "Seite auffrischen"
    try {
        & $steuerung -Was stoppen
        & $startSkript -NurEinrichten
        if ($LASTEXITCODE -ne 0) { throw "spielerseite_starten.ps1 -NurEinrichten endete mit Code $LASTEXITCODE." }
        & $windowsPowerShell -NoProfile -ExecutionPolicy Bypass -File $datenbank
        if ($LASTEXITCODE -ne 0) {
            Schlecht "datenbank_einrichten.ps1 endete mit Code $LASTEXITCODE (Ausgabe oben)."
            $fehler++
        }
    } catch {
        Schlecht $_.Exception.Message
        $fehler++
    } finally {
        & $steuerung -Was starten
    }
    if (Pruefe-Antwort) {
        Gut "Die Seite antwortet auf http://127.0.0.1:8001/"
    } else {
        Schlecht "Die Seite antwortet nach 30 Sekunden nicht (data\spielerseite\protokoll)."
        $fehler++
    }
}

# --- 4. Caddy ----------------------------------------------------------------------------
Schritt "Caddy ($CaddyOrdner)"
$caddyExe = Join-Path $CaddyOrdner "caddy.exe"
$nssm = Join-Path $CaddyOrdner "nssm.exe"
$caddyAktiv = Join-Path $CaddyOrdner "Caddyfile"
if (-not (Test-Path -LiteralPath $caddyExe)) {
    Schlecht "Kein $caddyExe - das Caddyfile wird nicht uebernommen."
    $fehler++
} elseif (-not $ordnerSicher) {
    # validate und nssm restart starten Dateien aus $CaddyOrdner als SYSTEM.
    Schlecht "$CaddyOrdner ist nicht gesperrt (Schritt Caddy-Dienst) - das Caddyfile wird nicht uebernommen."
    $fehler++
} elseif ((Test-Path -LiteralPath $caddyAktiv) -and
          ((Get-FileHash -LiteralPath $caddyAktiv).Hash -eq (Get-FileHash -LiteralPath $caddyNeu).Hash)) {
    Gut "Caddyfile unveraendert"
} else {
    $pruefung = Rufe-Werkzeug -Programm $caddyExe -Argumente @("validate", "--config", $caddyNeu, "--adapter", "caddyfile")
    if ($pruefung.Code -ne 0) {
        Schlecht "deploy\Caddyfile ist fehlerhaft - nicht uebernommen, Caddy laeuft unveraendert:"
        $pruefung.Zeilen | Select-Object -Last 5 | ForEach-Object { Schlecht $_ }
        $fehler++
    } else {
        if (Test-Path -LiteralPath $caddyAktiv) {
            Copy-Item -LiteralPath $caddyAktiv -Destination ($caddyAktiv + ".vorher") -Force
        }
        Copy-Item -LiteralPath $caddyNeu -Destination $caddyAktiv -Force
        if (Test-Path -LiteralPath $nssm) {
            $neustart = Rufe-Werkzeug -Programm $nssm -Argumente @("restart", "caddy")
            $neustartCode = $neustart.Code
        } else {
            try { Restart-Service -Name caddy; $neustartCode = 0 } catch { $neustartCode = 1 }
        }
        if ($neustartCode -ne 0) {
            Schlecht "Caddy liess sich nicht neu starten (Code $neustartCode)."
            $fehler++
        } else {
            Gut "Caddyfile uebernommen (die bisherige Datei: Caddyfile.vorher), Caddy neu gestartet"
        }
        Start-Sleep -Seconds 2
        if (Get-NetTCPConnection -LocalPort 2019 -State Listen -ErrorAction SilentlyContinue) {
            Schlecht "Caddys Admin-Schnittstelle lauscht auf Port 2019 - 'admin off' fehlt im Caddyfile."
            $fehler++
        }
    }
}

if ($fehler -gt 0) {
    Write-Host "`nNICHT vollstaendig: $fehler Schritt(e) gescheitert."
    exit 1
}
Write-Host "`nFertig. Konto, Seite, Datenbank und Caddy stehen."
exit 0
