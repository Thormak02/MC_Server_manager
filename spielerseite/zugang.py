"""Die Zugangsdaten der Spielerseite - aus ``data/spielerseite/zugang.properties``.

DIE DATEI (legen die Betriebsskripte an, liegt nie im Repo)::

    url=jdbc:mariadb://127.0.0.1:3306/spielerseite
    url.test=jdbc:mariadb://127.0.0.1:3306/spielerseite_test
    benutzer=spielerseite
    passwort=...

``url`` nennt Rechner, Port und das EIGENE Schema (Sitzungen, eingelöste Codes).
Das Spielschema, aus dem nur gelesen wird, liegt auf demselben Rechner und wird mit
demselben Benutzer angesprochen; sein Name steht in den Einstellungen
(``FMS_SPIELSCHEMA``). Der Datenbankbenutzer ``spielerseite`` hat dort nur ``SELECT``,
und zwar je Tabelle einzeln - das ist der eigentliche Riegel (Plan 12b.6).

Gelesen wird mit Javas Trennregel (der Schlüssel endet am ersten ``=``, ``:`` oder
Zwischenraum), der Wert bleibt roh. So liest auch der Manager seine Zugangsdatei; die
Betriebsskripte fluchten nicht.

Das Kennwort steht nur im Speicher: Es erscheint in keinem ``repr``, keiner
Protokollzeile und keinem Fehlersatz.
"""
from __future__ import annotations

import re
from dataclasses import dataclass, replace
from pathlib import Path

ZWISCHENRAUM = " " + chr(9) + chr(12)
SCHLUESSEL_ENDET_AN = "=:" + ZWISCHENRAUM

MUSTER_URL = re.compile(
    r"^jdbc:(?:mariadb|mysql)://(?P<host>[^:/?]+)(?::(?P<port>\d+))?/(?P<schema>[^?]+)")


class ZugangFehlt(Exception):
    """Die Datei oder ein Schlüssel fehlt. Der Text nennt keine Geheimnisse."""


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
        """Woran eine Engine hängt - OHNE das Kennwort."""
        return self.host, self.port, self.schema, self.benutzer

    def mit_schema(self, schema: str) -> "Zugang":
        return replace(self, schema=schema)


def zerlege_zeile(zeile: str) -> tuple[str, str] | None:
    """``(Schlüssel, roher Wert)`` einer Zeile nach Javas Regel - None für Kommentar/leer."""
    text = (zeile or "").lstrip()
    if not text or text[0] in "#!":
        return None
    i = 0
    while i < len(text):
        if text[i] == chr(92):
            i += 2
            continue
        if text[i] in SCHLUESSEL_ENDET_AN:
            break
        i += 1
    schluessel = text[:i]
    if i >= len(text):
        return schluessel, ""
    rest = text[i:]
    j = 0
    while j < len(rest) and rest[j] in ZWISCHENRAUM:
        j += 1
    if j < len(rest) and rest[j] in "=:":
        j += 1
        while j < len(rest) and rest[j] in ZWISCHENRAUM:
            j += 1
    return schluessel, rest[j:]


# Das Geheimnis, mit dem die Seite eingeloeste Codes ablegt (HMAC-SHA256, verknuepfung.py)
# [M44]. Hexadezimal, mindestens 32 Byte, optional. Fehlt es, wird es aus dem Kennwort
# derselben Datei ABGELEITET (eigene Kennzeichnung, also nie das Kennwort selbst): So gilt
# HMAC ab dem ersten Start, ohne dass jemand die Datei anfasst. Ein neues Kennwort aendert
# die Ablage - das trifft nur Codes, die noch in ihrer Frist von Minuten liegen.
SCHLUESSEL_CODE_GEHEIMNIS = "code.geheimnis"
_KENNZEICHEN_ABLEITUNG = b"freimarken-spielerseite/eingeloeste-codes/v1"


def code_geheimnis(werte: dict[str, str]) -> bytes | None:
    """Das Geheimnis aus den Werten der Zugangsdatei: ``code.geheimnis`` (64 und mehr
    Hexziffern), sonst aus ``passwort`` abgeleitet, sonst None. Kein Wert erscheint in
    einem Fehlersatz."""
    import hashlib
    import hmac

    roh = (werte.get(SCHLUESSEL_CODE_GEHEIMNIS) or "").strip()
    if len(roh) >= 64 and len(roh) % 2 == 0:
        try:
            return bytes.fromhex(roh)
        except ValueError:
            pass
    kennwort = werte.get("passwort") or ""
    if not kennwort:
        return None
    return hmac.new(kennwort.encode("utf-8"), _KENNZEICHEN_ABLEITUNG, hashlib.sha256).digest()


def lies_properties(pfad: Path) -> dict[str, str]:
    """Alle Schlüssel einer Properties-Datei. Fehlt sie, kommt ZugangFehlt."""
    try:
        inhalt = Path(pfad).read_text(encoding="utf-8", errors="replace")
    except FileNotFoundError as fehler:
        raise ZugangFehlt("Die Datei " + Path(pfad).name + " fehlt.") from fehler
    except OSError as fehler:
        raise ZugangFehlt("Die Datei " + Path(pfad).name + " ist nicht lesbar.") from fehler
    werte: dict[str, str] = {}
    for zeile in inhalt.replace(chr(13), "").split(chr(10)):
        zerlegt = zerlege_zeile(zeile)
        if zerlegt is not None:
            # Roh, wie Java: Auch Zwischenraum am Ende gehört zum Wert.
            werte[zerlegt[0]] = zerlegt[1]
    return werte


def zugang_aus(werte: dict[str, str], url_schluessel: str) -> Zugang:
    """Ein Zugang aus der Adresse unter ``url_schluessel`` und ``benutzer``/``passwort``."""
    url = (werte.get(url_schluessel) or "").strip()
    if not url:
        raise ZugangFehlt("In der Zugangsdatei fehlt " + url_schluessel + ".")
    treffer = MUSTER_URL.match(url)
    if treffer is None:
        raise ZugangFehlt(url_schluessel + " ist keine Adresse der Form "
                          "jdbc:mariadb://rechner:3306/schema.")
    benutzer = (werte.get("benutzer") or "").strip()
    if not benutzer:
        raise ZugangFehlt("In der Zugangsdatei fehlt benutzer.")
    return Zugang(host=treffer.group("host"),
                  port=int(treffer.group("port") or 3306),
                  schema=treffer.group("schema"),
                  benutzer=benutzer,
                  passwort=werte.get("passwort") or "")
