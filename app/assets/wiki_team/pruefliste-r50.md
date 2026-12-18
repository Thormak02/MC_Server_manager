---
titel: Pruefliste Runde 50 - Orts-Menues Lotterie und Angelwettbewerb (F50)
kategorie: Betrieb
---
Fuer den Probeserver nach dem Einspielen der Bahn F50. Ergaenzt die [[probeserver-pruefliste]]. Die Seiten lesen `lotterie.*` und `wettbewerb.*` der `config.yml` bei jedem Oeffnen; neue Werte wirken nach `/freimarken neuladen` (Figuren ausgenommen, siehe Vorbereitung).

## Vorbereitung (Handarbeit in `data/altfurt/config-altfurt.yml`)
- [ ] Der Fischer Gunther am Hafen bekommt `menue: wettbewerb` (bisher `menue: keins`), in ZWEI Schritten. Schritt 1 (wirkt immer): in der `config.yml` des Servers `figuren.fischer.menue: wettbewerb` setzen, danach `/freimarken figuren neu` oder den Server neu starten. `/freimarken neuladen` liest Figuren NICHT.
- [ ] Schritt 2 (damit es bleibt): denselben Wert in `data/altfurt/config-altfurt.yml` (der Lieferdatei) eintragen. Ein spaeteres Einspielen ueberschreibt den Block `figuren` aus der Lieferdatei. Der Manager spielt die Lieferung nur ein, solange in Altfurt nichts einem Spieler gehoert, und ersetzt dabei die ganze Altfurt-Welt; mit Mietern steht in `data/logs/live-start.log` "nicht eingespielt" - das ist dann erwartet, und Schritt 1 traegt.
- [ ] Der Kontorschreiber Anselm bleibt bei `menue: auftragsbrett` - er bekommt den Knopf **Lotterie**, die Figur wird NICHT umgestellt.
- [ ] Startlauf: keine Zeile "Spielseiten: ..." als Warnung (sonst fehlt `menue auftragsbrett` oder `/wettbewerb`).

## Lotterie beim Kontorschreiber
- [ ] Rechtsklick auf Anselm: Die Liste des Auftragsbretts hat unten einen Knopf **Lotterie** (Papier, neben Einstellen/Schliessen). Auf Seite 2 der Liste ebenso.
- [ ] Knopf: Seite "Die Lotterie" mit drei Eintraegen und **Zurueck** zur Liste.
- [ ] Neuer Tag, noch kein Los gezogen: "Dein naechstes Los ist gratis. Heute gezogen: 0 von 20."
- [ ] Gewinnliste: die fuenf haeufigsten Gewinne mit Menge, am Ende "..." wenn es mehr gibt (Vorgabe: Mark und Gegenstaende, kein Goldmark).
- [ ] **Los ziehen** (Smaragd): Das Fenster schliesst, im Chat steht dieselbe Zeile wie bei `/lotterie ziehen`; Mark oder Gegenstand sind da.
- [ ] Doppelklick und schnelles Mehrfachklicken auf **Los ziehen**: genau EIN Los (Kontostand und `/lotterie` pruefen).
- [ ] Zweites Los: Der Eintrag zeigt den Preis (Vorgabe 500 Mark); mit zu wenig Mark antwortet der Befehl mit der Absage "zu wenig".
- [ ] Voller Rucksack: Absage "kein Platz", das Los ist nicht verbraucht.
- [ ] Tagesgrenze (Vorgabe 20) erreicht: Der Eintrag nennt "alle Lose gezogen", der Knopf **Los ziehen** fehlt.
- [ ] `lotterie.an: false`, neu laden: Der Knopf **Lotterie** auf der Liste ist weg; wieder an, neu laden: wieder da, ohne Neustart.

## Angelwettbewerb am Hafen (nach der Handarbeit oben)
- [ ] Rechtsklick auf Gunther: Seite "Der Angelwettbewerb" mit Fenster, Startgeld/Topf, Anmeldung und Rangliste.
- [ ] Im Fenster (Vorgabe 18:00 bis 19:00 Ortszeit): "laeuft bis 19:00", Knopf **Anmelden** (Angel). Vor dem Fenster: "der naechste beginnt um 18:00", kein Knopf.
- [ ] **Anmelden**: Startgeld abgezogen, Zeile wie bei `/wettbewerb anmelden`; die Fischer-Faehigkeiten ruhen wie nach dem Befehl. Doppelklick meldet nur einmal an.
- [ ] Erneut oeffnen: Statt des Knopfes steht "Du bist dabei - Platz, Punkte". Topf und Teilnehmerzahl stimmen mit `/wettbewerb` ueberein.
- [ ] Rangliste: die ersten drei Plaetze als eine Zeile "1. Anna (12), 2. Bert (7)", leer: "Noch ist niemand dabei."
- [ ] `wettbewerb.an: false`, neu laden: Die Seite sagt "wird gerade nicht gewertet", kein Knopf.

## Rueckfall
- [ ] `/lotterie`, `/lotterie ziehen`, `/wettbewerb`, `/wettbewerb anmelden` laufen unveraendert und zeigen dieselben Zahlen wie die Seiten.

## [R51 E51] Drachenei auf dem Podest (gegner.yml `erstsieg-ei: ausstellen`)
Nur testbar, solange der Drache im Ende NIE besiegt war (erster Sieg; sonst bildet Minecraft kein Ei). Ab Werk gilt `erstsieg-ei: bezwinger`, das Podest ist nicht gesetzt.
- [ ] Vorbereitung: einen Platz waehlen (Vorschlag: ein oeffentlicher Platz in Altfurt, z. B. vor dem Muenzhaus). Der Podestblock selbst ist LUFT, darunter steht ein fester Block (Stein, Saeule, Zaunpfosten, Stufe - kein Wasser, kein Gras, kein Schnee). In `gegner.yml` unter `welten.end.enderdrache`: `erstsieg-ei: ausstellen` und `ei-podest: {welt: altfurt, x: <x>, y: <y>, z: <z>}` (welt = Name unter `welten:` der config.yml), dann `/freimarken neuladen` oder Neustart.
- [ ] Schutz: Ein Klick auf ein Drachenei teleportiert es bis zu 15 Bloecke weit. In Altfurt halten das zwei vorhandene Regeln ab: der Stadtfrieden (`frieden.welten: [altfurt]`) verweigert Spielern ohne `freimarken.bauen.ueberall` jeden Klick auf einen Block (ausser Tueren, Zauntore, Behaelter), und der Spielmodus abenteuer verhindert das Abbauen. Teamler mit `freimarken.bauen.ueberall` koennen es versetzen oder abbauen. Ein Podest ausserhalb des Friedens einzaeunen oder ganz in Glas fassen (vier Seiten und oben).
- [ ] VOR dem Erstsieg mit einer Kreativkopie des Dracheneis pruefen: auf das Podest setzen, ein Spieler OHNE Teamrecht klickt rechts und links -> es bleibt stehen; ein Teamler mit `freimarken.bauen.ueberall` sieht den Sprung. Danach die Kopie (und jedes versprungene Ei) entfernen - der Podestblock muss beim Sieg wieder LUFT sein.
- [ ] Startlauf/Neuladen: keine Klage zu `ei-podest`. `y: -64` wird beklagt ("y (-63 bis 319)"), ebenso `ei-podest` an einer anderen Zeile als dem Enderdrachen ("nur beim Enderdrachen"). Gegenprobe: `ei-podest` weglassen -> Klage "erstsieg-ei: ausstellen ohne gueltiges ei-podest - es gilt vanilla (das Ei bleibt am Portal)." Ein Podest mit `welt: mondwelt` -> Klage "... ist keine Welt unter welten: der config.yml - kein Podest."; ohne `y` -> "fehlt oder ungueltig: y".
- [ ] Erster Drache am Abend gueltig besiegen (>= 70 % Spielerschaden): Auf dem Portal entsteht KEIN Ei; auf dem Podest steht das Drachenei. Log: "Drachenabend: Drachenei des Erstsiegs ausgestellt auf altfurt <x> <y> <z>." Niemand bekommt ein Ei ins Inventar oder Abholfach, keine Zeile "Das Drachenei des ersten Sieges gehoert dir".
- [ ] Die Chronik bekommt wie bisher EINMAL "Erste Bezwingung des Enderdrachen - <Bezwinger>".
- [ ] Das Ei bleibt stehen (faellt nicht), weil ein fester Block darunter ist. Ein Spieler OHNE Teamrecht klickt es rechts und links an: es bleibt stehen (Stadtfrieden), abbauen geht nicht (abenteuer). Das echte Ei nur ansehen, NIE anklicken: es ist das einzige des Servers und kann beim Sprung fallen und als Gegenstand liegen bleiben.
- [ ] Gegenprobe Podest belegt: vor dem Sieg einen Block auf den Podestplatz setzen (Testwelt) -> das Ei entsteht am Portal wie in Minecraft, Log WARNING "Drachenabend: Drachenei des Erstsiegs NICHT ausgestellt auf ... (dort steht <block>, keine Luft) - es bleibt am Portal." Ebenso ohne festen Block darunter ("das Ei fiele") und bei nicht geladener Welt ("Welt ... nicht geladen").
- [ ] Spaeterer Sieg (Drache schon einmal besiegt): kein zweites Ei, weder am Portal noch auf dem Podest.
- [ ] Ungueltiger Sieg (Topf verfallen, unter 70 %): das Ei entsteht am Portal wie in Minecraft, das Podest bleibt leer.

## [R52 H52] Spawner-Wesen nach einer Verwandlung (farmschutz `spawner-ertrag`)
Nur mit `spawner-ertrag` in `farmschutz.regeln` (ab Werk aus).
- [ ] Zombie aus einem Dungeon-Spawner (ausserhalb eines Farmgebiets) ins Wasser fuehren, bis er zum Ertrunkenen wird, dann erschlagen: keine Beute, keine Erfahrung, Meldung wie beim Spawner-Zombie. Vorher gab der Ertrunkene volle Beute (Kupfer, Dreizack).
- [ ] Dasselbe mit einem Zombie aus einem Server-Spawner IM Farmgebiet: der Ertrunkene gibt Beute wie gewohnt.
- [ ] Ein wilder Zombie (nicht aus einem Spawner), der ertrinkt: Beute wie bisher.

## [R52 B52] Drachenabend verfallen
- [ ] Im Fenster den Drachen so besiegen, dass der Spielerschaden UNTER 70 % liegt (z. B. viel mit Betten; der Topf verfaellt). Nach dem Tod (Sterbeanimation abwarten, ca. 10 s): `/termine` zeigt "Drachenabend - heute vorbei: der Drache ist gefallen, der Topf verfallen. Naechster Drachenabend <Samstag in einer Woche>, 20:00, im Ende."; Drachenwartin > Drachenabend: "Heute vorbei - der Drache ist gefallen, der Topf verfallen (unter dem Mindestanteil). Naechster Drachenabend ..."; der Knopf "Drachenabend" auf ihrer Startseite nennt den naechsten Termin. Es erwacht kein zweiter Drache.
- [ ] Gegenprobe Flucht: Drache im Fenster anschlagen, dann verlassen ALLE das Ende (oder sterben), der Drache lebt -> `/termine` und Wartin zeigen weiter "laeuft" ("Der Drachenabend laeuft - bis 21:00. Geh ins Ende!"). Gueltiger Sieg (>= 70 %): weiter "heute schon besiegt". Nach dem Fensterende (21:00) wieder die normale Zeile.
- [ ] Neustart im Fenster nach dem verfallenen Sieg: "heute vorbei" bleibt. Mit `wecken: ritual` (nicht ab Werk): wird danach ein neuer Drache gerufen, zeigt die Zeile nach hoechstens 10 s wieder "laeuft".
