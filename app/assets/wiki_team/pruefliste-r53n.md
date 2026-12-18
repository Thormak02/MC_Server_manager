---
titel: Pruefliste Runde 53 - Zurueckbau nachholen (N53)
kategorie: Betrieb
---
Fuer den Probeserver. Ergaenzt die [[probeserver-pruefliste]]. Geprueft wird `/freimarken boden <x> <z> [ok]` (seit Merge 37, Hintergrund in [[ungewiss-faelle]]): Er zieht die Welt um eine Parzelle der Ablage nach, wenn ein Auftrennen mitten im Zurueckbau abbrach. `<x> <z>` ist die Parzellennummer, wie `/parzelle info` sie zeigt. Recht: `freimarken.verwalten`.

## [R53 N53] Zurueckbau nachholen

### Vorbereitung
- [ ] Testspieler kauft zwei nebeneinanderliegende Parzellen A und B und legt sie zusammen (`/parzelle zusammenlegen <richtung>`, dann die genannte Zeile mit `bestaetigen <x> <z>`).
- [ ] Auf der Fuge zwischen A und B (jetzt Gras) einen Holzturm zwei Bloecke hoch bauen und daneben ein Loch zwei tief graben. Auf A direkt an der Kante zur Fuge einen Block setzen.
- [ ] Team (mit `freimarken.bauen.ueberall`): eine Laterne auf den oeffentlichen Weg neben A stellen.
- [ ] Testspieler trennt auf: `/parzelle auftrennen alles`, dann `/parzelle auftrennen alles bestaetigen <x> <z>`. Bei zwei Feldern laeuft der Zurueckbau im Befehl zu Ende.
- [ ] Abbruch nachstellen (Team, `freimarken.bauen.ueberall`): auf der alten Fuge - jetzt wieder oeffentlicher Weg - ein paar Spalten Glattstein durch Gras ersetzen, einen Holzblock daraufstellen und daneben ein Loch zwei tief graben. So sieht ein abgebrochener Zurueckbau aus.

### Vorschau (ohne Wirkung)
- [ ] `/freimarken boden <xA> <zA>`: vier Zeilen - "Boden um Parzelle x/z: N Spalten passen nicht zur Ablage.", "Betroffen: x .. bis .., z .. bis .. - Weg-Schmuck der Stadt dort wuerde mit geraeumt.", "Dabei verschwinden V Bloecke, F Fehlstellen werden gefuellt.", "Nachziehen mit /freimarken boden x z ok". Der Bereich liegt auf der alten Fuge.
- [ ] In der Welt hat sich nichts geaendert (Gras, Holz und Loch stehen noch). Im Serverprotokoll keine Zeile "Boden um ... nachgezogen".
- [ ] Von der Konsole (vor dem `ok`): `freimarken boden <xA> <zA>` antwortet dort mit derselben Vorschau.
- [ ] `/freimarken boden` und `/freimarken boden <x>` zeigen nur die Benutzung.
- [ ] Ein Spieler ohne `freimarken.verwalten` (auch einer mit nur `freimarken.besitz` oder `freimarken.bauen.ueberall`) kommt an keine Form von `/freimarken boden` heran; es passiert nichts.

### Bestaetigung
- [ ] `/freimarken boden <xA> <zA> ok`: "Boden um Parzelle x/z nachgezogen: N Spalten, M Bloecke gesetzt." - N wie in der Vorschau.
- [ ] Der Weg ist wieder Glattstein mit Mauerkanten, das Holz ist weg, das Loch ist gefuellt.
- [ ] Serverprotokoll: INFO "Boden um <x>/<z> nachgezogen von <Name>: N Spalten, M Bloecke."
- [ ] Gegenrichtung: `/freimarken boden <xB> <zB>` sagt "Weg und Mauer passen zur Ablage - nichts zu tun."

### Nichts auf besessenen Parzellen
- [ ] Der Block auf A an der Kante steht noch, ebenso alles im Inneren von A und B.
- [ ] Die Laterne auf dem intakten Weg steht noch.
- [ ] Neben einer BESTEHENDEN Gruppe (zweiter Spieler, Parzellen C und D zusammengelegt, an A oder B angrenzend): Er legt auf seiner Fuge Steinziegel und stellt eine Truhe darauf. `/freimarken boden` um eine Zelle dieser Gruppe zaehlt diese Spalten nicht; nach `ok` stehen Steinziegel und Truhe.

### Gegenprobe
- [ ] Wo alles passt: Die Vorschau sagt "nichts zu tun"; `ok` dort meldet 0 Spalten und 0 Bloecke, die Welt bleibt.
- [ ] Abgebrochenes Fuellen, die harmlose Haelfte: Nach einem Zusammenlegen ersetzt das Team am Bandende der Fuge ein Mauerstueck (Steinziegel mit Stufe) durch Glattstein mit Luft und legt auf der Fuge selbst ein Stueck Glattstein. Die Vorschau zaehlt nur das Mauerstueck. Nach `ok` ist es wieder Mauer, und der Glattstein auf der Fuge bleibt liegen - die Fuge ist Bauland, dort zieht der Befehl nie nach.
- [ ] Weg-Schmuck: Nennt die Vorschau einen Bereich, in dem die Stadt Schmuck gesetzt hat (anderes Pflaster, Beet, Brunnen), dort KEIN `ok` - von Hand nachbessern.
- Ein echter Abbruch ist von Hand kaum zu treffen: Auch eine Gruppe aus 3 x 3 Feldern ist in rund einer Sekunde zurueckgebaut. Der nachgestellte Abbruch oben genuegt. Wie man nach einem Absturz die betroffenen Felder im Protokoll findet, steht in [[ungewiss-faelle]].
