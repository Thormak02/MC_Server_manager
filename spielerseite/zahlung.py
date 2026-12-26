"""Bezahlen über PayPal Checkout: der Zahlwunsch der Seite und die Antwort des Managers.

DIE SEITE SPRICHT NIE MIT PAYPAL. Sie hat keinen HTTP-Client und keine Zugangsdaten. Klickt der
Käufer auf "Mit PayPal bezahlen", schreibt sie eine Zeile in ``zahlwuensche`` (Schreiber: die
Seite). Der Manager legt die Zahlung bei PayPal an und antwortet in ``zahlungen`` (Schreiber: der
Manager) mit dem Link oder mit einem Zustand. Betrag und Leistung nimmt er dabei aus SEINEM Beleg
und hält sie gegen das Sortiment - nichts davon kommt aus dem Zahlwunsch.

KEINE BESTELLNUMMER IN DER ADRESSE: Mit ihr lässt sich ein Kauf ohne Anmeldung widerrufen. Der Weg
zurück von PayPal trägt darum ``vorgang``, ein Zufallszeichen je Bestellung, und auch das zeigt
nur dem Konto etwas, dem die Bestellung gehört.

OB CHECKOUT GILT, sagen zwei Dinge zusammen (``gilt``): der Schalter des Managers (``zahlweg``)
und die Fassung der AGB, unter der bestellt wurde. Die Fassungen in ``FASSUNGEN_NUR_LINK`` kennen
nur den PayPal-Link und die Prüfung von Hand - eine Bestellung unter ihnen bleibt dabei. Dieselbe
Liste steht im Manager (``paypal_service``); eine Probe hält beide gleich.

DIE WARTESEITE KOMMT OHNE SKRIPT AUS (meta refresh). Weitergeleitet wird aus der Seite heraus und
nie mit 303: ``form-action 'self'`` gilt im Browser auch für Umleitungen nach einem Formular. Und
nur kurz nach dem Klick (``WEITER_BIS``) - wer später mit "Zurück" von PayPal kommt, landete sonst
sofort wieder dort.
"""
from __future__ import annotations

import re
import secrets
from datetime import datetime, timedelta
from typing import Any, Mapping

from spielerseite.datenbank import Doppelt, Quelle
from spielerseite.shop import Kaeufer, _meine
from spielerseite.uhr import Uhr, als_utc, fuer_datenbank

FASSUNGEN_NUR_LINK = frozenset({"2026-11-30", "2026-12-04", "2026-12-24"})

# Ein zweiter Klick in dieser Zeit ist derselbe Wunsch.
WUNSCH_ABSTAND = timedelta(seconds=10)
# So lange nach dem Klick leitet die Seite von selbst weiter.
WEITER_BIS = timedelta(seconds=40)
# So lange wartet sie auf den Manager bzw. nach der Rückkehr auf die Zahlung.
GEDULD = timedelta(seconds=60)
# So lange bleibt ein Zahlwunsch stehen (die Datenschutzerklärung nennt die Frist).
AUFBEWAHRUNG = timedelta(days=7)
NEU_LADEN = 2

MUSTER_VORGANG = re.compile(r"[0-9a-f]{32}")
# Nur PayPals eigene Bezahlseite. Dieselbe Prüfung macht der Manager vor dem Schreiben.
MUSTER_LINK = re.compile(r"https://www\.paypal\.com/checkoutnow\?token=[A-Z0-9]{8,36}")

EIGEN_ZAHLWEG = "SELECT an FROM zahlweg WHERE schluessel = 'shop'"

EIGEN_BESTELLUNG_ZU_ZAHLEN = (
    "SELECT b.nummer, b.fassung, t.zustand FROM bestellungen b "
    "LEFT JOIN bestellstand t ON t.nummer = b.nummer "
    "LEFT JOIN bestell_angaben a ON a.nummer = b.nummer "
    "WHERE b.nummer = :nummer AND " + _meine("b", "a"))

EIGEN_WUNSCH_ANLEGEN = (
    "INSERT INTO zahlwuensche (nummer, vorgang, rueckweg, angefragt_am, rueckkehr_am) "
    "VALUES (:nummer, :vorgang, :rueckweg, :jetzt, NULL)")
EIGEN_WUNSCH_VORGANG = "SELECT vorgang FROM zahlwuensche WHERE nummer = :nummer"
EIGEN_WUNSCH_ERNEUERN = (
    "UPDATE zahlwuensche SET angefragt_am = :jetzt, rueckkehr_am = NULL "
    "WHERE nummer = :nummer AND angefragt_am < :vorhin")

EIGEN_VORGANG = (
    "SELECT w.nummer, w.angefragt_am, w.rueckkehr_am, z.zustand AS antwort, z.wunsch_am, "
    "z.link, b.name, b.preis_cent, t.zustand "
    "FROM zahlwuensche w JOIN bestellungen b ON b.nummer = w.nummer "
    "LEFT JOIN zahlungen z ON z.nummer = w.nummer "
    "LEFT JOIN bestellstand t ON t.nummer = w.nummer "
    "LEFT JOIN bestell_angaben a ON a.nummer = w.nummer "
    "WHERE w.vorgang = :vorgang AND " + _meine("b", "a"))

# Nur einmal je Wunsch: Neuladen der Rückkehrseite fragt PayPal nicht noch einmal.
EIGEN_RUECKKEHR = ("UPDATE zahlwuensche SET rueckkehr_am = :jetzt "
                   "WHERE vorgang = :vorgang AND rueckkehr_am IS NULL")

EIGEN_ALTE_WUENSCHE = ("DELETE FROM zahlwuensche WHERE angefragt_am < :grenze "
                       "OR nummer NOT IN (SELECT nummer FROM bestellungen)")

# Was der Käufer liest. knopf: Darf er es noch einmal versuchen?
ANSICHTEN: dict[str, dict[str, Any]] = {
    "wartet": dict(titel="PayPal wird vorbereitet", neu_laden=NEU_LADEN,
                   satz="Einen Moment, gleich geht es weiter zu PayPal."),
    "weiter": dict(titel="Weiter zu PayPal",
                   satz="Betrag und Bestellnummer sind bei PayPal schon eingetragen. Nach der "
                        "Zahlung kommst du hierher zurück."),
    "prueft": dict(titel="Wir prüfen deine Zahlung", neu_laden=NEU_LADEN,
                   satz="Das dauert meist nur ein paar Sekunden."),
    "bezahlt": dict(titel="Zahlung angekommen",
                    satz="Danke! Du bekommst gleich die Vertragsbestätigung per Mail, danach "
                         "schalten wir frei. Überprüfe auch deinen Spam-Ordner."),
    "pruefung": dict(titel="PayPal prüft die Zahlung noch",
                     satz="Du musst nichts tun und bitte nicht noch einmal bezahlen. Sobald "
                          "PayPal sie freigibt, geht es von selbst weiter."),
    "offen": dict(titel="Noch nicht bezahlt", knopf=True,
                  satz="Bei uns ist keine Zahlung angekommen. Hast du sie bei PayPal bestätigt, "
                       "warte kurz und lade diese Seite neu. Sonst kannst du es noch einmal "
                       "versuchen."),
    "abgelehnt": dict(titel="PayPal hat die Zahlung abgelehnt", knopf=True,
                      satz="Es wurde nichts abgebucht. Versuch es noch einmal, bei PayPal "
                           "kannst du eine andere Zahlungsart wählen."),
    "abgelaufen": dict(titel="Die Zahlung ist abgelaufen", knopf=True,
                       satz="Es wurde nichts abgebucht. Deine Bestellung ist noch da."),
    "gesperrt": dict(titel="Wir sehen uns die Bestellung erst an",
                     satz="Bitte bezahle noch nicht. Der Betreiber ist benachrichtigt und "
                          "meldet sich, falls etwas fehlt."),
    "klaerung": dict(titel="Wir sehen uns deine Zahlung an",
                     satz="Bitte nicht noch einmal bezahlen. Der Betreiber ist benachrichtigt "
                          "und meldet sich bei dir."),
    "stoerung": dict(titel="PayPal ist gerade nicht erreichbar", knopf=True,
                     satz="Deine Bestellung ist gespeichert. Hast du die Zahlung bei PayPal "
                          "schon bestätigt, zahle bitte nicht noch einmal, wir prüfen sie von "
                          "selbst. Sonst versuch es in ein paar Minuten wieder."),
    "storniert": dict(titel="Diese Bestellung ist storniert",
                      satz="Bitte zahle dafür nichts mehr."),
}


def kennt_checkout(fassung: Any) -> bool:
    """Beschreiben die AGB dieser Fassung die Zahlung über PayPal Checkout?"""
    return bool(fassung) and str(fassung) not in FASSUNGEN_NUR_LINK


def lies_an(leser: Any) -> bool:
    """Hat der Manager Checkout eingeschaltet? Ohne Zeile: nein."""
    zeilen = leser.frage_eigen(EIGEN_ZAHLWEG, grenze=1)
    return bool(zeilen) and int(zeilen[0].get("an") or 0) == 1


def gilt(an: bool, fassung: Any) -> bool:
    return an and kennt_checkout(fassung)


def wuensche(quelle: Quelle, *, kaeufer: Kaeufer, nummer: str, herkunft: str,
             jetzt: datetime) -> str | None:
    """Der Zahlwunsch zu MEINER unbezahlten Bestellung. Gibt den Vorgang - oder None, wenn es sie
    nicht gibt, sie nicht mir gehört oder nichts mehr zu zahlen ist."""
    zeilen = quelle.frage_eigen(EIGEN_BESTELLUNG_ZU_ZAHLEN, {
        "nummer": nummer, "ich": kaeufer.spieler, "konto": kaeufer.konto}, grenze=1)
    if not zeilen or str(zeilen[0].get("zustand") or "") not in ("", "eingegangen"):
        return None
    if not kennt_checkout(zeilen[0].get("fassung")):
        return None
    zeit = fuer_datenbank(jetzt)
    if not quelle.frage_eigen(EIGEN_WUNSCH_VORGANG, {"nummer": nummer}, grenze=1):
        vorgang = secrets.token_hex(16)
        try:
            quelle.schreibe_eigen(EIGEN_WUNSCH_ANLEGEN, {
                "nummer": nummer, "vorgang": vorgang, "jetzt": zeit,
                "rueckweg": herkunft + "/shop/zahlung?v=" + vorgang})
            return vorgang
        except Doppelt:
            pass  # zwei Klicks im selben Moment
    quelle.schreibe_eigen(EIGEN_WUNSCH_ERNEUERN, {
        "nummer": nummer, "jetzt": zeit, "vorhin": zeit - WUNSCH_ABSTAND})
    zeilen = quelle.frage_eigen(EIGEN_WUNSCH_VORGANG, {"nummer": nummer}, grenze=1)
    return str(zeilen[0]["vorgang"]) if zeilen else None


def lies_vorgang(quelle: Quelle, *, kaeufer: Kaeufer, vorgang: str) -> dict[str, Any] | None:
    """Der Stand eines Zahlvorgangs - nur, wenn die Bestellung mir gehört."""
    if MUSTER_VORGANG.fullmatch(vorgang or "") is None:
        return None
    zeilen = quelle.frage_eigen(EIGEN_VORGANG, {
        "vorgang": vorgang, "ich": kaeufer.spieler, "konto": kaeufer.konto}, grenze=1)
    return zeilen[0] if zeilen else None


def merke_rueckkehr(quelle: Quelle, vorgang: str, jetzt: datetime) -> None:
    quelle.schreibe_eigen(EIGEN_RUECKKEHR, {"vorgang": vorgang, "jetzt": fuer_datenbank(jetzt)})


def ansicht(zeile: Mapping[str, Any], jetzt: datetime) -> dict[str, Any]:
    """Was die Warteseite zeigt - aus Bestellstand, Wunsch und Antwort gerechnet."""
    art, link, sofort = _art(zeile, jetzt)
    return {"art": art, "link": link, "sofort": sofort, "neu_laden": 0, "knopf": False,
            **ANSICHTEN[art]}


def _art(zeile: Mapping[str, Any], jetzt: datetime) -> tuple[str, str, bool]:
    zustand = str(zeile.get("zustand") or "")
    antwort = str(zeile.get("antwort") or "")
    if zustand in ("bezahlt", "freigeschaltet") or (antwort == "bezahlt"
                                                    and zustand != "storniert"):
        return "bezahlt", "", False
    # Vor "storniert": Ging trotz Storno Geld ein, steht hier, dass sich jemand kümmert.
    if antwort in ("klaerung", "pruefung"):
        return antwort, "", False
    if zustand == "storniert":
        return "storniert", "", False
    angefragt = als_utc(zeile.get("angefragt_am"))
    zurueck = als_utc(zeile.get("rueckkehr_am"))
    beantwortet = (zeile.get("wunsch_am") is not None
                   and als_utc(zeile["wunsch_am"]) == angefragt)
    if not beantwortet:
        return ("wartet" if jetzt - angefragt < GEDULD else "stoerung"), "", False
    if antwort == "bereit":
        if zurueck is not None:
            return ("prueft" if jetzt - zurueck < GEDULD else "offen"), "", False
        link = str(zeile.get("link") or "")
        if MUSTER_LINK.fullmatch(link) is None:
            return "stoerung", "", False
        return "weiter", link, jetzt - angefragt < WEITER_BIS
    return (antwort if antwort in ANSICHTEN else "stoerung"), "", False


def raeume_auf(quelle: Quelle, uhr: Uhr) -> int:
    """Zahlwünsche nach ``AUFBEWAHRUNG`` und solche ohne Bestellung. Ruft der Takt."""
    return quelle.schreibe_eigen(EIGEN_ALTE_WUENSCHE, {
        "grenze": fuer_datenbank(uhr()) - AUFBEWAHRUNG})
