"""Jede Lesefrage der Seite einmal gegen das ECHTE Probenschema - fängt falsche Spalten.

Die Attrappe in den übrigen Proben nimmt jeden Satz an; ob ``taetig_sekunden`` wirklich so
heißt, weiß nur MariaDB. Darum hier jeder ``SQL_``-Satz einmal mit Beispielwerten.

NUR LESEND und NUR gegen ein Schema mit ``_test`` am Ende:
- Zugang ist ``url.test`` (bzw. ``url.test.netz``) aus ``data/freimarken/datenbank.properties``
  mit dem dortigen Benutzer. Endet das Schema nicht auf ``_test``, verweigert die Probe
  und wird rot - sie verbindet sich dann gar nicht erst.
- Gelesen wird über die Lesefunktion der Seite: nur SELECT, und jede Verbindung ist
  schreibgeschützt (``SET SESSION TRANSACTION READ ONLY``). Das eigene Schema wird nie
  berührt; sein Zugang zeigt hier absichtlich ins Leere.

Sie überspringt sich mit Grund, wenn die Zugangsdaten fehlen, das Probenschema nicht
erreichbar ist oder eine Tabelle fehlt, die das Plugin gerade erst bekommt
(``NEU_IM_PLUGIN``). Fehlt eine ANDERE Tabelle, ist das ein Fehler.
"""
from __future__ import annotations

import re
from datetime import date, datetime

import pytest

from spielerseite.datenbank import DatenFehler, Datenquelle
from spielerseite.lesrechte import lade as lade_lesrechte
from spielerseite.tests.hilfen import PAKET, sql_konstanten
from spielerseite.tests.test_grenzen import ERWARTETE_SQL
from spielerseite.zugang import Zugang, lies_properties, zugang_aus

PROPERTIES = PAKET.parent / "data" / "freimarken" / "datenbank.properties"

# Diese Tabellen baut das Plugin in diesem Bauabschnitt erst; fehlen sie, wird übersprungen.
NEU_IM_PLUGIN = {"spielernamen", "verknuepfcodes", "termine", "termin_preise",
                 "termin_anmeldungen", "chronik", "wirtschaft_woche", "wirtschaft_gruppe",
                 "wirtschaft_preis", "rennen_bestzeit", "rennen_wochenzeit",
                 "bundesprojekte", "bundesprojekt_spenden", "wappen",
                 "hausmiete", "gedenken", "mitglied_einstellung", "auftraege"}

# Beispielwerte je Platzhaltername. Ein Name, der hier fehlt, macht die Probe ROT - so
# fällt ein neuer Satz mit neuem Platzhalter nicht still heraus.
BEISPIEL = {
    "ich": "00000000-0000-0000-0000-000000000000",
    "k0": "00000000-0000-0000-0000-000000000000",
    "h": "0" * 64,
    "jetzt": datetime(2026, 1, 1, 12, 0, 0),
    "heute": date(2026, 1, 1),
    "von": date(2025, 12, 26),
    "bis": date(2026, 1, 1),
    "welt": "wolkenwerder",
    "name": "niemand",
    "stadt": 1,
    "grenze": 5,
    "strecke": "regatta",
    "woche": date(2025, 12, 29),
    "projekt": 1,
    "hoechst": 65536,
    # Entbannung [G40, Merge 40]: Nummer eines Banns und die Spielerkennung.
    "strafe": 1,
    "spieler": "00000000-0000-0000-0000-000000000000",
}

# Ein Zugang, der nirgends hinführt: Fragt jemand hier das eigene Schema, scheitert es laut.
INS_LEERE = Zugang(host="127.0.0.1", port=1, schema="nie_benutzt_test", benutzer="niemand",
                   passwort="")

SAETZE = sql_konstanten("SQL_")


@pytest.fixture(scope="module")
def probenschema():
    if not PROPERTIES.is_file():
        pytest.skip("Keine Zugangsdaten: data/freimarken/datenbank.properties fehlt")
    werte = lies_properties(PROPERTIES)
    schluessel = [k for k in ("url.test", "url.test.netz") if (werte.get(k) or "").strip()]
    if not schluessel:
        pytest.skip("In datenbank.properties steht keine url.test")
    letzter = ""
    for name in schluessel:
        zugang = zugang_aus(werte, name)
        if not zugang.schema.endswith("_test"):
            pytest.fail("Verweigert: " + name + " zeigt auf das Schema " + zugang.schema
                        + " - diese Probe liest nur ein Schema mit _test am Ende.")
        quelle = Datenquelle(zugaenge=lambda z=zugang: (z, INS_LEERE))
        try:
            quelle.frage("SELECT 1 AS eins", grenze=1)
        except DatenFehler as fehler:
            letzter = name + ": " + fehler.genauer
            quelle.verwirf()
            continue
        break
    else:
        pytest.skip("Probenschema nicht erreichbar (" + letzter + ")")

    tabellen = {str(z["t"]).lower() for z in quelle.frage(
        "SELECT table_name AS t FROM information_schema.tables WHERE table_schema = :s",
        {"s": zugang.schema}, grenze=500)}
    if "schema_stand" not in tabellen:
        quelle.verwirf()
        pytest.skip("Das Probenschema " + zugang.schema + " hat noch keine Plugin-Tabellen")
    yield quelle, tabellen
    quelle.verwirf()


def test_es_gibt_lesesaetze_zu_pruefen():
    # Ohne Sätze liefe die Probe unten null Mal und meldete trotzdem grün. Gegen die NAMEN
    # und nicht nur gegen eine Zahl: Ein umbenannter Satz fiele sonst unbemerkt heraus.
    assert set(SAETZE) == ERWARTETE_SQL
    # Y47-B: 60 - chronik.SQL_CHRONIK_SIEGE (die Siege mit eigener Grenze).
    assert len(SAETZE) == 60


def test_leseliste_steht_im_probenschema(probenschema):
    """Jede Spalte der Leseliste gibt es wirklich - ein GRANT auf eine fehlende scheiterte.

    Die übrigen Proben halten die Liste gegen die SÄTZE; ob ihre Namen in MariaDB stehen,
    sieht nur diese.
    """
    quelle, tabellen = probenschema
    geprueft = 0
    for tabelle, spalten in sorted(lade_lesrechte().items()):
        if tabelle not in tabellen:
            assert tabelle in NEU_IM_PLUGIN, "Im Probenschema fehlt die Tabelle " + tabelle
            continue
        da = {str(z["c"]).lower() for z in quelle.frage(
            "SELECT column_name AS c FROM information_schema.columns "
            "WHERE table_schema = DATABASE() AND table_name = :t", {"t": tabelle}, grenze=200)}
        fehlt = set(spalten) - da
        assert not fehlt, tabelle + ": " + ", ".join(sorted(fehlt))
        geprueft += 1
    assert geprueft >= len(lade_lesrechte()) - len(NEU_IM_PLUGIN)


@pytest.mark.parametrize("name", sorted(SAETZE))
def test_lesesatz_laeuft_im_probenschema(probenschema, name):
    quelle, tabellen = probenschema
    satz = SAETZE[name]
    if "{platzhalter}" in satz:
        satz = satz.format(platzhalter=":k0")
    benutzt = {t.lower() for t in re.findall(r"\b(?:FROM|JOIN)\s+([A-Za-z_]+)", satz)}
    fehlt = benutzt - tabellen
    if fehlt & NEU_IM_PLUGIN:
        pytest.skip("Tabelle noch nicht im Probenschema: " + ", ".join(sorted(fehlt)))
    assert not fehlt, "Im Probenschema fehlt: " + ", ".join(sorted(fehlt))
    platzhalter = set(re.findall(r"(?<![:\w]):([A-Za-z_]\w*)", satz))
    unbekannt = platzhalter - set(BEISPIEL)
    assert not unbekannt, "Kein Beispielwert für: " + ", ".join(sorted(unbekannt))
    werte = {p: BEISPIEL[p] for p in platzhalter}
    quelle.frage(satz, werte, grenze=5)


def test_verbindung_ins_spielschema_ist_schreibgeschuetzt(probenschema):
    quelle, _ = probenschema
    for variable in ("transaction_read_only", "tx_read_only"):
        try:
            [zeile] = quelle.frage("SELECT @@session." + variable + " AS nur_lesen", grenze=1)
        except DatenFehler:
            continue
        assert int(zeile["nur_lesen"]) == 1
        return
    pytest.skip("Der Server kennt weder transaction_read_only noch tx_read_only")


def test_die_grenze_kappt_im_treiber(probenschema):
    # Die Attrappe der übrigen Proben schneidet selbst ab; ob die ECHTE Lesefunktion es
    # tut (fetchmany), sieht nur diese Probe.
    quelle, _ = probenschema
    satz = "SELECT 1 AS n UNION ALL SELECT 2 UNION ALL SELECT 3"
    assert [z["n"] for z in quelle.frage(satz, grenze=2)] == [1, 2]
    assert [z["n"] for z in quelle.frage(satz, grenze=5)] == [1, 2, 3]
