"""Live-Start bei jedem Update automatisch [E41, Nutzerentscheid 12.12.2026].

Zwei Schritte VOR JEDEM START eines Freimarken-Servers (``process_service.start_server``,
nach dem Jar-Schritt - der Server ist aus). Jeder scheitert fuer sich, wirft nie und
schreibt eine Zeile in die Konsole und ins Protokoll ``data/logs/live-start.log``:

1. BAUSEITE: Hat sich die Altfurt-Lieferung (``data/altfurt/``, liegt nicht im Repo)
   seit dem letzten gelungenen Lauf geaendert (Abdruck), laeuft ``altfurt_einspielen.py``
   gegen den Server - aber nur, solange in Altfurt nichts Spielern gehoert (Mietvertraege,
   Kistenshops, Grundstuecke; Datenbank stumm = nicht einspielen): Das Skript ersetzt die
   Welt und setzt Werte der config hart. Vorher eine Sicherung der config.yml. Der Abdruck haengt NUR an der
   Lieferung, nicht am Jar: Das Skript ersetzt die Welt altfurt bei jedem Lauf - ein Lauf
   je Plugin-Update striche jede Aenderung in Altfurt. Neue Schluessel eines neuen Jars
   traegt Schritt 2 ein.
2. CONFIG-SCHLUESSEL: Jeder Schluessel, den die config.yml des Jars unter ``plugins/``
   kennt und die laufende config.yml nicht, kommt samt Kommentar dazu - aber nur, wenn er
   seit dem zuletzt gesehenen Jar NEU ist. Der erste Lauf merkt sich nur die Pfade: Fuer
   alte fehlende Schluessel gilt weiter still die Vorgabe des Jars (folgt also Updates) - Werte des
   Betreibers bleiben. Einmal angebotene Schluessel merkt sich der Manager
   (``SCHLUESSEL_DATEI``): Loescht der Betreiber einen danach, kommt er nicht wieder.
   Ausgemusterte Schluessel (``app/assets/ausgemustert.yml``) entfernt er. Vorher eine
   Sicherung; geschrieben wird nur, wenn die Datei danach genau den erwarteten Inhalt hat.
   Das Protokoll nennt nur Schluesselpfade - in der Datei steht das Kennwort der Datenbank.
2b. EINMAL-NACHTRAEGE [Merge 41]: Was ``einmalig-nachtragen`` in ``ausgemustert.yml``
   nennt (Rundgang-Pflicht des Siedlers), traegt der Manager GENAU EINMAL je Server ein -
   auch beim ersten Lauf und in vorhandenen Sammlungseintraegen, nur wenn seine
   Bedingungen gefuellt sind (``rundgang.stationen``). ``aus-vorgabe`` [K42]: Wert aus der
   config.yml des Jars, ``*`` je Name (``welten.*.anzeigename``). Vermerk in ``NACHTRAG_DATEI``:
   gestrichen bleibt gestrichen. Der allgemeine Abgleich (2.) laesst diese Pfade aus.
"""
from __future__ import annotations

import hashlib
import shutil
import subprocess
import sys
import time
import zipfile
from pathlib import Path
from typing import Any

import yaml

from app.core.config import get_settings

CONFIG = "plugins/Freimarken/config.yml"
JAR = "plugins/Freimarken.jar"
BAUSEITE_STAND = "plugins/Freimarken/bauseite-stand.txt"
# Der Abdruck einer Lieferung, mit der das Skript scheiterte: kein zweiter Lauf damit (jeder
# Lauf legt die Welt altfurt erneut beiseite). Datei loeschen oder Lieferung aendern.
BAUSEITE_FEHLSCHLAG = "plugins/Freimarken/bauseite-gescheitert.txt"
SCHLUESSEL_DATEI = "plugins/Freimarken/manager-schluessel.txt"
BAUSEITE_ORDNER = "altfurt"
BAUSEITE_SKRIPT = "altfurt_einspielen.py"
BAUSEITE_WELT = "altfurt"
# Vertraege ohne Spalte welt: Tabelle -> der config-Schluessel, der ihre Welt nennt. Ihre
# Zeilen zaehlen nur, wenn diese Welt Altfurt ist (live, sonst die Vorgabe des Jars; nicht
# lesbar = zaehlt) [K42, Befund E41]. Mit Spalte welt zaehlt VERGEBEN_TABELLEN
# (Weltartwechsel) - eine Regel.
BAUSEITE_MIETE = {"ladenmiete": "laeden.welt", "hausmiete": "hausmiete.welt"}
# Werkzeug und Zwischenstaende der Lieferung zaehlen nicht zum Abdruck.
BAUSEITE_OHNE = ("werkzeug", "__pycache__")
FRIST_BAUSEITE = 15 * 60
AUSGEMUSTERT = Path(__file__).resolve().parents[1] / "assets" / "ausgemustert.yml"


def _stempel() -> str:
    return time.strftime("%Y%m%d-%H%M%S")


def protokoll_datei() -> Path:
    return Path(get_settings().data_dir) / "logs" / "live-start.log"


def _protokolliere(server, zeilen: list[str]) -> None:
    try:
        datei = protokoll_datei()
        datei.parent.mkdir(parents=True, exist_ok=True)
        with datei.open("a", encoding="utf-8", newline="\n") as aus:
            for zeile in zeilen:
                aus.write(time.strftime("%Y-%m-%d %H:%M:%S") + " " + str(server.name) + ": "
                          + zeile + "\n")
    except OSError:
        pass


def _sichere(datei: Path, wofuer: str) -> Path | None:
    if not datei.is_file():
        return None
    ziel = datei.with_name(datei.name + ".vor-" + wofuer + "-" + _stempel())
    shutil.copy2(datei, ziel)
    return ziel


# ------------------------------------------------------------------ 1. Bauseite

def bauseite_ordner() -> Path:
    return Path(get_settings().data_dir) / BAUSEITE_ORDNER


def bauseite_abdruck(ordner: Path) -> str | None:
    """Pfad und Inhalt jeder Datei der Lieferung - None, wenn es keine gibt. Inhalt, nicht
    Zeitstempel: Eine neu kopierte, gleiche Lieferung ersetzt die Welt altfurt nicht."""
    if not (ordner / BAUSEITE_SKRIPT).is_file():
        return None
    summe = hashlib.sha256()
    for datei in sorted(p for p in ordner.rglob("*") if p.is_file()):
        teile = datei.relative_to(ordner).parts
        if any(t in BAUSEITE_OHNE for t in teile) or datei.suffix == ".pyc":
            continue
        summe.update(("/".join(teile) + "|").encode("utf-8"))
        with datei.open("rb") as rein:
            for stueck in iter(lambda: rein.read(1 << 20), b""):
                summe.update(stueck)
    return summe.hexdigest()


def _bauseite_besitz(server) -> int:
    """Was Spielern in Altfurt gehoert - wirft, wenn die Datenbank nicht antwortet."""
    from app.services import freimarken_db_service

    zahl = _vergeben(server, BAUSEITE_WELT)
    for tabelle, schluessel in BAUSEITE_MIETE.items():
        if not _miete_in_bauseite(server, schluessel):
            continue
        zeilen = freimarken_db_service.frage(server, "SELECT COUNT(*) AS n FROM " + tabelle)
        zahl += int(zeilen[0]["n"]) if zeilen else 0
    return zahl


def _miete_in_bauseite(server, schluessel: str) -> bool:
    """Nennt ``schluessel`` (laufende config.yml, sonst die des Jars) Altfurt? Im Zweifel ja."""
    try:
        basis = Path(str(server.base_path))
        for lies in (lambda: (basis / CONFIG).read_bytes().decode("utf-8"),
                     lambda: _vorgabe_aus_jar(basis / JAR)):
            wert = _hole(yaml.safe_load(lies()) or {}, schluessel.split("."))
            if wert is not None:
                return _nennt_bauseite(wert)
    except Exception:  # noqa: BLE001 - nicht lesbar: vorsichtig zaehlen
        return True
    return True


def _nennt_bauseite(wert) -> bool:
    """Liest einen Weltnamen wie das Plugin (``Ladenliste.welt``: trim, klein): leer oder kein
    Text faellt dort auf die Vorgabe altfurt bzw. laesst die Welt offen - hier zaehlt er
    darum (im Zweifel ja). Ein Namensraum (``freimarken:altfurt``) zaehlt wie bei
    ``_vergeben`` mit."""
    if not isinstance(wert, str) or not wert.strip():
        return True
    return wert.strip().lower() in (BAUSEITE_WELT, NAMENSRAUM + ":" + BAUSEITE_WELT)


def bauseite_vor_dem_start(server, *, ordner: Path | None = None, ausfuehren=None,
                           besitz=None) -> list[str]:
    """Spielt die Bauseite ein, wenn sie sich seit dem letzten gelungenen Lauf geaendert hat."""
    basis = Path(str(server.base_path))
    if not (basis / CONFIG).is_file() or not (basis / JAR).is_file():
        return []
    ordner = ordner or bauseite_ordner()
    abdruck = bauseite_abdruck(ordner)
    if abdruck is None:
        return ["Bauseite: keine Lieferung unter data/" + BAUSEITE_ORDNER
                + "/ - nichts eingespielt."]
    merker = basis / BAUSEITE_STAND
    try:
        if merker.read_text(encoding="utf-8").strip() == abdruck:
            return []
    except OSError:
        pass
    gescheitert = basis / BAUSEITE_FEHLSCHLAG
    try:
        if gescheitert.read_text(encoding="utf-8").strip() == abdruck:
            return ["Bauseite: mit dieser Lieferung schon einmal gescheitert - kein neuer "
                    "Versuch (data/logs/bauseite-einspielen.log). Lieferung aendern oder "
                    + BAUSEITE_FEHLSCHLAG + " loeschen."]
    except OSError:
        pass
    try:
        zahl = (besitz or _bauseite_besitz)(server)
    except Exception as fehler:  # noqa: BLE001
        return ["Bauseite: Lieferung geaendert, aber die Datenbank antwortet nicht ("
                + type(fehler).__name__ + ") - nicht eingespielt; der naechste Start prueft "
                "wieder."]
    if zahl:
        return ["Bauseite: Lieferung geaendert, aber in Altfurt gehoert Spielern schon etwas ("
                + str(zahl) + " Mietvertraege/Shops/Grundstuecke) - nicht eingespielt. Das "
                "Skript ersetzt die Welt und setzt config-Werte; von Hand entscheiden."]
    _sichere(basis / CONFIG, "bauseite")
    lauf = ausfuehren or _fuehre_bauseite_aus
    code, ausgabe = lauf(ordner / BAUSEITE_SKRIPT, basis)
    _bauseite_protokoll(ausgabe)
    if code != 0:
        gescheitert.parent.mkdir(parents=True, exist_ok=True)
        gescheitert.write_text(abdruck, encoding="utf-8")
        return ["Bauseite: Einspielen gescheitert (Code " + str(code) + ") - kein neuer "
                "Versuch mit dieser Lieferung. Ausgabe: data/logs/bauseite-einspielen.log"]
    merker.parent.mkdir(parents=True, exist_ok=True)
    merker.write_text(abdruck, encoding="utf-8")
    return ["Bauseite eingespielt (Altfurt-Lieferung geaendert; Sicherung der config.yml"
            " liegt daneben)."]


def _fuehre_bauseite_aus(skript: Path, basis: Path) -> tuple[int, str]:
    try:
        skript, basis = Path(skript).resolve(), Path(basis).resolve()
        lauf = subprocess.run([sys.executable, "-X", "utf8", str(skript), str(basis)],
                              cwd=str(skript.parent),
                              capture_output=True, text=True, encoding="utf-8",
                              errors="replace", stdin=subprocess.DEVNULL,
                              timeout=FRIST_BAUSEITE, check=False)
    except subprocess.TimeoutExpired:
        return 124, "Frist abgelaufen."
    except OSError as fehler:
        return 127, "Nicht gestartet: " + type(fehler).__name__
    return lauf.returncode, (lauf.stdout or "") + "\n" + (lauf.stderr or "")


def _bauseite_protokoll(ausgabe: str) -> None:
    try:
        datei = Path(get_settings().data_dir) / "logs" / "bauseite-einspielen.log"
        datei.parent.mkdir(parents=True, exist_ok=True)
        datei.write_text(ausgabe, encoding="utf-8", newline="\n")
    except OSError:
        pass


# ------------------------------------------------------------ 2. Config-Schluessel

def _kinder(knoten) -> dict[str, tuple[Any, Any]]:
    """Schluessel -> (Schluesselknoten, Wertknoten) einer Mapping-Ebene."""
    return {str(k.value): (k, v) for k, v in knoten.value}


def _block(knoten) -> bool:
    return isinstance(knoten, yaml.MappingNode) and not knoten.flow_style and bool(knoten.value)


def fehlende_schluessel(live: str, vorgabe: str) -> list[list[str]]:
    """Pfade, die die Vorgabe kennt und die laufende Datei nicht (oberste fehlende Ebene)."""
    funde: list[list[str]] = []

    def gehe(hier, dort, pfad):
        eigene = _kinder(hier)
        for name, (_k, wert) in _kinder(dort).items():
            if name not in eigene:
                funde.append(pfad + [name])
            elif _block(eigene[name][1]) and _block(wert):
                gehe(eigene[name][1], wert, pfad + [name])

    a, b = yaml.compose(live), yaml.compose(vorgabe)
    if _block(a) and _block(b):
        gehe(a, b, [])
    return funde


def _zeilenende(text: str, index: int) -> int:
    """Der Anfang der Zeile nach ``index`` (oder ``index`` selbst, wenn er schon dort steht)."""
    if index <= 0 or index >= len(text):
        return max(0, min(index, len(text)))
    zeilenanfang = text.rfind("\n", 0, index) + 1
    if not text[zeilenanfang:index].strip():
        return zeilenanfang  # Ende eines Blocks: steht schon am naechsten Schluessel
    ende = text.find("\n", index)
    return len(text) if ende < 0 else ende + 1


def _knoten(wurzel, pfad: list[str]):
    knoten = wurzel
    for name in pfad:
        if not isinstance(knoten, yaml.MappingNode):
            return None
        paar = _kinder(knoten).get(name)
        if paar is None:
            return None
        knoten = paar[1]
    return knoten


def _ausschnitt(text: str, wurzel, pfad: list[str]) -> tuple[int, int, int]:
    """(Anfang, Ende, Einzug) des Schluessels samt Kommentarzeilen direkt darueber."""
    eltern = _knoten(wurzel, pfad[:-1])
    schluessel, wert = _kinder(eltern)[pfad[-1]]
    einzug = schluessel.start_mark.column
    anfang = schluessel.start_mark.index - einzug
    while anfang > 0:
        vorher = text.rfind("\n", 0, anfang - 1) + 1
        zeile = text[vorher:anfang - 1]
        if zeile.strip().startswith("#") and len(zeile) - len(zeile.lstrip(" ")) == einzug:
            anfang = vorher
        else:
            break
    ende = _zeilenende(text, wert.end_mark.index)
    ende = _ohne_nachlauf(text, anfang, ende, einzug)
    return anfang, ende, einzug


def _ohne_nachlauf(text: str, anfang: int, ende: int, einzug: int) -> int:
    """Leer- und Kommentarzeilen am Ende, die nicht tiefer stehen, gehoeren dem Naechsten."""
    while ende > anfang:
        vorher = text.rfind("\n", 0, ende - 1) + 1
        zeile = text[vorher:ende].rstrip("\n")
        tief = len(zeile) - len(zeile.lstrip(" "))
        if not zeile.strip() or (zeile.lstrip().startswith("#") and tief <= einzug):
            ende = vorher
        else:
            break
    return ende


def _rueck(zeilen: str, von: int, nach: int) -> str:
    aus = []
    for zeile in zeilen.splitlines(keepends=True):
        if nach >= von:
            aus.append((" " * (nach - von) + zeile) if zeile.strip() else zeile)
        else:
            weg = min(von - nach, len(zeile) - len(zeile.lstrip(" ")))
            aus.append(zeile[weg:])
    return "".join(aus)


def _setze(daten: dict, pfad: list[str], wert) -> None:
    for name in pfad[:-1]:
        daten = daten[name]
    daten[pfad[-1]] = wert


def _hole(daten, pfad: list[str]):
    for name in pfad:
        if not isinstance(daten, dict) or name not in daten:
            return None
        daten = daten[name]
    return daten


VORGABEABGLEICH = (Path(__file__).resolve().parents[2] / "freimarken" / "paper" / "src" / "main"
                   / "java" / "de" / "freimarken" / "paper" / "Vorgabeabgleich.java")


def _java_liste(text: str, name: str) -> list[list[str]]:
    import re

    treffer = re.search(r"List<String> " + name + r" = List\.of\((.*?)\);", text, re.S)
    if not treffer:
        return []
    return [s.split(".") for s in re.findall(r'"([^"]+)"', treffer.group(1))]


def ausnahmen(ordner: Path | None = None) -> tuple[list[list[str]], list[list[str]]]:
    """(Bauseite, Sammlungen) - EINE Quelle mit dem Abgleich des Plugins
    (Vorgabeabgleich.BAUSEITE und .SAMMLUNGEN), dazu jeder Pfad ab Ebene zwei der
    config-altfurt.yml der Lieferung: Was der Installer setzt oder ersetzt, fuellt der
    Manager nicht wieder mit Vorgaben auf."""
    try:
        text = VORGABEABGLEICH.read_text(encoding="utf-8")
    except OSError:
        text = ""
    bau, sammlungen = _java_liste(text, "BAUSEITE"), _java_liste(text, "SAMMLUNGEN")
    datei = (ordner or bauseite_ordner()) / "config-altfurt.yml"
    try:
        bau += [p.split(".") for p in _alle_pfade(yaml.compose(datei.read_text(
            encoding="utf-8")), []) if p.count(".") >= 1]
    except (OSError, yaml.YAMLError):
        pass
    return bau, sammlungen


def _passt(pfad: list[str], muster: list[str]) -> bool:
    return len(pfad) == len(muster) and all(m in ("*", p) for p, m in zip(pfad, muster))


def ausgenommen(pfad: list[str], bau: list[list[str]], sammlungen: list[list[str]]) -> bool:
    if any(_passt(pfad[:len(m)], m) for m in bau):
        return True  # die Bauseite selbst oder darunter
    return any(_passt(pfad[:-1], m) for m in sammlungen)  # ein ganzer Eintrag


def ergaenze_schluessel(live: str, vorgabe: str, bekannt: set[str],
                        ausnahme=None) -> tuple[str, list[str]]:
    """Fehlende, noch nie angebotene Schluessel samt Kommentar aus der Vorgabe eintragen.
    ``ausnahme(pfad)``: True heisst, dieser Pfad bleibt aus (Bauseite, Sammlungseintrag)."""
    pfade = [p for p in fehlende_schluessel(live, vorgabe) if ".".join(p) not in bekannt
             and not (ausnahme and ausnahme(p))]
    if not pfade:
        return live, []
    w_live, w_vor = yaml.compose(live), yaml.compose(vorgabe)
    erwartet = yaml.safe_load(live)
    vorgabe_daten = yaml.safe_load(vorgabe)
    stellen = []
    genommen = []
    for pfad in pfade:
        try:
            wert = _hole(vorgabe_daten, pfad)
            if wert is None or _hole(erwartet, pfad[:-1]) is None and pfad[:-1]:
                continue  # Schluessel, die kein Text sind (Zahl, ja/nein): nicht anfassen
            anfang, ende, einzug = _ausschnitt(vorgabe, w_vor, pfad)
        except (KeyError, TypeError, IndexError, AttributeError):
            continue
        stueck = vorgabe[anfang:ende]
        if not stueck.endswith("\n"):
            stueck += "\n"
        eltern = _knoten(w_live, pfad[:-1])
        letzter_k, letzter_w = eltern.value[-1]
        ziel_einzug = letzter_k.start_mark.column
        stelle = _ohne_nachlauf(live, letzter_k.start_mark.index,
                                _zeilenende(live, letzter_w.end_mark.index), ziel_einzug)
        if stelle > 0 and live[stelle - 1] != "\n":
            stueck = "\n" + stueck
        stellen.append((stelle, _rueck(stueck, einzug, ziel_einzug)))
        _setze(erwartet, pfad, wert)
        genommen.append(pfad)
    neu = live
    for stelle, einschub in sorted(stellen, key=lambda s: s[0], reverse=True):
        neu = neu[:stelle] + einschub + neu[stelle:]
    if yaml.safe_load(neu) != erwartet:
        raise ValueError("Die config.yml haette danach einen anderen Inhalt")
    return neu, [".".join(p) for p in genommen]


def lies_ausgemustert(datei: Path = AUSGEMUSTERT) -> list[dict[str, Any]]:
    try:
        daten = yaml.safe_load(datei.read_text(encoding="utf-8")) or {}
    except (OSError, yaml.YAMLError):
        return []
    return [e for e in (daten.get("schluessel") or []) if isinstance(e, dict) and e.get("pfad")]


def entferne_ausgemustert(live: str, vorgabe: str,
                          liste: list[dict[str, Any]]) -> tuple[str, list[str]]:
    """Entfernt jeden gelisteten Schluessel, den die Vorgabe nicht mehr kennt und dessen
    Werte zu ``nur-wenn`` passen (sonst hat der Betreiber den Namen neu belegt)."""
    vorgabe_daten = yaml.safe_load(vorgabe) or {}
    neu, weg = live, []
    for eintrag in liste:
        pfad = str(eintrag["pfad"]).split(".")
        if _hole(vorgabe_daten, pfad) is not None:
            continue
        daten = yaml.safe_load(neu) or {}
        wert = _hole(daten, pfad)
        if wert is None:
            continue
        bedingung = eintrag.get("nur-wenn") or {}
        if bedingung and not (isinstance(wert, dict)
                              and all(wert.get(k) == v for k, v in bedingung.items())):
            continue
        anfang, ende, _ = _ausschnitt(neu, yaml.compose(neu), pfad)
        kandidat = neu[:anfang] + neu[ende:]
        erwartet = daten
        eltern = _hole(erwartet, pfad[:-1]) if pfad[:-1] else erwartet
        del eltern[pfad[-1]]
        if yaml.safe_load(kandidat) != erwartet:
            raise ValueError("Die config.yml haette danach einen anderen Inhalt")
        neu = kandidat
        weg.append(".".join(pfad))
    return neu, weg


def _vorgabe_aus_jar(jar: Path) -> str:
    with zipfile.ZipFile(jar) as offen:
        return offen.read("config.yml").decode("utf-8").replace("\r\n", "\n")


def schluessel_vor_dem_start(server) -> list[str]:
    basis = Path(str(server.base_path))
    config, jar = basis / CONFIG, basis / JAR
    if not config.is_file() or not jar.is_file():
        return []
    try:
        roh = config.read_bytes().decode("utf-8")
        nl = "\r\n" if "\r\n" in roh else "\n"
        live = roh.replace("\r\n", "\n")
        vorgabe = _vorgabe_aus_jar(jar)
        merker = basis / SCHLUESSEL_DATEI
        try:
            bekannt = set(merker.read_text(encoding="utf-8").split())
        except OSError:
            # Erster Lauf: Welches Jar zuletzt lief, ist unbekannt. Nichts eintragen - sonst
            # stuende jede alte Vorgabe als scheinbarer Betreiberwert in der Datei und kein
            # spaeteres Update erreichte sie mehr.
            bekannt = set(_alle_pfade(yaml.compose(vorgabe), []))
        bau, sammlungen = ausnahmen()
        # Einmal-Nachtraege gehen NUR ueber ihren eigenen Schritt (mit ihren Bedingungen).
        einmal = [m.split(".") for m in _einmal_pfade(lies_nachtraege())]
        neu, dazu = ergaenze_schluessel(live, vorgabe, bekannt,
                                        lambda p: ausgenommen(p, bau, sammlungen)
                                        or any(_passt(p, m) for m in einmal))
        neu, weg = entferne_ausgemustert(neu, vorgabe, lies_ausgemustert())
        if neu != live:
            _sichere(config, "schluessel")
            config.write_bytes(neu.replace("\n", nl).encode("utf-8"))
        alle = bekannt | set(_alle_pfade(yaml.compose(vorgabe), []))
        if alle != bekannt or not merker.is_file():
            merker.parent.mkdir(parents=True, exist_ok=True)
            merker.write_text("\n".join(sorted(alle)) + "\n", encoding="utf-8", newline="\n")
    except Exception as fehler:  # noqa: BLE001 - nur die ART: in der Datei steht das Kennwort
        return ["config.yml: neue Schluessel nicht eingetragen (" + type(fehler).__name__
                + ") - der Server startet mit der bisherigen Datei."]
    zeilen = []
    if dazu:
        zeilen.append("config.yml: " + str(len(dazu)) + " neue Schluessel aus der Vorgabe: "
                      + ", ".join(dazu[:20]) + (" ..." if len(dazu) > 20 else ""))
    if weg:
        zeilen.append("config.yml: ausgemustert und entfernt: " + ", ".join(weg))
    return zeilen


def _alle_pfade(knoten, pfad: list[str]) -> list[str]:
    aus = []
    if isinstance(knoten, yaml.MappingNode):
        for name, (_k, wert) in _kinder(knoten).items():
            aus.append(".".join(pfad + [name]))
            aus += _alle_pfade(wert, pfad + [name])
    return aus


# ------------------------------------------------------ 2b. Einmalige Nachtraege

# Je Server: welche Einmal-Nachtraege erledigt sind (eingetragen, schon vorhanden oder
# nicht moeglich). Eine Zeile je Pfad. Gestrichen = bleibt gestrichen.
NACHTRAG_DATEI = "plugins/Freimarken/manager-nachgetragen.txt"


def lies_nachtraege(datei: Path = AUSGEMUSTERT) -> list[dict[str, Any]]:
    """Abschnitt ``einmalig-nachtragen`` - nur Eintraege mit pfad UND (wert ODER
    ``aus-vorgabe``)."""
    try:
        daten = yaml.safe_load(datei.read_text(encoding="utf-8")) or {}
    except (OSError, yaml.YAMLError):
        return []
    return [e for e in (daten.get("einmalig-nachtragen") or [])
            if isinstance(e, dict) and e.get("pfad") and ("wert" in e or e.get("aus-vorgabe"))]


def _stern(muster: str, pfad: list[str]) -> str:
    """``muster`` mit den Namen aus ``pfad`` an den Stellen seiner ``*``."""
    teile = muster.split(".")
    return ".".join(pfad[i] if t == "*" and i < len(pfad) else t for i, t in enumerate(teile))


def entfalte_nachtraege(liste: list[dict[str, Any]], vorgabe: str | None
                        ) -> list[dict[str, Any]]:
    """``aus-vorgabe``-Eintraege [K42] werden konkret: je Pfad der Vorgabe des Jars, der zum
    Muster passt (``*`` = genau ein Name), ein Eintrag mit dem Wert der Vorgabe - der Wert
    steht so nur an EINER Stelle. Ohne Vorgabe (kein Jar) fallen sie fuer diesen Start weg.
    Fehlt ein Eintrag, den ein ``*`` meint (gestrichene Welt), wird still vermerkt."""
    aus: list[dict[str, Any]] = []
    daten = pfade = None
    for eintrag in liste:
        if not eintrag.get("aus-vorgabe"):
            aus.append(eintrag)
            continue
        if vorgabe is None:
            continue
        if daten is None:
            daten = yaml.safe_load(vorgabe) or {}
            pfade = [p.split(".") for p in _alle_pfade(yaml.compose(vorgabe), [])]
        muster = str(eintrag["pfad"]).split(".")
        for pfad in pfade:
            if not _passt(pfad, muster) or _hole(daten, pfad) is None:
                continue
            konkret = dict(eintrag, pfad=".".join(pfad), wert=_hole(daten, pfad))
            konkret.pop("aus-vorgabe", None)
            if eintrag.get("im-eintrag"):
                konkret["im-eintrag"] = _stern(str(eintrag["im-eintrag"]), pfad)
                konkret["still"] = "*" in str(eintrag["im-eintrag"])
            aus.append(konkret)
    return aus


def _einmal_pfade(liste: list[dict[str, Any]]) -> set[str]:
    """Die Pfade selbst und jede Ebene zwischen Eintrag (``im-eintrag``) und Pfad."""
    aus: set[str] = set()
    for eintrag in liste:
        pfad = str(eintrag["pfad"]).split(".")
        anker = len(str(eintrag.get("im-eintrag") or "").split(".")) \
            if eintrag.get("im-eintrag") else 0
        for ende in range(max(anker + 1, 1), len(pfad) + 1):
            aus.add(".".join(pfad[:ende]))
    return aus


def _steht(daten, pfad: list[str]) -> bool:
    """Steht der Pfad mit einem nicht leeren Wert da? ``stationen: {}`` steht NICHT."""
    wert = _hole(daten, pfad)
    return wert is not None and wert != {} and wert != [] and wert != ""


def _da(daten, pfad: list[str]) -> bool:
    for name in pfad:
        if not isinstance(daten, dict) or name not in daten:
            return False
        daten = daten[name]
    return True


def nachtrage_einmalig(live: str, liste: list[dict[str, Any]], erledigt: set[str]
                       ) -> tuple[str, list[str], list[str], list[str]]:
    """(neuer Text, eingetragene Pfade, Meldungen, neu erledigte Pfade).

    Je Eintrag genau einmal: Ist der Pfad vermerkt, geschieht nichts mehr - auch wenn der
    Betreiber die Zeile spaeter streicht. Steht er schon da (welcher Wert auch immer), wird
    nur vermerkt. Fehlt eine Bedingung (``braucht``, nicht leer), kommt eine Meldung ohne
    Vermerk: Der naechste Start versucht es wieder. Fehlt der Eintrag (``im-eintrag``) oder
    ist der Ort kein Block, kommt EINE Meldung, und es wird vermerkt (von Hand)."""
    neu = live
    dazu: list[str] = []
    meldungen: list[str] = []
    vermerkt: list[str] = []
    for eintrag in liste:
        name = str(eintrag["pfad"])
        if name in erledigt or name in vermerkt:
            continue
        pfad = name.split(".")
        daten = yaml.safe_load(neu) or {}
        if _da(daten, pfad):
            vermerkt.append(name)
            continue
        anker = str(eintrag.get("im-eintrag") or "")
        if anker and not isinstance(_hole(daten, anker.split(".")), dict):
            if not eintrag.get("still"):  # gestrichener Sammlungseintrag: bewusst
                meldungen.append("config.yml: " + name + " nicht nachgetragen - " + anker
                                 + " fehlt (von Hand entscheiden; kommt nicht wieder).")
            vermerkt.append(name)
            continue
        fehlt = [b for b in (eintrag.get("braucht") or []) if not _steht(daten, str(b).split("."))]
        if fehlt:
            meldungen.append("config.yml: " + name + " noch NICHT nachgetragen - erst muss "
                             + ", ".join(fehlt) + " gefuellt sein (der naechste Start prueft "
                             "wieder).")
            continue
        wurzel = yaml.compose(neu)
        tief = 0
        while tief < len(pfad) - 1 and _da(daten, pfad[:tief + 1]):
            tief += 1
        eltern = _knoten(wurzel, pfad[:tief])
        if not _block(eltern):
            meldungen.append("config.yml: " + name + " nicht nachgetragen - "
                             + (".".join(pfad[:tief]) or "die Datei") + " ist kein Block "
                             "(etwa {}): von Hand eintragen; kommt nicht wieder.")
            vermerkt.append(name)
            continue
        wert: Any = eintrag["wert"]
        for teil in reversed(pfad[tief + 1:]):
            wert = {teil: wert}
        stueck = yaml.safe_dump({pfad[tief]: wert}, default_flow_style=False,
                                allow_unicode=True, sort_keys=False)
        letzter_k, letzter_w = eltern.value[-1]
        einzug = letzter_k.start_mark.column
        stelle = _ohne_nachlauf(neu, letzter_k.start_mark.index,
                                _zeilenende(neu, letzter_w.end_mark.index), einzug)
        einschub = (" " * einzug + "# Vom Manager einmal nachgetragen " + time.strftime("%Y-%m-%d")
                    + " (app/assets/ausgemustert.yml).\n" + _rueck(stueck, 0, einzug))
        if stelle > 0 and neu[stelle - 1] != "\n":
            einschub = "\n" + einschub
        kandidat = neu[:stelle] + einschub + neu[stelle:]
        erwartet = daten
        _setze_neu(erwartet, pfad, eintrag["wert"])
        if yaml.safe_load(kandidat) != erwartet:
            raise ValueError("Die config.yml haette danach einen anderen Inhalt")
        neu = kandidat
        dazu.append(name)
        vermerkt.append(name)
    return neu, dazu, meldungen, vermerkt


def _setze_neu(daten: dict, pfad: list[str], wert) -> None:
    for name in pfad[:-1]:
        daten = daten.setdefault(name, {})
    daten[pfad[-1]] = wert


def nachtrag_vor_dem_start(server, *, liste=None) -> list[str]:
    """Einmal-Nachtraege aus ``ausgemustert.yml`` - auch beim ersten Lauf und in
    vorhandenen Sammlungseintraegen (dort fuellt sonst nichts auf). Sicherung vorher;
    vermerkt wird erst, wenn die Datei geschrieben ist."""
    basis = Path(str(server.base_path))
    config = basis / CONFIG
    if not config.is_file():
        return []
    liste = lies_nachtraege() if liste is None else liste
    if not liste:
        return []
    if any(e.get("aus-vorgabe") for e in liste):
        try:
            vorgabe = _vorgabe_aus_jar(basis / JAR)
        except Exception:  # noqa: BLE001 - kein Jar: diese Eintraege beim naechsten Start
            vorgabe = None
        liste = entfalte_nachtraege(liste, vorgabe)
    merker = basis / NACHTRAG_DATEI
    try:
        erledigt = set(merker.read_text(encoding="utf-8").split())
    except OSError:
        erledigt = set()
    try:
        roh = config.read_bytes().decode("utf-8")
        nl = "\r\n" if "\r\n" in roh else "\n"
        live = roh.replace("\r\n", "\n")
        neu, dazu, meldungen, vermerkt = nachtrage_einmalig(live, liste, erledigt)
        if neu != live:
            _sichere(config, "nachtrag")
            config.write_bytes(neu.replace("\n", nl).encode("utf-8"))
        if vermerkt:
            merker.parent.mkdir(parents=True, exist_ok=True)
            merker.write_text("\n".join(sorted(erledigt | set(vermerkt))) + "\n",
                              encoding="utf-8", newline="\n")
    except Exception as fehler:  # noqa: BLE001 - nur die ART: in der Datei steht das Kennwort
        return ["config.yml: Einmal-Nachtrag gescheitert (" + type(fehler).__name__
                + ") - der Server startet mit der bisherigen Datei."]
    zeilen = list(meldungen)
    for name in dazu:
        wert = next(e["wert"] for e in liste if str(e["pfad"]) == name)
        if isinstance(wert, (dict, list)):
            wert = "(" + str(len(wert)) + " Eintraege)"
        zeilen.append("config.yml: einmal nachgetragen " + name + ": " + str(wert))
    return zeilen


# ------------------------------------------------------------- 3. Weltartwechsel

WELTARTEN = "plugins/Freimarken/manager-weltarten.yml"
# Was Spielern in einer Welt gehoert oder von ihnen dort steht (Tabellen mit Spalte welt).
VERGEBEN_TABELLEN = ("parzellen", "grundstuecke", "kistenshop", "heimat_punkte")
NAMENSRAUM = "freimarken"


def lies_weltartwechsel(datei: Path = AUSGEMUSTERT) -> dict[str, dict[str, Any]]:
    try:
        daten = yaml.safe_load(datei.read_text(encoding="utf-8")) or {}
    except (OSError, yaml.YAMLError):
        return {}
    return {str(e["welt"]): e for e in (daten.get("weltartwechsel") or [])
            if isinstance(e, dict) and e.get("welt") and e.get("nach") and e.get("seit")}


def _weltordner(basis: Path, welt: str) -> Path:
    from app.services import properties_service

    eigenschaften = basis / "server.properties"
    werte = properties_service.lies_alle(eigenschaften) if eigenschaften.is_file() else {}
    return basis / (werte.get("level-name") or "world") / "dimensions" / NAMENSRAUM / welt


def _entstanden(ordner: Path) -> float:
    info = ordner.stat()
    return float(getattr(info, "st_birthtime", info.st_ctime))


def _vergeben(server, welt: str) -> int:
    """Grundstuecke und Parzellen in dieser Welt - wirft, wenn die Datenbank nicht antwortet."""
    from app.services import freimarken_db_service

    werte = {"lang": NAMENSRAUM + ":" + welt, "kurz": welt}
    zahl = 0
    for tabelle in VERGEBEN_TABELLEN:
        zeilen = freimarken_db_service.frage(
            server, "SELECT COUNT(*) AS n FROM " + tabelle
                    + " WHERE welt IN (%(lang)s, %(kurz)s)", werte)
        zahl += int(zeilen[0]["n"]) if zeilen else 0
    return zahl


def weltart_vor_dem_start(server, *, vergeben=None, wechsel=None) -> list[str]:
    """Passt die Art einer Welt nicht zu ihrem Ordner, kommt der Ordner beiseite."""
    basis = Path(str(server.base_path))
    config = basis / CONFIG
    if not config.is_file():
        return []
    welten = (yaml.safe_load(config.read_text(encoding="utf-8")) or {}).get("welten") or {}
    arten = {str(n): str((e or {}).get("art") or "") for n, e in welten.items()
             if isinstance(e, dict)}
    merker = basis / WELTARTEN
    try:
        gemerkt = yaml.safe_load(merker.read_text(encoding="utf-8")) or {}
    except (OSError, yaml.YAMLError):
        gemerkt = {}
    wechsel = lies_weltartwechsel() if wechsel is None else wechsel
    zeilen: list[str] = []
    neu = dict(gemerkt)
    for welt, art in arten.items():
        ordner = _weltordner(basis, welt)
        if not ordner.is_dir():
            neu[welt] = art
            continue
        alt = gemerkt.get(welt)
        if alt is None:
            bekannt = wechsel.get(welt)
            seit = time.mktime(time.strptime(str(bekannt["seit"]), "%Y-%m-%d")) \
                if bekannt else None
            if not (bekannt and art == str(bekannt["nach"]) and _entstanden(ordner) < seit):
                neu[welt] = art
                continue
            alt = str(bekannt.get("von") or "?")
        if alt == art:
            continue
        bekannt = wechsel.get(welt)
        if not (bekannt and art == str(bekannt["nach"]) and alt == str(bekannt.get("von"))):
            # Nur gelistete Wechsel geschehen selbst; jeder andere ist eine Meldung.
            zeilen.append("Welt " + welt + ": Art " + alt + " -> " + art + " - der Ordner "
                          "bleibt. Ein Wechsel, den app/assets/ausgemustert.yml nicht nennt, "
                          "geschieht nicht von selbst (sonst Welt aus zwei Haelften).")
            continue
        try:
            zahl = (vergeben or _vergeben)(server, welt)
        except Exception as fehler:  # noqa: BLE001
            zeilen.append("Welt " + welt + ": Art " + alt + " -> " + art + ", aber die "
                          "Datenbank antwortet nicht (" + type(fehler).__name__ + ") - der "
                          "Ordner bleibt; der naechste Start prueft wieder.")
            continue
        if zahl:
            zeilen.append("Welt " + welt + ": Art " + alt + " -> " + art + ", aber dort sind "
                          + str(zahl) + " Grundstuecke/Parzellen vergeben - der Ordner bleibt "
                          "(von Hand entscheiden, sonst entsteht eine Welt aus zwei Haelften).")
            continue
        ziel = basis / ("weltart-alt-" + welt + "-" + _stempel())
        shutil.move(str(ordner), str(ziel))
        neu[welt] = art
        zeilen.append("Welt " + welt + ": Art " + alt + " -> " + art + " - alter Ordner "
                      "beiseitegelegt (" + ziel.name + "), die Welt entsteht beim Start neu.")
    if neu != gemerkt:
        merker.parent.mkdir(parents=True, exist_ok=True)
        merker.write_text(yaml.safe_dump(neu, sort_keys=True), encoding="utf-8", newline="\n")
    return zeilen


# ------------------------------------------------------------------- Der Haken

def vor_dem_start(db, server) -> list[str]:
    """Haken in process_service.start_server, nach dem Jar-Schritt. Wirft nie."""
    if not getattr(server, "freimarken_enabled", False):
        return []
    zeilen: list[str] = []
    # Reihenfolge: Die Bauseite traegt rundgang.stationen ein, der Nachtrag fragt danach.
    for schritt in (bauseite_vor_dem_start, schluessel_vor_dem_start, nachtrag_vor_dem_start,
                    weltart_vor_dem_start):
        try:
            zeilen += schritt(server)
        except Exception as fehler:  # noqa: BLE001 - jeder Schritt scheitert fuer sich
            zeilen.append(schritt.__name__ + " gescheitert (" + type(fehler).__name__ + ").")
    if zeilen:
        _protokolliere(server, zeilen)
    return zeilen


def stand(server) -> list[tuple[str, str]]:
    """Fuer den Startcheck: (Schritt, Stand) - nur lesen."""
    basis = Path(str(server.base_path))
    abdruck = bauseite_abdruck(bauseite_ordner())
    try:
        gemerkt = (basis / BAUSEITE_STAND).read_text(encoding="utf-8").strip()
    except OSError:
        gemerkt = ""
    if abdruck is None:
        bau = "keine Lieferung unter data/" + BAUSEITE_ORDNER + "/"
    elif gemerkt == abdruck:
        bau = "eingespielt, Lieferung unveraendert"
    else:
        bau = ("wird vor dem naechsten Start eingespielt, wenn in Altfurt noch nichts "
               "Spielern gehoert")
    schluessel = ("Manager hat die Vorgabe-Schluessel schon abgeglichen"
                  if (basis / SCHLUESSEL_DATEI).is_file()
                  else "wird vor dem naechsten Start abgeglichen")
    welten = ("Art je Welt gemerkt; ein Wechsel legt den alten Ordner vor dem Start "
              "beiseite (nur ohne vergebene Grundstuecke)"
              if (basis / WELTARTEN).is_file() else "wird vor dem naechsten Start geprueft")
    return [("Bauseite", bau), ("Neue config-Schluessel", schluessel), ("Weltarten", welten)]
