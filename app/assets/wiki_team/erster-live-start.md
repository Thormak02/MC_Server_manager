titel: Erster Live-Start (Eroeffnungstag)
kategorie: Betrieb
---
Wiederholbarer Ablauf fuer den ersten Start des Citybuild-Servers mit echten Spielern. Jeder Schritt laesst sich ein zweites Mal ausfuehren, ohne etwas kaputt zu machen. **Der Manager loescht dabei nichts selbst** - er nennt nur, was fehlt.

## 0. Startcheck
Manager -> Freimarken -> **Betrieb** -> "Startcheck ausfuehren". Er liest je Freimarken-Server:
- **Spielschema:** Schemastand und ob alle Tabellen da sind, die die Spielerseite liest. Fehlen welche, ist das Plugin noch nicht gelaufen (Schritt 1).
- **Spielerseite:** ob der Manager ihre Datenbank erreicht (Schritt 2).
- **Welten:** jede Welt ohne `anzeigename` (Schritt 4).
- **Operatoren:** wer in `ops.json` steht und ob er aus der Op-Liste des Managers kommt (Schritt 6).
- **Whitelist, log-ips, Anti-Xray:** der aktuelle Stand.

Den Startcheck nach jedem Schritt wiederholen, bis nur noch "in Ordnung" und Hinweise stehen.

## 1. Plugin
1. Citybuild-Server **stoppen**, Sicherung anlegen (Manager -> Server -> Backups, Umfang "voll" - sie enthaelt die Plugin-Datenbank und die Datenbank der Spielerseite).
2. Neues Plugin einspielen, wie in [[installer-ablauf]] beschrieben. Vor dem Wechsel legt der Manager selbst einen Rueckweg an (altes Jar + Datenbankabzug), siehe [[plugin-rueckweg]].
3. Server einmal starten und den Startlauf lesen. Danach steht das Schema auf dem Stand des Jars.

## 2. Datenbankrechte der Spielerseite
1. In einer Admin-PowerShell im Repo-Ordner: `powershell -NoProfile -ExecutionPolicy Bypass -File spielerseite\skripte\datenbank_einrichten.ps1`
2. Das Skript endet mit Code 0, wenn alle Rechte stimmen. Code 1 nennt jede Abweichung - meist fehlen Tabellen, weil Schritt 1 noch nicht gelaufen ist.
3. **Erst danach** die Spielerseite (neu) starten: `scripts/spielerseite_bereitstellen.ps1 -NurAuffrischen`.

## 3. Bauseite einspielen
Altfurt-Lieferung mit `altfurt_einspielen.py` einspielen ([[installer-ablauf]], Abschnitt 3). Server danach starten und die Figurenzeilen im Startlauf lesen.

## 4. Anzeigenamen der Welten
Neue Welten-Schluessel kommen bei einer laufenden `config.yml` nicht von selbst dazu. Fuer jede Welt, die der Startcheck nennt, in `plugins/Freimarken/config.yml` des Servers `welten.<welt>.anzeigename` eintragen (Vorschlag steht in `config-vorlage.yml` daneben), dann `/freimarken neuladen` oder Neustart.

## 5. Testdaten und Testguthaben bereinigen
Die Spieltests liefen mit echten Buchungen. Von Hand und mit Blockbuch-Nachweis:
- Testkonten: Guthaben auf den Startwert zuruecksetzen oder Konto entfernen (Manager -> Freimarken -> Server -> Konten, Korrektur nur Super-Admin).
- Probeparzellen, Probelaeden, Probe-Freistaedte zurueckgeben.
- Probebestellungen im Shop stornieren (Bestellungen), nicht loeschen - sie sind aufbewahrungspflichtig.
Nichts davon tut der Manager automatisch.

## 6. Op-Rechte abbauen
1. **Zuerst** in der Op-Liste des Managers (Einstellungen -> globale Zugriffslisten, Liste "ops") jeden entfernen, der kein Op mehr sein soll. Wer dort steht, bekommt sein Op nach einem `deop` innerhalb einer Minute zurueck.
2. Dann im Spiel oder in der Konsole `deop <name>`.
3. Team-Rechte laufen ueber die Rollen des Plugins ([[team-befehle-und-rechte]]), nicht ueber Op.
4. Der fest verdrahtete Betreiber-Op bleibt (er laesst sich nicht entfernen).

## 7. Datenschutz und Schutz
Unter Freimarken -> Betrieb (Vorgaben, einstellbar):
- **log-ips=false** wird vor jedem Start gesetzt.
- **Loeschfrist fuer Logs** (Vorgabe 30 Tage): Session-Logs des Managers und gedrehte Serverlogs werden danach geloescht; die NAS-Kopie folgt ueber den Spiegel-Task.
- **Anti-Xray** wird ab dem zweiten Start gesetzt (Paper legt `config/paper-world-defaults.yml` beim ersten an). Die versteckten Erze kommen aus der Lohntafel.
  - Die Ersatzbloecke enthalten Netherrack, Basalt, Schwarzstein und Endstein. Ohne sie bliebe im Nether jedes Erz (auch Antiker Schutt) per X-Ray an seiner Stelle sichtbar.
  - Versteckt wird nur bis `max-block-height` (Vorgabe 64). Smaragderz im Gebirge liegt meist darueber und bleibt sichtbar; hoeher stellen kostet TPS.
- **Meldungen** bei Absturz (Vorgabe an), Start und Stopp (Vorgabe aus) gehen ueber den Meldeweg im Shop.

## 8. Optional: Whitelist-Phase
1. `whitelist on` in der Konsole, dann `whitelist add <name>` fuer die ersten Spieler.
2. Nach der Probezeit `whitelist off`. Der Startcheck zeigt den Stand von `white-list`.

## 9. Eroeffnung
Startcheck ein letztes Mal, Sicherung anlegen, Server starten, Startlauf lesen.
