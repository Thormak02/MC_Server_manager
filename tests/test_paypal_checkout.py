"""PayPal Checkout im Manager: vom Zahlwunsch der Seite bis zur verbuchten Zahlung.

Die Seite ist die SQLite-Attrappe, PayPal die Attrappe an der einen HTTP-Stelle
(tests/paypal_attrappe.py). Jede Probe zaehlt am Ende das GELD (``pp.einzuege``) und die Belege,
nicht nur die Zustaende dazwischen.
"""
from __future__ import annotations

import re
import threading
from datetime import datetime, timedelta, timezone
from pathlib import Path

import pytest

import shop_attrappe as sa
from paypal_attrappe import CLIENT, GEHEIMNIS, PayPal
from test_shop_takt import _beleg, _takt, aufbau  # noqa: F401 - aufbau ist die Fixture

WURZEL = Path(__file__).resolve().parents[1]
NUMMER = "FM-ABCDEFGH"
ZWEITE = "FM-HGFEDCBA"
VORGANG = "0123456789abcdef" * 2
RUECKWEG = "https://seite.beispiel.invalid/shop/zahlung?v=" + VORGANG


class Lage:
    def __init__(self, aufbau, pp, uhr):
        self.a, self.pp, self.uhr = aufbau, pp, uhr

    def bestelle(self, nummer=NUMMER, **anders):
        werte = {"artikel": "gold_5", "preis": 500, "goldmark": 25, **anders}
        sa.lege_bestellung(self.a.engine, nummer, **werte)

    def klicke(self, nummer=NUMMER, rueckweg=RUECKWEG, vorgang=VORGANG):
        """Der Knopf auf der Seite - und der Lauf des Takts darauf."""
        zeit = sa.zeit_text(self.uhr())
        with self.a.engine.begin() as v:
            if v.exec_driver_sql("UPDATE zahlwuensche SET angefragt_am = ?, rueckkehr_am = NULL "
                                 "WHERE nummer = ?", (zeit, nummer)).rowcount == 0:
                v.exec_driver_sql("INSERT INTO zahlwuensche VALUES (?, ?, ?, ?, NULL)",
                                  (nummer, vorgang, rueckweg, zeit))
        return self.takt()

    def kehre_zurueck(self, nummer=NUMMER):
        with self.a.engine.begin() as v:
            v.exec_driver_sql("UPDATE zahlwuensche SET rueckkehr_am = ? WHERE nummer = ?",
                              (sa.zeit_text(self.uhr()), nummer))
        return self.takt()

    def takt(self):
        from app.services import zahlung_takt_service

        return zahlung_takt_service.takt()

    def antwort(self, nummer=NUMMER):
        zeilen = sa.zeilen(self.a.engine, "SELECT zustand, link FROM zahlungen WHERE nummer = '"
                           + nummer + "'")
        return (zeilen[0]["zustand"], zeilen[0]["link"]) if zeilen else None

    def zahlungen(self, nummer=NUMMER):
        from app.db.session import SessionLocal
        from app.models.shop_zahlung import ShopZahlung

        with SessionLocal() as db:
            return [(z.zustand, z.fehler) for z in db.query(ShopZahlung).filter_by(
                nummer=nummer).order_by(ShopZahlung.id)]

    def titel(self):
        """Die Titel der Meldungen an den Betreiber (ntfy)."""
        import json

        return [json.loads(n["rumpf"])["title"] for n in self.a.ntfy]


class Uhr:
    def __init__(self):
        self.vor = timedelta()

    def __call__(self):
        return datetime.now(timezone.utc).replace(microsecond=0) + self.vor


@pytest.fixture
def lage(aufbau, monkeypatch, tmp_path):  # noqa: F811
    from app.db.session import SessionLocal
    from app.services import paypal_service, zahlung_takt_service
    from app.services import spielerseite_db_service as sdb

    zugang = tmp_path / "manager_zugang.properties"
    zugang.write_text("probe", encoding="utf-8")
    monkeypatch.setattr(sdb, "pfad_zugang", lambda: zugang)
    uhr = Uhr()
    monkeypatch.setattr(zahlung_takt_service, "_jetzt", uhr)
    pp = PayPal(monkeypatch)
    sa.lege_artikel(aufbau.engine, "gold_5", art="goldmark", preis=500, goldmark=25)
    with SessionLocal() as db:
        paypal_service.setze_zugang(db, CLIENT, GEHEIMNIS)
        paypal_service.pruefe_zugang(db)
        paypal_service.schalte(db, True, aufbau.user_id)
    pp.rufe.clear()
    pp.orders.clear()
    return Lage(aufbau, pp, uhr)


# ------------------------------------------------------------------ der gute Weg

def test_vom_klick_bis_zur_freischaltung(lage):
    lage.bestelle()
    lage.klicke()
    # Noch nie eingelesen: Der Takt holt die Bestellung sofort, nicht erst in einer Minute.
    zustand, link = lage.antwort()
    assert zustand == "bereit"
    assert link == "https://www.paypal.com/checkoutnow?token=" + list(lage.pp.orders)[0]
    order = list(lage.pp.orders.values())[0]["anfrage"]
    einheit = order["purchase_units"][0]
    assert einheit["amount"] == {"currency_code": "EUR", "value": "5.00"}
    assert einheit["custom_id"] == einheit["invoice_id"] == NUMMER
    umgebung = order["payment_source"]["paypal"]["experience_context"]
    assert umgebung["return_url"] == RUECKWEG + "&zurueck=1"
    assert umgebung["cancel_url"] == RUECKWEG + "&abbruch=1"
    assert (umgebung["user_action"], umgebung["shipping_preference"],
            umgebung["payment_method_preference"]) == (
        "PAY_NOW", "NO_SHIPPING", "IMMEDIATE_PAYMENT_REQUIRED")
    assert _beleg().bezahlt_am is None

    lage.pp.bestaetige()
    bericht = lage.kehre_zurueck()
    assert bericht["bezahlt"] == 1 and bericht["stoerung"] == ""
    beleg = _beleg()
    assert beleg.bezahlt_am is not None and beleg.bezahlt_von_user_id == lage.a.user_id
    assert lage.antwort() == ("bezahlt", "")
    assert [c["amount"]["value"] for c in lage.pp.einzuege()] == ["5.00"]

    _takt()
    assert _beleg().freigeschaltet_am is not None and _beleg().vertragsmail_am is not None
    assert len(lage.a.plugin.belege()) == 1
    assert lage.titel() == ["Bezahlt: " + NUMMER]


def test_ohne_rueckkehr_verbucht_der_takt_trotzdem(lage):
    """Der Kaeufer schliesst nach dem Bezahlen den Browser."""
    lage.bestelle()
    lage.klicke()
    lage.pp.bestaetige()
    lage.takt()
    assert _beleg().bezahlt_am is None           # noch nicht faellig
    lage.uhr.vor = timedelta(seconds=61)
    lage.takt()
    assert _beleg().bezahlt_am is not None and len(lage.pp.einzuege()) == 1


def test_ein_zweiter_klick_nimmt_dieselbe_zahlung(lage):
    lage.bestelle()
    lage.klicke()
    link = lage.antwort()[1]
    lage.uhr.vor = timedelta(seconds=20)
    lage.klicke()
    assert lage.antwort() == ("bereit", link) and len(lage.pp.orders) == 1


def test_nach_der_zahlung_legt_ein_klick_nichts_mehr_an(lage):
    lage.bestelle()
    lage.klicke()
    lage.pp.bestaetige()
    lage.uhr.vor = timedelta(seconds=20)
    lage.klicke()                                # statt der Rueckkehr noch einmal geklickt
    assert lage.antwort()[0] == "bezahlt" and len(lage.pp.orders) == 1
    lage.uhr.vor = timedelta(seconds=40)
    lage.klicke()
    assert lage.antwort()[0] == "bezahlt" and len(lage.pp.einzuege()) == 1


def test_keine_daten_des_zahlers_in_der_datenbank(lage):
    from sqlalchemy import text

    from app.db.session import SessionLocal

    lage.bestelle()
    lage.klicke()
    lage.pp.bestaetige()
    lage.kehre_zurueck()
    with SessionLocal() as db:
        alles = ""
        for tabelle in ("shop_zahlungen", "shop_bestellungen", "audit_logs", "app_settings"):
            alles += repr(db.execute(text("SELECT * FROM " + tabelle)).fetchall())
    assert "Zahlerprobe" not in alles and "zahler" + chr(64) not in alles
    assert GEHEIMNIS not in alles


# --------------------------------------------------------- ungewisser Ausgang

@pytest.mark.parametrize("stelle", ["vorher", "nachher"])
def test_zeit_um_beim_einzug_zieht_nie_zweimal_ein(lage, stelle):
    """Die Antwort auf den Einzug bleibt aus - einmal kam er an, einmal nicht."""
    lage.bestelle()
    lage.klicke()
    lage.pp.bestaetige()
    getattr(lage.pp, stelle)["einzug"] = [TimeoutError()]
    lage.kehre_zurueck()
    assert _beleg().bezahlt_am is None
    assert lage.zahlungen()[0][0] == "einzug" and lage.antwort()[0] == "pruefung"
    lage.uhr.vor = timedelta(seconds=6)
    lage.takt()
    assert _beleg().bezahlt_am is not None and lage.antwort()[0] == "bezahlt"
    assert len(lage.pp.einzuege()) == 1
    einzuege = [r["kopf"]["PayPal-Request-Id"] for r in lage.pp.rufe if r["art"] == "einzug"]
    assert len(set(einzuege)) == 1


def test_der_beginn_des_einzugs_steht_vorher_in_der_datenbank(lage, monkeypatch):
    from app.services import paypal_service

    lage.bestelle()
    lage.klicke()
    lage.pp.bestaetige()
    gesehen = []
    echt = paypal_service.ziehe_ein

    def merke(db, paypal_id):
        gesehen.append(lage.zahlungen()[0][0])   # eigene Verbindung: nur was festgeschrieben ist
        return echt(db, paypal_id)

    monkeypatch.setattr(paypal_service, "ziehe_ein", merke)
    lage.kehre_zurueck()
    assert gesehen == ["einzug"]


def test_eine_knappe_antwort_fragt_noch_einmal_nach(lage):
    lage.pp.knapp = True
    lage.bestelle()
    lage.klicke()
    lage.pp.bestaetige()
    lage.kehre_zurueck()
    assert _beleg().bezahlt_am is None and lage.zahlungen()[0][0] == "einzug"
    lage.uhr.vor = timedelta(seconds=6)
    lage.takt()
    assert _beleg().bezahlt_am is not None and "Zahlung klären" not in str(lage.titel())


def test_ist_paypal_lange_weg_erfaehrt_es_der_betreiber_einmal(lage):
    lage.bestelle()
    lage.klicke()
    lage.pp.bestaetige()
    lage.pp.nachher["einzug"] = [TimeoutError()]
    lage.kehre_zurueck()
    lage.pp.vorher["lesen"] = [TimeoutError() for _ in range(3)]
    for minuten in (5, 20, 40):
        lage.uhr.vor = timedelta(minutes=minuten)
        lage.takt()
    assert lage.titel().count("Zahlung klären: " + NUMMER) == 1
    lage.uhr.vor = timedelta(minutes=60)
    lage.takt()
    assert _beleg().bezahlt_am is not None and len(lage.pp.einzuege()) == 1


def test_paypal_haelt_das_geld_zurueck(lage):
    lage.pp.einzug_status, lage.pp.einzug_grund = "PENDING", "PENDING_REVIEW"
    lage.bestelle()
    lage.klicke()
    lage.pp.bestaetige()
    lage.kehre_zurueck()
    assert _beleg().bezahlt_am is None and lage.antwort()[0] == "pruefung"
    assert lage.titel() == ["PayPal hält Geld zurück: " + NUMMER]
    lage.uhr.vor = timedelta(days=4)             # auch lange danach noch gefragt
    lage.takt()
    assert _beleg().bezahlt_am is None and len(lage.titel()) == 1
    lage.pp.einzuege()[0]["status"] = "COMPLETED"
    lage.uhr.vor = timedelta(days=4, minutes=20)
    lage.takt()
    assert _beleg().bezahlt_am is not None and lage.antwort()[0] == "bezahlt"


# ----------------------------------------------------------------- Ablehnungen

def test_abgelehnt_und_mit_neuem_klick_bezahlt(lage):
    lage.bestelle()
    lage.klicke()
    lage.pp.bestaetige()
    lage.pp.vorher["einzug"] = [lage.pp.fehler(422, "INSTRUMENT_DECLINED")]
    lage.kehre_zurueck()
    assert lage.antwort() == ("abgelehnt", "") and _beleg().bezahlt_am is None
    # Die abgelehnte Zahlung steht bei PayPal weiter auf APPROVED: Niemand fasst sie mehr an.
    lage.uhr.vor = timedelta(minutes=5)
    lage.takt()
    assert lage.pp.arten().count("einzug") == 1
    lage.klicke()
    assert lage.antwort()[0] == "bereit" and len(lage.pp.orders) == 2
    lage.pp.bestaetige()
    lage.kehre_zurueck()
    assert _beleg().bezahlt_am is not None and len(lage.pp.einzuege()) == 1


def test_abgelaufen_bei_paypal(lage):
    lage.bestelle()
    lage.klicke()
    lage.pp.orders.clear()
    lage.uhr.vor = timedelta(minutes=2)
    lage.takt()
    assert lage.antwort() == ("abgelaufen", "")
    lage.klicke()
    assert lage.antwort()[0] == "bereit"


def test_nach_drei_tagen_wird_nicht_mehr_gefragt(lage):
    lage.bestelle()
    lage.klicke()
    lage.uhr.vor = timedelta(hours=73)
    lage.takt()
    assert lage.zahlungen()[0][0] == "abgelaufen"
    lage.pp.rufe.clear()
    lage.uhr.vor = timedelta(hours=80)
    lage.takt()
    assert lage.pp.rufe == []


def test_paypal_nicht_erreichbar_beim_anlegen(lage):
    lage.pp.vorher["anlegen"] = [TimeoutError()]
    lage.bestelle()
    bericht = lage.klicke()
    assert lage.antwort() == ("stoerung", "") and "antwortet nicht" in bericht["stoerung"]
    lage.uhr.vor = timedelta(seconds=30)
    lage.klicke()
    assert lage.antwort()[0] == "bereit"


def test_ein_abgelaufener_zugang_wird_erneuert(lage):
    lage.bestelle()
    lage.klicke()
    lage.pp.gueltig = "inzwischen ein anderer"
    lage.pp.bestaetige()
    lage.kehre_zurueck()
    assert _beleg().bezahlt_am is not None


# -------------------------------------------------------- Riegel um das Geld

def test_die_seite_bestimmt_den_preis_nicht(lage):
    """Eine gekaperte Seite schreibt eine Million Goldmark fuer 1 EUR in die Bestellung."""
    lage.bestelle(preis=100, goldmark=1_000_000)
    lage.klicke()
    assert lage.antwort() == ("gesperrt", "") and lage.pp.orders == {}
    lage.uhr.vor = timedelta(seconds=30)
    lage.klicke()
    assert lage.titel() == ["Zahlung angehalten: " + NUMMER]    # einmal, nicht je Klick


@pytest.mark.parametrize("anders", [
    {"goldmark": 26}, {"preis": 499}, {"artikel": "gibt_es_nicht"}, {"rechte": "freimarken.extra.parzellen.9"},
    {"art": "gutschein"}, {"tage": 1}])
def test_jede_abweichung_haelt_an(lage, anders):
    lage.bestelle(**anders)
    lage.klicke()
    assert lage.antwort() == ("gesperrt", "") and lage.pp.orders == {}


def test_der_betreiber_laesst_eine_abweichung_zu(lage):
    from app.db.session import SessionLocal
    from app.services import zahlung_takt_service

    lage.bestelle()
    with lage.a.engine.begin() as v:
        v.exec_driver_sql("UPDATE shop_sortiment SET preis_cent = 700")   # Preis danach geaendert
    lage.klicke()
    assert lage.antwort()[0] == "gesperrt"
    with SessionLocal() as db:
        assert zahlung_takt_service.lasse_zu(db, NUMMER)[0]
        assert not zahlung_takt_service.lasse_zu(db, NUMMER)[0]
    lage.uhr.vor = timedelta(seconds=30)
    lage.klicke()
    assert lage.antwort()[0] == "bereit"
    assert list(lage.pp.orders.values())[0]["purchase_units"][0]["amount"]["value"] == "5.00"


def test_kaffeekasse_mit_freiem_betrag_nur_in_den_grenzen(lage):
    sa.lege_artikel(lage.a.engine, "kaffee", art="kaffeekasse", preis=0)
    lage.bestelle(artikel="kaffee", art="kaffeekasse", preis=750, goldmark=0)
    lage.klicke()
    assert lage.antwort()[0] == "bereit"
    lage.bestelle(ZWEITE, artikel="kaffee", art="kaffeekasse", preis=99_999, goldmark=0)
    lage.klicke(ZWEITE, vorgang="f" * 32)
    assert lage.antwort(ZWEITE)[0] == "gesperrt"


def test_was_die_freischaltung_anhielte_haelt_vor_der_zahlung_an(lage):
    from app.db.session import SessionLocal
    from app.models.user import User
    from app.services import shop_service

    lage.bestelle()
    with SessionLocal() as db:
        shop_service.setze_shop_server(db, "")
    lage.klicke()
    assert lage.antwort()[0] == "gesperrt" and "Shop-Server" in lage.zahlungen()[0][1]
    with SessionLocal() as db:
        shop_service.setze_shop_server(db, lage.a.server_id)
        db.get(User, lage.a.user_id).role = "admin"
        db.commit()
    lage.uhr.vor = timedelta(seconds=30)
    lage.klicke()
    assert lage.antwort()[0] == "gesperrt" and "Super-Admin" in lage.zahlungen()[0][1]
    assert lage.pp.orders == {}
    with SessionLocal() as db:
        db.get(User, lage.a.user_id).role = "super_admin"
        db.commit()
    lage.uhr.vor = timedelta(seconds=60)
    lage.klicke()
    assert lage.antwort()[0] == "bereit" and [z for z, _ in lage.zahlungen()] == ["offen"]


@pytest.mark.parametrize("feld,wert", [
    ("amount", {"currency_code": "EUR", "value": "0.05"}),
    ("amount", {"currency_code": "USD", "value": "5.00"}),
    ("custom_id", ZWEITE)])
def test_passt_die_zahlung_nicht_wird_nichts_eingezogen(lage, feld, wert):
    lage.bestelle()
    lage.klicke()
    kennung = lage.pp.bestaetige()
    lage.pp.orders[kennung]["purchase_units"][0][feld] = wert
    lage.kehre_zurueck()
    assert lage.pp.einzuege() == [] and _beleg().bezahlt_am is None
    assert lage.antwort()[0] == "klaerung"
    assert lage.titel() == ["Zahlung klären: " + NUMMER]
    lage.uhr.vor = timedelta(minutes=5)
    lage.klicke()                                # auch ein neuer Klick zahlt nicht noch einmal
    assert lage.antwort()[0] == "klaerung" and len(lage.pp.orders) == 1


def test_weniger_geld_als_verlangt_schaltet_nicht_frei(lage, monkeypatch):
    lage.bestelle()
    lage.klicke()
    lage.pp.bestaetige()
    lage.pp.nachher["einzug"] = [TimeoutError()]
    lage.kehre_zurueck()
    lage.pp.einzuege()[0]["amount"]["value"] = "4.99"
    lage.uhr.vor = timedelta(seconds=6)
    lage.takt()
    assert _beleg().bezahlt_am is None and lage.zahlungen()[0][0] == "klaerung"


@pytest.mark.parametrize("status", ["REFUNDED", "PARTIALLY_REFUNDED"])
def test_schon_erstattetes_geld_schaltet_nicht_frei(lage, status):
    lage.pp.einzug_status = status
    lage.bestelle()
    lage.klicke()
    lage.pp.bestaetige()
    lage.kehre_zurueck()
    assert _beleg().bezahlt_am is None and lage.zahlungen()[0][0] == "klaerung"


# ------------------------------------------------- Storno und Bestaetigung von Hand

def test_nach_dem_storno_wird_nicht_eingezogen(lage):
    from app.db.session import SessionLocal
    from app.services import shop_service

    lage.bestelle()
    lage.klicke()
    lage.pp.bestaetige()
    with SessionLocal() as db:
        assert shop_service.storniere(db, NUMMER, lage.a.user_id)[0]
    lage.kehre_zurueck()
    assert lage.pp.einzuege() == [] and lage.zahlungen()[0][0] == "abgebrochen"


def test_storno_waehrend_der_ausgang_offen_ist_meldet_das_geld(lage):
    from app.db.session import SessionLocal
    from app.services import shop_service

    lage.bestelle()
    lage.klicke()
    lage.pp.bestaetige()
    lage.pp.nachher["einzug"] = [TimeoutError()]
    lage.kehre_zurueck()
    with SessionLocal() as db:
        assert shop_service.storniere(db, NUMMER, lage.a.user_id)[0]
    lage.uhr.vor = timedelta(seconds=6)
    lage.takt()
    assert _beleg().bezahlt_am is None
    zustand, satz = lage.zahlungen()[0]
    assert zustand == "klaerung" and "erstatten" in satz
    assert "Zahlung klären: " + NUMMER in lage.titel()


def test_von_hand_bestaetigt_wird_nicht_noch_einmal_eingezogen(lage):
    from app.db.session import SessionLocal
    from app.services import shop_service

    lage.bestelle()
    lage.klicke()
    with SessionLocal() as db:
        assert shop_service.bestaetige_zahlung(db, NUMMER, lage.a.user_id)[0]
    lage.pp.bestaetige()
    lage.kehre_zurueck()
    assert lage.pp.einzuege() == [] and lage.zahlungen()[0][0] == "abgebrochen"


def test_keine_bestaetigung_von_hand_solange_geld_unterwegs_ist(lage):
    from app.db.session import SessionLocal
    from app.services import shop_service

    lage.bestelle()
    lage.klicke()
    lage.pp.bestaetige()
    lage.pp.nachher["einzug"] = [TimeoutError()]
    lage.kehre_zurueck()
    with SessionLocal() as db:
        ok, satz = shop_service.bestaetige_zahlung(db, NUMMER, lage.a.user_id)
    assert not ok and "läuft gerade eine Zahlung" in satz


def test_storno_wartet_auf_einen_laufenden_einzug(lage, monkeypatch):
    """Storno und Einzug im selben Moment: Das Schloss ordnet sie, Geld und Stand passen."""
    from app.db.session import SessionLocal
    from app.services import paypal_service, shop_service

    lage.bestelle()
    lage.klicke()
    lage.pp.bestaetige()
    echt, faden = paypal_service.ziehe_ein, []

    def langsam(db, paypal_id):
        def storno():
            with SessionLocal() as eigene:
                shop_service.storniere(eigene, NUMMER, lage.a.user_id)
        faden.append(threading.Thread(target=storno))
        faden[0].start()
        faden[0].join(0.3)
        assert faden[0].is_alive()               # wartet am Schloss
        return echt(db, paypal_id)

    monkeypatch.setattr(paypal_service, "ziehe_ein", langsam)
    lage.kehre_zurueck()
    faden[0].join(10)
    beleg = _beleg()
    # Bezahlt und DANACH storniert: Die Stornomail sagt dann die Erstattung zu.
    assert beleg.bezahlt_am is not None and beleg.storniert_am is not None


# ---------------------------------------------- Geld geht nie unbemerkt verloren (Pruefer)

def _loesche_nutzer(user_id):
    from sqlalchemy import text

    from app.db.session import SessionLocal

    with SessionLocal() as db:
        db.execute(text("PRAGMA foreign_keys = OFF"))
        db.execute(text("DELETE FROM users WHERE id = :i"), {"i": user_id})
        db.commit()


def test_geloeschter_super_admin_nach_dem_einzug_wird_trotzdem_verbucht(lage):
    lage.bestelle()
    lage.klicke()
    lage.pp.bestaetige()
    lage.pp.nachher["einzug"] = [TimeoutError()]
    lage.kehre_zurueck()
    _loesche_nutzer(lage.a.user_id)
    lage.uhr.vor = timedelta(seconds=6)
    lage.takt()
    assert _beleg().bezahlt_am is not None and _beleg().bezahlt_von_user_id is None
    _takt()
    assert _beleg().freigeschaltet_am is None
    assert "Freischaltung angehalten: " + NUMMER in lage.titel()


def test_eine_kaputte_zahlung_haelt_die_naechste_nicht_auf_und_wird_gemeldet(lage, monkeypatch):
    from app.services import zahlung_takt_service as zt

    lage.bestelle()
    lage.klicke()
    lage.bestelle(ZWEITE)
    lage.klicke(ZWEITE, vorgang="f" * 32)
    for kennung in list(lage.pp.orders):
        lage.pp.bestaetige(kennung)
    echt = zt._verbuche

    def kaputt(db, zahlung, beleg, bericht):
        if beleg.nummer == NUMMER:
            raise RuntimeError("Probe")
        return echt(db, zahlung, beleg, bericht)

    monkeypatch.setattr(zt, "_verbuche", kaputt)
    lage.uhr.vor = timedelta(seconds=61)
    lage.takt()
    assert _beleg(ZWEITE).bezahlt_am is not None and _beleg().bezahlt_am is None
    assert lage.zahlungen()[0][0] == "einzug"
    for minuten in (20, 40):
        lage.uhr.vor = timedelta(minutes=minuten)
        lage.takt()
    assert lage.titel().count("Zahlung klären: " + NUMMER) == 1
    assert len(lage.pp.einzuege()) == 2


def test_ein_kaputter_wunsch_haelt_die_anderen_nicht_auf(lage, monkeypatch):
    from app.services import zahlung_takt_service as zt

    echt = zt._vorpruefung

    def kaputt(db, beleg):
        if beleg.nummer == NUMMER:
            raise RuntimeError("Probe")
        return echt(db, beleg)

    monkeypatch.setattr(zt, "_vorpruefung", kaputt)
    lage.bestelle()
    lage.bestelle(ZWEITE)
    with lage.a.engine.begin() as v:
        v.exec_driver_sql("INSERT INTO zahlwuensche VALUES (?, ?, ?, ?, NULL)", (
            NUMMER, "e" * 32, RUECKWEG, sa.zeit_text(lage.uhr() - timedelta(seconds=5))))
    lage.klicke(ZWEITE)
    assert lage.antwort()[0] == "stoerung" and lage.antwort(ZWEITE)[0] == "bereit"


def test_storno_mit_geld_unterwegs_behaelt_seine_spur(lage):
    """PayPal haelt das Geld zurueck, der Betreiber storniert, die Seite loescht ihre Zeile."""
    from app.db.session import SessionLocal
    from app.services import shop_service, zahlung_takt_service

    lage.pp.einzug_status = "PENDING"
    lage.bestelle()
    lage.klicke()
    lage.pp.bestaetige()
    lage.kehre_zurueck()
    with SessionLocal() as db:
        assert shop_service.storniere(db, NUMMER, lage.a.user_id)[0]
    with lage.a.engine.begin() as v:
        v.exec_driver_sql("DELETE FROM bestellungen")
    _takt()
    assert _beleg() is not None
    lage.pp.einzuege()[0]["status"] = "COMPLETED"
    lage.uhr.vor = timedelta(days=40)
    lage.takt()
    _takt()
    assert lage.zahlungen()[0][0] == "klaerung" and _beleg() is not None
    assert "Zahlung klären: " + NUMMER in lage.titel()
    with SessionLocal() as db:
        assert [b.nummer for b in shop_service.liste_belege(db, nur_offene=True)] == [NUMMER]
        assert zahlung_takt_service.geklaert(db, NUMMER)[0]
        assert shop_service.liste_belege(db, nur_offene=True) == []
        assert not zahlung_takt_service.geklaert(db, NUMMER)[0]
    _takt()
    assert _beleg() is None and lage.zahlungen() == []


def test_neues_secret_bei_laufender_zahlung(lage, client, monkeypatch):
    import paypal_attrappe
    from app.services import anmeldung_service, paypal_service
    from test_shop_seiten import _anmelden

    monkeypatch.setattr(anmeldung_service, "ist_vor_ort", lambda anfrage: True)
    lage.bestelle()
    lage.klicke()
    lage.pp.bestaetige()
    lage.pp.nachher["einzug"] = [TimeoutError()]
    lage.kehre_zurueck()
    # PayPal hat das Secret erneuert: Das alte gilt nicht mehr, der Zugang auch nicht.
    neu = "Ez-Probe_NeuesGeheimnis012345"
    monkeypatch.setattr(paypal_attrappe, "GEHEIMNIS", neu)
    lage.pp.gueltig = ""
    for minuten in (1, 2, 30):
        lage.uhr.vor = timedelta(minutes=minuten)
        lage.takt()
    assert lage.titel().count("PayPal nimmt den Zugang nicht mehr an") == 1
    _anmelden(client, "super_admin", "chefin")
    ab = client.post("/shop/paypal/zugang", data={"loeschen": "1"}, follow_redirects=True).text
    assert "läuft noch eine Zahlung" in ab
    client.post("/shop/paypal/zugang", data={"client_id": CLIENT, "geheimnis": neu})
    from app.db.session import SessionLocal
    with SessionLocal() as db:
        assert paypal_service.eingerichtet(db) and not paypal_service.ist_an(db)
    lage.uhr.vor = timedelta(minutes=50)
    lage.takt()
    assert _beleg().bezahlt_am is not None and len(lage.pp.einzuege()) == 1


def test_vor_dem_einzug_wird_noch_einmal_geprueft(lage):
    """Zwei Kaeufer schenken demselben Spieler verschiedene Stufen, beide haben den Link schon."""
    for stufe, rechte, name in (("foerderer", sa.RECHTE_FOERDERER, "m1"),
                                ("stifter", sa.RECHTE_STIFTER, "m2")):
        sa.lege_artikel(lage.a.engine, name, art="mitgliedschaft", preis=1000, tage=30,
                        stufe=stufe, rechte=rechte)
    lage.bestelle(artikel="m1", art="mitgliedschaft", preis=1000, goldmark=0, tage=30,
                  stufe="foerderer", rechte=sa.RECHTE_FOERDERER)
    lage.bestelle(ZWEITE, artikel="m2", art="mitgliedschaft", preis=1000, goldmark=0, tage=30,
                  stufe="stifter", rechte=sa.RECHTE_STIFTER)
    lage.klicke()
    lage.klicke(ZWEITE, vorgang="f" * 32)
    for kennung in list(lage.pp.orders):
        lage.pp.bestaetige(kennung)
    lage.uhr.vor = timedelta(seconds=61)
    lage.takt()
    assert _beleg().bezahlt_am is not None and _beleg(ZWEITE).bezahlt_am is None
    assert len(lage.pp.einzuege()) == 1 and lage.antwort(ZWEITE)[0] == "gesperrt"
    assert "Zahlung angehalten: " + ZWEITE in lage.titel()


def test_gold_hinter_einer_angehaltenen_bestellung_wird_nicht_bezahlt(lage):
    from app.db.session import SessionLocal
    from app.models.shop_bestellung import ShopBestellung

    lage.bestelle()
    lage.klicke()
    lage.pp.bestaetige()
    lage.kehre_zurueck()
    with SessionLocal() as db:
        db.get(ShopBestellung, NUMMER).fehlversuche = 3
        db.commit()
    lage.bestelle(ZWEITE)
    lage.klicke(ZWEITE, vorgang="f" * 32)
    assert lage.antwort(ZWEITE)[0] == "gesperrt" and NUMMER in lage.zahlungen(ZWEITE)[0][1]


def test_zugang_kurz_weg_beim_einzug_sperrt_die_bestellung_nicht(lage):
    lage.bestelle()
    lage.klicke()
    lage.pp.bestaetige()
    lage.pp.vorher["einzug"] = [lage.pp.fehler(401, "INVALID_TOKEN")]
    lage.pp.vorher["token"] = [(503, b"")]
    lage.kehre_zurueck()
    assert lage.zahlungen()[0][0] == "offen" and "Zahlung klären: " + NUMMER not in lage.titel()
    lage.uhr.vor = timedelta(seconds=120)
    lage.takt()
    assert _beleg().bezahlt_am is not None and len(lage.pp.einzuege()) == 1


@pytest.mark.parametrize("status, kennung", [(403, "PERMISSION_DENIED"),
                                             (422, "PAYEE_ACCOUNT_RESTRICTED")])
def test_paypal_will_nicht_einmal_gemeldet_und_neu_versuchbar(lage, status, kennung):
    lage.bestelle()
    lage.klicke()
    lage.pp.bestaetige()
    lage.pp.vorher["einzug"] = [lage.pp.fehler(status, kennung) for _ in range(5)]
    lage.kehre_zurueck()
    for sekunden in (6, 12, 90):
        lage.uhr.vor = timedelta(seconds=sekunden)
        lage.takt()
    assert lage.pp.arten().count("einzug") == 1
    assert lage.antwort()[0] == "abgelehnt" and kennung in lage.zahlungen()[0][1]
    assert lage.titel() == ["PayPal lehnt eine Zahlung ab: " + NUMMER]
    lage.klicke()
    assert lage.antwort()[0] == "bereit"


def test_nach_drei_tagen_kein_einzug_mehr_auch_nicht_bestaetigt(lage):
    lage.bestelle()
    lage.klicke()
    lage.pp.bestaetige()
    lage.uhr.vor = timedelta(hours=73)
    lage.takt()
    assert lage.pp.einzuege() == [] and lage.zahlungen()[0][0] == "abgelaufen"


def test_viele_rueckkehrer_halten_eine_echte_zahlung_nicht_auf(lage):
    from app.services import zahlung_takt_service as zt

    alle = ["FM-" + z * 8 for z in "ABCDEFGHJKL"]
    for i, nummer in enumerate(alle):
        lage.bestelle(nummer)
        lage.klicke(nummer, vorgang=format(i, "032x"))
    lage.pp.bestaetige(list(lage.pp.orders)[-1])      # nur die letzte ist wirklich bezahlt
    lage.pp.rufe.clear()
    for runde in range(60):
        lage.uhr.vor = timedelta(seconds=3 * runde)
        with lage.a.engine.begin() as v:
            v.exec_driver_sql("UPDATE zahlwuensche SET rueckkehr_am = ?",
                              (sa.zeit_text(lage.uhr()),))
        lage.takt()
        if runde == 2:
            assert _beleg(alle[-1]).bezahlt_am is not None
    # Ohne Kappe waeren es 60 je Zahlung.
    assert lage.pp.arten().count("lesen") <= 11 * (zt.JE_RUECKKEHR + 4)


def test_die_kappe_je_konto(lage, monkeypatch):
    from app.services import zahlung_takt_service as zt

    monkeypatch.setattr(zt, "JE_KONTO", 2)
    alle = ["FM-" + z * 8 for z in "ABCD"]
    for i, nummer in enumerate(alle):
        lage.bestelle(nummer)
        sa.lege_angaben(lage.a.engine, nummer, konto=("a" if i < 3 else "b") * 32, geschenk=0)
        lage.klicke(nummer, vorgang=format(i, "032x"))
    assert [lage.antwort(n)[0] for n in alle] == ["bereit", "bereit", "stoerung", "bereit"]


def test_angenommen_aber_noch_ohne_einzug_wird_nachgefragt(lage):
    lage.bestelle()
    lage.klicke()
    kennung = lage.pp.bestaetige()
    lage.pp.orders[kennung]["status"] = "COMPLETED"   # und keine captures
    lage.kehre_zurueck()
    assert lage.zahlungen()[0][0] == "einzug" and lage.titel() == []
    lage.pp.orders[kennung]["status"] = "APPROVED"
    lage.uhr.vor = timedelta(seconds=10)
    lage.takt()
    assert _beleg().bezahlt_am is not None


def test_storno_nach_unklarem_einzug_wartet_die_geduld_ab(lage):
    from app.db.session import SessionLocal
    from app.services import shop_service

    lage.bestelle()
    lage.klicke()
    lage.pp.bestaetige()
    lage.pp.vorher["einzug"] = [TimeoutError()]
    lage.kehre_zurueck()
    with SessionLocal() as db:
        assert shop_service.storniere(db, NUMMER, lage.a.user_id)[0]
    lage.uhr.vor = timedelta(minutes=2)
    lage.takt()
    assert lage.zahlungen()[0][0] == "einzug" and lage.pp.einzuege() == []
    lage.uhr.vor = timedelta(minutes=20)
    lage.takt()
    assert lage.zahlungen()[0][0] == "abgebrochen" and lage.pp.einzuege() == []


# -------------------------------------------------------- Schalter und Fassung

def test_die_seite_erfaehrt_den_schalter(lage):
    from app.db.session import SessionLocal
    from app.services import paypal_service, shop_service

    def an():
        return sa.zeilen(lage.a.engine, "SELECT an FROM zahlweg")[0]["an"]

    lage.takt()
    assert an() == 1
    with SessionLocal() as db:
        shop_service.setze_takt(db, False)       # ohne Shop-Takt schaltet niemand frei
    lage.takt()
    assert an() == 0
    with SessionLocal() as db:
        shop_service.setze_takt(db, True)
    lage.takt()
    assert an() == 1
    with SessionLocal() as db:
        paypal_service.loesche_zugang(db)        # auch dann noch einmal melden
    lage.takt()
    assert an() == 0


def test_ausgeschaltet_wird_nichts_mehr_eingezogen_begonnenes_schon(lage):
    from app.db.session import SessionLocal
    from app.services import paypal_service

    lage.bestelle()
    lage.klicke()
    lage.bestelle(ZWEITE)
    lage.klicke(ZWEITE, vorgang="f" * 32)
    erste, zweite = list(lage.pp.orders)
    lage.pp.bestaetige(erste)
    lage.pp.nachher["einzug"] = [TimeoutError()]
    lage.kehre_zurueck()
    lage.pp.bestaetige(zweite)
    with SessionLocal() as db:
        paypal_service.schalte(db, False, lage.a.user_id)
    lage.uhr.vor = timedelta(minutes=2)
    lage.takt()
    assert _beleg().bezahlt_am is not None and _beleg(ZWEITE).bezahlt_am is None
    assert len(lage.pp.einzuege()) == 1


def test_eine_bestellung_unter_alten_agb_bleibt_beim_link(lage):
    lage.bestelle(fassung="2026-12-24")
    lage.klicke()
    assert lage.antwort()[0] == "stoerung" and lage.pp.orders == {}


def test_beide_seiten_kennen_dieselben_fassungen_und_zustaende():
    from app.services import paypal_service, zahlung_takt_service

    text = (WURZEL / "spielerseite" / "zahlung.py").read_text(encoding="utf-8")
    liste = re.search(r"FASSUNGEN_NUR_LINK = frozenset\(\{([^}]*)\}\)", text)
    assert set(re.findall(r'"([0-9-]+)"', liste.group(1))) == paypal_service.FASSUNGEN_NUR_LINK
    ansichten = set(re.findall(r'^    "([a-z]+)": dict\(', text, re.M))
    assert set(zahlung_takt_service.SEITENWORT.values()) - {"bereit"} <= ansichten


def test_ohne_paypal_fragt_der_takt_nichts(aufbau, monkeypatch, tmp_path):  # noqa: F811
    from app.services import spielerseite_db_service as sdb
    from app.services import zahlung_takt_service

    zugang = tmp_path / "zugang"
    zugang.write_text("probe", encoding="utf-8")
    monkeypatch.setattr(sdb, "pfad_zugang", lambda: zugang)

    def nie(*_a, **_k):
        raise AssertionError("fragt die Datenbank der Seite")

    monkeypatch.setattr(sdb, "lies", nie)
    assert zahlung_takt_service.takt()["stoerung"] == ""


def test_fehlen_die_tabellen_der_seite_noch_laeuft_der_rest(lage):
    """Nach einem Update startet der Manager vor der Seite - sie legt die Tabellen erst an."""
    lage.bestelle()
    lage.klicke()
    lage.pp.bestaetige()
    with lage.a.engine.begin() as v:
        for tabelle in ("zahlungen", "zahlwuensche", "zahlweg"):
            v.exec_driver_sql("DROP TABLE " + tabelle)
    lage.uhr.vor = timedelta(seconds=61)
    bericht = lage.takt()
    assert bericht["stoerung"] and _beleg().bezahlt_am is not None


def test_die_kappe_je_bestellung(lage):
    from app.services import zahlung_takt_service

    lage.bestelle()
    for i in range(zahlung_takt_service.JE_BESTELLUNG + 5):
        lage.uhr.vor = timedelta(seconds=11 * i)
        lage.klicke()
    # Jeder Klick kostet hoechstens einen Aufruf, dazu der Takt je Minute.
    assert lage.antwort()[0] == "stoerung"
    assert lage.pp.arten().count("lesen") <= zahlung_takt_service.JE_BESTELLUNG + 4


@pytest.mark.parametrize("rueckweg", [
    "http://seite.beispiel.invalid/shop/zahlung?v=" + VORGANG,
    "https://seite.beispiel.invalid/anderswo?v=" + VORGANG,
    "https://a.invalid/shop/zahlung?v=" + VORGANG + "&x=1"])
def test_nur_ein_richtiger_rueckweg(lage, rueckweg):
    lage.bestelle()
    lage.klicke(rueckweg=rueckweg)
    assert lage.antwort()[0] == "stoerung" and lage.pp.orders == {}


def test_ein_fremder_link_geht_nie_an_die_seite(lage):
    import json

    lage.pp.vorher["anlegen"] = [(200, json.dumps({"id": "5O190127TN364715T", "links": [
        {"rel": "payer-action", "href": "https://www.paypal.com.boese.invalid/checkoutnow?token=5O190127TN"}
    ]}).encode())]
    lage.bestelle()
    lage.klicke()
    assert lage.antwort() == ("stoerung", "")


# ---------------------------------------------------------------- Mails und Seiten

def test_von_hand_bestaetigt_steht_so_in_der_meldung(lage):
    """Eine Checkout-Bestellung, die der Betreiber selbst bestaetigt, meldet nicht "PayPal"."""
    from test_shop_takt import _bezahlt

    lage.bestelle()
    _takt()
    assert lage.titel() == []
    _bezahlt(lage.a)
    _takt()
    assert lage.titel()[0] == "Zahlung bestätigt: " + NUMMER


def test_die_eingangsmail_nennt_den_passenden_weg(lage):
    lage.bestelle()
    lage.bestelle(ZWEITE, fassung="2026-12-24")
    _takt()
    from test_shop_takt import _text

    texte = {str(m["Subject"]): _text(m) for m in lage.a.mails}
    neu = texte["Deine Bestellung " + NUMMER + " ist eingegangen"]
    alt = texte["Deine Bestellung " + ZWEITE + " ist eingegangen"]
    assert "Mit PayPal bezahlen" in neu and "paypal.me" not in neu
    assert "https://paypal.me/Probe/5EUR" in alt and "in die\nMitteilung" in alt
    assert "{" not in neu + alt
    # Gemeldet wird vor der Zahlung nur, was der Betreiber von Hand pruefen muss.
    assert lage.titel() == ["Neue Bestellung " + ZWEITE]


def test_die_seiten_zeigen_den_weg_und_das_geheimnis_nie(lage, client, monkeypatch):
    from app.services import anmeldung_service
    from test_shop_seiten import _anmelden

    monkeypatch.setattr(anmeldung_service, "ist_vor_ort", lambda anfrage: True)
    _anmelden(client, "super_admin", "chefin")
    lage.bestelle(preis=400)
    lage.klicke()
    seite = client.get("/shop").text
    assert GEHEIMNIS not in seite and "PayPal Checkout" in seite and CLIENT in seite
    liste = client.get("/bestellungen").text
    assert "Zahlung zulassen" in liste and "Weicht vom Sortiment ab" in liste
    kopf = {"origin": "http://testserver"}
    client.post("/bestellungen/zahlung-zulassen", data={"nummer": NUMMER}, headers=kopf)
    lage.uhr.vor = timedelta(seconds=30)
    lage.klicke()
    lage.pp.bestaetige()
    lage.kehre_zurueck()
    _takt()
    liste = client.get("/bestellungen?alle=1").text
    assert lage.pp.einzuege()[0]["id"] in liste and "freigeschaltet" in liste


def test_zugang_erst_pruefen_dann_einschalten(aufbau, monkeypatch):  # noqa: F811
    from app.db.session import SessionLocal
    from app.services import paypal_service as ps

    pp = PayPal(monkeypatch)
    with SessionLocal() as db:
        with pytest.raises(ps.PayPalFehler):
            ps.setze_zugang(db, CLIENT, "")
        with pytest.raises(ps.PayPalFehler):
            ps.setze_zugang(db, "zu kurz", GEHEIMNIS)
        ps.setze_zugang(db, CLIENT, GEHEIMNIS[:-1] + "X")
        with pytest.raises(ps.PayPalFehler):
            ps.schalte(db, True, aufbau.user_id)
        with pytest.raises(ps.PayPalFehler, match="nicht an"):
            ps.pruefe_zugang(db)
        ps.setze_zugang(db, CLIENT, GEHEIMNIS)
        ps.pruefe_zugang(db)
        ps.schalte(db, True, aufbau.user_id)
        assert ps.ist_an(db) and pp.einzuege() == []
        ps.setze_zugang(db, CLIENT, "")          # Geheimnis bleibt, Pruefung und Schalter nicht
        assert ps.eingerichtet(db) and not ps.ist_an(db)
        assert not ps.einstellungen(db)["geprueft_am"]


@pytest.mark.parametrize("wert,cent,passt", [
    ("5.00", 500, True), ("5", 500, True), ("5.5", 550, True), ("5.05", 505, True),
    ("5.005", 500, False), ("-5.00", 500, False), ("5,00", 500, False), ("", 0, False),
    ("50.00", 500, False)])
def test_betraege(wert, cent, passt):
    from app.services import paypal_service as ps

    assert ps.ist_betrag({"currency_code": "EUR", "value": wert}, cent) is passt
    assert not ps.ist_betrag({"currency_code": "USD", "value": wert}, cent)
