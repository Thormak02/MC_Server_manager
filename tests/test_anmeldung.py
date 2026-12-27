"""Schritt 5 der Ueberarbeitung: Anmelden am Manager mit Mailcode, Sitzungen, Notfallweg.

Der TestClient spricht als "testclient" mit dem Host "testserver" - fuer den Manager ist das
ein fremdes Geraet, kein Server-PC.
"""
from __future__ import annotations

import re
from datetime import timedelta

import pytest

ADMIN = {"username": "admin", "password": "admin123!"}
MAIL = "chef" + chr(64) + "beispiel.invalid"


@pytest.fixture
def post(client, monkeypatch, _nie_wirklich_melden):
    """Ein eingerichtetes Postfach; zurueck kommt die Liste der verschickten Mails."""
    from app.db.session import SessionLocal
    from app.services import meldung_service

    with SessionLocal() as db:
        meldung_service.speichere(db, {
            "smtp_host": "smtp.beispiel.invalid", "smtp_port": "465", "smtp_verfahren": "ssl",
            "smtp_benutzer": "", "smtp_absender": "post" + chr(64) + "beispiel.invalid",
            "smtp_kennwort": ""})
        assert meldung_service.einstellungen(db)["postfach_eingerichtet"]
    return _nie_wirklich_melden["mail"]


def _neuer_browser():
    from fastapi.testclient import TestClient

    import app.main as main_module

    return TestClient(main_module.app)


def _setze_mail(mail=MAIL, name="admin"):
    from sqlalchemy import select

    from app.db.session import SessionLocal
    from app.models.user import User

    with SessionLocal() as db:
        user = db.scalar(select(User).where(User.username == name))
        user.mail = mail
        db.commit()


def _code(mails) -> str:
    return re.search(r"\b(\d{6})\b", str(mails[-1]["Subject"])).group(1)


def _an(client, daten=ADMIN, **mehr):
    return client.post("/login", data={**daten, **mehr}, follow_redirects=False)


def _gib(client, code):
    return client.post("/login/code", data={"code": code}, follow_redirects=False)


def _ist_drin(client) -> bool:
    return client.get("/dashboard", follow_redirects=False).status_code == 200


def _hinweis(client, pfad="/login/code") -> str:
    treffer = re.search(r'<div class="flash[^>]*>(.*?)</div>', client.get(pfad).text, re.S)
    return treffer.group(1) if treffer else ""


# ------------------------------------------------------------------ Code per Mail

def test_ohne_postfach_genuegt_das_passwort(client):
    assert _an(client).headers["location"] == "/dashboard"
    assert _ist_drin(client)


def test_neues_geraet_braucht_den_code_danach_nicht_mehr(client, post):
    _setze_mail()
    assert _an(client).headers["location"] == "/login/code"
    assert not _ist_drin(client)                       # das Passwort allein ist noch nichts
    [mail] = post
    text = mail.get_body(("plain",)).get_content()
    assert mail["To"] == MAIL and "http" not in text and "admin" in text
    seite = client.get("/login/code").text
    assert MAIL not in seite and "c…" in seite and "Spam-Ordner" in seite

    assert _gib(client, _code(post)).headers["location"] == "/dashboard"
    assert _ist_drin(client)
    client.post("/logout")
    assert not _ist_drin(client)
    assert _an(client).headers["location"] == "/dashboard" and len(post) == 1

    # Ein anderer Browser ist ein anderes Geraet.
    assert _an(_neuer_browser()).headers["location"] == "/login/code" and len(post) == 2


def test_nach_neunzig_tagen_wieder_ein_code(client, post, monkeypatch):
    from app.services import anmeldung_service as a

    _setze_mail()
    _an(client)
    _gib(client, _code(post))
    client.post("/logout")
    echt = a._jetzt
    monkeypatch.setattr(a, "_jetzt", lambda: echt() + timedelta(days=89))
    assert _an(client).headers["location"] == "/dashboard"
    client.post("/logout")
    monkeypatch.setattr(a, "_jetzt", lambda: echt() + timedelta(days=91))
    assert _an(client).headers["location"] == "/login/code"


def test_wer_keine_adresse_hat_hinterlegt_sie_beim_anmelden(client, post):
    from app.db.session import SessionLocal
    from app.models.user import User

    assert _an(client).headers["location"] == "/login/mail" and post == []
    assert client.get("/login/code", follow_redirects=False).headers["location"] == "/login/mail"
    client.post("/login/mail", data={"mail": "quatsch"})
    assert post == []
    antwort = client.post("/login/mail", data={"mail": MAIL}, follow_redirects=False)
    assert antwort.headers["location"] == "/login/code" and post[0]["To"] == MAIL
    with SessionLocal() as db:
        assert db.get(User, 1).mail is None            # erst der Code macht sie gueltig
    assert _gib(client, _code(post)).headers["location"] == "/dashboard"
    with SessionLocal() as db:
        user = db.get(User, 1)
        assert user.mail == MAIL and user.mail_bestaetigt_am is not None


def test_eine_hinterlegte_adresse_laesst_sich_beim_anmelden_nicht_umbiegen(client, post):
    _setze_mail()
    _an(client)
    client.post("/login/mail", data={"mail": "boese" + chr(64) + "beispiel.invalid"})
    client.post("/login/code/neu")
    assert {m["To"] for m in post} == {MAIL}


def test_der_code_an_die_vorige_adresse_bestaetigt_die_neue_nicht(client, post):
    from app.db.session import SessionLocal
    from app.models.user import User

    _an(client)
    for _ in range(3):
        client.post("/login/mail", data={"mail": MAIL})
    client.post("/login/mail", data={"mail": "vertippt" + chr(64) + "beispiel.invalid"})
    assert len(post) == 3
    _gib(client, _code(post))
    assert not _ist_drin(client)
    with SessionLocal() as db:
        assert db.get(User, 1).mail is None


def test_zwei_halbe_anmeldungen_nur_die_erste_hinterlegt_ihre_adresse(client, post):
    from app.db.session import SessionLocal
    from app.models.user import User

    anderer = _neuer_browser()
    for browser, mail in ((anderer, "x" + chr(64) + "beispiel.invalid"), (client, MAIL)):
        _an(browser)
        browser.post("/login/mail", data={"mail": mail})
    _gib(client, _code(post))
    fremder = re.search(r"\d{6}", str(post[0]["Subject"])).group(0)
    assert _gib(anderer, fremder).headers["location"].startswith("/login")
    assert not _ist_drin(anderer)
    with SessionLocal() as db:
        assert db.get(User, 1).mail == MAIL


def test_nach_fuenf_falschen_codes_ist_schluss(client, post):
    _setze_mail()
    _an(client)
    richtig = _code(post)
    falsch = "000000" if richtig != "000000" else "111111"
    for uebrig in ("4 Versuche", "3 Versuche", "2 Versuche", "ein Versuch"):
        assert _gib(client, falsch).headers["location"] == "/login/code"
        assert uebrig in _hinweis(client)
    # Ein neuer Code gibt keine neuen Versuche.
    client.post("/login/code/neu")
    assert _gib(client, falsch).headers["location"] == "/login"
    assert _gib(client, _code(post)).headers["location"] == "/login" and not _ist_drin(client)


def test_der_alte_code_gilt_nach_einem_neuen_nicht_mehr(client, post):
    _setze_mail()
    _an(client)
    alt = _code(post)
    client.post("/login/code/neu")
    if alt != _code(post):
        _gib(client, alt)
        assert not _ist_drin(client)
    _gib(client, _code(post))
    assert _ist_drin(client)


def test_code_verfaellt_und_gehoert_zu_seiner_anmeldung(client, post, monkeypatch):
    from app.services import anmeldung_service as a

    _setze_mail()
    _an(client)
    code = _code(post)
    anderer = _neuer_browser()
    _an(anderer)
    if code != _code(post):
        _gib(anderer, code)
        assert not _ist_drin(anderer)
    echt = a._jetzt
    monkeypatch.setattr(a, "_jetzt", lambda: echt() + timedelta(minutes=16))
    _gib(client, code)
    assert not _ist_drin(client)


def test_hoechstens_sechs_mails_je_stunde(client, post):
    _setze_mail()
    for _ in range(9):
        _an(_neuer_browser())
    assert len(post) == 6
    _an(client)
    assert "Notfallcode" in _hinweis(client)


def test_scheitert_die_mail_steht_der_grund_da(client, post, monkeypatch):
    from app.services import meldung_service

    def kaputt(*a, **k):
        raise TimeoutError

    monkeypatch.setattr(meldung_service, "_smtp_senden", kaputt)
    _setze_mail()
    assert _an(client).headers["location"] == "/login/code"
    assert "antwortet nicht" in _hinweis(client)


def test_nach_einer_stoerung_des_postfachs_kommt_der_code_sofort(client, post, monkeypatch):
    from app.services import meldung_service

    echt = meldung_service._smtp_senden

    def kaputt(*a, **k):
        raise ConnectionRefusedError

    _setze_mail()
    monkeypatch.setattr(meldung_service, "_smtp_senden", kaputt)
    for _ in range(8):
        _an(_neuer_browser())
    _an(client)
    monkeypatch.setattr(meldung_service, "_smtp_senden", echt)
    client.post("/login/code/neu")
    _gib(client, _code(post))
    assert _ist_drin(client)


def test_die_datenbank_haelt_keinen_code_und_kein_token_im_klartext(client, post):
    from sqlalchemy import text

    from app.db.session import engine

    _setze_mail()
    _an(client)
    code = _code(post)
    with engine.connect() as v:
        roh = str(v.execute(text("SELECT * FROM user_anmeldecodes")).all())
        assert code not in roh
        _gib(client, code)
        roh = str(v.execute(text("SELECT * FROM user_geraete")).all())
    assert client.cookies["mcsm_session_geraet"] not in roh


# ------------------------------------------------------------------ Notfallweg

def _neue_codes(client) -> list[str]:
    seite = client.post("/konto/notfallcodes", data={"passwort": ADMIN["password"]})
    assert seite.headers["cache-control"] == "no-store"
    return re.findall(r"<li><code>([0-9A-Z]{5}-[0-9A-Z]{5})</code></li>", seite.text)


def test_notfallcode_gilt_genau_einmal(client, post):
    _setze_mail()
    _an(client)
    _gib(client, _code(post))
    codes = _neue_codes(client)
    assert len(set(codes)) == 10 and codes[0] not in client.get("/konto").text

    anderer = _neuer_browser()
    _an(anderer)
    assert _gib(anderer, " " + codes[0].lower().replace("-", " ")).headers["location"] == "/dashboard"
    assert _ist_drin(anderer) and "Notfallcode" in str(post[-1]["Subject"])
    dritter = _neuer_browser()
    _an(dritter)
    _gib(dritter, codes[0])
    assert not _ist_drin(dritter)
    # Neue Codes entwerten die alten.
    _neue_codes(client)
    _gib(dritter, codes[1])
    assert not _ist_drin(dritter)


def test_notfallcode_eines_anderen_benutzers_gilt_nicht(client, post):
    _setze_mail()
    _an(client)
    _gib(client, _code(post))
    codes = _neue_codes(client)
    client.post("/users", data={"username": "berta", "password": "Geheim123!", "role": "moderator",
                                "mail": "berta" + chr(64) + "beispiel.invalid"})
    berta = _neuer_browser()
    _an(berta, {"username": "berta", "password": "Geheim123!"})
    assert berta.get("/login/code", follow_redirects=False).status_code == 200
    _gib(berta, codes[0])
    assert not _ist_drin(berta)


@pytest.mark.parametrize("gegenstelle,kopf,vor_ort", [
    ("127.0.0.1", {"host": "localhost:8000"}, True),
    ("127.0.0.1", {"host": "127.0.0.1:8000"}, True),
    ("::1", {"host": "[::1]:8000"}, True),
    # Ueber Caddy: Name der Seite, dazu die Kopfzeilen der Weiterleitung.
    ("127.0.0.1", {"host": "manager.beispiel.invalid"}, False),
    ("127.0.0.1", {"host": "localhost", "x-forwarded-for": "127.0.0.1"}, False),
    ("127.0.0.1", {"host": "localhost", "x-forwarded-proto": "https"}, False),
    ("127.0.0.1", {"host": "localhost", "forwarded": "for=127.0.0.1"}, False),
    ("127.0.0.1", {"host": "localhost", "via": "1.1 Caddy"}, False),
    # Von aussen mit gefaelschtem Namen.
    ("203.0.113.9", {"host": "localhost:8000"}, False),
    ("192.168.0.20", {"host": "127.0.0.1"}, False),
    ("127.0.0.1", {"host": "localhost.beispiel.invalid"}, False),
    ("127.0.0.1", {"host": "[kaputt"}, False),
    ("127.0.0.1", {}, False),
])
def test_wer_am_server_pc_sitzt(gegenstelle, kopf, vor_ort):
    from starlette.requests import Request

    from app.services.anmeldung_service import ist_vor_ort

    anfrage = Request({"type": "http", "method": "POST", "path": "/login", "query_string": b"",
                       "client": (gegenstelle, 5000),
                       "headers": [(k.encode(), v.encode()) for k, v in kopf.items()]})
    assert ist_vor_ort(anfrage) is vor_ort


def test_hinter_uvicorns_weiterleitung_gilt_niemand_als_vor_ort():
    """Der echte Weg: uvicorn setzt die Gegenstelle aus X-Forwarded-For neu - schickt ein
    Fremder dort 127.0.0.1 mit, steht hinten wirklich 127.0.0.1."""
    import asyncio

    from starlette.requests import Request
    from uvicorn.middleware.proxy_headers import ProxyHeadersMiddleware

    from app.services.anmeldung_service import ist_vor_ort

    gesehen = []

    async def ziel(scope, receive, send):
        gesehen.append((scope["client"][0], ist_vor_ort(Request(scope))))

    scope = {"type": "http", "method": "POST", "path": "/login", "query_string": b"",
             "scheme": "http", "client": ("127.0.0.1", 5000),
             "headers": [(b"host", b"localhost"), (b"x-forwarded-for", b"127.0.0.1")]}
    asyncio.run(ProxyHeadersMiddleware(ziel, trusted_hosts="127.0.0.1")(scope, None, None))
    assert len(gesehen) == 1 and gesehen[0][1] is False


def test_am_server_pc_ohne_code_aber_nie_ohne_passwort(client, post, monkeypatch):
    from app.services import anmeldung_service as a

    _setze_mail()
    monkeypatch.setattr(a, "ist_vor_ort", lambda request: True)
    assert _an(client, {**ADMIN, "password": "falsch"}).headers["location"] == "/login"
    assert _an(client).headers["location"] == "/dashboard" and post == []
    # Der Browser ist damit nicht fuer draussen freigeschaltet.
    client.post("/logout")
    monkeypatch.setattr(a, "ist_vor_ort", lambda request: False)
    assert _an(client).headers["location"] == "/login/code"


# ------------------------------------------------------------------ Sitzung

def test_abmelden_gilt_auch_fuer_das_alte_cookie(client):
    """Eine Abfrage im Hintergrund, die beim Abmelden noch lief, setzt ihr Cookie danach
    wieder - vorher war man damit wieder angemeldet."""
    _an(client)
    alt = client.cookies["mcsm_session"]
    client.post("/logout")
    client.cookies.set("mcsm_session", alt)
    assert not _ist_drin(client)


def test_nur_bedienung_haelt_die_sitzung(client, monkeypatch):
    from app.services import anmeldung_service as a

    echt = a._jetzt
    uhr = {"stunden": 0.0}
    monkeypatch.setattr(a, "_jetzt", lambda: echt() + timedelta(hours=uhr["stunden"]))
    _an(client)
    seite = {"sec-fetch-dest": "document"}
    uhr["stunden"] = 7
    assert client.get("/dashboard", headers=seite, follow_redirects=False).status_code == 200
    uhr["stunden"] = 14
    assert client.get("/api/sitzung").json()["rest"] == pytest.approx(3600, abs=60)
    # Abfragen der offenen Seite: Sie gehen, verlaengern aber nichts.
    for kopf in ({"sec-fetch-dest": "empty"}, {"accept": "application/json"}):
        assert client.get("/api/resources", headers=kopf).status_code == 200
    uhr["stunden"] = 15.1
    antwort = client.get("/konto", headers=seite, follow_redirects=False)
    assert antwort.headers["location"] == "/login?weiter=/konto"
    assert "8 Stunden" in _hinweis(client, "/login")


def test_das_zeichen_beim_tippen_verlaengert(client, monkeypatch):
    from app.services import anmeldung_service as a

    echt = a._jetzt
    _an(client)
    monkeypatch.setattr(a, "_jetzt", lambda: echt() + timedelta(hours=7))
    assert client.post("/api/sitzung").json()["rest"] == pytest.approx(8 * 3600, abs=60)
    client.post("/logout")
    assert client.get("/api/sitzung").status_code == client.post("/api/sitzung").status_code == 401


def test_frist_einstellen(client):
    from app.db.session import SessionLocal
    from app.services import anmeldung_service as a

    _an(client)
    assert "Automatisch abmelden" in client.get("/settings").text
    client.post("/settings/abmelden", data={"minuten": "60"})
    with SessionLocal() as db:
        assert a.frist_minuten(db) == 60
        client.post("/settings/abmelden", data={"minuten": "7"})
        assert a.frist_minuten(db) == 60
    client.post("/users", data={"username": "berta", "password": "Geheim123!", "role": "admin"})
    berta = _neuer_browser()
    _an(berta, {"username": "berta", "password": "Geheim123!"})
    assert berta.post("/settings/abmelden", data={"minuten": "1440"}).status_code == 403


def test_neues_passwort_beendet_alle_anderen_sitzungen(client):
    _an(client)
    anderer = _neuer_browser()
    _an(anderer)
    assert _ist_drin(anderer)
    client.post("/konto/passwort", data={"passwort": "falsch", "neu": "Neues12345!",
                                         "neu2": "Neues12345!"})
    assert _ist_drin(anderer)
    client.post("/konto/passwort", data={"passwort": ADMIN["password"], "neu": "Neues12345!",
                                         "neu2": "Neues12345!"})
    assert _ist_drin(client) and not _ist_drin(anderer)
    assert _an(anderer).headers["location"] == "/login"


def test_ein_kopiertes_cookie_ueberlebt_weder_passwortwechsel_noch_abmelden(client, post):
    _setze_mail()
    _an(client)
    _gib(client, _code(post))

    def kopie(*namen):
        dieb = _neuer_browser()
        for name in namen:
            dieb.cookies.set(name, client.cookies[name])
        return dieb

    beide = ("mcsm_session", "mcsm_session_geraet")
    dieb, nur_geraet = kopie(*beide), kopie("mcsm_session_geraet")
    assert _ist_drin(kopie(*beide))
    client.post("/konto/passwort", data={"passwort": ADMIN["password"], "neu": "Neues12345!",
                                         "neu2": "Neues12345!"})
    assert _ist_drin(client)
    assert not _ist_drin(dieb)
    # Auch als bekanntes Geraet gilt die Kopie nicht mehr, das Original schon.
    neu = {**ADMIN, "password": "Neues12345!"}
    assert _an(nur_geraet, neu).headers["location"] == "/login/code"
    # Zweimal angemeldet, einmal abgemeldet: Es bleibt keine Sitzung zurueck.
    dieb = kopie(*beide)
    client.cookies.delete("mcsm_session")
    assert _an(client, neu).headers["location"] == "/dashboard"
    client.post("/logout")
    assert not _ist_drin(dieb)


def test_zwei_benutzer_in_einem_browser_behalten_beide_ihr_geraet(client, post):
    _setze_mail()
    _an(client)
    _gib(client, _code(post))
    client.post("/users", data={"username": "berta", "password": "Geheim123!", "role": "moderator",
                                "mail": "berta" + chr(64) + "beispiel.invalid"})
    berta = {"username": "berta", "password": "Geheim123!"}
    client.post("/logout")
    assert _an(client, berta).headers["location"] == "/login/code"
    _gib(client, _code(post))
    for wer in (ADMIN, berta, ADMIN):
        client.post("/logout")
        assert _an(client, wer).headers["location"] == "/dashboard", wer["username"]


def test_zuruecksetzen_und_sperren_durch_den_admin_wirft_hinaus(client):
    _an(client)
    client.post("/users", data={"username": "berta", "password": "Geheim123!", "role": "moderator"})
    berta = _neuer_browser()
    wer = {"username": "berta", "password": "Geheim123!"}
    _an(berta, wer)
    assert _ist_drin(berta)
    client.post("/users/2/reset-password", data={"new_password": "Anderes123!"})
    assert not _ist_drin(berta) and _ist_drin(client)
    _an(berta, {**wer, "password": "Anderes123!"})
    assert _ist_drin(berta)
    client.post("/users/2/deactivate")
    assert not _ist_drin(berta)
    client.post("/users/2/delete")
    assert client.get("/users").status_code == 200


def test_geraet_entfernen_nur_das_eigene(client):
    _an(client)
    client.post("/users", data={"username": "berta", "password": "Geheim123!", "role": "moderator"})
    berta = _neuer_browser()
    _an(berta, {"username": "berta", "password": "Geheim123!"})
    eigene = re.findall(r"/konto/geraete/(\d+)/entfernen", client.get("/konto").text)
    fremde = re.findall(r"/konto/geraete/(\d+)/entfernen", berta.get("/konto").text)
    assert len(eigene) == len(fremde) == 1 and eigene != fremde
    berta.post("/konto/geraete/" + eigene[0] + "/entfernen")
    assert _ist_drin(client)
    client.post("/konto/geraete/" + eigene[0] + "/entfernen")
    assert not _ist_drin(client) and _ist_drin(berta)


def test_offene_konsole_endet_mit_der_anmeldung(client, monkeypatch, tmp_path):
    from starlette.websockets import WebSocketDisconnect

    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.websocket import console_ws

    monkeypatch.setattr(console_ws, "ANMELDUNG_PRUEFEN", 0.05)
    with SessionLocal() as db:
        db.add(Server(name="stadt", slug="stadt", server_type="paper", mc_version="26.3",
                      base_path=str(tmp_path), port=25999, status="stopped",
                      start_mode="command", start_command="x"))
        db.commit()
    with pytest.raises(WebSocketDisconnect):
        with client.websocket_connect("/ws/servers/1/console") as ws:
            ws.receive_text()
    _an(client)
    with pytest.raises(WebSocketDisconnect):
        with client.websocket_connect("/ws/servers/1/console",
                                      headers={"origin": "https://boese.invalid"}) as ws:
            ws.receive_text()
    with client.websocket_connect("/ws/servers/1/console",
                                  headers={"origin": "http://testserver"}) as ws:
        client.post("/logout")
        with pytest.raises(WebSocketDisconnect) as ende:
            while True:
                ws.receive_text()
    assert ende.value.code == 1008


def test_schutz_gegen_fremde_formulare_greift_noch(client, monkeypatch):
    """conftest schaltet ihn fuer alle Proben ab - hier ist er an."""
    from fastapi.testclient import TestClient

    import app.core.config as config
    import app.main as main_module

    monkeypatch.setenv("MCSM_CSRF_PROTECTION_ENABLED", "true")
    config.get_settings.cache_clear()
    with_schutz = TestClient(main_module.create_app())
    _an(with_schutz)
    pfad, daten = "/settings/abmelden", {"minuten": "60"}
    fremd = {"origin": "https://boese.invalid"}
    assert with_schutz.post(pfad, data=daten).status_code == 403
    assert with_schutz.post(pfad, data=daten, headers=fremd).status_code == 403
    assert with_schutz.post("/api/sitzung", headers=fremd).status_code == 403
    # Auch zwischen Passwort und Code.
    monkeypatch.setattr("app.services.anmeldung_service.postfach_da", lambda db: True)
    halb = TestClient(main_module.create_app())
    assert _an(halb).headers["location"] == "/login/mail"
    assert halb.post("/login/mail", data={"mail": MAIL}, headers=fremd).status_code == 403
    eigen = {"origin": "http://testserver"}
    assert with_schutz.post(pfad, data=daten, headers=eigen,
                            follow_redirects=False).status_code == 303
    config.get_settings.cache_clear()


# ------------------------------------------------------------------ Sperre

def _falsch(client, mal=8):
    for _ in range(mal):
        _an(client, {**ADMIN, "password": "falsch"})


def _ereignis_adresse(monkeypatch, adresse):
    from app.services import anmeldung_service as a

    monkeypatch.setattr(a, "adresse_von", lambda request: adresse)


def test_viele_versuche_zugleich_bekommen_nicht_mehr_als_acht(client, monkeypatch):
    from concurrent.futures import ThreadPoolExecutor

    from app.api.routers import auth
    from app.services import security_service

    geprueft = []
    echt = auth.authenticate_credentials
    monkeypatch.setattr(auth, "authenticate_credentials",
                        lambda *a: geprueft.append(1) or echt(*a))
    browser = [_neuer_browser() for _ in range(24)]
    with ThreadPoolExecutor(24) as pool:
        list(pool.map(lambda b: _an(b, {**ADMIN, "password": "falsch"}), browser))
    assert 1 <= len(geprueft) <= 8 and security_service._LAUFEND == []


def test_seltsame_eingaben_sind_kein_serverfehler(client, monkeypatch):
    from app.services import auth_service

    def nie(*a):
        raise AssertionError("ohne Namen wird kein Passwort geprueft")

    for passwort in ("x" * 5000, "a\x00b"):
        assert _an(client, {**ADMIN, "password": passwort}).status_code == 303
        assert _an(client, {"username": "niemand", "password": passwort}).status_code == 303
    monkeypatch.setattr(auth_service, "verify_password", nie)
    assert _an(client, {"username": "  ", "password": "x"}).status_code == 303


def test_bekanntes_geraet_ohne_gespeicherte_adressen(client, post, monkeypatch):
    """MCSM_SECURITY_LOG_IP=false: Dann zaehlen auf dem bekannten Geraet nur dessen Versuche."""
    from app.services import security_service

    monkeypatch.setattr(security_service, "_effective_ip", lambda ip: None)
    _setze_mail()
    _an(client)
    _gib(client, _code(post))
    client.post("/logout")
    _falsch(_neuer_browser())
    assert "Zu viele" in _hinweis_nach(_neuer_browser())
    assert _an(client).headers["location"] == "/dashboard"
    client.post("/logout")
    _falsch(client)
    assert "Zu viele" in _hinweis_nach(client)


def test_fremde_sperren_den_admin_nicht_aus(client, post, monkeypatch):
    _setze_mail()
    _an(client)
    _gib(client, _code(post))
    client.post("/logout")
    _ereignis_adresse(monkeypatch, "203.0.113.9")
    fremder = _neuer_browser()
    _falsch(fremder)
    assert "Zu viele" in _hinweis_nach(fremder)
    # Auch von anderswo unter diesem Namen: gesperrt. Das bekannte Geraet nicht.
    _ereignis_adresse(monkeypatch, "198.51.100.7")
    assert "Zu viele" in _hinweis_nach(_neuer_browser())
    assert _an(client).headers["location"] == "/dashboard"


def _hinweis_nach(client) -> str:
    _an(client)
    return _hinweis(client, "/login")


def test_auch_ein_bekanntes_geraet_darf_nicht_endlos_raten(client, post):
    _setze_mail()
    _an(client)
    _gib(client, _code(post))
    client.post("/logout")
    _falsch(client)
    assert "Zu viele" in _hinweis_nach(client)


def test_die_sperre_endet_nach_einer_viertelstunde(client):
    from sqlalchemy import text

    from app.db.session import engine

    _falsch(client)
    assert "Zu viele" in _hinweis_nach(client)
    with engine.begin() as v:
        v.execute(text("UPDATE security_events SET created_at = datetime(created_at, '-16 minutes')"))
    assert _an(client).headers["location"] == "/dashboard"


# ------------------------------------------------------------------ Ruecksprung

def test_nach_der_anmeldung_zurueck_auf_die_seite(client, post):
    _setze_mail()
    antwort = client.get("/settings?tab=ki&x=1", follow_redirects=False)
    ziel = antwort.headers["location"]
    assert ziel == "/login?weiter=/settings%3Ftab%3Dki%26x%3D1"
    assert 'name="weiter" value="/settings?tab=ki&amp;x=1"' in client.get(ziel).text
    # Ein Tippfehler im Passwort verliert das Ziel nicht.
    weiter = "/settings?tab=ki&x=1"
    assert _an(client, {**ADMIN, "password": "falsch"}, weiter=weiter).headers["location"] == ziel
    _an(client, weiter=weiter)
    # "Zurück zur Anmeldung" auf der Code-Seite auch nicht.
    assert 'name="weiter" value="/settings?tab=ki&amp;x=1"' in client.get("/login").text
    assert _gib(client, _code(post)).headers["location"] == weiter


def test_frisch_geoeffnet_ist_kein_ziel_aber_ein_klick_aufs_dashboard(client):
    # Ohne Ziel setzt static/js/login.js die zuletzt benutzte Seite ein.
    assert client.get("/dashboard", follow_redirects=False).headers["location"] == "/login"
    klick = client.get("/dashboard", headers={"referer": "http://testserver/konto"},
                       follow_redirects=False)
    assert klick.headers["location"] == "/login?weiter=/dashboard"


def test_nach_einem_formular_zurueck_auf_dessen_seite(client):
    kopf = {"referer": "http://testserver/servers/create?a=1"}
    antwort = client.post("/settings/abmelden", data={"minuten": "60"}, headers=kopf,
                          follow_redirects=False)
    assert antwort.headers["location"] == "/login?weiter=/servers/create%3Fa%3D1"
    assert "nicht ausgeführt" in _hinweis(client, "/login")
    fremd = client.post("/settings/abmelden", data={"minuten": "60"},
                        headers={"referer": "https://boese.invalid/x"}, follow_redirects=False)
    assert fremd.headers["location"] == "/login"
    # Eine Abfrage im Hintergrund hat keine Seite, auf die man zurueck will.
    assert client.get("/dashboard", headers={"sec-fetch-mode": "cors"},
                      follow_redirects=False).headers["location"] == "/login"


@pytest.mark.parametrize("ziel", [
    "https://boese.invalid", "//boese.invalid", "/\\boese.invalid", "/\t/boese.invalid",
    "javascript:alert(1)", "/login", "/login/code", "/logout", "/api/resources", "/", "",
    "/" + "a" * 2000, " //boese.invalid"])
def test_nur_eigene_seiten_als_ziel(client, ziel):
    from app.services.anmeldung_service import sicheres_ziel

    assert sicheres_ziel(ziel) == ""
    assert _an(client, weiter=ziel).headers["location"] == "/dashboard"


def test_cookies_ueber_https_nur_verschluesselt(client):
    from fastapi.testclient import TestClient

    import app.main as main_module

    sicher = TestClient(main_module.app, base_url="https://testserver")
    for browser, soll in ((sicher, True), (client, False)):
        zeilen = _an(browser).headers.get_list("set-cookie")
        assert len(zeilen) == 2
        for zeile in zeilen:
            assert ("secure" in zeile.lower()) is soll, zeile
            assert "httponly" in zeile.lower() and "samesite=lax" in zeile.lower()


# ------------------------------------------------------------------ Mein Konto

def test_adresse_aendern_braucht_passwort_und_code(client, post):
    from app.db.session import SessionLocal
    from app.models.user import User

    _setze_mail()
    _an(client)
    _gib(client, _code(post))
    neu = "neu" + chr(64) + "beispiel.invalid"
    client.post("/konto/mail", data={"mail": neu, "passwort": "falsch"})
    assert len(post) == 1
    client.post("/konto/mail", data={"mail": neu, "passwort": ADMIN["password"]})
    assert post[-1]["To"] == neu and "Spam-Ordner" in client.get("/konto").text
    code = _code(post)
    client.post("/konto/mail/code", data={"code": "000000" if code != "000000" else "111111"})
    with SessionLocal() as db:
        assert db.get(User, 1).mail == MAIL
    client.post("/konto/mail/code", data={"code": code})
    with SessionLocal() as db:
        assert db.get(User, 1).mail == neu
    assert post[-1]["To"] == MAIL and "geändert" in str(post[-1]["Subject"])


def test_der_code_fuer_eine_adresse_meldet_niemanden_an(client, post):
    """Vorgaenge haben einen Zweck: Der Code des Adresswechsels oeffnet keine Anmeldung."""
    from app.db.session import SessionLocal
    from app.models.anmeldung import UserAnmeldecode
    from app.models.user import User
    from app.services import anmeldung_service as a

    _setze_mail()
    _an(client)
    _gib(client, _code(post))
    client.post("/konto/mail", data={"mail": "x" + chr(64) + "beispiel.invalid",
                                     "passwort": ADMIN["password"]})
    with SessionLocal() as db:
        [zeile] = db.query(UserAnmeldecode).all()
        assert zeile.zweck == "mailwechsel"
        token = a.beginne_vorgang(db, db.get(User, 1), "mailwechsel", MAIL)
        assert a.vorgang(db, token, ("geraet", "mail")) is None


def test_admin_setzt_die_adresse_eines_benutzers(client, post):
    _setze_mail()
    _an(client)
    _gib(client, _code(post))
    berta = "berta" + chr(64) + "beispiel.invalid"
    client.post("/users", data={"username": "berta", "password": "Geheim123!", "role": "moderator"})
    client.post("/users/2/mail", data={"mail": "quatsch"})
    client.post("/users/2/mail", data={"mail": berta})
    assert berta in client.get("/users").text
    browser = _neuer_browser()
    _an(browser, {"username": "berta", "password": "Geheim123!"})
    assert post[-1]["To"] == berta
    _gib(browser, _code(post))
    assert _ist_drin(browser)
    assert browser.post("/users/1/mail", data={"mail": berta}).status_code == 403
    # Die eigene Adresse aendert auch der Super-Admin nur mit Passwort und Code.
    antwort = client.post("/users/1/mail", data={"mail": berta}, follow_redirects=False)
    assert antwort.headers["location"] == "/konto"


def test_falsche_passwoerter_auf_der_kontoseite_haben_eine_grenze(client):
    _an(client)
    for _ in range(8):
        client.post("/konto/notfallcodes", data={"passwort": "falsch"})
    antwort = client.post("/konto/notfallcodes", data={"passwort": ADMIN["password"]})
    assert "Zu viele" in antwort.text and "notfallcodes\">" not in antwort.text


def test_eigenes_passwort_nur_mit_dem_bisherigen(client):
    _an(client)
    antwort = client.post("/users/1/reset-password", data={"new_password": "Anderes123!"},
                          follow_redirects=False)
    assert antwort.headers["location"] == "/konto"
    client.post("/logout")
    _an(client)
    assert _ist_drin(client)
    assert client.get("/konto/notfallcodes", follow_redirects=False).headers["location"] == "/konto"


def test_ein_geloeschter_startbenutzer_kommt_nicht_wieder(client):
    from sqlalchemy import select

    from app.db import init_db
    from app.db.session import SessionLocal
    from app.models.user import User

    _an(client)
    client.post("/users", data={"username": "chef", "password": "Geheim123!", "role": "super_admin"})
    chef = _neuer_browser()
    _an(chef, {"username": "chef", "password": "Geheim123!"})
    chef.post("/users/1/delete")
    init_db._seed_super_admin()
    with SessionLocal() as db:
        assert db.scalars(select(User.username)).all() == ["chef"]
        # Gibt es keinen Super Admin mehr, kommt er wieder - sonst kaeme niemand mehr hinein.
        db.query(User).delete()
        db.commit()
    init_db._seed_super_admin()
    with SessionLocal() as db:
        assert db.scalars(select(User.username)).all() == ["admin"]


def test_bestehende_datenbank_bekommt_die_spalten(client):
    from sqlalchemy import inspect, text

    from app.db import init_db
    from app.db.session import engine

    with engine.begin() as v:
        v.execute(text("ALTER TABLE users DROP COLUMN mail"))
        v.execute(text("ALTER TABLE users DROP COLUMN mail_bestaetigt_am"))
    init_db._ensure_user_schema()
    init_db._ensure_user_schema()
    assert {"mail", "mail_bestaetigt_am"} <= {s["name"] for s in inspect(engine).get_columns("users")}


def test_mails_gehen_lesbar_und_ohne_verdaechtige_kopfzeilen_hinaus(client, post):
    """Gemeldet am 24.12.2026: Die Mails landeten im Spam."""
    _setze_mail()
    _an(client)
    [mail] = post
    schlicht, gestaltet = mail.iter_parts()
    assert mail.get_content_type() == "multipart/alternative"
    assert schlicht.get_content_type() == "text/plain" and "<" not in schlicht.get_content()
    assert gestaltet.get_content_type() == "text/html"
    for teil in (schlicht, gestaltet):
        assert teil["Content-Transfer-Encoding"] == "quoted-printable"
    assert mail["Auto-Submitted"] == "auto-generated" and mail["Reply-To"] is None
    assert max(mail.as_bytes()) < 128
