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
  marktstadt:
    art: flach
    # Wie die Welt im Menue heisst.
    anzeigename: "Marktstadt"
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
  marktstadt:
    art: flach
  hochwald:
    art: gewoehnlich
    anzeigename: "Mein Wald"
"""


def test_41e_fehlende_schluessel_kommen_samt_kommentar_werte_bleiben():
    neu, dazu = L.ergaenze_schluessel(LIVE, VORGABE, set())
    assert sorted(dazu) == ["lotterie.gewinne.topf", "neuteil",
                            "welten.marktstadt.anzeigename"]
    daten = yaml.safe_load(neu)
    assert daten["lotterie"]["an"] is False and daten["lotterie"]["gewinne"]["niete"]["menge"] == 70
    assert daten["welten"]["hochwald"]["anzeigename"] == "Mein Wald"
    assert daten["welten"]["marktstadt"]["anzeigename"] == "Marktstadt"
    assert "    # Der grosse Topf.\n    topf:" in neu
    assert "    # Wie die Welt im Menue heisst.\n    anzeigename:" in neu
    # Ein zweiter Lauf findet nichts mehr.
    assert L.ergaenze_schluessel(neu, VORGABE, set())[1] == []


def test_41e_einmal_angebotene_schluessel_kommen_nicht_wieder():
    neu, dazu = L.ergaenze_schluessel(LIVE, VORGABE, {"neuteil", "lotterie.gewinne.topf"})
    assert dazu == ["welten.marktstadt.anzeigename"]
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
    assert any("einmal nachgetragen welten.marktstadt.anzeigename: Marktstadt" in z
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
    assert daten["welten"]["marktstadt"]["anzeigename"] == "Marktstadt"
    assert daten["welten"]["hochwald"]["anzeigename"] == "Mein Wald"
    assert any("einmal nachgetragen welten.marktstadt.anzeigename" in z for z in zeilen)
    assert "goldmark" not in daten["lotterie"]["gewinne"]  # ausgemustert: weg wie bisher
    gemerkt = (basis / L.SCHLUESSEL_DATEI).read_text(encoding="utf-8").split()
    assert "neuteil" in gemerkt and "welten.marktstadt.anzeigename" in gemerkt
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
    assert not any("nachgetragen" in z for z in zeilen)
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
    assert set(pfade) == {"welten.marktstadt.anzeigename", "welten.hochwald.anzeigename",
                          "lotterie.gewinne"}
    assert pfade["welten.marktstadt.anzeigename"]["wert"] == "Marktstadt"
    assert pfade["welten.marktstadt.anzeigename"]["im-eintrag"] == "welten.marktstadt"
    assert L.entfalte_nachtraege(STERN, None) == []  # kein Jar: diesmal nichts


def test_42k_gestrichene_welt_still_vermerkt_betreiberwert_bleibt():
    live = LIVE.replace("  hochwald:\n    art: gewoehnlich\n    anzeigename: \"Mein Wald\"\n", "")
    vorgabe = VORGABE.replace("welten:\n", "welten:\n  vogtei:\n    anzeigename: \"Vogtei\"\n")
    liste = L.entfalte_nachtraege(STERN[:1], vorgabe)
    neu, dazu, meldungen, vermerkt = L.nachtrage_einmalig(live, liste, set())
    assert dazu == ["welten.marktstadt.anzeigename"] and meldungen == []
    assert set(vermerkt) == {"welten.marktstadt.anzeigename", "welten.hochwald.anzeigename",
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
    assert {"welten.marktstadt.anzeigename", "welten.altfurt.anzeigename",
            "bundesmarkt.herkunft", "bundesmarkt.ankauf-hoechstens-lohn-prozent"} <= konkret


def test_42k_besitzsperre_zaehlt_miete_nur_in_altfurt(tmp_path, monkeypatch):
    from app.services import freimarken_db_service

    fragen = []
    monkeypatch.setattr(freimarken_db_service, "frage",
                        lambda server, sql, werte=None: fragen.append(sql) or [{"n": 1}])
    anders = LIVE + "laeden:\n  welt: marktstadt\nhausmiete:\n  welt: wildnis\n"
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
    assert L._nennt_bauseite("marktstadt") is False
