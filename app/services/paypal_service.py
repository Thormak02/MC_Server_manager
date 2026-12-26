"""PayPal Checkout (Orders v2): Zugang, Schalter und die drei Aufrufe, die der Shop braucht.

Der Kaeufer bezahlt auf PayPals eigener Seite; PayPal-Skripte laufen auf der Spielerseite nicht,
und die Zugangsdaten verlassen den Manager nicht. Den Ablauf haelt ``zahlung_takt_service``.

KEIN WEBHOOK: Dafuer muesste der Manager aus dem Netz erreichbar sein. Er fragt stattdessen nach.

NUR DER ECHTE BETRIEB, kein Schalter fuer PayPals Sandkasten: Ein dort bezahlter Kauf schaltete
echte Leistung frei. "Zugang pruefen" legt eine Zahlung ueber 1 EUR an, die niemand bestaetigt -
das kostet nichts und zeigt, dass Zugangsdaten und Konto taugen.

``ungewiss`` an einem Fehler heisst: Der Aufruf kann bei PayPal angekommen sein (Zeit um, 5xx).
Wer einzieht, fragt dann ERST nach dem Stand und wiederholt nicht auf Verdacht.
"""
from __future__ import annotations

import base64
import json
import re
import threading
import urllib.error
import urllib.request
from datetime import datetime, timedelta, timezone
from typing import Any

from sqlalchemy import select
from sqlalchemy.orm import Session

from app.models.app_setting import AppSetting
from app.services import ai_secret_service

BASIS = "https://api-m.paypal.com"
FRIST = 10
ANTWORT_HOECHSTENS = 1_000_000
PRAEFIX = "paypal."
MARKE = "Die Freimarken"

# Fassungen der AGB, die nur den PayPal-Link und die Pruefung von Hand kennen. Dieselbe Liste
# steht in spielerseite/zahlung.py; tests/test_paypal_checkout.py haelt beide gleich.
FASSUNGEN_NUR_LINK = frozenset({"2026-11-30", "2026-12-04", "2026-12-24"})

MUSTER_ZUGANG = re.compile(r"^[A-Za-z0-9_-]{20,200}$")
MUSTER_ID = re.compile(r"^[A-Z0-9]{8,36}$")
MUSTER_LINK = re.compile(r"^https://www\.paypal\.com/checkoutnow\?token=[A-Z0-9]{8,36}$")
MUSTER_RUECKWEG = re.compile(
    r"^https://[A-Za-z0-9.-]{1,120}(?::\d{1,5})?/shop/zahlung\?v=[0-9a-f]{32}$")

_SCHLOSS = threading.Lock()
_TOKEN: dict[str, Any] = {"fuer": "", "wert": "", "bis": None}


class PayPalFehler(Exception):
    """Der Text geht an den Betreiber - deutsch, mit PayPals Kennung, ohne Geheimnis."""

    def __init__(self, satz: str, *, status: int = 0, kennung: str = "",
                 ungewiss: bool = False, zugang: bool = False) -> None:
        super().__init__(satz)
        self.zugang = zugang  # die Zugangsdaten selbst sind abgelehnt
        self.status = status
        self.kennung = kennung
        self.ungewiss = ungewiss


# ------------------------------------------------------------------ Einstellungen

def wert(db: Session, name: str) -> str:
    zeile = db.scalar(select(AppSetting).where(AppSetting.key == PRAEFIX + name))
    return str(zeile.value or "") if zeile is not None else ""


def schreib(db: Session, name: str, neu: str | None) -> None:
    from app.services.app_setting_service import _set_or_clear

    _set_or_clear(db, PRAEFIX + name, neu or None)


def eingerichtet(db: Session) -> bool:
    return bool(wert(db, "client_id") and wert(db, "geheimnis"))


def ist_an(db: Session) -> bool:
    return eingerichtet(db) and wert(db, "an") == "1"


def von_user_id(db: Session) -> int | None:
    """Der Super-Admin, der Checkout eingeschaltet hat - mit seinem Recht schaltet der Takt
    frei, so wie sonst mit dem des Bestaetigers."""
    kennung = wert(db, "von_user_id")
    return int(kennung) if kennung.isdigit() else None


def einstellungen(db: Session) -> dict[str, Any]:
    """Fuer die Shop-Seite. Das Geheimnis nur maskiert."""
    return {"client_id": wert(db, "client_id"), "maske": wert(db, "maske"),
            "eingerichtet": eingerichtet(db), "geprueft_am": wert(db, "geprueft_am"),
            "an": ist_an(db)}


def kennt_checkout(fassung: Any) -> bool:
    return bool(fassung) and str(fassung) not in FASSUNGEN_NUR_LINK


def gilt_fuer(db: Session, fassung: Any) -> bool:
    """Bezahlt man eine Bestellung unter dieser Fassung ueber Checkout?"""
    return ist_an(db) and kennt_checkout(fassung)


def setze_zugang(db: Session, client_id: str, geheimnis: str) -> None:
    """Zugangsdaten ablegen. Ein leeres Geheimnis laesst das alte stehen. Danach ist der
    Zugang ungeprueft und Checkout aus."""
    from app.services.meldung_service import maskiere

    client_id, geheimnis = client_id.strip(), geheimnis.strip()
    if not MUSTER_ZUGANG.match(client_id):
        raise PayPalFehler("Die Client-ID sieht nicht wie eine von PayPal aus. Kopiere sie "
                           "vollständig, ohne Leerzeichen.")
    if not geheimnis and (not wert(db, "geheimnis") or client_id != wert(db, "client_id")):
        raise PayPalFehler("Zu dieser Client-ID fehlt das Geheimnis (Secret).")
    if geheimnis and not MUSTER_ZUGANG.match(geheimnis):
        raise PayPalFehler("Das Geheimnis sieht nicht wie eines von PayPal aus. Kopiere es "
                           "vollständig, ohne Leerzeichen.")
    if geheimnis:
        try:
            verschluesselt = ai_secret_service.verschluessele(geheimnis)
        except ai_secret_service.GeheimnisFehler as fehler:
            raise PayPalFehler(str(fehler)) from fehler
        schreib(db, "geheimnis", verschluesselt)
        schreib(db, "maske", maskiere(geheimnis))
    schreib(db, "client_id", client_id)
    schreib(db, "geprueft_am", None)
    schreib(db, "an", None)
    vergiss_token()


def loesche_zugang(db: Session) -> None:
    for name in ("client_id", "geheimnis", "maske", "geprueft_am", "an", "von_user_id"):
        schreib(db, name, None)
    vergiss_token()


def schalte(db: Session, an: bool, user_id: int) -> None:
    if an and not (eingerichtet(db) and wert(db, "geprueft_am")):
        raise PayPalFehler("Prüfe zuerst den Zugang, danach lässt sich PayPal Checkout "
                           "einschalten.")
    if an:
        schreib(db, "von_user_id", str(int(user_id)))
    schreib(db, "an", "1" if an else None)


# ------------------------------------------------------------------------- HTTP

class _KeineUmleitung(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *_args, **_kwargs):
        return None


def _senden(methode: str, url: str, kopf: dict[str, str],
            rumpf: bytes | None) -> tuple[int, bytes]:
    """DIE EINE Stelle, die nach aussen spricht (Netz der Proben: tests/conftest.py).
    Gibt Status und Rumpf, auch bei 4xx und 5xx."""
    anfrage = urllib.request.Request(url, data=rumpf, headers=kopf, method=methode)
    oeffner = urllib.request.build_opener(_KeineUmleitung())
    try:
        with oeffner.open(anfrage, timeout=FRIST) as antwort:  # noqa: S310 - feste https-Adresse
            return int(antwort.status), antwort.read(ANTWORT_HOECHSTENS)
    except urllib.error.HTTPError as fehler:
        return int(fehler.code), fehler.read(ANTWORT_HOECHSTENS)


def vergiss_token() -> None:
    with _SCHLOSS:
        _TOKEN.update(fuer="", wert="", bis=None)


def _json(rohdaten: bytes) -> dict[str, Any]:
    try:
        inhalt = json.loads(rohdaten.decode("utf-8")) if rohdaten else {}
    except ValueError:
        return {}
    return inhalt if isinstance(inhalt, dict) else {}


def _rufe(methode: str, pfad: str, kopf: dict[str, str], rumpf: bytes | None) -> dict[str, Any]:
    try:
        status, rohdaten = _senden(methode, BASIS + pfad, {"Accept": "application/json", **kopf},
                                   rumpf)
    except (OSError, urllib.error.URLError) as fehler:
        raise PayPalFehler("PayPal antwortet nicht (" + type(fehler).__name__ + ").",
                           ungewiss=True) from fehler
    inhalt = _json(rohdaten)
    if 200 <= status < 300:
        if not inhalt:
            raise PayPalFehler("PayPal hat leer geantwortet.", status=status, ungewiss=True)
        return inhalt
    einzelheiten = inhalt.get("details")
    erste = einzelheiten[0] if isinstance(einzelheiten, list) and einzelheiten else {}
    kennung = str((erste.get("issue") if isinstance(erste, dict) else "")
                  or inhalt.get("name") or inhalt.get("error") or "")[:60]
    spur = str(inhalt.get("debug_id") or "")[:40]
    raise PayPalFehler("PayPal lehnt ab: " + (kennung or "ohne Angabe") + " (HTTP " + str(status)
                       + (", Kennung " + spur if spur else "") + ").",
                       status=status, kennung=kennung,
                       ungewiss=status >= 500 or status in (408, 409, 429))


def _token(db: Session) -> str:
    client_id = wert(db, "client_id")
    with _SCHLOSS:
        if _TOKEN["fuer"] == client_id and _TOKEN["bis"] and datetime.now(
                timezone.utc) < _TOKEN["bis"]:
            return str(_TOKEN["wert"])
    try:
        geheimnis = ai_secret_service.entschluessele(wert(db, "geheimnis"))
    except ai_secret_service.GeheimnisFehler as fehler:
        raise PayPalFehler("Das PayPal-Geheimnis ist nicht lesbar: " + str(fehler)) from fehler
    if not client_id or not geheimnis:
        raise PayPalFehler("PayPal ist nicht eingerichtet.")
    paar = base64.b64encode((client_id + ":" + geheimnis).encode("ascii")).decode("ascii")
    try:
        antwort = _rufe("POST", "/v1/oauth2/token", {
            "Authorization": "Basic " + paar,
            "Content-Type": "application/x-www-form-urlencoded"},
            b"grant_type=client_credentials")
    except PayPalFehler as fehler:
        if fehler.status in (400, 401, 403):
            raise PayPalFehler("PayPal nimmt die Zugangsdaten nicht an. Sind Client-ID und "
                               "Geheimnis aus dem Bereich \"Live\"?", zugang=True) from fehler
        # Hier ist noch nichts angelegt und nichts eingezogen - Status 0, nie ungewiss.
        raise PayPalFehler(str(fehler)) from fehler
    token = str(antwort.get("access_token") or "")
    if not token:
        raise PayPalFehler("PayPal hat keinen Zugang ausgestellt.")
    try:
        dauer = int(antwort.get("expires_in") or 0)
    except (TypeError, ValueError):
        dauer = 0
    with _SCHLOSS:
        _TOKEN.update(fuer=client_id, wert=token, bis=datetime.now(timezone.utc)
                      + timedelta(seconds=max(0, dauer - 120)))
    return token


def _aufruf(db: Session, methode: str, pfad: str, rumpf: dict[str, Any] | None = None,
            request_id: str = "") -> dict[str, Any]:
    for versuch in (1, 2):
        kopf = {"Authorization": "Bearer " + _token(db), "Content-Type": "application/json",
                "Prefer": "return=representation"}
        if request_id:
            kopf["PayPal-Request-Id"] = request_id
        try:
            return _rufe(methode, pfad, kopf,
                         None if rumpf is None else json.dumps(rumpf).encode("utf-8"))
        except PayPalFehler as fehler:
            # Ein abgelaufener Zugang: abgewiesen, bevor etwas geschah.
            if fehler.status != 401 or versuch == 2:
                raise
            vergiss_token()
    raise AssertionError("unerreichbar")


# ------------------------------------------------------------------- Zahlungen

def betrag(cent: int) -> dict[str, str]:
    euro, rest = divmod(int(cent), 100)
    return {"currency_code": "EUR", "value": str(euro) + "." + str(rest).zfill(2)}


def ist_betrag(angabe: Any, cent: int) -> bool:
    """Nennt PayPal genau diesen Betrag in Euro?"""
    if not isinstance(angabe, dict) or angabe.get("currency_code") != "EUR":
        return False
    treffer = re.fullmatch(r"(\d{1,7})(?:\.(\d{1,2}))?", str(angabe.get("value") or ""))
    return treffer is not None and int(treffer.group(1)) * 100 + int(
        (treffer.group(2) or "0").ljust(2, "0")) == int(cent)


def lege_an(db: Session, *, nummer: str, cent: int, was: str, rueckweg: str,
            request_id: str) -> tuple[str, str]:
    """Legt die Zahlung bei PayPal an. Gibt (PayPal-Kennung, Link zur Bezahlseite)."""
    if not MUSTER_RUECKWEG.match(rueckweg or ""):
        raise PayPalFehler("Die Adresse der Spielerseite taugt nicht als Rückweg - sie muss mit "
                           "https:// beginnen.")
    antwort = _aufruf(db, "POST", "/v2/checkout/orders", {
        "intent": "CAPTURE",
        "purchase_units": [{
            "custom_id": nummer,
            # PayPal weist eine zweite Zahlung mit derselben Rechnungsnummer ab.
            "invoice_id": nummer,
            "description": was[:127],
            "amount": betrag(cent),
        }],
        "payment_source": {"paypal": {"experience_context": {
            "brand_name": MARKE, "locale": "de-DE", "shipping_preference": "NO_SHIPPING",
            "user_action": "PAY_NOW",
            "payment_method_preference": "IMMEDIATE_PAYMENT_REQUIRED",
            "return_url": rueckweg + "&zurueck=1", "cancel_url": rueckweg + "&abbruch=1"}}},
    }, request_id)
    kennung = str(antwort.get("id") or "")
    links = {str(z.get("rel")): str(z.get("href") or "") for z in antwort.get("links") or []
             if isinstance(z, dict)}
    link = links.get("payer-action") or links.get("approve") or ""
    if not MUSTER_ID.match(kennung) or not MUSTER_LINK.match(link):
        raise PayPalFehler("PayPals Antwort nennt keine gültige Bezahlseite.")
    return kennung, link


def lies(db: Session, paypal_id: str) -> dict[str, Any]:
    return _aufruf(db, "GET", "/v2/checkout/orders/" + paypal_id)


def ziehe_ein(db: Session, paypal_id: str) -> dict[str, Any]:
    """Zieht eine vom Kaeufer bestaetigte Zahlung ein. Dieselbe Request-Id bei jeder
    Wiederholung: PayPal fuehrt sie dann nur einmal aus."""
    return _aufruf(db, "POST", "/v2/checkout/orders/" + paypal_id + "/capture", {},
                   "einzug-" + paypal_id)


def pruefe_zugang(db: Session) -> None:
    """Zugangsdaten und Konto pruefen: ein Zugang und eine Zahlung, die niemand bestaetigt."""
    vergiss_token()
    antwort = _aufruf(db, "POST", "/v2/checkout/orders", {
        "intent": "CAPTURE",
        "purchase_units": [{"description": "Pruefung des Zugangs", "amount": betrag(100)}]})
    if not MUSTER_ID.match(str(antwort.get("id") or "")):
        raise PayPalFehler("PayPal hat die Probe nicht angelegt.")
    schreib(db, "geprueft_am", datetime.now(timezone.utc).isoformat(timespec="seconds"))
