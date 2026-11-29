"""Der Zwischenspeicher: höchstens eine Abfrage je Frist - und nie für die Seiten EINES Spielers."""
from __future__ import annotations

from datetime import datetime, timezone

import pytest

from spielerseite import aushang as A
from spielerseite import profil as P
from spielerseite import ranglisten as R
from spielerseite.datenbank import SATZ_NICHT_ERREICHBAR, DatenFehler
from spielerseite.tests.hilfen import SPIELER_A, Attrappe, Uhr, baue, hinweise, verknuepfe
from spielerseite.zwischenspeicher import Zwischenspeicher

SATZ = "SELECT spieler, mark FROM kassen"


def _zahl(a, sql: str) -> int:
    return len(a.quelle.gefragt(sql))


def test_zweiter_aufruf_in_derselben_frist_fragt_nicht_danach_wieder():
    a = baue(zwischenspeicher_sekunden=60)
    pfad = "/ranglisten?liste=vermoegen"
    a.client.get(pfad)
    a.client.get(pfad)
    assert _zahl(a, R.SQL_RANG_VERMOEGEN) == 1
    a.uhr.vor(seconds=59, milliseconds=999)           # eine Millisekunde vor der Grenze
    a.client.get(pfad)
    assert _zahl(a, R.SQL_RANG_VERMOEGEN) == 1
    a.uhr.vor(milliseconds=1)                          # genau auf der Grenze: frisch geholt
    a.client.get(pfad)
    assert _zahl(a, R.SQL_RANG_VERMOEGEN) == 2


def test_die_antwort_kommt_aus_dem_speicher_auch_wenn_die_datenbank_sich_aendert():
    a = baue(zwischenspeicher_sekunden=60)
    a.quelle.spiel[R.SQL_RANG_VERMOEGEN] = [{"spieler": SPIELER_A, "wert": 7}]
    assert "<td class=\"zahlspalte\">7</td>" in a.client.get("/ranglisten?liste=vermoegen").text
    a.quelle.spiel[R.SQL_RANG_VERMOEGEN] = [{"spieler": SPIELER_A, "wert": 9}]
    assert "<td class=\"zahlspalte\">7</td>" in a.client.get("/ranglisten?liste=vermoegen").text
    a.uhr.vor(seconds=60)
    assert "<td class=\"zahlspalte\">9</td>" in a.client.get("/ranglisten?liste=vermoegen").text


def test_je_abfrage_und_werte_ein_eintrag():
    a = baue(zwischenspeicher_sekunden=60)
    for zeitraum in ("heute", "7-tage", "heute", "7-tage"):
        a.client.get("/ranglisten?liste=spielzeit&zeitraum=" + zeitraum)
    gefragt = a.quelle.gefragt(R.SQL_RANG_SPIELZEIT)
    assert len(gefragt) == 2
    assert {(z[2]["bis"] - z[2]["von"]).days for z in gefragt} == {0, 6}


def test_ein_datenbankfehler_wird_nicht_gemerkt():
    a = baue(zwischenspeicher_sekunden=60)
    a.quelle.spiel[R.SQL_RANG_VERMOEGEN] = DatenFehler(SATZ_NICHT_ERREICHBAR, "Probe")
    assert hinweise(a.client.get("/ranglisten?liste=vermoegen").text) == [SATZ_NICHT_ERREICHBAR]
    a.quelle.spiel[R.SQL_RANG_VERMOEGEN] = [{"spieler": SPIELER_A, "wert": 5}]
    seite = a.client.get("/ranglisten?liste=vermoegen").text   # dieselbe Sekunde
    assert hinweise(seite) == [] and "<td class=\"zahlspalte\">5</td>" in seite
    assert _zahl(a, R.SQL_RANG_VERMOEGEN) == 2


def test_profil_geht_nie_durch_den_zwischenspeicher():
    a = baue(zwischenspeicher_sekunden=60)
    verknuepfe(a, SPIELER_A)
    a.client.get("/profil")
    a.client.get("/profil")
    assert _zahl(a, P.SQL_RANG) == 2
    assert a.laufzeit.oeffentlich.eintraege == 0


def test_bannliste_trifft_den_speicher_innerhalb_der_minute():
    # Mit :jetzt im Satz hätte jede Sekunde einen eigenen Schlüssel - die Stichzeit nicht.
    a = baue(uhr=Uhr(datetime(2026, 3, 10, 14, 30, 5, tzinfo=timezone.utc)),
             zwischenspeicher_sekunden=60)
    a.client.get("/bannliste")
    a.uhr.vor(seconds=54)                              # 14:30:59
    a.client.get("/bannliste")
    assert _zahl(a, A.SQL_BANNLISTE) == 1
    a.uhr.vor(seconds=1)                               # 14:31:00 - neue Frist, neue Stichzeit
    a.client.get("/bannliste")
    gefragt = a.quelle.gefragt(A.SQL_BANNLISTE)
    assert [z[2]["jetzt"] for z in gefragt] == [datetime(2026, 3, 10, 14, 30),
                                                datetime(2026, 3, 10, 14, 31)]


# --- der Speicher allein ------------------------------------------------------------------

def _speicher(sekunden: int = 60, hoechstens: int = 10) -> tuple[Zwischenspeicher, Attrappe, Uhr]:
    quelle, uhr = Attrappe(), Uhr()
    return Zwischenspeicher(quelle, uhr, sekunden=sekunden, hoechstens=hoechstens), quelle, uhr


def test_die_grenze_wird_mitgegeben_und_ist_teil_des_schluessels():
    speicher, quelle, _ = _speicher()
    speicher.frage(SATZ, {"a": 1}, grenze=3)
    speicher.frage(SATZ, {"a": 1}, grenze=4)
    speicher.frage(SATZ, {"a": 1}, grenze=3)
    assert [(z[2], z[3]) for z in quelle.gefragt()] == [({"a": 1}, 3), ({"a": 1}, 4)]


def test_zurueck_kommt_eine_kopie():
    speicher, quelle, _ = _speicher()
    quelle.spiel[SATZ] = [{"spieler": "x", "mark": 1}]
    # Beide Wege: die frisch geholte Antwort und die aus dem Speicher.
    for _ in range(2):
        antwort = speicher.frage(SATZ, grenze=5)
        antwort[0]["mark"] = 999
        antwort.append({"fremd": True})
    assert speicher.frage(SATZ, grenze=5) == [{"spieler": "x", "mark": 1}]
    assert len(quelle.gefragt()) == 1


def test_null_sekunden_schaltet_ab():
    speicher, quelle, _ = _speicher(sekunden=0)
    speicher.frage(SATZ, grenze=1)
    speicher.frage(SATZ, grenze=1)
    assert len(quelle.gefragt()) == 2 and speicher.eintraege == 0


def test_hoechstens_so_viele_eintraege_zuerst_die_abgelaufenen_dann_die_aeltesten():
    speicher, quelle, uhr = _speicher(sekunden=60, hoechstens=2)
    speicher.frage(SATZ, {"n": 1}, grenze=1)
    uhr.vor(seconds=1)
    speicher.frage(SATZ, {"n": 2}, grenze=1)
    uhr.vor(seconds=1)
    speicher.frage(SATZ, {"n": 3}, grenze=1)        # voll: der älteste (n=1) geht
    assert speicher.eintraege == 2
    speicher.frage(SATZ, {"n": 2}, grenze=1)        # noch da
    speicher.frage(SATZ, {"n": 1}, grenze=1)        # weg, also neu gefragt
    assert [z[2]["n"] for z in quelle.gefragt()] == [1, 2, 3, 1]
    assert speicher.eintraege == 2


def test_volle_ablage_raeumt_zuerst_die_abgelaufenen():
    speicher, quelle, uhr = _speicher(sekunden=60, hoechstens=3)
    speicher.frage(SATZ, {"n": 1}, grenze=1)
    speicher.frage(SATZ, {"n": 2}, grenze=1)
    uhr.vor(seconds=30)
    speicher.frage(SATZ, {"n": 3}, grenze=1)
    uhr.vor(seconds=30)                              # n=1 und n=2 sind jetzt abgelaufen
    speicher.frage(SATZ, {"n": 4}, grenze=1)
    assert speicher.eintraege == 2                   # n=3 und n=4
    speicher.frage(SATZ, {"n": 3}, grenze=1)
    assert [z[2]["n"] for z in quelle.gefragt()] == [1, 2, 3, 4]


@pytest.mark.parametrize("jetzt, sekunden, erwartet", [
    (datetime(2026, 3, 10, 12, 0, 45, 123000, tzinfo=timezone.utc), 60,
     datetime(2026, 3, 10, 12, 0, tzinfo=timezone.utc)),
    (datetime(2026, 3, 10, 12, 1, 0, tzinfo=timezone.utc), 60,
     datetime(2026, 3, 10, 12, 1, tzinfo=timezone.utc)),
    (datetime(2026, 3, 10, 12, 0, 59, 999000, tzinfo=timezone.utc), 60,
     datetime(2026, 3, 10, 12, 0, tzinfo=timezone.utc)),
    (datetime(2026, 3, 10, 12, 7, 30, tzinfo=timezone.utc), 300,
     datetime(2026, 3, 10, 12, 5, tzinfo=timezone.utc)),
    (datetime(2026, 3, 10, 12, 7, 30, 5000, tzinfo=timezone.utc), 0,
     datetime(2026, 3, 10, 12, 7, 30, 5000, tzinfo=timezone.utc)),
])
def test_stichzeit_ist_der_anfang_der_frist(jetzt, sekunden, erwartet):
    speicher, _, _ = _speicher(sekunden=sekunden)
    assert speicher.stichzeit(jetzt) == erwartet
