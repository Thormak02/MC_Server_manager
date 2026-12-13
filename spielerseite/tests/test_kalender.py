"""Termine, Chronik und Wirtschaftsbericht - und die ausgeblendeten Namen auf jeder Seite.

Wie in ``test_oeffentlich`` gegen die ``Probenbank``: Was verborgen, abgesagt oder vorbei ist,
entscheidet das SQL. START ist der 10.03.2026, 15:30 Uhr in Berlin.
"""
from __future__ import annotations

import html as htmllib
import re
from datetime import date, timedelta

import pytest
from pydantic import ValidationError

from spielerseite import chronik as C
from spielerseite import termine as T
from spielerseite import wirtschaft as W
from spielerseite.anzeige import grob
from spielerseite.datenbank import SATZ_NICHT_ERREICHBAR, DatenFehler
from spielerseite.einstellungen import WURZEL, Einstellungen
from spielerseite.tests.hilfen import START, baue, hinweise
from spielerseite.tests.probenbank import Probenbank
from spielerseite.tests.test_oeffentlich import K, _bank, _zeilen, naiv

JETZT = START.replace(tzinfo=None)
KERN = WURZEL / "freimarken" / "core" / "src" / "main" / "java" / "de" / "freimarken" / "kern"


def _text(html: str) -> str:
    return " ".join(htmllib.unescape(re.sub(r"<[^>]+>", " ", html)).split())


def _teil(seite: str, titel: str) -> str:
    """Der Abschnitt ab dieser Überschrift, bis zur nächsten."""
    treffer = re.search(r"<h2>" + re.escape(titel) + r"</h2>(.*?)(?:<h2>|</main>)", seite, re.S)
    assert treffer, titel
    return treffer.group(1)


def _termin(nummer: int, beginn, ende, **anders) -> dict:
    return {"nummer": nummer, "titel": "T" + str(nummer), "beschreibung": "", "beginn": beginn,
            "ende": ende, "verborgen": 0, **anders}


# --- Termine -------------------------------------------------------------------------------

def _kalender() -> Probenbank:
    bank = _bank(K1="Clara", K2="Berta", K3="Anton")
    bank.lege(
        "termine",
        _termin(5, naiv(2026, 3, 13, 18), naiv(2026, 3, 13, 20), titel="<b>Wettbauen</b>",
                beschreibung="Treffpunkt <i>Altfurt</i>"),
        _termin(2, naiv(2026, 3, 12, 18), naiv(2026, 3, 13, 1), titel="Abgesagtes Fest",
                abgesagt_am=naiv(2026, 3, 9)),
        _termin(4, naiv(2026, 3, 11, 17), naiv(2026, 3, 11, 18), titel="Angelwettbewerb",
                schluessel="angelwettbewerb"),
        _termin(9, naiv(2026, 3, 10, 14), naiv(2026, 3, 10, 16), titel="Laufendes"),
        _termin(6, naiv(2026, 3, 12, 17), naiv(2026, 3, 12, 18), titel="Verborgenes",
                verborgen=1),
        # Vorbei - 8 endet genau jetzt.
        _termin(8, naiv(2026, 3, 8, 18), JETZT, titel="Eben vorbei"),
        _termin(7, naiv(2026, 3, 1, 18), naiv(2026, 3, 1, 20), titel="<u>Lange</u> vorbei"),
        _termin(3, naiv(2026, 3, 9, 18), naiv(2026, 3, 9, 20), titel="Ohne Gewinner"),
        _termin(1, naiv(2026, 3, 5, 18), naiv(2026, 3, 5, 20), titel="Fiel aus",
                abgesagt_am=naiv(2026, 3, 4)),
        _termin(10, naiv(2026, 3, 6, 18), naiv(2026, 3, 6, 20), titel="Entferntes", verborgen=1),
        _termin(11, naiv(2026, 3, 7, 18), naiv(2026, 3, 7, 20), titel="Alter Wettbewerb",
                schluessel="alt"))
    for termin, zahl in ((5, 3), (2, 4), (4, 5)):
        bank.lege("termin_anmeldungen", *[{"termin": termin}] * zahl)
    bank.lege("termin_preise",
              {"termin": 8, "spieler": K[1], "mark": 500}, {"termin": 8, "spieler": K[2], "mark": 900},
              {"termin": 8, "spieler": K[1], "mark": 1500}, {"termin": 7, "spieler": K[3], "mark": 70},
              {"termin": 9, "spieler": K[3], "mark": 4711}, {"termin": 10, "spieler": K[3], "mark": 4712})
    return bank


def test_kommende_termine():
    seite = baue(quelle=_kalender()).client.get("/termine").text
    karten = [_text(k) for k in re.findall(r"<li>\s*(<h2>.*?)</li>", seite, re.S)]
    assert karten == [
        "Laufendes läuft gerade 10.03.2026, 15:00 Uhr bis 17:00 Uhr "
        "Noch niemand angemeldet · Mitmachen: /termine dabei 9",
        # Ohne Anmeldezahl: Zum Wettbewerb meldet man sich anders an.
        "Angelwettbewerb 11.03.2026, 18:00 Uhr bis 19:00 Uhr "
        "Anmelden ab Beginn: /wettbewerb anmelden",
        # Endet am nächsten Tag: mit Datum.
        "Abgesagtes Fest abgesagt 12.03.2026, 19:00 Uhr bis 13.03.2026, 02:00 Uhr",
        "<b>Wettbauen</b> 13.03.2026, 19:00 Uhr bis 21:00 Uhr Treffpunkt <i>Altfurt</i> "
        "3 angemeldet · Mitmachen: /termine dabei 5",
    ]
    assert "&lt;b&gt;Wettbauen" in seite and "<b>Wettbauen" not in seite
    assert "&lt;i&gt;Altfurt" in seite and "<i>Altfurt" not in seite


def test_zum_laufenden_wettbewerb_meldet_man_sich_gleich_an():
    bank = Probenbank()
    bank.lege("termine", _termin(1, JETZT, JETZT + timedelta(hours=1), schluessel="angelwettbewerb"))
    seite = baue(quelle=bank).client.get("/termine").text
    assert "Mitmachen: <code>/wettbewerb anmelden</code>" in seite and "ab Beginn" not in seite


def test_zum_bootsrennen_meldet_man_sich_vor_dem_start_an():
    # Die zweite Zeile, die das Plugin selbst fuehrt: angemeldet wird VOR dem Start, und mit
    # /rennen - nicht mit /wettbewerb.
    bank = Probenbank()
    bank.lege("termine", _termin(1, JETZT + timedelta(hours=1), JETZT + timedelta(hours=2),
                                 titel="Bootsrennen im Hafen", schluessel="bootsrennen"),
              _termin(2, JETZT - timedelta(minutes=5), JETZT + timedelta(minutes=10),
                      titel="Laufendes Rennen", schluessel="bootsrennen"))
    seite = baue(quelle=bank).client.get("/termine").text
    assert "Anmelden bis zum Start: <code>/rennen anmelden</code>" in seite
    assert "Das Rennen läuft gerade." in seite
    assert "/wettbewerb anmelden" not in seite


def _vergangene(seite: str) -> list[str]:
    return [_text(z) for z in re.findall(r"<li>.*?</li>", _teil(seite, "Vergangene Termine"), re.S)]


def test_vergangene_termine_mit_gewinnern():
    seite = baue(quelle=_kalender()).client.get("/termine").text
    # Nach dem Beginn, das Neueste zuerst; die Nummern und die Einfügefolge liegen anders.
    # Abgesagte, verborgene und vom Plugin geführte fehlen.
    assert _vergangene(seite) == [
        "09.03.2026 Ohne Gewinner",
        "08.03.2026 Eben vorbei Gewonnen: Clara (2.000 Mark), Berta (900 Mark)",
        "01.03.2026 <u>Lange</u> vorbei Gewonnen: Anton (70 Mark)",
    ]
    # Der Preis des laufenden und der des entfernten Termins stehen nirgends.
    assert "4.711" not in seite and "4.712" not in seite


def test_preise_eines_laufenden_oder_entfernten_termins_werden_nicht_gelesen():
    zeilen = _kalender().frage(T.SQL_TERMIN_PREISE, {"jetzt": JETZT, "grenze": 99}, grenze=99)
    assert [(z["termin"], z["summe"]) for z in zeilen] == [(8, 2000), (8, 900), (7, 70)]


def test_nur_die_letzten_vergangenen_der_rest_steht_in_der_chronik():
    a = baue(quelle=_kalender(), termine_vergangene=2)
    seite = a.client.get("/termine").text
    assert [z.split(" Gewonnen")[0] for z in _vergangene(seite)] == [
        "09.03.2026 Ohne Gewinner", "08.03.2026 Eben vorbei"]
    assert "Ältere stehen in der" in seite
    # Genau so viele, wie gezeigt werden: Ältere gibt es nicht.
    assert "Ältere" not in baue(quelle=_kalender(), termine_vergangene=3).client.get("/termine").text


def test_ein_termin_mit_abgeschnittenen_gewinnern_zeigt_keine():
    # Gelesen werden zwei Preise und einer zur Kontrolle: Die beiden von "Eben vorbei" passen,
    # der von "Lange vorbei" liegt hinter der Grenze.
    bank = _kalender()
    seite = baue(quelle=bank, listen_hoechstens=2).client.get("/termine").text
    assert _vergangene(seite)[1:] == [
        "08.03.2026 Eben vorbei Gewonnen: Clara (2.000 Mark), Berta (900 Mark)",
        "01.03.2026 <u>Lange</u> vorbei"]
    assert "Gekürzt auf die ersten Einträge: Termine, Gewinner." in hinweise(seite)
    # Hier schneidet die Grenze "Eben vorbei" mitten durch.
    seite = baue(quelle=bank, listen_hoechstens=1).client.get("/termine").text
    assert len(_vergangene(seite)) == 3 and "Gewonnen" not in seite


def test_fehlende_gewinner_eines_nicht_gezeigten_termins_sind_kein_hinweis():
    # Hinter der Grenze liegt nur der Preis von "Lange vorbei", und der steht nicht da.
    seite = baue(quelle=_kalender(), listen_hoechstens=2, termine_vergangene=2).client.get(
        "/termine").text
    assert "Gewonnen: Clara" in seite
    assert hinweise(seite) == ["Gekürzt auf die ersten Einträge: Termine."]


def test_termine_zur_sommerzeit():
    bank = Probenbank()
    bank.lege("termine", _termin(1, naiv(2026, 3, 28, 18), naiv(2026, 3, 28, 19)),
              _termin(2, naiv(2026, 3, 29, 17), naiv(2026, 3, 29, 18)))
    seite = baue(quelle=bank).client.get("/termine").text
    assert "28.03.2026, 19:00 Uhr bis 20:00 Uhr" in seite
    assert "29.03.2026, 19:00 Uhr bis 20:00 Uhr" in seite


def test_die_letzten_angelsieger():
    bank = _bank(K1="Clara", K2="Berta", K3="Anton")
    # Mitternacht in Berlin: In UTC ist es noch der Vortag.
    zeile = {"art": "angelsieger", "name": "", "verborgen": 0}
    bank.lege("chronik",
              {**zeile, "nummer": 1, "am": naiv(2026, 3, 7, 23), "spieler": K[2], "wert": 1200},
              {**zeile, "nummer": 2, "am": naiv(2026, 3, 8, 23), "spieler": K[1], "wert": 40},
              {**zeile, "nummer": 3, "am": naiv(2026, 3, 6, 23), "spieler": K[3], "wert": 5},
              {**zeile, "nummer": 4, "am": naiv(2026, 3, 9, 23), "spieler": None, "wert": 99,
               "verborgen": 1},
              {**zeile, "nummer": 5, "am": naiv(2026, 3, 7, 23), "spieler": K[2], "wert": 1200,
               "art": "angelrekord"})
    seite = baue(quelle=bank, angelsieger_zeilen=2).client.get("/termine").text
    assert _zeilen(_teil(seite, "Die letzten Sieger beim Angeln")) == [
        ["09.03.2026", "Clara", "40"], ["08.03.2026", "Berta", "1.200"]]


# --- Chronik -------------------------------------------------------------------------------

def _chronik() -> Probenbank:
    bank = _bank(K1="Clara", K2="Berta")
    zeile = {"name": "", "verborgen": 0}
    bank.lege(
        "chronik",
        {**zeile, "nummer": 1, "art": "stadt_gegruendet", "am": naiv(2026, 2, 3), "name": "<i>Au</i>"},
        # 23:30 UTC am 28.02. ist in Berlin schon März.
        {**zeile, "nummer": 2, "art": "stadt_aufgeloest", "am": naiv(2026, 2, 28, 23, 30),
         "name": "Zollburg"},
        {**zeile, "nummer": 3, "art": "inselspitze", "am": naiv(2026, 3, 4), "spieler": K[1], "wert": 1},
        {**zeile, "nummer": 4, "art": "termin", "am": naiv(2026, 2, 9), "name": "Wettbauen"},
        {**zeile, "nummer": 5, "art": "angelrekord", "am": naiv(2026, 3, 2), "spieler": K[2],
         "wert": 1234},
        {**zeile, "nummer": 6, "art": "angelsieger", "am": naiv(2026, 3, 9), "spieler": K[2],
         "wert": 7777},
        {**zeile, "nummer": 7, "art": "termin", "am": naiv(2026, 3, 8), "name": "Entfernt",
         "verborgen": 1},
        {**zeile, "nummer": 8, "art": "gibt_es_noch_nicht", "am": naiv(2026, 3, 8), "name": "Neu"},
        # [Y47] Ein besiegter Gegner: der Gegner im Text, der Bezwinger als Name; ohne
        # Kennung bleibt der Name leer (nie der Gegner als Bezwinger).
        {**zeile, "nummer": 9, "art": "gegner_sieg", "am": naiv(2026, 3, 3),
         "name": "Hirschkoenig <b>(Hochwald)</b>", "spieler": K[2]},
        {**zeile, "nummer": 10, "art": "gegner_sieg", "am": naiv(2026, 3, 3, 1),
         "name": "Vogt (Vogtei)", "spieler": None})
    return bank


def _zeitstrahl(seite: str) -> list[str]:
    return [re.sub(r" (?=[:)])|(?<=[(]) ", "", _text(z))
            for z in re.findall(r"<h2>.*?</h2>|<li><span.*?</li>", seite, re.S)]


def test_chronik_nach_monaten_das_neueste_zuerst():
    seite = baue(quelle=_chronik()).client.get("/chronik").text
    assert _zeitstrahl(seite) == [
        "März 2026",
        "04.03.2026 Zum ersten Mal an der Spitze von Wolkenwerder: Clara (1 Punkt)",
        "03.03.2026 Vogt (Vogtei) bezwungen:",
        "03.03.2026 Hirschkoenig <b>(Hochwald)</b> bezwungen: Berta",
        "02.03.2026 Neuer Rekord im Angelwettbewerb: Berta (1.234 Punkte)",
        "01.03.2026 Freistadt aufgelöst: Zollburg",
        "Februar 2026",
        "09.02.2026 Termin: Wettbauen",
        "03.02.2026 Freistadt gegründet: <i>Au</i>",
    ]
    assert "&lt;i&gt;Au" in seite and "<i>Au" not in seite
    assert "&lt;b&gt;(Hochwald)" in seite and "<b>(Hochwald)" not in seite
    assert "Höchstens" not in seite


def test_chronik_gekuerzt():
    seite = baue(quelle=_chronik(), chronik_eintraege=2).client.get("/chronik").text
    # Die unbekannte Art zählt in der Grenze mit und fehlt auf der Seite. Die Siege über
    # Gegner zählen nicht mit - sie haben ihre eigene Grenze (chronik_siege) [Y47-B].
    strahl = _zeitstrahl(seite)
    assert len([z for z in strahl if "bezwungen" not in z]) == 2 and "Clara" in seite
    assert len([z for z in strahl if "bezwungen" in z]) == 2
    assert "Höchstens 2 Einträge" in seite and "besiegten Gegnern" not in seite
    seite = baue(quelle=_chronik(), chronik_siege=1).client.get("/chronik").text
    assert [z for z in _zeitstrahl(seite) if "bezwungen" in z] == ["03.03.2026 Vogt (Vogtei) bezwungen:"]
    assert "Von den besiegten Gegnern stehen hier die letzten 1." in seite
    assert "Höchstens" not in seite


def test_chronik_besiegte_gegner_verdraengen_den_rest_nicht():
    """[Y47-B] Bis zu 16 Bosssiege am Tag: Sie haben ihre eigene Grenze (chronik_siege),
    damit die 200 Plätze der Chronik den Städten, Terminen und Rekorden bleiben."""
    bank = _bank(K1="Clara")
    zeile = {"verborgen": 0, "spieler": K[1]}
    bank.lege("chronik", {**zeile, "nummer": 1, "art": "stadt_gegruendet",
                          "am": naiv(2026, 1, 5), "name": "Au", "spieler": None})
    bank.lege("chronik", *({**zeile, "nummer": 10 + i, "art": "gegner_sieg",
                            "am": naiv(2026, 2, 1) + timedelta(hours=i), "name": f"Boss {i}"}
                           for i in range(205)))
    # Verborgen und neuer als alle anderen: steht nicht da und nimmt keinen Platz.
    bank.lege("chronik", {**zeile, "nummer": 999, "art": "gegner_sieg",
                          "am": naiv(2026, 3, 1), "name": "Entfernt", "verborgen": 1})
    seite = baue(quelle=bank).client.get("/chronik").text
    strahl = _zeitstrahl(seite)
    assert "05.01.2026 Freistadt gegründet: Au" in strahl
    siege = [z for z in strahl if "bezwungen" in z]
    assert len(siege) == 30 and siege[0].startswith("09.02.2026 Boss 204 bezwungen: Clara")
    assert "Entfernt" not in seite and "Höchstens" not in seite
    assert "Von den besiegten Gegnern stehen hier die letzten 30." in seite


# --- Wirtschaft ------------------------------------------------------------------------------

def _wirtschaft() -> Probenbank:
    bank = Probenbank()
    bank.lege("wirtschaft_woche",
              {"von": date(2026, 2, 23), "bis": date(2026, 3, 1), "geldmenge": 987, "aktive": 0},
              {"von": date(2026, 3, 2), "bis": date(2026, 3, 8), "geldmenge": 1_234_567, "aktive": 8},
              {"von": date(2026, 2, 22), "bis": date(2026, 2, 22), "geldmenge": 500, "aktive": 2})
    bank.lege("wirtschaft_gruppe",
              *({"bis": date(2026, 3, 8), "gruppe": g, "netto": n} for g, n in (
                  ("boden", -45_678), ("arbeit", 99_950), ("handel", -300_499), ("bonus", 1_200),
                  ("lotterie", 0), ("neu_im_plugin", -5))),
              {"bis": date(2026, 3, 1), "gruppe": "sonstiges", "netto": 4711})
    return bank


def test_wirtschaft_zeigt_die_letzte_woche_gerundet():
    seite = baue(quelle=_wirtschaft()).client.get("/chronik/wirtschaft").text
    assert re.findall(r'<p class="wert">(.*?)<span', seite) == ["1,23 Mio. ", "154.000 "]
    assert _zeilen(_teil(seite, "Woher Geld kam")) == [["Berufe", "100.000 Mark"],
                                                       ["Tagesbonus, Fundstücke und Rennen", "1.200 Mark"]]
    # Der größte Abfluss zuerst.
    assert _zeilen(_teil(seite, "Wohin es ging")) == [
        ["Einkauf beim Bund, Stall und Gebühren", "300.000 Mark"],
        ["Parzellen, Städte und Inseln", "45.700 Mark"], ["Neu_im_plugin", "5 Mark"]]
    assert _zeilen(_teil(seite, "Die letzten Wochen")) == [
        ["08.03.2026", "1,23 Mio.", "154.000"], ["01.03.2026", "987", "–"],
        # Nur ein Tag: Die Aktiven eines Tages wären der falsche Teiler.
        ["22.02.2026", "500", "–"]]
    assert "Vom 02.03.2026 bis zum 08.03.2026." in seite
    # Kein Durchschnitt: Das Geld der Ruhenden zählt mit.
    assert "alles Geld, geteilt durch die aktiven Spieler" in seite
    # Kein ungerundeter Betrag irgendwo; der Hinweis auf "Übriges" nur, wo es das gibt.
    for genau in ("1.234.567", "99.950", "300.499", "45.678", "154.321"):
        assert genau not in seite, genau
    assert "Stadtkassen hin und her" not in seite


def test_wirtschaft_erklaert_uebriges():
    bank = _wirtschaft()
    bank.lege("wirtschaft_gruppe", {"bis": date(2026, 3, 8), "gruppe": "sonstiges", "netto": -70})
    text = _text(baue(quelle=bank).client.get("/chronik/wirtschaft").text)
    assert "zwischen Spielern und Stadtkassen hin und her ging" in text
    # Nicht "kleine Posten": Es kann der größte sein.
    assert "was für sich ein einzelnes Konto verraten könnte" in text


def test_wirtschaft_am_anfang_ohne_gruppen():
    bank = Probenbank()
    bank.lege("wirtschaft_woche", {"von": date(2026, 3, 9), "bis": date(2026, 3, 9),
                                   "geldmenge": 5_000, "aktive": 2})
    seite = baue(quelle=bank).client.get("/chronik/wirtschaft").text
    assert "Das steht im nächsten Bericht." in seite
    assert "2.500" not in seite and "Wohin es ging" not in seite


def test_warenkorb_zeigt_den_neuesten_preis_der_letzten_sieben_tage():
    bank = Probenbank()
    bank.lege("wirtschaft_preis",
              {"tag": date(2026, 3, 9), "ware": "Diamant", "hundertstel": 12_050},
              {"tag": date(2026, 3, 10), "ware": "Diamant", "hundertstel": 123_456},
              {"tag": date(2026, 3, 4), "ware": "<b>Amboss</b>", "hundertstel": 5},
              {"tag": date(2026, 3, 3), "ware": "Weizen", "hundertstel": 100})
    seite = baue(quelle=bank).client.get("/chronik/wirtschaft").text
    assert _zeilen(_teil(seite, "Was Waren kosten")) == [
        ["<b>Amboss</b>", "0,05"], ["Diamant", "1.234,56"]]
    # Der Median: Bei 10, 10 und 10 Mark ist niemand günstiger und niemand teurer.
    assert "Gezeigt ist der mittlere Preis, nicht der Durchschnitt." in _text(seite)


def test_die_grenze_des_warenkorbs_gilt_je_ware():
    bank = Probenbank()
    bank.lege("wirtschaft_preis", *({"tag": date(2026, 3, tag), "ware": ware, "hundertstel": 100}
                                    for ware in "ABC" for tag in range(4, 11)))
    seite = baue(quelle=bank, listen_hoechstens=3).client.get("/chronik/wirtschaft").text
    assert [z[0] for z in _zeilen(_teil(seite, "Was Waren kosten"))] == ["A", "B", "C"]


@pytest.mark.parametrize("wert, erwartet", [
    (None, ""), (0, "0"), (7, "7"), (999, "999"), (1_000, "1.000"), (1_234, "1.230"),
    (1_235, "1.240"), (12_345, "12.300"), (999_499, "999.000"), (999_500, "1,00 Mio."),
    (1_050_000, "1,05 Mio."), (12_345_678, "12,3 Mio."), (123_456_789, "123 Mio."),
    (999_500_000, "1,00 Mrd."), (1_234_567_890_123, "1.230 Mrd."), (-1_234_567, "-1,23 Mio."),
    (-1_235, "-1.240")])
def test_grob_drei_tragende_stellen(wert, erwartet):
    assert grob(wert) == erwartet


# --- die Naht zum Plugin ------------------------------------------------------------------------

def _schluessel(datei: str) -> set[str]:
    text = (KERN / datei).read_text(encoding="utf-8")
    return set(re.findall(r'^    [A-Z_]+\("([a-z_]+)"\)[,;]', text, re.M))


def test_worte_fuer_jede_art_und_jede_gruppe_des_plugins():
    # Der Angelsieger steht unter /termine.
    assert _schluessel("Chronikart.java") - {"angelsieger"} == set(C.ARTEN)
    # treuhand: das Konto des Auftragsbretts steht nie im Bericht (Berichtsbuch nimmt es aus).
    nie_im_bericht = {"umlauf", "stadtkassen", "goldmark", "treuhand"}
    gruppen = _schluessel("Wirtschaftsgruppe.java")
    assert nie_im_bericht <= gruppen
    assert gruppen - nie_im_bericht == set(W.GRUPPEN)


# --- Leere Tabellen und Störungen ---------------------------------------------------------------

@pytest.mark.parametrize("pfad, saetze", [
    ("/termine", ["Gerade ist nichts geplant.", "Noch ist kein Termin vorbei.",
                  "Noch hat niemand den Angelwettbewerb gewonnen."]),
    ("/chronik", ["Noch ist nichts verzeichnet."]),
    ("/chronik/wirtschaft", ["Den ersten Bericht gibt es bald.", "Noch gibt es keine Preise."])])
def test_leere_tabellen_haben_einen_satz(pfad, saetze):
    antwort = baue(quelle=Probenbank()).client.get(pfad)
    assert antwort.status_code == 200 and hinweise(antwort.text) == []
    for satz in saetze:
        assert satz in antwort.text, satz


@pytest.mark.parametrize("pfad, sql", [
    ("/termine", T.SQL_TERMINE), ("/termine", T.SQL_TERMINE_VERGANGEN),
    ("/termine", T.SQL_TERMIN_PREISE), ("/termine", T.SQL_ANGELSIEGER),
    ("/chronik", C.SQL_CHRONIK), ("/chronik", C.SQL_CHRONIK_SIEGE),
    ("/chronik/wirtschaft", W.SQL_GELDMENGE),
    ("/chronik/wirtschaft", W.SQL_GRUPPEN), ("/chronik/wirtschaft", W.SQL_WARENPREISE)])
def test_fehlt_eine_tabelle_zeigt_nur_diese_seite_den_satz(pfad, sql):
    bank = _wirtschaft()
    bank.fehler[sql] = DatenFehler(SATZ_NICHT_ERREICHBAR, "Table doesn't exist")
    a = baue(quelle=bank)
    antwort = a.client.get(pfad)
    assert antwort.status_code == 200 and hinweise(antwort.text) == [SATZ_NICHT_ERREICHBAR]
    for andere in {"/", "/termine", "/ranglisten", "/staedte", "/chronik",
                   "/chronik/wirtschaft"} - {pfad}:
        assert hinweise(a.client.get(andere).text) == [], andere


@pytest.mark.parametrize("pfad, sql, grenze", [
    ("/termine", T.SQL_TERMINE, 10), ("/termine", T.SQL_TERMINE_VERGANGEN, 5),
    ("/termine", T.SQL_TERMIN_PREISE, 10), ("/termine", T.SQL_ANGELSIEGER, 3),
    ("/chronik", C.SQL_CHRONIK, 6), ("/chronik", C.SQL_CHRONIK_SIEGE, 4),
    ("/chronik/wirtschaft", W.SQL_GELDMENGE, 2),
    ("/chronik/wirtschaft", W.SQL_GRUPPEN, 9), ("/chronik/wirtschaft", W.SQL_WARENPREISE, 63)])
def test_dieselbe_grenze_im_limit_und_in_der_lesefunktion(pfad, sql, grenze):
    bank = _wirtschaft()
    a = baue(quelle=bank, listen_hoechstens=9, termine_vergangene=4, angelsieger_zeilen=3,
             chronik_eintraege=5, chronik_siege=3, wirtschaft_berichte=2)
    for _ in range(2):                           # der zweite Aufruf kommt aus dem Zwischenspeicher
        a.client.get(pfad)
        a.uhr.vor(seconds=20)
    [aufruf] = bank.gefragt(sql)
    assert "LIMIT :grenze" in sql
    assert aufruf[2]["grenze"] == aufruf[3] == grenze


# --- Ausgeblendete Namen --------------------------------------------------------------------------

def _mit_berta(**anders):
    """Berta (K2) steht auf jeder Seite, ist Stifterin und hat ihrem Namen widersprochen."""
    bank = _bank(K1="Clara", K2="Berta")
    bank.eigen.lege("mitglieder_spiegel",
                    *({"spieler": K[i], "stufe": s, "bis": JETZT + timedelta(days=5)}
                      for i, s in ((1, "foerderer"), (2, "stifter"))))
    bank.lege("kassen", {"spieler": K[1], "mark": 5}, {"spieler": K[2], "mark": 3})
    stadt = {"art": "freistadt", "zustand": "aktiv", "erworben_am": naiv(2026, 1, 1)}
    bank.lege("parzellen", {**stadt, "id": 1, "name": "Au", "eigentuemer": K[2]},
              {**stadt, "id": 2, "name": "Bruch", "eigentuemer": K[1]})
    bank.lege("grundstuecke", {"id": 1, "stadt_id": 2, "eigentuemer": K[2], "von_x": 0, "bis_x": 0,
                               "von_z": 0, "bis_z": 0, "erworben_am": naiv(2026, 1, 2),
                               "angebotspreis": 7})
    bank.lege("termine", _termin(1, naiv(2026, 3, 1), naiv(2026, 3, 2)))
    bank.lege("termin_preise", {"termin": 1, "spieler": K[2], "mark": 11})
    zeile = {"name": "", "verborgen": 0, "am": naiv(2026, 3, 1), "spieler": K[2], "wert": 12}
    bank.lege("chronik", {**zeile, "nummer": 1, "art": "angelsieger"},
              {**zeile, "nummer": 2, "art": "angelrekord"})
    bank.lege("strafen", {"nummer": 1, "art": "BANN", "betroffener": K[2], "grund": "x",
                          "verhaengt_am": naiv(2026, 3, 1)})
    bank.lege("team", {"spieler": K[2], "rolle": "helfer"})
    return baue(quelle=bank, **anders)


# Je Seite, wie oft Berta darauf steht.
SEITEN = {"/ranglisten?liste=vermoegen": 1, "/ranglisten?liste=freistaedte": 1, "/staedte": 1,
          "/staedte/1": 1, "/staedte/2": 2, "/termine": 2, "/chronik": 1}


@pytest.mark.parametrize("pfad", SEITEN)
def test_ausgeblendeter_name_ohne_abzeichen(pfad):
    def gezaehlt(a):
        seite = a.client.get(pfad).text
        return (seite.count("Berta"), seite.count("ein Mitspieler"), seite.count("Stifter"))

    offen = gezaehlt(_mit_berta())
    # Gegenrichtung zuerst: Ohne Widerspruch steht ihr Name da. Ein Abzeichen tragen nur
    # Ranglisten und Städte (Datenschutz Abschnitt 14).
    assert offen == (SEITEN[pfad], 0, 0 if pfad in ("/termine", "/chronik") else SEITEN[pfad])
    a = _mit_berta(namen_ausgeblendet=K[2].upper())
    assert gezaehlt(a) == (0, SEITEN[pfad], 0)
    # Auch nicht der Anfang ihrer Kennung, und die anderen bleiben, wie sie sind.
    assert K[2][:8] not in a.client.get(pfad).text


def test_ausgeblendeter_name_der_wert_bleibt_und_die_anderen_behalten_ihr_abzeichen():
    a = _mit_berta(namen_ausgeblendet=K[2])
    assert _zeilen(a.client.get("/ranglisten?liste=vermoegen").text) == [
        ["1", "Clara Förderer", "5"], ["2", "ein Mitspieler", "3"]]
    assert "ein Mitspieler (11 Mark)" in a.client.get("/termine").text


def test_bann_und_teamliste_zeigen_den_namen_weiter():
    a = _mit_berta(namen_ausgeblendet=K[2])
    for pfad in ("/bannliste", "/team"):
        assert "Berta" in a.client.get(pfad).text, pfad


def test_grosse_kennung_in_der_datenbank_ist_auch_ausgeblendet():
    bank = Probenbank()
    kennung = "abcdefab-0000-4000-8000-00000000000a"
    bank.lege("kassen", {"spieler": kennung.upper(), "mark": 3})
    bank.lege("spielernamen", {"spieler": kennung.upper(), "name": "Berta"})
    a = baue(quelle=bank, namen_ausgeblendet=kennung)
    assert _zeilen(a.client.get("/ranglisten?liste=vermoegen").text) == [
        ["1", "ein Mitspieler", "3"]]


def test_namen_ausgeblendet_aus_der_umgebung(monkeypatch):
    monkeypatch.setenv("FMS_NAMEN_AUSGEBLENDET", " " + K[1].upper() + " ,," + K[2])
    e = Einstellungen(_env_file=None, abzeichen_ausgeblendet=K[3])
    assert e.namen_ausgeblendet == {K[1], K[2]}
    assert e.ohne_abzeichen == {K[1], K[2], K[3]}
    # Die Klage nennt die Zeile, in der es steht.
    monkeypatch.setenv("FMS_NAMEN_AUSGEBLENDET", "Anna")
    with pytest.raises(ValidationError, match="FMS_NAMEN_AUSGEBLENDET"):
        Einstellungen(_env_file=None)
