"""Bannliste und Teamliste - was der Bund öffentlich aushängt.

BANNLISTE (Plan 12b.6): Es gelten DIESELBEN Banne wie in ``MariaStrafen.GELTENDE_ALLE``
im Plugin - ``art = 'BANN'``, nicht aufgehoben, und entweder unbefristet
(``laeuft_ab_am IS NULL``) oder noch nicht abgelaufen (``laeuft_ab_am > :jetzt``), die
neuesten zuerst (``verhaengt_am``, dann ``nummer``, beide absteigend). Also auch die
befristeten, die der Manager nicht zeigt. ``:jetzt`` ist ein naiver UTC-Zeitpunkt wie die
Spalten, und zwar die ``stichzeit`` des Zwischenspeichers: ein Bann, der gerade abläuft,
steht höchstens eine Frist lang weiter da.

Gezeigt werden Name, Grund, seit und bis. NIE gelesen werden ``von_wem``,
``aufgehoben_von`` und ``aufhebungsgrund`` - auch nicht im SELECT: Das Leserecht auf
``strafen`` wird spaltenweise OHNE diese Spalten vergeben (``lesrechte.json``), und ein
Satz, der sie nennt, scheiterte im Betrieb. ``aufgehoben_am`` steht nur in der Bedingung.
Der Grund ist absichtlich öffentlich (Datenbank.java, Schritt 41) - er ist Spielertext und
wird maskiert.

TEAMLISTE: ``team`` mit Spieler und Rolle, NIE ``vergeben_am`` oder ``vergeber``. Je
Spieler eine Zeile mit allen seinen Rollen; die Rollen sind Schlüssel aus der config.yml
des Plugins (``team.rollen``) und erscheinen mit großem Anfangsbuchstaben. Die Spieler
stehen nach ihrem Namen, ohne Unterschied von Groß und Klein, bei gleichem Namen nach der
Kennung - der Name kommt erst aus der zweiten Abfrage, darum wird HIER sortiert.
"""
from __future__ import annotations

from datetime import datetime
from typing import Any

from spielerseite.anzeige import grossanfang
from spielerseite.namen import namen_fuer
from spielerseite.uhr import fuer_datenbank

SQL_BANNLISTE = (
    "SELECT nummer, betroffener, grund, verhaengt_am, laeuft_ab_am FROM strafen "
    "WHERE art = 'BANN' AND aufgehoben_am IS NULL "
    "AND (laeuft_ab_am IS NULL OR laeuft_ab_am > :jetzt) "
    "ORDER BY verhaengt_am DESC, nummer DESC LIMIT :grenze")

SQL_TEAM = "SELECT spieler, rolle FROM team ORDER BY spieler, rolle LIMIT :grenze"


def lies_bannliste(leser: Any, *, stichzeit: datetime,
                   hoechstens: int) -> tuple[list[dict[str, Any]], bool]:
    """Die geltenden Banne, neueste zuerst, und ob die Liste gekürzt ist."""
    grenze = hoechstens + 1
    zeilen = leser.frage(SQL_BANNLISTE, {"jetzt": fuer_datenbank(stichzeit),
                                         "grenze": grenze}, grenze=grenze)
    gekuerzt = len(zeilen) > hoechstens
    zeilen = zeilen[:hoechstens]
    namen = namen_fuer(leser, [z.get("betroffener") for z in zeilen])
    return [{
        "nummer": z.get("nummer"),
        "name": namen.get(str(z.get("betroffener") or ""), ""),
        "grund": str(z.get("grund") or ""),
        "seit": z.get("verhaengt_am"),
        "bis": z.get("laeuft_ab_am"),
    } for z in zeilen], gekuerzt


def lies_team(leser: Any, *, hoechstens: int) -> tuple[list[dict[str, Any]], bool]:
    """Je Teammitglied eine Zeile mit seinen Rollen, und ob die Liste gekürzt ist.

    Gekürzt wird nach ZEILEN der Tabelle, nicht nach Menschen: Wer mehrere Rollen hat,
    belegt mehrere. Die letzte gelesene Kennung kann darum unvollständig sein - bei einer
    gekürzten Liste fällt sie weg, statt mit einem Teil ihrer Rollen dazustehen.
    """
    grenze = hoechstens + 1
    zeilen = leser.frage(SQL_TEAM, {"grenze": grenze}, grenze=grenze)
    gekuerzt = len(zeilen) > hoechstens
    rollen: dict[str, list[str]] = {}
    for z in zeilen[:hoechstens]:
        rollen.setdefault(str(z.get("spieler") or ""), []).append(str(z.get("rolle") or ""))
    if gekuerzt and zeilen:
        rollen.pop(str(zeilen[hoechstens].get("spieler") or ""), None)
    namen = namen_fuer(leser, list(rollen))
    team = [{"kennung": k, "name": namen.get(k, ""),
             "rollen": [grossanfang(r) for r in sorted(set(liste))]}
            for k, liste in rollen.items()]
    team.sort(key=lambda e: (e["name"].casefold(), e["kennung"]))
    for eintrag in team:
        del eintrag["kennung"]
    return team, gekuerzt
