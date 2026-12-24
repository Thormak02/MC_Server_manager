"""Die Karte der Spielerseite (BlueMap) auf dem Freimarken-Server - ohne Handschritte.

Bis zum 01.12.2026 stand das als acht Handschritte in docs/reverse_proxy_setup.md
("6. Karte"). Der Manager tut es jetzt selbst, an zwei Stellen:

- VOR JEDEM START eines Freimarken-Servers (``process_service.start_server``), solange er
  aus ist: Auf dem KARTENSERVER (dem Shop-Server, sonst dem einzigen Freimarken-Server)
  kommt BlueMap von Modrinth, wenn die geheftete Fassung fehlt - geheftet an Kennung UND
  Pruefsumme aus ``deploy/bluemap/karte.yml``. Eine abweichende BlueMap-Datei wird
  beiseitegelegt. Dann werden die Dateien unter ``plugins/BlueMap/`` gesetzt.
- ALLE FUENF MINUTEN, solange er laeuft (Planer, wie der Shop-Takt): Beim ERSTEN Start legt
  BlueMap seine Dateien erst an, mit ``accept-download: false``, und rendert nichts. Der
  Takt setzt sie dann und schickt ``bluemap reload``. Antwortet BlueMap danach nicht auf
  seinem Port, schickt er es gedrosselt erneut und meldet es.

NUR DER KARTENSERVER bedient /karte/ (Caddy reicht es an 127.0.0.1:8100 weiter). Auf jedem
anderen Freimarken-Server - seit R62 gibt es nur noch einen, ein zweiter kann aber aus dem
Altbestand stammen - schaltet der Manager den Webserver von BlueMap ab; sonst naehme dessen
BlueMap den Port, und Caddy zeigte oeffentlich dessen Welt (Gutachten vom 01.12.2026).

Was gesetzt wird, steht in ``EINSTELLUNGEN``. Die Datenschutzprobe der Spielerseite liest
diese Tafel ueber den Syntaxbaum: Sie ist die Naht zwischen dem Datenschutztext und dem,
was auf dem Server wirklich eingestellt ist. Welche Welten eine Karte bekommen und wie sie
im Menue heissen, steht in ``karte.yml``.

DIE DATEIEN SIND HOCON, nicht YAML, und werden ZEILENWEISE geaendert, nie geparst und neu
geschrieben - sonst gingen alle Erklaerungen darin verloren. Die Regeln (Quelle BlueMap
v5.29 und Configurate 4.2.0, gelesen am 01.12.2026):

- ``:`` und ``=`` sind gleichwertig; Gross und Klein zaehlt.
- Ein doppelter Schluessel: der spaetere gewinnt. Fehlt eine Zeile, wird sie darum am Ende
  angehaengt - auf oberster Ebene, und nur einmal.
- Zeilenenden bleiben, wie sie sind.

DIE KARTENDATEIEN heissen nach dem Hauptweltordner, nicht nach der Welt: Auf Paper ist
``world`` fuer JEDE Welt der Ordner aus ``level-name``, und die Datei der Welt altfurt
heisst ``<level-name>_freimarken_altfurt.conf`` (BlueMapConfigManager, BukkitWorld). Die
Auswahl haengt darum an der Zeile ``dimension:``. Legt BlueMap beim ersten Start eine Karte
nicht an (die Welten des Plugins entstehen in dessen eigenem onEnable, eine Reihenfolge ist
nicht zugesagt), entsteht sie hier aus der Karte der Oberwelt.
"""
from __future__ import annotations

import hashlib
import json
import logging
import os
import re
import socket
import threading
import time
import zipfile
from dataclasses import dataclass, field
from datetime import datetime
from pathlib import Path

LOG = logging.getLogger(__name__)

_WURZEL = Path(__file__).resolve().parents[2]
KARTE_DATEI = _WURZEL / "deploy" / "bluemap" / "karte.yml"
HINWEIS_DATEI = _WURZEL / "deploy" / "bluemap" / "freimarken-hinweis.js"

TAKT_SEKUNDEN = 300
JOB_ID = "bluemap_takt"
NEULADEN = "bluemap reload"
# Der webroot ist FEST: Er kommt sonst aus einer Datei des Servers, und "." lieferte unter
# /karte/ den ganzen Serverordner aus - server.properties, die config.yml des Plugins mit
# dem Datenbankkennwort (Gutachten vom 01.12.2026).
WEBROOT = "bluemap/web"
ABGELEGT = "bluemap-abgelegt"
# Ein gescheiterter Download wird nicht bei jedem Start wiederholt: Ein Start (auch das
# Aufwecken aus dem Schlafmodus) wartete sonst jedes Mal auf die Zeitgrenzen von Modrinth.
WIEDERHOLEN_SEKUNDEN = 6 * 3600
# Antwortet BlueMap nach einem Neuladen nicht, wird hoechstens so oft erneut geladen.
NEULADEN_FRUEHESTENS_SEKUNDEN = 15 * 60

# Je Datei unter plugins/BlueMap/: Schluessel auf oberster Ebene und ihr Wert, so wie er in
# die Datei geschrieben wird. DIE NAHT ZUM DATENSCHUTZTEXT (spielerseite/vorlagen/
# datenschutz.html, Abschnitte 7 und 8; Probe test_datenschutz.py): Live-Marker an, aber
# nur Spieler der eigenen Welt; Skins an (entschieden 28.11.2026); nichts im Browser
# speichern; der Webserver nur lokal (Caddy reicht /karte/ an 127.0.0.1:8100 weiter).
EINSTELLUNGEN: dict[str, dict[str, str]] = {
    "core.conf": {"accept-download": "true"},
    "plugin.conf": {
        "live-player-markers": "true",
        "hide-different-world": "true",
        "skin-download": "true",
    },
    "webapp.conf": {"use-cookies": "false", "update-settings-file": "true",
                    "webroot": '"bluemap/web"'},
    "webserver.conf": {"enabled": "true", "ip": '"127.0.0.1"', "port": "8100",
                       "webroot": '"bluemap/web"'},
}
# Zeilen, die auskommentiert werden: das Zugriffsprotokoll des Webservers (log.file).
# Ab Werk ist es an; ohne die Zeile protokolliert BlueMap nichts (WebserverConfig).
AUSKOMMENTIEREN: dict[str, tuple[str, ...]] = {"webserver.conf": ("file", "log.file")}
# Auf jedem Freimarken-Server ausser dem Kartenserver.
ABSEITS: dict[str, dict[str, str]] = {"webserver.conf": {"enabled": "false"}}

_SCHLOSS = threading.Lock()
_LETZTE_LAGE: dict[object, tuple] = {}
_LETZTE_FEHLER: dict[object, tuple] = {}
_DOWNLOAD_GESCHEITERT: dict[tuple, float] = {}
_LETZTES_NEULADEN: dict[int, float] = {}
_JAR_KENNUNG: dict[tuple, tuple[bool, str]] = {}


class BlueMapFehler(RuntimeError):
    """Ein Fehler, dessen Text fuer den Betreiber geschrieben ist."""


# ------------------------------------------------------------------- Vorgabe


@dataclass(frozen=True)
class Vorgabe:
    fassung: str
    projekt: str
    fassung_id: str
    sha512: str
    welten: dict[str, str]
    # Dimension -> Dimension der Vorlage, nur fuer Welten mit eigener Umgebung.
    umgebungen: dict[str, str] = field(default_factory=dict)


OBERWELT = "minecraft:overworld"
# umgebung in karte.yml -> die Welt von Minecraft, deren Karte die Vorlage ist.
UMGEBUNGEN = {"normal": OBERWELT, "nether": "minecraft:the_nether", "ende": "minecraft:the_end"}
_DIMENSION_FORM = re.compile(r"[a-z0-9_.-]+:[a-z0-9_./-]+")


def lies_vorgabe(pfad: Path | None = None) -> Vorgabe:
    """karte.yml lesen und pruefen. Wirft BlueMapFehler mit einem Satz fuer den Betreiber."""
    import yaml

    pfad = pfad or KARTE_DATEI
    try:
        roh = yaml.safe_load(pfad.read_text(encoding="utf-8"))
    except (OSError, yaml.YAMLError) as fehler:
        raise BlueMapFehler(f"{pfad.name} nicht lesbar: {type(fehler).__name__}") from fehler
    if not isinstance(roh, dict):
        raise BlueMapFehler(f"{pfad.name}: kein Abschnitt")
    werte = {}
    for schluessel in ("fassung", "modrinth-projekt", "modrinth-fassung", "sha512"):
        wert = roh.get(schluessel)
        if not isinstance(wert, str) or not wert.strip():
            raise BlueMapFehler(f"{pfad.name}: {schluessel} fehlt")
        werte[schluessel] = wert.strip()
    if not re.fullmatch(r"[0-9a-fA-F]{128}", werte["sha512"]):
        raise BlueMapFehler(f"{pfad.name}: sha512 ist keine SHA-512-Pruefsumme")
    welten = roh.get("welten")
    if not isinstance(welten, dict) or not welten:
        raise BlueMapFehler(f"{pfad.name}: welten fehlt")
    namen: dict[str, str] = {}
    umgebungen: dict[str, str] = {}
    for dimension, name in welten.items():
        if isinstance(name, dict):
            umgebung = name.get("umgebung", "normal")
            if umgebung not in UMGEBUNGEN:
                raise BlueMapFehler(f"{pfad.name}: umgebung von {dimension} ist nicht "
                                    f"normal, nether oder ende")
            if umgebung != "normal":
                umgebungen[dimension] = UMGEBUNGEN[umgebung]
            name = name.get("name")
        if not isinstance(dimension, str) or not _DIMENSION_FORM.fullmatch(dimension):
            raise BlueMapFehler(f"{pfad.name}: {dimension!r} ist keine Dimension "
                                f"wie freimarken:altfurt")
        if not isinstance(name, str) or not name.strip() or "\n" in name:
            raise BlueMapFehler(f"{pfad.name}: Name fuer {dimension} fehlt")
        namen[dimension] = name.strip()
    return Vorgabe(fassung=werte["fassung"], projekt=werte["modrinth-projekt"],
                   fassung_id=werte["modrinth-fassung"], sha512=werte["sha512"].lower(),
                   welten=namen, umgebungen=umgebungen)


# ------------------------------------------------------------- Zeilen setzen


def _zeilenende(text: str) -> str:
    return "\r\n" if "\r\n" in text else "\n"


def _haenge_an(text: str, zeilen: list[str]) -> str:
    ende = _zeilenende(text)
    if text and not text.endswith("\n"):
        text += ende
    return text + "".join(z + ende for z in zeilen)


def setze(text: str, schluessel: str, wert: str) -> str:
    """Den Wert eines Schluessels auf oberster Ebene setzen (Zeile in Spalte 0).

    Jede solche Zeile bekommt den Wert - der spaetere Schluessel gewinnt ohnehin. Fehlt
    sie, wird sie angehaengt. Eingerueckte Zeilen (innerhalb eines Blocks) und
    auskommentierte bleiben unberuehrt.
    """
    muster = re.compile(rf"^{re.escape(schluessel)}[ \t]*[:=][^\r\n]*", re.M)
    zeile = f"{schluessel}: {wert}"
    if muster.search(text):
        return muster.sub(lambda _treffer: zeile, text)
    return _haenge_an(text, [zeile])


def kommentiere_aus(text: str, schluessel: str) -> str:
    """Jede Zeile ``schluessel: ...`` (auch eingerueckt) mit ``# `` auskommentieren."""
    muster = re.compile(rf"^([ \t]*)({re.escape(schluessel)}[ \t]*[:=])", re.M)
    return muster.sub(lambda t: t.group(1) + "# " + t.group(2), text)


def _ohne_kommentar(zeile: str) -> str:
    """Eine Zeile bis zu ihrem Kommentar. Ein # in Anfuehrungszeichen bleibt."""
    in_text = False
    vorher = ""
    for stelle, zeichen in enumerate(zeile):
        if zeichen == '"' and vorher != "\\":
            in_text = not in_text
        elif not in_text and (zeichen == "#" or zeile.startswith("//", stelle)):
            return zeile[:stelle]
        vorher = zeichen
    return zeile


# Kopf der Liste scripts (HOCON: ":" oder "=" oder nichts vor der Klammer).
_SCRIPTS_KOPF = re.compile(r"^scripts[ \t]*[:=]?[ \t]*\[(.*)$")


def mit_skript(text: str, name: str) -> str:
    """``name`` in die Liste ``scripts`` aufnehmen, wenn er dort nicht schon steht.

    Drei Formen (Gutachten 01.12.): die erzeugte mehrzeilige (``scripts: [`` / Eintraege /
    ``]``), eine einzeilige (``scripts: ["a.js"]``) und gar keine. In die einzeilige wird
    VOR den ersten Eintrag eingefuegt, mit Komma: Zwei Strings ohne Trenner auf einer Zeile
    verkettet HOCON zu EINEM.
    """
    eintrag = json.dumps(name)
    zeilen = text.splitlines(keepends=True)
    for nummer, zeile in enumerate(zeilen):
        treffer = _SCRIPTS_KOPF.match(zeile.rstrip("\r\n"))
        if not treffer:
            continue
        rest = _ohne_kommentar(treffer.group(1))
        if rest.strip():
            # einzeilig: [ ... ] auf derselben Zeile
            if eintrag in rest:
                return text
            klammer = zeile.index("[")
            nach = zeile[klammer + 1:]
            stelle = klammer + 1 + len(nach) - len(nach.lstrip(" \t"))
            einfuegen = eintrag if rest.strip().startswith("]") else eintrag + ", "
            zeilen[nummer] = zeile[:stelle] + einfuegen + zeile[stelle:]
            return "".join(zeilen)
        # mehrzeilig: bis zur schliessenden Klammer
        for folgend in zeilen[nummer + 1:]:
            if _ohne_kommentar(folgend).strip().startswith("]"):
                break
            if eintrag in _ohne_kommentar(folgend):
                return text
        zeilen.insert(nummer + 1, "  " + eintrag + _zeilenende(text))
        return "".join(zeilen)
    return _haenge_an(text, ["scripts: [", "  " + eintrag, "]"])


def passe_an(name: str, text: str, *, tafel: dict[str, dict[str, str]] | None = None) -> str:
    """Eine der Dateien auf ihre Tafel setzen (ab Werk EINSTELLUNGEN und AUSKOMMENTIEREN)."""
    if tafel is None:
        tafel = EINSTELLUNGEN
        for schluessel in AUSKOMMENTIEREN.get(name, ()):
            text = kommentiere_aus(text, schluessel)
        if name == "webapp.conf":
            text = mit_skript(text, HINWEIS_DATEI.name)
    for schluessel, wert in tafel.get(name, {}).items():
        text = setze(text, schluessel, wert)
    return text


# ------------------------------------------------------------- Kartendateien


_DIMENSION_ZEILE = re.compile(
    r'^dimension[ \t]*[:=][ \t]*"?([^"\r\n#]*?)"?[ \t]*(?:#[^\r\n]*)?\r?$', re.M)


def dimension_aus(text: str) -> str | None:
    treffer = _DIMENSION_ZEILE.findall(text)
    return treffer[-1].strip() if treffer else None


def _dimension_der_datei(datei: Path) -> str | None:
    text = _lies(datei)
    if datei.suffix.lower() == ".json":
        try:
            wert = json.loads(text).get("dimension")
        except (ValueError, AttributeError):
            return None
        return wert if isinstance(wert, str) else None
    return dimension_aus(text)


def karten_id(vorlage_id: str, dimension: str) -> str:
    """Wie BlueMap die ID einer weiteren Welt bildet: <id der Oberwelt>_<dimension>,
    alles ausser A-Z, a-z, 0-9 und _ wird _, dann klein."""
    return re.sub(r"\W", "_", f"{vorlage_id}_{dimension}", flags=re.ASCII).lower()


def _verschiebe(datei: Path, ziel_ordner: Path) -> Path:
    ziel_ordner.mkdir(parents=True, exist_ok=True)
    ziel = ziel_ordner / datei.name
    nummer = 2
    while ziel.exists():
        ziel = ziel_ordner / f"{datei.stem}.{nummer}{datei.suffix}"
        nummer += 1
    os.replace(datei, ziel)
    return ziel


def _hocon_text(wert: str) -> str:
    return '"' + wert.replace("\\", "\\\\").replace('"', '\\"') + '"'


# Ab Werk behandelt BlueMap eine Welt des Plugins immer wie die Oberwelt (BlueMapConfigManager,
# default-Zweig) - auch den Nether: mit Decke und ohne Hoehlen, also ein graues Brett. Daran ist
# so eine Karte zu erkennen; wer den Wert von Hand aendert, behaelt seine Karte.
_AB_WERK_WIE_OBERWELT = re.compile(r"^remove-caves-below-y[ \t]*[:=][ \t]*55[ \t]*\r?$", re.M)


def ordne_karten(ordner: Path, welten: dict[str, str],
                 umgebungen: dict[str, str] | None = None) -> tuple[list[str], list[str], bool]:
    """maps/ auf genau die Welten aus karte.yml bringen. Rueckgabe: Zeilen, Fehler, geaendert.

    Eine Karte, deren dimension nicht in welten steht (oder die zweite fuer dieselbe),
    kommt nach maps-aus/. Fehlt eine, entsteht sie aus der Karte der Oberwelt
    (``dimension: "minecraft:overworld"``, aus maps/ oder maps-aus/), mit
    ``dimension-type: "minecraft:overworld"``. Eine Welt aus umgebungen nimmt stattdessen die
    Karte dieser Welt (Nether, Ende), und eine Karte, die BlueMap fuer sie wie eine Oberwelt
    angelegt hat, weicht ihr. Name und Reihenfolge im Menue kommen aus welten.
    """
    karten = ordner / "maps"
    aus = ordner / "maps-aus"
    zeilen: list[str] = []
    fehler: list[str] = []
    geaendert = False
    if not karten.is_dir():
        return ["Noch kein Ordner maps/ - BlueMap legt ihn beim ersten Start an."], fehler, False
    behalten: dict[str, Path] = {}
    for datei in sorted(karten.iterdir()):
        if not datei.is_file() or datei.suffix.lower() not in (".conf", ".json"):
            continue
        dimension = _dimension_der_datei(datei)
        if dimension in welten and dimension not in behalten:
            behalten[dimension] = datei
            continue
        neu = _verschiebe(datei, aus)
        zeilen.append(f"Karte {datei.name} ({dimension or 'ohne dimension'}) "
                      f"nach maps-aus/{neu.name}")
        geaendert = True
    kandidaten = sorted(karten.glob("*.conf")) + (sorted(aus.glob("*.conf")) if aus.is_dir() else [])
    vorlagen: dict[str, Path] = {}
    for kandidat in kandidaten:
        vorlagen.setdefault(dimension_aus(_lies(kandidat)) or "", kandidat)
    # Die ID einer Karte beginnt immer mit der ID der Oberwelt (karten_id).
    oberwelt = vorlagen.get(OBERWELT)
    for reihe, (dimension, name) in enumerate(welten.items()):
        umgebung = (umgebungen or {}).get(dimension, OBERWELT)
        vorlage = vorlagen.get(umgebung) if oberwelt is not None else None
        datei = behalten.get(dimension)
        if (datei is not None and umgebung != OBERWELT and vorlage is not None
                and datei.suffix.lower() == ".conf"
                and _AB_WERK_WIE_OBERWELT.search(_lies(datei))):
            neu = _verschiebe(datei, aus)
            zeilen.append(f"Karte {datei.name} war wie eine Oberwelt eingestellt, "
                          f"nach maps-aus/{neu.name}")
            datei = None
        if datei is None:
            if vorlage is None:
                was = {OBERWELT: "der Oberwelt", "minecraft:the_nether": "des Nethers",
                       "minecraft:the_end": "des Endes"}[umgebung]
                fehler.append(f"Keine Karte fuer {dimension} und keine Karte {was} als "
                              f"Vorlage (maps/ oder maps-aus/).")
                continue
            datei = karten / (karten_id(oberwelt.stem, dimension) + ".conf")
            alt = ""
            text = setze(_lies(vorlage), "dimension", json.dumps(dimension))
            text = setze(text, "dimension-type", json.dumps(umgebung))
            zeilen.append(f"Karte {datei.name} fuer {dimension} aus {vorlage.name} angelegt")
        else:
            alt = text = _lies(datei)
        if datei.suffix.lower() == ".json":
            continue
        text = setze(text, "name", _hocon_text(name))
        text = setze(text, "sorting", str(reihe))
        if text != alt:
            if alt:
                zeilen.append(f"Karte {datei.name}: Name und Reihenfolge gesetzt")
            _schreibe(datei, text)
            geaendert = True
    return zeilen, fehler, geaendert


# ------------------------------------------------------------------ Dateien


def _lies(datei: Path) -> str:
    with open(datei, "r", encoding="utf-8", newline="") as offen:
        return offen.read()


def _schreibe(datei: Path, text: str) -> None:
    """Atomar ueber eine Zwischendatei neben dem Ziel (wie freimarken_service.schreib_datei),
    UTF-8 ohne BOM, Zeilenenden unveraendert."""
    zwischen = datei.with_name(datei.name + ".manager-neu")
    with open(zwischen, "w", encoding="utf-8", newline="") as offen:
        offen.write(text)
    os.replace(zwischen, datei)


def _sha512(datei: Path) -> str:
    pruef = hashlib.sha512()
    with open(datei, "rb") as offen:
        for stueck in iter(lambda: offen.read(1 << 20), b""):
            pruef.update(stueck)
    return pruef.hexdigest()


_BLUEMAP_NAME = re.compile(r"""^name:[ \t]*["']?BlueMap["']?[ \t]*\r?$""", re.M)


def ist_bluemap(jar: Path) -> bool:
    """Traegt die Jar das Plugin BlueMap (``name: BlueMap`` in plugin.yml)? Am Dateinamen
    hinge es sonst auch an Zusatzplugins wie BlueMapBanners."""
    try:
        with zipfile.ZipFile(jar) as archiv:
            for eintrag in ("plugin.yml", "paper-plugin.yml"):
                try:
                    text = archiv.read(eintrag).decode("utf-8", "replace")
                except KeyError:
                    continue
                if _BLUEMAP_NAME.search(text):
                    return True
    except (OSError, zipfile.BadZipFile):
        return False
    return False


def _kennung(jar: Path) -> tuple[bool, str]:
    """(ist BlueMap, sha512) - gemerkt je Pfad, Groesse und Aenderungszeit; der Takt fragt
    alle fuenf Minuten."""
    stand = jar.stat()
    schluessel = (str(jar), stand.st_size, stand.st_mtime_ns)
    if schluessel not in _JAR_KENNUNG:
        bluemap = ist_bluemap(jar)
        _JAR_KENNUNG[schluessel] = (bluemap, _sha512(jar) if bluemap else "")
    return _JAR_KENNUNG[schluessel]


def bluemap_jars(plugins: Path) -> list[tuple[Path, str]]:
    """Die BlueMap-Jars direkt in plugins/ (die Paper laedt), je mit ihrer Pruefsumme."""
    if not plugins.is_dir():
        return []
    treffer = []
    for datei in sorted(plugins.iterdir()):
        if datei.is_file() and datei.suffix.lower() == ".jar":
            bluemap, pruefsumme = _kennung(datei)
            if bluemap:
                treffer.append((datei, pruefsumme))
    return treffer


def ordne_jars(plugins: Path, vorgabe: Vorgabe) -> tuple[list[str], bool]:
    """Nur bei gestopptem Server: Genau EINE BlueMap-Jar mit der gehefteten Pruefsumme bleibt
    in plugins/; jede andere (abweichende Fassung, Doppel) kommt nach plugins/bluemap-abgelegt/
    - Paper laedt keine Unterordner, und geloescht wird nichts. Rueckgabe: Zeilen, ob die
    geheftete da ist."""
    zeilen: list[str] = []
    jars = bluemap_jars(plugins)
    behalten = next((jar for jar, summe in jars if summe == vorgabe.sha512), None)
    for jar, summe in jars:
        if jar == behalten:
            continue
        grund = "doppelt" if summe == vorgabe.sha512 else "weicht von karte.yml ab"
        ziel = _verschiebe(jar, plugins / ABGELEGT)
        zeilen.append(f"{jar.name} {grund} - nach plugins/{ABGELEGT}/{ziel.name}")
    return zeilen, behalten is not None


def lade_herunter(plugins: Path, vorgabe: Vorgabe) -> str:
    """Genau die Fassung aus karte.yml von Modrinth holen.

    In eine Zwischendatei OHNE .jar (Paper laedt sie nie), Pruefsumme vergleichen, erst dann
    unter ihrem Namen nach plugins/. Was auch immer scheitert: Die Zwischendatei ist danach
    weg, und in plugins/ liegt nichts Ungepruefte. Bewusst NICHT ueber
    content_service.install_modrinth: Das schreibt direkt nach plugins/ und vergleicht keinen
    Hash, und sein Eintrag liesse "Alle aktualisieren" die Fassung ungeprueft tauschen
    (Gutachten 01.12.). Die Inhalteseite fuehrt die Datei als lokale.
    """
    from app.services import content_service

    kopf = content_service._modrinth_headers()  # wirft, wenn Modrinth abgeschaltet ist
    daten = content_service._request_json(
        f"{content_service.MODRINTH_BASE}/version/{vorgabe.fassung_id}", kopf)
    if not isinstance(daten, dict) or str(daten.get("project_id")) != vorgabe.projekt:
        raise BlueMapFehler(f"Modrinth-Fassung {vorgabe.fassung_id} gehoert nicht zum Projekt "
                            f"{vorgabe.projekt} - karte.yml pruefen.")
    dateien = [f for f in (daten.get("files") or []) if isinstance(f, dict)]
    datei = next((f for f in dateien if f.get("primary")), dateien[0] if dateien else None)
    name = Path(str((datei or {}).get("filename") or "")).name
    adresse = str((datei or {}).get("url") or "")
    if not name.lower().endswith(".jar") or name.startswith(".") or not adresse.startswith("https://"):
        raise BlueMapFehler(f"Modrinth nennt fuer {vorgabe.fassung_id} keine Jar-Datei.")
    plugins.mkdir(parents=True, exist_ok=True)
    zwischen = plugins / f".{name}.manager-download"
    try:
        content_service._download_file(adresse, zwischen, kopf)
        if _sha512(zwischen) != vorgabe.sha512:
            raise BlueMapFehler(f"Die Pruefsumme von {name} stimmt nicht mit karte.yml ueberein "
                                f"- nichts installiert.")
        ziel = plugins / name
        if ziel.exists():
            _verschiebe(ziel, plugins / ABGELEGT)
        os.replace(zwischen, ziel)
    finally:
        try:
            zwischen.unlink()
        except FileNotFoundError:
            pass
    return f"BlueMap {vorgabe.fassung} von Modrinth installiert ({name}, Pruefsumme stimmt)"


def _satz(fehler: Exception) -> str:
    if isinstance(fehler, (BlueMapFehler, ValueError)):
        return str(fehler)
    return type(fehler).__name__


# ------------------------------------------------------------- Stadtkarte [H42]
#
# Die Freistaedte auf der Karte OHNE Abhaengigkeit des Plugins zu BlueMap (Nutzerentscheid
# 12.12.2026): Das Freimarken-Plugin schreibt den Stand als neutrale Datei (Stadtkarte.java,
# Vertrag in StadtkarteTest 42h-1), der Takt traegt ihn als ``marker-sets``-Block in die
# Kartendatei der Welt ein (BlueMap 5.29: statische Marker in der Karten-.conf, gelesen bei
# Start und ``bluemap reload``). HOCON verschmilzt zwei Objekte unter demselben Schluessel -
# der angehaengte Block ergaenzt darum ein vorhandenes ``marker-sets: {}``. Neu geladen wird
# nur, wenn sich der Block aendert; die Bilder liegen im webroot und brauchen kein Neuladen.

STADTKARTE_DATEI = "plugins/Freimarken/karte/freistaedte.json"
STADTKARTE_BILDER = "plugins/Freimarken/karte/bilder"
STADTKARTE_WEB = "freimarken-karte"
STADTKARTE_FASSUNG = 1
_BLOCK_ANFANG = "# freimarken-stadtkarte: anfang - schreibt der Manager, nicht von Hand aendern"
_BLOCK_ENDE = "# freimarken-stadtkarte: ende"
_BILDNAME = re.compile(r"[A-Za-z0-9][A-Za-z0-9._-]*\.png")
_EBENE_ID = re.compile(r"[A-Za-z0-9_-]+")


def lies_stadtkarte(basis: Path) -> dict | None:
    """Der Stand aus der Datei des Plugins - ``None`` ohne Datei, mit fremder Fassung
    oder kaputtem Inhalt (dann bleibt die Karte ohne Freistaedte, nie halb)."""
    datei = basis / STADTKARTE_DATEI
    if not datei.is_file():
        return None
    try:
        return lies_stadtkarte_text(datei.read_text(encoding="utf-8"))
    except OSError:
        return None


def lies_stadtkarte_text(text: str) -> dict | None:
    try:
        stand = json.loads(text)
    except ValueError:
        return None
    if not isinstance(stand, dict) or stand.get("fassung") != STADTKARTE_FASSUNG:
        return None
    if not isinstance(stand.get("ebene"), str) or not _EBENE_ID.fullmatch(stand["ebene"]):
        return None
    return stand


def _q(wert) -> str:
    return json.dumps(str(wert), ensure_ascii=False)


def _zahl(wert) -> str:
    zahl = float(wert)
    return str(int(zahl)) if zahl.is_integer() else repr(zahl)


def _farbe(hexwert: str, deckkraft) -> str:
    wert = str(hexwert).lstrip("#")
    if not re.fullmatch(r"[0-9a-fA-F]{6}", wert):
        wert = "9aa5ab"
    r, g, b = (int(wert[i:i + 2], 16) for i in (0, 2, 4))
    return f"{{ r: {r}, g: {g}, b: {b}, a: {_zahl(deckkraft)} }}"


def nur_text_detail(detail) -> str:
    """Das Detail als REINER TEXT mit Zeilenumbruechen [12.12.2026, M44].

    Das Plugin maskiert jede Zeile (Kartentext.html) und verbindet sie mit ``<br>``. Hier
    wird das nicht geglaubt, sondern erzwungen: je Zeile zurueck in Klartext und wieder
    maskiert. Damit ist ``<br>`` das EINZIGE Markup, das die Karte je sieht - auch wenn die
    Datei von Hand, von einem alten Plugin oder von jemand anderem geschrieben wurde. Fuer
    die Ausgabe des Plugins aendert sich nichts (doppelt maskiert wird nicht)."""
    from html import escape, unescape

    return "<br>".join(escape(unescape(zeile), quote=True)
                       for zeile in str(detail if detail is not None else "").split("<br>"))


def markersatz(stand: dict) -> str:
    """Der ``marker-sets``-Block fuer die Karte - leer, wenn die Ebene aus ist.
    Die Beschriftung kommt roh aus dem Plugin und wird HIER maskiert (Spielernamen von
    Staedten); das Detail kommt schon zeilenweise maskiert und wird hier noch einmal
    auf reinen Text gezwungen (``nur_text_detail``)."""
    from html import escape

    if not stand.get("an"):
        return ""
    hoehe = _zahl(stand.get("hoehe", 63))
    zeilen = [_BLOCK_ANFANG, "marker-sets: {", f"  {stand['ebene']}: {{",
              f"    label: {_q(stand.get('name', 'Freistaedte'))}",
              "    toggleable: true", "    default-hidden: false", "    markers: {"]
    for stadt in stand.get("staedte") or []:
        try:
            kennung = str(stadt["id"])
            if not _EBENE_ID.fullmatch(kennung):
                continue
            x1, z1, x2, z2 = (int(stadt[k]) for k in ("x1", "z1", "x2", "z2"))
            name = _q(escape(str(stadt.get("name", "")), quote=False))
            detail = _q(nur_text_detail(stadt.get("detail", "")))
            zeilen += [f"      {kennung}: {{", '        type: "shape"',
                       f"        label: {name}", f"        detail: {detail}",
                       f"        position: {{ x: {_zahl((x1 + x2) / 2)}, y: {hoehe}, "
                       f"z: {_zahl((z1 + z2) / 2)} }}",
                       f"        shape: [ {{ x: {x1}, z: {z1} }}, {{ x: {x2}, z: {z1} }}, "
                       f"{{ x: {x2}, z: {z2} }}, {{ x: {x1}, z: {z2} }} ]",
                       f"        shape-y: {hoehe}",
                       f"        fill-color: {_farbe(stadt.get('farbe'), stand.get('deckkraft', 0.3))}",
                       f"        line-color: {_farbe(stadt.get('farbe'), stand.get('linie', 1))}",
                       "        depth-test: false", "      }"]
            symbol = stadt.get("symbol")
            if isinstance(symbol, dict) and _EBENE_ID.fullmatch(str(symbol.get("id", ""))) \
                    and _BILDNAME.fullmatch(str(symbol.get("bild", ""))):
                zeilen += [f"      {symbol['id']}: {{", '        type: "poi"',
                           f"        label: {name}", f"        detail: {detail}",
                           f"        position: {{ x: {_zahl(symbol['x'])}, y: {hoehe}, "
                           f"z: {_zahl(symbol['z'])} }}",
                           f"        icon: {_q(STADTKARTE_WEB + '/' + symbol['bild'])}",
                           f"        anchor: {{ x: {int(symbol['anker_x'])}, "
                           f"y: {int(symbol['anker_y'])} }}", "      }"]
        except (KeyError, TypeError, ValueError):
            continue
    zeilen += ["    }", "  }", "}", _BLOCK_ENDE]
    return "\n".join(zeilen) + "\n"


class MarkerFehler(ValueError):
    """Der Block des Managers in einer Kartendatei ist beschaedigt (Endmarke fehlt)."""


def mit_markersatz(text: str, block: str) -> str:
    """Setzt den Block ans Ende der Kartendatei, ersetzt einen alten oder nimmt ihn weg.

    Fehlt die Endmarke eines vorhandenen Blocks, wird NICHT geschnitten [43g]: Alles hinter
    der Anfangsmarke bis Dateiende zu entfernen, nahme auch Zeilen des Betreibers mit.
    """
    anfang = text.find(_BLOCK_ANFANG)
    if anfang >= 0:
        ende = text.find(_BLOCK_ENDE, anfang)
        if ende < 0:
            raise MarkerFehler(f"Endmarke '{_BLOCK_ENDE}' fehlt - Datei bleibt unveraendert; "
                               "bitte den Block von Hand zu Ende bringen oder entfernen")
        ende += len(_BLOCK_ENDE)
        while ende < len(text) and text[ende] in "\r\n":
            ende += 1
        text = text[:anfang] + text[ende:]
    if not block:
        return text
    eol = _zeilenende(text)
    if text and not text.endswith(("\n", "\r")):
        text += eol
    return text + block.replace("\n", eol)


def uebertrage_stadtkarte(server, ordner: Path, ergebnis: "Ergebnis") -> None:
    """Der Stand des Plugins in die Kartendatei seiner Welt; jede andere Karte ohne Block."""
    basis = Path(server.base_path).expanduser().resolve()
    stand = lies_stadtkarte(basis)
    block = markersatz(stand) if stand else ""
    dimension = stand.get("dimension") if stand else None
    karten = ordner / "maps"
    if not karten.is_dir():
        return
    for datei in sorted(karten.glob("*.conf")):
        text = _lies(datei)
        soll = block if dimension and dimension_aus(text) == dimension else ""
        try:
            neu = mit_markersatz(text, soll)
        except MarkerFehler as fehler:
            ergebnis.fehler.append(f"plugins/BlueMap/maps/{datei.name}: {fehler}")
            continue
        if neu != text:
            _schreibe(datei, neu)
            ergebnis.neu_laden = True
            ergebnis.zeilen.append(f"plugins/BlueMap/maps/{datei.name}: Freistaedte "
                                   + ("eingetragen" if soll else "ausgetragen"))
    if not block:
        return
    # Quelle und Ziel ueber resolve_server_path [Pruefer H42]: Der Manager laeuft als SYSTEM;
    # ein Verweis (Junction) im Serverordner darf ihn weder fremde Bilder lesen und
    # veroeffentlichen noch ausserhalb des Serverordners schreiben lassen.
    from app.services.file_service import resolve_server_path

    try:
        ziel = resolve_server_path(server, f"{WEBROOT}/{STADTKARTE_WEB}", must_exist=False,
                                   expect_file=False)
    except ValueError as fehler:
        ergebnis.fehler.append(f"{WEBROOT}/{STADTKARTE_WEB}: {fehler}")
        return
    for stadt in stand.get("staedte") or []:
        symbol = stadt.get("symbol") if isinstance(stadt, dict) else None
        bild = str(symbol.get("bild", "")) if isinstance(symbol, dict) else ""
        if not _BILDNAME.fullmatch(bild):
            continue
        try:
            quelle = resolve_server_path(server, f"{STADTKARTE_BILDER}/{bild}", must_exist=False,
                                         expect_file=True)
        except ValueError as fehler:
            ergebnis.fehler.append(f"{STADTKARTE_BILDER}/{bild}: {fehler}")
            continue
        if not quelle.is_file():
            continue
        inhalt = quelle.read_bytes()
        if (ziel / bild).is_file() and (ziel / bild).read_bytes() == inhalt:
            continue
        ziel.mkdir(parents=True, exist_ok=True)
        zwischen = ziel / (bild + ".manager-neu")
        zwischen.unlink(missing_ok=True)
        with open(zwischen, "xb") as offen:  # nie durch einen vorher gelegten Verweis schreiben
            offen.write(inhalt)
        os.replace(zwischen, ziel / bild)


# ------------------------------------------------------------------ Einrichten


@dataclass
class Ergebnis:
    zeilen: list[str] = field(default_factory=list)
    fehler: list[str] = field(default_factory=list)
    neu_laden: bool = False


def richte_ein(db, server, *, laeuft: bool, karte: bool = True,
               vorgabe: Vorgabe | None = None) -> Ergebnis:
    """Ein Durchgang fuer einen Server. Wirft nie; ``neu_laden`` sagt, ob BlueMap seine
    Dateien neu lesen muss (bei laufendem Server: ``bluemap reload``)."""
    ergebnis = Ergebnis()
    if not getattr(server, "freimarken_enabled", False):
        return ergebnis
    try:
        _richte_ein(server, ergebnis, laeuft=laeuft, karte=karte, vorgabe=vorgabe)
    except Exception as fehler:  # noqa: BLE001 - ein Start und der Takt duerfen nie scheitern
        ergebnis.fehler.append("Einrichtung abgebrochen: " + _satz(fehler))
    return ergebnis


def _aendere(datei: Path, ergebnis: Ergebnis, anzeige: str, wandle) -> None:
    alt = _lies(datei)
    neu = wandle(alt)
    if neu != alt:
        _schreibe(datei, neu)
        ergebnis.neu_laden = True
        ergebnis.zeilen.append(f"{anzeige} gesetzt")


def _richte_ein(server, ergebnis: Ergebnis, *, laeuft: bool, karte: bool,
                vorgabe: Vorgabe | None) -> None:
    try:
        vorgabe = vorgabe or lies_vorgabe()
    except BlueMapFehler as fehler:
        ergebnis.fehler.append(str(fehler))
        return
    basis = Path(server.base_path).expanduser().resolve()
    plugins = basis / "plugins"
    ordner = plugins / "BlueMap"

    if not karte:
        datei = ordner / "webserver.conf"
        if datei.is_file():
            _aendere(datei, ergebnis, "plugins/BlueMap/webserver.conf (Webserver aus, "
                     "kein Kartenserver)", lambda t: passe_an("webserver.conf", t, tafel=ABSEITS))
        return

    if laeuft:
        if not any(summe == vorgabe.sha512 for _jar, summe in bluemap_jars(plugins)):
            ergebnis.zeilen.append(f"BlueMap {vorgabe.fassung} fehlt oder weicht ab - es wird "
                                   f"vor dem naechsten Start eingesetzt.")
    else:
        zeilen, da = ordne_jars(plugins, vorgabe)
        ergebnis.zeilen += zeilen
        if not da:
            schluessel = (server.id, vorgabe.fassung_id)
            seit = _DOWNLOAD_GESCHEITERT.get(schluessel)
            if seit is not None and time.monotonic() - seit < WIEDERHOLEN_SEKUNDEN:
                stunden = max(1, round((WIEDERHOLEN_SEKUNDEN - (time.monotonic() - seit)) / 3600))
                ergebnis.zeilen.append(f"BlueMap-Download zuletzt gescheitert - neuer Versuch "
                                       f"in etwa {stunden} Stunde(n) oder nach einem Neustart "
                                       f"des Managers.")
            else:
                try:
                    ergebnis.zeilen.append(lade_herunter(plugins, vorgabe))
                    _DOWNLOAD_GESCHEITERT.pop(schluessel, None)
                except Exception as fehler:  # noqa: BLE001
                    _DOWNLOAD_GESCHEITERT[schluessel] = time.monotonic()
                    ergebnis.fehler.append("BlueMap liess sich nicht installieren: "
                                           + _satz(fehler))

    if not (ordner / "core.conf").is_file():
        ergebnis.zeilen.append("plugins/BlueMap/ entsteht beim ersten Start mit BlueMap; "
                               "danach setzt der Takt die Dateien.")
        return

    for name in ("core.conf", "plugin.conf", "webapp.conf", "webserver.conf"):
        datei = ordner / name
        try:
            if not datei.is_file():
                ergebnis.fehler.append(f"plugins/BlueMap/{name} fehlt")
                continue
            _aendere(datei, ergebnis, f"plugins/BlueMap/{name}", lambda t, n=name: passe_an(n, t))
        except Exception as fehler:  # noqa: BLE001
            ergebnis.fehler.append(f"plugins/BlueMap/{name}: " + _satz(fehler))

    try:
        zeilen, fehler, geaendert = ordne_karten(ordner, vorgabe.welten,
                                                 vorgabe.umgebungen)
        ergebnis.zeilen += zeilen
        ergebnis.fehler += fehler
        ergebnis.neu_laden = ergebnis.neu_laden or geaendert
    except Exception as fehler:  # noqa: BLE001
        ergebnis.fehler.append("Karten: " + _satz(fehler))

    # Die Freistaedte [H42]: aus der Datei des Plugins in die Kartendatei ihrer Welt.
    try:
        uebertrage_stadtkarte(server, ordner, ergebnis)
    except Exception as fehler:  # noqa: BLE001
        ergebnis.fehler.append("Stadtkarte: " + _satz(fehler))

    # Die Hinweisleiste (Impressum, Datenschutz, Mojang-Hinweis) in den webroot - geprueft,
    # dass er (auch ueber einen Verweis) im Serverordner liegt; der Manager schreibt als
    # SYSTEM. Ein Neuladen braucht sie nicht: Die Webapp laedt sie beim naechsten Aufruf.
    try:
        from app.services.file_service import resolve_server_path

        ziel_ordner = resolve_server_path(server, WEBROOT, must_exist=False, expect_file=False)
        ziel = ziel_ordner / HINWEIS_DATEI.name
        inhalt = HINWEIS_DATEI.read_bytes()
        if not ziel.is_file() or ziel.read_bytes() != inhalt:
            ziel_ordner.mkdir(parents=True, exist_ok=True)
            zwischen = ziel.with_name(ziel.name + ".manager-neu")
            zwischen.unlink(missing_ok=True)
            with open(zwischen, "xb") as offen:  # nie durch einen vorher gelegten Verweis
                offen.write(inhalt)
            os.replace(zwischen, ziel)
            ergebnis.zeilen.append(f"{HINWEIS_DATEI.name} nach {WEBROOT}/ gelegt")
    except Exception as fehler:  # noqa: BLE001
        ergebnis.fehler.append(f"{HINWEIS_DATEI.name}: " + _satz(fehler))


# ------------------------------------------------------------------ Ausloeser


def _an() -> bool:
    from app.core.config import get_settings

    return bool(get_settings().bluemap_einrichten)


def protokoll_datei() -> Path:
    from app.core.config import get_settings

    return get_settings().data_dir / "logs" / "bluemap-einrichtung.log"


def karten_server_id(db) -> int | None:
    """Der Server, auf den /karte/ zeigt: der Shop-Server, sonst der einzige Freimarken-Server.
    None bei mehreren ohne Shop-Server - dann richtet der Manager nirgends etwas ein, statt
    zu raten."""
    from app.services import shop_service

    gewaehlt = shop_service.shop_server(db)
    if gewaehlt is not None:
        return gewaehlt.id
    alle = shop_service.freimarken_server(db)
    return alle[0].id if len(alle) == 1 else None


_OHNE_KARTENSERVER = ("Mehrere Freimarken-Server und keiner als Shop-Server gewaehlt - die "
                      "Karte wird nirgends eingerichtet. Im Manager unter Freimarken -> Shop "
                      "den Shop-Server waehlen.")


def _protokolliere(schluessel, name: str, ergebnis: Ergebnis, anlass: str) -> None:
    """Ins Protokoll nur, was neu ist: eine Aenderung oder eine andere Lage als beim letzten
    Mal - der Takt laeuft alle fuenf Minuten. An den Meldeweg geht nur eine NEUE Fehlerlage,
    einmal, nicht bei jedem Takt und nicht bei jedem Start. Vergessen wird sie erst von einem
    ganz ruhigen Lauf (keine Zeile, kein Fehler): Ein gedrosselter Zwischenstand (Download
    gesperrt, BlueMap antwortet weiter nicht) traegt eine Zeile und vergisst sie nicht - sonst
    ginge dieselbe Meldung bei jedem erneuten Versuch hinaus."""
    lage = (tuple(ergebnis.zeilen), tuple(ergebnis.fehler))
    neu = ergebnis.neu_laden or lage != _LETZTE_LAGE.get(schluessel)
    _LETZTE_LAGE[schluessel] = lage
    fehlerlage = tuple(ergebnis.fehler)
    melden = False
    if fehlerlage:
        melden = fehlerlage != _LETZTE_FEHLER.get(schluessel)
        _LETZTE_FEHLER[schluessel] = fehlerlage
    elif not ergebnis.zeilen:
        _LETZTE_FEHLER.pop(schluessel, None)
    if neu and (ergebnis.zeilen or ergebnis.fehler):
        zeit = datetime.now().strftime("%Y-%m-%d %H:%M:%S")
        zeilen = [f"{zeit} {name} ({anlass})"]
        zeilen += [f"    {z}" for z in ergebnis.zeilen]
        zeilen += [f"    FEHLER: {f}" for f in ergebnis.fehler]
        try:
            datei = protokoll_datei()
            datei.parent.mkdir(parents=True, exist_ok=True)
            with open(datei, "a", encoding="utf-8") as offen:
                offen.write("\n".join(zeilen) + "\n")
        except OSError:
            LOG.warning("BlueMap-Protokoll nicht schreibbar", exc_info=True)
        for zeile in zeilen:
            LOG.info(zeile)
    if melden:
        try:
            from app.services.meldung_service import melde

            melde("Karte: Einrichtung unvollstaendig",
                  f"{name}: " + "; ".join(ergebnis.fehler[:3])
                  + ". Ganzer Stand in data/logs/bluemap-einrichtung.log; der Manager "
                    "versucht es vor dem naechsten Start und, solange der Server laeuft, "
                    "alle fuenf Minuten erneut.")
        except Exception:  # noqa: BLE001 - eine Meldung darf nichts stoeren
            LOG.warning("Meldung zur Karte gescheitert", exc_info=True)


def vor_dem_start(db, server) -> None:
    """Haken in process_service.start_server: Der Server ist aus, nichts ist gesperrt."""
    if not getattr(server, "freimarken_enabled", False) or not _an():
        return
    karte = karten_server_id(db)
    if karte is None:
        _protokolliere("ohne", "Karte", Ergebnis(fehler=[_OHNE_KARTENSERVER]), "vor dem Start")
        return
    with _SCHLOSS:
        ergebnis = richte_ein(db, server, laeuft=False, karte=server.id == karte)
    _protokolliere(server.id, server.name, ergebnis, "vor dem Start")


def _antwortet(port: int) -> bool:
    try:
        with socket.create_connection(("127.0.0.1", port), timeout=1.0):
            return True
    except OSError:
        return False


def _lade_neu(db, server, ergebnis: Ergebnis) -> None:
    from app.services import process_service

    _LETZTES_NEULADEN[server.id] = time.monotonic()
    erfolg, antwort = process_service.send_console_command(db, server, NEULADEN, None)
    if erfolg:
        ergebnis.zeilen.append(f"{NEULADEN} gesendet")
    elif process_service.is_server_ready(server.id):
        ergebnis.fehler.append(f"{NEULADEN} nicht gesendet: {antwort}")
    else:
        ergebnis.zeilen.append(f"{NEULADEN} nicht gesendet - der Server stoppte; der naechste "
                               f"Start liest die Dateien ohnehin.")


def takt() -> None:
    """Ein Lauf ueber alle laufenden Freimarken-Server. Wirft nie."""
    if not _an():
        return
    from app.db.session import SessionLocal
    from app.services import process_service, shop_service

    try:
        with SessionLocal() as db:
            laufend = [s for s in shop_service.freimarken_server(db)
                       if process_service.is_server_ready(s.id)]
            if not laufend:
                return
            karte = karten_server_id(db)
            if karte is None:
                _protokolliere("ohne", "Karte", Ergebnis(fehler=[_OHNE_KARTENSERVER]), "Takt")
                return
            port = int(EINSTELLUNGEN["webserver.conf"]["port"])
            for server in laufend:
                ist_karte = server.id == karte
                with _SCHLOSS:
                    ergebnis = richte_ein(db, server, laeuft=True, karte=ist_karte)
                if ergebnis.neu_laden:
                    _lade_neu(db, server, ergebnis)
                elif ist_karte and not ergebnis.fehler and _soll_laufen(server) and not _antwortet(port):
                    zuletzt = _LETZTES_NEULADEN.get(server.id)
                    if zuletzt is None or time.monotonic() - zuletzt >= NEULADEN_FRUEHESTENS_SEKUNDEN:
                        ergebnis.fehler.append(f"BlueMap antwortet nicht auf 127.0.0.1:{port} - "
                                               f"{NEULADEN} erneut gesendet (latest.log des "
                                               f"Servers zeigt den Grund).")
                        _lade_neu(db, server, ergebnis)
                    else:
                        ergebnis.zeilen.append(f"BlueMap antwortet nicht auf 127.0.0.1:{port} - "
                                               f"naechster {NEULADEN} fruehestens "
                                               f"{NEULADEN_FRUEHESTENS_SEKUNDEN // 60} Minuten "
                                               f"nach dem letzten.")
                _protokolliere(server.id, server.name, ergebnis, "Takt")
    except Exception:  # noqa: BLE001
        LOG.exception("BlueMap-Takt gescheitert")


def _soll_laufen(server) -> bool:
    """Ist BlueMap eingerichtet, sodass sein Webserver lauschen muesste?"""
    plugins = Path(server.base_path).expanduser().resolve() / "plugins"
    return (plugins / "BlueMap" / "core.conf").is_file() and bool(bluemap_jars(plugins))


# ------------------------------------------------------------------- Planer


def melde_beim_planer_an() -> None:
    """Den Takt beim Planer eintragen - aufgerufen im lifespan nach start_scheduler."""
    from apscheduler.triggers.interval import IntervalTrigger

    from app.tasks.scheduler import get_scheduler

    get_scheduler().add_job(_planer_lauf, IntervalTrigger(seconds=TAKT_SEKUNDEN),
                            id=JOB_ID, replace_existing=True, coalesce=True,
                            max_instances=1)


def _planer_lauf() -> None:
    planer_takt()


def planer_takt() -> None:
    """Was der Planer ruft. Das Netz in tests/conftest.py ersetzt GENAU diesen Namen."""
    takt()
