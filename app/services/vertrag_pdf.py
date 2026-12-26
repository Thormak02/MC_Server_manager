"""Die Vertragsunterlagen einer Bestellung als PDF: was bestellt wurde, was der Kaeufer dabei erklaert
hat, AGB, Widerrufsbelehrung und Muster-Widerrufsformular.

Sie haengen an der Vertragsbestaetigung (Paragraf 312f BGB verlangt sie auf einem dauerhaften
Datentraeger; ein Link genuegt dafuer nicht). Die Texte sind Zeichen fuer Zeichen die der Fassung,
der die Bestellung zugestimmt hat (``shop_service.rechtstexte``).

Gebaut mit den Bausteinen des Gutscheins (``gutschein_pdf``): dieselben Schriften und Farben, keine
Fremdbibliothek, gleiche Eingabe gleiche Bytes.
"""
from __future__ import annotations

from app.services import gutschein_pdf as g

RAND_L, RAND_R = 62.0, g.SEITE_B - 62.0
OBEN, UNTEN = g.SEITE_H - 62.0, 66.0
BREITE = RAND_R - RAND_L


class _Buch:
    """Seiten nacheinander fuellen. ``y`` ist die naechste Grundlinie."""

    def __init__(self) -> None:
        self.seiten: list[g._Blatt] = []
        self.neue_seite()

    def neue_seite(self) -> None:
        self.blatt = g._Blatt()
        self.seiten.append(self.blatt)
        self.y = OBEN

    def platz(self, hoehe: float) -> None:
        if self.y - hoehe < UNTEN:
            self.neue_seite()

    def absatz(self, text: str, schrift: str = "H", groesse: float = 9.5, *, vor: float = 0.0,
               nach: float = 6.0, einzug: float = 0.0, farbe: str = g.SCHIEFER,
               punkt: bool = False, mit: float = 0.0) -> None:
        """``mit``: So viel Platz muss nach diesem Absatz noch auf der Seite sein - sonst steht eine
        Ueberschrift allein am Seitenende."""
        zeilenhoehe = groesse * 1.42
        zeilen = g._umbruch(sauber(text), schrift, groesse, BREITE - einzug)
        if self.y != OBEN:
            self.y -= vor
        self.platz(zeilenhoehe * min(len(zeilen), 2) + mit)
        for i, zeile in enumerate(zeilen):
            self.platz(zeilenhoehe)
            self.y -= zeilenhoehe
            if punkt and i == 0:
                self.blatt.text("•", schrift, groesse, self.y, x=RAND_L + einzug - 10,
                                farbe=g.ROT)
            self.blatt.text(zeile, schrift, groesse, self.y, x=RAND_L + einzug, farbe=farbe)
        self.y -= nach


def sauber(text: str) -> str:
    return g._zeile(text, 20_000)


def _kopf(buch: _Buch, titel: str, unter: str = "") -> None:
    g._wappen(buch.blatt, buch.y + 8, 0.9, links=RAND_L)
    buch.blatt.text(sauber(titel), "TB", 19, buch.y - 13, x=RAND_L + 36, farbe=g.ROT)
    buch.y -= 34
    buch.blatt.linie(RAND_L, buch.y, RAND_R, buch.y, g.GOLD, 1.2)
    buch.y -= 10
    if unter:
        buch.absatz(unter, groesse=9.5, farbe=g.LEISE, nach=10)


def _rechtstext(buch: _Buch, text: str, titel: str) -> None:
    """Das Format der Rechtstexte (spielerseite/recht/LIESMICH.md): Absaetze durch Leerzeilen,
    "## " Ueberschrift, "- " Punkt; ein Zeilenende im Absatz bleibt eines (Anschrift). Beginnt der
    Text mit dem Titel, der schon oben auf der Seite steht, faellt die Doppelung weg."""
    zeilen = text.replace("\r", "").strip("\n").split("\n")
    if zeilen[0].removeprefix("## ").strip() == titel:
        del zeilen[0]
    im_punkt = False
    for i, zeile in enumerate(zeilen):
        if not zeile.strip():
            continue
        weiter = i + 1 < len(zeilen) and bool(zeilen[i + 1].strip()) \
            and not zeilen[i + 1].startswith(("## ", "- "))
        if zeile.startswith("## "):
            buch.absatz(zeile[3:], "TB", 12.5, vor=9, nach=4, mit=30)
            im_punkt = False
        elif zeile.startswith("- "):
            buch.absatz(zeile[2:], einzug=16, nach=0 if weiter else 3.5, punkt=True)
            im_punkt = True
        elif im_punkt and zeilen[i - 1].strip():
            buch.absatz(zeile, einzug=16, nach=0 if weiter else 3.5)
        else:
            buch.absatz(zeile, vor=4 if im_punkt else 0, nach=0 if weiter else 6)
            im_punkt = False


def baue(*, nummer: str, angaben: list[tuple[str, str]], erklaerungen: list[str], fassung: str,
         texte: list[tuple[str, str]], betreiber: str) -> bytes:
    """``angaben``: Bezeichnung und Wert der Bestellung; ``texte``: Titel und Text je Dokument."""
    buch = _Buch()
    _kopf(buch, "Vertragsunterlagen", "Deine Bestellung im Shop der Freimarken. Bitte heb diese "
                                      "Datei auf.")
    for name, wert in angaben:
        if not str(wert or "").strip():
            continue
        zeilen = g._umbruch(sauber(wert), "H", 10.5, BREITE - 130)
        buch.platz(18.0 * max(len(zeilen), 1))
        for i, zeile in enumerate(zeilen):
            buch.y -= 17 if i == 0 else 14.5
            if i == 0:
                buch.blatt.text(sauber(name), "H", 9.5, buch.y, x=RAND_L, farbe=g.LEISE)
            buch.blatt.text(zeile, "H", 10.5, buch.y, x=RAND_L + 130)
        buch.y -= 6
        buch.blatt.linie(RAND_L, buch.y, RAND_R, buch.y, g.RAND, 0.6)
    buch.absatz("Das hast du bei der Bestellung erklärt", "TB", 13, vor=20, nach=5, mit=30)
    for satz in erklaerungen:
        buch.absatz(satz, groesse=10, einzug=16, nach=4, punkt=True)
    buch.absatz("Dein Vertragspartner", "TB", 13, vor=14, nach=5, mit=30)
    for zeile in betreiber.splitlines():
        if zeile.strip():
            buch.absatz(zeile, groesse=10, nach=0)
    buch.absatz("Auf den nächsten Seiten: " + ", ".join(titel for titel, _ in texte)
                + " (Fassung " + fassung + ").", groesse=10, vor=18)
    for titel, text in texte:
        buch.neue_seite()
        _kopf(buch, titel, "Fassung " + fassung)
        _rechtstext(buch, text, titel)
    for i, blatt in enumerate(buch.seiten, 1):
        blatt.linie(RAND_L, 46, RAND_R, 46, g.RAND, 0.6)
        blatt.text("Die Freimarken, Bestellung " + sauber(nummer), "H", 8, 34, x=RAND_L,
                   farbe=g.LEISE)
        seite = f"Seite {i} von {len(buch.seiten)}"
        blatt.text(seite, "H", 8, 34, x=RAND_R - g.textbreite(seite, "H", 8), farbe=g.LEISE)
    return g._datei([b"\n".join(b.befehle) for b in buch.seiten],
                    b"Vertragsunterlagen - Die Freimarken")
