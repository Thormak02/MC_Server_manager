"""DSGVO-Auskunft (40g): nur Super-Admin, mit Bestaetigung, im Audit-Log, nur lesend."""
from __future__ import annotations

import json

import pytest

import shop_attrappe as sa

ANNA = "11111111-aaaa-4aaa-8aaa-111111111111"
BERT = "22222222-bbbb-4bbb-8bbb-222222222222"


def _anmelden(client, rolle, name):
    from app.core.security import hash_password
    from app.db.session import SessionLocal
    from app.models.user import User

    with SessionLocal() as db:
        db.add(User(username=name, password_hash=hash_password("Egal12345!"), role=rolle,
                    is_active=True))
        db.commit()
    assert client.post("/login", data={"username": name, "password": "Egal12345!"},
                       follow_redirects=False).status_code == 303


@pytest.fixture
def welt(monkeypatch, tmp_path):
    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.services import dsgvo_service

    seite = sa.baue_seite(monkeypatch)
    with seite.begin() as v:
        v.exec_driver_sql("INSERT INTO entbannungsantraege VALUES (?, ?, ?, ?, ?, ?)",
                          ("EB-ABCDEFGH", ANNA, "Anna", 7, "bitte", sa.zeit_text()))
    plugin = sa.Plugin(monkeypatch)
    plugin.db.execute("CREATE TABLE spielernamen (spieler TEXT, name TEXT, zuletzt TEXT)")
    plugin.db.execute("CREATE TABLE buchungen (id INTEGER, von TEXT, an TEXT, betrag INTEGER)")
    plugin.db.execute("CREATE TABLE neu_ohne_regel (wer TEXT)")
    plugin.db.execute("INSERT INTO spielernamen VALUES (?, 'Anna', '2026-12-01')", (ANNA,))
    plugin.db.execute("INSERT INTO buchungen VALUES (1, ?, ?, 5), (2, ?, ?, 7)",
                      (ANNA, BERT, BERT, BERT))
    plugin.db.execute("INSERT INTO neu_ohne_regel VALUES (?)", (ANNA,))
    monkeypatch.setattr(dsgvo_service, "uuid_spalten", lambda server: {
        "spielernamen": ["spieler"], "buchungen": ["von", "an"], "neu_ohne_regel": ["wer"]})
    with SessionLocal() as db:
        server = Server(name="stadt", slug="stadt", server_type="paper", mc_version="26.3",
                        base_path=str(tmp_path / "s"), port=25933, status="running",
                        start_mode="command", start_command="x", freimarken_enabled=True)
        db.add(server)
        db.commit()
        return server.id


def test_40g_nur_super_admin(client, welt):
    _anmelden(client, "admin", "adm")
    assert client.get("/dsgvo", follow_redirects=False).status_code == 403
    assert client.post("/dsgvo/auskunft", data={"eingabe": ANNA, "server_id": str(welt),
                       "bestaetigt": "ja"}, follow_redirects=False).status_code == 403


def test_40g_ohne_bestaetigung_keine_auskunft(client, welt):
    _anmelden(client, "super_admin", "chef")
    antwort = client.post("/dsgvo/auskunft", data={"eingabe": ANNA, "server_id": str(welt)},
                          follow_redirects=False)
    assert antwort.status_code == 303 and antwort.headers["location"] == "/dsgvo"


def test_40g_auskunft_per_name_als_datei_mit_plan_und_protokoll(client, welt):
    _anmelden(client, "super_admin", "chef")
    antwort = client.post("/dsgvo/auskunft", data={
        "eingabe": "anna", "server_id": str(welt), "bestaetigt": "ja", "format": "json"})
    assert antwort.status_code == 200 and "attachment" in antwort.headers["content-disposition"]
    daten = json.loads(antwort.text)
    assert daten["kennungen"] == [ANNA]
    teile = daten["daten"][ANNA]
    assert [z["id"] for z in teile["freimarken"]["buchungen"]] == [1]
    assert teile["spielerseite"]["entbannungsantraege"][0]["text"] == "bitte"
    plan = {(e["schema"], e["tabelle"]): e["regel"] for e in daten["plan"]}
    assert plan[("freimarken", "buchungen")] == "pseudonymisieren"
    assert plan[("freimarken", "spielernamen")] == "loeschen"
    assert plan[("freimarken", "neu_ohne_regel")] == "pruefen"
    assert any("Serverprotokolle" in h for h in daten["hinweise"])
    from app.db.session import SessionLocal
    from app.models.audit_log import AuditLog

    with SessionLocal() as db:
        eintrag, = db.query(AuditLog).filter(AuditLog.action == "dsgvo.auskunft").all()
        assert "anna" in eintrag.details and "bitte" not in eintrag.details


def test_40g_auskunft_als_seite_maskiert(client, welt):
    _anmelden(client, "super_admin", "chef")
    seite = client.post("/dsgvo/auskunft", data={
        "eingabe": ANNA, "server_id": str(welt), "bestaetigt": "ja", "format": "seite"}).text
    assert "neu_ohne_regel" in seite and "pruefen" in seite


def test_40g_der_plan_ist_gueltig_und_loescht_nie_echtgeld():
    from app.services import dsgvo_service as ds

    plan = ds.lade_plan()
    for schluessel in ("spielerseite.bestellungen", "manager.shop_bestellungen",
                       "freimarken.goldbuchungen", "freimarken.buchungen"):
        assert plan[schluessel]["regel"] == "pseudonymisieren", schluessel
    assert ds.regel_fuer(plan, "freimarken", "gibt_es_nicht")["regel"] == "pruefen"
    # Merge 40: Adresshashes der Zweitkonten-Wache und der Goldmark-Kauf der Drachenfluege
    assert ds.regel_fuer(plan, "freimarken", "adresskonten")["regel"] == "loeschen"
    assert ds.regel_fuer(plan, "freimarken", "drachenflug_frei")["regel"] == "pseudonymisieren"
    # H44: eine laufende Auktion haelt fremdes Geld in der Treuhand - nie loeschen
    assert ds.regel_fuer(plan, "freimarken", "auktionen")["regel"] == "behalten"
    # [Q45] Gegner: Kaempfe sind Belege (Lockmittel), Anteile Spielstand.
    assert ds.regel_fuer(plan, "freimarken", "gegner_kampf")["regel"] == "pseudonymisieren"
    assert ds.regel_fuer(plan, "freimarken", "gegner_anteil")["regel"] == "loeschen"
    # [B48] Der Riegel des Wochenbesten Bezwingers bleibt - sonst zahlte die Woche erneut.
    assert ds.regel_fuer(plan, "freimarken", "gegner_wochenpreis")["regel"] == "pseudonymisieren"
    # 42j: offene Buendniseinladungen (einladender, besitzer)
    assert ds.regel_fuer(plan, "freimarken", "buendnis_einladung")["regel"] == "loeschen"
    # 42j-n: die Fertigkeitskurve - eine Zeile ohne Spieler
    assert ds.regel_fuer(plan, "freimarken", "fertigkeit_kurve")["regel"] == "behalten"
    # 44k-n: die Shopbesitzer-Meldung (Schema 119) - Einstellung und offener Umsatz
    assert ds.regel_fuer(plan, "freimarken", "shop_meldung")["regel"] == "loeschen"
    # [R56] Die Auskunft (KI): Plugin-Schritt 127, Seiten-Schritte 12-14, Manager-Arbeitsbuch.
    for schema, tabelle in (("freimarken", "ki_fragen"), ("freimarken", "ki_hinweis"),
                            ("spielerseite", "ki_fragen"), ("spielerseite", "ki_antworten"),
                            ("manager", "ki_spieler_vorgaenge")):
        assert ds.regel_fuer(plan, schema, tabelle)["regel"] == "loeschen", tabelle
    roh = ds.PLAN_DATEI.read_bytes()
    assert roh == roh.decode("ascii").encode("ascii") and b"\r" not in roh


def test_40g_falsche_eingabe_wird_abgewiesen():
    from app.services import dsgvo_service as ds

    with pytest.raises(ValueError):
        ds.kennungen_zu(None, "a b; DROP")


def test_40g_auskunft_schwaerzt_drittdaten_und_meldet_kuerzung(client, welt, monkeypatch):
    # Bert hat Anna gemeldet und ihr ein Geschenk gekauft. Annas Auskunft nennt weder Berts
    # Kennung noch seinen Namen oder seine Mail - aber ihren eigenen Empfaengernamen.
    from app.services import dsgvo_service

    seite = sa.baue_seite(monkeypatch)
    sa.lege_bestellung(seite, "B-GESCHENK", spieler=BERT, empfaenger=ANNA,
                       empfaenger_name="Anna", mail=sa.mailadresse("bert"))
    with seite.begin() as v:
        v.exec_driver_sql("INSERT INTO vertragserklaerungen VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                          ("B-GESCHENK", "widerruf", "seite", "", "", "Bert Berger",
                           sa.mailadresse("bert"), sa.zeit_text()))
    plugin = sa.Plugin(monkeypatch)
    plugin.db.execute("CREATE TABLE spielernamen (spieler TEXT, name TEXT, zuletzt TEXT)")
    plugin.db.execute("CREATE TABLE meldungen (nummer INTEGER, melder TEXT, betroffener TEXT,"
                      " grund TEXT)")
    plugin.db.execute("CREATE TABLE buchungen (id INTEGER, von TEXT, an TEXT, betrag INTEGER)")
    plugin.db.execute("INSERT INTO meldungen VALUES (1, ?, ?, 'baut zu')", (BERT, ANNA))
    plugin.db.execute("INSERT INTO buchungen VALUES (1, ?, ?, 5), (2, ?, ?, 7)",
                      (ANNA, BERT, BERT, ANNA))
    monkeypatch.setattr(dsgvo_service, "uuid_spalten", lambda server: {
        "meldungen": ["melder", "betroffener"], "buchungen": ["von", "an"]})
    monkeypatch.setattr(dsgvo_service, "GRENZE", 2)
    _anmelden(client, "super_admin", "chef")
    antwort = client.post("/dsgvo/auskunft", data={
        "eingabe": ANNA, "server_id": str(welt), "bestaetigt": "ja", "format": "json"})
    assert antwort.status_code == 200
    text = antwort.text
    assert BERT not in text and "bert" + chr(64) not in text and "Bert Berger" not in text
    daten = json.loads(text)
    teile = daten["daten"][ANNA]
    assert teile["freimarken"]["meldungen"][0]["betroffener"] == ANNA
    assert teile["spielerseite"]["bestellungen"][0]["empfaenger_name"] == "Anna"
    assert teile["spielerseite"]["bestellungen"][0]["name"] == "Artikel gold_5"
    assert teile["spielerseite"]["vertragserklaerungen"][0]["name"].startswith("(geschwaerzt")
    assert any("Gekuerzt" in s and "freimarken.buchungen" in s for s in daten["stoerungen"])
    assert not any("meldungen" in s for s in daten["stoerungen"])


def test_auskunft_findet_kaeufe_von_vor_der_verknuepfung(client, welt, monkeypatch):
    """Anna kaufte als Gast und verknuepfte erst danach: Ihre Kennung steht in keiner Spalte
    des Kaufs, er gehoert ihrem Konto. Bert bekam das Geschenk und erfaehrt nicht, von wem."""
    from app.db.session import SessionLocal
    from app.models.shop_bestellung import ShopBestellung
    from app.services import dsgvo_service

    nummer, fremd = "FM-AAAA2222", "FM-BBBB3333"
    seite = sa.baue_seite(monkeypatch)
    for n, konto in ((nummer, "a" * 32), (fremd, "c" * 32)):
        sa.lege_angaben(seite, n, konto=konto, von="Oma Gisela", von_gast=1, gruss="Hallo Bert")
        sa.lege_bestellung(seite, n, spieler="", empfaenger=BERT, empfaenger_name="Bert",
                           mail=sa.mailadresse(konto[0]))
    with seite.begin() as v:
        v.exec_driver_sql("INSERT INTO webkonten VALUES (?, ?, ?, ?, ?)",
                          ("a" * 32, sa.mailadresse("a"), ANNA, sa.zeit_text(), sa.zeit_text()))
        v.exec_driver_sql("INSERT INTO vertragserklaerungen VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                          (nummer, "widerruf", "seite", "", "", "Anna Alt",
                           sa.mailadresse("a"), sa.zeit_text()))
    with SessionLocal() as db:
        for n, konto in ((nummer, "a" * 32), (fremd, "c" * 32)):
            db.add(_beleg(ShopBestellung, n, konto))
        db.commit()
    dritte = dsgvo_service.lade_drittdaten()

    def auskunft(kennung):
        stoerungen = []
        eigene = dsgvo_service._kontobestellungen(kennung, stoerungen)
        teile, stoerung = dsgvo_service._seite(kennung, dritte, stoerungen, eigene)
        with SessionLocal() as db:
            teile.update(dsgvo_service._manager(db, kennung, dritte, eigene))
        assert (stoerung, stoerungen) == ("", [])
        return teile

    anna = auskunft(ANNA)
    for tabelle in ("bestellungen", "bestell_angaben", "vertragserklaerungen",
                    "shop_bestellungen"):
        assert [z["nummer"] for z in anna[tabelle]] == [nummer], tabelle
    assert anna["bestellungen"][0]["mail"] == sa.mailadresse("a")
    assert anna["vertragserklaerungen"][0]["name"] == "Anna Alt"
    assert anna["bestell_angaben"][0]["von"] == "Oma Gisela"
    assert anna["shop_bestellungen"][0]["gruss"] == "Hallo Bert"
    # Der Beschenkte ist fuer Anna eine andere Person.
    assert BERT not in str(anna) and anna["bestellungen"][0]["empfaenger_name"] != "Bert"

    bert = auskunft(BERT)
    assert len(bert["bestellungen"]) == len(bert["shop_bestellungen"]) == 2
    for geheim in ("FM-", "Gisela", "Hallo Bert", "Anna Alt", "a" * 32, sa.mailadresse("a")):
        assert geheim not in str(bert), geheim


def _beleg(klasse, nummer, konto):
    """Ein Beleg im Manager, wie der Takt ihn fuer einen Gast anlegt."""
    from datetime import datetime

    werte = {"nummer": nummer, "konto": konto, "spieler": "", "empfaenger": BERT,
             "empfaenger_name": "Bert", "geschenk": True, "geschenk_von": "Oma Gisela",
             "geschenk_von_gast": True, "gruss": "Hallo Bert"}
    for spalte in klasse.__table__.columns:
        if spalte.name in werte or spalte.nullable or spalte.default is not None \
                or spalte.primary_key and spalte.name == "id":
            continue
        art = spalte.type.python_type
        werte[spalte.name] = datetime(2026, 12, 24) if art is datetime else art()
    return klasse(**werte)


def test_40g_mehrdeutiger_name_verlangt_die_uuid(monkeypatch):
    from app.services import dsgvo_service as ds

    plugin = sa.Plugin(monkeypatch)
    plugin.db.execute("CREATE TABLE spielernamen (spieler TEXT, name TEXT, zuletzt TEXT)")
    plugin.db.execute("INSERT INTO spielernamen VALUES (?, 'Anna', '2026-11-01'), "
                      "(?, 'anna', '2026-12-01')", (ANNA, BERT))
    with pytest.raises(ValueError) as fehler:
        ds.kennungen_zu(None, "Anna")
    assert ANNA in str(fehler.value) and BERT in str(fehler.value) and "UUID" in str(fehler.value)
    plugin.db.execute("DELETE FROM spielernamen WHERE spieler = ?", (BERT,))
    assert ds.kennungen_zu(None, "Anna") == [ANNA]
