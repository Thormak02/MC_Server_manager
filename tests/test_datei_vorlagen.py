"""Datei-Vorlagen: Templates fuer server.properties und weitere Konfigurationsdateien."""

import re
from pathlib import Path
from types import SimpleNamespace

import pytest

from app.services import datei_vorlage_service as dv


def _login_admin(client):
    response = client.post(
        "/login",
        data={"username": "admin", "password": "admin123!"},
        follow_redirects=False,
    )
    assert response.status_code == 303


# ------------------------------------------------------------------ Dienst


@pytest.mark.parametrize("pfad", [
    "../server.properties", "/etc/x.yml", "C:/x.yml", "world/level.dat",
    "user_jvm_args.txt", "eula.txt", "config//x.yml", "", "start.bat",
])
def test_pfad_wird_abgelehnt(pfad):
    with pytest.raises(dv.DateiVorlageFehler):
        dv.normalisiere_pfad(pfad)


def test_pfad_wird_normalisiert():
    assert dv.normalisiere_pfad(" .\\config\\paper-global.yml ") == "config/paper-global.yml"


def test_doppelte_datei_wird_abgelehnt():
    with pytest.raises(dv.DateiVorlageFehler):
        dv.pruefe_eintraege([("spigot.yml", "a: 1"), ("SPIGOT.yml", "a: 2")])


def test_leerer_inhalt_gehoert_nicht_zur_vorlage():
    assert dv.pruefe_eintraege([("spigot.yml", "  \n"), ("", "")]) == {}


def _server(tmp_path: Path):
    return SimpleNamespace(base_path=str(tmp_path), status="stopped")


def test_properties_werden_zusammengefuehrt_und_geschuetzte_bleiben(tmp_path):
    datei = tmp_path / "server.properties"
    datei.write_bytes(
        b"#Minecraft server properties\r\nserver-port=25570\r\nlevel-name=welt\r\n"
        b"level-seed=123\r\nmax-players=10\r\n")
    vorlage = {"server.properties": "max-players=30\nserver-port=1\nlevel-name=x\n"
                                    "level-seed=9\nmotd=Hallo Welt\n"}
    plan = dv.plane(_server(tmp_path), vorlage)
    assert plan[0]["status"] == "aenderung"
    assert {a["schluessel"] for a in plan[0]["aenderungen"]} == {"max-players", "motd"}
    assert set(plan[0]["uebersprungen"]) == {"server-port", "level-name", "level-seed"}

    geschrieben, warnungen = dv.wende_an(_server(tmp_path), vorlage,
                                         erwarteter_stand=dv.stand_von(plan))
    assert geschrieben == ["server.properties"] and warnungen == []
    text = datei.read_text(encoding="utf-8")
    assert text.startswith("#Minecraft server properties")
    werte = dv.properties_paare(text)
    assert werte["server-port"] == "25570"
    assert werte["level-name"] == "welt"
    assert werte["level-seed"] == "123"
    assert werte["max-players"] == "30"
    assert werte["motd"] == "Hallo Welt"
    # Zweiter Lauf: nichts mehr zu tun.
    assert dv.plane(_server(tmp_path), vorlage)[0]["status"] == "gleich"


def test_andere_datei_wird_ganz_ersetzt_mit_diff_und_crlf(tmp_path):
    datei = tmp_path / "spigot.yml"
    datei.write_bytes(b"settings:\r\n  debug: false\r\n")
    vorlage = {"spigot.yml": "settings:\n  debug: true\n"}
    plan = dv.plane(_server(tmp_path), vorlage)
    assert plan[0]["art"] == "ganz" and plan[0]["status"] == "aenderung"
    assert any(z.startswith("+  debug: true") for z in plan[0]["diff"])
    dv.wende_an(_server(tmp_path), vorlage, erwarteter_stand=dv.stand_von(plan))
    assert datei.read_bytes() == b"settings:\r\n  debug: true\r\n"


def test_neue_datei_in_unterordner(tmp_path):
    vorlage = {"config/paper-global.yml": "proxies:\n  velocity:\n    enabled: true\n"}
    plan = dv.plane(_server(tmp_path), vorlage)
    assert plan[0]["status"] == "neu"
    dv.wende_an(_server(tmp_path), vorlage)
    assert (tmp_path / "config" / "paper-global.yml").read_text().startswith("proxies:")


def test_geaenderte_datei_seit_vorschau_wird_nicht_ueberschrieben(tmp_path):
    datei = tmp_path / "spigot.yml"
    datei.write_text("a: 1\n")
    vorlage = {"spigot.yml": "a: 2\n"}
    stand = dv.stand_von(dv.plane(_server(tmp_path), vorlage))
    datei.write_text("a: 3\n")
    with pytest.raises(dv.DateiVorlageFehler):
        dv.wende_an(_server(tmp_path), vorlage, erwarteter_stand=stand)
    assert datei.read_text() == "a: 3\n"


def test_auswahl_schreibt_nur_markierte_dateien(tmp_path):
    vorlage = {"server.properties": "motd=x\n", "spigot.yml": "a: 1\n"}
    geschrieben, _ = dv.wende_an(_server(tmp_path), vorlage, auswahl={"spigot.yml"})
    assert geschrieben == ["spigot.yml"]
    assert not (tmp_path / "server.properties").exists()


def test_altes_json_feld_wird_zu_properties():
    text = dv.properties_aus_json('{"max-players": 20, "pvp": false}')
    assert dv.properties_paare(text) == {"max-players": "20", "pvp": "false"}


# ------------------------------------------------------------------ Oberflaeche


def _template_anlegen(client, name="Vanilla-Std", server_type="vanilla", is_default=True,
                      properties="max-players=33\nserver-port=1\n",
                      weitere=(("spigot.yml", "settings:\n  debug: false\n"),)):
    daten = {
        "name": name,
        "server_type": server_type,
        "mc_version": "1.20.1",
        "memory_min_mb": "1024",
        "memory_max_mb": "2048",
        "datei_properties": properties,
        "datei_pfad": [p for p, _ in weitere] + [""],
        "datei_inhalt": [i for _, i in weitere] + [""],
    }
    if is_default:
        daten["is_default"] = "1"
    response = client.post("/templates", data=daten, follow_redirects=False)
    assert response.status_code == 303
    from app.db.session import SessionLocal
    from app.services import template_service

    with SessionLocal() as db:
        return next(t.id for t in template_service.list_templates(db) if t.name == name)


def _server_erstellen(client, ziel: Path, template_id: str = "", port: str = "25591"):
    response = client.post(
        "/servers/create",
        data={
            "name": ziel.name,
            "server_type": "vanilla",
            "mc_version": "1.20.1",
            "target_path": str(ziel),
            "memory_min_mb": "1024",
            "memory_max_mb": "2048",
            "port": port,
            "template_id": template_id,
        },
        follow_redirects=False,
    )
    assert response.status_code == 303
    return int(response.headers["location"].rstrip("/").split("/")[-1])


def test_standardvorlage_wird_beim_erstellen_angewendet(client, tmp_path):
    _login_admin(client)
    tid = _template_anlegen(client)
    seite = client.get("/templates")
    assert "server.properties, spigot.yml" in seite.text

    ziel = tmp_path / "mit_vorlage"
    _server_erstellen(client, ziel)
    werte = dv.properties_paare((ziel / "server.properties").read_text(encoding="utf-8"))
    assert werte["max-players"] == "33"
    assert werte["server-port"] == "25591"          # Port bleibt serverspezifisch
    assert (ziel / "spigot.yml").read_text() == "settings:\n  debug: false\n"

    ohne = tmp_path / "ohne_vorlage"
    _server_erstellen(client, ohne, template_id="none", port="25592")
    assert "max-players" not in (ohne / "server.properties").read_text(encoding="utf-8")
    assert not (ohne / "spigot.yml").exists()

    bearbeiten = client.get(f"/templates/{tid}")
    assert "max-players=33" in bearbeiten.text and "spigot.yml" in bearbeiten.text


def test_vorlage_an_bestehendem_server_nur_mit_bestaetigung(client, tmp_path):
    _login_admin(client)
    ziel = tmp_path / "bestand"
    sid = _server_erstellen(client, ziel, template_id="none", port="25593")
    tid = _template_anlegen(client, name="Spaeter", is_default=False,
                            properties="max-players=44\nlevel-name=fremd\n")

    vorschau = client.get(f"/servers/{sid}/vorlage", params={"template_id": tid})
    assert vorschau.status_code == 200
    assert "max-players" in vorschau.text and "44" in vorschau.text
    assert "level-name" in vorschau.text   # als "nicht uebernommen" gelistet
    stand = re.search(r'name="stand" value="([^"]+)"', vorschau.text).group(1)

    # Ohne Haekchen: nichts geschrieben.
    client.post(f"/servers/{sid}/vorlage", data={
        "template_id": str(tid), "stand": stand,
        "dateien": ["server.properties", "spigot.yml"]}, follow_redirects=False)
    assert "max-players=44" not in (ziel / "server.properties").read_text(encoding="utf-8")
    assert not (ziel / "spigot.yml").exists()

    antwort = client.post(f"/servers/{sid}/vorlage", data={
        "template_id": str(tid), "stand": stand, "bestaetigt": "1",
        "dateien": ["server.properties", "spigot.yml"]}, follow_redirects=False)
    assert antwort.status_code == 303
    werte = dv.properties_paare((ziel / "server.properties").read_text(encoding="utf-8"))
    assert werte["max-players"] == "44"
    assert werte.get("level-name") != "fremd"
    assert (ziel / "spigot.yml").exists()

    from sqlalchemy import select

    from app.db.session import SessionLocal
    from app.models.audit_log import AuditLog

    with SessionLocal() as db:
        aktionen = [a.action for a in db.scalars(select(AuditLog).where(AuditLog.server_id == sid))]
    assert "server.template_files_apply" in aktionen

    # Alter Stand nach der Aenderung: abgelehnt, nichts geschrieben.
    (ziel / "spigot.yml").write_text("settings: {}\n")
    client.post(f"/servers/{sid}/vorlage", data={
        "template_id": str(tid), "stand": stand, "bestaetigt": "1",
        "dateien": ["spigot.yml"]}, follow_redirects=False)
    assert (ziel / "spigot.yml").read_text() == "settings: {}\n"


def test_template_loeschen_entfernt_datei_vorlagen(client):
    _login_admin(client)
    tid = _template_anlegen(client, name="Weg", is_default=False)
    from app.db.session import SessionLocal

    with SessionLocal() as db:
        assert dv.dateien_von(db, tid)
    client.post(f"/templates/{tid}/delete", follow_redirects=False)
    with SessionLocal() as db:
        assert dv.dateien_von(db, tid) == []


def test_ungueltiger_pfad_speichert_kein_template(client):
    _login_admin(client)
    client.post("/templates", data={
        "name": "Kaputt", "server_type": "vanilla", "mc_version": "1.20.1",
        "datei_properties": "", "datei_pfad": ["../boese.yml"], "datei_inhalt": ["a: 1"],
    }, follow_redirects=False)
    from app.db.session import SessionLocal
    from app.services import template_service

    with SessionLocal() as db:
        assert all(t.name != "Kaputt" for t in template_service.list_templates(db))


def test_standardvorlage_vergibt_freien_port_aus_ihrem_bereich(client, tmp_path):
    _login_admin(client)
    client.post("/templates", data={
        "name": "Bereich", "server_type": "vanilla", "mc_version": "1.20.1",
        "port_min": "25611", "port_max": "25613", "is_default": "1",
    }, follow_redirects=False)
    from app.db.session import SessionLocal
    from app.models.server import Server

    erster = _server_erstellen(client, tmp_path / "p1", port="")
    zweiter = _server_erstellen(client, tmp_path / "p2", port="")
    with SessionLocal() as db:
        ports = {db.get(Server, erster).port, db.get(Server, zweiter).port}
    assert len(ports) == 2 and ports <= {25611, 25612, 25613}


# ------------------------------------------------------------------ Behebung (Pruefer)


def test_netz_und_weltschluessel_kommen_nie_aus_der_vorlage(tmp_path):
    """Dieselbe Regel wie transfer_service.EIGENE_PROPERTIES - keine engere eigene Liste."""
    from app.services import transfer_service

    for schluessel in ("online-mode", "prevent-proxy-connections", "enforce-secure-profile",
                       "enable-rcon", "level-type", "generator-settings", "white-list",
                       "enforce-whitelist"):
        assert schluessel in dv.GESCHUETZTE_SCHLUESSEL
    assert dv.GESCHUETZTE_SCHLUESSEL == transfer_service.EIGENE_PROPERTIES - dv.VORLAGE_ERLAUBT

    datei = tmp_path / "server.properties"
    datei.write_bytes(b"online-mode=true\nwhite-list=true\nlevel-type=normal\n")
    vorlage = {"server.properties": "online-mode=false\nwhite-list=false\n"
                                    "level-type=flat\nmax-players=30\n"}
    plan = dv.plane(_server(tmp_path), vorlage)
    assert set(plan[0]["uebersprungen"]) == {"online-mode", "white-list", "level-type"}
    dv.wende_an(_server(tmp_path), vorlage, erwarteter_stand=dv.stand_von(plan))
    werte = dv.properties_paare(datei.read_text(encoding="utf-8"))
    assert werte["online-mode"] == "true"
    assert werte["white-list"] == "true"
    assert werte["max-players"] == "30"


@pytest.mark.parametrize("pfad, inhalt", [
    ("spigot.yml", "settings:\n  bungeecord: true\n"),
    ("config/paper-global.yml", "proxies:\n  velocity:\n    secret: geheim\n"),
])
def test_netzwerk_yaml_in_vorlage_wird_abgelehnt(pfad, inhalt):
    with pytest.raises(dv.DateiVorlageFehler, match="Netzwerk"):
        dv.pruefe_eintraege([(pfad, inhalt)])
    # Andere Stellen derselben Datei bleiben erlaubt.
    assert dv.pruefe_eintraege([("spigot.yml", "settings:\n  debug: true\n")])


def test_netzwerk_yaml_speichert_kein_template(client):
    _login_admin(client)
    response = client.post("/templates", data={
        "name": "Netz", "server_type": "spigot", "mc_version": "1.20.1",
        "datei_pfad": ["spigot.yml"], "datei_inhalt": ["settings:\n  bungeecord: true\n"],
    }, follow_redirects=False)
    assert response.status_code == 303
    from app.db.session import SessionLocal
    from app.services import template_service

    with SessionLocal() as db:
        assert all(t.name != "Netz" for t in template_service.list_templates(db))


def _template_mit_java(version: str, port_min: int | None = None) -> tuple[int, int]:
    from app.db.session import SessionLocal
    from app.models.java_profile import JavaProfile
    from app.services import template_service

    with SessionLocal() as db:
        profil = JavaProfile(name=f"Java17-{version}", java_path="java17", version_label="17")
        db.add(profil)
        db.commit()
        tpl = template_service.create_template(db, {
            "name": f"Fabric-Std-{version}", "server_type": "fabric", "mc_version": version,
            "loader_version": "0.15.0", "java_profile_id": profil.id,
            "memory_min_mb": 1024, "memory_max_mb": 2048, "port_min": port_min,
            "port_max": (port_min + 2) if port_min else None,
            "start_parameters": "-XX:+AlteFlagge", "is_default": True,
        })
        return tpl.id, profil.id


def _payload_abfangen(monkeypatch, client, **felder):
    from app.api.routers import provisioning as router

    gesehen = {}

    def fake(db, payload):
        gesehen["payload"] = payload
        raise RuntimeError("abgefangen")

    monkeypatch.setattr(router.provisioning_service, "create_server_instance", fake)
    daten = {"name": "probe", "server_type": "fabric", "mc_version": "1.21.4",
             "memory_min_mb": "1024", "memory_max_mb": "2048", "template_id": ""}
    daten.update(felder)
    client.post("/servers/create", data=daten, follow_redirects=False)
    return gesehen["payload"]


def test_implizite_standardvorlage_nimmt_loader_und_java_nur_bei_gleicher_version(
        client, monkeypatch):
    _login_admin(client)
    _tid, profil_id = _template_mit_java("1.20.1")

    andere = _payload_abfangen(monkeypatch, client, mc_version="1.21.4")
    assert andere.loader_version is None
    assert andere.java_profile_id is None          # choose_best_java_profile entscheidet
    assert andere.start_parameters is None

    gleiche = _payload_abfangen(monkeypatch, client, mc_version="1.20.1")
    assert gleiche.loader_version == "0.15.0"
    assert gleiche.java_profile_id == profil_id
    assert gleiche.start_parameters == "-XX:+AlteFlagge"


def test_ausdrueckliches_template_bleibt_unveraendert(client, monkeypatch):
    _login_admin(client)
    tid, profil_id = _template_mit_java("1.20.2")
    payload = _payload_abfangen(monkeypatch, client, mc_version="1.21.4", template_id=str(tid))
    assert payload.loader_version == "0.15.0" and payload.java_profile_id == profil_id


def test_port_min_aus_dem_formular_weicht_auf_freien_port_aus(client, monkeypatch):
    _login_admin(client)
    from app.services import port_service

    tid, _ = _template_mit_java("1.20.3", port_min=25621)
    monkeypatch.setattr(port_service, "used_server_ports", lambda db: {25621})
    monkeypatch.setattr(port_service, "is_port_free", lambda port: True)
    payload = _payload_abfangen(monkeypatch, client, mc_version="1.20.3",
                                template_id=str(tid), port="25621")
    assert payload.port == 25622
    # Ein anderer ausdruecklicher Port bleibt, wie er ist.
    payload = _payload_abfangen(monkeypatch, client, mc_version="1.20.3",
                                template_id=str(tid), port="25700")
    assert payload.port == 25700


def test_formular_traegt_port_nicht_ein_und_kein_template_setzt_nichts_zurueck():
    quelle = (Path(__file__).resolve().parents[1] / "app" / "web" / "templates"
              / "server_create.html").read_text(encoding="utf-8")
    funktion = quelle[quelle.index("async function applyTemplate()"):]
    funktion = funktion[:funktion.index("\n    }\n")]
    assert 'option.value === "none") return;' in funktion
    assert "portInput.value" not in funktion
    assert "zeigePortBereich" in quelle


def test_hilfetext_nennt_modpack_und_lobby_als_ausnahme(client):
    _login_admin(client)
    seite = client.get("/templates")
    assert "Ausgenommen: Modpack- und Lobby-Server" in seite.text
