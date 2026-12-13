"""44m-n: Loeschweg 3a in der Spielerseite - bezahlte Bestellungen verlieren nach der
Aufbewahrung ihre Angaben zur Person, der Rest bleibt."""
from __future__ import annotations

from datetime import datetime, timezone

from spielerseite import shop as S
from spielerseite.tests.hilfen import SPIELER_A, SPIELER_B, Attrappe, Uhr, naiv
from spielerseite.tests.shophilfen import MAIL, bestellung, stand

JETZT = datetime(2037, 3, 1, 12, 0, tzinfo=timezone.utc)


def _erklaerung(nummer: str) -> dict:
    return dict(nummer=nummer, art="widerruf", weise="seite", grund="mein Grund", zum="",
                name="Anna Beispiel", mail=MAIL,
                eingegangen_am=naiv(datetime(2026, 6, 2, tzinfo=timezone.utc)))


def test_44m_n_seite_leert_nur_bezahlte_nach_der_frist():
    uhr = Uhr()
    uhr.jetzt = JETZT
    quelle = Attrappe()
    eigen = quelle.eigen
    for nummer in ("FM-ALT", "FM-SILVESTER", "FM-JUNG", "FM-OFFEN"):
        eigen.lege("bestellungen", bestellung(nummer, SPIELER_A, empfaenger=SPIELER_B,
                                              empfaenger_name="Bertha"))
    eigen.lege("bestellstand",
               stand("FM-ALT", "freigeschaltet",
                     bezahlt=datetime(2026, 6, 1, tzinfo=timezone.utc)),
               # Der 31.12. (UTC) wartet ein Jahr laenger - Jahreswechsel der Ortszeit.
               stand("FM-SILVESTER", "freigeschaltet",
                     bezahlt=datetime(2026, 12, 31, 23, 30, tzinfo=timezone.utc)),
               stand("FM-JUNG", "freigeschaltet",
                     bezahlt=datetime(2027, 1, 2, tzinfo=timezone.utc)),
               stand("FM-OFFEN", "eingegangen"))
    eigen.lege("vertragserklaerungen", _erklaerung("FM-ALT"), _erklaerung("FM-JUNG"))

    assert S.leere_alte_belege(quelle, uhr, 10) == 1
    zeilen = {z["nummer"]: z for z in eigen.zeilen("bestellungen")}
    alt = zeilen["FM-ALT"]
    assert (alt["spieler"], alt["empfaenger"], alt["empfaenger_name"], alt["mail"]) == (
        "", "", "", "")
    # Der Rest bleibt: Nummer, Artikel, Preis, Zeit.
    assert alt["preis_cent"] == 1000 and alt["artikel"] == "gold10" and alt["angelegt_am"]
    for nummer in ("FM-SILVESTER", "FM-JUNG", "FM-OFFEN"):
        assert zeilen[nummer]["spieler"] == SPIELER_A
        assert zeilen[nummer]["mail"] != ""
    erkl = {z["nummer"]: z for z in eigen.zeilen("vertragserklaerungen")}
    assert (erkl["FM-ALT"]["name"], erkl["FM-ALT"]["mail"], erkl["FM-ALT"]["grund"]) == (
        "", "", "")
    assert erkl["FM-ALT"]["art"] == "widerruf"
    assert erkl["FM-JUNG"]["name"] == "Anna Beispiel"
    [aufruf] = quelle.geschrieben(S.EIGEN_BELEGE_LEEREN)
    assert aufruf[2] == {"grenze": naiv(datetime(2026, 12, 31, tzinfo=timezone.utc))}

    # Ein zweiter Lauf trifft nichts mehr; ein Jahr spaeter ist der Silvester-Beleg dran.
    assert S.leere_alte_belege(quelle, uhr, 10) == 0
    uhr.jetzt = datetime(2038, 1, 1, 12, tzinfo=timezone.utc)
    assert S.leere_alte_belege(quelle, uhr, 10) == 2


def test_44m_n_seite_null_jahre_heisst_aus():
    uhr = Uhr()
    uhr.jetzt = JETZT
    quelle = Attrappe()
    quelle.eigen.lege("bestellungen", bestellung("FM-ALT", SPIELER_A))
    quelle.eigen.lege("bestellstand", stand("FM-ALT", "freigeschaltet",
                                            bezahlt=datetime(2020, 1, 5, tzinfo=timezone.utc)))
    assert S.leere_alte_belege(quelle, uhr, 0) == 0
    assert quelle.geschrieben() == []


def test_44m_n_seite_der_takt_ruft_das_leeren():
    """Der einzige Weg dieser Frist ist der eigene Takt - mit der Zahl aus den Einstellungen."""
    from pathlib import Path
    takt = (Path(S.__file__).parent / "aufraeumen.py").read_text(encoding="utf-8")
    assert "partial(leere_alte_belege, laufzeit.quelle, laufzeit.uhr," in takt
    assert "laufzeit.einstellungen.belege_aufbewahren_jahre)" in takt
    assert '_einmal("der alten Belege", belege, im_faden=True)' in takt
    assert S.belege_grenze(datetime(2037, 1, 1, tzinfo=timezone.utc), 10) == datetime(
        2026, 12, 31, tzinfo=timezone.utc)


def test_44m_n_datenschutz_nennt_die_eingestellte_frist():
    """Die Zahl im Text kommt aus den Einstellungen; 0 (aus) nennt keine Frist."""
    from spielerseite.tests.test_datenschutz import _seite, _text
    text = _text(_seite(belege_aufbewahren_jahre=7))
    assert "Die Pflicht endet 7 Jahre nach dem Ende des Jahres der Zahlung." in text
    assert "Es bleiben Bestellnummer, Artikel, Preis und Zeitpunkte." in text
    aus = _text(_seite(belege_aufbewahren_jahre=0))
    assert "Die Pflicht endet" not in aus
    assert "Nach Ablauf der Pflicht löscht der Betreiber die Angaben zu Ihrer Person." in aus
