titel: Installer-Ablauf (Plugin und Altfurt einspielen)
kategorie: Betrieb
---
Reihenfolge, wenn eine neue Fassung des Freimarken-Plugins oder von Altfurt kommt.

**Seit Merge 41 laeuft das automatisch** (siehe [[erster-live-start]]): Nach jedem Update baut der Manager das Plugin und legt es in gestoppte Server, ein laufender bekommt es vor seinem naechsten Start. Vor jedem Start spielt er eine geaenderte Altfurt-Lieferung ein, ergaenzt neue config-Schluessel, traegt die Einmal-Nachtraege ein (Rundgang-Pflicht des Siedlers, sobald Stationen stehen) und entfernt ausgemusterte. Die Schritte unten sind nur noch der Rueckfall von Hand, etwa wenn der Startcheck einen Fehler zeigt.

## 1. Vorher
1. Probeserver-Pruefliste abarbeiten: [[probeserver-pruefliste]].
2. Citybuild-Server im Manager **stoppen** und ein **Backup** anlegen (Manager -> Server -> Backups).

## 2. Plugin (von Hand nur als Rueckfall)
1. Die neue `Freimarken-*.jar` in den Ordner `plugins/` des Citybuild-Servers legen (Dateien-Seite im Manager), die alte entfernen - nie zwei Fassungen nebeneinander.
2. Noch **nicht** starten, wenn Altfurt mit eingespielt wird.

## 3. Altfurt einspielen (von Hand nur als Rueckfall)
1. `altfurt_einspielen.py` aus der Altfurt-Lieferung ausfuehren. Es schreibt die Welt nach `dimensions/freimarken/altfurt`, traegt die Altfurt-Teile in die `config.yml` ein (Figuren mit Orten, Fundstuecke, Rennstrecken, Schnitzeljagd, Wegweiser, Tore, Rundgangstexte) und kopiert Zusatzdateien.
2. Spielwerte (Preise, Belohnungen) laesst der Installer stehen - er traegt nur Orte und Bauteile ein.
3. Neue Einstellungen aus neuen Plugin-Teilen traegt seit Merge 41 der Manager vor jedem Start ein (samt Kommentar, Werte des Betreibers bleiben); ausgemusterte entfernt er nach `app/assets/ausgemustert.yml`. Protokoll: `live-start.log`.

## 4. Starten und lesen
1. Server starten.
2. **Den Startlauf Satz fuer Satz lesen**, nicht nur nach SEVERE suchen: Jeder Teil meldet eine Zeile mit seinen Zahlen (z. B. Lohnliste, Bundesmarkt-Sortiment, Figuren). Eine Zeile ohne Zahl oder mit 0 ist ein Befund.
   - Seit Merge 26 stehen im Startlauf nach einem Update auch Zeilen "Vorgabe geaendert: ..."; seit Merge 27 kommen sie **bei jedem Start wieder**, bis du sie von Hand in `config.yml` oder `sprache.yml` nachgezogen oder mit `/freimarken vorgaben ok` bestaetigt hast (`/freimarken vorgaben` zeigt sie nur). Schluessel der Bauseite melden nie. Neben `sprache-vorlage.yml` liegt `config-vorlage.yml` zum Vergleichen, dazu `vorgabe-stand.yml` (nicht von Hand aendern). Seit Merge 28 ersetzt eine unlesbare Ablage oder Vorlage die Zeilen durch EINE Startzeile mit dem Dateinamen und dem Hinweis auf `/freimarken vorgaben ok`; die alte `config-vorlage.yml` bleibt, bis die Ablage steht, und die ok-Antwort nennt erledigte Zeilen und stille Unterschiede. Seit Merge 29 zeigt auch `/freimarken vorgaben` bei kaputter Ablage einen Kopf samt Startzeilen (nicht "keine offene Zeile"), und die ok-Antwort sagt, dass die Ablage vorher nicht stand. Einzelheiten: [[wirtschaft-stellschrauben]].
3. Im Spiel am Markt: `/shop bund einlesen 64` (Bundshop-Schilder).
4. `/freimarken figuren neu`, falls Figuren fehlen oder doppelt stehen.

## Nach Merge 31 bis 33 zu beachten
- **Schema 106:** Tabelle `vorrat_schalter` (Konfetti-Schalter je Spieler), `CREATE TABLE IF NOT EXISTS`, kein Eingriff in vorhandene Daten.
- **Schema 107:** Spalte `stadtfeste.besitzer_hinweis` (TINYINT, Vorgabe 0), `ALTER TABLE ... ADD COLUMN IF NOT EXISTS`; bestehende Feste bekommen 0 (kein Hinweis). Ein aelteres Jar laesst die Spalte stehen und ignoriert sie.
- **Schema 108 (Merge 37):** Tabelle `drossel_zeit` (Ausruf-Abstand und Stadtfest-Drossel je Kasse, damit sie einen Neustart ueberstehen), `CREATE TABLE IF NOT EXISTS`, kein Eingriff in vorhandene Daten. Ein aelteres Jar startet danach nicht mehr gegen diese Datenbank ("Schemastand 108, dieses Jar kennt nur 107").
- **Schema 109 (Merge 39):** Tabelle `buendnis_mitglied` (je Mitgliedsstadt eines Buendnisses eine Zeile), `CREATE TABLE IF NOT EXISTS`, kein Eingriff in vorhandene Daten.
- **Schema 110 (Merge 39):** Tabelle `ehe` (je Partner eine Zeile, dazu Scheidungsvermerke mit `vermerk = 1`), `CREATE TABLE IF NOT EXISTS`, kein Eingriff in vorhandene Daten.
- **Schema 111 (Merge 39):** Tabelle `fertigkeiten` (Erfahrung je Spieler und Beruf), `CREATE TABLE IF NOT EXISTS`, kein Eingriff in vorhandene Daten. Ein aelteres Jar startet danach nicht mehr gegen diese Datenbank ("Schemastand 111, dieses Jar kennt nur 108").
- **Schema 112 (Merge 40):** Tabelle `adresskonten` (Zweitkonten: gesalzener Adress-Hash je Konto und letzter Besuch, nie die Adresse selbst), `CREATE TABLE IF NOT EXISTS`, kein Eingriff in vorhandene Daten.
- **Schema 113 (Merge 40):** Tabelle `drachenflug_frei` (wer die Drachenfluege freigeschaltet hat), `CREATE TABLE IF NOT EXISTS`, kein Eingriff in vorhandene Daten. Ein aelteres Jar startet danach nicht mehr gegen diese Datenbank ("Schemastand 113, dieses Jar kennt nur 111").
- **Schema 114 (Merge 42):** Tabelle `truhenbuch` (Einlagen und Entnahmen in Behaeltern, eine Zeile je Oeffnen und Ware; Loeschfrist wie das Blockbuch), `CREATE TABLE IF NOT EXISTS`, kein Eingriff in vorhandene Daten.
- **Schema 115 (Merge 42):** Tabelle `buendnis_einladung` (offene Buendniseinladungen, damit sie einen Neustart ueberleben und einen abwesenden Stadtbesitzer beim Beitritt erreichen), `CREATE TABLE IF NOT EXISTS`, kein Eingriff in vorhandene Daten.
- **Schema 116 (Merge 42):** Tabelle `fertigkeit_kurve` (EINE Zeile: basis, zuwachs, hoechststufe aus `fertigkeiten.kurve`), vom Plugin beim Start und beim Neuladen geschrieben, `CREATE TABLE IF NOT EXISTS`. Die Spielerseite rechnet daraus die Fertigkeitsstufe; bis `datenbank_einrichten.ps1` das neue Leserecht vergeben hat, zeigt sie nur die Erfahrung. Die frueheren `FMS_FERTIGKEIT_*`-Zeilen in der `.env` der Spielerseite sind wirkungslos und koennen weg. Ein aelteres Jar startet danach nicht mehr gegen diese Datenbank ("Schemastand 116, dieses Jar kennt nur 113").
- **Drachenfluege seit Merge 40:** `drachenfluege.routen` und die Figur `drachenwart` kommen von der Bauseite (config-altfurt.yml). Der Installer uebertraegt den Abschnitt nur, wenn `drachenfluege` in seiner Liste der uebernommenen Abschnitte steht.
- **Weltnamen seit Merge 39:** Die ausgelieferte `config.yml` gibt jeder Welt einen kurzen `anzeigename` (Marktstadt, Altfurt, Freistaedte, Hafenwerder, Wolkenwerder, Hochwald, Kornmark, Nether, Ende, Vogtei, Stollenberg). Der Manager traegt fehlende `anzeigename`-Zeilen nur ein, wenn ein spaeteres Jar sie NEU bringt; sein erster Abgleich traegt nichts ein. Seit Merge 42 traegt der Manager eine fehlende `anzeigename`-Zeile je Welt aber genau einmal aus der Vorgabe des Jars nach (Einmal-Nachtrag `welten.*.anzeigename`, siehe [[erster-live-start]]). Eine schon gesetzte Zeile bleibt, bei vogtei also auch die alte "Vogtei - Farmwelt der Foerderer" - die bei Bedarf von Hand kuerzen. `welten` wird nur beim Start gelesen - Neustart.
- **Startlauf seit Merge 37:** Stehen in der `config.yml` noch `bauten.baustoffe.boden`, `wand` oder `dach`, klagt der Start je Zeile - die Zeilen wirkten nie. Seit Merge 41 entfernt der Manager sie vor dem Start (Liste `app/assets/ausgemustert.yml`).
- **Datenbank ohne Spielserver (SchemaLauf):** Das Plugin-Jar bringt das Schema der Freimarken-Datenbank auch ohne Start des Spielservers auf den Stand - fuer die Einrichtung durch den Manager gedacht. Von Hand: `java -cp <Freimarken-Jar> de.freimarken.daten.SchemaLauf --properties data/freimarken/datenbank.properties` (Java 25, dieselbe `java.exe` wie der Spielserver). Gelesen werden nur `url`, `benutzer` und `passwort`; die Ausgabe ist allein `Schema vorher N, nachher M`. Exit 0: Schema aktuell (auch wenn nichts zu tun war); 1: Fehler, eine Zeile ohne Zugangsdaten; 2: Datei fehlt oder `url`/`benutzer` leer. Ausgefuehrt werden dieselben Schritte wie beim Plugin-Start, und beide nehmen dieselbe Sperre (je Schema): Startet der Spielserver waehrenddessen, wartet einer auf den anderen, hoechstens rund 2 Minuten, danach meldet er einen Fehler statt ohne Sperre zu migrieren.
- **Vorlage-Datei:** `sprache-vorlage.yml` wird nur noch ersetzt, wenn die Ablage `vorgabe-stand.yml` steht. Steht sie nicht, bleibt die alte Vorlage als Saat liegen und das Protokoll sagt es; `/freimarken vorgaben ok` schreibt die Ablage, danach wird beim naechsten Start ersetzt.
- **Spielerseite nach dem Update:** Der Manager frischt die Spielerseite beim ersten Start nach einem Update selbst auf (Schalter `-NurAuffrischen` im Bereitstellungsskript: Seite stoppen, Umgebung auffrischen, starten; Protokoll `spielerseite-auffrischen.log` im Logordner des Managers). Fruehere Fassungen liessen den alten Prozess bis zu 15 Minuten weiterlaufen, dann lieferten neue Wiki-Seiten 404. Von Hand: `scripts/spielerseite_bereitstellen.ps1 -NurAuffrischen`.
- **Karte:** Laeuft kein Spielserver mit BlueMap, zeigt `/karte/` jetzt eine Hinweisseite (503, "Die Karte ist gerade nicht erreichbar") statt einer leeren 502. Eine echte Karte braucht den laufenden Freimarken-Kartenserver im Manager. Das `Caddyfile` wird beim Update nur uebernommen, wenn `caddy validate` gruen ist.

## 5. Danach
- Kurzer Rundgang: Spawn, Tore, ein Ortsmenue (z. B. Kaemmerer im Muenzhaus), `/warp altfurt`.
- Bei Fehlern: Server stoppen, Backup zurueckspielen, alte Jar zurueck.
