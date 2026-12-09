---
titel: Freistädte
kategorie: Grund und Boden
reihenfolge: 210
kurz: Eine eigene Stadt gründen, ausbauen, schmücken – und Grundstücke an andere vergeben.
---
Eine **Freistadt** ist eine Stadt, die Spieler selbst gründen und führen. Der Gründer ist ihr Besitzer: Er teilt die Stadt in Grundstücke, nimmt Stadtbürger auf, legt Regeln fest und führt die Stadtkasse. Alle Freistädte findest du auf der Seite [Städte](/staedte).

## Eine Freistadt gründen

- Gründen darf, wer den Rang **Bürger** erreicht hat.
- Die Gründung kostet Mark (Vorgabe: 400.000 Mark). Gegründet wird im **Bundesratshaus** in Altfurt oder mit `/freistadt gruenden <name>`.
- Jede Freistadt bekommt ein festes Feld in der Welt der Freistädte. Das Feld ist in **Zellen** eingeteilt, und mit jeder Ausbaustufe wächst die nutzbare Fläche ringweise nach außen.

## Das Stadtmenü

In jeder Freistadt steht ein **Ratsherr**, ein Dorfbewohner (Vorgabe: Ratsherr Reinhold) ein paar Blöcke neben dem Punkt, an dem du ankommst, wenn du in die Stadt reist. Rechtsklick auf ihn öffnet das **Stadtmenü** genau dieser Stadt. Er ist da, sobald die Stadt gegründet ist, und geht mit ihr, wenn der Besitzer sie aufgibt. Eine Stadt, die nur verfällt, behält ihren Ratsherrn.

Ohne Figur geht es auch: Steh in einer Freistadt und gib `/freistadt` ohne weitere Angaben ein, dann öffnet sich dasselbe Menü. Außerhalb einer Freistadt zeigt `/freistadt` wie bisher die Liste der Städte. Alle Unterbefehle bleiben.

Das Menü hat diese Seiten:

- **Start:** Name der Stadt, Ausbaustufe, Kassenstand und Besitzer.
- **Umbenennen:** Ein Eingabefenster fragt den neuen Namen. Danach steht im Chat die Rückfrage mit dem Preis, erst dann wird bezahlt.
- **Ausbau:** zeigt die nächste Stufe, ihren Preis und die Kantenlänge. Mit **Ja** wird gebaut, bezahlt aus der Stadtkasse. Ein zweiter Klick auf Ja kauft keine zweite Stufe.
- **Gebühr:** je ein Knopf für jeden Prozentsatz von der Mindestgebühr bis zur Höchstgebühr deiner Stufe. Der Satz, der gerade gilt, leuchtet grün.
- **Kasse:** zeigt den Stand, schickt das Kassenbuch (die letzten Buchungen) in den Chat und lässt den Besitzer einen Betrag **abheben**.

Umbenennen, Ausbau, Gebühr und Abheben darf nur der **Besitzer**; für alle anderen sind die Knöpfe grau mit dem Vermerk „nur der Besitzer“. Den Stand der Kasse und das Kassenbuch darf jeder ansehen, der in der Stadt steht. Bei Steuerschuld kann auch der Besitzer nicht abheben, siehe unten.

Name, Beruf und Standort des Ratsherrn legt das Team fest; es kann ihn auch ganz abstellen, dann bleibt der Befehl.

## Ausbaustufen

| Stufe | Preis (Vorgabe) | Nutzbare Fläche | Höchste Verkaufsgebühr |
|---|---|---|---|
| 1 | bei der Gründung | 10 mal 10 Zellen | 5 % |
| 2 | 100.000 Mark | 12 mal 12 Zellen | 8 % |
| 3 | 250.000 Mark | 13 mal 13 Zellen | 10 % |
| 4 | 500.000 Mark | 14 mal 14 Zellen | 12 % |
| 5 | 1.000.000 Mark | 16 mal 16 Zellen | 15 % |

Ausgebaut wird aus dem Stadtmenü (oder mit `/freistadt ausbau`). Jede Stufe macht die Stadt größer und gibt dem Besitzer mehr Spielraum bei der Gebühr.

## Die Verkaufsgebühr der Stadt

Verkaufen Spieler in deiner Stadt etwas, geht eine Gebühr in die **Stadtkasse**. Wie hoch sie ist, bestimmst du als Besitzer selbst – bis zur Höchstgebühr deiner Stufe.

## Stadtschmuck

Ausgebaute Städte dürfen sich schmücken (Vorgabe):

- ab Stufe 2 ein eigenes **Stadtbanner**,
- ab Stufe 3 eine eigene **Farbe auf der Karte**.

## Stadtkasse und Steuer

Die Stadtkasse füllt sich aus Gebühren und Einzahlungen. Aus ihr zahlt die Stadt jede Woche ihre [Grundsteuer](/wiki/grundsteuer) (Vorgabe: 50 Mark je belegter Zelle). Hat die Stadt Steuerschuld, kann niemand aus der Kasse abheben, und die Stadt bietet keine neuen Grundstücke an – einzahlen geht immer. Der Besitzer begleicht die Schuld mit `/steuer zahlen`.

## Umbenennen

Eine Freistadt umzubenennen kostet (Vorgabe: 25.000 Mark vom Konto des Besitzers). Der neue Name wird vor dem Bezahlen noch einmal angezeigt.

## Hinreisen

In jede Freistadt kommst du über das Portal im **Nordtor** (östliche Nische) oder mit `/warp freistadt <name>` (kostet eine kleine Reisegebühr, siehe [Reisen](/wiki/reisen)).

## Wenn niemand mehr kommt

Eine Freistadt, die sehr lange (Vorgabe: ein Jahr) von niemandem besucht wurde, verfällt. Der Besitzer wird vorher rechtzeitig gewarnt.
