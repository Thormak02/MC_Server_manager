titel: Wartungspause (Arbeiten an Altfurt)
kategorie: Betrieb
---
Seit der Eroeffnung gehoert in Altfurt Spielern etwas (Laeden, Haeuser, Grundstuecke, Kistenshops). Die Welt wird darum nicht mehr aus einer neu gerechneten Lieferung ersetzt, sondern in einer **Wartungspause** von Hand bearbeitet. Der Manager startet in einer Wartungspause **nie von selbst** - kein Autostart, kein Wecken, kein Zeitplan, kein /restart.

## Ablauf
1. **Beginnen:** Freimarken -> Server -> Start und Wartung, Kasten "Wartungspause", Vorlauf in Minuten eintragen (Vorgabe aus den Einstellungen), **Wartungspause beginnen** (nur Super-Admin).
2. **Warnung und Stopp:** Laeuft der Server, bekommen die Spieler eine Chatwarnung beim Vorlauf, eine Minute und zehn Sekunden vorher. Dann stoppt der Server regulaer. Bei Vorlauf 0 stoppt er sofort.
3. **Anzeige:** Solange der Server aus ist, sehen Spieler in der Serverliste den Wartungstext (MOTD) und beim Beitreten die Trennmeldung. Beide Texte stehen unten in den Einstellungen.
4. **Export:** Der Manager wartet, bis der Prozess weg und `session.lock` frei ist, und legt dann eine Kopie der Live-Welt nach `backups/wartung/<server>-<zeit>/`. Der NAS-Abgleich bringt den Ordner auf das NAS (gleicher Pfad unter dem Logordner des NAS). Darin liegen:
   - `altfurt/` - die Welt, Byte fuer Byte wie live.
   - `besitz.json` - was in Altfurt Spielern gehoert: nur Art und Koordinaten bzw. Haus- und Ladenkennung, nie Namen. **Diese Stellen nicht ueberbauen.** Steht dort `fehler`, hat die Datenbank nicht geantwortet - dann vor dem Bauen im Spiel nachsehen.
   - `fertig.txt` - kommt als Letztes. Erst wenn sie da ist, ist der Export vollstaendig. Die Zeile `basis:` nennt den Abdruck der Live-Welt; die Ruecklieferung muss genau diese Basis tragen.
5. **Bearbeiten:** Den Export vom NAS holen, **zuerst sichern**, dann eine Kopie bearbeiten. Nur `altfurt/` zaehlt. **Bundschilder:** Ein neues oder versetztes Bundschild roh beschriften wie in der Bauseite - Zeile 1 das Bundwort, Zeile 4 die Minecraft-ID (`light_gray_concrete`, `music_disc_chirp`). Ein Schild, das das Plugin schon umbeschriftet hat (Zeile 4 gekuerzt, etwa `CONCRETE`), laesst sich an neuer Stelle nicht wieder einlesen; an alter Stelle und unveraendert bleibt sein Shop einfach stehen.
6. **Zurueckschicken:** Die bearbeitete Welt als Ruecklieferung nach `eingang\wartung` auf dem NAS: Ordner `altfurt/` und daneben `fertig.txt` mit dem Abdruck der Lieferung in Zeile 1 und `basis: <die Basis aus dem Export>` (das Freigabeskript schreibt die Marke als Letztes). Der NAS-Abgleich spiegelt sie nach `data/eingang/wartung`.
7. **Starten von Hand:** Steht im Kasten bei Ruecklieferung "bereit", startet der Betreiber den Server in der Uebersicht (oder unter Server Details). Erst dieser Start spielt die Ruecklieferung ein: Die alte Welt kommt nach `<server>/altfurt-vor-wartung-<zeit>`, die neue an ihren Platz (ohne `session.lock`), dann endet die Wartungspause und der normale Start laeuft weiter.

**Erst starten, wenn die Ruecklieferung "bereit" ist.** Liegt beim Start keine Ruecklieferung im Eingang, endet die Wartungspause ohne Aenderung - eine spaeter gelieferte Arbeit passt dann nicht mehr.

## Was die Meldungen bedeuten
- **Wartungspause - Start nur von Hand im Manager.** Ein automatischer Start (Autostart, Sleep-Proxy, Lobby, Zeitplan, /restart, Wiederanlauf nach einer Sicherung, KI-Agent) wurde abgewiesen. So gewollt.
- **wird noch vorbereitet (Warnung, Stopp, Export) - erst danach starten.** Der Export laeuft noch. Warten, bis der Kasten "Export liegt bereit" zeigt.
- **Die Ruecklieferung kommt noch an - gleich noch einmal starten.** Die Fertig-Marke ist da, aber der Inhalt passt noch nicht dazu (der NAS-Abgleich kopiert Datei fuer Datei), oder es liegen Dateien ohne Marke. Nicht gestartet, nichts geaendert. In ein, zwei Minuten noch einmal starten.
- **Die Ruecklieferung passt nicht: Ihre Basis ... ist nicht der Export dieser Wartungspause.** Die Lieferung wurde aus einem anderen Export gebaut. Nicht eingespielt, nicht gestartet. Abhilfe: aus dem aktuellen Export neu bauen - oder "beenden ohne Ruecklieferung".
- **Die Live-Welt Altfurt hat sich seit dem Export veraendert.** Jemand hat die Welt im Serverordner angefasst. Die Ruecklieferung wuerde das ueberschreiben, darum nicht eingespielt und nicht gestartet. Abhilfe: "beenden ohne Ruecklieferung", neu beginnen, die Arbeit auf dem neuen Export wiederholen.
- **schon eingespielt / verworfen.** Die Lieferung im Eingang ist alt. Sie wird nie ein zweites Mal eingespielt; ein Start beendet die Wartungspause ohne Aenderung.
- **Wartungspause beendet: Ruecklieferung eingespielt.** Alles gut - die alte Welt liegt im Serverordner unter `altfurt-vor-wartung-<zeit>`. Neue oder geaenderte Bundschilder der bearbeiteten Welt liest das Plugin im selben Start selbst ein (Zeile "Bundschilder eingelesen", seit R59).
- **Bauseite: ... seit einer Ruecklieferung aus der Wartungspause.** Seit der ersten Ruecklieferung (`plugins/Freimarken/welt-rueckgabe.txt`) spielt der Manager keine neu gerechnete Altfurt-Lieferung mehr automatisch ein - auch nicht im selben Start. So gewollt (Entscheid 22.12.). Nur vor der Eroeffnung, nach einem Probelauf: `welt-rueckgabe.txt` und `bauseite-stand.txt` in `plugins/Freimarken/` loeschen, dann spielt der naechste Start die Lieferung wieder ein.
- **Export gescheitert / Der Server ging nicht aus.** Steht im Kasten unter Fehler. Abhilfe: "beenden ohne Ruecklieferung", Ursache pruefen, neu beginnen.

## Abbrechen
- **Wartungspause beenden ohne Ruecklieferung** (Kasten, nur Super-Admin): Die Wartungspause endet sofort, eine im Eingang liegende Ruecklieferung gilt als **verworfen** und wird nie eingespielt. Laeuft noch die Warnung, faellt der Stopp aus (die Spieler hoeren "Die angekuendigte Wartungspause entfaellt"). Ist der Server schon aus, **bleibt er aus** - starten von Hand.
- Ein Neustart des Managers beendet nichts: Die Anzeige geht wieder an; war der Export noch nicht fertig, laeuft er weiter (ohne neue Warnung).
- Alles steht in der Server-Konsole und in `data/logs/live-start.log` (Zeilen "Wartungspause:").
