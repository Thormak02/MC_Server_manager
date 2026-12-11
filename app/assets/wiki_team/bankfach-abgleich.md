titel: Bankfach-Abgleich bei SEVERE-Zeilen
kategorie: Notfaelle
---
Das Bankfach ist ein Fenster (Schliessfach im Muenzhaus, beim Kaemmerer). Weil ein offenes Fenster Gegenstaende verdoppeln koennte, waehlt das Plugin **im Zweifel Verlust statt Verdopplung** und schreibt dann eine **SEVERE-Zeile** ins Serverprotokoll. Jede solche Zeile braucht einen Abgleich von Hand.

## Die Zeilen und was zu tun ist
| Zeile beginnt mit | Bedeutung | Tun |
|---|---|---|
| `Bankfach <nr> von <spieler>: Inhalt nicht lesbar - Fenster nicht geoeffnet, nichts veraendert.` | Der gespeicherte Inhalt laesst sich nicht lesen | Nichts ist verloren. Fach bleibt zu. Entwickler holen (Zeile + Spieler), dem Spieler Bescheid geben. |
| `... Platz <n> (...) nicht lesbar` | Ein einzelner Platz ist unlesbar | Wie oben - das Fenster oeffnet absichtlich nicht. |
| `... Platz <n> (<typ> x<anzahl>) nicht als Text schreibbar ... - zurueck an den Spieler.` | Ein Stapel liess sich nicht speichern | Der Stapel ging an den Spieler zurueck. Pruefen, ob er ihn hat (Inventar / Abholfach). |
| `... Zurueckschreiben <ausgang> (<grund>) - Fenster geschlossen, nichts ueberschrieben. Herausgenommen: ... Hineingelegt: ... Zurueck an den Spieler: Plaetze ...` | Speichern scheiterte (Datenbank weg, Version passte nicht) | Die Zeile nennt jeden Platz mit vollem Text. Abgleichen: Was steht jetzt im Fach (`/bankfach`, Manager -> Dienste), was hat der Spieler, was fehlt? Fehlendes von Hand ersetzen. |
| `Bankfach <nr>: Zeile nach dem Scheitern nicht lesbar - nichts zurueckgegeben.` | Nach dem Fehler war auch der Neustand nicht lesbar | Schwerster Fall: Entwickler holen, Fach nicht anfassen lassen. |
| `Bankfach: Wochenlauf gescheitert (...)` | Die Wochenmiete lief nicht | Nichts doppelt abgebucht; der Lauf versucht es wieder. Wenn es bleibt: Datenbank pruefen. |

## Grundregeln
- **Restrisiko:** Wirft die Datenbank, BEVOR das Herausgenommene aus der Zeile ist, kann ein Spieler etwas doppelt haben. Darum bei jeder SEVERE-Zeile Fach UND Inventar ansehen.
- Gesperrte Faecher (Miete offen) oeffnen nicht; `/bankfach zahlen` entsperrt. Nach der eingestellten Zahl Wochen Sperre wandert der Inhalt ins **Abholfach** (`/laden abholfach`) - nie verloren.
- Ersetzt wird nur, was die SEVERE-Zeile belegt. Jede Ersetzung im Team kurz vermerken (wer, was, warum).
- Wo die Server-Protokolle liegen, steht nicht in diesem Wiki - beim Admin fragen.
