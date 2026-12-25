"""Das Konto: Registrieren, Anmelden, Code aus der Mail, Geräte, Passwort, Löschen.

Die Mail selbst schickt der Manager; hier steht der Auftrag in ``mail_auftraege``, und die Probe
liest den Code daraus wie der Mensch aus seinem Postfach. Das eigene Schema ist echtes SQL
(``probenbank.EigenesSchema``), der Argon2-Hash ist echt, nur billig (``_billig``).
"""
from __future__ import annotations

import re
import threading
from datetime import timedelta

import pytest
from argon2 import PasswordHasher

from spielerseite import kennwort as KW
from spielerseite import konten as K
from spielerseite import vorgaenge as VG
from spielerseite.seiten import anmeldung as A
from spielerseite.seiten import konto as KS
from spielerseite.sitzung import COOKIE, token_hash
from spielerseite.tests.hilfen import (ADRESSE, SPIELER_A, baue, hinweise, lege_konto, melde_an,
                                       naiv, sende, verknuepfe)
from spielerseite.tests.shophilfen import EINSTELLUNGEN
from spielerseite.ziel import mit_weiter, sicher

MAIL = "anna" + chr(64) + "probe.example"
ANDERE = "berta" + chr(64) + "probe.example"
KENNWORT = "Ziegel und Moertel 7"
NEUES = "Fachwerk am Hafen 12"
FIREFOX = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"


@pytest.fixture(autouse=True)
def _billig(monkeypatch):
    monkeypatch.setattr(KW, "_HASHER", PasswordHasher(time_cost=1, memory_cost=64, parallelism=1))
    KW._ersatz.cache_clear()
    yield
    KW._ersatz.cache_clear()


def _aufbau(**anders):
    werte = dict(bremse_je_adresse=20)
    werte.update(anders)
    a = baue(**werte)
    a.quelle.eigen.lege("shop_einstellungen", EINSTELLUNGEN)
    a.client.headers["user-agent"] = FIREFOX
    return a


def _mails(a, art=None):
    """Was der Manager senden würde - ohne die Aufträge, die schon abgelaufen entstehen."""
    alle = sorted((z for z in a.quelle.eigen.zeilen("mail_auftraege")
                   if z["gueltig_bis"] >= z["angelegt_am"]), key=lambda z: z["angelegt_am"])
    return [z for z in alle if art is None or z["art"] == art]


def _code(a) -> str:
    return next(z["code"] for z in reversed(_mails(a)) if z["code"])


def _registriere(a, client=None, mail=MAIL, kennwort=KENNWORT, weiter=""):
    client = client or a.client
    antwort = sende(client, "/registrieren", {"mail": mail, "kennwort": kennwort,
                                              "weiter": weiter})
    assert (antwort.status_code, antwort.headers.get("location")) == (303, "/anmelden/code"), \
        hinweise(antwort.text)
    a.uhr.vor(seconds=1)
    return antwort


def _konto_steht(a, client=None, **anders):
    _registriere(a, client, **anders)
    antwort = sende(client or a.client, "/anmelden/code", {"code": _code(a)})
    assert antwort.status_code == 303, hinweise(antwort.text)
    return antwort


def _melde_mit(a, client, mail=MAIL, kennwort=KENNWORT, weiter=""):
    return sende(client, "/anmelden", {"mail": mail, "kennwort": kennwort, "weiter": weiter})


# --- Registrieren -----------------------------------------------------------------------------

def test_registrieren_der_ganze_weg():
    a = _aufbau()
    _registriere(a, mail="  Anna" + chr(64) + "Probe.example ", weiter="/shop")
    assert "Überprüfe auch deinen Spam-Ordner" in a.client.get("/anmelden/code").text
    # Vor dem Code gibt es kein Konto - nur den Vorgang und den Auftrag für die Mail.
    assert a.quelle.eigen.zeilen("webkonten") == []
    [vorgang] = a.quelle.eigen.zeilen("konto_vorgaenge")
    [mail] = _mails(a)
    assert (mail["art"], mail["mail"]) == ("registrieren", MAIL)
    assert re.fullmatch(r"[0-9]{6}", mail["code"])
    assert mail["gueltig_bis"] - mail["angelegt_am"] == timedelta(minutes=15)
    # In der Tabelle stehen weder Token noch Code noch Passwort im Klartext.
    token = a.client.cookies.get(VG.COOKIE_VORGANG)
    zeile = " ".join(str(w) for w in vorgang.values())
    assert vorgang["vorgang"] == token_hash(token)
    assert token not in zeile and mail["code"] not in zeile and KENNWORT not in zeile
    seite = a.client.get("/anmelden/code").text
    assert MAIL in seite and "15 Minuten" in seite

    antwort = sende(a.client, "/anmelden/code", {"code": mail["code"][:3] + " " + mail["code"][3:]})
    assert (antwort.status_code, antwort.headers["location"]) == (303, "/shop")
    [konto] = a.quelle.eigen.zeilen("webkonten")
    assert (konto["mail"], konto["spieler"]) == (MAIL, None)
    [hash_] = a.quelle.eigen.zeilen("konto_kennwoerter")
    assert hash_["kennwort"].startswith("$argon2id$")
    [geraet] = a.quelle.eigen.zeilen("konto_geraete")
    assert geraet["bezeichnung"] == "Firefox auf Windows"
    # Der Vorgang ist verbraucht und trägt kein Passwort mehr.
    [vorgang] = a.quelle.eigen.zeilen("konto_vorgaenge")
    assert (vorgang["offen"], vorgang["kennwort"]) == (0, "")
    # Angemeldet, aber ohne Minecraft-Konto: Es geht zum Verknüpfen.
    assert a.client.get("/konto").status_code == 200
    assert a.client.get("/profil").headers["location"] == "/verknuepfen?weiter=/profil"


def test_cookies_der_anmeldung_sind_eng():
    a = _aufbau()
    erster = _registriere(a).headers["set-cookie"].lower()
    assert erster.startswith("fm_vorgang=") and "path=/anmelden" in erster
    kekse = sende(a.client, "/anmelden/code", {"code": _code(a)}).headers.get_list("set-cookie")
    nach = {k.split("=")[0]: k.lower() for k in kekse}
    assert set(nach) == {"fm_sitzung", "fm_geraet", "fm_vorgang"}
    for keks in [erster, *nach.values()]:
        assert "httponly" in keks and "secure" in keks and "samesite=lax" in keks
    assert "path=/anmelden" in nach["fm_geraet"] and "max-age=" + str(90 * 86400) in nach["fm_geraet"]
    assert "max-age=0" in nach["fm_vorgang"]


@pytest.mark.parametrize("mail, kennwort, teil", [
    ("keine-adresse", KENNWORT, "gültige Mailadresse"),
    (MAIL, "kurz", "mindestens 10 Zeichen"),
    (MAIL, "x" * 129, "höchstens 128 Zeichen"),
    (MAIL, "aaaaaaaaaaab", "zu leicht"),
    (MAIL, "1234567890", "zu leicht"),
    (MAIL, "anna ist die Beste", "zu leicht"),
])
def test_registrieren_weist_unbrauchbares_ab(mail, kennwort, teil):
    a = _aufbau()
    antwort = sende(a.client, "/registrieren", {"mail": mail, "kennwort": kennwort})
    assert antwort.status_code == 400
    [satz] = hinweise(antwort.text)
    assert teil in satz
    assert kennwort not in antwort.text and _mails(a) == []


def test_registrieren_verraet_nicht_dass_es_das_konto_gibt():
    """Dieselbe Antwort, dieselbe Seite. Nur in der Mail steht, dass es das Konto schon gibt -
    und kein Code der Welt legt dann ein zweites an."""
    a = _aufbau()
    _konto_steht(a)
    fremd, frei = a.neuer_client("10.0.0.2"), a.neuer_client("10.0.0.3")
    _registriere(a, fremd)
    _registriere(a, frei, mail=ANDERE)
    seiten = [c.get("/anmelden/code").text.replace(m, "X") for c, m in ((fremd, MAIL), (frei, ANDERE))]
    assert seiten[0] == seiten[1]
    [vorhanden] = _mails(a, VG.MAIL_VORHANDEN)
    assert vorhanden["code"] == "" and vorhanden["mail"] == MAIL
    antwort = sende(fremd, "/anmelden/code", {"code": "123456"})
    assert antwort.status_code == 400 and hinweise(antwort.text) == [VG.SATZ_CODE_FALSCH]
    assert len(a.quelle.eigen.zeilen("webkonten")) == 1
    # Das Passwort des Fremden liegt nirgends.
    assert all(z["kennwort"] == "" for z in a.quelle.eigen.zeilen("konto_vorgaenge")
               if z["mail"] == MAIL)


def test_zwei_registrierungen_derselben_adresse_ergeben_ein_konto():
    a = _aufbau()
    zweiter = a.neuer_client("10.0.0.2")
    _registriere(a)
    erster_code = _code(a)
    _registriere(a, zweiter)
    zweiter_code = _code(a)
    assert sende(a.client, "/anmelden/code", {"code": erster_code}).status_code == 303
    antwort = sende(zweiter, "/anmelden/code", {"code": zweiter_code})
    assert antwort.status_code == 409 and hinweise(antwort.text) == [A.SATZ_SCHON_DA]
    assert len(a.quelle.eigen.zeilen("webkonten")) == 1
    assert zweiter.cookies.get(COOKIE) is None


def test_ohne_postfach_sagt_die_seite_es_statt_auf_eine_mail_warten_zu_lassen():
    a = baue(bremse_je_adresse=20)
    a.quelle.eigen.lege("shop_einstellungen", {**EINSTELLUNGEN, "postfach_bereit": 0})
    antwort = sende(a.client, "/registrieren", {"mail": MAIL, "kennwort": KENNWORT})
    assert hinweise(antwort.text) == [A.SATZ_KEINE_MAILS] and _mails(a) == []


# --- Der Code -----------------------------------------------------------------------------------

def test_code_gilt_nur_im_eigenen_browser_und_nur_einmal():
    a = _aufbau()
    _registriere(a)
    code = _code(a)
    fremd = a.neuer_client("10.0.0.2")
    antwort = sende(fremd, "/anmelden/code", {"code": code})
    assert antwort.status_code == 400 and hinweise(antwort.text) == [VG.SATZ_CODE_ENDE]
    # Auch wer selbst einen Vorgang hat, kommt mit dem Code eines anderen nicht weiter.
    _registriere(a, fremd, mail=ANDERE)
    if _code(a) != code:
        assert sende(fremd, "/anmelden/code", {"code": code}).status_code == 400
    token = a.client.cookies.get(VG.COOKIE_VORGANG)
    assert sende(a.client, "/anmelden/code", {"code": code}).status_code == 303
    a.client.cookies.set(VG.COOKIE_VORGANG, token, domain="testserver.local", path="/anmelden")
    # Noch einmal abgeschickt (Doppelklick): Es ist alles getan, also weiter statt Fehler.
    antwort = sende(a.client, "/anmelden/code", {"code": code})
    assert (antwort.status_code, antwort.headers["location"]) == (303, "/profil")
    assert a.client.get("/anmelden/code").headers["location"] == "/profil"
    # Ohne Sitzung gilt derselbe Code nicht noch einmal.
    a.client.cookies.delete(COOKIE)
    antwort = sende(a.client, "/anmelden/code", {"code": code})
    assert hinweise(antwort.text) == [VG.SATZ_CODE_ENDE]
    assert len(a.quelle.eigen.zeilen("webkonten")) == 1


def test_code_laeuft_genau_nach_der_frist_ab():
    for danach, status in ((0, 303), (1, 400)):
        a = _aufbau()
        sende(a.client, "/registrieren", {"mail": MAIL, "kennwort": KENNWORT})
        a.uhr.vor(minutes=15, milliseconds=danach)
        assert sende(a.client, "/anmelden/code", {"code": _code(a)}).status_code == status


def test_nach_fuenf_falschen_codes_gilt_auch_der_richtige_nicht_mehr():
    a = _aufbau(code_versuche=5)
    _registriere(a)
    richtig = _code(a)
    falsch = "000000" if richtig != "000000" else "111111"
    for _ in range(5):
        # Ein Tippfehler in der Form zählt nicht.
        assert hinweise(sende(a.client, "/anmelden/code", {"code": "12"}).text) == [
            VG.SATZ_CODE_FORM]
        assert sende(a.client, "/anmelden/code", {"code": falsch}).status_code == 400
    antwort = sende(a.client, "/anmelden/code", {"code": richtig})
    assert antwort.status_code == 400 and hinweise(antwort.text) == [VG.SATZ_CODE_ENDE]
    assert a.quelle.eigen.zeilen("webkonten") == []


def test_gleichzeitige_versuche_kommen_nicht_an_der_grenze_vorbei():
    a = _aufbau(code_versuche=5)
    _registriere(a)
    token = a.client.cookies.get(VG.COOKIE_VORGANG)
    richtig = _code(a)
    falsche = [f"{i:06d}" for i in range(40) if f"{i:06d}" != richtig]
    ausgaenge = []

    def rate(code):
        ausgaenge.append(VG.loese_ein(a.quelle, token, code, a.uhr(), 5))

    faeden = [threading.Thread(target=rate, args=(c,)) for c in falsche]
    for f in faeden:
        f.start()
    for f in faeden:
        f.join()
    assert ausgaenge.count(VG.Ausgang.FALSCH) == 5
    assert ausgaenge.count(VG.Ausgang.ENDE) == len(falsche) - 5


def test_neuer_code_macht_den_alten_wertlos():
    a = _aufbau()
    _registriere(a, weiter="/shop")
    alt = _code(a)
    antwort = sende(a.client, "/anmelden/code/neu")
    assert antwort.headers["location"] == "/anmelden/code?neu=1"
    a.uhr.vor(seconds=1)
    assert "neuer Code ist unterwegs" in a.client.get("/anmelden/code?neu=1").text
    neu = _code(a)
    if alt != neu:
        assert sende(a.client, "/anmelden/code", {"code": alt}).status_code == 400
    antwort = sende(a.client, "/anmelden/code", {"code": neu})
    assert (antwort.status_code, antwort.headers["location"]) == (303, "/shop")
    # Das Passwort aus der Registrierung ist mitgekommen.
    assert _melde_mit(a, a.neuer_client()).headers["location"] == "/anmelden/code"


def test_gescheiterte_mail_steht_auf_der_code_seite():
    a = _aufbau()
    _registriere(a)
    [mail] = _mails(a)
    a.quelle.eigen.lege("mail_stand", {"auftrag": mail["auftrag"], "zustand": "gescheitert",
                                       "versuche": 3, "geaendert_am": naiv(a.uhr())})
    assert hinweise(a.client.get("/anmelden/code").text) == [A.SATZ_MAIL_GESCHEITERT]


# --- Mails sind begrenzt -------------------------------------------------------------------------

def test_grenze_je_adresse_je_stunde_und_tag_auch_ohne_konto():
    """Gezählt wird, was angefordert wurde - bei einer Adresse mit Konto wie ohne. Sonst
    verriete die Grenze, welche Adresse eines hat."""
    a = _aufbau(codes_je_mail_stunde=3, codes_je_mail_tag=5)
    lege_konto(a, MAIL)
    for mail in (MAIL, ANDERE):
        def fordere():
            return sende(a.neuer_client("10.1.0.9"), "/anmelden/vergessen", {"mail": mail})
        for _ in range(3):
            assert fordere().status_code == 303
        antwort = fordere()
        assert antwort.status_code == 429 and hinweise(antwort.text) == [VG.SATZ_ZU_VIELE]
    assert len(_mails(a)) == 3 and {z["mail"] for z in _mails(a)} == {MAIL}
    a.uhr.vor(hours=1, seconds=1)
    for status in (303, 303, 429):
        assert sende(a.neuer_client("10.1.0.8"), "/anmelden/vergessen",
                     {"mail": MAIL}).status_code == status


def test_die_grenze_fuer_alle_haelt_niemanden_von_der_anmeldung_ab():
    a = _aufbau(codes_gesamt_stunde=2)
    _konto_steht(a)
    # Erfundene Adressen lösen keine Mail aus und zählen darum nicht zur Grenze für alle.
    for i in range(5):
        assert sende(a.neuer_client("10.1.0.1"), "/anmelden/vergessen",
                     {"mail": "x" + str(i) + chr(64) + "probe.example"}).status_code == 303
    _registriere(a, a.neuer_client("10.1.0.4"), mail=ANDERE)
    antwort = sende(a.neuer_client("10.1.0.2"), "/registrieren",
                    {"mail": "c" + chr(64) + "probe.example", "kennwort": KENNWORT})
    assert antwort.status_code == 429 and hinweise(antwort.text) == [VG.SATZ_ALLE]
    # Wer das richtige Passwort hat, bekommt seinen Code trotzdem.
    assert _melde_mit(a, a.neuer_client("10.1.0.3")).headers["location"] == "/anmelden/code"


def test_grenze_je_anschluss():
    a = _aufbau(bremse_je_adresse=2)
    for i, status in enumerate((303, 303, 429)):
        assert sende(a.client, "/anmelden/vergessen",
                     {"mail": "m" + str(i) + chr(64) + "probe.example"}).status_code == status
    assert sende(a.neuer_client("10.9.9.9"), "/anmelden/vergessen",
                 {"mail": MAIL}).status_code == 303


def test_ein_fremder_anschluss_blockiert_passwort_vergessen_nicht():
    """Prüfung 24.12.2026: Ein Anschluss allein füllte das Kontingent einer Adresse, und der
    Inhaber kam einen Tag lang nicht an sein Konto."""
    a = _aufbau(codes_je_mail_stunde=5, codes_je_mail_tag=12, codes_je_anschluss_und_mail=4)
    _konto_steht(a)
    sende(a.client, "/abmelden")
    fremder = a.neuer_client("10.6.6.6")
    stati = []
    for _ in range(3):
        stati += [sende(fremder, "/anmelden/vergessen", {"mail": MAIL}).status_code
                  for _ in range(4)]
        a.uhr.vor(hours=2)
    assert stati == [303] * 4 + [429] * 8
    assert sende(a.neuer_client("10.7.7.7"), "/anmelden/vergessen",
                 {"mail": MAIL}).status_code == 303
    # Selbst ein Schwall von vielen Anschlüssen hält den Inhaber am eigenen Gerät nicht auf.
    for i in range(20):
        sende(a.neuer_client("10.8.0." + str(i)), "/anmelden/vergessen", {"mail": MAIL})
    assert sende(a.neuer_client("10.7.7.8"), "/anmelden/vergessen",
                 {"mail": MAIL}).status_code == 429
    assert sende(a.client, "/anmelden/vergessen", {"mail": MAIL}).status_code == 303


def test_zusatz_in_der_adresse_und_gleichzeitige_anfragen_zaehlen_mit():
    a = _aufbau(codes_je_mail_stunde=3)
    stati = [sende(a.neuer_client("10.2.0." + str(i)), "/registrieren",
                   {"mail": "anna+" + str(i) + chr(64) + "probe.example", "kennwort": KENNWORT}
                   ).status_code for i in range(5)]
    assert stati == [303] * 3 + [429] * 2
    # Gesendet und angelegt wird mit der vollen Adresse.
    assert {z["mail"].partition(chr(64))[0] for z in _mails(a)} == {"anna+0", "anna+1", "anna+2"}

    b = _aufbau(codes_je_mail_stunde=3)
    faeden = [threading.Thread(target=sende, args=(
        b.neuer_client("10.3.0." + str(i)), "/registrieren",
        {"mail": MAIL, "kennwort": KENNWORT})) for i in range(12)]
    for f in faeden:
        f.start()
    for f in faeden:
        f.join()
    assert len(_mails(b)) == 3


# --- Anmelden ------------------------------------------------------------------------------------

def test_bekanntes_geraet_ohne_code_neues_mit_code():
    a = _aufbau()
    _konto_steht(a)
    sende(a.client, "/abmelden")
    antwort = _melde_mit(a, a.client, weiter="/shop?x=1")
    assert (antwort.status_code, antwort.headers["location"]) == (303, "/shop?x=1")
    assert len(_mails(a)) == 1 and len(a.quelle.eigen.zeilen("konto_geraete")) == 1

    neu = a.neuer_client("10.0.0.2")
    antwort = _melde_mit(a, neu, weiter="/shop")
    assert antwort.headers["location"] == "/anmelden/code" and neu.cookies.get(COOKIE) is None
    a.uhr.vor(seconds=1)
    [mail] = _mails(a, VG.MAIL_GERAET)
    antwort = sende(neu, "/anmelden/code", {"code": mail["code"]})
    assert (antwort.status_code, antwort.headers["location"]) == (303, "/shop")
    assert len(a.quelle.eigen.zeilen("konto_geraete")) == 2


def test_geraet_gilt_ab_der_letzten_anmeldung():
    a = _aufbau(geraet_tage=90)
    _konto_steht(a)
    for _ in range(2):
        a.uhr.vor(days=90)
        # Das Cookie hat dieselbe Frist wie die Zeile; der Client der Probe kennt die Uhr nicht.
        assert _melde_mit(a, a.client).headers["location"] == "/profil"
        sende(a.client, "/abmelden")
    a.uhr.vor(days=90, milliseconds=1)
    assert _melde_mit(a, a.client).headers["location"] == "/anmelden/code"


def test_falsches_passwort_und_unbekannte_adresse_sagen_dasselbe(monkeypatch):
    a = _aufbau()
    _konto_steht(a)
    lege_konto(a, "ohne" + chr(64) + "probe.example")          # ein Konto ohne Passwort
    gerechnet = []
    echt = KW.pruefe
    monkeypatch.setattr(A.K, "pruefe", lambda k, h: gerechnet.append(h) or echt(k, h))
    saetze = set()
    for mail, kennwort in ((MAIL, "falsch falsch"), (ANDERE, KENNWORT),
                           ("ohne" + chr(64) + "probe.example", KENNWORT)):
        antwort = _melde_mit(a, a.neuer_client("10.0.0.2"), mail, kennwort)
        assert antwort.status_code == 400
        saetze.add(tuple(hinweise(antwort.text)))
    assert saetze == {(A.SATZ_FALSCH,)}
    # In jedem Fall wurde gerechnet - auch ohne Konto (gegen den Ersatz in kennwort.pruefe).
    assert len(gerechnet) == 3


def test_fremder_sperrt_das_konto_nicht_fuer_den_inhaber():
    a = _aufbau(bremse_je_konto=3)
    _konto_steht(a)
    sende(a.client, "/abmelden")
    for i in range(3):
        assert _melde_mit(a, a.neuer_client("10.7.0." + str(i)), kennwort="falsch falsch"
                          ).status_code == 400
    # Von einem fremden Gerät geht jetzt nichts mehr, auch nicht mit dem richtigen Passwort ...
    assert _melde_mit(a, a.neuer_client("10.7.0.9")).status_code == 429
    # ... aber auf dem bestätigten Gerät schon.
    assert _melde_mit(a, a.client).headers["location"] == "/profil"


def test_bremse_je_anschluss_steht_vor_dem_rechnen(monkeypatch):
    a = _aufbau(bremse_je_adresse=2)
    lege_konto(a, MAIL, kennwort=KW.hashe(KENNWORT))
    for _ in range(2):
        assert _melde_mit(a, a.client, kennwort="falsch falsch").status_code == 400
    monkeypatch.setattr(A.K, "pruefe", lambda *_: pytest.fail("gerechnet trotz Sperre"))
    assert _melde_mit(a, a.client).status_code == 429


def test_neue_anmeldung_neues_token_und_die_alte_sitzung_endet():
    a = _aufbau()
    _konto_steht(a)
    erstes = a.client.cookies.get(COOKIE)
    _melde_mit(a, a.client)
    zweites = a.client.cookies.get(COOKIE)
    assert erstes != zweites and list(a.quelle.sitzungen) == [token_hash(zweites)]


def test_zwei_konten_in_einem_browser_bleiben_beide_bestaetigt():
    a = _aufbau()
    _konto_steht(a)
    _registriere_zweites = _konto_steht(a, mail=ANDERE) if sende(
        a.client, "/abmelden").status_code == 303 else None
    assert _registriere_zweites is not None
    for mail in (MAIL, ANDERE):
        assert _melde_mit(a, a.client, mail).headers["location"] == "/profil"


def test_eine_kopie_des_geraetetokens_gilt_nicht_fuer_das_naechste_konto():
    """Prüfung 24.12.2026: Wer im fremden Browser sein eigenes Konto bestätigte und das Token
    kopierte, hatte damit später auch das Konto des Inhabers ohne Code."""
    a = _aufbau()
    _konto_steht(a, mail=ANDERE)
    kopie = a.client.cookies.get(K.COOKIE_GERAET)
    sende(a.client, "/abmelden")
    _konto_steht(a)
    fremd = a.neuer_client("10.6.6.6")
    fremd.cookies.set(K.COOKIE_GERAET, kopie, domain="testserver.local", path="/anmelden")
    for mail in (MAIL, ANDERE):
        assert _melde_mit(a, fremd, mail).headers["location"] == "/anmelden/code"


def test_untergeschobenes_geraetetoken_wird_nicht_uebernommen():
    a = _aufbau()
    fremdes = "A" * 43
    a.client.cookies.set(K.COOKIE_GERAET, fremdes, domain="testserver.local", path="/anmelden")
    _konto_steht(a)
    [geraet] = a.quelle.eigen.zeilen("konto_geraete")
    assert geraet["token_hash"] != token_hash(fremdes)


def test_wer_angemeldet_ist_sieht_keine_anmeldeseite():
    a = _aufbau()
    melde_an(a)
    assert a.client.get("/anmelden?weiter=/shop").headers["location"] == "/shop"
    assert a.client.get("/registrieren").headers["location"] == "/profil"


# --- Passwort vergessen ----------------------------------------------------------------------------

def test_passwort_vergessen_setzt_neu_und_meldet_alle_ab():
    a = _aufbau()
    _konto_steht(a)
    dieb = a.neuer_client("10.0.0.2")
    assert sende(dieb, "/anmelden/vergessen", {"mail": MAIL}).status_code == 303
    a.uhr.vor(seconds=1)
    code = _code(a)
    # Ein unbrauchbares Passwort verbraucht den Code nicht.
    assert sende(dieb, "/anmelden/code", {"code": code, "kennwort": "kurz"}).status_code == 400
    antwort = sende(dieb, "/anmelden/code", {"code": code, "kennwort": NEUES})
    assert antwort.status_code == 303
    # Die alte Sitzung und das alte Gerät gelten nicht mehr, das alte Passwort auch nicht.
    assert a.client.get("/konto").status_code == 303
    assert _melde_mit(a, a.client).status_code == 400
    assert _melde_mit(a, a.client, kennwort=NEUES).headers["location"] == "/anmelden/code"
    assert len(_mails(a, VG.MAIL_KENNWORT_GEAENDERT)) == 1


def test_laufende_anmeldung_ueberlebt_das_zuruecksetzen_nicht(monkeypatch):
    """Prüfung 24.12.2026: Der Hash war schon geprüft, dann setzte der Inhaber zurück, dann
    entstand die Sitzung des Fremden - und galt 60 Tage, unsichtbar unter /konto."""
    a = _aufbau()
    _konto_steht(a)
    sende(a.client, "/abmelden")
    konto = a.quelle.eigen.zeilen("webkonten")[0]["konto"]
    echt = A.konten.beruehre_geraet

    def dazwischen(quelle, geraet, jetzt):
        echt(quelle, geraet, jetzt)
        K.melde_alle_ab(quelle, konto)

    monkeypatch.setattr(A.konten, "beruehre_geraet", dazwischen)
    assert _melde_mit(a, a.client).status_code == 303
    assert len(a.quelle.sitzungen) == 1
    assert a.client.get("/konto").status_code == 303


@pytest.mark.parametrize("satz", ["EIGEN_KENNWORT_AENDERN", "EIGEN_KONTO_GERAETE_LOESCHEN",
                                  "EIGEN_KONTO_SITZUNGEN_LOESCHEN"])
def test_abbruch_beim_zuruecksetzen_laesst_niemanden_angemeldet(satz):
    from spielerseite.datenbank import DatenFehler
    a = _aufbau()
    _konto_steht(a)                                    # die Sitzung eines Fremden
    inhaber = a.neuer_client("10.0.0.2")
    sende(inhaber, "/anmelden/vergessen", {"mail": MAIL})
    a.uhr.vor(seconds=1)
    a.quelle.eigen_fehler_bei[getattr(K, satz)] = DatenFehler("weg", "Probe")
    assert sende(inhaber, "/anmelden/code",
                 {"code": _code(a), "kennwort": NEUES}).status_code == 503
    a.quelle.eigen_fehler_bei.clear()
    neues_gilt = KW.pruefe(NEUES, a.quelle.eigen.zeilen("konto_kennwoerter")[0]["kennwort"])
    # Nie: neues Passwort gesetzt, und der Fremde ist noch drin.
    assert not (neues_gilt and a.client.get("/konto").status_code == 200)


def test_offener_vorgang_endet_mit_dem_alten_passwort():
    a = _aufbau()
    _konto_steht(a)
    fremd = a.neuer_client("10.0.0.2")
    _melde_mit(a, fremd)
    a.uhr.vor(seconds=1)
    code = _code(a)
    sende(a.client, "/konto/passwort", {"bisher": KENNWORT, "neu": NEUES})
    assert sende(fremd, "/anmelden/code/neu").status_code == 400
    assert sende(fremd, "/anmelden/code", {"code": code}).status_code == 400
    assert fremd.cookies.get(COOKIE) is None


def test_gescheiterte_mail_verraet_kein_konto():
    a = _aufbau()
    lege_konto(a, MAIL)
    sende(a.client, "/anmelden/vergessen", {"mail": MAIL})
    [mail] = _mails(a)
    a.quelle.eigen.lege("mail_stand", {"auftrag": mail["auftrag"], "zustand": "gescheitert",
                                       "versuche": 3, "geaendert_am": naiv(a.uhr())})
    assert hinweise(a.client.get("/anmelden/code").text) == []


def test_beide_antworten_schreiben_gleich_viel():
    a = _aufbau()
    lege_konto(a, MAIL)
    zahlen = []
    for mail in (MAIL, ANDERE):
        vorher = len(a.quelle.geschrieben())
        sende(a.neuer_client("10.4.0.1"), "/anmelden/vergessen", {"mail": mail})
        zahlen.append(len(a.quelle.geschrieben()) - vorher)
    assert zahlen == [2, 2]


def test_passwort_vergessen_ohne_konto_antwortet_gleich_und_schickt_nichts():
    a = _aufbau()
    lege_konto(a, MAIL)
    mit, ohne = a.neuer_client("10.0.0.2"), a.neuer_client("10.0.0.3")
    antworten = [sende(mit, "/anmelden/vergessen", {"mail": MAIL}),
                 sende(ohne, "/anmelden/vergessen", {"mail": ANDERE})]
    assert {(x.status_code, x.headers["location"]) for x in antworten} == {(303, "/anmelden/code")}
    seiten = [c.get("/anmelden/code").text.replace(m, "X") for c, m in ((mit, MAIL), (ohne, ANDERE))]
    assert seiten[0] == seiten[1]
    assert [z["mail"] for z in _mails(a)] == [MAIL]


# --- Das Konto --------------------------------------------------------------------------------------

def test_geraete_abmelden_nur_die_eigenen():
    a = _aufbau()
    _konto_steht(a)
    zweites = a.neuer_client("10.0.0.2")
    _melde_mit(a, zweites)
    a.uhr.vor(seconds=1)
    sende(zweites, "/anmelden/code", {"code": _code(a)})
    fremd = a.neuer_client("10.0.0.3")
    melde_an(a, "fremd", fremd)
    alle = {z["geraet"]: z for z in a.quelle.eigen.zeilen("konto_geraete")}
    eigenes_konto = next(z["konto"] for z in a.quelle.eigen.zeilen("webkonten") if z["mail"] == MAIL)
    fremdes = next(g for g, z in alle.items() if z["konto"] != eigenes_konto)
    sende(a.client, "/konto/geraet", {"geraet": fremdes})
    assert fremd.get("/konto").status_code == 200
    seite = a.client.get("/konto").text
    assert fremdes not in seite and seite.count('name="geraet"') == 2
    antwort = sende(a.client, "/konto/geraete")
    assert antwort.headers["location"] == "/konto?fertig=geraete"
    assert zweites.get("/konto").status_code == 303
    assert _melde_mit(a, zweites).headers["location"] == "/anmelden/code"
    assert a.client.get("/konto").status_code == 200


def test_passwort_aendern_braucht_das_alte():
    a = _aufbau()
    _konto_steht(a)
    antwort = sende(a.client, "/konto/passwort", {"bisher": "falsch falsch", "neu": NEUES})
    assert antwort.status_code == 400 and KS.SATZ_KENNWORT_FALSCH in hinweise(antwort.text)
    antwort = sende(a.client, "/konto/passwort", {"bisher": KENNWORT, "neu": NEUES})
    assert antwort.headers["location"] == "/konto?fertig=passwort"
    assert KS.FERTIG["passwort"] in hinweise(a.client.get("/konto?fertig=passwort").text)
    assert "boese" not in a.client.get("/konto?fertig=boese").text
    sende(a.client, "/abmelden")
    assert _melde_mit(a, a.client).status_code == 400
    assert _melde_mit(a, a.client, kennwort=NEUES).status_code == 303


def test_konto_loeschen_nimmt_alles_mit_ausser_bestellungen():
    from spielerseite.tests.shophilfen import bestellung
    a = _aufbau()
    _konto_steht(a)
    konto = a.quelle.eigen.zeilen("webkonten")[0]["konto"]
    a.quelle.schreibe_eigen(K.EIGEN_SPIELER_SETZEN, {"spieler": SPIELER_A, "konto": konto,
                                                     "jetzt": naiv(a.uhr())})
    a.quelle.eigen.lege("bestellungen", bestellung("FM-1", SPIELER_A))
    lege_konto(a, ANDERE, kennwort=KW.hashe(KENNWORT))
    assert sende(a.client, "/konto/loeschen", {"kennwort": "falsch falsch"}).status_code == 400
    assert len(a.quelle.eigen.zeilen("webkonten")) == 2
    antwort = sende(a.client, "/konto/loeschen", {"kennwort": KENNWORT})
    assert antwort.status_code == 200 and "gelöscht" in antwort.text
    assert 'href="/anmelden"' in antwort.text and a.client.cookies.get(COOKIE) is None
    assert [z["mail"] for z in a.quelle.eigen.zeilen("webkonten")] == [ANDERE]
    assert len(a.quelle.eigen.zeilen("konto_kennwoerter")) == 1
    for tabelle in ("konto_sitzungen", "konto_geraete", "konto_vorgaenge", "mail_auftraege"):
        assert a.quelle.eigen.zeilen(tabelle) == [], tabelle
    assert len(a.quelle.eigen.zeilen("bestellungen")) == 1


def test_abgebrochenes_loeschen_laesst_keinen_hash_zurueck():
    from spielerseite.datenbank import DatenFehler
    a = _aufbau()
    _konto_steht(a)
    lege_konto(a, ANDERE, kennwort=KW.hashe(KENNWORT))
    a.quelle.eigen_fehler_bei[K.EIGEN_KONTO_KENNWORT_LOESCHEN] = DatenFehler("weg", "Probe")
    assert sende(a.client, "/konto/loeschen", {"kennwort": KENNWORT}).status_code == 503
    assert len(a.quelle.eigen.zeilen("konto_kennwoerter")) == 2
    assert K.raeume_verwaiste_kennwoerter_auf(a.quelle) == 1
    assert K.raeume_verwaiste_kennwoerter_auf(a.quelle) == 0
    assert len(a.quelle.eigen.zeilen("konto_kennwoerter")) == 1


def test_warnung_an_das_bisherige_konto_geht_auch_bei_einem_abbruch():
    from spielerseite.datenbank import DatenFehler
    a = _aufbau()
    bisher = lege_konto(a, MAIL, spieler=SPIELER_A)
    neu = lege_konto(a, ANDERE)
    gemeldet = []
    a.quelle.eigen_fehler_bei[K.EIGEN_SPIELER_SETZEN] = DatenFehler("weg", "Probe")
    with pytest.raises(DatenFehler):
        K.verknuepfe(a.quelle, neu, SPIELER_A, a.uhr(), gemeldet.append)
    assert gemeldet == [MAIL] and bisher != neu


def test_jede_seite_mit_formular_sperrt_den_doppelklick():
    from spielerseite.tests.hilfen import PAKET
    for name in ("anmelden", "registrieren", "anmelden_code", "passwort_vergessen", "konto",
                 "verknuepfen"):
        assert "/statisch/js/absenden.js" in (PAKET / "vorlagen" / (name + ".html")).read_text(
            encoding="utf-8"), name


def test_verknuepfung_loesen():
    a = _aufbau()
    verknuepfe(a, SPIELER_A)
    assert a.client.get("/profil").status_code == 200
    assert sende(a.client, "/konto/trennen").headers["location"] == "/konto?fertig=getrennt"
    assert a.client.get("/profil").status_code == 303
    assert "Noch nicht verknüpft" in a.client.get("/konto").text


# --- Zurück, wo man war -------------------------------------------------------------------------------

@pytest.mark.parametrize("weiter, erwartet", [
    ("/shop/bestellen?artikel=gold10", "/shop/bestellen?artikel=gold10"),
    ("/profil", "/profil"),
    ("", ""), (None, ""), ("shop", ""),
    ("//boese.probe", ""), ("/" + chr(92) + "boese.probe", ""), ("https://boese.probe", ""),
    ("/x//boese.probe", ""), ("/a b", ""), ("/a" + chr(10) + "b", ""), ("/" + chr(9) + "/x", ""),
    ("javascript:alert(1)", ""), ("/ä", ""), ("/" + "x" * 300, ""),
    ("/anmelden", ""), ("/anmelden/code", ""), ("/abmelden", ""), ("/registrieren?weiter=/x", ""),
    ("/anmeldenheim", "/anmeldenheim"),
])
def test_ziel_nur_pfade_von_hier(weiter, erwartet):
    assert sicher(weiter) == erwartet


def test_ziel_reist_durch_jeden_schritt():
    ziel = "/shop/bestellen?artikel=gold10&x=1"
    a = _aufbau()
    antwort = a.client.get(ziel)
    anmelden = antwort.headers["location"]
    assert anmelden == mit_weiter("/anmelden", ziel)
    seite = a.client.get(anmelden).text
    assert 'name="weiter" value="' + ziel.replace("&", "&amp;") + '"' in seite
    registrieren = re.search(r'href="(/registrieren[^"]*)"', seite).group(1).replace("&amp;", "&")
    seite = a.client.get(registrieren).text
    assert 'name="weiter" value="' + ziel.replace("&", "&amp;") + '"' in seite
    assert _konto_steht(a, weiter=ziel).headers["location"] == ziel
    # Wo ein Minecraft-Konto nötig ist, geht es zum Verknüpfen - und auch von dort zurück.
    assert a.client.get("/meldungen?x=1").headers["location"] == mit_weiter(
        "/verknuepfen", "/meldungen?x=1")


def test_wer_mit_dem_code_aus_dem_spiel_kommt_erfaehrt_was_fehlt():
    a = _aufbau()
    ziel = a.client.get("/verknuepfen").headers["location"]
    for seite in (ziel, ziel.replace("/anmelden", "/registrieren")):
        assert "Zum Verknüpfen brauchst du zuerst ein Konto" in a.client.get(seite).text
    assert "Zum Verknüpfen" not in a.client.get("/anmelden").text


def test_abgelaufene_sitzung_fuehrt_nach_der_anmeldung_zurueck():
    a = _aufbau()
    _konto_steht(a)
    a.uhr.vor(days=15)
    antwort = a.client.get("/konto")
    assert antwort.headers["location"] == "/anmelden?weiter=/konto"
    assert _melde_mit(a, a.client, weiter="/konto").headers["location"] == "/konto"


def test_boeses_ziel_faellt_ueberall_weg():
    a = _aufbau()
    boese = "https://boese.probe/x"
    assert "boese" not in a.client.get("/anmelden?weiter=" + boese).text
    assert _konto_steht(a, weiter=boese).headers["location"] == "/profil"
    assert _melde_mit(a, a.client, weiter="//boese.probe").headers["location"] == "/profil"


# --- Aufräumen und Störungen ------------------------------------------------------------------------------

def test_kurzer_takt_nimmt_codes_und_passwoerter_weg():
    a = _aufbau()
    _registriere(a)
    a.uhr.vor(minutes=15)
    VG.raeume_auf(a.quelle, a.uhr())
    assert _mails(a) == []
    [vorgang] = a.quelle.eigen.zeilen("konto_vorgaenge")
    assert (vorgang["offen"], vorgang["kennwort"]) == (0, "")
    a.uhr.vor(days=1)
    VG.raeume_auf(a.quelle, a.uhr())
    assert a.quelle.eigen.zeilen("konto_vorgaenge") == []


def test_geraete_raeumt_der_takt_nach_der_frist():
    a = _aufbau()
    melde_an(a)
    a.uhr.vor(days=90)
    assert K.raeume_geraete_auf(a.quelle, a.uhr(), 90) == 0
    a.uhr.vor(milliseconds=1)
    assert K.raeume_geraete_auf(a.quelle, a.uhr(), 90) == 1


@pytest.mark.parametrize("pfad, daten", [
    ("/anmelden", {"mail": MAIL, "kennwort": KENNWORT}),
    ("/registrieren", {"mail": MAIL, "kennwort": KENNWORT}),
    ("/anmelden/vergessen", {"mail": MAIL}),
])
def test_datenbank_aus_zeigt_einen_satz(pfad, daten):
    from spielerseite.datenbank import SATZ_NICHT_ERREICHBAR, DatenFehler
    a = _aufbau()
    a.quelle.eigen_fehler = DatenFehler(SATZ_NICHT_ERREICHBAR, "Probe")
    antwort = sende(a.client, pfad, daten)
    assert antwort.status_code == 503 and hinweise(antwort.text) == [SATZ_NICHT_ERREICHBAR]
    assert a.client.get(pfad).status_code == 200


@pytest.mark.parametrize("pfad", ["/registrieren", "/anmelden", "/anmelden/code",
                                  "/anmelden/code/neu", "/anmelden/vergessen", "/konto/passwort",
                                  "/konto/geraet", "/konto/geraete", "/konto/trennen",
                                  "/konto/loeschen"])
def test_kein_formular_von_fremder_seite_und_keins_ohne_konto(pfad):
    a = _aufbau()
    _konto_steht(a)
    stand = len(a.quelle.aufrufe)
    assert sende(a.client, pfad, origin="https://boese.probe").status_code == 403
    assert len(a.quelle.aufrufe) == stand
    if pfad.startswith("/konto"):
        antwort = sende(a.neuer_client("10.0.0.2"), pfad, origin=ADRESSE)
        assert (antwort.status_code, antwort.headers["location"]) == (303, "/anmelden")


@pytest.mark.parametrize("agent, erwartet", [
    (FIREFOX, "Firefox auf Windows"),
    ("Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) Version/18.0 Mobile Safari/604.1",
     "Safari auf iPhone"),
    ("Mozilla/5.0 (Linux; Android 15) Chrome/130.0 Mobile Safari/537.36", "Chrome auf Android"),
    ("Mozilla/5.0 (Windows NT 10.0) Chrome/130.0 Safari/537.36 Edg/130.0", "Edge auf Windows"),
    ("<script>alert(1)</script>", "Browser"), (None, "Browser"),
])
def test_geraetename_aus_festen_woertern(agent, erwartet):
    assert K.bezeichnung(agent) == erwartet
