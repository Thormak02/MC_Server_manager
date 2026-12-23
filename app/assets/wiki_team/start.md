titel: Willkommen im Team-Wiki
kategorie: Betrieb
---
Dieses Wiki ist nur fuer das Team: **lesen ab Moderator, bearbeiten ab Admin** (Rollen im Manager). Die Startfassung dieser Seiten kommt aus dem oeffentlichen Repo; was hier geaendert wird, liegt nur in der Datenbank des Managers.

## Regeln fuer dieses Wiki
- **Keine Zugangsdaten, Kennwoerter, IP-Adressen oder Pfade von Rechnern** eintragen. Das Wiki ist intern, aber Bildschirmfotos und Browserverlaeufe sind es nicht.
- **Zahlen nie fest abschreiben**, wenn sie im Betrieb einstellbar sind. Schreibweise: "Vorgabe: 1.500 (kann sich aendern)" und dazu, wo der echte Wert steht (meist Manager -> Freimarken -> Wirtschaft oder Spielwelt).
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
- **Menue:** Alles zum Freimarken-Server steht unter **Freimarken** in EINER Leiste, auf jeder seiner Seiten gleich: Uebersicht, Server (Konsole, Logs, Backups, Dateien, Start und Wartung ...), Spielwelt, Wirtschaft, Spieler (Strafen, Blockbuch, Vorgaenge, Entbannungsantraege ...), Shop (Bestellungen, Datenschutz) und Team-Wiki. Ein Klick auf eine Gruppe klappt ihre Seiten auf; jeder sieht nur, was er oeffnen darf. Die Zahl offener Bestellungen steht am Menueeintrag Freimarken und an der Gruppe Shop, nur ab Admin.
- **Uebersicht:** laeuft/steht mit Starten und Stoppen, was zu tun ist, die Betriebslage und ein paar Spielzahlen. "nicht erreichbar" heisst, die Datenbank antwortet nicht - nicht, dass nichts offen ist.
- **Ein Server:** Der Manager verwaltet genau einen Freimarken-Server. Ein zweiter laesst sich weder anlegen noch durch Duplizieren erzeugen.
- **Herkunft der Startseiten:** Die Seiten dieses Wikis kommen versioniert aus `app/assets/wiki_team/` (oeffentliches Repo, nichts Vertrauliches). Ein Ordner `wiki_team/` im Datenordner wird zusaetzlich gelesen und gewinnt bei gleichem Dateinamen. Der Import legt nur FEHLENDE Seiten an und ueberschreibt nie eine vorhandene: Was hier im Wiki geaendert wurde, bleibt, und eine neue Fassung der Startseite erreicht eine schon angelegte Seite nur, wenn man sie von Hand nachzieht.
- **Spielerseite:** Das Spieler-Wiki liegt im Repo unter `spielerseite/wiki`. Die Hilfe-Themen im Spiel (`hilfe.themen`) brauchen je eine dieser Seiten.

Der Citybuild laeuft immer auf der neuesten Minecraft-Version.
