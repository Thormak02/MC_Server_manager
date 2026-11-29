"""Die Leseliste - welche Tabellen und Spalten die Seite im Spielschema liest.

Sie steht als DATEN in ``lesrechte.json`` neben diesem Modul, damit auch ein
PowerShell-Skript sie lesen kann: Der Betrieb baut daraus die ``GRANT SELECT``-Sätze für
den Benutzer ``spielerseite`` (Plan 12b.6: "SELECT je Tabelle einzeln"). Bei ``strafen``
und ``team`` stehen absichtlich nicht alle Spalten darin - wer verhängt, aufgehoben oder
vergeben hat, ist nicht öffentlich, und das Recht darauf fehlt dann auch in der Datenbank.

Die Probe ``test_lesrechte.py`` zieht aus jedem ``SQL_``-Satz der Seite die Tabellen und
Spalten und hält sie gegen diese Liste, in beiden Richtungen: Nichts wird gelesen, was
nicht darin steht, und nichts steht darin, was nicht gelesen wird.

Aufbau der Datei: ``{"zweck": "...", "tabellen": {"<tabelle>": ["<spalte>", ...]}}``.
"""
from __future__ import annotations

import json
import re
from pathlib import Path

DATEI = Path(__file__).resolve().parent / "lesrechte.json"

_NAME = re.compile(r"^[a-z][a-z0-9_]{0,63}$")


def lade(datei: Path = DATEI) -> dict[str, tuple[str, ...]]:
    """``{tabelle: (spalte, ...)}`` - geprüft: nur kleine Namen, keine Spalte doppelt."""
    roh = json.loads(datei.read_text(encoding="utf-8"))
    tabellen = roh.get("tabellen")
    if not isinstance(tabellen, dict) or not tabellen:
        raise ValueError(datei.name + ": 'tabellen' fehlt oder ist leer")
    ergebnis: dict[str, tuple[str, ...]] = {}
    for tabelle, spalten in tabellen.items():
        if not _NAME.match(tabelle):
            raise ValueError(datei.name + ": kein Tabellenname: " + repr(tabelle))
        if (not isinstance(spalten, list) or not spalten
                or not all(isinstance(s, str) and _NAME.match(s) for s in spalten)):
            raise ValueError(datei.name + ": Spalten von " + tabelle + " sind keine Namensliste")
        if len(set(spalten)) != len(spalten):
            raise ValueError(datei.name + ": doppelte Spalte bei " + tabelle)
        ergebnis[tabelle] = tuple(spalten)
    return ergebnis
