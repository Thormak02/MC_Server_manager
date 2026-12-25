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
    assert antwort.status_code == 303 and antwort.headers["location"].split("?")[0] == "/login"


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

    for pfad in ("/bestellungen/bezahlt", "/bestellungen/storniert", "/bestellungen/erneut",
                 "/bestellungen/stornomail"):
        antwort = client.post(pfad, data={"nummer": "FM-ABCDEFGH"}, follow_redirects=False)
        assert antwort.status_code == 403, pfad
    assert client.get("/shop", follow_redirects=False).status_code == 403


def test_die_liste_zeigt_ob_die_stornomail_hinaus_ist(client):
    """Punkt 1: Bei einer stornierten Bestellung sieht der Betreiber, ob die Mail an den
    Kaeufer hinaus ist - bei einer bezahlten sagt sie die Erstattung zu. Hat der Takt nach
    der Grenze aufgegeben, steht das da (g2-F4); und ein Storno, das der Nachtrag nur als
    erledigt gestempelt hat (storno_mail_am = storniert_am), heisst nicht "ja" (g2-F5)."""
    from datetime import datetime, timezone

    from sqlalchemy import text

    from app.db.session import SessionLocal
    from app.models.shop_bestellung import ShopBestellung
    from app.services.shop_takt_service import GRENZE_VERSUCHE

    def zeile():
        seite = client.get("/bestellungen?alle=1").text
        treffer = [z.strip() for z in seite.split(chr(10)) if "Stornomail" in z]
        assert len(treffer) <= 1, treffer
        return treffer[0] if treffer else ""

    _beleg()
    _anmelden(client, "admin", "verwalter")
    assert zeile() == "", "nicht storniert"
    with SessionLocal() as db:
        db.get(ShopBestellung, "FM-ABCDEFGH").storniert_am = datetime.now(timezone.utc)
        db.commit()
    assert zeile() == ", Stornomail: nein"
    with SessionLocal() as db:
        db.get(ShopBestellung, "FM-ABCDEFGH").storno_fehlversuche = GRENZE_VERSUCHE
        db.commit()
    assert zeile() == ", Stornomail: nein, aufgegeben"
    with SessionLocal() as db:
        db.get(ShopBestellung, "FM-ABCDEFGH").storno_mail_am = datetime.now(timezone.utc)
        db.commit()
    assert zeile() == ", Stornomail: ja"
    with SessionLocal() as db:
        # Genau der Satz des Nachtrags (init_db._ensure_shop_schema).
        db.execute(text("UPDATE shop_bestellungen SET storno_mail_am = storniert_am "
                        "WHERE storniert_am IS NOT NULL"))
        db.commit()
    assert zeile() == ", Stornomail: keine (vor ihrer Einfuehrung storniert)"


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


def test_stornomail_erneut_versuchen_nur_wenn_aufgegeben(client):
    """r2-2: Der Knopf steht nur bei einer stornierten Bestellung mit AUFGEGEBENER
    Stornomail, und die Route nimmt nur die an: Eine nicht stornierte und eine, deren Mail
    noch versucht wird, lehnt sie ab - ohne Aenderung und ohne Audit. Angenommen setzt sie
    die Zaehlung zurueck und steht im Audit wie das Storno."""
    from datetime import datetime, timezone

    from app.db.session import SessionLocal
    from app.models.audit_log import AuditLog
    from app.models.shop_bestellung import ShopBestellung
    from app.services.shop_takt_service import GRENZE_VERSUCHE

    knopf = 'action="/bestellungen/stornomail"'
    vorher = datetime(2026, 12, 1, 9, 0, tzinfo=timezone.utc)

    def setze(**werte):
        with SessionLocal() as db:
            beleg = db.get(ShopBestellung, "FM-ABCDEFGH")
            for name, wert in werte.items():
                setattr(beleg, name, wert)
            db.commit()

    def klick():
        antwort = client.post("/bestellungen/stornomail", data={"nummer": "fm-abcdefgh"},
                              follow_redirects=False)
        assert antwort.status_code == 303 and antwort.headers["location"] == "/bestellungen"
        with SessionLocal() as db:
            beleg = db.get(ShopBestellung, "FM-ABCDEFGH")
            audit = [(z.action, z.details) for z in db.query(AuditLog).all()
                     if "stornomail" in str(z.details)]
            return (beleg.storno_fehlversuche, beleg.storno_fehlversuch_am is not None), audit

    _beleg()
    _anmelden(client, "super_admin", "chef")

    # Nicht storniert: kein Knopf, und die Route lehnt ab.
    assert knopf not in client.get("/bestellungen?alle=1").text
    assert klick() == ((0, False), [])
    assert "nicht aufgegeben" in client.get("/bestellungen?alle=1").text

    # Storniert, die Mail wird noch versucht (zweimal gescheitert): ebenso.
    setze(storniert_am=vorher, storno_fehlversuche=GRENZE_VERSUCHE - 1,
          storno_fehlversuch_am=vorher)
    assert knopf not in client.get("/bestellungen?alle=1").text
    assert klick() == ((GRENZE_VERSUCHE - 1, True), [])

    # Aufgegeben: Knopf da, Zaehlung zurueck, im Audit.
    setze(storno_fehlversuche=GRENZE_VERSUCHE)
    assert knopf in client.get("/bestellungen?alle=1").text
    assert klick() == ((0, False), [("shop.storno", "stornomail erneut: FM-ABCDEFGH")])
    assert knopf not in client.get("/bestellungen?alle=1").text


def test_nur_offene_zeigt_ein_storno_mit_aufgegebener_stornomail(client):
    """m2-F2: Die Meldung "Stornomail nicht zugestellt" schickt den Betreiber unter
    Bestellungen zu Grund und Knopf - die Ansicht "nur offene" zeigt darum auch ein Storno,
    dessen Stornomail aufgegeben ist. Eines mit noch laufender oder gesendeter Mail zeigt
    sie nicht, ebenso wenig ein freigeschaltetes. Die Zahl im Menue (zaehle_offene) nimmt
    das aufgegebene Storno NICHT mit: Es ist keine offene Bestellung."""
    from datetime import datetime, timezone

    from app.db.session import SessionLocal
    from app.models.shop_bestellung import ShopBestellung
    from app.services import shop_service
    from app.services.shop_takt_service import GRENZE_VERSUCHE

    vorher = datetime(2026, 12, 1, 9, 0, tzinfo=timezone.utc)
    # Aufgegeben und laufend unterscheiden sich NUR in der Zahl der Fehlversuche.
    zustaende = {
        "FM-ABCDEFGH": {},
        "FM-BCDEFGHJ": {"storniert_am": vorher, "storno_fehlversuche": GRENZE_VERSUCHE,
                        "storno_fehlversuch_am": vorher},
        "FM-CDEFGHJK": {"storniert_am": vorher, "storno_fehlversuche": GRENZE_VERSUCHE - 1,
                        "storno_fehlversuch_am": vorher},
        "FM-DEFGHJKL": {"storniert_am": vorher, "storno_mail_am": vorher},
        "FM-EFGHJKLM": {"bezahlt_am": vorher, "freigeschaltet_am": vorher},
    }
    for nummer, werte in zustaende.items():
        _beleg(nummer)
        with SessionLocal() as db:
            beleg = db.get(ShopBestellung, nummer)
            for name, wert in werte.items():
                setattr(beleg, name, wert)
            db.commit()
    _anmelden(client, "super_admin", "chef")

    seite = client.get("/bestellungen").text
    assert [n for n in zustaende if "<code>" + n + "</code>" in seite] == [
        "FM-ABCDEFGH", "FM-BCDEFGHJ"], "offen und aufgegeben - sonst keine"
    assert seite.count('action="/bestellungen/stornomail"') == 1
    assert ", Stornomail: nein, aufgegeben" in seite
    alle = client.get("/bestellungen?alle=1").text
    assert all("<code>" + n + "</code>" in alle for n in zustaende)
    with SessionLocal() as db:
        assert shop_service.zaehle_offene(db) == 1, "ein aufgegebenes Storno ist nicht offen"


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


def _haengt_beim_ersten_aufruf(monkeypatch, modul, name, ergebnis):
    """``modul.name`` wartet beim ERSTEN Aufruf, bis ``frei`` gesetzt ist (hoechstens 1,5 s)
    - wie eine Seiten-DB, die gerade nicht antwortet. ``zurueck`` sagt, ob dieser Aufruf
    schon wieder zurueck ist; ``gehalten``, ob die Route ihn ueberhaupt erreicht hat."""
    import threading

    gehalten, frei, zurueck = threading.Event(), threading.Event(), threading.Event()

    def langsam(*_a, **_k):
        if not gehalten.is_set():
            gehalten.set()
            frei.wait(1.5)
            zurueck.set()
        return ergebnis()

    monkeypatch.setattr(modul, name, langsam)
    return gehalten, frei, zurueck


def _waehrend_es_haengt(client, pfad, daten, dateien, gehalten, frei, zurueck):
    """Die Anfrage abschicken und, solange sie haengt, ein GET /login. Gibt (Status des
    GET, hing es da noch?, Status der Anfrage)."""
    import asyncio

    import httpx

    import app.main as main_module

    async def beides():
        weg = httpx.ASGITransport(app=main_module.app)
        async with httpx.AsyncClient(transport=weg, base_url="http://testserver",
                                     cookies=client.cookies) as gast:
            anfrage = asyncio.create_task(gast.post(pfad, data=daten, files=dateien))
            for _ in range(100):                  # bis die Anfrage am Haken haengt
                if gehalten.is_set():
                    break
                await asyncio.sleep(0.01)
            leicht = await gast.get("/login")
            haengt_noch = gehalten.is_set() and not zurueck.is_set()
            frei.set()
            return leicht.status_code, haengt_noch, (await anfrage).status_code

    return asyncio.run(beides())


@pytest.mark.parametrize("pfad,daten,dateien", [
    ("/shop/einstellungen", {"bearbeitungszeit": "zwei Tage", "monatskosten": "30",
                             "max_offene": "3", "kaffee_min": "1", "kaffee_max": "100"}, None),
    ("/shop/qr", {}, {"qr": ("qr.png", PNG, "image/png")}),
    ("/shop/artikel", {"neu": "1", "artikel": "gold_99", "art": "goldmark", "name": "G",
                       "inhalt": "x", "preis": "5", "goldmark": "25", "aktiv": "1",
                       "reihenfolge": "90"}, None),
    ("/shop/meldeweg", {"smtp_host": "smtp.anders.invalid", "smtp_port": "465",
                        "smtp_verfahren": "ssl"}, None),
    ("/shop/meldeweg/geheimnis", {"name": "smtp_kennwort", "wert": "neues-kennwort-1234"},
     None),
])
def test_eine_haengende_seiten_db_haelt_die_anderen_seiten_nicht_an(
        client, seite, monkeypatch, pfad, daten, dateien):
    """Punkte 4, 6 (01.12.2026): Jede dieser async-Routen schreibt in die Seiten-DB. Im
    Fadenvorrat haengt nur sie, solange die DB nicht antwortet; in der Ereignisschleife
    stuenden mit ihr alle Seiten des Managers - er laeuft als EIN uvicorn ohne workers."""
    from app.services import spielerseite_db_service as sdb

    client.get("/shop")              # Zeile 'shop' und Sortiment stehen vor dem Haken
    gehalten, frei, zurueck = _haengt_beim_ersten_aufruf(monkeypatch, sdb, "_engine_holen",
                                                         lambda: (seite, None))

    leicht, haengt_noch, antwort = _waehrend_es_haengt(client, pfad, daten, dateien,
                                                       gehalten, frei, zurueck)

    assert gehalten.is_set(), "die Route hat die Seiten-DB gar nicht gefragt"
    assert leicht < 500
    assert haengt_noch, "das GET kam erst, als die Seiten-DB wieder antwortete"
    assert antwort == 303


def test_eine_haengende_config_yml_haelt_die_anderen_seiten_nicht_an(
        client, seite, monkeypatch, tmp_path):
    """Punkt 5: Ein Weltrecht liest beim Speichern die config.yml des Shop-Servers
    (womoeglich auf einer Freigabe) - auch das im Fadenvorrat."""
    from app.services import freimarken_service

    client.get("/shop")
    _shop_server(tmp_path, WELTEN)
    gehalten, frei, zurueck = _haengt_beim_ersten_aufruf(
        monkeypatch, freimarken_service, "lies_datei", lambda: WELTEN)

    leicht, haengt_noch, antwort = _waehrend_es_haengt(
        client, "/shop/artikel", {
            "artikel": "foerderer_30", "art": "mitgliedschaft", "name": "F", "inhalt": "x",
            "preis": "10,00", "tage": "30", "stufe": "foerderer",
            "rechte": "freimarken.extra.parzellen.3 freimarken.welt.vogtei", "aktiv": "1",
            "reihenfolge": "10"}, None, gehalten, frei, zurueck)

    assert gehalten.is_set(), "das Weltrecht wurde gar nicht gegen die config.yml gehalten"
    assert leicht < 500
    assert haengt_noch, "das GET kam erst, als die config.yml gelesen war"
    assert antwort == 303
    assert _rechte(seite) == "freimarken.extra.parzellen.3 freimarken.welt.vogtei"


def test_ein_neues_smtp_kennwort_meldet_eine_gescheiterte_ruecknahme(client, seite,
                                                                     monkeypatch):
    """Punkt 7: Laesst sich postfach_bereit nach einem neuen Kennwort nicht zuruecknehmen,
    hielte die Seite den Shop mit einem ungeprueften Kennwort offen. Das sagt die Meldung
    - wie bei /shop/meldeweg. Gelingt es, steht nur 'Gespeichert'."""
    from app.services import spielerseite_db_service as sdb

    client.get("/shop")
    client.post("/shop/meldeweg/geheimnis",
                data={"name": "smtp_kennwort", "wert": "erstes-kennwort-1234"},
                follow_redirects=False)
    gut = client.get("/shop").text
    assert "Gespeichert:" in gut and "liess sich nicht zuruecknehmen" not in gut

    def weg():
        raise sdb.SpielerseiteDbFehler("Probe: die Seiten-DB ist weg.")

    monkeypatch.setattr(sdb, "_engine_holen", weg)
    client.post("/shop/meldeweg/geheimnis",
                data={"name": "smtp_kennwort", "wert": "zweites-kennwort-1234"},
                follow_redirects=False)
    seite_text = client.get("/shop").text
    assert ("Postfach bereit liess sich nicht zuruecknehmen: Probe: die Seiten-DB ist weg."
            in seite_text)


# ------------------------------------------------- Fassung: gilt sie auf der Seite?

def _rechtsordner(monkeypatch, tmp_path, *namen):
    from app.services import shop_service

    recht = tmp_path / "recht"
    for name in namen:
        (recht / name).mkdir(parents=True)
        for datei in shop_service.RECHT_DATEIEN:
            (recht / name / datei).write_text("## " + datei + chr(10), encoding="utf-8",
                                              newline=chr(10))
    monkeypatch.setattr(shop_service, "RECHT_ORDNER", recht)
    return recht


def test_angeboten_wird_nur_eine_fassung_die_auf_der_seite_gilt(client, seite, monkeypatch,
                                                                tmp_path):
    """Punkt 17: Ein kopierter, nicht eingetragener Ordner und eine Fassung, deren Datei
    nach der Freigabe geaendert wurde, gelten auf der Seite nicht - der Manager bietet sie
    nicht an, nimmt sie nicht an und sagt neben der Auswahl, ob die eingetragene gilt."""
    from app.services import shop_service

    recht = _rechtsordner(monkeypatch, tmp_path, "2026-12-01", "2026-12-02", "2026-12-03",
                          "-2026-12-04")
    # -2026-12-04 steht mit stimmenden Hashes in der Tafel - die Seite nimmt den Namen
    # trotzdem nicht (erstes Zeichen keine Ziffer, kein Buchstabe), also auch der Manager.
    sa.gib_frei(monkeypatch, recht, "2026-12-01", "2026-12-03", "-2026-12-04")
    (recht / "2026-12-03" / "agb.txt").write_text("geaendert" + chr(10), encoding="utf-8",
                                                  newline=chr(10))

    assert shop_service.fassungen() == ["2026-12-01"]
    for name in ("2026-12-02", "2026-12-03", "-2026-12-04"):
        with pytest.raises(shop_service.ShopFehler, match="gilt auf der Spielerseite nicht"):
            shop_service.pruefe_shop_einstellungen({
                "fassung": name, "kaffee_min": "1", "kaffee_max": "100", "max_offene": "3"})

    client.get("/shop")
    with seite.begin() as verbindung:
        verbindung.exec_driver_sql("UPDATE shop_einstellungen SET fassung = '2026-12-01'")
    text = client.get("/shop").text
    assert "Gilt auf der Seite: <strong>ja</strong>" in text
    assert 'value="2026-12-02"' not in text and 'value="2026-12-03"' not in text

    with seite.begin() as verbindung:
        verbindung.exec_driver_sql("UPDATE shop_einstellungen SET fassung = '2026-12-03'")
    text = client.get("/shop").text
    assert "Gilt auf der Seite: <strong>nein</strong> - eingetragen ist 2026-12-03" in text


# ------------------------------------------------------------------ Menue

def test_das_menue_zeigt_die_zahl_aus_dem_zwischenwert(client, monkeypatch):
    from app.services import shop_takt_service

    """Seit dem 10.12. steht die Zahl am Menueeintrag Freimarken (Bestellungen ist ein
    Reiter im Freimarken-Bereich) und dort im Reiter."""
    _anmelden(client, "admin", "verwalter")
    monkeypatch.setattr(shop_takt_service, "offene_bestellungen", lambda: 4)
    assert ">Freimarken (4)</a>" in client.get("/dashboard").text
    assert ">Bestellungen (4)</a>" in client.get("/bestellungen").text

    monkeypatch.setattr(shop_takt_service, "offene_bestellungen", lambda: None)
    seite = client.get("/dashboard").text
    assert ">Freimarken</a>" in seite and "Freimarken (" not in seite
    seite = client.get("/bestellungen").text
    assert "Bestellungen (" not in seite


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
    assert "Freimarken (4)" not in seite, "die Zahl gilt Admins, nicht Moderatoren"
    start = client.get("/freimarken").text
    assert 'href="/bestellungen"' not in start and "(4)" not in start


def test_bestellungen_und_wiki_sind_reiter_unter_freimarken(client):
    """Wunsch vom 10.12.2026: Bestellungen und Team-Wiki gehoeren zu Freimarken - keine
    eigenen Menuepunkte mehr, sondern Reiter im Freimarken-Bereich; auf ihren Seiten
    leuchten der Reiter und der Menueeintrag Freimarken."""
    _anmelden(client, "super_admin", "chef")
    menue = client.get("/dashboard").text
    assert 'href="/bestellungen"' not in menue and 'href="/wiki"' not in menue
    assert '<a href="/freimarken" class="">Freimarken</a>' in menue
    for pfad, reiter in (("/freimarken", "/freimarken"), ("/shop", "/shop"),
                         ("/bestellungen", "/bestellungen"), ("/wiki", "/wiki")):
        seite = client.get(pfad).text
        assert '<a href="/freimarken" class="active">Freimarken</a>' in seite, pfad
        for ziel in ("/freimarken", "/shop", "/bestellungen", "/wiki"):
            assert f'href="{ziel}"' in seite, (pfad, ziel)
        aktiv = seite.split('aria-current="page"')[0].rsplit("href=", 1)[1]
        assert aktiv.startswith(f'"{reiter}"'), (pfad, aktiv)

    client.post("/logout")
    _anmelden(client, "admin", "verwalter")
    seite = client.get("/bestellungen").text
    assert 'href="/wiki"' in seite and 'href="/shop"' not in seite

    client.post("/logout")
    _anmelden(client, "moderator", "mod")
    seite = client.get("/wiki").text
    assert '<a href="/freimarken" class="active">Freimarken</a>' in seite
    assert 'href="/freimarken"' in seite and 'href="/bestellungen"' not in seite

    client.post("/logout")
    _anmelden(client, "view_only", "gast")
    menue = client.get("/dashboard").text
    # Nur der Menueeintrag (mit class) - das Dashboard nennt den Bereich auch im Text.
    assert '<a href="/freimarken" class=' not in menue and 'href="/wiki"' not in menue


def test_die_bestellseite_zeigt_widerrufe_und_kuendigungen(client):
    from datetime import datetime, timezone

    from app.db.session import SessionLocal
    from app.models.shop_erklaerung import ShopErklaerung

    _anmelden(client, "super_admin", "chef")
    assert "Widerrufe und Kuendigungen" not in client.get("/bestellungen").text
    with SessionLocal() as db:
        db.add(ShopErklaerung(nummer="FM-ABCDEFGH", art="widerruf", name="Anna Probe",
                              eingegangen_am=datetime(2026, 12, 4, 9, 0, tzinfo=timezone.utc)))
        db.commit()
    seite = client.get("/bestellungen").text
    assert "Widerrufe und Kuendigungen" in seite and "Anna Probe" in seite


def test_das_impressum_kommt_in_die_tabelle_der_seite(client, monkeypatch):
    engine = sa.baue_seite(monkeypatch)
    _anmelden(client, "super_admin", "chef")
    for text in ("## Alt", "## Angaben\r\n\r\nProbe  \r\nWeg Eins\r\n"):
        client.post("/shop/impressum", data={"impressum": text}, follow_redirects=False)
    assert [z["inhalt"] for z in sa.zeilen(engine, "SELECT inhalt FROM impressum")] == [
        "## Angaben\n\nProbe\nWeg Eins"]
    assert "Weg Eins</textarea>" in client.get("/shop").text


def test_ein_hinweis_steht_nicht_als_fehler_und_eine_aufgegebene_mitgliedsmail_steht_da(
        client):
    """[P23] 'Vorgezogen auf ...' ist kein Fehler: eigenes Feld, ohne Warnfarbe, und ein
    Haltegrund in letzter_fehler bleibt daneben stehen. Eine aufgegebene Erinnerungs- oder
    Ablaufmail steht eigens da (vorher nur im Fehlertext)."""
    from app.db.session import SessionLocal
    from app.models.shop_bestellung import ShopBestellung
    from app.services.shop_takt_service import GRENZE_VERSUCHE

    _beleg("FM-ABCDEFGH")
    with SessionLocal() as db:
        beleg = db.get(ShopBestellung, "FM-ABCDEFGH")
        beleg.art = "mitgliedschaft"
        beleg.hinweis = "Vorgezogen auf 09.01.2027 10:00 UTC: weil P23."
        beleg.letzter_fehler = "Angehalten: Haltegrund P23."
        beleg.mitgliedsmail_fehlversuche = GRENZE_VERSUCHE
        db.commit()
    _anmelden(client, "super_admin", "chef")

    seite = client.get("/bestellungen?alle=1").text

    assert '<span class="muted">Vorgezogen auf 09.01.2027 10:00 UTC: weil P23.</span>' in seite
    assert '<span class="transfer-warnung">Angehalten: Haltegrund P23.</span>' in seite
    assert "Erinnerungs-/Ablaufmail: aufgegeben" in seite
