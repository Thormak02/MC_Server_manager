"""Spielernamen - aus der Plugin-Tabelle ``spielernamen``.

Keine andere Plugin-Tabelle führt einen Namen, nur Kennungen (UUID als CHAR(36)). Das
Plugin schreibt ``spielernamen`` auf drei Wegen (Plan 12b.6): bei jedem Beitritt; bei
einem im Vorab-Ereignis mit ``KICK_BANNED`` abgewiesenen Anmeldeversuch (im Plugin setzt
das nur die Strafwache, ein Nachbarplugin mit ``KICK_BANNED`` zählt mit; ein Bann allein
in ``banned-players.json`` schreibt keine Zeile); und einmal beim Start, nur für die
Spieler, die der Server kennt und die noch keine Zeile haben - bricht dieses Nachtragen
ab, fehlen die übrigen bis zum nächsten Start. Wer in ``spielernamen`` fehlt, wird mit den
ersten acht Zeichen seiner Kennung gezeigt - so hält es auch der Manager.

Namen kommen aus einer fremden Quelle und gelten als NICHT vertrauenswürdig: Die
Vorlagen maskieren sie (Autoescape bleibt an), nie ``|safe``.
"""
from __future__ import annotations

from typing import Iterable

from spielerseite.datenbank import Quelle
from spielerseite.einstellungen import Einstellungen

SQL_NAME = "SELECT name FROM spielernamen WHERE spieler = :ich"
# Der Platzhalter wird aus der Zahl der Kennungen gerechnet: ``IN :liste`` mit einem
# Tupel fände nie etwas, weil die Lesefunktion nur ein einfaches Wörterbuch nimmt.
SQL_NAMEN = "SELECT spieler, name FROM spielernamen WHERE spieler IN ({platzhalter})"
# Der Empfänger eines Geschenks: Name -> Kennung. Ohne Groß und Klein - MariaDB vergliche
# ohnehin so (unicode_ci), SQLite in den Proben nicht; darum LOWER auf beiden Seiten (der
# Wert kommt klein herein). Ein Name kann mehreren Kennungen gehört haben (Plugin,
# Schritt spielernamen): Es gilt die jüngste Zeile.
SQL_KENNUNG_ZUM_NAMEN = ("SELECT spieler, name FROM spielernamen WHERE LOWER(name) = :name "
                         "ORDER BY zuletzt DESC, spieler LIMIT :grenze")

# So viele Kennungen je Abfrage - und GENAU so viele Zeilen darf die Lesefunktion holen.
JE_ABFRAGE = 200

# So heißt öffentlich, wer der Nennung seines Namens widersprochen hat.
AUSGEBLENDET = "ein Mitspieler"


def anzeigename(kennung: str, name: str | None) -> str:
    """Der Name - oder, wenn keiner bekannt ist, die ersten acht Zeichen der Kennung."""
    if name:
        return str(name)
    return str(kennung or "")[:8]


def name_von(quelle: Quelle, kennung: str) -> str:
    zeilen = quelle.frage(SQL_NAME, {"ich": kennung}, grenze=1)
    return anzeigename(kennung, zeilen[0].get("name") if zeilen else None)


def bekannter_name(quelle: Quelle, kennung: str) -> str:
    """Der Name aus ``spielernamen`` - leer, wenn keiner bekannt ist (kein Ersatz)."""
    zeilen = quelle.frage(SQL_NAME, {"ich": kennung}, grenze=1)
    return str(zeilen[0].get("name") or "") if zeilen else ""


def kennung_zum_namen(quelle: Quelle, name: str) -> tuple[str, str] | None:
    """``(kennung, name)`` des jüngsten Trägers dieses Namens - oder None."""
    zeilen = quelle.frage(SQL_KENNUNG_ZUM_NAMEN, {"name": name.lower(), "grenze": 1}, grenze=1)
    if not zeilen or not zeilen[0].get("spieler"):
        return None
    return str(zeilen[0]["spieler"]), str(zeilen[0].get("name") or name)


def namen_fuer(quelle: Quelle, kennungen: Iterable[str]) -> dict[str, str]:
    """``{kennung: anzeigename}`` für viele Kennungen - für Ranglisten und Listen.

    Jede Kennung bekommt einen Eintrag, auch eine ohne Zeile in ``spielernamen``.
    """
    alle = sorted({str(k) for k in kennungen if k})
    bekannt: dict[str, str] = {}
    for anfang in range(0, len(alle), JE_ABFRAGE):
        teil = alle[anfang:anfang + JE_ABFRAGE]
        werte = {"k" + str(i): kennung for i, kennung in enumerate(teil)}
        platzhalter = ", ".join(":" + schluessel for schluessel in werte)
        for zeile in quelle.frage(SQL_NAMEN.format(platzhalter=platzhalter), werte,
                                  grenze=len(teil)):
            if zeile.get("name"):
                bekannt[str(zeile.get("spieler"))] = str(zeile["name"])
    return {kennung: anzeigename(kennung, bekannt.get(kennung)) for kennung in alle}


def oeffentliche_namen(quelle: Quelle, kennungen: Iterable[str],
                       einstellungen: Einstellungen) -> dict[str, str]:
    """Wie ``namen_fuer``, für Ranglisten, Städte, Termine und Chronik: Ein ausgeblendeter
    Name (``namen_ausgeblendet``) ist "ein Mitspieler". Bann- und Teamliste haben einen eigenen
    Zweck und nehmen ``namen_fuer``."""
    return {kennung: AUSGEBLENDET if kennung.lower() in einstellungen.namen_ausgeblendet else name
            for kennung, name in namen_fuer(quelle, kennungen).items()}
