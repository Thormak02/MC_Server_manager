"""Gastkauf und Geschenke: Bestellungen gehören dem Konto, ein Gast braucht kein Minecraft-Konto."""
from __future__ import annotations

import re
from datetime import timedelta

import pytest
from argon2 import PasswordHasher

from spielerseite import kennwort as KW
from spielerseite import shop as S
from spielerseite import vorgaenge as VG
from spielerseite.seiten import anmeldung as A
from spielerseite.seiten import konto as KS
from spielerseite.tests.hilfen import (SPIELER_A, SPIELER_B, START, hinweise, konto_von, lege_konto,
                                       melde_an, naiv, sende, verknuepfe)
from spielerseite.tests.probenbank import Probenbank
from spielerseite.tests.shophilfen import EINSTELLUNGEN, bestellung, offener_shop, stand

MAIL = "gast" + chr(64) + "probe.example"


@pytest.fixture(autouse=True)
def _billig(monkeypatch):
    monkeypatch.setattr(KW, "_HASHER", PasswordHasher(time_cost=1, memory_cost=64, parallelism=1))
    KW._ersatz.cache_clear()


def _laden(tmp_path, monkeypatch, **anders):
    bank = Probenbank()
    bank.lege("spielernamen", {"spieler": SPIELER_A, "name": "Anna", "zuletzt": naiv(START)},
              {"spieler": SPIELER_B, "name": "Berta", "zuletzt": naiv(START)})
    return offener_shop(tmp_path, monkeypatch, quelle=bank, bremse_je_adresse=20, **anders)


def _code(a, art=VG.MAIL_GAST) -> str:
    return [z for z in a.quelle.eigen.zeilen("mail_auftraege") if z["art"] == art][-1]["code"]


def _feld(html: str, name: str) -> str:
    [wert] = re.findall(r'<input type="hidden" name="' + name + r'" value="([^"]*)">', html)
    return wert


def _bestelle(a, client, **angaben):
    """Übersicht und Bestellung wie im Browser: Jedes versteckte Feld geht so weiter, wie die
    Seite es zeigt. Gibt die Antwort und die Übersicht."""
    daten = {"artikel": "gold10", "preis": "1000", **angaben}
    html = sende(client, "/shop/uebersicht", daten)
    if html.status_code != 200:
        return html, html
    import html as H
    felder = {n: H.unescape(w) for n, w in re.findall(
        r'<input type="hidden" name="([a-z_]+)" value="([^"]*)">', html.text)}
    ja = dict.fromkeys(("kenntnis", "beginn", "erloeschen", "volljaehrig"), "ja")
    return sende(client, "/shop/bestellt", {**felder, **ja}), html


def _zeilen(a):
    angaben = {z["nummer"]: z for z in a.quelle.eigen.zeilen("bestell_angaben")}
    return [(b, angaben.get(b["nummer"])) for b in a.quelle.eigen.zeilen("bestellungen")]


# --- Der Weg eines Gastes -------------------------------------------------------------------------

def test_gast_vom_shop_bis_zur_bestellung(tmp_path, monkeypatch):
    a = _laden(tmp_path, monkeypatch)
    ziel = "/shop/bestellen?artikel=gold10"
    anmelden = a.client.get(a.client.get(ziel).headers["location"]).text
    gast = re.search(r'href="(/anmelden/gast[^"]*)"', anmelden).group(1)
    assert 'value="' + ziel + '"' in a.client.get(gast).text
    antwort = sende(a.client, "/anmelden/gast", {"mail": MAIL.upper(), "weiter": ziel})
    assert antwort.headers["location"] == "/anmelden/code"
    assert a.quelle.eigen.zeilen("webkonten") == []
    antwort = sende(a.client, "/anmelden/code", {"code": _code(a)})
    assert antwort.headers["location"] == ziel
    [konto] = a.quelle.eigen.zeilen("webkonten")
    assert (konto["mail"], konto["spieler"]) == (MAIL, None)
    assert a.quelle.eigen.zeilen("konto_kennwoerter") == []

    seite = a.client.get(ziel).text
    assert MAIL in seite and 'name="mein_name"' in seite and 'name="von"' in seite
    antwort, html = _bestelle(a, a.client, fuer_wen="mich", mein_name="berta")
    assert antwort.headers["location"] == "/shop/bestellungen", hinweise(antwort.text)
    assert "Berta" in html.text and "Das bist du?" in html.text
    [(zeile, angaben)] = _zeilen(a)
    assert (zeile["spieler"], zeile["empfaenger"], zeile["empfaenger_name"], zeile["mail"]) == (
        "", SPIELER_B, "Berta", MAIL)
    assert (angaben["konto"], angaben["geschenk"], angaben["von"], angaben["gruss"]) == (
        konto["konto"], 0, "", "")
    assert zeile["nummer"] in a.client.get("/shop/bestellungen").text


@pytest.mark.parametrize("artikel, preis", [("gutschein5", "500"), ("kaffee", "")])
def test_gutschein_und_kaffeekasse_brauchen_keinen_spielernamen(tmp_path, monkeypatch, artikel,
                                                                preis):
    a = _laden(tmp_path, monkeypatch)
    melde_an(a)
    antwort, _ = _bestelle(a, a.client, artikel=artikel, preis=preis, betrag="5")
    assert antwort.status_code == 303, hinweise(antwort.text)
    [(zeile, angaben)] = _zeilen(a)
    assert (zeile["spieler"], zeile["empfaenger"], zeile["preis_cent"]) == ("", "", 500)
    assert angaben["geschenk"] == 0


@pytest.mark.parametrize("artikel, preis", [("gold10", "1000"), ("foerderer", "1050")])
@pytest.mark.parametrize("angaben, satz", [
    ({"fuer_wen": "mich"}, S.SATZ_WER_DU), ({}, S.SATZ_WER_DU),
    ({"fuer_wen": "geschenk", "anonym": "ja"}, S.SATZ_WER_BEKOMMT),
    ({"fuer_wen": "mich", "mein_name": "Niemand"}, S.SATZ_UNBEKANNT)])
def test_gast_muss_bei_goldmark_und_mitgliedschaft_einen_spieler_nennen(
        tmp_path, monkeypatch, artikel, preis, angaben, satz):
    a = _laden(tmp_path, monkeypatch)
    melde_an(a)
    antwort, _ = _bestelle(a, a.client, artikel=artikel, preis=preis, **angaben)
    assert antwort.status_code == 400 and hinweise(antwort.text) == [satz]


def test_ohne_empfaenger_haelt_auch_der_satz_selbst(tmp_path, monkeypatch):
    a = _laden(tmp_path, monkeypatch)
    konto = lege_konto(a, MAIL)
    assert S.lege_an(a.quelle, kaeufer=S.Kaeufer(konto, MAIL, ""),
                     angaben=S.Angaben("gold10", 1000, 0, "", MAIL), empfaenger="",
                     empfaenger_name="", fassung=EINSTELLUNGEN["fassung"],
                     paypal_link=EINSTELLUNGEN["paypal_link"], jetzt=START,
                     nummer="FM-ABCDEFGH", stand=naiv(START)) is None
    assert a.quelle.eigen.zeilen("bestellungen") == []


# --- Solange die alten AGB gelten ------------------------------------------------------------------

def test_mit_den_alten_agb_kein_gastkauf(tmp_path, monkeypatch):
    """§ 1 und § 2 der bisherigen Fassungen verlangen ein verknüpftes Minecraft-Konto."""
    a = _laden(tmp_path, monkeypatch)
    monkeypatch.setattr(S, "FASSUNGEN_NUR_VERKNUEPFT", frozenset({EINSTELLUNGEN["fassung"]}))
    ziel = "/shop/bestellen?artikel=gold10"
    assert "/anmelden/gast" not in a.client.get("/anmelden?weiter=/shop").text
    melde_an(a)
    assert a.client.get(ziel).headers["location"].startswith("/verknuepfen?weiter=/shop/bestellen")
    antwort, _ = _bestelle(a, a.client, fuer_wen="mich", mein_name="Berta")
    assert antwort.status_code == 303 and a.quelle.eigen.zeilen("bestellungen") == []
    # Wer verknüpft ist, bestellt und verschenkt wie immer.
    verknuepfe(a, SPIELER_A)
    antwort, _ = _bestelle(a, a.client, fuer_wen="geschenk", empfaenger_name="Berta", gruss="Hallo")
    assert antwort.headers["location"] == "/shop/bestellungen"


def test_die_echten_alten_fassungen_sind_gesperrt():
    assert not S.gastkauf_offen("2026-11-30") and not S.gastkauf_offen("2026-12-04")
    assert S.gastkauf_offen("2026-12-24")
    assert not S.gastkauf_offen("") and S.gastkauf_offen("2026-12-27")


def test_gast_steht_nur_auf_dem_weg_in_den_shop(tmp_path, monkeypatch):
    a = _laden(tmp_path, monkeypatch)
    for weiter, da in (("/shop", True), ("/shop/bestellen?artikel=x", True), ("/profil", False),
                       ("", False), ("/shopping", False)):
        assert ("Als Gast bestellen" in a.client.get("/anmelden?weiter=" + weiter).text) is da


# --- Gastanmeldung: kein Weg am Passwort vorbei -------------------------------------------------------

def test_konto_mit_passwort_kommt_nicht_als_gast_hinein(tmp_path, monkeypatch):
    a = _laden(tmp_path, monkeypatch)
    lege_konto(a, MAIL, kennwort=KW.hashe("Ziegel und Moertel 7"))
    frei = a.neuer_client("10.0.0.2")
    antworten = [sende(c, "/anmelden/gast", {"mail": m}) for c, m in (
        (a.client, MAIL), (frei, "neu" + chr(64) + "probe.example"))]
    assert {(x.status_code, x.headers["location"]) for x in antworten} == {(303, "/anmelden/code")}
    seiten = [c.get("/anmelden/code").text.replace(m, "X") for c, m in (
        (a.client, MAIL), (frei, "neu" + chr(64) + "probe.example"))]
    assert seiten[0] == seiten[1]
    arten = {z["mail"]: (z["art"], z["code"]) for z in a.quelle.eigen.zeilen("mail_auftraege")}
    assert arten[MAIL] == (VG.MAIL_VORHANDEN, "")


def test_wiederkehrender_gast_kommt_mit_code_in_sein_konto(tmp_path, monkeypatch):
    a = _laden(tmp_path, monkeypatch)
    konto = lege_konto(a, MAIL)
    sende(a.client, "/anmelden/gast", {"mail": MAIL})
    assert sende(a.client, "/anmelden/code", {"code": _code(a)}).status_code == 303
    assert len(a.quelle.eigen.zeilen("webkonten")) == 1
    assert [z["konto"] for z in a.quelle.sitzungen.values()] == [konto]


def test_inzwischen_gesetztes_passwort_sperrt_den_gastcode(tmp_path, monkeypatch):
    a = _laden(tmp_path, monkeypatch)
    konto = lege_konto(a, MAIL)
    sende(a.client, "/anmelden/gast", {"mail": MAIL})
    a.quelle.eigen.lege("konto_kennwoerter", {"konto": konto, "kennwort": "x",
                                              "geaendert_am": naiv(START)})
    antwort = sende(a.client, "/anmelden/code", {"code": _code(a)})
    assert antwort.status_code == 409 and hinweise(antwort.text) == [A.SATZ_JETZT_MIT_PASSWORT]


def test_gast_legt_ein_passwort_fest_oder_loescht_sein_konto(tmp_path, monkeypatch):
    a = _laden(tmp_path, monkeypatch)
    melde_an(a)
    assert "Passwort festlegen" in a.client.get("/konto").text
    antwort = sende(a.client, "/konto/passwort", {"neu": "Fachwerk am Hafen 12"})
    assert antwort.headers["location"] == "/konto?fertig=passwort"
    # Ab jetzt braucht jede Änderung das bisherige.
    assert sende(a.client, "/konto/passwort", {"neu": "Noch ein anderes 3"}).status_code == 400
    gast = a.neuer_client("10.0.0.2")
    melde_an(a, "zweiter", gast)
    antwort = sende(gast, "/konto/loeschen")
    assert antwort.status_code == 400 and KS.SATZ_LOESCHEN_HAKEN in hinweise(antwort.text)
    assert sende(gast, "/konto/loeschen", {"sicher": "ja"}).status_code == 200
    # Mit Passwort hilft das Häkchen nicht.
    assert sende(a.client, "/konto/loeschen", {"sicher": "ja"}).status_code == 400


# --- Wem eine Bestellung gehört ---------------------------------------------------------------------

def test_gaeste_sehen_einander_nicht_und_teilen_keine_grenze(tmp_path, monkeypatch):
    a = _laden(tmp_path, monkeypatch, einstellungen={"max_offene": 1})
    b = a.neuer_client("10.0.0.2")
    melde_an(a, "eins")
    melde_an(a, "zwei", b)
    for client in (a.client, b):
        antwort, _ = _bestelle(a, client, artikel="gutschein5", preis="500")
        assert antwort.status_code == 303, hinweise(antwort.text)
    nummern = [z["nummer"] for z in a.quelle.eigen.zeilen("bestellungen")]
    sichtbar = [{n for n in nummern if n in c.get("/shop/bestellungen").text}
                for c in (a.client, b)]
    assert [len(s) for s in sichtbar] == [1, 1] and sichtbar[0] != sichtbar[1]
    antwort, _ = _bestelle(a, b, artikel="gutschein5", preis="500")
    assert antwort.status_code == 409                       # die eigene Grenze gilt


def test_alte_bestellung_bleibt_beim_spieler_und_wandert_nicht_mit_der_verknuepfung(
        tmp_path, monkeypatch):
    a = _laden(tmp_path, monkeypatch)
    a.quelle.eigen.lege("bestellungen", bestellung("FM-ALTALTAL", SPIELER_A))
    verknuepfe(a, SPIELER_A)
    antwort, _ = _bestelle(a, a.client)
    assert antwort.status_code == 303
    neue = next(z["nummer"] for z in a.quelle.eigen.zeilen("bestell_angaben"))
    text = a.client.get("/shop/bestellungen").text
    assert "FM-ALTALTAL" in text and neue in text
    # Ein anderes Konto holt sich das Minecraft-Konto: Die Bestellung des ersten Kontos (mit
    # dessen Mailadresse) bleibt dort.
    anderes = a.neuer_client("10.0.0.2")
    melde_an(a, "anderes", anderes)
    a.quelle.eigen.schreibe("UPDATE webkonten SET spieler = NULL WHERE spieler = :s", {"s": SPIELER_A})
    a.quelle.eigen.schreibe("UPDATE webkonten SET spieler = :s WHERE mail LIKE 'anderes%'",
                            {"s": SPIELER_A})
    text = anderes.get("/shop/bestellungen").text
    assert neue not in text and "FM-ALTALTAL" in text
    assert neue in a.client.get("/shop/bestellungen").text
    # Ist das erste Konto gelöscht, findet der Spieler sie wieder.
    a.quelle.eigen.entferne("webkonten", konto_von(SPIELER_A))
    assert neue in anderes.get("/shop/bestellungen").text


def test_angaben_machen_eine_fremde_bestellung_nie_zu_meiner(tmp_path, monkeypatch):
    """Eine Bestellung aus der Zeit vor den Konten hat keine Angaben. Träfe ihre Nummer die
    meiner Übersicht, gehörte sie sonst mir."""
    a = _laden(tmp_path, monkeypatch)
    a.quelle.eigen.lege("bestellungen", bestellung("FM-22222222", SPIELER_B))
    konto = lege_konto(a, MAIL)
    monkeypatch.setattr(S, "neue_nummer", lambda: "FM-33333333")
    nummer = S.lege_an(a.quelle, kaeufer=S.Kaeufer(konto, MAIL, ""),
                       angaben=S.Angaben("gold10", 1000, 0, "Anna", MAIL), empfaenger=SPIELER_A,
                       empfaenger_name="Anna", fassung=EINSTELLUNGEN["fassung"],
                       paypal_link=EINSTELLUNGEN["paypal_link"], jetzt=START,
                       nummer="FM-22222222", stand=naiv(START))
    assert nummer == "FM-33333333"
    assert [z["nummer"] for z in a.quelle.eigen.zeilen("bestell_angaben")] == ["FM-33333333"]


def test_angaben_ohne_bestellung_raeumt_der_takt(tmp_path, monkeypatch):
    a = _laden(tmp_path, monkeypatch, einstellungen={"max_offene": 0})
    melde_an(a)
    antwort, _ = _bestelle(a, a.client, fuer_wen="mich", mein_name="Berta")
    assert antwort.status_code == 409 and len(a.quelle.eigen.zeilen("bestell_angaben")) == 1
    assert S.raeume_verwaiste_angaben_auf(a.quelle, a.uhr) == 0
    a.uhr.vor(hours=1, seconds=1)
    assert S.raeume_verwaiste_angaben_auf(a.quelle, a.uhr) == 1


def test_nach_der_aufbewahrung_sind_auch_gruss_und_konto_leer(tmp_path, monkeypatch):
    a = _laden(tmp_path, monkeypatch)
    verknuepfe(a, SPIELER_A)
    _bestelle(a, a.client, fuer_wen="geschenk", empfaenger_name="Berta", gruss="Alles Gute")
    [(zeile, _)] = _zeilen(a)
    a.quelle.eigen.lege("bestellstand", stand(zeile["nummer"], "freigeschaltet", bezahlt=START))
    a.uhr.vor(days=366 * 11)
    assert S.leere_alte_belege(a.quelle, a.uhr, 10) == 1
    [(_, angaben)] = _zeilen(a)
    assert [angaben[f] for f in ("konto", "fuer", "von", "gruss")] == ["", "", "", ""]


# --- Geschenke ------------------------------------------------------------------------------------------

def test_geschenk_mit_gruss_vom_verknuepften_spieler(tmp_path, monkeypatch):
    a = _laden(tmp_path, monkeypatch)
    verknuepfe(a, SPIELER_A)
    antwort, html = _bestelle(a, a.client, fuer_wen="geschenk", empfaenger_name="berta",
                              von="Jemand anders", gruss="  Frohe\r\n Weihnachten,  „Berta“ & Co. <3 ")
    assert antwort.status_code == 303, hinweise(antwort.text)
    [(zeile, angaben)] = _zeilen(a)
    assert (zeile["spieler"], zeile["empfaenger"]) == (SPIELER_A, SPIELER_B)
    # Der Absender ist der geprüfte Spielername, nie ein freier Text.
    assert (angaben["geschenk"], angaben["von"], angaben["von_gast"]) == (1, "Anna", 0)
    assert angaben["gruss"] == "Frohe Weihnachten, „Berta“ & Co. <3"
    assert "&lt;3" in html.text and "<3" not in html.text
    assert 'data="/karte/maps/world_freimarken_altfurt/assets/playerheads/' + SPIELER_B in html.text
    assert "Geschenk für Berta" in a.client.get("/shop/bestellungen").text


def test_anonym_nennt_den_namen_nirgends(tmp_path, monkeypatch):
    a = _laden(tmp_path, monkeypatch)
    verknuepfe(a, SPIELER_A)
    _, html = _bestelle(a, a.client, fuer_wen="geschenk", empfaenger_name="Berta", anonym="ja")
    assert "anonym – dein Name wird nicht genannt" in html.text
    [(_, angaben)] = _zeilen(a)
    assert (angaben["von"], angaben["von_gast"], angaben["geschenk"]) == ("", 0, 1)


def test_gast_nennt_einen_freien_namen_aber_nicht_den_eines_spielers(tmp_path, monkeypatch):
    a = _laden(tmp_path, monkeypatch)
    melde_an(a)
    wer = dict(fuer_wen="geschenk", empfaenger_name="Berta")
    for von, satz in (("", S.SATZ_VON), ("Anna", S.SATZ_VON_SPIELER), ("aNNa", S.SATZ_VON_SPIELER)):
        antwort, _ = _bestelle(a, a.client, **wer, von=von)
        assert antwort.status_code == 400 and hinweise(antwort.text) == [satz]
    antwort, _ = _bestelle(a, a.client, **wer, von="Oma Gisela")
    assert antwort.status_code == 303
    [(_, angaben)] = _zeilen(a)
    assert (angaben["von"], angaben["von_gast"]) == ("Oma Gisela", 1)


def test_gutschein_als_geschenk_mit_freiem_namen(tmp_path, monkeypatch):
    a = _laden(tmp_path, monkeypatch)
    melde_an(a)
    antwort, html = _bestelle(a, a.client, artikel="gutschein5", preis="500", fuer_wen="geschenk",
                              fuer="Lukas aus Köln", von="Oma", gruss="Zum Geburtstag")
    assert antwort.status_code == 303, hinweise(antwort.text)
    assert "Geschenk für Lukas aus Köln" in html.text
    [(zeile, angaben)] = _zeilen(a)
    assert zeile["empfaenger"] == "" and angaben["fuer"] == "Lukas aus Köln"


@pytest.mark.parametrize("text, geht", [
    ("Schöne Grüße aus Łódź, İpek!", True), ("5 € – „gern geschehen“ …", True), ("", True),
    ("Geht´s gut?", True), ("x" * 200, True), ("x" * 201, False), ("Herz " + chr(0x1F600), False),
    (chr(0x2764), False), ("rot " + chr(0xA7) + "4x", False), ("a" + chr(0x202E) + "b", False),
    ("a" + chr(0) + "b", False), ("a" + chr(0xE000), False)])
def test_gruss_nur_mit_zeichen_die_man_zeigen_kann(text, geht):
    gesaeubert, satz = S.pruefe_text(text, S.GRUSS_HOECHSTENS, "Gruß")
    assert (satz == "") is geht and (gesaeubert == text) is geht


@pytest.mark.parametrize("text", [chr(0x3164), "a" + chr(0x115F), "Z" + chr(0x0301) * 4])
def test_leere_und_ueberladene_namen_gehen_nicht(text):
    assert S.pruefe_text(text, 40, "Absender")[1]
    assert S.pruefe_text("Tiếng Việt", 40, "Absender")[1] == ""


def test_verknuepfter_kaeufer_verschenkt_einen_gutschein(tmp_path, monkeypatch):
    """Prüfung 24.12.2026: Als Beschenkter stand der Käufer selbst da - in Übersicht, Liste und
    Mails. Den Namen, der gedruckt wird, sah er vor dem Kauf nirgends."""
    a = _laden(tmp_path, monkeypatch)
    verknuepfe(a, SPIELER_A)
    antwort, html = _bestelle(a, a.client, artikel="gutschein5", preis="500", fuer_wen="geschenk",
                              fuer="Lukas")
    assert antwort.status_code == 303, hinweise(antwort.text)
    empfaenger = re.search(r'>Empfänger</th><td>(.*?)</td>', html.text, re.S).group(1)
    assert "Lukas" in empfaenger and "Anna" not in empfaenger
    [(zeile, angaben)] = _zeilen(a)
    assert (zeile["empfaenger_name"], angaben["fuer"], angaben["von"]) == ("", "Lukas", "Anna")
    assert "Geschenk für Lukas" in a.client.get("/shop/bestellungen").text


def test_gutschein_nur_mit_druckbaren_zeichen(tmp_path, monkeypatch):
    a = _laden(tmp_path, monkeypatch)
    melde_an(a)
    wahl = dict(artikel="gutschein5", preis="500", fuer_wen="geschenk", anonym="ja")
    antwort, _ = _bestelle(a, a.client, **wahl, fuer="Иван")
    assert antwort.status_code == 400
    assert hinweise(antwort.text) == [S.SATZ_TEXT_DRUCK.format(feld="Namen des Beschenkten")]
    assert _bestelle(a, a.client, **wahl, fuer="Łukasz Şahin")[0].status_code == 303
    # Im Spiel gibt es diese Grenze nicht.
    assert S.pruefe_text("Привет", 40, "Gruß") == ("Привет", "")


def test_gast_bei_einem_nicht_verschenkbaren_artikel(tmp_path, monkeypatch):
    a = _laden(tmp_path, monkeypatch)
    a.quelle.eigen.schreibe("UPDATE shop_sortiment SET verschenkbar = 0", {})
    melde_an(a)
    assert "nur für das eigene Spielerkonto" in a.client.get(
        "/shop/bestellen?artikel=gold10").text
    antwort, _ = _bestelle(a, a.client, fuer_wen="mich", mein_name="Berta")
    # Ein Satz, nicht zwei: Den Hinweis mit dem Weg zum Verknüpfen zeigt die Seite selbst.
    assert antwort.status_code == 400
    assert hinweise(antwort.text) == ["Diesen Artikel gibt es nur für das eigene Spielerkonto."]
    assert 'href="/verknuepfen?weiter=/shop"' in antwort.text and not _zeilen(a)


def test_was_zur_anderen_wahl_gehoert_faellt_weg(tmp_path, monkeypatch):
    a = _laden(tmp_path, monkeypatch)
    verknuepfe(a, SPIELER_A)
    antwort, _ = _bestelle(a, a.client, fuer_wen="mich", empfaenger_name="Berta", gruss="Hallo",
                           von="X", fuer="Y")
    assert antwort.status_code == 303
    [(zeile, angaben)] = _zeilen(a)
    assert zeile["empfaenger"] == SPIELER_A
    assert (angaben["geschenk"], angaben["gruss"], angaben["von"], angaben["fuer"]) == (0, "", "", "")


def test_gast_erfaehrt_nichts_aus_dem_profil_dessen_namen_er_nennt(tmp_path, monkeypatch):
    """"Das bin ich" ist beim Gast nur behauptet: Das Ende einer laufenden Mitgliedschaft steht
    nur im Profil des Spielers."""
    a = _laden(tmp_path, monkeypatch)
    a.quelle.eigen.lege("mitglieder_spiegel", {"spieler": SPIELER_B, "stufe": "stifter",
                                               "bis": naiv(START + timedelta(days=5))})
    melde_an(a)
    antwort, _ = _bestelle(a, a.client, artikel="foerderer", preis="1050", mein_name="Berta")
    assert antwort.status_code == 409 and "15.03.2026" not in antwort.text
