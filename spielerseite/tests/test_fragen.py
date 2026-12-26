"""Die Auskunft (KI-Fragen) auf der Seite - Ein- und Ausgang; beantwortet wird im Manager.

Die Antworten legen die Proben SELBST in ``ki_antworten``, wie der Manager sie schriebe
(Entwurf docs/entwurf_ki_assistent.md 10.1 und 10.4). Das eigene Schema ist die echte
SQLite der Attrappe: Was ein Satz zählt, anlegt oder löscht, entscheidet sein SQL-Text.
"""
from __future__ import annotations

import html
import re
from datetime import datetime, timedelta, timezone
from zoneinfo import ZoneInfo

import pytest

from spielerseite import aufraeumen, auskunft as A
from spielerseite import wikitexte as W
from spielerseite.tests.hilfen import (FREMD, PAKET, SPIELER_A, SPIELER_B, START, baue, naiv,
                                       sende, verknuepfe)
from spielerseite.tests.test_datenschutz import _abschnitte, _text, _zahlen

FRAGE = "Wie komme ich nach Altfurt?"
BERLIN = ZoneInfo("Europe/Berlin")


def _schalter(a, **werte) -> None:
    """Zeilen in ki_einstellungen, wie der Manager sie schreibt."""
    for schluessel, wert in werte.items():
        a.quelle.eigen.schreibe("DELETE FROM ki_einstellungen WHERE schluessel = :s",
                                {"s": schluessel})
        a.quelle.eigen.lege("ki_einstellungen", {"schluessel": schluessel, "wert": str(wert),
                                                 "geaendert_am": naiv(a.uhr())})


def _an(**anders):
    """Die Seite mit verknüpftem Spieler A und eingeschalteter Auskunft."""
    a = baue(**anders)
    _schalter(a, an=1)
    verknuepfe(a, SPIELER_A)
    return a


def _fragen(a) -> list[dict]:
    return a.quelle.eigen.frage("SELECT * FROM ki_fragen ORDER BY gestellt_am, nummer", {},
                                grenze=2000)


def _frage_ab(a, text: str = FRAGE, client=None):
    return sende(client or a.client, "/fragen", {"text": text})


def _nummer(antwort) -> str:
    assert antwort.status_code == 303, antwort.text
    ziel = antwort.headers["location"]
    assert ziel.startswith("/fragen/KI-"), ziel
    return ziel.rsplit("/", 1)[1]


def _antwort(a, nummer: str, zustand: str = "beantwortet", antwort: str = "",
             seiten: str = "") -> None:
    a.quelle.eigen.lege("ki_antworten", {"nummer": nummer, "zustand": zustand,
                                         "antwort": antwort, "seiten": seiten,
                                         "beantwortet_am": naiv(a.uhr())})


def _frage_von(a, spieler: str, zeit: datetime, nummer: str, text: str = "alt") -> None:
    a.quelle.eigen.lege("ki_fragen", {"nummer": nummer, "spieler": spieler, "text": text,
                                      "gestellt_am": naiv(zeit)})


def _klar(seite: str) -> str:
    return " ".join(html.unescape(re.sub(r"<[^>]+>", " ", seite)).split())


# --- nur verknüpfte Spieler --------------------------------------------------------------------

def test_besucher_sieht_hinweis_und_wiki_aber_kein_formular():
    a = baue()
    _schalter(a, an=1)
    seite = a.client.get("/fragen")
    assert seite.status_code == 200
    assert 'href="/verknuepfen"' in seite.text and 'href="/wiki"' in seite.text
    assert "<form" not in seite.text.split("<main")[1]
    assert seite.headers["cache-control"] == "private, no-store"
    # Ein Besucher liest nur den Schalter (über den Zwischenspeicher), keine Frage.
    assert {z[1] for z in a.quelle.aufrufe} == {A.EIGEN_SCHALTER}


def test_ohne_sitzung_kein_post_und_keine_einzelne_frage_ohne_abfrage():
    a = baue()
    _schalter(a, an=1)
    for antwort in (_frage_ab(a), a.client.get("/fragen/KI-ABCDEFGH")):
        assert antwort.status_code == 303
        assert antwort.headers["location"].startswith("/anmelden")
        assert antwort.headers["cache-control"] == "private, no-store"
    assert a.quelle.aufrufe == [] and _fragen(a) == []


def test_frage_kommt_an_mit_kennung_der_sitzung_nicht_der_anfrage():
    a = _an()
    antwort = sende(a.client, "/fragen", {"text": "  Wie\r\n komme\tich\x07 nach Altfurt?  ",
                                          "spieler": SPIELER_B})
    nummer = _nummer(antwort)
    assert A.MUSTER_NUMMER.fullmatch(nummer)
    [zeile] = _fragen(a)
    assert zeile["nummer"] == nummer and zeile["spieler"] == SPIELER_A
    assert zeile["text"] == FRAGE                       # ein Absatz Klartext
    assert zeile["gestellt_am"] == START


# --- fremde Nummer ---------------------------------------------------------------------------

def test_fremde_unbekannte_und_kaputte_nummer_sind_dieselbe_404():
    a = _an()
    b = a.neuer_client("10.0.0.2")
    verknuepfe(a, SPIELER_B, client=b, code="WXYZ-6789")
    nummer = _nummer(_frage_ab(a))
    _antwort(a, nummer, antwort="Geheime Antwort für A")
    assert a.client.get("/fragen/" + nummer).status_code == 200
    seiten = [b.get("/fragen/" + nummer), b.get("/fragen/KI-ABCDEFGH"),
              b.get("/fragen/kaputt"), b.get("/fragen/" + nummer.lower())]
    for seite in seiten:
        assert seite.status_code == 404
        assert seite.headers["cache-control"] == "private, no-store"
        assert "Geheime Antwort" not in seite.text and FRAGE not in seite.text
    # Kein Hinweis auf eine Existenz: fremd und unbekannt sind Wort für Wort gleich.
    assert seiten[0].text == seiten[1].text
    # Jede Abfrage nennt die Kennung der Sitzung, die kaputte Nummer fragt gar nicht.
    gefragt = [z[2] for z in a.quelle.aufrufe if z[1] == A.EIGEN_FRAGE]
    assert gefragt == [{"nummer": nummer, "ich": SPIELER_A}, {"nummer": nummer, "ich": SPIELER_B},
                       {"nummer": "KI-ABCDEFGH", "ich": SPIELER_B},
                       {"nummer": nummer, "ich": SPIELER_B}]


def test_meine_fragen_zeigt_nur_die_eigenen_der_frist():
    a = _an()
    _frage_von(a, SPIELER_B, START, "KI-BBBBBBBB", "Frage von B")
    _frage_von(a, SPIELER_A, START - A.AUFBEWAHRUNG - timedelta(seconds=1), "KI-AAAAAAA2",
               "zu alt")
    _frage_von(a, SPIELER_A, START - A.AUFBEWAHRUNG + timedelta(seconds=1), "KI-AAAAAAA3",
               "gerade noch")
    seite = a.client.get("/fragen").text
    assert "gerade noch" in seite and 'href="/fragen/KI-AAAAAAA3"' in seite
    assert "Frage von B" not in seite and "zu alt" not in seite


# --- Länge und Herkunft ------------------------------------------------------------------------

def test_laenge_bis_500_zeichen_darueber_absage_ohne_eintrag():
    a = _an(bremse_je_adresse=20)
    assert _nummer(_frage_ab(a, "x" * A.HOECHSTENS_ZEICHEN))
    for text, satz in (("x" * (A.HOECHSTENS_ZEICHEN + 1),
                        "Bitte kürzer fragen – höchstens 500 Zeichen."),
                       ("   \r\n\t ", "Bitte schreib deine Frage.")):
        antwort = _frage_ab(a, text)
        assert antwort.status_code == 400
        assert satz in html.unescape(antwort.text)
    assert len(_fragen(a)) == 1
    assert 'maxlength="500"' in a.client.get("/fragen").text


def test_fremde_herkunft_wird_vor_jeder_abfrage_abgewiesen():
    a = _an()
    vorher = len(a.quelle.aufrufe)
    for origin in (FREMD, None):
        assert sende(a.client, "/fragen", {"text": FRAGE}, origin=origin).status_code == 403
    assert len(a.quelle.aufrufe) == vorher and _fragen(a) == []


def test_bremse_je_adresse_zaehlt_jede_frage():
    a = _an(bremse_je_adresse=2)
    _nummer(_frage_ab(a))
    _nummer(_frage_ab(a))
    dritte = _frage_ab(a)
    assert dritte.status_code == 429
    assert "zu viele Fragen" in dritte.text
    assert len(_fragen(a)) == 2
    # Eine eigene Bremse: Die Code-Eingabe ist davon nicht gesperrt.
    assert a.laufzeit.bremse.versuch("testclient") is None


# --- Tagesrest, mit und ohne Mitgliedschaft ----------------------------------------------------

def _rest(a) -> int:
    seite = _klar(a.client.get("/fragen").text)
    treffer = re.search(r"Heute noch (\d+) Fragen?\.", seite)
    return int(treffer.group(1)) if treffer else 0


def test_tagesrest_zaehlt_offene_und_zaehlende_zustaende_nicht_die_anderen():
    a = _an(bremse_je_adresse=50)
    _schalter(a, tagesgrenze=6)
    assert _rest(a) == 6
    nummern = [_nummer(_frage_ab(a, FRAGE + str(i))) for i in range(4)]
    assert _rest(a) == 2                                    # vier offene zählen vorläufig
    for nummer, zustand in zip(nummern, ("beantwortet", "fremd", "stoerung", "pause")):
        _antwort(a, nummer, zustand)
    assert _rest(a) == 4                                    # Störung und Pause zählen nicht
    for nummer, zustand in zip(nummern[2:], ("abgelehnt", "zu_lang")):
        a.quelle.eigen.schreibe("UPDATE ki_antworten SET zustand = :z WHERE nummer = :n",
                                {"z": zustand, "n": nummer})
    assert _rest(a) == 3
    # Eine Frage von gestern (Berliner Tag) zählt nicht, eine von heute früh schon.
    _frage_von(a, SPIELER_A, datetime(2026, 3, 9, 22, 59, 59, tzinfo=timezone.utc), "KI-GESTERN")
    _frage_von(a, SPIELER_A, datetime(2026, 3, 9, 23, 0, 0, tzinfo=timezone.utc), "KI-HEUTE22")
    assert _rest(a) == 2


def test_tagesgrenze_erreicht_kein_formular_und_keine_frage_mehr():
    a = _an(bremse_je_adresse=50)
    _schalter(a, tagesgrenze=2)
    _nummer(_frage_ab(a))
    seite = _klar(a.client.get("/fragen").text)
    assert "Heute noch 1 Frage." in seite
    _nummer(_frage_ab(a))
    dritte = _frage_ab(a)
    assert dritte.status_code == 429
    # Die Vorabprüfung zählt nur die Seite: der Satz aus Abschnitt 5, ohne Zusatz.
    satz = ("Du hast heute schon 2 Fragen gestellt. Morgen geht es weiter – bis dahin helfen "
            "/hilfe und das Wiki.")
    assert satz in _klar(dritte.text)
    assert "Seite und Chat zusammen" not in dritte.text
    assert '<form method="post" action="/fragen"' not in dritte.text
    assert len(_fragen(a)) == 2
    # Am nächsten Berliner Tag geht es weiter.
    a.uhr.jetzt = datetime(2026, 3, 10, 23, 0, 0, tzinfo=timezone.utc)
    assert _rest(a) == 2


def test_mitglied_hat_die_grenze_der_mitglieder():
    a = _an(bremse_je_adresse=50)
    _schalter(a, tagesgrenze=1, tagesgrenze_mitglied=3)
    assert _rest(a) == 1
    a.quelle.eigen.lege("mitglieder_spiegel", {"spieler": SPIELER_A, "stufe": "foerderer",
                                               "bis": naiv(START + timedelta(days=5))})
    assert _rest(a) == 3
    for _ in range(3):
        _nummer(_frage_ab(a))
    assert _frage_ab(a).status_code == 429
    # Abgelaufen: wieder die gewöhnliche Grenze.
    a.quelle.eigen.schreibe("UPDATE mitglieder_spiegel SET bis = :b", {"b": naiv(START)})
    assert _rest(a) == 0


def test_vorgaben_ohne_zeile_sind_20_und_40():
    a = _an()
    assert _rest(a) == 20
    a.quelle.eigen.lege("mitglieder_spiegel", {"spieler": SPIELER_A, "stufe": "stifter",
                                               "bis": naiv(START + timedelta(days=5))})
    assert _rest(a) == 40
    _schalter(a, tagesgrenze="kaputt", tagesgrenze_mitglied="-3")
    assert _rest(a) == 40


def test_tagesbeginn_ist_berliner_mitternacht_auch_bei_zeitumstellung():
    sommer = datetime(2026, 3, 29, 12, 0, tzinfo=timezone.utc)       # Tag der Umstellung
    assert A.tagesbeginn(sommer, BERLIN) == datetime(2026, 3, 28, 23, 0)
    danach = datetime(2026, 3, 30, 10, 0, tzinfo=timezone.utc)
    assert A.tagesbeginn(danach, BERLIN) == datetime(2026, 3, 29, 22, 0)
    kurz_vor = datetime(2026, 3, 29, 21, 59, 59, tzinfo=timezone.utc)
    assert A.tagesbeginn(kurz_vor, BERLIN) == datetime(2026, 3, 28, 23, 0)
    # In UTC noch der 29., in Berlin schon der 30.: Es zählt der Berliner Tag.
    kurz_nach = datetime(2026, 3, 29, 22, 30, tzinfo=timezone.utc)
    assert A.tagesbeginn(kurz_nach, BERLIN) == datetime(2026, 3, 29, 22, 0)
    winter = datetime(2026, 12, 18, 23, 30, tzinfo=timezone.utc)
    assert A.tagesbeginn(winter, BERLIN) == datetime(2026, 12, 18, 23, 0)


# --- an, aus, Pause ------------------------------------------------------------------------------

def test_ohne_zeile_ist_die_auskunft_geschlossen():
    a = baue()
    verknuepfe(a, SPIELER_A)
    seite = a.client.get("/fragen")
    assert seite.status_code == 200
    assert "Die Auskunft ist gerade geschlossen." in seite.text
    assert '<form method="post" action="/fragen"' not in seite.text
    antwort = _frage_ab(a)
    assert antwort.status_code == 403
    assert "Die Auskunft ist gerade geschlossen." in antwort.text
    assert _fragen(a) == []
    # Ebenso "an" mit einem anderen Wert als 1.
    _schalter(a, an=0)
    assert _frage_ab(a).status_code == 403 and _fragen(a) == []


def test_pause_nimmt_keine_frage_an():
    a = _an()
    _schalter(a, pause=1)
    seite = a.client.get("/fragen").text
    assert "Die Auskunft macht für diesen Monat Pause." in seite
    assert '<form method="post" action="/fragen"' not in seite
    assert _frage_ab(a).status_code == 403 and _fragen(a) == []
    _schalter(a, pause=0)
    _nummer(_frage_ab(a))


def test_das_anlegen_prueft_schalter_und_grenze_selbst():
    """Schaltet der Manager zwischen Lesen und Schreiben ab, geht nichts mehr hinein: Der
    Anlegesatz prüft an, Pause und Tagesgrenze im selben Satz."""
    a = _an()
    werte = {"ich": SPIELER_A, "text": "x", "jetzt": naiv(START),
             "tagesbeginn": A.tagesbeginn(START, BERLIN), "grenze": 1}
    eigen = a.quelle.eigen
    assert eigen.schreibe(A.EIGEN_FRAGE_ANLEGEN, {**werte, "nummer": "KI-AAAAAAAA"}) == 1
    assert eigen.schreibe(A.EIGEN_FRAGE_ANLEGEN, {**werte, "nummer": "KI-AAAAAAAB"}) == 0
    werte["grenze"] = 5
    _schalter(a, pause=1)
    assert eigen.schreibe(A.EIGEN_FRAGE_ANLEGEN, {**werte, "nummer": "KI-AAAAAAAC"}) == 0
    _schalter(a, pause=0, an=0)
    assert eigen.schreibe(A.EIGEN_FRAGE_ANLEGEN, {**werte, "nummer": "KI-AAAAAAAD"}) == 0
    _schalter(a, an=1)
    assert eigen.schreibe(A.EIGEN_FRAGE_ANLEGEN, {**werte, "nummer": "KI-AAAAAAAE"}) == 1


def test_navigation_nennt_die_auskunft_nur_wenn_an_und_ohne_abfrage():
    a = baue()
    eintrag = '<a href="/fragen">Auskunft</a>'
    assert eintrag not in a.client.get("/").text
    _schalter(a, an=1)
    # Der Takt liest den Schalter und merkt ihn; zeige selbst fragt keine Datenbank.
    aufraeumen.merke_schalter(a.laufzeit)
    vorher = len(a.quelle.aufrufe)
    assert eintrag in a.client.get("/regeln").text
    assert len(a.quelle.aufrufe) == vorher
    _schalter(a, an=0)
    aufraeumen.merke_schalter(a.laufzeit)
    assert eintrag not in a.client.get("/regeln").text
    # Ein frisches Lesen auf /fragen (verknüpft, an der Quelle) frischt den Stand auf; der
    # Besucher liest über den Zwischenspeicher und merkt nichts.
    _schalter(a, an=1)
    a.client.get("/fragen")
    assert a.laufzeit.auskunft_an is False
    verknuepfe(a, SPIELER_A)
    a.client.get("/fragen")
    assert a.laufzeit.auskunft_an is True


def test_der_lebenslauf_liest_den_schalter_gleich_nach_dem_start():
    a = baue()
    _schalter(a, an=1)
    with a.client:
        from spielerseite.tests.test_sitzung import warte_bis
        assert warte_bis(lambda: a.laufzeit.auskunft_an)


# --- Escaping -----------------------------------------------------------------------------------

def test_frage_und_antwort_erscheinen_woertlich_nie_als_html_oder_minimessage():
    a = _an()
    frage = "<script>alert(1)</script> <click:run_command:/op>x</click> **fett**"
    nummer = _nummer(_frage_ab(a, frage))
    _antwort(a, nummer, antwort="Erst <b>dies</b>\n\n<red>rot</red> [Link](https://boese.probe)"
                                "\nDritte <a href=\"https://boese.probe\">Zeile</a>")
    seite = a.client.get("/fragen/" + nummer).text
    assert "<script>alert" not in seite and "<b>dies" not in seite and "<red>" not in seite
    assert "<a href=\"https://boese.probe\"" not in seite and "<strong>fett" not in seite
    for woertlich in ("&lt;script&gt;alert(1)&lt;/script&gt;",
                      "&lt;click:run_command:/op&gt;", "**fett**", "&lt;b&gt;dies&lt;/b&gt;",
                      "&lt;red&gt;rot&lt;/red&gt;", "[Link](https://boese.probe)"):
        assert woertlich in seite, woertlich
    # Drei Absätze, die Fußzeile der KI.
    antwortteil = seite.split('role="status">', 1)[1].split("</div>", 1)[0]
    assert antwortteil.count("<p>") == 3
    assert A.FUSSZEILE in html.unescape(seite)
    # Auch in "Meine Fragen" nur maskiert.
    liste = a.client.get("/fragen").text
    assert "<script>alert" not in liste and "&lt;script&gt;alert(1)" in liste


# --- Zustände und Wiki-Verweise ------------------------------------------------------------------

@pytest.mark.parametrize("zustand, satz", [
    ("fremd", "Ich beantworte nur Fragen zum Freimarkenbund: Regeln, Befehle, Orte, Wirtschaft."),
    ("abgelehnt", "Dazu kann ich nichts sagen."),
    ("tagesgrenze", "Du hast heute schon 20 Fragen gestellt (Seite und Chat zusammen)."),
    ("alle_grenze", "Heute sind schon sehr viele Fragen eingegangen."),
    ("pause", "Die Auskunft macht für diesen Monat Pause."),
    ("geschlossen", "Die Auskunft ist gerade geschlossen."),
    ("zu_lang", "Die Antwort wurde zu lang – frag bitte genauer."),
    ("stoerung", "Gerade keine Antwort möglich – versuch es später. Die Frage zählt nicht."),
    ("erfunden", "Gerade keine Antwort möglich – versuch es später. Die Frage zählt nicht."),
])
def test_jeder_zustand_hat_seinen_festen_satz_und_nie_den_modelltext(zustand, satz):
    a = _an()
    nummer = _nummer(_frage_ab(a))
    _antwort(a, nummer, zustand, antwort="MODELLTEXT", seiten="altfurt")
    seite = a.client.get("/fragen/" + nummer)
    assert seite.status_code == 200
    assert satz in _klar(seite.text)
    assert "MODELLTEXT" not in seite.text and 'href="/wiki/altfurt"' not in seite.text
    assert "http-equiv" not in seite.text


def test_wiki_verweise_nur_existierende_hoechstens_drei_jeder_einmal():
    a = _an()
    nummer = _nummer(_frage_ab(a))
    _antwort(a, nummer, antwort="Siehe Wiki.",
             seiten=" altfurt,gibtsnicht,../main,ALTFURT,altfurt,geld,https://boese.probe,"
                    "reisen,regeln")
    seite = a.client.get("/fragen/" + nummer).text
    assert re.findall(r'href="/wiki/([^"]+)"', seite.split("Mehr im Wiki")[1]) == [
        "altfurt", "geld", "reisen"]
    wiki = W.lade()
    for name in ("altfurt", "geld", "reisen"):
        assert wiki.seiten[name].titel in html.unescape(seite)
    assert "boese.probe" not in seite and "gibtsnicht" not in seite
    assert A.wiki_verweise("") == [] and A.wiki_verweise(None) == []


# --- Neuladen endet -------------------------------------------------------------------------------

def test_offene_frage_laedt_neu_bis_zur_geduld_dann_nicht_mehr():
    a = _an()
    nummer = _nummer(_frage_ab(a))
    refresh = '<meta http-equiv="refresh" content="3">'
    seite = a.client.get("/fragen/" + nummer)
    assert refresh in seite.text and "sucht eine Antwort" in seite.text
    assert seite.headers["cache-control"] == "private, no-store"
    a.uhr.vor(seconds=59)
    assert refresh in a.client.get("/fragen/" + nummer).text
    a.uhr.vor(seconds=1)
    spaet = a.client.get("/fragen/" + nummer).text
    assert "http-equiv" not in spaet
    assert "Das dauert länger – lade die Seite später neu." in html.unescape(spaet)
    # Kommt die Antwort, steht sie da - ohne Neuladen.
    _antwort(a, nummer, antwort="Durch das Tor im Norden.")
    fertig = a.client.get("/fragen/" + nummer).text
    assert "Durch das Tor im Norden." in fertig and "http-equiv" not in fertig
    # Keine andere Seite lädt sich neu.
    assert "http-equiv" not in a.client.get("/fragen").text


# --- Rechtstexte nur, wenn an -----------------------------------------------------------------

def _datenschutz(an: bool, **einstellungen) -> str:
    a = baue(**einstellungen)
    if an:
        _schalter(a, an=1)
    return a.client.get("/datenschutz").text


def test_datenschutz_nennt_die_auskunft_nur_wenn_sie_an_ist():
    aus, an = _datenschutz(False), _datenschutz(True)
    abschnitte_aus, abschnitte_an = _abschnitte(aus), _abschnitte(an)
    assert sorted(abschnitte_aus) == list(range(1, 16))
    assert sorted(abschnitte_an) == list(range(1, 17))
    for text in (aus, an):
        assert "PRUEFEN" not in text            # Prüfhinweise nur als Jinja-Kommentar
    assert "Anthropic" not in aus and "/fragen" not in aus.split("<main")[1]
    assert ("Außer beim Shop und bei den Mails zu Ihrem Konto gibt die Seite keine Daten an Dritte "
            "weiter.") in abschnitte_aus[9]
    assert "Stand: 24.12.2026" in _text(aus)
    # An: Abschnitt 16 mit allem, was Abschnitt 7 des Entwurfs verlangt.
    ki = abschnitte_an[16]
    assert ki.startswith("Fragen an die Auskunft (KI)")
    for satz in ("nur den Fragetext an die Anthropic, PBC (USA)",
                 "Auftragsverarbeiter nach Art. 28 DSGVO",
                 "Ihr Spielername, Ihre Minecraft-Kennung, Ihre IP-Adresse und Ihre Spieldaten "
                 "gehen nicht hinaus",
                 "schreiben Sie darum keine persönlichen Angaben hinein",
                 "Standardvertragsklauseln der EU (Art. 46 DSGVO)",
                 "Rechtsgrundlage ist Art. 6 Abs. 1 lit. f DSGVO",
                 "Die Seite löscht eine Frage 30 Tage nach der Frage",
                 "keine Entscheidung über Sie im Sinne von Art. 22 DSGVO",
                 "als Antwort einer KI gekennzeichnet",
                 "Die Administratoren des Servers können Fragen und Antworten"):
        assert satz in ki, satz
    assert ("Außer beim Shop, bei der Auskunft und bei den Mails zu Ihrem Konto gibt die Seite "
            "keine Daten an Dritte weiter.") in abschnitte_an[9]
    assert "Bei der Auskunft kommt Anthropic (USA) hinzu" in abschnitte_an[9]
    assert "Fragen an die Auskunft: wie in Abschnitt 16 beschrieben." in abschnitte_an[8]
    assert "Abschnitt 16" in abschnitte_an[2] and "Abschnitt 16" in abschnitte_an[10]
    assert "Stand: 24.12.2026" in _text(an) and "12.12.2026" not in an


def test_datenschutz_aus_ist_wort_fuer_wort_der_text_ohne_auskunft():
    """Ist die Auskunft aus, rendern beide Erklärungen genau, was sie ohne die neuen Zeilen
    rendern würden - gegen eine Abschrift der Vorlage, aus der jeder an-Zweig entfernt ist:
    Kein Zweig lässt bei "aus" Text oder Leerraum zurück. Dass der übrige Text der alte ist,
    halten die Sätze in test_datenschutz.py und test_vertrag.py fest."""
    from spielerseite import darstellung
    from spielerseite.seiten import allgemein
    a = baue()
    umgebung = a.laufzeit.vorlagen.env
    kontext = {"seitenname": a.einstellungen.seitenname, "impressum": "/impressum",
               "angemeldet": False, "pfad": "/datenschutz", "titel": "Datenschutz",
               "fehler": "", "adresse": a.einstellungen.adresse, "gast": False,
               "checkout": False,
               **allgemein.fristen(a.einstellungen)}
    for vorlage in ("datenschutz.html", "datenschutz_spielserver.html"):
        quelle = (darstellung.VORLAGEN / vorlage).read_text(encoding="utf-8")
        ohne = re.sub(r"\{% if auskunft_an %\}(?:(?!\{% if).)*?\{% else %\}(.*?)\{% endif %\}",
                      r"\1", quelle, flags=re.S)
        # Ein Zweig auf eigenen Zeilen nimmt seine Einrückung und den Zeilenumbruch mit -
        # so, wie lstrip_blocks und trim_blocks sie beim Rendern entfernen.
        ohne = re.sub(r"[ \t]*\{% if auskunft_an %\}(?:(?!\{% if).)*?\{% endif %\}\n?", "",
                      ohne, flags=re.S)
        assert "{% if auskunft_an" not in ohne, vorlage
        echt = umgebung.get_template(vorlage).render(**kontext, auskunft_an=False)
        assert umgebung.from_string(ohne).render(**kontext, auskunft_an=False) == echt, vorlage
        assert umgebung.from_string(ohne).render(**kontext, auskunft_an=True) != \
            umgebung.get_template(vorlage).render(**kontext, auskunft_an=True), vorlage


def test_spielserver_nennt_frage_nur_wenn_an():
    a = baue()
    aus = _klar(a.client.get("/datenschutz/spielserver").text)
    _schalter(a, an=1)
    # Die Erklärungen lesen den Schalter über den Zwischenspeicher: höchstens eine Frist alt.
    a.uhr.vor(seconds=60)
    an = _klar(a.client.get("/datenschutz/spielserver").text)
    assert "/frage" not in aus and "Anthropic, die den Text" not in aus
    assert "Stand: 12.12.2026" in aus and "19.12.2026" not in aus
    for satz in ("Außerdem beantwortet die Auskunft Fragen, die Sie im Spiel mit /frage stellen",
                 "Dorthin geht nur der Fragetext, ohne Ihren Namen, Ihre Kennung und Ihre "
                 "IP-Adresse",
                 "löscht sie nach 30 Tagen",
                 "Die Fragen an die Auskunft (Abschnitt 6) beruhen auf Art. 6 Abs. 1 lit. f DSGVO",
                 "Stand: 19.12.2026"):
        assert satz in an, satz
    assert "PRUEFEN" not in an


def test_die_30_tage_im_spielserver_text_sind_die_frist_des_plugins():
    """Die Spielserver-Erklärung nennt die Löschfrist der Fragen im Spiel - gelesen aus
    Kiauskunft.AUFBEWAHRUNG im Plugin, nicht aus der Seite."""
    from pathlib import Path
    quelle = (Path(__file__).resolve().parents[2] / "freimarken" / "paper" / "src" / "main"
              / "java" / "de" / "freimarken" / "paper" / "Kiauskunft.java")
    treffer = re.search(r"static final Duration AUFBEWAHRUNG = Duration\.ofDays\((\d+)\);",
                        quelle.read_text(encoding="utf-8"))
    assert treffer, "Kiauskunft.AUFBEWAHRUNG nicht gefunden"
    a = baue()
    _schalter(a, an=1)
    text = _klar(a.client.get("/datenschutz/spielserver").text)
    assert f"löscht sie nach {treffer.group(1)} Tagen" in text


def test_erklaerung_nennt_die_auskunft_auch_wenn_die_seite_nicht_fragt():
    """Nur der Chat an oder nach dem Abschalten noch Fragen gespeichert: Der Manager setzt
    "erklaerung", die Erklärungen nennen die Auskunft - die Seite selbst nimmt nichts an."""
    a = baue()
    _schalter(a, erklaerung=1)
    seite = a.client.get("/datenschutz").text
    assert sorted(_abschnitte(seite)) == list(range(1, 17))
    assert "Außerdem beantwortet die Auskunft Fragen, die Sie im Spiel mit /frage stellen" \
        in _klar(a.client.get("/datenschutz/spielserver").text)
    assert not A.lies_schalter(a.quelle).offen
    aufraeumen.merke_schalter(a.laufzeit)
    assert a.laufzeit.auskunft_erklaerung is True and a.laufzeit.auskunft_an is False
    assert '<a href="/fragen">Auskunft</a>' not in a.client.get("/regeln").text
    # "erklaerung" mit einem anderen Wert als 1 zählt nicht.
    b = baue()
    _schalter(b, erklaerung=2)
    assert sorted(_abschnitte(b.client.get("/datenschutz").text)) == list(range(1, 16))


def test_frist_im_text_kommt_aus_der_konstante(monkeypatch):
    monkeypatch.setattr(A, "AUFBEWAHRUNG", timedelta(days=77))
    text = _text(_datenschutz(True))
    assert "Die Seite löscht eine Frage 77 Tage nach der Frage" in text
    assert "30 Tage" not in text


def test_mit_auskunft_kommt_jede_zahl_aus_dem_kontext(monkeypatch):
    """Wie test_jede_zahl_im_text_kommt_aus_dem_kontext - mit eingeschalteter Auskunft."""
    monkeypatch.setattr(aufraeumen, "BREMSE_TAKT_SEKUNDEN", 180)
    monkeypatch.setattr(aufraeumen, "EIGEN_TAKT_SEKUNDEN", 1800)
    monkeypatch.setattr(A, "AUFBEWAHRUNG", timedelta(days=23))
    aus = _zahlen(_text(_datenschutz(False, bremse_fenster_sekunden=1260)))
    an = _zahlen(_text(_datenschutz(True, bremse_fenster_sekunden=1260)))
    assert an - aus == {23}


# --- Aufräumen nach der Frist -------------------------------------------------------------------

def test_aufraeumen_loescht_fragen_nach_30_tagen():
    a = baue()
    grenze = START - A.AUFBEWAHRUNG
    _frage_von(a, SPIELER_A, grenze - timedelta(milliseconds=1), "KI-ALT00001")
    _frage_von(a, SPIELER_B, grenze, "KI-GRENZE01")
    _frage_von(a, SPIELER_A, START, "KI-NEU00001")
    assert A.raeume_auf(a.quelle, a.uhr) == 1
    assert [z["nummer"] for z in _fragen(a)] == ["KI-GRENZE01", "KI-NEU00001"]
    a.uhr.vor(milliseconds=1)
    assert A.raeume_auf(a.quelle, a.uhr) == 1
    assert [z["nummer"] for z in _fragen(a)] == ["KI-NEU00001"]


def test_der_takt_raeumt_die_fragen_auf():
    a = baue()
    _frage_von(a, SPIELER_A, START - A.AUFBEWAHRUNG - timedelta(days=1), "KI-ALT00001")
    with a.client:
        from spielerseite.tests.test_sitzung import warte_bis
        assert warte_bis(lambda: a.quelle.geschrieben(A.EIGEN_ALTE_FRAGEN_LOESCHEN))
    assert _fragen(a) == []
    takt = (PAKET / "aufraeumen.py").read_text(encoding="utf-8")
    assert '_einmal("der Fragen an die Auskunft", fragen, im_faden=True)' in takt
    assert '_einmal("der Fragebremse", laufzeit.fragebremse.raeume_auf' in takt


# --- Wiki --------------------------------------------------------------------------------------

def test_wiki_nennt_die_auskunft_und_die_doppelten_fragen():
    wiki = W.lade()
    seite = wiki.seiten["auskunft"]
    for satz in ("/frage", "20 Fragen am Tag", "Seite und Chat zusammen",
                 "Förderer und Stifter haben 40 Fragen am Tag", "ohne Gewähr",
                 "keine persönlichen Angaben", "30 Tage", "Ist sie geschlossen, steht das"):
        assert satz in seite.klartext, satz
    assert "doppelt so viele Fragen" in wiki.seiten["mitgliedschaft"].klartext
