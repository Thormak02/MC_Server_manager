# Bausteine fuer datenbank_einrichten.ps1 - NUR Funktionen, keine Wirkung beim Laden.
#
# Warum eine eigene Datei: Die Probe spielerseite/tests/test_betrieb.py laedt sie in eine
# PowerShell und ruft die Funktionen mit Probewerten auf. So prueft sie ohne Datenbank,
# welche Saetze das Skript an MariaDB schickt, und dass die Pruefung der Rechte in BEIDE
# Richtungen anschlaegt. Damit das Laden nie etwas tut, steht auf der Ebene der Datei
# nichts ausser Funktionen; die Probe haelt auch das fest.
#
# Die Leseliste kommt immer als Parameter herein (aus spielerseite/lesrechte.json), ebenso
# die Liste der eigenen Tabellen mit ihrem Schreiber (aus spielerseite/eigene_tabellen.json);
# hier steht kein einziger Tabellenname.
#
# GEMESSEN (MariaDB 12.3, 29.11.2026): Ein Recht auf eine TABELLE, die es noch nicht gibt,
# weist MariaDB mit Fehler 1146 ab - ausser, das Recht enthaelt CREATE. Ein CREATE auf das
# Schema hilft dabei nicht, ein Spaltenrecht verlangt immer die Tabelle. Mit CREATE auf die
# Tabelle legt das Konto nur genau sie an; DROP und ALTER bleiben ihm verwehrt. Darum bekommt
# die Seite auf jede eigene Tabelle CREATE mit (sie legt alle an), und der Manager - ohne
# CREATE - seine Rechte erst, wenn die Seite die Tabellen angelegt hat.
#
# Nur ASCII: Windows PowerShell 5.1 liest eine Datei ohne BOM als ANSI.
#
# Rueckgaben: Listen kommen Element fuer Element aus der Funktion; wer sie benutzt,
# schreibt @(...) darum. Eine Menge (HashSet) kommt mit vorangestelltem Komma, damit die
# Pipeline sie nicht in einzelne Zeichenketten zerlegt.

function Test-Name {
    # Wie spielerseite/lesrechte.py: kleiner Anfangsbuchstabe, dann a-z, 0-9 und _,
    # hoechstens 64 Zeichen. Diese Namen landen ungeflohen im SQL; erst dieser Riegel
    # macht das sicher. \z statt $, weil $ auch vor einem Zeilenumbruch am Ende passt.
    param([string]$Name)
    return ($null -ne $Name) -and ($Name -cmatch '^[a-z][a-z0-9_]{0,63}\z')
}

function Test-KennwortForm {
    # Nur Zeichen, die in SQL-Zeichenkette, Properties-Datei und JDBC-Adresse nichts
    # bedeuten - dieselben, die Neues-Kennwort erzeugt.
    param([string]$Kennwort)
    return ($null -ne $Kennwort) -and ($Kennwort -cmatch '^[A-Za-z0-9_-]{20,128}\z')
}

function Neues-Kennwort {
    # Wie im Vorbild freimarken/skripte/mariadb_einrichten.ps1.
    param([int]$Laenge = 28)
    $zeichen = "abcdefghijkmnopqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789-_".ToCharArray()
    $rohdaten = New-Object byte[] $Laenge
    # Create().GetBytes statt ::Fill - letzteres gibt es erst ab .NET 6.
    $zufall = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $zufall.GetBytes($rohdaten) } finally { $zufall.Dispose() }
    return (-join ($rohdaten | ForEach-Object { $zeichen[$_ % $zeichen.Length] }))
}

function Lies-Json {
    # Die EINE Stelle, an der eine Datendatei gelesen wird.
    param([Parameter(Mandatory = $true)][string]$Datei)
    return ((Get-Content -LiteralPath $Datei -Raw -Encoding UTF8) | ConvertFrom-Json)
}

function Lies-Leseliste {
    # Die Leseliste der Seite - dieselbe Datei, die spielerseite/lesrechte.py liest, und
    # mit denselben Regeln geprueft. Rueckgabe: geordnet, Tabelle -> Spalten (string[]).
    param([Parameter(Mandatory = $true)][string]$Datei)
    $roh = Lies-Json -Datei $Datei
    if ($null -eq $roh -or $null -eq $roh.tabellen) {
        throw "In der Leseliste fehlt 'tabellen': $Datei"
    }
    $ergebnis = [ordered]@{}
    foreach ($eintrag in $roh.tabellen.PSObject.Properties) {
        $tabelle = [string]$eintrag.Name
        if (-not (Test-Name $tabelle)) {
            throw "Leseliste: kein Tabellenname: '$tabelle'"
        }
        if (-not ($eintrag.Value -is [array])) {
            throw "Leseliste: Die Spalten von $tabelle sind keine Liste."
        }
        $gesehen = New-Object 'System.Collections.Generic.HashSet[string]' ([StringComparer]::Ordinal)
        $spalten = New-Object 'System.Collections.Generic.List[string]'
        foreach ($spalte in @($eintrag.Value)) {
            if (-not ($spalte -is [string]) -or -not (Test-Name $spalte)) {
                throw "Leseliste: kein Spaltenname bei ${tabelle}: '$spalte'"
            }
            if (-not $gesehen.Add($spalte)) {
                throw "Leseliste: doppelte Spalte bei ${tabelle}: $spalte"
            }
            $spalten.Add($spalte)
        }
        if ($spalten.Count -eq 0) {
            throw "Leseliste: $tabelle hat keine Spalten."
        }
        $ergebnis[$tabelle] = $spalten.ToArray()
    }
    if ($ergebnis.Count -eq 0) {
        throw "Die Leseliste ist leer: $Datei"
    }
    return $ergebnis
}

function Lies-Tabellenliste {
    # Die eigenen Tabellen der Seite mit ihrem EINEN Schreiber - dieselbe Datei, die
    # spielerseite/eigene_tabellen.py liest, mit denselben Regeln geprueft. Rueckgabe:
    # geordnet, Tabelle -> @{ Schreiber; ManagerLiest; Spalten }.
    param([Parameter(Mandatory = $true)][string]$Datei)
    $roh = Lies-Json -Datei $Datei
    if ($null -eq $roh -or $null -eq $roh.tabellen) {
        throw "In der Tabellenliste fehlt 'tabellen': $Datei"
    }
    $ergebnis = [ordered]@{}
    foreach ($eintrag in $roh.tabellen.PSObject.Properties) {
        $tabelle = [string]$eintrag.Name
        if (-not (Test-Name $tabelle)) { throw "Tabellenliste: kein Tabellenname: '$tabelle'" }
        $wert = $eintrag.Value
        if ($null -eq $wert -or -not ($wert -is [System.Management.Automation.PSCustomObject])) {
            throw "Tabellenliste: $tabelle ist kein Eintrag."
        }
        foreach ($angabe in $wert.PSObject.Properties) {
            if (@("schreiber", "spalten", "manager_liest") -cnotcontains $angabe.Name) {
                throw "Tabellenliste: $tabelle hat unbekannte Angaben ($($angabe.Name))."
            }
        }
        $schreiber = $wert.schreiber
        if (-not ($schreiber -is [string]) -or @("seite", "manager") -cnotcontains $schreiber) {
            throw "Tabellenliste: $tabelle hat keinen bekannten Schreiber."
        }
        $liest = $false
        if ($null -ne $wert.PSObject.Properties["manager_liest"]) {
            if (-not ($wert.manager_liest -is [bool])) { throw "Tabellenliste: manager_liest bei $tabelle ist kein Wahrheitswert." }
            $liest = [bool]$wert.manager_liest
        }
        if ($liest -and $schreiber -cne "seite") {
            throw "Tabellenliste: manager_liest bei $tabelle gilt nur fuer eine Tabelle der Seite."
        }
        if (-not ($wert.spalten -is [array])) { throw "Tabellenliste: Die Spalten von $tabelle sind keine Liste." }
        $gesehen = New-Object 'System.Collections.Generic.HashSet[string]' ([StringComparer]::Ordinal)
        $spalten = New-Object 'System.Collections.Generic.List[string]'
        foreach ($spalte in @($wert.spalten)) {
            if (-not ($spalte -is [string]) -or -not (Test-Name $spalte)) {
                throw "Tabellenliste: kein Spaltenname bei ${tabelle}: '$spalte'"
            }
            if (-not $gesehen.Add($spalte)) { throw "Tabellenliste: doppelte Spalte bei ${tabelle}: $spalte" }
            $spalten.Add($spalte)
        }
        if ($spalten.Count -eq 0) { throw "Tabellenliste: $tabelle hat keine Spalten." }
        $ergebnis[$tabelle] = [pscustomobject]@{
            Schreiber    = $schreiber
            ManagerLiest = $liest
            Spalten      = $spalten.ToArray()
        }
    }
    if ($ergebnis.Count -eq 0) { throw "Die Tabellenliste ist leer: $Datei" }
    return $ergebnis
}

function Eigene-Rechte {
    # Die Rechte eines Kontos je eigener Tabelle - dieselbe Regel wie
    # spielerseite/eigene_tabellen.py (rechte). seite: SELECT, INSERT, UPDATE, DELETE, CREATE
    # auf ihre Tabellen, SELECT und CREATE auf die des Managers. manager: SELECT, INSERT,
    # UPDATE, DELETE auf seine, SELECT auf die mit manager_liest. Rueckgabe: geordnet,
    # Tabelle -> Rechte (string[], in der Folge, in der MariaDB sie zeigt).
    param(
        [Parameter(Mandatory = $true)]$Tabellenliste,
        [Parameter(Mandatory = $true)][string]$Rolle
    )
    if (@("seite", "manager") -cnotcontains $Rolle) { throw "Unbekannte Rolle: '$Rolle'" }
    $ergebnis = [ordered]@{}
    foreach ($t in $Tabellenliste.Keys) {
        $eintrag = $Tabellenliste[$t]
        if ($Rolle -ceq "seite") {
            if ($eintrag.Schreiber -ceq "seite") {
                $ergebnis[$t] = @("SELECT", "INSERT", "UPDATE", "DELETE", "CREATE")
            } else {
                $ergebnis[$t] = @("SELECT", "CREATE")
            }
        } elseif ($eintrag.Schreiber -ceq "manager") {
            $ergebnis[$t] = @("SELECT", "INSERT", "UPDATE", "DELETE")
        } elseif ($eintrag.ManagerLiest) {
            $ergebnis[$t] = @("SELECT")
        }
    }
    return $ergebnis
}

function Test-Rechte {
    # Nur diese Woerter landen als Rechte im SQL.
    param([string[]]$Rechte)
    if (@($Rechte).Count -eq 0) { return $false }
    foreach ($r in @($Rechte)) {
        if (@("SELECT", "INSERT", "UPDATE", "DELETE", "CREATE") -cnotcontains $r) { return $false }
    }
    return $true
}

function Lies-Properties {
    # Einfache Form wie im Vorbild: Schluessel bis zum ersten "=", Kommentare mit # oder !.
    # Der Wert verliert nur den Zwischenraum am ANFANG - wie bei Java und zugang.py; ein
    # Leerzeichen am Ende gehoert zum Wert (und faellt dann bei Test-KennwortForm auf).
    param([string[]]$Zeilen)
    $werte = New-Object System.Collections.Hashtable -ArgumentList ([StringComparer]::Ordinal)
    foreach ($zeile in @($Zeilen)) {
        if ($null -eq $zeile) { continue }
        $text = $zeile.TrimStart()
        if ($text.Length -eq 0 -or $text[0] -eq [char]'#' -or $text[0] -eq [char]'!') { continue }
        $i = $text.IndexOf("=")
        if ($i -lt 1) { continue }
        $werte[$text.Substring(0, $i).Trim()] = $text.Substring($i + 1).TrimStart()
    }
    return $werte
}

function Baue-Zugangsinhalt {
    # Der Inhalt von data/spielerseite/zugang.properties - so, wie spielerseite/zugang.py
    # ihn liest: url (eigenes Schema), url.test (eigenes Probenschema), benutzer, passwort.
    # url.test.netz ist fuer Proben von einem anderen Rechner im LAN.
    param(
        [Parameter(Mandatory = $true)][string]$Benutzer,
        [Parameter(Mandatory = $true)][string]$Kennwort,
        [Parameter(Mandatory = $true)][string[]]$EigeneSchemata,
        [string]$Rechner = ""
    )
    if (-not (Test-Name $Benutzer)) { throw "Kein Benutzername: '$Benutzer'" }
    if (-not (Test-KennwortForm $Kennwort)) { throw "Das Kennwort hat nicht die erwartete Form." }
    if (@($EigeneSchemata).Count -ne 2) { throw "Erwartet: eigenes Schema und eigenes Probenschema." }
    $betrieb = $EigeneSchemata[0]
    $probe = $EigeneSchemata[1]
    if (-not (Test-Name $betrieb) -or -not (Test-Name $probe) -or -not ($probe -clike "*_test")) {
        throw "Die eigenen Schemata muessen Namen sein, das zweite endet auf _test."
    }
    $zeilen = New-Object 'System.Collections.Generic.List[string]'
    $zeilen.Add("# Zugangsdaten fuer das Schema der Spielerseite (Datenbankbenutzer $Benutzer).")
    $zeilen.Add("# Erzeugt von spielerseite/skripte/datenbank_einrichten.ps1.")
    $zeilen.Add("#")
    $zeilen.Add("# Liegt unter data/ und damit nicht im Repository. Wer diese Datei hat, hat die")
    $zeilen.Add("# Rechte dieses Benutzers (spielerseite/eigene_tabellen.json, lesrechte.json).")
    $zeilen.Add("url=jdbc:mariadb://127.0.0.1:3306/$betrieb")
    $zeilen.Add("url.test=jdbc:mariadb://127.0.0.1:3306/$probe")
    if ($Rechner -cmatch '^[A-Za-z0-9-]{1,63}\z') {
        $zeilen.Add("url.test.netz=jdbc:mariadb://${Rechner}:3306/$probe")
    }
    $zeilen.Add("benutzer=$Benutzer")
    $zeilen.Add("passwort=$Kennwort")
    return (($zeilen.ToArray() -join "`n") + "`n")
}

function Konto-Text {
    param(
        [Parameter(Mandatory = $true)][string]$Benutzer,
        [Parameter(Mandatory = $true)][string]$Rechner
    )
    if (-not (Test-Name $Benutzer)) { throw "Kein Benutzername: '$Benutzer'" }
    if ($Rechner -cne "localhost" -and $Rechner -cnotmatch '^([0-9]{1,3}\.){1,3}(%|[0-9]{1,3})\z') {
        throw "Kein Rechnermuster: '$Rechner'"
    }
    return "'" + $Benutzer + "'@'" + $Rechner + "'"
}

function Baue-Konten {
    # localhost bekommt alles: eigenes Schema und Probenschema, Spielschema und dessen
    # Probenschema. Ein Konto fuer das LAN (Proben von einem anderen Rechner) bekommt nur
    # Schemata, deren Name auf _test endet - nie das Spielschema, nie das eigene Schema
    # des Betriebs.
    # Ohne Spielschemata (das Konto des Managers liest dort nichts) eine leere Liste.
    param(
        [Parameter(Mandatory = $true)][AllowEmptyCollection()][string[]]$Spielschemata,
        [Parameter(Mandatory = $true)][string[]]$EigeneSchemata,
        [string]$LanMuster = ""
    )
    [pscustomobject]@{
        Rechner        = "localhost"
        Spielschemata  = @($Spielschemata)
        EigeneSchemata = @($EigeneSchemata)
    }
    if (-not [string]::IsNullOrWhiteSpace($LanMuster) -and $LanMuster -cne "localhost") {
        [pscustomobject]@{
            Rechner        = $LanMuster
            Spielschemata  = @($Spielschemata | Where-Object { $_ -clike "*_test" })
            EigeneSchemata = @($EigeneSchemata | Where-Object { $_ -clike "*_test" })
        }
    }
}

function Waehle-Standardroute {
    # Die Schnittstelle, ueber die Windows ins Netz geht: unter den Standardrouten
    # (0.0.0.0/0) die mit der kleinsten Summe aus RouteMetric und InterfaceMetric - so
    # waehlt Windows selbst. Nicht die erste Adresse in Aufzaehlungsfolge: Das kann ein VPN-
    # oder ein virtuelles Netz sein, und MSFT_NetIPAddress hat keine InterfaceMetric, nach
    # der sich dort sortieren liesse. Bei gleicher Summe gewinnt die erste.
    # Rueckgabe: InterfaceIndex, oder $null ohne Standardroute.
    param([object[]]$Routen)
    $beste = $null
    $besteSumme = [long]::MaxValue
    foreach ($r in @($Routen)) {
        if ($null -eq $r) { continue }
        $summe = [long]$r.RouteMetric + [long]$r.InterfaceMetric
        if ($summe -lt $besteSumme) {
            $beste = $r
            $besteSumme = $summe
        }
    }
    if ($null -eq $beste) { return $null }
    return [int]$beste.InterfaceIndex
}

function Bilde-LanMuster {
    # Aus den IPv4-Adressen EINER Schnittstelle das Muster a.b.c.% der ersten privaten
    # Adresse (192.168.x.x oder 10.x.x.x, wie im Vorbild). Keine passende Adresse: "".
    param([string[]]$Adressen)
    foreach ($a in @($Adressen)) {
        if ($null -eq $a) { continue }
        if ($a -cmatch '^(192\.168|10\.[0-9]{1,3})\.[0-9]{1,3}\.[0-9]{1,3}\z') {
            $teile = $a.Split(".")
            return "$($teile[0]).$($teile[1]).$($teile[2]).%"
        }
    }
    return ""
}

function Baue-Hostabfrage {
    # Fuer welche Rechner es ein Konto des Benutzers gibt (als root gelesen) - auch die, die
    # dieser Lauf nicht mehr kennt: ein frueheres LAN-Muster, ein Lauf mit -OhneNetz.
    param([Parameter(Mandatory = $true)][string]$Benutzer)
    if (-not (Test-Name $Benutzer)) { throw "Kein Benutzername: '$Benutzer'" }
    return "SELECT Host FROM mysql.user WHERE User = '" + $Benutzer + "';"
}

function Fremde-Hosts {
    # Die Rechner aus der Hostabfrage, die zu keinem Konto DIESES Laufs gehoeren, so
    # geschrieben, wie MariaDB sie fuehrt. Kein Trim und kein Ueberspringen leerer Zeilen:
    # Ein Rechner '' oder einer mit Leerzeichen ist ein eigenes Konto und muss auffallen.
    # Verglichen wird ordinal.
    param(
        [string[]]$Hosts,
        [Parameter(Mandatory = $true)][object[]]$Konten
    )
    $eigene = New-Object 'System.Collections.Generic.HashSet[string]' ([StringComparer]::Ordinal)
    foreach ($k in @($Konten)) { [void]$eigene.Add([string]$k.Rechner) }
    $gesehen = New-Object 'System.Collections.Generic.HashSet[string]' ([StringComparer]::Ordinal)
    foreach ($h in @($Hosts)) {
        if ($null -eq $h) { continue }
        if ($eigene.Contains($h)) { continue }
        if ($gesehen.Add($h)) { $h }
    }
}

function Pruefe-Kontenliste {
    # Schlusspruefung: Jeder Rechner ausserhalb der Konten dieses Laufs ist eine
    # Abweichung. Ohne sie meldete das Skript "genau", waehrend ein frueheres Konto mit
    # demselben Kennwort und alten Rechten weiter anmeldbar waere. Keine Zeile: nur die
    # Konten dieses Laufs.
    param(
        [Parameter(Mandatory = $true)][string]$Benutzer,
        [string[]]$Hosts,
        [Parameter(Mandatory = $true)][object[]]$Konten
    )
    foreach ($h in @(Fremde-Hosts -Hosts $Hosts -Konten $Konten)) {
        "fremdes Konto '" + $Benutzer + "'@'" + $h + "' besteht noch"
    }
}

function Baue-Spaltenabfrage {
    # Welche Tabellen und Spalten es in den Schemata gibt (als root gelesen) - den
    # Spielschemata und den eigenen.
    param([Parameter(Mandatory = $true)][string[]]$Schemata)
    foreach ($s in $Schemata) {
        if (-not (Test-Name $s)) { throw "Kein Schemaname: '$s'" }
    }
    $liste = (@($Schemata) | ForEach-Object { "'" + $_ + "'" }) -join ", "
    return "SELECT TABLE_SCHEMA, TABLE_NAME, COLUMN_NAME FROM information_schema.COLUMNS WHERE TABLE_SCHEMA IN ($liste);"
}

function Lies-Spaltenbestand {
    # Aus den Zeilen der Spaltenabfrage (Tabulator getrennt) eine Menge mit
    # "schema.tabelle" und "schema.tabelle.spalte".
    param([string[]]$Zeilen)
    $bestand = New-Object 'System.Collections.Generic.HashSet[string]' ([StringComparer]::Ordinal)
    foreach ($zeile in @($Zeilen)) {
        if ([string]::IsNullOrWhiteSpace($zeile)) { continue }
        $teile = $zeile.Split([char]9)
        if ($teile.Length -ne 3) { continue }
        $s = $teile[0].Trim().ToLowerInvariant()
        $t = $teile[1].Trim().ToLowerInvariant()
        $c = $teile[2].Trim().ToLowerInvariant()
        [void]$bestand.Add("$s.$t")
        [void]$bestand.Add("$s.$t.$c")
    }
    return , $bestand
}

function Sortiere-Namen {
    # Eine KOPIE, ordinal sortiert - dieselbe Ordnung fuer Erwartung und Befund.
    param([string[]]$Namen)
    $kopie = New-Object 'System.Collections.Generic.List[string]'
    foreach ($n in @($Namen)) { $kopie.Add([string]$n) }
    $kopie.Sort([StringComparer]::Ordinal)
    return $kopie.ToArray()
}

function Baue-Einrichtung {
    # Alle Saetze, die das Skript als root schickt - in dieser Reihenfolge.
    #
    # Die Rechte werden bei JEDEM Lauf neu gesetzt: erst alle entziehen, dann genau die
    # erwarteten vergeben. So verschwindet auch ein Recht, das aus der Leseliste gestrichen
    # wurde. Daten fasst das nicht an.
    #
    # SELECT geht je Spalte, genau nach der Leseliste - auch dort, wo die Liste heute jede
    # Spalte einer Tabelle nennt: Eine Spalte, die das Plugin spaeter anlegt, ist dann
    # nicht von selbst lesbar.
    #
    # Fehlt eine Tabelle oder eine Spalte im Schema, geht fuer diese Tabelle kein Recht
    # hinaus (MariaDB wiese den Satz ab, und alles danach bliebe ungetan); sie steht dann
    # in Fehlt, und die Pruefung am Ende meldet sie. Bei den eigenen Tabellen gilt das nur
    # fuer Rechte ohne CREATE (gemessen, siehe oben): Die Seite bekommt ihre Rechte vor dem
    # Anlegen, der Manager erst danach.
    #
    # Eigenrechte (aus Eigene-Rechte) sind die Rechte DIESES Kontos auf die eigenen Tabellen,
    # je Tabelle einzeln - nie ein Recht auf das ganze Schema.
    #
    # Fremde (aus Fremde-Hosts) sind Rechner frueherer Konten des Benutzers. Sie werden
    # ZUERST entfernt - REVOKE und GRANT unten erreichen sie nicht, und sie behielten sonst
    # Kennwort und alte Rechte. Ein Rechner, aus dem Konto-Text kein sicheres Konto bilden
    # kann (etwa '%'), bekommt keinen Satz, sondern steht in Unbildbar.
    param(
        [Parameter(Mandatory = $true)][string]$Benutzer,
        [Parameter(Mandatory = $true)]$Leseliste,
        [Parameter(Mandatory = $true)][object[]]$Konten,
        [Parameter(Mandatory = $true)][string[]]$EigeneSchemata,
        [Parameter(Mandatory = $true)]$Eigenrechte,
        [Parameter(Mandatory = $true)][string]$Kennwort,
        [Parameter(Mandatory = $true)]$Vorhanden,
        [string[]]$Fremde = @()
    )
    if (-not (Test-KennwortForm $Kennwort)) { throw "Das Kennwort hat nicht die erwartete Form." }
    foreach ($t in $Eigenrechte.Keys) {
        if (-not (Test-Name $t) -or -not (Test-Rechte -Rechte @($Eigenrechte[$t]))) {
            throw "Keine erlaubten Rechte fuer '$t'"
        }
    }
    $bt = [string][char]96
    $saetze = New-Object 'System.Collections.Generic.List[string]'
    $fehlt = New-Object 'System.Collections.Generic.List[string]'
    $unbildbar = New-Object 'System.Collections.Generic.List[string]'
    $gemeldet = New-Object 'System.Collections.Generic.HashSet[string]' ([StringComparer]::Ordinal)

    foreach ($h in @($Fremde)) {
        if ($null -eq $h) { continue }
        try {
            $alt = Konto-Text -Benutzer $Benutzer -Rechner $h
        } catch {
            $unbildbar.Add($h)
            continue
        }
        $saetze.Add("DROP USER IF EXISTS $alt;")
    }
    foreach ($e in $EigeneSchemata) {
        if (-not (Test-Name $e)) { throw "Kein Schemaname: '$e'" }
        $saetze.Add(('CREATE DATABASE IF NOT EXISTS `{0}` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;' -f $e))
    }
    foreach ($konto in $Konten) {
        $wer = Konto-Text -Benutzer $Benutzer -Rechner $konto.Rechner
        $saetze.Add("CREATE USER IF NOT EXISTS $wer IDENTIFIED BY '$Kennwort';")
        $saetze.Add("ALTER USER $wer IDENTIFIED BY '$Kennwort';")
        $saetze.Add("REVOKE ALL PRIVILEGES, GRANT OPTION FROM $wer;")
        foreach ($e in @($konto.EigeneSchemata)) {
            if (-not (Test-Name $e)) { throw "Kein Schemaname: '$e'" }
            foreach ($t in $Eigenrechte.Keys) {
                $rechte = @($Eigenrechte[$t])
                if ($rechte -cnotcontains "CREATE" -and -not $Vorhanden.Contains("$e.$t")) {
                    $text = "Tabelle $e.$t fehlt"
                    if ($gemeldet.Add($text)) { $fehlt.Add($text) }
                    continue
                }
                $saetze.Add(('GRANT {0} ON `{1}`.`{2}` TO {3};' -f ($rechte -join ", "), $e, $t, $wer))
            }
        }
        foreach ($s in @($konto.Spielschemata)) {
            if (-not (Test-Name $s)) { throw "Kein Schemaname: '$s'" }
            foreach ($t in $Leseliste.Keys) {
                $spalten = @($Leseliste[$t])
                if (-not $Vorhanden.Contains("$s.$t")) {
                    $text = "Tabelle $s.$t fehlt"
                    if ($gemeldet.Add($text)) { $fehlt.Add($text) }
                    continue
                }
                $ohne = @($spalten | Where-Object { -not $Vorhanden.Contains("$s.$t.$_") })
                if ($ohne.Count -gt 0) {
                    $text = "In $s.$t fehlen die Spalten " + ($ohne -join ", ")
                    if ($gemeldet.Add($text)) { $fehlt.Add($text) }
                    continue
                }
                $liste = (@($spalten) | ForEach-Object { $bt + $_ + $bt }) -join ", "
                $saetze.Add(('GRANT SELECT ({0}) ON `{1}`.`{2}` TO {3};' -f $liste, $s, $t, $wer))
            }
        }
    }
    $saetze.Add("FLUSH PRIVILEGES;")
    return [pscustomobject]@{
        Saetze    = @($saetze.ToArray())
        Fehlt     = @($fehlt.ToArray())
        Unbildbar = @($unbildbar.ToArray())
    }
}

function Fehlt-ImSpielschema {
    # Die Frage des Nachzugs (datenbank_einrichten.ps1 -NurPruefen): Fehlen im Spielschema
    # noch Tabellen oder Spalten der Leseliste? Die legt das Plugin bei seinem naechsten Start
    # an - darauf lohnt das Warten. Eigene Tabellen zaehlen hier nicht: Sie entstehen erst in
    # der ganzen Einrichtung (tabellen_anlegen), ein Warten auf sie kaeme nie an.
    # Dieselbe Regel wie beim Einrichten: Baue-Einrichtung, mit einem Konto ohne eigene
    # Schemata. Das Kennwort ist ein Wegwerfwert; die Saetze gehen nirgends hin.
    param(
        [Parameter(Mandatory = $true)]$Leseliste,
        [Parameter(Mandatory = $true)][string[]]$Spielschemata,
        [Parameter(Mandatory = $true)][string[]]$EigeneSchemata,
        [Parameter(Mandatory = $true)]$Vorhanden
    )
    $konto = [pscustomobject]@{
        Rechner        = "localhost"
        Spielschemata  = @($Spielschemata)
        EigeneSchemata = @()
    }
    $plan = Baue-Einrichtung -Benutzer "spielerseite" -Leseliste $Leseliste -Konten @($konto) `
        -EigeneSchemata $EigeneSchemata -Eigenrechte @{} -Kennwort (Neues-Kennwort) -Vorhanden $Vorhanden
    return @($plan.Fehlt)
}

function Baue-Anmeldeprobe {
    # Als das Konto selbst: wer bin ich, und laesst sich jede Tabelle der Leseliste und jede
    # eigene Tabelle, auf die es SELECT hat, mit genau ihren Spalten lesen? LIMIT 0 - es
    # kommen keine Daten, nur die Rechte zaehlen. Eine Tabelle, die es (noch) nicht gibt,
    # wird uebersprungen; die Pruefung von SHOW GRANTS meldet sie.
    param(
        [Parameter(Mandatory = $true)]$Leseliste,
        [Parameter(Mandatory = $true)][AllowEmptyCollection()][string[]]$Spielschemata,
        [Parameter(Mandatory = $true)]$Vorhanden,
        $Tabellenliste = $null,
        $Eigenrechte = $null,
        [string[]]$EigeneSchemata = @()
    )
    $bt = [string][char]96
    "SELECT CURRENT_USER();"
    if ($null -ne $Eigenrechte) {
        foreach ($e in @($EigeneSchemata)) {
            if (-not (Test-Name $e)) { throw "Kein Schemaname: '$e'" }
            foreach ($t in $Eigenrechte.Keys) {
                if (@($Eigenrechte[$t]) -cnotcontains "SELECT") { continue }
                if (-not $Vorhanden.Contains("$e.$t")) { continue }
                $liste = (@($Tabellenliste[$t].Spalten) | ForEach-Object { $bt + $_ + $bt }) -join ", "
                ('SELECT {0} FROM `{1}`.`{2}` LIMIT 0;' -f $liste, $e, $t)
            }
        }
    }
    foreach ($s in $Spielschemata) {
        if (-not (Test-Name $s)) { throw "Kein Schemaname: '$s'" }
        foreach ($t in $Leseliste.Keys) {
            $spalten = @($Leseliste[$t])
            if (-not $Vorhanden.Contains("$s.$t")) { continue }
            if (@($spalten | Where-Object { -not $Vorhanden.Contains("$s.$t.$_") }).Count -gt 0) { continue }
            $liste = (@($spalten) | ForEach-Object { $bt + $_ + $bt }) -join ", "
            ('SELECT {0} FROM `{1}`.`{2}` LIMIT 0;' -f $liste, $s, $t)
        }
    }
}

function Erwartete-Rechte {
    # Was SHOW GRANTS fuer ein Konto zeigen MUSS - in der Form von Normalisiere-Grant.
    # Gerechnet aus der Leseliste, nicht aus den Saetzen von Baue-Einrichtung: Sonst
    # pruefte die Pruefung nur sich selbst.
    param(
        [Parameter(Mandatory = $true)]$Leseliste,
        [Parameter(Mandatory = $true)]$Konto,
        [Parameter(Mandatory = $true)]$Eigenrechte
    )
    "USAGE ON *.*"
    foreach ($e in @($Konto.EigeneSchemata)) {
        foreach ($t in $Eigenrechte.Keys) {
            (@(Sortiere-Namen -Namen @($Eigenrechte[$t])) -join ", ") + " ON " + $e + "." + $t
        }
    }
    foreach ($s in @($Konto.Spielschemata)) {
        foreach ($t in $Leseliste.Keys) {
            $spalten = @(Sortiere-Namen -Namen @($Leseliste[$t]))
            "SELECT (" + ($spalten -join ", ") + ") ON " + $s + "." + $t
        }
    }
}

function Normalisiere-Grant {
    # Eine Zeile von SHOW GRANTS (oder ein eigener GRANT-Satz) in eine vergleichbare Form:
    #   GRANT SELECT (`b`, `a`) ON `s`.`t` TO `u`@`h` ...  ->  SELECT (a, b) ON s.t
    #   GRANT SELECT, INSERT, CREATE ON `s`.`t` TO ...     ->  CREATE, INSERT, SELECT ON s.t
    # Ohne Anfuehrungen, Spalten ordinal sortiert, alles ab " TO " weg - dort steht bei
    # USAGE der Kennwort-Hash, und der erscheint so nie in einer Ausgabe. Ein
    # doppelter Backstrich (Ausgabe ohne --raw) gilt wie ein einfacher. WITH GRANT OPTION
    # bleibt sichtbar. $null heisst: keine lesbare GRANT-Zeile.
    param([string]$Zeile)
    if ([string]::IsNullOrWhiteSpace($Zeile)) { return $null }
    $z = $Zeile.Trim()
    if ($z.EndsWith(";")) { $z = $z.Substring(0, $z.Length - 1).TrimEnd() }
    $mitOption = $z -match '\sWITH\s+GRANT\s+OPTION$'
    $z = $z.Replace([string][char]96, "").Replace("'", "").Replace('\\', '\')
    if ($z -notmatch '^GRANT\s+(.+?)\s+ON\s+(\S+)\s+TO\s') { return $null }
    $rechte = ($Matches[1].Trim() -replace '\s+', ' ')
    $ziel = $Matches[2]
    if ($rechte -match '^SELECT\s*\(([^()]*)\)$') {
        $roh = @($Matches[1].Split(",") | ForEach-Object { $_.Trim() } | Where-Object { $_ -ne "" })
        $rechte = "SELECT (" + (@(Sortiere-Namen -Namen $roh) -join ", ") + ")"
    } elseif ($rechte -notmatch '[()]') {
        # Mehrere Rechte ohne Spalten: in fester Folge, unabhaengig von der Folge der Ausgabe.
        $roh = @($rechte.Split(",") | ForEach-Object { $_.Trim() } | Where-Object { $_ -ne "" })
        $rechte = @(Sortiere-Namen -Namen $roh) -join ", "
    }
    $ergebnis = $rechte + " ON " + $ziel
    if ($mitOption) { $ergebnis += " WITH GRANT OPTION" }
    return $ergebnis
}

function Vergleiche-Rechte {
    # Abweichungen zwischen den erwarteten Rechten und den Zeilen von SHOW GRANTS, in
    # beiden Richtungen: "fehlt: ..." und "zu viel: ...". Keine Abweichung, keine Zeile.
    # Eine unlesbare Zeile wird nur mit ihrer Nummer genannt, nie im Wortlaut.
    param(
        [string[]]$Erwartet,
        [string[]]$Zeilen
    )
    $abweichungen = New-Object 'System.Collections.Generic.List[string]'
    $gefunden = New-Object 'System.Collections.Generic.List[string]'
    $nummer = 0
    foreach ($zeile in @($Zeilen)) {
        $nummer++
        if ([string]::IsNullOrWhiteSpace($zeile)) { continue }
        $n = Normalisiere-Grant -Zeile $zeile
        if ($null -eq $n) {
            $abweichungen.Add("unlesbare Zeile $nummer in SHOW GRANTS")
            continue
        }
        $gefunden.Add($n)
    }
    $erwartetMenge = New-Object 'System.Collections.Generic.HashSet[string]' ([StringComparer]::Ordinal)
    foreach ($e in @($Erwartet)) { [void]$erwartetMenge.Add($e) }
    $gefundenMenge = New-Object 'System.Collections.Generic.HashSet[string]' ([StringComparer]::Ordinal)
    foreach ($g in $gefunden) { [void]$gefundenMenge.Add($g) }
    foreach ($e in @($Erwartet)) {
        if (-not $gefundenMenge.Contains($e)) { $abweichungen.Add("fehlt: $e") }
    }
    foreach ($g in $gefunden) {
        if (-not $erwartetMenge.Contains($g)) { $abweichungen.Add("zu viel: $g") }
    }
    return $abweichungen.ToArray()
}
