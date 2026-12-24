"""Die Weltkarten (BlueMap unter ``/karte/``) - je Welt ein eigener Verweis.

BlueMap zeigt alle Welten in EINER Anwendung und versteckt die Auswahl in seinem Menü. Die Seite
``/karten`` nennt sie darum einzeln: ``/karte/#<karten-id>`` öffnet genau diese Welt (BlueMap 5.29,
BlueMapApp.loadPageAddress). Die ID ist ``<Hauptweltordner>_freimarken_<welt>`` - der Ordner heißt
``world``, wenn niemand ``level-name`` geändert hat (``FMS_KARTEN_VORSILBE``).

Welche Welten eine Karte haben, bestimmt ``deploy/bluemap/karte.yml``; ``tests/
test_bluemap_service.py`` hält Namen und Bestand dagegen.
"""
from __future__ import annotations

from dataclasses import dataclass


@dataclass(frozen=True)
class Weltkarte:
    welt: str            # der Schlüssel unter "welten:" in der config.yml des Plugins
    name: str
    text: str

    def ziel(self, vorsilbe: str) -> str:
        return "/karte/#" + vorsilbe + self.welt


ALTFURT = Weltkarte("altfurt", "Altfurt", "Die Hauptstadt mit Hafen, Markt und Umland.")

BAUWELTEN = (
    Weltkarte("markstadt", "Markstadt", "Parzellen an festen Straßen – hier beginnt fast jeder."),
    Weltkarte("freistaedte", "Freistädte",
              "Von Spielern gegründete Städte, mit Grenzen und Namen auf der Karte."),
    Weltkarte("hafenwerder", "Hafenwerder", "Eigene Inseln im offenen Meer."),
    Weltkarte("wolkenwerder", "Wolkenwerder", "Himmelsinseln, jede für sich."),
    Weltkarte("hochwald", "Hochwald", "Freies Bauen in der Wildnis."),
)

FARMWELTEN = (
    Weltkarte("kornmark", "Kornmark", "Die Farmwelt für alles, was wächst."),
    Weltkarte("stollenberg", "Stollenberg", "Die Welt für den Bergbau."),
    Weltkarte("vogtei", "Vogtei", "Die Welt für Mitglieder."),
    Weltkarte("nether", "Nether", "Ohne die Decke, damit man hineinsieht."),
    Weltkarte("end", "Ende", "Die Inseln um den Drachen."),
)

def kopfbild(vorsilbe: str, kennung: str) -> str:
    """Das Kopfbild eines Spielers, das BlueMap beim Beitritt ablegt (PlayerSkinUpdater) - vom
    eigenen Server, kein fremder Dienst. Es fehlt, wenn er seit der Einrichtung der Karte nicht
    da war oder der Spielserver aus ist; die Vorlage zeigt dann nur den Namen."""
    return ("/karte/maps/" + vorsilbe + ALTFURT.welt + "/assets/playerheads/" + kennung.lower()
            + ".png")


ALLE = (ALTFURT, *BAUWELTEN, *FARMWELTEN)
