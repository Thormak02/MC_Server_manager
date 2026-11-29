"""Die Probenbank selbst: Ihre eigenen Tabellen kommen aus den Schemaschritten der Seite, und
sie antwortet auf eine Störung wie der echte Zugang.

Die Proben der Sitzung und der Verknüpfung stützen sich darauf, dass hier echtes SQL läuft -
ein stiller Nachbau oder eine zweite Liste der Spalten machte sie wieder blind.
"""
from __future__ import annotations

import sqlite3

import pytest

from spielerseite import schema
from spielerseite import sitzung as S
from spielerseite.datenbank import DatenFehler, Doppelt
from spielerseite.tests.hilfen import SPIELER_A, START, naiv
from spielerseite.tests.probenbank import EigenesSchema, Probenbank, fuer_sqlite


def test_die_eigenen_tabellen_kommen_aus_den_schemaschritten(monkeypatch):
    eigen = EigenesSchema()
    assert eigen.spalten == {
        "eingeloeste_codes": ["code_hash", "spieler", "eingeloest_am"],
        "schema_stand": ["schritt", "erledigt"],
        "sitzungen": ["token_hash", "spieler", "angelegt_am", "zuletzt_am"],
    }
    assert eigen.schluessel == {"eingeloeste_codes": "code_hash", "schema_stand": "schritt",
                                "sitzungen": "token_hash"}
    # Ein neuer Schritt der Seite kommt von selbst mit - es gibt keine zweite Liste.
    neu = ("CREATE TABLE IF NOT EXISTS merkzettel (\n  nummer INT NOT NULL,\n"
           "  text CHAR(10) NOT NULL,\n  PRIMARY KEY (nummer),\n  KEY ix_text (text)\n"
           ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4")
    monkeypatch.setattr(schema, "SCHRITTE", schema.SCHRITTE + (neu,))
    assert EigenesSchema().spalten["merkzettel"] == ["nummer", "text"]


def test_nur_index_und_speicherart_werden_herausgenommen():
    for schritt in schema.SCHRITTE:
        sqlite = fuer_sqlite(schritt)
        assert "ENGINE" not in sqlite and "PRIMARY KEY" in sqlite
    satz = ("CREATE TABLE t (\n  a INT,\n  PRIMARY KEY (a),\n  UNIQUE KEY ux_a (a)\n"
            ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4")
    # Ein UNIQUE KEY bestimmt, was doppelt ist - er bleibt stehen, und SQLite weist ihn laut ab.
    assert "UNIQUE KEY ux_a (a)" in fuer_sqlite(satz)
    with pytest.raises(sqlite3.OperationalError):
        sqlite3.connect(":memory:").execute(fuer_sqlite(satz))


def test_doppelter_schluessel_ist_doppelt_jede_andere_bedingung_ein_datenfehler():
    bank = Probenbank()
    werte = {"h": "a" * 64, "spieler": SPIELER_A, "jetzt": naiv(START)}
    assert bank.schreibe_eigen(S.EIGEN_SITZUNG_ANLEGEN, werte) == 1
    with pytest.raises(Doppelt):
        bank.schreibe_eigen(S.EIGEN_SITZUNG_ANLEGEN, werte)
    # NOT NULL verletzt: ein DatenFehler, aber KEIN Doppelt - sonst hielte die Seite einen
    # kaputten Satz für einen schon eingelösten Code.
    with pytest.raises(DatenFehler) as fehler:
        bank.schreibe_eigen(S.EIGEN_SITZUNG_ANLEGEN, {**werte, "h": "b" * 64, "spieler": None})
    assert not isinstance(fehler.value, Doppelt)
    # Die Zahl der Zeilen kommt von SQLite.
    assert bank.schreibe_eigen(S.EIGEN_SITZUNG_LOESCHEN, {"h": "c" * 64}) == 0
    assert bank.schreibe_eigen(S.EIGEN_SITZUNG_LOESCHEN, {"h": "a" * 64}) == 1


def test_ein_schema_sieht_die_tabellen_des_anderen_nicht():
    bank = Probenbank()
    with pytest.raises(sqlite3.OperationalError):
        bank.frage("SELECT spieler FROM sitzungen", grenze=1)
    with pytest.raises(sqlite3.OperationalError):
        bank.frage_eigen("SELECT mark FROM kassen", grenze=1)
    # Gegenrichtung: jeder Satz in seinem eigenen Schema.
    assert bank.frage("SELECT mark FROM kassen", grenze=1) == []
    assert bank.frage_eigen("SELECT spieler FROM sitzungen", grenze=1) == []
