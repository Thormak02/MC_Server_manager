"""Die eigenen Tabellen der Seite - wer welche schreibt, und mit welchen Spalten.

Sie stehen als DATEN in ``eigene_tabellen.json`` neben diesem Modul, damit auch ein
PowerShell-Skript sie lesen kann: ``skripte/rechte_bausteine.ps1`` baut daraus die Rechte der
Konten ``spielerseite`` (die Seite) und ``spielerseite_manager`` (der Manager). Eine Tabelle
hat GENAU EINEN Schreiber (Plan 12b.7):

- ``seite``: Die Seite darf lesen, schreiben und anlegen.
- ``manager``: Der Manager darf lesen und schreiben; die Seite liest nur und legt sie an
  (ihre Schemaschritte bauen jede Tabelle des eigenen Schemas).
- ``manager_liest``: Der Manager liest eine Tabelle der Seite (die Bestellungen).

Die Proben halten die Datei in beide Richtungen gegen ``schema.SCHRITTE`` (dieselben
Tabellen, dieselben Spalten in derselben Folge) und gegen jeden ``EIGEN_``-Satz: Ein
schreibender trifft nur eine Tabelle der Seite. Der Manager teilt keinen Code mit der Seite;
er kann diese Datei als Vertrag über die Spalten lesen.

Aufbau: ``{"zweck": "...", "tabellen": {"<tabelle>": {"schreiber": "seite"|"manager",
"manager_liest": true (wahlweise), "spalten": ["<spalte>", ...]}}}``.
"""
from __future__ import annotations

import json
import re
from dataclasses import dataclass
from pathlib import Path

DATEI = Path(__file__).resolve().parent / "eigene_tabellen.json"

SCHREIBER = ("seite", "manager")

_NAME = re.compile(r"^[a-z][a-z0-9_]{0,63}$")


@dataclass(frozen=True)
class Tabelle:
    schreiber: str
    spalten: tuple[str, ...]
    manager_liest: bool = False


def lade(datei: Path = DATEI) -> dict[str, Tabelle]:
    """``{tabelle: Tabelle}`` - geprüft: kleine Namen, ein bekannter Schreiber, keine Spalte
    doppelt."""
    roh = json.loads(datei.read_text(encoding="utf-8"))
    tabellen = roh.get("tabellen")
    if not isinstance(tabellen, dict) or not tabellen:
        raise ValueError(datei.name + ": 'tabellen' fehlt oder ist leer")
    ergebnis: dict[str, Tabelle] = {}
    for name, eintrag in tabellen.items():
        if not _NAME.match(name):
            raise ValueError(datei.name + ": kein Tabellenname: " + repr(name))
        if not isinstance(eintrag, dict) or set(eintrag) - {"schreiber", "spalten",
                                                             "manager_liest"}:
            raise ValueError(datei.name + ": " + name + " hat unbekannte Angaben")
        schreiber = eintrag.get("schreiber")
        if schreiber not in SCHREIBER:
            raise ValueError(datei.name + ": " + name + " hat keinen bekannten Schreiber")
        spalten = eintrag.get("spalten")
        if (not isinstance(spalten, list) or not spalten
                or not all(isinstance(s, str) and _NAME.match(s) for s in spalten)):
            raise ValueError(datei.name + ": Spalten von " + name + " sind keine Namensliste")
        if len(set(spalten)) != len(spalten):
            raise ValueError(datei.name + ": doppelte Spalte bei " + name)
        liest = eintrag.get("manager_liest", False)
        if not isinstance(liest, bool) or (liest and schreiber != "seite"):
            raise ValueError(datei.name + ": manager_liest bei " + name
                             + " gilt nur für eine Tabelle der Seite")
        ergebnis[name] = Tabelle(schreiber=schreiber, spalten=tuple(spalten),
                                 manager_liest=liest)
    return ergebnis


def rechte(tabellen: dict[str, Tabelle], konto: str) -> dict[str, tuple[str, ...]]:
    """Die Rechte eines Kontos (``seite`` oder ``manager``) je Tabelle - so, wie das
    Rechteskript sie vergibt. Eine Tabelle ohne Recht fehlt."""
    ergebnis: dict[str, tuple[str, ...]] = {}
    for name, tabelle in tabellen.items():
        if konto == "seite":
            ergebnis[name] = (("SELECT", "INSERT", "UPDATE", "DELETE", "CREATE")
                              if tabelle.schreiber == "seite" else ("SELECT", "CREATE"))
        elif konto == "manager":
            if tabelle.schreiber == "manager":
                ergebnis[name] = ("SELECT", "INSERT", "UPDATE", "DELETE")
            elif tabelle.manager_liest:
                ergebnis[name] = ("SELECT",)
        else:
            raise ValueError("Unbekanntes Konto: " + konto)
    return ergebnis
