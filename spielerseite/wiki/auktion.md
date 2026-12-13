---
titel: Die Auktion
kategorie: Geld und Handel
reihenfolge: 117
kurz: Einen Stapel versteigern oder mitbieten – beim Auktionator oder mit /auktion.
---
Du hast etwas Seltenes und willst sehen, was es den anderen wert ist? Dann versteigere es im **Auktionshaus**. Bedient wird es beim **Auktionator Hinrich**: Er steht im [Kaufmannskontor](/wiki/altfurt) auf dem Auktionspodest, und ein Rechtsklick öffnet sein Menü. Alles geht auch mit dem Befehl `/auktion`.

## Etwas versteigern

1. Nimm den Stapel, den du versteigern willst, **in die Hand**.
2. Wähle im Menü einen der Knöpfe **Einstellen** – je Knopf eine Laufzeit (ab Werk 12, 24, 48 oder 72 Stunden).
3. Ein Fenster fragt nach dem **Startgebot**. Willst du einen **Sofortkaufpreis**, schreib ihn mit einem Leerzeichen dahinter, zum Beispiel `100 500`.

Mit dem Befehl: `/auktion einstellen 24 100` oder mit Sofortkauf `/auktion einstellen 24 100 500`.

Das Einstellen kostet eine kleine **Gebühr** (ab Werk 10 Mark). Sie bleibt bezahlt, auch wenn du die Auktion später zurückziehst. Wie viele Auktionen du zugleich haben darfst, steht in der Antwort, wenn es zu viele werden (ab Werk 5).

Nicht versteigern kannst du **Leihgaben** und **gebundene Werkzeuge**. Manche Gegenstände hat das Team ganz ausgeschlossen; dann sagt es dir die Antwort, und der Stapel bleibt bei dir.

## Mitbieten

Im Menü siehst du alle laufenden Auktionen mit Ware, Höchstgebot, dem **nächsten Mindestgebot** und der Restzeit. Ein Klick auf eine Auktion öffnet ihre Seite. Dort bietest du mit einem Klick genau das Mindestgebot, oder du kaufst sofort, wenn es einen Sofortkaufpreis gibt.

Mit dem Befehl: `/auktion liste` zeigt die laufenden Auktionen mit ihrer **Nummer** (acht Zeichen). `/auktion bieten Nummer Betrag` bietet, zum Beispiel `/auktion bieten a1b2c3d4 150`.

- Das **erste Gebot** ist mindestens das Startgebot. Danach muss jedes Gebot um einen **Mindestschritt** höher liegen: ab Werk 5 % des Höchstgebots, aufgerundet, mindestens aber 1 Mark.
- Dein Gebot wird sofort von deinem Konto genommen und in die **Treuhand** gelegt. Wirst du **überboten**, bekommst du es im selben Augenblick zurück, und bist du online, sagt es dir eine Zeile.
- Wer schon am höchsten bietet, bietet nicht noch einmal. Auf die eigene Auktion bietest du nicht, und auch nicht auf eine Auktion von jemandem, mit dem du dir einen Anschluss teilst.
- Erreicht dein Gebot den **Sofortkaufpreis**, kaufst du sofort – zum Sofortkaufpreis, nie mehr.

## Das Ende

Ist die Laufzeit um, rechnet das Auktionshaus innerhalb einer Minute ab:

- Der **Höchstbietende** bekommt die Ware in sein **Abholfach**.
- Der **Einsteller** bekommt das Gebot, abzüglich der **Marktgebühr** des Spielerhandels (ab Werk 5 %).
- Hat **niemand geboten**, liegt die Ware wieder im Abholfach des Einstellers.

Abholen kannst du beim Auktionator (Knopf **Abholen**) oder mit `/laden abholfach`. Warst du nicht online, sagt dir beim nächsten Betreten ein Hinweis, dass etwas im Abholfach liegt.

## Zurückziehen

Solange noch **niemand geboten** hat, kannst du deine Auktion zurückziehen: auf ihrer Seite im Menü oder mit `/auktion zurueckziehen Nummer`. Die Ware geht in dein Abholfach, die Einstellgebühr bleibt bezahlt.

## Gut zu wissen

- `/auktion` allein zeigt deine laufenden Auktionen und die, bei denen du am höchsten bietest.
- Mit **Grundsteuerschuld** stellst du nichts ein und bietest nicht. Zurückziehen und Abholen gehen weiter.
- Kommt einmal die Antwort „unklar, ob es ankam“, dann wiederhole nicht sofort. Schau mit `/auktion` und im Abholfach nach. Findest du nichts, melde dich beim Team.
