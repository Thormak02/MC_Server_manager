"""Eine echte SQL-Maschine für die Proben: SQLite im Arbeitsspeicher.

Die ``Attrappe`` in ``hilfen.py`` nimmt jeden Lesesatz des Spielschemas an und gibt zurück,
was die Probe ihr gegeben hat. Ob ein ``WHERE``, ein ``ORDER BY``, ein ``NOT IN`` oder ein
``COUNT(DISTINCT`` das Richtige tut, sieht sie nie - und genau darin stecken die Regeln der
Seiten (Stadtkassen raus, geltende Banne, Stadtbürger ohne Besitzer, Gleichstand, der
Ablauf eines Codes, nur die eigene Zeile). Hier laufen die Sätze der Seite WIRKLICH, gegen
Zeilen, die die Probe hineinlegt.

ZWEI SCHEMATA WIE IM BETRIEB - ZWEI VERBINDUNGEN
- ``frage`` liest das SPIELSCHEMA. Seine Tabellen kommen aus der Leseliste
  (``lesrechte.json``), und zwar NUR mit den Spalten, die dort stehen. Liest ein Satz eine
  Spalte, die nicht in der Liste steht, scheitert er hier laut ("no such column") - so
  prüft jede Seitenprobe die Leseliste gleich mit.
- ``frage_eigen`` und ``schreibe_eigen`` gehen an ``EigenesSchema``, eine EIGENE
  Verbindung. Dessen Tabellen legt ``schema.migriere`` an, aus denselben ``SCHRITTE``n, die
  im Betrieb laufen - es gibt keine zweite Liste der Spalten. Herausgenommen werden nur die
  MariaDB-Zusätze, die SQLite nicht kennt und die für die Zeilen nichts bedeuten
  (``fuer_sqlite``). Ein Satz des einen Schemas sieht die Tabellen des anderen nicht.
- Ein doppelter Schlüssel wird ``Doppelt`` - dieselbe Ausnahme wie bei
  ``Datenquelle.schreibe_eigen``; jede andere verletzte Bedingung ein ``DatenFehler``.
  Ein Satz, den SQLite gar nicht ausführen kann (falsche Spalte, falsche Tabelle), wirft
  dagegen laut seinen eigenen Fehler: Das ist ein Fehler des Satzes, keine Störung.

SQLite ist nicht MariaDB. Dass jeder Lesesatz auch dort läuft, prüft
``test_echtes_probenschema``; hier geht es um die Bedeutung. Zeiten werden als Text in
EINER Form abgelegt (``2026-03-10 14:30:00.000`` für Zeitpunkte, ``2026-03-10`` für Tage),
damit der Textvergleich der zeitliche ist - auch für die Werte, die die Seite hineinreicht.
Ein Zeitpunkt MIT Zone wird abgewiesen: Die Spalten führen naives UTC, und die Seite muss
``fuer_datenbank`` benutzen.

Wie die Attrappe schreibt die Probenbank jeden Aufruf VOR der Antwort mit (Notiz
mitschrift-sieht-keinen-wurf) und gibt höchstens ``grenze`` Zeilen zurück (fetchmany).
"""
from __future__ import annotations

import re
import sqlite3
import threading
from collections.abc import Iterator, MutableMapping
from datetime import date, datetime, timezone
from types import MappingProxyType
from typing import Any, Mapping

from spielerseite import schema
from spielerseite.datenbank import (SATZ_NICHT_ERREICHBAR, DatenFehler, Doppelt, pruefe_grenze,
                                    pruefe_lesend)
from spielerseite.lesrechte import lade

_ZEITPUNKT = re.compile(r"^\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}\.\d{3}$")
_TAG = re.compile(r"^\d{4}-\d{2}-\d{2}$")

# Die MariaDB-Zusätze der Schemaschritte, die SQLite nicht kennt. Beide bedeuten nichts für
# die Zeilen: ein gewöhnlicher Index (``KEY name (spalte)``) und die Speicherart samt
# Zeichensatz. Ein ``UNIQUE KEY`` passt hier mit Absicht NICHT: Er bestimmt, was ``Doppelt``
# ist, und bleibt darum stehen - SQLite weist ihn laut ab, und wer ihn einführt, baut die
# Übersetzung, statt dass er still verschwindet.
_INDEX = re.compile(r",\s*KEY\s+\w+\s*\([^()]*\)")
_SPEICHERART = re.compile(r"\s*ENGINE=InnoDB DEFAULT CHARSET=utf8mb4\s*$")

# Die Fehlernamen von SQLite für einen Primärschlüssel bzw. eindeutigen Schlüssel, der
# schon belegt ist - im Betrieb MariaDB-Fehler 1062.
_DOPPELT = frozenset({"SQLITE_CONSTRAINT_PRIMARYKEY", "SQLITE_CONSTRAINT_UNIQUE"})

# Der Zeitpunkt, den die Standzeile des eigenen Schemas trägt. Keine Probe liest ihn.
_EINGERICHTET = datetime(2026, 1, 1, tzinfo=timezone.utc)


def fuer_sqlite(satz: str) -> str:
    """Ein Satz der Schemaschritte ohne die MariaDB-Zusätze (siehe ``_INDEX``)."""
    return _SPEICHERART.sub("", _INDEX.sub("", satz))


def _hinein(wert: Any, wo: str) -> Any:
    if isinstance(wert, datetime):
        if wert.tzinfo is not None:
            raise AssertionError("Zeitpunkt mit Zone an " + wo + " - die Spalten führen "
                                 "naives UTC (fuer_datenbank benutzen)")
        return wert.isoformat(sep=" ", timespec="milliseconds")
    if isinstance(wert, date):
        return wert.isoformat()
    return wert


def _roh(werte: Mapping[str, Any] | None) -> dict[str, Any]:
    return {name: _hinein(wert, ":" + name) for name, wert in (werte or {}).items()}


def _heraus(wert: Any, *, mit_zone: bool = True) -> Any:
    """Wie die Lesefunktion der Seite: ein Zeitpunkt als UTC gekennzeichnet (``als_utc``).
    ``mit_zone=False`` gibt ihn so, wie die Spalte ihn führt - für den Blick der Proben."""
    if isinstance(wert, str):
        if _ZEITPUNKT.match(wert):
            zeitpunkt = datetime.strptime(wert, "%Y-%m-%d %H:%M:%S.%f")
            return zeitpunkt.replace(tzinfo=timezone.utc) if mit_zone else zeitpunkt
        if _TAG.match(wert):
            return date.fromisoformat(wert)
    return wert


class _Schritte:
    """``schema.Ausfuehrer`` gegen SQLite: So laufen die Schemaschritte der Seite selbst."""

    def __init__(self, db: sqlite3.Connection) -> None:
        self._db = db

    def abfrage(self, sql: str, werte: dict[str, Any], grenze: int) -> list[dict[str, Any]]:
        zeiger = self._db.execute(fuer_sqlite(sql), _roh(werte))
        spalten = [beschreibung[0] for beschreibung in zeiger.description]
        return [dict(zip(spalten, zeile)) for zeile in zeiger.fetchmany(grenze)]

    def ausfuehren(self, sql: str, werte: dict[str, Any]) -> int:
        return self._db.execute(fuer_sqlite(sql), _roh(werte)).rowcount


class EigenesSchema:
    """Die eigenen Tabellen der Seite (Sitzungen, eingelöste Codes) - mit echtem SQL.

    Hier entscheidet SQLite, was ein ``DELETE ... WHERE zuletzt_am < :leerlauf_grenze``
    löscht, nicht ein Nachbau in Python. ``lege`` und ``zeilen`` sind für Aufbau und Blick
    der Proben; die Seite selbst geht nur über ``frage`` und ``schreibe``.
    """

    def __init__(self) -> None:
        # check_same_thread=False: Der TestClient und der Takt arbeiten in anderen Fäden.
        # Das Schloss macht jeden Zugriff einzeln. Ohne eigene Transaktion: Jeder Satz gilt
        # sofort, wie ``engine.begin()`` je Schreibsatz im Betrieb.
        self._db = sqlite3.connect(":memory:", check_same_thread=False, isolation_level=None)
        self._schloss = threading.Lock()
        gelaufen = schema.migriere(_Schritte(self._db), _EINGERICHTET)
        assert gelaufen == schema.hoechste_fassung(), gelaufen
        self.spalten: dict[str, list[str]] = {}
        self.schluessel: dict[str, str] = {}
        namen = self._db.execute(
            "SELECT name FROM sqlite_master WHERE type = 'table' ORDER BY name").fetchall()
        for (tabelle,) in namen:
            info = self._db.execute("PRAGMA table_info(" + tabelle + ")").fetchall()
            self.spalten[tabelle] = [z[1] for z in info]
            primaer = [z[1] for z in info if z[5]]
            assert primaer, tabelle
            # Bei mehreren Spalten nur zum Ordnen - ein Tabellenblick braucht genau eine.
            self.schluessel[tabelle] = ", ".join(primaer)

    # --- die Wege der Seite ---------------------------------------------------------

    def frage(self, sql: str, werte: dict[str, Any] | None = None, *,
              grenze: int) -> list[dict[str, Any]]:
        gesaeubert = pruefe_lesend(sql)
        pruefe_grenze(grenze)
        with self._schloss:
            zeiger = self._db.execute(gesaeubert, _roh(werte))
            spalten = [beschreibung[0] for beschreibung in zeiger.description]
            zeilen = zeiger.fetchmany(grenze)
        return [{name: _heraus(wert) for name, wert in zip(spalten, zeile)} for zeile in zeilen]

    def schreibe(self, sql: str, werte: dict[str, Any] | None = None) -> int:
        with self._schloss:
            try:
                return self._db.execute(sql, _roh(werte)).rowcount
            except sqlite3.IntegrityError as fehler:
                if fehler.sqlite_errorname in _DOPPELT:
                    raise Doppelt(SATZ_NICHT_ERREICHBAR, "doppelter Schluessel") from fehler
                raise DatenFehler(SATZ_NICHT_ERREICHBAR,
                                  "IntegrityError: " + str(fehler)) from fehler

    # --- Aufbau und Blick der Proben -------------------------------------------------

    def lege(self, tabelle: str, *zeilen: Mapping[str, Any]) -> None:
        """Zeilen hineinlegen, an der Seite vorbei; fehlende Spalten bleiben NULL."""
        for zeile in zeilen:
            unbekannt = set(zeile) - set(self.spalten[tabelle])
            assert not unbekannt, tabelle + " hat keine Spalte " + str(unbekannt)
            namen = list(zeile)
            with self._schloss:
                self._db.execute(
                    "INSERT INTO " + tabelle + " (" + ", ".join(namen) + ") VALUES ("
                    + ", ".join("?" for _ in namen) + ")",
                    [_hinein(zeile[n], tabelle + "." + n) for n in namen])

    def zeilen(self, tabelle: str) -> list[dict[str, Any]]:
        """Alle Zeilen, nach dem Primärschlüssel - die Zeiten naiv, wie die Spalte sie führt."""
        spalten = self.spalten[tabelle]
        with self._schloss:
            roh = self._db.execute("SELECT " + ", ".join(spalten) + " FROM " + tabelle
                                   + " ORDER BY " + self.schluessel[tabelle]).fetchall()
        return [{name: _heraus(wert, mit_zone=False) for name, wert in zip(spalten, zeile)}
                for zeile in roh]

    def entferne(self, tabelle: str, schluessel: Any) -> int:
        """Eine Zeile nach ihrem Primärschlüssel löschen, an der Seite vorbei."""
        with self._schloss:
            return self._db.execute("DELETE FROM " + tabelle + " WHERE "
                                    + self.schluessel[tabelle] + " = ?", [schluessel]).rowcount

    def blick(self, tabelle: str) -> "Tabellenblick":
        return Tabellenblick(self, tabelle)


class Tabellenblick(MutableMapping):
    """Eine eigene Tabelle als ``{Primärschlüssel: übrige Spalten}`` - für die Proben.

    Lesen ist ein SELECT, Setzen ein INSERT (ein belegter Schlüssel wirft, wie in der
    Tabelle), Löschen ein DELETE. Eine gelesene Zeile ist NUR lesbar: Wer eine Spalte
    ändern will, nimmt den Satz der Seite - sonst änderte die Probe ihre Kopie und nicht
    die Tabelle, und niemand merkte es.
    """

    def __init__(self, eigen: EigenesSchema, tabelle: str) -> None:
        self._eigen = eigen
        self._tabelle = tabelle
        self._schluessel = eigen.schluessel[tabelle]

    def _alle(self) -> dict[Any, Mapping[str, Any]]:
        alle: dict[Any, Mapping[str, Any]] = {}
        for zeile in self._eigen.zeilen(self._tabelle):
            schluessel = zeile.pop(self._schluessel)
            alle[schluessel] = MappingProxyType(zeile)
        return alle

    def __getitem__(self, schluessel: Any) -> Mapping[str, Any]:
        return self._alle()[schluessel]

    def __setitem__(self, schluessel: Any, zeile: Mapping[str, Any]) -> None:
        self._eigen.lege(self._tabelle, {self._schluessel: schluessel, **zeile})

    def __delitem__(self, schluessel: Any) -> None:
        if not self._eigen.entferne(self._tabelle, schluessel):
            raise KeyError(schluessel)

    def __iter__(self) -> Iterator[Any]:
        return iter(list(self._alle()))

    def __len__(self) -> int:
        return len(self._alle())

    def __repr__(self) -> str:
        return self._tabelle + repr({k: dict(v) for k, v in self._alle().items()})


class MitEigenemSchema:
    """Der Blick auf die zwei eigenen Tabellen - für jede Quelle mit ``self.eigen``."""

    eigen: EigenesSchema

    @property
    def sitzungen(self) -> Tabellenblick:
        return self.eigen.blick("konto_sitzungen")

    @property
    def eingeloest(self) -> Tabellenblick:
        return self.eigen.blick("eingeloeste_codes")


class Probenbank(MitEigenemSchema):
    """Steht für die ganze Datenquelle - beide Schemata mit echter SQL-Auswertung.

    ``fehler`` ordnet einem Satz (gleich welchen Schemas) eine Ausnahme zu, die statt der
    Antwort kommt - für die Proben einer Störung.
    """

    def __init__(self) -> None:
        self.tabellen = lade()
        # check_same_thread=False: Der TestClient führt die def-Routen in einem anderen
        # Faden aus. Das Schloss macht jeden Zugriff einzeln.
        self._db = sqlite3.connect(":memory:", check_same_thread=False)
        self._schloss = threading.Lock()
        for tabelle, spalten in self.tabellen.items():
            self._db.execute("CREATE TABLE " + tabelle + " (" + ", ".join(spalten) + ")")
        self.eigen = EigenesSchema()
        self.aufrufe: list[tuple[str, str, dict[str, Any], int | None]] = []
        self.fehler: dict[str, BaseException] = {}

    def lege(self, tabelle: str, *zeilen: dict[str, Any]) -> None:
        """Zeilen in eine Tabelle des Spielschemas legen; fehlende Spalten bleiben NULL."""
        for zeile in zeilen:
            unbekannt = set(zeile) - set(self.tabellen[tabelle])
            assert not unbekannt, tabelle + " hat in der Leseliste keine Spalte " + str(unbekannt)
            namen = list(zeile)
            with self._schloss:
                self._db.execute(
                    "INSERT INTO " + tabelle + " (" + ", ".join(namen) + ") VALUES ("
                    + ", ".join("?" for _ in namen) + ")",
                    [_hinein(zeile[n], tabelle + "." + n) for n in namen])

    def frage(self, sql: str, werte: dict[str, Any] | None = None, *,
              grenze: int) -> list[dict[str, Any]]:
        werte = dict(werte or {})
        self.aufrufe.append(("frage", sql, werte, grenze))
        if sql in self.fehler:
            raise self.fehler[sql]
        gesaeubert = pruefe_lesend(sql)
        pruefe_grenze(grenze)
        with self._schloss:
            zeiger = self._db.execute(gesaeubert, _roh(werte))
            spalten = [beschreibung[0] for beschreibung in zeiger.description]
            zeilen = zeiger.fetchmany(grenze)
        return [{name: _heraus(wert) for name, wert in zip(spalten, zeile)} for zeile in zeilen]

    def frage_eigen(self, sql: str, werte: dict[str, Any] | None = None, *,
                    grenze: int) -> list[dict[str, Any]]:
        werte = dict(werte or {})
        self.aufrufe.append(("frage_eigen", sql, werte, grenze))
        if sql in self.fehler:
            raise self.fehler[sql]
        return self.eigen.frage(sql, werte, grenze=grenze)

    def schreibe_eigen(self, sql: str, werte: dict[str, Any] | None = None) -> int:
        werte = dict(werte or {})
        self.aufrufe.append(("schreibe_eigen", sql, werte, None))
        if sql in self.fehler:
            raise self.fehler[sql]
        return self.eigen.schreibe(sql, werte)

    def gefragt(self, sql: str | None = None) -> list[tuple[str, str, dict[str, Any], int | None]]:
        return [a for a in self.aufrufe if a[0] == "frage" and (sql is None or a[1] == sql)]

    def geschrieben(self, sql: str | None = None) -> list[tuple[str, str, dict[str, Any], int | None]]:
        return [a for a in self.aufrufe
                if a[0] == "schreibe_eigen" and (sql is None or a[1] == sql)]
