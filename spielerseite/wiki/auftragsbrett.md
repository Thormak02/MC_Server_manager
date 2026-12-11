---
titel: Das Auftragsbrett
kategorie: Geld und Handel
reihenfolge: 115
kurz: Ware bestellen und Ware liefern – mit hinterlegter Belohnung beim Kontorschreiber.
---
Du brauchst eine Menge Holz, Eisen oder Weizen und hast keine Lust, selbst zu sammeln? Dann stellst du am **Auftragsbrett** einen **Lieferauftrag** ein. Andere Spieler liefern die Ware und bekommen dafür deine Belohnung. Das Brett bedienst du beim **Kontorschreiber Anselm** im Kaufmannskontor: Rechtsklick öffnet sein Menü. Einen Befehl dafür gibt es nicht. Neben Ware kannst du auch einen **Dienst** bestellen, siehe den Abschnitt **Dienstaufträge** weiter unten.

![Das Kaufmannskontor: ein breites Backsteinhaus mit Treppengiebel, gelben Laternen am Eingang und Fachwerknachbarn.](/statisch/bilder/orte/kontor.webp "Im Kaufmannskontor hängt das Auftragsbrett.")

## Einen Auftrag einstellen

1. Wähle im Menü **Auftrag einstellen**.
2. Ein Fenster fragt nacheinander nach der **Ware** (der Name wie im Spiel, zum Beispiel `oak_log`), der **Menge**, der **Belohnung** in Mark für alles zusammen und einem **Text** zum Auftrag. Der Text ist hier freiwillig; steht aber etwas drin, muss es etwas zeigen: Ein Text nur aus unsichtbaren Zeichen wird abgewiesen, nichts gebucht.
3. Auf der Bestätigungsseite siehst du genau, was gebucht wird. Erst dein Klick auf **Ja** macht den Auftrag verbindlich.

Die Belohnung wird nicht ausgezahlt, sondern in die **Treuhand** gelegt und bleibt dort, bis geliefert wird. So ist sicher, dass die Lieferer ihr Geld bekommen.

| Was | Vorgabe |
|---|---|
| Kleinste Belohnung | 100 Mark |
| Gebühr des Bundes | 5 % der Belohnung, mindestens 100 Mark |
| Laufzeit | 14 Tage |
| Offene Aufträge je Spieler | kein Deckel |

Gilt für offene Aufträge eine Grenze und liegt sie bei 1, sagt dir das Brett beim Einstellen, ob Ware oder Dienst: „Du hast schon einen offenen Auftrag - mehr nimmt das Brett nicht.“

Die **Gebühr** geht an den Bund und kommt nie zurück, auch nicht, wenn du den Auftrag später zurückziehst. Es gilt immer der höhere Satz aus der Auftragsgebühr und der Marktgebühr beim Handel (siehe [Geld](/wiki/geld)). Das Brett ist also kein billiger Umweg um die Handelsgebühr. Die Werte kann das Team ändern; die Bestätigungsseite nennt dir immer den aktuellen Preis.

## Ware liefern

Das Menü zeigt alle offenen Aufträge mit Ware, Menge, Belohnung und den Tagen, die noch bleiben. Ein Klick auf einen Auftrag und **Liefern** nimmt die passende Ware aus deinem Rucksack, und du bekommst die Belohnung für das, was du geliefert hast.

- Du musst **nicht alles auf einmal** liefern. Eine **Teillieferung** ist erlaubt; der Auftrag zeigt dann, wie viel schon geliefert und wie viel noch hinterlegt ist.
- Deinen eigenen Auftrag kannst du nicht beliefern.
- **Leihgaben und gebundene Werkzeuge** zählen nicht als Ware.

## Wohin die Ware kommt

Die gelieferte Ware bekommt, wer den Auftrag eingestellt hat, in sein **Abholfach**. Passt etwas nicht in den Rucksack des Lieferers, liegt der Rest ebenfalls im Abholfach. Das Abholfach holst du mit `/laden abholfach`. Auftragsware liegt im allgemeinen Bereich des Abholfachs; Ware aus dem Bankfach und Hausrat aus dem Rückbau gibt dagegen nur der Kämmerer heraus. Mehr dazu unter [Bankfach](/wiki/bankfach).

## Zurückziehen und Ablauf

- **Zurückziehen:** Ein Klick auf deinen eigenen Auftrag und **Zurückziehen** gibt dir alles, was noch in der Treuhand liegt, zurück aufs Konto. Die Gebühr bleibt beim Bund.
- **Vom Team entfernt:** Das Team kann einen **offenen** Auftrag vom Brett nehmen, etwa bei Werbung oder anstößigem Text. Du bekommst den **offenen Rest** der Belohnung zurück, die **Gebühr nicht**, und du liest den **Grund**: sofort im Chat, wenn du online bist, sonst einmal beim nächsten Beitritt. Kam schon Ware, nennt der Satz zusätzlich, **wie viele Stück** schon geliefert wurden: Diese Ware ging in dein **Abholfach**, hol sie mit `/laden abholfach`.
- **Ablauf:** Nach Ablauf der Laufzeit (Vorgabe: 14 Tage) schließt sich der Auftrag von selbst. Die Restbelohnung kommt zurück.

## Meldungen an den, der den Auftrag eingestellt hat

Als **Auftraggeber** erfährst du, was mit deinem Auftrag geschieht:

- **Bist du online**, steht sofort im Chat, wie viele Stück für deinen Auftrag kamen. Die Ware liegt in deinem Abholfach.
- **Warst du nicht im Spiel**, als Ware ankam oder der Auftrag ablief, liest du es **einmal** beim nächsten Einloggen: Für jeden Auftrag steht eine Zeile mit der Auftragsnummer, wie viel von der Menge geliefert wurde und was zurück auf deinem Konto ist. Beim zweiten Einloggen kommt die Zeile nicht noch einmal.
- Warten **vier oder mehr** Aufträge, fasst das Spiel sie zu einer Zeile zusammen: Dann schaust du am Auftragsbrett und mit `/laden abholfach` selbst nach.

Wer **liefert**, braucht keine solche Meldung: Die Antwort steht gleich im Chat, und das Geld ist sofort auf deinem Konto. Siehe auch [Erste Schritte](/wiki/erste-schritte).

## Dienstaufträge

Ein **Dienst** ist ein Auftrag ohne Ware: Jemand soll etwas für dich erledigen, und du bezahlst es, wenn du mit dem Ergebnis zufrieden bist. Auch Dienste bedienst du nur beim **Kontorschreiber**, einen Befehl gibt es nicht.

1. **Einstellen (Geber):** Im Menü **Auftrag einstellen**, dann **Dienst einstellen**. Das Fenster fragt die **Belohnung** und einen **Text**, der beschreibt, was zu tun ist. Der Text ist Pflicht und darf nur sichtbare Zeichen enthalten; er braucht mindestens **ein sichtbares Zeichen**. Leerzeichen und unsichtbare Füllzeichen allein reichen nicht, auch nicht gemischt; neben echten Buchstaben sind sie erlaubt. Auch ein Text aus lauter Zeichen, die nur ein anderes Zeichen verzieren (Akzente, Variantenzeichen), zeigt für sich nichts und wird abgewiesen. Auf der Bestätigungsseite klickst du **Ja**: Die Belohnung liegt dann in der **Treuhand**, die Gebühr gilt wie beim Lieferauftrag.
2. **Annehmen (Nehmer):** Ein Dienst steht am Brett mit seinem Text. Ein Klick darauf und **Annehmen** übernimmt ihn; die Bestätigungsseite nennt dir die **Frist zum Fertigmelden**. Deinen eigenen Dienst kannst du nicht annehmen. Es gibt eine Grenze: Du darfst höchstens **3 angenommene Dienste** zugleich halten, die du noch nicht fertig gemeldet hast (Vorgabe); ein fertig gemeldeter zählt nicht mehr mit. Bist du am Limit, sagt dir das Spiel, dass du erst einen fertig melden sollst; liegt die Grenze bei 1, heißt es: „Du hast schon einen angenommenen Dienst - melde ihn erst fertig.“ Der Geber liest **sofort** im Chat, dass sein Dienst angenommen wurde, wenn er gerade online ist; sonst sieht er es unter **Meine Aufträge**.
3. **Fertig melden (Nehmer):** Unter **Meine Aufträge** am Kontorschreiber stehen deine laufenden Dienste, als Geber wie als Nehmer. Wenn du fertig bist, klickst du beim Dienst auf **Fertig melden**. Das musst du **binnen 7 Tagen nach der Annahme** tun (Vorgabe), nie später als die Laufzeit des Auftrags. Schaffst du es nicht, **geht die Belohnung an den Geber zurück**; beide erfahren es, sofort im Chat oder beim nächsten Einloggen.
4. **Abnehmen oder ablehnen (Geber):** Der Geber sieht unter **Meine Aufträge** den fertig gemeldeten Dienst. **Abnehmen** zahlt die Belohnung aus der Treuhand endgültig an den Nehmer. **Ablehnen** verlangt einen **Grund**; der Grund muss etwas zeigen (Leerzeichen und unsichtbare Zeichen allein sind kein Grund); dann bleibt die Belohnung hinterlegt, und das **Team entscheidet** den Streit. Nimmt der Geber gar nicht ab, zahlt das Brett nach **3 Tagen** (Vorgabe) von selbst an den Nehmer. Ist diese Frist um, gibt es den Knopf **Ablehnen** nicht mehr; **Abnehmen** bleibt stehen, und die Kachel sagt, dass der Dienst gleich als abgenommen gilt. Zahlt das Brett aus, hören es **beide**: Wer online ist, liest es sofort im Chat (je eine Zeile), sonst beim nächsten Betreten.

| Was | Vorgabe |
|---|---|
| Angenommene Dienste je Spieler, noch nicht fertig gemeldet | 3 |
| Frist zum Fertigmelden nach der Annahme | 7 Tage (nie länger als die Laufzeit) |
| Zeit des Gebers zum Abnehmen oder Ablehnen | 3 Tage |

Das Team kann alle drei Werte ändern; die Seiten im Spiel nennen dir die aktuellen Zahlen.

Läuft die Laufzeit deines **eigenen** offenen Dienstes heute ab, steht in seiner Kachel statt „noch 0 Tage“, dass die Laufzeit um ist und das Brett die Belohnung gleich zurückgibt; ein Klick zieht ihn weiterhin zurück.

## Die Auftragstafel

Am Kontorschreiber hängt eine **Tafel** mit den **neuesten offenen Aufträgen**, der neueste zuerst. Ein Lieferauftrag steht als „Menge x Ware – Belohnung“, ein Dienst als „Dienst: Text – Belohnung“; der Text ist gekürzt, den ganzen Auftrag siehst du im Menü. Ein Dienst, dessen gekürzter Text nicht lesbar bliebe (zum Beispiel weil vorn nur unsichtbare Füllzeichen stehen), steht nicht auf der Tafel, wohl aber im Menü. Ist nichts ausgeschrieben, sagt die Tafel das und verweist auf den Kontorschreiber. Was vollständig geliefert, angenommen, zurückgezogen oder abgelaufen ist, steht nicht mehr darauf; anstößige Texte entfernt das Team vom Brett, und die Tafel folgt.

| Was | Vorgabe |
|---|---|
| Zeilen auf der Tafel | 5 (0 = keine Tafel) |

Nach einer Tat am Brett (einstellen, liefern, annehmen, zurückziehen) ändert sich die Tafel meist sofort, bei vielen Taten kurz hintereinander spätestens nach etwa einer Minute; sonst wird sie höchstens alle 5 Minuten neu gelesen. Die Zahl der Zeilen kann das Team ändern.

## Wenn es nicht geht

- **„Brett geschlossen“:** Das Team hat das Einstellen ausgeschaltet. Neue Aufträge nimmt das Brett dann nicht an. Liefern und Zurückziehen gehen weiter, damit hinterlegtes Geld nie festsitzt.
- **Grundsteuerschuld:** Solange du [Grundsteuer](/wiki/grundsteuer) schuldest, kannst du keinen Auftrag einstellen. Liefern und Zurückziehen gehen trotzdem.
- **Zu wenig Geld:** Es muss für Belohnung **und** Gebühr reichen. Wenn sich der Preis zwischen Anzeige und Klick ändert, bucht das Brett nichts und fragt noch einmal.
- **Unklar, ob gebucht:** Sagt das Spiel, es lasse sich nicht feststellen, dann wiederhole es nicht. Das Team schaut nach.

> Alle Beträge sind Mark. Die Vorgaben kann das Team ändern.
