"""Druckbarer Geschenkgutschein als PDF - ohne Fremdbibliothek.

PDF 1.4 von Hand: die Standardschriften (Times, Helvetica, Courier; sie muessen nicht
eingebettet werden), WinAnsiEncoding, eine eigene Breitentabelle fuer den Umbruch und
gezeichnete Formen. Kein Zeitstempel, keine Zufalls-ID: gleiche Eingabe, gleiche Bytes.

Aufs Blatt und in die Metadaten kommen weder Bestellnummer noch Preis noch Mailadresse
des Kaeufers - die Funktion nimmt sie gar nicht erst entgegen.

A4 hoch: oben der Gutschein (einmal falten oder ausschneiden), unten die Anleitung.
"""
from __future__ import annotations

import unicodedata
from typing import NamedTuple

SEITE_B, SEITE_H = 595.28, 841.89
MITTE = SEITE_B / 2
FALZ = SEITE_H / 2
# Der Zierrahmen des Gutscheins (links, unten, rechts, oben).
KARTE = (36.0, 447.0, SEITE_B - 36.0, 806.0)

# Farben aus spielerseite/statisch/css/seite.css. Gold nur fuer Linien und Formen:
# als Schrift waere es im Schwarzweissdruck zu blass.
ROT = "8C3431"
GOLD = "C6A15B"
SCHIEFER = "333B40"
LEISE = "535D63"
RAND = "CDD3D1"
WEISS = "FFFFFF"

_SCHRIFTEN = {  # Kuerzel -> PDF-Grundschrift
    "H": "Helvetica", "HB": "Helvetica-Bold", "TR": "Times-Roman", "TB": "Times-Bold",
    "TI": "Times-Italic", "CB": "Courier-Bold",
}

# Laufweiten in 1/1000 der Schriftgroesse fuer die cp1252-Bytes 32..255 (0 = unbelegt).
# Entnommen den metrisch gleichen Schriften Arial und Times New Roman. Courier: fest 600.
_BREITEN = {
    "H": (
        278, 278, 355, 556, 556, 889, 667, 191, 333, 333, 389, 584, 278, 333, 278, 278,
        556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 278, 278, 584, 584, 584, 556,
        1015, 667, 667, 722, 722, 667, 611, 778, 722, 278, 500, 667, 556, 833, 722, 778,
        667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 278, 278, 278, 469, 556,
        333, 556, 556, 500, 556, 556, 278, 556, 556, 222, 222, 500, 222, 833, 556, 556,
        556, 556, 333, 500, 278, 556, 500, 722, 500, 500, 500, 334, 260, 334, 584, 0,
        556, 0, 222, 556, 333, 1000, 556, 556, 333, 1000, 667, 333, 1000, 0, 611, 0,
        0, 222, 222, 333, 333, 350, 556, 1000, 333, 1000, 500, 333, 944, 0, 500, 667,
        278, 333, 556, 556, 556, 556, 260, 556, 333, 737, 370, 556, 584, 333, 737, 552,
        400, 549, 333, 333, 333, 576, 537, 333, 333, 333, 365, 556, 834, 834, 834, 611,
        667, 667, 667, 667, 667, 667, 1000, 722, 667, 667, 667, 667, 278, 278, 278, 278,
        722, 722, 778, 778, 778, 778, 778, 584, 778, 722, 722, 722, 722, 667, 667, 611,
        556, 556, 556, 556, 556, 556, 889, 500, 556, 556, 556, 556, 278, 278, 278, 278,
        556, 556, 556, 556, 556, 556, 556, 549, 611, 556, 556, 556, 556, 500, 556, 500,
    ),
    "HB": (
        278, 333, 474, 556, 556, 889, 722, 238, 333, 333, 389, 584, 278, 333, 278, 278,
        556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 333, 333, 584, 584, 584, 611,
        975, 722, 722, 722, 722, 667, 611, 778, 722, 278, 556, 722, 611, 833, 722, 778,
        667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 333, 278, 333, 584, 556,
        333, 556, 611, 556, 611, 556, 333, 611, 611, 278, 278, 556, 278, 889, 611, 611,
        611, 611, 389, 556, 333, 611, 556, 778, 556, 556, 500, 389, 280, 389, 584, 0,
        556, 0, 278, 556, 500, 1000, 556, 556, 333, 1000, 667, 333, 1000, 0, 611, 0,
        0, 278, 278, 500, 500, 350, 556, 1000, 333, 1000, 556, 333, 944, 0, 500, 667,
        278, 333, 556, 556, 556, 556, 280, 556, 333, 737, 370, 556, 584, 333, 737, 552,
        400, 549, 333, 333, 333, 576, 556, 333, 333, 333, 365, 556, 834, 834, 834, 611,
        722, 722, 722, 722, 722, 722, 1000, 722, 667, 667, 667, 667, 278, 278, 278, 278,
        722, 722, 778, 778, 778, 778, 778, 584, 778, 722, 722, 722, 722, 667, 667, 611,
        556, 556, 556, 556, 556, 556, 889, 556, 556, 556, 556, 556, 278, 278, 278, 278,
        611, 611, 611, 611, 611, 611, 611, 549, 611, 611, 611, 611, 611, 556, 611, 556,
    ),
    "TR": (
        250, 333, 408, 500, 500, 833, 778, 180, 333, 333, 500, 564, 250, 333, 250, 278,
        500, 500, 500, 500, 500, 500, 500, 500, 500, 500, 278, 278, 564, 564, 564, 444,
        921, 722, 667, 667, 722, 611, 556, 722, 722, 333, 389, 722, 611, 889, 722, 722,
        556, 722, 667, 556, 611, 722, 722, 944, 722, 722, 611, 333, 278, 333, 469, 500,
        333, 444, 500, 444, 500, 444, 333, 500, 500, 278, 278, 500, 278, 778, 500, 500,
        500, 500, 333, 389, 278, 500, 500, 722, 500, 500, 444, 480, 200, 480, 541, 0,
        500, 0, 333, 500, 444, 1000, 500, 500, 333, 1000, 556, 333, 889, 0, 611, 0,
        0, 333, 333, 444, 444, 350, 500, 1000, 333, 980, 389, 333, 722, 0, 444, 722,
        250, 333, 500, 500, 500, 500, 200, 500, 333, 760, 276, 500, 564, 333, 760, 500,
        400, 549, 300, 300, 333, 576, 453, 333, 333, 300, 310, 500, 750, 750, 750, 444,
        722, 722, 722, 722, 722, 722, 889, 667, 611, 611, 611, 611, 333, 333, 333, 333,
        722, 722, 722, 722, 722, 722, 722, 564, 722, 722, 722, 722, 722, 722, 556, 500,
        444, 444, 444, 444, 444, 444, 667, 444, 444, 444, 444, 444, 278, 278, 278, 278,
        500, 500, 500, 500, 500, 500, 500, 549, 500, 500, 500, 500, 500, 500, 500, 500,
    ),
    "TB": (
        250, 333, 555, 500, 500, 1000, 833, 278, 333, 333, 500, 570, 250, 333, 250, 278,
        500, 500, 500, 500, 500, 500, 500, 500, 500, 500, 333, 333, 570, 570, 570, 500,
        930, 722, 667, 722, 722, 667, 611, 778, 778, 389, 500, 778, 667, 944, 722, 778,
        611, 778, 722, 556, 667, 722, 722, 1000, 722, 722, 667, 333, 278, 333, 581, 500,
        333, 500, 556, 444, 556, 444, 333, 500, 556, 278, 333, 556, 278, 833, 556, 500,
        556, 556, 444, 389, 333, 556, 500, 722, 500, 500, 444, 394, 220, 394, 520, 0,
        500, 0, 333, 500, 500, 1000, 500, 500, 333, 1000, 556, 333, 1000, 0, 667, 0,
        0, 333, 333, 500, 500, 350, 500, 1000, 333, 1000, 389, 333, 722, 0, 444, 722,
        250, 333, 500, 500, 500, 500, 220, 500, 333, 747, 300, 500, 570, 333, 747, 500,
        400, 549, 300, 300, 333, 576, 540, 333, 333, 300, 330, 500, 750, 750, 750, 500,
        722, 722, 722, 722, 722, 722, 1000, 722, 667, 667, 667, 667, 389, 389, 389, 389,
        722, 722, 778, 778, 778, 778, 778, 570, 778, 722, 722, 722, 722, 722, 611, 556,
        500, 500, 500, 500, 500, 500, 722, 444, 444, 444, 444, 444, 278, 278, 278, 278,
        500, 556, 500, 500, 500, 500, 500, 549, 500, 556, 556, 556, 556, 500, 556, 500,
    ),
    "TI": (
        250, 333, 420, 500, 500, 833, 778, 214, 333, 333, 500, 675, 250, 333, 250, 278,
        500, 500, 500, 500, 500, 500, 500, 500, 500, 500, 333, 333, 675, 675, 675, 500,
        920, 611, 611, 667, 722, 611, 611, 722, 722, 333, 444, 667, 556, 833, 667, 722,
        611, 722, 611, 500, 556, 722, 611, 833, 611, 556, 556, 389, 278, 389, 422, 500,
        333, 500, 500, 444, 500, 444, 278, 500, 500, 278, 278, 444, 278, 722, 500, 500,
        500, 500, 389, 389, 278, 500, 444, 667, 444, 444, 389, 400, 275, 400, 541, 0,
        500, 0, 333, 500, 556, 889, 500, 500, 333, 1000, 500, 333, 944, 0, 556, 0,
        0, 333, 333, 556, 556, 350, 500, 889, 333, 980, 389, 333, 667, 0, 389, 556,
        250, 389, 500, 500, 500, 500, 275, 500, 333, 760, 276, 500, 675, 333, 760, 500,
        400, 549, 300, 300, 333, 576, 523, 250, 333, 300, 310, 500, 750, 750, 750, 500,
        611, 611, 611, 611, 611, 611, 889, 667, 611, 611, 611, 611, 333, 333, 333, 333,
        722, 667, 722, 722, 722, 722, 722, 675, 722, 722, 722, 722, 722, 556, 611, 500,
        500, 500, 500, 500, 500, 500, 667, 444, 444, 444, 444, 444, 278, 278, 278, 278,
        500, 500, 500, 500, 500, 500, 500, 549, 500, 500, 500, 500, 500, 444, 500, 444,
    ),
}

# Buchstaben ohne NFKD-Zerlegung und Zeichen, die es in cp1252 anders gibt.
_UMSCHRIFT = {
    "ł": "l", "Ł": "L", "ı": "i", "ȷ": "j", "đ": "d", "Đ": "D", "ħ": "h", "Ħ": "H",
    "ŧ": "t", "Ŧ": "T", "ŋ": "n", "Ŋ": "N", "ĸ": "k", "ə": "e", "Ə": "E",
    "‐": "-", "‑": "-", "‒": "-", "―": "—", "−": "-", "ʼ": "’", "′": "'", "″": '"',
}


def _druckbar(zeichen: str) -> bool:
    try:
        zeichen.encode("cp1252")
    except UnicodeEncodeError:
        return False
    return True


def _umschreiben(zeichen: str) -> str:
    """Ein Zeichen nach cp1252: unveraendert, Tafel, ohne Akzente - sonst "?"."""
    if _druckbar(zeichen):
        return zeichen
    if zeichen in _UMSCHRIFT:
        return _UMSCHRIFT[zeichen]
    if unicodedata.category(zeichen).startswith("M"):
        return ""
    grund = "".join(_UMSCHRIFT.get(z, z) for z in unicodedata.normalize("NFKD", zeichen)
                    if not unicodedata.combining(z))
    return grund if grund and _druckbar(grund) else "?"


def _zeile(text: str, hoechstens: int) -> str:
    """Eine saubere Zeile: NFC, ohne Steuerzeichen, gekappt, in cp1252 darstellbar."""
    roh = []
    for z in unicodedata.normalize("NFC", str(text or "")):
        art = unicodedata.category(z)
        if art == "Cc" or z.isspace():
            roh.append(" ")
        elif art not in ("Cf", "Cs"):
            roh.append(z)
    gekappt = " ".join("".join(roh).split())[:hoechstens].strip()
    # Nochmal kappen: die Umschreibung kann ein Zeichen auf mehrere strecken.
    return "".join(_umschreiben(z) for z in gekappt)[:hoechstens].strip()


def textbreite(text: str, schrift: str, groesse: float, sperrung: float = 0.0) -> float:
    """Breite in Punkt. ``text`` muss in cp1252 darstellbar sein."""
    daten = text.encode("cp1252")
    if schrift == "CB":
        einheiten = 600 * len(daten)
    else:
        tafel = _BREITEN[schrift]
        einheiten = sum(tafel[b - 32] for b in daten)
    return einheiten * groesse / 1000 + sperrung * max(len(daten) - 1, 0)


def _umbruch(text: str, schrift: str, groesse: float, breite: float) -> list[str]:
    """Wortweise umbrechen; ein Wort, das allein zu breit ist, wird hart getrennt. "§ 13" und
    "z. B." bleiben zusammen."""
    woerter: list[str] = []
    for wort in text.split():
        if woerter and woerter[-1].lstrip("(") in ("§", "§§", "z."):
            woerter[-1] += " " + wort
        else:
            woerter.append(wort)
    zeilen: list[str] = []
    zeile = ""
    for wort in woerter:
        versuch = f"{zeile} {wort}" if zeile else wort
        if textbreite(versuch, schrift, groesse) <= breite:
            zeile = versuch
            continue
        if zeile:
            zeilen.append(zeile)
        while len(wort) > 1 and textbreite(wort, schrift, groesse) > breite:
            n = len(wort) - 1
            while n > 1 and textbreite(wort[:n], schrift, groesse) > breite:
                n -= 1
            zeilen.append(wort[:n])
            wort = wort[n:]
        zeile = wort
    if zeile:
        zeilen.append(zeile)
    return zeilen


def _einpassen(text: str, schrift: str, groesse: float, kleinste: float,
               breite: float) -> tuple[float, list[str]]:
    """Erst verkleinern, bis es in eine Zeile passt; sonst in ``kleinste`` umbrechen."""
    if not text:
        return groesse, []
    while groesse > kleinste and textbreite(text, schrift, groesse) > breite:
        groesse = max(groesse - 0.5, kleinste)
    return groesse, _umbruch(text, schrift, groesse, breite)


class Schriftzug(NamedTuple):
    text: str
    schrift: str
    groesse: float
    x: float  # linker Anfang
    y: float  # Grundlinie
    farbe: str
    sperrung: float = 0.0

    @property
    def breite(self) -> float:
        return textbreite(self.text, self.schrift, self.groesse, self.sperrung)


class _Blatt:
    def __init__(self) -> None:
        self.befehle: list[bytes] = []
        self.schriftzuege: list[Schriftzug] = []

    def roh(self, befehl: str) -> None:
        self.befehle.append(befehl.encode("ascii"))

    def text(self, text: str, schrift: str, groesse: float, y: float, *,
             x: float | None = None, farbe: str = SCHIEFER, sperrung: float = 0.0) -> None:
        """Ohne ``x`` mittig auf dem Blatt."""
        if not text:
            return
        if x is None:
            x = MITTE - textbreite(text, schrift, groesse, sperrung) / 2
        self.schriftzuege.append(Schriftzug(text, schrift, groesse, x, y, farbe, sperrung))
        maskiert = (text.encode("cp1252").replace(b"\\", b"\\\\")
                    .replace(b"(", b"\\(").replace(b")", b"\\)"))
        nummer = list(_SCHRIFTEN).index(schrift) + 1
        kopf = (f"BT /F{nummer} {groesse:.2f} Tf {_rgb(farbe)} rg {sperrung:.2f} Tc "
                f"{x:.2f} {y:.2f} Td (").encode("ascii")
        self.befehle.append(kopf + maskiert + b") Tj ET")

    def linie(self, x1: float, y1: float, x2: float, y2: float, farbe: str,
              dicke: float, strich: str = "") -> None:
        self.roh(f"q {_rgb(farbe)} RG {dicke} w [{strich}] 0 d "
                 f"{x1:.2f} {y1:.2f} m {x2:.2f} {y2:.2f} l S Q")

    def rahmen(self, x1: float, y1: float, x2: float, y2: float, farbe: str,
               dicke: float) -> None:
        self.roh(f"q {_rgb(farbe)} RG {dicke} w "
                 f"{x1:.2f} {y1:.2f} {x2 - x1:.2f} {y2 - y1:.2f} re S Q")


def _rgb(farbe: str) -> str:
    return " ".join(f"{int(farbe[i:i + 2], 16) / 255:.3f}" for i in (0, 2, 4))


def _kreis(x: float, y: float, r: float) -> str:
    k = r * 0.5523
    return (f"{x + r:.2f} {y:.2f} m "
            f"{x + r:.2f} {y + k:.2f} {x + k:.2f} {y + r:.2f} {x:.2f} {y + r:.2f} c "
            f"{x - k:.2f} {y + r:.2f} {x - r:.2f} {y + k:.2f} {x - r:.2f} {y:.2f} c "
            f"{x - r:.2f} {y - k:.2f} {x - k:.2f} {y - r:.2f} {x:.2f} {y - r:.2f} c "
            f"{x + k:.2f} {y - r:.2f} {x + r:.2f} {y - k:.2f} {x + r:.2f} {y:.2f} c h")


def _wappen(blatt: _Blatt, oben: float, massstab: float, links: float | None = None) -> None:
    """spielerseite/statisch/wappen.svg nachgezeichnet (26 x 32, y nach unten)."""
    if links is None:
        links = MITTE - 13 * massstab
    schild = ("1 1 m 25 1 l 25 14 l 25 22.5 19.6 28.2 13 31 c "
              "6.4 28.2 1 22.5 1 14 c h")
    blatt.roh(f"q {massstab} 0 0 {-massstab} {links:.2f} {oben:.2f} cm "
              f"{_rgb(ROT)} rg {_rgb(GOLD)} RG 1.6 w {schild} B "
              f"1.2 w 13 1 m 13 31 l S 1 11 m 25 11 l S "
              f"{_rgb(GOLD)} rg {_kreis(7, 6, 2.2)} f {_kreis(19, 6, 2.2)} f Q")


def _gutschein(blatt: _Blatt, code: str, goldmark: int, fuer: str, von: str,
               gruss: str) -> None:
    """Die obere Haelfte. Der Inhalt steht als Stapel mittig im Rahmen: Was leer ist,
    faellt samt Abstand weg."""
    x1, y1, x2, y2 = KARTE
    blatt.rahmen(x1, y1, x2, y2, ROT, 2.2)
    blatt.rahmen(x1 + 6, y1 + 6, x2 - 6, y2 - 6, GOLD, 0.8)
    breite = 448.0

    mitte: list[tuple[str, str, float, float]] = []  # Text, Schrift, Groesse, Vorschub
    for text, schrift, groesse, kleinste, zeilenfaktor in (
            (f"Für {fuer}" if fuer else "", "TR", 16.0, 11.0, 1.25),
            (f"„{gruss}“" if gruss else "", "TI", 12.5, 11.5, 1.2),
            (f"von {von}" if von else "", "TR", 14.0, 11.0, 1.25)):
        groesse, zeilen = _einpassen(text, schrift, groesse, kleinste, breite)
        for i, zeile in enumerate(zeilen):
            abstand = 5.0 if i == 0 and mitte else 0.0
            mitte.append((zeile, schrift, groesse, groesse * zeilenfaktor + abstand))

    wappen_h = 32 * 1.35
    mitte_h = sum(m[3] for m in mitte) + 12.0
    kasten_h = 58.0
    hoehe = wappen_h + 22 + 34 + 16 + mitte_h + 4 + kasten_h
    y = y2 - ((y2 - y1) - hoehe) / 2

    _wappen(blatt, y, 1.35)
    y -= wappen_h + 18
    blatt.text("DIE FREIMARKEN", "TB", 13, y, farbe=ROT, sperrung=3.0)
    y -= 4 + 30
    titel = f"Gutschein über {int(goldmark)} Goldmark"
    groesse, zeilen = _einpassen(titel, "TR", 30.0, 18.0, breite)
    blatt.text(zeilen[0], "TR", groesse, y)
    y -= 14
    blatt.linie(MITTE - 60, y, MITTE + 60, y, GOLD, 1.2)
    y -= 2
    if mitte:
        y -= 6
        for zeile, schrift, groesse, vorschub in mitte:
            y -= vorschub
            blatt.text(zeile, schrift, groesse, y)
        y -= 6
    else:
        y -= 12

    y -= 4
    groesse, zeilen = _einpassen(code, "CB", 28.0, 14.0, breite - 36)
    code_zeile = zeilen[0] if zeilen else ""
    halb = max(textbreite(code_zeile, "CB", groesse) / 2 + 22, 130.0)
    y -= kasten_h
    blatt.rahmen(MITTE - halb, y, MITTE + halb, y + kasten_h, SCHIEFER, 1.4)
    blatt.text("DEIN GUTSCHEINCODE", "H", 7.5, y + kasten_h - 14, farbe=LEISE,
               sperrung=1.5)
    blatt.text(code_zeile, "CB", groesse, y + 14)


def _anleitung(blatt: _Blatt, code: str, server: str, adresse: str) -> None:
    links, rechts = 72.0, SEITE_B - 72.0
    innen = links + 34
    breite = rechts - innen

    def nummer(ziffer: str, y: float) -> None:
        blatt.roh(f"q {_rgb(ROT)} rg {_kreis(links + 10, y + 4, 10)} f Q")
        x = links + 10 - textbreite(ziffer, "HB", 11) / 2
        blatt.text(ziffer, "HB", 11, y, x=x, farbe=WEISS)

    y = 376.0
    blatt.text("So löst du ihn ein", "TB", 20, y, x=links, farbe=ROT)
    y -= 34
    nummer("1", y)
    satz = "Starte die Minecraft Java Edition und geh auf den Server"
    satz += f" {server}." if server else "."
    for zeile in _umbruch(satz, "H", 11.5, breite):
        blatt.text(zeile, "H", 11.5, y, x=innen)
        y -= 16
    if adresse:
        y -= 4
        blatt.text("Serveradresse:", "H", 9, y, x=innen, farbe=LEISE)
        groesse, zeilen = _einpassen(adresse, "CB", 14.0, 10.0, breite)
        for zeile in zeilen:
            y -= 17
            blatt.text(zeile, "CB", groesse, y, x=innen)
        y -= 16

    y -= 16
    nummer("2", y)
    for zeile in _umbruch("Öffne im Spiel den Chat (Taste T), gib diese Zeile ein und "
                          "drücke die Eingabetaste:", "H", 11.5, breite):
        blatt.text(zeile, "H", 11.5, y, x=innen)
        y -= 16
    y -= 8
    groesse, zeilen = _einpassen(f"/gutschein {code}", "CB", 17.0, 10.0, breite)
    for zeile in zeilen:
        blatt.text(zeile, "CB", groesse, y, x=innen)
        y -= 20

    y -= 8
    blatt.linie(links, y, rechts, y, RAND, 0.8)
    y -= 20
    blatt.text("Wer den Code kennt, kann ihn einlösen. Er gilt einmal und verfällt nicht.",
               "HB", 10.5, y, x=links)


def _fuss(blatt: _Blatt, betreiber: str) -> None:
    breite = SEITE_B - 144
    teile = [t for t in (_zeile(z, 200) for z in str(betreiber or "").splitlines()) if t]
    groesse = 8.0
    while True:
        zeilen = [z for teil in teile for z in _umbruch(teil, "H", groesse, breite)]
        if len(zeilen) <= 7 or groesse <= 6.0:
            break
        groesse -= 0.5
    if len(zeilen) > 7:  # Notbremse: nie in die Anleitung hineinwachsen.
        zeilen = zeilen[:6] + ["…"]
    y = 36.0
    blatt.text("Kein offizielles Minecraft-Produkt; nicht von Mojang oder Microsoft "
               "genehmigt oder mit ihnen verbunden.", "H", 7.5, y, farbe=LEISE)
    y += 8 + len(zeilen) * (groesse + 2)
    for zeile in zeilen:
        blatt.text(zeile, "H", groesse, y, farbe=LEISE)
        y -= groesse + 2


def _setze(code: str, goldmark: int, fuer: str, von: str, gruss: str, server: str,
           adresse: str, betreiber: str) -> _Blatt:
    """Alles auf das Blatt setzen - getrennt vom Dateibau, damit die Probe messen kann."""
    code = _zeile(code, 40)
    blank = code.replace("-", "").replace(" ", "")
    if len(blank) == 16:  # die Form der Mail (shop_service.anzeigeform)
        code = "-".join(blank[i:i + 4] for i in range(0, 16, 4)).upper()
    blatt = _Blatt()
    _gutschein(blatt, code, goldmark, _zeile(fuer, 40), _zeile(von, 40), _zeile(gruss, 200))
    blatt.linie(18, FALZ, SEITE_B - 18, FALZ, RAND, 0.6, "3 4")
    _anleitung(blatt, code, _zeile(server, 80), _zeile(adresse, 80))
    _fuss(blatt, betreiber)
    return blatt


def _datei(seiten: list[bytes], titel: bytes) -> bytes:
    """Die Datei aus dem Inhalt ihrer Seiten. ``titel`` in cp1252, ohne Klammern."""
    erste_schrift = 3 + 2 * len(seiten)
    schriften = " ".join(f"/F{n} {erste_schrift + n - 1} 0 R"
                         for n in range(1, len(_SCHRIFTEN) + 1))
    info = erste_schrift + len(_SCHRIFTEN)
    kinder = " ".join(f"{3 + 2 * i} 0 R" for i in range(len(seiten)))
    blaetter: list[bytes] = []
    for i, inhalt in enumerate(seiten):
        blaetter.append(
            (f"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 {SEITE_B} {SEITE_H}] "
             f"/Contents {4 + 2 * i} 0 R /Resources << /Font << {schriften} >> >> >>"
             ).encode("ascii"))
        blaetter.append(b"<< /Length %d >>\nstream\n%s\nendstream" % (len(inhalt), inhalt))
    objekte = [
        b"<< /Type /Catalog /Pages 2 0 R /Lang (de-DE) >>",
        f"<< /Type /Pages /Kids [{kinder}] /Count {len(seiten)} >>".encode("ascii"),
        *blaetter,
        *(f"<< /Type /Font /Subtype /Type1 /BaseFont /{name} "
          f"/Encoding /WinAnsiEncoding >>".encode("ascii") for name in _SCHRIFTEN.values()),
        b"<< /Title (" + titel + b") >>",
    ]
    aus = bytearray(b"%PDF-1.4\n%\xe2\xe3\xcf\xd3\n")
    versaetze = []
    for nummer, objekt in enumerate(objekte, 1):
        versaetze.append(len(aus))
        aus += b"%d 0 obj\n%s\nendobj\n" % (nummer, objekt)
    xref = len(aus)
    aus += b"xref\n0 %d\n0000000000 65535 f \n" % (len(objekte) + 1)
    for versatz in versaetze:
        aus += b"%010d 00000 n \n" % versatz
    aus += (b"trailer\n<< /Size %d /Root 1 0 R /Info %d 0 R >>\nstartxref\n%d\n%%%%EOF\n"
            % (len(objekte) + 1, info, xref))
    return bytes(aus)


def baue(*, code: str, goldmark: int, fuer: str = "", von: str = "", gruss: str = "",
         server: str = "", adresse: str = "", betreiber: str = "") -> bytes:
    """Der Gutschein als PDF. Leere Felder lassen ihre Zeile ohne Luecke entfallen."""
    blatt = _setze(code, goldmark, fuer, von, gruss, server, adresse, betreiber)
    return _datei([b"\n".join(blatt.befehle)], b"Gutschein - Die Freimarken")
