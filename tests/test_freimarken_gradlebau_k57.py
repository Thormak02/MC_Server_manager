"""Der Gradle-Aufruf von ``_baue_mit_gradle`` [Bahn K57]: Rueckgabecode, Frist, Jar.

DER ECHTE BAU WIRD ABGESETZT: ``subprocess.run`` ist ersetzt, ``PFAD_GEBAUT`` zeigt in
``tmp_path``. Geprueft wird, was der Dienst aus dem Ergebnis macht - und wie er den
Prozess ruft (kein ``shell=True``, mit der Frist, im Ordner des Plugin-Baums).
"""
from __future__ import annotations

import subprocess

import pytest

from app.services import freimarken_einrichtung_service as e


class _Fertig:
    def __init__(self, code=0, stdout="", stderr=""):
        self.returncode = code
        self.stdout = stdout
        self.stderr = stderr


@pytest.fixture()
def gebaut(tmp_path, monkeypatch):
    ordner = tmp_path / "libs"
    ordner.mkdir()
    monkeypatch.setattr(e, "PFAD_GEBAUT", ordner)
    return ordner


def _ersetze(monkeypatch, antwort):
    """Ersetzt subprocess.run; liefert die Liste der Aufrufe (befehl, rest)."""
    aufrufe: list[tuple] = []

    def gefaelscht(befehl, **rest):
        aufrufe.append((befehl, rest))
        if isinstance(antwort, BaseException):
            raise antwort
        return antwort

    monkeypatch.setattr(subprocess, "run", gefaelscht)
    return aufrufe


def test_code_0_mit_jar_meldet_das_jar(monkeypatch, gebaut):
    (gebaut / "Freimarken-0.1.0.jar").write_bytes(b"PK")
    _ersetze(monkeypatch, _Fertig(0, "BUILD SUCCESSFUL"))

    ok, zeile = e._baue_mit_gradle("java", {})

    assert ok is True
    assert zeile == "Plugin gebaut: Freimarken-0.1.0.jar"


def test_code_0_ohne_jar_ist_eine_klare_meldung_kein_absturz(monkeypatch, gebaut):
    _ersetze(monkeypatch, _Fertig(0, "BUILD SUCCESSFUL"))

    ok, zeile = e._baue_mit_gradle("java", {})

    assert ok is False
    assert "kein Jar" in zeile
    assert str(gebaut) in zeile


def test_code_1_traegt_nur_den_schwanz_der_ausgabe(monkeypatch, gebaut):
    anfang = "ANFANGSMARKE" + "a" * 3000
    ende = "b" * 100 + "URSACHE-HINTEN"
    _ersetze(monkeypatch, _Fertig(1, anfang, ende))

    ok, zeile = e._baue_mit_gradle("java", {})

    assert ok is False
    kopf = "Der Bau des Plugins ist gescheitert:\n"
    assert zeile.startswith(kopf)
    rest = zeile[len(kopf):]
    assert len(rest) == 1500
    assert rest.endswith("URSACHE-HINTEN")
    assert "ANFANGSMARKE" not in zeile


def test_code_1_mit_kurzer_ausgabe_bleibt_ganz_und_ohne_none(monkeypatch, gebaut):
    _ersetze(monkeypatch, _Fertig(1, None, "  kurzer Fehler  \n"))

    ok, zeile = e._baue_mit_gradle("java", {})

    assert ok is False
    assert zeile == "Der Bau des Plugins ist gescheitert:\nkurzer Fehler"


def test_frist_ueberschritten_nennt_die_minuten_und_haengt_nicht(monkeypatch, gebaut):
    _ersetze(monkeypatch, subprocess.TimeoutExpired(cmd="java", timeout=e.FRIST_BAU))

    ok, zeile = e._baue_mit_gradle("java", {})

    assert ok is False
    assert str(e.FRIST_BAU // 60) + " Minuten" in zeile
    assert "abgebrochen" in zeile


def test_java_oder_gradle_fehlt_ist_eine_meldung(monkeypatch, gebaut):
    _ersetze(monkeypatch, FileNotFoundError("java.exe nicht gefunden"))

    ok, zeile = e._baue_mit_gradle("java", {})

    assert ok is False
    assert zeile == "Der Bau liess sich nicht starten: java.exe nicht gefunden"


def test_aufruf_ohne_shell_mit_frist_im_baum(monkeypatch, gebaut):
    aufrufe = _ersetze(monkeypatch, _Fertig(1, "x"))
    umgebung = {"JAVA_HOME": "heim"}

    e._baue_mit_gradle("C:/jdk/bin/java.exe", umgebung)

    assert len(aufrufe) == 1
    befehl, rest = aufrufe[0]
    assert isinstance(befehl, list), "eine Liste, kein Kommandostring"
    assert not rest.get("shell"), "kein shell=True"
    assert befehl[0] == "C:/jdk/bin/java.exe"
    assert befehl[-2:] == [":paper:jar", "--console=plain"]
    assert str(e.PFAD_WRAPPER) in befehl
    assert rest.get("timeout") == e.FRIST_BAU == 900
    assert rest.get("cwd") == str(e.PFAD_FREIMARKEN)
    assert rest.get("env") is umgebung
