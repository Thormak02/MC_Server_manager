"""Anzeige-Regel fuer Texte, die ein Mensch tippt und ein anderer liest.

Spiegel von Java ``Klartext.eingabeBrauchbar`` (freimarken/core, 10.12.2026): EINE Stelle auf
der Python-Seite. Ein Text, der nichts zeigt (nur Leerraum, Fueller, kombinierende Zeichen,
Variantenwaehler) oder Steuer-, Format-, Umkehr- oder Abschnittszeichen enthaelt, erscheint
wie keiner: ``anzeigetext`` gibt dann "" zurueck.
"""

from __future__ import annotations

import unicodedata

# Fueller: als Buchstabe/Symbol gefuehrt und doch leer gezeichnet (wie Java FUELLER).
FUELLER = frozenset({0x115F, 0x1160, 0x3164, 0xFFA0, 0x2800})


def _leerraum(z: str) -> bool:
    return (ord(z) <= 0x20 or z.isspace()
            or unicodedata.category(z) in ("Zs", "Zl", "Zp"))


def ohne_rand(text: str) -> str:
    """Wie Java ``ohneRand``: Leerraum (auch geschuetzte Leerzeichen) an beiden Enden ab."""
    anfang, ende = 0, len(text)
    while anfang < ende and _leerraum(text[anfang]):
        anfang += 1
    while ende > anfang and _leerraum(text[ende - 1]):
        ende -= 1
    return text[anfang:ende]


def sichtbares_zeichen(z: str) -> bool:
    """Wie Java ``sichtbaresZeichen``."""
    cp = ord(z)
    if (cp <= 0x20 or z.isspace() or cp in FUELLER or 0xFE00 <= cp <= 0xFE0F
            or 0xE0100 <= cp <= 0xE01EF):
        return False
    return unicodedata.category(z) not in ("Cc", "Cf", "Zl", "Zp", "Zs", "Mn", "Me")


def nur_sichtbares(text: str) -> bool:
    """Wie Java ``nurSichtbares``: kein Steuer-, Format-, Zeilen- oder Absatztrenner."""
    return not any(unicodedata.category(z) in ("Cc", "Cf", "Zl", "Zp") for z in text)


def sichtbar_brauchbar(text: str | None) -> bool:
    return (text is not None and nur_sichtbares(text)
            and any(sichtbares_zeichen(z) for z in text))


def _stoerung(rein: str) -> bool:
    return any(z < " " or z == "\u00a7" or z == "\u007f" for z in rein)


def eingabe_brauchbar(text: str | None, kuerzestens: int = 0,
                      hoechstens: int | None = None) -> bool:
    """Wie Java ``eingabeBrauchbar``; Laenge in UTF-16-Einheiten, ``hoechstens`` optional."""
    if text is None:
        return False
    rein = ohne_rand(text)
    laenge = len(rein.encode("utf-16-le")) // 2
    if laenge < kuerzestens or (hoechstens is not None and laenge > hoechstens):
        return False
    if _stoerung(rein):
        return False
    return rein == "" or sichtbar_brauchbar(text)


def anzeigetext(text: object) -> str:
    """Der Text ohne Rand, wenn er brauchbar ist und etwas zeigt - sonst "" (wie keiner)."""
    if text is None:
        return ""
    roh = str(text)
    rein = ohne_rand(roh)
    return rein if rein and eingabe_brauchbar(roh) else ""
