"""Bedienung des Managers [25.12.2026]: Zustaende und Knoepfe, Favoriten, Fehlerseiten,
Meldungen, Absendername, App auf dem Startbildschirm."""
from types import SimpleNamespace

import pytest

SEITE = {"Sec-Fetch-Dest": "document", "Accept": "text/html"}


def _login(client, name="admin", passwort="admin123!"):
    antwort = client.post("/login", data={"username": name, "password": passwort},
                          follow_redirects=False)
    assert antwort.status_code == 303, antwort.text


def _server(tmp_path, name="Probe", **werte):
    from app.db.session import SessionLocal
    from app.models.server import Server

    ordner = tmp_path / name
    ordner.mkdir()
    with SessionLocal() as db:
        server = Server(name=name, slug=name.lower(), server_type="paper", mc_version="26.2",
                        base_path=str(ordner), **werte)
        db.add(server)
        db.commit()
        return server.id


def _benutzer(name, rolle, server_id=None):
    from app.core.security import hash_password
    from app.db.session import SessionLocal
    from app.models.server_permission import ServerPermission
    from app.models.user import User

    with SessionLocal() as db:
        user = User(username=name, password_hash=hash_password("Passwort12!"), role=rolle)
        db.add(user)
        db.commit()
        if server_id:
            db.add(ServerPermission(user_id=user.id, server_id=server_id, can_view=True))
            db.commit()
        return user.id


# ------------------------------------------------------------------ Zustand und Knoepfe

@pytest.mark.parametrize("status, schlaf, text, farbe, kann", [
    ("running", False, "läuft", "online", ["stop", "restart"]),
    ("running", True, "läuft", "online", ["stop", "restart", "sleep"]),
    ("stopped", False, "gestoppt", "offline", ["start"]),
    ("stopped", True, "schläft", "sleeping", ["start", "stop"]),
    ("crashed", True, "abgestürzt", "fehler", ["start"]),
    ("starting", False, "startet", "pending", ["stop"]),
    ("stopping", False, "stoppt", "pending", ["stop"]),
    ("backup_running", False, "Backup läuft", "pending", []),
])
def test_ein_zustand_bietet_nur_an_was_geht(client, status, schlaf, text, farbe, kann):
    from app.services.server_service import server_status_view

    sicht = server_status_view(SimpleNamespace(status=status, sleep_enabled=schlaf))
    assert (sicht["text"], sicht["color"], sicht["kann"]) == (text, farbe, kann)


def test_von_hand_gestoppt_wacht_nicht_mehr_auf(client, tmp_path, monkeypatch):
    """Bis zum 25.12.2026 weckte der naechste Beitritt auch einen gestoppten Server."""
    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.services import sleep_proxy_service as sp
    from app.services.server_service import server_status_view

    proxies = []
    monkeypatch.setattr(sp, "start_proxy", lambda nummer, *a, **k: proxies.append(nummer))
    nummer = _server(tmp_path, sleep_enabled=True, port=25990, sleep_internal_port=35990)
    _login(client)

    def stand():
        with SessionLocal() as db:
            sicht = server_status_view(db.get(Server, nummer))
        proxies.clear()
        sp.reconcile_proxies()
        return sicht["text"], sicht["kann"], proxies == [nummer]

    assert stand() == ("schläft", ["start", "stop"], True)
    seite = client.post(f"/servers/{nummer}/stop").text
    assert "Er bleibt aus" in seite
    assert stand() == ("gestoppt", ["start", "sleep"], False)
    ok, satz = sp.request_wake(nummer)
    assert ok is False and "gestoppt" in satz
    client.post(f"/servers/{nummer}/sleep")
    assert stand() == ("schläft", ["start", "stop"], True)
    client.post(f"/servers/{nummer}/stop")
    with SessionLocal() as db:
        sp.gib_frei(db, db.get(Server, nummer))     # so beginnt jeder Start
    assert stand()[2] is True


def test_im_serverkopf_liegt_alles_offen_im_dashboard_unter_mehr(client, tmp_path):
    nummer = _server(tmp_path, sleep_enabled=True)
    _login(client)
    kopf = client.get(f"/servers/{nummer}/logs").text
    dash = client.get("/dashboard").text
    for seite in (kopf, dash):
        for aktion in ("start", "stop", "restart", "sleep"):
            assert seite.count(f'data-aktion="{aktion}"') == 1
    assert 'class="mehr"' not in kopf and 'class="mehr"' in dash
    assert dash.index('data-aktion="sleep"') < dash.index('class="mehr"')


def test_jeder_zustand_hat_ein_deutsches_wort():
    from app.core.constants import SERVER_STATUS_TEXT, SERVER_STATUSES

    assert set(SERVER_STATUSES) <= set(SERVER_STATUS_TEXT)


def test_dashboard_zeigt_beim_gestoppten_server_nur_starten(client, tmp_path):
    nummer = _server(tmp_path)
    _login(client)
    seite = client.get("/dashboard").text
    zeile = seite[seite.index(f'data-server-id="{nummer}"'):seite.index("</tr>", seite.index(f'data-server-id="{nummer}"'))]
    assert "gestoppt" in zeile and "stopped" not in zeile
    for aktion, versteckt in (("start", False), ("stop", True), ("restart", True)):
        kopf = zeile[zeile.index(f'data-aktion="{aktion}"'):]
        assert ("hidden" in kopf[:kopf.index(">")]) is versteckt, aktion


def test_die_liste_liefert_wort_und_knoepfe_fuer_die_auffrischung(client, tmp_path):
    nummer = _server(tmp_path)
    _login(client)
    eintrag = client.get("/api/resources").json()["entries"][0]["server"]
    assert eintrag["status_text"] == "gestoppt" and eintrag["kann"] == ["start"]
    zustand = client.get(f"/api/servers/{nummer}/zustand").json()
    assert (zustand["text"], zustand["kann"], zustand["namen"]) == ("gestoppt", ["start"], [])


def test_der_zustand_eines_servers_braucht_sein_leserecht(client, tmp_path):
    nummer = _server(tmp_path)
    assert client.get(f"/api/servers/{nummer}/zustand").status_code == 401
    _benutzer("fremd", "moderator")
    _login(client, "fremd", "Passwort12!")
    assert client.get(f"/api/servers/{nummer}/zustand").status_code == 404


def test_wer_nur_ansehen_darf_bekommt_keine_knoepfe(client, tmp_path):
    nummer = _server(tmp_path)
    _benutzer("gast", "view_only", nummer)
    _login(client, "gast", "Passwort12!")
    for pfad in ("/dashboard", f"/servers/{nummer}"):
        seite = client.get(pfad).text
        assert "Probe" in seite and "data-aktion=" not in seite, pfad


# ------------------------------------------------------------------ Favoriten

def test_angepinnte_server_stehen_oben_und_nur_beim_eigenen_benutzer(client, tmp_path):
    from app.db.session import SessionLocal
    from app.services import favorit_service

    _server(tmp_path, "Anton")
    zeta = _server(tmp_path, "Zeta")
    zweiter = _benutzer("zweiter", "super_admin")
    _login(client)
    seite = client.get("/dashboard").text
    assert seite.index(">Anton<") < seite.index(">Zeta<")
    for _ in range(2):      # zweimal dasselbe ist kein Fehler
        assert client.post(f"/servers/{zeta}/favorit", data={"an": "true"},
                           follow_redirects=False).status_code == 303
    seite = client.get("/dashboard").text
    assert seite.index(">Zeta<") < seite.index(">Anton<")
    with SessionLocal() as db:
        assert favorit_service.ids(db, zweiter) == set()
    client.post(f"/servers/{zeta}/favorit", data={"an": "false"})
    seite = client.get("/dashboard").text
    assert seite.index(">Anton<") < seite.index(">Zeta<")


def test_anpinnen_braucht_leserecht_und_ueberlebt_kein_loeschen(client, tmp_path):
    from app.db.session import SessionLocal
    from app.models.user import User
    from app.services import favorit_service, user_service

    nummer = _server(tmp_path)
    fremd = _benutzer("fremd", "moderator")
    _login(client, "fremd", "Passwort12!")
    assert client.post(f"/servers/{nummer}/favorit", data={"an": "true"}).status_code == 404
    with SessionLocal() as db:
        favorit_service.setze(db, fremd, nummer, True)
        user_service.delete_user(db, db.get(User, fremd))
        assert favorit_service.ids(db, fremd) == set()


# ------------------------------------------------------------------ Fehlerseiten

def test_eine_falsche_adresse_ergibt_eine_seite_und_fuer_skripte_json(client):
    _login(client)
    seite = client.get("/gibtsnicht", headers=SEITE)
    assert seite.status_code == 404
    assert "Das gibt es hier nicht" in seite.text and "/dashboard" in seite.text
    assert client.get("/gibtsnicht").json() == {"detail": "Not Found"}
    assert client.get("/api/gibtsnicht", headers=SEITE).json() == {"detail": "Not Found"}


def test_die_fehlerseite_uebersetzt_floskeln_und_behaelt_eigene_saetze(client, tmp_path):
    from fastapi import HTTPException

    from app.main import app

    @app.get("/probe-fehler/{art}")
    def _probe(art: str):
        raise HTTPException(403, "Forbidden" if art == "a" else "Das darf nur Lena <b>.")

    try:
        _login(client)
        assert "Dein Konto darf das nicht." in client.get("/probe-fehler/a", headers=SEITE).text
        eigen = client.get("/probe-fehler/b", headers=SEITE).text
        assert "Das darf nur Lena &lt;b&gt;." in eigen
    finally:
        app.router.routes = [r for r in app.router.routes
                             if getattr(r, "path", "") != "/probe-fehler/{art}"]


def test_ohne_anmeldung_verraet_die_fehlerseite_keine_leiste(client):
    seite = client.get("/gibtsnicht", headers=SEITE)
    assert seite.status_code == 404 and "app-sidebar" not in seite.text


# ------------------------------------------------------------------ Mails und Meldungen

def _postfach(db, an=""):
    from app.services import meldung_service

    meldung_service.speichere(db, {
        "smtp_host": "smtp.beispiel.invalid", "smtp_port": "465", "smtp_verfahren": "ssl",
        "smtp_benutzer": "", "smtp_absender": "post" + chr(64) + "beispiel.invalid", "an": an})


def test_manager_und_freimarken_haben_eigene_absendernamen(client, monkeypatch):
    from app.db.session import SessionLocal
    from app.services import meldung_service as m

    briefe = []
    monkeypatch.setattr(m, "_smtp_senden", lambda *a: briefe.append(a[-1]))
    ziel = "wer" + chr(64) + "beispiel.invalid"
    with SessionLocal() as db:
        _postfach(db, an=ziel)
        assert m.sende_mail(db, ziel, "a", "b")[0]
        assert m.sende_mail(db, ziel, "a", "b", absender=m.ABSENDER_FREIMARKEN)[0]
        assert m.melde("Titel", "Text", db=db)[0]
        m.setze_absender_manager(db, "  Mein   Server ")
        assert m.sende_mail(db, ziel, "a", "b")[0]
        with pytest.raises(m.MeldewegFehler):
            m.setze_absender_manager(db, "Bank <x" + chr(64) + "y.invalid>")
    namen = [str(b["From"]).split(" <")[0] for b in briefe]
    assert namen == ["MC Server Manager", "Die Freimarken", "MC Server Manager", "Mein Server"]
    assert len({str(b["From"]).split("<")[1] for b in briefe}) == 1, "dieselbe Adresse"


def test_jedes_ereignis_hat_seine_wege(client, monkeypatch):
    from app.db.session import SessionLocal
    from app.services import benachrichtigung_service as b
    from app.services import meldung_service as m

    wege = []
    monkeypatch.setattr(m, "sende_mail", lambda *a, **k: (wege.append("mail"), (True, "ok"))[1])
    monkeypatch.setattr(m, "sende_ntfy", lambda *a, **k: (wege.append("handy"), (True, "ok"))[1])
    with SessionLocal() as db:
        m._schreib(db, "an", "wer" + chr(64) + "beispiel.invalid")
        m._schreib(db, "ntfy_kanal", "x")
        assert b.wege(db, "absturz") == {"mail", "handy"} and b.wege(db, "start") == set()
        b.speichere(db, {"absturz.handy", "bestellung.mail", "erfunden.mail"})
        assert m.melde("t", "x", db=db, ereignis="absturz")[0] and wege == ["handy"]
        assert m.melde("t", "x", db=db, ereignis="bestellung")[0] and wege == ["handy", "mail"]
        # Abgeschaltet heisst erledigt - der Shop versuchte es sonst jede Minute wieder.
        assert m.melde("t", "x", db=db, ereignis="betrieb")[0] and wege == ["handy", "mail"]


def test_der_fruehere_schalter_gilt_bis_zur_ersten_wahl(client):
    from app.db.session import SessionLocal
    from app.models.app_setting import AppSetting
    from app.services import benachrichtigung_service as b

    with SessionLocal() as db:
        db.add_all([AppSetting(key="betrieb.meldung_absturz", value="0"),
                    AppSetting(key="betrieb.meldung_start", value="1")])
        db.commit()
        assert b.wege(db, "absturz") == set() and b.wege(db, "start") == {"mail", "handy"}
        b.speichere(db, {"absturz.mail"})
        assert b.wege(db, "absturz") == {"mail"} and b.wege(db, "start") == set()


def test_ein_gescheitertes_backup_meldet_sich_ohne_pfad(client, tmp_path, _nie_wirklich_betrieb):
    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.services import backup_service

    nummer = _server(tmp_path)          # leerer Ordner: nichts zu sichern
    with SessionLocal() as db:
        with pytest.raises(ValueError):
            backup_service.create_backup(db=db, server=db.get(Server, nummer),
                                         initiated_by_user_id=None)
    titel, text = _nie_wirklich_betrieb["meldung"][-1]
    assert titel == "Backup fehlgeschlagen: Probe"
    assert str(tmp_path) not in text


def test_ein_geplantes_backup_das_nicht_beginnt_meldet_sich_einmal(client, tmp_path, monkeypatch,
                                                                    _nie_wirklich_betrieb):
    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.services import backup_service, schedule_service

    nummer = _server(tmp_path)
    angaben = {"initiated_by_user_id": None, "backup_type": "scheduled"}
    with SessionLocal() as db:
        with pytest.raises(ValueError):         # leerer Ordner: create_backup meldet selbst
            schedule_service._backup_mit_meldung(db, server=db.get(Server, nummer), **angaben)
    assert len(_nie_wirklich_betrieb["meldung"]) == 1

    def weg(*a, **k):
        raise OSError("//geheim/ablage nicht erreichbar")

    monkeypatch.setattr(backup_service, "_backup_folder_for_server", weg)
    with SessionLocal() as db:
        with pytest.raises(OSError):
            schedule_service._backup_mit_meldung(db, server=db.get(Server, nummer), **angaben)
    assert len(_nie_wirklich_betrieb["meldung"]) == 2
    assert "geheim" not in "".join(_nie_wirklich_betrieb["meldung"][-1])


def test_ein_angehakter_weg_ohne_einrichtung_wird_genannt(client):
    _login(client)
    seite = client.post("/settings/meldungen", data={"an_bei": ["bestellung.handy"]}).text
    assert "Aufs Handy geht noch nichts" in seite and "Mails kommen" not in seite


def test_einstellungen_haben_sicherheit_und_meldungen(client):
    _login(client)
    seite = client.get("/settings").text
    sicherheit = seite[seite.index('data-settings-panel="sicherheit"'):seite.index('data-settings-panel="meldungen"')]
    assert "Automatisch abmelden" in sicherheit and 'value="MC Server Manager"' in sicherheit
    system = seite[seite.index('data-settings-panel="system"'):]
    assert "Automatisch abmelden" not in system
    antwort = client.post("/settings/abmelden", data={"minuten": "60"}, follow_redirects=False)
    assert antwort.headers["location"] == "/settings#sicherheit"


def test_meldungen_speichern_laesst_das_postfach_stehen(client):
    from app.db.session import SessionLocal
    from app.services import benachrichtigung_service, meldung_service

    ziel = "ich" + chr(64) + "beispiel.invalid"
    _login(client)          # vorher: Mit Postfach verlangt ein fremdes Geraet einen Code
    with SessionLocal() as db:
        _postfach(db)
    client.post("/settings/meldungen", data={"an": ziel, "ntfy_server": "https://ntfy.sh",
                                             "an_bei": ["start.mail", "lag.handy"]})
    with SessionLocal() as db:
        werte = meldung_service.einstellungen(db)
        assert werte["an"] == ziel and werte["smtp_host"] == "smtp.beispiel.invalid"
        assert benachrichtigung_service.wege(db, "start") == {"mail"}
        # Umgekehrt: Das Postfach zu speichern laesst den Empfaenger stehen.
        _ = client.post("/settings/postfach", data={"smtp_host": "smtp2.beispiel.invalid",
                                                "smtp_verfahren": "ssl"})
        db.expire_all()
        werte = meldung_service.einstellungen(db)
        assert werte["an"] == ziel and werte["smtp_host"] == "smtp2.beispiel.invalid"


def test_postfach_steht_bei_sicherheit_und_im_shop_nur_der_verweis(client):
    from app.db.session import SessionLocal

    _login(client)
    with SessionLocal() as db:
        _postfach(db)
    seite = client.get("/settings").text
    sicherheit = seite[seite.index('data-settings-panel="sicherheit"'):seite.index('data-settings-panel="meldungen"')]
    assert 'action="/settings/postfach"' in sicherheit and 'value="smtp.beispiel.invalid"' in sicherheit
    assert 'action="/settings/geheimnis"' in sicherheit and 'value="smtp_kennwort"' in sicherheit
    shop = client.get("/shop").text
    assert 'name="smtp_host"' not in shop and 'value="smtp_kennwort"' not in shop
    assert "/settings#sicherheit" in shop and 'action="/shop/meldeweg/test"' in shop
    # Die alten Adressen gibt es nicht mehr - sonst stuende dieselbe Tat an zwei Tueren.
    for alt in ("/shop/meldeweg", "/shop/meldeweg/geheimnis"):
        assert client.post(alt, data={"name": "smtp_kennwort"}).status_code in (404, 405)


def test_ein_leeres_kennwortfeld_loescht_das_kennwort_nicht(client, monkeypatch):
    from app.services import meldung_service

    _login(client)
    gerufen = []
    monkeypatch.setattr(meldung_service, "setze_geheimnis", lambda *a: gerufen.append(a) or "")
    client.post("/settings/geheimnis", data={"name": "smtp_kennwort", "wert": " "})
    assert gerufen == []
    client.post("/settings/geheimnis", data={"name": "smtp_kennwort", "loeschen": "true"})
    assert len(gerufen) == 1


def test_geheimnis_fuehrt_in_seinen_reiter_zurueck(client):
    _login(client)
    for name, reiter in (("ntfy_token", "meldungen"), ("smtp_kennwort", "sicherheit")):
        a = client.post("/settings/geheimnis", data={"name": name, "loeschen": "true"},
                        follow_redirects=False)
        assert a.headers["location"] == "/settings#" + reiter


def test_der_kanal_steht_genau_einmal_da(client, monkeypatch):
    from app.services import ai_secret_service

    monkeypatch.setattr(ai_secret_service, "verschluessele", lambda t: "zu:" + t[::-1])
    monkeypatch.setattr(ai_secret_service, "entschluessele", lambda t: (t or "")[3:][::-1])
    _login(client)
    antwort = client.post("/settings/handy")
    kanal = antwort.text.split('id="kanal" type="text" readonly value="')[1].split('"')[0]
    assert kanal.startswith("mcsm-") and len(kanal) > 25
    assert antwort.headers["cache-control"] == "no-store"
    assert kanal not in client.get("/settings").text
    assert kanal not in client.get("/audit-logs").text
    assert client.post("/settings/handy").text.count(kanal) == 0, "jedes Mal ein neuer"


@pytest.mark.parametrize("pfad", ["/settings/postfach", "/settings/geheimnis", "/settings/mailname", "/settings/mailtest", "/settings/meldungen",
                                  "/settings/handy", "/settings/handy/trennen",
                                  "/settings/meldungen/test"])
def test_nur_der_super_admin_stellt_ein(client, pfad):
    assert client.post(pfad, follow_redirects=False).headers["location"].startswith("/login")
    _benutzer("verwalter", "admin")
    _login(client, "verwalter", "Passwort12!")
    assert client.post(pfad).status_code == 403


# ------------------------------------------------------------------ App und Texte

def test_die_app_beschreibung_nennt_bilder_die_es_gibt(client):
    antwort = client.get("/manifest.webmanifest")
    assert antwort.headers["content-type"].startswith("application/manifest+json")
    daten = antwort.json()
    assert daten["start_url"] == "/dashboard" and daten["display"] == "standalone"
    for bild in daten["icons"]:
        assert client.get(bild["src"]).content[:4] == b"\x89PNG"


def test_die_rueckfrage_steht_auf_jeder_angemeldeten_seite(client):
    assert 'id="rueckfrage"' not in client.get("/login").text
    _login(client)
    assert 'id="rueckfrage"' in client.get("/dashboard").text


def test_kein_browserfenster_fragt_mehr_nach():
    """Rueckfragen laufen ueber data-frage bzw. mcsmFrage (app.js)."""
    from pathlib import Path

    for datei in Path("app/web/templates").glob("*.html"):
        text = datei.read_text(encoding="utf-8")
        assert "return confirm(" not in text, datei.name


def test_groessen_und_zeiten_sind_lesbar():
    from datetime import datetime, timezone

    from app.web.routes.pages import _groesse, _zeitpunkt

    assert [_groesse(z) for z in (0, 900, 2048, 5_600_000, 3 * 1024 ** 3)] == [
        "0 Bytes", "900 Bytes", "2 KB", "5,3 MB", "3,0 GB"]
    assert _zeitpunkt(datetime(2026, 12, 25, 9, 5)) == "25.12.2026, 10:05"
    assert _zeitpunkt(datetime(2026, 7, 1, 9, 5, tzinfo=timezone.utc)) == "01.07.2026, 11:05"
    assert _zeitpunkt(None) == "-"


def test_nur_ein_skript_bewacht_das_absenden():
    """25.12.2026: anmelden.js und app.js setzten beide data-unterwegs - app.js hielt den ersten
    Klick auf "Anmelden" fuer den zweiten, und niemand kam mehr hinein."""
    from pathlib import Path

    treffer = [p.name for p in Path("app/web").rglob("*.*") if p.suffix in (".js", ".html")
               and "unterwegs" in p.read_text(encoding="utf-8")]
    assert treffer == ["app.js"]


def test_freimarken_hinweise_nennen_schluessel_wie_in_der_config():
    from pathlib import Path

    import yaml

    seiten = yaml.safe_load(Path("app/assets/freimarken_felder.yml").read_text(encoding="utf-8"))["seiten"]
    text = " ".join(" ".join(str(s.get("hinweis") or "").split()) for s in seiten)
    for stelle in ("Lockruf reichweite, radius, hoechstens,", "hoechstens (Städte je Bündnis)",
                   "/freimarken blockbuch zurueck"):
        assert stelle in text, stelle
