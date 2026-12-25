"""Verlauf je Server (CPU, RAM, Spieler, TPS/MSPT), Lag-Warnung und Lag-Bericht.

EIN TAKT JE MINUTE (``melde_beim_planer_an``): Fuer jeden laufenden Server ein Messwert
mit CPU, RAM und Spielerzahl. Geweckt oder gestartet wird nichts - ein schlafender oder
gestoppter Server liefert keinen Wert, und im Graphen steht dort eine Luecke.

EIGENE DATEI-DATENBANK ``monitoring_verlauf.db`` neben der Manager-Datenbank und nicht in
ihr: Die Zeitreihe waechst und schrumpft jede Stunde, die Manager-Datenbank wird gesichert
und von vielen Stellen gelesen. Verloren geht bei einem Verlust dieser Datei nur Verlauf.
Kein Fremdschluessel auf ``servers``: Ein geloeschter Server darf nicht am Verlauf haengen
bleiben; seine Zeilen raeumt die Verdichtung weg.

SPARSAM: Minutenwerte bleiben ``MINUTEN_STUNDEN`` Stunden, danach werden sie zu
Stundenmitteln verdichtet, und die bleiben ``STUNDEN_TAGE`` Tage. Lag-Berichte bleiben
``BERICHT_TAGE`` Tage. Bei zehn Servern sind das rund 36.000 Zeilen.

TPS NUR, WO DER SERVER ES OHNE EINGRIFF SAGT: Paper und Purpur (``tps`` und ``mspt``),
Spigot (``tps``). Vanilla, Bukkit, Folia und die Modloader bekommen keinen TPS-Wert -
erfunden wird nichts. Gefragt wird seltener als gemessen (Vorgabe alle 5 Minuten, je
Server abschaltbar), und zwar NICHT ueber ``send_console_command``: Das schriebe jede
Abfrage ins Audit-Log und wartete eine Sekunde. Die Zeilen gehen still auf stdin; die
Antwort des Servers steht wie jede Ausgabe in Konsole und Logdatei.

LAG: Liegt der TPS-Wert so oft hintereinander unter der Schwelle, dass es die eingestellte
Dauer ergibt, entsteht EIN Bericht je Lag-Phase - nicht einer je Minute. Er wird bei jeder
weiteren Messung nachgefuehrt und bekommt sein Ende, sobald der Wert wieder ueber der
Schwelle liegt oder der Server nicht mehr laeuft.
"""
from __future__ import annotations

import math
import re
import sqlite3
import threading
import time
from pathlib import Path
from typing import Any

JOB_ID = "monitoring_takt"
TAKT_SEKUNDEN = 60

MINUTEN_STUNDEN = 48
STUNDEN_TAGE = 30
BERICHT_TAGE = 90
VERDICHTEN_ALLE_SEKUNDEN = 3600

# Welche Servertypen welche Abfrage kennen. Folia hat ein anderes tps (je Region),
# CraftBukkit gar keins - beide bleiben ohne Wert.
TPS_BEFEHLE: dict[str, tuple[str, ...]] = {
    "paper": ("tps", "mspt"),
    "purpur": ("tps", "mspt"),
    "spigot": ("tps",),
}

VORGABEN: dict[str, Any] = {
    "tps_an": True,
    "tps_minuten": 5,
    "schwelle": 18.0,
    "lag_minuten": 10,
}
GRENZEN = {
    "tps_minuten": (1, 60),
    "schwelle": (1.0, 20.0),
    "lag_minuten": (1, 240),
}

ZEITRAEUME: dict[str, int] = {
    "1h": 3600,
    "6h": 6 * 3600,
    "24h": 24 * 3600,
    "7d": 7 * 86400,
    "30d": 30 * 86400,
}
PUNKTE_HOECHSTENS = 300

ANTWORT_WARTEN_SEKUNDEN = 2.0

_DB_LOCK = threading.RLock()
_ZUSTAND_LOCK = threading.RLock()
# server_id -> {"unter": int, "bericht": int | None, "beginn": int | None}
_LAG: dict[int, dict[str, Any]] = {}
# server_id -> Zeitpunkt der letzten TPS-Abfrage
_LETZTE_TPS: dict[int, float] = {}
_LETZTES_VERDICHTEN = 0.0
_VERWAISTE_GESCHLOSSEN = False

_SCHEMA = """
CREATE TABLE IF NOT EXISTS messwerte (
    server_id INTEGER NOT NULL,
    ts INTEGER NOT NULL,
    stufe TEXT NOT NULL,
    cpu REAL,
    ram_mb REAL,
    spieler INTEGER,
    tps REAL,
    tps_min REAL,
    mspt REAL
);
CREATE INDEX IF NOT EXISTS ix_messwerte_server_ts ON messwerte (server_id, ts);
CREATE INDEX IF NOT EXISTS ix_messwerte_stufe_ts ON messwerte (stufe, ts);
CREATE TABLE IF NOT EXISTS lag_berichte (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    server_id INTEGER NOT NULL,
    beginn INTEGER NOT NULL,
    ende INTEGER,
    schwelle REAL,
    tps_min REAL,
    tps_mittel REAL,
    mspt_mittel REAL,
    cpu_mittel REAL,
    ram_mittel REAL,
    ram_max_mb REAL,
    spieler_max INTEGER,
    host_cpu REAL,
    host_ram REAL,
    text TEXT
);
CREATE INDEX IF NOT EXISTS ix_lag_server ON lag_berichte (server_id, beginn);
CREATE TABLE IF NOT EXISTS einstellungen (
    server_id INTEGER PRIMARY KEY,
    tps_an INTEGER NOT NULL,
    tps_minuten INTEGER NOT NULL,
    schwelle REAL NOT NULL,
    lag_minuten INTEGER NOT NULL
);
"""


# ------------------------------------------------------------------ Datenbank

def db_pfad() -> Path:
    """Neben der Manager-Datenbank (in den Proben also im tmp-Ordner der Probe)."""
    from app.core.config import get_settings

    settings = get_settings()
    url = settings.resolved_database_url
    if url.startswith("sqlite:///") and ":memory:" not in url:
        return Path(url[len("sqlite:///"):]).with_name("monitoring_verlauf.db")
    return Path(settings.data_dir) / "monitoring_verlauf.db"


def _verbinde() -> sqlite3.Connection:
    pfad = db_pfad()
    pfad.parent.mkdir(parents=True, exist_ok=True)
    con = sqlite3.connect(str(pfad), timeout=10)
    con.row_factory = sqlite3.Row
    con.executescript(_SCHEMA)
    return con


class _Verbindung:
    """``with _db() as con:`` - sperrt, schreibt fest, schliesst."""

    def __enter__(self) -> sqlite3.Connection:
        _DB_LOCK.acquire()
        try:
            self.con = _verbinde()
        except Exception:
            _DB_LOCK.release()
            raise
        return self.con

    def __exit__(self, typ, wert, spur) -> None:
        try:
            if typ is None:
                self.con.commit()
            else:
                self.con.rollback()
            self.con.close()
        finally:
            _DB_LOCK.release()


def _db() -> _Verbindung:
    return _Verbindung()


# ------------------------------------------------------------------ Einstellungen

def lies_einstellungen(server_id: int) -> dict[str, Any]:
    with _db() as con:
        zeile = con.execute("SELECT * FROM einstellungen WHERE server_id = ?",
                            (server_id,)).fetchone()
    if zeile is None:
        return dict(VORGABEN)
    return {
        "tps_an": bool(zeile["tps_an"]),
        "tps_minuten": int(zeile["tps_minuten"]),
        "schwelle": float(zeile["schwelle"]),
        "lag_minuten": int(zeile["lag_minuten"]),
    }


def pruefe_einstellungen(tps_an: Any, tps_minuten: Any, schwelle: Any,
                         lag_minuten: Any) -> dict[str, Any]:
    """Formularwerte pruefen; ValueError mit deutscher Meldung bei Unsinn."""
    def _zahl(wert: Any, name: str, typ) -> Any:
        text = str(wert if wert is not None else "").strip().replace(",", ".")
        try:
            zahl = typ(float(text)) if typ is int else typ(text)
        except ValueError:
            raise ValueError(f"{name}: keine gültige Zahl.") from None
        if isinstance(zahl, float) and not math.isfinite(zahl):
            raise ValueError(f"{name}: keine gültige Zahl.")
        return zahl

    werte = {
        "tps_an": str(tps_an or "").strip().lower() in {"1", "true", "on", "ja", "yes"},
        "tps_minuten": _zahl(tps_minuten, "TPS-Abfrage alle", int),
        "schwelle": _zahl(schwelle, "Lag-Schwelle", float),
        "lag_minuten": _zahl(lag_minuten, "Lag-Dauer", int),
    }
    namen = {"tps_minuten": "TPS-Abfrage alle", "schwelle": "Lag-Schwelle",
             "lag_minuten": "Lag-Dauer"}
    for schluessel, (unten, oben) in GRENZEN.items():
        if not unten <= werte[schluessel] <= oben:
            raise ValueError(f"{namen[schluessel]}: erlaubt sind {unten} bis {oben}.")
    return werte


def speichere_einstellungen(server_id: int, werte: dict[str, Any]) -> None:
    with _db() as con:
        con.execute(
            "INSERT INTO einstellungen (server_id, tps_an, tps_minuten, schwelle, lag_minuten)"
            " VALUES (?, ?, ?, ?, ?) ON CONFLICT(server_id) DO UPDATE SET"
            " tps_an = excluded.tps_an, tps_minuten = excluded.tps_minuten,"
            " schwelle = excluded.schwelle, lag_minuten = excluded.lag_minuten",
            (server_id, 1 if werte["tps_an"] else 0, int(werte["tps_minuten"]),
             float(werte["schwelle"]), int(werte["lag_minuten"])))
    # Eine neue Schwelle gilt ab der naechsten Messung; der Zaehler faengt neu an.
    with _ZUSTAND_LOCK:
        zustand = _LAG.get(server_id)
        if zustand is not None:
            zustand["unter"] = 0
    # Ohne Abfrage kaeme nie wieder ein guter Wert - die offene Phase endet jetzt.
    if not werte["tps_an"]:
        beende_lag(server_id, int(time.time()))


def vergiss_server(server_id: int) -> None:
    """Beim Loeschen eines Servers: Verlauf, Lag-Berichte, Einstellungen und Speicher-
    zustand weg. SQLite vergibt die hoechste id nach dem Loeschen erneut - ein neuer
    Server mit derselben id darf nichts vom alten erben."""
    with _ZUSTAND_LOCK:
        _LAG.pop(server_id, None)
        _LETZTE_TPS.pop(server_id, None)
    with _db() as con:
        for tabelle in ("messwerte", "lag_berichte", "einstellungen"):
            con.execute(f"DELETE FROM {tabelle} WHERE server_id = ?", (server_id,))


def tps_befehle(server_type: str | None) -> tuple[str, ...]:
    return TPS_BEFEHLE.get((server_type or "").strip().lower(), ())


# ------------------------------------------------------------------ TPS lesen

_FARBE = re.compile(r"\x1b\[[0-9;?]*[A-Za-z]|\u00a7[0-9a-fk-orx]", re.IGNORECASE)
_TPS = re.compile(
    r"TPS from last 1m, 5m, 15m:\s*\*?\s*([\d.]+)\s*,\s*\*?\s*([\d.]+)\s*,\s*\*?\s*([\d.]+)",
    re.IGNORECASE)
_MSPT_KOPF = re.compile(r"Server tick times", re.IGNORECASE)
_MSPT_WERTE = re.compile(
    r"([\d.]+)/([\d.]+)/([\d.]+)\s*,\s*([\d.]+)/([\d.]+)/([\d.]+)\s*,\s*([\d.]+)/([\d.]+)/([\d.]+)")


def ohne_farben(zeile: str) -> str:
    return _FARBE.sub("", zeile)


def lies_tps_antwort(zeilen: list[str]) -> dict[str, float | None]:
    """TPS (1m, 5m) und MSPT (Mittel der letzten Minute) aus Konsolenzeilen.

    Paper schreibt ``TPS from last 1m, 5m, 15m: 20.0, 19.8, 19.9`` - ueber 20 mit einem
    Stern davor (``*20.0``); gekappt wird auf 20. ``mspt`` antwortet zweizeilig: Kopf
    ``Server tick times (avg/min/max) from last 5s, 10s, 1m:``, darunter drei Tripel.
    Genommen wird das Mittel der letzten Minute, und nur aus der Zeile NACH dem Kopf -
    eine andere Zeile mit Schraegstrichen ist keine Antwort auf mspt."""
    ergebnis: dict[str, float | None] = {"tps_1m": None, "tps_5m": None, "mspt": None}
    kopf_gesehen = False
    for roh in zeilen:
        zeile = ohne_farben(roh)
        treffer = _TPS.search(zeile)
        if treffer and ergebnis["tps_1m"] is None:
            try:
                ergebnis["tps_1m"] = min(20.0, float(treffer.group(1)))
                ergebnis["tps_5m"] = min(20.0, float(treffer.group(2)))
            except ValueError:
                pass
            continue
        if _MSPT_KOPF.search(zeile):
            kopf_gesehen = True
            continue
        if kopf_gesehen and ergebnis["mspt"] is None:
            werte = _MSPT_WERTE.search(zeile)
            if werte:
                try:
                    ergebnis["mspt"] = float(werte.group(7))
                except ValueError:
                    pass
            kopf_gesehen = False
    return ergebnis


def _sende_still(server_id: int, befehle: tuple[str, ...]) -> int | None:
    """Die Abfragezeilen auf stdin - ohne Audit-Eintrag und ohne ``> tps`` im Puffer.

    Nur an einen Server, der bereit ist ("Done" gesehen). Gibt die Marke des
    Konsolenpuffers VOR dem Senden zurueck, oder None, wenn nichts gesendet wurde."""
    from app.services import process_service as ps
    from app.services.console_service import console_service

    with ps._PROCESS_LOCK:
        managed = ps._PROCESS_REGISTRY.get(server_id)
        if (managed is None or managed.process.poll() is not None
                or not getattr(managed, "ready", False) or not managed.process.stdin):
            return None
        marke = console_service.gezaehlt(server_id)
        try:
            managed.process.stdin.write("".join(b + "\n" for b in befehle))
            managed.process.stdin.flush()
        except Exception:
            return None
    return marke


def frage_tps(server_id: int, server_type: str | None) -> dict[str, float | None] | None:
    """TPS/MSPT eines laufenden Servers erfragen; None, wenn der Typ es nicht kann
    oder der Server nicht bereit ist."""
    from app.services.console_service import console_service

    befehle = tps_befehle(server_type)
    if not befehle:
        return None
    marke = _sende_still(server_id, befehle)
    if marke is None:
        return None
    braucht_mspt = "mspt" in befehle
    ergebnis: dict[str, float | None] = {"tps_1m": None, "tps_5m": None, "mspt": None}
    gewartet = 0.0
    while gewartet < ANTWORT_WARTEN_SEKUNDEN:
        time.sleep(0.1)
        gewartet += 0.1
        ergebnis = lies_tps_antwort(console_service.seit(server_id, marke, 40))
        if ergebnis["tps_1m"] is not None and (not braucht_mspt or ergebnis["mspt"] is not None):
            break
    return ergebnis


# ------------------------------------------------------------------ Speichern

def speichere_messwert(server_id: int, ts: int, *, cpu: float | None, ram_mb: float | None,
                       spieler: int | None, tps: float | None = None,
                       mspt: float | None = None) -> None:
    with _db() as con:
        con.execute(
            "INSERT INTO messwerte (server_id, ts, stufe, cpu, ram_mb, spieler, tps, tps_min, mspt)"
            " VALUES (?, ?, 'min', ?, ?, ?, ?, ?, ?)",
            (server_id, int(ts), cpu, ram_mb, spieler, tps, tps, mspt))


def verdichte(jetzt: float | None = None, *, bekannte_server: set[int] | None = None) -> dict[str, int]:
    """Minutenwerte aelter als MINUTEN_STUNDEN zu Stundenmitteln, Altes loeschen,
    Zeilen geloeschter Server entfernen."""
    jetzt = time.time() if jetzt is None else jetzt
    # Nur volle Stunden verdichten - sonst entstuenden zwei Stundenzeilen mit demselben ts.
    grenze_min = (int(jetzt - MINUTEN_STUNDEN * 3600) // 3600) * 3600
    grenze_std = int(jetzt - STUNDEN_TAGE * 86400)
    grenze_bericht = int(jetzt - BERICHT_TAGE * 86400)
    with _db() as con:
        # Erst das ganz Alte weg - es wuerde sonst noch verdichtet und gleich geloescht.
        alt = con.execute(
            "DELETE FROM messwerte WHERE ts < ?", (grenze_std,)).rowcount
        con.execute(
            "INSERT INTO messwerte (server_id, ts, stufe, cpu, ram_mb, spieler, tps, tps_min, mspt)"
            " SELECT server_id, (ts / 3600) * 3600, 'std', AVG(cpu), AVG(ram_mb), MAX(spieler),"
            " AVG(tps), MIN(COALESCE(tps_min, tps)), AVG(mspt)"
            " FROM messwerte WHERE stufe = 'min' AND ts < ? GROUP BY server_id, ts / 3600",
            (grenze_min,))
        verdichtet = con.execute(
            "DELETE FROM messwerte WHERE stufe = 'min' AND ts < ?", (grenze_min,)).rowcount
        berichte = con.execute(
            "DELETE FROM lag_berichte WHERE beginn < ?", (grenze_bericht,)).rowcount
        verwaist = 0
        if bekannte_server is not None:
            ids = {int(z[0]) for z in con.execute("SELECT DISTINCT server_id FROM messwerte")}
            ids |= {int(z[0]) for z in con.execute("SELECT DISTINCT server_id FROM lag_berichte")}
            ids |= {int(z[0]) for z in con.execute("SELECT server_id FROM einstellungen")}
            for sid in ids - set(bekannte_server):
                verwaist += con.execute("DELETE FROM messwerte WHERE server_id = ?", (sid,)).rowcount
                con.execute("DELETE FROM lag_berichte WHERE server_id = ?", (sid,))
                con.execute("DELETE FROM einstellungen WHERE server_id = ?", (sid,))
    return {"verdichtet": verdichtet, "geloescht": alt, "berichte": berichte,
            "verwaist": verwaist}


# ------------------------------------------------------------------ Lag

def _fenster_werte(con: sqlite3.Connection, server_id: int, von: int, bis: int) -> sqlite3.Row:
    return con.execute(
        "SELECT MIN(COALESCE(tps_min, tps)) AS tps_min, AVG(tps) AS tps_mittel,"
        " AVG(mspt) AS mspt_mittel, AVG(cpu) AS cpu_mittel, AVG(ram_mb) AS ram_mittel,"
        " MAX(ram_mb) AS ram_max, MAX(spieler) AS spieler_max"
        " FROM messwerte WHERE server_id = ? AND ts >= ? AND ts <= ?",
        (server_id, von, bis)).fetchone()


def _zahl(wert: float | None, stellen: int = 1) -> str:
    if wert is None:
        return "-"
    return f"{wert:.{stellen}f}".replace(".", ",")


def bericht_text(*, dauer_s: int, schwelle: float, tps_min: float | None,
                 tps_mittel: float | None, mspt: float | None, cpu: float | None,
                 ram: float | None, ram_max: float | None, ram_limit_mb: int | None,
                 spieler_max: int | None, host_cpu: float | None,
                 host_ram: float | None) -> str:
    """Der kurze Performance-Bericht: Zahlen und, wo sie etwas nahelegen, ein Hinweis."""
    minuten = max(1, round(dauer_s / 60))
    teile = [f"TPS {minuten} Min. unter {_zahl(schwelle)} (Tiefstwert {_zahl(tps_min)},"
             f" Mittel {_zahl(tps_mittel)}"
             + (f", MSPT {_zahl(mspt)} ms" if mspt is not None else "") + ")."]
    teile.append(f"Prozess: CPU {_zahl(cpu, 0)} % im Mittel, RAM {_zahl(ram, 0)} MB"
                 + (f" von {ram_limit_mb} MB" if ram_limit_mb else "")
                 + f"; Spieler bis {spieler_max if spieler_max is not None else '-'}.")
    if host_cpu is not None or host_ram is not None:
        teile.append(f"Rechner: CPU {_zahl(host_cpu, 0)} %, RAM {_zahl(host_ram, 0)} %.")
    hinweise: list[str] = []
    if host_cpu is not None and host_cpu >= 90:
        hinweise.append("Der Rechner selbst ist ausgelastet - andere Prozesse oder Server"
                        " bremsen mit.")
    if ram_limit_mb and ram_max is not None and ram_max >= 0.9 * ram_limit_mb:
        hinweise.append("Der RAM steht nahe am eingestellten Höchstwert - vermutlich bremst"
                        " die Speicherbereinigung (Garbage Collection).")
    if host_ram is not None and host_ram >= 92:
        hinweise.append("Der Arbeitsspeicher des Rechners ist fast voll - es wird"
                        " wahrscheinlich ausgelagert.")
    if spieler_max == 0:
        hinweise.append("Lag ohne Spieler: eher Farmen, geladene Chunks oder ein Plugin"
                        " (Profiler wie spark zeigt die Ursache).")
    if mspt is not None and mspt > 50 and not hinweise:
        hinweise.append("Ein Tick dauert länger als 50 ms - die Ursache liegt im Spiel"
                        " (Entities, Redstone, Plugins); ein Profiler wie spark zeigt sie.")
    if hinweise:
        teile.append("Hinweis: " + " ".join(hinweise))
    return " ".join(teile)


def _host_last() -> tuple[float | None, float | None]:
    try:
        from app.services.resource_service import get_host_resources

        host = get_host_resources()
        return host.get("cpu_percent"), host.get("memory_percent")
    except Exception:
        return None, None


def _schreibe_bericht(con: sqlite3.Connection, server_id: int, bericht_id: int | None,
                      beginn: int, jetzt: int, schwelle: float,
                      ram_limit_mb: int | None) -> int:
    w = _fenster_werte(con, server_id, beginn, jetzt)
    host_cpu, host_ram = _host_last()
    text = bericht_text(dauer_s=jetzt - beginn, schwelle=schwelle, tps_min=w["tps_min"],
                        tps_mittel=w["tps_mittel"], mspt=w["mspt_mittel"], cpu=w["cpu_mittel"],
                        ram=w["ram_mittel"], ram_max=w["ram_max"], ram_limit_mb=ram_limit_mb,
                        spieler_max=w["spieler_max"], host_cpu=host_cpu, host_ram=host_ram)
    werte = (w["tps_min"], w["tps_mittel"], w["mspt_mittel"], w["cpu_mittel"],
             w["ram_mittel"], w["ram_max"], w["spieler_max"], host_cpu, host_ram, text)
    if bericht_id is None:
        cur = con.execute(
            "INSERT INTO lag_berichte (server_id, beginn, ende, schwelle, tps_min, tps_mittel,"
            " mspt_mittel, cpu_mittel, ram_mittel, ram_max_mb, spieler_max, host_cpu, host_ram,"
            " text) VALUES (?, ?, NULL, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            (server_id, beginn, schwelle) + werte)
        return int(cur.lastrowid)
    con.execute(
        "UPDATE lag_berichte SET tps_min = ?, tps_mittel = ?, mspt_mittel = ?, cpu_mittel = ?,"
        " ram_mittel = ?, ram_max_mb = ?, spieler_max = ?, host_cpu = ?, host_ram = ?,"
        " text = ? WHERE id = ?", werte + (bericht_id,))
    return bericht_id


def pruefe_lag(server_id: int, tps: float, ts: int, einstellungen: dict[str, Any], *,
               ram_limit_mb: int | None = None) -> int | None:
    """Einen TPS-Wert werten. Gibt die id des offenen Berichts zurueck (oder None).

    Gezaehlt wird in Abfragen: Bei einer Abfrage alle 5 Minuten und 10 Minuten Dauer
    braucht es zwei Werte unter der Schwelle hintereinander."""
    schwelle = float(einstellungen["schwelle"])
    noetig = max(1, math.ceil(int(einstellungen["lag_minuten"])
                              / max(1, int(einstellungen["tps_minuten"]))))
    with _ZUSTAND_LOCK:
        zustand = _LAG.setdefault(server_id, {"unter": 0, "bericht": None, "beginn": None})
        zustand["letzter"] = ts
        if tps >= schwelle:
            if zustand["bericht"] is not None:
                beende_lag(server_id, ts)
            zustand.update(unter=0, bericht=None, beginn=None)
            return None
        zustand["unter"] += 1
        if zustand["beginn"] is None:
            # Die Phase beginnt mit dem ersten Wert unter der Schwelle - bei 5-Minuten-
            # Abfragen also schon eine Abfragespanne frueher, als die Zeile zeigt.
            zustand["beginn"] = ts - int(einstellungen["tps_minuten"]) * 60
        if zustand["unter"] < noetig:
            return None
        with _db() as con:
            zustand["bericht"] = _schreibe_bericht(
                con, server_id, zustand["bericht"], int(zustand["beginn"]), ts, schwelle,
                ram_limit_mb)
        return zustand["bericht"]


def beende_lag(server_id: int, ts: int) -> None:
    """Die offene Lag-Phase schliessen (Wert wieder gut, Server aus)."""
    with _ZUSTAND_LOCK:
        zustand = _LAG.pop(server_id, None)
    if not zustand or zustand.get("bericht") is None:
        return
    with _db() as con:
        con.execute("UPDATE lag_berichte SET ende = ? WHERE id = ? AND ende IS NULL",
                    (int(ts), zustand["bericht"]))


def _schliesse_ohne_werte(server_id: int, ts: int, einstellungen: dict[str, Any],
                          typ_kann_tps: bool) -> None:
    """Eine offene Phase endet sonst nur mit einem guten Wert. Kommt keiner mehr -
    Abfrage abgeschaltet, Typ ohne TPS oder seit mehr als zwei Abfragespannen keine
    lesbare Antwort -, endet sie hier: beim letzten Wert bzw. jetzt."""
    with _ZUSTAND_LOCK:
        zustand = _LAG.get(server_id)
        letzter = int(zustand.get("letzter") or ts) if zustand else ts
    if zustand is None:
        return
    if not einstellungen["tps_an"] or not typ_kann_tps:
        beende_lag(server_id, ts)
    elif ts - letzter > 2 * int(einstellungen["tps_minuten"]) * 60:
        beende_lag(server_id, letzter)


def _schliesse_verwaiste(ts: int) -> None:
    """Nach einem Neustart des Managers: offene Berichte ohne Zustand im Speicher
    schliessen - sonst stuende "Lag seit drei Tagen" da."""
    global _VERWAISTE_GESCHLOSSEN
    if _VERWAISTE_GESCHLOSSEN:
        return
    _VERWAISTE_GESCHLOSSEN = True
    with _ZUSTAND_LOCK:
        offen_im_speicher = {z["bericht"] for z in _LAG.values() if z.get("bericht")}
    with _db() as con:
        for zeile in con.execute("SELECT id FROM lag_berichte WHERE ende IS NULL").fetchall():
            if zeile["id"] not in offen_im_speicher:
                con.execute("UPDATE lag_berichte SET ende = ? WHERE id = ?", (ts, zeile["id"]))


# ------------------------------------------------------------------ Takt

def melde_beim_planer_an() -> None:
    """Den Takt beim Planer eintragen - aufgerufen im lifespan nach start_scheduler."""
    from apscheduler.triggers.interval import IntervalTrigger

    from app.tasks.scheduler import get_scheduler

    get_scheduler().add_job(_planer_lauf, IntervalTrigger(seconds=TAKT_SEKUNDEN),
                            id=JOB_ID, replace_existing=True, coalesce=True,
                            max_instances=1)


def _planer_lauf() -> None:
    try:
        takt()
    except Exception as exc:  # noqa: BLE001 - der Takt darf den Planer nie stoeren
        print(f"[monitoring] Takt gescheitert: {exc}")


def _melde_lag(server_id: int, tps: float) -> None:
    """Eine Meldung je Lag-Phase, nicht je Messung."""
    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.services import benachrichtigung_service

    with SessionLocal() as db:
        server = db.get(Server, server_id)
        name = server.name if server is not None else "Server"
        benachrichtigung_service.melde_ereignis(
            db, "lag", "Server ruckelt: " + name,
            f"{name} läuft nur noch mit {tps:.0f} von 20 TPS.")


def takt(jetzt: float | None = None) -> int:
    """Eine Messrunde. Gibt die Zahl der gespeicherten Messwerte zurueck.

    CPU-Prozent misst psutil seit dem LETZTEN Leser desselben Prozessobjekts - die
    Ressourcenseite fragt alle 5 s; laeuft sie offen, ist der Wert ein 5-s-Ausschnitt,
    sonst das Mittel seit der letzten Messung. Fuer einen Verlauf reicht beides."""
    global _LETZTES_VERDICHTEN
    from sqlalchemy import select

    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.services import process_service as ps

    jetzt = time.time() if jetzt is None else jetzt
    ts = int(jetzt)
    _schliesse_verwaiste(ts)
    with SessionLocal() as db:
        server = [(s.id, s.server_type, s.memory_max_mb)
                  for s in db.scalars(select(Server)).all()]
    gespeichert = 0
    for server_id, server_type, ram_limit in server:
        try:
            nutzung = ps.get_process_resource_usage(server_id)
            if not nutzung.get("running"):
                beende_lag(server_id, ts)
                _LETZTE_TPS.pop(server_id, None)
                continue
            spieler = None
            with ps._PROCESS_LOCK:
                laufzeit = ps._PROCESS_REGISTRY.get(server_id)
                if laufzeit is not None:
                    spieler = laufzeit.player_count_hint
                    if spieler is None:
                        spieler = len(laufzeit.players)
            einstellungen = lies_einstellungen(server_id)
            tps = mspt = None
            tps_lag = None
            if (einstellungen["tps_an"] and tps_befehle(server_type)
                    and jetzt - _LETZTE_TPS.get(server_id, 0.0)
                    >= int(einstellungen["tps_minuten"]) * 60 - 5):
                antwort = frage_tps(server_id, server_type)
                if antwort is not None:
                    _LETZTE_TPS[server_id] = jetzt
                    tps, mspt = antwort["tps_1m"], antwort["mspt"]
                    # Bei seltener Abfrage deckt das 5-Minuten-Mittel die Spanne
                    # zwischen zwei Abfragen ab; der 1-Minuten-Wert waere ein Zufallstreffer.
                    tps_lag = (antwort["tps_5m"] if int(einstellungen["tps_minuten"]) >= 5
                               and antwort["tps_5m"] is not None else tps)
            speichere_messwert(server_id, ts, cpu=nutzung.get("cpu_percent"),
                               ram_mb=nutzung.get("memory_mb"), spieler=spieler,
                               tps=tps, mspt=mspt)
            gespeichert += 1
            if tps_lag is not None:
                vorher = (_LAG.get(server_id) or {}).get("bericht")
                bericht = pruefe_lag(server_id, float(tps_lag), ts, einstellungen,
                                     ram_limit_mb=ram_limit)
                if bericht is not None and vorher is None:
                    _melde_lag(server_id, float(tps_lag))
            else:
                _schliesse_ohne_werte(server_id, ts, einstellungen,
                                      bool(tps_befehle(server_type)))
        except Exception as exc:  # noqa: BLE001 - ein Server nimmt die anderen nicht mit
            print(f"[monitoring] Server {server_id}: {exc}")
    if jetzt - _LETZTES_VERDICHTEN >= VERDICHTEN_ALLE_SEKUNDEN:
        _LETZTES_VERDICHTEN = jetzt
        verdichte(jetzt, bekannte_server={sid for sid, _, _ in server})
    return gespeichert


# ------------------------------------------------------------------ Lesen fuer die Seite

def verlauf(server_id: int, zeitraum: str, jetzt: float | None = None) -> dict[str, Any]:
    """Die Punkte fuer die Graphen - hoechstens PUNKTE_HOECHSTENS, gemittelt je Eimer."""
    jetzt = time.time() if jetzt is None else jetzt
    spanne = ZEITRAEUME.get(zeitraum, ZEITRAEUME["24h"])
    eimer = max(TAKT_SEKUNDEN, spanne // PUNKTE_HOECHSTENS)
    von = int(jetzt - spanne)
    with _db() as con:
        zeilen = con.execute(
            "SELECT (ts / ?) * ? AS t, AVG(cpu) AS cpu, AVG(ram_mb) AS ram, MAX(spieler) AS spieler,"
            " AVG(tps) AS tps, MIN(COALESCE(tps_min, tps)) AS tps_min, AVG(mspt) AS mspt"
            " FROM messwerte WHERE server_id = ? AND ts >= ? GROUP BY t ORDER BY t",
            (eimer, eimer, server_id, von)).fetchall()
    punkte = [{k: (round(z[k], 2) if isinstance(z[k], float) else z[k])
               for k in ("t", "cpu", "ram", "spieler", "tps", "tps_min", "mspt")}
              for z in zeilen]
    return {"zeitraum": zeitraum if zeitraum in ZEITRAEUME else "24h", "von": von,
            "bis": int(jetzt), "eimer": eimer, "punkte": punkte}


def lag_berichte(server_id: int, anzahl: int = 10) -> list[dict[str, Any]]:
    with _db() as con:
        zeilen = con.execute(
            "SELECT * FROM lag_berichte WHERE server_id = ? ORDER BY beginn DESC LIMIT ?",
            (server_id, anzahl)).fetchall()
    return [dict(z) for z in zeilen]


def lag_zustand(server_id: int) -> dict[str, Any]:
    """Laeuft gerade eine Lag-Phase? Fuer die Warnung oben auf der Karte."""
    with _ZUSTAND_LOCK:
        zustand = dict(_LAG.get(server_id) or {})
    if not zustand.get("bericht"):
        return {"aktiv": False}
    with _db() as con:
        zeile = con.execute("SELECT * FROM lag_berichte WHERE id = ?",
                            (zustand["bericht"],)).fetchone()
    if zeile is None or zeile["ende"] is not None:
        return {"aktiv": False}
    return {"aktiv": True, "seit": zeile["beginn"], "text": zeile["text"],
            "tps_min": zeile["tps_min"]}


def _setze_zustand_fuer_proben() -> None:
    """Nur fuer die Proben: Speicherzustand leeren."""
    global _LETZTES_VERDICHTEN, _VERWAISTE_GESCHLOSSEN
    with _ZUSTAND_LOCK:
        _LAG.clear()
        _LETZTE_TPS.clear()
    _LETZTES_VERDICHTEN = 0.0
    _VERWAISTE_GESCHLOSSEN = False
