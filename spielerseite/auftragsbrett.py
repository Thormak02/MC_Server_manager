"""Das Auftragsbrett - ``GET /auftragsbrett``, öffentlich: die OFFENEN Aufträge.

Die Tabelle ``auftraege`` füllt allein das Plugin (Datenbank.java, Schritt 91); die Seite
liest nur. Gezeigt wird, was das Brett im Spiel jedem zeigt (``AuftragSatz``: Menge, Ware,
geliefert, Belohnung, Frist; beim Dienst sein Text) - und nichts darüber hinaus:

- NIE gelesen werden ``geber``, ``nehmer``, ``entschieden_von``, ``vermerk``, ``gebuehr``,
  ``rest`` und die Ungelesen-Merker - auch nicht im SELECT. Das Brett im Spiel nennt den
  Geber nicht, also nennt ihn die Seite auch nicht (die Probe ``test_lesrechte`` hält die
  Spalten aus der Leseliste heraus).
- "Offen" heißt wie in ``MariaAuftraege.offene``: ``zustand = 'offen'``. Dazu ``frist >
  :jetzt``: Die Wache im Spiel schließt einen abgelaufenen Auftrag erst in ihrem Takt, die
  Seite zeigt ihn schon nicht mehr. ``:jetzt`` ist die ``stichzeit`` des
  Zwischenspeichers. Reihenfolge wie im Spiel: ``eingestellt``, dann ``id``.
- Der Text des Gebers ist Spielertext (bis 160 Zeichen) und wird in der Vorlage maskiert.

DIE WARE steht im Muster (``muster``): ein Gegenstand, wie Paper ihn mit
``ItemStack.serializeAsBytes`` schreibt (``Ladenware.alsText``) - Base64 über gzip über
NBT. Gelesen wird davon nur die Kennung (``id``) der Wurzel und ob sie ``components``
trägt (dann ist die Ware "mehr als ihr Material", wie das ``*`` im Spiel). Lang ist ein
Muster nie (ein schlichtes Material sind gut 100 Zeichen); was länger als ``MUSTER_HOECHST``
ist, liefert die Datenbank gar nicht erst aus (``CASE`` im Satz), damit der
Zwischenspeicher keine großen Texte hält. Jeder Fehler beim Lesen ergibt das Wort "Ware" -
nie eine Ausnahme und nie ein Rohtext auf der Seite.
"""
from __future__ import annotations

import base64
import binascii
import re
import struct
import zlib
from datetime import datetime
from typing import Any

from spielerseite.uhr import fuer_datenbank

# Länger ist kein Muster eines Auftrags; die Zahl steht als Literal im Satz.
MUSTER_HOECHST = 4096
# So weit darf das Entpacken wachsen - ein Gegenstand ist ein paar hundert Bytes.
ENTPACKT_HOECHST = 65536
# Tiefer schachtelt kein Gegenstand; mehr wäre ein kaputtes oder böses Muster.
TIEFE_HOECHST = 32

SQL_AUFTRAEGE = (
    "SELECT id, art, menge, geliefert, text, belohnung, frist, "
    "CASE WHEN LENGTH(muster) <= 4096 THEN muster END AS muster "
    "FROM auftraege WHERE zustand = 'offen' AND frist > :jetzt "
    "ORDER BY eingestellt, id LIMIT :grenze")

# Die Arten aus Auftrag.java; eine andere erscheint mit großem Anfang.
WARE = "ware"
DIENST = "dienst"

_KENNUNG = re.compile(r"^(?:minecraft:)?([a-z0-9_.-]{1,64})$")


class _Kaputt(Exception):
    """Das Muster lässt sich nicht lesen - die Seite sagt dann "Ware"."""


class _Leser:
    """Ein knapper NBT-Leser (Java-Format, Big Endian) - liest, überspringt, prüft Grenzen."""

    def __init__(self, daten: bytes) -> None:
        self.daten = daten
        self.stelle = 0

    def nimm(self, anzahl: int) -> bytes:
        if anzahl < 0 or self.stelle + anzahl > len(self.daten):
            raise _Kaputt("zu kurz")
        stueck = self.daten[self.stelle:self.stelle + anzahl]
        self.stelle += anzahl
        return stueck

    def zahl(self, format_: str) -> Any:
        groesse = struct.calcsize(format_)
        return struct.unpack(format_, self.nimm(groesse))[0]

    def text(self) -> str:
        laenge = self.zahl(">H")
        try:
            return self.nimm(laenge).decode("utf-8")
        except UnicodeDecodeError as fehler:
            raise _Kaputt("kein Text") from fehler

    def ueberspringe(self, art: int, tiefe: int) -> None:
        if tiefe > TIEFE_HOECHST:
            raise _Kaputt("zu tief")
        feste = {1: 1, 2: 2, 3: 4, 4: 8, 5: 4, 6: 8}
        if art in feste:
            self.nimm(feste[art])
        elif art == 7:      # Byte-Array
            self.nimm(self.zahl(">i"))
        elif art == 8:      # Text
            self.text()
        elif art == 9:      # Liste
            innen = self.zahl(">b")
            for _ in range(self.zahl(">i")):
                self.ueberspringe(innen, tiefe + 1)
        elif art == 10:     # Verbund
            self.verbund(tiefe + 1, {})
        elif art == 11:     # Int-Array
            self.nimm(4 * self.zahl(">i"))
        elif art == 12:     # Long-Array
            self.nimm(8 * self.zahl(">i"))
        else:
            raise _Kaputt("unbekannte Art " + str(art))

    def verbund(self, tiefe: int, gesucht: dict[str, Any]) -> dict[str, Any]:
        """Liest einen Verbund bis zum Ende; merkt sich Text-Werte und ob Schlüssel da sind."""
        while True:
            art = self.zahl(">b")
            if art == 0:
                return gesucht
            name = self.text()
            if art == 8:
                gesucht[name] = self.text()
            else:
                gesucht[name] = art
                self.ueberspringe(art, tiefe)


def _entpacke(roh: bytes) -> bytes:
    zerleger = zlib.decompressobj(wbits=47)   # gzip oder zlib, Kopf automatisch
    try:
        daten = zerleger.decompress(roh, ENTPACKT_HOECHST)
    except zlib.error as fehler:
        raise _Kaputt("nicht entpackbar") from fehler
    if zerleger.unconsumed_tail:
        raise _Kaputt("zu groß")
    return daten


def ware_aus_muster(muster: Any) -> tuple[str, bool] | None:
    """``(kennung, besonders)`` aus einem Muster - ``None``, wenn es nicht lesbar ist.

    Die Kennung ist der Schlüssel ohne ``minecraft:`` (``oak_log``), nur aus a-z, 0-9 und
    ``_.-``; alles andere gilt als unlesbar."""
    if not isinstance(muster, str) or not muster or len(muster) > MUSTER_HOECHST:
        return None
    try:
        roh = base64.b64decode(muster, validate=True)
        leser = _Leser(_entpacke(roh))
        if leser.zahl(">b") != 10:
            return None
        # Java schreibt die Wurzel mit Namen (meist leer); ohne Namen fängt der Verbund
        # sofort an. Erst mit Namen versuchen, sonst ohne.
        anfang = leser.stelle
        try:
            leser.text()
            werte = leser.verbund(1, {})
        except _Kaputt:
            leser.stelle = anfang
            werte = leser.verbund(1, {})
    except (_Kaputt, binascii.Error, ValueError, struct.error):
        return None
    kennung = werte.get("id")
    treffer = _KENNUNG.match(kennung) if isinstance(kennung, str) else None
    if treffer is None:
        return None
    besonders = "components" in werte or "tag" in werte
    return treffer.group(1), besonders


def warenname(kennung: str) -> str:
    """``oak_log`` -> ``Oak Log`` - das Wort, das jeder vom Gegenstand kennt."""
    return " ".join(teil[:1].upper() + teil[1:] for teil in re.split(r"[_.-]+", kennung) if teil)


def _zahl(wert: Any) -> int:
    return int(wert or 0)


def lies_auftraege(leser: Any, *, stichzeit: datetime,
                   hoechstens: int) -> tuple[list[dict[str, Any]], bool]:
    """Die offenen Aufträge, älteste zuerst, und ob die Liste gekürzt ist."""
    grenze = hoechstens + 1
    zeilen = leser.frage(SQL_AUFTRAEGE, {"jetzt": fuer_datenbank(stichzeit), "grenze": grenze},
                         grenze=grenze)
    gekuerzt = len(zeilen) > hoechstens
    liste = []
    for z in zeilen[:hoechstens]:
        art = str(z.get("art") or "")
        eintrag: dict[str, Any] = {
            "nummer": _zahl(z.get("id")),
            "dienst": art == DIENST,
            "art": ("Dienst" if art == DIENST else "Ware" if art == WARE
                    else art[:1].upper() + art[1:]),
            "text": str(z.get("text") or ""),
            "belohnung": _zahl(z.get("belohnung")),
            "frist": z.get("frist"),
            "menge": _zahl(z.get("menge")),
            "geliefert": _zahl(z.get("geliefert")),
            "ware": "",
            "besonders": False,
        }
        if not eintrag["dienst"]:
            ware = ware_aus_muster(z.get("muster"))
            if ware is None:
                eintrag["ware"] = "Ware"
            else:
                eintrag["ware"] = warenname(ware[0])
                eintrag["besonders"] = ware[1]
        liste.append(eintrag)
    return liste, gekuerzt
