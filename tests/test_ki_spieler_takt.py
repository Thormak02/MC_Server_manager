"""Der Takt der Spieler-Auskunft (Bauplan Schritte 4 und 5, Manager-Teil; 6.4 Loeschen).

Seitenschema: SQLite-Attrappe (shop_attrappe.baue_seite, mit den Schritten 12-14).
Spielschema und Konsole: ki_attrappe.Spiel. Anbieter: ki_attrappe.Anbieter - kein Netz.
"""
from __future__ import annotations

import base64
import io
import re
from datetime import datetime, timedelta, timezone
from types import SimpleNamespace

import pytest

import ki_attrappe as ka
import shop_attrappe as sa

ZEILE = re.compile(r"^freimarken ki-antwort (\d+) ([A-Za-z0-9_-]{1,2000})$")


def _entpacke(nutzlast: str) -> list[str]:
    roh = base64.urlsafe_b64decode(nutzlast + "=" * (-len(nutzlast) % 4)).decode("utf-8")
    return roh.split("\n", 2)


@pytest.fixture
def welt(client, monkeypatch, tmp_path):
    from app.db.session import SessionLocal
    from app.services import ai_settings_service, ki_spieler_takt_service, ki_wissen_service

    seite = sa.baue_seite(monkeypatch)
    spiel = ka.Spiel(monkeypatch)
    anbieter = ka.Anbieter(monkeypatch)
    wissen = ka.baue_wissen(tmp_path)
    with SessionLocal() as db:
        server = ka.lege_server(db, tmp_path)
        ka.einschalten(db)
        server_id = server.id
    monkeypatch.setattr(ki_wissen_service, "lade", lambda db, **k: wissen)
    monkeypatch.setattr(ki_wissen_service, "wissens_server",
                        lambda db: SimpleNamespace(id=server_id))
    monkeypatch.setattr(ai_settings_service, "hole_schluessel", lambda db: "sk-test")
    ki_spieler_takt_service.zuruecksetzen()
    yield SimpleNamespace(seite=seite, spiel=spiel, anbieter=anbieter, wissen=wissen,
                          server_id=server_id)
    ki_spieler_takt_service.zuruecksetzen()


def _takt():
    from app.services import ki_spieler_takt_service

    return ki_spieler_takt_service.takt()


def _antworten(seite):
    return {z["nummer"]: z for z in sa.zeilen(seite, "SELECT * FROM ki_antworten")}


def _einstellungen(seite):
    return {z["schluessel"]: z["wert"]
            for z in sa.zeilen(seite, "SELECT * FROM ki_einstellungen")}


def _vorgaenge():
    from app.db.session import SessionLocal
    from app.models.ki_spieler_vorgang import KiSpielerVorgang

    with SessionLocal() as db:
        return {(v.kanal, v.nummer): (v.zustand, v.zaehlt, v.zugestellt_am is not None)
                for v in db.query(KiSpielerVorgang).all()}


# ------------------------------------------------------------------ Planer, aus

def test_beim_planer_alle_3_sekunden_einmal(client, _nie_wirklich_melden):
    from app.services import ki_spieler_takt_service as kts
    from app.tasks.scheduler import get_scheduler

    job = get_scheduler().get_job(kts.JOB_ID)
    assert job is not None and job.max_instances == 1 and job.coalesce is True
    assert job.trigger.interval == timedelta(seconds=3)
    assert kts.PARALLEL == 3


def test_ab_werk_aus_keine_abfrage(client, monkeypatch):
    from app.services import freimarken_db_service as fdb
    from app.services import ki_spieler_takt_service as kts
    from app.services import spielerseite_db_service as sdb

    gefragt = []
    monkeypatch.setattr(sdb, "lies", lambda *a, **k: gefragt.append(a) or [])
    monkeypatch.setattr(sdb, "schreibe", lambda *a, **k: gefragt.append(a) or 0)
    monkeypatch.setattr(fdb, "frage", lambda *a, **k: gefragt.append(a) or [])
    kts.zuruecksetzen()
    bericht = kts.takt()
    assert bericht["an"] is False and bericht["fehler"] == [] and gefragt == []


# ------------------------------------------------------------------ Seite

def test_eine_seitenfrage_ein_aufruf_eine_antwort(welt):
    from app.db.session import SessionLocal
    from app.models.ai_usage import AiUsage

    ka.seitenfrage(welt.seite, "KI-AAAA", ka.ANNA, "Wie verdiene ich Mark?")
    bericht = _takt()
    assert bericht["fehler"] == [] and bericht["aufrufe"] == 1
    antwort = _antworten(welt.seite)["KI-AAAA"]
    assert antwort["zustand"] == "beantwortet" and antwort["seiten"] == "geld"
    assert antwort["antwort"] == "Mit deinem Beruf verdienst du Mark."
    assert len(welt.anbieter.anfragen) == 1
    assert welt.anbieter.anfragen[0]["zeitlimit"] == 30.0
    gesendet = welt.anbieter.anfragen[0]["anfrage"].nachrichten[0]["inhalt"]
    assert ka.ANNA not in gesendet and "<kanal>seite</kanal>" in gesendet
    assert _einstellungen(welt.seite) == {"an": "1", "tagesgrenze": "20",
                                          "tagesgrenze_mitglied": "40", "pause": "0",
                                          "erklaerung": "1"}
    _takt()
    assert len(welt.anbieter.anfragen) == 1                # kein zweiter Aufruf
    with SessionLocal() as db:
        buchungen = db.query(AiUsage).all()
        assert [(b.funktion, b.user_id, b.status) for b in buchungen] == [
            ("spieler_assistent", None, "ok")]
    assert _vorgaenge()[("seite", "KI-AAAA")] == ("beantwortet", True, True)


def test_stoerung_zaehlt_nicht(welt):
    from app.db.session import SessionLocal
    from app.models.ai_usage import AiUsage
    from app.services.ai_provider_service import KiUeberlastFehler

    welt.anbieter.fehler = KiUeberlastFehler("ueberlastet")
    ka.seitenfrage(welt.seite, "KI-B", ka.ANNA, "Was kostet eine Parzelle?")
    _takt()
    assert _antworten(welt.seite)["KI-B"]["zustand"] == "stoerung"
    assert _antworten(welt.seite)["KI-B"]["antwort"] == ""
    assert _vorgaenge()[("seite", "KI-B")] == ("stoerung", False, True)
    with SessionLocal() as db:
        buchung = db.query(AiUsage).one()
        assert (buchung.status, buchung.kosten_cent) == ("fehler", 0.0)


def test_kanal_aus_fester_zustand_ohne_aufruf(welt):
    from app.db.session import SessionLocal

    with SessionLocal() as db:
        ka.einschalten(db, seite=False, chat=True)
    ka.seitenfrage(welt.seite, "KI-C", ka.ANNA, "Hallo?")
    _takt()
    assert _antworten(welt.seite)["KI-C"]["zustand"] == "geschlossen"
    assert welt.anbieter.anfragen == []
    assert _einstellungen(welt.seite)["an"] == "0"


def test_drei_nebeneinander_der_rest_im_naechsten_lauf(welt):
    for i in range(5):
        ka.seitenfrage(welt.seite, "KI-P" + str(i), "aaaa000" + str(i) + "-1111-4111-8111-"
                       "111111111111", "Frage " + str(i),
                       datetime.now(timezone.utc) - timedelta(seconds=10 - i))
    assert _takt()["aufrufe"] == 3
    assert sorted(_antworten(welt.seite)) == ["KI-P0", "KI-P1", "KI-P2"]
    assert _takt()["aufrufe"] == 2
    assert len(_antworten(welt.seite)) == 5 and len(welt.anbieter.anfragen) == 5


# ------------------------------------------------------------------- Chat

def test_chat_antwort_ueber_die_leise_konsole(welt):
    nummer = welt.spiel.frage(ka.ANNA, "Wie verdiene ich Mark?")
    _takt()
    assert len(welt.spiel.gesendet) == 1
    gesendet = welt.spiel.gesendet[0]
    treffer = ZEILE.fullmatch(gesendet["befehl"])
    assert treffer and treffer.group(1) == str(nummer)
    assert gesendet["leise"] == "ki-antwort #" + str(nummer)
    assert gesendet["user_id"] is None and gesendet["system_fallback"] is True
    assert "=" not in treffer.group(2)
    assert _entpacke(treffer.group(2)) == ["beantwortet", "geld",
                                           "Mit deinem Beruf verdienst du Mark."]
    assert "<kanal>chat</kanal>" in welt.anbieter.anfragen[0]["anfrage"].nachrichten[0][
        "inhalt"]
    # Das Spielschema wird nur gelesen.
    assert all(s.strip().lower().startswith("select") for s in welt.spiel.abfragen)
    _takt()
    assert len(welt.spiel.gesendet) == 1 and len(welt.anbieter.anfragen) == 1


def test_server_gestoppt_chat_wartet(welt):
    welt.spiel.laeuft = False
    welt.spiel.frage(ka.ANNA, "Wo ist der Markt?")
    _takt()
    assert welt.anbieter.anfragen == [] and welt.spiel.gesendet == []
    assert _vorgaenge() == {}
    welt.spiel.laeuft = True
    _takt()
    assert len(welt.anbieter.anfragen) == 1 and len(welt.spiel.gesendet) == 1


def test_tagesgrenze_ueber_beide_kanaele(welt):
    from app.db.session import SessionLocal

    with SessionLocal() as db:
        ka.einschalten(db, tagesgrenze=2)
    jetzt = datetime.now(timezone.utc)
    ka.seitenfrage(welt.seite, "KI-T1", ka.ANNA, "eins", jetzt - timedelta(seconds=50))
    ka.seitenfrage(welt.seite, "KI-T2", ka.ANNA, "zwei", jetzt - timedelta(seconds=40))
    welt.spiel.frage(ka.ANNA, "drei", jetzt - timedelta(seconds=5))
    _takt()
    assert len(welt.anbieter.anfragen) == 2
    befehl = ZEILE.fullmatch(welt.spiel.gesendet[0]["befehl"])
    assert _entpacke(befehl.group(2)) == ["tagesgrenze", "", ""]
    assert _einstellungen(welt.seite)["tagesgrenze"] == "2"


# --------------------------------------------------------- Neustart, Zustellung

def test_neustart_mitten_im_lauf_ruft_nicht_doppelt(welt):
    from app.db.session import SessionLocal
    from app.services import ki_spieler_service as kss
    from app.services import ki_spieler_takt_service as kts

    zeit = datetime.now(timezone.utc)
    ka.seitenfrage(welt.seite, "KI-N", ka.ANNA, "Frage vor dem Absturz", zeit)
    nummer = welt.spiel.frage(ka.ANNA, "Chatfrage vor dem Absturz", zeit)
    with SessionLocal() as db:
        # Ein Lauf hatte beide schon angelegt (in_arbeit) - dann starb der Dienst.
        kss.lege_vorgang_an(db, kss.Frage("seite", 0, "KI-N", ka.ANNA, "x", zeit))
        kss.lege_vorgang_an(db, kss.Frage("chat", welt.server_id, str(nummer), ka.ANNA,
                                          "x", zeit))
    kts.zuruecksetzen()
    _takt()
    assert welt.anbieter.anfragen == []
    assert _antworten(welt.seite)["KI-N"]["zustand"] == "stoerung"
    assert _entpacke(ZEILE.fullmatch(welt.spiel.gesendet[0]["befehl"]).group(2))[0] \
        == "stoerung"
    assert _vorgaenge()[("seite", "KI-N")] == ("stoerung", False, True)


def test_entschieden_aber_nicht_zugestellt(welt, monkeypatch):
    from app.db.session import SessionLocal
    from app.services import ki_spieler_service as kss
    from app.services import ki_spieler_takt_service as kts
    from app.services import spielerseite_db_service as sdb

    # 1) Im selben Prozess: die Zustellung scheitert einmal, der Text bleibt im Speicher.
    echt = sdb.schreibe
    versuche = []

    def einmal_kaputt(sql, werte=None):
        if sql.startswith("INSERT INTO ki_antworten"):
            versuche.append(sql)
            if len(versuche) == 1:
                raise sdb.SpielerseiteDbFehler("kurz weg")
        return echt(sql, werte)

    monkeypatch.setattr(sdb, "schreibe", einmal_kaputt)
    ka.seitenfrage(welt.seite, "KI-Z", ka.ANNA, "Wie verdiene ich Mark?")
    _takt()
    assert "KI-Z" not in _antworten(welt.seite)
    _takt()
    assert _antworten(welt.seite)["KI-Z"]["zustand"] == "beantwortet"
    assert len(welt.anbieter.anfragen) == 1
    # 2) Nach einem Neustart ist der Text weg: Stoerung statt leerer Antwort.
    zeit = datetime.now(timezone.utc)
    ka.seitenfrage(welt.seite, "KI-Y", ka.ANNA, "zweite", zeit)
    ka.seitenfrage(welt.seite, "KI-X", ka.BERT, "dritte", zeit)
    with SessionLocal() as db:
        kss.lege_vorgang_an(db, kss.Frage("seite", 0, "KI-Y", ka.ANNA, "x", zeit),
                            "beantwortet")
        kss.lege_vorgang_an(db, kss.Frage("seite", 0, "KI-X", ka.BERT, "x", zeit),
                            "tagesgrenze")
    kts.zuruecksetzen()
    _takt()
    assert _antworten(welt.seite)["KI-Y"]["zustand"] == "stoerung"
    assert _antworten(welt.seite)["KI-X"]["zustand"] == "tagesgrenze"
    assert len(welt.anbieter.anfragen) == 1


def test_wechsel_an_aus_schliesst_einmal(welt, monkeypatch):
    from app.db.session import SessionLocal
    from app.services import ai_settings_service as s
    from app.services import spielerseite_db_service as sdb

    _takt()
    assert _einstellungen(welt.seite)["an"] == "1"
    ka.seitenfrage(welt.seite, "KI-W", ka.ANNA, "kommt zu spaet")
    welt.spiel.frage(ka.ANNA, "auch zu spaet")
    with SessionLocal() as db:
        s.speichere(db, {"funktion_spieler_assistent": False})
    bericht = _takt()
    assert bericht["an"] is False and bericht["fehler"] == []
    assert _antworten(welt.seite)["KI-W"]["zustand"] == "geschlossen"
    assert _entpacke(ZEILE.fullmatch(welt.spiel.gesendet[0]["befehl"]).group(2))[0] \
        == "geschlossen"
    assert _einstellungen(welt.seite)["an"] == "0"
    assert welt.anbieter.anfragen == []
    # Danach: aus heisst aus - keine Abfrage mehr.
    monkeypatch.setattr(sdb, "lies", lambda *a, **k: pytest.fail("Abfrage im Aus"))
    welt.spiel.abfragen.clear()
    assert _takt()["fehler"] == [] and welt.spiel.abfragen == []


def test_falsche_fragenummer_bekommt_nichts(welt):
    ka.seitenfrage(welt.seite, "KI-7K3M9QX2", ka.ANNA, "Wie verdiene ich Mark?")
    ka.seitenfrage(welt.seite, "KI-x'; --", ka.BERT, "Wo ist der Markt?")
    bericht = _takt()
    assert sorted(_antworten(welt.seite)) == ["KI-7K3M9QX2"]
    assert bericht["uebergangen"] == 1 and len(welt.anbieter.anfragen) == 1
    assert ("seite", "KI-x'; --") not in _vorgaenge()


# ------------------------------------------------- erklaerung (Abweichung 10.1)

def test_erklaerung_in_vier_faellen(welt):
    """"1", wenn global, Funktion und ein Kanal an sind ODER noch Fragen liegen."""
    from app.db.session import SessionLocal
    from app.models.ki_spieler_vorgang import KiSpielerVorgang
    from app.services import ai_settings_service as s
    from app.services import ki_spieler_takt_service as kts

    # 1) Alles aus und leer: "0" - ab Werk ohne Zeile (fehlende Zeile = 0) und ohne Abfrage.
    with SessionLocal() as db:
        s.speichere(db, {"aktiv": False})
        assert kts.soll_einstellungen(db, s.hole_einstellungen(db))["erklaerung"] == "0"
    _takt()
    assert _einstellungen(welt.seite).get("erklaerung", "0") == "0"
    # 2) Nur der Chat an: "1" (das Formular der Seite bleibt aus).
    with SessionLocal() as db:
        s.speichere(db, {"aktiv": True})
        ka.einschalten(db, seite=False, chat=True)
    kts.zuruecksetzen()
    _takt()
    assert (_einstellungen(welt.seite)["erklaerung"], _einstellungen(welt.seite)["an"]) == (
        "1", "0")
    # 3) Die Seite an: "1".
    with SessionLocal() as db:
        ka.einschalten(db, seite=True, chat=False)
    kts.zuruecksetzen()
    ka.seitenfrage(welt.seite, "KI-7K3M9QX2", ka.ANNA, "Wie verdiene ich Mark?")
    _takt()
    assert (_einstellungen(welt.seite)["erklaerung"], _einstellungen(welt.seite)["an"]) == (
        "1", "1")
    # 4) Alles aus, aber Fragen gespeichert: "1" ...
    with SessionLocal() as db:
        s.speichere(db, {"funktion_spieler_assistent": False})
    _takt()     # der Wechsel-Lauf selbst schreibt schon "1" - kein Augenblick mit "0"
    assert (_einstellungen(welt.seite)["erklaerung"], _einstellungen(welt.seite)["an"]) == (
        "1", "0")
    _takt()
    assert _einstellungen(welt.seite)["erklaerung"] == "1"
    # ... auch wenn nur noch beim Plugin eine Frage liegt (30 Tage spaeter, Arbeitsbuch und
    # Seite schon leer) ...
    with SessionLocal() as db:
        db.query(KiSpielerVorgang).delete()
        db.commit()
    with welt.seite.begin() as v:
        v.exec_driver_sql("DELETE FROM ki_fragen")
    welt.spiel.frage(ka.ANNA, "Frage, die das Plugin noch aufhebt")
    kts.zuruecksetzen()
    _takt()
    assert _einstellungen(welt.seite)["erklaerung"] == "1"
    # ... und erst "0", wenn wirklich nichts mehr liegt (hoechstens stuendlich geprueft).
    welt.spiel.db.execute("DELETE FROM ki_fragen")
    welt.spiel.db.commit()
    _takt()
    assert _einstellungen(welt.seite)["erklaerung"] == "1"       # Pruefung erst in 1 h
    kts.zuruecksetzen()
    _takt()
    assert _einstellungen(welt.seite)["erklaerung"] == "0"


# ----------------------------------------------------------------- Loeschen

def test_nach_30_tagen_geloescht_auch_im_aus(welt):
    from app.db.session import SessionLocal
    from app.models.ki_spieler_vorgang import KiSpielerVorgang
    from app.services import ai_settings_service as s
    from app.services import ki_spieler_service as kss

    alt = datetime.now(timezone.utc) - timedelta(days=31)
    neu = datetime.now(timezone.utc) - timedelta(days=29)
    with welt.seite.begin() as v:
        for nummer, wann in (("KI-ALT", alt), ("KI-NEU", neu)):
            v.exec_driver_sql("INSERT INTO ki_antworten VALUES (?, ?, ?, ?, ?)",
                              (nummer, "beantwortet", "Text", "", ka.zeit_text(wann)))
    with SessionLocal() as db:
        kss.lege_vorgang_an(db, kss.Frage("seite", 0, "KI-ALT", ka.ANNA, "x", alt),
                            "beantwortet")
        kss.lege_vorgang_an(db, kss.Frage("chat", welt.server_id, "5", ka.ANNA, "x", alt),
                            "fremd")
        kss.lege_vorgang_an(db, kss.Frage("seite", 0, "KI-NEU", ka.ANNA, "x", neu),
                            "beantwortet")
        db.query(KiSpielerVorgang).update({"zugestellt_am": neu})
        db.commit()
        s.speichere(db, {"funktion_spieler_assistent": False})
    _takt()
    assert sorted(_antworten(welt.seite)) == ["KI-NEU"]
    assert sorted(_vorgaenge()) == [("seite", "KI-NEU")]


# -------------------------------------------------------- Nutzlast und Audit

def test_nutzlast_nach_10_3():
    from app.services import ki_spieler_service as kss
    from app.services import ki_spieler_takt_service as kts

    voll = kts.nutzlast(kss.Ergebnis("beantwortet", "\U0001F600" * 400, ("geld", "berufe")))
    assert len(voll) <= 2000 and re.fullmatch(r"[A-Za-z0-9_-]+", voll)
    zustand, seite, antwort = _entpacke(voll)
    assert (zustand, seite) == ("beantwortet", "geld") and len(antwort) <= 350
    assert _entpacke(kts.nutzlast(kss.Ergebnis("fremd", "Text", ("geld",)))) == [
        "fremd", "geld", ""]
    assert _entpacke(kts.nutzlast(kss.Ergebnis("beantwortet", "a\nb", ("../x",)))) == [
        "beantwortet", "", "a b"]
    with pytest.raises(kss.KiSpielerFehler):
        kts.befehl("7; op Anna", kss.Ergebnis("stoerung"))


def test_audit_und_echo_der_leisen_variante(client):
    from app.db.session import SessionLocal
    from app.models.audit_log import AuditLog
    from app.services import process_service
    from app.services.console_service import console_service

    with SessionLocal() as db:
        server = ka.lege_server(db, __import__("pathlib").Path("."), name="leise")
        stdin = io.StringIO()
        process_service._PROCESS_REGISTRY[server.id] = SimpleNamespace(
            process=SimpleNamespace(poll=lambda: None, stdin=stdin))
        try:
            ok, _ = process_service.send_console_command(
                db, server, "freimarken ki-antwort 7 R2VoZWltZXJUZXh0", None,
                system_fallback=True, leise="ki-antwort #7")
            assert ok
            assert stdin.getvalue() == "freimarken ki-antwort 7 R2VoZWltZXJUZXh0\n"
            details = [a.details for a in db.query(AuditLog).filter(
                AuditLog.server_id == server.id).all()]
            assert details == ["ki-antwort #7"]
            echo = console_service.seit(server.id, 0, 50)
            assert not any("R2VoZWltZXJUZXh0" in z for z in echo)
            assert any("freimarken ki-antwort 7 ..." in z for z in echo)
            # Ohne leise wie bisher: die ganze Zeile im Audit.
            process_service.send_console_command(db, server, "list", None)
            assert db.query(AuditLog).filter(AuditLog.server_id == server.id).order_by(
                AuditLog.id.desc()).first().details == "command=list"
        finally:
            process_service._PROCESS_REGISTRY.pop(server.id, None)


# ------------------------------------------------------- Fuer die Oberflaeche

def test_zahlen_fuer_die_oberflaeche(welt):
    from app.db.session import SessionLocal
    from app.services import ai_settings_service as s
    from app.services import ki_spieler_service as kss

    ka.seitenfrage(welt.seite, "KI-U", ka.ANNA, "Wie verdiene ich Mark?")
    welt.spiel.frage(ka.BERT, "Wo ist der Markt?")
    welt.anbieter.antworten = [ka.json_antwort(cache_lesen=0, cache_schreiben=50_000),
                               ka.json_antwort(antwort="Am Platz.", cache_lesen=50_000)]
    _takt()
    with SessionLocal() as db:
        heute = kss.fragen_heute(db)
        assert (heute["gesamt"], heute["zaehlend"], heute["seite"], heute["chat"]) == (
            2, 2, 1, 1)
        quote = kss.cache_trefferquote(db)
        assert (quote["aufrufe"], quote["mit_treffer"]) == (2, 1)
        assert quote["anteil_token"] == pytest.approx(0.5)
        verbrauch = kss.verbrauch_monat(db)
        assert verbrauch["aufrufe"] == 2 and verbrauch["cent"] > 0
        assert verbrauch["deckel_cent"] == 2500
        letzte = {e["kanal"]: e for e in kss.letzte_fragen(db)}
        # Die zwei Aufrufe laufen nebeneinander - welche Attrappen-Antwort wohin ging,
        # ist offen. Die Chat-Antwort traegt erst das Plugin ein.
        assert letzte["seite"]["frage"] == "Wie verdiene ich Mark?"
        assert letzte["seite"]["antwort"] in {"Mit deinem Beruf verdienst du Mark.",
                                              "Am Platz."}
        assert (letzte["chat"]["frage"], letzte["chat"]["antwort"]) == (
            "Wo ist der Markt?", None)
        assert letzte["seite"]["zustand"] == letzte["chat"]["zustand"] == "beantwortet"
        assert kss.wissensstand() is not None
        # Die Schnellpruefung des Takts sagt dasselbe wie die vollen Einstellungen.
        for werte in ({"aktiv": False}, {"aktiv": True, "funktion_spieler_assistent": False},
                      {"funktion_spieler_assistent": True,
                       "spieler_assistent_kanal_seite": False,
                       "spieler_assistent_kanal_chat": False},
                      {"spieler_assistent_kanal_chat": True}):
            s.speichere(db, werte)
            voll = s.hole_einstellungen(db)
            assert s.spieler_auskunft_an(db) == (kss.funktion_an(voll) and any(
                kss.kanal_an(voll, k) for k in kss.KANAELE)), werte


# --------------------------------------------------------------------- DSGVO

def test_dsgvo_auskunft_findet_die_neuen_tabellen(welt, monkeypatch):
    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.services import dsgvo_service

    ka.seitenfrage(welt.seite, "KI-D", ka.ANNA, "Wie verdiene ich Mark?")
    welt.spiel.frage(ka.ANNA, "Chatfrage")
    welt.spiel.db.execute("INSERT INTO ki_hinweis VALUES (?, ?)", (ka.ANNA, "2026-12-19"))
    _takt()
    monkeypatch.setattr(dsgvo_service, "uuid_spalten", lambda server: {
        "ki_fragen": ["spieler"], "ki_hinweis": ["spieler"]})
    with SessionLocal() as db:
        daten = dsgvo_service.auskunft(db, db.get(Server, welt.server_id), ka.ANNA)
    teile = daten["daten"][ka.ANNA]
    assert set(teile["spielerseite"]) >= {"ki_fragen", "ki_antworten"}
    assert set(teile["freimarken"]) == {"ki_fragen", "ki_hinweis"}
    assert "ki_spieler_vorgaenge" in teile["manager"]
    regeln = {(e["schema"], e["tabelle"]): e["regel"] for e in daten["plan"]}
    for schluessel in (("spielerseite", "ki_fragen"), ("spielerseite", "ki_antworten"),
                       ("freimarken", "ki_fragen"), ("freimarken", "ki_hinweis"),
                       ("manager", "ki_spieler_vorgaenge")):
        assert regeln[schluessel] == "loeschen", schluessel
    assert daten["stoerungen"] == []
