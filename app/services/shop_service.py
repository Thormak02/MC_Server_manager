"""Der Shop ohne Abo (Plan 12b.7): Sortiment, Einstellungen, Gutscheincodes, Belege.

DIE ROLLEN (Vertrag Abschnitt 1)
Die Spielerseite zeigt das Sortiment und nimmt Bestellungen an; sie fasst nie Geld,
Mail, ntfy oder Konsole an. Der Manager pflegt Sortiment und Einstellungen, liest neue
Bestellungen, meldet sie, laesst den Betreiber die Zahlung bestaetigen und schaltet
danach frei. Dieses Modul haelt die DATEN und die PRUEFUNGEN; den Ablauf haelt
``shop_takt_service``.

WO WELCHE ZAHL STEHT
* Preise, Inhalte und Rechte je Artikel: in ``shop_sortiment`` der Spielerseite,
  gepflegt auf der Seite /shop. Ab Werk aus ``app/assets/shop_vorgabe.yml``, und zwar
  nur, solange das Sortiment LEER ist.
* Mailtexte: ``app/assets/shop_mails.yml``. Rechtstexte: ``spielerseite/recht/<fassung>/``
  - dieselben Dateien, die die Seite zeigt.
* Was nur den Manager angeht (Takt an/aus, Shop-Server, Gutscheingeheimnis): in
  ``app_settings`` unter ``shop.``.

DER GUTSCHEINCODE STEHT IN KEINER TABELLE
Er wird aus der Bestellnummer ABGELEITET: HMAC-SHA256 mit einem Geheimnis, das per DPAPI
in app_settings liegt, auf 16 Zeichen des Alphabets (80 Bit). Damit ist er jederzeit
neu herzustellen - fuer die Mail -, und weder Audit noch Plugin-Tabelle noch Sicherung
tragen ihn. Was das Plugin bekommt, ist sein Hash; zurueckrechnen laesst sich ein Hash
ueber 80 Bit nicht. Seit S48 (13.12.2026) ist das HMAC-SHA256 mit dem gemeinsamen
Codegeheimnis (``code_geheimnis_service``), sobald das Plugin des Servers es hat - sonst
SHA-256 wie bisher. Ein gestohlener Abzug der Plugin-Tabelle hilft dann gar nichts mehr.
"""
from __future__ import annotations

import hashlib
import hmac
import re
import secrets
import threading
from collections.abc import Callable
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Any

from sqlalchemy import case, select, update
from sqlalchemy.orm import Session

from app.models.app_setting import AppSetting
from app.models.shop_bestellung import ShopBestellung
from app.models.shop_erklaerung import ShopErklaerung
from app.services import spielerseite_db_service as sdb

ASSETS = Path(__file__).resolve().parents[1] / "assets"
PFAD_VORGABE = ASSETS / "shop_vorgabe.yml"
PFAD_MAILS = ASSETS / "shop_mails.yml"

# Wo die Rechtstexte liegen. Eine Fassung ist ein Unterordner, der nach der Freigabe
# nie mehr geaendert wird; "entwurf" ist keine Fassung. Die Proben stellen den Pfad um.
RECHT_ORDNER = Path(__file__).resolve().parents[2] / "spielerseite" / "recht"
RECHT_DATEIEN = ("agb.txt", "widerruf.txt", "widerrufsformular.txt")
ENTWURF = "entwurf"
# Die Tafel der freigegebenen Fassungen mit dem SHA-256 jeder Datei - DIESELBE Datei, die
# die Spielerseite liest (spielerseite/rechtstexte.py). Kein Code wird geteilt, eine
# Datei schon: Eine zweite Tafel im Manager liefe auseinander. Die Proben stellen sie um.
PFAD_FREIGABEN = RECHT_ORDNER / "freigaben.json"

# Dasselbe Alphabet wie die Bestellnummer der Seite und der Gutschein des Plugins:
# ohne 0, 1, I und O, die man am Telefon und auf Papier verwechselt.
ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"
CODE_LAENGE = 16

ARTEN = ("goldmark", "gutschein", "mitgliedschaft", "kaffeekasse")

# Dieselbe Schranke wie Betreibergeld.HOECHSTENS_GOLD im Plugin. Eine groessere Zahl
# erreicht den Zweig nicht - Brigadier antwortet dann englisch an eine Konsole, deren
# Antwort hier niemand auswertet.
HOECHSTENS_GOLD = 1_000_000
HOECHSTENS_TAGE = 3660

MUSTER_NUMMER = re.compile(r"^FM-[" + ALPHABET + r"]{8}$")
MUSTER_UUID = re.compile(r"^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")
MUSTER_HASH = re.compile(r"^[0-9a-f]{64}$")
MUSTER_ARTIKEL = re.compile(r"^[a-z0-9_]{1,32}$")
MUSTER_STUFE = re.compile(r"^[a-z0-9_]{1,16}$")
MUSTER_FASSUNG = re.compile(r"^[a-z0-9.-]{1,32}$")
# Nur diese beiden Formen (Vertrag Abschnitt 5); der Name nur aus Buchstaben und Ziffern.
MUSTER_PAYPAL = re.compile(
    r"^https://(?:paypal\.me|www\.paypal\.com/paypalme)/([A-Za-z0-9]{1,64})$")
# Die beiden Gestalten eines Rechteknotens, die in die Konsole duerfen.
MUSTER_EXTRA = re.compile(r"^freimarken\.extra\.([a-z0-9_]{1,32})\.([1-9][0-9]{0,3})$")
MUSTER_WELT = re.compile(r"^freimarken\.welt\.([a-z0-9_]{1,32})$")
MUSTER_TELEFON = re.compile(r"^[0-9 +()/-]{0,40}$")

PNG_ANFANG = bytes([0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A])
QR_HOECHSTENS = 512 * 1024

SCHLUESSEL_SHOP = "shop"

# app_settings des Managers.
EINSTELLUNG_TAKT = "shop.takt_an"
EINSTELLUNG_SERVER = "shop.server_id"
EINSTELLUNG_GEHEIMNIS = "shop.gutschein_geheimnis"

# Audit. Die Freischaltung beginnt mit "freimarken.": Sie gehoert zu einem Server und
# erscheint damit auf dessen Protokollseite (freimarken_service.protokollzeilen).
AKTION_EINSTELLUNGEN = "shop.einstellungen"
AKTION_SORTIMENT = "shop.sortiment"
AKTION_ZAHLUNG = "shop.zahlung"
AKTION_STORNO = "shop.storno"
AKTION_MELDEWEG = "shop.meldeweg"
AKTION_FREISCHALTUNG = "freimarken.freischaltung"

# EIN SCHLOSS ZWISCHEN STORNO UND VERTRAGSBESTAETIGUNG [Fund manager_web-3, 29.11.2026].
# Der Takt prueft "nicht storniert", sendet die Mail per SMTP (einige Sekunden) und
# setzt erst danach vertragsmail_am. Ein Storno in diesem Fenster traf seine Zeile, und
# der Kaeufer hielt eine Vertragsbestaetigung fuer eine stornierte Bestellung in der
# Hand. Ein threading.Lock reicht, weil Takt und Seite in EINEM Prozess laufen (der
# Planer startet im lifespan). storniere haelt es um sein UPDATE, der Takt von der
# frischen Pruefung bis zum gesetzten vertragsmail_am.
SCHLOSS_VERTRAG = threading.Lock()


class ShopFehler(Exception):
    """Der Text geht an den Nutzer - deutsch und ohne Innereien."""


# ------------------------------------------------------------------- Dateien

def _yaml(pfad: Path) -> dict[str, Any]:
    import yaml

    try:
        geladen = yaml.safe_load(pfad.read_text(encoding="utf-8")) or {}
    except (OSError, yaml.YAMLError) as fehler:
        raise ShopFehler("Die Datei " + pfad.name + " ist nicht lesbar.") from fehler
    if not isinstance(geladen, dict):
        raise ShopFehler("Die Datei " + pfad.name + " hat nicht die erwartete Form.")
    return geladen


def vorgabe() -> dict[str, Any]:
    """Die Werksvorgabe aus app/assets/shop_vorgabe.yml."""
    return _yaml(PFAD_VORGABE)


def mailtexte() -> dict[str, Any]:
    """Die Mailtexte aus app/assets/shop_mails.yml."""
    return _yaml(PFAD_MAILS)


def art_name(art: str) -> str:
    """Der Name einer Artikelart fuer Mail und ntfy - aus der Mailtextdatei."""
    try:
        namen = mailtexte().get("art_namen") or {}
    except ShopFehler:
        namen = {}
    return str(namen.get(art) or art)


def stufen() -> list[str]:
    """Die Rangfolge der Mitgliedsstufen, niedrigste zuerst."""
    roh = vorgabe().get("stufen") or []
    return [str(s) for s in roh if MUSTER_STUFE.match(str(s))]


def frist_storniert_tage() -> int:
    fristen = vorgabe().get("fristen") or {}
    try:
        return max(1, int(fristen.get("storniert_loeschen_tage", 30)))
    except (TypeError, ValueError):
        return 30


def frist_belege_jahre() -> int:
    """[44m-n] Volle Jahre Aufbewahrung nach dem Ende des Zahlungsjahres - 0 heisst aus."""
    fristen = vorgabe().get("fristen") or {}
    try:
        return min(30, max(0, int(fristen.get("belege_aufbewahren_jahre", 10))))
    except (TypeError, ValueError):
        return 10


def belege_grenze(jetzt: datetime, jahre: int) -> datetime:
    """[44m-n] Wer VOR diesem Zeitpunkt bezahlt hat, dessen Aufbewahrung ist um: bezahlt
    2026, aufzubewahren bis Ende 2036, frei ab dem 1.1.2037. Ein Tag Abzug faengt den
    Jahreswechsel der Ortszeit ab (UTC-Zeiten); eine Zahlung geht nie zu frueh. Dieselbe
    Regel steht in der Spielerseite (shop.belege_grenze), tests/test_shop_belegfrist_m44.py
    haelt beide gleich."""
    return datetime(jetzt.year - jahre, 1, 1, tzinfo=jetzt.tzinfo) - timedelta(days=1)


def erinnerung_tage() -> int:
    """Tage vor dem Ende einer Mitgliedschaft fuer die Mail "erinnerung" - 0 heisst keine."""
    fristen = vorgabe().get("fristen") or {}
    try:
        return min(30, max(0, int(fristen.get("erinnerung_tage", 7))))
    except (TypeError, ValueError):
        return 7


def ablaufmail_hoechstens_tage() -> int:
    """Wie lange nach dem Ende die Mail "abgelaufen" noch hinausgeht (1 bis 30)."""
    fristen = vorgabe().get("fristen") or {}
    try:
        return min(30, max(1, int(fristen.get("ablaufmail_hoechstens_tage", 3))))
    except (TypeError, ValueError):
        return 3


_PLATZHALTER = re.compile(r"\{([a-z_]+)\}")


def setze_ein(vorlage: str, werte: dict[str, Any]) -> str:
    """Platzhalter ``{name}`` durch Werte ersetzen - und sonst nichts.

    Kein ``str.format``: Das kennt ``{x.__class__}`` und Feldzugriffe, und ein Wert aus
    einer Bestellung soll nie mehr sein als Text. Ein unbekannter Platzhalter bleibt
    stehen, wie er ist - eine Luecke in der Mail ist besser als ein Absturz im Takt.
    """
    def ersetze(treffer: re.Match) -> str:
        name = treffer.group(1)
        return str(werte[name]) if name in werte else treffer.group(0)

    return _PLATZHALTER.sub(ersetze, str(vorlage or ""))


# ------------------------------------------------------------------- Geld

def betrag_text(cent: Any) -> str:
    """10,00 EUR - so steht ein Betrag in Mail, ntfy und auf der Seite."""
    try:
        wert = int(cent)
    except (TypeError, ValueError):
        wert = 0
    euro, rest = divmod(abs(wert), 100)
    return ("-" if wert < 0 else "") + str(euro) + "," + str(rest).zfill(2) + " EUR"


def cent_aus_text(roh: Any) -> int:
    """Ein Betrag aus dem Formular in Cent: 10, 10,5, 10.50 oder 10,00 EUR.

    Wirft bei allem anderen - auch bei einem Minus. Ein Preis ist nie negativ.
    """
    inhalt = str(roh or "").strip().upper().removesuffix("EUR").strip()
    treffer = re.fullmatch(r"(\d{1,6})(?:[.,](\d{1,2}))?", inhalt)
    if treffer is None:
        raise ShopFehler("Ein Betrag ist eine Zahl wie 10 oder 10,50.")
    cent = int(treffer.group(1)) * 100
    if treffer.group(2):
        cent += int(treffer.group(2).ljust(2, "0"))
    return cent


def paypal_name(link: str) -> str | None:
    """Der Name aus einem gueltigen PayPal.me-Link - oder None."""
    treffer = MUSTER_PAYPAL.match(str(link or "").strip())
    return treffer.group(1) if treffer else None


def zahllink(link: str, cent: Any) -> str:
    """Der Link mit Betrag (paypal.me/<name>/<betrag>EUR) - leer, wenn der Link nicht passt.

    Aus dem GEPRUEFTEN Namen gebaut und immer in der Form paypal.me, auch wenn der
    Betreiber die lange Form eingetragen hat: Dieselbe Zeile zeigt die Spielerseite unter
    /shop/bestellungen (spielerseite/shop.py zahllink), und Mail und Seite nennen so
    denselben Link.
    """
    name = paypal_name(link)
    if name is None:
        return ""
    try:
        wert = int(cent)
    except (TypeError, ValueError):
        return ""
    euro, rest = divmod(max(wert, 0), 100)
    betrag = str(euro) if rest == 0 else str(euro) + "." + str(rest).zfill(2)
    return "https://paypal.me/" + name + "/" + betrag + "EUR"


# ----------------------------------------------------------- Gutscheincodes

def normalisiere_code(eingabe: str) -> str:
    """Gross, ohne Leerzeichen und Striche - genau wie /gutschein im Plugin."""
    return "".join(str(eingabe or "").upper().split()).replace("-", "")


def ist_code(code: str) -> bool:
    return len(code) == CODE_LAENGE and all(z in ALPHABET for z in code)


def code_hash(code: str, geheimnis: bytes | None = None) -> str:
    """Der Hash, den das Plugin bekommt (Vertrag 10): ueber die ASCII-Form des
    normalisierten Codes, hex klein - mit dem Codegeheimnis des Servers HMAC-SHA256 [S48],
    ohne SHA-256 wie bisher."""
    from app.services import code_geheimnis_service

    normal = normalisiere_code(code)
    if not ist_code(normal):
        raise ShopFehler("Ein Gutscheincode hat 16 Zeichen aus dem Alphabet.")
    return code_geheimnis_service.hash_hex(geheimnis, normal)


def code_formen(code: str, geheimnis: bytes | None = None) -> list[str]:
    """Jede Form, in der der Hash beim Plugin stehen darf - erst die neue, dann SHA-256.
    Ein Beleg aus der Zeit vor dem Geheimnis bleibt so gueltig [S48]."""
    formen = [code_hash(code, geheimnis)]
    if geheimnis:
        formen.append(code_hash(code))
    return formen


def passt_code_hash(vorhanden, code: str, geheimnis: bytes | None = None) -> bool:
    """Steht beim Plugin der Hash dieses Codes - in einer seiner Formen? Zeitkonstant."""
    from app.services import code_geheimnis_service

    treffer = [code_geheimnis_service.gleich(vorhanden, form)
               for form in code_formen(code, geheimnis)]
    return any(treffer)


def anzeigeform(code: str) -> str:
    """Vier Vierergruppen mit Strich: ABCD-EFGH-JKLM-NPQR."""
    normal = normalisiere_code(code)
    return "-".join(normal[i:i + 4] for i in range(0, len(normal), 4))


def leite_code_ab(geheimnis: bytes, nummer: str) -> str:
    """Der Gutscheincode zu einer Bestellnummer - immer derselbe, ohne Ablage.

    HMAC-SHA256 und nicht ein blosser Hash der Nummer: Die Nummer steht in Audit, Mail
    und auf der Seite. Ohne Geheimnis rechnete jeder, der sie kennt, den Code aus.

    Die ersten 80 Bit des HMAC werden in 16 Gruppen zu 5 Bit zerlegt. 5 Bit sind genau
    32 Moeglichkeiten - so viele Zeichen hat das Alphabet. Jedes Zeichen ist damit
    gleich wahrscheinlich; ein Modulo ueber eine andere Zahl haette einige bevorzugt.
    """
    if not geheimnis:
        raise ShopFehler("Ohne Geheimnis gibt es keinen Gutscheincode.")
    if not MUSTER_NUMMER.match(str(nummer or "")):
        raise ShopFehler("Keine Bestellnummer der Form FM-XXXXXXXX.")
    pruefsumme = hmac.new(geheimnis, nummer.encode("ascii"), hashlib.sha256).digest()
    zahl = int.from_bytes(pruefsumme[:10], "big")
    zeichen = []
    for stelle in range(CODE_LAENGE):
        verschiebung = 5 * (CODE_LAENGE - 1 - stelle)
        zeichen.append(ALPHABET[(zahl >> verschiebung) & 31])
    return "".join(zeichen)


def _einstellung(db: Session, schluessel: str) -> AppSetting | None:
    return db.scalar(select(AppSetting).where(AppSetting.key == schluessel))


def _setze_einstellung(db: Session, schluessel: str, wert: str | None) -> None:
    from app.services.app_setting_service import _set_or_clear

    _set_or_clear(db, schluessel, wert)


def gutschein_geheimnis(db: Session) -> bytes:
    """Das Geheimnis der Codeableitung - beim ersten Gebrauch erzeugt, per DPAPI abgelegt.

    NIE STILL ERSETZT: Ist der abgelegte Wert nicht mehr zu entschluesseln (Datenbank
    auf einen anderen Rechner kopiert), wirft diese Funktion. Ein neues Geheimnis
    ergaebe neue Codes, deren Hash beim Plugin nicht steht - die Mail verspraeche einen
    Code, der nicht einloesbar ist.
    """
    from app.services import ai_secret_service

    zeile = _einstellung(db, EINSTELLUNG_GEHEIMNIS)
    if zeile is not None and zeile.value:
        try:
            klartext = ai_secret_service.entschluessele(zeile.value)
        except ai_secret_service.GeheimnisFehler as fehler:
            raise ShopFehler("Das Gutscheingeheimnis ist nicht lesbar: " + str(fehler)
                             + " Neue Gutscheincodes gibt es erst, wenn das geklärt ist."
                             ) from fehler
        return bytes.fromhex(klartext)
    neu = secrets.token_bytes(32)
    try:
        abgelegt = ai_secret_service.verschluessele(neu.hex())
    except ai_secret_service.GeheimnisFehler as fehler:
        raise ShopFehler(str(fehler)) from fehler
    _setze_einstellung(db, EINSTELLUNG_GEHEIMNIS, abgelegt)
    return neu


# ------------------------------------------------------------------- Rechte

def zerlege_rechte(roh: Any) -> list[str]:
    """Die Rechteknoten eines Artikels - als Liste, jede Zeile geprueft. Wirft.

    Nur zwei Gestalten kommen durch: ``freimarken.extra.<zuschlag>.<zahl>`` mit einem
    Zuschlag, den das Plugin liest, und ``freimarken.welt.<welt>``. Freitext erreicht so
    nie die Konsole.
    """
    from app.services.freimarken_mitglied_service import MitgliedFehler, zuschlaege

    if isinstance(roh, (list, tuple)):
        teile = [str(t).strip() for t in roh]
    else:
        teile = str(roh or "").replace(",", " ").split()
    try:
        gueltig = zuschlaege()
    except MitgliedFehler as fehler:
        raise ShopFehler(str(fehler)) from fehler
    raus: list[str] = []
    for knoten in teile:
        if not knoten:
            continue
        extra = MUSTER_EXTRA.match(knoten)
        if extra is not None:
            if extra.group(1) not in gueltig:
                raise ShopFehler("'" + extra.group(1) + "' ist kein Zuschlag, den das "
                                 "Plugin liest. Es gibt: " + ", ".join(sorted(gueltig)) + ".")
        elif MUSTER_WELT.match(knoten) is None:
            raise ShopFehler(
                "'" + knoten[:60] + "' ist kein erlaubtes Recht. Erlaubt sind "
                "freimarken.extra.<zuschlag>.<zahl> und freimarken.welt.<welt>.")
        if knoten not in raus:
            raus.append(knoten)
    if len(" ".join(raus)) > 300:
        raise ShopFehler("Die Rechte sind zusammen länger als 300 Zeichen.")
    return raus


def premium_welten(db: Session) -> set[str]:
    """Die Welten mit ``premium: true`` in der config.yml des Shop-Servers. Wirft.

    Gelesen wie das Plugin (Weltenliste.premium): Eine fehlende oder leere Zeile heisst
    offen, ``true`` heisst Mitgliederwelt, und ein anderes Wort gilt dort als ZU - also
    auch hier als Mitgliederwelt. Nur ueber ``freimarken.welt.<welt>`` einer solchen Welt
    laesst das Plugin jemanden hinein; ein Recht fuer eine andere Welt wirkt nie.
    """
    import yaml

    from app.services import freimarken_service

    server = shop_server(db)
    if server is None:
        raise ShopFehler("Ein Weltrecht (freimarken.welt.<welt>) lässt sich erst speichern, "
                         "wenn ein Shop-Server gewählt ist - gegen die Welten in dessen "
                         "config.yml wird es geprüft.")
    try:
        geladen = yaml.safe_load(freimarken_service.lies_datei(
            server, freimarken_service.PFAD_CONFIG)) or {}
    except (OSError, ValueError, yaml.YAMLError) as fehler:
        raise ShopFehler("Die config.yml des Shop-Servers " + server.name + " ist nicht "
                         "lesbar - ein Weltrecht lässt sich so nicht prüfen.") from fehler
    welten = geladen.get("welten") if isinstance(geladen, dict) else None
    raus: set[str] = set()
    for name, eintrag in (welten.items() if isinstance(welten, dict) else []):
        wert = eintrag.get("premium") if isinstance(eintrag, dict) else None
        if wert is None or wert is False:
            continue
        raus.add(str(name))
    return raus


def _pruefe_welten(rechte: list[str], premiumwelten: Callable[[], set[str]] | None) -> None:
    """Jedes Weltrecht muss eine Welt mit premium: true nennen - sonst wirft es.

    ``premiumwelten`` wird nur gerufen, wenn ein Weltrecht dasteht: Ein Artikel ohne
    Welt braucht weder Shop-Server noch config.yml. ``None`` heisst: nicht pruefen (die
    Werksvorgabe beim Saeen). Beim FREISCHALTEN wird hier nie geprueft - die Lieferung
    haengt sonst am Lesen einer Datei.
    """
    namen = [treffer.group(1) for treffer in map(MUSTER_WELT.match, rechte) if treffer]
    if not namen or premiumwelten is None:
        return
    gueltig = premiumwelten()
    for name in namen:
        if name not in gueltig:
            raise ShopFehler("'" + name + "' ist keine Welt mit premium: true in der "
                             "config.yml des Shop-Servers. Es gibt: "
                             + (", ".join(sorted(gueltig)) or "keine") + ".")


# ---------------------------------------------------------- Einstellungen der Seite

SPALTEN_EINSTELLUNGEN = (
    "offen", "paypal_link", "bearbeitungszeit", "monatskosten_cent", "max_offene",
    "kaffee_min_cent", "kaffee_max_cent", "fassung", "postfach_bereit", "betreiber_name",
    "betreiber_anschrift", "betreiber_mail", "betreiber_telefon")


def lies_shop_einstellungen() -> dict[str, Any] | None:
    """Die Zeile 'shop' aus shop_einstellungen - ohne das Bild selbst. None: keine Zeile."""
    zeilen = sdb.lies(
        "SELECT " + ", ".join(SPALTEN_EINSTELLUNGEN) + ", qr_geaendert_am, geaendert_am, "
        "LENGTH(qr_png) AS qr_groesse FROM shop_einstellungen "
        "WHERE schluessel = :schluessel", {"schluessel": SCHLUESSEL_SHOP}, grenze=1)
    return zeilen[0] if zeilen else None


def stelle_einstellungen_sicher() -> bool:
    """Die Zeile 'shop' anlegen, wenn sie fehlt - geschlossen und mit der Werksvorgabe.

    True heisst: neu angelegt. Der Shop ist danach ZU (offen 0, fassung leer,
    postfach_bereit 0), denn jede dieser drei Bedingungen gehoert dem Betreiber.
    """
    if lies_shop_einstellungen() is not None:
        return False
    werks = vorgabe().get("einstellungen") or {}
    werte = {
        "schluessel": SCHLUESSEL_SHOP, "offen": 0, "paypal_link": "",
        "bearbeitungszeit": str(werks.get("bearbeitungszeit") or "")[:80],
        "monatskosten_cent": int(werks.get("monatskosten_cent") or 0),
        "max_offene": int(werks.get("max_offene") or 3),
        "kaffee_min_cent": int(werks.get("kaffee_min_cent") or 100),
        "kaffee_max_cent": int(werks.get("kaffee_max_cent") or 10000),
        "fassung": "", "postfach_bereit": 0, "betreiber_name": "",
        "betreiber_anschrift": "", "betreiber_mail": "", "betreiber_telefon": "",
        "jetzt": sdb.fuer_datenbank(),
    }
    sdb.schreibe(
        "INSERT INTO shop_einstellungen (schluessel, offen, paypal_link, qr_png, "
        "qr_geaendert_am, bearbeitungszeit, monatskosten_cent, max_offene, "
        "kaffee_min_cent, kaffee_max_cent, fassung, postfach_bereit, betreiber_name, "
        "betreiber_anschrift, betreiber_mail, betreiber_telefon, geaendert_am) VALUES "
        "(:schluessel, :offen, :paypal_link, NULL, NULL, :bearbeitungszeit, "
        ":monatskosten_cent, :max_offene, :kaffee_min_cent, :kaffee_max_cent, :fassung, "
        ":postfach_bereit, :betreiber_name, :betreiber_anschrift, :betreiber_mail, "
        ":betreiber_telefon, :jetzt)", werte)
    return True


def _ganz(werte: dict[str, Any], feld: str, unten: int, oben: int, wort: str) -> int:
    roh = str(werte.get(feld) if werte.get(feld) is not None else "").strip()
    try:
        zahl = int(roh)
    except ValueError as fehler:
        raise ShopFehler(wort + " ist eine ganze Zahl.") from fehler
    if not unten <= zahl <= oben:
        raise ShopFehler(wort + " liegt zwischen " + str(unten) + " und " + str(oben) + ".")
    return zahl


def _text(werte: dict[str, Any], feld: str, laenge: int, wort: str, *,
          mehrzeilig: bool = False) -> str:
    inhalt = str(werte.get(feld) or "").strip()
    if not mehrzeilig and any(z in inhalt for z in "\r\n"):
        raise ShopFehler(wort + " ist eine Zeile.")
    if len(inhalt) > laenge:
        raise ShopFehler(wort + " hat höchstens " + str(laenge) + " Zeichen.")
    return inhalt


# Haeufige Schreibweisen DERSELBEN Adresse paypal.me/<name> (www., http, ohne Schema,
# Schraegstrich am Ende) werden zur erlaubten Form - der Betreiber soll nicht an einem "www."
# scheitern [22.12.2026]. Nur der Rechner paypal.me, der Name bleibt wie getippt.
_PAYPAL_SCHREIBWEISE = re.compile(
    r"^(?:https?://)?(?:www\.)?paypal\.me/([A-Za-z0-9]{1,64})/?$", re.IGNORECASE)


def _paypal_glaetten(link: str) -> str:
    treffer = _PAYPAL_SCHREIBWEISE.match(link or "")
    return "https://paypal.me/" + treffer.group(1) if treffer else link


def pruefe_shop_einstellungen(werte: dict[str, Any]) -> dict[str, Any]:
    """Die Felder des Formulars als fertige Spaltenwerte. Wirft mit einem Satz."""
    from app.services.meldung_service import ist_mailadresse

    paypal = _paypal_glaetten(_text(werte, "paypal_link", 200, "Der PayPal-Link"))
    if paypal and paypal_name(paypal) is None:
        raise ShopFehler("Der PayPal-Link hat nur zwei erlaubte Formen: "
                         "https://paypal.me/<name> oder https://www.paypal.com/paypalme/<name>,"
                         " der Name nur aus Buchstaben und Ziffern.")
    fassung = _text(werte, "fassung", 32, "Die Fassung")
    if fassung and fassung not in fassungen():
        raise ShopFehler("Diese Fassung der Rechtstexte gilt auf der Spielerseite nicht: Sie "
                         "steht nicht in spielerseite/recht/freigaben.json, oder ihr Ordner "
                         "weicht von den Hashes der Freigabe ab.")
    kaffee_min = cent_aus_text(werte.get("kaffee_min") or "0")
    kaffee_max = cent_aus_text(werte.get("kaffee_max") or "0")
    if kaffee_min < 100:
        raise ShopFehler("Die Kaffeekasse beginnt bei mindestens 1,00 EUR.")
    if kaffee_max < kaffee_min:
        raise ShopFehler("Die Obergrenze der Kaffeekasse liegt unter der Untergrenze.")
    betreiber_mail = _text(werte, "betreiber_mail", 254, "Die Mail des Betreibers")
    if betreiber_mail and not ist_mailadresse(betreiber_mail):
        raise ShopFehler("Die Mail des Betreibers ist keine Mailadresse.")
    telefon = _text(werte, "betreiber_telefon", 40, "Die Telefonnummer")
    if not MUSTER_TELEFON.match(telefon):
        raise ShopFehler("Die Telefonnummer besteht aus Ziffern, Leerzeichen und + ( ) / -.")
    return {
        "offen": 1 if str(werte.get("offen") or "").strip().lower() in
        ("1", "true", "on", "ja") else 0,
        "paypal_link": paypal,
        "bearbeitungszeit": _text(werte, "bearbeitungszeit", 80, "Die Bearbeitungszeit"),
        "monatskosten_cent": cent_aus_text(werte.get("monatskosten") or "0"),
        "max_offene": _ganz(werte, "max_offene", 1, 50, "Die Zahl offener Bestellungen"),
        "kaffee_min_cent": kaffee_min,
        "kaffee_max_cent": kaffee_max,
        "fassung": fassung,
        "betreiber_name": _text(werte, "betreiber_name", 120, "Der Name des Betreibers"),
        "betreiber_anschrift": _text(werte, "betreiber_anschrift", 300,
                                     "Die Anschrift", mehrzeilig=True),
        "betreiber_mail": betreiber_mail,
        "betreiber_telefon": telefon,
    }


def speichere_shop_einstellungen(werte: dict[str, Any]) -> dict[str, Any]:
    """Pruefen, dann schreiben. ``postfach_bereit`` und das Bild beruehrt dieses Formular
    nicht - das eine setzt nur die Testmail, das andere nur der Upload."""
    gepruefte = pruefe_shop_einstellungen(werte)
    stelle_einstellungen_sicher()
    satz = ("UPDATE shop_einstellungen SET "
            + ", ".join(spalte + " = :" + spalte for spalte in gepruefte)
            + ", geaendert_am = :jetzt WHERE schluessel = :schluessel")
    sdb.schreibe(satz, {**gepruefte, "jetzt": sdb.fuer_datenbank(),
                        "schluessel": SCHLUESSEL_SHOP})
    return gepruefte


IMPRESSUM_HOECHSTENS = 4000


def lies_impressum() -> str:
    """Der eigene Text fuer /impressum - "" ohne einen. Dann gilt die Kopie der Hauptseite."""
    zeilen = sdb.lies("SELECT inhalt FROM impressum WHERE schluessel = 'seite'", grenze=1)
    return str(zeilen[0]["inhalt"]) if zeilen else ""


def speichere_impressum(text: str) -> None:
    sauber = "\n".join(zeile.rstrip() for zeile in str(text or "").splitlines()).strip()
    if len(sauber) > IMPRESSUM_HOECHSTENS:
        raise ShopFehler("Das Impressum hat höchstens " + str(IMPRESSUM_HOECHSTENS)
                         + " Zeichen.")
    schreibe_impressum("seite", sauber)


def schreibe_impressum(schluessel: str, text: str) -> None:
    """Die Zeile 'seite' (eigener Text) oder 'haupt' (Kopie der Hauptseite) ersetzen."""
    sdb.schreibe_alle([
        ("DELETE FROM impressum WHERE schluessel = :schluessel", {"schluessel": schluessel}),
        ("INSERT INTO impressum (schluessel, inhalt, geaendert_am) VALUES "
         "(:schluessel, :inhalt, :jetzt)",
         {"schluessel": schluessel, "inhalt": text, "jetzt": sdb.fuer_datenbank()})])


def setze_postfach_bereit(bereit: bool) -> tuple[bool, str]:
    """``postfach_bereit`` setzen - nach einer angekommenen Testmail oder einer Aenderung."""
    try:
        stelle_einstellungen_sicher()
        sdb.schreibe("UPDATE shop_einstellungen SET postfach_bereit = :bereit, "
                     "geaendert_am = :jetzt WHERE schluessel = :schluessel",
                     {"bereit": 1 if bereit else 0, "jetzt": sdb.fuer_datenbank(),
                      "schluessel": SCHLUESSEL_SHOP})
    except (sdb.SpielerseiteDbFehler, ShopFehler) as fehler:
        return False, str(fehler)
    return True, ""


def ist_png(daten: bytes) -> bool:
    return isinstance(daten, (bytes, bytearray)) and bytes(daten[:8]) == PNG_ANFANG


def setze_qr(daten: bytes) -> None:
    """Das QR-Bild ablegen: nur PNG (Magic Bytes) und hoechstens QR_HOECHSTENS Bytes.

    Kein SVG: Ein SVG ist ein Dokument mit Skript und liefe auf der Seite unter ihrer
    eigenen Herkunft.
    """
    if not daten:
        raise ShopFehler("Es kam keine Datei an.")
    if len(daten) > QR_HOECHSTENS:
        raise ShopFehler("Das Bild ist größer als " + str(QR_HOECHSTENS // 1024) + " KB.")
    if not ist_png(daten):
        raise ShopFehler("Nur PNG - die Datei beginnt nicht mit der PNG-Kennung.")
    stelle_einstellungen_sicher()
    jetzt = sdb.fuer_datenbank()
    sdb.schreibe("UPDATE shop_einstellungen SET qr_png = :bild, qr_geaendert_am = :jetzt, "
                 "geaendert_am = :jetzt WHERE schluessel = :schluessel",
                 {"bild": bytes(daten), "jetzt": jetzt, "schluessel": SCHLUESSEL_SHOP})


def lies_qr() -> bytes | None:
    zeilen = sdb.lies("SELECT qr_png FROM shop_einstellungen WHERE schluessel = :schluessel",
                      {"schluessel": SCHLUESSEL_SHOP}, grenze=1)
    if not zeilen or zeilen[0].get("qr_png") is None:
        return None
    daten = bytes(zeilen[0]["qr_png"])
    return daten if ist_png(daten) else None


# ------------------------------------------------------------------- Rechtstexte

def freigaben() -> dict[str, dict[str, str]]:
    """Die Tafel aus ``PFAD_FREIGABEN``: Fassung -> {Datei: SHA-256}. Fehlt die Datei oder
    hat ein Eintrag nicht die Form, gilt er nicht - wie auf der Seite."""
    import json

    try:
        roh = json.loads(PFAD_FREIGABEN.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return {}
    eintraege = roh.get("fassungen") if isinstance(roh, dict) else None
    raus: dict[str, dict[str, str]] = {}
    for name, tafel in (eintraege.items() if isinstance(eintraege, dict) else []):
        if isinstance(tafel, dict) and all(
                isinstance(summe, str) and MUSTER_HASH.fullmatch(summe)
                for summe in tafel.values()):
            raus[str(name)] = {str(datei): summe for datei, summe in tafel.items()}
    return raus


def fassung_gilt(fassung: str | None) -> bool:
    """Gilt diese Fassung auf der Spielerseite? Dieselbe Regel wie dort
    (``spielerseite/rechtstexte.fassung_gilt``): Name in Form, nicht 'entwurf', in der
    Tafel, im Ordner GENAU die Dateien der Tafel, und jede mit ihrem SHA-256.

    Bot der Manager einen kopierten, noch nicht eingetragenen Ordner an, meldete er
    "gespeichert", und die Seite bliebe still zu - und die Vertragsbestaetigung trueg
    Texte, die nie freigegeben waren.
    """
    name = str(fassung or "")
    # Wie die Seite: das erste Zeichen eine Ziffer oder ein Buchstabe.
    if (not MUSTER_FASSUNG.match(name) or not name[:1].isalnum() or name == ENTWURF
            or ".." in name):
        return False
    tafel = freigaben().get(name)
    if not tafel or set(tafel) != set(RECHT_DATEIEN):
        return False
    ordner = RECHT_ORDNER / name
    try:
        if not ordner.is_dir():
            return False
        if {p.name for p in ordner.iterdir() if p.is_file()} != set(tafel):
            return False
        return all(hashlib.sha256((ordner / datei).read_bytes()).hexdigest() == summe
                   for datei, summe in tafel.items())
    except OSError:
        return False


def fassungen() -> list[str]:
    """Die Fassungen, die auf der Seite gelten (``fassung_gilt``) - nur die bietet die
    Shop-Seite an. Neueste (nach Namen) zuerst."""
    return sorted((name for name in freigaben() if fassung_gilt(name)), reverse=True)


def rechtstexte(fassung: str, platzhalter: dict[str, Any]) -> list[tuple[str, str]]:
    """Die drei Texte einer Fassung, Platzhalter eingesetzt. Wirft, wenn einer fehlt.

    DIESELBEN Dateien wie auf der Seite: Ein zweiter Rechtstext im Manager liefe
    auseinander, und die Vertragsbestaetigung naennte dann andere Bedingungen als die,
    denen der Kaeufer zugestimmt hat. Darum NUR eine Fassung, die gilt: Eine Datei, die
    nach der Freigabe geaendert wurde, geht nicht als Vertrag hinaus.
    """
    name = str(fassung or "")
    if not fassung_gilt(name):
        raise ShopFehler("Die Bestellung nennt die Fassung '" + name[:32] + "' der "
                         "Rechtstexte, und die gilt nicht: nicht in spielerseite/recht/"
                         "freigaben.json, oder eine Datei weicht vom Hash der Freigabe ab. "
                         "Ohne sie geht keine Vertragsbestätigung hinaus.")
    ordner = RECHT_ORDNER / name
    raus = []
    for datei in RECHT_DATEIEN:
        pfad = ordner / datei
        try:
            inhalt = pfad.read_text(encoding="utf-8")
        except OSError as fehler:
            raise ShopFehler("Der Rechtstext " + name + "/" + datei + " fehlt - ohne ihn "
                             "geht keine Vertragsbestätigung hinaus.") from fehler
        raus.append((datei, setze_ein(inhalt, platzhalter)))
    return raus


# ------------------------------------------------------------------- Sortiment

SPALTEN_SORTIMENT = ("artikel", "art", "name", "inhalt", "preis_cent", "goldmark", "tage",
                     "stufe", "rechte", "verschenkbar", "aktiv", "reihenfolge")


def lies_sortiment() -> list[dict[str, Any]]:
    return sdb.lies("SELECT " + ", ".join(SPALTEN_SORTIMENT) + ", geaendert_am "
                    "FROM shop_sortiment ORDER BY reihenfolge, artikel", grenze=500)


def _wahr(wert: Any) -> bool:
    if isinstance(wert, bool):
        return wert
    return str(wert or "").strip().lower() in ("1", "true", "on", "ja", "yes")


def pruefe_artikel(werte: dict[str, Any], *,
                   premiumwelten: Callable[[], set[str]] | None = None) -> dict[str, Any]:
    """Ein Artikel als fertige Spaltenwerte - jede Spalte geprueft. Wirft mit einem Satz.

    Je Art gelten andere Pflichten: Goldmark und Gutschein brauchen eine Goldmarkzahl,
    eine Mitgliedschaft Tage, eine Stufe und Rechte, die Kaffeekasse nichts davon. Was
    eine Art nicht braucht, wird LEER gespeichert (0 bzw. '') und nicht mitgeschleppt:
    Eine Goldmarkzahl an einer Mitgliedschaft liest sonst eines Tages jemand. Leer und
    nicht NULL, denn spielerseite/schema.py legt diese Spalten NOT NULL an.

    ``premiumwelten`` liefert die Welten, die ein Weltrecht nennen darf (beim Speichern
    auf /shop: ``premium_welten`` des Shop-Servers); ohne sie wird die Welt nicht
    abgeglichen.
    """
    artikel = str(werte.get("artikel") or "").strip()
    if not MUSTER_ARTIKEL.match(artikel):
        raise ShopFehler("Die Artikelkennung besteht aus a-z, 0-9 und _ (höchstens 32).")
    art = str(werte.get("art") or "").strip()
    if art not in ARTEN:
        raise ShopFehler("Die Art ist goldmark, gutschein, mitgliedschaft oder kaffeekasse.")
    name = _text(werte, "name", 80, "Der Name")
    if not name:
        raise ShopFehler("Ein Artikel braucht einen Namen.")
    inhalt = _text(werte, "inhalt", 500, "Der Inhalt", mehrzeilig=True)
    preis = (cent_aus_text(werte["preis"]) if "preis" in werte
             else int(werte.get("preis_cent") or 0))
    if art != "kaffeekasse" and preis < 100:
        raise ShopFehler("Ein Preis beginnt bei 1,00 EUR.")
    if art == "kaffeekasse":
        preis = 0
    goldmark = tage = 0
    stufe = ""
    rechte: list[str] = []
    if art in ("goldmark", "gutschein"):
        goldmark = _ganz(werte, "goldmark", 1, HOECHSTENS_GOLD, "Die Goldmark")
    if art == "mitgliedschaft":
        tage = _ganz(werte, "tage", 1, HOECHSTENS_TAGE, "Die Laufzeit in Tagen")
        stufe = str(werte.get("stufe") or "").strip()
        if stufe not in stufen():
            raise ShopFehler("Die Stufe ist eine aus der Werksvorgabe: "
                             + ", ".join(stufen()) + ".")
        rechte = zerlege_rechte(werte.get("rechte"))
        if not rechte:
            raise ShopFehler("Eine Mitgliedschaft ohne Rechte schaltet nichts frei.")
        _pruefe_welten(rechte, premiumwelten)
    return {
        "artikel": artikel, "art": art, "name": name, "inhalt": inhalt,
        "preis_cent": preis, "goldmark": goldmark, "tage": tage, "stufe": stufe,
        "rechte": " ".join(rechte),
        "verschenkbar": 1 if (_wahr(werte.get("verschenkbar"))
                              and art in ("goldmark", "mitgliedschaft")) else 0,
        "aktiv": 1 if _wahr(werte.get("aktiv")) else 0,
        "reihenfolge": _ganz(werte, "reihenfolge", 0, 9999, "Die Reihenfolge"),
    }


_SATZ_ARTIKEL_NEU = (
    "INSERT INTO shop_sortiment (artikel, art, name, inhalt, preis_cent, goldmark, tage, "
    "stufe, rechte, verschenkbar, aktiv, reihenfolge, geaendert_am) VALUES (:artikel, "
    ":art, :name, :inhalt, :preis_cent, :goldmark, :tage, :stufe, :rechte, :verschenkbar, "
    ":aktiv, :reihenfolge, :jetzt)")


def saeen_wenn_leer() -> int:
    """Die Werksvorgabe in ein LEERES Sortiment schreiben. Gibt die Zahl der Artikel.

    Nur bei leerem Sortiment, und in EINER Transaktion: Ein halb geschriebenes Sortiment
    waere nicht mehr leer, und der Rest kaeme nie nach.
    """
    if sdb.lies("SELECT artikel FROM shop_sortiment", grenze=1):
        return 0
    saetze = []
    jetzt = sdb.fuer_datenbank()
    for stelle, roh in enumerate(vorgabe().get("sortiment") or []):
        if not isinstance(roh, dict):
            raise ShopFehler("Ein Artikel der Werksvorgabe ist keine Zuordnung.")
        werte = dict(roh)
        werte.setdefault("aktiv", True)
        werte.setdefault("reihenfolge", (stelle + 1) * 10)
        gepruefte = pruefe_artikel(werte)
        saetze.append((_SATZ_ARTIKEL_NEU, {**gepruefte, "jetzt": jetzt}))
    sdb.schreibe_alle(saetze)
    return len(saetze)


def speichere_artikel(werte: dict[str, Any], *, neu: bool,
                      premiumwelten: Callable[[], set[str]] | None = None) -> dict[str, Any]:
    """Einen Artikel anlegen oder aendern. Die Kennung eines Artikels aendert sich nie:
    Bestellungen nennen sie, und eine umbenannte Kennung liesse sie ins Leere zeigen."""
    gepruefte = pruefe_artikel(werte, premiumwelten=premiumwelten)
    jetzt = sdb.fuer_datenbank()
    if neu:
        if sdb.lies("SELECT artikel FROM shop_sortiment WHERE artikel = :artikel",
                    {"artikel": gepruefte["artikel"]}, grenze=1):
            raise ShopFehler("Diesen Artikel gibt es schon.")
        sdb.schreibe(_SATZ_ARTIKEL_NEU, {**gepruefte, "jetzt": jetzt})
        return gepruefte
    spalten = [s for s in SPALTEN_SORTIMENT if s != "artikel"]
    zahl = sdb.schreibe(
        "UPDATE shop_sortiment SET " + ", ".join(s + " = :" + s for s in spalten)
        + ", geaendert_am = :jetzt WHERE artikel = :artikel", {**gepruefte, "jetzt": jetzt})
    if zahl != 1:
        raise ShopFehler("Diesen Artikel gibt es nicht.")
    return gepruefte


# ------------------------------------------------------- Einstellungen des Managers

def takt_an(db: Session) -> bool:
    """Laeuft der Shop-Takt? AB WERK AUS - er spricht mit Postfach, ntfy und Konsole."""
    zeile = _einstellung(db, EINSTELLUNG_TAKT)
    return bool(zeile is not None and str(zeile.value or "").lower() == "true")


def setze_takt(db: Session, an: bool) -> None:
    _setze_einstellung(db, EINSTELLUNG_TAKT, "true" if an else None)


def freimarken_server(db: Session) -> list:
    from app.models.server import Server

    return list(db.scalars(select(Server).where(Server.freimarken_enabled.is_(True))
                           .order_by(Server.name)))


def shop_server(db: Session):
    """Der Server, auf dem Freischaltung und Mitgliedschaft landen - oder None."""
    from app.models.server import Server

    zeile = _einstellung(db, EINSTELLUNG_SERVER)
    try:
        nummer = int(str(zeile.value)) if zeile is not None and zeile.value else None
    except ValueError:
        nummer = None
    if nummer is None:
        return None
    server = db.get(Server, nummer)
    return server if server is not None and server.freimarken_enabled else None


def setze_shop_server(db: Session, server_id: Any) -> None:
    from app.models.server import Server

    roh = str(server_id or "").strip()
    if not roh:
        _setze_einstellung(db, EINSTELLUNG_SERVER, None)
        return
    try:
        nummer = int(roh)
    except ValueError as fehler:
        raise ShopFehler("Der Shop-Server ist eine Servernummer.") from fehler
    server = db.get(Server, nummer)
    if server is None or not server.freimarken_enabled:
        raise ShopFehler("Der Shop-Server muss ein Freimarken-Server sein.")
    _setze_einstellung(db, EINSTELLUNG_SERVER, str(nummer))


# ------------------------------------------------------------------- Belege

def _jetzt() -> datetime:
    return datetime.now(timezone.utc)


def stand(beleg: ShopBestellung) -> str:
    """Der Stand, wie die Seite ihn zeigt - aus den Zeitstempeln gelesen."""
    if beleg.storniert_am is not None:
        return "storniert"
    if beleg.freigeschaltet_am is not None:
        return "freigeschaltet"
    if beleg.bezahlt_am is not None:
        return "bezahlt"
    return "eingegangen"


def zaehle_offene(db: Session) -> int:
    """Bestellungen, die noch etwas brauchen: weder storniert noch freigeschaltet.

    Ein Storno mit aufgegebener Stornomail zaehlt NICHT mit, auch wenn ``liste_belege``
    es unter "nur offene" zeigt: Es ist keine offene Bestellung, und die Zahl im Menue
    sagt offene Bestellungen an.
    """
    from sqlalchemy import func

    return int(db.scalar(select(func.count()).select_from(ShopBestellung).where(
        ShopBestellung.storniert_am.is_(None),
        ShopBestellung.freigeschaltet_am.is_(None))) or 0)


def liste_erklaerungen(db: Session, grenze: int = 50) -> list[ShopErklaerung]:
    """Widerrufe und Kuendigungen fuer /bestellungen, die neuesten zuerst."""
    return list(db.scalars(select(ShopErklaerung).order_by(
        ShopErklaerung.eingegangen_am.desc()).limit(grenze)))


def liste_belege(db: Session, *, nur_offene: bool = False,
                 grenze: int = 300) -> list[ShopBestellung]:
    """Die Belege fuer /bestellungen, die neuesten zuerst.

    "NUR OFFENE" ZEIGT, WAS DEN BETREIBER BRAUCHT: die offenen Bestellungen und dazu jedes
    Storno, dessen Stornomail der Takt aufgegeben hat. Die Meldung dazu schickt ihn unter
    Bestellungen zu Grund, Adresse und "Stornomail erneut versuchen" - stuenden die nur
    unter "Alle zeigen", laese er dort "Keine offenen Bestellungen". Ein Storno mit
    gesendeter oder noch laufender Mail braucht ihn nicht. Dazu alles, wo Geld von PayPal
    unterwegs oder zu klaeren ist - auch zu einem Storno.

    EIN RIEGEL, ``storno_fehlversuche >= GRENZE_VERSUCHE``: Er sagt "storniert" und "nicht
    gesendet" mit (siehe ``stornomail_erneut``).
    """
    from app.services import shop_takt_service as takt
    from app.services import zahlung_takt_service

    abfrage = select(ShopBestellung)
    if nur_offene:
        abfrage = abfrage.where(
            (ShopBestellung.storniert_am.is_(None)
             & ShopBestellung.freigeschaltet_am.is_(None))
            | (ShopBestellung.storno_fehlversuche >= takt.GRENZE_VERSUCHE)
            | ShopBestellung.nummer.in_(zahlung_takt_service.ungeklaerte()))
    return list(db.scalars(abfrage.order_by(ShopBestellung.eingelesen_am.desc(),
                                            ShopBestellung.nummer).limit(grenze)))


def bestaetige_zahlung(db: Session, nummer: str, user_id: int) -> tuple[bool, str]:
    """Der Super-Admin bestaetigt den Zahlungseingang - und wird dabei VERMERKT.

    Seine ``user_id`` steht an der Bestellung, denn mit ihr sendet der Takt spaeter die
    Freischaltung an die Konsole. So prueft ``process_service`` an der Sendestelle
    weiter seine Stufe; ein Senden ohne Nutzer ginge daran vorbei.

    BEDINGT GESCHRIEBEN: nur, wenn sie weder bezahlt noch storniert ist. Zwei Klicks
    zugleich bestaetigen also einmal, und der zweite bekommt eine eigene Antwort.

    Unter ``SCHLOSS_VERTRAG``: Solange der Zahlungstakt Geld ueber PayPal einzieht, wartet die
    Bestaetigung - und ist dessen Ausgang offen, wird sie abgelehnt, sonst zahlte der Kaeufer
    doppelt.
    """
    from app.services import zahlung_takt_service

    if not MUSTER_NUMMER.match(str(nummer or "")):
        return False, "Keine Bestellnummer der Form FM-XXXXXXXX."
    with SCHLOSS_VERTRAG:
        if zahlung_takt_service.geld_unterwegs(db, nummer):
            return False, ("Zu dieser Bestellung läuft gerade eine Zahlung über PayPal. Ihr "
                           "Ausgang steht noch nicht fest, bitte abwarten.")
        ergebnis = db.execute(update(ShopBestellung).where(
            ShopBestellung.nummer == nummer,
            ShopBestellung.bezahlt_am.is_(None),
            ShopBestellung.storniert_am.is_(None),
        ).values(bezahlt_am=_jetzt(), bezahlt_von_user_id=int(user_id), letzter_fehler=""))
        db.commit()
    if ergebnis.rowcount != 1:
        return False, ("Diese Bestellung ist schon bezahlt, storniert oder unbekannt - "
                       "es hat sich nichts geändert.")
    return True, ("Zahlung bestätigt. Der Takt sendet zuerst die Vertragsbestätigung "
                  "und schaltet danach frei.")


def storniere(db: Session, nummer: str, user_id: int) -> tuple[bool, str]:
    """Stornieren - nur, solange noch keine Vertragsbestaetigung hinaus ist.

    Danach ist der Vertrag bestaetigt und die Freischaltung unterwegs; ein Storno an
    dieser Stelle liesse Goldmark gebucht und die Bestellung "storniert" stehen.

    Unter ``SCHLOSS_VERTRAG``: Waehrend der Takt die Vertragsbestaetigung sendet, wartet
    das Storno - und trifft danach keine Zeile mehr.
    """
    if not MUSTER_NUMMER.match(str(nummer or "")):
        return False, "Keine Bestellnummer der Form FM-XXXXXXXX."
    with SCHLOSS_VERTRAG:
        ergebnis = db.execute(update(ShopBestellung).where(
            ShopBestellung.nummer == nummer,
            ShopBestellung.storniert_am.is_(None),
            ShopBestellung.vertragsmail_am.is_(None),
            ShopBestellung.freigeschaltet_am.is_(None),
        ).values(storniert_am=_jetzt(), storniert_von_user_id=int(user_id)))
        db.commit()
    if ergebnis.rowcount != 1:
        return False, ("Diese Bestellung lässt sich nicht mehr stornieren: Die "
                       "Vertragsbestätigung ist hinaus, oder sie ist schon storniert.")
    return True, ("Storniert. Der nächste Takt zeigt es auf der Spielerseite und schickt "
                  "dem Käufer die Mail dazu.")


def erneut_versuchen(db: Session, nummer: str,
                     user_id: int | None = None) -> tuple[bool, str]:
    """Eine angehaltene Bestellung wieder freigeben - der Takt versucht es erneut.

    EINE EINLESE-SPERRE ('Nicht bearbeitet: ...') hebt das nur auf, wenn der Beleg die
    Pruefung beim Einlesen JETZT besteht (etwa nachdem die Stufe wieder in der
    Werksvorgabe steht). Sonst bliebe sie stehen, und der Grund kommt zurueck - ein
    Klick allein macht aus einer unstimmigen Bestellung keine stimmige.

    DER KLICKENDE WIRD BESTAETIGER: Bei einer bezahlten Bestellung sendet der Takt danach
    mit seiner ``user_id``. Wurde der fruehere Bestaetiger herabgestuft oder geloescht,
    hielte die Freischaltung sonst bei jedem Versuch wieder an. Die Route laesst nur den
    Super-Admin herein - der darf ohnehin jede Zahlung bestaetigen.
    """
    from app.services import shop_takt_service as takt

    if not MUSTER_NUMMER.match(str(nummer or "")):
        return False, "Keine Bestellnummer der Form FM-XXXXXXXX."
    beleg = db.get(ShopBestellung, nummer)
    if beleg is None or beleg.storniert_am is not None or int(
            beleg.fehlversuche or 0) < takt.GRENZE_VERSUCHE:
        return False, "Diese Bestellung ist nicht angehalten."
    if str(beleg.letzter_fehler or "").startswith(takt.VORSATZ_NICHT_BEARBEITET):
        problem = takt.pruefe_beleg(beleg)
        if problem:
            return False, "Weiterhin nicht bearbeitet: " + problem
    werte: dict[str, Any] = {"fehlversuche": 0, "letzter_fehler": ""}
    if beleg.bezahlt_am is not None and user_id is not None:
        werte["bezahlt_von_user_id"] = int(user_id)
    ergebnis = db.execute(update(ShopBestellung).where(
        ShopBestellung.nummer == nummer,
        ShopBestellung.storniert_am.is_(None),
        ShopBestellung.fehlversuche >= takt.GRENZE_VERSUCHE,
    ).values(**werte))
    db.commit()
    if ergebnis.rowcount != 1:
        return False, "Diese Bestellung ist nicht angehalten."
    return True, "Freigegeben - der nächste Takt versucht es erneut."


def entferne_gruss(db: Session, nummer: str) -> tuple[bool, str]:
    """Den Gruss eines Geschenks streichen, bevor er im Spiel oder auf dem Gutschein steht - und
    mit ihm den frei gewaehlten Namen eines Gastes; das Geschenk kommt dann anonym an. Grobe
    Woerter weist schon die Seite ab (spielerseite/wortfilter.py). Zahlt der Kaeufer ueber den Link,
    sieht der Betreiber den Gruss vor der Bestaetigung; bei PayPal Checkout nur, solange die
    Zahlung aussteht. Nach der Freischaltung ist er heraus."""
    if not MUSTER_NUMMER.match(str(nummer or "")):
        return False, "Keine Bestellnummer der Form FM-XXXXXXXX."
    with SCHLOSS_VERTRAG:
        ergebnis = db.execute(update(ShopBestellung).where(
            ShopBestellung.nummer == nummer, ShopBestellung.freigeschaltet_am.is_(None),
            (ShopBestellung.gruss != "") | (ShopBestellung.geschenk_von_gast.is_(True)
                                            & (ShopBestellung.geschenk_von != "")),
        ).values(gruss="", geschenk_von=case(
            (ShopBestellung.geschenk_von_gast.is_(True), ""),
            else_=ShopBestellung.geschenk_von)))
        db.commit()
    if ergebnis.rowcount != 1:
        return False, "Hier gibt es nichts mehr zu streichen."
    return True, "Der Gruss ist gestrichen - das Geschenk kommt ohne ihn an."


def stornomail_erneut(db: Session, nummer: str) -> tuple[bool, str]:
    """Eine aufgegebene Stornomail wieder freigeben - der naechste Takt sendet sie.

    Die Zaehlung und der Zeitpunkt des letzten Fehlversuchs gehen auf null, der Vermerk
    des Aufgebens geht, und was davor am Beleg stand, bleibt (``davor_der_stornomail``).

    EIN RIEGEL, ``storno_fehlversuche >= GRENZE_VERSUCHE``: Er sagt "storniert" und "noch
    nicht gesendet" mit. Gezaehlt wird nur im Takt, und der nimmt nur stornierte ohne
    Stempel der Mail; ab der Grenze nimmt er sie nicht mehr, also kommt danach auch kein
    Stempel. Zwei weitere Bedingungen dafuer verdeckten diese eine.
    """
    from app.services import shop_takt_service as takt

    if not MUSTER_NUMMER.match(str(nummer or "")):
        return False, "Keine Bestellnummer der Form FM-XXXXXXXX."
    beleg = db.get(ShopBestellung, nummer)
    vermerk = takt.davor_der_stornomail(beleg.letzter_fehler if beleg is not None else "")
    ergebnis = db.execute(update(ShopBestellung).where(
        ShopBestellung.nummer == nummer,
        ShopBestellung.storno_fehlversuche >= takt.GRENZE_VERSUCHE,
    ).values(storno_fehlversuche=0, storno_fehlversuch_am=None, letzter_fehler=vermerk))
    db.commit()
    if ergebnis.rowcount != 1:
        return False, "Die Stornomail dieser Bestellung ist nicht aufgegeben."
    return True, "Freigegeben - der nächste Takt sendet die Stornomail erneut."
