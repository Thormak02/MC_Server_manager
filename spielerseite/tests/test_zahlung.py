"""Bezahlen über PayPal Checkout auf der Seite: der Wunsch, die Warteseite, die Rückkehr.

Die Seite spricht nie mit PayPal; was der Manager antwortet, legen die Proben in ``zahlungen``.
"""
from __future__ import annotations

import re
from datetime import timedelta

import pytest

from spielerseite import shop as S
from spielerseite import zahlung as Z
from spielerseite.tests.hilfen import SPIELER_A, SPIELER_B, START, naiv, sende, verknuepfe
from spielerseite.tests.shophilfen import FASSUNG, PAYPAL, bestellung, stand
from spielerseite.tests.test_gastkauf import _bestelle, _laden

NUMMER = "FM-ABCDEFGH"
LINK = "https://www.paypal.com/checkoutnow?token=5O190127TN364715T"
KNOPF = 'action="/shop/zahlen"'


def _shop(tmp_path, monkeypatch, *, an: int = 1, fassung: str = FASSUNG, spieler: str = SPIELER_A):
    a = _laden(tmp_path, monkeypatch)
    a.quelle.eigen.lege("zahlweg", dict(schluessel="shop", an=an, geaendert_am=naiv(START)))
    a.quelle.eigen.lege("bestellungen", bestellung(NUMMER, spieler, fassung=fassung))
    verknuepfe(a, SPIELER_A)
    return a


def _wunsch(a):
    [zeile] = a.quelle.eigen.zeilen("zahlwuensche")
    return zeile


def _antworte(a, zustand: str, link: str = "") -> None:
    """Wie der Manager: auf GENAU diesen Klick."""
    wunsch = _wunsch(a)
    a.quelle.eigen.entferne("zahlungen", wunsch["nummer"])
    a.quelle.eigen.lege("zahlungen", dict(
        nummer=wunsch["nummer"], zustand=zustand, link=link, wunsch_am=wunsch["angefragt_am"],
        geaendert_am=wunsch["angefragt_am"]))


def _zahle(a) -> str:
    antwort = sende(a.client, "/shop/zahlen", {"nummer": NUMMER})
    assert antwort.status_code == 303
    return antwort.headers["location"]


def _weiter(html: str) -> list[str]:
    return re.findall(r'<meta http-equiv="refresh" content="([^"]+)">', html)


# --- Der Klick ------------------------------------------------------------------------------------

def test_der_klick_stellt_den_wunsch_ein_und_nennt_keine_bestellnummer(tmp_path, monkeypatch):
    a = _shop(tmp_path, monkeypatch)
    ziel = _zahle(a)
    wunsch = _wunsch(a)
    assert re.fullmatch(r"/shop/zahlung\?v=[0-9a-f]{32}", ziel)
    assert wunsch["nummer"] == NUMMER and ziel.endswith(wunsch["vorgang"])
    # Mit der Nummer lässt sich ohne Anmeldung widerrufen: Sie steht in keiner Adresse.
    assert NUMMER not in ziel + wunsch["rueckweg"]
    assert wunsch["rueckweg"] == a.einstellungen.herkunft + ziel
    html = a.client.get(ziel).text
    assert "PayPal wird vorbereitet" in html and _weiter(html) == ["2"]


def test_nach_der_bestellung_geht_es_gleich_zur_zahlung(tmp_path, monkeypatch):
    a = _shop(tmp_path, monkeypatch)
    antwort, uebersicht = _bestelle(a, a.client)
    assert "geht es direkt dorthin" in uebersicht.text
    assert antwort.headers["location"].startswith("/shop/zahlung?v=")
    neu = [b["nummer"] for b in a.quelle.eigen.zeilen("bestellungen") if b["nummer"] != NUMMER]
    assert _wunsch(a)["nummer"] == neu[0]


@pytest.mark.parametrize("an, fassung", [(0, FASSUNG), (1, "2026-12-24"), (1, "2026-11-30")])
def test_ohne_checkout_bleibt_der_link(tmp_path, monkeypatch, an, fassung):
    """Der Schalter ist aus, oder die AGB der Bestellung kennen nur den Link."""
    a = _shop(tmp_path, monkeypatch, an=an, fassung=fassung)
    assert _zahle(a) == "/shop/bestellungen"
    assert a.quelle.eigen.zeilen("zahlwuensche") == []
    html = a.client.get("/shop/bestellungen").text
    assert PAYPAL in html and KNOPF not in html and "in die Mitteilung" in html


def test_mit_checkout_kein_link_daneben(tmp_path, monkeypatch):
    """Zwei Wege nebeneinander hieße: Jemand zahlt doppelt."""
    a = _shop(tmp_path, monkeypatch)
    html = a.client.get("/shop/bestellungen").text
    assert KNOPF in html and "paypal.me" not in html and "in die Mitteilung" not in html


def test_nur_die_eigene_unbezahlte_bestellung(tmp_path, monkeypatch):
    a = _shop(tmp_path, monkeypatch, spieler=SPIELER_B)
    assert _zahle(a) == "/shop/bestellungen" and a.quelle.eigen.zeilen("zahlwuensche") == []
    b = _shop(tmp_path / "zwei", monkeypatch)
    for zustand in ("bezahlt",):
        b.quelle.eigen.lege("bestellstand", stand(NUMMER, zustand))
        assert _zahle(b) == "/shop/bestellungen"
    assert b.quelle.eigen.zeilen("zahlwuensche") == []


def test_unfug_im_feld_nummer(tmp_path, monkeypatch):
    a = _shop(tmp_path, monkeypatch)
    for unfug in ("", "FM-1", "' OR 1=1 --", NUMMER + "X"):
        assert sende(a.client, "/shop/zahlen", {"nummer": unfug}).headers[
            "location"] == "/shop/bestellungen"
    assert a.quelle.eigen.zeilen("zahlwuensche") == []


def test_klicks_kurz_hintereinander_sind_einer(tmp_path, monkeypatch):
    a = _shop(tmp_path, monkeypatch)
    ziel, zuerst = _zahle(a), _wunsch(a)
    a.uhr.vor(seconds=5)
    assert _zahle(a) == ziel and _wunsch(a) == zuerst
    a.uhr.vor(seconds=10)
    assert _zahle(a) == ziel and _wunsch(a)["angefragt_am"] != zuerst["angefragt_am"]


# --- Die Warteseite -------------------------------------------------------------------------------

def test_weiter_zu_paypal_nur_kurz_nach_dem_klick_von_selbst(tmp_path, monkeypatch):
    a = _shop(tmp_path, monkeypatch)
    ziel = _zahle(a)
    _antworte(a, "bereit", LINK)
    antwort = a.client.get(ziel)
    # Aus der Seite heraus und nie mit 303: form-action 'self' gilt auch für Umleitungen.
    assert antwort.status_code == 200 and _weiter(antwort.text) == ["0;url=" + LINK]
    assert 'href="' + LINK + '"' in antwort.text
    a.uhr.vor(seconds=41)                         # "Zurück" von PayPal
    html = a.client.get(ziel).text
    assert _weiter(html) == [] and 'href="' + LINK + '"' in html


@pytest.mark.parametrize("fremd", [
    "https://www.paypal.com.boese.example/checkoutnow?token=5O190127TN364715T",
    "https://boese.example/", "javascript:alert(1)", LINK + "&x=1", ""])
def test_ein_fremder_link_kommt_nie_auf_die_seite(tmp_path, monkeypatch, fremd):
    a = _shop(tmp_path, monkeypatch)
    ziel = _zahle(a)
    _antworte(a, "bereit", fremd)
    html = a.client.get(ziel).text
    assert _weiter(html) == [] and "gerade nicht erreichbar" in html
    assert "boese" not in html and "javascript:" not in html


def test_antwortet_niemand_endet_das_warten(tmp_path, monkeypatch):
    a = _shop(tmp_path, monkeypatch)
    ziel = _zahle(a)
    a.uhr.vor(seconds=61)
    html = a.client.get(ziel).text
    assert _weiter(html) == [] and "gerade nicht erreichbar" in html and KNOPF in html


def test_eine_alte_antwort_gilt_nicht_fuer_den_neuen_klick(tmp_path, monkeypatch):
    a = _shop(tmp_path, monkeypatch)
    ziel = _zahle(a)
    _antworte(a, "abgelehnt")
    assert "abgelehnt" in a.client.get(ziel).text
    a.uhr.vor(seconds=11)
    _zahle(a)
    assert "PayPal wird vorbereitet" in a.client.get(ziel).text


def test_rueckkehr_wird_einmal_gemerkt_und_die_adresse_sauber(tmp_path, monkeypatch):
    a = _shop(tmp_path, monkeypatch)
    ziel = _zahle(a)
    _antworte(a, "bereit", LINK)
    a.uhr.vor(seconds=30)
    antwort = a.client.get(ziel + "&zurueck=1&token=5O190127TN364715T&PayerID=QYR5Z8XDVJNXQ")
    assert antwort.status_code == 303 and antwort.headers["location"] == ziel
    gemerkt = _wunsch(a)["rueckkehr_am"]
    assert gemerkt is not None
    html = a.client.get(ziel).text
    assert "Wir prüfen deine Zahlung" in html and _weiter(html) == ["2"] and LINK not in html
    a.uhr.vor(seconds=20)
    a.client.get(ziel + "&zurueck=1")
    assert _wunsch(a)["rueckkehr_am"] == gemerkt
    a.uhr.vor(seconds=61)
    html = a.client.get(ziel).text
    assert "Noch nicht bezahlt" in html and KNOPF in html and _weiter(html) == []


def test_abbruch_fuehrt_zu_den_bestellungen(tmp_path, monkeypatch):
    a = _shop(tmp_path, monkeypatch)
    ziel = _zahle(a)
    assert a.client.get(ziel + "&abbruch=1").headers["location"] == "/shop/bestellungen"
    assert _wunsch(a)["rueckkehr_am"] is None


@pytest.mark.parametrize("antwort, zustand, satz, knopf", [
    ("bezahlt", "", "Zahlung angekommen", False),
    ("bereit", "bezahlt", "Zahlung angekommen", False),
    ("", "freigeschaltet", "Zahlung angekommen", False),
    ("pruefung", "", "nicht noch einmal bezahlen", False),
    ("klaerung", "", "nicht noch einmal bezahlen", False),
    ("klaerung", "storniert", "nicht noch einmal bezahlen", False),
    ("bezahlt", "storniert", "ist storniert", False),
    ("bereit", "storniert", "ist storniert", False),
    ("gesperrt", "", "Bitte bezahle noch nicht", False),
    ("abgelehnt", "", "nichts abgebucht", True),
    ("abgelaufen", "", "nichts abgebucht", True),
    ("stoerung", "", "zahle bitte nicht noch einmal", True),
    ("etwas_neues", "", "zahle bitte nicht noch einmal", True)])
def test_was_der_kaeufer_liest(tmp_path, monkeypatch, antwort, zustand, satz, knopf):
    a = _shop(tmp_path, monkeypatch)
    ziel = _zahle(a)
    if antwort:
        _antworte(a, antwort, LINK if antwort == "bereit" else "")
    if zustand:
        a.quelle.eigen.lege("bestellstand", stand(NUMMER, zustand))
    html = a.client.get(ziel).text
    assert satz in html and (KNOPF in html) is knopf and _weiter(html) == []


def test_fremde_sehen_den_vorgang_nicht(tmp_path, monkeypatch):
    a = _shop(tmp_path, monkeypatch)
    ziel = _zahle(a)
    fremd = a.neuer_client("10.0.0.9")
    assert fremd.get(ziel).headers["location"].startswith("/anmelden")
    verknuepfe(a, SPIELER_B, fremd, "BCDFGHJK")
    antwort = fremd.get(ziel + "&zurueck=1")
    assert antwort.status_code == 404 and NUMMER not in antwort.text
    assert _wunsch(a)["rueckkehr_am"] is None
    for unfug in ("", "x", "0" * 32):
        assert a.client.get("/shop/zahlung?v=" + unfug).status_code == 404


# --- Aufräumen und Datenschutz ---------------------------------------------------------------------

def test_zahlwuensche_gehen_nach_sieben_tagen(tmp_path, monkeypatch):
    a = _shop(tmp_path, monkeypatch)
    _zahle(a)
    a.uhr.vor(days=6, hours=23)
    assert Z.raeume_auf(a.quelle, a.uhr) == 0
    a.uhr.vor(hours=2)
    assert Z.raeume_auf(a.quelle, a.uhr) == 1 and Z.AUFBEWAHRUNG == timedelta(days=7)


def test_der_datenschutz_nennt_den_weg_der_gilt(tmp_path, monkeypatch):
    a = _shop(tmp_path, monkeypatch)
    html = " ".join(a.client.get("/datenschutz").text.split())
    assert "meldet der Betreiber die Zahlung bei PayPal" in html and "höchstens 7 Tage" in html
    assert "zeigt nur einen Link" not in html
    b = _shop(tmp_path / "zwei", monkeypatch, an=0)
    html = " ".join(b.client.get("/datenschutz").text.split())
    assert "zeigt nur einen Link" in html and "meldet der Betreiber die Zahlung" not in html


def test_die_freigegebene_fassung_vom_25_12_kennt_checkout():
    assert Z.kennt_checkout("2026-12-25") and not Z.kennt_checkout("2026-12-24")
    assert not Z.kennt_checkout("") and not Z.kennt_checkout(None)


def test_link_muster_und_nummern():
    assert Z.MUSTER_LINK.fullmatch(LINK)
    assert S.pruefe_nummer(NUMMER) == NUMMER
