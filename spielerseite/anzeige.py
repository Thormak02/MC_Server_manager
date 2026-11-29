"""Wie Zahlen, Zeiten und Dauern auf der Seite erscheinen - als Jinja-Filter.

Zeitpunkte kommen als UTC aus der Datenbank und werden in ``FMS_ZEITZONE`` gezeigt - auch
als bloßes Datum: Eine Parzelle, die um 23:30 UTC gekauft wurde, gehört in Berlin schon
zum nächsten Tag. Tagesspalten (``date``) sind dagegen schon Ortsdaten und bleiben, wie
sie sind.
"""
from __future__ import annotations

from datetime import date, datetime
from typing import Any, Callable
from zoneinfo import ZoneInfo


def zahl(wert: Any) -> str:
    """Ganze Zahl mit Punkt als Tausendertrenner: 1.234.567."""
    if wert is None:
        return ""
    return f"{int(wert):,}".replace(",", ".")


def datum_in(zone: ZoneInfo) -> Callable[[Any], str]:
    def datum(wert: Any) -> str:
        if isinstance(wert, datetime):
            if wert.tzinfo is None:
                return ""  # nie geraten: ein Zeitpunkt ohne Zone wird nicht gezeigt
            wert = wert.astimezone(zone).date()
        if isinstance(wert, date):
            return wert.strftime("%d.%m.%Y")
        return ""
    return datum


def zeit_in(zone: ZoneInfo) -> Callable[[Any], str]:
    datum = datum_in(zone)

    def zeit(wert: Any) -> str:
        if not isinstance(wert, datetime):
            return datum(wert)
        if wert.tzinfo is None:
            return ""
        return wert.astimezone(zone).strftime("%d.%m.%Y, %H:%M Uhr")
    return zeit


def dauer(sekunden: Any) -> str:
    """Eine Spielzeit: "3 Std. 12 Min.", "45 Min.", "unter einer Minute", "keine"."""
    gesamt = int(sekunden or 0)
    if gesamt <= 0:
        return "keine"
    stunden, rest = divmod(gesamt, 3600)
    minuten = rest // 60
    if stunden and minuten:
        return zahl(stunden) + " Std. " + str(minuten) + " Min."
    if stunden:
        return zahl(stunden) + " Std."
    if minuten:
        return str(minuten) + " Min."
    return "unter einer Minute"


def grossanfang(wert: Any) -> str:
    text = str(wert or "")
    return text[:1].upper() + text[1:]


def euro(cent: Any) -> str:
    """Ein Betrag in Cent als Euro: "1.234,50 €" - Geld steht in den Tabellen in Cent."""
    gesamt = int(cent or 0)
    vorzeichen = "-" if gesamt < 0 else ""
    ganz, rest = divmod(abs(gesamt), 100)
    return vorzeichen + zahl(ganz) + "," + str(rest).zfill(2) + " €"


def filter_fuer(zone: ZoneInfo) -> dict[str, Callable[[Any], str]]:
    return {"zahl": zahl, "datum": datum_in(zone), "zeit": zeit_in(zone), "dauer": dauer,
            "grossanfang": grossanfang, "euro": euro}
