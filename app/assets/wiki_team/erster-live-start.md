titel: Erster Live-Start (Eroeffnungstag)
kategorie: Betrieb
---
Seit Merge 41 laeuft der Live-Start **bei jedem Update automatisch** (Entscheid 12.12.2026). Von Hand bleibt nur die optionale Whitelist-Phase. Jeder Schritt scheitert fuer sich: Der Server startet dann mit dem bisherigen Stand, und der naechste Start versucht es wieder. **Der Manager loescht dabei nichts** - was er ersetzt oder beiseitelegt, sichert er vorher.

## 0. Startcheck
Manager -> Freimarken -> **Betrieb** -> "Startcheck ausfuehren". Er liest je Freimarken-Server Spielschema, Spielerseite, Welten, Operatoren, Whitelist, log-ips und Anti-Xray - und je Automatik eine Zeile "Automatik: ..." mit ihrem Stand. Die Protokolle stehen im Logordner des Managers: `live-start.log`, `bauseite-einspielen.log`, `spielerseite-bereitstellung.log`.

## 1. Plugin (automatisch)
- Nach jedem Update baut der Manager das Jar, bringt das Schema ohne Spielserver auf den Stand (SchemaLauf) und legt das Jar in jeden **gestoppten** Freimarken-Server. **Laeuft ein Freimarken-Server, entfaellt der SchemaLauf (seit K42):** Der Manager baut nur und legt das Jar in die gestoppten Server; das Schema hebt das Plugin beim naechsten Start selbst (Protokoll: "SchemaLauf aufgeschoben").
- Ein laufender Server bekommt es erst vor seinem naechsten Start - der Manager startet nie von sich aus neu.
- Vor jedem Jar-Wechsel legt er den Rueckweg an (altes Jar + Datenbankabzug); die Sperre aus [[plugin-rueckweg]] gilt weiter.

## 2. Datenbankrechte der Spielerseite (automatisch)
- Nach jedem Update laeuft die Bereitstellung `scripts/spielerseite_bereitstellen.ps1`. Sie ruft `spielerseite/skripte/datenbank_einrichten.ps1` (samt `rechte_bausteine.ps1`) und frischt die Spielerseite auf.
- Fehlen Tabellen noch, fragt der Manager alle 15 Minuten und stellt danach erneut bereit.
- Das geht nur, wenn der Manager als SYSTEM laeuft (geplante Aufgabe `mc-server-manager-startup`). Der Startcheck zeigt das Ergebnis.

## 3. Bauseite (automatisch)
- Vor jedem Start eines Freimarken-Servers vergleicht der Manager die Altfurt-Lieferung unter `data/altfurt/` mit dem letzten gelungenen Lauf. Hat sie sich geaendert, laeuft `altfurt_einspielen.py` gegen den Server.
- Vorher legt er eine Sicherung der `config.yml` an.
- Ein neues Jar allein loest keinen Lauf aus, denn das Skript ersetzt die Welt altfurt. Neue Schluessel eines Jars kommen ueber Schritt 4.
- Die Lieferung kommt ueber den NAS-Eingang (`<NAS-Logordner>\eingang\altfurt` -> `data/eingang/altfurt`). Der Manager uebernimmt sie vor dem Start nur mit gueltiger Fertig-Marke (`fertig.txt` nennt den Abdruck genau des Inhalts) nach `data/altfurt`; die bisherige bleibt als `data/altfurt-vorher` (nur eine Vorfassung). Ohne Marke oder bei halbem Spiegel bleibt die bisherige Lieferung.
- Einmalig nach dem Update `scripts/setup_nas_sync.ps1` als Administrator neu ausfuehren (legt `data/eingang` an, Schreibrecht fuer den Task-Benutzer, neues Loop-Skript).
- Fehlt die Lieferung, steht nur ein Hinweis im Startlauf.
- Das Skript ersetzt die Welt altfurt und setzt Werte der `config.yml` hart. Darum laeuft es nur, solange in Altfurt nichts Spielern gehoert: keine Laden- oder Hausmiete (gezaehlt nur, wenn `laeden.welt` bzw. `hausmiete.welt` auf Altfurt steht; nicht lesbar = zaehlt), keine Kistenshops, Grundstuecke, Parzellen oder Heimatpunkte dort. Antwortet die Datenbank nicht, laeuft es auch nicht. Dann steht im Startlauf eine Meldung, und du entscheidest von Hand.

## 4. Neue und ausgemusterte config-Schluessel (automatisch)
Vor jedem Start ergaenzt der Manager in der laufenden `plugins/Freimarken/config.yml` jeden Schluessel, den die config.yml des Jars kennt und die Datei nicht, samt Kommentar. Das gilt auch fuer Blaetter in vorhandenen Eintraegen wie `welten.<welt>.anzeigename` - aber nur fuer Schluessel, die ein spaeteres Jar NEU bringt (siehe naechster Punkt).
- Eingetragen werden nur Schluessel, die seit dem zuletzt gesehenen Jar neu sind. Der allererste Lauf traegt nichts ein und merkt sich nur die Pfade. Fuer fehlende Schluessel gilt weiter still die Vorgabe des Jars, und spaetere Updates erreichen sie. Was trotzdem kommen soll, steht unter den Einmal-Nachtraegen (unten).
- Ein eingetragener Schluessel ist danach dein Wert: Aendert ein spaeteres Update seine Vorgabe, bleibt dein Wert. Willst du wieder der Vorgabe folgen, loesche den Schluessel.
- Werte des Betreibers bleiben unberuehrt.
- Ein einmal angebotener Schluessel kommt nicht wieder, wenn du ihn loeschst (Merker `manager-schluessel.txt`).
- Ausgenommen sind die Bauseite (was der Installer setzt) und ganze neue Eintraege einer Sammlung (z. B. eine neue Welt oder ein neuer Lotteriegewinn) - wie beim Abgleich "Vorgabe geaendert" des Plugins.
- Ausgemusterte Schluessel (Liste `app/assets/ausgemustert.yml`, z. B. der Goldmark-Gewinn der Lotterie) entfernt er.
- Vorher legt er eine Sicherung `config.yml.vor-schluessel-<Zeit>` an.
- **Einmal-Nachtraege (seit Merge 41):** Was unter `einmalig-nachtragen` in `app/assets/ausgemustert.yml` steht, traegt der Manager vor dem Start **genau einmal je Server** ein - auch beim ersten Lauf und in vorhandenen Eintraegen. Mit `aus-vorgabe: true` kommt der Wert aus der config.yml des Jars, ein `*` steht fuer genau einen Namen (seit K42): `welten.*.anzeigename` (je Welt, sonst heisst sie in Saetzen wie ihr Schluessel; eine gestrichene Welt bleibt still weg), `bundesmarkt.ankauf-hoechstens-lohn-prozent` und `bundesmarkt.herkunft` (die ganze Tafel). Ein Wert, den du schon gesetzt hast, bleibt. Dazu die Rundgang-Pflicht des Siedlers `raenge.leiter.siedler.bedingungen.rundgang: 1` (Entscheid 12.12.2026), und zwar erst, wenn `rundgang.stationen` gefuellt ist (kommt mit der Bauseite, Schritt 3). Bis dahin steht bei jedem Start die Meldung "noch NICHT nachgetragen". Steht die Zeile schon da (auch mit 0), bleibt sie. Fehlt der Siedler oder ist `bedingungen` kein Block (etwa `{}`), kommt einmal eine Meldung, und du traegst von Hand ein. Sicherung `config.yml.vor-nachtrag-<Zeit>`, Zeile "einmal nachgetragen ..." im `live-start.log`, Vermerk `manager-nachgetragen.txt`: Streichst du die Zeile danach, kommt sie nicht wieder.

## 4b. Codegeheimnis (automatisch, seit 13.12.2026)
- Verknuepfcodes (`/verknuepfen`) und Gutscheincodes stehen in der Datenbank nur als Hash. Seit S48 ist das HMAC-SHA256 mit einem gemeinsamen Geheimnis, das Plugin, Spielerseite und Manager kennen - ein gestohlener Datenbankabzug erlaubt dann kein Durchprobieren kurzer Codes.
- **Die Quelle** ist `data/freimarken/code.geheimnis` (eine Zeile). Der Manager legt sie vor dem ersten Start EINMAL an - aus der Abschrift des Servers, sonst aus `code.geheimnis` in der Zugangsdatei der Spielerseite, sonst neu - und ersetzt sie nie.
- **Vor jedem Start** legt er sie als `plugins/Freimarken/code.geheimnis` in den Server und traegt sie in `data/spielerseite/zugang.properties` ein, wenn sie dort fehlt (die Bereitstellung `datenbank_einrichten.ps1` tut dasselbe). Die Seite merkt es ohne Neustart.
- **Eine abweichende Abschrift** ersetzt er nie. `live-start.log` sagt "WARNUNG Codegeheimnis"; Gutscheine dieses Servers gehen dann in der Form, die sein Plugin kennt. Angleichen nur von Hand und nur, wenn auf diesem Server kein Gutschein mehr offen ist.
- **Uebergang:** Ohne Geheimnis bleibt alles SHA-256 (Warnzeile, kein Abbruch). Alte Codes und Gutscheine bleiben einloesbar - gesucht wird in beiden Formen.
- **Gesperrt:** Dateimanager, Assistent, Vorlagen, Transfer/Duplikat und Sicherungen zeigen oder kopieren die Datei nie. Darum mit `data/` sichern, wie `datenbank.properties`. Geht sie verloren, sind offene Gutscheine nicht mehr einloesbar.

## 5. Team-Wiki (automatisch)
- Beim Start des Managers zieht er jede geaenderte mitgelieferte Seite in der Datenbank nach, wenn das Team sie seit dem letzten Import nicht selbst bearbeitet hat (neue Fassung "nachgezogen").
- Hat das Team sie bearbeitet, bleibt seine Fassung, und die Seite zeigt "Neue Fassung verfuegbar".
- Geloeschte Seiten bleiben geloescht.

## 6. Welten, Karte, Caddy (automatisch)
- **Weltart gewechselt** (Hafenwerder: gewoehnlich -> inseln): Fuer einen Wechsel aus der Liste `weltartwechsel` in `app/assets/ausgemustert.yml` legt der Manager den alten Weltordner vor dem Start beiseite (`weltart-alt-<welt>-<Zeit>` im Serverordner), und die Welt entsteht neu. Das tut er nur, wenn dort nichts vergeben ist (Parzellen, Grundstuecke, Kistenshops, Heimatpunkte). Sonst, oder wenn die Datenbank nicht antwortet, meldet er nur. Ein anderer Wechsel der Art wird nur gemeldet.
- **Raster der Markstadt** (seit 12.12.2026: Parzellen 24 x 32 statt 64 x 64, Weg 7; `welten.markstadt.raster`): Jede Rasterwelt traegt das Raster, mit dem sie entstand, als Datei `freimarken-raster.txt` in ihrem Ordner; ohne diese Datei gilt das alte Raster 64x64x7. Der Manager traegt den Block `raster` einmal in die live `config.yml` ein. Passt er nicht zum Raster der Welt, legt der Manager den Weltordner vor dem Start beiseite (`raster-alt-<welt>-<Zeit>` im Serverordner), und das Plugin erzeugt die Welt mit dem neuen Raster neu - nur, wenn dort nichts vergeben ist (Parzellen, Grundstuecke, Kistenshops, Heimatpunkte). Sonst bleibt die Welt mit ihrem Raster, und das Protokoll klagt bei jedem Start; dann den `raster`-Block zuruecknehmen. Das Plugin selbst aendert das Raster einer erzeugten Welt nie. Zusaetzlich haelt die Welt ihr Raster selbst fest (Weltdaten, Schluessel `freimarken:raster`), und die Datenbank zeigt, ob dort Parzellen vergeben sind. Widersprechen sich Datei, Welt und Datenbank (Datei fehlt, Weltordner nicht gefunden, Welt neu trotz Parzellen), schreibt das Plugin nichts, sperrt `/parzelle` bis zum naechsten Start (Spieler lesen `parzelle.raster-gesperrt`) und nennt im Protokoll eine SEVERE-Zeile mit der Abhilfe (meist: `freimarken-raster.txt` mit dem genannten Raster anlegen und neu starten). Fehlt der Markstadt-Ordner, waehrend Parzellen vergeben sind: den Ordner zurueckholen, BEVOR der Server ein zweites Mal startet - der zweite Start hielte die inzwischen neu entstandene Welt fuer eine alte 64er-Welt und gaebe `/parzelle` wieder frei. Wer `parzelle.nehmen.ausserhalb` in der `sprache.yml` ueberschrieben hat: Der Satz kennt jetzt `{von}`/`{bis}` fuer X und `{vonz}`/`{bisz}` fuer Z; ein alter Satz mit zweimal `{von}` nennt fuer Z die X-Nummern - der Start meldet die fehlenden Namen, dann die Zeile aus `sprache-vorlage.yml` neu uebernehmen. Groessen beim Raster 24 x 32 x 7: eine Parzelle 768 Bloecke (vorher 4.096), vier Felder als Gruppe 55 x 71; Preise, Grundsteuer und Gebuehren zaehlen je Parzelle bzw. Feld und blieben unveraendert (siehe Wirtschaft-Stellschrauben).
- **BlueMap** richtet der Manager vor jedem Start und alle fuenf Minuten ein (Schalter `bluemap_einrichten`, ab Werk an).
- **Freistaedte auf der Karte:** Das Freimarken-Plugin haengt nicht an BlueMap. Es schreibt `plugins/Freimarken/karte/freistaedte.json`; derselbe Takt traegt die Staedte in die Karte der Freistaedtewelt ein (Block `freimarken-stadtkarte` am Ende der `.conf` unter `plugins/BlueMap/maps/`, nicht von Hand aendern) und laedt BlueMap nur bei einer Aenderung neu. Ohne BlueMap laeuft das Spiel unveraendert; nur Stadtschmuck ist dann nicht zu kaufen.
- **Caddyfile** samt `handle_errors` fuer `/karte` uebernimmt die Bereitstellung nur nach gruenem `caddy validate`.

## 7. Datenschutz und Schutz (automatisch, einstellbar)
Unter Freimarken -> Betrieb:
- **log-ips=false** wird vor jedem Start gesetzt.
- **Loeschfrist fuer Logs** (Vorgabe 30 Tage).
- **Anti-Xray** wird ab dem zweiten Start gesetzt. Versteckt wird bis `max-block-height` (Vorgabe 256, Entscheid 12.12.2026), also auch Smaragderz im Gebirge. Ein Wert, den du unter Betrieb schon gespeichert hast, bleibt.
- **Meldungen** bei Absturz, Start und Stopp.
- Op-Rechte: Op ist nur der Betreiber, und das bleibt so. Testdaten gibt es live nicht.

## 8. Optional: Whitelist-Phase (von Hand)
1. `whitelist on` in der Konsole, dann `whitelist add <name>` fuer die ersten Spieler.
2. Nach der Probezeit `whitelist off`. Der Startcheck zeigt den Stand von `white-list`.

## 9. Eroeffnung
Startcheck ein letztes Mal, Sicherung anlegen, Server starten, Startlauf lesen.
