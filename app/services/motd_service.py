"""MOTD-Hilfen, die nicht an server.properties haengen.

* ``motd_hex_moeglich``: Wo wirken eigene Farben (Paragraf-x)? Nur dort, wo der SERVER
  die Codes in Farben umsetzt - die Paper-Familie ab 1.16. Vanilla, Fabric, Forge und
  Spigot reichen den Text roh durch, und der Client kennt Paragraf-x nicht: er zeigt
  dann die sechs Ziffern als einzelne Farbcodes.
* ``legacy_zu_minimessage``: Velocity liest seine MOTD laut eigener Vorlage
  ("Only MiniMessage format is accepted.") als MiniMessage. Der Editor arbeitet mit
  Paragraf-Codes, deshalb wird beim Schreiben der velocity.toml uebersetzt.
"""

from __future__ import annotations

import re

PARAGRAF = "§"

# Server, die Paragraf-x in der MOTD selbst in eine Farbe umsetzen.
HEX_SERVERTYPEN = frozenset({"paper", "purpur", "folia", "pufferfish", "leaf"})

_FARBEN = {
    "0": "black", "1": "dark_blue", "2": "dark_green", "3": "dark_aqua",
    "4": "dark_red", "5": "dark_purple", "6": "gold", "7": "gray",
    "8": "dark_gray", "9": "blue", "a": "green", "b": "aqua",
    "c": "red", "d": "light_purple", "e": "yellow", "f": "white",
}
_FORMATE = {
    "k": "obfuscated", "l": "bold", "m": "strikethrough",
    "n": "underlined", "o": "italic",
}
_HEX = re.compile(r"x((?:" + PARAGRAF + r"[0-9a-fA-F]){6})")


def _versionsteile(version: str | None) -> tuple[int, int]:
    zahlen = [int(z) for z in re.findall(r"\d+", str(version or ""))[:2]]
    while len(zahlen) < 2:
        zahlen.append(0)
    return zahlen[0], zahlen[1]


def motd_hex_moeglich(server_type: str | None, mc_version: str | None) -> bool:
    """Eigene Farben anbieten? Paper-Familie und Minecraft ab 1.16.

    Die neue Zaehlung (26.1, 26.3 ...) ist immer neu genug; ein unbekannter Stand
    (leer) zaehlt als neu, damit ein frisch angelegter Paper-Server nicht ohne dasteht.
    """
    if (server_type or "").strip().lower() not in HEX_SERVERTYPEN:
        return False
    if not str(mc_version or "").strip():
        return True
    haupt, neben = _versionsteile(mc_version)
    if haupt != 1:
        return haupt > 1
    return neben >= 16


def _escape_mm(text: str) -> str:
    # MiniMessage: ein Backslash schuetzt das naechste "<" bzw. sich selbst.
    return text.replace("\\", "\\\\").replace("<", "\\<")


def legacy_zu_minimessage(text: str | None) -> str:
    """Paragraf-Codes in MiniMessage-Tags uebersetzen - mit Minecrafts Regeln.

    * Eine Farbe setzt alle Formate zurueck (darum ``<reset>`` davor, wenn welche
      aktiv sind - in MiniMessage wuerden sie sonst weiter gelten).
    * Paragraf-r setzt alles zurueck.
    * Ein unbekannter Code verschwindet samt Paragraf, ein Paragraf am Ende auch.
    * Text ohne einen einzigen Paragraf bleibt UNVERAENDERT - wer bisher MiniMessage
      direkt eingetragen hat, behaelt seine Tags.
    """
    roh = str(text or "")
    if PARAGRAF not in roh:
        return roh
    raus: list[str] = []
    formate_aktiv = False
    i = 0
    puffer: list[str] = []

    def spuelen() -> None:
        if puffer:
            raus.append(_escape_mm("".join(puffer)))
            puffer.clear()

    while i < len(roh):
        zeichen = roh[i]
        if zeichen != PARAGRAF:
            puffer.append(zeichen)
            i += 1
            continue
        if i + 1 >= len(roh):
            break
        code = roh[i + 1].lower()
        if code == "x":
            treffer = _HEX.match(roh, i + 1)
            if treffer:
                spuelen()
                hexwert = treffer.group(1).replace(PARAGRAF, "").lower()
                if formate_aktiv:
                    raus.append("<reset>")
                    formate_aktiv = False
                raus.append(f"<#{hexwert}>")
                i = treffer.end()
                continue
        if code in _FARBEN:
            spuelen()
            if formate_aktiv:
                raus.append("<reset>")
                formate_aktiv = False
            raus.append(f"<{_FARBEN[code]}>")
        elif code in _FORMATE:
            spuelen()
            raus.append(f"<{_FORMATE[code]}>")
            formate_aktiv = True
        elif code == "r":
            spuelen()
            raus.append("<reset>")
            formate_aktiv = False
        i += 2
    spuelen()
    return "".join(raus)
