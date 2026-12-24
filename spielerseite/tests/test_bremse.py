"""Die Bremse der Code-Eingabe - je Adresse, insgesamt, mit ablaufendem Fenster."""
from __future__ import annotations

import logging
import threading
import time
from collections import Counter
from datetime import timedelta

import pytest

from spielerseite import aufraeumen
from spielerseite import konten as K
from spielerseite import verknuepfung as V
from spielerseite.bremse import Bremse, Sperre, schluessel
from spielerseite.sitzung import COOKIE
from spielerseite.tests.hilfen import (CODE, SPIELER_A, START, Attrappe, Uhr, baue, gilt_bis,
                                       hinweise, melde_an, sende)


def bremse(uhr: Uhr, **anders) -> Bremse:
    werte = dict(fenster_sekunden=600, je_adresse=3, gesamt=10, adressen_hoechstens=50)
    werte.update(anders)
    return Bremse(uhr=uhr, **werte)


def fehlschlag(b: Bremse, adresse: str) -> None:
    """Ein Fehlversuch auf dem Weg, den loese_ein nimmt."""
    assert b.versuch(adresse) is None
    b.fertig(adresse, True)


def frei(b: Bremse, adresse: str) -> Sperre | None:
    """Fragt, ohne zu zählen: Ein durchgelassener Versuch wird gleich wieder gelöst."""
    sperre = b.versuch(adresse)
    if sperre is None:
        b.fertig(adresse, False)
    return sperre


def warte_bis(bedingung, sekunden: float = 5.0) -> bool:
    ende = time.monotonic() + sekunden
    while time.monotonic() < ende:
        if bedingung():
            return True
        time.sleep(0.01)
    return bool(bedingung())


def test_nach_n_fehlversuchen_gesperrt():
    uhr = Uhr()
    b = bremse(uhr)
    for _ in range(2):
        fehlschlag(b, "1.2.3.4")
        assert frei(b, "1.2.3.4") is None
    fehlschlag(b, "1.2.3.4")
    assert frei(b, "1.2.3.4") is Sperre.ADRESSE


def test_andere_adresse_bleibt_frei():
    uhr = Uhr()
    b = bremse(uhr)
    for _ in range(3):
        fehlschlag(b, "1.2.3.4")
    assert frei(b, "1.2.3.4") is Sperre.ADRESSE
    assert frei(b, "5.6.7.8") is None


def test_fenster_laeuft_ab():
    uhr = Uhr()
    b = bremse(uhr, fenster_sekunden=600)
    for _ in range(3):
        fehlschlag(b, "1.2.3.4")
    uhr.vor(seconds=600, milliseconds=-1)
    assert frei(b, "1.2.3.4") is Sperre.ADRESSE
    uhr.vor(milliseconds=1)
    assert frei(b, "1.2.3.4") is None


def test_gesamtgrenze_ueber_alle_adressen():
    uhr = Uhr()
    b = bremse(uhr, je_adresse=3, gesamt=10)
    for nummer in range(9):
        fehlschlag(b, "10.0.0." + str(nummer // 3))   # je 3 auf drei Adressen
    assert frei(b, "10.0.0.9") is None
    fehlschlag(b, "10.0.0.3")
    assert frei(b, "10.0.0.9") is Sperre.GESAMT
    uhr.vor(seconds=600)
    assert frei(b, "10.0.0.9") is None


def test_erfolg_und_datenbankfehler_zaehlen_nicht():
    b = bremse(Uhr(), je_adresse=2, gesamt=3)
    for _ in range(10):
        assert b.versuch("1.2.3.4") is None
        b.fertig("1.2.3.4", False)
    assert b.adressen() == 0
    # Gegenrichtung: derselbe Weg mit fehlschlag=True sperrt.
    fehlschlag(b, "1.2.3.4")
    fehlschlag(b, "1.2.3.4")
    assert frei(b, "1.2.3.4") is Sperre.ADRESSE


def test_fertig_ohne_versuch_ist_ein_programmfehler():
    b = bremse(Uhr())
    with pytest.raises(ValueError):
        b.fertig("1.2.3.4", True)
    assert b.adressen() == 0


def test_speicher_waechst_nicht_unbegrenzt():
    uhr = Uhr()
    b = bremse(uhr, adressen_hoechstens=5, gesamt=1000)
    for nummer in range(60):
        fehlschlag(b, "10.1.0." + str(nummer))
    assert b.adressen() == 5


def test_verfallene_adressen_raeumt_ein_neuer_fehlversuch_weg():
    uhr = Uhr()
    b = bremse(uhr, adressen_hoechstens=50)
    for nummer in range(5):
        fehlschlag(b, "10.2.0." + str(nummer))
    assert b.adressen() == 5
    uhr.vor(seconds=600)
    fehlschlag(b, "10.2.0.99")
    assert b.adressen() == 1


def test_raeume_auf_genau_am_fenster():
    # Ohne jeden weiteren Versuch: Nur raeume_auf läuft, wie aus dem Takt.
    uhr = Uhr()
    b = bremse(uhr, fenster_sekunden=600)
    fehlschlag(b, "203.0.113.7")
    uhr.vor(seconds=600, milliseconds=-1)
    b.raeume_auf()
    assert b.adressen() == 1
    uhr.vor(milliseconds=1)
    b.raeume_auf()
    assert b.adressen() == 0


# --- IPv6 je /64 ----------------------------------------------------------------------

@pytest.mark.parametrize("adresse, erwartet", [
    ("203.0.113.7", "203.0.113.7"),
    ("2001:db8:1:2:aaaa::1", "2001:db8:1:2::/64"),
    ("2001:DB8:1:2:FFFF:FFFF:FFFF:FFFF", "2001:db8:1:2::/64"),
    ("2001:db8:1:3::1", "2001:db8:1:3::/64"),
    ("::ffff:203.0.113.7", "203.0.113.7"),     # IPv4 über einen Dual-Stack-Sockel
    ("unbekannt", "unbekannt"),
])
def test_schluessel(adresse, erwartet):
    assert schluessel(adresse) == erwartet


def test_ein_ipv6_anschluss_zaehlt_je_64():
    b = bremse(Uhr(), je_adresse=3)
    for ende in ("1", "2", "3"):
        fehlschlag(b, "2001:db8:1:2::" + ende)
    assert frei(b, "2001:db8:1:2:ffff::9") is Sperre.ADRESSE
    assert frei(b, "2001:db8:1:3::1") is None          # das nächste /64
    # IPv4 bleibt je Adresse: der Nachbar ist frei.
    for _ in range(3):
        fehlschlag(b, "203.0.113.7")
    assert frei(b, "203.0.113.8") is None


# --- gleichzeitige Anfragen -----------------------------------------------------------

def _schwall(b: Bremse, uhr: Uhr, adressen: list[str]):
    """Alle Anfragen zugleich gegen eine Datenbank, die 50 ms für die Antwort braucht -
    so überlappen sie, wie im Threadpool von uvicorn."""
    quelle = Attrappe()

    def langsam(_werte):
        time.sleep(0.05)
        return []

    quelle.spiel[V.SQL_CODE_PRUEFEN] = langsam
    tor = threading.Barrier(len(adressen))
    ergebnisse: list[V.Ergebnis] = []

    def einer(adresse: str) -> None:
        tor.wait()
        ergebnisse.append(V.loese_ein(CODE, adresse, quelle=quelle, bremse=b, uhr=uhr))

    faeden = [threading.Thread(target=einer, args=(a,)) for a in adressen]
    for faden in faeden:
        faden.start()
    for faden in faeden:
        faden.join(timeout=20)
    assert len(ergebnisse) == len(adressen)
    return quelle, Counter(e.ausgang for e in ergebnisse)


def test_gleichzeitige_versuche_einer_adresse_kommen_nicht_alle_durch():
    uhr = Uhr()
    b = bremse(uhr, je_adresse=3, gesamt=1000)
    quelle, ausgaenge = _schwall(b, uhr, ["203.0.113.7"] * 20)
    assert len(quelle.gefragt(V.SQL_CODE_PRUEFEN)) == 3
    assert ausgaenge == {V.Ausgang.UNGUELTIG: 3, V.Ausgang.GESPERRT: 17}
    assert frei(b, "203.0.113.7") is Sperre.ADRESSE
    assert frei(b, "203.0.113.8") is None              # keine Vormerkung hängt fest


def test_gleichzeitige_versuche_vieler_adressen_halten_die_gesamtgrenze():
    uhr = Uhr()
    b = bremse(uhr, je_adresse=3, gesamt=5)
    quelle, ausgaenge = _schwall(b, uhr, ["10.4.0." + str(n) for n in range(20)])
    assert len(quelle.gefragt(V.SQL_CODE_PRUEFEN)) == 5
    assert ausgaenge == {V.Ausgang.UNGUELTIG: 5, V.Ausgang.GESPERRT: 15}


def test_gesamtsperre_meldet_sich_einmal_und_ohne_adresse(caplog):
    caplog.set_level(logging.WARNING, logger="spielerseite.bremse")

    def zeilen() -> list[str]:
        return [r.getMessage() for r in caplog.records if r.name == "spielerseite.bremse"]

    uhr = Uhr()
    b = bremse(uhr, je_adresse=3, gesamt=4)
    for nummer in range(4):
        fehlschlag(b, "198.51.100." + str(nummer))
    assert zeilen() == []
    for _ in range(3):
        assert frei(b, "198.51.100.77") is Sperre.GESAMT
    [zeile] = zeilen()
    assert "gesperrt" in zeile and "198.51.100" not in zeile

    # Nach dem Fenster wieder frei - und die nächste Gesamtsperre meldet sich erneut.
    uhr.vor(seconds=600)
    assert frei(b, "198.51.100.77") is None
    for nummer in range(4):
        fehlschlag(b, "198.51.100." + str(10 + nummer))
    assert frei(b, "198.51.100.77") is Sperre.GESAMT
    assert len(zeilen()) == 2


# --- der Takt -------------------------------------------------------------------------

def _zaehlend(a):
    """Zählt die Läufe von bremse.raeume_auf, die der Takt macht."""
    laeufe = []
    echt = a.laufzeit.bremse.raeume_auf

    def raeume_auf() -> None:
        laeufe.append(1)
        echt()

    a.laufzeit.bremse.raeume_auf = raeume_auf
    return laeufe


def test_der_takt_raeumt_die_bremse_ohne_neuen_versuch(monkeypatch):
    monkeypatch.setattr(aufraeumen, "BREMSE_TAKT_SEKUNDEN", 0.01)
    a = baue(bremse_fenster_sekunden=600)
    fehlschlag(a.laufzeit.bremse, "203.0.113.7")
    laeufe = _zaehlend(a)
    with a.client:
        # Im Fenster lässt der Takt die Adresse stehen ...
        a.uhr.vor(seconds=600, milliseconds=-1)
        assert warte_bis(lambda: len(laeufe) >= 3)
        assert a.laufzeit.bremse.adressen() == 1
        # ... danach räumt er sie weg, ohne dass jemand einen Code eingibt.
        a.uhr.vor(milliseconds=1)
        assert warte_bis(lambda: a.laufzeit.bremse.adressen() == 0)
    assert a.quelle.gefragt(V.SQL_CODE_PRUEFEN) == []


def test_ein_programmfehler_haelt_den_takt_nicht_an_und_nennt_keine_adresse(monkeypatch,
                                                                            caplog):
    caplog.set_level(logging.WARNING, logger="spielerseite")
    monkeypatch.setattr(aufraeumen, "BREMSE_TAKT_SEKUNDEN", 0.01)
    a = baue()
    laeufe = []

    def kaputt() -> None:
        laeufe.append(1)
        if len(laeufe) <= 2:
            raise KeyError("203.0.113.7")

    a.laufzeit.bremse.raeume_auf = kaputt
    with a.client:
        assert warte_bis(lambda: len(laeufe) >= 4)
    zeilen = [r.getMessage() for r in caplog.records if r.name == "spielerseite.aufraeumen"]
    assert len(zeilen) == 2
    for zeile in zeilen:
        assert "KeyError" in zeile and "Bremse" in zeile
    # Auch nicht in einem angehängten Traceback: caplog.text ist die fertige Ausgabe.
    assert "KeyError" in caplog.text and "203.0.113" not in caplog.text


# --- über die Seite ------------------------------------------------------------------

def _fehlversuch(client) -> None:
    antwort = sende(client, "/verknuepfen", {"code": CODE})
    assert antwort.status_code == 400


def test_gesperrt_fragt_die_datenbank_nicht_mehr():
    a = baue(bremse_je_adresse=3, bremse_gesamt=100)
    melde_an(a)
    a.quelle.spiel[V.SQL_CODE_PRUEFEN] = []
    for _ in range(3):
        _fehlversuch(a.client)
    assert len(a.quelle.gefragt(V.SQL_CODE_PRUEFEN)) == 3

    # Jetzt wäre der Code gültig - die Bremse lässt ihn trotzdem nicht durch.
    a.quelle.spiel[V.SQL_CODE_PRUEFEN] = gilt_bis(SPIELER_A, START + timedelta(minutes=5))
    antwort = sende(a.client, "/verknuepfen", {"code": CODE})
    assert antwort.status_code == 429
    [satz] = hinweise(antwort.text)
    assert "10 Minuten" in satz
    assert len(a.quelle.gefragt(V.SQL_CODE_PRUEFEN)) == 3
    assert a.quelle.geschrieben(K.EIGEN_SPIELER_SETZEN) == []

    # Eine andere Adresse kommt durch (request.client.host).
    andere = a.neuer_client("10.9.9.9")
    melde_an(a, "andere", andere)
    assert sende(andere, "/verknuepfen", {"code": CODE}).status_code == 303

    # Und nach dem Fenster auch die erste wieder.
    a.uhr.vor(seconds=600)
    a.quelle.spiel[V.SQL_CODE_PRUEFEN] = gilt_bis(SPIELER_A, a.uhr() + timedelta(minutes=5),
                                                  h=V.code_hash("WXYZ-6789"))
    assert sende(a.client, "/verknuepfen", {"code": "WXYZ-6789"}).status_code == 303


def test_gesamtgrenze_ueber_die_seite():
    a = baue(bremse_je_adresse=3, bremse_gesamt=4)

    def angemeldet(adresse):
        client = a.neuer_client(adresse)
        melde_an(a, client=client)
        return client

    a.quelle.spiel[V.SQL_CODE_PRUEFEN] = []
    for _ in range(3):
        _fehlversuch(angemeldet("10.3.0.1"))
    _fehlversuch(angemeldet("10.3.0.2"))
    a.quelle.spiel[V.SQL_CODE_PRUEFEN] = gilt_bis(SPIELER_A, START + timedelta(minutes=5))
    antwort = sende(angemeldet("10.3.0.3"), "/verknuepfen", {"code": CODE})
    assert antwort.status_code == 429
    assert "zu viele falsche Codes ein" in hinweise(antwort.text)[0]


def test_ein_datenbankfehler_ist_kein_fehlversuch():
    from spielerseite.datenbank import SATZ_NICHT_ERREICHBAR, DatenFehler

    a = baue(bremse_je_adresse=2, bremse_gesamt=100)
    melde_an(a)
    a.quelle.spiel[V.SQL_CODE_PRUEFEN] = DatenFehler(SATZ_NICHT_ERREICHBAR, "Probe")
    for _ in range(4):
        sende(a.client, "/verknuepfen", {"code": CODE})
    a.quelle.spiel[V.SQL_CODE_PRUEFEN] = gilt_bis(SPIELER_A, START + timedelta(minutes=5))
    assert sende(a.client, "/verknuepfen", {"code": CODE}).status_code == 303


def test_falsches_format_zaehlt_nicht():
    a = baue(bremse_je_adresse=2, bremse_gesamt=100)
    melde_an(a)
    for _ in range(5):
        assert sende(a.client, "/verknuepfen", {"code": "zu-kurz"}).status_code == 400
    a.quelle.spiel[V.SQL_CODE_PRUEFEN] = gilt_bis(SPIELER_A, START + timedelta(minutes=5))
    assert sende(a.client, "/verknuepfen", {"code": CODE}).status_code == 303


def test_ein_schon_eingeloester_code_ist_ein_fehlversuch():
    # Der Code GILT noch im Spielschema - nur die eigene Tabelle kennt ihn schon. So kommt
    # jeder Versuch bis zum INSERT, und erst der Primärschlüssel sagt nein.
    a = baue(bremse_je_adresse=2, bremse_gesamt=100)
    melde_an(a)
    a.quelle.spiel[V.SQL_CODE_PRUEFEN] = gilt_bis(SPIELER_A, START + timedelta(minutes=5))
    a.quelle.eingeloest[V.code_hash(CODE)] = {"spieler": SPIELER_A,
                                              "eingeloest_am": START.replace(tzinfo=None)}
    for _ in range(2):
        assert sende(a.client, "/verknuepfen", {"code": CODE}).status_code == 400
    assert len(a.quelle.geschrieben(V.EIGEN_CODE_EINTRAGEN)) == 2
    assert sende(a.client, "/verknuepfen", {"code": CODE}).status_code == 429
    assert len(a.quelle.geschrieben(V.EIGEN_CODE_EINTRAGEN)) == 2
