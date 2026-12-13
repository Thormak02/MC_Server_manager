"""Der lesende Zugang zur Plugin-Datenbank und was er daraus macht.

FUENF TAFELN GEGEN DEN PLUGIN-QUELLTEXT
Das Repo enthaelt beide Seiten, und darum muss keine Liste im Manager gegen sich selbst
geprueft werden: Die Arten einer Besitzzeile, die Zuschlagsnamen, die Rechtevorsilbe und
die Buchungsgruende der Stadtkassen stehen im Java-Quelltext, und die Proben hier lesen
sie dort. Kommt im Plugin eine Art, ein Zuschlag oder ein Stadtgrund dazu, wird eine
Probe rot - und zwar diejenige, deren Name die Sache nennt. Die fuenfte Tafel meldet die
Wege zum Stadtkonto, die bei ``test_kein_weg_zum_stadtkonto_an_der_stadtkasse_vorbei``
aufgezaehlt sind; was beide nicht sehen, steht bei ``_stadtgruende_im_plugin``. In
Stadtkasse.java selbst laesst die fuenfte Tafel den Typnamen nur im Klassenkopf und als
Namen eines Konstruktors zu; dass die Datei Buchungsgrund nur als Parameter nennt, haelt
ein eigener Riegel (``test_die_stadtkasse_nennt_buchungsgrund_nur_als_parameter``).

KEINE MARIADB IM SPIEL
Die Proben fuer Besitz, Konten und Verlauf setzen ``frage`` ab. Eine echte MariaDB im
Probenlauf waere eine Abhaengigkeit, die auf einem fremden Rechner fehlt - und die
Umwandlung, um die es hier geht (Arten benennen, Stadtkassen erkennen, Zeitpunkte
kennzeichnen), haengt nicht am Treiber. Nur fuer die Stadtkassen laeuft die Abfrage
gegen eine SQLite-Datenbank im Speicher: Dort ist die Frage, WELCHE Gruende die
Bedingung durchlaesst, und das weiss nur eine Datenbank, die sie ausfuehrt.
"""
from __future__ import annotations

import functools
import re
import sqlite3
from datetime import datetime, timedelta, timezone
from pathlib import Path

import pytest

JAVA = Path("freimarken")


# -------------------------------------------------------- Tafeln gegen das Plugin

def test_die_arten_sind_die_des_plugins():
    """Die ENUM-Liste von ``parzellen.art`` steht in Datenbank.java - Schritt 29.

    Wer nur 'parzelle' und 'gruppe' kennt, zeigt eine Wolkeninsel als Parzelle an. Die
    Liste vollstaendig zu halten ist darum keine Formsache: Die Spalte unterscheidet
    FUENF verschiedene Dinge, die auf derselben Tabelle liegen.
    """
    from app.services.freimarken_spieldaten_service import ARTEN

    quelle = (JAVA / "daten/src/main/java/de/freimarken/daten/Datenbank.java").read_text(
        encoding="utf-8")
    # Der LETZTE MODIFY auf die Spalte art hat die vollstaendige Liste - jeder davor ist
    # ein frueherer Stand, und ein alter Schritt wird in diesem Haus nie geaendert.
    bloecke = re.findall(
        r"MODIFY COLUMN IF EXISTS art\s*\n\s*ENUM\(([^)]*)\)", quelle)
    assert bloecke, "In Datenbank.java steht kein MODIFY auf die Spalte art"
    im_plugin = set(re.findall(r"'([a-z]+)'", bloecke[-1]))

    assert im_plugin == set(ARTEN), (
        "Die Artenliste des Managers passt nicht zu der des Plugins. Im Plugin: "
        + str(sorted(im_plugin)) + " | im Manager: " + str(sorted(ARTEN)))


def test_die_zuschlaege_sind_die_des_plugins():
    """Die Namen stehen als RECHT_EXTRA_* im Java-Quelltext, nicht in einer Datei.

    Sie sind keine Einstellung des Betreibers - aber auch nichts, was im Programm des
    Managers stehen soll. Der Katalog fuehrt sie, und diese Probe haelt ihn gegen die
    Wirklichkeit.
    """
    from app.services.freimarken_mitglied_service import zuschlaege

    gefunden: set[str] = set()
    for datei in (JAVA / "paper/src/main/java/de/freimarken/paper").glob("*.java"):
        for name in re.findall(r'"freimarken\.extra\.([a-z]+)\."', datei.read_text(
                encoding="utf-8")):
            gefunden.add(name)

    assert gefunden, "Im Plugin steht kein freimarken.extra.<name>. als Konstante"
    assert gefunden == set(zuschlaege()), (
        "Die Zuschlagsliste im Katalog passt nicht zum Plugin. Im Plugin: "
        + str(sorted(gefunden)) + " | im Katalog: " + str(sorted(zuschlaege())))


def test_die_vorsilbe_ist_die_des_plugins():
    """``Rangzahl.ausRecht`` sucht unter genau dieser Vorsilbe.

    Rangzahl.java begruendet es selbst: Ein Schreiber und ein Leser derselben Gestalt an
    zwei Stellen laufen eines Tages auseinander - geschrieben wird
    ``freimarken.parzelle.2``, gelesen ``freimarken.parzellen.``, und der Rang wirkt
    einfach nicht. Rot wird dabei nichts. Hier ist der Schreiber, und diese Probe ist das
    Gegenstueck.
    """
    from app.services.freimarken_mitglied_service import VORSILBE, rechtename

    quelle = (JAVA / "paper/src/main/java/de/freimarken/paper"
              / "ParzellenBefehle.java").read_text(encoding="utf-8")
    assert '"freimarken.extra.parzellen."' in quelle, \
        "Die Konstante im Plugin heisst anders als erwartet"
    assert VORSILBE == "freimarken.extra."
    assert rechtename("parzellen", 3) == "freimarken.extra.parzellen.3"


# Kommentare und Zeichenketten in EINEM Muster: Die Zeichenkette muss mitgelesen werden,
# sonst haelt der Leser das Doppelstrich-Paar in einer Adresse fuer einen Kommentar. Der
# Textblock steht vorn, mit seinen Escapes: Sonst laesen sich seine drei
# Anfuehrungszeichen als leere Zeichenkette und Anfang einer neuen, und eine ungerade Zahl
# von Anfuehrungszeichen im Block verschoebe die Paarung fuer den Code dahinter.
_KOMMENTAR_ODER_TEXT = re.compile(
    r'"""(?:\\.|[^\\])*?"""' r'|"(?:\\.|[^"\\])*"' r"|'(?:\\.|[^'\\])+'"
    r"|//[^\n]*|/\*.*?\*/", re.S)

_GRUENDE_DATEI = "core/src/main/java/de/freimarken/kern/Buchungsgrund.java"
_KASSE_DATEI = "core/src/main/java/de/freimarken/kern/Kasse.java"
_STADTKASSE_DATEI = "core/src/main/java/de/freimarken/kern/Stadtkasse.java"


@functools.lru_cache(maxsize=1)
def _java_quellen_gelesen() -> tuple[tuple[str, str], ...]:
    return tuple((datei.relative_to(JAVA).as_posix(), datei.read_text(encoding="utf-8"))
                 for datei in sorted(JAVA.glob("*/src/main/java/**/*.java")))


def _java_quellen() -> dict[str, str]:
    """Der Hauptcode des Plugins: Pfad unter ``freimarken/`` -> Text jeder Java-Datei.

    Von der Freigabe einmal gelesen; jeder Aufruf bekommt eine eigene Kopie. Die
    Selbstprobe aendert ihre Kopie, und keine Tafel darf davon etwas sehen.
    """
    return dict(_java_quellen_gelesen())


@functools.lru_cache(maxsize=None)
def _ohne_kommentare(quelle: str) -> str:
    """Kommentare durch Leerzeichen ersetzen - eine Erwaehnung dort ist keine Buchung."""
    def ersetze(treffer: re.Match) -> str:
        stueck = treffer.group(0)
        if stueck.startswith(("//", "/*")):
            return re.sub(r"[^\n]", " ", stueck)
        return stueck
    return _KOMMENTAR_ODER_TEXT.sub(ersetze, quelle)


@functools.lru_cache(maxsize=None)
def _nur_code(quelle: str) -> str:
    """Wie ``_ohne_kommentare``, dazu der INHALT jeder Zeichenkette und jedes Textblocks
    als Leerzeichen.

    Fuer die Tafel der Wege am Stadtkonto vorbei: Eine Meldung, in der das Wort Stadtkasse
    steht, ist kein Weg zu einer Stadt, und eine Klammer in einer Zeichenkette verschoebe
    die Klammerpaare. Laenge und Zeilen bleiben, die Stellen sind die der Quelle.
    """
    def ersetze(treffer: re.Match) -> str:
        stueck = treffer.group(0)
        if stueck.startswith(("//", "/*")):
            return re.sub(r"[^\n]", " ", stueck)
        return stueck[0] + re.sub(r"[^\n]", " ", stueck[1:-1]) + stueck[-1]
    return _KOMMENTAR_ODER_TEXT.sub(ersetze, quelle)


@functools.lru_cache(maxsize=None)
def _klammerpaare(code: str) -> tuple[tuple[int, int], ...]:
    """Jedes Paar runder Klammern als (auf, zu); eine offen gebliebene reicht bis zum Ende."""
    offen: list[int] = []
    paare: list[tuple[int, int]] = []
    for treffer in re.finditer(r"[()]", code):
        if treffer.group(0) == "(":
            offen.append(treffer.start())
        elif offen:
            paare.append((offen.pop(), treffer.start()))
    paare.extend((auf, len(code)) for auf in offen)
    return tuple(paare)


def _umschliessende_klammern(code: str, stelle: int) -> list[int]:
    """Die oeffnenden Klammern, in denen ``stelle`` steht - von innen nach aussen."""
    return sorted((auf for auf, zu in _klammerpaare(code) if auf < stelle < zu),
                  reverse=True)


def _name_vor(code: str, auf: int) -> str:
    """Das Wort unmittelbar vor der Klammer bei ``auf`` - der Name des Aufrufs, sonst ''."""
    name = re.search(r"(\w+)\s*$", code[max(0, auf - 200):auf])
    return name.group(1) if name else ""


def _empfaenger(text: str, stelle: int) -> str:
    """Wer den innersten Aufruf empfaengt, in dessen Klammern ``stelle`` steht.

    ``stadtkasse.einzahlen(stadt.get(), gebuehr, Buchungsgrund.X)`` ergibt 'stadtkasse':
    Die geschlossene Klammer von ``get()`` wird uebersprungen. Steht die Stelle in keinem
    Aufruf, kommt '' zurueck.
    """
    tiefe = 0
    for nummer in range(stelle - 1, -1, -1):
        zeichen = text[nummer]
        if zeichen == ")":
            tiefe += 1
        elif zeichen == "(":
            if tiefe == 0:
                vorher = re.search(r"(\w+)\s*\.\s*\w+\s*$", text[max(0, nummer - 200):nummer])
                return vorher.group(1) if vorher else ""
            tiefe -= 1
        elif zeichen in ";{}" and tiefe == 0:
            return ""
    return ""


# Eine Stadtkasse, wie die Tafel der Stadtgruende sie erkennt: Typname, Name, dann eines
# der Zeichen ; , ) = - ein Feld, eine Variable, ein Parameter. Die Tafel der Wege am
# Stadtkonto vorbei laesst eine Deklaration nur in dieser Gestalt durch und liest darum
# dasselbe Muster - und nur, wenn sie genau EINEN Namen erklaert (``_nur_ein_name``):
# Bei zwei Namen hinter einem Typnamen liefert ``findall`` nur den ersten.
_STADTKASSE_ERKLAERT = re.compile(r"\bStadtkasse\s+(\w+)\s*[;,)=]")


def _stadtgruende_im_plugin(quellen: dict[str, str] | None = None) -> dict[str, object]:
    """Welche Gruende das Plugin an einer Stadtkasse nennt und welche anderswo.

    Buchungsgrund.java selbst sagt nicht, auf WELCHES Konto ein Grund geht. Das sagt nur
    der Aufruf: ``Stadtkasse`` ist die eine Stelle, die aus einer Stadt ein Konto macht,
    und wer dort bucht, bucht auf eine Stadt. ``stadt`` sind die Gruende in den Klammern
    eines Aufrufs an einer Stadtkasse, ``anderswo`` jede andere Nennung
    ``Buchungsgrund.X`` - eine Spielerkasse, aber auch eine Liste oder ein Vergleich. Das
    ist strenger als noetig und irrt zur roten Seite. Diese Funktion LIEST nur; dass die
    beiden Mengen getrennt bleiben, haelt die Tafel
    ``test_die_stadtkontogruende_sind_die_des_plugins``.

    ``zahl_aufrufe`` zaehlt die Buchungsaufrufe an einer Stadtkasse unabhaengig davon;
    ein Aufruf, der seinen Grund als Variable bekommt, waere fuer das Muster unsichtbar und
    faellt am Vergleich der beiden Zahlen auf.

    Was das Muster nicht sieht: Eine Stadtkasse erkennt es NUR, wenn sie in derselben
    Datei als Variable, Feld oder Parameter deklariert ist (``_STADTKASSE_ERKLAERT``;
    bei zwei Namen hinter einem Typnamen nur den ersten) und dieser Name direkt als
    Empfaenger des innersten Aufrufs dasteht, in dessen Klammern der Grund steht. Jeder
    andere Weg zum Stadtkonto ist unsichtbar: Sein Grund landet in ``anderswo`` oder
    fehlt, und der Zahlenvergleich bemerkt nichts, denn beide Zahlen haengen an derselben
    Erkennung. Die Wege ueber den Typ Stadtkasse in einer anderen Gestalt und ueber
    ``kasse()`` einer Parzelle in einer Buchung der Kasse meldet
    ``test_kein_weg_zum_stadtkonto_an_der_stadtkasse_vorbei`` selbst als Befund - was sie
    zaehlt, steht dort. Stadtkasse.java selbst deklariert keine Stadtkasse - sie ist die
    Stadtkasse und bucht an der Kasse; ein fester Grund, den die Datei selbst bucht,
    landete in ``anderswo``. Dass sie den Typnamen nur im Klassenkopf und als Namen eines
    Konstruktors nennt, haelt jene zweite Tafel, dass sie Buchungsgrund nur als Parameter
    nennt, ``test_die_stadtkasse_nennt_buchungsgrund_nur_als_parameter``. Unsichtbar fuer
    BEIDE Tafeln bleiben:

    - eine Stadtkasse, deren Typname an dieser Stelle nicht steht: ein Alias ueber
      ``var`` aus einem deklarierten Namen, ein Lambda-Parameter ohne Typ, eine
      Methodenreferenz auf eine Stadtkasse, ein nicht privates Feld, das eine andere Datei
      ueber ``objekt.feld`` erreicht (heute sind alle drei Stadtkasse-Felder privat);
    - ein Buchungsgriff, den Stadtkasse.java ohne den Typnamen herausgibt: ein Objekt
      einer inneren oder anonymen Klasse oder ein Lambda ueber eine Schnittstelle, das
      selbst an der Kasse bucht. An der Aufrufstelle steht vor der Buchung der Griff und
      nicht der deklarierte Name, ihr Grund landet in ``anderswo`` - ein neuer ebenso wie
      ein geteilter; auch der Riegel der Datei bleibt gruen;
    - die Kontonummer einer Stadt, die nicht in den Klammern der Buchung selbst geholt
      wird: vorher in eine Variable gelegt, ein Parameter einer weiterreichenden Methode
      wie Shophandel.bezahle, aus einer Datenbankzeile oder einem anderen Objekt;
    - eine Nennung ohne den Vorsatz ``Buchungsgrund.`` (ein statischer Import, ein
      ``case`` im switch). An einer Stadtkasse faellt sie am Zahlenvergleich auf;
      anderswo fehlt sie in ``anderswo``, und ein dort so gebuchter geteilter Grund
      bliebe unbemerkt. Einen statischen Import von Buchungsgrund gibt es im Plugin heute
      nicht; in Stadtkasse.java meldet ihn der Riegel der Datei.
    """
    if quellen is None:
        quellen = _java_quellen()
    stadt: set[str] = set()
    anderswo: set[str] = set()
    zahl_aufrufe = 0
    zahl_gruende = 0
    for pfad, roh in sorted(quellen.items()):
        if Path(pfad).name == "Buchungsgrund.java":
            continue
        text = _ohne_kommentare(roh)
        kassen = set(_STADTKASSE_ERKLAERT.findall(text))
        if kassen:
            zahl_aufrufe += len(re.findall(
                r"\b(?:" + "|".join(sorted(kassen)) + r")\s*\.\s*"
                r"(?:einzahlen|abbuchen|summeSeit)\s*\(", text))
        for treffer in re.finditer(r"\bBuchungsgrund\.([A-Z][A-Z0-9_]*)\b", text):
            if _empfaenger(text, treffer.start()) in kassen:
                stadt.add(treffer.group(1))
                zahl_gruende += 1
            else:
                anderswo.add(treffer.group(1))
    return {"dateien": len(quellen), "stadt": stadt, "anderswo": anderswo,
            "zahl_aufrufe": zahl_aufrufe, "zahl_gruende": zahl_gruende}


def _schluessel_der_gruende(quellen: dict[str, str] | None = None) -> dict[str, str]:
    """Name -> Schluessel aus Buchungsgrund.java, so wie der Grund in der Datenbank steht."""
    if quellen is None:
        quellen = _java_quellen()
    return dict(re.findall(r'^\s*([A-Z][A-Z0-9_]*)\("([a-z0-9_]+)",\s*Richtung\.',
                           quellen[_GRUENDE_DATEI], re.M))


def test_die_stadtkontogruende_sind_die_des_plugins():
    """``STADTKONTO_GRUENDE`` ist genau die Menge, die das Plugin nur Staedten bucht.

    Daran erkennt der Manager die Kasse einer AUFGELOESTEN Stadt: Ihre Stadtzeile ist
    geloescht, ihre Kassenzeile nicht. Fehlt hier ein Stadtgrund, faellt eine Stadt, die
    nur ihn gebucht hat, als Spieler in die Liste; steht hier ein Grund, der auch einem
    Spieler gebucht wird, steht dieser Spieler als "Stadtkasse" da.

    Darum darf KEIN Grund an einer Stadtkasse auch anderswo stehen. Ein geteilter Grund
    gehoert in keine der beiden Listen richtig: im Manager machte er Spieler zu
    Stadtkassen, ohne ihn faellt eine aufgeloeste Stadt, die nur ihn traegt, als Spieler
    in die Liste. Das gilt fuer einen neuen Grund an der Stadtkasse, den es fuer Spieler
    schon gibt, ebenso wie fuer einen Stadtgrund, der neu auch anderswo gebucht wird.
    """
    _pruefe_stadtgruende(_java_quellen())


# Das Plugin bucht ihn nicht mehr, alte Buchungen tragen ihn aber: Ohne ihn fiele eine
# aufgeloeste Stadt, deren Kasse nur ihn kennt, als Spieler in die Kontenliste.
_FRUEHERE_STADTGRUENDE = {"STADTKASSE_ZURUECK"}


def _pruefe_stadtgruende(quellen: dict[str, str]) -> None:
    """Die Tafel der Stadtgruende an einem Quelltext - dem echten oder einer Kopie."""
    from app.services.freimarken_spieldaten_service import STADTKONTO_GRUENDE

    gefunden = _stadtgruende_im_plugin(quellen)
    schluessel = _schluessel_der_gruende(quellen)
    assert gefunden["dateien"] > 0, "Kein Java-Quelltext gefunden - falscher Ordner?"
    assert gefunden["zahl_aufrufe"] > 0, "Keine Buchung an einer Stadtkasse gefunden"
    assert gefunden["zahl_gruende"] == gefunden["zahl_aufrufe"], (
        "An einer Stadtkasse stehen " + str(gefunden["zahl_aufrufe"]) + " Buchungsaufrufe,"
        " aber nur " + str(gefunden["zahl_gruende"]) + " mit einem Buchungsgrund.X - ein"
        " Aufruf hat eine Gestalt, die diese Probe nicht liest")

    unbekannt = sorted(name for name in gefunden["stadt"] | gefunden["anderswo"]
                       if name not in schluessel)
    assert not unbekannt, "Nicht in Buchungsgrund.java gefunden: " + str(unbekannt)
    # Den Fall "Stadtgrund neu auch anderswo" haelt diese Zeile ALLEIN: Der Vergleich
    # unten liest ``stadt`` ganz und saehe dort keinen Unterschied.
    geteilt = sorted(gefunden["stadt"] & gefunden["anderswo"])
    assert not geteilt, (
        "An der Stadtkasse UND anderswo: " + str(geteilt) + ". Ein geteilter Grund"
        " erkennt keine Stadt - die Buchung an der Stadtkasse braucht einen eigenen Grund.")
    wieder = sorted(_FRUEHERE_STADTGRUENDE & (gefunden["stadt"] | gefunden["anderswo"]))
    assert not wieder, "Wieder gebucht, also kein frueherer Stadtgrund: " + str(wieder)
    im_plugin = {schluessel[name] for name in gefunden["stadt"] | _FRUEHERE_STADTGRUENDE}

    assert len(set(STADTKONTO_GRUENDE)) == len(STADTKONTO_GRUENDE), "doppelter Eintrag"
    assert im_plugin == set(STADTKONTO_GRUENDE), (
        "Die Stadtgruende des Managers passen nicht zum Plugin. Im Plugin an der"
        " Stadtkasse: " + str(sorted(im_plugin)) + " | im Manager: "
        + str(sorted(STADTKONTO_GRUENDE)))


def test_stadtkasse_ausgezahlt_geht_an_den_spieler():
    """Der Name taeuscht: Dieser Grund steht auf dem Konto dessen, der abhebt.

    Die Gegenprobe zur Tafel oben, und sie nennt den einen Grund, an dem der Fehler am
    naechsten liegt - wer nach der Vorsilbe sammelt, nimmt ihn mit.
    """
    from app.services.freimarken_spieldaten_service import STADTKONTO_GRUENDE

    gefunden = _stadtgruende_im_plugin()
    assert _schluessel_der_gruende()["STADTKASSE_AUSGEZAHLT"] == "stadtkasse_ausgezahlt"
    assert "STADTKASSE_AUSGEZAHLT" in gefunden["anderswo"]
    assert "STADTKASSE_AUSGEZAHLT" not in gefunden["stadt"]
    assert "stadtkasse_ausgezahlt" not in STADTKONTO_GRUENDE


# --------------------------------------------- Kein Weg am Stadtkonto vorbei ungesehen

# Wie eine Nennung des Typs Stadtkasse weitergeht; ``_gestalt_der_stadtkasse`` fragt sie
# in dieser Reihenfolge ab.
_STADTKASSE_NEU = re.compile(r"Stadtkasse\s*\(")
_STADTKASSE_IMPORT = re.compile(r"Stadtkasse\s*;")
_STADTKASSE_KONTO = re.compile(r"Stadtkasse\s*(?:\.|::)\s*(?:konto\b|\*)")
_STADTKASSE_ZURUECK = re.compile(r"Stadtkasse\s*(?:\[\s*\]\s*|>\s*)*\w+\s*\(")
# ``kasse()`` einer Parzelle: der Aufruf oder die Methodenreferenz.
_KONTO_DER_PARZELLE = re.compile(r"\bkasse\s*\(\s*\)|::\s*kasse\b")


def _buchungsmethoden_der_kasse(quellen: dict[str, str]) -> frozenset[str]:
    """Die Methoden von Kasse.java mit einem Buchungsgrund in der Parameterliste.

    Gelesen und nicht hier aufgeschrieben: Bekommt die Kasse eine weitere Buchung, gilt
    die Tafel fuer sie ohne Zutun. Dafuer muss JEDE Nennung von Buchungsgrund in
    Kasse.java in einer solchen Parameterliste stehen - sonst liest diese Funktion die
    Datei nicht ganz, und die Tafel wird rot statt blind.
    """
    code = _nur_code(quellen[_KASSE_DATEI])
    methoden: set[str] = set()
    in_parametern = 0
    for name, parameter in re.findall(r"\b(\w+)\s*\(([^()]*)\)", code):
        zahl = len(re.findall(r"\bBuchungsgrund\b", parameter))
        if zahl:
            methoden.add(name)
            in_parametern += zahl
    ueberall = len(re.findall(r"\bBuchungsgrund\b", code))
    assert methoden and in_parametern == ueberall, (
        "Kasse.java nennt Buchungsgrund " + str(ueberall) + " mal, davon "
        + str(in_parametern) + " in der Parameterliste einer Methode " + str(sorted(methoden))
        + ". Die Probe liest die Buchungsmethoden der Kasse nicht ganz.")
    return frozenset(methoden)


# Was hinter dem Komma eines Parameters steht, wenn dort der naechste Parameter beginnt:
# ``final`` und Annotationen (Klammern im Wert bis zwei Ebenen tief), ein Typ (auch mit
# Paketnamen und einer Typannotation hinter dessen Punkt, Typargumente bis drei Ebenen
# tief, Feldklammern), die drei Punkte eines Rest-Parameters, ein Name, Feldklammern
# hinter dem Namen, dann , oder ). Der zweite Name einer Deklaration passt nicht: Hinter
# ihm folgen nur Feldklammern, =, ein Komma oder ;, und das Muster verlangt nach dem Typ
# ein zweites Wort (Faelle D1, D4 und D7 der Selbstprobe). Als zweiter Name gelesen, also
# zur roten Seite falsch: ein Parameter mit tieferen Typargumenten oder tieferen Klammern
# im Annotationswert, mit einer Annotation an Feldklammern oder an den drei Punkten.
_ANNOTATION = r"@\s*[\w.]+(?:\s*\((?:[^()]|\([^()]*\))*\))?"
_NOCH_EIN_PARAMETER = re.compile(
    r"\s*(?:(?:final\b|" + _ANNOTATION + r")\s*)*"
    r"(?:[\w.]*\.\s*(?:" + _ANNOTATION + r"\s*)+)*[\w.]+"
    r"(?:\s*<(?:[^<>;{}()]|<(?:[^<>;{}()]|<[^<>;{}()]*>)*>)*>)?"
    r"(?:\s*\[\s*\])*(?:\s*\.\.\.)?\s*\b\w+(?:\s*\[\s*\])*\s*[,)]")
_ZWEITER_NAME = ("zweiter Name in einer Deklaration - die Tafel der Stadtgruende liest"
                 " nur den ersten")


def _nur_ein_name(code: str, zeichen: int) -> bool:
    """Ob die Deklaration, deren Name vor ``zeichen`` steht, genau EINEN Namen erklaert.

    An ``zeichen`` steht eines der Zeichen ; , ) = aus ``_STADTKASSE_ERKLAERT``. Ein
    Komma schliesst nur dann einen Parameter ab, wenn dahinter ein weiterer Parameter
    beginnt (``_NOCH_EIN_PARAMETER``) - sonst gilt es als zweiter Name. Bei ; ) und =
    gilt bis zum Ende der Anweisung (ein ; oder eine umschliessende Klammer, die sich
    schliesst): kein Komma ausserhalb runder und geschweifter Klammern.

    Zur roten Seite falsch gelesen, also als zweiter Name: die Parameter, die der
    Kommentar an ``_NOCH_EIN_PARAMETER`` nennt, und ein Komma in Typargumenten, das im
    Initialisierer ausserhalb runder Klammern steht - ausdrueckliche Typargumente eines
    Aufrufs (``Map.<String, Integer>of()``), ``new HashMap<String, Integer>()``,
    ``instanceof Map<?, ?>``. Spitze Klammern zaehlen hier bewusst nicht als Klammern: In
    ``a = i < j ? x : y, b = i > j ? x : y`` sind sie Vergleiche, und als Klammer
    gezaehlt verschwaende der zweite Name ``b`` dazwischen (Fall D6 der Selbstprobe).
    """
    if code[zeichen] == ",":
        return bool(_NOCH_EIN_PARAMETER.match(code, zeichen + 1))
    tiefe = 0
    for nummer in range(zeichen, len(code)):
        stueck = code[nummer]
        if stueck in "({":
            tiefe += 1
        elif stueck in ")}":
            if tiefe == 0:
                return True
            tiefe -= 1
        elif tiefe == 0 and stueck in ";,":
            return stueck == ";"
    return True


def _gestalt_der_stadtkasse(code: str, stelle: int, kassen: set[str]) -> str:
    """Wie der Typ Stadtkasse an ``stelle`` steht, als Befund in Worten.

    '' heisst: eine Gestalt, die die Tafel der Stadtgruende liest - eine Deklaration nach
    ``_STADTKASSE_ERKLAERT`` ausserhalb eines record-Kopfes, die genau einen Namen
    erklaert (``_nur_ein_name``), eine Zuweisung ``name = new Stadtkasse(...)`` an einen
    so deklarierten Namen, der Import der Klasse.

    Die Importpruefung schliesst ``static`` nicht aus: Ein statischer Import, der mit dem
    Typ endet, gilt hier als Import der Klasse. javac weist ihn ab - der Typ liegt in
    einem Paket und nicht in einer Klasse -, er ist also harmlos. Ein statischer Import
    von ``Stadtkasse.konto`` (Fall W2 der Selbstprobe) oder mit Stern bleibt ein Befund:
    die Kontonummer ueber die Klasse.
    """
    erklaert = _STADTKASSE_ERKLAERT.match(code, stelle)
    if erklaert:
        klammern = _umschliessende_klammern(code, stelle)
        if klammern and re.search(r"\brecord\s+\w+\s*(?:<[^()]*>\s*)?$",
                                  code[max(0, klammern[0] - 200):klammern[0]]):
            return ("Feld eines record - sein Zugriff ist eine Methode, die eine"
                    " Stadtkasse zurueckgibt")
        if not _nur_ein_name(code, erklaert.end() - 1):
            return _ZWEITER_NAME
        return ""
    vorher = code[max(0, stelle - 200):stelle]
    if _STADTKASSE_NEU.match(code, stelle) and re.search(r"\bnew\s+$", vorher):
        zuweisung = re.search(r"\b(\w+)\s*=\s*new\s+$", vorher)
        if zuweisung and zuweisung.group(1) in kassen:
            return ""
        return "neue Stadtkasse ohne deklarierten Namen"
    if _STADTKASSE_IMPORT.match(code, stelle) and re.search(
            r"(?:^|\n)[ \t]*import\s+[\w.\s]*\.\s*$", vorher):
        return ""
    if _STADTKASSE_KONTO.match(code, stelle):
        return "Stadtkasse.konto an einer Stadtkasse vorbei"
    if _STADTKASSE_ZURUECK.match(code, stelle):
        return "Methode, die eine Stadtkasse zurueckgibt"
    return "Stadtkasse in einer Gestalt, die die Tafel der Stadtgruende nicht liest"


# In Stadtkasse.java selbst gilt fuer den Typnamen eine geschlossene Welt: der Klassenkopf
# ``class Stadtkasse {`` und der Name eines Konstruktors. Vor diesem steht der Anfang der
# Deklaration (; { } oder der Dateianfang), dazwischen hoechstens public, protected,
# private und Annotationen; hinter seiner Klammer folgt der Rumpf oder ``throws``
# (``_RUMPF_FOLGT``). Ein Klassenkopf mit Obertyp ist ein Befund: Ueber den Obertyp
# erreichte eine andere Datei eine Stadtkasse, ohne den Typ zu nennen. JEDE Nennung
# ausser diesen beiden ist ein Befund, auch eine harmlose - also zur roten Seite falsch,
# etwa ``Stadtkasse.class``, ``Stadtkasse.this``, ein equals mit instanceof-Muster oder
# mit Umwandlung, ein Parameter vom eigenen Typ (Kopierkonstruktor, Hilfsmethode),
# Typparameter der Klasse oder des Konstruktors, tiefere Klammern im Annotationswert vor
# dem Konstruktor.
_KLASSENKOPF = re.compile(r"Stadtkasse\s*\{")
_KONSTRUKTOR_VOR = re.compile(
    r"(?:^|[;{}])\s*(?:(?:public|protected|private)\b\s*"
    r"|@\s*[\w.]+(?:\s*\([^()]*\))?\s*)*$")
_IN_DER_STADTKASSE = ("Stadtkasse in Stadtkasse.java, aber weder im Klassenkopf noch als"
                      " Name eines Konstruktors")


def _stadtkasse_in_der_stadtkasse(code: str) -> tuple[list[int], list[str]]:
    """Jede Nennung des Typs Stadtkasse im ``_nur_code`` von Stadtkasse.java, eingeteilt.

    Zurueck kommen die Stellen ausserhalb der beiden erlaubten Rollen und je erlaubter
    Nennung ihre Rolle: 'Klassenkopf' oder 'Konstruktor'.
    """
    stellen: list[int] = []
    rollen: list[str] = []
    for treffer in re.finditer(r"\bStadtkasse\b", code):
        stelle = treffer.start()
        if _KLASSENKOPF.match(code, stelle) and re.search(
                r"\bclass\s+$", code[max(0, stelle - 200):stelle]):
            rollen.append("Klassenkopf")
            continue
        if _STADTKASSE_NEU.match(code, stelle) and _KONSTRUKTOR_VOR.search(code, 0, stelle):
            zu = dict(_klammerpaare(code)).get(code.index("(", stelle))
            if zu is not None and _RUMPF_FOLGT.match(code, zu + 1):
                rollen.append("Konstruktor")
                continue
        stellen.append(stelle)
    return stellen, rollen


def _wege_am_stadtkonto_vorbei(quellen: dict[str, str]) -> list[str]:
    """Die Stellen, an denen das Plugin ein Stadtkonto in einer der Gestalten erreicht,
    die ``test_kein_weg_zum_stadtkonto_an_der_stadtkasse_vorbei`` aufzaehlt - je Stelle
    'Pfad:Zeile: Befund | Quelltextzeile'."""
    methoden = _buchungsmethoden_der_kasse(quellen)
    befunde: list[str] = []
    for pfad, roh in sorted(quellen.items()):
        code = _nur_code(roh)
        stellen: list[tuple[int, str]] = []
        if pfad == _STADTKASSE_DATEI:
            stellen.extend((stelle, _IN_DER_STADTKASSE)
                           for stelle in _stadtkasse_in_der_stadtkasse(code)[0])
        else:
            kassen = set(_STADTKASSE_ERKLAERT.findall(code))
            for treffer in re.finditer(r"\bStadtkasse\b", code):
                gestalt = _gestalt_der_stadtkasse(code, treffer.start(), kassen)
                if gestalt:
                    stellen.append((treffer.start(), gestalt))
        for treffer in _KONTO_DER_PARZELLE.finditer(code):
            in_buchung = sorted(methoden & {
                _name_vor(code, auf)
                for auf in _umschliessende_klammern(code, treffer.start())})
            if in_buchung:
                stellen.append((treffer.start(), "kasse() einer Parzelle in einer Buchung"
                                " der Kasse (" + ", ".join(in_buchung) + ")"))
        for stelle, gestalt in stellen:
            zeile = code.count("\n", 0, stelle)
            befunde.append(pfad + ":" + str(zeile + 1) + ": " + gestalt + " | "
                           + roh.split("\n")[zeile].strip()[:120])
    return befunde


def test_kein_weg_zum_stadtkonto_an_der_stadtkasse_vorbei():
    """Das Plugin erreicht ein Stadtkonto nur ueber eine Gestalt, die eine der beiden
    Tafeln liest.

    ``test_die_stadtkontogruende_sind_die_des_plugins`` sieht eine Buchung auf eine Stadt
    nur an einer Stadtkasse, die in derselben Datei als Feld, Variable oder Parameter
    deklariert ist. Jeder andere Weg legt den Grund lautlos nach ``anderswo``: Ein
    Stadtgrund, der so dazukaeme, oder ein Grund, der so zugleich an Stadt und Spieler
    ginge, liesse jene Tafel gruen - und eine aufgeloeste Stadt fiele im Manager als
    unbekannter Spieler in die Kontenliste. Diese Tafel meldet solche Wege selbst:

    - jede Nennung des Typs Stadtkasse ausserhalb von Stadtkasse.java, die keine
      Gestalt ist, die jene Tafel liest (``_gestalt_der_stadtkasse``). Darunter fallen
      die Kontonummer ueber die Klasse (Aufruf, statischer Import, Methodenreferenz),
      eine Methode, die eine Stadtkasse zurueckgibt (auch in einem Optional), das Feld
      eines record, eine neue Stadtkasse ohne deklarierten Namen (``var``, gleich als
      Empfaenger), eine Liste von Stadtkassen, eine Schleife mit Doppelpunkt, eine
      Umwandlung, eine Deklaration mit einem zweiten Namen hinter dem Typnamen (als
      Feld, als Variable auch in einem Lambda-Block, im Kopf einer for-Schleife);
    - in Stadtkasse.java jede Nennung des Typs ausser im Klassenkopf und als Name eines
      Konstruktors (``_stadtkasse_in_der_stadtkasse``), etwa ein Rueckgabetyp, ein Feld,
      eine neue Stadtkasse, ``Stadtkasse.konto`` mit dem Klassennamen, ein Typargument.
      Die Datei bucht an der Kasse und nicht an einer Stadtkasse. Zugesagt ist hier nur
      der Typname: Eine Methode dort, die eine Stadtkasse zurueckgaebe, oeffnete einen
      Weg, dessen Aufrufstelle in einer anderen Datei den Typ nicht nennt. Einen
      Buchungsgriff, den die Datei ohne den Typnamen herausgibt, sieht diese Tafel nicht
      (Liste bei ``_stadtgruende_im_plugin``). Dass die Datei Buchungsgrund nur als
      Parameter nennt, haelt ``test_die_stadtkasse_nennt_buchungsgrund_nur_als_parameter``;
    - ``kasse()`` einer Parzelle, als Aufruf oder Methodenreferenz, irgendwo in den
      Klammern einer Buchungsmethode der Kasse - welche das sind, liest
      ``_buchungsmethoden_der_kasse`` aus Kasse.java.

    Heute gibt es keinen solchen Weg. Was auch diese Tafel nicht sieht, steht bei
    ``_stadtgruende_im_plugin``; dass jede genannte Gestalt wirklich rot wird, halten die
    Selbstproben unten.
    """
    befunde = _wege_am_stadtkonto_vorbei(_java_quellen())
    assert not befunde, (
        "Ein Weg zum Stadtkonto, den die Tafel der Stadtgruende nicht sieht:\n"
        + "\n".join(befunde) + "\nDie Buchung ueber eine deklarierte Stadtkasse fuehren"
        " oder _stadtgruende_im_plugin um diese Gestalt erweitern.")


# ------------------------------------------- Stadtkasse.java bucht keinen eigenen Grund

# Buchungsgrund als Parameter: davor die oeffnende Klammer oder ein Komma, dazwischen
# hoechstens ``final`` und Annotationen (Klammern im Wert eine Ebene tief); dahinter ein
# Name, dann , oder ). Tiefere Klammern im Annotationswert, etwa ``@A(b = @B(1))`` oder
# ``@A(x = (1))``, liest das Muster nicht: Die Nennung wird ein Befund, also zur roten
# Seite falsch.
_GRUND_PARAMETER_VOR = re.compile(
    r"[(,]\s*(?:(?:final\b|@\s*[\w.]+(?:\s*\([^()]*\))?)\s*)*$")
_GRUND_PARAMETER_NACH = re.compile(r"Buchungsgrund\s+\w+\s*[,)]")
# Die Klammer ist die einer Methode oder eines Konstruktors: Hinter ihr beginnt der
# Rumpf oder ``throws``, und vor ihr steht kein record-Kopf.
_RUMPF_FOLGT = re.compile(r"\s*(?:\{|throws\b)")
_RECORD_KOPF = re.compile(r"\brecord\s+\w+\s*(?:<[^()]*>\s*)?$")
# Eine import-Zeile ohne static, die mit dem Typ endet. Der Leerraum hinter import wird
# ganz genommen - die Vorausschau schliesst auch Leerraum aus; sonst gaebe er bei zwei
# Leerzeichen oder einem Kommentar ein Zeichen ab, und static rutschte in den Paketnamen.
_GRUND_IMPORT_VOR = re.compile(r"[ \t]*import\s+(?!\s|static\b)[\w.\s]*\.\s*")
_GRUND_IMPORT_NACH = re.compile(r"Buchungsgrund\s*;")
_GRUND_IN_DER_STADTKASSE = ("Buchungsgrund in Stadtkasse.java, aber nicht als Parameter"
                            " einer Methode oder eines Konstruktors")


def _methode_des_grundparameters(code: str, stelle: int) -> str | None:
    """Der Name der Methode oder des Konstruktors, deren Parameter vom Typ Buchungsgrund
    an ``stelle`` beginnt - None, wenn dort kein solcher Parameter steht."""
    klammern = _umschliessende_klammern(code, stelle)
    if not klammern or not _GRUND_PARAMETER_NACH.match(code, stelle):
        return None
    auf = klammern[0]
    if not _GRUND_PARAMETER_VOR.search(code[auf:stelle]):
        return None
    zu = dict(_klammerpaare(code))[auf]
    if not _RUMPF_FOLGT.match(code, zu + 1) or _RECORD_KOPF.search(
            code[max(0, auf - 200):auf]):
        return None
    return _name_vor(code, auf)


def _buchungsgrund_in_der_stadtkasse(quellen: dict[str, str]) -> tuple[list[str], list[str]]:
    """Jede Nennung von Buchungsgrund im Code von Stadtkasse.java, eingeteilt.

    Zurueck kommen die Befunde ('Pfad:Zeile: Befund | Quelltextzeile') und je erlaubter
    Nennung der Name ihrer Methode oder 'import'. Gezaehlt wird in ``_nur_code``:
    Kommentare, Zeichenketten und Textbloecke zaehlen nicht.
    """
    roh = quellen[_STADTKASSE_DATEI]
    code = _nur_code(roh)
    befunde: list[str] = []
    erlaubt: list[str] = []
    for treffer in re.finditer(r"\bBuchungsgrund\b", code):
        stelle = treffer.start()
        methode = _methode_des_grundparameters(code, stelle)
        zeilenanfang = code.rfind("\n", 0, stelle) + 1
        if methode is not None:
            erlaubt.append(methode)
        elif (_GRUND_IMPORT_VOR.fullmatch(code, zeilenanfang, stelle)
              and _GRUND_IMPORT_NACH.match(code, stelle)):
            erlaubt.append("import")
        else:
            zeile = code.count("\n", 0, stelle)
            befunde.append(_STADTKASSE_DATEI + ":" + str(zeile + 1) + ": "
                           + _GRUND_IN_DER_STADTKASSE + " | "
                           + roh.split("\n")[zeile].strip()[:120])
    return befunde, erlaubt


def test_die_stadtkasse_nennt_buchungsgrund_nur_als_parameter():
    """Stadtkasse.java bucht keinen Grund, den sie selbst nennt - sie reicht durch.

    Die Datei deklariert keine Stadtkasse - sie ist die Stadtkasse und bucht an der Kasse.
    Die Tafel der Stadtgruende liest dort darum keinen Aufruf als Buchung an einer Stadt:
    Ein fester Grund, den die Datei selbst bucht, laege in ``anderswo``, und kaeme er neu
    dazu, bliebe jene Tafel gruen. Den Typnamen Stadtkasse haelt dort die zweite Tafel
    (nur Klassenkopf und Konstruktor). Dieser Riegel haelt die Datei fuer den Namen
    Buchungsgrund als geschlossene Welt: Im Code (ohne Kommentare, Zeichenketten und
    Textbloecke) steht der Name Buchungsgrund nur

    - als Typ eines Parameters einer Methode oder eines Konstruktors: in deren Klammer
      direkt hinter der Klammer oder einem Komma, davor hoechstens ``final`` und
      Annotationen (tiefere Klammern im Annotationswert werden ein Befund, siehe
      ``_GRUND_PARAMETER_VOR``), dahinter ein Name und , oder ). Hinter der Klammer
      folgt der Rumpf oder ``throws``, und vor ihr steht kein record-Kopf;
    - in einer import-Zeile ohne ``static``, die mit dem Typ endet.

    Jede andere Nennung ist ein Befund: eine Konstante, ein statischer Import (auch mit
    mehr Leerraum oder einem Kommentar vor static), ein Import aus dem Typ heraus, ein
    Feld, eine Variable, ein Rueckgabetyp, eine Methodenreferenz, ``valueOf``, ein Muster
    mit ``instanceof`` oder record, ein Lambda-Parameter, ein record-Kopf, ein Feld oder
    Rest-Parameter von Gruenden, der Typ mit Paketnamen, eine Methode ohne Rumpf, eine
    Buchung hinter einem Textblock - jede mit einem Fall in den Selbstproben unten. Heute
    stehen dort die Parameter von einzahlen, abbuchen und summeSeit.

    Was dieser Riegel nicht sieht: einen festen Grund, der in Stadtkasse.java ohne den
    Namen Buchungsgrund dasteht - die Konstante einer anderen Klasse, ein Grund aus einem
    anderen Objekt, eine Konstante ueber einen Parameter (``grund.X``) -, einen
    Buchungsgriff, den die Datei ohne den Typnamen Stadtkasse herausgibt (ein Objekt einer
    inneren oder anonymen Klasse oder ein Lambda ueber eine Schnittstelle, das selbst an
    der Kasse bucht: Die Datei nennt Buchungsgrund dafuer nur als Parameter einer Methode
    mit Rumpf oder gar nicht, der feste Grund steht beim Aufrufer in einer anderen Datei)
    und alles ausserhalb dieser Datei.
    """
    befunde, erlaubt = _buchungsgrund_in_der_stadtkasse(_java_quellen())
    assert erlaubt, "In Stadtkasse.java steht Buchungsgrund nirgends als Parameter"
    assert not befunde, (
        "Stadtkasse.java nennt Buchungsgrund ausserhalb eines Parameters:\n"
        + "\n".join(befunde) + "\nDen Grund vom Aufrufer hereinreichen lassen - an einer"
        " deklarierten Stadtkasse liest ihn die Tafel der Stadtgruende.")


# ------------------------------------------------- Selbstprobe der beiden Tafeln

_EINSPRITZUNG = "paper/src/main/java/de/freimarken/paper/Einspritzung.java"
_FREISTADTBUCH = "core/src/main/java/de/freimarken/kern/Freistadtbuch.java"
# Bucht das Mietbuch auch einem Spieler - an einer Stadtkasse waere er ein geteilter Grund.
_GETEILT = "Buchungsgrund.LADEN_KAUTION_ZURUECK"
_NEU = "Buchungsgrund.STADTKASSE_NEU"
_FELD = "    private final Stadtkasse stadtkasse = null;\n"


def _setze_dahinter(quellen: dict[str, str], pfad: str, stelle: str, neu: str) -> None:
    text = quellen[pfad]
    assert text.count(stelle) == 1, pfad + ": die Einspritzstelle steht nicht genau einmal da"
    quellen[pfad] = text.replace(stelle, stelle + neu)


def _einspritzung(quellen: dict[str, str], zeile: str, *, kopf: str = "",
                  feld: str = "") -> None:
    quellen[_EINSPRITZUNG] = (
        "package de.freimarken.paper;\n\n" + kopf + "import de.freimarken.kern.*;\n\n"
        "final class Einspritzung {\n"
        "    private final Freistadtbuch buch = null;\n"
        "    private final Kasse kasse = null;\n" + feld
        + "    void tu(Parzelle stadt, java.util.UUID spieler) {\n"
        "        " + zeile + "\n    }\n}\n")


def _getter(quellen: dict[str, str]) -> None:
    _setze_dahinter(quellen, _FREISTADTBUCH, "    private final Stadtkasse stadtkasse;",
                    "\n    public Stadtkasse stadtkasse() { return stadtkasse; }")


def _getter_optional(quellen: dict[str, str]) -> None:
    _setze_dahinter(quellen, _FREISTADTBUCH, "    private final Stadtkasse stadtkasse;",
                    "\n    public java.util.Optional<Stadtkasse> stadtkasse() {"
                    " return java.util.Optional.ofNullable(stadtkasse); }")


def _neuer_grund(quellen: dict[str, str]) -> None:
    _setze_dahinter(quellen, _GRUENDE_DATEI,
                    '    LADEN_KAUTION_ZURUECK("laden_kaution_zurueck", Richtung.EINNAHME),',
                    '\n    STADTKASSE_NEU("stadtkasse_neu", Richtung.EINNAHME),')


def _record(quellen: dict[str, str]) -> None:
    quellen["paper/src/main/java/de/freimarken/paper/Paar.java"] = (
        "package de.freimarken.paper;\n\nimport de.freimarken.kern.Stadtkasse;\n\n"
        "record Paar(Stadtkasse kasse, long betrag) {\n}\n")


def _neue_kassenmethode(quellen: dict[str, str]) -> None:
    _setze_dahinter(quellen, _KASSE_DATEI,
                    "    void gutschreiben(UUID spieler, long betrag, Buchungsgrund grund);",
                    "\n    void ueberweisen(UUID von, UUID an, long betrag,"
                    " Buchungsgrund grund);")


def _grund_ausserhalb_der_parameter(quellen: dict[str, str]) -> None:
    _setze_dahinter(quellen, _KASSE_DATEI, "public interface Kasse {",
                    "\n    default Buchungsgrund standard() { return null; }")


def _kasse_ohne_buchungsgrund(quellen: dict[str, str]) -> None:
    quellen[_KASSE_DATEI] = (
        "package de.freimarken.kern;\n\nimport java.util.UUID;\n\n"
        "public interface Kasse {\n    long guthaben(UUID spieler);\n}\n")


_ZURUECK = "Methode, die eine Stadtkasse zurueckgibt"
_KONTO = "Stadtkasse.konto an einer Stadtkasse vorbei"
_PARZELLE = "kasse() einer Parzelle in einer Buchung der Kasse (gutschreiben)"
_OHNE_NAMEN = "neue Stadtkasse ohne deklarierten Namen"
_ANDERE = "Stadtkasse in einer Gestalt, die die Tafel der Stadtgruende nicht liest"
_LESER = "Die Probe liest die Buchungsmethoden der Kasse nicht ganz"


@pytest.mark.parametrize("zusaetze, zeile, kopf, feld, rot, meldung", [
    # Gestalten, die die Tafel der Stadtgruende liest: Die zweite Tafel schweigt dazu.
    pytest.param((), None, "", "", "", "", id="K_unveraendert"),
    pytest.param((), "Stadtkasse sk = new Stadtkasse(kasse); sk.einzahlen(stadt, 0L,"
                 " Buchungsgrund.STADTKASSE_GEBUEHR);", "", "", "", "",
                 id="K2_neue_stadtkasse_mit_namen"),
    pytest.param((), "// Stadtkasse.konto(stadt), kasse.gutschreiben(stadt.kasse(), 0L)\n"
                 '        String s = "Stadtkasse.konto(stadt)'
                 ' kasse.gutschreiben(stadt.kasse()";',
                 "", "", "", "", id="K3_nur_in_kommentar_und_text"),
    pytest.param((), "stadtkasse.einzahlen(stadt, 0L, " + _GETEILT + ");", "", _FELD,
                 "erste", "An der Stadtkasse UND anderswo", id="G1_geteilt_am_feld"),
    pytest.param((_neuer_grund,), "stadtkasse.einzahlen(stadt, 0L, " + _NEU + ");", "",
                 _FELD, "erste", "passen nicht zum Plugin", id="N1_neu_am_feld"),
    # Ein Komma hinter dem Namen, dem ein weiterer Parameter folgt, und ein Komma in
    # Klammern sind kein zweiter Name.
    pytest.param((), "", "", "    void m(Stadtkasse a, Stadtkasse b, Parzelle stadt) {"
                 " b.einzahlen(stadt, 0L, Buchungsgrund.STADTKASSE_GEBUEHR); }\n",
                 "", "", id="P1_zwei_getrennte_parameter"),
    pytest.param((), "", "", "    void m(Stadtkasse a, Kasse k) { }\n", "", "",
                 id="P2_parameter_dahinter"),
    pytest.param((), "", "", "    void m(Stadtkasse a, final Kasse k) { }\n", "", "",
                 id="P3_parameter_mit_final"),
    pytest.param((), "", "", "    void m(Stadtkasse a, @Nullable Kasse k) { }\n", "", "",
                 id="P4_parameter_mit_annotation"),
    pytest.param((), "", "", "    void m(Stadtkasse a,\n            @SuppressWarnings(\"x\")"
                 " final Kasse k) { }\n", "", "", id="P5_annotation_mit_wert_und_umbruch"),
    pytest.param((), "", "", "    void m(Stadtkasse a, java.util.Map<java.util.UUID, Long> m)"
                 " { }\n", "", "", id="P6_parameter_mit_typargumenten"),
    pytest.param((), "", "", "    void m(Stadtkasse a, java.util.Map<String, java.util.List<"
                 "Long>>[] m) { }\n", "", "", id="P7_verschachtelt_mit_feldklammern"),
    pytest.param((), "Stadtkasse sk = new Stadtkasse(kasse, null); sk.einzahlen(stadt, 0L,"
                 " Buchungsgrund.STADTKASSE_GEBUEHR);", "", "", "", "",
                 id="P8_komma_im_konstruktoraufruf"),
    pytest.param((), "stadtkasse = new Stadtkasse(kasse, null);", "",
                 "    private Stadtkasse stadtkasse;\n", "", "",
                 id="P9_zuweisung_mit_komma_im_aufruf"),
    pytest.param((), "Stadtkasse sk = new Stadtkasse(kasse) { int a, b; };", "", "", "", "",
                 id="P10_komma_in_geschweiften_klammern"),
    pytest.param((), "", "", "    void m(Stadtkasse a, Kasse... k) { }\n", "", "",
                 id="P11_rest_parameter"),
    pytest.param((), "", "", "    void m(Stadtkasse a, java.util.List<String>... k) { }\n",
                 "", "", id="P12_rest_parameter_mit_typargumenten"),
    pytest.param((), "", "", "    void m(Stadtkasse a, int[]... k) { }\n", "", "",
                 id="P13_rest_parameter_mit_feldklammern"),
    pytest.param((), "", "", "    void m(Stadtkasse a, final java.util.Set<java.util.UUID>..."
                 " s) { }\n", "", "", id="P14_rest_parameter_final_mit_paketnamen"),
    pytest.param((), "", "", "    void m(Stadtkasse a, Kasse k[]) { }\n", "", "",
                 id="P15_feldklammern_hinter_dem_namen"),
    pytest.param((), "", "", "    void m(Stadtkasse a, @A(b = @B(1)) Kasse k) { }\n", "", "",
                 id="P16_annotation_mit_klammern_im_wert"),
    pytest.param((), "", "", "    void m(Stadtkasse a, java.util.@Deprecated List<String> k)"
                 " { }\n", "", "", id="P17_typannotation_hinter_dem_paketnamen"),
    # Ein Textblock wird als Ganzes gelesen, auch mit einem einzelnen Anfuehrungszeichen.
    pytest.param((), 'String s = """\n            Ein "Zitat Stadtkasse.konto(stadt)\n'
                 '            """;', "", "", "", "", id="T1_textblock_mit_einem_zeichen"),
    # Wege, die die Tafel der Stadtgruende nicht sieht: Die zweite Tafel meldet sie.
    pytest.param((_getter,), "buch.stadtkasse().einzahlen(stadt, 0L, " + _GETEILT + ");",
                 "", "", "zweite", _ZURUECK, id="G3_getter"),
    pytest.param((), "kasse.gutschreiben(Stadtkasse.konto(stadt), 0L, " + _GETEILT + ");",
                 "", "", "zweite", _KONTO, id="G4_konto_an_kasse"),
    pytest.param((), "kasse.gutschreiben(stadt.kasse(), 0L, " + _GETEILT + ");", "", "",
                 "zweite", _PARZELLE, id="G5_parzelle_kasse_an_kasse"),
    pytest.param((_neuer_grund, _getter), "buch.stadtkasse().einzahlen(stadt, 0L, " + _NEU
                 + ");", "", "", "zweite", _ZURUECK, id="N2_neu_ueber_getter"),
    pytest.param((_neuer_grund,), "kasse.gutschreiben(Stadtkasse.konto(stadt), 0L, " + _NEU
                 + ");", "", "", "zweite", _KONTO, id="N3_neu_ueber_konto"),
    pytest.param((_getter_optional,), "buch.stadtkasse().get().einzahlen(stadt, 0L, "
                 + _GETEILT + ");", "", "", "zweite", _ZURUECK, id="W1_getter_optional"),
    pytest.param((), "kasse.gutschreiben(konto(stadt), 0L, " + _GETEILT + ");",
                 "import static de.freimarken.kern.Stadtkasse.konto;\n", "", "zweite", _KONTO,
                 id="W2_konto_statisch_importiert"),
    pytest.param((), "java.util.function.Function<Parzelle, java.util.UUID> f ="
                 " Stadtkasse::konto;", "", "", "zweite", _KONTO,
                 id="W3_konto_als_methodenreferenz"),
    pytest.param((), "var sk = new Stadtkasse(kasse); sk.einzahlen(stadt, 0L, " + _GETEILT
                 + ");", "", "", "zweite", _OHNE_NAMEN, id="W4_var_mit_neuer_stadtkasse"),
    pytest.param((), "new Stadtkasse(kasse).einzahlen(stadt, 0L, " + _GETEILT + ");", "", "",
                 "zweite", _OHNE_NAMEN, id="W5_neue_stadtkasse_als_empfaenger"),
    pytest.param((), "kassen.get(0).einzahlen(stadt, 0L, " + _GETEILT + ");", "",
                 "    private final java.util.List<Stadtkasse> kassen = null;\n", "zweite",
                 _ANDERE, id="W6_liste_von_stadtkassen"),
    pytest.param((), "for (Stadtkasse sk : buch.alle()) { sk.einzahlen(stadt, 0L, "
                 + _GETEILT + "); }", "", "", "zweite", _ANDERE, id="W7_schleife"),
    pytest.param((_record,), "new Paar(null, 0L).kasse().einzahlen(stadt, 0L, " + _GETEILT
                 + ");", "", "", "zweite", "Feld eines record", id="W8_record"),
    pytest.param((), "((Stadtkasse) (Object) buch).einzahlen(stadt, 0L, " + _GETEILT + ");",
                 "", "", "zweite", _ANDERE, id="W9_umwandlung"),
    pytest.param((), "kasse.gutschreiben(java.util.Objects.requireNonNull(stadt.kasse()),"
                 " 0L, " + _GETEILT + ");", "", "", "zweite", _PARZELLE,
                 id="C2_verschachtelt"),
    pytest.param((), "kasse.gutschreiben(java.util.Optional.of(stadt).map(Parzelle::kasse)"
                 ".orElseThrow(), 0L, " + _GETEILT + ");", "", "", "zweite", _PARZELLE,
                 id="C3_methodenreferenz"),
    pytest.param((_neue_kassenmethode,), "kasse.ueberweisen(spieler, stadt.kasse(), 0L, "
                 + _GETEILT + ");", "", "", "zweite",
                 "kasse() einer Parzelle in einer Buchung der Kasse (ueberweisen)",
                 id="C4_neue_buchungsmethode_der_kasse"),
    # Ein zweiter Name hinter dem Typnamen: Die Tafel der Stadtgruende liest nur den ersten.
    pytest.param((_neuer_grund,), "b.einzahlen(stadt, 0L, " + _NEU + ");", "",
                 "    private Stadtkasse a, b;\n", "zweite", _ZWEITER_NAME,
                 id="D1_feld_mit_zwei_namen"),
    pytest.param((_neuer_grund,), "b.einzahlen(stadt, 0L, " + _NEU + ");", "",
                 "    private final Stadtkasse a = null, b = null;\n", "zweite",
                 _ZWEITER_NAME, id="D2_feld_mit_zwei_werten"),
    pytest.param((), "Stadtkasse a = null, b = null; b.einzahlen(stadt, 0L, " + _GETEILT
                 + ");", "", "", "zweite", _ZWEITER_NAME, id="D3_variable_mit_zwei_namen"),
    pytest.param((), "java.util.List.of(1).forEach(x -> { Stadtkasse a, b; b = null;"
                 " b.einzahlen(stadt, 0L, " + _GETEILT + "); });", "", "", "zweite",
                 _ZWEITER_NAME, id="D4_im_lambda_block_eines_aufrufs"),
    pytest.param((), "for (Stadtkasse a = null, b = null; a == null; ) { b.einzahlen(stadt,"
                 " 0L, " + _GETEILT + "); }", "", "", "zweite", _ZWEITER_NAME,
                 id="D5_im_kopf_einer_for_schleife"),
    # Haelt, dass spitze Klammern nicht als Klammern zaehlen (``_nur_ein_name``).
    pytest.param((), "long i = 0L, j = 1L; Stadtkasse a = i < j ? null : null, b = i > j"
                 " ? null : null; b.einzahlen(stadt, 0L, " + _GETEILT + ");", "", "",
                 "zweite", _ZWEITER_NAME, id="D6_zweiter_name_zwischen_vergleichszeichen"),
    # Ein Textblock mit einem einzelnen Anfuehrungszeichen davor verdeckt nichts.
    pytest.param((), 'String s = """\n            x"\n            """; Stadtkasse a, b;'
                 ' b = null; String u = "y"; b.einzahlen(stadt, 0L, ' + _GETEILT + ");", "",
                 "", "zweite", _ZWEITER_NAME, id="D7_zwei_namen_hinter_einem_textblock"),
    # Der Leser von Kasse.java: lieber rot als blind.
    pytest.param((_grund_ausserhalb_der_parameter,), None, "", "", "zweite", _LESER,
                 id="L1_buchungsgrund_ausserhalb_der_parameter"),
    pytest.param((_kasse_ohne_buchungsgrund,), None, "", "", "zweite", _LESER,
                 id="L2_kasse_ohne_buchungsgrund"),
])
def test_selbstprobe_der_beiden_stadtkassentafeln(zusaetze, zeile, kopf, feld, rot, meldung):
    """Beide Tafeln an einer Kopie des Quelltexts, je Fall eine Einspritzung.

    ``rot`` sagt, welche Tafel den Fall halten muss. Bei einem Fall der zweiten Tafel
    fragt die Probe nicht, was die erste tut - dass sie ihn nicht sieht, ist der Grund
    fuer die zweite, aber keine Zusage. Wo die erste haelt, darf die zweite NICHT
    anschlagen: Eine deklarierte Stadtkasse ist kein Weg am Stadtkonto vorbei.
    """
    quellen = _java_quellen()
    for zusatz in zusaetze:
        zusatz(quellen)
    if zeile is not None:
        _einspritzung(quellen, zeile, kopf=kopf, feld=feld)
    try:
        _pruefe_stadtgruende(quellen)
        erste = ""
    except AssertionError as fehler:
        erste = str(fehler)
    try:
        zweite = "\n".join(_wege_am_stadtkonto_vorbei(quellen))
    except AssertionError as fehler:
        zweite = str(fehler)

    if rot == "erste":
        assert meldung in erste, "Die Tafel der Stadtgruende bleibt gruen: " + erste
        assert not zweite, ("Die zweite Tafel meldet eine Gestalt, die die erste liest:\n"
                            + zweite)
    elif rot == "zweite":
        assert meldung in zweite, "Die zweite Tafel meldet den Fall nicht:\n" + zweite
    else:
        assert not erste and not zweite, "Rot ohne Einspritzung:\n" + erste + "\n" + zweite


def test_selbstprobe_jede_buchungsmethode_der_kasse():
    """``kasse()`` einer Parzelle meldet die zweite Tafel in JEDER Buchungsmethode.

    Die Methoden kommen aus Kasse.java; dass der Leser dort keine uebersieht, haelt er
    selbst (Fall L1 oben).
    """
    methoden = sorted(_buchungsmethoden_der_kasse(_java_quellen()))
    gemeldet = []
    for methode in methoden:
        quellen = _java_quellen()
        _einspritzung(quellen, "kasse." + methode + "(stadt.kasse(), 0L, " + _GETEILT + ");")
        erwartet = "in einer Buchung der Kasse (" + methode + ")"
        if any(erwartet in befund for befund in _wege_am_stadtkonto_vorbei(quellen)):
            gemeldet.append(methode)
    assert methoden, "Kasse.java hat keine Buchungsmethode - der Leser ist blind"
    assert gemeldet == methoden, (
        "Nicht gemeldet: " + str(sorted(set(methoden) - set(gemeldet))))


@pytest.mark.parametrize("glieder, rolle, erwartet, anzahl", [
    # Erlaubt: ``rolle`` ist die Rolle, unter der die neue Nennung zaehlt.
    pytest.param("", None, "", 0, id="SK_K_unveraendert"),
    pytest.param("    private Stadtkasse(Kasse kasse, boolean geprueft) {\n"
                 "        this(kasse);\n    }\n", "Konstruktor", "", 0,
                 id="SK_G1_zweiter_konstruktor"),
    pytest.param("    @Deprecated\n    Stadtkasse(Kasse kasse, int probe) {\n"
                 "        this(kasse);\n    }\n", "Konstruktor", "", 0,
                 id="SK_G2_annotation_vor_dem_konstruktor"),
    pytest.param("    @SuppressWarnings(\"unused\")\n    protected Stadtkasse(Kasse kasse,"
                 " long probe) throws IllegalStateException {\n        this(kasse);\n    }\n",
                 "Konstruktor", "", 0, id="SK_G3_annotation_mit_wert_und_throws"),
    pytest.param("    // Stadtkasse.konto(stadt), new Stadtkasse(kasse)\n    private static"
                 " final String S = \"public Stadtkasse selbst()\";\n", None, "", 0,
                 id="SK_G4_nur_in_kommentar_und_text"),
    pytest.param('    private static final String S = """\n            Ein "Zitat: public'
                 ' Stadtkasse selbst()\n            """;\n', None, "", 0,
                 id="SK_G5_nur_in_einem_textblock"),
    # Befunde: ``erwartet`` ist die Quelltextzeile, ``anzahl`` die Zahl aller Befunde.
    pytest.param("    public Stadtkasse selbst() { return this; }\n", None,
                 "public Stadtkasse selbst() { return this; }", 1, id="SK_R1_getter"),
    pytest.param("    public Stadtkasse fuer(Parzelle stadt) { return this; }\n", None,
                 "public Stadtkasse fuer(Parzelle stadt) { return this; }", 1,
                 id="SK_R2_fluent"),
    pytest.param("    private Stadtkasse naechste;\n", None, "private Stadtkasse naechste;",
                 1, id="SK_R3_feld"),
    pytest.param("    private Object kopie() { return new Stadtkasse(kasse); }\n", None,
                 "private Object kopie() { return new Stadtkasse(kasse); }", 1,
                 id="SK_R4_neue_stadtkasse"),
    pytest.param("    public long kurz(Parzelle stadt) { return kasse.guthaben("
                 "Stadtkasse.konto(stadt)); }\n", None, "public long kurz(Parzelle stadt)"
                 " { return kasse.guthaben(Stadtkasse.konto(stadt)); }", 1,
                 id="SK_R5_konto_mit_dem_klassennamen"),
    pytest.param("    private final List<Stadtkasse> alle = List.of();\n", None,
                 "private final List<Stadtkasse> alle = List.of();", 1,
                 id="SK_R6_typargument"),
    pytest.param("    public static Stadtkasse von(Kasse kasse) { return null; }\n", None,
                 "public static Stadtkasse von(Kasse kasse) { return null; }", 1,
                 id="SK_R7_rueckgabetyp_einer_statischen_fabrik"),
    pytest.param("    public void Stadtkasse(Kasse kasse) { }\n", None,
                 "public void Stadtkasse(Kasse kasse) { }", 1,
                 id="SK_R8_methode_mit_dem_klassennamen"),
    pytest.param("    public void Stadtkasse(Kasse kasse) { }\n\n    void ruf() {\n"
                 "        Stadtkasse(kasse);\n    }\n", None, "Stadtkasse(kasse);", 2,
                 id="SK_R9_aufruf_ohne_rumpf"),
    pytest.param("    static class Unter extends Stadtkasse {\n        Unter() {\n"
                 "            super(null);\n        }\n    }\n", None,
                 "static class Unter extends Stadtkasse {", 1, id="SK_R10_unterklasse"),
])
def test_selbstprobe_der_typsuche_in_der_stadtkasse(glieder, rolle, erwartet, anzahl):
    """Die zweite Tafel an einer Kopie von Stadtkasse.java, je Fall eine Einspritzung.

    Ein erlaubter Fall bleibt ohne Befund, und seine Nennung zaehlt unter ihrer Rolle;
    ein verbotener meldet genau seine Zeile, und nur so viele Befunde, wie er Nennungen
    hineinbringt. Gezaehlt wird an ``_wege_am_stadtkonto_vorbei`` selbst - so haelt die
    Probe auch, dass die Tafel die Regel aufruft.
    """
    quellen = _java_quellen()
    vorher = _stadtkasse_in_der_stadtkasse(_nur_code(quellen[_STADTKASSE_DATEI]))[1]
    if glieder:
        _setze_dahinter(quellen, _STADTKASSE_DATEI, "    private final Kasse kasse;\n",
                        "\n" + glieder)
    rollen = _stadtkasse_in_der_stadtkasse(_nur_code(quellen[_STADTKASSE_DATEI]))[1]
    befunde = _wege_am_stadtkonto_vorbei(quellen)
    assert "Klassenkopf" in vorher, "Der Klassenkopf von Stadtkasse.java zaehlt nicht"
    if anzahl == 0:
        assert not befunde, "Ein erlaubter Fall wird gemeldet:\n" + "\n".join(befunde)
        assert sorted(rollen) == sorted(vorher + ([rolle] if rolle else [])), (
            "Die Rollen zaehlen anders: vorher " + str(vorher) + ", jetzt " + str(rollen))
    else:
        assert len(befunde) == anzahl and all(
            _IN_DER_STADTKASSE in befund for befund in befunde) and any(
            befund.endswith(": " + _IN_DER_STADTKASSE + " | " + erwartet)
            for befund in befunde), (
            "Erwartet " + str(anzahl) + " Befund(e) mit der Zeile " + erwartet + ":\n"
            + "\n".join(befunde))


@pytest.mark.parametrize("kopf", [
    pytest.param("public final class Stadtkasse implements Buchend {",
                 id="SK_R11_klassenkopf_mit_oberinterface"),
    pytest.param("public class Stadtkasse extends Grundkasse {",
                 id="SK_R12_klassenkopf_mit_oberklasse"),
])
def test_selbstprobe_klassenkopf_der_stadtkasse(kopf):
    """Ein Klassenkopf mit Obertyp ist ein Befund der zweiten Tafel.

    Ueber den Obertyp erreichte eine andere Datei eine Stadtkasse, ohne den Typ zu nennen.
    """
    quellen = _java_quellen()
    heute = "public final class Stadtkasse {"
    assert quellen[_STADTKASSE_DATEI].count(heute) == 1, "Der Klassenkopf heisst anders"
    quellen[_STADTKASSE_DATEI] = quellen[_STADTKASSE_DATEI].replace(heute, kopf)
    befunde = _wege_am_stadtkonto_vorbei(quellen)
    assert len(befunde) == 1 and befunde[0].endswith(
        ": " + _IN_DER_STADTKASSE + " | " + kopf), (
        "Erwartet 1 Befund mit der Zeile " + kopf + ":\n" + "\n".join(befunde))


# ------------------------------------------- Selbstprobe des Riegels der Stadtkasse

_STATISCH = ("    void erstatte(Parzelle stadt) {\n"
             "        einzahlen(stadt, 0L, LADEN_KAUTION_ZURUECK);\n    }\n")


@pytest.mark.parametrize("neu, importzeile, glieder, erwartet, anzahl", [
    # Erlaubt: ``erwartet`` ist der Name, unter dem die Nennung als Parameter zaehlt.
    pytest.param(False, "", "", "summeSeit", 0, id="S_K_unveraendert_mit_umbruch"),
    pytest.param(False, "", "    void erstatte(Parzelle stadt, final Buchungsgrund grund) {\n"
                 "        einzahlen(stadt, 0L, grund);\n    }\n", "erstatte", 0,
                 id="S_G1_parameter_mit_final"),
    pytest.param(False, "", "    void erstatte(@Deprecated Buchungsgrund grund) {\n    }\n",
                 "erstatte", 0, id="S_G2_parameter_mit_annotation"),
    pytest.param(False, "", "    void erstatte(Parzelle stadt,\n            @SuppressWarnings("
                 "\"x\") final Buchungsgrund grund) {\n    }\n", "erstatte", 0,
                 id="S_G3_annotation_mit_wert_und_final"),
    pytest.param(False, "", "    void erstatte(Parzelle stadt,\n            Buchungsgrund\n"
                 "            grund, long betrag) {\n    }\n", "erstatte", 0,
                 id="S_G4_parameter_ueber_zeilenumbrueche"),
    pytest.param(False, "", "    Stadtkasse(Kasse kasse, Buchungsgrund grund) {\n"
                 "        this(kasse);\n    }\n", "Stadtkasse", 0, id="S_G5_konstruktor"),
    pytest.param(False, "", "    void erstatte(Buchungsgrund grund) throws"
                 " IllegalStateException {\n    }\n", "erstatte", 0, id="S_G6_mit_throws"),
    pytest.param(False, "import de.freimarken.kern.Buchungsgrund;\n", "", "import", 0,
                 id="S_G7_import"),
    pytest.param(False, "", "    // Buchungsgrund.LADEN_KAUTION_ZURUECK\n    private final String s ="
                 " \"Buchungsgrund.LADEN_KAUTION_ZURUECK\";\n", "summeSeit", 0,
                 id="S_G8_nur_in_kommentar_und_text"),
    # Befunde: ``erwartet`` ist die Quelltextzeile, ``anzahl`` die Zahl aller Befunde.
    pytest.param(False, "", "    public void erstatte(Parzelle stadt, long betrag) {\n"
                 "        kasse.gutschreiben(konto(stadt), betrag,"
                 " Buchungsgrund.LADEN_KAUTION_ZURUECK);\n    }\n",
                 "kasse.gutschreiben(konto(stadt), betrag, Buchungsgrund.LADEN_KAUTION_ZURUECK);",
                 1, id="X3_fester_grund_ueber_konto"),
    pytest.param(True, "", "    public void erstatte(Parzelle stadt, long betrag) {\n"
                 "        einzahlen(stadt, betrag, Buchungsgrund.STADTKASSE_NEU);\n    }\n",
                 "einzahlen(stadt, betrag, Buchungsgrund.STADTKASSE_NEU);", 1,
                 id="X3n_neuer_grund_ueber_einzahlen"),
    pytest.param(True, "", "    public void erstatte(Parzelle stadt, long betrag) {\n"
                 "        kasse.gutschreiben(Stadtkasse.konto(stadt), betrag,"
                 " Buchungsgrund.STADTKASSE_NEU);\n    }\n",
                 "kasse.gutschreiben(Stadtkasse.konto(stadt), betrag,"
                 " Buchungsgrund.STADTKASSE_NEU);", 1, id="X3q_neuer_grund_ueber_die_klasse"),
    pytest.param(False, "import static de.freimarken.kern.Buchungsgrund.*;\n", _STATISCH,
                 "import static de.freimarken.kern.Buchungsgrund.*;", 1,
                 id="S_R1_statischer_import_mit_stern"),
    pytest.param(False, "import static de.freimarken.kern.Buchungsgrund.LADEN_KAUTION_ZURUECK;\n",
                 _STATISCH, "import static de.freimarken.kern.Buchungsgrund.LADEN_KAUTION_ZURUECK;",
                 1, id="S_R2_statischer_import_einer_konstante"),
    # Nicht uebersetzbar - halten aber die Bedingung "ohne static": Ohne sie werden nur
    # diese drei gruen. Die beiden mit mehr Leerraum halten dazu, dass der Leerraum
    # hinter import ganz genommen wird.
    pytest.param(False, "import static de.freimarken.kern.Buchungsgrund;\n", "",
                 "import static de.freimarken.kern.Buchungsgrund;", 1,
                 id="S_R3_statischer_import_des_typs"),
    pytest.param(False, "import  static de.freimarken.kern.Buchungsgrund;\n", "",
                 "import  static de.freimarken.kern.Buchungsgrund;", 1,
                 id="S_R3b_statischer_import_mit_zwei_leerzeichen"),
    pytest.param(False, "import /* x */ static de.freimarken.kern.Buchungsgrund;\n", "",
                 "import /* x */ static de.freimarken.kern.Buchungsgrund;", 1,
                 id="S_R3c_statischer_import_mit_kommentar"),
    pytest.param(False, "import de.freimarken.kern.Buchungsgrund.Richtung;\n", "",
                 "import de.freimarken.kern.Buchungsgrund.Richtung;", 1,
                 id="S_R19_import_aus_dem_typ_heraus"),
    pytest.param(False, "", "    private static final Buchungsgrund STANDARD ="
                 " Buchungsgrund.LADEN_KAUTION_ZURUECK;\n", "private static final Buchungsgrund"
                 " STANDARD = Buchungsgrund.LADEN_KAUTION_ZURUECK;", 2, id="S_R4_konstantenfeld"),
    pytest.param(False, "", "    private Buchungsgrund letzter;\n",
                 "private Buchungsgrund letzter;", 1, id="S_R5_feld"),
    pytest.param(False, "", "    void erstatte(Parzelle stadt, Buchungsgrund grund) {\n"
                 "        Buchungsgrund g = grund;\n        einzahlen(stadt, 0L, g);\n    }\n",
                 "Buchungsgrund g = grund;", 1, id="S_R6_lokale_variable"),
    pytest.param(False, "", "    private final java.util.function.Function<String, Object> f ="
                 " Buchungsgrund::valueOf;\n", "private final java.util.function.Function"
                 "<String, Object> f = Buchungsgrund::valueOf;", 1,
                 id="S_R7_methodenreferenz"),
    pytest.param(False, "", "    void erstatte(Parzelle stadt) {\n        einzahlen(stadt, 0L,"
                 " Buchungsgrund.valueOf(\"LADEN_KAUTION_ZURUECK\"));\n    }\n",
                 "einzahlen(stadt, 0L, Buchungsgrund.valueOf(\"LADEN_KAUTION_ZURUECK\"));", 1,
                 id="S_R8_valueof"),
    pytest.param(False, "", "    public Buchungsgrund standard() {\n        return null;\n"
                 "    }\n", "public Buchungsgrund standard() {", 1, id="S_R9_rueckgabetyp"),
    pytest.param(False, "", "    void erstatte(Parzelle stadt, Buchungsgrund[] gruende) {\n"
                 "    }\n", "void erstatte(Parzelle stadt, Buchungsgrund[] gruende) {", 1,
                 id="S_R10_feld_von_gruenden"),
    pytest.param(False, "", "    void erstatte(Parzelle stadt, Buchungsgrund... gruende) {\n"
                 "    }\n", "void erstatte(Parzelle stadt, Buchungsgrund... gruende) {", 1,
                 id="S_R11_rest_parameter"),
    pytest.param(False, "", "    void erstatte(Parzelle stadt, de.freimarken.kern.Buchungsgrund"
                 " grund) {\n    }\n", "void erstatte(Parzelle stadt,"
                 " de.freimarken.kern.Buchungsgrund grund) {", 1,
                 id="S_R12_typ_mit_paketnamen"),
    pytest.param(False, "", "    void erstatte(Object o) {\n        if (o instanceof"
                 " Buchungsgrund g) {\n        }\n    }\n",
                 "if (o instanceof Buchungsgrund g) {", 1, id="S_R13_instanceof_muster"),
    pytest.param(False, "", "    <T> void nimm(java.util.function.Consumer<T> c) {\n    }\n\n"
                 "    void erstatte() {\n        nimm((Buchungsgrund g) -> { });\n    }\n",
                 "nimm((Buchungsgrund g) -> { });", 1, id="S_R14_lambda_parameter"),
    pytest.param(False, "", "    boolean ist(Object o) {\n        return o instanceof"
                 " Paar(Buchungsgrund g);\n    }\n", "return o instanceof Paar(Buchungsgrund g);",
                 1, id="S_R15_record_muster"),
    pytest.param(False, "", "    record Paar(Buchungsgrund grund) {\n    }\n",
                 "record Paar(Buchungsgrund grund) {", 1, id="S_R16_record_kopf"),
    pytest.param(False, "", "    record Paar<T>(Buchungsgrund grund, T wert) {\n    }\n",
                 "record Paar<T>(Buchungsgrund grund, T wert) {", 1,
                 id="S_R17_record_kopf_mit_typparameter"),
    pytest.param(False, "", "    interface Nimmt {\n        void nimm(Buchungsgrund grund);\n"
                 "    }\n", "void nimm(Buchungsgrund grund);", 1, id="S_R18_methode_ohne_rumpf"),
])
def test_selbstprobe_des_riegels_der_stadtkasse(neu, importzeile, glieder, erwartet, anzahl):
    """Der Riegel an einer Kopie von Stadtkasse.java, je Fall eine Einspritzung.

    Ein erlaubter Fall muss ohne Befund bleiben UND seine Nennung unter dem erwarteten
    Namen zaehlen; ein verbotener muss genau seine Zeile melden, und nur so viele
    Befunde, wie er Nennungen hineinbringt.
    """
    quellen = _java_quellen()
    if neu:
        _neuer_grund(quellen)
    if importzeile:
        _setze_dahinter(quellen, _STADTKASSE_DATEI, "import java.util.UUID;\n", importzeile)
    if glieder:
        _setze_dahinter(quellen, _STADTKASSE_DATEI, "    private final Kasse kasse;\n",
                        "\n" + glieder)
    befunde, erlaubt = _buchungsgrund_in_der_stadtkasse(quellen)
    if anzahl == 0:
        assert not befunde, "Ein erlaubter Fall wird gemeldet:\n" + "\n".join(befunde)
        assert erwartet in erlaubt, (
            erwartet + " zaehlt nicht als Parameter, sondern: " + str(erlaubt))
    else:
        assert len(befunde) == anzahl and any(
            befund.endswith(": " + _GRUND_IN_DER_STADTKASSE + " | " + erwartet)
            for befund in befunde), (
            "Erwartet " + str(anzahl) + " Befund(e) mit der Zeile " + erwartet + ":\n"
            + "\n".join(befunde))


def _setze_ans_klassenende(quellen: dict[str, str], pfad: str, neu: str) -> None:
    """``neu`` vor die letzte schliessende Klammer der Datei, also hinter jedes Glied."""
    text = quellen[pfad]
    ende = text.rstrip().rfind("}")
    assert ende > 0, pfad + ": keine schliessende Klammer"
    quellen[pfad] = text[:ende] + neu + text[ende:]


_BUCHUNG_DAHINTER = ("    public void erstatte(Parzelle stadt, long betrag) {\n"
                     "        einzahlen(stadt, betrag, Buchungsgrund.LADEN_KAUTION_ZURUECK);\n"
                     "    }\n\n    private static final String ENDE = \"x\";\n")


@pytest.mark.parametrize("inhalt, buchung, anzahl", [
    pytest.param('Ein "Zitat', True, 1, id="TB1_ein_zeichen"),
    pytest.param('Ein "Zitat"', True, 1, id="TB2_zwei_zeichen"),
    pytest.param('Ein "a" und "b', True, 1, id="TB3_drei_zeichen"),
    pytest.param('Ein \\"""', True, 1, id="TB4_escape_vor_zwei_zeichen"),
    pytest.param('Ein "Zitat"', False, 0, id="TB5_gepaart_ohne_buchung"),
    pytest.param('Ein "Zitat Buchungsgrund.LADEN_KAUTION_ZURUECK', False, 0,
                 id="TB6_name_nur_im_textblock"),
])
def test_selbstprobe_textblock_vor_dem_riegel_der_stadtkasse(inhalt, buchung, anzahl):
    """Ein Textblock am Ende von Stadtkasse.java, dahinter eine Buchung mit festem Grund
    und eine Zeichenkette.

    Der Riegel liest den Block als Ganzes: Die Buchung dahinter wird gemeldet, ob der
    Block ein, zwei oder drei Anfuehrungszeichen traegt oder ein Escape vor zweien, und
    ein Name im Block selbst nicht. Die Parameter weiter oben zaehlen wie ohne den Block.
    """
    quellen = _java_quellen()
    vorher = _buchungsgrund_in_der_stadtkasse(quellen)[1]
    _setze_ans_klassenende(quellen, _STADTKASSE_DATEI,
                           '\n    private static final String HINWEIS = """\n            '
                           + inhalt + '\n            """;\n'
                           + ("\n" + _BUCHUNG_DAHINTER if buchung else ""))
    befunde, erlaubt = _buchungsgrund_in_der_stadtkasse(quellen)
    assert erlaubt == vorher, "Die Parameter zaehlen anders: " + str(erlaubt)
    zeile = "einzahlen(stadt, betrag, Buchungsgrund.LADEN_KAUTION_ZURUECK);"
    assert len(befunde) == anzahl and all(befund.endswith(
        ": " + _GRUND_IN_DER_STADTKASSE + " | " + zeile) for befund in befunde), (
        "Erwartet " + str(anzahl) + " Befund(e) mit der Zeile " + zeile + ":\n"
        + "\n".join(befunde))


# ------------------------------------------------------------ Das Kennwort bleibt

def test_der_zugang_nennt_sein_kennwort_nie():
    """Ein dataclass-repr nennt jedes Feld - und landet dann in jeder Ausnahme."""
    from app.services.freimarken_db_service import Zugang

    zugang = Zugang(host="h", port=3306, schema="s", benutzer="u", passwort="geheim123")

    assert "geheim123" not in repr(zugang)
    assert "geheim123" not in str(zugang)
    assert "geheim123" not in str(zugang.schluessel), \
        "das Kennwort darf nicht Teil des Engine-Schluessels sein"
    assert "u" in repr(zugang) and "h" in repr(zugang), \
        "ohne Benutzer und Rechner ist die Darstellung nutzlos"


@pytest.mark.parametrize("adresse,erwartet", [
    ("jdbc:mariadb://h:3306/s?user=u&password=geheim", "jdbc:mariadb://h:3306/s"),
    ("jdbc:mariadb://h:3306/s", "jdbc:mariadb://h:3306/s"),
    ("", ""),
])
def test_ohne_geheimnis_schneidet_hinter_dem_fragezeichen(adresse, erwartet):
    """Dasselbe Verfahren wie ``FreimarkenPlugin.ohneGeheimnis``."""
    from app.services.freimarken_db_service import ohne_geheimnis

    assert ohne_geheimnis(adresse) == erwartet


# ----------------------------------------------------------- Nur lesen, nie schreiben

@pytest.mark.parametrize("sql", [
    "UPDATE kassen SET mark = 0",
    "DELETE FROM parzellen",
    "INSERT INTO kassen (spieler, mark) VALUES ('x', 1)",
    "DROP TABLE parzellen",
    "  update kassen set mark = 0",
    "TRUNCATE kassen",
])
def test_nur_select_kommt_durch(sql, tmp_path):
    """Eine Aenderung an den Spieldaten laeuft ueber das Plugin, nicht ueber die DB.

    Die Probe braucht KEINE Datenbank: Der Riegel greift, bevor die Verbindung gebaut
    wird. Genau das ist die Zusage - sonst stuende er hinter dem Verbindungsaufbau und
    waere auf einem Rechner ohne MariaDB nie geprueft.
    """
    from app.models.server import Server
    from app.services.freimarken_db_service import FreimarkenDbFehler, frage

    server = Server(name="x", slug="x", server_type="paper", mc_version="26.3",
                    base_path=str(tmp_path), port=25600, status="stopped",
                    start_mode="command", start_command="java -jar server.jar",
                  freimarken_enabled=True)

    with pytest.raises(FreimarkenDbFehler) as fehler:
        frage(server, sql)
    assert "liest nur" in str(fehler.value)


def test_select_erreicht_den_zugang(tmp_path):
    """Die Gegenrichtung: Ein SELECT laeuft weiter und scheitert erst an den Zugangsdaten.

    Ohne diesen Satz waere ein "immer verweigern" gruen - und dann koennte die Seite
    nichts lesen, obwohl sie darf.
    """
    from app.models.server import Server
    from app.services.freimarken_db_service import FreimarkenDbFehler, frage

    server = Server(name="x", slug="x2", server_type="paper", mc_version="26.3",
                    base_path=str(tmp_path), port=25601, status="stopped",
                    start_mode="command", start_command="java -jar server.jar",
                  freimarken_enabled=True)

    with pytest.raises(FreimarkenDbFehler) as fehler:
        frage(server, "SELECT 1")
    # Es gibt keine config.yml - also kommt die Meldung ueber die Datei und NICHT die
    # ueber den Lesezugang.
    assert "liest nur" not in str(fehler.value)
    assert "config.yml" in str(fehler.value)


# ------------------------------------------------------------ Die Zugangsdaten lesen

def _server_mit_config(tmp_path, inhalt, *, slug="zugang", port=25610):
    from app.models.server import Server

    basis = tmp_path / slug
    (basis / "plugins" / "Freimarken").mkdir(parents=True, exist_ok=True)
    (basis / "plugins" / "Freimarken" / "config.yml").write_text(
        inhalt, encoding="utf-8", newline="")
    return Server(name=slug, slug=slug, server_type="paper", mc_version="26.3",
                  base_path=str(basis), port=port, status="stopped",
                  start_mode="command", start_command="java -jar server.jar",
                  freimarken_enabled=True)


def test_zugang_kommt_aus_der_config(tmp_path):
    from app.services.freimarken_db_service import lies_zugang

    server = _server_mit_config(tmp_path, """datenbank:
  url: "jdbc:mariadb://FRIEDRICHS-SERV:3306/freimarken"
  benutzer: freimarken
  passwort: geheim123
""")
    zugang = lies_zugang(server)

    assert zugang.host == "FRIEDRICHS-SERV"
    assert zugang.port == 3306
    assert zugang.schema == "freimarken"
    assert zugang.benutzer == "freimarken"
    assert zugang.passwort == "geheim123"


def test_ohne_port_gilt_3306(tmp_path):
    from app.services.freimarken_db_service import lies_zugang

    server = _server_mit_config(tmp_path, """datenbank:
  url: "jdbc:mariadb://127.0.0.1/freimarken"
  benutzer: fm
  passwort: x
""", slug="ohneport", port=25611)
    assert lies_zugang(server).port == 3306


def test_leere_url_heisst_dieser_server_speichert_nichts(tmp_path):
    """Leer ist ein gueltiger Zustand im Plugin, kein Fehler - die Meldung sagt das.

    Die config.yml sagt es selbst: "Leer heisst: Es wird nichts gespeichert. Parzellen
    und Guthaben gelten dann nur bis zum naechsten Neustart."
    """
    from app.services.freimarken_db_service import FreimarkenDbFehler, lies_zugang

    server = _server_mit_config(tmp_path, """datenbank:
  url: ""
  benutzer: ""
  passwort: ""
""", slug="leer", port=25612)

    with pytest.raises(FreimarkenDbFehler) as fehler:
        lies_zugang(server)
    assert "speichert nichts" in str(fehler.value)


def test_kaputte_adresse_wird_benannt_und_nicht_geraten(tmp_path):
    from app.services.freimarken_db_service import FreimarkenDbFehler, lies_zugang

    server = _server_mit_config(tmp_path, """datenbank:
  url: "FRIEDRICHS-SERV:3306"
  benutzer: fm
  passwort: geheim123
""", slug="kaputt", port=25613)

    with pytest.raises(FreimarkenDbFehler) as fehler:
        lies_zugang(server)
    assert "jdbc:mariadb://" in str(fehler.value)
    assert "geheim123" not in str(fehler.value), \
        "die Meldung darf die Adresse nennen, aber nie ein Kennwort"


# ----------------------------------------------------------------- Zeit ist UTC

def test_naive_zeitpunkte_werden_als_utc_gekennzeichnet():
    """pymysql gibt DATETIME ohne Zone zurueck; das Plugin schreibt in UTC.

    Ohne diese Kennzeichnung zeigt der Manager im Winter eine, im Sommer zwei Stunden
    falsch - er rechnet sonst durchgaengig mit ``datetime.now(timezone.utc)``.
    """
    from datetime import date

    from app.services.freimarken_db_service import _als_utc

    naiv = datetime(2026, 11, 22, 12, 0, 0)
    assert _als_utc(naiv).tzinfo == timezone.utc

    # Ein Wert MIT Zone wird nicht verschoben.
    mit = datetime(2026, 11, 22, 12, 0, 0, tzinfo=timezone.utc)
    assert _als_utc(mit) == mit

    # Eine Tagesspalte bleibt unberuehrt: Die sechs DATE-Spalten des Plugins stehen in
    # ORTSZEIT und sind keine Zeitpunkte.
    tag = date(2026, 11, 22)
    assert _als_utc(tag) is tag


# ------------------------------------------------------------ Namen und Arten

def test_der_rueckfall_ist_nie_leer():
    from app.services.freimarken_spieldaten_service import (ZEICHEN_DER_KENNUNG,
                                                            beschriftung)

    kennung = "ABCDEF12-3456-4789-abcd-000000000000"
    assert beschriftung(kennung, {}) == kennung[:ZEICHEN_DER_KENNUNG]
    assert beschriftung(None, {}) == "(ohne Kennung)"
    # Die Suche geht ueber die KLEINGESCHRIEBENE Kennung: usercache.json schreibt sie
    # klein, die Datenbank CHAR(36) nicht zwingend.
    assert beschriftung(kennung, {kennung.lower(): "Anna"}) == "Anna"


def test_eine_unbekannte_art_wird_benannt_und_nicht_geraten():
    """Eine neue Art des Plugins faellt nicht stumm in 'Parzelle'."""
    from app.services.freimarken_spieldaten_service import art_wort

    assert art_wort("wolke") == "Wolkeninsel"
    assert "seeblase" in art_wort("seeblase")
    assert "leer" in art_wort("")


def test_namen_kommen_aus_usercache_und_den_zugangslisten(tmp_path):
    """Zwei Quellen, und der Zwischenspeicher gewinnt.

    Er ist aktueller als eine Zugangsliste, in der ein Name seit dem Eintrag stehen
    geblieben ist - genau die Lage nach einer Umbenennung.
    """
    import json

    from app.models.server import Server
    from app.services.freimarken_spieldaten_service import namen

    basis = tmp_path / "namen"
    basis.mkdir()
    (basis / "usercache.json").write_text(json.dumps(
        [{"uuid": "aaaaaaaa-1111-4111-8111-111111111111", "name": "AnnaNeu"}]),
        encoding="utf-8")
    (basis / "whitelist.json").write_text(json.dumps([
        {"uuid": "aaaaaaaa-1111-4111-8111-111111111111", "name": "AnnaAlt"},
        {"uuid": "bbbbbbbb-2222-4222-8222-222222222222", "name": "Bert"},
    ]), encoding="utf-8")

    server = Server(name="n", slug="n", server_type="paper", mc_version="26.3",
                    base_path=str(basis), port=25620, status="stopped",
                    start_mode="command", start_command="java -jar server.jar",
                  freimarken_enabled=True)

    gefunden = namen(server)
    assert gefunden["aaaaaaaa-1111-4111-8111-111111111111"] == "AnnaNeu"
    assert gefunden["bbbbbbbb-2222-4222-8222-222222222222"] == "Bert"


def test_kaputte_dateien_sind_kein_fehlerfall(tmp_path):
    """Eine Namensliste darf an einer kaputten Datei nicht zerbrechen."""
    from app.models.server import Server
    from app.services.freimarken_spieldaten_service import namen

    basis = tmp_path / "kaputt"
    basis.mkdir()
    (basis / "usercache.json").write_text("{kein json", encoding="utf-8")
    (basis / "whitelist.json").write_text("[1, 2, 3]", encoding="utf-8")

    server = Server(name="k", slug="k", server_type="paper", mc_version="26.3",
                    base_path=str(basis), port=25621, status="stopped",
                    start_mode="command", start_command="java -jar server.jar",
                  freimarken_enabled=True)

    assert namen(server) == {}


# ------------------------------------------------------------ Konten und Besitz

def _setze_frage_ab(monkeypatch, antworten):
    """``frage`` durch eine Tafel ersetzen: Anfang der Abfrage -> Zeilen."""
    from app.services import freimarken_db_service as fdb

    def gefaelscht(server, sql, werte=None, *, grenze=500):
        for anfang, zeilen in antworten.items():
            if sql.strip().startswith(anfang):
                return list(zeilen)
        raise AssertionError("Unerwartete Abfrage: " + sql.strip()[:90])

    monkeypatch.setattr(fdb, "frage", gefaelscht)
    from app.services import freimarken_spieldaten_service as sp
    monkeypatch.setattr(sp.fdb, "frage", gefaelscht)


def test_eine_stadtkasse_wird_als_solche_benannt(monkeypatch, tmp_path):
    """``parzellen.kasse`` steht in ``kassen.spieler`` - sie sieht wie ein Spieler aus.

    Ohne diese Unterscheidung stuende jede Freistadt mit einem achtstelligen Kuerzel in
    der Kontenliste, und eine Namensauflesung findet fuer sie nie jemanden.
    """
    from app.models.server import Server
    from app.services.freimarken_spieldaten_service import konten

    stadt = "cccccccc-3333-4333-8333-333333333333"
    mensch = "aaaaaaaa-1111-4111-8111-111111111111"
    _setze_frage_ab(monkeypatch, {
        "SELECT spieler, mark": [{"spieler": mensch, "mark": 500},
                                 {"spieler": stadt, "mark": 9000}],
        "SELECT spieler, goldmark": [],
        "SELECT DISTINCT kasse": [{"kasse": stadt}],
        "SELECT DISTINCT spieler FROM buchungen": [],
    })

    server = Server(name="s", slug="s", server_type="paper", mc_version="26.3",
                    base_path=str(tmp_path), port=25630, status="stopped",
                    start_mode="command", start_command="java -jar server.jar",
                  freimarken_enabled=True)

    zeilen = {z["kennung"]: z for z in konten(server)}
    assert zeilen[stadt]["name"] == "Stadtkasse"
    assert zeilen[stadt]["ist_stadtkasse"] is True
    assert zeilen[mensch]["ist_stadtkasse"] is False
    assert zeilen[mensch]["name"] == mensch[:8]


def test_konten_benennt_das_treuhandkonto(monkeypatch, tmp_path):
    """Die Treuhand des Auftragsbretts (feste Kennung) steht benannt in der Liste."""
    from app.models.server import Server
    from app.services.freimarken_spieldaten_service import konten

    treuhand = "00000000-0000-0000-7472-657568616e64"
    mensch = "aaaaaaaa-1111-4111-8111-111111111111"
    _setze_frage_ab(monkeypatch, {
        "SELECT spieler, mark": [{"spieler": treuhand, "mark": 700},
                                 {"spieler": mensch, "mark": 500}],
        "SELECT spieler, goldmark": [],
        "SELECT DISTINCT kasse": [],
        "SELECT DISTINCT spieler FROM buchungen": [],
    })
    server = Server(name="s", slug="s", server_type="paper", mc_version="26.3",
                    base_path=str(tmp_path), port=25631, status="stopped",
                    start_mode="command", start_command="java -jar server.jar",
                    freimarken_enabled=True)
    zeilen = {z["kennung"]: z for z in konten(server)}
    assert zeilen[treuhand]["name"] == "Treuhand (Auftragsbrett)"
    assert zeilen[treuhand]["ist_treuhand"] is True
    assert zeilen[treuhand]["ist_stadtkasse"] is False
    assert zeilen[mensch]["ist_treuhand"] is False


def test_kein_goldkonto_ist_nicht_null_goldmark(monkeypatch, tmp_path):
    """Ein eroeffnetes Konto mit 0 und gar kein Konto sind zwei verschiedene Dinge."""
    from app.models.server import Server
    from app.services.freimarken_spieldaten_service import konten

    ohne = "aaaaaaaa-1111-4111-8111-111111111111"
    mit = "bbbbbbbb-2222-4222-8222-222222222222"
    _setze_frage_ab(monkeypatch, {
        "SELECT spieler, mark": [{"spieler": ohne, "mark": 100},
                                 {"spieler": mit, "mark": 100}],
        "SELECT spieler, goldmark": [{"spieler": mit, "goldmark": 0}],
        "SELECT DISTINCT kasse": [],
        "SELECT DISTINCT spieler FROM buchungen": [],
    })

    server = Server(name="g", slug="g", server_type="paper", mc_version="26.3",
                    base_path=str(tmp_path), port=25631, status="stopped",
                    start_mode="command", start_command="java -jar server.jar",
                  freimarken_enabled=True)

    zeilen = {z["kennung"]: z for z in konten(server)}
    assert zeilen[ohne]["goldmark"] is None, "kein Goldkonto"
    assert zeilen[mit]["goldmark"] == 0, "eroeffnet, aber leer"


# Drei Kennungen fuer die Stadtkassenproben: ein Mensch, eine lebende und eine
# aufgeloeste Stadt.
MENSCH = "aaaaaaaa-1111-4111-8111-111111111111"
LEBENDE_STADT = "cccccccc-3333-4333-8333-333333333333"
ALTE_STADT = "3f2a9c1e-3333-4333-8333-333333333333"


@pytest.fixture
def plugindb(monkeypatch):
    """``frage`` gegen SQLite im Speicher - die Abfrage des Dienstes LAEUFT wirklich.

    Nur die Spalten, die ``konten`` liest. Die Bindung ist dieselbe wie bei MariaDB
    (``:name`` mit einem Wertebuch), und ``grenze`` wird wie in ``frage`` ueber
    ``fetchmany`` gehalten.
    """
    from app.services import freimarken_db_service as fdb
    from app.services import freimarken_spieldaten_service as sp

    db = sqlite3.connect(":memory:")
    db.executescript(
        "CREATE TABLE kassen (spieler TEXT PRIMARY KEY, mark INTEGER NOT NULL);"
        "CREATE TABLE goldkassen (spieler TEXT PRIMARY KEY, goldmark INTEGER NOT NULL);"
        "CREATE TABLE parzellen (id INTEGER PRIMARY KEY, art TEXT NOT NULL, kasse TEXT);"
        "CREATE TABLE buchungen (id INTEGER PRIMARY KEY, spieler TEXT NOT NULL,"
        " grund TEXT NOT NULL);")

    def gefaelscht(server, sql, werte=None, *, grenze=500):
        zeiger = db.execute(sql.strip(), werte or {})
        spalten = [beschreibung[0] for beschreibung in zeiger.description]
        return [dict(zip(spalten, zeile)) for zeile in zeiger.fetchmany(grenze)]

    monkeypatch.setattr(fdb, "frage", gefaelscht)
    monkeypatch.setattr(sp.fdb, "frage", gefaelscht)
    yield db
    db.close()


def _fuelle(db, *, kassen, parzellen=(), buchungen=()):
    db.executemany("INSERT INTO kassen VALUES (?, ?)", kassen)
    db.executemany("INSERT INTO parzellen (art, kasse) VALUES (?, ?)", parzellen)
    db.executemany("INSERT INTO buchungen (spieler, grund) VALUES (?, ?)", buchungen)


def _kontenserver(tmp_path, port):
    from app.models.server import Server

    return Server(name="k", slug="k", server_type="paper", mc_version="26.3",
                  base_path=str(tmp_path), port=port, status="stopped",
                  start_mode="command", start_command="java -jar server.jar",
                  freimarken_enabled=True)


def test_die_kasse_einer_aufgeloesten_stadt_bleibt_eine_stadtkasse(plugindb, tmp_path):
    """Die Stadtzeile ist geloescht, die Kassenzeile nicht - und doch ist es eine Stadt.

    Der Fall aus dem Spiel: Ostheim nimmt eine Marktgebuehr ein, der Besitzer gibt die
    Stadt auf, ``Freistadtbuch.beende`` bucht den Stand auf 0 ab und loescht die
    Stadtzeile. Ohne den Blick ins Buch stuende danach ein Spieler '3f2a9c1e' mit 0 Mark
    in der Liste, den niemand kennt.
    """
    from app.services.freimarken_spieldaten_service import konten

    _fuelle(plugindb,
            kassen=[(MENSCH, 500), (ALTE_STADT, 0)],
            parzellen=[("parzelle", None), ("gruppe", None)],
            buchungen=[(MENSCH, "eroeffnung"), (ALTE_STADT, "eroeffnung"),
                       (ALTE_STADT, "stadtkasse_gebuehr"),
                       (ALTE_STADT, "stadtkasse_abgehoben")])

    zeilen = {z["kennung"]: z for z in konten(_kontenserver(tmp_path, 25635))}
    assert zeilen[ALTE_STADT]["ist_stadtkasse"] is True
    assert zeilen[ALTE_STADT]["name"] == "Stadtkasse"
    assert zeilen[MENSCH]["ist_stadtkasse"] is False
    assert zeilen[MENSCH]["name"] == MENSCH[:8]


STADTGRUENDE_AUSGESCHRIEBEN = ("stadtkasse_gebuehr", "stadtkasse_ladengebuehr",
                               "stadtkasse_zurueck", "stadtkasse_abgehoben", "stadtrecht",
                               "stadtkasse_grundsteuer", "freistadt_ausbau",
                               "stadtkasse_fest", "stadtkasse_fest_zurueck",
                               "stadtkasse_an_buendnis", "stadtkasse_von_buendnis")


@pytest.mark.parametrize("grund", STADTGRUENDE_AUSGESCHRIEBEN)
def test_jeder_stadtgrund_macht_allein_eine_stadtkasse(plugindb, tmp_path, grund):
    """Jeder Grund der Liste reicht - die Abfrage nimmt sie ALLE, nicht nur den ersten.

    Die Gruende stehen hier ausgeschrieben: Ob ``STADTKONTO_GRUENDE`` die richtige Liste
    ist, sagt die Tafel gegen das Plugin. Hier geht es darum, dass jeder Eintrag die
    Abfrage auch erreicht - und damit die Probe mitwaechst, haelt die erste Zeile beide
    Listen gleich.
    """
    from app.services.freimarken_spieldaten_service import STADTKONTO_GRUENDE, konten

    assert set(STADTGRUENDE_AUSGESCHRIEBEN) == set(STADTKONTO_GRUENDE), (
        "Die Probe kennt andere Stadtgruende als der Dienst: "
        + str(sorted(set(STADTGRUENDE_AUSGESCHRIEBEN) ^ set(STADTKONTO_GRUENDE))))
    _fuelle(plugindb,
            kassen=[(ALTE_STADT, 0)],
            buchungen=[(ALTE_STADT, "eroeffnung"), (ALTE_STADT, grund)])

    zeilen = {z["kennung"]: z for z in konten(_kontenserver(tmp_path, 25636))}
    assert zeilen[ALTE_STADT]["ist_stadtkasse"] is True, grund


def test_ein_spieler_mit_ausgezahltem_stadtgeld_bleibt_ein_spieler(plugindb, tmp_path):
    """``stadtkasse_ausgezahlt`` steht beim SPIELER, der aus der Kasse abhebt.

    Die Gegenprobe: Waere dieser Grund ein Erkennungszeichen, stuende jeder
    Stadtbesitzer, der einmal abgehoben hat, als "Stadtkasse" in der Liste.
    """
    from app.services.freimarken_spieldaten_service import konten

    _fuelle(plugindb,
            kassen=[(MENSCH, 1200), (LEBENDE_STADT, 0)],
            parzellen=[("freistadt", LEBENDE_STADT), ("parzelle", None)],
            buchungen=[(MENSCH, "eroeffnung"), (MENSCH, "freistadt_gegruendet"),
                       (MENSCH, "stadtkasse_ausgezahlt"),
                       (LEBENDE_STADT, "eroeffnung"),
                       (LEBENDE_STADT, "stadtkasse_gebuehr"),
                       (LEBENDE_STADT, "stadtkasse_abgehoben")])

    zeilen = {z["kennung"]: z for z in konten(_kontenserver(tmp_path, 25637))}
    assert zeilen[MENSCH]["ist_stadtkasse"] is False
    assert zeilen[MENSCH]["name"] == MENSCH[:8]
    assert zeilen[LEBENDE_STADT]["ist_stadtkasse"] is True


def test_eine_lebende_stadt_ohne_einnahme_bleibt_eine_stadtkasse(plugindb, tmp_path):
    """Im Buch steht nur die Eroeffnung - die traegt jedes Konto.

    Diese Probe haelt eine VORSORGE, keinen Zustand aus dem Betrieb. Heute stellt das
    Plugin diesen Stand nie her: ``Stadtkasse.eroeffne`` hat keinen Aufrufer, und jede
    Kassenzeile einer Stadt entsteht zusammen mit einer Buchung aus
    ``STADTKONTO_GRUENDE``. Eine Stadt ohne Einnahme hat gar keine Kassenzeile. Wird
    ``eroeffne`` einmal beim Gruenden verdrahtet, sagt fuer eine solche Stadt das Buch
    nichts, nur ihre Stadtzeile - dafuer bleibt der Weg ueber ``parzellen.kasse`` neben
    dem Blick ins Buch bestehen, und diese Probe haelt ihn.
    """
    from app.services.freimarken_spieldaten_service import konten

    _fuelle(plugindb,
            kassen=[(MENSCH, 500), (LEBENDE_STADT, 0)],
            parzellen=[("freistadt", LEBENDE_STADT), ("parzelle", None)],
            buchungen=[(MENSCH, "eroeffnung"), (LEBENDE_STADT, "eroeffnung")])

    zeilen = {z["kennung"]: z for z in konten(_kontenserver(tmp_path, 25638))}
    assert zeilen[LEBENDE_STADT]["ist_stadtkasse"] is True
    assert zeilen[LEBENDE_STADT]["name"] == "Stadtkasse"
    assert zeilen[MENSCH]["ist_stadtkasse"] is False


def test_eine_gruppe_hat_keine_stelle(monkeypatch, tmp_path):
    """``x`` und ``z`` sind NULL-faehig: Eine Gruppe hat keine Rasterzelle.

    Eine Anzeige, die 0/0 schreibt, nennt eine Stelle, an der etwas anderes liegt.
    """
    from app.models.server import Server
    from app.services.freimarken_spieldaten_service import besitz

    _setze_frage_ab(monkeypatch, {
        "SELECT id, welt, x, z": [
            {"id": 1, "welt": "w", "x": 3, "z": 4,
             "eigentuemer": "aaaaaaaa-1111-4111-8111-111111111111", "preis": 25000,
             "erworben_am": None, "art": "parzelle", "eltern_id": 9,
             "zustand": "aktiv", "name": None, "kasse": None},
            {"id": 9, "welt": "w", "x": None, "z": None,
             "eigentuemer": "aaaaaaaa-1111-4111-8111-111111111111", "preis": 0,
             "erworben_am": None, "art": "gruppe", "eltern_id": None,
             "zustand": "aktiv", "name": None, "kasse": None},
        ],
    })

    server = Server(name="b", slug="b", server_type="paper", mc_version="26.3",
                    base_path=str(tmp_path), port=25632, status="stopped",
                    start_mode="command", start_command="java -jar server.jar",
                  freimarken_enabled=True)

    zeilen = {z["id"]: z for z in besitz(server)}
    assert zeilen[1]["stelle"] == "3/4"
    assert zeilen[9]["stelle"] == "", "eine Gruppe hat keine Stelle"
    assert zeilen[9]["x"] is None
    assert zeilen[1]["gehoert_zu_gruppe"] is True
    assert zeilen[9]["gehoert_zu_gruppe"] is False
    assert zeilen[9]["art"] == "Grundstueck"


def test_eine_leere_kassentabelle_gibt_null_und_nicht_none(monkeypatch, tmp_path):
    """``SUM`` ueber eine leere Tabelle gibt NULL - und None schreibt "None" in die Seite."""
    from app.models.server import Server
    from app.services.freimarken_spieldaten_service import zusammenfassung

    _setze_frage_ab(monkeypatch, {
        "SELECT art, COUNT(*)": [],
        "SELECT COUNT(*) AS zahl FROM kassen": [{"zahl": 0}],
        "SELECT COUNT(*) AS zahl FROM goldkassen": [{"zahl": 0}],
        "SELECT SUM(CASE": [{"summe": None, "treuhand": None}],
        "SELECT von, bis, geldmenge, aktive": [],
    })

    server = Server(name="z", slug="z", server_type="paper", mc_version="26.3",
                    base_path=str(tmp_path), port=25633, status="stopped",
                    start_mode="command", start_command="java -jar server.jar",
                  freimarken_enabled=True)

    ergebnis = zusammenfassung(server)
    assert ergebnis["mark_gesamt"] == 0
    assert ergebnis["mark_treuhand"] == 0
    assert ergebnis["wochenbericht"] is None


def test_die_markssumme_nimmt_das_treuhandkonto_aus_und_zeigt_es_getrennt(plugindb, tmp_path):
    """Treuhand ist hinterlegte Belohnung, kein Spielergeld - wie im Bericht des Plugins.

    Gegen SQLite, die Abfrage laeuft wirklich. Die Summe weicht ohne den Ausschluss genau
    um den Stand des Treuhandkontos ab; die Kennung kann auch gross geschrieben sein.
    """
    from app.services.freimarken_spieldaten_service import TREUHAND_KENNUNG, zusammenfassung

    _fuelle(plugindb, kassen=[(MENSCH, 500), (ALTE_STADT, 40),
                              (TREUHAND_KENNUNG.upper(), 7000)])
    plugindb.execute("CREATE TABLE wirtschaft_woche (von TEXT, bis TEXT, geldmenge INTEGER, aktive INTEGER)")

    ergebnis = zusammenfassung(_kontenserver(tmp_path, 25641))
    assert ergebnis["mark_gesamt"] == 540, "ohne das Treuhandkonto"
    assert ergebnis["mark_treuhand"] == 7000
    assert ergebnis["konten"] == 3, "gezaehlt wird jedes Konto"


def test_der_wochenbericht_vergleicht_mit_der_woche_vier_wochen_davor(monkeypatch):
    """Nicht mit der viertletzten Zeile: Eine Woche kann sich mit der naechsten verbinden."""
    from datetime import date

    from app.services import freimarken_spieldaten_service as sp

    wochen = [
        {"bis": date(2026, 12, 27), "geldmenge": 1000, "aktive": 3},
        {"bis": date(2026, 12, 13), "geldmenge": 900, "aktive": 3},
        {"bis": date(2026, 11, 29), "geldmenge": 800, "aktive": 2},
        {"bis": date(2026, 11, 22), "geldmenge": 700, "aktive": 2},
    ]

    def frage(server, sql, werte=None, *, grenze=500):
        assert " FROM wirtschaft_woche" in sql and sql.endswith(" ORDER BY bis DESC")
        if werte:
            assert "WHERE bis <= :tag" in sql
        tag = (werte or {}).get("tag", date.max)
        return [dict(woche) for woche in wochen if woche["bis"] <= tag][:grenze]

    monkeypatch.setattr(sp.fdb, "frage", frage)
    assert sp._wochenbericht(None) == {"bis": date(2026, 12, 27), "geldmenge": 1000,
                                       "davor": 800, "je_aktivem": 333,
                                       "je_aktivem_nur_tag": False}

    del wochen[1:]
    wochen[0]["aktive"] = 0
    assert sp._wochenbericht(None) == {"bis": date(2026, 12, 27), "geldmenge": 1000,
                                       "davor": None, "je_aktivem": None,
                                       "je_aktivem_nur_tag": False}


def test_43g_der_erste_bericht_ist_ein_stichtag_und_wird_so_gekennzeichnet(monkeypatch):
    """von = bis heisst: Die Aktiven sind die eines Tages - der Schnitt faellt zu hoch aus."""
    from datetime import date

    from app.services import freimarken_spieldaten_service as sp

    zeilen = [{"von": date(2026, 12, 12), "bis": date(2026, 12, 12),
               "geldmenge": 900, "aktive": 3}]
    monkeypatch.setattr(sp.fdb, "frage", lambda s, sql, w=None, *, grenze=500: zeilen)
    assert sp._wochenbericht(None)["je_aktivem_nur_tag"] is True
    zeilen[0]["von"] = date(2026, 12, 6)
    assert sp._wochenbericht(None)["je_aktivem_nur_tag"] is False


def test_ohne_die_berichtstabelle_bleibt_die_kontenseite_stehen(monkeypatch):
    """Ein Plugin von vor dem Bericht hat die Tabelle nicht."""
    from app.services import freimarken_spieldaten_service as sp

    def frage(server, sql, werte=None, *, grenze=500):
        raise sp.fdb.FreimarkenDbFehler("Tabelle fehlt")

    monkeypatch.setattr(sp.fdb, "frage", frage)
    assert sp._wochenbericht(None) is None


def test_der_bericht_laesst_genau_die_stadtkontogruende_weg():
    """Die Gruppe ``stadtkassen`` des Wirtschaftsberichts ist ``STADTKONTO_GRUENDE``.

    Fehlte ihr einer, zaehlte der Bericht eine Stadtkasse als Spieler.
    """
    from app.services.freimarken_spieldaten_service import STADTKONTO_GRUENDE

    quellen = _java_quellen()
    quelle = next(text for pfad, text in quellen.items()
                  if Path(pfad).name == "Buchungsgrund.java")
    gruppe = re.findall(r"case ([A-Z0-9_,\s]+)->\s*Wirtschaftsgruppe\.STADTKASSEN;",
                        _ohne_kommentare(quelle))
    assert len(gruppe) == 1
    schluessel = _schluessel_der_gruende(quellen)
    assert {schluessel[name.strip()] for name in gruppe[0].split(",")}         == set(STADTKONTO_GRUENDE)


def test_der_verlauf_sortiert_mit_der_nummer(monkeypatch, tmp_path):
    """Der Schluessel heisst (spieler, zeitpunkt, id) - die Nummer muss mitsortieren.

    Zwei Buchungen im selben Millisekundenschritt kaemen sonst in beliebiger Reihenfolge,
    und bei einem Kauf samt Gebuehr saehe es aus, als waere die Gebuehr vorher gebucht.
    """
    from app.models.server import Server
    from app.services import freimarken_spieldaten_service as sp

    gesehen: list[str] = []

    def gefaelscht(server, sql, werte=None, *, grenze=500):
        gesehen.append(" ".join(sql.split()))
        return []

    monkeypatch.setattr(sp.fdb, "frage", gefaelscht)

    server = Server(name="v", slug="v", server_type="paper", mc_version="26.3",
                    base_path=str(tmp_path), port=25634, status="stopped",
                    start_mode="command", start_command="java -jar server.jar",
                  freimarken_enabled=True)

    sp.verlauf(server, "aaaaaaaa-1111-4111-8111-111111111111")
    assert "ORDER BY zeitpunkt DESC, id DESC" in gesehen[0]
    assert "FROM buchungen" in gesehen[0]

    gesehen.clear()
    sp.verlauf(server, "aaaaaaaa-1111-4111-8111-111111111111", gold=True)
    assert "FROM goldbuchungen" in gesehen[0], "Goldmark hat ihr EIGENES Paar"


# ------------------------------------------------------------- Mitgliedschaften

def _nutzer(db, rolle, name):
    from app.core.security import hash_password
    from app.models.user import User

    person = User(username=name, password_hash=hash_password("Egal12345!"),
                  role=rolle, is_active=True)
    db.add(person)
    db.commit()
    db.refresh(person)
    return person


def _server(db, tmp_path, *, slug, port):
    from app.models.server import Server

    basis = tmp_path / slug
    basis.mkdir(parents=True, exist_ok=True)
    server = Server(name=slug, slug=slug, server_type="paper", mc_version="26.3",
                    base_path=str(basis), port=port, status="stopped",
                    start_mode="command", start_command="java -jar server.jar",
                  freimarken_enabled=True)
    db.add(server)
    db.commit()
    db.refresh(server)
    return server


KENNUNG = "aaaaaaaa-1111-4111-8111-111111111111"


def test_eine_mitgliedschaft_nennt_ihr_recht(client, tmp_path):
    from app.db.session import SessionLocal
    from app.services import freimarken_mitglied_service as ms

    with SessionLocal() as db:
        server = _server(db, tmp_path, slug="mitglied", port=25640)
        ms.lege_an(db, server_id=server.id, spieler_kennung=KENNUNG,
                   spieler_name="Anna", zuschlag_name="parzellen", zuschlag_zahl=3,
                   grund="Probe")

        zeilen = ms.liste(db, server.id)

    assert len(zeilen) == 1
    assert zeilen[0]["recht"] == "freimarken.extra.parzellen.3"
    assert zeilen[0]["laeuft"] is True
    assert zeilen[0]["herkunft"] == "von Hand"
    assert zeilen[0]["grund"] == "Probe"


def test_ohne_kennung_geht_es_nicht(client, tmp_path):
    """Der Name allein genuegt nicht - er aendert sich bei einer Umbenennung."""
    from app.db.session import SessionLocal
    from app.services import freimarken_mitglied_service as ms

    with SessionLocal() as db:
        server = _server(db, tmp_path, slug="ohnekennung", port=25641)
        with pytest.raises(ms.MitgliedFehler) as fehler:
            ms.lege_an(db, server_id=server.id, spieler_kennung="  ",
                       spieler_name="Anna", zuschlag_name="parzellen",
                       zuschlag_zahl=1)
    assert "Kennung" in str(fehler.value)


@pytest.mark.parametrize("zahl", [0, -1, -3, "abc", ""])
def test_eine_zahl_ohne_wirkung_wird_abgewiesen(zahl):
    """``mitZuschlag`` rechnet mit ``Math.max(zahl, 0)``.

    Eine 0 oder eine negative Zahl wuerde gespeichert, das Recht wuerde vergeben, und es
    taete nichts. RangzahlTest nennt es "ein Tippfehler, kein Entzug".
    """
    from app.services import freimarken_mitglied_service as ms

    with pytest.raises(ms.MitgliedFehler):
        ms.pruefe("parzellen", zahl, seit=None, bis=None)


def test_bis_ist_der_letzte_gueltige_augenblick(client, tmp_path):
    """Wer bis zum 31. bezahlt hat, ist am 31. noch Mitglied."""
    from app.db.session import SessionLocal
    from app.services import freimarken_mitglied_service as ms

    jetzt = datetime(2026, 11, 22, 12, 0, 0, tzinfo=timezone.utc)
    with SessionLocal() as db:
        server = _server(db, tmp_path, slug="bis", port=25642)
        eintrag = ms.lege_an(db, server_id=server.id, spieler_kennung=KENNUNG,
                             spieler_name="Anna", zuschlag_name="gruppe",
                             zuschlag_zahl=2,
                             seit=jetzt - timedelta(days=30), bis=jetzt)

        assert ms.laeuft(eintrag, stichtag=jetzt) is True, "genau am Ende noch gueltig"
        assert ms.laeuft(eintrag, stichtag=jetzt + timedelta(seconds=1)) is False
        assert ms.laeuft(eintrag, stichtag=jetzt - timedelta(days=31)) is False, \
            "vor dem Beginn gilt sie nicht"


def test_bis_vor_seit_wird_abgewiesen():
    from app.services import freimarken_mitglied_service as ms

    jetzt = datetime(2026, 11, 22, 12, 0, 0, tzinfo=timezone.utc)
    with pytest.raises(ms.MitgliedFehler) as fehler:
        ms.pruefe("parzellen", 1, seit=jetzt, bis=jetzt - timedelta(days=1))
    assert "vor" in str(fehler.value)


def test_beenden_braucht_den_richtigen_server(client, tmp_path):
    """Die Nummer allein genuegt nicht als Bedingung.

    Eine AUTO_INCREMENT-Nummer wird nach einem Neustart wieder vergeben, und ein Admin,
    der nur einen Server sehen darf, soll ueber eine geratene Nummer nicht die Zeile
    eines anderen Servers beenden.
    """
    from app.db.session import SessionLocal
    from app.services import freimarken_mitglied_service as ms

    with SessionLocal() as db:
        einer = _server(db, tmp_path, slug="beend-a", port=25643)
        anderer = _server(db, tmp_path, slug="beend-b", port=25644)
        eintrag = ms.lege_an(db, server_id=einer.id, spieler_kennung=KENNUNG,
                             spieler_name="Anna", zuschlag_name="inseln",
                             zuschlag_zahl=1)

        with pytest.raises(ms.MitgliedFehler):
            ms.beende(db, server_id=anderer.id, eintrag_id=eintrag.id)

        # Und die Gegenrichtung: am richtigen Server geht es. Ohne diesen Satz waere ein
        # "immer verweigern" gruen.
        beendet = ms.beende(db, server_id=einer.id, eintrag_id=eintrag.id)
        assert beendet.bis is not None
        assert ms.laeuft(beendet) is False


def test_beenden_loescht_nicht(client, tmp_path):
    """Die Zeile ist der Beleg dafuer, dass jemand bezahlt hat."""
    from app.db.session import SessionLocal
    from app.services import freimarken_mitglied_service as ms

    with SessionLocal() as db:
        server = _server(db, tmp_path, slug="beleg", port=25645)
        eintrag = ms.lege_an(db, server_id=server.id, spieler_kennung=KENNUNG,
                             spieler_name="Anna", zuschlag_name="wolken",
                             zuschlag_zahl=1, grund="Mitgliedschaft Nov")
        ms.beende(db, server_id=server.id, eintrag_id=eintrag.id)

        alle = ms.liste(db, server.id)
        laufende = ms.liste(db, server.id, nur_laufende=True)

    assert len(alle) == 1, "die beendete Zeile bleibt stehen"
    assert alle[0]["grund"] == "Mitgliedschaft Nov"
    assert laufende == [], "aber sie laeuft nicht mehr"


def test_zwei_zuschlaege_auf_dasselbe_geben_die_groessere_zahl(client, tmp_path):
    """``Rangzahl.hoechsteAus`` nimmt die GROESSTE Zahl und addiert sie einmal.

    Wer beide Zeilen als Rechte auflistete, verspraeche einen Zuschlag von 5, den das
    Plugin nicht gibt - es gibt 3.
    """
    from app.db.session import SessionLocal
    from app.services import freimarken_mitglied_service as ms

    with SessionLocal() as db:
        server = _server(db, tmp_path, slug="zweimal", port=25646)
        ms.lege_an(db, server_id=server.id, spieler_kennung=KENNUNG,
                   spieler_name="Anna", zuschlag_name="parzellen", zuschlag_zahl=2)
        ms.lege_an(db, server_id=server.id, spieler_kennung=KENNUNG,
                   spieler_name="Anna", zuschlag_name="parzellen", zuschlag_zahl=3)
        ms.lege_an(db, server_id=server.id, spieler_kennung=KENNUNG,
                   spieler_name="Anna", zuschlag_name="gruppe", zuschlag_zahl=1)

        zeilen = ms.rechtezeilen(db, server.id)

    rechte = sorted(z["recht"] for z in zeilen)
    assert rechte == ["freimarken.extra.gruppe.1", "freimarken.extra.parzellen.3"], \
        "nur die groessere je Zuschlag, und die andere Art daneben"


def test_eine_beendete_mitgliedschaft_nennt_kein_recht_mehr(client, tmp_path):
    from app.db.session import SessionLocal
    from app.services import freimarken_mitglied_service as ms

    with SessionLocal() as db:
        server = _server(db, tmp_path, slug="beendet", port=25647)
        eintrag = ms.lege_an(db, server_id=server.id, spieler_kennung=KENNUNG,
                             spieler_name="Anna", zuschlag_name="freistaedte",
                             zuschlag_zahl=1)
        ms.beende(db, server_id=server.id, eintrag_id=eintrag.id)

        assert ms.rechtezeilen(db, server.id) == []
