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
    assert schema.migriere(ziel, START) == 25
    erwartet = [(schema.STAND_ANLEGEN, {}), (schema.STAND_LESEN, {})]
    for nummer in range(1, 26):
        erwartet += [(schema.SCHRITTE[nummer - 1], {}),
                     (schema.STAND_SCHREIBEN, {"schritt": nummer, "erledigt": naiv(START)})]
    assert ziel.saetze == erwartet


def test_ab_stand_zwei_nur_die_schritte_des_shops():
    ziel = Ziel(stand=2)
    assert schema.migriere(ziel, START) == 23
    assert [s for s, _ in ziel.saetze] == [schema.STAND_ANLEGEN, schema.STAND_LESEN] + [
        satz for schritt in schema.SCHRITTE[2:] for satz in (schritt, schema.STAND_SCHREIBEN)]
    assert [w["schritt"] for s, w in ziel.saetze if s == schema.STAND_SCHREIBEN] == [
        3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22,
        23, 24, 25]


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


@pytest.mark.parametrize("nummer, tabelle, teile", [
    (3, "shop_einstellungen", ("schluessel VARCHAR(16) NOT NULL", "offen TINYINT NOT NULL",
                               "paypal_link VARCHAR(200) NOT NULL", "qr_png MEDIUMBLOB NULL",
                               "qr_geaendert_am DATETIME(3) NULL", "fassung VARCHAR(32) NOT NULL",
                               "monatskosten_cent INT NOT NULL", "max_offene INT NOT NULL",
                               "betreiber_mail VARCHAR(254) NOT NULL",
                               "PRIMARY KEY (schluessel)")),
    (4, "shop_sortiment", ("artikel VARCHAR(32) NOT NULL", "preis_cent INT NOT NULL",
                           "inhalt VARCHAR(500) NOT NULL", "rechte VARCHAR(300) NOT NULL",
                           "verschenkbar TINYINT NOT NULL", "PRIMARY KEY (artikel)")),
    (5, "bestellungen", ("nummer VARCHAR(16) NOT NULL", "spieler CHAR(36) NOT NULL",
                         "empfaenger_name VARCHAR(16) NOT NULL",
                         # Gleicher Typ wie shop_sortiment.rechte, direkt nach stufe (recht-3).
                         "stufe VARCHAR(16) NOT NULL, rechte VARCHAR(300) NOT NULL, "
                         "mail VARCHAR(254) NOT NULL",
                         "zustimmung_alter TINYINT NOT NULL", "angelegt_am DATETIME(3) NOT NULL",
                         "PRIMARY KEY (nummer)", "KEY ix_bestellungen_spieler (spieler)")),
    (6, "bestellstand", ("zustand VARCHAR(16) NOT NULL", "bezahlt_am DATETIME(3) NULL",
                         "freigeschaltet_am DATETIME(3) NULL", "PRIMARY KEY (nummer)")),
    (7, "mitglieder_spiegel", ("spieler CHAR(36) NOT NULL", "stufe VARCHAR(16) NOT NULL",
                               "bis DATETIME(3) NOT NULL", "PRIMARY KEY (spieler)")),
])
def test_schritte_des_shops_wie_im_vertrag(nummer, tabelle, teile):
    satz = _flach(schema.SCHRITTE[nummer - 1])
    assert satz.startswith("CREATE TABLE IF NOT EXISTS " + tabelle + " (")
    for teil in teile:
        assert teil in satz, teil
    # Die Regeln der Seite (Vertrag 3): nur, was SQLite UND MariaDB so verstehen.
    for verboten in ("AUTO_INCREMENT", "UNIQUE", "DEFAULT CURRENT", "ENUM", "COMMENT"):
        assert verboten not in satz.upper(), verboten


@pytest.mark.parametrize("nummer, tabelle, teile", [
    (15, "webkonten", ("mail VARCHAR(254) NOT NULL UNIQUE", "spieler CHAR(36) NULL UNIQUE",
                       "PRIMARY KEY (konto)")),
    (16, "konto_kennwoerter", ("kennwort VARCHAR(255) NOT NULL", "PRIMARY KEY (konto)")),
    (17, "konto_sitzungen", ("token_hash CHAR(64) NOT NULL", "PRIMARY KEY (token_hash)")),
    (18, "konto_geraete", ("token_hash CHAR(64) NOT NULL", "PRIMARY KEY (geraet)")),
    (19, "konto_vorgaenge", ("code_hash CHAR(64) NOT NULL", "versuche INT NOT NULL",
                             "weiter VARCHAR(300) NOT NULL", "PRIMARY KEY (vorgang)")),
    (20, "mail_auftraege", ("art VARCHAR(24) NOT NULL", "code VARCHAR(8) NOT NULL")),
    (22, "bestell_angaben", ("nummer VARCHAR(16) NOT NULL", "konto VARCHAR(32) NOT NULL",
                             "gruss VARCHAR(200) NOT NULL", "PRIMARY KEY (nummer)")),
    (21, "mail_stand", ("zustand VARCHAR(16) NOT NULL", "PRIMARY KEY (auftrag)")),
    (23, "zahlwuensche", ("nummer VARCHAR(16) NOT NULL", "vorgang VARCHAR(32) NOT NULL UNIQUE",
                          "rueckkehr_am DATETIME(3) NULL", "PRIMARY KEY (nummer)")),
    (24, "zahlungen", ("wunsch_am DATETIME(3) NOT NULL", "link VARCHAR(200) NOT NULL",
                       "PRIMARY KEY (nummer)")),
    (25, "zahlweg", ("an TINYINT NOT NULL", "PRIMARY KEY (schluessel)")),
])
def test_schritte_des_kontos_wie_festgelegt(nummer, tabelle, teile):
    satz = _flach(schema.SCHRITTE[nummer - 1])
    assert satz.startswith("CREATE TABLE IF NOT EXISTS " + tabelle + " (")
    for teil in teile:
        assert teil in satz, teil


def test_eingeloeste_codes_wie_festgelegt():
    satz = _flach(schema.SCHRITTE[1])
    assert satz.startswith("CREATE TABLE IF NOT EXISTS eingeloeste_codes (")
    for teil in ("code_hash CHAR(64) NOT NULL", "spieler CHAR(36) NOT NULL",
                 "eingeloest_am DATETIME(3) NOT NULL", "PRIMARY KEY (code_hash)"):
        assert teil in satz, teil
