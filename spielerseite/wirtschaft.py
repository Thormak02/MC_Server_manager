"""Der Wirtschaftsbericht - die Wochensummen, die das Plugin fertig ablegt.

Die Seite rechnet hier nichts aus Konten oder Buchungen (``buchungen`` steht auf ihrer
Sperrliste). Dass keine Zahl ein einzelnes Konto verrät, entscheidet das Plugin beim
Schreiben (``Berichtsregel``); gerundet wird hier nur, damit es sich liest.

Ein Zeitraum ist eine Woche von Montag bis Sonntag, oder länger, wenn zu wenige Spieler dabei
waren. ``von``, ``bis`` und ``tag`` sind Ortsdaten wie ``spielzeit.tag``. Die allererste Zeile
ist nur der Anfang: ein einzelner Tag ohne Gruppen.

Die Preise des Warenkorbs sind ANGEBOTSPREISE aus den Kistenshops, nicht Verkäufe. Gezeigt
wird je Ware der neueste der letzten PREISTAGE.
"""
from __future__ import annotations

from datetime import datetime, timedelta
from typing import Any

from spielerseite.anzeige import grossanfang
from spielerseite.einstellungen import Einstellungen
from spielerseite.uhr import ortsdatum

SQL_GELDMENGE = ("SELECT von, bis, geldmenge, aktive FROM wirtschaft_woche "
                 "ORDER BY bis DESC LIMIT :grenze")

SQL_GRUPPEN = ("SELECT gruppe, netto FROM wirtschaft_gruppe WHERE bis = :bis "
               "ORDER BY netto DESC, gruppe LIMIT :grenze")

SQL_WARENPREISE = ("SELECT tag, ware, hundertstel FROM wirtschaft_preis "
                   "WHERE tag BETWEEN :von AND :bis ORDER BY ware, tag DESC LIMIT :grenze")

PREISTAGE = 7

# Die Schlüssel sind die von Wirtschaftsgruppe.java, ohne die vier, die nie im Bericht stehen
# (umlauf, stadtkassen, goldmark, treuhand; test_kalender hält beide zusammen).
GRUPPEN = {
    "arbeit": "Berufe",
    "bonus": "Tagesbonus, Fundstücke und Rennen",
    "bundesmarkt": "Verkauf an den Bundesmarkt",
    "handel": "Einkauf beim Bund, Stall und Gebühren",
    "boden": "Parzellen, Städte und Inseln",
    "kaution": "Kautionen für Läden",
    "laeden": "Lizenzen und Miete für Läden",
    "lotterie": "Lotterie",
    "wettbewerb": "Angelwettbewerb und Bootsrennen",
    "termine": "Preise bei Terminen",
    "spenden": "Spenden für Bundesprojekte und Gedenktafeln",
    "wechsel": "Wechselstube",
    "bund": "Vom Betreiber gebucht",
    "anfang": "Startguthaben",
    "sonstiges": "Übriges",
}


def lies_bericht(leser: Any, *, jetzt: datetime,
                 einstellungen: Einstellungen) -> dict[str, Any]:
    """Alles für ``/chronik/wirtschaft``. Ein DatenFehler geht an den Aufrufer."""
    grenze = einstellungen.wirtschaft_berichte
    wochen = leser.frage(SQL_GELDMENGE, {"grenze": grenze}, grenze=grenze)
    hoechstens = einstellungen.listen_hoechstens
    gruppen = leser.frage(SQL_GRUPPEN, {"bis": wochen[0]["bis"], "grenze": hoechstens},
                          grenze=hoechstens) if wochen else []
    heute = ortsdatum(jetzt, einstellungen.zone)
    preise: dict[str, dict[str, Any]] = {}
    zeilen = hoechstens * PREISTAGE              # je Ware eine am Tag
    for z in leser.frage(SQL_WARENPREISE, {"von": heute - timedelta(days=PREISTAGE - 1),
                                           "bis": heute, "grenze": zeilen}, grenze=zeilen):
        preise.setdefault(z["ware"], z)          # je Ware steht der neueste Tag vorn
    posten = [{"wort": GRUPPEN.get(z["gruppe"]) or grossanfang(z["gruppe"]),
               "sonstiges": z["gruppe"] == "sonstiges",
               "netto": int(z["netto"])} for z in gruppen]
    return {
        "wochen": [{
            "von": z["von"],
            "bis": z["bis"],
            "geld": int(z["geldmenge"]),
            # Das Geld aller durch die Aktiven eines einzigen Tages wäre viel zu hoch.
            "je_spieler": (round(int(z["geldmenge"]) / z["aktive"])
                           if z["aktive"] and z["von"] < z["bis"] else None),
        } for z in wochen],
        "woher": [p for p in posten if p["netto"] > 0],
        "wohin": [p for p in reversed(posten) if p["netto"] < 0],
        "preise": list(preise.values()),
    }
