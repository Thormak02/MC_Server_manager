---
titel: Pruefliste Runde 49 (Farmschutz, Vanilla-Bosse, Ueberfaelle)
kategorie: Betrieb
---
Fuer den Probeserver nach dem Einspielen der Runde 49. Ergaenzt die [[probeserver-pruefliste]]. Alle Zahlen sind die Vorgabe (`config.yml`, `gegner.yml`); die echten Werte stehen im Manager unter **Freimarken -> (Server) -> Farmschutz** bzw. **Gegner**.

## Start
- [ ] Startlauf lesen: Zeile "Farmschutz Pflanzen: ... geschuetzte Arten", keine Klage ueber unbekannte Farmregeln, Blockarten oder Zahlen.
- [ ] `farmschutz.regeln` ab Werk: 20 Namen. Aus sind `herkunft`, `spawner-ertrag` und beim Dorf alles ausser `rabatt`.
- [ ] Manager-Seite **Farmschutz**: Schalter je Regel (an/aus), Liste der Farmgebiete, die Felder darunter. Eine Regel einschalten, speichern, `/freimarken neuladen`: Die Regel wirkt, die Datei ist ausser der Liste unveraendert (Kommentare, Zeilenenden).
- [ ] Farmgebiet anlegen (Name, Welt, zwei Ecken), neu laden: Der Server-Spawner dort erschoepft nie; ausserhalb gilt der Vorrat 64.

## Ertrag nur von Spielerhand (Bahn C)
- [ ] Fallturm mit einem Schlag: keine Beute, keine Erfahrung, kein Lohn, Rauch und Satz.
- [ ] Schwert, Feueraspekt, Flammenpfeil, zahmer Wolf, Spieler-TNT: Ertrag wie vorher.
- [ ] Sattel und aufgehobenes Schwert fallen auch ohne Beute.
- [ ] 40 Tode derselben Art in 32 Bloecken und 10 Minuten: Der Ertrag ruht dort (in einem Farmgebiet nicht).

## Entstehen und Dorf (Bahn D)
- [ ] Eisenfarm (Dorfwehr), Portal-Gold, Shulker-Zucht, Spender-Ei: Es entsteht nichts.
- [ ] Plattform und Netherdach aus gebauten Bloecken: keine natuerlichen Monster.
- [ ] Spawner: nach 64 Wesen erschoepft; Spawner einer Probekammer unberuehrt; Regel `spawner` aus: der Spawner laeuft wieder.
- [ ] Kreischer: Waerter tot, 30 Minuten Ruhe im Umkreis 128.
- [ ] Dorfbewohner-Handel ohne Rabatte; Aufschlag bei schlechtem Ruf bleibt. Altfurt-Figuren und Ortsmenues unveraendert.

## Pflanzen (Bahn E) - Handspur messen
- [ ] Zuckerrohr 3 hoch, das zweite Stueck von Hand: 2 Gegenstaende. Bambus 12 hoch von unten: 12. Chorusbaum an der Basis: alle Stuecke. Reichen 60 Ticks fuer die ganze Kaskade?
- [ ] Beobachter + Kolben am Zuckerrohr: Der Kolben faehrt nicht aus, Rauch und Zeile erscheinen, das Blockbuch bleibt leer.
- [ ] Regel `kolbenernte` aus: Der Kolben bricht, 0 Gegenstaende, auch das Stueck darueber gibt nichts.
- [ ] Wasser ueber reifen Weizen: Das Wasser steht vor dem Feld. Eimer von Hand: dasselbe.
- [ ] Kaktus mit Zaun daneben waechst nicht; Block von Hand neben den Kaktus gesetzt: Der Kaktus bricht und gibt etwas.
- [ ] Spender mit Knochenmehl auf Weizen, Setzling, Gras: Das Mehl bleibt im Spender. Spender in eine Truhe: gibt weiter aus. Knochenmehl von Hand wirkt.
- [ ] Spender mit Schere oder Flasche am Bienenstock: nichts. Spender-Pfeil auf Chorus: nichts.
- [ ] Dorfbewohner mit Feld in Kornmark erntet und pflanzt nicht; Fuchs pflueckt keine Beeren.
- [ ] Sprengung: Creeper am Feld gibt keine Beute; Spieler-TNT erntet wie vorher.
- [ ] Tropenstamm mit Kakao von Hand gefaellt: Schoten fallen. Kolben schiebt den Stuetzblock unter Zuckerrohr: 0 Gegenstaende.
- [ ] Erntesichel, Giesskanne, Erntesegen, Kettenabbau, Stein-Generator, Kolbentuer: wie vorher.
- [ ] Bauhinweis: Kolben neben Zuckerrohr setzen: ein Satz im Chat, beim zweiten Setzen binnen 30 Minuten still.
- [ ] Last: 48 getaktete Kolben in einem Chunk, `/mspt` mit und ohne Farmschutz vergleichen.

## Vanilla-Bosse, Ueberfaelle, Drachenabend (Bahnen A, F, G)
- [ ] Wither nur im Nether; Krater wie Vanilla; das Blockbuch nennt den Erbauer.
- [ ] Topf: Wither, Waerter, Drache 1.300 Mark, Grosser Waechter 300 Mark; Titelleitern 1/10/50.
- [ ] Ueberfall nur in Hochwald, Kornmark, Stollenberg, Vogtei und ohne fremden Besitz im Umkreis 112; sonst abgesagt, die Flasche kommt zurueck (nicht doppelt).
- [ ] `/ueberfall` im Chat: Kopf, je Ueberfallwelt eine Zeile (bereit/ruht/laeuft), Regeln, zuletzt der eigene Dorfretter-Stand (Siege, naechste Titelstufe); dieselben Angaben wie die Seite Ueberfaelle beim Jaeger (Hagen, Forsttor). `/hilfe` nennt den Befehl.
- [ ] Dorfretter-Stand auf der Seite: erst "wird gelesen", beim zweiten Oeffnen Siege und naechste Stufe (nie ein Ruckeln beim Oeffnen).
- [ ] Hoechstens 3 Ueberfaelle: drei laufen lassen, bei einem die Mitte entladen (weit weglaufen); ein vierter wird abgesagt, bis einer endet oder abzieht.
- [ ] Totem nur von Hand: Magier vom Eisengolem erschlagen lassen - kein Totem; selbst erschlagen - Totem.
- [ ] Zweitkonto nur als Opfer: ein zweites Konto derselben Adresse steckt nur Treffer ein - die Beute geht trotzdem nur einmal je Adresse.
- [ ] Farmgebiet als `[x, z]` in der config.yml: Seite Farmschutz im Manager zeigt es, Speichern eines anderen Gebiets laesst es stehen.
- [ ] Drachenabend: zehn Minuten vorher die Ansage im Chat; ein Kristall am Portal tut nichts; ein lebender Drache ausserhalb des Abends hat keinen Topf.
- [ ] Drachenabend: Drache vorher ausserhalb des Abends auf halbes Leben bringen; zum Fensterbeginn ist er wieder voll, ein ehrlicher Sieg zahlt den Topf. Nach einem Tod ohne Topf weckt derselbe Abend keinen zweiten Drachen.
- [ ] Drachenabend (R49b): `/termine` zeigt die Zeile "Drachenabend" mit dem naechsten Termin (Ortszeit); die Drachenwartin hat den Knopf "Drachenabend" (Termin, Topf, Regeln, Zurueck).
- [ ] Erstdrache am Termin: Ansage "der erste Enderdrache lebt noch und wartet im Ende"; erster Sieg am Abend -> Drachenei ins Inventar des Bezwingers (volles Inventar: Abholfach), am Portal kein Ei.
- [ ] Bett, Seelenanker oder selbst gesetzter Endkristall am Drachen im Kampfgebiet: ab Werk (gegner.yml explosionen: vanilla) Schaden wie in Minecraft - Bett und Anker fuer niemanden, ein Endkristall fuer den Zuender (Beitrag im Kampf); mit explosionen: gesperrt am Abend kein Schaden und Hinweis im Chat, ausserhalb des Abends immer Schaden. Heilkristall auf der Saeule: Schaden wie gewohnt, Beitrag (kristall-beitrag) fuer den Zerstoerer.
- [ ] Drachenabend, Drache sitzt auf dem Portal: eigenen Endkristall daneben setzen und mit dem Bogen zuenden - der Zuender steht danach mit Anteil im Kampf (Messung, bisher nur aus dem Bytecode geschlossen).
- [ ] Drachenabend: den Drachen nur mit Betten toeten - der Topf VERFAELLT (Betten zaehlen fuer niemanden, 70-%-Regel); Bloecke um die Explosion gehen im End wie in Minecraft kaputt.
- [ ] Rettungsnetz am Drachen: fuenfmal (netz-hoechstens), dann "kein Netz mehr"; Erfahrung nach Anteil, keine Kugeln am Portal.

## Rand der Vanilla-Bosse (Bahn F49c)
- [ ] Wither bauen (Nether, >128 vom Spawn), Server HART beenden (Prozess beenden), Start: 3 Witherskelettschaedel + 4 Seelensand im Abholfach des Erbauers, Zeile "endete mit dem Server (Absturz)" im Startlauf. Zweiter Start: nichts mehr.
- [ ] Dasselbe mit `/stop`: Erstattung sofort ins Abholfach; der Start danach erstattet NICHT noch einmal.
- [ ] Startlauf: je Welt mit Monument-Auftritt eine Zeile "Monument innerhalb der Grenze (welt): ja/nein ..." - Kornmark und Vogtei lesen und mit `/locate structure monument` vergleichen.
- [ ] Wither unter halbes Leben bringen: einmal im Chat "Wither: Der Wither legt seine Panzerung an - Pfeile prallen ab!".
- [ ] Wither in Hochwald bauen: Satz ohne "mindestens 0 Bloecke". Zweiter eigener Wither: "Du hast schon 1 Wither in der Luft". Dritter Wither im Nether (zwei Spieler): "Hier fliegen schon 2 Wither".
- [ ] Waerter (zweiter Kampf, ohne Topf) ueberwiegend mit Golems/Lava toeten (unter 70 %): kein Topf und KEIN Jaegerlohn 250.
- [ ] Ende nach einem Drachensieg: Endtransitportal betreten -> Reise innerhalb der Grenze; ein Ziel hinter der Grenze bleibt zu (Satz). Ausgangsportal: zu (`end_portal` ab Werk aus - erst pruefen, wohin es fuehrt). Netherportal und Portale in den Farmwelten: weiter zu.
- [ ] Bausteintafel (nur Probe, gegner.yml danach zuruecksetzen): am Enderdrachen `brut: {typ: ruf, wesen: endermite, anzahl: 4, mitte: portal, abstand: 5, bei-phase: [land_on_portal, hover]}` und `feuer: {typ: wurf, geschoss: dragon_fireball, alle-sekunden: 10, reichweite: 60}`, neu laden: keine Klage; Endermiten nur in diesen Phasen am Portal; Drachenfeuerball ohne Blockschaden. `mitte: portal` am Wither: Klage, die Zeile faellt weg.

## Spielerseite
- [ ] Wiki-Seiten Farmschutz, Vanilla-Bosse, Ueberfaelle, Drachenabend oeffnen sich; keine Zusage fuer Kornmark-Monument oder Stollenberg-Dorf.
