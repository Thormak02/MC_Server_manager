"""Der Schutz beim Modpack-Update [Entscheid 24.12.2026].

Vorher leerte ein Update ``mods`` und ``plugins`` und entpackte das neue Pack darueber:
Skripte des alten Packs blieben liegen und liefen weiter, selbst installierte Mods waren weg,
eine mitgelieferte ``world`` oder ``server.properties`` ueberschrieb die eigene, und nach
einem Fehler mittendrin war der Server leer. Hier steht, was stattdessen gilt:

  * BESTANDSLISTE (``.modpack-manifest.json`` im Serverordner, damit sie mit Sicherung,
    Duplikat und Transfer mitgeht): jede Datei, die das Pack geschrieben hat, mit SHA-256.
    Nur was dort steht, raeumt ein Update weg. Fehlt sie (Server von frueher), wird sie aus
    dem installierten Pack nachgebaut; geht das nicht, bleibt ausserhalb von ``mods`` und
    ``plugins`` alles liegen, und fuer die Mods fragt der Manager.
  * FREIGABE: Eigene Mods und ein Versionswechsel werden vorher gezeigt. Ohne Freigabe laeuft
    kein Update; der Server startet solange mit dem bisherigen Pack.
  * SICHERUNG vor jedem Update, in vollem Umfang. Scheitert sie, gibt es kein Update.
  * GESCHUETZT: Welt, server.properties, Whitelist, Op- und Bannliste ueberschreibt ein
    Update nie (die Erstinstallation darf es - dort bringt das Pack seine Welt mit).
  * RUECKWEG: Solange ein Lauf arbeitet, liegt alles Verdraengte unter ``.modpack-ablage/_l``
    samt Mitschrift. Scheitert er, kommt der alte Stand zurueck - auch nach einem Absturz des
    Managers: Dann raeumt der naechste Start auf (``stelle_wieder_her``).
  * ABLAGE: Was nach dem Update nicht mehr gebraucht wird, liegt unter
    ``.modpack-ablage/<Zeit>`` mit einer ``liste.txt``; die letzten zwei bleiben.

``modpack_service`` ruft dieses Modul, nicht umgekehrt auf Modulebene (Importkreis).
"""
from __future__ import annotations

import bisect
import hashlib
import io
import json
import logging
import os
import re
import shutil
import stat
import threading
import zipfile
from collections.abc import Iterable
from datetime import datetime, timedelta
from pathlib import Path, PurePosixPath
from typing import Any

from sqlalchemy import delete, insert, select
from sqlalchemy.orm import Session

from app.models.installed_content import InstalledContent
from app.models.server import Server
from app.models.server_modpack_state import ServerModpackState

LOG = logging.getLogger(__name__)

MANIFEST = ".modpack-manifest.json"
ABLAGE = ".modpack-ablage"
# Kurze Namen: Darunter liegt der ganze Pfad noch einmal, und Windows endet bei 260 Zeichen.
LAUFEND = ABLAGE + "/_l"
ZURUECK = "z"
HALB = ".~halb"
ABLAGEN_BEHALTEN = 2
INHALTSORDNER = ("mods", "plugins")
KANAELE = ("release", "beta", "alpha", "all")
GESCHUETZTE_DATEIEN = frozenset({
    "server.properties", "eula.txt", "whitelist.json", "ops.json", "banned-players.json",
    "banned-ips.json", "usercache.json", "server-icon.png",
})
# Was am Server haengt und beim Wechsel der Laufzeit neu gesetzt wird.
SERVERFELDER = ("server_type", "mc_version", "loader_version", "start_mode", "start_command",
                "start_bat_path")


class ModpackWartetAufFreigabe(ValueError):
    """Das Update ist vorbereitet, aber noch nicht freigegeben."""


class ModpackZurueckgerollt(ValueError):
    """Das Update ist gescheitert; der alte Stand ist wieder da."""


# --------------------------------------------------------------- Kleinkram

_SCHLOSS = threading.Lock()
_LAEUFT: set[int] = set()


def laeuft(server_id: int) -> bool:
    """Tauscht gerade ein Lauf die Dateien dieses Servers? (Die Sicherung davor zaehlt nicht:
    ``create_backup`` fragt hier selbst nach.)"""
    with _SCHLOSS:
        return int(server_id) in _LAEUFT


class _Belegt:
    """Dieselbe Sperre wie Duplizieren und Uebernahme (server_service): Solange sie gilt,
    startet, kopiert und ersetzt niemand sonst diesen Serverordner."""

    def __init__(self, server_id: int) -> None:
        self.server_id = int(server_id)

    def __enter__(self) -> "_Belegt":
        from app.services import server_service

        if not server_service.try_lock_servers_for_file_copy([self.server_id]):
            raise ValueError("An den Dateien dieses Servers wird gerade gearbeitet - "
                             "bitte warten.")
        return self

    def tausch(self, an: bool) -> None:
        with _SCHLOSS:
            (_LAEUFT.add if an else _LAEUFT.discard)(self.server_id)

    def __exit__(self, *_: object) -> None:
        from app.services import server_service

        self.tausch(False)
        server_service.unlock_server_for_file_copy(self.server_id)


def _basis(server: Server) -> Path:
    return Path(server.base_path).expanduser().resolve()


def _rel(pfad: Path, basis: Path) -> str:
    return pfad.relative_to(basis).as_posix()


def _gleich(rel: str) -> str:
    """Vergleichsform: Windows unterscheidet Gross und klein nicht, und ``world.`` oder
    ``./world`` meinen denselben Ordner wie ``world``."""
    teile = (t.rstrip(". ") for t in rel.replace("\\", "/").lower().split("/"))
    return "/".join(t for t in teile if t)


def _schreibbar(pfad: Path) -> None:
    """Ein Schreibschutz haelt sonst auch den Rueckweg auf (WinError 5)."""
    try:
        rechte = pfad.stat().st_mode
        if not rechte & stat.S_IWRITE:
            pfad.chmod(rechte | stat.S_IWRITE)
    except OSError:
        pass


def _ersetze(quelle: Path, ziel: Path) -> None:
    if ziel.exists():
        _schreibbar(ziel)
    os.replace(quelle, ziel)


def _entferne(pfad: Path) -> None:
    if pfad.exists():
        _schreibbar(pfad)
    pfad.unlink(missing_ok=True)


def _raeume(ordner: Path) -> None:
    for pfad in _dateien(ordner):
        _schreibbar(pfad)
    shutil.rmtree(ordner, ignore_errors=True)


def _summe(pfad: Path) -> str:
    h = hashlib.sha256()
    with pfad.open("rb") as datei:
        for stueck in iter(lambda: datei.read(1 << 20), b""):
            h.update(stueck)
    return h.hexdigest()


def _dateien(ordner: Path) -> list[Path]:
    return [p for p in ordner.rglob("*") if p.is_file()] if ordner.is_dir() else []


def _neue_ablage(basis: Path) -> Path:
    """Ein Ordner, den es noch nicht gibt - zwei Laeufe in derselben Sekunde teilen keinen."""
    name = datetime.now().strftime("%Y-%m-%d_%H-%M-%S")
    ziel, nr = basis / ABLAGE / name, 2
    while ziel.exists():
        ziel, nr = basis / ABLAGE / f"{name}-{nr}", nr + 1
    return ziel


def weltordner(basis: Path) -> set[str]:
    """Ordner der obersten Ebene, die eine Welt sind - in Vergleichsform."""
    from app.services.transfer_service import weltname_aus_ordner

    namen = {"world"}
    try:
        namen.add(str(weltname_aus_ordner(basis) or "world"))
    except Exception:  # noqa: BLE001 - dann zaehlt nur, was eine level.dat traegt
        pass
    alle = {_gleich(n + endung) for n in namen for endung in ("", "_nether", "_the_end")}
    try:
        alle |= {_gleich(p.name) for p in basis.iterdir()
                 if p.is_dir() and (p / "level.dat").is_file()}
    except OSError:
        pass
    return alle


def hat_bestand(server: Server) -> bool:
    """Gibt es hier etwas zu verlieren? Dann ist es ein Update und keine Erstinstallation."""
    basis = _basis(server)
    if not basis.is_dir():
        return False
    if (basis / MANIFEST).is_file():
        return True
    if any((basis / o).is_dir() and any((basis / o).glob("*.jar")) for o in INHALTSORDNER):
        return True
    return any((p / "level.dat").is_file() for p in basis.iterdir() if p.is_dir())


# --------------------------------------------------------------- Versionswahl

def _mc_zahl(version: str | None) -> tuple[int, ...] | None:
    if not re.fullmatch(r"\d+(\.\d+)*", str(version or "").strip()):
        return None
    zahlen = [int(t) for t in str(version).strip().split(".")]
    while len(zahlen) > 1 and zahlen[-1] == 0:
        zahlen.pop()
    return tuple(zahlen)


def _passt_zur_mc(eintrag: dict, server_mc: str | None) -> bool:
    """Gleiche oder hoehere Minecraft-Version. Ein Nachzuegler fuer eine aeltere ist kein
    Update, auch wenn er spaeter erschien. Ohne Angabe zaehlt der Eintrag."""
    grenze = _mc_zahl(server_mc)
    zahlen = [z for z in (_mc_zahl(v) for v in eintrag.get("mc_versions") or []) if z]
    return grenze is None or not zahlen or max(zahlen) >= grenze


_LOADER = frozenset({"forge", "neoforge", "fabric", "quilt"})


def _passt_zum_loader(eintrag: dict, server_type: str | None) -> bool:
    """Manche Packs fuehren je Loader eine eigene Datei. Ohne Angabe zaehlt der Eintrag."""
    eigener = str(server_type or "").strip().lower()
    genannt = {str(w).strip().lower() for w in
               [*(eintrag.get("loaders") or []), *(eintrag.get("mc_versions") or [])]} & _LOADER
    return eigener not in _LOADER or not genannt or eigener in genannt


def normalisiere_kanal(kanal: str | None) -> str:
    wert = str(kanal or "").strip().lower()
    return wert if wert in KANAELE else "release"


def _im_kanal(eintrag: dict, kanal: str) -> bool:
    """"beta" schliesst Releases ein, "alpha" alles - sonst boete die Einstellung einem
    Server mit Beta das fertige Release nie an."""
    rang = {"release": 0, "beta": 1, "alpha": 2}
    eigener = rang.get(str(eintrag.get("release_channel") or "release").lower(), 2)
    return kanal == "all" or eigener <= rang[kanal]


def finde_installierte(eintraege: Iterable[dict], version_id: str | None) -> dict | None:
    """Der Eintrag der installierten Version. CurseForge fuehrt dieselbe Version doppelt:
    als Clientpaket (in der Liste) und als Serverpaket mit eigener Nummer. Installiert ist
    meist das Serverpaket - ein blosser Vergleich der Nummern meldete darum ewig ein Update."""
    gesucht = str(version_id or "").strip()
    if not gesucht:
        return None
    for eintrag in eintraege:
        if gesucht in (str(eintrag.get("id") or ""),
                       str(eintrag.get("server_pack_file_id") or "")):
            return eintrag
    return None


def ist_neuer(neueste: dict | None, eintraege: list[dict], version_id: str | None) -> bool:
    if not neueste or not str(version_id or "").strip():
        return False
    installiert = finde_installierte(eintraege, version_id)
    if installiert is not None:
        if installiert is neueste or str(installiert.get("id")) == str(neueste.get("id")):
            return False
        return str(neueste.get("date") or "") > str(installiert.get("date") or "")
    # Nicht (mehr) in der Liste: CurseForge vergibt Nummern fortlaufend. Das Serverpaket
    # entsteht nach dem Clientpaket derselben Version und vor dem der naechsten.
    alt, neu = str(version_id).strip(), str(neueste.get("id") or "").strip()
    if alt.isdigit() and neu.isdigit():
        return int(neu) > int(alt)
    return alt != neu


def auswahl(server: Server, eintraege: Iterable[dict], kanal: str | None) -> list[dict]:
    """Was die Liste und "Neueste" anbieten - EINE Regel fuer Pruefung und Update."""
    gewaehlt = normalisiere_kanal(kanal)
    treffer = [e for e in eintraege
               if not e.get("is_server_pack") and _im_kanal(e, gewaehlt)
               and _passt_zur_mc(e, server.mc_version)
               and _passt_zum_loader(e, getattr(server, "server_type", None))]
    return sorted(treffer, key=lambda e: str(e.get("date") or ""), reverse=True)


# --------------------------------------------------------------- Bestandsliste

def lies_manifest(basis: Path) -> dict[str, str] | None:
    """{Pfad: SHA-256} - oder None, wenn es keine brauchbare Liste gibt."""
    try:
        daten = json.loads((basis / MANIFEST).read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return None
    dateien = daten.get("dateien") if isinstance(daten, dict) else None
    if not isinstance(dateien, dict):
        return None
    return {str(k): str(v) for k, v in dateien.items() if _sicherer_pfad(str(k))}


def manifest_version(basis: Path) -> str | None:
    try:
        daten = json.loads((basis / MANIFEST).read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return None
    wert = daten.get("version_id") if isinstance(daten, dict) else None
    return str(wert) if wert else None


def _sicherer_pfad(rel: str) -> bool:
    """Die Liste liegt im Serverordner - dort kann sie jemand mit Dateirecht aendern."""
    pfad = PurePosixPath(rel.replace("\\", "/"))
    # Ein Teil nur aus Punkten und Leerzeichen ("..", ".. ") fuehrt hinaus oder nirgendhin.
    return bool(pfad.parts) and not pfad.is_absolute() and ":" not in rel \
        and all(teil.strip(". ") for teil in pfad.parts)


def schreibe_manifest(basis: Path, dateien: dict[str, str], *, version_id: str | None,
                      nachgebaut: bool = False) -> None:
    inhalt = {"fassung": 1, "version_id": version_id, "nachgebaut": nachgebaut,
              "geschrieben_am": datetime.now().isoformat(timespec="seconds"),
              "dateien": dict(sorted(dateien.items()))}
    # Waehrend eines Laufs in dessen Ordner: Dort raeumt der Rueckweg sie mit weg.
    neu = (basis / LAUFEND if (basis / LAUFEND).is_dir() else basis) / (MANIFEST + ".neu")
    neu.write_text(json.dumps(inhalt, ensure_ascii=False, indent=1), encoding="utf-8")
    os.replace(neu, basis / MANIFEST)


def _pack_dateien_im_archiv(snapshot, archiv: Path) -> Iterable[tuple[str, zipfile.ZipFile,
                                                                     zipfile.ZipInfo]]:
    """(Zielpfad, Archiv, Eintrag) fuer alles, was ``_apply_overrides`` schreiben wuerde."""
    from app.services import modpack_service

    with zipfile.ZipFile(archiv, "r") as zipped:
        for rel, info in modpack_service.override_ziele(snapshot, zipped):
            yield rel, zipped, info


def baue_manifest_nach(db: Session, server: Server, state: ServerModpackState | None) -> bool:
    """Fuer Server von frueher: das installierte Pack noch einmal holen und auflisten.
    Wirft nicht - False heisst: Herkunft unbekannt."""
    from app.services import modpack_service

    if state is None or not str(state.current_version_id or "").strip():
        return False
    installiert = str(state.current_version_id).strip()
    projekt = str(state.upstream_project_id or "").strip()
    token = None
    try:
        if state.source == "curseforge" and projekt.isdigit() and installiert.isdigit():
            antwort = modpack_service.create_preview(
                source="curseforge", curseforge_project_id=int(projekt),
                curseforge_file_id=int(installiert))
        elif state.source == "modrinth" and projekt:
            antwort = modpack_service.create_preview(
                source="modrinth", modrinth_reference=projekt, modrinth_version_id=installiert)
        else:
            return False
        token = antwort.token
        snapshot = modpack_service.load_preview(token)
        if str(snapshot.upstream_version_id or "") != installiert:
            # Zu einer Clientdatei gibt es inzwischen ein Serverpaket: Das ist nicht das,
            # was hier installiert ist, und eine falsche Liste waere schlimmer als keine.
            return False
        basis = _basis(server)
        dateien: dict[str, str] = {}
        for rel, zipped, info in _pack_dateien_im_archiv(
                snapshot, modpack_service._archive_file(token)):
            h = hashlib.sha256()
            with zipped.open(info, "r") as quelle:
                for stueck in iter(lambda q=quelle: q.read(1 << 20), b""):
                    h.update(stueck)
            dateien[rel] = h.hexdigest()
        dateien.update(_pack_dateien_aus_eintraegen(db, server, snapshot, basis))
        schreibe_manifest(basis, dateien, version_id=installiert, nachgebaut=True)
        return True
    except Exception as fehler:  # noqa: BLE001 - kein Netz, Datei zurueckgezogen ...
        LOG.warning("Bestandsliste für Server %s nicht nachgebaut: %s", server.id, fehler)
        return False
    finally:
        if token:
            modpack_service.discard_preview(token)


def _pack_dateien_aus_eintraegen(db: Session, server: Server, snapshot,
                                 basis: Path) -> dict[str, str]:
    """Die einzeln geladenen Mods eines Packs - ueber die Zeilen in installed_content."""
    im_pack = {(e.provider_name, str(e.project_id), str(e.version_id))
               for e in snapshot.entries if e.project_id and e.version_id}
    zeilen = list(db.scalars(select(InstalledContent)
                             .where(InstalledContent.server_id == server.id)))
    treffer = [z for z in zeilen if (z.provider_name, str(z.external_project_id),
                                     str(z.external_version_id)) in im_pack]
    zeiten = sorted(z.installed_at for z in treffer if z.installed_at is not None)
    if zeiten:
        # Abhaengigkeiten, die der Manager beim selben Lauf dazuholte, nennt das Pack nicht.
        # Sie stehen dicht neben einer Packzeile - ein Zeitraum von der ersten bis zur letzten
        # nähme auch eine eigene Mod mit, die Wochen dazwischen kam.
        nah = timedelta(seconds=30)
        for z in zeilen:
            if z in treffer or z.installed_at is None:
                continue
            stelle = bisect.bisect_left(zeiten, z.installed_at)
            if any(abs(z.installed_at - t) <= nah for t in zeiten[max(0, stelle - 1):stelle + 1]):
                treffer.append(z)
    dateien = {e.path.replace("\\", "/"): None for e in snapshot.entries
               if not (e.project_id and e.version_id) and _sicherer_pfad(e.path)}
    for z in treffer:
        dateien[("plugins/" if z.content_type == "plugin" else "mods/") + z.file_name] = None
    return {rel: _summe(basis / rel) for rel in dateien if (basis / rel).is_file()}


# --------------------------------------------------------------- Vorschau und Freigabe

_TOML_KOPF = re.compile(r"^\s*\[\[?\s*([A-Za-z0-9_.\"'-]+)\s*\]\]?")
_TOML_MODID = re.compile(r"""^\s*modId\s*=\s*["']([A-Za-z0-9_\-]+)["']""")


def _mod_kennungen(quelle) -> set[str]:
    """Die EIGENEN Kennungen eines Mod-Jars. Nicht ``modpack_router_service``: Das liest auch
    die Abhaengigkeiten mit - und jede Create-Erweiterung gaelte als "Create, schon im Pack"."""
    kennungen: set[str] = set()
    try:
        with zipfile.ZipFile(quelle) as jar:
            namen = set(jar.namelist())
            for datei in ("META-INF/neoforge.mods.toml", "META-INF/mods.toml"):
                if datei not in namen:
                    continue
                abschnitt = ""
                for zeile in jar.read(datei).decode("utf-8", "ignore").splitlines():
                    kopf = _TOML_KOPF.match(zeile)
                    if kopf:
                        abschnitt = kopf.group(1)
                    treffer = _TOML_MODID.match(zeile) if abschnitt == "mods" else None
                    if treffer:
                        kennungen.add(treffer.group(1).lower())
            for datei in ("fabric.mod.json", "quilt.mod.json"):
                if datei in namen:
                    daten = json.loads(jar.read(datei).decode("utf-8", "ignore"), strict=False)
                    quilt = daten.get("quilt_loader") if isinstance(daten, dict) else None
                    for wert in (daten.get("id") if isinstance(daten, dict) else None,
                                 quilt.get("id") if isinstance(quilt, dict) else None):
                        if wert:
                            kennungen.add(str(wert).lower())
    except Exception:  # noqa: BLE001 - ein kaputtes Jar hat keine Kennung
        pass
    return kennungen


def _kennungen_im_pack(snapshot, archiv: Path) -> set[str]:
    kennungen: set[str] = set()
    try:
        for rel, zipped, info in _pack_dateien_im_archiv(snapshot, archiv):
            if _gleich(rel).startswith("mods/") and _gleich(rel).endswith(".jar"):
                with zipped.open(info, "r") as quelle:
                    kennungen |= _mod_kennungen(io.BytesIO(quelle.read()))
    except (OSError, zipfile.BadZipFile, ValueError):
        pass
    return kennungen


def eigene_inhalte(db: Session, server: Server, snapshot, archiv: Path) -> tuple[list[dict], bool]:
    """(Jars in mods/plugins, die nicht vom installierten Pack stammen, Herkunft bekannt?)"""
    basis = _basis(server)
    manifest = lies_manifest(basis)
    vom_pack = {_gleich(rel) for rel in manifest or {}}
    zeilen = {_gleich(("plugins/" if z.content_type == "plugin" else "mods/") + z.file_name): z
              for z in db.scalars(select(InstalledContent)
                                  .where(InstalledContent.server_id == server.id))}
    projekte = {(e.provider_name, str(e.project_id)) for e in snapshot.entries if e.project_id}
    kennungen: set[str] | None = None
    liste: list[dict] = []
    for ordner in INHALTSORDNER:
        for jar in sorted((basis / ordner).glob("*.jar")) if (basis / ordner).is_dir() else []:
            rel = _rel(jar, basis)
            if _gleich(rel) in vom_pack:
                continue
            zeile = zeilen.get(_gleich(rel))
            doppelt = zeile is not None and (
                zeile.provider_name, str(zeile.external_project_id)) in projekte
            if not doppelt:
                if kennungen is None:
                    kennungen = _kennungen_im_pack(snapshot, archiv)
                doppelt = bool(kennungen & _mod_kennungen(jar))
            liste.append({"datei": rel, "name": zeile.name if zeile is not None else jar.name,
                          "im_neuen_pack": doppelt})
    return liste, manifest is not None


def versionswechsel(server: Server, snapshot) -> dict[str, str] | None:
    """Andere Minecraft-, Loader- oder Loader-Version als heute? None: nein oder unbekannt."""
    aenderung: dict[str, str] = {}
    neu_mc = str(snapshot.mc_version or "").strip()
    if neu_mc and _mc_zahl(neu_mc) != _mc_zahl(server.mc_version):
        aenderung["minecraft"] = f"{server.mc_version or 'unbekannt'} → {neu_mc}"
    neu_art = str(snapshot.loader or "").strip().lower()
    if neu_art and neu_art != str(server.server_type or "").strip().lower():
        aenderung["loader"] = f"{server.server_type or 'unbekannt'} → {neu_art}"
    neu_loader = str(snapshot.loader_version or "").strip()
    if neu_loader and neu_loader != str(server.loader_version or "").strip():
        aenderung["loader_version"] = f"{server.loader_version or 'unbekannt'} → {neu_loader}"
    return aenderung or None


def bereite_vor(db: Session, server: Server, snapshot, *, versions_name: str | None = None) -> None:
    """Nach dem Laden des neuen Packs: Was muss der Betreiber vorher wissen?"""
    from app.services import modpack_service

    snapshot.versions_name = versions_name or snapshot.versions_name
    snapshot.ist_update = hat_bestand(server)
    if snapshot.ist_update:
        if lies_manifest(_basis(server)) is None:
            baue_manifest_nach(db, server, modpack_service.get_server_modpack_state(db, server.id))
        eigene, bekannt = eigene_inhalte(db, server, snapshot,
                                         modpack_service._archive_file(snapshot.token))
        wechsel = versionswechsel(server, snapshot)
        snapshot.update_vorschau = {"eigene": eigene, "herkunft_bekannt": bekannt,
                                    "versionswechsel": wechsel}
        snapshot.freigegeben = not eigene and not wechsel
        snapshot.behalten = []
    modpack_service._write_snapshot(snapshot)


def gib_frei(db: Session, server: Server, *, behalten: Iterable[str],
             versionswechsel_ok: bool) -> None:
    from app.services import modpack_service

    pending = modpack_service.get_pending_install(db, server.id)
    if pending is None:
        raise ValueError("Es ist kein Modpack-Update vorgemerkt.")
    snapshot = modpack_service.load_preview(pending.preview_token)
    if snapshot.update_vorschau is None:
        bereite_vor(db, server, snapshot)
    vorschau = snapshot.update_vorschau or {}
    if vorschau.get("versionswechsel") and not versionswechsel_ok:
        raise ValueError("Bitte den Versionswechsel bestätigen.")
    bekannt = {str(e["datei"]) for e in vorschau.get("eigene") or []}
    gewaehlt = [str(d) for d in behalten]
    fremd = [d for d in gewaehlt if d not in bekannt]
    if fremd:
        raise ValueError("Nicht in der Liste der eigenen Mods: " + ", ".join(fremd[:3]))
    snapshot.behalten = gewaehlt
    snapshot.freigegeben = True
    modpack_service._write_snapshot(snapshot)


# --------------------------------------------------------------- Ein Lauf mit Rueckweg

class Lauf:
    """Alles, was ein Update verdraengt, liegt bis zum Schluss unter ``_l/z``.

    ``neu.txt`` nennt jede Datei, die vorher nicht da war - VOR dem Schreiben eingetragen,
    damit auch ein Absturz dazwischen aufzuraeumen ist. Was ``content_service`` direkt in
    mods/plugins legt, steht dort nicht; dafuer kennt ``stand.json`` den Bestand von vorher.
    """

    def __init__(self, basis: Path, *, ist_update: bool) -> None:
        self.basis = basis
        self.ordner = basis / LAUFEND
        self.ist_update = ist_update
        self.welten = weltordner(basis) if ist_update else set()
        self.geschrieben: dict[str, str] = {}
        self.uebersprungen: list[str] = []
        self.vorher: set[str] = set()       # was vor dem Lauf in mods/plugins lag
        self.neu: set[str] = set()          # was dieser Lauf neu angelegt hat

    # --- Anfang

    @classmethod
    def beginne(cls, db: Session, server: Server, *, ist_update: bool) -> "Lauf":
        lauf = cls(_basis(server), ist_update=ist_update)
        _raeume(lauf.ordner)
        (lauf.ordner / ZURUECK).mkdir(parents=True)
        zeilen = [{s.name: getattr(z, s.key) for s in InstalledContent.__table__.columns}
                  for z in db.scalars(select(InstalledContent)
                                      .where(InstalledContent.server_id == server.id))]
        vorher = [_rel(p, lauf.basis) for o in INHALTSORDNER for p in _dateien(lauf.basis / o)]
        lauf.vorher = {_gleich(r) for r in vorher}
        lauf._stand({"stand": "laeuft", "vorher": vorher, "zeilen": zeilen,
                     "basis": str(lauf.basis),
                     "server": {f: getattr(server, f) for f in SERVERFELDER}})
        return lauf

    def _stand(self, daten: dict[str, Any]) -> None:
        _schreibe_stand(self.ordner, daten)

    # --- Waehrend des Laufs

    def geschuetzt(self, rel: str) -> bool:
        if not self.ist_update:
            return False
        teile = _gleich(rel).split("/")
        if teile[0] in self.welten and len(teile) > 1:
            return True
        ziel = self.basis / rel
        if len(teile) == 1 and teile[0] in GESCHUETZTE_DATEIEN and ziel.exists():
            return True
        # Wer eine Einstellung schreibgeschuetzt hat, will sie genau so behalten.
        return teile[0] not in INHALTSORDNER and ziel.is_file() \
            and not ziel.stat().st_mode & stat.S_IWRITE

    def sichere(self, rel: str, *, verschieben: bool) -> None:
        """Die vorhandene Datei zuruecklegen. Der erste Stand zaehlt, spaetere nicht."""
        quelle, ziel = self.basis / rel, self.ordner / ZURUECK / rel
        if not quelle.is_file():
            return
        if ziel.exists():
            if verschieben:
                _entferne(quelle)
            return
        ziel.parent.mkdir(parents=True, exist_ok=True)
        if verschieben:
            _ersetze(quelle, ziel)
        else:
            halb = ziel.with_name(ziel.name + HALB)
            shutil.copy2(quelle, halb)
            os.replace(halb, ziel)

    def vor_schreiben(self, rel: str) -> bool:
        """Haken fuer ``execute_preview``. False: Diese Datei bleibt, wie sie ist."""
        if self.geschuetzt(rel):
            self.uebersprungen.append(rel)
            return False
        schluessel = _gleich(rel)
        eben_erst = schluessel in self.neu or (
            schluessel.split("/")[0] in INHALTSORDNER and schluessel not in self.vorher)
        if (self.basis / rel).exists() and not eben_erst:
            self.sichere(rel, verschieben=False)
            _schreibbar(self.basis / rel)
        elif not (self.ordner / ZURUECK / rel).exists():
            # Auch zum zweiten Mal: Bringt ein Pack dieselbe Datei doppelt mit, ist die erste
            # Fassung kein alter Stand und gehoert nicht zurueckgelegt.
            self.merke_neu(rel)
        return True

    def merke_neu(self, rel: str) -> None:
        if _gleich(rel) in self.neu:
            return
        with (self.ordner / "neu.txt").open("a", encoding="utf-8") as datei:
            datei.write(rel + "\n")
        self.neu.add(_gleich(rel))

    def nach_schreiben(self, rel: str) -> None:
        self.geschrieben[rel] = _summe(self.basis / rel)

    def raeume_inhalte(self, db: Session, server: Server, alt: dict[str, str],
                       behalten: Iterable[str]) -> None:
        """mods/plugins: weg mit den Jars des alten Packs und mit eigenen, die nicht bleiben
        sollen. Daten der Plugins (plugins/<Name>/...) sind keine Jars und bleiben."""
        bleibt = {_gleich(d) for d in behalten}
        vom_pack = {_gleich(rel) for rel in alt}
        for ordner in INHALTSORDNER:
            wurzel = self.basis / ordner
            for pfad in _dateien(wurzel):
                rel = _rel(pfad, self.basis)
                schluessel = _gleich(rel)
                if schluessel in bleibt:
                    # Nur eine Kopie: Bringt das Pack dieselbe Mod mit, ersetzt es sie.
                    self.sichere(rel, verschieben=False)
                elif schluessel in vom_pack or schluessel.count("/") == 1 \
                        and schluessel.endswith(".jar"):
                    self.sichere(rel, verschieben=True)
                elif "/_disabled_client_only/" in schluessel \
                        and f"{ordner}/{_gleich(pfad.name)}" in vom_pack:
                    self.sichere(rel, verschieben=True)
        for zeile in list(db.scalars(select(InstalledContent)
                                     .where(InstalledContent.server_id == server.id))):
            ordner = "plugins" if zeile.content_type == "plugin" else "mods"
            if zeile.content_type in {"mod", "plugin"} \
                    and _gleich(f"{ordner}/{zeile.file_name}") not in bleibt:
                db.delete(zeile)
        db.commit()

    def raeume_reste(self, alt: dict[str, str], startdatei: str | None,
                     laufzeit_bleibt: bool) -> None:
        """Ausserhalb von mods/plugins: was das alte Pack brachte und das neue nicht mehr.
        Ohne Versionswechsel bleibt die Laufzeit liegen (Startskripte, Jars, libraries): Das
        alte Startskript laedt sie noch, auch wenn das neue Pack sie nicht mehr mitbringt."""
        neu = {_gleich(rel) for rel in self.geschrieben}
        start = _gleich(startdatei or "")
        for rel in alt:
            schluessel = _gleich(rel)
            if schluessel in neu or schluessel.split("/")[0] in INHALTSORDNER \
                    or self.geschuetzt(rel) or schluessel == start \
                    or schluessel in GESCHUETZTE_DATEIEN:
                continue
            if laufzeit_bleibt and (schluessel.startswith("libraries/") or (
                    "/" not in schluessel and schluessel.endswith((".jar", ".bat", ".sh")))):
                continue
            self.sichere(rel, verschieben=True)

    def pack_dateien(self, behalten: Iterable[str]) -> dict[str, str]:
        """Die neue Bestandsliste: Geschriebenes plus alles Neue in mods/plugins."""
        dateien = dict(self.geschrieben)
        bleibt = {_gleich(d) for d in behalten}
        for ordner in INHALTSORDNER:
            for pfad in _dateien(self.basis / ordner):
                rel = _rel(pfad, self.basis)
                if rel in dateien:
                    continue
                verdraengt = self.ordner / ZURUECK / rel
                if _gleich(rel) in bleibt:
                    # Eine eigene Mod bleibt eigen - ausser das Pack hat sie ersetzt.
                    neu = verdraengt.is_file() and _summe(verdraengt) != _summe(pfad)
                else:
                    neu = verdraengt.exists() or _gleich(rel) not in self.vorher
                if neu:
                    dateien[rel] = _summe(pfad)
        return dateien

    # --- Ende

    def fertig(self) -> None:
        """Ab hier gilt das Update; ein Absturz danach rollt nichts mehr zurueck."""
        self._stand({"stand": "fertig"})

    def lege_ab(self, alt: dict[str, str], neu: dict[str, str]) -> dict[str, Any]:
        """Verdraengtes in die Ablage oder weg. Behalten wird, was sonst verloren waere."""
        alt_nach = {_gleich(k): v for k, v in alt.items()}
        neu_nach = {_gleich(k) for k in neu}
        ziel = _neue_ablage(self.basis)
        geaendert: list[str] = []
        entfallen: list[str] = []
        wurzel = self.ordner / ZURUECK
        for pfad in _dateien(wurzel):
            rel = _rel(pfad, wurzel)
            if rel == MANIFEST:
                continue
            schluessel = _gleich(rel)
            steht = self.basis / rel
            summe = _summe(pfad)
            if steht.is_file() and _summe(steht) == summe:
                continue
            unveraendert = alt_nach.get(schluessel) == summe
            if unveraendert and schluessel in neu_nach:
                continue        # Dieselbe Packdatei in neuer Fassung - nichts Eigenes verloren.
            (entfallen if unveraendert else geaendert).append(rel)
            ablage = ziel / rel
            ablage.parent.mkdir(parents=True, exist_ok=True)
            _ersetze(pfad, ablage)
        if geaendert or entfallen:
            zeilen = ["Ablage eines Modpack-Updates. Nichts hier wird vom Server geladen.", "",
                      "Von dir oder vom Server geändert, im Weg oder nicht mehr im Pack:",
                      *("  " + r for r in sorted(geaendert)), "",
                      "Vom alten Pack, im neuen nicht mehr enthalten:",
                      *("  " + r for r in sorted(entfallen)), ""]
            (ziel / "liste.txt").write_text("\n".join(zeilen), encoding="utf-8")
        _raeume(self.ordner)
        self._begrenze_ablagen()
        return {"ordner": _rel(ziel, self.basis) if geaendert or entfallen else None,
                "geaendert": sorted(geaendert), "entfallen": sorted(entfallen)}

    def _begrenze_ablagen(self) -> None:
        try:
            alle = sorted(p for p in (self.basis / ABLAGE).iterdir()
                          if p.is_dir() and re.fullmatch(r"\d{4}-\d\d-\d\d_\d\d-\d\d-\d\d(-\d+)?", p.name))
        except OSError:
            return
        for alt in alle[:-ABLAGEN_BEHALTEN]:
            _raeume(alt)


def _schreibe_stand(ordner: Path, daten: dict[str, Any]) -> None:
    neu = ordner / "stand.neu"
    neu.write_text(json.dumps(daten, ensure_ascii=False, default=str), encoding="utf-8")
    with neu.open("rb+") as datei:
        os.fsync(datei.fileno())      # Nach einem Stromausfall haengt alles an dieser Datei.
    _ersetze(neu, ordner / "stand.json")


def stelle_wieder_her(db: Session, server: Server, *, spaet: bool = False) -> bool:
    """Einen gescheiterten oder abgerissenen Lauf zuruecknehmen. True: Es gab etwas zu tun.

    ``spaet``: nicht im selben Atemzug, sondern nach einem Absturz. Dann kann in mods/plugins
    inzwischen etwas von Hand dazugekommen sein - es kommt in die Ablage, nicht weg.

    Wiederholbar: Bricht auch das hier ab, macht der naechste Aufruf weiter. Fertig ist es
    erst, wenn ``stand.json`` das sagt - bleibt der Ordner danach liegen, laeuft nichts doppelt.
    """
    basis = _basis(server)
    ordner = basis / LAUFEND
    if not ordner.is_dir():
        return False
    zurueck = ordner / ZURUECK
    try:
        stand = json.loads((ordner / "stand.json").read_text(encoding="utf-8"))
        zustand = str(stand["stand"])
    except FileNotFoundError:
        stand, zustand = {}, "vor dem Anfang"       # nichts angefasst: stand.json kommt zuerst
    except (OSError, ValueError, KeyError, TypeError) as fehler:
        raise ValueError(f"Mitschrift eines abgebrochenen Modpack-Updates unlesbar "
                         f"({LAUFEND}/stand.json): {fehler}. Bitte die Sicherung davor "
                         "einspielen.") from fehler
    if zustand != "laeuft":
        # Ein Rest unter z/ waere verdraengtes Gut eines fertigen Laufs - in die Ablage damit.
        if zustand == "fertig" and _dateien(zurueck):
            os.replace(zurueck, _neue_ablage(basis))
        _raeume(ordner)
        return False

    vorher = {_gleich(r) for r in stand.get("vorher") or []}
    try:
        neue = (ordner / "neu.txt").read_text(encoding="utf-8").splitlines()
    except OSError:
        neue = []
    for rel in neue:
        if rel and _sicherer_pfad(rel):
            _entferne(basis / rel)
    ablage: Path | None = None
    for name in INHALTSORDNER:
        for pfad in _dateien(basis / name):
            rel = _rel(pfad, basis)
            if _gleich(rel) in vorher:
                continue
            if not spaet:
                _entferne(pfad)
                continue
            ablage = ablage or _neue_ablage(basis)
            (ablage / rel).parent.mkdir(parents=True, exist_ok=True)
            _ersetze(pfad, ablage / rel)
    for pfad in _dateien(zurueck):
        if pfad.name.endswith(HALB):
            continue            # halbe Kopie: Das Original liegt unberuehrt an seinem Platz.
        ziel = basis / _rel(pfad, zurueck)
        ziel.parent.mkdir(parents=True, exist_ok=True)
        _ersetze(pfad, ziel)

    db.execute(delete(InstalledContent).where(InstalledContent.server_id == server.id))
    zeilen = []
    for zeile in stand.get("zeilen") or []:
        roh = zeile.get("installed_at")
        # Ohne alte Nummer und immer fuer DIESEN Server: Ein Duplikat bringt die Mitschrift
        # seines Vorbilds mit.
        zeilen.append({**{k: v for k, v in zeile.items() if k != "id"}, "server_id": server.id,
                       "installed_at": datetime.fromisoformat(roh) if roh else datetime.now()})
    if zeilen:
        db.execute(insert(InstalledContent.__table__), zeilen)
    alte_basis = str(stand.get("basis") or "")
    if alte_basis == str(basis):
        for feld, wert in (stand.get("server") or {}).items():
            if feld in SERVERFELDER:
                setattr(server, feld, wert)
    db.add(server)
    db.commit()
    db.expire_all()
    _schreibe_stand(ordner, {"stand": "zurueckgenommen"})
    _raeume(ordner)
    return True


def raeume_vor_dem_start(db: Session, server: Server) -> bool:
    """Fuer den Serverstart, die Sicherung und das Duplizieren: erst einen Abriss zuruecknehmen."""
    if not (_basis(server) / LAUFEND).is_dir():
        return False
    with _Belegt(server.id):
        return stelle_wieder_her(db, server, spaet=True)


def raeume_beim_managerstart() -> None:
    """Abgerissene Laeufe sofort zuruecknehmen, nicht erst beim naechsten Serverstart."""
    from app.db.session import SessionLocal
    from app.services import process_service

    with SessionLocal() as db:
        for server in list(db.scalars(select(Server))):
            try:
                if not (_basis(server) / LAUFEND).is_dir():
                    continue
                if process_service.is_running(server.id) \
                        or process_service.find_process_ids_for_server_path(_basis(server)):
                    continue
                if raeume_vor_dem_start(db, server):
                    LOG.warning("Abgebrochenes Modpack-Update auf %s zurückgenommen.", server.name)
            except Exception:  # noqa: BLE001 - der naechste Serverstart versucht es wieder
                db.rollback()
                LOG.exception("Modpack-Update auf Server %s nicht zurückgenommen", server.id)


def _wechsle_laufzeit(server: Server, lauf: Lauf) -> list[str]:
    """Neue Minecraft- oder Loader-Version (steht schon am Server): Installer holen, alte
    Startdatei beiseite - der naechste Start installiert den Loader dann neu
    (process_service)."""
    from app.services.provisioning_service import ProvisioningService

    for pfad in [p for p in lauf.basis.iterdir() if p.is_file()]:
        rel = pfad.name
        if rel not in lauf.geschrieben and _gleich(rel).endswith((".jar", ".bat", ".sh")):
            lauf.sichere(rel, verschieben=_gleich(rel) in {"run.bat", "run.sh"})
    vorher = {p.name for p in lauf.basis.iterdir() if p.is_file()}
    try:
        return list(ProvisioningService().reprovision_existing_server(
            server, mc_version=server.mc_version, loader_version=server.loader_version))
    finally:
        for p in lauf.basis.iterdir():
            if p.is_file() and p.name not in vorher \
                    and not (lauf.ordner / ZURUECK / p.name).exists():
                lauf.merke_neu(p.name)


def _satz(vorne: str, namen: list[str]) -> str:
    rest = f" und {len(namen) - 6} weitere" if len(namen) > 6 else ""
    return vorne + ", ".join(namen[:6]) + rest + "."


def _frisch_geprueft(db: Session, server: Server, snapshot) -> None:
    """Zwischen Freigabe und Lauf koennen Tage liegen. Was seither dazukam, war nicht gefragt."""
    from app.services import modpack_service

    vorschau = snapshot.update_vorschau or {}
    gezeigt = {str(e["datei"]) for e in vorschau.get("eigene") or []}
    eigene, _ = eigene_inhalte(db, server, snapshot, modpack_service._archive_file(snapshot.token))
    if {e["datei"] for e in eigene} - gezeigt \
            or versionswechsel(server, snapshot) != vorschau.get("versionswechsel"):
        bereite_vor(db, server, snapshot)
        raise ModpackWartetAufFreigabe(
            "Seit der Freigabe hat sich am Server etwas geändert (eigene Mods oder Version). "
            "Bitte das Modpack-Update noch einmal freigeben.")


def _steht(db: Session, server: Server) -> None:
    from app.services import process_service

    db.refresh(server)
    if server.status in {"starting", "running", "stopping", "restarting", "backup_running",
                         "provisioning"} or process_service.is_running(server.id) \
            or process_service.find_process_ids_for_server_path(_basis(server)):
        raise ValueError("Der Server läuft gerade. Das Update bleibt vorgemerkt und wird beim "
                         "nächsten Start eingespielt.")


def fuehre_aus(db: Session, server: Server, snapshot, *, user_id: int | None, notizen: list[str],
               vor_start: bool = False):
    """Installiert ``snapshot`` - als Update mit Sicherung und Rueckweg.

    ``vor_start``: Der Aufrufer ist ``start_server``, der Status "starting" also sein eigener.
    Wirft ``ModpackZurueckgerollt``, wenn danach wieder der alte Stand liegt."""
    with _Belegt(server.id) as belegt:
        if not vor_start:
            _steht(db, server)
        stelle_wieder_her(db, server, spaet=True)
        ist_update = hat_bestand(server)
        if ist_update:
            if not snapshot.freigegeben:
                raise ModpackWartetAufFreigabe(
                    "Das Modpack-Update wartet auf deine Freigabe (Serverseite, Modpack-Update).")
            _frisch_geprueft(db, server, snapshot)
        vorher_status = server.status
        if ist_update:
            notizen.append(_sichere_ganz(db, server, user_id))
        if not vor_start:
            server.status = "provisioning"      # Startet und sichert solange niemand.
            db.add(server)
            db.commit()
        belegt.tausch(True)
        try:
            return _tausche(db, server, snapshot, user_id=user_id, notizen=notizen,
                            ist_update=ist_update)
        finally:
            if not vor_start:
                db.rollback()
                server.status = vorher_status
                db.add(server)
                db.commit()


def _sichere_ganz(db: Session, server: Server, user_id: int | None) -> str:
    from app.services import backup_service

    try:
        sicherung = backup_service.create_backup(
            db, server=server, initiated_by_user_id=user_id, backup_scope="full",
            backup_type="auto",
            custom_name=f"vor-modpack-update-{datetime.now():%Y%m%d-%H%M%S}")
        fehlen = int(getattr(sicherung, "uebersprungen", 0) or 0)
        if fehlen:
            # Fuer eine gewoehnliche Sicherung ist das hinzunehmen, vor dem Update nicht.
            raise ValueError(f"{fehlen} Dateien waren gesperrt oder unlesbar")
        return f"Sicherung vor dem Update: {sicherung.backup_name}."
    except Exception as fehler:
        raise ModpackZurueckgerollt(
            f"Sicherung vor dem Update nicht möglich, nichts geändert: {fehler}") from fehler


def _tausche(db: Session, server: Server, snapshot, *, user_id: int | None, notizen: list[str],
             ist_update: bool):
    from app.services import modpack_service

    basis = _basis(server)
    alt = lies_manifest(basis) or {}
    behalten = list(snapshot.behalten or []) if ist_update else []
    wechsel = versionswechsel(server, snapshot) if ist_update else None
    try:
        lauf = Lauf.beginne(db, server, ist_update=ist_update)
        if ist_update:
            lauf.raeume_inhalte(db, server, alt, behalten)
        if wechsel:
            # VOR dem Installieren: Vertraeglichkeit und Abhaengigkeiten jeder Mod prueft der
            # Manager gegen die Version des Servers - gemeint ist die neue.
            server.mc_version = str(snapshot.mc_version or "").strip() or server.mc_version
            server.server_type = str(snapshot.loader or "").strip().lower() or server.server_type
            server.loader_version = str(snapshot.loader_version or "").strip() or None
            db.add(server)
            db.commit()
        ergebnis = modpack_service.execute_preview(
            db, snapshot=snapshot, server=server, initiated_by_user_id=user_id,
            created_server=False, notes=notizen, haken=lauf)
        if ist_update:
            start = Path(server.start_bat_path).name if server.start_bat_path else None
            lauf.raeume_reste(alt, start, laufzeit_bleibt=not wechsel)
            if wechsel and _gleich(start or "") not in {_gleich(r) for r in lauf.geschrieben}:
                # Bringt das Pack sein Startskript selbst mit, bringt es auch den Loader mit.
                ergebnis.notes.extend(_wechsle_laufzeit(server, lauf))
        neu = lauf.pack_dateien(behalten)
        if (basis / MANIFEST).exists():
            lauf.sichere(MANIFEST, verschieben=False)
        else:
            lauf.merke_neu(MANIFEST)
        schreibe_manifest(basis, neu, version_id=snapshot.upstream_version_id)
        db.add(server)
        from app.services import fehlende_service

        fehlende_service.merke(db, server, ergebnis.nicht_wie_verlangt)
        db.commit()
        lauf.fertig()
    except Exception as fehler:
        db.rollback()
        LOG.warning("Modpack-Installation auf Server %s gescheitert: %s", server.id, fehler)
        stelle_wieder_her(db, server)
        if ist_update:
            raise ModpackZurueckgerollt(str(fehler)) from fehler
        raise
    try:
        _melde(ergebnis, lauf, lauf.lege_ab(alt, neu))
    except OSError as fehler:
        # Das Update gilt. Der Rest liegt noch unter _l und wandert beim naechsten Mal in
        # die Ablage.
        ergebnis.warnings.append(f"Ablage nicht aufgeräumt: {fehler}")
    return ergebnis


def _melde(ergebnis, lauf: Lauf, ablage: dict[str, Any]) -> None:
    eigene = ablage["geaendert"]
    if lauf.uebersprungen:
        obere = sorted({r.split("/")[0] for r in lauf.uebersprungen})
        ergebnis.notes.append(_satz("Nicht vom Pack überschrieben: ", obere))
    if eigene:
        ergebnis.warnings.append(
            _satz(f"{len(eigene)} geänderte oder eigene Dateien liegen in "
                  f"{ablage['ordner']}: ", eigene))
    if ablage["entfallen"]:
        ergebnis.notes.append(f"{len(ablage['entfallen'])} Dateien des alten Packs liegen in "
                              f"{ablage['ordner']}.")
