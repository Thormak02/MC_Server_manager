"""Die Uhr der Spielerseite - die EINE Stelle, an der die Zeit gelesen wird.

Jedes Modul bekommt die Zeit über eine Uhr (eine Funktion ohne Argumente, die einen
Zeitpunkt in UTC liefert), nie direkt aus der Systemzeit und nie über ``NOW()`` im SQL.
Im Betrieb steht dahinter ``systemuhr``, in den Proben ein fester Wert. Sonst hängt eine
Probe mit festem Zeitpunkt an der Tageszeit, zu der sie läuft (Notiz
probe-haengt-an-der-tageszeit), und die Sitzungsgrenzen ließen sich nicht auf die
Millisekunde prüfen.

Die Datenbank führt Zeiten als ``DATETIME(3)`` in naivem UTC - wie das Plugin
(``Datenbank.utcKalender``). Darum schneidet die Uhr auf Millisekunden ab: Was die Seite
schreibt und was sie danach liest, ist derselbe Wert.
"""
from __future__ import annotations

from datetime import date, datetime, timezone
from typing import Any, Callable
from zoneinfo import ZoneInfo

Uhr = Callable[[], datetime]


def systemuhr() -> datetime:
    """Jetzt, in UTC, auf Millisekunden abgeschnitten."""
    jetzt = datetime.now(timezone.utc)
    return jetzt.replace(microsecond=jetzt.microsecond - jetzt.microsecond % 1000)


def fuer_datenbank(zeitpunkt: datetime) -> datetime:
    """Ein Zeitpunkt als naives UTC - so, wie die Spalten ihn führen.

    Ein naiver Wert wird abgewiesen: Woher er kommt, ist nicht zu erkennen, und eine
    Ortszeit, die als UTC durchgeht, verschiebt jede Grenze um ein bis zwei Stunden.
    """
    if zeitpunkt.tzinfo is None:
        raise ValueError("Zeitpunkt ohne Zone - die Uhr liefert immer UTC")
    return zeitpunkt.astimezone(timezone.utc).replace(tzinfo=None)


def ganze_sekunden(zeitpunkt: datetime) -> int:
    """Ein Zeitpunkt als ganze Sekunden seit 1970 in UTC - für ein Formularfeld, das eine
    Zeit als Zahl trägt. Ein naiver Wert wird abgewiesen wie in ``fuer_datenbank``."""
    if zeitpunkt.tzinfo is None:
        raise ValueError("Zeitpunkt ohne Zone - die Uhr liefert immer UTC")
    return int(zeitpunkt.timestamp())


def als_utc(wert: Any) -> Any:
    """Einen nicht gekennzeichneten Zeitpunkt aus der Datenbank als UTC kennzeichnen.

    Nur ``datetime`` ohne Zone. ``date``-Werte bleiben, wie sie sind: Die Tagesspalten
    des Plugins (``spielzeit.tag``, ``tagesbonus.letzter_tag``) stehen in ORTSZEIT und
    sind keine Zeitpunkte.
    """
    if isinstance(wert, datetime) and wert.tzinfo is None:
        return wert.replace(tzinfo=timezone.utc)
    return wert


def ortsdatum(zeitpunkt: datetime, zone: ZoneInfo) -> date:
    """Das Datum, das in dieser Zone zu diesem Zeitpunkt gilt - "heute" im Spiel."""
    return zeitpunkt.astimezone(zone).date()
