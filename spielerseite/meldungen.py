"""Der eigene Meldungsstand - ``meldungen WHERE melder = :ich``.

Nur lesen. Die Seite setzt NIE ``gelesen``: Das wäre eine Schreibtat auf einer Tabelle
des Plugins, und die Rückmeldung bleibt bei der Wache im Spiel
(``MariaMeldungen.UNGELESENE_VON``). Wen jemand gemeldet hat, steht nicht auf der Seite.
"""
from __future__ import annotations

from typing import Any

from spielerseite.datenbank import Quelle

GRENZE = 100

SQL_MELDUNGEN = ("SELECT nummer, grund, stand, vermerk, gemeldet_am, erledigt_am "
                 "FROM meldungen WHERE melder = :ich "
                 "ORDER BY gemeldet_am DESC, nummer DESC LIMIT :grenze")

STAND_WORTE = {
    "OFFEN": "offen",
    "IN_ARBEIT": "in Arbeit",
    "ABGESCHLOSSEN": "abgeschlossen",
    "ABGEWIESEN": "abgewiesen",
}


def lies_meldungen(quelle: Quelle, ich: str) -> tuple[list[dict[str, Any]], bool]:
    """Die eigenen Meldungen, neueste zuerst, und ob die Liste gekürzt ist."""
    grenze = GRENZE + 1
    zeilen = quelle.frage(SQL_MELDUNGEN, {"ich": ich, "grenze": grenze}, grenze=grenze)
    liste = [{
        "nummer": z.get("nummer"),
        "grund": z.get("grund") or "",
        "stand": STAND_WORTE.get(str(z.get("stand") or ""), str(z.get("stand") or "")),
        "stand_roh": str(z.get("stand") or ""),
        "vermerk": z.get("vermerk") or "",
        "gemeldet_am": z.get("gemeldet_am"),
        "erledigt_am": z.get("erledigt_am"),
    } for z in zeilen[:GRENZE]]
    return liste, len(zeilen) > GRENZE
