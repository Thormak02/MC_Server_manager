"""Bausteine der Proben: feste Uhr, Attrappe der Datenquelle, App mit eigenen Zahlen.

Die Proben setzen jede Zahl, auf die sie sich verlassen, SELBST (Notiz
probe-haengt-nicht-an-der-vorgabe) - eine geänderte Vorgabe in ``einstellungen.py``
bricht hier nichts.
"""
from __future__ import annotations

import hashlib
import importlib
import pkgutil
from dataclasses import dataclass
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Any, Callable

from fastapi import FastAPI
from fastapi.testclient import TestClient

import spielerseite
from spielerseite import sitzung as S
from spielerseite import verknuepfung as V
from spielerseite.datenbank import Doppelt
from spielerseite.einstellungen import Einstellungen
from spielerseite.laufzeit import Laufzeit
from spielerseite.main import create_app
from spielerseite.uhr import als_utc

PAKET = Path(spielerseite.__file__).resolve().parent

ADRESSE = "https://seite.probe"
FREMD = "https://boese.probe"

# Ein fester Zeitpunkt (UTC). Keine Probe hängt an der echten Uhr.
START = datetime(2026, 3, 10, 14, 30, 0, tzinfo=timezone.utc)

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


class Attrappe:
    """Steht für die Datenquelle. Schreibt JEDEN Aufruf mit, und zwar VOR der Antwort -
    sonst fehlte gerade der Aufruf im Protokoll, der geworfen hat (Notiz
    mitschrift-sieht-keinen-wurf).

    ``spiel`` ordnet einem SQL-Satz seine Antwort zu: Zeilen, eine Funktion der Werte
    oder eine Ausnahme. Das eigene Schema ist ein kleines Abbild der zwei Tabellen; ein
    Satz, den die Attrappe nicht kennt, ist ein Fehler der Probe und wirft laut.
    """

    def __init__(self) -> None:
        self.aufrufe: list[tuple[str, str, dict[str, Any], int | None]] = []
        self.spiel: dict[str, Any] = {}
        self.sitzungen: dict[str, dict[str, Any]] = {}
        self.eingeloest: dict[str, dict[str, Any]] = {}
        self.eigen_fehler: BaseException | None = None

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
        if sql == S.EIGEN_SITZUNG_HOLEN:
            zeile = self.sitzungen.get(werte["h"])
            if zeile is None:
                return []
            return [{k: als_utc(v) for k, v in zeile.items()}][:grenze]
        raise AssertionError("Unbekannter Lesesatz im eigenen Schema: " + sql)

    def schreibe_eigen(self, sql: str, werte: dict[str, Any] | None = None) -> int:
        werte = dict(werte or {})
        self.aufrufe.append(("schreibe_eigen", sql, werte, None))
        if self.eigen_fehler is not None:
            raise self.eigen_fehler
        for name, wert in werte.items():
            if isinstance(wert, datetime):
                assert wert.tzinfo is None, "die Datenbank führt naives UTC: " + name
        if sql == S.EIGEN_SITZUNG_ANLEGEN:
            if werte["h"] in self.sitzungen:
                raise Doppelt("doppelt")
            self.sitzungen[werte["h"]] = {"spieler": werte["spieler"],
                                          "angelegt_am": werte["jetzt"],
                                          "zuletzt_am": werte["jetzt"]}
            return 1
        if sql == S.EIGEN_SITZUNG_BERUEHREN:
            if werte["h"] not in self.sitzungen:
                return 0
            self.sitzungen[werte["h"]]["zuletzt_am"] = werte["jetzt"]
            return 1
        if sql == S.EIGEN_SITZUNG_LOESCHEN:
            return 1 if self.sitzungen.pop(werte["h"], None) is not None else 0
        if sql == S.EIGEN_SITZUNGEN_AUFRAEUMEN:
            weg = [h for h, z in self.sitzungen.items()
                   if z["zuletzt_am"] < werte["leerlauf_grenze"]
                   or z["angelegt_am"] < werte["hoechst_grenze"]]
            for h in weg:
                del self.sitzungen[h]
            return len(weg)
        if sql == V.EIGEN_CODE_EINTRAGEN:
            if werte["h"] in self.eingeloest:
                raise Doppelt("doppelt")
            self.eingeloest[werte["h"]] = {"spieler": werte["spieler"],
                                           "eingeloest_am": werte["jetzt"]}
            return 1
        if sql == V.EIGEN_CODES_AUFRAEUMEN:
            weg = [h for h, z in self.eingeloest.items() if z["eingeloest_am"] < werte["grenze"]]
            for h in weg:
                del self.eingeloest[h]
            return len(weg)
        raise AssertionError("Unbekannter Schreibsatz im eigenen Schema: " + sql)

    # --- Auswertung ---------------------------------------------------------------

    def gefragt(self, sql: str | None = None) -> list[tuple[str, str, dict[str, Any], int | None]]:
        return [a for a in self.aufrufe if a[0] == "frage" and (sql is None or a[1] == sql)]

    def geschrieben(self, sql: str | None = None) -> list[tuple[str, str, dict[str, Any], int | None]]:
        return [a for a in self.aufrufe
                if a[0] == "schreibe_eigen" and (sql is None or a[1] == sql)]


def gilt_bis(spieler: str, bis: datetime, h: str = CODE_HASH) -> Callable[[dict[str, Any]], list]:
    """Antwort auf SQL_CODE_PRUEFEN: eine Zeile, solange ``gilt_bis > :jetzt``."""
    def antwort(werte: dict[str, Any]) -> list[dict[str, Any]]:
        if werte.get("h") == h and naiv(bis) > werte["jetzt"]:
            return [{"spieler": spieler}]
        return []
    return antwort


def einstellungen(**anders: Any) -> Einstellungen:
    werte: dict[str, Any] = dict(
        adresse=ADRESSE,
        zeitzone="Europe/Berlin",
        zugang_datei=Path("gibt") / "es" / "nicht.properties",
        cookie_sicher=True,
        sitzung_leerlauf_tage=14,
        sitzung_hoechstdauer_tage=60,
        codes_aufbewahren_tage=7,
        bremse_fenster_sekunden=600,
        bremse_je_adresse=3,
        bremse_gesamt=10,
        bremse_adressen_hoechstens=50,
        unterste_stufe="Neuling",
        rangnamen={"buerger": "Bürger"},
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


def baue(*, uhr: Uhr | None = None, **anders: Any) -> Aufbau:
    uhr = uhr or Uhr()
    quelle = Attrappe()
    e = einstellungen(**anders)
    app = create_app(e, quelle=quelle, uhr=uhr)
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


def verknuepfe(aufbau: Aufbau, spieler: str, client: TestClient | None = None,
               code: str = CODE) -> str:
    """Der echte Weg: Code im Spielschema hinterlegen, einlösen. Gibt das Token."""
    client = client or aufbau.client
    h = hashlib.sha256(code.replace("-", "").upper().encode("ascii")).hexdigest()
    aufbau.quelle.spiel[V.SQL_CODE_PRUEFEN] = gilt_bis(spieler, aufbau.uhr() + timedelta(minutes=5), h)
    antwort = sende(client, "/verknuepfen", {"code": code})
    assert antwort.status_code == 303, antwort.text
    token = client.cookies.get(S.COOKIE)
    assert token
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
