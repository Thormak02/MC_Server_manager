"""Die Rangliste der Bezwinger [Q45 G3] - Siege über Minibosse, gegen die Probenbank.

Gezählt wird nur ein Kampf im Stand SIEG: VERFALLEN (Topf verfallen), RUECKZUG, OFFEN und
ERSTATTET zählen nicht. Die Einfügefolge, die Kennungsfolge und die Namensfolge liegen
anders als die erwartete Rangfolge.
"""
from __future__ import annotations

import html as htmllib
import re
from spielerseite import ranglisten as R
from spielerseite.tests.hilfen import baue
from spielerseite.tests.probenbank import Probenbank

K = {i: f"{i}{i}{i}{i}{i}{i}{i}{i}-0000-4000-8000-00000000000{i}" for i in range(1, 10)}


def _zeilen(seite: str) -> list[list[str]]:
    rumpf = "".join(re.findall(r"<tbody>(.*?)</tbody>", seite, re.S))
    raus = []
    for zeile in re.findall(r"<tr>(.*?)</tr>", rumpf, re.S):
        zellen = re.findall(r"<td[^>]*>(.*?)</td>", zeile, re.S)
        raus.append([" ".join(htmllib.unescape(re.sub(r"<[^>]+>", "", z)).split())
                     for z in zellen])
    return raus


def _kampf(bank: Probenbank, nr: int, stand: str, *sieger: int, weg: str = "WILD") -> None:
    kennung = f"0000000{nr}-45aa-4000-8000-000000000000"
    # Die Probenbank kennt nur die Spalten der Leseliste.
    bank.lege("gegner_kampf", {"id": kennung, "stand": stand, "weg": weg})
    for s in sieger:
        bank.lege("gegner_anteil", {"kampf": kennung, "spieler": K[s]})


def _namen(bank: Probenbank, **namen: str) -> None:
    for schluessel, name in namen.items():
        bank.lege("spielernamen", {"spieler": K[int(schluessel[1:])], "name": name})


def test_45q_r1_nur_siege_zaehlen():
    bank = Probenbank()
    _namen(bank, K1="Anton", K2="Berta", K3="Clara")
    _kampf(bank, 1, "SIEG", 1, 2)
    _kampf(bank, 2, "SIEG", 2)
    _kampf(bank, 3, "VERFALLEN", 1, 3)           # Lava-Sieg: zaehlt fuer niemanden
    _kampf(bank, 4, "RUECKZUG", 1)
    _kampf(bank, 5, "OFFEN", 1)
    _kampf(bank, 6, "SIEG", 2)
    seite = baue(quelle=bank).client.get("/ranglisten?liste=bezwinger").text
    assert _zeilen(seite) == [["1", "Berta", "3"], ["2", "Anton", "1"]]
    assert "Bezwinger" in seite and "Lava" in seite


def test_45q_r2_gleichstand_nach_kennung():
    bank = Probenbank()
    _namen(bank, K1="Zora", K2="Anna")
    _kampf(bank, 1, "SIEG", 2, 1)
    seite = baue(quelle=bank).client.get("/ranglisten?liste=bezwinger").text
    assert [z[1] for z in _zeilen(seite)] == ["Zora", "Anna"]


def test_45q_r3_traegt_dieselbe_grenze():
    a = baue(ranglisten_plaetze=7)
    assert a.client.get("/ranglisten?liste=bezwinger").status_code == 200
    [aufruf] = a.quelle.gefragt(R.SQL_RANG_BEZWINGER)
    assert aufruf[2]["grenze"] == aufruf[3] == 7


def test_49g_r4_ueberfaelle_zaehlen_nie():
    """[R49 G] Ein Überfall (Weg UEBERFALL) zählt nie - auch im Stand SIEG; Vanilla-Bosse
    (UEBERNAHME) und Lockmittel zählen wie jeder Sieg."""
    bank = Probenbank()
    _namen(bank, K1="Anton", K2="Berta", K3="Clara")
    _kampf(bank, 1, "SIEG", 1, weg="UEBERFALL")
    _kampf(bank, 2, "SIEG", 1, weg="UEBERFALL")
    _kampf(bank, 3, "SIEG", 1, 3, weg="UEBERFALL")
    _kampf(bank, 4, "SIEG", 2, weg="UEBERNAHME")
    _kampf(bank, 5, "SIEG", 3, weg="LOCKMITTEL")
    _kampf(bank, 6, "SIEG", 3)
    seite = baue(quelle=bank).client.get("/ranglisten?liste=bezwinger").text
    assert _zeilen(seite) == [["1", "Clara", "2"], ["2", "Berta", "1"]]
