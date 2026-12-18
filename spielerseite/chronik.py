"""Die Chronik - was im Bund geschah, das Neueste zuerst, nach Monaten.

Die Tabelle ``chronik`` füllt allein das Plugin. Was der Betreiber dort entfernt hat
(``verborgen``), steht nicht auf der Seite. Den täglichen Angelsieger zeigt ``/termine``
(``termine.SQL_ANGELSIEGER``); er verdrängte hier alles andere.

[Y47-B] Aus demselben Grund haben die besiegten Gegner (``gegner_sieg``, bis zu einem je
Boss und Tag) eine EIGENE Grenze: ``SQL_CHRONIK`` liest die übrige Chronik bis
``chronik_eintraege``, ``SQL_CHRONIK_SIEGE`` die neuesten Siege bis ``chronik_siege``; die
Seite mischt beide nach der Zeit.

Namen von Spielern stehen nie in der Tabelle, nur Kennungen. ``name`` ist ein Stadtname oder
ein Termintitel und wird maskiert wie jeder fremde Text.
"""
from __future__ import annotations

from typing import Any

from spielerseite.einstellungen import Einstellungen
from spielerseite.namen import oeffentliche_namen

SQL_CHRONIK = (
    "SELECT nummer, art, am, name, spieler, wert FROM chronik "
    "WHERE art NOT IN ('angelsieger', 'gegner_sieg') AND verborgen = 0 "
    "ORDER BY am DESC, nummer DESC LIMIT :grenze")
SQL_CHRONIK_SIEGE = (
    "SELECT nummer, art, am, name, spieler, wert FROM chronik "
    "WHERE art = 'gegner_sieg' AND verborgen = 0 ORDER BY am DESC, nummer DESC LIMIT :grenze")

# Die Schlüssel sind die von Chronikart.java (test_kalender hält beide zusammen). Eine Art,
# die hier fehlt, schreibt ein neueres Plugin - die Seite übergeht sie.
ARTEN = {
    "stadt_gegruendet": "Freistadt gegründet",
    "stadt_aufgeloest": "Freistadt aufgelöst",
    "termin": "Termin",
    "angelrekord": "Neuer Rekord im Angelwettbewerb",
    "inselspitze": "Zum ersten Mal an der Spitze von Wolkenwerder",
    # [Y47] ``name`` ist hier der Gegner samt Welt (vom Plugin aus gegner.yml chronik.name
    # gebaut), der Name hinter dem Doppelpunkt der Bezwinger.
    "gegner_sieg": "{gegner} bezwungen",
    # [R50 B50] Einmal: der Enderdrache zum ersten Mal besiegt, der Name ist der Bezwinger.
    "erstbezwingung": "Erste Bezwingung des Enderdrachen",
}

MONATE = ("Januar", "Februar", "März", "April", "Mai", "Juni", "Juli", "August", "September",
          "Oktober", "November", "Dezember")


def lies_chronik(leser: Any, *,
                 einstellungen: Einstellungen) -> tuple[list[dict[str, Any]], bool, bool]:
    """``[{"titel": "März 2026", "eintraege": [...]}, ...]``, ob die übrige Chronik gekürzt
    ist und ob die Siege über Gegner es sind.

    Der Monat gilt in ``FMS_ZEITZONE``: Was am 31. um 23:30 UTC geschah, gehört in Berlin
    schon zum nächsten.
    """
    grenze = einstellungen.chronik_eintraege + 1
    uebrige = leser.frage(SQL_CHRONIK, {"grenze": grenze}, grenze=grenze)
    gekuerzt = len(uebrige) == grenze
    grenze = einstellungen.chronik_siege + 1
    siege = leser.frage(SQL_CHRONIK_SIEGE, {"grenze": grenze}, grenze=grenze)
    siege_gekuerzt = len(siege) == grenze
    zeilen = sorted((z for z in uebrige[:einstellungen.chronik_eintraege]
                     + siege[:einstellungen.chronik_siege] if z["art"] in ARTEN),
                    key=lambda z: (z["am"], z["nummer"]), reverse=True)
    namen = oeffentliche_namen(leser, [z.get("spieler") for z in zeilen], einstellungen)
    monate: list[dict[str, Any]] = []
    for z in zeilen:
        ort = z["am"].astimezone(einstellungen.zone)
        titel = MONATE[ort.month - 1] + " " + str(ort.year)
        if not monate or monate[-1]["titel"] != titel:
            monate.append({"titel": titel, "eintraege": []})
        name = namen.get(str(z.get("spieler") or ""), "")
        if z["art"] == "gegner_sieg":
            # Nie der Gegner als Bezwinger - auch nicht, wenn die Kennung fehlt.
            was = ARTEN["gegner_sieg"].replace("{gegner}", z["name"])
        else:
            was, name = ARTEN[z["art"]], name or z["name"]
        monate[-1]["eintraege"].append({
            "am": z["am"],
            "was": was,
            "name": name,
            "punkte": None if z.get("wert") is None else int(z["wert"]),
        })
    return monate, gekuerzt, siege_gekuerzt
