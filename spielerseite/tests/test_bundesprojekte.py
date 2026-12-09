"""Die Seite /bundesprojekte und die Rangliste der Goenner - gegen die Probenbank.

Die Regeln stecken im SQL (Reihenfolge der Spender, erstattete Projekte zaehlen nicht) und in
der Vorlage (Balken bleibt voll ueber dem Ziel, ein abgebrochenes Projekt zeigt keine
Spender). Darum laeuft alles gegen echte SQL-Zeilen und nicht gegen die Attrappe.
"""
from __future__ import annotations

import html as htmllib
import re
from datetime import datetime

from spielerseite import bundesprojekte as B
from spielerseite import ranglisten as R
from spielerseite.datenbank import SATZ_NICHT_ERREICHBAR, DatenFehler
from spielerseite.tests.hilfen import baue, hinweise
from spielerseite.tests.probenbank import Probenbank

K = {i: f"{i}{i}{i}{i}{i}{i}{i}{i}-0000-4000-8000-00000000000{i}" for i in range(1, 10)}


def naiv(jahr, monat, tag) -> datetime:
    return datetime(jahr, monat, tag)


def _projekt(bank: Probenbank, nummer: int, name: str, ziel: int, stand: int, zustand: str,
             *, erstattet: int = 0, beschreibung: str = "Ein Vorhaben.") -> None:
    bank.lege("bundesprojekte", {
        "id": nummer, "schluessel": "p" + str(nummer), "name": name,
        "beschreibung": beschreibung, "ziel": ziel, "stand": stand, "zustand": zustand,
        "erstattet": erstattet, "eroeffnet_am": naiv(2026, 12, nummer),
        "erreicht_am": naiv(2026, 12, 20) if zustand in ("erreicht", "gebaut") else None,
        "beendet_am": naiv(2026, 12, 25) if zustand in ("gebaut", "geschlossen") else None})


def _spende(bank: Probenbank, projekt: int, kennung: str, summe: int, tag: int = 1) -> None:
    bank.lege("bundesprojekt_spenden", {"projekt_id": projekt, "spieler": kennung,
                                        "summe": summe, "zuletzt_am": naiv(2026, 12, tag)})


def _zeilen(seite: str) -> list[list[str]]:
    rumpf = "".join(re.findall(r"<tbody>(.*?)</tbody>", seite, re.S))
    raus = []
    for zeile in re.findall(r"<tr>(.*?)</tr>", rumpf, re.S):
        zellen = re.findall(r"<td[^>]*>(.*?)</td>", zeile, re.S)
        raus.append([" ".join(htmllib.unescape(re.sub(r"<[^>]+>", "", z)).split())
                     for z in zellen])
    return raus


def _namen(bank: Probenbank, **namen: str) -> None:
    for schluessel, name in namen.items():
        bank.lege("spielernamen", {"spieler": K[int(schluessel[1:])], "name": name})


def test_ohne_projekte_ein_satz():
    seite = baue(quelle=Probenbank()).client.get("/bundesprojekte")
    assert seite.status_code == 200
    assert "Zurzeit gibt es kein Bundesprojekt" in seite.text


def test_balken_prozent_und_spender_nach_summe_dann_frueherer():
    bank = Probenbank()
    _namen(bank, K1="Clara", K2="Berta", K3="Anton")
    _projekt(bank, 1, "Marktbrunnen", 200000, 50000, "offen")
    _spende(bank, 1, K[1], 10000, tag=5)
    _spende(bank, 1, K[2], 20000, tag=9)
    _spende(bank, 1, K[3], 20000, tag=2)          # gleiche Summe, frueher: vor Berta
    seite = baue(quelle=bank).client.get("/bundesprojekte").text
    assert "Marktbrunnen" in seite and "25 %" in seite
    assert "50.000 von 200.000 Mark" in seite
    assert [z[1] for z in _zeilen(seite)] == ["Anton", "Berta", "Clara"]


def test_ueber_dem_ziel_bleibt_der_balken_voll_und_die_zahl_stimmt():
    bank = Probenbank()
    _projekt(bank, 1, "Turm", 100000, 130000, "erreicht")
    seite = baue(quelle=bank).client.get("/bundesprojekte").text
    assert "130.000 von 100.000 Mark (130 %)" in seite
    assert 'max="100000" value="100000"' in seite
    assert "über das Ziel hinaus" in seite
    assert "Ziel erreicht" in seite


def test_laufende_vor_der_geschichte_und_abgebrochen_ohne_spenderliste():
    bank = Probenbank()
    _namen(bank, K1="Clara")
    _projekt(bank, 1, "Altes Tor", 50000, 50000, "gebaut")
    _projekt(bank, 2, "Abgesagt", 90000, 4000, "geschlossen", erstattet=1)
    _projekt(bank, 3, "Neu", 70000, 0, "offen")
    _spende(bank, 1, K[1], 50000)
    _spende(bank, 2, K[1], 4000)
    a = baue(quelle=bank)
    seite = a.client.get("/bundesprojekte").text
    assert seite.index("Laufende Projekte") < seite.index("Neu") < seite.index("Geschichte")
    assert seite.index("Geschichte") < seite.index("Altes Tor")
    assert "Alle Spenden gingen zurück" in seite
    # Nur das gebaute Projekt hat eine Spenderliste; das erstattete wurde nicht einmal gefragt.
    assert _zeilen(seite) == [["1", "Clara", "50.000"]]
    gefragt = a.quelle.gefragt(B.SQL_SPENDER)
    assert sorted(g[2]["projekt"] for g in gefragt) == [1, 3]


def test_text_wird_maskiert():
    bank = Probenbank()
    _projekt(bank, 1, "<script>x</script>", 1000, 0, "offen", beschreibung="<b>fett</b>")
    seite = baue(quelle=bank).client.get("/bundesprojekte").text
    assert "<script>x" not in seite and "&lt;script&gt;" in seite
    assert "<b>fett" not in seite


def test_ohne_datenbank_ein_satz_statt_eines_fehlers():
    a = baue()
    a.quelle.spiel[B.SQL_BUNDESPROJEKTE] = DatenFehler(SATZ_NICHT_ERREICHBAR, "Probe")
    antwort = a.client.get("/bundesprojekte")
    assert antwort.status_code == 200
    assert hinweise(antwort.text) == [SATZ_NICHT_ERREICHBAR]


def test_grenze_im_limit_und_in_der_lesefunktion():
    a = baue(listen_hoechstens=7)
    a.client.get("/bundesprojekte")
    [aufruf] = a.quelle.gefragt(B.SQL_BUNDESPROJEKTE)
    assert "LIMIT :grenze" in B.SQL_BUNDESPROJEKTE
    assert aufruf[2]["grenze"] == aufruf[3] == 7


def test_navigation_nennt_die_seite():
    seite = baue().client.get("/bundesprojekte").text
    assert '<a href="/bundesprojekte" aria-current="page">Bundesprojekte</a>' in seite


# --- Rangliste Goenner ---------------------------------------------------------------------

def test_goenner_summe_ueber_projekte_ohne_erstattete():
    bank = Probenbank()
    _namen(bank, K1="Clara", K2="Berta", K3="Anton")
    _projekt(bank, 1, "A", 1000, 0, "offen")
    _projekt(bank, 2, "B", 1000, 0, "gebaut")
    _projekt(bank, 3, "C", 1000, 0, "geschlossen", erstattet=1)
    _spende(bank, 1, K[1], 300)
    _spende(bank, 2, K[1], 300)                   # Clara 600
    _spende(bank, 1, K[2], 500)                   # Berta 500
    _spende(bank, 3, K[3], 9000)                  # Anton: nur erstattet, steht nicht darin
    _spende(bank, 3, K[2], 9000)                  # und zaehlt bei Berta nicht mit
    seite = baue(quelle=bank).client.get("/ranglisten?liste=goenner").text
    assert _zeilen(seite) == [["1", "Clara", "600"], ["2", "Berta", "500"]]
    assert "Gönner" in seite and "zurückgezahlt" in seite


def test_goenner_gleichstand_nach_kennung():
    bank = Probenbank()
    _namen(bank, K1="Zora", K2="Anna")
    _projekt(bank, 1, "A", 1000, 0, "offen")
    _spende(bank, 1, K[2], 100)
    _spende(bank, 1, K[1], 100)
    seite = baue(quelle=bank).client.get("/ranglisten?liste=goenner").text
    assert [z[1] for z in _zeilen(seite)] == ["Zora", "Anna"]


def test_goenner_traegt_dieselbe_grenze():
    a = baue(ranglisten_plaetze=7)
    assert a.client.get("/ranglisten?liste=goenner").status_code == 200
    [aufruf] = a.quelle.gefragt(R.SQL_RANG_GOENNER)
    assert aufruf[2]["grenze"] == aufruf[3] == 7


def test_prozent_nach_unten_und_ohne_teilen_durch_null():
    assert B.prozent(999, 1000) == 99
    assert B.prozent(1000, 1000) == 100
    assert B.prozent(5, 0) == 100
