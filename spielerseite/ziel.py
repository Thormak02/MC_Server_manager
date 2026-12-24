"""Wohin es nach der Anmeldung geht - nur Pfade DIESER Seite.

``weiter`` kommt aus der Adresse, aus einem versteckten Feld oder aus der Tabelle der
Vorgänge und wird bei JEDEM Gebrauch neu geprüft. Alles, was ein Browser als fremden Rechner
lesen könnte (``//boese``, ``/\\boese``, ``https:``), fällt weg - sonst führte ein Link auf
die echte Anmeldung nach dem Einloggen auf eine fremde Seite.
"""
from __future__ import annotations

from urllib.parse import quote, urlsplit

from starlette.requests import Request

from spielerseite.einstellungen import herkunft_von

HOECHSTENS = 300
# Seiten, auf die niemand zurück will: die Anmeldung selbst und was keine Seite ist.
_NIE = ("/anmelden", "/registrieren", "/abmelden", "/statisch",
        "/profil/wappen.png", "/shop/qr.png")


def sicher(weiter: str | None) -> str:
    """Der Pfad (mit Abfrage) - oder "", wenn er keiner von hier ist."""
    wert = weiter or ""
    if not wert.startswith("/") or len(wert) > HOECHSTENS:
        return ""
    # Nur druckbares ASCII, kein Backslash: Browser lesen ihn wie einen Schrägstrich.
    if any(not 33 <= ord(zeichen) <= 126 for zeichen in wert) or chr(92) in wert:
        return ""
    pfad = wert.partition("?")[0].partition("#")[0]
    if "//" in pfad or any(pfad == nie or pfad.startswith(nie + "/") for nie in _NIE):
        return ""
    return wert


def der_anfrage(request: Request, herkunft: str) -> str:
    """Wohin zurück, wenn DIESE Anfrage an der Anmeldung scheitert: bei GET sie selbst, bei
    einem Formular die Seite, auf der es stand (``Referer``, nur von hier)."""
    if request.method in ("GET", "HEAD"):
        abfrage = request.url.query
        return sicher(quote(request.url.path, safe="/") + ("?" + abfrage if abfrage else ""))
    verweis = request.headers.get("referer")
    if not verweis or herkunft_von(verweis) != herkunft:
        return ""
    teile = urlsplit(verweis)
    return sicher(teile.path + ("?" + teile.query if teile.query else ""))


def mit_weiter(pfad: str, weiter: str) -> str:
    """``pfad`` mit dem geprüften Ziel als Abfrage - oder ohne, wenn es keins gibt."""
    geprueft = sicher(weiter)
    return pfad + "?weiter=" + quote(geprueft, safe="/") if geprueft else pfad
