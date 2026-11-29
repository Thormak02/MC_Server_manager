"""Gutscheincodes aus den Befehlszeilen der Serverausgabe schwaerzen.

Paper schreibt jeden Spielerbefehl VOR der Ausfuehrung als
"<Name> issued server command: /<befehl> ..." auf stdout und in latest.log
(spigot.yml commands.log, ab Werk an). Tippt ein Spieler dort seinen
Gutscheincode und wird er nicht eingeloest (Abklingzeit, Stoerung, Tippfehler
im Befehlsnamen, ein Server ohne Freimarken), steht ein noch gueltiger Code
im Protokoll - lesbar fuer jeden, der Konsole oder Logs des Servers sehen darf.

Die Regel ist WORTGLEICH mit der im Plugin (Teil A der Reparaturrunde, Kern
ohne log4j). Der Manager braucht sie trotzdem selbst: Ein Server ohne das
Plugin (die Lobby) filtert nichts, und Altbestand auf der Platte auch nicht.

EINE Funktion, ``schwaerze_befehlszeile``. Jeder Weg, auf dem Serverausgabe
gespeichert oder gezeigt wird, ruft sie; eine zweite Fassung der Regel gibt
es im Manager nicht.

Angefasst werden nur Zeilen mit der Marke (ohne Gross/Klein):

* Regel 1: Steht dort der Befehl gutschein (auch mit Namensraum) und folgt
  danach noch etwas, wird alles hinter dem Befehlswort durch " ****" ersetzt.
  Der Befehl allein bleibt stehen.
* Regel 2: Danach wird im Rest der Zeile (hinter der Marke) jeder Block, der
  wie ein Code aussieht, durch "****" ersetzt: 16 Zeichen aus dem ALPHABET
  in Vierergruppen mit bis zu drei Trennzeichen dazwischen. Das faengt den
  Code auch hinter einem vertippten Befehlsnamen.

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

# Regel 1 (abgeschrieben aus dem Reparaturvertrag).
_GUTSCHEINBEFEHL = re.compile(
    r"(?i)(issued server command: /(?:[a-z0-9_.\-]+:)?gutschein)(?=\s|$)", re.ASCII)

# Regel 2 (abgeschrieben aus dem Reparaturvertrag).
_CODEBLOCK = re.compile(
    r"(?i)(?<![0-9A-Z])[2-9A-HJ-NP-Z]{4}(?:[^0-9A-Z\r\n]{0,3}[2-9A-HJ-NP-Z]{4}){3}"
    r"(?![0-9A-Z])", re.ASCII)


def schwaerze_befehlszeile(zeile: str) -> str:
    """Den Gutscheincode aus einer Befehlszeile nehmen. Andere Zeilen bleiben gleich.

    Ein Text mit mehreren Zeilen wird Zeile fuer Zeile behandelt; die Umbrueche
    (auch "\\r\\n") bleiben, wie sie sind. Ein Zeilenende zaehlt nicht als "danach
    folgt noch etwas" - sonst waere "/gutschein" mit Umbruch eine andere Zeile als
    ohne.
    """
    if not zeile or not _MARKE.search(zeile):
        return zeile
    if "\n" in zeile:
        return "\n".join(schwaerze_befehlszeile(teil) for teil in zeile.split("\n"))
    ende = ""
    if zeile.endswith("\r"):
        zeile, ende = zeile[:-1], "\r"

    befehl = _GUTSCHEINBEFEHL.search(zeile)
    if befehl and zeile[befehl.end():]:
        zeile = zeile[:befehl.end()] + " " + MASKE

    marke = _MARKE.search(zeile)
    if marke:
        kopf, rest = zeile[:marke.end()], zeile[marke.end():]
        zeile = kopf + _CODEBLOCK.sub(MASKE, rest)
    return zeile + ende


def ist_protokolldatei(relativer_pfad: str) -> bool:
    """Ist diese Datei im Serverordner ein Protokoll, das Serverausgabe traegt?

    Fuer die Wege, die beliebige Dateien zeigen oder herausgeben (Dateiansicht,
    Dateidownload): logs/ und crash-reports/ ganz, sonst jede .log und .log.gz.
    Gefragt werden soll mit dem AUFGELOESTEN Pfad, damit "logs/../logs/x" oder ein
    Kurzname nicht vorbeikommt. Was hinter einem Doppelpunkt im Namen steht (ein
    NTFS-Datenstrom), zaehlt nicht zum Namen.
    """
    teile = [t for t in (relativer_pfad or "").replace("\\", "/").lower().split("/")
             if t and t != "."]
    if not teile:
        return False
    name = teile[-1].split(":", 1)[0].rstrip(" .")
    return teile[0] in {"logs", "crash-reports"} or name.endswith((".log", ".log.gz"))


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
