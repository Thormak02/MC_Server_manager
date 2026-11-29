# Bausteine fuer datenbank_einrichten.ps1 - NUR Funktionen, keine Wirkung beim Laden.
#
# Warum eine eigene Datei: Die Probe spielerseite/tests/test_betrieb.py laedt sie in eine
# PowerShell und ruft die Funktionen mit Probewerten auf. So prueft sie ohne Datenbank,
# welche Saetze das Skript an MariaDB schickt, und dass die Pruefung der Rechte in BEIDE
# Richtungen anschlaegt. Damit das Laden nie etwas tut, steht auf der Ebene der Datei
# nichts ausser Funktionen; die Probe haelt auch das fest.
#
# Die Leseliste kommt immer als Parameter herein (aus spielerseite/lesrechte.json); hier
# steht kein einziger Tabellenname.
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

function Lies-Leseliste {
    # Die Leseliste der Seite - dieselbe Datei, die spielerseite/lesrechte.py liest, und
    # mit denselben Regeln geprueft. Rueckgabe: geordnet, Tabelle -> Spalten (string[]).
    param([Parameter(Mandatory = $true)][string]$Datei)
    $roh = (Get-Content -LiteralPath $Datei -Raw -Encoding UTF8) | ConvertFrom-Json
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
    $zeilen.Add("# Zugangsdaten der Spielerseite (Datenbankbenutzer $Benutzer).")
    $zeilen.Add("# Erzeugt von spielerseite/skripte/datenbank_einrichten.ps1.")
    $zeilen.Add("#")
    $zeilen.Add("# Liegt unter data/ und damit nicht im Repository. Wer diese Datei hat, kann alles")
    $zeilen.Add("# lesen, was die Seite liest, und das eigene Schema der Seite aendern.")
    $zeilen.Add("url=jdbc:mariadb://127.0.0.1:3306/$betrieb")
    $zeilen.Add("url.test=jdbc:mariadb://127.0.0.1:3306/$probe")
    if ($Rechner -cmatch '^[A-Za-z0-9-]{1,63}\z') {
        $zeilen.Add("url.test.netz=jdbc:mariadb://${Rechner}:3306/$probe")
    }
    $zeilen.Add("benutzer=$Benutzer")
    $zeilen.Add("passwort=$Kennwort")
    return (($zeilen.ToArray() -join "`n") + "`n")
}

function Schemamuster {
    # Ein Schemaname fuer ein Recht auf SCHEMA-Ebene (GRANT ... ON name.*). Dort ist _ ein
    # Platzhalter fuer ein beliebiges Zeichen; ohne den Backstrich gaebe spielerseite_test
    # auch Rechte auf ein Schema "spielerseiteXtest". Bei Rechten auf eine TABELLE oder
    # Spalte (GRANT ... ON schema.tabelle) ist der Name dagegen woertlich gemeint - dort
    # darf kein Backstrich stehen, sonst gaelte das Recht einem Schema, das es nicht gibt.
    param([Parameter(Mandatory = $true)][string]$Schema)
    if (-not (Test-Name $Schema)) { throw "Kein Schemaname: '$Schema'" }
    return $Schema.Replace('_', '\_')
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
    param(
        [Parameter(Mandatory = $true)][string[]]$Spielschemata,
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
    # Welche Tabellen und Spalten es in den Spielschemata gibt (als root gelesen).
    param([Parameter(Mandatory = $true)][string[]]$Spielschemata)
    foreach ($s in $Spielschemata) {
        if (-not (Test-Name $s)) { throw "Kein Schemaname: '$s'" }
    }
    $liste = (@($Spielschemata) | ForEach-Object { "'" + $_ + "'" }) -join ", "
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
    # in Fehlt, und die Pruefung am Ende meldet sie.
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
        [Parameter(Mandatory = $true)][string]$Kennwort,
        [Parameter(Mandatory = $true)]$Vorhanden,
        [string[]]$Fremde = @()
    )
    if (-not (Test-KennwortForm $Kennwort)) { throw "Das Kennwort hat nicht die erwartete Form." }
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
            $saetze.Add(('GRANT ALL PRIVILEGES ON `{0}`.* TO {1};' -f (Schemamuster $e), $wer))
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

function Baue-Anmeldeprobe {
    # Als spielerseite selbst: wer bin ich, und laesst sich jede Tabelle der Leseliste mit
    # genau ihren Spalten lesen? LIMIT 0 - es kommen keine Daten, nur die Rechte zaehlen.
    param(
        [Parameter(Mandatory = $true)]$Leseliste,
        [Parameter(Mandatory = $true)][string[]]$Spielschemata,
        [Parameter(Mandatory = $true)]$Vorhanden
    )
    $bt = [string][char]96
    "SELECT CURRENT_USER();"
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
        [Parameter(Mandatory = $true)]$Konto
    )
    "USAGE ON *.*"
    foreach ($e in @($Konto.EigeneSchemata)) {
        "ALL PRIVILEGES ON " + (Schemamuster $e) + ".*"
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
