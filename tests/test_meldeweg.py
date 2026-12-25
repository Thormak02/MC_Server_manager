"""Der Meldeweg: Postfach und ntfy, Geheimnisse per DPAPI, Testknoepfe.

Was nach aussen spricht, sind genau zwei Stellen (``_smtp_senden``, ``_ntfy_senden``);
das Netz in tests/conftest.py ersetzt sie. Die Proben mit ``echter_meldeweg`` pruefen
diese Stellen selbst und ersetzen dafuer smtplib bzw. urllib.
"""
from __future__ import annotations

import json

import pytest

import shop_attrappe as sa


def _db():
    from app.db.session import SessionLocal

    return SessionLocal()


def _postfach(db, **mehr):
    from app.services import meldung_service

    werte = {"smtp_host": "smtp.beispiel.invalid", "smtp_port": "465",
             "smtp_verfahren": "ssl", "smtp_benutzer": "shop",
             "smtp_absender": sa.mailadresse("shop"), "an": sa.mailadresse("betreiber"),
             "ntfy_server": "https://ntfy.beispiel.invalid"}
    werte.update(mehr)
    return meldung_service.speichere(db, werte)


# ------------------------------------------------------------------ Geheimnisse

def test_geheimnisse_liegen_verschluesselt_und_werden_nur_maskiert_gezeigt(client):
    from app.models.app_setting import AppSetting
    from app.services import meldung_service

    with _db() as db:
        meldung_service.setze_geheimnis(db, "smtp_kennwort", "sehr-geheimes-kennwort-42")
        meldung_service.setze_geheimnis(db, "ntfy_kanal", "geheimer_kanal_4711")
        roh = {z.key: z.value for z in db.query(AppSetting).all()}
        sicht = meldung_service.einstellungen(db)

    abgelegt = " ".join(roh.values())
    assert "sehr-geheimes-kennwort-42" not in abgelegt
    assert "geheimer_kanal_4711" not in abgelegt
    assert roh["meldeweg.smtp_kennwort"].startswith("dpapi:v1:")
    assert "sehr-geheimes-kennwort-42" not in json.dumps(sicht, default=str)
    assert sicht["smtp_kennwort_hinterlegt"] is True
    # Die Maske verraet hoechstens zwei Zeichen - ein Kennwort und ein Kanal sind keine
    # API-Schluessel, deren Anfang ohnehin bekannt ist.
    maske = sicht["smtp_kennwort_maske"]
    assert maske.endswith("42") and sum(z != "*" for z in maske) <= 2, maske
    kanal = sicht["ntfy_kanal_maske"]
    assert sum(z != "*" for z in kanal) <= 2 and "geheim" not in kanal, kanal


def test_ein_kanal_mit_fremden_zeichen_wird_abgewiesen(client):
    from app.services import meldung_service

    with _db() as db, pytest.raises(meldung_service.MeldewegFehler):
        meldung_service.setze_geheimnis(db, "ntfy_kanal", "kanal/../boese")


@pytest.mark.parametrize("feld,wert", [
    ("smtp_absender", "keine-adresse"),
    ("an", "zwei" + chr(64) + "a" + chr(64) + "b.de"),
    ("smtp_host", "rechner mit leerzeichen"),
    ("ntfy_server", "http://ntfy.beispiel.invalid"),
    ("smtp_verfahren", "klartext"),
])
def test_ungueltige_felder_werden_abgewiesen(client, feld, wert):
    from app.services import meldung_service

    with _db() as db, pytest.raises(meldung_service.MeldewegFehler):
        _postfach(db, **{feld: wert})


# ------------------------------------------------------------------ Mail

def test_ein_umbruch_im_betreff_wird_keine_zweite_kopfzeile(client, _nie_wirklich_melden):
    from app.services import meldung_service

    with _db() as db:
        _postfach(db)
        ok, _ = meldung_service.sende_mail(db, sa.mailadresse("kaeufer"),
                                           "Betreff" + chr(13) + chr(10) + "Bcc: x", "Text")
    assert ok
    nachricht = _nie_wirklich_melden["mail"][0]
    assert nachricht["Bcc"] is None
    # Ohne Angabe heisst der Absender wie der Manager; die Adresse ist immer die des Postfachs.
    assert nachricht["From"] == "MC Server Manager <" + sa.mailadresse("shop") + ">"
    assert chr(10) not in str(nachricht["Subject"])


def test_eine_ungueltige_empfaengeradresse_geht_nicht_hinaus(client, _nie_wirklich_melden):
    from app.services import meldung_service

    with _db() as db:
        _postfach(db)
        ok, satz = meldung_service.sende_mail(db, "a" + chr(64) + "b" + chr(10) + "c", "B", "T")
    assert ok is False
    assert _nie_wirklich_melden["mail"] == []


def test_der_fehlersatz_nennt_weder_kennwort_noch_adresse():
    import smtplib

    from app.services import meldung_service

    fehler = smtplib.SMTPAuthenticationError(
        535, ("auth failed for " + sa.mailadresse("shop") + " pw sehr-geheim").encode())
    satz = meldung_service._satz_zum_smtp_fehler(fehler)
    assert "sehr-geheim" not in satz and chr(64) not in satz
    assert "SMTPAuthenticationError" in satz, "die Art gehoert in den Satz"


@pytest.mark.echter_meldeweg
@pytest.mark.parametrize("verfahren", ["ssl", "starttls"])
def test_die_echte_stelle_verschluesselt_immer(monkeypatch, verfahren):
    """Beide Verfahren laufen verschluesselt - ein Klartextweg waere das Kennwort im Netz."""
    import smtplib
    from email.message import EmailMessage

    from app.services import meldung_service

    protokoll: list = []

    class Verbindung:
        def __init__(self, host, port, **kw):
            protokoll.append(("auf", type(self).__name__, host, port, "context" in kw))

        def __enter__(self):
            return self

        def __exit__(self, *_):
            return False

        def ehlo(self):
            protokoll.append(("ehlo",))

        def starttls(self, context=None):
            protokoll.append(("starttls", context is not None))

        def login(self, benutzer, kennwort):
            protokoll.append(("login", benutzer))

        def send_message(self, nachricht):
            protokoll.append(("senden",))

    class SSL(Verbindung):
        pass

    class Klar(Verbindung):
        pass

    monkeypatch.setattr(smtplib, "SMTP_SSL", SSL)
    monkeypatch.setattr(smtplib, "SMTP", Klar)
    monkeypatch.setattr(meldung_service, "_tls_kontext", lambda: object())

    meldung_service._smtp_senden("smtp.beispiel.invalid", 465, verfahren, "shop", "pw",
                                 EmailMessage())

    if verfahren == "ssl":
        assert protokoll[0] == ("auf", "SSL", "smtp.beispiel.invalid", 465, True)
    else:
        assert protokoll[0][1] == "Klar"
        assert ("starttls", True) in protokoll
        assert protokoll.index(("starttls", True)) < protokoll.index(("login", "shop")), \
            "erst verschluesseln, dann anmelden"
    assert protokoll[-1] == ("senden",)


# ------------------------------------------------------------------ ntfy

@pytest.mark.echter_meldeweg
def test_ntfy_bekommt_json_und_das_token_als_kopfzeile(monkeypatch):
    import urllib.request

    from app.services import meldung_service

    angekommen: list = []

    class Antwort:
        def __enter__(self):
            return self

        def __exit__(self, *_):
            return False

        def read(self, _n):
            return b"{}"

    def urlopen(anfrage, timeout=None, context=None):
        angekommen.append((anfrage, timeout))
        return Antwort()

    monkeypatch.setattr(urllib.request, "urlopen", urlopen)
    monkeypatch.setattr(meldung_service, "_tls_kontext", lambda: None)
    rumpf = json.dumps({"topic": "k", "title": "Größe", "message": "ä"},
                       ensure_ascii=False).encode("utf-8")

    meldung_service._ntfy_senden("https://ntfy.beispiel.invalid", rumpf, "tk_probe")

    anfrage, frist = angekommen[0]
    assert anfrage.full_url == "https://ntfy.beispiel.invalid/"
    assert anfrage.get_method() == "POST"
    assert anfrage.get_header("Authorization") == "Bearer tk_probe"
    assert json.loads(anfrage.data.decode("utf-8"))["title"] == "Größe", \
        "der Umlaut steht im JSON, nicht in einer latin-1-Kopfzeile"
    assert anfrage.get_header("Title") is None
    assert frist == meldung_service.FRIST


def test_melde_gilt_wenn_ein_weg_ankommt(client, monkeypatch, _nie_wirklich_melden):
    """Ein halber Erfolg ist Erfolg - sonst kaeme die Mail in jedem Takt wieder."""
    from app.services import meldung_service

    def ntfy_kaputt(server, rumpf, token):
        raise OSError("weg")

    monkeypatch.setattr(meldung_service, "_ntfy_senden", ntfy_kaputt)
    with _db() as db:
        _postfach(db)
        meldung_service.setze_geheimnis(db, "smtp_kennwort", "pw-probe-12345")
        meldung_service.setze_geheimnis(db, "ntfy_kanal", "kanal_probe_1")
        ok, satz = meldung_service.melde("Titel", "Text", db=db)

    assert ok is True
    assert "ntfy" in satz and "nicht erreichbar" in satz
    assert len(_nie_wirklich_melden["mail"]) == 1


def test_ohne_meldeweg_ist_melde_kein_erfolg(client):
    from app.services import meldung_service

    with _db() as db:
        ok, satz = meldung_service.melde("Titel", "Text", db=db)
    assert ok is False and "Kein Meldeweg" in satz


# ------------------------------------------------------------------ Testknoepfe

def test_die_testmail_setzt_postfach_bereit(client, monkeypatch, _nie_wirklich_melden):
    from app.services import meldung_service

    engine = sa.baue_seite(monkeypatch)
    with _db() as db:
        _postfach(db)
        meldung_service.setze_geheimnis(db, "smtp_kennwort", "pw-probe-12345")
        ok, satz = meldung_service.pruefe_mail(db)
        sicht = meldung_service.einstellungen(db)

    assert ok, satz
    assert str(_nie_wirklich_melden["mail"][0]["To"]) == sa.mailadresse("betreiber")
    assert sa.zeilen(engine, "SELECT postfach_bereit FROM shop_einstellungen") == [
        {"postfach_bereit": 1}]
    assert sicht["test_mail"]["ok"] is True


def test_eine_gescheiterte_testmail_setzt_nichts(client, monkeypatch):
    import smtplib

    from app.services import meldung_service

    def kaputt(*_a):
        raise smtplib.SMTPAuthenticationError(535, b"nein")

    monkeypatch.setattr(meldung_service, "_smtp_senden", kaputt)
    engine = sa.baue_seite(monkeypatch)
    with _db() as db:
        _postfach(db)
        ok, _ = meldung_service.pruefe_mail(db)

    assert ok is False
    assert sa.zeilen(engine, "SELECT postfach_bereit FROM shop_einstellungen") == []


def test_ein_geaendertes_postfach_ist_nicht_mehr_bereit(client, monkeypatch):
    """Die Gegenrichtung: Der Test galt dem ALTEN Postfach."""
    from app.services import meldung_service, shop_service

    engine = sa.baue_seite(monkeypatch)

    from app.core.security import hash_password
    from app.models.user import User

    with _db() as db:
        db.add(User(username="chef", password_hash=hash_password("Egal12345!"),
                    role="super_admin", is_active=True))
        db.commit()
    # Vor dem Postfach: Danach verlangt die Anmeldung einen Code (test_anmeldung.py).
    client.post("/login", data={"username": "chef", "password": "Egal12345!"})
    with _db() as db:
        _postfach(db)
        meldung_service.setze_geheimnis(db, "smtp_kennwort", "pw-probe-12345")
        assert meldung_service.pruefe_mail(db)[0]
    antwort = client.post("/settings/postfach", data={
        "smtp_host": "anderer.beispiel.invalid", "smtp_port": "465", "smtp_verfahren": "ssl",
        "smtp_benutzer": "shop", "smtp_absender": sa.mailadresse("shop"),
        "an": sa.mailadresse("betreiber"), "ntfy_server": "https://ntfy.beispiel.invalid"},
        follow_redirects=False)

    assert antwort.status_code == 303
    assert sa.zeilen(engine, "SELECT postfach_bereit FROM shop_einstellungen") == [
        {"postfach_bereit": 0}]
    with _db() as db:
        assert meldung_service.einstellungen(db)["test_mail"] is None
    assert shop_service.lies_shop_einstellungen()["postfach_bereit"] == 0


def test_der_testknopf_wartet_nicht_auf_das_postfach(client, _nie_wirklich_melden):
    """Die Route stoesst nur an - der Faden sendet. Hier faengt das Netz den Faden."""
    from app.core.security import hash_password
    from app.models.user import User

    with _db() as db:
        db.add(User(username="chef", password_hash=hash_password("Egal12345!"),
                    role="super_admin", is_active=True))
        db.commit()
    client.post("/login", data={"username": "chef", "password": "Egal12345!"})

    antwort = client.post("/shop/meldeweg/test", data={"art": "mail"}, follow_redirects=False)

    assert antwort.status_code == 303
    assert _nie_wirklich_melden["faden"] == ["mail"]
    assert _nie_wirklich_melden["mail"] == []
