"""Die Sitzung: Leerlauf und Höchstdauer genau an der Grenze und eins darüber, Abmelden.

Das eigene Schema der Attrappe ist echtes SQL (``probenbank.EigenesSchema``): Was die
``EIGEN_``-Sätze löschen, ändern und finden, entscheidet hier ihr Text.
"""
from __future__ import annotations

import logging
import time
from datetime import timedelta

import pytest
from starlette.responses import RedirectResponse

from spielerseite import aufraeumen
from spielerseite import sitzung as S
from spielerseite import verknuepfung as V
from spielerseite.datenbank import SATZ_NICHT_ERREICHBAR, DatenFehler, Doppelt
from spielerseite.sitzung import COOKIE, Sitzungen, token_hash
from spielerseite.tests.hilfen import (ADRESSE, SPIELER_A, SPIELER_B, START, Attrappe, Uhr, baue,
                                       einstellungen, melde_an, naiv, sende, verknuepfe)


def warte_bis(bedingung, sekunden: float = 5.0) -> bool:
    ende = time.monotonic() + sekunden
    while time.monotonic() < ende:
        if bedingung():
            return True
        time.sleep(0.01)
    return bool(bedingung())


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
    assert antwort.headers["location"] == "/anmelden?weiter=/profil"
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
    # Ein anderer Spieler in einem anderen Browser: Seine Zeile muss bleiben - ein DELETE
    # ohne Bedingung auf den Hash nähme sie mit.
    fremd = verknuepfe(a, SPIELER_B, client=a.neuer_client("10.0.0.2"), code="WXYZ-6789")
    token = verknuepfe(a, SPIELER_A)
    assert set(a.quelle.sitzungen) == {token_hash(token), token_hash(fremd)}
    antwort = sende(a.client, "/abmelden")
    assert antwort.status_code == 303 and antwort.headers["location"] == "/"
    assert set(a.quelle.sitzungen) == {token_hash(fremd)}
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
        melde_an(a)
        antwort = RedirectResponse("/")
        a.laufzeit.sitzungen.setze_cookie(antwort, S.neues_token())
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


# --- die Sätze im eigenen Schema ----------------------------------------------------------

def _zeile(quelle: Attrappe, h: str, angelegt, zuletzt, spieler: str = SPIELER_A) -> None:
    konto = "k" + spieler[:8]
    if konto not in quelle.eigen.blick("webkonten"):
        quelle.eigen.lege("webkonten", {"konto": konto, "mail": konto, "spieler": spieler,
                                        "angelegt_am": naiv(START)})
        quelle.eigen.lege("konto_geraete", {
            "geraet": "g" + spieler[:8], "token_hash": "t" * 64, "konto": konto,
            "bezeichnung": "Browser", "angelegt_am": naiv(START), "zuletzt_am": naiv(START)})
    quelle.sitzungen[h] = {"konto": konto, "geraet": "g" + spieler[:8],
                           "angelegt_am": naiv(angelegt),
                           "zuletzt_am": naiv(zuletzt)}


def _sitzungen(quelle: Attrappe, uhr: Uhr) -> Sitzungen:
    return Sitzungen(quelle, einstellungen(sitzung_leerlauf_tage=14,
                                           sitzung_hoechstdauer_tage=60), uhr)


def test_beruehren_und_holen_treffen_genau_die_eine_zeile():
    uhr, quelle = Uhr(), Attrappe()
    sitzungen = _sitzungen(quelle, uhr)
    eigenes, fremdes = S.neues_token(), S.neues_token()
    # Die fremde Zeile liegt ZUERST in der Tabelle: Ein Satz ohne Bedingung auf den Hash
    # träfe sie (UPDATE) bzw. gäbe sie als erste Zeile zurück (SELECT mit grenze=1).
    _zeile(quelle, token_hash(fremdes), START, START, spieler=SPIELER_B)
    _zeile(quelle, token_hash(eigenes), START, START, spieler=SPIELER_A)
    uhr.vor(days=3)
    assert sitzungen.pruefe(eigenes) == S.Anmeldung(
        konto="k" + SPIELER_A[:8], geraet="g" + SPIELER_A[:8], mail="k" + SPIELER_A[:8], spieler=SPIELER_A)
    assert dict(quelle.sitzungen[token_hash(eigenes)]) == {
        "konto": "k" + SPIELER_A[:8], "geraet": "g" + SPIELER_A[:8], "angelegt_am": naiv(START),
        "zuletzt_am": naiv(START + timedelta(days=3))}
    assert dict(quelle.sitzungen[token_hash(fremdes)]) == {
        "konto": "k" + SPIELER_B[:8], "geraet": "g" + SPIELER_B[:8], "angelegt_am": naiv(START),
        "zuletzt_am": naiv(START)}


def test_dieselbe_sitzung_zweimal_anlegen_scheitert_am_primaerschluessel():
    quelle = Attrappe()
    werte = {"h": "a" * 64, "konto": "k1", "geraet": "g1", "jetzt": naiv(START)}
    assert quelle.schreibe_eigen(S.EIGEN_SITZUNG_ANLEGEN, werte) == 1
    # Derselbe Satz mit einem anderen Hash geht durch - der Hash ist der einzige Unterschied.
    assert quelle.schreibe_eigen(S.EIGEN_SITZUNG_ANLEGEN, {**werte, "h": "b" * 64}) == 1
    with pytest.raises(Doppelt):
        quelle.schreibe_eigen(S.EIGEN_SITZUNG_ANLEGEN, werte)
    assert set(quelle.sitzungen) == {"a" * 64, "b" * 64}


# --- Aufräumen: Sitzungen.raeume_auf und der Takt ---------------------------------------

def test_raeume_auf_nach_dem_leerlauf_genau_an_der_grenze():
    uhr, quelle = Uhr(), Attrappe()
    sitzungen = _sitzungen(quelle, uhr)
    # "a" erreicht die Grenze jetzt, "f" eine Millisekunde später. Beide sind frisch genug
    # für die Höchstdauer: Hier kann nur der Leerlauf greifen.
    _zeile(quelle, "a" * 64, START, START)
    _zeile(quelle, "f" * 64, START, START + timedelta(milliseconds=1))
    uhr.vor(days=14)
    assert sitzungen.raeume_auf() == 0 and set(quelle.sitzungen) == {"a" * 64, "f" * 64}
    [aufruf] = quelle.geschrieben(S.EIGEN_SITZUNGEN_AUFRAEUMEN)
    assert aufruf[2] == {"leerlauf_grenze": naiv(START),
                         "hoechst_grenze": naiv(START - timedelta(days=46))}
    uhr.vor(milliseconds=1)
    # Jetzt ist "a" eine Millisekunde darüber und fällt weg; "f" steht genau an der Grenze.
    assert sitzungen.raeume_auf() == 1 and set(quelle.sitzungen) == {"f" * 64}


def test_raeume_auf_nach_der_hoechstdauer_genau_an_der_grenze():
    # Gerade benutzt (zuletzt = jetzt): Nur die Höchstdauer kann greifen. "b" erreicht sie
    # jetzt, "c" wurde eine Millisekunde später angelegt.
    uhr, quelle = Uhr(), Attrappe()
    sitzungen = _sitzungen(quelle, uhr)
    uhr.vor(days=60)
    _zeile(quelle, "b" * 64, START, uhr())
    _zeile(quelle, "c" * 64, START + timedelta(milliseconds=1), uhr())
    assert sitzungen.raeume_auf() == 0 and set(quelle.sitzungen) == {"b" * 64, "c" * 64}
    uhr.vor(milliseconds=1)
    assert sitzungen.raeume_auf() == 1 and set(quelle.sitzungen) == {"c" * 64}


def test_der_lebenslauf_raeumt_gleich_nach_dem_start_auf_ohne_verknuepfung():
    a = baue(sitzung_leerlauf_tage=14, sitzung_hoechstdauer_tage=60, codes_aufbewahren_tage=7)
    _zeile(a.quelle, "c" * 64, START - timedelta(days=20), START - timedelta(days=15))
    _zeile(a.quelle, "d" * 64, START - timedelta(days=1), START)
    a.quelle.eingeloest["e" * 64] = {"spieler": SPIELER_A,
                                     "eingeloest_am": naiv(START - timedelta(days=8))}
    with a.client:
        assert warte_bis(lambda: a.quelle.geschrieben(V.EIGEN_CODES_AUFRAEUMEN))
        aufgaben = list(a.app.state.aufraeumen)
        # Bremse, eigenes Schema und der Schalter der Auskunft (aufraeumen.starte).
        assert len(aufgaben) == 3 and not any(t.done() for t in aufgaben)
    [sitzungen] = a.quelle.geschrieben(S.EIGEN_SITZUNGEN_AUFRAEUMEN)
    assert sitzungen[2] == {"leerlauf_grenze": naiv(START - timedelta(days=14)),
                            "hoechst_grenze": naiv(START - timedelta(days=60))}
    [codes] = a.quelle.geschrieben(V.EIGEN_CODES_AUFRAEUMEN)
    assert codes[2] == {"grenze": naiv(START - timedelta(days=7))}
    assert set(a.quelle.sitzungen) == {"d" * 64} and a.quelle.eingeloest == {}
    # Ohne dass jemand einen Code eingab.
    assert a.quelle.gefragt() == [] and a.quelle.geschrieben(V.EIGEN_CODE_EINTRAGEN) == []
    # Beim Herunterfahren abgebrochen.
    assert all(t.cancelled() for t in aufgaben)


def test_der_takt_wiederholt_das_aufraeumen(monkeypatch):
    monkeypatch.setattr(aufraeumen, "EIGEN_TAKT_SEKUNDEN", 0.01)
    a = baue()
    with a.client:
        assert warte_bis(lambda: len(a.quelle.geschrieben(V.EIGEN_CODES_AUFRAEUMEN)) >= 3)
    assert len(a.quelle.geschrieben(S.EIGEN_SITZUNGEN_AUFRAEUMEN)) >= 3


def test_ein_datenbankfehler_im_takt_wird_protokolliert_und_der_takt_laeuft_weiter(
        monkeypatch, caplog):
    caplog.set_level(logging.WARNING, logger="spielerseite")
    monkeypatch.setattr(aufraeumen, "EIGEN_TAKT_SEKUNDEN", 0.01)
    a = baue()
    a.quelle.eigen_fehler_bei[S.EIGEN_SITZUNGEN_AUFRAEUMEN] = DatenFehler(
        SATZ_NICHT_ERREICHBAR, "OperationalError bei probe")
    with a.client:
        assert warte_bis(lambda: len(a.quelle.geschrieben(S.EIGEN_SITZUNGEN_AUFRAEUMEN)) >= 3)
    # Die Codes kamen trotzdem dran, in jedem Lauf.
    assert len(a.quelle.geschrieben(V.EIGEN_CODES_AUFRAEUMEN)) >= 2
    zeilen = [r.getMessage() for r in caplog.records if r.name == "spielerseite.aufraeumen"]
    assert len(zeilen) >= 2
    for zeile in zeilen:
        assert "Sitzungen" in zeile and "DatenFehler" in zeile and "OperationalError" in zeile
