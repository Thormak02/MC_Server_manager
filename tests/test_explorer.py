"""Der Datei-Explorer: jede neue Tuer zu ops.json, server.properties, Geheimnis und Ablage."""
import io
import json
import os
import subprocess
import sys
import time
import zipfile
from datetime import datetime, timedelta, timezone
from pathlib import Path
from types import SimpleNamespace

import pytest

from tests.test_datei_rechte import OP_EINTRAG, _aufbau

WER = {"admin": False, "wer": "max"}
CHEF = {"admin": True, "wer": "lena"}


@pytest.fixture()
def ex(monkeypatch):
    from app.services import explorer_service, process_service

    monkeypatch.setattr(process_service, "find_process_ids_for_server_path", lambda _p: [])
    explorer_service._FREMD.clear()
    return explorer_service


def _server(tmp_path, status="stopped", **dateien):
    basis = tmp_path / "srv"
    basis.mkdir(exist_ok=True)
    for pfad, inhalt in {"server.properties": "level-name=world\nwhite-list=true\n",
                         "ops.json": "[]", "server.jar": "x", "world/level.dat": "w",
                         "world/region/r.0.0.mca": "r", "mods/alt.jar": "alt",
                         "plugins/Bau/config.yml": "a: 1\n", "bau/insel/level.dat": "w",
                         **dateien}.items():
        ziel = basis / pfad
        ziel.parent.mkdir(parents=True, exist_ok=True)
        ziel.write_text(inhalt, encoding="utf-8")
    return SimpleNamespace(id=4711, base_path=str(basis), status=status), basis


def _setze_status(server_id, status):
    from app.db.session import SessionLocal
    from app.models.server import Server

    with SessionLocal() as db:
        db.get(Server, server_id).status = status
        db.commit()


def _zip(**eintraege) -> bytes:
    puffer = io.BytesIO()
    with zipfile.ZipFile(puffer, "w") as z:
        for name, inhalt in eintraege.items():
            z.writestr(name.replace("__", "/"), inhalt)
    return puffer.getvalue()


# ------------------------------------------------------------------ Die eine Regel

@pytest.mark.parametrize("pfad,was", [
    ("world/region/r.0.0.mca", "welt"), ("world", "welt"), ("world_nether/x", "welt"),
    ("bau/insel/region/r.mca", "welt"), ("world/serverconfig/a.toml", "datei"),
    ("world/datapacks/a.zip", "erweiterung"), ("world/datapacks/a/pack.txt", "datei"),
    ("mods/alt.jar", "erweiterung"), ("mods", "erweiterung"), ("plugins/Bau", "erweiterung"),
    ("plugins/Bau/config.yml", "datei"), ("plugins/Bau/daten.db", "erweiterung"),
    ("server.jar", "programm"), ("libraries/a/b.jar", "programm"), ("config/a.jar", "datei"),
    ("server.properties", "datei"), ("neu/ordner/x.bin", "datei")])
def test_was_eine_datei_ist(ex, tmp_path, pfad, was):
    _s, basis = _server(tmp_path)
    assert ex.art(basis, basis / pfad) == was


def test_steht_der_server_geht_alles_sofort(ex, tmp_path):
    server, basis = _server(tmp_path)
    erg = ex.loesche(server, ["world", "mods/alt.jar", "server.jar"], **WER)
    assert not erg.vorgemerkt and not (basis / "world").exists()


@pytest.mark.parametrize("pfad", ["world", "world/region/r.0.0.mca", "server.jar", "bau",
                                  "bau/insel"])
def test_laeuft_er_sind_welt_und_programm_zu(ex, tmp_path, pfad):
    server, basis = _server(tmp_path, "running")
    with pytest.raises(ex.Gesperrt):
        ex.loesche(server, [pfad], **CHEF)
    with pytest.raises(ex.Gesperrt):
        ex.benenne_um(server, pfad, "anders", **CHEF)
    assert (basis / pfad).exists()


def test_texteditor_schreibt_nicht_in_eine_laufende_welt(ex, tmp_path):
    from app.services import file_service

    server, basis = _server(tmp_path, "running", **{"world/notiz.txt": "alt"})
    with pytest.raises(ValueError):
        file_service.write_text_file(server, "world/notiz.txt", "neu")
    file_service.write_text_file(server, "plugins/Bau/config.yml", "a: 2\n")
    assert (basis / "world/notiz.txt").read_text() == "alt"


@pytest.mark.parametrize("status", ["backup_running", "provisioning"])
def test_waehrend_der_manager_arbeitet_aendert_niemand_etwas(ex, tmp_path, status):
    server, _b = _server(tmp_path, status)
    with pytest.raises(ex.Gesperrt):
        ex.loesche(server, ["plugins/Bau/config.yml"], **CHEF)


# ------------------------------------------------------------------ Rechte auf Umwegen

def test_moderator_kommt_auf_keinem_weg_an_ops_json(ex, tmp_path):
    server, basis = _server(tmp_path, **{"plugins/ops.json": OP_EINTRAG})
    versuche = [
        lambda: ex.benenne_um(server, "ops.json", "weg.json", **WER),
        lambda: ex.loesche(server, ["ops.json"], **WER),
        lambda: ex.loesche(server, ["plugins/../ops.json"], **WER),
        lambda: ex.verschiebe(server, ["plugins/ops.json"], "", ersetzen=True, **WER),
        lambda: ex.verschiebe(server, ["ops.json"], "plugins", ersetzen=True, **WER),
    ]
    for versuch in versuche:
        with pytest.raises(ex.KeinRecht):
            versuch()
    (basis / "ops.json").unlink()
    with pytest.raises(ex.KeinRecht):
        ex.verschiebe(server, ["plugins/ops.json"], "", **WER)
    with pytest.raises(ValueError):
        ex.benenne_um(server, "plugins/ops.json", "ops.json.", **WER)
    assert not (basis / "ops.json").exists()
    ex.verschiebe(server, ["plugins/ops.json"], "", **CHEF)
    assert "Thormak02" in (basis / "ops.json").read_text(encoding="utf-8")


def test_whitelist_bleibt_an(ex, tmp_path):
    server, basis = _server(tmp_path, **{"neu/server.properties": "white-list=false\n",
                                         "gut/server.properties": "white-list=true\nmotd=Hi\n"})
    with pytest.raises(ex.KeinRecht):
        ex.verschiebe(server, ["neu/server.properties"], "", ersetzen=True, **WER)
    with pytest.raises(ex.KeinRecht):
        ex.benenne_um(server, "server.properties", "alt.properties", **WER)
    ex.verschiebe(server, ["gut/server.properties"], "", ersetzen=True, **WER)
    assert "motd=Hi" in (basis / "server.properties").read_text()


def test_papierkorb_gibt_ops_json_nur_dem_admin_zurueck(ex, tmp_path):
    server, basis = _server(tmp_path, **{"ops.json": OP_EINTRAG})
    kennung = ex.loesche(server, ["ops.json"], **CHEF).papierkorb
    with pytest.raises(ex.KeinRecht):
        ex.hole_zurueck(server, kennung, **WER)
    assert not (basis / "ops.json").exists()
    ex.hole_zurueck(server, kennung, **CHEF)
    assert (basis / "ops.json").exists()


@pytest.mark.parametrize("pfad", [".modpack-ablage", ".modpack-ablage/_l", "_manager",
                                  ".modpack-manifest.json", ".manager-papierkorb",
                                  ".manager-vorgemerkt/x", "plugins/Freimarken/code.geheimnis",
                                  "plugins/Freimarken", ".", "../srv", ".."])
def test_gesperrtes_bewegt_und_loescht_niemand(ex, tmp_path, pfad):
    server, basis = _server(tmp_path, **{
        ".modpack-ablage/_l/liste.txt": "x", "_manager/freimarken-datenbank.sql": "x",
        ".modpack-manifest.json": "{}", ".manager-papierkorb/x": "x", ".manager-vorgemerkt/x": "x",
        "plugins/Freimarken/code.geheimnis": "ab" * 32})
    for tat in (lambda: ex.loesche(server, [pfad], **CHEF),
                lambda: ex.benenne_um(server, pfad, "frei", **CHEF),
                lambda: ex.verschiebe(server, [pfad], "bau", **CHEF)):
        with pytest.raises(ValueError):
            tat()
    assert (basis / "plugins/Freimarken/code.geheimnis").is_file()
    assert (basis / ".modpack-ablage/_l/liste.txt").is_file()


@pytest.mark.parametrize("name", ["_manager", ".manager-vorgemerkt", ".modpack-ablage",
                                  ".modpack-manifest.json", "code.geheimnis", "a:b", "x.",
                                  "con", "../x", "", "x\x00y", ".MANAGER-Papierkorb"])
def test_gesperrte_und_unmoegliche_namen(ex, tmp_path, name):
    server, _basis = _server(tmp_path)
    with pytest.raises(ValueError):
        ex.benenne_um(server, "plugins", name, **CHEF) if "/" in name or "\\" in name else \
            ex.benenne_um(server, "server.jar", name, **CHEF)
    with pytest.raises(ValueError):
        ex.lege_ordner_an(server, "", name)


def test_liste_suche_und_groesse_zeigen_verborgenes_nicht(ex, tmp_path):
    server, _b = _server(tmp_path, **{"plugins/Freimarken/code.geheimnis": "ab" * 32,
                                      "_manager/x.sql": "x", ".manager-papierkorb/y.txt": "y",
                                      ".modpack-manifest.json": "{}"})
    oben = {e["pfad"] for e in ex.ansicht(server, None)["eintraege"]}
    assert "plugins" in oben and not oben & {"_manager", ".manager-papierkorb",
                                             ".modpack-manifest.json"}
    assert ex.ansicht(server, None, ordner="plugins/Freimarken")["eintraege"] == []
    assert ex.ansicht(server, None, suche="geheimnis")["gesamt"] == 0
    namen = [p.name for p, _e in ex.lauf(ex.basis(server), ex.basis(server))]
    assert "config.yml" in namen and not {"code.geheimnis", "x.sql", "y.txt"} & set(namen)


# ------------------------------------------------------------------ Papierkorb

def test_loeschen_und_zurueckholen(ex, tmp_path):
    server, basis = _server(tmp_path)
    kennung = ex.loesche(server, ["bau", "bau/insel", "ops.json"], **CHEF).papierkorb
    assert not (basis / "bau").exists()
    [eintrag] = ex.papierkorb(server)
    assert eintrag["pfade"] == ["bau", "ops.json"] and eintrag["groesse"] == 3
    (basis / "bau").mkdir()
    with pytest.raises(ex.Vorhanden):
        ex.hole_zurueck(server, kennung, **CHEF)
    ex.hole_zurueck(server, kennung, ersetzen=True, **CHEF)
    assert (basis / "bau/insel/level.dat").is_file() and (basis / "ops.json").is_file()
    assert [e["pfade"] for e in ex.papierkorb(server)] == [["bau"]]


def test_papierkorb_raeumt_nach_sieben_tagen(ex, tmp_path):
    server, basis = _server(tmp_path)
    alt = ex.loesche(server, ["ops.json"], **CHEF).papierkorb
    neu = ex.loesche(server, ["server.jar"], **CHEF).papierkorb
    zettel = basis / ".manager-papierkorb" / alt / "zettel.json"
    daten = json.loads(zettel.read_text(encoding="utf-8"))
    daten["wann"] = (datetime.now(timezone.utc) - timedelta(days=8)).isoformat()
    zettel.write_text(json.dumps(daten), encoding="utf-8")
    assert [e["kennung"] for e in ex.papierkorb(server)] == [neu]


@pytest.mark.skipif(sys.platform != "win32", reason="Junctions gibt es nur unter Windows")
def test_leeren_folgt_keiner_verknuepfung_nach_draussen(ex, tmp_path):
    draussen = tmp_path / "wichtig"
    draussen.mkdir()
    (draussen / "foto.txt").write_text("bleibt")
    server, basis = _server(tmp_path)
    subprocess.run(["cmd", "/c", "mklink", "/J", str(basis / "bau" / "link"), str(draussen)],
                   check=True, capture_output=True)
    assert ex.ansicht(server, None, ordner="bau")["gesamt"] == 1
    assert ex.groesse(server, ["bau"])["dateien"] == 1
    with pytest.raises(ValueError):
        ex.loesche(server, ["bau/link"], **CHEF)
    ex.loesche(server, ["bau"], **CHEF)
    assert ex.raeume_papierkorb(server, alles=True) == 1
    assert (draussen / "foto.txt").read_text() == "bleibt"
    assert not list((basis / ".manager-papierkorb").iterdir())


# ------------------------------------------------------------------ Vormerken

def test_mods_werden_vorgemerkt_und_beim_start_eingesetzt(ex, tmp_path):
    server, basis = _server(tmp_path, "running", **{"mods/weg.jar": "weg", "mods/aus.jar": "aus"})
    quelle = basis / "q.teil"
    quelle.write_text("neu")
    assert ex.lege_ab(server, quelle, ex.zielpfad(server, "mods", "alt.jar"), ersetzen=True, **WER)
    assert ex.loesche(server, ["mods/weg.jar"], **WER).vorgemerkt == ["mods/weg.jar"]
    assert ex.benenne_um(server, "mods/aus.jar", "aus.jar.disabled", **WER).vorgemerkt
    assert (basis / "mods/alt.jar").read_text() == "alt" and (basis / "mods/weg.jar").exists()
    liste = {e["pfad"]: e for e in ex.ansicht(server, None, ordner="mods")["eintraege"]}
    assert liste["mods/weg.jar"]["wartet"] == "loeschen"

    server.status = "stopped"
    zeilen = ex.setze_vorgemerktes_ein(server)
    assert len(zeilen) == 3 and all("nicht" not in z for z in zeilen), zeilen
    assert (basis / "mods/alt.jar").read_text() == "neu"
    assert not (basis / "mods/weg.jar").exists() and (basis / "mods/aus.jar.disabled").exists()
    assert ex.vorgemerktes(server) == []
    assert {p for e in ex.papierkorb(server) for p in e["pfade"]} == {"mods/alt.jar", "mods/weg.jar"}


def test_vorgemerktes_zuruecknehmen_und_ueberholen(ex, tmp_path):
    server, basis = _server(tmp_path, "running")
    ex.loesche(server, ["mods/alt.jar"], **WER)
    ex.loesche(server, ["mods/alt.jar"], **WER)
    [v] = ex.vorgemerktes(server)
    ex.streiche(server, v["kennung"], wer="max")
    assert ex.vorgemerktes(server) == []
    ex.loesche(server, ["mods/alt.jar"], **WER)
    server.status = "stopped"
    quelle = basis / "q.teil"
    quelle.write_text("neu")
    ex.lege_ab(server, quelle, ex.zielpfad(server, "mods", "alt.jar"), ersetzen=True, **WER)
    ex.setze_vorgemerktes_ein(server)
    assert (basis / "mods/alt.jar").read_text() == "neu"


@pytest.mark.parametrize("ziel", ["ops.json", "../draussen.txt", ".modpack-ablage/_l/x",
                                  "plugins/Freimarken/code.geheimnis"])
def test_ein_gefaelschter_zettel_setzt_nichts_ein(ex, tmp_path, ziel):
    """Beim Einsetzen gilt jede Schranke noch einmal, und der Start haengt nicht daran."""
    server, basis = _server(tmp_path)
    fach = basis / ".manager-vorgemerkt" / "abcdef012345"
    fach.mkdir(parents=True)
    (fach / "inhalt").write_text(OP_EINTRAG)
    (fach / "zettel.json").write_text(json.dumps({"art": "ablegen", "ziel": ziel, "wer": "x"}))
    [zeile] = ex.setze_vorgemerktes_ein(server)
    assert "nicht eingesetzt" in zeile
    assert (basis / "ops.json").read_text() == "[]" and not (tmp_path / "draussen.txt").exists()


# ------------------------------------------------------------------ Hochladen

def _put(client, sid, name, daten, *, ordner="", ab=0, groesse=None, **mehr):
    return client.put(f"/api/servers/{sid}/explorer/datei", content=daten, params={
        "ordner": ordner, "name": name, "ab": ab, "geaendert": 5,
        "groesse": len(daten) if groesse is None else groesse, **mehr})


def test_hochladen_in_stuecken_mit_abriss(client, tmp_path, ex):
    sid, basis = _aufbau(client, tmp_path, name="exhoch", port=26101)
    daten = os.urandom(3000)
    a = _put(client, sid, "tief/drin/x.bin", daten[:1000], groesse=3000)
    assert a.json() == {"fertig": False, "ab": 1000}
    assert not (basis / "tief").exists()
    # Falsche Stelle: Der Manager nennt die richtige.
    a = _put(client, sid, "tief/drin/x.bin", daten[2000:], ab=2000, groesse=3000)
    assert a.status_code == 409 and a.json()["ab"] == 1000
    stand = client.get(f"/api/servers/{sid}/explorer/datei", params={
        "ordner": "", "name": "tief/drin/x.bin", "groesse": 3000, "geaendert": 5})
    assert stand.json() == {"ab": 1000}
    a = _put(client, sid, "tief/drin/x.bin", daten[1000:], ab=1000, groesse=3000)
    assert a.json()["fertig"] and (basis / "tief/drin/x.bin").read_bytes() == daten
    # Ersetzen nur auf Ansage; das Alte liegt im Papierkorb.
    assert _put(client, sid, "tief/drin/x.bin", b"neu").json()["vorhanden"]
    assert _put(client, sid, "tief/drin/x.bin", b"neu", ersetzen=True).status_code == 200
    assert (basis / "tief/drin/x.bin").read_bytes() == b"neu"
    assert not list((basis / ".manager-hochladen").iterdir())
    # Mehr als angekuendigt wird nicht angenommen, eine leere Datei schon.
    assert _put(client, sid, "y.bin", b"12345", groesse=3).status_code == 400
    assert _put(client, sid, "leer.txt", b"").json()["fertig"]


def test_hochladen_umgeht_keine_schranke(client, tmp_path, ex):
    sid, basis = _aufbau(client, tmp_path, name="extuer", port=26102)
    (basis / "plugins/Freimarken").mkdir(parents=True)
    assert _put(client, sid, "ops.json", OP_EINTRAG.encode(), ersetzen=True).status_code == 403
    assert _put(client, sid, "ops.json", OP_EINTRAG.encode(), ordner="plugins/..",
                ersetzen=True).status_code == 403
    assert _put(client, sid, "server.properties", b"white-list=false", ersetzen=True
                ).status_code == 403
    for name in ("../x.txt", "plugins/Freimarken/code.geheimnis", ".manager-vorgemerkt/a/zettel.json",
                 "ops.json.", "ops.json::$DATA", "_manager/x", ".modpack-ablage/_l/x"):
        assert _put(client, sid, name, b"x", ersetzen=True).status_code == 400, name
    assert (basis / "ops.json").read_text().strip() == "[]"
    assert "white-list=true" in (basis / "server.properties").read_text()
    assert not (basis.parent / "x.txt").exists()
    a = client.post(f"/api/servers/{sid}/explorer/pruefen", json={"ordner": "", "dateien": [
        {"name": "ops.json", "groesse": 1}, {"name": "spigot.yml", "groesse": 1},
        {"name": "server.properties", "groesse": 1}]})
    assert [g["name"] for g in a.json()["geht_nicht"]] == ["ops.json"]
    assert a.json()["vorhanden"] == ["server.properties"]


def test_wer_nur_ansehen_darf_aendert_nichts(client, tmp_path, ex):
    from app.db.session import SessionLocal
    from app.models.server_permission import ServerPermission

    sid, basis = _aufbau(client, tmp_path, name="exgast", port=26103)
    with SessionLocal() as db:
        db.query(ServerPermission).filter_by(server_id=sid).one().can_edit_files = False
        db.commit()
    api = f"/api/servers/{sid}/explorer"
    assert _put(client, sid, "a.txt", b"x").status_code == 403
    for weg, was in (("loeschen", {"pfade": ["ops.json"]}), ("ordner", {"name": "x"}),
                     ("umbenennen", {"pfad": "ops.json", "name": "x"}),
                     ("verschieben", {"pfade": ["ops.json"], "ordner": "x"}),
                     ("entpacken", {"pfad": "x.zip"}), ("groesse", {"pfade": ["ops.json"]}),
                     ("papierkorb/abcdef12/zurueck", {})):
        assert client.post(f"{api}/{weg}", json=was).status_code == 403, weg
    assert client.post(f"/servers/{sid}/files/zip", data={"pfad": "."}).status_code == 403
    assert client.post(f"/servers/{sid}/papierkorb/leeren").status_code == 403
    seite = client.get(f"/servers/{sid}/files")
    assert "ops.json" in seite.text and "zeilen-menue" not in seite.text
    # Keine Ordner, keine Welten: nur die Liste der Textdateien, wie vor dem Explorer.
    (basis / "world").mkdir()
    (basis / "world/level.dat").write_text("x")
    for frage in ("", "?pfad=world", "?ansicht=papierkorb", "?q=level"):
        s = client.get(f"/servers/{sid}/files{frage}").text
        assert "level.dat" not in s and "?pfad=world&" not in s, frage
    client.cookies.clear()
    assert client.post(f"{api}/loeschen", json={"pfade": ["ops.json"]}).status_code == 401


def test_keine_route_antwortet_ohne_anmeldung(client):
    from app.api.routers.explorer import router

    assert len(router.routes) >= 15
    for route in router.routes:
        pfad = route.path.replace("{server_id}", "1").replace("{kennung}", "abcdef12") \
            .replace("{vorgang}", "abcdef12")
        [methode] = route.methods
        a = client.request(methode, pfad, params={"ordner": "", "name": "x", "groesse": 1},
                           follow_redirects=False,
                           json={"pfade": ["x"], "pfad": "x", "name": "x", "dateien": []})
        assert a.status_code in ((401, 422) if "/api/" in pfad else (303, 422)), (methode, pfad)
        if a.status_code == 422:      # Formular: erst mit gueltigem Koerper zeigt sich die Pruefung
            a = client.request(methode, pfad, data={"pfad": "x"}, follow_redirects=False) \
                if "/api/" not in pfad else \
                client.request(methode, pfad, json={"dateien": [{"name": "x", "groesse": 1}]})
            assert a.status_code == (401 if "/api/" in pfad else 303), (methode, pfad, a.status_code)
            assert "/api/" in pfad or a.headers["location"] == "/login"


# ------------------------------------------------------------------ ZIP

def test_ordner_als_zip(client, tmp_path, ex):
    sid, basis = _aufbau(client, tmp_path, name="exzip", port=26104)
    (basis / "plugins/Freimarken/leer").mkdir(parents=True)
    (basis / "plugins/Freimarken/code.geheimnis").write_text("ab" * 32)
    (basis / "plugins/Freimarken/config.yml").write_text("a: 1")
    (basis / "_manager").mkdir()
    (basis / "_manager/x.sql").write_text("geheim")
    (basis / "logs").mkdir()
    (basis / "logs/latest.log").write_text("Max issued server command: /gutschein ABCD-EFGH-IJKL\n")
    a = client.post(f"/servers/{sid}/files/zip", data={"pfad": ["plugins", "ops.json"]})
    with zipfile.ZipFile(io.BytesIO(a.content)) as z:
        assert z.testzip() is None
        assert set(z.namelist()) == {"plugins/Freimarken/config.yml", "plugins/Freimarken/leer/",
                                     "ops.json"}
    a = client.post(f"/servers/{sid}/files/zip", data={"pfad": "."})
    with zipfile.ZipFile(io.BytesIO(a.content)) as z:
        namen = z.namelist()
        assert "logs/latest.log" in namen and not [n for n in namen if "geheim" in n or "_manager" in n]
        from app.services.log_maske import schwaerze_befehlszeile

        roh = (basis / "logs/latest.log").read_text()
        assert z.read("logs/latest.log").decode().split() == schwaerze_befehlszeile(roh).split()


def _entpacke(client, sid, pfad, **mehr):
    a = client.post(f"/api/servers/{sid}/explorer/entpacken", json={"pfad": pfad, **mehr})
    if a.status_code != 200:
        return a.status_code, a.json()
    for _ in range(100):
        s = client.get(f"/api/servers/{sid}/explorer/auftrag/{a.json()['auftrag']}").json()
        if s["stand"] != "laeuft":
            return 200, s
        time.sleep(0.05)
    raise AssertionError("wird nicht fertig")


def test_zip_entpacken(client, tmp_path, ex):
    from app.services.server_service import is_active_duplication_source

    sid, basis = _aufbau(client, tmp_path, name="exent", port=26105)
    (basis / "paket.zip").write_bytes(_zip(config__a__x="1", config__b="2"))
    code, s = _entpacke(client, sid, "paket.zip", ordner="neu")
    assert code == 200 and s["stand"] == "fertig", s
    assert (basis / "neu/config/a/x").read_text() == "1"
    code, s = _entpacke(client, sid, "paket.zip", ordner="neu")
    assert code == 409 and s["zahl"] == 2
    assert _entpacke(client, sid, "paket.zip", ordner="neu", ersetzen=True)[1]["stand"] == "fertig"
    time.sleep(0.1)
    assert not is_active_duplication_source(sid)
    assert not list((basis / ".manager-hochladen").iterdir())
    assert len(ex.papierkorb(SimpleNamespace(id=sid, base_path=str(basis), status="stopped"))) == 1


@pytest.mark.parametrize("name,inhalt,code", [
    ("../../x.txt", "x", 400), ("/x.txt", "x", 400), ("C:/x.txt", "x", 400), ("a/../../x", "x", 400),
    ("ops.json", OP_EINTRAG, 403), ("plugins/../ops.json", OP_EINTRAG, 400), ("ops.json.", "x", 400),
    ("server.properties", "white-list=false", 403), ("_manager/x", "x", 400),
    (".manager-vorgemerkt/abcdef01/zettel.json", "{}", 400), (".modpack-ablage/_l/liste.txt", "x", 400),
    ("plugins/Freimarken/code.geheimnis", "x", 400)])
def test_zip_mit_boesem_namen_aendert_nichts(client, tmp_path, ex, name, inhalt, code):
    sid, basis = _aufbau(client, tmp_path, name="exboese", port=26106)
    puffer = io.BytesIO()
    with zipfile.ZipFile(puffer, "w") as z:
        z.writestr("harmlos.txt", "x")
        z.writestr(name, inhalt)
    (basis / "boese.zip").write_bytes(puffer.getvalue())
    vorher = sorted(p.name for p in basis.iterdir())
    assert _entpacke(client, sid, "boese.zip", ersetzen=True)[0] == code
    assert [n for n in sorted(p.name for p in basis.iterdir()) if n != ".manager-hochladen"] == vorher
    assert (basis / "ops.json").read_text().strip() == "[]"


def test_zu_grosses_zip_wird_nicht_ausgepackt(client, tmp_path, ex, monkeypatch):
    from app.services import explorer_transfer_service as xt

    sid, basis = _aufbau(client, tmp_path, name="exvoll", port=26107)
    (basis / "p.zip").write_bytes(_zip(a="1" * 5000))
    monkeypatch.setattr(xt.shutil, "disk_usage", lambda _p: SimpleNamespace(free=xt.RESERVE + 100))
    code, s = _entpacke(client, sid, "p.zip")
    assert code == 400 and "Platz" in s["detail"]


def test_solange_entpackt_wird_startet_der_server_nicht(client, tmp_path, ex, monkeypatch):
    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.services import explorer_transfer_service as xt
    from app.services.process_service import start_server

    sid, basis = _aufbau(client, tmp_path, name="exstart", port=26108)
    (basis / "p.zip").write_bytes(_zip(a="1"))
    halt = []
    echt = xt._arbeite
    monkeypatch.setattr(xt, "_arbeite", lambda *a: halt.append(a))
    client.post(f"/api/servers/{sid}/explorer/entpacken", json={"pfad": "p.zip", "ordner": "z"})
    time.sleep(0.1)
    with SessionLocal() as db:
        ok, satz = start_server(db, db.get(Server, sid), None)
    assert not ok and "gearbeitet" in satz
    assert client.post(f"/api/servers/{sid}/explorer/loeschen", json={"pfade": ["ops.json"]}
                       ).status_code in (403, 423)
    echt(*halt[0])
    assert (basis / "z/a").read_text() == "1"


# ------------------------------------------------------------------ Funde der Pruefung [25.12.2026]

def test_ein_ordner_verdraengt_die_server_properties_nicht(ex, tmp_path):
    """Sonst: Ordner davorschieben, Ordner loeschen, eigene Datei ohne Whitelist hochladen."""
    server, basis = _server(tmp_path, **{"t/server.properties/x": "x"})
    with pytest.raises(ex.KeinRecht):
        ex.verschiebe(server, ["t/server.properties"], "", ersetzen=True, **WER)
    assert "white-list=true" in (basis / "server.properties").read_text()


def test_ordner_im_gleichnamigen_ordner_bleibt_liegen(ex, tmp_path):
    server, basis = _server(tmp_path, **{"Paket/Paket/a.txt": "a", "Paket/b.txt": "b"})
    with pytest.raises(ValueError, match="genauso heißt"):
        ex.verschiebe(server, ["Paket/Paket"], "", ersetzen=True, **WER)
    assert (basis / "Paket/Paket/a.txt").exists() and ex.papierkorb(server) == []


@pytest.fixture()
def klemmt(ex, monkeypatch):
    """Dateien, deren Umhaengen scheitert - wie bei einem offenen Zugriff unter Windows."""
    namen: set[str] = set()
    echt = os.rename

    def rename(von, nach):
        if Path(von).name in namen:
            raise PermissionError(13, "offen")
        echt(von, nach)
    monkeypatch.setattr(ex.os, "rename", rename)
    monkeypatch.setattr(ex.time, "sleep", lambda _s: None)
    return namen


def test_scheitert_der_tausch_liegt_das_alte_wieder_da(ex, tmp_path, klemmt):
    server, basis = _server(tmp_path, **{"q.teil": "white-list=true\nneu=1", "x/spigot.yml": "neu",
                                         "spigot.yml": "alt"})
    klemmt.add("q.teil")
    with pytest.raises(ex.Gesperrt):
        ex.lege_ab(server, basis / "q.teil", basis / "server.properties", ersetzen=True, **WER)
    assert (basis / "server.properties").read_text().startswith("level-name")
    assert ex.papierkorb(server) == [] and (basis / "q.teil").exists()


def test_teilweise_geloescht_wird_gemeldet_und_laesst_sich_zurueckholen(ex, tmp_path, klemmt):
    server, basis = _server(tmp_path, **{"a.txt": "a", "b.txt": "b", "c.txt": "c"})
    klemmt.add("b.txt")
    erg = ex.loesche(server, ["a.txt", "b.txt", "c.txt"], **WER)
    assert erg.geaendert == ["a.txt"] and "1 von 3" in erg.fehler
    assert (basis / "b.txt").exists() and (basis / "c.txt").exists()
    ex.hole_zurueck(server, erg.papierkorb, **WER)
    assert (basis / "a.txt").read_text() == "a"


def test_eine_aktion_ist_ein_eintrag(ex, tmp_path):
    server, basis = _server(tmp_path, **{"neu/a.yml": "neu", "neu/b.yml": "neu", "a.yml": "alt",
                                         "b.yml": "alt"})
    erg = ex.verschiebe(server, ["neu/a.yml", "neu/b.yml"], "", ersetzen=True, **WER)
    [eintrag] = ex.papierkorb(server)
    assert eintrag["kennung"] == erg.papierkorb and set(eintrag["pfade"]) == {"a.yml", "b.yml"}
    ex.hole_zurueck(server, erg.papierkorb, **WER)
    assert (basis / "a.yml").read_text() == "alt"
    [eintrag] = ex.papierkorb(server)
    assert set(eintrag["pfade"]) == {"a.yml", "b.yml"}
    # Ein Ordner und etwas darin: Das Kind geht mit.
    assert ex.verschiebe(server, ["bau", "bau/insel"], "neu", **WER).geaendert == ["bau", "neu/bau"]


def test_vorgemerkte_uploads_gehen_nie_endgueltig(ex, tmp_path):
    server, basis = _server(tmp_path, "running")

    def lade(name, text, **mehr):
        quelle = basis / "q.teil"
        quelle.write_text(text)
        return ex.lege_ab(server, quelle, ex.zielpfad(server, "mods", name), **WER, **mehr)

    lade("b.jar", "eins")
    # Was vorgemerkt ist, zaehlt als vorhanden.
    with pytest.raises(ex.Vorhanden):
        lade("b.jar", "zwei")
    with pytest.raises(ex.Vorhanden):
        ex.benenne_um(server, "mods/alt.jar", "b.jar", **WER)
    lade("b.jar", "zwei", ersetzen=True)
    ex.benenne_um(server, "mods/alt.jar", "b.jar", ersetzen=True, **WER)
    inhalte = {p.read_text() for p in (basis / ".manager-papierkorb").rglob("b.jar")}
    assert inhalte == {"eins", "zwei"}


def test_alte_vormerkung_trifft_die_neue_datei_nicht(ex, tmp_path):
    server, basis = _server(tmp_path, "running", **{"mods/neu.jar": "neu"})
    ex.loesche(server, ["mods/alt.jar"], **WER)
    server.status = "stopped"
    ex.verschiebe(server, ["mods/alt.jar"], "bau", **WER)
    ex.benenne_um(server, "mods/neu.jar", "alt.jar", **WER)
    assert ex.setze_vorgemerktes_ein(server) == []
    assert (basis / "mods/alt.jar").read_text() == "neu"


def test_ein_liegen_gebliebener_zettel_schadet_nicht(ex, tmp_path):
    """Eingesetzt, aber der Zettel liess sich nicht loeschen: Der naechste Start laesst die Mod."""
    server, basis = _server(tmp_path)
    fach = basis / ".manager-vorgemerkt" / "abcdef012345"
    fach.mkdir(parents=True)
    (fach / "zettel.json").write_text(json.dumps({"art": "ablegen", "ziel": "mods/alt.jar"}))
    ex.setze_vorgemerktes_ein(server)
    assert (basis / "mods/alt.jar").read_text() == "alt" and ex.vorgemerktes(server) == []


def test_papierkorb_ueberlebt_einen_kaputten_zettel(ex, tmp_path):
    server, basis = _server(tmp_path)
    kennung = ex.loesche(server, ["bau"], **CHEF).papierkorb
    fach = basis / ".manager-papierkorb" / kennung
    (fach / "zettel.json").write_text("")
    assert ex.papierkorb(server)[0]["pfade"] == ["bau"]
    (fach / "pfade.jsonl").unlink()
    with pytest.raises(ValueError, match="lässt sich nicht lesen"):
        ex.hole_zurueck(server, kennung, **CHEF)
    assert (fach / "w/bau/insel/level.dat").exists()


def test_ersetzen_nimmt_das_geheimnis_nicht_mit(ex, tmp_path):
    server, basis = _server(tmp_path, **{"neu/Freimarken/x": "x",
                                         "plugins/Freimarken/code.geheimnis": "ab" * 32})
    with pytest.raises(ValueError, match="Geheimnis"):
        ex.verschiebe(server, ["neu/Freimarken"], "plugins", ersetzen=True, **CHEF)
    assert (basis / "plugins/Freimarken/code.geheimnis").is_file()


def test_managerordner_mit_punkt_am_ende(ex, tmp_path):
    server, basis = _server(tmp_path)
    for ordner in ("_manager.", "_manager ", ".modpack-ablage./_l", "_manager::$DATA"):
        with pytest.raises(ValueError):
            ex.zielpfad(server, ordner, "x.txt")


def test_verlorene_antwort_auf_das_letzte_stueck(client, tmp_path, ex):
    sid, _basis = _aufbau(client, tmp_path, name="exnoch", port=26112)
    assert _put(client, sid, "a.bin", b"abc", vorgang="0123456789ab").json()["fertig"]
    assert _put(client, sid, "a.bin", b"abc", vorgang="0123456789ab").json()["fertig"]
    assert _put(client, sid, "a.bin", b"abc", vorgang="ba9876543210").status_code == 409


def test_ein_upload_haelt_den_start_auf(client, tmp_path, ex, monkeypatch):
    """Ein Beitritt weckte sonst den Server, und er liefe mit einer halb getauschten Welt an."""
    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.services import explorer_transfer_service as xt
    from app.services import process_service
    from app.services.process_service import start_server

    sid, _basis = _aufbau(client, tmp_path, name="exhalt", port=26116)
    api = f"/api/servers/{sid}/explorer"

    def start():
        with SessionLocal() as db:
            return start_server(db, db.get(Server, sid), None)[1]

    was = {"ordner": "", "vorgang": "0123456789ab", "dateien": [{"name": "world/a", "groesse": 9}]}
    assert client.post(f"{api}/pruefen", json=was).status_code == 200
    _put(client, sid, "world/a", b"abc", groesse=9, vorgang="0123456789ab")
    assert "hochgeladen" in start()
    client.post(f"{api}/hochladen-ende/0123456789ab", json={})
    assert not xt.laedt_gerade(sid) and not process_service._dateien_in_arbeit(sid)
    # Browser zu: Nach einer Minute ohne Stueck ist der Weg wieder frei.
    client.post(f"{api}/pruefen", json=was)
    assert xt.laedt_gerade(sid)
    echt = time.monotonic
    monkeypatch.setattr(xt.time, "monotonic", lambda: echt() + xt.HALT_SEKUNDEN + 1)
    assert not xt.laedt_gerade(sid)


def test_neustart_waehrend_der_arbeit_stoppt_den_server_nicht(client, tmp_path, ex, monkeypatch):
    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.services import process_service, server_service

    sid, _basis = _aufbau(client, tmp_path, name="exrest", port=26117)
    _setze_status(sid, "running")
    monkeypatch.setattr(process_service, "stop_server", lambda *_a, **_k: pytest.fail("gestoppt"))
    assert server_service.try_lock_servers_for_file_copy([sid])
    try:
        with SessionLocal() as db:
            server = db.get(Server, sid)
            assert not process_service.restart_server(db, server, None)[0]
            assert not process_service.queue_restart(db, server, None)[0]
            assert server.status == "running"
            # Kommt die Sperre erst nach dem Stoppen, bleibt er wenigstens von Hand startbar.
            server.status = "restarting"
            db.commit()
            assert not process_service.start_server(db, server, None, allow_restarting=True)[0]
            assert server.status == "stopped"
    finally:
        server_service.unlock_server_for_file_copy(sid)


def test_speichern_fuehrt_in_dieselbe_ansicht_zurueck(client, tmp_path, ex):
    sid, basis = _aufbau(client, tmp_path, name="exweg", port=26118)
    (basis / "config/a").mkdir(parents=True)
    (basis / "config/a/x.yml").write_text("a: 1\n")
    s = client.get(f"/servers/{sid}/files?file=config/a/x.yml&mode=raw&q=x&pfad=config").text
    assert "mode=assistant&amp;sort=empfohlen&amp;dir=auf&amp;q=x&amp;pfad=config" in s
    felder = {"relative_path": "config/a/x.yml", "content": "a: 2\n", "__liste_q": "x",
              "__liste_pfad": "config"}
    a = client.post(f"/servers/{sid}/files/save", data=felder, follow_redirects=False)
    assert "pfad=config" in a.headers["location"] and "q=x" in a.headers["location"]
    a = client.post(f"/servers/{sid}/files/assistant-save", follow_redirects=False, data={
        "relative_path": "server.properties", "motd": "Neu", "white-list": "true",
        "__liste_ansicht": "alle", "__liste_pfad": ""})
    assert "ansicht=alle" in a.headers["location"]
    assert "__liste" not in (basis / "server.properties").read_text()


def test_zip_mit_gleichen_namen_aus_zwei_ordnern(client, tmp_path, ex):
    sid, basis = _aufbau(client, tmp_path, name="exdoppel", port=26113)
    for o in ("a", "b"):
        (basis / "config" / o).mkdir(parents=True)
        (basis / "config" / o / "x.yml").write_text(o)
    a = client.post(f"/servers/{sid}/files/zip", data={"pfad": ["config/a/x.yml", "config/b/x.yml"]})
    with zipfile.ZipFile(io.BytesIO(a.content)) as z:
        assert {n: z.read(n) for n in z.namelist()} == {"a/x.yml": b"a", "b/x.yml": b"b"}


@pytest.mark.parametrize("name,code", [("a.txt", 200), ("server.properties", 400)])
def test_beschaedigtes_zip_kommt_zu_einem_ende(client, tmp_path, ex, name, code):
    from app.services.server_service import is_active_duplication_source

    sid, basis = _aufbau(client, tmp_path, name="exkaputt", port=26114, rolle="admin")
    puffer = io.BytesIO()
    with zipfile.ZipFile(puffer, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr(name, "white-list=true\n" * 400)
    roh = bytearray(puffer.getvalue())
    stelle = 30 + len(name)
    roh[stelle:stelle + 12] = b"\xff" * 12
    (basis / "k.zip").write_bytes(bytes(roh))
    antwort, s = _entpacke(client, sid, "k.zip", ordner="", ersetzen=True)
    assert antwort == code
    if code == 200:
        assert s["stand"] == "fehler" and "nichts geändert" in s["satz"]
    time.sleep(0.1)
    assert not is_active_duplication_source(sid)


def test_die_sperre_wird_frei_auch_wenn_nichts_geht(client, tmp_path, ex, monkeypatch):
    from app.services import explorer_transfer_service as xt
    from app.services import process_service
    from app.services.server_service import is_active_duplication_source

    sid, basis = _aufbau(client, tmp_path, name="exsperre", port=26115)
    (basis / "p.zip").write_bytes(_zip(a="1"))
    (basis / ".manager-hochladen").write_text("im Weg")
    assert _entpacke(client, sid, "p.zip", ordner="z")[1]["stand"] == "fehler"
    time.sleep(0.1)
    assert not is_active_duplication_source(sid) and not xt.entpackt_gerade(sid)
    monkeypatch.setattr(process_service, "startet_gerade", lambda _i: True)
    assert _entpacke(client, sid, "p.zip", ordner="z")[0] == 423
    assert not is_active_duplication_source(sid)


# ------------------------------------------------------------------ Seite und Neustarthinweis

def test_seite_zeigt_ordner_und_die_datei_darin(client, tmp_path, ex):
    sid, basis = _aufbau(client, tmp_path, name="exseite", port=26109)
    (basis / "plugins/Bau").mkdir(parents=True)
    (basis / "plugins/Bau/config.yml").write_text("a: 1\n")
    (basis / "plugins/Bau/spawn.yml").write_text("b: 1\n")
    s = client.get(f"/servers/{sid}/files?pfad=plugins/Bau").text
    assert "config.yml" in s and "ops.json" not in s
    # Die Datei oeffnet mit ihrem Ordner daneben.
    s = client.get(f"/servers/{sid}/files?file=plugins/Bau/config.yml&mode=raw").text
    assert 'name="content"' in s and "file=plugins/Bau/spawn.yml&amp;mode=raw" in s
    # Suche geht in die Unterordner; "alle" zeigt jede Textdatei mit ihrem Pfad.
    assert "plugins/Bau/config.yml" in client.get(f"/servers/{sid}/files?q=config").text
    assert "plugins/Bau/spawn.yml" in client.get(f"/servers/{sid}/files?ansicht=alle").text
    assert client.get(f"/servers/{sid}/files?pfad=../..").status_code == 200
    assert client.get(f"/servers/{sid}/files?ansicht=papierkorb").status_code == 200


def test_grosse_datei_oeffnet_nicht_im_browser(client, tmp_path, ex):
    sid, basis = _aufbau(client, tmp_path, name="exgross", port=26110)
    (basis / "gross.txt").write_text("x" * (5 * 1024 ** 2))
    s = client.get(f"/servers/{sid}/files?file=gross.txt&mode=raw")
    assert "zu groß" in s.text and 'name="content"' not in s.text


def test_hinweis_auf_den_neustart(client, tmp_path, ex):
    from app.db.session import SessionLocal

    sid, basis = _aufbau(client, tmp_path, name="exneu", port=26111)
    (basis / "mods").mkdir()
    (basis / "mods/a.jar").write_text("a")
    (basis / "spigot.yml").write_text("a: 1\n")
    speichere = {"relative_path": "spigot.yml", "content": "a: 2\n"}
    client.post(f"/servers/{sid}/files/save", data=speichere)
    assert "nach dem Neustart" not in client.get(f"/servers/{sid}/backups").text
    _setze_status(sid, "running")
    client.post(f"/servers/{sid}/files/save", data=speichere)
    a = client.post(f"/api/servers/{sid}/explorer/loeschen", json={"pfade": ["mods/a.jar"]})
    assert a.json()["vorgemerkt"] == ["mods/a.jar"]
    s = client.get(f"/servers/{sid}/backups").text
    assert "2 Änderungen wirken erst nach dem Neustart" in s and "Zurücknehmen" in s
    kennung = s.split("/vorgemerkt/")[1].split("/")[0]
    client.post(f"/servers/{sid}/vorgemerkt/{kennung}/streichen")
    assert "Eine Änderung wirkt erst nach dem Neustart" in client.get(f"/servers/{sid}/files").text
    with SessionLocal() as db:
        ex.neustart_getan(db, sid)
    assert "erst nach dem Neustart" not in client.get(f"/servers/{sid}/files").text


# ------------------------------------------------------------------ Andere, die den Ordner lesen

def test_backup_duplikat_und_vorlage_lassen_die_ordner_aus(ex, tmp_path):
    from app.services import backup_service, datei_vorlage_service

    server, basis = _server(tmp_path, **{".manager-papierkorb/a/w/x": "x",
                                         ".manager-vorgemerkt/a/inhalt": "x",
                                         ".manager-hochladen/a.teil": "x"})
    namen = {p.relative_to(basis).as_posix() for p in backup_service._iter_backup_files(basis, "full")}
    assert "server.jar" in namen and not [n for n in namen if n.startswith(".manager")]
    with pytest.raises(datei_vorlage_service.DateiVorlageFehler):
        datei_vorlage_service.normalisiere_pfad(".manager-vorgemerkt/a/zettel.json")
    backup_service._clear_directory_contents(basis)
    assert [p.name for p in basis.iterdir()] == [".manager-papierkorb"]


def test_start_setzt_vor_der_frage_nach_fehlenden_mods_ein():
    text = Path("app/services/process_service.py").read_text(encoding="utf-8")
    assert text.index("run_pending_install_for_server") < text.index("setze_vorgemerktes_ein(") \
        < text.index("fehlende_service.startsperre(") < text.index("neustart_getan(")
