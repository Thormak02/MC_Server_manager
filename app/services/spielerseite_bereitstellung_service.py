"""Die Spielerseite stellt der Manager selbst bereit (Plan 12b.6, 12b.7).

WAS: ``scripts/spielerseite_bereitstellen.ps1`` - Windows-Konto, venv, Datenbank, Dateirechte,
geplante Aufgabe, Start und das Caddyfile. Ein Lauf ist wiederholbar; kein Handschritt.

WANN: beim Start des Managers, in einem eigenen Faden, wenn der Repo-Stand ein anderer ist
als beim letzten GELUNGENEN Lauf - also nach jedem Update (das Update startet den Manager
neu) und beim ersten Start überhaupt. Stehen die Tabellen des Spielservers noch nicht, legt der
Faden sie selbst an, ohne den Spielserver zu starten (``SchemaLauf`` aus dem Plugin-Jar,
``freimarken_einrichtung_service.lege_schema_an``), und stellt danach sofort bereit, sobald
``-NurPruefen`` durchgeht (es verlangt auch das Spielprobenschema). Scheitert
das, startet er die Seite zuerst nur neu (``-NurAuffrischen``) und wartet dann bis zu 15 Minuten
auf die Tabellen - sonst liefe so lange der alte Prozess mit den neuen Vorlagen. Ein
gescheiterter Lauf wird dem Betreiber gemeldet (``meldung_service``); danach fragt der Manager
alle 15 Minuten nur lesend, ob die Tabellen des Spielservers stehen (und versucht sonst den
``SchemaLauf`` erneut), und stellt dann erneut bereit (``ziehe_nach``) - sonst beim nächsten
Start.

WER: nur der Manager im Betrieb, der als SYSTEM läuft (geplante Aufgabe
``mc-server-manager-startup``). Unter jedem anderen Konto - Entwicklung, Proben - geschieht
nichts: Das Skript legt ein Windows-Konto an, ändert Dateirechte und startet Caddy neu.

WARUM NICHT IM UPDATE-SKRIPT: PowerShell liest ein Skript ganz, bevor es läuft. Ein Update
führt also immer ``deploy_from_github.ps1`` in der Fassung von VOR dem Update aus; eine neue
Bereitstellung käme erst ein Update später an. Der Manager startet nach dem Update mit dem
neuen Stand und ruft das neue Skript.

Die Ausgabe steht in ``data/logs/spielerseite-bereitstellung.log`` (jeder Lauf ersetzt sie),
das Ergebnis in ``data/spielerseite_bereitstellung.json``. Ein Kennwort erscheint in keiner
der beiden: Das Skript gibt es nur an Windows weiter.
"""
from __future__ import annotations

import json
import os
import subprocess
import threading
import time
from datetime import datetime, timezone
from pathlib import Path

from app.core.config import get_settings

SYSTEM_SID = "S-1-5-18"
FRIST_SEKUNDEN = 30 * 60
NACHZUG_SEKUNDEN = 15 * 60
# So oft und in diesem Abstand wartet der erste Lauf auf neue Tabellen des Spielservers.
VORLAUF_VERSUCHE = 15
VORLAUF_SEKUNDEN = 60

_schloss = threading.Lock()


def _repo() -> Path:
    return Path(__file__).resolve().parents[2]


def skript() -> Path:
    return _repo() / "scripts" / "spielerseite_bereitstellen.ps1"


def stand_datei() -> Path:
    return get_settings().data_dir / "spielerseite_bereitstellung.json"


def protokoll_datei() -> Path:
    return get_settings().data_dir / "logs" / "spielerseite-bereitstellung.log"


def datenbank_skript() -> Path:
    return _repo() / "spielerseite" / "skripte" / "datenbank_einrichten.ps1"


def nachzug_protokoll() -> Path:
    return get_settings().data_dir / "logs" / "spielerseite-datenbank-nachzug.log"


def auffrischen_protokoll() -> Path:
    return get_settings().data_dir / "logs" / "spielerseite-auffrischen.log"


def repo_stand(repo: Path | None = None) -> str | None:
    """Der Commit, auf dem der Arbeitsbaum steht - aus ``.git`` gelesen, ohne git zu starten."""
    git = (repo or _repo()) / ".git"
    try:
        kopf = (git / "HEAD").read_text(encoding="utf-8").strip()
        if not kopf.startswith("ref: "):
            return kopf or None
        ref = kopf[5:].strip()
        datei = git / ref
        if datei.is_file():
            return datei.read_text(encoding="utf-8").strip() or None
        gepackt = git / "packed-refs"
        if gepackt.is_file():
            for zeile in gepackt.read_text(encoding="utf-8").splitlines():
                teile = zeile.strip().split(" ")
                if len(teile) == 2 and teile[1] == ref:
                    return teile[0]
    except OSError:
        return None
    return None


def laeuft_als_system() -> bool:
    """Läuft dieser Prozess unter SYSTEM? Jeder Zweifel heißt nein."""
    if os.name != "nt":
        return False
    try:
        import win32api
        import win32con
        import win32security

        token = win32security.OpenProcessToken(win32api.GetCurrentProcess(), win32con.TOKEN_QUERY)
        sid = win32security.GetTokenInformation(token, win32security.TokenUser)[0]
        return win32security.ConvertSidToStringSid(sid) == SYSTEM_SID
    except Exception:  # noqa: BLE001 - ohne sichere Antwort keine Bereitstellung
        return False


def letzter_lauf() -> dict:
    try:
        werte = json.loads(stand_datei().read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return {}
    return werte if isinstance(werte, dict) else {}


def faellig(stand: str | None, letzter: dict) -> bool:
    """Ein neuer Stand, oder der letzte Lauf mit diesem Stand ist gescheitert."""
    if not stand:
        return False
    return letzter.get("stand") != stand or letzter.get("ergebnis") != 0


def _fuehre_skript_aus(pfad: Path, protokoll: Path, *argumente: str, vorspann: str = "") -> int:
    """Ein PowerShell-Skript ohne Rückfrage ausführen; seine Ausgabe ersetzt ``protokoll``.

    ``vorspann`` steht davor (das Ergebnis des ``SchemaLauf``, damit es im selben Protokoll
    steht wie die Bereitstellung, die ihm folgt)."""
    protokoll.parent.mkdir(parents=True, exist_ok=True)
    befehl = [_powershell(), "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass",
              "-File", str(pfad), *argumente]
    try:
        with protokoll.open("w", encoding="utf-8", errors="replace") as aus:
            if vorspann:
                aus.write(vorspann)
                aus.flush()
            ergebnis = subprocess.run(befehl, cwd=str(_repo()), stdout=aus,
                                      stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL,
                                      timeout=FRIST_SEKUNDEN, check=False)
        return ergebnis.returncode
    except subprocess.TimeoutExpired:
        return 124
    except OSError as fehler:
        with protokoll.open("a", encoding="utf-8", errors="replace") as aus:
            aus.write("\nNicht gestartet: " + type(fehler).__name__ + "\n")
        return 127


def fuehre_aus(stand: str | None = None, *, aus_dem_nachzug: bool = False,
               vorspann: str = "") -> int:
    """Das Skript einmal ausführen; Ergebnis festhalten, ein Scheitern melden."""
    if not _schloss.acquire(blocking=False):
        return -1
    try:
        stand = stand or repo_stand()
        code = _fuehre_skript_aus(skript(), protokoll_datei(), vorspann=vorspann)
        _halte_fest(stand, code)
        if code != 0:
            _melde_scheitern(code, aus_dem_nachzug=aus_dem_nachzug)
        return code
    finally:
        _schloss.release()


def frische_auf() -> int:
    """Nur die Seite neu starten (venv auffrischen, ohne Datenbank, Konto und Caddy).

    Ein Scheitern meldet erst die ganze Bereitstellung danach; -1 heisst, ein anderer Lauf
    haelt das Schloss.
    """
    if not _schloss.acquire(blocking=False):
        return -1
    try:
        return _fuehre_skript_aus(skript(), auffrischen_protokoll(), "-NurAuffrischen")
    finally:
        _schloss.release()


def ziehe_nach(stand: str | None, *, warte=time.sleep) -> int:
    """Nach einem gescheiterten Lauf: alle 15 Minuten nur FRAGEN, dann EIN neuer Lauf.

    Der häufigste Grund ist kein Fehler: Die Tabellen des Spielservers legt das Plugin erst
    bei seinem nächsten Start an, vorher kann ``datenbank_einrichten.ps1`` ihre Leserechte
    nicht setzen. Mit ``-NurPruefen`` liest das Skript nur, ob sie inzwischen stehen - es
    schreibt nichts und ändert kein Recht, denn die Seite läuft dabei (ein Einrichten entzöge
    ihr kurz alle Rechte). Die setzt danach die ganze Bereitstellung bei gestoppter Seite,
    einmal. Scheitert auch die, bleibt es beim nächsten Start des Managers.

    Fehlen die Tabellen noch, versucht der Nachzug den ``SchemaLauf`` erneut (ohne neuen Bau,
    mit dem zuletzt gebauten Jar) - etwa wenn MariaDB beim ersten Versuch noch nicht lief.
    Bereitgestellt wird danach nur, wenn ``-NurPruefen`` nun durchgeht; sonst fragt der
    Nachzug weiter alle 15 Minuten (``_schema_anlegen_und_pruefen``).
    """
    while True:
        warte(NACHZUG_SEKUNDEN)
        if _pruefe_tabellen() == 0:
            return fuehre_aus(stand, aus_dem_nachzug=True)
        steht, vorspann = _schema_anlegen_und_pruefen(bauen=False)
        if steht:
            return fuehre_aus(stand, aus_dem_nachzug=True, vorspann=vorspann)


def lege_spielschema_an(*, bauen: bool = True) -> tuple[int, str]:
    """Die fehlenden Tabellen des Spielschemas anlegen, ohne den Spielserver. Wirft nicht.

    Java, Jar und Zugangsdatei kennt ``freimarken_einrichtung_service.lege_schema_an`` -
    dieselben, mit denen der Manager das Plugin baut und einrichtet.
    """
    try:
        from app.db.session import SessionLocal
        from app.services import freimarken_einrichtung_service

        with SessionLocal() as db:
            return freimarken_einrichtung_service.lege_schema_an(db, bauen=bauen)
    except Exception as fehler:  # noqa: BLE001 - nur die ART, und der Faden laeuft weiter
        return 1, "SchemaLauf nicht möglich (" + type(fehler).__name__ + ")."


def _schema_vorspann(code: int, text: str) -> str:
    """Der Kopf des Bereitstellungsprotokolls, in der Form der Schritte des Skripts."""
    zeilen = ["==> Spielschema ohne Spielserver anlegen (SchemaLauf)"]
    zeilen += _eingerueckt(text)
    from app.services.freimarken_einrichtung_service import SCHEMA_AUFGESCHOBEN

    art = {0: " (Schema aktuell)", SCHEMA_AUFGESCHOBEN: " (aufgeschoben)"}
    zeilen.append("    Ergebnis: Code " + str(code) + art.get(code, " (gescheitert)"))
    return "\n".join(zeilen) + "\n\n"


def _eingerueckt(text: str) -> list[str]:
    """Die nicht leeren Zeilen einer Ausgabe, eingerueckt wie die Schritte des Skripts.

    Eine eigene Funktion, weil test_kein_neuer_eigener_properties_zerleger jede Funktion
    anschlaegt, die Zeilen trennt UND ein Gleichheitszeichen im Rumpf traegt - der Kopf
    "==> ..." ist keine Properties-Zeile, und zerlege_zeile wuerde die Ausgabe zerlegen.
    """
    return ["    " + z for z in (text or "").splitlines() if z.strip()]


def _pruefe_tabellen() -> int:
    """``-NurPruefen``: 0, wenn die Leseliste in Spiel- UND Spielprobenschema steht."""
    return _fuehre_skript_aus(datenbank_skript(), nachzug_protokoll(), "-NurPruefen")


def _schema_anlegen_und_pruefen(**schalter) -> tuple[bool, str]:
    """SchemaLauf, danach erneut ``-NurPruefen``. -> (steht alles, Vorspann).

    Code 0 des SchemaLaufs allein reicht nicht: Er hebt nur das Spielschema (``url``),
    ``-NurPruefen`` und die Bereitstellung verlangen die Leseliste aber auch im
    Spielprobenschema (``freimarken_test``). Stuende dort etwas aus, scheiterte die
    Bereitstellung, und der Nachzug gaebe nach einer Runde auf.
    """
    code, text = lege_spielschema_an(**schalter)
    vorspann = _schema_vorspann(code, text)
    return code == 0 and _pruefe_tabellen() == 0, vorspann


def stelle_im_hintergrund_bereit(stand: str | None, *, warte=time.sleep) -> None:
    """Der Faden beim Start: bereitstellen und, wenn das scheitert, nachziehen.

    Fehlen die Tabellen des Spielservers, legt der Faden sie zuerst selbst an
    (``lege_spielschema_an``) und stellt danach sofort bereit, wenn ``-NurPruefen`` nun
    durchgeht (``_schema_anlegen_und_pruefen``) - der Spielserver muss dafuer
    nicht laufen. Scheitert das, bekommt der Spielserver Zeit: Er startet nach einem Update
    selbst erst mit dem neuen Plugin und legt dabei die Tabellen an. Dann startet die Seite
    sofort neu (``frische_auf``): Bis zur ganzen Bereitstellung liefe sonst der alte Prozess,
    der die neuen Vorlagen schon liest, aber die neuen Routen nicht kennt (404 auf /wiki am
    10.12.2026 von 15:47 bis 16:03).
    """
    vorspann = ""
    for versuch in range(VORLAUF_VERSUCHE):
        if _pruefe_tabellen() == 0:
            if versuch == 0:
                # [E41, Nutzerentscheid 12.12.] Auch wenn die Tabellen schon stehen: nach
                # JEDEM Update einmal bauen und das Jar in jeden GESTOPPTEN Server legen
                # (lege_schema_an -> lege_jar_in_gestoppte_server; Sperre des Rueckwegs
                # gilt dort). Ein laufender Server bekommt es erst vor seinem naechsten
                # Start - kein Neustart von hier. Laeuft einer, kein SchemaLauf [K42].
                code, text = lege_spielschema_an()
                vorspann = _schema_vorspann(code, text)
            break
        if versuch == 0:
            steht, vorspann = _schema_anlegen_und_pruefen()
            if steht:
                break
            frische_auf()
        warte(VORLAUF_SEKUNDEN)
    if fuehre_aus(stand, vorspann=vorspann) not in (0, -1):
        ziehe_nach(stand)


def starte_beim_managerstart() -> bool:
    """Aus dem Start des Managers: im Hintergrund bereitstellen, wenn es fällig ist."""
    if not get_settings().spielerseite_bereitstellen:
        return False
    if not laeuft_als_system():
        return False
    stand = repo_stand()
    if not faellig(stand, letzter_lauf()):
        return False
    threading.Thread(target=stelle_im_hintergrund_bereit, args=(stand,), daemon=True,
                     name="mcsm-spielerseite-bereitstellen").start()
    return True


def _halte_fest(stand: str | None, code: int) -> None:
    werte = {"stand": stand, "ergebnis": code,
             "am": datetime.now(timezone.utc).replace(microsecond=0).isoformat()}
    try:
        stand_datei().write_text(json.dumps(werte), encoding="utf-8")
    except OSError:
        pass


def _melde_scheitern(code: int, *, aus_dem_nachzug: bool = False) -> None:
    # Die Meldung verspricht nur, was wirklich noch kommt: Nach dem Lauf aus dem Nachzug
    # endet der Faden, der naechste Versuch ist der naechste Start des Managers.
    if aus_dem_nachzug:
        weiter = (" Auch dieser Lauf nach dem Nachzug ist gescheitert; der nächste Versuch"
                  " kommt beim nächsten Start des Managers.")
    else:
        weiter = (" Der Manager fragt alle 15 Minuten, ob die Tabellen des Spielservers stehen,"
                  " und stellt dann erneut bereit (etwa nach dem ersten Start des Spielservers"
                  " mit dem neuen Plugin), sonst beim nächsten Start.")
    try:
        from app.services import meldung_service

        meldung_service.melde(
            "Spielerseite: Bereitstellung gescheitert",
            "Das Skript scripts/spielerseite_bereitstellen.ps1 endete mit Code " + str(code)
            + ". Die Ausgabe steht in data/logs/spielerseite-bereitstellung.log." + weiter,
            ereignis="betrieb")
    except Exception:  # noqa: BLE001 - eine Meldung darf den Start nie stoeren
        pass


def _powershell() -> str:
    windows = os.environ.get("WINDIR")
    if windows:
        kandidat = Path(windows) / "System32" / "WindowsPowerShell" / "v1.0" / "powershell.exe"
        if kandidat.exists():
            return str(kandidat)
    return "powershell"
