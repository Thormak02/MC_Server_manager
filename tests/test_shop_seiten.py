"""Die Seiten /shop und /bestellungen: wer sie sieht, wer was darf, was geprueft wird.

DREI STUFEN: Bestellungen LESEN ab Admin, Zahlung bestaetigen und stornieren nur
Super-Admin (die Bestaetigung loest eine Goldmark-Buchung aus, Plan 12a.4), und die
Shop-Pflege - Preise, Rechte je Artikel, Postfach - nur Super-Admin.
"""
from __future__ import annotations

import pytest

import shop_attrappe as sa

PNG = bytes([0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A]) + b"\x00" * 32


def _anmelden(client, rolle, name):
    from app.core.security import hash_password
    from app.db.session import SessionLocal
    from app.models.user import User

    with SessionLocal() as db:
        person = User(username=name, password_hash=hash_password("Egal12345!"), role=rolle,
                      is_active=True)
        db.add(person)
        db.commit()
        nummer = person.id
    assert client.post("/login", data={"username": name, "password": "Egal12345!"},
                       follow_redirects=False).status_code == 303
    return nummer


def _beleg(nummer="FM-ABCDEFGH"):
    from app.db.session import SessionLocal
    from app.models.shop_bestellung import ShopBestellung

    with SessionLocal() as db:
        db.add(ShopBestellung(nummer=nummer, spieler=sa.KAEUFER, empfaenger=sa.KAEUFER,
                              empfaenger_name="Anna", artikel="gold_5", art="goldmark",
                              name="25 Goldmark", inhalt="25 Goldmark", preis_cent=500,
                              goldmark=25, mail=sa.mailadresse("kaeufer"),
                              fassung="2026-12-01"))
        db.commit()


# ------------------------------------------------------------------ Tore

@pytest.mark.parametrize("pfad", ["/shop", "/bestellungen"])
def test_ohne_anmeldung_geht_es_zur_anmeldung(client, pfad):
    antwort = client.get(pfad, follow_redirects=False)
    assert antwort.status_code == 303 and antwort.headers["location"] == "/login"


@pytest.mark.parametrize("pfad", ["/shop", "/bestellungen"])
def test_ein_moderator_sieht_keine_der_seiten(client, pfad):
    _anmelden(client, "moderator", "mod")
    assert client.get(pfad, follow_redirects=False).status_code == 403


def test_ein_admin_liest_die_bestellungen_aber_bestaetigt_nicht(client):
    _beleg()
    _anmelden(client, "admin", "verwalter")

    seite = client.get("/bestellungen?alle=1")
    assert seite.status_code == 200
    assert "FM-ABCDEFGH" in seite.text
    assert 'action="/bestellungen/bezahlt"' not in seite.text, (
        "ein Knopf, den die Route abweist")
    assert sa.mailadresse("kaeufer") not in seite.text, "die Mail sieht nur der Super-Admin"

    for pfad in ("/bestellungen/bezahlt", "/bestellungen/storniert", "/bestellungen/erneut"):
        antwort = client.post(pfad, data={"nummer": "FM-ABCDEFGH"}, follow_redirects=False)
        assert antwort.status_code == 403, pfad
    assert client.get("/shop", follow_redirects=False).status_code == 403


def test_der_super_admin_bestaetigt_und_wird_vermerkt(client):
    from app.db.session import SessionLocal
    from app.models.audit_log import AuditLog
    from app.models.shop_bestellung import ShopBestellung

    _beleg()
    chef = _anmelden(client, "super_admin", "chef")

    antwort = client.post("/bestellungen/bezahlt", data={"nummer": "fm-abcdefgh"},
                          follow_redirects=False)

    assert antwort.status_code == 303 and antwort.headers["location"] == "/bestellungen"
    with SessionLocal() as db:
        beleg = db.get(ShopBestellung, "FM-ABCDEFGH")
        assert beleg.bezahlt_am is not None and beleg.bezahlt_von_user_id == chef
        audit = " ".join(str(z.details) for z in db.query(AuditLog).all())
    assert sa.mailadresse("kaeufer") not in audit


# ------------------------------------------------------------------ /shop

@pytest.fixture
def seite(client, monkeypatch):
    engine = sa.baue_seite(monkeypatch)
    _anmelden(client, "super_admin", "chef")
    return engine


def test_die_shopseite_saet_die_werksvorgabe_in_ein_leeres_sortiment(client, seite):
    antwort = client.get("/shop")

    assert antwort.status_code == 200
    artikel = sa.zeilen(seite, "SELECT artikel, art, preis_cent, goldmark, rechte "
                               "FROM shop_sortiment ORDER BY reihenfolge")
    assert [a["artikel"] for a in artikel][:2] == ["gold_2", "gold_5"]
    preise = {a["artikel"]: (a["preis_cent"], a["goldmark"]) for a in artikel}
    assert preise["gold_10"] == (1000, 55) and preise["gold_50"] == (5000, 275)
    assert preise["gutschein_5"] == (500, 25)
    rechte = {a["artikel"]: a["rechte"] for a in artikel}
    assert rechte["foerderer_30"] == ("freimarken.extra.parzellen.2 freimarken.extra.gruppe.1"
                                      " freimarken.welt.vogtei")
    assert rechte["stifter_30"] == ("freimarken.extra.parzellen.4 freimarken.extra.gruppe.2"
                                    " freimarken.welt.vogtei")
    einst = sa.zeilen(seite, "SELECT offen, fassung, postfach_bereit FROM shop_einstellungen")
    assert einst == [{"offen": 0, "fassung": "", "postfach_bereit": 0}], "ab Werk zu"

    client.get("/shop")
    assert len(sa.zeilen(seite, "SELECT artikel FROM shop_sortiment")) == len(artikel), \
        "nur in ein LEERES Sortiment"


def test_ein_freier_text_als_recht_kommt_nicht_durch(client, seite):
    client.get("/shop")
    for boese in ("freimarken.extra.parzellen.2 op Angreifer", "*",
                  "freimarken.extra.unbekannt.2", "freimarken.extra.parzellen.0"):
        antwort = client.post("/shop/artikel", data={
            "artikel": "foerderer_30", "art": "mitgliedschaft", "name": "F", "inhalt": "x",
            "preis": "10,00", "tage": "30", "stufe": "foerderer", "rechte": boese,
            "aktiv": "1", "reihenfolge": "10"}, follow_redirects=False)
        assert antwort.status_code == 303
    rechte = sa.zeilen(seite, "SELECT rechte FROM shop_sortiment WHERE artikel = "
                              "'foerderer_30'")[0]["rechte"]
    assert rechte.startswith("freimarken.extra.parzellen.2 freimarken.extra.gruppe.1"), \
        "keine der boesen Zeilen darf gespeichert sein"


def test_ein_artikel_wird_geaendert(client, seite):
    client.get("/shop")
    antwort = client.post("/shop/artikel", data={
        "artikel": "gold_5", "art": "goldmark", "name": "30 Goldmark", "inhalt": "mehr",
        "preis": "6", "goldmark": "30", "aktiv": "1", "verschenkbar": "1",
        "reihenfolge": "20"}, follow_redirects=False)
    assert antwort.status_code == 303
    zeile = sa.zeilen(seite, "SELECT preis_cent, goldmark, verschenkbar FROM shop_sortiment "
                             "WHERE artikel = 'gold_5'")[0]
    assert zeile == {"preis_cent": 600, "goldmark": 30, "verschenkbar": 1}


@pytest.mark.parametrize("link,gut", [
    ("https://paypal.me/Probe1", True),
    ("https://www.paypal.com/paypalme/Probe1", True),
    ("http://paypal.me/Probe1", False),
    ("https://paypal.me/Probe1/5EUR", False),
    ("https://paypal.me.boese.example/Probe1", False),
    ("https://paypal.me/Pro-be", False),
    ("javascript:alert(1)", False),
])
def test_der_paypal_link_hat_nur_zwei_formen(client, seite, link, gut):
    client.get("/shop")
    client.post("/shop/einstellungen", data={
        "paypal_link": link, "bearbeitungszeit": "zwei Tage", "monatskosten": "30",
        "max_offene": "3", "kaffee_min": "1", "kaffee_max": "100"}, follow_redirects=False)
    gespeichert = sa.zeilen(seite, "SELECT paypal_link FROM shop_einstellungen")[0]
    assert (gespeichert["paypal_link"] == link) is gut


def test_das_formular_setzt_postfach_bereit_nicht(client, seite):
    """postfach_bereit setzt NUR die angekommene Testmail."""
    client.get("/shop")
    client.post("/shop/einstellungen", data={
        "offen": "1", "postfach_bereit": "1", "bearbeitungszeit": "x", "monatskosten": "30",
        "max_offene": "3", "kaffee_min": "1", "kaffee_max": "100"}, follow_redirects=False)
    zeile = sa.zeilen(seite, "SELECT offen, postfach_bereit FROM shop_einstellungen")[0]
    assert zeile == {"offen": 1, "postfach_bereit": 0}


def test_das_qr_bild_ist_nur_png(client, seite):
    client.get("/shop")

    client.post("/shop/qr", files={"qr": ("qr.svg", b"<svg onload=x>", "image/svg+xml")},
                follow_redirects=False)
    assert sa.zeilen(seite, "SELECT qr_png FROM shop_einstellungen")[0]["qr_png"] is None

    from app.services import shop_service

    gross = PNG + b"\x00" * shop_service.QR_HOECHSTENS
    client.post("/shop/qr", files={"qr": ("qr.png", gross, "image/png")},
                follow_redirects=False)
    assert sa.zeilen(seite, "SELECT qr_png FROM shop_einstellungen")[0]["qr_png"] is None

    client.post("/shop/qr", files={"qr": ("qr.png", PNG, "image/png")},
                follow_redirects=False)
    assert sa.zeilen(seite, "SELECT qr_png FROM shop_einstellungen")[0]["qr_png"] == PNG
    bild = client.get("/shop/qr.png")
    assert bild.status_code == 200 and bild.content == PNG
    assert bild.headers["content-type"] == "image/png"


def test_der_takt_wird_mit_einem_freimarken_server_eingeschaltet(client, seite, tmp_path):
    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.services import shop_service

    with SessionLocal() as db:
        ohne = Server(name="ohne", slug="ohne", server_type="paper", mc_version="26.3",
                      base_path=str(tmp_path), port=25911, status="stopped",
                      start_mode="command", start_command="x", freimarken_enabled=False)
        db.add(ohne)
        db.commit()
        ohne_id = ohne.id

    client.post("/shop/takt", data={"server_id": str(ohne_id), "takt_an": "true"},
                follow_redirects=False)
    with SessionLocal() as db:
        assert shop_service.takt_an(db) is False, "ohne Freimarken-Server bleibt er aus"
        assert shop_service.shop_server(db) is None


# ------------------------------------------------- Weltrechte gegen die config.yml

WELTEN = chr(10).join((
    "welten:",
    "  vogtei:",
    "    art: gewoehnlich",
    "    premium: true",
    "  stollenberg:",
    "    art: gewoehnlich",
    "  kornmark:",
    "    premium: false",
    "  heide:",
    "    premium:",
    "")) + chr(10)


def _shop_server(tmp_path, config: str | None):
    """Ein Freimarken-Server als Shop-Server - mit dieser config.yml oder ohne eine."""
    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.services import shop_service

    basis = tmp_path / "shopserver"
    ordner = basis / "plugins" / "Freimarken"
    ordner.mkdir(parents=True)
    if config is not None:
        (ordner / "config.yml").write_text(config, encoding="utf-8", newline=chr(10))
    with SessionLocal() as db:
        server = Server(name="stadt", slug="stadt", server_type="paper", mc_version="26.3",
                        base_path=str(basis), port=25931, status="stopped",
                        start_mode="command", start_command="x", freimarken_enabled=True)
        db.add(server)
        db.commit()
        shop_service.setze_shop_server(db, server.id)


def _foerderer_mit(client, rechte):
    return client.post("/shop/artikel", data={
        "artikel": "foerderer_30", "art": "mitgliedschaft", "name": "F", "inhalt": "x",
        "preis": "10,00", "tage": "30", "stufe": "foerderer", "rechte": rechte,
        "aktiv": "1", "reihenfolge": "10"}, follow_redirects=False)


def _rechte(seite):
    return sa.zeilen(seite, "SELECT rechte FROM shop_sortiment WHERE artikel = "
                            "'foerderer_30'")[0]["rechte"]


def test_ein_weltrecht_braucht_eine_premiumwelt_des_shop_servers(client, seite, tmp_path):
    """R7 (manager_web-4): Ein Vertipper ('vogtie') oder eine Welt ohne premium: true
    wird beim Speichern abgewiesen - das Plugin fragt das Recht nur bei einer
    Premiumwelt ab, die Lieferung waere wirkungslos."""
    client.get("/shop")
    _shop_server(tmp_path, WELTEN)
    vorher = _rechte(seite)

    for falsch in ("vogtie", "stollenberg", "kornmark", "heide"):
        assert _foerderer_mit(client, "freimarken.extra.parzellen.3 freimarken.welt."
                              + falsch).status_code == 303
        assert _rechte(seite) == vorher, falsch
        assert "ist keine Welt mit premium: true" in client.get("/shop").text, falsch

    _foerderer_mit(client, "freimarken.extra.parzellen.3 freimarken.welt.vogtei")
    assert _rechte(seite) == "freimarken.extra.parzellen.3 freimarken.welt.vogtei"


def test_ohne_lesbare_welten_wird_kein_weltrecht_gespeichert(client, seite, tmp_path):
    """Kein Shop-Server oder keine lesbare config.yml: Ein Weltrecht wird mit einem
    klaren Satz abgewiesen. Ohne Weltrecht geht das Speichern weiter."""
    client.get("/shop")
    vorher = _rechte(seite)

    _foerderer_mit(client, "freimarken.extra.parzellen.3 freimarken.welt.vogtei")
    assert _rechte(seite) == vorher
    assert "wenn ein Shop-Server gewaehlt ist" in client.get("/shop").text

    _shop_server(tmp_path, None)
    _foerderer_mit(client, "freimarken.extra.parzellen.3 freimarken.welt.vogtei")
    assert _rechte(seite) == vorher
    assert "config.yml des Shop-Servers stadt ist nicht lesbar" in client.get("/shop").text

    _foerderer_mit(client, "freimarken.extra.parzellen.3")
    assert _rechte(seite) == "freimarken.extra.parzellen.3"


def test_erneut_versuchen_macht_den_klickenden_zum_bestaetiger(client):
    """Die Route reicht die user_id des Super-Admins weiter - mit ihr sendet der Takt."""
    from datetime import datetime, timezone

    from app.db.session import SessionLocal
    from app.models.shop_bestellung import ShopBestellung
    from app.services.shop_takt_service import GRENZE_VERSUCHE

    _beleg()
    with SessionLocal() as db:
        beleg = db.get(ShopBestellung, "FM-ABCDEFGH")
        beleg.bezahlt_am = datetime.now(timezone.utc)
        beleg.fehlversuche = GRENZE_VERSUCHE
        beleg.letzter_fehler = "Der Bestaetiger darf die Freischaltung nicht mehr senden."
        db.commit()
    chef = _anmelden(client, "super_admin", "chef")

    antwort = client.post("/bestellungen/erneut", data={"nummer": "FM-ABCDEFGH"},
                          follow_redirects=False)

    assert antwort.status_code == 303
    with SessionLocal() as db:
        beleg = db.get(ShopBestellung, "FM-ABCDEFGH")
        assert (beleg.bezahlt_von_user_id, beleg.fehlversuche) == (chef, 0)


def test_ein_wartendes_storno_haelt_die_anderen_seiten_nicht_an(client):
    """nC-2: Waehrend der Takt die Vertragsbestaetigung sendet, haelt er SCHLOSS_VERTRAG,
    und das Storno wartet daran. Es wartet im Fadenvorrat und nicht in der
    Ereignisschleife - eine andere Seite antwortet, solange das Schloss gehalten wird.
    Gewartet in der Schleife, kaeme das GET erst nach dem Schloss."""
    import asyncio
    import threading

    import httpx

    import app.main as main_module
    from app.db.session import SessionLocal
    from app.models.shop_bestellung import ShopBestellung
    from app.services import shop_service

    _beleg()
    _anmelden(client, "super_admin", "chef")
    gehalten, frei = threading.Event(), threading.Event()

    def halte_das_schloss():
        with shop_service.SCHLOSS_VERTRAG:
            gehalten.set()
            frei.wait(1.5)

    halter = threading.Thread(target=halte_das_schloss, daemon=True)
    halter.start()
    assert gehalten.wait(5)

    async def beides():
        weg = httpx.ASGITransport(app=main_module.app)
        async with httpx.AsyncClient(transport=weg, base_url="http://testserver",
                                     cookies=client.cookies) as gast:
            storno = asyncio.create_task(gast.post(
                "/bestellungen/storniert", data={"nummer": "FM-ABCDEFGH"}))
            await asyncio.sleep(0.2)              # das Storno steht am Schloss
            leicht = await gast.get("/login")
            schloss_noch_gehalten = halter.is_alive()
            frei.set()
            return leicht.status_code, schloss_noch_gehalten, (await storno).status_code

    leicht, noch_gehalten, storniert = asyncio.run(beides())
    halter.join(5)

    assert leicht < 500
    assert noch_gehalten, "das GET kam erst, als das Schloss frei war"
    assert storniert == 303
    with SessionLocal() as db:
        assert db.get(ShopBestellung, "FM-ABCDEFGH").storniert_am is not None


# ------------------------------------------------------------------ Menue

def test_das_menue_zeigt_die_zahl_aus_dem_zwischenwert(client, monkeypatch):
    from app.services import shop_takt_service

    _anmelden(client, "admin", "verwalter")
    monkeypatch.setattr(shop_takt_service, "offene_bestellungen", lambda: 4)
    assert "Bestellungen (4)" in client.get("/dashboard").text

    monkeypatch.setattr(shop_takt_service, "offene_bestellungen", lambda: None)
    seite = client.get("/dashboard").text
    assert "Bestellungen" in seite and "Bestellungen (" not in seite


def test_das_menue_fragt_beim_rendern_keine_datenbank(client, monkeypatch):
    """Der Zaehler liest den Zwischenwert - eine haengende Spielerseite kostet nichts."""
    from app.services import spielerseite_db_service as sdb

    def nie(*_a, **_k):
        raise AssertionError("das Menue darf nicht zur Datenbank")

    monkeypatch.setattr(sdb, "_engine_holen", nie)
    _anmelden(client, "admin", "verwalter")
    assert client.get("/dashboard").status_code == 200


def test_der_shop_steht_unter_freimarken_nicht_im_menue(client):
    """Wunsch vom 01.12.2026: Der Shop gilt fuer alle Freimarken-Server und steht auf der
    Startseite von Freimarken; dort leuchtet auch der Menueeintrag. Knoepfe nur fuer die
    Stufe, die die Zielroute hereinlaesst."""
    _anmelden(client, "super_admin", "chef")
    menue = client.get("/dashboard").text
    assert 'href="/shop"' not in menue and 'href="/freimarken"' in menue
    start = client.get("/freimarken").text
    assert start.count('href="/shop"') == 1 and 'href="/bestellungen"' in start
    seite = client.get("/shop").text
    assert '<a href="/freimarken" class="active">Freimarken</a>' in seite
    assert '<a href="/freimarken" class="">Freimarken</a>' in menue

    client.post("/logout")
    _anmelden(client, "admin", "verwalter")
    start = client.get("/freimarken").text
    assert 'href="/shop"' not in start and 'href="/bestellungen"' in start

    client.post("/logout")
    _anmelden(client, "moderator", "mod")
    start = client.get("/freimarken").text
    assert client.get("/freimarken").status_code == 200
    assert 'href="/shop"' not in start and 'href="/bestellungen"' not in start
    assert "<h2>Shop</h2>" not in start


def test_ein_moderator_sieht_den_menuepunkt_nicht(client, monkeypatch):
    from app.services import shop_takt_service

    monkeypatch.setattr(shop_takt_service, "offene_bestellungen", lambda: 4)
    _anmelden(client, "moderator", "mod")
    seite = client.get("/dashboard").text
    assert 'href="/bestellungen"' not in seite and 'href="/shop"' not in seite
