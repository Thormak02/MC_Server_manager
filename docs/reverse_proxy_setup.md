# Web-UI über HTTPS erreichbar machen (Reverse-Proxy mit Caddy)

Ziel: Der Manager ist unter **`https://mc.friedrich-dietrich.de`** erreichbar
(gültiges Zertifikat, ohne `:8000`). Der Minecraft-**Gateway** läuft davon
unabhängig weiter auf Port **25565** — gleicher Name, anderer Port, kein Konflikt.

Was im Repo schon vorbereitet ist:
- [`deploy/Caddyfile`](../deploy/Caddyfile) — fertige Reverse-Proxy-Konfiguration.
- Der Windows-Service startet uvicorn mit `proxy_headers=True` /
  `forwarded_allow_ips=127.0.0.1`, damit hinter dem Proxy das Schema `https`
  korrekt erkannt wird (sonst schlägt die CSRF-Prüfung bei jedem POST fehl).

> **Wichtig:** Die `proxy_headers`-Änderung muss **deployed** sein (Push nach
> `main` → Auto-Deploy, danach Service-Neustart), sonst kommt beim Login hinter
> HTTPS „CSRF validation failed".

---

## Überblick der Ports (Zielzustand)

| Zweck | Extern offen | Ziel |
| --- | --- | --- |
| Minecraft-Gateway | **25565/TCP** | Manager-Prozess (bindet 0.0.0.0:25565) |
| Web-UI HTTPS | **443/TCP** | Caddy → `127.0.0.1:8000` |
| TLS-Zertifikat (ACME) | **80/TCP** | Caddy (für Ausstellung/Erneuerung) |
| Web-UI direkt | 8000 | optional; extern **nicht mehr nötig** |
| Spielerseite | – (nur lokal) | uvicorn auf `127.0.0.1:8001`, von außen über Caddy |
| Karte (BlueMap) | – (nur lokal) | BlueMap-Webserver auf `127.0.0.1:8100`, über Caddy unter `/karte/` |

Der Gateway bindet immer `0.0.0.0:25565` — unabhängig davon, dass die Web-UI
gleich nur noch lokal (`127.0.0.1:8000`) lauscht.

---

## Schritt 1 — DNS (Cloudflare)

Die DNS-Zone von `friedrich-dietrich.de` liegt inzwischen bei **Cloudflare**, nicht mehr
bei IONOS. Muss auf `mc.friedrich-dietrich.de` zeigen (haben wir für Minecraft schon
gesetzt; für die Web-UI ist derselbe Eintrag nötig):

- `mc` → **CNAME** → `thormakmc.ddns.net`
- `*.mc` → **CNAME** → `thormakmc.ddns.net` — **nur DNS, ohne Proxy (graue Wolke)**.
  Darunter liegen die Minecraft-Subdomains und die Spielerseite
  `die-freimarken.mc.friedrich-dietrich.de` (Abschnitt „Spielerseite und Karte“).

Ohne Cloudflare-Proxy, weil Minecraft (Port 25565) nicht durch den Proxy geht und weil das
kostenlose Cloudflare-Zertifikat nur eine Ebene unter der Domäne abdeckt
(`*.friedrich-dietrich.de`), nicht `die-freimarken.mc.friedrich-dietrich.de`. Die
Zertifikate holt Caddy selbst.

No-IP hält per DDNS die IP aktuell; der CNAME bei Cloudflare folgt automatisch.

Prüfen (beide Zeilen müssen dieselbe Adresse zeigen; eine Cloudflare-Adresse hieße:
Proxy ist an):

```powershell
Resolve-DnsName die-freimarken.mc.friedrich-dietrich.de -Type A
Resolve-DnsName thormakmc.ddns.net -Type A
```

## Schritt 2 — Router / Firewall

- Portweiterleitung auf den PC: **80**, **443** und **25565** (TCP).
- Windows-Firewall eingehend erlauben: **80**, **443**, **25565** (TCP).
- Port **8000** muss extern **nicht mehr** offen sein (nur lokal für Caddy).

## Schritt 3 — Manager nur noch lokal lauschen lassen

Datei `data/service_config.json` (anlegen/anpassen):

```json
{
    "listen_host": "127.0.0.1",
    "port": 8000
}
```

Danach den Manager-Dienst neu starten (Einstellungen → „Anwendung neu starten"
oder `Restart-Service mc-server-manager` in einer Admin-PowerShell). Damit ist die
UI nur noch über Caddy erreichbar (nicht mehr direkt von außen auf :8000).

> Wenn die `proxy_headers`-Änderung noch nicht deployed ist, jetzt zuerst
> Push nach `main` (Auto-Deploy) abwarten, dann neu starten.

## Schritt 4 — Caddy installieren

1. `caddy.exe` von <https://caddyserver.com/download> laden und z.B. nach
   `C:\caddy\` legen.
2. Die vorbereitete Konfig kopieren:
   `deploy/Caddyfile` → `C:\caddy\Caddyfile`
   (optional die `email`-Zeile einkommentieren; die Domainzeile stimmt bereits).
   Ihr globaler Block schaltet die Admin-Schnittstelle ab (`admin off`), die Caddy sonst
   ohne Anmeldung auf `localhost:2019` öffnet. Darum lädt Caddy nichts im laufenden Betrieb
   nach: Eine geänderte Datei liest es erst beim nächsten Start (als Dienst:
   `C:\caddy\nssm.exe restart caddy`).
3. **Testlauf** in einer PowerShell in `C:\caddy`:
   ```powershell
   .\caddy.exe run --config .\Caddyfile
   ```
   Caddy sollte ein Zertifikat für `mc.friedrich-dietrich.de` ausstellen
   (dafür muss Port 80 von außen erreichbar sein). Mit `Strg+C` beenden.

## Schritt 5 — Caddy als Windows-Dienst (Autostart)

Am einfachsten mit **NSSM** (Non-Sucking Service Manager, <https://nssm.cc>): `nssm.exe`
aus dem Zip (Ordner `win64`) nach `C:\caddy` legen, neben `caddy.exe` — nicht in einen
eigenen Ordner direkt unter `C:\` und nicht in einen Ordner im `PATH` (Begründung unten) —
und von dort einrichten. Jeder Aufruf nennt den vollen Pfad `C:\caddy\nssm.exe`:

```powershell
# in einer Admin-PowerShell; nssm.exe liegt in C:\caddy
C:\caddy\nssm.exe install caddy "C:\caddy\caddy.exe" run --config "C:\caddy\Caddyfile"
C:\caddy\nssm.exe set caddy AppDirectory "C:\caddy"
C:\caddy\nssm.exe set caddy Start SERVICE_AUTO_START
C:\caddy\nssm.exe start caddy
(Get-CimInstance Win32_Service -Filter "Name='caddy'").PathName
```

Die letzte Zeile muss `C:\caddy\nssm.exe` zeigen. Ist der Dienst schon mit einer `nssm.exe`
an einem anderen Ort eingerichtet, ihn zuerst entfernen und dann wie oben neu einrichten:

```powershell
# in einer Admin-PowerShell; nssm.exe liegt schon in C:\caddy
C:\caddy\nssm.exe stop caddy
C:\caddy\nssm.exe remove caddy confirm
```

(Alternativ WinSW oder ein Task „Beim Systemstart" mit höchsten Rechten, der
`caddy run --config C:\caddy\Caddyfile` ausführt — auch dann gehört die Datei, die als
SYSTEM startet, nach `C:\caddy`.)

Der Dienst läuft als **SYSTEM**. Seine Dienst-exe — die Datei, die der
Dienststeuerungsmanager bei jedem Start des Dienstes als SYSTEM ausführt — ist `nssm.exe`;
sie startet `caddy.exe` mit dem Caddyfile (mit `admin off`). Alle drei liegen in
`C:\caddy`. Dieser Ordner erbt von `C:\` „Authentifizierte Benutzer: Ändern“; ohne weitere
Rechte könnte jedes angemeldete Konto, auch das der Spielerseite, Caddy eine eigene
Konfiguration, eine eigene `caddy.exe` oder eine eigene `nssm.exe` unterschieben (eine
laufende exe lässt sich nicht überschreiben, aber umbenennen). Ein bloßes `nssm` in der
Admin-PowerShell nähme die erste `nssm.exe` aus dem `PATH`, womöglich aus einem Ordner, den
jedes Konto ändern darf — darum überall der volle Pfad. Die Installation der
Spielerseite (Abschnitt „Spielerseite und Karte“, Schritt 3) sperrt den Ordner darum für ihr
Konto: Schreiben, Löschen und Rechte ändern **verweigert**, wie auf dem Repo-Ordner (ein
anderer Ort geht mit `-CaddyOrdner`). Sie liest außerdem, wo die Dienst-exe des Dienstes
`caddy` liegt. Liegt sie außerhalb von `C:\caddy`, ändert sie dort **keine** Rechte (das
könnte etwa `System32` sein), warnt deutlich und gibt den Ordner dem Starter mit, der dort
dieselbe Schreibprobe macht; Abhilfe ist, `nssm.exe` nach `C:\caddy` zu legen, den Dienst
wie oben neu einzurichten und das Installationsskript erneut auszuführen. Wird Caddy erst
nach der Spielerseite eingerichtet, das Installationsskript danach erneut ausführen.

Die Bereitstellung des Managers (`scripts\spielerseite_bereitstellen.ps1`, siehe
„Spielerseite und Karte“) nimmt `C:\caddy` bei jedem Lauf dieses Erbe: Der Ordner und
seine direkten Einträge gehören danach den Administratoren, ändern dürfen dort nur
Administratoren und SYSTEM, alle anderen lesen und führen aus, und die Einträge erben nur
noch vom Ordner. Darf danach noch jemand anderes schreiben, gehört etwas einem anderen Konto
oder liegt ein Verweis (Junction, symbolischer Link) im Ordner, meldet der Schritt es zum
Entfernen von Hand; dann zieht nichts um, und das Caddyfile wird nicht übernommen — aus einem
solchen Ordner startet die Bereitstellung nichts als SYSTEM. Ist die Dienst-exe eine
`nssm.exe` an einem anderen Ort (etwa aus `winget`),
kopiert sie sie nach `C:\caddy\nssm.exe`, stellt den Dienst darauf um und startet Caddy einmal
neu; läuft er danach nicht aus der Kopie, bekommt der Dienst seine alte Kommandozeile zurück.
Die alte Datei bleibt liegen. Eine andere Dienst-exe (WinSW, Aufgabe) bleibt, wo sie ist. Das
Caddyfile in `C:\caddy` lässt sich danach nur noch in einer Admin-PowerShell ändern.

Nach jeder Änderung am Caddyfile: erst `C:\caddy\caddy.exe validate --config
C:\caddy\Caddyfile`, dann `C:\caddy\nssm.exe restart caddy` (ohne Admin-Schnittstelle kein
Neuladen im laufenden Betrieb).

## Schritt 6 — Prüfen

- Browser: `https://mc.friedrich-dietrich.de` → Login-Seite mit gültigem
  Zertifikat (Schloss-Symbol).
- **Einloggen** (POST) muss funktionieren. Kommt „CSRF validation failed":
  - `proxy_headers`-Stand deployed? Manager-Dienst danach neu gestartet?
  - Caddy leitet `X-Forwarded-Proto: https` weiter (Standard) — nicht deaktivieren.
- Minecraft unverändert: `mc.friedrich-dietrich.de` (Port 25565) → Lobby,
  `atm10.mc.friedrich-dietrich.de` → ATM10.

---

## Hinweise

- **Zertifikat-Erneuerung** läuft automatisch (Caddy); Port **80** muss dafür
  dauerhaft erreichbar bleiben.
- **Kein Wildcard-Zertifikat nötig** — die `*.mc`-Subdomains sind Minecraft
  (kein Browser/TLS). Einzige Ausnahme ist die Spielerseite
  `die-freimarken.mc.friedrich-dietrich.de`; für sie holt Caddy ein eigenes Zertifikat
  nur für diesen Namen.
- **Dynamische IP:** unkritisch, da der CNAME über No-IP immer auf die aktuelle
  IP zeigt.
- **No-IP parallel:** `http://thormakmc.ddns.net:8000` funktioniert weiter, wenn
  du Port 8000 extern offen lässt. Willst du die UI ausschließlich über HTTPS,
  schließe 8000 extern und lasse `listen_host=127.0.0.1`.
- **Domainwechsel später:** nur die Domainzeile im `Caddyfile` ändern (+ DNS für
  die neue Domain), `C:\caddy\nssm.exe restart caddy`, und im Manager die Zieldomain/Aliase
  anpassen — kein `.env`.

---

## Spielerseite und Karte

Die Spielerseite (Paket `spielerseite/`, Plan 12b.6) ist ein **eigener Prozess** neben dem
Manager: `uvicorn spielerseite.main:app` auf `127.0.0.1:8001`, mit eigenem venv
`.venv-spielerseite`, eigener geplanter Aufgabe `freimarken-spielerseite` unter einem
**eingeschränkten Konto** (nicht SYSTEM) und eigenem Datenbankbenutzer `spielerseite`, der
im Spielschema nur liest. Caddy reicht `https://die-freimarken.mc.friedrich-dietrich.de`
dorthin weiter und `/karte/` an BlueMap auf `127.0.0.1:8100`.

**Das alles macht der Manager selbst.** Nach jedem Update (und beim ersten Start mit einem
neuen Stand) ruft er als SYSTEM `scripts\spielerseite_bereitstellen.ps1`: Konto
`spielerseite` mit zufälligem Kennwort und dem Recht „Anmelden als
Stapelverarbeitungsauftrag“ anlegen, `C:\caddy` nur für Administratoren und SYSTEM änderbar
machen und eine `nssm.exe` von außerhalb dorthin umziehen (siehe „Schritt 5 — Caddy als
Windows-Dienst“), Schritte 1 und 3 unten
(`install_spielerseite_task.ps1`, darin die Datenbank), bei einer schon eingerichteten Seite
nur venv und Datenbank auffrischen, und Schritt 4 (Caddyfile prüfen, übernehmen, Caddy neu
starten), sobald sich `deploy\Caddyfile` geändert hat. Die Ausgabe steht in
`data\logs\spielerseite-bereitstellung.log`; scheitert ein Lauf, meldet der Manager es über den
Meldeweg. Danach fragt er alle 15 Minuten nur lesend die Datenbank
(`data\logs\spielerseite-datenbank-nachzug.log`) und stellt erneut bereit, sobald sie steht -
etwa nach dem ersten Start des Spielservers mit einem Plugin, das neue Tabellen anlegt; sonst
beim nächsten Start. Abschalten: `MCSM_SPIELERSEITE_BEREITSTELLEN=false`
in der `.env` des Managers. Die Karte (BlueMap) richtet er ebenfalls selbst ein, siehe
Schritt 6.

Die Schritte unten sind das, was dabei geschieht - von Hand nur zur Kontrolle oder ohne den
Manager. Alles auf dem **Server-PC** in einer **Admin-PowerShell**, in dieser Reihenfolge. Jeder
Block ist zum Kopieren; `C:\mc_server_manager\mc_server_manager` ist der Repo-Ordner dort.

### Voraussetzungen

- Der Repo-Stand mit `spielerseite/` ist auf dem Server (Update über den Manager).
- MariaDB ist eingerichtet (`freimarken\skripte\mariadb_einrichten.bat`), und der
  Freimarken-Server ist mit dem Plugin-Stand, der `spielernamen` und `verknuepfcodes`
  anlegt, einmal gestartet worden. Fehlen die Tabellen noch, sagt das Skript in Schritt 1
  es und endet mit Code 1.
- Python ist **für alle Benutzer** installiert (z.B. unter `C:\Program Files\Python312`).
  Ein Python im Profil eines Benutzers kann das eingeschränkte Konto nicht starten;
  Schritt 3 bricht dann mit einem Satz ab. Nachholen mit
  `winget install --id Python.Python.3.12 --scope machine`.

### 1. Datenbank: Schemata, Benutzer, Rechte

Schritt 3 (`install_spielerseite_task.ps1`) ruft dieses Skript selbst auf, und jedes Update
über den Manager wieder. Von Hand nur, um es vorab oder zur Kontrolle zu sehen:

```powershell
Set-Location C:\mc_server_manager\mc_server_manager
powershell -NoProfile -ExecutionPolicy Bypass -File spielerseite\skripte\datenbank_einrichten.ps1
```

Legt die Schemata `spielerseite` und `spielerseite_test` an, den Benutzer
`'spielerseite'@'localhost'` (und für Proben aus dem LAN `'spielerseite'@'<Netz>.%'`, nur
für die `_test`-Schemata; das Netz ist das der Standardroute, mit `-OhneNetz` keines) und
schreibt `data\spielerseite\zugang.properties`. `SELECT` gibt es je Spalte genau nach
`spielerseite\lesrechte.json`, auf `freimarken` und `freimarken_test`; alle Rechte nur auf
die eigenen Schemata. Ein früheres Konto von `spielerseite` für einen anderen Rechner (altes
Netz, ein Lauf mit `-OhneNetz`) entfernt es zuerst. Eines, dessen Rechner es nicht sicher
benennen kann (etwa `%`), lässt es stehen und meldet es; dann von Hand `DROP USER` und das
Skript erneut ausführen. Am Ende prüft es `SHOW GRANTS`, liest die Konten von
`spielerseite` noch einmal (keines außer denen dieses Laufs) und meldet sich einmal als
`spielerseite` an. Erwartet wird die letzte Zeile
`Fertig. Die Rechte stimmen genau mit spielerseite\lesrechte.json ueberein.`

Wiederholbar: Ein zweiter Lauf behält das Kennwort und setzt die Rechte neu; nach einer
Änderung an `lesrechte.json` tut das das nächste Update. Die Tabellen der Seite legt das
Skript gleich mit an (`python -m spielerseite.tabellen_anlegen`), darum reicht ein Lauf.

### 2. Eingeschränktes Windows-Konto anlegen

```powershell
$kennwort = Read-Host -AsSecureString "Kennwort fuer das Windows-Konto spielerseite"
New-LocalUser -Name "spielerseite" -Password $kennwort -PasswordNeverExpires -UserMayNotChangePassword -Description "Spielerseite der Freimarken (geplante Aufgabe)"
```

Kein Mitglied der Administratoren. Das Kennwort wird in Schritt 3 einmal gebraucht und
dann von Windows in der Aufgabe abgelegt — im Passwortmanager aufheben, eine Neuinstallation
der Aufgabe fragt wieder danach.

### 3. Geplante Aufgabe installieren

```powershell
Set-Location C:\mc_server_manager\mc_server_manager
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\install_spielerseite_task.ps1 -Konto spielerseite
```

Das Skript fragt nach dem Kennwort des Kontos, legt `.venv-spielerseite` aus
`spielerseite\requirements.txt` an, setzt die Dateirechte, registriert die Aufgabe
(Systemstart, Neustart bei Absturz) und wartet, bis `http://127.0.0.1:8001/` antwortet.
Erwartet: `Die Seite antwortet auf http://127.0.0.1:8001/`.

Die Dateirechte für das Konto (nur für dieses Konto, alles andere bleibt):

| Ort | Recht |
| --- | --- |
| Repo-Ordner | Lesen und Ausführen; Schreiben, Löschen, Rechte ändern **verweigert** |
| `data\` | Inhalte lesen **verweigert** (dort liegen `root.passwort` und die Datenbank des Managers) |
| `data\spielerseite` | Lesen (`.env` der Seite, `zugang.properties`) |
| `data\spielerseite\protokoll` | Ändern (`seite.log`, `bibliotheken.log`, `start.log`, Ausgabe von uvicorn) |
| `managed_servers\` | Inhalte lesen **verweigert** (`plugins\Freimarken\config.yml` enthält das Kennwort des Plugin-Benutzers) |
| `.env` im Repo-Ordner | Lesen **verweigert** (Geheimnis des Managers) |
| `data\spielerseite\zugang.properties` | nur Administratoren, SYSTEM und das Konto |
| `C:\caddy` (anderer Ort: `-CaddyOrdner`) | Schreiben, Löschen, Rechte ändern **verweigert** (Caddy läuft als SYSTEM: dort liegen die Dienst-exe `nssm.exe`, `caddy.exe` und das Caddyfile); fehlt der Ordner, sagt es ein Hinweis. Die Bereitstellung des Managers nimmt ihm außerdem das Erbe von `C:\` (Schritt 5) |
| Ordner der Dienst-exe von `caddy`, wenn er nicht in `C:\caddy` liegt | **nichts** geändert; eine Warnung, und der Starter prüft dort mit (`-CaddyDienstOrdner`). Gibt es den Dienst noch nicht, sagt es ein Hinweis. Eine `nssm.exe` dort zieht die Bereitstellung des Managers vorher nach `C:\caddy` um |
| Python-Installation (`home` in `.venv-spielerseite\pyvenv.cfg`) | Lesen und Ausführen (bei `C:\Program Files` schon gegeben) |

Bei großen Ordnern (`managed_servers`) dauert das Setzen ein paar Minuten. Liegen Spielserver
außerhalb des Repo-Ordners, deren Ordner ebenso sperren:

```powershell
icacls "<Ordner des Spielservers>" /deny "spielerseite:(OI)(CI)(RD)"
```

Vor jedem Start prüft `scripts\spielerseite_starten.ps1` das selbst: Kann das Konto
`datenbank.properties`, `.env` oder die Datenbank des Managers lesen, `data\freimarken` oder
`managed_servers` auflisten oder in den Repo-Ordner oder nach `C:\caddy` schreiben, startet
die Seite **nicht** und schreibt den Grund nach `data\spielerseite\protokoll\start.log`.
Dieselbe Schreibprobe gilt im Ordner der Dienst-exe von Caddy, wenn die Installation ihn
außerhalb von `C:\caddy` gefunden und der Aufgabe mitgegeben hat. Gibt es `C:\caddy` nicht,
misst es dort nichts.

Wenn die Seite nicht antwortet:

```powershell
Get-Content C:\mc_server_manager\mc_server_manager\data\spielerseite\protokoll\start.log -Tail 20
Get-Content C:\mc_server_manager\mc_server_manager\data\spielerseite\protokoll\seite.log -Tail 40
Get-Content C:\mc_server_manager\mc_server_manager\data\spielerseite\protokoll\bibliotheken.log -Tail 20
Get-Content C:\mc_server_manager\mc_server_manager\data\spielerseite\protokoll\uvicorn.err.log -Tail 20
Get-ScheduledTaskInfo -TaskName freimarken-spielerseite | Select-Object LastRunTime, LastTaskResult
```

Die Protokolle in `data\spielerseite\protokoll`:

- `start.log` — der Starter: jeder Start von uvicorn und jedes Ende, das der Starter selbst
  erlebt (ein Absturz, ein Startfehler), die Prüfung des Kontos und warum er die Seite nicht
  startet. Ein Stopp über die Aufgabe (`spielerseite_neustarten.ps1`, also auch ein Update)
  oder ein Rechnerneustart steht nicht darin: Dabei endet der Starter vor uvicorn, und auf
  ein `Start:` folgt gleich das nächste.
- `seite.log` — die Meldungen der Seite selbst (etwa ein abgewiesener Lesesatz). Höchstens
  1 MB; dann wird sie zur Vorgängerdatei `seite.log.1`, und eine neue beginnt. Mehr als diese
  beiden gibt es nicht. Ein Programmfehler steht darin als eine Zeile wie
  `Programmfehler bei GET /staedte/{nummer}: KeyError bei <Datei>:<Zeile>`: Methode,
  Schablone der Route, Art und Stelle — nicht die Meldung der Ausnahme, kein Traceback und
  nicht der aufgerufene Pfad samt Abfrage. Ohne Route (etwa unter `/statisch`) steht dort
  `(keine Route)`. Die Stelle ist die innerste des Fehlers; sie kann auch in einer Bibliothek
  liegen.
- `bibliotheken.log` — die Warnungen fremder Bibliotheken (etwa `python_multipart`, eine
  Zeile je Anfrage mit Daten nach der Schlussgrenze des Formulars). Eine eigene Datei mit
  eigener Grenze, ebenfalls höchstens 1 MB und eine Vorgängerdatei `bibliotheken.log.1`: Ein
  Schwall solcher Warnungen rollt so nur diese Datei, nie die Meldungen der Seite hinaus.
- `uvicorn.err.log` — nur Fehler von uvicorn selbst (`--log-level error`). Ein ungestörter
  Lauf lässt die Datei leer, auch Start und Stopp stehen nicht darin. Eine Grenze hat sie bis
  zum nächsten Start von uvicorn nicht; darum startet der Starter uvicorn auf ERROR. Auf
  WARNING schriebe uvicorn je Anfrage eine Zeile, die sein Parser abweist — eine Methode, die
  er nicht kennt (etwa `FOOBAR`), `CONNECT`, rohe Nicht-ASCII-Bytes in Pfad oder Abfrage;
  Caddy reicht all das weiter — oder die einen `Upgrade`-Kopf ohne `websocket` trägt
  (`Invalid HTTP request received.`, `Unsupported upgrade request.`). Den Parser legt der
  Starter fest (`--http httptools`); httptools kommt mit `uvicorn[standard]` aus
  `spielerseite\requirements.txt`. Lässt es sich nicht laden, endet uvicorn gleich beim Start
  mit Code 1, statt still h11 zu nehmen. Gemessen am echten uvicorn 0.35 mit den Argumenten
  des Starters: `FOOBAR`, `CONNECT`, rohe Bytes in Pfad und Abfrage, `Upgrade: foo`, ein
  WebSocket-Handschlag und ein gewöhnliches `GET` schreiben auf ERROR keine Zeile. Mit
  `warning` schrieb dieselbe Messung für jede dieser Anfragen außer dem Handschlag und dem
  `GET` je eine Zeile. Nach dem Quelltext von uvicorn (httptools und websockets) entsteht auf
  ERROR je Anfrage nur dann eine Zeile, wenn die Seite selbst wirft; mit dem Parser h11 gilt
  das nicht in jedem Fall. Ihr Fehlerfang fängt jeden Programmfehler ab; übrig bleibt der
  Fall, dass ihre Antwort da schon begonnen hat. Gemessen schreibt er eine Zeile
  `ASGI callable returned without completing response.` ohne Adresse und Pfad; Art und Stelle
  des Fehlers stehen in `seite.log`. Dazu beantwortet Caddy im Block der Seite jede Anfrage
  mit `Upgrade`-Kopf selbst mit 400 (`@upgrade header Upgrade *` vor
  `reverse_proxy 127.0.0.1:8001`; die Seite hat keine WebSocket-Route). Das ist ein Zusatz,
  der der Seite nur Arbeit abnimmt; klein hält die Datei die Stufe ERROR. Die Zeilen je
  WebSocket-Versuch mit Besucheradresse und Pfad stehen zwei Stufen tiefer (INFO) und kommen
  nicht an. Lässt sich `seite.log` nicht öffnen, stehen hier die Warnungen und Fehler der
  Seite und die Warnungen fremder Bibliotheken; die
  INFO-Zeilen der Seite (etwa zum angelegten Schema) gehen dann verloren. Die Seite hängt
  dann gar nichts an, auch nicht für `bibliotheken.log`. Lässt sich nur `bibliotheken.log`
  nicht öffnen, stehen hier nur die Warnungen fremder Bibliotheken. Bei jedem Start neu, die
  vorige bleibt als `uvicorn.err.vorher.log`.
- `uvicorn.out.log` — bleibt leer (kein Zugriffsprotokoll).

Bleibt die Aufgabe bei `0x00041303` („noch nicht ausgeführt“) und entsteht kein
`start.log`, fehlt dem Konto das Recht „Anmelden als Stapelverarbeitungsauftrag“
(`secpol.msc` → Lokale Richtlinien → Zuweisen von Benutzerrechten). Ein Konto aus
`New-LocalUser` hat es nicht; `scripts\spielerseite_bereitstellen.ps1` setzt es selbst.

Danach hält die Bereitstellung des Managers die Seite bei jedem Update mit: Gibt es die
Aufgabe, stoppt sie die Seite, installiert `spielerseite\requirements.txt` in
`.venv-spielerseite`, richtet die Datenbank ein und startet sie wieder. Von Hand neu starten:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File C:\mc_server_manager\mc_server_manager\scripts\spielerseite_neustarten.ps1
```

Die Stoppwege des Managers (`Manager stoppen.bat`, Neustart, Update) treffen die Seite
nicht: Sie beenden nur Prozesse mit `app.main` in der Kommandozeile.

### 4. Caddy übernehmen und neu starten

```powershell
$neu = "C:\mc_server_manager\mc_server_manager\deploy\Caddyfile"
C:\caddy\caddy.exe validate --config $neu
if ($LASTEXITCODE -eq 0) { Copy-Item -LiteralPath $neu -Destination C:\caddy\Caddyfile -Force; C:\caddy\nssm.exe restart caddy } else { Write-Host "Caddyfile fehlerhaft - nichts kopiert, Caddy laeuft unveraendert weiter." }
Get-NetTCPConnection -LocalPort 2019 -State Listen -ErrorAction SilentlyContinue | Select-Object LocalAddress, LocalPort
```

`validate` prüft die neue Datei, bevor sie den laufenden Stand ersetzt. Übernommen wird sie
nur mit einem Neustart des Dienstes: Das Caddyfile schaltet die Admin-Schnittstelle ab
(`admin off` im globalen Block). Ab Werk lauscht sie ohne Anmeldung auf `localhost:2019`,
und jeder lokale Prozess — auch das Konto `spielerseite` — könnte darüber Caddy umbauen, das
als SYSTEM läuft (etwa einen Datei-Server auf den Repo-Ordner). Die letzte Zeile muss darum
**nichts** ausgeben. Der Neustart unterbricht Manager-Oberfläche und Spielerseite für einen
Augenblick. Beim ersten Start holt Caddy das Zertifikat für
`die-freimarken.mc.friedrich-dietrich.de` (Port 80 muss offen sein).

### 5. Aufruf prüfen

```powershell
Invoke-WebRequest https://die-freimarken.mc.friedrich-dietrich.de/ -UseBasicParsing | Select-Object StatusCode
Invoke-WebRequest https://die-freimarken.mc.friedrich-dietrich.de/datenschutz -UseBasicParsing | Select-Object StatusCode
Get-NetTCPConnection -LocalPort 8001 -State Listen | Select-Object LocalAddress, LocalPort
```

Erwartet: zweimal `200`, und die Seite lauscht nur auf `127.0.0.1`. Dann im Browser
einmal jede Seite öffnen — Start, Ranglisten (jede Liste, jeder Zeitraum), Städte und eine
Stadt, Bannliste, Team, Datenschutz — und im Spiel `/verknuepfen`, den Code auf
`/verknuepfen` eingeben, dann Profil und Meldungen. Das Skript aus Schritt 1 hat jede
Tabelle mit ihren Spalten schon gelesen; erst dieser Rundgang führt aber jede echte Abfrage
der Seite einmal mit den spaltenweisen Rechten des Benutzers `spielerseite` aus. Zeigt eine
Seite „nicht erreichbar“, steht der Grund in `seite.log` (etwa
`SELECT command denied`); dann `lesrechte.json` prüfen und Schritt 1 erneut ausführen.

### 6. Karte: BlueMap 5.29

**Das macht der Manager selbst** (seit 01.12.2026, `app/services/bluemap_service.py`), auf
dem **Kartenserver** — dem Shop-Server (Freimarken → Shop), sonst dem einzigen
Freimarken-Server — und an zwei Stellen:

- **Vor jedem Start**, solange der Server aus ist: Fehlt die Fassung aus
  `deploy\bluemap\karte.yml` in `plugins\`, kommt sie von Modrinth, geheftet an die Kennung
  der Fassung **und** die Prüfsumme (SHA-512) der Datei. Geladen wird in eine Zwischendatei
  ohne `.jar`; erst wenn die Prüfsumme stimmt, liegt die Datei in `plugins\`. Eine
  BlueMap-Datei mit anderer Prüfsumme (andere Fassung, etwa nach „Alle aktualisieren“)
  kommt nach `plugins\bluemap-abgelegt\`; erkannt wird BlueMap an seiner `plugin.yml`, nicht
  am Dateinamen. Scheitert der Download, versucht der Manager es frühestens nach sechs
  Stunden erneut, damit kein Start auf Modrinth wartet. Danach setzt er die Dateien unter
  `plugins\BlueMap\` (unten).
- **Alle fünf Minuten**, solange der Server läuft: Beim ersten Start legt BlueMap seine
  Dateien erst an, mit `accept-download: false`, und rendert nichts. Der Takt setzt sie
  dann und schickt `bluemap reload` an die Konsole. Antwortet BlueMap danach nicht auf
  `127.0.0.1:8100`, schickt er es höchstens alle 15 Minuten erneut und meldet es einmal.

Auf **jedem anderen Freimarken-Server** (ein Klon übernimmt die Markierung und
`plugins\BlueMap\`) schaltet der Manager nur den Webserver von BlueMap ab
(`enabled: false` in `webserver.conf`): Sonst nähme dessen BlueMap den Port 8100, und Caddy
zeigte unter `/karte/` die Welt des Klons. Gibt es mehrere Freimarken-Server und keinen
Shop-Server, richtet der Manager nirgends etwas ein und meldet es.

Was er tut, steht in `data\logs\bluemap-einrichtung.log` (nur Änderungen und Fehler); eine
neue Fehlerlage geht außerdem einmal über den Meldeweg. Abschalten:
`MCSM_BLUEMAP_EINRICHTEN=false` in der `.env` des Managers — dann gilt wieder Handarbeit.

**Welche Karten:** Gerendert werden alle Welten des Plugins: `altfurt`, `markstadt`,
`freistaedte`, `hafenwerder`, `wolkenwerder`, `hochwald`, `kornmark`, `stollenberg`, `vogtei`,
`nether` und `end` (seit 24.12.2026; die letzten beiden mit den Einstellungen von Nether und
Ende). Die Spielerseite verlinkt jede einzeln unter `/karten`
(`/karte/#world_freimarken_<welt>`; heißt der Hauptweltordner nicht `world`:
`FMS_KARTEN_VORSILBE`). Die Liste, ihre Namen im Kartenmenü und die
Reihenfolge stehen in `karte.yml`. Die Kartendateien heißen auf Paper nach dem
Hauptweltordner, nicht nach der Welt: Die Karte von `altfurt` ist
`maps\<level-name>_freimarken_altfurt.conf` mit `dimension: "freimarken:altfurt"`. Der
Manager wählt darum nach der Zeile `dimension:`. Jede andere Karte legt er nach
`maps-aus\` (BlueMap liest nur `maps\`; gelöscht wird nichts). Fehlt eine —
BlueMap legt Karten nur für die Welten an, die bei seinem ersten Start schon geladen sind —,
entsteht sie aus der Karte der Oberwelt.

**Was er setzt** (die Tafel `EINSTELLUNGEN` im Dienst; die Datenschutzerklärung der Seite
beschreibt genau das, eine Probe hält beide zusammen). Die Dateien sind HOCON und werden
zeilenweise geändert; ihre Erklärungen bleiben stehen.

- `core.conf`: `accept-download: true` (zugestimmt am 28.11.2026).
- `webserver.conf`: `ip: "127.0.0.1"` und `port: 8100` — BlueMap lauscht nur lokal, Caddy
  reicht `/karte/` dorthin weiter. `ip` steht ab Werk nicht in der Datei (dann gilt
  `0.0.0.0`) und wird angehängt. Das Zugriffsprotokoll (`file` im Abschnitt `log`) wird
  auskommentiert; ohne die Zeile protokolliert BlueMap nichts. `enabled: true`, und
  `webroot` ist fest `bluemap/web` (unten).
- `plugin.conf`: `live-player-markers` bleibt `true`.
  - `hide-different-world: true` (ab Werk `false`): Sonst steht in `live/players.json`
    **jeder** Karte auch jeder Spieler aus einer anderen Welt, mit Koordinaten — auch aus
    Welten ohne Karte (eine Welt außerhalb des Plugins). Mit `true` nur die Spieler in der Welt der Karte.
  - `skin-download` bleibt `true` (ab Werk; Skins auf der Karte an, entschieden
    28.11.2026): Der Server holt beim Beitritt jedes Spielers dessen Skin von Mojangs
    Servern, übermittelt dafür die UUID und legt je Karte ein Kopfbild unter
    `assets\playerheads\<UUID>.png` ab (Quelle: `PlayerSkinUpdater`, `FileMapStorage`).
    Das Bild ist öffentlich abrufbar und bleibt liegen. Die Datenschutzerklärung nennt
    beides; wer den Schalter auf `false` stellt, ändert sie mit.
  - Was bleibt und sich nicht abschalten lässt: `players.json` nennt je Spieler in der Welt
    der Karte Name, UUID, Position und Blickrichtung (Quelle: `LivePlayersDataSupplier`).
- `webapp.conf`:
  - `use-cookies: false` (ab Werk `true`): Sonst schreibt die Webapp gleich beim ersten
    Aufruf ihre Anzeigeeinstellungen in den Speicher des Browsers (`localStorage`, Einträge
    `bluemap-…`). Einzige Ausnahme in der Quelle: Der Knopf zum Zurücksetzen der
    Einstellungen legt auch dann einen Eintrag `bluemap-resetSettings` an.
  - `update-settings-file: true` (ab Werk): Nur dann landen beide Einstellungen in der
    `settings.json`, die die Webapp liest.
  - `webroot: "bluemap/web"` hier und in `webserver.conf`, fest: Der Wert stünde sonst in
    einer Datei des Servers, und ein `.` lieferte unter `/karte/` den ganzen Serverordner
    aus — `server.properties`, die `config.yml` des Plugins mit dem Datenbankkennwort.
  - `scripts` bekommt `"freimarken-hinweis.js"`, und die Datei aus `deploy\bluemap\` liegt
    in `bluemap\web` im Ordner des Servers (geprüft, dass er auch über einen Verweis im
    Serverordner liegt). Sie zeigt unten links Impressum, Datenschutz und „Nicht
    von Mojang oder Microsoft betrieben.“ — die Fußzeile der Spielerseite erreicht die Karte
    nicht, denn Caddy reicht `/karte/` direkt an BlueMap weiter. Die Datei lädt nichts nach
    und speichert nichts. Nach einem Update aus dem Repo legt der Takt die neue Fassung hin.

Die Schlüssel stehen im BlueMap-Wiki (<https://bluemap.bluecolored.de/wiki/configs/Plugin.html>,
<https://bluemap.bluecolored.de/wiki/configs/Webapp.html>) und in den Vorlagen der Quelle
zum Tag `v5.29` (`common/src/main/resources/de/bluecolored/bluemap/config/`).

**Prüfen** (nach dem ersten Start und spätestens fünf Minuten danach; das erste Rendern der
Welten dauert eine Weile):

```powershell
$server = "C:\mc_server_manager\mc_server_manager\managed_servers\<Ordner des Freimarken-Servers>"
Get-Content C:\mc_server_manager\mc_server_manager\data\logs\bluemap-einrichtung.log -Tail 20
Get-NetTCPConnection -LocalPort 8100 -State Listen | Select-Object LocalAddress, LocalPort
Invoke-WebRequest https://die-freimarken.mc.friedrich-dietrich.de/karte/ -UseBasicParsing | Select-Object StatusCode
Invoke-WebRequest https://die-freimarken.mc.friedrich-dietrich.de/karte/freimarken-hinweis.js -UseBasicParsing | Select-Object StatusCode
$einstellungen = [System.IO.File]::ReadAllText((Join-Path $server "bluemap\web\settings.json"))
($einstellungen -match '"useCookies"\s*:\s*false'), ($einstellungen -match 'freimarken-hinweis\.js')
```

Erwartet: im Protokoll `bluemap reload gesendet` und keine `FEHLER`-Zeile, dann `127.0.0.1`,
zweimal `200`, zweimal `True`. Zeigt die zweite Zeile `0.0.0.0`, hat BlueMap den Schlüssel
`ip` nicht übernommen (**Schlüsselname prüfen**). Im Browser unter `/karte/` muss unten
links die Leiste stehen.
