"""Manuelle Sicherung im Hintergrund - mit Fortschritt und Abbruch [11.12.2026].

Bis heute lief "Backup starten" im Webrequest: Der Tab lud, bis das Archiv fertig
war, bei einer grossen Welt minutenlang, und wer die Seite schloss, sah nie, ob es
geklappt hat. Jetzt startet der Knopf einen Faden, die Seite kommt sofort zurueck
und fragt jede Sekunde den Stand ab.

EIN AUFTRAG JE SERVER, gehalten im Speicher: Die Sperre gegen einen zweiten
gleichzeitigen Lauf haengt an diesem Verzeichnis und NICHT an Zeilen mit
status="running" - nach einem Absturz des Managers bliebe eine solche Zeile fuer
immer stehen und sperrte jede neue Sicherung.

Der Fortschritt zaehlt nach BYTES (Groesse aller Dateien vorab per stat), ohne
Dateigroessen nach Dateien. Abbrechen greift zwischen zwei Dateien; die halbe ZIP
und die Zeile raeumt backup_service.create_backup weg.
"""

from __future__ import annotations

import threading
import time
import uuid
from dataclasses import dataclass, field
from pathlib import Path

from app.services import backup_service

_SCHLOSS = threading.Lock()
_AUFTRAEGE: dict[int, "Auftrag"] = {}   # server_id -> letzter Auftrag
_FERTIG_SICHTBAR = 600.0                 # so lange zeigt die Seite das Ergebnis noch

AKTIVE_STAENDE = frozenset({"wartet", "vorbereiten", "sammeln", "datenbank", "packen"})
STAND_TEXT = {
    "wartet": "Wartet auf den Start",
    "vorbereiten": "Voraktion laeuft (save-all / Stoppen)",
    "sammeln": "Dateien werden gesammelt",
    "datenbank": "Abzug der Plugin-Datenbank",
    "packen": "Dateien werden gepackt",
    "fertig": "Fertig",
    "fehler": "Fehlgeschlagen",
    "abgebrochen": "Abgebrochen",
}


@dataclass
class Auftrag:
    kennung: str
    server_id: int
    user_id: int | None
    stand: str = "wartet"
    backup_id: int | None = None
    backup_name: str = ""
    dateien_gesamt: int = 0
    dateien_fertig: int = 0
    bytes_gesamt: int = 0
    bytes_fertig: int = 0
    meldung: str = ""
    abbruch_angefragt: bool = False
    gestartet: float = field(default_factory=time.time)
    beendet: float | None = None
    abbruch: threading.Event = field(default_factory=threading.Event)
    faden: threading.Thread | None = None
    _kumuliert: list[int] = field(default_factory=lambda: [0])

    # ---- Rueckrufe aus backup_service.create_backup / _write_zip ----
    def angelegt(self, backup) -> None:
        self.backup_id = backup.id
        self.backup_name = backup.backup_name or ""

    def phase(self, name: str) -> None:
        if self.stand in AKTIVE_STAENDE:
            self.stand = name

    def dateien(self, files: list[Path]) -> None:
        summe = 0
        kumuliert = [0]
        for datei in files:
            try:
                summe += datei.stat().st_size
            except OSError:
                pass
            kumuliert.append(summe)
        self._kumuliert = kumuliert
        self.dateien_gesamt = len(files)
        self.bytes_gesamt = summe

    def datei(self, nummer: int) -> None:
        nummer = max(0, min(nummer, len(self._kumuliert) - 1))
        self.dateien_fertig = nummer
        self.bytes_fertig = self._kumuliert[nummer]

    # ---- Anzeige ----
    @property
    def aktiv(self) -> bool:
        return self.stand in AKTIVE_STAENDE

    def prozent(self) -> float | None:
        """None heisst "unbestimmt" (Voraktion, Sammeln, Datenbankabzug)."""
        if self.stand == "fertig":
            return 100.0
        if self.stand != "packen":
            return None
        if self.bytes_gesamt > 0:
            return round(min(100.0, self.bytes_fertig * 100.0 / self.bytes_gesamt), 1)
        if self.dateien_gesamt > 0:
            return round(min(100.0, self.dateien_fertig * 100.0 / self.dateien_gesamt), 1)
        return None

    def als_dict(self) -> dict[str, object]:
        return {
            "kennung": self.kennung,
            "server_id": self.server_id,
            "stand": self.stand,
            "stand_text": STAND_TEXT.get(self.stand, self.stand),
            "aktiv": self.aktiv,
            "prozent": self.prozent(),
            "backup_id": self.backup_id,
            "backup_name": self.backup_name,
            "dateien_gesamt": self.dateien_gesamt,
            "dateien_fertig": self.dateien_fertig,
            "bytes_gesamt": self.bytes_gesamt,
            "bytes_fertig": self.bytes_fertig,
            "meldung": self.meldung,
            "abbruch_angefragt": self.abbruch_angefragt,
            "laufzeit_s": round((self.beendet or time.time()) - self.gestartet, 1),
        }


def starte(server, *, user_id: int | None, backup_scope: str = "full",
           pre_action: str = "none", custom_name: str | None = None) -> Auftrag:
    """Prueft die Eingaben SOFORT (der Betreiber soll den Fehler im Formular sehen,
    nicht erst im Balken) und startet dann den Faden."""
    scope = (backup_scope or "full").strip().lower()
    if scope not in backup_service._BACKUP_SCOPES:
        raise ValueError("Ungueltiger Backup-Scope. Erlaubt: full/world/config.")
    action = (pre_action or "none").strip().lower()
    if action not in backup_service._PRE_ACTIONS:
        raise ValueError("Ungueltige Backup-Pre-Action. Erlaubt: none/save_all/stop_start.")
    backup_service._server_base(server)   # wirft ValueError, wenn der Ordner fehlt
    # Die Gegenrichtung: Eine synchrone Sicherung (Zeitplan, Uebernahme) oder ein
    # Restore setzt server.status - beim Start des Managers wird ein liegen
    # gebliebener Wert zurueckgesetzt (init_db._normalize_runtime_states).
    if server.status == "backup_running":
        raise ValueError("Fuer diesen Server laeuft gerade eine Sicherung oder ein "
                         "Restore - bitte warten.")

    with _SCHLOSS:
        vorher = _AUFTRAEGE.get(server.id)
        if vorher is not None and vorher.aktiv:
            raise ValueError("Fuer diesen Server laeuft bereits eine Sicherung.")
        auftrag = Auftrag(kennung=uuid.uuid4().hex, server_id=server.id, user_id=user_id)
        _AUFTRAEGE[server.id] = auftrag

    faden = threading.Thread(
        target=_arbeite, args=(auftrag, scope, action, custom_name),
        name=f"backup-{server.id}", daemon=True)
    auftrag.faden = faden
    faden.start()
    return auftrag


def _arbeite(auftrag: Auftrag, scope: str, action: str, custom_name: str | None) -> None:
    # SessionLocal ERST HIER holen: die Tests laden app.db.session neu, und eine
    # Referenz von Modulebene zeigte dann auf die DB des ersten Tests.
    from app.db import session as sitzung
    from app.models.server import Server

    try:
        with sitzung.SessionLocal() as db:
            server = db.get(Server, auftrag.server_id)
            if server is None:
                raise ValueError("Server nicht mehr vorhanden.")
            backup = backup_service.create_backup(
                db, server=server, initiated_by_user_id=auftrag.user_id,
                backup_scope=scope, pre_action=action, backup_type="manual",
                custom_name=custom_name, fortschritt=auftrag, abbruch=auftrag.abbruch)
            auftrag.backup_name = backup.backup_name
            auftrag.datei(auftrag.dateien_gesamt)
            auftrag.stand = "fertig"
            auftrag.meldung = f"Backup erstellt: {backup.backup_name}"
    except backup_service.BackupAbgebrochen:
        auftrag.stand = "abgebrochen"
        auftrag.meldung = "Sicherung abgebrochen - die halbe Datei wurde entfernt."
    except Exception as exc:  # noqa: BLE001 - der Faden darf nie still sterben
        auftrag.stand = "fehler"
        auftrag.meldung = str(exc) or exc.__class__.__name__
    finally:
        auftrag.beendet = time.time()


def abbrechen(server_id: int, kennung: str | None = None) -> bool:
    """True, wenn ein laufender Auftrag den Abbruch bekommen hat."""
    with _SCHLOSS:
        auftrag = _AUFTRAEGE.get(server_id)
        if auftrag is None or not auftrag.aktiv:
            return False
        if kennung and kennung != auftrag.kennung:
            return False
        auftrag.abbruch.set()
        auftrag.abbruch_angefragt = True
        auftrag.meldung = "Abbruch angefordert - greift nach der aktuellen Datei."
        return True


def auftrag_fuer(server_id: int) -> Auftrag | None:
    """Der laufende oder ein kuerzlich beendeter Auftrag (fuer Seite und Abfrage)."""
    with _SCHLOSS:
        auftrag = _AUFTRAEGE.get(server_id)
    if auftrag is None:
        return None
    if auftrag.aktiv:
        return auftrag
    if auftrag.beendet is not None and time.time() - auftrag.beendet <= _FERTIG_SICHTBAR:
        return auftrag
    return None


def laeuft(server_id: int) -> bool:
    with _SCHLOSS:
        auftrag = _AUFTRAEGE.get(server_id)
    return auftrag is not None and auftrag.aktiv


def laufende_backup_ids() -> set[int]:
    """IDs der Sicherungen, die gerade geschrieben werden - die Aufbewahrung
    ruehrt sie nie an (zusaetzlich zur Statuspruefung). Mit den synchronen Laeufen
    (Zeitplan, Uebernahme, KI, JSON-API) aus dem Register von create_backup."""
    with _SCHLOSS:
        ids = {a.backup_id for a in _AUFTRAEGE.values()
               if a.aktiv and a.backup_id is not None}
    return ids | backup_service.schreibende_backup_ids()


def abbrechen_und_warten(server_id: int, timeout: float = 30.0) -> bool:
    """Fuer "Server loeschen": laufende Hintergrund-Sicherung abbrechen und auf
    den Faden warten, damit er die halbe ZIP und seine Zeile selbst wegraeumt,
    BEVOR Ordner und Zeilen verschwinden. True, wenn ein Lauf abgebrochen wurde.

    Greift zwischen zwei Dateien: Eine einzelne sehr grosse Datei kann laenger
    dauern als ``timeout`` - dann geht das Loeschen trotzdem weiter."""
    if not abbrechen(server_id):
        return False
    with _SCHLOSS:
        auftrag = _AUFTRAEGE.get(server_id)
    faden = auftrag.faden if auftrag is not None else None
    if faden is not None and faden is not threading.current_thread():
        faden.join(timeout)
    return True
