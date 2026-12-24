"""Bausteine der Proben: feste Uhr, Attrappe der Datenquelle, App mit eigenen Zahlen.

Die Proben setzen jede Zahl, auf die sie sich verlassen, SELBST (Notiz
probe-haengt-nicht-an-der-vorgabe) - eine geänderte Vorgabe in ``einstellungen.py``
bricht hier nichts.
"""
from __future__ import annotations

import hashlib
import importlib
import pkgutil
import re
import secrets
from dataclasses import dataclass
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Any, Callable

from fastapi import FastAPI
from fastapi.testclient import TestClient

import spielerseite
from spielerseite import sitzung as S
from spielerseite import verknuepfung as V
from spielerseite.einstellungen import Einstellungen
from spielerseite.laufzeit import Laufzeit
from spielerseite.main import create_app
from spielerseite.tests.probenbank import EigenesSchema, MitEigenemSchema, Probenbank
from spielerseite.uhr import als_utc

PAKET = Path(spielerseite.__file__).resolve().parent

ADRESSE = "https://seite.probe"
FREMD = "https://boese.probe"

# Ein fester Zeitpunkt (UTC). Keine Probe hängt an der echten Uhr.
START = datetime(2026, 3, 10, 14, 30, 0, tzinfo=timezone.utc)

# Der Schlüssel der Nummernzeichen in den Proben (sonst zieht ihn jeder Lauf selbst).
PROBE_SCHLUESSEL = bytes(range(32))

SPIELER_A = "11111111-aaaa-4aaa-8aaa-111111111111"
SPIELER_B = "22222222-bbbb-4bbb-8bbb-222222222222"

CODE = "ABCD-2345"
CODE_HASH = hashlib.sha256(b"ABCD2345").hexdigest()


def naiv(zeitpunkt: datetime) -> datetime:
    """So, wie die Datenbank ihn führt: UTC ohne Zone."""
    return zeitpunkt.astimezone(timezone.utc).replace(tzinfo=None)


class Uhr:
    def __init__(self, jetzt: datetime = START) -> None:
        self.jetzt = jetzt

    def __call__(self) -> datetime:
        return self.jetzt

    def vor(self, **dauer: float) -> None:
        self.jetzt = self.jetzt + timedelta(**dauer)


class Attrappe(MitEigenemSchema):
    """Steht für die Datenquelle. Schreibt JEDEN Aufruf mit, und zwar VOR der Antwort -
    sonst fehlte gerade der Aufruf im Protokoll, der geworfen hat (Notiz
    mitschrift-sieht-keinen-wurf).

    ``spiel`` ordnet einem Lesesatz des Spielschemas seine Antwort zu: Zeilen, eine
    Funktion der Werte oder eine Ausnahme. Das EIGENE Schema ist dagegen echt: SQLite mit
    den Tabellen aus ``schema.SCHRITTE`` (``probenbank.EigenesSchema``). Was ein
    ``EIGEN_``-Satz löscht oder ändert, entscheidet also sein SQL-Text - kein Nachbau hier.
    ``sitzungen`` und ``eingeloest`` sind der Blick der Proben auf diese Tabellen.
    """

    def __init__(self) -> None:
        self.aufrufe: list[tuple[str, str, dict[str, Any], int | None]] = []
        self.spiel: dict[str, Any] = {}
        self.eigen = EigenesSchema()
        self.eigen_fehler: BaseException | None = None
        # Ein Fehler nur für EINEN Satz - für die Fehlerstellen nach dem Einlösen.
        self.eigen_fehler_bei: dict[str, BaseException] = {}

    # --- Spielschema ------------------------------------------------------------

    def frage(self, sql: str, werte: dict[str, Any] | None = None, *,
              grenze: int) -> list[dict[str, Any]]:
        werte = dict(werte or {})
        self.aufrufe.append(("frage", sql, werte, grenze))
        antwort = self.spiel.get(sql, [])
        if callable(antwort) and not isinstance(antwort, BaseException):
            antwort = antwort(werte)
        if isinstance(antwort, BaseException):
            raise antwort
        # Wie fetchmany(grenze): mehr als die Grenze kommt nie zurück.
        return [{k: als_utc(v) for k, v in zeile.items()} for zeile in antwort][:grenze]

    # --- eigenes Schema -----------------------------------------------------------

    def frage_eigen(self, sql: str, werte: dict[str, Any] | None = None, *,
                    grenze: int) -> list[dict[str, Any]]:
        werte = dict(werte or {})
        self.aufrufe.append(("frage_eigen", sql, werte, grenze))
        if self.eigen_fehler is not None:
            raise self.eigen_fehler
        if sql in self.eigen_fehler_bei:
            raise self.eigen_fehler_bei[sql]
        return self.eigen.frage(sql, werte, grenze=grenze)

    def schreibe_eigen(self, sql: str, werte: dict[str, Any] | None = None) -> int:
        werte = dict(werte or {})
        self.aufrufe.append(("schreibe_eigen", sql, werte, None))
        if self.eigen_fehler is not None:
            raise self.eigen_fehler
        if sql in self.eigen_fehler_bei:
            raise self.eigen_fehler_bei[sql]
        return self.eigen.schreibe(sql, werte)

    # --- Auswertung ---------------------------------------------------------------

    def gefragt(self, sql: str | None = None) -> list[tuple[str, str, dict[str, Any], int | None]]:
        return [a for a in self.aufrufe if a[0] == "frage" and (sql is None or a[1] == sql)]

    def geschrieben(self, sql: str | None = None) -> list[tuple[str, str, dict[str, Any], int | None]]:
        return [a for a in self.aufrufe
                if a[0] == "schreibe_eigen" and (sql is None or a[1] == sql)]


def gilt_bis(spieler: str, bis: datetime, h: str = CODE_HASH) -> Callable[[dict[str, Any]], list]:
    """Antwort der ATTRAPPE auf SQL_CODE_PRUEFEN: eine Zeile, solange ``bis`` nach ``:jetzt``
    liegt - für die Proben, die nicht vom Ablauf handeln. Was der Satz selbst mit
    ``gilt_bis`` tut, prüfen die Ablaufproben in ``test_verknuepfung`` gegen die
    Probenbank (``lege_code``), nicht diese Nachbildung."""
    def antwort(werte: dict[str, Any]) -> list[dict[str, Any]]:
        if werte.get("h") == h and naiv(bis) > werte["jetzt"]:
            return [{"spieler": spieler}]
        return []
    return antwort


def lege_code(bank: Probenbank, spieler: str, bis: datetime, h: str = CODE_HASH) -> None:
    """Ein Verknüpfcode im Spielschema der Probenbank - so, wie das Plugin ihn ablegt."""
    bank.lege("verknuepfcodes", {"code_hash": h, "spieler": spieler, "gilt_bis": naiv(bis)})


def einstellungen(**anders: Any) -> Einstellungen:
    werte: dict[str, Any] = dict(
        adresse=ADRESSE,
        zeitzone="Europe/Berlin",
        zugang_datei=Path("gibt") / "es" / "nicht.properties",
        cookie_sicher=True,
        sitzung_leerlauf_tage=14,
        sitzung_hoechstdauer_tage=60,
        codes_aufbewahren_tage=7,
        geraet_tage=90,
        code_minuten=15,
        code_versuche=5,
        bremse_je_konto=4,
        codes_je_mail_stunde=5,
        codes_je_mail_tag=10,
        codes_je_anschluss_und_mail=50,
        codes_gesamt_stunde=60,
        bremse_fenster_sekunden=600,
        bremse_je_adresse=3,
        bremse_gesamt=10,
        bremse_adressen_hoechstens=50,
        unterste_stufe="Neuling",
        rangnamen={"buerger": "Bürger"},
        spieladresse="",
        zwischenspeicher_sekunden=60,
        zwischenspeicher_hoechstens=100,
        ranglisten_plaetze=50,
        listen_hoechstens=500,
        termine_vergangene=30,
        angelsieger_zeilen=7,
        chronik_eintraege=200,
        chronik_siege=30,
        wirtschaft_berichte=12,
        wolkenwelt="wolkenwerder",
        # Ein Ordner, den es nicht gibt: Wer Rechtstexte braucht, legt sie in tmp_path an
        # (shophilfen.rechtsordner) - nie die echten unter spielerseite/recht/.
        recht_ordner=Path("gibt") / "es" / "keine" / "rechtstexte",
        stornierte_loeschen_tage=40,
        abzeichen_namen={"foerderer": "Förderer", "stifter": "Stifter"},
        abzeichen_ausgeblendet=frozenset(),
        namen_ausgeblendet=frozenset(),
    )
    werte.update(anders)
    return Einstellungen(_env_file=None, **werte)


@dataclass
class Aufbau:
    app: FastAPI
    client: TestClient
    quelle: Attrappe
    uhr: Uhr
    einstellungen: Einstellungen

    @property
    def laufzeit(self) -> Laufzeit:
        return self.app.state.laufzeit

    def neuer_client(self, adresse: str = "testclient", *, sicher: bool = True,
                     fehler_durchreichen: bool = True) -> TestClient:
        return TestClient(self.app, base_url="https://testserver" if sicher else "http://testserver",
                          follow_redirects=False, client=(adresse, 50000),
                          raise_server_exceptions=fehler_durchreichen)


def baue(*, uhr: Uhr | None = None, quelle: Any = None, schluessel: bytes = PROBE_SCHLUESSEL,
         **anders: Any) -> Aufbau:
    """Die App mit fester Uhr und festem Schlüssel. ``quelle`` ist die Attrappe - oder eine
    ``Probenbank``."""
    uhr = uhr or Uhr()
    quelle = quelle if quelle is not None else Attrappe()
    e = einstellungen(**anders)
    app = create_app(e, quelle=quelle, uhr=uhr, schluessel=schluessel)
    client = TestClient(app, base_url="https://testserver", follow_redirects=False)
    return Aufbau(app=app, client=client, quelle=quelle, uhr=uhr, einstellungen=e)


def sende(client: TestClient, pfad: str, daten: dict[str, str] | None = None, *,
          origin: str | None = ADRESSE, referer: str | None = None):
    kopf: dict[str, str] = {}
    if origin is not None:
        kopf["origin"] = origin
    if referer is not None:
        kopf["referer"] = referer
    return client.post(pfad, data=daten or {}, headers=kopf)


def lege_konto(aufbau: Aufbau, mail: str, *, spieler: str | None = None,
               kennwort: str = "") -> str:
    """Ein bestätigtes Konto, an der Seite vorbei. ``kennwort`` ist der fertige Hash."""
    konto = hashlib.sha256(mail.encode("ascii")).hexdigest()[:32]
    if konto not in aufbau.quelle.eigen.blick("webkonten"):
        aufbau.quelle.eigen.lege("webkonten", {
            "konto": konto, "mail": mail, "spieler": spieler,
            "angelegt_am": naiv(aufbau.uhr()), "verknuepft_am": None})
        if kennwort:
            aufbau.quelle.eigen.lege("konto_kennwoerter", {
                "konto": konto, "kennwort": kennwort, "geaendert_am": naiv(aufbau.uhr())})
    return konto


def kontomail(spieler: str) -> str:
    """Die Adresse des Kontos, das ``verknuepfe`` für diesen Spieler anlegt."""
    return "s" + spieler[:8] + chr(64) + "probe.example"


def konto_von(spieler: str) -> str:
    """Die Kennung dieses Kontos (siehe ``lege_konto``)."""
    return hashlib.sha256(kontomail(spieler).encode("ascii")).hexdigest()[:32]


def melde_an(aufbau: Aufbau, name: str = "spieler", client: TestClient | None = None) -> str:
    """Ein angemeldetes Konto OHNE Minecraft-Konto: Konto und Gerät liegen da, die Sitzung legt
    die Seite selbst an. Gibt das Token. Den Weg über Passwort und Code prüft
    ``test_anmeldung.py``."""
    client = client or aufbau.client
    konto = lege_konto(aufbau, name + chr(64) + "probe.example")
    geraet = secrets.token_hex(16)
    aufbau.quelle.eigen.lege("konto_geraete", {
        "geraet": geraet, "token_hash": secrets.token_hex(32), "konto": konto,
        "bezeichnung": "Firefox auf Windows", "angelegt_am": naiv(aufbau.uhr()),
        "zuletzt_am": naiv(aufbau.uhr())})
    token = aufbau.laufzeit.sitzungen.lege_an(konto, geraet)
    client.cookies.set(S.COOKIE, token, domain="testserver.local", path="/")
    return token


def verknuepfe(aufbau: Aufbau, spieler: str, client: TestClient | None = None,
               code: str = CODE) -> str:
    """Anmelden (``melde_an``, ein Konto je Spieler) und der echte Weg zur Verknüpfung: Code im
    Spielschema hinterlegen, einlösen. Gibt das Token.

    Mit einer Probenbank als Quelle steht der Code als Zeile in ``verknuepfcodes``, und
    ``SQL_CODE_PRUEFEN`` läuft wirklich; mit der Attrappe antwortet ``gilt_bis``."""
    client = client or aufbau.client
    token = melde_an(aufbau, "s" + spieler[:8], client)
    h = hashlib.sha256(code.replace("-", "").upper().encode("ascii")).hexdigest()
    bis = aufbau.uhr() + timedelta(minutes=5)
    if isinstance(aufbau.quelle, Probenbank):
        lege_code(aufbau.quelle, spieler, bis, h)
    else:
        aufbau.quelle.spiel[V.SQL_CODE_PRUEFEN] = gilt_bis(spieler, bis, h)
    antwort = sende(client, "/verknuepfen", {"code": code})
    assert antwort.status_code == 303, antwort.text
    return token


def hinweise(html: str) -> list[str]:
    """Die Texte aller Hinweiskästen einer Seite (Absagen, Fehlersätze)."""
    import re
    return [t.strip() for t in re.findall(r'class="hinweis[^"]*"[^>]*>([^<]*)<', html)]


def module_des_pakets() -> list[Any]:
    """Alle Module unter spielerseite/ ausser den Proben - geladen."""
    module = [spielerseite]
    for info in pkgutil.walk_packages([str(PAKET)], prefix="spielerseite."):
        if info.name.startswith("spielerseite.tests"):
            continue
        module.append(importlib.import_module(info.name))
    return module


def sql_konstanten(vorsilbe: str = "SQL_") -> dict[str, str]:
    """``{Modul.NAME: Satz}`` aller Modulkonstanten mit dieser Vorsilbe, je Satz einmal -
    dort gezählt, wo der Satz entsteht (ein importierter Name zählt nicht doppelt)."""
    gefunden: dict[str, str] = {}
    gesehen: set[str] = set()
    for modul in module_des_pakets():
        for name, wert in sorted(vars(modul).items()):
            if name.startswith(vorsilbe) and isinstance(wert, str) and wert not in gesehen:
                gesehen.add(wert)
                gefunden[modul.__name__.rsplit(".", 1)[-1] + "." + name] = wert
    return gefunden


# --- Die Argumente von uvicorn im Starter ----------------------------------------------------

# Gemessen unter Windows PowerShell 5.1: $UvicornArgumente und $UVICORNARGUMENTE treffen
# dieselbe Variable, ein punktloses i statt des i nicht - darum Gross und Klein nur für
# ASCII. In ${...} steht ein Backtick vor einem Zeichen für das Zeichen selbst, außer bei
# den Escape-Folgen: vor 0, a, b, f, n, r, t und v wird er mit dem Zeichen dahinter zu
# einem Steuerzeichen (`t zum Tabulator); auch ${uvicorn`Argumente} traf sie. Eine Zeile ohne
# ihre Backticks zu zählen, ist darum eine Obermenge, die höchstens zu viel meldet.
_ARGUMENTE_NAME = re.compile("uvicornargumente", re.IGNORECASE | re.ASCII)
_BACKTICK = chr(96)
# Die drei Nennungen, die der Starter haben darf, je als ganze Zeile und jede genau einmal:
# die Zuweisung des Blocks, die Weitergabe an Start-Process (dahinter nur weitere
# Parameter) und die Kommandozeile, mit der die Selbstprüfung rechnet und die start.log
# nennt.
STARTER_ERLAUBT = {
    "Zuweisung": r"\$uvicornArgumente = @\(",
    "Start-Process": r"\s*\$prozess = Start-Process -FilePath \$venvPython "
                     r"-ArgumentList \$uvicornArgumente( -[A-Za-z].*)?",
    "Kommandozeile": r"\$kommandozeile = '\"' \+ \$venvPython \+ '\" ' "
                     r"\+ \(\$uvicornArgumente -join \" \"\)",
}
# Ein Eintrag im Block: eine Zeichenkette in doppelter Anführung ohne $ und Backtick - so
# setzt PowerShell sie ein, wie sie dasteht -, ohne Leerraum und nicht leer, oder genau
# "$Port". Gemessen unter Windows PowerShell 5.1: Start-Process fügt die Liste mit
# Leerzeichen und ohne Anführung zu einer Kommandozeile; ein Eintrag mit Leerzeichen oder
# Tabulator kam als mehrere Argumente an, einen leeren wies Start-Process ab. Anderer
# Leerraum (gemessen: \v und das geschützte Leerzeichen) kam ungeteilt an und ist trotzdem
# ein Befund.
_EINTRAG = re.compile(r'"[^"$`\s]+"|"\$Port"')


def starter_argumente(text: str) -> tuple[list[str], list[str]]:
    """Die Argumente von uvicorn aus dem Starter (``scripts/spielerseite_starten.ps1``) und
    die Befunde zu ihrem Gebrauch: ``(argumente, befunde)``; ``"$Port"`` bleibt, wie es
    dasteht.

    Eine geschlossene Welt: Jede Nennung des Namens zählt, in Code, Zeichenkette und
    Kommentar, auch so geschrieben: Gross/Klein bei ASCII-Buchstaben, ``${...}`` samt
    Backtick, ``$script:``, ``-Name ...``.
    Erlaubt sind nur die drei Zeilen in ``STARTER_ERLAUBT``; jede andere Nennung ist ein
    Befund (etwa ``+=``, eine Zuweisung an ein Element, ``.Add``, die Weitergabe an eine
    andere Variable, eine zusammengesetzte ``-ArgumentList``), ebenso eine erlaubte Zeile,
    die fehlt oder doppelt steht, und ein Eintrag im Block, der nicht die Gestalt von
    ``_EINTRAG`` hat. Dazu zählt ein Eintrag mit Leerraum: Start-Process fügt die Liste unter
    Windows PowerShell 5.1 mit Leerzeichen und ohne Anführung zusammen, und aus
    ``"--proxy-headers --log-level info --access-log"`` wurden vier Argumente - der Leser
    sähe eines, uvicorn eine zweite Stufe und das Zugriffsprotokoll.

    Nicht sieht der Leser einen Namen, der erst beim Lauf entsteht (zusammengesetzt, mit
    Platzhalter wie ``Get-Variable uvicorn*``, über ``Invoke-Expression``), und was ein
    eingebundenes anderes Skript tut.
    """
    zeilen = re.split(r"\r\n|\r|\n", text)
    befunde: list[str] = []
    gefunden: dict[str, list[int]] = {name: [] for name in STARTER_ERLAUBT}
    for nummer, zeile in enumerate(zeilen, 1):
        nennungen = len(_ARGUMENTE_NAME.findall(zeile.replace(_BACKTICK, "")))
        if not nennungen:
            continue
        erlaubt = [name for name, muster in STARTER_ERLAUBT.items()
                   if re.fullmatch(muster, zeile)]
        if erlaubt:
            gefunden[erlaubt[0]].append(nummer)
            nennungen -= 1
        if nennungen:
            befunde.append(f"Zeile {nummer} nennt die Argumente: {zeile.strip()}")
    for name, nummern in gefunden.items():
        if len(nummern) != 1:
            befunde.append(f"{name}: {len(nummern)}-mal statt genau einmal")
    argumente: list[str] = []
    if len(gefunden["Zuweisung"]) == 1:
        anfang = gefunden["Zuweisung"][0]
        rest = zeilen[anfang:]
        if ")" not in rest:
            befunde.append("Der Block endet an keiner Zeile )")
            rest = []
        for nummer, zeile in enumerate(rest[:rest.index(")")] if rest else [], anfang + 1):
            for teil in (t.strip() for t in zeile.split(",")):
                if not teil:
                    continue
                if _EINTRAG.fullmatch(teil):
                    argumente.append(teil[1:-1])
                else:
                    befunde.append(f"Zeile {nummer} im Block: {teil}")
    return argumente, befunde
