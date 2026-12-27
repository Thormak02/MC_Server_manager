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
   ``dazu`` [Merge 45]: statt ``wert`` ein Eintrag, der einer Blockliste angehaengt wird
   (``team.rollen.<rolle>.rechte``) - ein Wert je Eintrag, vermerkt als ``pfad[wert]``; steht
   er schon da, wird nur vermerkt; fehlt die Rolle oder ist die Liste keine Blockliste, kommt
   EINE Meldung (vermerkt, nichts geschrieben).
0. WELTUMZUG [U44, Nutzerentscheid 12.12.2026], VOR allen anderen: Was ``weltumzug`` in
   ``ausgemustert.yml`` nennt, zieht um - config.yml, tore.yml und sprache.yml textweise
   (Kommentare bleiben), dazu Weltordner, BlueMap-Karte und die Merker des Managers. Nur
   wenn das Jar die Welt schon unter dem neuen Namen fuehrt.
3. CODEGEHEIMNIS [S48, Nutzerentscheid 13.12.2026]: das gemeinsame Geheimnis der Verknuepf-
   und Gutscheincodes (``code_geheimnis_service``) - einmal angelegt, nie ersetzt, vor jedem
   Start nach ``plugins/Freimarken/code.geheimnis`` und in die Zugangsdatei der Spielerseite.
   Das Protokoll nennt den Wert nie.
2c. GEGNER.YML [Q45]: Die Gegner stehen in einer eigenen Datei. Fehlt sie, legt der Manager
   sie aus dem Jar an; sonst kommen neue Schluessel eines neuen Jars dazu wie bei der
   config.yml (eigener Merker ``GEGNER_SCHLUESSEL``: geloeschte Arten kommen nicht wieder).
"""
from __future__ import annotations

import re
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
# [R59] Schreibt wartung_service nach einer Ruecklieferung (dort derselbe Wert); ab dann
# spielt die Bauseite nicht mehr automatisch ein.
RUECKGABE_STAND = "plugins/Freimarken/welt-rueckgabe.txt"
# Der Abdruck einer Lieferung, mit der das Skript scheiterte: kein zweiter Lauf damit (jeder
# Lauf legt die Welt altfurt erneut beiseite). Datei loeschen oder Lieferung aendern.
BAUSEITE_FEHLSCHLAG = "plugins/Freimarken/bauseite-gescheitert.txt"
SCHLUESSEL_DATEI = "plugins/Freimarken/manager-schluessel.txt"
# [Q45] Die Gegnerdatei: eigener Abgleich, eigener Merker.
GEGNER = "plugins/Freimarken/gegner.yml"
GEGNER_EINTRAG = "gegner.yml"
GEGNER_SCHLUESSEL = "plugins/Freimarken/manager-gegner-schluessel.txt"
BAUSEITE_ORDNER = "altfurt"
BAUSEITE_SKRIPT = "altfurt_einspielen.py"
BAUSEITE_WELT = "altfurt"
# Vertraege ohne Spalte welt: Tabelle -> der config-Schluessel, der ihre Welt nennt. Ihre
# Zeilen zaehlen nur, wenn diese Welt Altfurt ist (live, sonst die Vorgabe des Jars; nicht
# lesbar = zaehlt) [K42, Befund E41]. Mit Spalte welt zaehlt VERGEBEN_TABELLEN
# (Weltartwechsel) - eine Regel.
BAUSEITE_MIETE = {"ladenmiete": "laeden.welt", "hausmiete": "hausmiete.welt"}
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
    Zeitstempel: Eine neu kopierte, gleiche Lieferung ersetzt die Welt altfurt nicht. Die
    Regel steht EINMAL in ``eingang_service.ordner_abdruck`` [R58]: Werkzeug, Zwischenstaende
    und die Fertig-Marke des Eingangs zaehlen nicht."""
    from app.services import eingang_service

    if not (ordner / BAUSEITE_SKRIPT).is_file():
        return None
    return eingang_service.ordner_abdruck(ordner)


def _bund_kaesten(ordner: Path | None = None) -> list[tuple[int, int, int, int]]:
    """Die Kaesten aus ``shop.bund-einlesen.orte`` der Lieferung (config-altfurt.yml), die
    in Altfurt liegen: (x, y, z, radius). Genau dort raeumt das Plugin nach dem Einspielen
    veraltete Bundshops ab (Shopwache.raeumeAlteBundshops). Liest wie das Plugin
    (Bundeinlesung.orte): Weltname getrimmt, klein, ohne Namensraum; radius 1 bis 64. Was
    sich nicht lesen laesst, faellt weg - dann zaehlen seine Bundshops mit (im Zweifel ja)."""
    datei = (ordner or bauseite_ordner()) / "config-altfurt.yml"
    try:
        daten = yaml.safe_load(datei.read_bytes().decode("utf-8")) or {}
        orte = _hole(daten, ["shop", "bund-einlesen", "orte"])
    except Exception:  # noqa: BLE001 - unlesbar: kein Kasten, alle Bundshops zaehlen
        return []
    if not isinstance(orte, dict):
        return []
    kaesten: list[tuple[int, int, int, int]] = []
    for ort in orte.values():
        if not isinstance(ort, dict):
            continue
        welt = str(ort.get("welt") or "").strip().lower()
        if welt.startswith(NAMENSRAUM + ":"):
            welt = welt[len(NAMENSRAUM) + 1:]
        werte = [ort.get(k) for k in ("x", "y", "z", "radius")]
        if welt != BAUSEITE_WELT or not all(isinstance(w, int) and not isinstance(w, bool)
                                            for w in werte):
            continue
        if 1 <= werte[3] <= 64:
            kaesten.append((werte[0], werte[1], werte[2], werte[3]))
    return kaesten


def _bauseite_besitz(server, ordner: Path | None = None) -> int:
    """Was Spielern in Altfurt gehoert - wirft, wenn die Datenbank nicht antwortet.

    Bundshops IN DEN KAESTEN von ``shop.bund-einlesen.orte`` der Lieferung zaehlen NICHT
    [R59]: Sie gehoeren niemandem (besitzer NULL), seit R59 legt schon der erste Start sie
    selbst an, und was von ihnen nach dem Einspielen nicht mehr zur Welt passt, baut das
    Plugin dort beim Einlesen ab (Bundeinlesung, Shopwache.raeumeAlteBundshops). Zaehlten
    sie, sperrte jede spaetere Lieferung sich selbst aus. Ein Bundshop AUSSERHALB dieser
    Kaesten zaehlt weiter: Dort raeumt niemand, und seine Zeile bliebe ohne Schild stehen."""
    from app.services import freimarken_db_service

    zahl = _vergeben(server, BAUSEITE_WELT, bund_kaesten=_bund_kaesten(ordner))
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
                    "Versuch (data/logs/bauseite-einspielen.log). Lieferung ändern oder "
                    + BAUSEITE_FEHLSCHLAG + " löschen."]
    except OSError:
        pass
    rueckgabe = basis / RUECKGABE_STAND
    if rueckgabe.is_file():
        # [R59-Pruefung] Altfurt kam zuletzt aus einer Wartungspause (Entscheid 22.12.: nach
        # der Eroeffnung aendert sich Altfurt NUR so). Eine neue gerechnete Lieferung ersetzte
        # die bearbeitete Welt - womoeglich im selben Start, gleich nach der Ruecklieferung.
        return ["Bauseite: Lieferung geändert, aber seit einer Rücklieferung aus der "
                "Wartungspause (" + RUECKGABE_STAND + ") spielt der Manager keine Lieferung "
                "mehr automatisch ein - Änderungen an Altfurt laufen über die "
                "Wartungspause. Nur VOR der Eröffnung (etwa nach einem Probelauf der "
                "Wartungspause): diese Datei und " + BAUSEITE_STAND + " löschen, dann "
                "spielt der nächste Start ein."]
    try:
        zahl = besitz(server) if besitz else _bauseite_besitz(server, ordner)
    except Exception as fehler:  # noqa: BLE001
        return ["Bauseite: Lieferung geändert, aber die Datenbank antwortet nicht ("
                + type(fehler).__name__ + ") - nicht eingespielt; der nächste Start prüft "
                "wieder."]
    if zahl:
        zeilen = ["Bauseite: Lieferung geändert, aber in Altfurt gehört Spielern schon etwas ("
                  + str(zahl) + " Mietverträge/Shops/Grundstücke) - nicht eingespielt. Das "
                  "Skript ersetzt die Welt und setzt config-Werte; von Hand entscheiden."]
        if besitz is None:
            # [R60] Was genau zaehlt - sonst sucht der Betreiber blind. ZWEI WEGE: /shop
            # loesen ueberspringt Bundshops (Shopabbau.betroffen). Die gehen nur ueber ihren
            # Traegerblock weg: Ein Linksklick aufs Schild ist ein Verkauf (Shopklick
            # verbraucht ihn), das Schild selbst laesst sich nie abschlagen.
            try:
                stellen = _bauseite_besitz_stellen(server, ordner)
            except Exception as fehler:  # noqa: BLE001 - nur die Erklaerung fehlt dann
                stellen = ["(nicht lesbar: " + type(fehler).__name__ + ")"]
            zeilen += ["Bauseite: gezählt: " + s for s in stellen]
            if zahl > len(stellen):
                zeilen.append("Bauseite: ... und weitere (je Art höchstens "
                              + str(_BESITZ_NENNEN) + " genannt).")
            if any(s.endswith("(Spielershop)") for s in stellen):
                zeilen.append("Bauseite: Einen Spielershop löst das Team im Spiel, in seiner "
                              "Welt stehend, mit /shop loesen <x> <y> <z> bestaetigen (Recht "
                              "freimarken.verwalten).")
            if any("(Bundshop" in s for s in stellen):
                zeilen.append("Bauseite: Einen Bundshop löst dieser Befehl nicht: im Spiel "
                              "im Kreativmodus den Block abbauen, der das Schild an dieser "
                              "Stelle trägt (stehendes Schild: der Block darunter), nicht das "
                              "Schild selbst - ein Klick darauf handelt (Recht "
                              "freimarken.shop.bund). Fehlt das Schild, vorher dort eines "
                              "setzen: /execute in <Welt> run setblock <x> <y> <z> oak_sign")
            zeilen.append("Bauseite: Ist nichts mehr gezählt, spielt der nächste Start "
                          "Altfurt ein.")
        return zeilen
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
    return ["Bauseite eingespielt (Altfurt-Lieferung geändert; Sicherung der config.yml"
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
        raise ValueError("Die config.yml hätte danach einen anderen Inhalt")
    return neu, [".".join(p) for p in genommen]


def lies_ausgemustert(datei: Path = AUSGEMUSTERT) -> list[dict[str, Any]]:
    try:
        daten = yaml.safe_load(datei.read_text(encoding="utf-8")) or {}
    except (OSError, yaml.YAMLError):
        return []
    return [e for e in (daten.get("schluessel") or []) if isinstance(e, dict) and e.get("pfad")]


def _ohne_leere(wert: Any) -> Any:
    """Leere Abschnitte ({} und null) gelten als gleich - nur zum Vergleichen."""
    if isinstance(wert, dict):
        rest = {k: _ohne_leere(v) for k, v in wert.items()}
        return {k: v for k, v in rest.items() if v not in (None, {})}
    return wert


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
        # [R50 G50] Bleibt der Abschnitt leer zurueck, liest YAML ihn als null statt {}:
        # dasselbe, nur anders geschrieben - kein Grund abzubrechen.
        if _ohne_leere(yaml.safe_load(kandidat)) != _ohne_leere(erwartet):
            raise ValueError("Die config.yml hätte danach einen anderen Inhalt")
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
        return ["config.yml: neue Schlüssel nicht eingetragen (" + type(fehler).__name__
                + ") - der Server startet mit der bisherigen Datei."]
    zeilen = []
    if dazu:
        zeilen.append("config.yml: " + str(len(dazu)) + " neue Schlüssel aus der Vorgabe: "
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


# ------------------------------------------------------------- 2c. gegner.yml

def gegner_vor_dem_start(server) -> list[str]:
    """Legt gegner.yml aus dem Jar an oder traegt neue Schluessel des Jars nach [Q45].

    Dieselbe Regel wie fuer die config.yml (``ergaenze_schluessel``): nur seit dem zuletzt
    gesehenen Jar NEUE Pfade, samt Kommentar; der erste Lauf merkt sich nur die Pfade.
    Arten, Welten und Beutetabellen sind Mappings nach Namen - eine neue Art eines neuen
    Jars kommt so an, eine vom Betreiber geloeschte nicht wieder."""
    basis = Path(str(server.base_path))
    datei, jar = basis / GEGNER, basis / JAR
    if not jar.is_file():
        return []
    try:
        with zipfile.ZipFile(jar) as offen:
            try:
                vorgabe = offen.read(GEGNER_EINTRAG).decode("utf-8").replace("\r\n", "\n")
            except KeyError:
                return []  # dieses Jar kennt noch keine Gegner
        merker = basis / GEGNER_SCHLUESSEL
        alle = set(_alle_pfade(yaml.compose(vorgabe), []))
        if not datei.is_file():
            datei.parent.mkdir(parents=True, exist_ok=True)
            datei.write_bytes(vorgabe.encode("utf-8"))
            merker.write_text("\n".join(sorted(alle)) + "\n", encoding="utf-8", newline="\n")
            return ["gegner.yml: aus dem Jar angelegt."]
        roh = datei.read_bytes().decode("utf-8")
        nl = "\r\n" if "\r\n" in roh else "\n"
        live = roh.replace("\r\n", "\n")
        try:
            bekannt = set(merker.read_text(encoding="utf-8").split())
        except OSError:
            bekannt = set(alle)  # erster Lauf: nur merken, nichts eintragen
        neu, dazu = ergaenze_schluessel(live, vorgabe, bekannt)
        if neu != live:
            _sichere(datei, "schluessel")
            datei.write_bytes(neu.replace("\n", nl).encode("utf-8"))
        if (bekannt | alle) != bekannt or not merker.is_file():
            merker.parent.mkdir(parents=True, exist_ok=True)
            merker.write_text("\n".join(sorted(bekannt | alle)) + "\n", encoding="utf-8",
                              newline="\n")
    except Exception as fehler:  # noqa: BLE001 - jeder Schritt scheitert fuer sich
        return ["gegner.yml: neue Schlüssel nicht eingetragen (" + type(fehler).__name__
                + ") - der Server startet mit der bisherigen Datei."]
    if not dazu:
        return []
    return ["gegner.yml: " + str(len(dazu)) + " neue Schlüssel aus der Vorgabe: "
            + ", ".join(dazu[:20]) + (" ..." if len(dazu) > 20 else "")]


# ------------------------------------------------------ 2b. Einmalige Nachtraege

# Je Server: welche Einmal-Nachtraege erledigt sind (eingetragen, schon vorhanden oder
# nicht moeglich). Eine Zeile je Pfad. Gestrichen = bleibt gestrichen.
NACHTRAG_DATEI = "plugins/Freimarken/manager-nachgetragen.txt"


def lies_nachtraege(datei: Path = AUSGEMUSTERT) -> list[dict[str, Any]]:
    """Abschnitt ``einmalig-nachtragen`` - nur Eintraege mit pfad UND (wert ODER
    ``aus-vorgabe`` ODER ``dazu``)."""
    try:
        daten = yaml.safe_load(datei.read_text(encoding="utf-8")) or {}
    except (OSError, yaml.YAMLError):
        return []
    return [e for e in (daten.get("einmalig-nachtragen") or [])
            if isinstance(e, dict) and e.get("pfad")
            and ("wert" in e or e.get("aus-vorgabe") or e.get("dazu") is not None)]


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
        if eintrag.get("dazu") is not None or "statt" in eintrag:
            continue  # Listeneintrag [Merge 45] oder Ersetzen: der Abgleich bleibt zustaendig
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


def _vermerk(eintrag: dict[str, Any]) -> str:
    """Der Vermerkschluessel: der Pfad, bei einem Listeneintrag (``dazu``) ``pfad[wert]``."""
    if eintrag.get("dazu") is not None:
        return str(eintrag["pfad"]) + "[" + str(eintrag["dazu"]) + "]"
    if "statt" in eintrag:
        return str(eintrag["pfad"]) + "[statt:" + str(eintrag["statt"]) + "]"
    return str(eintrag["pfad"])


def _haenge_an(text: str, pfad: list[str], wert) -> str | None:
    """``- wert`` hinter den letzten Eintrag der Blockliste ``pfad`` [Merge 45] - mit der
    Einrueckung der vorhandenen Eintraege, Kommentare bleiben. ``None``, wenn dort keine
    Blockliste einfacher Eintraege steht (fehlt, Flow-Stil [..], leer, kein Eintrag)."""
    knoten = _knoten(yaml.compose(text), pfad)
    if not isinstance(knoten, yaml.SequenceNode) or knoten.flow_style or not knoten.value \
            or not all(isinstance(k, yaml.ScalarNode) for k in knoten.value):
        return None
    einzuege = set()
    for eintrag in knoten.value:
        anfang = text.rfind("\n", 0, eintrag.start_mark.index) + 1
        treffer = re.fullmatch(r"( *)- +", text[anfang:eintrag.start_mark.index])
        if treffer is None:
            return None
        einzuege.add(len(treffer.group(1)))
    if len(einzuege) != 1:
        return None
    einzug = einzuege.pop()
    stelle = _zeilenende(text, knoten.value[-1].end_mark.index)
    zeile = yaml.safe_dump([wert], default_flow_style=False, allow_unicode=True,
                           width=10 ** 6).rstrip("\n")
    einschub = (" " * einzug + "# Vom Manager einmal nachgetragen " + time.strftime("%Y-%m-%d")
                + " (app/assets/ausgemustert.yml).\n" + " " * einzug + zeile + "\n")
    if stelle > 0 and text[stelle - 1] != "\n":
        einschub = "\n" + einschub
    return text[:stelle] + einschub + text[stelle:]


def nachtrage_einmalig(live: str, liste: list[dict[str, Any]], erledigt: set[str]
                       ) -> tuple[str, list[str], list[str], list[str]]:
    """(neuer Text, eingetragene Pfade, Meldungen, neu erledigte Pfade).

    Je Eintrag genau einmal: Ist der Pfad vermerkt, geschieht nichts mehr - auch wenn der
    Betreiber die Zeile spaeter streicht. Steht er schon da (welcher Wert auch immer), wird
    nur vermerkt - ausser ``auch-wenn-leer`` [P44]: dann wird genau ein leeres ``[]``
    einmal ersetzt (jeder andere Wert bleibt, vermerkt wird in beiden Faellen). Fehlt eine Bedingung (``braucht``, nicht leer), kommt eine Meldung ohne
    Vermerk: Der naechste Start versucht es wieder. Fehlt der Eintrag (``im-eintrag``) oder
    ist der Ort kein Block, kommt EINE Meldung, und es wird vermerkt (von Hand).

    ``statt`` [27.12.2026]: eine Zahl wird ersetzt, wenn dort noch die alte Vorgabe steht -
    sonst nur vermerkt (``pfad[statt:alt]``).

    ``dazu`` [Merge 45]: ein Wert wird einer Blockliste angehaengt - einmal je (pfad, wert),
    vermerkt als ``pfad[wert]``. Steht er schon in der Liste, wird nur vermerkt; fehlt die
    Rolle oder ist die Liste keine Blockliste, kommt EINE Meldung (vermerkt, nichts
    geschrieben)."""
    neu = live
    dazu: list[str] = []
    meldungen: list[str] = []
    vermerkt: list[str] = []
    for eintrag in liste:
        name = _vermerk(eintrag)
        if name in erledigt or name in vermerkt:
            continue
        pfad = str(eintrag["pfad"]).split(".")
        if eintrag.get("dazu") is not None:
            daten = yaml.safe_load(neu) or {}
            liste_da = _hole(daten, pfad)
            if isinstance(liste_da, list) and eintrag["dazu"] in liste_da:
                vermerkt.append(name)  # steht schon da: nur vermerken
                continue
            kandidat = _haenge_an(neu, pfad, eintrag["dazu"]) \
                if isinstance(liste_da, list) else None
            if kandidat is None:
                meldungen.append("config.yml: " + name + " nicht nachgetragen - "
                                 + ".".join(pfad) + " fehlt oder ist keine Blockliste (etwa [..]"
                                 " oder leer): von Hand eintragen; kommt nicht wieder.")
            else:
                erwartet = daten
                _hole(erwartet, pfad).append(eintrag["dazu"])
                if yaml.safe_load(kandidat) != erwartet:
                    raise ValueError("Die config.yml hätte danach einen anderen Inhalt")
                neu = kandidat
                dazu.append(name)
            vermerkt.append(name)
            continue
        if "statt" in eintrag:
            if eintrag["wert"] == eintrag["statt"]:
                continue  # Ein altes Jar liefert selbst noch den alten Wert: nicht vermerken.
            daten = yaml.safe_load(neu) or {}
            alt = _hole(daten, pfad)
            if type(alt) is type(eintrag["statt"]) and alt == eintrag["statt"]:
                knoten = _knoten(yaml.compose(neu), pfad)
                kandidat = (neu[:knoten.start_mark.index] + str(eintrag["wert"])
                            + neu[knoten.end_mark.index:])
                _setze_neu(daten, pfad, eintrag["wert"])
                if yaml.safe_load(kandidat) != daten:
                    raise ValueError("Die config.yml hätte danach einen anderen Inhalt")
                neu = kandidat
                dazu.append(name)
            vermerkt.append(name)
            continue
        if eintrag.get("auch-wenn-leer") and eintrag.get("wert") in ([], None):
            # [P44] Ein altes Jar liefert selbst noch []: nichts tun und NICHT vermerken -
            # sonst kaeme der Eintrag mit dem neuen Jar nie mehr.
            continue
        daten = yaml.safe_load(neu) or {}
        if _da(daten, pfad):
            if eintrag.get("auch-wenn-leer") and _hole(daten, pfad) == []:
                kandidat = _ersetze_leere_liste(neu, pfad, eintrag["wert"])
                if kandidat is None:
                    meldungen.append("config.yml: " + name + " nicht nachgetragen - das leere"
                                     " [] steht nicht als eigene Zeile da: von Hand eintragen;"
                                     " kommt nicht wieder.")
                else:
                    erwartet = daten
                    _setze_neu(erwartet, pfad, eintrag["wert"])
                    if yaml.safe_load(kandidat) != erwartet:
                        raise ValueError("Die config.yml hätte danach einen anderen Inhalt")
                    neu = kandidat
                    dazu.append(name)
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
                             + ", ".join(fehlt) + " gefüllt sein (der nächste Start prüft "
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
            raise ValueError("Die config.yml hätte danach einen anderen Inhalt")
        neu = kandidat
        dazu.append(name)
        vermerkt.append(name)
    return neu, dazu, meldungen, vermerkt


def _ersetze_leere_liste(text: str, pfad: list[str], wert) -> str | None:
    """``name: []`` [P44] wird ``name:`` mit dem Wert als Block darunter - an derselben
    Stelle, mit Vermerkzeile. ``None``, wenn das ``[]`` nicht allein hinter seinem
    Schluessel steht (dann von Hand)."""
    eltern = _knoten(yaml.compose(text), pfad[:-1])
    paar = _kinder(eltern).get(pfad[-1]) if isinstance(eltern, yaml.MappingNode) else None
    if paar is None:
        return None
    k, v = paar
    if not isinstance(v, yaml.SequenceNode) or v.value or not v.flow_style:
        return None
    ende = text.find("\n", v.end_mark.index)
    ende = len(text) if ende < 0 else ende
    rest = text[v.end_mark.index:ende].strip()
    if (rest and not rest.startswith("#")) \
            or text[k.end_mark.index:v.start_mark.index].strip() != ":":
        return None
    einzug = k.start_mark.column
    stueck = yaml.safe_dump({pfad[-1]: wert}, default_flow_style=False, allow_unicode=True,
                            sort_keys=False)
    einschub = (" " * einzug + "# Vom Manager einmal nachgetragen " + time.strftime("%Y-%m-%d")
                + " (app/assets/ausgemustert.yml, vorher []).\n"
                + _rueck(stueck, 0, einzug).rstrip("\n"))
    zeilenanfang = text.rfind("\n", 0, k.start_mark.index) + 1
    return text[:zeilenanfang] + einschub + text[ende:]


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
        eintrag = next(e for e in liste if _vermerk(e) == name)
        if eintrag.get("dazu") is not None:
            zeilen.append("config.yml: einmal nachgetragen " + name)
            continue
        wert = eintrag["wert"]
        if isinstance(wert, (dict, list)):
            wert = "(" + str(len(wert)) + " Einträge)"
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


def _fruehere_namen(welt: str) -> list[str]:
    """Jeder fruehere Name der Welt aus ``weltumzug:`` in ausgemustert.yml, auch ueber Ketten."""
    umzuege = lies_weltumzuege()
    namen = [welt]
    for name in namen:  # waechst beim Durchlauf
        for umzug in umzuege:
            if umzug["nach"] == name and umzug["von"] not in namen:
                namen.append(umzug["von"])
    return namen[1:]


def _vergeben(server, welt: str, *,
              bund_kaesten: list[tuple[int, int, int, int]] | None = None) -> int:
    """Grundstuecke und Parzellen in dieser Welt - wirft, wenn die Datenbank nicht antwortet.

    ``bund_kaesten`` nur fuer die Bauseite [R59]: Bundshops (besitzer NULL), deren Schild in
    einem dieser Kaesten (x, y, z, radius) steht, zaehlen nicht - dort baut das Plugin
    veraltete nach dem Einspielen selbst ab. Weltart- und Rasterwechsel zaehlen alle
    Bundshops weiter mit - dort raeumt sie niemand, und der neue Ordner liesse ihre Zeilen
    ohne Schild zurueck.

    Zaehlt auch unter jedem FRUEHEREN Namen [Merge 45]: Die Datenbank benennt erst das Plugin
    beim Start um (Schritt 126, bis Merge 48 124), also nach diesem Haken; beim Umzugsstart traegt sie noch den
    alten Namen. Platzhalter :name - ``frage`` nimmt SQLAlchemy-text, %(..)s bindet dort nicht.
    """
    from app.services import freimarken_db_service

    zahl = 0
    for tabelle in VERGEBEN_TABELLEN:
        bedingung, werte = _vergeben_bedingung(welt, tabelle, bund_kaesten)
        zeilen = freimarken_db_service.frage(
            server, "SELECT COUNT(*) AS n FROM " + tabelle + " WHERE " + bedingung, werte)
        zahl += int(zeilen[0]["n"]) if zeilen else 0
    return zahl


def _vergeben_bedingung(welt: str, tabelle: str,
                        bund_kaesten: list[tuple[int, int, int, int]] | None
                        ) -> tuple[str, dict]:
    """WHERE-Teil und Werte fuer ``_vergeben`` - EINE Regel fuer Zaehlen und Nennen."""
    werte: dict = {"lang": NAMENSRAUM + ":" + welt, "kurz": welt}
    for nummer, alt in enumerate(_fruehere_namen(welt), start=1):
        werte["lang" + str(nummer)] = NAMENSRAUM + ":" + alt
        werte["kurz" + str(nummer)] = alt
    bedingung = "welt IN (" + ", ".join(":" + schluessel for schluessel in list(werte)) + ")"
    if bund_kaesten and tabelle == "kistenshop":
        kaesten = []
        for nummer, (x, y, z, r) in enumerate(bund_kaesten):
            teile = []
            for achse, mitte in (("x", x), ("y", y), ("z", z)):
                von, bis = "k" + str(nummer) + achse + "0", "k" + str(nummer) + achse + "1"
                werte[von], werte[bis] = mitte - r, mitte + r
                teile.append("schild_" + achse + " BETWEEN :" + von + " AND :" + bis)
            kaesten.append("(" + " AND ".join(teile) + ")")
        bedingung += " AND (besitzer IS NOT NULL OR NOT (" + " OR ".join(kaesten) + "))"
    return bedingung, werte


# [R60] Was je Tabelle genannt wird, wenn Besitz die Bauseite sperrt - die Stelle, nie der
# Besitzer (kein Name, keine UUID im Protokoll); beim Kistenshop nur, ob er dem Bund gehoert.
_BESITZ_SPALTEN = {
    "parzellen": "id, art, x, z, welt",
    "grundstuecke": "id, von_x, von_z, bis_x, bis_z, welt",
    "kistenshop": ("schild_x, schild_y, schild_z, welt, "
                   "CASE WHEN besitzer IS NULL THEN 1 ELSE 0 END AS bund"),
    "heimat_punkte": "art, x, y, z, welt",
}
_BESITZ_NENNEN = 10


def _bauseite_besitz_stellen(server, ordner: Path | None = None) -> list[str]:
    """[R60] Jeder Eintrag, den ``_bauseite_besitz`` zaehlt, mit Tabelle und Stelle -
    hoechstens _BESITZ_NENNEN je Tabelle. Wirft, wenn die Datenbank nicht antwortet."""
    from app.services import freimarken_db_service

    kaesten = _bund_kaesten(ordner)
    stellen: list[str] = []
    for tabelle in VERGEBEN_TABELLEN:
        bedingung, werte = _vergeben_bedingung(BAUSEITE_WELT, tabelle, kaesten)
        zeilen = freimarken_db_service.frage(
            server, "SELECT " + _BESITZ_SPALTEN[tabelle] + " FROM " + tabelle + " WHERE "
            + bedingung, werte, grenze=_BESITZ_NENNEN)
        for z in zeilen:
            if tabelle == "kistenshop":
                stellen.append("Kistenshop " + str(z.get("welt")) + " " + str(z.get("schild_x"))
                               + " " + str(z.get("schild_y")) + " " + str(z.get("schild_z"))
                               + (" (Bundshop ausserhalb der Orte)" if z.get("bund")
                                  else " (Spielershop)"))
            elif tabelle == "grundstuecke":
                stellen.append("Grundstück " + str(z.get("id")) + " " + str(z.get("welt"))
                               + " " + str(z.get("von_x")) + "/" + str(z.get("von_z")) + " bis "
                               + str(z.get("bis_x")) + "/" + str(z.get("bis_z")))
            elif tabelle == "parzellen":
                stellen.append("Parzelle " + str(z.get("id")) + " (" + str(z.get("art")) + ") "
                               + str(z.get("welt")) + " " + str(z.get("x")) + "/"
                               + str(z.get("z")))
            else:
                stellen.append("Heimatpunkt (" + str(z.get("art")) + ") " + str(z.get("welt"))
                               + " " + str(z.get("x")) + " " + str(z.get("y")) + " "
                               + str(z.get("z")))
    for tabelle, schluessel in BAUSEITE_MIETE.items():
        if not _miete_in_bauseite(server, schluessel):
            continue
        spalte = "einheit" if tabelle == "ladenmiete" else "haus"
        for z in freimarken_db_service.frage(server, "SELECT " + spalte + " FROM " + tabelle,
                                             grenze=_BESITZ_NENNEN):
            stellen.append(("Ladenmiete " if tabelle == "ladenmiete" else "Hausmiete ")
                           + str(z.get(spalte)))
    return stellen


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
                          "geschieht nicht von selbst (sonst Welt aus zwei Hälften).")
            continue
        try:
            zahl = (vergeben or _vergeben)(server, welt)
        except Exception as fehler:  # noqa: BLE001
            zeilen.append("Welt " + welt + ": Art " + alt + " -> " + art + ", aber die "
                          "Datenbank antwortet nicht (" + type(fehler).__name__ + ") - der "
                          "Ordner bleibt; der nächste Start prüft wieder.")
            continue
        if zahl:
            zeilen.append("Welt " + welt + ": Art " + alt + " -> " + art + ", aber dort sind "
                          + str(zahl) + " Grundstücke/Parzellen vergeben - der Ordner bleibt "
                          "(von Hand entscheiden, sonst entsteht eine Welt aus zwei Hälften).")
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


# ------------------------------------------------------------- Raster [43d]
# Eine Rasterwelt traegt das Raster, mit dem sie entstand, als Rasterstempel in ihrem
# Ordner (gleich Rasterwahl.STEMPEL_DATEI im Plugin). Ohne Stempel: das alte Raster
# 64x64x7 (bis 12.12.2026 fest im Code). Das Plugin aendert das Raster einer erzeugten
# Welt nie; neu erzeugt wird sie nur hier - und nur, wenn dort nichts vergeben ist.
RASTER_STEMPEL = "freimarken-raster.txt"
RASTER_ALT = "64x64x7"


def _raster_text(wert) -> str | None:
    """'24x32x7' aus einem raster-Block oder Stempeltext; None, wenn unbrauchbar."""
    try:
        if isinstance(wert, dict):
            teile = [int(wert["parzelle-breite"]), int(wert["parzelle-tiefe"]), int(wert["weg"])]
        else:
            teile = [int(t) for t in str(wert).strip().split("x")]
    except (KeyError, TypeError, ValueError):
        return None
    # Dieselben Grenzen wie im Plugin (rasterAusEinstellung): 1-256, Weg 2-32.
    if len(teile) != 3 or min(teile[:2]) < 1 or max(teile[:2]) > 256 \
            or not 2 <= teile[2] <= 32:
        return None
    return "x".join(str(t) for t in teile)


def raster_vor_dem_start(server, *, vergeben=None) -> list[str]:
    """Passt das Raster einer Rasterwelt nicht zur config.yml, kommt der Ordner beiseite.

    Nur ohne vergebene Grundstuecke/Parzellen (wie bei Hafenwerder): verschoben, nie
    geloescht. Ohne raster-Block in der config.yml geschieht nichts.
    """
    basis = Path(str(server.base_path))
    config = basis / CONFIG
    if not config.is_file():
        return []
    welten = (yaml.safe_load(config.read_text(encoding="utf-8")) or {}).get("welten") or {}
    zeilen: list[str] = []
    for welt, eintrag in welten.items():
        if not isinstance(eintrag, dict) or str(eintrag.get("art") or "") != "raster":
            continue
        soll = _raster_text(eintrag.get("raster"))
        if soll is None:
            continue
        ordner = _weltordner(basis, str(welt))
        if not ordner.is_dir():
            continue
        stempel = ordner / RASTER_STEMPEL
        if stempel.exists():
            try:
                ist = _raster_text(stempel.read_text(encoding="utf-8"))
            except OSError:
                ist = None
            if ist is None:
                # Wie im Plugin: ein kaputter Stempel wird nicht geraten, die Welt bleibt.
                zeilen.append("Welt " + str(welt) + ": Rasterstempel " + RASTER_STEMPEL
                              + " unlesbar - der Ordner bleibt (von Hand richtigstellen).")
                continue
        else:
            ist = RASTER_ALT
        if ist == soll:
            continue
        try:
            zahl = (vergeben or _vergeben)(server, str(welt))
        except Exception as fehler:  # noqa: BLE001
            zeilen.append("Welt " + str(welt) + ": Raster " + ist + " -> " + soll + ", aber die "
                          "Datenbank antwortet nicht (" + type(fehler).__name__ + ") - der "
                          "Ordner bleibt; der nächste Start prüft wieder.")
            continue
        if zahl:
            zeilen.append("Welt " + str(welt) + ": Raster " + ist + " -> " + soll + ", aber dort "
                          "sind " + str(zahl) + " Grundstücke/Parzellen vergeben - der Ordner "
                          "bleibt, das Plugin behält " + ist + " (raster-Block zurücknehmen "
                          "oder von Hand entscheiden).")
            continue
        ziel = basis / ("raster-alt-" + str(welt) + "-" + _stempel())
        shutil.move(str(ordner), str(ziel))
        zeilen.append("Welt " + str(welt) + ": Raster " + ist + " -> " + soll + " - alter Ordner "
                      "beiseitegelegt (" + ziel.name + "), die Welt entsteht beim Start neu.")
    return zeilen


# ------------------------------------------------------------------ 0. Weltumzug

# Weltumzug [U44, Nutzerentscheid 12.12.2026]: Eine Welt bekommt einen neuen Schluessel.
# Was umzieht, steht in ausgemustert.yml (weltumzug:) - hier steht kein Weltname.
TORE = "plugins/Freimarken/tore.yml"
SPRACHE = "plugins/Freimarken/sprache.yml"
# Ziele von /weg (Wegliste.DATEI), von der Altfurt-Lieferung erzeugt: Schluessel ziele.<welt>.
WEGWEISER = "plugins/Freimarken/wegweiser.yml"
BLUEMAP_KARTEN = ("plugins/BlueMap/maps", "plugins/BlueMap/maps-aus")
# So beginnt jede Zeile, nach der der Umzug noch OFFEN ist (vor_dem_start setzt dann aus).
UMZUG_OFFEN = "Weltumzug "


def lies_weltumzuege(datei: Path = AUSGEMUSTERT) -> list[dict[str, str]]:
    """Abschnitt ``weltumzug`` - nur Eintraege mit von UND nach (verschieden)."""
    try:
        daten = yaml.safe_load(datei.read_text(encoding="utf-8")) or {}
    except (OSError, yaml.YAMLError):
        return []
    return [{k: str(v) for k, v in e.items()} for e in (daten.get("weltumzug") or [])
            if isinstance(e, dict) and e.get("von") and e.get("nach")
            and str(e["von"]) != str(e["nach"])]


def _code_und_kommentar(zeile: str) -> tuple[str, str]:
    """Eine YAML-Zeile in Inhalt und Kommentar (samt Leerraum davor). Ein # in
    Anfuehrungszeichen bleibt Inhalt."""
    zeichen_vorher = " "
    quote = ""
    for stelle, zeichen in enumerate(zeile):
        if quote:
            if zeichen == quote:
                quote = ""
        elif zeichen in "\"'" and zeichen_vorher in " \t[{,:-":
            quote = zeichen
        elif zeichen == "#" and zeichen_vorher in " \t":
            code = zeile[:stelle].rstrip(" \t")
            return code, zeile[len(code):]
        zeichen_vorher = zeichen
    return zeile, ""


def _ersetze_zeilenweise(text: str, muster: re.Pattern, ersatz) -> str:
    """``muster`` nur im Inhalt jeder Zeile ersetzen - Kommentare bleiben, wie sie sind."""
    aus = []
    for zeile in text.split("\n"):
        code, kommentar = _code_und_kommentar(zeile)
        aus.append(muster.sub(ersatz, code) + kommentar)
    return "\n".join(aus)


def _name_muster(von: str) -> re.Pattern:
    """Der Weltname als GANZER Schluessel oder Wert (auch mit Namensraum, auch in
    Anfuehrungszeichen, auch in [..]-Listen) - nie als Wortteil."""
    return re.compile(r"(?P<vor>^|[\s\[{,])(?P<q>[\"']?)(?P<ns>" + re.escape(NAMENSRAUM)
                      + r":)?" + re.escape(von) + r"(?P=q)(?=\s*(?::(?:\s|$)|[,\]}]|$))")


def _umbenannt(daten, von: str, nach: str, nur_schluesselteil: bool = False):
    """Die erwartete Gestalt: Schluessel und Werte GENAU gleich dem Namen werden neu
    (``nur_schluesselteil``: Schluessel, die den Namen ENTHALTEN, Werte bleiben)."""
    def wort(wert):
        if not isinstance(wert, str):
            return wert
        if nur_schluesselteil:
            return wert.replace(von, nach)
        if wert == von:
            return nach
        if wert == NAMENSRAUM + ":" + von:
            return NAMENSRAUM + ":" + nach
        return wert
    if isinstance(daten, dict):
        aus = {}
        for k, v in daten.items():
            neu = wort(k)
            if neu in aus or (neu != k and neu in daten):
                raise ValueError("doppelt")
            aus[neu] = _umbenannt(v, von, nach, nur_schluesselteil)
        return aus
    if isinstance(daten, list):
        return [_umbenannt(v, von, nach, nur_schluesselteil) for v in daten]
    return daten if nur_schluesselteil else wort(daten)


def ziehe_welt_um(text: str, von: str, nach: str, *, anzeige_von: str | None = None,
                  anzeige_nach: str | None = None, nur_schluesselteil: bool = False) -> str:
    """Den Weltnamen in einer YAML-Datei TEXTWEISE umbenennen (Kommentare, Reihenfolge und
    alle anderen Werte bleiben). Wirft ValueError, wenn das Ergebnis nicht genau die
    erwartete Gestalt hat - dann wird nichts geschrieben."""
    alt = yaml.safe_load(text)
    if alt is None:
        return text
    erwartet = _umbenannt(alt, von, nach, nur_schluesselteil)
    if nur_schluesselteil:
        muster = re.compile(r"(?P<vor>^\s*(?:-\s+)?)(?P<q>[\"']?)(?P<k>[A-Za-z0-9_.-]*"
                            + re.escape(von) + r"[A-Za-z0-9_.-]*)(?P=q)(?=\s*:(?:\s|$))")
        neu = _ersetze_zeilenweise(text, muster, lambda t: t.group("vor") + t.group("q")
                                   + t.group("k").replace(von, nach) + t.group("q"))
    else:
        neu = _ersetze_zeilenweise(text, _name_muster(von), lambda t: t.group("vor")
                                   + t.group("q") + (t.group("ns") or "") + nach + t.group("q"))
    welt = (erwartet.get("welten") or {}).get(nach) if isinstance(erwartet, dict) else None
    if (anzeige_von and anzeige_nach and isinstance(welt, dict)
            and welt.get("anzeigename") == anzeige_von):
        # Nur der alte VORGABEWERT wird neu; einen eigenen Namen des Betreibers laesst er.
        knoten = _knoten(yaml.compose(neu), ["welten", nach, "anzeigename"])
        neu = (neu[:knoten.start_mark.index] + '"' + anzeige_nach + '"'
               + neu[knoten.end_mark.index:])
        welt["anzeigename"] = anzeige_nach
    if yaml.safe_load(neu) != erwartet:
        raise ValueError("Die Datei hätte danach einen anderen Inhalt")
    return neu


def _schreibe_umgezogen(datei: Path, von: str, nach: str, **wie) -> bool:
    """True, wenn geschrieben. Sicherung daneben, CRLF bleibt CRLF."""
    if not datei.is_file():
        return False
    roh = datei.read_bytes().decode("utf-8")
    if von not in roh:
        return False  # nichts umzuziehen - die Datei wird nicht einmal gelesen
    nl = "\r\n" if "\r\n" in roh else "\n"
    live = roh.replace("\r\n", "\n")
    neu = ziehe_welt_um(live, von, nach, **wie)
    if neu == live:
        return False
    _sichere(datei, "weltumzug")
    datei.write_bytes(neu.replace("\n", nl).encode("utf-8"))
    return True


def _pfade_umgezogen(datei: Path, von: str, nach: str) -> bool:
    """Merker mit einem Pfad je Zeile (a.b.c): jedes Glied gleich ``von`` wird ``nach``."""
    try:
        zeilen = datei.read_text(encoding="utf-8").split()
    except OSError:
        return False
    neu = sorted({".".join(nach if g == von else g for g in z.split(".")) for z in zeilen})
    if neu == sorted(set(zeilen)):
        return False
    datei.write_text("\n".join(neu) + "\n", encoding="utf-8", newline="\n")
    return True


def _karten_umgezogen(basis: Path, von: str, nach: str) -> list[str]:
    """BlueMap-Karten der Welt: dimension auf den neuen Schluessel, Datei (= Karten-ID) mit -
    so bleiben die Einstellungen der Karte; bluemap_service findet sie danach unter dem
    neuen Namen aus karte.yml. Gerenderte Kacheln unter der alten ID bleiben liegen."""
    from app.services import bluemap_service

    zeilen = []
    for ordner in BLUEMAP_KARTEN:
        karten = basis / ordner
        if not karten.is_dir():
            continue
        for datei in sorted(karten.glob("*.conf")):
            roh = datei.read_bytes().decode("utf-8")
            if bluemap_service.dimension_aus(roh) != NAMENSRAUM + ":" + von:
                continue
            text = bluemap_service.setze(roh, "dimension", '"' + NAMENSRAUM + ":" + nach + '"')
            datei.write_bytes(text.encode("utf-8"))
            ziel = datei
            ende = "_" + NAMENSRAUM + "_" + von
            if datei.stem.endswith(ende):
                kandidat = datei.with_name(datei.stem[:-len(von)] + nach + datei.suffix)
                if not kandidat.exists():
                    datei.rename(kandidat)
                    ziel = kandidat
            zeilen.append("BlueMap: Karte " + datei.name + " -> " + ziel.name + " ("
                          + NAMENSRAUM + ":" + nach + ")")
    return zeilen


def weltumzug_vor_dem_start(server, *, umzuege=None) -> list[str]:
    """Weltumzug [U44] - VOR allen anderen Schritten: Sonst saehe der Schluesselabgleich
    die Welt unter dem neuen Namen als neuen Schluessel und legte einen zweiten Block an.

    Nur wenn die config.yml des Jars die Welt unter dem NEUEN Namen kennt und nicht mehr
    unter dem alten (ein neuer Manager mit altem Jar schreibt nichts um). Die Dateien
    (config.yml, tore.yml, wegweiser.yml, sprache.yml) einmal, vermerkt in
    ``NACHTRAG_DATEI``; Weltordner, BlueMap-Karten und die Merker des Managers bei jedem Start, solange noch etwas Altes
    daliegt (jeder Teil fuer sich wiederholbar). Der Server ist aus: Der Haken laeuft vor
    dem Start."""
    basis = Path(str(server.base_path))
    config = basis / CONFIG
    if not config.is_file():
        return []
    umzuege = lies_weltumzuege() if umzuege is None else umzuege
    if not umzuege:
        return []
    try:
        vorgabe = yaml.safe_load(_vorgabe_aus_jar(basis / JAR)) or {}
    except Exception:  # noqa: BLE001 - kein Jar: kein Umzug (der naechste Start prueft)
        return []
    welten_vorgabe = vorgabe.get("welten") or {}
    zeilen: list[str] = []
    merker = basis / NACHTRAG_DATEI
    for umzug in umzuege:
        von, nach = umzug["von"], umzug["nach"]
        if nach not in welten_vorgabe or von in welten_vorgabe:
            continue
        vermerk = "weltumzug:" + von + "->" + nach
        try:
            erledigt = set(merker.read_text(encoding="utf-8").split())
        except OSError:
            erledigt = set()
        if vermerk not in erledigt:
            try:
                roh = config.read_bytes().decode("utf-8")
                # Ohne den alten Namen in der Datei wird sie nicht geparst: Eine kaputte
                # config.yml meldet der Schluesselabgleich, nicht zweimal.
                welten = ((yaml.safe_load(roh) or {}).get("welten") or {}) if von in roh else {}
                if von in welten and nach in welten:
                    zeilen.append(UMZUG_OFFEN + von + " -> " + nach + ": welten." + von
                                  + " UND welten." + nach + " stehen in der config.yml - "
                                  "nichts umgeschrieben (von Hand zusammenführen).")
                    continue
                anzeige = (welten_vorgabe.get(nach) or {}).get("anzeigename")
                vorher = len(zeilen)
                if _schreibe_umgezogen(config, von, nach, anzeige_von=umzug.get("anzeigename-von"),
                                       anzeige_nach=anzeige):
                    zeilen.append("config.yml: Welt " + von + " heisst jetzt " + nach)
                if _schreibe_umgezogen(basis / TORE, von, nach):
                    zeilen.append("tore.yml: Tor " + von + " heisst jetzt " + nach)
                if _schreibe_umgezogen(basis / WEGWEISER, von, nach):
                    zeilen.append("wegweiser.yml: Ziel " + von + " heisst jetzt " + nach)
                if _schreibe_umgezogen(basis / SPRACHE, von, nach, nur_schluesselteil=True):
                    zeilen.append("sprache.yml: Sätze mit " + von + " im Schlüssel umbenannt")
                geschrieben = len(zeilen) > vorher
            except Exception as fehler:  # noqa: BLE001 - nur die ART: Kennwort in der Datei
                zeilen.append(UMZUG_OFFEN + von + " -> " + nach + " gescheitert ("
                              + type(fehler).__name__ + ") - die Dateien bleiben; der "
                              "nächste Start versucht es wieder.")
                continue
            # Vermerkt nur, was wirklich umzog: Ohne alten Namen in den Dateien bleibt der
            # Merker unberuehrt (der naechste Start liest drei Dateien und tut wieder nichts).
            if geschrieben:
                merker.parent.mkdir(parents=True, exist_ok=True)
                merker.write_text("\n".join(sorted(erledigt | {vermerk})) + "\n",
                                  encoding="utf-8", newline="\n")
        for datei in (basis / SCHLUESSEL_DATEI, merker):
            _pfade_umgezogen(datei, von, nach)
        weltarten = basis / WELTARTEN
        try:
            arten = yaml.safe_load(weltarten.read_text(encoding="utf-8")) or {}
        except (OSError, yaml.YAMLError):
            arten = {}
        if isinstance(arten, dict) and von in arten and nach not in arten:
            arten[nach] = arten.pop(von)
            weltarten.write_text(yaml.safe_dump(arten, sort_keys=True), encoding="utf-8",
                                 newline="\n")
        alt, neu = _weltordner(basis, von), _weltordner(basis, nach)
        if alt.is_dir() and neu.exists():
            zeilen.append("Weltordner " + von + " liegt noch neben " + nach + " - beide "
                          "bleiben, es gilt " + nach + " (den alten von Hand prüfen).")
        elif alt.is_dir():
            shutil.move(str(alt), str(neu))
            zeilen.append("Weltordner " + von + " -> " + nach + " umbenannt (samt uid.dat).")
        try:
            zeilen += _karten_umgezogen(basis, von, nach)
        except OSError as fehler:
            zeilen.append("BlueMap-Karte " + von + " nicht umgezogen ("
                          + type(fehler).__name__ + ").")
    return zeilen


# --------------------------------------------------------------- 3. Codegeheimnis

def code_geheimnis_vor_dem_start(server) -> list[str]:
    """[S48] Das gemeinsame Geheimnis der Codes fuer Plugin und Spielerseite."""
    from app.services import code_geheimnis_service

    return code_geheimnis_service.vor_dem_start(server)


def eingang_vor_dem_start() -> list[str]:
    """[R58] Die Altfurt-Lieferung aus ``data/eingang/altfurt`` uebernehmen."""
    from app.services import eingang_service

    return eingang_service.uebernimm_bauseite()


# ------------------------------------------------------------------- Der Haken

def vor_dem_start(db, server) -> list[str]:
    """Haken in process_service.start_server, nach dem Jar-Schritt. Wirft nie."""
    if not getattr(server, "freimarken_enabled", False):
        return []
    zeilen: list[str] = []
    # Reihenfolge: Der Weltumzug [U44] ZUERST (sonst legte der Schluesselabgleich die Welt
    # unter dem neuen Namen als zweiten Block an); die Bauseite traegt rundgang.stationen
    # ein, der Nachtrag fragt danach.
    # raster_vor_dem_start nach dem Nachtrag: Der traegt welten.markstadt.raster ein.
    # Ist der Umzug OFFEN (gescheitert, oder beide Namen in der Datei), setzen Abgleich und
    # Nachtrag aus: Sie truegen sonst Vorgaben unter dem neuen Namen neben die alten Eintraege
    # des Betreibers, und der Umzug fande danach fuer immer beide vor.
    offen = False
    # [R58] Ganz zuerst: Eine fertige Lieferung aus dem NAS-Eingang wird zur Bauseite, bevor
    # der Weltumzug und die Bauseite sie ansehen. Wirft nie.
    try:
        zeilen += eingang_vor_dem_start()
    except Exception as fehler:  # noqa: BLE001
        zeilen.append("eingang_vor_dem_start gescheitert (" + type(fehler).__name__ + ").")
    for schritt in (weltumzug_vor_dem_start, bauseite_vor_dem_start, schluessel_vor_dem_start,
                    nachtrag_vor_dem_start, gegner_vor_dem_start, weltart_vor_dem_start,
                    raster_vor_dem_start, code_geheimnis_vor_dem_start):
        if offen and schritt in (schluessel_vor_dem_start, nachtrag_vor_dem_start):
            zeilen.append(schritt.__name__ + " ausgesetzt - erst muss der Weltumzug gelingen.")
            continue
        try:
            neu = schritt(server)
        except Exception as fehler:  # noqa: BLE001 - jeder Schritt scheitert fuer sich
            neu = [schritt.__name__ + " gescheitert (" + type(fehler).__name__ + ")."]
            offen = offen or schritt is weltumzug_vor_dem_start
        if schritt is weltumzug_vor_dem_start:
            offen = offen or any(z.startswith(UMZUG_OFFEN) for z in neu)
        zeilen += neu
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
        bau = "eingespielt, Lieferung unverändert"
    elif (basis / RUECKGABE_STAND).is_file():
        bau = ("gesperrt seit einer Rücklieferung aus der Wartungspause ("
               + RUECKGABE_STAND + ") - die geänderte Lieferung kommt nicht automatisch")
    else:
        try:
            gescheitert = (basis / BAUSEITE_FEHLSCHLAG).read_text(encoding="utf-8").strip()
        except OSError:
            gescheitert = ""
        bau = ("mit dieser Lieferung gescheitert - kein neuer Versuch (data/logs/"
               "bauseite-einspielen.log)" if gescheitert == abdruck else
               "wird vor dem nächsten Start eingespielt, wenn in Altfurt noch nichts "
               "Spielern gehört")
    schluessel = ("Manager hat die Vorgabe-Schlüssel schon abgeglichen"
                  if (basis / SCHLUESSEL_DATEI).is_file()
                  else "wird vor dem nächsten Start abgeglichen")
    welten = ("Art je Welt gemerkt; ein Wechsel legt den alten Ordner vor dem Start "
              "beiseite (nur ohne vergebene Grundstücke)"
              if (basis / WELTARTEN).is_file() else "wird vor dem nächsten Start geprüft")
    from app.services import code_geheimnis_service

    try:
        geheimnis = code_geheimnis_service.stand(server)
    except Exception:  # noqa: BLE001 - nur eine Anzeige
        geheimnis = "nicht prüfbar"
    from app.services import eingang_service

    eing = eingang_service.eingang_ordner() / BAUSEITE_ORDNER
    if not eing.is_dir():
        eingang = "keine Lieferung unter data/eingang/" + BAUSEITE_ORDNER + "/"
    elif (marke := eingang_service.vollstaendig(eing)) is not None:
        eingang = ("Lieferung gleich der Bauseite" if marke["abdruck"] == abdruck else
                   "bereit - wird beim nächsten Start übernommen")
    elif eingang_service.lies_marke(eing) is None:
        eingang = "Lieferung ohne Fertig-Marke - wird nicht übernommen"
    else:
        eingang = "Lieferung unvollständig (Spiegel läuft) - bisherige bleibt"
    return [("Eingang", eingang), ("Bauseite", bau), ("Neue config-Schlüssel", schluessel),
            ("Weltarten", welten),
            ("Codegeheimnis", geheimnis),
            ("Raster", "Rasterwelt mit anderem Raster als die config.yml: Ordner vor dem Start "
                       "beiseite (nur ohne vergebene Grundstücke), sonst bleibt ihr Raster")]
