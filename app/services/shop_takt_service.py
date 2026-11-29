"""Der Takt des Shops: neue Bestellungen lesen, melden, nach der Zahlung freischalten.

AB WERK AUS (``shop.takt_an`` in app_settings). Er spricht mit einem Postfach, mit ntfy
und mit der Serverkonsole; eingeschaltet wird er auf der Seite /shop, wenn das alles
eingerichtet ist. Die Proben haben dazu ein Netz in tests/conftest.py.

EIN LAUF, SECHS SCHRITTE, jeder fuer sich in try/except - ein gestoerter Schritt nimmt
die anderen nicht mit, und ein Fehler beendet nie den Takt:

1. Einrichten: Zeile 'shop' und Werksvorgabe, wenn das Sortiment leer ist.
2. Einlesen: jede Bestellung der Seite ohne Bestellstand bekommt einen Beleg im
   Manager und den Stand 'eingegangen'.
3. Melden: Eingangsmail an den Kaeufer (KEINE Annahme) und Meldung an den Betreiber.
4. Bezahlte: ZUERST die Vertragsbestaetigung mit den Rechtstexten der Fassung; NUR wenn
   sie hinaus ist, freischalten; danach Stand 'freigeschaltet' und die Mail dazu.
5. Spiegeln: Bestellstand und Mitgliederspiegel der Seite nach dem Stand der Belege.
6. Aufraeumen: stornierte Belege nach ihrer Frist.

JEDER SCHRITT IST WIEDERHOLBAR, und zwar ueber die Zeitstempel am Beleg: Getan wird
nur, wofuer der Stempel fehlt. Ein Neustart mitten im Lauf wiederholt den offenen
Schritt, keinen erledigten. Wo der Ausgang beim Plugin liegt, wird VOR dem Senden
gefragt - steht der Beleg schon in ``freischaltungen``, geht nichts mehr hinaus.

"GESENDET" IST NICHT "GEBUCHT": Der Antworttext der Konsole kommt aus der Sprachdatei
des Betreibers und wird nicht ausgewertet. Ob gebucht ist, sagt die Zeile des Plugins
in ``freischaltungen`` - und bei Goldmark zusaetzlich die Gutschrift in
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
import re
import threading
from datetime import datetime, timedelta, timezone
from typing import Any

from sqlalchemy import delete, select
from sqlalchemy.orm import Session

from app.models.shop_bestellung import ShopBestellung
from app.services import shop_service as shop
from app.services import spielerseite_db_service as sdb

JOB_ID = "shop_takt"
TAKT_SEKUNDEN = 60

# Wie oft eine Freischaltung gesendet wird, ohne dass der Beleg des Plugins erscheint.
# Danach haelt der Takt an und meldet es - statt jede Minute dieselbe Zeile zu senden.
GRENZE_VERSUCHE = 3

# Ab wann der Zwischenwert fuer das Menue als veraltet gilt.
ZWISCHENWERT_GILT = timedelta(minutes=5)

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


def _planer_lauf() -> None:
    planer_takt()


def planer_takt() -> None:
    """Was der Planer ruft. Das Netz in tests/conftest.py ersetzt GENAU diesen Namen."""
    takt()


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
                return bericht
            bericht["an"] = True
            kontext: dict[str, Any] = {}
            for name, schritt in (("einrichten", _richte_ein),
                                  ("einlesen", _lies_neue),
                                  ("melden", _melde_neue),
                                  ("bezahlte", _bearbeite_bezahlte),
                                  ("spiegeln", _spiegle_stand),
                                  ("mitglieder", _spiegle_mitglieder),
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
    for feld in ("spieler", "empfaenger"):
        if not shop.MUSTER_UUID.match(str(zeile.get(feld) or "")):
            return "Die Kennung im Feld " + feld + " ist keine UUID."
    art = str(zeile.get("art") or "")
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
        return "Die Mailadresse hat keine gueltige Form."
    return ""


def pruefe_beleg(beleg: ShopBestellung) -> str:
    """Dieselbe Pruefung wie beim Einlesen, an den gespeicherten Feldern eines Belegs."""
    return _pruefe_schnappschuss({feld: getattr(beleg, feld) for feld in (
        "nummer", "spieler", "empfaenger", "art", "preis_cent", "goldmark", "tage",
        "stufe", "mail")})


def _lies_neue(db: Session, kontext: dict[str, Any], bericht: dict[str, Any]) -> None:
    """Neue Bestellungen der Seite als Beleg uebernehmen - samt ihren RECHTEN.

    Die Rechte stehen in ``bestellungen.rechte``: Die Seite kopiert sie im selben Satz,
    der die Bestellung anlegt, aus dem Sortiment. Aus dem Sortiment von JETZT gelesen,
    bekaeme ein Kaeufer, was der Betreiber nach seiner Bestellung eingetragen hat.
    """
    zeilen = sdb.lies(
        "SELECT " + ", ".join("b." + s for s in _SPALTEN_BESTELLUNG)
        + " FROM bestellungen b LEFT JOIN bestellstand s ON s.nummer = b.nummer"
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
        "artikel": beleg.name,
        "inhalt": beleg.inhalt,
        "art": shop.art_name(beleg.art),
        "betrag": shop.betrag_text(beleg.preis_cent),
        "empfaenger": beleg.empfaenger_name or "dich",
        "goldmark": beleg.goldmark if beleg.goldmark is not None else "",
        "tage": beleg.tage or "",
        # Einzahl und Mehrzahl aus den Mailtexten: "1 Tag", "30 Tage".
        "tage_wort": str((texte.get("tage_wort") or {}).get(
            "eins" if beleg.tage == 1 else "mehr") or ""),
        "bis": bis.strftime("%d.%m.%Y %H:%M") if bis is not None else "",
        "bearbeitungszeit": str(einstellungen.get("bearbeitungszeit") or ""),
        "betreiber_name": str(einstellungen.get("betreiber_name") or ""),
        "zahllink": shop.zahllink(str(einstellungen.get("paypal_link") or ""),
                                  beleg.preis_cent),
        "fassung": beleg.fassung,
    }
    zeile = str((texte.get("gebucht") or {}).get(beleg.art) or "")
    werte["gebucht"] = shop.setze_ein(zeile, werte)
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
          werte: dict[str, Any], einstellungen: dict[str, Any]) -> tuple[bool, str]:
    from app.services import meldung_service

    return meldung_service.sende_mail(
        db, beleg.mail, shop.setze_ein(abschnitt.get("betreff") or "", werte),
        shop.setze_ein(_ohne_leere_zeilen(abschnitt.get("text") or "", werte), werte),
        antwort_an=str(einstellungen.get("betreiber_mail") or ""))


# ----------------------------------------------------------------- 3. Melden

def _melde_neue(db: Session, kontext: dict[str, Any], bericht: dict[str, Any]) -> None:
    from app.services import meldung_service

    belege = list(db.scalars(select(ShopBestellung).where(
        ShopBestellung.storniert_am.is_(None),
        ShopBestellung.fehlversuche < GRENZE_VERSUCHE,
        (ShopBestellung.eingang_mail_am.is_(None)) | (ShopBestellung.gemeldet_am.is_(None)),
    ).order_by(ShopBestellung.eingelesen_am).limit(100)))
    if not belege:
        return
    texte = shop.mailtexte()
    einstellungen = _einstellungen(kontext)
    for beleg in belege:
        werte = _werte_fuer(beleg, einstellungen, texte)
        if beleg.eingang_mail_am is None:
            ok, satz = _mail(db, beleg, texte.get("eingang") or {}, werte, einstellungen)
            if ok:
                beleg.eingang_mail_am = _jetzt()
                db.commit()
            else:
                _vermerke(db, beleg, "Eingangsmail: " + satz)
        if beleg.gemeldet_am is None:
            meldung = (texte.get("meldung") or {}).get("neu") or {}
            # NUR Nummer, Art und Betrag - ntfy ist ein fremder Dienst.
            nur = {"nummer": werte["nummer"], "art": werte["art"], "betrag": werte["betrag"]}
            ok, satz = meldung_service.melde(shop.setze_ein(meldung.get("titel") or "", nur),
                                             shop.setze_ein(meldung.get("text") or "", nur),
                                             db=db)
            if ok:
                beleg.gemeldet_am = _jetzt()
                db.commit()
            else:
                _vermerke(db, beleg, "Meldung an den Betreiber: " + satz)


# ----------------------------------------------------------------- 4. Bezahlte

def _bearbeite_bezahlte(db: Session, kontext: dict[str, Any],
                        bericht: dict[str, Any]) -> None:
    belege = list(db.scalars(select(ShopBestellung).where(
        ShopBestellung.bezahlt_am.is_not(None),
        ShopBestellung.storniert_am.is_(None),
        ShopBestellung.fehlversuche < GRENZE_VERSUCHE,
        (ShopBestellung.freigeschaltet_am.is_(None)) | (ShopBestellung.fertigmail_am.is_(None)),
    ).order_by(ShopBestellung.bezahlt_am).limit(50)))
    for beleg in belege:
        try:
            _bearbeite_eine(db, beleg, kontext, bericht)
        except Exception as fehler:  # noqa: BLE001 - eine Bestellung nimmt die naechste nicht mit
            db.rollback()
            _vermerke(db, beleg, _satz(fehler))


def _bringe_stand(nummer: str, ziel: str) -> None:
    """Den Bestellstand der Seite auf ``ziel`` vorziehen - Schritt fuer Schritt und je
    Schritt nur aus dem erwarteten Vorzustand."""
    if ziel == "bezahlt":
        sdb.wechsle_zustand(nummer, "eingegangen", "bezahlt")
    elif ziel == "freigeschaltet":
        if not sdb.wechsle_zustand(nummer, "bezahlt", "freigeschaltet"):
            if sdb.wechsle_zustand(nummer, "eingegangen", "bezahlt"):
                sdb.wechsle_zustand(nummer, "bezahlt", "freigeschaltet")
    elif ziel == "storniert":
        if not sdb.wechsle_zustand(nummer, "eingegangen", "storniert"):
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
                          "keine Vertragsbestaetigung, nichts freigeschaltet.")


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
            ShopBestellung.mitglied_bis.is_not(None))):
        bis = _utc(alt.mitglied_bis)
        if not alt.stufe or alt.stufe == beleg.stufe or bis is None or bis <= jetzt:
            continue
        if spaeteste is None or bis > spaeteste[1]:
            spaeteste = (alt.stufe, bis)
    if spaeteste is None:
        return _stufenwechsel_von_hand(db, beleg, jetzt)
    return ("Stufenwechsel: Stufe " + spaeteste[0] + " laeuft noch bis "
            + spaeteste[1].strftime("%d.%m.%Y %H:%M") + " UTC - bitte von Hand klaeren.")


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
    return ("Stufenwechsel: von Hand eingetragen " + spaeteste[0] + " laeuft noch " + ende
            + " - bitte von Hand klaeren.")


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
        _bringe_stand(beleg.nummer, "bezahlt")
        # VOR der Vertragsbestaetigung: Solange sie nicht hinaus ist, laesst sich die
        # Bestellung noch stornieren.
        if beleg.art == "mitgliedschaft":
            satz = _stufenwechsel(db, beleg)
            if satz:
                _halte_an(db, beleg, satz)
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
                teile = shop.rechtstexte(beleg.fassung, platz)
                werte["rechtstexte"] = (chr(10) * 2 + "-" * 66 + chr(10) * 2).join(
                    inhalt.strip() for _, inhalt in teile)
                zust = texte.get("zustimmungen") or {}
                zeilen = [str(zust.get("kenntnis") or "")]
                for feld, schluessel in (("zustimmung_beginn", "beginn"),
                                         ("zustimmung_erloeschen", "erloeschen"),
                                         ("zustimmung_alter", "alter")):
                    if getattr(beleg, feld):
                        zeilen.append(str(zust.get(schluessel) or ""))
                werte["zustimmungen"] = chr(10).join(z for z in zeilen if z)
                ok, satz = _mail(db, beleg, texte.get("vertrag") or {}, werte, einstellungen)
                if not ok:
                    _vermerke(db, beleg, "Vertragsbestaetigung: " + satz)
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
        beleg.freigeschaltet_am = _jetzt()
        beleg.letzter_fehler = ""
        db.commit()
        bericht["freigeschaltet"] += 1

    # DANACH der Stand und die Mail "freigeschaltet".
    _bringe_stand(beleg.nummer, "freigeschaltet")
    if beleg.fertigmail_am is None:
        werte = _werte_fuer(beleg, einstellungen, texte)
        if beleg.art == "gutschein":
            # Eingeloest wird auf dem Server, dessen Plugin den Gutschein angelegt hat.
            server = _server_fuer(db, beleg)
            werte["code"] = _code_fuer_mail(db, beleg, server)
            if not werte["code"]:
                return
            werte["server"] = server.name
        abschnitt = (texte.get("freigeschaltet") or {}).get(beleg.art) or {}
        ok, satz = _mail(db, beleg, abschnitt, werte, einstellungen)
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
    from app.services import freimarken_db_service as fdb

    am = sdb.als_zeit(vorhanden.get("am"))
    if am is None:
        return False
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
    return n_beleg >= 1 and n_buch >= n_beleg


def _befehl_und_erwartung(db: Session, beleg: ShopBestellung) -> tuple[str, dict[str, Any]]:
    """Die Konsolenzeile - NUR aus geprueften Teilen - und was der Beleg tragen muss."""
    nummer = beleg.nummer
    if not shop.MUSTER_NUMMER.match(nummer):
        raise shop.ShopFehler("Die Bestellnummer hat nicht die Form FM-XXXXXXXX.")
    gold = int(beleg.goldmark or 0)
    if not 1 <= gold <= shop.HOECHSTENS_GOLD:
        raise shop.ShopFehler("Die Goldmark liegen nicht zwischen 1 und "
                              + str(shop.HOECHSTENS_GOLD) + ".")
    if beleg.art == "goldmark":
        if not shop.MUSTER_UUID.match(beleg.empfaenger or ""):
            raise shop.ShopFehler("Der Empfaenger ist keine UUID.")
        return ("freimarken freischaltung gold " + nummer + " " + beleg.empfaenger + " "
                + str(gold), {"art": "gold", "spieler": beleg.empfaenger, "goldmark": gold})
    code = shop.leite_code_ab(shop.gutschein_geheimnis(db), nummer)
    pruefsumme = shop.code_hash(code)
    if not shop.MUSTER_HASH.match(pruefsumme):
        raise shop.ShopFehler("Der Hash hat nicht die Form von 64 Hexzeichen.")
    return ("freimarken freischaltung gutschein " + nummer + " " + pruefsumme + " "
            + str(gold), {"art": "gutschein", "code_hash": pruefsumme, "goldmark": gold})


def _passt(vorhanden: dict[str, Any], erwartet: dict[str, Any]) -> bool:
    """Traegt der Beleg des Plugins genau den Inhalt dieser Bestellung?"""
    if str(vorhanden.get("art") or "") != erwartet["art"]:
        return False
    try:
        if int(vorhanden.get("goldmark") or 0) != erwartet["goldmark"]:
            return False
    except (TypeError, ValueError):
        return False
    for feld in ("spieler", "code_hash"):
        if feld in erwartet and str(vorhanden.get(feld) or "").lower() != erwartet[feld]:
            return False
    return True


def _halte_an(db: Session, beleg: ShopBestellung, satz: str) -> None:
    """Die Bestellung anhalten und den Betreiber benachrichtigen."""
    from app.services import meldung_service

    beleg.fehlversuche = GRENZE_VERSUCHE
    _vermerke(db, beleg, satz)
    meldung = (shop.mailtexte().get("meldung") or {}).get("angehalten") or {}
    nur = {"nummer": beleg.nummer, "art": shop.art_name(beleg.art),
           "betrag": shop.betrag_text(beleg.preis_cent)}
    meldung_service.melde(shop.setze_ein(meldung.get("titel") or "", nur),
                          shop.setze_ein(meldung.get("text") or "", nur), db=db)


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
        _halte_an(db, beleg, "Wer die Zahlung bestaetigt hat, ist nicht mehr bekannt - "
                             "angehalten. 'Erneut versuchen' durch einen Super-Admin "
                             "sendet mit dessen Recht.")
        return False
    absage = process_service._darf_befehl(db, beleg.bezahlt_von_user_id, befehl,
                                          system_fallback=False)
    if absage:
        _halte_an(db, beleg, "Der Bestaetiger darf die Freischaltung nicht mehr senden ("
                  + absage + ") - angehalten. 'Erneut versuchen' durch einen Super-Admin "
                  "sendet mit dessen Recht.")
        return False
    if not process_service.is_running(server.id):
        _vermerke(db, beleg, "Wartet auf den Server: " + server.name + " laeuft nicht - "
                             "der naechste Takt versucht es wieder.")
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
    befehl, erwartet = _befehl_und_erwartung(db, beleg)
    vorhanden = _beleg_beim_plugin(server, beleg.nummer)
    if vorhanden is not None:
        if not _passt(vorhanden, erwartet):
            _halte_an(db, beleg, "Beim Plugin steht zu dieser Nummer ein Beleg mit ANDEREM "
                                 "Inhalt - angehalten, bitte von Hand pruefen.")
            return False
        if erwartet["art"] == "gold" and not _gold_gebucht(server, vorhanden):
            _halte_an(db, beleg, "Beim Plugin steht der Beleg, aber keine Gutschrift ueber "
                      + str(erwartet["goldmark"]) + " Goldmark (Beleg ohne Gold) - "
                      "angehalten. Bitte von Hand gutschreiben (freimarken goldgeld) und "
                      "danach 'Erneut versuchen'.")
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
                                 "prueft der naechste Takt.")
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
    code = shop.leite_code_ab(shop.gutschein_geheimnis(db), beleg.nummer)
    vorhanden = _beleg_beim_plugin(server, beleg.nummer) if server is not None else None
    if vorhanden is None or str(vorhanden.get("code_hash") or "").lower() != shop.code_hash(code):
        _halte_an(db, beleg, "Der Gutscheincode passt nicht zum Beleg beim Plugin - die "
                             "Mail mit dem Code ist angehalten.")
        return ""
    return shop.anzeigeform(code)


# ---------------------------------------------------- Freischalten: Mitgliedschaft

def _plan_mitglied(db: Session, beleg: ShopBestellung, server,
                   knoten: list[str], jetzt: datetime) -> dict[str, datetime]:
    """Das Ende je Rechteknoten - Tage werden ANGEHAENGT, und zwar je Knoten.

    bis = max(jetzt, spaetestes laufendes bis DESSELBEN Knotens) + tage, mit seit =
    jetzt. Eine zweite Zeile mit seit = altes Ende galte erst ab dann, und die
    Rechtezeile reichte bis dahin nur bis zum alten Ende. Je Knoten und nicht je
    Spieler: parzellen.2 und parzellen.4 sind zwei Rechte mit zwei Uhren.

    Fuer einen Zuschlag stehen die laufenden Zeiten in den Mitgliedschaften des
    Managers (auch die von Hand eingetragenen), fuer eine Welt in den frueheren
    Belegen - eine Welt ist kein Zuschlag und hat dort keine Zeile.
    """
    from app.models.freimarken_mitgliedschaft import FreimarkenMitgliedschaft
    from app.services import audit_service, freimarken_mitglied_service as fms
    from app.services import freimarken_service

    tage = timedelta(days=int(beleg.tage or 0))
    plan: dict[str, datetime] = {}
    for recht in knoten:
        extra = shop.MUSTER_EXTRA.match(recht)
        if extra is not None:
            name, zahl = extra.group(1), int(extra.group(2))
            schon = db.scalars(select(FreimarkenMitgliedschaft).where(
                FreimarkenMitgliedschaft.server_id == server.id,
                FreimarkenMitgliedschaft.zahlung_beleg == beleg.nummer,
                FreimarkenMitgliedschaft.zuschlag_name == name,
                FreimarkenMitgliedschaft.zuschlag_zahl == zahl)).first()
            if schon is not None and schon.bis is not None:
                plan[recht] = _utc(schon.bis)
                continue
            laufende = db.scalars(select(FreimarkenMitgliedschaft).where(
                FreimarkenMitgliedschaft.server_id == server.id,
                FreimarkenMitgliedschaft.spieler_kennung == beleg.empfaenger,
                FreimarkenMitgliedschaft.zuschlag_name == name,
                FreimarkenMitgliedschaft.zuschlag_zahl == zahl,
                FreimarkenMitgliedschaft.bis.is_not(None)))
            spaetestes = max([_utc(e.bis) for e in laufende
                              if fms.laeuft(e, stichtag=jetzt)] or [jetzt])
            bis = max(jetzt, spaetestes) + tage
            eintrag = fms.lege_an(
                db, server_id=server.id, spieler_kennung=beleg.empfaenger,
                spieler_name=beleg.empfaenger_name, zuschlag_name=name, zuschlag_zahl=zahl,
                seit=jetzt, bis=bis, zahlung_herkunft=HERKUNFT, zahlung_beleg=beleg.nummer,
                grund="Shop-Bestellung " + beleg.nummer,
                angelegt_von_user_id=beleg.bezahlt_von_user_id)
            audit_service.log_action(
                db, action=freimarken_service.AKTION_MITGLIED,
                user_id=beleg.bezahlt_von_user_id, server_id=server.id,
                details=("angelegt: " + eintrag.spieler_kennung + " " + name + "."
                         + str(zahl) + freimarken_service.TRENNER_GRUND
                         + "Shop-Bestellung " + beleg.nummer))
            plan[recht] = bis
        else:
            frueher = db.scalars(select(ShopBestellung).where(
                ShopBestellung.empfaenger == beleg.empfaenger,
                ShopBestellung.art == "mitgliedschaft",
                ShopBestellung.nummer != beleg.nummer,
                ShopBestellung.freigeschaltet_am.is_not(None),
                ShopBestellung.storniert_am.is_(None)))
            spaetestes = jetzt
            for alt in frueher:
                ende = _plan_lesen(alt).get(recht)
                if ende is not None and ende > spaetestes:
                    spaetestes = ende
            plan[recht] = spaetestes + tage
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


def _freischalten_mitglied(db: Session, beleg: ShopBestellung, server) -> bool:
    """Mitgliedschaften anlegen und je Rechteknoten eine LuckPerms-Zeile senden.

    Der Plan (Ende je Knoten) wird VOR dem ersten Senden gespeichert. Eine Wiederholung
    nach einem schlafenden Server sendet damit dieselbe Gesamtdauer bis zum selben Ende
    und rechnet nicht neu - mit 'replace' ist das folgenlos wiederholbar.
    """
    from app.services import freimarken_mitglied_service as fms

    if not shop.MUSTER_UUID.match(beleg.empfaenger or ""):
        raise shop.ShopFehler("Der Empfaenger ist keine UUID.")
    if not 1 <= int(beleg.tage or 0) <= shop.HOECHSTENS_TAGE:
        raise shop.ShopFehler("Die Laufzeit der Mitgliedschaft ist ungueltig.")
    knoten = shop.zerlege_rechte(beleg.rechte)
    if not knoten:
        _halte_an(db, beleg, "Der Artikel nennt keine Rechte - es gibt nichts freizuschalten.")
        return False
    jetzt = _jetzt()
    plan = _plan_lesen(beleg)
    if set(plan) != set(knoten):
        plan = _plan_mitglied(db, beleg, server, knoten, jetzt)
        beleg.rechte_bis = json.dumps({k: v.isoformat() for k, v in plan.items()})
        beleg.mitglied_bis = max(plan.values())
        db.commit()
    for recht in knoten:
        befehl = fms.rechtebefehl(beleg.empfaenger, recht, plan[recht], stichtag=jetzt)
        if not _ist_rechtezeile(befehl, beleg.empfaenger, recht):
            raise shop.ShopFehler("Die Rechtezeile hat nicht die erwartete Form.")
        if not _sende(db, beleg, server, befehl):
            return False
    beleg.rechte_gesetzt_am = _jetzt()
    db.commit()
    return True


def _ist_rechtezeile(befehl: str, spieler: str, recht: str) -> bool:
    """Die Zeile genau in der Form 'lp user <uuid> permission settemp <knoten> true
    <dauer> replace' - mit einer Dauer, die noch in der Zukunft liegt."""
    import re

    teile = befehl.split(" ")
    return (len(teile) == 9 and teile[:3] == ["lp", "user", spieler]
            and teile[3:5] == ["permission", "settemp"] and teile[5] == recht
            and teile[6] == "true" and re.fullmatch(r"[1-9][0-9]*[dhm]", teile[7]) is not None
            and teile[8] == "replace")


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
            _bringe_stand(beleg.nummer, ziel)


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


# ----------------------------------------------------------------- 6. Aufraeumen

def _raeume_auf(db: Session, kontext: dict[str, Any], bericht: dict[str, Any]) -> None:
    """Stornierte Belege nach ihrer Frist loeschen - bezahlte bleiben (Aufbewahrung).

    Den Bestellstand einer stornierten Bestellung loescht der Manager erst, wenn die
    Seite ihre Bestellung geloescht hat: Vorher zeigt die Seite ihn noch an.
    """
    grenze = _jetzt() - timedelta(days=shop.frist_storniert_tage())
    db.execute(delete(ShopBestellung).where(
        ShopBestellung.storniert_am.is_not(None),
        ShopBestellung.storniert_am < grenze,
        ShopBestellung.bezahlt_am.is_(None)))
    db.commit()
    sdb.schreibe("DELETE FROM bestellstand WHERE zustand = 'storniert' AND nummer NOT IN "
                 "(SELECT nummer FROM bestellungen)")
