titel: Rueckweg nach fehlgeschlagenem Plugin-Update
kategorie: Betrieb
---
Ein neues Freimarken-Jar hebt beim ersten Start das Datenbankschema. Ein **aelteres Jar startet danach nicht mehr** gegen diese Datenbank ("Schemastand N, dieses Jar kennt nur M"). Der Rueckweg braucht darum beides: das alte Jar **und** den Datenbankstand von vorher.

## Was der Manager selbst anlegt
Bevor ein neues Jar zum ersten Mal eingesetzt wird (SchemaLauf, Ablegen in `plugins/` beim Start oder beim Einrichten), legt der Manager im Sicherungsspeicher einen Ordner `freimarken-rueckweg/<Zeit>-<Abdruck>` an:
- `freimarken-datenbank.sql` - Abzug der Plugin-Datenbank **vor** dem Wechsel (ein Abzug je neuem Jar; die Datenbank teilen sich alle Freimarken-Server),
- `Freimarken-vorher-<server>.jar.alt` - das bisherige Jar je Server (absichtlich nicht `.jar` und nicht in `plugins/`, sonst laedt Paper es mit).

Behalten werden die letzten Staende (Vorgabe 3, Freimarken -> Server -> Start und Wartung). Scheitert der Abzug, laeuft der Wechsel trotzdem, und die Konsole sagt laut "ACHTUNG: KEIN Datenbankabzug". Im Ordner steht dann `ABZUG-FEHLT.txt`, und der Manager zieht dort spaeter keinen Abzug mehr nach: Er truege schon das gehobene Schema.

Kommt dasselbe neue Jar nach einem Rueckweg noch einmal, legt der Manager einen **neuen** Ordner mit frischem Abzug an. Der alte Abzug ist dann zu alt, und die Spielzeit dazwischen fehlte sonst.

## Rueckweg Schritt fuer Schritt
1. Server **stoppen**.
2. Im Serverordner `plugins/Freimarken/plugin-sperre.txt` anlegen (Inhalt egal). Solange sie da ist, legt der Manager kein neues Jar hinein - sonst baute der naechste Start das neue sofort wieder ein.
   - Die Sperre eines Servers haelt **jeden** Plugin-Wechsel auf, auch auf den anderen Freimarken-Servern und auch den SchemaLauf des Managers (nach Updates und im 15-Minuten-Nachzug der Spielerseite). Die Datenbank gehoert allen gemeinsam; ein SchemaLauf hoebe sie sonst wieder auf den neuen Stand, und das alte Jar startete nicht mehr.
3. `Freimarken-vorher-<server>.jar.alt` aus dem Rueckweg-Ordner nach `plugins/Freimarken.jar` kopieren (ersetzen).
4. Den Abzug einspielen - **als root**, das Kennwort wird abgefragt:
   `mariadb -u root -p freimarken < "<Rueckweg-Ordner>\freimarken-datenbank.sql"`
   Der Abzug traegt `DROP TABLE` fuer jede Tabelle und bringt `schema_stand` mit zurueck.
5. Server starten, Startlauf lesen.
6. **Alles, was Spieler seit dem Wechsel gebucht haben, ist damit weg.** Den Zeitraum ansagen; Ersatz nur von Hand mit Blockbuch-Nachweis.
7. Sobald das Update repariert ist: `plugin-sperre.txt` loeschen; der naechste Start legt das neue Jar wieder ein (und der Manager legt vorher wieder einen Rueckweg an).

## Erproben (ohne Betrieb)
Der Rueckweg laesst sich gefahrlos gegen das Testschema ueben: `freimarken-datenbank.sql` mit `mariadb -u root -p freimarken_test < ...` einspielen und mit dem alten Jar auf einem Probeserver starten, dessen `datenbank.properties` auf `freimarken_test` zeigt ([[probeserver-pruefliste]]). Der Abzug enthaelt kein `CREATE DATABASE` - das Ziel bestimmt allein die Einspielzeile.

## Spielerseite
Zu jeder **vollen** Sicherung eines Freimarken-Servers zieht der Manager die Datenbank der Spielerseite (Bestellungen und Vertragserklaerungen). Der Abzug liegt **neben** der Zip im Sicherungsspeicher (`<Sicherung>.spielerseite.sql`), nicht im Archiv: Die Zip darf laden, wer Dateirecht auf den Server hat, Kundendaten sieht aber erst ein Admin. Im Manager gibt es keinen Download dafuer. Loeschen der Sicherung loescht ihn mit.

Nach einer Wiederherstellung nennt der Manager die Einspielzeile (als root). Reihenfolge: erst die Seite starten (sie legt ihre Tabellen an), dann einspielen.

Der Ordner `_manager` im Serverordner (dort entpackt eine Wiederherstellung den Abzug der Plugin-Datenbank) ist im Dateimanager gesperrt.
