"""Wartungspause eines Freimarken-Servers [R58, Nutzerentscheid 22.12.2026].

Nach der Eroeffnung steht in Altfurt Spielerbesitz; die Welt wird darum nicht mehr aus einer
neu gerechneten Lieferung ersetzt, sondern in einer Wartungspause von Hand bearbeitet:

1. Das Team klickt "Wartungspause beginnen" (Freimarken -> Start und Wartung). Laeuft der Server,
   warnt der Manager die Spieler (T-Vorlauf, T-1 min, T-10 s) und stoppt ihn regulaer.
2. Server aus: Spieler sehen "Wartungspause" - in der Serverliste als MOTD, beim Beitreten als
   Trennmeldung. Ohne Sleep-Modus antwortet ein eigener Faden auf Host und Port des Servers,
   mit Sleep-Modus der Sleep-Proxy (er weckt in der Wartung nie).
3. Der Manager legt eine Kopie der Live-Welt nach ``data/backups/wartung/<server>-<stempel>/``
   (der NAS-Abgleich spiegelt ``data/backups``): ``altfurt/``, ``besitz.json`` (nur Art und
   Koordinaten bzw. Haus- und Ladenkennung, nie Namen oder UUIDs) und zuletzt ``fertig.txt``
   mit dem Abdruck des Exports und ``basis: <abdruck der Live-Welt>``. Ein Mitarbeiter
   bearbeitet eine Kopie und schickt sie als Ruecklieferung nach ``<NAS>\\eingang\\wartung``.
4. Der Betreiber startet von Hand. Erst dann spielt ``vor_dem_start`` die Ruecklieferung ein
   (nur wenn sie vollstaendig ist, zur Basis passt und die Live-Welt seit dem Export
   unveraendert ist) und beendet die Wartungspause. Jeder automatische Start (Autostart,
   Sleep-Proxy, Zeitplan, Lobby, /restart) wird abgewiesen - kein automatischer Neustart, nie.

Der Zustand liegt je Server in ``<server>/freimarken-wartung.json`` und uebersteht einen
Neustart des Managers. Eingespielte und verworfene Ruecklieferungen merkt sich
``<server>/freimarken-wartung-merker.json`` - der NAS-Spiegel laesst eine eingespielte
Lieferung liegen, und sie darf nie ein zweites Mal eingespielt werden.

Alles steht in der Konsole und in ``data/logs/live-start.log``.
"""
from __future__ import annotations

import json
import os
import shutil
import socket
import time
from dataclasses import dataclass, field
from pathlib import Path
from threading import Event, RLock, Thread
from time import monotonic

from app.core.config import get_settings
from app.services import eingang_service, mc_protocol

ZUSTAND = "freimarken-wartung.json"
MERKER = "freimarken-wartung-merker.json"
EINGANG_ORDNER = "wartung"
EXPORT_ORDNER = "wartung"
WELT = "altfurt"
BESITZ = "besitz.json"
LOCK = "session.lock"
# [R59] Der Abdruck der eingespielten Ruecklieferung fuer das Plugin: Weicht er von seinem
# Stand ab, liest es die Bundschilder beim Start selbst ein (Bundeinlesung.RUECKGABE_STAND).
RUECKGABE_STAND = "plugins/Freimarken/welt-rueckgabe.txt"
SPERRE = "Wartungspause - Start nur von Hand im Manager."
VERSION_NAME = "Wartungspause"
# So lange darf der Server zum regulaeren Stopp brauchen, bevor stop_server haerter wird -
# die Welt wird gleich kopiert, sie soll vollstaendig gespeichert sein.
STOPP_FRIST = 90.0
# So lange auf Prozessende und freie session.lock warten.
FRIST_AUS = 180.0
# Phasen, in denen noch kein vollstaendiger Export liegt: kein Start, auch nicht von Hand.
PHASEN_VORBEREITUNG = ("vorbereitung", "export")
PHASEN = {
    "vorbereitung": "wird vorbereitet (Warnung und Stopp)",
    "export": "Server aus, Export der Welt laeuft",
    "bereit": "Server aus, Export liegt bereit",
    "fehler": "Server aus oder im Stopp, Export gescheitert",
}
# In diesen Zustaenden beginnt keine Wartungspause - erst muss der Vorgang durch sein.
BLOCKIERT = ("starting", "restarting", "provisioning", "backup_running")
MERKER_GRENZE = 50
_HANDSHAKE_FRIST = 5.0
_PUFFER = 8192

_LOCK = RLock()
# server_id -> Abbruch-Ereignis der laufenden Vorbereitung (Warnung, Stopp, Export).
_VORBEREITUNG: dict[int, Event] = {}
# Server, deren Ruecklieferung gerade eingespielt wird.
_EINSPIELEN: set[int] = set()
# Ruecklieferung -> (Signatur der Dateien, Ergebnis von vollstaendig): fuer die Seite.
_VOLL_ZWISCHEN: dict[str, tuple[tuple, dict | None]] = {}


class WartungFehler(Exception):
    """Der Text geht an den Nutzer und ins Protokoll."""


class _Abbruch(Exception):
    """Die Vorbereitung wurde ueber "beenden ohne Ruecklieferung" abgebrochen."""


# ------------------------------------------------------------------ Hilfen

def _stempel() -> str:
    return time.strftime("%Y%m%d-%H%M%S")


def _jetzt() -> str:
    return time.strftime("%Y-%m-%d %H:%M:%S")


def _kurz(abdruck: str | None) -> str:
    return (abdruck or "-")[:12]


def protokolliere(server, zeilen: list[str]) -> None:
    """In ``data/logs/live-start.log`` (Zeilen "Wartungspause: ...")."""
    from app.services import live_start_service

    if zeilen:
        live_start_service._protokolliere(server, ["Wartungspause: " + z for z in zeilen])


def _konsole(server, zeile: str) -> None:
    try:
        from app.services.console_service import console_service

        console_service.append_output(server.id, "[Wartung] " + zeile)
    except Exception:  # noqa: BLE001 - die Konsole ist nur Anzeige
        pass


def _melde(server, zeilen: list[str]) -> None:
    for zeile in zeilen:
        _konsole(server, zeile)
    protokolliere(server, zeilen)


def _schreibe_json(pfad: Path, daten) -> None:
    # Erst daneben, dann ersetzen: ein abgebrochener Schreibvorgang laesst keinen halben
    # Zustand zurueck, der die Startsperre unlesbar machte.
    pfad.parent.mkdir(parents=True, exist_ok=True)
    zwischen = pfad.with_name(pfad.name + ".tmp")
    zwischen.write_text(json.dumps(daten, ensure_ascii=False, indent=2) + "\n",
                        encoding="utf-8", newline="\n")
    os.replace(zwischen, pfad)


def _vorgabe(name: str) -> str:
    from app.services import betrieb_service

    return str(betrieb_service.EINSTELLUNGEN[name][1])


def texte(db) -> tuple[str, str]:
    """(MOTD, Trennmeldung) aus Freimarken -> Start und Wartung; leer oder unlesbar = Vorgabe."""
    motd = meldung = ""
    try:
        from app.services import betrieb_service

        motd = str(betrieb_service.lies(db, "wartung_motd") or "").strip()
        meldung = str(betrieb_service.lies(db, "wartung_meldung") or "").strip()
    except Exception:  # noqa: BLE001 - die Anzeige darf nie an den Einstellungen scheitern
        pass
    return motd or _vorgabe("wartung_motd"), meldung or _vorgabe("wartung_meldung")


def eingang_wartung() -> Path:
    return eingang_service.eingang_ordner() / EINGANG_ORDNER


def export_wurzel() -> Path:
    return Path(get_settings().data_dir) / "backups" / EXPORT_ORDNER


def weltordner(server) -> Path:
    """Die Live-Welt Altfurt - dieselbe Regel wie das Einspielskript der Bauseite."""
    from app.services import live_start_service

    return live_start_service._weltordner(Path(str(server.base_path)), WELT)


def _sperrdateien(server) -> list[Path]:
    welt = weltordner(server)
    # <level-name>/session.lock sperrt der laufende Server; eine in der Welt selbst auch.
    return [welt.parents[2] / LOCK, welt / LOCK]


def _lock_frei(pfad: Path) -> bool:
    """Haelt kein Prozess ``pfad`` gesperrt? Minecraft sperrt session.lock exklusiv."""
    if not pfad.is_file():
        return True
    try:
        with pfad.open("r+b") as datei:
            if os.name == "nt":
                import msvcrt

                msvcrt.locking(datei.fileno(), msvcrt.LK_NBLCK, 1)
                datei.seek(0)
                msvcrt.locking(datei.fileno(), msvcrt.LK_UNLCK, 1)
            else:
                import fcntl

                fcntl.lockf(datei, fcntl.LOCK_EX | fcntl.LOCK_NB)
                fcntl.lockf(datei, fcntl.LOCK_UN)
    except OSError:
        return False
    return True


def _hat_inhalt(ordner: Path) -> bool:
    try:
        return ordner.is_dir() and any(p.is_file() for p in ordner.rglob("*"))
    except OSError:
        return False


def _signatur(ordner: Path) -> tuple:
    werte = []
    for pfad in sorted(ordner.rglob("*")):
        if pfad.is_file():
            info = pfad.stat()
            werte.append((pfad.relative_to(ordner).as_posix(), info.st_size, info.st_mtime_ns))
    return tuple(werte)


def _vollstaendig_zwischen(ordner: Path) -> dict | None:
    """``vollstaendig`` fuer die Seite: neu gerechnet nur, wenn sich Dateien geaendert
    haben (Groesse, Zeit) - eine Welt bei jedem Seitenaufruf zu hashen waere zu teuer.
    Der Start rechnet immer neu."""
    try:
        signatur = _signatur(ordner)
    except OSError:
        return None
    schluessel = str(ordner)
    gemerkt = _VOLL_ZWISCHEN.get(schluessel)
    if gemerkt is not None and gemerkt[0] == signatur:
        return gemerkt[1]
    ergebnis = eingang_service.vollstaendig(ordner)
    _VOLL_ZWISCHEN[schluessel] = (signatur, ergebnis)
    return ergebnis


# ------------------------------------------------------------------ Zustand und Merker

def _zustand_pfad(server) -> Path:
    return Path(str(server.base_path)) / ZUSTAND


def in_wartung(server) -> bool:
    # Ohne Serverordner keine Wartungspause - die Frage steht in Start, Wecken und Lobby
    # und darf dort nie werfen.
    if not getattr(server, "base_path", None):
        return False
    try:
        return _zustand_pfad(server).is_file()
    except (OSError, TypeError, ValueError):
        return False


def lies_zustand(server) -> dict | None:
    try:
        daten = json.loads(_zustand_pfad(server).read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return None
    return daten if isinstance(daten, dict) else None


def schreibe_zustand(server, zustand: dict) -> None:
    _schreibe_json(_zustand_pfad(server), zustand)


def _loesche_zustand(server) -> None:
    try:
        _zustand_pfad(server).unlink()
    except FileNotFoundError:
        pass


def lies_merker(server) -> dict[str, list[dict]]:
    try:
        daten = json.loads((Path(str(server.base_path)) / MERKER).read_text(encoding="utf-8"))
    except (OSError, ValueError):
        daten = {}
    if not isinstance(daten, dict):
        daten = {}
    return {art: [e for e in (daten.get(art) or []) if isinstance(e, dict)]
            for art in ("eingespielt", "verworfen")}


def _gemerkt(server, art: str, abdruck: str) -> dict | None:
    for eintrag in lies_merker(server)[art]:
        if eintrag.get("abdruck") == abdruck:
            return eintrag
    return None


def _merke(server, art: str, eintrag: dict) -> None:
    merker = lies_merker(server)
    merker[art] = ([e for e in merker[art] if e.get("abdruck") != eintrag.get("abdruck")]
                   + [eintrag])[-MERKER_GRENZE:]
    _schreibe_json(Path(str(server.base_path)) / MERKER, merker)


# ------------------------------------------------------------------ Anzeige

@dataclass
class _Anzeige:
    server_id: int
    motd: str
    meldung: str
    host: str
    port: int | None
    ueber_proxy: bool
    sock: socket.socket | None = None
    halt: Event = field(default_factory=Event)
    gemeldet: bool = False


_ANZEIGEN: dict[int, _Anzeige] = {}


def _bind_host(server) -> str:
    """Wo der Server sonst lauscht: ``server-ip`` aus server.properties, sonst alle."""
    try:
        from app.services import properties_service

        eigenschaften = Path(str(server.base_path)) / "server.properties"
        wert = (properties_service.lies_wert(eigenschaften, "server-ip")
                if eigenschaften.is_file() else None)
    except Exception:  # noqa: BLE001
        wert = None
    return (wert or "").strip() or "0.0.0.0"


def anzeige_an(server, motd: str, meldung: str) -> str:
    """Spielern "Wartungspause" zeigen. Mit Sleep-Modus antwortet der Sleep-Proxy (er sitzt
    schon auf dem oeffentlichen Port), sonst ein eigener Faden auf dem Port des Servers."""
    from app.services import process_service

    with _LOCK:
        _anzeige_aus_locked(server.id)
        anzeige = _Anzeige(server_id=server.id, motd=motd, meldung=meldung,
                           host=_bind_host(server), port=getattr(server, "port", None),
                           ueber_proxy=bool(getattr(server, "sleep_enabled", False)))
        _ANZEIGEN[server.id] = anzeige
        if anzeige.ueber_proxy:
            return "Anzeige an: Der Sleep-Proxy antwortet mit der Wartungspause."
        if not anzeige.port:
            return "Keine Anzeige: Der Server hat keinen Port."
        if process_service.is_running(server.id):
            return "Anzeige folgt, sobald der Server aus ist."
        if _binde(anzeige):
            return f"Anzeige an: Port {anzeige.port} antwortet mit der Wartungspause."
        return (f"Port {anzeige.port} ist belegt - die Anzeige versucht es im Leerlauftakt "
                "erneut.")


def _binde(anzeige: _Anzeige) -> bool:
    try:
        # Bewusst OHNE SO_REUSEADDR (wie sleep_proxy_service.start_proxy): Unter Windows
        # banden wir sonst auch einen Port, auf dem noch ein Prozess lauscht.
        sock = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
        try:
            sock.bind((anzeige.host, int(anzeige.port)))
            sock.listen(32)
        except OSError:
            sock.close()
            raise
    except OSError:
        return False
    anzeige.sock = sock
    Thread(target=_annehmen, args=(anzeige, sock), daemon=True,
           name=f"wartung-anzeige-{anzeige.server_id}").start()
    return True


def _anzeige_aus_locked(server_id: int) -> None:
    anzeige = _ANZEIGEN.pop(server_id, None)
    if anzeige is None:
        return
    anzeige.halt.set()
    if anzeige.sock is not None:
        try:
            anzeige.sock.close()
        except OSError:
            pass
        anzeige.sock = None


def anzeige_aus(server_id: int) -> None:
    with _LOCK:
        _anzeige_aus_locked(server_id)


def anzeigen_alle_aus() -> None:
    with _LOCK:
        for server_id in list(_ANZEIGEN):
            _anzeige_aus_locked(server_id)


def anzeige_texte(server_id: int) -> tuple[str, str] | None:
    """(MOTD, Trennmeldung), solange fuer diesen Server die Wartungsanzeige an ist."""
    with _LOCK:
        anzeige = _ANZEIGEN.get(server_id)
        return (anzeige.motd, anzeige.meldung) if anzeige is not None else None


def meldung_fuer(server_id: int) -> str:
    texte_ = anzeige_texte(server_id)
    return texte_[1] if texte_ else _vorgabe("wartung_meldung")


def anzeigen_abgleichen() -> None:
    """Aus dem Leerlauftakt: eine Anzeige ohne Port (er war belegt) noch einmal binden.
    Unter der Sperre, damit sie nie zwischen "Wartung endet" und Serverstart bindet."""
    from app.services import process_service

    with _LOCK:
        for anzeige in list(_ANZEIGEN.values()):
            if (anzeige.ueber_proxy or anzeige.sock is not None or not anzeige.port
                    or process_service.is_running(anzeige.server_id)):
                continue
            _binde(anzeige)


def _annehmen(anzeige: _Anzeige, sock: socket.socket) -> None:
    while not anzeige.halt.is_set():
        try:
            client, _adresse = sock.accept()
        except OSError:
            break
        Thread(target=_verbindung, args=(anzeige, client), daemon=True,
               name=f"wartung-anzeige-conn-{anzeige.server_id}").start()


def _verbindung(anzeige: _Anzeige, client: socket.socket) -> None:
    try:
        client.settimeout(_HANDSHAKE_FRIST)
        puffer = bytearray()
        while True:
            try:
                stueck = client.recv(_PUFFER)
            except (socket.timeout, OSError):
                return
            if not stueck:
                return
            puffer.extend(stueck)
            try:
                handshake = mc_protocol.parse_handshake(bytes(puffer))
                break
            except mc_protocol.IncompletePacket:
                if len(puffer) > _PUFFER * 4:
                    return
            except mc_protocol.ProtocolError:
                return
        beantworte(client, bytes(puffer), handshake, anzeige.motd, anzeige.meldung)
    finally:
        try:
            client.close()
        except OSError:
            pass


def _ping_nutzlast(rest: bytearray) -> int | None:
    """Den Ping (0x01) aus den Paketen nach dem Handshake; Status-Anfragen (0x00) fallen weg."""
    while rest:
        try:
            laenge, anfang = mc_protocol.read_varint(bytes(rest), 0)
        except (mc_protocol.IncompletePacket, mc_protocol.ProtocolError):
            return None
        ende = anfang + laenge
        if ende > len(rest):
            return None
        nutzlast = mc_protocol.try_read_ping_payload(bytes(rest[:ende]))
        if nutzlast is not None:
            return nutzlast
        del rest[:ende]
    return None


def beantworte(client: socket.socket, puffer: bytes, handshake, motd: str,
               meldung: str) -> None:
    """Eine Verbindung in der Wartungspause beantworten - nie wecken, nie weiterleiten.
    Status: MOTD, Versionsname "Wartungspause", das Protokoll des Clients, 0/0 Spieler und
    Ping/Pong. Login und Transfer: die Trennmeldung. Genutzt vom eigenen Faden und vom
    Sleep-Proxy."""
    try:
        if handshake.next_state in mc_protocol.JOIN_NEXT_STATES:
            client.sendall(mc_protocol.build_login_disconnect_packet(meldung))
        elif handshake.next_state == mc_protocol.NEXT_STATE_STATUS:
            status = mc_protocol.build_status_json(
                motd=motd, version_name=VERSION_NAME,
                protocol_version=handshake.protocol_version, players_online=0,
                players_max=0)
            client.sendall(mc_protocol.build_status_response_packet(status))
            rest = bytearray(puffer[handshake.consumed:])
            client.settimeout(2.0)
            frist = monotonic() + 3.0
            while monotonic() < frist:
                nutzlast = _ping_nutzlast(rest)
                if nutzlast is not None:
                    client.sendall(mc_protocol.build_pong_packet(nutzlast))
                    break
                stueck = client.recv(_PUFFER)
                if not stueck:
                    break
                rest.extend(stueck)
        else:
            return
        # Den Client zuerst schliessen lassen: Dann bleibt TIME_WAIT bei ihm und nicht auf
        # dem Port, den der Server gleich wieder binden will.
        client.settimeout(2.0)
        while client.recv(_PUFFER):
            pass
    except (socket.timeout, OSError):
        pass


# ------------------------------------------------------------------ Besitz in Altfurt

# Nur Art und Koordinaten bzw. Kennungen - die Spalten mit Spielern (eigentuemer, besitzer,
# mieter), Namen (name, schildtext) und Waren stehen nie in der Abfrage.
_BESITZ_WELT = (
    ("parzellen", "SELECT id, art, x, z FROM parzellen", ("id", "art", "x", "z")),
    ("grundstuecke", "SELECT id, von_x, von_z, bis_x, bis_z FROM grundstuecke",
     ("id", "von_x", "von_z", "bis_x", "bis_z")),
    ("kistenshop", "SELECT schild_x, schild_y, schild_z, kiste_x, kiste_y, kiste_z "
                   "FROM kistenshop",
     ("schild_x", "schild_y", "schild_z", "kiste_x", "kiste_y", "kiste_z")),
    ("heimat_punkte", "SELECT art, x, y, z FROM heimat_punkte", ("art", "x", "y", "z")),
)
# Vertraege ohne Spalte welt: zaehlen, wenn ihre Welt laut config Altfurt ist
# (live_start_service.BAUSEITE_MIETE, eine Regel).
_BESITZ_MIETE = {"ladenmiete": ("SELECT einheit FROM ladenmiete", ("einheit",)),
                 "hausmiete": ("SELECT haus FROM hausmiete", ("haus",))}


def _wert(wert):
    if isinstance(wert, float):
        return round(wert)
    if isinstance(wert, (int, str)) or wert is None:
        return wert
    return str(wert)


def besitz_in_altfurt(server) -> dict:
    """Was in Altfurt Spielern gehoert, fuer den Mitarbeiter: nichts davon ueberbauen.
    Datenbank stumm: ``{"fehler": ...}`` - der Export geht trotzdem."""
    from app.services import freimarken_db_service, live_start_service

    werte = {"lang": live_start_service.NAMENSRAUM + ":" + WELT, "kurz": WELT}
    for nummer, alt in enumerate(live_start_service._fruehere_namen(WELT), start=1):
        werte["lang" + str(nummer)] = live_start_service.NAMENSRAUM + ":" + alt
        werte["kurz" + str(nummer)] = alt
    welten = " WHERE welt IN (" + ", ".join(":" + s for s in werte) + ")"
    ergebnis: dict = {"welt": WELT, "erstellt": _jetzt()}
    try:
        for tabelle, sql, spalten in _BESITZ_WELT:
            zeilen = freimarken_db_service.frage(server, sql + welten, werte, grenze=100_000)
            ergebnis[tabelle] = [{s: _wert(z.get(s)) for s in spalten} for z in zeilen]
        for tabelle, schluessel in live_start_service.BAUSEITE_MIETE.items():
            if not live_start_service._miete_in_bauseite(server, schluessel):
                continue
            sql, spalten = _BESITZ_MIETE[tabelle]
            zeilen = freimarken_db_service.frage(server, sql, grenze=100_000)
            ergebnis[tabelle] = [{s: _wert(z.get(s)) for s in spalten} for z in zeilen]
    except Exception as fehler:  # noqa: BLE001 - der Export haengt nicht an der Datenbank
        return {"welt": WELT, "erstellt": ergebnis["erstellt"],
                "fehler": "Datenbank antwortet nicht (" + type(fehler).__name__ + ")"}
    return ergebnis


# ------------------------------------------------------------------ Beginnen

def beginne(db, server, *, minuten: int, user_id: int | None,
            faden: bool = True) -> tuple[bool, str]:
    """Wartungspause beginnen. Der Zustand steht sofort - ab jetzt weist die Startsperre
    jeden automatischen Start ab, auch waehrend der Warnung."""
    from app.services import process_service

    if not getattr(server, "freimarken_enabled", False):
        return False, "Eine Wartungspause gibt es nur fuer Freimarken-Server."
    try:
        minuten = min(max(int(minuten), 0), 120)
    except (TypeError, ValueError):
        return False, "Vorlauf in Minuten: eine ganze Zahl zwischen 0 und 120."
    status = str(getattr(server, "status", "") or "").strip().lower()
    with _LOCK:
        if in_wartung(server) or server.id in _VORBEREITUNG:
            return False, "Fuer diesen Server laeuft schon eine Wartungspause."
        if status in BLOCKIERT:
            return False, (f"Der Server ist gerade im Zustand '{status}' - die Wartungspause "
                           "erst danach beginnen.")
        stempel = _stempel()
        schreibe_zustand(server, {"seit": _jetzt(), "stempel": stempel,
                                  "phase": "vorbereitung", "vorlauf_minuten": minuten})
        abbruch = Event()
        _VORBEREITUNG[server.id] = abbruch
    laeuft = process_service.is_running(server.id)
    text = (f"Wartungspause beginnt: Warnung an die Spieler, in {minuten} Minuten stoppt der "
            "Server, dann wird Altfurt exportiert." if laeuft
            else "Wartungspause beginnt: Der Server ist aus, Altfurt wird exportiert.")
    _melde(server, [text])
    if faden:
        Thread(target=_vorbereiten_im_faden, args=(server.id, minuten, abbruch, user_id),
               daemon=True, name=f"wartung-{server.id}").start()
    else:
        _vorbereiten(db, server, minuten=minuten, abbruch=abbruch, user_id=user_id)
    return True, text


def _warntext(sekunden: int) -> str:
    if sekunden >= 120:
        wann = f"{sekunden // 60} Minuten"
    elif sekunden >= 60:
        wann = "1 Minute"
    else:
        wann = f"{sekunden} Sekunden"
    return f"Wartungspause in {wann} - der Server stoppt dann fuer Arbeiten an Altfurt."


def _warne_und_warte(server, minuten: int, abbruch: Event) -> None:
    from app.services import process_service

    gesamt = minuten * 60
    if gesamt <= 0:
        process_service._send_server_message(
            server, "Wartungspause beginnt jetzt - der Server stoppt.")
        return
    rest = gesamt
    for punkt in sorted({p for p in (gesamt, 60, 10) if 0 < p <= gesamt}, reverse=True):
        if abbruch.wait(rest - punkt):
            raise _Abbruch()
        rest = punkt
        process_service._send_server_message(server, _warntext(punkt))
    if abbruch.wait(rest):
        raise _Abbruch()


def _warte_bis_aus(server, abbruch: Event, frist: float = FRIST_AUS) -> bool:
    from app.services import process_service

    ende = monotonic() + frist
    while True:
        if (not process_service.is_running(server.id)
                and not process_service.find_process_ids_for_server_path(server.base_path)
                and all(_lock_frei(p) for p in _sperrdateien(server))):
            return True
        if monotonic() >= ende:
            return False
        if abbruch.wait(1.0):
            raise _Abbruch()


def _setze_phase(server, abbruch: Event, **werte) -> dict:
    """Zustand fortschreiben - unter der Sperre und nur, solange nicht abgebrochen wurde
    (sonst stuende ein beendeter Zustand wieder auf)."""
    with _LOCK:
        if abbruch.is_set():
            raise _Abbruch()
        zustand = lies_zustand(server) or {}
        zustand.update(werte)
        schreibe_zustand(server, zustand)
        return zustand


def _vorbereiten_im_faden(server_id: int, minuten: int, abbruch: Event,
                          user_id: int | None) -> None:
    from app.db.session import SessionLocal
    from app.models.server import Server

    try:
        with SessionLocal() as db:
            server = db.get(Server, server_id)
            if server is not None:
                _vorbereiten(db, server, minuten=minuten, abbruch=abbruch, user_id=user_id)
    finally:
        with _LOCK:
            if _VORBEREITUNG.get(server_id) is abbruch:
                _VORBEREITUNG.pop(server_id, None)


def _vorbereiten(db, server, *, minuten: int, abbruch: Event, user_id: int | None) -> None:
    """Warnen, stoppen, warten, Anzeige an, exportieren. Wirft nie."""
    from app.services import process_service

    laeuft = gestoppt = False
    try:
        laeuft = (process_service.is_running(server.id)
                  or bool(process_service.find_process_ids_for_server_path(server.base_path)))
        if laeuft:
            _warne_und_warte(server, minuten, abbruch)
            with _LOCK:
                if abbruch.is_set():
                    raise _Abbruch()
            _, satz = process_service.stop_server(db, server, user_id,
                                                  graceful_timeout_seconds=STOPP_FRIST)
            gestoppt = True
            _melde(server, ["Server gestoppt (" + satz + ")."])
        # Die Anzeige gleich nach dem Stopp, auch wenn der Server danach nicht ganz ausgeht:
        # Sonst stuende in der Pause "Schlaeft" in der Liste. Solange der Port belegt ist,
        # bindet sie der Leerlauftakt nach.
        motd, meldung = texte(db)
        with _LOCK:
            if abbruch.is_set():
                raise _Abbruch()
            _melde(server, [anzeige_an(server, motd, meldung)])
        if not _warte_bis_aus(server, abbruch):
            raise WartungFehler("Der Server ging nicht aus oder session.lock ist noch "
                                "belegt - kein Export.")
        _setze_phase(server, abbruch, phase="export")
        # Frischer Stempel je Versuch: Ein vom Managerneustart unterbrochener Export liegt
        # halb (ohne fertig.txt) unter dem alten Namen.
        ergebnis = _exportiere(server, _stempel())
        _setze_phase(server, abbruch, phase="bereit", **ergebnis)
        _melde(server, ["Export fertig: " + ergebnis["export_anzeige"] + " (Basis "
                        + _kurz(ergebnis["basis"]) + "). Den Ordner ueber das NAS holen, "
                        "sichern, eine Kopie bearbeiten, als Ruecklieferung zurueckschicken."])
    except _Abbruch:
        if laeuft and not gestoppt:
            try:
                process_service._send_server_message(
                    server, "Die angekuendigte Wartungspause entfaellt.")
            except Exception:  # noqa: BLE001
                pass
        _melde(server, ["Vorbereitung abgebrochen."])
    except Exception as fehler:  # noqa: BLE001 - der Faden endet nie mit einem Traceback
        satz = str(fehler) if isinstance(fehler, WartungFehler) else (
            "Export gescheitert (" + type(fehler).__name__ + ").")
        try:
            _setze_phase(server, abbruch, phase="fehler", fehler=satz)
        except _Abbruch:
            pass
        except Exception:  # noqa: BLE001
            pass
        _melde(server, [satz + " Abhilfe: 'Wartungspause beenden ohne Ruecklieferung' und "
                               "neu beginnen."])
    finally:
        with _LOCK:
            if _VORBEREITUNG.get(server.id) is abbruch:
                _VORBEREITUNG.pop(server.id, None)


def _export_name(server) -> str:
    from app.services.server_service import slugify

    return slugify(str(getattr(server, "name", "") or "server"))


def _exportiere(server, stempel: str) -> dict:
    """Kopie der Live-Welt, Basis-Abdruck, besitz.json - und zuletzt die Fertig-Marke."""
    welt = weltordner(server)
    if not welt.is_dir():
        raise WartungFehler("Altfurt-Welt nicht gefunden ("
                            + welt.relative_to(Path(str(server.base_path))).as_posix()
                            + ") - kein Export.")
    ziel = export_wurzel() / (_export_name(server) + "-" + stempel)
    if ziel.exists():
        raise WartungFehler("Den Exportordner " + ziel.name + " gibt es schon - kein Export.")
    ziel.mkdir(parents=True)
    # Byte fuer Byte, session.lock eingeschlossen: dann hat die Kopie den Abdruck der Basis.
    shutil.copytree(welt, ziel / WELT)
    basis = eingang_service.ordner_abdruck(welt)
    if eingang_service.ordner_abdruck(ziel / WELT) != basis:
        raise WartungFehler("Die Kopie weicht von der Live-Welt ab - Export unbrauchbar.")
    _schreibe_json(ziel / BESITZ, besitz_in_altfurt(server))
    # Die Marke zuletzt: Der NAS-Abgleich kopiert Datei fuer Datei, erst sie sagt "fertig".
    (ziel / eingang_service.MARKE).write_text(
        eingang_service.ordner_abdruck(ziel) + "\nbasis: " + basis + "\nserver: "
        + _export_name(server) + "\nstempel: " + stempel + "\n",
        encoding="utf-8", newline="\n")
    return {"export": str(ziel), "export_anzeige": "backups/" + EXPORT_ORDNER + "/" + ziel.name,
            "basis": basis, "stempel": stempel}


# ------------------------------------------------------------------ Beenden

def beende_ohne_ruecklieferung(server) -> tuple[bool, str]:
    """Wartungspause beenden, ohne etwas einzuspielen. Eine gerade liegende Ruecklieferung
    gilt danach als verworfen. Der Server bleibt aus - gestartet wird von Hand."""
    with _LOCK:
        if server.id in _EINSPIELEN:
            return False, "Die Ruecklieferung wird gerade eingespielt - bitte warten."
        abbruch = _VORBEREITUNG.get(server.id)
        if abbruch is not None:
            abbruch.set()
        if not in_wartung(server) and abbruch is None:
            return False, "Fuer diesen Server laeuft keine Wartungspause."
        marke = eingang_service.lies_marke(eingang_wartung())
        verworfen = bool(marke and not _gemerkt(server, "eingespielt", marke["abdruck"]))
        if verworfen:
            _merke(server, "verworfen", {"abdruck": marke["abdruck"],
                                         "basis": marke.get("basis", ""), "am": _jetzt()})
        _loesche_zustand(server)
        _anzeige_aus_locked(server.id)
    text = "Wartungspause beendet ohne Ruecklieferung. Der Server bleibt aus - von Hand starten."
    if verworfen:
        text += (" Die Ruecklieferung im Eingang (" + _kurz(marke["abdruck"])
                 + ") gilt als verworfen und wird nie eingespielt.")
    _melde(server, [text])
    return True, text


def _beende(server, grund: str) -> tuple[bool, list[str], str]:
    with _LOCK:
        _loesche_zustand(server)
        _anzeige_aus_locked(server.id)
    satz = "Wartungspause endet ohne Aenderung an Altfurt (" + grund + ")."
    # Die Konsole bekommt die Zeilen von start_server - hier nur das Protokoll.
    protokolliere(server, [satz])
    return True, [satz], satz


def _absage(server, satz: str) -> tuple[bool, list[str], str]:
    protokolliere(server, ["Start abgewiesen: " + satz])
    return False, [satz], satz


# ------------------------------------------------------------------ Ruecklieferung

def _pruefe_eingang(server, zustand: dict | None, *,
                    frisch: bool) -> tuple[str, str, dict | None]:
    """(Stand, Satz) der Ruecklieferung. Eine Regel fuer Seite und Start - der Start
    rechnet frisch, die Seite nur bei geaenderten Dateien. Ohne Wartungspause wird nichts
    gehasht."""
    ordner = eingang_wartung()
    marke = eingang_service.lies_marke(ordner)
    if marke is None:
        if _hat_inhalt(ordner):
            return "kommt_an", ("Im Eingang liegen Dateien ohne Fertig-Marke - die "
                                "Ruecklieferung kommt noch an."), None
        return "keine", "Keine Ruecklieferung im Eingang (data/eingang/wartung).", None
    if zustand is not None:
        voll = (eingang_service.vollstaendig(ordner) if frisch
                else _vollstaendig_zwischen(ordner))
        if voll is None:
            return "kommt_an", ("Die Fertig-Marke ist da, der Inhalt passt noch nicht dazu - "
                                "der NAS-Abgleich kopiert noch."), marke
    eingespielt = _gemerkt(server, "eingespielt", marke["abdruck"])
    if eingespielt is not None:
        return "eingespielt", ("Die Ruecklieferung im Eingang ist schon eingespielt ("
                               + str(eingespielt.get("am", "")) + ") und wird nie ein "
                               "zweites Mal eingespielt."), marke
    verworfen = _gemerkt(server, "verworfen", marke["abdruck"])
    if verworfen is not None:
        return "verworfen", ("Die Ruecklieferung im Eingang ist verworfen ("
                             + str(verworfen.get("am", "")) + ") und wird nie eingespielt."), marke
    if zustand is None:
        return "passt_nicht", ("Im Eingang liegt eine Ruecklieferung, aber fuer diesen Server "
                               "laeuft keine Wartungspause."), marke
    if not zustand.get("basis") or marke.get("basis") != zustand.get("basis"):
        return "passt_nicht", ("Die Ruecklieferung passt nicht: Ihre Basis ("
                               + _kurz(marke.get("basis")) + ") ist nicht der Export dieser "
                               "Wartungspause (" + _kurz(zustand.get("basis")) + ")."), marke
    if not (ordner / WELT).is_dir():
        return "passt_nicht", "Die Ruecklieferung hat keinen Ordner " + WELT + "/.", marke
    return ("bereit", "Ruecklieferung bereit - sie wird beim naechsten Start von Hand "
                      "eingespielt.", marke)


def ruecklieferung_stand(server) -> dict[str, str]:
    """Fuer die Oberflaeche: keine / kommt_an / bereit / passt_nicht / eingespielt /
    verworfen."""
    zustand = lies_zustand(server) if in_wartung(server) else None
    try:
        stand, satz, _marke = _pruefe_eingang(server, zustand, frisch=False)
    except OSError as fehler:
        stand, satz = "keine", "Eingang nicht lesbar (" + type(fehler).__name__ + ")."
    return {"stand": stand, "text": satz}


def uebersicht(server) -> dict:
    """Der Kasten "Wartungspause" auf Freimarken -> Start und Wartung."""
    aktiv = in_wartung(server)
    zustand = (lies_zustand(server) or {}) if aktiv else {}
    phase = str(zustand.get("phase") or ("unlesbar" if aktiv else ""))
    export = str(zustand.get("export_anzeige") or "")
    return {"aktiv": aktiv, "phase": phase,
            "phase_text": PHASEN.get(phase, "Zustand unlesbar" if aktiv else "keine"),
            "seit": str(zustand.get("seit") or ""), "export": export,
            "fehler": str(zustand.get("fehler") or ""),
            "vorbereitung": server.id in _VORBEREITUNG,
            "einspielen": server.id in _EINSPIELEN,
            "ruecklieferung": ruecklieferung_stand(server)}


# ------------------------------------------------------------------ Vor dem Start

def vor_dem_start(server) -> tuple[bool, list[str], str]:
    """Haken in ``process_service.start_server`` fuer einen Start VON HAND in der
    Wartungspause: (darf starten, Zeilen, Satz). Spielt eine passende Ruecklieferung ein und
    beendet die Wartungspause; passt sie nicht oder kommt sie noch an, bleibt der Server aus
    und die Anzeige an."""
    zustand = lies_zustand(server)
    if zustand is None:
        return _absage(server, "Der Wartungszustand (" + ZUSTAND + ") ist unlesbar - "
                               "'Wartungspause beenden ohne Ruecklieferung', dann starten.")
    if server.id in _VORBEREITUNG or zustand.get("phase") in PHASEN_VORBEREITUNG:
        return _absage(server, "Die Wartungspause wird noch vorbereitet (Warnung, Stopp, "
                               "Export) - erst danach starten.")
    stand, satz, marke = _pruefe_eingang(server, zustand, frisch=True)
    if stand == "keine":
        return _beende(server, "keine Ruecklieferung im Eingang")
    if stand in ("eingespielt", "verworfen"):
        return _beende(server, "die Ruecklieferung im Eingang ist "
                               + ("schon eingespielt" if stand == "eingespielt" else "verworfen"))
    if stand == "kommt_an":
        return _absage(server, "Die Ruecklieferung kommt noch an - gleich noch einmal starten. "
                               "Nicht gestartet.")
    if stand == "passt_nicht":
        return _absage(server, satz + (" Nicht eingespielt, nicht gestartet. Abhilfe: die "
                                       "Ruecklieferung aus dem Export dieser Wartungspause "
                                       "neu bauen oder 'Wartungspause beenden ohne "
                                       "Ruecklieferung'."))
    welt = weltordner(server)
    if not welt.is_dir() or eingang_service.ordner_abdruck(welt) != zustand.get("basis"):
        return _absage(server, "Die Live-Welt Altfurt hat sich seit dem Export veraendert - "
                               "die Ruecklieferung wuerde das ueberschreiben. Nicht "
                               "eingespielt, nicht gestartet. Abhilfe: 'Wartungspause beenden "
                               "ohne Ruecklieferung', neu beginnen und die Arbeit auf dem "
                               "neuen Export wiederholen.")
    with _LOCK:
        if server.id in _EINSPIELEN:
            return _absage(server, "Die Ruecklieferung wird gerade eingespielt.")
        _EINSPIELEN.add(server.id)
    try:
        zeilen = _spiele_ein(server, welt, marke)
    except Exception as fehler:  # noqa: BLE001 - nie halb einspielen und trotzdem starten
        satz = str(fehler) if isinstance(fehler, WartungFehler) else (
            "Einspielen gescheitert (" + type(fehler).__name__ + ") - Live-Welt unveraendert.")
        return _absage(server, satz + " Nicht gestartet.")
    finally:
        with _LOCK:
            _EINSPIELEN.discard(server.id)
    satz = "Wartungspause beendet: Ruecklieferung eingespielt."
    protokolliere(server, [satz])
    return True, zeilen + [satz], satz


def _spiele_ein(server, welt: Path, marke: dict) -> list[str]:
    """Die gepruefte Ruecklieferung an die Stelle der Live-Welt. Erst eine eigene Kopie des
    ganzen Eingangs neben die Welt: Der NAS-Spiegel kann den Eingang jederzeit aendern, die
    Kopie nicht. Ihr Abdruck muss genau die gepruefte Marke sein - das ist die Gleichheit."""
    basis_ordner = Path(str(server.base_path))
    stempel = _stempel()
    zwischen = basis_ordner / ("altfurt-einspielen-" + stempel)
    beiseite = basis_ordner / ("altfurt-vor-wartung-" + stempel)
    try:
        shutil.copytree(eingang_wartung(), zwischen)
        kopie = eingang_service.vollstaendig(zwischen)
        if kopie is None or kopie["abdruck"] != marke["abdruck"]:
            raise WartungFehler("Die Ruecklieferung hat sich waehrend der Pruefung geaendert - "
                                "Live-Welt unveraendert, gleich noch einmal starten.")
        neu = zwischen / WELT
        # session.lock gehoert dem Server, nicht der Lieferung.
        for sperre in [p for p in neu.rglob(LOCK) if p.is_file()]:
            sperre.unlink()
        os.replace(welt, beiseite)
        try:
            os.replace(neu, welt)
        except OSError:
            os.replace(beiseite, welt)
            raise
    finally:
        shutil.rmtree(zwischen, ignore_errors=True)
    try:
        abdruck = eingang_service.ordner_abdruck(welt)
        _merke(server, "eingespielt", {"abdruck": marke["abdruck"],
                                       "basis": marke.get("basis", ""), "welt": abdruck,
                                       "am": _jetzt(), "beiseite": beiseite.name})
    except OSError as fehler:
        # Die Welt ist schon getauscht: Ein zweites Einspielen verhindert dann die Basis (die
        # Live-Welt hat sie nicht mehr) - aber die Meldung muss es sagen.
        raise WartungFehler("Ruecklieferung eingespielt (alte Welt in " + beiseite.name
                            + "), aber der Merker ist nicht geschrieben ("
                            + type(fehler).__name__ + ") - 'Wartungspause beenden ohne "
                            "Ruecklieferung', dann starten.") from fehler
    with _LOCK:
        _loesche_zustand(server)
        _anzeige_aus_locked(server.id)
    zeilen = ["Ruecklieferung " + _kurz(marke["abdruck"]) + " eingespielt (Welt "
              + _kurz(abdruck) + "); die alte Welt liegt in " + beiseite.name + "."]
    # [R59] Neue Bundschilder der bearbeiteten Welt liest das Plugin beim Start selbst ein -
    # ausgeloest durch diesen Abdruck. Scheitert das Schreiben, gilt die Ruecklieferung
    # trotzdem; dann bleibt nur der Befehl am Markt, und das muss die Zeile sagen.
    try:
        ziel = basis_ordner / RUECKGABE_STAND
        ziel.parent.mkdir(parents=True, exist_ok=True)
        ziel.write_text(marke["abdruck"] + "\n", encoding="utf-8", newline="\n")
    except OSError as fehler:
        zeilen.append("Bundschilder: " + RUECKGABE_STAND + " nicht geschrieben ("
                      + type(fehler).__name__ + ") - neue Bundschilder am Markt mit "
                      "/shop bund einlesen 64 einlesen.")
    protokolliere(server, zeilen)
    return zeilen


# ------------------------------------------------------------------ Managerstart

def anzeigen_beim_start() -> None:
    """Beim Start des Managers: Anzeigen fuer Server in Wartung wieder an; eine durch den
    Neustart unterbrochene Vorbereitung laeuft weiter (ohne neue Warnung - der Server ist
    mit dem Manager gestoppt worden). Wirft nie."""
    try:
        from sqlalchemy import select

        from app.db.session import SessionLocal
        from app.models.server import Server

        with SessionLocal() as db:
            liste = list(db.scalars(select(Server).where(
                Server.freimarken_enabled.is_(True))).all())
            motd, meldung = texte(db)
            for server in liste:
                if not in_wartung(server):
                    continue
                zustand = lies_zustand(server) or {}
                if zustand.get("phase") in PHASEN_VORBEREITUNG:
                    with _LOCK:
                        if server.id in _VORBEREITUNG:
                            continue
                        abbruch = Event()
                        _VORBEREITUNG[server.id] = abbruch
                    _melde(server, ["Vorbereitung nach dem Neustart des Managers fortgesetzt."])
                    Thread(target=_vorbereiten_im_faden, args=(server.id, 0, abbruch, None),
                           daemon=True, name=f"wartung-{server.id}").start()
                else:
                    _melde(server, [anzeige_an(server, motd, meldung)])
    except Exception:  # noqa: BLE001 - der Managerstart geht immer weiter
        pass
