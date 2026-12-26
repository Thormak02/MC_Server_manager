"""Der Zugang des Managers zum Schema der Spielerseite - lesen UND schreiben, aber eng.

WARUM EIN ZWEITER DIENST NEBEN freimarken_db_service
Jener liest nur, und sein SELECT-Riegel ist tragend (Plan 12a.2 Regel 2: das Plugin
schreibt seine Spieldaten selbst). Hier ist es anders: Sortiment, Preise,
Shop-Einstellungen, Bestellstand und Mitgliederspiegel SCHREIBT der Manager (Vertrag
Shop 12b.7, "ein Schreiber je Tabelle"). Den Riegel dort aufzuweichen hiesse, dem
Plugin-Zugang einen Schreibweg zu geben - darum ein eigener Dienst mit eigenem Konto.

ZWEI RIEGEL, UND DER ZWEITE IST DER ECHTE
* Hier im Programm: eine WEISSE LISTE der Tabellen und nur SELECT, INSERT, UPDATE und
  DELETE. Kein DDL - die Tabellen legt spielerseite/schema.py an, und eine Tabelle, die
  der Manager anlegte, kennte die Seite nicht.
* In der Datenbank: das Konto ``spielerseite_manager`` hat genau diese Rechte und keine
  weiteren (spielerseite/skripte). Die Liste hier macht einen Programmfehler frueh und
  deutsch sichtbar; verhindern tut ihn das Konto.

BAUART WIE freimarken_db_service, mit denselben vier Zusagen: Zugang ohne Kennwort im
``repr``, eine Engine je Zugang hinter einem Schloss, dieselben Fristen samt
``pool_pre_ping`` und Erneuern, und ein Fehlersatz, der das Kennwort nie nennt.

DIE ZUGANGSDATEI liegt in ``data/spielerseite/manager_zugang.properties`` (gitignored,
geschrieben vom Einrichtungsskript) mit den Schluesseln url, url.test (dazu url.test.netz
fuer Proben von einem anderen Rechner), benutzer und passwort. Gelesen wird sie mit Javas
Regeln ueber ``properties_service.zerlege_zeile``, denn dieselbe Form schreibt das Skript
auch fuer die Seite.

ZUSTANDSWECHSEL laufen als ``UPDATE ... WHERE nummer = :nummer AND zustand = :alt`` mit
Zeilenzahl 1. Das ist dieselbe Form auf MariaDB und auf der SQLite-Attrappe der Proben;
ein ``ON DUPLICATE KEY`` oder ``FOR UPDATE`` kennte die Attrappe nicht.
"""
from __future__ import annotations

import re
import threading
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

from sqlalchemy import create_engine, text
from sqlalchemy.engine import Engine

# Dieselben Fristen wie freimarken_db_service und das Plugin (Datenbank.java).
AUFBAUFRIST = 3
ANTWORTFRIST = 5
ERNEUERN_NACH = 1800

# Welche Tabellen dieser Zugang ueberhaupt nennen darf - und welche davon schreiben.
# bestellungen, vertragserklaerungen und entbannungsantraege schreibt die SEITE; der
# Manager liest sie nur (die Antwort auf einen Entbannungsantrag: entbannungsstand).
# Spieler-Auskunft (Entwurf 10.1): ki_fragen schreibt die SEITE, der Manager liest;
# ki_antworten und ki_einstellungen schreibt der Manager.
# Konten: webkonten (Mailadresse, Spieler) und mail_auftraege schreibt die SEITE; mail_stand
# schreibt der Manager (seitenmail_service). Kennwoerter, Sitzungen, Geraete und Codes der
# Konten stehen NICHT hier: Der Manager hat darauf kein Leserecht.
# PayPal Checkout: zahlwuensche schreibt die SEITE; zahlungen und zahlweg schreibt der Manager
# (zahlung_takt_service).
TABELLEN_LESEN = frozenset({"shop_einstellungen", "shop_sortiment", "bestellungen",
                            "bestellstand", "mitglieder_spiegel", "vertragserklaerungen",
                            "impressum", "entbannungsantraege", "entbannungsstand",
                            "ki_fragen", "ki_antworten", "ki_einstellungen",
                            "webkonten", "mail_auftraege", "mail_stand",
                            "bestell_angaben", "zahlwuensche", "zahlungen", "zahlweg"})
TABELLEN_SCHREIBEN = frozenset({"shop_einstellungen", "shop_sortiment", "bestellstand",
                                "mitglieder_spiegel", "impressum", "entbannungsstand",
                                "ki_antworten", "ki_einstellungen", "mail_stand",
                                "zahlungen", "zahlweg"})

_TABELLE = re.compile(r"\b(?:from|join|into|update)\s+`?([a-z_][a-z0-9_]*)`?")
_ZIEL = re.compile(r"^(?:insert\s+into|update|delete\s+from)\s+`?([a-z_][a-z0-9_]*)`?")

MUSTER_URL = re.compile(
    r"^jdbc:(?:mariadb|mysql)://(?P<host>[^:/?]+)(?::(?P<port>\d+))?/(?P<schema>[^?]+)")

# Die Zustaende des Bestellstands (Vertrag Abschnitt 3). Fehlt die Zeile, ist die
# Bestellung "neu" - einen Zustand dieses Namens gibt es darum nicht.
ZUSTAENDE = ("eingegangen", "bezahlt", "freigeschaltet", "storniert")


class SpielerseiteDbFehler(Exception):
    """Der Text geht an den Nutzer - deutsch, ohne Innereien und ohne Geheimnis."""


@dataclass(frozen=True)
class Zugang:
    """Was gebraucht wird, um sich zu verbinden. Das Kennwort steht hier nur im Speicher."""

    host: str
    port: int
    schema: str
    benutzer: str
    passwort: str

    def __repr__(self) -> str:
        return f"Zugang({self.benutzer}@{self.host}:{self.port}/{self.schema})"

    def __str__(self) -> str:
        return self.__repr__()

    @property
    def schluessel(self) -> tuple[str, int, str, str]:
        """Woran die Engine haengt - OHNE das Kennwort."""
        return self.host, self.port, self.schema, self.benutzer


def pfad_zugang() -> Path:
    """Wo die Zugangsdatei liegt - unter data/, also nie im Repo."""
    from app.core.config import get_settings

    return get_settings().data_dir / "spielerseite" / "manager_zugang.properties"


def _zugangswerte() -> dict[str, str]:
    """Alle Zeilen der Zugangsdatei als Karte - mit Javas Regeln gelesen."""
    from app.services import properties_service

    pfad = pfad_zugang()
    if not pfad.is_file():
        return {}
    try:
        inhalt = pfad.read_text(encoding="utf-8", errors="replace")
    except OSError:
        return {}
    werte: dict[str, str] = {}
    for zeile in inhalt.split(chr(10)):
        zerlegt = properties_service.zerlege_zeile(zeile.strip())
        if zerlegt is None:
            continue
        name, wert = zerlegt
        if name:
            werte[name] = wert.strip()
    return werte


def lies_zugang(*, test: bool = False) -> Zugang:
    """Der Zugang aus der Datei - ``url`` fuer den Betrieb, ``url.test`` fuer Proben.

    ZWEI SCHLUESSEL und kein freier Name: Wer ``url.test`` will, sagt ``test=True`` und
    bekommt ein Schema, das auf ``_test`` endet, oder eine Absage. Derselbe Riegel wie
    beim Einspielen der Sicherung - ein Tippfehler soll nie den Betrieb treffen.
    """
    return _zugang_unter(_zugangswerte_oder_absage(), "url.test" if test else "url",
                         test=test)


# Die Schluessel des Probenzugangs, in der Reihenfolge des Versuchs: url.test zeigt auf
# 127.0.0.1 und gilt nur auf dem Datenbankrechner; url.test.netz schreibt das
# Einrichtungsskript fuer Proben von einem anderen Rechner im LAN (wie Gradle und
# spielerseite/tests/test_echtes_probenschema.py).
SCHLUESSEL_TEST = ("url.test", "url.test.netz")


def lies_testzugaenge() -> list[Zugang]:
    """Jeder Probenzugang aus der Datei - die Proben nehmen den ersten, der antwortet.

    JEDER muss den Riegel bestehen: Ein ``url.test.netz`` auf ein Schema ohne ``_test``
    ist eine Absage fuer alle, nicht ein uebersprungener Kandidat. Fehlt ein Schluessel,
    faellt er weg; fehlen beide, kommt die Absage von ``url.test``.
    """
    werte = _zugangswerte_oder_absage()
    vorhanden = [s for s in SCHLUESSEL_TEST if werte.get(s, "")] or [SCHLUESSEL_TEST[0]]
    return [_zugang_unter(werte, schluessel, test=True) for schluessel in vorhanden]


def _zugangswerte_oder_absage() -> dict[str, str]:
    werte = _zugangswerte()
    if not werte:
        raise SpielerseiteDbFehler(
            "Der Manager hat keinen Zugang zur Spielerseite: Die Datei "
            "data/spielerseite/manager_zugang.properties fehlt. Sie entsteht beim "
            "Einrichten der Spielerseite (spielerseite/skripte).")
    return werte


def _zugang_unter(werte: dict[str, str], schluessel: str, *, test: bool) -> Zugang:
    url = werte.get(schluessel, "")
    treffer = MUSTER_URL.match(url)
    if treffer is None:
        raise SpielerseiteDbFehler(
            "In manager_zugang.properties steht unter " + schluessel
            + " keine Adresse der Form jdbc:mariadb://rechner:3306/schema.")
    benutzer = werte.get("benutzer", "")
    if not benutzer:
        raise SpielerseiteDbFehler(
            "In manager_zugang.properties fehlt der Benutzer.")
    schema = treffer.group("schema")
    if test and not schema.endswith("_test"):
        raise SpielerseiteDbFehler(
            "Das Schema aus " + schluessel + " heisst \"" + schema + "\" und endet nicht auf "
            "_test - abgesagt. Proben laufen nur gegen ein Testschema.")
    return Zugang(host=treffer.group("host"), port=int(treffer.group("port") or 3306),
                  schema=schema, benutzer=benutzer, passwort=werte.get("passwort", ""))


_ENGINES: dict[tuple[str, int, str, str], tuple[str, Engine]] = {}
_SCHLOSS = threading.Lock()


def _engine(zugang: Zugang) -> Engine:
    """Die Verbindung zu diesem Zugang - einmal gebaut und dann gehalten."""
    import hashlib

    abdruck = hashlib.sha256(zugang.passwort.encode("utf-8")).hexdigest()
    with _SCHLOSS:
        vorhanden = _ENGINES.get(zugang.schluessel)
        if vorhanden is not None:
            alter_abdruck, engine = vorhanden
            if alter_abdruck == abdruck:
                return engine
            engine.dispose()

        from urllib.parse import quote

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
                future=True,
            )
        except ModuleNotFoundError as fehler:
            raise SpielerseiteDbFehler(
                "Der Treiber pymysql fehlt. Er steht in requirements.txt.") from fehler
        _ENGINES[zugang.schluessel] = (abdruck, engine)
        return engine


def _engine_holen() -> tuple[Engine, Zugang | None]:
    """Die Engine des Betriebszugangs. Die Proben setzen hier ihre Attrappe ein."""
    zugang = lies_zugang()
    return _engine(zugang), zugang


def verwirf_alles() -> None:
    """Alle Verbindungen schliessen - fuer den Abbau und fuer die Proben."""
    with _SCHLOSS:
        for _, engine in _ENGINES.values():
            engine.dispose()
        _ENGINES.clear()


def pruefe_satz(sql: str, *, schreiben: bool) -> str:
    """Den Satz gegen die weisse Liste halten. Gibt ihn gesaeubert zurueck oder wirft.

    Gefragt wird zuerst das ERSTE Wort: SELECT beim Lesen, INSERT/UPDATE/DELETE beim
    Schreiben - damit ist jedes DDL draussen, denn CREATE, ALTER, DROP und Co. stehen
    nur am Anfang eines Satzes. Ein Semikolon gibt es nicht: Ein zweiter Satz haengte
    sich sonst an einen geprueften an, und dort stuende das DDL. Danach jede Tabelle
    hinter FROM, JOIN, INTO und UPDATE gegen die Liste, und beim Schreiben das ZIEL
    gegen die kuerzere Liste der Tabellen, die der Manager schreibt.

    Keine eigene Wortsuche nach DDL daneben: Sie fiele mit den beiden Riegeln oben
    zusammen, und ein Riegel, den ein anderer immer verdeckt, ist nicht pruefbar.
    """
    gesaeubert = (sql or "").strip()
    klein = " ".join(gesaeubert.lower().split())
    if ";" in klein:
        raise SpielerseiteDbFehler("Ein Satz je Aufruf - ein Semikolon gibt es hier nicht.")
    erstes = klein.split(" ", 1)[0] if klein else ""
    if schreiben:
        if erstes not in ("insert", "update", "delete"):
            raise SpielerseiteDbFehler(
                "Schreiben heisst hier INSERT, UPDATE oder DELETE.")
        ziel = _ZIEL.match(klein)
        if ziel is None or ziel.group(1) not in TABELLEN_SCHREIBEN:
            raise SpielerseiteDbFehler(
                "In diese Tabelle schreibt der Manager nicht: "
                + (ziel.group(1) if ziel else "(unbekannt)") + ".")
    elif erstes != "select":
        raise SpielerseiteDbFehler("Lesen heisst hier SELECT.")
    genannt = _TABELLE.findall(klein)
    if not genannt:
        raise SpielerseiteDbFehler("Dieser Satz nennt keine Tabelle.")
    for tabelle in genannt:
        if tabelle not in TABELLEN_LESEN:
            raise SpielerseiteDbFehler(
                "Die Tabelle " + tabelle + " gehört nicht zu dem, was der Manager in "
                "der Spielerseite sehen darf.")
    return gesaeubert


def lies(sql: str, werte: dict[str, Any] | None = None, *,
         grenze: int = 500) -> list[dict[str, Any]]:
    """Eine lesende Abfrage. Zeitpunkte kommen als UTC gekennzeichnet zurueck."""
    gesaeubert = pruefe_satz(sql, schreiben=False)
    engine, zugang = _engine_holen()
    try:
        with engine.connect() as verbindung:
            ergebnis = verbindung.execute(text(gesaeubert), werte or {})
            spalten = list(ergebnis.keys())
            zeilen = ergebnis.fetchmany(grenze)
    except SpielerseiteDbFehler:
        raise
    except Exception as fehler:  # noqa: BLE001 - jede Stoerung wird ein deutscher Satz
        raise SpielerseiteDbFehler(_satz_zum_fehler(fehler, zugang)) from fehler
    return [{name: _als_utc(wert) for name, wert in zip(spalten, zeile)}
            for zeile in zeilen]


def schreibe(sql: str, werte: dict[str, Any] | None = None) -> int:
    """Ein schreibender Satz in eigener Transaktion. Gibt die Zeilenzahl zurueck."""
    return schreibe_alle([(sql, werte or {})])[0]


def schreibe_alle(saetze: list[tuple[str, dict[str, Any]]]) -> list[int]:
    """Mehrere schreibende Saetze in EINER Transaktion - alle oder keiner.

    Geprueft wird JEDER Satz, bevor der erste die Verbindung erreicht: Eine Liste, deren
    dritter Satz verboten ist, soll nicht zwei geschrieben haben.
    """
    gepruefte = [(pruefe_satz(sql, schreiben=True), werte) for sql, werte in saetze]
    if not gepruefte:
        return []
    engine, zugang = _engine_holen()
    zahlen: list[int] = []
    try:
        with engine.begin() as verbindung:
            for sql, werte in gepruefte:
                zahlen.append(int(verbindung.execute(text(sql), werte or {}).rowcount))
    except SpielerseiteDbFehler:
        raise
    except Exception as fehler:  # noqa: BLE001
        raise SpielerseiteDbFehler(_satz_zum_fehler(fehler, zugang)) from fehler
    return zahlen


def wechsle_zustand(nummer: str, alt: str, neu: str, *,
                    jetzt: datetime | None = None,
                    stempel: datetime | None = None) -> bool:
    """Den Bestellstand von ``alt`` auf ``neu`` setzen - nur wenn er noch ``alt`` ist.

    Die Zeilenzahl ist die Antwort: 1 heisst gewechselt, 0 heisst "stand schon anders"
    (ein zweiter Takt, ein Neustart dazwischen). Keine Ausnahme fuer 0 - der Aufrufer
    entscheidet, ob das ein Fehler ist.

    ``stempel`` ist der Zeitpunkt fuer bezahlt_am bzw. freigeschaltet_am - der vom Beleg
    des Managers, nicht der des Nachziehens. Ohne ihn gilt ``jetzt``; ``geaendert_am`` ist
    immer ``jetzt``.
    """
    if alt not in ZUSTAENDE or neu not in ZUSTAENDE:
        raise SpielerseiteDbFehler("Einen solchen Bestellstand gibt es nicht.")
    zeit = fuer_datenbank(jetzt)
    zusatz = ""
    if neu == "bezahlt":
        zusatz = ", bezahlt_am = :stempel"
    elif neu == "freigeschaltet":
        zusatz = ", freigeschaltet_am = :stempel"
    zahl = schreibe(
        "UPDATE bestellstand SET zustand = :neu, geaendert_am = :jetzt" + zusatz
        + " WHERE nummer = :nummer AND zustand = :alt",
        {"neu": neu, "alt": alt, "nummer": nummer, "jetzt": zeit,
         "stempel": zeit if stempel is None else fuer_datenbank(stempel)})
    return zahl == 1


def fuer_datenbank(wann: datetime | None = None) -> datetime:
    """Ein Zeitpunkt in naivem UTC - so stehen Zeiten in diesem Schema."""
    zeit = wann or datetime.now(timezone.utc)
    if zeit.tzinfo is not None:
        zeit = zeit.astimezone(timezone.utc).replace(tzinfo=None)
    return zeit


def _als_utc(wert: Any) -> Any:
    """Einen nicht gekennzeichneten Zeitpunkt als UTC kennzeichnen."""
    if isinstance(wert, datetime) and wert.tzinfo is None:
        return wert.replace(tzinfo=timezone.utc)
    return wert


def als_zeit(wert: Any) -> datetime | None:
    """Ein Zeitpunkt aus einer Zeile - auch aus der Textform der SQLite-Attrappe."""
    if wert is None or wert == "":
        return None
    if isinstance(wert, datetime):
        return wert if wert.tzinfo is not None else wert.replace(tzinfo=timezone.utc)
    try:
        zeit = datetime.fromisoformat(str(wert).strip())
    except ValueError:
        return None
    return zeit if zeit.tzinfo is not None else zeit.replace(tzinfo=timezone.utc)


def _satz_zum_fehler(fehler: Exception, zugang: Zugang | None) -> str:
    """Aus einer Treiberausnahme ein deutscher Satz - ohne das Kennwort.

    Die Meldung des Treibers wird nicht durchgereicht, nur ihre Art benannt: In einer
    Adresse kann ein Kennwort stecken.
    """
    art = type(fehler).__name__
    kurz = str(fehler).partition(chr(10))[0]
    ziel = ("der Spielerseite" if zugang is None
            else zugang.host + ":" + str(zugang.port) + "/" + zugang.schema)
    if "Access denied" in kurz or "1045" in kurz:
        return ("Die Datenbank " + ziel + " weist den Zugang des Managers ab. "
                "Benutzer oder Kennwort in manager_zugang.properties stimmen nicht.")
    if "command denied" in kurz or "1142" in kurz:
        return ("Das Konto des Managers darf diesen Satz in " + ziel + " nicht ausführen "
                "- die Rechte richtet spielerseite/skripte ein.")
    if "Unknown database" in kurz or "1049" in kurz:
        return "Das Schema " + ziel + " gibt es nicht."
    if "doesn't exist" in kurz or "1146" in kurz or "no such table" in kurz:
        return ("In " + ziel + " fehlt eine Shop-Tabelle. Sie legt die Spielerseite bei "
                "ihrem Start an (spielerseite/schema.py).")
    # 1213 Deadlock, 1205 Wartefrist einer Sperre: Die Datenbank hat den Satz wegen einer
    # gleichzeitigen Aenderung zurueckgenommen. Jeder Schreibweg laeuft in EINER
    # Transaktion - geschrieben ist davon nichts, und noch einmal ausloesen ist sicher.
    # VOR der Frage nach "timeout": "Lock wait timeout" ist keine stumme Datenbank.
    if _fehlernummer(fehler) in (1205, 1213) or "Deadlock" in kurz or "Lock wait" in kurz:
        return ("Die Datenbank " + ziel + " hat den Satz wegen einer gleichzeitigen "
                "Änderung zurückgerollt - geschrieben ist nichts, und ein neuer Versuch "
                "ist sicher.")
    if "timed out" in kurz.lower() or "timeout" in art.lower():
        return ("Die Datenbank " + ziel + " antwortet nicht innerhalb von "
                + str(ANTWORTFRIST) + " Sekunden.")
    return "Die Datenbank " + ziel + " ist nicht erreichbar (" + art + ")."


def _fehlernummer(fehler: Exception) -> int | None:
    """Die MariaDB-Nummer hinter einer Treiberausnahme (SQLAlchemy reicht sie als
    ``orig`` mit ``args[0]``) - oder None."""
    argumente = getattr(getattr(fehler, "orig", fehler), "args", ())
    if argumente and isinstance(argumente[0], int):
        return argumente[0]
    return None


def pruefe_verbindung() -> tuple[bool, str]:
    """Die billigste Abfrage auf eine Tabelle der Liste - fuer die Shop-Seite."""
    try:
        lies("SELECT schluessel FROM shop_einstellungen", grenze=1)
    except SpielerseiteDbFehler as fehler:
        return False, str(fehler)
    return True, "Verbunden mit der Datenbank der Spielerseite."
