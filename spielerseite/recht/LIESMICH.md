# Rechtstexte des Shops

Hier liegen AGB, Widerrufsbelehrung und Muster-Widerrufsformular des Shops (Plan 12b.7).
Dieselben Dateien zeigt die Spielerseite unter `/agb`, `/widerruf` und `/widerruf/formular`,
und der Manager schickt sie mit der Vertragsbestätigung per Mail. Einen zweiten Rechtstext
gibt es nirgends.

- `entwurf/` ist der Arbeitsstand. Er gilt nie: Die Seite zeigt ihn mit dem Banner
  „Entwurf - nicht in Kraft“, und der Shop bleibt zu.
- `<fassung>/` (etwa `2026-12-01/`) ist eine freigegebene Fassung. Sie wird nach der
  Freigabe **nie mehr geändert**; jede Bestellung speichert, welcher Fassung sie zugestimmt
  hat. Eine Änderung ist immer eine neue Fassung.

## Format der Dateien

`agb.txt`, `widerruf.txt`, `widerrufsformular.txt`: UTF-8 ohne BOM, Zeilenende LF. Absätze
durch eine Leerzeile getrennt, eine Überschrift ist eine Zeile mit `## ` am Anfang, ein
Aufzählungspunkt eine Zeile mit `- `. Platzhalter, gefüllt aus den Betreiberangaben im
Manager: `{betreiber_name}` `{betreiber_anschrift}` `{betreiber_mail}` `{betreiber_telefon}`
`{bearbeitungszeit}`. Keine echte Mailadresse, keine Anschrift und kein Name im Text — das
Repo ist öffentlich.

Jede Stelle, die ein Anwalt ansehen muss, steht im Entwurf als eigene Zeile
`PRUEFEN LASSEN: ...`.

## Eine Fassung freigeben

1. Den Entwurf prüfen lassen. Jede Zeile `PRUEFEN LASSEN: ...` klären, den Text im Entwurf
   anpassen und die Zeile löschen. Eine Fassung mit einer solchen Zeile gibt man nicht frei.
2. Namen der Fassung wählen: nur `a-z`, `0-9`, Punkt und Strich, etwa das Datum, ab dem
   sie gilt. Ein Name wird nie zweimal vergeben.
3. Den Ordner kopieren (PowerShell im Repo-Ordner):

   ```powershell
   Copy-Item -Recurse spielerseite\recht\entwurf spielerseite\recht\2026-12-01
   ```

4. Die Hashzeilen bilden — SHA-256 jeder Datei, so wie sie im Repo liegt (LF):

   ```powershell
   Get-FileHash -Algorithm SHA256 spielerseite\recht\2026-12-01\*.txt | ForEach-Object { $_.Hash.ToLower() + "  " + (Split-Path $_.Path -Leaf) }
   ```

   Die drei Hashes kommen als neuer Eintrag unter `fassungen` in `freigaben.json` (in
   diesem Ordner), in derselben Form wie der vorhandene:

   ```json
   "2026-12-01": {"agb.txt": "<64 hex>", "widerruf.txt": "<64 hex>",
                  "widerrufsformular.txt": "<64 hex>"}
   ```

   Dieselbe Datei lesen Spielerseite und Manager. Ändert sich danach eine Datei der
   Fassung, stimmt ihr Hash nicht mehr: Die Probe wird rot, der Shop bleibt zu, und der
   Manager hält jede Vertragsbestätigung dieser Fassung an.
   Achtung: `Get-FileHash` rechnet über die Bytes. `.gitattributes` hält diesen Ordner in
   jedem Checkout auf LF, auch bei `core.autocrlf`; speichert aber ein Editor die Kopie mit
   CRLF, kommt ein anderer Hash heraus.
5. Ordner und Tafel committen und den Stand auf den Server bringen.
6. Im Manager auf der Seite **Shop** die Fassung auswählen. Erst damit gilt sie; die
   Auswahl zeigt nur Fassungen aus `freigaben.json`, deren Dateien zu den Hashes passen,
   und daneben steht, ob die eingetragene auf der Seite gilt.

Eine alte Fassung wird nie gelöscht: Sie ist der Nachweis für jede Bestellung, die ihr
zugestimmt hat.
