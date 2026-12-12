"""Der Entbannungsantrag - der Weg eines Gebannten zum Team, OHNE Anmeldung.

Ein Gebannter kommt nicht ins Spiel und damit an keinen Einmalcode (``verknuepfung.py``).
Er weist sich darum mit nichts aus als seinem Spielernamen. Dagegen stehen vier Riegel:

- Ein Antrag geht nur zu einem Namen, der GERADE gebannt ist - dieselbe Bedingung wie die
  öffentliche Bannliste (``aushang.SQL_BANNLISTE``). Wer nicht gebannt ist, bekommt eine
  Absage; das verrät nichts, die Bannliste ist öffentlich.
- Je Spieler höchstens ``entbannung_offene_hoechstens`` unbeantwortete Anträge und je Bann
  höchstens ``entbannung_je_bann_hoechstens`` Anträge insgesamt. Ein Fremder kann also
  nicht beliebig viele Anträge auf einen Namen stellen; einen fremden VERWIRFT das Team
  (Zustand ``verworfen``): Er zählt nicht gegen den Bann, sein Absender liest keine
  Antwort, und der Takt löscht ihn.
- Eine eigene Bremse je Adresse (``Laufzeit.antragsbremse``): JEDE Abgabe und jede
  Standabfrage zählt, nicht nur ein Fehlversuch. Keine Adresse wird gespeichert.
- Der Text ist Klartext mit Zeilenumbrüchen, ohne andere Steuerzeichen, gekürzt auf
  ``entbannung_text_hoechstens`` Zeichen. Die Vorlagen maskieren ihn.

Die Antwort des Teams liest der Spieler über die Antragsnummer (``EB-`` und acht Zeichen,
``secrets``): Sie steht nur auf seiner Eingangsseite. Die Nummer geht im Rumpf eines POST,
nie in der Adresszeile.

EINE TABELLE, EIN SCHREIBER: ``entbannungsantraege`` schreibt die Seite, den Stand
(``entbannungsstand``) der Manager. Aufgehoben wird ein Bann nie hier, sondern im Plugin
(``/strafe aufheben``) - der Manager schickt den Befehl auf Wunsch an dessen Konsole.

AUFBEWAHRUNG (``raeume_auf``, im Takt von ``aufraeumen.py``):
- unbeantwortet: bis sein Bann nicht mehr gilt (abgelaufen oder aufgehoben);
- beantwortet: ``entbannung_antwort_tage`` nach der Antwort - auch bei dauerhaftem Bann, und
  auch wenn das Annehmen den Bann schon aufgehoben hat (so liest der Spieler die Antwort);
- verworfen: im nächsten Takt.
"""
from __future__ import annotations

import re
import secrets
from dataclasses import dataclass
from datetime import datetime, timedelta
from enum import Enum
from typing import Any, Mapping

from spielerseite.bremse import Bremse
from spielerseite.datenbank import Doppelt, Quelle
from spielerseite.namen import kennung_zum_namen
from spielerseite.uhr import fuer_datenbank
from spielerseite.verknuepfung import ALPHABET, wartezeit_minuten

NUMMER_VORSILBE = "EB-"
NUMMER_ZEICHEN = 8
MUSTER_NUMMER = re.compile(re.escape(NUMMER_VORSILBE) + "[" + ALPHABET + "]{"
                           + str(NUMMER_ZEICHEN) + "}")
MUSTER_NAME = re.compile("[A-Za-z0-9_]{1,16}")
# So viele Banne je Lauf des Takts fragt das Aufräumen nach.
AUFRAEUMEN_JE_LAUF = 500

# Der geltende Bann eines Spielers - dieselbe Bedingung wie aushang.SQL_BANNLISTE.
SQL_GELTENDER_BANN = (
    "SELECT nummer FROM strafen "
    "WHERE betroffener = :spieler AND art = 'BANN' AND aufgehoben_am IS NULL "
    "AND (laeuft_ab_am IS NULL OR laeuft_ab_am > :jetzt) "
    "ORDER BY verhaengt_am DESC, nummer DESC LIMIT :grenze")
# Gilt dieser Bann noch? Für das Aufräumen.
SQL_BANN_GILT = (
    "SELECT nummer FROM strafen "
    "WHERE nummer = :strafe AND art = 'BANN' AND aufgehoben_am IS NULL "
    "AND (laeuft_ab_am IS NULL OR laeuft_ab_am > :jetzt)")

EIGEN_OFFENE_ANTRAEGE = (
    "SELECT COUNT(*) AS zahl FROM entbannungsantraege a WHERE a.spieler = :spieler "
    "AND a.nummer NOT IN (SELECT s.nummer FROM entbannungsstand s)")
# Verworfene (fremde) Anträge zählen nicht gegen den Bann.
EIGEN_ANTRAEGE_ZUM_BANN = (
    "SELECT COUNT(*) AS zahl FROM entbannungsantraege a WHERE a.strafe = :strafe "
    "AND a.nummer NOT IN (SELECT s.nummer FROM entbannungsstand s "
    "WHERE s.zustand = 'verworfen')")
EIGEN_ANTRAG_ANLEGEN = (
    "INSERT INTO entbannungsantraege (nummer, spieler, name, strafe, text, eingegangen_am) "
    "VALUES (:nummer, :spieler, :name, :strafe, :text, :jetzt)")
EIGEN_ANTRAG_STAND = (
    "SELECT a.nummer, a.eingegangen_am, s.zustand, s.antwort, s.geaendert_am "
    "FROM entbannungsantraege a LEFT JOIN entbannungsstand s ON s.nummer = a.nummer "
    "WHERE a.nummer = :nummer")
EIGEN_BANNE_DER_ANTRAEGE = (
    "SELECT DISTINCT strafe FROM entbannungsantraege ORDER BY strafe LIMIT :grenze")
# Nur die unbeantworteten - eine Antwort bleibt ihre Frist lang lesbar.
EIGEN_ANTRAEGE_ZUM_BANN_LOESCHEN = (
    "DELETE FROM entbannungsantraege WHERE strafe = :strafe "
    "AND nummer NOT IN (SELECT nummer FROM entbannungsstand)")
EIGEN_BEANTWORTETE_LOESCHEN = (
    "DELETE FROM entbannungsantraege WHERE nummer IN (SELECT nummer FROM entbannungsstand "
    "WHERE zustand = 'verworfen' OR geaendert_am < :frist)")

ZUSTAENDE = {"angenommen": "angenommen", "abgelehnt": "abgelehnt", "verworfen": "verworfen"}
# Diese Zustände zeigen die Antwort des Teams; "verworfen" (fremder Antrag) zeigt keine.
MIT_ANTWORT = ("angenommen", "abgelehnt")

SATZ_NAME = "Bitte gib deinen Spielernamen an (Buchstaben, Ziffern und Unterstrich, höchstens 16)."
SATZ_TEXT = "Bitte schreib, warum das Team deinen Bann aufheben soll."
SATZ_NUMMER = "Bitte gib die Antragsnummer an – sie beginnt mit EB- und steht auf der Eingangsseite."
SATZ_KEIN_BANN = ("Zu diesem Namen gibt es gerade keinen Bann. Prüf die Schreibweise – die "
                  "geltenden Banne stehen in der Bannliste.")
SATZ_ZU_VIELE_OFFEN = ("Zu diesem Namen liegen schon Anträge vor, die das Team noch nicht "
                       "beantwortet hat. Warte bitte auf die Antwort.")
SATZ_ZU_VIELE_JE_BANN = ("Zu diesem Bann gibt es schon so viele Anträge, wie möglich sind. "
                         "Schreib dem Betreiber, seine Adresse steht im Impressum.")
SATZ_UNBEKANNT = "Zu dieser Nummer gibt es keinen Antrag (mehr)."
SATZ_GESPERRT = ("Von hier kamen gerade zu viele Anträge oder Abfragen. Versuch es in "
                 "{minuten} Minuten noch einmal.")


@dataclass(frozen=True)
class Antrag:
    name: str
    text: str


class Ausgang(Enum):
    EINGEGANGEN = "eingegangen"
    KEIN_BANN = "kein_bann"
    ZU_VIELE_OFFEN = "zu_viele_offen"
    ZU_VIELE_JE_BANN = "zu_viele_je_bann"
    GESPERRT = "gesperrt"


@dataclass(frozen=True)
class Ergebnis:
    ausgang: Ausgang
    nummer: str = ""
    satz: str = ""


def sauberer_text(text: str | None, hoechstens: int) -> str:
    """Klartext mit Zeilenumbrüchen: jedes andere Steuer- oder Formatzeichen wird ein
    Leerzeichen, höchstens zwei Leerzeilen am Stück, gekürzt auf ``hoechstens``."""
    roh = (text or "").replace("\r\n", "\n").replace("\r", "\n")
    sauber = "".join(z if z == "\n" or z.isprintable() else " " for z in roh)
    zeilen = [" ".join(zeile.split()) for zeile in sauber.split("\n")]
    ergebnis: list[str] = []
    leer = 0
    for zeile in zeilen:
        leer = leer + 1 if not zeile else 0
        if leer <= 1:
            ergebnis.append(zeile)
    return "\n".join(ergebnis).strip()[:hoechstens].strip()


def pruefe(form: Mapping[str, str], text_hoechstens: int) -> tuple[Antrag | None, str]:
    name = (form.get("name") or "").strip()
    if not MUSTER_NAME.fullmatch(name):
        return None, SATZ_NAME
    text = sauberer_text(form.get("text"), text_hoechstens)
    if not text:
        return None, SATZ_TEXT
    return Antrag(name=name, text=text), ""


def pruefe_nummer(roh: str | None) -> str | None:
    nummer = (roh or "").strip().upper()
    return nummer if MUSTER_NUMMER.fullmatch(nummer) else None


def neue_nummer() -> str:
    return NUMMER_VORSILBE + "".join(secrets.choice(ALPHABET) for _ in range(NUMMER_ZEICHEN))


def _gesperrt(bremse: Bremse) -> Ergebnis:
    return Ergebnis(Ausgang.GESPERRT, satz=SATZ_GESPERRT.replace(
        "{minuten}", str(wartezeit_minuten(bremse.fenster))))


def _zahl(zeilen: list[dict[str, Any]]) -> int:
    return int(zeilen[0].get("zahl") or 0) if zeilen else 0


def gib_ab(quelle: Quelle, bremse: Bremse, adresse: str, antrag: Antrag, jetzt: datetime, *,
           offene_hoechstens: int, je_bann_hoechstens: int) -> Ergebnis:
    """Legt den Antrag an. Datenbankfehler gehen als DatenFehler an den Aufrufer."""
    if bremse.versuch(adresse) is not None:
        return _gesperrt(bremse)
    gezaehlt = False
    try:
        treffer = kennung_zum_namen(quelle, antrag.name)
        banne = [] if treffer is None else quelle.frage(
            SQL_GELTENDER_BANN, {"spieler": treffer[0], "jetzt": fuer_datenbank(jetzt),
                                 "grenze": 1}, grenze=1)
        gezaehlt = True
        if treffer is None or not banne:
            return Ergebnis(Ausgang.KEIN_BANN, satz=SATZ_KEIN_BANN)
        spieler, name = treffer
        strafe = int(banne[0]["nummer"])
        if _zahl(quelle.frage_eigen(EIGEN_OFFENE_ANTRAEGE, {"spieler": spieler},
                                    grenze=1)) >= offene_hoechstens:
            return Ergebnis(Ausgang.ZU_VIELE_OFFEN, satz=SATZ_ZU_VIELE_OFFEN)
        if _zahl(quelle.frage_eigen(EIGEN_ANTRAEGE_ZUM_BANN, {"strafe": strafe},
                                    grenze=1)) >= je_bann_hoechstens:
            return Ergebnis(Ausgang.ZU_VIELE_JE_BANN, satz=SATZ_ZU_VIELE_JE_BANN)
        werte = {"spieler": spieler, "name": name[:16], "strafe": strafe,
                 "text": antrag.text, "jetzt": fuer_datenbank(jetzt)}
        for _ in range(3):
            nummer = neue_nummer()
            try:
                quelle.schreibe_eigen(EIGEN_ANTRAG_ANLEGEN, {**werte, "nummer": nummer})
            except Doppelt:
                continue
            return Ergebnis(Ausgang.EINGEGANGEN, nummer=nummer)
        raise RuntimeError("Drei Antragsnummern hintereinander vergeben")
    finally:
        # JEDE Abgabe zählt gegen die Adresse - auch eine angenommene (gegen Fluten mit
        # Anträgen auf fremde Namen). Ein Datenbankfehler vor der Antwort zählt nicht.
        bremse.fertig(adresse, gezaehlt)


@dataclass(frozen=True)
class Stand:
    nummer: str
    eingegangen_am: datetime | None
    zustand: str              # "offen", "angenommen", "abgelehnt"
    antwort: str
    beantwortet_am: datetime | None


def lies_stand(quelle: Quelle, bremse: Bremse, adresse: str,
               nummer: str) -> tuple[Stand | None, str]:
    """Der Stand eines Antrags - oder None und der Satz, warum nicht."""
    if bremse.versuch(adresse) is not None:
        return None, _gesperrt(bremse).satz
    gezaehlt = False
    try:
        zeilen = quelle.frage_eigen(EIGEN_ANTRAG_STAND, {"nummer": nummer}, grenze=1)
        gezaehlt = True
        if not zeilen:
            return None, SATZ_UNBEKANNT
        z = zeilen[0]
        zustand = ZUSTAENDE.get(str(z.get("zustand") or ""), "offen")
        return Stand(nummer=nummer, eingegangen_am=z.get("eingegangen_am"), zustand=zustand,
                     antwort=str(z.get("antwort") or "") if zustand in MIT_ANTWORT else "",
                     beantwortet_am=z.get("geaendert_am") if zustand != "offen" else None), ""
    finally:
        bremse.fertig(adresse, gezaehlt)


def raeume_auf(quelle: Quelle, uhr: Any, antwort_tage: int) -> int:
    """Löscht verworfene Anträge, beantwortete nach ``antwort_tage`` und unbeantwortete zu
    Bannen, die nicht mehr gelten. Ruft der Takt."""
    jetzt = fuer_datenbank(uhr())
    geloescht = quelle.schreibe_eigen(EIGEN_BEANTWORTETE_LOESCHEN,
                                      {"frist": jetzt - timedelta(days=antwort_tage)})
    for zeile in quelle.frage_eigen(EIGEN_BANNE_DER_ANTRAEGE, {"grenze": AUFRAEUMEN_JE_LAUF},
                                    grenze=AUFRAEUMEN_JE_LAUF):
        strafe = int(zeile["strafe"])
        if quelle.frage(SQL_BANN_GILT, {"strafe": strafe, "jetzt": jetzt}, grenze=1):
            continue
        geloescht += quelle.schreibe_eigen(EIGEN_ANTRAEGE_ZUM_BANN_LOESCHEN, {"strafe": strafe})
    return geloescht
