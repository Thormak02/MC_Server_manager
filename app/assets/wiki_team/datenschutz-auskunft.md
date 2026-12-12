titel: Datenschutz - Auskunft und Loeschung
kategorie: Betrieb
---
Ein Spieler darf fragen, was ueber ihn gespeichert ist (Art. 15 DSGVO), und die Loeschung verlangen (Art. 17). Antwortfrist: **ein Monat**. Nur der Betreiber (Super-Admin) bearbeitet solche Anfragen.

## Ablauf Auskunft
1. Identitaet pruefen: Die Anfrage muss vom Spieler selbst kommen - z. B. Nachricht im Spiel an ein Teammitglied, oder er nennt einen frischen Einmalcode aus `/verknuepfen`. Eine Mail allein reicht nicht.
2. Manager -> Freimarken -> **Datenschutz**: Kennung (UUID) oder Spielername eingeben, Freimarken-Server waehlen, Bestaetigung anhaken. Passt ein Name auf mehrere Spieler (Umbenennung), nennt das Werkzeug die Kandidaten und verlangt die UUID.
   - Daten anderer Personen sind geschwaerzt (Art. 15 Abs. 4): jede fremde Kennung (Melder, Bearbeiter, Gegenpartei, Partner, Kaeufer eines Geschenks) und die Felder aus Abschnitt `drittdaten` im Loeschplan (z. B. Mail des Kaeufers). Trotzdem vor dem Versand durchsehen: Freitexte (Meldegrund, Vermerk) koennen andere nennen.
   - Steht unter "Stoerungen" **Gekuerzt**, hat eine Tabelle mehr Zeilen als die Grenze - den Rest von Hand nachlesen.
3. **Als Datei (JSON)** herunterladen und dem Spieler schicken. Jede Auskunft steht im Audit-Log (ohne die Daten selbst).
4. Was das Werkzeug **nicht** findet (steht auch in der Datei): Serverprotokolle und Chat (Name, Adresse), Sicherungen davon, Sitzungen und Codes der Spielerseite (nur Hashes), Freitext im Audit-Log.

## Ablauf Loeschung (noch Handarbeit)
- Die Seite zeigt je Fundstelle die Regel aus dem Loeschplan (`app/assets/dsgvo_loeschplan.yml`, Vorschlag): **loeschen**, **pseudonymisieren** (Echtgeld-Belege 10 Jahre, Spielbuchhaltung, Blockbuch), **behalten** (laufende Strafe) oder **pruefen** (Tabelle ohne Regel).
- Ausgefuehrt wird im Manager **nichts**: Der Manager schreibt nie direkt in die Datenbank des Plugins, und die Tabellen der Spielerseite schreibt nur die Seite. Bis es dafuer einen Plugin-Befehl gibt: mit dem Betreiber abstimmen und von Hand.
- Entbannungsantraege loescht die Spielerseite selbst: unbeantwortete, sobald der Bann endet, beantwortete nach `entbannung_antwort_tage`, verworfene sofort.
- Bestellungen mit Echtgeld werden nie geloescht, nur pseudonymisiert (Mail und Name leeren), solange die Aufbewahrungsfrist laeuft.

## Offen
- Plugin-Befehl fuer Loeschen/Pseudonymisieren je Kennung.
- Loeschauftrag fuer die Tabellen der Spielerseite (der Manager legt ihn an, die Seite fuehrt ihn aus).
