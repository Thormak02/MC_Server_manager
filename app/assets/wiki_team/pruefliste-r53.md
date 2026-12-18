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
