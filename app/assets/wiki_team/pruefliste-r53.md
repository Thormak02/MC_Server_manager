---
titel: Pruefliste Runde 53 - Stallpferd reist mit (R53)
kategorie: Betrieb
---
Fuer den Probeserver nach dem Einspielen der Bahn R53. Ergaenzt die [[probeserver-pruefliste]]. Alle Zahlen sind die Vorgabe der `config.yml`: `stall.ruf-welten` = altfurt, grundstuecke, freistaedte, kornmark, vogtei, stollenberg; `stall.rufen` 50 Mark und 120 s Abklingzeit. OHNE Operatorrechte pruefen - ein Op reist ohne Wartezeit und ohne Reisekosten.

## [R53 R53] Stallpferd reist mit
- [ ] Vorbereitung: ein eigenes Pferd beim Stallmeister, etwas Mark auf dem Konto. In Altfurt `/pferd rufen`, aufsitzen.
- [ ] Im Sattel `/warp kornmark`: VOR der Wartezeit steht "Dein Pferd kommt mit.", 3 s stillhalten. Ankunft: Das Pferd steht neben dir und du sitzt im Sattel; Name, Fell, Abzeichen, Ruestung und Decke wie vorher.
- [ ] `/mark verlauf` nach dieser Reise: nur die Reisekosten, KEIN zweiter Posten "Pferd rufen".
- [ ] 2 s und 10 s nach der Ankunft ist das Pferd noch da (der Weltwechsel schickt es nicht hinterher heim).
- [ ] Leben: Das Pferd vorher Schaden nehmen lassen (z. B. ein Sprung aus 5 Bloecken), dann reisen - es kommt mit denselben Herzen an, nicht geheilt.
- [ ] Abklingzeit: direkt nach der Ankunft `/pferd heim`, dann `/pferd rufen` - Absage "noch erschoepft" mit der Restzeit des ERSTEN Rufs; die Reise setzt keine neue.
- [ ] Im Sattel in eine Welt ohne Pferderuf reisen (z. B. `/warp hochwald` oder Nether): VOR der Wartezeit "Dein Pferd bleibt im Stall - in <Welt> kannst du es nicht rufen.", Ankunft zu Fuss. Zurueck in Altfurt laesst sich das Pferd wieder rufen (nach der Abklingzeit).
- [ ] Im Sattel waehrend der Wartezeit losreiten: Die Reise bricht mit "bewegt" ab, du bleibst im Sattel. (Neu: Abbruch ueber das Fahrzeug. Bricht nichts ab und du wirst nach 3 s im Galopp teleportiert, ist das ein Fehler - melden.)
- [ ] Im Sattel `/zurueck`, `/tpaccept` (Anfrage an einen Spieler in Kornmark) und `/zuhause` in derselben Welt: Das Pferd kommt jeweils mit.
- [ ] `/zurueck` nach einer Reise im Sattel: Man landet am Boden neben der alten Stelle, nicht "kein Platz zum Stehen".
- [ ] Ziel ohne Platz fuer ein Pferd (Heimatpunkt in einem 1x2-Gang oder unter Wasser): Ankunft zu Fuss, Chat "Dein Pferd ist im Stall - rufe es mit /pferd rufen."; `/pferd rufen` an freier Stelle geht.
- [ ] Fremde Reittiere: auf einem wilden oder fremden gezaehmten Pferd, Esel, Kamel, Schwein (mit Karottenangel), Strider und im Boot `/warp kornmark` - sofort die Absage "Steig erst ab - mitreisen kann nur dein eigenes Pferd aus dem Stall.", keine Wartezeit, nichts abgebucht.
- [ ] Kampf: einen Zombie schlagen, 5 s spaeter (ohne in der Wartezeit Schaden zu nehmen) im Sattel `/warp kornmark` - das Pferd kommt mit. Die Kampfsperre gilt nur fuer einen NEUEN Ruf (`/pferd rufen` direkt nach dem Treffer: Absage "im Kampf").
- [ ] Teleport abgelehnt (z. B. ein Anti-Cheat oder ein anderes Plugin sagt den Teleport ab): Absage "Die Reise hat nicht geklappt", danach steht das Pferd wieder neben dir am Start und du sitzt auf - oder "Dein Pferd ist im Stall - rufe es mit /pferd rufen."
- [ ] Waehrend des Sprungs ausloggen: Beim naechsten Login ist kein Pferd draussen, `/pferd rufen` geht; kein zweites Pferd in der Welt.
- [ ] Drachenflug im Sattel (Drachenwart): "Dein Pferd kommt mit.", geflogen wird ohne Pferd, nach der Landung steht es neben dir und du sitzt auf.
- [ ] Tor im Sattel (z. B. Westtor nach Vogtei): in den Torquader reiten und darin weiterreiten - die Wartezeit bricht NICHT ab, und das Pferd kommt mit. Aus dem Quader hinaus reiten: Abbruch "bewegt". Loest der Quader im Sattel gar nicht aus (die Torwache hoert auf Schritte), notieren und melden - dann geht das Tor nur zu Fuss.
- [ ] Haustier: reist wie bisher und ist nach dem Weltwechsel einen Takt spaeter wieder da.
- [ ] Serverprotokoll nach allen Punkten: keine Warnung "Pferd von ... kam nach der Reise nicht" und keine Ausnahme aus `Reise` oder `Begleiterwache`.

## [R54 M54] Meldungen erledigen
- [ ] Zwei Teammitglieder mit gleicher Rolle (z. B. zwei Moderatoren): A nimmt eine Meldung mit `/meldung <nr> annehmen`, B tippt `/meldung <nr> abweisen` (oder `abschliessen`): Es geht durch, die Meldung steht als abgewiesen/abgeschlossen da, der Melder bekommt Bescheid. Die frueheren Absage "hat <Name> - kann nur er oder wer ueber ihm steht" darf nicht mehr kommen.
- [ ] Dasselbe mit `zurueckgeben` durch B (oder einen Helfer unter A): "wieder offen", A hat sie nicht mehr. Ohne das Recht `freimarken.meldungen` gibt es den Befehl weiter nicht.
- [ ] Gleichzeitig: A und B tippen im selben Augenblick `/meldung <nr> zurueckgeben` bzw. `abweisen` - einer gewinnt, der andere liest "Meldung <nr> hat schon <Name>" oder "ist schon erledigt"; nichts wird doppelt gebucht.

## [R55 G55] Kleinkram Gegner
- [ ] Ei-Podest beim Start: Testserver, auf dem der Drache im Ende NIE besiegt war. In `gegner.yml` beim Enderdrachen `erstsieg-ei: ausstellen` und `ei-podest: {welt: altfurt, x: <x>, y: <y>, z: <z>}` (der Podestblock ist Luft, darunter Stein). Server starten: im Startbericht steht "Drachenabend <Endwelt>: Ei-Podest altfurt <x> <y> <z> bereit", keine WARNING dazu.
- [ ] Belegt: einen Block auf den Podestplatz setzen, `/freimarken neuladen`. Die Antwort (und das Log) nennt "... Ei-Podest ... NICHT bereit (dort steht <block>, keine Luft) - beim Erstsieg bliebe das Ei am Portal", dazu GENAU EINE WARNING mit "(gegner.yml ei-podest pruefen)". Block weg, neuladen -> wieder "bereit".
- [ ] Kein Traeger: den Block UNTER dem Podestplatz entfernen (Luft) oder durch Wasser ersetzen, `/freimarken neuladen` -> "NICHT bereit (darunter air - das Ei fiele)" bzw. "darunter water" plus WARNING. Traeger zuruecksetzen, neuladen -> "bereit".
- [ ] Welt fehlt (nicht eigens herbeifuehren, nur falls die Podestwelt beim Start nicht geladen ist): die Zeile lautet "... - Welt <name> nicht geladen, geprueft wird beim Erstsieg" und es gibt KEINE WARNING.
- [ ] Ohne Zeile: mit `erstsieg-ei: bezwinger` (ab Werk) oder nach einem ersten Sieg erscheint keine Ei-Podest-Zeile.
- [ ] Zweiter Drache: `wecken: [abend, ritual]`, im Fenster des Drachenabends den ersten Drachen mit weniger als 70 % Spielerschaden besiegen (Topf verfallen) -> `/termine` sagt "heute vorbei". Per Kristallritual einen zweiten Drachen rufen -> `/termine` "laeuft". Dann verlassen ALLE das Ende; nach 1 Minute und noch einmal nach 3 Minuten zeigen `/termine` und die Drachenwartin weiter "laeuft" (frueher kippte es auf "heute vorbei"). Zurueck im Ende ist der Drache da.
- [ ] Gegenprobe: den zweiten Drachen besiegen (er stirbt mit Animation) -> "heute vorbei"; alle verlassen das Ende -> bleibt "heute vorbei".
- [ ] Ueberfall-Satz, nur Sichtpruefung: In der `sprache-vorlage.yml` lautet `ueberfall.ohne-wertung` "Das Dorf ist gerettet - dieser Ueberfall wurde unterwegs unterbrochen (etwa durch einen Neustart) und zaehlt nicht fuer Titel und Beute." Live nicht nachstellen.

## [R55 A55] Aura-Partikel
- [ ] Vorbereitung: 5 Goldmark auf dem Konto, Spieler OHNE Operatorrechte in Altfurt (eine Welt aus `muenzhaus.kosmetik.laufspur.welten`). Beim Start steht im Protokoll "Kosmetik: Pfeil-, Flug-, Reitspur und Aura angemeldet." und in der Betriebszeile "Aura alle 10 Ticks mit 4 Partikeln nach 1000 ms Stillstand".
- [ ] Kaufen: `/mark muenzhaus kosmetik` zeigt im Chat "Aura (im Stand):" mit "Funkenkranz fuer 5 Goldmark"; im Kosmetik-Menue steht die Art mit Leuchtstaub als Bild. `/mark muenzhaus kaufen aura-funken` und bestaetigen: 5 Goldmark weg, Posten im Besitz.
- [ ] Waehlen: `/mark muenzhaus tragen aura-funken` (oder im Menue anlegen). Eine Laufspur daneben angelegt lassen - beide gehen zusammen.
- [ ] Still stehen: nach etwa einer Sekunde erscheinen vier Funken im Kreis um den Rumpf (Hoehe Brust, etwa ein halber Block Abstand) und drehen sich langsam weiter, solange du stehst. Den Kopf drehen oder schleichen auf der Stelle stoert sie nicht.
- [ ] Gehen: Die Aura hoert sofort auf, hinter dir zieht die Laufspur. Bleib stehen: erst nach etwa einer Sekunde wieder die Aura, nie beides gleichzeitig.
- [ ] Reiten: auf einem Pferd still stehen - keine Aura (mit Reitspur: die Reitspur). Absteigen und stehen bleiben: nach etwa einer Sekunde die Aura.
- [ ] Gleiten mit Elytren: keine Aura (mit Flugspur: die Flugspur). Landen und stehen: die Aura kommt wieder.
- [ ] Unsichtbar (Trank), Zuschauermodus, versteckt (Vanish-Plugin) und in einer Welt ausserhalb der Liste (z. B. Hochwald, Nether): keine Aura.
- [ ] Ein zweiter Spieler daneben (bis 32 Bloecke) sieht die Aura; wer den Traeger nicht sieht (versteckt), sieht sie auch nicht.
- [ ] Ablegen: `/mark muenzhaus ablegen aura-funken` - die Aura ist sofort weg; erneut tragen bringt sie zurueck.
- [ ] Neuladen mit falschem Wert: in der Server-config `muenzhaus.kosmetik.aura.takt-ticks: 0` setzen, `/freimarken neuladen`: Klage "muenzhaus.kosmetik.aura.takt-ticks ist 0 - erwartet wird eine ganze Zahl von 1 bis 20 Ticks", es gilt weiter 10. Ebenso `stillstand-ms: 20000` (Klage, 0 bis 10000). Danach die Werte zurueck und neuladen: keine Klage, und die Neuladen-Zeilen nennen geaenderte Aurawerte (z. B. `aura.anzahl: 4 -> 6`).
- [ ] Bestandsserver: Nach dem Update traegt der Manager beim Start `muenzhaus.kosmetik.aura` und den Posten `aura-funken` samt Kommentar in die vorhandene config.yml ein (Konsole "config.yml: ... neue Schluessel aus der Vorgabe"). Fehlen sie trotzdem (Manager kannte das alte Jar nicht): keine Klage, es gilt die Vorgabe; der Vorgabe-Abgleich nennt `muenzhaus.kosmetik.aura.*`, der Hinweis "Die Vorgabe kennt 1 Posten, die in der config fehlen: aura-funken" den Posten - je einmal.
- [ ] Last: mit mehreren Spielern mit Aura im Stand keine merkbare Tick-Zeit (`/mspt` oder Spark); im Protokoll keine Zeile "Eine aura liess sich nicht zeichnen".

## [R55 K55] Verwaltungszeile
- [ ] Mit Verwaltungsrecht `/freimarken` tippen: Die letzte Zeile nennt `blockbuch zurueck <radius> <minuten> (bei <welt> <x> <y> <z> (bestaetigen (<spieler>)))` - `bestaetigen` steht erst hinter `bei <welt> <x> <y> <z>`, wie der Befehl es wirklich nimmt.
