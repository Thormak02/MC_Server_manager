"""Quelltexttafeln: was für das ganze Paket gilt, gelesen aus den Dateien selbst.

Jede Tafel zählt, was sie gesehen hat, und prüft gegen NAMEN oder eine ZAHL - eine Tafel,
die nichts gefunden hat, ist sonst grün und blind. Die Tafeln, die nach einer GESTALT im
Quelltext suchen, führen je Gestalt eine Gegenprobe an einem Beispieltext: Sie muss
getroffen werden (Notiz waechter-sieht-nur-einen-teil).
"""
from __future__ import annotations

import ast
import json
import re
import subprocess
import sys
from dataclasses import dataclass, field

import pytest

from spielerseite.tests.hilfen import PAKET, module_des_pakets, sql_konstanten

WURZEL = PAKET.parent
PROBEN = PAKET / "tests"

# Die Lesesätze dieses Bauabschnitts. Kommt einer dazu, gehört er hier hinein - und die
# Probe gegen das echte Probenschema führt ihn dann von selbst einmal aus.
ERWARTETE_SQL = {
    "verknuepfung.SQL_CODE_PRUEFEN",
    "namen.SQL_NAME", "namen.SQL_NAMEN",
    # Der Empfänger eines Geschenks im Shop (Plan 12b.7).
    "namen.SQL_KENNUNG_ZUM_NAMEN",
    "profil.SQL_DABEI_SEIT", "profil.SQL_SPIELZEIT", "profil.SQL_RANG", "profil.SQL_MARK",
    "profil.SQL_GOLDMARK", "profil.SQL_BERUFE", "profil.SQL_BERUFSSTUFEN", "profil.SQL_PARZELLEN",
    "profil.SQL_FREISTAEDTE", "profil.SQL_GRUNDSTUECKE", "profil.SQL_INSELN",
    "profil.SQL_TAGESBONUS",
    # 41c: Ehe und Fertigkeiten im Profil, das Bündnis auf der Stadtseite.
    "profil.SQL_EHE", "profil.SQL_FERTIGKEITEN", "staedte.SQL_STADT_BUENDNIS",
    # 42j: der Bündnisname je Stadt, getrennt von SQL_STAEDTE (einzeln abgefangen).
    "staedte.SQL_STAEDTE_BUENDNIS",
    # 42j-n: die Fertigkeitskurve, vom Plugin geschrieben (Schritt 116).
    "profil.SQL_FERTIGKEIT_KURVE",
    "meldungen.SQL_MELDUNGEN",
    # Die öffentlichen Seiten (Schritt 17, zweiter Bauabschnitt).
    "ueberblick.SQL_SPIELER_ZAHL", "ueberblick.SQL_FREISTAEDTE_ZAHL",
    "ranglisten.SQL_RANG_SPIELZEIT", "ranglisten.SQL_RANG_SPIELZEIT_GESAMT",
    "ranglisten.SQL_RANG_VERMOEGEN", "ranglisten.SQL_RANG_WOLKEN",
    "ranglisten.SQL_RANG_STAEDTE", "ranglisten.SQL_RENNEN_STRECKEN",
    "ranglisten.SQL_RENNEN_ALLZEIT", "ranglisten.SQL_RENNEN_WOCHE",
    "staedte.SQL_STAEDTE", "staedte.SQL_STADT", "staedte.SQL_STADT_BUERGER",
    "staedte.SQL_STADT_ANGEBOTE",
    "aushang.SQL_BANNLISTE", "aushang.SQL_TEAM",
    # Kalender, Chronik und Wirtschaftsbericht.
    "termine.SQL_TERMINE", "termine.SQL_TERMINE_VERGANGEN", "termine.SQL_TERMIN_PREISE",
    "termine.SQL_ANGELSIEGER", "chronik.SQL_CHRONIK", "wirtschaft.SQL_GELDMENGE",
    # [Y47-B] Die Siege über Gegner mit eigener Grenze, damit sie die Chronik nicht füllen.
    "chronik.SQL_CHRONIK_SIEGE",
    "wirtschaft.SQL_GRUPPEN", "wirtschaft.SQL_WARENPREISE",
    # Die Bundesprojekte und ihre Gönnerliste.
    "bundesprojekte.SQL_BUNDESPROJEKTE", "bundesprojekte.SQL_SPENDER",
    "ranglisten.SQL_RANG_GOENNER",
    # Die Bezwinger (Q45 G3): Siege über Minibosse.
    "ranglisten.SQL_RANG_BEZWINGER",
    # Das Wappen (Schritt 89): Vorhandensein im Profil, das PNG an eigenem Pfad.
    "profil.SQL_WAPPEN", "wappen.SQL_WAPPEN_BILD",
    # Teil 5/6 P2: Haus, Gestiftetes und Stiftertafel im Profil, das öffentliche Auftragsbrett.
    "profil.SQL_HAUS", "profil.SQL_GEDENKEN", "profil.SQL_STIFTERTAFEL",
    "auftragsbrett.SQL_AUFTRAEGE",
    # Der Entbannungsantrag (40g): geltender Bann beim Eingang, und ob er noch gilt.
    "entbannung.SQL_GELTENDER_BANN", "entbannung.SQL_BANN_GILT",
    # Der Markt von außen (11.12.2026, B40; Nutzer 12.12.): die Kistenshops, gesucht wird in Python.
    "markt.SQL_SHOPS",
}
# Die Sätze ins eigene Schema - beim Namen, nicht als Zahl: Ein neuer Satz kostet hier
# eine Zeile, und die steht im Diff.
ERWARTETE_EIGEN = {
    "sitzung.EIGEN_SITZUNG_ANLEGEN", "sitzung.EIGEN_SITZUNG_HOLEN",
    "sitzung.EIGEN_SITZUNG_BERUEHREN", "sitzung.EIGEN_SITZUNG_LOESCHEN",
    "sitzung.EIGEN_SITZUNGEN_AUFRAEUMEN",
    "verknuepfung.EIGEN_CODE_EINTRAGEN", "verknuepfung.EIGEN_CODES_AUFRAEUMEN",
    "verknuepfung.EIGEN_CODE_ZURUECKNEHMEN",
    # M44: der Umstieg einer alten SHA-256-Einloesung auf HMAC (UPDATE, eigene Tabelle).
    "verknuepfung.EIGEN_CODE_UMSCHREIBEN",
    "allgemein.EIGEN_IMPRESSUM",
    "vertrag.EIGEN_ERKLAERUNG_ANLEGEN", "vertrag.EIGEN_ERKLAERT_AM",
    "vertrag.EIGEN_VERWAISTE_ERKLAERUNGEN_LOESCHEN",
    # Der Shop ohne Abo (Plan 12b.7). Wer welche Tabelle schreibt, hält test_shop.py gegen
    # eigene_tabellen.json.
    "shop.EIGEN_SHOP_EINSTELLUNGEN", "shop.EIGEN_SORTIMENT", "shop.EIGEN_ARTIKEL",
    "shop.EIGEN_EIGENE_BESTELLUNGEN", "shop.EIGEN_MONAT_BEZAHLT",
    "shop.EIGEN_QR", "shop.EIGEN_BESTELLUNG_ANLEGEN", "shop.EIGEN_STORNIERTE_LOESCHEN",
    # 44m-n: Loeschweg 3a - bezahlte Belege nach der Aufbewahrung leeren.
    "shop.EIGEN_BELEGE_LEEREN", "shop.EIGEN_ERKLAERUNGEN_LEEREN", "shop.EIGEN_ANGABEN_LEEREN",
    # Wem eine Bestellung gehört, und die Worte zu einem Geschenk (bestell_angaben).
    "shop.EIGEN_ANGABEN_ANLEGEN", "shop.EIGEN_ANGABEN_ERSETZEN", "shop.EIGEN_VERWAISTE_ANGABEN",
    # Stufenwechsel vorab und die zweimal geschickte Übersicht (Reparaturrunde 1).
    "shop.EIGEN_LAUFENDE_ANDERE_STUFE", "shop.EIGEN_BESTELLTE_ANDERE_STUFE",
    "shop.EIGEN_EIGENE_NUMMER",
    # Die Rechtstexte mit ?fassung= aus der Übersicht: Ist sie die geltende? (Punkt 12) Und
    # wurde unter ihr bestellt - nur dann "gilt nicht mehr" (g3-F1).
    "shop.EIGEN_GELTENDE_FASSUNG", "shop.EIGEN_UNTER_FASSUNG_BESTELLT",
    "abzeichen.EIGEN_ABZEICHEN", "abzeichen.EIGEN_MITGLIEDSCHAFT",
    # Der Entbannungsantrag (40g).
    "entbannung.EIGEN_OFFENE_ANTRAEGE", "entbannung.EIGEN_ANTRAEGE_ZUM_BANN",
    "entbannung.EIGEN_ANTRAG_ANLEGEN", "entbannung.EIGEN_ANTRAG_STAND",
    "entbannung.EIGEN_BANNE_DER_ANTRAEGE", "entbannung.EIGEN_ANTRAEGE_ZUM_BANN_LOESCHEN",
    "entbannung.EIGEN_BEANTWORTETE_LOESCHEN",
    # Die Auskunft (KI-Fragen, auskunft.py): Schalter, Tageszähler, Anlegen mit Schalter und
    # Grenze im selben Satz, Meine Fragen, die eigene Frage, Löschen nach der Frist.
    "auskunft.EIGEN_SCHALTER", "auskunft.EIGEN_HEUTE_GEZAEHLT", "auskunft.EIGEN_FRAGE_ANLEGEN",
    "auskunft.EIGEN_MEINE_FRAGEN", "auskunft.EIGEN_FRAGE", "auskunft.EIGEN_ALTE_FRAGEN_LOESCHEN",
    # Das Konto: Mailadresse, Kennwort, Geräte, Codes per Mail (konten.py, vorgaenge.py).
    "sitzung.EIGEN_FRUEHERE_SITZUNGEN_LOESCHEN", "konten.EIGEN_KONTO_ZUR_MAIL",
    "konten.EIGEN_KONTO", "konten.EIGEN_KONTO_ANLEGEN", "konten.EIGEN_KENNWORT_AENDERN",
    "konten.EIGEN_KENNWORT_ANLEGEN", "konten.EIGEN_KONTO_DES_SPIELERS",
    "konten.EIGEN_SPIELER_FREIGEBEN", "konten.EIGEN_SPIELER_SETZEN",
    "konten.EIGEN_VERKNUEPFUNG_LOESEN", "konten.EIGEN_GERAET_PRUEFEN",
    "konten.EIGEN_GERAET_TOKEN_WECHSELN", "konten.EIGEN_GERAET_ANLEGEN",
    "konten.EIGEN_GERAET_BERUEHREN", "konten.EIGEN_GERAETE", "konten.EIGEN_GERAET_LOESCHEN",
    "konten.EIGEN_GERAET_DOPPELT_LOESCHEN", "konten.EIGEN_ANDERE_GERAETE_LOESCHEN",
    "konten.EIGEN_SITZUNGEN_DES_GERAETS", "konten.EIGEN_ANDERE_SITZUNGEN",
    "konten.EIGEN_GERAETE_AUFRAEUMEN", "konten.EIGEN_KONTO_LOESCHEN",
    "konten.EIGEN_KONTO_KENNWORT_LOESCHEN", "konten.EIGEN_VERWAISTE_KENNWOERTER",
    "vorgaenge.EIGEN_VORGAENGE_DES_KONTOS_SCHLIESSEN", "konten.EIGEN_KONTO_GERAETE_LOESCHEN",
    "konten.EIGEN_KONTO_SITZUNGEN_LOESCHEN", "konten.EIGEN_KONTO_VORGAENGE_LOESCHEN",
    "konten.EIGEN_KONTO_MAILS_LOESCHEN", "vorgaenge.EIGEN_CODES_ZAEHLEN",
    "vorgaenge.EIGEN_CODES_ALLE_ZAEHLEN", "vorgaenge.EIGEN_VORGANG_ANLEGEN",
    "vorgaenge.EIGEN_VORGANG_HOLEN", "vorgaenge.EIGEN_VERSUCH_ZAEHLEN",
    "vorgaenge.EIGEN_VORGANG_EINLOESEN", "vorgaenge.EIGEN_VORGANG_SCHLIESSEN",
    "vorgaenge.EIGEN_VORGAENGE_ABLAUFEN", "vorgaenge.EIGEN_VORGAENGE_LOESCHEN",
    "vorgaenge.EIGEN_MAIL_EINREIHEN", "vorgaenge.EIGEN_MAIL_STAND",
    "vorgaenge.EIGEN_MAILS_LOESCHEN",
    # Bezahlen über PayPal Checkout (zahlwuensche schreibt die Seite, der Rest liest nur).
    "zahlung.EIGEN_ZAHLWEG", "zahlung.EIGEN_BESTELLUNG_ZU_ZAHLEN", "zahlung.EIGEN_WUNSCH_ANLEGEN",
    "zahlung.EIGEN_WUNSCH_VORGANG", "zahlung.EIGEN_WUNSCH_ERNEUERN", "zahlung.EIGEN_VORGANG",
    "zahlung.EIGEN_RUECKKEHR", "zahlung.EIGEN_ALTE_WUENSCHE",
}
EIGENE_TABELLEN = {"sitzungen", "eingeloeste_codes", "shop_einstellungen", "shop_sortiment",
                   "bestellungen", "bestellstand", "mitglieder_spiegel", "vertragserklaerungen",
                   "impressum", "entbannungsantraege", "entbannungsstand", "ki_fragen",
                   "ki_antworten", "ki_einstellungen", "webkonten", "konto_kennwoerter",
                   "konto_sitzungen", "konto_geraete", "konto_vorgaenge", "mail_auftraege",
                   "mail_stand", "bestell_angaben", "zahlwuensche", "zahlungen", "zahlweg"}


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


def _beispiel(text: str, name: str = "probe.py") -> list[tuple[str, ast.Module]]:
    """Ein Beispieltext für die Gegenproben, in der Gestalt, die die Tafeln lesen."""
    return [(name, ast.parse(text))]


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

ZEITWORTE = frozenset({"now", "utcnow", "today", "time", "monotonic", "perf_counter"})
ZEITNAMEN = frozenset({"datetime", "date", "time"})


def _zeitzugriffe(name: str, baum: ast.AST) -> list[str]:
    """Jede Stelle, an der eine Datei die Zeit an der Uhr vorbei lesen könnte.

    - ``now``, ``today``, ``monotonic`` ... auf ``datetime``, ``date`` oder ``time`` - mit
      oder OHNE Aufruf: Auch die Funktion als Vorgabewert liest später die Systemzeit.
    - Die Einfuhr des Moduls ``time`` (ganz oder einzelne Namen daraus) und des Moduls
      ``datetime`` als Ganzes: Der Zugriff hieße dann ``datetime.datetime.now`` oder
      ``monotonic()``, und die Zeile darüber sähe ihn nicht.
    - Ein anderer Name für ``datetime`` oder ``date`` (``as``) - aus demselben Grund.

    Nicht getroffen wird, was keine Uhrzeit liest: ``asyncio.sleep`` im Takt, ein
    ``datetime(...)`` mit festen Zahlen, ``timedelta`` und ``timezone``.
    """
    treffer = []
    for knoten in ast.walk(baum):
        stelle = name + ":" + str(getattr(knoten, "lineno", 0)) + " "
        if (isinstance(knoten, ast.Attribute) and knoten.attr in ZEITWORTE
                and isinstance(knoten.value, ast.Name) and knoten.value.id in ZEITNAMEN):
            treffer.append(stelle + knoten.value.id + "." + knoten.attr)
        elif isinstance(knoten, ast.Import):
            for einfuhr in knoten.names:
                if einfuhr.name.split(".")[0] in ("time", "datetime"):
                    treffer.append(stelle + "import " + einfuhr.name)
        elif isinstance(knoten, ast.ImportFrom) and knoten.module in ("time", "datetime"):
            for einfuhr in knoten.names:
                if knoten.module == "time":
                    treffer.append(stelle + "from time import " + einfuhr.name)
                elif einfuhr.asname is not None and einfuhr.name in ("datetime", "date"):
                    treffer.append(stelle + "from datetime import " + einfuhr.name + " as "
                                   + einfuhr.asname)
    return sorted(treffer)


def test_zeit_kommt_nur_aus_der_uhr():
    treffer, gesehen = [], 0
    for pfad, baum in _baeume():
        gesehen += 1
        if pfad == PAKET / "uhr.py":
            continue
        treffer += _zeitzugriffe(pfad.relative_to(PAKET).as_posix(), baum)
    assert treffer == []
    assert gesehen >= 18
    # Gegenrichtung: In uhr.py steht der eine Zugriff, und die Tafel findet genau ihn.
    uhr = (PAKET / "uhr.py").read_text(encoding="utf-8")
    assert "datetime.now(timezone.utc)" in uhr
    assert [t.split(" ", 1)[1] for t in _zeitzugriffe("uhr.py", ast.parse(uhr))] == [
        "datetime.now"]


@pytest.mark.parametrize("text, erwartet", [
    ("import time\nx = time.monotonic()\n", ["probe.py:1 import time", "probe.py:2 time.monotonic"]),
    ("import time as zeit\nx = zeit.time()\n", ["probe.py:1 import time"]),
    ("from time import monotonic\nx = monotonic()\n", ["probe.py:1 from time import monotonic"]),
    ("import datetime\nx = datetime.datetime.now()\n", ["probe.py:1 import datetime"]),
    ("import datetime as dt\nx = dt.datetime.now()\n", ["probe.py:1 import datetime"]),
    ("from datetime import datetime as dt\nx = dt.now()\n",
     ["probe.py:1 from datetime import datetime as dt"]),
    ("from datetime import date as tag\nx = tag.today()\n",
     ["probe.py:1 from datetime import date as tag"]),
    # Ohne Aufruf: die Funktion als Vorgabewert.
    ("from datetime import datetime\ndef f(jetzt=datetime.now):\n    return jetzt()\n",
     ["probe.py:2 datetime.now"]),
    ("from datetime import date\nx = date.today()\n", ["probe.py:2 date.today"]),
    ("from datetime import datetime, timezone\nx = datetime.now(timezone.utc)\n",
     ["probe.py:2 datetime.now"]),
    # Gegenrichtung: Nichts davon liest die Uhr - auch nicht der Schlaf im Takt.
    ("import asyncio\nfrom datetime import date, datetime, timedelta, timezone\n"
     "from datetime import timezone as zone\n"
     "async def takt():\n    await asyncio.sleep(60)\n"
     "    return datetime(2026, 1, 1, tzinfo=zone.utc) + timedelta(seconds=1)\n", []),
], ids=["import-time", "import-time-als", "from-time", "import-datetime", "import-datetime-als",
        "datetime-als", "date-als", "vorgabewert-ohne-aufruf", "date-today", "datetime-now",
        "ohne-uhr"])
def test_zeittafel_trifft_jede_gestalt(text, erwartet):
    assert _zeitzugriffe("probe.py", ast.parse(text)) == erwartet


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
    # Die Lesesätze, die eigenen Sätze, Stand und Schritte des Schemas - ein eingeführter
    # Satz zählt in jedem Modul, das ihn führt. Die Untergrenze sagt nur: Die Tafel sah sie.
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
    assert set(gefunden) == ERWARTETE_EIGEN
    for name, satz in gefunden.items():
        tabellen = set(re.findall(r"\b(?:INTO|UPDATE|FROM|JOIN)\s+([a-z_]+)", satz))
        assert tabellen and tabellen <= EIGENE_TABELLEN, (name, tabellen)


# Welche Konstante welcher Weg bekommt.
REGELN = {"frage": "SQL_", "frage_eigen": "EIGEN_", "schreibe_eigen": "EIGEN_"}
# Die EINE Stelle, an der ein Satz mit ``.format`` entsteht: Der Platzhalter für ``IN (...)``
# wird dort aus der ZAHL der Kennungen gebaut (``:k0, :k1``), nie aus einem Wert.
FORMAT_ERLAUBT = ("namen.py", "namen_fuer")
FUNKTIONEN = (ast.FunctionDef, ast.AsyncFunctionDef, ast.Lambda)


@dataclass
class _Befund:
    treffer: list[str] = field(default_factory=list)
    gezaehlt: dict[str, int] = field(default_factory=lambda: {name: 0 for name in REGELN})
    weiterreicher: dict[str, tuple[int, str, str]] = field(default_factory=dict)
    weitergereicht: int = 0
    durchreicher: list[str] = field(default_factory=list)
    formatiert: list[str] = field(default_factory=list)


def _eltern(baum: ast.AST) -> dict[ast.AST, ast.AST]:
    eltern: dict[ast.AST, ast.AST] = {}
    for knoten in ast.walk(baum):
        for kind in ast.iter_child_nodes(knoten):
            eltern[kind] = knoten
    return eltern


def _umschliessend(knoten: ast.AST, eltern: dict[ast.AST, ast.AST]) -> ast.AST | None:
    """Die nächste Funktion um den Knoten (def, async def, lambda) - None auf Modulebene."""
    while knoten in eltern:
        knoten = eltern[knoten]
        if isinstance(knoten, FUNKTIONEN):
            return knoten
    return None


def _parameter(funktion: ast.AST | None) -> list[str]:
    if funktion is None:
        return []
    argumente = funktion.args
    return [a.arg for a in argumente.posonlyargs + argumente.args + argumente.kwonlyargs]


def _lokal(funktion: ast.AST | None) -> set[str]:
    """Was in der Funktion selbst gebunden wird - Parameter und jede Zuweisung."""
    if funktion is None:
        return set()
    return set(_parameter(funktion)) | {k.id for k in ast.walk(funktion)
                                        if isinstance(k, ast.Name) and isinstance(k.ctx, ast.Store)}


def _modulnamen(baum: ast.Module) -> set[str]:
    """Die Namen, die auf Modulebene gebunden sind: Zuweisung oder Einfuhr."""
    namen: set[str] = set()
    for knoten in baum.body:
        if isinstance(knoten, ast.Assign):
            namen |= {z.id for z in knoten.targets if isinstance(z, ast.Name)}
        elif isinstance(knoten, ast.AnnAssign) and isinstance(knoten.target, ast.Name):
            namen.add(knoten.target.id)
        elif isinstance(knoten, ast.ImportFrom):
            namen |= {e.asname or e.name for e in knoten.names}
    return namen


def _sql_argument(aufruf: ast.Call, stelle: int = 0, name: str = "sql") -> ast.expr | None:
    """Das Argument an dieser Stelle oder unter diesem Schlüsselwort - None, wenn keins zu
    sehen ist (``*teile``, ``**werte`` oder gar keins)."""
    vorne = aufruf.args[:stelle + 1]
    if len(aufruf.args) > stelle and not any(isinstance(a, ast.Starred) for a in vorne):
        return aufruf.args[stelle]
    for wort in aufruf.keywords:
        if wort.arg == name:
            return wort.value
    return None


def _ist_konstante(argument: ast.expr, vorsilbe: str, modulnamen: set[str], lokal: set[str],
                   format_erlaubt: bool) -> bool:
    """Ein Name mit der Vorsilbe, gebunden auf Modulebene und nicht in der Funktion selbst -
    oder, nur an ``FORMAT_ERLAUBT``, dessen ``.format(...)``."""
    if isinstance(argument, ast.Name):
        return (argument.id.startswith(vorsilbe) and argument.id in modulnamen
                and argument.id not in lokal)
    if (format_erlaubt and isinstance(argument, ast.Call)
            and isinstance(argument.func, ast.Attribute) and argument.func.attr == "format"):
        return _ist_konstante(argument.func.value, vorsilbe, modulnamen, lokal, False)
    return False


def _pruefe_aufrufe(dateien: list[tuple[str, ast.Module]]) -> _Befund:
    """Geht über JEDEN Aufruf ``.frage(``/``.frage_eigen(``/``.schreibe_eigen(`` - in
    ``def``, ``async def``, ``lambda`` und auf Modulebene. Das SQL-Argument steht an erster
    Stelle oder heißt ``sql``; fehlt es, ist das ein Treffer.

    Reicht eine benannte Funktion ihren Parameter weiter (``_eine(quelle, sql, ...)``), dann
    gilt die Regel für JEDEN Aufruf dieser Funktion. Heißt sie selbst wie der Weg (der
    Zwischenspeicher: ``frage``), ist sie eine Quelle vor der Quelle, und jeder ihrer
    Aufrufe ist hier schon als ``.frage(`` geprüft.
    """
    befund = _Befund()
    gelesen = [(name, baum, _eltern(baum), _modulnamen(baum)) for name, baum in dateien]
    for name, baum, eltern, modulnamen in gelesen:
        for knoten in ast.walk(baum):
            if not (isinstance(knoten, ast.Call) and isinstance(knoten.func, ast.Attribute)
                    and knoten.func.attr in REGELN):
                continue
            weg = knoten.func.attr
            befund.gezaehlt[weg] += 1
            vorsilbe = REGELN[weg]
            funktion = _umschliessend(knoten, eltern)
            funktionsname = getattr(funktion, "name", None)
            stelle = name + ":" + str(knoten.lineno)
            argument = _sql_argument(knoten)
            if argument is None:
                befund.treffer.append(stelle + " ohne SQL-Argument")
                continue
            erlaubt = (name, funktionsname) == FORMAT_ERLAUBT
            if _ist_konstante(argument, vorsilbe, modulnamen, _lokal(funktion), erlaubt):
                if isinstance(argument, ast.Call):
                    befund.formatiert.append(name + ":" + str(funktionsname))
                continue
            parameter = _parameter(funktion) if funktionsname else []
            if isinstance(argument, ast.Name) and argument.id in parameter:
                if funktionsname == weg:
                    befund.durchreicher.append(name + ":" + funktionsname)
                else:
                    befund.weiterreicher[funktionsname] = (parameter.index(argument.id),
                                                           argument.id, vorsilbe)
                continue
            befund.treffer.append(stelle + " " + ast.unparse(argument)[:60])

    # Die Aufrufe der Weiterreicher - als Name oder als Methode gerufen.
    for name, baum, eltern, modulnamen in gelesen:
        for knoten in ast.walk(baum):
            if not isinstance(knoten, ast.Call):
                continue
            ziel = (knoten.func.id if isinstance(knoten.func, ast.Name)
                    else knoten.func.attr if isinstance(knoten.func, ast.Attribute) else None)
            if ziel not in befund.weiterreicher:
                continue
            platz, parametername, vorsilbe = befund.weiterreicher[ziel]
            befund.weitergereicht += 1
            argument = _sql_argument(knoten, platz, parametername)
            lokal = _lokal(_umschliessend(knoten, eltern))
            if argument is None or not _ist_konstante(argument, vorsilbe, modulnamen, lokal,
                                                      False):
                befund.treffer.append(name + ":" + str(knoten.lineno) + " " + ziel + "("
                                      + (ast.unparse(argument)[:60] if argument else "?") + ")")
    return befund


def test_jeder_aufruf_nennt_eine_konstante():
    """``.frage(`` bekommt ``SQL_...``, ``.frage_eigen(``/``.schreibe_eigen(`` ``EIGEN_...``.

    Das ist der Riegel gegen einen Satz, der aus einer Eingabe zusammengebaut wird. Die
    Zahlen sind die des grünen Laufs: Steigt oder fällt eine, ist ein Aufruf dazugekommen
    oder aus dem Blick gefallen - erst nachsehen, welcher, dann die Zahl.
    """
    befund = _pruefe_aufrufe([(pfad.relative_to(PAKET).as_posix(), baum)
                              for pfad, baum in _baeume()])
    assert befund.treffer == []
    # frage_eigen 15: dazu kam shop.ist_geltende_fassung (Punkt 12, ?fassung= der Rechtstexte);
    # 16: shop.unter_fassung_bestellt (g3-F1, "gilt nicht mehr" nur nach einer Bestellung).
    # frage_eigen 18, schreibe_eigen 13: Widerruf und Kündigung (vertrag.py), Impressum.
    # frage 30: dazu kamen die acht Sätze von Kalender, Chronik und Wirtschaftsbericht.
    # frage 37: wappen.lies_wappen_bild (das Bild; weitergereicht 14: _eine(SQL_WAPPEN) kam dazu).
    # frage 38: auftragsbrett.lies_auftraege; weitergereicht 17: SQL_HAUS, SQL_GEDENKEN und
    # SQL_STIFTERTAFEL im Profil (Teil 5/6 P2).
    # 40g Entbannungsantrag: frage 40 (geltender Bann, Bann gilt noch), frage_eigen 22
    # (offene, je Bann, Stand, Banne der Antraege), schreibe_eigen 16 (anlegen, loeschen
    # unbeantwortete zum Bann, loeschen beantwortete nach Frist und verworfene).
    # B41 Markt von außen: frage +1 (markt.lies_markt); 41c: frage +1
    # (staedte.SQL_STADT_BUENDNIS), weitergereicht 19 (_eine(SQL_EHE), _liste(SQL_FERTIGKEITEN) im Profil).
    # 42j: frage +1 (staedte.SQL_STAEDTE_BUENDNIS, getrennt von SQL_STAEDTE).
    # 42j-n: weitergereicht +1 (_eine(SQL_FERTIGKEIT_KURVE) im Profil).
    # M44: schreibe_eigen +1 (verknuepfung.EIGEN_CODE_UMSCHREIBEN, Umstieg auf HMAC).
    # 44m-n: schreibe_eigen +2 (shop.EIGEN_BELEGE_LEEREN, shop.EIGEN_ERKLAERUNGEN_LEEREN).
    # 45q: frage +1 (ranglisten.SQL_RANG_BEZWINGER) - Merge 45.
    # Y47-B: frage +1 (chronik.SQL_CHRONIK_SIEGE, die Siege mit eigener Grenze).
    # R56 Auskunft (auskunft.py): frage_eigen +4 (Schalter, Tageszaehler, eigene Frage, Meine
    # Fragen), schreibe_eigen +2 (Frage anlegen, alte Fragen loeschen).
    # Konto (konten.py, vorgaenge.py): frage_eigen +9, schreibe_eigen +35.
    # Gastkauf und Geschenke: frage_eigen -1 (letzte Mail), schreibe_eigen +3 (Angaben).
    assert befund.gezaehlt == {"frage": 45, "frage_eigen": 39, "schreibe_eigen": 63}
    assert set(befund.weiterreicher) == {"_eine", "_liste"}
    assert befund.weitergereicht == 20
    assert befund.durchreicher == ["zwischenspeicher.py:frage",
                                   "zwischenspeicher.py:frage_eigen"]
    assert befund.formatiert == [":".join(FORMAT_ERLAUBT)]


_KOPF = ('SQL_X = "SELECT a FROM t WHERE b = :b"\n'
         'EIGEN_Y = "DELETE FROM sitzungen WHERE token_hash = :h"\n')


@pytest.mark.parametrize("text, name, erwartet", [
    # Gegenrichtung zuerst: die erlaubten Gestalten.
    (_KOPF + "def lies(quelle, b):\n    return quelle.frage(SQL_X, {'b': b}, grenze=1)\n",
     "probe.py", []),
    (_KOPF + "async def lies(quelle, b):\n    return quelle.frage(sql=SQL_X, grenze=1)\n",
     "probe.py", []),
    (_KOPF + "def namen_fuer(quelle, p):\n    return quelle.frage(SQL_X.format(p=p), grenze=1)\n",
     "namen.py", []),
    # Jede Gestalt, die der Riegel treffen muss.
    (_KOPF + "async def lies(quelle, b):\n    return quelle.frage('SELECT a FROM t WHERE b = '"
     " + b, grenze=1)\n", "probe.py", ["probe.py:4"]),
    (_KOPF + "def lies(quelle, b):\n    return quelle.frage(sql='SELECT a FROM t WHERE b = ' + b,"
     " grenze=1)\n", "probe.py", ["probe.py:4"]),
    (_KOPF + "lies = lambda quelle, b: quelle.frage('SELECT a FROM t WHERE b = ' + b, grenze=1)\n",
     "probe.py", ["probe.py:3"]),
    (_KOPF + "zeilen = quelle.frage('SELECT a FROM t', grenze=1)\n", "probe.py", ["probe.py:3"]),
    (_KOPF + "def lies(quelle, b):\n    return quelle.frage(SQL_X.format(b=b), grenze=1)\n",
     "probe.py", ["probe.py:4"]),
    (_KOPF + "def lies(quelle, b):\n    return quelle.frage(f'SELECT a FROM t WHERE b = {b}',"
     " grenze=1)\n", "probe.py", ["probe.py:4"]),
    (_KOPF + "def lies(quelle, **teile):\n    return quelle.frage(**teile)\n", "probe.py",
     ["probe.py:4"]),
    (_KOPF + "def lies(quelle, b):\n    SQL_X = 'SELECT a FROM t WHERE b = ' + b\n"
     "    return quelle.frage(SQL_X, grenze=1)\n", "probe.py", ["probe.py:5"]),
    (_KOPF + "def raeume(quelle):\n    return quelle.schreibe_eigen(SQL_X, {})\n", "probe.py",
     ["probe.py:4"]),
    (_KOPF + "def _eine(quelle, sql, werte):\n    return quelle.frage(sql, werte, grenze=1)\n"
     "def lies(quelle, b):\n    return _eine(quelle, f'SELECT a FROM t WHERE b = {b}', {})\n",
     "probe.py", ["probe.py:6"]),
    (_KOPF + "def _eine(quelle, sql, werte):\n    return quelle.frage(sql, werte, grenze=1)\n"
     "def lies(quelle, b):\n    return _eine(quelle, werte={}, sql='SELECT a FROM t' + b)\n",
     "probe.py", ["probe.py:6"]),
], ids=["konstante", "async-mit-sql-schluesselwort", "format-an-der-erlaubten-stelle",
        "async", "sql-schluesselwort", "lambda", "modulebene", "fremdes-format", "f-string",
        "ohne-sql-argument", "lokaler-name", "falsche-vorsilbe", "weiterreicher-f-string",
        "weiterreicher-schluesselwort"])
def test_konstantentafel_trifft_jede_gestalt(text, name, erwartet):
    befund = _pruefe_aufrufe(_beispiel(text, name))
    assert [t.split(" ")[0] for t in befund.treffer] == erwartet, befund.treffer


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


# Ein Skript nur als eigene Datei unter /statisch/js/, ohne Inhalt im HTML - die CSP sperrte
# Inline-Skript und Inline-Handler ohnehin. Welche Vorlage eines lädt, steht hier.
SKRIPT = re.compile(r'<script src="/statisch/js/([a-z_]+\.js)" defer></script>')
VORLAGEN_MIT_SKRIPT = {"altfurt.html", "base.html", "anmelden.html", "anmelden_code.html",
                       "registrieren.html", "konto.html", "passwort_vergessen.html",
                       "gast.html", "shop_uebersicht.html",
                       "verknuepfen.html"}


def test_nichts_wird_von_fremden_servern_geladen():
    lade = re.compile(r"<(link|img|script|iframe|source|video|audio|embed|object)\b[^>]*?"
                      r"\b(?:src|href)=\"([^\"]*)\"", re.I)
    gesehen = 0
    mit_skript = set()
    for pfad in _dateien(".html"):
        text = pfad.read_text(encoding="utf-8")
        skripte = SKRIPT.findall(text)
        assert text.lower().count("<script") == len(skripte), pfad.name
        for name in skripte:
            mit_skript.add(pfad.name)
            assert (PAKET / "statisch" / "js" / name).is_file(), (pfad.name, name)
        assert not re.search(r"\son[a-z]+\s*=", text, re.I), pfad.name  # kein Inline-Handler
        assert " style=" not in text, pfad.name           # die CSP sperrt Inline-Stile
        for _, ziel in lade.findall(text):
            gesehen += 1
            assert ziel.startswith("/") and not ziel.startswith("//"), (pfad.name, ziel)
    assert gesehen >= 4
    assert mit_skript == VORLAGEN_MIT_SKRIPT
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


# Was keine Textdatei ist und darum nicht gelesen wird. Alles andere im Paket wird gelesen -
# eine Liste der GELESENEN Endungen übersähe jede neue Art von Datei.
BINAER = (".woff2", ".ico", ".png", ".webp")


def test_nichts_vertrauliches_im_paket():
    """Das Repo ist öffentlich: keine Mailadressen, keine NAS- oder UNC-Pfade, keine
    Rechnernamen aus dem Hausnetz - in KEINER Datei des Pakets, auch nicht in den
    Betriebsskripten und der Leseliste."""
    mail = re.compile(r"[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(?:\.[A-Za-z0-9-]+)*\.[A-Za-z]{2,}")
    verboten = ["friedrich" + "nas", "friedrichs" + "-serv", chr(92) * 2 + "friedrich"]
    gelesen = []
    for pfad in _dateien():
        if pfad.suffix in BINAER or pfad.name == "LICENSE.txt":
            continue
        text = pfad.read_text(encoding="utf-8")
        gelesen.append(pfad)
        assert not mail.search(text), (pfad.name, mail.search(text).group(0))
        for wort in verboten:
            assert wort not in text.lower(), (pfad.name, wort)
    assert len(gelesen) >= 30
    # Gelesen wurden auch die Arten, die eine Liste der Endungen übersehen hatte.
    namen = {p.relative_to(PAKET).as_posix() for p in gelesen}
    assert {"skripte/datenbank_einrichten.ps1", "skripte/rechte_bausteine.ps1",
            "lesrechte.json"} <= namen
