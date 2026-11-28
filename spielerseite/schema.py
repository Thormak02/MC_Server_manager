"""Die eigenen Tabellen der Spielerseite - mit eigener Schrittliste, im EIGENEN Schema.

Sie stehen NICHT in ``Datenbank.SCHRITTE`` des Plugins (Plan 12b.6): Sonst legte das
Plugin sie an und versionierte sie, und der Datenbankbenutzer der Seite liesse sich nicht
mehr sauber per Schema abgrenzen. Das Muster ist aber dasselbe wie dort:

- Eine Stand-Tabelle ``schema_stand`` führt den höchsten erledigten Schritt.
- Beim Start läuft jeder Schritt ab Stand + 1, danach je Schritt eine Zeile in den Stand.
- Steht das Schema HÖHER als diese Fassung der Seite, wird nichts angefasst.
- Um Schritt und Standzeile liegt keine Transaktion (MariaDB schreibt DDL ohnehin sofort
  fest). Darum muss jeder Schritt einen zweiten Lauf überstehen: ``IF NOT EXISTS``.
- Ein alter Schritt wird nie geändert; eine Änderung ist ein neuer Schritt hinten.

Keine ORM-Modelle, kein ``create_all`` - nur diese Sätze.
"""
from __future__ import annotations

from datetime import datetime
from typing import Any, Protocol

from spielerseite.uhr import fuer_datenbank

STAND_ANLEGEN = """
CREATE TABLE IF NOT EXISTS schema_stand (
  schritt  INT         NOT NULL,
  erledigt DATETIME(3) NOT NULL,
  PRIMARY KEY (schritt)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
""".strip()

STAND_LESEN = "SELECT COALESCE(MAX(schritt), 0) AS stand FROM schema_stand"

STAND_SCHREIBEN = "INSERT INTO schema_stand (schritt, erledigt) VALUES (:schritt, :erledigt)"

SCHRITTE: tuple[str, ...] = (
    # Schritt 1: Sitzungen. Im Cookie steht ein zufälliges Token, hier NUR sein SHA-256.
    # Wer diese Tabelle liest (der Manager liest mit, Sicherungen liegen auf der NAS),
    # kann sich damit nicht anmelden.
    """
    CREATE TABLE IF NOT EXISTS sitzungen (
      token_hash  CHAR(64)    NOT NULL,
      spieler     CHAR(36)    NOT NULL,
      angelegt_am DATETIME(3) NOT NULL,
      zuletzt_am  DATETIME(3) NOT NULL,
      PRIMARY KEY (token_hash),
      KEY ix_sitzung_spieler (spieler)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
    """.strip(),
    # Schritt 2: eingelöste Codes. Der Primärschlüssel auf dem Hash macht einen Code
    # einmalig, ohne dass die Seite in eine Tabelle des Plugins schreibt.
    """
    CREATE TABLE IF NOT EXISTS eingeloeste_codes (
      code_hash     CHAR(64)    NOT NULL,
      spieler       CHAR(36)    NOT NULL,
      eingeloest_am DATETIME(3) NOT NULL,
      PRIMARY KEY (code_hash)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
    """.strip(),
)


class SchemaZuNeu(Exception):
    """Das eigene Schema steht höher, als diese Fassung der Seite kennt."""


class Ausfuehrer(Protocol):
    """Was ``migriere`` von einer Verbindung braucht - in den Proben eine Attrappe."""

    def abfrage(self, sql: str, werte: dict[str, Any], grenze: int) -> list[dict[str, Any]]:
        ...

    def ausfuehren(self, sql: str, werte: dict[str, Any]) -> int:
        ...


def hoechste_fassung() -> int:
    return len(SCHRITTE)


def migriere(ziel: Ausfuehrer, jetzt: datetime) -> int:
    """Bringt das eigene Schema auf den Stand dieser Fassung. Gibt die Zahl der Schritte."""
    ziel.ausfuehren(STAND_ANLEGEN, {})
    zeilen = ziel.abfrage(STAND_LESEN, {}, 1)
    stand = int(zeilen[0]["stand"]) if zeilen else 0
    if stand > hoechste_fassung():
        raise SchemaZuNeu(
            "Das eigene Schema steht auf Schritt " + str(stand) + ", diese Fassung der "
            "Spielerseite kennt nur " + str(hoechste_fassung()) + ".")
    erledigt = fuer_datenbank(jetzt)
    gelaufen = 0
    for nummer in range(stand + 1, hoechste_fassung() + 1):
        ziel.ausfuehren(SCHRITTE[nummer - 1], {})
        ziel.ausfuehren(STAND_SCHREIBEN, {"schritt": nummer, "erledigt": erledigt})
        gelaufen += 1
    return gelaufen
