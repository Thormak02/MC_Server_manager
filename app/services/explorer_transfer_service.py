"""Hochladen in Stuecken, Ordner als ZIP herunter, ZIP entpacken.

HOCHLADEN: Die Datei waechst unter ``.manager-hochladen/<Kennung>.teil`` und kommt erst an ihren
Platz, wenn alle Bytes da sind. Die Kennung folgt aus Nutzer, Ziel, Groesse und Zeitstempel: Wer
nach einem Abbruch dieselbe Datei noch einmal waehlt, macht dort weiter, wo es abriss.

ENTPACKEN: erst alle Namen pruefen, dann alles auspacken, dann einsetzen. Geht vorher etwas
schief, ist im Serverordner nichts passiert. So lange startet der Server nicht.
"""
from __future__ import annotations

import hashlib
import logging
import os
import shutil
import threading
import time
import uuid
import zipfile
import zlib
from lzma import LZMAError
from collections.abc import Iterator
from pathlib import Path

from app.models.server import Server
from app.services import explorer_service as ex
from app.services import file_service
from app.services.log_maske import geschwaerzter_dateistrom, ist_archiv
from app.services.manager_ordner import HOCHLADEN

LOG = logging.getLogger(__name__)

RESERVE = 512 * 1024 ** 2           # So viel bleibt auf dem Laufwerk immer frei.
ZIP_EINTRAEGE = 200_000
_ZIP_KAPUTT = (zipfile.BadZipFile, zlib.error, LZMAError, EOFError, RuntimeError,
               NotImplementedError)
_SCHON_GEPACKT = frozenset({".jar", ".zip", ".gz", ".mca", ".mcr", ".png", ".jpg", ".jpeg", ".ogg",
                            ".mp3", ".webp", ".7z", ".rar", ".xz", ".zst", ".linear"})


# ------------------------------------------------------------------ Hochladen

class FalscheStelle(ValueError):
    """Das Stueck passt nicht an das Ende dessen, was schon da ist."""

    def __init__(self, ab: int) -> None:
        super().__init__("Das Hochladen geht an einer anderen Stelle weiter.")
        self.ab = ab


# Ein Upload kommt in vielen Stuecken. Weckte ein Beitritt den Server dazwischen, laege eine
# halb alte, halb neue Welt da. Darum haelt jeder Vorgang den Start auf: (Server, Vorgang) ->
# bis wann. Jedes Stueck verlaengert; bleibt der Browser weg, laeuft es nach einer Minute ab.
_HAELT_START: dict[tuple[int, str], float] = {}
HALT_SEKUNDEN = 60.0
_IN_ARBEIT: set[str] = set()
# Fertige Uploads fuer ein paar Minuten: Ging nur die Antwort auf das letzte Stueck verloren,
# fragt der Browser noch einmal - und bekaeme sonst "gibt es schon".
_FERTIG: dict[str, tuple[float, str, bool]] = {}
_SCHLOSS = threading.Lock()


def _teil(server: Server, ziel: Path, groesse: int, geaendert: int, user_id: int) -> Path:
    roh = f"{server.id}|{user_id}|{ex.rel(server, ziel).lower()}|{groesse}|{geaendert}"
    ordner = ex.basis(server) / HOCHLADEN
    ordner.mkdir(exist_ok=True)
    return ordner / (hashlib.sha256(roh.encode("utf-8")).hexdigest()[:24] + ".teil")


def _platz_fuer(server: Server, byte: int) -> None:
    if shutil.disk_usage(ex.basis(server)).free - byte < RESERVE:
        raise ValueError("Auf dem Laufwerk des Servers ist nicht genug Platz dafür.")


def halte_start_auf(server_id: int, vorgang: str, *, neu: bool = False) -> None:
    schluessel = (server_id, vorgang)
    with _SCHLOSS:
        if vorgang and (neu or schluessel in _HAELT_START):
            _HAELT_START[schluessel] = time.monotonic() + HALT_SEKUNDEN


def gib_start_frei(server_id: int, vorgang: str) -> None:
    with _SCHLOSS:
        _HAELT_START.pop((server_id, vorgang), None)


def laedt_gerade(server_id: int) -> bool:
    with _SCHLOSS:
        for alt in [k for k, bis in _HAELT_START.items() if bis < time.monotonic()]:
            _HAELT_START.pop(alt)
        return any(k[0] == server_id for k in _HAELT_START)


def pruefe(server: Server, ordner: str, dateien: list[tuple[str, int]], *, admin: bool,
           vorgang: str = "") -> dict[str, list]:
    """Vor dem ersten Byte: Was liegt schon da, was geht nicht, was kommt erst beim Start?
    Steht der Server, haelt ``vorgang`` ab hier seinen Start auf."""
    from app.services import process_service

    # Laeuft er, sind Welt und Programm ohnehin zu; nach einem Absturz soll er wieder hoch.
    if vorgang and not ex.laeuft(server):
        halte_start_auf(server.id, vorgang, neu=True)
        if process_service.startet_gerade(server.id):
            gib_start_frei(server.id, vorgang)
            raise ex.Gesperrt("Der Server startet gerade. Versuch es gleich noch einmal.")
    raus: dict[str, list] = {"vorhanden": [], "geht_nicht": [], "vorgemerkt": []}
    _platz_fuer(server, sum(max(0, g) for _n, g in dateien))
    for name, _groesse in dateien:
        try:
            ziel = ex.zielpfad(server, ordner, name)
            ex.pruefe_recht(server, ziel, None, admin)
            if ziel.is_dir():
                raise ValueError("Hier gibt es schon einen Ordner mit diesem Namen.")
            if ex.vormerken_noetig(server, ziel):
                raus["vorgemerkt"].append(name)
            if ex._belegt(server, ziel):
                raus["vorhanden"].append(name)
        except ValueError as exc:
            raus["geht_nicht"].append({"name": name, "grund": str(exc)})
    return raus


class Hochladen:
    """Ein Stueck annehmen. ``with``: Zwei Stuecke derselben Datei schreiben nie zugleich."""

    def __init__(self, server: Server, ziel: Path, *, groesse: int, geaendert: int, ab: int,
                 user_id: int, vorgang: str = "") -> None:
        self.server, self.ziel, self.groesse, self.ab = server, ziel, groesse, ab
        self.vorgang = vorgang
        self.teil = _teil(server, ziel, groesse, geaendert, user_id)
        self.hat = ab
        self._datei = None

    def __enter__(self) -> "Hochladen":
        with _SCHLOSS:
            if self.teil.name in _IN_ARBEIT:
                raise ex.Gesperrt("Diese Datei wird gerade schon hochgeladen.")
            _IN_ARBEIT.add(self.teil.name)
        try:
            liegt = self.teil.stat().st_size if self.teil.is_file() else 0
            if self.ab == 0:
                _platz_fuer(self.server, self.groesse)
            elif self.ab != liegt:
                raise FalscheStelle(liegt)
            self._datei = self.teil.open("ab" if self.ab else "wb")
        except BaseException:
            self.__exit__()
            raise
        return self

    def __exit__(self, *_: object) -> None:
        if self._datei is not None:
            self._datei.close()
            self._datei = None
        with _SCHLOSS:
            _IN_ARBEIT.discard(self.teil.name)

    def schreibe(self, stueck: bytes) -> None:
        if self.hat + len(stueck) > self.groesse:
            raise ValueError("Es kam mehr an, als die Datei groß ist. Bitte noch einmal wählen.")
        self._datei.write(stueck)
        self.hat += len(stueck)
        halte_start_auf(self.server.id, self.vorgang)

    def schon_fertig(self) -> tuple[str, bool] | None:
        """(Pfad, kommt beim Start) - wenn genau dieser Vorgang die Datei schon abgelegt hat."""
        stand = _FERTIG.get(self.teil.name + self.vorgang) if self.vorgang else None
        return stand[1:] if stand and time.time() - stand[0] < 900 else None

    def merke_fertig(self, pfad: str, spaeter: bool) -> None:
        jetzt = time.time()
        for alt in [k for k, s in _FERTIG.items() if jetzt - s[0] > 900]:
            _FERTIG.pop(alt, None)
        _FERTIG[self.teil.name + self.vorgang] = (jetzt, pfad, spaeter)

    def fertig(self) -> bool:
        self._datei.close()
        self._datei = None
        return self.hat == self.groesse


def liegt_schon(server: Server, ziel: Path, *, groesse: int, geaendert: int, user_id: int) -> int:
    teil = _teil(server, ziel, groesse, geaendert, user_id)
    return teil.stat().st_size if teil.is_file() else 0


def zwischenablage(server: Server) -> Path:
    ordner = ex.basis(server) / HOCHLADEN
    ordner.mkdir(exist_ok=True)
    return ordner / f"{uuid.uuid4().hex}.teil"


# ------------------------------------------------------------------ ZIP herunter

class _Rohr:
    """Was zipfile schreibt, holt der Antwortstrom stueckweise ab - ohne Datei dazwischen."""

    def __init__(self) -> None:
        self._teile: list[bytes] = []

    def write(self, daten: bytes) -> int:
        self._teile.append(bytes(daten))
        return len(daten)

    def flush(self) -> None:
        pass

    def leere(self) -> bytes:
        raus = b"".join(self._teile)
        self._teile.clear()
        return raus


def _stuecke(datei: Path, geschwaerzt: bool) -> Iterator[bytes]:
    if geschwaerzt:
        yield from geschwaerzter_dateistrom(datei)
        return
    with datei.open("rb") as f:
        while stueck := f.read(1 << 20):
            yield stueck


def zip_strom(server: Server, pfade: list[str]) -> Iterator[bytes]:
    """Prueft sofort, liefert dann stueckweise. Protokolle gehen geschwaerzt hinein. Was sich
    nicht lesen laesst, steht in einer Liste im ZIP."""
    base = ex.basis(server)
    wurzeln = []
    for pfad in pfade:
        ziel = base if not pfad.strip(" ./") else file_service.resolve_server_path(server, pfad)
        if ziel != base and ex.verborgen(base, ziel):
            raise ValueError(f"{ziel.name} ist gesperrt.")
        wurzeln.append(ziel)
    return _zip_strom(server, base, ex._ohne_kinder(wurzeln))


def _zip_strom(server: Server, base: Path, wurzeln: list[Path]) -> Iterator[bytes]:
    rohr, fehlt, drin = _Rohr(), [], set()

    namen = [w.name.lower() for w in wurzeln]
    # Zweimal config.yml aus verschiedenen Ordnern (Auswahl in der Suche): Dann zaehlt der Weg.
    gemeinsam = Path(os.path.commonpath([w.parent for w in wurzeln])) \
        if len(set(namen)) < len(namen) else None

    def alle() -> Iterator[tuple[Path, str]]:
        for wurzel in wurzeln:
            ueber = base if wurzel == base else gemeinsam or wurzel.parent
            if wurzel.is_file():
                yield wurzel, wurzel.relative_to(ueber).as_posix()
                continue
            leer = True
            for pfad, e in ex.lauf(base, wurzel):
                leer = False
                if e.is_file():
                    yield pfad, pfad.relative_to(ueber).as_posix()
                elif not any(True for _ in _scan(pfad)):
                    yield pfad, pfad.relative_to(ueber).as_posix() + "/"
            if leer and wurzel != base:
                yield wurzel, wurzel.relative_to(ueber).as_posix() + "/"

    with zipfile.ZipFile(rohr, "w") as archiv:
        for pfad, name in alle():
            if name in drin:
                continue
            drin.add(name)
            try:
                eintrag = zipfile.ZipInfo.from_file(pfad, arcname=name, strict_timestamps=False)
                if name.endswith("/"):
                    archiv.writestr(eintrag, b"")
                    continue
                eintrag.compress_type = zipfile.ZIP_STORED if pfad.suffix.lower() in _SCHON_GEPACKT \
                    else zipfile.ZIP_DEFLATED
                quelle = _stuecke(pfad, not ist_archiv(pfad.name)
                                  and file_service.ist_serverprotokoll(server, pfad))
                erstes = next(quelle, b"")         # Gesperrtes faellt hier auf, vor dem Eintrag.
            except OSError:
                fehlt.append(name)
                continue
            with archiv.open(eintrag, "w", force_zip64=True) as ziel:
                ziel.write(erstes)
                try:
                    for stueck in quelle:
                        ziel.write(stueck)
                        if raus := rohr.leere():
                            yield raus
                except OSError:
                    fehlt.append(name + " (unvollständig)")
            if raus := rohr.leere():
                yield raus
        if fehlt:
            archiv.writestr("NICHT-DABEI.txt", "Diese Dateien ließen sich nicht lesen, meist weil "
                            "der Server sie gerade benutzt:\r\n" + "\r\n".join(fehlt) + "\r\n")
    yield rohr.leere()


def _scan(ordner: Path) -> Iterator[Path]:
    try:
        yield from ordner.iterdir()
    except OSError:
        return


# ------------------------------------------------------------------ ZIP entpacken

class Auftrag:
    def __init__(self, server_id: int, name: str) -> None:
        self.kennung = uuid.uuid4().hex[:16]
        self.server_id, self.name = server_id, name
        self.fertig = self.gesamt = 0
        self.stand, self.satz = "laeuft", "Wird entpackt"
        self.ergebnis = ex.Ergebnis()
        self.ende = 0.0


_AUFTRAEGE: dict[str, Auftrag] = {}


def auftrag(server: Server, kennung: str) -> Auftrag | None:
    a = _AUFTRAEGE.get(kennung)
    return a if a is not None and a.server_id == server.id else None


def _plan(server: Server, archiv: zipfile.ZipFile, ordner: str, *, admin: bool, ersetzen: bool
          ) -> list[tuple[zipfile.ZipInfo, Path]]:
    plan, belegt, ziele = [], [], set()
    eintraege = [i for i in archiv.infolist()
                 if not i.is_dir() and not i.filename.startswith("__MACOSX/")]
    if len(eintraege) > ZIP_EINTRAEGE:
        raise ValueError("In dem ZIP sind zu viele Dateien.")
    if not eintraege:
        raise ValueError("In dem ZIP ist keine Datei.")
    for info in eintraege:
        if info.flag_bits & 1:
            raise ValueError("Das ZIP hat ein Kennwort. Entpacke es bei dir und lade den Ordner hoch.")
        if (info.external_attr >> 16) & 0o170000 == 0o120000:
            raise ValueError(f"{info.filename} ist eine Verknüpfung. Solche ZIPs nimmt der Manager "
                             "nicht.")
        # zipfile kuerzt den Namen beim Lesen am Nullbyte und dreht Schraegstriche; ".." und
        # fuehrende "/" bleiben stehen und fallen in zielpfad durch.
        ziel = ex.zielpfad(server, ordner, info.filename)
        if ziel in ziele:
            raise ValueError(f"{info.filename} kommt im ZIP doppelt vor.")
        ziele.add(ziel)
        if ziel.is_dir():
            raise ValueError(f"{info.filename}: Hier gibt es schon einen Ordner mit diesem Namen.")
        inhalt = None
        if ziel.name.lower() == "server.properties":
            if info.file_size > 1024 ** 2:
                raise ValueError("Die server.properties im ZIP ist viel zu groß.")
            try:
                inhalt = archiv.read(info).decode("utf-8", errors="replace")
            except _ZIP_KAPUTT as exc:
                raise ValueError("Das ZIP ist beschädigt.") from exc
        ex.pruefe_recht(server, ziel, inhalt, admin)
        ex.vormerken_noetig(server, ziel)
        if ex._belegt(server, ziel):
            belegt.append(ex.rel(server, ziel))
        plan.append((info, ziel))
    if belegt and not ersetzen:
        raise ex.Vorhanden(belegt)
    # level.dat zuletzt: Mit ihr wird der Ordner zur Welt, und die ist bei laufendem Server zu.
    plan.sort(key=lambda p: p[1].name.lower() == "level.dat")
    return plan


def entpacke(server: Server, pfad: str, ordner: str, *, admin: bool, wer: str,
             ersetzen: bool = False, danach=None) -> Auftrag:
    """Prueft sofort und arbeitet dann im Hintergrund. ``danach(auftrag)`` laeuft am Ende im
    selben Faden, auch nach einem Fehler."""
    from app.services import process_service, server_service

    quelle = file_service.resolve_server_path(server, pfad, expect_file=True)
    if quelle.suffix.lower() != ".zip":
        raise ValueError("Entpacken geht nur mit ZIP-Dateien.")
    grund = ex.beschaeftigt(server)
    if grund:
        raise ex.Gesperrt(grund)
    try:
        archiv = zipfile.ZipFile(quelle)
    except (zipfile.BadZipFile, OSError) as exc:
        raise ValueError("Das ZIP lässt sich nicht lesen. Vielleicht ist es beschädigt.") from exc
    try:
        plan = _plan(server, archiv, ordner, admin=admin, ersetzen=ersetzen)
        _platz_fuer(server, sum(i.file_size for i, _z in plan))
        # Erst jetzt sperren: Solange die Sperre steht, startet der Server nicht.
        if not server_service.try_lock_servers_for_file_copy([server.id]):
            raise ex.Gesperrt("An den Dateien dieses Servers wird gerade gearbeitet.")
    except BaseException:
        archiv.close()
        raise
    # Beide Seiten melden sich erst an und sehen dann nach der anderen: Der Start fragt diese
    # Sperre, nachdem er seinen Platz belegt hat.
    if process_service.startet_gerade(server.id):
        server_service.unlock_server_for_file_copy(server.id)
        archiv.close()
        raise ex.Gesperrt("Der Server startet gerade. Versuch es gleich noch einmal.")
    for alt in [k for k, a in _AUFTRAEGE.items() if a.ende and time.time() - a.ende > 3600]:
        _AUFTRAEGE.pop(alt, None)
    a = Auftrag(server.id, quelle.name)
    a.gesamt = sum(i.file_size for i, _z in plan) or 1
    _AUFTRAEGE[a.kennung] = a
    try:
        threading.Thread(target=_arbeite, args=(a, server, archiv, plan, admin, wer, danach),
                         daemon=True, name=f"entpacken-{server.id}").start()
    except RuntimeError as exc:
        _AUFTRAEGE.pop(a.kennung, None)
        server_service.unlock_server_for_file_copy(server.id)
        archiv.close()
        raise ValueError("Der Manager ist gerade überlastet. Versuch es gleich noch einmal.") from exc
    return a


def entpackt_gerade(server_id: int) -> bool:
    return any(a.server_id == server_id and not a.ende for a in list(_AUFTRAEGE.values()))


def _arbeite(a: Auftrag, server: Server, archiv: zipfile.ZipFile, plan: list, admin: bool, wer: str,
             danach) -> None:
    from app.services import server_service

    halb = None
    offen: list[tuple[Path, Path]] = []
    try:
        halb = zwischenablage(server).with_suffix("")
        halb.mkdir()
        for nr, (info, ziel) in enumerate(plan):
            stelle = halb / str(nr)
            with archiv.open(info) as von, stelle.open("wb") as nach:
                geschrieben = 0
                while stueck := von.read(1 << 20):
                    geschrieben += len(stueck)
                    if geschrieben > info.file_size:
                        raise ValueError(f"{info.filename} ist größer als angegeben.")
                    nach.write(stueck)
                    a.fertig += len(stueck)
            offen.append((stelle, ziel))
        a.satz = "Wird eingesetzt"
        vorgang = a.kennung[:12]
        for stelle, ziel in offen:
            if ex.setze_ein(server, stelle, ziel, admin=admin, wer=wer, vorgang=vorgang):
                a.ergebnis.vorgemerkt.append(ex.rel(server, ziel))
            else:
                a.ergebnis.geaendert.append(ex.rel(server, ziel))
        zahl = len(plan)
        a.stand, a.satz = "fertig", ("Eine Datei entpackt." if zahl == 1
                                     else f"{zahl} Dateien entpackt.")
        if a.ergebnis.vorgemerkt:
            a.satz += f" {len(a.ergebnis.vorgemerkt)} davon kommen beim nächsten Start dazu."
    except Exception as exc:  # noqa: BLE001 - der Auftrag muss immer zu einem Ende kommen
        LOG.warning("Entpacken von %s gescheitert", a.name, exc_info=True)
        satz = str(exc) if isinstance(exc, ValueError) else "Das ZIP ist beschädigt oder das " \
            "Laufwerk hat ein Problem gemeldet."
        schon = len(a.ergebnis.geaendert) + len(a.ergebnis.vorgemerkt)
        a.stand, a.satz = "fehler", satz + (
            f" {schon} von {len(plan)} Dateien sind schon an ihrem Platz." if schon
            else " Im Serverordner hat sich nichts geändert.")
    finally:
        a.ende = time.time()
        server_service.unlock_server_for_file_copy(server.id)
        try:
            archiv.close()
            if halb is not None:
                ex.entferne(halb)
        except OSError:
            pass
        if danach is not None:
            try:
                danach(a)
            except Exception:  # noqa: BLE001
                LOG.warning("Nach dem Entpacken", exc_info=True)
