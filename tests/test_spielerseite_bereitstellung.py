"""Die Bereitstellung der Spielerseite durch den Manager (spielerseite_bereitstellung_service)."""
from __future__ import annotations

import json
import subprocess
from pathlib import Path

import pytest

from app.services import spielerseite_bereitstellung_service as B

REPO = Path(__file__).resolve().parents[1]
STAND_A = "a" * 40
STAND_B = "b" * 40


@pytest.fixture
def ablage(tmp_path, monkeypatch):
    monkeypatch.setattr(B, "stand_datei", lambda: tmp_path / "bereitstellung.json")
    monkeypatch.setattr(B, "protokoll_datei", lambda: tmp_path / "logs" / "bereitstellung.log")
    return tmp_path


def test_repo_stand_liest_ref_gepackt_und_losgeloest(tmp_path):
    git = tmp_path / ".git"
    (git / "refs" / "heads").mkdir(parents=True)
    (git / "HEAD").write_text("ref: refs/heads/main\n", encoding="utf-8")
    (git / "refs" / "heads" / "main").write_text(STAND_A + "\n", encoding="utf-8")
    assert B.repo_stand(tmp_path) == STAND_A
    (git / "refs" / "heads" / "main").unlink()
    (git / "packed-refs").write_text("# pack-refs\n" + STAND_B + " refs/heads/main\n",
                                     encoding="utf-8")
    assert B.repo_stand(tmp_path) == STAND_B
    (git / "HEAD").write_text(STAND_A + "\n", encoding="utf-8")
    assert B.repo_stand(tmp_path) == STAND_A
    assert B.repo_stand(tmp_path / "fehlt") is None


@pytest.mark.parametrize("stand, letzter, erwartet", [
    (STAND_A, {}, True),
    (STAND_A, {"stand": STAND_B, "ergebnis": 0}, True),
    (STAND_A, {"stand": STAND_A, "ergebnis": 0}, False),
    (STAND_A, {"stand": STAND_A, "ergebnis": 1}, True),
    (None, {}, False),
])
def test_faellig_nach_neuem_stand_oder_gescheitertem_lauf(stand, letzter, erwartet):
    assert B.faellig(stand, letzter) is erwartet


def test_dieser_prozess_ist_nicht_system():
    """Gemessen, nicht vorgegeben: Proben und Entwicklung laufen nie als SYSTEM - dort
    legt die Bereitstellung kein Windows-Konto an."""
    assert B.laeuft_als_system() is False


class _Faden:
    gestartet: list = []
    ziele: list = []

    def __init__(self, *, target, args, daemon, name):
        self.target = target
        self.args = args

    def start(self):
        _Faden.gestartet.append(self.args)
        _Faden.ziele.append(self.target)


@pytest.fixture
def faden(monkeypatch):
    _Faden.gestartet = []
    _Faden.ziele = []
    monkeypatch.setattr(B.threading, "Thread", _Faden)
    monkeypatch.setattr(B, "repo_stand", lambda repo=None: STAND_A)
    return _Faden.gestartet


def test_ohne_system_geschieht_beim_start_nichts(ablage, faden, monkeypatch):
    monkeypatch.setattr(B, "laeuft_als_system", lambda: False)
    assert B.starte_beim_managerstart() is False
    assert faden == []


def test_als_system_mit_neuem_stand_im_hintergrund(ablage, faden, monkeypatch):
    monkeypatch.setattr(B, "laeuft_als_system", lambda: True)
    assert B.starte_beim_managerstart() is True
    assert faden == [(STAND_A,)]
    assert _Faden.ziele == [B.stelle_im_hintergrund_bereit]
    # Derselbe Stand nach einem gelungenen Lauf: nichts mehr zu tun.
    B.stand_datei().write_text(json.dumps({"stand": STAND_A, "ergebnis": 0}), encoding="utf-8")
    assert B.starte_beim_managerstart() is False
    assert len(faden) == 1


def test_einstellung_aus_schaltet_die_bereitstellung_ab(ablage, faden, monkeypatch):
    monkeypatch.setattr(B, "laeuft_als_system", lambda: True)
    monkeypatch.setattr(B.get_settings(), "spielerseite_bereitstellen", False)
    assert B.starte_beim_managerstart() is False
    assert faden == []


@pytest.mark.parametrize("code, gemeldet", [(0, False), (1, True)])
def test_ausfuehren_haelt_das_ergebnis_fest_und_meldet_ein_scheitern(ablage, monkeypatch,
                                                                     code, gemeldet):
    aufrufe = []

    def lauf(befehl, **kw):
        aufrufe.append(befehl)
        kw["stdout"].write("Ausgabe des Skripts\n")
        return subprocess.CompletedProcess(befehl, code)

    meldungen = []
    from app.services import meldung_service

    monkeypatch.setattr(B.subprocess, "run", lauf)
    monkeypatch.setattr(meldung_service, "melde",
                        lambda titel, inhalt, **kw: meldungen.append(titel) or (True, ""))
    assert B.fuehre_aus(STAND_A) == code
    assert aufrufe[0][-2:] == ["-File", str(B.skript())]
    assert "-NonInteractive" in aufrufe[0]
    festgehalten = json.loads(B.stand_datei().read_text(encoding="utf-8"))
    assert festgehalten["stand"] == STAND_A and festgehalten["ergebnis"] == code
    assert B.protokoll_datei().read_text(encoding="utf-8") == "Ausgabe des Skripts\n"
    assert (meldungen == ["Spielerseite: Bereitstellung gescheitert"]) is gemeldet
    # Ein gescheiterter Lauf ist beim naechsten Start wieder faellig.
    assert B.faellig(STAND_A, B.letzter_lauf()) is gemeldet


@pytest.mark.parametrize("code, nachgezogen", [(0, False), (1, True), (124, True), (-1, False)])
def test_nur_ein_gescheiterter_lauf_zieht_nach(monkeypatch, code, nachgezogen):
    """-1 heisst: ein anderer Lauf haelt das Schloss - der zieht selbst nach."""
    monkeypatch.setattr(B, "fuehre_aus", lambda stand=None: code)
    gezogen = []
    monkeypatch.setattr(B, "ziehe_nach", lambda stand, **kw: gezogen.append(stand) or 0)
    monkeypatch.setattr(B, "_fuehre_skript_aus", lambda *a: 0)
    B.stelle_im_hintergrund_bereit(STAND_A)
    assert (gezogen == [STAND_A]) is nachgezogen


@pytest.mark.parametrize("antworten, wartezeiten", [([1, 1, 0], 2), ([1] * 99, 15)])
def test_der_erste_lauf_wartet_auf_die_tabellen_aber_nicht_ewig(monkeypatch, antworten,
                                                               wartezeiten):
    """Sonst meldete jedes Update mit neuen Tabellen erst einmal ein Scheitern."""
    folge = iter(antworten)
    gewartet = []
    monkeypatch.setattr(B, "_fuehre_skript_aus", lambda pfad, protokoll, *argumente:
                        next(folge) if argumente == ("-NurPruefen",) else 1 / 0)
    monkeypatch.setattr(B, "fuehre_aus", lambda stand=None: gewartet.append("bereit") or 0)
    B.stelle_im_hintergrund_bereit(STAND_A, warte=gewartet.append)
    assert gewartet == [60] * wartezeiten + ["bereit"]


def test_nachzug_fragt_nur_bis_die_tabellen_stehen_dann_einmal_bereitstellen(ablage,
                                                                           monkeypatch):
    """Die Tabellen des Spielservers kommen erst mit seinem naechsten Start; bis dahin nur
    das Datenbankskript mit -NurPruefen (es schreibt nichts, die Seite laeuft), danach EINE
    ganze Bereitstellung. Die Erwartungen sind feste Werte, nicht die geprueften Funktionen."""
    ergebnisse = iter([1, 1, 0])
    skripte = []

    def lauf(pfad, protokoll, *argumente):
        skripte.append((pfad, protokoll.name, argumente))
        return next(ergebnisse)

    bereitgestellt = []
    gewartet = []
    monkeypatch.setattr(B, "_fuehre_skript_aus", lauf)
    monkeypatch.setattr(B, "fuehre_aus",
                        lambda stand=None, **kw: bereitgestellt.append((stand, kw)) or 7)
    assert B.ziehe_nach(STAND_A, warte=gewartet.append) == 7
    assert gewartet == [15 * 60] * 3
    datenbank = REPO / "spielerseite" / "skripte" / "datenbank_einrichten.ps1"
    assert skripte == [(datenbank, "spielerseite-datenbank-nachzug.log", ("-NurPruefen",))] * 3
    assert bereitgestellt == [(STAND_A, {"aus_dem_nachzug": True})]


def test_skript_bekommt_seine_argumente_hinter_dem_pfad(ablage, monkeypatch):
    aufrufe = []
    monkeypatch.setattr(B.subprocess, "run", lambda befehl, **kw: aufrufe.append(befehl)
                        or subprocess.CompletedProcess(befehl, 0))
    ziel = REPO / "spielerseite" / "skripte" / "datenbank_einrichten.ps1"
    assert B._fuehre_skript_aus(ziel, ablage / "nachzug.log", "-NurPruefen") == 0
    assert aufrufe[0][-3:] == ["-File", str(ziel), "-NurPruefen"]
    assert B._fuehre_skript_aus(ziel, ablage / "nachzug.log") == 0
    assert aufrufe[1][-2:] == ["-File", str(ziel)]


@pytest.mark.parametrize("nachzug", [False, True])
def test_meldung_verspricht_nur_was_noch_kommt(ablage, monkeypatch, nachzug):
    """Nach dem Lauf aus dem Nachzug endet der Faden - die Meldung darf dann keine weitere
    Pruefung in 15 Minuten ankuendigen."""
    from app.services import meldung_service

    texte = []
    monkeypatch.setattr(B, "_fuehre_skript_aus", lambda *a: 1)
    monkeypatch.setattr(meldung_service, "melde",
                        lambda titel, inhalt, **kw: texte.append(inhalt) or (True, ""))
    assert B.fuehre_aus(STAND_A, aus_dem_nachzug=nachzug) == 1
    assert len(texte) == 1
    assert ("alle 15 Minuten" in texte[0]) is (not nachzug)
    assert "naechsten Start" in texte[0]


def test_das_skript_gibt_es_und_der_start_ruft_die_bereitstellung():
    """Regel mit Anschluss: Der Start des Managers ruft sie, und das Skript liegt da."""
    assert B.skript() == REPO / "scripts" / "spielerseite_bereitstellen.ps1"
    assert B.datenbank_skript() == REPO / "spielerseite" / "skripte" / "datenbank_einrichten.ps1"
    assert B.skript().is_file() and B.datenbank_skript().is_file()
    start = (REPO / "app" / "main.py").read_text(encoding="utf-8")
    assert "spielerseite_bereitstellung_service.starte_beim_managerstart()" in start
    update = (REPO / "scripts" / "deploy_from_github.ps1").read_text(encoding="utf-8")
    assert "spielerseite_neustarten" not in update and "-NurEinrichten" not in update
