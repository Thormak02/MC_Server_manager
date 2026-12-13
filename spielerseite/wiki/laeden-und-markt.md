---
titel: Läden und Markt
kategorie: Geld und Handel
reihenfolge: 110
kurz: Kistenshops, Läden in der Markthalle, direkter Handel und Marktwerbung.
---
Handel ist das Herz des Bundes. Es gibt vier Wege, mit anderen Spielern zu handeln.

## Kistenshops

Auf deinem eigenen Grund baust du einen Kistenshop: eine ![Truhe](/statisch/bilder/gegenstand/chest.webp) Kiste mit der Ware und ein ![Eichenholzschild](/statisch/bilder/gegenstand/oak_sign.webp) Schild daran. Andere Spieler kaufen oder verkaufen per Klick auf das Schild. `/shop` listet deine Kistenshops und gibt sie für andere frei. Die Schildershops des Bundes am Markt und im Bauhof funktionieren genauso.

Was an deinen Kistenshops passiert, erfährst du ohne Nachsehen: Ab Werk bekommst du beim Einloggen und danach regelmäßig eine **Sammelmeldung** – eine Zeile, wie viel Stück deine Shops seit der letzten Meldung verkauft und was sie dafür eingenommen haben, und eine, was sie angekauft haben. Mit `/shop meldung` öffnest du ein kleines Menü und wählst: **Gesammelt**, **Sofort** (jeder Handel eine Zeile, solange du online bist; was passiert, während du weg bist, kommt beim nächsten Einloggen gesammelt) oder **Aus**. Direkt geht es auch mit `/shop meldung sammel`, `/shop meldung sofort` oder `/shop meldung aus`. Die Schildershops des Bundes melden nichts.

## Ware suchen

`/markt suchen <Gegenstand>` zeigt jeden Kistenshop, der diesen Gegenstand handelt – mit Ort und Preis, die billigsten zuerst, danach die Stände, die ihn ankaufen. Die Vervollständigung schlägt dir vor, was gerade irgendwo im Handel ist, zum Beispiel `/markt suchen diamond`. Auf der Spielerseite findest du dieselbe Suche unter **Markt**.

## Ein Laden in der Markthalle

![Das Innere der Markthalle: dunkle Holzbalken, Stände mit Theken und Laternen, links die Backsteinwand.](/statisch/bilder/orte/markthalle_laeden.webp)

In der Markthalle von Altfurt vermietet der Bund Ladeneinheiten – mitten in der Stadt, wo alle vorbeikommen.

- Mieten kannst du ab dem Rang **Siedler** mit `/laden mieten`.
- Einmalig zahlst du die **Ladenlizenz** (Vorgabe: 50.000 Mark) – sie gilt für alle späteren Läden.
- Dazu eine **Kaution** (Vorgabe: 5.000 Mark) und die **Miete** (Vorgabe: 500 Mark am Tag, ein Eckstand 1.000 Mark am Tag), jeweils für eine Woche im Voraus.
- Solange du Grundsteuerschuld hast, bucht der Wochenlauf die Ladenmiete nicht ab: Der Laden gerät in Verzug wie bei leerem Konto. Aufgelaufene Mietschuld darfst du weiter nachzahlen, siehe [Grundsteuer](/wiki/grundsteuer).
- Bleibt die Miete mehrmals aus, wird der Laden geräumt. Deine Ware landet dann im **Abholfach** – verloren geht nichts.
- Endet die Miete (Ablauf, Räumung oder Kündigung), werden die Kistenshops im Laden abgebaut: Das Schild verschwindet, der Inhalt der Shopkiste landet im Abholfach dessen, dem der Shop gehörte.
- Dasselbe gilt, wenn der Grund wegfällt: beim Aufgeben oder Räumen einer Freistadt, beim Auflösen eines Grundstücks und beim Aufgeben einer Parzelle. Lässt sich ein Shop nicht abbauen, bleibt der Grund vorerst bestehen; die Meldung nennt dir die Schildstellen dieser Shops. Versuch es später noch einmal - ist die Shopkiste verschwunden, löst das Team den Shop.
- Kündigst du deinen Laden, liegt auch der Inhalt der Ladentruhe danach in deinem Abholfach (`/laden abholfach`).
- Der erste Name deines Ladens ist frei; jede spätere Umbenennung kostet (Vorgabe: 5.000 Mark).

`/laden` zeigt alles über die Markthalle und deine Läden.

## Direkter Handel

Mit `/handel <spieler>` tauschst du direkt: Beide legen Gegenstände und Mark in ein gemeinsames Fenster, beide bestätigen. Ändert einer etwas, muss neu bestätigt werden – so wird niemand überrumpelt.

## Die Freie Truhe

![Das Innere der Markthalle: dunkle Holzbalken, Stände mit Theken und Laternen, links die Backsteinwand.](/statisch/bilder/orte/markthalle_laeden.webp)

In der Markthalle steht die Freie Truhe: Was du hineinlegst, darf sich jeder nehmen. Ideal für Dinge, die du nicht mehr brauchst.

## Marktwerbung beim Marktvogt

![Die lange Markthalle aus Backstein mit Torbögen, Fenstern und gelben Laternen, im Vordergrund Bäume am Marktplatz.](/statisch/bilder/orte/markthalle.webp)

Willst du, dass mehr Leute deinen Laden finden? (Stummgeschaltete können keine Werbetexte einreichen.) **Marktvogt Arnold** am Markt nimmt deine Werbung an (Rechtsklick öffnet sein Menü, im Notfall `/werbung`).

| Werbung | Was sie bringt | Vorgabe |
|---|---|---|
| Hervorhebung in `/markt` | Dein Shop steht oben in der Marktliste | 1.000 Mark je Tag |
| Zeile am Aushang | Eine Zeile mit deinem Text am Aushang im Kontor | 2.500 Mark je Woche |

Die Plätze sind begrenzt, und eine Zeile am Aushang ist kurz – fasse dich knapp. Wie lange du höchstens buchen kannst, zeigt der Marktvogt.

## Gebühren

Bei jedem Kauf und Verkauf geht eine kleine Marktgebühr an den Bund (Vorgabe: 5 %, aufgerundet). Mehr dazu unter [Geld](/wiki/geld).
