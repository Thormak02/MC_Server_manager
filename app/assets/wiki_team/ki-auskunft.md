---
titel: Spieler-Auskunft (KI) - Betreiberanleitung
kategorie: Betrieb
---
Die Auskunft beantwortet Fragen von Spielern zum Server: auf der **Spielerseite** (nur verknuepfte Spieler) und im **Chat** mit `/frage`. Grundlage sind das Spieler-Wiki (`spielerseite/wiki`) und eine feste Liste freigegebener Einstellwerte aus der `config.yml`. Die Fragen gehen an einen Anbieter in den USA (Anthropic). Der Manager prueft jede Antwort, bevor sie zugestellt wird, und schreibt selbst keinen Fragetext in seine Datenbank. **Ab Werk ist alles aus.** Bedient wird sie nur vom Super-Admin unter **Einstellungen -> KI -> Spieler-Auskunft**.

## Einschalten - in dieser Reihenfolge
1. **DPA:** den Auftragsverarbeitungsvertrag (Data Processing Addendum) in der Anthropic Console annehmen. Ohne ihn bleibt die Auskunft aus.
2. **Rechtstexte:** Datenschutzerklaerung und Hinweise der Spielerseite pruefen lassen (Rechtsgrundlage berechtigtes Interesse, einmaliger Hinweis vor der ersten Frage). Die Datenschutz-Abschnitte zur Auskunft erscheinen auf der Spielerseite von selbst, sobald ein Kanal an ist oder Fragen gespeichert sind.
3. **Funktion:** Einstellungen -> KI. Der Hauptschalter "KI-Funktionen aktiv" muss an sein und ein Schluessel hinterlegt. Im Block Spieler-Auskunft "Spieler-Auskunft an" setzen, Modell waehlen (Haiku 5.5 ab Werk, Sonnet 5.5 nur zum Vergleich; Opus ist gesperrt), speichern.
4. **Kanaele:** "Kanal Seite" und "Kanal Chat" je nach Bedarf an, speichern. Geplant ist ein gemeinsamer Start beider Kanaele. Den Schalter der Seite schreibt der Manager selbst in ihre Datenbank.
5. **Plugin-Schalter (nur Chat):** Freimarken -> (Server) -> Betrieb -> `ki_assistent.an` auf true, danach `/freimarken neuladen`. Der Manager schreibt diesen Schalter NICHT. Der Chat antwortet nur, wenn beide an sind: hier "Kanal Chat" UND im Plugin `ki_assistent.an`. Bei mehreren Freimarken-Servern gilt das je Server.
6. **Shop und Rechte der Seite:** Die Artikelbeschreibung der Mitgliedschaft (Shop-Sortiment) um "doppelt so viele Fragen an die Auskunft" ergaenzen - die AGB (Paragraf 5) verweisen fuer die Leistung auf die Artikelbeschreibung; vorher nicht, sonst stuende dort eine Leistung, die es nicht gibt. Beim ersten Einsatz die Rechte der Spielerseiten-Datenbank neu einspielen (`spielerseite/skripte/datenbank_einrichten.ps1`, liest `eigene_tabellen.json`), sonst kann die Seite ihre Tabellen `ki_fragen`, `ki_antworten` und `ki_einstellungen` nicht anlegen.

Der Block zeigt je Freimarken-Server, was laut `config.yml` im Plugin steht, und warnt bei ungleichen Schaltern. Die Anzeige liest die Datei; was das Plugin wirklich benutzt, gilt erst nach `/freimarken neuladen`.

## Grenzen und Deckel
Alle Zahlen sind Vorgaben und koennen sich aendern; die echten Werte stehen im Block Spieler-Auskunft.
- **Fragen je Spieler und Tag:** Vorgabe: 20 (kann sich aendern). Seite und Chat zusammen, Kalendertag nach deutscher Zeit.
- **Fragen je Mitglied und Tag:** Vorgabe: 40 (kann sich aendern). Gilt bei laufender Mitgliedsstufe (Foerderer, Stifter).
- **Fragen am Tag fuer alle zusammen:** Vorgabe: 1.000 (kann sich aendern).
- **Monatsdeckel der Auskunft:** Vorgabe: 25 US-Dollar (kann sich aendern). **0 heisst hier Pause** - die Auskunft antwortet nicht. Anders als beim Monatsbudget der KI, wo 0 "kein Deckel" heisst. Das Monatsbudget gilt zusaetzlich: Ist es ausgeschoepft, pausiert auch die Auskunft.
- Gegen die Grenzen zaehlen beantwortete, themenfremde und abgelehnte Fragen. Fragen, die an einer Grenze, einer Pause, einer Stoerung oder einem ausgeschalteten Kanal scheitern, zaehlen nicht.
- Die Werte `tagesgrenze` und `tagesgrenze-mitglied` im Plugin (`ki_assistent`) sind nur die Vorabpruefung im Spiel. Massgeblich ist der Manager.

Im Block stehen ausserdem der Verbrauch im Monat gegen den Deckel, die Fragen von heute je Kanal, die Cache-Trefferquote und der Wissensstand (geschaetzte Token, Zahl der Wiki-Seiten, Stand, Fehler). Ist eine Quelle nicht erreichbar (etwa die Datenbank der Spielerseite), steht dort "nicht lesbar".

## Die letzten Fragen
- Einstellungen -> KI -> Spieler-Auskunft -> **Letzte Fragen**: die letzten 20 mit Zeit, Kanal und Zustand. **Nur Admins** sehen die Texte; die Seite Einstellungen ist ohnehin nur fuer den Super-Admin.
- Die Texte liegen nur bei Spielerseite und Plugin und werden nach **30 Tagen** geloescht (Manager, Spielerseite und Plugin raeumen je ihren Teil). Steht dort "Text nicht lesbar", war die Quelle gerade nicht erreichbar.
- Fragetexte nie abschreiben, nicht ins Team-Wiki, nicht in Chats. Fragt ein Spieler, was ueber ihn gespeichert ist: [[datenschutz-auskunft]] - die Auskunft dort nimmt die Fragen mit.

## Abschalten
- Einstellungen -> KI -> Spieler-Auskunft: "Spieler-Auskunft an" (oder einen Kanal) aus, speichern. Der Manager beantwortet die noch offenen Fragen einmal mit "geschlossen" und schaltet das Formular der Seite ab.
- Fuer den Chat zusaetzlich im Plugin `ki_assistent.an` auf false und `/freimarken neuladen`. Sonst nimmt `/frage` weiter Fragen an, die keine Antwort der Auskunft bekommen.
- Der Hauptschalter "KI-Funktionen aktiv" schaltet alle KI-Funktionen zugleich ab, auch die Auskunft.
- Gespeicherte Fragen bleiben bis zum Ablauf der 30 Tage; so lange bleiben auch die Datenschutz-Abschnitte der Spielerseite sichtbar.

## Mitgliedschaft: wenn Plugin und Manager verschieden zaehlen
- Ob jemand 40 statt 20 Fragen hat, entscheidet **der Manager**: eine laufende Mitgliedsstufe aus einer freigeschalteten Shop-Bestellung, die der Shop-Takt in den Spiegel der Spielerseite schreibt (Hintergrund: [[mitgliedschaft-verwalten]]).
- Das Plugin prueft im Spiel vorab mit dem Recht `freimarken.mitgliedsstufe.<stufe>`. Weichen beide ab, gilt der Manager. Typischer Fall: eine an der Konsole von Hand gesetzte Stufe, die der Manager nicht kennt - im Spiel geht die Frage durch, der Manager zaehlt aber mit der Grenze fuer Nichtmitglieder. Ebenso ein Spiegel, der hinterherhinkt, weil der Shop-Takt aus ist.
- Die Abweichungen stehen im Block unter "Mitgliedschaft: Plugin und Manager" (Spieler, Stufe im Plugin, Stufe im Manager). Beheben: die Mitgliedschaft ueber den Shop freischalten oder die Handstufe im Plugin entfernen; hinkt nur der Spiegel hinterher, den Shop-Takt einschalten. Der Block aendert selbst nichts.

Ein Live-Test des Chat-Wegs ohne Anbieter steht in [[pruefliste-r56]].
