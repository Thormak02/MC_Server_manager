"""Das Wappen eines Spielers - das PNG, das das Plugin in ``wappen.bild`` ablegt (Schritt 89).

Die Seite liest es nur. Ausgeliefert wird es von EINEM eigenen Pfad (``/profil/wappen.png``)
als ``image/png`` und nie als Teil einer Seite: Aus der Datenbank kommt kein HTML. Der Satz
fragt mit ``:ich`` aus der Sitzung und lässt zu große Bilder schon in der Datenbank weg
(``LENGTH(bild) <= :hoechst``), damit nichts Übergroßes in den Arbeitsspeicher der Seite
kommt; ob es ein PNG ist, prüft ``png_oder_nichts`` an der Signatur.
"""
from __future__ import annotations

from typing import Any

from spielerseite.datenbank import Quelle

# Das Plugin schreibt ein Wappen mit Bildgröße 4 (Wappenablage.BILDGROESSE): wenige KB.
HOECHSTE_BYTES = 65536

SIGNATUR = b"\x89PNG\r\n\x1a\n"

SQL_WAPPEN_BILD = ("SELECT bild FROM wappen WHERE traeger = :ich AND LENGTH(bild) <= :hoechst")


def png_oder_nichts(roh: Any) -> bytes | None:
    """Die Bytes, wenn sie ein PNG in der Größengrenze sind - sonst ``None``."""
    if not isinstance(roh, (bytes, bytearray, memoryview)):
        return None
    bild = bytes(roh)
    if len(bild) > HOECHSTE_BYTES or not bild.startswith(SIGNATUR):
        return None
    return bild


def lies_wappen_bild(quelle: Quelle, ich: str) -> bytes | None:
    zeilen = quelle.frage(SQL_WAPPEN_BILD, {"ich": ich, "hoechst": HOECHSTE_BYTES}, grenze=1)
    return png_oder_nichts(zeilen[0].get("bild")) if zeilen else None
