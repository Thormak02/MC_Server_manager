"""Der Meldeweg des Managers: Mail ueber ein eigenes Postfach und Push ueber ntfy.

WOFUER
Der Shop meldet jede neue Bestellung an den Betreiber, und er schreibt dem Kaeufer
(Eingang, Vertragsbestaetigung, Freischaltung). Spaeter soll derselbe Weg Absturz, Start
und Stopp eines Servers melden (Plan 12b.7) - darum ein eigener Dienst mit ``melde``
und nicht ein Stueck des Shops.

NUR DIE STANDARDBIBLIOTHEK: ``smtplib`` und ``email`` fuer die Mail, ``urllib`` fuer
ntfy. Den TLS-Kontext bildet ``content_service._tls_context`` (certifi, eigenes Buendel,
Abschalten fuer Ausnahmefaelle) - derselbe wie fuer jeden anderen Abruf des Managers.

GEHEIMNISSE NUR PER DPAPI
Das SMTP-Kennwort, der ntfy-Kanal und das ntfy-Token liegen verschluesselt in
``app_settings`` (``ai_secret_service``). Der KANAL ist ein Geheimnis und kein
Name: Ein oeffentliches ntfy.sh-Thema liest jeder, der den Namen kennt. Die Oberflaeche
bekommt nur die maskierte Form zurueck.

NIE AUS EINER ROUTE SENDEN
Ein SMTP-Aufbau wartet bis zur Frist. Gesendet wird aus dem Takt des Shops oder - fuer
die Testknoepfe - aus einem eigenen Faden; die Seite zeigt das Ergebnis beim naechsten
Aufruf.

WAS NIE IN EINE MELDUNG GEHOERT: keine Mailadresse, kein Name, kein Gutscheincode, kein
Kennwort. ntfy.sh ist ein fremder Dienst; die Meldung nennt Nummer, Art und Betrag.
Auch die Fehlersaetze dieses Dienstes nennen weder Adresse noch Kennwort.
"""
from __future__ import annotations

import json
import re
import threading
from datetime import datetime, timezone
from typing import Any

from sqlalchemy import select
from sqlalchemy.orm import Session

from app.models.app_setting import AppSetting
from app.services import ai_secret_service

PRAEFIX = "meldeweg."

# Welche Werte verschluesselt liegen. Je Geheimnis steht daneben seine Maske.
GEHEIMNISSE = ("smtp_kennwort", "ntfy_kanal", "ntfy_token")

# Die offenen Felder des Formulars.
FELDER = ("smtp_host", "smtp_port", "smtp_verfahren", "smtp_benutzer", "smtp_absender",
          "an", "ntfy_server")
# Was ein Postfach ausmacht. Aendert sich eines davon, gilt der letzte Test nicht mehr.
POSTFACH_FELDER = ("smtp_host", "smtp_port", "smtp_verfahren", "smtp_benutzer",
                   "smtp_absender")

VERFAHREN = ("ssl", "starttls")
STANDARD_PORT = {"ssl": 465, "starttls": 587}
STANDARD_NTFY = "https://ntfy.sh"

# Wie lange ein Aufbau warten darf - Mail wie ntfy.
FRIST = 10

MUSTER_MAIL = re.compile(
    r"^[A-Za-z0-9.!#$%&'*+/?^_`{|}~-]{1,64}@[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?"
    r"(?:\.[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)+$")
MUSTER_HOST = re.compile(r"^[A-Za-z0-9](?:[A-Za-z0-9.-]{0,251}[A-Za-z0-9])?$")
MUSTER_NTFY = re.compile(r"^https://[A-Za-z0-9.-]{1,253}(?::\d{1,5})?/?$")
MUSTER_KANAL = re.compile(r"^[A-Za-z0-9_-]{1,64}$")


class MeldewegFehler(Exception):
    """Der Text geht an den Nutzer - deutsch und ohne Geheimnis."""


# ------------------------------------------------------------------ Einstellungen

# Ein Postfach, zwei Namen: Mails an Kaeufer und Spieler kommen von "Die Freimarken" (Nutzer,
# 24.12.2026), alles Uebrige - Anmeldecodes, Meldungen an den Betreiber - vom Manager selbst
# (25.12.2026). Der Name des Managers steht unter Einstellungen -> Sicherheit.
ABSENDER_FREIMARKEN = "Die Freimarken"
ABSENDER_MANAGER = "MC Server Manager"
# Endgueltig (SMTP 5xx): Diese Adresse gibt es nicht, ein zweiter Versuch aendert nichts.
SATZ_ZEIT_UM = "Das Postfach antwortet nicht innerhalb von " + str(FRIST) + " Sekunden."
SATZ_EMPFAENGER_ABGELEHNT = "Das Postfach lehnt die Empfängeradresse endgültig ab."


def _zeile(db: Session, name: str) -> AppSetting | None:
    return db.scalar(select(AppSetting).where(AppSetting.key == PRAEFIX + name))


def _lies(db: Session, name: str, standard: str = "") -> str:
    zeile = _zeile(db, name)
    return zeile.value if zeile is not None and zeile.value is not None else standard


def _schreib(db: Session, name: str, wert: str | None) -> None:
    zeile = _zeile(db, name)
    inhalt = (wert or "").strip()
    if not inhalt:
        if zeile is not None:
            db.delete(zeile)
            db.commit()
        return
    if zeile is None:
        zeile = AppSetting(key=PRAEFIX + name, value=inhalt)
    else:
        zeile.value = inhalt
    db.add(zeile)
    db.commit()


def absender_manager(db: Session) -> str:
    return _lies(db, "manager_name") or ABSENDER_MANAGER


def setze_absender_manager(db: Session, name: str) -> str:
    """Der Name in den Mails des Managers. Leer = Vorgabe."""
    inhalt = " ".join(str(name or "").split())
    if len(inhalt) > 60:
        raise MeldewegFehler("Der Absendername hat höchstens 60 Zeichen.")
    if any(z in inhalt for z in '<>@"'):
        raise MeldewegFehler('Im Absendernamen sind <, >, @ und " nicht erlaubt.')
    _schreib(db, "manager_name", inhalt)
    return inhalt or ABSENDER_MANAGER


def ist_mailadresse(wert: str) -> bool:
    """Die Form einer Mailadresse - streng, denn sie wandert in eine Kopfzeile."""
    inhalt = str(wert or "")
    return len(inhalt) <= 254 and MUSTER_MAIL.match(inhalt) is not None


def einstellungen(db: Session) -> dict[str, Any]:
    """Was die Oberflaeche zeigt - OHNE ein Geheimnis im Klartext."""
    verfahren = _lies(db, "smtp_verfahren", "ssl")
    if verfahren not in VERFAHREN:
        verfahren = "ssl"
    try:
        port = int(_lies(db, "smtp_port") or STANDARD_PORT[verfahren])
    except ValueError:
        port = STANDARD_PORT[verfahren]
    werte: dict[str, Any] = {
        "smtp_host": _lies(db, "smtp_host"),
        "smtp_port": port,
        "smtp_verfahren": verfahren,
        "smtp_benutzer": _lies(db, "smtp_benutzer"),
        "smtp_absender": _lies(db, "smtp_absender"),
        "an": _lies(db, "an"),
        "ntfy_server": _lies(db, "ntfy_server", STANDARD_NTFY),
    }
    for name in GEHEIMNISSE:
        werte[name + "_hinterlegt"] = bool(_lies(db, name))
        werte[name + "_maske"] = _lies(db, name + "_maske")
    werte["postfach_eingerichtet"] = bool(werte["smtp_host"] and werte["smtp_absender"])
    werte["ntfy_eingerichtet"] = werte["ntfy_kanal_hinterlegt"]
    werte["test_mail"] = _testergebnis(db, "test_mail")
    werte["test_ntfy"] = _testergebnis(db, "test_ntfy")
    return werte


def speichere(db: Session, werte: dict[str, str]) -> tuple[bool, str]:
    """Die offenen Felder uebernehmen. Gibt ``(postfach_geaendert, Satz)`` oder wirft.

    Alles wird zuerst geprueft und erst dann geschrieben: Eine halb gespeicherte
    Einstellung - Rechner neu, Port noch alt - ist ein Postfach, das es nicht gibt.

    Das Postfach (Shop) und die Ziele der Meldungen (Einstellungen) sind zwei Formulare: Wer
    kein ``smtp_host`` schickt, laesst das Postfach, wie es ist - ebenso ``an`` und
    ``ntfy_server``.
    """
    neu: dict[str, str] = {}
    if "smtp_host" not in werte:
        werte = {**{feld: _lies(db, feld) for feld in POSTFACH_FELDER}, **werte}
    werte = {**{feld: _lies(db, feld) for feld in ("an", "ntfy_server")}, **werte}
    host = str(werte.get("smtp_host") or "").strip()
    if host and not MUSTER_HOST.match(host):
        raise MeldewegFehler("Der SMTP-Rechner ist kein Rechnername.")
    neu["smtp_host"] = host
    verfahren = str(werte.get("smtp_verfahren") or "ssl").strip().lower()
    if verfahren not in VERFAHREN:
        raise MeldewegFehler("Das Verfahren ist ssl oder starttls.")
    neu["smtp_verfahren"] = verfahren
    port_roh = str(werte.get("smtp_port") or "").strip()
    if port_roh:
        try:
            port = int(port_roh)
        except ValueError as fehler:
            raise MeldewegFehler("Der Port ist eine ganze Zahl.") from fehler
        if not 1 <= port <= 65535:
            raise MeldewegFehler("Der Port liegt zwischen 1 und 65535.")
        neu["smtp_port"] = str(port)
    else:
        neu["smtp_port"] = ""
    benutzer = str(werte.get("smtp_benutzer") or "").strip()
    if len(benutzer) > 254 or any(z in benutzer for z in "\r\n"):
        raise MeldewegFehler("Der SMTP-Benutzer ist zu lang oder enthält einen Umbruch.")
    neu["smtp_benutzer"] = benutzer
    for feld, wort in (("smtp_absender", "Der Absender"),
                       ("an", "Der Empfänger der Meldungen")):
        adresse = str(werte.get(feld) or "").strip()
        if adresse and not ist_mailadresse(adresse):
            raise MeldewegFehler(wort + " ist keine Mailadresse.")
        neu[feld] = adresse
    server = str(werte.get("ntfy_server") or "").strip() or STANDARD_NTFY
    if not MUSTER_NTFY.match(server):
        raise MeldewegFehler(
            "Der ntfy-Server ist eine https-Adresse ohne Pfad, etwa " + STANDARD_NTFY + ".")
    neu["ntfy_server"] = server.rstrip("/")

    vorher = {feld: _lies(db, feld) for feld in POSTFACH_FELDER}
    for feld, wert in neu.items():
        _schreib(db, feld, wert)
    geaendert = any(vorher[feld] != neu.get(feld, "") for feld in POSTFACH_FELDER)
    if geaendert:
        _schreib(db, "test_mail", None)
    return geaendert, "Meldeweg gespeichert."


def setze_geheimnis(db: Session, name: str, klartext: str) -> str:
    """Ein Geheimnis verschluesselt ablegen. Rueckgabe: die maskierte Form.

    Der Klartext verlaesst diese Funktion nicht und wird nirgends protokolliert.
    """
    if name not in GEHEIMNISSE:
        raise MeldewegFehler("Dieses Geheimnis gibt es nicht.")
    wert = (klartext or "").strip()
    if not wert:
        _schreib(db, name, None)
        _schreib(db, name + "_maske", None)
        return ""
    if any(z in wert for z in "\r\n"):
        raise MeldewegFehler("Ein Geheimnis ist eine Zeile.")
    if name == "ntfy_kanal" and not MUSTER_KANAL.match(wert):
        raise MeldewegFehler(
            "Ein ntfy-Kanal besteht aus Buchstaben, Ziffern, - und _ (höchstens 64).")
    try:
        verschluesselt = ai_secret_service.verschluessele(wert)
    except ai_secret_service.GeheimnisFehler as fehler:
        raise MeldewegFehler(str(fehler)) from fehler
    maske = maskiere(wert)
    _schreib(db, name, verschluesselt)
    _schreib(db, name + "_maske", maske)
    if name == "smtp_kennwort":
        _schreib(db, "test_mail", None)
    if name in ("ntfy_kanal", "ntfy_token"):
        _schreib(db, "test_ntfy", None)
    return maske


def maskiere(wert: str) -> str:
    """Die Anzeigeform eines Geheimnisses: Sterne und hoechstens die letzten zwei Zeichen.

    NICHT ``ai_secret_service.maskiere``: Jene zeigt die ersten acht und die letzten vier
    Zeichen - bei einem API-Schluessel mit bekanntem Anfang harmlos, bei einem Kennwort
    oder einem ntfy-Kanal (dessen Name selbst das Geheimnis ist) zwoelf verratene
    Zeichen auf der Seite und in jeder Erfolgsmeldung.
    """
    inhalt = (wert or "").strip()
    if not inhalt:
        return ""
    return "*" * 8 + (inhalt[-2:] if len(inhalt) >= 12 else "")


def _geheimnis(db: Session, name: str) -> str:
    """Klartext eines Geheimnisses - nur fuer den Versand. Leer heisst "keins"."""
    try:
        return ai_secret_service.entschluessele(_lies(db, name))
    except ai_secret_service.GeheimnisFehler as fehler:
        raise MeldewegFehler(str(fehler)) from fehler


# ------------------------------------------------------------------------- Mail

def _tls_kontext():
    from app.services.content_service import _tls_context

    return _tls_context()


def _smtp_senden(host: str, port: int, verfahren: str, benutzer: str, kennwort: str,
                 nachricht) -> None:
    """Die eine Stelle, die wirklich mit einem Postfach spricht.

    Die Proben ersetzen GENAU diese Funktion (tests/conftest.py), damit nie eine echte
    Mail hinausgeht - und alles darueber laeuft trotzdem wirklich.
    """
    import smtplib

    kontext = _tls_kontext()
    if verfahren == "ssl":
        with smtplib.SMTP_SSL(host, port, context=kontext, timeout=FRIST) as verbindung:
            if benutzer:
                verbindung.login(benutzer, kennwort)
            verbindung.send_message(nachricht)
        return
    with smtplib.SMTP(host, port, timeout=FRIST) as verbindung:
        verbindung.ehlo()
        verbindung.starttls(context=kontext)
        verbindung.ehlo()
        if benutzer:
            verbindung.login(benutzer, kennwort)
        verbindung.send_message(nachricht)


def _satz_zum_smtp_fehler(fehler: Exception) -> str:
    """Ein deutscher Satz zur Stoerung - ohne Adresse und ohne Kennwort."""
    import smtplib
    import socket
    import ssl

    art = type(fehler).__name__
    if isinstance(fehler, smtplib.SMTPAuthenticationError):
        return "Das Postfach weist Benutzer oder Kennwort ab (" + art + ")."
    if isinstance(fehler, smtplib.SMTPRecipientsRefused):
        codes = [antwort[0] for antwort in (fehler.recipients or {}).values()]
        if codes and all(isinstance(c, int) and c >= 500 for c in codes):
            return SATZ_EMPFAENGER_ABGELEHNT
        return "Das Postfach nimmt die Empfängeradresse nicht an (" + art + ")."
    if isinstance(fehler, smtplib.SMTPSenderRefused):
        return "Das Postfach nimmt den Absender nicht an (" + art + ")."
    if isinstance(fehler, (socket.timeout, TimeoutError)):
        return SATZ_ZEIT_UM
    if isinstance(fehler, ssl.SSLError):
        return ("Die verschlüsselte Verbindung zum Postfach kam nicht zustande - "
                "stimmt das Verfahren (ssl oder starttls) zum Port? (" + art + ")")
    if isinstance(fehler, smtplib.SMTPException):
        return "Das Postfach hat die Mail abgelehnt (" + art + ")."
    if isinstance(fehler, OSError):
        return "Das Postfach ist nicht erreichbar (" + art + ")."
    return "Die Mail liess sich nicht senden (" + art + ")."


def sende_mail(db: Session, an: str, betreff: str, inhalt: str, *, antwort_an: str = "",
               anhaenge: tuple[tuple[str, bytes], ...] = (),
               absender: str = "", titel: str = "",
               woertlich: bool = False) -> tuple[bool, str]:
    """Eine Mail senden, auf Wunsch mit PDF-Anhaengen (Dateiname, Bytes).

    ``inhalt`` ist die Quelle nach ``mail_gestalt``: Hinaus gehen schlichter Text und HTML.
    ``titel`` ist die Ueberschrift im HTML; ohne Angabe der Betreff. ``woertlich`` fuer Text, der
    nicht aus einer Mailtafel kommt: Kein Zeichen darin wird zu Knopf oder Ueberschrift.

    ``absender`` ist nur der Name, die Adresse ist immer die des Postfachs; ohne Angabe steht
    dort der Manager. Rueckgabe ``(gesendet, Satz)`` - der Satz nennt keine Adresse.
    """
    from email.message import EmailMessage
    from email.utils import formataddr, formatdate, make_msgid

    from app.services import mail_gestalt

    werte = einstellungen(db)
    if not werte["postfach_eingerichtet"]:
        return False, "Es ist kein Postfach eingerichtet (Einstellungen, Sicherheit)."
    if not ist_mailadresse(an):
        return False, "Die Empfängeradresse hat keine gültige Form."
    try:
        kennwort = _geheimnis(db, "smtp_kennwort")
    except MeldewegFehler as fehler:
        return False, str(fehler)

    nachricht = EmailMessage()
    nachricht["From"] = formataddr((absender or absender_manager(db), werte["smtp_absender"]))
    nachricht["To"] = an
    # Eine Antwortadresse nur, wenn sie wirklich eine andere ist: Spamfilter werten einen
    # Absender, der auf ein fremdes Postfach verweist, als Verdacht.
    if (antwort_an and ist_mailadresse(antwort_an)
            and antwort_an.lower() != werte["smtp_absender"].lower()):
        nachricht["Reply-To"] = antwort_an
    # Ein Umbruch im Betreff waere eine zweite Kopfzeile.
    nachricht["Subject"] = " ".join(str(betreff or "").split())[:200]
    nachricht["Date"] = formatdate(localtime=True)
    nachricht["Message-ID"] = make_msgid(domain=werte["smtp_absender"].rpartition("@")[2])
    # Von selbst verschickt (RFC 3834) - Abwesenheitsnotizen antworten darauf nicht.
    nachricht["Auto-Submitted"] = "auto-generated"
    # Ohne Angabe ginge der Text als 8bit hinaus, ohne dass smtplib es dem Postfach ankuendigt.
    nachricht.set_content(inhalt if woertlich else mail_gestalt.klartext(inhalt), charset="utf-8",
                          cte="quoted-printable")
    marke = (mail_gestalt.FREIMARKEN if absender == ABSENDER_FREIMARKEN
             else mail_gestalt.MANAGER._replace(name=absender_manager(db)))
    gestaltet = mail_gestalt.html(inhalt, titel or nachricht["Subject"], marke, woertlich=woertlich)
    nachricht.add_alternative(gestaltet, subtype="html", charset="utf-8", cte="quoted-printable")
    for dateiname, daten in anhaenge:
        nachricht.add_attachment(daten, maintype="application", subtype="pdf",
                                 filename=dateiname)
    try:
        _smtp_senden(werte["smtp_host"], int(werte["smtp_port"]), werte["smtp_verfahren"],
                     werte["smtp_benutzer"], kennwort, nachricht)
    except Exception as fehler:  # noqa: BLE001 - jede Stoerung wird ein Satz
        return False, _satz_zum_smtp_fehler(fehler)
    return True, "Mail gesendet."


# ------------------------------------------------------------------------- ntfy

def _ntfy_senden(server: str, rumpf: bytes, token: str) -> None:
    """Die eine Stelle, die wirklich mit ntfy spricht - die Proben ersetzen sie.

    JSON an den Stamm des Servers und KEINE Kopfzeilen fuer Titel und Schlagworte: Eine
    Kopfzeile geht in urllib als latin-1, und ein Umlaut im Titel bricht dann den Versand.
    """
    import urllib.request

    kopf = {"Content-Type": "application/json; charset=utf-8",
            "User-Agent": "mc-server-manager/1.0"}
    if token:
        kopf["Authorization"] = "Bearer " + token
    anfrage = urllib.request.Request(server.rstrip("/") + "/", data=rumpf, headers=kopf,
                                     method="POST")
    with urllib.request.urlopen(anfrage, timeout=FRIST, context=_tls_kontext()) as antwort:
        antwort.read(1024)


def _satz_zum_ntfy_fehler(fehler: Exception) -> str:
    import urllib.error

    art = type(fehler).__name__
    if isinstance(fehler, urllib.error.HTTPError):
        if fehler.code in (401, 403):
            return "ntfy weist den Zugang ab (HTTP " + str(fehler.code) + ") - Token prüfen."
        if fehler.code == 429:
            return "ntfy bremst: zu viele Meldungen (HTTP 429)."
        return "ntfy antwortet mit HTTP " + str(fehler.code) + "."
    if isinstance(fehler, TimeoutError):
        return "ntfy antwortet nicht innerhalb von " + str(FRIST) + " Sekunden."
    if isinstance(fehler, (urllib.error.URLError, OSError)):
        return "ntfy ist nicht erreichbar (" + art + ")."
    return "Die Meldung an ntfy liess sich nicht senden (" + art + ")."


def sende_ntfy(db: Session, titel: str, inhalt: str) -> tuple[bool, str]:
    """Eine Meldung an ntfy. Rueckgabe ``(gesendet, Satz)``."""
    try:
        kanal = _geheimnis(db, "ntfy_kanal")
        token = _geheimnis(db, "ntfy_token")
    except MeldewegFehler as fehler:
        return False, str(fehler)
    if not kanal:
        return False, "ntfy ist nicht eingerichtet (kein Kanal)."
    server = _lies(db, "ntfy_server", STANDARD_NTFY) or STANDARD_NTFY
    rumpf = json.dumps({"topic": kanal, "title": str(titel)[:200],
                        "message": str(inhalt)[:2000], "priority": 3},
                       ensure_ascii=False).encode("utf-8")
    try:
        _ntfy_senden(server, rumpf, token)
    except Exception as fehler:  # noqa: BLE001
        return False, _satz_zum_ntfy_fehler(fehler)
    return True, "Meldung an ntfy gesendet."


# ------------------------------------------------------------------------ melde

def melde(titel: str, inhalt: str, *, db: Session | None = None,
          ereignis: str | None = None) -> tuple[bool, str]:
    """Den Betreiber benachrichtigen: Mail an das Meldepostfach UND ntfy.

    ``True``, sobald EIN Weg angekommen ist - und das ist eine Entscheidung: Wer bei
    einer halben Zustellung ``False`` meldet, bekommt die Mail im naechsten Takt noch
    einmal und im uebernaechsten wieder. Was am anderen Weg schiefging, steht im Satz.

    ``ereignis`` (benachrichtigung_service.EREIGNISSE): Der Betreiber waehlt je Ereignis die
    Wege. Sind alle aus, gilt das als erledigt - sonst versuchte es der Shop ewig weiter.

    TITEL UND TEXT gehen unveraendert an BEIDE Wege; der Aufrufer setzt darum nichts
    hinein, was nicht auch bei ntfy stehen darf.
    """
    if db is None:
        from app.db.session import SessionLocal

        with SessionLocal() as eigene:
            return melde(titel, inhalt, db=eigene, ereignis=ereignis)

    wege = {"mail", "handy"}
    if ereignis is not None:
        from app.services import benachrichtigung_service

        wege = benachrichtigung_service.wege(db, ereignis)
        if not wege:
            return True, "Diese Meldung ist abgeschaltet."
    an = _lies(db, "an") if "mail" in wege else ""
    teile: list[str] = []
    angekommen = False
    if an:
        ok, satz = sende_mail(db, an, titel, inhalt, woertlich=True)
        angekommen = angekommen or ok
        teile.append("Mail: " + satz)
    if "handy" in wege and _lies(db, "ntfy_kanal"):
        ok, satz = sende_ntfy(db, titel, inhalt)
        angekommen = angekommen or ok
        teile.append("ntfy: " + satz)
    if not teile:
        return False, "Kein Meldeweg eingerichtet (weder Empfänger noch ntfy-Kanal)."
    return angekommen, " ".join(teile)


# --------------------------------------------------------------------- Testknoepfe

def _testergebnis(db: Session, name: str) -> dict[str, Any] | None:
    roh = _lies(db, name)
    if not roh:
        return None
    try:
        werte = json.loads(roh)
    except ValueError:
        return None
    return werte if isinstance(werte, dict) else None


def _merke_test(db: Session, name: str, ok: bool, satz: str) -> None:
    _schreib(db, name, json.dumps({
        "ok": bool(ok), "satz": satz,
        "am": datetime.now(timezone.utc).strftime("%Y-%m-%d %H:%M UTC")}))


def pruefe_mail(db: Session) -> tuple[bool, str]:
    """Die Testmail an das Meldepostfach. Gelingt sie, ist das Postfach BEREIT.

    ``postfach_bereit`` in shop_einstellungen gehoert zu den Bedingungen, unter denen
    die Seite den Shop oeffnet (Vertrag Abschnitt 5). Gesetzt wird es NUR hier, nach
    einer angekommenen Testmail - und zurueckgenommen, wenn sich das Postfach aendert.
    """
    from app.services import shop_service

    werte = einstellungen(db)
    texte = shop_service.mailtexte().get("test") or {}
    betreff = str(texte.get("mail_betreff") or "Testmail")
    inhalt = str(texte.get("mail_text") or "Test.")
    if not werte["an"]:
        ok, satz = False, "Es fehlt der Empfänger (Einstellungen, Meldungen) - an ihn geht die Testmail."
    else:
        ok, satz = sende_mail(db, werte["an"], betreff, inhalt, absender=ABSENDER_FREIMARKEN,
                              titel=str(texte.get("mail_titel") or ""))
    if ok:
        bereit_ok, bereit_satz = shop_service.setze_postfach_bereit(True)
        satz = satz + (" Das Postfach gilt jetzt als bereit." if bereit_ok
                       else " Postfach bereit liess sich nicht vermerken: " + bereit_satz)
    _merke_test(db, "test_mail", ok, satz)
    return ok, satz


def pruefe_ntfy(db: Session) -> tuple[bool, str]:
    """Die Testmeldung an ntfy."""
    from app.services import shop_service

    texte = shop_service.mailtexte().get("test") or {}
    titel = str(texte.get("ntfy_titel") or "Test")
    inhalt = str(texte.get("ntfy_text") or "Test.")
    ok, satz = sende_ntfy(db, titel, inhalt)
    _merke_test(db, "test_ntfy", ok, satz)
    return ok, satz


def _test_im_faden(art: str) -> None:
    from app.db.session import SessionLocal

    try:
        with SessionLocal() as db:
            if art == "mail":
                pruefe_mail(db)
            else:
                pruefe_ntfy(db)
    except Exception:  # noqa: BLE001 - ein Testfaden darf nichts mitnehmen
        return


def _starte_faden(art: str) -> None:
    """Der Faden fuer einen Testknopf - die Proben ersetzen ihn durch einen Direktaufruf."""
    threading.Thread(target=_test_im_faden, args=(art,), name="meldeweg-test-" + art,
                     daemon=True).start()


def starte_test(art: str) -> str:
    """Einen Test anstossen und sofort zurueckkehren. Das Ergebnis steht danach auf der
    Seite - die Route wartet nicht auf ein Postfach."""
    if art not in ("mail", "ntfy"):
        raise MeldewegFehler("Getestet werden mail und ntfy.")
    _starte_faden(art)
    return ("Test angestossen - das Ergebnis steht in wenigen Sekunden auf dieser Seite "
            "(neu laden).")
