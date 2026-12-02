"""Der Zwischenspeicher der öffentlichen Seiten - höchstens eine Abfrage je Frist.

Plan 12b.5: "Ranglisten und Statistiken werden minütlich erneuert, nicht bei jedem
Aufruf. Eine öffentliche Seite darf den Spielserver nicht ausbremsen." Darum geht jede
öffentliche Abfrage über ``Zwischenspeicher.frage``: Dieselbe Abfrage mit denselben
Werten und derselben Grenze wird innerhalb von ``FMS_ZWISCHENSPEICHER_SEKUNDEN`` nur
EINMAL an die Datenbank gegeben. Gemerkt wird im Arbeitsspeicher dieses Prozesses, nicht
in der Datenbank und nicht im Browser.

WAS NICHT HINEINGEHÖRT
- Die Seiten EINES Spielers (Profil, eigene Meldungen) lesen über ``Laufzeit.quelle``
  und nie hierüber - sonst sähe ein zweiter Besucher binnen einer Minute die Antwort für
  den ersten, sobald ein Schlüssel einmal falsch gebildet wäre.
- Ein Datenbankfehler: ``DatenFehler`` geht an den Aufrufer und wird nicht gemerkt. Der
  nächste Aufruf fragt wieder, statt eine Minute lang den Fehler zu zeigen.

ZEITPUNKTE IN DER ABFRAGE
Eine Abfrage mit ``:jetzt`` hätte bei jedem Aufruf einen anderen Schlüssel und träfe nie.
Wer einen Zeitpunkt braucht (die Bannliste), nimmt ``stichzeit``: die Uhr, auf den Anfang
der laufenden Frist abgerundet. Ein Bann, der gerade abgelaufen ist, steht damit höchstens
eine Frist lang weiter da - so lange, wie der Zwischenspeicher ohnehin alt sein darf.

DIE OBERGRENZE
Jede erfundene Stadtnummer wäre ein neuer Schlüssel. Darum behält der Speicher höchstens
``FMS_ZWISCHENSPEICHER_HOECHSTENS`` Einträge: Ist er voll, fliegen zuerst die abgelaufenen,
dann die ältesten.

DAS EIGENE SCHEMA
``frage_eigen`` tut dasselbe für die öffentlichen Lesesätze des eigenen Schemas (Sortiment,
Kostenbalken und QR-Bild des Shops, die Fassung der Rechtstexte, die Abzeichen). Ihr
Schlüssel trägt den Weg mit; ein Satz des einen Schemas trifft nie die Antwort des anderen.
"""
from __future__ import annotations

import threading
from dataclasses import dataclass
from datetime import datetime, timezone
from typing import Any

from spielerseite.datenbank import Quelle
from spielerseite.uhr import Uhr


@dataclass(frozen=True)
class _Eintrag:
    geholt: datetime
    zeilen: tuple[dict[str, Any], ...]


def _schluessel(weg: str, sql: str, werte: dict[str, Any] | None,
                grenze: int) -> tuple[Any, ...]:
    # Die Werte sind Kennungen, Zahlen, Tage und Zeitpunkte - alle hashbar. Sortiert, damit
    # dieselben Werte in anderer Reihenfolge derselbe Schlüssel sind. Der Weg (Spielschema
    # oder eigenes Schema) gehört dazu.
    return (weg, sql, tuple(sorted((werte or {}).items())), grenze)


class Zwischenspeicher:
    """Steht vor der Datenquelle und gibt öffentliche Abfragen höchstens einmal je Frist weiter."""

    def __init__(self, quelle: Quelle, uhr: Uhr, *, sekunden: int, hoechstens: int) -> None:
        if sekunden < 0 or hoechstens < 1:
            raise ValueError("sekunden ab 0, hoechstens ab 1")
        self._quelle = quelle
        self._uhr = uhr
        self._sekunden = sekunden
        self._hoechstens = hoechstens
        self._ablage: dict[tuple[Any, ...], _Eintrag] = {}
        self._schloss = threading.Lock()

    @property
    def eintraege(self) -> int:
        with self._schloss:
            return len(self._ablage)

    def stichzeit(self, jetzt: datetime) -> datetime:
        """Der Anfang der laufenden Frist - der Zeitpunkt, mit dem eine Abfrage fragt."""
        if self._sekunden == 0:
            return jetzt
        sekunden = int(jetzt.timestamp())
        return datetime.fromtimestamp(sekunden - sekunden % self._sekunden, tz=timezone.utc)

    def frage(self, sql: str, werte: dict[str, Any] | None = None, *,
              grenze: int) -> list[dict[str, Any]]:
        """Wie ``Quelle.frage`` - aus dem Speicher, solange die Antwort jünger als die Frist ist.

        Zurück kommt immer eine KOPIE: Wer eine Zeile ändert, ändert nicht die Antwort
        für den nächsten Besucher.
        """
        schluessel = _schluessel("frage", sql, werte, grenze)
        jetzt = self._uhr()
        gemerkt = self._gemerkt(schluessel, jetzt)
        if gemerkt is not None:
            return gemerkt
        # Ausserhalb des Schlosses: Eine langsame Datenbank hält sonst jede andere Seite auf.
        # Wirft die Quelle, wird nichts gemerkt.
        return self._merke(schluessel, jetzt, self._quelle.frage(sql, werte, grenze=grenze))

    def frage_eigen(self, sql: str, werte: dict[str, Any] | None = None, *,
                    grenze: int) -> list[dict[str, Any]]:
        """Wie ``Quelle.frage_eigen`` - mit derselben Frist und denselben Regeln wie ``frage``."""
        schluessel = _schluessel("frage_eigen", sql, werte, grenze)
        jetzt = self._uhr()
        gemerkt = self._gemerkt(schluessel, jetzt)
        if gemerkt is not None:
            return gemerkt
        return self._merke(schluessel, jetzt,
                           self._quelle.frage_eigen(sql, werte, grenze=grenze))

    def _gemerkt(self, schluessel: tuple[Any, ...], jetzt: datetime
                 ) -> list[dict[str, Any]] | None:
        with self._schloss:
            eintrag = self._ablage.get(schluessel)
            if eintrag is not None and (jetzt - eintrag.geholt).total_seconds() < self._sekunden:
                return [dict(zeile) for zeile in eintrag.zeilen]
        return None

    def _merke(self, schluessel: tuple[Any, ...], jetzt: datetime,
               zeilen: list[dict[str, Any]]) -> list[dict[str, Any]]:
        if self._sekunden > 0:
            with self._schloss:
                self._raeume(jetzt, schluessel)
                self._ablage[schluessel] = _Eintrag(jetzt, tuple(dict(z) for z in zeilen))
        return [dict(zeile) for zeile in zeilen]

    def _raeume(self, jetzt: datetime, neu: tuple[Any, ...]) -> None:
        if neu in self._ablage or len(self._ablage) < self._hoechstens:
            return
        for alt in [s for s, e in self._ablage.items()
                    if (jetzt - e.geholt).total_seconds() >= self._sekunden]:
            del self._ablage[alt]
        while len(self._ablage) >= self._hoechstens:
            aeltester = min(self._ablage, key=lambda s: self._ablage[s].geholt)
            del self._ablage[aeltester]
