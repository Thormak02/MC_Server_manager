"""Der Kalender - kommende und vergangene Termine und die letzten Sieger beim Angeln.

Angelegt wird ein Termin nur im Spiel (``/termine``), das Plugin ist der einzige Schreiber.
Was es entfernt hat (``verborgen``), steht nirgends. Ein ABGESAGTER Termin bleibt bis zu
seinem Ende unter den kommenden, mit Vermerk, und kommt nie zu den vergangenen.

Eine Zeile mit ``schluessel`` führt das Plugin selbst: der nächste Angelwettbewerb oder (mit
``bootsrennen``) das nächste Bootsrennen. Zum Angelwettbewerb meldet man sich mit
``/wettbewerb anmelden``, und erst, wenn er läuft; zum Bootsrennen mit ``/rennen anmelden``, und
nur BIS zum Start. Darum tragen sie keine Anmeldezahl, und ihre Sieger kommen aus der Chronik, einer je Lauf. ``am`` ist dort der Beginn des Lauftags -
gezeigt wird nur das Datum.

Gewinner erscheinen erst nach dem Ende eines Termins.
"""
from __future__ import annotations

from datetime import datetime
from typing import Any

from spielerseite.einstellungen import Einstellungen
from spielerseite.namen import oeffentliche_namen
from spielerseite.uhr import fuer_datenbank

SQL_TERMINE = (
    "SELECT t.nummer, t.schluessel, t.titel, t.beschreibung, t.beginn, t.ende, t.abgesagt_am, "
    "(SELECT COUNT(a.termin) FROM termin_anmeldungen a WHERE a.termin = t.nummer) AS dabei "
    "FROM termine t WHERE t.ende > :jetzt AND t.verborgen = 0 "
    "ORDER BY t.beginn, t.nummer LIMIT :grenze")

SQL_TERMINE_VERGANGEN = (
    "SELECT nummer, titel, beginn FROM termine WHERE ende <= :jetzt "
    "AND abgesagt_am IS NULL AND schluessel IS NULL AND verborgen = 0 "
    "ORDER BY beginn DESC, nummer DESC LIMIT :grenze")

# Dieselbe Folge der Termine wie darüber: Was die Grenze abschneidet, sind die ältesten.
SQL_TERMIN_PREISE = (
    "SELECT p.termin, p.spieler, SUM(p.mark) AS summe "
    "FROM termin_preise p JOIN termine t ON t.nummer = p.termin "
    "WHERE t.ende <= :jetzt AND t.verborgen = 0 GROUP BY t.beginn, p.termin, p.spieler "
    "ORDER BY t.beginn DESC, p.termin DESC, summe DESC, p.spieler LIMIT :grenze")

SQL_ANGELSIEGER = (
    "SELECT am, spieler, wert FROM chronik WHERE art = 'angelsieger' AND verborgen = 0 "
    "ORDER BY am DESC, nummer DESC LIMIT :grenze")


def lies_termine(leser: Any, *, stichzeit: datetime,
                 einstellungen: Einstellungen) -> dict[str, Any]:
    """Alles für ``/termine``. Ein DatenFehler geht an den Aufrufer."""
    jetzt = fuer_datenbank(stichzeit)
    hoechstens = einstellungen.listen_hoechstens
    grenze = hoechstens + 1
    kommende = leser.frage(SQL_TERMINE, {"jetzt": jetzt, "grenze": grenze}, grenze=grenze)
    gezeigt = einstellungen.termine_vergangene
    vergangene = leser.frage(SQL_TERMINE_VERGANGEN, {"jetzt": jetzt, "grenze": gezeigt + 1},
                             grenze=gezeigt + 1)
    aeltere = len(vergangene) > gezeigt
    vergangene = vergangene[:gezeigt]
    preise = leser.frage(SQL_TERMIN_PREISE, {"jetzt": jetzt, "grenze": grenze}, grenze=grenze)
    sieger = leser.frage(SQL_ANGELSIEGER, {"grenze": einstellungen.angelsieger_zeilen},
                         grenze=einstellungen.angelsieger_zeilen)
    gekuerzt = []
    if len(kommende) > hoechstens:
        gekuerzt.append("Termine")
    if len(preise) > hoechstens:
        # Der Termin an der Grenze wäre unvollständig - dann lieber ohne Gewinner.
        letzter = preise[hoechstens]["termin"]
        preise = [p for p in preise if p["termin"] != letzter]
        # Ist er älter als alle gezeigten, fehlt auf der Seite kein Gewinner.
        if letzter in {t["nummer"] for t in vergangene}:
            gekuerzt.append("Gewinner")
    namen = oeffentliche_namen(leser, [z.get("spieler") for z in preise + sieger], einstellungen)
    gewinner: dict[Any, list[dict[str, Any]]] = {}
    for p in preise:
        gewinner.setdefault(p["termin"], []).append({
            "name": namen.get(str(p.get("spieler") or ""), ""), "mark": int(p["summe"])})
    return {
        "kommende": [{
            "nummer": t["nummer"],
            "titel": t["titel"],
            "beschreibung": t["beschreibung"],
            "beginn": t["beginn"],
            "ende": t["ende"],
            "abgesagt": t["abgesagt_am"] is not None,
            "laeuft": t["beginn"] <= stichzeit,
            "wettbewerb": t["schluessel"] is not None,
            "bootsrennen": t["schluessel"] == "bootsrennen",
            "dabei": int(t["dabei"]),
        } for t in kommende[:hoechstens]],
        "vergangene": [{
            "titel": t["titel"],
            "beginn": t["beginn"],
            "gewinner": gewinner.get(t["nummer"], []),
        } for t in vergangene],
        "aeltere": aeltere,
        "angelsieger": [{
            "am": z["am"],
            "name": namen.get(str(z.get("spieler") or ""), ""),
            "punkte": int(z["wert"]),
        } for z in sieger],
        "gekuerzt": gekuerzt,
    }
