---
titel: Freistädte
kategorie: Grund und Boden
reihenfolge: 210
kurz: Eine eigene Stadt gründen, ausbauen, schmücken – und Grundstücke an andere vergeben.
---
Eine **Freistadt** ist eine Stadt, die Spieler selbst gründen und führen. Der Gründer ist ihr Besitzer: Er teilt die Stadt in Grundstücke, nimmt Stadtbürger auf, legt Regeln fest und führt die Stadtkasse. Alle Freistädte findest du auf der Seite [Städte](/staedte).

Die **Regeln** deiner Stadt setzt der Besitzer mit `/freistadt regeln <Text>` (bis 256 Zeichen); wer in der Stadt steht, liest sie mit `/freistadt regeln`. Der Text muss etwas zeigen: Leerzeichen, unsichtbare Zeichen oder Zeichen, die die Zeile umdrehen, werden abgewiesen, und ein früher gespeicherter Text nur aus unsichtbaren Zeichen zählt nicht als Regeln. Das gilt auch für einen früher gespeicherten Text, der Umkehr- oder Formatzeichen neben dem Text trägt oder länger als 256 Zeichen ist: Er zeigt sich als „keine Regeln“, und eine Stadt mit solchem Altbestand erfüllt die Auflage „Regeln“ erst wieder, wenn der Besitzer neue Regeln setzt. Löschen geht weiter.

## Eine Freistadt gründen

- Gründen darf, wer den Rang **Bürger** erreicht hat.
- Die Gründung kostet Mark (Vorgabe: 400.000 Mark). Gegründet wird im **Bundesratshaus** in Altfurt, bei Stadtschreiberin Adelheid im Ankunftshaus der Freistädte oder mit `/freistadt gruenden <name>`.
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

### Den Ratsherrn versetzen oder abschalten

Als **Besitzer** deiner Stadt stellst du den Ratsherrn selbst, im Stadtmenü auf der Seite **Ratsherr**. Sie kostet nichts.

- **Ratsherr hierher:** Er steht danach an deinem Standort, nachdem du auf der Bestätigungsseite **Ja** geklickt hast. Das geht nur im eigenen Stadtfeld, nicht auf dem Punkt, an dem Reisende ankommen, und nur, wenn Fuß- und Kopfblock an deinem Standort frei sind. Sonst ist der Knopf grau und sagt dir, woran es liegt.
- **Ratsherr abschalten:** Es steht dann keine Figur mehr in deiner Stadt. Das Stadtmenü öffnest du weiter mit `/freistadt`, wenn du in der Stadt stehst.
- **Ratsherr zeigen:** Stellt ihn wieder auf. Der Knopf erscheint an der Stelle von „abschalten“, solange er abgeschaltet ist.
- Ist der Ratsherr abgeschaltet und du willst ihn woanders haben, klickst du **erst auf zeigen und dann auf hierher**. Bei einem abgeschalteten Ratsherrn sagt der Knopf „hierher“: „erst zeigen“.

Für alle anderen ist der Knopf im Stadtmenü grau mit dem Vermerk „nur der Besitzer“. Ohne eigene Wahl steht der Ratsherr an dem Platz, den das Team für alle Städte vorgibt. Name und Beruf legt das Team fest. Schaltet das Team den Ratsherrn **für alle Städte** ab, steht nirgends eine Figur; `/freistadt` in der Stadt öffnet das Menü dann weiter.

## Das Stadtfest

Der **Besitzer** bucht ein Fest im Stadtmenü auf der Seite **Stadtfest** (beim Ratsherrn oder mit `/freistadt`). Für alle anderen ist der Knopf grau, und auch die Seiten zur Buchung (Paket und Beginn) öffnen sich nur für den Besitzer: Jeder andere liest „nur der Besitzer“, gebucht wird nichts.

- **Festplatz** ist dein Standort in deiner eigenen Stadt, wenn du auf **Ja** klickst. In einer fremden Stadt oder Welt bucht der Ratsherr nichts.
- Du wählst ein **Paket** (Vorgabe: klein, 25.000 Mark für 5 Minuten; groß, 100.000 Mark für 15 Minuten; das Menü zeigt höchstens 16 Pakete) und den **Beginn**: Das Menü bietet Knöpfe an, die das Team festlegt (Vorgabe: sofort oder in 1, 2, 3, 6, 12, 24, 36 oder 48 Stunden, höchstens 9 Knöpfe). Weiter als **48 Stunden** voraus geht nicht (Vorgabe); ein Paket kann einen **Mindestvorlauf** verlangen: Vorgabe groß 24 Stunden, klein keinen (sofort geht). Das Menü bietet dann nur passende Beginne an. Verlangt ein Paket mehr Vorlauf, als der Server überhaupt vorausbuchen lässt, taucht es im Menü nicht auf. Ist der Beginn für das Paket zu früh, sagt der Ratsherr, wie viele Stunden Vorlauf das Paket braucht, und bucht nichts.
- Bezahlt wird aus der **Stadtkasse**. Die Ja-Seite nennt Preis, Dauer und Uhrzeit des Beginns. Das Fest beginnt zu dieser Uhrzeit, nicht erst, wenn du klickst. Bei „sofort“ gilt der Moment deines Klicks. Ist der gezeigte Beginn beim Klick schon vorbei, wird nichts gebucht: „Der Beginn … ist schon vorbei – nichts gebucht.“ Wähle dann einen neuen Beginn.
- Je Stadt gibt es höchstens **ein** offenes Fest. Serverweit liegen zwischen zwei Festen mindestens 30 Minuten (Vorgabe); ein Fest zu einer Zeit, die zu nah an einem anderen liegt, wird abgewiesen.
- **Absagen** geht bis 60 Minuten vor Beginn (Vorgabe) mit dem Knopf **Absagen**; 90 % des Preises gehen zurück in die Stadtkasse. Danach findet das Fest statt.
- **Endet die Stadt** (aufgegeben, geräumt oder verfallen), sind ihre Feste abgesagt. Ein geplantes Fest wird wie bei der Absage erstattet (90 %, Vorgabe), auch wenn die Absagefrist schon vorbei ist. Ein laufendes Fest endet ohne Erstattung. Gibst du die Stadt auf oder wird sie geräumt, nennt die Rückfrage den Betrag **samt** der Erstattung eines geplanten Festes und weist darauf hin, dass das Fest abgesagt wird. Die Rückfrage nennt dazu das Paket und den Beginn des Festes. Gibt der Betrag nichts zurück (Erstattung 0 %, Vorgabe 90 %), steht dort „fällt weg – ohne Erstattung“.
- Bei Steuerschuld der Stadt oder zu wenig Geld in der Kasse bucht der Ratsherr nichts.
- **Beginn und Ende** hören alle auf dem Server als Ansage. Der Beginn hat einen Klicktext zum Hinreisen. Hat das Paket einen Mindestvorlauf, hören **alle** schon bei der Buchung eine **Ankündigung** mit Stadt, Paket und Beginn. Hat deine Stadt aber eben erst ein Fest angesagt (Vorgabe: je Stadt eine Ansage in 6 Stunden) und hält das Spiel die Ansage deshalb wirklich zurück, liest **du** als Bucher nach dem Buchungssatz: „Die Ansage an alle fällt aus – deine Stadt hat eben erst ein Fest angesagt. Dein Fest bleibt gebucht und steht im Stadtmenü.“ Niemand sonst hört etwas. Klappt das Senden einer Ankündigung oder Erinnerung nicht gleich, holt das Spiel sie im nächsten Takt nach, solange das Fest noch aussteht (Vorgabe: höchstens 12 Versuche, bei fünf Sekunden Takt etwa eine Minute). Erreichte sie mindestens einen Spieler, gilt sie als gesagt und wird nicht wiederholt; ein abgesagtes Fest wird nicht mehr angekündigt.
- **Im Kalender:** Jedes gebuchte Fest steht im Kalender: `/termine` zeigt es als „Stadtfest in *Stadt*“ mit Paket, Beginn und dem Hinweis `/warp freistadt <Stadt>` zum Hinreisen (Vorgabe). Eine Absage nimmt den Eintrag wieder heraus, ebenso das Ende der Stadt; das geschieht nach wenigen Sekunden.
- **Absage hören alle:** War die Buchung angesagt (das Paket hat einen Mindestvorlauf), hören **alle** auch die Absage: „Das Stadtfest (*Paket*) in *Stadt* am *Beginn* faellt aus - es wurde abgesagt.“ Ohne Mindestvorlauf bleibt die Absage still. Endet die Stadt (aufgegeben, geräumt oder verfallen), hören alle die Absage eines **angesagten, noch geplanten** Festes ebenfalls, einen Augenblick nach dem Ende der Stadt; ein laufendes Fest bekommt keine Absage-Ansage.
- **Freie Fahrt zum Fest:** Solange das Fest läuft, reist du mit `/warp freistadt <stadt>` **kostenlos in diese Stadt**. Alle anderen Wege kosten weiter ihren Preis: `/tpa`, `/zurueck`, Heimatpunkte und der Warp in eine Stadt ohne Fest. Siehe [Reisen](/wiki/reisen).
- **Die Leiste:** Wer in einer Stadt mit laufendem Fest steht, sieht oben am Bildschirm eine Leiste „Stadtfest in *Stadt* – noch *N* Min.“ Sie zeigt die Restminuten (aufgerundet) und verschwindet, sobald das Fest endet oder du die Stadt verlässt, spätestens nach ein paar Sekunden.
- **Erinnerung:** Ein großes Fest kündigt sich vor Beginn noch einmal an: Vorgabe **24 Stunden** vorher hören alle, die gerade auf dem Server sind, „Erinnerung: In *Stadt* beginnt am *Beginn* ein Stadtfest (*Paket*).“ Sie kommt **einmal** je Fest. Ein Fest, das schon läuft, bekommt keine Erinnerung mehr. Das kleine Paket erinnert nicht (Vorgabe 0 Stunden). Ist das Fest dann schon abgesagt, bleibt sie aus; buchst du so spät, dass der Zeitpunkt der Erinnerung schon vorbei ist, entfällt sie. Hält das Spiel die Erinnerung zurück, weil deine Stadt kurz davor schon eine Ansage hatte, bekommt **du als Besitzer der Stadt** einen Hinweis – sofort, wenn du online bist, sonst beim nächsten Betreten des Servers, je Fest nur einmal: „Die Erinnerung an dein Stadtfest (*Paket*) in *Stadt* am *Beginn* ging nicht an alle - deine Stadt hatte kurz davor schon eine Ansage. Das Fest bleibt gebucht.“
- **Feuerwerk und Musik:** Solange ein Fest läuft, steigen am **Festplatz** ![Feuerwerksrakete](/statisch/bilder/gegenstand/firework_rocket.webp) Feuerwerkswellen auf: Vorgabe alle **20 Sekunden** eine Welle mit **5 Raketen** in Rot, Gelb, Blau und Weiß, dazu Musik. Die Musik kommt vom **Festplatz** selbst, nicht von dir: Wer höchstens **64 Blöcke** (Vorgabe) davon entfernt steht, sieht die Wellen und hört sie; steht niemand im Umkreis, steigt nichts auf. Die Wellen leuchten in den **Farben der feiernden Stadt** (Vorgabe): in ihrer Kartenfarbe, sonst in der Grundfarbe ihres Stadtbanners. Hat die Stadt keinen Schmuck, gelten Rot, Gelb, Blau und Weiß. Die Raketen richten keinen Schaden an. Mit dem Ende des Festes (auch wenn die Stadt endet) hört beides auf, spätestens nach einer halben Minute. Ändert das Team mitten im Fest die Musik, endet die alte Platte am Festplatz gleich, und die neue beginnt; ist keine Musik mehr eingestellt, bleibt es still. Das Team kann Wellen und Musik ganz abschalten und die Stadtfarben ausschalten.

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
- ab Stufe 3 eine eigene ![Karte](/statisch/bilder/gegenstand/filled_map.webp) **Farbe auf der Karte**.

Im Stadtmenü kannst du als Besitzer deinen Entwurf aus der [Wappenrolle](/wiki/wappenrolle) als **Stadtwappen** eintragen (Goldmark; erst ab der Stufe für das Stadtbanner; es endet mit der Stadt). Auf der Karte steht dann das **Stadtwappen anstelle des Stadtbanners**, nie beides zugleich. Endet die Stadt oder verfällt sie, ist das Wappen von der Karte weg. Sagt das Spiel „vielleicht gebucht“, liegt das Bild schon bei der Stadt, und der Ratsherr nimmt danach **60 Sekunden lang** keinen weiteren Stadtwappen-Kauf von dir an: „Der Ratsherr prüft noch deine letzte Zahlung. Versuch es in *N* Sek. wieder – und sieh vorher mit /mark muenzhaus verlauf nach.“ Das gilt für jeden Entwurf, nicht nur für denselben. Danach bucht ein zweiter Klick mit demselben Wappen nichts doppelt und antwortet, dass es schon eingetragen ist („nichts gebucht“). Sieh trotzdem mit `/mark muenzhaus verlauf` nach, ob der Betrag abgegangen ist.

## Stadtkasse und Steuer

Die Stadtkasse füllt sich aus Gebühren und Einzahlungen. Aus ihr zahlt die Stadt jede Woche ihre [Grundsteuer](/wiki/grundsteuer) (Vorgabe: 50 Mark je belegter Zelle). Hat die Stadt Steuerschuld, kann niemand aus der Kasse abheben, und die Stadt bietet keine neuen Grundstücke an – einzahlen geht immer. Der Besitzer begleicht die Schuld mit `/steuer zahlen`.

## Umbenennen

Eine Freistadt umzubenennen kostet (Vorgabe: 25.000 Mark vom Konto des Besitzers). Der neue Name wird vor dem Bezahlen noch einmal angezeigt.

## Bündnisse

Freistädte können sich zu einem **Bündnis** zusammenschließen. Gegründet wird es vom Besitzer einer Stadt: Er steht in seiner Stadt und tippt `/buendnis gruenden <Name>`. Die Antwort nennt zuerst die Gebühr (Vorgabe: 50.000 Mark vom Konto des Besitzers); gegründet und bezahlt wird erst mit `/buendnis gruenden <Name> bestaetigen`. Seine Stadt führt das Bündnis.

Die führende Stadt lädt andere Städte ein (`/buendnis einladen <Stadt>`). Deren Besitzer nimmt in seiner Stadt mit `/buendnis annehmen` an oder lehnt mit `/buendnis ablehnen` ab – die Tab-Taste schlägt dabei die Bündnisse vor, die deine Stadt eingeladen haben. Eine Einladung gilt sieben Tage (stellt das Team ein) und übersteht einen Neustart; wechselt deine Stadt in der Zeit den Besitzer, gilt sie für den neuen. Jede Stadt ist höchstens in einem Bündnis, und ein Bündnis hat höchstens fünf Städte.

Mit `/buendnis austreten bestaetigen` verlässt eine Stadt das Bündnis; geht die führende Stadt, führt die nächstälteste. Die führende Stadt kann das Bündnis umbenennen (`/buendnis umbenennen <Name> bestaetigen`, Vorgabe: 10.000 Mark), die Führung abgeben (`/buendnis fuehrung <Stadt>`) oder das Bündnis auflösen (`/buendnis aufloesen bestaetigen`). Ohne `bestaetigen` sagen diese Befehle nur, was geschehen würde. Endet oder verfällt eine Stadt, tritt sie aus.

Alle Bürger der Mitgliedsstädte schreiben im **Bündnis-Chat**: `/buendnis chat <Text>` – oder `/buendnis chat` allein, dann geht jede Chatzeile ins Bündnis, bis du es wieder tippst. Wer sich abmeldet, schreibt danach wieder an alle. `/buendnis` zeigt das Bündnis der Stadt, in der du stehst, `/buendnis liste` alle Bündnisse. Beim Ratsherrn deiner Stadt öffnet der Knopf **Bündnis** eine Seite: **Auskunft** zeigt dasselbe wie `/buendnis` im Chat; der Besitzer gibt dort auch den Namen zum **Gründen** bzw. – wenn seine Stadt führt – zum **Umbenennen** in ein Eingabefenster ein (ein Wort aus Buchstaben, Ziffern, `-` und `_`). Danach nennt der Chat die Gebühr und fragt nach, genau wie beim Befehl.

Lädt die führende Stadt dich ein, während du nicht da bist, liegt die Einladung trotzdem bereit: Beim nächsten Betreten des Servers erinnert dich eine Zeile daran – solange die Einladung gilt.

### Die Bündniskasse

Jedes Bündnis hat eine gemeinsame **Bündniskasse**. `/buendnis` zeigt ihren Stand.

- **Aus der Stadtkasse einzahlen:** Der Besitzer einer Mitgliedsstadt steht in seiner Stadt und tippt `/buendnis einzahlen <Betrag>`. Hat die Stadt offene Grundsteuer, geht das nicht – wie beim Abheben.
- **Privat spenden:** Jeder, der in einer Mitgliedsstadt steht, kann mit `/buendnis spenden <Betrag>` von seinem eigenen Konto einzahlen. Mit eigener Steuerschuld geht das nicht. Die Spende zählt für die Stadt, in der du stehst.
- **Auszahlen:** Nur die führende Stadt zahlt aus, und nur in die Stadtkasse einer Mitgliedsstadt: `/buendnis auszahlen <Stadt> <Betrag>` (in der führenden Stadt stehend). Auf ein Spielerkonto geht Geld aus der Bündniskasse nie.
- **Austritt:** Wer austritt (auch durch Aufgabe, Räumung oder Verfall der Stadt), nimmt nichts mit – das Geld bleibt im Bündnis.
- **Auflösung:** Wird das Bündnis aufgelöst (auch wenn die letzte Stadt geht), wird die Kasse auf die Stadtkassen der verbliebenen Mitglieder verteilt – anteilig nach dem, was jede Stadt eingezahlt hat (Spenden zählen für die Stadt, in der gespendet wurde). Der Rest aus dem Abrunden geht an die führende Stadt; hat niemand etwas eingezahlt, wird zu gleichen Teilen verteilt.

### Der Bündnis-Teleporter

Bürger einer Mitgliedsstadt (Besitzer, Mitbauer oder mit eigenem Grundstück) reisen mit `/buendnis reise <Stadt>` in jede Stadt ihres Bündnisses. Es ist derselbe Weg wie `/warp freistadt <Stadt>`: dieselben Reisekosten, und **die Auflagen der Zielstadt gelten auch für Bündnisbürger** – erfüllt die Zielstadt ihre Auflage nicht, kommen nur ihre eigenen Bürger hinein. Verliert eine Stadt ihr letztes vergebenes Grundstück (Rückkauf oder Auflösen), erfährt es ihr Besitzer sofort, wenn er gerade online ist.

## Hinreisen

![Das Nordtor von der Stadtseite: ein hoher Backsteinbau mit rot-schwarzem Rautenmuster und zwei Portalnischen, in der Mitte der Weg hinaus aufs Land.](/statisch/bilder/orte/nordtor.webp)

In jede Freistadt kommst du über das Portal im **Nordtor** (östliche Nische) oder mit `/warp freistadt <name>` (kostet eine kleine Reisegebühr, siehe [Reisen](/wiki/reisen)).

Das Portal bringt dich ins [Ankunftshaus](/wiki/reisen#wo-du-ankommst) auf dem **Ankunftsfeld**. Vor dem Haus schwebt der **Verteiler**: eine Tafel mit allen Freistädten, die einen Teleporter haben (Regeltext und mindestens ein Stadtbürger). Ein Rechtsklick auf die Tafel schickt dir dieselbe Liste in den Chat. Klickst du dort auf einen Namen, reist du mit `/warp freistadt <name>` hin, zu denselben Kosten wie von Hand. Die Tafel wird alle paar Minuten neu gelesen; eine neue Stadt erscheint also nicht sofort. Dieselben Städte zeigt dir Stadtschreiberin Adelheid im Haus; von dort reist du in deine **eigene** Stadt kostenlos.

## Wenn niemand mehr kommt

Eine Freistadt, die sehr lange (Vorgabe: ein Jahr) von niemandem besucht wurde, verfällt. Der Besitzer wird vorher rechtzeitig gewarnt.
