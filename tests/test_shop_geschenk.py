"""Gastkauf und Geschenke im Manager: einlesen, Mails, Gutschein-PDF, Nachricht im Spiel."""
from __future__ import annotations

from datetime import timedelta

import pytest

import shop_attrappe as sa
from test_shop_takt import (NUMMER, _an, _beleg, _bezahlt, _nutzer, _stand, _takt,  # noqa: F401
                            aufbau)

GAST = {"spieler": "", "empfaenger": sa.BESCHENKT, "empfaenger_name": "Bertha"}


def _text(nachricht) -> str:
    return nachricht.get_body(("plain",)).get_content()


def _an_kaeufer(aufbau):  # noqa: F811
    return [m for m in aufbau.mails if _an(m) == sa.mailadresse("kaeufer")]


def _bis_freigeschaltet(aufbau, nummer=NUMMER):  # noqa: F811
    _takt()
    _bezahlt(aufbau, nummer)
    return _takt()


def test_gast_schenkt_goldmark_bis_zur_nachricht_im_spiel(aufbau):  # noqa: F811
    sa.lege_angaben(aufbau.engine, NUMMER, von="Oma Gisela", von_gast=1, gruss="Alles „Gute“ {code}")
    sa.lege_bestellung(aufbau.engine, NUMMER, **GAST)

    bericht = _bis_freigeschaltet(aufbau)

    assert bericht["fehler"] == [], bericht
    beleg = _beleg()
    assert beleg.spieler == "" and beleg.konto == "k" * 32 and beleg.ist_geschenk
    assert beleg.freigeschaltet_am is not None and _stand(aufbau) == "freigeschaltet"
    eingang, vertrag, fertig = [_text(m) for m in _an_kaeufer(aufbau)]
    for text in (eingang, vertrag):
        assert "Empfänger:     Bertha" in text and "Absender:      Oma Gisela" in text
        # Der Gruss ist Text, nie eine Vorlage.
        assert "Gruß:          „Alles „Gute“ {code}“" in text
    assert "Im Spiel sagen wir Bertha Bescheid" in fertig

    [nachricht] = aufbau.plugin.geschenke
    assert nachricht == {"nummer": NUMMER, "spieler": sa.BESCHENKT, "geschenk": "1",
                         "was": "25 Goldmark", "von": "Oma Gisela", "gast": "1",
                         "gruss": "Alles „Gute“ {code}", "leise": "geschenk " + NUMMER}
    # Ins Protokoll kommen weder Absender noch Gruss.
    assert "Gisela" not in nachricht["leise"]
    assert _beleg().nachricht_am is None
    _takt()
    _takt()
    assert _beleg().nachricht_am is not None and len(aufbau.plugin.geschenke) == 1


def test_anonym_heisst_auch_im_spiel_anonym(aufbau):  # noqa: F811
    sa.lege_angaben(aufbau.engine, NUMMER, von="", gruss="Rat mal")
    sa.lege_bestellung(aufbau.engine, NUMMER)
    _bis_freigeschaltet(aufbau)
    [nachricht] = aufbau.plugin.geschenke
    assert (nachricht["von"], nachricht["gast"], nachricht["gruss"]) == ("", "0", "Rat mal")
    assert "Absender:      anonym" in _text(_an_kaeufer(aufbau)[0])


def test_eigener_kauf_bekommt_eine_nachricht_ohne_gruss(aufbau):  # noqa: F811
    sa.lege_angaben(aufbau.engine, NUMMER, geschenk=0)
    sa.lege_bestellung(aufbau.engine, NUMMER, **GAST)
    _bis_freigeschaltet(aufbau)
    beleg = _beleg()
    assert not beleg.ist_geschenk                       # der Gast kauft fuer sich selbst
    assert [n["geschenk"] for n in aufbau.plugin.geschenke] == ["0"]
    text = _text(_an_kaeufer(aufbau)[0])
    assert "Absender" not in text and "Gruß:" not in text and "Bescheid" not in text


def test_bestellung_von_vor_den_konten_bekommt_keine_nachricht(aufbau):  # noqa: F811
    sa.lege_bestellung(aufbau.engine, NUMMER)
    bericht = _bis_freigeschaltet(aufbau)
    assert bericht["fehler"] == [] and _beleg().freigeschaltet_am is not None
    assert _beleg().ist_geschenk and aufbau.plugin.geschenke == []


def test_nachricht_haelt_nie_eine_bestellung_auf(aufbau):  # noqa: F811
    """Das Plugin nimmt sie nicht: drei Versuche, dann Ruhe - die Bestellung ist trotzdem fertig."""
    sa.lege_angaben(aufbau.engine, NUMMER)
    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    _bezahlt(aufbau)
    aufbau.plugin.db.execute("CREATE TRIGGER nein BEFORE INSERT ON geschenk_gruesse "
                             "BEGIN SELECT RAISE(IGNORE); END")
    for _ in range(6):
        _takt()
    beleg = _beleg()
    assert len(aufbau.plugin.geschenke) == 3 and beleg.nachricht_am is None
    assert beleg.fertigmail_am is not None and beleg.fehlversuche == 0
    assert beleg.letzter_fehler == ""


def test_aelteres_plugin_ohne_tabelle_zaehlt_keinen_versuch(aufbau):  # noqa: F811
    sa.lege_angaben(aufbau.engine, NUMMER)
    sa.lege_bestellung(aufbau.engine, NUMMER)
    aufbau.plugin.db.execute("DROP TABLE geschenk_gruesse")
    bericht = _bis_freigeschaltet(aufbau)
    assert any(f.startswith("nachrichten: ") for f in bericht["fehler"])
    assert _beleg().fertigmail_am is not None and _beleg().nachricht_versuche == 0
    assert aufbau.plugin.geschenke == []


# --------------------------------------------------------------- Gutschein und Kaffeekasse

def test_gast_kauft_einen_gutschein_mit_pdf(aufbau):  # noqa: F811
    sa.lege_angaben(aufbau.engine, NUMMER, fuer="Lukas", von="Oma", von_gast=1, gruss="Viel Spaß")
    sa.lege_bestellung(aufbau.engine, NUMMER, art="gutschein", artikel="gutschein_5", spieler="",
                       empfaenger="", empfaenger_name="")
    bericht = _bis_freigeschaltet(aufbau)
    assert bericht["fehler"] == [], bericht
    mail = _an_kaeufer(aufbau)[-1]
    text = _text(mail)
    assert "Gutschein zum Ausdrucken" in text
    [anhang] = list(mail.iter_attachments())
    assert anhang.get_content_type() == "application/pdf"
    assert anhang.get_filename() == "Gutschein-Die-Freimarken.pdf"
    daten = anhang.get_content()
    assert daten.startswith(b"%PDF-") and b"Lukas" in daten
    # Mit der Bestellnummer liesse sich der Kauf widerrufen - sie steht nirgends im PDF.
    assert NUMMER.encode() not in daten and NUMMER[3:].encode() not in daten
    assert sa.mailadresse("kaeufer").encode() not in daten
    assert "Empfänger:     Lukas" in _text(_an_kaeufer(aufbau)[0])
    assert aufbau.plugin.geschenke == []


def test_scheitert_das_pdf_geht_der_code_trotzdem_hinaus(aufbau, monkeypatch):  # noqa: F811
    from app.services import gutschein_pdf

    def kaputt(**_):
        raise ValueError("Probe")

    monkeypatch.setattr(gutschein_pdf, "baue", kaputt)
    sa.lege_angaben(aufbau.engine, NUMMER, geschenk=0)
    sa.lege_bestellung(aufbau.engine, NUMMER, art="gutschein", artikel="gutschein_5", spieler="",
                       empfaenger="", empfaenger_name="")
    _bis_freigeschaltet(aufbau)
    mail = _an_kaeufer(aufbau)[-1]
    assert "/gutschein " in _text(mail) and "Ausdrucken" not in _text(mail)
    assert list(mail.iter_attachments()) == [] and _beleg().fertigmail_am is not None


def test_gast_zahlt_in_die_kaffeekasse(aufbau):  # noqa: F811
    sa.lege_angaben(aufbau.engine, NUMMER, geschenk=0)
    sa.lege_bestellung(aufbau.engine, NUMMER, art="kaffeekasse", artikel="kaffee", goldmark=0,
                       spieler="", empfaenger="", empfaenger_name="")
    assert _bis_freigeschaltet(aufbau)["fehler"] == []
    assert _beleg().fertigmail_am is not None and aufbau.plugin.geschenke == []


@pytest.mark.parametrize("art, felder, konto, gut", [
    ("goldmark", {"spieler": ""}, "k", True), ("goldmark", {"spieler": ""}, "", False),
    ("goldmark", {"empfaenger": ""}, "k", False), ("mitgliedschaft", {"empfaenger": ""}, "k", False),
    ("gutschein", {"spieler": "", "empfaenger": ""}, "k", True),
    ("gutschein", {"spieler": "", "empfaenger": ""}, "", False),
    ("kaffeekasse", {"spieler": "", "empfaenger": ""}, "k", True),
    ("goldmark", {"spieler": "keine-uuid"}, "k", False)])
def test_wer_welche_kennung_braucht(client, art, felder, konto, gut):
    from app.services import shop_service, shop_takt_service

    zeile = {"nummer": NUMMER, "spieler": sa.KAEUFER, "empfaenger": sa.BESCHENKT, "art": art,
             "preis_cent": 500, "goldmark": 25, "tage": 30, "stufe": shop_service.stufen()[0],
             "mail": sa.mailadresse("kaeufer"), "konto": konto, **felder}
    assert (shop_takt_service._pruefe_schnappschuss(zeile) == "") is gut


def test_seite_nimmt_nur_an_was_das_pdf_drucken_kann():
    """Naht: Die Seite laedt den Manager nicht und hat ihre eigene Pruefung."""
    import unicodedata

    from app.services import gutschein_pdf
    from spielerseite import shop as seite

    abweichend = []
    for punkt in [*range(0x20, 0x7F), *range(0xA0, 0x530), *range(0x1E00, 0x2070), 0x20AC, 0x4E2D]:
        zeichen = chr(punkt)
        if seite.pruefe_text("a" + zeichen, 40, "x")[1] or not zeichen.strip():
            continue
        gedruckt = gutschein_pdf._umschreiben(zeichen)
        # Zeichen wie das doppelte Fragezeichen zerfallen in echte Fragezeichen.
        echt = "?" in unicodedata.normalize("NFKD", zeichen)
        if seite.druckbar(zeichen) and "?" in gedruckt and not echt:
            abweichend.append(hex(punkt))
    assert abweichend == []


# --------------------------------------------------------------- Auskunft an den Beschenkten

def test_auskunft_nennt_dem_beschenkten_keine_bestellnummer():
    """Pruefung 24.12.2026: Mit der Nummer laesst sich der Kauf ohne Anmeldung widerrufen."""
    from app.services import dsgvo_service as ds

    dritte = ds.lade_drittdaten()
    zeile = {"nummer": NUMMER, "spieler": sa.KAEUFER, "empfaenger": sa.BESCHENKT,
             "konto": "k" * 32, "geschenk_von": "", "gruss": "Hallo",
             "letzter_fehler": "Wartet auf FM-ZZZZ2222."}
    beschenkt = ds.schwaerze(zeile, sa.BESCHENKT, dritte, "shop_bestellungen")
    assert "FM-" not in str(beschenkt) and "k" * 32 not in str(beschenkt)
    kaeufer = ds.schwaerze(zeile, sa.KAEUFER, dritte, "shop_bestellungen")
    assert kaeufer["nummer"] == NUMMER and "FM-ZZZZ2222" not in kaeufer["letzter_fehler"]
    # Beim Plugin ist "spieler" der Empfaenger - dort gilt die Nummer nie als eigene.
    for tabelle, spalte in (("geschenk_gruesse", "bestellung"), ("freischaltungen", "bestellung"),
                            ("mitgliedsbelege", "beleg")):
        assert "FM-" not in str(ds.schwaerze({spalte: NUMMER, "spieler": sa.BESCHENKT},
                                             sa.BESCHENKT, dritte, tabelle)), tabelle


def test_auskunft_laesst_die_eigene_kennung_anderer_tabellen_stehen():
    from app.services import dsgvo_service as ds

    zeile = {"konto": sa.KAEUFER, "betrag": 5}
    assert ds.schwaerze(zeile, sa.KAEUFER, ds.lade_drittdaten(), "steuer_woche") == zeile


# --------------------------------------------------------------- Bestellseite, Aufbewahrung

def test_gruss_streichen_nur_vor_der_freischaltung(aufbau):  # noqa: F811
    from app.db.session import SessionLocal
    from app.services import shop_service

    sa.lege_angaben(aufbau.engine, NUMMER, von="Karl", gruss="Boese Worte")
    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    with SessionLocal() as db:
        assert shop_service.entferne_gruss(db, NUMMER)[0]
        assert not shop_service.entferne_gruss(db, NUMMER)[0]
    _bezahlt(aufbau)
    _takt()
    assert [n["gruss"] for n in aufbau.plugin.geschenke] == [""]
    assert "Boese" not in _text(_an_kaeufer(aufbau)[1])


def test_streichen_nimmt_auch_den_freien_namen_eines_gastes(aufbau):  # noqa: F811
    from app.db.session import SessionLocal
    from app.services import shop_service

    sa.lege_angaben(aufbau.engine, NUMMER, von="Boeser Name", von_gast=1)
    sa.lege_bestellung(aufbau.engine, NUMMER, **GAST)
    _takt()
    with SessionLocal() as db:
        assert shop_service.entferne_gruss(db, NUMMER)[0]
    _bezahlt(aufbau)
    _takt()
    assert [(n["von"], n["geschenk"]) for n in aufbau.plugin.geschenke] == [("", "1")]


def test_nach_der_aufbewahrung_ist_auch_der_gruss_leer(aufbau, monkeypatch):  # noqa: F811
    from app.services import shop_takt_service

    sa.lege_angaben(aufbau.engine, NUMMER, von="Karl", gruss="Hallo")
    sa.lege_bestellung(aufbau.engine, NUMMER, **GAST)
    _bis_freigeschaltet(aufbau)
    spaeter = shop_takt_service._jetzt() + timedelta(days=366 * 12)
    monkeypatch.setattr(shop_takt_service, "_jetzt", lambda: spaeter)
    _takt()
    beleg = _beleg()
    assert [beleg.mail, beleg.konto, beleg.gruss, beleg.geschenk_von, beleg.geschenk_fuer] == [""] * 5
