"""Das Spieler-Wiki - Seiten als Markdown-Dateien unter ``spielerseite/wiki/``.

AUFBAU EINER DATEI (``wiki/<name>.md``, der Dateiname ist die Adresse ``/wiki/<name>``)
Ein Kopf zwischen zwei Zeilen ``---`` mit ``titel``, ``kategorie``, ``reihenfolge`` (ganze
Zahl) und optional ``kurz`` (ein Satz für die Übersicht). Danach der Text:

- ``## Überschrift`` und ``### Unterüberschrift``
- Absätze, durch eine Leerzeile getrennt
- ``- Punkt`` und ``1. Punkt`` für Aufzählungen
- ``| a | b |`` für Tabellen (erste Zeile Kopf, zweite ``|---|---|``)
- ``> Satz`` für einen Hinweiskasten
- im Text ``**fett**``, `` `Befehl` `` und ``[Wort](/wiki/seite)``
- eine Zeile nur mit ``![Alt](/statisch/bilder/orte/<schluessel>.webp)`` (oder ``titel/``,
  optional mit ``"Unterschrift"`` nach dem Pfad) für ein Bild; mehrere untereinander
  werden eine Galerie. Ein Schlüssel, der nicht in ``bilder.json`` steht, fällt weg.
- im Text ``![Name](/statisch/bilder/gegenstand/<id>.webp)`` für eine Gegenstands-Ikone

SICHER, OHNE HTML
Der Text wird hier in Blöcke und Textstücke zerlegt; die Vorlage setzt jedes Stück mit
Autoescape ein. Nichts aus einer Datei wird je HTML - ``<script>`` steht als Text da. Ein
Verweis führt nur auf einen Pfad dieser Seite (``/...``, nicht ``//``) oder einen Anker
(``#...``); alles andere bleibt bloßer Text.

ZAHLEN
Preise und Gebühren sind im Betrieb einstellbar. Die Seiten nennen sie als "Vorgabe" und
verweisen auf den Befehl im Spiel, der den aktuellen Wert zeigt.

Die Dateien werden nur neu gelesen, wenn sich eine geändert hat (Name, Zeit, Größe).
"""
from __future__ import annotations

import re
import threading
from dataclasses import dataclass, field
from pathlib import Path

from spielerseite import bilder

ORDNER = Path(__file__).resolve().parent / "wiki"

MUSTER_NAME = re.compile(r"[a-z0-9][a-z0-9-]{0,63}")
MUSTER_ANKER = re.compile(r"[a-z0-9-]{1,80}")
# Ein Pfad dieser Seite: beginnt mit EINEM Schrägstrich, nur harmlose Zeichen.
MUSTER_PFAD = re.compile(r"/(?!/)[A-Za-z0-9/_.\-?=&]*(#[a-z0-9-]+)?")
# Vorn die Bilder: eine Gegenstands-Ikone im Text; jede andere ![..](..)-Folge bleibt bloßer
# Alt-Text (nie ein loses "!" mit Verweis).
MUSTER_INLINE = re.compile(r"!\[(?P<ikonalt>[^\]|\"]+)\]"
                           r"\(/statisch/bilder/gegenstand/(?P<ikon>[a-z0-9_]{1,64})\.webp\)"
                           r"|!\[(?P<bildalt>[^\]]*)\]\([^)]*\)"
                           r"|\*\*(?P<fett>.+?)\*\*|`(?P<code>[^`]+)`"
                           r"|\[(?P<wort>[^\]]+)\]\((?P<ziel>[^)\s]+)\)")
# Eine Zeile, die nur aus einem Orts- oder Titelbild besteht; der Titel in "" ist optional
# und ersetzt die Unterschrift aus dem Manifest.
MUSTER_BILDZEILE = re.compile(r"!\[(?P<alt>[^\]|\"]+)\]"
                              r"\(/statisch/bilder/(?P<ordner>orte|titel)/(?P<schluessel>[a-z0-9_]{1,64})\.webp"
                              r"(?: \"(?P<titel>[^\"|\]]+)\")?\)")
MUSTER_BILD_ROH = re.compile(r"!\[[^\]]*\]\([^)]*\)")
MUSTER_LISTE_ZAHL = re.compile(r"\d{1,3}\. ")

SUCHE_HOECHSTENS_ZEICHEN = 80
SUCHE_HOECHSTENS_TREFFER = 30
AUSSCHNITT = 70

PFLICHT = ("titel", "kategorie", "reihenfolge")


class WikiFehler(ValueError):
    """Eine Datei, die nicht dem Aufbau folgt."""


@dataclass(frozen=True)
class Teil:
    art: str            # "text", "fett", "code", "verweis" oder "ikon" (ziel = Gegenstands-ID)
    text: str
    ziel: str = ""


@dataclass(frozen=True)
class WikiBild:
    bild: bilder.Bild   # geprüft: Schlüssel im Manifest, Dateien vorhanden
    alt: str
    unterschrift: str


@dataclass
class Block:
    art: str            # "h2", "h3", "absatz", "liste", "zahlliste", "tabelle", "hinweis",
                        # "bild", "galerie"
    teile: list[Teil] = field(default_factory=list)          # h2, h3, absatz, hinweis
    punkte: list[list[Teil]] = field(default_factory=list)   # liste, zahlliste
    kopf: list[list[Teil]] = field(default_factory=list)     # tabelle
    zeilen: list[list[list[Teil]]] = field(default_factory=list)
    anker: str = ""
    bilder: list[WikiBild] = field(default_factory=list)     # bild, galerie


@dataclass
class Seite:
    name: str
    titel: str
    kategorie: str
    reihenfolge: int
    kurz: str
    bloecke: list[Block]
    klartext: str                         # für die Suche, ohne Zeichen des Aufbaus

    @property
    def gliederung(self) -> list[Block]:
        return [b for b in self.bloecke if b.art == "h2"]


@dataclass
class Kategorie:
    name: str
    seiten: list[Seite]


@dataclass
class Treffer:
    seite: Seite
    vor: str
    fund: str
    nach: str


# --- Zerlegen -------------------------------------------------------------------------------

def _ziel_gilt(ziel: str) -> bool:
    if ziel.startswith("#"):
        return bool(MUSTER_ANKER.fullmatch(ziel[1:]))
    return bool(MUSTER_PFAD.fullmatch(ziel))


def teile(text: str) -> list[Teil]:
    """Eine Zeile in Textstücke. Ein Verweis mit fremdem Ziel bleibt bloßer Text."""
    raus: list[Teil] = []
    pos = 0
    for m in MUSTER_INLINE.finditer(text):
        if m.start() > pos:
            raus.append(Teil("text", text[pos:m.start()]))
        if m.group("ikon") is not None:
            alt, kennung = m.group("ikonalt").strip(), m.group("ikon")
            raus.append(Teil("ikon", alt, kennung) if alt and bilder.gegenstand(kennung)
                        else Teil("text", alt))
        elif m.group("bildalt") is not None:
            if m.group("bildalt").strip():
                raus.append(Teil("text", m.group("bildalt").strip()))
        elif m.group("fett") is not None:
            raus.append(Teil("fett", m.group("fett")))
        elif m.group("code") is not None:
            raus.append(Teil("code", m.group("code")))
        else:
            wort, ziel = m.group("wort"), m.group("ziel")
            raus.append(Teil("verweis", wort, ziel) if _ziel_gilt(ziel) else Teil("text", wort))
        pos = m.end()
    if pos < len(text):
        raus.append(Teil("text", text[pos:]))
    return raus


def klar(teile_: list[Teil]) -> str:
    return "".join(t.text for t in teile_)


def anker(text: str, vergeben: set[str]) -> str:
    grund = re.sub(r"[^a-z0-9]+", "-", falte(text)).strip("-")[:60] or "abschnitt"
    name, n = grund, 2
    while name in vergeben:
        name, n = f"{grund}-{n}", n + 1
    vergeben.add(name)
    return name


def _zellen(zeile: str) -> list[str]:
    inhalt = zeile.strip()
    if inhalt.startswith("|"):
        inhalt = inhalt[1:]
    if inhalt.endswith("|"):
        inhalt = inhalt[:-1]
    return [z.strip() for z in inhalt.split("|")]


def _ist_trenner(zeile: str) -> bool:
    return all(re.fullmatch(r":?-{3,}:?", z) for z in _zellen(zeile))


def bloecke(text: str) -> list[Block]:
    ergebnis: list[Block] = []
    offen: Block | None = None
    absatz: list[str] = []
    vergeben: set[str] = set()

    def absatz_schliessen() -> None:
        nonlocal absatz
        if absatz:
            ergebnis.append(Block("absatz", teile(" ".join(absatz))))
            absatz = []

    for roh in text.replace("\r\n", "\n").replace("\r", "\n").split("\n"):
        zeile = roh.strip()
        if not zeile:
            absatz_schliessen()
            offen = None
            continue
        if MUSTER_BILD_ROH.fullmatch(zeile):
            # Eine Bildzeile: gültig nur mit festem Pfad und Eintrag im Manifest, sonst
            # fällt sie ganz weg. Mehrere direkt untereinander ergeben eine Galerie.
            absatz_schliessen()
            m = MUSTER_BILDZEILE.fullmatch(zeile)
            bild = bilder.hole(m.group("schluessel"), m.group("ordner")) if m else None
            if m is None or bild is None:
                continue
            wb = WikiBild(bild, m.group("alt").strip(),
                          (m.group("titel") or bild.unterschrift).strip())
            if offen is not None and offen.art in ("bild", "galerie"):
                offen.art = "galerie"
                offen.bilder.append(wb)
            else:
                offen = Block("bild", bilder=[wb])
                ergebnis.append(offen)
            continue
        if zeile.startswith("## ") or zeile.startswith("### "):
            absatz_schliessen()
            art = "h2" if zeile.startswith("## ") else "h3"
            inhalt = zeile.split(" ", 1)[1].strip()
            ergebnis.append(Block(art, teile(inhalt), anker=anker(inhalt, vergeben)))
            offen = None
            continue
        if zeile.startswith("|"):
            absatz_schliessen()
            if offen is None or offen.art != "tabelle":
                offen = Block("tabelle", kopf=[teile(z) for z in _zellen(zeile)])
                ergebnis.append(offen)
            elif not offen.zeilen and _ist_trenner(zeile):
                pass
            else:
                offen.zeilen.append([teile(z) for z in _zellen(zeile)])
            continue
        if zeile.startswith("> "):
            absatz_schliessen()
            if offen is None or offen.art != "hinweis":
                offen = Block("hinweis")
                ergebnis.append(offen)
            elif offen.teile:
                offen.teile.append(Teil("text", " "))
            offen.teile.extend(teile(zeile[2:].strip()))
            continue
        zahl = MUSTER_LISTE_ZAHL.match(zeile)
        if zeile.startswith("- ") or zahl:
            absatz_schliessen()
            art = "liste" if zeile.startswith("- ") else "zahlliste"
            inhalt = zeile[2:] if art == "liste" else zeile[zahl.end():]  # type: ignore[union-attr]
            if offen is None or offen.art != art:
                offen = Block(art)
                ergebnis.append(offen)
            offen.punkte.append(teile(inhalt.strip()))
            continue
        if offen is not None and offen.art in ("liste", "zahlliste") and roh[:1] in (" ", "\t"):
            # Fortsetzung eines Punkts (eingerückt)
            offen.punkte[-1].extend([Teil("text", " ")] + teile(zeile))
            continue
        offen = None
        absatz.append(zeile)
    absatz_schliessen()
    return ergebnis


def _klartext(bloecke_: list[Block]) -> str:
    stuecke: list[str] = []
    for b in bloecke_:
        stuecke.append(klar(b.teile))
        stuecke.extend(klar(p) for p in b.punkte)
        stuecke.extend(klar(z) for z in b.kopf)
        for zeile in b.zeilen:
            stuecke.extend(klar(z) for z in zeile)
        for w in b.bilder:
            stuecke.extend((w.alt, w.unterschrift))
    return " ".join(s for s in stuecke if s)


def kopf_und_rumpf(text: str, name: str) -> tuple[dict[str, str], str]:
    zeilen = text.replace("\r\n", "\n").split("\n")
    if not zeilen or zeilen[0].strip() != "---":
        raise WikiFehler(f"{name}: der Kopf fehlt (erste Zeile ---)")
    kopf: dict[str, str] = {}
    for i, zeile in enumerate(zeilen[1:], start=1):
        if zeile.strip() == "---":
            return kopf, "\n".join(zeilen[i + 1:])
        if not zeile.strip():
            continue
        schluessel, trenner, wert = zeile.partition(":")
        if not trenner:
            raise WikiFehler(f"{name}: Kopfzeile ohne Doppelpunkt: {zeile!r}")
        kopf[schluessel.strip()] = wert.strip()
    raise WikiFehler(f"{name}: der Kopf endet nicht (zweite Zeile ---)")


def lies_seite(name: str, text: str) -> Seite:
    kopf, rumpf = kopf_und_rumpf(text, name)
    for pflicht in PFLICHT:
        if not kopf.get(pflicht):
            raise WikiFehler(f"{name}: im Kopf fehlt {pflicht}")
    try:
        reihenfolge = int(kopf["reihenfolge"])
    except ValueError as fehler:
        raise WikiFehler(f"{name}: reihenfolge ist keine ganze Zahl") from fehler
    b = bloecke(rumpf)
    kurz = kopf.get("kurz", "")
    return Seite(name=name, titel=kopf["titel"], kategorie=kopf["kategorie"],
                 reihenfolge=reihenfolge, kurz=kurz, bloecke=b,
                 klartext=" ".join([kopf["titel"], kurz, _klartext(b)]))


# --- Laden ----------------------------------------------------------------------------------

@dataclass
class Wiki:
    seiten: dict[str, Seite]
    reihe: list[Seite]                   # Kategorie (nach ihrer kleinsten Reihenfolge), dann Seite
    kategorien: list[Kategorie]

    def nachbarn(self, name: str) -> tuple[Seite | None, Seite | None]:
        namen = [s.name for s in self.reihe]
        i = namen.index(name)
        return (self.reihe[i - 1] if i > 0 else None,
                self.reihe[i + 1] if i + 1 < len(self.reihe) else None)


def baue_wiki(seiten: list[Seite]) -> Wiki:
    gruppen: dict[str, list[Seite]] = {}
    for s in seiten:
        gruppen.setdefault(s.kategorie, []).append(s)
    kategorien = [Kategorie(k, sorted(v, key=lambda s: (s.reihenfolge, s.titel)))
                  for k, v in gruppen.items()]
    kategorien.sort(key=lambda k: (min(s.reihenfolge for s in k.seiten), k.name))
    reihe = [s for k in kategorien for s in k.seiten]
    return Wiki(seiten={s.name: s for s in reihe}, reihe=reihe, kategorien=kategorien)


_sperre = threading.Lock()
_stand: dict[Path, tuple[tuple, Wiki]] = {}


def lade(ordner: Path = ORDNER) -> Wiki:
    """Alle Seiten des Ordners. Eine Datei mit falschem Namen (oder ``_`` vorn) fällt weg;
    eine mit kaputtem Kopf auch - die Probe ``test_wiki`` hält fest, dass es keine gibt."""
    try:
        dateien = sorted(p for p in ordner.glob("*.md") if p.is_file())
        kennung = tuple((p.name, p.stat().st_mtime_ns, p.stat().st_size) for p in dateien)
        kennung += (bilder.kennung(),)   # Bilder prüft schon das Zerlegen
    except OSError:
        return baue_wiki([])
    with _sperre:
        alt = _stand.get(ordner)
        if alt is not None and alt[0] == kennung:
            return alt[1]
    seiten: list[Seite] = []
    for p in dateien:
        if not MUSTER_NAME.fullmatch(p.stem):
            continue
        try:
            seiten.append(lies_seite(p.stem, p.read_text(encoding="utf-8")))
        except (OSError, UnicodeDecodeError, WikiFehler):
            continue
    wiki = baue_wiki(seiten)
    with _sperre:
        _stand[ordner] = (kennung, wiki)
    return wiki


# --- Suchen ---------------------------------------------------------------------------------

FALTEN = {"ä": "ae", "ö": "oe", "ü": "ue", "ß": "ss", "é": "e", "è": "e"}


def falte(text: str) -> str:
    """Klein und ohne Umlaute: "Fähigkeit" und "Faehigkeit" finden dasselbe."""
    return "".join(FALTEN.get(z, z) for z in text.lower())


def _gefaltet_mit_karte(text: str) -> tuple[str, list[int]]:
    """Der gefaltete Text und je Zeichen darin die Stelle im Original."""
    gefaltet: list[str] = []
    karte: list[int] = []
    for i, z in enumerate(text):
        f = FALTEN.get(z.lower(), z.lower())
        gefaltet.append(f)
        karte.extend([i] * len(f))
    return "".join(gefaltet), karte


def woerter(anfrage: str) -> list[str]:
    return [w for w in re.split(r"\s+", falte(anfrage[:SUCHE_HOECHSTENS_ZEICHEN])) if w][:8]


def suche(wiki: Wiki, anfrage: str) -> list[Treffer]:
    gesucht = woerter(anfrage)
    if not gesucht:
        return []
    bewertet: list[tuple[int, int, Treffer]] = []
    for s in wiki.reihe:
        gefaltet, karte = _gefaltet_mit_karte(s.klartext)
        if not all(w in gefaltet for w in gesucht):
            continue
        titel = falte(s.titel)
        punkte = sum(10 for w in gesucht if w in titel) + sum(gefaltet.count(w) for w in gesucht)
        stelle = gefaltet.find(gesucht[0], len(falte(s.titel)))
        if stelle < 0:
            stelle = gefaltet.find(gesucht[0])
        a = karte[stelle]
        e = karte[stelle + len(gesucht[0]) - 1] + 1
        vor = s.klartext[max(0, a - AUSSCHNITT):a]
        nach = s.klartext[e:e + AUSSCHNITT]
        if a > AUSSCHNITT:
            vor = "… " + vor.split(" ", 1)[-1]
        if e + AUSSCHNITT < len(s.klartext):
            nach = nach.rsplit(" ", 1)[0] + " …"
        bewertet.append((-punkte, len(bewertet), Treffer(s, vor, s.klartext[a:e], nach)))
    bewertet.sort(key=lambda t: (t[0], t[1]))
    return [t for _, _, t in bewertet][:SUCHE_HOECHSTENS_TREFFER]
