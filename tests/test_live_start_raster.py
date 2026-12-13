"""[43d] Raster der Markstadt: Welt nur WEGSCHIEBEN, nie loeschen, nur ohne Vergebenes."""
from __future__ import annotations

import zipfile
from pathlib import Path

import yaml

from app.services import live_start_service as L

CONFIG = """\
welten:
  markstadt:
    art: raster
    raster:
      parzelle-breite: 24
      parzelle-tiefe: 32
      weg: 7
  hochwald:
    art: gewoehnlich
"""


def _server(tmp_path, config=CONFIG, stempel=None, welt_da=True):
    basis = tmp_path / "43d-server"
    (basis / "plugins" / "Freimarken").mkdir(parents=True)
    (basis / L.CONFIG).write_text(config, encoding="utf-8", newline="\n")
    (basis / "server.properties").write_text("level-name=43d-welt\n", encoding="utf-8")
    ordner = basis / "43d-welt" / "dimensions" / "freimarken" / "markstadt"
    if welt_da:
        (ordner / "region").mkdir(parents=True)
        if stempel is not None:
            (ordner / L.RASTER_STEMPEL).write_text(stempel, encoding="utf-8")
    server = type("S", (), {"base_path": str(basis), "name": "43d-server",
                            "freimarken_enabled": True})()
    return server, basis, ordner


def test_43d_alte_leere_welt_ohne_stempel_kommt_beiseite(tmp_path):
    server, basis, ordner = _server(tmp_path)
    zeilen = L.raster_vor_dem_start(server, vergeben=lambda s, w: 0)
    assert len(zeilen) == 1 and "64x64x7 -> 24x32x7" in zeilen[0]
    assert "beiseitegelegt" in zeilen[0]
    assert not ordner.exists()
    beiseite = list(basis.glob("raster-alt-markstadt-*"))
    assert len(beiseite) == 1 and (beiseite[0] / "region").is_dir(), "verschoben, nicht weg"


def test_43d_vergebene_oder_unlesbare_db_welt_bleibt(tmp_path):
    server, basis, ordner = _server(tmp_path)
    zeilen = L.raster_vor_dem_start(server, vergeben=lambda s, w: 5)
    assert "5 Grundstuecke/Parzellen" in zeilen[0] and ordner.is_dir()
    zeilen = L.raster_vor_dem_start(server, vergeben=lambda s, w: 1 / 0)
    assert "antwortet nicht" in zeilen[0] and ordner.is_dir()
    assert not list(basis.glob("raster-alt-*"))


def test_43d_passender_stempel_oder_fehlender_block_tut_nichts(tmp_path):
    server, basis, ordner = _server(tmp_path, stempel="24x32x7\n")
    assert L.raster_vor_dem_start(server, vergeben=lambda s, w: 1 / 0) == []
    assert ordner.is_dir()
    ohne = yaml.safe_load(CONFIG)
    del ohne["welten"]["markstadt"]["raster"]
    server2, _, ordner2 = _server(tmp_path / "b", config=yaml.safe_dump(ohne))
    assert L.raster_vor_dem_start(server2, vergeben=lambda s, w: 0) == []
    assert ordner2.is_dir()


def test_43d_ohne_welt_nichts_und_anderer_stempel_wird_erkannt(tmp_path):
    server, basis, ordner = _server(tmp_path, welt_da=False)
    assert L.raster_vor_dem_start(server, vergeben=lambda s, w: 0) == []
    server2, basis2, ordner2 = _server(tmp_path / "c", stempel="20x20x7")
    zeilen = L.raster_vor_dem_start(server2, vergeben=lambda s, w: 0)
    assert "20x20x7 -> 24x32x7" in zeilen[0] and not ordner2.exists()


def test_43d_kaputter_stempel_laesst_die_welt_stehen(tmp_path):
    server, basis, ordner = _server(tmp_path, stempel="Unsinn")
    zeilen = L.raster_vor_dem_start(server, vergeben=lambda s, w: 0)
    assert "unlesbar" in zeilen[0] and ordner.is_dir()
    assert not list(basis.glob("raster-alt-*"))


def test_43d_ganzer_lauf_traegt_ein_und_schiebt_beiseite(tmp_path, monkeypatch):
    # Live: Markstadt ohne raster-Block und ohne Stempel (die alte 64er-Welt). Das Jar
    # bringt den Block mit. EIN vor_dem_start traegt ihn ein und legt die leere Welt weg.
    monkeypatch.setattr(L, "bauseite_vor_dem_start", lambda server: [])
    monkeypatch.setattr(L, "_vergeben", lambda server, welt: 0)
    ohne = yaml.safe_load(CONFIG)
    del ohne["welten"]["markstadt"]["raster"]
    server, basis, ordner = _server(tmp_path, config=yaml.safe_dump(ohne))
    with zipfile.ZipFile(basis / L.JAR, "w") as jar:
        jar.writestr("config.yml", CONFIG)
    zeilen = L.vor_dem_start(None, server)
    live = yaml.safe_load((basis / L.CONFIG).read_text(encoding="utf-8"))
    assert L._raster_text(live["welten"]["markstadt"]["raster"]) == "24x32x7", zeilen
    assert not ordner.exists(), zeilen
    assert len(list(basis.glob("raster-alt-markstadt-*"))) == 1
    assert any("einmal nachgetragen welten.markstadt.raster" in z for z in zeilen)


def test_43d_raster_text():
    assert L._raster_text({"parzelle-breite": 24, "parzelle-tiefe": 32, "weg": 7}) == "24x32x7"
    assert L._raster_text(" 64x64x7\n") == "64x64x7"
    assert L._raster_text("64x7") is None
    assert L._raster_text({"parzelle-breite": 0, "parzelle-tiefe": 32, "weg": 7}) is None
    assert L._raster_text("300x32x7") is None, "wie im Plugin: hoechstens 256"
    assert L._raster_text("24x32x40") is None, "Weg hoechstens 32"
    assert L._raster_text(None) is None


def test_43d_nachtrag_nennt_das_raster():
    liste = L.lies_nachtraege()
    assert any(e.get("pfad") == "welten.markstadt.raster" and e.get("aus-vorgabe")
               for e in liste)


def test_43d_jar_vorgabe_hat_den_rasterblock():
    vorgabe = Path("freimarken/paper/src/main/resources/config.yml").read_text(encoding="utf-8")
    raster = yaml.safe_load(vorgabe)["welten"]["markstadt"]["raster"]
    assert L._raster_text(raster) == "24x32x7"
