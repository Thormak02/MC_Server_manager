"""Die Chronik - was im Bund geschah, das Neueste zuerst, nach Monaten.

Die Tabelle ``chronik`` füllt allein das Plugin. Was der Betreiber dort entfernt hat
(``verborgen``), steht nicht auf der Seite. Den täglichen Angelsieger zeigt ``/termine``
(``termine.SQL_ANGELSIEGER``); er verdrängte hier alles andere.

Namen von Spielern stehen nie in der Tabelle, nur Kennungen. ``name`` ist ein Stadtname oder
ein Termintitel und wird maskiert wie jeder fremde Text.
"""
from __future__ import annotations

from typing import Any

from spielerseite.einstellungen import Einstellungen
from spielerseite.namen import oeffentliche_namen

SQL_CHRONIK = (
    "SELECT nummer, art, am, name, spieler, wert FROM chronik "
    "WHERE art <> 'angelsieger' AND verborgen = 0 ORDER BY am DESC, nummer DESC LIMIT :grenze")

# Die Schlüssel sind die von Chronikart.java (test_kalender hält beide zusammen). Eine Art,
# die hier fehlt, schreibt ein neueres Plugin - die Seite übergeht sie.
ARTEN = {
    "stadt_gegruendet": "Freistadt gegründet",
    "stadt_aufgeloest": "Freistadt aufgelöst",
    "termin": "Termin",
    "angelrekord": "Neuer Rekord im Angelwettbewerb",
    "inselspitze": "Zum ersten Mal an der Spitze von Wolkenwerder",
}

MONATE = ("Januar", "Februar", "März", "April", "Mai", "Juni", "Juli", "August", "September",
          "Oktober", "November", "Dezember")


def lies_chronik(leser: Any, *,
                 einstellungen: Einstellungen) -> tuple[list[dict[str, Any]], bool]:
    """``[{"titel": "März 2026", "eintraege": [...]}, ...]``, und ob die Liste gekürzt ist.

    Der Monat gilt in ``FMS_ZEITZONE``: Was am 31. um 23:30 UTC geschah, gehört in Berlin
    schon zum nächsten.
    """
    grenze = einstellungen.chronik_eintraege + 1
    zeilen = leser.frage(SQL_CHRONIK, {"grenze": grenze}, grenze=grenze)
    gekuerzt = len(zeilen) == grenze
    zeilen = [z for z in zeilen[:einstellungen.chronik_eintraege] if z["art"] in ARTEN]
    namen = oeffentliche_namen(leser, [z.get("spieler") for z in zeilen], einstellungen)
    monate: list[dict[str, Any]] = []
    for z in zeilen:
        ort = z["am"].astimezone(einstellungen.zone)
        titel = MONATE[ort.month - 1] + " " + str(ort.year)
        if not monate or monate[-1]["titel"] != titel:
            monate.append({"titel": titel, "eintraege": []})
        monate[-1]["eintraege"].append({
            "am": z["am"],
            "was": ARTEN[z["art"]],
            "name": namen.get(str(z.get("spieler") or ""), "") or z["name"],
            "punkte": None if z.get("wert") is None else int(z["wert"]),
        })
    return monate, gekuerzt
