"""Die Schrittliste der eigenen Tabellen."""
from __future__ import annotations

import pytest

from spielerseite import schema
from spielerseite.tests.hilfen import START, naiv


class Ziel:
    """Eine Verbindung als Attrappe: schreibt jeden Satz VOR der Antwort mit."""

    def __init__(self, stand: int) -> None:
        self.stand = stand
        self.saetze: list[tuple[str, dict]] = []

    def abfrage(self, sql, werte, grenze):
        self.saetze.append((sql, dict(werte)))
        assert sql == schema.STAND_LESEN
        return [{"stand": self.stand}]

    def ausfuehren(self, sql, werte):
        self.saetze.append((sql, dict(werte)))
        return 0


def test_leeres_schema_bekommt_alle_schritte_in_der_reihenfolge():
    ziel = Ziel(stand=0)
    assert schema.migriere(ziel, START) == 2
    assert ziel.saetze == [
        (schema.STAND_ANLEGEN, {}),
        (schema.STAND_LESEN, {}),
        (schema.SCHRITTE[0], {}),
        (schema.STAND_SCHREIBEN, {"schritt": 1, "erledigt": naiv(START)}),
        (schema.SCHRITTE[1], {}),
        (schema.STAND_SCHREIBEN, {"schritt": 2, "erledigt": naiv(START)}),
    ]


def test_ab_stand_eins_nur_der_zweite_schritt():
    ziel = Ziel(stand=1)
    assert schema.migriere(ziel, START) == 1
    assert [s for s, _ in ziel.saetze] == [schema.STAND_ANLEGEN, schema.STAND_LESEN,
                                           schema.SCHRITTE[1], schema.STAND_SCHREIBEN]


def test_aktuelles_schema_bleibt_unberuehrt():
    ziel = Ziel(stand=schema.hoechste_fassung())
    assert schema.migriere(ziel, START) == 0
    assert [s for s, _ in ziel.saetze] == [schema.STAND_ANLEGEN, schema.STAND_LESEN]


def test_neueres_schema_wird_nicht_angefasst():
    ziel = Ziel(stand=schema.hoechste_fassung() + 1)
    with pytest.raises(schema.SchemaZuNeu):
        schema.migriere(ziel, START)
    assert [s for s, _ in ziel.saetze] == [schema.STAND_ANLEGEN, schema.STAND_LESEN]


def test_jeder_schritt_uebersteht_einen_zweiten_lauf():
    for satz in (schema.STAND_ANLEGEN, *schema.SCHRITTE):
        assert satz.startswith("CREATE TABLE IF NOT EXISTS "), satz


def _flach(satz: str) -> str:
    return " ".join(satz.split())


def test_sitzungen_wie_festgelegt():
    satz = _flach(schema.SCHRITTE[0])
    assert satz.startswith("CREATE TABLE IF NOT EXISTS sitzungen (")
    for teil in ("token_hash CHAR(64) NOT NULL", "spieler CHAR(36) NOT NULL",
                 "angelegt_am DATETIME(3) NOT NULL", "zuletzt_am DATETIME(3) NOT NULL",
                 "PRIMARY KEY (token_hash)", "KEY ix_sitzung_spieler (spieler)"):
        assert teil in satz, teil


def test_eingeloeste_codes_wie_festgelegt():
    satz = _flach(schema.SCHRITTE[1])
    assert satz.startswith("CREATE TABLE IF NOT EXISTS eingeloeste_codes (")
    for teil in ("code_hash CHAR(64) NOT NULL", "spieler CHAR(36) NOT NULL",
                 "eingeloest_am DATETIME(3) NOT NULL", "PRIMARY KEY (code_hash)"):
        assert teil in satz, teil
