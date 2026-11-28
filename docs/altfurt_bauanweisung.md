# Altfurt — Bauanweisung

Stand 28.11.2026

**Auftrag:** Baue Altfurt neu, von Hand, auf einer leeren Flachwelt. Was heute dort
steht, kommt weg. Diese Anweisung gilt gleichermaßen für ein Bauteam aus Menschen,
für ein Modell, das den Bau ausführt, und für einen Weltgenerator — sie ist
vollständig, du brauchst nichts weiter zu kennen.

**Altfurt ist ein Spawn, kein Wohnort.** Hier wohnt niemand: Jeder kommt an, erledigt
etwas und geht in eine andere Welt. Enge ist darum keine Schwäche, sondern das Maß —
kurze Wege, alles auffindbar. Gebaut wird nicht eine Stadt, in der man lebt, sondern
ein **Ankunfts- und Verteilort**, der aussieht wie eine Stadt.

Die Anweisung trennt **Pflicht von Freiheit**: Wo eine Zahl steht, verlangt das Plugin
sie — wird sie verfehlt, nimmt der Server das Gebaute nicht an. Alles andere
entscheidet, wer baut.

---

## 1. Der Rahmen

Gebaut wird in der Welt `altfurt`. Sie ist eine **Flachwelt ohne Gelände** — kein
Hügel, kein Wasser, keine Höhle. Was dasteht, hat jemand gesetzt.

| Vorgabe | Wert | Woran es hängt |
| --- | --- | --- |
| Welt | `altfurt` | `reisen.ankunftswelt` — jeder Spieler kommt hier an |
| Art | `flach` | kein Generator, keine Landschaft |
| Boden | y **−61** | gemessen; der erste freie Block ist y **−60** |
| Weltgrenze | `kante: 1600` | **nutzbar −800 bis +799** auf beiden Achsen |
| Stadt | **−400 bis +400** | Mauer, Gassen, der Bundesmarkt, die elf Bauten |
| Umland | der Ring **400 bis 800** | Felder, Wald, Wasser, Wege |
| Bauhöhe | bis y 319 | nach unten ist bei −64 Schluss |

**Was außerhalb der Grenze liegt, verwirft das Plugin.** Eine Ladeneinheit bei x 850
wird beim Start weggelassen, mit einer Klage im Protokoll — niemand käme dort hin.

### Was vorher abzuschalten ist

Heute rechnet das Plugin eine ganze Stadt aus und setzt sie beim Start: Pflaster,
Mauer, die Zeilenhäuser der Quartiere, sechs Platzhalterbauten, vier Torhäuser. Das muss **weg,
bevor gebaut wird**, sonst baut es dem Team in die Arbeit:

1. In `config.yml` unter `welten.altfurt:` die Zeile `kante:` von **800 auf 1600**
   setzen. `kante` ist die **Kantenlänge**, nicht der Radius — 1600 heißt −800 bis
   +799. Die Weltgrenze wird **nie nach innen geschoben**: Was einmal weiter stand,
   bleibt.
2. Unter `bauten:` den Schalter `stadt.bauen` auf **`false`** setzen. Dann rechnet das
   Plugin keine Stadt mehr aus.
3. Unter `bauten.haeuser:` alle Einträge entfernen. Sonst wird jedes Haus beim nächsten
   Start an seiner alten Stelle neu gesetzt.
4. Den Weltordner `altfurt` einmal löschen. Er entsteht beim nächsten Start leer und
   flach.

Diese Einträge werden **nur beim Start gelesen**: Eine Änderung wirkt erst nach einem
Neustart, nicht nach `/freimarken neuladen`.

---

## 2. Die Gestalt

**Nicht viereckig.** Der erste Versuch war eine gerechnete Ringstadt, und der Betreiber
hat sie verworfen: *„wir haben jetzt eine viereckige kleine Siedlung."* Eine Stadt, die
aus Ringen und Rastern entsteht, sieht aus wie ein Modell auf einem Tisch. Altfurt soll
**gewachsen wirken**: krumme Gassen, ungleiche Hausbreiten, Ecken, die nicht aufgehen,
eine Mauer, die einem Ufer folgt statt einem Lineal.

### Wasser — die Pflicht, an der der erste Versuch scheiterte

**Altfurt braucht Wasserflächen.** Das ist keine Zierde, sondern eine Funktion, die im
Programm schon steht:

- **Der Angelwettbewerb ist gebaut** und wertet in **jeder** Welt — nur gab es in
  Altfurt nichts zu angeln. Gebraucht wird Wasser, an dem mehrere Spieler gleichzeitig
  stehen können: ein Hafenbecken, ein Fluss, eine Bucht.
- **Bootsrennen** gehören laut Plan an den Hafen von Altfurt. Dafür braucht es eine
  Strecke, nicht eine Pfütze.
- **Der Hafen** ist ohnehin eines der elf Gebäude. Ohne Wasser davor ist er eine
  Behauptung.

Das Wasser gehört **an die Stadt und nicht nur ins Umland**: Wer angeln will, soll
nicht erst hinauswandern.

### Stadtmauer: ja

Eine **geschlossene** Mauer um die Stadt, mit Toren. Sie ist der Grund, warum die sechs
übrigen Portale in Torhäusern liegen können. Geschlossen heißt: kein Loch, durch das man
neben dem Tor hinausgeht — ein Tor, das man umgehen kann, ist keines. Am Wasser darf die
Mauer zur Kaimauer werden.

### Stadt und Umland

| Zone | Bereich | Was dort steht |
| --- | --- | --- |
| **Stadt** | −400 bis +400 | Mauer, Gassen, der Bundesmarkt, die elf Bauten |
| **Umland** | 400 bis 800 | Felder, Wälder, Wege, Wasser, ein paar Gehöfte |

Das Umland ist **nicht leer und nicht fertig bebaut**. Es soll die Stadt in etwas
stellen: ein Weg, der aus dem Tor führt und irgendwo endet, Äcker, ein Wäldchen, ein
Ufer. Niemand wohnt dort, aber es macht den Unterschied zwischen einer Stadt und einem
Diorama.

### Woran sich der Bau orientiert

Gesucht wurde zuerst eine fertige Karte; zwei kamen in die engere Wahl, und ihre
**Gattung** ist die Vorlage, auch wenn jetzt von Hand gebaut wird:

| Vorbild | Was daran das Maß ist |
| --- | --- |
| **Epic Medieval Kingdom** (2000×2000) | Königreich mit Umland: zwei Burgen, eine **Hafenstadt**, zwei Dörfer — und *„every single building has an interior"* |
| **Hub — Larinor Kingdom** (1000×1000) | 100+ Häuser mit Innenraum, **Häfen mit Schiffen** |

Daraus die drei Maße: **Umland gehört dazu**, **ein Hafen mit Wasser und Schiffen**, und
**jedes Gebäude ist innen begehbar** — keine Fassade mit einer Tür, die in einen Schacht
führt.

### Der Stil

**Mittelalter, Nordeuropa, Hanse.** Der Betreiber dazu: *„ich möchte schon in die
Richtung Mittelalter / Nordeuropa, passend zu meinem eigenen Hanse-Thema."* Also
Backstein und Fachwerk, Staffelgiebel, Ziegeldächer, Speicher am Wasser, Kontore —
**nicht** südländisch, keine hellen Sandsteinpromenaden, keine Fantasy-Türme.

**Der Aufbau folgt Lumia**, dem eingestellten Citybuild-Server von 2014 bis 2018, der
das erklärte Vorbild ist: ein Ankunftsort in der Mitte, ein Einkaufszentrum mit
Mietläden, ein eigener Weg zur Tutorialstadt, ein Sprungparcours. Das Archiv liegt im
Projekt unter `data/lumia-archiv/`. **Zwei Abweichungen:** der Stil — Lumias Spawn war
südländisch, Altfurt ist es nicht — und die Portale. Bei Lumia lagen sie gestaffelt
unter dem Ankunftspunkt; in Altfurt stehen sie am Stadtrand (Abschnitt 7).

---

## 3. Die Gebäude und ihre Aufgabe

**Jedes Haus hat eine Aufgabe im Spiel, nicht nur eine Fassade.** Ein Spieler, der etwas
will, soll wissen, wohin er geht. Darum darf keines der elf fehlen, und keines davon
ist Zierde.

| Gebäude | Wofür der Spieler kommt | Was dort technisch geschieht |
| --- | --- | --- |
| **Bundesratshaus** | Stadtgründung und Verwaltung | `/freistadt gruenden`, Teleporter zu allen Freistädten, Bündnisse |
| **Bürgeramt** | Grundstücke | erste Parzelle, Zusammenlegen, Mitbauer — **und die Annahme der Regeln beim ersten Beitritt** |
| **Markthalle** | Spielerhandel | 48 mietbare Ladeneinheiten, Ladenverzeichnis, Abholfach, Freie Truhe |
| **Zunfthaus** | Berufe | Beruf wählen, Stand ansehen, Jobwand mit privaten Aufträgen |
| **Münzhaus** | Bank | Kontostand, Verlauf, Wechsel Mark ↔ Goldmark, Wechseldeckel sichtbar |
| **Kaufmannskontor** | Aufträge und Auktionen | `/markt`, Suchlauf über alle Läden |
| **Stadtkirche** | Wahrzeichen | keine Funktion — der höchste Bau, als Orientierung |
| **Hafen von Altfurt** | Tor nach Hafenwerder | Portal; Insel nehmen, Bootsrennen, Angelwettbewerbe |
| **Kornpforte** | Tor nach Kornmark | Portal; Farmwelt, Reset-Ankündigung |
| **Forsttor** | Tor zum Hochwald | Portal; Freibau, Sicherung kaufen |
| **Wolkenturm** | Tor nach Wolkenwerder | Portal; Skyblock-Insel nehmen, Inselrangliste |

Die vier letzten sind **gleichzeitig Portale** — mehr dazu in Abschnitt 7.

**Der Bundesmarkt ist kein Haus, sondern der Platz**, auf dem jeder ankommt — so heißt
der Hauptspawn im Plan. An seinem Rand stehen die Theken, an denen der Bund kauft und
verkauft (Abschnitt 6).

**Innen muss begehbar sein.** Ein Haus, dessen Tür in einen leeren Schacht führt, ist
von außen hübsch und von innen ein Fehler: Geschossdecken, eine Stiege, Licht. Was in
jedem Haus stehen soll — Truhen, Werkbänke, ein Tresen — entscheidet das Bauteam; ein
leerer Raum ist keine Lösung.

**Keine Eisentür.** Sie braucht einen Hebel, und ein Haus mit einer Tür, die niemand
aufbekommt, ist schlimmer als eines mit einem Loch in der Wand.

---

## 4. Grundriss

Das Folgende ist **kein Stadtplan, sondern eine Nachbarschaft** — die Stadt selbst ist
krumm und gewachsen. Was die Skizze festhält, ist, was neben was liegen muss:

```
   +---------------------------------------------------------------+
   |  Altfurt                                                      |
   |                                                               |
   |   [ Markthalle ]      [[ BUNDESMARKT ]]                       |
   |   48 Ladeneinheiten   Ankunft; 6-8 Bundestheken am Rand       |
   |                                                               |
   |   [Buergeramt] [Muenzhaus] [Zunfthaus] [Kaufmannskontor]      |
   |                                                               |
   |   [ Bundesratshaus ]            [ Stadtkirche ]               |
   |                                                               |
   |  .............................................................|
   |  : Rand der Stadt - hier und nur hier liegen die Portale     :|
   |  :  [Hafen]  [Kornpforte]  [Forsttor]  [Wolkenturm]  [Tore]  :|
   |  :     |          |            |            |          |     :|
   |  ......|..........|............|............|..........|......|
   +--------|----------|------------|------------|----------|------+
            v          v            v            v          v
                     in die zehn anderen Welten
```

**Drei Dinge müssen so liegen:**

1. Der **Bundesmarkt** ist der Ankunftsort und darum die Mitte; an seinem Rand stehen
   die Theken des Bundes.
2. **Die Markthalle grenzt an ihn** — ein Neuling handelt zuerst.
3. **Jedes Portal liegt am Rand**, damit niemand versehentlich die Welt wechselt.

Alles andere — Form, Größe, Gassen, Reihenfolge — entscheidet, wer baut.

---

## 5. Die Markthalle — 48 Ladeneinheiten

**Die Markthalle ist der einzige Ort, an dem ein Spieler einen Laden aufmachen kann** —
außer in seiner eigenen Freistadt, und die kostet 400.000 Mark plus 25.000 für das
Stadtrecht. Wer handeln will, mietet hier. Die Halle ist darum nicht eine
Sehenswürdigkeit unter mehreren, sondern der belebteste Bau der Stadt.

**48 Einheiten**, einzeln vermietbar. Miete 500 Mark je Tag, Kaution 5.000, Vertrag
sieben Tage; vor der ersten Miete einmalig die Ladenlizenz, 50.000 Mark.

### Was eine Einheit ist

Ein Quader, den das Plugin schützt: Darin baut nur, wer sie gemietet hat. Je Einheit
braucht es

- **Raum für einen Laden**: Der Mieter stellt eine Truhe auf und hängt ein Schild daran.
  Fünf mal fünf Blöcke Grundfläche und fünf Ebenen hoch sind das Maß, mit dem gerechnet
  wurde — eng genug für 48 Stände, weit genug, um sich darin einzurichten.
- **Eine Stelle für die Ladentruhe**, die das Bauteam schon setzt (Kiste, Fass oder
  Redstonetruhe). Sie wird eingemessen und gehört zum Vertrag.
- **Wandfläche für das Schild** neben oder über der Truhe, von außen lesbar.
- **Einen Gang davor**, auf dem zwei Spieler aneinander vorbeikommen.

### Vier Auflagen, an denen es sonst scheitert

1. **Die Truhe muss wirklich dastehen.** Fehlt sie, klagt der Startbericht: *„bei
   −10/−60/−5 steht keine Truhe (dort steht AIR). Der Stand ist nicht benutzbar — ein
   Mieter zahlt Miete und kann nichts hineinlegen."*
2. **Keine zwei Einheiten dürfen sich einen Block teilen.** Tun sie es, werden **beide**
   verworfen — nicht eine. Aneinanderstoßen dürfen sie. Die Trennwand zwischen zwei
   Ständen gehört darum in keinen der beiden Quader — sonst kann ihr Mieter sie abbauen.
3. **Die Truhe muss innerhalb des Quaders liegen.** Eine Truhe hinter der Wand gehört
   nicht zur Einheit.
4. **Der Name** steht im Befehl `/laden mieten <name>` — also nur kleine Buchstaben,
   Ziffern und Striche. `stand-01` bis `stand-48` ist brauchbar, `Stand 1` nicht.

### Dazu in die Halle

- **Die Freie Truhe**: eine Gemeinschaftstruhe, in die jeder legen und aus der jeder
  nehmen darf. Sie gehört an eine sichtbare Stelle im Eingangsbereich, nicht in eine
  Ecke.
- **Das Abholfach**: Wird ein Stand geräumt, wandert der Inhalt der Ladentruhe dorthin
  und wartet beliebig lange. Es braucht keinen Block, aber einen erklärenden Ort — eine
  Theke, an der ein Schild `/laden abholfach` nennt.
- **Das Ladenverzeichnis**: eine Tafel oder Wand, an der `/markt` erklärt wird.

---

## 6. Der Bundesmarkt — Theken nach Warengruppen

Am Rand des Platzes kauft und verkauft der **Bund** selbst: zu festen Preisen, ohne
Verhandlung, immer verfügbar. Für einen Neuling ist das die erste Einnahmequelle — er haut Stein und
verkauft ihn.

**Sechs bis acht Theken, je eine Warengruppe.** Vorschlag der Gruppen; die endgültige
Liste richtet sich nach den eingetragenen Preisen:

| Theke | Was dort gehandelt wird |
| --- | --- |
| Erze und Metalle | Kohle, Eisen, Kupfer, Gold, Diamant, Smaragd |
| Steine und Bausteine | Stein, Granit, Andesit, Sandstein, Ziegel |
| Holz und Forst | die Holzarten, Bretter, Setzlinge |
| Nahrung und Ernte | Weizen, Kartoffeln, Karotten, Fleisch, Fisch |
| Tierisches | Leder, Wolle, Federn, Knochenmehl |
| Nether und End | Quarz, Netherrack, Enderperlen, Chorusfrucht |

**Eine Theke ist kein Raum, sondern eine Wand**: Truhen in einer Reihe, darüber je ein
Schild. Der Spieler läuft die Theke ab und liest die Preise, ohne ein Menü zu öffnen.
Zwischen den Theken gehört Platz — an einer Theke stehen zu Spielzeiten mehrere.

### Wie ein Bundschild aussieht

Das Format kommt von ChestShop und hat **vier Zeilen**:

```
Bund
16
B 100 : S 80
stone
```

| Zeile | Inhalt |
| --- | --- |
| 1 | das Wort **`Bund`** — daran erkennt das Plugin einen Bundstand |
| 2 | die **Anzahl** je Handel (hier 16 Blöcke auf einmal) |
| 3 | die Preise: **`B`** = was der Spieler zahlt, **`S`** = was er bekommt |
| 4 | der **Materialname**, oder `?` — dann liest das Plugin ihn aus der Truhe |

**Eine Preisform und nicht fünf.** `B100:S80` und `b 100 : s 80` sind dasselbe; **`100B`
ist falsch** — erst der Buchstabe, dann die Zahl. Ganze Mark: kein Punkt, kein Komma,
kein `K` oder `M`.

Ein Stand kann **nur ankaufen** (`S 80` allein) oder **nur verkaufen** (`B 100` allein).
Beide Preise auf einem Schild heißt: der Bund handelt in beide Richtungen.

**Zu jedem Schild gehört eine Truhe.** Beim Bund darf sie leer sein — er hat
unbegrenzten Vorrat —, aber sie muss dastehen, sonst ist das Schild kein Stand.

**Die Preise setzt der Betreiber, nicht das Bauteam.** Gebraucht wird die Theke mit
Truhen und beschriebenen Schildern; welche Zahl darauf steht, kann danach noch wandern.

---

## 7. Die zehn Portale

Von Altfurt geht es in **zehn** andere Welten. Vier davon haben ein eigenes Gebäude mit
Bedeutung; die übrigen sechs liegen in **Torhäusern** in der Stadtmauer.

| Ziel | Wo das Portal steht | Was dort wartet |
| --- | --- | --- |
| `hafenwerder` | **Hafen von Altfurt** | Meerinseln, Bootsrennen, Angelwettbewerb |
| `kornmark` | **Kornpforte** | Farmwelt, wird zurückgesetzt |
| `hochwald` | **Forsttor** | Freibau mit kaufbarer Sicherung |
| `wolkenwerder` | **Wolkenturm** | Skyblock-Inseln |
| `marktstadt` | Torhaus | Rasterparzellen — die Hauptbauwelt |
| `freistaedte` | Torhaus | Stadtfelder, eigene Städte |
| `vogtei` | Torhaus | Farmwelt nur für Förderer |
| `stollenberg` | Torhaus | Ressourcenwelt, Bergbau |
| `nether` | Torhaus | Nether |
| `end` | Torhaus | End |

**Die vier Themengebäude sind Häuser und keine Tore** — das Portal steht darin, hinten
im Raum. Wer nach Hafenwerder will, geht in den Hafen und durch das Portal; er sieht
dabei den Bau, der die Welt ankündigt.

**Die sechs übrigen Portale** liegen in Torhäusern der Mauer, je Nische eines. Wie viele
Torhäuser es werden und an welchen Seiten, wählt das Bauteam. Jede Nische ist ein
eigener Durchgang mit einem eigenen Schild — niemand soll raten, wohin er tritt.

### Das Diorama

Hinter jeder Portalscheibe stehen **drei mal drei Blöcke** der Zielwelt, eine Ebene
tief: Hafenwerder Sand und Wasser, Hochwald Holz und Laub, Nether Netherrack, End
Endstein. Das ist keine Zierde, sondern die Auskunft — man sieht, wohin es geht, bevor
man hineingeht.

**Keine Luft hinter der Scheibe.** Ein Loch in der Stadtmauer ist genau das, was die
Mauer verhindern soll.

### Wie ein Portal eingemessen wird

Das Bauteam baut nur den **Rahmen** — Durchgang, Scheibe, Diorama, Schild. Dass daraus
ein wirkendes Tor wird, macht ein Betreiber in drei Schritten:

1. In die eine untere Ecke des Durchgangs stellen: `/portal ecke`
2. In die gegenüberliegende obere Ecke stellen: noch einmal `/portal ecke`
3. `/portal setzen <welt>` — erst jetzt wird aus den zwei Ecken ein Tor

Das Plugin schreibt das Tor dann in `tore.yml`. `/portal liste` zeigt alle,
`/portal entfernen <welt>` nimmt eines weg, `/portal neuladen` liest die Datei neu, ohne
den Server zu stoppen.

**Der Quader ist der begehbare Durchgang**, nicht die Scheibe davor: Wer hineintritt,
reist. Zwei Blöcke breit und drei hoch ist genug; zu groß heißt, dass man versehentlich
reist.

---

## 8. Farben und Baustoffe

Der Bund hat **vier Farben**, und sie wiederholen sich in Schildern, Menüs und
Gebäuden. Ein Spieler soll an der Farbe erkennen, womit er zu tun hat:

| Farbe | Wert | Wofür |
| --- | --- | --- |
| **Bundesrot** | `#8C3431` | Offizielles, Warnungen, Bundesratshaus |
| **Markgold** | `#C6A15B` | Währung, Preise, Münzhaus, Hervorhebung |
| **Forstgrün** | `#395948` | Natur, Hochwald, Kornmark, Bestätigungen |
| **Schiefer** | `#333B40` | Grundton, Hintergrund, Fließtext |

**Im Bau heißt das: wiedererkennbare Baustoffe je Aufgabe.** Welche Blöcke das sind,
entscheidet das Bauteam — aber ein Spieler, der einmal gelernt hat, dass Rot amtlich
ist, soll das Bundesratshaus von weitem erkennen. Gleiches gilt für die
Themengebäude: Der Hafen gehört aus Holz und Stein am Wasser, nicht aus denselben
Ziegeln wie das Münzhaus.

**Keine Bodenplatte aus einem Block.** Eine Flachwelt verleitet dazu, einen
Quadratkilometer Stein zu legen und darauf zu bauen. Gassen, Plätze, Ufer und Wege
brauchen verschiedene Pflaster und verschiedene Höhen — schon ein Block Unterschied
nimmt der Fläche das Tischmodellhafte.

---

## 9. Was zurückzugeben ist

**Ohne eingemessene Zahlen ist das Gebaute für das Plugin unsichtbar.** Eine Markthalle
ohne Koordinaten ist ein schöner Raum, in dem niemand mieten kann. Gebraucht wird:

| Was | Form | Wofür |
| --- | --- | --- |
| **48 Ladeneinheiten** | je `name`, `von` [x,y,z], `bis` [x,y,z], `truhe` [x,y,z] | `laeden.einheiten` in der `config.yml` |
| **10 Portale** | je Zielwelt die zwei Ecken des Durchgangs | zweimal `/portal ecke`, dann `/portal setzen <welt>`, am laufenden Server |
| **Ankunftspunkt** | ein Block auf dem Bundesmarkt | wo jeder Spieler erscheint |
| **Rundgangsstationen** | je Station ein Quader, höchstens 64 × 64 × 64 Blöcke Rauminhalt | `rundgang.stationen` — der Weg für Neulinge |

Beide Ecken sind **eingeschlossen**: `von: [-12, -61, -7]` und `bis: [-8, -57, -3]`
beschreiben einen Raum von fünf mal fünf mal fünf Blöcken.

### Was ausdrücklich frei bleibt

- **Der Grundriss.** Nur die drei Nachbarschaften aus Abschnitt 4 stehen fest; die
  Ordnung drumherum wählt, wer baut — solange die Wege kurz und die Gebäude zu finden
  sind.
- **Größe und Form der Gebäude.** Nur ihre Aufgabe steht fest.
- **Jede Zierde**: Bäume, Brunnen, Laternen, Gassen, Hinterhöfe, Schiffe im Hafen.
- **Wie viele Geschosse** die Markthalle hat, solange 48 Einheiten hineinpassen und
  keine zwei sich einen Block teilen.

### Was später kommt und jetzt Platz braucht

- **Ein Parkour** für Neulinge. Der Bauschritt wartet auf Altfurt — eine Ecke, in der er
  entstehen kann, sollte frei bleiben.
- **Die Rundgangsstationen**: sechs bis zehn Punkte, an denen ein Neuling vorbeikommt
  und etwas erklärt bekommt. Sie liegen an den Gebäuden, brauchen also keinen eigenen
  Ort — aber sie werden eingemessen, wenn die Stadt steht.

### Die Reihenfolge, wenn du nicht weißt, wo anfangen

1. **Die Weltgrenze und die drei Schalter** (Abschnitt 1), dann den Weltordner leeren.
2. **Das Wasser zuerst**: Hafenbecken, Flusslauf oder Bucht festlegen. Es bestimmt, wo
   die Stadt liegt — eine Mauer lässt sich um ein Ufer ziehen, ein Ufer nicht in eine
   fertige Stadt schneiden.
3. **Mauer und Tore**, dem Ufer folgend, nicht dem Lineal.
4. **Der Bundesmarkt** als Ankunftsort mit den Theken an seinem Rand, dann die
   Markthalle daneben.
5. **Die übrigen Bauten**, Gassen dazwischen.
6. **Die vier Themengebäude** am Rand, mit ihren Portalnischen; die sechs
   Torhausnischen in der Mauer.
7. **Das Umland** — Wege aus den Toren, Felder, Wald, Ufer.
8. **Einmessen und zurückgeben** (die Tabelle oben).

---

## Grundlage

Geschrieben am 28.11.2026. Quellen im Projekt:

- `docs/citybuild_plan.md` — Abschnitt 2.1 (die Gebäude und ihre Aufgabe), 2.2 (die vier
  Farben), 7.1 (Markthalle), 7.4 (Kistenshops)
- `TODO.md` — der Richtungswechsel vom 24.11.2026 („Altfurt wird nicht gerechnet"), die
  Sichtung der Kaufmaps, die Spielprobe vom 9.11.2026
- `freimarken/paper/src/main/resources/config.yml` — alle genannten Zahlen und Schlüssel
- `freimarken/core/src/main/java/de/freimarken/kern/Shopschild.java` — das Schildformat
- `data/lumia-archiv/` — das Vorbild für den Aufbau

Entscheidungen aus dem Chat vom 28.11.2026: Stadtmauer ja; Welt auf ±800, Stadt ±400
plus Umland; nicht viereckig, sondern natürlich gewachsen; Orientierung an den beiden
Kaufmap-Kandidaten; 48 Ladeneinheiten; Bundesmarkt nach Warengruppen gebündelt; Portale
an den Themengebäuden, der Rest im Torhaus.
