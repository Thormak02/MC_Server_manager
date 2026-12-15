"""Weltumzug der Grundstuecksstadt [U44, Nutzerentscheid 12.12.2026].

UMZUG-ALT-DATEI: Diese Proben nennen den alten Namen als QUELLE - die mechanische
Umbenennung laesst die Datei aus (sonst stuende neu gegen neu, und jede Probe waere mit und
ohne Umzug gruen).
"""
from __future__ import annotations

import zipfile
from pathlib import Path

import yaml

from app.services import live_start_service as L

ALT, NEU = "marktstadt", "markstadt"

VORGABE_NEU = """\
welten:
  markstadt:
    art: raster
    anzeigename: "Markstadt"
  altfurt:
    art: flach
    anzeigename: "Altfurt"
"""

VORGABE_ALT = VORGABE_NEU.replace(NEU, ALT).replace('"Markstadt"', '"Marktstadt"')

LIVE = """\
# Kopf: die marktstadt bleibt im Kommentar stehen
bauten:
  torhaeuser:
    ost:
      links: marktstadt   # eigene Wahl
      rechts: freistaedte
  dioramen:
    marktstadt:
      - stone_bricks
chunkgrenzen:
  welten: [marktstadt, altfurt, nebenmarktstadt]
schutz:
  marktstadt: [explosion, feuer]
  liste:
    - marktstadt
    - "freimarken:marktstadt"
laeden:
  welt: altfurt
  notiz: "die marktstadt im Text bleibt"
welten:
  marktstadt:
    art: raster
    # Wie die Welt im Menue heisst.
    anzeigename: "Marktstadt"
    kante: 3000
  altfurt:
    art: flach
"""


def _server(tmp_path, live=LIVE, vorgabe=VORGABE_NEU):
    basis = tmp_path / "44u-server"
    (basis / "plugins" / "Freimarken").mkdir(parents=True)
    (basis / L.CONFIG).write_bytes(live.replace("\n", "\r\n").encode("utf-8"))
    with zipfile.ZipFile(basis / L.JAR, "w") as jar:
        jar.writestr("config.yml", vorgabe)
    (basis / "server.properties").write_text("level-name=44u-welt\n", encoding="utf-8")
    return type("S", (), {"base_path": str(basis), "name": "44u-server",
                          "freimarken_enabled": True})(), basis


def _umzug():
    return [{"von": ALT, "nach": NEU, "anzeigename-von": "Marktstadt"}]


def test_44u_p1_config_zieht_textweise_um_kommentare_und_fremdes_bleiben(tmp_path):
    server, basis = _server(tmp_path)
    zeilen = L.weltumzug_vor_dem_start(server, umzuege=_umzug())
    roh = (basis / L.CONFIG).read_bytes().decode("utf-8")
    assert "\r\n" in roh and "\n" not in roh.replace("\r\n", "")
    daten = yaml.safe_load(roh)
    assert list(daten["welten"]) == [NEU, "altfurt"]
    assert daten["welten"][NEU] == {"art": "raster", "anzeigename": "Markstadt", "kante": 3000}
    assert daten["bauten"]["torhaeuser"]["ost"]["links"] == NEU
    assert list(daten["bauten"]["dioramen"]) == [NEU]
    assert daten["chunkgrenzen"]["welten"] == [NEU, "altfurt", "nebenmarktstadt"]
    assert daten["schutz"][NEU] == ["explosion", "feuer"]
    assert daten["schutz"]["liste"] == [NEU, "freimarken:" + NEU]
    assert daten["laeden"]["notiz"] == "die marktstadt im Text bleibt"
    # Kommentare bleiben, auch wo sie den alten Namen nennen.
    assert "# Kopf: die marktstadt bleibt im Kommentar stehen" in roh
    assert "links: markstadt   # eigene Wahl" in roh
    assert "    # Wie die Welt im Menue heisst." in roh
    assert any("config.yml: Welt marktstadt heisst jetzt markstadt" in z for z in zeilen)
    assert list((basis / "plugins" / "Freimarken").glob("config.yml.vor-weltumzug-*"))
    merker = (basis / L.NACHTRAG_DATEI).read_text(encoding="utf-8").split()
    assert "weltumzug:marktstadt->markstadt" in merker
    # Zweiter Start: nichts mehr.
    assert L.weltumzug_vor_dem_start(server, umzuege=_umzug()) == []
    assert (basis / L.CONFIG).read_bytes().decode("utf-8") == roh


def test_44u_p2_eigener_anzeigename_bleibt(tmp_path):
    server, basis = _server(tmp_path, live=LIVE.replace('"Marktstadt"', '"Meine Stadt"'))
    L.weltumzug_vor_dem_start(server, umzuege=_umzug())
    daten = yaml.safe_load((basis / L.CONFIG).read_bytes().decode("utf-8"))
    assert daten["welten"][NEU]["anzeigename"] == "Meine Stadt"


def test_44u_p3_altes_jar_schreibt_nichts_um(tmp_path):
    server, basis = _server(tmp_path, vorgabe=VORGABE_ALT)
    welt = basis / "44u-welt" / "dimensions" / "freimarken" / ALT
    welt.mkdir(parents=True)
    vorher = (basis / L.CONFIG).read_bytes()
    assert L.weltumzug_vor_dem_start(server, umzuege=_umzug()) == []
    assert (basis / L.CONFIG).read_bytes() == vorher
    assert welt.is_dir() and not (basis / L.NACHTRAG_DATEI).exists()


def test_44u_p4_beide_welten_in_der_config_nur_meldung(tmp_path):
    live = LIVE + "  markstadt:\n    art: raster\n"
    server, basis = _server(tmp_path, live=live)
    vorher = (basis / L.CONFIG).read_bytes()
    zeilen = L.weltumzug_vor_dem_start(server, umzuege=_umzug())
    assert any("UND welten.markstadt" in z for z in zeilen)
    assert (basis / L.CONFIG).read_bytes() == vorher
    assert not (basis / L.NACHTRAG_DATEI).exists()


def test_44u_p5_weltordner_merker_und_weltarten_ziehen_mit(tmp_path):
    server, basis = _server(tmp_path)
    welt = basis / "44u-welt" / "dimensions" / "freimarken" / ALT
    (welt / "region").mkdir(parents=True)
    (welt / "uid.dat").write_bytes(b"0123456789abcdef")
    (basis / L.SCHLUESSEL_DATEI).write_text(
        "welten\nwelten.marktstadt\nwelten.marktstadt.art\nwelten.nebenmarktstadt\n",
        encoding="utf-8")
    (basis / L.WELTARTEN).write_text("altfurt: flach\nmarktstadt: raster\n", encoding="utf-8")
    zeilen = L.weltumzug_vor_dem_start(server, umzuege=_umzug())
    neu = basis / "44u-welt" / "dimensions" / "freimarken" / NEU
    assert not welt.exists() and (neu / "uid.dat").read_bytes() == b"0123456789abcdef"
    assert any("Weltordner marktstadt -> markstadt" in z for z in zeilen)
    assert (basis / L.SCHLUESSEL_DATEI).read_text(encoding="utf-8").split() == [
        "welten", "welten.markstadt", "welten.markstadt.art", "welten.nebenmarktstadt"]
    assert yaml.safe_load((basis / L.WELTARTEN).read_text(encoding="utf-8")) == {
        "altfurt": "flach", NEU: "raster"}
    # Steht der neue Ordner schon da, bleibt beides - nur eine Meldung.
    (welt / "region").mkdir(parents=True)
    zeilen = L.weltumzug_vor_dem_start(server, umzuege=_umzug())
    assert welt.is_dir() and any("liegt noch neben" in z for z in zeilen)


def test_44u_p6_tore_sprache_und_bluemap(tmp_path):
    server, basis = _server(tmp_path)
    (basis / L.TORE).write_text("tore:\n  marktstadt:\n    wo: \"Osttor\"\n"
                                "    von: [106, -60, -4]\n  freistaedte:\n    wo: x\n",
                                encoding="utf-8")
    (basis / L.SPRACHE).write_text("parzelle:\n  nicht-in-der-marktstadt: \"<warnung>Nur in der "
                                   "Marktstadt.</warnung>\"\n", encoding="utf-8")
    (basis / L.WEGWEISER).write_text(
        "welt: altfurt\nziele:\n  marktstadt:\n    name: \"Marktstadt\"\n    art: portal\n"
        "  kornmark:\n    art: portal\n", encoding="utf-8")
    karten = basis / "plugins" / "BlueMap" / "maps"
    karten.mkdir(parents=True)
    (karten / "world_freimarken_marktstadt.conf").write_text(
        'name: "Marktstadt"\r\ndimension: "freimarken:marktstadt"\r\nsorting: 1\r\n',
        encoding="utf-8", newline="")
    (karten / "world.conf").write_text('dimension: "minecraft:overworld"\n', encoding="utf-8")
    L.weltumzug_vor_dem_start(server, umzuege=_umzug())
    tore = yaml.safe_load((basis / L.TORE).read_text(encoding="utf-8"))
    assert list(tore["tore"]) == [NEU, "freistaedte"]
    weg = yaml.safe_load((basis / L.WEGWEISER).read_text(encoding="utf-8"))
    assert list(weg["ziele"]) == [NEU, "kornmark"] and weg["welt"] == "altfurt"
    sprache = yaml.safe_load((basis / L.SPRACHE).read_text(encoding="utf-8"))
    # Der Schluessel zieht um, der Satz des Betreibers bleibt sein Satz.
    assert sprache == {"parzelle": {"nicht-in-der-markstadt":
                                    "<warnung>Nur in der Marktstadt.</warnung>"}}
    assert not (karten / "world_freimarken_marktstadt.conf").exists()
    text = (karten / "world_freimarken_markstadt.conf").read_bytes().decode("utf-8")
    assert 'dimension: "freimarken:markstadt"' in text and "\r\n" in text
    assert 'name: "Marktstadt"' in text
    assert (karten / "world.conf").read_text(encoding="utf-8") == 'dimension: "minecraft:overworld"\n'


def test_44u_p7_haken_zieht_zuerst_um_kein_zweiter_block(tmp_path, monkeypatch):
    monkeypatch.setattr(L, "bauseite_vor_dem_start", lambda server: [])
    # welten ist eine Sammlung (dort traegt der Abgleich nie ganze Eintraege nach); schutz
    # NICHT - stuende der Umzug hinter dem Abgleich, kaeme schutz.markstadt als neuer Schluessel
    # neben schutz.marktstadt, und der Umzug scheiterte danach fuer immer (gemessen).
    vorgabe = (VORGABE_NEU.replace("    art: raster\n", "    art: raster\n    kante: 3000\n")
               + "schutz:\n  markstadt: [explosion]\n  altfurt: [feuer]\n")
    server, basis = _server(tmp_path, vorgabe=vorgabe)
    # Der zuletzt gesehene Jar kannte die Welt unter dem alten Namen.
    (basis / L.SCHLUESSEL_DATEI).write_text(
        "welten\nwelten.marktstadt\nwelten.marktstadt.art\nwelten.marktstadt.anzeigename\n"
        "welten.altfurt\nwelten.altfurt.art\nwelten.altfurt.anzeigename\n"
        "schutz\nschutz.marktstadt\nschutz.altfurt\n", encoding="utf-8")
    monkeypatch.setattr(L, "lies_weltumzuege", lambda: _umzug())
    L.vor_dem_start(None, server)
    daten = yaml.safe_load((basis / L.CONFIG).read_bytes().decode("utf-8"))
    assert list(daten["welten"]) == [NEU, "altfurt"]
    assert daten["welten"][NEU]["kante"] == 3000
    assert list(daten["schutz"]) == [NEU, "liste"]


def test_44u_p10_offener_umzug_setzt_abgleich_und_nachtrag_aus(tmp_path, monkeypatch):
    monkeypatch.setattr(L, "bauseite_vor_dem_start", lambda server: [])
    vorgabe = VORGABE_NEU + "schutz:\n  markstadt: [explosion]\n"
    # Beide Namen in der Datei: Der Umzug bleibt offen, nichts wird geschrieben.
    live = LIVE + "  markstadt:\n    art: raster\n"
    server, basis = _server(tmp_path, live=live, vorgabe=vorgabe)
    (basis / L.SCHLUESSEL_DATEI).write_text("welten\n", encoding="utf-8")
    monkeypatch.setattr(L, "lies_weltumzuege", lambda: _umzug())
    vorher = (basis / L.CONFIG).read_bytes()
    zeilen = L.vor_dem_start(None, server)
    assert any(z.startswith("Weltumzug marktstadt -> markstadt") for z in zeilen)
    assert "schluessel_vor_dem_start ausgesetzt - erst muss der Weltumzug gelingen." in zeilen
    assert "nachtrag_vor_dem_start ausgesetzt - erst muss der Weltumzug gelingen." in zeilen
    assert (basis / L.CONFIG).read_bytes() == vorher


def test_44u_p8_liste_im_repo_und_echte_config_ziehen_sauber_um():
    assert {"von": ALT, "nach": NEU, "anzeigename-von": "Marktstadt"} in L.lies_weltumzuege()
    wurzel = Path(L.__file__).resolve().parents[2]
    echt = (wurzel / "freimarken" / "paper" / "src" / "main" / "resources"
            / "config.yml").read_text(encoding="utf-8")
    if "welten:\n  " + ALT + ":" not in echt:
        return  # nach der mechanischen Umbenennung: die Vorgabe traegt schon den neuen Namen
    neu = L.ziehe_welt_um(echt, ALT, NEU, anzeige_von="Marktstadt", anzeige_nach="Markstadt")
    daten = yaml.safe_load(neu)
    assert daten["welten"][NEU]["anzeigename"] == "Markstadt"
    # Im Inhalt (ohne Kommentare) steht der alte Name nirgends mehr als ganzes Wort.
    rest = [z for z in neu.split("\n")
            if L._name_muster(ALT).search(L._code_und_kommentar(z)[0])]
    assert rest == []


def test_44u_p9_kaputte_config_ohne_alten_namen_bleibt_stumm(tmp_path):
    # Die kaputte Datei meldet der Schluesselabgleich; der Umzug liest sie gar nicht erst.
    server, basis = _server(tmp_path, live="a: [\n")
    assert L.weltumzug_vor_dem_start(server, umzuege=_umzug()) == []
    server, basis = _server(tmp_path / "zwei", live="welten:\n  marktstadt: [\n")
    zeilen = L.weltumzug_vor_dem_start(server, umzuege=_umzug())
    assert len(zeilen) == 1 and "gescheitert (" in zeilen[0]
    assert not (basis / L.NACHTRAG_DATEI).exists()


def test_44u_p11_raster_zaehlt_parzellen_unter_dem_alten_namen(tmp_path, monkeypatch):
    # [Merge 45, Befund Schluss] Erster Start mit neuem Jar: Der Umzug benennt den Ordner um,
    # der Nachtrag traegt das neue Raster ein - die Datenbank fuehrt die Parzellen aber noch
    # unter dem ALTEN Namen (Schritt 126 laeuft erst im Plugin, nach diesem Haken). Die
    # bewohnte Stadt darf darum nicht beiseitegelegt werden. Gefaelscht ist nur frage (nicht
    # _vergeben, dort liegt die Behebung); die Attrappe bindet die Werte wie SQLAlchemy.
    from sqlalchemy import text
    from sqlalchemy.dialects import mysql

    from app.services import freimarken_db_service

    monkeypatch.setattr(L, "bauseite_vor_dem_start", lambda server: [])
    monkeypatch.setattr(L, "lies_weltumzuege", lambda: _umzug())
    raster = "    raster:\n      parzelle-breite: 24\n      parzelle-tiefe: 32\n      weg: 7\n"
    vorgabe = VORGABE_NEU.replace("    art: raster\n", "    art: raster\n" + raster, 1)
    server, basis = _server(tmp_path, vorgabe=vorgabe)
    alt = basis / "44u-welt" / "dimensions" / "freimarken" / ALT
    (alt / "region").mkdir(parents=True)  # ohne Rasterstempel: die alte 64er-Welt
    db = [("parzellen", "freimarken:" + ALT)]  # was die Datenbank vor Schritt 126 fuehrt
    fragen = []

    def frage(server, sql, werte=None):
        # Kein assert hier: Ein Wurf endete im Schritt als "antwortet nicht", und der
        # Ordner bliebe auch ohne Behebung stehen.
        gebunden = set(text(sql).compile(dialect=mysql.pymysql.dialect()).params)
        namen = {(werte or {})[k] for k in gebunden if k in (werte or {})}
        fragen.append((gebunden, set(werte or {}), namen))
        tabelle = sql.split(" FROM ")[1].split()[0]
        return [{"n": sum(1 for t, w in db if t == tabelle and w in namen)}]

    monkeypatch.setattr(freimarken_db_service, "frage", frage)
    zeilen = L.vor_dem_start(None, server)
    neu = alt.with_name(NEU)
    assert not alt.exists() and (neu / "region").is_dir(), zeilen
    assert not list(basis.glob("raster-alt-*")), zeilen
    assert any("1 Grundstuecke/Parzellen vergeben" in z for z in zeilen), zeilen
    assert len(fragen) == len(L.VERGEBEN_TABELLEN), fragen
    for gebunden, alle, namen in fragen:
        assert gebunden == alle, "jeder Wert muss binden"
        assert namen == {NEU, "freimarken:" + NEU, ALT, "freimarken:" + ALT}
