# Shop betreiben (Plan 12b.7)

Der Shop der Spielerseite verkauft Goldmark-Pakete, Gutscheincodes und Mitgliedschaften
(Förderer, Stifter) für feste 30 Tage ohne Abo, dazu die Kaffeekasse. Bezahlt wird über
PayPal, auf einem von zwei Wegen: **PayPal Checkout** (1.5a; der Manager prüft die Zahlung und
schaltet frei) oder der **PayPal-Link** (1.5; der Betreiber bestätigt jede Zahlung im Manager).

| Wer | Was |
|---|---|
| **Spielerseite** | zeigt Sortiment, Rechtstexte und Abzeichen, nimmt Bestellungen verknüpfter Spieler an, zeigt Betrag und PayPal-Link mit QR-Code oder stellt den Zahlwunsch für PayPal Checkout ein. Fasst nie Geld, Mail, ntfy oder Konsole an. |
| **Manager** | pflegt Sortiment und Einstellungen, liest neue Bestellungen (Takt, höchstens 60 s), mailt, meldet per Mail und ntfy, schaltet nach der bestätigten Zahlung frei. |
| **Plugin** | bucht Goldmark und legt Gutscheine an (Konsolenzweig `freimarken freischaltung`), löst Codes mit `/gutschein` ein. |
| **Betreiber** | prüft die Zahlung in PayPal und bestätigt sie auf der Seite **Bestellungen** im Manager (Super-Admin). |

Der Shop öffnet erst, wenn **alle fünf** Bedingungen stehen: Shop-Schalter an, eine
freigegebene Fassung der Rechtstexte gewählt, Postfach eingerichtet (Testmail gelungen),
gültiger PayPal-Link, Betreiberangaben (Name, Anschrift, Mail) gesetzt. Bis dahin zeigt die
Seite das Sortiment ohne Bestellknopf, die Rechtstexte mit dem Banner „Entwurf - nicht in
Kraft“ und einen Satz, warum der Shop zu ist.

---

## 1. Einrichten

Alles auf dem **Server-PC** in einer **Admin-PowerShell**. `C:\mc_server_manager\mc_server_manager`
ist der Repo-Ordner dort (wie in [reverse_proxy_setup.md](reverse_proxy_setup.md)).

### 1.1 Stand einspielen

Update über den Manager. Nach seinem Neustart stellt der Manager die Spielerseite selbst
bereit (`scripts\spielerseite_bereitstellen.ps1`: Konto, venv, Datenbank, Aufgabe,
Caddyfile; Protokoll `data\logs\spielerseite-bereitstellung.log`). Danach den
Freimarken-Server mit dem neuen Plugin-Stand einmal starten; er legt die Tabellen
`freischaltungen` und `gutscheine` an.

### 1.2 Datenbankkonten

Kein Handschritt: Die Bereitstellung nach jedem Update ruft
`spielerseite\skripte\datenbank_einrichten.ps1` auf. Das Skript gibt der Seite Rechte nur auf ihre eigenen Tabellen (Sortiment,
Einstellungen, Bestellstand und Mitgliederspiegel darf sie nur lesen), legt diese Tabellen
gleich selbst an und richtet danach das Konto `'spielerseite_manager'@'localhost'` ein (liest
`bestellungen`, schreibt die vier Managertabellen, kein `CREATE`/`ALTER`/`DROP`) - alles in
einem Lauf. Den Zugang des Managers schreibt es nach
`data\spielerseite\manager_zugang.properties`; das Konto der Seite darf diese Datei nicht
lesen. Die Datei nie kopieren, nie ins Repo.

Die Ausgabe steht in `data\logs\spielerseite-bereitstellung.log`; die letzte Zeile des
Datenbankteils ist `Fertig. Die Rechte stimmen genau ...`. Von Hand nur zur Kontrolle:

```powershell
Set-Location C:\mc_server_manager\mc_server_manager
powershell -NoProfile -ExecutionPolicy Bypass -File spielerseite\skripte\datenbank_einrichten.ps1
```

### 1.3 Postfach (SMTP)

Manager → **Einstellungen** → Sicherheit → Postfach: Server, Port, Verschlüsselung,
Benutzer, Kennwort, Absender. Über dieses Postfach gehen auch die Anmeldecodes und
Meldungen des Managers. Am besten ein App-Kennwort nehmen, wenn der Anbieter das anbietet. Das Kennwort liegt per DPAPI verschlüsselt und ist nur auf diesem
PC unter diesem Windows-Konto lesbar; nach einem Umzug neu eingeben.

Dann auf der Seite **Shop** die **Testmail** senden. Gelingt sie, gilt das Postfach als eingerichtet (eine der fünf
Bedingungen).

Der Mailanbieter verarbeitet die Mailadressen der Käufer im Auftrag: einen
Auftragsverarbeitungsvertrag (Art. 28 DSGVO) mit ihm abschließen, er steht in der
Datenschutzerklärung.

### 1.4 ntfy

1. Die ntfy-App auf dem Telefon installieren.
2. Einen Kanalnamen erzeugen, der sich nicht erraten lässt — auf ntfy.sh liest jeder mit,
   der ihn kennt:

   ```powershell
   "fm-" + [guid]::NewGuid().ToString("N")
   ```

3. Den Kanal in der App abonnieren und im Manager → **Shop** → ntfy eintragen (Server,
   Kanal, bei Bedarf Token; beides per DPAPI abgelegt). **Testpush**.

Ein Push nennt nur Nummer, Art und Betrag („Neue Bestellung FM-…: Goldmark, 5,00 €“),
nie Mail, Namen oder Code. Den Kanalnamen wie ein Kennwort behandeln.

### 1.5 PayPal

- Für gewerbliche Verkäufe verlangt PayPal ein **Geschäftskonto**.
- Zahlungen müssen als **„Waren und Dienstleistungen“** eingehen, nicht als „Freunde und
  Familie“. Im Konto prüfen und an der ersten echten Zahlung nachsehen.
- PayPal.me-Link anlegen und im Manager eintragen. Die Seite nimmt nur
  `https://paypal.me/<name>` oder `https://www.paypal.com/paypalme/<name>`, `<name>` nur
  aus Buchstaben und Ziffern; jede andere Form gilt als ungültig, und der Shop bleibt zu.
  Den Betrag hängt die Seite selbst an.
- Die PayPal-Gebühren trägt der Betreiber. Kein Aufschlag für die Zahlart (§ 312a Abs. 4
  BGB).

### 1.5a PayPal Checkout

Der Käufer bezahlt auf PayPals Seite, Betrag und Bestellnummer sind eingetragen. Der Manager
zieht die bestätigte Zahlung ein, prüft sie und schaltet frei – meist in wenigen Sekunden. Einen
Webhook oder einen offenen Port braucht es nicht: Der Manager fragt PayPal.

1. Im [Entwicklerbereich von PayPal](https://developer.paypal.com/dashboard/applications/live)
   mit dem **Geschäftskonto** anmelden, oben auf **Live** stellen, App anlegen.
2. Manager → **Shop** → PayPal Checkout: Client-ID und Secret eintragen, **Zugang prüfen**
   (legt bei PayPal eine Zahlung über 1 € an, die niemand bestätigt; kostet nichts),
   **Einschalten**. Das Secret liegt verschlüsselt im Manager, nie auf der Spielerseite.
3. Die **Fassung der Rechtstexte** `2026-12-25` (oder neuer) wählen, sie beschreibt PayPal
   Checkout. Bestellungen unter einer älteren Fassung bleiben beim Link.
4. Die **Bearbeitungszeit** anpassen, sie steht in AGB und Mails.
5. Das kleinste Paket selbst kaufen und in PayPal erstatten.

Wer einschaltet, mit dessen Recht schaltet der Manager frei. Verliert er den Super-Admin, hält
der Bezahlknopf an, bis ein anderer neu einschaltet.

**Der Manager hält an und meldet sich**, statt Geld anzunehmen, wenn die Bestellung nicht genau
dem Sortiment entspricht (etwa weil der Preis inzwischen geändert wurde) – unter **Bestellungen**
steht dann **Zahlung zulassen** – oder wenn die Freischaltung später ohnehin anhielte (kein
Shop-Server, laufende andere Stufe, Rechtstexte).

| Bestellungen zeigt | Bedeutung |
|---|---|
| vom Käufer noch nicht bestätigt | angelegt, kein Geld geflossen |
| Ausgang noch unklar, wird geprüft | der Einzug läuft, PayPal hat noch nicht geantwortet; nicht von Hand bestätigen |
| PayPal hält das Geld noch zurück | im PayPal-Konto nachsehen, ob etwas zu bestätigen ist; geht danach von selbst weiter |
| abgelehnt, abgelaufen, nicht eingezogen | kein Geld geflossen; der Käufer kann es noch einmal versuchen |
| bitte klären | Geld und Bestellung passen nicht zusammen; der Grund steht daneben. Bei PayPal nachsehen, was zu viel ist erstatten, dann **Als geklärt vermerken** |

Lehnt PayPal die **Zugangsdaten** ab (Secret erneuert oder gesperrt), meldet es der Manager. Neues
Secret zur selben Client-ID eintragen, prüfen, einschalten: Laufende Zahlungen kommen dann von
selbst zu Ende.

**Grüße** zu Geschenken gehen mit der Freischaltung ungelesen hinaus. Grobe Wörter weist die
Spielerseite schon im Formular ab; die Liste steht in `spielerseite/wortfilter.txt`.

**Ausschalten** geht jederzeit: Neue Zahlungen laufen dann über den Link, ein begonnener Einzug
wird noch zu Ende geprüft. **Erstatten** und **Rückbuchungen** gehen weiter von Hand über PayPal
(Abschnitt 3). PayPal behält beim Erstatten die Festgebühr.

### 1.6 QR-Code

Ein PNG, das den PayPal.me-Link enthält (die PayPal-App zeigt einen eigenen QR-Code; sonst
ein QR-Erzeuger, der nichts hochlädt). Manager → **Shop** → QR hochladen: nur PNG, mit
Größengrenze. Danach die Bestellseite eines Testkontos ansehen: Das neue Bild steht dort
nach höchstens einer Frist des Zwischenspeichers der Seite (`FMS_ZWISCHENSPEICHER_SEKUNDEN`,
ab Werk 60 s), bis dahin das alte. Der QR-Code trägt weder
Betrag noch Bestellnummer — darum bittet die Seite um die Nummer in der Mitteilung.

### 1.7 Betreiberangaben

Manager → **Shop** → Betreiberangaben: Name, ladungsfähige Anschrift, Mail, Telefon. Sie
erscheinen **öffentlich** in AGB, Widerrufsbelehrung und Formular und stehen in jeder
Vertragsmail. Sie liegen nur in der Tabelle `shop_einstellungen`, nie im Repo, nie in
einem Commit oder Issue. Die Telefonnummer verlangt der Shop nicht zum Öffnen, das Muster
der Widerrufsbelehrung sieht sie aber vor: eintragen.

**Impressum** (§ 5 DDG): steht auf der Spielerseite unter `/impressum`. Der Manager übernimmt
den Text täglich von der Hauptseite; ein eigener unter Manager → **Shop** hat Vorrang.

### 1.8 Sortiment und Einstellungen

- Ist das Sortiment leer, legt der Manager die Werksvorgabe aus
  `app/assets/shop_vorgabe.yml` an. Danach gilt nur noch, was im Manager steht.
- **Inhaltstexte** nur mit Gebautem: Zuschlag auf Parzellen und Felder, Mitgliederwelt
  `vogtei`, öffentliches Abzeichen. Nichts aus der Zieltabelle in Plan 9, was es noch nicht
  gibt — der Text ist die Leistungsbeschreibung.
- **Rechte je Artikel**: eine Liste von Knoten, nur `freimarken.extra.<name>.<zahl>` oder
  `freimarken.welt.<name>`. Ab Werk:
  - Förderer: `freimarken.extra.parzellen.2 freimarken.extra.gruppe.1 freimarken.welt.vogtei`
  - Stifter: `freimarken.extra.parzellen.4 freimarken.extra.gruppe.2 freimarken.welt.vogtei`

  Ein Weltrecht `freimarken.welt.<welt>` wird **beim Speichern** geprüft: Die Welt muss in
  `plugins/Freimarken/config.yml` des Shop-Servers `premium: true` tragen, sonst wirkt das
  Recht nie. Ist kein Shop-Server gewählt oder die Datei nicht lesbar, speichert der
  Manager den Artikel mit Weltrecht nicht und sagt warum. Beim Freischalten wird nicht
  mehr geprüft.
- **Bearbeitungszeit**: ein kurzer Ausdruck, ab Werk „in der Regel innerhalb von zwei
  Tagen“. Er steht auf der Bestellseite und in den AGB als „(Bearbeitungszeit: …)“.
- **Monatskosten** für den Kostenbalken, **höchstens offene Bestellungen** je Spieler,
  Grenzen der Kaffeekasse.
- **Shop-Server**: einer der Freimarken-Server. Dort laufen Freischaltung und
  Mitgliedszeilen.

### 1.9 Rechtstexte freigeben

Freigegeben ist die Fassung `2026-12-25` (25.12.2026); ältere nicht mehr wählen. Nach dem Update im Manager →
**Shop** diese Fassung wählen; erst dann gilt sie. Eine spätere Änderung ist eine neue
Fassung, Ablauf in [spielerseite/recht/LIESMICH.md](../spielerseite/recht/LIESMICH.md).

### 1.10 Takt und Schalter

1. Den **Takt** des Shops einschalten (ab Werk aus). Ohne ihn liest niemand neue
   Bestellungen, und es geht keine Mail hinaus.
2. Den **Shop-Schalter** einschalten.
3. Auf der Spielerseite `/shop` ansehen: Bestellknopf da, kein Entwurfsbanner. Ist er zu,
   nennt die Seite den Grund.

---

## 2. Ablauf einer Bestellung

1. **Der Spieler bestellt** auf der Spielerseite. Die Seite legt die Bestellung mit einer
   Nummer `FM-` und acht Zeichen an und zeigt ihm Betrag, PayPal-Link mit Betrag, QR-Code,
   die Bitte um die Nummer in der Mitteilung und die Bearbeitungszeit.
2. **Der Manager** liest sie spätestens nach 60 s: Stand „eingegangen“, Eingangsmail an
   den Käufer (sie ist keine Annahme), Meldung an den Betreiber per Mail und ntfy. Der
   Zähler im Menü zeigt die offenen Bestellungen.
3. **PayPal Checkout:** Der Käufer landet nach der Bestellung bei PayPal; der Manager verbucht
   die Zahlung selbst und meldet „Bezahlt“. **PayPal-Link:** Der Betreiber sieht in PayPal nach: Betrag genau, Bestellnummer in der Mitteilung,
   Zahlart „Waren und Dienstleistungen“. Stimmt alles, auf **Bestellungen** im Manager
   **Zahlung bestätigen** (nur Super-Admin; seine Kennung wird gespeichert). Stimmt etwas
   nicht, nicht bestätigen, sondern beim Käufer nachfragen.
4. **Der Manager schickt zuerst die Vertragsbestätigung**: AGB, Widerrufsbelehrung und
   Formular der Fassung, der die Bestellung zugestimmt hat, mit den Zustimmungen. Die
   Rechtstexte hängen als `Vertragsunterlagen.pdf` an; lässt sich das PDF nicht bauen, stehen
   sie im Text der Mail. Nur wenn
   diese Mail hinaus ist, schaltet er auf dem Shop-Server frei:
   - Goldmark: Gutschrift über `freimarken freischaltung gold`, Buchungsgrund `goldkauf`.
     Eine weitere Goldbestellung über denselben Betrag für denselben Empfänger wartet
     („Wartet auf FM-…“) **vor** ihrer Vertragsbestätigung, bis die vorige freigeschaltet
     oder storniert ist – auch wenn die vorige angehalten ist – und danach noch
     10 Minuten: So zählt keine Gutschrift der vorigen, auch keine von Hand nachgebuchte,
     für die wartende. Solange sie wartet, lässt sie sich stornieren.
   - Gutschein: Code aus Geheimnis und Bestellnummer abgeleitet; das Plugin bekommt nur
     den Hash (HMAC-SHA256 mit dem Schlüssel `code.geheimnis`, seit S48).
   - Mitgliedschaft: Mitgliedszeilen je Zuschlag, je Knoten (samt Stufenknoten
     `freimarken.mitgliedsstufe.<stufe>`) `freimarken mitglied setze <nummer> <uuid> <knoten>
     <bis>` an die Konsole - das Plugin führt die Rechte selbst, kein LuckPerms; gebucht
     ist erst, wenn jeder Beleg in `mitgliedsbelege` steht. Spiegel für das Abzeichen.
     Sieben Tage vor dem Ende die Mail „erinnerung“, nach dem Ende „abgelaufen“
     (`fristen` in shop_vorgabe.yml). Die Tage werden an eine laufende Mitgliedschaft DERSELBEN Stufe
     angehängt, und zwar für alle Rechte des Artikels an EIN Ende: das späteste laufende,
     auch das einer von Hand eingetragenen Mitgliedschaft. Läuft derselbe Knoten aus einer
     anderen Quelle länger (etwa eine unbefristete Handvergabe), geht dieses längere Ende
     hinaus – das Plugin setzt genau das gesendete Ende, ein Kauf kürzt also nichts.
   - Kaffeekasse: nichts freizuschalten.

   **Stufenwechsel hält an**: Eine andere Stufe beginnt erst, wenn die laufende abgelaufen
   ist. Läuft für den Empfänger noch eine Mitgliedschaft einer anderen Stufe, hält der
   Manager die Bestellung **vor** der Vertragsbestätigung an und meldet es, und zwar bei
   beiden Wegen: einer Shop-Bestellung („Stufenwechsel: Stufe … läuft noch bis …“) und
   einer von Hand eingetragenen Mitgliedszeile desselben Zuschlags mit anderer Zahl
   („Stufenwechsel: von Hand eingetragen parzellen.4 läuft noch bis …“ bzw. „… läuft noch
   unbefristet“).
   Weil noch keine Vertragsmail hinaus ist, lässt sich die Bestellung stornieren und
   erstatten; oder die laufende Mitgliedschaft von Hand beenden und dann **Erneut
   versuchen**.

   Läuft der Shop-Server nicht oder schläft er, wartet der Manager und versucht es im
   nächsten Takt wieder; er weckt ihn nicht. An der Bestellung steht dann „Wartet auf den
   Server“ – ohne Konsolenaufruf, ohne Eintrag im Protokoll und ohne Fehlversuch. Den
   Server also starten, wenn eine bezahlte Bestellung hängt.
5. Stand „freigeschaltet“ und Mail „freigeschaltet“ an den Käufer, beim Gutschein mit dem
   Code.

Jeder Schritt läuft nur einmal (Zeitstempel an der Bestellung). Was schiefging, steht als
letzter Fehler an der Bestellung auf **Bestellungen**.

**Erneut versuchen** (Super-Admin) gibt eine angehaltene Bestellung wieder frei. Wer
klickt, wird **neuer Bestätiger**: Der Takt sendet danach mit dessen Recht – auch wenn der
frühere Bestätiger inzwischen herabgestuft oder gelöscht ist. Eine Bestellung mit
„Nicht bearbeitet: …“ gibt der Klick nur frei, wenn sie die Prüfung beim Einlesen jetzt
besteht.

Die **Übersichtsseite** vor dem Absenden („zahlungspflichtig bestellen“) gilt höchstens
24 Stunden und nur bis zum nächsten Neustart der Spielerseite. Danach weist die Seite das
Absenden ab, und der Spieler bestätigt seine Angaben noch einmal.

**Stornieren** (Super-Admin): eine Bestellung, die nicht bezahlt wird. Stornierte löscht
das System nach einer Frist, frühestens aber, wenn die Stornomail hinaus ist; hat der Takt
sie aufgegeben, zählt die Frist ab dem letzten Fehlversuch. Früher geht ein Storno nur,
wenn die Spielerseite ihre Bestellung schon gelöscht hat – ihre Frist zählt ab dem
Spiegeln des Stornos. Bezahlte bleiben wegen der
Aufbewahrungspflicht. Der nächste Takt schickt dem Käufer eine Mail zum Storno; bei
bestätigter Zahlung sagt sie die Erstattung über PayPal zu – die geht von Hand. Ein Storno
aus der Zeit, in der der Takt aus ist, bekommt keine Stornomail und bleibt bis zum
Einschalten stehen, auch über die Frist hinaus. Scheitert die Mail, versucht der Takt es
nach einer Stunde wieder; nach dem dritten gescheiterten Versuch gibt er auf und meldet es
einmal („Stornomail nicht zugestellt“). Dann den Käufer selbst benachrichtigen oder,
sobald das Postfach wieder geht, auf **Bestellungen** **Stornomail erneut versuchen**
(Super-Admin). Ein solches Storno steht auch in der Ansicht der offenen Bestellungen, der
Zähler im Menü nimmt es aber nicht mit. Die Liste zeigt dazu „Stornomail: nein,
aufgegeben“, und bei einem Storno von vor der Einführung der Stornomail „keine (vor ihrer
Einführung storniert)“.

---

## 3. Sonderfälle — von Hand

Widerruf, Rückbuchung und Rückabwicklung sind keine eigenen Zustände im Manager. Sie
laufen von Hand; maßgeblich sind AGB und Widerrufsbelehrung der Fassung an der Bestellung.

- **Widerruf** (vierzehn Tage ab Vertragsschluss, also ab der Freischaltung):
  - Goldmark und Gutschein: Das Widerrufsrecht ist erloschen, wenn die Vertragsbestätigung
    vor der Freischaltung hinaus war — sonst besteht es noch.
  - Mitgliedschaft: anteilig erstatten, also Preis × verbleibende Tage / Laufzeit.
  - Erstatten über PayPal an dieselbe Zahlung, spätestens binnen vierzehn Tagen.
- **Leistung zurücknehmen** (nach Widerruf, Rückbuchung oder fehlender Zustimmung der
  Eltern):
  - Goldmark: Manager → Freimarken → Konten, Goldmark abziehen.
  - Mitgliedschaft: Manager → Bestellungen → „Leistung zurücknehmen“. Der Manager rechnet
    je Knoten das Ende ohne diesen Beleg (eine andere laufende Mitgliedschaft bleibt),
    sendet es als Beleg `<nummer>-R`, beendet die Mitgliedszeilen und setzt das Ende;
    das Abzeichen folgt im nächsten Takt. Scheitert ein Knoten, gehen die übrigen
    trotzdem hinaus; die Meldung nennt die nicht gesetzten, der Knopf lässt sich
    wiederholen. Eine von Hand eingetragene Zeile: Freimarken → Mitglieder → beenden
    (sendet ebenfalls).
    War an diese Bestellung eine spätere Verlängerung angehängt, zieht der Manager sie
    vor: Sie beginnt neu bei ihrem eigenen Kauf (oder am Ende einer anderen
    laufenden Quelle) und behält nur ihre eigenen Tage. Angehängt heißt: Sie teilt
    einen Rechteknoten mit ihr oder mit einer selbst angehängten Bestellung; eine
    spätere Bestellung ohne gemeinsamen Knoten bleibt stehen. Plan, Ende, Mitgliedszeilen
    und Rechte ziehen mit; die Bestellung trägt den Hinweis „Vorgezogen auf …“ (grau,
    kein Fehler; ein Haltegrund bleibt daneben stehen). Scheitert das Senden, sendet
    die Wiederholung auch die Knoten, die nur die vorgezogene Bestellung hat - auch
    wenn deren neues Ende schon vor der Rücknahme liegt (die Knoten stehen dafür an
    der zurückgenommenen Bestellung).
    Eine schon verschickte Mail „freigeschaltet“ nennt dann das alte Ende.
  - Altbestand aus der LuckPerms-Zeit (vor dem Plugin-Weg freigeschaltet): Das Plugin
    zählt per `lp … settemp` gesetzte Rechte weiter mit, und `<nummer>-R` ändert nur seine
    eigene Ablage. Den LuckPerms-Knoten darum zusätzlich von Hand entfernen:
    `lp user <name> permission unsettemp <knoten>` je Knoten der Bestellung.

  - Ein noch nicht eingelöster Gutscheincode lässt sich heute nicht sperren.
- **Rückbuchung über PayPal** (Käuferschutz): im PayPal-Fall antworten, dann wie oben
  zurücknehmen (AGB § 15).
- **Eltern widersprechen**: erstatten und zurücknehmen (AGB § 16).
- **Abzeichen ausblenden** (Widerspruch gegen das öffentliche Abzeichen, etwa eines
  Beschenkten): die Spielerkennung (UUID mit Strichen) in `data\spielerseite\.env`
  eintragen, mehrere durch Komma getrennt, leer heißt niemand:

  ```
  FMS_ABZEICHEN_AUSGEBLENDET=<kennung>,<kennung>
  ```

  Dann die Spielerseite neu starten (Admin-PowerShell):

  ```powershell
  Set-Location C:\mc_server_manager\mc_server_manager
  powershell -NoProfile -ExecutionPolicy Bypass -File scripts\spielerseite_neustarten.ps1
  ```

  Danach zeigen die öffentlichen Seiten das Abzeichen nicht mehr; die Mitgliedschaft
  selbst läuft weiter, und das eigene Profil zeigt sie weiter. Eine Mitgliedschaft lässt
  sich ihm dann nicht mehr schenken: Der Shop sagt jedem Käufer nur, dass das an ihn nicht
  geht – ohne Stufe oder Laufzeit. Andere Geschenke und seine eigenen Bestellungen gehen
  weiter. Etwas anderes als eine Kennung hält die Seite beim Start an. Der Neustart macht
  offene Übersichtsseiten
  ungültig (siehe Abschnitt 2).

  Schon **bestellte** Mitgliedschafts-Geschenke an ihn hält das nicht auf: Die Liste kennt
  nur die Seite, der Manager schaltet sie weiter frei. Darum danach im Manager unter
  **Bestellungen** → **Alle zeigen** jede noch nicht freigeschaltete Mitgliedschaft mit
  seinem Namen als Empfänger und dem Vermerk „(Geschenk)“ suchen: ohne Vertragsmail
  **Stornieren** (bei bestätigter Zahlung dem Käufer erstatten); ist die Vertragsmail
  schon hinaus, erstatten und die Leistung nach der Freischaltung zurücknehmen (siehe
  oben).
- **Namen ausblenden** (Widerspruch gegen die Nennung des Spielernamens): genauso, mit

  ```
  FMS_NAMEN_AUSGEBLENDET=<kennung>,<kennung>
  ```

  Ranglisten, Städte, Termine und Chronik zeigen danach „ein Mitspieler“, ohne Abzeichen.
  Werte und Plätze bleiben, ebenso der Name in Bann- und Teamliste und auf der Live-Karte.
  Mitgliedschaften lassen sich ihm weiter schenken, auch wenn er bei den Abzeichen steht: An
  einer Absage des Shops wäre zu erkennen, wer „ein Mitspieler“ ist.
- **Code verloren**: Der Code lässt sich aus Geheimnis und Bestellnummer neu ableiten. Er
  gehört nur in eine Mail an den Käufer, nie in einen Chat, ein Ticket oder ein Protokoll.

---

## 4. Vor dem ersten Verkauf prüfen

- [x] Rechtstexte freigegeben (Fassung `2026-12-25`, 25.12.2026).
- [ ] Fassung `2026-12-25` im Manager gewählt; Telefonnummer bei den Betreiberangaben
      eingetragen (die Widerrufsbelehrung nennt sie).
- [ ] Shop-Abschnitt der Datenschutzerklärung prüfen lassen; Mailanbieter mit
      Auftragsverarbeitungsvertrag, PayPal als eigener Verantwortlicher.
- [x] Eigenes Impressum auf der Spielerseite (04.12.2026).
- [ ] Mojangs Usage Guidelines im Original: Sind Zuschlag auf Parzellen und Felder und die
      Mitgliederwelt als gekaufter Vorteil erlaubt?
- [ ] PayPal-Geschäftskonto, Zahlart „Waren und Dienstleistungen“, Link in der erlaubten
      Form.
- [ ] Gewerbeanmeldung deckt den Verkauf digitaler Inhalte. Kleinunternehmer nach § 19
      UStG mit dem Steuerberater bestätigen: Umsatz im Vorjahr höchstens 25.000 €, im
      laufenden Jahr höchstens 100.000 € (wer das überschreitet, verliert den Status
      sofort); elektronische Leistungen an Verbraucher in anderen EU-Staaten über
      10.000 € im Jahr wären dort steuerbar.
- [ ] Aufbewahrung mit dem Steuerberater bestätigen: Belege und Bestellungen 8 Jahre,
      Geschäftsbriefe und Mails 6 Jahre (§ 147 AO), jeweils ab Jahresende. Die Sicherung
      umfasst die Belege im Manager, die Plugin-Tabellen `gutscheine` und
      `freischaltungen` und das Postfach.
- [ ] Inhaltstexte nennen nur Gebautes; Rechte je Artikel stimmen mit den Texten überein.
- [ ] Betreiberangaben vollständig, mit Telefonnummer.
- [ ] Testmail und Testpush gelungen, Takt an.
- [x] Widerruf (§ 356a BGB) und Kündigung (§ 312k BGB) gehen über die Seite; die Regeln
      des Servers stehen dort unter `/regeln` (04.12.2026).
- [ ] Eine Probebestellung mit einem zweiten PayPal-Konto und dem kleinsten Goldmark-Paket:
      Eingangsmail, Meldung per Mail und ntfy, Zahlung bestätigen, Vertragsmail mit allen
      drei Texten, Freischaltung, Buchung mit Grund `goldkauf`, Stand auf der Seite, Mail
      „freigeschaltet“. Danach ein Gutschein, eingelöst mit `/gutschein`.
