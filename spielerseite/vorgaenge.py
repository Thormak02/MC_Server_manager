"""Codes per Mail: Adresse bestätigen, neues Gerät, neues Kennwort.

Die Seite verschickt selbst nichts. Sie legt einen Auftrag in ``mail_auftraege`` (nur Art,
Adresse und Code), der Manager sendet ihn und vermerkt das Ergebnis in ``mail_stand``.

EIN CODE GILT NUR IN DEM BROWSER, DER IHN ANGEFORDERT HAT: Im Cookie ``fm_vorgang`` liegt ein
Token, in der Tabelle nur sein Hash, und der Hash des Codes hängt am Token. Wer die Tabelle
liest, kann die Million möglicher Codes darum nicht durchprobieren.

WIE OFT GERATEN WERDEN KANN: ``FMS_CODE_VERSUCHE`` je Vorgang - gezählt VOR dem Vergleich und
im selben Satz begrenzt, gleichzeitige Anfragen kommen also nicht daran vorbei -, dazu
höchstens ``FMS_CODES_JE_MAIL_STUNDE`` und ``..._TAG`` Vorgänge je Adresse und Zweck.

NIEMAND ERFÄHRT, WELCHE ADRESSEN EIN KONTO HABEN: Registrieren, Gast und "Passwort vergessen" legen
IMMER einen Vorgang an und antworten gleich. Passt die Adresse nicht zum Wunsch, trägt er einen
Code, den es nicht gibt (``wirksam=False``).
"""
from __future__ import annotations

import hashlib
import hmac
import logging
import re
import secrets
import threading
from dataclasses import dataclass
from datetime import datetime, timedelta
from enum import Enum

from starlette.responses import Response

from spielerseite.datenbank import Quelle
from spielerseite.einstellungen import Einstellungen
from spielerseite.konten import COOKIE_PFAD, neue_kennung
from spielerseite.sitzung import MUSTER_TOKEN, neues_token, token_hash
from spielerseite.uhr import fuer_datenbank
from spielerseite.ziel import sicher

log = logging.getLogger("spielerseite.vorgaenge")

COOKIE_VORGANG = "fm_vorgang"
MUSTER_CODE = re.compile(r"[0-9]{6}")
_WEG = re.compile(r"[\s-]+")

REGISTRIEREN = "registrieren"
GERAET = "geraet"
KENNWORT = "kennwort"
GAST = "gast"

# Die Arten eines Mailauftrags - der Manager kennt genau diese (seitenmail_service.ARTEN).
MAIL_REGISTRIEREN = "registrieren"
MAIL_VORHANDEN = "konto_vorhanden"
MAIL_GERAET = "geraet"
MAIL_GAST = "gast"
MAIL_KENNWORT = "kennwort"
MAIL_KENNWORT_GEAENDERT = "kennwort_geaendert"
MAIL_VERKNUEPFUNG_WEG = "verknuepfung_weg"

# Kein Text beim Manager, und schon abgelaufen: geht nie hinaus (siehe beginne).
OHNE_MAIL = "keine"

# Über diese Zeit zählen die Grenzen je Adresse; so lange bleibt ein Vorgang gespeichert.
AUFBEWAHREN = timedelta(days=1)
# So lange versucht der Manager eine Nachricht ohne Code.
NACHRICHT_GILT = timedelta(days=1)

SATZ_ZU_VIELE = ("Für diese Mailadresse wurden gerade viele Codes angefordert – versuch es "
                 "später noch einmal.")
SATZ_ALLE = "Gerade werden sehr viele Codes angefordert – versuch es in einer Stunde noch einmal."
SATZ_CODE_FORM = "Der Code hat sechs Ziffern – er steht in der Mail."
SATZ_CODE_FALSCH = "Dieser Code stimmt nicht. Nimm den aus der neuesten Mail."
SATZ_CODE_ENDE = ("Dieser Code gilt nicht mehr – lass dir einen neuen schicken.")

EIGEN_CODES_ZAEHLEN = ("SELECT COUNT(*) AS anzahl FROM konto_vorgaenge "
                       "WHERE zaehlt_fuer = :mail "
                       "AND zweck = :zweck AND angelegt_am > :seit")
EIGEN_CODES_ALLE_ZAEHLEN = ("SELECT COUNT(*) AS anzahl FROM konto_vorgaenge "
                            "WHERE zweck = :zweck AND auftrag <> '' AND angelegt_am > :seit")
EIGEN_VORGANG_ANLEGEN = (
    "INSERT INTO konto_vorgaenge (vorgang, zweck, mail, zaehlt_fuer, konto, kennwort, code_hash, "
    "versuche, offen, weiter, auftrag, angelegt_am, gueltig_bis) VALUES (:vorgang, :zweck, :mail, "
    ":zaehlt_fuer, :konto, :kennwort, :code_hash, 0, 1, :weiter, :auftrag, :jetzt, :gueltig_bis)")
EIGEN_VORGANG_HOLEN = ("SELECT vorgang, zweck, mail, konto, kennwort, versuche, offen, weiter, "
                       "auftrag, gueltig_bis FROM konto_vorgaenge WHERE vorgang = :vorgang")
EIGEN_VERSUCH_ZAEHLEN = ("UPDATE konto_vorgaenge SET versuche = versuche + 1 "
                         "WHERE vorgang = :vorgang AND offen = 1 AND versuche < :hoechstens "
                         "AND gueltig_bis >= :jetzt")
EIGEN_VORGANG_EINLOESEN = ("UPDATE konto_vorgaenge SET offen = 0, kennwort = '' "
                           "WHERE vorgang = :vorgang AND offen = 1 AND code_hash = :code_hash")
EIGEN_VORGANG_SCHLIESSEN = ("UPDATE konto_vorgaenge SET offen = 0, kennwort = '' "
                            "WHERE vorgang = :vorgang AND offen = 1")
EIGEN_VORGAENGE_DES_KONTOS_SCHLIESSEN = (
    "UPDATE konto_vorgaenge SET offen = 0, kennwort = '' WHERE konto = :konto AND offen = 1")
EIGEN_VORGAENGE_ABLAUFEN = ("UPDATE konto_vorgaenge SET offen = 0, kennwort = '' "
                            "WHERE offen = 1 AND gueltig_bis < :jetzt")
EIGEN_VORGAENGE_LOESCHEN = "DELETE FROM konto_vorgaenge WHERE angelegt_am < :grenze"

EIGEN_MAIL_EINREIHEN = ("INSERT INTO mail_auftraege (auftrag, art, mail, code, angelegt_am, "
                        "gueltig_bis) VALUES (:auftrag, :art, :mail, :code, :jetzt, :gueltig_bis)")
EIGEN_MAIL_STAND = "SELECT zustand FROM mail_stand WHERE auftrag = :auftrag"
EIGEN_MAILS_LOESCHEN = "DELETE FROM mail_auftraege WHERE gueltig_bis < :jetzt"


@dataclass(frozen=True)
class Vorgang:
    vorgang: str
    zweck: str
    mail: str
    konto: str
    kennwort: str
    weiter: str
    auftrag: str
    laeuft: bool


class Ausgang(Enum):
    RICHTIG = "richtig"
    FORM = "form"
    FALSCH = "falsch"
    ENDE = "ende"


def code_hash(token: str, code: str) -> str:
    return hmac.new(token.encode("ascii"), code.encode("ascii"), hashlib.sha256).hexdigest()


# Zählen und Anlegen gehören zusammen: Ohne das Schloss kämen gleichzeitige Anfragen alle durch
# die Zählung, bevor die erste angelegt ist. Die Seite läuft in EINEM Prozess.
ANFORDERN = threading.Lock()


def zaehlt_fuer(mail: str) -> str:
    """Die Adresse ohne ``+zusatz`` - nur zum Zählen, nie zum Senden oder Anmelden."""
    vorne, at, hinten = mail.partition(chr(64))
    return (vorne.partition("+")[0] or vorne) + at + hinten


def darf_senden(quelle: Quelle, e: Einstellungen, mail: str, zweck: str,
                jetzt: datetime) -> str:
    """"" oder der Satz, warum gerade kein Code mehr geht. Gezählt werden VORGÄNGE, nicht
    Mails: Die Grenze greift bei einer Adresse ohne Konto genauso. Je Zweck getrennt. Die
    Grenze für ALLE schützt das Postfach und zählt darum nur, was wirklich eine Mail auslöst;
    der Code für ein neues Gerät (er setzt das richtige Kennwort voraus) ist davon ausgenommen
    - sonst hielte ein Fremder den Inhaber von der Anmeldung ab."""
    wann = fuer_datenbank(jetzt)
    stunde, tag = wann - timedelta(hours=1), wann - AUFBEWAHREN
    for seit, grenze in ((stunde, e.codes_je_mail_stunde), (tag, e.codes_je_mail_tag)):
        [zeile] = quelle.frage_eigen(EIGEN_CODES_ZAEHLEN, {"mail": zaehlt_fuer(mail),
                                                           "zweck": zweck,
                                                           "seit": seit}, grenze=1)
        if int(zeile["anzahl"]) >= grenze:
            return SATZ_ZU_VIELE
    if zweck == GERAET:
        return ""
    [zeile] = quelle.frage_eigen(EIGEN_CODES_ALLE_ZAEHLEN, {"zweck": zweck, "seit": stunde},
                                 grenze=1)
    if int(zeile["anzahl"]) >= e.codes_gesamt_stunde:
        log.warning("Codes per Mail: Grenze fuer alle erreicht (%d je Stunde)",
                    e.codes_gesamt_stunde)
        return SATZ_ALLE
    return ""


def reihe_mail_ein(quelle: Quelle, art: str, mail: str, jetzt: datetime, *, code: str = "",
                   gilt: timedelta = NACHRICHT_GILT) -> str:
    auftrag = neue_kennung()
    wann = fuer_datenbank(jetzt)
    quelle.schreibe_eigen(EIGEN_MAIL_EINREIHEN, {
        "auftrag": auftrag, "art": art, "mail": mail, "code": code, "jetzt": wann,
        "gueltig_bis": wann + gilt})
    return auftrag


def beginne(quelle: Quelle, e: Einstellungen, *, zweck: str, mail: str, jetzt: datetime,
            art: str | None, konto: str = "", kennwort: str = "", weiter: str = "",
            wirksam: bool = True) -> str:
    """Legt den Vorgang an und reiht die Mail ein. Gibt das Token für das Cookie. Bei
    ``art=None`` geht keine Mail hinaus: Der Auftrag ist dann schon abgelaufen, wenn er
    entsteht - geschrieben wird er trotzdem, damit die Antwort gleich lange dauert.
    Erst der Vorgang, dann die Mail - ein Code ohne Vorgang nützte niemandem."""
    token = neues_token()
    code = f"{secrets.randbelow(10 ** 6):06d}"
    gilt = timedelta(minutes=e.code_minuten)
    wann = fuer_datenbank(jetzt)
    auftrag = neue_kennung()
    quelle.schreibe_eigen(EIGEN_VORGANG_ANLEGEN, {
        "vorgang": token_hash(token), "zweck": zweck, "mail": mail, "konto": konto,
        "zaehlt_fuer": zaehlt_fuer(mail), "kennwort": kennwort, "weiter": sicher(weiter),
        "auftrag": auftrag if art is not None else "", "jetzt": wann,
        "code_hash": code_hash(token, code) if wirksam else secrets.token_hex(32),
        "gueltig_bis": wann + gilt})
    quelle.schreibe_eigen(EIGEN_MAIL_EINREIHEN, {
        "auftrag": auftrag, "art": art or OHNE_MAIL, "mail": mail,
        "code": code if wirksam else "", "jetzt": wann,
        "gueltig_bis": wann + gilt if art is not None else wann - timedelta(seconds=1)})
    return token


def hole(quelle: Quelle, token: str | None, jetzt: datetime, versuche: int) -> Vorgang | None:
    """Der Vorgang zu diesem Cookie - auch ein abgelaufener (``laeuft`` ist dann False)."""
    if not token or not MUSTER_TOKEN.match(token):
        return None
    zeilen = quelle.frage_eigen(EIGEN_VORGANG_HOLEN, {"vorgang": token_hash(token)}, grenze=1)
    if not zeilen:
        return None
    z = zeilen[0]
    return Vorgang(vorgang=str(z["vorgang"]), zweck=str(z["zweck"]), mail=str(z["mail"]),
                   konto=str(z["konto"]), kennwort=str(z["kennwort"]),
                   weiter=sicher(z["weiter"]), auftrag=str(z["auftrag"]),
                   laeuft=bool(z["offen"]) and int(z["versuche"]) < versuche
                   and z["gueltig_bis"] >= jetzt)


def loese_ein(quelle: Quelle, token: str, eingabe: str, jetzt: datetime,
              versuche: int) -> Ausgang:
    """Prüft den Code. Ein richtiger gilt genau einmal."""
    code = _WEG.sub("", eingabe or "")
    if not MUSTER_CODE.fullmatch(code):
        return Ausgang.FORM
    vorgang = token_hash(token)
    if not quelle.schreibe_eigen(EIGEN_VERSUCH_ZAEHLEN, {
            "vorgang": vorgang, "hoechstens": versuche, "jetzt": fuer_datenbank(jetzt)}):
        return Ausgang.ENDE
    if quelle.schreibe_eigen(EIGEN_VORGANG_EINLOESEN,
                             {"vorgang": vorgang, "code_hash": code_hash(token, code)}):
        return Ausgang.RICHTIG
    return Ausgang.FALSCH


def schliesse(quelle: Quelle, token: str) -> None:
    """Der alte Code gilt nicht mehr - vor einem neuen."""
    quelle.schreibe_eigen(EIGEN_VORGANG_SCHLIESSEN, {"vorgang": token_hash(token)})


def schliesse_alle(quelle: Quelle, konto: str) -> None:
    """Vor einem neuen Kennwort: Was mit dem alten begonnen wurde, endet hier."""
    quelle.schreibe_eigen(EIGEN_VORGAENGE_DES_KONTOS_SCHLIESSEN, {"konto": konto})


def mail_gescheitert(quelle: Quelle, auftrag: str) -> bool:
    zeilen = quelle.frage_eigen(EIGEN_MAIL_STAND, {"auftrag": auftrag}, grenze=1)
    return bool(zeilen) and zeilen[0]["zustand"] == "gescheitert"


def raeume_auf(quelle: Quelle, jetzt: datetime) -> None:
    """Im kurzen Takt: Abgelaufene Vorgänge verlieren ihr Kennwort, abgelaufene Aufträge (mit
    dem Code im Klartext) gehen ganz, Vorgänge nach ``AUFBEWAHREN``."""
    wann = fuer_datenbank(jetzt)
    quelle.schreibe_eigen(EIGEN_MAILS_LOESCHEN, {"jetzt": wann})
    quelle.schreibe_eigen(EIGEN_VORGAENGE_ABLAUFEN, {"jetzt": wann})
    quelle.schreibe_eigen(EIGEN_VORGAENGE_LOESCHEN, {"grenze": wann - AUFBEWAHREN})


# --- Cookies ----------------------------------------------------------------------------------

def setze_cookie(antwort: Response, name: str, token: str, dauer: timedelta, *,
                 sicher_: bool) -> None:
    antwort.set_cookie(name, token, max_age=int(dauer.total_seconds()), path=COOKIE_PFAD,
                       secure=sicher_, httponly=True, samesite="lax")


def loesche_cookie(antwort: Response, name: str, *, sicher_: bool) -> None:
    antwort.delete_cookie(name, path=COOKIE_PFAD, secure=sicher_, httponly=True, samesite="lax")
