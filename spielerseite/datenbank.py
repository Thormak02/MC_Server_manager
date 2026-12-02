"""Der Datenbankzugang der Spielerseite - lesend aufs Spielschema, schreibend nur aufs eigene.

ZWEI SCHEMATA, ZWEI WEGE
- ``frage`` liest aus dem SPIELSCHEMA (ab Werk ``freimarken``). Was nicht mit ``SELECT``
  beginnt oder ein ``;`` trägt, wird abgewiesen, BEVOR eine Verbindung entsteht. Dazu
  öffnet jede Verbindung dorthin eine schreibgeschützte Sitzung
  (``SET SESSION TRANSACTION READ ONLY``). Der eigentliche Riegel ist aber das
  Datenbankrecht: Der Benutzer der Seite hat dort nur ``SELECT``, je Tabelle einzeln.
  Der Text ist die zweite Linie, die Lesesitzung die dritte.
- ``frage_eigen`` und ``schreibe_eigen`` gehen ins EIGENE Schema (Sitzungen, eingelöste
  Codes). Vor dem ersten Gebrauch legt die Seite dort ihre Tabellen selbst an
  (``schema.migriere``).

DIE GRENZE IST PFLICHT
``grenze`` hat keine Vorgabe. Wer selbst ein ``LIMIT`` führt, reicht DIESELBE Zahl hier
herein; zwei Grenzen für dieselbe Sache laufen sonst auseinander, und eine gekappte Liste
gibt sich als vollständig aus (Notiz zwei-grenzen-fuer-dieselbe-sache).

ZEITEN
pymysql liefert ``DATETIME`` ohne Zone. Das Plugin schreibt UTC, also werden sie hier als
UTC gekennzeichnet. ``DATE``-Spalten bleiben Ortsdaten.

FEHLER
Jede Störung wird ein ``DatenFehler``: ``satz`` geht an den Besucher (ein deutscher Satz
ohne Innereien), ``genauer`` ins Protokoll (Art des Fehlers und Ziel, nie das Kennwort).
Eine Seite zeigt dann den Satz statt der Daten - kein 500er.

Keine ORM-Modelle, nur ``text()``-Abfragen über SQLAlchemy Core mit pymysql.
"""
from __future__ import annotations

import hashlib
import logging
import re
import threading
from typing import Any, Callable, Protocol
from urllib.parse import quote

from sqlalchemy import create_engine, event, text
from sqlalchemy.engine import Connection, Engine
from sqlalchemy.exc import IntegrityError

from spielerseite import schema
from spielerseite.einstellungen import Einstellungen
from spielerseite.uhr import Uhr, als_utc, systemuhr
from spielerseite.zugang import Zugang, ZugangFehlt, lies_properties, zugang_aus

log = logging.getLogger("spielerseite.datenbank")

# Dieselben Fristen, mit denen das Plugin dieselbe Datenbank anspricht (Datenbank.java:
# AUFBAUFRIST_MS 3000, ANTWORTFRIST_MS 5000). Ohne sie blockiert ein tot gestellter
# Rechner einen Arbeitsfaden von uvicorn.
AUFBAUFRIST = 3
ANTWORTFRIST = 5
# MariaDB schliesst untätige Verbindungen nach Stunden; erneuert wird weit davor.
ERNEUERN_NACH = 1800

SATZ_NICHT_ERREICHBAR = ("Die Spieldaten sind gerade nicht erreichbar – versuch es in "
                         "ein paar Minuten noch einmal.")
SATZ_NUR_LESEN = "Dieser Zugang liest nur – geschrieben wird im Spiel, nicht hier."
SATZ_GLEICHZEITIG = "Gerade kam zu viel gleichzeitig an – bitte versuch es noch einmal."

# SELECT am Anfang, danach Zwischenraum: "SELECTX", "/* */ DELETE" und "WITH ..." gehen
# nicht durch.
MUSTER_SELECT = re.compile(r"^SELECT\s", re.IGNORECASE)

# MariaDB-Fehlernummer für einen doppelten Schlüssel.
DOPPELTER_SCHLUESSEL = 1062
# MariaDB-Fehlernummer für einen Deadlock: InnoDB hat die verlierende Transaktion GANZ
# zurückgerollt.
DEADLOCK = 1213


class DatenFehler(Exception):
    """Eine Störung der Datenbank. ``satz`` für den Besucher, ``genauer`` fürs Protokoll."""

    def __init__(self, satz: str, genauer: str = "") -> None:
        super().__init__(satz)
        self.satz = satz
        self.genauer = genauer or satz


class Doppelt(DatenFehler):
    """Ein INSERT traf einen vorhandenen Primärschlüssel - etwa einen schon eingelösten Code."""


class Quelle(Protocol):
    """Was die Seiten von der Datenbank brauchen. Die Proben setzen eine Attrappe ein."""

    def frage(self, sql: str, werte: dict[str, Any] | None = None, *,
              grenze: int) -> list[dict[str, Any]]:
        ...

    def frage_eigen(self, sql: str, werte: dict[str, Any] | None = None, *,
                    grenze: int) -> list[dict[str, Any]]:
        ...

    def schreibe_eigen(self, sql: str, werte: dict[str, Any] | None = None) -> int:
        ...


def pruefe_lesend(sql: str) -> str:
    """Der Textriegel: genau EIN Satz, und er beginnt mit SELECT."""
    gesaeubert = (sql or "").strip()
    if not MUSTER_SELECT.match(gesaeubert) or ";" in gesaeubert:
        raise DatenFehler(SATZ_NUR_LESEN, "abgewiesen: kein einzelnes SELECT")
    return gesaeubert


def pruefe_grenze(grenze: int) -> int:
    """Eine Zeilengrenze ist eine ganze Zahl ab 1 - ein Programmfehler sonst."""
    if isinstance(grenze, bool) or not isinstance(grenze, int) or grenze < 1:
        raise ValueError("grenze muss eine ganze Zahl ab 1 sein")
    return grenze


def zugaenge_aus(einstellungen: Einstellungen) -> Callable[[], tuple[Zugang, Zugang]]:
    """``(Spielschema, eigenes Schema)`` aus der Zugangsdatei - bei JEDEM Gebrauch gelesen.

    So gilt ein neues Kennwort ohne Neustart. Fehlt die Datei, kommt ein DatenFehler, und
    die Seite zeigt ihren Satz.
    """
    def hole() -> tuple[Zugang, Zugang]:
        try:
            werte = lies_properties(einstellungen.zugang_datei)
            if einstellungen.probenbetrieb:
                eigen = zugang_aus(werte, "url.test")
                spiel = eigen.mit_schema(einstellungen.spielschema_probe)
                for zugang in (eigen, spiel):
                    if not zugang.schema.endswith("_test"):
                        raise ZugangFehlt("Im Probenbetrieb muss jedes Schema auf _test "
                                          "enden, " + zugang.schema + " tut es nicht.")
            else:
                eigen = zugang_aus(werte, "url")
                spiel = eigen.mit_schema(einstellungen.spielschema)
        except ZugangFehlt as fehler:
            raise DatenFehler(SATZ_NICHT_ERREICHBAR, "Zugangsdaten: " + str(fehler)) from fehler
        if eigen.schema == spiel.schema:
            # Sonst legte die Seite ihre Tabellen im Schema des Plugins an.
            raise DatenFehler(SATZ_NICHT_ERREICHBAR,
                              "Eigenes Schema und Spielschema heissen beide " + eigen.schema)
        return spiel, eigen

    return hole


def fehlernummer(fehler: BaseException) -> int | None:
    """Die MariaDB-Nummer hinter einer Treiberausnahme, sofern es eine gibt."""
    ursprung = getattr(fehler, "orig", fehler)
    argumente = getattr(ursprung, "args", ())
    if argumente and isinstance(argumente[0], int):
        return argumente[0]
    return None


def genauer_satz(fehler: BaseException, zugang: Zugang) -> str:
    """Was ins Protokoll geht: Art und Ziel, die erste Zeile der Meldung - ohne Kennwort.

    Die Meldung von SQLAlchemy hängt SQL und Parameter an; genommen wird darum nur die
    Meldung des Treibers. Steht das Kennwort trotzdem darin, wird es ersetzt.
    """
    art = type(getattr(fehler, "orig", None) or fehler).__name__
    roh = str(getattr(fehler, "orig", None) or fehler)
    kurz = roh.splitlines()[0] if roh else ""
    if zugang.passwort:
        kurz = kurz.replace(zugang.passwort, "***")
    return (art + " bei " + zugang.host + ":" + str(zugang.port) + "/" + zugang.schema
            + (": " + kurz if kurz else ""))


class _Ausfuehrer:
    """Eine offene Verbindung in der Gestalt, die ``schema.migriere`` braucht."""

    def __init__(self, verbindung: Connection) -> None:
        self._verbindung = verbindung

    def abfrage(self, sql: str, werte: dict[str, Any], grenze: int) -> list[dict[str, Any]]:
        ergebnis = self._verbindung.execute(text(sql), werte)
        spalten = list(ergebnis.keys())
        zeilen = ergebnis.fetchmany(grenze)
        self._verbindung.commit()
        return [dict(zip(spalten, zeile)) for zeile in zeilen]

    def ausfuehren(self, sql: str, werte: dict[str, Any]) -> int:
        anzahl = self._verbindung.execute(text(sql), werte).rowcount
        self._verbindung.commit()
        return anzahl


class Datenquelle:
    """Der echte Zugang. Engines entstehen beim ersten Gebrauch, nicht beim Laden."""

    def __init__(self, einstellungen: Einstellungen | None = None, *,
                 uhr: Uhr = systemuhr,
                 zugaenge: Callable[[], tuple[Zugang, Zugang]] | None = None) -> None:
        if zugaenge is None:
            if einstellungen is None:
                raise ValueError("Datenquelle braucht Einstellungen oder zugaenge")
            zugaenge = zugaenge_aus(einstellungen)
        self._zugaenge = zugaenge
        self._uhr = uhr
        self._engines: dict[tuple[Any, ...], tuple[str, Engine]] = {}
        self._schloss = threading.Lock()
        self._eingerichtet: tuple[str, int, str, str] | None = None
        self._einrichten = threading.Lock()

    # --- öffentlich ---------------------------------------------------------------

    def frage(self, sql: str, werte: dict[str, Any] | None = None, *,
              grenze: int) -> list[dict[str, Any]]:
        """Eine lesende Abfrage gegen das SPIELSCHEMA."""
        gesaeubert = pruefe_lesend(sql)
        pruefe_grenze(grenze)
        spiel, _ = self._zugaenge()
        return self._lies(spiel, gesaeubert, werte, grenze, nur_lesen=True)

    def frage_eigen(self, sql: str, werte: dict[str, Any] | None = None, *,
                    grenze: int) -> list[dict[str, Any]]:
        """Eine lesende Abfrage gegen das EIGENE Schema."""
        gesaeubert = pruefe_lesend(sql)
        pruefe_grenze(grenze)
        _, eigen = self._zugaenge()
        self._sorge_fuer_tabellen(eigen)
        return self._lies(eigen, gesaeubert, werte, grenze, nur_lesen=False)

    def schreibe_eigen(self, sql: str, werte: dict[str, Any] | None = None) -> int:
        """Ein schreibender Satz im EIGENEN Schema. Gibt die Zahl der Zeilen.

        EIN DEADLOCK (1213) WIRD EINMAL WIEDERHOLT: Der Satz ist eine eigene Transaktion,
        und InnoDB hat die verlierende ganz zurückgerollt - der zweite Versuch schreibt
        nichts doppelt, und der Anlegesatz einer Bestellung trägt seine Nummer. Scheitert
        auch er, kommt ``SATZ_GLEICHZEITIG`` statt "nicht erreichbar": Die Datenbank ist
        da, sie hatte nur zu viel zugleich.
        """
        _, eigen = self._zugaenge()
        self._sorge_fuer_tabellen(eigen)
        engine = self._engine(eigen, nur_lesen=False)
        for versuch in (1, 2):
            try:
                with engine.begin() as verbindung:
                    return verbindung.execute(text(sql), dict(werte or {})).rowcount
            except IntegrityError as fehler:
                if fehlernummer(fehler) == DOPPELTER_SCHLUESSEL:
                    raise Doppelt(SATZ_NICHT_ERREICHBAR, "doppelter Schluessel") from fehler
                raise DatenFehler(SATZ_NICHT_ERREICHBAR, genauer_satz(fehler, eigen)) from fehler
            except Exception as fehler:  # noqa: BLE001 - jede Störung wird ein Satz
                if fehlernummer(fehler) != DEADLOCK:
                    raise DatenFehler(SATZ_NICHT_ERREICHBAR,
                                      genauer_satz(fehler, eigen)) from fehler
                if versuch == 2:
                    raise DatenFehler(SATZ_GLEICHZEITIG, genauer_satz(fehler, eigen)) from fehler
                log.info("Deadlock beim Schreiben, ein zweiter Versuch: %s",
                         genauer_satz(fehler, eigen))
        raise AssertionError("nach dem zweiten Versuch kehrt die Schleife nie zurueck")

    def richte_ein(self) -> None:
        """Legt die eigenen Tabellen jetzt an - beim Start; scheitert es, später erneut."""
        _, eigen = self._zugaenge()
        self._sorge_fuer_tabellen(eigen)

    def verwirf(self) -> None:
        """Alle Verbindungen schliessen - beim Abbau und für die Proben."""
        with self._schloss:
            for _, engine in self._engines.values():
                engine.dispose()
            self._engines.clear()

    # --- innen --------------------------------------------------------------------

    def _lies(self, zugang: Zugang, sql: str, werte: dict[str, Any] | None, grenze: int,
              *, nur_lesen: bool) -> list[dict[str, Any]]:
        engine = self._engine(zugang, nur_lesen=nur_lesen)
        try:
            with engine.connect() as verbindung:
                ergebnis = verbindung.execute(text(sql), dict(werte or {}))
                spalten = list(ergebnis.keys())
                zeilen = ergebnis.fetchmany(grenze)
        except Exception as fehler:  # noqa: BLE001 - jede Störung wird ein Satz
            raise DatenFehler(SATZ_NICHT_ERREICHBAR, genauer_satz(fehler, zugang)) from fehler
        return [{name: als_utc(wert) for name, wert in zip(spalten, zeile)}
                for zeile in zeilen]

    def _sorge_fuer_tabellen(self, eigen: Zugang) -> None:
        if self._eingerichtet == eigen.schluessel:
            return
        with self._einrichten:
            if self._eingerichtet == eigen.schluessel:
                return
            engine = self._engine(eigen, nur_lesen=False)
            try:
                with engine.connect() as verbindung:
                    gelaufen = schema.migriere(_Ausfuehrer(verbindung), self._uhr())
            except schema.SchemaZuNeu as fehler:
                raise DatenFehler(SATZ_NICHT_ERREICHBAR, str(fehler)) from fehler
            except Exception as fehler:  # noqa: BLE001 - jede Störung wird ein Satz
                raise DatenFehler(SATZ_NICHT_ERREICHBAR,
                                  genauer_satz(fehler, eigen)) from fehler
            if gelaufen:
                log.info("Eigenes Schema %s: %d Schritt(e) ausgefuehrt", eigen.schema, gelaufen)
            self._eingerichtet = eigen.schluessel

    def _engine(self, zugang: Zugang, *, nur_lesen: bool) -> Engine:
        """Je Zugang (und Leseart) EINE Engine - mit dem Kennwort nur als Abdruck im Vergleich."""
        abdruck = hashlib.sha256(zugang.passwort.encode("utf-8")).hexdigest()
        schluessel = (*zugang.schluessel, nur_lesen)
        with self._schloss:
            vorhanden = self._engines.get(schluessel)
            if vorhanden is not None:
                alter_abdruck, engine = vorhanden
                if alter_abdruck == abdruck:
                    return engine
                engine.dispose()
            adresse = ("mysql+pymysql://" + quote(zugang.benutzer, safe="") + ":"
                       + quote(zugang.passwort, safe="") + "@" + zugang.host + ":"
                       + str(zugang.port) + "/" + zugang.schema + "?charset=utf8mb4")
            try:
                engine = create_engine(
                    adresse,
                    pool_pre_ping=True,
                    pool_recycle=ERNEUERN_NACH,
                    pool_size=2,
                    max_overflow=2,
                    connect_args={"connect_timeout": AUFBAUFRIST,
                                  "read_timeout": ANTWORTFRIST,
                                  "write_timeout": ANTWORTFRIST},
                )
            except ModuleNotFoundError as fehler:
                raise DatenFehler(SATZ_NICHT_ERREICHBAR,
                                  "Der Treiber pymysql fehlt (spielerseite/requirements.txt)."
                                  ) from fehler
            if nur_lesen:
                event.listen(engine, "connect", _lesesitzung)
            self._engines[schluessel] = (abdruck, engine)
            return engine


def _lesesitzung(dbapi_verbindung: Any, _eintrag: Any) -> None:
    """Jede neue Verbindung ins Spielschema wird schreibgeschützt (dritte Linie)."""
    zeiger = dbapi_verbindung.cursor()
    try:
        zeiger.execute("SET SESSION TRANSACTION READ ONLY")
    finally:
        zeiger.close()
