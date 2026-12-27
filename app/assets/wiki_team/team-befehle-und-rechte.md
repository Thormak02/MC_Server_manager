titel: Team-Befehle und Rechte
kategorie: Moderation
---
Quelle: `plugin.yml` und `config.yml` (Abschnitt `team`) des Freimarken-Plugins. Alle Team-Rechte stehen ab Werk auf **op**; vergeben werden sie im Spiel ueber Teamrollen (`/team`), nicht ueber einen Rechte-Plugin.

## Rollen (Abschnitt team.rollen)
Die Rollen sind eine **Liste in der config.yml**, keine festen Rollen im Programm. Ab Werk: **helfer, moderator, verwalter, eventleiter** (und weitere aus der Vorlage). Ein Spieler kann mehrere Rollen haben; seine Rechte sind die Vereinigung.

- `/team` - Team und Rollen ansehen (Recht `freimarken.team`)
- `/team rollen` - welche Rollen es gibt
- `/team gib <spieler> <rolle>` / `/team nimm <spieler> <rolle>` - Recht `freimarken.team.vergeben`. **Riegel:** Eine Rolle vergibt nur, wer jedes ihrer Rechte selbst hat. Ein Moderator kann also keinen Verwalter machen.
- Den ersten Verwalter setzt ein Operator oder die Konsole ein; die Rolle verwalter hat `team.vergeben` und kann die uebrigen ernennen.
- Der Abschnitt `team` wird **nur beim Start gelesen** - Rollen aendern braucht einen Neustart.
- **Neue Rechte kommen nicht von selbst.** Eine bestehende Server-`config.yml` mit eigenem `team.rollen` bekommt Rechte, die das Programm einer Rolle neu mitgibt (zuletzt `auftrag.schlichten` fuer moderator und verwalter, Merge 16), **nicht**: Bukkit ersetzt Listen, es mischt sie nicht. Nachtragen in der config unter `rechte:` der Rolle (`/team` aendert keine Rollenrechte, nur wer welche Rolle hat). Dasselbe gilt fuer `werbung.verwalten` bei moderator und verwalter und fuer `blockbuch.zurueck` beim verwalter (seit 12.12.): die Vorgabe hat es, eine aeltere eigene `team.rollen` nicht. Nur wenn das `team:` ganz fehlt, gilt die Programmvorgabe.
- **Rollen-Hinweis im Protokoll (seit Merge 17):** Beim Start und beim Neuladen meldet das Protokoll je Rolle die Rechte, die eine eigene `team.rollen` gegenueber der Vorgabe nicht hat, als Listenzeilen zum Kopieren unter `rechte:`. Das Programm schreibt nichts in die Datei; verglichen werden nur Rollen, die in der Vorgabe und in der eigenen `team.rollen` stehen.
- **Tab-Vorschlaege von `/meldung`:** immer die 20 neuesten offenen Nummern, unabhaengig von `zeilen-je-seite`; die Liste `/meldung` zeigt `zeilen-je-seite` Zeilen, aelteste zuerst.

## Befehle und Rechte

| Befehl | Recht | Wozu |
|---|---|---|
| `/meldung` | `freimarken.meldungen` | Offene Meldungen ansehen, annehmen, zurueckgeben, abschliessen, abweisen |
| `/bugreport` | `freimarken.bugreport` (jeder) | Fehler im Spiel melden; bearbeitet im Manager unter Fehlerberichte |
| `/strafe stumm`, `/strafe rauswurf`, `/strafe bann` | `freimarken.strafen.stumm`, `.rauswurf`, `.bann` | Strafen mit Dauer und Grund |
| `/strafe aufheben <nummer> <grund>` | `freimarken.strafen.aufheben` | Strafe zuruecknehmen |
| `/strafe verlauf <spieler>` | (wie oben) | Vorstrafen eines Spielers |
| `/zweitkonten <spieler>` | `freimarken.zweitkonten` | Konten mit gemeinsamer Adresse (Hinweis, kein Beweis); dasselbe Recht bekommt den Hinweis beim Beitritt |
| - | `freimarken.meldungen` | liest auch den Hinweis der Werbebremse |
| - | `freimarken.strafen.dauerhaft` | Dauerhaft oder laenger als die Hoechstdauer strafen |
| - | `freimarken.strafen.team` | Teammitglieder strafen |
| `/einsehen` | `freimarken.einsehen` | In fremde Behaelter sehen, ohne etwas zu nehmen |
| `/freimarken blockbuch` | `freimarken.blockbuch` | Wer wann wo was getan hat |
| `/freimarken blockbuch zurueck <radius> <minuten> [bei <welt> <x> <y> <z> [bestaetigen [<spieler>]]]` | `freimarken.blockbuch.zurueck` | Zuruecksetzen auf einen frueheren Stand (mit `bei <welt> <x> <y> <z>` an einem anderen Ort, auch von der Konsole; `bestaetigen` gibt es nur dahinter) - ab Werk nur Rolle **verwalter** (und op), nicht moderator (seit 12.12.) |
| `/freimarken welt`, `parzelle <x> <z>`, `neuladen`, `messstelle`, `farben`, `boden <x> <z> [ok]`, `figuren neu`, `chronik` | `freimarken.verwalten` | Welt nachsehen, zu einer Parzelle, Einstellungen neu laden, Farbpalette der Sprachdatei mit Probe zeigen (farben), Boden nach einem abgebrochenen Auftrennen nachziehen (boden, siehe [[ungewiss-faelle]]), Figuren neu setzen |
| `/freimarken besitz uebertragen <x> <z> <spieler>`, `besitz freigeben <x> <z> bestaetigen` | `freimarken.besitz` | Besitz uebertragen oder freigeben |
| `/freimarken geld`, `goldgeld <spieler> <betrag>` | Verwaltungszweig von `/freimarken` | Kontokorrektur - nur nach Absprache mit dem Super-Admin; jede Buchung steht im Buchungsbuch |
| `/bundesprojekt` (neu, beschreibung, schliessen, gebaut) | `freimarken.bundesprojekt.verwalten` | Bundesprojekte; Schliessen zahlt jedem Spender alles zurueck |
| `/werbung entfernen <nr>` | `freimarken.werbung.verwalten` | Anstoessige Aushangzeile entfernen (ohne Erstattung) |
| `/termine` (anlegen, verschieben, absagen) | `freimarken.termine.leiten` | Termine des Teams; Preise mit `freimarken.termine.preis` |
| `/funde liste`, Funde zuruecksetzen | `freimarken.funde.verwalten` | Fundstuecke in Altfurt |
| `/jagd liste`, neu ziehen, Lauf zuruecksetzen | `freimarken.jagd.verwalten` | Schnitzeljagd |
| Rennzeiten zuruecksetzen | `freimarken.rennen.verwalten` | Rennen |
| `/portal` | `freimarken.portal` | Tore in den Torhaeusern Altfurts setzen und entfernen |
| - | `freimarken.spielzeit.andere` | Spielzeit anderer sehen |
| - | `freimarken.bauen.ueberall` | Auf jeder Parzelle bauen (nur fuer Bauarbeiten vergeben) |
| - | `freimarken.reisekosten.frei`, `freimarken.sofort` | Reisen ohne Kosten / ohne Wartezeit |
| Spendenverwalter, Seite **Antraege** | `freimarken.gedenken.verwalten` (op) | Gedenktafel-Antraege freigeben, ablehnen, stehende Tafeln entfernen, siehe "Gedenk-Antraege bearbeiten" |
| `/auftrag streitfaelle`, `/auftrag entfernen <nr> <grund...>`, `/auftrag entscheiden <nr> nehmer\|geber\|teilen <prozent> [vermerk]` | `freimarken.auftrag.schlichten` (op; Rollen **moderator** und **verwalter**, nicht helfer) | Streit um Dienstauftraege entscheiden (Dienste sind noch nicht spielbar); `entfernen` nimmt seit Merge 21 einen OFFENEN Auftrag vom Brett (Rest zurueck an den Geber, Gebuehr nicht), seit Merge 22 auch einen angenommenen Dienst (Belohnung zurueck an den Geber; ein Teammitglied, das selbst Geber oder Nehmer ist, bekommt "betrifft dich selbst", die Konsole darf), siehe "Moderation - Ablauf und Faelle" |
| Spendenverwalter, Seite **Antraege**, Statuen | `freimarken.gedenken.verwalten` (op) | Auch Statuen-Antraege freigeben und ablehnen, stehende Statuen entfernen, siehe "Gedenk-Antraege bearbeiten" |
| Stadtmenue, Seite **Ratsherr** | nur der Besitzer der Stadt | Ratsherr hierher, abschalten, zeigen; das Team stellt nur die Vorgabe (`ratsherr`), siehe "Moderation - Ablauf und Faelle" |
| `/haus raeumen <haus> <grund>` | `freimarken.haus.raeumen` (op) | Ein vermietetes Haus sofort raeumen: die Kaution verfaellt, die offene Miete wird Hausschuld, der Mieter liest den Grund |
| (nur Konsole) | `freimarken.freischaltung` | Bezahlte Shop-Bestellungen freischalten - macht der Manager-Takt |
| `/shop loesen <x> <y> <z>`, dann `... bestaetigen` | `freimarken.verwalten` (op) | Kistenshop loesen, dessen Kiste nicht mehr erreichbar ist (Hinweis im Serverprotokoll: "Shopabbau ... /shop loesen x y z"). Stelle = Schild oder Kiste, in der eigenen Welt. Erreichbare Kiste: normaler Abbau, Inhalt ins Abholfach des Besitzers. Fehlende Kiste: Eintraege geloescht, kein Inhalt (nicht nachweisbar); Besitzer, Ware, Preise im Serverprotokoll |

## Rechte fuer alle Spieler (kein Team-Recht)
Diese Rechte stehen ab Werk auf **true** - jeder darf, bedient wird am Ort per Menue:

| Recht | Wo | Befehl |
|---|---|---|
| `freimarken.wappen` | Wappenmeister Hartmut (Menue `wappenrolle`) | keiner |
| `freimarken.auftrag` | Kontorschreiber Anselm (Menue `auftragsbrett`) | keiner |
| `freimarken.haus` | Hausverwalter Meinhard (Menue `haus`) und Tuerschild | `/haus` als Rueckfall (liste, mieten, zahlen, kuendigen, gast, heim) |
| `freimarken.pferd` | Stallmeister Ulrich (Menue `gestuet`, Knopf Pferd rufen) | `/pferd`, `/pferd rufen`, `/pferd heim` |
| `freimarken.mitglied` | eigener Mitgliedsstand | `/mitglied`, `/mitglied abzeichen an\|aus`, `/mitglied tafel an\|aus` |
| `freimarken.freistadt` | Stadtmenue der Freistadt, in der man steht | `/freistadt` ohne Argument (Besitzer-Taten laufen ueber Besitz und Kassenrecht) |
| `freimarken.ueberfall` | Seite Ueberfaelle im Chat (dieselbe wie beim Jaeger im Forsttor) | `/ueberfall` (Welten, Regeln, eigener Dorfretter-Stand; nur lesen) |
| `freimarken.lockmittel` | Lockmittelhaendler Hagen im Forsttor (Menue `lockmittel`, siehe [[altfurt-pflege]]) | `/lockmittel` (Preisliste), `/lockmittel kaufen <art> <preis>` (der Ja-Knopf tippt genau das; ein geaenderter Preis bucht nicht) |
| `freimarken.vorrat.nutzen` | Vorratshaendler Wendelin (Menue `vorrat`) | `/vorrat`, `/vorrat kaufen <ware> [bestaetigen [preis [ladungen]]]`, `/vorrat feuerwerk`, `/vorrat ausruf [text]`, `/vorrat konfetti [an\|aus]` |
| `freimarken.auktion.nutzen` | Auktionator Hinrich im Kaufmannskontor (Menue `auktion`, siehe [[altfurt-pflege]]) | `/auktion`, `/auktion liste [seite]`, `/auktion einstellen <stunden> [startgebot [sofortkauf]]`, `/auktion bieten <nr> [betrag]`, `/auktion zurueckziehen <nr>` |
| `freimarken.buendnis` | Ratsherr der eigenen Stadt, Knopf Buendnis (Auskunft; Besitzer: Name zum Gruenden/Umbenennen per Eingabefenster, danach die Rueckfrage im Chat) | `/buendnis` (liste, gruenden, umbenennen, einladen, annehmen, ablehnen, austreten, aufloesen, fuehrung, chat, kasse, einzahlen, spenden, auszahlen, reise); einzahlen = aus der Stadtkasse (nur Besitzer, Stadtsteuerschuld sperrt), spenden = privat (eigene Steuerschuld sperrt), auszahlen nur die fuehrende Stadt in eine Mitgliedsstadtkasse; reise = derselbe Weg wie `/warp freistadt` mit der Auflage der Zielstadt und braucht zusaetzlich `freimarken.reisen`; der eigentliche Riegel ist der Besitz der Stadt, Einladen/Umbenennen/Aufloesen/Fuehrung nur die fuehrende Stadt; Gruenden, Umbenennen, Austreten und Aufloesen erst mit `bestaetigen` |
| `freimarken.heirat` | Menue `trauung` (gebaut; eine Figur mit `menue: trauung` steht noch aus) | `/heirat` (antrag, annehmen, ablehnen, trauung [bestaetigen <anteil>], scheidung [bestaetigen <preis> \| zuruecknehmen], zuhause [setzen]) |
| `freimarken.beruf` | Zunftmeister Ludwig, Meisterbuch (Fertigkeitsstufe auf der Berufseite) | `/fertigkeiten` oder `/beruf fertigkeiten` - Erfahrung, Stufe und freie Faehigkeiten je Grundberuf |
| `freimarken.wiki` | Hauptmenue, Knopf Das Wiki | `/wiki [thema]` (`/hilfe` ist das Mini-Wiki, `/hilfe befehle` die Befehlsliste) |
| `freimarken.hochwald` | im Hochwald am Standort (kein Menue) | `/hochwald` (Feld ansehen, Grenze leuchtet), `/hochwald sichern`, `/hochwald liste`, `/hochwald aufgeben [bestaetigen]` - ohne Erstattung |

Nimmt man einem Spieler eines davon, verliert er genau diese Funktion; die Sperre bei Steuerschuld gilt unabhaengig davon.

Die genaue Zuordnung Rolle -> Rechte steht im Manager unter Freimarken -> Spieler -> **Moderation** (Abschnitt team). Wer dort etwas aendert: Neustart noetig.
