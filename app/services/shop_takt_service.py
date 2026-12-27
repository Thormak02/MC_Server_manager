"""Der Takt des Shops: neue Bestellungen lesen, melden, nach der Zahlung freischalten.

AB WERK AUS (``shop.takt_an`` in app_settings). Er spricht mit einem Postfach, mit ntfy
und mit der Serverkonsole; eingeschaltet wird er auf der Seite /shop, wenn das alles
eingerichtet ist. Die Proben haben dazu ein Netz in tests/conftest.py.

EIN LAUF, SIEBEN SCHRITTE, jeder fuer sich in try/except - ein gestoerter Schritt nimmt
die anderen nicht mit, und ein Fehler beendet nie den Takt:

1. Einrichten: Zeile 'shop' und Werksvorgabe, wenn das Sortiment leer ist.
2. Einlesen: jede Bestellung der Seite ohne Bestellstand bekommt einen Beleg im
   Manager und den Stand 'eingegangen'.
3. Melden: Eingangsmail an den Kaeufer (KEINE Annahme) und Meldung an den Betreiber;
   nach einem Storno die Mail 'storniert' an den Kaeufer.
4. Erklaerungen: Widerruf und Kuendigung von der Seite - Eingang bestaetigen, Betreiber
   benachrichtigen, eine noch nicht freigeschaltete widerrufene Bestellung anhalten.
5. Bezahlte: ZUERST die Vertragsbestaetigung mit den Rechtstexten der Fassung; NUR wenn
   sie hinaus ist, freischalten; danach Stand 'freigeschaltet' und die Mail dazu.
6. Spiegeln: Bestellstand und Mitgliederspiegel der Seite nach dem Stand der Belege;
   danach die Mails "erinnerung" und "abgelaufen" einer Mitgliedschaft.
7. Aufraeumen: stornierte Belege nach ihrer Frist - oder schon, wenn die Seite ihre
   Zeile geloescht hat.

AUSGESCHALTET LAUFEN NUR SCHRITT 4, sobald es eine Bestellung gibt (den Eingang eines
Widerrufs zu bestaetigen ist Pflicht), und SCHRITT 7, solange es stornierte, nie bezahlte
Belege gibt. Schritt 7 loescht nur, freigeschaltet wird nichts - die Datenschutzerklaerung
der Seite sagt die Frist fuer die Kopie zu, gleich ob der Takt laeuft. Ein Storno aus der
Zeit, in der der Takt aus war, bleibt dabei stehen, bis er wieder laeuft: Die eigene Frist
wartet auf die Stornomail, und auf der Seite steht es nicht als "storniert", also loescht
sie ihre Zeile nicht (``_raeume_auf``). Scheiterte die Mail, waehrend er noch lief, kann
der Stand schon gespiegelt sein - dann geht die Kopie mit der Zeile der Seite auch ohne
Mail.
Ab Werk gibt es keinen Beleg, dann fragt der Takt auch keine Datenbank der Seite.

JEDER SCHRITT IST WIEDERHOLBAR, und zwar ueber die Zeitstempel am Beleg: Getan wird
nur, wofuer der Stempel fehlt. Ein Neustart mitten im Lauf wiederholt den offenen
Schritt, keinen erledigten. Wo der Ausgang beim Plugin liegt, wird VOR dem Senden
gefragt - steht der Beleg schon in ``freischaltungen``, geht nichts mehr hinaus.

"GESENDET" IST NICHT "GEBUCHT": Der Antworttext der Konsole kommt aus der Sprachdatei
des Betreibers und wird nicht ausgewertet. Ob gebucht ist, sagt die Zeile des Plugins
in ``freischaltungen`` (bei einer Mitgliedschaft je Knoten in ``mitgliedsbelege``)
- und bei Goldmark zusaetzlich die Gutschrift in
``goldbuchungen``: Der Beleg entsteht VOR der Buchung, und ein Wurf dazwischen
hinterlaesst einen Beleg ohne Gold. Dann haelt der Takt an und meldet es.

SCHLAEFT ODER STEHT DER SERVER, wird gewartet: Vor dem Senden fragt der Takt
``process_service.is_running``. Laeuft der Prozess nicht, steht nur "Wartet auf den
Server" am Beleg - kein Konsolenaufruf, kein Audit, kein Fehlversuch -, und der
naechste Takt versucht es wieder. Geweckt wird nicht - ein Server, der jede Minute fuer
eine Bestellung hochfaehrt, ist ein anderer Server. Darf der Bestaetiger die Zeile
nicht (mehr) senden, ist das kein Warten: Dann haelt der Takt an.
"""
from __future__ import annotations

import json
import logging
import re
import threading
from datetime import datetime, timedelta, timezone
from typing import Any

from sqlalchemy import delete, select, update
from sqlalchemy.orm import Session

from app.models.shop_bestellung import ShopBestellung
from app.models.shop_erklaerung import ShopErklaerung
from app.models.shop_zahlung import ShopZahlung
from app.services import shop_service as shop
from app.services import spielerseite_db_service as sdb

JOB_ID = "shop_takt"
TAKT_SEKUNDEN = 60

# Wie oft eine Freischaltung gesendet wird, ohne dass der Beleg des Plugins erscheint.
# Danach haelt der Takt an und meldet es - statt jede Minute dieselbe Zeile zu senden.
GRENZE_VERSUCHE = 3

# So lange wartet die Stornomail nach einem gescheiterten Versuch auf den naechsten
# (``storno_fehlversuch_am``). Mit GRENZE_VERSUCHE gibt der Takt fruehestens zwei Stunden
# nach dem ersten Versuch auf: Ein Postfach, das ein paar Minuten ausfaellt, kostet keine
# Stornomail, und eine dauerhaft abgewiesene Adresse hoechstens einen Versuch je Stunde.
ABSTAND_STORNOMAIL = timedelta(hours=1)
# Dasselbe fuer die Mails "erinnerung" und "abgelaufen" (``mitgliedsmail_fehlversuch_am``):
# Das Fenster der Ablaufmail (3 Tage) traegt drei Versuche im Stundenabstand reichlich.
ABSTAND_MITGLIEDSMAIL = ABSTAND_STORNOMAIL

# Ab wann der Zwischenwert fuer das Menue als veraltet gilt.
# Nach einer gescheiterten Bestaetigung eines Widerrufs oder einer Kuendigung wartet der Takt
# so lange; nach der Frist gibt er auf (die Liste der Bestellungen zeigt es).
ABSTAND_BESTAETIGUNG = timedelta(minutes=10)
BESTAETIGEN_HOECHSTENS = timedelta(days=3)

ZWISCHENWERT_GILT = timedelta(minutes=5)

# So oft wird eine Mail an den Kaeufer jede Minute versucht, danach in wachsendem Abstand.
MAIL_SOFORT = 3
# (Bestellung, Betreffvorlage) -> (Fehlschlaege, naechster Versuch, letzter Satz).
_MAIL_WARTET: dict[tuple[str, str], tuple[int, datetime | None, str]] = {}

HERKUNFT = "PayPal (Shop)"

_ZWISCHENWERT: tuple[int, datetime] | None = None
_ZWISCHENWERT_SCHLOSS = threading.Lock()
# Der Bericht des letzten Laufs - fuer die Shop-Seite, damit eine Stoerung sichtbar ist.
_LETZTER_BERICHT: dict[str, Any] | None = None


def letzter_bericht() -> dict[str, Any] | None:
    return _LETZTER_BERICHT


# ------------------------------------------------------------ Zwischenwert (Menue)

def _setze_zwischenwert(zahl: int | None) -> None:
    global _ZWISCHENWERT
    with _ZWISCHENWERT_SCHLOSS:
        _ZWISCHENWERT = None if zahl is None else (int(zahl), datetime.now(timezone.utc))


def offene_bestellungen() -> int | None:
    """Die Zahl offener Bestellungen aus dem letzten Takt - oder None (unbekannt).

    KEINE ABFRAGE: base.html rendert jede Seite, und eine haengende Datenbank kostete
    sonst auf JEDER Seite ihre Frist. None heisst "weiss ich nicht" - eine 0 an dieser
    Stelle waere eine Luege, wenn der Takt aus ist oder seit Minuten steht.
    """
    with _ZWISCHENWERT_SCHLOSS:
        wert = _ZWISCHENWERT
    if wert is None:
        return None
    zahl, wann = wert
    if datetime.now(timezone.utc) - wann > ZWISCHENWERT_GILT:
        return None
    return zahl


# ------------------------------------------------------------------- Planer

def melde_beim_planer_an() -> None:
    """Den Takt beim Planer eintragen - aufgerufen im lifespan nach start_scheduler."""
    from apscheduler.triggers.interval import IntervalTrigger

    from app.tasks.scheduler import get_scheduler

    get_scheduler().add_job(_planer_lauf, IntervalTrigger(seconds=TAKT_SEKUNDEN),
                            id=JOB_ID, replace_existing=True, coalesce=True,
                            max_instances=1)


def stosse_an() -> None:
    """Den naechsten Lauf vorziehen - nach einer Zahlung wartet der Kaeufer nicht die Minute ab.
    Laeuft der Planer nicht, bleibt es beim gewohnten Takt."""
    from app.tasks.scheduler import get_scheduler

    try:
        get_scheduler().modify_job(JOB_ID, next_run_time=datetime.now(timezone.utc))
    except Exception:  # noqa: BLE001 - nur eine Beschleunigung
        logging.getLogger(__name__).debug("Shop-Takt nicht vorgezogen", exc_info=True)


def _planer_lauf() -> None:
    planer_takt()


def planer_takt() -> None:
    """Was der Planer ruft. Das Netz in tests/conftest.py ersetzt GENAU diesen Namen."""
    from app.services import entbannung_service, fehlerbericht_service, impressum_service
    from app.services import freimarken_db_service as fdb

    takt()
    impressum_service.uebernimm()
    try:
        entbannung_service.raeume_verwaiste_auf()
    except sdb.SpielerseiteDbFehler:
        pass  # Spielerseite nicht eingerichtet oder nicht erreichbar - naechster Takt
    except Exception:  # noqa: BLE001 - der Planer darf nie sterben
        logging.getLogger(__name__).exception("Entbannung: verwaiste Antworten nicht geräumt")
    try:
        fehlerbericht_service.takt()
    except fdb.FreimarkenDbFehler:
        pass  # Spieldatenbank nicht erreichbar oder Plugin noch ohne die Tabelle - naechster Takt
    except Exception:  # noqa: BLE001 - der Planer darf nie sterben
        logging.getLogger(__name__).exception("Fehlerberichte: Antworten nicht zugestellt")


# ------------------------------------------------------------------- Takt

def _utc(wert: datetime | None) -> datetime | None:
    if wert is None:
        return None
    return wert.replace(tzinfo=timezone.utc) if wert.tzinfo is None else wert


def _jetzt() -> datetime:
    return datetime.now(timezone.utc)


def takt() -> dict[str, Any]:
    """Ein Lauf. Gibt einen Bericht zurueck (fuer Proben und die Seite), wirft nie."""
    from app.db.session import SessionLocal

    bericht: dict[str, Any] = {"an": False, "fehler": [], "eingelesen": 0,
                               "freigeschaltet": 0}
    try:
        with SessionLocal() as db:
            if not shop.takt_an(db):
                _setze_zwischenwert(None)
                if db.scalars(select(ShopBestellung.nummer).limit(1)).first() is not None:
                    try:
                        _bearbeite_erklaerungen(db, {}, bericht)
                    except Exception as fehler:  # noqa: BLE001 - wie im Lauf
                        db.rollback()
                        bericht["fehler"].append("erklaerungen: " + _satz(fehler))
                if _gibt_aufzuraeumen(db):
                    try:
                        _raeume_auf(db, {}, bericht)
                    except Exception as fehler:  # noqa: BLE001 - wie im Lauf
                        db.rollback()
                        bericht["fehler"].append("aufraeumen: " + _satz(fehler))
                return bericht
            bericht["an"] = True
            kontext: dict[str, Any] = {}
            for name, schritt in (("einrichten", _richte_ein),
                                  ("einlesen", _lies_neue),
                                  ("melden", _melde_neue),
                                  ("storno", _melde_stornierte),
                                  ("erklaerungen", _bearbeite_erklaerungen),
                                  ("bezahlte", _bearbeite_bezahlte),
                                  ("nachrichten", _sende_nachrichten),
                                  ("spiegeln", _spiegle_stand),
                                  ("mitglieder", _spiegle_mitglieder),
                                  ("erinnern", _erinnere_mitglieder),
                                  ("aufraeumen", _raeume_auf)):
                try:
                    schritt(db, kontext, bericht)
                except Exception as fehler:  # noqa: BLE001 - der Takt darf nie sterben
                    db.rollback()
                    bericht["fehler"].append(name + ": " + _satz(fehler))
            _setze_zwischenwert(shop.zaehle_offene(db))
    except Exception as fehler:  # noqa: BLE001
        bericht["fehler"].append("takt: " + _satz(fehler))
    global _LETZTER_BERICHT
    if bericht["an"]:
        _LETZTER_BERICHT = dict(bericht, am=_jetzt())
    return bericht


def _satz(fehler: Exception) -> str:
    """Der Satz zu einer Stoerung. Die eigenen Fehler tragen einen deutschen Satz; bei
    allen anderen steht nur die Art da - ein Treibertext kann Innereien tragen."""
    from app.services.freimarken_db_service import FreimarkenDbFehler

    if isinstance(fehler, (shop.ShopFehler, sdb.SpielerseiteDbFehler, FreimarkenDbFehler)):
        return str(fehler)[:400]
    return "unerwartet (" + type(fehler).__name__ + ")"


def _vermerke(db: Session, beleg: ShopBestellung, satz: str) -> None:
    beleg.letzter_fehler = str(satz or "")[:500]
    db.commit()


def _einstellungen(kontext: dict[str, Any]) -> dict[str, Any]:
    """Die Shop-Einstellungen der Seite - einmal je Lauf gelesen."""
    if "einstellungen" not in kontext:
        kontext["einstellungen"] = shop.lies_shop_einstellungen() or {}
    return kontext["einstellungen"]


# ----------------------------------------------------------------- 1. Einrichten

def _richte_ein(db: Session, kontext: dict[str, Any], bericht: dict[str, Any]) -> None:
    shop.stelle_einstellungen_sicher()
    bericht["gesaet"] = shop.saeen_wenn_leer()


# ----------------------------------------------------------------- 2. Einlesen

_SPALTEN_BESTELLUNG = (
    "nummer", "spieler", "empfaenger", "empfaenger_name", "artikel", "art", "name",
    "inhalt", "preis_cent", "goldmark", "tage", "stufe", "rechte", "mail", "fassung",
    "zustimmung_beginn", "zustimmung_erloeschen", "zustimmung_alter", "angelegt_am")

# Was die Seite VOR der Bestellung in bestell_angaben schreibt - LEFT JOIN, denn Bestellungen von
# vor den Konten haben keine Zeile.
_SPALTEN_ANGABEN = ("konto", "geschenk", "fuer", "von", "von_gast", "gruss")

# Der Anfang von letzter_fehler bei einer Bestellung, die beim Einlesen durchfiel.
# shop_service.erneut_versuchen erkennt die Einlese-Sperre daran.
VORSATZ_NICHT_BEARBEITET = "Nicht bearbeitet: "


def _pruefe_schnappschuss(zeile: dict[str, Any]) -> str:
    """Was an einer Bestellung der Seite nicht stimmt - oder "".

    Geprueft wird beim EINLESEN, nicht erst beim Freischalten: Eine Bestellung, die
    hier durchfaellt, wird nicht gemeldet und nicht freigeschaltet, sondern steht mit
    dem Grund auf der Bestellseite. 'Erneut versuchen' hebt das nur auf, wenn sie diese
    Pruefung dann besteht (``pruefe_beleg``). In die Konsole kommt nur, was hier durch ist.
    """
    from app.services.meldung_service import ist_mailadresse

    if not shop.MUSTER_NUMMER.match(str(zeile.get("nummer") or "")):
        return "Die Bestellnummer hat nicht die Form FM-XXXXXXXX."
    art = str(zeile.get("art") or "")
    # Ein Gast (Konto ohne Minecraft-Konto) hat keine eigene Kennung, und einen Empfaenger im
    # Spiel brauchen nur Goldmark und Mitgliedschaft. Ohne Konto gilt die alte Regel.
    gast = bool(str(zeile.get("konto") or ""))
    for feld in ("spieler", "empfaenger"):
        kennung = str(zeile.get(feld) or "")
        if not kennung and gast and (feld == "spieler" or art in ("gutschein", "kaffeekasse")):
            continue
        if not shop.MUSTER_UUID.match(kennung):
            return "Die Kennung im Feld " + feld + " ist keine UUID."
    if art not in shop.ARTEN:
        return "Die Art '" + art[:16] + "' gibt es nicht."
    try:
        preis = int(zeile.get("preis_cent") or 0)
    except (TypeError, ValueError):
        return "Der Preis ist keine Zahl."
    if preis < 100:
        return "Der Preis liegt unter 1,00 EUR."
    if art in ("goldmark", "gutschein"):
        try:
            gold = int(zeile.get("goldmark") or 0)
        except (TypeError, ValueError):
            return "Die Goldmark sind keine Zahl."
        if not 1 <= gold <= shop.HOECHSTENS_GOLD:
            return "Die Goldmark liegen nicht zwischen 1 und " + str(shop.HOECHSTENS_GOLD) + "."
    if art == "mitgliedschaft":
        try:
            tage = int(zeile.get("tage") or 0)
        except (TypeError, ValueError):
            return "Die Tage sind keine Zahl."
        if not 1 <= tage <= shop.HOECHSTENS_TAGE:
            return "Die Laufzeit liegt nicht zwischen 1 und " + str(shop.HOECHSTENS_TAGE) + " Tagen."
        if str(zeile.get("stufe") or "") not in shop.stufen():
            return "Die Stufe der Mitgliedschaft ist unbekannt."
    if not ist_mailadresse(str(zeile.get("mail") or "")):
        return "Die Mailadresse hat keine gültige Form."
    return ""


def pruefe_beleg(beleg: ShopBestellung) -> str:
    """Dieselbe Pruefung wie beim Einlesen, an den gespeicherten Feldern eines Belegs."""
    return _pruefe_schnappschuss({feld: getattr(beleg, feld) for feld in (
        "nummer", "spieler", "empfaenger", "art", "preis_cent", "goldmark", "tage",
        "stufe", "mail", "konto")})


# Shop-Takt und Zahlungstakt lesen neue Bestellungen ein - nie beide zugleich, sonst legten sie
# denselben Beleg zweimal an.
_EINLESEN = threading.Lock()


def lies_neue_jetzt(db: Session) -> None:
    """Sofort einlesen, ohne den Takt abzuwarten (zahlung_takt_service)."""
    _lies_neue(db, {}, {"eingelesen": 0, "fehler": []})


def _lies_neue(db: Session, kontext: dict[str, Any], bericht: dict[str, Any]) -> None:
    with _EINLESEN:
        _lies_neue_ein(db, bericht)


def _lies_neue_ein(db: Session, bericht: dict[str, Any]) -> None:
    """Neue Bestellungen der Seite als Beleg uebernehmen - samt ihren RECHTEN.

    Die Rechte stehen in ``bestellungen.rechte``: Die Seite kopiert sie im selben Satz,
    der die Bestellung anlegt, aus dem Sortiment. Aus dem Sortiment von JETZT gelesen,
    bekaeme ein Kaeufer, was der Betreiber nach seiner Bestellung eingetragen hat.
    """
    zeilen = sdb.lies(
        "SELECT " + ", ".join("b." + s for s in _SPALTEN_BESTELLUNG)
        + ", " + ", ".join("a." + s for s in _SPALTEN_ANGABEN)
        + " FROM bestellungen b LEFT JOIN bestellstand s ON s.nummer = b.nummer"
        " LEFT JOIN bestell_angaben a ON a.nummer = b.nummer"
        " WHERE s.nummer IS NULL ORDER BY b.angelegt_am", grenze=200)
    if not zeilen:
        return
    server = shop.shop_server(db)
    for zeile in zeilen:
        nummer = str(zeile.get("nummer") or "")
        if len(nummer) > 16 or not nummer:
            continue
        if db.get(ShopBestellung, nummer) is None:
            problem = _pruefe_schnappschuss(zeile)
            beleg = ShopBestellung(
                nummer=nummer,
                spieler=str(zeile.get("spieler") or "")[:36],
                empfaenger=str(zeile.get("empfaenger") or "")[:36],
                empfaenger_name=str(zeile.get("empfaenger_name") or "")[:16],
                artikel=str(zeile.get("artikel") or "")[:32],
                art=str(zeile.get("art") or "")[:16],
                name=str(zeile.get("name") or "")[:80],
                inhalt=str(zeile.get("inhalt") or "")[:500],
                preis_cent=_zahl(zeile.get("preis_cent")) or 0,
                goldmark=_zahl(zeile.get("goldmark")),
                tage=_zahl(zeile.get("tage")),
                stufe=(str(zeile["stufe"])[:16] if zeile.get("stufe") else None),
                mail=str(zeile.get("mail") or "")[:254],
                fassung=str(zeile.get("fassung") or "")[:32],
                zustimmung_beginn=bool(_zahl(zeile.get("zustimmung_beginn"))),
                zustimmung_erloeschen=bool(_zahl(zeile.get("zustimmung_erloeschen"))),
                zustimmung_alter=bool(_zahl(zeile.get("zustimmung_alter"))),
                angelegt_am=sdb.als_zeit(zeile.get("angelegt_am")),
                rechte=str(zeile.get("rechte") or "")[:300],
                konto=str(zeile.get("konto") or "")[:32],
                geschenk=bool(_zahl(zeile.get("geschenk"))),
                geschenk_fuer=str(zeile.get("fuer") or "")[:40],
                geschenk_von=str(zeile.get("von") or "")[:40],
                geschenk_von_gast=bool(_zahl(zeile.get("von_gast"))),
                gruss=str(zeile.get("gruss") or "")[:200],
                server_id=(server.id if server is not None else None),
                letzter_fehler=(VORSATZ_NICHT_BEARBEITET + problem) if problem else "",
                fehlversuche=GRENZE_VERSUCHE if problem else 0,
            )
            db.add(beleg)
            db.commit()
            bericht["eingelesen"] += 1
        try:
            sdb.schreibe("INSERT INTO bestellstand (nummer, zustand, bezahlt_am, "
                         "freigeschaltet_am, geaendert_am) VALUES (:nummer, :zustand, "
                         "NULL, NULL, :jetzt)",
                         {"nummer": nummer, "zustand": "eingegangen",
                          "jetzt": sdb.fuer_datenbank()})
        except sdb.SpielerseiteDbFehler as fehler:
            bericht["fehler"].append("bestellstand " + nummer + ": " + str(fehler))


def _zahl(wert: Any) -> int | None:
    if wert is None or wert == "":
        return None
    try:
        return int(wert)
    except (TypeError, ValueError):
        return None


# ----------------------------------------------------------------- Mailwerte

def _ortszeit(wann: datetime) -> str:
    """Ein Zeitpunkt, wie ihn der Kaeufer liest - in der Zone des Managers, nicht in UTC."""
    from zoneinfo import ZoneInfo

    from app.core.config import get_settings

    ort = wann.astimezone(ZoneInfo(get_settings().scheduler_timezone))
    return ort.strftime("%d.%m.%Y um %H:%M Uhr")


def _einzeilig(text: Any) -> str:
    """Fremder Text (Namen, Gruss, Grund) in EINER Zeile: Ein Umbruch darin stellte ihn an den
    Zeilenanfang, und dort machte ``mail_gestalt`` daraus eine Ueberschrift oder einen Knopf."""
    return " ".join(str(text or "").split())


def _mit_fuss(text: str, einstellungen: dict[str, Any]) -> str:
    """Der Text einer Mail an den Kaeufer mit Gruss und Anschrift - nach dem Einsetzen angehaengt."""
    fuss = str(shop.mailtexte().get("fuss") or "")
    return text.rstrip() + chr(10) + shop.setze_ein(fuss, {
        s: str(einstellungen.get(s) or "").strip()
        for s in ("betreiber_name", "betreiber_anschrift", "betreiber_mail")})


def _werte_fuer(beleg: ShopBestellung, einstellungen: dict[str, Any],
                texte: dict[str, Any]) -> dict[str, Any]:
    """Was in eine Mail ueber diese Bestellung darf - ohne die Mailadresse selbst.

    ``gebucht`` ist die Zeile mit dem, wonach GEBUCHT wird (Goldmark bzw. Tage aus den
    Spalten des Belegs), aus ``gebucht.<art>`` der Mailtexte. Name und Inhalt sind
    freier Text des Betreibers; stimmt er nicht mehr mit der Zahl ueberein, steht die
    Zahl trotzdem in der Mail.
    """
    bis = _utc(beleg.mitglied_bis)
    werte = {
        "nummer": beleg.nummer,
        "artikel": _einzeilig(beleg.name),
        # Mehrzeilig gepflegt, in der Mail eine Zeile der Tabelle.
        "inhalt": ", ".join(z.strip() for z in str(beleg.inhalt or "").splitlines() if z.strip()),
        "art": shop.art_name(beleg.art),
        "betrag": shop.betrag_text(beleg.preis_cent).replace("EUR", "€"),
        "empfaenger": (_einzeilig(beleg.empfaenger_name) or _einzeilig(beleg.geschenk_fuer)
                       or ("Gutschein zum Verschenken" if beleg.geschenk else "dich")),
        "goldmark": beleg.goldmark if beleg.goldmark is not None else "",
        "tage": beleg.tage or "",
        # Einzahl und Mehrzahl aus den Mailtexten: "1 Tag", "30 Tage".
        "tage_wort": str((texte.get("tage_wort") or {}).get(
            "eins" if beleg.tage == 1 else "mehr") or ""),
        "bis": _ortszeit(bis) if bis is not None else "",
        "bearbeitungszeit": str(einstellungen.get("bearbeitungszeit") or ""),
        "betreiber_name": str(einstellungen.get("betreiber_name") or ""),
        "zahllink": shop.zahllink(str(einstellungen.get("paypal_link") or ""),
                                  beleg.preis_cent),
        "fassung": beleg.fassung,
    }
    zeile = str((texte.get("gebucht") or {}).get(beleg.art) or "")
    werte["gebucht"] = shop.setze_ein(zeile, werte)
    # Absender und Gruss sind freier Text des Kaeufers. Sie kommen NACH setze_ein hinein und
    # werden selbst nie als Vorlage gelesen: "{code}" im Gruss bleibt "{code}".
    zeilen = texte.get("geschenkzeilen") or {}
    werte["absender"] = werte["gruss"] = werte["bescheid"] = ""
    if beleg.geschenk:
        werte["absender"] = shop.setze_ein(str(zeilen.get("absender") or ""), {
            "von": _einzeilig(beleg.geschenk_von) or str(zeilen.get("anonym") or "")})
        if beleg.gruss:
            werte["gruss"] = shop.setze_ein(str(zeilen.get("gruss") or ""),
                                            {"gruss": _einzeilig(beleg.gruss)})
        if beleg.empfaenger_name:
            werte["bescheid"] = shop.setze_ein(str(zeilen.get("bescheid") or ""), werte)
    return werte


_NUR_PLATZHALTER = re.compile(r"\{([a-z_]+)\}")


def _ohne_leere_zeilen(vorlage: str, werte: dict[str, Any]) -> str:
    """Eine Zeile der VORLAGE, die nur aus einem Platzhalter mit leerem Wert besteht,
    entfaellt - etwa ``{gebucht}`` bei der Kaffeekasse. Gefiltert wird die Vorlage und
    nicht der fertige Text: Die eingesetzten Rechtstexte bleiben Zeichen fuer Zeichen."""
    zeilen = []
    for zeile in str(vorlage or "").split(chr(10)):
        treffer = _NUR_PLATZHALTER.fullmatch(zeile.strip())
        if treffer is not None and treffer.group(1) in werte and str(
                werte[treffer.group(1)]) == "":
            continue
        zeilen.append(zeile)
    return chr(10).join(zeilen)


def _mail(db: Session, beleg: ShopBestellung, abschnitt: dict[str, Any],
          werte: dict[str, Any], einstellungen: dict[str, Any], *,
          eigene_pause: bool = False,
          anhaenge: tuple[tuple[str, bytes], ...] = ()) -> tuple[bool, str]:
    """Eine Mail an den Kaeufer. Nach ``MAIL_SOFORT`` Fehlversuchen wartet dieselbe Mail
    immer laenger (``_mailpause``), statt jede Minute wieder zu scheitern - bis dahin kommt
    der Satz des letzten Versuchs zurueck. Aufgegeben wird sie nicht: Die Vertragsbestaetigung
    muss hinaus. Der Zaehler liegt im Speicher; ein Neustart versucht es sofort wieder.
    ``eigene_pause``: Der Aufrufer wartet und zaehlt selbst (Storno, Mitgliedschaft)."""
    from app.services import meldung_service

    schluessel = (beleg.nummer, str(abschnitt.get("betreff") or ""))
    fehlschlaege, naechster, letzter_satz = _MAIL_WARTET.get(schluessel, (0, None, ""))
    if not eigene_pause and naechster is not None and _jetzt() < naechster:
        return False, letzter_satz
    ok, satz = meldung_service.sende_mail(
        db, beleg.mail, shop.setze_ein(abschnitt.get("betreff") or "", werte),
        _mit_fuss(shop.setze_ein(_ohne_leere_zeilen(abschnitt.get("text") or "", werte), werte),
                  einstellungen), titel=shop.setze_ein(abschnitt.get("titel") or "", werte),
        antwort_an=str(einstellungen.get("betreiber_mail") or ""), anhaenge=anhaenge,
        absender=meldung_service.ABSENDER_FREIMARKEN)
    if ok:
        _MAIL_WARTET.pop(schluessel, None)
    else:
        fehlschlaege += 1
        pause = _mailpause(fehlschlaege)
        _MAIL_WARTET[schluessel] = (fehlschlaege, _jetzt() + pause if pause else None, satz)
    return ok, satz


def _mailpause(fehlschlaege: int) -> timedelta | None:
    """5, 10, 20, 40 Minuten, dann jede Stunde - die ersten Versuche ohne Pause."""
    if fehlschlaege < MAIL_SOFORT:
        return None
    return min(timedelta(hours=1), timedelta(minutes=5) * 2 ** min(fehlschlaege - MAIL_SOFORT, 6))


# ----------------------------------------------------------------- 3. Melden

def _melde_neue(db: Session, kontext: dict[str, Any], bericht: dict[str, Any]) -> None:
    from app.services import meldung_service
    from app.services import paypal_service as paypal

    # Bezahlt der Kaeufer ueber PayPal Checkout, hat der Betreiber vor der Zahlung nichts zu tun:
    # Die Meldung kommt, wenn das Geld da ist.
    zu_melden = ShopBestellung.gemeldet_am.is_(None)
    if paypal.ist_an(db):
        zu_melden = zu_melden & (ShopBestellung.bezahlt_am.is_not(None)
                                 | ShopBestellung.fassung.in_(paypal.FASSUNGEN_NUR_LINK))
    belege = list(db.scalars(select(ShopBestellung).where(
        ShopBestellung.storniert_am.is_(None),
        ShopBestellung.fehlversuche < GRENZE_VERSUCHE,
        (ShopBestellung.eingang_mail_am.is_(None)) | zu_melden,
    ).order_by(ShopBestellung.eingelesen_am).limit(100)))
    if not belege:
        return
    texte = shop.mailtexte()
    einstellungen = _einstellungen(kontext)
    for beleg in belege:
        werte = _werte_fuer(beleg, einstellungen, texte)
        checkout = paypal.gilt_fuer(db, beleg.fassung)
        if beleg.eingang_mail_am is None:
            eingang = dict(texte.get("eingang") or {})
            zahlung = str((texte.get("zahlung") or {}).get(
                "checkout" if checkout else "link") or "").strip()
            eingang["text"] = str(eingang.get("text") or "").replace("{zahlung}", zahlung)
            ok, satz = _mail(db, beleg, eingang, werte, einstellungen)
            if ok:
                beleg.eingang_mail_am = _jetzt()
                db.commit()
            else:
                _vermerke(db, beleg, "Eingangsmail: " + satz)
        if beleg.gemeldet_am is None and not (checkout and beleg.bezahlt_am is None):
            anlass = "neu"
            if checkout:
                anlass = ("bezahlt" if db.scalar(select(ShopZahlung.id).where(
                    ShopZahlung.nummer == beleg.nummer,
                    ShopZahlung.zustand == "bezahlt").limit(1)) is not None else "bezahlt_hand")
            meldung = (texte.get("meldung") or {}).get(anlass) or {}
            # NUR Nummer, Art und Betrag - ntfy ist ein fremder Dienst.
            nur = {"nummer": werte["nummer"], "art": werte["art"],
                   "betrag": shop.betrag_text(beleg.preis_cent)}
            ok, satz = meldung_service.melde(shop.setze_ein(meldung.get("titel") or "", nur),
                                             shop.setze_ein(meldung.get("text") or "", nur),
                                             db=db, ereignis="bestellung")
            if ok:
                beleg.gemeldet_am = _jetzt()
                db.commit()
            else:
                _vermerke(db, beleg, "Meldung an den Betreiber: " + satz)


def _melde_stornierte(db: Session, kontext: dict[str, Any], bericht: dict[str, Any]) -> None:
    """Die Mail 'storniert' an den Kaeufer - bei JEDEM Storno genau eine.

    BETREIBERENTSCHEIDUNG (01.12.2026): bezahlt oder nicht, jedes Storno geht dem Kaeufer
    zu; bei einer bestaetigten Zahlung mit der Erstattung nach den AGB. Aus dem Takt und
    nicht aus der Route, wie jede Mail: Eine gescheiterte Mail versucht der naechste Lauf
    wieder, und ``storno_mail_am`` macht daraus EINE je Bestellung. Eine angehaltene
    Bestellung bekommt sie auch - gerade die wird storniert ("bitte von Hand klaeren").

    NACH EINEM GESCHEITERTEN VERSUCH wartet sie ``ABSTAND_STORNOMAIL`` auf den naechsten
    (``storno_fehlversuch_am``), und nach ``GRENZE_VERSUCHE`` gescheiterten ist Schluss:
    einmal gemeldet, dann nicht mehr gesendet (``storno_fehlversuche``). Ein bezahltes
    Storno loescht keine Frist; eine dauerhaft abgewiesene Adresse kostete sonst fuer immer
    jede Minute einen Versuch beim Postfach. Gezaehlt jede Minute, verloere dagegen schon
    ein Ausfall des Postfachs von drei Minuten jede anstehende Stornomail. Der Vermerk
    verdeckt dabei nicht, was vorher am Beleg stand. Wieder aufnehmen laesst sich eine
    aufgegebene nur von Hand (``shop_service.stornomail_erneut``).
    """
    belege = list(db.scalars(select(ShopBestellung).where(
        ShopBestellung.storniert_am.is_not(None),
        ShopBestellung.storno_mail_am.is_(None),
        ShopBestellung.storno_fehlversuche < GRENZE_VERSUCHE,
        ShopBestellung.storno_fehlversuch_am.is_(None)
        | (ShopBestellung.storno_fehlversuch_am <= _jetzt() - ABSTAND_STORNOMAIL),
    ).order_by(ShopBestellung.storniert_am).limit(100)))
    if not belege:
        return
    texte = shop.mailtexte()
    einstellungen = _einstellungen(kontext)
    for beleg in belege:
        fassung = "bezahlt" if beleg.bezahlt_am is not None else "unbezahlt"
        abschnitt = (texte.get("storniert") or {}).get(fassung) or {}
        ok, satz = _mail(db, beleg, abschnitt, _werte_fuer(beleg, einstellungen, texte),
                         einstellungen, eigene_pause=True)
        if ok:
            beleg.storno_mail_am = _jetzt()
            db.commit()
            continue
        beleg.storno_fehlversuche = int(beleg.storno_fehlversuche or 0) + 1
        beleg.storno_fehlversuch_am = _jetzt()
        if beleg.storno_fehlversuche < GRENZE_VERSUCHE:
            _vermerke_stornomail(db, beleg, satz + " (Versuch " + str(
                beleg.storno_fehlversuche) + " von " + str(GRENZE_VERSUCHE) + ")")
            continue
        _vermerke_stornomail(db, beleg, "nach " + str(GRENZE_VERSUCHE) + " Versuchen "
                             "aufgegeben - " + satz + " Bitte den Käufer selbst "
                             "benachrichtigen.")
        _melde_betreiber(db, "stornomail", beleg)


# Vorsatz und Trenner des Vermerks zur Stornomail - der Grund, der vorher am Beleg stand
# (etwa warum er angehalten war), bleibt hinter dem Trenner stehen.
VORSATZ_STORNOMAIL = "Stornomail: "
_DAVOR = " | Davor: "


def davor_der_stornomail(vermerk: str | None) -> str:
    """Was vor dem Vermerk der Stornomail am Beleg stand - ein anderer Vermerk ganz."""
    alt = str(vermerk or "")
    return alt.partition(_DAVOR)[2] if alt.startswith(VORSATZ_STORNOMAIL) else alt


def _vermerke_stornomail(db: Session, beleg: ShopBestellung, satz: str) -> None:
    davor = davor_der_stornomail(beleg.letzter_fehler)
    _vermerke(db, beleg, VORSATZ_STORNOMAIL + satz + (_DAVOR + davor if davor else ""))


# ----------------------------------------------------------------- 4. Erklaerungen

_SPALTEN_ERKLAERUNG = ("nummer", "art", "weise", "grund", "zum", "name", "mail",
                       "eingegangen_am")
WIDERRUFEN = "Widerrufen - bitte stornieren oder erstatten."


def _bearbeite_erklaerungen(db: Session, kontext: dict[str, Any],
                            bericht: dict[str, Any]) -> None:
    """Widerrufe und Kuendigungen der Seite (Paragraf 356a und 312k BGB).

    Der Eingang wird bestaetigt, abgewickelt wird von Hand. Nur eines tut der Takt selbst:
    Eine widerrufene Bestellung, die noch nicht freigeschaltet ist, haelt er an - im selben
    Zug, der die Erklaerung uebernimmt.
    """
    from app.services import meldung_service

    for zeile in sdb.lies("SELECT " + ", ".join(_SPALTEN_ERKLAERUNG)
                          + " FROM vertragserklaerungen ORDER BY eingegangen_am DESC",
                          grenze=200):
        schluessel = (str(zeile["nummer"]), str(zeile["art"]))
        if db.get(ShopErklaerung, schluessel) is not None:
            continue
        werte = {name: str(zeile.get(name) or "") for name in _SPALTEN_ERKLAERUNG[:-1]}
        db.add(ShopErklaerung(**werte, eingegangen_am=sdb.als_zeit(zeile["eingegangen_am"])
                              or _jetzt()))
        beleg = db.get(ShopBestellung, schluessel[0])
        if (beleg is not None and schluessel[1] == "widerruf" and beleg.storniert_am is None
                and beleg.freigeschaltet_am is None):
            beleg.fehlversuche = GRENZE_VERSUCHE
            beleg.letzter_fehler = WIDERRUFEN
        db.commit()

    jetzt = _jetzt()
    offene = list(db.scalars(select(ShopErklaerung).where(
        ShopErklaerung.gemeldet_am.is_(None)
        | (ShopErklaerung.bestaetigt_am.is_(None)
           & (ShopErklaerung.eingegangen_am > jetzt - BESTAETIGEN_HOECHSTENS)
           & (ShopErklaerung.fehlversuch_am.is_(None)
              | (ShopErklaerung.fehlversuch_am <= jetzt - ABSTAND_BESTAETIGUNG))),
    ).order_by(ShopErklaerung.eingegangen_am).limit(50)))
    if not offene:
        return
    texte = shop.mailtexte()
    einstellungen = _einstellungen(kontext)
    for erklaerung in offene:
        nur = {"nummer": erklaerung.nummer}
        if erklaerung.gemeldet_am is None:
            meldung = (texte.get("meldung") or {}).get(erklaerung.art) or {}
            ok, _ = meldung_service.melde(shop.setze_ein(meldung.get("titel") or "", nur),
                                          shop.setze_ein(meldung.get("text") or "", nur), db=db,
                                          ereignis="bestellung")
            if ok:
                erklaerung.gemeldet_am = jetzt
                db.commit()
        if erklaerung.bestaetigt_am is None:
            abschnitt = texte.get("eingang_" + erklaerung.art) or {}
            eingang = _utc(erklaerung.eingegangen_am).astimezone()
            werte = {
                **nur, "name": _einzeilig(erklaerung.name),
                "grund": _einzeilig(erklaerung.grund) or "-",
                "weise": str((texte.get("kuendigung_weisen") or {}).get(erklaerung.weise) or ""),
                "zum": _tag(erklaerung.zum) or eingang.strftime("%d.%m.%Y"),
                "eingang": eingang.strftime("%d.%m.%Y um %H:%M Uhr"),
                "betreiber_name": str(einstellungen.get("betreiber_name") or "")}
            ok, _ = meldung_service.sende_mail(
                db, erklaerung.mail, shop.setze_ein(abschnitt.get("betreff") or "", werte),
                _mit_fuss(shop.setze_ein(
                    _ohne_leere_zeilen(abschnitt.get("text") or "", werte), werte), einstellungen),
                titel=str(abschnitt.get("titel") or ""),
                antwort_an=str(einstellungen.get("betreiber_mail") or ""),
                absender=meldung_service.ABSENDER_FREIMARKEN)
            if ok:
                erklaerung.bestaetigt_am = jetzt
            else:
                erklaerung.fehlversuch_am = jetzt
            db.commit()


def _tag(text: str) -> str:
    """JJJJ-MM-TT als TT.MM.JJJJ - "" bei allem anderen."""
    teile = str(text or "").split("-")
    return ".".join(reversed(teile)) if len(teile) == 3 else ""


def _raeume_erklaerungen(db: Session) -> None:
    """Die Kopie geht, wenn es weder die Bestellung noch die Erklaerung der Seite mehr gibt."""
    ohne_beleg = set(db.scalars(select(ShopErklaerung.nummer).where(
        ShopErklaerung.nummer.not_in(select(ShopBestellung.nummer)))))
    for nummer in ohne_beleg:
        if not sdb.lies("SELECT nummer FROM vertragserklaerungen WHERE nummer = :nummer",
                        {"nummer": nummer}, grenze=1):
            db.execute(delete(ShopErklaerung).where(ShopErklaerung.nummer == nummer))
            db.commit()


# ----------------------------------------------------------------- 5. Bezahlte

def _bearbeite_bezahlte(db: Session, kontext: dict[str, Any],
                        bericht: dict[str, Any]) -> None:
    belege = list(db.scalars(select(ShopBestellung).where(
        ShopBestellung.bezahlt_am.is_not(None),
        ShopBestellung.storniert_am.is_(None),
        # Eine zurueckgenommene Leistung geht nie wieder hinaus - auch nicht, wenn ihr
        # Plan noch auf den Server wartete (sonst saetze der naechste Takt sie neu).
        ShopBestellung.zurueckgenommen_am.is_(None),
        ShopBestellung.fehlversuche < GRENZE_VERSUCHE,
        (ShopBestellung.freigeschaltet_am.is_(None)) | (ShopBestellung.fertigmail_am.is_(None)),
    ).order_by(ShopBestellung.bezahlt_am).limit(50)))
    for beleg in belege:
        try:
            _bearbeite_eine(db, beleg, kontext, bericht)
        except Exception as fehler:  # noqa: BLE001 - eine Bestellung nimmt die naechste nicht mit
            db.rollback()
            _vermerke(db, beleg, _satz(fehler))


def _bringe_stand(beleg: ShopBestellung, ziel: str) -> None:
    """Den Bestellstand der Seite auf ``ziel`` vorziehen - Schritt fuer Schritt und je
    Schritt nur aus dem erwarteten Vorzustand.

    DIE ZEITPUNKTE KOMMEN VOM BELEG und nicht von der Uhr dieses Laufs: ``bezahlt_am``
    ist die Bestaetigung der Zahlung, ``freigeschaltet_am`` die Freischaltung. Der Takt ist
    ab Werk aus, und die Seite kann eine Weile fehlen; nachgezogen mit der Laufzeit
    zaehlte der Kostenbalken der Seite eine Zahlung im falschen Monat.

    EINE BESTAETIGTE ZAHLUNG GEHT IMMER UEBER "bezahlt", auch auf dem Weg nach "storniert"
    (Betreiberentscheidung 01.12.2026): Sie ist ein Beleg und wird aufbewahrt. Direkt von
    "eingegangen" nach "storniert" bliebe bezahlt_am leer, und die Seite loeschte sie nach
    der Frist wie eine unbezahlte.
    """
    nummer = beleg.nummer
    if ziel == "bezahlt":
        sdb.wechsle_zustand(nummer, "eingegangen", "bezahlt", stempel=beleg.bezahlt_am)
    elif ziel == "freigeschaltet":
        if not sdb.wechsle_zustand(nummer, "bezahlt", "freigeschaltet",
                                   stempel=beleg.freigeschaltet_am):
            if sdb.wechsle_zustand(nummer, "eingegangen", "bezahlt",
                                   stempel=beleg.bezahlt_am):
                sdb.wechsle_zustand(nummer, "bezahlt", "freigeschaltet",
                                    stempel=beleg.freigeschaltet_am)
    elif ziel == "storniert":
        if beleg.bezahlt_am is not None:
            sdb.wechsle_zustand(nummer, "eingegangen", "bezahlt", stempel=beleg.bezahlt_am)
            sdb.wechsle_zustand(nummer, "bezahlt", "storniert")
        elif not sdb.wechsle_zustand(nummer, "eingegangen", "storniert"):
            sdb.wechsle_zustand(nummer, "bezahlt", "storniert")


def _freischalter(art: str):
    """Wie eine Art freigeschaltet wird - ``None``: nichts zu liefern (Kaffeekasse).

    Eine UNBEKANNTE Art wirft, und zwar vor der Vertragsbestaetigung: Sie galte sonst
    als "nichts zu liefern" und bekaeme Vertragsmail und "freigeschaltet", ohne dass
    etwas geliefert wird.
    """
    if art in ("goldmark", "gutschein"):
        return _freischalten_beleg
    if art == "mitgliedschaft":
        return _freischalten_mitglied
    if art == "kaffeekasse":
        return None
    raise shop.ShopFehler("Die Art '" + str(art or "")[:16] + "' kennt der Takt nicht - "
                          "keine Vertragsbestätigung, nichts freigeschaltet.")


def _stufenwechsel(db: Session, beleg: ShopBestellung) -> str:
    """Laeuft fuer den Empfaenger eine Shop-Mitgliedschaft einer ANDEREN Stufe? Der Satz - oder "".

    BETREIBERENTSCHEIDUNG (29.11.2026, spaeter aenderbar): Eine andere Stufe beginnt
    erst, wenn die laufende abgelaufen ist; dieselbe Stufe verlaengert. Je Knoten
    angehaengt liefen sonst parzellen.2 und parzellen.4 auf zwei Uhren, der geteilte
    Weltknoten haengte an das Ende der anderen Stufe, und Mail und Abzeichen naennten
    ein Ende, das die Zuschlaege nicht tragen.

    "Laeuft" heisst: nicht storniert und ein ``mitglied_bis`` in der Zukunft - auch bei
    einem Beleg, dessen Plan schon steht, der aber noch auf den Server wartet. Sonst
    kaemen zwei gleichzeitig bezahlte Stufen beide durch. Ohne Shop-Beleg einer anderen
    Stufe fragt ``_stufenwechsel_von_hand`` die von Hand eingetragenen Zeilen.
    """
    jetzt = _jetzt()
    spaeteste: tuple[str, datetime] | None = None
    for alt in db.scalars(select(ShopBestellung).where(
            ShopBestellung.empfaenger == beleg.empfaenger,
            ShopBestellung.art == "mitgliedschaft",
            ShopBestellung.nummer != beleg.nummer,
            ShopBestellung.storniert_am.is_(None),
            ShopBestellung.zurueckgenommen_am.is_(None),
            ShopBestellung.mitglied_bis.is_not(None))):
        bis = _utc(alt.mitglied_bis)
        if not alt.stufe or alt.stufe == beleg.stufe or bis is None or bis <= jetzt:
            continue
        if spaeteste is None or bis > spaeteste[1]:
            spaeteste = (alt.stufe, bis)
    if spaeteste is None:
        return _stufenwechsel_von_hand(db, beleg, jetzt)
    return ("Stufenwechsel: Stufe " + spaeteste[0] + " läuft noch bis "
            + spaeteste[1].strftime("%d.%m.%Y %H:%M") + " UTC - bitte von Hand klären.")


def _stufenwechsel_von_hand(db: Session, beleg: ShopBestellung, jetzt: datetime) -> str:
    """Laeuft beim Empfaenger eine VON HAND eingetragene Mitgliedschaft desselben
    Zuschlags mit einer anderen Zahl? Der Satz - oder "".

    Der zweite Weg zur selben Lage: Eine Handzeile parzellen.4 neben einer gekauften
    parzellen.2 laesst die bezahlten Tage nicht wirken, denn das Plugin nimmt die hoechste
    Zahl. Die Zeilen aus dem Shop (``HERKUNFT``) bleiben hier draussen - die deckt schon
    die Abfrage der Belege, und ein zweiter Riegel fuer dieselben Zeilen verdeckte sie.
    ``bis`` None heisst unbefristet und laeuft damit immer.
    """
    from app.models.freimarken_mitgliedschaft import FreimarkenMitgliedschaft
    from app.services import freimarken_mitglied_service as fms

    server = _server_fuer(db, beleg)
    if server is None:
        return ""     # das meldet der Zweig "kein Shop-Server" weiter unten
    spaeteste: tuple[str, datetime | None] | None = None
    for recht in shop.zerlege_rechte(beleg.rechte):
        extra = shop.MUSTER_EXTRA.match(recht)
        if extra is None:
            continue
        name, zahl = extra.group(1), int(extra.group(2))
        for eintrag in db.scalars(select(FreimarkenMitgliedschaft).where(
                FreimarkenMitgliedschaft.server_id == server.id,
                FreimarkenMitgliedschaft.spieler_kennung == str(beleg.empfaenger or "").lower(),
                FreimarkenMitgliedschaft.zuschlag_name == name,
                FreimarkenMitgliedschaft.zuschlag_zahl != zahl,
                FreimarkenMitgliedschaft.zahlung_herkunft != HERKUNFT)):
            if not fms.laeuft(eintrag, stichtag=jetzt):
                continue
            bis = _utc(eintrag.bis)
            if spaeteste is None or (spaeteste[1] is not None and (
                    bis is None or bis > spaeteste[1])):
                spaeteste = (eintrag.zuschlag_name + "." + str(eintrag.zuschlag_zahl), bis)
    if spaeteste is None:
        return ""
    ende = ("unbefristet" if spaeteste[1] is None
            else "bis " + spaeteste[1].strftime("%d.%m.%Y %H:%M") + " UTC")
    return ("Stufenwechsel: von Hand eingetragen " + spaeteste[0] + " läuft noch " + ende
            + " - bitte von Hand klären.")


def _bearbeite_eine(db: Session, beleg: ShopBestellung, kontext: dict[str, Any],
                    bericht: dict[str, Any]) -> None:
    einstellungen = _einstellungen(kontext)
    texte = shop.mailtexte()
    try:
        freischalten = _freischalter(beleg.art)
    except shop.ShopFehler as fehler:
        # Angehalten und gemeldet, EINMAL - nur vermerkt stuende es jeden Takt wieder
        # da, und niemand erfuehre davon.
        _halte_an(db, beleg, str(fehler))
        return
    if beleg.freigeschaltet_am is None:
        _bringe_stand(beleg, "bezahlt")
        # VOR der Vertragsbestaetigung: Solange sie nicht hinaus ist, laesst sich die
        # Bestellung noch stornieren.
        if beleg.art == "mitgliedschaft":
            satz = _stufenwechsel(db, beleg)
            if satz:
                _halte_an(db, beleg, satz)
                return
        if beleg.art == "goldmark":
            vorige = _vorige_goldbestellung(db, beleg)
            if vorige is not None:
                # Kein Fehlversuch und kein Anhalten: Es geht von selbst weiter.
                _vermerke(db, beleg, _satz_wartet(beleg, vorige))
                return

    # ZUERST die Vertragsbestaetigung (Paragraf 312f BGB). Ohne sie wird nicht
    # freigeschaltet - die Freischaltung ist die Annahme, und angenommen wird nur ein
    # Vertrag, dessen Bedingungen der Kaeufer auf einem dauerhaften Datentraeger hat.
    # Unter dem Schloss, das auch storniere nimmt: frisch gelesen, gesendet, vermerkt.
    if beleg.vertragsmail_am is None:
        with shop.SCHLOSS_VERTRAG:
            db.refresh(beleg)
            if beleg.storniert_am is not None:
                return
            if beleg.vertragsmail_am is None:
                werte = _werte_fuer(beleg, einstellungen, texte)
                platz = {schluessel: str(einstellungen.get(schluessel) or "")
                         for schluessel in ("betreiber_name", "betreiber_anschrift",
                                            "betreiber_mail", "betreiber_telefon",
                                            "bearbeitungszeit")}
                try:
                    teile = shop.rechtstexte(beleg.fassung, platz)
                except shop.ShopFehler as fehler:
                    # Nicht freigegeben, veraendert oder fehlend: angehalten und EINMAL
                    # gemeldet - nur vermerkt stuende es jeden Takt wieder da.
                    _halte_an(db, beleg, str(fehler))
                    return
                zust = texte.get("zustimmungen") or {}
                zeilen = [str(zust.get("kenntnis") or "")]
                for feld, schluessel in (("zustimmung_beginn", "beginn"),
                                         ("zustimmung_erloeschen", "erloeschen"),
                                         ("zustimmung_alter", "alter")):
                    if getattr(beleg, feld):
                        zeilen.append(str(zust.get(schluessel) or ""))
                zeilen = [z for z in zeilen if z]
                werte["zustimmungen"] = chr(10).join(zeilen)
                anhaenge = _vertrag_anhang(beleg, werte, zeilen, teile, platz)
                werte["rechtstexte"] = "" if anhaenge else (chr(10) * 2).join(
                    inhalt.strip() for _, inhalt in teile)
                werte["unterlagen"] = shop.setze_ein(str((texte.get("unterlagen") or {}).get(
                    "anhang" if anhaenge else "text") or ""), werte)
                ok, satz = _mail(db, beleg, texte.get("vertrag") or {}, werte, einstellungen,
                                 anhaenge=anhaenge)
                if not ok:
                    _vermerke(db, beleg, "Vertragsbestätigung: " + satz)
                    return
                beleg.vertragsmail_am = _jetzt()
                db.commit()

    if beleg.freigeschaltet_am is None:
        server = _server_fuer(db, beleg)
        if server is None:
            _vermerke(db, beleg, "Es ist kein Shop-Server eingestellt - auf ihm landet die "
                                 "Freischaltung (Seite /shop).")
            return
        if freischalten is not None and not freischalten(db, beleg, server):
            return
        # Eine Ruecknahme kann direkt nach dem Senden (Schloss frei) gestempelt haben:
        # Dann weder "freigeschaltet" noch die Mail dazu (Prueferbefund P21).
        db.commit()
        db.refresh(beleg)
        if beleg.zurueckgenommen_am is not None:
            return
        beleg.freigeschaltet_am = _jetzt()
        beleg.letzter_fehler = ""
        db.commit()
        bericht["freigeschaltet"] += 1

    # DANACH der Stand und die Mail "freigeschaltet" - nicht nach einer Ruecknahme.
    db.commit()
    db.refresh(beleg)
    if beleg.zurueckgenommen_am is not None:
        return
    _bringe_stand(beleg, "freigeschaltet")
    if beleg.fertigmail_am is None:
        werte = _werte_fuer(beleg, einstellungen, texte)
        anhaenge: tuple[tuple[str, bytes], ...] = ()
        if beleg.art == "gutschein":
            from app.services.app_setting_service import get_network_domain

            # Eingeloest wird auf dem Server, dessen Plugin den Gutschein angelegt hat.
            server = _server_fuer(db, beleg)
            werte["code"] = _code_fuer_mail(db, beleg, server)
            if not werte["code"]:
                return
            werte["server"] = server.name
            adresse = _spieladresse(server, get_network_domain(db))
            werte["adresse"] = "Serveradresse: " + adresse if adresse else ""
            anhaenge = _gutschein_anhang(db, beleg, server, werte["code"], einstellungen)
            werte["anhang"] = str((texte.get("geschenkzeilen") or {}).get(
                "anhang") or "") if anhaenge else ""
        abschnitt = (texte.get("freigeschaltet") or {}).get(beleg.art) or {}
        ok, satz = _mail(db, beleg, abschnitt, werte, einstellungen, anhaenge=anhaenge)
        if ok:
            beleg.fertigmail_am = _jetzt()
            beleg.letzter_fehler = ""
            db.commit()
        else:
            _vermerke(db, beleg, "Mail 'freigeschaltet': " + satz)


def _server_fuer(db: Session, beleg: ShopBestellung):
    from app.models.server import Server

    if beleg.server_id is not None:
        server = db.get(Server, beleg.server_id)
        if server is not None and server.freimarken_enabled:
            return server
    server = shop.shop_server(db)
    if server is not None:
        beleg.server_id = server.id
        db.commit()
    return server


# ---------------------------------------------------- Freischalten: Goldmark, Gutschein

def _beleg_beim_plugin(server, nummer: str) -> dict[str, Any] | None:
    from app.services import freimarken_db_service as fdb

    zeilen = fdb.frage(server, "SELECT bestellung, art, spieler, code_hash, goldmark, am "
                               "FROM freischaltungen WHERE bestellung = :nummer",
                       {"nummer": nummer}, grenze=1)
    return zeilen[0] if zeilen else None


# Die Gutschrift zu einem Goldmark-Beleg: der Grund, mit dem das Plugin sie bucht, und
# der, mit dem der Betreiber sie nach einem "Beleg ohne Gold" von Hand nachbucht
# (freimarken goldgeld). Ohne den zweiten hielte eine nachgebuchte Bestellung nach
# 'Erneut versuchen' gleich wieder an.
GRUENDE_GUTSCHRIFT = ("goldkauf", "betreiber_goldgutschrift")

# Wie weit eine Gutschrift VOR ihrem Beleg stehen darf. Den Beleg datiert das Plugin
# mit der Uhr seines Rechners, die Buchung die Datenbank mit UTC_TIMESTAMP(3) - zwei
# Uhren, und die der Datenbank darf ein wenig nachgehen.
UHRENSPIEL = timedelta(minutes=5)

# So lange wartet eine Goldbestellung noch, nachdem die vorige desselben Empfaengers und
# Betrags freigeschaltet ist (``_vorige_goldbestellung``). Ihr Fenster beginnt bei ihrem
# Beleg minus UHRENSPIEL; mit dem doppelten Abstand liegen weder der Beleg der vorigen
# noch deren Gutschrift darin - auch keine, die der Betreiber von Hand nachgebucht hat.
ABSTAND_GOLD = 2 * UHRENSPIEL


def _gold_gebucht(server, vorhanden: dict[str, Any]) -> bool:
    """Steht zum Goldmark-Beleg eine Gutschrift in ``goldbuchungen``? Nur lesend.

    Spieler, Betrag und Grund wie beim Beleg, Zeit ab dem Beleg (abzueglich
    ``UHRENSPIEL``). Das Plugin legt ERST den Beleg an und bucht DANN; wirft die Buchung,
    steht ein Beleg ohne Gold da (BELEG_OHNE_GOLD), und den sieht man nur hier.

    GEZAEHLT, nicht nur gefragt: Eine Buchung zeigt auf keine Bestellung. Zwei Belege
    ueber denselben Betrag fuer denselben Spieler kurz nacheinander fallen in dasselbe
    Fenster - die Gutschrift des einen saehe sonst wie die des anderen aus. Gebucht ist
    darum nur, wenn ab derselben Grenze mindestens so viele Gutschriften wie Belege stehen.
    """
    return _ist_gebucht(*_gold_zaehlung(server, vorhanden))


def _ist_gebucht(n_beleg: int, n_buch: int) -> bool:
    return n_beleg >= 1 and n_buch >= n_beleg


def _gold_zaehlung(server, vorhanden: dict[str, Any]) -> tuple[int, int]:
    """Belege und Gutschriften im Fenster des Belegs: ``(n_beleg, n_buch)``.

    Beide Zahlen gehen in den Haltetext: Stehen mehrere Belege im Fenster, ist nicht
    gesagt, WELCHER das Gold fehlt - nur, wie oft.
    """
    from app.services import freimarken_db_service as fdb

    am = sdb.als_zeit(vorhanden.get("am"))
    if am is None:
        return 0, 0
    werte = {"spieler": str(vorhanden.get("spieler") or "").lower(),
             "betrag": int(vorhanden.get("goldmark") or 0),
             "ab": sdb.fuer_datenbank(am - UHRENSPIEL)}
    belege = fdb.frage(server, "SELECT COUNT(*) AS n FROM freischaltungen WHERE art = 'gold'"
                               " AND spieler = :spieler AND goldmark = :betrag"
                               " AND am >= :ab", werte, grenze=1)
    buchungen = fdb.frage(server, "SELECT COUNT(*) AS n FROM goldbuchungen WHERE spieler ="
                                  " :spieler AND betrag = :betrag AND zeitpunkt >= :ab AND"
                                  " grund IN ('" + "', '".join(GRUENDE_GUTSCHRIFT) + "')",
                          werte, grenze=1)
    n_beleg = int((belege[0].get("n") if belege else 0) or 0)
    n_buch = int((buchungen[0].get("n") if buchungen else 0) or 0)
    return n_beleg, n_buch


def _satz_ohne_gold(goldmark: int, n_beleg: int, n_buch: int) -> str:
    """Der Haltetext bei einem Beleg ohne Gold - mit den Zahlen, sobald es mehrere sind.

    Hielten zwei Bestellungen mit demselben Satz an, buchte, wer beiden folgt, zweimal
    nach; danach staenden genug Gutschriften da, und das Zuviel fiele nirgends auf.
    """
    if n_beleg <= 1:
        return ("Beim Plugin steht der Beleg, aber keine Gutschrift über " + str(goldmark)
                + " Goldmark (Beleg ohne Gold) - angehalten. Bitte von Hand gutschreiben "
                "(freimarken goldgeld) und danach 'Erneut versuchen'.")
    fehlt = max(n_beleg - n_buch, 1)
    return ("Beim Plugin stehen für diesen Spieler " + str(n_beleg) + " Belege über "
            + str(goldmark) + " Goldmark kurz nacheinander, aber nur " + str(n_buch)
            + " Gutschrift(en) (Beleg ohne Gold) - angehalten. Welche Bestellung ohne Gold "
            "blieb, nennt die Zeile 'BELEG OHNE GOLD' im Serverprotokoll. Bitte "
            + str(fehlt) + "-mal von Hand gutschreiben (freimarken goldgeld), nicht einmal "
            "je angehaltener Bestellung, und danach bei jeder betroffenen 'Erneut versuchen'.")


def _vorige_goldbestellung(db: Session, beleg: ShopBestellung) -> ShopBestellung | None:
    """Die Goldbestellung desselben Empfaengers und Betrags, auf die diese wartet - oder None.

    BETREIBERENTSCHEIDUNG (01.12.2026): Je Empfaenger und Betrag geht EINE Goldbestellung
    nach der anderen an die Konsole. Eine weitere wartet, bis die vorige freigeschaltet
    oder storniert ist - auch wenn die vorige angehalten ist. Eine Gutschrift zeigt auf
    keine Bestellung (``_gold_zaehlung``); stuenden zwei unbestaetigte Belege im selben
    Fenster, hielte mit der Bestellung ohne Gold auch die richtig gebuchte an. "Frueher"
    heisst: zuerst bezahlt, bei gleicher Zeit die kleinere Nummer.

    UND NOCH ``ABSTAND_GOLD`` NACH DEREN FREISCHALTUNG: Eine angehaltene vorige wird nach
    einer Handbuchung im selben Takt freigeschaltet, in dem die naechste hinausginge. Fehlte
    auch deren Gold, zaehlte ``_gold_zaehlung`` die Handgutschrift der vorigen fuer sie -
    ihr Beleg liegt dann laengst vor dem Fenster, die Gutschrift aber darin -, und sie
    galte ohne Gold als gebucht.

    Gefragt wird VOR der Vertragsbestaetigung (``_bearbeite_eine``): Solange eine
    Bestellung wartet, laesst sie sich noch stornieren.
    """
    if beleg.bezahlt_am is None:
        return None
    gleiche = (ShopBestellung.art == "goldmark",
               ShopBestellung.empfaenger == beleg.empfaenger,
               ShopBestellung.goldmark == beleg.goldmark,
               ShopBestellung.nummer != beleg.nummer,
               ShopBestellung.storniert_am.is_(None))
    offen = db.scalars(select(ShopBestellung).where(
        *gleiche,
        ShopBestellung.bezahlt_am.is_not(None),
        ShopBestellung.freigeschaltet_am.is_(None),
        (ShopBestellung.bezahlt_am < beleg.bezahlt_am)
        | ((ShopBestellung.bezahlt_am == beleg.bezahlt_am)
           & (ShopBestellung.nummer < beleg.nummer)),
    ).order_by(ShopBestellung.bezahlt_am, ShopBestellung.nummer).limit(1)).first()
    if offen is not None:
        return offen
    return db.scalars(select(ShopBestellung).where(
        *gleiche,
        ShopBestellung.freigeschaltet_am > _jetzt() - ABSTAND_GOLD,
    ).order_by(ShopBestellung.freigeschaltet_am.desc()).limit(1)).first()


def _satz_wartet(beleg: ShopBestellung, vorige: ShopBestellung) -> str:
    """Der Vermerk an einer wartenden Goldbestellung - mit dem Ausweg, den es gerade gibt.

    Stornieren laesst sich nur, was noch keine Vertragsbestaetigung hat (``storniere``):
    "oder storniert" steht nur, solange das fuer die vorige gilt, und der Satz zum eigenen
    Storno nur, solange es fuer diese gilt.
    """
    anfang = ("Wartet auf " + vorige.nummer + ": dieselben " + str(beleg.goldmark)
              + " Goldmark für denselben Empfänger - ")
    frei = _utc(vorige.freigeschaltet_am)
    if frei is not None:
        satz = (anfang + "sie ist eben freigeschaltet; diese geht frühestens "
                + (frei + ABSTAND_GOLD).strftime("%d.%m.%Y %H:%M") + " UTC hinaus, damit "
                "Beleg und Gutschrift der vorigen nicht für diese zählen.")
    else:
        satz = (anfang + "erst wenn sie freigeschaltet"
                + (" oder storniert" if vorige.vertragsmail_am is None else "")
                + " ist, geht diese hinaus.")
    if beleg.vertragsmail_am is None:
        satz += " Bis dahin lässt sich diese noch stornieren."
    return satz


def _befehl_und_erwartung(db: Session, beleg: ShopBestellung,
                          server=None) -> tuple[str, dict[str, Any]]:
    """Die Konsolenzeile - NUR aus geprueften Teilen - und was der Beleg tragen muss.

    Der Gutscheinhash: HMAC mit dem Codegeheimnis, das das Plugin DIESES Servers hat
    (``code_geheimnis_service.fuer_server``), sonst SHA-256 [S48]. Ein Beleg in einer
    anderen gueltigen Form passt weiter (``code_hash_alt``, siehe ``_annehmbar``) - eine
    Nummer wird nie in der anderen Form neu gesendet."""
    nummer = beleg.nummer
    if not shop.MUSTER_NUMMER.match(nummer):
        raise shop.ShopFehler("Die Bestellnummer hat nicht die Form FM-XXXXXXXX.")
    gold = int(beleg.goldmark or 0)
    if not 1 <= gold <= shop.HOECHSTENS_GOLD:
        raise shop.ShopFehler("Die Goldmark liegen nicht zwischen 1 und "
                              + str(shop.HOECHSTENS_GOLD) + ".")
    if beleg.art == "goldmark":
        if not shop.MUSTER_UUID.match(beleg.empfaenger or ""):
            raise shop.ShopFehler("Der Empfänger ist keine UUID.")
        return ("freimarken freischaltung gold " + nummer + " " + beleg.empfaenger + " "
                + str(gold), {"art": "gold", "spieler": beleg.empfaenger, "goldmark": gold})
    from app.services import code_geheimnis_service

    code = shop.leite_code_ab(shop.gutschein_geheimnis(db), nummer)
    geheimnis = code_geheimnis_service.fuer_server(server) if server is not None else None
    pruefsumme = shop.code_hash(code, geheimnis)
    if not shop.MUSTER_HASH.match(pruefsumme):
        raise shop.ShopFehler("Der Hash hat nicht die Form von 64 Hexzeichen.")
    erwartet: dict[str, Any] = {"art": "gutschein", "code_hash": pruefsumme, "goldmark": gold}
    alt = [form for form in _annehmbar(code, server) if form != pruefsumme]
    if alt:
        erwartet["code_hash_alt"] = alt
    return ("freimarken freischaltung gutschein " + nummer + " " + pruefsumme + " "
            + str(gold), erwartet)


def _annehmbar(code: str, server) -> list[str]:
    """Jede Form, in der der Gutscheinbeleg beim Plugin stehen darf [S48]: mit der Abschrift
    des Servers, mit der Quelle (die Abschrift fehlt etwa nach einer Wiederherstellung -
    Sicherungen tragen sie nie) und SHA-256 (Belege von vor dem Geheimnis). Gesendet wird
    trotzdem nur die Form der Abschrift."""
    from app.services import code_geheimnis_service

    formen: list[str] = []
    eigen = code_geheimnis_service.fuer_server(server) if server is not None else None
    for geheimnis in (eigen, code_geheimnis_service.lies()):
        for form in shop.code_formen(code, geheimnis):
            if form not in formen:
                formen.append(form)
    return formen


def _passt(vorhanden: dict[str, Any], erwartet: dict[str, Any]) -> bool:
    """Traegt der Beleg des Plugins genau den Inhalt dieser Bestellung?"""
    if str(vorhanden.get("art") or "") != erwartet["art"]:
        return False
    try:
        if int(vorhanden.get("goldmark") or 0) != erwartet["goldmark"]:
            return False
    except (TypeError, ValueError):
        return False
    from app.services import code_geheimnis_service

    if "spieler" in erwartet and str(vorhanden.get("spieler") or "").lower() != erwartet[
            "spieler"]:
        return False
    if "code_hash" in erwartet:
        # Zeitkonstant und in jeder Form, die gelten darf [S48].
        steht = vorhanden.get("code_hash")
        formen = [erwartet["code_hash"]] + list(erwartet.get("code_hash_alt") or [])
        treffer = [code_geheimnis_service.gleich(steht, form) for form in formen]
        if not any(treffer):
            return False
    return True


def _halte_an(db: Session, beleg: ShopBestellung, satz: str) -> None:
    """Die Bestellung anhalten und den Betreiber benachrichtigen."""
    beleg.fehlversuche = GRENZE_VERSUCHE
    _vermerke(db, beleg, satz)
    _melde_betreiber(db, "angehalten", beleg)


def _melde_betreiber(db: Session, anlass: str, beleg: ShopBestellung) -> None:
    """Die Meldung ``meldung.<anlass>`` der Mailtexte an den Betreiber - NUR Nummer, Art und
    Betrag, denn ntfy ist ein fremder Dienst."""
    from app.services import meldung_service

    meldung = (shop.mailtexte().get("meldung") or {}).get(anlass) or {}
    nur = {"nummer": beleg.nummer, "art": shop.art_name(beleg.art),
           "betrag": shop.betrag_text(beleg.preis_cent)}
    meldung_service.melde(shop.setze_ein(meldung.get("titel") or "", nur),
                          shop.setze_ein(meldung.get("text") or "", nur), db=db,
                          ereignis="bestellung")


def _sende(db: Session, beleg: ShopBestellung, server, befehl: str) -> bool:
    """Eine Zeile an die Konsole - mit der user_id des Bestaetigers. True: gesendet.

    Wurde NICHT gesendet, steht der Grund schon am Beleg, und zwar je Lage anders:

    * Fehlt der Bestaetiger oder darf er die Zeile nicht (mehr) senden (herabgestuft):
      angehalten und gemeldet. Das ist kein Warten - es aendert sich von selbst nie.
    * Laeuft der Prozess des Servers nicht: "Wartet auf den Server", ohne Konsolenaufruf,
      ohne Audit und ohne Fehlversuch. Ein Audit je Takt verdraengte sonst ueber Nacht
      die echten Korrekturen aus dem Freimarken-Protokoll (die letzten 200 Zeilen).

    Ins Audit kommt nur, was wirklich gesendet ist. ``system_fallback=False``: Ohne
    Nutzer gaebe es keine Stufenpruefung, und genau die soll an der Sendestelle bleiben.
    """
    from app.services import audit_service, freimarken_service, process_service

    if beleg.bezahlt_von_user_id is None:
        _halte_an(db, beleg, "Wer die Zahlung bestätigt hat, ist nicht mehr bekannt - "
                             "angehalten. 'Erneut versuchen' durch einen Super-Admin "
                             "sendet mit dessen Recht.")
        return False
    absage = process_service._darf_befehl(db, beleg.bezahlt_von_user_id, befehl,
                                          system_fallback=False)
    if absage:
        _halte_an(db, beleg, "Der Bestätiger darf die Freischaltung nicht mehr senden ("
                  + absage + ") - angehalten. 'Erneut versuchen' durch einen Super-Admin "
                  "sendet mit dessen Recht.")
        return False
    if not process_service.is_running(server.id):
        _vermerke(db, beleg, "Wartet auf den Server: " + server.name + " läuft nicht - "
                             "der nächste Takt versucht es wieder.")
        return False
    ok, meldung = process_service.send_console_command(
        db, server, befehl, beleg.bezahlt_von_user_id, system_fallback=False)
    if not ok:
        _vermerke(db, beleg, "Wartet auf den Server: " + meldung)
        return False
    audit_service.log_action(
        db, action=shop.AKTION_FREISCHALTUNG, user_id=beleg.bezahlt_von_user_id,
        server_id=server.id,
        details=(befehl + freimarken_service.TRENNER_GRUND + "Shop-Bestellung "
                 + beleg.nummer + " | gesendet: ja"))
    return True


def _freischalten_beleg(db: Session, beleg: ShopBestellung, server) -> bool:
    befehl, erwartet = _befehl_und_erwartung(db, beleg, server)
    # Ob eine Goldbestellung auf eine vorige wartet, fragt _bearbeite_eine schon VOR der
    # Vertragsbestaetigung - hier ein zweites Mal verdeckte es jene Stelle.
    vorhanden = _beleg_beim_plugin(server, beleg.nummer)
    if vorhanden is not None:
        if not _passt(vorhanden, erwartet):
            _halte_an(db, beleg, "Beim Plugin steht zu dieser Nummer ein Beleg mit ANDEREM "
                                 "Inhalt - angehalten, bitte von Hand prüfen.")
            return False
        if erwartet["art"] == "gold":
            n_beleg, n_buch = _gold_zaehlung(server, vorhanden)
            if not _ist_gebucht(n_beleg, n_buch):
                _halte_an(db, beleg, _satz_ohne_gold(erwartet["goldmark"], n_beleg, n_buch))
                return False
        return True
    if not _sende(db, beleg, server, befehl):
        return False
    vorhanden = _beleg_beim_plugin(server, beleg.nummer)
    if vorhanden is not None and _passt(vorhanden, erwartet):
        if erwartet["art"] == "gold" and not _gold_gebucht(server, vorhanden):
            # Gleich nach dem Senden kann die Buchung noch fehlen: Das Plugin legt den
            # Beleg an und bucht erst danach. Angehalten wird erst im naechsten Takt.
            _vermerke(db, beleg, "Gesendet, der Beleg steht beim Plugin - die Gutschrift "
                                 "prüft der nächste Takt.")
            return False
        return True
    beleg.fehlversuche = int(beleg.fehlversuche or 0) + 1
    if beleg.fehlversuche >= GRENZE_VERSUCHE:
        _halte_an(db, beleg, "Gesendet, aber das Plugin hat nach " + str(GRENZE_VERSUCHE)
                  + " Versuchen keinen Beleg angelegt - angehalten. Der Ausgang steht in "
                  "der Serverkonsole hinter 'Freischaltung " + beleg.nummer + "'.")
    else:
        _vermerke(db, beleg, "Gesendet, aber noch kein Beleg beim Plugin (Versuch "
                  + str(beleg.fehlversuche) + " von " + str(GRENZE_VERSUCHE) + ").")
    return False


def _code_fuer_mail(db: Session, beleg: ShopBestellung, server) -> str:
    """Der Code fuer die Mail - und nur, wenn sein Hash beim Plugin steht.

    Neu abgeleitet und gegen den Beleg gehalten: Hat sich das Geheimnis geaendert,
    verspraeche die Mail einen Code, den /gutschein nicht kennt.
    """
    from app.services import code_geheimnis_service

    code = shop.leite_code_ab(shop.gutschein_geheimnis(db), beleg.nummer)
    vorhanden = _beleg_beim_plugin(server, beleg.nummer) if server is not None else None
    steht = vorhanden.get("code_hash") if vorhanden is not None else None
    treffer = [code_geheimnis_service.gleich(steht, form) for form in _annehmbar(code, server)]
    if vorhanden is None or not any(treffer):
        _halte_an(db, beleg, "Der Gutscheincode passt nicht zum Beleg beim Plugin - die "
                             "Mail mit dem Code ist angehalten.")
        return ""
    return shop.anzeigeform(code)


# Die Dokumente der Vertragsunterlagen, in der Folge von shop_service.RECHT_DATEIEN.
_TITEL_RECHT = {"agb.txt": "Allgemeine Geschäftsbedingungen", "widerruf.txt": "Widerrufsbelehrung",
                "widerrufsformular.txt": "Muster-Widerrufsformular"}


def _vertrag_anhang(beleg: ShopBestellung, werte: dict[str, Any], erklaerungen: list[str],
                    teile: list[tuple[str, str]],
                    platz: dict[str, str]) -> tuple[tuple[str, bytes], ...]:
    """Die Vertragsunterlagen als PDF. Scheitert es, stehen die Rechtstexte im Mailtext: Ohne sie
    ginge kein Vertrag hinaus, und das PDF ist nur ihre bessere Form."""
    from app.services import vertrag_pdf

    def wert(schluessel: str) -> str:
        # "Absender:      Oma" -> "Oma"
        return str(werte.get(schluessel) or "").partition(":")[2].strip()

    gebucht, _, wieviel = str(werte.get("gebucht") or "").partition(":")
    try:
        return (("Vertragsunterlagen.pdf", vertrag_pdf.baue(
            nummer=beleg.nummer, fassung=beleg.fassung,
            angaben=[("Bestellnummer", beleg.nummer),
                     ("Bestellt am", _ortszeit(_utc(beleg.angelegt_am)) if beleg.angelegt_am
                      else ""),
                     ("Artikel", werte["artikel"]), ("Inhalt", werte["inhalt"]),
                     (gebucht.strip(), wieviel.strip()), ("Empfänger", werte["empfaenger"]),
                     ("Absender", wert("absender")), ("Gruß", wert("gruss")),
                     ("Preis", werte["betrag"] + " (gemäß § 19 UStG ohne Umsatzsteuer)")],
            erklaerungen=[e.removeprefix("- ") for e in erklaerungen],
            texte=[(_TITEL_RECHT.get(datei, datei), text) for datei, text in teile],
            betreiber=chr(10).join(platz[s] for s in (
                "betreiber_name", "betreiber_anschrift", "betreiber_mail",
                "betreiber_telefon")))),)
    except Exception:  # noqa: BLE001 - dann stehen die Texte in der Mail
        logging.getLogger(__name__).exception("Vertragsunterlagen nicht gebaut")
        return ()


def _spieladresse(server, domain: str) -> str:
    """Unter welcher Adresse man den Server betritt - wie auf seiner Seite im Manager. Leer,
    wenn sie nicht feststeht; dann nennt der Gutschein keine."""
    name = str(server.gateway_hostname or "").strip().strip(".")
    if "." in name:
        return name
    return name + "." + domain if name and domain else ""


def _gutschein_anhang(db: Session, beleg: ShopBestellung, server, code: str,
                      einstellungen: dict[str, Any]) -> tuple[tuple[str, bytes], ...]:
    """Der Gutschein zum Ausdrucken. OHNE Bestellnummer, auch nicht im Dateinamen: Wer sie
    kennt, kann den Kauf ohne Anmeldung widerrufen oder kuendigen - und das PDF bekommt der
    Beschenkte. Scheitert es, geht die Mail mit dem Code trotzdem hinaus."""
    from app.services import gutschein_pdf
    from app.services.app_setting_service import get_network_domain

    try:
        domain = get_network_domain(db)
        betreiber = chr(10).join(str(einstellungen.get(s) or "").strip() for s in (
            "betreiber_name", "betreiber_anschrift"))
        return (("Gutschein-Die-Freimarken.pdf", gutschein_pdf.baue(
            code=code, goldmark=int(beleg.goldmark or 0), fuer=beleg.geschenk_fuer,
            von=beleg.geschenk_von, gruss=beleg.gruss, server=server.name,
            adresse=_spieladresse(server, domain), betreiber=betreiber)),)
    except Exception:  # noqa: BLE001 - der Code ist wichtiger als sein Papier
        logging.getLogger(__name__).exception("Gutschein-PDF nicht gebaut")
        return ()


# --------------------------------------------------------- Nachricht im Spiel

# So lange nach der Freischaltung versucht der Takt die Nachricht; danach waere sie seltsam.
NACHRICHT_HOECHSTENS = timedelta(days=14)
_SQL_NACHRICHT = "SELECT bestellung FROM geschenk_gruesse WHERE bestellung = :nummer"


def _was_text(beleg: ShopBestellung) -> str:
    """Was der Empfaenger bekommt, als fertiger Text: "55 Goldmark" oder der Artikelname."""
    text = (str(beleg.goldmark) + " Goldmark" if beleg.art == "goldmark"
            else " ".join(str(beleg.name or "").split()))
    return text[:80]


def geschenkzeile(beleg: ShopBestellung) -> str:
    """``freimarken geschenk <bestellung> <uuid> <nutzlast>`` - die Nutzlast traegt freien Text
    und darum Base64URL (die Konsole liest zeilenweise; GeschenkNutzlast im Plugin)."""
    import base64

    if not shop.MUSTER_NUMMER.match(beleg.nummer) or not shop.MUSTER_UUID.match(
            beleg.empfaenger or ""):
        raise shop.ShopFehler("Die Nachricht im Spiel braucht Nummer und Empfänger.")
    felder = ["1" if beleg.geschenk else "0", _was_text(beleg),
              beleg.geschenk_von if beleg.geschenk else "",
              "1" if beleg.geschenk and beleg.geschenk_von_gast else "0",
              beleg.gruss if beleg.geschenk else ""]
    roh = chr(10).join(" ".join(feld.split()) for feld in felder).encode("utf-8")
    return ("freimarken geschenk " + beleg.nummer + " " + beleg.empfaenger + " "
            + base64.urlsafe_b64encode(roh).decode("ascii").rstrip("="))


def _sende_nachrichten(db: Session, kontext: dict[str, Any], bericht: dict[str, Any]) -> None:
    """Dem Empfaenger im Spiel sagen, was er bekommen hat - sofort oder beim naechsten Beitritt
    (das macht das Plugin). Eine NETTE Geste, keine Leistung: Sie haelt nie eine Bestellung an.
    Ob sie ankam, sagt die Zeile des Plugins; dieselbe Zeile noch einmal ist dort folgenlos.
    ``leise``: Gruss und Absender gehoeren in kein Protokoll."""
    from app.services import freimarken_db_service as fdb
    from app.services import process_service

    jetzt = _jetzt()
    for beleg in list(db.scalars(select(ShopBestellung).where(
            ShopBestellung.konto != "", ShopBestellung.art.in_(("goldmark", "mitgliedschaft")),
            ShopBestellung.freigeschaltet_am.is_not(None),
            ShopBestellung.freigeschaltet_am > jetzt - NACHRICHT_HOECHSTENS,
            ShopBestellung.nachricht_am.is_(None),
            ShopBestellung.nachricht_versuche < GRENZE_VERSUCHE,
            ShopBestellung.zurueckgenommen_am.is_(None),
            ShopBestellung.storniert_am.is_(None),
    ).order_by(ShopBestellung.freigeschaltet_am).limit(20))):
        server = _server_fuer(db, beleg)
        if server is None or not process_service.is_running(server.id):
            continue
        # Wirft, solange das Plugin die Tabelle noch nicht hat (aelterer Stand): Dann bleibt
        # alles, wie es ist, und kein Versuch zaehlt.
        def steht() -> bool:
            return bool(fdb.frage(server, _SQL_NACHRICHT, {"nummer": beleg.nummer}, grenze=1))

        if not steht():
            ok, _ = process_service.send_console_command(
                db, server, geschenkzeile(beleg), None, system_fallback=True,
                leise="geschenk " + beleg.nummer)
            if not ok:
                continue
            beleg.nachricht_versuche = int(beleg.nachricht_versuche or 0) + 1
            db.commit()
            continue
        beleg.nachricht_am = _jetzt()
        db.commit()


# ---------------------------------------------------- Freischalten: Mitgliedschaft

def _plan_mitglied(db: Session, beleg: ShopBestellung, server,
                   knoten: list[str], jetzt: datetime) -> dict[str, datetime]:
    """Das Ende je Rechteknoten - Tage werden ANGEHAENGT, und zwar an EIN gemeinsames Ende.

    ende = max(jetzt, spaetestes laufendes bis UEBER ALLE KNOTEN des Artikels) + tage,
    fuer jeden Knoten dasselbe, mit seit = jetzt. Eine zweite Zeile mit seit = altes Ende
    galte erst ab dann, und die Rechtezeile reichte bis dahin nur bis zum alten Ende.

    BETREIBERENTSCHEIDUNG (01.12.2026): Laeuft fuer den Empfaenger eine von Hand
    eingetragene Mitgliedschaft derselben Stufe, haengen ALLE gekauften Rechte samt Welt
    an ihrem Ende - auch ein Recht, das die Handvergabe nicht enthielt (bis dahin
    geschenkt). Je Knoten getrennt gerechnet endete die Welt am Ende der frueheren Belege,
    die Zuschlaege am Handende plus Tage, und Mail, Abzeichen und beide Sperren
    (``mitglied_bis``) naennten ein Ende, bis zu dem nicht das ganze Paket wirkt. Das
    Plugin setzt genau das gesendete Ende - ein Ende hinter dem Handende verlaengert also auch
    eine von Hand gesetzte Welt.

    Woher die laufenden Enden kommen: fuer einen Zuschlag aus den Mitgliedschaften des
    Managers (auch den von Hand eingetragenen), fuer eine Welt aus den frueheren Belegen -
    eine Welt ist kein Zuschlag und hat dort keine Zeile. Eine unbefristete Zeile hat kein
    Ende, an das sich etwas haengen liesse, und zaehlt hier nicht.

    WIEDERHOLBAR: Hat ein abgebrochener Lauf schon Zeilen DIESES Belegs angelegt, gilt
    deren Ende. Neu gerechnet stuende die eigene Zeile unter den laufenden.
    """
    from app.models.freimarken_mitgliedschaft import FreimarkenMitgliedschaft
    from app.services import audit_service, freimarken_mitglied_service as fms
    from app.services import freimarken_service

    tage = timedelta(days=int(beleg.tage or 0))
    zuschlaege: dict[str, tuple[str, int]] = {}
    for recht in knoten:
        extra = shop.MUSTER_EXTRA.match(recht)
        if extra is not None:
            zuschlaege[recht] = (extra.group(1), int(extra.group(2)))

    schon: dict[str, datetime] = {}
    for recht, (name, zahl) in zuschlaege.items():
        zeile = db.scalars(select(FreimarkenMitgliedschaft).where(
            FreimarkenMitgliedschaft.server_id == server.id,
            FreimarkenMitgliedschaft.zahlung_beleg == beleg.nummer,
            FreimarkenMitgliedschaft.zuschlag_name == name,
            FreimarkenMitgliedschaft.zuschlag_zahl == zahl)).first()
        if zeile is not None and zeile.bis is not None:
            schon[recht] = _utc(zeile.bis)

    if schon:
        ende = max(schon.values())
    else:
        spaetestes = jetzt
        for recht in knoten:
            if recht in zuschlaege:
                name, zahl = zuschlaege[recht]
                enden = [_utc(e.bis) for e in db.scalars(select(FreimarkenMitgliedschaft).where(
                    FreimarkenMitgliedschaft.server_id == server.id,
                    FreimarkenMitgliedschaft.spieler_kennung == beleg.empfaenger,
                    FreimarkenMitgliedschaft.zuschlag_name == name,
                    FreimarkenMitgliedschaft.zuschlag_zahl == zahl,
                    FreimarkenMitgliedschaft.bis.is_not(None)))
                    if fms.laeuft(e, stichtag=jetzt)]
            else:
                enden = [_plan_lesen(alt).get(recht) for alt in db.scalars(
                    select(ShopBestellung).where(
                        ShopBestellung.empfaenger == beleg.empfaenger,
                        ShopBestellung.art == "mitgliedschaft",
                        ShopBestellung.nummer != beleg.nummer,
                        ShopBestellung.freigeschaltet_am.is_not(None),
                        ShopBestellung.storniert_am.is_(None),
                        ShopBestellung.zurueckgenommen_am.is_(None)))]
            for wann in enden:
                if wann is not None and wann > spaetestes:
                    spaetestes = wann
        ende = spaetestes + tage

    plan: dict[str, datetime] = {}
    for recht in knoten:
        if recht in zuschlaege and recht not in schon:
            name, zahl = zuschlaege[recht]
            eintrag = fms.lege_an(
                db, server_id=server.id, spieler_kennung=beleg.empfaenger,
                spieler_name=beleg.empfaenger_name, zuschlag_name=name, zuschlag_zahl=zahl,
                seit=jetzt, bis=ende, zahlung_herkunft=HERKUNFT, zahlung_beleg=beleg.nummer,
                grund="Shop-Bestellung " + beleg.nummer,
                angelegt_von_user_id=beleg.bezahlt_von_user_id)
            audit_service.log_action(
                db, action=freimarken_service.AKTION_MITGLIED,
                user_id=beleg.bezahlt_von_user_id, server_id=server.id,
                details=("angelegt: " + eintrag.spieler_kennung + " " + name + "."
                         + str(zahl) + freimarken_service.TRENNER_GRUND
                         + "Shop-Bestellung " + beleg.nummer))
        plan[recht] = ende
    return plan


def _plan_lesen(beleg: ShopBestellung) -> dict[str, datetime]:
    try:
        roh = json.loads(beleg.rechte_bis or "{}")
    except ValueError:
        return {}
    raus: dict[str, datetime] = {}
    for recht, wann in (roh.items() if isinstance(roh, dict) else []):
        zeit = sdb.als_zeit(wann)
        if zeit is not None:
            raus[str(recht)] = zeit
    return raus


def _knoten_der_bestellung(beleg: ShopBestellung) -> list[str]:
    """Die Knoten, die eine Mitgliedschaft setzt: die Rechte des Artikels und der
    Stufenknoten ``freimarken.mitgliedsstufe.<stufe>`` - an DIESER einen Stelle angehaengt.

    Der Stufenknoten ist die Frage "wer ist Mitglied, welche Stufe" im Plugin
    (Mitgliedsfrage). Aus der Stufe des Belegs abgeleitet und nicht aus der Artikelliste:
    Ein Artikel ohne die Zeile gaebe sonst Zuschlaege, aber keine Mitgliedschaft.
    """
    from app.services import freimarken_mitglied_service as fms

    knoten = shop.zerlege_rechte(beleg.rechte)
    if knoten and beleg.stufe and shop.MUSTER_STUFE.match(beleg.stufe):
        stufe = fms.stufenknoten(beleg.stufe)
        if stufe not in knoten:
            knoten.append(stufe)
    return knoten


def _ziel_je_knoten(db: Session, beleg: ShopBestellung, server, knoten: list[str],
                    plan: dict[str, datetime]) -> dict[str, datetime | None]:
    """Das Ende, das je Knoten hinausgeht: der Plan - oder mehr, wenn eine andere Quelle
    desselben Knotens laenger laeuft (``soll_ende``). ``None`` heisst unbefristet.

    Das Plugin setzt GENAU das gesendete Ende, ohne Maximum. Ginge nur der Plan hinaus,
    kuerzte ein Kauf eine unbefristete oder laengere Handvergabe desselben Knotens
    (Prueferbefund P20). Der Plan selbst bleibt das Ende des Belegs (Mail, Sperren).
    """
    from app.services import freimarken_mitglied_service as fms

    ziel: dict[str, datetime | None] = {}
    for recht in knoten:
        gedeckt, soll = fms.soll_ende(db, server.id, beleg.empfaenger, recht)
        if gedeckt and soll is None:
            ziel[recht] = None
        elif gedeckt and soll is not None and _utc(soll) > _utc(plan[recht]):
            ziel[recht] = _utc(soll)
        else:
            ziel[recht] = plan[recht]
    return ziel


def _deckt(vorhanden: dict[str, Any], spieler: str, plan_ende: datetime) -> bool:
    """Steht der Beleg des Plugins fuer diesen Spieler mit MINDESTENS dem Planende da?

    Mindestens und nicht genau: Gesendet wird ``_ziel_je_knoten``, und das kann bei einer
    Wiederholung anders ausfallen (eine Handzeile wurde inzwischen verlaengert). Ein Beleg,
    der den Plan deckt, ist erledigt - die andere Quelle sendet ihr Ende selbst.
    """
    from app.services import freimarken_mitglied_service as fms

    if str(vorhanden.get("spieler") or "").lower() != str(spieler or "").lower():
        return False
    da = sdb.als_zeit(vorhanden.get("bis"))
    return da is not None and fms.epoch(da) >= fms.epoch(plan_ende)


def _freischalten_mitglied(db: Session, beleg: ShopBestellung, server) -> bool:
    """Mitgliedschaften anlegen und je Knoten 'freimarken mitglied setze' senden.

    DAS PLUGIN FUEHRT DIE RECHTE (Entscheidung des Nutzers 06.12.2026, kein LuckPerms).
    Je Knoten: steht der Beleg (Bestellnummer, Knoten) schon passend beim Plugin, geht
    nichts hinaus; steht er ANDERS da, haelt der Takt an; fehlt er, wird gesendet.
    Gebucht ist erst, wenn ALLE Belege passend dastehen. Fehlen nach dem Senden noch
    welche, zaehlt EIN Fehlversuch je Takt - nicht je Knoten, sonst hielte eine
    Mitgliedschaft mit drei Knoten im ersten Takt an.

    Der Plan (Ende je Knoten) wird VOR dem ersten Senden gespeichert. Eine Wiederholung
    sendet damit dasselbe Ende in Sekunden - das Plugin antwortet GLEICH.
    """
    from app.services import freimarken_mitglied_service as fms

    if not shop.MUSTER_UUID.match(beleg.empfaenger or ""):
        raise shop.ShopFehler("Der Empfänger ist keine UUID.")
    if not 1 <= int(beleg.tage or 0) <= shop.HOECHSTENS_TAGE:
        raise shop.ShopFehler("Die Laufzeit der Mitgliedschaft ist ungültig.")
    knoten = _knoten_der_bestellung(beleg)
    if not knoten:
        _halte_an(db, beleg, "Der Artikel nennt keine Rechte - es gibt nichts freizuschalten.")
        return False
    jetzt = _jetzt()
    gesendet = False
    # UNTER DEM SCHLOSS, das auch die Ruecknahme (Stempel, Vorziehen, '-R') und das Senden
    # einer Handzeile nehmen: frisch gelesen, DANN das Ziel je Knoten gerechnet und
    # gesendet. Ohne es saetze ein Takt, der den Beleg vor dem Stempel geladen hat, nach
    # dem '<nummer>-R' der Ruecknahme das Recht wieder bis zum Planende - und ein vorher
    # gerechnetes Ziel ueberschriebe ein Beenden oder eine fremde Ruecknahme dazwischen
    # (Prueferbefund P21). Der Commit leert die Identitaetstabelle der Sitzung: Auch die
    # Zeilen anderer Quellen kommen frisch aus der Datenbank.
    with shop.SCHLOSS_VERTRAG:
        db.commit()
        db.refresh(beleg)
        if beleg.zurueckgenommen_am is not None:
            return False
        # Der Plan wird HIER gerechnet und gespeichert, nicht vor dem Schloss (Prueferbefund
        # P22): Sonst laese _plan_mitglied das Ende eines Belegs, den eine Ruecknahme
        # gleich danach stempelt - und da der Plan noch nicht gespeichert ist, zoege sie
        # ihn nicht vor. Ein gespeicherter Plan kommt frisch aus der Datenbank, auch wenn
        # eine Ruecknahme ihn vorgezogen hat.
        plan = _plan_lesen(beleg)
        if set(plan) != set(knoten):
            plan = _plan_mitglied(db, beleg, server, knoten, jetzt)
            beleg.rechte_bis = json.dumps({k: v.isoformat() for k, v in plan.items()})
            # Alle Knoten enden zugleich (_plan_mitglied): Das Ende in Mail, Abzeichen und
            # Sperren ist das, bis zu dem das ganze Paket wirkt.
            beleg.mitglied_bis = max(plan.values())
            db.commit()
        befehle: dict[str, str] = {}
        ziel = _ziel_je_knoten(db, beleg, server, knoten, plan)
        for recht in knoten:
            try:
                befehl = fms.mitgliedsbefehl(beleg.nummer, beleg.empfaenger, recht,
                                             ziel[recht])
            except fms.MitgliedFehler as fehler:
                raise shop.ShopFehler("Die Rechtezeile lässt sich nicht bauen: "
                                      + str(fehler)) from fehler
            # Ein Ende, das schon vorbei ist, schaltet nichts frei: Der Server lag laenger
            # als die Laufzeit still. Nicht senden - der Betreiber muss es sehen.
            if (not fms.ist_mitgliedszeile(befehl, beleg.nummer, beleg.empfaenger, recht)
                    or _utc(plan[recht]) <= jetzt):
                raise shop.ShopFehler("Die Rechtezeile hat nicht die erwartete Form oder "
                                      "ihr Ende ist schon vorbei - nichts gesendet.")
            befehle[recht] = befehl
        for recht in knoten:
            vorhanden = fms.beleg_beim_plugin(server, beleg.nummer, recht)
            if vorhanden is not None:
                if _deckt(vorhanden, beleg.empfaenger, plan[recht]):
                    continue
                _halte_an(db, beleg, "Beim Plugin steht zu dieser Nummer und " + recht
                          + " ein Beleg mit ANDEREM Spieler oder Ende - angehalten, bitte "
                            "von Hand prüfen.")
                return False
            if not _sende(db, beleg, server, befehle[recht]):
                return False
            gesendet = True
    fehlen = []
    for recht in knoten:
        vorhanden = fms.beleg_beim_plugin(server, beleg.nummer, recht) if gesendet else True
        if vorhanden is None:
            fehlen.append(recht)
        elif vorhanden is not True and not _deckt(vorhanden, beleg.empfaenger, plan[recht]):
            _halte_an(db, beleg, "Gesendet, aber beim Plugin steht zu " + recht + " ein "
                                 "Beleg mit ANDEREM Inhalt - angehalten.")
            return False
    if fehlen:
        beleg.fehlversuche = int(beleg.fehlversuche or 0) + 1
        if beleg.fehlversuche >= GRENZE_VERSUCHE:
            _halte_an(db, beleg, "Gesendet, aber das Plugin hat nach " + str(GRENZE_VERSUCHE)
                      + " Versuchen keinen Beleg für " + ", ".join(fehlen) + " angelegt - "
                      "angehalten. Der Ausgang steht in der Serverkonsole hinter 'Mitglied "
                      + beleg.nummer + "'.")
        else:
            _vermerke(db, beleg, "Gesendet, aber noch kein Beleg beim Plugin für "
                      + ", ".join(fehlen) + " (Versuch " + str(beleg.fehlversuche)
                      + " von " + str(GRENZE_VERSUCHE) + ").")
        return False
    beleg.rechte_gesetzt_am = _jetzt()
    db.commit()
    return True


# ---------------------------------------------- Ruecknahme einer Mitgliedschaft (P2)

AKTION_RUECKNAHME = "shop.ruecknahme"


def _ziehe_angehaengte_vor(db: Session, beleg: ShopBestellung, server) -> list[str]:
    """Belege desselben Empfaengers, die HINTER diesem angehaengt wurden, vorziehen.

    Prueferbefund P21: B (Verlaengerung) haengt an A und endet bei T_A + Tage. Wird A
    zurueckgenommen und B bliebe stehen, deckte B weiter die Tage von A - zwei Monate
    kaufen, den ersten zurueckbuchen, beide behalten. Je angehaengtem Beleg (Anfang =
    Ende - Tage liegt am oder hinter dem Ende von A), nach altem Ende geordnet:
    neuer Anfang = max(eigener Kaufzeitpunkt, Ende der uebrigen Quellen wie in
    ``_plan_mitglied``, neues Ende des Vorgaengers in der Kette); neues Ende = neuer
    Anfang + Tage, NIE laenger als vorher. Plan, ``mitglied_bis`` und die eigenen
    Mitgliedszeilen ziehen mit. Die Knoten, deren Ende sich aenderte, zurueck - sie gehen
    mit dem '-R' hinaus (``soll_ende`` liest den neuen Plan). Wiederholbar: Ein zweiter
    Aufruf findet A nicht mehr als Quelle und nichts mehr zu kuerzen.
    """
    from app.models.freimarken_mitgliedschaft import FreimarkenMitgliedschaft
    from app.services import freimarken_mitglied_service as fms

    plan_a = _plan_lesen(beleg)
    if not plan_a:
        return []
    a_ende = max(_utc(w) for w in plan_a.values())
    spiel = timedelta(seconds=1)
    kandidaten = []
    for anderer in db.scalars(select(ShopBestellung).where(
            ShopBestellung.empfaenger == beleg.empfaenger,
            ShopBestellung.art == "mitgliedschaft",
            ShopBestellung.nummer != beleg.nummer,
            ShopBestellung.storniert_am.is_(None),
            ShopBestellung.zurueckgenommen_am.is_(None),
            ShopBestellung.rechte_bis.is_not(None))):
        if anderer.server_id is not None and anderer.server_id != server.id:
            continue
        plan_b = _plan_lesen(anderer)
        if not plan_b:
            continue
        b_ende = max(_utc(w) for w in plan_b.values())
        b_tage = timedelta(days=int(anderer.tage or 0))
        if b_ende - b_tage >= a_ende - spiel:
            kandidaten.append((b_ende, anderer, plan_b, b_tage))
    kandidaten = _nur_die_kette(set(plan_a), kandidaten)
    if not kandidaten:
        return []
    ausgeschlossen = {beleg.nummer} | {k[1].nummer for k in kandidaten}
    jetzt = _jetzt()
    geaendert: set[str] = set()
    neue_enden: list[tuple[datetime, datetime]] = []  # (altes Ende, neues Ende)
    for b_ende, anderer, plan_b, b_tage in kandidaten:
        zeilen = list(db.scalars(select(FreimarkenMitgliedschaft).where(
            FreimarkenMitgliedschaft.server_id == server.id,
            FreimarkenMitgliedschaft.zahlung_beleg == anderer.nummer)))
        seit = [_utc(z.seit) for z in zeilen if z.seit is not None]
        kauf = min(seit) if seit else (_utc(anderer.freigeschaltet_am) or jetzt)
        anfang = kauf
        for recht in plan_b:
            extra = shop.MUSTER_EXTRA.match(recht)
            if extra is not None:
                enden = [_utc(e.bis) for e in db.scalars(select(FreimarkenMitgliedschaft).where(
                    FreimarkenMitgliedschaft.server_id == server.id,
                    FreimarkenMitgliedschaft.spieler_kennung == anderer.empfaenger,
                    FreimarkenMitgliedschaft.zuschlag_name == extra.group(1),
                    FreimarkenMitgliedschaft.zuschlag_zahl == int(extra.group(2)),
                    FreimarkenMitgliedschaft.bis.is_not(None)))
                    if (e.zahlung_beleg or "") not in ausgeschlossen
                    and fms.laeuft(e, stichtag=kauf)]
            else:
                enden = [_plan_lesen(alt).get(recht) for alt in db.scalars(
                    select(ShopBestellung).where(
                        ShopBestellung.empfaenger == anderer.empfaenger,
                        ShopBestellung.art == "mitgliedschaft",
                        ShopBestellung.nummer.not_in(sorted(ausgeschlossen)),
                        ShopBestellung.freigeschaltet_am.is_not(None),
                        ShopBestellung.storniert_am.is_(None),
                        ShopBestellung.zurueckgenommen_am.is_(None)))]
            for wann in enden:
                if wann is not None and _utc(wann) > anfang:
                    anfang = _utc(wann)
        for altes, neues in neue_enden:
            if altes <= b_ende - b_tage + spiel and neues > anfang:
                anfang = neues
        neu = min(b_ende, anfang + b_tage)
        neue_enden.append((b_ende, neu))
        if neu >= b_ende:
            continue
        for recht, wann in plan_b.items():
            if _utc(wann) > neu:
                plan_b[recht] = neu
                geaendert.add(recht)
        anderer.rechte_bis = json.dumps({k: _utc(v).isoformat() for k, v in plan_b.items()})
        if anderer.mitglied_bis is None or _utc(anderer.mitglied_bis) > neu:
            anderer.mitglied_bis = neu
        for zeile in zeilen:
            if zeile.bis is not None and _utc(zeile.bis) > neu:
                zeile.bis = neu
        # Ein Hinweis, kein Fehler: eigenes Feld [P23] - letzter_fehler (etwa ein
        # Haltegrund) bleibt stehen.
        anderer.hinweis = ("Vorgezogen auf " + neu.strftime("%d.%m.%Y %H:%M")
                           + " UTC: Die Bestellung " + beleg.nummer + ", an die sie "
                           "angehängt war, wurde zurückgenommen.")[:300]
    # [P24] Die geaenderten Knoten bleiben AM zurueckgenommenen Beleg stehen - im selben
    # Commit wie das Vorziehen, damit kein Fenster bleibt, in dem B schon vorgezogen ist,
    # A die Knoten aber nicht kennt. Scheitert das Senden, findet die Wiederholung B nicht
    # mehr als Kandidaten; endet B nun am oder vor dem Stempel, auch nicht mehr ueber die
    # Zeitgrenze. Vereinigt, nie ueberschrieben.
    if geaendert:
        beleg.vorgezogene_knoten = json.dumps(
            sorted(_vorgezogene_knoten(beleg) | geaendert))
    db.commit()
    return sorted(geaendert)


def _nur_die_kette(knoten_a: set[str], kandidaten: list[tuple]) -> list[tuple]:
    """Von den Kandidaten nach der Zeit nur die, die ueber Knoten an A haengen [P25].

    ``_plan_mitglied`` haengt Tage an das spaeteste Ende UEBER DIE EIGENEN KNOTEN; an A
    kann eine Bestellung also nur haengen, wenn sie einen Knoten mit A teilt - oder mit
    einer Bestellung, die selbst an A haengt (Kette A->B->C, C teilt nur mit B einen
    Knoten). Eine spaetere Bestellung OHNE gemeinsamen Knoten liegt nur zufaellig hinter
    A; neu gerechnet wuerde sie gekuerzt, sobald eine IHRER Quellen vorzeitig endete -
    eine Folge, die mit der Ruecknahme von A nichts zu tun hat (Offen-Punkt P23/P24).

    Ein Durchgang nach altem Ende genuegt: Eine angehaengte Bestellung endet immer NACH
    ihrem Anker (Anfang = Ende des Ankers, plus mindestens einen Tag).
    """
    kette = set(knoten_a)
    raus = []
    for eintrag in sorted(kandidaten, key=lambda k: k[0]):
        plan_b = eintrag[2]
        if kette & set(plan_b):
            raus.append(eintrag)
            kette |= set(plan_b)
    return raus


def _vorgezogene_knoten(beleg: ShopBestellung) -> set[str]:
    """Die gespeicherten Knoten des Vorziehens (``vorgezogene_knoten``) - leer bei Unlesbarem."""
    try:
        liste = json.loads(beleg.vorgezogene_knoten or "[]")
    except ValueError:
        return set()
    return {str(k) for k in liste} if isinstance(liste, list) else set()


def _knoten_laufender_plaene(db: Session, beleg: ShopBestellung, server,
                             stempel: datetime) -> set[str]:
    """Die Knoten aus den Plaenen der UEBRIGEN Mitgliedschaften desselben Empfaengers, die
    nach dem Stempel der Ruecknahme noch enden - nicht storniert, nicht zurueckgenommen.

    Dieselbe Auswahl wie die Kandidaten des Vorziehens, nur ohne die Frage "angehaengt?":
    Nach einem Vorziehen haengt ein Beleg nicht mehr an, sein Plan endet aber noch.
    """
    knoten: set[str] = set()
    for anderer in db.scalars(select(ShopBestellung).where(
            ShopBestellung.empfaenger == beleg.empfaenger,
            ShopBestellung.art == "mitgliedschaft",
            ShopBestellung.nummer != beleg.nummer,
            ShopBestellung.storniert_am.is_(None),
            ShopBestellung.zurueckgenommen_am.is_(None),
            ShopBestellung.rechte_bis.is_not(None))):
        if anderer.server_id is not None and anderer.server_id != server.id:
            continue
        for recht, wann in _plan_lesen(anderer).items():
            if _utc(wann) > stempel:
                knoten.add(recht)
    return knoten


def nimm_zurueck(db: Session, nummer: str, user_id: int) -> tuple[bool, str]:
    """Die Leistung einer freigeschalteten Mitgliedschaft zuruecknehmen [Teil 8 P2].

    Nach Widerruf, Kuendigung oder Rueckbuchung. In dieser Reihenfolge:
    1. ``zurueckgenommen_am`` stempeln (nur beim ersten Mal) - VOR dem Senden, damit
       jede Wiederholung dasselbe Ende sendet; ``mitglied_bis`` wird dieses Ende.
    2. Die Mitgliedszeilen dieses Belegs enden spaetestens dann.
    3. Je Knoten das neue Ende OHNE diesen Beleg (``soll_ende``): gedeckt von einer
       anderen Quelle -> deren Ende, sonst der Stempel. Gesendet als Beleg
       ``<nummer>-R`` mit dem Recht des Klickenden (Super-Admin).
    Der Spiegel der Seite folgt im naechsten Takt. Wiederholbar: schon passend gesetzte
    Knoten gehen nicht noch einmal hinaus.
    """
    from app.models.freimarken_mitgliedschaft import FreimarkenMitgliedschaft
    from app.services import audit_service, freimarken_mitglied_service as fms

    beleg = db.get(ShopBestellung, str(nummer or "").strip().upper())
    if beleg is None or beleg.art != "mitgliedschaft":
        return False, "Diese Bestellung ist keine Mitgliedschaft."
    plan = _plan_lesen(beleg)
    if beleg.freigeschaltet_am is None and not plan:
        return False, ("Die Bestellung ist noch nicht freigeschaltet - stornieren statt "
                       "zurücknehmen.")
    # Ohne gespeicherten Plan (Altbestand) die Knoten des Artikels - sonst liefe die
    # Schleife unten leer, und "Zurueckgenommen" stuende da, ohne dass etwas hinausging.
    alle_knoten = sorted(plan) or sorted(_knoten_der_bestellung(beleg))
    if not alle_knoten:
        return False, ("Die Bestellung nennt keine Rechte - beim Plugin ist nichts "
                       "zurückzunehmen. Bitte von Hand prüfen.")
    server = _server_fuer(db, beleg)
    if server is None:
        return False, "Es ist kein Shop-Server eingestellt."
    # ALLES UNTER DEM SCHLOSS, das der Takt beim Senden haelt (Prueferbefund P21):
    # Stempel, Vorziehen der angehaengten Belege und die '-R'-Zeilen. Entweder ist die
    # Zeile des Takts schon hinaus (dann ueberschreibt sie das '-R' unten), oder er liest
    # den Stempel bzw. den vorgezogenen Plan und rechnet sein Ziel danach.
    with shop.SCHLOSS_VERTRAG:
        db.commit()
        db.refresh(beleg)
        if beleg.zurueckgenommen_am is None:
            beleg.zurueckgenommen_am = _jetzt()
            beleg.mitglied_bis = beleg.zurueckgenommen_am
            db.commit()
        ende = _utc(beleg.zurueckgenommen_am)
        for zeile in db.scalars(select(FreimarkenMitgliedschaft).where(
                FreimarkenMitgliedschaft.server_id == server.id,
                FreimarkenMitgliedschaft.zahlung_beleg == beleg.nummer)):
            if zeile.bis is None or _utc(zeile.bis) > ende:
                zeile.bis = ende
        db.commit()
        vorgezogen = _ziehe_angehaengte_vor(db, beleg, server)
        saetze = []
        fehler_je_knoten = []
        # Jeder Knoten fuer sich: Ein abweichender Beleg an EINEM Knoten haelt die
        # uebrigen nicht auf (sonst behielte der Spieler sie bei jeder Wiederholung).
        # Die Knoten der vorgezogenen Belege gehen mit: Ihr neues Ende steht in deren
        # Plan, ``soll_ende`` liest es. Abgeleitet bei JEDEM Aufruf aus den Plaenen der
        # uebrigen Belege, nicht nur aus der Rueckgabe des Vorziehens (Prueferbefund P22):
        # Scheitert das Senden, ist das Vorziehen schon gespeichert, und die Wiederholung
        # findet nichts mehr vorzuziehen - ein Knoten, den nur der vorgezogene Beleg hat,
        # behielte sonst sein altes Ende. Mehr Knoten kosten nichts: ``soll_ende`` ist
        # dieselbe Rechnung, und ein passender Beleg geht nicht noch einmal hinaus.
        # [P24] Dazu die beim ERSTEN Lauf vorgezogenen Knoten (am Beleg gespeichert): Das
        # Vorziehen kann B gezielt auf oder vor den Stempel ziehen (Ruecknahme nach Ablauf
        # von A, B kuerzer als A) - dann findet ihn die Zeitgrenze nicht mehr.
        for knoten in sorted(set(alle_knoten) | set(vorgezogen)
                             | _vorgezogene_knoten(beleg)
                             | _knoten_laufender_plaene(db, beleg, server, ende)):
            gedeckt, bis = fms.soll_ende(db, server.id, beleg.empfaenger, knoten,
                                         ohne_beleg=beleg.nummer)
            try:
                saetze.append(fms.setze_beim_plugin(
                    db, server, beleg=beleg.nummer + "-R", spieler=beleg.empfaenger,
                    knoten=knoten, bis=(bis if gedeckt else ende), user_id=user_id))
            except fms.MitgliedFehler as fehler:
                fehler_je_knoten.append(knoten + ": " + str(fehler))
    if fehler_je_knoten:
        return False, ("Zurückgenommen im Manager, beim Plugin aber NICHT vollständig - "
                       "nicht gesetzt: " + " | ".join(fehler_je_knoten)
                       + (" Gesetzt: " + " ".join(saetze) if saetze else "")
                       + " Der Knopf lässt sich wiederholen.")
    audit_service.log_action(db, action=AKTION_RUECKNAHME, user_id=user_id,
                             server_id=server.id, details="zurückgenommen: " + beleg.nummer)
    return True, "Zurückgenommen: " + " ".join(saetze)


# ----------------------------------------------------------------- 5. Spiegeln

def _spiegle_stand(db: Session, kontext: dict[str, Any], bericht: dict[str, Any]) -> None:
    """Der Bestellstand der Seite folgt den Belegen - auch dort, wo ein Lauf abbrach."""
    zeilen = sdb.lies("SELECT nummer, zustand FROM bestellstand "
                      "WHERE zustand = 'eingegangen' OR zustand = 'bezahlt'", grenze=2000)
    for zeile in zeilen:
        beleg = db.get(ShopBestellung, str(zeile.get("nummer") or ""))
        if beleg is None:
            continue
        ziel = shop.stand(beleg)
        if ziel != str(zeile.get("zustand") or ""):
            _bringe_stand(beleg, ziel)


def _rang(stufe: str, reihe: list[str]) -> int:
    return reihe.index(stufe) if stufe in reihe else -1


def _spiegle_mitglieder(db: Session, kontext: dict[str, Any],
                        bericht: dict[str, Any]) -> None:
    """mitglieder_spiegel = die hoechste laufende Stufe je Spieler, aus den Belegen.

    ALS UNTERSCHIED gerechnet: Soll gegen Ist, und geschrieben wird nur, was abweicht.
    So kommt auch das Ende einer Stifterzeit an - danach gilt die laufende
    Foerderzeit, und die Zeile wechselt von selbst.
    """
    jetzt = _jetzt()
    reihe = shop.stufen()
    soll: dict[str, tuple[str, datetime]] = {}
    for beleg in db.scalars(select(ShopBestellung).where(
            ShopBestellung.art == "mitgliedschaft",
            ShopBestellung.freigeschaltet_am.is_not(None),
            ShopBestellung.storniert_am.is_(None),
            ShopBestellung.zurueckgenommen_am.is_(None),
            ShopBestellung.mitglied_bis.is_not(None))):
        bis = _utc(beleg.mitglied_bis)
        if bis is None or bis <= jetzt or not beleg.stufe:
            continue
        vorhanden = soll.get(beleg.empfaenger)
        if vorhanden is None or _rang(beleg.stufe, reihe) > _rang(vorhanden[0], reihe) or (
                beleg.stufe == vorhanden[0] and bis > vorhanden[1]):
            soll[beleg.empfaenger] = (beleg.stufe, bis)
    ist = {str(z["spieler"]): (str(z.get("stufe") or ""), sdb.als_zeit(z.get("bis")))
           for z in sdb.lies("SELECT spieler, stufe, bis FROM mitglieder_spiegel",
                             grenze=5000)}
    saetze: list[tuple[str, dict[str, Any]]] = []
    for spieler, (stufe, bis) in soll.items():
        alt = ist.get(spieler)
        werte = {"spieler": spieler, "stufe": stufe, "bis": sdb.fuer_datenbank(bis)}
        if alt is None:
            saetze.append(("INSERT INTO mitglieder_spiegel (spieler, stufe, bis) "
                           "VALUES (:spieler, :stufe, :bis)", werte))
        elif alt[0] != stufe or alt[1] is None or abs((alt[1] - bis).total_seconds()) >= 1:
            saetze.append(("UPDATE mitglieder_spiegel SET stufe = :stufe, bis = :bis "
                           "WHERE spieler = :spieler", werte))
    for spieler in ist:
        if spieler not in soll:
            saetze.append(("DELETE FROM mitglieder_spiegel WHERE spieler = :spieler",
                           {"spieler": spieler}))
    if saetze:
        sdb.schreibe_alle(saetze)


def _erinnere_mitglieder(db: Session, kontext: dict[str, Any],
                         bericht: dict[str, Any]) -> None:
    """Die Mails "erinnerung" und "abgelaufen" [Teil 8 P2] - je Empfaenger EINE.

    Je Empfaenger zaehlt nur der Beleg mit dem SPAETESTEN ``mitglied_bis`` (angehaengte
    Bestellungen teilen ein Ende): Eine Verlaengerung hat ein spaeteres Ende und noch
    keinen Stempel - die Erinnerung rueckt damit von selbst nach hinten, und zum alten
    Beleg geht keine. Der Stempel am Beleg verhindert den zweiten Versand.

    An die Adresse des KAEUFERS (``mail``); bei einem Geschenk nennt die Mail den
    Beschenkten. Erinnert wird nur, wenn die Bestellung laenger lief als die Frist (eine
    Mitgliedschaft fuer drei Tage bekaeme sonst gleich nach der Freischaltung die
    Erinnerung), und die Ablaufmail geht nur im Fenster nach dem Ende hinaus.
    Ein gescheiterter Versand steht am Beleg und wird nach ``ABSTAND_MITGLIEDSMAIL``
    wiederholt, nach ``GRENZE_VERSUCHE`` aufgegeben (Muster der Stornomail) - sonst
    kostete ein abgewiesenes Postfach im ganzen Fenster jede Minute einen Versuch.
    """
    jetzt = _jetzt()
    vorher = timedelta(days=shop.erinnerung_tage())
    danach = timedelta(days=shop.ablaufmail_hoechstens_tage())
    spaeteste: dict[str, ShopBestellung] = {}
    for beleg in db.scalars(select(ShopBestellung).where(
            ShopBestellung.art == "mitgliedschaft",
            ShopBestellung.freigeschaltet_am.is_not(None),
            ShopBestellung.storniert_am.is_(None),
            ShopBestellung.zurueckgenommen_am.is_(None),
            ShopBestellung.mitglied_bis.is_not(None))):
        da = spaeteste.get(beleg.empfaenger)
        if da is None or _utc(beleg.mitglied_bis) > _utc(da.mitglied_bis):
            spaeteste[beleg.empfaenger] = beleg
    if not spaeteste:
        return
    einstellungen = _einstellungen(kontext)
    texte = shop.mailtexte()
    for beleg in spaeteste.values():
        bis = _utc(beleg.mitglied_bis)
        if bis <= jetzt:
            if beleg.ablauf_mail_am is not None or jetzt - bis > danach:
                continue
            abschnitt, spalte = texte.get("abgelaufen") or {}, "ablauf_mail_am"
        else:
            if (beleg.erinnerung_mail_am is not None or not vorher
                    or bis - jetzt > vorher
                    or _utc(beleg.freigeschaltet_am) >= bis - vorher):
                continue
            abschnitt, spalte = texte.get("erinnerung") or {}, "erinnerung_mail_am"
        # Fehlversuche NACH der Auswahl des spaetesten Belegs - im SQL-Filter rueckte sonst
        # ein aelterer Beleg nach und bekaeme die Mail. Gezaehlt wird nur, was in DIESE
        # Phase faellt: vor dem Ende Erinnerung, danach Ablaufmail.
        fehl = int(beleg.mitgliedsmail_fehlversuche or 0)
        fehl_am = _utc(beleg.mitgliedsmail_fehlversuch_am)
        if fehl_am is not None and (fehl_am < bis) != (jetzt < bis):
            fehl, fehl_am = 0, None
        if fehl >= GRENZE_VERSUCHE or (fehl_am is not None
                                       and fehl_am > jetzt - ABSTAND_MITGLIEDSMAIL):
            continue
        werte = _werte_fuer(beleg, einstellungen, texte)
        werte["geschenk"] = ("" if not beleg.ist_geschenk else shop.setze_ein(
            str(texte.get("geschenk") or ""), werte))
        ok, satz = _mail(db, beleg, abschnitt, werte, einstellungen, eigene_pause=True)
        if ok:
            setattr(beleg, spalte, _jetzt())
            beleg.mitgliedsmail_fehlversuche = 0
            beleg.mitgliedsmail_fehlversuch_am = None
            db.commit()
            continue
        beleg.mitgliedsmail_fehlversuche = fehl + 1
        beleg.mitgliedsmail_fehlversuch_am = _jetzt()
        name = "abgelaufen" if spalte == "ablauf_mail_am" else "erinnerung"
        if fehl + 1 < GRENZE_VERSUCHE:
            _vermerke(db, beleg, "Mail '" + name + "': " + satz + " (Versuch "
                      + str(fehl + 1) + " von " + str(GRENZE_VERSUCHE) + ")")
        else:
            _vermerke(db, beleg, "Mail '" + name + "': nach " + str(GRENZE_VERSUCHE)
                      + " Versuchen aufgegeben - " + satz)


# ----------------------------------------------------------------- 6. Aufraeumen

# So viele Nummern fragt das Aufraeumen je Satz bei der Seite nach.
_NUMMERN_JE_ABFRAGE = 200


def _raeume_auf(db: Session, kontext: dict[str, Any], bericht: dict[str, Any]) -> None:
    """Stornierte Belege nach ihrer Frist loeschen - bezahlte bleiben (Aufbewahrung).

    DIE KOPIE HAENGT AN DER SEITE: Ein stornierter, nie bezahlter Beleg geht ausserdem,
    sobald seine Nummer nicht mehr in ``bestellungen`` steht. Die Seite loescht nach
    FMS_STORNIERTE_LOESCHEN_TAGE aus IHRER Umgebung, der Manager nach
    ``fristen.storniert_loeschen_tage``; die Datenschutzerklaerung der Seite sagt fuer die
    Kopie dieselbe Frist zu. So ueberlebt die Kopie die Zeile der Seite nicht laenger als
    einen Takt, gleich was dort eingestellt ist - auch bei ausgeschaltetem Takt, denn
    dieser Schritt laeuft dann allein weiter (``takt``, ``_gibt_aufzuraeumen``). Ist die
    Seite nicht erreichbar, wirft ``sdb.lies`` VOR diesem Loeschen - dann gilt nur die
    eigene Frist, und kein Beleg geht auf Verdacht.

    DIE EIGENE FRIST WARTET AUF DIE STORNOMAIL: Geloescht wird erst, wenn sie hinaus ist
    oder der Takt sie aufgegeben hat (``_melde_stornierte``) - der Beleg traegt die
    Adresse, und ohne ihn ginge sie nie. Ausgeschaltet sendet der Takt nichts; ein Storno
    aus dieser Zeit bleibt darum, bis er wieder laeuft, auch ueber die Frist hinaus.
    NACH DEM AUFGEBEN zaehlt die Frist ab dem letzten Fehlversuch (``storno_fehlversuch_am``):
    Die Meldung schickt den Betreiber zu Grund, Adresse und "Stornomail erneut versuchen"
    an diesem Beleg. Ab dem Storno gezaehlt, ginge er nach einer langen Pause des Takts im
    selben Lauf wie die Meldung. Ein aufgegebener Beleg ohne diesen Zeitpunkt zaehlt ab dem
    Storno. Den Stand "storniert" spiegelt der Takt im selben Lauf VOR diesem Schritt;
    erreicht er die Seite bis zum Ablauf der Frist kein einziges Mal, geht die Kopie
    trotzdem, und die Seite behaelt den alten Stand.

    Den Bestellstand einer stornierten Bestellung loescht der Manager erst, wenn die
    Seite ihre Bestellung geloescht hat: Vorher zeigt die Seite ihn noch an.
    """
    from app.services import zahlung_takt_service

    _leere_alte_belege(db)
    grenze = _jetzt() - timedelta(days=shop.frist_storniert_tage())
    # "fetch" und nicht der Abgleich in Python: Haelt die Sitzung noch einen Beleg (etwa
    # den einer eben gescheiterten Stornomail), verglich der sein storniert_am ohne Zone
    # aus SQLite mit der Grenze MIT Zone - TypeError, und das Aufraeumen fiel ganz aus.
    db.execute(delete(ShopBestellung).where(
        ShopBestellung.storniert_am.is_not(None),
        ShopBestellung.storniert_am < grenze,
        ShopBestellung.bezahlt_am.is_(None),
        # Kam zu einem Storno doch noch Geld, ist der Beleg die einzige Spur zum Kaeufer.
        ShopBestellung.nummer.not_in(zahlung_takt_service.ungeklaerte()),
        ShopBestellung.storno_mail_am.is_not(None)
        | ((ShopBestellung.storno_fehlversuche >= GRENZE_VERSUCHE)
           & (ShopBestellung.storno_fehlversuch_am.is_(None)
              | (ShopBestellung.storno_fehlversuch_am < grenze))),
    ).execution_options(synchronize_session="fetch"))
    db.commit()
    _raeume_von_der_seite_geloeschte(db)
    # Die Zahlungen gehen mit ihrem Beleg. Ist noch Geld unterwegs, bleibt die Zeile stehen.
    db.execute(delete(ShopZahlung).where(
        ShopZahlung.nummer.not_in(select(ShopBestellung.nummer)),
        ShopZahlung.zustand.not_in(("einzug", "pruefung", "klaerung"))).execution_options(
            synchronize_session=False))
    db.commit()
    _raeume_erklaerungen(db)
    sdb.schreibe("DELETE FROM bestellstand WHERE zustand = 'storniert' AND nummer NOT IN "
                 "(SELECT nummer FROM bestellungen)")


# [44m-n] Der Ersatz fuer jede geleerte Angabe zur Person. Die Kennungsspalten sind NOT
# NULL. Bei einem Gast ist spieler von Anfang an leer - was noch zu leeren ist, sagt darum die
# Mailadresse, die jede Bestellung traegt.
ANONYM = ""
# Ein Beleg, dessen Mitgliedschaft so lange vorbei ist, bekommt keine Mail mehr
# (fristen.ablaufmail_hoechstens_tage ist hoechstens 30).
_NACH_DEM_ENDE = timedelta(days=31)


def _alte_belege(jetzt: datetime):
    """[44m-n] Die Nummern der bezahlten Belege nach der Aufbewahrung, die noch Angaben zur
    Person tragen - oder None, wenn das Leeren aus ist (``fristen.belege_aufbewahren_jahre``
    0).

    NUR FERTIGE: Die Bedingung ist die Umkehrung der Auswahl in ``_bearbeite_bezahlte``
    (storniert, zurueckgenommen, aufgegeben oder freigeschaltet samt Fertigmail), dazu eine
    Mitgliedschaft, deren Ende laenger zurueckliegt als jede Mail danach. An einem Beleg,
    an dem der Takt noch arbeitet, schickte er sonst Mails an eine leere Adresse. Ein
    solcher Beleg behaelt seine Angaben, bis er fertig ist."""
    jahre = shop.frist_belege_jahre()
    if jahre <= 0:
        return None
    b = ShopBestellung
    return select(b.nummer).where(
        b.bezahlt_am.is_not(None),
        b.bezahlt_am < shop.belege_grenze(jetzt, jahre),
        (b.spieler != ANONYM) | (b.empfaenger != ANONYM) | (b.empfaenger_name != ANONYM)
        | (b.mail != ANONYM),
        b.storniert_am.is_not(None) | b.zurueckgenommen_am.is_not(None)
        | (b.fehlversuche >= GRENZE_VERSUCHE)
        | (b.freigeschaltet_am.is_not(None) & b.fertigmail_am.is_not(None)),
        b.mitglied_bis.is_(None) | (b.mitglied_bis < jetzt - _NACH_DEM_ENDE))


def _leere_alte_belege(db: Session) -> int:
    """[44m-n] Loeschweg fuer bezahlte Belege (DSGVO Art. 17 nach Ablauf der Pflicht aus
    Paragraf 147 AO / 257 HGB): leert Kennungen, Empfaengername, Mail, Fehler- und
    Hinweistext und wer bezahlt oder storniert hat; in der Kopie der Erklaerungen Name, Mail
    und Grund. Nummer, Artikel, Preis, Fassung, Zustimmungen und Zeiten bleiben
    (Statistik). Die Seite leert ihre Zeilen in ihrem eigenen Takt (eine Tabelle, ein
    Schreiber). Die Nummer bleibt: So liest ``_lies_neue`` die Bestellung nie neu ein."""
    jetzt = _jetzt()
    auswahl = _alte_belege(jetzt)
    if auswahl is None:
        return 0
    nummern = list(db.scalars(auswahl.limit(500)))
    if nummern:
        db.execute(update(ShopBestellung).where(ShopBestellung.nummer.in_(nummern)).values(
            spieler=ANONYM, empfaenger=ANONYM, empfaenger_name=ANONYM, mail=ANONYM,
            konto="", geschenk_fuer="", geschenk_von="", gruss="", letzter_fehler="", hinweis="", bezahlt_von_user_id=None,
            storniert_von_user_id=None).execution_options(synchronize_session="fetch"))
        db.execute(update(ShopErklaerung).where(ShopErklaerung.nummer.in_(nummern)).values(
            name="", mail="", grund="").execution_options(synchronize_session="fetch"))
        # Ueber PayPals Kennungen liesse sich der Zahler wiederfinden.
        db.execute(update(ShopZahlung).where(ShopZahlung.nummer.in_(nummern)).values(
            paypal_id=None, capture_id="", link="", fehler="").execution_options(
                synchronize_session="fetch"))
        db.commit()
    return len(nummern) + _leere_alte_mitgliedszeilen(db, jetzt)


def _alte_mitgliedszeilen(jetzt: datetime):
    """[44m-n Nacharbeit] Die Zeilen der Mitgliederliste (``freimarken_mitgliedschaften``),
    die ueber ``zahlung_beleg`` an einem SCHON GELEERTEN Beleg haengen und noch Kennung,
    Name oder Anleger tragen - oder None, wenn das Leeren aus ist.

    Ueber die Nummer hingen sonst UUID und Name weiter an Nummer, Artikel und Preis. Die
    Zeile selbst muss seit mehr als ``_NACH_DEM_ENDE`` zu Ende sein: Eine Zeile, die eine
    Kette noch laufen laesst, braucht ``soll_ende``, ``_plan_mitglied`` und die Ruecknahme
    mit Kennung. Sie kommt in einem spaeteren Lauf dran - darum haengt die Auswahl am
    geleerten Beleg und nicht an den Nummern dieses Laufs."""
    from app.models.freimarken_mitgliedschaft import FreimarkenMitgliedschaft as M

    jahre = shop.frist_belege_jahre()
    if jahre <= 0:
        return None
    b = ShopBestellung
    geleert = select(b.nummer).where(
        b.bezahlt_am.is_not(None),
        b.bezahlt_am < shop.belege_grenze(jetzt, jahre),
        b.spieler == ANONYM, b.empfaenger == ANONYM, b.empfaenger_name == ANONYM,
        b.mail == ANONYM)
    return select(M.id).where(
        M.zahlung_beleg.in_(geleert),
        M.bis.is_not(None),
        M.bis < jetzt - _NACH_DEM_ENDE,
        (M.spieler_kennung != ANONYM) | (M.spieler_name != ANONYM)
        | M.angelegt_von_user_id.is_not(None))


def _leere_alte_mitgliedszeilen(db: Session, jetzt: datetime) -> int:
    """[44m-n Nacharbeit] Leert Kennung, Name und Anleger der Zeilen aus
    ``_alte_mitgliedszeilen``. Zuschlag, Zeiten, Herkunft, Nummer und Grund ("Shop-Bestellung
    <nummer>") bleiben - wie am Beleg. ``fms.beende`` nimmt eine solche Zeile nicht mehr."""
    from app.models.freimarken_mitgliedschaft import FreimarkenMitgliedschaft as M

    auswahl = _alte_mitgliedszeilen(jetzt)
    if auswahl is None:
        return 0
    kennungen = list(db.scalars(auswahl.limit(500)))
    if not kennungen:
        return 0
    db.execute(update(M).where(M.id.in_(kennungen)).values(
        spieler_kennung=ANONYM, spieler_name=ANONYM, angelegt_von_user_id=None)
        .execution_options(synchronize_session="fetch"))
    db.commit()
    return len(kennungen)


def _gibt_aufzuraeumen(db: Session) -> bool:
    """Gibt es einen stornierten, nie bezahlten Beleg? Nur dann laeuft das Aufraeumen bei
    ausgeschaltetem Takt - ohne ihn haette es nichts zu loeschen, und ab Werk fragte es
    sonst jede Minute die Datenbank der Seite. Einer, dessen Stornomail noch aussteht,
    zaehlt mit: Die eigene Frist laesst ihn stehen, die Seite kann ihn dennoch geloescht
    haben."""
    if db.scalars(select(ShopBestellung.nummer).where(
            ShopBestellung.storniert_am.is_not(None),
            ShopBestellung.bezahlt_am.is_(None)).limit(1)).first() is not None:
        return True
    # [44m-n] Auch ein alter Beleg zum Leeren - die Frist laeuft ohne den Takt weiter.
    jetzt = _jetzt()
    alte = _alte_belege(jetzt)
    if alte is not None and db.scalars(alte.limit(1)).first() is not None:
        return True
    # Nacharbeit: eine Mitgliedszeile, die erst nach ihrem Beleg zu Ende ging.
    zeilen = _alte_mitgliedszeilen(jetzt)
    return zeilen is not None and db.scalars(zeilen.limit(1)).first() is not None


def _raeume_von_der_seite_geloeschte(db: Session) -> None:
    """Stornierte, nie bezahlte Belege, deren Nummer die Seite nicht mehr fuehrt.

    Die Bedingung steht EINMAL, in der Auswahl: "storniert und nie bezahlt" ist ein
    Endzustand (``bestaetige_zahlung`` nimmt keine stornierte, und ein Storno wird nie
    zurueckgenommen). Im Loeschsatz noch einmal verdeckte sie diese Auswahl.
    """
    from app.services import zahlung_takt_service

    nummern = list(db.scalars(select(ShopBestellung.nummer).where(
        ShopBestellung.storniert_am.is_not(None),
        ShopBestellung.bezahlt_am.is_(None),
        ShopBestellung.nummer.not_in(zahlung_takt_service.ungeklaerte()))))
    noch_da: set[str] = set()
    for anfang in range(0, len(nummern), _NUMMERN_JE_ABFRAGE):
        teil = nummern[anfang:anfang + _NUMMERN_JE_ABFRAGE]
        werte = {"n" + str(i): nummer for i, nummer in enumerate(teil)}
        zeilen = sdb.lies("SELECT nummer FROM bestellungen WHERE nummer IN ("
                          + ", ".join(":" + schluessel for schluessel in werte) + ")",
                          werte, grenze=len(teil))
        noch_da.update(str(z.get("nummer") or "") for z in zeilen)
    weg = [nummer for nummer in nummern if nummer not in noch_da]
    if not weg:
        return
    db.execute(delete(ShopBestellung).where(ShopBestellung.nummer.in_(weg)))
    db.commit()
