"""Die Spielerseite stellt der Manager selbst bereit (Plan 12b.6, 12b.7).

WAS: ``scripts/spielerseite_bereitstellen.ps1`` - Windows-Konto, venv, Datenbank, Dateirechte,
geplante Aufgabe, Start und das Caddyfile. Ein Lauf ist wiederholbar; kein Handschritt.

WANN: beim Start des Managers, in einem eigenen Faden, wenn der Repo-Stand ein anderer ist
als beim letzten GELUNGENEN Lauf - also nach jedem Update (das Update startet den Manager
neu) und beim ersten Start überhaupt. Ein gescheiterter Lauf wird dem Betreiber gemeldet
(``meldung_service``) und beim nächsten Start wiederholt.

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
from datetime import datetime, timezone
from pathlib import Path

from app.core.config import get_settings

SYSTEM_SID = "S-1-5-18"
FRIST_SEKUNDEN = 30 * 60

_schloss = threading.Lock()


def _repo() -> Path:
    return Path(__file__).resolve().parents[2]


def skript() -> Path:
    return _repo() / "scripts" / "spielerseite_bereitstellen.ps1"


def stand_datei() -> Path:
    return get_settings().data_dir / "spielerseite_bereitstellung.json"


def protokoll_datei() -> Path:
    return get_settings().data_dir / "logs" / "spielerseite-bereitstellung.log"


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


def fuehre_aus(stand: str | None = None) -> int:
    """Das Skript einmal ausführen; Ergebnis festhalten, ein Scheitern melden."""
    if not _schloss.acquire(blocking=False):
        return -1
    try:
        stand = stand or repo_stand()
        protokoll = protokoll_datei()
        protokoll.parent.mkdir(parents=True, exist_ok=True)
        befehl = [_powershell(), "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass",
                  "-File", str(skript())]
        try:
            with protokoll.open("w", encoding="utf-8", errors="replace") as aus:
                ergebnis = subprocess.run(befehl, cwd=str(_repo()), stdout=aus,
                                          stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL,
                                          timeout=FRIST_SEKUNDEN, check=False)
            code = ergebnis.returncode
        except subprocess.TimeoutExpired:
            code = 124
        except OSError as fehler:
            with protokoll.open("a", encoding="utf-8", errors="replace") as aus:
                aus.write("\nNicht gestartet: " + type(fehler).__name__ + "\n")
            code = 127
        _halte_fest(stand, code)
        if code != 0:
            _melde_scheitern(code)
        return code
    finally:
        _schloss.release()


def starte_beim_managerstart() -> bool:
    """Aus dem Start des Managers: im Hintergrund bereitstellen, wenn es fällig ist."""
    if not get_settings().spielerseite_bereitstellen:
        return False
    if not laeuft_als_system():
        return False
    stand = repo_stand()
    if not faellig(stand, letzter_lauf()):
        return False
    threading.Thread(target=fuehre_aus, args=(stand,), daemon=True,
                     name="mcsm-spielerseite-bereitstellen").start()
    return True


def _halte_fest(stand: str | None, code: int) -> None:
    werte = {"stand": stand, "ergebnis": code,
             "am": datetime.now(timezone.utc).replace(microsecond=0).isoformat()}
    try:
        stand_datei().write_text(json.dumps(werte), encoding="utf-8")
    except OSError:
        pass


def _melde_scheitern(code: int) -> None:
    try:
        from app.services import meldung_service

        meldung_service.melde(
            "Spielerseite: Bereitstellung gescheitert",
            "Das Skript scripts/spielerseite_bereitstellen.ps1 endete mit Code " + str(code)
            + ". Die Ausgabe steht in data/logs/spielerseite-bereitstellung.log; der Manager"
            " versucht es bei seinem naechsten Start erneut.")
    except Exception:  # noqa: BLE001 - eine Meldung darf den Start nie stoeren
        pass


def _powershell() -> str:
    windows = os.environ.get("WINDIR")
    if windows:
        kandidat = Path(windows) / "System32" / "WindowsPowerShell" / "v1.0" / "powershell.exe"
        if kandidat.exists():
            return str(kandidat)
    return "powershell"
