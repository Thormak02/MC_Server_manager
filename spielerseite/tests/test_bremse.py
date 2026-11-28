"""Die Bremse der Code-Eingabe - je Adresse, insgesamt, mit ablaufendem Fenster."""
from __future__ import annotations

from datetime import timedelta

from spielerseite import verknuepfung as V
from spielerseite.bremse import Bremse, Sperre
from spielerseite.sitzung import COOKIE
from spielerseite.tests.hilfen import CODE, SPIELER_A, START, Uhr, baue, gilt_bis, hinweise, sende


def bremse(uhr: Uhr, **anders) -> Bremse:
    werte = dict(fenster_sekunden=600, je_adresse=3, gesamt=10, adressen_hoechstens=50)
    werte.update(anders)
    return Bremse(uhr=uhr, **werte)


def test_nach_n_fehlversuchen_gesperrt():
    uhr = Uhr()
    b = bremse(uhr)
    for _ in range(2):
        b.merke_fehlschlag("1.2.3.4")
        assert b.sperre("1.2.3.4") is None
    b.merke_fehlschlag("1.2.3.4")
    assert b.sperre("1.2.3.4") is Sperre.ADRESSE


def test_andere_adresse_bleibt_frei():
    uhr = Uhr()
    b = bremse(uhr)
    for _ in range(3):
        b.merke_fehlschlag("1.2.3.4")
    assert b.sperre("1.2.3.4") is Sperre.ADRESSE
    assert b.sperre("5.6.7.8") is None


def test_fenster_laeuft_ab():
    uhr = Uhr()
    b = bremse(uhr, fenster_sekunden=600)
    for _ in range(3):
        b.merke_fehlschlag("1.2.3.4")
    uhr.vor(seconds=600, milliseconds=-1)
    assert b.sperre("1.2.3.4") is Sperre.ADRESSE
    uhr.vor(milliseconds=1)
    assert b.sperre("1.2.3.4") is None


def test_gesamtgrenze_ueber_alle_adressen():
    uhr = Uhr()
    b = bremse(uhr, je_adresse=3, gesamt=10)
    for nummer in range(9):
        b.merke_fehlschlag("10.0.0." + str(nummer // 3))   # je 3 auf drei Adressen
    assert b.sperre("10.0.0.9") is None
    b.merke_fehlschlag("10.0.0.3")
    assert b.sperre("10.0.0.9") is Sperre.GESAMT
    uhr.vor(seconds=600)
    assert b.sperre("10.0.0.9") is None


def test_speicher_waechst_nicht_unbegrenzt():
    uhr = Uhr()
    b = bremse(uhr, adressen_hoechstens=5, gesamt=1000)
    for nummer in range(60):
        b.merke_fehlschlag("10.1.0." + str(nummer))
    assert b.adressen() == 5


def test_verfallene_adressen_werden_weggeraeumt():
    uhr = Uhr()
    b = bremse(uhr, adressen_hoechstens=50)
    for nummer in range(5):
        b.merke_fehlschlag("10.2.0." + str(nummer))
    assert b.adressen() == 5
    uhr.vor(seconds=600)
    b.merke_fehlschlag("10.2.0.99")
    assert b.adressen() == 1


# --- über die Seite ------------------------------------------------------------------

def _fehlversuch(client) -> None:
    antwort = sende(client, "/verknuepfen", {"code": CODE})
    assert antwort.status_code == 400


def test_gesperrt_fragt_die_datenbank_nicht_mehr():
    a = baue(bremse_je_adresse=3, bremse_gesamt=100)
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
    assert a.client.cookies.get(COOKIE) is None

    # Eine andere Adresse kommt durch (request.client.host).
    andere = a.neuer_client("10.9.9.9")
    assert sende(andere, "/verknuepfen", {"code": CODE}).status_code == 303

    # Und nach dem Fenster auch die erste wieder.
    a.uhr.vor(seconds=600)
    a.quelle.spiel[V.SQL_CODE_PRUEFEN] = gilt_bis(SPIELER_A, a.uhr() + timedelta(minutes=5),
                                                  h=V.code_hash("WXYZ-6789"))
    assert sende(a.client, "/verknuepfen", {"code": "WXYZ-6789"}).status_code == 303


def test_gesamtgrenze_ueber_die_seite():
    a = baue(bremse_je_adresse=3, bremse_gesamt=4)
    a.quelle.spiel[V.SQL_CODE_PRUEFEN] = []
    for _ in range(3):
        _fehlversuch(a.neuer_client("10.3.0.1"))
    _fehlversuch(a.neuer_client("10.3.0.2"))
    a.quelle.spiel[V.SQL_CODE_PRUEFEN] = gilt_bis(SPIELER_A, START + timedelta(minutes=5))
    antwort = sende(a.neuer_client("10.3.0.3"), "/verknuepfen", {"code": CODE})
    assert antwort.status_code == 429
    assert "zu viele falsche Codes ein" in hinweise(antwort.text)[0]


def test_ein_datenbankfehler_ist_kein_fehlversuch():
    from spielerseite.datenbank import SATZ_NICHT_ERREICHBAR, DatenFehler

    a = baue(bremse_je_adresse=2, bremse_gesamt=100)
    a.quelle.spiel[V.SQL_CODE_PRUEFEN] = DatenFehler(SATZ_NICHT_ERREICHBAR, "Probe")
    for _ in range(4):
        sende(a.client, "/verknuepfen", {"code": CODE})
    a.quelle.spiel[V.SQL_CODE_PRUEFEN] = gilt_bis(SPIELER_A, START + timedelta(minutes=5))
    assert sende(a.client, "/verknuepfen", {"code": CODE}).status_code == 303


def test_falsches_format_zaehlt_nicht():
    a = baue(bremse_je_adresse=2, bremse_gesamt=100)
    for _ in range(5):
        assert sende(a.client, "/verknuepfen", {"code": "zu-kurz"}).status_code == 400
    a.quelle.spiel[V.SQL_CODE_PRUEFEN] = gilt_bis(SPIELER_A, START + timedelta(minutes=5))
    assert sende(a.client, "/verknuepfen", {"code": CODE}).status_code == 303


def test_ein_schon_eingeloester_code_ist_ein_fehlversuch():
    # Der Code GILT noch im Spielschema - nur die eigene Tabelle kennt ihn schon. So kommt
    # jeder Versuch bis zum INSERT, und erst der Primärschlüssel sagt nein.
    a = baue(bremse_je_adresse=2, bremse_gesamt=100)
    a.quelle.spiel[V.SQL_CODE_PRUEFEN] = gilt_bis(SPIELER_A, START + timedelta(minutes=5))
    a.quelle.eingeloest[V.code_hash(CODE)] = {"spieler": SPIELER_A,
                                              "eingeloest_am": START.replace(tzinfo=None)}
    for _ in range(2):
        assert sende(a.client, "/verknuepfen", {"code": CODE}).status_code == 400
    assert len(a.quelle.geschrieben(V.EIGEN_CODE_EINTRAGEN)) == 2
    assert sende(a.client, "/verknuepfen", {"code": CODE}).status_code == 429
    assert len(a.quelle.geschrieben(V.EIGEN_CODE_EINTRAGEN)) == 2
