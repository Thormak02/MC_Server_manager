"""Der Farmschutz im Manager: Schalter je Regel und die Liste der Farmgebiete [R49, Bahn E].

WARUM EIN EIGENER SCHREIBER
Der allgemeine Weg (``yaml_assistant_service.schreibe``) ersetzt nur EINZEILIGE SKALARE.
``farmschutz.regeln`` ist aber eine Liste (ein Name je Regel), und ``farmschutz.farmgebiete``
ein Abschnitt, der ab Werk ``{}`` heisst. Im Feldformular erschiene jeder Listenname als
Textfeld mit einer Stelle - wer einen Namen streicht, verschiebt alle Stellen dahinter, und
einen NEUEN Namen anzufuegen (eine Aus-Regel einzuschalten) geht dort gar nicht.

Darum liest und schreibt dieses Modul die beiden Stellen ganz: Es sucht den Knoten
(``yaml.compose``), ersetzt GENAU seinen Text und laesst jedes Byte davor und danach, auch
die Zeilenenden, wie sie waren. Danach wird die Datei neu geladen und mit der alten
verglichen - ausser dem einen Wert darf sich nichts geaendert haben. Erst dann geht es
ueber ``schreib_datei`` (Zwischendatei und ``os.replace``) auf die Platte.

WAS DAS PLUGIN DAMIT TUT
Es liest die Liste beim Start und mit ``/freimarken neuladen``. Der Name einer Regel in der
Liste schaltet sie ein, ein fehlender schaltet sie aus - kein Wahrheitswert (``true`` liest
Bukkit nur dann richtig, wenn es genau ``true`` heisst, ``yes`` stumm als falsch).

DIE REGELN stehen hier ein zweites Mal (Name, Bereich, ab Werk, Erklaerung). Die Probe
``tests/test_freimarken_farmschutz.py`` liest ``Farmregel.java`` und haelt beide Listen
gleich: Eine neue Regel im Plugin macht sie rot, bis sie hier steht.

DIE FORM DER FARMGEBIETE legt Bahn D fest (sie liest sie im Plugin). Hier gilt: je Gebiet
ein Name mit ``welt``, ``von`` und ``bis`` (je drei ganze Zahlen). Steht in der Datei eine
LISTE von Abschnitten mit ``name:`` statt einer Karte nach Namen, wird sie wieder als
Liste geschrieben - die Form der Datei bleibt, wie sie ist.
"""
from __future__ import annotations

import hashlib
import re
from typing import Any

import yaml

from app.models.server import Server
from app.services import freimarken_service as fs

# (Name, Bereich, ab Werk, Erklaerung) - in der Reihenfolge von Farmregel.java.
REGELN: list[tuple[str, str, bool, str]] = [
    ("ertrag", "Wesen", True,
     "Beute, Erfahrung und Lohn gibt es nur, wenn ein Spieler selbst erlegt (mindestens 50 % des Schadens)."),
    ("dichte", "Wesen", True,
     "Zu viele Tode derselben Art an einem Ort: der Ertrag ruht dort (Fang-Farmen)."),
    ("herkunft", "Wesen", False,
     "Fangbremse nach Herkunftsabstand - gebaut, ab Werk aus."),
    ("entstehen", "Wesen", True,
     "Kein Eisengolem aus Dorfwehr, kein Portal-Gold, kein Shulker, kein Spender-Ei."),
    ("boden", "Wesen", True,
     "Auf gebautem Boden entstehen keine natuerlichen Monster."),
    ("spawner", "Wesen", True,
     "Natuerliche Spawner geben nur ihren Vorrat und sind dann erschoepft (Farmgebiete ausgenommen)."),
    ("spawner-ertrag", "Wesen", False,
     "Wesen aus Spawnern geben nie Ertrag - gebaut, ab Werk aus."),
    ("kreischer", "Wesen", True,
     "Nach dem Tod eines Waerters ruht das Entstehen neuer Waerter."),
    ("schur", "Wesen", True, "Kein Scheren per Spender."),
    ("piglin-hand", "Wesen", True, "Piglins tauschen nur Gold aus Spielerhand."),
    ("zucht", "Dorf", False, "Dorfbewohner vermehren sich nicht - ab Werk aus."),
    ("rabatt", "Dorf", True,
     "Keine Rabatte beim Dorfbewohner-Handel (Ruf, Heilung, Held des Dorfes)."),
    ("nachschub", "Dorf", False, "Verbrauchte Angebote fuellen sich nicht nach - ab Werk aus."),
    ("neuwurf", "Dorf", False, "Beruf und Angebote werden nicht neu gewuerfelt - ab Werk aus."),
    ("handel", "Dorf", False, "Dorfbewohner handeln gar nicht - ab Werk aus."),
    ("heilen", "Dorf", False, "Kein Heilen von Zombie-Dorfbewohnern - ab Werk aus."),
    ("handels-xp", "Dorf", False, "Keine Erfahrung aus dem Handel - ab Werk aus."),
    ("wanderhaendler", "Dorf", False, "Der Wanderhaendler - ab Werk aus."),
    ("kolbenernte", "Pflanzen", True, "Kolben ernten keine Pflanzen (der Kolben bleibt stehen)."),
    ("wasserernte", "Pflanzen", True, "Wasser macht vor Pflanzen halt."),
    ("kaktusfarm", "Pflanzen", True, "Kein Kaktuswachstum neben festem Block."),
    ("spenderduenger", "Pflanzen", True, "Knochenmehl bleibt im Spender."),
    ("spenderstock", "Pflanzen", True, "Schere und Flasche aus dem Spender am Bienenstock."),
    ("bauern", "Pflanzen", True, "Dorfbewohner-Bauern ernten und pflanzen nicht."),
    ("fuchs", "Pflanzen", True, "Fuechse pfluecken keine Beeren."),
    ("spenderpfeil", "Pflanzen", True, "Spender-Pfeile knicken keinen Chorus."),
    ("sprengernte", "Pflanzen", True, "Sprengung ohne Spieler erntet nichts."),
    ("zerfall", "Pflanzen", True, "Nachbruch ohne Spielerhand gibt keine Beute."),
    ("bauhinweis", "Pflanzen", True,
     "Ein Satz beim Bau einer Maschine neben Pflanzen - nichts wird abgebrochen."),
]

NAMEN = [eintrag[0] for eintrag in REGELN]
AB_WERK = [eintrag[0] for eintrag in REGELN if eintrag[2]]

PFAD_REGELN = ("farmschutz", "regeln")
PFAD_GEBIETE = ("farmschutz", "farmgebiete")
PFAD_PROTOKOLL_REGELN = "farmschutz.regeln"
PFAD_PROTOKOLL_GEBIETE = "farmschutz.farmgebiete"

_NAME = re.compile(r"^[a-z0-9_-]{1,40}$")
_WELT = re.compile(r"^[A-Za-z0-9_.-]{1,60}$")
KOORDINATE_MAX = 30_000_000


class FarmschutzFehler(fs.FreimarkenFehler):
    """Der Text geht an den Nutzer - deutsch und ohne Innereien."""


# ------------------------------------------------------------------ Knoten


def _knoten(text: str, pfad: tuple[str, ...]) -> yaml.Node | None:
    """Der Wertknoten an ``pfad`` oder None."""
    wurzel = yaml.compose(text)
    knoten: yaml.Node | None = wurzel
    for name in pfad:
        if not isinstance(knoten, yaml.MappingNode):
            return None
        gefunden = None
        for schluessel, wert in knoten.value:
            if isinstance(schluessel, yaml.ScalarNode) and schluessel.value == name:
                gefunden = wert
        if gefunden is None:
            return None
        knoten = gefunden
    return knoten


def _roh(text: str, knoten: yaml.Node) -> str:
    return text[knoten.start_mark.index:knoten.end_mark.index]


def _stand(roh: str) -> str:
    """Eine kurze Pruefsumme des Knotentextes - schuetzt vor dem Ueberschreiben."""
    return hashlib.sha1(roh.encode("utf-8")).hexdigest()[:16]


def _zeilenende(text: str) -> str:
    return "\r\n" if "\r\n" in text else "\n"


def _ersetze(text: str, pfad: tuple[str, ...], neu: str) -> str:
    """Setzt ``neu`` an die Stelle des Knotens; alles andere bleibt Byte fuer Byte."""
    knoten = _knoten(text, pfad)
    if knoten is None:
        raise FarmschutzFehler("farmschutz." + ".".join(pfad[1:]) + " steht nicht in der "
                               "config.yml dieses Servers - starte den Server einmal, "
                               "damit das Plugin den Abschnitt nachtraegt.")
    von, bis = knoten.start_mark.index, knoten.end_mark.index
    ergebnis = text[:von] + neu + text[bis:]
    # Gegenprobe: gueltiges YAML, und AUSSER diesem einen Wert ist alles gleich.
    try:
        vorher = yaml.safe_load(text)
        nachher = yaml.safe_load(ergebnis)
    except yaml.YAMLError as fehler:
        raise FarmschutzFehler("Die Aenderung haette die config.yml unlesbar gemacht - es "
                               "wurde nichts geschrieben.") from fehler
    ziel_nachher, ziel_vorher = nachher, vorher
    for name in pfad[:-1]:
        ziel_nachher, ziel_vorher = ziel_nachher[name], ziel_vorher[name]
    ziel_nachher.pop(pfad[-1])
    ziel_vorher.pop(pfad[-1])
    if vorher != nachher:
        raise FarmschutzFehler("Die Aenderung haette mehr als den einen Wert veraendert - "
                               "es wurde nichts geschrieben.")
    return ergebnis


# ------------------------------------------------------------------ Regeln


def _wert(text: str, pfad: tuple[str, ...]) -> Any:
    geladen = yaml.safe_load(text) or {}
    for name in pfad:
        if not isinstance(geladen, dict):
            return None
        geladen = geladen.get(name)
    return geladen


def lies_regeln(server: Server) -> dict[str, Any]:
    """Der Stand der Schalter: je Regel an/aus, dazu die Namen, die das Plugin nicht kennt."""
    text = fs.lies_datei(server, fs.PFAD_CONFIG)
    knoten = _knoten(text, PFAD_REGELN)
    roh = _wert(text, PFAD_REGELN)
    if knoten is None or not isinstance(roh, list):
        raise FarmschutzFehler("farmschutz.regeln steht nicht als Liste in der config.yml "
                               "dieses Servers.")
    an = {str(name).strip().lower() for name in roh}
    schalter = [{"name": name, "bereich": bereich, "ab_werk": ab_werk,
                 "erklaerung": erklaerung, "an": name in an}
                for name, bereich, ab_werk, erklaerung in REGELN]
    unbekannt = sorted(an - set(NAMEN))
    welten = _wert(text, ("farmschutz", "welten"))
    return {"schalter": schalter, "unbekannt": unbekannt,
            "stand": _stand(_roh(text, knoten)),
            "welten": ({str(k): [str(n) for n in (v or [])] for k, v in welten.items()}
                       if isinstance(welten, dict) else {})}


def _liste_text(namen: list[str], spalte: int, ende: str) -> str:
    """Eine Flow-Liste, auf Zeilen von hoechstens 90 Zeichen verteilt, hinter der Klammer ausgerichtet."""
    zeilen: list[str] = []
    aktuell = "["
    for index, name in enumerate(namen):
        teil = name + ("," if index < len(namen) - 1 else "]")
        if aktuell != "[" and spalte + len(aktuell) + 1 + len(teil) > 90:
            zeilen.append(aktuell.rstrip())
            aktuell = teil
        else:
            aktuell = aktuell + (" " if aktuell != "[" else "") + teil
    zeilen.append(aktuell)
    if not namen:
        return "[]"
    return (ende + " " * (spalte + 1)).join(zeilen)


def setze_regeln(server: Server, an: list[str], *, stand: str = "") -> dict[str, Any]:
    """Schreibt ``farmschutz.regeln`` - genau die Namen aus ``an``, in der Reihenfolge der Tafel.

    Namen, die keine Farmregel sind, werden abgewiesen (nicht stumm geschrieben): Das Plugin
    klagte beim naechsten Laden.
    """
    gewollt = [str(n).strip().lower() for n in an]
    falsch = [n for n in gewollt if n not in NAMEN]
    if falsch:
        raise FarmschutzFehler("Keine Farmregel: " + ", ".join(sorted(set(falsch))) + ".")
    text = fs.lies_datei(server, fs.PFAD_CONFIG)
    knoten = _knoten(text, PFAD_REGELN)
    if knoten is None:
        raise FarmschutzFehler("farmschutz.regeln steht nicht in der config.yml dieses "
                               "Servers.")
    if stand and stand != _stand(_roh(text, knoten)):
        raise FarmschutzFehler("Die Regelliste hat sich seit dem Oeffnen der Seite "
                               "geaendert (ein anderer Zugriff?). Bitte die Seite neu "
                               "laden - es wurde nichts geschrieben.")
    alt_namen = [str(n).strip() for n in (_wert(text, PFAD_REGELN) or [])]
    neu_namen = [n for n in NAMEN if n in set(gewollt)]
    if sorted(alt_namen) == sorted(neu_namen):
        return {"geschrieben": False, "alt": alt_namen, "neu": neu_namen,
                "eingeschaltet": [], "ausgeschaltet": [], "verworfen": []}
    ende = _zeilenende(text)
    neu_text = _ersetze(text, PFAD_REGELN,
                        _liste_text(neu_namen, knoten.start_mark.column, ende))
    fs.schreib_datei(server, fs.PFAD_CONFIG, neu_text)
    return {"geschrieben": True, "alt": alt_namen, "neu": neu_namen,
            "eingeschaltet": [n for n in neu_namen if n not in alt_namen],
            "ausgeschaltet": [n for n in alt_namen if n not in neu_namen and n in NAMEN],
            "verworfen": [n for n in alt_namen if n not in NAMEN]}


# --------------------------------------------------------------- Farmgebiete


def parse_punkt(roh: str, was: str, *, flach: bool = False) -> list[int]:
    """Drei ganze Zahlen aus ``"x y z"`` (Leerzeichen, Komma oder Semikolon).

    Mit ``flach=True`` sind auch zwei erlaubt (``"x z"``, ein Rechteck ueber die ganze Hoehe,
    wie das Plugin es liest) [R49b, G49b].
    """
    teile = [t for t in re.split(r"[\s,;]+", str(roh or "").strip()) if t]
    if len(teile) not in ((2, 3) if flach else (3,)):
        raise FarmschutzFehler(was + ": erwartet werden drei ganze Zahlen (x y z)"
                               + (" oder zwei (x z)" if flach else "") + ", "
                               "gelesen wurde \"" + str(roh or "").strip() + "\".")
    zahlen: list[int] = []
    for teil in teile:
        try:
            wert = int(teil)
        except ValueError as fehler:
            raise FarmschutzFehler(was + ": \"" + teil + "\" ist keine ganze Zahl.") from fehler
        if abs(wert) > KOORDINATE_MAX:
            raise FarmschutzFehler(was + ": " + str(wert) + " liegt ausserhalb der Welt.")
        zahlen.append(wert)
    return zahlen


def _gebiet(name: str, roh: Any) -> dict[str, Any] | None:
    """Ein Eintrag aus der Datei oder None, wenn er nicht lesbar ist."""
    if not isinstance(roh, dict):
        return None
    try:
        von = [int(w) for w in roh.get("von") or []]
        bis = [int(w) for w in roh.get("bis") or []]
    except (TypeError, ValueError):
        return None
    # [x, y, z] oder [x, z] (Rechteck ueber die ganze Hoehe), beide gleich lang [G49b].
    if len(von) not in (2, 3) or len(bis) != len(von) or not roh.get("welt"):
        return None
    return {"name": str(name), "welt": str(roh["welt"]), "von": von, "bis": bis}


def welten_der_datei(text: str) -> list[str]:
    abschnitt = _wert(text, ("welten",))
    return sorted(str(k) for k in abschnitt) if isinstance(abschnitt, dict) else []


def lies_gebiete(server: Server) -> dict[str, Any]:
    """Die Farmgebiete der Datei - lesbare und unlesbare getrennt."""
    text = fs.lies_datei(server, fs.PFAD_CONFIG)
    knoten = _knoten(text, PFAD_GEBIETE)
    if knoten is None:
        raise FarmschutzFehler("farmschutz.farmgebiete steht nicht in der config.yml dieses "
                               "Servers.")
    roh = _wert(text, PFAD_GEBIETE)
    gebiete: list[dict[str, Any]] = []
    unlesbar: list[str] = []
    liste = isinstance(knoten, yaml.SequenceNode)
    if isinstance(roh, dict):
        eintraege = list(roh.items())
    elif isinstance(roh, list):
        eintraege = [((e or {}).get("name", "?") if isinstance(e, dict) else "?", e)
                     for e in roh]
    else:
        eintraege = []
    for name, wert in eintraege:
        gebiet = _gebiet(str(name), wert)
        if gebiet is None:
            unlesbar.append(str(name))
        else:
            gebiete.append(gebiet)
    return {"gebiete": gebiete, "unlesbar": unlesbar, "als_liste": liste,
            "welten": welten_der_datei(text), "stand": _stand(_roh(text, knoten))}


def pruefe_gebiete(gebiete: list[dict[str, Any]], welten: list[str]) -> list[dict[str, Any]]:
    """Sauber gemacht (Ecken geordnet) oder eine Klage mit dem Namen des Gebiets."""
    gesehen: set[str] = set()
    sauber: list[dict[str, Any]] = []
    for g in gebiete:
        name = str(g.get("name") or "").strip().lower()
        if not _NAME.match(name):
            raise FarmschutzFehler("Gebiet \"" + str(g.get("name") or "") + "\": der Name "
                                   "besteht aus 1 bis 40 Kleinbuchstaben, Ziffern, - und _.")
        if name in gesehen:
            raise FarmschutzFehler("Gebiet \"" + name + "\" steht doppelt.")
        gesehen.add(name)
        welt = str(g.get("welt") or "").strip()
        if not _WELT.match(welt) or (welten and welt not in welten):
            raise FarmschutzFehler("Gebiet \"" + name + "\": die Welt \"" + welt
                                   + "\" steht nicht in welten: der config.yml ("
                                   + ", ".join(welten) + ").")
        von, bis = list(g["von"]), list(g["bis"])
        if len(von) != len(bis) or len(von) not in (2, 3):
            raise FarmschutzFehler("Gebiet \"" + name + "\": die Ecken sind je drei ganze "
                                   "Zahlen (x y z) oder je zwei (x z), beide gleich viele.")
        for punkt in (von, bis):
            if any(abs(int(w)) > KOORDINATE_MAX for w in punkt):
                raise FarmschutzFehler("Gebiet \"" + name + "\": die Ecken sind drei ganze "
                                       "Zahlen innerhalb der Welt.")
        unten = [min(int(a), int(b)) for a, b in zip(von, bis)]
        oben = [max(int(a), int(b)) for a, b in zip(von, bis)]
        sauber.append({"name": name, "welt": welt, "von": unten, "bis": oben})
    return sauber


def _gebiete_text(gebiete: list[dict[str, Any]], als_liste: bool, spalte: int,
                  ende: str) -> str:
    if not gebiete:
        return "[]" if als_liste else "{}"
    einzug = " " * (spalte + 2)
    zeilen: list[str] = []
    for g in gebiete:
        ecken = ("von: [" + ", ".join(str(w) for w in g["von"]) + "], bis: ["
                 + ", ".join(str(w) for w in g["bis"]) + "]")
        if als_liste:
            zeilen.append(einzug + "{name: " + g["name"] + ", welt: " + g["welt"] + ", "
                          + ecken + "}")
        else:
            zeilen.append(einzug + g["name"] + ": {welt: " + g["welt"] + ", " + ecken + "}")
    auf, zu = ("[", "]") if als_liste else ("{", "}")
    return auf + ende + ("," + ende).join(zeilen) + zu


def setze_gebiete(server: Server, gebiete: list[dict[str, Any]], *,
                  stand: str = "") -> dict[str, Any]:
    """Schreibt ``farmschutz.farmgebiete`` ganz neu - ueberall dieselbe Form wie in der Datei."""
    text = fs.lies_datei(server, fs.PFAD_CONFIG)
    knoten = _knoten(text, PFAD_GEBIETE)
    if knoten is None:
        raise FarmschutzFehler("farmschutz.farmgebiete steht nicht in der config.yml dieses "
                               "Servers.")
    if stand and stand != _stand(_roh(text, knoten)):
        raise FarmschutzFehler("Die Liste der Farmgebiete hat sich seit dem Oeffnen der "
                               "Seite geaendert (ein anderer Zugriff?). Bitte die Seite "
                               "neu laden - es wurde nichts geschrieben.")
    sauber = pruefe_gebiete(gebiete, welten_der_datei(text))
    alt = lies_gebiete(server)
    if sorted(alt["gebiete"], key=lambda g: g["name"]) == sorted(sauber,
                                                                key=lambda g: g["name"]) \
            and not alt["unlesbar"]:
        return {"geschrieben": False, "alt": alt["gebiete"], "neu": sauber}
    neu_text = _ersetze(text, PFAD_GEBIETE,
                        _gebiete_text(sauber, isinstance(knoten, yaml.SequenceNode),
                                      knoten.start_mark.column, _zeilenende(text)))
    fs.schreib_datei(server, fs.PFAD_CONFIG, neu_text)
    return {"geschrieben": True, "alt": alt["gebiete"], "neu": sauber}


def gebiete_text(gebiete: list[dict[str, Any]]) -> str:
    """Fuer das Protokoll: ``name(welt x y z .. x y z); ...``."""
    if not gebiete:
        return "(keine)"
    return "; ".join(g["name"] + "(" + g["welt"] + " " + " ".join(str(w) for w in g["von"])
                     + " .. " + " ".join(str(w) for w in g["bis"]) + ")" for g in gebiete)


# ----------------------------------------------------------- Seite (Filter)


def ohne_sonderfelder(inhalt: dict[str, Any]) -> dict[str, Any]:
    """Das Feldformular der Seite ohne ``regeln[i]`` und ``farmgebiete`` - dafuer gibt es
    die Schalter und die Gebietsliste; zwei Schreiber fuer dieselbe Stelle verschoeben die
    Stellen unter den Fuessen des anderen."""
    gruppen = []
    for gruppe in inhalt.get("gruppen") or []:
        felder = [f for f in gruppe["felder"]
                  if not (f["pfad"].startswith("farmschutz.regeln[")
                          or f["pfad"].startswith("farmschutz.farmgebiete"))]
        if felder:
            gruppen.append({**gruppe, "felder": felder})
    return {**inhalt, "gruppen": gruppen,
            "felder_gesamt": sum(len(g["felder"]) for g in gruppen)}


def seite_dazu(server: Server) -> dict[str, Any]:
    """Alles, was die Seite ``farmschutz`` ausser den Feldern braucht - ohne zu werfen."""
    raus: dict[str, Any] = {"regeln": None, "gebiete": None, "fehler": []}
    for schluessel, funktion in (("regeln", lies_regeln), ("gebiete", lies_gebiete)):
        try:
            raus[schluessel] = funktion(server)
        except (FarmschutzFehler, fs.FreimarkenFehler, OSError, ValueError, yaml.YAMLError) \
                as fehler:
            raus["fehler"].append(str(fehler))
    return raus
