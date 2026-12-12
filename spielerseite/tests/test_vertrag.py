"""Widerruf und Kündigung über die Seite - Paragraf 356a und 312k BGB."""
from __future__ import annotations

import html
import re
from pathlib import Path

import pytest

from spielerseite import vertrag as V
from spielerseite.tests.hilfen import baue, naiv, sende
from spielerseite.tests.shophilfen import MAIL, bestellung

NUMMER = "FM-ABCDEFGH"
MITGLIED = "FM-BCDEFGHJ"
ICH = "11111111-1111-1111-1111-111111111111"
WIDERRUF = {"name": "Anna Probe", "nummer": NUMMER, "mail": MAIL}
KUENDIGUNG = {"name": "Anna Probe", "nummer": MITGLIED, "mail": MAIL, "weise": "ordentlich",
              "grund": "", "zum": ""}


@pytest.fixture
def a():
    aufbau = baue()
    aufbau.quelle.eigen.lege("bestellungen", bestellung(NUMMER, ICH))
    aufbau.quelle.eigen.lege("bestellungen", bestellung(MITGLIED, ICH, art="mitgliedschaft"))
    return aufbau


def _erklaerungen(a) -> list[dict]:
    return a.quelle.eigen.frage("SELECT * FROM vertragserklaerungen ORDER BY nummer", {},
                                grenze=10)


def test_beide_schaltflaechen_stehen_auf_jeder_seite_mit_den_worten_des_gesetzes(a):
    fuss = a.client.get("/datenschutz").text.split("<footer")[1]
    assert 'href="/vertrag/widerrufen">Vertrag widerrufen</a>' in fuss
    assert 'href="/vertrag/kuendigen">Verträge hier kündigen</a>' in fuss
    assert '<button type="submit">jetzt kündigen</button>' in a.client.get(
        "/vertrag/kuendigen").text


def test_widerruf_in_zwei_schritten_ohne_anmeldung(a):
    erste = sende(a.client, "/vertrag/widerrufen", WIDERRUF)
    assert erste.status_code == 200
    assert '<button type="submit">Widerruf bestätigen</button>' in erste.text
    assert _erklaerungen(a) == [], "erst die Bestätigung gibt den Widerruf ab"

    zweite = sende(a.client, "/vertrag/widerrufen/bestaetigen", WIDERRUF)
    assert zweite.status_code == 200
    assert "Dein Widerruf ist eingegangen" in zweite.text
    zeile, = _erklaerungen(a)
    assert (zeile["nummer"], zeile["art"], zeile["name"], zeile["mail"]) == (
        NUMMER, V.WIDERRUF, "Anna Probe", MAIL)


def test_ein_zweiter_widerruf_aendert_nichts_und_verraet_nichts(a):
    sende(a.client, "/vertrag/widerrufen/bestaetigen", WIDERRUF)
    antwort = sende(a.client, "/vertrag/widerrufen/bestaetigen",
                    {**WIDERRUF, "name": "Fremder"})
    assert "liegt schon vor" in antwort.text
    assert "Anna" not in antwort.text and MAIL not in html.unescape(antwort.text)
    assert [z["name"] for z in _erklaerungen(a)] == ["Anna Probe"]


def test_kuendigen_geht_nur_bei_einer_mitgliedschaft(a):
    assert sende(a.client, "/vertrag/kuendigen", KUENDIGUNG).status_code == 200
    absage = sende(a.client, "/vertrag/kuendigen", {**KUENDIGUNG, "nummer": NUMMER})
    assert absage.status_code == 400 and V.SATZ_UNBEKANNT in html.unescape(absage.text)
    assert [(z["nummer"], z["art"]) for z in _erklaerungen(a)] == [(MITGLIED, V.KUENDIGUNG)]


def test_unbekannte_nummern_bremst_die_seite(a):
    daten = {**WIDERRUF, "nummer": "FM-ZZZZZZZZ"}
    antworten = [sende(a.client, "/vertrag/widerrufen/bestaetigen", daten).status_code
                 for _ in range(a.einstellungen.bremse_je_adresse + 1)]
    assert antworten == [400] * a.einstellungen.bremse_je_adresse + [429]
    assert _erklaerungen(a) == []


@pytest.mark.parametrize("anders, satz", [
    ({"name": " "}, V.SATZ_NAME),
    ({"nummer": "1234"}, V.SATZ_NUMMER),
    ({"mail": "ohne"}, V.SATZ_MAIL),
    ({"weise": "irgendwie"}, V.SATZ_WEISE),
    ({"weise": "ausserordentlich"}, V.SATZ_GRUND),
    ({"zum": "2026-02-31"}, V.SATZ_TAG),
    ({"zum": "morgen"}, V.SATZ_TAG),
])
def test_jedes_feld_wird_geprueft(anders, satz):
    assert V.pruefe({**KUENDIGUNG, **anders}, V.KUENDIGUNG) == (None, satz)


def test_umbrueche_kommen_nicht_in_die_mail():
    erklaerung, _ = V.pruefe({**WIDERRUF, "name": "Anna" + chr(13) + chr(10) + "Bcc: x"},
                             V.WIDERRUF)
    assert erklaerung is not None and erklaerung.name == "Anna Bcc: x"


def test_die_erklaerung_geht_mit_ihrer_bestellung(a):
    sende(a.client, "/vertrag/widerrufen/bestaetigen", WIDERRUF)
    assert V.raeume_verwaiste_auf(a.quelle) == 0
    a.quelle.eigen.schreibe("DELETE FROM bestellungen WHERE nummer = :n", {"n": NUMMER})
    assert V.raeume_verwaiste_auf(a.quelle) == 1


def test_eingang_traegt_die_zeit_der_uhr(a):
    sende(a.client, "/vertrag/widerrufen/bestaetigen", WIDERRUF)
    zeile, = _erklaerungen(a)
    assert zeile["eingegangen_am"].replace(tzinfo=None) == naiv(a.uhr())


def test_frist_des_blockbuchs_wie_im_plugin(a):
    """Die eine Zahl in der Erklärung des Spielservers ist die Vorgabe des Plugins."""
    config = (Path(__file__).resolve().parents[2] / "freimarken" / "paper" / "src" / "main"
              / "resources" / "config.yml").read_text(encoding="utf-8")
    abschnitt = config.split(chr(10) + "blockbuch:" + chr(10))[1]
    tage = re.search("aufbewahrung-tage: ([0-9]+)", abschnitt).group(1)
    assert "nach " + tage + " Tagen gelöscht" in a.client.get("/datenschutz/spielserver").text


def test_zweitkonten_und_werbebremse_wie_im_plugin(a):
    """Die Erklärung des Spielservers nennt den Zweitkonten-Hinweis mit der Frist des Plugins
    (moderation.zweitkonten.aufbewahrung-tage) und die Protokollzeile der Werbebremse."""
    config = (Path(__file__).resolve().parents[2] / "freimarken" / "paper" / "src" / "main"
              / "resources" / "config.yml").read_text(encoding="utf-8")
    abschnitt = config.split(chr(10) + "  zweitkonten:" + chr(10))[1]
    tage = re.search("aufbewahrung-tage: ([0-9]+)", abschnitt).group(1)
    text = a.client.get("/datenschutz/spielserver").text
    hinweis = text.split("Zweitkonten-Hinweis:")[1].split("</li>")[0]
    assert "nach " + tage + " Tagen ohne Besuch" in hinweis
    for wort in ("HMAC", "keine Strafe", "Art. 6 Abs. 1 lit. f", "Team"):
        assert wort in hinweis, wort
    bremse = text.split("Werbebremse:")[1].split("</li>")[0]
    assert "Protokoll" in bremse and "Adresse" in bremse


def test_sicherungen_nennen_die_protokolle_und_der_bann_wie_im_plugin(a):
    """Volle Sicherungen enthalten logs/ mit IP-Adressen und bleiben so lange wie die Sicherung
    (Entscheid 12.12.); ein gesperrtes Konto frischt nur einen vorhandenen Eintrag auf [D41]."""
    seite = " ".join(html.unescape(a.client.get("/datenschutz/spielserver").text).split())
    sicherung = seite.split("8. Sicherungen")[1].split("9. Rechtsgrundlagen")[0]
    for wort in ("volle Sicherung", "Protokollen (Abschnitt 3)", "IP-Adressen",
                 "so lange erhalten wie die Sicherung selbst"):
        assert wort in sicherung, wort
    hinweis = seite.split("Zweitkonten-Hinweis:")[1].split("Werbebremse:")[0]
    assert "gesperrtes Konto" in hinweis and "neu gemerkt wird dabei nichts" in hinweis
    wache = (Path(__file__).resolve().parents[2] / "freimarken" / "paper" / "src" / "main"
             / "java" / "de" / "freimarken" / "paper" / "Zweitkontenwache.java")
    quelle = wache.read_text(encoding="utf-8")
    assert "Result.KICK_BANNED" in quelle and ".frische(hash, wer, uhr.get())" in quelle
    assert "Stand: 12.12.2026" in seite


def test_stiftertafel_wie_im_plugin(a):
    """Die Stiftertafel steht in der Erklärung des Spielservers - mit dem Takt des Plugins.

    Der Widerruf wirkt spätestens beim nächsten Schlag des Zeitgebers; dessen Periode (Ticks)
    steht in FreimarkenPlugin.richteStiftertafelEin, und der Befehl in MitgliedBefehle.
    """
    paper = (Path(__file__).resolve().parents[2] / "freimarken" / "paper" / "src" / "main"
             / "java" / "de" / "freimarken" / "paper")
    plugin = (paper / "FreimarkenPlugin.java").read_text(encoding="utf-8")
    methode = plugin.split("private void richteStiftertafelEin()")[1].split("/**")[0]
    ticks = int(re.search(r"neu::schlag, [0-9_]+L, ([0-9_]+)L", methode).group(1)
                .replace("_", ""))
    assert ticks % 20 == 0
    befehle = (paper / "MitgliedBefehle.java").read_text(encoding="utf-8")
    assert 'Commands.literal("tafel")' in befehle and 'literal("aus")' in befehle
    seite = " ".join(html.unescape(a.client.get("/datenschutz/spielserver").text).split())
    assert "spätestens nach " + str(ticks // 20) + " Sekunden" in seite
    # Scheitert das Lesen, holt erst der Abstand ERNEUERN_MS es nach [Pruefer 29].
    tafel = (paper / "Stiftertafel.java").read_text(encoding="utf-8")
    minuten = int(re.search(r"ERNEUERN_MS = ([0-9]+)L \* 60_000L;", tafel).group(1))
    assert "erst nach etwa " + str(minuten) + " Minuten erneut" in seite
    assert "/mitglied tafel aus" in seite and "/mitglied tafel an" in seite
    # Die Zustimmung ueberdauert das Ende der Stufe [Pruefer 29].
    assert "Ihre Zustimmung bleibt dabei gespeichert" in seite
    assert "Art. 6 Abs. 1 lit. a DSGVO" in seite
    assert "Stand: 12.12.2026" in seite


def test_abzeichen_im_spiel_wie_im_plugin(a):
    """Das Abzeichen im Spiel steht in der Erklärung: ab Werk an, abschaltbar [Pruefer 29]."""
    wurzel = Path(__file__).resolve().parents[2] / "freimarken"
    einstellung = (wurzel / "core" / "src" / "main" / "java" / "de" / "freimarken" / "kern"
                   / "Mitgliedseinstellung.java").read_text(encoding="utf-8")
    assert "new Mitgliedseinstellung(spieler, true, false," in einstellung
    befehle = (wurzel / "paper" / "src" / "main" / "java" / "de" / "freimarken" / "paper"
               / "MitgliedBefehle.java").read_text(encoding="utf-8")
    assert 'Commands.literal("abzeichen")' in befehle
    seite = " ".join(html.unescape(a.client.get("/datenschutz/spielserver").text).split())
    assert "es ab Werk vor Ihrem Namen, in der Tabliste, über dem Kopf und im Chat" in seite
    assert "/mitglied abzeichen aus" in seite


def test_die_spielregeln_sind_die_der_sprachdatei(a):
    """Die Seite und /regeln im Spiel nennen ab Werk dieselben Regeln."""
    vorlage = (Path(__file__).resolve().parents[2] / "freimarken" / "paper" / "src" / "main"
               / "resources" / "sprache-vorlage.yml").read_text(encoding="utf-8")
    zeile = re.search('text: "(<fliesstext>- Baue nur.*)"', vorlage).group(1)
    regeln = re.findall("<fliesstext>- (.*?)</fliesstext>", zeile)
    seite = " ".join(html.unescape(a.client.get("/regeln").text).split())
    for von_, zu in (("ä", "ae"), ("ö", "oe"), ("ü", "ue"), ("ß", "ss"), ("–", "-")):
        seite = seite.replace(von_, zu)
    assert len(regeln) == 5
    for regel in regeln:
        assert "<li>" + regel + "</li>" in seite, regel
