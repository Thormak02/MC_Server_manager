# Datenbank fuer die Spielerseite einrichten (Plan 12b.6, Abschnitt "Datenbank"; Plan 12b.7
# fuer das Konto des Managers).
#
# Gedacht fuer den Server-PC, auf dem MariaDB laeuft, und zwar NACH
# freimarken/skripte/mariadb_einrichten.ps1 (Vorbild dieses Skripts): Das hat MariaDB, das
# Spielschema und data/freimarken/datenbank.properties mit root.passwort angelegt.
#
# Was es tut:
#   1. Die Leseliste aus spielerseite/lesrechte.json lesen - DIESELBE Datei, die
#      spielerseite/lesrechte.py liest und die Probe test_lesrechte.py gegen jeden
#      Lesesatz der Seite haelt. Dazu die Liste der eigenen Tabellen mit ihrem EINEN
#      Schreiber aus spielerseite/eigene_tabellen.json (eigene_tabellen.py, test_shop.py).
#      Hier steht keine zweite Liste.
#   2. Fuer zwei Konten, je mit eigenem Kennwort und eigener Zugangsdatei unter
#      data/spielerseite/:
#      - 'spielerseite' (die Seite, zugang.properties): je eigene Tabelle SELECT, INSERT,
#        UPDATE, DELETE und CREATE auf die Tabellen der Seite, SELECT und CREATE auf die des
#        Managers - kein Recht auf das ganze Schema; dazu SELECT je Spalte genau nach der
#        Leseliste auf Spielschema und Spielprobenschema.
#      - 'spielerseite_manager' (der Manager, manager_zugang.properties): SELECT, INSERT,
#        UPDATE und DELETE auf seine Tabellen, SELECT auf die, die er nur liest - kein
#        CREATE, ALTER oder DROP, nichts im Spielschema.
#      Je Konto: das Kennwort aus seiner Zugangsdatei, wenn es sie schon gibt, sonst
#      zufaellig neu. Die Datei wird VOR dem Anlegen des Benutzers geschrieben (Fund
#      22.11.2026 im Vorbild: Bricht ein Lauf dazwischen ab, gibt es sonst einen Benutzer,
#      dessen Kennwort niemand kennt).
#   3. Die Schemata spielerseite und spielerseite_test anlegen.
#   4. Je Konto ein zweites fuer Proben von einem anderen Rechner im LAN: dieselben
#      Rechte, aber NUR auf den Schemata, deren Name auf _test endet. Das Netz ist das der
#      Standardroute (Waehle-Standardroute), nicht die erste Adresse in Aufzaehlungsfolge.
#   5. Fruehere Konten fuer andere Rechner (ein altes LAN-Muster, ein Lauf mit -OhneNetz)
#      entfernen: Sie behielten sonst Kennwort und alte Rechte, denn REVOKE und GRANT
#      erreichen nur die Konten dieses Laufs.
#   6. Pruefen: SHOW GRANTS muss genau die erwarteten Rechte zeigen, es darf kein Konto
#      ausser denen dieses Laufs geben, und eine Anmeldung mit dem Kennwort aus der Datei
#      muss jede vorhandene Tabelle lesen koennen, die das Konto lesen darf. Jede Abweichung
#      wird genannt; das Skript endet dann mit Code 1.
#
# DIE REIHENFOLGE (gemessen, siehe rechte_bausteine.ps1): Ein Recht ohne CREATE auf eine
# Tabelle, die es noch nicht gibt, weist MariaDB ab. Die Seite bekommt ihre Rechte darum
# zuerst; gleich danach legt dieses Skript ihre Tabellen an - als Konto der Seite und auf
# demselben Weg wie ihr Start (python -m spielerseite.tabellen_anlegen aus
# .venv-spielerseite), im eigenen und im Probenschema. Erst dann bekommt der Manager seine
# Rechte, und EIN Lauf reicht. Fehlt .venv-spielerseite noch, legt die Seite ihre Tabellen
# bei ihrem ersten Start an, und das Skript endet bis zum naechsten Lauf mit Code 1.
#
# AUTOMATISCH: scripts/install_spielerseite_task.ps1 (Ersteinrichtung) und
# scripts/deploy_from_github.ps1 (jedes Update ueber den Manager) rufen es auf, beide ohne
# Parameter. Wer es einmal mit -OhneNetz oder -LanMuster gefahren hat, bekommt beim
# naechsten Update wieder die Vorgabe.
#
# Wiederholbar: Ein zweiter Lauf behaelt die Kennwoerter, legt nichts doppelt an und loescht
# keine Daten. Die Rechte setzt er neu (erst alle entziehen, dann genau die erwarteten
# vergeben), damit nach einer Aenderung einer Liste kein altes Recht stehen bleibt - auch das
# fruehere Recht der Seite auf das ganze Schema verschwindet so.
#
# Die Kennwoerter erscheinen in keiner Ausgabe: Die Saetze gehen ueber die Standardeingabe an
# den Client, die Anmeldung ueber eine Optionsdatei im eigenen Temp-Ordner, die gleich
# danach geloescht wird, und jede Fehlermeldung des Clients wird vor der Ausgabe
# geschwaerzt. SHOW GRANTS wird nur in bereinigter Form gezeigt (ohne Kennwort-Hash).
#
# Warum die Zugangsdaten nicht hier stehen: Dieses Skript liegt im oeffentlichen
# Repository. Sie landen unter data/, und data/ ist in .gitignore.
#
# Ausfuehren in einer Admin-PowerShell im Repo-Ordner:
#   powershell -NoProfile -ExecutionPolicy Bypass -File spielerseite\skripte\datenbank_einrichten.ps1

param(
    # Aus welchem Netz die Probenbenutzer kommen duerfen, z.B. "192.168.178.%".
    # Leer = aus der eigenen Adresse abgeleitet, wie im Vorbild.
    [string]$LanMuster = "",
    # Kein Benutzer fuer das LAN.
    [switch]$OhneNetz,
    # Muss zu FMS_SPIELSCHEMA bzw. FMS_SPIELSCHEMA_PROBE der Seite passen.
    [string]$Spielschema = "freimarken",
    [string]$Spielprobenschema = "freimarken_test",
    # Pfad zu mariadb.exe, falls es nicht unter C:\Program Files\MariaDB* liegt.
    [string]$Werkzeug = "",
    # Nur fragen, ob im Spielschema noch Tabellen oder Spalten fehlen (Exit 0: keine). Schreibt
    # nichts und schickt keinen Satz - der Nachzug des Managers, bei laufender Seite.
    [switch]$NurPruefen
)

$ErrorActionPreference = "Stop"
. (Join-Path $PSScriptRoot "rechte_bausteine.ps1")

function Schritt($text)  { Write-Host "`n==> $text" -ForegroundColor Cyan }
function Gut($text)      { Write-Host "    $text" -ForegroundColor Green }
function Hinweis($text)  { Write-Host "    $text" -ForegroundColor Yellow }
function Schlecht($text) { Write-Host "    $text" -ForegroundColor Red }

$EIGENE   = @("spielerseite", "spielerseite_test")

# .ProviderPath und nicht die Standardform - Begruendung im Vorbild (UNC-Pfade).
$repoWurzel       = (Resolve-Path (Join-Path $PSScriptRoot "..\..")).ProviderPath
$leselisteDatei   = Join-Path $repoWurzel "spielerseite\lesrechte.json"
$tabellenlisteDatei = Join-Path $repoWurzel "spielerseite\eigene_tabellen.json"
$freimarkenZugang = Join-Path $repoWurzel "data\freimarken\datenbank.properties"
$zugangsOrdner    = Join-Path $repoWurzel "data\spielerseite"
$zugangsDatei     = Join-Path $zugangsOrdner "zugang.properties"
$managerDatei     = Join-Path $zugangsOrdner "manager_zugang.properties"
# [S48] Das gemeinsame Geheimnis der Codes (Plugin, Seite, Manager) - die Quelle, die auch
# der Manager vor jedem Spielserverstart liest (app/services/code_geheimnis_service.py).
$codeDatei        = Join-Path $repoWurzel "data\freimarken\code.geheimnis"

# Die zwei Konten dieses Laufs - die Seite zuerst: Erst mit ihren Rechten kann sie die
# Tabellen anlegen, auf die der Manager Rechte bekommt.
$ROLLEN = @(
    [pscustomobject]@{ Benutzer = "spielerseite"; Rolle = "seite"; Datei = $zugangsDatei
                       Spielschemata = @($Spielschema, $Spielprobenschema) },
    [pscustomobject]@{ Benutzer = "spielerseite_manager"; Rolle = "manager"; Datei = $managerDatei
                       Spielschemata = @() }
)

# Was nie in einer Ausgabe erscheinen darf; Verdecke schwaerzt es.
$script:geheimnisse = New-Object 'System.Collections.Generic.List[string]'

function Verdecke([string]$text) {
    if ($null -eq $text) { return "" }
    foreach ($g in $script:geheimnisse) {
        if (-not [string]::IsNullOrEmpty($g)) { $text = $text.Replace($g, "***") }
    }
    return $text
}

function Ist-CodeGeheimnis([string]$wert) {
    # Dieselbe Form wie im Plugin, in der Seite und im Manager: nur Hexziffern, mindestens
    # 64, gerade Anzahl; Zwischenraum nur am Rand.
    if ($null -eq $wert) { return $false }
    $rein = $wert.Trim()
    return ($rein -cmatch '^[0-9a-fA-F]{64,}\z') -and ($rein.Length % 2 -eq 0)
}

function Hole-CodeGeheimnis {
    # [S48] Der Wert aus data\freimarken\code.geheimnis. Fehlt die Datei, wird er EINMAL
    # erzeugt und dort angelegt (CreateNew: nie ersetzt). Ist sie unbrauchbar: $null - dann
    # bleibt es bei der Ableitung aus dem Kennwort, und nichts wird ueberschrieben.
    if (Test-Path -LiteralPath $codeDatei) {
        $text = [System.IO.File]::ReadAllText($codeDatei)
        if (Ist-CodeGeheimnis $text) { return $text.Trim().ToLowerInvariant() }
        return $null
    }
    $roh = New-Object byte[] 32
    $zufall = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $zufall.GetBytes($roh) } finally { $zufall.Dispose() }
    $hex = -join ($roh | ForEach-Object { $_.ToString("x2") })
    New-Item -ItemType Directory -Force -Path (Split-Path -Parent $codeDatei) | Out-Null
    try {
        $strom = [System.IO.File]::Open($codeDatei, [System.IO.FileMode]::CreateNew,
            [System.IO.FileAccess]::Write)
        try {
            $bytes = [System.Text.Encoding]::ASCII.GetBytes($hex + "`n")
            $strom.Write($bytes, 0, $bytes.Length)
        } finally { $strom.Dispose() }
    } catch [System.IO.IOException] {
        # Der Manager war schneller - sein Wert gilt.
        $text = [System.IO.File]::ReadAllText($codeDatei)
        if (Ist-CodeGeheimnis $text) { return $text.Trim().ToLowerInvariant() }
        return $null
    }
    return $hex
}

function Lege-Seitentabellen-An {
    # python -m spielerseite.tabellen_anlegen im Repo-Ordner, mit dem Python der Seite. Eine
    # Zeile auf stderr darf das Skript nicht abbrechen (Stop und 2>&1 in PowerShell 5.1),
    # darum hier Continue, wie in Rufe-Mariadb. Die Ausgabe wird geschwaerzt gezeigt.
    param([Parameter(Mandatory = $true)][string]$Python)
    $ErrorActionPreference = "Continue"
    Push-Location -LiteralPath $repoWurzel
    try {
        $roh = @(& $Python -m spielerseite.tabellen_anlegen 2>&1)
        $code = $LASTEXITCODE
    } finally {
        Pop-Location
    }
    $zeilen = @($roh | ForEach-Object { Verdecke ([string]$_) } | Where-Object { $_.Trim() })
    return [pscustomobject]@{ Code = $code; Zeilen = $zeilen }
}

function Konto-DerSeite {
    # Die SID des Kontos, unter dem die Aufgabe freimarken-spielerseite laeuft. $null, wenn es
    # die Aufgabe noch nicht gibt: Dann setzt install_spielerseite_task.ps1 die Dateirechte.
    # Wirft, wenn sich der Principal nicht aufloesen laesst.
    $aufgabe = Get-ScheduledTask -TaskName "freimarken-spielerseite" -ErrorAction SilentlyContinue
    if ($null -eq $aufgabe) { return $null }
    $konto = [string]$aufgabe.Principal.UserId
    if ($konto -match '^S-1-[0-9-]+$') { return $konto }
    return ([System.Security.Principal.NTAccount]$konto).Translate(
        [System.Security.Principal.SecurityIdentifier]).Value
}

function Sperre-FuerSeite {
    # Das Konto der Seite (der Principal der Aufgabe freimarken-spielerseite) darf den Zugang
    # des Managers nicht lesen: data\spielerseite vererbt ihm Leserecht, und mit dieser Datei
    # haette es die Rechte des Managers. Gibt es die Aufgabe noch nicht, setzt
    # install_spielerseite_task.ps1 dieselbe Sperre. Gibt $false, wenn sie nicht sitzt.
    param([Parameter(Mandatory = $true)][string]$Pfad)
    try { $sid = Konto-DerSeite } catch { return $false }
    if ($null -eq $sid) { return $true }
    & icacls.exe $Pfad /deny ("*" + $sid + ":(RD)") | Out-Null
    return ($LASTEXITCODE -eq 0)
}

function Beschraenke-FuerSeite {
    # Der Zugang der Seite: nur Administratoren, SYSTEM und das Konto der Seite (lesen), ohne
    # die Rechte, die data\ vererbt - dieselbe Regel wie in install_spielerseite_task.ps1,
    # hier fuer eine Datei, die erst ein spaeterer Lauf anlegt. Ohne Aufgabe setzt sie die
    # Installation. Gibt $false, wenn die Rechte nicht sitzen.
    param([Parameter(Mandatory = $true)][string]$Pfad)
    try { $sid = Konto-DerSeite } catch { return $false }
    if ($null -eq $sid) { return $true }
    & icacls.exe $Pfad /inheritance:r /grant:r "*S-1-5-32-544:(F)" "*S-1-5-18:(F)" ("*" + $sid + ":(R)") | Out-Null
    return ($LASTEXITCODE -eq 0)
}

function Rufe-Mariadb {
    # Schickt SQL ueber die Standardeingabe an den Client. Benutzer und Kennwort stehen in
    # einer Optionsdatei im Temp-Ordner des aufrufenden Kontos - nicht in der
    # Kommandozeile, die jeder Prozessliste sichtbar waere. --raw, damit ein Backstrich in
    # SHOW GRANTS nicht verdoppelt ankommt.
    param(
        [Parameter(Mandatory = $true)][string]$Benutzer,
        [Parameter(Mandatory = $true)][string]$Kennwort,
        [Parameter(Mandatory = $true)][string]$Sql
    )
    # Ein Fehlertext des Clients darf das Skript hier nicht abbrechen; er wird
    # eingesammelt, geschwaerzt und vom Aufrufer gezeigt.
    $ErrorActionPreference = "Continue"
    $optionen = [System.IO.Path]::GetTempFileName()
    try {
        $inhalt = "[client]`nuser=" + $Benutzer + "`npassword=" + '"' + $Kennwort + '"' + "`n"
        [System.IO.File]::WriteAllText($optionen, $inhalt, (New-Object System.Text.ASCIIEncoding))
        $roh = @($Sql | & $script:mysql "--defaults-extra-file=$optionen" --host=127.0.0.1 --port=3306 --batch --raw --skip-column-names 2>&1)
        $code = $LASTEXITCODE
    } finally {
        Remove-Item -LiteralPath $optionen -Force -ErrorAction SilentlyContinue
    }
    $zeilen = New-Object 'System.Collections.Generic.List[string]'
    $fehler = New-Object 'System.Collections.Generic.List[string]'
    foreach ($eintrag in $roh) {
        if ($eintrag -is [System.Management.Automation.ErrorRecord]) {
            $fehler.Add((Verdecke ([string]$eintrag.Exception.Message)))
        } elseif ($null -ne $eintrag) {
            $zeilen.Add([string]$eintrag)
        }
    }
    return [pscustomobject]@{ Code = $code; Zeilen = @($zeilen.ToArray()); Fehler = @($fehler.ToArray()) }
}

function Zeige-Fehler($ergebnis) {
    foreach ($zeile in @($ergebnis.Fehler)) { Schlecht $zeile }
}

Write-Host "Spielerseite - Datenbank einrichten" -ForegroundColor White
Write-Host "Repository: $repoWurzel"

$istAdmin = ([Security.Principal.WindowsPrincipal] `
    [Security.Principal.WindowsIdentity]::GetCurrent()
    ).IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
if (-not $istAdmin) {
    Schlecht "Dieses Skript braucht eine Admin-PowerShell (es schreibt unter data\ und liest"
    Schlecht "das root-Kennwort von MariaDB)."
    exit 1
}

foreach ($s in @($Spielschema, $Spielprobenschema)) {
    if (-not (Test-Name $s)) { Schlecht "Kein Schemaname: '$s'"; exit 1 }
}
if ($Spielschema -clike "*_test" -or -not ($Spielprobenschema -clike "*_test")) {
    Schlecht "Das Spielschema darf nicht auf _test enden, das Spielprobenschema muss es."
    exit 1
}

# --- 1. Listen -------------------------------------------------------------------------
Schritt "Leseliste und Liste der eigenen Tabellen lesen"
try {
    $leseliste = Lies-Leseliste -Datei $leselisteDatei
    $tabellenliste = Lies-Tabellenliste -Datei $tabellenlisteDatei
} catch {
    Schlecht "Eine Liste ist nicht lesbar: $($_.Exception.Message)"
    exit 1
}
$spaltenZahl = 0
foreach ($t in $leseliste.Keys) { $spaltenZahl += @($leseliste[$t]).Count }
Gut "$($leseliste.Count) Tabellen, $spaltenZahl Spalten aus $leselisteDatei"
Gut "$($tabellenliste.Count) eigene Tabellen aus $tabellenlisteDatei"

# --- 2. root-Kennwort ------------------------------------------------------------------
Schritt "root-Kennwort bestimmen"
if (-not (Test-Path -LiteralPath $freimarkenZugang)) {
    Schlecht "$freimarkenZugang fehlt."
    Schlecht "Zuerst MariaDB einrichten: freimarken\skripte\mariadb_einrichten.bat"
    exit 1
}
$freimarkenWerte = Lies-Properties -Zeilen @(Get-Content -LiteralPath $freimarkenZugang -Encoding UTF8)
$rootKennwort = $freimarkenWerte["root.passwort"]
if ([string]::IsNullOrEmpty($rootKennwort)) {
    Hinweis "In datenbank.properties steht kein root.passwort."
    $sicher = Read-Host -AsSecureString "root-Kennwort von MariaDB"
    $rootKennwort = (New-Object System.Management.Automation.PSCredential("root", $sicher)).GetNetworkCredential().Password
}
if ([string]::IsNullOrEmpty($rootKennwort) -or $rootKennwort -notmatch '^[^"\\\r\n]+\z') {
    Schlecht "Das root-Kennwort ist leer oder enthaelt ein Anfuehrungszeichen, einen"
    Schlecht "Backstrich oder einen Zeilenumbruch - so laesst es sich nicht sicher uebergeben."
    exit 1
}
$script:geheimnisse.Add($rootKennwort)

# --- 3. Werkzeug ----------------------------------------------------------------------
Schritt "MariaDB-Client suchen"
$script:mysql = $null
if (-not [string]::IsNullOrWhiteSpace($Werkzeug)) {
    if (Test-Path -LiteralPath $Werkzeug) { $script:mysql = (Resolve-Path -LiteralPath $Werkzeug).ProviderPath }
} else {
    foreach ($muster in @("C:\Program Files\MariaDB*\bin\mariadb.exe",
                          "C:\Program Files\MariaDB*\bin\mysql.exe")) {
        $treffer = Get-ChildItem $muster -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($treffer) { $script:mysql = $treffer.FullName; break }
    }
}
if (-not $script:mysql) { Schlecht "mariadb.exe nicht gefunden (Parameter -Werkzeug)."; exit 1 }
Gut "Werkzeug: $($script:mysql)"

# --- 4. Bestand der Schemata -----------------------------------------------------------
Schritt "Tabellen und Spalten in $Spielschema, $Spielprobenschema und den eigenen Schemata lesen"
$abfrage = Baue-Spaltenabfrage -Schemata (@($Spielschema, $Spielprobenschema) + $EIGENE)
$antwort = Rufe-Mariadb -Benutzer "root" -Kennwort $rootKennwort -Sql $abfrage
if ($antwort.Code -ne 0) {
    Zeige-Fehler $antwort
    Schlecht "Die Anmeldung als root ist gescheitert (Code $($antwort.Code)). Laeuft MariaDB,"
    Schlecht "und stimmt root.passwort in $freimarkenZugang?"
    exit 1
}
$bestand = Lies-Spaltenbestand -Zeilen $antwort.Zeilen
Gut "$($antwort.Zeilen.Count) Spalten gefunden"

# --- Nur pruefen (Nachzug des Managers) ----------------------------------------------------
if ($NurPruefen) {
    # Bis hier hat das Skript nur gelesen. Der Manager fragt so alle 15 Minuten bei LAUFENDER
    # Seite, ob das Plugin die fehlenden Tabellen inzwischen angelegt hat; ein Einrichten
    # entzoege der Seite dabei kurz alle Rechte. Die setzt danach die ganze Bereitstellung,
    # bei gestoppter Seite.
    Schritt "Nur pruefen: fehlen im Spielschema noch Tabellen oder Spalten?"
    $offen = @(Fehlt-ImSpielschema -Leseliste $leseliste -Spielschemata @($Spielschema, $Spielprobenschema) -EigeneSchemata $EIGENE -Vorhanden $bestand)
    foreach ($f in $offen) { Hinweis $f }
    if ($offen.Count -gt 0) {
        Write-Host "`nEs fehlen noch $($offen.Count) Tabellen oder Spalten."
        exit 1
    }
    Write-Host "`nAlle Tabellen und Spalten der Leseliste sind da."
    exit 0
}

# --- 5. Netzmuster ---------------------------------------------------------------------
if ($OhneNetz) {
    $LanMuster = ""
    Hinweis "Ohne Benutzer fuer das LAN (-OhneNetz)."
} elseif ([string]::IsNullOrWhiteSpace($LanMuster)) {
    # Das Netz der Standardroute. Eine einzelne Route kaeme ohne @() als Objekt statt als
    # Liste an.
    $routen = @(Get-NetRoute -AddressFamily IPv4 -DestinationPrefix "0.0.0.0/0" -ErrorAction SilentlyContinue)
    $schnittstelle = Waehle-Standardroute -Routen $routen
    $LanMuster = ""
    if ($null -ne $schnittstelle) {
        $adressen = @(Get-NetIPAddress -AddressFamily IPv4 -InterfaceIndex $schnittstelle -ErrorAction SilentlyContinue |
            ForEach-Object { [string]$_.IPAddress })
        $LanMuster = Bilde-LanMuster -Adressen $adressen
    }
    if ([string]::IsNullOrWhiteSpace($LanMuster)) {
        Hinweis "Kein lokales Netz an der Standardroute erkannt - kein Benutzer fuer das LAN."
    }
}

$abweichungen = New-Object 'System.Collections.Generic.List[string]'
$fehlend = New-Object 'System.Collections.Generic.List[string]'

foreach ($rolle in $ROLLEN) {
    $BENUTZER = $rolle.Benutzer
    $zugang = $rolle.Datei
    Write-Host "`n--- Konto $BENUTZER ---" -ForegroundColor White

    # --- a. Kennwort ---------------------------------------------------------------------
    Schritt "Kennwort fuer $BENUTZER bestimmen"
    $vorhandeneWerte = $null
    if (Test-Path -LiteralPath $zugang) {
        $vorhandeneWerte = Lies-Properties -Zeilen @(Get-Content -LiteralPath $zugang -Encoding UTF8)
    }
    $kennwort = $null
    if ($null -ne $vorhandeneWerte) {
        if ($vorhandeneWerte.ContainsKey("benutzer") -and $vorhandeneWerte["benutzer"].Trim() -cne $BENUTZER) {
            Schlecht "In $zugang steht ein anderer Benutzer als $BENUTZER."
            Schlecht "Dieses Skript richtet dort nur $BENUTZER ein; die Zeile benutzer anpassen."
            exit 1
        }
        $kennwort = $vorhandeneWerte["passwort"]
        if (-not [string]::IsNullOrEmpty($kennwort) -and -not (Test-KennwortForm $kennwort)) {
            Schlecht "Das Kennwort in $zugang hat nicht die erwartete Form (20 bis 128"
            Schlecht "Zeichen aus A-Z, a-z, 0-9, - und _). Die Zeile passwort loeschen, dann"
            Schlecht "erzeugt das Skript ein neues."
            exit 1
        }
    }
    if ([string]::IsNullOrEmpty($kennwort)) {
        $kennwort = Neues-Kennwort
        Gut "Neues Kennwort fuer $BENUTZER erzeugt."
    } else {
        Gut "Kennwort fuer $BENUTZER aus $zugang wird weiterbenutzt."
    }
    $script:geheimnisse.Add($kennwort)

    # --- a2. Codegeheimnis [S48]: nur fuer die Seite, nur bei Fehlen, nie ersetzt ----------
    # Ein vorhandenes code.geheimnis bleibt (auch wenn die Datei unten neu geschrieben wird);
    # fehlt es, kommt derselbe Wert wie beim Plugin aus data\freimarken\code.geheimnis.
    $codeGeheimnis = $null
    $codeFehlt = $false
    if ($rolle.Rolle -eq "seite") {
        if ($null -ne $vorhandeneWerte -and (Ist-CodeGeheimnis $vorhandeneWerte["code.geheimnis"])) {
            $codeGeheimnis = $vorhandeneWerte["code.geheimnis"].Trim()
        } elseif ($null -ne $vorhandeneWerte -and $vorhandeneWerte.ContainsKey("code.geheimnis")) {
            Hinweis "code.geheimnis in $zugang ist unbrauchbar - nicht ersetzt; von Hand pruefen."
        } else {
            $codeGeheimnis = Hole-CodeGeheimnis
            $codeFehlt = ($null -ne $codeGeheimnis)
            if ($null -eq $codeGeheimnis) {
                Hinweis "data\freimarken\code.geheimnis ist unbrauchbar - die Seite bleibt bei der Ableitung aus dem Kennwort."
            }
        }
        if ($null -ne $codeGeheimnis) { $script:geheimnisse.Add($codeGeheimnis) }
    }

    # --- b. Zugangsdatei ZUERST ablegen ----------------------------------------------------
    Schritt "Zugangsdaten ablegen (vor dem Anlegen des Benutzers)"
    $fehlendeSchluessel = @()
    if ($null -ne $vorhandeneWerte) {
        foreach ($k in @("url", "url.test", "benutzer", "passwort")) {
            if ([string]::IsNullOrEmpty($vorhandeneWerte[$k])) { $fehlendeSchluessel += $k }
        }
    }
    if ($null -ne $vorhandeneWerte -and $fehlendeSchluessel.Count -eq 0) {
        if ($codeFehlt) {
            # Anhaengen statt neu schreiben: Die Datei behaelt ihre Dateirechte.
            try {
                $vorher = [System.IO.File]::ReadAllText($zugang)
                $anhang = ""
                if ($vorher.Length -gt 0 -and -not $vorher.EndsWith("`n")) { $anhang = "`n" }
                $anhang += "# Gemeinsames Geheimnis der Codes mit Plugin und Manager [S48].`ncode.geheimnis=$codeGeheimnis`n"
                [System.IO.File]::AppendAllText($zugang, $anhang, (New-Object System.Text.UTF8Encoding($false)))
                Gut "code.geheimnis ergaenzt (derselbe Wert wie beim Plugin): $zugang"
            } catch {
                Schlecht "Konnte code.geheimnis nicht in $zugang eintragen: $($_.Exception.Message)"
            }
        } else {
            Gut "vorhanden und vollstaendig, unveraendert: $zugang"
        }
    } else {
        $inhalt = Baue-Zugangsinhalt -Benutzer $BENUTZER -Kennwort $kennwort -EigeneSchemata $EIGENE -Rechner $env:COMPUTERNAME
        if ($null -ne $codeGeheimnis) {
            $inhalt += "# Gemeinsames Geheimnis der Codes mit Plugin und Manager [S48].`ncode.geheimnis=$codeGeheimnis`n"
        }
        try {
            New-Item -ItemType Directory -Force -Path $zugangsOrdner | Out-Null
            # Die Dateirechte VOR dem Geheimnis: Eine neue Datei erbt von data\spielerseite das
            # Leserecht des Kontos der Seite. Laeuft die Seite schon, koennte sie das Kennwort
            # lesen, bevor die Rechte sitzen (Begutachtung vom 30.11.2026).
            if (-not (Test-Path -LiteralPath $zugang)) {
                New-Item -ItemType File -Path $zugang | Out-Null
            }
            if ($rolle.Rolle -eq "manager") {
                if (-not (Sperre-FuerSeite -Pfad $zugang)) {
                    throw "Die Lesesperre fuer das Konto der Seite liess sich nicht setzen."
                }
            } elseif (-not (Beschraenke-FuerSeite -Pfad $zugang)) {
                throw "Die Dateirechte fuer das Konto der Seite liessen sich nicht setzen."
            }
            # Ohne BOM; eine vorhandene Datei behaelt dabei ihre Dateirechte.
            [System.IO.File]::WriteAllText($zugang, $inhalt, (New-Object System.Text.UTF8Encoding($false)))
        } catch {
            Schlecht "Konnte $zugang nicht schreiben: $($_.Exception.Message)"
            Schlecht "Ohne diese Datei wuerde ein Kennwort vergeben, das niemand kennt - Abbruch."
            exit 1
        }
        if ($fehlendeSchluessel.Count -gt 0) {
            Gut "ergaenzt (fehlte: $($fehlendeSchluessel -join ', ')): $zugang"
        } else {
            Gut "geschrieben: $zugang"
        }
    }
    if ($rolle.Rolle -eq "manager") {
        if (Sperre-FuerSeite -Pfad $zugang) {
            Gut "das Konto der Seite darf $zugang nicht lesen"
        } else {
            Schlecht "Die Lesesperre fuer das Konto der Seite auf $zugang liess sich nicht setzen."
            exit 1
        }
    }
    if (-not [string]::IsNullOrWhiteSpace($LanMuster)) {
        Gut "Probenbenutzer aus dem LAN: '$BENUTZER'@'$LanMuster' (nur Schemata auf _test)"
    }

    # --- c. Schemata, Benutzer, Rechte ---------------------------------------------------
    Schritt "Schemata, Benutzer und Rechte fuer $BENUTZER setzen"
    $konten = @(Baue-Konten -Spielschemata $rolle.Spielschemata -EigeneSchemata $EIGENE -LanMuster $LanMuster)
    $eigenrechte = Eigene-Rechte -Tabellenliste $tabellenliste -Rolle $rolle.Rolle
    # Fruehere Konten fuer andere Rechner: Baue-Einrichtung stellt ihr Entfernen vor alles andere.
    $antwort = Rufe-Mariadb -Benutzer "root" -Kennwort $rootKennwort -Sql (Baue-Hostabfrage -Benutzer $BENUTZER)
    if ($antwort.Code -ne 0) {
        Zeige-Fehler $antwort
        Schlecht "Die vorhandenen Konten von $BENUTZER liessen sich nicht lesen (Code $($antwort.Code))."
        exit 1
    }
    $fremde = @(Fremde-Hosts -Hosts $antwort.Zeilen -Konten $konten)
    try {
        $plan = Baue-Einrichtung -Benutzer $BENUTZER -Leseliste $leseliste -Konten $konten -EigeneSchemata $EIGENE -Eigenrechte $eigenrechte -Kennwort $kennwort -Vorhanden $bestand -Fremde $fremde
    } catch {
        Schlecht (Verdecke $_.Exception.Message)
        exit 1
    }
    foreach ($f in @($plan.Fehlt)) { Hinweis $f; $fehlend.Add($f) }
    foreach ($h in @($fremde)) {
        if (@($plan.Unbildbar) -ccontains $h) {
            Hinweis "Frueheres Konto '$BENUTZER'@'$h' laesst sich nicht sicher benennen - bitte von Hand entfernen."
        } else {
            Hinweis "Frueheres Konto '$BENUTZER'@'$h' wird entfernt."
        }
    }
    $antwort = Rufe-Mariadb -Benutzer "root" -Kennwort $rootKennwort -Sql (@($plan.Saetze) -join "`n")
    if ($antwort.Code -ne 0) {
        Zeige-Fehler $antwort
        Schlecht "Das Einrichten ist gescheitert (Code $($antwort.Code)). Die Pruefung unten zeigt,"
        Schlecht "was jetzt fehlt; nach der Behebung dieses Skript erneut starten."
    }
    $gesetzt = @(@($plan.Saetze) | Where-Object { $_ -like "GRANT *" }).Count
    Gut "$gesetzt Rechte-Saetze fuer $($konten.Count) Konten geschickt"

    # --- d. Pruefen ----------------------------------------------------------------------
    Schritt "Pruefen: SHOW GRANTS fuer $BENUTZER"
    foreach ($konto in $konten) {
        $wer = Konto-Text -Benutzer $BENUTZER -Rechner $konto.Rechner
        $antwort = Rufe-Mariadb -Benutzer "root" -Kennwort $rootKennwort -Sql "SHOW GRANTS FOR $wer;"
        if ($antwort.Code -ne 0) {
            Zeige-Fehler $antwort
            $abweichungen.Add("$($wer): SHOW GRANTS gescheitert")
            continue
        }
        $erwartet = @(Erwartete-Rechte -Leseliste $leseliste -Konto $konto -Eigenrechte $eigenrechte)
        $befund = @(Vergleiche-Rechte -Erwartet $erwartet -Zeilen $antwort.Zeilen)
        if ($befund.Count -eq 0) {
            Gut "$($wer): genau die $($erwartet.Count) erwarteten Rechte"
        } else {
            foreach ($b in $befund) {
                Schlecht "$($wer): $b"
                $abweichungen.Add("$($wer): $b")
            }
        }
    }

    Schritt "Pruefen: keine Konten von $BENUTZER ausser denen dieses Laufs"
    # Noch einmal gelesen, NACH dem Einrichten: Ein Konto, das sich nicht entfernen liess oder
    # das unterdessen jemand angelegt hat, faellt hier auf und verhindert die Zeile "genau".
    $antwort = Rufe-Mariadb -Benutzer "root" -Kennwort $rootKennwort -Sql (Baue-Hostabfrage -Benutzer $BENUTZER)
    if ($antwort.Code -ne 0) {
        Zeige-Fehler $antwort
        $abweichungen.Add("Die Konten von $BENUTZER liessen sich nicht lesen (Code $($antwort.Code))")
    } else {
        $uebrig = @(Pruefe-Kontenliste -Benutzer $BENUTZER -Hosts $antwort.Zeilen -Konten $konten)
        if ($uebrig.Count -eq 0) {
            Gut "nur die $($konten.Count) Konten dieses Laufs"
        }
        foreach ($b in $uebrig) {
            Schlecht $b
            $abweichungen.Add($b)
        }
    }

    Schritt "Pruefen: Anmeldung als $BENUTZER und Lesen jeder vorhandenen Tabelle"
    $probe = @(Baue-Anmeldeprobe -Leseliste $leseliste -Spielschemata $rolle.Spielschemata -Vorhanden $bestand -Tabellenliste $tabellenliste -Eigenrechte $eigenrechte -EigeneSchemata $EIGENE)
    $antwort = Rufe-Mariadb -Benutzer $BENUTZER -Kennwort $kennwort -Sql ($probe -join "`n")
    $ich = ""
    if ($antwort.Zeilen.Count -gt 0) { $ich = $antwort.Zeilen[0].Trim() }
    if ($antwort.Code -ne 0) {
        Zeige-Fehler $antwort
        $abweichungen.Add("Anmeldung oder Lesen als $BENUTZER gescheitert (Code $($antwort.Code))")
    } elseif ($ich -cne "$BENUTZER@localhost") {
        $abweichungen.Add("Angemeldet als '$ich' statt $BENUTZER@localhost")
    } else {
        Gut "angemeldet als $ich, $($probe.Count - 1) Tabellen lesbar"
    }

    # --- e. Tabellen der Seite ----------------------------------------------------------
    # Gleich nach ihren Rechten und vor dem Konto des Managers (DIE REIHENFOLGE oben).
    if ($rolle.Rolle -eq "seite") {
        Schritt "Tabellen der Seite anlegen (als $BENUTZER, wie beim Start der Seite)"
        $seitenPython = Join-Path $repoWurzel ".venv-spielerseite\Scripts\python.exe"
        if (-not (Test-Path -LiteralPath $seitenPython)) {
            Hinweis "Kein .venv-spielerseite - die Seite legt ihre Tabellen bei ihrem ersten Start"
            Hinweis "an; danach dieses Skript erneut (install_spielerseite_task.ps1 tut beides)."
        } else {
            $anlage = Lege-Seitentabellen-An -Python $seitenPython
            foreach ($z in $anlage.Zeilen) {
                if ($anlage.Code -eq 0) { Gut $z } else { Hinweis $z }
            }
            # Neu lesen: Rechte und Pruefung des Managers saehen sonst den alten Bestand.
            $antwort = Rufe-Mariadb -Benutzer "root" -Kennwort $rootKennwort -Sql $abfrage
            if ($antwort.Code -eq 0) {
                $bestand = Lies-Spaltenbestand -Zeilen $antwort.Zeilen
            } else {
                Zeige-Fehler $antwort
                $abweichungen.Add("Tabellen nach dem Anlegen nicht lesbar (Code $($antwort.Code))")
            }
        }
    }
}

# --- Ergebnis ----------------------------------------------------------------------------
if ($fehlend.Count -gt 0) {
    Schritt "Fehlende Tabellen"
    foreach ($f in $fehlend) { Schlecht $f }
    Schlecht "Fehlt eine Tabelle des Spielschemas, legt das Plugin sie mit einem neuen"
    Schlecht "Schemaschritt beim naechsten Start des Spielservers an. Fehlt eine Tabelle der"
    Schlecht "eigenen Schemata, nennt der Schritt 'Tabellen der Seite anlegen' oben den Grund."
    Schlecht "Danach dieses Skript erneut starten (jedes Update ueber den Manager tut es)."
}
if ($abweichungen.Count -gt 0 -or $fehlend.Count -gt 0) {
    Write-Host "`nNICHT vollstaendig: $($abweichungen.Count) Abweichungen, $($fehlend.Count) fehlende Tabellen oder Spalten." -ForegroundColor Red
    exit 1
}

Write-Host "`nFertig. Die Rechte stimmen genau mit spielerseite\lesrechte.json und spielerseite\eigene_tabellen.json ueberein." -ForegroundColor Green
Write-Host "Die Zugangsdaten in $zugangsDatei und $managerDatei sind ein Geheimnis - nicht ins Repository."
exit 0
