"""Der Wortfilter für den freien Text eines Geschenks: Gruß, Absender eines Gastes, Name auf dem
Gutschein (Nutzer, 25.12.2026).

Seit Zahlungen über PayPal Checkout von selbst durchlaufen, liest niemand den Gruß, bevor er im
Spiel steht. Darum weist ihn die Seite gleich im Formular ab, und der Käufer formuliert um.

Die Liste steht in ``wortfilter.txt``. Ein Filter fängt Wörter und keine Absicht: Wer will, umgeht
ihn. Er soll das Grobe abhalten, ohne harmlose Wörter zu treffen - "Klasse", "Spaß" und "Niger"
gehen durch, darum treffen die meisten Einträge nur das ganze Wort.
"""
from __future__ import annotations

import re
import unicodedata
from functools import lru_cache
from pathlib import Path

DATEI = Path(__file__).resolve().parent / "wortfilter.txt"

# Ziffern und Zeichen, die für einen Buchstaben stehen - nur neben einem Buchstaben.
_ERSATZ = {"0": "o", "1": "i", "3": "e", "4": "a", "5": "s", "7": "t", "@": "a", "$": "s",
           "!": "i", "|": "i"}
_ERSATZ_MUSTER = re.compile("(?<=[a-z])[" + re.escape("".join(_ERSATZ)) + "]+(?=[a-z])"
                            "|(?<![a-z0-9])[" + re.escape("".join(_ERSATZ)) + "](?=[a-z])")
# Kyrillische Buchstaben, die wie lateinische aussehen.
_GLEICH = str.maketrans("аеорсухкіѕ", "aeopcyxkis")


def _glatt(text: str) -> str:
    """Klein, ohne Akzente, ß als ss, Ersatzzeichen als Buchstaben."""
    klein = text.casefold().translate(_GLEICH)
    ohne = "".join(z for z in unicodedata.normalize("NFKD", klein) if not unicodedata.combining(z))
    return _ERSATZ_MUSTER.sub(lambda t: "".join(_ERSATZ[z] for z in t.group(0)), ohne)


def _woerter(text: str) -> list[str]:
    """Die Wörter der Reihe nach; einzeln gesetzte Buchstaben ("a r s c h") als ein Wort."""
    woerter: list[str] = []
    einzeln = ""
    for wort in [*re.findall(r"[a-z]+", _glatt(text)), ""]:
        if len(wort) == 1:
            einzeln += wort
            continue
        if einzeln:
            woerter.append(einzeln)
            einzeln = ""
        if wort:
            woerter.append(wort)
    return woerter


def _formen(wort: str) -> set[str]:
    """Das Wort, und gedehnt geschrieben ("fiiiick") mit einem und mit zwei Buchstaben."""
    return {wort, re.sub(r"(.)\1{2,}", r"\1", wort), re.sub(r"(.)\1{2,}", r"\1\1", wort)}


@lru_cache(maxsize=1)
def _eintraege() -> tuple[frozenset[str], tuple[str, ...], tuple[str, ...]]:
    ganze, teile, folgen = set(), [], []
    for zeile in DATEI.read_text(encoding="utf-8").splitlines():
        eintrag = zeile.split("#", 1)[0].strip()
        if not eintrag:
            continue
        kern = _glatt(eintrag.strip("*"))
        if eintrag.startswith("*") and eintrag.endswith("*"):
            teile.append(kern)
        elif " " in kern:
            folgen.append(" " + kern + " ")
        else:
            ganze.add(kern)
    return frozenset(ganze), tuple(teile), tuple(folgen)


def trifft(text: str) -> bool:
    """Steht in diesem Text ein Wort, das die Seite nicht zustellt?"""
    ganze, teile, folgen = _eintraege()
    # Umlaute stehen in der Liste als ae, oe, ue - geschrieben werden sie so oder so.
    offen = text.casefold()
    for umlaut, zwei in (("ä", "ae"), ("ö", "oe"), ("ü", "ue")):
        offen = offen.replace(umlaut, zwei)
    for fassung in {text, unicodedata.normalize("NFC", offen)}:
        woerter = _woerter(fassung)
        for wort in woerter:
            for form in _formen(wort):
                if form in ganze or any(teil in form for teil in teile):
                    return True
        satz = " " + " ".join(woerter) + " "
        if any(folge in satz for folge in folgen):
            return True
    return False
