# Spielerseite stoppen, starten oder neu starten - fuer deploy_from_github.ps1 und
# install_spielerseite_task.ps1.
#
# Wie beim Manager (restart_startup_task.ps1) reicht Stop-ScheduledTask allein nicht: Es
# beendet nur die PowerShell, die spielerseite_starten.ps1 faehrt, nicht den
# python-Prozess darunter. Der hielte den Port und die Dateien in .venv-spielerseite
# gesperrt. Darum werden die Prozesse der Seite danach gezielt beendet - erkannt an
# 'uvicorn' UND 'spielerseite\.main' in der Kommandozeile. Dieses Muster trifft den
# Manager nicht (seine Kommandozeile nennt app.main); die Probe
# spielerseite/tests/test_betrieb.py haelt das in beiden Richtungen fest.
#
# Braucht Adminrechte (die Aufgabe laeuft unter einem anderen Konto).
[CmdletBinding()]
param(
    [ValidateSet("neustarten", "stoppen", "starten")]
    [string]$Was = "neustarten"
)

$ErrorActionPreference = "Continue"   # ein Fehler beim Beenden darf das Starten nicht verhindern
$TASK = "freimarken-spielerseite"

if ($Was -ne "starten") {
    Stop-ScheduledTask -TaskName $TASK -ErrorAction SilentlyContinue
    Start-Sleep -Seconds 1
    try {
        Get-CimInstance Win32_Process -Filter "Name = 'python.exe'" -ErrorAction SilentlyContinue |
            Where-Object { $_.CommandLine -match 'uvicorn' -and $_.CommandLine -match 'spielerseite\.main' } |
            ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }
    } catch { }
    Start-Sleep -Seconds 2
    Write-Output "Spielerseite gestoppt."
}

if ($Was -ne "stoppen") {
    try {
        Start-ScheduledTask -TaskName $TASK -ErrorAction Stop
        Write-Output "Spielerseite gestartet (Aufgabe '$TASK')."
    } catch {
        Write-Warning "Die Aufgabe '$TASK' liess sich nicht starten: $($_.Exception.Message)"
        exit 1
    }
}
exit 0
