"""Der Verknüpfungscode: Alphabet, Hash, Normalisierung und das Einlösen über POST."""
from __future__ import annotations

import hashlib
from datetime import timedelta

import pytest

from spielerseite import verknuepfung as V
from spielerseite.datenbank import SATZ_NICHT_ERREICHBAR, DatenFehler
from spielerseite.sitzung import COOKIE, token_hash
from spielerseite.tests.hilfen import (CODE, CODE_HASH, SPIELER_A, START, baue, gilt_bis,
                                       hinweise, naiv, sende, verknuepfe)

# Unabhängig von der geprüften Funktion ausgerechnet und hier abgeschrieben - die
# Gemeinsame Festlegung mit dem Plugin: sha256("ABCD2345").
FESTER_HASH = "a00d76646eba91b057841554d5c8334f498dc592ed744bce404f21fe271cd36e"


# --- Festlegung ------------------------------------------------------------------

def test_alphabet_wie_festgelegt():
    assert V.ALPHABET == "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"
    assert len(V.ALPHABET) == 32 and len(set(V.ALPHABET)) == 32
    for verwechselbar in "01OI":
        assert verwechselbar not in V.ALPHABET
    assert V.LAENGE == 8


def test_hash_festes_beispiel():
    assert hashlib.sha256(b"ABCD2345").hexdigest() == FESTER_HASH
    assert V.code_hash("ABCD-2345") == FESTER_HASH
    # Dieselbe Eingabe in anderer Schreibweise ergibt denselben Hash.
    for form in ("ABCD2345", "abcd-2345", " ab cd - 23 45 "):
        assert V.code_hash(form) == FESTER_HASH
    # Hexadezimal in Kleinbuchstaben, 64 Zeichen.
    assert len(FESTER_HASH) == 64 and FESTER_HASH == FESTER_HASH.lower()


@pytest.mark.parametrize("eingabe, erwartet", [
    ("ABCD-2345", "ABCD2345"),
    ("abcd-2345", "ABCD2345"),
    ("ABCD2345", "ABCD2345"),
    ("  ABCD - 2345  ", "ABCD2345"),
    ("AB CD" + chr(9) + "23 45", "ABCD2345"),
    ("ABCD" + chr(0x2013) + "2345", "ABCD2345"),   # Halbgeviertstrich beim Einfügen
    ("zzzz-9999", "ZZZZ9999"),
    ("2222-2222", "2222-2222".replace("-", "")),
])
def test_normalisierung_gut(eingabe, erwartet):
    assert V.normalisiere(eingabe) == erwartet


@pytest.mark.parametrize("eingabe", [
    None,
    "",
    "ABCD-234",        # 7 Zeichen
    "ABCD-23456",      # 9 Zeichen
    "ABCD-2340",       # 0 gehört nicht zum Alphabet
    "ABCD-2341",       # 1
    "ABCO-2345",       # O
    "ABCI-2345",       # I
    "abco-2345",       # o wird O - und bleibt verboten
    "abci-2345",       # i wird I
    "ABCD_2345",       # Unterstrich ist kein Strich
    "ABCD.2345",
    "ÄBCD-2345",
    "ABCD-" + "".join(chr(0xFF10 + int(z)) for z in "2345"),   # Vollbreite Ziffern
    "A" * 200,
])
def test_normalisierung_schlecht(eingabe):
    assert V.normalisiere(eingabe) is None


# --- Einlösen über die Seite --------------------------------------------------------

def test_gueltiger_code_gibt_sitzung_und_weiterleitung():
    a = baue()
    a.quelle.spiel[V.SQL_CODE_PRUEFEN] = gilt_bis(SPIELER_A, START + timedelta(minutes=5))
    antwort = sende(a.client, "/verknuepfen", {"code": "abcd-2345"})

    assert antwort.status_code == 303
    assert antwort.headers["location"] == "/profil"
    keks = antwort.headers["set-cookie"].lower()
    for teil in ("fm_sitzung=", "httponly", "secure", "samesite=lax", "path=/",
                 "max-age=" + str(60 * 86400)):
        assert teil in keks

    # Gefragt wurde EINMAL, mit dem Hash und der Uhrzeit der Naht, Grenze 1.
    [aufruf] = a.quelle.gefragt(V.SQL_CODE_PRUEFEN)
    assert aufruf[2] == {"h": CODE_HASH, "jetzt": naiv(START)}
    assert aufruf[3] == 1

    # In der Tabelle steht nur der Hash des Tokens, nie das Token selbst.
    token = a.client.cookies.get(COOKIE)
    assert list(a.quelle.sitzungen) == [token_hash(token)]
    assert token not in a.quelle.sitzungen
    assert a.quelle.sitzungen[token_hash(token)]["spieler"] == SPIELER_A
    assert a.quelle.eingeloest == {CODE_HASH: {"spieler": SPIELER_A,
                                               "eingeloest_am": naiv(START)}}

    # Und die Sitzung trägt.
    assert a.client.get("/profil").status_code == 200


def _absage(vorbereiten) -> tuple[int, list[str], object]:
    a = baue()
    vorbereiten(a)
    antwort = sende(a.client, "/verknuepfen", {"code": CODE})
    return antwort.status_code, hinweise(antwort.text), a


def test_abgelaufen_unbekannt_und_eingeloest_sagen_dasselbe():
    def abgelaufen(a):
        # gilt_bis == jetzt ist schon vorbei (die Bedingung heißt gilt_bis > :jetzt).
        a.quelle.spiel[V.SQL_CODE_PRUEFEN] = gilt_bis(SPIELER_A, START)

    def unbekannt(a):
        a.quelle.spiel[V.SQL_CODE_PRUEFEN] = []

    def eingeloest(a):
        a.quelle.spiel[V.SQL_CODE_PRUEFEN] = gilt_bis(SPIELER_A, START + timedelta(minutes=5))
        a.quelle.eingeloest[CODE_HASH] = {"spieler": SPIELER_A,
                                          "eingeloest_am": naiv(START - timedelta(minutes=1))}

    ergebnisse = [_absage(f) for f in (abgelaufen, unbekannt, eingeloest)]
    stati = {e[0] for e in ergebnisse}
    saetze = {tuple(e[1]) for e in ergebnisse}
    assert stati == {400}
    assert len(saetze) == 1, saetze
    [satz] = next(iter(saetze))
    assert "abgelaufen oder falsch" in satz and "/verknuepfen" in satz
    for _, _, a in ergebnisse:
        assert a.quelle.sitzungen == {}
        assert a.client.cookies.get(COOKIE) is None


def test_gegenprobe_eine_millisekunde_vor_ablauf_gilt_der_code():
    a = baue()
    a.quelle.spiel[V.SQL_CODE_PRUEFEN] = gilt_bis(SPIELER_A, START + timedelta(milliseconds=1))
    assert sende(a.client, "/verknuepfen", {"code": CODE}).status_code == 303


def test_der_zweite_einloeser_scheitert_am_primaerschluessel():
    a = baue()
    verknuepfe(a, SPIELER_A)
    zweiter = a.neuer_client()
    antwort = sende(zweiter, "/verknuepfen", {"code": CODE})
    assert antwort.status_code == 400
    assert hinweise(antwort.text) == [V.SATZ_UNGUELTIG]
    # Der Riegel ist das INSERT: Es wurde zweimal versucht, die Sitzung entstand einmal.
    assert len(a.quelle.geschrieben(V.EIGEN_CODE_EINTRAGEN)) == 2
    assert len(a.quelle.sitzungen) == 1
    assert zweiter.cookies.get(COOKIE) is None


def test_falsches_format_fragt_die_datenbank_nicht():
    a = baue()
    antwort = sende(a.client, "/verknuepfen", {"code": "ABCD-2340"})
    assert antwort.status_code == 400
    assert hinweise(antwort.text) == [V.SATZ_FORMAT]
    assert a.quelle.aufrufe == []
    # Gegenrichtung: ein Code in richtiger Form kommt bis zur Datenbank.
    sende(a.client, "/verknuepfen", {"code": "ABCD-2345"})
    assert len(a.quelle.gefragt(V.SQL_CODE_PRUEFEN)) == 1


def test_codezeile_ohne_gueltige_kennung_verknuepft_nicht():
    a = baue()
    a.quelle.spiel[V.SQL_CODE_PRUEFEN] = gilt_bis("keine-kennung", START + timedelta(minutes=5))
    antwort = sende(a.client, "/verknuepfen", {"code": CODE})
    assert antwort.status_code == 400
    assert a.quelle.geschrieben(V.EIGEN_CODE_EINTRAGEN) == []
    assert a.quelle.sitzungen == {}


def test_datenbank_aus_zeigt_einen_satz_und_keinen_500er():
    a = baue()
    a.quelle.spiel[V.SQL_CODE_PRUEFEN] = DatenFehler(SATZ_NICHT_ERREICHBAR, "Probe")
    antwort = sende(a.client, "/verknuepfen", {"code": CODE})
    assert antwort.status_code == 200
    assert hinweise(antwort.text) == [SATZ_NICHT_ERREICHBAR]


def test_neue_verknuepfung_beendet_die_alte_sitzung_im_browser():
    a = baue()
    erstes = verknuepfe(a, SPIELER_A)
    zweites = verknuepfe(a, SPIELER_A, code="WXYZ-6789")
    assert erstes != zweites
    assert list(a.quelle.sitzungen) == [token_hash(zweites)]


def test_alte_eingeloeste_codes_werden_nach_der_einstellung_geraeumt():
    a = baue(codes_aufbewahren_tage=3)
    a.quelle.eingeloest["alt" * 16] = {"spieler": SPIELER_A,
                                       "eingeloest_am": naiv(START - timedelta(days=3, seconds=1))}
    a.quelle.eingeloest["neu" * 16] = {"spieler": SPIELER_A,
                                       "eingeloest_am": naiv(START - timedelta(days=2))}
    verknuepfe(a, SPIELER_A)
    [aufruf] = a.quelle.geschrieben(V.EIGEN_CODES_AUFRAEUMEN)
    assert aufruf[2] == {"grenze": naiv(START - timedelta(days=3))}
    assert set(a.quelle.eingeloest) == {"neu" * 16, CODE_HASH}
