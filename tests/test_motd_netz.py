"""MOTD-Editor, zweiter Teil: Netzwerk-MOTD, Velocity, Hex-Faehigkeit, Kodierung.

* Velocity liest seine MOTD nur als MiniMessage (so steht es in der Vorlage im Jar) -
  der Editor schreibt Paragraf-Codes, also wird beim Schreiben der velocity.toml
  uebersetzt, mit Minecrafts Regeln (Farbe setzt Formate zurueck).
* Die Netzwerk-MOTD bekommt denselben Editor wie ein Server: zwei Zeilen, keine fremden
  Zeilentrenner, das alte Einzelfeld funktioniert weiter.
* Die MOTD steht in server.properties immer als ``\\u00a7``: aeltere Server lesen die
  Datei als ISO-8859-1 und machten aus rohem UTF-8 ein "Â§".
"""

import pytest

from app.services.motd_service import legacy_zu_minimessage, motd_hex_moeglich

P = "§"


# ------------------------------------------------------------ MiniMessage

@pytest.mark.parametrize("roh,erwartet", [
    ("Willkommen", "Willkommen"),
    # Ohne Paragraf bleibt alles stehen - auch selbst eingetragene MiniMessage.
    ("<gold>Netz</gold>", "<gold>Netz</gold>"),
    (f"{P}6Netzwerk {P}7| Lobby", "<gold>Netzwerk <gray>| Lobby"),
    (f"{P}lFett{P}cRot", "<bold>Fett<reset><red>Rot"),
    (f"{P}cRot{P}lFett{P}rNormal", "<red>Rot<bold>Fett<reset>Normal"),
    (f"{P}x{P}1{P}2{P}A{P}b{P}3{P}4Hex", "<#12ab34>Hex"),
    (f"{P}kXX{P}nU{P}mD{P}oK", "<obfuscated>XX<underlined>U<strikethrough>D<italic>K"),
    # Unbekannter Code und haengender Paragraf verschwinden wie im Spiel.
    (f"A{P}zB{P}", "AB"),
    # Grossbuchstaben sind dieselben Codes.
    (f"{P}AGruen", "<green>Gruen"),
    # Text mit "<" darf keinen Tag oeffnen, sobald uebersetzt wird.
    (f"{P}a<3 {P}bund \\ ok", "<green>\\<3 <aqua>und \\\\ ok"),
    (f"{P}aOben\n{P}bUnten", "<green>Oben\n<aqua>Unten"),
])
def test_legacy_zu_minimessage(roh, erwartet):
    assert legacy_zu_minimessage(roh) == erwartet


def test_velocity_toml_bekommt_minimessage():
    from app.services.proxy_service import render_velocity_toml

    toml = render_velocity_toml(
        {"bind_port": 25577, "domain": "", "motd": f"{P}6Netz\n{P}7zweite",
         "max_players": 10, "config_version": "2.8", "ping_passthrough_abschnitt": False},
        [], None)
    zeile = next(z for z in toml.splitlines() if z.startswith("motd"))
    assert zeile == 'motd = "<gold>Netz\\n<gray>zweite"'
    assert P not in toml


# ------------------------------------------------------------ Hex-Faehigkeit

@pytest.mark.parametrize("typ,version,erwartet", [
    ("paper", "1.21.4", True),
    ("Paper", "26.3", True),
    ("purpur", "1.16.5", True),
    ("folia", "", True),
    ("paper", "1.12.2", False),
    ("paper", "1.8.8", False),
    ("vanilla", "1.21.4", False),
    ("spigot", "1.21.4", False),
    ("fabric", "1.21.4", False),
    ("neoforge", "1.21.1", False),
    (None, None, False),
])
def test_hex_nur_wo_der_server_ihn_umsetzt(typ, version, erwartet):
    assert motd_hex_moeglich(typ, version) is erwartet


# ------------------------------------------------------------ Kodierung

def test_motd_steht_als_unicode_flucht_in_der_datei(tmp_path):
    from app.services import properties_service as PS

    pfad = tmp_path / "server.properties"
    pfad.write_text("level-name=welt\nmotd=Alt\n", encoding="utf-8")

    assert PS.schreibe_wert(pfad, "motd", f"{P}cGrün\n{P}7Zeile") is None

    roh = pfad.read_bytes()
    assert b"motd=\\u00a7cGr\\u00fcn\\n\\u00a77Zeile" in roh
    assert roh.isascii(), "die MOTD-Zeile darf kein rohes Nicht-ASCII enthalten"
    assert PS.lies_wert(pfad, "motd") == f"{P}cGrün\n{P}7Zeile"


def test_andere_schluessel_bleiben_utf8(tmp_path):
    from app.services import properties_service as PS

    pfad = tmp_path / "server.properties"
    pfad.write_text("level-name=welt\n", encoding="utf-8")
    PS.schreibe_wert(pfad, "resource-pack-prompt", "Bitte bestätigen")
    assert "Bitte bestätigen" in pfad.read_text(encoding="utf-8")


def test_emoji_in_der_motd_als_surrogatpaar(tmp_path):
    """Zeichen ausserhalb der BMP brauchen ZWEI \\uXXXX - fuenf Hex-Ziffern liest Java
    als ein BMP-Zeichen plus eine lose Ziffer (aus dem Feuer wurde "ὒ5")."""
    from app.services import properties_service as PS

    pfad = tmp_path / "server.properties"
    pfad.write_text("level-name=welt\nmotd=Alt\n", encoding="utf-8")
    motd = f"Hallo \U0001F525 {P}aGruen"

    assert PS.schreibe_wert(pfad, "motd", motd) is None
    roh = pfad.read_bytes()
    assert b"motd=Hallo \\ud83d\\udd25 \\u00a7aGruen" in roh
    assert roh.isascii()
    assert PS.lies_wert(pfad, "motd") == motd

    # Erneutes Speichern schreibt nichts fort.
    assert PS.schreibe_wert(pfad, "motd", PS.lies_wert(pfad, "motd")) is None
    assert PS.lies_wert(pfad, "motd") == motd

    # So schreibt es Javas Properties.store selbst (Grossbuchstaben) - auch das gilt.
    pfad.write_text("motd=\\uD83D\\uDD25 Feuer\n", encoding="utf-8")
    assert PS.lies_wert(pfad, "motd") == "\U0001F525 Feuer"


# ------------------------------------------------------------ Netzwerk-MOTD

def _login(client):
    antwort = client.post("/login", data={"username": "admin", "password": "admin123!"},
                          follow_redirects=False)
    assert antwort.status_code == 303


@pytest.fixture
def ohne_abgleich(monkeypatch):
    """Das Speichern gleicht Hub, ViaProxy und Gateway ab - in der Probe nichts starten."""
    from app.services import gateway_service, hub_lobby_service, viaproxy_service

    monkeypatch.setattr(hub_lobby_service, "reconcile_hub_lobby", lambda *a, **k: None)
    monkeypatch.setattr(viaproxy_service, "reconcile_viaproxy", lambda *a, **k: None)
    monkeypatch.setattr(gateway_service, "reconcile_gateway", lambda *a, **k: None)


def _netz_motd():
    import app.db.session as dbs
    from app.services import app_setting_service as A

    with dbs.SessionLocal() as db:
        return A.get_hub_motd(db)


def test_netz_editor_speichert_zwei_zeilen(client, ohne_abgleich):
    _login(client)
    antwort = client.post("/settings/universal-lobby", data={
        "hub_motd_zeile1": f"{P}6Netz", "hub_motd_zeile2": f"{P}7Zweite Zeile",
    }, follow_redirects=False)
    assert antwort.status_code == 303
    # Fremder Zeilentrenner wird zum Leerzeichen - wie beim Server-Editor.
    assert _netz_motd() == f"{P}6Netz\n{P}7Zweite Zeile"

    seite = client.get("/settings")
    assert seite.status_code == 200
    assert 'id="motd-editor"' in seite.text
    assert 'data-hex="nein"' in seite.text
    assert f'value="{P}6Netz"' in seite.text
    assert "js/motd.js" in seite.text


def test_altes_einzelfeld_gilt_weiter(client, ohne_abgleich):
    _login(client)
    client.post("/settings/universal-lobby", data={"hub_motd": "Nur eine Zeile"},
                follow_redirects=False)
    assert _netz_motd() == "Nur eine Zeile"


def test_server_editor_hex_nach_typ_und_version(client, tmp_path):
    import re

    _login(client)
    ordner = tmp_path / "alt-paper"
    ordner.mkdir()
    (ordner / "start.bat").write_text("@echo off\n", encoding="utf-8")
    (ordner / "server.properties").write_text("motd=Alt\nserver-port=25631\n",
                                              encoding="utf-8")
    antwort = client.post("/servers/import/confirm", data={
        "name": "Alt Paper", "base_path": str(ordner), "server_type": "paper",
        "mc_version": "1.12.2", "start_mode": "bat",
        "start_bat_path": str(ordner / "start.bat"), "start_command": "",
    }, follow_redirects=False)
    server_id = int(re.search(r"/servers/(\d+)", antwort.headers["location"]).group(1))

    seite = client.get(f"/servers/{server_id}")
    assert 'data-hex="nein"' in seite.text
