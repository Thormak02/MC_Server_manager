"""Profil, Meldungen, Namen, Maskierung und die Pflichtseiten."""
from __future__ import annotations

import html as htmllib
import re
from datetime import date, datetime, timedelta, timezone

import pytest

from spielerseite import meldungen as M
from spielerseite import namen as N
from spielerseite import profil as P
from spielerseite import verknuepfung as V
from spielerseite.datenbank import SATZ_NICHT_ERREICHBAR, DatenFehler
from spielerseite.sitzung import COOKIE
from spielerseite.tests.hilfen import (SPIELER_A, SPIELER_B, START, Attrappe, Uhr, baue,
                                       hinweise, naiv, verknuepfe)
from spielerseite.tests.probenbank import Probenbank

PROFILSAETZE = {N.SQL_NAME, P.SQL_DABEI_SEIT, P.SQL_SPIELZEIT, P.SQL_RANG, P.SQL_MARK,
                P.SQL_GOLDMARK, P.SQL_TAGESBONUS, P.SQL_BERUFE, P.SQL_BERUFSSTUFEN, P.SQL_PARZELLEN,
                P.SQL_FREISTAEDTE, P.SQL_GRUNDSTUECKE, P.SQL_INSELN, P.SQL_WAPPEN,
                P.SQL_HAUS, P.SQL_GEDENKEN, P.SQL_STIFTERTAFEL, P.SQL_EHE, P.SQL_FERTIGKEITEN,
                P.SQL_FERTIGKEIT_KURVE}
LISTENSAETZE = {P.SQL_BERUFE, P.SQL_BERUFSSTUFEN, P.SQL_PARZELLEN, P.SQL_FREISTAEDTE, P.SQL_GRUNDSTUECKE,
                P.SQL_INSELN, P.SQL_HAUS, P.SQL_GEDENKEN, P.SQL_FERTIGKEITEN}


def _tafel(html: str, titel: str) -> str:
    """Der Inhalt der Kennzahl-Tafel mit dieser Überschrift."""
    treffer = re.search(r"<h2>" + re.escape(titel) + r"</h2>(.*?)</article>", html, re.S)
    assert treffer, titel
    return " ".join(treffer.group(1).split())


def _profil(a, **antworten) -> str:
    for sql, zeilen in antworten.items():
        a.quelle.spiel[getattr(P, sql) if hasattr(P, sql) else getattr(N, sql)] = zeilen
    antwort = a.client.get("/profil")
    assert antwort.status_code == 200, antwort.text
    return antwort.text


# --- ohne Sitzung -------------------------------------------------------------------

@pytest.mark.parametrize("pfad", ["/profil", "/meldungen"])
def test_ohne_sitzung_geht_es_zur_anmeldung(pfad):
    a = baue()
    antwort = a.client.get(pfad)
    assert antwort.status_code == 303
    assert antwort.headers["location"] == "/anmelden?weiter=" + pfad
    assert a.quelle.aufrufe == []


# --- nur die eigenen Daten ------------------------------------------------------------

def test_profil_fragt_nur_nach_der_kennung_der_sitzung():
    a = baue()
    client_a = a.client
    client_b = a.neuer_client("10.0.0.2")
    verknuepfe(a, SPIELER_A, client=client_a)
    verknuepfe(a, SPIELER_B, client=client_b, code="WXYZ-6789")

    for client, ich in ((client_a, SPIELER_A), (client_b, SPIELER_B)):
        vorher = len(a.quelle.aufrufe)
        # Ein Kennungsparameter in der Adresse ändert nichts.
        andere = SPIELER_B if ich == SPIELER_A else SPIELER_A
        assert client.get("/profil", params={"spieler": andere, "ich": andere}).status_code == 200
        fragen = [z for z in a.quelle.aufrufe[vorher:] if z[0] == "frage"]
        assert {z[1] for z in fragen} == PROFILSAETZE
        assert len(fragen) == len(PROFILSAETZE)
        for _, sql, werte, _ in fragen:
            if sql == P.SQL_FERTIGKEIT_KURVE:
                # 42j-n: EINE Zeile fuer alle, ohne Kennung - also auch keine fremde.
                assert werte == {}, sql
                continue
            assert werte["ich"] == ich, sql
            assert andere not in werte.values()


def test_meldungen_fragen_nur_nach_der_kennung_der_sitzung():
    a = baue()
    verknuepfe(a, SPIELER_A)
    assert a.client.get("/meldungen", params={"melder": SPIELER_B}).status_code == 200
    [aufruf] = a.quelle.gefragt(M.SQL_MELDUNGEN)
    assert aufruf[2]["ich"] == SPIELER_A
    # Dieselbe Zahl im LIMIT und in der Lesefunktion.
    assert aufruf[2]["grenze"] == aufruf[3] == M.GRENZE + 1


# --- nur die eigenen Zeilen: dieselben Sätze gegen die Probenbank -------------------------
#
# Die Proben oben sehen nur, dass ``:ich`` die Kennung der Sitzung trägt. Ob ``WHERE
# spieler = :ich`` die Zeilen auch wirklich auswählt, sieht nur echtes SQL. Darum hier Zeilen
# ZWEIER Spieler in jeder Tabelle, die das Profil liest - die des anderen jeweils ZUERST
# eingefügt: Ein Satz, der seine Bedingung verliert (oder umdreht), gäbe mit grenze=1 dessen
# Zeile zurück bzw. zeigte sie in der Liste mit.
#
# Das gilt auch für die zwei Tabellen ohne Spalte ``spieler``: Eine Zeile von ``wolkeninsel``
# und ``wolke_herausforderung`` gehört über ihre Insel einem Spieler, und die Punkte und die
# Stufe der fremden Wolke hält allein die Bedingung auf ``p.id`` fern - im Join und in der
# Unterabfrage. Dazu hat A einen ABGELEGTEN Beruf vor dem aktiven, den ``zustand = 'aktiv'``
# auslassen muss. Welche Tabellen das Profil liest, nimmt die Probe aus den Sätzen selbst.

# Gehört die Stadt, in der B ein Grundstück hat. So kommt ihr Name nur über den Satz der
# Grundstücke auf die Seite, nicht über den der Freistädte.
SPIELER_C = "33333333-cccc-4ccc-8ccc-333333333333"


PNG = bytes([0x89]) + b"PNG" + bytes([13, 10, 26, 10])


def _utc(*teile: int) -> datetime:
    """Ein Zeitpunkt in UTC, so wie die Spalte ihn führt (naiv)."""
    return naiv(datetime(*teile, tzinfo=timezone.utc))


def _text(html: str) -> str:
    return " ".join(htmllib.unescape(re.sub(r"<[^>]+>", " ", html)).split())


def _eintraege(teil: str) -> list[str]:
    return [_text(z) for z in re.findall(r"<li>(.*?)</li>", teil, re.S)]


def _tabellenzeilen(teil: str) -> list[list[str]]:
    koerper = teil.split("<tbody>")[1].split("</tbody>")[0]
    return [[_text(z) for z in re.findall(r"<td>(.*?)</td>", zeile, re.S)]
            for zeile in re.findall(r"<tr>(.*?)</tr>", koerper, re.S)]


def _zwei_spieler() -> Probenbank:
    bank = Probenbank()
    a, b = SPIELER_A, SPIELER_B
    heute = date(2026, 3, 10)                     # START (14:30 UTC) in Berlin
    bank.lege("spielernamen", {"spieler": b, "name": "Fremdling"},
              {"spieler": a, "name": "Thormak"})
    bank.lege("spielzeit",
              {"spieler": b, "tag": heute, "sekunden": 36000, "taetig_sekunden": 30000},
              {"spieler": b, "tag": date(2025, 6, 1), "sekunden": 3600, "taetig_sekunden": 0},
              {"spieler": a, "tag": heute, "sekunden": 1800, "taetig_sekunden": 600},
              {"spieler": a, "tag": date(2026, 1, 5), "sekunden": 5460, "taetig_sekunden": 3000})
    bank.lege("anmeldungen", {"spieler": b, "angenommen_am": _utc(2025, 5, 1, 12)},
              {"spieler": a, "angenommen_am": _utc(2026, 2, 1, 12)})
    bank.lege("raenge", {"spieler": b, "rang": "siedler", "erreicht_am": _utc(2026, 1, 1, 9)},
              {"spieler": a, "rang": "buerger", "erreicht_am": _utc(2026, 2, 1, 9)})
    bank.lege("kassen", {"spieler": b, "mark": 9876543}, {"spieler": a, "mark": 1234})
    bank.lege("goldkassen", {"spieler": b, "goldmark": 777}, {"spieler": a, "goldmark": 5})
    bank.lege("tagesbonus",
              {"spieler": b, "serie": 50, "laengste_serie": 60, "letzter_tag": date(2026, 3, 1)},
              {"spieler": a, "serie": 3, "laengste_serie": 4, "letzter_tag": date(2026, 3, 9)})
    bank.lege("berufe",
              {"spieler": b, "beruf": "jaeger", "zustand": "aktiv",
               "geaendert_am": _utc(2026, 1, 1, 12)},
              {"spieler": a, "beruf": "bauer", "zustand": "abgelegt",
               "geaendert_am": _utc(2025, 12, 1, 12)},
              {"spieler": a, "beruf": "angler", "zustand": "aktiv",
               "geaendert_am": _utc(2026, 1, 2, 12)})
    bank.lege("berufsstufen",
              {"spieler": b, "beruf": "jaeger", "stufe": 3},
              {"spieler": a, "beruf": "angler", "stufe": 2},
              {"spieler": a, "beruf": "koch", "stufe": 1})
    bank.lege("parzellen",
              {"id": 11, "art": "parzelle", "welt": "markstadt", "x": 7, "z": 8,
               "eigentuemer": b, "erworben_am": _utc(2026, 1, 1, 12)},
              {"id": 10, "art": "parzelle", "welt": "markstadt", "x": 1, "z": 2,
               "eigentuemer": a, "erworben_am": _utc(2026, 1, 3, 12)},
              {"id": 21, "art": "freistadt", "welt": "freistaedte", "name": "Fremdheim",
               "zustand": "aktiv", "eigentuemer": b, "erworben_am": _utc(2026, 1, 1, 12)},
              {"id": 20, "art": "freistadt", "welt": "freistaedte", "name": "Eichhafen",
               "zustand": "aktiv", "eigentuemer": a, "erworben_am": _utc(2026, 1, 4, 12)},
              {"id": 22, "art": "freistadt", "welt": "freistaedte", "name": "Grenzhof",
               "zustand": "aktiv", "eigentuemer": SPIELER_C, "erworben_am": _utc(2026, 1, 1, 12)},
              {"id": 31, "art": "werder", "welt": "hafenwerder", "eigentuemer": b,
               "erworben_am": _utc(2026, 1, 1, 12)},
              {"id": 32, "art": "wolke", "welt": "wolkenwerder", "eigentuemer": b,
               "erworben_am": _utc(2025, 11, 2, 12)},
              {"id": 30, "art": "wolke", "welt": "wolkenwerder", "eigentuemer": a,
               "erworben_am": _utc(2026, 1, 6, 12)})
    bank.lege("grundstuecke",
              {"id": 2, "stadt_id": 22, "eigentuemer": b, "welt": "freistaedte", "von_x": 0,
               "von_z": 0, "bis_x": 0, "bis_z": 0, "erworben_am": _utc(2026, 1, 1, 12)},
              {"id": 1, "stadt_id": 20, "eigentuemer": a, "welt": "freistaedte", "von_x": 0,
               "von_z": 0, "bis_x": 1, "bis_z": 2, "erworben_am": _utc(2026, 1, 7, 12)})
    bank.lege("wolkeninsel", {"parzelle_id": 32, "punkte": 9999},
              {"parzelle_id": 30, "punkte": 1500})
    bank.lege("wolke_herausforderung", {"parzelle_id": 32}, {"parzelle_id": 32},
              {"parzelle_id": 32}, {"parzelle_id": 30}, {"parzelle_id": 30})
    bank.lege("wappen", {"traeger": b, "bild": PNG + b"B", "geaendert": _utc(2026, 1, 1, 9)},
              {"traeger": a, "bild": PNG + b"A", "geaendert": _utc(2026, 2, 1, 9)})
    # Teil 5/6 P2: Haus, Gestiftetes, Zustimmung zur Stiftertafel - je die fremde Zeile zuerst.
    bank.lege("hausmiete",
              {"haus": "muehlenhof", "mieter": b, "schildtext": "Fremdes Schild", "miete": 999,
               "bezahlt_bis": date(2026, 4, 1), "ausfaelle": 0, "gekuendigt": False,
               "gemietet_am": _utc(2025, 10, 1, 12)},
              {"haus": "gerberhaus", "mieter": a, "schildtext": "Thormaks Stube", "miete": 120,
               "bezahlt_bis": date(2026, 3, 16), "ausfaelle": 1, "gekuendigt": False,
               "gemietet_am": _utc(2026, 2, 3, 12)})
    bank.lege("gedenken",
              {"id": 1, "art": "tafel", "stifter": b, "vorlage": None, "text": "Fremde Tafel",
               "zustand": "steht", "entschieden": _utc(2026, 1, 1, 12)},
              {"id": 2, "art": "statue", "stifter": a, "vorlage": "wilhelm",
               "text": "Dem Fischer", "zustand": "steht", "entschieden": _utc(2026, 2, 5, 12)},
              {"id": 3, "art": "tafel", "stifter": a, "vorlage": None,
               "text": "Abgelehnter Antrag", "zustand": "abgelehnt",
               "entschieden": _utc(2026, 2, 6, 12)},
              {"id": 4, "art": "tafel", "stifter": a, "vorlage": None,
               "text": "Wartender Antrag", "zustand": "beantragt", "entschieden": None})
    bank.lege("mitglied_einstellung", {"spieler": b, "tafel": True},
              {"spieler": a, "tafel": False})
    # 41c: Ehe und Fertigkeiten. A trägt VOR seiner Ehe den Scheidungsvermerk (vermerk = 1,
    # Partner B): Verlöre der Satz "vermerk = 0", stünde mit grenze=1 "Fremdling" im Kopf.
    bank.lege("spielernamen", {"spieler": SPIELER_C, "name": "Gerda"})
    bank.lege("ehe",
              {"spieler": b, "vermerk": 0, "partner": SPIELER_C, "seit": _utc(2025, 7, 7, 12)},
              {"spieler": a, "vermerk": 1, "partner": b, "seit": _utc(2026, 1, 9, 12)},
              {"spieler": a, "vermerk": 0, "partner": SPIELER_C, "seit": _utc(2026, 2, 14, 12)})
    # Angler 250 = genau Stufe 2 der Kurve 100/50, Koch 99 = knapp unter Stufe 1;
    # Schmied 0 hat keine Erfahrung und erscheint nicht. 42j-n: die Kurve schreibt das Plugin.
    bank.lege("fertigkeit_kurve", {"id": 1, "basis": 100, "zuwachs": 50, "hoechststufe": 100})
    bank.lege("fertigkeiten", {"spieler": b, "beruf": "jaeger", "erfahrung": 66250},
              {"spieler": a, "beruf": "koch", "erfahrung": 99},
              {"spieler": a, "beruf": "angler", "erfahrung": 250},
              {"spieler": a, "beruf": "schmied", "erfahrung": 0})
    return bank


@pytest.mark.parametrize("stoerung", ["ohne Zeile", "nicht lesbar", "ungueltig"])
def test_42j_n_ohne_kurve_nur_die_erfahrung(stoerung):
    # 42j-n: Die Stufe kommt aus fertigkeit_kurve. Fehlt die Zeile, ist sie nicht lesbar
    # (GRANT noch nicht gelaufen) oder ausserhalb der Plugin-Grenzen, steht nur die Erfahrung -
    # und der Abschnitt gilt NICHT als "nicht lesbar".
    bank = _zwei_spieler()
    if stoerung == "ohne Zeile":
        bank._db.execute("DELETE FROM fertigkeit_kurve")
    elif stoerung == "nicht lesbar":
        bank.fehler[P.SQL_FERTIGKEIT_KURVE] = DatenFehler(SATZ_NICHT_ERREICHBAR, "Probe")
    else:
        bank._db.execute("UPDATE fertigkeit_kurve SET hoechststufe = 1001")
    a = baue(quelle=bank, rangnamen={"buerger": "Bürger"})
    verknuepfe(a, SPIELER_A)
    antwort = a.client.get("/profil")
    assert antwort.status_code == 200
    berufe = _eintraege(antwort.text.split("<h2>Berufe</h2>")[1].split("</section>")[0])
    assert berufe[-2:] == ["Angler: 250 Erfahrung", "Koch: 99 Erfahrung"]
    assert "Fertigkeiten sind gerade nicht lesbar" not in antwort.text


def test_42j_n_fertigkeitsstufe_rechnet_wie_das_plugin():
    # Wie Fertigkeitswerte.stufe: Stufe 1 ab 100, Stufe 2 ab 250 (100 + 150), Stufe 3 ab 450.
    kurve = (100, 50, 100)
    assert [P.fertigkeitsstufe(kurve, x) for x in (0, 99, 100, 249, 250, 449, 450)] == \
        [0, 0, 1, 1, 2, 2, 3]
    assert P.fertigkeitsstufe(kurve, 10 ** 12) == 100
    # Eine andere Kurve gilt sofort - kein zweiter Ort, der nachgezogen werden muesste.
    assert P.fertigkeitsstufe((7, 0, 3), 20) == 2
    assert P.fertigkeitsstufe((7, 0, 3), 10 ** 6) == 3
    assert P.fertigkeitsstufe(None, 10 ** 6) is None


def test_profil_zeigt_nur_die_eigenen_zeilen_der_bank():
    # Die Zusage oben, aus den Sätzen gelesen: Jede Tabelle, die ein Profilsatz nennt, trägt
    # Zeilen von A UND von B, die erste von B. Liest das Profil eine Tabelle mehr, wird es hier
    # rot, bis sie belegt ist.
    belegt = _zwei_spieler()
    genannt = {t for t in belegt.tabellen for satz in PROFILSAETZE
               if re.search(r"\b" + t + r"\b", satz)}
    assert genannt == {"spielernamen", "spielzeit", "anmeldungen", "raenge", "kassen",
                       "goldkassen", "tagesbonus", "berufe", "berufsstufen", "parzellen", "grundstuecke",
                       "wolkeninsel", "wolke_herausforderung", "wappen", "hausmiete",
                       "gedenken", "mitglied_einstellung", "ehe", "fertigkeiten",
                       "fertigkeit_kurve"}
    # fertigkeit_kurve ist EINE Zeile fuer alle (die Einstellung des Plugins), ohne Besitzer.
    for tabelle in sorted(genannt - {"fertigkeit_kurve"}):
        spalten = belegt.tabellen[tabelle]
        besitzspalten = ("spieler", "eigentuemer", "traeger", "mieter", "stifter")
        if any(s in spalten for s in besitzspalten):
            wer = next(s for s in besitzspalten if s in spalten)
            satz = "SELECT " + wer + " AS wer FROM " + tabelle + " ORDER BY rowid"
        else:
            assert "parzelle_id" in spalten, tabelle + ": Wem gehört eine Zeile?"
            satz = ("SELECT p.eigentuemer AS wer FROM " + tabelle + " x LEFT JOIN parzellen p "
                    "ON p.id = x.parzelle_id ORDER BY x.rowid")
        besitzer = [z["wer"] for z in belegt.frage(satz, grenze=1000)]
        assert besitzer[:1] == [SPIELER_B] and SPIELER_A in besitzer, (tabelle, besitzer)

    a = baue(quelle=_zwei_spieler(), rangnamen={"buerger": "Bürger"})
    verknuepfe(a, SPIELER_A)
    antwort = a.client.get("/profil")
    assert antwort.status_code == 200
    seite = antwort.text
    # Berufsstufen: nur die eigenen; Koch hat keinen aktiven Beruf, seine Stufe ruht.
    assert "Angler: Meister" in seite and "Koch: Geselle" in seite
    assert "ruht, der Beruf ist abgelegt" in seite and "Altmeister" not in seite
    # Jeder Satz der Seite lief einmal gegen die Bank - keiner fehlt in diesem Aufbau.
    assert {z[1] for z in a.quelle.gefragt()} == PROFILSAETZE | {V.SQL_CODE_PRUEFEN}
    freistaedte = seite.split("<h3>Deine Freistädte</h3>")[1].split("</ul>")[0]
    grundstuecke = seite.split("<h3>Deine Grundstücke</h3>")[1].split("</table>")[0]
    ist = {
        "Name": re.search(r"<h1>(.*?)</h1>", seite).group(1),
        "Kopf": _text(seite.split('<section class="profilkopf">')[1].split("·")[0]),
        "Rang": _text(_tafel(seite, "Rang")),
        "Spielzeit": _text(_tafel(seite, "Spielzeit")),
        "Heute": _text(_tafel(seite, "Heute")),
        "Mark": _text(_tafel(seite, "Mark")),
        "Goldmark": _text(_tafel(seite, "Goldmark")),
        "Tagesbonus": _text(_tafel(seite, "Tagesbonus")),
        "Berufe": _eintraege(seite.split("<h2>Berufe</h2>")[1].split("</section>")[0]),
        "Parzellen": _tabellenzeilen(seite.split("<h2>Parzellen</h2>")[1]),
        "Freistädte": _eintraege(freistaedte),
        "Grundstücke": _tabellenzeilen(grundstuecke),
        "Inseln": _tabellenzeilen(seite.split("<h2>Inseln</h2>")[1]),
        "Haus": _tabellenzeilen(seite.split("<h2>Haus</h2>")[1]),
        "Gestiftet": _eintraege(seite.split("<h2>Gestiftet</h2>")[1].split("</section>")[0]),
    }
    assert ist == {
        "Name": "Thormak",
        "Kopf": "Thormak Dabei seit 05.01.2026",
        "Rang": "Bürger seit 01.02.2026, 10:00 Uhr",
        "Spielzeit": "2 Std. 1 Min. davon aktiv 1 Std.",
        "Heute": "30 Min. davon aktiv 10 Min.",
        "Mark": "1.234 Mark",
        "Goldmark": "5 Goldmark",
        "Tagesbonus": "3 Tage Serie bis zum 09.03.2026, die längste 4 Tage. Ob sie heute "
                      "weiterläuft, zeigt /mark im Spiel.",
        "Berufe": ["Angler seit 02.01.2026", "Angler: Meister",
                   "Koch: Geselle (ruht, der Beruf ist abgelegt)",
                   "Angler: Stufe 2 (250 Erfahrung)", "Koch: Stufe 0 (99 Erfahrung)"],
        "Parzellen": [["markstadt", "Parzelle", "1/2", "03.01.2026"]],
        "Freistädte": ["Eichhafen gegründet 04.01.2026"],
        "Grundstücke": [["Eichhafen", "6 Zellen", "07.01.2026"]],
        "Inseln": [["Wolkenwerder", "2", "1.500", "06.01.2026"]],
        "Haus": [["Gerberhaus – Schild: Thormaks Stube · gesperrt: 1 Woche Miete offen",
                  "120 Mark", "16.03.2026", "03.02.2026"]],
        "Gestiftet": ["Statue (Wilhelm): Dem Fischer seit 05.02.2026"],
    }
    assert "Verheiratet mit Gerda seit 14.02.2026" in _text(seite)
    text = _text(seite)
    for fremd in ("Schmied", "66.250", "07.07.2025", "09.01.2026", "Fremdling", "Fremdheim", "Grenzhof", "Jaeger", "Siedler", "Hafenwerder",
                  "9.876.543", "777", "7/8", "01.05.2025", "01.06.2025", "9.999", "02.11.2025",
                  "Bauer", "01.12.2025", "Muehlenhof", "Fremdes Schild", "999", "Fremde Tafel",
                  "Abgelehnter Antrag", "Wartender Antrag", "Stiftertafel"):
        assert fremd not in text, fremd


def test_meldungen_zeigen_nur_die_eigenen_zeilen_der_bank():
    bank = Probenbank()
    # Die fremde Meldung ist die neuere und liegt zuerst in der Tabelle.
    bank.lege("meldungen",
              {"nummer": 1, "melder": SPIELER_B, "grund": "Fremde Sache", "stand": "OFFEN",
               "vermerk": "", "gemeldet_am": naiv(START - timedelta(days=1))},
              {"nummer": 2, "melder": SPIELER_A, "grund": "Eigene Sache", "stand": "OFFEN",
               "vermerk": "", "gemeldet_am": naiv(START - timedelta(days=2))})
    a = baue(quelle=bank)
    verknuepfe(a, SPIELER_A)
    antwort = a.client.get("/meldungen")
    assert antwort.status_code == 200
    text = _text(antwort.text)
    assert "Eigene Sache" in text and "Fremde Sache" not in text


def test_meldungsseite_schreibt_nichts_ins_spielschema():
    a = baue()
    verknuepfe(a, SPIELER_A)
    a.quelle.spiel[M.SQL_MELDUNGEN] = [{"nummer": 1, "grund": "x", "stand": "OFFEN",
                                        "vermerk": "", "gemeldet_am": naiv(START),
                                        "erledigt_am": None}]
    vorher = len(a.quelle.aufrufe)
    a.client.get("/meldungen")
    neu = a.quelle.aufrufe[vorher:]
    # Nur die Sitzungspflege im EIGENEN Schema schreibt; ins Spielschema nur SELECT.
    assert all(z[1].startswith("SELECT ") for z in neu if z[0] == "frage")
    assert {z[0] for z in neu} <= {"frage", "frage_eigen", "schreibe_eigen"}
    assert all("meldungen" not in z[1] for z in neu if z[0] == "schreibe_eigen")


# --- Inhalt des Profils ---------------------------------------------------------------

def test_profil_zeigt_name_rang_und_konten():
    a = baue(unterste_stufe="Neuling")
    verknuepfe(a, SPIELER_A)
    html = _profil(a,
                   SQL_NAME=[{"name": "Thormak"}],
                   SQL_DABEI_SEIT=[{"angenommen_am": datetime(2026, 1, 5, 12, 0)}],
                   SQL_SPIELZEIT=[{"heute": 1800, "gesamt": 7260, "taetig_heute": 600,
                                   "taetig_gesamt": 3600}],
                   SQL_MARK=[{"mark": 1234567}])
    assert "<h1>Thormak</h1>" in html
    assert "Dabei seit 05.01.2026" in html
    assert _tafel(html, "Rang").startswith('<p class="wert">Neuling</p>')
    assert "2 Std. 1 Min." in _tafel(html, "Spielzeit")
    assert "davon aktiv 1 Std." in _tafel(html, "Spielzeit")
    assert "30 Min." in _tafel(html, "Heute")
    assert "1.234.567" in _tafel(html, "Mark")
    assert "keins" in _tafel(html, "Goldmark")


@pytest.mark.parametrize("schluessel, wort", [("siedler", "Siedler"), ("buerger", "Bürger")])
def test_rang_mit_zeile(schluessel, wort):
    a = baue(rangnamen={"buerger": "Bürger"})
    verknuepfe(a, SPIELER_A)
    html = _profil(a, SQL_RANG=[{"rang": schluessel,
                                 "erreicht_am": datetime(2026, 2, 1, 9, 0)}])
    tafel = _tafel(html, "Rang")
    assert '<p class="wert">' + wort + "</p>" in tafel
    # 09:00 UTC ist im Februar 10:00 in Berlin.
    assert "seit 01.02.2026, 10:00 Uhr" in tafel


def test_mark_und_goldmark_getrennt_und_kein_goldkonto_ist_keins():
    a = baue()
    verknuepfe(a, SPIELER_A)
    html = _profil(a, SQL_MARK=[{"mark": 1000}], SQL_GOLDMARK=[{"goldmark": 5}])
    assert "1.000" in _tafel(html, "Mark") and "5 <span" in _tafel(html, "Goldmark")
    assert "1.005" not in html

    # Gleicher Aufbau, nur die Goldkasse anders: keine Zeile ist "keins", 0 ist 0.
    for zeilen, erwartet in (([], "keins"), ([{"goldmark": 0}], "0 <span")):
        a = baue()
        verknuepfe(a, SPIELER_A)
        html = _profil(a, SQL_MARK=[{"mark": 1000}], SQL_GOLDMARK=zeilen)
        assert erwartet in _tafel(html, "Goldmark")


def test_heute_ist_das_ortsdatum_der_eingestellten_zone():
    # 23:30 UTC am 10.03. ist in Berlin (MEZ) schon der 11.03. - nur die Zone ist anders.
    spaet = datetime(2026, 3, 10, 23, 30, tzinfo=timezone.utc)
    for zone, erwartet in (("Europe/Berlin", date(2026, 3, 11)), ("UTC", date(2026, 3, 10))):
        a = baue(uhr=Uhr(spaet), zeitzone=zone)
        verknuepfe(a, SPIELER_A)
        a.client.get("/profil")
        [aufruf] = a.quelle.gefragt(P.SQL_SPIELZEIT)
        assert aufruf[2]["heute"] == erwartet, zone


def test_jede_liste_traegt_dieselbe_grenze_im_limit_und_in_der_lesefunktion():
    a = baue()
    verknuepfe(a, SPIELER_A)
    a.client.get("/profil")
    listen = [z for z in a.quelle.gefragt() if z[1] in LISTENSAETZE]
    assert {z[1] for z in listen} == LISTENSAETZE
    for _, sql, werte, grenze in listen:
        assert "LIMIT :grenze" in sql
        assert werte["grenze"] == grenze == P.LISTE + 1


def test_volle_liste_wird_als_gekuerzt_gemeldet(monkeypatch):
    monkeypatch.setattr(P, "LISTE", 2)
    a = baue()
    verknuepfe(a, SPIELER_A)
    berufe = [{"beruf": b, "geaendert_am": datetime(2026, 1, 1)} for b in ("angler", "bauer", "jaeger")]
    html = _profil(a, SQL_BERUFE=berufe)
    assert "Angler" in html and "Bauer" in html and "Jaeger" not in html
    assert "Gekürzt auf die ersten Einträge: Berufe." in html
    # Gegenrichtung: genau LISTE Zeilen sind nicht gekürzt.
    a = baue()
    verknuepfe(a, SPIELER_A)
    assert "Gekürzt" not in _profil(a, SQL_BERUFE=berufe[:2])


def test_kinder_einer_gruppe_zaehlen_zur_gruppe():
    a = baue()
    verknuepfe(a, SPIELER_A)
    zeit = datetime(2026, 1, 1)
    html = _profil(a, SQL_PARZELLEN=[
        {"id": 10, "welt": "markstadt", "x": None, "z": None, "art": "gruppe",
         "eltern_id": None, "name": None, "erworben_am": zeit},
        {"id": 11, "welt": "markstadt", "x": 1, "z": 2, "art": "parzelle",
         "eltern_id": 10, "name": None, "erworben_am": zeit},
        {"id": 12, "welt": "markstadt", "x": 1, "z": 3, "art": "parzelle",
         "eltern_id": 10, "name": None, "erworben_am": zeit},
        {"id": 13, "welt": "markstadt", "x": 5, "z": 6, "art": "parzelle",
         "eltern_id": None, "name": None, "erworben_am": zeit},
    ])
    assert "Gruppe aus 2 Feldern" in html
    assert html.count("<td>Parzelle</td>") == 1
    assert "<td>5/6</td>" in html and "<td>1/2</td>" not in html


def test_inseln_mit_stufe_und_punkten_nur_fuer_wolkenwerder():
    a = baue()
    verknuepfe(a, SPIELER_A)
    zeit = datetime(2026, 1, 1)
    html = _profil(a, SQL_INSELN=[
        {"id": 1, "art": "wolke", "welt": "wolkenwerder", "name": None, "erworben_am": zeit,
         "punkte": 1500, "stufe": 3},
        {"id": 2, "art": "werder", "welt": "hafenwerder", "name": None, "erworben_am": zeit,
         "punkte": None, "stufe": 0},
    ])
    zeilen = re.findall(r"<tr>(.*?)</tr>", html.split("<h2>Inseln</h2>")[1], re.S)
    wolke = " ".join(zeilen[1].split())
    werder = " ".join(zeilen[2].split())
    assert "Wolkenwerder" in wolke and "<td>3</td>" in wolke and "<td>1.500</td>" in wolke
    assert "Hafenwerder" in werder and werder.count("<td>–</td>") == 2


def test_grundstueck_mit_stadtname():
    a = baue()
    verknuepfe(a, SPIELER_A)
    html = _profil(a, SQL_GRUNDSTUECKE=[
        {"id": 7, "welt": "freistaedte", "von_x": 0, "von_z": 0, "bis_x": 1, "bis_z": 2,
         "erworben_am": datetime(2026, 1, 1), "stadt_id": 4, "stadt": "Neuhafen"}])
    assert "<td>Neuhafen</td><td>6 Zellen</td>" in html


def test_name_faellt_auf_die_ersten_acht_zeichen_zurueck():
    a = baue()
    verknuepfe(a, SPIELER_A)
    html = _profil(a, SQL_NAME=[])
    assert "<h1>" + SPIELER_A[:8] + "</h1>" in html


def test_spielername_mit_script_erscheint_maskiert():
    a = baue()
    verknuepfe(a, SPIELER_A)
    html = _profil(a, SQL_NAME=[{"name": "<script>alert(1)</script>"}])
    assert "&lt;script&gt;alert(1)&lt;/script&gt;" in html
    assert "<script>alert" not in html


def test_meldegrund_erscheint_maskiert_und_stand_als_wort():
    a = baue()
    verknuepfe(a, SPIELER_A)
    a.quelle.spiel[M.SQL_MELDUNGEN] = [
        {"nummer": 4, "grund": "<b>Griefing</b>", "stand": "IN_ARBEIT",
         "vermerk": "<i>schaue ich mir an</i>", "gemeldet_am": naiv(START), "erledigt_am": None}]
    html = a.client.get("/meldungen").text
    assert "&lt;b&gt;Griefing&lt;/b&gt;" in html and "<b>Griefing" not in html
    assert "&lt;i&gt;schaue" in html
    assert ">in Arbeit<" in html


def test_volle_meldungsliste_wird_als_gekuerzt_gemeldet(monkeypatch):
    monkeypatch.setattr(M, "GRENZE", 2)
    a = baue()
    verknuepfe(a, SPIELER_A)
    a.quelle.spiel[M.SQL_MELDUNGEN] = [
        {"nummer": n, "grund": "g" + str(n), "stand": "OFFEN", "vermerk": "",
         "gemeldet_am": naiv(START), "erledigt_am": None} for n in (3, 2, 1)]
    html = a.client.get("/meldungen").text
    assert "Gezeigt sind die neuesten 2 Meldungen." in html
    assert "g3" in html and "g2" in html and "g1" not in html


# --- wenn die Datenbank fehlt -----------------------------------------------------------

def test_profil_ohne_datenbank_zeigt_einen_satz():
    a = baue()
    verknuepfe(a, SPIELER_A)
    a.quelle.spiel[P.SQL_RANG] = DatenFehler(SATZ_NICHT_ERREICHBAR, "Probe")
    antwort = a.client.get("/profil")
    assert antwort.status_code == 200
    assert hinweise(antwort.text) == [SATZ_NICHT_ERREICHBAR]


@pytest.mark.parametrize("pfad", ["/profil", "/meldungen"])
def test_sitzungspruefung_ohne_datenbank_zeigt_einen_satz(pfad):
    a = baue()
    verknuepfe(a, SPIELER_A)
    a.quelle.eigen_fehler = DatenFehler(SATZ_NICHT_ERREICHBAR, "Probe")
    antwort = a.client.get(pfad)
    assert antwort.status_code == 200
    assert hinweise(antwort.text) == [SATZ_NICHT_ERREICHBAR]


# --- Namen für die öffentlichen Listen ----------------------------------------------------

def test_namen_fuer_viele_kennungen(monkeypatch):
    quelle = Attrappe()
    quelle.spiel[N.SQL_NAMEN.format(platzhalter=":k0, :k1, :k2")] = [
        {"spieler": SPIELER_A, "name": "Anna"}]
    kennungen = [SPIELER_B, SPIELER_A, "33333333-cccc-4ccc-8ccc-333333333333"]
    namen = N.namen_fuer(quelle, kennungen)
    assert namen == {SPIELER_A: "Anna", SPIELER_B: SPIELER_B[:8],
                     "33333333-cccc-4ccc-8ccc-333333333333": "33333333"}
    [aufruf] = quelle.gefragt()
    assert aufruf[3] == 3 and set(aufruf[2].values()) == set(kennungen)

    # In Teilen: dieselbe Zahl als Teilgröße und als Grenze.
    monkeypatch.setattr(N, "JE_ABFRAGE", 2)
    quelle = Attrappe()
    N.namen_fuer(quelle, kennungen)
    assert [(len(z[2]), z[3]) for z in quelle.gefragt()] == [(2, 2), (1, 1)]


# --- Rahmen und Pflichtseiten -------------------------------------------------------------

def test_navigation_zeigt_anmelden_oder_profil():
    a = baue()
    html = a.client.get("/").text
    assert 'href="/anmelden"' in html and 'href="/profil"' not in html
    a.client.cookies.set(COOKIE, "irgendwas", domain="testserver.local")
    html = a.client.get("/").text
    assert 'href="/profil"' in html


@pytest.mark.parametrize("pfad", ["/", "/datenschutz", "/anmelden", "/registrieren", "/gibt-es-nicht"])
def test_impressum_und_datenschutz_im_fuss_jeder_seite(pfad):
    a = baue()
    html = a.client.get(pfad).text
    fuss = html.split('<footer class="fuss">')[1]
    assert 'href="/impressum">Impressum</a>' in fuss
    assert 'href="/datenschutz">Datenschutz</a>' in fuss


def test_impressum_aus_dem_manager_sonst_das_der_hauptseite():
    a = baue(impressum="https://impressum.probe/i.html")
    antwort = a.client.get("/impressum")
    assert (antwort.status_code, antwort.headers["location"]) == (
        302, "https://impressum.probe/i.html")
    a.quelle.eigen.lege("impressum", dict(schluessel="seite", geaendert_am=naiv(a.uhr()),
                                          inhalt="## Angaben\n\nProbe <b>GmbH</b>\nWeg Eins"))
    a.uhr.vor(hours=1)      # über die Frist des Zwischenspeichers
    html = a.client.get("/impressum").text
    assert "<h2>Angaben</h2>" in html and "Probe &lt;b&gt;GmbH&lt;/b&gt;\nWeg Eins" in html


def test_ein_eigener_impressumstext_geht_der_kopie_vor():
    a = baue()
    for schluessel, inhalt in (("haupt", "Kopie der Hauptseite"), ("seite", "Eigener Text")):
        a.quelle.eigen.lege("impressum", dict(schluessel=schluessel, inhalt=inhalt,
                                              geaendert_am=naiv(a.uhr())))
    html = a.client.get("/impressum").text
    assert "Eigener Text" in html and "Kopie der Hauptseite" not in html


def test_datenschutz_nennt_was_die_seite_tut():
    a = baue(sitzung_leerlauf_tage=9, sitzung_hoechstdauer_tage=33, codes_aufbewahren_tage=4,
             bremse_fenster_sekunden=1200)
    html = a.client.get("/datenschutz").text
    text = " ".join(re.sub(r"<[^>]+>", " ", html).split())
    for stelle in ("Stand: 24.12.2026", "fm_sitzung", "fm_geraet", "fm_vorgang", "Art. 15", "Art. 21", "Niedersachsen",
                   "BlueMap", "Positionen der gerade eingeloggten Spieler", "Arbeitsspeicher",
                   "Keine Zugriffsprotokolle", "Cloudflare", "nicht über Cloudflare",
                   "Bannliste mit Spielername, Grund und Zeitraum", "Teamliste",
                   "Städteverzeichnis", "keine fremden Schriften oder Skripte",
                   "nach 9 Tagen ohne Nutzung", "nach 33 Tagen", "4 Tage", "20 Minuten"):
        assert stelle in text, stelle
    assert 'href="/impressum"' in html


def test_karte_nicht_erreichbar_im_aussehen_der_seite():
    """Ziel von handle_errors in deploy/Caddyfile, wenn BlueMap unter /karte/ nicht antwortet
    (Fund 10.12.2026: sonst leere 502). 503, nicht 200 - die Karte fehlt ja wirklich."""
    antwort = baue().client.get("/karte-nicht-erreichbar")
    assert antwort.status_code == 503
    text = htmllib.unescape(antwort.text)
    assert ("Die Karte ist gerade nicht erreichbar – der Spielserver läuft nicht oder die "
            "Karte wird noch erstellt.") in text
    assert 'href="/statisch/css/seite.css?v=' in antwort.text  # absolut: gilt auch unter /karte/
    assert 'href="/impressum"' in antwort.text
