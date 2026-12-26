"""Der Takt der Zahlungen: Zahlwuensche der Spielerseite ueber PayPal Checkout abwickeln.

Alle ``TAKT_SEKUNDEN``: der Kaeufer wartet vor dem Bildschirm. Ohne eingerichtetes PayPal tut er
nichts, nicht einmal eine Abfrage an die Seite.

DER WEG: Wunsch der Seite (``zahlwuensche``) -> Vorpruefung -> Zahlung bei PayPal anlegen -> Link
an die Seite (``zahlungen``) -> der Kaeufer bestaetigt bei PayPal -> einziehen -> Bestellung als
bezahlt verbuchen. Ab da ist alles wie nach der Bestaetigung von Hand: ``shop_takt_service``
schickt die Vertragsbestaetigung und schaltet frei, mit dem Recht des Super-Admins, der Checkout
eingeschaltet hat.

KEIN MENSCH SIEHT MEHR HIN - darum die Riegel hier:
* VORPRUEFUNG VOR DEM BEZAHLEN: Was die Freischaltung spaeter anhielte (angehaltene Bestellung,
  kein Shop-Server, Rechtstexte, Stufenwechsel), haelt schon den Bezahlknopf an.
* DIE SEITE BESTIMMT DEN PREIS NICHT: Preis und Leistung der Bestellung muessen genau dem
  Sortiment entsprechen, und das schreibt nur der Manager. Wer die Seite uebernimmt, verkaufte
  sich sonst eine Million Goldmark fuer 1 EUR. Hat der Betreiber den Artikel seit der Bestellung
  geaendert, laesst er die Zahlung unter Bestellungen selbst zu.
* BETRAG, WAEHRUNG UND NUMMER werden an der Zahlung vor dem Einzug und am eingezogenen Geld
  geprueft. Bezahlt ist erst, was PayPal COMPLETED nennt.
* EINMAL: ``einzug_am`` steht in der Datenbank, BEVOR der Einzug hinausgeht. Ist sein Ausgang
  unbekannt, fragt der naechste Takt PayPal. ``shop.SCHLOSS_VERTRAG`` haelt Storno und
  Bestaetigung von Hand solange auf. Zwei Zahlungen fuer eine Bestellung weist PayPal ueber die
  Rechnungsnummer ab; kommt doch Geld zu einer schon bezahlten oder stornierten Bestellung,
  erfaehrt es der Betreiber.
"""
from __future__ import annotations

import logging
from collections import deque
from datetime import datetime, timedelta, timezone
from types import SimpleNamespace
from typing import Any

from sqlalchemy import select, update
from sqlalchemy.orm import Session

from app.models.shop_bestellung import ShopBestellung
from app.models.shop_zahlung import ShopZahlung
from app.services import paypal_service as paypal
from app.services import shop_service as shop
from app.services import spielerseite_db_service as sdb

log = logging.getLogger("zahlung")

JOB_ID = "zahlung_takt"
TAKT_SEKUNDEN = 3
JE_LAUF = 10
# Aufrufe fuer neue Klicks je Stunde, alle zusammen und je Bestellung.
JE_STUNDE = 240
JE_BESTELLUNG = 12
JE_KONTO = 30
# So oft je Stunde fragt der Takt wegen einer Rueckkehr nach EINER Zahlung. Danach gilt nur noch
# der gewohnte Abstand - sonst hielte ein Kaeufer mit Neuladen die anderen auf.
JE_RUECKKEHR = 40
# Ein Wunsch, der so alt ist, hat keinen Kaeufer mehr vor dem Bildschirm.
WUNSCH_GILT = timedelta(minutes=10)
# Nach der Rueckkehr von PayPal fragt der Takt so lange bei jedem Lauf.
RUECKKEHR_EIFER = timedelta(seconds=60)
SCHALTER_PRUEFEN = timedelta(seconds=60)

LAUFEND = ("offen", "einzug", "pruefung")
# Hier ist oder war Geld unterwegs.
MIT_GELD = ("einzug", "pruefung")

VORSATZ_ABWEICHUNG = "Weicht vom Sortiment ab: "

SQL_WUENSCHE = (
    "SELECT w.nummer, w.rueckweg, w.angefragt_am FROM zahlwuensche w "
    "LEFT JOIN zahlungen z ON z.nummer = w.nummer "
    "WHERE (z.nummer IS NULL OR z.wunsch_am <> w.angefragt_am) AND w.angefragt_am >= :frisch "
    "ORDER BY w.angefragt_am LIMIT :grenze")
SQL_RUECKKEHR = ("SELECT nummer, rueckkehr_am FROM zahlwuensche "
                 "WHERE rueckkehr_am >= :frisch LIMIT :grenze")
SQL_ANTWORT_NEU = ("INSERT INTO zahlungen (nummer, zustand, link, wunsch_am, geaendert_am) "
                   "VALUES (:nummer, :zustand, :link, :wunsch, :jetzt)")
SQL_ANTWORT = ("UPDATE zahlungen SET zustand = :zustand, link = :link, wunsch_am = :wunsch, "
               "geaendert_am = :jetzt WHERE nummer = :nummer")
SQL_STAND = ("UPDATE zahlungen SET zustand = :zustand, link = '', geaendert_am = :jetzt "
             "WHERE nummer = :nummer")
SQL_AUFRAEUMEN = "DELETE FROM zahlungen WHERE nummer NOT IN (SELECT nummer FROM zahlwuensche)"

_AUFRUFE: deque[tuple[datetime, str, str]] = deque()
_RUECKFRAGEN: deque[tuple[datetime, int]] = deque()
_STAND: dict[str, Any] = {"stoerung": "", "schalter_am": None, "aufgeraeumt": None,
                          "zugang_gemeldet": None}


def zuruecksetzen() -> None:
    _AUFRUFE.clear()
    _RUECKFRAGEN.clear()
    _STAND.update(stoerung="", schalter_am=None, aufgeraeumt=None, zugang_gemeldet=None)
    paypal.vergiss_token()


# ------------------------------------------------------------------- Planer

def melde_beim_planer_an() -> None:
    """Den Takt beim Planer eintragen - aufgerufen im lifespan nach start_scheduler."""
    from apscheduler.triggers.interval import IntervalTrigger

    from app.tasks.scheduler import get_scheduler

    get_scheduler().add_job(_planer_lauf, IntervalTrigger(seconds=TAKT_SEKUNDEN),
                            id=JOB_ID, replace_existing=True, coalesce=True, max_instances=1)


def _planer_lauf() -> None:
    planer_takt()


def planer_takt() -> None:
    """Was der Planer ruft. Das Netz in tests/conftest.py ersetzt GENAU diesen Namen."""
    takt()


def _jetzt() -> datetime:
    return datetime.now(timezone.utc)


def _utc(wert: datetime | None) -> datetime | None:
    if wert is None:
        return None
    return wert.replace(tzinfo=timezone.utc) if wert.tzinfo is None else wert


def stoerung() -> str:
    """Was beim letzten Lauf nicht ging - fuer die Shop-Seite."""
    return str(_STAND["stoerung"])


def _melde_stoerung(satz: str) -> None:
    """Eine neue Stoerung einmal ins Protokoll - und einmal, dass sie vorbei ist."""
    if satz == _STAND["stoerung"]:
        return
    if satz:
        log.warning("Zahlungen: %s", satz)
    else:
        log.info("Zahlungen: wieder in Ordnung")
    _STAND["stoerung"] = satz


def takt() -> dict[str, Any]:
    """Ein Lauf. Gibt einen Bericht zurueck (fuer Proben), wirft nie."""
    from app.db.session import SessionLocal

    bericht: dict[str, Any] = {"angelegt": 0, "bezahlt": 0, "stoerung": ""}
    try:
        if not sdb.pfad_zugang().is_file():
            return bericht
        with SessionLocal() as db:
            if not paypal.eingerichtet(db) and paypal.wert(db, "auf_seite") != "1":
                return bericht
            an = paypal.ist_an(db) and shop.takt_an(db)
            # Jeder Schritt fuer sich: Ist die Seite nicht erreichbar, muss eine begonnene
            # Zahlung trotzdem zu Ende geprueft werden.
            for schritt in (_zeige_schalter, _bearbeite_wuensche, _pruefe_laufende, _raeume_auf):
                try:
                    schritt(db, an, bericht)
                except (sdb.SpielerseiteDbFehler, shop.ShopFehler, paypal.PayPalFehler) as fehler:
                    db.rollback()
                    bericht["stoerung"] = str(fehler)
                except Exception as fehler:  # noqa: BLE001 - ein Schritt nimmt keinen mit
                    db.rollback()
                    bericht["stoerung"] = "unerwartet (" + type(fehler).__name__ + ")"
    except Exception as fehler:  # noqa: BLE001 - der Planer darf nie sterben
        bericht["stoerung"] = "unerwartet (" + type(fehler).__name__ + ")"
    _melde_stoerung(bericht["stoerung"])
    return bericht


# ------------------------------------------------------------- Schalter der Seite

def _zeige_schalter(db: Session, an: bool, bericht: dict[str, Any]) -> None:
    """Sagt der Seite, ob Checkout gilt - bei einer Aenderung sofort, sonst jede Minute
    nachgesehen (nach einer Wiederherstellung steht dort der alte Stand)."""
    jetzt = _jetzt()
    zuletzt = _STAND["schalter_am"]
    gemerkt = paypal.wert(db, "auf_seite")
    if gemerkt == ("1" if an else "") and zuletzt is not None and (
            jetzt - zuletzt < SCHALTER_PRUEFEN):
        return
    zeilen = sdb.lies("SELECT an FROM zahlweg WHERE schluessel = 'shop'", grenze=1)
    werte = {"an": 1 if an else 0, "jetzt": sdb.fuer_datenbank(jetzt)}
    if not zeilen:
        sdb.schreibe("INSERT INTO zahlweg (schluessel, an, geaendert_am) "
                     "VALUES ('shop', :an, :jetzt)", werte)
    elif int(zeilen[0].get("an") or 0) != werte["an"]:
        sdb.schreibe("UPDATE zahlweg SET an = :an, geaendert_am = :jetzt "
                     "WHERE schluessel = 'shop'", werte)
    if gemerkt != ("1" if an else ""):
        paypal.schreib(db, "auf_seite", "1" if an else None)
    _STAND["schalter_am"] = jetzt


# --------------------------------------------------------------------- Wuensche

def _bearbeite_wuensche(db: Session, an: bool, bericht: dict[str, Any]) -> None:
    jetzt = _jetzt()
    zeilen = sdb.lies(SQL_WUENSCHE, {"frisch": sdb.fuer_datenbank(jetzt - WUNSCH_GILT),
                                     "grenze": JE_LAUF}, grenze=JE_LAUF)
    for zeile in zeilen:
        nummer = str(zeile.get("nummer") or "")
        wunsch = sdb.als_zeit(zeile.get("angefragt_am"))
        try:
            zustand, link = _antwort_auf(db, an, nummer, str(zeile.get("rueckweg") or ""),
                                         wunsch, bericht)
        except sdb.SpielerseiteDbFehler:
            raise
        except Exception as fehler:  # noqa: BLE001 - ein Kaeufer nimmt die anderen nicht mit
            db.rollback()
            bericht["stoerung"] = nummer + ": unerwartet (" + type(fehler).__name__ + ")"
            log.exception("Zahlwunsch %s", nummer)
            zustand, link = "stoerung", ""
        if zustand:
            _antworte(nummer, zustand, link, wunsch)


def _antworte(nummer: str, zustand: str, link: str, wunsch: datetime) -> None:
    werte = {"nummer": nummer, "zustand": zustand, "link": link,
             "wunsch": sdb.fuer_datenbank(wunsch), "jetzt": sdb.fuer_datenbank(_jetzt())}
    if not sdb.lies("SELECT nummer FROM zahlungen WHERE nummer = :nummer", {"nummer": nummer},
                    grenze=1):
        sdb.schreibe(SQL_ANTWORT_NEU, werte)
    else:
        sdb.schreibe(SQL_ANTWORT, werte)


def _antwort_auf(db: Session, an: bool, nummer: str, rueckweg: str, wunsch: datetime,
                 bericht: dict[str, Any]) -> tuple[str, str]:
    """Zustand und Link auf einen Klick. Leerer Zustand: noch keine Antwort, naechster Lauf."""
    from app.services import shop_takt_service

    if not shop.MUSTER_NUMMER.match(nummer):
        return "stoerung", ""
    beleg = db.get(ShopBestellung, nummer)
    if beleg is None:
        # Der Shop-Takt liest neue Bestellungen jede Minute; der Kaeufer wartet jetzt.
        shop_takt_service.lies_neue_jetzt(db)
        beleg = db.get(ShopBestellung, nummer)
        if beleg is None:
            return "", ""
    if beleg.bezahlt_am is not None and beleg.storniert_am is None:
        return "bezahlt", ""
    laufend = _laufende(db, nummer)
    if beleg.storniert_am is not None:
        return ("klaerung" if laufend is not None and laufend.zustand in MIT_GELD
                else "abgelaufen"), ""
    if laufend is not None and laufend.zustand == "offen" and not _darf_aufrufen(
            nummer, beleg.konto):
        return "stoerung", ""
    if laufend is not None:
        # Erst nachsehen, was aus der vorigen Zahlung wurde - vielleicht ist sie laengst da.
        _pruefe(db, laufend, an, bericht)
        if laufend.zustand == "offen" and laufend.fehler:
            return "stoerung", ""
        if laufend.zustand == "offen" and an:
            return "bereit", laufend.link
        if laufend.zustand not in ("abgelaufen", "abgelehnt", "abgebrochen", "offen"):
            return SEITENWORT[laufend.zustand], ""
    geklaert = db.scalar(select(ShopZahlung.id).where(
        ShopZahlung.nummer == nummer, ShopZahlung.zustand == "klaerung").limit(1))
    if geklaert is not None:
        return "klaerung", ""
    if not an or not paypal.kennt_checkout(beleg.fassung):
        return "stoerung", ""
    grund = _vorpruefung(db, beleg)
    _merke_sperre(db, beleg, grund)
    if grund:
        return "gesperrt", ""
    if not _darf_aufrufen(nummer, beleg.konto):
        return "stoerung", ""
    try:
        paypal_id, link = paypal.lege_an(
            db, nummer=nummer, cent=beleg.preis_cent, was=beleg.name, rueckweg=rueckweg,
            request_id="anlegen-" + nummer + "-" + str(int(wunsch.timestamp() * 1000)))
    except paypal.PayPalFehler as fehler:
        bericht["stoerung"] = str(fehler)
        _melde_zugang(db, fehler)
        return "stoerung", ""
    jetzt = _jetzt()
    db.add(ShopZahlung(nummer=nummer, paypal_id=paypal_id, link=link,
                       betrag_cent=beleg.preis_cent, zustand="offen", angelegt_am=jetzt,
                       geprueft_am=jetzt, naechste_am=jetzt + timedelta(seconds=60)))
    db.commit()
    bericht["angelegt"] += 1
    return "bereit", link


def _darf_aufrufen(nummer: str, konto: str) -> bool:
    """Die Kappe je Stunde: Den Knopf kann jeder druecken, der sich ein Konto macht."""
    jetzt = _jetzt()
    while _AUFRUFE and _AUFRUFE[0][0] <= jetzt - timedelta(hours=1):
        _AUFRUFE.popleft()
    if (len(_AUFRUFE) >= JE_STUNDE
            or sum(1 for _, n, _k in _AUFRUFE if n == nummer) >= JE_BESTELLUNG
            or (konto and sum(1 for _, _n, k in _AUFRUFE if k == konto) >= JE_KONTO)):
        return False
    _AUFRUFE.append((jetzt, nummer, konto))
    return True


def _laufende(db: Session, nummer: str) -> ShopZahlung | None:
    return db.scalars(select(ShopZahlung).where(
        ShopZahlung.nummer == nummer, ShopZahlung.zustand.in_(LAUFEND)
    ).order_by(ShopZahlung.id.desc()).limit(1)).first()


# ------------------------------------------------------------------- Vorpruefung

def _einschalter(db: Session):
    """Der Nutzer, der Checkout eingeschaltet hat - None, wenn es ihn nicht mehr gibt."""
    from app.models.user import User

    wer = paypal.von_user_id(db)
    return db.get(User, wer) if wer is not None else None


def _vorpruefung(db: Session, beleg: ShopBestellung) -> str:
    """Warum diese Bestellung noch nicht bezahlt werden darf - oder "". Gefragt wird alles,
    woran ``shop_takt_service._bearbeite_eine`` NACH der Zahlung anhielte."""
    from app.core.constants import UserRole
    from app.services import shop_takt_service as st

    if beleg.fehlversuche >= st.GRENZE_VERSUCHE:
        return "Die Bestellung ist angehalten: " + (beleg.letzter_fehler or "ohne Grund")
    nutzer = _einschalter(db)
    if nutzer is None or not nutzer.is_active or nutzer.role != UserRole.SUPER_ADMIN.value:
        return ("Wer PayPal Checkout eingeschaltet hat, ist kein aktiver Super-Admin mehr. "
                "Bitte auf der Seite Shop neu einschalten.")
    if st._server_fuer(db, beleg) is None:
        return "Es ist kein Shop-Server eingestellt."
    try:
        shop.rechtstexte(beleg.fassung, {})
    except shop.ShopFehler as fehler:
        return str(fehler)
    if beleg.art == "mitgliedschaft":
        satz = st._stufenwechsel(db, beleg)
        if satz:
            return satz
        andere = db.scalar(select(ShopBestellung.nummer).where(
            ShopBestellung.empfaenger == beleg.empfaenger,
            ShopBestellung.art == "mitgliedschaft", ShopBestellung.nummer != beleg.nummer,
            ShopBestellung.stufe != beleg.stufe, ShopBestellung.bezahlt_am.is_not(None),
            ShopBestellung.freigeschaltet_am.is_(None), ShopBestellung.storniert_am.is_(None),
            ShopBestellung.zurueckgenommen_am.is_(None)).limit(1))
        if andere is not None:
            return ("Für diesen Spieler ist schon eine andere Stufe bezahlt (" + andere
                    + "), aber noch nicht freigeschaltet.")
    if beleg.art == "goldmark":
        # Je Empfaenger und Betrag geht eine Goldbestellung nach der anderen hinaus
        # (shop_takt_service._vorige_goldbestellung) - hinter einer angehaltenen wartete das
        # Geld auf unbestimmte Zeit.
        vorige = db.scalar(select(ShopBestellung.nummer).where(
            ShopBestellung.empfaenger == beleg.empfaenger, ShopBestellung.art == "goldmark",
            ShopBestellung.goldmark == beleg.goldmark, ShopBestellung.nummer != beleg.nummer,
            ShopBestellung.bezahlt_am.is_not(None), ShopBestellung.freigeschaltet_am.is_(None),
            ShopBestellung.storniert_am.is_(None),
            ShopBestellung.fehlversuche >= st.GRENZE_VERSUCHE).limit(1))
        if vorige is not None:
            return "Sie müsste hinter der angehaltenen Bestellung " + vorige + " warten."
    if beleg.zahlung_zugelassen:
        return ""
    abweichung = _abweichung(beleg)
    return VORSATZ_ABWEICHUNG + abweichung if abweichung else ""


def _abweichung(beleg: ShopBestellung) -> str:
    """Worin sich die Bestellung vom Sortiment unterscheidet - oder ""."""
    zeilen = sdb.lies("SELECT art, preis_cent, goldmark, tage, stufe, rechte "
                      "FROM shop_sortiment WHERE artikel = :artikel",
                      {"artikel": beleg.artikel}, grenze=1)
    if not zeilen:
        return "Den Artikel gibt es nicht mehr."
    soll = zeilen[0]
    if str(soll.get("art") or "") != beleg.art:
        return "andere Art."
    if beleg.art == "kaffeekasse":
        # Ohne Gegenleistung; der Betrag ist frei, die Grenzen haelt PayPal nicht.
        grenzen = shop.lies_shop_einstellungen() or {}
        if not int(grenzen.get("kaffee_min_cent") or 0) <= beleg.preis_cent <= int(
                grenzen.get("kaffee_max_cent") or 0):
            return "Betrag außerhalb der Kaffeekasse."
        return ""
    for feld, wort in (("preis_cent", "Preis"), ("goldmark", "Goldmark"), ("tage", "Laufzeit")):
        if int(soll.get(feld) or 0) != int(getattr(beleg, feld) or 0):
            return "anderer Wert bei " + wort + "."
    if str(soll.get("stufe") or "") != str(beleg.stufe or ""):
        return "andere Stufe."
    if sorted(str(soll.get("rechte") or "").split()) != sorted(str(beleg.rechte or "").split()):
        return "andere Rechte."
    return ""


def _merke_sperre(db: Session, beleg: ShopBestellung, grund: str) -> None:
    """Den Grund einer Sperre festhalten und den Betreiber EINMAL je Grund benachrichtigen."""
    zeile = db.scalars(select(ShopZahlung).where(
        ShopZahlung.nummer == beleg.nummer, ShopZahlung.zustand == "gesperrt").limit(1)).first()
    if not grund:
        if zeile is not None:
            db.delete(zeile)
            db.commit()
        return
    if zeile is not None and zeile.fehler == grund[:300]:
        return
    if zeile is None:
        zeile = ShopZahlung(nummer=beleg.nummer, zustand="gesperrt", angelegt_am=_jetzt(),
                            betrag_cent=beleg.preis_cent)
        db.add(zeile)
    zeile.fehler = grund[:300]
    db.commit()
    _benachrichtige(db, "zahlung_gesperrt", beleg)


def lasse_zu(db: Session, nummer: str) -> tuple[bool, str]:
    """Der Betreiber hat die Abweichung angesehen und laesst die Zahlung zu."""
    zeile = db.scalars(select(ShopZahlung).where(
        ShopZahlung.nummer == nummer, ShopZahlung.zustand == "gesperrt").limit(1)).first()
    beleg = db.get(ShopBestellung, nummer)
    if (zeile is None or beleg is None or beleg.storniert_am is not None
            or not zeile.fehler.startswith(VORSATZ_ABWEICHUNG)):
        return False, "Diese Zahlung wartet nicht auf eine Zulassung."
    beleg.zahlung_zugelassen = True
    db.delete(zeile)
    db.commit()
    return True, ("Zugelassen. Der Käufer kann jetzt über „Mit PayPal bezahlen“ in seinen "
                  "Bestellungen zahlen.")


# ------------------------------------------------------------- Laufende Zahlungen

# Was die Seite zu einem Zustand hier zeigt (spielerseite/zahlung.py ANSICHTEN).
SEITENWORT = {"offen": "bereit", "einzug": "pruefung", "pruefung": "pruefung",
              "bezahlt": "bezahlt", "abgelehnt": "abgelehnt", "abgelaufen": "abgelaufen",
              "abgebrochen": "abgelaufen", "klaerung": "klaerung", "gesperrt": "gesperrt"}


def _pruefe_laufende(db: Session, an: bool, bericht: dict[str, Any]) -> None:
    jetzt = _jetzt()
    zurueck: dict[str, datetime] = {}
    if db.scalar(select(ShopZahlung.id).where(ShopZahlung.zustand == "offen").limit(1)) is not None:
        try:
            zurueck = {str(z["nummer"]): sdb.als_zeit(z["rueckkehr_am"]) for z in sdb.lies(
                SQL_RUECKKEHR, {"frisch": sdb.fuer_datenbank(jetzt - WUNSCH_GILT), "grenze": 50},
                grenze=50)}
        except sdb.SpielerseiteDbFehler as fehler:
            bericht["stoerung"] = str(fehler)
    # MIT_GELD zuerst: Da wartet jemand, der schon bezahlt hat. Sonst, wer am laengsten nicht
    # dran war.
    faellig = [z.id for z in sorted(
        db.scalars(select(ShopZahlung).where(ShopZahlung.zustand.in_(LAUFEND))),
        key=lambda z: (z.zustand == "offen", _utc(z.geprueft_am) or _utc(z.angelegt_am), z.id))
        if _ist_faellig(z, zurueck.get(z.nummer), jetzt)][:JE_LAUF]
    for kennung in faellig:
        zahlung = db.get(ShopZahlung, kennung)
        vorher = zahlung.zustand
        try:
            _pruefe(db, zahlung, an, bericht)
        except Exception as fehler:  # noqa: BLE001 - eine Zahlung nimmt die anderen nicht mit
            db.rollback()
            satz = "unerwartet (" + type(fehler).__name__ + ")"
            if isinstance(fehler, (sdb.SpielerseiteDbFehler, shop.ShopFehler)):
                satz = str(fehler)
            else:
                log.exception("Zahlung %s", zahlung.nummer)
            bericht["stoerung"] = satz
            _setze(db, zahlung, zahlung.zustand, satz)
            _mahne(db, zahlung, db.get(ShopBestellung, zahlung.nummer))
        if zahlung.zustand != vorher:
            _sage_der_seite(db, zahlung, bericht)


def _ist_faellig(zahlung: ShopZahlung, zurueck: datetime | None, jetzt: datetime) -> bool:
    if zahlung.naechste_am is None or _utc(zahlung.naechste_am) <= jetzt:
        return True
    if zahlung.zustand != "offen" or zurueck is None:
        return False
    geprueft = _utc(zahlung.geprueft_am)
    if not (geprueft is None or geprueft < zurueck or jetzt - zurueck < RUECKKEHR_EIFER):
        return False
    while _RUECKFRAGEN and _RUECKFRAGEN[0][0] <= jetzt - timedelta(hours=1):
        _RUECKFRAGEN.popleft()
    if sum(1 for _, z in _RUECKFRAGEN if z == zahlung.id) >= JE_RUECKKEHR:
        return False
    _RUECKFRAGEN.append((jetzt, zahlung.id))
    return True


def _naechste(zahlung: ShopZahlung, jetzt: datetime) -> datetime:
    if zahlung.zustand == "offen":
        alter = jetzt - _utc(zahlung.angelegt_am)
        return jetzt + (timedelta(minutes=1) if alter < timedelta(minutes=30)
                        else timedelta(minutes=10) if alter < timedelta(hours=6)
                        else timedelta(hours=1))
    alter = jetzt - (_utc(zahlung.einzug_am) or jetzt)
    return jetzt + (timedelta(seconds=5) if alter < timedelta(minutes=1)
                    else timedelta(minutes=1) if alter < timedelta(minutes=30)
                    else timedelta(minutes=15))


# So lange fragt der Takt nach einer nie bestaetigten Zahlung. Danach zieht er sie nicht mehr
# ein - bestaetigt der Kaeufer sie noch spaeter, bewegt sich kein Geld.
OFFEN_HOECHSTENS = timedelta(hours=72)
# So lange darf der Ausgang eines begonnenen Einzugs unbekannt sein, bis der Betreiber davon hoert.
EINZUG_GEDULD = timedelta(minutes=15)


def _pruefe(db: Session, zahlung: ShopZahlung, an: bool, bericht: dict[str, Any]) -> None:
    """Fragt PayPal nach dem Stand EINER Zahlung und handelt danach."""
    jetzt = _jetzt()
    beleg = db.get(ShopBestellung, zahlung.nummer)
    zahlung.geprueft_am = jetzt
    zahlung.naechste_am = _naechste(zahlung, jetzt)
    db.commit()
    try:
        order = paypal.lies(db, str(zahlung.paypal_id))
    except paypal.PayPalFehler as fehler:
        if fehler.status == 404 and zahlung.zustand == "offen":
            _setze(db, zahlung, "abgelaufen")
            return
        bericht["stoerung"] = str(fehler)
        _setze(db, zahlung, zahlung.zustand, str(fehler))
        _melde_zugang(db, fehler)
        _mahne(db, zahlung, beleg)
        return
    if beleg is None:
        # Geloescht (storniert, Frist um). Ein nie begonnener Einzug beginnt nicht mehr; einen
        # Beleg, zu dem Geld unterwegs ist, loescht der Shop-Takt nicht.
        if zahlung.zustand == "offen":
            _setze(db, zahlung, "abgebrochen")
        else:
            _klaere(db, zahlung, None, "Zu dieser Zahlung gibt es keine Bestellung mehr. Bitte "
                                       "bei PayPal nachsehen und erstatten.")
        return
    status = str(order.get("status") or "")
    zu_alt = zahlung.zustand == "offen" and jetzt - _utc(zahlung.angelegt_am) > OFFEN_HOECHSTENS
    if status == "COMPLETED":
        with shop.SCHLOSS_VERTRAG:
            _werte_aus(db, zahlung, beleg, order, bericht)
    elif status == "VOIDED" or zu_alt:
        _setze(db, zahlung, "abgelaufen")
    elif status == "APPROVED":
        _ziehe_ein(db, zahlung, beleg, order, an, bericht)
    elif zahlung.zustand == "einzug" and status in ("CREATED", "SAVED", "PAYER_ACTION_REQUIRED"):
        # Der Einzug kam nie an und die Bestaetigung ist weg: wieder offen.
        zahlung.einzug_am = None
        _setze(db, zahlung, "offen")
    else:
        _setze(db, zahlung, zahlung.zustand)


def _setze(db: Session, zahlung: ShopZahlung, zustand: str, fehler: str = "") -> None:
    zahlung.zustand = zustand
    zahlung.fehler = fehler[:300]
    db.commit()


def _einheit(order: dict[str, Any]) -> dict[str, Any]:
    """Die eine Einheit einer Zahlung - leer, wenn es nicht genau eine ist."""
    einheiten = order.get("purchase_units")
    if not isinstance(einheiten, list) or len(einheiten) != 1 or not isinstance(
            einheiten[0], dict):
        return {}
    return einheiten[0]


def _passt(zahlung: ShopZahlung, beleg: ShopBestellung, einheit: dict[str, Any],
           angabe: Any) -> bool:
    return (einheit.get("custom_id") == beleg.nummer
            and zahlung.betrag_cent == beleg.preis_cent
            and paypal.ist_betrag(angabe, beleg.preis_cent))


def _ziehe_ein(db: Session, zahlung: ShopZahlung, beleg: ShopBestellung, order: dict[str, Any],
               an: bool, bericht: dict[str, Any]) -> None:
    """Der Kaeufer hat bestaetigt: einziehen. Alles unter dem Schloss, das auch Storno und
    Bestaetigung von Hand nehmen."""
    from app.services import shop_takt_service as st

    with shop.SCHLOSS_VERTRAG:
        db.commit()
        db.refresh(beleg)
        if zahlung.zustand == "offen" and (not an or beleg.bezahlt_am is not None
                                           or beleg.storniert_am is not None
                                           or beleg.fehlversuche >= st.GRENZE_VERSUCHE):
            # Bisher floss nichts, und dabei bleibt es.
            _setze(db, zahlung, "abgebrochen")
            return
        if beleg.bezahlt_am is not None or beleg.storniert_am is not None:
            # Ein Einzug ging schon hinaus, PayPal zeigt ihn (noch) nicht. Kein zweiter - aber
            # erst nach der Geduld gilt: Er kam nie an.
            if _jetzt() - (_utc(zahlung.einzug_am) or _jetzt()) > EINZUG_GEDULD:
                _setze(db, zahlung, "abgebrochen")
            return
        if zahlung.zustand == "offen":
            # Seit dem Klick kann sich etwas geaendert haben, woran die Lieferung haengt.
            grund = _vorpruefung(db, beleg)
            if grund:
                _setze(db, zahlung, "abgebrochen")
                _merke_sperre(db, beleg, grund)
                return
        einheit = _einheit(order)
        if not _passt(zahlung, beleg, einheit, einheit.get("amount")):
            _klaere(db, zahlung, beleg, "Betrag oder Bestellnummer bei PayPal passen nicht zur "
                                        "Bestellung. Es wurde nichts eingezogen.")
            return
        if zahlung.einzug_am is None:
            zahlung.einzug_am = _jetzt()
        zahlung.zustand = "einzug"
        zahlung.naechste_am = _jetzt() + timedelta(seconds=5)
        db.commit()
        try:
            ergebnis = paypal.ziehe_ein(db, str(zahlung.paypal_id))
        except paypal.PayPalFehler as fehler:
            _einzug_gescheitert(db, zahlung, beleg, fehler, bericht)
            return
        einheit = _einheit(ergebnis)
        einzuege = (einheit.get("payments") or {}).get("captures") or [{}]
        zahlung.capture_id = str(einzuege[0].get("id") or "")[:40]
        db.commit()
        if not (einheit.get("custom_id") or einzuege[0].get("custom_id")):
            # Eine knappe Antwort. Der naechste Lauf holt die ganze, das Geld ist eingezogen.
            return
        _werte_aus(db, zahlung, beleg, ergebnis, bericht)


def _einzug_gescheitert(db: Session, zahlung: ShopZahlung, beleg: ShopBestellung,
                        fehler: paypal.PayPalFehler, bericht: dict[str, Any]) -> None:
    satz = str(fehler)
    bericht["stoerung"] = satz
    _melde_zugang(db, fehler)
    if fehler.ungewiss or fehler.kennung == "ORDER_ALREADY_CAPTURED":
        # Bleibt "einzug": Der naechste Lauf fragt PayPal, wie es ausging.
        _setze(db, zahlung, "einzug", satz)
        _mahne(db, zahlung, beleg)
    elif fehler.kennung in ("INSTRUMENT_DECLINED", "PAYER_ACTION_REQUIRED",
                            "TRANSACTION_REFUSED", "PAYER_CANNOT_PAY"):
        # Diese Zahlung zieht niemand mehr ein; ein neuer Klick legt eine neue an.
        bericht["stoerung"] = ""
        _setze(db, zahlung, "abgelehnt", satz)
    elif fehler.kennung == "ORDER_NOT_APPROVED" or fehler.status in (0, 401):
        # Abgewiesen, bevor etwas geschah: spaeter noch einmal.
        zahlung.einzug_am = None
        zahlung.naechste_am = _jetzt() + timedelta(minutes=1)
        _setze(db, zahlung, "offen", satz)
    elif fehler.kennung == "DUPLICATE_INVOICE_ID":
        _klaere(db, zahlung, beleg, "Zu dieser Bestellnummer liegt bei PayPal schon eine Zahlung. "
                                    "Bitte dort nachsehen. " + satz)
    else:
        # PayPal will nicht, und es liegt nicht am Kaeufer allein (etwa ein eingeschraenktes
        # Konto). Eingezogen ist nichts; der Betreiber soll es wissen.
        _setze(db, zahlung, "abgelehnt", satz)
        _benachrichtige(db, "zahlung_abgelehnt", beleg)


def _werte_aus(db: Session, zahlung: ShopZahlung, beleg: ShopBestellung, order: dict[str, Any],
               bericht: dict[str, Any]) -> None:
    """Was PayPal zum eingezogenen Geld sagt. Der Aufrufer haelt SCHLOSS_VERTRAG."""
    einheit = _einheit(order)
    einzuege = (einheit.get("payments") or {}).get("captures") or []
    if zahlung.einzug_am is None:
        zahlung.einzug_am = _jetzt()
    if not einzuege:
        # Angenommen, aber noch nicht gebucht: weiter nachfragen.
        if zahlung.zustand != "einzug":
            zahlung.naechste_am = _jetzt() + timedelta(seconds=5)
        _setze(db, zahlung, "einzug", "PayPal nennt noch keinen Einzug.")
        _mahne(db, zahlung, beleg)
        return
    if len(einzuege) != 1 or not isinstance(einzuege[0], dict):
        _klaere(db, zahlung, beleg, "PayPal nennt zu dieser Zahlung keinen eindeutigen Einzug.")
        return
    einzug = einzuege[0]
    zahlung.capture_id = str(einzug.get("id") or "")[:40]
    status = str(einzug.get("status") or "")
    if status in ("DECLINED", "FAILED"):
        _setze(db, zahlung, "abgelehnt")
        return
    if status == "PENDING":
        grund = str((einzug.get("status_details") or {}).get("reason") or "ohne Angabe")
        _setze(db, zahlung, "pruefung", "PayPal hält das Geld noch zurück: " + grund[:60])
        if not zahlung.gemeldet:
            zahlung.gemeldet = True
            db.commit()
            _benachrichtige(db, "zahlung_wartet", beleg)
        return
    if status != "COMPLETED":
        _klaere(db, zahlung, beleg, "Stand der Zahlung bei PayPal: " + (status[:40] or "leer"))
        return
    # custom_id steht an der Einheit oder am Einzug, je nach Antwort.
    probe = {"custom_id": einheit.get("custom_id") or einzug.get("custom_id")}
    if not _passt(zahlung, beleg, probe, einzug.get("amount")):
        _klaere(db, zahlung, beleg, "Das eingegangene Geld passt nicht zur Bestellung.")
        return
    _verbuche(db, zahlung, beleg, bericht)


def _verbuche(db: Session, zahlung: ShopZahlung, beleg: ShopBestellung,
              bericht: dict[str, Any]) -> None:
    """Bezahlt - bedingt geschrieben wie ``shop_service.bestaetige_zahlung``, und im selben
    Zug der Stand der Zahlung."""
    from app.services import audit_service
    from app.services import shop_takt_service as st

    # Gibt es den Nutzer nicht mehr, bleibt das Feld leer: Verbucht wird trotzdem, und die
    # Freischaltung haelt mit einer Meldung an (shop_takt_service._sende).
    nutzer = _einschalter(db)
    wer = nutzer.id if nutzer is not None else None
    db.commit()  # die Kennung des Einzugs bleibt, auch wenn gleich nichts zu verbuchen ist
    ergebnis = db.execute(update(ShopBestellung).where(
        ShopBestellung.nummer == beleg.nummer, ShopBestellung.bezahlt_am.is_(None),
        ShopBestellung.storniert_am.is_(None),
    ).values(bezahlt_am=_jetzt(), bezahlt_von_user_id=wer).execution_options(
        synchronize_session="fetch"))
    if ergebnis.rowcount != 1:
        db.rollback()
        _klaere(db, zahlung, beleg, "Das Geld ist eingegangen, die Bestellung war aber schon "
                                    "bezahlt oder storniert. Bitte bei PayPal erstatten.")
        return
    _setze(db, zahlung, "bezahlt")
    bericht["bezahlt"] += 1
    audit_service.log_action(db, action=shop.AKTION_ZAHLUNG, user_id=wer,
                             details="automatisch über PayPal bezahlt: " + beleg.nummer)
    st.stosse_an()


def _klaere(db: Session, zahlung: ShopZahlung, beleg: ShopBestellung | None, satz: str) -> None:
    _setze(db, zahlung, "klaerung", satz)
    _benachrichtige(db, "zahlung_klaeren", beleg or SimpleNamespace(
        nummer=zahlung.nummer, art="", preis_cent=zahlung.betrag_cent))


def geklaert(db: Session, nummer: str) -> tuple[bool, str]:
    """Der Betreiber hat eine Zahlung angesehen und geregelt. Danach kann der Kaeufer wieder
    zahlen, und der Beleg einer stornierten Bestellung geht nach seiner Frist."""
    ergebnis = db.execute(update(ShopZahlung).where(
        ShopZahlung.nummer == nummer, ShopZahlung.zustand == "klaerung").values(
        zustand="abgebrochen", fehler="Von Hand geklärt."))
    db.commit()
    if ergebnis.rowcount < 1:
        return False, "Zu dieser Bestellung ist nichts zu klären."
    return True, "Als geklärt vermerkt."


def _melde_zugang(db: Session, fehler: paypal.PayPalFehler) -> None:
    """PayPal nimmt die Zugangsdaten nicht mehr an: Dann steht alles. Einmal am Tag melden."""
    from app.services import meldung_service

    jetzt, zuletzt = _jetzt(), _STAND["zugang_gemeldet"]
    if not fehler.zugang or (zuletzt is not None and jetzt - zuletzt < timedelta(days=1)):
        return
    _STAND["zugang_gemeldet"] = jetzt
    text = (shop.mailtexte().get("meldung") or {}).get("paypal_zugang") or {}
    try:
        meldung_service.melde(str(text.get("titel") or ""), str(text.get("text") or ""), db=db,
                              ereignis="bestellung")
    except Exception:  # noqa: BLE001 - eine Meldung haelt keine Zahlung auf
        db.rollback()
        log.exception("Meldung zum PayPal-Zugang nicht gesendet")


def _mahne(db: Session, zahlung: ShopZahlung, beleg: ShopBestellung | None) -> None:
    """Ist der Ausgang eines Einzugs zu lange unbekannt, erfaehrt es der Betreiber - einmal."""
    if (beleg is None or zahlung.gemeldet or zahlung.zustand not in MIT_GELD
            or zahlung.einzug_am is None or _jetzt() - _utc(zahlung.einzug_am) < EINZUG_GEDULD):
        return
    zahlung.gemeldet = True
    db.commit()
    _benachrichtige(db, "zahlung_klaeren", beleg)


def _benachrichtige(db: Session, anlass: str, beleg: ShopBestellung) -> None:
    from app.services import shop_takt_service as st

    try:
        st._melde_betreiber(db, anlass, beleg)
    except Exception:  # noqa: BLE001 - eine Meldung haelt keine Zahlung auf
        db.rollback()
        log.exception("Meldung %s zu %s nicht gesendet", anlass, beleg.nummer)


def _sage_der_seite(db: Session, zahlung: ShopZahlung, bericht: dict[str, Any]) -> None:
    if zahlung.zustand == "offen":
        return  # der Link steht noch dort, und der naechste Klick fragt ohnehin
    wort = SEITENWORT[zahlung.zustand]
    if zahlung.zustand == "abgebrochen" and db.scalar(select(ShopZahlung.id).where(
            ShopZahlung.nummer == zahlung.nummer,
            ShopZahlung.zustand == "gesperrt").limit(1)) is not None:
        wort = "gesperrt"
    try:
        sdb.schreibe(SQL_STAND, {"nummer": zahlung.nummer, "zustand": wort,
                                 "jetzt": sdb.fuer_datenbank(_jetzt())})
    except sdb.SpielerseiteDbFehler as fehler:
        bericht["stoerung"] = str(fehler)


def _raeume_auf(db: Session, an: bool, bericht: dict[str, Any]) -> None:
    jetzt = _jetzt()
    zuletzt = _STAND["aufgeraeumt"]
    if zuletzt is not None and jetzt - zuletzt < timedelta(hours=1):
        return
    sdb.schreibe(SQL_AUFRAEUMEN)
    _STAND["aufgeraeumt"] = jetzt


# --------------------------------------------------------------- fuer die Seiten

def letzte_zahlungen(db: Session, nummern: list[str]) -> dict[str, ShopZahlung]:
    """Die juengste Zahlung je Bestellung - fuer die Seite Bestellungen."""
    if not nummern:
        return {}
    return {z.nummer: z for z in db.scalars(select(ShopZahlung).where(
        ShopZahlung.nummer.in_(nummern)).order_by(ShopZahlung.id))}


def geld_unterwegs(db: Session, nummer: str | None = None) -> bool:
    """Ist gerade ein Einzug begonnen oder in Pruefung - zu dieser oder irgendeiner Bestellung?"""
    abfrage = select(ShopZahlung.id).where(ShopZahlung.zustand.in_(MIT_GELD))
    if nummer is not None:
        abfrage = abfrage.where(ShopZahlung.nummer == nummer)
    return db.scalar(abfrage.limit(1)) is not None


def ungeklaerte():
    """Bestellnummern, zu denen Geld unterwegs oder ungeklaert ist - als Unterabfrage: Ihr Beleg
    wird nicht geloescht und steht unter "nur offene"."""
    return select(ShopZahlung.nummer).where(ShopZahlung.zustand.in_((*MIT_GELD, "klaerung")))


def beende_offene(db: Session) -> None:
    """Nach neuen Zugangsdaten: Zahlungen des alten Kontos zieht niemand mehr ein."""
    db.execute(update(ShopZahlung).where(ShopZahlung.zustand == "offen").values(
        zustand="abgebrochen"))
    db.commit()
