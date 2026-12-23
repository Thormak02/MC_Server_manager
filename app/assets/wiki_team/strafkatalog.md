titel: Strafkatalog (Vorschlag)
kategorie: Moderation
---
> **VORSCHLAG - noch nicht vom Betreiber beschlossen.** Bis zur Freigabe ist das eine Richtschnur, keine Regel. Was der Betreiber aendert, wird hier eingetragen und dieser Kasten entfernt.

Der Katalog ordnet Vergehen einer **Stufe** zu. Die Stufen passen zu den Werkzeugen, die es gibt: `/strafe stumm`, `/strafe rauswurf`, `/strafe bann` (siehe [[moderation]]). Jede Strafe braucht einen Grund, und der Grund eines Banns steht in der **oeffentlichen** Bannliste. Darum: sachlich formulieren, keine Beleidigung zurueck, keine privaten Angaben im Grund.

## Grenzen der Werkzeuge (kann sich aendern)
- **Hoechstdauer ohne Verwalterrecht** je Art: Manager -> Freimarken -> Spieler -> Moderation -> `moderation.strafen.hoechste-stunden` (Vorgabe: stumm 168 Stunden = 7 Tage, bann 720 Stunden = 30 Tage). Laenger oder `dauerhaft` nur mit `freimarken.strafen.dauerhaft` (Verwalter).
- Ein **Rauswurf** hat keine Dauer.
- Befristete Strafen laufen von selbst ab. Aufheben nur mit `/strafe aufheben <nummer> <grund>`.
- Vor jeder Strafe: `/strafe verlauf <spieler>` ansehen. Die Stufe richtet sich nach der Vorgeschichte, nicht nach der Laune.

## Stufen
| Stufe | Werkzeug | Dauer (Vorschlag) |
|---|---|---|
| 0 | Ansprechen, im Chat oder per Nachricht | - |
| 1 | `/strafe stumm` | 1h bis 24h |
| 2 | `/strafe rauswurf` (sofort) oder `/strafe stumm` | bis 7d stumm |
| 3 | `/strafe bann` befristet | 1d bis 7d |
| 4 | `/strafe bann` befristet | 7d bis 30d |
| 5 | `/strafe bann dauerhaft` | nur Verwalter |

Wiederholung im selben Bereich innerhalb von 30 Tagen: **eine Stufe hoeher**. Nach 90 Tagen ohne Vorfall beginnt man wieder bei der Grundstufe.

## Vergehen -> Grundstufe
| Vergehen | Grundstufe | Hinweis |
|---|---|---|
| Spam, Fluten, Grossschrift im Chat | 0, dann 1 | Die Werbebremse ist gebaut (siehe [[moderation]]); eine Spam-/Fluten-Bremse gibt es noch nicht (siehe Offen) |
| Werbung fuer andere Server | 1 | Marktwerbung: erst entfernen (siehe [[moderation]]) |
| Beleidigung eines Spielers | 1 | Wiederholt: 2 |
| Hassrede, Drohung, Diskriminierung | 4 | Schwer: 5. Beweise sichern |
| Anstoessiger Name (Stadt, Insel, Laden) | 0 mit Frist, dann 2 | Zwangs-Umbenennen gibt es noch nicht |
| Anstoessiger Bau oder Schild | 0 mit Frist, dann 3 | Rueckbau ueber Blockbuch, Beweise sichern |
| Griefing (fremdes zerstoeren oder stehlen) | 3 | Gross oder wiederholt: 4. Zurueckrollen: `/freimarken blockbuch zurueck` |
| Betrug beim Handel oder Auftrag | 3 | Streitfall erst ueber `/auftrag entscheiden` |
| Ausnutzen eines Fehlers (Duplizieren, Geldloch) | 3 | Melden statt nutzen ist Pflicht. Gewinn wird zurueckgebucht |
| Cheats (X-Ray, Fly, Killaura, Autoclicker) | 4 | Mit Beweis. Wiederholt: 5 |
| Bannumgehung mit Zweitkonto | 5 fuer das Zweitkonto, Hauptkonto +1 Stufe | Siehe [[zweitkonten-vorschlag]] |
| Echtgeldhandel mit Spielgeld oder Gegenstaenden | 4 | Gegen die Nutzungsbedingungen |
| Teammitglied missbraucht Rechte | Rolle entziehen, dann Stufe nach Tat | Nur der Betreiber |

## Entbannungsantrag
- Gebannte stellen ihren Antrag auf der Spielerseite (Seite **Entbannung**, verlinkt unter der Bannliste). Ein Antrag geht nur zu einem Namen, der gerade gebannt ist.
- Das Team sieht die Antraege im Manager: Freimarken -> Spieler -> **Entbannungsantraege** (lesen ab Moderator, beantworten ab Moderator).
- **Annehmen** vermerkt die Antwort und hebt den Bann ueber den Weg des Plugins auf: `/strafe aufheben <nummer> <grund>`. Der Befehl geht nur an den **Shop-Server** (Freimarken -> Shop, der eine Freimarken-Server), denn die Bannnummer stammt aus dessen Datenbank. Ist keiner gesetzt, laeuft er nicht oder fehlt das Konsolenrecht, steht der Befehl zum Kopieren da.
- **Ablehnen** vermerkt nur die Antwort. Je Spieler gibt es hoechstens `entbannung_offene_hoechstens` offene und je Bann `entbannung_je_bann_hoechstens` Antraege (Spielerseite-Einstellungen).
- **Verwerfen** ist fuer fremde Antraege (jemand schreibt unter dem Namen eines Gebannten - die Bannliste ist oeffentlich). Ein verworfener Antrag zaehlt nicht gegen den Bann, sein Absender liest keine Antwort, und die Seite loescht ihn im naechsten Takt.
- Faustregel: Annehmen, wenn der Spieler die Tat einraeumt, sie nicht schwer war (Stufe 3 oder 4) und seit dem Bann mindestens ein Viertel der Dauer vergangen ist. Bei Stufe 5 entscheidet der Betreiber.
- Die Antwort liest der Spieler auf der Seite mit seiner Antragsnummer (`EB-...`). Beantwortete Antraege bleiben `entbannung_antwort_tage` Tage nach der Antwort lesbar (Vorgabe 14), auch wenn der Bann schon aufgehoben ist; unbeantwortete gehen, sobald der Bann endet.

## Offen
- Chatbremse gegen Spam und Fluten (automatisch) - noch nicht gebaut. Werbebremse und Zweitkonten-Hinweis (`/zweitkonten`) sind gebaut, siehe [[moderation]].
