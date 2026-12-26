"""Die Anmeldung am Manager: Geraete, Sitzungen, Codes per Mail und der Notfallweg.

DER WEG HINEIN
1. Benutzername und Passwort - immer, auch am Server-PC.
2. Ein Code per Mail, wenn der Browser fuer diesen Benutzer noch nicht bekannt ist. Danach
   gilt er ``GERAET_TAGE`` Tage als bekannt. Wer noch keine Adresse hinterlegt hat, tut es hier.
Der Code entfaellt nur, wenn kein Postfach eingerichtet ist (er kaeme nie an) oder die Anfrage
am Server-PC selbst entsteht (``ist_vor_ort``). Statt des Codes gilt auch ein Notfallcode.

DIE SITZUNG liegt in der Datenbank, das Cookie traegt nur ihr Token. Darum wirken Abmelden,
ein neues Passwort und ein entferntes Geraet sofort - auch gegen eine Abfrage, die beim
Abmelden noch unterwegs war und ihr altes Cookie danach wieder setzt.

NUR ECHTE BEDIENUNG haelt sie am Leben (``ist_bedienung``): eine geoeffnete Seite, ein
abgesendetes Formular und das Zeichen, das static/js/sitzung.js beim Tippen und Klicken
schickt. Die Abfragen, mit denen offene Seiten sich selbst auffrischen, zaehlen nicht.
"""
from __future__ import annotations

import hashlib
import hmac
import logging
import re
import secrets
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Any
from urllib.parse import urlsplit
from zoneinfo import ZoneInfo

import yaml
from sqlalchemy import delete, func, select, update
from sqlalchemy.orm import Session

from app.core.config import get_settings
from app.models.anmeldung import UserAnmeldecode, UserGeraet, UserNotfallcode, UserSitzung
from app.models.security_event import SecurityEvent
from app.models.user import User
from app.services import security_service

log = logging.getLogger(__name__)

GERAET_TAGE = 90
CODE_MINUTEN = 15
CODE_VERSUCHE = 5
MAILS_JE_VORGANG = 3
MAILS_JE_STUNDE = 6
NOTFALLCODES = 10
# Oefter schreibt eine offene Seite den Zeitpunkt der letzten Bedienung nicht.
BEDIENT_ALLE = timedelta(seconds=60)

SCHLUESSEL_FRIST = "manager_abmelden_nach_minuten"
FRISTEN = {30: "30 Minuten", 60: "1 Stunde", 120: "2 Stunden", 240: "4 Stunden",
           480: "8 Stunden", 720: "12 Stunden", 1440: "24 Stunden"}
FRIST_VORGABE = 480

EREIGNIS_CODE = "login_code_sent"
PFAD_TEXTE = Path(__file__).resolve().parents[1] / "assets" / "manager_mails.yml"

# Ohne 0/O und 1/I/L: Die Codes werden abgeschrieben.
_ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"
_MUSTER_TOKEN = re.compile(r"[A-Za-z0-9_-]{43}")
_ORTSNAMEN = frozenset({"localhost", "127.0.0.1", "::1"})
_WEITERLEITUNG = ("forwarded", "via", "x-forwarded-for", "x-forwarded-host", "x-forwarded-proto",
                  "x-real-ip", "cf-connecting-ip", "true-client-ip")
_SYSTEME = (("iPhone", "iPhone"), ("iPad", "iPad"), ("Android", "Android"),
            ("Windows", "Windows"), ("Mac OS X", "Mac"), ("CrOS", "Chromebook"),
            ("Linux", "Linux"))
_BROWSER = (("Edg", "Edge"), ("OPR/", "Opera"), ("SamsungBrowser", "Samsung-Browser"),
            ("Firefox/", "Firefox"), ("FxiOS", "Firefox"), ("CriOS", "Chrome"),
            ("Chrome/", "Chrome"), ("Safari/", "Safari"))


def _jetzt() -> datetime:
    return datetime.now(timezone.utc)


def als_utc(zeit: datetime) -> datetime:
    """SQLite gibt Zeiten ohne Zone zurueck; gespeichert sind sie in UTC."""
    return zeit if zeit.tzinfo else zeit.replace(tzinfo=timezone.utc)


def ortszeit(zeit: datetime) -> str:
    ort = als_utc(zeit).astimezone(ZoneInfo(get_settings().scheduler_timezone))
    return ort.strftime("%d.%m.%Y, %H:%M")


def _hash(wert: str) -> str:
    """Mit dem Geheimnis des Managers: Sechs Ziffern waeren sonst schnell durchprobiert, wenn
    jemand nur die Datenbank hat."""
    return hmac.new(get_settings().secret_key.encode("utf-8"), wert.encode("utf-8"),
                    hashlib.sha256).hexdigest()


# ------------------------------------------------------------------ Woher kommt die Anfrage

def adresse_von(request) -> str:
    return request.client.host if request.client else "unknown"


def ist_vor_ort(request) -> bool:
    """Sitzt da jemand am Server-PC? Drei Dinge muessen zugleich stimmen, denn auch der
    vorgeschaltete Caddy spricht von 127.0.0.1 aus: die Gegenstelle, der Name in der
    Adresszeile und keine Spur einer Weiterleitung. Im Zweifel: nein."""
    if any(kopf in request.headers for kopf in _WEITERLEITUNG):
        return False
    try:
        name = urlsplit("//" + request.headers.get("host", "")).hostname
    except ValueError:
        return False
    return adresse_von(request) in {"127.0.0.1", "::1"} and name in _ORTSNAMEN


def bezeichnung(user_agent: str | None) -> str:
    """"Firefox auf Windows" - nur feste Woerter, nie der Text des Browsers selbst."""
    inhalt = user_agent or ""
    browser = next((wort for teil, wort in _BROWSER if teil in inhalt), "Browser")
    system = next((wort for teil, wort in _SYSTEME if teil in inhalt), "")
    return browser + (" auf " + system if system else "")


def ist_bedienung(request) -> bool:
    if request.method not in ("GET", "HEAD"):
        return True
    ziel = request.headers.get("sec-fetch-dest")
    if ziel is not None:
        return ziel == "document"
    # Ueber http ohne localhost schickt kein Browser Sec-Fetch-Kopfzeilen.
    return "text/html" in request.headers.get("accept", "")


def sicheres_ziel(wert: str | None) -> str:
    """Wohin nach der Anmeldung: nur ein Pfad auf dieser Seite, sonst leer."""
    ziel = (wert or "").strip()
    if (len(ziel) > 1500 or not ziel.startswith("/") or ziel.startswith("//") or "\\" in ziel
            or any(ord(z) < 33 or ord(z) == 127 for z in ziel)):
        return ""
    pfad = ziel.split("?", 1)[0].split("#", 1)[0]
    if pfad in ("/", "/login", "/logout") or pfad.startswith(("/login/", "/api/", "/static/")):
        return ""
    return ziel


# ------------------------------------------------------------------ Geraet

def cookie_geraet() -> str:
    return get_settings().session_cookie_name + "_geraet"


def _geraet_token(request) -> str:
    token = request.cookies.get(cookie_geraet()) or ""
    return token if _MUSTER_TOKEN.fullmatch(token) else ""


def geraet_von(db: Session, request, user_id: int) -> UserGeraet | None:
    token = _geraet_token(request)
    if not token:
        return None
    return db.scalar(select(UserGeraet).where(UserGeraet.user_id == user_id,
                                              UserGeraet.token_hash == _hash(token)))


def ist_vertraut(geraet: UserGeraet | None) -> bool:
    return (geraet is not None and geraet.vertraut_bis is not None
            and als_utc(geraet.vertraut_bis) > _jetzt())


def kennt_geraet(db: Session, request, benutzername: str) -> bool:
    """Ob dieser Browser fuer den genannten Benutzer schon einen Code eingegeben hat."""
    user_id = db.scalar(select(User.id).where(User.username == benutzername))
    return user_id is not None and ist_vertraut(geraet_von(db, request, user_id))


def geraete(db: Session, user_id: int) -> list[UserGeraet]:
    return list(db.scalars(select(UserGeraet).where(UserGeraet.user_id == user_id)
                           .order_by(UserGeraet.zuletzt_am.desc())).all())


def entferne_geraet(db: Session, user_id: int, geraet_id: int) -> bool:
    db.execute(delete(UserSitzung).where(UserSitzung.user_id == user_id,
                                         UserSitzung.geraet_id == geraet_id))
    weg = db.execute(delete(UserGeraet).where(UserGeraet.user_id == user_id,
                                              UserGeraet.id == geraet_id)).rowcount
    db.commit()
    return bool(weg)


def melde_ueberall_ab(db: Session, user_id: int, *, ausser: int | None = None) -> None:
    """Alle Sitzungen und gemerkten Geraete beenden - ``ausser`` diesem Geraet."""
    sitzungen = delete(UserSitzung).where(UserSitzung.user_id == user_id)
    bekannte = delete(UserGeraet).where(UserGeraet.user_id == user_id)
    if ausser is not None:
        sitzungen = sitzungen.where(UserSitzung.geraet_id != ausser)
        bekannte = bekannte.where(UserGeraet.id != ausser)
    db.execute(sitzungen)
    db.execute(bekannte)
    db.execute(delete(UserAnmeldecode).where(UserAnmeldecode.user_id == user_id))
    db.commit()


# ------------------------------------------------------------------ Sitzung

def frist_minuten(db: Session) -> int:
    from app.models.app_setting import AppSetting

    wert = db.scalar(select(AppSetting.value).where(AppSetting.key == SCHLUESSEL_FRIST))
    try:
        minuten = int(wert or 0)
    except ValueError:
        minuten = 0
    return minuten if minuten in FRISTEN else FRIST_VORGABE


def setze_frist(db: Session, minuten: int) -> None:
    from app.services.app_setting_service import _set_or_clear

    if minuten not in FRISTEN:
        raise ValueError("Diese Zeit steht nicht zur Auswahl.")
    _set_or_clear(db, SCHLUESSEL_FRIST, str(minuten))


def _wechsle_token(db: Session, geraet: UserGeraet, alt: str) -> str:
    """Ein neues Token fuer diesen Browser. Teilen ihn sich mehrere Benutzer, ziehen die
    Geraete der anderen mit um - das Cookie gibt es je Browser nur einmal."""
    neu = secrets.token_urlsafe(32)
    if alt:
        db.execute(update(UserGeraet).where(UserGeraet.token_hash == alt)
                   .values(token_hash=_hash(neu)).execution_options(synchronize_session=False))
    geraet.token_hash = _hash(neu)
    return neu


def _neue_sitzung(db: Session, geraet: UserGeraet, jetzt: datetime) -> str:
    """Die eine Sitzung dieses Geraets. Eine aeltere endet: Ihr Cookie ist im Browser schon
    ueberschrieben - wer es noch hat, hat es kopiert."""
    token = secrets.token_urlsafe(32)
    db.execute(delete(UserSitzung).where(UserSitzung.geraet_id == geraet.id))
    db.add(UserSitzung(user_id=geraet.user_id, geraet_id=geraet.id, token_hash=_hash(token),
                       angelegt_am=jetzt, bedient_am=jetzt))
    return token


def erneuere_sitzung(db: Session, sitzung: UserSitzung) -> tuple[str, str]:
    """Nach einem neuen Passwort: neue Token fuer genau diesen Browser. Wer eine Kopie der
    alten Cookies hat, ist draussen; wie lange das Geraet bekannt ist, bleibt."""
    geraet = db.get(UserGeraet, sitzung.geraet_id)
    token = _wechsle_token(db, geraet, geraet.token_hash)
    neu = _neue_sitzung(db, geraet, _jetzt())
    db.commit()
    return neu, token


def starte_sitzung(db: Session, request, user: User, *, bestaetigt: bool) -> tuple[str, str]:
    """Legt die Sitzung an und gibt ``(Sitzungstoken, Geraetetoken)`` zurueck. Nach einem Code
    (``bestaetigt``) bekommt der Browser ein NEUES Geraetetoken: Eines, das ihm jemand vorher
    untergeschoben hat, gilt danach nicht."""
    jetzt = _jetzt()
    _raeume_auf(db, jetzt)
    alt = _geraet_token(request)
    geraet = geraet_von(db, request, user.id)
    if geraet is not None and not bestaetigt:
        token = alt
    else:
        geraet = geraet or UserGeraet(user_id=user.id, angelegt_am=jetzt)
        token = _wechsle_token(db, geraet, _hash(alt) if alt else "")
        db.add(geraet)
    geraet.name = bezeichnung(request.headers.get("user-agent"))
    geraet.ip_address = security_service._effective_ip(adresse_von(request))
    geraet.zuletzt_am = jetzt
    if bestaetigt:
        geraet.vertraut_bis = jetzt + timedelta(days=GERAET_TAGE)
    db.flush()
    sitzung = _neue_sitzung(db, geraet, jetzt)
    db.commit()
    return sitzung, token


def _sitzung(db: Session, user_id: Any, token: Any) -> UserSitzung | None:
    if not isinstance(token, str) or not _MUSTER_TOKEN.fullmatch(token):
        return None
    zeile = db.scalar(select(UserSitzung).where(UserSitzung.token_hash == _hash(token)))
    return zeile if zeile is not None and zeile.user_id == user_id else None


def pruefe_sitzung(db: Session, user_id: Any, token: Any) -> tuple[UserSitzung | None, int]:
    """``(Sitzung, Sekunden bis zum Abmelden)``. Ist die Zeit um, sind die Sekunden 0 oder
    weniger; gibt es die Sitzung nicht, ist sie None."""
    zeile = _sitzung(db, user_id, token)
    if zeile is None:
        return None, 0
    ruhe = (_jetzt() - als_utc(zeile.bedient_am)).total_seconds()
    return zeile, int(frist_minuten(db) * 60 - ruhe)


def merke_bedienung(db: Session, zeile: UserSitzung) -> None:
    jetzt = _jetzt()
    if jetzt - als_utc(zeile.bedient_am) < BEDIENT_ALLE:
        return
    try:
        db.execute(update(UserSitzung).where(UserSitzung.id == zeile.id)
                   .values(bedient_am=jetzt))
        db.execute(update(UserGeraet).where(UserGeraet.id == zeile.geraet_id)
                   .values(zuletzt_am=jetzt))
        db.commit()
    except Exception:  # noqa: BLE001 - eine gesperrte Datenbank kostet nur diesen Vermerk
        db.rollback()


def beende_sitzung(db: Session, zeile: UserSitzung) -> None:
    db.execute(delete(UserSitzung).where(UserSitzung.id == zeile.id))
    db.commit()


def _raeume_auf(db: Session, jetzt: datetime) -> None:
    grenze = jetzt - timedelta(days=GERAET_TAGE)
    db.execute(delete(UserSitzung).where(UserSitzung.bedient_am < jetzt - timedelta(days=2)))
    db.execute(delete(UserGeraet).where(
        UserGeraet.zuletzt_am < grenze,
        UserGeraet.vertraut_bis.is_(None) | (UserGeraet.vertraut_bis < jetzt)))
    db.execute(delete(UserAnmeldecode).where(
        UserAnmeldecode.gueltig_bis < jetzt - timedelta(days=1)))


# ------------------------------------------------------------------ Mails

def postfach_da(db: Session) -> bool:
    from app.services import meldung_service

    return bool(meldung_service.einstellungen(db)["postfach_eingerichtet"])


def verdecke(mail: str) -> str:
    """``f…@gmx.de`` - genug zum Wiedererkennen, zu wenig zum Abschreiben."""
    name, _, bereich = (mail or "").partition("@")
    return name[:1] + "…@" + bereich


def sende(db: Session, art: str, user: User, mail: str, request=None,
          **werte: Any) -> tuple[bool, str]:
    from app.services import meldung_service
    from app.services.shop_service import setze_ein

    texte = yaml.safe_load(PFAD_TEXTE.read_text(encoding="utf-8"))
    vorlage = texte["arten"][art]
    ort = _jetzt().astimezone(ZoneInfo(get_settings().scheduler_timezone))
    alle = {"benutzer": user.username, "minuten": CODE_MINUTEN,
            "zeit": ort.strftime("%d.%m.%Y um %H:%M"),
            "geraet": bezeichnung(request.headers.get("user-agent")) if request else "",
            "adresse": adresse_von(request) if request else "",
            "absender": meldung_service.absender_manager(db), **werte}
    return meldung_service.sende_mail(db, mail, setze_ein(vorlage["betreff"], alle),
                                      setze_ein(vorlage["text"] + texte["fuss"], alle),
                                      titel=str(vorlage["titel"]))


def benachrichtige(db: Session, art: str, user: User, mail: str | None, request=None) -> None:
    """Eine Nachricht, an der nichts haengt - scheitert sie, geht der Vorgang trotzdem weiter."""
    if not mail or not postfach_da(db):
        return
    ok, satz = sende(db, art, user, mail, request)
    if not ok:
        log.warning("Nachricht %s an Benutzer %s ging nicht hinaus: %s", art, user.id, satz)


# ------------------------------------------------------------------ Code per Mail

def beginne_vorgang(db: Session, user: User, zweck: str, mail: str = "") -> str:
    """Ein neuer Vorgang; sein Token kommt in die Sitzung. Verschickt ist damit noch nichts."""
    token = secrets.token_urlsafe(32)
    db.add(UserAnmeldecode(user_id=user.id, vorgang_hash=_hash(token), zweck=zweck, mail=mail,
                           gueltig_bis=_jetzt() + timedelta(minutes=CODE_MINUTEN)))
    db.commit()
    return token


def vorgang(db: Session, token: Any, zwecke: tuple[str, ...]) -> UserAnmeldecode | None:
    if not isinstance(token, str) or not _MUSTER_TOKEN.fullmatch(token):
        return None
    zeile = db.scalar(select(UserAnmeldecode).where(
        UserAnmeldecode.vorgang_hash == _hash(token)))
    if zeile is None or zeile.zweck not in zwecke or als_utc(zeile.gueltig_bis) <= _jetzt():
        return None
    return zeile


def schicke_code(db: Session, zeile: UserAnmeldecode, user: User, request) -> tuple[bool, str]:
    """Ein frischer Code an ``zeile.mail``; der vorige gilt damit nicht mehr. Die Zahl der
    Fehlversuche bleibt - sonst gaebe jede neue Mail fuenf weitere."""
    from app.services import meldung_service

    if zeile.verschickt >= MAILS_JE_VORGANG:
        return False, "Mehr Codes gibt es für diese Anmeldung nicht. Fang noch einmal von vorn an."
    seit = _jetzt() - timedelta(hours=1)
    zuletzt = db.scalar(select(func.count(SecurityEvent.id)).where(
        SecurityEvent.event_type == EREIGNIS_CODE, SecurityEvent.user_id == user.id,
        SecurityEvent.created_at >= seit)) or 0
    if zuletzt >= MAILS_JE_STUNDE:
        return False, ("In der letzten Stunde wurden schon " + str(MAILS_JE_STUNDE)
                       + " Codes verschickt. Warte etwas oder nimm einen Notfallcode.")
    code = "".join(secrets.choice("0123456789") for _ in range(6))
    zeile.code_hash = _hash(str(zeile.id) + ":" + code)
    zeile.verschickt += 1
    zeile.gueltig_bis = _jetzt() + timedelta(minutes=CODE_MINUTEN)
    db.commit()
    # Vor dem Versand gezaehlt, damit viele Anfragen zugleich nicht viele Mails ergeben.
    ereignis = security_service.log_security_event(
        db, event_type=EREIGNIS_CODE, user_id=user.id, username=user.username,
        ip_address=adresse_von(request))
    ok, satz = sende(db, "mail" if zeile.zweck != "geraet" else "geraet", user, zeile.mail,
                     request, code=code)
    if not ok:
        if satz != meldung_service.SATZ_ZEIT_UM:
            # Sicher nicht hinausgegangen, also nicht mitzaehlen: Sonst kaeme nach einer
            # Stoerung des Postfachs noch eine Stunde lang kein Code. Nach einer
            # Zeitueberschreitung kann die Mail dagegen angekommen sein.
            db.delete(ereignis)
            zeile.verschickt -= 1
            db.commit()
        return False, "Die Mail mit dem Code ging nicht hinaus: " + satz
    return True, ""


def pruefe_code(db: Session, zeile: UserAnmeldecode, eingabe: str) -> str:
    """``mail`` oder ``notfall``, wenn der Code stimmt - sonst leer. Jeder gilt einmal."""
    # Erst zaehlen, dann pruefen, und zwar in EINEM Satz: Zwanzig gleichzeitige Anfragen
    # bekommen so nicht zwanzig Versuche.
    frei = db.execute(update(UserAnmeldecode).where(
        UserAnmeldecode.id == zeile.id, UserAnmeldecode.versuche < CODE_VERSUCHE)
        .values(versuche=UserAnmeldecode.versuche + 1)).rowcount
    db.commit()
    if not frei:
        return ""
    text = re.sub(r"[\s-]", "", eingabe or "").upper()
    if re.fullmatch(r"[0-9]{6}", text):
        weg = db.execute(delete(UserAnmeldecode).where(
            UserAnmeldecode.id == zeile.id,
            UserAnmeldecode.code_hash == _hash(str(zeile.id) + ":" + text))).rowcount
        db.commit()
        return "mail" if weg else ""
    if zeile.zweck == "mailwechsel" or len(text) != 10:
        return ""
    benutzt = db.execute(update(UserNotfallcode).where(
        UserNotfallcode.user_id == zeile.user_id, UserNotfallcode.benutzt_am.is_(None),
        UserNotfallcode.code_hash == _hash(str(zeile.user_id) + ":" + text))
        .values(benutzt_am=_jetzt())).rowcount
    if benutzt:
        db.execute(delete(UserAnmeldecode).where(UserAnmeldecode.id == zeile.id))
    db.commit()
    return "notfall" if benutzt else ""


def versuche_uebrig(db: Session, zeile: UserAnmeldecode) -> int:
    versuche = db.scalar(select(UserAnmeldecode.versuche).where(UserAnmeldecode.id == zeile.id))
    return max(0, CODE_VERSUCHE - (versuche if versuche is not None else CODE_VERSUCHE))


# ------------------------------------------------------------------ Notfallcodes

def neue_notfallcodes(db: Session, user_id: int) -> list[str]:
    """Zehn neue Codes im Klartext - nur dieses eine Mal. Alle bisherigen gelten nicht mehr."""
    codes = ["".join(secrets.choice(_ALPHABET) for _ in range(10)) for _ in range(NOTFALLCODES)]
    jetzt = _jetzt()
    db.execute(delete(UserNotfallcode).where(UserNotfallcode.user_id == user_id))
    db.add_all(UserNotfallcode(user_id=user_id, angelegt_am=jetzt,
                               code_hash=_hash(str(user_id) + ":" + c)) for c in codes)
    db.commit()
    return [c[:5] + "-" + c[5:] for c in codes]


def notfallcodes_uebrig(db: Session, user_id: int) -> int:
    return int(db.scalar(select(func.count(UserNotfallcode.id)).where(
        UserNotfallcode.user_id == user_id, UserNotfallcode.benutzt_am.is_(None))) or 0)


# ------------------------------------------------------------------ Adresse des Benutzers

def setze_mail(db: Session, user: User, mail: str | None, *, bestaetigt: bool) -> None:
    user.mail = mail or None
    user.mail_bestaetigt_am = _jetzt() if mail and bestaetigt else None
    db.add(user)
    # Ein Code, der noch an die bisherige Adresse ging, gilt nicht mehr.
    db.execute(delete(UserAnmeldecode).where(UserAnmeldecode.user_id == user.id))
    db.commit()
