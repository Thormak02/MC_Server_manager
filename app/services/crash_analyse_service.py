"""Absturzanalyse ohne KI: die neuesten Crash-Reports und JVM-Absturzdateien eines
Servers finden und den Kern herausziehen - Fehlerart, Ursache, Verursacher.

QUELLEN: ``crash-reports/*.txt`` (schreibt Minecraft bei einem Absturz im Spiel) und
``hs_err_pid*.log`` im Serverordner (schreibt die JVM, wenn sie selbst stirbt - dann gibt
es keinen Crash-Report). Gelesen wird nur der Kopf (``KOPF_BYTES``); bei hs_err stehen die
Kernzeilen ganz oben, beim Crash-Report die Ausnahme und "Suspected Mods".

VERURSACHER: Was der Report selbst nennt (Forge/NeoForge "Suspected Mod(s)") ist sicher.
Sonst wird er aus dem Stacktrace GERATEN - Modkennung aus Forge-Rahmen
(``TRANSFORMER/create@0.5/...``), Mixin-Kennung bei Fabric, oder das erste Paket, das nicht
zu Java/Minecraft/Loader gehoert - und als "vermutlich" ausgewiesen.

NIE ANGEZEIGT: JVM-Flags und Kommandozeile (darin kann ein Schluessel stehen).
"""
from __future__ import annotations

import re
import threading
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

from app.services.log_maske import schwaerze_befehlszeile

KOPF_BYTES = 256 * 1024
CRASH_ANZAHL = 5
HS_ERR_ANZAHL = 3

_PLATTFORM = (
    "java.", "javax.", "jdk.", "sun.", "com.sun.", "net.minecraft.", "com.mojang.",
    "org.bukkit.", "org.spigotmc.", "io.papermc.", "com.destroystokyo.", "net.minecraftforge.",
    "net.neoforged.", "net.fabricmc.", "org.quiltmc.", "cpw.mods.", "org.spongepowered.",
    "com.google.", "org.apache.", "io.netty.", "it.unimi.", "org.slf4j.", "org.objectweb.",
    "MC-BOOTSTRAP", "TRANSFORMER/minecraft@", "TRANSFORMER/forge@", "TRANSFORMER/neoforge@",
    "knot//", "com.llamalad7.mixinextras.", "org.jetbrains.", "kotlin.", "scala.",
    "oshi.", "io.github.classgraph.", "joptsimple.", "com.electronwill.", "org.lwjgl.",
)
_FORGE_RAHMEN = re.compile(r"\bat\s+(?:[A-Z_]+/)?([a-z0-9_.-]+)@[^/\s]+/([\w.$]+)")
_MIXIN = re.compile(r"\$[a-z]{3}\d{3}\$([a-z0-9_]+)\$")
_RAHMEN = re.compile(r"^\s*at\s+(?:[\w.-]+//)?(?:[A-Z_]+/[^/\s]*/)?([\w.$]+)\(")
_AUSNAHME = re.compile(r"^(?:Caused by:\s*)?([a-zA-Z_$][\w$]*(?:\.[\w$]+)+(?:Exception|Error|Throwable)[\w$]*)(?::\s*(.*))?$")

_CACHE: dict[tuple[str, float, int], dict[str, Any]] = {}
_CACHE_LOCK = threading.Lock()


def _lies_kopf(pfad: Path) -> list[str]:
    with pfad.open("rb") as f:
        roh = f.read(KOPF_BYTES)
    return roh.decode("utf-8", errors="replace").splitlines()


def _zeit(pfad: Path) -> str:
    return datetime.fromtimestamp(pfad.stat().st_mtime, tz=timezone.utc).isoformat()


def _kurz(text: str, laenge: int = 300) -> str:
    text = text.strip()
    return text if len(text) <= laenge else text[: laenge - 1] + "…"


def _plattform(klasse: str) -> bool:
    return any(klasse.startswith(p) for p in _PLATTFORM)


def _paket(klasse: str) -> str:
    teile = [t for t in klasse.split(".") if t]
    # Klasse und Methode weg, hoechstens drei Ebenen: com.example.plugin
    teile = [t for t in teile[:-2]] or teile
    return ".".join(teile[:3])


def verursacher_aus_stack(zeilen: list[str]) -> str | None:
    """Der vermutliche Verursacher aus Stackrahmen - oder None."""
    for zeile in zeilen:
        if not zeile.lstrip().startswith("at "):
            continue
        forge = _FORGE_RAHMEN.search(zeile)
        if forge and forge.group(1) not in {"minecraft", "forge", "neoforge", "fml",
                                             "javafmllanguage", "mclanguage"}:
            return f"Mod '{forge.group(1)}'"
        mixin = _MIXIN.search(zeile)
        if mixin:
            return f"Mod '{mixin.group(1)}' (Mixin)"
        rahmen = _RAHMEN.match(zeile)
        if rahmen and not _plattform(rahmen.group(1)) and "." in rahmen.group(1):
            if forge:  # Forge-Rahmen der Plattform selbst
                continue
            return f"Paket {_paket(rahmen.group(1))}"
    return None


def analysiere_crash_report(zeilen: list[str]) -> dict[str, Any]:
    """Kernfehler eines Minecraft-Crash-Reports."""
    ergebnis: dict[str, Any] = {
        "zeitpunkt": None, "beschreibung": None, "ausnahme": None, "ursache": None,
        "verursacher": None, "verursacher_sicher": False, "minecraft": None, "java": None,
        "geladen": None,
    }
    beschreibung_idx = None
    for i, zeile in enumerate(zeilen):
        rein = zeile.strip()
        if rein.startswith("Time:") and not ergebnis["zeitpunkt"]:
            ergebnis["zeitpunkt"] = rein[5:].strip()
        elif rein.startswith("Description:") and not ergebnis["beschreibung"]:
            ergebnis["beschreibung"] = _kurz(rein[12:])
            beschreibung_idx = i
        elif rein.startswith("Minecraft Version:") and not ergebnis["minecraft"]:
            ergebnis["minecraft"] = _kurz(rein.split(":", 1)[1], 60)
        elif rein.startswith("Java Version:") and not ergebnis["java"]:
            ergebnis["java"] = _kurz(rein.split(":", 1)[1], 80)
        elif rein.startswith(("Mod Loader:", "Server Brand:", "Is Modded:")) and not ergebnis["geladen"]:
            ergebnis["geladen"] = _kurz(rein, 120)
        elif rein.startswith("Suspected Mod") and not ergebnis["verursacher"]:
            rest = rein.split(":", 1)[1].strip() if ":" in rein else ""
            namen: list[str] = []
            if rest and rest.upper() != "NONE":
                namen.append(rest)
            elif not rest:
                # Forge: die Mods stehen eingerueckt darunter, je eine Zeile mit genau
                # einem Tab; tiefer eingerueckt sind URL und Rahmen.
                for folge in zeilen[i + 1:i + 30]:
                    if not folge.strip():
                        break
                    tiefe = len(folge) - len(folge.lstrip("\t"))
                    if tiefe == 1 and not folge.strip().startswith("at "):
                        namen.append(folge.strip())
                    elif tiefe == 0:
                        break
            if namen:
                ergebnis["verursacher"] = _kurz(", ".join(namen), 200)
                ergebnis["verursacher_sicher"] = True

    # Die Ausnahme: erste Zeile nach "Description", die wie eine Ausnahme aussieht;
    # die Ursache: das letzte "Caused by" des ersten Stacktraces.
    start = (beschreibung_idx + 1) if beschreibung_idx is not None else 0
    stack: list[str] = []
    for j in range(start, min(len(zeilen), start + 400)):
        rein = zeilen[j].strip()
        if ergebnis["ausnahme"] is None:
            treffer = _AUSNAHME.match(rein)
            if treffer:
                ergebnis["ausnahme"] = _kurz(rein)
            continue
        if rein.startswith("Caused by:"):
            ergebnis["ursache"] = _kurz(rein[len("Caused by:"):])
            stack = []  # der tiefste Grund zaehlt fuer den Verursacher
            continue
        if rein.startswith("at ") or rein.startswith("..."):
            stack.append(zeilen[j])
            continue
        if rein.startswith("--") or rein.startswith("A detailed walkthrough"):
            break
    if not stack and ergebnis["ausnahme"] is not None:
        stack = [z for z in zeilen[start:start + 400] if z.strip().startswith("at ")]
    if not ergebnis["verursacher"]:
        geraten = verursacher_aus_stack(stack)
        if geraten:
            ergebnis["verursacher"] = geraten
    return ergebnis


def analysiere_hs_err(zeilen: list[str]) -> dict[str, Any]:
    """Kernzeilen einer JVM-Absturzdatei (hs_err_pid*.log)."""
    ergebnis: dict[str, Any] = {"art": None, "fehler": None, "rahmen": None, "java": None,
                                "hinweis": None}
    kopf = [z for z in zeilen[:120] if z.startswith("#")]
    for i, zeile in enumerate(kopf):
        inhalt = zeile.lstrip("#").strip()
        if not inhalt:
            continue
        if "insufficient memory" in inhalt.lower() and not ergebnis["art"]:
            ergebnis["art"] = "Zu wenig Arbeitsspeicher (nativ)"
        elif "fatal error has been detected" in inhalt.lower() and not ergebnis["art"]:
            ergebnis["art"] = "Absturz der Java-Laufzeit"
        elif (inhalt.startswith(("Native memory allocation", "Out of Memory Error"))
              or inhalt.startswith(("EXCEPTION_", "SIGSEGV", "SIGBUS", "SIGILL", "SIGFPE",
                                    "Internal Error"))) and not ergebnis["fehler"]:
            ergebnis["fehler"] = _kurz(inhalt)
        elif inhalt.startswith("JRE version:") and not ergebnis["java"]:
            ergebnis["java"] = _kurz(inhalt.split(":", 1)[1], 120)
        elif inhalt.startswith("Problematic frame:") and not ergebnis["rahmen"]:
            folge = kopf[i + 1].lstrip("#").strip() if i + 1 < len(kopf) else ""
            ergebnis["rahmen"] = _kurz(folge, 200) or None
    if not ergebnis["fehler"]:
        # Nur Kopfzeilen (#): "Command Line:" und "jvm_args:" tragen die JVM-Flags, und
        # ein -XX:+HeapDumpOnOutOfMemoryError haette sonst die ganze Zeile ins UI geholt.
        for zeile in kopf:
            if any(t in zeile for t in ("Command Line", "jvm_args", " -D", " -X")):
                continue
            if "OutOfMemoryError" in zeile or "malloc" in zeile:
                ergebnis["fehler"] = _kurz(zeile.lstrip("#").strip())
                break
    text = " ".join(str(v) for v in ergebnis.values() if v).lower()
    if "memory" in text or "malloc" in text or "mmap" in text:
        ergebnis["hinweis"] = ("Dem Prozess ging der Speicher aus: freien RAM und die"
                               " Auslagerungsdatei des Rechners pruefen oder -Xmx senken"
                               " (zu hohes -Xmx laesst der JVM keinen nativen Speicher).")
    elif ergebnis["rahmen"]:
        rahmen = ergebnis["rahmen"].lower()
        if any(t in rahmen for t in ("jvm.dll", "libjvm", "[jvm")):
            ergebnis["hinweis"] = ("Der Fehler liegt in der JVM selbst - eine andere"
                                   " Java-Version oder ein anderes Java-Profil versuchen.")
        else:
            ergebnis["hinweis"] = ("Der Fehler liegt in nativem Code (siehe Rahmen) - meist"
                                   " eine Mod oder Bibliothek mit eigener DLL, oder Treiber.")
    return ergebnis


def _mit_cache(pfad: Path, art: str) -> dict[str, Any]:
    stat = pfad.stat()
    schluessel = (str(pfad), stat.st_mtime, stat.st_size)
    with _CACHE_LOCK:
        if schluessel in _CACHE:
            return _CACHE[schluessel]
    # Dieselbe Schwaerzung wie auf der Logseite: Eine Ausnahme kann die Befehlszeile
    # samt Gutscheincode tragen ("Unhandled exception executing ... gutschein ...").
    # Zeilenweise VOR dem Auswerten - nach dem Kuerzen (_kurz) bliebe von einem Code an
    # der Schnittkante nur ein Rest, den das Muster nicht mehr erkennt.
    zeilen = [schwaerze_befehlszeile(z) for z in _lies_kopf(pfad)]
    daten = analysiere_crash_report(zeilen) if art == "crash" else analysiere_hs_err(zeilen)
    daten.update(datei=pfad.name, geaendert=_zeit(pfad), groesse=stat.st_size)
    with _CACHE_LOCK:
        if len(_CACHE) > 200:
            _CACHE.clear()
        _CACHE[schluessel] = daten
    return daten


def _neueste(dateien: list[Path], anzahl: int) -> list[Path]:
    mit_zeit = []
    for d in dateien:
        try:
            if d.is_file():
                mit_zeit.append((d.stat().st_mtime, d))
        except OSError:
            continue
    mit_zeit.sort(key=lambda e: e[0], reverse=True)
    return [d for _, d in mit_zeit[:anzahl]]


def analysiere_server(base_path: str) -> dict[str, Any]:
    """Die neuesten Crash-Reports und hs_err-Dateien eines Serverordners, ausgewertet."""
    ordner = Path(base_path).expanduser()
    crash_dir = ordner / "crash-reports"
    crash: list[Path] = []
    hs_err: list[Path] = []
    gesamt_crash = 0
    try:
        if crash_dir.is_dir():
            crash = [p for p in crash_dir.iterdir() if p.suffix.lower() == ".txt"]
            gesamt_crash = len(crash)
    except OSError:
        crash = []
    try:
        if ordner.is_dir():
            hs_err = list(ordner.glob("hs_err_pid*.log"))
    except OSError:
        hs_err = []
    berichte = []
    for pfad in _neueste(crash, CRASH_ANZAHL):
        try:
            berichte.append(_mit_cache(pfad, "crash"))
        except OSError:
            continue
    jvm = []
    for pfad in _neueste(hs_err, HS_ERR_ANZAHL):
        try:
            jvm.append(_mit_cache(pfad, "hs_err"))
        except OSError:
            continue
    return {"crash_reports": berichte, "crash_gesamt": gesamt_crash,
            "hs_err": jvm, "hs_err_gesamt": len(hs_err)}
