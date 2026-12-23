titel: Altfurt-Pflege
kategorie: Altfurt-Pflege
---
Altfurt ist die Hauptstadt im Citybuild (Vorbild: der fruehere Lumia-Server, Spawn mit gestaffelten Portalebenen). Die Welt kommt fertig ueber den Installer ([[installer-ablauf]]); im Betrieb wird sie gepflegt, nicht neu gebaut.

## Figuren (Dorfbewohner mit Ortsmenue)
- Stehen in `config.yml` unter `figuren` - der Installer schreibt sie mit den Orten aus dem Bau. Namen, Berufe, Typen und Plauschzeilen sind im Manager unter **Freimarken -> Server -> Betrieb-Einstellungen -> figuren** frei, der Standort (welt, ort) ist gesperrt.
- Statuen und Figuren heissen Friedrich, Wilhelm oder Johann.
- Fehlt eine Figur oder steht sie doppelt: `/freimarken figuren neu` (Recht `freimarken.verwalten`). Die Antwort nennt Anzahl und Klagen.
- Ortsmenues (z. B. Kaemmerer im Muenzhaus fuer das Bankfach, Marktvogt fuer die Werbung): Rechtsklick auf die Figur.

## Fundstuecke
- Eier, Glocken, Turmspitzen; jedes zahlt einmal je Spieler. `/funde liste` zeigt alle mit Ort; Funde eines Spielers zuruecksetzen mit `freimarken.funde.verwalten`.
- Die Stellen traegt der Installer ein; der Abschnitt wird nur beim Start gelesen.

## Schnitzeljagd
- Jede Woche werden zufaellig Stationen gezogen. `/jagd liste`, neu ziehen und einen Lauf zuruecksetzen mit `freimarken.jagd.verwalten`.
- **Die Stationen sind geheim** - nie in oeffentliche Kanaele oder ins Repo.

## Rennen
- Regatta im Hafen, Jump and Run vor dem Osttor und weitere Strecken. Rennzeiten eines Spielers zuruecksetzen mit `freimarken.rennen.verwalten` (z. B. nach einem Abkuerzungs-Fehler).

## Schaeden und Bauarbeiten
- Griefing in Altfurt: Blockbuch ansehen, dann `/freimarken blockbuch zurueck` (siehe [[moderation]]).
- Bauarbeiten nur mit `freimarken.bauen.ueberall` und nur fuer die Dauer der Arbeit vergeben.
- Groessere Umbauten nicht im Spiel, sondern in der Altfurt-Werkzeugkette und per Installer - sonst ueberschreibt das naechste Einspielen die Handarbeit.

## Hauswappen am Haus (seit Merge 18)
Wo ein Haus ein Wappen hat, gilt: **Wappenplatz und Stuetze** (der Block hinter dem Banner) gehoeren zum Haus. Explosion, Kolben, Feuer und Mieter lassen beide stehen; nur das **Team** baut sie ab, und dabei faellt **kein Banner** als Gegenstand. Ein **fremdes Banner ohne Hausmarke** am Platz wird nicht ueberschrieben; es klagt einmal im Protokoll und muss **von Hand entfernt** werden. Der Schutz gilt fuer jedes Wandbanner am Platz, auch fuer ein vom Team selbst aufgehaengtes. Ein neu eingetragenes Wappen haengt sofort an den Haeusern des Mieters. Stand: in `config-altfurt.yml` hat noch kein Haus ein `wappen`, es wirkt also erst nach dem Eintragen der Orte. Probeserver-Punkte stehen in der [[probeserver-pruefliste]].

## Reisen
- `/warp altfurt` und alle Portale/Tore in Altfurt sind kostenlos (Anreiz, die Stadt zu erkunden). `/tpa` und `/zurueck` kosten immer.
- `/weg <ziel>` fuehrt zu den Zielen der Stadt.

## Auktionator (seit H44b, Figur seit X47)
- Die Figur **Auktionator Hinrich** (`figuren.auktionator`, `menue: auktion`) steht im Kaufmannskontor auf dem Auktionspodest hinter dem Tisch und schaut zum Eingang. Rechtsklick oeffnet das Auktionsmenue; `/auktion` bleibt der Rueckfall.
- Abgerechnet wird jede Minute, unabhaengig von der Figur; Ware liegt immer im Abholfach. Ohne Abholfach bleibt das Menue ungemeldet, und die Figur sagt "kommt bald" (Startprotokoll: "Auktionen: kein Abholfach").

## Lockmittel-Haendler (Minibosse, Figur seit X47)
- Die Figur **Lockmittelhaendler Hagen** (`figuren.lockmittelhaendler`, `menue: lockmittel`) steht im Forsttor an der Werkzeugwand vor dem Pfeilmachertisch und schaut zum Eingang. Sie verkauft die Lockmittel aus `gegner.yml` (je Art `lockmittel-preis`, `lockmittel-gegenstand`, `lockmittel-name`); `/lockmittel` bleibt der Rueckfall. Menue und Befehl buchen ueber denselben Kauf (Buchungsgrund `gegner_lockmittel`).
- Laufen die Gegner ohne Kasse oder Zug nicht an, bleibt das Menue ungemeldet, und die Figur sagt "kommt bald".

## Vorratshaendler
- Die Figur **Vorratshaendler Wendelin** steht im Muenzhaus und hat `menue: vorrat` in der Figurenliste (config-altfurt). Das Menue und `/vorrat` fragen dieselbe Kaufregel. Wird die Figur versetzt oder ersetzt, bleibt der Vorrat der Spieler unberuehrt; er haengt am Spieler, nicht an der Figur.
