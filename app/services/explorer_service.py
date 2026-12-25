"""Der Datei-Explorer eines Servers: was darf wann geaendert werden, und wohin geht das Alte.

EINE REGEL FUER JEDE DATEI (``art``), solange der Server laeuft:
  * Welt und Serverprogramm - gesperrt. Der Server schreibt sie selbst.
  * Mods und Plugins - vorgemerkt. Windows haelt die Jars offen; eingesetzt wird vor dem
    naechsten Start (``setze_vorgemerktes_ein``).
  * alles andere, auch Textdateien in mods/ und plugins/ - sofort; es wirkt nach dem Neustart.
Steht der Server, geht alles sofort.

Geloeschtes und Ersetztes kommt fuer sieben Tage in den Papierkorb. Verschoben wird nie kopiert.

Hier steht keine Datenbank und kein Nutzer: ``admin`` sagt, ob ops.json, Bannlisten und das
Abschalten der Whitelist erlaubt sind (``admin_grund``). Protokoll und Neustarthinweis macht der
Router. Hochladen und ZIP: explorer_transfer_service.
"""
from __future__ import annotations

import json
import logging
import os
import re
import secrets
import shutil
import stat
import sys
import threading
import time
from collections.abc import Iterator
from dataclasses import dataclass, field
from datetime import datetime, timedelta, timezone
from pathlib import Path

from app.models.server import Server
from app.services import file_service, manager_ordner
from app.services.code_geheimnis_service import PLUGIN_DATEI, ist_geheimnisdatei
from app.services.manager_ordner import PAPIERKORB, VORGEMERKT

LOG = logging.getLogger(__name__)

PAPIERKORB_TAGE = 7
LISTE_HOECHSTENS = 500
SUCHE_SEKUNDEN = 4.0
WELT, PROGRAMM, ERWEITERUNG, DATEI = "welt", "programm", "erweiterung", "datei"
LAEUFT = frozenset({"running", "starting", "stopping", "restarting"})
ARBEITET = frozenset({"backup_running", "provisioning"})   # auch fehlende_service.bereit
_PROGRAMMORDNER = frozenset({"libraries", "versions", "bundler", ".fabric"})
# In ihnen liegen nur Dateien, deren Namen niemand sucht (r.0.0.mca) - dafuer zu Zehntausenden.
_NICHT_DURCHSUCHEN = frozenset({"region", "entities", "poi"})
_KENNUNG = re.compile(r"[0-9a-z]{6,32}")
_RESERVIERT = re.compile(r"(?i)(con|prn|aux|nul|com\d|lpt\d)(\..*)?")
_SCHLOESSER: dict[str, threading.RLock] = {}
_SCHLOESSER_SCHLOSS = threading.Lock()


def schloss(server: Server) -> threading.RLock:
    """Eine Aktion je Serverordner zur Zeit. Auch der Texteditor nimmt es (file_service)."""
    with _SCHLOESSER_SCHLOSS:
        return _SCHLOESSER.setdefault(str(server.base_path), threading.RLock())


class Gesperrt(ValueError):
    """Geht gerade nicht - der Satz sagt, was zu tun ist."""


class KeinRecht(ValueError):
    def __init__(self, grund: str, pfad: str) -> None:
        super().__init__(f"Dafür braucht es Admin-Rechte: {grund}")
        self.pfad = pfad


class Vorhanden(ValueError):
    """Am Ziel liegt schon etwas. Mit ``ersetzen`` geht es weiter."""

    def __init__(self, pfade: list[str]) -> None:
        namen = ", ".join(pfade[:3]) + (f" und {len(pfade) - 3} weitere" if len(pfade) > 3 else "")
        super().__init__(f"Gibt es schon: {namen}.")
        self.pfade = pfade


@dataclass
class Ergebnis:
    """Was aus einer Aktion wurde. ``geaendert``: gleich geschehen, ``vorgemerkt``: beim Start."""
    geaendert: list[str] = field(default_factory=list)
    vorgemerkt: list[str] = field(default_factory=list)
    papierkorb: str = ""
    # Ging nur ein Teil, steht hier, woran es lag. Ging gar nichts, kommt stattdessen der Fehler.
    fehler: str = ""


# ------------------------------------------------------------------ Zustand und Regel

def basis(server: Server) -> Path:
    return file_service._server_base_path(server)


def rel(server: Server, ziel: Path) -> str:
    return ziel.relative_to(basis(server)).as_posix()


_FREMD: dict[int, tuple[float, bool]] = {}


def laeuft(server: Server, *, gruendlich: bool = False) -> bool:
    """``gruendlich`` fragt auch nach einem Prozess, den nicht der Manager gestartet hat. Das
    liest alle Prozesse des Rechners - nur vor dem Schreiben und fuer einige Sekunden gemerkt."""
    from app.services import process_service

    if process_service.is_running(server.id) or server.status in LAEUFT:
        return True
    if not gruendlich:
        return False
    zuletzt, wert = _FREMD.get(server.id, (0.0, False))
    if time.monotonic() - zuletzt > 10 or not zuletzt:
        wert = bool(process_service.find_process_ids_for_server_path(basis(server)))
        _FREMD[server.id] = (time.monotonic(), wert)
    return wert


def beschaeftigt(server: Server) -> str:
    """Leer = der Manager arbeitet gerade nicht selbst an diesen Dateien."""
    from app.services import modpack_update_service
    from app.services.server_service import is_active_duplication_source

    if server.status == "backup_running":
        return "Gerade läuft ein Backup. Bitte warte, bis es fertig ist."
    if server.status == "provisioning":
        return "Der Server wird gerade eingerichtet. Bitte warte einen Moment."
    if is_active_duplication_source(server.id) or modpack_update_service.laeuft(server.id):
        return ("An den Dateien dieses Servers wird gerade gearbeitet. Bitte warte, bis das "
                "fertig ist.")
    return ""


_WELTNAME: dict[str, tuple[int, str]] = {}


def _weltname(base: Path) -> str:
    """level-name, gemerkt bis zur naechsten Aenderung - ein ZIP fragt tausendmal danach."""
    from app.services.transfer_service import weltname_aus_ordner

    try:
        stand = (base / "server.properties").stat().st_mtime_ns
    except OSError:
        stand = 0
    alt = _WELTNAME.get(str(base))
    if alt is None or alt[0] != stand:
        alt = _WELTNAME[str(base)] = (stand, weltname_aus_ordner(base).lower())
    return alt[1]


def _weltwurzel(base: Path, ziel: Path) -> Path | None:
    """Der Weltordner, in dem ``ziel`` liegt: einer mit level.dat oder der aus level-name."""
    teile = ziel.relative_to(base).parts
    if not teile or teile[0].lower() in ("mods", "plugins"):
        return None
    name = _weltname(base)
    if teile[0].lower() in (name, name + "_nether", name + "_the_end"):
        return base / teile[0]
    ordner = base
    for teil in teile:
        ordner = ordner / teil
        if (ordner / "level.dat").is_file():
            return ordner
    return None


def _ist_text(ziel: Path) -> bool:
    return file_service._is_text_file(ziel) and not ziel.is_dir()


def art(base: Path, ziel: Path) -> str:
    teile = ziel.relative_to(base).parts
    if not teile:
        return DATEI
    erster = teile[0].lower()
    welt = _weltwurzel(base, ziel)
    if welt is not None:
        rest = ziel.relative_to(welt).parts
        if rest and rest[0].lower() == "serverconfig":
            return DATEI          # Forge: die Einstellungen dieser Welt
        if rest and rest[0].lower() == "datapacks":
            return DATEI if _ist_text(ziel) else ERWEITERUNG
        return WELT
    if erster in ("mods", "plugins"):
        return DATEI if _ist_text(ziel) else ERWEITERUNG
    if erster in _PROGRAMMORDNER or (len(teile) == 1 and ziel.suffix.lower() == ".jar"):
        return PROGRAMM
    return DATEI


def _welt_darunter(ordner: Path, tiefe: int = 3) -> bool:
    try:
        for e in os.scandir(ordner):
            if e.name == "level.dat":
                return True
            if tiefe and e.is_dir(follow_symlinks=False) and _welt_darunter(Path(e.path), tiefe - 1):
                return True
    except OSError:
        pass
    return False


def vormerken_noetig(server: Server, ziel: Path, *, selbst: bool = False) -> bool:
    """Darf ``ziel`` jetzt geschrieben, bewegt oder geloescht werden? False = sofort, True =
    vormerken; sonst wirft es ``Gesperrt``. ``selbst``: Es fragt der Auftrag, der die Sperre
    haelt."""
    grund = "" if selbst else beschaeftigt(server)
    if grund:
        raise Gesperrt(grund)
    base = basis(server)
    was = art(base, ziel)
    if was == DATEI and not ziel.is_dir():
        return False
    if not laeuft(server, gruendlich=True):
        return False
    if was == WELT or (was == DATEI and _welt_darunter(ziel)):
        raise Gesperrt("Der Server läuft und schreibt gerade in diese Welt. Stoppe ihn, dann "
                       "geht es.")
    if was == PROGRAMM:
        raise Gesperrt("Das ist das Serverprogramm. Stoppe den Server, dann geht es.")
    return was == ERWEITERUNG


def wirkung(base: Path, ziel: Path, *, an: bool) -> str:
    """Fuer die Liste: "" (steht), "neustart", "vormerken" oder "gesperrt"."""
    from app.services.log_maske import ist_protokolldatei

    if not an or ist_protokolldatei(ziel.relative_to(base).as_posix()):
        return ""
    return {WELT: "gesperrt", PROGRAMM: "gesperrt", ERWEITERUNG: "vormerken"}.get(
        art(base, ziel), "" if ziel.is_dir() else "neustart")


def schreibbar(base: Path, ziel: Path) -> None:
    """Was auch bei stehendem Server niemand ueber den Explorer aendert. Die Leseschranke
    (Geheimnis, Managerordner) steht in file_service.resolve_server_path."""
    from app.services.modpack_update_service import ABLAGE

    teile = ziel.relative_to(base).parts
    if teile and teile[0].split(":", 1)[0].rstrip(". ").lower() == ABLAGE:
        # Der ganze Ordner: Umbenannt laege die Mitschrift eines laufenden Updates offen, und
        # der naechste Start legt zurueck, was darin steht.
        raise ValueError("Die Ablage der Modpack-Updates ist gesperrt. Herunterladen geht.")


def _bewegbar(server: Server, pfad: str) -> Path:
    """Eine vorhandene Datei oder ein Ordner, der weg oder woandershin darf."""
    base = basis(server)
    ziel = file_service.resolve_server_path(server, pfad)
    if ziel == base:
        raise ValueError("Der Hauptordner des Servers bleibt, wo er ist.")
    _darf_weg(base, ziel)
    return ziel


def _darf_weg(base: Path, ziel: Path) -> None:
    """Gilt fuer alles, was seinen Platz verliert - auch fuer das, was ersetzt wird."""
    schreibbar(base, ziel)
    geheim = base / PLUGIN_DATEI
    if ziel in geheim.parents and geheim.is_file():
        raise ValueError(f"In {ziel.name} liegt das Geheimnis der Codes. Der Ordner bleibt; "
                         "einzelne Dateien darin kannst du ändern.")


def neuer_name(name: str) -> str:
    """Ein Name, den Windows genau so anlegt. ``ops.json.`` waere sonst ops.json."""
    sauber = (name or "").strip()
    if not sauber or sauber in (".", "..") or len(sauber) > 200:
        raise ValueError("Bitte gib einen Namen ein." if not sauber else "Dieser Name geht nicht.")
    if ist_geheimnisdatei(sauber):
        raise ValueError(f"{sauber} ist gesperrt (Geheimnis der Codes).")
    if re.search(r'[<>:"/\\|?*\x00-\x1f]', sauber) or sauber.endswith((".", " ")) \
            or _RESERVIERT.fullmatch(sauber):
        raise ValueError(f"{sauber}: Diesen Namen nimmt Windows nicht. Nicht erlaubt sind "
                         '< > : " / \\ | ? * und ein Punkt am Ende.')
    return sauber


def zielpfad(server: Server, ordner: str, name: str) -> Path:
    """``name`` darf Unterordner tragen (``config/mod/a.toml``) - so kommt ein Ordner an."""
    teile = [neuer_name(t) for t in (name or "").replace("\\", "/").split("/")]
    oben = file_service.resolve_server_path(server, (ordner or ".").strip() or ".",
                                            must_exist=False)
    if oben.exists() and not oben.is_dir():
        raise ValueError("Das Ziel ist kein Ordner.")
    base = basis(server)
    roh = oben.joinpath(*teile)
    ziel = file_service.resolve_server_path(server, roh.relative_to(base).as_posix(),
                                            must_exist=False)
    schreibbar(base, ziel)
    for eltern in ziel.parents:
        if eltern == base:
            break
        if eltern.is_file():
            raise ValueError(f"{eltern.name} ist eine Datei, kein Ordner.")
    return ziel


def admin_grund(server: Server, ziel: Path, neuer_inhalt: str | None) -> str:
    """Braucht das Admin-Rechte? ``neuer_inhalt``: was danach in der Datei steht, "" = weg."""
    from app.services.process_service import datei_braucht_admin, whitelist_wird_abgeschaltet

    pfad = rel(server, ziel)
    grund = datei_braucht_admin(pfad)
    if not grund and neuer_inhalt is not None and pfad.lower() == "server.properties":
        alt = ziel.read_text(encoding="utf-8", errors="replace") if ziel.is_file() else ""
        grund = whitelist_wird_abgeschaltet(pfad, alt, neuer_inhalt)
    return grund


def pruefe_recht(server: Server, ziel: Path, neuer_inhalt: str | None, admin: bool) -> None:
    grund = "" if admin else admin_grund(server, ziel, neuer_inhalt)
    if grund:
        raise KeinRecht(grund, rel(server, ziel))


def inhalt_fuer_recht(ziel: Path, quelle: Path) -> str | None:
    """Nur server.properties wird nach ihrem Inhalt gefragt. Ein ORDNER dieses Namens nimmt der
    Datei den Platz - das ist dasselbe wie sie loeschen."""
    if ziel.name.lower() != "server.properties":
        return None
    if quelle.is_dir():
        return ""
    return quelle.read_text(encoding="utf-8", errors="replace")


# ------------------------------------------------------------------ Ordner lesen

def verborgen(base: Path, pfad: Path) -> bool:
    """Was die Liste, die Suche und jedes ZIP auslassen."""
    from app.services.datenbanksicherung_service import ORDNER_IM_ARCHIV
    from app.services.modpack_update_service import ABLAGE, LAUFEND, MANIFEST

    if ist_geheimnisdatei(pfad.name):
        return True
    if pfad.parent == base:
        return pfad.name.lower() in (ORDNER_IM_ARCHIV.lower(), MANIFEST.lower()) \
            or manager_ordner.ist_manager_ordner(pfad.name)
    return pfad.parent == base / ABLAGE and pfad == base / LAUFEND


def _ist_junction(e: os.DirEntry | Path) -> bool:
    if hasattr(e, "is_junction"):
        return e.is_junction()
    # Vor Python 3.12: das Merkmal des Dateisystems selbst.
    try:
        merkmale = os.lstat(e).st_file_attributes
    except (OSError, AttributeError):
        return False
    return bool(merkmale & stat.FILE_ATTRIBUTE_REPARSE_POINT) and not os.path.islink(e)


def _verknuepfung(e: os.DirEntry) -> bool:
    return e.is_symlink() or _ist_junction(e)


def lauf(base: Path, start: Path, *, ohne: frozenset[str] = frozenset()
         ) -> Iterator[tuple[Path, os.DirEntry]]:
    """Alles unter ``start``, ohne Verborgenes. Verknuepfungen werden nicht betreten: Sie
    koennen aus dem Serverordner hinausfuehren oder im Kreis."""
    stapel = [start]
    while stapel:
        ordner = stapel.pop()
        try:
            with os.scandir(ordner) as eintraege:
                for e in eintraege:
                    pfad = Path(e.path)
                    if verborgen(base, pfad) or _verknuepfung(e):
                        continue
                    if e.is_dir():
                        if e.name.lower() not in ohne:
                            stapel.append(pfad)
                    yield pfad, e
        except OSError:
            continue


def groesse(server: Server, pfade: list[str], sekunden: float = 4.0) -> dict[str, object]:
    """Bytes und Dateien; ``genau`` ist False, wenn die Zeit nicht reichte."""
    base, ende = basis(server), time.monotonic() + sekunden
    summe = zahl = 0
    welt = False
    for pfad in pfade:
        # Gefragt wird vor dem Loeschen: Was nicht geht, soll es vor der Rueckfrage sagen.
        ziel = _bewegbar(server, pfad)
        vormerken_noetig(server, ziel)
        if ziel.is_file():
            summe, zahl = summe + ziel.stat().st_size, zahl + 1
            continue
        welt = welt or _weltwurzel(base, ziel) == ziel or _welt_darunter(ziel)
        for _pfad, e in lauf(base, ziel):
            if time.monotonic() > ende:
                return {"bytes": summe, "dateien": zahl, "genau": False, "welt": welt}
            if e.is_file():
                summe, zahl = summe + e.stat().st_size, zahl + 1
    return {"bytes": summe, "dateien": zahl, "genau": True, "welt": welt}


def _eintrag(server: Server, base: Path, pfad: Path, e: os.DirEntry, nutzung: dict,
             wartet: dict[str, str], an: bool) -> dict[str, object]:
    ordner = e.is_dir()
    try:
        st = e.stat()
        gross, wann = (0 if ordner else st.st_size), st.st_mtime
    except OSError:
        gross, wann = 0, 0.0
    relativ = pfad.relative_to(base).as_posix()
    anzahl, zuletzt = nutzung.get(relativ, (0, None))
    return {
        "name": pfad.name, "pfad": relativ, "ordner": ordner, "groesse": gross,
        "geaendert": datetime.fromtimestamp(wann, timezone.utc) if wann else None,
        "text": not ordner and _ist_text(pfad), "zip": pfad.suffix.lower() == ".zip",
        "anzahl": anzahl, "zuletzt": zuletzt,
        "welt": ordner and _weltwurzel(base, pfad) == pfad,
        "wirkung": wirkung(base, pfad, an=an), "wartet": wartet.get(relativ, "")}


def als_eintrag(server: Server, e: dict, an: bool) -> dict[str, object]:
    """Eine Zeile aus ``file_service.liste_mit_metadaten`` (alle Textdateien) wie eine von hier."""
    base = basis(server)
    wann = float(e["geaendert"] or 0)
    return {**e, "ordner": False, "text": True, "zip": False, "welt": False, "wartet": "",
            "geaendert": datetime.fromtimestamp(wann, timezone.utc) if wann else None,
            "wirkung": wirkung(base, base / str(e["pfad"]), an=an)}


def _sortiert(eintraege: list[dict], sortierung: str, richtung: str) -> list[dict]:
    def rang(e: dict) -> tuple:
        return file_service._empfohlen_rang(str(e["pfad"]))

    schluessel = {
        "name": lambda e: (str(e["name"]).lower(),),
        "groesse": lambda e: (e["groesse"], rang(e)),
        "geaendert": lambda e: (e["geaendert"].timestamp() if e["geaendert"] else 0.0, rang(e)),
        "haeufigkeit": lambda e: (e["anzahl"], rang(e)),
        "zuletzt": lambda e: (e["zuletzt"].timestamp() if e["zuletzt"] else 0.0, rang(e)),
    }.get(sortierung, lambda e: (rang(e),))
    ab = richtung == "ab"
    # Ordner stehen immer oben; nach Groesse oder Nutzung haben sie nichts zu vergleichen.
    ordner = sorted((e for e in eintraege if e["ordner"]),
                    key=schluessel if sortierung in ("name", "geaendert") else
                    lambda e: str(e["name"]).lower(),
                    reverse=ab and sortierung in ("name", "geaendert"))
    return ordner + sorted((e for e in eintraege if not e["ordner"]), key=schluessel, reverse=ab)


def ansicht(server: Server, db, *, ordner: str = "", suche: str = "", sortierung: str | None = None,
            richtung: str | None = None) -> dict[str, object]:
    """Ein Ordner - oder, mit ``suche``, alle Dateien darunter mit passendem Namen."""
    sortierung = file_service.normalisiere_sortierung(sortierung)
    richtung = file_service.normalisiere_richtung(richtung, sortierung)
    base = basis(server)
    raus: dict[str, object] = {
        "pfad": "", "weg": [], "eintraege": [], "gesamt": 0, "gekuerzt": False, "abgebrochen": False,
        "sortierung": sortierung, "richtung": richtung, "suche": suche or "", "fehlt": False}
    if not base.is_dir():
        return raus | {"fehlt": True}
    hier = base
    if (ordner or "").strip(" ./"):
        hier = file_service.resolve_server_path(server, ordner, expect_file=False)
        raus["pfad"] = rel(server, hier)
        teile = str(raus["pfad"]).split("/")
        raus["weg"] = [{"name": t, "pfad": "/".join(teile[:i + 1])} for i, t in enumerate(teile)]
    nutzung = file_service._nutzung(db, server)
    wartet = {str(v["ziel"]): str(v["art"]) for v in vorgemerktes(server)}
    an = laeuft(server)
    eintraege: list[dict] = []
    begriff = (suche or "").strip().lower()
    if begriff:
        ende = time.monotonic() + SUCHE_SEKUNDEN
        for pfad, e in lauf(base, hier, ohne=_NICHT_DURCHSUCHEN):
            if time.monotonic() > ende:
                raus["abgebrochen"] = True
                break
            if begriff in pfad.relative_to(hier).as_posix().lower():
                eintraege.append((pfad, e))
        gefunden = [_eintrag(server, base, p, e, nutzung, wartet, an) for p, e in eintraege[:5000]]
        raus["gesamt"] = len(eintraege)
        eintraege = gefunden
    else:
        try:
            with os.scandir(hier) as inhalt:
                for e in inhalt:
                    pfad = Path(e.path)
                    if not verborgen(base, pfad) and not _verknuepfung(e):
                        eintraege.append(_eintrag(server, base, pfad, e, nutzung, wartet, an))
        except OSError as exc:
            raise ValueError("Der Ordner lässt sich gerade nicht lesen.") from exc
        raus["gesamt"] = len(eintraege)
    eintraege = _sortiert(eintraege, sortierung, richtung)
    raus["gekuerzt"] = int(raus["gesamt"]) > LISTE_HOECHSTENS
    raus["eintraege"] = eintraege[:LISTE_HOECHSTENS]
    return raus


def unterordner(server: Server, pfad: str) -> list[dict[str, str]]:
    """Fuer die Auswahl beim Verschieben."""
    base = basis(server)
    hier = base if not (pfad or "").strip(" ./") else \
        file_service.resolve_server_path(server, pfad, expect_file=False)
    with os.scandir(hier) as inhalt:
        raus = [{"name": e.name, "pfad": Path(e.path).relative_to(base).as_posix()} for e in inhalt
                if e.is_dir() and not _verknuepfung(e) and not verborgen(base, Path(e.path))]
    return sorted(raus, key=lambda o: o["name"].lower())


# ------------------------------------------------------------------ Papierkorb

def _jetzt() -> str:
    return datetime.now(timezone.utc).isoformat(timespec="seconds")


def _kennung() -> str:
    """Sortiert nach der Zeit."""
    return f"{int(time.time() * 1000):011x}{secrets.token_hex(2)}"


def _lies_zettel(ordner: Path) -> dict | None:
    try:
        daten = json.loads((ordner / "zettel.json").read_text(encoding="utf-8"))
        return daten if isinstance(daten, dict) else None
    except (OSError, ValueError):
        return None


def _schreibe_zettel(ordner: Path, daten: dict) -> None:
    halb = ordner / "zettel.neu"
    halb.write_text(json.dumps(daten, ensure_ascii=False), encoding="utf-8")
    os.replace(halb, ordner / "zettel.json")


def _faecher(server: Server, name: str) -> list[Path]:
    wurzel = basis(server) / name
    if not wurzel.is_dir():
        return []
    return sorted(p for p in wurzel.iterdir() if p.is_dir() and _KENNUNG.fullmatch(p.name))


def _fach(server: Server, name: str, kennung: str) -> Path:
    if not _KENNUNG.fullmatch(kennung or ""):
        raise ValueError("Diesen Eintrag gibt es nicht mehr.")
    fach = basis(server) / name / kennung
    if not fach.is_dir():
        raise ValueError("Diesen Eintrag gibt es nicht mehr.")
    return fach


def entferne(pfad: Path) -> None:
    """Endgueltig weg. Eine Verknuepfung wird geloest, nie verfolgt."""
    def schreibschutz(tun, wo, _fehler):
        os.chmod(wo, stat.S_IWRITE)
        tun(wo)

    if _ist_junction(pfad):
        os.rmdir(pfad)
    elif pfad.is_symlink() or pfad.is_file():
        pfad.unlink()
    elif pfad.is_dir():
        # Beide Namen meinen dasselbe; der alte faellt mit Python 3.14 weg.
        shutil.rmtree(pfad, **{"onexc" if sys.version_info >= (3, 12) else "onerror": schreibschutz})


def _umhaengen(von: Path, nach: Path) -> None:
    try:
        nach.parent.mkdir(parents=True, exist_ok=True)
    except OSError as exc:
        raise ValueError(f"Für {nach.name} lässt sich der Ordner nicht anlegen. Vielleicht ist der "
                         "Pfad zu lang für Windows.") from exc
    for versuch in range(4):
        try:
            os.rename(von, nach)
            return
        except OSError as exc:
            # Ein Virenscanner haelt eine frische Datei nur kurz fest.
            if versuch < 3 and isinstance(exc, PermissionError):
                time.sleep(0.15)
                continue
            raise Gesperrt(f"{von.name} ist gerade geöffnet und lässt sich nicht bewegen. Stoppe "
                           "den Server oder schließe das Programm, das die Datei benutzt.") from exc


class Korb:
    """Der Papierkorb-Eintrag EINER Aktion; angelegt erst, wenn wirklich etwas hineinkommt.

    ``zettel.json`` sagt wer und wann, ``pfade.jsonl`` was: eine Zeile je Pfad, geschrieben
    BEVOR die Datei umzieht. Reisst der Manager mittendrin ab, steht der Inhalt trotzdem da.
    """

    def __init__(self, server: Server, *, wer: str, ersetzt: bool = False, vorgang: str = "") -> None:
        self.base, self.wer, self.ersetzt = basis(server), wer, ersetzt
        fest = "e" + vorgang
        self.kennung, self._fest = "", fest if vorgang and _KENNUNG.fullmatch(fest) else ""

    def _fach(self, relativ: str) -> Path:
        kennung = self.kennung or self._fest or _kennung()
        fach = self.base / PAPIERKORB / kennung
        if (fach / "w" / relativ).exists():
            # Derselbe Platz zum zweiten Mal: Auch dieser Stand bleibt, in einem eigenen Eintrag.
            kennung = _kennung()
            fach = self.base / PAPIERKORB / kennung
        if not (fach / "zettel.json").is_file():
            fach.mkdir(parents=True, exist_ok=True)
            _schreibe_zettel(fach, {"wann": _jetzt(), "wer": self.wer, "ersetzt": self.ersetzt})
        self.kennung = kennung
        return fach

    @staticmethod
    def _vermerke(fach: Path, relativ: str, groesse: int) -> None:
        with (fach / "pfade.jsonl").open("a", encoding="utf-8") as f:
            f.write(json.dumps([relativ, groesse], ensure_ascii=False) + "\n")

    def nimm(self, ziel: Path, als: str = "") -> None:
        """``als``: der Pfad, unter dem es zurueckkaeme - fuer eine Datei, die noch nie dort lag."""
        relativ = als or ziel.relative_to(self.base).as_posix()
        if not als:
            _darf_weg(self.base, ziel)
        try:
            gross = ziel.stat().st_size if ziel.is_file() else sum(
                e.stat().st_size for _p, e in lauf(self.base, ziel) if e.is_file())
        except OSError:
            gross = 0
        fach = self._fach(relativ)
        self._vermerke(fach, relativ, gross)
        try:
            _umhaengen(ziel, fach / "w" / relativ)
        except ValueError:
            self._vermerke(fach, relativ, -1)
            self._raeume(fach)
            raise

    def gib(self, ziel: Path) -> None:
        """Sofort zurueck: Der Tausch ist gescheitert."""
        relativ = ziel.relative_to(self.base).as_posix()
        fach = self.base / PAPIERKORB / self.kennung
        _umhaengen(fach / "w" / relativ, ziel)
        self._vermerke(fach, relativ, -1)
        self._raeume(fach)

    def _raeume(self, fach: Path) -> None:
        if not _pfade(fach):
            _entferne_leeres(fach)
            if not fach.exists():
                self.kennung = ""


def _pfade(fach: Path) -> dict[str, int]:
    """Was der Eintrag traegt, mit Groesse. ``-1`` in einer spaeteren Zeile nimmt es heraus."""
    raus: dict[str, int] = {}
    try:
        zeilen = (fach / "pfade.jsonl").read_text(encoding="utf-8").splitlines()
    except OSError:
        return raus
    for zeile in zeilen:
        try:
            relativ, gross = json.loads(zeile)
        except (ValueError, TypeError):
            continue               # Abgerissen, waehrend sie geschrieben wurde.
        if gross == -1:
            raus.pop(relativ, None)
        else:
            raus[str(relativ)] = int(gross)
    return raus


def _entferne_leeres(fach: Path) -> None:
    """Ein Fach geht nur, wenn wirklich nichts mehr darin liegt."""
    w = fach / "w"
    if w.is_dir() and any(namen for _o, _u, namen in os.walk(w)):
        return
    entferne(fach)


def _wann(fach: Path, zettel: dict | None) -> datetime:
    try:
        return datetime.fromisoformat(str((zettel or {})["wann"]))
    except (KeyError, ValueError):
        return datetime.fromtimestamp(fach.stat().st_mtime, timezone.utc)


def papierkorb(server: Server) -> list[dict[str, object]]:
    raeume_papierkorb(server)
    raus = []
    for fach in _faecher(server, PAPIERKORB):
        z, pfade = _lies_zettel(fach), _pfade(fach)
        if not pfade:
            continue
        wann = _wann(fach, z)
        z = z or {}
        raus.append({"kennung": fach.name, "pfade": list(pfade), "wer": z.get("wer") or "",
                     "ersetzt": bool(z.get("ersetzt")), "groesse": sum(pfade.values()),
                     "wann": wann, "bis": wann + timedelta(days=PAPIERKORB_TAGE)})
    return sorted(raus, key=lambda e: e["wann"], reverse=True)


def raeume_papierkorb(server: Server, *, alles: bool = False) -> int:
    """Was aelter als sieben Tage ist, geht endgueltig. Dazu liegen gebliebene Uploads."""
    grenze, weg = datetime.now(timezone.utc) - timedelta(days=PAPIERKORB_TAGE), 0
    with schloss(server):
        for fach in _faecher(server, PAPIERKORB):
            try:
                if alles or _wann(fach, _lies_zettel(fach)) < grenze:
                    entferne(fach)
                    weg += 1
            except OSError:
                LOG.warning("Papierkorb %s nicht geraeumt", fach.name, exc_info=True)
        teile = basis(server) / manager_ordner.HOCHLADEN
        if teile.is_dir():
            for rest in teile.iterdir():
                try:
                    if time.time() - rest.stat().st_mtime > 2 * 86400:
                        entferne(rest)
                except OSError:
                    pass
    return weg


def _setze(quelle: Path, ziel: Path, korb: Korb) -> None:
    """DER EINE TAUSCH: Das Alte in den Korb, das Neue an den Platz. Geht das Zweite nicht, liegt
    das Alte wieder da - eine fehlende server.properties hiesse beim Start: ohne Whitelist."""
    alt = ziel.exists() and not (quelle.exists() and os.path.samefile(quelle, ziel))
    if alt:
        korb.nimm(ziel)
    try:
        _umhaengen(quelle, ziel)
    except Exception:
        if alt:
            korb.gib(ziel)
        raise


def leere_eintrag(server: Server, kennung: str) -> None:
    with schloss(server):
        try:
            entferne(_fach(server, PAPIERKORB, kennung))
        except OSError as exc:
            raise Gesperrt("Der Eintrag ist gerade geöffnet und bleibt noch liegen.") from exc


def hole_zurueck(server: Server, kennung: str, *, admin: bool, wer: str,
                 ersetzen: bool = False) -> Ergebnis:
    """Aus dem Papierkorb an den alten Platz. Liegt dort etwas, tauschen beide."""
    raus = Ergebnis()
    with schloss(server):
        fach = _fach(server, PAPIERKORB, kennung)
        offen, belegt = [], []
        for relativ in _pfade(fach):
            platz = fach / "w" / relativ
            if not platz.exists():
                continue
            ziel = file_service.resolve_server_path(server, relativ, must_exist=False)
            _darf_weg(basis(server), ziel)
            pruefe_recht(server, ziel, inhalt_fuer_recht(ziel, platz), admin)
            offen.append((relativ, platz, ziel, _spaeter(server, platz, ziel)))
            if _belegt(server, ziel):
                belegt.append(relativ)
        if not offen:
            raise ValueError("Dieser Eintrag lässt sich nicht lesen. Er bleibt im Ordner "
                             f"{PAPIERKORB}/{kennung} liegen, bis die sieben Tage um sind.")
        if belegt and not ersetzen and not (_lies_zettel(fach) or {}).get("ersetzt"):
            raise Vorhanden(belegt)
        korb = Korb(server, wer=wer, ersetzt=True)

        def eines(stueck: tuple) -> None:
            relativ, platz, ziel, spaeter = stueck
            if spaeter:
                merke_ablegen(server, platz, ziel, wer=wer)
                raus.vorgemerkt.append(relativ)
            else:
                _streiche_fuer(server, ziel, wer=wer)
                _setze(platz, ziel, korb)
                raus.geaendert.append(relativ)
            Korb._vermerke(fach, relativ, -1)

        _der_reihe_nach(offen, eines, raus)
        raus.papierkorb = korb.kennung
        if not raus.fehler:
            _entferne_leeres(fach)
    return raus


def _der_reihe_nach(stuecke: list, tue, raus: Ergebnis) -> None:
    """Scheitert schon das erste, kommt der Fehler. Scheitert ein spaeteres, bleibt stehen, was
    geschafft ist, und ``raus.fehler`` sagt, woran es lag."""
    for nr, stueck in enumerate(stuecke):
        try:
            tue(stueck)
        except (OSError, ValueError) as exc:
            if not nr:
                raise
            LOG.warning("Nach %s von %s abgebrochen", nr, len(stuecke), exc_info=True)
            raus.fehler = (f"{nr} von {len(stuecke)} geschafft, dann ging es nicht weiter: "
                           + (str(exc) if isinstance(exc, ValueError) else
                              "Das Laufwerk hat einen Fehler gemeldet."))
            return


def _spaeter(server: Server, quelle: Path, ziel: Path) -> bool:
    """``vormerken_noetig`` fuer ein Ziel, das es noch nicht gibt: Ob Ordner, sagt die Quelle."""
    if not laeuft(server, gruendlich=True):
        vormerken_noetig(server, ziel)
        return False
    if quelle.is_dir() and (quelle / "level.dat").is_file():
        return vormerken_noetig(server, ziel)
    if quelle.is_dir() and art(basis(server), ziel / "x.bin") == ERWEITERUNG:
        return True
    return vormerken_noetig(server, ziel)


# ------------------------------------------------------------------ Vorgemerktes

def vorgemerktes(server: Server) -> list[dict[str, object]]:
    raus = []
    for fach in _faecher(server, VORGEMERKT):
        z = _lies_zettel(fach)
        if z is not None:
            raus.append({**z, "kennung": fach.name})
    return raus


def _belegt(server: Server, ziel: Path) -> bool:
    """Liegt dort etwas - oder kommt beim naechsten Start etwas dorthin?"""
    relativ = rel(server, ziel)
    return ziel.exists() or any(v["ziel"] == relativ and v["art"] != "loeschen"
                                for v in vorgemerktes(server))


def _verwirf(server: Server, vormerkung: dict, *, wer: str) -> None:
    """Eine Vormerkung geht. Ihre hochgeladene Datei kommt in den Papierkorb."""
    fach = _fach(server, VORGEMERKT, str(vormerkung["kennung"]))
    if (fach / "inhalt").exists():
        Korb(server, wer=wer).nimm(fach / "inhalt", als=str(vormerkung["ziel"]))
    entferne(fach)


def _merke(server: Server, zettel: dict, quelle: Path | None = None) -> str:
    with schloss(server):
        alte = [v for v in vorgemerktes(server) if v["ziel"] == zettel["ziel"]
                or (zettel["art"] == "verschieben" and v.get("von") == zettel.get("von"))]
        fach = basis(server) / VORGEMERKT / _kennung()
        fach.mkdir(parents=True)
        try:
            # Erst der Zettel: Ohne ihn waere die Datei nach einem Abriss herrenlos.
            _schreibe_zettel(fach, {**zettel, "wann": _jetzt()})
            if quelle is not None:
                _umhaengen(quelle, fach / "inhalt")
        except Exception:
            entferne(fach)
            raise
        for alt in alte:
            _verwirf(server, alt, wer=str(zettel.get("wer") or ""))
    return fach.name


def merke_ablegen(server: Server, quelle: Path, ziel: Path, *, wer: str) -> str:
    return _merke(server, {"art": "ablegen", "ziel": rel(server, ziel), "wer": wer}, quelle)


def streiche(server: Server, kennung: str, *, wer: str) -> str:
    """Eine Vormerkung zuruecknehmen."""
    with schloss(server):
        fach = _fach(server, VORGEMERKT, kennung)
        zettel = {**(_lies_zettel(fach) or {"ziel": fach.name}), "kennung": kennung}
        _verwirf(server, zettel, wer=wer)
    return str(zettel["ziel"])


def _streiche_fuer(server: Server, ziel: Path, *, wer: str) -> None:
    """Wer eine Datei jetzt gleich aendert, ueberholt, was fuer sie oder darunter vorgemerkt war."""
    hier = rel(server, ziel)
    for v in vorgemerktes(server):
        for pfad in (str(v["ziel"]), str(v.get("von") or "")):
            if pfad == hier or pfad.startswith(hier + "/"):
                _verwirf(server, v, wer=wer)
                break


def setze_vorgemerktes_ein(server: Server) -> list[str]:
    """Vor dem Start, der Server steht. Rueckgabe: Zeilen fuer die Konsole. Was nicht geht,
    bleibt vorgemerkt - der Start haengt nie daran."""
    zeilen: list[str] = []
    base = basis(server)
    for v in vorgemerktes(server):
        name = str(v.get("ziel") or "?")
        try:
            fach = _fach(server, VORGEMERKT, str(v["kennung"]))
            # Noch einmal alles pruefen: Zwischen Vormerken und Start kann Zeit liegen.
            ziel = file_service.resolve_server_path(server, name, must_exist=False)
            schreibbar(base, ziel)
            if admin_grund(server, ziel, None):
                raise ValueError("nur für Admins")
            korb = Korb(server, wer=str(v.get("wer") or ""), ersetzt=v["art"] != "loeschen")
            if v["art"] == "loeschen":
                if ziel.exists():
                    korb.nimm(_bewegbar(server, name))
                zeilen.append(f"Vorgemerkt: {name} entfernt.")
            else:
                quelle = fach / "inhalt" if v["art"] == "ablegen" else \
                    file_service.resolve_server_path(server, str(v["von"]), must_exist=False)
                # Fehlt sie, ist es laengst geschehen, nur der Zettel blieb liegen. Dann darf vor
                # allem das Ziel nicht in den Papierkorb.
                if quelle.exists():
                    if v["art"] != "ablegen":
                        _bewegbar(server, str(v["von"]))
                    _setze(quelle, ziel, korb)
                    zeilen.append(f"Vorgemerkt: {name} eingesetzt.")
            entferne(fach)
        except (OSError, ValueError, KeyError) as exc:
            LOG.warning("Vorgemerktes nicht eingesetzt: %s", name, exc_info=True)
            zeilen.append(f"Vorgemerkt, aber nicht eingesetzt: {name} ({exc})")
    return zeilen


# ------------------------------------------------------------------ Aktionen

def lege_ordner_an(server: Server, ordner: str, name: str) -> str:
    ziel = zielpfad(server, ordner, name)
    if ziel.exists():
        raise ValueError(f"{ziel.name} gibt es hier schon.")
    grund = beschaeftigt(server)
    if grund:
        raise Gesperrt(grund)
    ziel.mkdir(parents=True)
    return rel(server, ziel)


def setze_ein(server: Server, quelle: Path, ziel: Path, *, admin: bool, wer: str,
              vorgang: str) -> bool:
    """``lege_ab`` fuer den Auftrag, der die Sperre haelt; gefragt wurde vorher."""
    return lege_ab(server, quelle, ziel, admin=admin, wer=wer, ersetzen=True, vorgang=vorgang,
                   selbst=True)


def lege_ab(server: Server, quelle: Path, ziel: Path, *, admin: bool, wer: str,
            ersetzen: bool = False, vorgang: str = "", selbst: bool = False) -> bool:
    """Eine fertige Datei (vom Hochladen oder aus einem ZIP) an ihren Platz. True = erst beim
    naechsten Start. ``ziel`` kommt aus ``zielpfad``."""
    pruefe_recht(server, ziel, inhalt_fuer_recht(ziel, quelle), admin)
    if ziel.is_dir():
        raise ValueError(f"{ziel.name} ist hier schon ein Ordner.")
    with schloss(server):
        spaeter = vormerken_noetig(server, ziel, selbst=selbst)
        if not ersetzen and _belegt(server, ziel):
            raise Vorhanden([rel(server, ziel)])
        if spaeter:
            merke_ablegen(server, quelle, ziel, wer=wer)
            return True
        _streiche_fuer(server, ziel, wer=wer)
        _setze(quelle, ziel, Korb(server, wer=wer, ersetzt=True, vorgang=vorgang))
    return False


def _ohne_kinder(pfade: list[Path]) -> list[Path]:
    """Was in einem ausgewaehlten Ordner liegt, geht mit ihm."""
    menge = set(pfade)
    return [p for p in dict.fromkeys(pfade) if not menge & set(p.parents)]


def loesche(server: Server, pfade: list[str], *, admin: bool, wer: str) -> Ergebnis:
    raus = Ergebnis()
    with schloss(server):
        plan = []
        for ziel in _ohne_kinder([_bewegbar(server, p) for p in pfade]):
            pruefe_recht(server, ziel, "", admin)
            plan.append((ziel, vormerken_noetig(server, ziel)))
        korb = Korb(server, wer=wer)

        def eines(stueck: tuple[Path, bool]) -> None:
            ziel, spaeter = stueck
            relativ = rel(server, ziel)
            if spaeter:
                _merke(server, {"art": "loeschen", "ziel": relativ, "wer": wer})
                raus.vorgemerkt.append(relativ)
                return
            korb.nimm(ziel)
            _streiche_fuer(server, ziel, wer=wer)
            raus.geaendert.append(relativ)

        _der_reihe_nach(plan, eines, raus)
        raus.papierkorb = korb.kennung
    return raus


def _bewege(server: Server, paare: list[tuple[Path, Path]], *, admin: bool, wer: str,
            ersetzen: bool) -> Ergebnis:
    raus, plan, belegt = Ergebnis(), [], []
    base = basis(server)

    def rechte(von: Path, nach: Path) -> None:
        pruefe_recht(server, von, "", admin)
        pruefe_recht(server, nach, inhalt_fuer_recht(nach, von), admin)

    with schloss(server):
        for von, nach in paare:
            if von in nach.parents:
                raise ValueError(f"{von.name} passt nicht in sich selbst.")
            if nach in von.parents:
                raise ValueError(f"{von.name} liegt in einem Ordner, der genauso heißt, und kann ihn "
                                 "nicht ersetzen. Benenne einen der beiden erst um.")
            rechte(von, nach)
            spaeter = vormerken_noetig(server, von)
            spaeter = _spaeter(server, von, nach) or spaeter
            nur_schreibweise = nach.exists() and os.path.samefile(von, nach)
            if not nur_schreibweise and _belegt(server, nach):
                if nach.exists():
                    _darf_weg(base, nach)
                belegt.append(rel(server, nach))
            plan.append((von, nach, spaeter))
        if belegt and not ersetzen:
            raise Vorhanden(belegt)
        korb = Korb(server, wer=wer, ersetzt=True)

        def eines(stueck: tuple[Path, Path, bool]) -> None:
            von, nach, spaeter = stueck
            alt, neu = rel(server, von), nach.relative_to(base).as_posix()
            if spaeter:
                _merke(server, {"art": "verschieben", "von": alt, "ziel": neu, "wer": wer})
                raus.vorgemerkt.append(neu)
                return
            # Noch einmal, unter dem Schloss, das auch der Editor nimmt: Seit der ersten Frage
            # kann die Datei einen anderen Inhalt haben.
            rechte(von, nach)
            _setze(von, nach, korb)
            _streiche_fuer(server, von, wer=wer)
            _streiche_fuer(server, nach, wer=wer)
            raus.geaendert += [alt, neu]

        _der_reihe_nach(plan, eines, raus)
        raus.papierkorb = korb.kennung
    return raus


def benenne_um(server: Server, pfad: str, name: str, *, admin: bool, wer: str,
               ersetzen: bool = False) -> Ergebnis:
    von = _bewegbar(server, pfad)
    nach = von.parent / neuer_name(name)
    if not (nach.exists() and os.path.samefile(von, nach)):
        nach = zielpfad(server, von.parent.relative_to(basis(server)).as_posix(), name)
    if nach.name == von.name:
        return Ergebnis()
    return _bewege(server, [(von, nach)], admin=admin, wer=wer, ersetzen=ersetzen)


def verschiebe(server: Server, pfade: list[str], ordner: str, *, admin: bool, wer: str,
               ersetzen: bool = False) -> Ergebnis:
    paare = []
    for von in _ohne_kinder([_bewegbar(server, p) for p in pfade]):
        nach = zielpfad(server, ordner, von.name)
        if nach == von:
            raise ValueError(f"{von.name} liegt schon in diesem Ordner.")
        paare.append((von, nach))
    if len({nach for _von, nach in paare}) < len(paare):
        raise ValueError("Zwei der ausgewählten Dateien heißen gleich.")
    return _bewege(server, paare, admin=admin, wer=wer, ersetzen=ersetzen)


# ------------------------------------------------------------------ Hinweis auf den Neustart

def merke_aenderung(db, server: Server, pfade: list[str]) -> None:
    """Bei laufendem Server geaendert: steht im Hinweis, bis er neu startet. Wirft nie."""
    from app.models.offene_aenderung import OffeneAenderung
    from app.services.log_maske import ist_protokolldatei

    try:
        pfade = [p for p in pfade if not ist_protokolldatei(p)][:200]
        if not pfade or not laeuft(server):
            return
        for pfad in pfade:
            db.merge(OffeneAenderung(server_id=server.id, pfad=pfad[:512],
                                     am=datetime.now(timezone.utc)))
        db.commit()
    except Exception:  # noqa: BLE001 - der Hinweis ist nie wichtiger als die Aenderung
        if db is not None:
            db.rollback()
        LOG.warning("Neustarthinweis nicht gemerkt", exc_info=True)


def neustart_getan(db, server_id: int) -> None:
    from sqlalchemy import delete

    from app.models.offene_aenderung import OffeneAenderung

    db.execute(delete(OffeneAenderung).where(OffeneAenderung.server_id == server_id))
    db.commit()


def neustart_hinweis(db, server: Server) -> dict[str, list] | None:
    """Was erst nach dem naechsten Start gilt - ``None``, wenn nichts wartet."""
    from sqlalchemy import select

    from app.models.offene_aenderung import OffeneAenderung

    if server.status != "running":
        return None
    pfade = list(db.scalars(select(OffeneAenderung.pfad).where(
        OffeneAenderung.server_id == server.id).order_by(OffeneAenderung.pfad)))
    wartet = vorgemerktes(server)
    if not pfade and not wartet:
        return None
    return {"geaendert": pfade, "vorgemerkt": wartet}


# ------------------------------------------------------------------ Jede Nacht

def raeume_alle_papierkoerbe() -> None:
    from sqlalchemy import select

    from app.db.session import SessionLocal

    with SessionLocal() as db:
        for server in db.scalars(select(Server)):
            try:
                raeume_papierkorb(server)
            except Exception:  # noqa: BLE001 - ein Server haelt die anderen nicht auf
                LOG.warning("Papierkorb von Server %s nicht geraeumt", server.id, exc_info=True)


def melde_beim_planer_an() -> None:
    from app.tasks.scheduler import get_scheduler

    get_scheduler().add_job(raeume_alle_papierkoerbe, "cron", hour=4, minute=20,
                            id="explorer-papierkorb", replace_existing=True, coalesce=True,
                            max_instances=1)
