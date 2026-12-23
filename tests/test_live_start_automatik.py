"""Live-Start bei jedem Update automatisch [E41, Nutzerentscheid 12.12.2026]."""
from __future__ import annotations

import zipfile
from pathlib import Path

import yaml

from app.services import live_start_service as L

VORGABE = """\
# Kopf
lotterie:
  an: true
  gewinne:
    niete:
      art: mark
      menge: 50
    # Der grosse Topf.
    topf:
      art: mark
      menge: 900
welten:
  markstadt:
    art: flach
    # Wie die Welt im Menue heisst.
    anzeigename: "Markstadt"
  hochwald:
    art: gewoehnlich
    anzeigename: "Hochwald"
# Ganz neu.
neuteil:
  schalter: false
"""

LIVE = """\
# Kopf
lotterie:
  an: false
  gewinne:
    niete:
      art: mark
      menge: 70
    goldmark:
      art: goldmark
      menge: 1
welten:
  markstadt:
    art: flach
  hochwald:
    art: gewoehnlich
    anzeigename: "Mein Wald"
"""


def test_41e_fehlende_schluessel_kommen_samt_kommentar_werte_bleiben():
    neu, dazu = L.ergaenze_schluessel(LIVE, VORGABE, set())
    assert sorted(dazu) == ["lotterie.gewinne.topf", "neuteil",
                            "welten.markstadt.anzeigename"]
    daten = yaml.safe_load(neu)
    assert daten["lotterie"]["an"] is False and daten["lotterie"]["gewinne"]["niete"]["menge"] == 70
    assert daten["welten"]["hochwald"]["anzeigename"] == "Mein Wald"
    assert daten["welten"]["markstadt"]["anzeigename"] == "Markstadt"
    assert "    # Der grosse Topf.\n    topf:" in neu
    assert "    # Wie die Welt im Menue heisst.\n    anzeigename:" in neu
    # Ein zweiter Lauf findet nichts mehr.
    assert L.ergaenze_schluessel(neu, VORGABE, set())[1] == []


def test_41e_einmal_angebotene_schluessel_kommen_nicht_wieder():
    neu, dazu = L.ergaenze_schluessel(LIVE, VORGABE, {"neuteil", "lotterie.gewinne.topf"})
    assert dazu == ["welten.markstadt.anzeigename"]
    assert "neuteil" not in yaml.safe_load(neu)


def test_41e_ausgemustert_nur_wenn_es_noch_passt():
    liste = [{"pfad": "lotterie.gewinne.goldmark", "nur-wenn": {"art": "goldmark"}}]
    neu, weg = L.entferne_ausgemustert(LIVE, VORGABE, liste)
    assert weg == ["lotterie.gewinne.goldmark"]
    assert "goldmark" not in yaml.safe_load(neu)["lotterie"]["gewinne"]
    # Der Betreiber hat den Namen neu belegt: bleibt.
    eigen = LIVE.replace("art: goldmark", "art: mark")
    assert L.entferne_ausgemustert(eigen, VORGABE, liste)[1] == []
    # Die Vorgabe kennt ihn (wieder): bleibt.
    assert L.entferne_ausgemustert(LIVE, VORGABE + "  goldmark: 1\n", [
        {"pfad": "neuteil.goldmark"}])[1] == []


def test_41e_liste_im_repo_nennt_den_goldmark_gewinn():
    pfade = [e["pfad"] for e in L.lies_ausgemustert()]
    assert "lotterie.gewinne.goldmark" in pfade
    vorgabe = yaml.safe_load(Path("freimarken/paper/src/main/resources/config.yml")
                             .read_text(encoding="utf-8"))
    for pfad in pfade:  # nichts Ausgemustertes steht noch in der Vorgabe
        assert L._hole(vorgabe, pfad.split(".")) is None, pfad


def test_50g_baustoffe_tuer_und_schild_ausgemustert():
    """[R50 G50] bauten.baustoffe.tuer/schild hatten keinen Verbraucher mehr: Der Manager
    entfernt sie aus einer laufenden config.yml, und die Vorgabe fuehrt sie nicht mehr."""
    pfade = [e["pfad"] for e in L.lies_ausgemustert()]
    assert "bauten.baustoffe.tuer" in pfade and "bauten.baustoffe.schild" in pfade
    live = "bauten:\n  welt: altfurt\n  baustoffe:\n    tuer: spruce_door\n    schild: oak_wall_sign\n"
    vorgabe = "bauten:\n  welt: altfurt\n"
    neu, weg = L.entferne_ausgemustert(live, vorgabe, L.lies_ausgemustert())
    # [R50] Der ganze Abschnitt geht zuerst - die Einzelzeilen haben dann nichts mehr.
    assert "bauten.baustoffe" in weg
    assert "baustoffe" not in yaml.safe_load(neu)["bauten"]


def test_r50_baustoffe_abschnitt_geht_samt_altem_kommentar():
    """[R50] Vorher blieb ein leeres 'baustoffe:' mit dem Kommentar 'hier sind NUR tuer
    und schild einstellbar' stehen - wer ihm folgte, bekam eine Klage und verlor die Zeile."""
    live = ("bauten:\n  welt: altfurt\n"
            "  # Woraus gebaut wird - hier sind NUR tuer und schild einstellbar.\n"
            "  baustoffe:\n    tuer: spruce_door\n    schild: oak_wall_sign\n"
            "  stadt:\n    bauen: true\n")
    vorgabe = "bauten:\n  welt: altfurt\n  stadt:\n    bauen: true\n"
    neu, weg = L.entferne_ausgemustert(live, vorgabe, L.lies_ausgemustert())
    assert "bauten.baustoffe" in weg
    assert "baustoffe" not in neu and "NUR tuer und schild" not in neu
    assert yaml.safe_load(neu)["bauten"] == {"welt": "altfurt", "stadt": {"bauen": True}}
    # Ein zweiter Lauf hat nichts mehr zu tun.
    _, weg2 = L.entferne_ausgemustert(neu, vorgabe, L.lies_ausgemustert())
    assert weg2 == []


def test_41e_echte_vorgabe_gegen_sich_selbst_ohne_zeilen():
    text = Path("freimarken/paper/src/main/resources/config.yml").read_text(encoding="utf-8")
    assert L.fehlende_schluessel(text, text) == []
    ohne = text.replace('    anzeigename: "Hochwald"\n', "", 1)
    neu, dazu = L.ergaenze_schluessel(ohne, text, set())
    assert dazu == ["welten.hochwald.anzeigename"]
    assert yaml.safe_load(neu) == yaml.safe_load(text)


def _server(tmp_path, live=LIVE, vorgabe=VORGABE):
    basis = tmp_path / "41e-server"
    (basis / "plugins" / "Freimarken").mkdir(parents=True)
    (basis / L.CONFIG).write_bytes(live.replace("\n", "\r\n").encode("utf-8"))
    with zipfile.ZipFile(basis / L.JAR, "w") as jar:
        jar.writestr("config.yml", vorgabe)
    return type("S", (), {"base_path": str(basis), "name": "41e-server",
                          "freimarken_enabled": True})()


def test_41e_vor_dem_start_schreibt_mit_sicherung_und_crlf(tmp_path, monkeypatch):
    monkeypatch.setattr(L, "bauseite_vor_dem_start", lambda server: [])
    server = _server(tmp_path)
    basis = Path(server.base_path)
    # Das zuletzt gesehene Jar kannte nur lotterie: alles andere ist neu.
    (basis / L.SCHLUESSEL_DATEI).write_text("lotterie\n", encoding="utf-8")
    zeilen = L.vor_dem_start(None, server)
    roh = (basis / L.CONFIG).read_bytes().decode("utf-8")
    assert "\r\n" in roh and "\n" not in roh.replace("\r\n", "")
    assert yaml.safe_load(roh)["neuteil"] == {"schalter": False}
    assert "goldmark" not in yaml.safe_load(roh)["lotterie"]["gewinne"]
    # lotterie.gewinne ist eine Sammlung (Vorgabeabgleich.SAMMLUNGEN): kein ganzer Eintrag.
    # anzeigename kommt ueber den Einmal-Nachtrag (welten.*.anzeigename) [K42].
    assert any("1 neue Schluessel" in z for z in zeilen)
    assert any("einmal nachgetragen welten.markstadt.anzeigename: Markstadt" in z
               for z in zeilen)
    assert "topf" not in yaml.safe_load(roh)["lotterie"]["gewinne"]
    assert any("ausgemustert" in z for z in zeilen)
    assert list((basis / "plugins" / "Freimarken").glob("config.yml.vor-schluessel-*"))
    assert "neuteil" in (basis / L.SCHLUESSEL_DATEI).read_text(encoding="utf-8").split()
    # Der Betreiber loescht neuteil: Es kommt nicht wieder.
    daten = (basis / L.CONFIG).read_bytes().decode("utf-8")
    ohne = daten[:daten.index("# Ganz neu.")]
    (basis / L.CONFIG).write_bytes(ohne.encode("utf-8"))
    assert L.vor_dem_start(None, server) == []
    assert (basis / L.CONFIG).read_bytes().decode("utf-8") == ohne


def test_41e_kaputte_config_scheitert_fuer_sich(tmp_path, monkeypatch):
    monkeypatch.setattr(L, "bauseite_vor_dem_start", lambda server: ["Bauseite: x"])
    server = _server(tmp_path, live="a: [\n")
    zeilen = L.vor_dem_start(None, server)
    assert zeilen[0] == "Bauseite: x"
    assert "nicht eingetragen" in zeilen[1] and "[" not in zeilen[1].split("(")[1]


def test_41e_bauseite_nur_bei_geaenderter_lieferung(tmp_path):
    server = _server(tmp_path)
    lieferung = tmp_path / "altfurt"
    (lieferung / "werkzeug").mkdir(parents=True)
    (lieferung / L.BAUSEITE_SKRIPT).write_text("print(1)\n", encoding="utf-8")
    (lieferung / "config-altfurt.yml").write_text("a: 1\n", encoding="utf-8")
    laeufe = []

    def lauf(skript, basis):
        laeufe.append((skript.name, basis))
        return 0, "Fertig."

    assert "eingespielt" in L.bauseite_vor_dem_start(server, ordner=lieferung,
                                                     ausfuehren=lauf, besitz=lambda s: 0)[0]
    assert len(laeufe) == 1 and laeufe[0][1] == Path(server.base_path)
    assert L.bauseite_vor_dem_start(server, ordner=lieferung, ausfuehren=lauf) == []
    # Das Werkzeug zaehlt nicht, die Lieferung schon.
    (lieferung / "werkzeug" / "x.py").write_text("x", encoding="utf-8")
    assert L.bauseite_vor_dem_start(server, ordner=lieferung, ausfuehren=lauf) == []
    (lieferung / "config-altfurt.yml").write_text("a: 2\n", encoding="utf-8")
    gescheitert = L.bauseite_vor_dem_start(server, ordner=lieferung,
                                           ausfuehren=lambda s, b: (1, "kaputt"),
                                           besitz=lambda s: 0)
    assert "gescheitert" in gescheitert[0]
    (lieferung / "config-altfurt.yml").write_text("a: 3\n", encoding="utf-8")
    assert "eingespielt" in L.bauseite_vor_dem_start(server, ordner=lieferung,
                                                     ausfuehren=lauf, besitz=lambda s: 0)[0]
    assert len(laeufe) == 2
    assert list((Path(server.base_path) / "plugins" / "Freimarken")
                .glob("config.yml.vor-bauseite-*"))


def test_41e_ohne_lieferung_nur_ein_hinweis(tmp_path):
    server = _server(tmp_path)
    zeilen = L.bauseite_vor_dem_start(server, ordner=tmp_path / "fehlt",
                                      ausfuehren=lambda s, b: 1 / 0)
    assert zeilen and "keine Lieferung" in zeilen[0]


def test_41e_nur_freimarken_server(tmp_path):
    server = _server(tmp_path)
    server.freimarken_enabled = False
    assert L.vor_dem_start(None, server) == []


def test_41e_haken_im_start_nach_dem_jar():
    text = Path("app/services/process_service.py").read_text(encoding="utf-8")
    jar = text.index("freimarken_einrichtung_service.vor_dem_start(db, server)")
    live = text.index("live_start_service.vor_dem_start(db, server)")
    assert jar < live < text.index("bluemap_service.vor_dem_start(db, server)")


def test_41e_wiki_zieht_unbearbeitete_seiten_nach(client, tmp_path):
    from app.db.session import SessionLocal
    from app.services import wiki_service as ws

    ordner = tmp_path / "wiki_team"
    ordner.mkdir()
    (ordner / "e41-frei.md").write_text("titel: Frei\nkategorie: Betrieb\n---\nalt",
                                        encoding="utf-8")
    (ordner / "e41-team.md").write_text("titel: Team\nkategorie: Betrieb\n---\nalt",
                                        encoding="utf-8")
    with SessionLocal() as db:
        assert sorted(ws.importieren(db, ordner, ws.AUTOR_START)["angelegt"]) == [
            "e41-frei", "e41-team"]
        team = ws.hole(db, "e41-team")
        ws.aendern(db, team, titel="Team", kategorie="Betrieb", inhalt="vom Team",
                   autor="admin", basis_version=1)
        for name in ("e41-frei", "e41-team"):
            (ordner / (name + ".md")).write_text("titel: X\nkategorie: Betrieb\n---\nneu",
                                                 encoding="utf-8")
        zweit = ws.importieren(db, ordner, ws.AUTOR_START)
        assert zweit["nachgezogen"] == ["e41-frei"]
        assert zweit["neue_fassung"] == ["e41-team"]
        frei = ws.hole(db, "e41-frei")
        assert frei.inhalt == "neu" and frei.version == 2
        assert ws.versionen(db, frei)[0].aktion == "nachgezogen"
        assert ws.hole(db, "e41-team").inhalt == "vom Team"
        # Ein dritter Lauf ohne neue Datei aendert nichts mehr.
        dritt = ws.importieren(db, ordner, ws.AUTOR_START)
        assert dritt["nachgezogen"] == [] and "e41-frei" in dritt["vorhanden"]


def test_41e_bereitstellung_baut_auch_wenn_die_tabellen_stehen(monkeypatch):
    from app.services import spielerseite_bereitstellung_service as B

    aufrufe = []
    monkeypatch.setattr(B, "_fuehre_skript_aus", lambda *a: 0)
    monkeypatch.setattr(B, "lege_spielschema_an",
                        lambda **kw: aufrufe.append(kw) or (0, "Schema vorher 113, nachher 113"))
    bereit = []
    monkeypatch.setattr(B, "fuehre_aus", lambda stand=None, **kw: bereit.append(kw) or 0)
    B.stelle_im_hintergrund_bereit("41e-stand", warte=lambda s: 1 / 0)
    assert aufrufe == [{}]  # bauen=True ist die Vorgabe
    assert "Schema vorher 113" in bereit[0]["vorspann"]


def test_41e_anti_xray_vorgabe_256():
    from app.services import betrieb_service as b

    assert b.EINSTELLUNGEN["anti_xray_hoehe"][1] == 256


WELTEN = "welten:\n  hafenwerder:\n    art: inseln\n  hochwald:\n    art: gewoehnlich\n"
WECHSEL = {"hafenwerder": {"welt": "hafenwerder", "von": "gewoehnlich", "nach": "inseln",
                           "seit": "2999-01-01"}}


def _welt_server(tmp_path):
    server = _server(tmp_path, live=WELTEN)
    basis = Path(server.base_path)
    (basis / "server.properties").write_text("level-name=41e-welt\n", encoding="utf-8")
    for welt in ("hafenwerder", "hochwald"):
        (basis / "41e-welt" / "dimensions" / "freimarken" / welt / "region").mkdir(parents=True)
    return server, basis


def test_41e_alte_hafenwerder_welt_kommt_beiseite(tmp_path):
    server, basis = _welt_server(tmp_path)
    zeilen = L.weltart_vor_dem_start(server, vergeben=lambda s, w: 0, wechsel=WECHSEL)
    assert len(zeilen) == 1 and "beiseitegelegt" in zeilen[0] and "hafenwerder" in zeilen[0]
    assert not (basis / "41e-welt" / "dimensions" / "freimarken" / "hafenwerder").exists()
    assert (basis / "41e-welt" / "dimensions" / "freimarken" / "hochwald").is_dir()
    assert len(list(basis.glob("weltart-alt-hafenwerder-*"))) == 1
    gemerkt = yaml.safe_load((basis / L.WELTARTEN).read_text(encoding="utf-8"))
    assert gemerkt == {"hafenwerder": "inseln", "hochwald": "gewoehnlich"}
    # Die neue Welt (vom Plugin angelegt) bleibt beim naechsten Start stehen.
    (basis / "41e-welt" / "dimensions" / "freimarken" / "hafenwerder").mkdir()
    assert L.weltart_vor_dem_start(server, vergeben=lambda s, w: 1 / 0, wechsel=WECHSEL) == []


def test_41e_vergebene_oder_unlesbare_welt_bleibt(tmp_path):
    server, basis = _welt_server(tmp_path)
    ordner = basis / "41e-welt" / "dimensions" / "freimarken" / "hafenwerder"
    zeilen = L.weltart_vor_dem_start(server, vergeben=lambda s, w: 3, wechsel=WECHSEL)
    assert "3 Grundstuecke/Parzellen" in zeilen[0] and ordner.is_dir()
    zeilen = L.weltart_vor_dem_start(server, vergeben=lambda s, w: 1 / 0, wechsel=WECHSEL)
    assert "antwortet nicht" in zeilen[0] and ordner.is_dir()
    # Ohne bekannten Wechsel (oder juengerer Ordner) gilt der erste Blick als passend.
    assert L.weltart_vor_dem_start(server, vergeben=lambda s, w: 0, wechsel={}) == []
    assert ordner.is_dir()


def test_41e_spaeterer_artwechsel_wird_erkannt(tmp_path):
    server, basis = _welt_server(tmp_path)
    assert L.weltart_vor_dem_start(server, vergeben=lambda s, w: 0, wechsel={}) == []
    (basis / L.CONFIG).write_text(WELTEN.replace("art: gewoehnlich", "art: flach"),
                                  encoding="utf-8")
    zeilen = L.weltart_vor_dem_start(server, vergeben=lambda s, w: 0, wechsel={})
    assert "hochwald: Art gewoehnlich -> flach" in zeilen[0] and "bleibt" in zeilen[0]
    assert (basis / "41e-welt" / "dimensions" / "freimarken" / "hochwald").is_dir()


def test_41e_hafenwerder_steht_in_der_liste():
    eintrag = L.lies_weltartwechsel()["hafenwerder"]
    assert eintrag["nach"] == "inseln"
    vorgabe = yaml.safe_load(Path("freimarken/paper/src/main/resources/config.yml")
                             .read_text(encoding="utf-8"))
    assert vorgabe["welten"]["hafenwerder"]["art"] == "inseln"


def test_41e_ausnahmen_aus_dem_abgleich_des_plugins_und_der_lieferung(tmp_path):
    lieferung = tmp_path / "altfurt"
    lieferung.mkdir()
    (lieferung / "config-altfurt.yml").write_text(
        "rundgang:\n  stationen:\n    tor: {x: 1}\n", encoding="utf-8")
    bau, sammlungen = L.ausnahmen(lieferung)
    assert ["drachenfluege", "routen"] in bau and ["rundgang", "stationen"] in bau
    assert ["welten"] in sammlungen and ["lotterie", "gewinne"] in sammlungen
    assert L.ausgenommen(["rundgang", "stationen", "markt"], bau, sammlungen)
    assert L.ausgenommen(["gedenken", "tafeln", "a", "b"], bau, sammlungen)
    assert L.ausgenommen(["welten", "neuwelt"], bau, sammlungen)
    assert not L.ausgenommen(["welten", "hochwald", "anzeigename"], bau, sammlungen)
    assert not L.ausgenommen(["rundgang", "neu"], bau, sammlungen)


def test_41e_bauseite_laeuft_echt_mit_relativem_pfad(tmp_path, monkeypatch):
    lieferung = tmp_path / "data" / "altfurt"
    lieferung.mkdir(parents=True)
    (lieferung / L.BAUSEITE_SKRIPT).write_text(
        "import sys, pathlib\nprint('Fertig. ae', pathlib.Path(sys.argv[1]).is_dir())\n",
        encoding="utf-8")
    monkeypatch.chdir(tmp_path)
    code, ausgabe = L._fuehre_bauseite_aus(Path("data") / "altfurt" / L.BAUSEITE_SKRIPT,
                                           Path("data"))
    assert code == 0 and "Fertig. ae True" in ausgabe


def test_41e_gescheiterte_lieferung_laeuft_nicht_noch_einmal(tmp_path):
    server = _server(tmp_path)
    lieferung = tmp_path / "altfurt"
    lieferung.mkdir()
    (lieferung / L.BAUSEITE_SKRIPT).write_text("x\n", encoding="utf-8")
    laeufe = []
    lauf = lambda s, b: laeufe.append(1) or (1, "kaputt")  # noqa: E731
    assert "gescheitert" in L.bauseite_vor_dem_start(server, ordner=lieferung, ausfuehren=lauf,
                                                     besitz=lambda s: 0)[0]
    assert "schon einmal" in L.bauseite_vor_dem_start(server, ordner=lieferung,
                                                      ausfuehren=lauf, besitz=lambda s: 0)[0]
    assert laeufe == [1]


def test_41e_jeder_einzelne_fehlende_schluessel_kommt_zurueck():
    """Stichprobe ueber die echte Vorgabe: je Pfad entfernt und wieder ergaenzt."""
    text = Path("freimarken/paper/src/main/resources/config.yml").read_text(encoding="utf-8")
    wurzel = yaml.compose(text)
    pfade = [p.split(".") for p in L._alle_pfade(wurzel, [])]
    fehler = []
    for pfad in pfade[::max(1, len(pfade) // 25)]:
        try:
            anfang, ende, _ = L._ausschnitt(text, wurzel, pfad)
        except Exception:  # noqa: BLE001 - Pfad in einer Liste o. ae.
            continue
        ohne = text[:anfang] + text[ende:]
        try:
            yaml.safe_load(ohne)
        except yaml.YAMLError:
            continue
        neu, dazu = L.ergaenze_schluessel(ohne, text, set())
        if yaml.safe_load(neu) != yaml.safe_load(text) and dazu:
            fehler.append(".".join(pfad))
    assert fehler == []


def test_41e_bauseite_nicht_ueber_spielerbesitz_oder_stumme_datenbank(tmp_path):
    """Befund E41-1: Nach der Eroeffnung leerte ein Lauf gemietete Laeden und Haeuser."""
    server = _server(tmp_path)
    lieferung = tmp_path / "altfurt"
    lieferung.mkdir()
    (lieferung / L.BAUSEITE_SKRIPT).write_text("x\n", encoding="utf-8")
    laeufe = []

    def lauf(skript, basis):
        laeufe.append(1)
        return 0, "Fertig."

    def stumm(s):
        raise ConnectionError("41e-weg")

    zeilen = L.bauseite_vor_dem_start(server, ordner=lieferung, ausfuehren=lauf,
                                      besitz=lambda s: 3)
    assert "gehoert Spielern" in zeilen[0] and "3 " in zeilen[0]
    zeilen = L.bauseite_vor_dem_start(server, ordner=lieferung, ausfuehren=lauf, besitz=stumm)
    assert "antwortet nicht" in zeilen[0] and "41e-weg" not in zeilen[0]
    assert laeufe == []
    assert not (Path(server.base_path) / L.BAUSEITE_STAND).exists()
    assert not list((Path(server.base_path) / "plugins" / "Freimarken")
                    .glob("config.yml.vor-bauseite-*"))
    # Ohne Besitz laeuft sie wie bisher.
    assert "eingespielt" in L.bauseite_vor_dem_start(server, ordner=lieferung, ausfuehren=lauf,
                                                     besitz=lambda s: 0)[0]
    assert laeufe == [1]


def test_41e_bauseite_besitz_zaehlt_miete_und_welt(monkeypatch):
    from app.services import freimarken_db_service

    fragen = []

    def frage(server, sql, werte=None):
        fragen.append((sql, werte))
        return [{"n": 1}]

    monkeypatch.setattr(freimarken_db_service, "frage", frage)
    assert L._bauseite_besitz(object()) == len(L.VERGEBEN_TABELLEN) + 2
    texte = " ".join(f[0] for f in fragen)
    assert "ladenmiete" in texte and "hausmiete" in texte and "kistenshop" in texte
    assert any(w and w.get("kurz") == "altfurt" for _s, w in fragen)


def _kistenshop_db(monkeypatch, zeilen):
    """Eine echte SQL-Probe: die Zaehlfrage laeuft gegen SQLite mit diesen Kistenshops
    (welt, schild_x, schild_y, schild_z, besitzer); andere Tabellen sind leer."""
    import sqlite3

    from app.services import freimarken_db_service

    verbindung = sqlite3.connect(":memory:")
    verbindung.execute("CREATE TABLE kistenshop (welt TEXT, schild_x INT, schild_y INT, "
                       "schild_z INT, besitzer TEXT)")
    verbindung.executemany("INSERT INTO kistenshop VALUES (?, ?, ?, ?, ?)", zeilen)
    fragen = []

    def frage(server, sql, werte=None):
        fragen.append(sql)
        if "kistenshop" not in sql:
            return [{"n": 0}]
        return [{"n": verbindung.execute(sql, werte or {}).fetchone()[0]}]

    monkeypatch.setattr(freimarken_db_service, "frage", frage)
    monkeypatch.setattr(L, "_miete_in_bauseite", lambda server, schluessel: False)
    return fragen


def _lieferung_mit_orten(tmp_path, orte_yaml):
    lieferung = tmp_path / "lieferung"
    lieferung.mkdir()
    (lieferung / "config-altfurt.yml").write_text(orte_yaml, encoding="utf-8")
    return lieferung


ORTE_MARKT = ("shop:\n  bund-einlesen:\n    orte:\n"
              "      markt: {welt: altfurt, x: 0, y: -53, z: 28, radius: 60}\n")


def test_r59_bundshops_sperren_die_bauseite_nicht(tmp_path, monkeypatch):
    """[R59] Bundshops (besitzer NULL) IN DEN KAESTEN der Lieferung legt schon der erste Start
    selbst an und raeumt das Plugin dort ab - zaehlten sie, kaeme keine spaetere Lieferung
    mehr hinein. Weltart- und Rasterwechsel zaehlen sie weiter."""
    _kistenshop_db(monkeypatch, [("freimarken:altfurt", x, -54, 25, None) for x in range(-33, 33, 2)]
                   + [("altfurt", -20, -53, 82, None), ("freimarken:hochwald", 0, 0, 0, None)])
    lieferung = _lieferung_mit_orten(tmp_path, ORTE_MARKT)
    assert L._bauseite_besitz(object(), lieferung) == 0
    assert L._vergeben(object(), "altfurt") == 34, "Weltartwechsel: Bundshops zaehlen"


def test_r59_bundshop_ausserhalb_der_kaesten_und_spielershop_zaehlen(tmp_path, monkeypatch):
    """[R59-Pruefung] Ein Bundshop ausserhalb jedes Kastens (z. B. am Speicher bei z 92)
    raeumt niemand ab - er sperrt die Bauseite weiter. Ein Spielershop im Kasten auch."""
    _kistenshop_db(monkeypatch, [("freimarken:altfurt", 0, -54, 25, None),
                                 ("freimarken:altfurt", 10, -54, 92, None),
                                 ("freimarken:altfurt", 0, -54, 30, "spieler-uuid")])
    lieferung = _lieferung_mit_orten(tmp_path, ORTE_MARKT)
    assert L._bauseite_besitz(object(), lieferung) == 2
    # Grenze genau am Rand: z 28 + 60 = 88 liegt noch drin.
    _kistenshop_db(monkeypatch, [("altfurt", 60, -113, 88, None)])
    assert L._bauseite_besitz(object(), lieferung) == 0


def test_r59_ohne_lesbare_orte_zaehlen_alle_bundshops(tmp_path, monkeypatch):
    _kistenshop_db(monkeypatch, [("freimarken:altfurt", 0, -54, 25, None)])
    for orte in ("a: 1\n",  # kein shop-Abschnitt
                 "shop:\n  bund-einlesen:\n    orte:\n      - {welt: altfurt}\n",  # Liste
                 "shop:\n  bund-einlesen:\n    orte:\n"
                 "      m: {welt: hochwald, x: 0, y: -54, z: 25, radius: 9}\n",  # andere Welt
                 "shop:\n  bund-einlesen:\n    orte:\n"
                 "      m: {welt: altfurt, x: 0, y: -54, z: 25, radius: 65}\n",  # radius > 64
                 "shop: [\n"):  # kaputt
        lieferung = tmp_path / ("l" + str(abs(hash(orte))))
        lieferung.mkdir()
        (lieferung / "config-altfurt.yml").write_text(orte, encoding="utf-8")
        assert L._bauseite_besitz(object(), lieferung) == 1, orte
    lieferung = _lieferung_mit_orten(
        tmp_path, "shop:\n  bund-einlesen:\n    orte:\n"
                  "      m: {welt: 'Freimarken:Altfurt', x: 0, y: -54, z: 25, radius: 1}\n")
    assert L._bauseite_besitz(object(), lieferung) == 0, "Namensraum und Gross/Klein wie das Plugin"


def test_r59_nach_einer_ruecklieferung_spielt_die_bauseite_nicht_ein(tmp_path):
    """[R59-Pruefung] Kam Altfurt zuletzt aus einer Wartungspause, ersetzt keine gerechnete
    Lieferung die bearbeitete Welt - auch nicht im selben Start gleich danach."""
    from app.services import wartung_service

    assert L.RUECKGABE_STAND == wartung_service.RUECKGABE_STAND
    server = _server(tmp_path)
    lieferung = tmp_path / "altfurt"
    lieferung.mkdir()
    (lieferung / L.BAUSEITE_SKRIPT).write_text("x\n", encoding="utf-8")
    ziel = Path(server.base_path) / L.RUECKGABE_STAND
    ziel.write_text("abc\n", encoding="utf-8")
    laeufe = []
    zeilen = L.bauseite_vor_dem_start(server, ordner=lieferung,
                                      ausfuehren=lambda s, b: laeufe.append(1) or (0, ""),
                                      besitz=lambda s: 0)
    assert "Wartungspause" in zeilen[0] and "keine Lieferung mehr automatisch" in zeilen[0]
    assert "loeschen" in zeilen[0]
    assert laeufe == []
    assert not (Path(server.base_path) / L.BAUSEITE_STAND).exists()


def test_r59_startcheck_nennt_die_sperre_nach_einer_ruecklieferung(tmp_path, monkeypatch):
    """Der Startcheck sagt nicht 'wird eingespielt', wenn die Sperre greift."""
    server = _server(tmp_path)
    lieferung = tmp_path / "altfurt"
    lieferung.mkdir()
    (lieferung / L.BAUSEITE_SKRIPT).write_text("x\n", encoding="utf-8")
    monkeypatch.setattr(L, "bauseite_ordner", lambda: lieferung)
    bau = dict(L.stand(server))["Bauseite"]
    assert bau.startswith("wird vor dem naechsten Start eingespielt")
    (Path(server.base_path) / L.BAUSEITE_FEHLSCHLAG).write_text(
        L.bauseite_abdruck(lieferung), encoding="utf-8")
    assert dict(L.stand(server))["Bauseite"].startswith("mit dieser Lieferung gescheitert")
    (Path(server.base_path) / L.RUECKGABE_STAND).write_text("abc\n", encoding="utf-8")
    assert dict(L.stand(server))["Bauseite"].startswith("gesperrt seit einer Ruecklieferung")


def test_41e_erster_abgleich_friert_keine_vorgaben_ein(tmp_path, monkeypatch):
    """Befund E41-2: Der erste Lauf trug jede alte Vorgabe als Wert ein."""
    monkeypatch.setattr(L, "bauseite_vor_dem_start", lambda server: [])
    server = _server(tmp_path)
    basis = Path(server.base_path)
    vorher = (basis / L.CONFIG).read_bytes()
    zeilen = L.vor_dem_start(None, server)
    assert not any("neue Schluessel" in z for z in zeilen)
    daten = yaml.safe_load((basis / L.CONFIG).read_bytes().decode("utf-8"))
    assert "neuteil" not in daten
    # [K42, Nutzerentscheid 12.12.] Was ausgemustert.yml einmal nachtraegt, kommt auch beim
    # ersten Lauf - mit dem Wert des Jars; ein Wert des Betreibers bleibt.
    assert daten["welten"]["markstadt"]["anzeigename"] == "Markstadt"
    assert daten["welten"]["hochwald"]["anzeigename"] == "Mein Wald"
    assert any("einmal nachgetragen welten.markstadt.anzeigename" in z for z in zeilen)
    assert "goldmark" not in daten["lotterie"]["gewinne"]  # ausgemustert: weg wie bisher
    gemerkt = (basis / L.SCHLUESSEL_DATEI).read_text(encoding="utf-8").split()
    assert "neuteil" in gemerkt and "welten.markstadt.anzeigename" in gemerkt
    # Das naechste Jar bringt einen wirklich neuen Schluessel: nur der kommt.
    with zipfile.ZipFile(basis / L.JAR, "w") as jar:
        jar.writestr("config.yml", VORGABE + "ganzneu: 41\n")
    zeilen = L.vor_dem_start(None, server)
    daten = yaml.safe_load((basis / L.CONFIG).read_bytes().decode("utf-8"))
    assert daten["ganzneu"] == 41 and "neuteil" not in daten
    assert any("1 neue Schluessel" in z and "ganzneu" in z for z in zeilen)
    assert vorher != (basis / L.CONFIG).read_bytes()


# --- Merge 41: Einmal-Nachtrag (Rundgang-Pflicht des Siedlers, Befund F41/E41) -----------

RANG_VORGABE = """\
raenge:
  leiter:
    siedler:
      bedingungen:
        taetige-stunden: 5
        parzellen: 1
        rundgang: 1
      zahlen:
        warps: 2
rundgang:
  welt: altfurt
  stationen: {}
"""

RANG_LIVE = """\
raenge:
  leiter:
    siedler:
      bedingungen:
        # Eigener Wert des Betreibers.
        taetige-stunden: 7
        parzellen: 1
      zahlen:
        warps: 3
rundgang:
  welt: altfurt
  stationen:
    buergeramt:
      von: [10, -60, 10]
      bis: [20, -55, 20]
"""

RUNDGANG = "raenge.leiter.siedler.bedingungen.rundgang"


def _rang_server(tmp_path, monkeypatch, live=RANG_LIVE):
    monkeypatch.setattr(L, "bauseite_vor_dem_start", lambda server: [])
    server = _server(tmp_path, live=live, vorgabe=RANG_VORGABE)
    return server, Path(server.base_path)


def _config(basis):
    return (basis / L.CONFIG).read_bytes().decode("utf-8")


def test_m41_erster_lauf_traegt_rundgang_in_den_vorhandenen_siedler(tmp_path, monkeypatch):
    """Befund F41/E41: Der erste Lauf trug nichts ein, und Blaetter in einem vorhandenen
    Sammlungseintrag fuellte nichts auf - die Pflicht galt live nie."""
    server, basis = _rang_server(tmp_path, monkeypatch)
    assert not (basis / L.SCHLUESSEL_DATEI).exists()  # erster Lauf
    zeilen = L.vor_dem_start(None, server)
    roh = _config(basis)
    assert "\r\n" in roh and "\n" not in roh.replace("\r\n", "")
    daten = yaml.safe_load(roh)
    assert daten["raenge"]["leiter"]["siedler"]["bedingungen"] == {
        "taetige-stunden": 7, "parzellen": 1, "rundgang": 1}
    assert daten["raenge"]["leiter"]["siedler"]["zahlen"]["warps"] == 3
    assert "        # Eigener Wert des Betreibers.\r\n        taetige-stunden: 7" in roh
    assert list((basis / "plugins" / "Freimarken").glob("config.yml.vor-nachtrag-*"))
    assert ("config.yml: einmal nachgetragen " + RUNDGANG + ": 1") in zeilen
    assert RUNDGANG in (basis / L.NACHTRAG_DATEI).read_text(encoding="utf-8").split()
    protokoll = (tmp_path / "41e-live-start.log").read_text(encoding="utf-8")
    assert "einmal nachgetragen " + RUNDGANG in protokoll


def test_m41_auch_wenn_der_abgleich_den_pfad_schon_kennt(tmp_path, monkeypatch):
    """Der Merker des Schluesselabgleichs kennt den Pfad schon (erstes Jar mit der Zeile):
    der Nachtrag kommt trotzdem, einmal."""
    server, basis = _rang_server(tmp_path, monkeypatch)
    (basis / L.SCHLUESSEL_DATEI).write_text(RUNDGANG + "\n", encoding="utf-8")
    L.vor_dem_start(None, server)
    assert yaml.safe_load(_config(basis))["raenge"]["leiter"]["siedler"]["bedingungen"][
        "rundgang"] == 1


def test_m41_gestrichen_bleibt_gestrichen(tmp_path, monkeypatch):
    server, basis = _rang_server(tmp_path, monkeypatch)
    L.vor_dem_start(None, server)
    assert "rundgang: 1" in _config(basis)  # erst eingetragen, dann gestrichen
    ohne = "\r\n".join(z for z in _config(basis).split("\r\n")
                       if "rundgang: 1" not in z and "einmal nachgetragen" not in z)
    (basis / L.CONFIG).write_bytes(ohne.encode("utf-8"))
    zeilen = L.vor_dem_start(None, server)
    assert not any("nachgetragen" in z for z in zeilen)
    assert _config(basis) == ohne


def test_m41_ohne_stationen_nur_meldung_und_kein_vermerk(tmp_path, monkeypatch):
    leer = RANG_LIVE[:RANG_LIVE.index("  stationen:")] + "  stationen: {}\n"
    server, basis = _rang_server(tmp_path, monkeypatch, live=leer)
    zeilen = L.vor_dem_start(None, server)
    assert any("noch NICHT nachgetragen" in z and "rundgang.stationen" in z for z in zeilen)
    assert "rundgang" not in yaml.safe_load(_config(basis))["raenge"]["leiter"]["siedler"][
        "bedingungen"]
    assert not (basis / L.NACHTRAG_DATEI).exists() or RUNDGANG not in (
        basis / L.NACHTRAG_DATEI).read_text(encoding="utf-8").split()
    # Die Einspielung bringt die Stationen: Jetzt kommt die Zeile.
    (basis / L.CONFIG).write_bytes(RANG_LIVE.replace("\n", "\r\n").encode("utf-8"))
    zeilen = L.vor_dem_start(None, server)
    assert ("config.yml: einmal nachgetragen " + RUNDGANG + ": 1") in zeilen


def test_m41_allgemeiner_abgleich_umgeht_die_stationen_nicht(tmp_path, monkeypatch):
    """Ein aelteres Jar ohne die Zeile: Der allgemeine Abgleich saehe sie als NEU und truege
    sie ohne Stationen ein - er laesst Einmal-Pfade aus."""
    leer = RANG_LIVE[:RANG_LIVE.index("  stationen:")] + "  stationen: {}\n"
    server, basis = _rang_server(tmp_path, monkeypatch, live=leer)
    alt = [p for p in L._alle_pfade(yaml.compose(RANG_VORGABE), []) if "rundgang" not in p
           or p.startswith("rundgang")]
    (basis / L.SCHLUESSEL_DATEI).write_text("\n".join(alt) + "\n", encoding="utf-8")
    L.vor_dem_start(None, server)
    assert "rundgang" not in yaml.safe_load(_config(basis))["raenge"]["leiter"]["siedler"][
        "bedingungen"]


def test_m41_gesetzter_wert_bleibt_und_wird_nur_vermerkt(tmp_path, monkeypatch):
    live = RANG_LIVE.replace("        parzellen: 1\n", "        parzellen: 1\n        rundgang: 0\n")
    server, basis = _rang_server(tmp_path, monkeypatch, live=live)
    vorher = (basis / L.CONFIG).read_bytes()
    zeilen = L.vor_dem_start(None, server)
    assert not any("einmal nachgetragen" in z for z in zeilen)
    assert (basis / L.CONFIG).read_bytes() == vorher
    assert not list((basis / "plugins" / "Freimarken").glob("config.yml.vor-nachtrag-*"))
    assert RUNDGANG in (basis / L.NACHTRAG_DATEI).read_text(encoding="utf-8").split()


def test_m41_fehlende_bedingungen_entstehen_flow_block_meldet():
    liste = [{"pfad": RUNDGANG, "wert": 1, "im-eintrag": "raenge.leiter.siedler",
              "braucht": ["rundgang.stationen"]}]
    ohne = RANG_LIVE.replace("      bedingungen:\n        # Eigener Wert des Betreibers.\n"
                             "        taetige-stunden: 7\n        parzellen: 1\n", "")
    neu, dazu, meldungen, vermerkt = L.nachtrage_einmalig(ohne, liste, set())
    assert dazu == [RUNDGANG] and not meldungen
    assert yaml.safe_load(neu)["raenge"]["leiter"]["siedler"]["bedingungen"] == {"rundgang": 1}
    flow = RANG_LIVE.replace("      bedingungen:\n        # Eigener Wert des Betreibers.\n"
                             "        taetige-stunden: 7\n        parzellen: 1\n",
                             "      bedingungen: {}\n")
    neu, dazu, meldungen, vermerkt = L.nachtrage_einmalig(flow, liste, set())
    assert neu == flow and dazu == [] and vermerkt == [RUNDGANG]
    assert "kein Block" in meldungen[0]
    # Ohne Siedler-Eintrag: eine Meldung, vermerkt - kein halber Eintrag.
    ohne_siedler = "raenge:\n  leiter:\n    buerger: {}\n" + RANG_LIVE[RANG_LIVE.index("rundgang:"):]
    neu, dazu, meldungen, vermerkt = L.nachtrage_einmalig(ohne_siedler, liste, set())
    assert neu == ohne_siedler and "raenge.leiter.siedler fehlt" in meldungen[0]


def test_m41_liste_im_repo_traegt_die_rundgang_pflicht():
    eintraege = {e["pfad"]: e for e in L.lies_nachtraege()}
    eintrag = eintraege[RUNDGANG]
    assert eintrag["wert"] == 1 and eintrag["braucht"] == ["rundgang.stationen"]
    assert eintrag["im-eintrag"] == "raenge.leiter.siedler"
    # Derselbe Wert wie ab Werk im Jar.
    jar = yaml.safe_load((Path(__file__).resolve().parents[1] / "freimarken" / "paper" / "src"
                          / "main" / "resources" / "config.yml").read_text(encoding="utf-8"))
    assert jar["raenge"]["leiter"]["siedler"]["bedingungen"]["rundgang"] == eintrag["wert"]


# --- K42: Einmal-Nachtrag aus der Vorgabe des Jars, Besitzsperre nur in Altfurt ----------

STERN = [{"pfad": "welten.*.anzeigename", "aus-vorgabe": True, "im-eintrag": "welten.*"},
         {"pfad": "lotterie.gewinne", "aus-vorgabe": True, "im-eintrag": "lotterie"}]


def test_42k_stern_entfaltet_gegen_die_vorgabe_des_jars():
    liste = L.entfalte_nachtraege(STERN, VORGABE)
    pfade = {e["pfad"]: e for e in liste}
    assert set(pfade) == {"welten.markstadt.anzeigename", "welten.hochwald.anzeigename",
                          "lotterie.gewinne"}
    assert pfade["welten.markstadt.anzeigename"]["wert"] == "Markstadt"
    assert pfade["welten.markstadt.anzeigename"]["im-eintrag"] == "welten.markstadt"
    assert L.entfalte_nachtraege(STERN, None) == []  # kein Jar: diesmal nichts


def test_42k_gestrichene_welt_still_vermerkt_betreiberwert_bleibt():
    live = LIVE.replace("  hochwald:\n    art: gewoehnlich\n    anzeigename: \"Mein Wald\"\n", "")
    vorgabe = VORGABE.replace("welten:\n", "welten:\n  vogtei:\n    anzeigename: \"Vogtei\"\n")
    liste = L.entfalte_nachtraege(STERN[:1], vorgabe)
    neu, dazu, meldungen, vermerkt = L.nachtrage_einmalig(live, liste, set())
    assert dazu == ["welten.markstadt.anzeigename"] and meldungen == []
    assert set(vermerkt) == {"welten.markstadt.anzeigename", "welten.hochwald.anzeigename",
                             "welten.vogtei.anzeigename"}
    daten = yaml.safe_load(neu)
    assert "hochwald" not in daten["welten"] and "vogtei" not in daten["welten"]


def test_42k_ganze_tafel_aus_der_vorgabe_und_nur_einmal(tmp_path, monkeypatch):
    monkeypatch.setattr(L, "bauseite_vor_dem_start", lambda server: [])
    vorgabe = VORGABE + "bundesmarkt:\n  herkunft:\n    carrot: [carrots]\n    potato: [potatoes]\n"
    live = LIVE + "bundesmarkt:\n  tagesdeckel: 5\n"
    server = _server(tmp_path, live=live, vorgabe=vorgabe)
    basis = Path(server.base_path)
    zeilen = L.vor_dem_start(None, server)
    daten = yaml.safe_load((basis / L.CONFIG).read_bytes().decode("utf-8"))
    assert daten["bundesmarkt"]["herkunft"] == {"carrot": ["carrots"], "potato": ["potatoes"]}
    assert any("bundesmarkt.herkunft: (2 Eintraege)" in z for z in zeilen)
    # Der Betreiber streicht die Tafel: sie kommt nicht wieder.
    text = (basis / L.CONFIG).read_bytes().decode("utf-8")
    ohne = text[:text.index("bundesmarkt:")] + "bundesmarkt:\r\n  tagesdeckel: 5\r\n"
    (basis / L.CONFIG).write_bytes(ohne.encode("utf-8"))
    L.vor_dem_start(None, server)
    assert (basis / L.CONFIG).read_bytes().decode("utf-8") == ohne


def test_42k_liste_im_repo_nimmt_die_werte_aus_dem_jar():
    eintraege = {e["pfad"]: e for e in L.lies_nachtraege()}
    for pfad in ("welten.*.anzeigename", "bundesmarkt.ankauf-hoechstens-lohn-prozent",
                 "bundesmarkt.herkunft"):
        assert eintraege[pfad].get("aus-vorgabe") is True and "wert" not in eintraege[pfad]
    echte = (Path(__file__).resolve().parents[1] / "freimarken" / "paper" / "src" / "main"
             / "resources" / "config.yml").read_text(encoding="utf-8")
    konkret = {e["pfad"] for e in L.entfalte_nachtraege(list(eintraege.values()), echte)}
    assert {"welten.markstadt.anzeigename", "welten.altfurt.anzeigename",
            "bundesmarkt.herkunft", "bundesmarkt.ankauf-hoechstens-lohn-prozent"} <= konkret


def test_42k_besitzsperre_zaehlt_miete_nur_in_altfurt(tmp_path, monkeypatch):
    from app.services import freimarken_db_service

    fragen = []
    monkeypatch.setattr(freimarken_db_service, "frage",
                        lambda server, sql, werte=None: fragen.append(sql) or [{"n": 1}])
    anders = LIVE + "laeden:\n  welt: markstadt\nhausmiete:\n  welt: wildnis\n"
    server = _server(tmp_path, live=anders)
    assert L._bauseite_besitz(server) == len(L.VERGEBEN_TABELLEN)
    assert not any("ladenmiete" in f or "hausmiete" in f for f in fragen)
    fragen.clear()
    (Path(server.base_path) / L.CONFIG).write_text(
        LIVE + "laeden:\n  welt: freimarken:altfurt\nhausmiete:\n  welt: altfurt\n",
        encoding="utf-8")
    assert L._bauseite_besitz(server) == len(L.VERGEBEN_TABELLEN) + 2
    # Fehlt der Schluessel live, zaehlt die Vorgabe des Jars (hier ohne: im Zweifel ja).
    (Path(server.base_path) / L.CONFIG).write_text(LIVE, encoding="utf-8")
    fragen.clear()
    assert L._bauseite_besitz(server) == len(L.VERGEBEN_TABELLEN) + 2


def test_42k_besitzsperre_liest_den_weltnamen_wie_das_plugin(tmp_path, monkeypatch):
    """Gross geschrieben, leer oder kein Text: Das Plugin betreibt die Halle dann in altfurt
    (Ladenliste.welt) - die Mietzeilen zaehlen also mit."""
    from app.services import freimarken_db_service

    monkeypatch.setattr(freimarken_db_service, "frage",
                        lambda server, sql, werte=None: [{"n": 1}])
    for nr, (laeden, haus) in enumerate((("Altfurt", " ALTFURT "), ('""', '""'), ("7", "[a]"),
                                               ("Freimarken:Altfurt", "\"  \""))):
        server = _server(tmp_path / str(nr),
                         live=LIVE + "laeden:\n  welt: " + laeden
                         + "\nhausmiete:\n  welt: " + haus + "\n")
        assert L._bauseite_besitz(server) == len(L.VERGEBEN_TABELLEN) + 2, (laeden, haus)
    assert L._nennt_bauseite("markstadt") is False


def test_43b_einladungsfrist_live_umgestellt():
    """[B43] Ein Live-Server mit dem Jar vor J42: einladung-minuten steht, einladung-tage
    fehlt. Der Abgleich traegt die Tage ein (neu seit dem zuletzt gesehenen Jar) und
    nimmt die Minutenzeile heraus - gegen die ECHTE config.yml und die echte Liste."""
    text = Path("freimarken/paper/src/main/resources/config.yml").read_text(encoding="utf-8")
    assert "  einladung-tage: 7\n" in text
    live = text.replace("  einladung-tage: 7\n", "  einladung-minuten: 30\n", 1)
    assert "einladung-tage" not in live
    neu, dazu = L.ergaenze_schluessel(live, text, set())
    assert dazu == ["buendnisse.einladung-tage"]
    assert yaml.safe_load(neu)["buendnisse"]["einladung-tage"] == 7
    ohne, weg = L.entferne_ausgemustert(neu, text, L.lies_ausgemustert())
    assert weg == ["buendnisse.einladung-minuten"]
    assert "einladung-minuten" not in yaml.safe_load(ohne)["buendnisse"]
    assert yaml.safe_load(ohne) == yaml.safe_load(text)
    # Gegenrichtung: schon bekannt (einmal angeboten, vom Betreiber gestrichen) - bleibt aus.
    assert L.ergaenze_schluessel(live, text, {"buendnisse.einladung-tage"})[1] == []


def test_43f_n10_gerechnete_altfurt_ausgemustert_anker_bleiben():
    """43f-n10 [F43, Nutzerentscheid 12.12.2026]: Der Manager entfernt die Abschnitte der
    gerechneten Stadt aus einer laufenden config.yml - die Anker bauten.stadt.bauen und
    bauten.torhaeuser bleiben, denn die Altfurt-Einspielung setzt sie."""
    live = (
        "bauten:\n"
        "  welt: altfurt\n"
        "  # Kommentar ueber den Haeusern\n"
        "  haeuser:\n"
        "    buergeramt:\n"
        "      tuer: ost\n"
        "  # Kommentar ueber den Torhaeusern\n"
        "  torhaeuser:\n"
        "    nord:\n"
        "      links: hochwald\n"
        "  dioramen:\n"
        "    hochwald:\n"
        "      boden: [grass_block]\n"
        "  # Kommentar ueber der Stadt\n"
        "  stadt:\n"
        "    bauen: true\n"
        "    quartiere: 2\n"
        "    vorlagen: []\n"
        "  pflaster:\n"
        "    markt: [stone]\n"
        "  platzgruen:\n"
        "    baumhoehe: 5\n"
        "rundgang:\n"
        "  welt: altfurt\n"
    )
    vorgabe = (
        "bauten:\n  welt: altfurt\n  haeuser:\n    buergeramt:\n      tuer: ost\n"
        "  stadt:\n    bauen: false\n  torhaeuser: {}\nrundgang:\n  welt: altfurt\n"
    )
    neu, weg = L.entferne_ausgemustert(live, vorgabe, L.lies_ausgemustert())
    assert weg == ["bauten.stadt.quartiere", "bauten.stadt.vorlagen", "bauten.pflaster",
                   "bauten.platzgruen", "bauten.dioramen"]
    daten = yaml.safe_load(neu)
    assert daten["bauten"]["stadt"] == {"bauen": True}
    assert daten["bauten"]["torhaeuser"] == {"nord": {"links": "hochwald"}}
    assert daten["bauten"]["haeuser"] == {"buergeramt": {"tuer": "ost"}}
    assert daten["rundgang"] == {"welt": "altfurt"}


# ------------------------------------------------------------ [Q45] gegner.yml

GEGNER_VORGABE = """\
# Kopf der Gegner
an: true
leine: 24
arten:
  grauschatten:
    stufe: miniboss
    topf: 600
  # Neu in diesem Jar.
  gorm:
    stufe: miniboss
    topf: 1300
"""


def _gegner_server(tmp_path, live=None):
    basis = tmp_path / "45q-server"
    (basis / "plugins" / "Freimarken").mkdir(parents=True)
    if live is not None:
        (basis / L.GEGNER).write_bytes(live.encode("utf-8"))
    with zipfile.ZipFile(basis / L.JAR, "w") as jar:
        jar.writestr("config.yml", "an: true\n")
        jar.writestr("gegner.yml", GEGNER_VORGABE)
    return type("S", (), {"base_path": str(basis), "name": "45q-server",
                          "freimarken_enabled": True})()


def test_45q_gegner_fehlt_und_wird_aus_dem_jar_angelegt(tmp_path):
    server = _gegner_server(tmp_path)
    zeilen = L.gegner_vor_dem_start(server)
    basis = Path(server.base_path)
    assert zeilen == ["gegner.yml: aus dem Jar angelegt."]
    assert (basis / L.GEGNER).read_text(encoding="utf-8") == GEGNER_VORGABE
    assert "arten.gorm" in (basis / L.GEGNER_SCHLUESSEL).read_text(encoding="utf-8").split()


def test_45q_neue_art_kommt_nach_geloeschte_nicht_wieder(tmp_path):
    live = "# Kopf der Gegner\nan: false\nleine: 30\narten:\n  grauschatten:\n    stufe: miniboss\n    topf: 500\n"
    server = _gegner_server(tmp_path, live)
    basis = Path(server.base_path)
    (basis / L.GEGNER_SCHLUESSEL).write_text("an\nleine\narten\narten.grauschatten\n"
                                             "arten.grauschatten.stufe\n"
                                             "arten.grauschatten.topf\n", encoding="utf-8")
    zeilen = L.gegner_vor_dem_start(server)
    daten = yaml.safe_load((basis / L.GEGNER).read_text(encoding="utf-8"))
    assert daten["arten"]["gorm"] == {"stufe": "miniboss", "topf": 1300}
    assert daten["arten"]["grauschatten"]["topf"] == 500 and daten["leine"] == 30
    assert any("neue Schluessel" in z and "arten.gorm" in z for z in zeilen)
    # Der Betreiber loescht gorm wieder: Es kommt nicht wieder.
    (basis / L.GEGNER).write_text(live, encoding="utf-8")
    assert L.gegner_vor_dem_start(server) == []
    assert "gorm" not in yaml.safe_load((basis / L.GEGNER).read_text(encoding="utf-8"))["arten"]


def test_45q_jar_ohne_gegner_tut_nichts(tmp_path):
    server = _server(tmp_path)
    assert L.gegner_vor_dem_start(server) == []
    assert not (Path(server.base_path) / L.GEGNER).exists()


def test_45q_echte_gegner_yml_neue_art_kommt(tmp_path):
    """Mit der ECHTEN gegner.yml als Vorgabe (Flow-Zeilen): eine Art fehlt live und ist
    nie angeboten - sie kommt samt Flow-Zeilen, nichts scheitert."""
    echt = (Path(__file__).resolve().parents[1] / "freimarken" / "paper" / "src" / "main"
            / "resources" / "gegner.yml").read_text(encoding="utf-8")
    daten = yaml.safe_load(echt)
    live = echt.replace("  gorm:\n", "  gorm_alt:\n", 1)
    server = _gegner_server(tmp_path, live)
    basis = Path(server.base_path)
    with zipfile.ZipFile(basis / L.JAR, "w") as jar:
        jar.writestr("gegner.yml", echt)
    alle = set(L._alle_pfade(yaml.compose(echt), []))
    bekannt = {p for p in alle if not p.startswith("arten.gorm")}
    (basis / L.GEGNER_SCHLUESSEL).write_text("\n".join(sorted(bekannt)) + "\n",
                                             encoding="utf-8")
    zeilen = L.gegner_vor_dem_start(server)
    neu = yaml.safe_load((basis / L.GEGNER).read_text(encoding="utf-8"))
    assert not any("nicht eingetragen" in z for z in zeilen), zeilen
    assert neu["arten"]["gorm"] == daten["arten"]["gorm"]


# --- Merge 45: Verteiler, Ereignisloehne, Titel-Posten und Rechte-Listeneintraege --------

ECHTE_VORGABE = (Path(__file__).resolve().parents[1] / "freimarken" / "paper" / "src" / "main"
                 / "resources" / "config.yml").read_text(encoding="utf-8")

TEAM_LIVE = """\
freistaedte:
  an: true
  # Zeile nach dem Verteiler
raenge:
  leiter:
    buerger:
      bedingungen:
        taetige-stunden: 40
verdienst:
  loehne:
    mueller:
      ernten:
        wheat: 10
    reeder:
      fischen:
        cod: 5
team:
  rollen:
    moderator:
      beschreibung: "Mod"
      rechte:
        # Eigene Rechte
        - strafen.stumm   # wie bisher
        - melden.sehen

      weiter: 1
    verwalter:
      rechte:
      - strafen.stumm
      - melden.sehen
    helfer:
      rechte: [melden.sehen]
    eventleiter:
      rechte: []
    baumeister:
      beschreibung: "ohne Rechte"
"""

MODERATOR = {"pfad": "team.rollen.moderator.rechte", "dazu": "werbung.verwalten"}


def test_m45_verteiler_ereignis_und_titel_aus_der_vorgabe_des_jars():
    eintraege = {L._vermerk(e): e for e in L.lies_nachtraege()}
    live = TEAM_LIVE + "muenzhaus:\n  kosmetik:\n    posten:\n      x:\n        art: titel\n"
    liste = L.entfalte_nachtraege(list(eintraege.values()), ECHTE_VORGABE)
    namen = {L._vermerk(e) for e in liste}
    assert {"freistaedte.verteiler", "raenge.leiter.buerger.bedingungen.parzelle-bebaut",
            "verdienst.loehne.mueller.ereignis", "verdienst.loehne.reeder.ereignis",
            "verdienst.loehne.architekt.ereignis"} <= namen
    # [B48] titel-bezwinger-der-woche hat seine eigene Probe (test_b48_...).
    assert {n for n in namen if "titel-bezwinger" in n and "der-woche" not in n} == {
        "muenzhaus.kosmetik.posten.titel-bezwinger-" + w for w in (
            "hochwald", "kornmark", "stollenberg", "nether", "end", "wolkenwerder",
            "hafenwerder")}
    neu, dazu, meldungen, vermerkt = L.nachtrage_einmalig(live, liste, set())
    daten = yaml.safe_load(neu)
    vorgabe = yaml.safe_load(ECHTE_VORGABE)
    assert daten["freistaedte"]["verteiler"] == vorgabe["freistaedte"]["verteiler"] == [0, 0, 6]
    assert daten["raenge"]["leiter"]["buerger"]["bedingungen"]["parzelle-bebaut"] == 500
    assert daten["verdienst"]["loehne"]["mueller"]["ereignis"] == {"vorratshaltung": 4000}
    assert daten["verdienst"]["loehne"]["reeder"]["ereignis"]["seehandel"] == 15000
    assert "architekt" not in daten["verdienst"]["loehne"]  # fehlender Beruf: still vermerkt
    assert "verdienst.loehne.architekt.ereignis" in vermerkt
    assert daten["muenzhaus"]["kosmetik"]["posten"]["titel-bezwinger-end"] == {
        "art": "titel", "nur-belohnung": True}
    assert not any("architekt" in m for m in meldungen)
    assert "# Zeile nach dem Verteiler" in neu


B48_WELTEN = ("hochwald", "kornmark", "stollenberg", "nether", "end", "wolkenwerder",
              "hafenwerder")
B48_POSTEN = ({"titel-held-" + w for w in B48_WELTEN} | {"titel-legende-" + w for w in B48_WELTEN}
              | {"titel-bezwinger-der-woche"})


def test_b48_titelstufen_und_wochenbester_kommen_einmal_aus_der_vorgabe_des_jars():
    """[B48] Die 15 neuen Titelposten (Stufen 10/50 je Welt, Wochenbester) kommen ueber den
    Einmal-Nachtrag, nicht ueber den Schluesselabgleich (Posten sind eine Sammlung). Ein
    zweiter Lauf aendert nichts; gestrichen bleibt gestrichen."""
    liste = L.entfalte_nachtraege(L.lies_nachtraege(), ECHTE_VORGABE)
    b48 = [e for e in liste if L._vermerk(e).rsplit(".", 1)[-1] in B48_POSTEN]
    assert {L._vermerk(e) for e in b48} == {"muenzhaus.kosmetik.posten." + p
                                             for p in B48_POSTEN}
    live = "muenzhaus:\n  kosmetik:\n    posten:\n      x:\n        art: titel\n"
    neu, dazu, meldungen, vermerkt = L.nachtrage_einmalig(live, b48, set())
    posten = yaml.safe_load(neu)["muenzhaus"]["kosmetik"]["posten"]
    vorgabe = yaml.safe_load(ECHTE_VORGABE)["muenzhaus"]["kosmetik"]["posten"]
    for p in B48_POSTEN:
        assert posten[p] == vorgabe[p] == {"art": "titel", "nur-belohnung": True}, p
    assert posten["x"] == {"art": "titel"} and meldungen == []
    assert len(dazu) == 15 and set(vermerkt) == {L._vermerk(e) for e in b48}
    assert L.nachtrage_einmalig(neu, b48, set(vermerkt))[:2] == (neu, [])
    # Der Betreiber streicht einen Posten wieder: Er kommt nicht wieder.
    ohne = neu.replace("      titel-held-end:\n        art: titel\n        nur-belohnung: true\n",
                       "", 1)
    assert "titel-held-end" not in ohne
    assert L.nachtrage_einmalig(ohne, b48, set(vermerkt))[:2] == (ohne, [])


R49_POSTEN = {"titel-witherbezwinger", "titel-seelenfuerst", "titel-witherlegende",
              "titel-waerterbezwinger", "titel-stille-der-tiefe", "titel-tiefenlegende",
              "titel-drachentoeter", "titel-drachenbann", "titel-herr-des-endes",
              "titel-dorfretter"}


def test_r49_titelleitern_kommen_einmal_aus_der_vorgabe_des_jars():
    """[R49 A] Die 10 Titelposten der Vanilla-Bosse und des Dorfretters kommen ueber den
    Einmal-Nachtrag (Posten sind eine Sammlung). Zweiter Lauf: nichts; gestrichen bleibt
    gestrichen. Die Postengrenze (hoechstens-posten) ist ein Blatt: Sie bringt der
    Schluesselabgleich, kein Nachtrag."""
    liste = L.entfalte_nachtraege(L.lies_nachtraege(), ECHTE_VORGABE)
    r49 = [e for e in liste if L._vermerk(e).rsplit(".", 1)[-1] in R49_POSTEN]
    assert {L._vermerk(e) for e in r49} == {"muenzhaus.kosmetik.posten." + p
                                             for p in R49_POSTEN}
    live = "muenzhaus:\n  kosmetik:\n    posten:\n      x:\n        art: titel\n"
    neu, dazu, meldungen, vermerkt = L.nachtrage_einmalig(live, r49, set())
    posten = yaml.safe_load(neu)["muenzhaus"]["kosmetik"]["posten"]
    vorgabe = yaml.safe_load(ECHTE_VORGABE)["muenzhaus"]["kosmetik"]
    for p in R49_POSTEN:
        assert posten[p] == vorgabe["posten"][p] == {"art": "titel", "nur-belohnung": True}, p
    assert meldungen == [] and len(dazu) == 10
    assert L.nachtrage_einmalig(neu, r49, set(vermerkt))[:2] == (neu, [])
    ohne = neu.replace("      titel-dorfretter:\n        art: titel\n        nur-belohnung: true\n",
                       "", 1)
    assert "titel-dorfretter" not in ohne
    assert L.nachtrage_einmalig(ohne, r49, set(vermerkt))[:2] == (ohne, [])
    assert vorgabe["hoechstens-posten"] == 100
    assert not any("hoechstens-posten" in L._vermerk(e) for e in liste)


def test_b48_gegner_yml_bringt_den_wochenbesten_aber_keine_listenzeilen(tmp_path):
    """[B48] Eine live gegner.yml aus Merge 45 (je Welt nur die Stufe 1) bekommt
    titel.wochenbester ueber den Schluesselabgleich - die Stufen 10/50 aber NICHT: Der
    Abgleich steigt in keine Liste. Sie sind Live-Handarbeit (Startbericht nennt die Stufen)."""
    echt = (Path(__file__).resolve().parents[1] / "freimarken" / "paper" / "src" / "main"
            / "resources" / "gegner.yml").read_text(encoding="utf-8")
    alt = echt
    for w in B48_WELTEN:
        alt = alt.replace("      - {ab: 10, kosmetik: titel-held-" + w + "}\n", "", 1)
        alt = alt.replace("      - {ab: 50, kosmetik: titel-legende-" + w + "}\n", "", 1)
    anfang = alt.index("  # DER WOCHENBESTE BEZWINGER")
    ende = alt.index("  wochenbester:")
    alt = alt[:anfang] + alt[ende:]
    alt = alt.replace("  wochenbester: {mark: 1500, kosmetik: titel-bezwinger-der-woche}\n", "",
                      1)
    assert "wochenbester" not in alt and "titel-held" not in alt
    server = _gegner_server(tmp_path, alt)
    basis = Path(server.base_path)
    with zipfile.ZipFile(basis / L.JAR, "w") as jar:
        jar.writestr("gegner.yml", echt)
    bekannt = set(L._alle_pfade(yaml.compose(alt), []))
    (basis / L.GEGNER_SCHLUESSEL).write_text("\n".join(sorted(bekannt)) + "\n",
                                             encoding="utf-8")
    zeilen = L.gegner_vor_dem_start(server)
    neu = yaml.safe_load((basis / L.GEGNER).read_text(encoding="utf-8"))
    assert any("titel.wochenbester" in z for z in zeilen), zeilen
    assert neu["titel"]["wochenbester"] == {"mark": 1500, "kosmetik": "titel-bezwinger-der-woche"}
    assert neu["titel"]["welten"]["hochwald"] == [{"ab": 1, "kosmetik": "titel-bezwinger-hochwald"}]


def test_m45_rechte_der_vorgabe_stehen_in_der_liste_im_repo():
    vorgabe = yaml.safe_load(ECHTE_VORGABE)["team"]["rollen"]
    for eintrag in L.lies_nachtraege():
        if eintrag.get("dazu") is None:
            continue
        rolle = str(eintrag["pfad"]).split(".")[2]
        assert eintrag["dazu"] in vorgabe[rolle]["rechte"], eintrag


def test_m45_listeneintrag_wird_angehaengt_zweiter_lauf_aendert_nichts():
    neu, dazu, meldungen, vermerkt = L.nachtrage_einmalig(TEAM_LIVE, [MODERATOR], set())
    name = "team.rollen.moderator.rechte[werbung.verwalten]"
    assert dazu == [name] and vermerkt == [name] and meldungen == []
    daten = yaml.safe_load(neu)
    assert daten["team"]["rollen"]["moderator"]["rechte"] == [
        "strafen.stumm", "melden.sehen", "werbung.verwalten"]
    # Nur dieser Wert hat sich geaendert; Kommentare und das Folgende bleiben.
    alt = yaml.safe_load(TEAM_LIVE)
    alt["team"]["rollen"]["moderator"]["rechte"].append("werbung.verwalten")
    assert daten == alt
    assert "# Eigene Rechte" in neu and "# wie bisher" in neu and "weiter: 1" in neu
    assert "        - werbung.verwalten\n\n      weiter: 1" in neu  # Einzug der Eintraege
    # Zweiter Lauf mit dem Vermerk: nichts mehr.
    neu2, dazu2, meldungen2, vermerkt2 = L.nachtrage_einmalig(neu, [MODERATOR], set(vermerkt))
    assert (neu2, dazu2, meldungen2, vermerkt2) == (neu, [], [], [])


def test_m45_listeneintrag_ohne_einzug_und_am_dateiende():
    # verwalter steht ohne Einzug unter rechte: ("- " in der Spalte des Schluessels).
    eintrag = {"pfad": "team.rollen.verwalter.rechte", "dazu": "blockbuch.zurueck"}
    neu, dazu, meldungen, vermerkt = L.nachtrage_einmalig(TEAM_LIVE, [eintrag], set())
    assert "      - blockbuch.zurueck\n    helfer:" in neu
    assert yaml.safe_load(neu)["team"]["rollen"]["verwalter"]["rechte"][-1] == "blockbuch.zurueck"
    ende = "team:\n  rollen:\n    verwalter:\n      rechte:\n        - a"  # ohne Zeilenende
    neu, dazu, meldungen, vermerkt = L.nachtrage_einmalig(ende, [eintrag], set())
    assert yaml.safe_load(neu)["team"]["rollen"]["verwalter"]["rechte"] == ["a", "blockbuch.zurueck"]


def test_m45_gestrichener_listeneintrag_kommt_nie_wieder(tmp_path, monkeypatch):
    monkeypatch.setattr(L, "bauseite_vor_dem_start", lambda server: [])
    server = _server(tmp_path, live=TEAM_LIVE)
    basis = Path(server.base_path)
    zeilen = L.nachtrag_vor_dem_start(server, liste=[MODERATOR])
    assert any("einmal nachgetragen team.rollen.moderator.rechte[werbung.verwalten]" in z
               for z in zeilen)
    text = (basis / L.CONFIG).read_bytes().decode("utf-8")
    assert "werbung.verwalten" in text
    assert "team.rollen.moderator.rechte[werbung.verwalten]" in (
        basis / L.NACHTRAG_DATEI).read_text(encoding="utf-8").split()
    # Der Betreiber streicht das Recht wieder.
    ohne = "\n".join(z for z in text.split("\n")
                     if "werbung.verwalten" not in z and "einmal nachgetragen" not in z)
    (basis / L.CONFIG).write_bytes(ohne.encode("utf-8"))
    assert L.nachtrag_vor_dem_start(server, liste=[MODERATOR]) == []
    assert (basis / L.CONFIG).read_bytes().decode("utf-8") == ohne


def test_m45_flow_liste_leer_oder_fehlend_gibt_eine_meldung_und_keine_aenderung():
    for rolle in ("helfer", "eventleiter", "baumeister", "gibtsnicht"):
        eintrag = {"pfad": "team.rollen." + rolle + ".rechte", "dazu": "werbung.verwalten"}
        neu, dazu, meldungen, vermerkt = L.nachtrage_einmalig(TEAM_LIVE, [eintrag], set())
        assert neu == TEAM_LIVE and dazu == [], rolle
        assert len(meldungen) == 1 and "keine Blockliste" in meldungen[0], rolle
        assert vermerkt == ["team.rollen." + rolle + ".rechte[werbung.verwalten]"]
    # Zwei Werte derselben Rolle: je eine Meldung, einmal vermerkt.
    zwei = [{"pfad": "team.rollen.helfer.rechte", "dazu": "a"},
            {"pfad": "team.rollen.helfer.rechte", "dazu": "b"}]
    neu, dazu, meldungen, vermerkt = L.nachtrage_einmalig(TEAM_LIVE, zwei, set())
    assert neu == TEAM_LIVE and len(meldungen) == 2 and len(vermerkt) == 2


def test_m45_vorhandener_listenwert_wird_nur_vermerkt():
    eintrag = {"pfad": "team.rollen.moderator.rechte", "dazu": "melden.sehen"}
    neu, dazu, meldungen, vermerkt = L.nachtrage_einmalig(TEAM_LIVE, [eintrag], set())
    assert neu == TEAM_LIVE and dazu == [] and meldungen == []
    assert vermerkt == ["team.rollen.moderator.rechte[melden.sehen]"]


def test_m45_listeneintrag_nicht_im_allgemeinen_ausschluss():
    assert L._einmal_pfade([MODERATOR]) == set()


def test_r60_gesperrte_bauseite_nennt_jeden_gezaehlten_eintrag(tmp_path, monkeypatch):
    """[R60] Sperrt Besitz die Bauseite, nennt der Startlauf Tabelle und Stelle - nie den
    Besitzer. Die Zaehlung und die Nennung folgen derselben Regel (Bundshop im Kasten nicht)."""
    import sqlite3

    from app.services import freimarken_db_service

    db = sqlite3.connect(":memory:")
    db.executescript("""
        CREATE TABLE parzellen (id INT, art TEXT, x INT, z INT, welt TEXT);
        CREATE TABLE grundstuecke (id INT, von_x INT, von_z INT, bis_x INT, bis_z INT,
                                   welt TEXT);
        CREATE TABLE kistenshop (welt TEXT, schild_x INT, schild_y INT, schild_z INT,
                                 besitzer TEXT);
        CREATE TABLE heimat_punkte (art TEXT, x INT, y INT, z INT, welt TEXT);
        CREATE TABLE ladenmiete (einheit TEXT);
        CREATE TABLE hausmiete (haus TEXT);
        INSERT INTO kistenshop VALUES ('freimarken:altfurt', 12, -54, 30, 'geheim-uuid');
        INSERT INTO kistenshop VALUES ('freimarken:altfurt', 0, -54, 25, NULL);
        INSERT INTO kistenshop VALUES ('freimarken:altfurt', 10, -54, 95, NULL);
        INSERT INTO kistenshop VALUES ('freimarken:hochwald', 1, 2, 3, 'x');
        INSERT INTO ladenmiete VALUES ('stand-1');
    """)

    def frage(server, sql, werte=None, grenze=500):
        zeiger = db.execute(sql, werte or {})
        namen = [s[0] for s in zeiger.description]
        return [dict(zip(namen, z)) for z in zeiger.fetchmany(grenze)]

    monkeypatch.setattr(freimarken_db_service, "frage", frage)
    monkeypatch.setattr(L, "_miete_in_bauseite", lambda server, schluessel:
                        schluessel == "laeden.welt")
    server = _server(tmp_path)
    lieferung = tmp_path / "altfurt"
    lieferung.mkdir()
    (lieferung / L.BAUSEITE_SKRIPT).write_text("x\n", encoding="utf-8")
    (lieferung / "config-altfurt.yml").write_text(ORTE_MARKT, encoding="utf-8")
    laeufe = []
    zeilen = L.bauseite_vor_dem_start(server, ordner=lieferung,
                                      ausfuehren=lambda s, b: laeufe.append(1) or (0, ""))
    text = "\n".join(zeilen)
    assert laeufe == []
    assert "(3 Mietvertraege/Shops/Grundstuecke)" in zeilen[0]
    assert "gezaehlt: Kistenshop freimarken:altfurt 12 -54 30 (Spielershop)" in text
    assert "gezaehlt: Kistenshop freimarken:altfurt 10 -54 95 (Bundshop ausserhalb" in text
    assert "gezaehlt: Ladenmiete stand-1" in text
    assert " 0 -54 25" not in text, "Bundshop im Kasten zaehlt nicht und wird nicht genannt"
    assert "hochwald" not in text
    assert "geheim-uuid" not in text
    assert "/shop loesen" in text and "Einen Bundshop loest dieser Befehl nicht" in text


def test_r60_rat_passt_zur_shopart(tmp_path, monkeypatch):
    """/shop loesen ueberspringt Bundshops (Shopabbau.betroffen): Steht nur einer da, darf
    die Meldung nicht zu diesem Befehl raten - und umgekehrt."""
    server = _server(tmp_path)
    lieferung = tmp_path / "altfurt"
    lieferung.mkdir()
    (lieferung / L.BAUSEITE_SKRIPT).write_text("x\n", encoding="utf-8")
    monkeypatch.setattr(L, "_bauseite_besitz", lambda server, ordner=None: 1)

    def text(stelle):
        monkeypatch.setattr(L, "_bauseite_besitz_stellen", lambda s, o=None: [stelle])
        return "\n".join(L.bauseite_vor_dem_start(server, ordner=lieferung))

    bund = text("Kistenshop freimarken:altfurt 1 2 3 (Bundshop ausserhalb der Orte)")
    assert "/shop loesen" not in bund
    # Ein Klick aufs Schild handelt (Shopklick) - abgebaut wird der Traegerblock.
    assert "den Block abbauen, der das Schild an dieser Stelle traegt" in bund
    assert "nicht das Schild selbst" in bund
    spieler = text("Kistenshop freimarken:altfurt 1 2 3 (Spielershop)")
    assert "/shop loesen <x> <y> <z> bestaetigen" in spieler and "Bundshop" not in spieler
    miete = text("Ladenmiete stand-1")
    assert "/shop loesen" not in miete and "Bundshop" not in miete
    assert all("spielt der naechste Start Altfurt ein" in t for t in (bund, spieler, miete))
