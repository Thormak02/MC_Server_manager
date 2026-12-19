"""Die Oberflaeche der Spieler-Auskunft (Bauplan Schritt 6): Block im Reiter KI.

Speichern nur als Super-Admin; Opus und unbekannte Modelle werden abgewiesen; die Werte
kommen bei ``ai_settings_service`` an; Fragetexte nur fuer Admins und nur maskiert; ein
Dienstfehler gibt "nicht lesbar" statt eines 500; der Plugin-Schalter wird gelesen, ohne dass
etwas anderes aus der config.yml herausgeht; die Seiten im Team-Wiki sind eingebunden.
"""
from __future__ import annotations

import re
from datetime import datetime, timezone
from pathlib import Path
from types import SimpleNamespace

import pytest

import ki_attrappe as ka

FRAGE = "<script>alert('auskunft')</script> Wie kaufe ich eine Parzelle?"
FRAGE_MASKIERT = "&lt;script&gt;alert(&#39;auskunft&#39;)&lt;/script&gt; Wie kaufe ich eine Parzelle?"
KENNWORT = "Kennwort-Nur-Fuer-Die-Probe-4711"

# Ein vollstaendiges Formular des Reiters KI, wie der Browser es schickt (Auskunft aus).
FORMULAR = {
    "aktiv": "true", "themensperre": "true", "monatsbudget_dollar": "200",
    "warnschwelle_prozent": "80", "limit_stunde": "40", "limit_tag": "200",
    "spieler_assistent_tagesgrenze": "20", "spieler_assistent_tagesgrenze_mitglied": "40",
    "spieler_assistent_tagesdeckel_alle": "1000", "spieler_assistent_deckel_dollar": "25",
}


def _login_super(client):
    antwort = client.post("/login", data={"username": "admin", "password": "admin123!"},
                          follow_redirects=False)
    assert antwort.status_code == 303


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


def _einstellungen():
    from app.db.session import SessionLocal
    from app.services import ai_settings_service as s

    with SessionLocal() as db:
        return s.hole_einstellungen(db)


def _audit_texte() -> str:
    from app.db.session import SessionLocal
    from app.models.audit_log import AuditLog

    with SessionLocal() as db:
        return " ".join(f"{z.action} {z.details or ''}" for z in db.query(AuditLog).all())


def _flach(html: str) -> str:
    return re.sub(r"\s+", " ", html)


def _auswahl(html: str) -> str:
    """Nur das eine <select> der Auskunft - Opus steht in den Auswahlen der anderen."""
    anfang = html.index('id="ki-modell-spieler_assistent"')
    return html[anfang:html.index("</select>", anfang)]


# ------------------------------------------------------------------ Speichern


@pytest.mark.parametrize("rolle", ["admin", "moderator"])
def test_nur_ein_super_admin_speichert(client, rolle):
    _anmelden(client, rolle, "nicht-super-" + rolle)
    antwort = client.post("/settings/ki", data={
        **FORMULAR, "funktion_spieler_assistent": "true",
        "spieler_assistent_kanal_chat": "true", "spieler_assistent_tagesgrenze": "7"},
        follow_redirects=False)
    assert antwort.status_code == 403
    assert client.get("/settings").status_code == 403
    werte = _einstellungen()
    assert werte["funktionen"]["spieler_assistent"] is False
    assert werte["spieler_assistent"]["kanal_chat"] is False
    assert werte["spieler_assistent"]["tagesgrenze"] == 20
    assert "settings.ai_update" not in _audit_texte()


def test_ohne_anmeldung_geht_es_zur_anmeldung(client):
    antwort = client.post("/settings/ki", data={**FORMULAR, "funktion_spieler_assistent": "true"},
                          follow_redirects=False)
    assert antwort.status_code == 303 and antwort.headers["location"] == "/login"
    assert _einstellungen()["funktionen"]["spieler_assistent"] is False


def test_die_werte_kommen_an(client):
    _login_super(client)
    antwort = client.post("/settings/ki", data={
        **FORMULAR, "funktion_spieler_assistent": "true",
        "modell_spieler_assistent": "claude-sonnet-5-5",
        "spieler_assistent_kanal_seite": "true",
        "spieler_assistent_tagesgrenze": "15", "spieler_assistent_tagesgrenze_mitglied": "33",
        "spieler_assistent_tagesdeckel_alle": "500", "spieler_assistent_deckel_dollar": "0"},
        follow_redirects=False)
    assert antwort.status_code == 303
    werte = _einstellungen()
    assert werte["funktionen"]["spieler_assistent"] is True
    assert werte["modelle"]["spieler_assistent"] == "claude-sonnet-5-5"
    assert werte["spieler_assistent"] == {
        "kanal_seite": True, "kanal_chat": False, "tagesgrenze": 15,
        "tagesgrenze_mitglied": 33, "tagesdeckel_alle": 500,
        "deckel_cent": 0}  # 0 bleibt 0 (Pause) - kein Wahrheitstest verschluckt sie
    seite = client.get("/settings").text
    assert "Monatsdeckel der Auskunft in US-Dollar" in seite and "0 = Pause" in seite
    assert "selected" in _auswahl(seite).split('value="claude-sonnet-5-5"')[1].split(
        "</option>")[0]

    # Dollar wie beim Monatsbudget; leere Grenzen lassen den gespeicherten Wert stehen.
    client.post("/settings/ki", data={
        **FORMULAR, "funktion_spieler_assistent": "true",
        "spieler_assistent_kanal_chat": "true", "spieler_assistent_deckel_dollar": "30",
        "spieler_assistent_tagesgrenze": "", "spieler_assistent_tagesgrenze_mitglied": "",
        "spieler_assistent_tagesdeckel_alle": ""}, follow_redirects=False)
    werte = _einstellungen()["spieler_assistent"]
    assert werte["deckel_cent"] == 3000
    assert werte["kanal_seite"] is False and werte["kanal_chat"] is True
    assert (werte["tagesgrenze"], werte["tagesgrenze_mitglied"],
            werte["tagesdeckel_alle"]) == (15, 33, 500)
    # Das Audit nennt Schalter und Zahlen.
    assert "auskunft=True" in _audit_texte() and "deckel_cent=3000" in _audit_texte()


def test_das_hauptformular_allein_schaltet_die_auskunft_nicht_ein(client):
    """Ohne den Haken bleibt (bzw. wird) die Auskunft aus - wie jede andere Funktion."""
    _login_super(client)
    client.post("/settings/ki", data={**FORMULAR, "funktion_spieler_assistent": "true"},
                follow_redirects=False)
    client.post("/settings/ki", data=FORMULAR, follow_redirects=False)
    assert _einstellungen()["funktionen"]["spieler_assistent"] is False


@pytest.mark.parametrize("modell, meldung", [
    ("claude-opus-5-5", "fuer diese Funktion gesperrt"),
    ("gpt-9-boese<b>", "unbekanntes Modell abgewiesen"),
])
def test_opus_und_unbekannte_modelle_werden_abgewiesen(client, modell, meldung):
    from app.db.session import SessionLocal
    from app.models.app_setting import AppSetting
    from app.services import ai_settings_service as s

    _login_super(client)
    antwort = client.post("/settings/ki", data={
        **FORMULAR, "funktion_spieler_assistent": "true",
        "modell_spieler_assistent": modell}, follow_redirects=False)
    assert antwort.status_code == 303
    seite = client.get("/settings").text
    assert meldung in seite
    assert "das bisherige Modell bleibt" in seite
    assert "gpt-9" not in seite  # die Eingabe selbst wird nicht wiederholt
    werte = _einstellungen()
    assert werte["modelle"]["spieler_assistent"] == "claude-haiku-5-5"
    assert s.modell_fuer(werte, "spieler_assistent") == "claude-haiku-5-5"
    with SessionLocal() as db:
        alle = " ".join(z.value or "" for z in db.query(AppSetting).all())
    assert modell not in alle
    assert modell not in _audit_texte()
    # Der Rest des Formulars ist trotzdem gespeichert.
    assert werte["funktionen"]["spieler_assistent"] is True


def test_die_auswahl_kennt_nur_haiku_und_sonnet(client):
    _login_super(client)
    seite = client.get("/settings").text
    auswahl = _auswahl(seite)
    assert 'value="claude-haiku-5-5"' in auswahl and 'value="claude-sonnet-5-5"' in auswahl
    assert "opus" not in auswahl.lower()
    # Nur EINE Auswahl fuer die Auskunft - die Schleife "Je Funktion" fuehrt sie nicht mehr.
    assert seite.count('name="modell_spieler_assistent"') == 1
    assert seite.count('name="funktion_spieler_assistent"') == 1
    # Vorauswahl ab Werk: Haiku.
    assert "selected" in auswahl.split('value="claude-haiku-5-5"')[1].split("</option>")[0]
    for hinweis in ("Anthropic Console", "Rechtstexte", "ki_assistent.an",
                    "/freimarken neuladen", "schreibt den Plugin-Schalter nicht",
                    "Kanal Chat"):
        assert hinweis in seite, hinweis


# ------------------------------------------------------------ Fragetexte


def _letzte(monkeypatch, aufrufe: list | None = None):
    from app.services import ki_spieler_service as kss

    def gestellt(db, *, grenze=20):
        if aufrufe is not None:
            aufrufe.append(grenze)
        return [{"kanal": "chat", "nummer": "7", "spieler": ka.ANNA,
                 "gestellt_am": datetime(2026, 12, 19, 11, 30, tzinfo=timezone.utc),
                 "zustand": "beantwortet", "frage": FRAGE, "antwort": "Mit /parzelle.",
                 "seiten": None},
                {"kanal": "seite", "nummer": "KI-abcdefgh", "spieler": ka.BERT,
                 "gestellt_am": datetime(2026, 12, 19, 10, 0, tzinfo=timezone.utc),
                 "zustand": "tagesgrenze", "frage": None, "antwort": None, "seiten": None}]

    monkeypatch.setattr(kss, "letzte_fragen", gestellt)


def test_fragetexte_nur_fuer_den_super_admin_und_maskiert(client, monkeypatch, caplog):
    aufrufe: list = []
    _letzte(monkeypatch, aufrufe)
    _login_super(client)
    seite = client.get("/settings").text
    assert FRAGE not in seite and "<script>alert" not in seite
    assert seite.count(FRAGE_MASKIERT) == 1
    # Nur im Reiter KI, in keinem anderen.
    stelle = seite.index(FRAGE_MASKIERT)
    assert seite.index('data-settings-panel="ki"') < stelle < seite.index(
        'data-settings-panel="system"')
    flach = _flach(seite)
    assert "19.12. 12:30" in flach and "beantwortet" in flach  # Zeit in deutscher Zeit
    assert "Text nicht lesbar" in flach and "tagesgrenze" in flach
    assert aufrufe == [20]
    # Kein Weg daneben: weder Audit noch Log noch Flash.
    client.post("/settings/ki", data=FORMULAR, follow_redirects=False)
    assert "Wie kaufe ich" not in _audit_texte()
    assert "Wie kaufe ich" not in caplog.text

    for rolle in ("admin", "moderator", "view_only"):
        _anmelden(client, rolle, "leser-" + rolle)
        antwort = client.get("/settings")
        assert antwort.status_code == 403
        assert "Wie kaufe ich" not in antwort.text
    assert aufrufe == [20]  # nur fuer die Seite des Super-Admins, keinmal fuer die anderen


def test_nur_admins_bekommen_die_fragen_auch_im_helfer(client, monkeypatch):
    """Doppelt genaeht: Selbst wenn der Block einmal auf einer Seite fuer mehr Rollen
    stuende, holte er die Fragetexte nur fuer Admins."""
    from app.api.routers import java_profiles as jp
    from app.db.session import SessionLocal

    aufrufe: list = []
    _letzte(monkeypatch, aufrufe)
    with SessionLocal() as db:
        einstellungen = jp.ai_settings_service.hole_einstellungen(db)
        for rolle, sieht in (("super_admin", True), ("admin", True), ("moderator", False),
                             ("view_only", False)):
            daten = jp._ki_auskunft(db, SimpleNamespace(role=rolle), einstellungen)
            assert daten["darf_fragen"] is sieht
            assert (daten["fragen"] is not None) is sieht
    assert len(aufrufe) == 2


def test_fragetexte_haben_keinen_weg_ausser_dieser_seite():
    """letzte_fragen ruft nur der Block im Reiter KI; die Vorlage markiert nichts als sicher."""
    wurzel = Path(__file__).resolve().parents[1]
    rufer = sorted(str(p.relative_to(wurzel)).replace("\\", "/")
                   for p in (wurzel / "app").rglob("*.py")
                   if "letzte_fragen(" in p.read_text(encoding="utf-8"))
    assert rufer == ["app/api/routers/java_profiles.py", "app/services/ki_spieler_service.py"]
    vorlage = (wurzel / "app/web/templates/settings.html").read_text(encoding="utf-8")
    assert not re.search(r"\{\{[^}]*\|\s*safe", vorlage)


# ------------------------------------------------------------ Dienstfehler


def _bricht(name):
    def bruch(*args, **kwargs):
        if name == "datenbank":
            from sqlalchemy.exc import OperationalError

            raise OperationalError("SELECT geheim FROM ki_fragen", {}, Exception(FRAGE))
        raise RuntimeError("Fehlertext mit " + FRAGE)
    return bruch


def test_ohne_fehler_steht_nirgends_nicht_lesbar(client):
    from app.services import ki_wissen_service

    ki_wissen_service.vergiss()  # Modulzustand frueherer Proben (Wissensstand) verwerfen
    _login_super(client)
    seite = client.get("/settings")
    assert seite.status_code == 200
    assert "nicht lesbar" not in seite.text
    flach = _flach(seite.text)
    # Ab Werk aus: Der Mitgliedsabgleich fragt keine fremde Datenbank.
    assert "Auskunft aus" in flach and "nicht abgefragt" in flach
    assert "Keine Fragen in den letzten 30 Tagen" in flach
    assert "noch nicht gebaut" in flach


@pytest.mark.parametrize("modul, name, art", [
    ("ki_spieler_service", "verbrauch_monat", "laufzeit"),
    ("ki_spieler_service", "fragen_heute", "datenbank"),
    ("ki_spieler_service", "cache_trefferquote", "laufzeit"),
    ("ki_wissen_service", "stand", "laufzeit"),
    ("ki_spieler_service", "letzte_fragen", "laufzeit"),
    ("ki_spieler_service", "mitglieds_abweichungen", "laufzeit"),
    ("shop_service", "freimarken_server", "datenbank"),
])
def test_ein_dienstfehler_gibt_nicht_lesbar_statt_500(client, monkeypatch, caplog,
                                                      modul, name, art):
    import importlib

    ziel = importlib.import_module("app.services." + modul)
    monkeypatch.setattr(ziel, name, _bricht(art))
    if name == "mitglieds_abweichungen":
        from app.services import ai_settings_service, ki_wissen_service

        monkeypatch.setattr(ki_wissen_service, "wissens_server",
                            lambda db: SimpleNamespace(name="stadt", id=1))
        # Der Abgleich laeuft nur bei eingeschalteter Auskunft.
        monkeypatch.setattr(ai_settings_service, "spieler_auskunft_an", lambda db: True)
    _login_super(client)
    seite = client.get("/settings")
    assert seite.status_code == 200
    assert "nicht lesbar" in seite.text
    assert "Wie kaufe ich" not in seite.text and "SELECT geheim" not in seite.text
    assert "Wie kaufe ich" not in caplog.text and "SELECT geheim" not in caplog.text
    # Der Rest des Reiters steht trotzdem da.
    assert 'name="spieler_assistent_tagesgrenze"' in seite.text
    assert "Letzte Aufrufe" in seite.text or "Funktionen, Modelle und Grenzen" in seite.text


def test_der_mitgliedsabgleich_fragt_nur_bei_eingeschalteter_auskunft(client, monkeypatch):
    """Ab Werk aus heisst: Auch die Einstellungsseite fragt Spiel- und Seiten-Datenbank
    nicht ab. Erst mit eingeschalteter Auskunft laeuft der Abgleich."""
    from app.services import ai_settings_service, ki_spieler_service, ki_wissen_service

    aufrufe: list = []
    monkeypatch.setattr(ki_wissen_service, "wissens_server",
                        lambda db: SimpleNamespace(name="stadt", id=1))
    monkeypatch.setattr(ki_spieler_service, "mitglieds_abweichungen",
                        lambda server, **k: aufrufe.append(server.name) or [])
    _login_super(client)
    aus = _flach(client.get("/settings").text)
    assert aufrufe == [] and "nicht abgefragt" in aus
    monkeypatch.setattr(ai_settings_service, "spieler_auskunft_an", lambda db: True)
    an = _flach(client.get("/settings").text)
    assert aufrufe == ["stadt"] and "Keine Abweichung (stadt)" in an
    assert "nicht abgefragt" not in an


# ------------------------------------------------------------ Plugin-Schalter


def _server_mit_config(tmp_path, text: str):
    from app.db.session import SessionLocal

    with SessionLocal() as db:
        server = ka.lege_server(db, tmp_path)
    ordner = tmp_path / "stadt" / "plugins" / "Freimarken"
    ordner.mkdir(parents=True, exist_ok=True)
    (ordner / "config.yml").write_text(text, encoding="utf-8", newline="\n")
    return server


CONFIG = ("datenbank:\n  url: ''\n  benutzer: probe\n  passwort: " + KENNWORT + "\n"
          "ki_assistent:\n  an: {an}\n  laenge: 200\n")


@pytest.mark.parametrize("an, anzeige, warnung", [
    ("true", "stadt: an", True),
    ("false", "stadt: aus", False),
])
def test_der_plugin_schalter_wird_angezeigt_und_ungleiche_schalter_gewarnt(
        client, tmp_path, an, anzeige, warnung):
    _server_mit_config(tmp_path, CONFIG.replace("{an}", an))
    _login_super(client)
    seite = client.get("/settings")
    assert seite.status_code == 200
    flach = _flach(seite.text)
    assert anzeige in flach
    assert ("Ungleiche Schalter auf stadt" in flach) is warnung
    assert KENNWORT not in seite.text


def test_kein_warnen_wenn_beide_schalter_an_sind(client, tmp_path):
    from app.db.session import SessionLocal

    _server_mit_config(tmp_path, CONFIG.replace("{an}", "true"))
    with SessionLocal() as db:
        ka.einschalten(db, seite=False, chat=True)
    _login_super(client)
    flach = _flach(client.get("/settings").text)
    assert "stadt: an" in flach and "Ungleiche Schalter" not in flach


def test_eine_kaputte_config_zeigt_nicht_lesbar_und_nichts_daraus(client, tmp_path, caplog):
    _server_mit_config(tmp_path, "datenbank: [passwort: " + KENNWORT + "\n  an: : :\n")
    _login_super(client)
    seite = client.get("/settings")
    assert seite.status_code == 200
    assert "stadt: nicht lesbar" in _flach(seite.text)
    assert KENNWORT not in seite.text and KENNWORT not in caplog.text


@pytest.mark.parametrize("text, erwartet", [
    ("ki_assistent:\n  an: true\n", True),
    ("ki_assistent:\n  an: false\n", False),
    ("ki_assistent:\n  an: 'ja'\n", None),
    ("ki_assistent:\n  laenge: 200\n", None),
    ("datenbank:\n  passwort: x\n", None),
    ("ki_assistent: [an\n", None),
])
def test_der_leser_gibt_nur_den_einen_wahrheitswert_weiter(client, tmp_path, text, erwartet):
    from app.api.routers import java_profiles as jp

    server = _server_mit_config(tmp_path, text)
    ergebnis = jp._plugin_ki_schalter(server)
    assert ergebnis is erwartet


def test_der_leser_ohne_datei_sagt_none(client, tmp_path):
    from app.api.routers import java_profiles as jp
    from app.db.session import SessionLocal

    with SessionLocal() as db:
        server = ka.lege_server(db, tmp_path)
    assert jp._plugin_ki_schalter(server) is None


# ------------------------------------------------------------------ Team-Wiki


def test_die_wiki_seiten_sind_eingebunden(client):
    from app.db.session import SessionLocal
    from app.services import wiki_service as ws

    ordner = ws.PAKET_ORDNER
    start = (ordner / "start.md").read_text(encoding="utf-8")
    assert "[[ki-auskunft]]" in start
    for slug in ("ki-auskunft", "pruefliste-r56"):
        pfad = ordner / (slug + ".md")
        assert pfad.is_file(), slug
        assert b"\r" not in pfad.read_bytes(), slug
        titel, kategorie, inhalt = ws.lies_datei(pfad)
        assert kategorie == "Betrieb" and titel and not inhalt.startswith("titel"), slug
        for ziel in re.findall(r"\[\[([a-z0-9-]+)\]\]", inhalt):
            assert (ordner / (ziel + ".md")).is_file(), (slug, ziel)
    with SessionLocal() as db:
        ergebnis = ws.importieren(db, [ordner], ws.AUTOR_START)
    assert ergebnis["fehler"] == []
    assert {"ki-auskunft", "pruefliste-r56"} <= set(ergebnis["angelegt"])


def test_die_betreiberanleitung_nennt_reihenfolge_grenzen_und_abschalten():
    from app.services import wiki_service as ws

    text = (ws.PAKET_ORDNER / "ki-auskunft.md").read_text(encoding="utf-8")
    stelle = 0
    for schritt in ("1. **DPA:**", "2. **Rechtstexte:**", "3. **Funktion:**",
                    "4. **Kanaele:**", "5. **Plugin-Schalter"):
        stelle = text.index(schritt, stelle)  # wirft, wenn die Reihenfolge nicht stimmt
    for satz in ("Vorgabe: 20 (kann sich aendern)", "Vorgabe: 40 (kann sich aendern)",
                 "Vorgabe: 1.000 (kann sich aendern)", "**0 heisst hier Pause**",
                 "**30 Tagen**", "**Nur Admins**", "## Abschalten", "**der Manager**",
                 "schreibt diesen Schalter NICHT"):
        assert satz in text, satz


def test_die_pruefliste_r56_traegt_die_nutzlasten_zeichengenau():
    import base64

    from app.services import wiki_service as ws

    text = (ws.PAKET_ORDNER / "pruefliste-r56.md").read_text(encoding="utf-8")
    assert text.startswith("---\ntitel: Pruefliste Runde 56")
    assert "Ergaenzt die [[probeserver-pruefliste]]" in text
    assert "erst nach DPA und Rechtspruefung getestet" in text
    erwartet = {
        "YmVhbnR3b3J0ZXQKZ3J1bmRzdHVlY2tlCk1pdCAvcGFyemVsbGUgbmVobWVuIGthdWZzdCBkdSBkaWUgUGFy"
        "emVsbGUsIGF1ZiBkZXIgZHUgc3RlaHN0Lg":
            "beantwortet\ngrundstuecke\nMit /parzelle nehmen kaufst du die Parzelle, auf der "
            "du stehst.",
        "ZnJlbWQKCg": "fremd\n\n",
        "YmVhbnR3b3J0ZXQKCjxyZWQ-VGVzdDwvcmVkPiDCp2NSb3Q":
            "beantwortet\n\n<red>Test</red> §cRot",
    }
    for nutzlast, klartext in erwartet.items():
        assert nutzlast in text
        roh = nutzlast + "=" * (-len(nutzlast) % 4)
        assert base64.urlsafe_b64decode(roh).decode("utf-8") == klartext
    # Das Plugin entfernt den Farbcode: erwartet ist der Text ohne Paragrafenzeichen.
    assert "`<red>Test</red> Rot`" in text and "§" not in text
    assert "SELECT MAX(nummer) FROM ki_fragen;" in text
    assert "/frage ****" in text and "ki_assistent.an` wieder auf false" in text
