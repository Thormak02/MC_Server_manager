"""Die Rechtstexte des Shops - AGB, Widerrufsbelehrung, Muster-Widerrufsformular.

WO SIE STEHEN
Als Textdateien unter ``FMS_RECHT_ORDNER`` (ab Werk ``spielerseite/recht/``): der Entwurf in
``entwurf/``, jede freigegebene Fassung in einem eigenen Ordner ``<fassung>/``, der danach
nie mehr geändert wird. Dieselben Dateien liest der Manager für die Vertragsbestätigung per
Mail - es gibt keinen zweiten Rechtstext.

WANN EINE FASSUNG GILT (``fassung_gilt``)
Nur wenn ALLES stimmt: Der Name hat die Form einer Fassung (``[a-z0-9.-]``, nicht
``entwurf``), er steht in ``FREIGEGEBEN``, sein Ordner existiert, darin liegen GENAU die
Dateien der Tafel, und jede hat den SHA-256 aus der Tafel. Eine nachträglich geänderte Datei
ist damit keine freigegebene mehr. Den Namen trägt der Manager in ``shop_einstellungen``
ein; verglichen wird er hier mit der Tafel - nicht bloß auf "nicht leer" geprüft (Notiz
zustimmung-braucht-eine-fassung).

DIE TAFEL IST HEUTE LEER: Es gibt keine freigegebene Fassung, der Shop bleibt zu, und die
Seiten zeigen den Entwurf mit dem Banner "Entwurf – nicht in Kraft". Eine Freigabe ist ein
neuer Ordner UND eine neue Zeile hier, je Datei mit ihrem SHA-256.

AUFBAU EINER DATEI
UTF-8, Absätze durch eine Leerzeile getrennt; eine Zeile mit ``## `` am Anfang ist eine
Überschrift, eine mit ``- `` ein Punkt einer Aufzählung. Die Platzhalter
(``{betreiber_name}`` ...) setzt ``bloecke`` NACH dem Zerlegen ein: Ein Wert aus der Tabelle
kann so keine Überschrift oder Aufzählung bilden, und HTML wird er nie (die Vorlagen
maskieren alles).
"""
from __future__ import annotations

import hashlib
import re
from dataclasses import dataclass, field
from pathlib import Path

DATEIEN = ("agb.txt", "widerruf.txt", "widerrufsformular.txt")
ENTWURF = "entwurf"

MUSTER_FASSUNG = re.compile(r"[a-z0-9][a-z0-9.-]{0,31}")

# Die freigegebenen Fassungen: Fassung -> {Datei: SHA-256 hexadezimal klein}. Heute keine.
# Ein Eintrag (Ablauf in recht/LIESMICH.md, die Hashes aus Schritt 4) hat diese Form:
#   "2026-12-01": {"agb.txt": "<64 hex>", "widerruf.txt": "<64 hex>",
#                  "widerrufsformular.txt": "<64 hex>"},
# test_rechtstexte hält jeden Eintrag gegen den echten Ordner (SHA-256, keine Prüfzeile).
FREIGEGEBEN: dict[str, dict[str, str]] = {}

PLATZHALTER = ("betreiber_name", "betreiber_anschrift", "betreiber_mail", "betreiber_telefon",
               "bearbeitungszeit")
# Was für einen Platzhalter steht, dessen Wert der Manager (noch) nicht eingetragen hat.
OHNE_WERT = "[noch nicht eingetragen]"


def summe(pfad: Path) -> str:
    return hashlib.sha256(pfad.read_bytes()).hexdigest()


def fassung_gilt(fassung: str | None, ordner: Path) -> bool:
    """Ist das eine freigegebene Fassung, deren Dateien unverändert daliegen?"""
    name = str(fassung or "")
    if not MUSTER_FASSUNG.fullmatch(name) or name == ENTWURF or ".." in name:
        return False
    tafel = FREIGEGEBEN.get(name)
    if not tafel or set(tafel) != set(DATEIEN):
        return False
    pfad = ordner / name
    try:
        if not pfad.is_dir():
            return False
        if {p.name for p in pfad.iterdir() if p.is_file()} != set(tafel):
            return False
        return all(summe(pfad / datei) == erwartet for datei, erwartet in tafel.items())
    except OSError:
        return False


def lies(ordner: Path, fassung: str, datei: str) -> str | None:
    """Der Text einer Datei der Fassung (oder des Entwurfs) - None, wenn er fehlt."""
    if datei not in DATEIEN or (fassung != ENTWURF and not fassung_gilt(fassung, ordner)):
        return None
    try:
        return (ordner / fassung / datei).read_text(encoding="utf-8")
    except (OSError, UnicodeDecodeError):
        return None


@dataclass
class Block:
    art: str                       # "ueberschrift", "absatz" oder "liste"
    zeilen: list[str] = field(default_factory=list)


def _setze(text: str, werte: dict[str, str]) -> str:
    for name in PLATZHALTER:
        wert = str(werte.get(name) or "").strip() or OHNE_WERT
        text = text.replace("{" + name + "}", wert)
    return text


def bloecke(text: str, werte: dict[str, str]) -> list[Block]:
    """Der Text als Folge von Überschriften, Absätzen und Aufzählungen - mit eingesetzten
    Platzhaltern. Ein Absatz behält seine Zeilenumbrüche (die Vorlage zeigt sie)."""
    ergebnis: list[Block] = []
    offen: Block | None = None
    for roh in text.replace("\r\n", "\n").replace("\r", "\n").split("\n"):
        zeile = roh.rstrip()
        if not zeile.strip():
            offen = None
            continue
        if zeile.startswith("## "):
            ergebnis.append(Block("ueberschrift", [_setze(zeile[3:].strip(), werte)]))
            offen = None
            continue
        art = "liste" if zeile.startswith("- ") else "absatz"
        inhalt = zeile[2:].strip() if art == "liste" else zeile.strip()
        if offen is None or offen.art != art:
            offen = Block(art)
            ergebnis.append(offen)
        offen.zeilen.append(_setze(inhalt, werte))
    return ergebnis
