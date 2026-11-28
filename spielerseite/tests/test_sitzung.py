"""Die Sitzung: Leerlauf und Höchstdauer genau an der Grenze und eins darüber, Abmelden."""
from __future__ import annotations

from datetime import timedelta

from spielerseite import sitzung as S
from spielerseite import verknuepfung as V
from spielerseite.sitzung import COOKIE, Sitzungen, token_hash
from spielerseite.tests.hilfen import (ADRESSE, CODE, SPIELER_A, START, Attrappe, Uhr, baue,
                                       einstellungen, gilt_bis, sende, verknuepfe)


def _profil_status(a) -> int:
    return a.client.get("/profil").status_code


# --- Leerlauf -------------------------------------------------------------------------

def test_leerlauf_genau_an_der_grenze_gilt_noch():
    a = baue(sitzung_leerlauf_tage=14, sitzung_hoechstdauer_tage=60)
    verknuepfe(a, SPIELER_A)
    a.uhr.vor(days=14)
    assert _profil_status(a) == 200


def test_leerlauf_eine_millisekunde_darueber_endet():
    a = baue(sitzung_leerlauf_tage=14, sitzung_hoechstdauer_tage=60)
    token = verknuepfe(a, SPIELER_A)
    a.uhr.vor(days=14, milliseconds=1)
    antwort = a.client.get("/profil")
    assert antwort.status_code == 303
    assert antwort.headers["location"] == "/verknuepfen"
    # Die Zeile ist weg, und das Cookie wird gelöscht.
    assert token_hash(token) not in a.quelle.sitzungen
    assert "max-age=0" in antwort.headers["set-cookie"].lower()


def test_benutzung_schiebt_den_leerlauf_hinaus():
    a = baue(sitzung_leerlauf_tage=14, sitzung_hoechstdauer_tage=60)
    verknuepfe(a, SPIELER_A)
    a.uhr.vor(days=10)
    assert _profil_status(a) == 200
    a.uhr.vor(days=10)            # 20 Tage nach dem Anlegen, 10 nach der letzten Nutzung
    assert _profil_status(a) == 200


# --- Höchstdauer ----------------------------------------------------------------------

def _bis_zur_hoechstdauer(a, rest: timedelta) -> int:
    """Alle 13 Tage benutzt (der Leerlauf greift nie), dann ``rest`` bis zum Schluss."""
    verknuepfe(a, SPIELER_A)
    for _ in range(4):            # 13, 26, 39, 52 Tage
        a.uhr.vor(days=13)
        assert _profil_status(a) == 200
    a.uhr.vor(seconds=rest.total_seconds())
    return _profil_status(a)


def test_hoechstdauer_genau_an_der_grenze_gilt_noch():
    a = baue(sitzung_leerlauf_tage=14, sitzung_hoechstdauer_tage=60)
    assert _bis_zur_hoechstdauer(a, timedelta(days=8)) == 200


def test_hoechstdauer_eine_millisekunde_darueber_endet():
    a = baue(sitzung_leerlauf_tage=14, sitzung_hoechstdauer_tage=60)
    assert _bis_zur_hoechstdauer(a, timedelta(days=8, milliseconds=1)) == 303
    assert a.quelle.sitzungen == {}


def test_grenzen_kommen_aus_der_einstellung():
    sitzungen = Sitzungen(Attrappe(), einstellungen(sitzung_leerlauf_tage=2,
                                                    sitzung_hoechstdauer_tage=5), Uhr())
    eins = timedelta(milliseconds=1)
    assert sitzungen.gueltig(START, START, START + timedelta(days=2))
    assert not sitzungen.gueltig(START, START, START + timedelta(days=2) + eins)
    zuletzt = START + timedelta(days=4)
    assert sitzungen.gueltig(START, zuletzt, START + timedelta(days=5))
    assert not sitzungen.gueltig(START, zuletzt, START + timedelta(days=5) + eins)


# --- Abmelden -------------------------------------------------------------------------

def test_abmelden_loescht_zeile_und_cookie():
    a = baue()
    token = verknuepfe(a, SPIELER_A)
    assert token_hash(token) in a.quelle.sitzungen
    antwort = sende(a.client, "/abmelden")
    assert antwort.status_code == 303 and antwort.headers["location"] == "/"
    assert a.quelle.sitzungen == {}
    assert "max-age=0" in antwort.headers["set-cookie"].lower()
    assert a.client.cookies.get(COOKIE) is None
    assert _profil_status(a) == 303


def test_abmelden_von_fremder_seite_wird_abgewiesen():
    a = baue()
    token = verknuepfe(a, SPIELER_A)
    antwort = sende(a.client, "/abmelden", origin="https://boese.probe")
    assert antwort.status_code == 403
    assert token_hash(token) in a.quelle.sitzungen
    # Gegenrichtung: von hier geht es.
    assert sende(a.client, "/abmelden", origin=ADRESSE).status_code == 303


# --- Cookie und Token -----------------------------------------------------------------

def test_cookie_ohne_secure_nur_ueber_die_einstellung():
    # Gleicher Weg, gleicher Client - nur die Einstellung ist anders.
    for sicher in (True, False):
        a = baue(cookie_sicher=sicher)
        a.quelle.spiel[V.SQL_CODE_PRUEFEN] = gilt_bis(SPIELER_A, START + timedelta(minutes=5))
        antwort = sende(a.client, "/verknuepfen", {"code": CODE})
        assert antwort.status_code == 303
        keks = antwort.headers["set-cookie"].lower()
        assert ("secure" in keks) is sicher
        assert "httponly" in keks and "samesite=lax" in keks
        abmelden = sende(a.client, "/abmelden").headers["set-cookie"].lower()
        assert ("secure" in abmelden) is sicher


def test_falsch_geformtes_cookie_erreicht_die_datenbank_nicht():
    a = baue()
    a.client.cookies.set(COOKIE, "kurz", domain="testserver.local")
    assert a.client.get("/profil").status_code == 303
    assert a.quelle.aufrufe == []
    # Gegenrichtung: ein Token in richtiger Form wird nachgeschlagen.
    b = baue()
    b.client.cookies.set(COOKIE, S.neues_token(), domain="testserver.local")
    assert b.client.get("/profil").status_code == 303
    assert [z[1] for z in b.quelle.aufrufe] == [S.EIGEN_SITZUNG_HOLEN]


def test_token_ist_zufaellig_und_lang():
    tokens = {S.neues_token() for _ in range(50)}
    assert len(tokens) == 50
    assert all(S.MUSTER_TOKEN.match(t) for t in tokens)
