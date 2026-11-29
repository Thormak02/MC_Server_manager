"""Zerlegt einen Lesesatz der Seite in die Tabellen und Spalten, die er liest.

Kein allgemeiner SQL-Leser, sondern ein strenger für die Sätze dieses Pakets - mit
Hausregeln, die die Zerlegung EINDEUTIG machen, statt zu raten:

- Tabellen stehen hinter ``FROM`` und ``JOIN``, optional mit Alias (mit oder ohne ``AS``).
  Ein Komma-Verbund (``FROM a, b``), eine abgeleitete Tabelle (``FROM (SELECT ...)``) und
  ein Schemaname (``freimarken.kassen``) werden abgewiesen.
- Liest ein Satz MEHR ALS EINE Tabelle (auch in Unterabfragen), trägt jede Spalte ihren
  Alias oder Tabellennamen (``g.eigentuemer``). Eine Spalte ohne Präfix ist dann ein
  Fehler - welcher Tabelle sie gehört, entschiede sonst MariaDB, und die Liste der Rechte
  stünde auf einer Vermutung.
- Ein Alias hinter ``AS`` in der Spaltenliste ist ein Ergebnisname und keine Spalte. Als
  solcher zählt er nur in ``GROUP BY``, ``HAVING`` und ``ORDER BY`` - dort, wo MariaDB ihn
  kennt. In ``WHERE`` und ``ON`` ist dasselbe Wort eine Spalte.
- ``*`` gibt es nicht: ``SELECT *`` läse jede Spalte, auch die gesperrten, und bei einem
  spaltenweise vergebenen Recht ist ``COUNT(*)`` keine bestimmte Spalte. Gezählt wird
  über die Schlüsselspalte (``COUNT(h.parzelle_id)``).
"""
from __future__ import annotations

import re
from dataclasses import dataclass, field

_MUSTER = re.compile(
    r"(?P<raum>\s+)"
    r"|(?P<text>'(?:[^']|'')*')"
    r"|(?P<platz>:[A-Za-z_][A-Za-z0-9_]*)"
    r"|(?P<wort>[A-Za-z_][A-Za-z0-9_]*)"
    r"|(?P<zahl>[0-9]+)"
    r"|(?P<zeichen><>|<=|>=|!=|[(),.*=<>+/-])")

SCHLUESSELWOERTER = frozenset("""
    SELECT FROM WHERE AND OR NOT IN IS NULL AS ON LEFT RIGHT INNER OUTER CROSS JOIN
    GROUP BY ORDER HAVING LIMIT OFFSET DESC ASC BETWEEN CASE WHEN THEN ELSE END DISTINCT
    UNION ALL EXISTS LIKE TRUE FALSE
""".split())

# Ab hier gilt eine neue Klausel - je Klammertiefe.
KLAUSELN = frozenset({"SELECT", "FROM", "WHERE", "ON", "GROUP", "HAVING", "ORDER", "LIMIT"})
ALIAS_KLAUSELN = frozenset({"GROUP", "HAVING", "ORDER"})


class Unzerlegbar(ValueError):
    """Ein Satz, der gegen eine Hausregel verstößt - mit dem Grund."""


@dataclass
class Zerlegung:
    tabellen: list[str] = field(default_factory=list)       # jedes Vorkommen
    spalten: set[tuple[str, str]] = field(default_factory=set)  # (tabelle, spalte)
    ergebnisnamen: set[str] = field(default_factory=set)


def zerlege_woerter(sql: str) -> list[tuple[str, str]]:
    """``[(art, text), ...]`` ohne Zwischenraum. Ein Zeichen, das nichts trifft, wirft."""
    teile: list[tuple[str, str]] = []
    stelle = 0
    while stelle < len(sql):
        treffer = _MUSTER.match(sql, stelle)
        if treffer is None:
            raise Unzerlegbar("Unbekanntes Zeichen an Stelle " + str(stelle) + ": "
                              + repr(sql[stelle:stelle + 10]))
        art = treffer.lastgroup or ""
        if art != "raum":
            teile.append((art, treffer.group()))
        stelle = treffer.end()
    return teile


def _ist_wort(teil: tuple[str, str]) -> bool:
    return teil[0] == "wort" and teil[1].upper() not in SCHLUESSELWOERTER


def zerlege(sql: str) -> Zerlegung:
    teile = zerlege_woerter(sql)
    n = len(teile)
    ergebnis = Zerlegung()
    alias: dict[str, str] = {}
    verbraucht: set[int] = set()

    # 1. Tabellen und ihre Aliase.
    for i, (art, text) in enumerate(teile):
        if art != "wort" or text.upper() not in ("FROM", "JOIN"):
            continue
        j = i + 1
        if j >= n:
            raise Unzerlegbar(text + " ohne Tabelle")
        if teile[j] == ("zeichen", "("):
            raise Unzerlegbar("Abgeleitete Tabelle hinter " + text + " - nicht erlaubt")
        if not _ist_wort(teile[j]):
            raise Unzerlegbar("Hinter " + text + " steht keine Tabelle: " + teile[j][1])
        tabelle = teile[j][1].lower()
        verbraucht.add(j)
        k = j + 1
        if k < n and teile[k] == ("zeichen", "."):
            raise Unzerlegbar("Schemaname vor der Tabelle " + tabelle + " - das Schema "
                              "bestimmt die Verbindung, nicht der Satz")
        if k < n and teile[k][0] == "wort" and teile[k][1].upper() == "AS":
            verbraucht.add(k)
            k += 1
        if k < n and _ist_wort(teile[k]):
            name = teile[k][1].lower()
            verbraucht.add(k)
            k += 1
        else:
            name = tabelle
        if alias.get(name, tabelle) != tabelle:
            raise Unzerlegbar("Alias " + name + " steht für zwei Tabellen")
        alias[name] = tabelle
        if k < n and teile[k] == ("zeichen", ","):
            raise Unzerlegbar("Komma-Verbund hinter " + tabelle + " - JOIN benutzen")
        ergebnis.tabellen.append(tabelle)

    # 2. Ergebnisnamen: das Wort hinter jedem AS, das nicht zu einer Tabelle gehört.
    for i, (art, text) in enumerate(teile):
        if art == "wort" and text.upper() == "AS" and i not in verbraucht:
            if i + 1 >= n or not _ist_wort(teile[i + 1]):
                raise Unzerlegbar("AS ohne Namen")
            ergebnis.ergebnisnamen.add(teile[i + 1][1].lower())
            verbraucht.add(i + 1)

    # 3. Spalten.
    eine_tabelle = len(ergebnis.tabellen) == 1
    tiefe = 0
    klausel: dict[int, str] = {0: ""}
    for i, (art, text) in enumerate(teile):
        if (art, text) == ("zeichen", "("):
            klausel[tiefe + 1] = klausel[tiefe]
            tiefe += 1
            continue
        if (art, text) == ("zeichen", ")"):
            tiefe -= 1
            continue
        if (art, text) == ("zeichen", "*"):
            raise Unzerlegbar("* liest jede Spalte - auch in COUNT(*) die Schlüsselspalte "
                              "nennen")
        if art == "wort" and text.upper() in KLAUSELN:
            klausel[tiefe] = text.upper()
            continue
        if not _ist_wort((art, text)) or i in verbraucht:
            continue
        naechstes = teile[i + 1] if i + 1 < n else ("", "")
        if naechstes == ("zeichen", "("):
            continue  # ein Funktionsname: COUNT, SUM, COALESCE, MIN ...
        wort = text.lower()
        if naechstes == ("zeichen", "."):
            if wort not in alias:
                raise Unzerlegbar("Unbekannter Alias " + wort)
            if i + 2 >= n or not _ist_wort(teile[i + 2]):
                raise Unzerlegbar("Hinter " + wort + ". steht keine Spalte")
            ergebnis.spalten.add((alias[wort], teile[i + 2][1].lower()))
            verbraucht.add(i + 2)
            continue
        if klausel.get(tiefe) in ALIAS_KLAUSELN and wort in ergebnis.ergebnisnamen:
            continue
        if not eine_tabelle:
            raise Unzerlegbar("Spalte " + wort + " ohne Alias in einem Satz mit mehreren "
                              "Tabellen")
        ergebnis.spalten.add((ergebnis.tabellen[0], wort))
    if not ergebnis.tabellen:
        raise Unzerlegbar("Kein FROM")
    return ergebnis
