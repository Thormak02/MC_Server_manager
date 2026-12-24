"""Der Verknüpfungscode: Alphabet, Hash, Normalisierung und das Einlösen über POST.

Was ``SQL_CODE_PRUEFEN`` mit ``gilt_bis`` und dem Hash tut, prüfen die Ablaufproben gegen
die Probenbank: Dort läuft der Satz WIRKLICH gegen Zeilen in ``verknuepfcodes``. Die
übrigen Proben nehmen die Attrappe (``gilt_bis`` in ``hilfen``).
"""
from __future__ import annotations

import hashlib
import logging
from datetime import timedelta

import pytest

from spielerseite import konten as K
from spielerseite import vorgaenge as VG
from spielerseite import verknuepfung as V
from spielerseite.datenbank import SATZ_NICHT_ERREICHBAR, DatenFehler
from spielerseite.sitzung import token_hash
from spielerseite.tests.hilfen import (CODE, CODE_HASH, SPIELER_A, SPIELER_B, START, Attrappe,
                                       Uhr, baue, gilt_bis, hinweise, lege_code, melde_an, naiv, sende,
                                       verknuepfe)
from spielerseite.tests.probenbank import Probenbank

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

def _spieler(a) -> list[str | None]:
    """Welche Minecraft-Konten verknüpft sind - eine Stelle je Konto."""
    return [z["spieler"] for z in a.quelle.eigen.zeilen("webkonten")]


def test_gueltiger_code_verknuepft_das_konto_und_leitet_weiter():
    a = baue()
    token = melde_an(a)
    a.quelle.spiel[V.SQL_CODE_PRUEFEN] = gilt_bis(SPIELER_A, START + timedelta(minutes=5))
    # Ohne Verknüpfung gibt es kein Profil - und nach dem Verknüpfen geht es dorthin zurück.
    antwort = a.client.get("/profil")
    assert (antwort.status_code, antwort.headers["location"]) == (
        303, "/verknuepfen?weiter=/profil")
    antwort = sende(a.client, "/verknuepfen", {"code": "abcd-2345", "weiter": "/meldungen"})
    assert (antwort.status_code, antwort.headers["location"]) == (303, "/meldungen")
    # Es bleibt dieselbe Sitzung: Verknüpfen ist keine Anmeldung.
    assert "set-cookie" not in antwort.headers
    assert list(a.quelle.sitzungen) == [token_hash(token)]

    # Gefragt wurde EINMAL, mit dem Hash und der Uhrzeit der Naht, Grenze 1.
    [aufruf] = a.quelle.gefragt(V.SQL_CODE_PRUEFEN)
    assert aufruf[2] == {"h": CODE_HASH, "jetzt": naiv(START)}
    assert aufruf[3] == 1

    [konto] = a.quelle.eigen.zeilen("webkonten")
    assert (konto["spieler"], konto["verknuepft_am"]) == (SPIELER_A, naiv(START))
    assert a.quelle.eingeloest == {CODE_HASH: {"spieler": SPIELER_A,
                                               "eingeloest_am": naiv(START)}}
    assert a.client.get("/profil").status_code == 200


def test_ohne_anmeldung_wird_kein_code_geprueft():
    a = baue()
    a.quelle.spiel[V.SQL_CODE_PRUEFEN] = gilt_bis(SPIELER_A, START + timedelta(minutes=5))
    antwort = sende(a.client, "/verknuepfen", {"code": CODE})
    assert (antwort.status_code, antwort.headers["location"]) == (303, "/anmelden")
    assert a.client.get("/verknuepfen").headers["location"] == "/anmelden?weiter=/verknuepfen"
    assert a.quelle.aufrufe == []


def test_ein_frischer_code_holt_das_minecraft_konto_von_einem_anderen_konto():
    """Der Code aus dem Spiel ist der Beweis: Die Verknüpfung wechselt, und das bisherige
    Konto erfährt es per Mail. Es gibt sie nie zweimal."""
    a = baue()
    verknuepfe(a, SPIELER_A)
    anderer = a.neuer_client("10.0.0.2")
    melde_an(a, "neu", anderer)
    a.quelle.spiel[V.SQL_CODE_PRUEFEN] = gilt_bis(SPIELER_A, START + timedelta(minutes=5),
                                                  h=V.code_hash("WXYZ-6789"))
    assert sende(anderer, "/verknuepfen", {"code": "WXYZ-6789"}).status_code == 303
    assert sorted(_spieler(a), key=str) == sorted([None, SPIELER_A], key=str)
    assert anderer.get("/profil").status_code == 200
    assert a.client.get("/profil").headers["location"] == "/verknuepfen?weiter=/profil"
    [mail] = a.quelle.eigen.zeilen("mail_auftraege")
    assert mail["art"] == VG.MAIL_VERKNUEPFUNG_WEG and mail["code"] == ""
    assert mail["mail"] == "s" + SPIELER_A[:8] + chr(64) + "probe.example"
    # Wer SEIN Konto noch einmal verknüpft, bekommt keine Mail.
    a.quelle.spiel[V.SQL_CODE_PRUEFEN] = gilt_bis(SPIELER_A, START + timedelta(minutes=5),
                                                  h=V.code_hash("QRST-6789"))
    assert sende(anderer, "/verknuepfen", {"code": "QRST-6789"}).status_code == 303
    assert len(a.quelle.eigen.zeilen("mail_auftraege")) == 1


def _absage(vorbereiten) -> tuple[int, list[str], object]:
    # Gegen die Probenbank: SQL_CODE_PRUEFEN läuft wirklich, gegen die Zeilen der Probe.
    a = baue(quelle=Probenbank())
    melde_an(a)
    vorbereiten(a)
    antwort = sende(a.client, "/verknuepfen", {"code": CODE})
    return antwort.status_code, hinweise(antwort.text), a


def test_abgelaufen_unbekannt_und_eingeloest_sagen_dasselbe():
    def abgelaufen(a):
        # gilt_bis == jetzt ist schon vorbei: Die Uhr steht auf START, die Zeile gilt bis
        # genau START.
        lege_code(a.quelle, SPIELER_A, START)

    def unbekannt(a):
        pass                                     # keine Zeile in verknuepfcodes

    def eingeloest(a):
        lege_code(a.quelle, SPIELER_A, START + timedelta(minutes=5))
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
        assert _spieler(a) == [None]
        # Es wurde wirklich gefragt - die Absage kam nicht von der Bremse oder dem Format.
        [aufruf] = a.quelle.gefragt(V.SQL_CODE_PRUEFEN)
        assert aufruf[2] == {"h": CODE_HASH, "jetzt": naiv(START)}


def test_gegenprobe_eine_millisekunde_vor_ablauf_gilt_der_code():
    # Derselbe Aufbau wie "abgelaufen" oben, nur gilt die Zeile eine Millisekunde länger.
    a = baue(quelle=Probenbank())
    melde_an(a)
    lege_code(a.quelle, SPIELER_A, START + timedelta(milliseconds=1))
    assert sende(a.client, "/verknuepfen", {"code": CODE}).status_code == 303
    assert _spieler(a) == [SPIELER_A]
    assert set(a.quelle.eingeloest) == {CODE_HASH}


def test_ein_code_ohne_zeile_meldet_nie_den_gueltigen_code_eines_anderen():
    # Der getippte Code hat KEINE Zeile; ein anderer Spieler hat einen gültigen Code unter
    # einem anderen Hash. Hingen die zwei Bedingungen mit ODER zusammen, käme seine Zeile
    # zurück, und das Konto hinge am falschen Spieler.
    a = baue(quelle=Probenbank())
    melde_an(a)
    lege_code(a.quelle, SPIELER_B, START + timedelta(minutes=5), h=V.code_hash("WXYZ-6789"))
    antwort = sende(a.client, "/verknuepfen", {"code": CODE})
    assert antwort.status_code == 400
    assert hinweise(antwort.text) == [V.SATZ_UNGUELTIG]
    assert _spieler(a) == [None] and a.quelle.eingeloest == {}
    # Gegenrichtung mit derselben Bank: Die Zeile gilt - nur der Hash trennte die zwei.
    assert sende(a.client, "/verknuepfen", {"code": "WXYZ-6789"}).status_code == 303
    assert _spieler(a) == [SPIELER_B]


def test_der_zweite_einloeser_scheitert_am_primaerschluessel():
    a = baue()
    verknuepfe(a, SPIELER_A)
    zweiter = a.neuer_client()
    melde_an(a, "zweiter", zweiter)
    antwort = sende(zweiter, "/verknuepfen", {"code": CODE})
    assert antwort.status_code == 400
    assert hinweise(antwort.text) == [V.SATZ_UNGUELTIG]
    # Der Riegel ist das INSERT: Es wurde zweimal versucht, verknüpft einmal.
    assert len(a.quelle.geschrieben(V.EIGEN_CODE_EINTRAGEN)) == 2
    assert sorted(_spieler(a), key=str) == sorted([None, SPIELER_A], key=str)


def test_falsches_format_fragt_die_datenbank_nicht():
    a = baue()
    melde_an(a)
    antwort = sende(a.client, "/verknuepfen", {"code": "ABCD-2340"})
    assert antwort.status_code == 400
    assert hinweise(antwort.text) == [V.SATZ_FORMAT]
    assert a.quelle.gefragt(V.SQL_CODE_PRUEFEN) == []
    # Gegenrichtung: ein Code in richtiger Form kommt bis zur Datenbank.
    sende(a.client, "/verknuepfen", {"code": "ABCD-2345"})
    assert len(a.quelle.gefragt(V.SQL_CODE_PRUEFEN)) == 1


def test_codezeile_ohne_gueltige_kennung_verknuepft_nicht():
    a = baue()
    melde_an(a)
    a.quelle.spiel[V.SQL_CODE_PRUEFEN] = gilt_bis("keine-kennung", START + timedelta(minutes=5))
    antwort = sende(a.client, "/verknuepfen", {"code": CODE})
    assert antwort.status_code == 400
    assert a.quelle.geschrieben(V.EIGEN_CODE_EINTRAGEN) == []
    assert _spieler(a) == [None]


def test_datenbank_aus_zeigt_einen_satz_und_keinen_500er():
    a = baue()
    melde_an(a)
    a.quelle.spiel[V.SQL_CODE_PRUEFEN] = DatenFehler(SATZ_NICHT_ERREICHBAR, "Probe")
    antwort = sende(a.client, "/verknuepfen", {"code": CODE})
    assert antwort.status_code == 200
    assert hinweise(antwort.text) == [SATZ_NICHT_ERREICHBAR]


def test_alte_eingeloeste_codes_raeumt_raeume_codes_auf_genau_nach_der_frist():
    uhr = Uhr()
    quelle = Attrappe()
    # "alt" erreicht die Frist jetzt, "neu" eine Millisekunde später.
    quelle.eingeloest["alt" * 16] = {"spieler": SPIELER_A, "eingeloest_am": naiv(START)}
    quelle.eingeloest["neu" * 16] = {"spieler": SPIELER_A,
                                     "eingeloest_am": naiv(START + timedelta(milliseconds=1))}
    uhr.vor(days=3)
    assert V.raeume_codes_auf(quelle, uhr, 3) == 0          # genau an der Frist: bleibt
    [aufruf] = quelle.geschrieben(V.EIGEN_CODES_AUFRAEUMEN)
    assert aufruf[2] == {"grenze": naiv(START)}
    uhr.vor(milliseconds=1)
    assert V.raeume_codes_auf(quelle, uhr, 3) == 1          # eine Millisekunde danach: weg
    assert set(quelle.eingeloest) == {"neu" * 16}           # ... und "neu" steht an der Grenze


# --- nach dem Einlösen darf nichts den Code verbrennen ------------------------------------

def test_nach_dem_eintrag_kommt_nur_die_verknuepfung():
    # Kein Aufräumen zwischen Einlösen und Verknüpfen: Das macht nur der Takt.
    a = baue()
    verknuepfe(a, SPIELER_A)
    saetze = [z[1] for z in a.quelle.aufrufe]
    nach = saetze[saetze.index(V.EIGEN_CODE_EINTRAGEN) + 1:]
    assert nach == [K.EIGEN_KONTO_DES_SPIELERS, K.EIGEN_SPIELER_SETZEN]


def test_scheitert_das_verknuepfen_wird_die_einloesung_zurueckgenommen():
    a = baue(bremse_je_adresse=1)
    melde_an(a)
    a.quelle.spiel[V.SQL_CODE_PRUEFEN] = gilt_bis(SPIELER_A, START + timedelta(minutes=5))
    a.quelle.eigen_fehler_bei[K.EIGEN_SPIELER_SETZEN] = DatenFehler(SATZ_NICHT_ERREICHBAR,
                                                                    "Probe")
    antwort = sende(a.client, "/verknuepfen", {"code": CODE})
    assert antwort.status_code == 200
    assert hinweise(antwort.text) == [SATZ_NICHT_ERREICHBAR]
    [zurueck] = a.quelle.geschrieben(V.EIGEN_CODE_ZURUECKNEHMEN)
    assert zurueck[2] == {"h": CODE_HASH}
    assert a.quelle.eingeloest == {}
    assert a.laufzeit.bremse.adressen() == 0                 # kein Fehlversuch gezählt

    # Der Satz hält, was er sagt: Derselbe Code geht beim zweiten Mal.
    del a.quelle.eigen_fehler_bei[K.EIGEN_SPIELER_SETZEN]
    assert sende(a.client, "/verknuepfen", {"code": CODE}).status_code == 303


def test_scheitert_auch_das_zuruecknehmen_bleibt_es_bei_einem_satz(caplog):
    caplog.set_level(logging.WARNING, logger="spielerseite")
    a = baue()
    melde_an(a)
    a.quelle.spiel[V.SQL_CODE_PRUEFEN] = gilt_bis(SPIELER_A, START + timedelta(minutes=5))
    for sql in (K.EIGEN_SPIELER_SETZEN, V.EIGEN_CODE_ZURUECKNEHMEN):
        a.quelle.eigen_fehler_bei[sql] = DatenFehler(SATZ_NICHT_ERREICHBAR, "Probe " + sql[:6])
    antwort = sende(a.client, "/verknuepfen", {"code": CODE})
    assert antwort.status_code == 200
    assert hinweise(antwort.text) == [SATZ_NICHT_ERREICHBAR]
    zeilen = [r.getMessage() for r in caplog.records if r.name == "spielerseite.konto"]
    assert len(zeilen) == 2 and "zurueckgenommen" in zeilen[1]
    for zeile in zeilen:
        assert CODE_HASH not in zeile and "ABCD" not in zeile


def test_nimm_zurueck_nur_fuer_eine_eigene_einloesung():
    quelle = Attrappe()
    quelle.eingeloest[CODE_HASH] = {"spieler": SPIELER_A, "eingeloest_am": naiv(START)}
    # Bei jedem anderen Ausgang gehört der Eintrag einem anderen Einlöser - und genau dann
    # trägt das Ergebnis keinen Hash.
    a = baue()
    a.quelle.eingeloest[CODE_HASH] = {"spieler": SPIELER_A, "eingeloest_am": naiv(START)}
    a.quelle.spiel[V.SQL_CODE_PRUEFEN] = gilt_bis(SPIELER_A, START + timedelta(minutes=5))
    schon = V.loese_ein(CODE, "203.0.113.7", quelle=a.quelle, bremse=a.laufzeit.bremse,
                        uhr=a.uhr)
    assert schon.ausgang is V.Ausgang.UNGUELTIG and schon.code_hash == ""
    for ergebnis in (schon, V.Ergebnis(V.Ausgang.VERKNUEPFT, spieler=SPIELER_A)):
        with pytest.raises(ValueError):
            V.nimm_zurueck(quelle, ergebnis)
    assert quelle.aufrufe == []
    # Gegenrichtung: die eigene Einlösung. Die eines anderen Codes bleibt stehen.
    quelle.eingeloest["f" * 64] = {"spieler": SPIELER_B, "eingeloest_am": naiv(START)}
    V.nimm_zurueck(quelle, V.Ergebnis(V.Ausgang.VERKNUEPFT, spieler=SPIELER_A,
                                      code_hash=CODE_HASH))
    assert set(quelle.eingeloest) == {"f" * 64}


@pytest.mark.parametrize(("sekunden", "minuten"), [
    (0, 1), (1, 1), (60, 1), (61, 2), (150, 3), (899, 15), (900, 15), (901, 16)])
def test_die_wartezeit_wird_aufgerundet(sekunden, minuten):
    """Ein Satz, der kuerzer nennt als die Sperre dauert, schickt in die naechste Sperre."""
    assert V.wartezeit_minuten(sekunden) == minuten


def test_eine_minute_steht_in_der_einzahl():
    from spielerseite.bremse import Sperre
    for sperre in Sperre:
        eins = V.satz_gesperrt(sperre, 1)
        assert " 1 Minute " in eins and "Minuten" not in eins, eins
        zwei = V.satz_gesperrt(sperre, 2)
        assert " 2 Minuten " in zwei, zwei


def test_die_sperre_nennt_die_aufgerundete_wartezeit():
    """Naht: loese_ein reicht das Fenster der Bremse durch wartezeit_minuten."""
    import inspect
    rumpf = inspect.getsource(V.loese_ein)
    assert "minuten = wartezeit_minuten(bremse.fenster)" in rumpf
    assert "round(" not in rumpf


def test_44m_mit_geheimnis_steht_hmac_und_alte_sha_zeilen_werden_umgeschrieben():
    """[M44] Mit Geheimnis legt die Seite HMAC-SHA256 ab, nicht SHA-256. Eine Einloesung
    aus der Zeit davor (SHA-256) wird beim naechsten Versuch umgeschrieben - und der Code
    bleibt verbraucht."""
    import hmac as H

    geheimnis = bytes(range(32))
    erwartet = H.new(geheimnis, CODE.replace("-", "").encode("ascii"),
                     hashlib.sha256).hexdigest()
    assert V.ablage_hash(CODE.replace("-", ""), geheimnis) == erwartet
    assert V.ablage_hash(CODE.replace("-", ""), None) == CODE_HASH

    a = baue()
    a.quelle.spiel[V.SQL_CODE_PRUEFEN] = gilt_bis(SPIELER_A, START + timedelta(minutes=5))
    neu = V.loese_ein(CODE, "203.0.113.7", quelle=a.quelle, bremse=a.laufzeit.bremse,
                      uhr=a.uhr, geheimnis=geheimnis)
    assert neu.ausgang is V.Ausgang.VERKNUEPFT and neu.code_hash == erwartet
    assert set(a.quelle.eingeloest) == {erwartet}
    # Die Frage an das Spielschema bleibt SHA-256 - die Form des Plugins.
    assert all(w["h"] == CODE_HASH for _, _, w, _ in a.quelle.gefragt(V.SQL_CODE_PRUEFEN))

    b = baue()
    b.quelle.eingeloest[CODE_HASH] = {"spieler": SPIELER_A, "eingeloest_am": naiv(START)}
    b.quelle.spiel[V.SQL_CODE_PRUEFEN] = gilt_bis(SPIELER_A, START + timedelta(minutes=5))
    alt = V.loese_ein(CODE, "203.0.113.7", quelle=b.quelle, bremse=b.laufzeit.bremse,
                      uhr=b.uhr, geheimnis=geheimnis)
    assert alt.ausgang is V.Ausgang.UNGUELTIG
    assert set(b.quelle.eingeloest) == {erwartet}


def test_44m_das_geheimnis_kommt_nur_in_brauchbarer_form():
    from spielerseite.zugang import SCHLUESSEL_CODE_GEHEIMNIS, code_geheimnis

    assert code_geheimnis({SCHLUESSEL_CODE_GEHEIMNIS: "ab" * 32}) == bytes([0xAB]) * 32
    for roh in ("", "ab" * 31, "zz" * 32, "abc" * 31):
        assert code_geheimnis({SCHLUESSEL_CODE_GEHEIMNIS: roh}) is None
    assert code_geheimnis({}) is None
    # Ohne eigenes Geheimnis: aus dem Kennwort abgeleitet - nie das Kennwort selbst.
    aus_a = code_geheimnis({"passwort": "44m-probe-a"})
    assert len(aus_a) == 32 and b"44m-probe-a" not in aus_a
    assert aus_a == code_geheimnis({"passwort": "44m-probe-a", SCHLUESSEL_CODE_GEHEIMNIS: "zz"})
    assert aus_a != code_geheimnis({"passwort": "44m-probe-b"})
    assert code_geheimnis({"passwort": "x", SCHLUESSEL_CODE_GEHEIMNIS: "cd" * 32}) == \
        bytes([0xCD]) * 32


# ------------------------------------------------- [S48] das gemeinsame Geheimnis

# Dieselben festen Werte wie im Plugin (freimarken/core/.../CodegeheimnisTest.java).
TESTGEHEIMNIS = bytes.fromhex(
    "00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff")
# HMAC-SHA256(TESTGEHEIMNIS, "ABCD2345") - so legt das Plugin den Code mit Geheimnis ab.
HMAC_ABCD2345 = "677ea3ef5eda5632820e0f54fd7b495b16054eff9d973139b449edccb48e18da"


def test_48s_plugin_schreibt_hmac_seite_findet_ihn():
    """Ende-zu-Ende ueber den festen Wert: Was das Plugin mit Geheimnis in verknuepfcodes
    schreibt, findet die Seite mit demselben Geheimnis - und nur damit."""
    assert V.frageformen("ABCD2345", TESTGEHEIMNIS) == [HMAC_ABCD2345, FESTER_HASH]
    assert V.frageformen("ABCD2345", None) == [FESTER_HASH]

    a = baue(quelle=Probenbank())
    lege_code(a.quelle, SPIELER_A, START + timedelta(minutes=5), h=HMAC_ABCD2345)
    ohne = V.loese_ein(CODE, "203.0.113.7", quelle=a.quelle, bremse=a.laufzeit.bremse,
                       uhr=a.uhr)
    assert ohne.ausgang is V.Ausgang.UNGUELTIG
    mit = V.loese_ein(CODE, "203.0.113.8", quelle=a.quelle, bremse=a.laufzeit.bremse,
                      uhr=a.uhr, geheimnis=TESTGEHEIMNIS, geteilt=TESTGEHEIMNIS)
    assert mit.ausgang is V.Ausgang.VERKNUEPFT and mit.spieler == SPIELER_A
    assert set(a.quelle.eingeloest) == {HMAC_ABCD2345}


def test_48s_alte_sha_zeile_des_plugins_gilt_weiter():
    """Uebergang: Ein Code, den das Plugin VOR dem Geheimnis ausgestellt hat, steht noch
    bis zu seiner Frist als SHA-256 da - die Seite findet ihn trotzdem."""
    a = baue(quelle=Probenbank())
    lege_code(a.quelle, SPIELER_B, START + timedelta(minutes=5))
    mit = V.loese_ein(CODE, "203.0.113.7", quelle=a.quelle, bremse=a.laufzeit.bremse,
                      uhr=a.uhr, geheimnis=TESTGEHEIMNIS, geteilt=TESTGEHEIMNIS)
    assert mit.ausgang is V.Ausgang.VERKNUEPFT and mit.spieler == SPIELER_B


def test_48s_einloesung_mit_kennwort_ableitung_bleibt_verbraucht():
    """Wechselt die Ablage von der Kennwort-Ableitung (M44) auf das gemeinsame Geheimnis,
    wird die alte Zeile umgeschrieben - der Code ist nicht ein zweites Mal einloesbar."""
    from spielerseite.zugang import abgeleitetes_geheimnis

    abgeleitet = abgeleitetes_geheimnis({"passwort": "48s-probe"})
    b = baue()
    b.quelle.eingeloest[V.ablage_hash("ABCD2345", abgeleitet)] = {
        "spieler": SPIELER_A, "eingeloest_am": naiv(START)}
    b.quelle.spiel[V.SQL_CODE_PRUEFEN] = gilt_bis(SPIELER_A, START + timedelta(minutes=5))
    alt = V.loese_ein(CODE, "203.0.113.7", quelle=b.quelle, bremse=b.laufzeit.bremse,
                      uhr=b.uhr, geheimnis=TESTGEHEIMNIS, geteilt=TESTGEHEIMNIS,
                      frueher=(abgeleitet,))
    assert alt.ausgang is V.Ausgang.UNGUELTIG
    assert set(b.quelle.eingeloest) == {HMAC_ABCD2345}


def test_48s_die_geheimnisse_werden_neu_gelesen_wenn_die_datei_sich_aendert(tmp_path):
    """Der Manager traegt code.geheimnis waehrend des Betriebs ein - die Seite merkt es
    beim naechsten Versuch, ohne Neustart. Ohne gemeinsames Geheimnis EINE Meldung."""
    from spielerseite.zugang import Codegeheimnisse, abgeleitetes_geheimnis

    datei = tmp_path / "zugang.properties"
    datei.write_text("benutzer=spielerseite" + chr(10) + "passwort=48s-probe" + chr(10),
                     encoding="utf-8", newline=chr(10))
    gemeldet: list[int] = []
    quelle = Codegeheimnisse(datei, lambda: gemeldet.append(1))
    abgeleitet = abgeleitetes_geheimnis({"passwort": "48s-probe"})
    assert quelle.stand() == (abgeleitet, None, ())
    assert quelle.stand() == (abgeleitet, None, ()) and gemeldet == [1]

    with datei.open("a", encoding="utf-8", newline=chr(10)) as aus:
        aus.write("code.geheimnis=" + TESTGEHEIMNIS.hex() + chr(10))
    assert quelle.stand() == (TESTGEHEIMNIS, TESTGEHEIMNIS, (abgeleitet,))
    assert gemeldet == [1]
    assert "0011" not in repr(quelle) and "48s-probe" not in repr(quelle)


def test_48s_das_gemeinsame_geheimnis_hat_dieselbe_form_wie_im_plugin():
    from spielerseite.zugang import SCHLUESSEL_CODE_GEHEIMNIS, geteiltes_geheimnis

    hexa = TESTGEHEIMNIS.hex()
    assert geteiltes_geheimnis({SCHLUESSEL_CODE_GEHEIMNIS: " " + hexa.upper() + " "}) == \
        TESTGEHEIMNIS
    for roh in (hexa[:62], hexa + "a", hexa[:2] + "  " + hexa[2:], "zz" * 32):
        assert geteiltes_geheimnis({SCHLUESSEL_CODE_GEHEIMNIS: roh}) is None, roh
    # Die Kennwort-Ableitung kennt das Plugin nicht - sie ist nie das gemeinsame.
    assert geteiltes_geheimnis({"passwort": "x"}) is None
