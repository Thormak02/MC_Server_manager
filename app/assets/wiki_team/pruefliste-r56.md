---
titel: Pruefliste Runde 56 - Auskunft im Chat ohne KI (R56)
kategorie: Betrieb
---
Fuer den Probeserver - er braucht dafuer eine Freimarken-Datenbank (ohne sie bleibt `/frage` geschlossen). Auf dem Live-Server nur bei geschlossenem Server (Whitelist): Solange `ki_assistent.an` true ist, kann jeder Spieler fragen, und die Datenschutzerklaerung nennt `/frage` erst, wenn die Auskunft im Manager an ist oder war. Ergaenzt die [[probeserver-pruefliste]]. Der Weg ueber die KI (Manager-Schalter, Anthropic) wird erst nach DPA und Rechtspruefung getestet. Hier wird nur der Chat-Weg geprueft: `/frage` im Spiel, die Antwort kommt von Hand ueber die Serverkonsole, wie sie sonst der Manager schickt. Hintergrund in [[ki-auskunft]]. Alle Zahlen sind die Vorgabe der `config.yml` (`ki_assistent`: `tagesgrenze` 20, `zustellung-stunden` 24).

## [R56] Auskunft im Chat, Antwort von Hand

### Vorbereitung
- [ ] Im Manager bleibt die Spieler-Auskunft aus (Werkszustand), mindestens **Kanal Chat aus**. Ist sie mit Kanal Seite an, beantwortet der Manager Chat-Fragen selbst mit "geschlossen", und die Schritte ab der Konsolenzeile greifen nicht.
- [ ] Im Plugin `ki_assistent.an` auf true (Freimarken -> Server -> Betrieb-Einstellungen oder `config.yml`), dann `/freimarken neuladen`.

### Frage stellen
- [ ] Als Spieler `/frage Wie kaufe ich eine Parzelle?`: Der einmalige Hinweis kommt. "Verstanden" klicken (das ist `/frage ok`).
- [ ] Erneut fragen: "Frage 1 von 20 heute".
- [ ] Nummer der Frage: in der Spieldatenbank `SELECT MAX(nummer) FROM ki_fragen;`

### Antwort von Hand
- [ ] An der Serverkonsole: `freimarken ki-antwort <nummer> YmVhbnR3b3J0ZXQKZ3J1bmRzdHVlY2tlCk1pdCAvcGFyemVsbGUgbmVobWVuIGthdWZzdCBkdSBkaWUgUGFyemVsbGUsIGF1ZiBkZXIgZHUgc3RlaHN0Lg` - der Spieler bekommt "Mit /parzelle nehmen kaufst du die Parzelle, auf der du stehst." als reinen Text mit der KI-Fusszeile.
- [ ] Dieselbe Zeile noch einmal: im Serverprotokoll "ignoriert", beim Spieler nichts.

### Zustellung beim Wiederbetreten
- [ ] Neue Frage stellen, Nummer wie oben holen. Der Spieler geht offline.
- [ ] Antwort senden mit der Nutzlast fuer "fremd": `freimarken ki-antwort <nummer> ZnJlbWQKCg`
- [ ] Spieler betritt den Server wieder (innerhalb von 24 Stunden): Die Antwort wird zugestellt.

### Keine Farben, keine Tags
- [ ] Neue Frage, dann `freimarken ki-antwort <nummer> YmVhbnR3b3J0ZXQKCjxyZWQ-VGVzdDwvcmVkPiDCp2NSb3Q` - erscheint woertlich als `<red>Test</red> Rot`, ohne Paragrafenzeichen und nicht rot gefaerbt (das Plugin entfernt den Farbcode).

### Gegenprobe
- [ ] Im Spiel als Operator `/freimarken ki-antwort ...`: unbekannter Befehl. Den Rueckweg gibt es nur an der Konsole.
- [ ] In `logs/latest.log` steht "issued server command: /frage ****", nie der Fragetext.

### Danach
- [ ] `ki_assistent.an` wieder auf false, `/freimarken neuladen`.
