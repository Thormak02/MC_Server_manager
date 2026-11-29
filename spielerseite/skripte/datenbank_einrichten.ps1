# Datenbank fuer die Spielerseite einrichten (Plan 12b.6, Abschnitt "Datenbank").
#
# Gedacht fuer den Server-PC, auf dem MariaDB laeuft, und zwar NACH
# freimarken/skripte/mariadb_einrichten.ps1 (Vorbild dieses Skripts): Das hat MariaDB, das
# Spielschema und data/freimarken/datenbank.properties mit root.passwort angelegt.
#
# Was es tut:
#   1. Die Leseliste aus spielerseite/lesrechte.json lesen - DIESELBE Datei, die
#      spielerseite/lesrechte.py liest und die Probe test_lesrechte.py gegen jeden
#      Lesesatz der Seite haelt. Hier steht keine zweite Liste.
#   2. Das Kennwort des Benutzers spielerseite bestimmen: aus data/spielerseite/
#      zugang.properties, wenn es die Datei schon gibt, sonst zufaellig neu. Die Datei
#      wird VOR dem Anlegen des Benutzers geschrieben (Fund 22.11.2026 im Vorbild: Bricht
#      ein Lauf dazwischen ab, gibt es sonst einen Benutzer, dessen Kennwort niemand kennt).
#   3. Die Schemata spielerseite und spielerseite_test anlegen.
#   4. 'spielerseite'@'localhost': ALL PRIVILEGES nur auf spielerseite und
#      spielerseite_test, SELECT je Spalte genau nach der Leseliste auf Spielschema und
#      Spielprobenschema - sonst nichts.
#   5. 'spielerseite'@'<LAN>.%' fuer Proben von einem anderen Rechner im LAN: dieselben
#      Rechte, aber NUR auf den Schemata, deren Name auf _test endet. Das Netz ist das der
#      Standardroute (Waehle-Standardroute), nicht die erste Adresse in Aufzaehlungsfolge.
#   6. Fruehere Konten von spielerseite fuer andere Rechner (ein altes LAN-Muster, ein Lauf
#      mit -OhneNetz) entfernen: Sie behielten sonst Kennwort und alte Rechte, denn REVOKE
#      und GRANT erreichen nur die Konten dieses Laufs.
#   7. Pruefen: SHOW GRANTS muss genau die erwarteten Rechte zeigen, es darf kein Konto
#      ausser denen dieses Laufs geben, und eine Anmeldung als spielerseite mit dem
#      Kennwort aus der Datei muss jede Tabelle der Leseliste lesen koennen. Jede
#      Abweichung wird genannt; das Skript endet dann mit Code 1.
#
# Wiederholbar: Ein zweiter Lauf behaelt das Kennwort, legt nichts doppelt an und loescht
# keine Daten. Die Rechte setzt er neu (erst alle entziehen, dann genau die erwarteten
# vergeben), damit nach einer Aenderung der Leseliste kein altes Recht stehen bleibt.
#
# Das Kennwort erscheint in keiner Ausgabe: Die Saetze gehen ueber die Standardeingabe an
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
    # Aus welchem Netz der Probenbenutzer kommen darf, z.B. "192.168.178.%".
    # Leer = aus der eigenen Adresse abgeleitet, wie im Vorbild.
    [string]$LanMuster = "",
    # Kein Benutzer fuer das LAN.
    [switch]$OhneNetz,
    # Muss zu FMS_SPIELSCHEMA bzw. FMS_SPIELSCHEMA_PROBE der Seite passen.
    [string]$Spielschema = "freimarken",
    [string]$Spielprobenschema = "freimarken_test",
    # Pfad zu mariadb.exe, falls es nicht unter C:\Program Files\MariaDB* liegt.
    [string]$Werkzeug = ""
)

$ErrorActionPreference = "Stop"
. (Join-Path $PSScriptRoot "rechte_bausteine.ps1")

function Schritt($text)  { Write-Host "`n==> $text" -ForegroundColor Cyan }
function Gut($text)      { Write-Host "    $text" -ForegroundColor Green }
function Hinweis($text)  { Write-Host "    $text" -ForegroundColor Yellow }
function Schlecht($text) { Write-Host "    $text" -ForegroundColor Red }

$BENUTZER = "spielerseite"
$EIGENE   = @("spielerseite", "spielerseite_test")

# .ProviderPath und nicht die Standardform - Begruendung im Vorbild (UNC-Pfade).
$repoWurzel       = (Resolve-Path (Join-Path $PSScriptRoot "..\..")).ProviderPath
$leselisteDatei   = Join-Path $repoWurzel "spielerseite\lesrechte.json"
$freimarkenZugang = Join-Path $repoWurzel "data\freimarken\datenbank.properties"
$zugangsOrdner    = Join-Path $repoWurzel "data\spielerseite"
$zugangsDatei     = Join-Path $zugangsOrdner "zugang.properties"

# Was nie in einer Ausgabe erscheinen darf; Verdecke schwaerzt es.
$script:geheimnisse = New-Object 'System.Collections.Generic.List[string]'

function Verdecke([string]$text) {
    if ($null -eq $text) { return "" }
    foreach ($g in $script:geheimnisse) {
        if (-not [string]::IsNullOrEmpty($g)) { $text = $text.Replace($g, "***") }
    }
    return $text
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

# --- 1. Leseliste ------------------------------------------------------------------
Schritt "Leseliste lesen"
try {
    $leseliste = Lies-Leseliste -Datei $leselisteDatei
} catch {
    Schlecht "Die Leseliste ist nicht lesbar: $($_.Exception.Message)"
    exit 1
}
$spaltenZahl = 0
foreach ($t in $leseliste.Keys) { $spaltenZahl += @($leseliste[$t]).Count }
Gut "$($leseliste.Count) Tabellen, $spaltenZahl Spalten aus $leselisteDatei"

# --- 2. Kennwoerter ----------------------------------------------------------------
Schritt "Kennwoerter bestimmen"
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

$vorhandeneWerte = $null
if (Test-Path -LiteralPath $zugangsDatei) {
    $vorhandeneWerte = Lies-Properties -Zeilen @(Get-Content -LiteralPath $zugangsDatei -Encoding UTF8)
}
$kennwort = $null
if ($null -ne $vorhandeneWerte) {
    if ($vorhandeneWerte.ContainsKey("benutzer") -and $vorhandeneWerte["benutzer"].Trim() -cne $BENUTZER) {
        Schlecht "In $zugangsDatei steht ein anderer Benutzer als $BENUTZER."
        Schlecht "Dieses Skript richtet nur $BENUTZER ein; die Zeile benutzer anpassen."
        exit 1
    }
    $kennwort = $vorhandeneWerte["passwort"]
    if (-not [string]::IsNullOrEmpty($kennwort) -and -not (Test-KennwortForm $kennwort)) {
        Schlecht "Das Kennwort in $zugangsDatei hat nicht die erwartete Form (20 bis 128"
        Schlecht "Zeichen aus A-Z, a-z, 0-9, - und _). Die Zeile passwort loeschen, dann"
        Schlecht "erzeugt das Skript ein neues."
        exit 1
    }
}
if ([string]::IsNullOrEmpty($kennwort)) {
    $kennwort = Neues-Kennwort
    Gut "Neues Kennwort fuer $BENUTZER erzeugt."
} else {
    Gut "Kennwort fuer $BENUTZER aus zugang.properties wird weiterbenutzt."
}
$script:geheimnisse.Add($kennwort)

# --- 3. Zugangsdatei ZUERST ablegen ------------------------------------------------
Schritt "Zugangsdaten ablegen (vor dem Anlegen des Benutzers)"
$fehlendeSchluessel = @()
if ($null -ne $vorhandeneWerte) {
    foreach ($k in @("url", "url.test", "benutzer", "passwort")) {
        if ([string]::IsNullOrEmpty($vorhandeneWerte[$k])) { $fehlendeSchluessel += $k }
    }
}
if ($null -ne $vorhandeneWerte -and $fehlendeSchluessel.Count -eq 0) {
    Gut "vorhanden und vollstaendig, unveraendert: $zugangsDatei"
} else {
    $inhalt = Baue-Zugangsinhalt -Benutzer $BENUTZER -Kennwort $kennwort -EigeneSchemata $EIGENE -Rechner $env:COMPUTERNAME
    try {
        New-Item -ItemType Directory -Force -Path $zugangsOrdner | Out-Null
        # Ohne BOM; eine vorhandene Datei behaelt dabei ihre Dateirechte.
        [System.IO.File]::WriteAllText($zugangsDatei, $inhalt, (New-Object System.Text.UTF8Encoding($false)))
    } catch {
        Schlecht "Konnte $zugangsDatei nicht schreiben: $($_.Exception.Message)"
        Schlecht "Ohne diese Datei wuerde ein Kennwort vergeben, das niemand kennt - Abbruch."
        exit 1
    }
    if ($fehlendeSchluessel.Count -gt 0) {
        Gut "ergaenzt (fehlte: $($fehlendeSchluessel -join ', ')): $zugangsDatei"
    } else {
        Gut "geschrieben: $zugangsDatei"
    }
}

# --- 4. Werkzeug ----------------------------------------------------------------------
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

# --- 5. Bestand der Spielschemata ------------------------------------------------------
Schritt "Tabellen und Spalten in $Spielschema und $Spielprobenschema lesen"
$abfrage = Baue-Spaltenabfrage -Spielschemata @($Spielschema, $Spielprobenschema)
$antwort = Rufe-Mariadb -Benutzer "root" -Kennwort $rootKennwort -Sql $abfrage
if ($antwort.Code -ne 0) {
    Zeige-Fehler $antwort
    Schlecht "Die Anmeldung als root ist gescheitert (Code $($antwort.Code)). Laeuft MariaDB,"
    Schlecht "und stimmt root.passwort in $freimarkenZugang?"
    exit 1
}
$bestand = Lies-Spaltenbestand -Zeilen $antwort.Zeilen
Gut "$($antwort.Zeilen.Count) Spalten gefunden"

# --- 6. Netzmuster ---------------------------------------------------------------------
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
if (-not [string]::IsNullOrWhiteSpace($LanMuster)) {
    Gut "Probenbenutzer aus dem LAN: '$BENUTZER'@'$LanMuster' (nur Schemata auf _test)"
}

# --- 7. Schemata, Benutzer, Rechte -----------------------------------------------------
Schritt "Schemata, Benutzer und Rechte setzen"
$konten = @(Baue-Konten -Spielschemata @($Spielschema, $Spielprobenschema) -EigeneSchemata $EIGENE -LanMuster $LanMuster)
# Fruehere Konten fuer andere Rechner: Baue-Einrichtung stellt ihr Entfernen vor alles andere.
$antwort = Rufe-Mariadb -Benutzer "root" -Kennwort $rootKennwort -Sql (Baue-Hostabfrage -Benutzer $BENUTZER)
if ($antwort.Code -ne 0) {
    Zeige-Fehler $antwort
    Schlecht "Die vorhandenen Konten von $BENUTZER liessen sich nicht lesen (Code $($antwort.Code))."
    exit 1
}
$fremde = @(Fremde-Hosts -Hosts $antwort.Zeilen -Konten $konten)
try {
    $plan = Baue-Einrichtung -Benutzer $BENUTZER -Leseliste $leseliste -Konten $konten -EigeneSchemata $EIGENE -Kennwort $kennwort -Vorhanden $bestand -Fremde $fremde
} catch {
    Schlecht (Verdecke $_.Exception.Message)
    exit 1
}
foreach ($f in @($plan.Fehlt)) { Hinweis $f }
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

# --- 8. Pruefen ------------------------------------------------------------------------
Schritt "Pruefen: SHOW GRANTS"
$abweichungen = New-Object 'System.Collections.Generic.List[string]'
foreach ($konto in $konten) {
    $wer = Konto-Text -Benutzer $BENUTZER -Rechner $konto.Rechner
    $antwort = Rufe-Mariadb -Benutzer "root" -Kennwort $rootKennwort -Sql "SHOW GRANTS FOR $wer;"
    if ($antwort.Code -ne 0) {
        Zeige-Fehler $antwort
        $abweichungen.Add("$($wer): SHOW GRANTS gescheitert")
        continue
    }
    $erwartet = @(Erwartete-Rechte -Leseliste $leseliste -Konto $konto)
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

Schritt "Pruefen: Anmeldung als $BENUTZER und Lesen jeder Tabelle der Leseliste"
$probe = @(Baue-Anmeldeprobe -Leseliste $leseliste -Spielschemata @($Spielschema, $Spielprobenschema) -Vorhanden $bestand)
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

# --- Ergebnis ----------------------------------------------------------------------------
if (@($plan.Fehlt).Count -gt 0) {
    Schritt "Fehlende Tabellen"
    foreach ($f in @($plan.Fehlt)) { Schlecht $f }
    Schlecht "Fehlt eine Tabelle, die das Plugin mit einem neuen Schemaschritt anlegt, legt"
    Schlecht "es sie beim naechsten Start des Spielservers an. Danach dieses Skript erneut starten."
}
if ($abweichungen.Count -gt 0 -or @($plan.Fehlt).Count -gt 0) {
    Write-Host "`nNICHT vollstaendig: $($abweichungen.Count) Abweichungen, $(@($plan.Fehlt).Count) fehlende Tabellen oder Spalten." -ForegroundColor Red
    exit 1
}

Write-Host "`nFertig. Die Rechte stimmen genau mit spielerseite\lesrechte.json ueberein." -ForegroundColor Green
Write-Host "Die Zugangsdaten in $zugangsDatei sind ein Geheimnis - nicht ins Repository."
exit 0
