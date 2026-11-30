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
#   2. Seite: Fehlt die Aufgabe (oder -Neu), richtet install_spielerseite_task.ps1 alles ein:
#      venv, Datenbank, Dateirechte, Aufgabe, Start und Pruefung. Sonst: Seite stoppen, venv
#      auffrischen, Datenbank (spielerseite\skripte\datenbank_einrichten.ps1), Seite starten.
#   3. Caddy: Weicht deploy\Caddyfile von der Datei ab, die der Dienst liest
#      (<CaddyOrdner>\Caddyfile), erst validate, dann kopieren (die bisherige bleibt als
#      Caddyfile.vorher) und den Dienst neu starten. Ein fehlerhaftes Caddyfile wird nicht
#      uebernommen; Caddy laeuft dann unveraendert weiter.
#
# Exit 0: alles steht. Exit 1: ein Schritt ist gescheitert; die Ausgabe nennt ihn. Der
# Manager meldet das und versucht es bei seinem naechsten Start erneut.

param(
    # Die Aufgabe neu anlegen, auch wenn es sie gibt (neues Kennwort, Dateirechte neu).
    [switch]$Neu,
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

# --- 2. Seite ----------------------------------------------------------------------------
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
    $antwortet = $false
    foreach ($versuch in 1..40) {
        Start-Sleep -Milliseconds 750
        try {
            $antwort = Invoke-WebRequest -Uri "http://127.0.0.1:8001/" -UseBasicParsing -TimeoutSec 3
            if ($antwort.StatusCode -eq 200) { $antwortet = $true; break }
        } catch { }
    }
    if ($antwortet) {
        Gut "Die Seite antwortet auf http://127.0.0.1:8001/"
    } else {
        Schlecht "Die Seite antwortet nach 30 Sekunden nicht (data\spielerseite\protokoll)."
        $fehler++
    }
}

# --- 3. Caddy ----------------------------------------------------------------------------
Schritt "Caddy ($CaddyOrdner)"
$caddyExe = Join-Path $CaddyOrdner "caddy.exe"
$nssm = Join-Path $CaddyOrdner "nssm.exe"
$caddyAktiv = Join-Path $CaddyOrdner "Caddyfile"
if (-not (Test-Path -LiteralPath $caddyExe)) {
    Schlecht "Kein $caddyExe - das Caddyfile wird nicht uebernommen."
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
