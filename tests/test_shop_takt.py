"""Der Shop-Takt: einlesen, melden, Vertragsbestaetigung, Freischaltung, Spiegel.

GEGEN ATTRAPPEN, ABER MIT ECHTEN SAETZEN: Das Schema der Spielerseite ist SQLite im
Speicher mit den Spalten aus dem Vertrag, die Plugin-Tabelle ``freischaltungen`` ebenso,
und die Konsole handelt wie das Plugin (tests/shop_attrappe.py). Mail und ntfy fangen
das Netz in tests/conftest.py ab - hinaus geht nichts.

DIE REIHENFOLGE IST DIE ZUSAGE, und mehrere Proben halten sie in beiden Richtungen:
Ohne angekommene Vertragsbestaetigung keine Konsolenzeile, und eine Zeile nur aus
geprueften Teilen.
"""
from __future__ import annotations

import hashlib
import json
from dataclasses import dataclass, field
from datetime import datetime, timedelta, timezone

import pytest

import shop_attrappe as sa

FASSUNG = "2026-12-01"
NUMMER = "FM-ABCDEFGH"
NUMMER_2 = "FM-BCDEFGHJ"


@dataclass
class Aufbau:
    engine: object
    plugin: sa.Plugin
    mails: list
    ntfy: list
    reihe: list
    user_id: int
    server_id: int
    recht: object = None
    mailfehler: list = field(default_factory=list)


def _nutzer(db, rolle, name):
    from app.core.security import hash_password
    from app.models.user import User

    person = User(username=name, password_hash=hash_password("Egal12345!"), role=rolle,
                  is_active=True)
    db.add(person)
    db.commit()
    db.refresh(person)
    return person


@pytest.fixture
def aufbau(client, monkeypatch, tmp_path, _nie_wirklich_melden):
    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.services import meldung_service, shop_service

    engine = sa.baue_seite(monkeypatch)
    plugin = sa.Plugin(monkeypatch)
    plugin.reihe = []

    recht = tmp_path / "recht"
    ordner = recht / FASSUNG
    ordner.mkdir(parents=True)
    for datei, kopf in (("agb.txt", "AGB"), ("widerruf.txt", "Widerrufsbelehrung"),
                        ("widerrufsformular.txt", "Muster-Widerrufsformular")):
        (ordner / datei).write_text("## " + kopf + chr(10) * 2 + "Vertragspartner ist "
                                    "{betreiber_name}." + chr(10), encoding="utf-8",
                                    newline=chr(10))
    (recht / "entwurf").mkdir()
    monkeypatch.setattr(shop_service, "RECHT_ORDNER", recht)
    sa.gib_frei(monkeypatch, recht, FASSUNG)

    mails = _nie_wirklich_melden["mail"]
    mailfehler: list = []

    def mail_merken(host, port, verfahren, benutzer, kennwort, nachricht):
        plugin.reihe.append(("mail", str(nachricht["Subject"])))
        if mailfehler:
            raise mailfehler[0]
        mails.append(nachricht)

    monkeypatch.setattr(meldung_service, "_smtp_senden", mail_merken)

    with SessionLocal() as db:
        chef = _nutzer(db, "super_admin", "chef")
        basis = tmp_path / "server"
        basis.mkdir()
        server = Server(name="stadt", slug="stadt", server_type="paper", mc_version="26.3",
                        base_path=str(basis), port=25901, status="running",
                        start_mode="command", start_command="java -jar server.jar",
                        freimarken_enabled=True)
        db.add(server)
        db.commit()
        db.refresh(server)
        shop_service.setze_shop_server(db, server.id)
        shop_service.setze_takt(db, True)
        meldung_service.speichere(db, {
            "smtp_host": "smtp.beispiel.invalid", "smtp_port": "465",
            "smtp_verfahren": "ssl", "smtp_benutzer": "shop",
            "smtp_absender": sa.mailadresse("shop"), "an": sa.mailadresse("betreiber"),
            "ntfy_server": "https://ntfy.beispiel.invalid"})
        meldung_service.setze_geheimnis(db, "smtp_kennwort", "probe-kennwort-1234")
        meldung_service.setze_geheimnis(db, "ntfy_kanal", "probekanal_1234")
        ids = (chef.id, server.id)

    shop_service.stelle_einstellungen_sicher()
    with engine.begin() as verbindung:
        verbindung.exec_driver_sql(
            "UPDATE shop_einstellungen SET betreiber_name = 'Probebetrieb', paypal_link = "
            "'https://paypal.me/Probe', bearbeitungszeit = 'binnen zwei Tagen'")
    return Aufbau(engine=engine, plugin=plugin, mails=mails,
                  ntfy=_nie_wirklich_melden["ntfy"], reihe=plugin.reihe,
                  user_id=ids[0], server_id=ids[1], recht=recht, mailfehler=mailfehler)


def _takt():
    from app.services import shop_takt_service

    return shop_takt_service.takt()


def _beleg(nummer=NUMMER):
    from app.db.session import SessionLocal
    from app.models.shop_bestellung import ShopBestellung

    with SessionLocal() as db:
        beleg = db.get(ShopBestellung, nummer)
        if beleg is not None:
            db.expunge(beleg)
        return beleg


def _stand(aufbau, nummer=NUMMER):
    treffer = sa.zeilen(aufbau.engine, "SELECT zustand FROM bestellstand WHERE nummer = ?",
                        (nummer,))
    return treffer[0]["zustand"] if treffer else None


def _bezahlt(aufbau, nummer=NUMMER):
    from app.db.session import SessionLocal
    from app.services import shop_service

    with SessionLocal() as db:
        ok, satz = shop_service.bestaetige_zahlung(db, nummer, aufbau.user_id)
    assert ok, satz


def _an(nachricht) -> str:
    return str(nachricht["To"])


def _text(nachricht) -> str:
    return nachricht.get_body(("plain",)).get_content()


def _unterlagen(nachricht) -> str:
    """Der Text der Vertragsunterlagen, die als PDF an der Vertragsmail haengen."""
    from test_vertrag_pdf import ohne_fuss, text_aus

    [anhang] = nachricht.iter_attachments()
    assert anhang.get_filename() == "Vertragsunterlagen.pdf"
    assert anhang.get_content_type() == "application/pdf"
    return ohne_fuss(text_aus(anhang.get_content()))


# ------------------------------------------------------------------ ab Werk aus

def test_ab_werk_tut_der_takt_nichts(client, monkeypatch, _nie_wirklich_melden):
    """Ohne Schalter fragt der Takt keine Datenbank, sendet keine Mail und keine Zeile.

    Ohne den Riegel an ``takt_an`` liefe hier der Weg zur Spielerseite los - die
    Attrappe wirft dann, und der Bericht stuende auf "an".
    """
    from app.services import spielerseite_db_service as sdb

    gefragt = []

    def nie(*_a, **_k):
        gefragt.append(1)
        raise AssertionError("der Takt darf ab Werk nicht zur Datenbank")

    monkeypatch.setattr(sdb, "_engine_holen", nie)

    bericht = _takt()

    assert bericht["an"] is False
    assert gefragt == []
    assert _nie_wirklich_melden["mail"] == [] and _nie_wirklich_melden["ntfy"] == []


def test_der_planer_ruft_den_takt_nicht_in_proben(client, _nie_wirklich_melden):
    """Das Netz haelt: Der eingetragene Job laeuft ueber den ersetzten Namen."""
    from app.services import shop_takt_service
    from app.tasks.scheduler import get_scheduler

    job = get_scheduler().get_job(shop_takt_service.JOB_ID)
    assert job is not None, "der lifespan muss den Takt eintragen"
    assert job.trigger.interval == timedelta(seconds=60)
    job.func()
    assert _nie_wirklich_melden["planer"] == 1


# ------------------------------------------------------------------ einlesen, melden

def test_eine_neue_bestellung_wird_eingelesen_und_gemeldet(aufbau):
    sa.lege_bestellung(aufbau.engine, NUMMER)

    bericht = _takt()

    assert bericht["fehler"] == [], bericht
    beleg = _beleg()
    assert beleg is not None and beleg.goldmark == 25 and beleg.preis_cent == 500
    assert beleg.server_id == aufbau.server_id
    assert _stand(aufbau) == "eingegangen"
    an_kaeufer = [m for m in aufbau.mails if _an(m) == sa.mailadresse("kaeufer")]
    assert len(an_kaeufer) == 1
    assert NUMMER in str(an_kaeufer[0]["Subject"])
    inhalt = _text(an_kaeufer[0])
    assert "bestätigt nur den Eingang" in inhalt
    assert "Angenommen ist deine Bestellung, sobald" in inhalt
    assert "https://paypal.me/Probe/5EUR" in inhalt
    an_betreiber = [m for m in aufbau.mails if _an(m) == sa.mailadresse("betreiber")]
    assert len(an_betreiber) == 1
    assert len(aufbau.ntfy) == 1
    assert beleg.eingang_mail_am is not None and beleg.gemeldet_am is not None


def test_ntfy_bekommt_nur_nummer_art_und_betrag(aufbau):
    """ntfy.sh ist ein fremder Dienst: keine Mail, kein Name, keine Kennung."""
    sa.lege_bestellung(aufbau.engine, NUMMER)

    _takt()

    assert len(aufbau.ntfy) == 1
    rumpf = json.loads(aufbau.ntfy[0]["rumpf"].decode("utf-8"))
    assert rumpf["topic"] == "probekanal_1234"
    assert rumpf["message"] == "Neue Bestellung " + NUMMER + ": Goldmark, 5,00 EUR"
    roh = aufbau.ntfy[0]["rumpf"].decode("utf-8")
    for verboten in (chr(64), "Bertha", sa.KAEUFER, sa.BESCHENKT, "kaeufer"):
        assert verboten not in roh, verboten


def test_ein_zweiter_takt_meldet_nicht_noch_einmal(aufbau):
    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    vorher = (len(aufbau.mails), len(aufbau.ntfy))

    _takt()

    assert (len(aufbau.mails), len(aufbau.ntfy)) == vorher


def test_eine_unstimmige_bestellung_wird_nie_gemeldet(aufbau):
    """Geprueft wird beim Einlesen: Eine Kennung, die keine UUID ist, kommt nie weiter."""
    sa.lege_bestellung(aufbau.engine, NUMMER, empfaenger="nicht-eine-uuid")

    _takt()

    beleg = _beleg()
    assert beleg is not None
    assert "UUID" in beleg.letzter_fehler
    assert aufbau.mails == [] and aufbau.ntfy == []


def test_eine_kaputte_mail_haelt_den_takt_nicht_an(aufbau):
    """Ein Postfach, das nicht antwortet, wird vermerkt - der Lauf geht weiter."""
    import smtplib

    aufbau.mailfehler.append(smtplib.SMTPAuthenticationError(535, b"nein"))
    sa.lege_bestellung(aufbau.engine, NUMMER)

    bericht = _takt()

    beleg = _beleg()
    assert beleg.eingang_mail_am is None
    assert "Benutzer oder Kennwort" in beleg.letzter_fehler
    assert "probe-kennwort" not in beleg.letzter_fehler
    assert bericht["an"] is True


# ------------------------------------------------------------------ bezahlt: Gold

def test_zuerst_die_vertragsmail_dann_die_freischaltung(aufbau):
    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    _bezahlt(aufbau)
    aufbau.reihe.clear()

    bericht = _takt()

    assert bericht["fehler"] == [], bericht
    arten = [art for art, _ in aufbau.reihe]
    assert arten[0] == "mail" and "Vertragsbest" in aufbau.reihe[0][1], aufbau.reihe
    assert arten.index("konsole") > 0
    assert aufbau.plugin.befehle() == [
        "freimarken freischaltung gold " + NUMMER + " " + sa.BESCHENKT + " 25"]
    gesendet = aufbau.plugin.gesendet[0]
    assert gesendet["user_id"] == aufbau.user_id
    assert gesendet["system_fallback"] is False, "sonst ginge es an der Stufe vorbei"
    assert _stand(aufbau) == "freigeschaltet"
    beleg = _beleg()
    assert beleg.freigeschaltet_am is not None and beleg.fertigmail_am is not None
    assert arten[-1] == "mail" and "Freigeschaltet" in aufbau.reihe[-1][1]


def test_die_vertragsmail_traegt_rechtstexte_und_zustimmungen(aufbau):
    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    _bezahlt(aufbau)

    _takt()

    vertrag = [m for m in aufbau.mails if "Vertragsbest" in str(m["Subject"])]
    assert len(vertrag) == 1
    inhalt = _text(vertrag[0])
    assert "vor Ablauf der Widerrufsfrist" in inhalt
    assert "volljährig" in inhalt
    assert "Fassung " + FASSUNG in inhalt and "Im Anhang findest du die AGB" in inhalt
    assert "Vertragspartner ist Probebetrieb." not in inhalt, "die Rechtstexte stehen im PDF"
    unterlagen = _unterlagen(vertrag[0])
    for titel in ("Allgemeine Geschäftsbedingungen", "Widerrufsbelehrung",
                  "Muster-Widerrufsformular", NUMMER, "Fassung " + FASSUNG,
                  "Vertragspartner ist Probebetrieb.", "vor Ablauf der Widerrufsfrist"):
        assert titel in unterlagen, titel
    assert "{betreiber_name}" not in unterlagen


def test_ohne_pdf_stehen_die_rechtstexte_in_der_vertragsmail(aufbau, monkeypatch):
    """Ohne die Rechtstexte geht kein Vertrag hinaus - auch wenn sich das PDF nicht bauen laesst."""
    from app.services import vertrag_pdf

    def kaputt(**_):
        raise RuntimeError("Probe")

    monkeypatch.setattr(vertrag_pdf, "baue", kaputt)
    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    _bezahlt(aufbau)

    _takt()

    [vertrag] = [m for m in aufbau.mails if "Vertragsbest" in str(m["Subject"])]
    assert list(vertrag.iter_attachments()) == []
    inhalt = _text(vertrag)
    assert "Vertragspartner ist Probebetrieb." in inhalt and "{" not in inhalt
    assert "Unten in dieser Mail" in inhalt and "Im Anhang" not in inhalt
    assert _beleg().freigeschaltet_am is not None


def test_die_vertragsmail_traegt_die_echten_entwuerfe_ganz(aufbau, monkeypatch):
    """Die Naht zu den Rechtstexten: die ECHTEN Dateien aus spielerseite/recht/entwurf/,
    als Fassung abgelegt. Jede Zeile kommt in der Mail an, jeder Platzhalter ist gefuellt.
    Die Erwartung setzt die Probe selbst ein - nicht ueber shop_service.setze_ein."""
    import shutil
    from pathlib import Path

    entwurf = Path(__file__).resolve().parents[1] / "spielerseite" / "recht" / "entwurf"
    dateien = ("agb.txt", "widerruf.txt", "widerrufsformular.txt")
    for datei in dateien:
        shutil.copyfile(entwurf / datei, aufbau.recht / FASSUNG / datei)
    sa.gib_frei(monkeypatch, aufbau.recht, FASSUNG)     # neue Dateien, neue Hashes
    werte = {"betreiber_name": "Probebetrieb", "betreiber_anschrift": "Probeweg 1, Probestadt",
             "betreiber_mail": sa.mailadresse("betreiber"), "betreiber_telefon": "0123 456",
             "bearbeitungszeit": "binnen zwei Tagen"}
    with aufbau.engine.begin() as verbindung:
        verbindung.exec_driver_sql(
            "UPDATE shop_einstellungen SET betreiber_anschrift = ?, betreiber_mail = ?, "
            "betreiber_telefon = ?", (werte["betreiber_anschrift"], werte["betreiber_mail"],
                                      werte["betreiber_telefon"]))
    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    _bezahlt(aufbau)

    _takt()

    vertrag = [m for m in aufbau.mails if "Vertragsbest" in str(m["Subject"])]
    assert len(vertrag) == 1
    inhalt = _unterlagen(vertrag[0])
    gezaehlt = 0
    for datei in dateien:
        for zeile in (entwurf / datei).read_text(encoding="utf-8").split(chr(10)):
            if not zeile.strip():
                continue
            for name, wert in werte.items():
                zeile = zeile.replace("{" + name + "}", wert)
            zeile = " ".join(zeile.removeprefix("## ").removeprefix("- ").split())
            assert zeile in inhalt, datei + ": " + zeile[:60]
            gezaehlt += 1
    assert gezaehlt > 100, gezaehlt
    for name in werte:
        assert "{" + name + "}" not in inhalt, name


def test_ohne_vertragsmail_wird_nicht_freigeschaltet(aufbau):
    """DIE TRAGENDE REIHENFOLGE: Scheitert die Vertragsbestaetigung, geht keine Zeile
    an die Konsole. Ohne den Riegel stuende hier eine Goldmark-Buchung."""
    import smtplib

    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    _bezahlt(aufbau)
    aufbau.mailfehler.append(smtplib.SMTPServerDisconnected("weg"))

    _takt()

    assert aufbau.plugin.befehle() == []
    beleg = _beleg()
    assert beleg.vertragsmail_am is None and beleg.freigeschaltet_am is None
    assert "Vertragsbestätigung" in beleg.letzter_fehler
    assert _stand(aufbau) == "bezahlt"


def test_ohne_rechtstexte_der_fassung_keine_vertragsmail(aufbau):
    sa.lege_bestellung(aufbau.engine, NUMMER, fassung="2027-01-01")
    _takt()
    _bezahlt(aufbau)

    _takt()

    assert aufbau.plugin.befehle() == []
    assert not [m for m in aufbau.mails if "Vertragsbest" in str(m["Subject"])]
    assert "2027-01-01" in _beleg().letzter_fehler


def test_ein_schlafender_server_wird_abgewartet(aufbau):
    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    _bezahlt(aufbau)
    aufbau.plugin.laeuft = False

    _takt()

    beleg = _beleg()
    assert beleg.freigeschaltet_am is None and beleg.fehlversuche == 0
    assert "Wartet auf den Server" in beleg.letzter_fehler
    assert _stand(aufbau) == "bezahlt"

    aufbau.plugin.laeuft = True
    _takt()

    assert _beleg().freigeschaltet_am is not None
    assert len([m for m in aufbau.mails if "Vertragsbest" in str(m["Subject"])]) == 1, \
        "die Vertragsmail geht nur einmal"


def test_steht_der_beleg_schon_wird_nicht_noch_einmal_gesendet(aufbau):
    """Vor dem Senden wird gefragt - ein Neustart bucht nicht doppelt."""
    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    _bezahlt(aufbau)
    aufbau.plugin.db.execute("INSERT INTO freischaltungen VALUES (?, 'gold', ?, NULL, 25, ?)",
                             (NUMMER, sa.BESCHENKT, sa.zeit_text()))
    aufbau.plugin.db.commit()
    aufbau.plugin.buche(sa.BESCHENKT, 25, "goldkauf")

    _takt()

    assert aufbau.plugin.befehle() == []
    assert _beleg().freigeschaltet_am is not None


def test_ohne_beleg_des_plugins_haelt_der_takt_nach_der_grenze_an(aufbau):
    from app.services.shop_takt_service import GRENZE_VERSUCHE

    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    _bezahlt(aufbau)
    aufbau.plugin.schreibt = False
    ntfy_vorher = len(aufbau.ntfy)

    for _ in range(GRENZE_VERSUCHE + 2):
        _takt()

    assert len(aufbau.plugin.befehle()) == GRENZE_VERSUCHE
    beleg = _beleg()
    assert beleg.fehlversuche == GRENZE_VERSUCHE and beleg.freigeschaltet_am is None
    assert "angehalten" in beleg.letzter_fehler
    assert len(aufbau.ntfy) == ntfy_vorher + 1, "der Betreiber erfaehrt es einmal"


def test_eine_zeile_nur_aus_geprueften_teilen(aufbau):
    """Eine Goldmarkzahl ueber der Schranke des Plugins erreicht die Konsole nicht."""
    from app.db.session import SessionLocal
    from app.models.shop_bestellung import ShopBestellung

    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    _bezahlt(aufbau)
    with SessionLocal() as db:
        db.get(ShopBestellung, NUMMER).goldmark = 2_000_000
        db.commit()

    _takt()

    assert aufbau.plugin.befehle() == []
    assert "Goldmark" in _beleg().letzter_fehler


def test_zahlung_wird_nur_einmal_bestaetigt(aufbau):
    from app.db.session import SessionLocal
    from app.services import shop_service

    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    _bezahlt(aufbau)
    with SessionLocal() as db:
        ok, satz = shop_service.bestaetige_zahlung(db, NUMMER, aufbau.user_id)
    assert ok is False and "schon bezahlt" in satz


# ------------------------------------------------------------------ Gutschein

def test_der_gutschein_geht_als_hash_in_die_konsole_und_als_code_in_die_mail(aufbau):
    from app.db.session import SessionLocal
    from app.models.audit_log import AuditLog
    from app.services import shop_service

    sa.lege_bestellung(aufbau.engine, NUMMER, art="gutschein", artikel="gutschein_5")
    _takt()
    _bezahlt(aufbau)

    _takt()

    with SessionLocal() as db:
        code = shop_service.leite_code_ab(shop_service.gutschein_geheimnis(db), NUMMER)
        audit = " ".join(str(z.details) for z in db.query(AuditLog).all())
    pruefsumme = hashlib.sha256(code.encode("ascii")).hexdigest()
    assert aufbau.plugin.befehle() == [
        "freimarken freischaltung gutschein " + NUMMER + " " + pruefsumme + " 25"]
    fertig = [m for m in aufbau.mails if "Gutschein" in str(m["Subject"])]
    assert len(fertig) == 1
    assert shop_service.anzeigeform(code) in _text(fertig[0])
    # Der Klartext steht NIRGENDS sonst: nicht im Audit, nicht in ntfy, nicht im Beleg.
    for verboten in (code, shop_service.anzeigeform(code)):
        assert verboten not in audit
        assert all(verboten not in n["rumpf"].decode("utf-8") for n in aufbau.ntfy)
        assert verboten not in " ".join(aufbau.plugin.befehle())
    beleg = _beleg()
    assert code not in (beleg.letzter_fehler + beleg.inhalt + beleg.rechte_bis)


def test_ein_fremder_beleg_beim_plugin_haelt_an(aufbau):
    """Steht zur Nummer ein Beleg mit ANDEREM Inhalt, wird nicht freigeschaltet."""
    sa.lege_bestellung(aufbau.engine, NUMMER, art="gutschein", artikel="gutschein_5")
    _takt()
    _bezahlt(aufbau)
    aufbau.plugin.db.execute(
        "INSERT INTO freischaltungen VALUES (?, 'gutschein', NULL, ?, 25, ?)",
        (NUMMER, "0" * 64, sa.zeit_text()))
    aufbau.plugin.db.commit()

    _takt()

    beleg = _beleg()
    assert beleg.freigeschaltet_am is None
    assert "ANDEREM Inhalt" in beleg.letzter_fehler
    assert aufbau.plugin.befehle() == []
    assert not [m for m in aufbau.mails if "Gutschein" in str(m["Subject"])]


def test_eine_gescheiterte_vertragsmail_wartet_immer_laenger(aufbau, monkeypatch):
    """Dreimal gleich nacheinander, dann 5, 10, 20 ... Minuten Abstand - und sie geht hinaus,
    sobald das Postfach wieder da ist. Vorher kam jede Minute ein Versuch, ohne Ende."""
    import smtplib

    from app.services import shop_takt_service as takt

    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    _bezahlt(aufbau)
    jetzt = {"wert": takt._jetzt()}
    monkeypatch.setattr(takt, "_jetzt", lambda: jetzt["wert"])
    aufbau.mailfehler.append(smtplib.SMTPServerDisconnected("weg"))
    vorher = len(aufbau.reihe)
    for minute in range(1, 41):
        jetzt["wert"] += timedelta(minutes=1)
        _takt()
    versuche = [r for r in aufbau.reihe[vorher:] if r[0] == "mail"]
    assert len(versuche) == 6                         # Minute 1, 2, 3, 8, 18 und 38
    assert "Vertragsbestätigung" in _beleg().letzter_fehler
    aufbau.mailfehler.clear()
    jetzt["wert"] += timedelta(hours=1)
    _takt()
    assert _beleg().vertragsmail_am is not None and takt._MAIL_WARTET == {}


def test_passt_der_hash_nicht_mehr_geht_keine_codemail(aufbau):
    """Freigeschaltet, aber die Mail kam nicht hinaus - und dann aendert sich das
    Geheimnis. Der neu abgeleitete Code waere einer, den /gutschein nicht kennt."""
    import smtplib

    from app.db.session import SessionLocal
    from app.models.app_setting import AppSetting
    from app.services import ai_secret_service, shop_service

    sa.lege_bestellung(aufbau.engine, NUMMER, art="gutschein", artikel="gutschein_5")
    _takt()
    _bezahlt(aufbau)
    aufbau.plugin.laeuft = False
    _takt()                                   # Vertragsmail hinaus, Server schlaeft
    aufbau.plugin.laeuft = True
    aufbau.mailfehler.append(smtplib.SMTPServerDisconnected("weg"))
    _takt()                                   # freigeschaltet, Codemail gescheitert
    beleg = _beleg()
    assert beleg.freigeschaltet_am is not None and beleg.fertigmail_am is None
    aufbau.mailfehler.clear()
    with SessionLocal() as db:
        zeile = db.query(AppSetting).filter_by(key=shop_service.EINSTELLUNG_GEHEIMNIS).one()
        zeile.value = ai_secret_service.verschluessele(bytes(range(32)).hex())
        db.commit()

    _takt()

    assert not [m for m in aufbau.mails if "Gutschein" in str(m["Subject"])]
    beleg = _beleg()
    assert beleg.fertigmail_am is None and "angehalten" in beleg.letzter_fehler


# ------------------------------------------------------------------ Mitgliedschaft

def _mitglieder(server_id):
    from app.db.session import SessionLocal
    from app.models.freimarken_mitgliedschaft import FreimarkenMitgliedschaft

    with SessionLocal() as db:
        zeilen = db.query(FreimarkenMitgliedschaft).filter_by(server_id=server_id).all()
        for z in zeilen:
            db.expunge(z)
        return zeilen


def _utc(wert):
    return wert.replace(tzinfo=timezone.utc) if wert.tzinfo is None else wert


def test_eine_mitgliedschaft_legt_zeilen_an_und_sendet_rechte(aufbau):
    sa.lege_bestellung(aufbau.engine, NUMMER, art="mitgliedschaft", artikel="foerderer_30",
                       preis=1000, goldmark=0, tage=30, stufe="foerderer",
                       rechte=sa.RECHTE_FOERDERER)
    _takt()
    _bezahlt(aufbau)
    vorher = datetime.now(timezone.utc)

    bericht = _takt()

    assert bericht["fehler"] == [], bericht
    zeilen = sorted(_mitglieder(aufbau.server_id), key=lambda z: z.zuschlag_name)
    paare = [(z.zuschlag_name, z.zuschlag_zahl) for z in zeilen]
    assert paare == [("gruppe", 1), ("parzellen", 2)]
    for zeile in zeilen:
        assert zeile.spieler_kennung == sa.BESCHENKT
        assert zeile.zahlung_beleg == NUMMER and zeile.zahlung_herkunft == "PayPal (Shop)"
        assert abs((_utc(zeile.bis) - vorher - timedelta(days=30)).total_seconds()) < 60
    # DER PLUGIN-WEG [Teil 8 P1]: je Knoten EINE setze-Zeile mit der Bestellnummer als
    # Beleg - und der Stufenknoten, den der Takt aus der Stufe anhaengt.
    ende = int(_utc(_beleg().mitglied_bis).timestamp())
    assert aufbau.plugin.befehle() == [
        "freimarken mitglied setze " + NUMMER + " " + sa.BESCHENKT + " " + knoten + " "
        + str(ende)
        for knoten in ("freimarken.extra.parzellen.2", "freimarken.extra.gruppe.1",
                       "freimarken.welt.vogtei", "freimarken.mitgliedsstufe.foerderer")]
    assert all(g["user_id"] == aufbau.user_id for g in aufbau.plugin.gesendet)
    rechte = aufbau.plugin.mitgliedsrechte()
    assert sorted(rechte) == ["freimarken.extra.gruppe.1", "freimarken.extra.parzellen.2",
                              "freimarken.mitgliedsstufe.foerderer", "freimarken.welt.vogtei"]
    for bis in rechte.values():
        assert abs((bis - vorher - timedelta(days=30)).total_seconds()) < 60
    spiegel = sa.zeilen(aufbau.engine, "SELECT spieler, stufe FROM mitglieder_spiegel")
    assert spiegel == [{"spieler": sa.BESCHENKT, "stufe": "foerderer"}]
    beleg = _beleg()
    assert beleg.rechte_gesetzt_am is not None and beleg.fertigmail_am is not None


def test_eine_verlaengerung_haengt_die_tage_an(aufbau):
    """Zweimal Foerderer: das zweite Ende = erstes Ende + 30 Tage, und das Plugin fuehrt
    danach GENAU dieses Ende (es nimmt kein Maximum - der Manager rechnet)."""
    for nummer in (NUMMER, NUMMER_2):
        sa.lege_bestellung(aufbau.engine, nummer, art="mitgliedschaft",
                           artikel="foerderer_30", preis=1000, goldmark=0, tage=30,
                           stufe="foerderer", rechte=sa.RECHTE_FOERDERER)
    _takt()
    _bezahlt(aufbau, NUMMER)
    _takt()
    _bezahlt(aufbau, NUMMER_2)
    aufbau.plugin.gesendet.clear()

    _takt()

    parzellen = sorted((z for z in _mitglieder(aufbau.server_id)
                        if z.zuschlag_name == "parzellen"), key=lambda z: _utc(z.bis))
    assert len(parzellen) == 2
    abstand = _utc(parzellen[1].bis) - _utc(parzellen[0].bis)
    assert abs((abstand - timedelta(days=30)).total_seconds()) < 60
    assert _utc(parzellen[1].seit) < _utc(parzellen[0].bis), \
        "seit = jetzt, nicht altes Ende - sonst gaelte die Zeile erst spaeter"
    zeilen = aufbau.plugin.befehle()
    assert len(zeilen) == 4
    assert all(z.split(" ")[3] == NUMMER_2 for z in zeilen), "der Beleg der Verlaengerung"
    for knoten, bis in aufbau.plugin.mitgliedsrechte().items():
        assert abs((bis - _utc(parzellen[1].bis)).total_seconds()) < 2, knoten
        assert bis - datetime.now(timezone.utc) > timedelta(days=59), knoten


def test_der_spiegel_zeigt_die_hoechste_laufende_stufe(aufbau):
    """Zwei laufende Stufen entstehen im Shop nicht mehr - ein Stufenwechsel haelt an,
    solange die erste laeuft. Von Hand schon; dann zeigt der Spiegel die hoechste und
    wechselt von selbst, wenn sie endet."""
    from app.db.session import SessionLocal
    from app.models.shop_bestellung import ShopBestellung

    sa.lege_bestellung(aufbau.engine, NUMMER, art="mitgliedschaft", artikel="foerderer_30",
                       preis=1000, goldmark=0, tage=30, stufe="foerderer",
                       rechte=sa.RECHTE_FOERDERER)
    sa.lege_bestellung(aufbau.engine, NUMMER_2, art="mitgliedschaft", artikel="stifter_30",
                       preis=2000, goldmark=0, tage=30, stufe="stifter",
                       rechte=sa.RECHTE_STIFTER)
    _takt()
    _bezahlt(aufbau, NUMMER)
    _takt()
    # Die Foerderzeit voruebergehend beendet, damit der Stifter durchgeht ...
    with SessionLocal() as db:
        foerderer = db.get(ShopBestellung, NUMMER)
        ende = foerderer.mitglied_bis
        foerderer.mitglied_bis = datetime.now(timezone.utc) - timedelta(minutes=1)
        db.commit()
    _bezahlt(aufbau, NUMMER_2)
    _takt()
    assert _beleg(NUMMER_2).freigeschaltet_am is not None
    # ... und wieder eingesetzt: Jetzt laufen beide.
    with SessionLocal() as db:
        db.get(ShopBestellung, NUMMER).mitglied_bis = ende
        db.commit()
    _takt()

    assert sa.zeilen(aufbau.engine, "SELECT stufe FROM mitglieder_spiegel") == [
        {"stufe": "stifter"}]

    # Die Stifterzeit ist vorbei - danach gilt die laufende Foerderzeit.
    with SessionLocal() as db:
        db.get(ShopBestellung, NUMMER_2).mitglied_bis = (datetime.now(timezone.utc)
                                                         - timedelta(minutes=1))
        db.commit()
    _takt()

    assert sa.zeilen(aufbau.engine, "SELECT stufe FROM mitglieder_spiegel") == [
        {"stufe": "foerderer"}]


# ------------------------------------------------------------------ Kaffeekasse, Storno

def test_die_kaffeekasse_schaltet_nichts_frei(aufbau):
    sa.lege_bestellung(aufbau.engine, NUMMER, art="kaffeekasse", artikel="kaffeekasse",
                       preis=300, goldmark=0)
    _takt()
    _bezahlt(aufbau)

    _takt()

    assert aufbau.plugin.befehle() == []
    assert _beleg().freigeschaltet_am is not None
    assert _stand(aufbau) == "freigeschaltet"
    assert [m for m in aufbau.mails if "Danke" in str(m["Subject"])]


def test_ein_storno_kommt_auf_der_seite_an(aufbau):
    from app.db.session import SessionLocal
    from app.services import shop_service

    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    with SessionLocal() as db:
        ok, satz = shop_service.storniere(db, NUMMER, aufbau.user_id)
    assert ok, satz

    _takt()

    assert _stand(aufbau) == "storniert"
    with SessionLocal() as db:
        ok, _ = shop_service.bestaetige_zahlung(db, NUMMER, aufbau.user_id)
    assert ok is False, "eine stornierte Bestellung wird nicht mehr bezahlt"


def test_nach_der_vertragsmail_gibt_es_kein_storno(aufbau):
    from app.db.session import SessionLocal
    from app.services import shop_service

    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    _bezahlt(aufbau)
    aufbau.plugin.laeuft = False
    _takt()
    assert _beleg().vertragsmail_am is not None

    with SessionLocal() as db:
        ok, satz = shop_service.storniere(db, NUMMER, aufbau.user_id)

    assert ok is False and "Vertragsbestätigung" in satz


def test_stornierte_belege_gehen_nach_der_frist(aufbau):
    from app.db.session import SessionLocal
    from app.models.shop_bestellung import ShopBestellung
    from app.services import shop_service

    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    with SessionLocal() as db:
        shop_service.storniere(db, NUMMER, aufbau.user_id)
        db.get(ShopBestellung, NUMMER).storniert_am = (
            datetime.now(timezone.utc) - timedelta(days=shop_service.frist_storniert_tage() + 1))
        db.commit()
    _takt()
    # r2-1: Im selben Lauf erst die Stornomail, dann der Stand, dann das Aufraeumen.
    assert len(_mails_an_kaeufer(aufbau, "storniert")) == 1, "die Stornomail ist hinaus"
    assert _beleg() is None, "nach der Frist geht der Beleg"
    assert _stand(aufbau) == "storniert", "solange die Seite ihre Zeile hat, bleibt der Stand"

    with aufbau.engine.begin() as verbindung:
        verbindung.exec_driver_sql("DELETE FROM bestellungen")
    _takt()
    assert _stand(aufbau) is None


NUMMER_3 = "FM-CDEFGHJK"
NUMMER_4 = "FM-DEFGHJKL"


def _seite_loescht_stornierte(aufbau, *, tage: int, zurueck: dict[str, int]) -> None:
    """Die Seite mit einer KUERZEREN Frist als der Manager: Ihr eigener Satz
    (spielerseite.shop.EIGEN_STORNIERTE_LOESCHEN) laeuft gegen die Attrappe, nachdem der
    Bestellstand der genannten Nummern um so viele Tage zurueckgestellt ist."""
    from app.services import spielerseite_db_service as sdb
    from spielerseite.shop import EIGEN_STORNIERTE_LOESCHEN

    jetzt = sdb.fuer_datenbank()
    with aufbau.engine.begin() as verbindung:
        for nummer, tage_zurueck in zurueck.items():
            verbindung.exec_driver_sql(
                "UPDATE bestellstand SET geaendert_am = ? WHERE nummer = ?",
                (jetzt - timedelta(days=tage_zurueck), nummer))
        verbindung.exec_driver_sql(EIGEN_STORNIERTE_LOESCHEN,
                                   {"grenze": jetzt - timedelta(days=tage)})


def _auf_der_seite(aufbau) -> list[str]:
    return sorted(z["nummer"] for z in sa.zeilen(aufbau.engine,
                                                 "SELECT nummer FROM bestellungen"))


def test_die_kopie_geht_mit_der_zeile_der_seite(aufbau):
    """Punkt 19: Die Seite loescht nach FMS_STORNIERTE_LOESCHEN_TAGE aus ihrer Umgebung,
    der Manager nach seiner eigenen Frist - die Datenschutzerklaerung sagt fuer die Kopie
    dieselbe zu. Steht die Seite kuerzer (hier 2 Tage gegen 30), geht der stornierte, nie
    bezahlte Beleg mit ihrer Zeile und nicht erst nach der eigenen Frist. Es bleiben: ein
    stornierter, dessen Zeile die Seite noch hat; ein bezahlter (Aufbewahrung) und ein
    offener, auch wenn ihre Zeile auf der Seite fehlt."""
    from app.services import shop_service

    assert shop_service.frist_storniert_tage() > 3, "die eigene Frist greift hier nicht"
    for nummer in (NUMMER, NUMMER_2, NUMMER_3, NUMMER_4):
        sa.lege_bestellung(aufbau.engine, nummer)
    _takt()
    _bezahlt(aufbau, NUMMER_2)
    for nummer in (NUMMER, NUMMER_2, NUMMER_3):
        _storniere(aufbau, nummer)
    _takt()
    assert [_stand(aufbau, n) for n in (NUMMER, NUMMER_2, NUMMER_3, NUMMER_4)] == [
        "storniert", "storniert", "storniert", "eingegangen"]

    _seite_loescht_stornierte(aufbau, tage=2, zurueck={NUMMER: 3, NUMMER_2: 3})
    with aufbau.engine.begin() as verbindung:
        verbindung.exec_driver_sql("DELETE FROM bestellungen WHERE nummer IN (?, ?)",
                                   (NUMMER_2, NUMMER_4))
    assert _auf_der_seite(aufbau) == [NUMMER_3], "der Satz der Seite hat NUMMER geloescht"

    bericht = _takt()

    assert bericht["fehler"] == []
    assert _beleg(NUMMER) is None, "die Kopie ueberlebt die Zeile der Seite nicht"
    assert _beleg(NUMMER_3) is not None, "die Seite hat ihre Zeile noch"
    assert _beleg(NUMMER_2) is not None, "bezahlt bleibt (Aufbewahrung)"
    assert _beleg(NUMMER_4) is not None, "nicht storniert"
    assert _stand(aufbau, NUMMER) is None and _stand(aufbau, NUMMER_3) == "storniert"


def test_ohne_seite_gilt_nur_die_eigene_frist(aufbau, monkeypatch):
    """Punkt 19, Gegenrichtung: Ist die Seite nicht erreichbar, weiss der Manager nicht, welche
    Zeilen sie noch hat - dann loescht er nur nach der eigenen Frist und keinen Beleg auf
    Verdacht. NUMMER_3 steht auf der Seite noch; NUMMER_2 ist ueber die eigene Frist."""
    from app.db.session import SessionLocal
    from app.models.shop_bestellung import ShopBestellung
    from app.services import shop_service
    from app.services import spielerseite_db_service as sdb

    for nummer in (NUMMER_2, NUMMER_3):
        sa.lege_bestellung(aufbau.engine, nummer)
    _takt()
    for nummer in (NUMMER_2, NUMMER_3):
        _storniere(aufbau, nummer)
    _takt()
    with SessionLocal() as db:
        db.get(ShopBestellung, NUMMER_2).storniert_am = (
            datetime.now(timezone.utc) - timedelta(days=shop_service.frist_storniert_tage() + 1))
        db.commit()

    def keine_seite():
        raise sdb.SpielerseiteDbFehler("Probe: Die Spielerseite ist nicht erreichbar.")

    monkeypatch.setattr(sdb, "_engine_holen", keine_seite)
    bericht = _takt()

    assert any(f.startswith("aufraeumen: ") for f in bericht["fehler"]), bericht["fehler"]
    assert _beleg(NUMMER_2) is None, "die eigene Frist gilt weiter"
    assert _beleg(NUMMER_3) is not None, "ohne Antwort der Seite geht kein Beleg"


def test_ausgeschaltet_raeumt_der_takt_trotzdem_auf(aufbau):
    """g3-F4: Die Datenschutzerklaerung sagt fuer die Kopie die Frist der Seite zu - auch
    wenn der Betreiber den Takt ausschaltet. Dann laeuft das Aufraeumen allein: Die Kopie
    geht mit der Zeile der Seite (NUMMER) und nach der eigenen Frist (NUMMER_2, deren
    Stornomail noch vor dem Ausschalten hinaus ist); gesendet wird nichts, und die offene
    NUMMER_3 bleibt. Ab Werk, ohne Beleg, fragt der Takt die Seite gar nicht
    (test_ab_werk_tut_der_takt_nichts)."""
    from app.db.session import SessionLocal
    from app.models.shop_bestellung import ShopBestellung
    from app.services import shop_service

    for nummer in (NUMMER, NUMMER_2, NUMMER_3):
        sa.lege_bestellung(aufbau.engine, nummer)
    _takt()
    for nummer in (NUMMER, NUMMER_2):
        _storniere(aufbau, nummer)
    _takt()
    with SessionLocal() as db:
        shop_service.setze_takt(db, False)
        db.get(ShopBestellung, NUMMER_2).storniert_am = (
            datetime.now(timezone.utc) - timedelta(days=shop_service.frist_storniert_tage() + 1))
        db.commit()
    with aufbau.engine.begin() as verbindung:
        verbindung.exec_driver_sql("DELETE FROM bestellungen WHERE nummer = ?", (NUMMER,))
    gesendet = (len(aufbau.mails), len(aufbau.ntfy), len(aufbau.reihe))

    bericht = _takt()

    assert bericht["an"] is False and bericht["fehler"] == []
    assert _beleg(NUMMER) is None, "die Kopie ueberlebt die Zeile der Seite nicht"
    assert _beleg(NUMMER_2) is None, "die eigene Frist gilt auch ausgeschaltet"
    assert _beleg(NUMMER_3) is not None, "offen - das Aufraeumen nimmt nur stornierte"
    assert _stand(aufbau, NUMMER) is None and _stand(aufbau, NUMMER_3) == "eingegangen"
    assert (len(aufbau.mails), len(aufbau.ntfy), len(aufbau.reihe)) == gesendet


def _alt_storniert(nummer=NUMMER):
    """Das Storno liegt laenger zurueck als die eigene Frist."""
    from app.db.session import SessionLocal
    from app.models.shop_bestellung import ShopBestellung
    from app.services import shop_service

    with SessionLocal() as db:
        db.get(ShopBestellung, nummer).storniert_am = (
            datetime.now(timezone.utc) - timedelta(days=shop_service.frist_storniert_tage() + 1))
        db.commit()


def test_ein_storno_bei_ausgeschaltetem_takt_wartet_auf_die_stornomail(aufbau):
    """r2-1: Bei ausgeschaltetem Takt storniert (die Route fragt den Takt nicht), und die
    eigene Frist ist um. Die Kopie BLEIBT: Ohne sie ginge die Stornomail nie, und die Seite
    zeigte fuer immer "eingegangen" - _spiegle_stand ueberspringt Nummern ohne Kopie.
    Eingeschaltet kommen Mail und Stand im selben Lauf nach, und erst danach geht sie."""
    from app.db.session import SessionLocal
    from app.services import shop_service

    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    with SessionLocal() as db:
        shop_service.setze_takt(db, False)
    _storniere(aufbau)
    _alt_storniert()

    bericht = _takt()

    assert bericht["an"] is False and bericht["fehler"] == []
    assert _beleg() is not None, "die Kopie wartet auf die Stornomail"
    assert _mails_an_kaeufer(aufbau, "storniert") == [] and _stand(aufbau) == "eingegangen"

    with SessionLocal() as db:
        shop_service.setze_takt(db, True)
    assert _takt()["fehler"] == []
    assert len(_mails_an_kaeufer(aufbau, "storniert")) == 1
    assert _stand(aufbau) == "storniert", "gespiegelt vor dem Aufraeumen"
    assert _beleg() is None, "Mail hinaus und Frist um - die Kopie geht"


def test_eine_gescheiterte_stornomail_haelt_die_kopie_ueber_die_frist(aufbau):
    """r2-1: Der Takt laeuft wieder nach langer Pause, das Storno ist aelter als die Frist,
    und der erste Versuch der Stornomail scheitert. Das Aufraeumen im selben Lauf laesst
    die Kopie stehen - der naechste Versuch braucht ihre Adresse."""
    import smtplib

    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    _storniere(aufbau)
    _alt_storniert()
    aufbau.mailfehler.append(smtplib.SMTPAuthenticationError(535, b"nein"))

    assert _takt()["fehler"] == []

    beleg = _beleg()
    assert beleg is not None and beleg.storno_fehlversuche == 1 and beleg.storno_mail_am is None
    assert _stand(aufbau) == "storniert"

    # Der Riegel "erst nach GRENZE_VERSUCHE aufgegeben" im Loeschsatz: Der Takt geht aus,
    # bevor der naechste Versuch laeuft, und der eine Fehlversuch liegt laenger als die
    # Frist zurueck. Ein Fehlversuch ist nicht "aufgegeben" - die Kopie wartet weiter.
    from app.db.session import SessionLocal
    from app.services import shop_service

    with SessionLocal() as db:
        shop_service.setze_takt(db, False)
    _stornomail_zurueck(minuten=(shop_service.frist_storniert_tage() + 1) * 24 * 60)
    assert _takt()["fehler"] == []
    beleg = _beleg()
    assert beleg is not None and beleg.storno_fehlversuche == 1, (
        "ein Fehlversuch ist nicht aufgegeben - die Kopie wartet auf die Stornomail")


def test_eine_aufgegebene_stornomail_haelt_kopie_und_knopf_bis_zur_frist_danach(aufbau,
                                                                                client):
    """m2-F1: Der Takt war laenger als die Frist aus, ein Storno fiel in diese Zeit, und
    nach dem Einschalten scheitert die Stornomail dreimal. Im dritten Lauf geht die
    Meldung "Bitte den Kaeufer selbst benachrichtigen - der Grund steht im Manager unter
    Bestellungen" hinaus; Kopie, Adresse, Grund und Knopf muessen dann noch da sein. Nach
    dem Aufgeben zaehlt die Frist ab dem LETZTEN Fehlversuch: eine Stunde vor ihrem Ende
    bleibt die Kopie, eine Stunde danach geht sie - "aufgegeben" ist auch "erledigt",
    sonst bliebe die Kopie einer abgewiesenen Adresse fuer immer stehen."""
    import smtplib

    from app.services import shop_service
    from app.services.shop_takt_service import GRENZE_VERSUCHE

    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    _storniere(aufbau)
    _alt_storniert()
    aufbau.mailfehler.append(smtplib.SMTPRecipientsRefused({}))
    for _ in range(GRENZE_VERSUCHE - 1):
        _takt()
        _stornomail_zurueck(minuten=60)
    ntfy_vorher = len(aufbau.ntfy)

    _takt()

    assert len(aufbau.ntfy) == ntfy_vorher + 1, "die Meldung ist hinaus"
    beleg = _beleg()
    assert beleg is not None and beleg.storno_fehlversuche == GRENZE_VERSUCHE, (
        "aufgegeben - die Kopie bleibt im Lauf der Meldung")
    with pytest.MonkeyPatch.context() as flicken:
        # Mit Postfach verlangt die Anmeldung einen Code (test_anmeldung.py) - hier geht es
        # um die Seite dahinter.
        flicken.setattr("app.services.anmeldung_service.postfach_da", lambda db: False)
        assert client.post("/login", data={"username": "chef", "password": "Egal12345!"},
                           follow_redirects=False).status_code == 303
    seite = client.get("/bestellungen").text
    assert 'action="/bestellungen/stornomail"' in seite
    assert sa.mailadresse("kaeufer") in seite
    assert "nach " + str(GRENZE_VERSUCHE) + " Versuchen aufgegeben" in seite

    frist_minuten = shop_service.frist_storniert_tage() * 24 * 60
    _stornomail_zurueck(minuten=frist_minuten - 60)
    _takt()
    assert _beleg() is not None, "eine Stunde vor der Frist nach dem letzten Versuch"

    _stornomail_zurueck(minuten=120)
    _takt()
    assert _beleg() is None, "die Frist nach dem letzten Versuch ist um - die Kopie geht"


def test_eine_aufgegebene_stornomail_ohne_zeitpunkt_zaehlt_ab_dem_storno(aufbau):
    """m2-F1, der Rand: Ein aufgegebener Beleg ohne Zeitpunkt des letzten Fehlversuchs
    zaehlt die Frist ab dem Storno, sonst bliebe er fuer immer stehen. Heute schreibt das
    kein Weg - der Takt setzt Zahl und Zeitpunkt zusammen, "Stornomail erneut versuchen"
    nimmt beide zurueck -, darum steht der Zustand hier von Hand."""
    from app.db.session import SessionLocal
    from app.models.shop_bestellung import ShopBestellung
    from app.services.shop_takt_service import GRENZE_VERSUCHE

    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    _storniere(aufbau)
    with SessionLocal() as db:
        beleg = db.get(ShopBestellung, NUMMER)
        beleg.storno_fehlversuche = GRENZE_VERSUCHE
        beleg.storno_fehlversuch_am = None
        db.commit()

    _takt()
    assert _beleg() is not None, "die Frist ab dem Storno ist nicht um"

    _alt_storniert()
    _takt()
    assert _beleg() is None, "ohne Zeitpunkt zaehlt die Frist ab dem Storno"


# ------------------------------------------------------------------ Menue

def test_der_menuezaehler_kommt_aus_dem_takt(aufbau):
    from app.db.session import SessionLocal
    from app.services import shop_service, shop_takt_service

    sa.lege_bestellung(aufbau.engine, NUMMER)
    sa.lege_bestellung(aufbau.engine, NUMMER_2)
    _takt()
    assert shop_takt_service.offene_bestellungen() == 2

    with SessionLocal() as db:
        shop_service.setze_takt(db, False)
    _takt()
    assert shop_takt_service.offene_bestellungen() is None, \
        "ein ausgeschalteter Takt weiss die Zahl nicht - eine 0 waere eine Luege"


def test_eine_abgelaufene_rechtezeile_geht_nicht_hinaus(aufbau):
    """Lag der Server laenger als die Laufzeit still, ist das geplante Ende vorbei.
    Eine Zeile mit einem vergangenen Ende geht dann nicht an die Konsole - das Plugin
    naehme sie als "endet jetzt", und der Kaeufer bekaeme nichts."""
    from app.db.session import SessionLocal
    from app.models.shop_bestellung import ShopBestellung

    sa.lege_bestellung(aufbau.engine, NUMMER, art="mitgliedschaft", artikel="foerderer_30",
                       preis=1000, goldmark=0, tage=30, stufe="foerderer",
                       rechte=sa.RECHTE_FOERDERER)
    _takt()
    _bezahlt(aufbau)
    aufbau.plugin.laeuft = False
    _takt()
    with SessionLocal() as db:
        beleg = db.get(ShopBestellung, NUMMER)
        vorbei = (datetime.now(timezone.utc) - timedelta(hours=1)).isoformat()
        beleg.rechte_bis = json.dumps({k: vorbei for k in json.loads(beleg.rechte_bis)})
        db.commit()
    aufbau.plugin.laeuft = True
    aufbau.plugin.gesendet.clear()

    _takt()

    assert aufbau.plugin.befehle() == []
    beleg = _beleg()
    assert beleg.freigeschaltet_am is None and "Rechtezeile" in beleg.letzter_fehler


# ------------------------------------------------------- Reparaturrunde 1 (Teil C)

def _mitglied_bestellen(aufbau, nummer, stufe, tage=30):
    rechte = {"foerderer": sa.RECHTE_FOERDERER, "stifter": sa.RECHTE_STIFTER}[stufe]
    sa.lege_bestellung(aufbau.engine, nummer, art="mitgliedschaft", artikel=stufe + "_30",
                       preis=1000, goldmark=0, tage=tage, stufe=stufe, rechte=rechte)


def _mails_an_kaeufer(aufbau, wort):
    return [m for m in aufbau.mails
            if _an(m) == sa.mailadresse("kaeufer") and wort in str(m["Subject"])]


@pytest.mark.parametrize("erste,zweite", [("foerderer", "stifter"),
                                          ("stifter", "foerderer")])
def test_eine_andere_stufe_haelt_an_solange_die_erste_laeuft(aufbau, erste, zweite):
    """R3: Eine andere Stufe beginnt erst nach dem Ende der laufenden. Angehalten wird
    VOR der Vertragsmail - so laesst sich die Bestellung noch stornieren."""
    from app.db.session import SessionLocal
    from app.services import shop_service
    from app.services.shop_takt_service import GRENZE_VERSUCHE

    _mitglied_bestellen(aufbau, NUMMER, erste)
    _mitglied_bestellen(aufbau, NUMMER_2, zweite)
    _takt()
    _bezahlt(aufbau, NUMMER)
    _takt()
    ende = _utc(_beleg(NUMMER).mitglied_bis)
    assert _beleg(NUMMER).freigeschaltet_am is not None
    _bezahlt(aufbau, NUMMER_2)
    aufbau.plugin.gesendet.clear()
    ntfy_vorher = len(aufbau.ntfy)

    _takt()

    beleg = _beleg(NUMMER_2)
    assert beleg.letzter_fehler == ("Stufenwechsel: Stufe " + erste + " läuft noch bis "
                                    + ende.strftime("%d.%m.%Y %H:%M")
                                    + " UTC - bitte von Hand klären.")
    assert beleg.fehlversuche == GRENZE_VERSUCHE
    assert beleg.freigeschaltet_am is None and beleg.fertigmail_am is None
    assert beleg.vertragsmail_am is None and beleg.mitglied_bis is None
    assert aufbau.plugin.gesendet == [], "keine Rechtezeile der zweiten Stufe"
    assert not [z for z in _mitglieder(aufbau.server_id) if z.zahlung_beleg == NUMMER_2]
    assert len(aufbau.ntfy) == ntfy_vorher + 1, "der Betreiber erfährt es"
    with SessionLocal() as db:
        ok, satz = shop_service.storniere(db, NUMMER_2, aufbau.user_id)
    assert ok, satz


def test_zwei_zugleich_bezahlte_stufen_kommen_nicht_beide_durch(aufbau):
    """Auch eine Stufe, deren Plan schon steht und die nur auf den Server wartet, laeuft.
    Zaehlte nur das Freigeschaltete, kaemen beide durch, sobald der Server erwacht."""
    _mitglied_bestellen(aufbau, NUMMER, "foerderer")
    _mitglied_bestellen(aufbau, NUMMER_2, "stifter")
    _takt()
    _bezahlt(aufbau, NUMMER)
    _bezahlt(aufbau, NUMMER_2)
    aufbau.plugin.laeuft = False

    _takt()

    erster = _beleg(NUMMER)
    assert erster.mitglied_bis is not None and erster.freigeschaltet_am is None
    assert _beleg(NUMMER_2).letzter_fehler.startswith("Stufenwechsel: Stufe foerderer ")
    assert not [z for z in _mitglieder(aufbau.server_id) if z.zahlung_beleg == NUMMER_2]

    aufbau.plugin.laeuft = True
    _takt()

    assert _beleg(NUMMER).freigeschaltet_am is not None
    assert _beleg(NUMMER_2).freigeschaltet_am is None
    assert not [b for b in aufbau.plugin.befehle() if "parzellen.4" in b]


def test_die_rechte_kommen_aus_der_bestellung_nicht_aus_dem_sortiment(aufbau):
    """R4: Die Seite friert die Rechte mit der Bestellung ein (bestellungen.rechte). Das
    Sortiment von JETZT nennt andere - geliefert wird, was bestellt wurde."""
    sa.lege_artikel(aufbau.engine, "foerderer_30", art="mitgliedschaft",
                    rechte=sa.RECHTE_STIFTER, preis=1000, tage=30, stufe="foerderer")
    _mitglied_bestellen(aufbau, NUMMER, "foerderer")

    _takt()

    assert _beleg().rechte == sa.RECHTE_FOERDERER
    _bezahlt(aufbau)
    _takt()
    paare = sorted((z.zuschlag_name, z.zuschlag_zahl) for z in _mitglieder(aufbau.server_id))
    assert paare == [("gruppe", 1), ("parzellen", 2)]


@pytest.mark.parametrize("art,felder,zeile", [
    ("goldmark", {"artikel": "gold_5", "goldmark": 31}, "  Gutschrift:    31 Goldmark"),
    ("gutschein", {"artikel": "gutschein_5", "goldmark": 31}, "  Gutschrift:    31 Goldmark"),
    ("mitgliedschaft", {"artikel": "foerderer_30", "goldmark": 0, "tage": 45,
                        "stufe": "foerderer", "rechte": sa.RECHTE_FOERDERER},
     "  Laufzeit:      45 Tage, endet von selbst - kein Abo"),
])
def test_eingang_und_vertrag_nennen_was_gebucht_wird(aufbau, art, felder, zeile):
    """R4: Gebucht wird nach den Spalten goldmark bzw. tage, nicht nach dem freien Text
    in Name und Inhalt. Beide Mails nennen diese Zahl in einer eigenen Zeile."""
    sa.lege_bestellung(aufbau.engine, NUMMER, art=art, **felder)
    _takt()
    _bezahlt(aufbau)
    aufbau.plugin.laeuft = False

    _takt()

    eingang = _mails_an_kaeufer(aufbau, "eingegangen")
    vertrag = _mails_an_kaeufer(aufbau, "Vertragsbest")
    assert len(eingang) == 1 and len(vertrag) == 1
    for mail in (eingang[0], vertrag[0]):
        zeilen = _text(mail).split(chr(10))
        assert zeile in zeilen, zeilen[:14]
    zeilen = _text(vertrag[0]).split(chr(10))
    assert zeilen.index(zeile) == zeilen.index("  Inhalt:        Inhalt von "
                                                + felder["artikel"]) + 1


def test_die_kaffeekasse_hat_keine_leere_zeile_fuer_das_gebuchte(aufbau):
    """Die Kaffeekasse bucht nichts - ihre {gebucht}-Zeile entfaellt ganz."""
    sa.lege_bestellung(aufbau.engine, NUMMER, art="kaffeekasse", artikel="kaffeekasse",
                       preis=300, goldmark=0)

    _takt()

    zeilen = _text(_mails_an_kaeufer(aufbau, "eingegangen")[0]).split(chr(10))
    stelle = zeilen.index("  Artikel:       Artikel kaffeekasse")
    assert zeilen[stelle + 1].startswith("  Empfänger:"), zeilen[stelle:stelle + 3]
    assert not any("{gebucht}" in z or "Gutschrift" in z for z in zeilen)


def test_die_vertragsmail_nennt_das_erloeschen_einer_mitgliedschaft(aufbau):
    """R6: Kaestchen (c) und die Zeile der Vertragsmail sagen, dass eine Mitgliedschaft
    mit dem Ende ihrer Laufzeit vollstaendig erbracht ist (Paragraf 356 Abs. 4)."""
    _mitglied_bestellen(aufbau, NUMMER, "foerderer")
    _takt()
    _bezahlt(aufbau)

    _takt()

    inhalt = _text(_mails_an_kaeufer(aufbau, "Vertragsbest")[0])
    assert ("Eine Mitgliedschaft ist außerdem vollständig erbracht, wenn ihre Laufzeit "
            "endet; damit erlischt dein Widerrufsrecht.") in inhalt


def test_die_gutscheinmail_nennt_den_server_zum_einloesen(aufbau):
    """R6: Wer den Code bekommt, muss wissen, WO er ihn einloest."""
    sa.lege_bestellung(aufbau.engine, NUMMER, art="gutschein", artikel="gutschein_5")
    _takt()
    _bezahlt(aufbau)

    _takt()

    inhalt = _text(_mails_an_kaeufer(aufbau, "Gutschein")[0])
    assert "auf den Server stadt." in inhalt and "  /gutschein " in inhalt


def test_ein_schlafender_server_kostet_weder_audit_noch_konsolenaufruf(aufbau):
    """R7: Vor dem Senden fragt der Takt, ob der Prozess laeuft. Je Takt eine
    Auditzeile verdraengte sonst ueber Nacht die echten Korrekturen aus dem Protokoll."""
    from app.db.session import SessionLocal
    from app.models.audit_log import AuditLog
    from app.services import shop_service

    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    _bezahlt(aufbau)
    aufbau.plugin.laeuft = False

    for _ in range(3):
        _takt()

    with SessionLocal() as db:
        zahl = db.query(AuditLog).filter_by(action=shop_service.AKTION_FREISCHALTUNG).count()
    assert zahl == 0
    assert aufbau.plugin.gesendet == []
    beleg = _beleg()
    assert beleg.letzter_fehler.startswith("Wartet auf den Server") and beleg.fehlversuche == 0

    aufbau.plugin.laeuft = True
    _takt()

    with SessionLocal() as db:
        zeilen = [z.details for z in db.query(AuditLog).filter_by(
            action=shop_service.AKTION_FREISCHALTUNG)]
    assert len(zeilen) == 1 and NUMMER in zeilen[0]
    assert _beleg().freigeschaltet_am is not None


def test_ein_herabgestufter_bestaetiger_haelt_an_und_ein_super_admin_gibt_frei(aufbau):
    """R7: Die Stufenpruefung lehnt den Bestaetiger ab - das ist kein Warten, sondern ein
    Anhalten mit Meldung. 'Erneut versuchen' macht den Klickenden zum Bestaetiger."""
    from app.db.session import SessionLocal
    from app.models.audit_log import AuditLog
    from app.models.user import User
    from app.services import shop_service
    from app.services.shop_takt_service import GRENZE_VERSUCHE

    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    _bezahlt(aufbau)
    with SessionLocal() as db:
        db.get(User, aufbau.user_id).role = "admin"
        db.commit()
        zweite = _nutzer(db, "super_admin", "zweite").id
    ntfy_vorher = len(aufbau.ntfy)

    _takt()
    _takt()

    beleg = _beleg()
    assert beleg.fehlversuche == GRENZE_VERSUCHE and beleg.freigeschaltet_am is None
    assert beleg.letzter_fehler.startswith("Der Bestätiger darf die Freischaltung nicht "
                                           "mehr senden (")
    assert "Super-Admin" in beleg.letzter_fehler
    assert aufbau.plugin.gesendet == []
    assert len(aufbau.ntfy) == ntfy_vorher + 1, "einmal gemeldet, nicht jeden Takt"
    with SessionLocal() as db:
        assert db.query(AuditLog).filter_by(action="server.console_command_denied").count() == 0

    with SessionLocal() as db:
        ok, satz = shop_service.erneut_versuchen(db, NUMMER, zweite)
    assert ok, satz
    assert _beleg().bezahlt_von_user_id == zweite
    _takt()

    assert _beleg().freigeschaltet_am is not None
    assert [g["user_id"] for g in aufbau.plugin.gesendet] == [zweite]


def test_ein_storno_wartet_auf_die_laufende_vertragsmail(aufbau, monkeypatch):
    """R7: Waehrend die Vertragsbestaetigung hinausgeht, wartet ein Storno am Schloss -
    und trifft danach keine Zeile mehr. Ohne Schloss stuende die Bestellung storniert da,
    und der Kaeufer haette trotzdem die Vertragsmail."""
    import threading

    from app.db.session import SessionLocal
    from app.services import meldung_service, shop_service

    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    _bezahlt(aufbau)
    aufbau.plugin.laeuft = False
    bisher = meldung_service._smtp_senden
    ergebnis: dict = {}
    faeden: list = []

    def storno():
        with SessionLocal() as db:
            ergebnis["storno"] = shop_service.storniere(db, NUMMER, aufbau.user_id)

    def mail_mit_storno(host, port, verfahren, benutzer, kennwort, nachricht):
        if "Vertragsbest" in str(nachricht["Subject"]) and not faeden:
            faden = threading.Thread(target=storno, daemon=True)
            faeden.append(faden)
            faden.start()
            faden.join(timeout=1.0)
            ergebnis["wartete"] = faden.is_alive()
        bisher(host, port, verfahren, benutzer, kennwort, nachricht)

    monkeypatch.setattr(meldung_service, "_smtp_senden", mail_mit_storno)

    _takt()
    faeden[0].join(timeout=10)

    assert ergebnis["wartete"] is True, "das Storno wartet, solange die Mail hinausgeht"
    assert ergebnis["storno"][0] is False and "Vertragsbestätigung" in ergebnis["storno"][1]
    beleg = _beleg()
    assert beleg.vertragsmail_am is not None and beleg.storniert_am is None


def test_erneut_versuchen_hebt_eine_einlese_sperre_nur_auf_wenn_sie_jetzt_besteht(
        aufbau, monkeypatch):
    """R7: 'Nicht bearbeitet' wird nur aufgehoben, wenn der Beleg die Pruefung beim
    Einlesen jetzt besteht - ein Klick macht aus einer unbekannten Stufe keine bekannte."""
    from app.db.session import SessionLocal
    from app.services import shop_service
    from app.services.shop_takt_service import GRENZE_VERSUCHE

    sa.lege_bestellung(aufbau.engine, NUMMER, art="mitgliedschaft", artikel="zauber_30",
                       preis=1000, goldmark=0, tage=30, stufe="zauberer",
                       rechte=sa.RECHTE_FOERDERER)
    _takt()
    vorher = _beleg()
    assert vorher.letzter_fehler == "Nicht bearbeitet: Die Stufe der Mitgliedschaft ist unbekannt."
    assert vorher.fehlversuche == GRENZE_VERSUCHE

    with SessionLocal() as db:
        ok, satz = shop_service.erneut_versuchen(db, NUMMER, aufbau.user_id)

    assert (ok, satz) == (False, "Weiterhin nicht bearbeitet: Die Stufe der Mitgliedschaft "
                                 "ist unbekannt.")
    nachher = _beleg()
    assert (nachher.fehlversuche, nachher.letzter_fehler) == (GRENZE_VERSUCHE,
                                                              vorher.letzter_fehler)
    _takt()
    assert aufbau.mails == [] and aufbau.ntfy == [], "weiter nie gemeldet"

    monkeypatch.setattr(shop_service, "stufen", lambda: ["foerderer", "stifter", "zauberer"])
    with SessionLocal() as db:
        ok, satz = shop_service.erneut_versuchen(db, NUMMER, aufbau.user_id)
    assert ok, satz
    assert (_beleg().fehlversuche, _beleg().letzter_fehler) == (0, "")


def test_eine_unbekannte_art_wird_weder_bestaetigt_noch_freigeschaltet(aufbau):
    """R7: Eine Art, die der Takt nicht kennt, galt als 'nichts zu liefern' - mit
    Vertragsmail und 'freigeschaltet'. Jetzt haelt sie vor der Vertragsmail an (C5):
    gemeldet, und zwar EINMAL - nur vermerkt stuende sie jeden Takt wieder da, und der
    Betreiber erfuhre nie davon."""
    from app.db.session import SessionLocal
    from app.models.shop_bestellung import ShopBestellung
    from app.services.shop_takt_service import GRENZE_VERSUCHE

    jetzt = datetime.now(timezone.utc)
    with SessionLocal() as db:
        db.add(ShopBestellung(
            nummer=NUMMER, spieler=sa.KAEUFER, empfaenger=sa.BESCHENKT,
            empfaenger_name="Bertha", artikel="zauber", art="zauber", name="Zauber",
            inhalt="Zauber", preis_cent=500, mail=sa.mailadresse("kaeufer"),
            fassung=FASSUNG, eingang_mail_am=jetzt, gemeldet_am=jetzt, bezahlt_am=jetzt,
            bezahlt_von_user_id=aufbau.user_id))
        db.commit()

    bericht = _takt()
    _takt()

    assert bericht["fehler"] == [], bericht
    beleg = _beleg()
    assert beleg.freigeschaltet_am is None and beleg.vertragsmail_am is None
    assert beleg.letzter_fehler.startswith("Die Art 'zauber' kennt der Takt nicht")
    assert beleg.fehlversuche == GRENZE_VERSUCHE, "angehalten"
    assert len(aufbau.ntfy) == 1, "gemeldet - einmal, nicht jeden Takt"
    assert [_an(m) for m in aufbau.mails] == [sa.mailadresse("betreiber")], (
        "nur die Meldung an den Betreiber, keine Mail an den Kaeufer")
    assert aufbau.plugin.gesendet == []


def test_ein_beleg_ohne_gutschrift_haelt_an(aufbau):
    """R7 (plugin-3): Das Plugin legt ERST den Beleg an und bucht DANN. Wirft die Buchung,
    steht ein Beleg ohne Gold da - der Takt sieht das an goldbuchungen und haelt an,
    statt 'freigeschaltet' zu mailen. Eine Gutschrift desselben Betrags von gestern
    zaehlt nicht (sie liegt weit vor dem Fenster UHRENSPIEL); eine von Hand nachgebuchte
    (freimarken goldgeld) schon. Eine Gutschrift INNERHALB des Fensters, die zu einem
    anderen Beleg gehoert, haelt test_eine_gutschrift_zaehlt_nur_fuer_einen_beleg."""
    from app.db.session import SessionLocal
    from app.services import shop_service
    from app.services.shop_takt_service import GRENZE_VERSUCHE

    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    _bezahlt(aufbau)
    aufbau.plugin.bucht = False
    aufbau.plugin.buche(sa.BESCHENKT, 25, "goldkauf",
                        datetime.now(timezone.utc) - timedelta(days=1))
    ntfy_vorher = len(aufbau.ntfy)

    _takt()          # gesendet, der Beleg steht, die Gutschrift fehlt: noch kein Anhalten

    beleg = _beleg()
    assert beleg.freigeschaltet_am is None and beleg.fehlversuche == 0
    assert beleg.letzter_fehler.startswith("Gesendet, der Beleg steht beim Plugin")

    _takt()          # im naechsten Takt: angehalten und gemeldet

    beleg = _beleg()
    assert beleg.freigeschaltet_am is None and beleg.fertigmail_am is None
    assert beleg.fehlversuche == GRENZE_VERSUCHE
    assert "keine Gutschrift über 25 Goldmark (Beleg ohne Gold)" in beleg.letzter_fehler
    assert len(aufbau.ntfy) == ntfy_vorher + 1
    assert not _mails_an_kaeufer(aufbau, "Freigeschaltet")
    assert len(aufbau.plugin.befehle()) == 1, "nicht noch einmal gesendet"

    aufbau.plugin.buche(sa.BESCHENKT, 25, "betreiber_goldgutschrift")
    with SessionLocal() as db:
        ok, satz = shop_service.erneut_versuchen(db, NUMMER, aufbau.user_id)
    assert ok, satz
    _takt()

    assert _beleg().freigeschaltet_am is not None
    assert len(_mails_an_kaeufer(aufbau, "Freigeschaltet")) == 1


# ------------------------------------------------------- Reparaturrunde 2 (Teil C)

def test_eine_gutschrift_zaehlt_nur_fuer_einen_beleg(monkeypatch):
    """nC-1: Eine Buchung zeigt auf keine Bestellung. Zwei Belege ueber denselben Betrag
    fuer denselben Spieler kurz nacheinander, aber nur EINE Gutschrift: Der zweite ist
    nicht gebucht - die Buchung des ersten liegt in seinem Fenster und zaehlte sonst
    fuer ihn. Kommt seine eigene dazu, ist er gebucht; eine von gestern zaehlt nie."""
    from app.services import shop_takt_service as takt

    sa.baue_seite(monkeypatch)          # der Zeitwandler fuer sqlite3
    plugin = sa.Plugin(monkeypatch)
    a = datetime.now(timezone.utc).replace(microsecond=0) - timedelta(minutes=10)
    b = a + timedelta(seconds=2)

    def beleg(nummer, spieler, wann):
        plugin.db.execute("INSERT INTO freischaltungen VALUES (?, 'gold', ?, NULL, 25, ?)",
                          (nummer, spieler, sa.zeit_text(wann)))
        plugin.db.commit()
        return plugin.db.execute("SELECT bestellung, art, spieler, code_hash, goldmark, am "
                                 "FROM freischaltungen WHERE bestellung = ?",
                                 (nummer,)).fetchone()

    def vorhanden(zeile):
        return dict(zip(("bestellung", "art", "spieler", "code_hash", "goldmark", "am"),
                        zeile))

    beleg_a = vorhanden(beleg(NUMMER, sa.BESCHENKT, a))
    plugin.buche(sa.BESCHENKT, 25, "goldkauf", a + timedelta(milliseconds=5))
    assert takt._gold_gebucht(None, beleg_a) is True

    beleg_b = vorhanden(beleg(NUMMER_2, sa.BESCHENKT, b))     # die Buchung B warf
    assert takt._gold_gebucht(None, beleg_b) is False, "die Gutschrift von A zaehlt fuer B"

    plugin.buche(sa.BESCHENKT, 25, "goldkauf", b + timedelta(milliseconds=5))
    assert takt._gold_gebucht(None, beleg_b) is True

    plugin.buche(sa.KAEUFER, 25, "goldkauf", a - timedelta(days=1))
    beleg_c = vorhanden(beleg("FM-CDEFGHJK", sa.KAEUFER, a))
    assert takt._gold_gebucht(None, beleg_c) is False, "die Gutschrift von gestern"


def _von_hand(aufbau, zahl, bis):
    """Eine von Hand eingetragene Mitgliedschaft parzellen.<zahl> fuer den Beschenkten."""
    from app.db.session import SessionLocal
    from app.services import freimarken_mitglied_service as fms

    with SessionLocal() as db:
        fms.lege_an(db, server_id=aufbau.server_id, spieler_kennung=sa.BESCHENKT,
                    spieler_name="Bertha", zuschlag_name="parzellen", zuschlag_zahl=zahl,
                    seit=datetime.now(timezone.utc) - timedelta(days=1), bis=bis,
                    grund="von Hand in der Probe")


@pytest.mark.parametrize("bis_in_tagen", [90, None])
def test_eine_von_hand_eingetragene_andere_stufe_haelt_an(aufbau, bis_in_tagen):
    """nC-3: Von Hand eingetragen parzellen.4 (Stifter), im Shop Foerderer (parzellen.2)
    bezahlt - das Plugin nimmt die hoechste Zahl, die bezahlten Tage wirkten bis zum
    Ende der Handzeile nicht, bei einer unbefristeten nie. Angehalten VOR der
    Vertragsmail; stornieren geht noch."""
    from app.db.session import SessionLocal
    from app.services import shop_service
    from app.services.shop_takt_service import GRENZE_VERSUCHE

    bis = None if bis_in_tagen is None else (
        datetime.now(timezone.utc).replace(second=0, microsecond=0)
        + timedelta(days=bis_in_tagen))
    _von_hand(aufbau, 4, bis)
    _mitglied_bestellen(aufbau, NUMMER, "foerderer")
    _takt()
    _bezahlt(aufbau)
    ntfy_vorher = len(aufbau.ntfy)

    _takt()

    beleg = _beleg()
    ende = "unbefristet" if bis is None else "bis " + bis.strftime("%d.%m.%Y %H:%M") + " UTC"
    assert beleg.letzter_fehler == ("Stufenwechsel: von Hand eingetragen parzellen.4 läuft "
                                    "noch " + ende + " - bitte von Hand klären.")
    assert beleg.fehlversuche == GRENZE_VERSUCHE
    assert beleg.vertragsmail_am is None and beleg.freigeschaltet_am is None
    assert aufbau.plugin.gesendet == [], "keine Rechtezeile"
    assert not [z for z in _mitglieder(aufbau.server_id) if z.zahlung_beleg == NUMMER]
    assert len(aufbau.ntfy) == ntfy_vorher + 1, "der Betreiber erfährt es"
    with SessionLocal() as db:
        ok, satz = shop_service.storniere(db, NUMMER, aufbau.user_id)
    assert ok, satz


def test_eine_von_hand_eingetragene_gleiche_stufe_wird_verlaengert(aufbau):
    """nC-3, Gegenprobe: Eine Handzeile parzellen.2 ist dieselbe Stufe - Foerderer haengt
    seine Tage an ihr Ende, wie bisher. Eine ABGELAUFENE Handzeile parzellen.4 haelt
    nichts an.

    Punkte 15 und 16 (Betreiberentscheidung 01.12.2026): ALLE gekauften Rechte haengen am
    Handende - auch gruppe.1 und die Welt, die die Handzeile nicht nennt. Und das
    gemeldete Ende (mitglied_bis: Mail, Abzeichen, Sperren) ist genau dieses Ende. Je
    Knoten gerechnet endeten gruppe.1 und die Welt bei jetzt+30, gemeldet waere jetzt+40."""
    jetzt = datetime.now(timezone.utc)
    _von_hand(aufbau, 2, jetzt + timedelta(days=10))
    _von_hand(aufbau, 4, jetzt - timedelta(minutes=1))
    _mitglied_bestellen(aufbau, NUMMER, "foerderer")
    _takt()
    _bezahlt(aufbau)

    _takt()

    beleg = _beleg()
    assert beleg.freigeschaltet_am is not None, beleg.letzter_fehler
    neu = [z for z in _mitglieder(aufbau.server_id)
           if z.zahlung_beleg == NUMMER and z.zuschlag_name == "parzellen"]
    assert [z.zuschlag_zahl for z in neu] == [2]
    soll = jetzt + timedelta(days=40)
    assert abs((_utc(neu[0].bis) - soll).total_seconds()) < 60
    gruppe = [z for z in _mitglieder(aufbau.server_id)
              if z.zahlung_beleg == NUMMER and z.zuschlag_name == "gruppe"]
    assert len(gruppe) == 1
    assert abs((_utc(gruppe[0].bis) - soll).total_seconds()) < 60, "gruppe.1 am Handende"
    plan = json.loads(beleg.rechte_bis)
    welt = datetime.fromisoformat(plan["freimarken.welt.vogtei"])
    assert abs((_utc(welt) - soll).total_seconds()) < 60, "die Welt am Handende"
    assert abs((_utc(beleg.mitglied_bis) - soll).total_seconds()) < 60
    assert len(set(plan.values())) == 1, "EIN Ende fuer alle Knoten: " + str(plan)
    enden = {b.split(" ")[-1] for b in aufbau.plugin.befehle()
             if b.startswith("freimarken mitglied setze ")}
    assert len(enden) == 1, "jede Rechtezeile mit demselben Ende: " + str(enden)


def test_die_mail_sagt_bei_einem_tag_tag(aufbau):
    """C4: Bei einem Tag die Einzahl - wie die Uebersicht der Seite; ab zwei 'Tage'."""
    for nummer, tage in ((NUMMER, 1), (NUMMER_2, 2)):
        sa.lege_bestellung(aufbau.engine, nummer, art="mitgliedschaft",
                           artikel="foerderer_30", preis=1000, goldmark=0, tage=tage,
                           stufe="foerderer", rechte=sa.RECHTE_FOERDERER)

    _takt()

    for nummer, zeile in ((NUMMER, "  Laufzeit:      1 Tag, endet von selbst - kein Abo"),
                          (NUMMER_2, "  Laufzeit:      2 Tage, endet von selbst - kein Abo")):
        mails = [m for m in _mails_an_kaeufer(aufbau, "eingegangen")
                 if nummer in str(m["Subject"])]
        assert len(mails) == 1, nummer
        assert zeile in _text(mails[0]).split(chr(10)), nummer


# ------------------------------------------------------- Sichtung Shop (01.12.2026)

def _storniere(aufbau, nummer=NUMMER):
    from app.db.session import SessionLocal
    from app.services import shop_service

    with SessionLocal() as db:
        ok, satz = shop_service.storniere(db, nummer, aufbau.user_id)
    assert ok, satz


def test_ein_storno_schickt_dem_kaeufer_genau_eine_mail_aus_dem_takt(aufbau):
    """Punkt 1 (Betreiberentscheidung 01.12.2026): Jedes Storno geht dem Kaeufer zu. Die
    Mail kommt aus dem Takt und nicht aus der Route, und genau eine je Bestellung."""
    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    vorher = len(aufbau.mails)

    _storniere(aufbau)
    assert len(aufbau.mails) == vorher, "das Storno selbst schickt nichts"
    _takt()
    _takt()

    storno = _mails_an_kaeufer(aufbau, "storniert")
    assert len(storno) == 1
    assert str(storno[0]["Subject"]) == "Deine Bestellung " + NUMMER + " ist storniert"
    inhalt = _text(storno[0])
    assert "Bitte zahle für diese Bestellung nichts mehr." in inhalt
    assert "erstatten wir dir nach unseren AGB" not in inhalt
    assert "{" not in inhalt and "Probebetrieb" in inhalt
    assert _beleg().storno_mail_am is not None
    assert _stand(aufbau) == "storniert"


def test_ein_bezahltes_storno_nennt_die_erstattung_und_bleibt_ein_bezahlter_beleg(aufbau):
    """Punkte 1 und 3: Bestaetigt und vor dem naechsten Takt storniert (etwa nach einem
    Stufenwechsel) - die Mail sagt die Erstattung nach den AGB zu. Der Stand der Seite geht
    UEBER 'bezahlt' nach 'storniert': bezahlt_am steht, und die Seite loescht die
    Bestellung nicht wie eine unbezahlte nach der Frist - ihr eigener Loeschsatz laeuft
    hier mit einer Frist, die der Stand schon ueberschritten hat (g2-F3)."""
    from app.db.session import SessionLocal
    from app.models.shop_bestellung import ShopBestellung
    from app.services import shop_service
    from app.services import spielerseite_db_service as sdb

    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    _bezahlt(aufbau)
    _storniere(aufbau)
    assert _stand(aufbau) == "eingegangen", "der Takt hat den Stand noch nicht nachgezogen"

    _takt()

    inhalt = _text(_mails_an_kaeufer(aufbau, "storniert")[0])
    assert ("Deine Zahlung von 5,00 € erstatten wir dir nach unseren AGB unverzüglich"
            in inhalt.split(chr(10)))
    assert "nichts mehr" not in inhalt
    assert aufbau.plugin.befehle() == [] and not _mails_an_kaeufer(aufbau, "Vertragsbest")
    zeile = sa.zeilen(aufbau.engine, "SELECT zustand, bezahlt_am FROM bestellstand")[0]
    assert zeile["zustand"] == "storniert"
    bezahlt = sdb.als_zeit(zeile["bezahlt_am"])
    assert bezahlt is not None, "eine bestaetigte Zahlung ist ein Beleg"
    assert abs((bezahlt - _utc(_beleg().bezahlt_am)).total_seconds()) < 0.001

    # Der Stand steht seit 3 Tagen auf 'storniert', die Seite loescht nach 2: Ohne
    # bezahlt_am im Stand naehme ihr Satz die Bestellung mit.
    _seite_loescht_stornierte(aufbau, tage=2, zurueck={NUMMER: 3})
    assert NUMMER in _auf_der_seite(aufbau), "die Seite behaelt den bezahlten Beleg"

    with SessionLocal() as db:
        db.get(ShopBestellung, NUMMER).storniert_am = (
            datetime.now(timezone.utc) - timedelta(days=shop_service.frist_storniert_tage() + 1))
        db.commit()
    _takt()
    assert _beleg() is not None, "bezahlt bleibt (Aufbewahrung)"


def test_auch_eine_angehaltene_bestellung_bekommt_die_stornomail(aufbau):
    """Punkt 1: Gerade eine angehaltene Bestellung wird storniert ('bitte von Hand
    klaeren') - die Grenze der Fehlversuche haelt die Stornomail nicht auf."""
    from app.db.session import SessionLocal
    from app.models.shop_bestellung import ShopBestellung
    from app.services.shop_takt_service import GRENZE_VERSUCHE

    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    _bezahlt(aufbau)
    with SessionLocal() as db:
        beleg = db.get(ShopBestellung, NUMMER)
        beleg.fehlversuche = GRENZE_VERSUCHE
        beleg.letzter_fehler = "Stufenwechsel: Probe - bitte von Hand klären."
        db.commit()
    _storniere(aufbau)

    _takt()

    assert len(_mails_an_kaeufer(aufbau, "storniert")) == 1


def _stornomail_zurueck(*, minuten, nummer=NUMMER):
    """Die Zeit seit dem letzten Fehlversuch der Stornomail waechst um ``minuten``, ohne
    eine Uhr anzufassen: Sein Zeitpunkt am Beleg rueckt zurueck (wie _zeit_vergeht)."""
    from app.db.session import SessionLocal
    from app.models.shop_bestellung import ShopBestellung

    with SessionLocal() as db:
        beleg = db.get(ShopBestellung, nummer)
        if beleg is not None and beleg.storno_fehlversuch_am is not None:
            beleg.storno_fehlversuch_am = (_utc(beleg.storno_fehlversuch_am)
                                           - timedelta(minutes=minuten))
            db.commit()


def _stornoversuche(aufbau, nummer=NUMMER):
    """Jeder Versuch der Stornomail - mitgeschrieben VOR dem Wurf (mail_merken im Aufbau)."""
    return [s for art, s in aufbau.reihe
            if art == "mail" and s == "Deine Bestellung " + nummer + " ist storniert"]


def test_eine_gescheiterte_stornomail_kommt_nach_dem_abstand_wieder(aufbau):
    """Punkt 1: Scheitert die Mail, steht der Grund am Beleg, und nach dem Abstand versucht
    der Takt es wieder - der Stempel kommt erst mit der angekommenen Mail."""
    import smtplib

    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    _storniere(aufbau)
    aufbau.mailfehler.append(smtplib.SMTPAuthenticationError(535, b"nein"))

    _takt()

    beleg = _beleg()
    assert beleg.storno_mail_am is None and beleg.letzter_fehler.startswith("Stornomail: ")
    aufbau.mailfehler.clear()
    _stornomail_zurueck(minuten=60)
    _takt()
    assert len(_mails_an_kaeufer(aufbau, "storniert")) == 1
    assert _beleg().storno_mail_am is not None


def test_ein_kurzer_ausfall_des_postfachs_kostet_keine_stornomail(aufbau):
    """r2-2: Drei Takte binnen drei Minuten, das Postfach faellt dabei aus - EIN Versuch,
    nicht aufgegeben, nichts gemeldet. Der naechste Versuch wartet eine Stunde: nach 59
    Minuten noch nicht, nach 60 Minuten ja. Gezaehlt je Takt, waere die Mail nach drei
    Minuten fuer immer verloren - "Erneut versuchen" gibt es fuer stornierte nicht."""
    import smtplib

    from app.services.shop_takt_service import ABSTAND_STORNOMAIL, GRENZE_VERSUCHE

    assert ABSTAND_STORNOMAIL == timedelta(hours=1), "Betreiberentscheidung: eine Stunde"
    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    _storniere(aufbau)
    aufbau.mailfehler.append(smtplib.SMTPAuthenticationError(535, b"nein"))
    ntfy_vorher = len(aufbau.ntfy)

    _takt()
    for _ in range(2):
        _stornomail_zurueck(minuten=1)
        _takt()

    beleg = _beleg()
    assert len(_stornoversuche(aufbau)) == 1
    assert beleg.storno_fehlversuche == 1 < GRENZE_VERSUCHE and beleg.storno_mail_am is None
    assert len(aufbau.ntfy) == ntfy_vorher, "nichts aufgegeben, nichts gemeldet"

    _stornomail_zurueck(minuten=57)
    _takt()
    assert len(_stornoversuche(aufbau)) == 1, "59 Minuten - noch kein zweiter Versuch"
    _stornomail_zurueck(minuten=1)
    _takt()
    assert len(_stornoversuche(aufbau)) == 2, "nach der Stunde der zweite"
    assert _beleg().storno_fehlversuche == 2


def test_eine_stornomail_gibt_nach_der_grenze_auf_und_meldet_es_einmal(aufbau):
    """g2-F4: Ein bezahltes Storno loescht keine Frist - eine dauerhaft abgewiesene Adresse
    kostete sonst fuer immer jede Minute einen Versuch beim Postfach. Nach GRENZE_VERSUCHE
    ist Schluss: EINE Meldung an den Betreiber (nur Nummer, Art, Betrag), danach kein
    Versuch mehr. Was vorher am Beleg stand - hier der Grund des Anhaltens -, bleibt im
    Vermerk stehen."""
    import smtplib

    from app.db.session import SessionLocal
    from app.models.shop_bestellung import ShopBestellung
    from app.services.shop_takt_service import GRENZE_VERSUCHE

    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    _bezahlt(aufbau)
    with SessionLocal() as db:
        beleg = db.get(ShopBestellung, NUMMER)
        beleg.fehlversuche = GRENZE_VERSUCHE
        beleg.letzter_fehler = "Stufenwechsel: Probe - bitte von Hand klären."
        db.commit()
    _storniere(aufbau)
    aufbau.mailfehler.append(smtplib.SMTPRecipientsRefused({}))
    ntfy_vorher = len(aufbau.ntfy)

    # r2-2: Zwischen zwei Takten vergeht jedesmal der ganze Abstand - auch danach kommt
    # nach der Grenze kein Versuch mehr.
    for _ in range(GRENZE_VERSUCHE + 2):
        _takt()
        _stornomail_zurueck(minuten=60)

    assert len(_stornoversuche(aufbau)) == GRENZE_VERSUCHE == 3
    beleg = _beleg()
    assert beleg.storno_mail_am is None and beleg.storno_fehlversuche == GRENZE_VERSUCHE
    assert beleg.letzter_fehler == (
        "Stornomail: nach 3 Versuchen aufgegeben - Das Postfach nimmt die "
        "Empfängeradresse nicht an (SMTPRecipientsRefused). Bitte den Käufer selbst "
        "benachrichtigen. | Davor: Stufenwechsel: Probe - bitte von Hand klären.")
    assert len(aufbau.ntfy) == ntfy_vorher + 1, "gemeldet - einmal, nicht jeden Takt"
    meldung = json.loads(aufbau.ntfy[-1]["rumpf"])
    assert meldung["title"] == "Stornomail nicht zugestellt: " + NUMMER
    assert NUMMER + " (Goldmark, 5,00 EUR)" in meldung["message"]
    assert sa.mailadresse("kaeufer") not in aufbau.ntfy[-1]["rumpf"].decode("utf-8")


def test_der_vermerk_der_stornomail_zaehlt_mit_und_behaelt_den_grund(aufbau):
    """g2-F4, die Versuche davor: Jeder Vermerk nennt den Versuch und laesst den Grund
    von vorher stehen - auch der zweite, der seinen eigenen Vorgaenger ersetzt."""
    import smtplib

    from app.db.session import SessionLocal
    from app.models.shop_bestellung import ShopBestellung

    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    with SessionLocal() as db:
        db.get(ShopBestellung, NUMMER).letzter_fehler = "Eingangsmail: Probe."
        db.commit()
    _storniere(aufbau)
    aufbau.mailfehler.append(smtplib.SMTPAuthenticationError(535, b"nein"))

    _takt()
    _stornomail_zurueck(minuten=60)
    _takt()

    assert _beleg().letzter_fehler == (
        "Stornomail: Das Postfach weist Benutzer oder Kennwort ab (SMTPAuthenticationError)."
        " (Versuch 2 von 3) | Davor: Eingangsmail: Probe.")


def test_stornomail_erneut_versuchen_sendet_im_naechsten_takt(aufbau):
    """r2-2: Aufgegeben, das Postfach geht wieder, und der Super-Admin klickt "Stornomail
    erneut versuchen". Zaehlung UND Zeitpunkt des letzten Fehlversuchs gehen auf null - der
    naechste Takt sendet sofort und wartet nicht die Stunde nach dem letzten Fehlversuch
    ab. Der Vermerk des Aufgebens geht, der Grund von vorher bleibt."""
    import smtplib

    from app.db.session import SessionLocal
    from app.models.shop_bestellung import ShopBestellung
    from app.services import shop_service
    from app.services.shop_takt_service import GRENZE_VERSUCHE

    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    with SessionLocal() as db:
        db.get(ShopBestellung, NUMMER).letzter_fehler = "Eingangsmail: Probe."
        db.commit()
    _storniere(aufbau)
    aufbau.mailfehler.append(smtplib.SMTPRecipientsRefused({}))
    for _ in range(GRENZE_VERSUCHE - 1):
        _takt()
        _stornomail_zurueck(minuten=60)
    _takt()
    assert _beleg().storno_fehlversuche == GRENZE_VERSUCHE, "aufgegeben, eben gerade"
    aufbau.mailfehler.clear()
    _takt()
    assert _mails_an_kaeufer(aufbau, "storniert") == [], "aufgegeben bleibt aufgegeben"

    with SessionLocal() as db:
        ok, satz = shop_service.stornomail_erneut(db, NUMMER)
    assert ok, satz
    beleg = _beleg()
    assert (beleg.storno_fehlversuche, beleg.storno_fehlversuch_am) == (0, None)
    assert beleg.letzter_fehler == "Eingangsmail: Probe."

    _takt()

    assert len(_mails_an_kaeufer(aufbau, "storniert")) == 1
    assert _beleg().storno_mail_am is not None


def test_der_bestellstand_traegt_die_zahlungszeit_des_belegs(aufbau):
    """Punkt 20: bezahlt_am der Seite ist die Bestaetigung am Beleg, nicht der Lauf, der
    den Stand nachzieht. Bestaetigt um 23:59 am Monatsende und erst im neuen Monat
    nachgezogen, zaehlte der Kostenbalken der Seite die Zahlung sonst im falschen Monat.
    geaendert_am bleibt die Zeit des Laufs."""
    from app.db.session import SessionLocal
    from app.models.shop_bestellung import ShopBestellung
    from app.services import spielerseite_db_service as sdb

    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    _bezahlt(aufbau)
    monatsende = datetime(2026, 10, 31, 23, 59, tzinfo=timezone.utc)
    with SessionLocal() as db:
        db.get(ShopBestellung, NUMMER).bezahlt_am = monatsende
        db.commit()
    aufbau.plugin.laeuft = False

    _takt()

    zeile = sa.zeilen(aufbau.engine, "SELECT zustand, bezahlt_am, geaendert_am "
                                     "FROM bestellstand")[0]
    assert zeile["zustand"] == "bezahlt"
    assert sdb.als_zeit(zeile["bezahlt_am"]) == monatsende
    assert sdb.als_zeit(zeile["geaendert_am"]) > monatsende + timedelta(days=1)


def test_bringe_stand_schreibt_beide_zeiten_des_belegs(aufbau):
    """Punkt 20, die Freischaltung: Zieht ein spaeterer Lauf beide Schritte nach (die Seite
    war weg), stehen Zahlung und Freischaltung mit den Zeiten des Belegs da."""
    from types import SimpleNamespace

    from app.services import shop_takt_service as takt
    from app.services import spielerseite_db_service as sdb

    with aufbau.engine.begin() as verbindung:
        verbindung.exec_driver_sql("INSERT INTO bestellstand VALUES (?, 'eingegangen', NULL, "
                                   "NULL, ?)", (NUMMER, sa.zeit_text()))
    bezahlt = datetime(2026, 11, 30, 23, 59, tzinfo=timezone.utc)
    frei = datetime(2026, 12, 1, 0, 2, tzinfo=timezone.utc)

    takt._bringe_stand(SimpleNamespace(nummer=NUMMER, bezahlt_am=bezahlt,
                                       freigeschaltet_am=frei), "freigeschaltet")

    zeile = sa.zeilen(aufbau.engine, "SELECT zustand, bezahlt_am, freigeschaltet_am "
                                     "FROM bestellstand")[0]
    assert zeile["zustand"] == "freigeschaltet"
    assert (sdb.als_zeit(zeile["bezahlt_am"]), sdb.als_zeit(zeile["freigeschaltet_am"])) == (
        bezahlt, frei)


def _goldbefehl(nummer):
    return "freimarken freischaltung gold " + nummer + " " + sa.BESCHENKT + " 25"


def _zeit_vergeht(aufbau, dauer):
    """Die Zeit laeuft weiter, ohne eine Uhr anzufassen: Jeder Zeitpunkt, an dem die Reihung
    der Goldbestellungen haengt, rueckt um ``dauer`` zurueck - die Freischaltung am Beleg,
    Belege und Gutschriften beim Plugin. Was danach gesendet wird, steht "spaeter"."""
    from sqlalchemy import select

    from app.db.session import SessionLocal
    from app.models.shop_bestellung import ShopBestellung

    with SessionLocal() as db:
        for beleg in db.scalars(select(ShopBestellung)):
            if beleg.freigeschaltet_am is not None:
                beleg.freigeschaltet_am = _utc(beleg.freigeschaltet_am) - dauer
        db.commit()
    for tabelle, spalte in (("freischaltungen", "am"), ("goldbuchungen", "zeitpunkt")):
        for zeile, wert in aufbau.plugin.db.execute(
                "SELECT rowid, " + spalte + " FROM " + tabelle).fetchall():
            frueher = datetime.fromisoformat(wert).replace(tzinfo=timezone.utc) - dauer
            aufbau.plugin.db.execute("UPDATE " + tabelle + " SET " + spalte + " = ? "
                                     "WHERE rowid = ?", (sa.zeit_text(frueher), zeile))
    aufbau.plugin.db.commit()


def test_eine_zweite_goldbestellung_wartet_auf_die_erste(aufbau):
    """Punkte 9 und 10 (Betreiberentscheidung 01.12.2026): Je Empfaenger und Betrag geht
    EINE Goldbestellung nach der anderen hinaus. Stuenden A und B zugleich unbestaetigt im
    Fenster und scheiterte die Gutschrift von B, hielte A mit an - 2 Belege gegen 1
    Gutschrift. B wartet VOR ihrer Vertragsbestaetigung und nach der Freischaltung von A
    noch ABSTAND_GOLD; danach liegt nichts von A in ihrem Fenster, und gewartet haelt nur
    B an - mit dem Satz fuer EINEN Beleg ohne Gold."""
    from app.db.session import SessionLocal
    from app.services import shop_service
    from app.services.shop_takt_service import ABSTAND_GOLD, GRENZE_VERSUCHE

    sa.lege_bestellung(aufbau.engine, NUMMER)
    sa.lege_bestellung(aufbau.engine, NUMMER_2)
    _takt()
    _bezahlt(aufbau, NUMMER)
    _bezahlt(aufbau, NUMMER_2)
    aufbau.plugin.bucht = False          # die Gutschrift von A kommt erst spaeter an

    _takt()                              # A gesendet, B wartet

    assert aufbau.plugin.befehle() == [_goldbefehl(NUMMER)]
    b = _beleg(NUMMER_2)
    assert b.letzter_fehler.startswith("Wartet auf " + NUMMER + ": "), b.letzter_fehler
    assert b.fehlversuche == 0, "Warten ist kein Fehlversuch"
    assert b.vertragsmail_am is None, "gewartet wird vor der Vertragsbestätigung"

    aufbau.plugin.buche(sa.BESCHENKT, 25, "goldkauf")      # die Gutschrift von A
    _takt()                              # A freigeschaltet - B wartet noch ABSTAND_GOLD

    a, b = _beleg(NUMMER), _beleg(NUMMER_2)
    assert a.freigeschaltet_am is not None and a.fehlversuche == 0, a.letzter_fehler
    assert aufbau.plugin.befehle() == [_goldbefehl(NUMMER)]
    assert "sie ist eben freigeschaltet; diese geht frühestens" in b.letzter_fehler

    _zeit_vergeht(aufbau, ABSTAND_GOLD + timedelta(minutes=1))
    _takt()                              # B gesendet (ohne Gold)
    _takt()                              # B: 1 Beleg, keine Gutschrift

    b = _beleg(NUMMER_2)
    assert aufbau.plugin.befehle() == [_goldbefehl(NUMMER), _goldbefehl(NUMMER_2)]
    assert b.freigeschaltet_am is None and b.fehlversuche == GRENZE_VERSUCHE
    assert "keine Gutschrift über 25 Goldmark (Beleg ohne Gold)" in b.letzter_fehler

    aufbau.plugin.buche(sa.BESCHENKT, 25, "betreiber_goldgutschrift")
    with SessionLocal() as db:
        ok, satz = shop_service.erneut_versuchen(db, NUMMER_2, aufbau.user_id)
    assert ok, satz
    _takt()
    assert _beleg(NUMMER_2).freigeschaltet_am is not None


def test_mehrere_belege_im_fenster_nennen_ihre_zahlen():
    """Punkt 10: Stehen doch zwei Belege im Fenster (etwa eine Zeile von Hand an der
    Konsole), nennt der Haltetext die Zahlen und die Zeile im Serverprotokoll - wer ihm
    folgt, bucht EINMAL nach und nicht je angehaltener Bestellung."""
    from app.services import shop_takt_service as takt

    satz = takt._satz_ohne_gold(25, 2, 1)

    assert ("Beim Plugin stehen für diesen Spieler 2 Belege über 25 Goldmark kurz "
            "nacheinander, aber nur 1 Gutschrift(en) (Beleg ohne Gold)") in satz
    assert "'BELEG OHNE GOLD' im Serverprotokoll" in satz
    assert "Bitte 1-mal von Hand gutschreiben" in satz


def test_eine_goldbestellung_wartet_auch_auf_eine_angehaltene(aufbau):
    """Punkt 9: Auch eine ANGEHALTENE vorige haelt die naechste zurueck - der Kaeufer
    bekommt sein Gold erst nach der Klaerung. Danach geht sie von selbst hinaus, sobald
    ABSTAND_GOLD seit der Freischaltung der vorigen um ist."""
    from app.db.session import SessionLocal
    from app.services import shop_service
    from app.services.shop_takt_service import ABSTAND_GOLD, GRENZE_VERSUCHE

    sa.lege_bestellung(aufbau.engine, NUMMER)
    sa.lege_bestellung(aufbau.engine, NUMMER_2)
    _takt()
    _bezahlt(aufbau, NUMMER)
    _bezahlt(aufbau, NUMMER_2)
    aufbau.plugin.bucht = False

    _takt()
    _takt()                              # A: Beleg ohne Gold - angehalten
    _takt()

    assert _beleg(NUMMER).fehlversuche == GRENZE_VERSUCHE
    assert _beleg(NUMMER_2).letzter_fehler.startswith("Wartet auf " + NUMMER + ": ")
    assert aufbau.plugin.befehle() == [_goldbefehl(NUMMER)]

    aufbau.plugin.bucht = True
    aufbau.plugin.buche(sa.BESCHENKT, 25, "betreiber_goldgutschrift")
    with SessionLocal() as db:
        ok, satz = shop_service.erneut_versuchen(db, NUMMER, aufbau.user_id)
    assert ok, satz
    _takt()
    _zeit_vergeht(aufbau, ABSTAND_GOLD + timedelta(minutes=1))
    _takt()

    assert _beleg(NUMMER).freigeschaltet_am is not None
    assert _beleg(NUMMER_2).freigeschaltet_am is not None
    assert aufbau.plugin.befehle() == [_goldbefehl(NUMMER), _goldbefehl(NUMMER_2)]


def test_die_handgutschrift_der_vorigen_zaehlt_nicht_fuer_die_naechste(aufbau):
    """g2-F1: A haelt mit "Beleg ohne Gold" an, der Betreiber bucht von Hand nach und
    klickt 'Erneut versuchen'. Im naechsten Takt wird A freigeschaltet - ginge B im selben
    Takt hinaus und fehlte auch ihr Gold, laege die Handgutschrift von A in ihrem Fenster
    (der Beleg von A laengst nicht mehr), und B galte ohne Gold als gebucht. B wartet darum
    noch ABSTAND_GOLD; danach gilt nur ihre eigene Zaehlung, und sie haelt an."""
    from app.db.session import SessionLocal
    from app.services import shop_service
    from app.services.shop_takt_service import ABSTAND_GOLD, GRENZE_VERSUCHE

    sa.lege_bestellung(aufbau.engine, NUMMER)
    sa.lege_bestellung(aufbau.engine, NUMMER_2)
    _takt()
    _bezahlt(aufbau, NUMMER)
    _bezahlt(aufbau, NUMMER_2)
    aufbau.plugin.bucht = False          # auch die Gutschrift von B wird fehlen
    _takt()
    _takt()                              # A: Beleg ohne Gold - angehalten
    assert _beleg(NUMMER).fehlversuche == GRENZE_VERSUCHE
    # Der Beleg von A liegt vor dem Fenster eines jetzt gesendeten Belegs, die
    # Handgutschrift gleich danach darin - genau die Lage nach einer spaeten Klaerung.
    _zeit_vergeht(aufbau, timedelta(hours=2))
    aufbau.plugin.buche(sa.BESCHENKT, 25, "betreiber_goldgutschrift")
    with SessionLocal() as db:
        ok, satz = shop_service.erneut_versuchen(db, NUMMER, aufbau.user_id)
    assert ok, satz

    _takt()                              # A freigeschaltet - B darf noch nicht hinaus

    b = _beleg(NUMMER_2)
    assert _beleg(NUMMER).freigeschaltet_am is not None
    assert aufbau.plugin.befehle() == [_goldbefehl(NUMMER)]
    assert b.freigeschaltet_am is None and b.letzter_fehler.startswith(
        "Wartet auf " + NUMMER + ": "), b.letzter_fehler

    _zeit_vergeht(aufbau, ABSTAND_GOLD + timedelta(minutes=1))
    _takt()                              # B gesendet, ohne Gold
    _takt()                              # B: ihre eigene Zaehlung - angehalten

    b = _beleg(NUMMER_2)
    assert aufbau.plugin.befehle() == [_goldbefehl(NUMMER), _goldbefehl(NUMMER_2)]
    assert b.freigeschaltet_am is None and b.fehlversuche == GRENZE_VERSUCHE
    assert "keine Gutschrift über 25 Goldmark (Beleg ohne Gold)" in b.letzter_fehler
    assert len(_mails_an_kaeufer(aufbau, "Freigeschaltet")) == 1, "nur die von A"


def test_eine_wartende_goldbestellung_laesst_sich_stornieren(aufbau):
    """g2-F2: Die Reihung steht VOR der Vertragsbestaetigung, wie der Stufenwechsel. Haengt
    die vorige dauerhaft (hier: ein fremder Beleg beim Plugin, den 'Erneut versuchen' nie
    klaert), laesst sich die wartende noch stornieren - und ihr Satz nennt nur den Ausweg,
    den es gibt: Die vorige hat ihre Vertragsbestaetigung, storniert wird sie nicht mehr."""
    sa.lege_bestellung(aufbau.engine, NUMMER)
    sa.lege_bestellung(aufbau.engine, NUMMER_2)
    _takt()
    _bezahlt(aufbau, NUMMER)
    _bezahlt(aufbau, NUMMER_2)
    aufbau.plugin.db.execute("INSERT INTO freischaltungen VALUES (?, 'gold', ?, NULL, 99, ?)",
                             (NUMMER, sa.BESCHENKT, sa.zeit_text()))
    aufbau.plugin.db.commit()

    _takt()                              # A: fremder Beleg - angehalten; B wartet

    a, b = _beleg(NUMMER), _beleg(NUMMER_2)
    assert a.vertragsmail_am is not None and "ANDEREM Inhalt" in a.letzter_fehler
    assert b.vertragsmail_am is None
    assert len(_mails_an_kaeufer(aufbau, "Vertragsbest")) == 1, "nur die von A"
    assert b.letzter_fehler == (
        "Wartet auf " + NUMMER + ": dieselben 25 Goldmark für denselben Empfänger - erst "
        "wenn sie freigeschaltet ist, geht diese hinaus. Bis dahin lässt sich diese noch "
        "stornieren.")

    _storniere(aufbau, NUMMER_2)
    _takt()

    assert _stand(aufbau, NUMMER_2) == "storniert"
    assert len(_mails_an_kaeufer(aufbau, "storniert")) == 1
    assert aufbau.plugin.befehle() == []


def test_eine_nach_der_freigabe_geaenderte_datei_haelt_die_vertragsmail_an(aufbau):
    """Punkt 17: Die Vertragsbestaetigung traegt nur die Texte einer Fassung, die auf der
    Seite gilt - Tafel freigaben.json, jede Datei mit ihrem SHA-256. Eine nachtraeglich
    geaenderte Datei haelt an und meldet es EINMAL: keine Mail, keine Konsolenzeile."""
    from app.services.shop_takt_service import GRENZE_VERSUCHE

    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    _bezahlt(aufbau)
    (aufbau.recht / FASSUNG / "agb.txt").write_text(
        "## AGB" + chr(10) * 2 + "Nachtraeglich geaendert." + chr(10), encoding="utf-8",
        newline=chr(10))
    ntfy_vorher = len(aufbau.ntfy)

    _takt()
    _takt()

    beleg = _beleg()
    assert beleg.vertragsmail_am is None and beleg.freigeschaltet_am is None
    assert beleg.fehlversuche == GRENZE_VERSUCHE
    assert "'" + FASSUNG + "'" in beleg.letzter_fehler
    assert "freigaben.json" in beleg.letzter_fehler
    assert not _mails_an_kaeufer(aufbau, "Vertragsbest")
    assert aufbau.plugin.befehle() == []
    assert len(aufbau.ntfy) == ntfy_vorher + 1, "gemeldet - einmal, nicht jeden Takt"


# Jede Mail, die der Takt an den Kaeufer schickt: Abschnitt -> Platzhalter, die es NUR
# dort gibt. Hier ausgeschrieben und nicht aus dem Takt gelesen.
MAILS_DES_TAKTS = {
    ("eingang",): ("zahlung",),
    ("vertrag",): ("rechtstexte", "zustimmungen", "unterlagen"),
    ("freigeschaltet", "goldmark"): (),
    ("freigeschaltet", "gutschein"): ("code", "server", "adresse", "anhang"),
    ("freigeschaltet", "mitgliedschaft"): (),
    ("freigeschaltet", "kaffeekasse"): (),
    ("storniert", "unbezahlt"): (),
    ("storniert", "bezahlt"): (),
}


def test_jede_mail_des_takts_steht_ganz_in_der_datei():
    """Die Tafel der Mailtexte (shop_mails.yml): jede Mail mit Betreff und Text, und jeder
    Platzhalter darin ist einer, den der Takt fuellt - ein unbekannter bliebe als
    {name} in der Mail an den Kaeufer stehen."""
    import re
    from types import SimpleNamespace

    from app.services import shop_service
    from app.services import shop_takt_service as takt

    texte = shop_service.mailtexte()
    beleg = SimpleNamespace(nummer=NUMMER, name="n", inhalt="i", art="goldmark",
                            preis_cent=500, empfaenger_name="e", goldmark=25, tage=None,
                            mitglied_bis=None, fassung=FASSUNG, geschenk=True,
                            geschenk_fuer="f", geschenk_von="v", gruss="g")
    gefuellt = set(takt._werte_fuer(beleg, {}, texte))
    assert len(gefuellt) >= 15, sorted(gefuellt)
    gesehen = 0
    for pfad, eigene in MAILS_DES_TAKTS.items():
        abschnitt = texte
        for teil in pfad:
            abschnitt = abschnitt.get(teil) or {}
        betreff, text = str(abschnitt.get("betreff") or ""), str(abschnitt.get("text") or "")
        assert betreff.strip() and text.strip() and abschnitt.get("titel"), pfad
        for name in re.findall(r"\{([a-z_]+)\}", betreff + text):
            assert name in gefuellt or name in eigene, (pfad, name)
        gesehen += 1
    assert gesehen == len(MAILS_DES_TAKTS) == 8
    # Der Absatz {zahlung} der Eingangsmail wird vorher eingesetzt - seine Platzhalter auch.
    assert set(texte["zahlung"]) == {"link", "checkout"}
    for absatz in texte["zahlung"].values():
        assert set(re.findall(r"\{([a-z_]+)\}", absatz)) <= gefuellt


def test_der_nachtrag_der_stornomail_stempelt_alte_stornos(monkeypatch, tmp_path):
    """Punkt 1: Eine vorhandene Datenbank bekommt storno_mail_am per ALTER TABLE. Was
    davor storniert wurde, gilt als erledigt - sonst bekaeme jeder Kaeufer einer alten
    Stornierung beim ersten Takt eine Mail. Ein zweiter Lauf aendert nichts."""
    from sqlalchemy import create_engine, text

    from app.db import init_db

    alt = create_engine("sqlite:///" + (tmp_path / "alt.db").as_posix())
    with alt.begin() as verbindung:
        verbindung.execute(text("CREATE TABLE shop_bestellungen (nummer VARCHAR(16) "
                                "PRIMARY KEY, storniert_am DATETIME)"))
        verbindung.execute(text("INSERT INTO shop_bestellungen VALUES "
                                "('FM-ABCDEFGH', '2026-11-01 10:00:00.000000'), "
                                "('FM-BCDEFGHJ', NULL)"))
    monkeypatch.setattr(init_db, "engine", alt)

    init_db._ensure_shop_schema()
    init_db._ensure_shop_schema()

    with alt.connect() as verbindung:
        zeilen = dict(verbindung.execute(text(
            "SELECT nummer, storno_mail_am FROM shop_bestellungen")).fetchall())
        versuche = dict(verbindung.execute(text(
            "SELECT nummer, storno_fehlversuche FROM shop_bestellungen")).fetchall())
        # r2-2: Der Zeitpunkt des letzten Fehlversuchs - leer, nichts abzuwarten.
        abstand = dict(verbindung.execute(text(
            "SELECT nummer, storno_fehlversuch_am FROM shop_bestellungen")).fetchall())
    alt.dispose()
    assert zeilen == {"FM-ABCDEFGH": "2026-11-01 10:00:00.000000", "FM-BCDEFGHJ": None}
    assert versuche == {"FM-ABCDEFGH": 0, "FM-BCDEFGHJ": 0}
    assert abstand == {"FM-ABCDEFGH": None, "FM-BCDEFGHJ": None}
    assert "_ensure_shop_schema" in init_db.init_db.__code__.co_names


def test_der_nachtrag_der_stornoversuche_stempelt_nichts_nach(monkeypatch, tmp_path):
    """g2-F4: Eine Datenbank, die storno_mail_am schon hat, bekommt storno_fehlversuche
    allein dazu - der Stempel alter Stornos laeuft dabei NICHT noch einmal: Ein Storno von
    gestern, dessen Mail noch aussteht, bliebe sonst ohne Mail."""
    from sqlalchemy import create_engine, text

    from app.db import init_db

    alt = create_engine("sqlite:///" + (tmp_path / "alt.db").as_posix())
    with alt.begin() as verbindung:
        verbindung.execute(text("CREATE TABLE shop_bestellungen (nummer VARCHAR(16) "
                                "PRIMARY KEY, storniert_am DATETIME, storno_mail_am DATETIME)"))
        verbindung.execute(text("INSERT INTO shop_bestellungen VALUES "
                                "('FM-ABCDEFGH', '2026-11-30 10:00:00.000000', NULL)"))
    monkeypatch.setattr(init_db, "engine", alt)

    init_db._ensure_shop_schema()

    with alt.connect() as verbindung:
        zeile = verbindung.execute(text("SELECT storno_mail_am, storno_fehlversuche "
                                        "FROM shop_bestellungen")).fetchone()
    alt.dispose()
    assert tuple(zeile) == (None, 0)


# ------------------------------------------------------- Widerruf und Kuendigung

def _erklaere(aufbau, art, **anders):
    werte = {"nummer": NUMMER, "art": art, "weise": "", "grund": "", "zum": "",
             "name": "Anna Probe", "mail": sa.mailadresse("anna"),
             "eingegangen_am": sa.zeit_text(), **anders}
    with aufbau.engine.begin() as verbindung:
        verbindung.exec_driver_sql(
            "INSERT INTO vertragserklaerungen (" + ", ".join(werte) + ") VALUES ("
            + ", ".join("?" for _ in werte) + ")", tuple(werte.values()))


def _an_anna(aufbau):
    return [m for m in aufbau.mails if _an(m) == sa.mailadresse("anna")]


def test_ein_widerruf_wird_bestaetigt_gemeldet_und_haelt_die_bestellung_an(aufbau):
    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    _bezahlt(aufbau)
    _erklaere(aufbau, "widerruf")
    vorher = len(aufbau.ntfy)

    assert _takt()["fehler"] == []
    assert _takt()["fehler"] == []

    mail, = _an_anna(aufbau)
    assert "Anna Probe" in _text(mail) and NUMMER in _text(mail) and " Uhr " in _text(mail)
    assert len(aufbau.ntfy) == vorher + 1
    assert "Anna" not in aufbau.ntfy[-1]["rumpf"].decode("utf-8")
    beleg = _beleg()
    assert beleg.freigeschaltet_am is None and beleg.letzter_fehler.startswith("Widerrufen")
    assert aufbau.plugin.befehle() == []


def test_eine_kuendigung_nennt_art_und_ende(aufbau):
    _erklaere(aufbau, "kuendigung", weise="ordentlich", zum="2026-12-24")
    _takt()
    mail, = _an_anna(aufbau)
    assert "ordentliche Kündigung" in _text(mail) and "24.12.2026" in _text(mail)


def test_eine_gescheiterte_bestaetigung_wartet_und_kommt_dann(aufbau, monkeypatch):
    from app.services import shop_takt_service

    _erklaere(aufbau, "widerruf")
    aufbau.mailfehler.append(OSError("weg"))
    _takt()
    aufbau.mailfehler.clear()
    _takt()
    assert _an_anna(aufbau) == [], "der Abstand ist noch nicht um"
    monkeypatch.setattr(shop_takt_service, "ABSTAND_BESTAETIGUNG", timedelta(0))
    _takt()
    assert len(_an_anna(aufbau)) == 1


def test_die_kopie_der_erklaerung_geht_mit_der_seite(aufbau):
    from app.db.session import SessionLocal
    from app.models.shop_erklaerung import ShopErklaerung

    _erklaere(aufbau, "widerruf")
    _takt()
    with aufbau.engine.begin() as verbindung:
        verbindung.exec_driver_sql("DELETE FROM vertragserklaerungen")
    _takt()
    with SessionLocal() as db:
        assert db.get(ShopErklaerung, (NUMMER, "widerruf")) is None


def test_ein_widerruf_wird_auch_bei_ausgeschaltetem_takt_bestaetigt(aufbau):
    from app.db.session import SessionLocal
    from app.services import shop_service

    sa.lege_bestellung(aufbau.engine, NUMMER)
    _takt()
    with SessionLocal() as db:
        shop_service.setze_takt(db, False)
    _erklaere(aufbau, "widerruf")
    _takt()
    assert len(_an_anna(aufbau)) == 1


# ------------------------------------------- Teil 8 P1: der Plugin-Weg (mitgliedsbelege)

def _foerderer_bezahlt(aufbau):
    sa.lege_bestellung(aufbau.engine, NUMMER, art="mitgliedschaft", artikel="foerderer_30",
                       preis=1000, goldmark=0, tage=30, stufe="foerderer",
                       rechte=sa.RECHTE_FOERDERER)
    _takt()
    _bezahlt(aufbau)


def test_ohne_beleg_beim_plugin_zaehlt_ein_fehlversuch_je_takt(aufbau):
    """Gesendet ist nicht gebucht: Legt das Plugin keinen Beleg an, ist nichts
    freigeschaltet - und es zaehlt EIN Fehlversuch je Takt, nicht einer je Knoten
    (vier Knoten haetten sonst im ersten Takt angehalten)."""
    _foerderer_bezahlt(aufbau)
    aufbau.plugin.schreibt = False

    _takt()

    beleg = _beleg()
    assert beleg.freigeschaltet_am is None and beleg.rechte_gesetzt_am is None
    assert beleg.fehlversuche == 1, beleg.letzter_fehler
    assert "noch kein Beleg" in beleg.letzter_fehler

    aufbau.plugin.schreibt = True
    _takt()
    beleg = _beleg()
    assert beleg.freigeschaltet_am is not None, beleg.letzter_fehler
    assert len(aufbau.plugin.mitgliedsrechte()) == 4


def test_ein_beleg_mit_anderem_ende_haelt_an(aufbau):
    """Steht beim Plugin derselbe Beleg mit anderem Ende, sendet der Takt nicht und
    haelt an - das Plugin aenderte ohnehin nichts (ABWEICHEND)."""
    _foerderer_bezahlt(aufbau)
    aufbau.plugin.setze_mitglied(NUMMER, sa.BESCHENKT, "freimarken.extra.parzellen.2",
                                 1_000_000)
    aufbau.plugin.gesendet.clear()

    _takt()

    beleg = _beleg()
    assert beleg.freigeschaltet_am is None
    from app.services import shop_takt_service
    assert beleg.fehlversuche >= shop_takt_service.GRENZE_VERSUCHE
    assert "ANDEREM" in beleg.letzter_fehler
    assert aufbau.plugin.befehle() == [], "vor dem abweichenden Beleg geht nichts hinaus"


def test_ein_schlafender_server_kostet_keinen_fehlversuch(aufbau):
    _foerderer_bezahlt(aufbau)
    aufbau.plugin.laeuft = False

    _takt()

    beleg = _beleg()
    assert beleg.freigeschaltet_am is None and beleg.fehlversuche == 0
    assert "Wartet auf den Server" in beleg.letzter_fehler


def test_eine_wiederholung_sendet_nur_die_fehlenden_knoten(aufbau):
    """Ein Lauf, der nach zwei Knoten abbrach: Die schon gesetzten stehen passend beim
    Plugin und gehen nicht noch einmal hinaus."""
    _foerderer_bezahlt(aufbau)
    aufbau.plugin.laeuft = False
    _takt()            # Plan steht, nichts gesendet
    plan = json.loads(_beleg().rechte_bis)
    ende = int(_utc(datetime.fromisoformat(plan["freimarken.extra.parzellen.2"])).timestamp())
    aufbau.plugin.setze_mitglied(NUMMER, sa.BESCHENKT, "freimarken.extra.parzellen.2", ende)
    aufbau.plugin.laeuft = True
    aufbau.plugin.gesendet.clear()

    _takt()

    gesendet = [b.split(" ")[5] for b in aufbau.plugin.befehle()]
    assert "freimarken.extra.parzellen.2" not in gesendet
    assert len(gesendet) == 3
    assert _beleg().freigeschaltet_am is not None


# ------------------------------- Teil 8 P2: Erinnerung, Ablaufmail, Ruecknahme

def _setze_ende(nummer, ende, *, freigeschaltet_vor=None):
    from app.db.session import SessionLocal
    from app.models.shop_bestellung import ShopBestellung

    with SessionLocal() as db:
        beleg = db.get(ShopBestellung, nummer)
        beleg.mitglied_bis = ende
        if freigeschaltet_vor is not None:
            beleg.freigeschaltet_am = datetime.now(timezone.utc) - freigeschaltet_vor
        db.commit()


def _erinnerungen(aufbau):
    return [m for m in aufbau.mails if "endet bald" in str(m["Subject"])]


def test_die_erinnerung_geht_genau_einmal_an_den_kaeufer(aufbau):
    """Sieben Tage vor dem Ende EINE Mail - an die Adresse des Kaeufers, und weil es
    ein Geschenk ist, mit dem Namen des Beschenkten."""
    _foerderer_bezahlt(aufbau)
    _takt()
    assert _beleg().freigeschaltet_am is not None
    assert _erinnerungen(aufbau) == [], "30 Tage vor dem Ende noch keine"

    _setze_ende(NUMMER, datetime.now(timezone.utc) + timedelta(days=3),
                freigeschaltet_vor=timedelta(days=27))
    _takt()
    _takt()

    mails = _erinnerungen(aufbau)
    assert len(mails) == 1, [str(m["Subject"]) for m in aufbau.mails]
    assert _an(mails[0]) == sa.mailadresse("kaeufer")
    beleg = _beleg()
    assert beleg.erinnerung_mail_am is not None
    text = _text(mails[0])
    assert "geschenkt" in text and (beleg.empfaenger_name or "") in text


def test_eine_verlaengerung_verschiebt_die_erinnerung(aufbau):
    """Zwei angehaengte Bestellungen teilen ein Ende: Erinnert wird nur zum Beleg mit
    dem SPAETESTEN Ende - zum alten, bald endenden Beleg geht keine."""
    for nummer in (NUMMER, NUMMER_2):
        sa.lege_bestellung(aufbau.engine, nummer, art="mitgliedschaft",
                           artikel="foerderer_30", preis=1000, goldmark=0, tage=30,
                           stufe="foerderer", rechte=sa.RECHTE_FOERDERER)
    _takt()
    _bezahlt(aufbau, NUMMER)
    _takt()
    _bezahlt(aufbau, NUMMER_2)
    _takt()
    _setze_ende(NUMMER, datetime.now(timezone.utc) + timedelta(days=2),
                freigeschaltet_vor=timedelta(days=28))

    _takt()

    assert _erinnerungen(aufbau) == []
    assert _beleg(NUMMER).erinnerung_mail_am is None

    # Die Gegenprobe: Rueckt das SPAETESTE Ende in die Frist, kommt genau eine - zu ihm.
    _setze_ende(NUMMER_2, datetime.now(timezone.utc) + timedelta(days=4),
                freigeschaltet_vor=timedelta(days=26))
    _takt()
    assert len(_erinnerungen(aufbau)) == 1
    assert _beleg(NUMMER_2).erinnerung_mail_am is not None


def test_die_ablaufmail_kommt_einmal_und_nicht_fuer_alte_ablaeufe(aufbau):
    _foerderer_bezahlt(aufbau)
    _takt()
    _setze_ende(NUMMER, datetime.now(timezone.utc) - timedelta(days=20))
    _takt()
    assert [m for m in aufbau.mails if "beendet" in str(m["Subject"])] == [], \
        "ein Ablauf vor 20 Tagen ist ausserhalb des Fensters"

    _setze_ende(NUMMER, datetime.now(timezone.utc) - timedelta(hours=1))
    _takt()
    _takt()

    beendet = [m for m in aufbau.mails if "beendet" in str(m["Subject"])]
    assert len(beendet) == 1 and _an(beendet[0]) == sa.mailadresse("kaeufer")
    assert _beleg().ablauf_mail_am is not None


def test_ruecknahme_ohne_weitere_belege_beendet_alle_knoten(aufbau):
    from app.db.session import SessionLocal
    from app.services import shop_takt_service

    _foerderer_bezahlt(aufbau)
    _takt()
    aufbau.plugin.gesendet.clear()

    with SessionLocal() as db:
        ok, satz = shop_takt_service.nimm_zurueck(db, NUMMER, aufbau.user_id)

    assert ok, satz
    zeilen = aufbau.plugin.befehle()
    assert len(zeilen) == 4 and all(z.split(" ")[3] == NUMMER + "-R" for z in zeilen)
    jetzt = datetime.now(timezone.utc)
    for knoten, bis in aufbau.plugin.mitgliedsrechte().items():
        assert bis <= jetzt + timedelta(seconds=2), knoten
    beleg = _beleg()
    assert beleg.zurueckgenommen_am is not None
    assert _utc(beleg.mitglied_bis) <= jetzt + timedelta(seconds=2)
    assert all(_utc(z.bis) <= jetzt + timedelta(seconds=2)
               for z in _mitglieder(aufbau.server_id))
    _takt()
    assert sa.zeilen(aufbau.engine, "SELECT spieler FROM mitglieder_spiegel") == [], \
        "der Spiegel folgt im naechsten Lauf"

    aufbau.plugin.gesendet.clear()
    with SessionLocal() as db:
        ok, satz = shop_takt_service.nimm_zurueck(db, NUMMER, aufbau.user_id)
    assert ok and aufbau.plugin.befehle() == [], "eine Wiederholung sendet nichts neu"


def test_ruecknahme_laesst_einen_anderen_beleg_stehen(aufbau):
    """Zwei angehaengte Foerderer-Bestellungen: Die Ruecknahme der ZWEITEN setzt jeden
    Knoten auf das Ende der ersten - nicht auf jetzt."""
    from app.db.session import SessionLocal
    from app.services import shop_takt_service

    for nummer in (NUMMER, NUMMER_2):
        sa.lege_bestellung(aufbau.engine, nummer, art="mitgliedschaft",
                           artikel="foerderer_30", preis=1000, goldmark=0, tage=30,
                           stufe="foerderer", rechte=sa.RECHTE_FOERDERER)
    _takt()
    _bezahlt(aufbau, NUMMER)
    _takt()
    _bezahlt(aufbau, NUMMER_2)
    _takt()
    erstes = _utc(_beleg(NUMMER).mitglied_bis)

    with SessionLocal() as db:
        ok, satz = shop_takt_service.nimm_zurueck(db, NUMMER_2, aufbau.user_id)

    assert ok, satz
    rechte = aufbau.plugin.mitgliedsrechte()
    assert len(rechte) == 4
    for knoten, bis in rechte.items():
        assert abs((bis - erstes).total_seconds()) < 2, knoten
    spiegel_vorher = _beleg(NUMMER).zurueckgenommen_am
    assert spiegel_vorher is None, "die erste bleibt unberuehrt"


def test_eine_zurueckgenommene_wartende_bestellung_geht_nie_mehr_hinaus(aufbau):
    """Ruecknahme, waehrend der Plan noch auf den Server wartete: Der naechste Takt darf
    die Rechte nicht neu setzen (nur die -R-Zeilen gehen hinaus)."""
    from app.db.session import SessionLocal
    from app.services import shop_takt_service

    _foerderer_bezahlt(aufbau)
    aufbau.plugin.laeuft = False
    _takt()
    assert _beleg().rechte_bis, "der Plan steht"
    aufbau.plugin.laeuft = True
    with SessionLocal() as db:
        ok, satz = shop_takt_service.nimm_zurueck(db, NUMMER, aufbau.user_id)
    assert ok, satz
    aufbau.plugin.gesendet.clear()

    _takt()

    assert [b for b in aufbau.plugin.befehle() if " " + NUMMER + " " in b] == []
    jetzt = datetime.now(timezone.utc)
    assert all(bis <= jetzt + timedelta(seconds=2)
               for bis in aufbau.plugin.mitgliedsrechte().values())


# ------------------------------------------- P21: Befunde des Python-Pruefers zu P20

def test_ein_kauf_kuerzt_keine_unbefristete_handvergabe_desselben_knotens(aufbau):
    """Befund hoch: Handzeile parzellen.2 ohne Ende, dann Foerderer gekauft. Das Plugin
    setzt GENAU das gesendete Ende - ginge der Plan hinaus, waere das unbefristete Recht
    nach 30 Tagen weg. Die uebrigen Knoten bekommen den Plan, der Beleg bleibt beim Plan."""
    _von_hand(aufbau, 2, None)
    _foerderer_bezahlt(aufbau)

    _takt()

    beleg = _beleg()
    assert beleg.freigeschaltet_am is not None, beleg.letzter_fehler
    rechte = aufbau.plugin.mitgliedsrechte()
    assert rechte["freimarken.extra.parzellen.2"].year == 9999
    plan = json.loads(beleg.rechte_bis)
    for knoten in ("freimarken.extra.gruppe.1", "freimarken.welt.vogtei"):
        soll = _utc(datetime.fromisoformat(plan[knoten]))
        assert abs((rechte[knoten] - soll).total_seconds()) < 2, knoten
    assert abs((_utc(beleg.mitglied_bis) - datetime.now(timezone.utc)
                - timedelta(days=30)).total_seconds()) < 120

    aufbau.plugin.gesendet.clear()
    _takt()
    assert aufbau.plugin.befehle() == [], "eine Wiederholung findet die Belege passend"


def test_eine_laengere_handvergabe_desselben_knotens_wird_nicht_gekuerzt(aufbau):
    """Dieselbe Rechnung mit einem Ende: Handzeile parzellen.2 bis in 400 Tagen - der
    Kauf haengt nur 30 Tage an (Plan bei Handende+30), parzellen.2 bekommt das Spaetere."""
    weit = datetime.now(timezone.utc).replace(microsecond=0) + timedelta(days=400)
    _von_hand(aufbau, 2, weit)
    _foerderer_bezahlt(aufbau)

    _takt()

    beleg = _beleg()
    assert beleg.freigeschaltet_am is not None, beleg.letzter_fehler
    rechte = aufbau.plugin.mitgliedsrechte()
    plan = json.loads(beleg.rechte_bis)
    ende = _utc(datetime.fromisoformat(plan["freimarken.extra.parzellen.2"]))
    assert abs((ende - weit - timedelta(days=30)).total_seconds()) < 2, "angehaengt"
    assert abs((rechte["freimarken.extra.parzellen.2"] - ende).total_seconds()) < 2


def test_eine_ruecknahme_waehrend_des_takts_wird_nicht_ueberschrieben(aufbau):
    """Befund niedrig: Der Takt hat den Beleg VOR dem Stempel der Ruecknahme geladen.
    Unter dem Schloss liest er ihn frisch und sendet nichts - sonst saetze seine Zeile
    das Recht nach dem '-R' wieder bis zum Planende."""
    from app.db.session import SessionLocal
    from app.models.shop_bestellung import ShopBestellung
    from app.services import shop_takt_service as takt

    _foerderer_bezahlt(aufbau)
    aufbau.plugin.laeuft = False
    _takt()
    assert _beleg().rechte_bis, "der Plan steht"
    aufbau.plugin.laeuft = True

    with SessionLocal() as a:
        alt = a.get(ShopBestellung, NUMMER)
        server = takt._server_fuer(a, alt)
        assert alt.zurueckgenommen_am is None
        with SessionLocal() as b:
            ok, satz = takt.nimm_zurueck(b, NUMMER, aufbau.user_id)
        assert ok, satz
        aufbau.plugin.gesendet.clear()

        assert takt._freischalten_mitglied(a, alt, server) is False

    assert [z for z in aufbau.plugin.befehle() if " " + NUMMER + " " in z] == []
    jetzt = datetime.now(timezone.utc)
    assert all(bis <= jetzt + timedelta(seconds=2)
               for bis in aufbau.plugin.mitgliedsrechte().values())


def test_die_ruecknahme_setzt_die_uebrigen_knoten_trotz_eines_fehlers(aufbau):
    """Befund niedrig: Ein abweichender '-R'-Beleg am ERSTEN Knoten (sortiert) haelt die
    uebrigen nicht auf. Der Satz nennt den Knoten, der Knopf bleibt wiederholbar."""
    from app.db.session import SessionLocal
    from app.services import shop_takt_service

    _foerderer_bezahlt(aufbau)
    _takt()
    erster = sorted(json.loads(_beleg().rechte_bis))[0]
    aufbau.plugin.setze_mitglied(NUMMER + "-R", sa.BESCHENKT, erster, 1_000_000)
    aufbau.plugin.gesendet.clear()

    with SessionLocal() as db:
        ok, satz = shop_takt_service.nimm_zurueck(db, NUMMER, aufbau.user_id)

    assert ok is False and erster in satz and "NICHT vollständig" in satz
    gesendet = sorted(z.split(" ")[5] for z in aufbau.plugin.befehle())
    assert len(gesendet) == 3 and erster not in gesendet
    jetzt = datetime.now(timezone.utc)
    for knoten, bis in aufbau.plugin.mitgliedsrechte().items():
        if knoten != erster:
            assert bis <= jetzt + timedelta(seconds=2), knoten


def test_die_ruecknahme_ohne_gespeicherten_plan_nimmt_die_knoten_des_artikels(aufbau):
    """Befund niedrig: Altbestand ohne rechte_bis. Frueher lief die Schleife leer, und
    'Zurueckgenommen' stand da, ohne dass etwas hinausging."""
    from app.db.session import SessionLocal
    from app.models.shop_bestellung import ShopBestellung
    from app.services import shop_takt_service

    _foerderer_bezahlt(aufbau)
    _takt()
    with SessionLocal() as db:
        db.get(ShopBestellung, NUMMER).rechte_bis = ""
        db.commit()
    aufbau.plugin.gesendet.clear()

    with SessionLocal() as db:
        ok, satz = shop_takt_service.nimm_zurueck(db, NUMMER, aufbau.user_id)

    assert ok, satz
    zeilen = aufbau.plugin.befehle()
    assert len(zeilen) == 4 and all(z.split(" ")[3] == NUMMER + "-R" for z in zeilen)
    assert "freimarken.mitgliedsstufe.foerderer" in [z.split(" ")[5] for z in zeilen]


# ------------------------- P21: Fehlversuche der Mails "erinnerung" und "abgelaufen"

def _mitgliedsmail_zurueck(*, minuten, nummer=NUMMER):
    """Der letzte Fehlversuch rueckt ``minuten`` zurueck - wie _stornomail_zurueck."""
    from app.db.session import SessionLocal
    from app.models.shop_bestellung import ShopBestellung

    with SessionLocal() as db:
        beleg = db.get(ShopBestellung, nummer)
        if beleg.mitgliedsmail_fehlversuch_am is not None:
            beleg.mitgliedsmail_fehlversuch_am = (_utc(beleg.mitgliedsmail_fehlversuch_am)
                                                  - timedelta(minutes=minuten))
            db.commit()


def test_eine_gescheiterte_erinnerung_wartet_den_abstand_und_gibt_auf(aufbau):
    """Muster storno_fehlversuche: EIN Versuch je Abstand (nicht jede Minute), nach der
    Grenze aufgegeben. Die aufgegebene Erinnerung sperrt die Ablaufmail NICHT - ein
    Fehlversuch vor dem Ende zaehlt nicht fuer die Phase danach."""
    import smtplib

    from app.services.shop_takt_service import GRENZE_VERSUCHE

    _foerderer_bezahlt(aufbau)
    _takt()
    _setze_ende(NUMMER, datetime.now(timezone.utc) + timedelta(days=3),
                freigeschaltet_vor=timedelta(days=27))
    aufbau.mailfehler.append(smtplib.SMTPServerDisconnected("weg"))

    _takt()
    _takt()

    beleg = _beleg()
    assert beleg.mitgliedsmail_fehlversuche == 1, "ein Versuch, nicht einer je Takt"
    assert beleg.erinnerung_mail_am is None and "Versuch 1 von" in beleg.letzter_fehler
    for _ in range(GRENZE_VERSUCHE):
        _mitgliedsmail_zurueck(minuten=60)
        _takt()
    beleg = _beleg()
    assert beleg.mitgliedsmail_fehlversuche == GRENZE_VERSUCHE
    assert "aufgegeben" in beleg.letzter_fehler and beleg.erinnerung_mail_am is None

    aufbau.mailfehler.clear()
    _mitgliedsmail_zurueck(minuten=60)
    _setze_ende(NUMMER, datetime.now(timezone.utc) - timedelta(minutes=30))
    _takt()

    beleg = _beleg()
    assert beleg.ablauf_mail_am is not None, beleg.letzter_fehler
    assert beleg.mitgliedsmail_fehlversuche == 0
    assert _erinnerungen(aufbau) == [], "die aufgegebene Erinnerung kommt nicht nach"


def test_der_nachtrag_der_mitgliedsmail_versuche(monkeypatch, tmp_path):
    """Eine Datenbank mit den P2-Spalten bekommt Zaehler (0) und Zeitpunkt (NULL) per
    ALTER TABLE; ein zweiter Lauf aendert nichts."""
    from sqlalchemy import create_engine, text

    from app.db import init_db

    alt = create_engine("sqlite:///" + (tmp_path / "alt.db").as_posix())
    with alt.begin() as verbindung:
        verbindung.execute(text("CREATE TABLE shop_bestellungen (nummer VARCHAR(16) "
                                "PRIMARY KEY, storniert_am DATETIME, storno_mail_am DATETIME,"
                                " erinnerung_mail_am DATETIME)"))
        verbindung.execute(text("INSERT INTO shop_bestellungen VALUES "
                                "('FM-ABCDEFGH', NULL, NULL, NULL)"))
    monkeypatch.setattr(init_db, "engine", alt)

    init_db._ensure_shop_schema()
    init_db._ensure_shop_schema()

    with alt.connect() as verbindung:
        zeile = verbindung.execute(text(
            "SELECT mitgliedsmail_fehlversuche, mitgliedsmail_fehlversuch_am "
            "FROM shop_bestellungen")).fetchone()
    alt.dispose()
    assert tuple(zeile) == (0, None)


# ------------------------------------------- P22: Befunde des Python-Pruefers zu P21

def test_ruecknahme_der_ersten_von_zwei_angehaengten_zieht_die_zweite_vor(aufbau):
    """Befund mittel: B haengt an A (Ende T_A + 30 Tage). Wird A zurueckgenommen, darf B
    die Tage von A nicht weiter decken - sonst zwei Monate kaufen, den ersten
    zurueckbuchen, beide behalten. B beginnt neu beim eigenen Kauf; Plan, mitglied_bis,
    Mitgliedszeilen und die Rechte beim Plugin ziehen mit."""
    from app.db.session import SessionLocal
    from app.services import shop_takt_service

    for nummer in (NUMMER, NUMMER_2):
        sa.lege_bestellung(aufbau.engine, nummer, art="mitgliedschaft",
                           artikel="foerderer_30", preis=1000, goldmark=0, tage=30,
                           stufe="foerderer", rechte=sa.RECHTE_FOERDERER)
    _takt()
    _bezahlt(aufbau, NUMMER)
    _takt()
    _bezahlt(aufbau, NUMMER_2)
    _takt()
    jetzt = datetime.now(timezone.utc)
    assert _utc(_beleg(NUMMER_2).mitglied_bis) > jetzt + timedelta(days=59), "angehaengt"

    with SessionLocal() as db:
        ok, satz = shop_takt_service.nimm_zurueck(db, NUMMER, aufbau.user_id)

    assert ok, satz
    grenze = jetzt + timedelta(days=30, minutes=5)
    zweite = _beleg(NUMMER_2)
    assert zweite.zurueckgenommen_am is None
    assert jetzt + timedelta(days=29) < _utc(zweite.mitglied_bis) <= grenze
    assert all(_utc(datetime.fromisoformat(w)) <= grenze
               for w in json.loads(zweite.rechte_bis).values())
    assert all(_utc(z.bis) <= grenze for z in _mitglieder(aufbau.server_id)
               if z.zahlung_beleg == NUMMER_2)
    rechte = aufbau.plugin.mitgliedsrechte()
    assert len(rechte) == 4
    for knoten, bis in rechte.items():
        assert jetzt + timedelta(days=29) < bis <= grenze, knoten

    # Wiederholt: nichts mehr vorzuziehen, die Enden bleiben.
    with SessionLocal() as db:
        ok, satz = shop_takt_service.nimm_zurueck(db, NUMMER, aufbau.user_id)
    assert ok, satz
    assert _utc(_beleg(NUMMER_2).mitglied_bis) == _utc(zweite.mitglied_bis)


def test_ein_beenden_vor_dem_schloss_des_takts_wird_nicht_ueberschrieben(aufbau, monkeypatch):
    """Befund niedrig: Das Ziel je Knoten wird UNTER dem Schloss gerechnet. Endet die
    unbefristete Handzeile, waehrend der Takt aufs Schloss wartet, geht der Plan hinaus
    und nicht 'unbefristet'."""
    import inspect

    from app.db.session import SessionLocal
    from app.services import freimarken_mitglied_service as fms
    from app.services import shop_service

    _von_hand(aufbau, 2, None)
    with SessionLocal() as db:
        hand = next(z for z in _mitglieder(aufbau.server_id) if z.zahlung_beleg in (None, ""))
    _foerderer_bezahlt(aufbau)
    echt = shop_service.SCHLOSS_VERTRAG

    class Schloss:
        def __init__(self):
            self.erledigt = False

        def __enter__(self):
            if not self.erledigt and inspect.stack()[1].function == "_freischalten_mitglied":
                self.erledigt = True
                with SessionLocal() as andere:
                    fms.beende(andere, server_id=aufbau.server_id, eintrag_id=hand.id)
            echt.acquire()
            return self

        def __exit__(self, *_):
            echt.release()
            return False

    schloss = Schloss()
    monkeypatch.setattr(shop_service, "SCHLOSS_VERTRAG", schloss)

    _takt()

    assert schloss.erledigt
    assert _beleg().freigeschaltet_am is not None, _beleg().letzter_fehler
    assert aufbau.plugin.mitgliedsrechte()["freimarken.extra.parzellen.2"].year != 9999


def test_nach_einer_ruecknahme_im_takt_kein_freigeschaltet_und_keine_mail(aufbau, monkeypatch):
    """Befund niedrig: Die Ruecknahme stempelt direkt nach dem Senden des Takts. Danach
    weder 'freigeschaltet' noch die Mail dazu."""
    from app.db.session import SessionLocal
    from app.services import shop_takt_service as takt

    _foerderer_bezahlt(aufbau)
    echt = takt._freischalten_mitglied

    def mit_ruecknahme(db, beleg, server):
        ergebnis = echt(db, beleg, server)
        with SessionLocal() as andere:
            ok, satz = takt.nimm_zurueck(andere, beleg.nummer, aufbau.user_id)
        assert ok, satz
        return ergebnis

    monkeypatch.setattr(takt, "_freischalten_mitglied", mit_ruecknahme)

    _takt()

    beleg = _beleg()
    assert beleg.zurueckgenommen_am is not None
    assert beleg.freigeschaltet_am is None and beleg.fertigmail_am is None
    assert _mails_an_kaeufer(aufbau, "Freigeschaltet") == []


def test_die_wiederholte_ruecknahme_setzt_auch_die_knoten_des_vorgezogenen(aufbau,
                                                                           monkeypatch):
    """Prueferbefund P22 (mittel): Die erste Ruecknahme zieht B vor, scheitert aber beim
    Senden. Die Wiederholung findet nichts mehr vorzuziehen - der Knoten, den nur B hat,
    muss trotzdem mit dem neuen Ende hinaus, sonst behielte der Spieler ihn bis zum alten."""
    from app.db.session import SessionLocal
    from app.services import freimarken_mitglied_service as fms
    from app.services import shop_takt_service

    sa.lege_bestellung(aufbau.engine, NUMMER, art="mitgliedschaft", artikel="foerderer_30",
                       preis=1000, goldmark=0, tage=30, stufe="foerderer",
                       rechte=sa.RECHTE_FOERDERER)
    sa.lege_bestellung(aufbau.engine, NUMMER_2, art="mitgliedschaft", artikel="foerderer_30",
                       preis=1000, goldmark=0, tage=30, stufe="foerderer",
                       rechte=sa.RECHTE_FOERDERER + " freimarken.welt.hafen")
    _takt()
    _bezahlt(aufbau, NUMMER)
    _takt()
    _bezahlt(aufbau, NUMMER_2)
    _takt()
    jetzt = datetime.now(timezone.utc)
    assert _utc(_beleg(NUMMER_2).mitglied_bis) > jetzt + timedelta(days=59), "angehaengt"

    echt = fms.setze_beim_plugin

    def kaputt(*_a, **_k):
        raise fms.MitgliedFehler("Server laeuft nicht")

    monkeypatch.setattr(fms, "setze_beim_plugin", kaputt)
    with SessionLocal() as db:
        ok, _satz = shop_takt_service.nimm_zurueck(db, NUMMER, aufbau.user_id)
    assert not ok
    monkeypatch.setattr(fms, "setze_beim_plugin", echt)
    with SessionLocal() as db:
        ok, satz = shop_takt_service.nimm_zurueck(db, NUMMER, aufbau.user_id)

    assert ok, satz
    assert "freimarken.welt.hafen" in satz
    zweite = _beleg(NUMMER_2)
    assert zweite.hinweis.startswith("Vorgezogen auf "), zweite.hinweis
    assert "Vorgezogen" not in (zweite.letzter_fehler or "")
    grenze = jetzt + timedelta(days=30, minutes=5)
    rechte = aufbau.plugin.mitgliedsrechte()
    assert set(rechte) >= {"freimarken.welt.hafen"}
    for knoten, bis in rechte.items():
        assert jetzt + timedelta(days=29) < bis <= grenze, knoten


def test_ein_plan_waehrend_der_ruecknahme_behaelt_die_tage_des_vorgaengers_nicht(aufbau,
                                                                                 monkeypatch):
    """Prueferbefund P22 (niedrig): Der Plan einer Verlaengerung entsteht UNTER dem Schloss.
    Laeuft die Ruecknahme des Vorgaengers, waehrend der Takt den Plan rechnet, wartet sie
    am Schloss und zieht den gespeicherten Plan danach vor - sie kommt nicht zwischen
    Rechnen und Speichern."""
    import threading

    from app.db.session import SessionLocal
    from app.services import shop_service
    from app.services import shop_takt_service as takt

    for nummer in (NUMMER, NUMMER_2):
        sa.lege_bestellung(aufbau.engine, nummer, art="mitgliedschaft", artikel="foerderer_30",
                           preis=1000, goldmark=0, tage=30, stufe="foerderer",
                           rechte="freimarken.welt.hafen")
    _takt()
    _bezahlt(aufbau, NUMMER)
    _takt()
    assert _beleg(NUMMER).freigeschaltet_am is not None, _beleg(NUMMER).letzter_fehler
    _bezahlt(aufbau, NUMMER_2)
    echt = takt._plan_mitglied
    stand: dict = {"faeden": [], "ergebnis": [], "unter_schloss": None}

    def route():
        with SessionLocal() as andere:
            stand["ergebnis"].append(takt.nimm_zurueck(andere, NUMMER, aufbau.user_id))

    def mit_ruecknahme(db, beleg, server, knoten, jetzt):
        plan = echt(db, beleg, server, knoten, jetzt)
        if beleg.nummer == NUMMER_2 and stand["unter_schloss"] is None:
            # Ohne Schloss (alter Stand) kaeme die Ruecknahme genau hier dazwischen; mit
            # Schloss laeuft sie im eigenen Faden und wartet.
            stand["unter_schloss"] = shop_service.SCHLOSS_VERTRAG.locked()
            if stand["unter_schloss"]:
                faden = threading.Thread(target=route)
                stand["faeden"].append(faden)
                faden.start()
            else:
                route()
        return plan

    monkeypatch.setattr(takt, "_plan_mitglied", mit_ruecknahme)
    jetzt = datetime.now(timezone.utc)
    _takt()
    for faden in stand["faeden"]:
        faden.join(timeout=120)

    assert stand["unter_schloss"] is True
    assert stand["ergebnis"] and stand["ergebnis"][0][0], stand["ergebnis"]
    grenze = jetzt + timedelta(days=30, minutes=5)
    assert _utc(_beleg(NUMMER_2).mitglied_bis) <= grenze
    for knoten, bis in aufbau.plugin.mitgliedsrechte().items():
        assert bis <= grenze, knoten


# ------------------------------------------- P24: Befund des Python-Pruefers zu P23

def _ruecknahme_nach_dem_neuen_ende(aufbau, monkeypatch, *, tage_b, tag):
    """A (30 Tage) und B (tage_b, angehaengt, ein Knoten mehr). Die Ruecknahme von A kommt
    am Tag ``tag`` (None = genau am neuen Ende von B); das erste Senden scheitert, die
    Wiederholung muss trotzdem den Knoten senden, den nur B hat."""
    from app.db.session import SessionLocal
    from app.models.freimarken_mitgliedschaft import FreimarkenMitgliedschaft
    from app.services import freimarken_mitglied_service as fms
    from app.services import shop_takt_service as takt

    sa.lege_bestellung(aufbau.engine, NUMMER, art="mitgliedschaft", artikel="foerderer_30",
                       preis=1000, goldmark=0, tage=30, stufe="foerderer",
                       rechte=sa.RECHTE_FOERDERER)
    sa.lege_bestellung(aufbau.engine, NUMMER_2, art="mitgliedschaft", artikel="foerderer_30",
                       preis=1000, goldmark=0, tage=tage_b, stufe="foerderer",
                       rechte=sa.RECHTE_FOERDERER + " freimarken.welt.hafen")
    _takt()
    _bezahlt(aufbau, NUMMER)
    _takt()
    _bezahlt(aufbau, NUMMER_2)
    _takt()
    jetzt = datetime.now(timezone.utc)
    assert _utc(_beleg(NUMMER_2).mitglied_bis) > jetzt + timedelta(days=29 + tage_b)
    if tag is None:
        with SessionLocal() as db:
            kauf = min(_utc(z.seit) for z in db.query(FreimarkenMitgliedschaft).filter(
                FreimarkenMitgliedschaft.zahlung_beleg == NUMMER_2))
        spaeter = kauf + timedelta(days=tage_b)
    else:
        spaeter = jetzt + timedelta(days=tag)
    monkeypatch.setattr(takt, "_jetzt", lambda: spaeter)
    monkeypatch.setattr(fms, "_jetzt", lambda: spaeter)
    echt = fms.setze_beim_plugin

    def kaputt(*_a, **_k):
        raise fms.MitgliedFehler("Server laeuft nicht")

    monkeypatch.setattr(fms, "setze_beim_plugin", kaputt)
    with SessionLocal() as db:
        ok, _satz = takt.nimm_zurueck(db, NUMMER, aufbau.user_id)
    assert not ok
    zweite = _beleg(NUMMER_2)
    assert _utc(zweite.mitglied_bis) <= spaeter, "B liegt am oder vor dem Stempel"
    monkeypatch.setattr(fms, "setze_beim_plugin", echt)
    with SessionLocal() as db:
        ok, satz = takt.nimm_zurueck(db, NUMMER, aufbau.user_id)
    assert ok, satz
    assert "freimarken.welt.hafen" in satz
    rechte = aufbau.plugin.mitgliedsrechte()
    assert "freimarken.welt.hafen" in rechte
    for knoten, bis in rechte.items():
        assert bis <= spaeter + timedelta(minutes=5), knoten


def test_die_wiederholte_ruecknahme_nach_ablauf_von_a_setzt_den_knoten_von_b(aufbau,
                                                                              monkeypatch):
    """Prueferbefund P23 (mittel): Rueckbuchung an Tag 31, B wird auf Tag 30 gezogen - also
    VOR den Stempel. Die Wiederholung fand B nicht mehr (Grenze "endet nach dem Stempel"),
    hafen blieb beim alten Ende."""
    _ruecknahme_nach_dem_neuen_ende(aufbau, monkeypatch, tage_b=30, tag=31)


def test_die_wiederholte_ruecknahme_setzt_den_knoten_eines_kuerzeren_b(aufbau, monkeypatch):
    """Dasselbe ohne Ablauf von A: B (7 Tage) haengt an A (30), Ruecknahme an Tag 10 - B
    wird auf Tag 7 gezogen."""
    _ruecknahme_nach_dem_neuen_ende(aufbau, monkeypatch, tage_b=7, tag=10)


def test_die_wiederholte_ruecknahme_genau_am_neuen_ende_von_b(aufbau, monkeypatch):
    """Grenzfall: Das neue Ende von B ist genau der Stempel (der Vergleich war streng)."""
    _ruecknahme_nach_dem_neuen_ende(aufbau, monkeypatch, tage_b=30, tag=None)


def test_der_nachtrag_der_vorgezogenen_knoten(monkeypatch, tmp_path):
    """Eine alte Datenbank bekommt vorgezogene_knoten ('' je Beleg) per ALTER TABLE; ein
    zweiter Lauf aendert nichts."""
    from sqlalchemy import create_engine, text

    from app.db import init_db

    alt = create_engine("sqlite:///" + (tmp_path / "alt.db").as_posix())
    with alt.begin() as verbindung:
        verbindung.execute(text("CREATE TABLE shop_bestellungen (nummer VARCHAR(16) "
                                "PRIMARY KEY, storniert_am DATETIME)"))
        verbindung.execute(text("INSERT INTO shop_bestellungen VALUES ('FM-ABCDEFGH', NULL)"))
    monkeypatch.setattr(init_db, "engine", alt)

    init_db._ensure_shop_schema()
    init_db._ensure_shop_schema()

    with alt.connect() as verbindung:
        zeile = verbindung.execute(text(
            "SELECT vorgezogene_knoten FROM shop_bestellungen")).fetchone()
    alt.dispose()
    assert tuple(zeile) == ("",)


def test_die_vorgezogenen_knoten_stehen_am_zurueckgenommenen_beleg():
    """Unlesbares oder Fremdes in der Spalte bricht die Ruecknahme nicht."""
    from app.models.shop_bestellung import ShopBestellung
    from app.services.shop_takt_service import _vorgezogene_knoten

    beleg = ShopBestellung(nummer=NUMMER)
    for roh, soll in (("", set()), (None, set()), ("{kaputt", set()), ('{"a": 1}', set()),
                      ('["freimarken.welt.hafen"]', {"freimarken.welt.hafen"})):
        beleg.vorgezogene_knoten = roh
        assert _vorgezogene_knoten(beleg) == soll, roh


# ------------------------------- P25: Vorziehen nur entlang der Knoten (Offen-Punkt P23/P24)

def _plan_beleg(db, nummer, plan, *, tage, kauf, server_id):
    from app.models.shop_bestellung import ShopBestellung

    beleg = ShopBestellung(
        nummer=nummer, spieler=sa.KAEUFER, empfaenger=sa.BESCHENKT, art="mitgliedschaft",
        tage=tage, server_id=server_id, freigeschaltet_am=kauf,
        rechte_bis=json.dumps({k: v.isoformat() for k, v in plan.items()}),
        mitglied_bis=max(plan.values()))
    db.add(beleg)
    return beleg


def _ende(nummer):
    return _utc(_beleg(nummer).mitglied_bis)


@pytest.mark.parametrize("mit_riegel", [True, False])
def test_eine_spaetere_bestellung_ohne_gemeinsamen_knoten_wird_nicht_vorgezogen(
        aufbau, monkeypatch, mit_riegel):
    """D liegt zeitlich hinter A, teilt aber keinen Knoten mit A - sie hing an einer
    anderen Quelle, die es nicht mehr gibt. Die Ruecknahme von A laesst D stehen.
    Gegenprobe (ohne Riegel): D wird auf Kauf + Tage gekuerzt - genau der Offen-Punkt."""
    from types import SimpleNamespace

    from app.db.session import SessionLocal
    from app.services import shop_takt_service as takt

    if not mit_riegel:
        monkeypatch.setattr(takt, "_nur_die_kette", lambda _k, kandidaten: sorted(
            kandidaten, key=lambda k: k[0]))
    jetzt = datetime.now(timezone.utc)
    a, d = "FM-AAAAAAAA", "FM-DDDDDDDD"
    with SessionLocal() as db:
        beleg_a = _plan_beleg(db, a, {"freimarken.welt.eins": jetzt + timedelta(days=30)},
                              tage=30, kauf=jetzt, server_id=aufbau.server_id)
        _plan_beleg(db, d, {"freimarken.welt.zwei": jetzt + timedelta(days=70)},
                    tage=30, kauf=jetzt - timedelta(days=1), server_id=aufbau.server_id)
        db.commit()
        vorgezogen = takt._ziehe_angehaengte_vor(db, beleg_a,
                                                 SimpleNamespace(id=aufbau.server_id))

    if mit_riegel:
        assert vorgezogen == []
        assert _ende(d) > jetzt + timedelta(days=69)
        assert _beleg(d).hinweis == ""
    else:
        assert vorgezogen == ["freimarken.welt.zwei"]
        assert _ende(d) < jetzt + timedelta(days=30)


@pytest.mark.parametrize("nur_a", [False, True])
def test_die_kette_ueber_einen_knoten_des_vorgaengers_zieht_mit(aufbau, monkeypatch, nur_a):
    """A->B->C: B teilt die Stufe mit A, C teilt mit B nur den Knoten 'hafen'. Wird A
    zurueckgenommen, ziehen B UND C vor. Gegenprobe mit dem woertlichen Riegel 'teilt
    einen Knoten mit A': C fiele heraus und behielte die Tage von A (Lueke P21)."""
    from types import SimpleNamespace

    from app.db.session import SessionLocal
    from app.services import shop_takt_service as takt

    if nur_a:
        monkeypatch.setattr(takt, "_nur_die_kette", lambda knoten_a, kandidaten: sorted(
            (k for k in kandidaten if knoten_a & set(k[2])), key=lambda k: k[0]))
    jetzt = datetime.now(timezone.utc)
    stufe, hafen, gold = ("freimarken.mitgliedsstufe.foerderer", "freimarken.welt.hafen",
                          "freimarken.mitgliedsstufe.stifter")
    t_a, t_b, t_c = (jetzt + timedelta(days=30), jetzt + timedelta(days=60),
                     jetzt + timedelta(days=90))
    with SessionLocal() as db:
        beleg_a = _plan_beleg(db, "FM-AAAAAAAA", {stufe: t_a}, tage=30, kauf=jetzt,
                              server_id=aufbau.server_id)
        _plan_beleg(db, "FM-BBBBBBBB", {stufe: t_b, hafen: t_b}, tage=30, kauf=jetzt,
                    server_id=aufbau.server_id)
        _plan_beleg(db, "FM-CCCCCCCC", {gold: t_c, hafen: t_c}, tage=30, kauf=jetzt,
                    server_id=aufbau.server_id)
        db.commit()
        takt._ziehe_angehaengte_vor(db, beleg_a, SimpleNamespace(id=aufbau.server_id))

    if nur_a:
        # C faellt heraus und zaehlt als laufende Quelle von 'hafen' - damit haelt es
        # sogar B fest: beide behalten die Tage von A.
        assert _ende("FM-CCCCCCCC") > jetzt + timedelta(days=89), "die Luecke"
        assert _ende("FM-BBBBBBBB") > jetzt + timedelta(days=59)
    else:
        assert _ende("FM-BBBBBBBB") < jetzt + timedelta(days=31)
        assert _ende("FM-CCCCCCCC") < jetzt + timedelta(days=61)
