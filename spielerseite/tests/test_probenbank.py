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
        "bestellstand": ["nummer", "zustand", "bezahlt_am", "freigeschaltet_am", "geaendert_am"],
        "bestellungen": ["nummer", "spieler", "empfaenger", "empfaenger_name", "artikel", "art",
                         "name", "inhalt", "preis_cent", "goldmark", "tage", "stufe", "rechte",
                         "mail", "fassung", "zustimmung_beginn", "zustimmung_erloeschen",
                         "zustimmung_alter", "angelegt_am"],
        "eingeloeste_codes": ["code_hash", "spieler", "eingeloest_am"],
        "impressum": ["schluessel", "inhalt", "geaendert_am"],
        "mitglieder_spiegel": ["spieler", "stufe", "bis"],
        "schema_stand": ["schritt", "erledigt"],
        "shop_einstellungen": ["schluessel", "offen", "paypal_link", "qr_png", "qr_geaendert_am",
                               "bearbeitungszeit", "monatskosten_cent", "max_offene",
                               "kaffee_min_cent", "kaffee_max_cent", "fassung", "postfach_bereit",
                               "betreiber_name", "betreiber_anschrift", "betreiber_mail",
                               "betreiber_telefon", "geaendert_am"],
        "shop_sortiment": ["artikel", "art", "name", "inhalt", "preis_cent", "goldmark", "tage",
                           "stufe", "rechte", "verschenkbar", "aktiv", "reihenfolge",
                           "geaendert_am"],
        "sitzungen": ["token_hash", "spieler", "angelegt_am", "zuletzt_am"],
        "vertragserklaerungen": ["nummer", "art", "weise", "grund", "zum", "name", "mail",
                                 "eingegangen_am"],
        "entbannungsantraege": ["nummer", "spieler", "name", "strafe", "text", "eingegangen_am"],
        "entbannungsstand": ["nummer", "zustand", "antwort", "bearbeiter", "geaendert_am"],
        # Die Auskunft (Schritte 12 bis 14).
        "ki_fragen": ["nummer", "spieler", "text", "gestellt_am"],
        "ki_antworten": ["nummer", "zustand", "antwort", "seiten", "beantwortet_am"],
        "ki_einstellungen": ["schluessel", "wert", "geaendert_am"],
        # Das Konto und seine Mails (Schritte 15 bis 21).
        "webkonten": ["konto", "mail", "spieler", "angelegt_am", "verknuepft_am"],
        "konto_kennwoerter": ["konto", "kennwort", "geaendert_am"],
        "konto_sitzungen": ["token_hash", "konto", "geraet", "angelegt_am", "zuletzt_am"],
        "konto_geraete": ["geraet", "token_hash", "konto", "bezeichnung", "angelegt_am",
                          "zuletzt_am"],
        "konto_vorgaenge": ["vorgang", "zweck", "mail", "zaehlt_fuer", "konto", "kennwort",
                            "code_hash", "versuche", "offen", "weiter", "auftrag", "angelegt_am",
                            "gueltig_bis"],
        "mail_auftraege": ["auftrag", "art", "mail", "code", "angelegt_am", "gueltig_bis"],
        "mail_stand": ["auftrag", "zustand", "versuche", "wieder_am", "geaendert_am"],
        "bestell_angaben": ["nummer", "konto", "geschenk", "fuer", "von", "von_gast", "gruss",
                            "angelegt_am"],
        # Bezahlen über PayPal Checkout (Schritte 23 bis 25).
        "zahlwuensche": ["nummer", "vorgang", "rueckweg", "angefragt_am", "rueckkehr_am"],
        "zahlungen": ["nummer", "zustand", "link", "wunsch_am", "geaendert_am"],
        "zahlweg": ["schluessel", "an", "geaendert_am"],
    }
    assert eigen.schluessel == {"bestellstand": "nummer", "bestellungen": "nummer",
                                "eingeloeste_codes": "code_hash", "mitglieder_spiegel": "spieler",
                                "schema_stand": "schritt", "shop_einstellungen": "schluessel",
                                "shop_sortiment": "artikel", "sitzungen": "token_hash",
                                "vertragserklaerungen": "nummer, art",
                                "impressum": "schluessel", "entbannungsantraege": "nummer",
                                "entbannungsstand": "nummer", "ki_fragen": "nummer",
                                "ki_antworten": "nummer", "ki_einstellungen": "schluessel",
                                "webkonten": "konto", "konto_kennwoerter": "konto",
                                "konto_sitzungen": "token_hash", "konto_geraete": "geraet",
                                "konto_vorgaenge": "vorgang", "mail_auftraege": "auftrag",
                                "mail_stand": "auftrag", "bestell_angaben": "nummer",
                                "zahlwuensche": "nummer", "zahlungen": "nummer",
                                "zahlweg": "schluessel"}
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
    werte = {"h": "a" * 64, "konto": "k1", "geraet": "g1", "jetzt": naiv(START)}
    assert bank.schreibe_eigen(S.EIGEN_SITZUNG_ANLEGEN, werte) == 1
    with pytest.raises(Doppelt):
        bank.schreibe_eigen(S.EIGEN_SITZUNG_ANLEGEN, werte)
    # NOT NULL verletzt: ein DatenFehler, aber KEIN Doppelt - sonst hielte die Seite einen
    # kaputten Satz für einen schon eingelösten Code.
    with pytest.raises(DatenFehler) as fehler:
        bank.schreibe_eigen(S.EIGEN_SITZUNG_ANLEGEN, {**werte, "h": "b" * 64, "konto": None})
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
