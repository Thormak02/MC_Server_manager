"""Gutscheincodes aus der Serverausgabe schwaerzen - Befehlszeilen und jede andere Zeile.

Paper schreibt jeden Spielerbefehl VOR der Ausfuehrung als
"<Name> issued server command: /<befehl> ..." auf stdout und in latest.log
(spigot.yml commands.log, ab Werk an). Tippt ein Spieler dort seinen
Gutscheincode und wird er nicht eingeloest (Abklingzeit, Stoerung, Tippfehler
im Befehlsnamen, ein Server ohne Freimarken), steht ein noch gueltiger Code
im Protokoll - lesbar fuer jeden, der Konsole oder Logs des Servers sehen darf.

Die Regel ist WORTGLEICH mit der im Plugin (Befehlszeile.java im Kern, ohne
log4j). Der Manager braucht sie trotzdem selbst: Ein Server ohne das Plugin
(die Lobby) filtert nichts, und Altbestand auf der Platte auch nicht. Fuer
Zeilen MIT Befehlsmarke ergeben beide Fassungen dieselbe Zeile, und
tests/test_log_maske.py liest die Beispielpaare aus BefehlszeileTest.java und
rechnet sie hier nach. Zeilen OHNE Marke laesst das Plugin stehen, hier gilt
Regel 3.

EINE Funktion, ``schwaerze_befehlszeile``. Jeder Weg, auf dem Serverausgabe
gespeichert oder gezeigt wird, ruft sie; eine zweite Fassung der Regel gibt
es im Manager nicht. Der Name ist aelter als Regel 3 - sie schwaerzt jede Zeile.

Zeilen mit der Marke (ohne Gross/Klein), wortgleich mit dem Plugin:

* Regel 1: Steht dort der Befehl gutschein oder frage (auch mit Namensraum)
  und folgt danach noch etwas, wird alles hinter dem Befehlswort durch " ****"
  ersetzt. Der Befehl allein bleibt stehen. /frage traegt den Fragetext an die
  Auskunft [19.12.2026, R56].
* Regel 2: Danach wird im Rest der Zeile (hinter der Marke) jeder Block, der
  wie ein Code aussieht, durch "****" ersetzt: 16 Zeichen aus dem ALPHABET
  in Vierergruppen mit bis zu drei Leerzeichen oder Strichen dazwischen. Das
  faengt den Code auch hinter einem vertippten Befehlsnamen.

Jede andere Zeile, nur im Manager [01.12.2026, Entscheidung des Betreibers]:

* Regel 3: Jeder Block, der wie ein Code aussieht, wird "****" - in der GANZEN
  Zeile. Tippt ein Spieler seinen Code ohne Schraegstrich in den Chat, steht
  er sonst roh in Konsole, Logseite, Mitschnitt (und damit auf der NAS),
  Sicherung und KI-Auszug, auch auf Servern ohne Freimarken.

Fuer Regel 2 und 3 gilt dasselbe:

* Getrennt wird NUR mit Leerzeichen und Strich - genau die zwei Zeichen, die
  /gutschein herausnimmt [01.12.2026, Entscheidung des Betreibers]. Vorher
  trennte jedes Zeichen ausser Buchstabe, Ziffer und Zeilenende, und Regel 3
  traf an den Mitschnitten der NAS (101.116 Zeilen) 414 Zeilen, fast alle
  Stacktraces ("java.base/java.lang" wurde "****"). Seitdem sind es 147 Zeilen,
  alle CamelCase-Namen mit 16 Zeichen ("FMLServerHandler", "BetterHappyGhast")
  oder ein Satz wie "3496 advancements". Das ist angenommen.
* Ausgenommen ist ein Fenster, das eine UUID (8-4-4-4-12 hex) beruehrt -
  "UUID of player Anna is ..." steht bei jedem Beitritt im Log, und etwa jede
  fuenfte UUID traegt so einen Block. Ein Code neben einer UUID hat sein
  eigenes Fenster und wird geschwaerzt.
* Geschwaerzt wird die VEREINIGUNG aller Fenster, nicht nur das erste von
  links: In "/msg AnnaBert ABCD-EFGH-JKLM-NPQR" passt schon "AnnaBert ABCD-
  EFGH", und von links genommen blieb "****-JKLM-NPQR" stehen (Gutachten g1,
  Fund 2). Ein Wort aus vier (acht, zwoelf) Codezeichen, das nur durch
  Leerzeichen oder Strich vom Code getrennt ist, wird dabei mitgeschwaerzt.

Gross/Klein, Leerraum und Zeichenklassen gelten nur fuer ASCII (re.ASCII),
so wie Java sie ohne UNICODE_CASE liest - sonst passte hier zum Beispiel das
Kelvinzeichen auf ein K und dort nicht.

Die Funktion ist idempotent: zweimal angewandt ist wie einmal. Darum darf
derselbe Text auf zwei Wegen (Mitschnitt beim Schreiben, Logseite beim Lesen)
durch sie laufen.
"""

from __future__ import annotations

import gzip
import re
import zlib
from pathlib import Path
from typing import Iterator

MASKE = "****"

# Die Marke, an der eine Befehlszeile erkannt wird.
_MARKE = re.compile(r"issued server command:", re.IGNORECASE | re.ASCII)

# Regel 1 (abgeschrieben aus dem Reparaturvertrag): /gutschein und, seit dem 19.12.2026
# (R56), /frage - deren Text ist die Frage an die Auskunft und gehoert nicht ins Protokoll.
# Der Name ist aelter als /frage.
_GUTSCHEINBEFEHL = re.compile(
    r"(?i)(issued server command: /(?:[a-z0-9_.\-]+:)?(?:gutschein|frage))(?=\s|$)",
    re.ASCII)

# Regel 2 und 3: der Block, der wie ein Code aussieht. WORTGLEICH mit CODEMUSTER in
# Befehlszeile.java; die Proben lesen jene Zeile und vergleichen. Getrennt wird nur mit
# Leerzeichen und Strich [01.12.2026] - genau das, was /gutschein herausnimmt.
_CODEBLOCK_MUSTER = (
    r"(?<![0-9A-Z])[2-9A-HJ-NP-Z]{4}(?:[ -]{0,3}[2-9A-HJ-NP-Z]{4}){3}"
    r"(?![0-9A-Z])")
_CODEBLOCK = re.compile(r"(?i)" + _CODEBLOCK_MUSTER, re.ASCII)

# Dasselbe Muster als Fenster an JEDER Stelle (ein Vorausblick findet auch
# ueberlappende), und die UUID, in der kein Code steht - beide wortgleich im Plugin.
_CODEFENSTER = re.compile(r"(?i)(?=(" + _CODEBLOCK_MUSTER + r"))", re.ASCII)
_UUID = re.compile(
    r"(?i)(?<![0-9A-Z])[0-9A-F]{8}-[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{12}"
    r"(?![0-9A-Z])", re.ASCII)


def _schwaerze_bloecke(zeile: str) -> str:
    """Regel 2 (im Rest einer Befehlszeile) und Regel 3 (in jeder anderen Zeile): jedes
    Codefenster ausser denen, die eine UUID beruehren, ueberlappende zu EINEM "****"
    zusammengefasst. Wortgleich mit Befehlszeile.spannen im Plugin."""
    if not _CODEBLOCK.search(zeile):
        return zeile
    uuids = [treffer.span() for treffer in _UUID.finditer(zeile)]
    spannen: list[list[int]] = []
    for treffer in _CODEFENSTER.finditer(zeile):
        anfang, schluss = treffer.span(1)
        # Auch ein Fenster, das nur HINEINREICHT ("Anna 2345abcd-6789" vor dem Rest der
        # UUID), bleibt stehen: Geschwaerzt waere die UUID keine mehr, und ein zweiter
        # Durchgang naehme sich ihren Rest - die Regel waere nicht mehr idempotent. Ein
        # Code daneben hat sein eigenes Fenster, das die UUID nicht beruehrt.
        if any(anfang < b and a < schluss for a, b in uuids):
            continue
        if spannen and anfang < spannen[-1][1]:
            spannen[-1][1] = max(spannen[-1][1], schluss)
        else:
            spannen.append([anfang, schluss])
    if not spannen:
        return zeile
    teile: list[str] = []
    bis = 0
    for anfang, schluss in spannen:
        teile += [zeile[bis:anfang], MASKE]
        bis = schluss
    teile.append(zeile[bis:])
    return "".join(teile)


def schwaerze_befehlszeile(zeile: str) -> str:
    """Den Gutscheincode aus einer Zeile der Serverausgabe nehmen.

    Eine Befehlszeile nach Regel 1 und 2 (wie im Plugin), jede andere nach Regel 3.
    Ein Text mit mehreren Zeilen wird Zeile fuer Zeile behandelt; die Umbrueche
    (auch "\\r\\n") bleiben, wie sie sind. Ein Zeilenende zaehlt nicht als "danach
    folgt noch etwas" - sonst waere "/gutschein" mit Umbruch eine andere Zeile als
    ohne.
    """
    if not zeile:
        return zeile
    if "\n" in zeile:
        return "\n".join(schwaerze_befehlszeile(teil) for teil in zeile.split("\n"))
    ende = ""
    if zeile.endswith("\r"):
        zeile, ende = zeile[:-1], "\r"
    if not _MARKE.search(zeile):
        return _schwaerze_bloecke(zeile) + ende

    befehl = _GUTSCHEINBEFEHL.search(zeile)
    if befehl and zeile[befehl.end():]:
        zeile = zeile[:befehl.end()] + " " + MASKE

    marke = _MARKE.search(zeile)
    if marke:
        kopf, rest = zeile[:marke.end()], zeile[marke.end():]
        # Die Fenster-Vereinigung und nicht "von links ohne Ueberlappung": Sonst
        # wurde "/msg AnnaBert ABCD-EFGH-JKLM-NPQR" zu "/msg ****-JKLM-NPQR".
        zeile = kopf + _schwaerze_bloecke(rest)
    return zeile + ende


def _ist_protokollname(name: str) -> bool:
    """Die Namensregel der Protokolle, ohne den Ordner: jede .log und jeder Name mit
    ".log." darin. ``name`` ist schon gelesen wie in ``ist_protokolldatei`` - klein,
    ohne NTFS-Datenstrom, ohne Punkte und Leerzeichen am Ende.

    EINE Regel fuer zwei Nutzer [01.12.2026, Gutachten m1 Fund 1]: ``ist_protokolldatei``
    fragt sie fuer den letzten Pfadteil, ``ist_archiv`` fuer den Namen ohne ".gz" - dort
    steht, warum nicht ``ist_protokolldatei`` selbst.
    """
    return name.endswith(".log") or ".log." in name


def ist_protokolldatei(relativer_pfad: str) -> bool:
    """Ist diese Datei im Serverordner ein Protokoll, das Serverausgabe traegt?

    Fuer die Wege, die beliebige Dateien zeigen oder herausgeben (Dateiansicht,
    Dateidownload): logs/ und crash-reports/ ganz, sonst jede .log und jeder Name mit
    ".log." darin. Gefragt werden soll mit dem AUFGELOESTEN Pfad, damit
    "logs/../logs/x" oder ein Kurzname nicht vorbeikommt. Was hinter einem Doppelpunkt
    im Namen steht (ein NTFS-Datenstrom), zaehlt nicht zum Namen.

    ".log." im Namen [01.12.2026, Gutachten g1 Fund 4]: Ein rotiertes oder umbenanntes
    Log ausserhalb von logs/ traegt dieselbe Serverausgabe - latest.log.gz,
    latest.log.bak, latest.log.old, server.log.1. Bis dahin zaehlten nur .log und
    .log.gz, und die anderen gingen roh hinaus: ueber den Dateidownload an jeden mit
    Leserecht und in jede Vollsicherung. Der Punkt VOR "log" gehoert zur Regel, sonst
    waeren catalog.json, blog.txt und changelog.md Protokolle. NICHT erkannt werden
    Chatlogs eines Plugins als .txt und Datenbanken (CoreProtect) - die tragen keine
    Endung, an der man sie erkennt.
    """
    teile = [t for t in (relativer_pfad or "").replace("\\", "/").lower().split("/")
             if t and t != "."]
    if not teile:
        return False
    name = teile[-1].split(":", 1)[0].rstrip(" .")
    return teile[0] in {"logs", "crash-reports"} or _ist_protokollname(name)


# Endungen eines Archivs [01.12.2026, Punkt 36]. In ein Archiv sieht die Schwaerzung
# nicht hinein - ein Log darin ginge Byte fuer Byte hinaus, und gepackt traefe auch
# geschwaerzter_dateistrom nichts. .gz zaehlt mit, nur ein gepacktes Protokoll nicht
# (siehe ist_archiv): Das entpackt, schwaerzt und packt geschwaerzter_dateistrom. Eine
# .tar.gz endet auf .gz, eine .tar.xz auf .xz.
ARCHIV_ENDUNGEN = (".zip", ".tar", ".tgz", ".gz", ".7z", ".rar",
                   ".bz2", ".tbz2", ".xz", ".txz", ".zst")


def ist_archiv(relativer_pfad: str) -> bool:
    """Ist diese Datei ein Archiv, das ein ungeschwaerztes Protokoll tragen kann?

    Fuer Dateidownload, Logseite und Sicherung: Ein Archiv aus dem Serverordner bekommt
    nur, wer Dateien bearbeiten darf (Entscheidung des Betreibers, 01.12.2026), und dann
    Byte fuer Byte. Der Name wird gelesen wie in ``ist_protokolldatei`` - ohne
    Gross/Klein, ohne NTFS-Datenstrom, ohne Punkte und Leerzeichen am Ende, die Windows
    beim Oeffnen ohnehin fallen laesst.

    EIN GEPACKTES PROTOKOLL IST KEIN ARCHIV [01.12.2026, Gutachten r1 Fund 2]: eine .gz,
    deren Name ohne ".gz" nach der Namensregel (``_ist_protokollname``) ein Protokoll ist
    und selbst keine weitere Archivendung traegt - 2026-11-28-1.log.gz, latest.log.1.gz,
    proxy.log.0.gz, latest.log.old.gz. Die entpackt, schwaerzt und packt
    ``geschwaerzter_dateistrom``. Bis dahin galt das nur fuer *.log.gz: Die anderen gab
    es ohne Dateirecht gar nicht und mit Dateirecht roh ueber Dateidownload und
    Logseite, waehrend Logansicht und Sicherung sie entpackten und schwaerzten.
    x.tar.gz, x.log.tar.gz und x.tgz bleiben Archiv. Gefragt wird mit dem NAMEN allein,
    ohne den Ordner: Dateidownload und Logseite fragen auch mit dem blossen Dateinamen,
    und logs/x.gz waere sonst je nach Frage beides. Darum auch NUR die Namensregel und
    nicht ``ist_protokolldatei``: Die nimmt das erste Pfadstueck als Ordner, und logs.gz
    (``tar czf logs.gz logs``) oder crash-reports.gz waeren dann ein gepacktes
    Protokoll statt eines Archivs [Gutachten m1 Fund 1].
    """
    teile = [t for t in (relativer_pfad or "").replace("\\", "/").lower().split("/")
             if t and t != "."]
    if not teile:
        return False
    name = teile[-1].split(":", 1)[0].rstrip(" .")
    if not name.endswith(ARCHIV_ENDUNGEN):
        return False
    if name.endswith(".gz"):
        stamm = name[:-len(".gz")].rstrip(" .")
        if _ist_protokollname(stamm) and not stamm.endswith(ARCHIV_ENDUNGEN):
            return False
    return True


# Die Absage fuer ein Archiv ohne Dateirecht - EIN Satz fuer Dateidownload und Logseite,
# damit dieselbe Regel nicht an zwei Stellen verschieden begruendet wird.
ARCHIV_NUR_MIT_DATEIRECHT = ("Archive aus dem Serverordner gibt es nur mit dem Recht, "
                             "Dateien zu bearbeiten: In ein Archiv sieht die Schwaerzung "
                             "der Protokolle nicht hinein.")


def anhang_kopf(dateiname: str) -> dict[str, str]:
    """Der Content-Disposition-Kopf fuer einen Download - gebaut wie in Starlettes
    FileResponse, das die geschwaerzten Downloads vorher waren."""
    from urllib.parse import quote

    kodiert = quote(dateiname)
    if kodiert != dateiname:
        return {"Content-Disposition": f"attachment; filename*=utf-8''{kodiert}"}
    return {"Content-Disposition": f'attachment; filename="{dateiname}"'}


def geschwaerzter_dateistrom(pfad: Path, *, block: int = 64 * 1024) -> Iterator[bytes]:
    """Eine Protokolldatei geschwaerzt ausliefern - fuer einen Download.

    Gelesen wird in Bytes, Zeile fuer Zeile; nur eine geschwaerzte Zeile wird neu
    kodiert. Jede andere geht Byte fuer Byte so hinaus, wie sie auf der Platte steht.
    Eine .gz wird entpackt, geschwaerzt und wieder gepackt, damit der Download die
    Form behaelt, die sein Name verspricht.

    Ein abgebrochenes Archiv endet den Strom dort, wo es nicht mehr lesbar ist:
    Ungeschwaerzt hinausgeben darf man den Rest nicht, und eine halbe Antwort ist
    besser als eine 500-Seite mitten im Download.
    """
    gepackt = pfad.name.lower().endswith(".gz")
    packer = zlib.compressobj(wbits=31) if gepackt else None   # 16 + 15: gzip-Huelle

    def _hinaus(daten: bytes) -> bytes:
        return packer.compress(daten) if packer is not None else daten

    sammel: list[bytes] = []
    groesse = 0
    oeffne = gzip.open if gepackt else open
    try:
        with oeffne(pfad, "rb") as quelle:
            for roh in quelle:
                text = roh.decode("utf-8", errors="surrogateescape")
                neu = schwaerze_befehlszeile(text)
                if neu != text:
                    roh = neu.encode("utf-8", errors="surrogateescape")
                sammel.append(roh)
                groesse += len(roh)
                if groesse >= block:
                    stueck = _hinaus(b"".join(sammel))
                    sammel, groesse = [], 0
                    if stueck:
                        yield stueck
    except (OSError, EOFError, zlib.error):
        pass
    rest = _hinaus(b"".join(sammel)) if sammel else b""
    if packer is not None:
        rest += packer.flush()
    if rest:
        yield rest
