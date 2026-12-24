"""Das Konto: Mailadresse, Kennwort, bestätigte Geräte und das verknüpfte Minecraft-Konto.

- Ein Konto entsteht erst, wenn der Code aus der Mail eingegeben ist (``vorgaenge.py``) - so
  belegt niemand eine fremde Adresse.
- Ein Gerät ist bestätigt, solange sein Token (Cookie ``fm_geraet``) hier als Hash steht und
  jünger ist als ``FMS_GERAET_TAGE``; jede Anmeldung beginnt die Frist neu. Das Cookie gilt
  nur unter ``/anmelden`` - keine andere Seite bekommt es zu sehen.
- Zu jedem Minecraft-Konto gehört höchstens EIN Konto. Wer im Spiel einen frischen Code holt,
  hat bewiesen, dass es seines ist: Dann wechselt die Verknüpfung hierher, und das bisherige
  Konto erfährt es per Mail.
- Gelöscht wird das Konto mit allem, was nur ihm gehört. Bestellungen und Erklärungen bleiben
  - für sie gelten Aufbewahrungspflichten (``shop.py``).
"""
from __future__ import annotations

import secrets
from dataclasses import dataclass
from datetime import datetime, timedelta
from typing import Any, Callable

from spielerseite.datenbank import Quelle
from spielerseite.sitzung import MUSTER_TOKEN, neues_token, token_hash
from spielerseite.uhr import fuer_datenbank

COOKIE_GERAET = "fm_geraet"
COOKIE_PFAD = "/anmelden"
GERAETE_HOECHSTENS = 30

EIGEN_KONTO_ZUR_MAIL = ("SELECT k.konto, k.mail, k.spieler, p.kennwort FROM webkonten k "
                        "LEFT JOIN konto_kennwoerter p ON p.konto = k.konto WHERE k.mail = :mail")
EIGEN_KONTO = ("SELECT k.konto, k.mail, k.spieler, k.angelegt_am, k.verknuepft_am, p.kennwort "
               "FROM webkonten k LEFT JOIN konto_kennwoerter p ON p.konto = k.konto "
               "WHERE k.konto = :konto")
EIGEN_KONTO_ANLEGEN = ("INSERT INTO webkonten (konto, mail, spieler, angelegt_am, verknuepft_am) "
                       "VALUES (:konto, :mail, NULL, :jetzt, NULL)")
EIGEN_KENNWORT_AENDERN = ("UPDATE konto_kennwoerter SET kennwort = :kennwort, "
                          "geaendert_am = :jetzt WHERE konto = :konto")
EIGEN_KENNWORT_ANLEGEN = ("INSERT INTO konto_kennwoerter (konto, kennwort, geaendert_am) "
                          "VALUES (:konto, :kennwort, :jetzt)")

EIGEN_KONTO_DES_SPIELERS = "SELECT konto, mail FROM webkonten WHERE spieler = :spieler"
EIGEN_SPIELER_FREIGEBEN = ("UPDATE webkonten SET spieler = NULL, verknuepft_am = NULL "
                           "WHERE spieler = :spieler AND konto <> :konto")
EIGEN_SPIELER_SETZEN = ("UPDATE webkonten SET spieler = :spieler, verknuepft_am = :jetzt "
                        "WHERE konto = :konto")
EIGEN_VERKNUEPFUNG_LOESEN = ("UPDATE webkonten SET spieler = NULL, verknuepft_am = NULL "
                             "WHERE konto = :konto")

EIGEN_GERAET_PRUEFEN = ("SELECT geraet FROM konto_geraete WHERE token_hash = :h "
                        "AND konto = :konto AND zuletzt_am >= :grenze")
EIGEN_GERAET_TOKEN_WECHSELN = "UPDATE konto_geraete SET token_hash = :neu WHERE token_hash = :h"
EIGEN_GERAET_ANLEGEN = ("INSERT INTO konto_geraete (geraet, token_hash, konto, bezeichnung, "
                        "angelegt_am, zuletzt_am) "
                        "VALUES (:geraet, :h, :konto, :bezeichnung, :jetzt, :jetzt)")
EIGEN_GERAET_BERUEHREN = "UPDATE konto_geraete SET zuletzt_am = :jetzt WHERE geraet = :geraet"
EIGEN_GERAETE = ("SELECT geraet, bezeichnung, angelegt_am, zuletzt_am FROM konto_geraete "
                 "WHERE konto = :konto ORDER BY zuletzt_am DESC, geraet LIMIT :grenze")
EIGEN_GERAET_LOESCHEN = "DELETE FROM konto_geraete WHERE konto = :konto AND geraet = :geraet"
EIGEN_GERAET_DOPPELT_LOESCHEN = "DELETE FROM konto_geraete WHERE konto = :konto AND token_hash = :h"
EIGEN_ANDERE_GERAETE_LOESCHEN = ("DELETE FROM konto_geraete WHERE konto = :konto "
                                 "AND geraet <> :geraet")
EIGEN_SITZUNGEN_DES_GERAETS = ("DELETE FROM konto_sitzungen WHERE konto = :konto "
                               "AND geraet = :geraet")
EIGEN_ANDERE_SITZUNGEN = "DELETE FROM konto_sitzungen WHERE konto = :konto AND token_hash <> :h"
EIGEN_GERAETE_AUFRAEUMEN = "DELETE FROM konto_geraete WHERE zuletzt_am < :grenze"

EIGEN_KONTO_LOESCHEN = "DELETE FROM webkonten WHERE konto = :konto"
EIGEN_KONTO_KENNWORT_LOESCHEN = "DELETE FROM konto_kennwoerter WHERE konto = :konto"
EIGEN_VERWAISTE_KENNWOERTER = ("DELETE FROM konto_kennwoerter "
                               "WHERE konto NOT IN (SELECT konto FROM webkonten)")
EIGEN_KONTO_GERAETE_LOESCHEN = "DELETE FROM konto_geraete WHERE konto = :konto"
EIGEN_KONTO_SITZUNGEN_LOESCHEN = "DELETE FROM konto_sitzungen WHERE konto = :konto"
EIGEN_KONTO_VORGAENGE_LOESCHEN = "DELETE FROM konto_vorgaenge WHERE mail = :mail"
EIGEN_KONTO_MAILS_LOESCHEN = "DELETE FROM mail_auftraege WHERE mail = :mail"


@dataclass(frozen=True)
class Konto:
    konto: str
    mail: str
    spieler: str | None
    kennwort: str | None
    angelegt_am: datetime | None = None
    verknuepft_am: datetime | None = None


def neue_kennung() -> str:
    return secrets.token_hex(16)


def _konto(zeilen: list[dict[str, Any]]) -> Konto | None:
    if not zeilen:
        return None
    z = zeilen[0]
    return Konto(konto=str(z["konto"]), mail=str(z["mail"]), spieler=z["spieler"] or None,
                 kennwort=z["kennwort"] or None, angelegt_am=z.get("angelegt_am"),
                 verknuepft_am=z.get("verknuepft_am"))


def zur_mail(quelle: Quelle, mail: str) -> Konto | None:
    return _konto(quelle.frage_eigen(EIGEN_KONTO_ZUR_MAIL, {"mail": mail}, grenze=1))


def lies(quelle: Quelle, konto: str) -> Konto | None:
    return _konto(quelle.frage_eigen(EIGEN_KONTO, {"konto": konto}, grenze=1))


def lege_an(quelle: Quelle, mail: str, kennwort: str, jetzt: datetime) -> str:
    """Ein neues Konto - ohne ``kennwort`` ein Gastkonto: Es meldet sich mit einem Code per Mail
    an, bis der Inhaber eines festlegt. ``Doppelt`` geht an den Aufrufer: Die Adresse hat inzwischen eines."""
    konto = neue_kennung()
    quelle.schreibe_eigen(EIGEN_KONTO_ANLEGEN,
                          {"konto": konto, "mail": mail, "jetzt": fuer_datenbank(jetzt)})
    if kennwort:
        setze_kennwort(quelle, konto, kennwort, jetzt)
    return konto


def setze_kennwort(quelle: Quelle, konto: str, kennwort: str, jetzt: datetime) -> None:
    """``kennwort`` ist der fertige Hash (``kennwort.hashe``)."""
    werte = {"konto": konto, "kennwort": kennwort, "jetzt": fuer_datenbank(jetzt)}
    if not quelle.schreibe_eigen(EIGEN_KENNWORT_AENDERN, werte):
        quelle.schreibe_eigen(EIGEN_KENNWORT_ANLEGEN, werte)


# --- Verknüpfung ------------------------------------------------------------------------------

def verknuepfe(quelle: Quelle, konto: str, spieler: str, jetzt: datetime,
               melde: Callable[[str], None]) -> None:
    """Hängt das Minecraft-Konto an DIESES Konto. Gehörte es einem anderen, erfährt
    ``melde(mail)`` es gleich nach dem Lösen - scheitert der Schritt danach, findet ein zweiter
    Versuch das bisherige Konto nicht mehr."""
    bisher = [z for z in quelle.frage_eigen(EIGEN_KONTO_DES_SPIELERS, {"spieler": spieler},
                                            grenze=1) if z["konto"] != konto]
    if bisher:
        quelle.schreibe_eigen(EIGEN_SPIELER_FREIGEBEN, {"spieler": spieler, "konto": konto})
        melde(str(bisher[0]["mail"]))
    quelle.schreibe_eigen(EIGEN_SPIELER_SETZEN, {"spieler": spieler, "konto": konto,
                                                 "jetzt": fuer_datenbank(jetzt)})


def loese_verknuepfung(quelle: Quelle, konto: str) -> None:
    quelle.schreibe_eigen(EIGEN_VERKNUEPFUNG_LOESEN, {"konto": konto})


# --- Geräte -----------------------------------------------------------------------------------

_SYSTEME = (("iPhone", "iPhone"), ("iPad", "iPad"), ("Android", "Android"),
            ("Windows", "Windows"), ("Mac OS X", "Mac"), ("CrOS", "Chromebook"),
            ("Linux", "Linux"))
_BROWSER = (("Edg", "Edge"), ("OPR/", "Opera"), ("SamsungBrowser", "Samsung-Browser"),
            ("Firefox/", "Firefox"), ("FxiOS", "Firefox"), ("CriOS", "Chrome"),
            ("Chrome/", "Chrome"), ("Safari/", "Safari"))


def bezeichnung(user_agent: str | None) -> str:
    """"Firefox auf Windows" - nur feste Wörter, nie der Text des Browsers selbst."""
    text = user_agent or ""
    browser = next((wort for teil, wort in _BROWSER if teil in text), "Browser")
    system = next((wort for teil, wort in _SYSTEME if teil in text), "")
    return browser + (" auf " + system if system else "")


def _token(token: str | None) -> str | None:
    return token if token and MUSTER_TOKEN.match(token) else None


def bekanntes_geraet(quelle: Quelle, token: str | None, konto: str, jetzt: datetime,
                     tage: int) -> str | None:
    """Die Gerätenummer, wenn dieser Browser für DIESES Konto bestätigt ist."""
    if _token(token) is None:
        return None
    zeilen = quelle.frage_eigen(EIGEN_GERAET_PRUEFEN, {
        "h": token_hash(token), "konto": konto,
        "grenze": fuer_datenbank(jetzt) - timedelta(days=tage)}, grenze=1)
    return str(zeilen[0]["geraet"]) if zeilen else None


def beruehre_geraet(quelle: Quelle, geraet: str, jetzt: datetime) -> None:
    quelle.schreibe_eigen(EIGEN_GERAET_BERUEHREN, {"geraet": geraet,
                                                   "jetzt": fuer_datenbank(jetzt)})


def bestaetige_geraet(quelle: Quelle, token: str | None, konto: str, name: str,
                      jetzt: datetime) -> tuple[str, str]:
    """Merkt diesen Browser für das Konto. Gibt (Gerätenummer, Token für das Cookie).

    Das Token ist IMMER neu: Eine Kopie des alten gälte sonst auch für dieses Konto. Weitere
    Konten im selben Browser wandern mit - sonst verlören sie ihre Bestätigung."""
    neu = neues_token()
    h = token_hash(neu)
    if _token(token) is not None:
        alt = token_hash(token)
        quelle.schreibe_eigen(EIGEN_GERAET_DOPPELT_LOESCHEN, {"konto": konto, "h": alt})
        quelle.schreibe_eigen(EIGEN_GERAET_TOKEN_WECHSELN, {"neu": h, "h": alt})
    geraet = neue_kennung()
    quelle.schreibe_eigen(EIGEN_GERAET_ANLEGEN, {
        "geraet": geraet, "h": h, "konto": konto, "bezeichnung": name[:60],
        "jetzt": fuer_datenbank(jetzt)})
    return geraet, neu


def geraete(quelle: Quelle, konto: str) -> list[dict[str, Any]]:
    return quelle.frage_eigen(EIGEN_GERAETE, {"konto": konto, "grenze": GERAETE_HOECHSTENS},
                              grenze=GERAETE_HOECHSTENS)


def melde_geraet_ab(quelle: Quelle, konto: str, geraet: str) -> None:
    """Das Gerät braucht wieder einen Code, und seine Sitzungen enden. Zuerst das Gerät:
    Bricht es danach ab, kommt es ohne Code nicht mehr hinein."""
    werte = {"konto": konto, "geraet": geraet}
    quelle.schreibe_eigen(EIGEN_GERAET_LOESCHEN, werte)
    quelle.schreibe_eigen(EIGEN_SITZUNGEN_DES_GERAETS, werte)


def melde_andere_ab(quelle: Quelle, konto: str, geraet: str, token: str) -> None:
    """Jedes andere Gerät und jede andere Sitzung - nach einem neuen Kennwort und auf Wunsch."""
    quelle.schreibe_eigen(EIGEN_ANDERE_GERAETE_LOESCHEN, {"konto": konto, "geraet": geraet})
    quelle.schreibe_eigen(EIGEN_ANDERE_SITZUNGEN, {"konto": konto, "h": token_hash(token)})


def melde_alle_ab(quelle: Quelle, konto: str) -> None:
    quelle.schreibe_eigen(EIGEN_KONTO_GERAETE_LOESCHEN, {"konto": konto})
    quelle.schreibe_eigen(EIGEN_KONTO_SITZUNGEN_LOESCHEN, {"konto": konto})


def raeume_verwaiste_kennwoerter_auf(quelle: Quelle) -> int:
    """Bricht das Löschen eines Kontos vor seinem Passwort ab, nimmt der Takt es mit. Eine
    Registrierung stört das nicht: Dort entsteht das Konto zuerst."""
    return quelle.schreibe_eigen(EIGEN_VERWAISTE_KENNWOERTER, {})


def raeume_geraete_auf(quelle: Quelle, jetzt: datetime, tage: int) -> int:
    return quelle.schreibe_eigen(EIGEN_GERAETE_AUFRAEUMEN, {
        "grenze": fuer_datenbank(jetzt) - timedelta(days=tage)})


# --- Löschen ----------------------------------------------------------------------------------

def loesche(quelle: Quelle, konto: str, mail: str) -> None:
    """Das Konto und alles, was nur ihm gehört. Die Zeile in ``webkonten`` und die Sitzungen
    kommen zuletzt: Bricht es vorher ab, ist der Inhaber noch angemeldet und kann es
    wiederholen."""
    quelle.schreibe_eigen(EIGEN_KONTO_VORGAENGE_LOESCHEN, {"mail": mail})
    quelle.schreibe_eigen(EIGEN_KONTO_MAILS_LOESCHEN, {"mail": mail})
    quelle.schreibe_eigen(EIGEN_KONTO_GERAETE_LOESCHEN, {"konto": konto})
    quelle.schreibe_eigen(EIGEN_KONTO_LOESCHEN, {"konto": konto})
    quelle.schreibe_eigen(EIGEN_KONTO_KENNWORT_LOESCHEN, {"konto": konto})
    quelle.schreibe_eigen(EIGEN_KONTO_SITZUNGEN_LOESCHEN, {"konto": konto})
