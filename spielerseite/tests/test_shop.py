"""Der Shop ohne Abo auf der Seite: Öffnung, Sortiment, Bestellstrecke, Riegel des Satzes,
eigene Bestellungen, QR-Bild, Aufräumen - und die Tafeln über die eigenen Tabellen.

Die Riegel des Anlegesatzes werden am SATZ geprüft (gegen das echte SQLite des eigenen
Schemas), je einer aus einem gültigen Ausgangszustand: Die Route fragt vorher
``pruefe_offen``, und ein Riegel, den schon die Route abfängt, wäre über die Route
unprüfbar (Notiz doppelter-riegel-verdeckt-sich).
"""
from __future__ import annotations

import hashlib
import hmac
import json
import re
from urllib.parse import quote
from datetime import datetime, timedelta, timezone
from pathlib import Path

import pytest

from spielerseite import eigene_tabellen as ET
from spielerseite import namen as N
from spielerseite import rechtstexte as RT
from spielerseite import schema
from spielerseite import shop as S
from spielerseite.datenbank import SATZ_NICHT_ERREICHBAR, DatenFehler, Doppelt
from spielerseite.sicherheit import HOECHSTER_KOERPER
from spielerseite.main import create_app
from spielerseite.tests.hilfen import (ADRESSE, PROBE_SCHLUESSEL, SPIELER_A, SPIELER_B, START,
                                       Attrappe, Uhr, baue, hinweise, naiv, sende,
                                       sql_konstanten, verknuepfe)
from spielerseite.tests.hilfen import einstellungen as probe_einstellungen
from spielerseite.tests.probenbank import EigenesSchema, Probenbank
from spielerseite.tests.shophilfen import (AT, EINSTELLUNGEN, FASSUNG, MAIL, PAYPAL, SORTIMENT,
                                           artikel, bestellung, gib_frei, offener_shop,
                                           rechtsordner, stand, tafel)

SPIELER_C = "33333333-cccc-4ccc-8ccc-333333333333"
PRIVAT_GET = ["/shop/bestellen", "/shop/bestellen?artikel=gold10", "/shop/bestellungen"]
PRIVAT_POST = ["/shop/bestellen", "/shop/uebersicht", "/shop/bestellt"]


# Die Nummer und der Stand, die eine Übersicht mitschickt. STAND ist geaendert_am der
# Probenartikel (naiv(START)) in der Form des Feldes - hier als Text, nicht gerechnet.
NUMMER = "FM-ABCDEFGH"
STAND = "2026-03-10 14:30:00.000"
# Die Ausgabezeit einer Übersicht zur Zeit START: ganze Sekunden UTC, als Text.
AUSGABE = "1773153000"


def _zeichen(nummer: str, ausgabe: str, ich: str = SPIELER_A,
             schluessel: bytes = PROBE_SCHLUESSEL) -> str:
    """Das Zeichen einer Nummer, wie der Vertrag es beschreibt - hier selbst gerechnet,
    nicht über shop.nummernzeichen (Notiz erwartung-aus-dem-gepruefen)."""
    return hmac.new(schluessel, (ich + "|" + nummer + "|" + ausgabe).encode("utf-8"),
                    hashlib.sha256).hexdigest()


def _bestellt_daten(**anders: str) -> dict[str, str]:
    daten = {"artikel": "gold10", "preis": "1000", "betrag": "", "empfaenger_name": "",
             "mail": MAIL, "empfaenger": SPIELER_A, "fassung": FASSUNG, "kenntnis": "ja",
             "beginn": "ja", "erloeschen": "ja", "volljaehrig": "ja", "nummer": NUMMER,
             "stand": STAND, "ausgabe": AUSGABE}
    daten.update(anders)
    # Ohne eigenes Zeichen: das gültige für A, Nummer und Ausgabezeit der Daten.
    daten.setdefault("zeichen", _zeichen(daten["nummer"], daten["ausgabe"]))
    return daten


def _bestellungen(a) -> list[dict]:
    return a.quelle.eigen.zeilen("bestellungen")


# --- Öffnung: EINE Funktion ----------------------------------------------------------------

def _zeile(**anders):
    return {**EINSTELLUNGEN, **anders}


def test_offen_nur_wenn_alles_gilt(tmp_path, monkeypatch):
    ordner = rechtsordner(tmp_path)
    gib_frei(monkeypatch, ordner)
    offen = S.pruefe_offen(_zeile(), ordner)
    assert (offen.offen, offen.grund, offen.fassung, offen.paypal) == (True, "", FASSUNG,
                                                                         "ProbeKasse")


@pytest.mark.parametrize("anders, grund", [
    ({"offen": 0}, "geschlossen"),
    ({"fassung": ""}, "fassung"),
    ({"fassung": "2027-01-01"}, "fassung"),               # nicht in der Tafel
    ({"fassung": "entwurf"}, "fassung"),
    ({"postfach_bereit": 0}, "einrichtung"),
    ({"paypal_link": ""}, "einrichtung"),
    ({"paypal_link": "http://paypal.me/ProbeKasse"}, "einrichtung"),
    ({"paypal_link": "javascript:alert(1)"}, "einrichtung"),
    ({"paypal_link": "https://paypal.me/Probe-Kasse"}, "einrichtung"),
    ({"paypal_link": "https://paypal.me/ProbeKasse/5EUR"}, "einrichtung"),
    ({"paypal_link": "https://paypal.me.boese.probe/ProbeKasse"}, "einrichtung"),
    ({"paypal_link": "https://www.paypal.com/ProbeKasse"}, "einrichtung"),
    ({"paypal_link": " https://paypal.me/ProbeKasse"}, "einrichtung"),
    ({"betreiber_name": ""}, "einrichtung"),
    ({"betreiber_anschrift": "  "}, "einrichtung"),
    ({"betreiber_mail": ""}, "einrichtung"),
], ids=["schalter", "ohne-fassung", "fassung-nicht-freigegeben", "entwurf", "postfach",
        "ohne-link", "http", "javascript", "strich-im-namen", "mit-betrag", "fremder-rechner",
        "paypal-ohne-paypalme", "leerzeichen", "ohne-name", "ohne-anschrift", "ohne-mail"])
def test_jede_bedingung_schliesst_allein(tmp_path, monkeypatch, anders, grund):
    ordner = rechtsordner(tmp_path)
    gib_frei(monkeypatch, ordner)
    zu = S.pruefe_offen(_zeile(**anders), ordner)
    assert (zu.offen, zu.grund) == (False, grund)
    assert zu.satz and "fassung" not in zu.satz.lower()     # ohne Innereien


def test_beide_formen_des_paypal_links_gelten():
    assert S.paypal_name("https://paypal.me/ProbeKasse") == "ProbeKasse"
    assert S.paypal_name("https://www.paypal.com/paypalme/ProbeKasse") == "ProbeKasse"
    assert S.zahllink("ProbeKasse", 1050) == "https://paypal.me/ProbeKasse/10.50EUR"
    assert S.zahllink("ProbeKasse", 1000) == "https://paypal.me/ProbeKasse/10EUR"
    assert S.zahllink("ProbeKasse", 1005) == "https://paypal.me/ProbeKasse/10.05EUR"
    with pytest.raises(ValueError):
        S.zahllink("Probe/Kasse", 100)


def test_ohne_zeile_ist_der_shop_nicht_eingerichtet(tmp_path):
    zu = S.pruefe_offen(None, tmp_path)
    assert (zu.offen, zu.grund) == (False, "nicht_eingerichtet")


@pytest.mark.parametrize("verderben", ["datei_geaendert", "datei_zu_viel", "datei_fehlt",
                                       "ordner_fehlt"])
def test_eine_veraenderte_fassung_gilt_nicht(tmp_path, monkeypatch, verderben):
    ordner = rechtsordner(tmp_path)
    gib_frei(monkeypatch, ordner)
    assert RT.fassung_gilt(FASSUNG, ordner)                   # Gegenrichtung
    fassung = ordner / FASSUNG
    if verderben == "datei_geaendert":
        (fassung / "agb.txt").write_text("anders", encoding="utf-8")
    elif verderben == "datei_zu_viel":
        (fassung / "notiz.txt").write_text("x", encoding="utf-8")
    elif verderben == "datei_fehlt":
        (fassung / "widerruf.txt").unlink()
    else:
        for datei in fassung.iterdir():
            datei.unlink()
        fassung.rmdir()
    assert not RT.fassung_gilt(FASSUNG, ordner)
    assert S.pruefe_offen(_zeile(), ordner).grund == "fassung"


def test_freigegeben_ist_genau_die_fassung_vom_30_11_2026():
    """Vertrag 7: Freigegeben sind genau diese Fassungen, und sie gelten mit den echten
    Dateien. Eine weitere Freigabe ändert diese Probe."""
    assert set(RT.FREIGEGEBEN) == {"2026-11-30", "2026-12-04"}
    for fassung in RT.FREIGEGEBEN:
        assert RT.fassung_gilt(fassung, Path(RT.__file__).resolve().parent / "recht")


def test_entwurf_und_ausbruch_gelten_nie_auch_mit_tafel(tmp_path, monkeypatch):
    ordner = rechtsordner(tmp_path)
    for name in ("entwurf", "..", "../recht/" + FASSUNG, "Gross"):
        monkeypatch.setattr(RT, "FREIGEGEBEN", {name: {d: "0" * 64 for d in RT.DATEIEN}})
        assert not RT.fassung_gilt(name, ordner), name


# --- /shop öffentlich -------------------------------------------------------------------------

@pytest.mark.parametrize("ohne", ["zeile", "sortiment"])
def test_leerer_shop_ist_nicht_eingerichtet(tmp_path, monkeypatch, ohne):
    a = offener_shop(tmp_path, monkeypatch, sortiment=[]) if ohne == "sortiment" else baue()
    html = a.client.get("/shop").text
    assert "Der Shop ist noch nicht eingerichtet." in html
    assert "/shop/bestellen" not in html


def test_offener_shop_zeigt_sortiment_preise_und_knopf(tmp_path, monkeypatch):
    weg = artikel("alt", name="Abgelegt", aktiv=0, reihenfolge=0)
    a = offener_shop(tmp_path, monkeypatch, sortiment=SORTIMENT + [weg])
    html = a.client.get("/shop").text
    assert "Abgelegt" not in html
    # Nach reihenfolge, mit Preis in Euro, Laufzeit und dem Satz zur Umsatzsteuer.
    namen = re.findall(r"<h3>([^<]+)</h3>", html)
    # Je Art eine Gruppe; darin nach reihenfolge.
    assert re.findall(r'<h2 id="art-[a-z]+">([^<]+)</h2>', html) == [
        "Goldmark", "Mitgliedschaft", "Gutscheine", "Kaffeekasse"]
    assert namen == ["Goldmark gold10", "Förderer", "Gutschein", "Kaffeekasse"]
    assert "10,00 €" in html and "10,50 €" in html and "1,00 € bis 100,00 €" in html
    assert "Endet von selbst nach 30 Tagen – kein Abo." in html
    assert "Gemäß § 19 UStG wird keine Umsatzsteuer berechnet." in html
    assert html.count('href="/shop/bestellen?artikel=') == 4
    assert "Spende" not in html


def test_unbekannte_art_faellt_nicht_still_aus_dem_shop(tmp_path, monkeypatch):
    neu = artikel("neu", art="kuerzlich", name="Etwas Neues", reihenfolge=9)
    html = offener_shop(tmp_path, monkeypatch, sortiment=SORTIMENT + [neu]).client.get("/shop").text
    assert "<h3>Etwas Neues</h3>" in html


def test_geschlossener_shop_ohne_knopf_mit_satz(tmp_path, monkeypatch):
    a = offener_shop(tmp_path, monkeypatch, einstellungen={"offen": 0})
    html = a.client.get("/shop").text
    assert "/shop/bestellen" not in html
    assert S.SAETZE_ZU["geschlossen"] in html


def test_ohne_freigabe_kein_knopf(tmp_path, monkeypatch):
    a = offener_shop(tmp_path, monkeypatch)
    monkeypatch.setattr(RT, "FREIGEGEBEN", {})
    html = a.client.get("/shop").text
    assert "/shop/bestellen" not in html and S.SAETZE_ZU["fassung"] in html


def test_inhalt_aus_der_tabelle_erscheint_maskiert(tmp_path, monkeypatch):
    a = offener_shop(tmp_path, monkeypatch, sortiment=[
        artikel("x", name="<script>alert(1)</script>", inhalt="<b>fett</b>")])
    html = a.client.get("/shop").text
    assert "<script>alert" not in html and "&lt;script&gt;" in html
    assert "<b>fett</b>" not in html and "&lt;b&gt;fett&lt;/b&gt;" in html


def test_shop_ohne_datenbank_zeigt_einen_satz(tmp_path, monkeypatch):
    a = offener_shop(tmp_path, monkeypatch)
    a.quelle.eigen_fehler_bei[S.EIGEN_SORTIMENT] = DatenFehler(SATZ_NICHT_ERREICHBAR, "Probe")
    antwort = a.client.get("/shop")
    assert antwort.status_code == 200
    assert hinweise(antwort.text) == [SATZ_NICHT_ERREICHBAR]


def test_shop_geht_durch_den_zwischenspeicher(tmp_path, monkeypatch):
    a = offener_shop(tmp_path, monkeypatch, zwischenspeicher_sekunden=60)
    a.client.get("/shop")
    a.client.get("/shop")
    gelesen = [z for z in a.quelle.aufrufe if z[0] == "frage_eigen" and z[1] == S.EIGEN_SORTIMENT]
    assert len(gelesen) == 1


# --- Kostenbalken -------------------------------------------------------------------------------

def _balken(html: str) -> str | None:
    treffer = re.search(r'<meter id="kosten" min="0" max="100" value="(\d+)">', html)
    return treffer.group(1) if treffer else None


def test_kostenbalken_zaehlt_nur_bezahltes_dieses_monats_in_berlin(tmp_path, monkeypatch):
    # Monatskosten 20 EUR. März in Berlin beginnt am 28.02. um 23:00 UTC.
    a = offener_shop(tmp_path, monkeypatch)
    eigen = a.quelle.eigen
    maerz = datetime(2026, 2, 28, 23, 0, tzinfo=timezone.utc)
    faelle = [("FM-A", 500, "bezahlt", maerz),                         # zählt (00:00 Berlin)
              ("FM-B", 300, "freigeschaltet", START),                  # zählt
              ("FM-C", 700, "bezahlt", maerz - timedelta(milliseconds=1)),  # Februar
              ("FM-D", 900, "storniert", START),                       # storniert
              ("FM-E", 900, "eingegangen", None),                      # nicht bezahlt
              ("FM-F", 900, "bezahlt", datetime(2026, 3, 31, 22, 0, tzinfo=timezone.utc))]  # April
    for nummer, preis, zustand, bezahlt in faelle:
        eigen.lege("bestellungen", bestellung(nummer, SPIELER_A, preis_cent=preis))
        eigen.lege("bestellstand", stand(nummer, zustand, bezahlt=bezahlt))
    # 800 von 2000 Cent = 40 Prozent.
    assert _balken(a.client.get("/shop").text) == "40"


def test_kostenbalken_gekappt_und_ohne_kosten_keiner(tmp_path, monkeypatch):
    a = offener_shop(tmp_path, monkeypatch, zwischenspeicher_sekunden=0)
    a.quelle.eigen.lege("bestellungen", bestellung("FM-A", SPIELER_A, preis_cent=99999))
    a.quelle.eigen.lege("bestellstand", stand("FM-A", "bezahlt", bezahlt=START))
    assert _balken(a.client.get("/shop").text) == "100"
    b = offener_shop(tmp_path / "zwei", monkeypatch, einstellungen={"monatskosten_cent": 0})
    assert _balken(b.client.get("/shop").text) is None


def test_monatsgrenzen_an_beiden_seiten_von_mitternacht():
    zone = baue().einstellungen.zone
    vor = datetime(2026, 2, 28, 22, 59, 59, 999000, tzinfo=timezone.utc)   # 23:59 Berlin
    nach = datetime(2026, 2, 28, 23, 0, tzinfo=timezone.utc)                # 00:00 Berlin
    assert S.monatsgrenzen(vor, zone) == (datetime(2026, 1, 31, 23, 0),
                                          datetime(2026, 2, 28, 23, 0))
    assert S.monatsgrenzen(nach, zone) == (datetime(2026, 2, 28, 23, 0),
                                           datetime(2026, 3, 31, 22, 0))
    # Dezember -> Januar des Folgejahres.
    dezember = datetime(2026, 12, 15, tzinfo=timezone.utc)
    assert S.monatsgrenzen(dezember, zone) == (datetime(2026, 11, 30, 23, 0),
                                               datetime(2026, 12, 31, 23, 0))


# --- private Seiten ohne Sitzung -----------------------------------------------------------------

@pytest.mark.parametrize("pfad", PRIVAT_GET)
def test_ohne_sitzung_get_zur_verknuepfung_ohne_abfrage(pfad):
    a = baue()
    antwort = a.client.get(pfad)
    assert antwort.status_code == 303
    assert antwort.headers["location"] == "/anmelden?weiter=" + quote(pfad, safe="/")
    assert a.quelle.aufrufe == []


@pytest.mark.parametrize("pfad", PRIVAT_POST)
def test_ohne_sitzung_post_zur_verknuepfung_ohne_abfrage(pfad):
    a = baue()
    antwort = sende(a.client, pfad, _bestellt_daten())
    assert antwort.status_code == 303 and antwort.headers["location"] == "/anmelden"
    # Zurück geht es zur Seite, auf der das Formular stand - nur, wenn sie von hier ist.
    for herkunft, ziel in ((ADRESSE, "/anmelden?weiter=/shop/bestellen%3Fartikel%3Dgold10"),
                           ("https://boese.probe", "/anmelden")):
        antwort = sende(a.client, pfad, _bestellt_daten(),
                        referer=herkunft + "/shop/bestellen?artikel=gold10")
        assert antwort.headers["location"] == ziel
    assert a.quelle.aufrufe == []


@pytest.mark.parametrize("pfad", PRIVAT_POST)
def test_post_von_fremder_herkunft_vor_jeder_abfrage(pfad):
    a = baue()
    verknuepfe(a, SPIELER_A)
    vorher = len(a.quelle.aufrufe)
    antwort = sende(a.client, pfad, _bestellt_daten(), origin="https://boese.probe")
    assert antwort.status_code == 403
    assert len(a.quelle.aufrufe) == vorher


def test_formular_bleibt_unter_der_koerpergrenze():
    """Jedes Feld so lang, wie die Seite es annimmt, jedes Zeichen als %XX."""
    laengen = {"artikel": 32, "preis": 9, "betrag": 9, "empfaenger_name": 16, "mail": 254,
               "empfaenger": 36, "fassung": 32, "kenntnis": 2, "beginn": 2, "erloeschen": 2,
               "volljaehrig": 2, "nummer": 11, "stand": 23, "zeichen": 64, "ausgabe": 12}
    koerper = sum(len(name) + 1 + 3 * laenge for name, laenge in laengen.items()) + len(laengen)
    assert koerper < 2000 < HOECHSTER_KOERPER
    assert set(laengen) == set(_bestellt_daten())


# --- Formular und Übersicht -----------------------------------------------------------------------

def test_formular_mit_der_mail_der_letzten_eigenen_bestellung(tmp_path, monkeypatch):
    a = offener_shop(tmp_path, monkeypatch)
    eigen = a.quelle.eigen
    fremd = "fremd" + AT + "probe.example"
    alt = "alt" + AT + "probe.example"
    eigen.lege("bestellungen", bestellung("FM-1", SPIELER_A, mail=alt,
                                          angelegt=START - timedelta(days=2)),
               bestellung("FM-2", SPIELER_A, mail=MAIL, angelegt=START - timedelta(days=1)),
               bestellung("FM-3", SPIELER_B, mail=fremd, angelegt=START))
    verknuepfe(a, SPIELER_A)
    html = a.client.get("/shop/bestellen", params={"artikel": "gold10"}).text
    assert 'value="' + MAIL + '"' in html and fremd not in html and alt not in html
    assert 'action="/shop/uebersicht"' in html
    assert 'name="empfaenger_name"' in html                 # verschenkbar


def test_formular_ohne_geschenkfeld_und_kaffee_mit_betrag(tmp_path, monkeypatch):
    a = offener_shop(tmp_path, monkeypatch)
    verknuepfe(a, SPIELER_A)
    gutschein = a.client.get("/shop/bestellen", params={"artikel": "gutschein5"}).text
    assert 'name="empfaenger_name"' not in gutschein
    kaffee = a.client.get("/shop/bestellen", params={"artikel": "kaffee"}).text
    assert 'name="betrag"' in kaffee and "1,00 € bis 100,00 €" in kaffee


@pytest.mark.parametrize("artikel_wert", ["gibtsnicht", "a b", "x" * 33, ""])
def test_unbekannter_artikel_ist_404(tmp_path, monkeypatch, artikel_wert):
    a = offener_shop(tmp_path, monkeypatch)
    verknuepfe(a, SPIELER_A)
    antwort = a.client.get("/shop/bestellen", params={"artikel": artikel_wert})
    assert antwort.status_code == 404 and S.SATZ_ARTIKEL in antwort.text


def test_uebersicht_zeigt_alles_und_kreuzt_nichts_vor(tmp_path, monkeypatch):
    a = offener_shop(tmp_path, monkeypatch)
    verknuepfe(a, SPIELER_A)
    antwort = sende(a.client, "/shop/uebersicht", {"artikel": "foerderer", "preis": "1050",
                                                   "mail": " " + MAIL + " "})
    assert antwort.status_code == 200, hinweise(antwort.text)
    html = antwort.text
    assert html.count('type="checkbox"') == 4 and "checked" not in html
    for name in ("kenntnis", "beginn", "erloeschen", "volljaehrig"):
        assert 'name="' + name + '" value="ja"' in html
    assert ">zahlungspflichtig bestellen</button>" in html
    # Punkt 12: Die Links im Kästchen tragen die Fassung, der hier zugestimmt wird.
    assert _links_im_kaestchen(html, "kenntnis") == [
        "/agb?fassung=" + FASSUNG, "/widerruf?fassung=" + FASSUNG,
        "/widerruf/formular?fassung=" + FASSUNG]
    assert "endet von selbst nach 30 Tagen" in html and "10,50 €" in html
    assert 'name="fassung" value="' + FASSUNG + '"' in html
    assert 'name="empfaenger" value="' + SPIELER_A + '"' in html
    assert 'name="mail" value="' + MAIL + '"' in html          # ohne Leerzeichen
    assert 'formaction="/shop/bestellen"' in html             # zum Korrigieren
    assert _bestellungen(a) == []                              # noch nichts angelegt


def _feld(html: str, name: str) -> str | None:
    treffer = re.findall(r'<input type="hidden" name="' + name + r'" value="([^"]*)">', html)
    assert len(treffer) <= 1, treffer
    return treffer[0] if treffer else None


def _kaestchen(html: str, name: str) -> str | None:
    """Der Text eines Kästchens - ohne Auszeichnung, Leerraum zusammengezogen."""
    treffer = re.search(r'<label><input type="checkbox" name="' + name
                        + r'" value="ja" required>(.*?)</label>', html, re.S)
    return " ".join(re.sub(r"<[^>]+>", "", treffer.group(1)).split()) if treffer else None


def _links_im_kaestchen(html: str, name: str) -> list[str]:
    treffer = re.search(r'<label><input type="checkbox" name="' + name
                        + r'" value="ja" required>(.*?)</label>', html, re.S)
    assert treffer, name
    return re.findall(r'href="([^"]*)"', treffer.group(1))


def test_der_link_im_kaestchen_zeigt_die_zugestimmte_fassung_im_wechsel(tmp_path, monkeypatch):
    """Punkt 12 (Entscheidung 01.12.2026): Die Übersicht liest die Fassung frisch, /agb ohne
    Parameter aus dem Zwischenspeicher. Wechselt der Betreiber die Fassung innerhalb einer
    Frist, zeigen die Links aus dem Kästchen trotzdem genau die Fassung, der der Käufer
    zustimmt - und ohne den Hinweis "ersetzt", denn sie ist die geltende."""
    neu = "2027-01-15"
    ordner = rechtsordner(tmp_path, fassungen=(FASSUNG, neu))
    for name in (FASSUNG, neu):
        for datei in RT.DATEIEN:
            (ordner / name / datei).write_text(
                "## Text\n\nWortlaut der Fassung " + name + " in " + datei + ".\n",
                encoding="utf-8", newline=chr(10))
    monkeypatch.setattr(RT, "FREIGEGEBEN", {n: tafel(ordner, n) for n in (FASSUNG, neu)})
    a = baue(recht_ordner=ordner, zwischenspeicher_sekunden=60)
    a.quelle.eigen.lege("shop_einstellungen", EINSTELLUNGEN)
    for zeile in SORTIMENT:
        a.quelle.eigen.lege("shop_sortiment", zeile)
    for pfad in ("/agb", "/widerruf", "/widerruf/formular"):
        assert "Wortlaut der Fassung " + FASSUNG in a.client.get(pfad).text, pfad
    a.quelle.eigen.schreibe("UPDATE shop_einstellungen SET fassung = :fassung "
                            "WHERE schluessel = 'shop'", {"fassung": neu})
    a.uhr.vor(seconds=30)
    verknuepfe(a, SPIELER_A)
    html = sende(a.client, "/shop/uebersicht", {"artikel": "gold10", "preis": "1000",
                                                "mail": MAIL}).text
    assert _feld(html, "fassung") == neu
    links = _links_im_kaestchen(html, "kenntnis")
    assert links == ["/agb?fassung=" + neu, "/widerruf?fassung=" + neu,
                     "/widerruf/formular?fassung=" + neu]
    for link, datei in zip(links, ("agb.txt", "widerruf.txt", "widerrufsformular.txt")):
        seite = a.client.get(link).text
        assert "Wortlaut der Fassung " + neu + " in " + datei in seite, link
        assert "Wortlaut der Fassung " + FASSUNG not in seite, link
        assert "Fassung " + neu in seite and "nicht mehr" not in seite, link
        # Auch kein neutraler Satz: Die Einstellungen im Zwischenspeicher nennen noch die
        # vorige, die Frage je Fassung (hier frisch) nimmt den Hinweis weg.
        assert "derzeit nicht" not in seite, link
    # Ohne Parameter noch die vorige - genau das Fenster, das der Parameter schließt.
    assert "Wortlaut der Fassung " + FASSUNG in a.client.get("/agb").text


def test_uebersicht_schickt_stand_und_eine_frische_nummer_mit(tmp_path, monkeypatch):
    """recht-3 und seite-3: Der Stand des gezeigten Artikels (auf die Millisekunde) und die
    Nummer, unter der angelegt wird, gehen mit. Jede Übersicht zieht ihre eigene Nummer."""
    a = offener_shop(tmp_path, monkeypatch, sortiment=[
        artikel("gold10", geaendert_am=datetime(2026, 3, 9, 8, 15, 30, 123000))])
    verknuepfe(a, SPIELER_A)
    daten = {"artikel": "gold10", "preis": "1000", "mail": MAIL}
    eins = sende(a.client, "/shop/uebersicht", daten).text
    zwei = sende(a.client, "/shop/uebersicht", daten).text
    assert _feld(eins, "stand") == "2026-03-09 08:15:30.123"
    nummern = [_feld(eins, "nummer"), _feld(zwei, "nummer")]
    assert all(n and S.MUSTER_NUMMER.fullmatch(n) for n in nummern), nummern
    assert nummern[0] != nummern[1]
    # nD-4: Jede Nummer geht mit ihrer Ausgabezeit und ihrem Zeichen für A hinaus.
    assert [_feld(eins, "ausgabe"), _feld(zwei, "ausgabe")] == [AUSGABE, AUSGABE]
    assert [_feld(eins, "zeichen"), _feld(zwei, "zeichen")] == [
        _zeichen(nummern[0], AUSGABE), _zeichen(nummern[1], AUSGABE)]


@pytest.mark.parametrize("kennung, zeile", [("gold10", "55 Goldmark"),
                                            ("gutschein5", "25 Goldmark"),
                                            ("foerderer", None), ("kaffee", None)])
def test_uebersicht_nennt_die_gutschrift_aus_der_spalte(tmp_path, monkeypatch, kennung, zeile):
    """recht-6: Gebucht wird nach der Spalte goldmark - die Übersicht nennt sie als eigene
    Zeile. Name und Inhalt der Probenartikel tragen die Zahl nicht."""
    a = offener_shop(tmp_path, monkeypatch)
    verknuepfe(a, SPIELER_A)
    preis = {"gold10": "1000", "gutschein5": "500", "foerderer": "1050"}.get(kennung, "")
    html = sende(a.client, "/shop/uebersicht", {"artikel": kennung, "preis": preis,
                                                "betrag": "5", "mail": MAIL}).text
    gutschrift = re.findall(r'<tr><th scope="row">Gutschrift</th><td>([^<]*)</td></tr>', html)
    assert gutschrift == ([zeile] if zeile else [])


def test_kaestchen_c_nennt_das_erloeschen_bei_der_mitgliedschaft(tmp_path, monkeypatch):
    """recht-4: Der Satz steht wortgleich am Ende von Kästchen (c) - wie im Vertrag."""
    a = offener_shop(tmp_path, monkeypatch)
    verknuepfe(a, SPIELER_A)
    html = sende(a.client, "/shop/uebersicht", {"artikel": "foerderer", "preis": "1050",
                                                "mail": MAIL}).text
    assert _kaestchen(html, "erloeschen") == (
        "Mir ist bekannt: Bei Goldmark und Gutscheinen erlischt mein Widerrufsrecht, sobald sie "
        "freigeschaltet sind; widerrufe ich eine Mitgliedschaft, nachdem sie begonnen hat, "
        "schulde ich Wertersatz für die Zeit bis dahin. Eine Mitgliedschaft ist außerdem "
        "vollständig erbracht, wenn ihre Laufzeit endet; damit erlischt mein Widerrufsrecht.")


def test_bearbeitungszeit_steht_ohne_doppelten_vorsatz(tmp_path, monkeypatch):
    """recht-8: Der Wert bringt sein "in der Regel" selbst mit (wie die Werksvorgabe)."""
    a = offener_shop(tmp_path, monkeypatch, einstellungen={
        "bearbeitungszeit": "in der Regel innerhalb von zwei Tagen"})
    a.quelle.eigen.lege("bestellungen", bestellung("FM-NEU", SPIELER_A))
    verknuepfe(a, SPIELER_A)
    uebersicht = " ".join(sende(a.client, "/shop/uebersicht",
                                {"artikel": "gold10", "preis": "1000", "mail": MAIL}).text.split())
    liste = " ".join(a.client.get("/shop/bestellungen").text.split())
    assert "nach Zahlungseingang, in der Regel innerhalb von zwei Tagen</td>" in uebersicht
    assert "Nach dem Zahlungseingang wird in der Regel innerhalb von zwei Tagen freigeschaltet." \
        in liste
    for html in (uebersicht, liste):
        assert "in der Regel in der Regel" not in html


@pytest.mark.parametrize("daten, satz", [
    ({"mail": ""}, S.SATZ_MAIL),
    ({"mail": "ohne-at.probe.example"}, S.SATZ_MAIL),
    ({"mail": "a" + AT + "b"}, S.SATZ_MAIL),
    ({"mail": "a b" + AT + "probe.example"}, S.SATZ_MAIL),
    ({"mail": "<a>" + AT + "probe.example"}, S.SATZ_MAIL),
    ({"mail": "a" * 250 + AT + "probe.example"}, S.SATZ_MAIL),
    # Jeder Teil für sich gültig, zusammen über 254 Zeichen.
    ({"mail": "a" * 64 + AT + ("b" * 60 + ".") * 4 + "de"}, S.SATZ_MAIL),
    # Gültiger Anfang, danach mehr: nur die GANZE Eingabe zählt.
    ({"mail": MAIL + "<script>"}, S.SATZ_MAIL),
    ({"empfaenger_name": "zu-viel"}, S.SATZ_NAME),
    ({"empfaenger_name": "x" * 17}, S.SATZ_NAME),
    ({"preis": "900"}, S.SATZ_PREIS),
    ({"preis": "10,00"}, S.SATZ_PREIS),
    ({"preis": ""}, S.SATZ_PREIS),
], ids=["ohne-mail", "ohne-at", "ohne-endung", "leerzeichen", "klammer", "zu-lang",
        "zu-lang-im-ganzen", "mehr-dahinter", "zeichen-im-namen", "name-zu-lang",
        "anderer-preis", "preis-mit-komma", "ohne-preis"])
def test_jedes_feld_wird_geprueft(tmp_path, monkeypatch, daten, satz):
    a = offener_shop(tmp_path, monkeypatch)
    verknuepfe(a, SPIELER_A)
    antwort = sende(a.client, "/shop/uebersicht",
                    {"artikel": "gold10", "preis": "1000", "mail": MAIL, **daten})
    assert antwort.status_code == 400
    assert hinweise(antwort.text) == [satz]


@pytest.mark.parametrize("betrag, gut", [("1", True), ("100", True), ("5,5", True),
                                         ("5.50", True), ("0,99", False), ("100,01", False),
                                         ("0", False), ("-5", False), ("5,555", False),
                                         ("", False), ("fünf", False)])
def test_kaffeekasse_nur_in_den_grenzen(tmp_path, monkeypatch, betrag, gut):
    a = offener_shop(tmp_path, monkeypatch)
    verknuepfe(a, SPIELER_A)
    antwort = sende(a.client, "/shop/uebersicht", {"artikel": "kaffee", "betrag": betrag,
                                                   "mail": MAIL})
    if gut:
        assert antwort.status_code == 200, hinweise(antwort.text)
    else:
        assert antwort.status_code == 400
        assert hinweise(antwort.text) == ["Bitte gib einen Betrag zwischen 1,00 € und "
                                          "100,00 € an."]


def test_geschenk_nur_bei_verschenkbar(tmp_path, monkeypatch):
    a = offener_shop(tmp_path, monkeypatch)
    verknuepfe(a, SPIELER_A)
    antwort = sende(a.client, "/shop/uebersicht", {"artikel": "gutschein5", "preis": "500",
                                                   "empfaenger_name": "Berta", "mail": MAIL})
    assert antwort.status_code == 400 and hinweise(antwort.text) == [S.SATZ_KEIN_GESCHENK]


def _mit_namen(tmp_path, monkeypatch, *, kennung_b: str = SPIELER_B, **anders) -> object:
    """Ein offener Shop über der Probenbank: ``spielernamen`` mit echtem SQL. "berta" gehörte
    erst C, jetzt B (jüngste Zeile); "Anna" ist A."""
    bank = Probenbank()
    bank.lege("spielernamen",
              {"spieler": SPIELER_C, "name": "Berta", "zuletzt": naiv(START - timedelta(days=9))},
              {"spieler": kennung_b, "name": "berta", "zuletzt": naiv(START - timedelta(days=1))},
              {"spieler": SPIELER_A, "name": "Anna", "zuletzt": naiv(START)})
    return offener_shop(tmp_path, monkeypatch, quelle=bank, **anders)


@pytest.mark.parametrize("eingabe", ["Berta", "BERTA", "berta"])
def test_empfaenger_ohne_gross_klein_und_der_juengste(tmp_path, monkeypatch, eingabe):
    a = _mit_namen(tmp_path, monkeypatch)
    verknuepfe(a, SPIELER_A)
    html = sende(a.client, "/shop/uebersicht", {"artikel": "gold10", "preis": "1000",
                                                "empfaenger_name": eingabe, "mail": MAIL}).text
    assert 'name="empfaenger" value="' + SPIELER_B + '"' in html
    assert "Geschenk für <strong>berta</strong>" in html and SPIELER_C not in html


def test_unbekannter_empfaenger_ist_eine_absage(tmp_path, monkeypatch):
    a = _mit_namen(tmp_path, monkeypatch)
    verknuepfe(a, SPIELER_A)
    antwort = sende(a.client, "/shop/uebersicht", {"artikel": "gold10", "preis": "1000",
                                                   "empfaenger_name": "Niemand", "mail": MAIL})
    assert antwort.status_code == 400 and hinweise(antwort.text) == [S.SATZ_UNBEKANNT]


def test_ohne_namen_bin_ich_der_empfaenger_mit_meinem_namen(tmp_path, monkeypatch):
    a = _mit_namen(tmp_path, monkeypatch)
    verknuepfe(a, SPIELER_A)
    assert sende(a.client, "/shop/bestellt", _bestellt_daten()).status_code == 303
    [zeile] = _bestellungen(a)
    assert (zeile["empfaenger"], zeile["empfaenger_name"]) == (SPIELER_A, "Anna")


def test_geschlossener_shop_nimmt_nichts_an(tmp_path, monkeypatch):
    a = offener_shop(tmp_path, monkeypatch, einstellungen={"postfach_bereit": 0})
    verknuepfe(a, SPIELER_A)
    for pfad in ("/shop/uebersicht", "/shop/bestellt"):
        antwort = sende(a.client, pfad, _bestellt_daten())
        assert antwort.status_code == 409 and S.SAETZE_ZU["einrichtung"] in antwort.text
    assert a.quelle.geschrieben(S.EIGEN_BESTELLUNG_ANLEGEN) == [] and _bestellungen(a) == []


# --- Stufenwechsel: der freundliche Satz vorab (takt-2, recht-1) ----------------------------------

def _spiegel(spieler: str, stufe: str, bis: datetime) -> dict:
    return {"spieler": spieler, "stufe": stufe, "bis": naiv(bis)}


def _mitglied_bestellt(nummer: str, spieler: str, stufe: str, *, empfaenger: str | None = None,
                       **anders) -> dict:
    return bestellung(nummer, spieler, empfaenger=empfaenger or spieler, artikel=stufe,
                      art="mitgliedschaft", name=stufe, goldmark=0, tage=30, stufe=stufe,
                      **anders)


def test_laeuft_eine_andere_stufe_sagt_es_der_satz_vorab(tmp_path, monkeypatch):
    a = offener_shop(tmp_path, monkeypatch)
    a.quelle.eigen.lege("mitglieder_spiegel",
                        _spiegel(SPIELER_A, "stifter", START + timedelta(days=5)))
    verknuepfe(a, SPIELER_A)
    for pfad in ("/shop/uebersicht", "/shop/bestellt"):
        antwort = sende(a.client, pfad, _bestellt_daten(artikel="foerderer", preis="1050"))
        assert antwort.status_code == 409, pfad
        assert hinweise(antwort.text) == [
            "Bei dir läuft noch eine Mitgliedschaft der Stufe Stifter bis 15.03.2026. Eine "
            "andere Stufe kannst du erst danach bestellen; dieselbe Stufe verlängert sie."], pfad
    assert a.quelle.geschrieben(S.EIGEN_BESTELLUNG_ANLEGEN) == [] and _bestellungen(a) == []


def test_beim_geschenk_nennt_der_satz_den_beschenkten(tmp_path, monkeypatch):
    """nD-2: Das Ende einer fremden Mitgliedschaft steht nur in SEINEM Profil - der Satz
    beim Geschenk nennt die Stufe, nicht das Datum. Über beide Wege des Vorlaufs."""
    a = _mit_namen(tmp_path, monkeypatch)
    a.quelle.eigen.lege("mitglieder_spiegel",
                        _spiegel(SPIELER_B, "stifter", START + timedelta(days=5)))
    verknuepfe(a, SPIELER_A)
    for pfad in ("/shop/uebersicht", "/shop/bestellt"):
        antwort = sende(a.client, pfad, _bestellt_daten(
            artikel="foerderer", preis="1050", empfaenger_name="Berta", empfaenger=SPIELER_B))
        assert antwort.status_code == 409, pfad
        assert hinweise(antwort.text) == [
            "Für berta läuft noch eine Mitgliedschaft der Stufe Stifter. Eine andere Stufe "
            "kannst du erst nach ihrem Ende bestellen; dieselbe Stufe verlängert sie."], pfad
        assert "15.03.2026" not in antwort.text and "2026-03-15" not in antwort.text, pfad
    assert a.quelle.geschrieben(S.EIGEN_BESTELLUNG_ANLEGEN) == [] and _bestellungen(a) == []
    # Für sich selbst bestellt A dieselbe Stufe ungehindert.
    assert sende(a.client, "/shop/uebersicht", {"artikel": "foerderer", "preis": "1050",
                                                "mail": MAIL}).status_code == 200


# --- Widerspruch gegen das Abzeichen: kein Mitgliedschafts-Geschenk (Punkt 23) ---------------------

STIFTER = artikel("stifter", art="mitgliedschaft", name="Stifter", inhalt="Abzeichen",
                  preis_cent=2500, goldmark=0, tage=30, stufe="stifter", reihenfolge=5)
SATZ_AUSGEBLENDET = "An diesen Spieler lässt sich keine Mitgliedschaft verschenken."


def _ausgeblendet(tmp_path, monkeypatch, **anders) -> object:
    return _mit_namen(tmp_path, monkeypatch, sortiment=[*SORTIMENT, STIFTER],
                      abzeichen_ausgeblendet=frozenset({SPIELER_B}), **anders)


def _stufe_gefragt(a) -> list:
    return [z for z in a.quelle.aufrufe
            if z[1] in (S.EIGEN_LAUFENDE_ANDERE_STUFE, S.EIGEN_BESTELLTE_ANDERE_STUFE)]


@pytest.mark.parametrize("pfad", ["/shop/uebersicht", "/shop/bestellt"])
def test_ausgeblendeter_beschenkter_bekommt_eine_einheitliche_absage(tmp_path, monkeypatch,
                                                                     pfad):
    """Punkt 23 (Entscheidung 01.12.2026): Wer dem Abzeichen widersprochen hat, bekommt keine
    Mitgliedschaft geschenkt. B steht auf der Liste - einmal mit laufender Stifterzeit, einmal
    ohne Mitgliedschaft. Für BEIDE Artikel (die andere und dieselbe Stufe) und über beide Wege
    des Vorlaufs kommt dieselbe Absage mit demselben Status; nach Stufe oder Mitgliedschaft
    wird gar nicht erst gefragt, und angelegt wird nichts. Ohne den Riegel verriete der
    Stufenwechsel (409 und sein Satz) die laufende Stifterzeit."""
    antworten = {}
    for zustand in ("stifter_laeuft", "ohne_mitgliedschaft"):
        a = _ausgeblendet(tmp_path / zustand, monkeypatch)
        if zustand == "stifter_laeuft":
            a.quelle.eigen.lege("mitglieder_spiegel",
                                _spiegel(SPIELER_B, "stifter", START + timedelta(days=5)))
        verknuepfe(a, SPIELER_A)
        for art, preis in (("foerderer", "1050"), ("stifter", "2500")):
            antwort = sende(a.client, pfad, _bestellt_daten(
                artikel=art, preis=preis, empfaenger_name="Berta", empfaenger=SPIELER_B))
            antworten[(zustand, art)] = (antwort.status_code, tuple(hinweise(antwort.text)))
        assert _stufe_gefragt(a) == [], zustand
        assert a.quelle.geschrieben(S.EIGEN_BESTELLUNG_ANLEGEN) == [] and _bestellungen(a) == []
    assert set(antworten.values()) == {(400, (SATZ_AUSGEBLENDET,))}, antworten


@pytest.mark.parametrize("laeuft, status", [(False, 200), (True, 409)])
def test_ausgeblendeter_name_bekommt_die_antwort_jedes_anderen(tmp_path, monkeypatch, laeuft,
                                                               status):
    """Eine eigene Absage sagte jedem verknüpften Konto, wer in den Ranglisten "ein
    Mitspieler" ist. Auch, wenn er dazu dem Abzeichen widersprochen hat."""
    antworten = []
    for ordner, listen in (("offen", {}), ("name", {"namen_ausgeblendet"}),
                           ("beide", {"namen_ausgeblendet", "abzeichen_ausgeblendet"})):
        a = _mit_namen(tmp_path / ordner, monkeypatch, sortiment=[*SORTIMENT, STIFTER],
                       **{liste: frozenset({SPIELER_B}) for liste in listen})
        if laeuft:
            a.quelle.eigen.lege("mitglieder_spiegel",
                                _spiegel(SPIELER_B, "stifter", START + timedelta(days=5)))
        verknuepfe(a, SPIELER_A)
        antwort = sende(a.client, "/shop/uebersicht", {
            "artikel": "foerderer", "preis": "1050", "empfaenger_name": "Berta", "mail": MAIL})
        antworten.append((antwort.status_code, hinweise(antwort.text)))
    assert antworten[0] == antworten[1] == antworten[2]
    assert antworten[0][0] == status


def test_ausgeblendet_sperrt_nur_mitgliedschafts_geschenke(tmp_path, monkeypatch):
    """Gegenrichtung zu Punkt 23: Goldmark an B gehen durch, und B bestellt seine
    Mitgliedschaft selbst - auch, wenn er seinen eigenen Namen einträgt (kein Geschenk). Ein
    nicht ausgeblendeter Beschenkter bekommt weiter den Satz des Stufenwechsels
    (test_beim_geschenk_nennt_der_satz_den_beschenkten)."""
    a = _ausgeblendet(tmp_path, monkeypatch)
    verknuepfe(a, SPIELER_A)
    gold = sende(a.client, "/shop/uebersicht", {"artikel": "gold10", "preis": "1000",
                                                "empfaenger_name": "Berta", "mail": MAIL})
    assert gold.status_code == 200, hinweise(gold.text)
    assert 'name="empfaenger" value="' + SPIELER_B + '"' in gold.text
    b = a.neuer_client()
    verknuepfe(a, SPIELER_B, client=b, code="WXYZ-6789")
    for form in ({}, {"empfaenger_name": "Berta"}):
        selbst = sende(b, "/shop/uebersicht", {"artikel": "foerderer", "preis": "1050",
                                               "mail": MAIL, **form})
        assert selbst.status_code == 200, (form, hinweise(selbst.text))
        assert 'name="empfaenger" value="' + SPIELER_B + '"' in selbst.text


def test_ausgeblendet_greift_auch_bei_gross_geschriebener_kennung(tmp_path, monkeypatch):
    """Die Liste liest klein (einstellungen); steht die Kennung in spielernamen groß, greift
    der Riegel trotzdem - verglichen wird klein."""
    a = _ausgeblendet(tmp_path, monkeypatch, kennung_b=SPIELER_B.upper())
    verknuepfe(a, SPIELER_A)
    antwort = sende(a.client, "/shop/uebersicht", {"artikel": "foerderer", "preis": "1050",
                                                   "empfaenger_name": "Berta", "mail": MAIL})
    assert (antwort.status_code, hinweise(antwort.text)) == (400, [SATZ_AUSGEBLENDET])
    assert _stufe_gefragt(a) == []


def test_der_eigene_name_in_anderer_schreibung_ist_kein_geschenk(tmp_path, monkeypatch):
    """g3-F3: Führt spielernamen die EIGENE Kennung groß, ist der eigene Name trotzdem kein
    Geschenk - verglichen wird klein wie beim Riegel gegen ausgeblendete Abzeichen. Sonst
    bekäme ein Spieler auf der Liste für seine eigene Mitgliedschaft die Geschenk-Absage.
    Die Übersicht trägt dann die Kennung der Sitzung."""
    bank = Probenbank()
    bank.lege("spielernamen",
              {"spieler": SPIELER_A.upper(), "name": "Anna", "zuletzt": naiv(START)})
    a = offener_shop(tmp_path, monkeypatch, quelle=bank, sortiment=[*SORTIMENT, STIFTER],
                     abzeichen_ausgeblendet=frozenset({SPIELER_A}))
    verknuepfe(a, SPIELER_A)

    antwort = sende(a.client, "/shop/uebersicht", {"artikel": "foerderer", "preis": "1050",
                                                   "empfaenger_name": "anna", "mail": MAIL})

    assert antwort.status_code == 200, hinweise(antwort.text)
    assert "Geschenk für" not in antwort.text
    assert 'name="empfaenger" value="' + SPIELER_A + '"' in antwort.text


def test_eine_bestellte_andere_stufe_sagt_es_ohne_ende(tmp_path, monkeypatch):
    a = offener_shop(tmp_path, monkeypatch)
    a.quelle.eigen.lege("bestellungen", _mitglied_bestellt("FM-STIFTER", SPIELER_A, "stifter"))
    verknuepfe(a, SPIELER_A)
    antwort = sende(a.client, "/shop/uebersicht", {"artikel": "foerderer", "preis": "1050",
                                                   "mail": MAIL})
    assert antwort.status_code == 409
    assert hinweise(antwort.text) == [
        "Du hast für dich schon eine Mitgliedschaft der Stufe Stifter bestellt; eine andere "
        "Stufe geht erst, wenn sie abgelaufen oder storniert ist."]


def test_ein_fremdes_offenes_geschenk_sperrt_den_beschenkten_nicht(tmp_path, monkeypatch):
    """nD-1: B legt für A ein Stifter-Geschenk an und zahlt nie. A bestellt trotzdem
    Förderer für sich - den Konflikt beim Freischalten klärt der Manager. Gegenrichtung:
    Hat A SELBST für Berta Stifter bestellt, sagt der Satz es A, mit Berta im Satz."""
    a = _mit_namen(tmp_path, monkeypatch)
    a.quelle.eigen.lege("bestellungen", _mitglied_bestellt("FM-FREMD", SPIELER_B, "stifter",
                                                         empfaenger=SPIELER_A))
    verknuepfe(a, SPIELER_A)
    form = {"artikel": "foerderer", "preis": "1050", "mail": MAIL}
    html = sende(a.client, "/shop/uebersicht", form)
    assert html.status_code == 200, hinweise(html.text)
    antwort = sende(a.client, "/shop/bestellt", _bestellt_daten(
        artikel="foerderer", preis="1050", nummer=_feld(html.text, "nummer"),
        zeichen=_feld(html.text, "zeichen"), ausgabe=_feld(html.text, "ausgabe")))
    assert antwort.status_code == 303, hinweise(antwort.text)
    assert sorted(z["nummer"] for z in _bestellungen(a)) == sorted(
        ["FM-FREMD", _feld(html.text, "nummer")])
    # Gegenrichtung: das eigene offene Geschenk an Berta.
    a.quelle.eigen.lege("bestellungen", _mitglied_bestellt("FM-MEINS", SPIELER_A, "stifter",
                                                         empfaenger=SPIELER_B))
    antwort = sende(a.client, "/shop/uebersicht", {**form, "empfaenger_name": "Berta"})
    assert antwort.status_code == 409
    assert hinweise(antwort.text) == [
        "Du hast für berta schon eine Mitgliedschaft der Stufe Stifter bestellt; eine andere "
        "Stufe geht erst, wenn sie abgelaufen oder storniert ist."]


@pytest.mark.parametrize("spiegel", [
    _spiegel(SPIELER_A, "foerderer", START + timedelta(days=5)),     # dieselbe Stufe verlängert
    _spiegel(SPIELER_A, "stifter", START),                           # genau jetzt abgelaufen
], ids=["dieselbe-stufe", "abgelaufen"])
def test_ohne_stufenwechsel_geht_die_bestellung_durch(tmp_path, monkeypatch, spiegel):
    a = offener_shop(tmp_path, monkeypatch)
    a.quelle.eigen.lege("mitglieder_spiegel", spiegel)
    verknuepfe(a, SPIELER_A)
    antwort = sende(a.client, "/shop/bestellt", _bestellt_daten(artikel="foerderer",
                                                                 preis="1050"))
    assert antwort.status_code == 303, hinweise(antwort.text)
    assert [z["stufe"] for z in _bestellungen(a)] == ["foerderer"]


# --- Anlegen -----------------------------------------------------------------------------------

def test_bestellung_haelt_den_schnappschuss_aus_der_tabelle(tmp_path, monkeypatch):
    a = offener_shop(tmp_path, monkeypatch)
    verknuepfe(a, SPIELER_A)
    antwort = sende(a.client, "/shop/bestellt", _bestellt_daten(artikel="foerderer",
                                                                 preis="1050"))
    assert antwort.status_code == 303 and antwort.headers["location"] == "/shop/bestellungen"
    [zeile] = _bestellungen(a)
    # Angelegt unter der Nummer, die die Übersicht mitgeschickt hat.
    nummer = zeile.pop("nummer")
    assert nummer == NUMMER
    # Die Probenbank liest jeden Text in Tagesform als Datum zurück (probenbank._heraus); in
    # der Spalte steht die Fassung als Text.
    assert str(zeile.pop("fassung")) == FASSUNG
    # rechte ist die Kopie aus dem Sortiment (recht-3): Der Manager schaltet danach frei.
    assert zeile == {"spieler": SPIELER_A, "empfaenger": SPIELER_A, "empfaenger_name": "",
                     "artikel": "foerderer", "art": "mitgliedschaft", "name": "Förderer",
                     "inhalt": "Zuschlag\nAbzeichen", "preis_cent": 1050, "goldmark": 0,
                     "tage": 30, "stufe": "foerderer", "rechte": "freimarken.extra.parzellen.2",
                     "mail": MAIL, "zustimmung_beginn": 1, "zustimmung_erloeschen": 1,
                     "zustimmung_alter": 1, "angelegt_am": naiv(START)}
    assert list(a.quelle.eigen.spalten["bestellungen"]).index("rechte") == \
        list(a.quelle.eigen.spalten["bestellungen"]).index("stufe") + 1
    # Die Nummer steht nie in der Adresse.
    assert nummer not in antwort.headers["location"]


def test_spieler_kommt_aus_der_sitzung_nie_aus_der_anfrage(tmp_path, monkeypatch):
    a = offener_shop(tmp_path, monkeypatch)
    verknuepfe(a, SPIELER_A)
    daten = _bestellt_daten()
    daten.update({"spieler": SPIELER_B, "ich": SPIELER_B})
    assert sende(a.client, "/shop/bestellt", daten).status_code == 303
    [zeile] = _bestellungen(a)
    assert zeile["spieler"] == SPIELER_A
    [aufruf] = a.quelle.geschrieben(S.EIGEN_BESTELLUNG_ANLEGEN)
    assert aufruf[2]["ich"] == SPIELER_A and SPIELER_B not in aufruf[2].values()


def test_kaffeekasse_mit_dem_eigenen_betrag(tmp_path, monkeypatch):
    a = offener_shop(tmp_path, monkeypatch)
    verknuepfe(a, SPIELER_A)
    uebersicht = sende(a.client, "/shop/uebersicht", {"artikel": "kaffee", "betrag": "7,5",
                                                      "mail": MAIL}).text
    assert 'name="betrag" value="7.50"' in uebersicht and 'name="preis" value="750"' in uebersicht
    antwort = sende(a.client, "/shop/bestellt", _bestellt_daten(artikel="kaffee", preis="750",
                                                                 betrag="7.50"))
    assert antwort.status_code == 303
    [zeile] = _bestellungen(a)
    assert (zeile["art"], zeile["preis_cent"]) == ("kaffeekasse", 750)


@pytest.mark.parametrize("feld", ["kenntnis", "beginn", "erloeschen", "volljaehrig"])
@pytest.mark.parametrize("wert", ["", "on", "JA"])
def test_ohne_jede_bestaetigung_keine_bestellung(tmp_path, monkeypatch, feld, wert):
    a = offener_shop(tmp_path, monkeypatch)
    verknuepfe(a, SPIELER_A)
    antwort = sende(a.client, "/shop/bestellt", _bestellt_daten(**{feld: wert}))
    assert antwort.status_code == 400 and hinweise(antwort.text) == [S.SATZ_ZUSTIMMUNG]
    assert a.quelle.geschrieben(S.EIGEN_BESTELLUNG_ANLEGEN) == []
    # Die Übersicht kommt mit derselben Nummer wieder - ein Doppelklick danach bleibt einer.
    # Ausgabezeit und Zeichen bleiben die ersten (nD-4: keine verlängerte Frist).
    assert _feld(antwort.text, "nummer") == NUMMER
    assert (_feld(antwort.text, "ausgabe"), _feld(antwort.text, "zeichen")) == (
        AUSGABE, _zeichen(NUMMER, AUSGABE))


def test_andere_fassung_oder_anderer_empfaenger_muss_neu_bestaetigt_werden(tmp_path, monkeypatch):
    a = offener_shop(tmp_path, monkeypatch)
    verknuepfe(a, SPIELER_A)
    antwort = sende(a.client, "/shop/bestellt", _bestellt_daten(fassung="2026-11-01"))
    assert antwort.status_code == 409 and hinweise(antwort.text) == [S.SATZ_FASSUNG_ANDERS]
    antwort = sende(a.client, "/shop/bestellt", _bestellt_daten(empfaenger=SPIELER_B))
    assert antwort.status_code == 409 and hinweise(antwort.text) == [S.SATZ_EMPFAENGER_ANDERS]
    assert a.quelle.geschrieben(S.EIGEN_BESTELLUNG_ANLEGEN) == []


def test_preis_geaendert_zwischen_uebersicht_und_bestellung(tmp_path, monkeypatch):
    a = offener_shop(tmp_path, monkeypatch, sortiment=[artikel("gold10", preis_cent=1200)])
    verknuepfe(a, SPIELER_A)
    antwort = sende(a.client, "/shop/bestellt", _bestellt_daten(preis="1000"))
    assert antwort.status_code == 400 and hinweise(antwort.text) == [S.SATZ_PREIS]
    assert 'name="preis" value="1200"' in antwort.text and _bestellungen(a) == []


def test_greift_ein_riegel_im_satz_steht_ein_eigener_satz_da(tmp_path, monkeypatch):
    a = offener_shop(tmp_path, monkeypatch, einstellungen={"max_offene": 1})
    a.quelle.eigen.lege("bestellungen", bestellung("FM-ALT", SPIELER_A))
    verknuepfe(a, SPIELER_A)
    antwort = sende(a.client, "/shop/bestellt", _bestellt_daten())
    assert antwort.status_code == 409 and hinweise(antwort.text) == [S.SATZ_RIEGEL]
    assert len(a.quelle.geschrieben(S.EIGEN_BESTELLUNG_ANLEGEN)) == 1
    assert [z["nummer"] for z in _bestellungen(a)] == ["FM-ALT"]


def test_artikel_geaendert_zwischen_uebersicht_und_bestellung(tmp_path, monkeypatch):
    """recht-3: Bei gleichem Preis setzt der Betreiber die Goldmark von 55 auf 50, während
    der Käufer auf der Übersicht steht. Angelegt wird nur, was er gesehen hat."""
    a = offener_shop(tmp_path, monkeypatch)
    verknuepfe(a, SPIELER_A)
    form = {"artikel": "gold10", "preis": "1000", "mail": MAIL}
    alt = sende(a.client, "/shop/uebersicht", form).text
    a.quelle.eigen.entferne("shop_sortiment", "gold10")
    a.quelle.eigen.lege("shop_sortiment", artikel("gold10", goldmark=50,
                                                  geaendert_am=naiv(START + timedelta(minutes=1))))
    antwort = sende(a.client, "/shop/bestellt", _bestellt_daten(
        stand=_feld(alt, "stand"), nummer=_feld(alt, "nummer"), zeichen=_feld(alt, "zeichen"),
        ausgabe=_feld(alt, "ausgabe")))
    assert antwort.status_code == 409 and hinweise(antwort.text) == [S.SATZ_RIEGEL]
    assert _bestellungen(a) == []
    # Gegenrichtung: Die neue Übersicht zeigt 50 und legt mit 50 an.
    neu = sende(a.client, "/shop/uebersicht", form).text
    assert "<td>50 Goldmark</td>" in neu
    antwort = sende(a.client, "/shop/bestellt", _bestellt_daten(
        stand=_feld(neu, "stand"), nummer=_feld(neu, "nummer"), zeichen=_feld(neu, "zeichen"),
        ausgabe=_feld(neu, "ausgabe")))
    assert antwort.status_code == 303
    assert [z["goldmark"] for z in _bestellungen(a)] == [50]


@pytest.mark.parametrize("stand", ["", "2026-03-10 14:30:00", "2026-03-10T14:30:00.000",
                                   "2026-13-10 14:30:00.000", STAND + "0", " " + STAND])
def test_verdorbener_stand_legt_nicht_an(tmp_path, monkeypatch, stand):
    a = offener_shop(tmp_path, monkeypatch)
    verknuepfe(a, SPIELER_A)
    antwort = sende(a.client, "/shop/bestellt", _bestellt_daten(stand=stand))
    assert antwort.status_code == 409 and hinweise(antwort.text) == [S.SATZ_RIEGEL]
    assert a.quelle.geschrieben(S.EIGEN_BESTELLUNG_ANLEGEN) == []


@pytest.mark.parametrize("max_offene", [3, 1])
def test_dieselbe_uebersicht_zweimal_abgeschickt_legt_eine_bestellung_an(tmp_path, monkeypatch,
                                                                         max_offene):
    """seite-3: Doppelklick oder erneutes Senden. Bei max_offene 1 füllt die erste Bestellung
    die Grenze - auch dann ist die zweite kein Fehler, sondern dieselbe."""
    a = offener_shop(tmp_path, monkeypatch, einstellungen={"max_offene": max_offene})
    verknuepfe(a, SPIELER_A)
    html = sende(a.client, "/shop/uebersicht", {"artikel": "gold10", "preis": "1000",
                                                "mail": MAIL}).text
    daten = _bestellt_daten(nummer=_feld(html, "nummer"), stand=_feld(html, "stand"),
                            zeichen=_feld(html, "zeichen"), ausgabe=_feld(html, "ausgabe"))
    eins = sende(a.client, "/shop/bestellt", daten)
    zwei = sende(a.client, "/shop/bestellt", daten)
    assert (eins.status_code, zwei.status_code) == (303, 303), hinweise(zwei.text)
    assert zwei.headers["location"] == "/shop/bestellungen"
    assert [z["nummer"] for z in _bestellungen(a)] == [daten["nummer"]]


def test_nummer_eines_anderen_bleibt_seine(tmp_path, monkeypatch):
    a = offener_shop(tmp_path, monkeypatch)
    fremd = bestellung(NUMMER, SPIELER_B, mail="b" + AT + "probe.example")
    a.quelle.eigen.lege("bestellungen", fremd)
    verknuepfe(a, SPIELER_A)
    antwort = sende(a.client, "/shop/bestellt", _bestellt_daten())
    assert antwort.status_code == 303
    zeilen = {z["nummer"]: z for z in _bestellungen(a)}
    assert set(zeilen) - {NUMMER} and zeilen[NUMMER]["spieler"] == SPIELER_B
    assert zeilen[NUMMER]["mail"] == fremd["mail"]
    [meine] = [z for z in zeilen.values() if z["spieler"] == SPIELER_A]
    assert S.MUSTER_NUMMER.fullmatch(meine["nummer"]) and meine["nummer"] != NUMMER


@pytest.mark.parametrize("nummer", ["", "FM-ABCDEFG", "FM-ABCDEFGHJ", "FM-ABCDEFGI",
                                    "FM-ABCDEFG1", "fm-ABCDEFGH", "FM-abcdefgh",
                                    " FM-ABCDEFGH", "FM-ABCDEFGH\n"])
def test_nummer_in_falscher_form_ist_eine_absage(tmp_path, monkeypatch, nummer):
    a = offener_shop(tmp_path, monkeypatch)
    verknuepfe(a, SPIELER_A)
    antwort = sende(a.client, "/shop/bestellt", _bestellt_daten(nummer=nummer))
    assert antwort.status_code == 400 and hinweise(antwort.text) == [S.SATZ_NUMMER]
    assert a.quelle.geschrieben(S.EIGEN_BESTELLUNG_ANLEGEN) == []
    neu = _feld(antwort.text, "nummer")
    assert neu and S.MUSTER_NUMMER.fullmatch(neu) and neu != nummer.strip()


# --- Die Nummer gilt nur mit dem Zeichen ihrer Ausgabe (nD-4) ------------------------------------

def _uebersicht_fuer(a, client=None) -> dict[str, str]:
    """Nummer, Zeichen, Ausgabezeit und Stand einer echten Übersicht für gold10."""
    html = sende(client or a.client, "/shop/uebersicht",
                 {"artikel": "gold10", "preis": "1000", "mail": MAIL}).text
    return {name: _feld(html, name) for name in ("nummer", "zeichen", "ausgabe", "stand")}


def _abgewiesen(a, antwort, nummer: str) -> None:
    """400 mit SATZ_NUMMER, keine Zeile - und die Übersicht kommt mit einer NEUEN Nummer."""
    assert antwort.status_code == 400 and hinweise(antwort.text) == [S.SATZ_NUMMER], \
        hinweise(antwort.text)
    assert a.quelle.geschrieben(S.EIGEN_BESTELLUNG_ANLEGEN) == [] and _bestellungen(a) == []
    neu = _feld(antwort.text, "nummer")
    assert neu and S.MUSTER_NUMMER.fullmatch(neu) and neu != nummer


def test_nummer_aus_der_uebersicht_eines_anderen_legt_nicht_an(tmp_path, monkeypatch):
    """B bekommt eine Übersicht; A schickt B's Nummer samt Zeichen und Ausgabezeit ab."""
    a = offener_shop(tmp_path, monkeypatch)
    b = a.neuer_client()
    verknuepfe(a, SPIELER_B, client=b, code="WXYZ-6789")
    fremd = _uebersicht_fuer(a, b)
    verknuepfe(a, SPIELER_A)
    _abgewiesen(a, sende(a.client, "/shop/bestellt", _bestellt_daten(**fremd)), fremd["nummer"])
    # Gegenrichtung: Dieselben Felder legen für B an - sie waren gültig, nur nicht für A.
    antwort = sende(b, "/shop/bestellt", _bestellt_daten(**fremd, empfaenger=SPIELER_B))
    assert antwort.status_code == 303, hinweise(antwort.text)
    assert [(z["nummer"], z["spieler"]) for z in _bestellungen(a)] == [(fremd["nummer"], SPIELER_B)]


_GUELTIG = _zeichen(NUMMER, AUSGABE)


@pytest.mark.parametrize("anders", [
    {"zeichen": ""}, {"ausgabe": ""}, {"zeichen": "", "ausgabe": ""},
    {"zeichen": "0" * 64},
    {"zeichen": "ä" * 64},
    {"zeichen": _GUELTIG.upper()},
    {"zeichen": _GUELTIG[:-1] + ("1" if _GUELTIG[-1] == "0" else "0")},
    {"zeichen": _GUELTIG + "0"},
    {"zeichen": _GUELTIG, "ausgabe": str(int(AUSGABE) - 1)},
    {"zeichen": _GUELTIG, "nummer": "FM-ZZZZZZZZ"},
    {"zeichen": _zeichen(NUMMER, AUSGABE, ich=SPIELER_B)},
    {"zeichen": _zeichen(NUMMER, AUSGABE, schluessel=bytes(32))},
    {"ausgabe": str(int(AUSGABE) + 1)},
    {"ausgabe": " " + AUSGABE},
], ids=["ohne-zeichen", "ohne-ausgabe", "ohne-beides", "nullen", "umlaute", "gross",
        "ein-zeichen-anders", "zu-lang", "ausgabe-verstellt", "nummer-verstellt",
        "fuer-einen-anderen", "anderer-lauf", "aus-der-zukunft", "ausgabe-mit-leerzeichen"])
def test_fehlendes_verdorbenes_oder_fremdes_zeichen_legt_nicht_an(tmp_path, monkeypatch,
                                                                   anders):
    """Ohne die Zeichen geht nur die Form der Nummer durch: Jede formgerechte Nummer, auch
    eine alte eigene nach dem Aufräumen, legte an. "anderer-lauf" ist eine Übersicht von vor
    einem Neustart der Seite."""
    a = offener_shop(tmp_path, monkeypatch)
    verknuepfe(a, SPIELER_A)
    daten = _bestellt_daten(**anders)
    _abgewiesen(a, sende(a.client, "/shop/bestellt", daten), daten["nummer"])


def test_mit_gueltigem_zeichen_legt_dieselbe_nummer_an(tmp_path, monkeypatch):
    """Gegenrichtung zu den Absagen oben: dieselben Daten mit dem gültigen Zeichen."""
    a = offener_shop(tmp_path, monkeypatch)
    verknuepfe(a, SPIELER_A)
    daten = _bestellt_daten(zeichen=_GUELTIG)
    assert sende(a.client, "/shop/bestellt", daten).status_code == 303
    assert [z["nummer"] for z in _bestellungen(a)] == [NUMMER]


@pytest.mark.parametrize("spaeter, angelegt", [
    (timedelta(hours=24), True), (timedelta(hours=24, seconds=1), False),
], ids=["genau-24-stunden", "eine-sekunde-danach"])
def test_nummer_gilt_hoechstens_24_stunden(tmp_path, monkeypatch, spaeter, angelegt):
    a = offener_shop(tmp_path, monkeypatch)
    verknuepfe(a, SPIELER_A)
    felder = _uebersicht_fuer(a)
    a.uhr.vor(seconds=spaeter.total_seconds())
    antwort = sende(a.client, "/shop/bestellt", _bestellt_daten(**felder))
    if angelegt:
        assert antwort.status_code == 303, hinweise(antwort.text)
        assert [z["nummer"] for z in _bestellungen(a)] == [felder["nummer"]]
    else:
        _abgewiesen(a, antwort, felder["nummer"])


def test_eine_absage_verlaengert_die_frist_der_nummer_nicht(tmp_path, monkeypatch):
    """Kommt die Übersicht wegen einer Absage wieder, trägt sie die ERSTE Ausgabezeit -
    sonst hielte ein Spieler eine Nummer mit einer Absage am Tag beliebig lange am Leben."""
    a = offener_shop(tmp_path, monkeypatch)
    verknuepfe(a, SPIELER_A)
    felder = _uebersicht_fuer(a)
    a.uhr.vor(hours=23)
    wieder = sende(a.client, "/shop/bestellt", _bestellt_daten(**felder, kenntnis=""))
    assert wieder.status_code == 400 and hinweise(wieder.text) == [S.SATZ_ZUSTIMMUNG]
    neu = {name: _feld(wieder.text, name) for name in ("nummer", "zeichen", "ausgabe")}
    assert neu == {name: felder[name] for name in neu}
    a.uhr.vor(hours=2)
    _abgewiesen(a, sende(a.client, "/shop/bestellt", _bestellt_daten(**neu, stand=STAND)),
                felder["nummer"])


def test_jeder_lauf_zieht_seinen_eigenen_schluessel():
    """Ohne Schlüssel von außen zieht create_app ihn selbst: 32 Byte, je Lauf neu. Das
    trägt, weil die Seite in EINEM Prozess läuft (test_betrieb: uvicorn ohne --workers)."""
    eins, zwei = (create_app(probe_einstellungen(), quelle=Attrappe(), uhr=Uhr())
                  .state.laufzeit.schluessel for _ in range(2))
    assert len(eins) == len(zwei) == 32 and eins != zwei
    assert PROBE_SCHLUESSEL not in (eins, zwei)


def test_datenbankfehler_beim_anlegen_zeigt_einen_satz(tmp_path, monkeypatch):
    a = offener_shop(tmp_path, monkeypatch)
    verknuepfe(a, SPIELER_A)
    a.quelle.eigen_fehler_bei[S.EIGEN_BESTELLUNG_ANLEGEN] = DatenFehler(
        SATZ_NICHT_ERREICHBAR, "Probe")
    antwort = sende(a.client, "/shop/bestellt", _bestellt_daten())
    assert antwort.status_code == 200 and hinweise(antwort.text) == [SATZ_NICHT_ERREICHBAR]


# --- Die Riegel des Satzes, je einer -----------------------------------------------------------

def _eigen(**einstellungen) -> EigenesSchema:
    eigen = EigenesSchema()
    eigen.lege("shop_einstellungen", {**EINSTELLUNGEN, **einstellungen})
    for zeile in SORTIMENT:
        eigen.lege("shop_sortiment", zeile)
    return eigen


class _Quelle(Attrappe):
    def __init__(self, eigen: EigenesSchema) -> None:
        super().__init__()
        self.eigen = eigen


def _lege(eigen: EigenesSchema, **anders) -> str | None:
    werte = dict(ich=SPIELER_A, angaben=S.Angaben("gold10", 1000, 0, "", MAIL),
                 empfaenger=SPIELER_A, empfaenger_name="", fassung=FASSUNG,
                 paypal_link=PAYPAL, jetzt=START, nummer=NUMMER, stand=naiv(START))
    werte.update(anders)
    return S.lege_an(_Quelle(eigen), **werte)


def test_ausgangszustand_legt_an():
    eigen = _eigen()
    assert _lege(eigen) is not None and len(eigen.zeilen("bestellungen")) == 1


@pytest.mark.parametrize("einstellungen, anders", [
    ({"offen": 0}, {}),
    ({"postfach_bereit": 0}, {}),
    ({"fassung": "2026-11-01"}, {}),
    ({"fassung": ""}, {"fassung": ""}),
    ({"paypal_link": "https://paypal.me/Andere"}, {}),
    ({"betreiber_name": ""}, {}),
    ({"betreiber_anschrift": ""}, {}),
    ({"betreiber_mail": ""}, {}),
    ({}, {"angaben": S.Angaben("gold10", 900, 0, "", MAIL)}),
    ({}, {"angaben": S.Angaben("gibtsnicht", 1000, 0, "", MAIL)}),
    ({}, {"angaben": S.Angaben("kaffee", 99, 99, "", MAIL)}),
    ({}, {"angaben": S.Angaben("kaffee", 10001, 10001, "", MAIL)}),
    ({}, {"angaben": S.Angaben("kaffee", 500, 600, "", MAIL)}),
    ({}, {"angaben": S.Angaben("gutschein5", 500, 0, "Berta", MAIL), "empfaenger": SPIELER_B}),
    # Der Artikel eine Millisekunde nach dem gezeigten Stand geändert (recht-3).
    ({}, {"stand": naiv(START) - timedelta(milliseconds=1)}),
], ids=["zu", "postfach", "andere-fassung", "leere-fassung", "anderer-paypal-link",
        "ohne-betreiber", "ohne-anschrift", "ohne-betreibermail", "anderer-preis",
        "unbekannter-artikel", "kaffee-zu-wenig", "kaffee-zu-viel", "kaffee-betrag-ungleich",
        "geschenk-nicht-verschenkbar", "anderer-stand"])
def test_jeder_riegel_im_satz_greift_allein(einstellungen, anders):
    eigen = _eigen(**einstellungen)
    assert _lege(eigen, **anders) is None
    assert eigen.zeilen("bestellungen") == []


def test_inaktiver_artikel_wird_nicht_angelegt():
    eigen = EigenesSchema()
    eigen.lege("shop_einstellungen", dict(EINSTELLUNGEN))
    eigen.lege("shop_sortiment", artikel("gold10", aktiv=0))
    assert _lege(eigen) is None
    eigen.entferne("shop_sortiment", "gold10")
    eigen.lege("shop_sortiment", artikel("gold10"))
    assert _lege(eigen) is not None                        # Gegenrichtung


def test_grenze_offener_bestellungen_zaehlt_nur_offene_eigene():
    eigen = _eigen(max_offene=2)
    eigen.lege("bestellungen", bestellung("FM-1", SPIELER_A), bestellung("FM-2", SPIELER_A),
               bestellung("FM-3", SPIELER_A), bestellung("FM-4", SPIELER_A),
               bestellung("FM-5", SPIELER_B), bestellung("FM-6", SPIELER_B))
    # FM-1 neu (ohne Zeile), FM-2 eingegangen: zwei offene - die Grenze ist erreicht.
    eigen.lege("bestellstand", stand("FM-2", "eingegangen"),
               stand("FM-3", "bezahlt", bezahlt=START), stand("FM-4", "storniert"))
    assert _lege(eigen) is None
    # Wird eine davon bezahlt, ist wieder Platz; fremde offene zählen nie.
    eigen.entferne("bestellstand", "FM-2")
    eigen.lege("bestellstand", stand("FM-2", "bezahlt", bezahlt=START))
    assert _lege(eigen) is not None


def test_schnappschuss_nimmt_preis_und_inhalt_aus_der_tabelle():
    eigen = _eigen()
    nummer = _lege(eigen, angaben=S.Angaben("kaffee", 777, 777, "", MAIL))
    [zeile] = eigen.zeilen("bestellungen")
    assert (zeile["nummer"], zeile["preis_cent"], zeile["art"]) == (nummer, 777, "kaffeekasse")


def test_nummer_eines_anderen_wird_einmal_neu_gezogen(monkeypatch):
    eigen = _eigen()
    eigen.lege("bestellungen", bestellung("FM-22222222", SPIELER_B))
    folge = iter(["FM-33333333"])
    monkeypatch.setattr(S, "neue_nummer", lambda: next(folge))
    assert _lege(eigen, nummer="FM-22222222") == "FM-33333333"
    assert {z["nummer"]: z["spieler"] for z in eigen.zeilen("bestellungen")} == {
        "FM-22222222": SPIELER_B, "FM-33333333": SPIELER_A}
    # Auch die neu gezogene belegt: kein dritter Versuch, sondern ein Fehler.
    eigen.lege("bestellungen", bestellung("FM-44444444", SPIELER_B))
    folge2 = iter(["FM-44444444", "FM-55555555"])
    monkeypatch.setattr(S, "neue_nummer", lambda: next(folge2))
    with pytest.raises(Doppelt):
        _lege(eigen, nummer="FM-22222222")
    assert next(folge2) == "FM-55555555"


@pytest.mark.parametrize("max_offene", [3, 1])
def test_meine_nummer_noch_einmal_legt_nichts_an(monkeypatch, max_offene):
    """seite-3 am Satz: Dieselbe Nummer zweimal - die zweite gibt die Nummer zurück, ohne
    Zeile und ohne neu zu ziehen; auch wenn die erste die Grenze offener gefüllt hat."""
    eigen = _eigen(max_offene=max_offene)
    monkeypatch.setattr(S, "neue_nummer", lambda: pytest.fail("neu gezogen"))
    assert _lege(eigen) == NUMMER
    assert _lege(eigen) == NUMMER
    assert [z["nummer"] for z in eigen.zeilen("bestellungen")] == [NUMMER]
    # Gegenrichtung: Eine andere Nummer an der Grenze ist ein Riegel, keine Rückgabe.
    if max_offene == 1:
        assert _lege(eigen, nummer="FM-ZZZZZZZZ") is None


_FOERDERER = S.Angaben("foerderer", 1050, 0, "", MAIL)
_FOERDERER_FUER_B = S.Angaben("foerderer", 1050, 0, "Berta", MAIL)
_BALD = START + timedelta(days=5)


@pytest.mark.parametrize("spiegel, bestellt, angaben, empfaenger, angelegt", [
    ([_spiegel(SPIELER_A, "stifter", START + timedelta(milliseconds=1))], [], _FOERDERER,
     SPIELER_A, False),
    ([_spiegel(SPIELER_A, "stifter", START)], [], _FOERDERER, SPIELER_A, True),
    ([_spiegel(SPIELER_A, "foerderer", _BALD)], [], _FOERDERER, SPIELER_A, True),
    ([_spiegel(SPIELER_B, "stifter", _BALD)], [], _FOERDERER, SPIELER_A, True),
    ([_spiegel(SPIELER_B, "stifter", _BALD)], [], _FOERDERER_FUER_B, SPIELER_B, False),
    ([_spiegel(SPIELER_A, "stifter", _BALD)], [], S.Angaben("gold10", 1000, 0, "", MAIL),
     SPIELER_A, True),
    ([], [(_mitglied_bestellt("FM-S", SPIELER_A, "stifter"), None)], _FOERDERER, SPIELER_A,
     False),
    ([], [(_mitglied_bestellt("FM-S", SPIELER_A, "stifter"), "eingegangen")], _FOERDERER,
     SPIELER_A, False),
    ([], [(_mitglied_bestellt("FM-S", SPIELER_A, "stifter"), "bezahlt")], _FOERDERER,
     SPIELER_A, False),
    ([], [(_mitglied_bestellt("FM-S", SPIELER_A, "stifter"), "freigeschaltet")], _FOERDERER,
     SPIELER_A, True),
    ([], [(_mitglied_bestellt("FM-S", SPIELER_A, "stifter"), "storniert")], _FOERDERER,
     SPIELER_A, True),
    ([], [(_mitglied_bestellt("FM-S", SPIELER_A, "foerderer"), None)], _FOERDERER, SPIELER_A,
     True),
    ([], [(_mitglied_bestellt("FM-S", SPIELER_B, "stifter", empfaenger=SPIELER_A), None)],
     _FOERDERER, SPIELER_A, True),
    ([], [(_mitglied_bestellt("FM-S", SPIELER_A, "stifter", empfaenger=SPIELER_B), None)],
     _FOERDERER, SPIELER_A, True),
    ([], [(_mitglied_bestellt("FM-S", SPIELER_A, "stifter", empfaenger=SPIELER_B), None)],
     _FOERDERER_FUER_B, SPIELER_B, False),
    ([], [(_mitglied_bestellt("FM-S", SPIELER_C, "stifter", empfaenger=SPIELER_B), None)],
     _FOERDERER_FUER_B, SPIELER_B, True),
    ([], [(bestellung("FM-G", SPIELER_A), None)], _FOERDERER, SPIELER_A, True),
], ids=["laeuft-andere-stufe", "genau-jetzt-abgelaufen", "dieselbe-stufe-verlaengert",
        "fremder-spieler", "geschenk-an-einen-mit-anderer-stufe", "goldmark-geht-immer",
        "bestellt-neu", "bestellt-eingegangen", "bestellt-bezahlt", "bestellt-freigeschaltet",
        "bestellt-storniert", "bestellt-dieselbe-stufe", "von-einem-anderen-fuer-mich-bestellt",
        "von-mir-fuer-einen-anderen-bestellt", "von-mir-fuer-b-bestellt-und-geschenkt",
        "von-c-fuer-b-bestellt-und-von-mir-geschenkt", "goldmark-bestellt"])
def test_stufenwechsel_riegelt_im_satz(spiegel, bestellt, angaben, empfaenger, angelegt):
    """takt-2 und recht-1: Eine ANDERE Stufe erst nach dem Ende der laufenden; dieselbe Stufe
    verlängert. Am SATZ geprüft - die Route sagt es vorher schon (doppelter Riegel). Eine
    offene Bestellung riegelt nur, wenn der Käufer sie SELBST angelegt hat (nD-1)."""
    eigen = _eigen()
    for zeile in spiegel:
        eigen.lege("mitglieder_spiegel", zeile)
    for zeile, zustand in bestellt:
        eigen.lege("bestellungen", zeile)
        if zustand:
            eigen.lege("bestellstand", stand(zeile["nummer"], zustand,
                                             bezahlt=START if zustand != "storniert" else None))
    vorher = len(eigen.zeilen("bestellungen"))
    ergebnis = _lege(eigen, angaben=angaben, empfaenger=empfaenger)
    assert (ergebnis is not None) is angelegt
    assert len(eigen.zeilen("bestellungen")) == vorher + (1 if angelegt else 0)


@pytest.mark.parametrize("spiegel, bestellt, erwartet", [
    ([_spiegel(SPIELER_A, "stifter", _BALD)], [], ("stifter", _BALD)),
    ([], [(_mitglied_bestellt("FM-S", SPIELER_A, "stifter"), None)], ("stifter", None)),
    ([], [(_mitglied_bestellt("FM-S", SPIELER_A, "stifter"), "bezahlt")], ("stifter", None)),
    ([], [(_mitglied_bestellt("FM-S", SPIELER_A, "stifter"), "freigeschaltet")], None),
    ([], [(_mitglied_bestellt("FM-S", SPIELER_B, "stifter", empfaenger=SPIELER_A), None)],
     None),
    ([], [(_mitglied_bestellt("FM-S", SPIELER_A, "stifter", empfaenger=SPIELER_B), None)], None),
    ([], [(bestellung("FM-G", SPIELER_A), None)], None),
    ([_spiegel(SPIELER_A, "foerderer", _BALD)], [], None),
    ([_spiegel(SPIELER_A, "stifter", START)], [], None),
], ids=["laeuft", "bestellt", "bestellt-bezahlt", "bestellt-freigeschaltet",
        "von-einem-anderen-fuer-mich", "von-mir-fuer-einen-anderen", "goldmark-bestellt",
        "dieselbe-stufe", "abgelaufen"])
def test_andere_stufe_vorab_wie_der_satz(spiegel, bestellt, erwartet):
    """Die Frage vorab hat dieselben Bedingungen wie der Riegel im Satz - Fall für Fall.
    Gefragt wird für A als Käufer und Empfänger."""
    eigen = _eigen()
    for zeile in spiegel:
        eigen.lege("mitglieder_spiegel", zeile)
    for zeile, zustand in bestellt:
        eigen.lege("bestellungen", zeile)
        if zustand:
            eigen.lege("bestellstand", stand(zeile["nummer"], zustand, bezahlt=START))
    assert S.andere_stufe(_Quelle(eigen), ich=SPIELER_A, empfaenger=SPIELER_A,
                          stufe="foerderer", jetzt=START) == erwartet


def test_andere_stufe_vorab_beim_geschenk_nur_die_eigene_bestellung():
    """nD-1 vorab: A fragt für B. Bestellt hat B's Stifter erst C, dann A selbst."""
    eigen = _eigen()
    eigen.lege("bestellungen", _mitglied_bestellt("FM-C", SPIELER_C, "stifter",
                                                 empfaenger=SPIELER_B))
    frage = dict(ich=SPIELER_A, empfaenger=SPIELER_B, stufe="foerderer", jetzt=START)
    assert S.andere_stufe(_Quelle(eigen), **frage) is None
    eigen.lege("bestellungen", _mitglied_bestellt("FM-A", SPIELER_A, "stifter",
                                                 empfaenger=SPIELER_B))
    assert S.andere_stufe(_Quelle(eigen), **frage) == ("stifter", None)


def test_nummer_hat_die_form_des_vertrags():
    nummern = {S.neue_nummer() for _ in range(200)}
    assert len(nummern) == 200
    assert all(re.fullmatch(r"FM-[23456789ABCDEFGHJKLMNPQRSTUVWXYZ]{8}", n) for n in nummern)
    assert S.ALPHABET == "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"


# --- Deine Bestellungen ---------------------------------------------------------------------------

def test_liste_zeigt_nur_die_eigenen_mit_stand_und_zahllink(tmp_path, monkeypatch):
    a = offener_shop(tmp_path, monkeypatch,
                     einstellungen={"qr_png": S.PNG_KOPF + b"bild", "qr_geaendert_am": naiv(START)})
    eigen = a.quelle.eigen
    eigen.lege("bestellungen",
               bestellung("FM-NEU", SPIELER_A, preis_cent=1050),
               bestellung("FM-EIN", SPIELER_A, preis_cent=500, angelegt=START - timedelta(hours=1)),
               bestellung("FM-BEZ", SPIELER_A, angelegt=START - timedelta(hours=2)),
               bestellung("FM-FREMD", SPIELER_B))
    eigen.lege("bestellstand", stand("FM-EIN", "eingegangen"),
               stand("FM-BEZ", "freigeschaltet", bezahlt=START))
    verknuepfe(a, SPIELER_A)
    html = a.client.get("/shop/bestellungen").text
    assert "FM-FREMD" not in html
    assert re.findall(r'<span class="nummer">([^<]+)</span>', html) == ["FM-NEU", "FM-EIN",
                                                                         "FM-BEZ"]
    links = re.findall(r'href="(https://paypal\.me/[^"]+)"', html)
    assert links == ["https://paypal.me/ProbeKasse/10.50EUR", "https://paypal.me/ProbeKasse/5EUR"]
    assert S.STAND_WORTE["eingegangen"] in html and S.STAND_WORTE["freigeschaltet"] in html
    assert "Bestellnummer in die Mitteilung" in html and "binnen zweier Tage" in html
    assert '<img class="qr" src="/shop/qr.png"' in html


def test_liste_ohne_gueltigen_link_ohne_zahllink(tmp_path, monkeypatch):
    a = offener_shop(tmp_path, monkeypatch, einstellungen={"paypal_link": "javascript:x"})
    a.quelle.eigen.lege("bestellungen", bestellung("FM-NEU", SPIELER_A))
    verknuepfe(a, SPIELER_A)
    html = a.client.get("/shop/bestellungen").text
    assert "FM-NEU" in html and "paypal.me" not in html and "javascript" not in html
    assert "/shop/qr.png" not in html


def test_liste_fragt_nur_nach_der_kennung_der_sitzung(tmp_path, monkeypatch):
    a = offener_shop(tmp_path, monkeypatch)
    verknuepfe(a, SPIELER_A)
    a.client.get("/shop/bestellungen", params={"spieler": SPIELER_B})
    [aufruf] = [z for z in a.quelle.aufrufe if z[1] == S.EIGEN_EIGENE_BESTELLUNGEN]
    assert aufruf[2]["ich"] == SPIELER_A and aufruf[2]["grenze"] == aufruf[3] == S.LISTE + 1


# --- QR-Bild --------------------------------------------------------------------------------------

def test_qr_nur_als_png_mit_eigenem_cachekopf():
    a = baue()
    bild = S.PNG_KOPF + b"rest-des-bildes"
    a.quelle.eigen.lege("shop_einstellungen", {**EINSTELLUNGEN, "qr_png": bild,
                                               "qr_geaendert_am": naiv(START)})
    antwort = a.client.get("/shop/qr.png")
    assert antwort.status_code == 200 and antwort.content == bild
    assert antwort.headers["content-type"] == "image/png"
    assert antwort.headers["cache-control"] == "no-cache"
    etag = antwort.headers["etag"]
    nochmal = a.client.get("/shop/qr.png", headers={"if-none-match": etag})
    assert nochmal.status_code == 304 and nochmal.content == b""
    assert antwort.headers["x-content-type-options"] == "nosniff"


@pytest.mark.parametrize("bild", [None, b"", b"<svg xmlns='x'><script/></svg>", b"GIF89a....",
                                  S.PNG_KOPF[:-1]])
def test_qr_ohne_png_ist_404(bild):
    a = baue()
    a.quelle.eigen.lege("shop_einstellungen", {**EINSTELLUNGEN, "qr_png": bild})
    antwort = a.client.get("/shop/qr.png")
    assert antwort.status_code == 404 and antwort.headers["content-type"].startswith("text/html")


def _qr_abfragen(a) -> int:
    return len([z for z in a.quelle.aufrufe if z[1] == S.EIGEN_QR])


def test_qr_geht_ueber_den_zwischenspeicher():
    """Punkt 11 (Entscheidung 01.12.2026): /shop/qr.png ist öffentlich und liest wie jede
    öffentliche Seite über den Zwischenspeicher. Eine Flut von Anfragen - auch die Nachfrage
    mit ETag - gibt höchstens EINE Abfrage je Frist an das eigene Schema. Ein neues Bild
    gilt nach höchstens einer Frist; bis dahin kommt das alte. Die Frist setzt die Probe
    selbst."""
    a = baue(zwischenspeicher_sekunden=60)
    alt = S.PNG_KOPF + b"altes-bild"
    a.quelle.eigen.lege("shop_einstellungen", {**EINSTELLUNGEN, "qr_png": alt,
                                               "qr_geaendert_am": naiv(START)})
    erste = a.client.get("/shop/qr.png")
    assert erste.status_code == 200 and erste.content == alt
    etag = erste.headers["etag"]
    for _ in range(5):
        assert a.client.get("/shop/qr.png").content == alt
        nachfrage = a.client.get("/shop/qr.png", headers={"if-none-match": etag})
        assert nachfrage.status_code == 304
    assert _qr_abfragen(a) == 1

    neu = S.PNG_KOPF + b"neues-bild"
    a.quelle.eigen.schreibe("UPDATE shop_einstellungen SET qr_png = :bild "
                            "WHERE schluessel = 'shop'", {"bild": neu})
    a.uhr.vor(seconds=59)
    assert a.client.get("/shop/qr.png", headers={"if-none-match": etag}).status_code == 304
    assert a.client.get("/shop/qr.png").content == alt
    assert _qr_abfragen(a) == 1
    a.uhr.vor(seconds=1)
    frisch = a.client.get("/shop/qr.png", headers={"if-none-match": etag})
    assert frisch.status_code == 200 and frisch.content == neu
    assert frisch.headers["etag"] != etag
    assert _qr_abfragen(a) == 2


def test_qr_nach_dem_ersten_hochladen_hoechstens_eine_frist_404():
    """Die Kehrseite, so entschieden: Ohne Bild merkt sich der Zwischenspeicher das Fehlen.
    Die Liste der Bestellungen zeigt das Bild schon (sie liest frisch), /shop/qr.png gibt
    bis zum Ende der Frist noch 404."""
    a = baue(zwischenspeicher_sekunden=60)
    a.quelle.eigen.lege("shop_einstellungen", {**EINSTELLUNGEN, "qr_png": None})
    assert a.client.get("/shop/qr.png").status_code == 404
    bild = S.PNG_KOPF + b"erstes-bild"
    a.quelle.eigen.schreibe("UPDATE shop_einstellungen SET qr_png = :bild "
                            "WHERE schluessel = 'shop'", {"bild": bild})
    a.uhr.vor(seconds=59)
    assert a.client.get("/shop/qr.png").status_code == 404
    a.uhr.vor(seconds=1)
    antwort = a.client.get("/shop/qr.png")
    assert antwort.status_code == 200 and antwort.content == bild
    assert _qr_abfragen(a) == 2


# --- Aufräumen ------------------------------------------------------------------------------------

def test_stornierte_nach_der_frist_geloescht_bezahlte_bleiben():
    uhr = Uhr()
    quelle = Attrappe()
    eigen = quelle.eigen
    alt = START - timedelta(days=5)
    for nummer in ("FM-WEG", "FM-GRENZE", "FM-BEZAHLT", "FM-OFFEN", "FM-NEU"):
        eigen.lege("bestellungen", bestellung(nummer, SPIELER_A))
    eigen.lege("bestellstand",
               stand("FM-WEG", "storniert", geaendert=alt - timedelta(milliseconds=1)),
               stand("FM-GRENZE", "storniert", geaendert=alt),
               stand("FM-BEZAHLT", "storniert", geaendert=alt - timedelta(days=9),
                     bezahlt=alt - timedelta(days=10)),
               stand("FM-OFFEN", "eingegangen", geaendert=alt - timedelta(days=9)))
    assert S.raeume_stornierte_auf(quelle, uhr, 5) == 1
    assert [z["nummer"] for z in eigen.zeilen("bestellungen")] == [
        "FM-BEZAHLT", "FM-GRENZE", "FM-NEU", "FM-OFFEN"]
    [aufruf] = quelle.geschrieben(S.EIGEN_STORNIERTE_LOESCHEN)
    assert aufruf[2] == {"grenze": naiv(alt)}


def test_der_takt_loescht_stornierte_ohne_besucher():
    from spielerseite.tests.test_sitzung import warte_bis
    a = baue(stornierte_loeschen_tage=4)
    a.quelle.eigen.lege("bestellungen", bestellung("FM-WEG", SPIELER_A))
    a.quelle.eigen.lege("bestellstand", stand("FM-WEG", "storniert",
                                              geaendert=START - timedelta(days=5)))
    with a.client:
        assert warte_bis(lambda: a.quelle.geschrieben(S.EIGEN_STORNIERTE_LOESCHEN))
    [aufruf] = a.quelle.geschrieben(S.EIGEN_STORNIERTE_LOESCHEN)
    assert aufruf[2] == {"grenze": naiv(START - timedelta(days=4))}
    assert _bestellungen(a) == []


# --- Tafeln über die eigenen Tabellen -----------------------------------------------------------

_SCHREIBEND = re.compile(r"^\s*(?:INSERT\s+INTO|UPDATE|DELETE\s+FROM)\s+([a-z_]+)", re.I)
_TABELLEN = re.compile(r"\b(?:INTO|UPDATE|FROM|JOIN)\s+([a-z_]+)")
# Die EINE Gestalt, in der ``rechte`` in einem Satz der Seite stehen darf: als Spalte von
# bestellungen im INSERT, gefüllt an DERSELBEN Stelle des SELECT mit genau ``s.rechte`` aus
# ``shop_sortiment s`` - eine Kopie in der Datenbank, die nie nach Python zurückkommt. Nur
# dann werden die beiden herausgenommen; jedes weitere Vorkommen (ein WHERE, ein zweites
# SELECT, ein anderes Ziel) bleibt ein Befund, ebenso ``rechte`` aus einer anderen Spalte
# oder aus der Anfrage. Gesucht und verglichen wird OHNE Gross/Klein - MariaDB kennt
# RECHTE und rechte als dieselbe Spalte (Gutachten g4, Fund 3). Und ein Rest, der auf
# oberster Ebene ein UNION oder ein weiteres SELECT traegt, ist nie die Kopie: Dort
# kaeme eine zweite Zeile mit ``rechte`` aus der Anfrage dazu.
_KOPIE_RECHTE = re.compile(r"^INSERT INTO bestellungen \((?P<spalten>[^()]*)\) SELECT (?P<rest>.*)$",
                           re.S)
# Ein Stück des Satzes: Text in Hochkommas am Stück, ein Wort, Leerraum oder ein Zeichen.
_STUECK = re.compile(r"'(?:[^']|'')*'|\w+|\s+|.", re.S)
# Was einen zweiten Satz an den Rest haengt: ein weiteres SELECT und die Mengenwoerter.
_ZWEITER_SATZ = {"SELECT", "UNION", "INTERSECT", "EXCEPT"}


def _oberste_teile(text: str) -> tuple[list[str], str]:
    """Zerlegt an den Kommas der obersten Ebene bis zum obersten FROM; Klammern und
    CASE ... END zählen mit. Gibt die Teile und den Rest ab diesem FROM zurück."""
    teile, teil, tiefe = [], "", 0
    for stueck in _STUECK.finditer(text):
        zeichen = stueck.group()
        wort = zeichen.upper()
        if tiefe == 0 and wort == "FROM":
            return teile + [teil.strip()], text[stueck.start():]
        if tiefe == 0 and zeichen == ",":
            teile.append(teil.strip())
            teil = ""
            continue
        if zeichen == "(" or wort == "CASE":
            tiefe += 1
        elif zeichen == ")" or wort == "END":
            tiefe -= 1
        teil += zeichen
    return teile + [teil.strip()], ""


def _zweiter_satz_oben(text: str) -> bool:
    """Steht auf oberster Ebene (ausserhalb von Klammern) ein weiteres SELECT oder UNION?"""
    tiefe = 0
    for stueck in _STUECK.finditer(text):
        zeichen = stueck.group()
        if zeichen == "(":
            tiefe += 1
        elif zeichen == ")":
            tiefe -= 1
        elif tiefe == 0 and zeichen.upper() in _ZWEITER_SATZ:
            return True
    return False


def _ohne_kopie_der_rechte(satz: str) -> str:
    kopie = _KOPIE_RECHTE.match(satz)
    if not kopie:
        return satz
    spalten, _ = _oberste_teile(kopie.group("spalten"))
    ausdruecke, rest = _oberste_teile(kopie.group("rest"))
    klein = [spalte.lower() for spalte in spalten]
    if (klein.count("rechte") != 1 or len(spalten) != len(ausdruecke)
            or ausdruecke[klein.index("rechte")].lower() != "s.rechte"
            or not re.match(r"FROM shop_sortiment s\b", rest)
            or _zweiter_satz_oben(rest)):
        return satz
    stelle = klein.index("rechte")
    return " ".join(spalten[:stelle] + spalten[stelle + 1:]
                    + ausdruecke[:stelle] + ausdruecke[stelle + 1:] + [rest])


def _befunde_eigen(saetze: dict[str, str], tabellen: dict[str, ET.Tabelle]) -> list[str]:
    """Was an den EIGEN_-Sätzen gegen "eine Tabelle, ein Schreiber" verstößt."""
    befunde = []
    for name, satz in sorted(saetze.items()):
        ziel = _SCHREIBEND.match(satz)
        if ziel and tabellen.get(ziel.group(1), ET.Tabelle("manager", ())).schreiber != "seite":
            befunde.append(name + " schreibt " + ziel.group(1))
        unbekannt = set(_TABELLEN.findall(satz)) - set(tabellen)
        if unbekannt:
            befunde.append(name + " nennt " + ", ".join(sorted(unbekannt)))
        if re.search(r"\brechte\b", _ohne_kopie_der_rechte(satz), re.I):
            befunde.append(name + " liest rechte")
    return befunde


def test_eigene_saetze_schreiben_nur_tabellen_der_seite():
    saetze = sql_konstanten("EIGEN_")
    assert len(saetze) >= 19
    assert _befunde_eigen(saetze, ET.lade()) == []
    # Die Seite liest die Tabellen des Managers wirklich - die Tafel sieht sie.
    gelesen = {t for s in saetze.values() for t in _TABELLEN.findall(s)}
    assert {"shop_einstellungen", "shop_sortiment", "bestellstand", "mitglieder_spiegel",
            "bestellungen"} <= gelesen


@pytest.mark.parametrize("satz, befund", [
    ("UPDATE shop_sortiment SET preis_cent = 1", "X schreibt shop_sortiment"),
    ("INSERT INTO bestellstand (nummer) VALUES (:n)", "X schreibt bestellstand"),
    ("DELETE FROM mitglieder_spiegel WHERE spieler = :ich", "X schreibt mitglieder_spiegel"),
    ("  insert into shop_einstellungen (offen) values (1)", "X schreibt shop_einstellungen"),
    ("SELECT rechte FROM shop_sortiment", "X liest rechte"),
    ("SELECT b.rechte FROM bestellungen b WHERE b.spieler = :ich", "X liest rechte"),
    ("INSERT INTO bestellungen (nummer, rechte) SELECT :n, s.rechte FROM shop_sortiment s "
     "WHERE s.rechte <> ''", "X liest rechte"),
    ("INSERT INTO bestellungen (nummer, rechte) SELECT :n, s.rechte FROM shop_sortiment s "
     "UNION SELECT rechte, rechte FROM shop_sortiment", "X liest rechte"),
    ("INSERT INTO sitzungen (token_hash, spieler) SELECT s.rechte, :ich FROM shop_sortiment s",
     "X liest rechte"),
    # Die Stelle zählt: s.rechte füllt hier name (das die Seite zurückliest), und rechte
    # bekommt den Namen.
    ("INSERT INTO bestellungen (nummer, rechte, name) SELECT :n, s.name, s.rechte "
     "FROM shop_sortiment s", "X liest rechte"),
    # Die Spalte rechte aus der Anfrage statt aus dem Sortiment.
    ("INSERT INTO bestellungen (nummer, rechte) SELECT :n, :r FROM shop_sortiment s",
     "X liest rechte"),
    # Dasselbe gross geschrieben - fuer MariaDB dieselbe Spalte (Gutachten g4, Fund 3 B).
    ("INSERT INTO bestellungen (nummer, RECHTE) SELECT :n, :r FROM shop_sortiment s",
     "X liest rechte"),
    # Die erlaubte Kopie, und dahinter eine zweite Zeile mit rechte aus der Anfrage - nach
    # dem Herausnehmen stand kein rechte mehr da (Gutachten g4, Fund 3 A).
    ("INSERT INTO bestellungen (nummer, rechte) SELECT :n, s.rechte FROM shop_sortiment s "
     "UNION SELECT :n, :r", "X liest rechte"),
    ("INSERT INTO bestellungen (nummer, rechte) SELECT :n, s.rechte FROM shop_sortiment s "
     "UNION ALL SELECT :n, :r", "X liest rechte"),
    # s ist nicht das Sortiment.
    ("INSERT INTO bestellungen (nummer, rechte) SELECT :n, s.rechte FROM bestellungen s",
     "X liest rechte"),
    ("SELECT a FROM fremde_tabelle", "X nennt fremde_tabelle"),
])
def test_gegenprobe_der_schreibertafel(satz, befund):
    assert _befunde_eigen({"X": satz}, ET.lade()) == [befund]
    # Die erlaubte Gestalt: die Kopie im Anlegesatz - und der echte Satz hat genau sie.
    assert _befunde_eigen({"Z": "INSERT INTO bestellungen (nummer, rechte) SELECT :n, "
                                "s.rechte FROM shop_sortiment s"}, ET.lade()) == []
    # Kommas in Klammern und in CASE ... END verschieben die Stelle nicht.
    assert _befunde_eigen({"Z": "INSERT INTO bestellungen (nummer, preis_cent, name, rechte) "
                                "SELECT :n, CASE WHEN s.art IN ('a', 'b') THEN :b "
                                "ELSE s.preis_cent END, COALESCE(s.name, ','), s.rechte "
                                "FROM shop_sortiment s"}, ET.lade()) == []
    # Ohne Gross/Klein verglichen heisst auch: dieselbe Kopie in anderer Schreibweise ist
    # erlaubt - und eine Unterabfrage IN KLAMMERN ist kein zweiter Satz.
    assert _befunde_eigen({"Z": "INSERT INTO bestellungen (nummer, Rechte) SELECT :n, "
                                "s.RECHTE FROM shop_sortiment s"}, ET.lade()) == []
    assert _befunde_eigen({"Z": "INSERT INTO bestellungen (nummer, rechte) SELECT :n, "
                                "s.rechte FROM shop_sortiment s WHERE s.preis_cent IN "
                                "(SELECT preis_cent FROM shop_sortiment)"}, ET.lade()) == []
    assert re.search(r"\brechte\b", S.EIGEN_BESTELLUNG_ANLEGEN)
    assert not re.search(r"\brechte\b", _ohne_kopie_der_rechte(S.EIGEN_BESTELLUNG_ANLEGEN),
                         re.I)
    # Gegenrichtung: Lesen der Managertabellen im schreibenden Satz der Seite ist erlaubt.
    assert _befunde_eigen({"Y": S.EIGEN_STORNIERTE_LOESCHEN}, ET.lade()) == []


def test_tabellenliste_ist_das_schema():
    eigen = EigenesSchema()
    tabellen = ET.lade()
    assert {name: list(t.spalten) for name, t in tabellen.items()} == eigen.spalten
    assert {name for name, t in tabellen.items() if t.schreiber == "seite"} == {
        "schema_stand", "sitzungen", "eingeloeste_codes", "bestellungen",
        "vertragserklaerungen", "entbannungsantraege", "ki_fragen", "webkonten",
        "konto_kennwoerter", "konto_sitzungen", "konto_geraete", "konto_vorgaenge",
        "mail_auftraege"}
    assert [name for name, t in tabellen.items() if t.manager_liest] == [
        "bestellungen", "vertragserklaerungen", "entbannungsantraege", "ki_fragen", "webkonten",
        "mail_auftraege"]
    # Jede Tabelle hat einen Schritt, und kein Schritt legt eine fremde an.
    angelegt = {re.match(r"CREATE TABLE IF NOT EXISTS ([a-z_]+)", s).group(1)
                for s in (schema.STAND_ANLEGEN, *schema.SCHRITTE)}
    assert angelegt == set(tabellen)


def test_rechte_je_konto_von_hand():
    rechte = ET.rechte(ET.lade(), "seite")
    voll = ("SELECT", "INSERT", "UPDATE", "DELETE", "CREATE")
    assert rechte == {"schema_stand": voll, "sitzungen": voll, "eingeloeste_codes": voll,
                      "shop_einstellungen": ("SELECT", "CREATE"),
                      "shop_sortiment": ("SELECT", "CREATE"), "bestellungen": voll,
                      "bestellstand": ("SELECT", "CREATE"),
                      "mitglieder_spiegel": ("SELECT", "CREATE"),
                      "vertragserklaerungen": voll, "impressum": ("SELECT", "CREATE"),
                      "entbannungsantraege": voll, "entbannungsstand": ("SELECT", "CREATE"),
                      "ki_fragen": voll, "ki_antworten": ("SELECT", "CREATE"),
                      "ki_einstellungen": ("SELECT", "CREATE"), "webkonten": voll,
                      "konto_kennwoerter": voll, "konto_sitzungen": voll, "konto_geraete": voll,
                      "konto_vorgaenge": voll, "mail_auftraege": voll,
                      "mail_stand": ("SELECT", "CREATE")}
    schreiben = ("SELECT", "INSERT", "UPDATE", "DELETE")
    assert ET.rechte(ET.lade(), "manager") == {
        "shop_einstellungen": schreiben, "shop_sortiment": schreiben,
        "bestellungen": ("SELECT",), "bestellstand": schreiben, "mitglieder_spiegel": schreiben,
        "vertragserklaerungen": ("SELECT",), "impressum": schreiben,
        "entbannungsantraege": ("SELECT",), "entbannungsstand": schreiben,
        "ki_fragen": ("SELECT",), "ki_antworten": schreiben, "ki_einstellungen": schreiben,
        # Kennwörter, Sitzungen, Geräte und Codes: kein Recht für den Manager.
        "webkonten": ("SELECT",), "mail_auftraege": ("SELECT",), "mail_stand": schreiben}


def test_tabellenliste_ist_einfaches_json_fuer_powershell():
    roh = ET.DATEI.read_bytes()
    assert roh == roh.decode("ascii").encode("ascii") and b"\r" not in roh
    assert set(json.loads(roh)) == {"zweck", "tabellen"}


@pytest.mark.parametrize("inhalt, grund", [
    ('{"tabellen": {}}', "leer"),
    ('{"tabellen": {"Gross": {"schreiber": "seite", "spalten": ["a"]}}}', "kein Tabellenname"),
    ('{"tabellen": {"t": {"schreiber": "plugin", "spalten": ["a"]}}}', "Schreiber"),
    ('{"tabellen": {"t": {"schreiber": "seite", "spalten": ["a", "a"]}}}', "doppelt"),
    ('{"tabellen": {"t": {"schreiber": "seite", "spalten": []}}}', "Namensliste"),
    ('{"tabellen": {"t": {"schreiber": "manager", "manager_liest": true, "spalten": ["a"]}}}',
     "manager_liest"),
    ('{"tabellen": {"t": {"schreiber": "seite", "spalten": ["a"], "rechte": "ALL"}}}',
     "unbekannte"),
])
def test_tabellenliste_weist_kaputte_ab(tmp_path, inhalt, grund):
    datei = tmp_path / "t.json"
    datei.write_text(inhalt, encoding="utf-8")
    with pytest.raises(ValueError, match=grund):
        ET.lade(datei)


def test_geschenkname_wird_klein_gefragt():
    quelle = Attrappe()
    quelle.spiel[N.SQL_KENNUNG_ZUM_NAMEN] = lambda w: (
        [{"spieler": SPIELER_B, "name": "Berta"}] if w["name"] == "berta" else [])
    assert N.kennung_zum_namen(quelle, "BeRtA") == (SPIELER_B, "Berta")
    [aufruf] = quelle.gefragt(N.SQL_KENNUNG_ZUM_NAMEN)
    assert aufruf[2] == {"name": "berta", "grenze": 1} and aufruf[3] == 1
