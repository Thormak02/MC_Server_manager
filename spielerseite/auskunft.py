"""Die Auskunft - Fragen verknüpfter Spieler an eine KI, Ein- und Ausgang auf der Seite.

Beantwortet wird NUR im Manager (docs/entwurf_ki_assistent.md, 2.1 und 10.1): Die Seite hat
keinen Schlüssel und keinen HTTP-Client. Sie legt eine Frage in ``ki_fragen`` ab (Schreiber:
die Seite), der Manager liest sie, fragt das Modell und schreibt das Ergebnis nach
``ki_antworten`` (Schreiber: der Manager). Selbst ein Einbruch in die öffentliche Seite kann
also nur Fragen einstellen, und die zählt der Manager gegen seine Grenzen.

WER FRAGEN DARF UND WIE OFT (Abschnitt 5 und 10.4)
- Nur ein verknüpfter Spieler; die Kennung kommt aus der Sitzung, nie aus der Anfrage.
- Nur, wenn ``ki_einstellungen`` ``an = 1`` trägt und nicht ``pause = 1``. Fehlt die Zeile,
  ist die Auskunft aus - ab Werk schreibt der Manager nichts, die Seite bleibt zu.
- Höchstens ``HOECHSTENS_ZEICHEN`` Zeichen Klartext je Frage.
- Je Kalendertag (Zone der Seite, Europe/Berlin) ``tagesgrenze`` Fragen, mit laufender
  Mitgliedschaft (``abzeichen.mitgliedschaft``, 10.6) ``tagesgrenze_mitglied``. Gezählt
  werden die eigenen Fragen des Tages, deren Zustand zählt (``ZAEHLT``) oder die noch offen
  sind. Das ist nur die VORABPRÜFUNG dieses Kanals: Seite und Chat zusammen zählt allein der
  Manager, er ist maßgeblich.
- Eine eigene Bremse je Adresse (``Laufzeit.fragebremse``): JEDE Abgabe zählt, wie beim
  Entbannungsantrag. Keine Adresse wird gespeichert.

Das Anlegen prüft Schalter und Tagesgrenze im SELBEN Satz noch einmal
(``EIGEN_FRAGE_ANLEGEN``): Schaltet der Manager zwischen Lesen und Schreiben ab, geht nichts
mehr hinein.

DIE ANTWORT
Fehlt die Zeile in ``ki_antworten``, ist die Frage offen. Jeder andere Zustand wird ein
fester Satz (``SAETZE``); nur bei ``beantwortet`` steht der Text des Modells da - als
Klartext in Absätzen, von der Vorlage maskiert, nie HTML oder Markdown. Wiki-Verweise
kommen nur aus Namen, die es als Wiki-Seite gibt (``wiki_verweise``).

AUFBEWAHRUNG: ``raeume_auf`` löscht im Takt von ``aufraeumen.py`` jede Frage, die älter als
``AUFBEWAHRUNG`` ist. Die Antworten löscht ihr Schreiber, der Manager.
"""
from __future__ import annotations

import re
import secrets
from dataclasses import dataclass, field
from datetime import datetime, timedelta
from enum import Enum
from typing import Any, Callable
from zoneinfo import ZoneInfo

from spielerseite import wikitexte
from spielerseite.abzeichen import mitgliedschaft
from spielerseite.bremse import Bremse
from spielerseite.datenbank import Doppelt, Quelle
from spielerseite.einstellungen import Einstellungen
from spielerseite.uhr import fuer_datenbank, ortsdatum
from spielerseite.verknuepfung import ALPHABET, wartezeit_minuten

# Wie entbannung.neue_nummer: Vorsilbe und acht Zeichen aus dem Code-Alphabet (secrets).
NUMMER_VORSILBE = "KI-"
NUMMER_ZEICHEN = 8
MUSTER_NUMMER = re.compile(re.escape(NUMMER_VORSILBE) + "[" + ALPHABET + "]{"
                           + str(NUMMER_ZEICHEN) + "}")
# So lang darf eine Frage sein (die Spalte fasst 500; HOECHSTER_KOERPER 4096 reicht dafür).
HOECHSTENS_ZEICHEN = 500
# So lange bleibt eine Frage gespeichert und unter "Meine Fragen" sichtbar. Ohne Einheit im
# Namen: Die Fristentafel der Datenschutzprobe verlangt jede Frist mit Einheit im Text, auch
# bei abgeschalteter Auskunft - diese steht nur dort, solange die Auskunft an ist
# (test_fragen.py hält sie dann gegen den Text).
AUFBEWAHRUNG = timedelta(days=30)
# Eine offene Frage lädt sich so oft neu (meta refresh, kein Skript) - bis ``GEDULD`` vorbei
# ist; danach steht "dauert länger" da, und das Neuladen endet.
NEU_LADEN = timedelta(seconds=3)
GEDULD = timedelta(seconds=60)
# Höchstens so viele eigene Fragen zeigt "Meine Fragen" (bei 40 am Tag wären es in 30 Tagen
# bis zu 1.200) - die neuesten.
MEINE_HOECHSTENS = 100
# Höchstens so viele Wiki-Verweise je Antwort (10.1: seiten, bis zu 3).
VERWEISE_HOECHSTENS = 3
# Vorgaben, solange der Manager keine Zeile schreibt (10.1: er schreibt nur, was abweicht).
VORGABE_TAGESGRENZE = 20
VORGABE_TAGESGRENZE_MITGLIED = 40
# Höchstens so viele Zeilen hat ki_einstellungen sinnvollerweise; LIMIT und Grenze gleich.
SCHALTER_HOECHSTENS = 50

# Diese Zustände zählen gegen die Tagesgrenze (10.4); eine offene Frage zählt vorläufig mit.
ZAEHLT = ("beantwortet", "fremd", "abgelehnt")
_ZAEHLT_SQL = "('beantwortet', 'fremd', 'abgelehnt')"

EIGEN_SCHALTER = ("SELECT schluessel, wert FROM ki_einstellungen ORDER BY schluessel "
                  "LIMIT :grenze")
EIGEN_HEUTE_GEZAEHLT = (
    "SELECT COUNT(*) AS zahl FROM ki_fragen f LEFT JOIN ki_antworten a ON a.nummer = f.nummer "
    "WHERE f.spieler = :ich AND f.gestellt_am >= :tagesbeginn "
    "AND (a.nummer IS NULL OR a.zustand IN " + _ZAEHLT_SQL + ")")
# Legt die Frage nur an, wenn die Auskunft in DIESEM Augenblick an ist, keine Pause hat und
# der Spieler heute noch eine Frage frei hat - derselbe Zähler wie EIGEN_HEUTE_GEZAEHLT.
EIGEN_FRAGE_ANLEGEN = (
    "INSERT INTO ki_fragen (nummer, spieler, text, gestellt_am) "
    "SELECT :nummer, :ich, :text, :jetzt FROM ki_einstellungen e "
    "WHERE e.schluessel = 'an' AND e.wert = '1' "
    "AND NOT EXISTS (SELECT p.schluessel FROM ki_einstellungen p "
    "WHERE p.schluessel = 'pause' AND p.wert = '1') "
    "AND (SELECT COUNT(*) FROM ki_fragen h LEFT JOIN ki_antworten s ON s.nummer = h.nummer "
    "WHERE h.spieler = :ich AND h.gestellt_am >= :tagesbeginn "
    "AND (s.nummer IS NULL OR s.zustand IN " + _ZAEHLT_SQL + ")) < :grenze")
EIGEN_MEINE_FRAGEN = (
    "SELECT f.nummer, f.text, f.gestellt_am, a.zustand FROM ki_fragen f "
    "LEFT JOIN ki_antworten a ON a.nummer = f.nummer "
    "WHERE f.spieler = :ich AND f.gestellt_am >= :seit "
    "ORDER BY f.gestellt_am DESC, f.nummer DESC LIMIT :grenze")
# Nur die EIGENE Frage: Eine fremde Nummer liefert dasselbe wie eine unbekannte - nichts.
EIGEN_FRAGE = (
    "SELECT f.nummer, f.text, f.gestellt_am, a.zustand, a.antwort, a.seiten, "
    "a.beantwortet_am FROM ki_fragen f LEFT JOIN ki_antworten a ON a.nummer = f.nummer "
    "WHERE f.nummer = :nummer AND f.spieler = :ich")
EIGEN_ALTE_FRAGEN_LOESCHEN = "DELETE FROM ki_fragen WHERE gestellt_am < :frist"

# Die festen Sätze je Zustand (Entwurf Abschnitt 5, 4 und 6.2). {grenze} ist die
# Tagesgrenze des Spielers.
SATZ_GESCHLOSSEN = "Die Auskunft ist gerade geschlossen."
SATZ_PAUSE = "Die Auskunft macht für diesen Monat Pause. /hilfe und das Wiki helfen weiter."
# Die Vorabprüfung der Seite zählt nur diesen Kanal - darum ohne Zusatz.
SATZ_TAGESGRENZE = ("Du hast heute schon {grenze} Fragen gestellt. Morgen geht es weiter – "
                    "bis dahin helfen /hilfe und das Wiki.")
# Lehnt der Manager ab (Zustand 'tagesgrenze'), hat er Seite und Chat zusammen gezählt (5.4).
SATZ_TAGESGRENZE_ZUSAMMEN = ("Du hast heute schon {grenze} Fragen gestellt (Seite und Chat "
                             "zusammen). Morgen geht es weiter – bis dahin helfen /hilfe und "
                             "das Wiki.")
SAETZE = {
    "fremd": "Ich beantworte nur Fragen zum Freimarkenbund: Regeln, Befehle, Orte, Wirtschaft.",
    "abgelehnt": "Dazu kann ich nichts sagen.",
    "tagesgrenze": SATZ_TAGESGRENZE_ZUSAMMEN,
    "alle_grenze": ("Heute sind schon sehr viele Fragen eingegangen. Morgen geht es weiter – "
                    "bis dahin helfen /hilfe und das Wiki."),
    "pause": SATZ_PAUSE,
    "geschlossen": SATZ_GESCHLOSSEN,
    "zu_lang": "Die Antwort wurde zu lang – frag bitte genauer.",
    "stoerung": "Gerade keine Antwort möglich – versuch es später. Die Frage zählt nicht.",
}
# Ein Zustand, den die Seite nicht kennt, liest sich wie eine Störung - nie wie eine Antwort.
SATZ_UNBEKANNTER_ZUSTAND = SAETZE["stoerung"]
SATZ_WARTET = "Die Auskunft sucht eine Antwort …"
SATZ_DAUERT = "Das dauert länger – lade die Seite später neu."
SATZ_LEER = "Bitte schreib deine Frage."
SATZ_ZU_LANG = "Bitte kürzer fragen – höchstens {zeichen} Zeichen."
SATZ_GESPERRT = ("Von hier kamen gerade zu viele Fragen. Versuch es in {minuten} Minuten "
                 "noch einmal.")
FUSSZEILE = "Antwort einer KI – verbindlich sind Regeln und Team."
# Das kurze Wort je Zustand in "Meine Fragen".
ZUSTAND_KURZ = {
    "offen": "wartet auf Antwort", "beantwortet": "beantwortet", "fremd": "nicht zum Spiel",
    "abgelehnt": "keine Antwort", "tagesgrenze": "Tagesgrenze erreicht",
    "alle_grenze": "Tagesgrenze erreicht", "pause": "Pause", "geschlossen": "geschlossen",
    "zu_lang": "Antwort zu lang", "stoerung": "Störung",
}


@dataclass(frozen=True)
class Schalter:
    """Was der Manager in ``ki_einstellungen`` vorgibt - fehlt eine Zeile, die Vorgabe."""
    an: bool = False
    pause: bool = False
    tagesgrenze: int = VORGABE_TAGESGRENZE
    tagesgrenze_mitglied: int = VORGABE_TAGESGRENZE_MITGLIED
    # Schlüssel "erklaerung" (Manager): 1, solange IRGENDEIN Kanal an ist (auch nur der Chat)
    # oder noch Fragen gespeichert sind - auch in den 30 Tagen nach dem Abschalten.
    erklaerung: bool = False

    @property
    def offen(self) -> bool:
        """Nimmt die Auskunft gerade Fragen an?"""
        return self.an and not self.pause

    @property
    def in_erklaerung(self) -> bool:
        """Nennen die Datenschutzerklärungen die Auskunft? Ja, wenn die Seite fragt oder der
        Manager es mit "erklaerung" verlangt (Chat an, oder noch Fragen gespeichert)."""
        return self.an or self.erklaerung


def _grenze(roh: Any, vorgabe: int) -> int:
    try:
        wert = int(str(roh).strip())
    except ValueError:
        return vorgabe
    return wert if wert >= 0 else vorgabe


def lies_schalter(leser: Any) -> Schalter:
    """Die Schalter aus ``ki_einstellungen`` - über die Quelle oder den Zwischenspeicher.
    Datenbankfehler gehen als DatenFehler an den Aufrufer."""
    zeilen = leser.frage_eigen(EIGEN_SCHALTER, {"grenze": SCHALTER_HOECHSTENS},
                               grenze=SCHALTER_HOECHSTENS)
    werte = {str(z.get("schluessel") or ""): str(z.get("wert") or "").strip() for z in zeilen}
    return Schalter(
        an=werte.get("an") == "1",
        pause=werte.get("pause") == "1",
        erklaerung=werte.get("erklaerung") == "1",
        tagesgrenze=_grenze(werte.get("tagesgrenze"), VORGABE_TAGESGRENZE),
        tagesgrenze_mitglied=_grenze(werte.get("tagesgrenze_mitglied"),
                                     VORGABE_TAGESGRENZE_MITGLIED))


def tagesbeginn(jetzt: datetime, zone: ZoneInfo) -> datetime:
    """Mitternacht des laufenden Kalendertags in ``zone`` - als naives UTC wie die Spalten.
    Über das Datum, nicht ``jetzt - 24 h``: Ein Tag mit Zeitumstellung hat 23 oder 25
    Stunden."""
    tag = ortsdatum(jetzt, zone)
    return fuer_datenbank(datetime(tag.year, tag.month, tag.day, tzinfo=zone))


def tagesgrenze(quelle: Quelle, ich: str, schalter: Schalter, *, jetzt: datetime,
                einstellungen: Einstellungen) -> int:
    """Die Grenze des Spielers: mit laufender Mitgliedsstufe die der Mitglieder (10.6)."""
    mitglied = mitgliedschaft(quelle, ich, jetzt=jetzt, einstellungen=einstellungen)
    return schalter.tagesgrenze_mitglied if mitglied is not None else schalter.tagesgrenze


def heute_gezaehlt(quelle: Quelle, ich: str, *, jetzt: datetime, zone: ZoneInfo) -> int:
    zeilen = quelle.frage_eigen(EIGEN_HEUTE_GEZAEHLT,
                                {"ich": ich, "tagesbeginn": tagesbeginn(jetzt, zone)},
                                grenze=1)
    return int(zeilen[0].get("zahl") or 0) if zeilen else 0


@dataclass(frozen=True)
class Tagesstand:
    schalter: Schalter
    grenze: int
    rest: int


def lies_tagesstand(quelle: Quelle, ich: str, *, jetzt: datetime,
                    einstellungen: Einstellungen) -> Tagesstand:
    """Schalter, Grenze und Rest des Spielers für heute. Ist die Auskunft nicht offen, wird
    nicht weiter gefragt (Rest 0)."""
    schalter = lies_schalter(quelle)
    if not schalter.offen:
        return Tagesstand(schalter=schalter, grenze=schalter.tagesgrenze, rest=0)
    grenze = tagesgrenze(quelle, ich, schalter, jetzt=jetzt, einstellungen=einstellungen)
    gezaehlt = heute_gezaehlt(quelle, ich, jetzt=jetzt, zone=einstellungen.zone)
    return Tagesstand(schalter=schalter, grenze=grenze, rest=max(0, grenze - gezaehlt))


def satz_tagesgrenze(grenze: int, *, zusammen: bool = False) -> str:
    """Der Satz der Tagesgrenze - ``zusammen`` nur für die Ablehnung durch den Manager."""
    satz = SATZ_TAGESGRENZE_ZUSAMMEN if zusammen else SATZ_TAGESGRENZE
    return satz.replace("{grenze}", str(grenze))


def sauberer_text(roh: str | None) -> str:
    """Eine Frage ist EIN Absatz Klartext: jeder Zeilenumbruch und jedes Steuer- oder
    Formatzeichen wird ein Leerzeichen, Leerraum am Stück eines. Gekürzt wird NICHT - zu
    lang ist eine Absage (``pruefe``)."""
    text = "".join(z if z.isprintable() else " " for z in (roh or ""))
    return " ".join(text.split())


def pruefe(roh: str | None) -> tuple[str | None, str]:
    """Der saubere Fragetext - oder None und der Satz, warum nicht."""
    text = sauberer_text(roh)
    if not text:
        return None, SATZ_LEER
    if len(text) > HOECHSTENS_ZEICHEN:
        return None, SATZ_ZU_LANG.replace("{zeichen}", str(HOECHSTENS_ZEICHEN))
    return text, ""


def pruefe_nummer(roh: str | None) -> str | None:
    nummer = (roh or "").strip().upper()
    return nummer if MUSTER_NUMMER.fullmatch(nummer) else None


def neue_nummer() -> str:
    return NUMMER_VORSILBE + "".join(secrets.choice(ALPHABET) for _ in range(NUMMER_ZEICHEN))


class Ausgang(Enum):
    EINGEGANGEN = "eingegangen"
    GESCHLOSSEN = "geschlossen"
    PAUSE = "pause"
    TAGESGRENZE = "tagesgrenze"
    GESPERRT = "gesperrt"


@dataclass(frozen=True)
class Ergebnis:
    ausgang: Ausgang
    nummer: str = ""
    satz: str = ""


def _absage(schalter: Schalter, grenze: int) -> Ergebnis:
    if not schalter.an:
        return Ergebnis(Ausgang.GESCHLOSSEN, satz=SATZ_GESCHLOSSEN)
    if schalter.pause:
        return Ergebnis(Ausgang.PAUSE, satz=SATZ_PAUSE)
    return Ergebnis(Ausgang.TAGESGRENZE, satz=satz_tagesgrenze(grenze))


def stelle(quelle: Quelle, bremse: Bremse, adresse: str, ich: str, text: str,
           jetzt: datetime, einstellungen: Einstellungen) -> Ergebnis:
    """Legt die Frage an - oder sagt, warum nicht. Datenbankfehler gehen als DatenFehler an
    den Aufrufer."""
    if bremse.versuch(adresse) is not None:
        return Ergebnis(Ausgang.GESPERRT, satz=SATZ_GESPERRT.replace(
            "{minuten}", str(wartezeit_minuten(bremse.fenster))))
    gezaehlt = False
    try:
        schalter = lies_schalter(quelle)
        gezaehlt = True
        if not schalter.offen:
            return _absage(schalter, schalter.tagesgrenze)
        grenze = tagesgrenze(quelle, ich, schalter, jetzt=jetzt, einstellungen=einstellungen)
        beginn = tagesbeginn(jetzt, einstellungen.zone)
        if heute_gezaehlt(quelle, ich, jetzt=jetzt, zone=einstellungen.zone) >= grenze:
            return _absage(schalter, grenze)
        werte = {"ich": ich, "text": text, "jetzt": fuer_datenbank(jetzt),
                 "tagesbeginn": beginn, "grenze": grenze}
        for _ in range(3):
            nummer = neue_nummer()
            try:
                angelegt = quelle.schreibe_eigen(EIGEN_FRAGE_ANLEGEN, {**werte, "nummer": nummer})
            except Doppelt:
                continue
            if angelegt:
                return Ergebnis(Ausgang.EINGEGANGEN, nummer=nummer)
            # Zwischen Lesen und Anlegen abgeschaltet, Pause oder die Grenze erreicht.
            return _absage(lies_schalter(quelle), grenze)
        raise RuntimeError("Drei Fragenummern hintereinander vergeben")
    finally:
        # JEDE Abgabe zählt gegen die Adresse - auch eine angenommene (gegen Fluten). Ein
        # Datenbankfehler vor der ersten Antwort zählt nicht.
        bremse.fertig(adresse, gezaehlt)


@dataclass(frozen=True)
class Verweis:
    name: str
    titel: str


def wiki_verweise(roh: Any) -> list[Verweis]:
    """Bis zu ``VERWEISE_HOECHSTENS`` Verweise aus ``ki_antworten.seiten`` - nur Namen, die
    es als Wiki-Seite gibt, jeder einmal. Den Link baut die Vorlage wie jeden Wiki-Link."""
    wiki = wikitexte.lade()
    verweise: list[Verweis] = []
    for teil in str(roh or "").split(","):
        name = teil.strip()
        if not wikitexte.MUSTER_NAME.fullmatch(name) or name not in wiki.seiten:
            continue
        if any(v.name == name for v in verweise):
            continue
        verweise.append(Verweis(name=name, titel=wiki.seiten[name].titel))
        if len(verweise) >= VERWEISE_HOECHSTENS:
            break
    return verweise


def absaetze(antwort: Any) -> list[str]:
    """Der Antworttext als Absätze Klartext - getrennt an Zeilenumbrüchen. Steuerzeichen
    werden Leerzeichen; HTML oder Markdown wird NICHT gedeutet (die Vorlage maskiert)."""
    ergebnis = []
    for zeile in str(antwort or "").replace("\r\n", "\n").replace("\r", "\n").split("\n"):
        sauber = " ".join("".join(z if z.isprintable() else " " for z in zeile).split())
        if sauber:
            ergebnis.append(sauber)
    return ergebnis


@dataclass(frozen=True)
class Frage:
    nummer: str
    text: str
    gestellt_am: datetime | None
    zustand: str                       # "offen" oder ein Zustand aus 10.4
    beantwortet_am: datetime | None = None
    absaetze: list[str] = field(default_factory=list)
    verweise: list[Verweis] = field(default_factory=list)
    satz: str = ""                     # der feste Satz, wenn nicht beantwortet

    @property
    def offen(self) -> bool:
        return self.zustand == "offen"


def satz_fuer(zustand: str, grenze: int) -> str:
    """Der feste Satz eines Zustands; ein unbekannter liest sich wie eine Störung."""
    if zustand == "tagesgrenze":
        return satz_tagesgrenze(grenze, zusammen=True)
    return SAETZE.get(zustand, SATZ_UNBEKANNTER_ZUSTAND)


def lies_frage(quelle: Quelle, ich: str, nummer: str, *,
               grenze: Callable[[], int]) -> Frage | None:
    """Die EIGENE Frage mit ihrer Antwort - oder None (unbekannt ODER fremd, ununterscheidbar).
    ``grenze`` liefert die Tagesgrenze für den Satz des Zustands ``tagesgrenze`` - nur dann
    gerufen: Eine offene Frage lädt sich alle paar Sekunden neu und fragt sonst nichts."""
    zeilen = quelle.frage_eigen(EIGEN_FRAGE, {"nummer": nummer, "ich": ich}, grenze=1)
    if not zeilen:
        return None
    z = zeilen[0]
    zustand = str(z.get("zustand") or "") or "offen"
    beantwortet = zustand == "beantwortet"
    satz = ""
    if not beantwortet and zustand != "offen":
        satz = satz_fuer(zustand, grenze() if zustand == "tagesgrenze" else 0)
    return Frage(
        nummer=str(z["nummer"]), text=str(z.get("text") or ""),
        gestellt_am=z.get("gestellt_am"), zustand=zustand,
        beantwortet_am=None if zustand == "offen" else z.get("beantwortet_am"),
        absaetze=absaetze(z.get("antwort")) if beantwortet else [],
        verweise=wiki_verweise(z.get("seiten")) if beantwortet else [],
        satz=satz)


@dataclass(frozen=True)
class Eintrag:
    nummer: str
    text: str
    gestellt_am: datetime | None
    zustand: str


def meine_fragen(quelle: Quelle, ich: str, *, jetzt: datetime) -> list[Eintrag]:
    """Die eigenen Fragen der Aufbewahrungsfrist, die neuesten zuerst."""
    zeilen = quelle.frage_eigen(EIGEN_MEINE_FRAGEN,
                                {"ich": ich, "seit": fuer_datenbank(jetzt - AUFBEWAHRUNG),
                                 "grenze": MEINE_HOECHSTENS}, grenze=MEINE_HOECHSTENS)
    return [Eintrag(nummer=str(z["nummer"]), text=str(z.get("text") or ""),
                    gestellt_am=z.get("gestellt_am"),
                    zustand=str(z.get("zustand") or "") or "offen") for z in zeilen]


def wartet_noch(frage: Frage, jetzt: datetime) -> bool:
    """Lädt sich die Seite noch neu? Nur eine offene Frage, und nur bis ``GEDULD``."""
    if not frage.offen or frage.gestellt_am is None:
        return False
    return jetzt - frage.gestellt_am < GEDULD


def raeume_auf(quelle: Quelle, uhr: Any) -> int:
    """Löscht jede Frage, die älter als ``AUFBEWAHRUNG`` ist. Ruft der Takt."""
    return quelle.schreibe_eigen(EIGEN_ALTE_FRAGEN_LOESCHEN,
                                 {"frist": fuer_datenbank(uhr() - AUFBEWAHRUNG)})
