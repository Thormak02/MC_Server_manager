"""Altfurt - die Karte der Spawnstadt: ``GET /altfurt`` (Stadt) und ``?ansicht=umland``.

Die Daten liegen fertig unter ``statisch/altfurt/``: ``karte.json`` mit den Orten,
``karte.png`` (die Stadt von oben) und ``umland.png`` (die Welt drumherum). Ein Werkzeug
schreibt sie neu, sobald sich die Stadt ändert - die Seite sieht darum bei jedem Aufruf
nach, liest die Datei aber nur nach einer Änderung wirklich neu (``_lies`` merkt sich das
Ergebnis je Stand der Datei).

WAS DIE SEITE AUS DER DATEI NIMMT
Jeden Ort, den sie versteht: einen Namen (Text) und eine Lage - ``kasten`` [x1, z1, x2, z2]
oder ``punkt`` [x, z] in Blöcken -, dazu ``art``, ``text``, ``ziel``, ``zielname`` und
``nr``. Ein Ort ohne Namen oder Lage fällt still weg; eine fehlende oder kaputte Datei zeigt
einen Satz statt der Karte (200, nie 500). Eine Art, die ``ARTEN`` nicht kennt, erscheint
neutral gefärbt und mit ihrem Schlüssel in der Legende - neue Arten brauchen keinen Code.
Schönere Namen für die Legende darf die Datei unter ``arten`` mitbringen.

Gezeichnet wird in Blöcken: Die ``viewBox`` der Überlagerung ist der Ausschnitt von ``von``
bis ``bis``, ein Kasten deckt seine Blöcke ganz (x1 bis x2 einschliesslich), ein Punkt sitzt
in der Mitte seines Blocks. Die Marken wachsen mit dem Ausschnitt (``Masse``), damit sie im
Umland so groß erscheinen wie in der Stadt.

SICHER
Alles aus der Datei geht als Text in die Vorlage (Autoescape). In eine CSS-Klasse kommt nur
ein Schlüssel aus ``ARTEN``, in eine Sprungmarke nur eine geprüfte Kennung, in eine
Bildadresse nur ein geprüfter Dateiname. Das Skript (``statisch/js/altfurt.js``) liest die
Werte aus der fertigen Seite und setzt sie nur als ``textContent``.
"""
from __future__ import annotations

import json
import logging
import math
import re
from dataclasses import dataclass
from functools import lru_cache
from pathlib import Path
from typing import Any

from fastapi import APIRouter
from starlette.requests import Request
from starlette.responses import HTMLResponse

from spielerseite.darstellung import zeige

log = logging.getLogger("spielerseite.altfurt")

router = APIRouter()

ORDNER = Path(__file__).resolve().parent.parent / "statisch" / "altfurt"
KARTE = ORDNER / "karte.json"

# Die bekannten Arten in der Folge der Legende, mit ihrem Namen dort. Der Schlüssel ist
# zugleich die CSS-Klasse (karte-art-<schlüssel>); jede andere Art bekommt NEUTRAL.
ARTEN: dict[str, str] = {
    "ankunft": "Ankunft",
    "gebaeude": "Gebäude",
    "markt": "Marktstände",
    "portal": "Portale",
    "rundgang": "Rundgang",
    "angeln": "Angelplätze",
    "rennen": "Rennstarts",
    "ort": "Orte",
}
NEUTRAL = "sonst"
# Ein Ort ohne Art - im Umland die Regel.
OHNE_ART = "ort"
# Diese Arten tragen ihren Namen (Portale: ihr Ziel) dauernd an der Karte.
BESCHRIFTET = ("portal", "ort")

ANSICHTEN: dict[str, str] = {"stadt": "Stadt", "umland": "Umland"}
VORGABE_ANSICHT = "stadt"
VORGABE_BILD = {"stadt": "karte.png", "umland": "umland.png"}
VORSILBE = {"stadt": "ort-", "umland": "umland-"}

SATZ_FEHLT = "Die Karte von Altfurt ist gerade nicht da – versuch es später noch einmal."
SATZ_UNBEKANNT = "Diese Ansicht gibt es nicht – oben stehen Stadt und Umland."

KENNUNG = re.compile(r"[A-Za-z0-9_-]{1,60}")
BILDNAME = re.compile(r"[A-Za-z0-9_-]{1,60}\.(?:png|webp|jpg)")
# Weiter reicht keine Minecraft-Welt; eine größere Zahl ist ein Fehler in der Datei.
GROESSTE_KOORDINATE = 30_000_000
# Die Breite, für die die Grundmasse gelten (die Stadt: 360 Blöcke).
GRUNDBREITE = 360


# --- Datenformen --------------------------------------------------------------------------

@dataclass(frozen=True)
class Masse:
    """Die Größen der Marken in Blöcken - für die Stadt gesetzt, mit dem Ausschnitt skaliert."""
    m: float

    @property
    def punkt(self) -> float:
        return 4.5 * self.m

    @property
    def nummer(self) -> float:
        return 6 * self.m

    @property
    def raute(self) -> float:
        return 6.5 * self.m

    @property
    def stern(self) -> float:
        return 8.5 * self.m

    @property
    def treffer(self) -> float:
        return 9 * self.m

    @property
    def schrift(self) -> float:
        return 9 * self.m

    @property
    def nr_schrift(self) -> float:
        return 7 * self.m

    @property
    def saum(self) -> float:
        return 2.6 * self.m

    @property
    def abstand(self) -> float:
        return 3 * self.m


@dataclass(frozen=True)
class Rahmen:
    schluessel: str
    x0: int
    z0: int
    breite: int
    hoehe: int
    bild: str                # Dateiname in statisch/altfurt/
    bild_breite: int
    bild_hoehe: int

    @property
    def x_bis(self) -> int:
        return self.x0 + self.breite - 1

    @property
    def z_bis(self) -> int:
        return self.z0 + self.hoehe - 1

    @property
    def viewbox(self) -> str:
        return " ".join(str(w) for w in (self.x0, self.z0, self.breite, self.hoehe))


@dataclass(frozen=True)
class Ort:
    dom: str                 # Sprungmarke in der Seite
    art: str                 # Schlüssel aus der Datei (data-art)
    klasse: str              # Schlüssel aus ARTEN oder NEUTRAL
    artname: str
    name: str
    text: str
    ziel: str                # Weltschlüssel, etwa "hafenwerder"
    zielname: str            # wie das Ziel heißt, etwa "Hafenwerder"
    nr: int | None
    lage: str                # "x -60, z 72"
    # Zeichnung - als fertige Zahlen für die Attribute
    form: str                # flaeche, kreis, raute, stern
    x: str
    y: str
    breite: str
    hoehe: str
    cx: str
    cy: str
    radius: str
    pfad: str
    beschriftung: str
    bx: str
    anker: str


@dataclass(frozen=True)
class Eintrag:
    """Ein Ort der Liste - gleiche Orte (zwölf Angelplätze) stehen in EINEM Eintrag."""
    name: str
    text: str
    zielname: str
    orte: tuple[Ort, ...]


@dataclass(frozen=True)
class Gruppe:
    art: str
    klasse: str
    name: str
    flaechen: tuple[Ort, ...]
    punkte: tuple[Ort, ...]
    rundweg: str
    eintraege: tuple[Eintrag, ...]

    @property
    def anzahl(self) -> int:
        return len(self.flaechen) + len(self.punkte)


@dataclass(frozen=True)
class Ansicht:
    rahmen: Rahmen
    masse: Masse
    gruppen: tuple[Gruppe, ...]
    stadtrahmen: Rahmen | None    # im Umland: wo die Stadt liegt (Verweis auf die Stadtkarte)

    @property
    def schluessel(self) -> str:
        return self.rahmen.schluessel

    def wert(self, name: str) -> str:
        return _f(getattr(self.masse, name))


@dataclass(frozen=True)
class Karte:
    ansichten: dict[str, Ansicht]
    portale: tuple[Ort, ...]


# --- Lesen --------------------------------------------------------------------------------

_zuletzt_gemeldet: list[str] = [""]


def _melde(satz: str) -> None:
    """Eine Warnung nur, wenn sie sich ändert - eine fehlende Datei füllte sonst je Aufruf
    eine Zeile in seite.log."""
    if _zuletzt_gemeldet[0] != satz:
        _zuletzt_gemeldet[0] = satz
        log.warning(satz)


def lies_karte(pfad: Path | None = None) -> Karte | None:
    pfad = KARTE if pfad is None else pfad
    try:
        stand = pfad.stat()
    except OSError as fehler:
        _melde("Karte von Altfurt fehlt (" + type(fehler).__name__ + ")")
        return None
    return _lies(str(pfad), stand.st_mtime_ns, stand.st_size)


@lru_cache(maxsize=4)
def _lies(pfad: str, _geaendert: int, _groesse: int) -> Karte | None:
    try:
        daten = json.loads(Path(pfad).read_text(encoding="utf-8"))
    except (OSError, ValueError, RecursionError) as fehler:
        _melde("Karte von Altfurt nicht lesbar (" + type(fehler).__name__ + ")")
        return None
    if not isinstance(daten, dict):
        _melde("Karte von Altfurt nicht lesbar (kein Objekt)")
        return None
    karte = baue_karte(daten)
    if not karte.ansichten:
        _melde("Karte von Altfurt ohne gültigen Ausschnitt")
        return None
    _zuletzt_gemeldet[0] = ""
    return karte


def baue_karte(daten: dict[str, Any]) -> Karte:
    namen = dict(ARTEN)
    eigene = daten.get("arten")
    if isinstance(eigene, dict):
        namen.update({k: v.strip() for k, v in eigene.items()
                      if isinstance(k, str) and isinstance(v, str) and v.strip()})
    umland = daten.get("umland")
    quellen = {
        "stadt": (daten.get("stadt"), daten.get("orte")),
        "umland": (umland, umland.get("orte") if isinstance(umland, dict) else None),
    }
    rahmen = {s: _rahmen(s, roh) for s, (roh, _) in quellen.items()}
    vergeben: set[str] = set()
    ansichten: dict[str, Ansicht] = {}
    for schluessel, (_, orte) in quellen.items():
        r = rahmen[schluessel]
        if r is None:
            continue
        ansichten[schluessel] = _ansicht(
            r, orte, namen, vergeben,
            stadtrahmen=rahmen["stadt"] if schluessel == "umland" else None)
    portale = tuple(o for a in ansichten.values() for g in a.gruppen if g.art == "portal"
                    for o in g.flaechen + g.punkte)
    return Karte(ansichten=ansichten, portale=portale)


# --- Prüfen -------------------------------------------------------------------------------

def _zahl(wert: Any) -> int | None:
    """Eine Koordinate - ganz, endlich, in der Welt. Wahrheitswerte zählen nicht."""
    if isinstance(wert, bool) or not isinstance(wert, (int, float)):
        return None
    if isinstance(wert, float):
        if not math.isfinite(wert):
            return None
        wert = round(wert)
    return wert if abs(wert) <= GROESSTE_KOORDINATE else None


def _zahlen(wert: Any, anzahl: int) -> tuple[int, ...] | None:
    if not isinstance(wert, list) or len(wert) != anzahl:
        return None
    zahlen = tuple(_zahl(w) for w in wert)
    return None if any(z is None for z in zahlen) else zahlen  # type: ignore[return-value]


def _text(wert: Any) -> str:
    return wert.strip() if isinstance(wert, str) else ""


def _f(wert: float) -> str:
    """Eine Zahl für ein SVG-Attribut: höchstens zwei Stellen, nie mit Exponent."""
    text = ("%.2f" % wert).rstrip("0").rstrip(".")
    return "0" if text in ("", "-0") else text


def _rahmen(schluessel: str, roh: Any) -> Rahmen | None:
    if not isinstance(roh, dict):
        return None
    von, bis = _zahlen(roh.get("von"), 2), _zahlen(roh.get("bis"), 2)
    if von is None or bis is None:
        return None
    breite, hoehe = bis[0] - von[0] + 1, bis[1] - von[1] + 1
    if breite <= 0 or hoehe <= 0:
        return None
    je_pixel = roh.get("blockJePixel")
    if isinstance(je_pixel, bool) or not isinstance(je_pixel, int) or je_pixel <= 0:
        je_pixel = 1
    bild = roh.get("bild")
    if not (isinstance(bild, str) and BILDNAME.fullmatch(bild)):
        bild = VORGABE_BILD[schluessel]
    return Rahmen(schluessel=schluessel, x0=von[0], z0=von[1], breite=breite, hoehe=hoehe,
                  bild=bild, bild_breite=max(1, round(breite / je_pixel)),
                  bild_hoehe=max(1, round(hoehe / je_pixel)))


def _kennung(roh: Any, nummer: int, vergeben: set[str], vorsilbe: str) -> str:
    """Die Sprungmarke: die Kennung aus der Datei, wenn sie taugt und frei ist, sonst die
    laufende Nummer."""
    kandidat = vorsilbe + (roh if isinstance(roh, str) and KENNUNG.fullmatch(roh)
                           else str(nummer))
    if kandidat in vergeben:
        kandidat = vorsilbe + str(nummer)
    basis, zaehler = kandidat, 1
    while kandidat in vergeben:
        zaehler += 1
        kandidat = basis + "-" + str(zaehler)
    vergeben.add(kandidat)
    return kandidat


def _zielname(art: str, name: str, ziel: str, eigener: str) -> str:
    """Wie das Ziel eines Portals heißt: ausdrücklich (``zielname``), sonst aus dem Namen
    ("Portal: Hafenwerder"), sonst der Weltschlüssel."""
    if art != "portal" and not ziel:
        return ""
    if eigener:
        return eigener
    if art == "portal" and name.lower().startswith("portal:"):
        rest = name[len("portal:"):].strip()
        if rest:
            return rest
    return ziel


# --- Zeichnen -----------------------------------------------------------------------------

def _stern(cx: float, cy: float, aussen: float) -> str:
    innen = aussen * 0.45
    punkte = []
    for i in range(10):
        r = aussen if i % 2 == 0 else innen
        winkel = math.radians(-90 + 36 * i)
        punkte.append(_f(cx + r * math.cos(winkel)) + " " + _f(cy + r * math.sin(winkel)))
    return "M" + "L".join(punkte) + "Z"


def _raute(cx: float, cy: float, s: float) -> str:
    return ("M" + _f(cx) + " " + _f(cy - s) + "L" + _f(cx + s) + " " + _f(cy)
            + "L" + _f(cx) + " " + _f(cy + s) + "L" + _f(cx - s) + " " + _f(cy) + "Z")


def _ort(roh: Any, nummer: int, rahmen: Rahmen, masse: Masse, namen: dict[str, str],
         vergeben: set[str]) -> Ort | None:
    if not isinstance(roh, dict):
        return None
    name = _text(roh.get("name"))
    kasten, punkt = _zahlen(roh.get("kasten"), 4), _zahlen(roh.get("punkt"), 2)
    if not name or (kasten is None and punkt is None):
        return None
    art = _text(roh.get("art")) or OHNE_ART
    klasse = art if art in ARTEN else NEUTRAL
    artname = namen.get(art) or art[:1].upper() + art[1:]
    ziel = _text(roh.get("ziel"))
    zielname = _zielname(art, name, ziel, _text(roh.get("zielname")))
    nr = roh.get("nr")
    if isinstance(nr, bool) or not isinstance(nr, int) or not 0 <= nr < 1000:
        nr = None
    dom = _kennung(roh.get("id"), nummer, vergeben, VORSILBE[rahmen.schluessel])

    x = y = breite = hoehe = radius = pfad = ""
    if kasten is not None:
        x1, x2 = sorted((kasten[0], kasten[2]))
        z1, z2 = sorted((kasten[1], kasten[3]))
        cx, cy = (x1 + x2 + 1) / 2, (z1 + z2 + 1) / 2
        lage = "x " + str((x1 + x2) // 2) + ", z " + str((z1 + z2) // 2)
        form = "flaeche"
        x, y, breite, hoehe = str(x1), str(z1), str(x2 - x1 + 1), str(z2 - z1 + 1)
        halb = (x2 - x1 + 1) / 2
    else:
        assert punkt is not None
        cx, cy = punkt[0] + 0.5, punkt[1] + 0.5
        lage = "x " + str(punkt[0]) + ", z " + str(punkt[1])
        if art == "portal":
            form, halb = "raute", masse.raute
            pfad = _raute(cx, cy, masse.raute)
        elif art == "ankunft":
            form, halb = "stern", masse.stern
            pfad = _stern(cx, cy, masse.stern)
        else:
            form = "kreis"
            halb = masse.nummer if nr is not None else masse.punkt
            radius = _f(halb)

    beschriftung = ""
    if art in BESCHRIFTET:
        beschriftung = (zielname or name) if art == "portal" else name
    bx, anker = "", "start"
    if beschriftung:
        abstand = halb + masse.abstand
        laenge = len(beschriftung) * 0.6 * masse.schrift
        links = cx < rahmen.x0 + rahmen.breite / 2
        if links and cx - abstand - laenge < rahmen.x0:
            links = False
        elif not links and cx + abstand + laenge > rahmen.x0 + rahmen.breite:
            links = True
        bx, anker = (_f(cx - abstand), "end") if links else (_f(cx + abstand), "start")

    return Ort(dom=dom, art=art, klasse=klasse, artname=artname, name=name,
               text=_text(roh.get("text")), ziel=ziel, zielname=zielname, nr=nr, lage=lage,
               form=form, x=x, y=y, breite=breite, hoehe=hoehe, cx=_f(cx), cy=_f(cy),
               radius=radius, pfad=pfad, beschriftung=beschriftung, bx=bx, anker=anker)


def _gruppe(art: str, orte: list[Ort]) -> Gruppe:
    if art == "rundgang":
        orte = sorted(orte, key=lambda o: (o.nr is None, o.nr or 0))
    punkte = tuple(o for o in orte if o.form != "flaeche")
    stationen = [o for o in punkte if o.nr is not None]
    rundweg = (" ".join(o.cx + "," + o.cy for o in stationen)
               if art == "rundgang" and len(stationen) >= 2 else "")
    zusammen: dict[tuple[str, str, str], list[Ort]] = {}
    for o in orte:
        zusammen.setdefault((o.name, o.text, o.zielname), []).append(o)
    eintraege = tuple(Eintrag(name=n, text=t, zielname=z, orte=tuple(liste))
                      for (n, t, z), liste in zusammen.items())
    return Gruppe(art=art, klasse=orte[0].klasse, name=orte[0].artname,
                  flaechen=tuple(o for o in orte if o.form == "flaeche"), punkte=punkte,
                  rundweg=rundweg, eintraege=eintraege)


def _ansicht(rahmen: Rahmen, rohe: Any, namen: dict[str, str], vergeben: set[str], *,
             stadtrahmen: Rahmen | None) -> Ansicht:
    masse = Masse(rahmen.breite / GRUNDBREITE)
    orte: list[Ort] = []
    for nummer, roh in enumerate(rohe if isinstance(rohe, list) else [], start=1):
        ort = _ort(roh, nummer, rahmen, masse, namen, vergeben)
        if ort is not None:
            orte.append(ort)
    # Erst die bekannten Arten in ihrer Folge, dann neue in der Folge ihres Auftretens.
    arten = [a for a in ARTEN if any(o.art == a for o in orte)]
    for o in orte:
        if o.art not in arten:
            arten.append(o.art)
    gruppen = tuple(_gruppe(a, [o for o in orte if o.art == a]) for a in arten)
    return Ansicht(rahmen=rahmen, masse=masse, gruppen=gruppen, stadtrahmen=stadtrahmen)


# --- Seite --------------------------------------------------------------------------------

@router.get("/altfurt", response_class=HTMLResponse)
def altfurt(request: Request, ansicht: str = VORGABE_ANSICHT) -> HTMLResponse:
    """Die Ansicht kommt aus der Adresse, aber nur als Schlüssel von ``ANSICHTEN``; ein
    unbekannter ist eine 404 (wie bei den Ranglisten)."""
    if ansicht not in ANSICHTEN:
        return _seite(request, "", None, (), status_code=404, unbekannt=SATZ_UNBEKANNT)
    karte = lies_karte()
    if karte is None:
        return _seite(request, ansicht, None, (), fehler=SATZ_FEHLT)
    bild = karte.ansichten.get(ansicht)
    if bild is None:
        return _seite(request, ansicht, None, karte.portale, fehler=SATZ_FEHLT)
    return _seite(request, ansicht, bild, karte.portale)


def _seite(request: Request, gewaehlt: str, karte: Ansicht | None, portale: tuple[Ort, ...],
           *, status_code: int = 200, unbekannt: str = "", fehler: str = "") -> HTMLResponse:
    return zeige(request, "altfurt.html", status_code=status_code, titel="Altfurt",
                 ansichten=ANSICHTEN, gewaehlt=gewaehlt, karte=karte, portale=portale,
                 unbekannt=unbekannt, fehler=fehler)
