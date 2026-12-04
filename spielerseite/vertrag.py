"""Widerruf und Kündigung über die Seite - Paragraf 356a und 312k BGB.

OHNE ANMELDUNG, denn beides muss jederzeit erreichbar sein. Wer etwas erklärt, weist sich
mit der Bestellnummer aus: Sie steht nur in seinen Mails und in seiner Liste.

EIN SATZ (``EIGEN_ERKLAERUNG_ANLEGEN``) legt die Erklärung an - und nur zu einer
Bestellung, die es gibt. Je Bestellung und Art gibt es genau eine: So lässt sich über das
Formular keine fremde Mailadresse mit Bestätigungen überschwemmen. Eine unbekannte Nummer
zählt als Fehlversuch der eigenen Bremse (``Laufzeit.vertragsbremse``).

Die Seite verschickt nichts. Der Manager liest die Tabelle in seinem Takt, bestätigt den
Eingang per Mail und sagt dem Betreiber Bescheid; abgewickelt wird von Hand.
"""
from __future__ import annotations

import re
from dataclasses import dataclass
from datetime import date, datetime
from enum import Enum
from typing import Any, Mapping

from spielerseite.bremse import Bremse
from spielerseite.datenbank import Doppelt, Quelle
from spielerseite.shop import pruefe_mail, pruefe_nummer
from spielerseite.uhr import fuer_datenbank
from spielerseite.verknuepfung import wartezeit_minuten

WIDERRUF = "widerruf"
KUENDIGUNG = "kuendigung"
# Die Art einer Kündigung (Paragraf 312k Absatz 2).
WEISEN = {"ordentlich": "ordentliche Kündigung",
          "ausserordentlich": "außerordentliche Kündigung"}

NAME_HOECHSTENS = 80
GRUND_HOECHSTENS = 300
MUSTER_TAG = re.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}")

EIGEN_ERKLAERUNG_ANLEGEN = (
    "INSERT INTO vertragserklaerungen (nummer, art, weise, grund, zum, name, mail, "
    "eingegangen_am) "
    "SELECT b.nummer, :art, :weise, :grund, :zum, :name, :mail, :jetzt FROM bestellungen b "
    "WHERE b.nummer = :nummer AND (b.art = 'mitgliedschaft' OR :jede_art = 1)")
EIGEN_ERKLAERT_AM = ("SELECT eingegangen_am FROM vertragserklaerungen "
                     "WHERE nummer = :nummer AND art = :art")
# Eine Erklärung geht mit ihrer Bestellung.
EIGEN_VERWAISTE_ERKLAERUNGEN_LOESCHEN = (
    "DELETE FROM vertragserklaerungen WHERE nummer NOT IN (SELECT nummer FROM bestellungen)")

SATZ_NAME = "Bitte gib deinen Namen an."
SATZ_NUMMER = ("Bitte gib die Bestellnummer an – sie beginnt mit FM- und steht in jeder Mail zu "
               "deiner Bestellung.")
SATZ_MAIL = "Bitte gib eine gültige Mailadresse an – an sie geht die Eingangsbestätigung."
SATZ_WEISE = "Bitte wähl die Art der Kündigung."
SATZ_GRUND = "Bitte nenn den Grund deiner außerordentlichen Kündigung."
SATZ_TAG = "Dieses Datum lässt sich nicht lesen – lass das Feld leer für sofort."
SATZ_UNBEKANNT = ("Zu dieser Nummer gibt es keine passende Bestellung. Prüf sie bitte noch einmal "
                  "– oder schreib dem Betreiber, seine Adresse steht im Impressum.")
SATZ_GESPERRT = ("Gerade gab es zu viele Fehlversuche. Versuch es in {minuten} Minuten noch "
                 "einmal – oder schreib dem Betreiber, seine Adresse steht im Impressum.")


@dataclass(frozen=True)
class Erklaerung:
    art: str
    nummer: str
    name: str
    mail: str
    weise: str = ""
    grund: str = ""
    zum: str = ""              # JJJJ-MM-TT, "" heißt: sofort

    @property
    def zum_tag(self) -> date | None:
        return date.fromisoformat(self.zum) if self.zum else None


class Ausgang(Enum):
    EINGEGANGEN = "eingegangen"
    SCHON_DA = "schon_da"
    UNBEKANNT = "unbekannt"
    GESPERRT = "gesperrt"


@dataclass(frozen=True)
class Ergebnis:
    ausgang: Ausgang
    am: datetime | None = None
    satz: str = ""


def _zeile(text: str | None, hoechstens: int) -> str:
    """Eine Zeile ohne Steuerzeichen - der Text geht später in eine Mail."""
    sauber = "".join(z if z.isprintable() else " " for z in text or "")
    return " ".join(sauber.split())[:hoechstens]


def pruefe(form: Mapping[str, str], art: str) -> tuple[Erklaerung | None, str]:
    """Jedes Feld serverseitig. Gibt die Erklärung - oder None und den Satz, warum nicht."""
    name = _zeile(form.get("name"), NAME_HOECHSTENS)
    if not name:
        return None, SATZ_NAME
    nummer = pruefe_nummer((form.get("nummer") or "").strip().upper())
    if nummer is None:
        return None, SATZ_NUMMER
    mail = pruefe_mail(form.get("mail") or "")
    if mail is None:
        return None, SATZ_MAIL
    if art == WIDERRUF:
        return Erklaerung(art=art, nummer=nummer, name=name, mail=mail), ""
    weise = form.get("weise") or ""
    if weise not in WEISEN:
        return None, SATZ_WEISE
    grund = _zeile(form.get("grund"), GRUND_HOECHSTENS)
    if weise == "ausserordentlich" and not grund:
        return None, SATZ_GRUND
    zum = (form.get("zum") or "").strip()
    if zum:
        try:
            if not MUSTER_TAG.fullmatch(zum):
                raise ValueError(zum)
            date.fromisoformat(zum)
        except ValueError:
            return None, SATZ_TAG
    return Erklaerung(art=art, nummer=nummer, name=name, mail=mail, weise=weise, grund=grund,
                      zum=zum), ""


def gib_ab(quelle: Quelle, bremse: Bremse, adresse: str, erklaerung: Erklaerung,
           jetzt: datetime) -> Ergebnis:
    """Legt die Erklärung an. Datenbankfehler gehen als DatenFehler an den Aufrufer."""
    if bremse.versuch(adresse) is not None:
        return Ergebnis(Ausgang.GESPERRT, satz=SATZ_GESPERRT.replace(
            "{minuten}", str(wartezeit_minuten(bremse.fenster))))
    fehlschlag = False
    werte: dict[str, Any] = {
        "art": erklaerung.art, "weise": erklaerung.weise, "grund": erklaerung.grund,
        "zum": erklaerung.zum, "name": erklaerung.name, "mail": erklaerung.mail,
        "jetzt": fuer_datenbank(jetzt), "nummer": erklaerung.nummer,
        "jede_art": 1 if erklaerung.art == WIDERRUF else 0}
    try:
        try:
            angelegt = quelle.schreibe_eigen(EIGEN_ERKLAERUNG_ANLEGEN, werte)
        except Doppelt:
            zeilen = quelle.frage_eigen(EIGEN_ERKLAERT_AM, {
                "nummer": erklaerung.nummer, "art": erklaerung.art}, grenze=1)
            return Ergebnis(Ausgang.SCHON_DA,
                            am=zeilen[0]["eingegangen_am"] if zeilen else None)
        if angelegt != 1:
            fehlschlag = True
            return Ergebnis(Ausgang.UNBEKANNT, satz=SATZ_UNBEKANNT)
        return Ergebnis(Ausgang.EINGEGANGEN, am=jetzt)
    finally:
        bremse.fertig(adresse, fehlschlag)


def raeume_verwaiste_auf(quelle: Quelle) -> int:
    """Erklärungen, deren Bestellung gelöscht ist. Ruft der Takt (``aufraeumen.py``)."""
    return quelle.schreibe_eigen(EIGEN_VERWAISTE_ERKLAERUNGEN_LOESCHEN)
