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

FREIGEGEBEN seit dem 04.12.2026: die Fassung ``2026-12-04``. Gelten tut sie erst, wenn der
Manager sie in ``shop_einstellungen`` einträgt; bis dahin zeigen die Seiten den Entwurf mit
dem Banner "Entwurf – nicht in Kraft", und der Shop bleibt zu. Eine weitere Freigabe ist
ein neuer Ordner UND ein neuer Eintrag in ``recht/freigaben.json``, je Datei mit ihrem
SHA-256.

DIE TAFEL IST EINE DATEI und kein Code, denn der Manager liest sie auch: Er bietet nur
Fassungen an, die hier gelten, und schickt nur deren Texte als Vertragsbestätigung. Sie
liegt fest neben diesem Modul im Repo und zieht NICHT mit ``FMS_RECHT_ORDNER`` um - die
Tafel ist der Anker, gegen den die Dateien geprüft werden. Fehlt sie oder ist sie
verdorben, gilt keine Fassung, und der Shop bleibt zu.

AUFBAU EINER DATEI
UTF-8, Absätze durch eine Leerzeile getrennt; eine Zeile mit ``## `` am Anfang ist eine
Überschrift, eine mit ``- `` ein Punkt einer Aufzählung. Die Platzhalter
(``{betreiber_name}`` ...) setzt ``bloecke`` NACH dem Zerlegen ein: Ein Wert aus der Tabelle
kann so keine Überschrift oder Aufzählung bilden, und HTML wird er nie (die Vorlagen
maskieren alles).
"""
from __future__ import annotations

import hashlib
import json
import re
from dataclasses import dataclass, field
from pathlib import Path

DATEIEN = ("agb.txt", "widerruf.txt", "widerrufsformular.txt")
ENTWURF = "entwurf"

MUSTER_FASSUNG = re.compile(r"[a-z0-9][a-z0-9.-]{0,31}")
MUSTER_SUMME = re.compile(r"[0-9a-f]{64}")

# Die Tafel der freigegebenen Fassungen - mit dem Manager geteilt, darum eine Datei.
PFAD_FREIGABEN = Path(__file__).resolve().parent / "recht" / "freigaben.json"


def lies_freigaben(pfad: Path) -> dict[str, dict[str, str]]:
    """Die Tafel: Fassung -> {Datei: SHA-256 hexadezimal klein}, aus ``fassungen`` der Datei.

    Ein Eintrag (Ablauf in recht/LIESMICH.md, die Hashes aus Schritt 4) hat diese Form:
      "2026-12-01": {"agb.txt": "<64 hex>", "widerruf.txt": "<64 hex>",
                     "widerrufsformular.txt": "<64 hex>"}
    Was nicht diese Form hat, fällt weg - eine Fassung ohne gültigen Eintrag gilt nie.
    test_rechtstexte hält jeden Eintrag gegen den echten Ordner (SHA-256, keine Prüfzeile).
    """
    try:
        roh = json.loads(pfad.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return {}
    eintraege = roh.get("fassungen") if isinstance(roh, dict) else None
    tafel: dict[str, dict[str, str]] = {}
    for name, summen in (eintraege.items() if isinstance(eintraege, dict) else []):
        if isinstance(summen, dict) and all(
                isinstance(s, str) and MUSTER_SUMME.fullmatch(s) for s in summen.values()):
            tafel[str(name)] = {str(datei): s for datei, s in summen.items()}
    return tafel


FREIGEGEBEN: dict[str, dict[str, str]] = lies_freigaben(PFAD_FREIGABEN)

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
