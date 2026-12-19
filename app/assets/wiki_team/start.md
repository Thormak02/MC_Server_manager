titel: Willkommen im Team-Wiki
kategorie: Betrieb
---
Dieses Wiki ist nur fuer das Team: **lesen ab Moderator, bearbeiten ab Admin** (Rollen im Manager). Die Startfassung dieser Seiten kommt aus dem oeffentlichen Repo; was hier geaendert wird, liegt nur in der Datenbank des Managers.

## Regeln fuer dieses Wiki
- **Keine Zugangsdaten, Kennwoerter, IP-Adressen oder Pfade von Rechnern** eintragen. Das Wiki ist intern, aber Bildschirmfotos und Browserverlaeufe sind es nicht.
- **Zahlen nie fest abschreiben**, wenn sie im Betrieb einstellbar sind. Schreibweise: "Vorgabe: 1.500 (kann sich aendern)" und dazu, wo der echte Wert steht (meist Manager -> Freimarken -> Server -> Seite).
- Jede Aenderung landet im Versionsverlauf der Seite (wer, wann) und im Audit-Log des Managers.

## Die Seiten
- [[team-befehle-und-rechte]] - wer welchen Befehl darf, Rollenliste
- [[moderation]] - Melden, Strafen, Werbung entfernen, Namen, Streitfaelle
- [[strafkatalog]] - Vergehen -> Stufe und Dauer, Entbannungsantraege (VORSCHLAG)
- [[zweitkonten-vorschlag]] - Regel fuer Zweitkonten (VORSCHLAG, Betreiber entscheidet)
- [[datenschutz-auskunft]] - DSGVO: Auskunft und Loeschung je Spieler im Manager
- [[wirtschaft-stellschrauben]] - welche Felder im Manager, Sprungschutz, was einen Neustart braucht
- [[installer-ablauf]] - Plugin einspielen, Altfurt einspielen
- [[erster-live-start]] - Eroeffnungstag: Startcheck, Reihenfolge, Testdaten, Op-Rechte, Whitelist
- [[plugin-rueckweg]] - Rueckweg nach fehlgeschlagenem Plugin-Update (altes Jar + Abzug)
- [[bankfach-abgleich]] - was tun bei SEVERE-Zeilen zum Bankfach
- [[mitgliedschaft-verwalten]] - Mitgliedschaft freischalten, Erinnerungsmail, Leistung zuruecknehmen
- [[ki-auskunft]] - Spieler-Auskunft (KI): einschalten, Grenzen und Deckel, letzte Fragen, abschalten
- [[ungewiss-faelle]] - "Ob das geklappt hat, liess sich nicht feststellen" - wo nachsehen
- [[probeserver-pruefliste]] - Pruefliste vor dem Einspielen einer neuen Fassung
- [[altfurt-pflege]] - Figuren, Fundstuecke, Rennen, Schnitzeljagd

## Wo was steht (Manager)
- **Menue:** Bestellungen (ab Admin) und Team-Wiki (ab Moderator) stehen nicht mehr als eigene Menuepunkte oben, sondern als Reiter im Bereich **Freimarken** (wie der Shop). Die Zahl offener Bestellungen steht weiter am Eintrag Freimarken, nur ab Admin.
- **Herkunft der Startseiten:** Die Seiten dieses Wikis kommen versioniert aus `app/assets/wiki_team/` (oeffentliches Repo, nichts Vertrauliches). Ein Ordner `wiki_team/` im Datenordner wird zusaetzlich gelesen und gewinnt bei gleichem Dateinamen. Der Import legt nur FEHLENDE Seiten an und ueberschreibt nie eine vorhandene: Was hier im Wiki geaendert wurde, bleibt, und eine neue Fassung der Startseite erreicht eine schon angelegte Seite nur, wenn man sie von Hand nachzieht.
- **Spielerseite:** Das Spieler-Wiki liegt im Repo unter `spielerseite/wiki`. Die Hilfe-Themen im Spiel (`hilfe.themen`) brauchen je eine dieser Seiten.

Der Citybuild laeuft immer auf der neuesten Minecraft-Version.
