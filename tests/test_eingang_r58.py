"""Eingang [R58]: Fertig-Marke, Uebernahme der Bauseite, Freigabe-Skript, NAS-Skript."""
from __future__ import annotations

import subprocess
import sys
from pathlib import Path

import pytest

from app.core.config import get_settings
from app.services import eingang_service as E
from app.services import live_start_service as L

WURZEL = Path(__file__).resolve().parent.parent
FREIGEBEN = WURZEL / "scripts" / "eingang_freigeben.py"


@pytest.fixture()
def daten(tmp_path, monkeypatch):
    monkeypatch.setattr(get_settings(), "data_dir", tmp_path / "data")
    (tmp_path / "data").mkdir()
    # conftest biegt bauseite_ordner auf einen leeren Ordner; hier gilt wieder data/altfurt.
    monkeypatch.setattr(L, "bauseite_ordner", lambda: tmp_path / "data" / L.BAUSEITE_ORDNER)
    return tmp_path / "data"


def _lieferung(ordner: Path, inhalt: str = "eins") -> Path:
    ordner.mkdir(parents=True, exist_ok=True)
    (ordner / L.BAUSEITE_SKRIPT).write_text("print('x')\n", encoding="utf-8")
    (ordner / "welt").mkdir(exist_ok=True)
    (ordner / "welt" / "region.mca").write_text(inhalt, encoding="utf-8")
    return ordner


def _marke(ordner: Path, zeilen=None) -> None:
    (ordner / E.MARKE).write_text(
        "\n".join(zeilen or [E.ordner_abdruck(ordner)]) + "\n", encoding="utf-8")


def test_abdruck_laesst_werkzeug_und_marke_aus_und_gleicht_bauseite(tmp_path):
    a = _lieferung(tmp_path / "a")
    b = _lieferung(tmp_path / "b")
    (b / "werkzeug").mkdir()
    (b / "werkzeug" / "x.txt").write_text("w", encoding="utf-8")
    (b / "__pycache__").mkdir()
    (b / "__pycache__" / "m.pyc").write_bytes(b"1")
    (b / "welt" / "z.pyc").write_bytes(b"1")
    _marke(b)
    assert E.ordner_abdruck(a) == E.ordner_abdruck(b) == L.bauseite_abdruck(b)
    (b / "welt" / "region.mca").write_text("zwei", encoding="utf-8")
    assert E.ordner_abdruck(a) != E.ordner_abdruck(b)


def test_lies_marke(tmp_path):
    assert E.lies_marke(tmp_path) is None
    (tmp_path / E.MARKE).write_text("\nbasis: ab\n", encoding="utf-8")
    assert E.lies_marke(tmp_path) is None
    (tmp_path / E.MARKE).write_text("abc\nbasis: 12ef\nfreigegeben: jetzt\n", encoding="utf-8")
    assert E.lies_marke(tmp_path) == {"abdruck": "abc", "basis": "12ef", "freigegeben": "jetzt"}


def test_vollstaendig_halbe_kopie_und_aenderung(tmp_path):
    q = _lieferung(tmp_path / "q")
    _marke(q)
    halb = tmp_path / "halb"
    halb.mkdir()
    (halb / L.BAUSEITE_SKRIPT).write_text("print('x')\n", encoding="utf-8")
    (halb / E.MARKE).write_text((q / E.MARKE).read_text(encoding="utf-8"), encoding="utf-8")
    assert E.vollstaendig(q) is not None
    assert E.vollstaendig(halb) is None
    (q / "welt" / "region.mca").write_text("anders", encoding="utf-8")
    assert E.vollstaendig(q) is None


def test_uebernahme_mit_genau_einer_vorfassung(daten):
    ein = _lieferung(daten / "eingang" / "altfurt", "eins")
    _marke(ein)
    assert L.bauseite_abdruck(L.bauseite_ordner()) is None
    zeilen = E.uebernimm_bauseite()
    assert len(zeilen) == 1 and zeilen[0].startswith("Eingang: Altfurt-Lieferung uebernommen")
    assert (daten / "altfurt" / "welt" / "region.mca").read_text(encoding="utf-8") == "eins"
    assert not (daten / "altfurt-vorher").exists()
    assert E.uebernimm_bauseite() == []  # gleicher Abdruck: nichts zu tun
    # zweite Lieferung: die erste wird Vorfassung
    (ein / "welt" / "region.mca").write_text("zwei", encoding="utf-8")
    _marke(ein)
    assert len(E.uebernimm_bauseite()) == 1
    assert (daten / "altfurt-vorher" / "welt" / "region.mca").read_text(encoding="utf-8") == "eins"
    # dritte: die alte Vorfassung weicht, und die Zeile sagt es
    (ein / "welt" / "region.mca").write_text("drei", encoding="utf-8")
    _marke(ein)
    zeilen = E.uebernimm_bauseite()
    assert "Vorfassung entfernt" in zeilen[0]
    assert (daten / "altfurt-vorher" / "welt" / "region.mca").read_text(encoding="utf-8") == "zwei"
    assert (daten / "altfurt" / "welt" / "region.mca").read_text(encoding="utf-8") == "drei"
    assert not (daten / "altfurt.neu").exists()


def test_uebernahme_raeumt_reste_der_neu_kopie_weg(daten):
    ein = _lieferung(daten / "eingang" / "altfurt")
    _marke(ein)
    (daten / "altfurt.neu").mkdir()
    (daten / "altfurt.neu" / "alt.txt").write_text("rest", encoding="utf-8")
    assert len(E.uebernimm_bauseite()) == 1
    assert not (daten / "altfurt" / "alt.txt").exists()


def test_unvollstaendig_ohne_marke_und_ohne_ordner(daten):
    assert E.uebernimm_bauseite() == []
    ein = _lieferung(daten / "eingang" / "altfurt")
    zeilen = E.uebernimm_bauseite()
    assert zeilen == ["Eingang: Altfurt-Lieferung ohne Fertig-Marke - nicht uebernommen."]
    _marke(ein)
    (ein / "welt" / "region.mca").write_text("halb", encoding="utf-8")
    zeilen = E.uebernimm_bauseite()
    assert "noch unvollstaendig (Spiegel laeuft)" in zeilen[0] and "bleibt" in zeilen[0]
    assert not (daten / "altfurt").exists()


def test_freigeben_ende_zu_ende(tmp_path):
    q = _lieferung(tmp_path / "q")
    (q / "werkzeug").mkdir()
    (q / "werkzeug" / "w.txt").write_text("w", encoding="utf-8")
    (q / "welt" / "neu.txt").write_text("neu", encoding="utf-8")
    z = tmp_path / "z"
    (z / "alt" / "tief").mkdir(parents=True)
    (z / "alt" / "tief" / "alt.txt").write_text("alt", encoding="utf-8")
    (z / E.MARKE).write_text("alte-marke\n", encoding="utf-8")
    lauf = subprocess.run([sys.executable, "-I", str(FREIGEBEN), str(q), str(z),
                           "--basis", "cafe01"], capture_output=True, text=True, cwd=tmp_path)
    assert lauf.returncode == 0, lauf.stderr
    assert not (z / "alt").exists()
    assert not (z / "werkzeug").exists()
    assert (z / "welt" / "neu.txt").read_text(encoding="utf-8") == "neu"
    marke = E.vollstaendig(z)
    assert marke is not None and marke["basis"] == "cafe01" and "freigegeben" in marke
    assert b"\r" not in (z / E.MARKE).read_bytes()
    assert "Abdruck" in lauf.stdout
    fehler = subprocess.run([sys.executable, "-I", str(FREIGEBEN), str(tmp_path / "nix"), str(z)],
                            capture_output=True, text=True, cwd=tmp_path)
    assert fehler.returncode != 0


def test_setup_nas_sync_spiegelt_eingang():
    text = (WURZEL / "scripts" / "setup_nas_sync.ps1").read_text(encoding="utf-8")
    assert r'robocopy "$NasPath\eingang" "$LocalData\eingang" /MIR /R:0 /W:0' in text
    assert 'icacls $eingang /grant "${RunAsUser}:(OI)(CI)M"' in text
    # Laufzeitvariablen im Here-String mit Backtick - hier gibt es keine neue
    zeile = [z for z in text.splitlines() if "robocopy" in z and "eingang" in z][0]
    assert "`$" not in zeile
