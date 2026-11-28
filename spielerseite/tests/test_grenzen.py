"""Quelltexttafeln: was für das ganze Paket gilt, gelesen aus den Dateien selbst.

Jede Tafel zählt, was sie gesehen hat, und prüft gegen NAMEN oder eine ZAHL - eine Tafel,
die nichts gefunden hat, ist sonst grün und blind.
"""
from __future__ import annotations

import ast
import json
import re
import subprocess
import sys

from spielerseite.tests.hilfen import PAKET, module_des_pakets, sql_konstanten

WURZEL = PAKET.parent
PROBEN = PAKET / "tests"

# Die Lesesätze dieses Bauabschnitts. Kommt einer dazu, gehört er hier hinein - und die
# Probe gegen das echte Probenschema führt ihn dann von selbst einmal aus.
ERWARTETE_SQL = {
    "verknuepfung.SQL_CODE_PRUEFEN",
    "namen.SQL_NAME", "namen.SQL_NAMEN",
    "profil.SQL_DABEI_SEIT", "profil.SQL_SPIELZEIT", "profil.SQL_RANG", "profil.SQL_MARK",
    "profil.SQL_GOLDMARK", "profil.SQL_BERUFE", "profil.SQL_PARZELLEN",
    "profil.SQL_FREISTAEDTE", "profil.SQL_GRUNDSTUECKE", "profil.SQL_INSELN",
    "profil.SQL_TAGESBONUS",
    "meldungen.SQL_MELDUNGEN",
}
EIGENE_TABELLEN = {"sitzungen", "eingeloeste_codes"}


def _dateien(*endungen: str, mit_proben: bool = True):
    for pfad in sorted(PAKET.rglob("*")):
        if not pfad.is_file() or "__pycache__" in pfad.parts:
            continue
        if not mit_proben and PROBEN in pfad.parents:
            continue
        if endungen and pfad.suffix not in endungen:
            continue
        yield pfad


def _baeume():
    for pfad in _dateien(".py", mit_proben=False):
        yield pfad, ast.parse(pfad.read_text(encoding="utf-8"))


# --- kein Manager im Prozess -----------------------------------------------------------

def test_keine_datei_laedt_den_manager():
    # Die Muster werden zusammengesetzt, damit diese Datei sich nicht selbst findet.
    verboten = ["import" + " app", "from" + " app"]
    muster = re.compile(r"(?:import_module|__import__)\(\s*['" + '"' + r"]app\b")
    treffer, gelesen = [], 0
    for pfad in _dateien():
        if pfad.suffix in (".woff2", ".ico", ".png"):
            continue
        text = pfad.read_text(encoding="utf-8", errors="ignore")
        gelesen += 1
        for wort in verboten:
            if wort in text:
                treffer.append(pfad.relative_to(WURZEL).as_posix() + ": " + wort)
        if muster.search(text):
            treffer.append(pfad.relative_to(WURZEL).as_posix() + ": import_module")
    assert treffer == []
    # Gelesen wurden wirklich alle Quelltexte, auch diese Datei hier.
    assert gelesen >= 30
    assert any(p.name == "test_grenzen.py" for p in _dateien(".py"))


def test_kein_modul_des_managers_im_prozess():
    """In einem frischen Prozess jedes Modul der Seite laden und nachsehen."""
    code = (
        "import importlib, json, pkgutil, sys\n"
        "sys.path.insert(0, " + repr(str(WURZEL)) + ")\n"
        "import spielerseite\n"
        "namen = [i.name for i in pkgutil.walk_packages(spielerseite.__path__, 'spielerseite.')]\n"
        "for n in namen: importlib.import_module(n)\n"
        "fremd = sorted(m for m in sys.modules if m == 'app' or m.startswith('app.'))\n"
        "print(json.dumps({'geladen': len(namen), 'fremd': fremd}))\n"
    )
    lauf = subprocess.run([sys.executable, "-c", code], cwd=str(WURZEL), capture_output=True,
                          text=True, timeout=180)
    assert lauf.returncode == 0, lauf.stderr[-2000:]
    ergebnis = json.loads(lauf.stdout.strip().splitlines()[-1])
    assert ergebnis["fremd"] == []
    assert ergebnis["geladen"] >= 20


# --- Zeit nur über die Uhr ----------------------------------------------------------------

def test_zeit_kommt_nur_aus_der_uhr():
    verboten = {"now", "utcnow", "today", "time", "monotonic", "perf_counter"}
    treffer, gesehen = [], 0
    for pfad, baum in _baeume():
        gesehen += 1
        if pfad.name == "uhr.py":
            continue
        for knoten in ast.walk(baum):
            if (isinstance(knoten, ast.Call) and isinstance(knoten.func, ast.Attribute)
                    and knoten.func.attr in verboten
                    and isinstance(knoten.func.value, ast.Name)
                    and knoten.func.value.id in {"datetime", "date", "time"}):
                treffer.append(pfad.name + ":" + str(knoten.lineno))
    assert treffer == []
    assert gesehen >= 18
    # Gegenrichtung: in uhr.py steht der eine Zugriff.
    uhr = (PAKET / "uhr.py").read_text(encoding="utf-8")
    assert "datetime.now(timezone.utc)" in uhr


def _sql_saetze() -> dict[str, str]:
    saetze: dict[str, str] = {}
    for modul in module_des_pakets():
        for name, wert in vars(modul).items():
            werte = wert if isinstance(wert, tuple) else (wert,)
            for i, einzel in enumerate(werte):
                if isinstance(einzel, str) and re.match(
                        r"\s*(SELECT|INSERT|UPDATE|DELETE|CREATE|REPLACE)\s", einzel, re.I):
                    saetze[modul.__name__ + "." + name + ("" if len(werte) == 1 else
                                                          "[" + str(i) + "]")] = einzel
    return saetze


def test_kein_now_im_sql():
    saetze = _sql_saetze()
    verboten = ("NOW(", "CURRENT_TIMESTAMP", "UTC_TIMESTAMP", "CURDATE", "CURTIME",
                "SYSDATE", "CURRENT_DATE", "LOCALTIME")
    treffer = [name + ": " + wort for name, satz in saetze.items() for wort in verboten
               if wort in satz.upper()]
    assert treffer == []
    # 15 Lesesätze, 7 eigene Schreibsätze, Stand und zwei Schritte des Schemas.
    assert len(saetze) >= 25, sorted(saetze)


# --- Lesen und Schreiben -----------------------------------------------------------------

def test_lesesaetze_vollstaendig_und_alle_select():
    gefunden = sql_konstanten("SQL_")
    assert set(gefunden) == ERWARTETE_SQL
    for name, satz in gefunden.items():
        assert satz.startswith("SELECT "), name
        assert ";" not in satz, name


def test_eigene_schreibsaetze_treffen_nur_eigene_tabellen():
    gefunden = sql_konstanten("EIGEN_")
    assert len(gefunden) == 7, sorted(gefunden)
    for name, satz in gefunden.items():
        tabellen = set(re.findall(r"\b(?:INTO|UPDATE|FROM|JOIN)\s+([a-z_]+)", satz))
        assert tabellen and tabellen <= EIGENE_TABELLEN, (name, tabellen)


def _erstes_argument_ist_konstante(knoten: ast.expr, vorsilbe: str) -> bool:
    if isinstance(knoten, ast.Name):
        return knoten.id.startswith(vorsilbe)
    # SQL_NAMEN.format(platzhalter=...) - der Satz bleibt eine Konstante.
    return (isinstance(knoten, ast.Call) and isinstance(knoten.func, ast.Attribute)
            and knoten.func.attr == "format" and isinstance(knoten.func.value, ast.Name)
            and knoten.func.value.id.startswith(vorsilbe))


def test_jeder_aufruf_nennt_eine_konstante():
    """``.frage(`` bekommt ``SQL_...``, ``.frage_eigen(``/``.schreibe_eigen(`` ``EIGEN_...``.

    Reicht eine Hilfsfunktion ihren Parameter weiter (``_eine(quelle, sql, ...)``), dann
    gilt die Regel für JEDEN Aufruf dieser Hilfsfunktion.
    """
    regeln = {"frage": "SQL_", "frage_eigen": "EIGEN_", "schreibe_eigen": "EIGEN_"}
    weiterreicher: dict[str, tuple[int, str]] = {}
    treffer, gezaehlt = [], {name: 0 for name in regeln}

    baeume = list(_baeume())
    for pfad, baum in baeume:
        for funktion in [k for k in ast.walk(baum) if isinstance(k, ast.FunctionDef)]:
            parameter = [a.arg for a in funktion.args.args]
            for knoten in ast.walk(funktion):
                if not (isinstance(knoten, ast.Call) and isinstance(knoten.func, ast.Attribute)
                        and knoten.func.attr in regeln and knoten.args):
                    continue
                gezaehlt[knoten.func.attr] += 1
                erstes = knoten.args[0]
                vorsilbe = regeln[knoten.func.attr]
                if _erstes_argument_ist_konstante(erstes, vorsilbe):
                    continue
                if isinstance(erstes, ast.Name) and erstes.id in parameter:
                    weiterreicher[funktion.name] = (parameter.index(erstes.id), vorsilbe)
                    continue
                treffer.append(pfad.name + ":" + str(knoten.lineno))

    # Die Aufrufe der Weiterreicher.
    weitergereicht = 0
    for pfad, baum in baeume:
        for knoten in ast.walk(baum):
            if (isinstance(knoten, ast.Call) and isinstance(knoten.func, ast.Name)
                    and knoten.func.id in weiterreicher):
                stelle, vorsilbe = weiterreicher[knoten.func.id]
                weitergereicht += 1
                if not _erstes_argument_ist_konstante(knoten.args[stelle], vorsilbe):
                    treffer.append(pfad.name + ":" + str(knoten.lineno))

    assert treffer == []
    assert set(weiterreicher) == {"_eine", "_liste"}
    assert weitergereicht == 12
    assert gezaehlt["frage"] >= 5 and gezaehlt["frage_eigen"] >= 1
    assert gezaehlt["schreibe_eigen"] >= 6


def test_keine_orm_und_nur_eine_engine():
    verboten = {"declarative_base", "sessionmaker", "create_all", "Column", "relationship",
                "mapped_column", "DeclarativeBase", "Session"}
    treffer, engine_orte = [], set()
    for pfad, baum in _baeume():
        for knoten in ast.walk(baum):
            name = (knoten.id if isinstance(knoten, ast.Name)
                    else knoten.attr if isinstance(knoten, ast.Attribute) else None)
            if name in verboten:
                treffer.append(pfad.name + ":" + name)
            if name == "create_engine":
                engine_orte.add(pfad.name)
            if isinstance(knoten, ast.ImportFrom) and (knoten.module or "").startswith(
                    "sqlalchemy.orm"):
                treffer.append(pfad.name + ": sqlalchemy.orm")
    assert treffer == []
    assert engine_orte == {"datenbank.py"}


# --- Vorlagen und statische Dateien ----------------------------------------------------------

def test_vorlagen_maskieren_alles():
    vorlagen = list(_dateien(".html"))
    assert len(vorlagen) >= 7
    for pfad in vorlagen:
        text = pfad.read_text(encoding="utf-8")
        for verboten in ("|safe", "| safe", "autoescape false", "autoescape False", "Markup"):
            assert verboten not in text, (pfad.name, verboten)
    darstellung = (PAKET / "darstellung.py").read_text(encoding="utf-8")
    assert "autoescape=True" in darstellung
    for pfad, baum in _baeume():
        for knoten in ast.walk(baum):
            if isinstance(knoten, ast.keyword) and knoten.arg == "autoescape":
                assert isinstance(knoten.value, ast.Constant) and knoten.value.value is True


def test_nichts_wird_von_fremden_servern_geladen():
    lade = re.compile(r"<(link|img|script|iframe|source|video|audio|embed|object)\b[^>]*?"
                      r"\b(?:src|href)=\"([^\"]*)\"", re.I)
    gesehen = 0
    for pfad in _dateien(".html"):
        text = pfad.read_text(encoding="utf-8")
        assert "<script" not in text.lower(), pfad.name
        assert " style=" not in text, pfad.name           # die CSP sperrt Inline-Stile
        for _, ziel in lade.findall(text):
            gesehen += 1
            assert ziel.startswith("/") and not ziel.startswith("//"), (pfad.name, ziel)
    assert gesehen >= 4
    for pfad in _dateien(".css"):
        text = pfad.read_text(encoding="utf-8").lower()
        assert "@import" not in text and "url(http" not in text and "url(//" not in text
        for ziel in re.findall(r"url\('([^']*)'\)", text):
            assert ziel.startswith("/statisch/"), ziel


def test_schriften_liegen_als_kopie_bei():
    css = (PAKET / "statisch" / "css" / "schriften.css").read_text(encoding="utf-8")
    dateien = re.findall(r"url\('/statisch/fonts/([^']+)'\)", css)
    assert len(dateien) == 12
    for name in dateien:
        assert (PAKET / "statisch" / "fonts" / name).is_file(), name
    assert (PAKET / "statisch" / "fonts" / "LICENSE.txt").is_file()


def test_nichts_vertrauliches_im_paket():
    """Das Repo ist öffentlich: keine Mailadressen, keine NAS- oder UNC-Pfade, keine
    Rechnernamen aus dem Hausnetz."""
    mail = re.compile(r"[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(?:\.[A-Za-z0-9-]+)*\.[A-Za-z]{2,}")
    verboten = ["friedrich" + "nas", "friedrichs" + "-serv", chr(92) * 2 + "friedrich"]
    gelesen = 0
    for pfad in _dateien(".py", ".html", ".css", ".txt", ".svg"):
        if pfad.name == "LICENSE.txt":
            continue
        text = pfad.read_text(encoding="utf-8")
        gelesen += 1
        assert not mail.search(text), (pfad.name, mail.search(text).group(0))
        for wort in verboten:
            assert wort not in text.lower(), (pfad.name, wort)
    assert gelesen >= 30
