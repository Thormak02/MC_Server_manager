"""Das Impressum der Spielerseite - uebernommen von der Hauptseite des Betreibers.

Name und Anschrift stehen nie im oeffentlichen Repo. Der Manager liest darum einmal am Tag
das Impressum der Hauptseite und legt den TEXT in der Tabelle ``impressum`` der Spielerseite
ab (Zeile 'haupt'). Wer auf der Seite Shop einen eigenen Text schreibt (Zeile 'seite'), hat
Vorrang. So bleibt die Kopie richtig, wenn sich auf der Hauptseite etwas aendert.

NUR IM BETRIEB (als SYSTEM): Ein Entwicklungsrechner schreibt nichts in diese Tabelle.
Kommt etwas an, das kein Impressum ist, bleibt der alte Text stehen.
"""
from __future__ import annotations

import urllib.request
from datetime import datetime, timedelta, timezone
from html.parser import HTMLParser

from app.services import shop_service
from app.services import spielerseite_db_service as sdb

NACH_ERFOLG = timedelta(hours=24)
NACH_FEHLER = timedelta(minutes=5)
GROESSE_HOECHSTENS = 1_000_000
# Ohne diese Stellen ist es kein vollstaendiges Impressum (Paragraf 5 DDG).
PFLICHT = ("§ 5 DDG", chr(64), "Telefon")

_wieder_ab: datetime | None = None


class _Leser(HTMLParser):
    """Der Text von der Ueberschrift ``von`` bis zur Ueberschrift ``bis`` (ihre ids)."""

    def __init__(self, von: str, bis: str) -> None:
        super().__init__()
        self._von, self._bis, self._an = von, bis, False
        self.text = ""

    def handle_starttag(self, tag, attrs):
        if tag == "h2":
            kennung = dict(attrs).get("id")
            self._an = (self._an or kennung == self._von) and kennung != self._bis
            if self._an:
                self.text += "\n\n## "
        elif self._an and tag == "br":
            self.text += "\n"
        elif self._an and tag in ("p", "address"):
            self.text += "\n\n"

    def handle_endtag(self, tag):
        if self._an and tag == "h2":
            self.text += "\n\n"

    def handle_data(self, data):
        if self._an:
            # Ein Umbruch im Quelltext ist keiner im Text.
            self.text += data.replace("\r", " ").replace("\n", " ")


def lies_text(html: str, von: str, bis: str) -> str:
    """Das Impressum als Text ("## " vor einer Ueberschrift) - "" wenn es keines ist."""
    leser = _Leser(von, bis)
    leser.feed(html)
    leser.close()
    zeilen = [" ".join(zeile.split()) for zeile in leser.text.split("\n")]
    absaetze: list[str] = []
    for absatz in "\n".join(zeilen).split("\n\n"):
        if absatz.strip():
            absaetze.append(absatz.strip())
    text = "\n\n".join(absaetze)
    if len(text) > shop_service.IMPRESSUM_HOECHSTENS or any(p not in text for p in PFLICHT):
        return ""
    return text


def _hole(url: str) -> str:
    if not url.startswith("https://"):
        raise ValueError("nur https")
    anfrage = urllib.request.Request(url, headers={"User-Agent": "mcsm-impressum"})
    with urllib.request.urlopen(anfrage, timeout=10) as antwort:
        return antwort.read(GROESSE_HOECHSTENS).decode("utf-8", "replace")


def uebernimm() -> bool:
    """Das Impressum der Hauptseite in die Tabelle der Spielerseite. Wirft nie nach aussen."""
    from app.services import spielerseite_bereitstellung_service

    global _wieder_ab
    jetzt = datetime.now(timezone.utc)
    if _wieder_ab is not None and jetzt < _wieder_ab:
        return False
    if not spielerseite_bereitstellung_service.laeuft_als_system():
        return False
    _wieder_ab = jetzt + NACH_FEHLER
    try:
        quelle = shop_service.vorgabe().get("impressum") or {}
        text = lies_text(_hole(str(quelle.get("url") or "")), str(quelle.get("von") or ""),
                         str(quelle.get("bis") or ""))
        if not text:
            return False
        shop_service.schreibe_impressum("haupt", text)
    except (OSError, ValueError, shop_service.ShopFehler, sdb.SpielerseiteDbFehler):
        return False
    _wieder_ab = jetzt + NACH_ERFOLG
    return True
