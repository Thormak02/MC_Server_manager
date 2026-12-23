titel: Mitgliedschaft verwalten
kategorie: Betrieb
---
Mitgliedschaften (Shop-Bestellung oder Handeintrag) schaltet der Manager **ueber das Plugin** frei. LuckPerms ist dafuer nicht mehr noetig und wird nicht mehr angefasst. Die Zahlen unten sind Vorgaben und koennen sich aendern; massgeblich sind `shop_vorgabe.yml` und der Quelltext.

## Wie das Recht zum Spieler kommt
- Der Manager sendet an die Konsole des Servers die Zeile `freimarken mitglied setze <beleg> <uuid> <knoten> <bis>`. Das Plugin setzt das Recht auf **genau** dieses Ende (es nimmt nie das groessere von zwei Enden). Darum rechnet der Manager je Spieler und Knoten **ein** Ende ueber alle Quellen (Shop-Plaene und Handzeilen) und sendet das spaeteste: Ein Kauf kuerzt nichts Bezahltes.
- Knoten sind nur `extra.<zone>.<zahl>`, `welt.<premium>` und `mitgliedsstufe.<stufe>`; der Stufenknoten kommt aus der Bestellung. Alles andere lehnt das Plugin ab.
- **Der Server muss laufen.** Schlaeft er oder ist er aus, sendet der Manager nichts und weckt ihn nicht. Eine Shop-Bestellung zeigt dann "Wartet auf den Server" und geht im naechsten Takt hinaus. Senden darf nur der Super-Admin.
- Das Plugin legt je Beleg und Knoten einen Beleg an (Tabelle `mitgliedsbelege`), und der Manager liest ihn nach dem Senden nach (bis etwa 3 Sekunden):
  - **NEU:** Das Plugin hat gesetzt. Fertig, "beim Plugin gesetzt".
  - **GLEICH:** Es stand schon genauso da. Nichts passiert, nichts doppelt.
  - **ABWEICHEND:** Der Beleg steht mit anderem Spieler oder Ende da. Der Manager **haelt an** und sendet nichts; die Meldung sagt "bitte von Hand pruefen". Vergleiche Beleg und gewuenschtes Ende (Seite Freimarken -> Spieler -> Mitgliedschaften, Tafel "Abgleich mit dem Plugin"), dann entscheide von Hand.
  - **kein Beleg:** "gesendet, aber noch kein Beleg beim Plugin". Der Takt zaehlt das als Fehlversuch und haelt nach mehreren Takten an; das Plugin hat die Zeile abgelehnt oder die Konsole nichts getan. Hinter "Mitglied <beleg>" in der Serverkonsole steht der Grund.

## Handeintrag
- Seite Freimarken des Servers -> **Mitgliedschaft eintragen**. **Eintragen** und **Beenden** senden sofort; schlaeft der Server, bleibt die Zeile stehen, und der Knopf **an Server senden** (Tafel "Mitgliedschaften", nur Super-Admin) holt es nach. Wiederholen sendet nichts doppelt, nur fehlende Knoten gehen hinaus.
- Beleg einer Handzeile: `HAND-<id>`, beim Beenden `HAND-<id>-E`. Ohne Ende ("unbefristet") geht das spaeteste Ende hinaus, das das Plugin annimmt.
- Eine kuerzere Handzeile neben einer laengeren Quelle sendet das laengere Ende. Beendest du eine Shop-Zeile dort, rechnet der Manager ohne ihre Bestellung; den richtigen Weg dafuer zeigt der Abschnitt Ruecknahme.
- Der Knopf an einer Shop-Zeile sendet ebenfalls `HAND-<id>` (nicht die Bestellnummer): harmlos, aber doppelte Belege.
- Selten: Aendert sich das Soll zwischen zwei Versuchen (zum Beispiel eine neue Verlaengerung), antwortet das Plugin ABWEICHEND, und die Meldung heisst "von Hand pruefen".

## Mails an den Kaeufer
- **Erinnerung:** Vorgabe `fristen.erinnerung_tage` = 7 Tage vor dem Ende, 0 schaltet sie ab. Genau eine je Empfaenger, und zwar fuer das **spaeteste** Ende: Eine Verlaengerung verschiebt sie. Bei einem Geschenk steht dabei, wem es geschenkt wurde. Eine Mitgliedschaft, die erst nach Fristbeginn freigeschaltet wurde (kurz, bis etwa 7 Tage), bekommt keine Erinnerung.
- **Ablaufmail:** nach dem Ende, nur bis `fristen.ablaufmail_hoechstens_tage` = 3 Tage danach (1 bis 30): Ein Takt, der laenger aus war, schreibt keine alten Ablaeufe nach.
- Scheitert der Mailversand, versucht der Takt es jede Minute im ganzen Fenster neu (kein Zaehler wie bei der Stornomail).

## Leistung zuruecknehmen
- Seite **Bestellungen**, Knopf **Leistung zuruecknehmen** (nur Super-Admin, nur bei freigeschalteten Mitgliedschaften): fuer Widerruf, Kuendigung und Rueckbuchung. Der Manager stempelt die Ruecknahme zuerst, dann gehen die Rechte dieses Belegs zu Ende (Beleg `<nummer>-R`). Wo eine andere laufende Mitgliedschaft denselben Knoten deckt, bleibt deren Ende. Danach heisst der Knopf **Ruecknahme erneut senden**; er ist wiederholbar, schon passende Knoten gehen nicht noch einmal hinaus.
- Eine Bestellung, die noch auf den Server wartet, wird nach der Ruecknahme nie mehr freigeschaltet.
- Eine noch nicht freigeschaltete Bestellung wird storniert, nicht zurueckgenommen.
- Die Erstattung des Geldes bleibt Handarbeit.

## Was es nicht gibt
- Eine Tafel "Rechte, die zu entziehen sind" gibt es nicht mehr; der Abgleich zeigt nur Soll gegen Ist.
- Heimatpunkte und Warps als Knoten stehen noch nicht im Artikel.
- Plugin und Manager pruefen die Form verschieden: Der Manager erlaubt Stufennamen mit `_` und Zuschlagszahlen bis 9999, das Plugin nur Kleinbuchstaben, Ziffern und `-` und Zuschlaege bis 1000. Eine solche Bestellung lehnt das Plugin ab, und der Manager haelt nach drei Takten an.
- Siehe auch [[ungewiss-faelle]] und [[probeserver-pruefliste]].
