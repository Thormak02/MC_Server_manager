"""Der Entbannungsantrag (40g) - ohne Anmeldung, nur zu einem geltenden Bann."""
from __future__ import annotations

import html
import re
from datetime import timedelta

import pytest

from spielerseite import entbannung as E
from spielerseite.tests.hilfen import SPIELER_A, SPIELER_B, START, baue, naiv, sende
from spielerseite.tests.probenbank import Probenbank

ANTRAG = {"name": "Anna", "text": "Ich habe gegrieft.\r\n\r\n\r\nEs tut mir leid.\x07"}


def _bank() -> Probenbank:
    bank = Probenbank()
    bank.lege("spielernamen", {"spieler": SPIELER_A, "name": "Anna", "zuletzt": naiv(START)},
              {"spieler": SPIELER_B, "name": "Bert", "zuletzt": naiv(START)})
    bank.lege("strafen",
              {"nummer": 7, "art": "BANN", "betroffener": SPIELER_A, "grund": "Griefing",
               "verhaengt_am": naiv(START) - timedelta(days=2), "laeuft_ab_am": None,
               "aufgehoben_am": None},
              {"nummer": 8, "art": "STUMM", "betroffener": SPIELER_B, "grund": "Spam",
               "verhaengt_am": naiv(START), "laeuft_ab_am": None, "aufgehoben_am": None})
    return bank


@pytest.fixture
def a():
    return baue(quelle=_bank(), entbannung_offen=True, bremse_je_adresse=20)


def _antraege(a) -> list[dict]:
    return a.quelle.eigen.frage("SELECT * FROM entbannungsantraege ORDER BY nummer", {},
                                grenze=20)


def _nummer(seite: str) -> str:
    return re.search(r"EB-[" + E.ALPHABET + "]{8}", seite).group(0)


def test_40g_antrag_geht_ein_und_der_text_ist_sauber(a):
    antwort = sende(a.client, "/entbannung", ANTRAG)
    assert antwort.status_code == 200 and "Dein Antrag ist eingegangen" in antwort.text
    zeile, = _antraege(a)
    assert zeile["nummer"] == _nummer(antwort.text)
    assert (zeile["spieler"], zeile["name"], zeile["strafe"]) == (SPIELER_A, "Anna", 7)
    assert zeile["text"] == "Ich habe gegrieft.\n\nEs tut mir leid."
    assert "no-store" in antwort.headers["cache-control"]


def test_40g_ohne_geltenden_bann_keine_zeile(a):
    for name in ("Bert", "Niemand"):
        absage = sende(a.client, "/entbannung", {**ANTRAG, "name": name})
        assert absage.status_code == 400
        assert E.SATZ_KEIN_BANN in html.unescape(absage.text)
    assert _antraege(a) == []


def test_40g_abgelaufener_oder_aufgehobener_bann_zaehlt_nicht():
    bank = _bank()
    bank.lege("spielernamen", {"spieler": "33333333-cccc-4ccc-8ccc-333333333333",
                               "name": "Cora", "zuletzt": naiv(START)})
    bank.lege("strafen", {"nummer": 9, "art": "BANN",
                          "betroffener": "33333333-cccc-4ccc-8ccc-333333333333",
                          "verhaengt_am": naiv(START) - timedelta(days=9),
                          "laeuft_ab_am": naiv(START), "aufgehoben_am": None})
    a = baue(quelle=bank, entbannung_offen=True)
    assert sende(a.client, "/entbannung", {**ANTRAG, "name": "Cora"}).status_code == 400


def test_40g_abgeschaltet_nimmt_die_seite_nichts_an():
    a = baue(quelle=_bank())
    assert "gerade nicht an" in html.unescape(a.client.get("/entbannung").text)
    assert sende(a.client, "/entbannung", ANTRAG).status_code == 403
    assert 'href="/entbannung"' not in a.client.get("/bannliste").text
    assert a.quelle.eigen.frage("SELECT * FROM entbannungsantraege", {}, grenze=5) == []


def test_40g_bannliste_verlinkt_wenn_offen(a):
    assert 'href="/entbannung"' in a.client.get("/bannliste").text


@pytest.mark.parametrize("anders, satz", [
    ({"name": "a b"}, E.SATZ_NAME), ({"name": ""}, E.SATZ_NAME),
    ({"name": "x" * 17}, E.SATZ_NAME), ({"text": " \n\t "}, E.SATZ_TEXT)])
def test_40g_jedes_feld_wird_geprueft(a, anders, satz):
    absage = sende(a.client, "/entbannung", {**ANTRAG, **anders})
    assert absage.status_code == 400 and satz in html.unescape(absage.text)


def test_40g_text_wird_gekuerzt():
    a = baue(quelle=_bank(), entbannung_offen=True, entbannung_text_hoechstens=10)
    sende(a.client, "/entbannung", {**ANTRAG, "text": "0123456789ABC"})
    assert [z["text"] for z in _antraege(a)] == ["0123456789"]


def test_40g_hoechstens_offene_je_spieler_und_je_bann(a):
    for _ in range(2):
        assert sende(a.client, "/entbannung", ANTRAG).status_code == 200
    dritte = sende(a.client, "/entbannung", ANTRAG)
    assert dritte.status_code == 400 and E.SATZ_ZU_VIELE_OFFEN in html.unescape(dritte.text)
    # Das Team beantwortet beide - dann gilt die Grenze je Bann (5).
    for z in _antraege(a):
        a.quelle.eigen.lege("entbannungsstand", {"nummer": z["nummer"], "zustand": "abgelehnt",
                                                 "antwort": "nein", "bearbeiter": "mod",
                                                 "geaendert_am": naiv(START)})
    for _ in range(3):
        nummer = _nummer(sende(a.client, "/entbannung", ANTRAG).text)
        a.quelle.eigen.lege("entbannungsstand", {"nummer": nummer, "zustand": "abgelehnt",
                                                 "antwort": "", "bearbeiter": "mod",
                                                 "geaendert_am": naiv(START)})
    sechste = sende(a.client, "/entbannung", ANTRAG)
    assert E.SATZ_ZU_VIELE_JE_BANN in html.unescape(sechste.text)
    assert len(_antraege(a)) == 5


def test_40g_jede_abgabe_zaehlt_gegen_die_adresse():
    a = baue(quelle=_bank(), entbannung_offen=True, entbannung_offene_hoechstens=50,
             entbannung_je_bann_hoechstens=50)
    codes = [sende(a.client, "/entbannung", ANTRAG).status_code
             for _ in range(a.einstellungen.bremse_je_adresse + 1)]
    assert codes == [200] * a.einstellungen.bremse_je_adresse + [429]
    # Die Code-Eingabe und der Widerruf haben eigene Bremsen.
    assert a.laufzeit.bremse.adressen() == 0 and a.laufzeit.vertragsbremse.adressen() == 0


def test_40g_fremde_herkunft_wird_abgewiesen(a):
    assert sende(a.client, "/entbannung", ANTRAG, origin="https://boese.probe").status_code == 403
    assert _antraege(a) == []


def test_40g_stand_mit_nummer(a):
    nummer = _nummer(sende(a.client, "/entbannung", ANTRAG).text)
    offen = sende(a.client, "/entbannung/stand", {"nummer": nummer.lower()})
    assert offen.status_code == 200 and "noch nicht beantwortet" in offen.text
    a.quelle.eigen.lege("entbannungsstand", {"nummer": nummer, "zustand": "angenommen",
                                             "antwort": "<b>Willkommen zurueck</b>",
                                             "bearbeiter": "mod", "geaendert_am": naiv(START)})
    seite = sende(a.client, "/entbannung/stand", {"nummer": nummer}).text
    assert "angenommen" in seite and "&lt;b&gt;Willkommen zurueck&lt;/b&gt;" in seite
    assert "mod" not in re.sub(r"<[^>]+>", "", seite).split()
    unbekannt = sende(a.client, "/entbannung/stand", {"nummer": "EB-22222222"})
    assert unbekannt.status_code == 400 and E.SATZ_UNBEKANNT in html.unescape(unbekannt.text)
    falsch = sende(a.client, "/entbannung/stand", {"nummer": "1234"})
    assert falsch.status_code == 400


TAGE = 14


def _antworte(a, nummer: str, zustand: str, wann=START, antwort: str = "nein") -> None:
    a.quelle.eigen.lege("entbannungsstand", {"nummer": nummer, "zustand": zustand,
                                             "antwort": antwort, "bearbeiter": "mod",
                                             "geaendert_am": naiv(wann)})


def test_40g_verworfene_zaehlen_nicht_und_gehen_im_takt(a):
    # Ein Fremder stellt fuenf Antraege auf Anna; das Team verwirft sie. Anna selbst kommt
    # danach trotzdem durch, und der Fremde liest keine Antwort des Teams.
    nummern = []
    for _ in range(5):
        nummer = _nummer(sende(a.client, "/entbannung", ANTRAG).text)
        _antworte(a, nummer, "verworfen", antwort="fremd, geheim")
        nummern.append(nummer)
    stand = sende(a.client, "/entbannung/stand", {"nummer": nummern[0]}).text
    assert "verworfen" in stand and "geheim" not in stand
    eigene = sende(a.client, "/entbannung", ANTRAG)
    assert eigene.status_code == 200 and "Dein Antrag ist eingegangen" in eigene.text
    assert E.raeume_auf(a.quelle, a.uhr, TAGE) == 5
    assert [z["nummer"] for z in _antraege(a)] == [_nummer(eigene.text)]


def test_40g_beantwortete_bleiben_ihre_frist_auch_bei_dauerbann(a):
    nummer = _nummer(sende(a.client, "/entbannung", ANTRAG).text)
    _antworte(a, nummer, "abgelehnt", wann=START - timedelta(days=TAGE - 1))
    assert E.raeume_auf(a.quelle, a.uhr, TAGE) == 0
    # Bann 7 ist dauerhaft (laeuft_ab_am NULL) - nach der Frist geht der Antrag trotzdem.
    a.quelle.eigen.schreibe("UPDATE entbannungsstand SET geaendert_am = :alt",
                            {"alt": naiv(START - timedelta(days=TAGE + 1))})
    assert E.raeume_auf(a.quelle, a.uhr, TAGE) == 1 and _antraege(a) == []


def test_40g_angenommene_antwort_bleibt_nach_dem_bannende_lesbar(a):
    nummer = _nummer(sende(a.client, "/entbannung", ANTRAG).text)
    _antworte(a, nummer, "angenommen", antwort="Willkommen")
    a.quelle._db.execute("DELETE FROM strafen WHERE nummer = 7")  # Bann aufgehoben
    assert E.raeume_auf(a.quelle, a.uhr, TAGE) == 0
    assert "Willkommen" in sende(a.client, "/entbannung/stand", {"nummer": nummer}).text


def test_40g_aufraeumen_loescht_antraege_zu_beendeten_bannen(a):
    sende(a.client, "/entbannung", ANTRAG)
    assert E.raeume_auf(a.quelle, a.uhr, TAGE) == 0
    a.quelle.lege("strafen", {"nummer": 1, "art": "BANN", "betroffener": SPIELER_B,
                              "verhaengt_am": naiv(START), "laeuft_ab_am": None,
                              "aufgehoben_am": None})
    a.quelle.eigen.lege("entbannungsantraege", {
        "nummer": "EB-AAAAAAAA", "spieler": SPIELER_B, "name": "Bert", "strafe": 99,
        "text": "x", "eingegangen_am": naiv(START)})
    # Bann 99 gibt es nicht (mehr) - sein Antrag geht, der zu Bann 7 bleibt.
    assert E.raeume_auf(a.quelle, a.uhr, TAGE) == 1
    assert [z["strafe"] for z in _antraege(a)] == [7]


def test_40g_sauberer_text():
    assert E.sauberer_text("a\u202eb\r\nc\n\n\n\nd  e", 100) == "a b\nc\n\nd e"
    assert E.sauberer_text(None, 5) == ""
