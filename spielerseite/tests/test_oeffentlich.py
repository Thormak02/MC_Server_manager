"""Die öffentlichen Seiten: Start, Ranglisten, Städte, Bannliste, Team - und die Teile des
Profils, deren Regel im SQL steckt.

Die Regeln dieser Seiten stecken im SQL (Stadtkassen raus, geltende Banne, Stadtbürger
ohne Besitzer, Reihenfolge und Gleichstand). Darum laufen die meisten Proben hier gegen
die ``Probenbank`` - eine echte SQL-Maschine mit den Tabellen der Leseliste -, und nicht
gegen die Attrappe, die jeden Satz annimmt. Das Profil steht hinter der Verknüpfung, und
die braucht das eigene Schema: Dort nimmt ``_Mischquelle`` die Attrappe für die Sitzung
und die Probenbank für das Spielschema.

JEDE REIHENFOLGEPROBE trennt die Ordnungen: Die erwartete Folge ist eine andere als die
nach Namen (auf- und absteigend), die nach Kennung und die Einfügefolge. Eine Zeile im
Rumpf hält das fest (Notiz sortierprobe-trennt-name-und-zeit) - sonst wäre die Probe grün
mit und ohne ``ORDER BY``.
"""
from __future__ import annotations

import html as htmllib
import re
from datetime import date, datetime, timedelta, timezone
from zoneinfo import ZoneInfo

import pytest

from spielerseite import aushang as A
from spielerseite import namen as N
from spielerseite import ranglisten as R
from spielerseite import staedte as S
from spielerseite import ueberblick as U
from spielerseite.datenbank import SATZ_NICHT_ERREICHBAR, DatenFehler
from spielerseite.tests.hilfen import PAKET, SPIELER_A, Attrappe, Uhr, baue, hinweise, verknuepfe
from spielerseite.tests.probenbank import Probenbank

BERLIN = ZoneInfo("Europe/Berlin")

# Kennungen, alphabetisch K1 < K2 < ... - die Namen dazu liegen absichtlich anders.
K = {i: f"{i}{i}{i}{i}{i}{i}{i}{i}-0000-4000-8000-00000000000{i}" for i in range(1, 10)}
STADTKASSE = "aaaaaaaa-0000-4000-8000-0000000000aa"
NIEMAND = "eeeeeeee-0000-4000-8000-0000000000ee"


def naiv(jahr, monat, tag, stunde=0, minute=0, sekunde=0, ms=0) -> datetime:
    return datetime(jahr, monat, tag, stunde, minute, sekunde, ms * 1000)


def _bank(**namen: str) -> Probenbank:
    """Eine Probenbank mit Spielernamen: ``_bank(K1="Clara", ...)``."""
    bank = Probenbank()
    for schluessel, name in namen.items():
        bank.lege("spielernamen", {"spieler": K[int(schluessel[1:])], "name": name})
    return bank


def _zeilen(seite: str) -> list[list[str]]:
    """Die Zellen jeder Tabellenzeile im Rumpf - als Klartext."""
    rumpf = "".join(re.findall(r"<tbody>(.*?)</tbody>", seite, re.S))
    raus = []
    for zeile in re.findall(r"<tr>(.*?)</tr>", rumpf, re.S):
        zellen = re.findall(r"<td[^>]*>(.*?)</td>", zeile, re.S)
        raus.append([" ".join(htmllib.unescape(re.sub(r"<[^>]+>", "", z)).split())
                     for z in zellen])
    return raus


def _spalte(seite: str, nummer: int) -> list[str]:
    return [z[nummer] for z in _zeilen(seite)]


def _getrennt(erwartet: list[str], *andere: list[str]) -> None:
    """Die erwartete Folge fällt mit keiner anderen Ordnung zusammen."""
    assert erwartet != sorted(erwartet) and erwartet != sorted(erwartet, reverse=True)
    for folge in andere:
        assert erwartet != folge, folge


# --- Startseite ------------------------------------------------------------------------

def test_start_zeigt_kennzahlen_und_die_wege():
    bank = _bank(K1="Anna", K2="Bert", K3="Cleo")
    bank.lege("parzellen",
              {"id": 1, "art": "freistadt", "zustand": "aktiv", "eigentuemer": K[1], "name": "A"},
              {"id": 2, "art": "freistadt", "zustand": "gekuendigt", "eigentuemer": K[2],
               "name": "B"},
              {"id": 3, "art": "parzelle", "zustand": "aktiv", "eigentuemer": K[3]})
    a = baue(quelle=bank)
    seite = a.client.get("/").text
    # Drei Spieler: Die Zahl steht erst ab zehn da - vorher sagt sie nur "neu".
    assert "zaehlstand" not in seite
    for i in range(7):
        bank.lege("spielernamen", {"spieler": f"{i}bbbbbbb-0000-4000-8000-0000000000bb",
                                   "name": f"Gast{i}"})
    a = baue(quelle=bank)
    stand = re.search(r'<p class="zaehlstand">(.*?)</p>', a.client.get("/").text, re.S)
    assert stand and re.sub(r"<[^>]+>", "", stand.group(1)) == (
        "Bisher waren 10 Spieler im Bund, 1 Freistadt ist gegründet.")
    for ziel in ("/termine", "/ranglisten", "/staedte", "/chronik", "/bannliste", "/team",
                 "/karten", "/anmelden"):
        assert 'href="' + ziel + '"' in seite
    assert "Altfurt" in seite and "online" not in seite.lower()


def test_spieladresse_eingestellt_sonst_der_rechner_der_seite():
    """Leer war live der Normalfall - und die wichtigste Angabe fehlte still."""
    for adresse, erwartet in (("", "seite.probe"), ("spiel.probe", "spiel.probe"), ("-", None)):
        a = baue(quelle=Probenbank(), spieladresse=adresse)
        seite = a.client.get("/").text
        assert ("Adresse zum Mitspielen" in seite) is (erwartet is not None)
        assert re.findall(r'<code id="spieladresse">([^<]*)</code>', seite) == (
            [erwartet] if erwartet else [])


def test_kaestchen_zerlegen_ihren_satz_nicht_in_spalten():
    """24.12.2026: Mit display: flex am label wurde jeder Verweis im Satz eine eigene Spalte - auf
    dem Handy lief der Text, dem man vor dem Bestellen zustimmt, über den Rand."""
    css = (PAKET / "statisch" / "css" / "seite.css").read_text(encoding="utf-8")
    [regel] = re.findall(r"\.kaestchen label \{([^}]*)\}", css)
    assert "display: block" in regel and "flex" not in regel


def test_startseite_fuehrt_zur_stadtkarte_nicht_zu_bluemap():
    """Nutzer 24.12.2026: Die ganze BlueMap auf der Startseite erzeugt Reibung."""
    knoepfe = baue(quelle=Probenbank()).client.get("/").text.split('class="knoepfe"')[1]
    assert 'href="/altfurt">Stadtkarte öffnen</a>' in knoepfe.split("</p>")[0]


def test_jede_welt_hat_ihre_eigene_karte_im_neuen_tab():
    from spielerseite import weltkarten

    a = baue(quelle=Probenbank(), karten_vorsilbe="hauptwelt_freimarken_")
    seite = a.client.get("/karten").text
    ziele = re.findall(r'<a href="(/karte/#[^"]+)" target="_blank" rel="noopener">', seite)
    assert sorted(ziele) == sorted("/karte/#hauptwelt_freimarken_" + k.welt
                                   for k in weltkarten.ALLE)
    # Die Bauwelten stehen vorn.
    assert ziele[:5] == ["/karte/#hauptwelt_freimarken_" + k.welt for k in weltkarten.BAUWELTEN]
    # Nirgends auf der Seite öffnet BlueMap im selben Tab.
    for vorlage in (PAKET / "vorlagen").glob("*.html"):
        for verweis in re.findall(r'<a [^>]*href="/karte/[^>]*>', vorlage.read_text("utf-8")):
            assert 'target="_blank"' in verweis, vorlage.name


def test_menue_gruppen_nennen_jede_seite_und_die_eigene_gruppe():
    a = baue(quelle=Probenbank())
    seite = a.client.get("/termine").text
    kopf = seite.split('<nav class="navigation"')[1].split("</nav>")[0]
    assert re.findall(r"<summary[^>]*>([^<]+)</summary>", kopf) == ["Welt", "Wirtschaft", "Bund"]
    assert re.findall(r'<summary class="hier">([^<]+)</summary>', kopf) == ["Bund"]
    assert set(re.findall(r'href="([^"]+)"', kopf)) == {
        "/karten", "/altfurt", "/staedte", "/markt", "/auftragsbrett", "/bundesprojekte",
        "/termine", "/ranglisten", "/chronik", "/team", "/bannliste", "/wiki", "/shop",
        "/anmelden"}


def test_start_ohne_datenbank_erscheint_trotzdem():
    a = baue()
    a.quelle.spiel[U.SQL_SPIELER_ZAHL] = DatenFehler(SATZ_NICHT_ERREICHBAR, "Probe")
    antwort = a.client.get("/")
    assert antwort.status_code == 200
    assert hinweise(antwort.text) == [SATZ_NICHT_ERREICHBAR]
    assert 'href="/ranglisten"' in antwort.text


# --- Rangliste Spielzeit ------------------------------------------------------------------

def _spielzeit(bank: Probenbank, kennung: str, tag: date, taetig: int, sekunden: int = 0):
    bank.lege("spielzeit", {"spieler": kennung, "tag": tag, "taetig_sekunden": taetig,
                            "sekunden": sekunden or taetig})


def test_spielzeit_nach_wert_nicht_nach_name():
    bank = _bank(K1="Clara", K2="Berta", K3="Anton")
    heute = date(2026, 3, 10)
    _spielzeit(bank, K[2], heute, 600)
    _spielzeit(bank, K[1], heute, 1800)
    _spielzeit(bank, K[3], heute, 1200)
    a = baue(quelle=bank)
    seite = a.client.get("/ranglisten?liste=spielzeit&zeitraum=heute").text
    erwartet = ["Clara", "Anton", "Berta"]
    _getrennt(erwartet, ["Clara", "Berta", "Anton"],      # nach Kennung
              ["Berta", "Clara", "Anton"])                # Einfügefolge
    assert _zeilen(seite) == [["1", "Clara", "30 Min."], ["2", "Anton", "20 Min."],
                              ["3", "Berta", "10 Min."]]


def test_spielzeit_zaehlt_nur_die_aktive_zeit_und_niemanden_ohne():
    bank = _bank(K1="Aktiv", K2="Nurda")
    heute = date(2026, 3, 10)
    _spielzeit(bank, K[1], heute, 120, sekunden=60)       # aktiv mehr als anwesend: egal
    _spielzeit(bank, K[2], heute, 0, sekunden=7200)       # zwei Stunden da, nichts getan
    a = baue(quelle=bank)
    seite = a.client.get("/ranglisten?liste=spielzeit&zeitraum=heute").text
    assert _zeilen(seite) == [["1", "Aktiv", "2 Min."]]


def test_zeitraum_ueber_mitternacht_in_ortszeit():
    # 23:30 UTC am 10.03. ist in Berlin (MEZ) 00:30 am 11.03. - "heute" ist der 11.
    spaet = datetime(2026, 3, 10, 23, 30, tzinfo=timezone.utc)
    for zone, erwartet in (("Europe/Berlin", "Neu"), ("UTC", "Alt")):
        bank = _bank(K1="Neu", K2="Alt")
        _spielzeit(bank, K[1], date(2026, 3, 11), 600)
        _spielzeit(bank, K[2], date(2026, 3, 10), 900)
        a = baue(quelle=bank, uhr=Uhr(spaet), zeitzone=zone)
        seite = a.client.get("/ranglisten?liste=spielzeit&zeitraum=heute").text
        assert _spalte(seite, 1) == [erwartet], zone


def test_sieben_tage_sind_heute_und_sechs_davor_grenzen_genau():
    bank = _bank(K1="Erster", K2="Davor", K3="Heute")
    _spielzeit(bank, K[1], date(2026, 3, 4), 600)      # von = 10. minus 6 = 4. -> dabei
    _spielzeit(bank, K[2], date(2026, 3, 3), 900)      # einen Tag zu früh -> nicht dabei
    _spielzeit(bank, K[3], date(2026, 3, 10), 300)     # bis = heute -> dabei
    _spielzeit(bank, K[3], date(2026, 3, 11), 5000)    # morgen (gibt es nicht) -> nicht dabei
    a = baue(quelle=bank)
    seite = a.client.get("/ranglisten?liste=spielzeit&zeitraum=7-tage").text
    assert _spalte(seite, 1) == ["Erster", "Heute"]
    [aufruf] = bank.gefragt(R.SQL_RANG_SPIELZEIT)
    assert (aufruf[2]["von"], aufruf[2]["bis"]) == (date(2026, 3, 4), date(2026, 3, 10))
    # Gesamt nimmt alles, auch den Tag, der zu früh war.
    seite = a.client.get("/ranglisten?liste=spielzeit&zeitraum=gesamt").text
    assert _spalte(seite, 1) == ["Heute", "Davor", "Erster"]


@pytest.mark.parametrize("jetzt, zone, tage, erwartet", [
    # Frühjahr: Seit 01:00 UTC am 29.03. gilt MESZ (+2). 22:30 UTC ist 00:30 am 30.03.
    (datetime(2026, 3, 29, 22, 30, tzinfo=timezone.utc), BERLIN, 1,
     (date(2026, 3, 30), date(2026, 3, 30))),
    (datetime(2026, 3, 29, 22, 30, tzinfo=timezone.utc), ZoneInfo("UTC"), 1,
     (date(2026, 3, 29), date(2026, 3, 29))),
    # Sieben Tage über die Umstellung: sieben KALENDERTAGE, kein Stundenrest.
    (datetime(2026, 3, 29, 22, 30, tzinfo=timezone.utc), BERLIN, 7,
     (date(2026, 3, 24), date(2026, 3, 30))),
    # Herbst: Bis 01:00 UTC am 25.10. gilt noch MESZ. 22:30 UTC am 24.10. ist 00:30 am 25.
    (datetime(2026, 10, 24, 22, 30, tzinfo=timezone.utc), BERLIN, 1,
     (date(2026, 10, 25), date(2026, 10, 25))),
    # Eine Stunde früher ist es in Berlin noch der 24.
    (datetime(2026, 10, 24, 21, 30, tzinfo=timezone.utc), BERLIN, 30,
     (date(2026, 9, 25), date(2026, 10, 24))),
])
def test_grenzen_in_ortszeit_auch_bei_zeitumstellung(jetzt, zone, tage, erwartet):
    assert R.grenzen(jetzt, zone, tage) == erwartet


# --- Rangliste Vermögen --------------------------------------------------------------------

def test_vermoegen_ohne_stadtkasse_auch_wenn_sie_die_reichste_ist():
    bank = _bank(K1="Clara", K2="Berta", K3="Anton")
    bank.lege("parzellen", {"id": 1, "art": "freistadt", "zustand": "gekuendigt",
                            "eigentuemer": K[9], "name": "Altstadt", "kasse": STADTKASSE},
              # Eine gewöhnliche Parzelle OHNE kasse - wie fast jede im Betrieb. Sie muss
              # hier liegen: Erst ein NULL in der Unterabfrage gibt dem Riegel
              # "p.kasse IS NOT NULL" seinen Zustand. Ohne ihn wäre NOT IN dann für jede
              # Zeile unbekannt und die Liste leer; ohne diese Zeile sähe es niemand.
              {"id": 2, "art": "parzelle", "zustand": "aktiv", "eigentuemer": K[1]})
    bank.lege("kassen", {"spieler": STADTKASSE, "mark": 1_000_000},
              {"spieler": K[2], "mark": 300}, {"spieler": K[1], "mark": 500},
              {"spieler": K[3], "mark": 400})
    bank.lege("goldkassen", {"spieler": K[2], "goldmark": 10_000_000})
    a = baue(quelle=bank)
    seite = a.client.get("/ranglisten?liste=vermoegen").text
    erwartet = ["Clara", "Anton", "Berta"]
    _getrennt(erwartet, ["Clara", "Berta", "Anton"], ["Berta", "Clara", "Anton"])
    assert _zeilen(seite) == [["1", "Clara", "500"], ["2", "Anton", "400"], ["3", "Berta", "300"]]
    assert STADTKASSE[:8] not in seite and "1.000.000" not in seite
    assert "10.000.000" not in seite                       # Goldmark nie öffentlich


def test_vermoegen_ohne_buendniskasse():
    # 40c-18: Die Kasse eines Buendnisses liegt in kassen wie ein Spieler und ist nie in
    # parzellen.kasse - nur buendnis_mitglied haelt sie aus der Liste.
    buendnis = "00000000-0000-0000-0000-0000000000b1"
    bank = _bank(K1="Clara", K2="Berta")
    bank.lege("buendnis_mitglied", {"buendnis": buendnis})
    bank.lege("kassen", {"spieler": buendnis, "mark": 800_000},
              {"spieler": K[1], "mark": 500}, {"spieler": K[2], "mark": 300})
    seite = baue(quelle=bank).client.get("/ranglisten?liste=vermoegen").text
    assert _zeilen(seite) == [["1", "Clara", "500"], ["2", "Berta", "300"]]
    assert "800.000" not in seite and "000000b1" not in seite


def test_vermoegen_ohne_das_treuhandkonto_des_auftragsbretts():
    # Die Treuhand liegt in kassen wie ein Spieler und ist nie in parzellen.kasse:
    # nur die feste Kennung (Treuhand.java) haelt sie aus der Liste.
    treuhand = "00000000-0000-0000-7472-657568616e64"
    bank = _bank(K1="Clara", K2="Berta")
    bank.lege("kassen", {"spieler": treuhand, "mark": 900_000},
              {"spieler": K[1], "mark": 500}, {"spieler": K[2], "mark": 300})
    seite = baue(quelle=bank).client.get("/ranglisten?liste=vermoegen").text
    assert _zeilen(seite) == [["1", "Clara", "500"], ["2", "Berta", "300"]]
    assert "900.000" not in seite and "00000000" not in seite


def test_vermoegen_ohne_die_kasse_einer_entfernten_stadt():
    # Freistadtbuch.beende bucht die Stadtkasse auf 0 ab und löscht die Stadtzeile - die
    # Kassenzeile bleibt stehen. Hier gibt es darum KEINE Parzelle mit dieser Kasse, und
    # NOT IN greift nicht: Nur "k.mark > 0" hält sie heraus.
    altkasse = "cccccccc-0000-4000-8000-0000000000cc"
    bank = _bank(K1="Clara", K2="Knapp", K3="Leer")
    bank.lege("kassen", {"spieler": altkasse, "mark": 0}, {"spieler": K[1], "mark": 500},
              {"spieler": K[2], "mark": 1}, {"spieler": K[3], "mark": 0})
    a = baue(quelle=bank)
    seite = a.client.get("/ranglisten?liste=vermoegen").text
    # Die Grenze genau: 1 Mark steht drin, 0 nicht - auch beim Spieler (gewollt, siehe
    # den Kopf von ranglisten.py). Ohne den Riegel stünde die Altkasse als "cccccccc" da.
    assert _zeilen(seite) == [["1", "Clara", "500"], ["2", "Knapp", "1"]]
    assert altkasse[:8] not in seite


def test_vermoegen_die_grenze_gilt_nach_dem_ausschluss_der_stadtkasse():
    bank = _bank(K1="Clara", K2="Berta")
    bank.lege("parzellen", {"id": 1, "art": "freistadt", "zustand": "aktiv",
                            "eigentuemer": K[9], "kasse": STADTKASSE})
    bank.lege("kassen", {"spieler": STADTKASSE, "mark": 9_000},
              {"spieler": K[1], "mark": 500}, {"spieler": K[2], "mark": 300},
              {"spieler": K[3], "mark": 100})
    a = baue(quelle=bank, ranglisten_plaetze=2)
    seite = a.client.get("/ranglisten?liste=vermoegen").text
    assert _spalte(seite, 1) == ["Clara", "Berta"]
    [aufruf] = bank.gefragt(R.SQL_RANG_VERMOEGEN)
    assert aufruf[2]["grenze"] == aufruf[3] == 2


def test_vermoegen_gleichstand_nach_kennung_nicht_nach_name_oder_einfuegung():
    bank = _bank(K4="Zora", K5="Aaron")
    bank.lege("kassen", {"spieler": K[5], "mark": 200}, {"spieler": K[4], "mark": 200})
    a = baue(quelle=bank)
    seite = a.client.get("/ranglisten?liste=vermoegen").text
    # K4 vor K5. Nach Namen stünde Aaron vorn, in der Einfügefolge auch.
    assert _spalte(seite, 1) == ["Zora", "Aaron"]
    assert sorted(["Zora", "Aaron"])[0] == "Aaron"


# --- Rangliste Wolkenwerder ------------------------------------------------------------------

def _wolken() -> Probenbank:
    bank = _bank(K1="Clara", K2="Berta", K3="Anton", K4="Fremd", K5="Hafen")
    bank.lege("parzellen",
              {"id": 5, "welt": "wolkenwerder", "art": "wolke", "eigentuemer": K[1]},
              {"id": 3, "welt": "wolkenwerder", "art": "wolke", "eigentuemer": K[2]},
              {"id": 7, "welt": "wolkenwerder", "art": "wolke", "eigentuemer": K[3]},
              {"id": 9, "welt": "andere", "art": "wolke", "eigentuemer": K[4]},
              {"id": 11, "welt": "wolkenwerder", "art": "werder", "eigentuemer": K[5]})
    bank.lege("wolkeninsel", {"parzelle_id": 5, "punkte": 100}, {"parzelle_id": 3, "punkte": 100},
              {"parzelle_id": 9, "punkte": 999}, {"parzelle_id": 11, "punkte": 999})
    bank.lege("wolke_herausforderung", {"parzelle_id": 5}, {"parzelle_id": 5},
              {"parzelle_id": 3}, {"parzelle_id": 7}, {"parzelle_id": 9})
    return bank


def test_wolkenwerder_wie_im_spiel_punkte_dann_inselnummer():
    bank = _wolken()
    a = baue(quelle=bank, wolkenwelt="wolkenwerder")
    seite = a.client.get("/ranglisten?liste=wolkenwerder").text
    erwartet = ["Berta", "Clara", "Anton"]
    _getrennt(erwartet, ["Clara", "Berta", "Anton"])      # Kennung = Einfügefolge
    # Insel 3 vor 5 bei 100 Punkten; Insel 7 ohne Punktzeile zählt 0. Stufe = Zahl der
    # Herausforderungen. Fremde Welt und Hafenwerder-Insel fehlen.
    assert _zeilen(seite) == [["1", "Berta", "100", "1"], ["2", "Clara", "100", "2"],
                              ["3", "Anton", "0", "1"]]
    [aufruf] = bank.gefragt(R.SQL_RANG_WOLKEN)
    assert aufruf[2]["welt"] == "wolkenwerder"


def test_wolkenwelt_ist_einstellung():
    a = baue(quelle=_wolken(), wolkenwelt="andere")
    assert _spalte(a.client.get("/ranglisten?liste=wolkenwerder").text, 1) == ["Fremd"]


# --- Freistädte: Rangliste, Verzeichnis, Stadtseite ---------------------------------------

O1, O2, O3, O4 = K[1], K[2], K[3], K[4]
B1, B2, B3, B4 = (f"b{i}b{i}b{i}b{i}-0000-4000-8000-00000000000{i}" for i in range(1, 5))


def _staedte() -> Probenbank:
    bank = Probenbank()
    for kennung, name in ((O1, "Olaf"), (O2, "Otto"), (O3, "Oda"), (O4, "Ole"), (B1, "Anna"),
                          (B2, "Zeno"), (B3, "Bea"), (B4, "Cem")):
        bank.lege("spielernamen", {"spieler": kennung, "name": name})
    stadt = {"art": "freistadt", "welt": "freistaedte"}
    bank.lege("parzellen",
              {"id": 21, "name": "Achental", "eigentuemer": O2, "zustand": "aktiv",
               "erworben_am": naiv(2026, 1, 2), **stadt},
              {"id": 20, "name": "Ostheim", "eigentuemer": O1, "zustand": "aktiv",
               "erworben_am": naiv(2026, 1, 1), "regeln": "<b>Kein Lava</b> & kein PvP", **stadt},
              {"id": 22, "name": "Zollburg", "eigentuemer": O3, "zustand": "gekuendigt",
               "erworben_am": naiv(2026, 1, 3), **stadt},
              {"id": 23, "name": "Mittelfurt", "eigentuemer": O1, "zustand": "aktiv",
               "erworben_am": naiv(2026, 1, 4), **stadt},
              {"id": 24, "name": "Leerau", "eigentuemer": O4, "zustand": "aktiv",
               "erworben_am": naiv(2026, 1, 5), **stadt})
    g = {"welt": "freistaedte", "von_x": 0, "von_z": 0, "bis_x": 0, "bis_z": 0}
    bank.lege("grundstuecke",
              # Ostheim: eines des Besitzers (angeboten), zwei von Anna, eines von Zeno.
              {**g, "id": 1, "stadt_id": 20, "eigentuemer": O1, "erworben_am": naiv(2026, 1, 1),
               "bis_x": 1, "bis_z": 1, "angebotspreis": 500},
              {**g, "id": 2, "stadt_id": 20, "eigentuemer": B1, "erworben_am": naiv(2026, 1, 5)},
              {**g, "id": 3, "stadt_id": 20, "eigentuemer": B1, "erworben_am": naiv(2026, 2, 1),
               "bis_z": 2, "angebotspreis": 0},
              {**g, "id": 4, "stadt_id": 20, "eigentuemer": B2, "erworben_am": naiv(2026, 1, 3)},
              # Achental: zwei Bürger, nichts frei.
              {**g, "id": 5, "stadt_id": 21, "eigentuemer": B3, "erworben_am": naiv(2026, 1, 6)},
              {**g, "id": 6, "stadt_id": 21, "eigentuemer": B4, "erworben_am": naiv(2026, 1, 6)},
              # Zollburg (gekündigt) hätte einen Bürger.
              {**g, "id": 7, "stadt_id": 22, "eigentuemer": B1, "erworben_am": naiv(2026, 1, 7)},
              # Mittelfurt: drei Bürger.
              {**g, "id": 8, "stadt_id": 23, "eigentuemer": B2, "erworben_am": naiv(2026, 1, 8)},
              {**g, "id": 9, "stadt_id": 23, "eigentuemer": B3, "erworben_am": naiv(2026, 1, 8)},
              {**g, "id": 10, "stadt_id": 23, "eigentuemer": B4, "erworben_am": naiv(2026, 1, 8),
               "angebotspreis": 70},
              # Leerau: nur das Grundstück des Besitzers - kein Bürger.
              {**g, "id": 11, "stadt_id": 24, "eigentuemer": O4, "erworben_am": naiv(2026, 1, 9)})
    return bank


def test_freistaedte_nach_buergern_gleichstand_nach_stadtnummer():
    a = baue(quelle=_staedte())
    seite = a.client.get("/ranglisten?liste=freistaedte").text
    erwartet = ["Mittelfurt", "Ostheim", "Achental", "Leerau"]
    _getrennt(erwartet, ["Ostheim", "Achental", "Mittelfurt", "Leerau"],   # Stadtnummer
              ["Achental", "Ostheim", "Mittelfurt", "Leerau"])             # Einfügefolge
    # Ostheim: Anna zählt einmal (zwei Grundstücke), der Besitzer gar nicht. Leerau: 0,
    # obwohl dort ein Grundstück vergeben ist - es gehört dem Besitzer.
    assert _zeilen(seite) == [["1", "Mittelfurt", "Olaf", "3"], ["2", "Ostheim", "Olaf", "2"],
                              ["3", "Achental", "Otto", "2"], ["4", "Leerau", "Ole", "0"]]
    assert 'href="/staedte/23"' in seite


def test_verzeichnis_nur_aktive_mit_buergern_freien_und_kleinstem_preis():
    a = baue(quelle=_staedte())
    seite = a.client.get("/staedte").text
    assert _zeilen(seite) == [
        ["Achental", "Otto", "02.01.2026", "–", "2", "0", "–"],
        ["Leerau", "Ole", "05.01.2026", "–", "0", "0", "–"],
        ["Mittelfurt", "Olaf", "04.01.2026", "–", "3", "1", "70 Mark"],
        ["Ostheim", "Olaf", "01.01.2026", "–", "2", "2", "verschenkt"],
    ]
    assert "Zollburg" not in seite


# --- 41c: das Bündnis im Verzeichnis und auf der Stadtseite ----------------------------------

def _kasse(nummer: int) -> str:
    return f"{nummer:08d}-0000-4000-8000-0000000000cc"


def _buendnisse() -> Probenbank:
    """Hanse: Nordmark, Zollhafen (führt), Amsel und die verfallene Zwinge; Liga: Ostrand
    allein; Einzel in keinem Bündnis. Die Kasse ist die Kennung, nicht die Stadtnummer."""
    bank = Probenbank()
    bank.lege("spielernamen", {"spieler": O1, "name": "Olaf"})
    stadt = {"art": "freistadt", "welt": "freistaedte", "eigentuemer": O1,
             "erworben_am": naiv(2026, 1, 1)}
    bank.lege("parzellen",
              {"id": 40, "name": "Nordmark", "zustand": "aktiv", "kasse": _kasse(40), **stadt},
              {"id": 45, "name": "Zollhafen", "zustand": "aktiv", "kasse": _kasse(45), **stadt},
              {"id": 41, "name": "Amsel", "zustand": "aktiv", "kasse": _kasse(41), **stadt},
              {"id": 42, "name": "Zwinge", "zustand": "verfallen", "kasse": _kasse(42), **stadt},
              {"id": 43, "name": "Ostrand", "zustand": "aktiv", "kasse": _kasse(43), **stadt},
              {"id": 44, "name": "Einzel", "zustand": "aktiv", "kasse": _kasse(44), **stadt})
    hanse, liga = _kasse(9001), _kasse(9002)
    bank.lege("buendnis_mitglied",
              {"stadt": _kasse(43), "buendnis": liga, "name": "Liga", "fuehrt": True},
              {"stadt": _kasse(40), "buendnis": hanse, "name": "Hanse", "fuehrt": False},
              {"stadt": _kasse(45), "buendnis": hanse, "name": "Hanse", "fuehrt": True},
              {"stadt": _kasse(41), "buendnis": hanse, "name": "Hanse", "fuehrt": False},
              {"stadt": _kasse(42), "buendnis": hanse, "name": "Hanse", "fuehrt": False})
    return bank


def test_verzeichnis_nennt_das_buendnis_jeder_stadt():
    a = baue(quelle=_buendnisse())
    seite = a.client.get("/staedte").text
    assert [[z[0], z[3]] for z in _zeilen(seite)] == [
        ["Amsel", "Hanse"], ["Einzel", "–"], ["Nordmark", "Hanse"], ["Ostrand", "Liga"],
        ["Zollhafen", "Hanse"]]
    assert "Zwinge" not in seite


def test_stadtseite_zeigt_buendnis_fuehrung_und_aktive_mitglieder():
    bank = _buendnisse()
    a = baue(quelle=bank)
    seite = a.client.get("/staedte/40").text
    teil = seite.split("<h2>Bündnis Hanse</h2>")[1].split("</section>")[0]
    assert "Geführt von Zollhafen." in teil
    eintraege = [" ".join(htmllib.unescape(re.sub(r"<[^>]+>", "", z)).split())
                 for z in re.findall(r"<li>(.*?)</li>", teil, re.S)]
    # Die führende zuerst, dann nach Namen - nach Namen allein, nach Nummer und nach der
    # Einfügefolge stünde eine andere vorn. Die verfallene Zwinge fehlt, die Liga auch.
    assert eintraege == ["Zollhafen (Führung)", "Amsel", "Nordmark"]
    assert 'href="/staedte/45"' in teil and 'href="/staedte/41"' in teil
    assert 'href="/staedte/40"' not in teil
    assert "Zwinge" not in seite and "Liga" not in seite
    [aufruf] = bank.gefragt(S.SQL_STADT_BUENDNIS)
    assert aufruf[2]["stadt"] == 40


def test_stadtseite_ohne_buendnis_hat_keinen_abschnitt():
    a = baue(quelle=_buendnisse())
    seite = a.client.get("/staedte/44").text
    assert "<h1>Einzel</h1>" in seite and "Bündnis" not in seite
    # Ostrand führt allein: Abschnitt mit sich selbst, ohne Link auf sich.
    seite = a.client.get("/staedte/43").text
    assert "<h2>Bündnis Liga</h2>" in seite and 'href="/staedte/43"' not in seite


def test_42j_buendnis_unlesbar_laesst_verzeichnis_und_stadtseite_stehen():
    # Fehlt ein Leserecht auf buendnis_mitglied (Einrichtung noch nicht nachgezogen), faellt
    # nur der Buendnisteil aus - nicht das ganze Verzeichnis und nicht die Stadtseite.
    from spielerseite.datenbank import SATZ_NICHT_ERREICHBAR, DatenFehler
    bank = _buendnisse()
    bank.fehler[S.SQL_STAEDTE_BUENDNIS] = DatenFehler(SATZ_NICHT_ERREICHBAR, "Probe")
    bank.fehler[S.SQL_STADT_BUENDNIS] = DatenFehler(SATZ_NICHT_ERREICHBAR, "Probe")
    a = baue(quelle=bank)
    antwort = a.client.get("/staedte")
    assert antwort.status_code == 200
    assert [[z[0], z[3]] for z in _zeilen(antwort.text)] == [
        ["Amsel", "?"], ["Einzel", "?"], ["Nordmark", "?"], ["Ostrand", "?"],
        ["Zollhafen", "?"]]
    antwort = a.client.get("/staedte/40")
    assert antwort.status_code == 200 and "<h1>Nordmark</h1>" in antwort.text
    assert "Das Bündnis dieser Stadt ist gerade nicht lesbar" in antwort.text
    assert "Hanse" not in antwort.text
    # Ohne Fehler kein Hinweis - auch nicht bei einer Stadt ohne Bündnis.
    del bank.fehler[S.SQL_STADT_BUENDNIS]
    assert "nicht lesbar" not in a.client.get("/staedte/44").text


def test_stadtseite_buerger_angebote_und_regeln():
    bank = _staedte()
    a = baue(quelle=bank)
    seite = a.client.get("/staedte/20").text
    assert "<h1>Ostheim</h1>" in seite and "Besitzer Olaf" in seite
    teile = seite.split("<h2>")
    buerger = next(t for t in teile if t.startswith("Stadtbürger"))
    angebote = next(t for t in teile if t.startswith("Freie Grundstücke"))
    # Nach dem ältesten Grundstück: Zeno (03.01.) vor Anna (05.01.) - nach Namen und nach
    # Kennung stünde Anna vorn.
    assert _zeilen(buerger) == [["Zeno", "1"], ["Anna", "2"]]
    assert sorted(["Zeno", "Anna"])[0] == "Anna" and B1 < B2
    # Nach Preis: das verschenkte zuerst. Größe in Zellen: 1x3 und 2x2.
    assert _zeilen(angebote) == [["3", "3 Zellen", "verschenkt", "Anna"],
                                 ["1", "4 Zellen", "500 Mark", "der Stadt"]]
    assert "&lt;b&gt;Kein Lava&lt;/b&gt; &amp; kein PvP" in seite
    assert "<b>Kein Lava" not in seite


def test_stadt_ohne_regeln_sagt_es():
    a = baue(quelle=_staedte())
    assert "noch keine Regeln aufgestellt" in a.client.get("/staedte/21").text


@pytest.mark.parametrize("pfad, fragt", [("/staedte/22", True), ("/staedte/999", True),
                                         ("/staedte/abc", False), ("/staedte/1e3", False),
                                         ("/staedte/" + "9" * 19, False)])
def test_unbekannte_oder_aufgegebene_stadt_ist_404_mit_satz(pfad, fragt):
    bank = _staedte()
    a = baue(quelle=bank)
    antwort = a.client.get(pfad)
    assert antwort.status_code == 404
    assert "Diese Freistadt gibt es nicht – oder nicht mehr." in antwort.text
    assert bool(bank.gefragt(S.SQL_STADT)) is fragt
    assert not bank.gefragt(S.SQL_STADT_BUERGER)


# --- Bannliste --------------------------------------------------------------------------------

def _banne() -> Probenbank:
    bank = _bank(K1="Uwe", K2="Bea", K3="Alt", K4="Frei", K5="Stumm", K6="Grenze", K7="Knapp",
                 K8="Zweit")
    jetzt = naiv(2026, 3, 10, 14, 30)                 # = START der Proben, volle Minute
    b = {"art": "BANN", "aufgehoben_am": None}
    bank.lege("strafen",
              {**b, "nummer": 1, "betroffener": K[1], "grund": "<b>Griefing</b>",
               "verhaengt_am": naiv(2026, 3, 1, 9), "laeuft_ab_am": None},
              {**b, "nummer": 2, "betroffener": K[2], "grund": "Beleidigung",
               "verhaengt_am": naiv(2026, 3, 5, 9), "laeuft_ab_am": naiv(2026, 3, 20)},
              {**b, "nummer": 3, "betroffener": K[3], "grund": "abgelaufen",
               "verhaengt_am": naiv(2026, 2, 1), "laeuft_ab_am": naiv(2026, 3, 1)},
              {**b, "nummer": 4, "betroffener": K[4], "grund": "aufgehoben",
               "verhaengt_am": naiv(2026, 3, 8), "laeuft_ab_am": None,
               "aufgehoben_am": naiv(2026, 3, 9)},
              {"art": "STUMM", "nummer": 5, "betroffener": K[5], "grund": "stumm",
               "verhaengt_am": naiv(2026, 3, 9), "laeuft_ab_am": None},
              {**b, "nummer": 6, "betroffener": K[6], "grund": "genau jetzt aus",
               "verhaengt_am": naiv(2026, 3, 2), "laeuft_ab_am": jetzt},
              {**b, "nummer": 7, "betroffener": K[7], "grund": "eine Millisekunde",
               "verhaengt_am": naiv(2026, 3, 3), "laeuft_ab_am": jetzt + timedelta(milliseconds=1)},
              {**b, "nummer": 8, "betroffener": K[8], "grund": "gleich alt wie Nr. 2",
               "verhaengt_am": naiv(2026, 3, 5, 9), "laeuft_ab_am": None})
    return bank


def test_bannliste_zeigt_genau_die_geltenden_banne():
    a = baue(quelle=_banne())
    seite = a.client.get("/bannliste").text
    # Unbefristet, befristet und die Millisekunde nach der Grenze gelten; abgelaufen,
    # aufgehoben, genau jetzt abgelaufen und eine Stummschaltung nicht. Neueste zuerst,
    # bei gleicher Zeit die höhere Nummer (8 vor 2) - die Einfügefolge hätte 2 vor 8.
    assert _zeilen(seite) == [
        ["Zweit", "gleich alt wie Nr. 2", "05.03.2026, 10:00 Uhr", "unbefristet"],
        ["Bea", "Beleidigung", "05.03.2026, 10:00 Uhr", "20.03.2026, 01:00 Uhr"],
        ["Knapp", "eine Millisekunde", "03.03.2026, 01:00 Uhr", "10.03.2026, 15:30 Uhr"],
        ["Uwe", "<b>Griefing</b>", "01.03.2026, 10:00 Uhr", "unbefristet"],
    ]
    assert "&lt;b&gt;Griefing&lt;/b&gt;" in seite and "<b>Griefing" not in seite


def test_bannliste_fragt_mit_naivem_utc_der_stichzeit():
    bank = _banne()
    a = baue(quelle=bank, uhr=Uhr(datetime(2026, 3, 10, 14, 30, 45, tzinfo=timezone.utc)),
             zwischenspeicher_sekunden=60)
    seite = a.client.get("/bannliste").text
    [aufruf] = bank.gefragt(A.SQL_BANNLISTE)
    assert aufruf[2]["jetzt"] == datetime(2026, 3, 10, 14, 30)   # abgerundet, ohne Zone
    assert "genau jetzt aus" not in seite


def test_bannliste_gekuerzt_mit_derselben_grenze():
    bank = _banne()
    a = baue(quelle=bank, listen_hoechstens=2)
    seite = a.client.get("/bannliste").text
    assert _spalte(seite, 0) == ["Zweit", "Bea"]
    assert "Gezeigt sind die neuesten 2 Banne." in seite
    [aufruf] = bank.gefragt(A.SQL_BANNLISTE)
    assert aufruf[2]["grenze"] == aufruf[3] == 3


# --- Teamliste ---------------------------------------------------------------------------------

def test_teamliste_je_spieler_seine_rollen_nach_namen():
    bank = _bank(K1="bea", K2="Berta", K3="Anton")
    bank.lege("team", {"spieler": K[2], "rolle": "moderator"}, {"spieler": K[1], "rolle": "verwalter"},
              {"spieler": K[2], "rolle": "helfer"}, {"spieler": K[3], "rolle": "<i>helfer</i>"},
              {"spieler": NIEMAND, "rolle": "helfer"})
    a = baue(quelle=bank)
    seite = a.client.get("/team").text
    # Ohne Namen die ersten acht Zeichen; Groß und Klein zählen nicht: "bea" vor "Berta",
    # obwohl ein schlichter Textvergleich "Berta" vorn hätte - und nach Kennung stünde
    # bea (K1) ganz oben.
    assert _zeilen(seite) == [["Anton", "<i>helfer</i>"], ["bea", "Verwalter"],
                              ["Berta", "Helfer, Moderator"], ["eeeeeeee", "Helfer"]]
    assert sorted(["bea", "Berta"]) == ["Berta", "bea"]
    assert "&lt;i&gt;helfer&lt;/i&gt;" in seite and "<i>helfer" not in seite


def test_teamliste_gekuerzt_laesst_den_unvollstaendigen_weg():
    bank = _bank(K1="Anna", K2="Bert")
    bank.lege("team", {"spieler": K[1], "rolle": "helfer"}, {"spieler": K[1], "rolle": "moderator"},
              {"spieler": K[2], "rolle": "helfer"}, {"spieler": K[2], "rolle": "verwalter"})
    a = baue(quelle=bank, listen_hoechstens=3)
    seite = a.client.get("/team").text
    assert _zeilen(seite) == [["Anna", "Helfer, Moderator"]]
    assert "Gezeigt sind die ersten 1 Teammitglieder." in seite


# --- Namen und Maskierung über alle Listen -----------------------------------------------------

def test_name_mit_spitzen_klammern_und_rueckfall_auf_die_kennung():
    bank = _bank(K1="<script>alert(1)</script>")
    bank.lege("kassen", {"spieler": K[1], "mark": 5}, {"spieler": NIEMAND, "mark": 3})
    a = baue(quelle=bank)
    seite = a.client.get("/ranglisten?liste=vermoegen").text
    assert "&lt;script&gt;alert(1)&lt;/script&gt;" in seite and "<script>" not in seite
    assert _spalte(seite, 1) == ["<script>alert(1)</script>", "eeeeeeee"]


def test_stadtname_mit_spitzen_klammern():
    bank = Probenbank()
    bank.lege("parzellen", {"id": 1, "art": "freistadt", "zustand": "aktiv", "eigentuemer": K[1],
                            "name": "<i>Burg</i>", "erworben_am": naiv(2026, 1, 1)})
    a = baue(quelle=bank)
    for pfad in ("/staedte", "/staedte/1", "/ranglisten?liste=freistaedte"):
        seite = a.client.get(pfad).text
        assert "&lt;i&gt;Burg&lt;/i&gt;" in seite and "<i>Burg" not in seite, pfad


# --- Auswahl, Grenzen, Fehler ---------------------------------------------------------------------

@pytest.mark.parametrize("liste, sql", [("spielzeit", R.SQL_RANG_SPIELZEIT),
                                        ("vermoegen", R.SQL_RANG_VERMOEGEN),
                                        ("wolkenwerder", R.SQL_RANG_WOLKEN),
                                        ("freistaedte", R.SQL_RANG_STAEDTE)])
def test_jede_rangliste_traegt_dieselbe_grenze_im_limit_und_in_der_lesefunktion(liste, sql):
    a = baue(ranglisten_plaetze=7)
    assert a.client.get("/ranglisten?liste=" + liste).status_code == 200
    [aufruf] = a.quelle.gefragt(sql)
    assert "LIMIT :grenze" in sql
    assert aufruf[2]["grenze"] == aufruf[3] == 7


@pytest.mark.parametrize("pfad, sql", [("/staedte", S.SQL_STAEDTE), ("/team", A.SQL_TEAM),
                                       ("/bannliste", A.SQL_BANNLISTE)])
def test_listen_tragen_dieselbe_grenze(pfad, sql):
    a = baue(listen_hoechstens=9)
    a.client.get(pfad)
    [aufruf] = a.quelle.gefragt(sql)
    assert aufruf[2]["grenze"] == aufruf[3] == 10


@pytest.mark.parametrize("anfrage", ["?liste=gold", "?liste=goldmark", "?liste=spielzeit&zeitraum=jahr",
                                     "?liste=SPIELZEIT"])
def test_unbekannte_auswahl_ist_404_ohne_abfrage(anfrage):
    a = baue()
    antwort = a.client.get("/ranglisten" + anfrage)
    assert antwort.status_code == 404
    assert "Diese Rangliste gibt es nicht" in antwort.text
    assert a.quelle.aufrufe == []


def test_vorgabe_ist_spielzeit_der_letzten_sieben_tage():
    a = baue()
    seite = a.client.get("/ranglisten").text
    [aufruf] = a.quelle.gefragt(R.SQL_RANG_SPIELZEIT)
    assert aufruf[2]["bis"] - aufruf[2]["von"] == timedelta(days=6)
    assert "Aktive Spielzeit – 7 Tage" in seite


@pytest.mark.parametrize("pfad, sql", [
    ("/ranglisten?liste=vermoegen", R.SQL_RANG_VERMOEGEN), ("/staedte", S.SQL_STAEDTE),
    ("/staedte/1", S.SQL_STADT), ("/bannliste", A.SQL_BANNLISTE), ("/team", A.SQL_TEAM)])
def test_ohne_datenbank_ein_satz_statt_eines_fehlers(pfad, sql):
    a = baue()
    a.quelle.spiel[sql] = DatenFehler(SATZ_NICHT_ERREICHBAR, "Probe")
    antwort = a.client.get(pfad)
    assert antwort.status_code == 200
    assert hinweise(antwort.text) == [SATZ_NICHT_ERREICHBAR]


def test_namen_kommen_aus_spielernamen_in_einer_abfrage():
    bank = _bank(K1="Clara", K2="Berta")
    bank.lege("kassen", {"spieler": K[1], "mark": 5}, {"spieler": K[2], "mark": 3})
    a = baue(quelle=bank)
    a.client.get("/ranglisten?liste=vermoegen")
    namensfragen = [z for z in bank.gefragt() if z[1].startswith(N.SQL_NAMEN.split("(")[0])]
    assert len(namensfragen) == 1 and set(namensfragen[0][2].values()) == {K[1], K[2]}


# --- Profil: was nur echtes SQL zeigt -------------------------------------------------------

class _Mischquelle(Attrappe):
    """Spielschema aus der Probenbank, Sitzung und Verknüpfung aus der Attrappe.

    Was die Attrappe ausdrücklich beantwortet (``spiel``: der Verknüpfcode), kommt von ihr;
    jeder andere Lesesatz läuft WIRKLICH gegen die Probenbank.
    """

    def __init__(self, bank: Probenbank) -> None:
        super().__init__()
        self.bank = bank

    def frage(self, sql, werte=None, *, grenze):
        if sql in self.spiel:
            return super().frage(sql, werte, grenze=grenze)
        self.aufrufe.append(("frage", sql, dict(werte or {}), grenze))
        return self.bank.frage(sql, werte, grenze=grenze)


def _profil(bank: Probenbank) -> str:
    a = baue(quelle=_Mischquelle(bank))
    verknuepfe(a, SPIELER_A)
    antwort = a.client.get("/profil")
    assert antwort.status_code == 200
    return antwort.text


def _kopfzeile(seite: str) -> str:
    treffer = re.search(r'<section class="profilkopf">.*?<p class="leise">(.*?)·', seite, re.S)
    assert treffer
    return " ".join(treffer.group(1).split())


def _tafel(seite: str, titel: str) -> str:
    treffer = re.search(r"<h2>" + re.escape(titel) + r"</h2>(.*?)</article>", seite, re.S)
    assert treffer, titel
    return " ".join(htmllib.unescape(re.sub(r"<[^>]+>", "", treffer.group(1))).split())


@pytest.mark.parametrize("spieltage, angenommen, erwartet", [
    # Die erste Annahme (03.01., alte Fassung) hat MariaAnmeldungen beim Annehmen der neuen
    # Fassung überschrieben - in der Tabelle steht nur noch die zweite vom 05.03. Die Tage
    # liegen absichtlich nicht in Einfügefolge: Der erste eingefügte ist nicht der früheste.
    ([date(2026, 2, 10), date(2026, 1, 3)], naiv(2026, 3, 5, 9), "Dabei seit 03.01.2026"),
    # Noch kein Spieltag geschrieben (die Spielzeitwache schreibt im Takt): die Annahme.
    ([], naiv(2026, 2, 1, 12), "Dabei seit 01.02.2026"),
    # 23:30 UTC am 04.01. ist in Berlin 00:30 am 05.01. - verglichen wird als Ortsdatum.
    # Nach dem UTC-Datum stünde hier der 04.01.
    ([date(2026, 1, 5)], naiv(2026, 1, 4, 23, 30), "Dabei seit 05.01.2026"),
    ([], None, "Noch kein Spieltag erfasst"),
], ids=["erster-spieltag-vor-neuer-annahme", "nur-annahme", "annahme-nach-mitternacht",
        "nichts"])
def test_profil_dabei_seit_ist_der_frueheste_belegte_tag(spieltage, angenommen, erwartet):
    bank = _bank(K1="Fremd")
    bank.lege("spielernamen", {"spieler": SPIELER_A, "name": "Thormak"})
    for tag in spieltage:
        _spielzeit(bank, SPIELER_A, tag, 60)
    _spielzeit(bank, K[1], date(2025, 6, 1), 60)          # ein anderer, früher - zählt nicht
    if angenommen is not None:
        bank.lege("anmeldungen", {"spieler": SPIELER_A, "angenommen_am": angenommen})
    bank.lege("anmeldungen", {"spieler": K[1], "angenommen_am": naiv(2025, 5, 1)})
    assert _kopfzeile(_profil(bank)) == erwartet


def test_profil_tagesbonus_ist_die_serie_bis_zum_letzten_tag():
    bank = Probenbank()
    bank.lege("tagesbonus", {"spieler": SPIELER_A, "serie": 30, "laengste_serie": 41,
                             "letzter_tag": date(2026, 2, 24)})
    seite = _profil(bank)
    # Zwei Wochen vor START: Im Spiel ist die Serie längst gerissen. Die Seite rechnet das
    # nicht nach (Plan 12b.6) - sie nennt die Serie als Tatsache bis zu ihrem Tag.
    assert _tafel(seite, "Tagesbonus") == (
        "30 Tage Serie bis zum 24.02.2026, die längste 41 Tage. "
        "Ob sie heute weiterläuft, zeigt /mark im Spiel.")
    assert "in Folge" not in seite


@pytest.mark.parametrize("zeile", [None, {"serie": 0, "laengste_serie": 0, "letzter_tag": None}],
                         ids=["keine-zeile", "zeile-ohne-tag"])
def test_profil_ohne_bonustag_ist_noch_keiner(zeile):
    bank = Probenbank()
    if zeile is not None:
        bank.lege("tagesbonus", {"spieler": SPIELER_A, **zeile})
    assert _tafel(_profil(bank), "Tagesbonus") == "noch keiner"


def test_profil_zeigt_die_verfallene_eigene_stadt_mit_vermerk_und_ihr_grundstueck():
    bank = Probenbank()
    stadt = {"art": "freistadt", "welt": "freistaedte", "eigentuemer": SPIELER_A}
    bank.lege("parzellen",
              {"id": 31, "name": "Leerau", "zustand": "verfallen",
               "erworben_am": naiv(2026, 1, 5), **stadt},
              {"id": 32, "name": "Hochdorf", "zustand": "aktiv",
               "erworben_am": naiv(2026, 2, 1), **stadt},
              {"id": 33, "name": "Fremdheim", "zustand": "verfallen", "art": "freistadt",
               "welt": "freistaedte", "eigentuemer": K[1], "erworben_am": naiv(2026, 1, 1)})
    # Sein eigenes Grundstück in der verfallenen Stadt - kein Bürger, darum verfiel sie.
    bank.lege("grundstuecke", {"id": 1, "stadt_id": 31, "eigentuemer": SPIELER_A,
                               "welt": "freistaedte", "von_x": 0, "von_z": 0, "bis_x": 0,
                               "bis_z": 0, "erworben_am": naiv(2026, 1, 5)})
    seite = _profil(bank)
    liste = seite.split("<h3>Deine Freistädte</h3>")[1].split("</ul>")[0]
    eintraege = [" ".join(htmllib.unescape(re.sub(r"<[^>]+>", "", z)).split())
                 for z in re.findall(r"<li>(.*?)</li>", liste, re.S)]
    # Beide Städte unterscheiden sich nur im Zustand; den Vermerk trägt nur die verfallene.
    assert eintraege == [
        "Hochdorf gegründet 01.02.2026",
        "Leerau gegründet 05.01.2026 · verfallen – sie wacht wieder auf, sobald du sie betrittst",
    ]
    grundstuecke = seite.split("<h3>Deine Grundstücke</h3>")[1].split("</table>")[0]
    assert _zeilen(grundstuecke) == [["Leerau", "1 Zelle", "05.01.2026"]]
    assert "Fremdheim" not in seite
    # Die öffentliche Seite bleibt bei AKTIVE_STADT (Kopf von staedte.py).
    a = baue(quelle=bank)
    assert "Leerau" not in a.client.get("/staedte").text
    assert a.client.get("/staedte/31").status_code == 404


# --- Bestzeiten der Rennen ---------------------------------------------------------------

def _zeit(bank: Probenbank, strecke: str, kennung: str, ms: int, am: datetime | None = None):
    bank.lege("rennen_bestzeit", {"strecke": strecke, "spieler": kennung, "zeit_ms": ms,
                                  "gefahren_am": am or naiv(2026, 3, 1)})


def test_bestzeiten_strecken_aus_den_daten_und_nach_zeit_nicht_nach_name():
    bank = _bank(K1="Clara", K2="Berta", K3="Anton")
    _zeit(bank, "koppel", K[1], 61500)
    _zeit(bank, "koppel", K[2], 59000)
    _zeit(bank, "koppel", K[3], 75000)
    _zeit(bank, "turm", K[3], 20000)
    a = baue(quelle=bank)
    seite = a.client.get("/ranglisten?liste=bestzeiten&strecke=koppel").text
    assert _zeilen(seite) == [["1", "Berta", "59,000 s"], ["2", "Clara", "1:01,500 Min."],
                              ["3", "Anton", "1:15,000 Min."]]
    assert "strecke=turm" in seite and "strecke=koppel" in seite
    # ohne Angabe: die erste Strecke der Daten
    assert _spalte(a.client.get("/ranglisten?liste=bestzeiten").text, 1) == ["Berta", "Clara", "Anton"]
    assert _spalte(a.client.get("/ranglisten?liste=bestzeiten&strecke=turm").text, 1) == ["Anton"]


def test_bestzeiten_gleichstand_wer_zuerst_fuhr_dann_kennung():
    bank = _bank(K1="Clara", K2="Berta", K3="Anton")
    _zeit(bank, "turm", K[3], 5000, naiv(2026, 3, 2))
    _zeit(bank, "turm", K[1], 5000, naiv(2026, 3, 3))
    _zeit(bank, "turm", K[2], 5000, naiv(2026, 3, 2))
    a = baue(quelle=bank)
    assert _spalte(a.client.get("/ranglisten?liste=bestzeiten&strecke=turm").text, 1) == \
        ["Berta", "Anton", "Clara"]


def test_bestzeiten_woche_ist_der_montag_in_ortszeit():
    bank = _bank(K1="Clara", K2="Berta")
    _zeit(bank, "turm", K[2], 1000)   # die Strecke steht in den Allzeit-Daten
    for woche, kennung, ms in [(date(2026, 3, 9), K[1], 9000), (date(2026, 3, 2), K[2], 1000),
                               (date(2026, 3, 9), K[2], 8000)]:
        bank.lege("rennen_wochenzeit", {"woche": woche, "strecke": "turm", "spieler": kennung,
                                        "zeit_ms": ms, "gefahren_am": naiv(2026, 3, 9)})
    # Sonntag 15.03. 23:30 UTC ist in Berlin schon Montag der 16. - eine neue Woche
    a = baue(quelle=bank, uhr=Uhr(datetime(2026, 3, 10, 14, 30, tzinfo=timezone.utc)))
    url = "/ranglisten?liste=bestzeiten&strecke=turm&zeitraum=woche"
    assert _zeilen(a.client.get(url).text) == [["1", "Berta", "8,000 s"], ["2", "Clara", "9,000 s"]]
    neu = baue(quelle=bank, uhr=Uhr(datetime(2026, 3, 15, 23, 30, tzinfo=timezone.utc)))
    assert _zeilen(neu.client.get(url).text) == []
    aufruf = neu.quelle.gefragt(R.SQL_RENNEN_WOCHE)[-1]
    assert aufruf[2]["woche"] == date(2026, 3, 16)


@pytest.mark.parametrize("anfrage", ["&strecke=gibtsnicht", "&strecke=turm&zeitraum=jahr"])
def test_bestzeiten_unbekannte_auswahl_ist_404_ohne_abfrage_der_zeiten(anfrage):
    bank = _bank(K1="Clara")
    _zeit(bank, "turm", K[1], 5000)
    a = baue(quelle=bank)
    assert a.client.get("/ranglisten?liste=bestzeiten" + anfrage).status_code == 404
    assert not a.quelle.gefragt(R.SQL_RENNEN_ALLZEIT) and not a.quelle.gefragt(R.SQL_RENNEN_WOCHE)


def test_bestzeiten_ohne_rennen_und_grenze():
    a = baue()
    antwort = a.client.get("/ranglisten?liste=bestzeiten")
    assert antwort.status_code == 200 and "Noch ist keine Rennzeit" in antwort.text
    bank = _bank()
    for i in range(1, 6):
        _zeit(bank, "turm", K[i], 1000 * i)
    a = baue(quelle=bank, bestzeiten_plaetze=3)
    assert len(_zeilen(a.client.get("/ranglisten?liste=bestzeiten&strecke=turm").text)) == 3
    [aufruf] = a.quelle.gefragt(R.SQL_RENNEN_ALLZEIT)
    assert aufruf[2]["grenze"] == aufruf[3] == 3


def test_bestzeiten_titel_aus_der_karte_mit_rueckfall(tmp_path, monkeypatch):
    bank = _bank(K1="Anton")
    _zeit(bank, "turm", K[1], 20000)
    _zeit(bank, "unbekannt", K[1], 21000)
    a = baue(quelle=bank)
    seite = a.client.get("/ranglisten?liste=bestzeiten&strecke=turm").text
    assert "Gauklerturm" in seite and ">unbekannt<" in seite
    assert "strecke=turm" in seite  # der Schluessel bleibt die Adresse
    karte = tmp_path / "karte.json"
    karte.write_text('{"umland": {"orte": [{"id": "rennen_turm", "name": " Test-Titel "}, '
                     '{"id": "rennen_x", "name": ""}, {"id": "andere", "name": "Nein"}]}}',
                     encoding="utf-8")
    assert R.streckentitel(karte) == {"turm": "Test-Titel"}
    assert R.streckentitel(tmp_path / "fehlt.json") == {}
    karte.write_text("kaputt", encoding="utf-8")
    assert R.streckentitel(karte) == {}
    monkeypatch.setattr(R, "KARTE_PFAD", tmp_path / "fehlt.json")
    seite = baue(quelle=bank).client.get("/ranglisten?liste=bestzeiten&strecke=turm").text
    assert "Gauklerturm" not in seite and ">turm<" in seite
