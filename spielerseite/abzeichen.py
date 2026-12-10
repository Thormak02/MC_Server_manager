"""Die Abzeichen der Förderer und Stifter - aus ``mitglieder_spiegel`` (schreibt der Manager).

Ein Abzeichen ist ÖFFENTLICH (Teil der Leistung, Plan 12b.7): neben dem Namen in den
Ranglisten, im Städteverzeichnis und auf den Stadtseiten, dazu im eigenen Profil. Es gilt,
solange ``bis`` nach dem Zeitpunkt der Abfrage liegt. Die öffentlichen Seiten lassen die
Kennungen aus ``ohne_abzeichen`` aus (ein Widerspruch, Datenschutz Abschnitte 11 und 14);
das eigene Profil zeigt die Mitgliedschaft weiter.

Die öffentlichen Seiten fragen über den Zwischenspeicher, mit seiner ``stichzeit`` statt
``:jetzt`` - sonst hätte jede Sekunde einen eigenen Schlüssel. Ein Abzeichen, das gerade
abgelaufen ist, steht darum höchstens eine Frist des Speichers länger da.

Scheitert die Abfrage, erscheinen die Listen OHNE Abzeichen (mit einer Zeile im Protokoll):
Eine Rangliste fällt nicht aus, weil das eigene Schema gerade nicht antwortet.
"""
from __future__ import annotations

import logging
from datetime import datetime
from typing import Any, Iterable

from spielerseite.datenbank import DatenFehler, Quelle
from spielerseite.einstellungen import Einstellungen
from spielerseite.uhr import fuer_datenbank

log = logging.getLogger("spielerseite.abzeichen")

# Höchstens so viele laufende Mitgliedschaften liest eine Abfrage - LIMIT und Lesegrenze
# sind dieselbe Zahl.
HOECHSTENS = 5000

EIGEN_ABZEICHEN = ("SELECT spieler, stufe FROM mitglieder_spiegel WHERE bis > :jetzt "
                   "ORDER BY spieler LIMIT :grenze")

EIGEN_MITGLIEDSCHAFT = ("SELECT stufe, bis FROM mitglieder_spiegel "
                        "WHERE spieler = :ich AND bis > :jetzt")


def abzeichen_fuer(leser: Any, kennungen: Iterable[Any], *, jetzt: datetime,
                   einstellungen: Einstellungen) -> dict[str, str]:
    """``{kennung: Wort}`` für die Kennungen, die gerade ein Abzeichen tragen - ohne die,
    deren Abzeichen oder Namen der Betreiber ausgeblendet hat."""
    gesucht = {str(k) for k in kennungen if k} - einstellungen.ohne_abzeichen
    if not gesucht:
        return {}
    try:
        zeilen = leser.frage_eigen(EIGEN_ABZEICHEN, {"jetzt": fuer_datenbank(jetzt),
                                                     "grenze": HOECHSTENS},
                                   grenze=HOECHSTENS)
    except DatenFehler as fehler:
        log.warning("Abzeichen nicht lesbar, die Liste erscheint ohne: %s", fehler.genauer)
        return {}
    return {str(z.get("spieler")): einstellungen.abzeichen(str(z.get("stufe") or ""))
            for z in zeilen if str(z.get("spieler")) in gesucht and z.get("stufe")}


def mitgliedschaft(quelle: Quelle, ich: str, *, jetzt: datetime,
                   einstellungen: Einstellungen) -> dict[str, Any] | None:
    """Die laufende Mitgliedschaft des Spielers der Sitzung - oder None."""
    zeilen = quelle.frage_eigen(EIGEN_MITGLIEDSCHAFT,
                                {"ich": ich, "jetzt": fuer_datenbank(jetzt)}, grenze=1)
    if not zeilen or not zeilen[0].get("stufe"):
        return None
    return {"wort": einstellungen.abzeichen(str(zeilen[0]["stufe"])),
            "stufe": str(zeilen[0]["stufe"]),
            "bis": zeilen[0].get("bis")}
