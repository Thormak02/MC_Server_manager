"""Schritt 7a [25.12.2026]: gesperrte CurseForge-Mods von Modrinth, sonst Liste und Startsperre."""
import hashlib
import json
from types import SimpleNamespace

import pytest

from app.services import modrinth_ersatz_service as m

INHALT = b"PK jar"
SHA1 = hashlib.sha1(INHALT).hexdigest()
SHA512 = hashlib.sha512(INHALT).hexdigest()
GESUCHT = m.Gesucht(projekt_id="11", datei_id="22", name="Tolle Mod", slug="tolle-mod",
                    fassung="Tolle Mod 4.3.2", datei="tollemod-1.21.1-neoforge-4.3.2.jar",
                    sha1=SHA1, groesse=len(INHALT), link="https://www.curseforge.com/x/files/22",
                    autoren=("Lena",))


def _version(nummer="1.21.1-4.3.2", name="anders.jar", sha1="f" * 40, vid="v1", mehr=()):
    return {"id": vid, "project_id": "P1", "version_number": nummer, "files": [
        *mehr, {"filename": name, "primary": True, "url": "https://cdn.modrinth.com/" + name,
                "hashes": {"sha1": sha1, "sha512": SHA512}}]}


@pytest.fixture
def modrinth(monkeypatch):
    """Ein Modrinth, dessen Antworten die Probe setzt."""
    stand = SimpleNamespace(summen={}, projekt=None, treffer=[], versionen=[], team=[], fragen=[])

    def lies(url, kopf=None):
        stand.fragen.append(url)
        if "/search?" in url:
            return {"hits": stand.treffer}
        if url.endswith("/members"):
            return stand.team
        if "/version?" in url:
            return stand.versionen
        if stand.projekt is None:
            raise ValueError("HTTP 404: Not Found")
        return stand.projekt

    monkeypatch.setattr(m.cs, "_modrinth_headers", lambda: {})
    monkeypatch.setattr(m.cs, "_request_json", lies)
    monkeypatch.setattr(m.cs, "find_modrinth_versions_by_hashes", lambda s: stand.summen)
    return stand


def _suche(g=GESUCHT):
    return m.suche(g, mc_version="1.21.1", loader="neoforge")


# ------------------------------------------------------------------ Suche

def test_dieselbe_datei_nimmt_genau_die_datei_mit_der_summe(modrinth):
    gleiche = {"filename": "zweite.jar", "url": "https://cdn.modrinth.com/zweite.jar",
               "hashes": {"sha1": SHA1, "sha512": SHA512}}
    modrinth.summen = {SHA1: _version(mehr=(gleiche,))}
    treffer = _suche()
    assert (treffer.art, treffer.datei) == ("gleich", "zweite.jar")


def test_gleicher_dateiname_im_gleichnamigen_projekt(modrinth):
    modrinth.projekt = {"id": "P1", "title": "Tolle Mod"}
    modrinth.versionen = [_version(name=GESUCHT.datei.upper())]
    assert _suche().art == "version"
    assert any("neoforge" in f and "1.21.1" in f for f in modrinth.fragen if "/version?" in f)


def test_gleiche_version_zaehlt_nur_vom_selben_autor(modrinth):
    modrinth.treffer = [{"project_id": "P1", "title": "Tolle Mod!"}]
    modrinth.versionen = [_version(), _version("1.21.1-4.3.1", vid="v0")]
    modrinth.team = [{"user": {"username": "jemand"}}]
    assert _suche() is None, "gleicher Name beweist nichts"
    modrinth.team = [{"user": {"username": "lena"}}]
    assert _suche().version_id == "v1"


@pytest.mark.parametrize("aendern", ["name", "version", "zwei"])
def test_was_nicht_sicher_passt_kommt_auf_die_liste(modrinth, aendern):
    modrinth.treffer = [{"project_id": "P1", "title": "Tolle Mod"}]
    modrinth.team = [{"user": {"username": "Lena"}}]
    modrinth.versionen = [_version()]
    if aendern == "name":
        modrinth.treffer[0]["title"] = "Tolle Mod Addon"
    elif aendern == "version":
        modrinth.versionen = [_version("4.3.3")]
    else:
        modrinth.versionen = [_version(), _version(vid="v2")]
    assert _suche() is None


def test_eine_stoerung_bei_modrinth_ist_kein_fehler(modrinth, monkeypatch):
    def kaputt(*a):
        raise ValueError("Netzwerkfehler: weg")

    monkeypatch.setattr(m.cs, "find_modrinth_versions_by_hashes", kaputt)
    assert _suche() is None


@pytest.mark.parametrize("text, kern", [
    ("1.21.1-neoforge-4.3.2", "4.3.2"), ("tollemod-neoforge-1.21.1-4.3.2.jar", "4.3.2"),
    ("4.3.2+1.21.1", "4.3.2"), ("v4.3.2", "4.3.2"), ("4.3.2-beta.1", "4.3.2-beta.1"),
    ("mod", ""), ("1.21.1", ""), ("2.0.1 mit 7.8.9", "")])
def test_versionsnummer_ohne_minecraft_und_loader(text, kern):
    # Zwei fremde Nummern sind mehrdeutig - lieber keine als die falsche.
    assert m._kern_version(text, "1.21.1") == kern


def test_eine_falsche_summe_laesst_nichts_liegen(tmp_path, monkeypatch):
    import io

    monkeypatch.setattr(m.cs, "_modrinth_headers", lambda: {})
    monkeypatch.setattr(m.cs, "_tls_context", lambda: None)
    monkeypatch.setattr(m.urllib.request, "urlopen", lambda *a, **k: io.BytesIO(INHALT))
    gut = m.Treffer("gleich", "P1", "v1", "1", "a.jar", "https://x/a.jar", SHA1, SHA512)
    m.lade(gut, tmp_path / "mods" / "a.jar")
    assert (tmp_path / "mods" / "a.jar").read_bytes() == INHALT
    schlecht = m.Treffer("gleich", "P1", "v1", "1", "b.jar", "https://x/b.jar", SHA1, "0" * 128)
    with pytest.raises(ValueError):
        m.lade(schlecht, tmp_path / "mods" / "b.jar")
    assert [p.name for p in (tmp_path / "mods").iterdir()] == ["a.jar"]


# ------------------------------------------------------------------ CurseForge sagt nein

def _curseforge(monkeypatch, *, url_fehler="HTTP 403: Forbidden", verteilen=False, client=False):
    from app.services import content_service as cs

    def lies(url, headers=None):
        if url.endswith("/download-url"):
            raise ValueError(url_fehler)
        if "/files/" in url:
            return {"data": {"id": 22, "fileName": GESUCHT.datei, "displayName": GESUCHT.fassung,
                             "fileLength": len(INHALT), "downloadUrl": None,
                             "hashes": [{"algo": 2, "value": "md5"}, {"algo": 1, "value": SHA1.upper()}],
                             "gameVersions": ["1.21.1", "NeoForge"] + (["Client"] if client else [])}}
        return {"data": {"id": 11, "name": "Tolle Mod", "slug": "tolle-mod", "classId": 6,
                         "allowModDistribution": verteilen, "authors": [{"name": "Lena"}],
                         "links": {"websiteUrl": "https://www.curseforge.com/x"}}}

    monkeypatch.setattr(cs, "_request_json", lies)
    monkeypatch.setattr(cs, "_curseforge_headers", lambda: {})


def _server(tmp_path, name="Pack"):
    from app.db.session import SessionLocal
    from app.models.server import Server

    ordner = tmp_path / name
    (ordner / "mods").mkdir(parents=True)
    with SessionLocal() as db:
        server = Server(name=name, slug=name.lower(), server_type="neoforge", mc_version="1.21.1",
                        base_path=str(ordner), start_command="java -version")
        db.add(server)
        db.commit()
        return server.id


def _import(monkeypatch, tmp_path, server_id, *, pflicht=True):
    """Das Pack mit einer Mod einspielen; Rueckgabe: das Ergebnis des Imports."""
    import zipfile

    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.schemas.modpack import ModpackImportEntry, ModpackPreviewSnapshot
    from app.services import modpack_service, modpack_update_service

    archiv = tmp_path / "pack.zip"
    with zipfile.ZipFile(archiv, "w") as z:
        z.writestr("overrides/config/a.txt", "x")
    monkeypatch.setattr(modpack_service, "_archive_file", lambda token: archiv)
    bild = ModpackPreviewSnapshot(
        token="t", source="curseforge", pack_format="curseforge", pack_name="Pack",
        override_roots=["overrides"], entries=[ModpackImportEntry(
            name="CurseForge Mod 11", path="mods/11", provider_name="curseforge",
            project_id="11", version_id="22", required=pflicht)])
    with SessionLocal() as db:
        return modpack_update_service.fuehre_aus(db, db.get(Server, server_id), bild, user_id=None,
                                                 notizen=[])


def test_der_import_nimmt_modrinth_und_sagt_es(client, tmp_path, monkeypatch, modrinth):
    from app.db.session import SessionLocal
    from app.services import fehlende_service

    nummer = _server(tmp_path)
    modrinth.summen = {SHA1: _version(name=GESUCHT.datei, sha1=SHA1)}
    _curseforge(monkeypatch)
    monkeypatch.setattr(m, "lade", lambda t, ziel: ziel.write_bytes(INHALT))
    ergebnis = _import(monkeypatch, tmp_path, nummer)
    assert ergebnis.installed_count == 1 and "Tolle Mod kam von Modrinth" in " ".join(ergebnis.notes)
    assert (tmp_path / "Pack/mods" / GESUCHT.datei).read_bytes() == INHALT
    with SessionLocal() as db:
        assert [z.weg for z in fehlende_service.alle(db, nummer)] == ["gleich"]
        assert fehlende_service.offene(db, nummer) == []
    # Sie gehoert zum Pack - das naechste Update raeumt sie weg, kein zweites Jar bleibt.
    bestand = json.loads((tmp_path / "Pack/.modpack-manifest.json").read_text(encoding="utf-8"))
    assert "mods/" + GESUCHT.datei in bestand["dateien"]


@pytest.mark.parametrize("fehler", ["HTTP 403: Forbidden", "HTTP 404: Not Found"])
def test_ohne_ersatz_bricht_der_import_nicht_ab_sondern_listet(client, tmp_path, monkeypatch,
                                                               modrinth, fehler):
    from app.db.session import SessionLocal
    from app.services import fehlende_service

    nummer = _server(tmp_path)
    _curseforge(monkeypatch, url_fehler=fehler, verteilen=True)
    ergebnis = _import(monkeypatch, tmp_path, nummer)
    assert "Tolle Mod (Tolle Mod 4.3.2)" in " ".join(ergebnis.warnings)
    assert "nicht_wie_verlangt" not in ergebnis.model_dump()
    with SessionLocal() as db:
        z = fehlende_service.offene(db, nummer)[0]
        assert (z.name, z.datei, z.sha1, z.link) == (
            "Tolle Mod", GESUCHT.datei, SHA1, "https://www.curseforge.com/x/files/22")


def test_reine_client_mods_kommen_nicht_auf_die_liste(client, tmp_path, monkeypatch, modrinth):
    from app.services import content_service as cs

    _curseforge(monkeypatch, client=True)
    with pytest.raises(ValueError) as fehler:
        cs.install_curseforge(None, SimpleNamespace(id=1), 11, 22, "mod", None,
                              resolve_dependencies=False, enforce_compatibility=False)
    assert not isinstance(fehler.value, cs.CurseforgeNichtLadbar)


# ------------------------------------------------------------------ Startsperre und Hochladen

@pytest.fixture
def gesperrt(client, tmp_path, monkeypatch, modrinth):
    nummer = _server(tmp_path)
    _curseforge(monkeypatch)
    _import(monkeypatch, tmp_path, nummer)
    antwort = client.post("/login", data={"username": "admin", "password": "admin123!"},
                          follow_redirects=False)
    assert antwort.status_code == 303
    return SimpleNamespace(id=nummer, mods=tmp_path / "Pack/mods", basis=tmp_path / "Pack",
                           client=client)


def _start(nummer, user_id=None):
    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.services import process_service

    with SessionLocal() as db:
        server = db.get(Server, nummer)
        ergebnis = process_service.start_server(db, server, user_id)
        return ergebnis, server.status


def test_jeder_start_wartet_auch_ein_automatischer(gesperrt):
    for user_id in (None, 1):
        (ok, satz), status = _start(gesperrt.id, user_id)
        assert ok is False and "Tolle Mod" in satz and status == "stopped"


def test_die_seite_zeigt_mod_version_datei_und_link(gesperrt):
    for pfad in ("", "/content"):
        seite = gesperrt.client.get(f"/servers/{gesperrt.id}{pfad}").text
        for teil in ("Eine Mod fehlt noch", "Tolle Mod 4.3.2", GESUCHT.datei,
                     "https://www.curseforge.com/x/files/22", "Trotzdem starten"):
            assert teil in seite, (pfad, teil)


def _lade_hoch(g, name, inhalt, **mehr):
    return g.client.put(f"/api/servers/{g.id}/fehlende/datei", params={"name": name, **mehr},
                        content=inhalt)


def test_die_richtige_datei_wird_erkannt_auch_mit_browsernamen(gesperrt):
    antwort = _lade_hoch(gesperrt, "tollemod-1.21.1-neoforge-4.3.2 (1).jar", INHALT)
    assert antwort.status_code == 200 and antwort.json()["offen"] == 0
    assert [p.name for p in gesperrt.mods.iterdir()] == [GESUCHT.datei]
    bestand = json.loads((gesperrt.basis / ".modpack-manifest.json").read_text(encoding="utf-8"))
    assert "mods/" + GESUCHT.datei in bestand["dateien"]
    assert "Tolle Mod" not in _start(gesperrt.id)[0][1]


def test_eine_andere_fassung_nur_auf_ausdruecklichen_wunsch(gesperrt):
    antwort = _lade_hoch(gesperrt, GESUCHT.datei, b"andere")
    assert antwort.status_code == 409 and antwort.json()["andere_fassung"] is True
    assert list(gesperrt.mods.iterdir()) == []
    assert _lade_hoch(gesperrt, GESUCHT.datei, b"andere", trotzdem="true").status_code == 200


@pytest.mark.parametrize("name, inhalt, code", [
    ("fremd.jar", b"x", 409), ("../ops.json", b"x", 400), ("../../fremd.jar", b"x", 409),
    (GESUCHT.datei, b"", 400)])
def test_was_nicht_auf_der_liste_steht_bleibt_draussen(gesperrt, name, inhalt, code):
    assert _lade_hoch(gesperrt, name, inhalt).status_code == code
    assert list(gesperrt.mods.iterdir()) == []
    assert not (gesperrt.basis / "fremd.jar").exists()


def test_von_hand_in_den_ordner_gelegt_zaehlt_auch(gesperrt):
    (gesperrt.mods / "irgendwie.jar").write_bytes(INHALT)
    assert "Tolle Mod" not in _start(gesperrt.id)[0][1]
    assert "Mods vollständig" in gesperrt.client.get(f"/servers/{gesperrt.id}").text


def test_trotzdem_starten_hebt_die_sperre_auf_und_behaelt_die_liste(gesperrt, monkeypatch):
    from app.api.routers import fehlende

    gestartet = []
    monkeypatch.setattr(fehlende, "start_server",
                        lambda db, server, user: (gestartet.append(server.id), (True, "läuft"))[1])
    gesperrt.client.post(f"/servers/{gesperrt.id}/fehlende/freigeben")
    assert gestartet == [gesperrt.id]
    assert "Tolle Mod" not in _start(gesperrt.id)[0][1]
    seite = gesperrt.client.get(f"/servers/{gesperrt.id}").text
    assert "Eine Mod fehlt noch" in seite and "Trotzdem starten" not in seite


def test_bei_laufendem_server_wird_nichts_abgelegt(gesperrt, monkeypatch):
    from app.services import process_service

    monkeypatch.setattr(process_service, "is_running", lambda nummer: True)
    assert _lade_hoch(gesperrt, GESUCHT.datei, INHALT).status_code == 409
    assert list(gesperrt.mods.iterdir()) == []


def test_ohne_dateirecht_geht_nichts(gesperrt):
    from app.core.security import hash_password
    from app.db.session import SessionLocal
    from app.models.server_permission import ServerPermission
    from app.models.user import User

    with SessionLocal() as db:
        user = User(username="gast", password_hash=hash_password("Passwort12!"), role="moderator")
        db.add(user)
        db.commit()
        db.add(ServerPermission(user_id=user.id, server_id=gesperrt.id, can_view=True))
        db.commit()
    c = gesperrt.client
    c.post("/logout")
    assert _lade_hoch(gesperrt, GESUCHT.datei, INHALT).status_code == 401
    c.post("/login", data={"username": "gast", "password": "Passwort12!"})
    assert _lade_hoch(gesperrt, GESUCHT.datei, INHALT).status_code == 403
    for weg in ("erneut", "freigeben"):
        assert c.post(f"/servers/{gesperrt.id}/fehlende/{weg}").status_code == 403
    seite = c.get(f"/servers/{gesperrt.id}").text
    assert "Eine Mod fehlt noch" in seite and "Dateien auswählen" not in seite


def test_noch_einmal_versuchen_nimmt_was_inzwischen_geht(gesperrt, monkeypatch, modrinth):
    modrinth.summen = {SHA1: _version(name=GESUCHT.datei, sha1=SHA1)}
    monkeypatch.setattr(m, "lade", lambda t, ziel: ziel.write_bytes(INHALT))
    seite = gesperrt.client.post(f"/servers/{gesperrt.id}/fehlende/erneut").text
    assert "Alles da" in seite and "genau dieselbe Datei" in seite


def test_mit_dem_server_verschwindet_seine_liste(gesperrt):
    from app.db.session import SessionLocal
    from app.services import fehlende_service

    gesperrt.client.post(f"/servers/{gesperrt.id}/delete",
                         data={"confirm_delete": "true", "confirm_name": "Pack"})
    with SessionLocal() as db:
        assert fehlende_service.alle(db, gesperrt.id) == []
