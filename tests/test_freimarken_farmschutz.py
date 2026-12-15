"""Der Farmschutz im Manager: Schalter je Regel und die Liste der Farmgebiete [R49, Bahn E].

Die Fassung der Datei ist die ECHTE: Der Abschnitt ``farmschutz:`` wird aus der
ausgelieferten config.yml des Plugins geschnitten, nicht nachgebaut. Wer dort eine Zeile
umstellt, bekommt hier die Rechnung.

GEPRUEFT WIRD BYTEWEISE: Ausser dem einen Wert (der Liste ``regeln`` oder ``farmgebiete``)
darf sich in der Datei nichts aendern - kein Kommentar, kein Zeilenende.
"""
from __future__ import annotations

import re
from pathlib import Path

import pytest
import yaml

WURZEL = Path(__file__).resolve().parents[1]
CONFIG_PLUGIN = WURZEL / "freimarken" / "paper" / "src" / "main" / "resources" / "config.yml"
FARMREGEL_JAVA = (WURZEL / "freimarken" / "core" / "src" / "main" / "java" / "de"
                  / "freimarken" / "kern" / "Farmregel.java")


def _farmabschnitt() -> str:
    """Der Abschnitt farmschutz aus der ausgelieferten Datei - von seiner Zeile bis zum Ende."""
    text = CONFIG_PLUGIN.read_text(encoding="utf-8")
    anfang = text.index("\nfarmschutz:\n") + 1
    ende = text.index("# BAHN-V45:", anfang)
    return text[anfang:ende]


KOPF = """# Freimarken - Einstellungen
# Diese Zeile muss das Speichern ueberleben.
welten:
  hochwald:
    art: normal
  kornmark:
    art: normal
  nether:
    art: normal

"""
ENDE = """
# Eine Zeile hinter dem Abschnitt.
handel:
  zeilen-je-seite: 10
"""


def _datei(zeilenende: str = "\n", abschnitt: str | None = None) -> str:
    text = KOPF + (abschnitt if abschnitt is not None else _farmabschnitt()) + ENDE
    return text.replace("\n", zeilenende) if zeilenende != "\n" else text


def _server(tmp_path, text: str):
    from app.models.server import Server

    basis = tmp_path / "s"
    (basis / "plugins" / "Freimarken").mkdir(parents=True, exist_ok=True)
    (basis / "server.properties").write_text("level-name=world\n", encoding="utf-8")
    datei = basis / "plugins" / "Freimarken" / "config.yml"
    with open(datei, "w", encoding="utf-8", newline="") as offen:
        offen.write(text)
    return Server(name="s", slug="s", server_type="paper", mc_version="26.3",
                  base_path=str(basis), port=25999), datei


def _dienst():
    from app.services import freimarken_farmschutz_service as dienst
    return dienst


# ------------------------------------------------------- Die Tafel gleicht dem Plugin


def test_die_regeltafel_gleicht_farmregel_java():
    """Eine neue Regel im Plugin macht diese Probe rot, bis sie im Manager steht."""
    if not FARMREGEL_JAVA.exists():
        pytest.skip("Farmregel.java liegt nicht neben dem Manager")
    quelle = FARMREGEL_JAVA.read_text(encoding="utf-8")
    muster = re.compile(r'^\s+[A-Z_]+\("([a-z-]+)",\s*Bereich\.(\w+),\s*(true|false)\)',
                        re.MULTILINE)
    java = [(n, {"WESEN": "Wesen", "DORF": "Dorf", "PFLANZEN": "Pflanzen"}[b], a == "true")
            for n, b, a in muster.findall(quelle)]
    assert len(java) >= 29
    dienst = _dienst()
    assert [(n, b, a) for n, b, a, _ in dienst.REGELN] == java


def test_ab_werk_gleicht_der_ausgelieferten_liste():
    geladen = yaml.safe_load(_datei())
    assert geladen["farmschutz"]["regeln"] == _dienst().AB_WERK


# ------------------------------------------------------------------------ Lesen


def test_lesen_zeigt_an_und_aus(tmp_path):
    server, _ = _server(tmp_path, _datei())
    stand = _dienst().lies_regeln(server)
    an = {s["name"] for s in stand["schalter"] if s["an"]}
    aus = {s["name"] for s in stand["schalter"] if not s["an"]}
    assert an == set(_dienst().AB_WERK)
    assert {"zucht", "nachschub", "neuwurf", "handel", "heilen", "handels-xp",
            "wanderhaendler", "herkunft", "spawner-ertrag"} == aus
    assert stand["unbekannt"] == []
    assert len(stand["schalter"]) == len(_dienst().REGELN)


# --------------------------------------------------------------------- Schreiben


def _ausserhalb(text: str, pfad: tuple[str, ...]) -> tuple[str, str]:
    """Der Text vor und hinter dem Knoten - muss ein Schreiben ueberleben."""
    dienst = _dienst()
    knoten = dienst._knoten(text, pfad)
    return text[:knoten.start_mark.index], text[knoten.end_mark.index:]


def test_einschalten_und_ausschalten_aendert_nur_die_liste(tmp_path):
    dienst = _dienst()
    vorher = _datei()
    server, datei = _server(tmp_path, vorher)
    an = [n for n in dienst.AB_WERK if n != "schur"] + ["zucht"]
    ergebnis = dienst.setze_regeln(server, an)
    assert ergebnis["geschrieben"] is True
    assert ergebnis["eingeschaltet"] == ["zucht"]
    assert ergebnis["ausgeschaltet"] == ["schur"]
    nachher = datei.read_bytes().decode("utf-8")
    assert _ausserhalb(vorher, dienst.PFAD_REGELN) == _ausserhalb(nachher, dienst.PFAD_REGELN)
    geladen = yaml.safe_load(nachher)
    assert set(geladen["farmschutz"]["regeln"]) == set(an)
    # Reihenfolge der Tafel, nicht der Klicks.
    namen = dienst.NAMEN
    gelesen = geladen["farmschutz"]["regeln"]
    assert gelesen == sorted(gelesen, key=namen.index)
    # Alles andere der Datei ist unveraendert.
    soll = yaml.safe_load(vorher)
    soll["farmschutz"]["regeln"] = gelesen
    assert geladen == soll


def test_alle_aus_und_alle_an(tmp_path):
    dienst = _dienst()
    server, datei = _server(tmp_path, _datei())
    dienst.setze_regeln(server, [])
    assert yaml.safe_load(datei.read_text(encoding="utf-8"))["farmschutz"]["regeln"] == []
    dienst.setze_regeln(server, dienst.NAMEN)
    assert yaml.safe_load(datei.read_text(encoding="utf-8"))["farmschutz"]["regeln"] \
        == dienst.NAMEN


def test_ohne_aenderung_bleibt_die_datei_byteweise_gleich(tmp_path):
    dienst = _dienst()
    server, datei = _server(tmp_path, _datei())
    vorher = datei.read_bytes()
    ergebnis = dienst.setze_regeln(server, dienst.AB_WERK)
    assert ergebnis["geschrieben"] is False
    assert datei.read_bytes() == vorher


def test_crlf_bleibt_crlf(tmp_path):
    dienst = _dienst()
    server, datei = _server(tmp_path, _datei("\r\n"))
    roh = datei.read_bytes()
    assert roh.count(b"\r\n") > 50 and roh.count(b"\n") == roh.count(b"\r\n")
    dienst.setze_regeln(server, dienst.AB_WERK + ["zucht", "handel"])
    neu = datei.read_bytes()
    assert neu.count(b"\n") == neu.count(b"\r\n"), "ein nacktes LF ist dazugekommen"
    assert b"zucht" in neu


def test_ein_unbekannter_name_wird_abgewiesen_und_nichts_geschrieben(tmp_path):
    dienst = _dienst()
    server, datei = _server(tmp_path, _datei())
    vorher = datei.read_bytes()
    with pytest.raises(dienst.FarmschutzFehler) as fehler:
        dienst.setze_regeln(server, dienst.AB_WERK + ["kolbenernte2"])
    assert "kolbenernte2" in str(fehler.value)
    assert datei.read_bytes() == vorher


def test_ein_veralteter_stand_wird_abgewiesen(tmp_path):
    dienst = _dienst()
    server, datei = _server(tmp_path, _datei())
    stand = dienst.lies_regeln(server)["stand"]
    dienst.setze_regeln(server, dienst.AB_WERK + ["zucht"])   # jemand anders war schneller
    vorher = datei.read_bytes()
    with pytest.raises(dienst.FarmschutzFehler) as fehler:
        dienst.setze_regeln(server, dienst.AB_WERK, stand=stand)
    assert "geaendert" in str(fehler.value)
    assert datei.read_bytes() == vorher


def test_unbekannte_namen_in_der_datei_werden_gezeigt_und_beim_speichern_entfernt(tmp_path):
    dienst = _dienst()
    abschnitt = _farmabschnitt().replace("regeln: [ertrag,", "regeln: [tippfehler, ertrag,", 1)
    server, datei = _server(tmp_path, _datei(abschnitt=abschnitt))
    stand = dienst.lies_regeln(server)
    assert stand["unbekannt"] == ["tippfehler"]
    ergebnis = dienst.setze_regeln(server, dienst.AB_WERK, stand=stand["stand"])
    assert ergebnis["verworfen"] == ["tippfehler"]
    assert "tippfehler" not in datei.read_text(encoding="utf-8")


# -------------------------------------------------------------------- Farmgebiete


def test_gebiete_ab_werk_leer(tmp_path):
    server, _ = _server(tmp_path, _datei())
    stand = _dienst().lies_gebiete(server)
    assert stand["gebiete"] == [] and stand["unlesbar"] == []
    assert stand["welten"] == ["hochwald", "kornmark", "nether"]


def _gebiet(name="eisenfarm", welt="hochwald", von=(10, 60, 20), bis=(0, 70, 5)):
    return {"name": name, "welt": welt, "von": list(von), "bis": list(bis)}


def test_gebiet_anlegen_ordnet_die_ecken_und_aendert_nur_den_knoten(tmp_path):
    dienst = _dienst()
    vorher = _datei()
    server, datei = _server(tmp_path, vorher)
    ergebnis = dienst.setze_gebiete(server, [_gebiet(), _gebiet("xp-farm", "nether",
                                                                (-5, 30, -5), (5, 40, 5))])
    assert ergebnis["geschrieben"] is True
    nachher = datei.read_bytes().decode("utf-8")
    assert _ausserhalb(vorher, dienst.PFAD_GEBIETE) == _ausserhalb(nachher, dienst.PFAD_GEBIETE)
    geladen = yaml.safe_load(nachher)["farmschutz"]["farmgebiete"]
    assert geladen == {
        "eisenfarm": {"welt": "hochwald", "von": [0, 60, 5], "bis": [10, 70, 20]},
        "xp-farm": {"welt": "nether", "von": [-5, 30, -5], "bis": [5, 40, 5]}}
    # Zurueck gelesen ist es dasselbe.
    assert dienst.lies_gebiete(server)["gebiete"] == [
        {"name": "eisenfarm", "welt": "hochwald", "von": [0, 60, 5], "bis": [10, 70, 20]},
        {"name": "xp-farm", "welt": "nether", "von": [-5, 30, -5], "bis": [5, 40, 5]}]
    soll = yaml.safe_load(vorher)
    soll["farmschutz"]["farmgebiete"] = geladen
    assert yaml.safe_load(nachher) == soll


def test_alle_gebiete_entfernen_gibt_wieder_die_leere_karte(tmp_path):
    dienst = _dienst()
    vorher = _datei()
    server, datei = _server(tmp_path, vorher)
    dienst.setze_gebiete(server, [_gebiet()])
    dienst.setze_gebiete(server, [])
    assert datei.read_bytes().decode("utf-8") == vorher


def test_die_listenform_der_datei_bleibt_eine_liste(tmp_path):
    dienst = _dienst()
    abschnitt = _farmabschnitt().replace("farmgebiete: {}", "farmgebiete: []")
    server, datei = _server(tmp_path, _datei(abschnitt=abschnitt))
    dienst.setze_gebiete(server, [_gebiet()])
    geladen = yaml.safe_load(datei.read_text(encoding="utf-8"))["farmschutz"]["farmgebiete"]
    assert geladen == [{"name": "eisenfarm", "welt": "hochwald", "von": [0, 60, 5],
                        "bis": [10, 70, 20]}]
    assert dienst.lies_gebiete(server)["als_liste"] is True


@pytest.mark.parametrize("gebiet,wort", [
    (_gebiet(name="Eisen Farm"), "Name"),
    (_gebiet(name=""), "Name"),
    (_gebiet(welt="gibtsnicht"), "welten"),
    (_gebiet(von=(1, 2)), "drei"),
    (_gebiet(bis=(1, 2, 99_999_999)), "drei"),
])
def test_ein_schlechtes_gebiet_wird_abgewiesen(tmp_path, gebiet, wort):
    dienst = _dienst()
    server, datei = _server(tmp_path, _datei())
    vorher = datei.read_bytes()
    with pytest.raises(dienst.FarmschutzFehler) as fehler:
        dienst.setze_gebiete(server, [gebiet])
    assert wort in str(fehler.value)
    assert datei.read_bytes() == vorher


def test_doppelter_name_wird_abgewiesen(tmp_path):
    dienst = _dienst()
    server, datei = _server(tmp_path, _datei())
    with pytest.raises(dienst.FarmschutzFehler) as fehler:
        dienst.setze_gebiete(server, [_gebiet(), _gebiet()])
    assert "doppelt" in str(fehler.value)


def test_ein_gebiet_in_der_form_x_z_geht_beim_speichern_nicht_verloren(tmp_path):
    """[R49b, G49b] Das Plugin liest [x, z] (ganze Hoehe); der Manager darf es nicht verlieren."""
    dienst = _dienst()
    abschnitt = _farmabschnitt().replace(
        "farmgebiete: {}",
        "farmgebiete: {flach: {welt: hochwald, von: [10, 20], bis: [0, 5]}}")
    server, datei = _server(tmp_path, _datei(abschnitt=abschnitt))
    stand = dienst.lies_gebiete(server)
    assert stand["unlesbar"] == []
    assert stand["gebiete"] == [{"name": "flach", "welt": "hochwald", "von": [10, 20],
                                 "bis": [0, 5]}]
    # Ein zweites Gebiet anlegen: das flache muss stehen bleiben (geordnete Ecken).
    dienst.setze_gebiete(server, stand["gebiete"] + [_gebiet()], stand=stand["stand"])
    geladen = yaml.safe_load(datei.read_text(encoding="utf-8"))["farmschutz"]["farmgebiete"]
    assert geladen["flach"] == {"welt": "hochwald", "von": [0, 5], "bis": [10, 20]}
    assert geladen["eisenfarm"]["von"] == [0, 60, 5]
    # Gemischte Ecken (zwei und drei Zahlen) werden abgewiesen, nichts geschrieben.
    vorher = datei.read_bytes()
    with pytest.raises(dienst.FarmschutzFehler):
        dienst.setze_gebiete(server, [_gebiet(von=(1, 2))])
    assert datei.read_bytes() == vorher


def test_punkt_mit_zwei_zahlen_nur_flach():
    dienst = _dienst()
    assert dienst.parse_punkt("5 -7", "x", flach=True) == [5, -7]
    with pytest.raises(dienst.FarmschutzFehler):
        dienst.parse_punkt("5 -7", "x")


@pytest.mark.parametrize("roh,erwartet", [
    ("1 2 3", [1, 2, 3]), ("1,2,3", [1, 2, 3]), (" -5 ; 64 ; 7 ", [-5, 64, 7]),
])
def test_punkte_lesen_sich(roh, erwartet):
    assert _dienst().parse_punkt(roh, "x") == erwartet


@pytest.mark.parametrize("roh", ["", "1 2", "1 2 3 4", "a b c", "1.5 2 3"])
def test_schlechte_punkte_klagen(roh):
    dienst = _dienst()
    with pytest.raises(dienst.FarmschutzFehler):
        dienst.parse_punkt(roh, "Gebiet")


# ------------------------------------------------------------------- Die Seiten


def _aufbau(client, tmp_path, *, name, port, rolle="admin", can_edit_files=True,
            text=None):
    from app.core.security import hash_password
    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.models.server_permission import ServerPermission
    from app.models.user import User

    basis = tmp_path / name
    (basis / "plugins" / "Freimarken").mkdir(parents=True, exist_ok=True)
    (basis / "server.properties").write_text("level-name=world\n", encoding="utf-8")
    datei = basis / "plugins" / "Freimarken" / "config.yml"
    with open(datei, "w", encoding="utf-8", newline="") as offen:
        offen.write(text if text is not None else _datei())
    with SessionLocal() as db:
        person = User(username=name, password_hash=hash_password("Egal12345!"),
                      role=rolle, is_active=True)
        db.add(person)
        db.commit()
        db.refresh(person)
        server = Server(name=name, slug=name, server_type="paper", mc_version="26.3",
                        base_path=str(basis), port=port, status="stopped",
                        start_mode="command", start_command="java -jar server.jar",
                        freimarken_enabled=True)
        db.add(server)
        db.commit()
        db.refresh(server)
        db.add(ServerPermission(user_id=person.id, server_id=server.id, can_view=True,
                                can_console=False, can_restart=False,
                                can_edit_files=can_edit_files, can_manage=False))
        db.commit()
        server_id = server.id
    assert client.post("/login", data={"username": name, "password": "Egal12345!"},
                       follow_redirects=False).status_code == 303
    return server_id, datei


def test_die_seite_zeigt_schalter_und_gebiete_aber_keine_listenfelder(client, tmp_path):
    server_id, _ = _aufbau(client, tmp_path, name="fsseite", port=25801)
    antwort = client.get("/freimarken/" + str(server_id) + "/farmschutz")
    assert antwort.status_code == 200
    text = antwort.text
    assert "Schalter je Regel" in text and "Farmgebiete" in text
    assert 'name="regel:kolbenernte"' in text
    assert 'name="regel:zucht"' in text
    # Die Listenstellen laufen nicht mehr durch das Feldformular (zwei Schreiber).
    assert "feld:farmschutz.regeln[" not in text
    assert "feld:farmschutz.farmgebiete" not in text
    # Die einzeiligen Werte bleiben im Formular.
    assert "feld:farmschutz.spawner.vorrat" in text
    assert "feld:farmschutz.pflanzen.handspur.ticks" in text


def test_ein_moderator_sieht_die_schalter_aber_nicht_den_knopf(client, tmp_path):
    server_id, _ = _aufbau(client, tmp_path, name="fsmod", port=25802, rolle="moderator")
    antwort = client.get("/freimarken/" + str(server_id) + "/farmschutz")
    assert antwort.status_code == 200
    assert "Regeln speichern" not in antwort.text
    assert "Farmgebiete speichern" not in antwort.text


@pytest.mark.parametrize("pfad", ["regeln", "gebiete"])
def test_ein_moderator_darf_nicht_schreiben(client, tmp_path, pfad):
    server_id, datei = _aufbau(client, tmp_path, name="fsmod" + pfad, port=25803,
                               rolle="moderator")
    vorher = datei.read_bytes()
    antwort = client.post("/freimarken/" + str(server_id) + "/farmschutz/" + pfad,
                          data={"regel:zucht": "on", "grund": "Versuch"},
                          follow_redirects=False)
    assert antwort.status_code == 403
    assert datei.read_bytes() == vorher


@pytest.mark.parametrize("pfad", ["regeln", "gebiete"])
def test_ein_admin_ohne_dateirecht_darf_nicht_schreiben(client, tmp_path, pfad):
    server_id, datei = _aufbau(client, tmp_path, name="fsohne" + pfad, port=25804,
                               can_edit_files=False)
    vorher = datei.read_bytes()
    antwort = client.post("/freimarken/" + str(server_id) + "/farmschutz/" + pfad,
                          data={"regel:zucht": "on", "grund": "Versuch"},
                          follow_redirects=False)
    assert antwort.status_code == 403
    assert datei.read_bytes() == vorher


def test_ohne_anmeldung_fuehrt_das_schreiben_auf_login(client):
    for pfad in ("regeln", "gebiete"):
        antwort = client.post("/freimarken/1/farmschutz/" + pfad, data={},
                              follow_redirects=False)
        assert antwort.status_code == 303 and antwort.headers["location"] == "/login"


def test_ein_admin_schaltet_eine_regel_ein_und_es_steht_im_protokoll(client, tmp_path):
    from app.db.session import SessionLocal
    from app.models.audit_log import AuditLog

    dienst = _dienst()
    server_id, datei = _aufbau(client, tmp_path, name="fsadmin", port=25805)
    seite = client.get("/freimarken/" + str(server_id) + "/farmschutz").text
    stand = re.search(r'name="stand" value="([0-9a-f]+)"', seite).group(1)
    daten = {"regel:" + n: "on" for n in dienst.AB_WERK if n != "schur"}
    daten["regel:zucht"] = "on"
    daten.update({"stand": stand, "grund": "Dorf-Zucht Probe 4711"})
    antwort = client.post("/freimarken/" + str(server_id) + "/farmschutz/regeln",
                          data=daten, follow_redirects=False)
    assert antwort.status_code == 303
    geladen = yaml.safe_load(datei.read_text(encoding="utf-8"))["farmschutz"]["regeln"]
    assert "zucht" in geladen and "schur" not in geladen
    with SessionLocal() as db:
        zeilen = [e for e in db.query(AuditLog).all() if e.action == "freimarken.stammdaten"]
    assert len(zeilen) == 1
    assert "farmschutz.regeln" in zeilen[0].details
    assert "Dorf-Zucht Probe 4711" in zeilen[0].details


def test_eine_unbekannte_regel_aus_dem_formular_schreibt_nichts(client, tmp_path):
    server_id, datei = _aufbau(client, tmp_path, name="fsfalsch", port=25806)
    vorher = datei.read_bytes()
    antwort = client.post("/freimarken/" + str(server_id) + "/farmschutz/regeln",
                          data={"regel:erfunden": "on", "grund": "x"},
                          follow_redirects=False)
    assert antwort.status_code == 303
    assert datei.read_bytes() == vorher


def test_ein_admin_legt_ein_gebiet_an_und_entfernt_es_wieder(client, tmp_path):
    from app.db.session import SessionLocal
    from app.models.audit_log import AuditLog

    server_id, datei = _aufbau(client, tmp_path, name="fsgebiet", port=25807)
    seite = client.get("/freimarken/" + str(server_id) + "/farmschutz").text
    stand = re.search(r'id="farm-gebiete".*?name="stand" value="([0-9a-f]+)"', seite,
                      re.S).group(1)
    antwort = client.post(
        "/freimarken/" + str(server_id) + "/farmschutz/gebiete",
        data={"stand": stand, "grund": "Eisenfarm", "gebiet_name": ["eisenfarm"],
              "gebiet_welt": ["hochwald"], "gebiet_von": ["10 60 20"],
              "gebiet_bis": ["0 70 5"]},
        follow_redirects=False)
    assert antwort.status_code == 303
    geladen = yaml.safe_load(datei.read_text(encoding="utf-8"))["farmschutz"]["farmgebiete"]
    assert geladen == {"eisenfarm": {"welt": "hochwald", "von": [0, 60, 5],
                                     "bis": [10, 70, 20]}}
    seite = client.get("/freimarken/" + str(server_id) + "/farmschutz").text
    assert 'value="eisenfarm"' in seite and 'value="0 60 5"' in seite
    stand = re.search(r'id="farm-gebiete".*?name="stand" value="([0-9a-f]+)"', seite,
                      re.S).group(1)
    client.post("/freimarken/" + str(server_id) + "/farmschutz/gebiete",
                data={"stand": stand, "grund": "weg", "gebiet_name": ["eisenfarm", ""],
                      "gebiet_welt": ["hochwald", "hochwald"],
                      "gebiet_von": ["0 60 5", ""], "gebiet_bis": ["10 70 20", ""],
                      "loeschen": ["0"]},
                follow_redirects=False)
    geladen = yaml.safe_load(datei.read_text(encoding="utf-8"))["farmschutz"]["farmgebiete"]
    assert geladen == {}
    with SessionLocal() as db:
        zeilen = [e for e in db.query(AuditLog).all() if e.action == "freimarken.stammdaten"]
    assert len(zeilen) == 2
    assert all("farmschutz.farmgebiete" in z.details for z in zeilen)
    assert "eisenfarm(hochwald 0 60 5 .. 10 70 20)" in zeilen[0].details + zeilen[1].details


def test_schlechte_ecken_aus_dem_formular_schreiben_nichts(client, tmp_path):
    server_id, datei = _aufbau(client, tmp_path, name="fsecken", port=25808)
    vorher = datei.read_bytes()
    client.post("/freimarken/" + str(server_id) + "/farmschutz/gebiete",
                data={"grund": "x", "gebiet_name": ["a"], "gebiet_welt": ["hochwald"],
                      "gebiet_von": ["1 2"], "gebiet_bis": ["3 4 5"]},
                follow_redirects=False)
    assert datei.read_bytes() == vorher


def test_die_listen_standen_im_json_zwilling_weiter_unveraendert(client, tmp_path):
    """Der JSON-Zwilling zeigt weiter alles - nur die HTML-Seite filtert die Listenfelder."""
    server_id, _ = _aufbau(client, tmp_path, name="fsjson", port=25809, rolle="moderator")
    antwort = client.get("/api/freimarken/" + str(server_id) + "/farmschutz")
    assert antwort.status_code == 200
    pfade = [f["pfad"] for g in antwort.json()["gruppen"] for f in g["felder"]]
    assert "farmschutz.spawner.vorrat" in pfade
