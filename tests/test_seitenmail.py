"""Die Mails zum Konto der Spielerseite (seitenmail_service): senden, wiederholen, begrenzen."""
from __future__ import annotations

import logging
from datetime import datetime, timedelta, timezone

import pytest
import shop_attrappe as sa
from sqlalchemy import text

from app.services import meldung_service, seitenmail_service as sms
from app.services import spielerseite_db_service as sdb

JETZT = datetime(2026, 12, 24, 18, 0, tzinfo=timezone.utc)
EINSTELLUNGEN = {"betreiber_name": "Probe Betreiber", "betreiber_anschrift": "Probeweg 1",
                 "betreiber_mail": sa.mailadresse("betreiber")}


@pytest.fixture
def seite(monkeypatch, tmp_path, client):
    """Seitenschema, Postfach und Uhr - gesendet wird in die Mitschrift ``geschickt``."""
    from app.services import shop_service

    engine = sa.baue_seite(monkeypatch)
    zugang = tmp_path / "manager_zugang.properties"
    zugang.write_text("", encoding="utf-8")
    monkeypatch.setattr(sdb, "pfad_zugang", lambda: zugang)
    monkeypatch.setattr(shop_service, "lies_shop_einstellungen", lambda: dict(EINSTELLUNGEN))
    monkeypatch.setattr(meldung_service, "einstellungen",
                        lambda db: {"postfach_eingerichtet": True})
    uhr = {"jetzt": JETZT}
    monkeypatch.setattr(sms, "_jetzt", lambda: uhr["jetzt"])

    class Seite:
        geschickt: list = []
        antwort = (True, "Mail gesendet.")

        def lege(self, auftrag, art="registrieren", code="123456", minuten=15):
            with engine.begin() as v:
                v.execute(text("INSERT INTO mail_auftraege VALUES (:a, :t, :m, :c, :j, :g)"),
                          {"a": auftrag, "t": art, "m": sa.mailadresse("anna"), "c": code,
                           "j": sdb.fuer_datenbank(uhr["jetzt"]),
                           "g": sdb.fuer_datenbank(uhr["jetzt"] + timedelta(minutes=minuten))})

        def stand(self):
            with engine.connect() as v:
                return {z[0]: (z[1], z[2]) for z in v.execute(
                    text("SELECT auftrag, zustand, versuche FROM mail_stand"))}

        def vor(self, **dauer):
            uhr["jetzt"] += timedelta(**dauer)

    s = Seite()
    s.geschickt = []

    def sende(db, an, betreff, inhalt, *, antwort_an="", absender="", titel=""):
        assert titel, "jede Mail hat eine Ueberschrift"
        assert absender == "Die Freimarken", "Spieler bekommen Post von der Spielerseite"
        # Vor dem Senden steht der Auftrag schon auf 'laeuft'.
        s.geschickt.append((an, betreff, inhalt, antwort_an, dict(s.stand())))
        return s.antwort

    monkeypatch.setattr(meldung_service, "sende_mail", sende)
    return s


def test_ein_auftrag_geht_genau_einmal_hinaus(seite):
    seite.lege("a1")
    assert sms.takt()["gesendet"] == 1
    assert sms.takt()["gesendet"] == 0
    [(an, betreff, inhalt, antwort_an, stand)] = seite.geschickt
    assert an == sa.mailadresse("anna") and antwort_an == ""
    assert EINSTELLUNGEN["betreiber_mail"] in inhalt      # sie steht am Ende der Mail
    assert "123456" in betreff and "123456" in inhalt and "15 Minuten" in inhalt
    assert "Die Freimarken" in inhalt and "Probe Betreiber" in inhalt and "Probeweg 1" in inhalt
    assert "{" not in betreff + inhalt and "http" not in inhalt
    assert stand == {"a1": ("laeuft", 1)}
    assert seite.stand() == {"a1": ("gesendet", 1)}


@pytest.mark.parametrize("art", ["registrieren", "gast", "konto_vorhanden", "geraet", "kennwort",
                                 "kennwort_geaendert", "verknuepfung_weg"])
def test_jede_art_hat_einen_text_ohne_offene_platzhalter(art):
    betreff, inhalt, titel = sms.baue(art, "123456", 15, EINSTELLUNGEN)
    assert betreff and titel and "{" not in betreff + inhalt + titel
    assert ("123456" in inhalt) is (art in sms.MIT_CODE)
    assert all(len(z) <= 78 for z in inhalt.split("\n"))


def test_die_arten_sind_die_der_seite():
    """Naht: Was die Seite einreiht, kennt der Manager - und umgekehrt."""
    from pathlib import Path
    import re

    quelle = (Path(__file__).resolve().parents[1] / "spielerseite" / "vorgaenge.py").read_text(
        encoding="utf-8")
    seite = set(re.findall(r'^MAIL_[A-Z_]+ = "([a-z_]+)"$', quelle, re.M))
    assert seite == set(sms.texte()["arten"]) and sms.MIT_CODE <= seite


@pytest.mark.parametrize("art, code", [("werbung", "123456"), ("registrieren", ""),
                                       ("registrieren", "Kauf!"), ("geraet", "12345678")])
def test_unbekannte_art_oder_kaputter_code_wird_nie_gesendet(seite, art, code):
    seite.lege("a1", art, code)
    sms.takt()
    assert seite.geschickt == [] and seite.stand() == {"a1": ("gescheitert", 1)}


def test_drei_versuche_mit_pause_dann_gescheitert(seite):
    seite.antwort = (False, "Das Postfach ist nicht erreichbar.")
    seite.lege("a1")
    sms.takt()
    sms.takt()                                   # zu früh
    assert len(seite.geschickt) == 1 and seite.stand() == {"a1": ("wartet", 1)}
    for _ in range(4):
        seite.vor(seconds=21)
        sms.takt()
    assert len(seite.geschickt) == 3 and seite.stand() == {"a1": ("gescheitert", 3)}


def test_abgelehnte_adresse_wird_nicht_wiederholt(seite):
    seite.antwort = (False, meldung_service.SATZ_EMPFAENGER_ABGELEHNT)
    seite.lege("a1")
    sms.takt()
    assert seite.stand() == {"a1": ("gescheitert", 1)}


@pytest.mark.parametrize("codes, endgueltig", [((550,), True), ((451,), False),
                                               ((550, 451), False)])
def test_nur_eine_absage_mit_5xx_ist_endgueltig(codes, endgueltig):
    import smtplib

    fehler = smtplib.SMTPRecipientsRefused({str(i): (c, b"x") for i, c in enumerate(codes)})
    satz = meldung_service._satz_zum_smtp_fehler(fehler)
    assert (satz == meldung_service.SATZ_EMPFAENGER_ABGELEHNT) is endgueltig


def test_eine_warnung_ohne_code_kommt_auch_nach_einem_langen_ausfall(seite):
    """Pruefung 24.12.2026: Nach 40 Sekunden Ausfall ging "Passwort geaendert" nie hinaus."""
    seite.antwort = (False, "Das Postfach ist nicht erreichbar.")
    seite.lege("a1", "kennwort_geaendert", "", minuten=24 * 60)
    for _ in range(120):                         # zwei Stunden Ausfall
        sms.takt()
        seite.vor(minutes=1)
    assert 6 <= len(seite.geschickt) <= 10       # wachsende Pause, kein Dauerfeuer
    seite.antwort = (True, "Mail gesendet.")
    seite.vor(hours=1)
    sms.takt()
    assert seite.stand()["a1"][0] == "gesendet"


def test_scheiternde_auftraege_halten_einen_frischen_nicht_auf(seite):
    seite.antwort = (False, "Das Postfach ist nicht erreichbar.")
    for i in range(sms.JE_LAUF):
        seite.lege("kaputt" + str(i))
    sms.takt()
    seite.vor(seconds=5)
    seite.antwort = (True, "Mail gesendet.")
    seite.lege("frisch")
    sms.takt()
    assert seite.stand()["frisch"] == ("gesendet", 1)


def test_code_fuer_ein_geraet_kommt_trotz_schwall_durch(seite, monkeypatch):
    monkeypatch.setattr(sms, "JE_STUNDE", 5)
    monkeypatch.setattr(sms, "NUR_GERAET", 2)
    for i in range(20):
        seite.lege("r" + str(i))
    sms.takt()
    assert len(seite.geschickt) == 3
    seite.lege("inhaber", "geraet", "654321")
    sms.takt()
    assert seite.stand()["inhaber"] == ("gesendet", 1) and len(seite.geschickt) == 4


def test_abgelaufenes_und_angefangenes_bleibt_liegen(seite):
    seite.lege("alt", minuten=15)
    seite.vor(minutes=15, seconds=1)
    seite.lege("offen")
    sdb.schreibe(sms.SQL_ANFANGEN, {"auftrag": "offen", "jetzt": sdb.fuer_datenbank(JETZT)})
    sms.takt()
    assert seite.geschickt == []


def test_grenze_je_stunde(seite, monkeypatch):
    monkeypatch.setattr(sms, "JE_STUNDE", 2)
    monkeypatch.setattr(sms, "NUR_GERAET", 0)
    for i in range(3):
        seite.lege("a" + str(i), minuten=120)
    assert "Grenze der Mails je Stunde erreicht (2)" in sms.takt()["stoerung"]
    assert len(seite.geschickt) == 2
    seite.vor(hours=1, seconds=1)
    sms.takt()
    assert len(seite.geschickt) == 3


def test_ohne_postfach_oder_ohne_seite_keine_abfrage(seite, monkeypatch):
    seite.lege("a1")
    monkeypatch.setattr(sdb, "lies", lambda *a, **k: pytest.fail("gefragt"))
    monkeypatch.setattr(sdb, "schreibe", lambda *a, **k: pytest.fail("geschrieben"))
    monkeypatch.setattr(meldung_service, "einstellungen",
                        lambda db: {"postfach_eingerichtet": False})
    assert sms.takt()["stoerung"] == ""
    monkeypatch.undo()


def test_eine_stoerung_steht_einmal_im_protokoll(seite, monkeypatch, caplog):
    caplog.set_level(logging.INFO, logger="seitenmail")
    echt = sdb.lies

    def kaputt(*a, **k):
        raise sdb.SpielerseiteDbFehler("Die Tabelle fehlt noch.")

    monkeypatch.setattr(sdb, "lies", kaputt)
    for _ in range(5):
        sms.takt()
    monkeypatch.setattr(sdb, "lies", echt)
    sms.takt()
    sms.takt()
    assert [r.getMessage() for r in caplog.records] == [
        "Kontomails: Die Tabelle fehlt noch.", "Kontomails: wieder in Ordnung"]


def test_alte_staende_gehen_nach_zwei_tagen(seite):
    seite.lege("a1")
    sms.takt()
    seite.vor(days=2)
    sms.takt()
    assert seite.stand() == {"a1": ("gesendet", 1)}
    seite.vor(hours=1)
    sms.takt()
    assert seite.stand() == {}


def test_kontomails_nicht_im_abzug_und_kennwoerter_nicht_lesbar():
    from app.services import datenbanksicherung_service as ds

    abzug = ds.tabellen_spielerseite()
    assert "webkonten" in abzug and not {"mail_auftraege", "mail_stand"} & set(abzug)
    for tabelle in ("konto_kennwoerter", "konto_sitzungen", "konto_geraete", "konto_vorgaenge"):
        with pytest.raises(sdb.SpielerseiteDbFehler):
            sdb.pruefe_satz("SELECT * FROM " + tabelle, schreiben=False)
    with pytest.raises(sdb.SpielerseiteDbFehler):
        sdb.pruefe_satz("UPDATE webkonten SET spieler = NULL", schreiben=True)
