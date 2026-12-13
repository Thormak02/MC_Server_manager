"""Mitgliedschaften: wer, seit wann, bis wann, aus welcher Zahlung - und was sie gibt.

Die Datenhaltung liegt im Manager, nicht im Plugin (Plan 12a.5, Bauschritt 16: "Das
Plugin spricht nie mit dem Zahlungsanbieter"). Das Plugin kennt nur die WIRKUNG, und die
kommt ueber ein Recht der Form ``freimarken.extra.<name>.<zahl>``.

DAS PLUGIN FUEHRT DIE RECHTE SELBST [Entscheidung des Nutzers 06.12.2026, Teil 8 P1]
Kein LuckPerms mehr. Der Manager sendet je Knoten EINE Zeile
``freimarken mitglied setze <beleg> <uuid> <knoten> <bis-epochsekunden>`` an die Konsole
(Mitgliedskonsole.java). Das Plugin setzt das Recht auf GENAU dieses Ende - ohne Maximum
- und schreibt den Beleg in ``mitgliedsbelege``; der Manager liest den Beleg und weiss
damit, ob es gebucht ist. Weil das Plugin kein Maximum nimmt, rechnet der Manager das Ende
je (Spieler, Knoten) ueber ALLE Quellen: ``soll_ende``. Shop-Takt, Handeintrag, Beenden
und Ruecknahme gehen ueber diese eine Rechnung.

Belege: Shop = Bestellnummer, Handeintrag = ``HAND-<id>``, Beenden einer Handzeile =
``HAND-<id>-E``, Ruecknahme = ``<nummer>-R``. Ein Beleg mit demselben Knoten und anderem
Ende kommt als ABWEICHEND zurueck und aendert nichts.
"""
from __future__ import annotations

import json
import re
import time
from datetime import datetime, timedelta, timezone
from typing import Any

from sqlalchemy import select
from sqlalchemy.orm import Session

from app.models.freimarken_mitgliedschaft import FreimarkenMitgliedschaft

# Die Vorsilbe, unter der Rangzahl.ausRecht den Zuschlag sucht. Sie steht im Plugin an
# vier Stellen als RECHT_EXTRA_*, und die Gestalt ist dort ausdruecklich begruendet:
# Schreiber und Leser derselben Gestalt an zwei Stellen laufen eines Tages auseinander
# (Rangzahl.java). Hier ist der Schreiber, und eine Probe haelt ihn gegen den Quelltext.
VORSILBE = "freimarken.extra."

HERKUNFT_VON_HAND = "von Hand"

# Die Vorsilbe der Stufenknoten - Mitgliedsfrage.VORSILBE im Plugin. Eine Probe haelt sie
# gegen den Quelltext.
VORSILBE_STUFE = "freimarken.mitgliedsstufe."

# Das spaeteste Ende, das der Konsolenzweig annimmt (BundBefehle.MITGLIED_BIS_HOECHSTENS,
# 9999-12-31 23:59:59 UTC). Das Plugin kennt kein "unbefristet": Eine Handzeile ohne bis
# geht mit diesem Ende hinaus.
BIS_UNBEFRISTET = 253402300799

MITGLIED_SETZE = "freimarken mitglied setze {beleg} {spieler} {knoten} {bis}"

# Dieselben Formen wie Mitgliedsablage.BELEGFORM, KNOTEN_HOECHSTENS und kennung().
MUSTER_BELEG = re.compile(r"^[A-Za-z0-9-]{1,24}$")
MUSTER_KNOTEN = re.compile(r"^freimarken\.[a-z0-9_.-]{1,85}$")
MUSTER_UUID = re.compile(r"^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")

# So oft und so lange fragt ein Handeintrag nach dem Senden nach dem Beleg: Die Konsole
# arbeitet die Zeile nach dem Senden ab, nicht waehrenddessen.
WARTEN_AUF_BELEG = (0.5, 0.5, 1.0, 1.0)


class MitgliedFehler(Exception):
    """Der Text geht an den Nutzer - also deutsch und ohne Innereien."""


def zuschlaege() -> dict[str, str]:
    """Die gueltigen Zuschlagsnamen samt Erklaerung, aus dem Feldkatalog."""
    from app.services.freimarken_service import katalog

    roh = katalog().get("zuschlaege") or {}
    if not isinstance(roh, dict):
        raise MitgliedFehler("Die Zuschlagsliste im Feldkatalog ist unlesbar.")
    return {str(name): str(satz) for name, satz in roh.items()}


def rechtename(zuschlag_name: str, zahl: int) -> str:
    """Die Rechtezeile, die diesen Zuschlag gibt.

    Zusammengesetzt und nicht abgeschrieben: Die Vorsilbe steht an EINER Stelle, damit
    eine Aenderung nicht an fuenf Stellen nachgezogen werden muss.
    """
    return VORSILBE + str(zuschlag_name) + "." + str(int(zahl))


def _jetzt() -> datetime:
    return datetime.now(timezone.utc)


def _utc(wert: datetime) -> datetime:
    """Einen nicht gekennzeichneten Zeitpunkt als UTC lesen.

    SQLite gibt gespeicherte Zeitpunkte ohne Zone zurueck, auch wenn die Spalte
    ``DateTime(timezone=True)`` heisst. Ein Vergleich mit ``datetime.now(timezone.utc)``
    wirft dann "can't compare offset-naive and offset-aware datetimes" - und zwar erst,
    wenn die erste Mitgliedschaft ablaeuft.
    """
    return wert.replace(tzinfo=timezone.utc) if wert.tzinfo is None else wert


def _als_utc(wert: datetime | None) -> datetime | None:
    """Wie {_utc}, aber ``None`` bleibt ``None``."""
    return None if wert is None else _utc(wert)


def laeuft(eintrag: FreimarkenMitgliedschaft, *, stichtag: datetime | None = None) -> bool:
    """Gilt diese Mitgliedschaft am Stichtag?

    ``bis`` ist der LETZTE gueltige Augenblick und nicht der erste ungueltige: Wer bis zum
    31. bezahlt hat, ist am 31. noch Mitglied. ``None`` heisst "laeuft weiter".
    """
    wann = stichtag or _jetzt()
    seit = _als_utc(eintrag.seit)
    bis = _als_utc(eintrag.bis)
    if seit is not None and wann < seit:
        return False
    # > und nicht >=: bis ist der LETZTE gueltige Augenblick. Mit >= waere eine
    # Mitgliedschaft, die genau jetzt endet, schon vorbei - und bei einer Eingabe auf
    # den Tag genau waere der bezahlte letzte Tag verloren.
    if bis is not None and wann > bis:
        return False
    return True


def pruefe(zuschlag_name: str, zahl: Any, *, seit: datetime | None,
           bis: datetime | None) -> tuple[str, int]:
    """Was eine neue Mitgliedschaft erfuellen muss. Wirft mit einem deutschen Satz.

    Die ZAHL muss ueber 0 liegen, und das ist kein Formalismus: ``Rangzahl.mitZuschlag``
    rechnet mit ``Math.max(zuschlag, 0)``. Eine 0 oder eine negative Zahl wuerde also
    gespeichert, das Recht wuerde vergeben, und es taete nichts - "ein Tippfehler, kein
    Entzug" steht dazu in RangzahlTest. Eine Mitgliedschaft, die stumm nichts bewirkt, ist
    schlimmer als eine abgewiesene Eingabe.
    """
    gueltig = zuschlaege()
    name = str(zuschlag_name or "").strip()
    if name not in gueltig:
        raise MitgliedFehler(
            "'" + (name or "(leer)") + "' ist kein Zuschlag, den das Plugin liest. Es "
            "gibt: " + ", ".join(sorted(gueltig)) + ".")
    try:
        zahl_wert = int(str(zahl).strip())
    except (TypeError, ValueError) as fehler:
        raise MitgliedFehler("Die Zahl des Zuschlags muss eine ganze Zahl sein.") from fehler
    if zahl_wert < 1:
        raise MitgliedFehler(
            "Die Zahl des Zuschlags muss ueber 0 liegen. Das Plugin rechnet mit "
            "Math.max(zahl, 0): Eine 0 oder eine negative Zahl wuerde das Recht "
            "vergeben und nichts bewirken.")
    if seit is not None and bis is not None and _utc(bis) < _utc(seit):
        raise MitgliedFehler("'Bis' liegt vor 'seit' - so herum gibt es keinen Zeitraum.")
    return name, zahl_wert


def lege_an(db: Session, *, server_id: int, spieler_kennung: str, spieler_name: str,
            zuschlag_name: str, zuschlag_zahl: Any, seit: datetime | None = None,
            bis: datetime | None = None, zahlung_herkunft: str = HERKUNFT_VON_HAND,
            zahlung_beleg: str = "", grund: str = "",
            angelegt_von_user_id: int | None = None) -> FreimarkenMitgliedschaft:
    """Eine Mitgliedschaft eintragen. Prueft zuerst, schreibt danach."""
    kennung = str(spieler_kennung or "").strip().lower()
    if not kennung:
        raise MitgliedFehler(
            "Ohne die Kennung des Spielers geht es nicht - sie ist der Schluessel, unter "
            "dem das Plugin ihn fuehrt. Der Name allein genuegt nicht: Er aendert sich "
            "bei einer Umbenennung.")

    name, zahl = pruefe(zuschlag_name, zuschlag_zahl, seit=seit, bis=bis)

    eintrag = FreimarkenMitgliedschaft(
        server_id=int(server_id),
        spieler_kennung=kennung,
        spieler_name=str(spieler_name or "")[:32],
        zuschlag_name=name,
        zuschlag_zahl=zahl,
        seit=(seit or _jetzt()),
        bis=bis,
        zahlung_herkunft=(str(zahlung_herkunft or "").strip() or HERKUNFT_VON_HAND)[:64],
        zahlung_beleg=(str(zahlung_beleg or "").strip()[:128] or None),
        grund=str(grund or "").strip()[:256],
        angelegt_von_user_id=angelegt_von_user_id,
    )
    db.add(eintrag)
    db.commit()
    db.refresh(eintrag)
    return eintrag


def beende(db: Session, *, server_id: int, eintrag_id: int,
           bis: datetime | None = None) -> FreimarkenMitgliedschaft:
    """Eine Mitgliedschaft beenden - mit Datum, nicht durch Loeschen.

    GELOESCHT WIRD NICHT: Die Zeile ist der Beleg dafuer, dass jemand bezahlt hat. Wer sie
    entfernt, kann in drei Monaten nicht mehr beantworten, warum dieser Spieler damals
    drei Parzellen mehr hatte.

    ``server_id`` steht MIT in der Bedingung und nicht nur die Nummer: Eine
    AUTO_INCREMENT-Nummer wird nach einem Neustart wieder vergeben, und ein Admin, der
    nur einen Server sehen darf, soll ueber eine geratene Nummer nicht die Zeile eines
    anderen Servers beenden.
    """
    eintrag = db.scalars(select(FreimarkenMitgliedschaft).where(
        FreimarkenMitgliedschaft.id == int(eintrag_id),
        FreimarkenMitgliedschaft.server_id == int(server_id))).first()
    if eintrag is None:
        raise MitgliedFehler("Diese Mitgliedschaft gibt es an diesem Server nicht.")
    if not eintrag.spieler_kennung:
        # [44m-n Nacharbeit] Nach der Aufbewahrung geleert (shop_takt_service.
        # _leere_alte_mitgliedszeilen): laengst zu Ende, und ohne Kennung setzt das Plugin
        # nichts. Das Ende bleibt, wie es war.
        raise MitgliedFehler("Diese Zeile ist nach der Aufbewahrungsfrist geleert und "
                             "laengst zu Ende - nichts geaendert.")
    eintrag.bis = bis or _jetzt()
    db.commit()
    db.refresh(eintrag)
    return eintrag


def liste(db: Session, server_id: int, *, nur_laufende: bool = False,
          grenze: int = 500) -> list[dict[str, Any]]:
    """Die Mitgliedschaften dieses Servers, neueste zuerst.

    ``order_by(id.desc())`` und nicht nach ``seit``: Zwei am selben Tag eingetragene
    Zeilen kaemen sonst in beliebiger Reihenfolge, und die Nummer ist das einzige, was
    innerhalb eines Servers eindeutig und aufsteigend ist.
    """
    eintraege = list(db.scalars(select(FreimarkenMitgliedschaft).where(
        FreimarkenMitgliedschaft.server_id == int(server_id)).order_by(
        FreimarkenMitgliedschaft.id.desc()).limit(grenze)))

    raus: list[dict[str, Any]] = []
    for eintrag in eintraege:
        gilt = laeuft(eintrag)
        if nur_laufende and not gilt:
            continue
        raus.append({
            "id": eintrag.id,
            "kennung": eintrag.spieler_kennung,
            "name": eintrag.spieler_name or eintrag.spieler_kennung[:8],
            "zuschlag": eintrag.zuschlag_name,
            "zahl": eintrag.zuschlag_zahl,
            "recht": rechtename(eintrag.zuschlag_name, eintrag.zuschlag_zahl),
            "seit": _als_utc(eintrag.seit),
            "bis": _als_utc(eintrag.bis),
            "laeuft": gilt,
            "herkunft": eintrag.zahlung_herkunft,
            "beleg": eintrag.zahlung_beleg or "",
            "grund": eintrag.grund or "",
            # Eine Zeile des Shop-Takts: Ihr Recht setzt der Takt unter der Bestellnummer,
            # "an Server senden" gaebe einen zweiten Beleg HAND-<id> [P21].
            "aus_shop": eintrag.zahlung_herkunft == HERKUNFT_SHOP,
        })
    return raus


def beleg_fuer(eintrag: dict[str, Any]) -> str:
    """Der Beleg, unter dem eine Zeile der Liste beim Plugin steht.

    Eine Shop-Zeile traegt die Bestellnummer, eine Handzeile ``HAND-<id>``.
    """
    beleg = str(eintrag.get("beleg") or "")
    if eintrag.get("herkunft") == HERKUNFT_SHOP and MUSTER_BELEG.match(beleg):
        return beleg
    return "HAND-" + str(eintrag["id"])


# Die Herkunft der Zeilen, die der Shop-Takt anlegt (shop_takt_service.HERKUNFT).
HERKUNFT_SHOP = "PayPal (Shop)"


def rechtezeilen(db: Session, server_id: int) -> list[dict[str, Any]]:
    """Welches Recht welcher Spieler haben muesste - zum Abgleich mit dem Server.

    NUR DIE HOECHSTE ZAHL je Spieler und Zuschlag: ``Rangzahl.hoechsteAus`` nimmt die
    groesste Zahl, die ein Recht dieser Vorsilbe hergibt, und addiert sie EINMAL. Zwei
    laufende Mitgliedschaften auf denselben Zuschlag geben also nicht die Summe, sondern
    die groessere - wer hier beide Zeilen auflistete, verspraeche einen Zuschlag, den das
    Plugin nicht gibt.
    """
    hoechste: dict[tuple[str, str], dict[str, Any]] = {}
    for eintrag in liste(db, server_id, nur_laufende=True, grenze=5000):
        schluessel = (eintrag["kennung"], eintrag["zuschlag"])
        vorhanden = hoechste.get(schluessel)
        if vorhanden is None or eintrag["zahl"] > vorhanden["zahl"]:
            hoechste[schluessel] = eintrag

    raus = []
    for eintrag in sorted(hoechste.values(),
                          key=lambda e: (e["name"].lower(), e["zuschlag"])):
        # Die Zeile, die der Manager sendet - zum Nachlesen, nicht zum Kopieren.
        try:
            befehl = mitgliedsbefehl(beleg_fuer(eintrag), eintrag["kennung"],
                                     eintrag["recht"], eintrag["bis"])
        except MitgliedFehler as problem:
            befehl = "nicht sendbar: " + str(problem)
        raus.append({
            "kennung": eintrag["kennung"],
            "name": eintrag["name"],
            "recht": eintrag["recht"],
            "zuschlag": eintrag["zuschlag"],
            "zahl": eintrag["zahl"],
            "bis": eintrag["bis"],
            "befehl": befehl,
            "dauer": dauer_text(eintrag["bis"]),
        })
    return raus


def dauer_text(bis: datetime | None, *, stichtag: datetime | None = None) -> str | None:
    """Die Restdauer bis ``bis`` als kurzer Text (``30d``, ``12h``, ``45m``) - oder ``None``.

    ``None`` heisst "unbefristet". AUFGERUNDET nach OBEN: Wer bis zum 31. bezahlt hat, ist
    am 31. noch Mitglied (``laeuft`` vergleicht mit ``>``). Eine abgelaufene gibt ``"0s"``
    und nie ``None`` - das waere das Gegenteil.
    """
    if bis is None:
        return None
    rest = _utc(bis) - (stichtag or _jetzt())
    sekunden = rest.total_seconds()
    if sekunden <= 0:
        return "0s"
    minuten = int(-(-sekunden // 60))
    if minuten % (60 * 24) == 0:
        return str(minuten // (60 * 24)) + "d"
    if minuten % 60 == 0:
        return str(minuten // 60) + "h"
    return str(minuten) + "m"


# ----------------------------------------------------------- Der Weg zum Plugin

def stufenknoten(stufe: str) -> str:
    """Der Knoten einer Mitgliedsstufe - ``freimarken.mitgliedsstufe.<stufe>``."""
    return VORSILBE_STUFE + str(stufe)


def epoch(bis: datetime | None) -> int:
    """Das Ende als Epochsekunden, wie der Konsolenzweig es nimmt - die EINE Umrechnung.

    Abgeschnitten auf ganze Sekunden: Das Plugin speichert ganze Sekunden, und der
    Vergleich mit seinem Beleg (``passt``) geht ueber dieselbe Funktion. ``None`` heisst
    unbefristet und wird ``BIS_UNBEFRISTET``.
    """
    if bis is None:
        return BIS_UNBEFRISTET
    return max(0, min(int(_utc(bis).timestamp()), BIS_UNBEFRISTET))


def mitgliedsbefehl(beleg: str, spieler: str, knoten: str, bis: datetime | None) -> str:
    """Die Konsolenzeile, die dieses Recht beim Plugin auf GENAU ``bis`` setzt. Wirft.

    Nur aus geprueften Teilen: Beleg, Kennung und Knoten haben die Form, die der
    Konsolenzweig annimmt. Ein ``bis`` in der Vergangenheit beendet das Recht.
    """
    beleg = str(beleg or "")
    spieler = str(spieler or "").lower()
    knoten = str(knoten or "")
    if not MUSTER_BELEG.match(beleg):
        raise MitgliedFehler("Der Beleg '" + beleg[:30] + "' hat nicht die Form, die das "
                             "Plugin annimmt (A-Z, 0-9, Bindestrich, hoechstens 24).")
    if not MUSTER_UUID.match(spieler):
        raise MitgliedFehler("Die Kennung ist keine UUID mit Strichen - das Plugin setzt "
                             "Mitgliedsrechte nur auf eine volle Kennung.")
    if not MUSTER_KNOTEN.match(knoten):
        raise MitgliedFehler("Der Knoten '" + knoten[:60] + "' hat nicht die Form, die das "
                             "Plugin annimmt.")
    return MITGLIED_SETZE.format(beleg=beleg, spieler=spieler, knoten=knoten,
                                 bis=epoch(bis))


def ist_mitgliedszeile(befehl: str, beleg: str, spieler: str, knoten: str) -> bool:
    """Die Zeile genau in der Form 'freimarken mitglied setze <beleg> <uuid> <knoten> <bis>'."""
    teile = str(befehl or "").split(" ")
    return (len(teile) == 7 and teile[:3] == ["freimarken", "mitglied", "setze"]
            and teile[3] == beleg and MUSTER_BELEG.match(beleg) is not None
            and teile[4] == str(spieler or "").lower()
            and MUSTER_UUID.match(teile[4]) is not None
            and teile[5] == knoten and MUSTER_KNOTEN.match(knoten) is not None
            and re.fullmatch(r"0|[1-9][0-9]{0,11}", teile[6]) is not None
            and int(teile[6]) <= BIS_UNBEFRISTET)


def beleg_beim_plugin(server, beleg: str, knoten: str) -> dict[str, Any] | None:
    """Der Beleg des Plugins zu (beleg, knoten) aus ``mitgliedsbelege`` - oder ``None``.

    Wirft ``FreimarkenDbFehler``, wenn die Datenbank des Plugins nicht antwortet.
    """
    from app.services import freimarken_db_service as fdb

    zeilen = fdb.frage(server, "SELECT beleg, knoten, spieler, bis, am FROM mitgliedsbelege "
                               "WHERE beleg = :beleg AND knoten = :knoten",
                       {"beleg": beleg, "knoten": knoten}, grenze=1)
    return zeilen[0] if zeilen else None


def passt(vorhanden: dict[str, Any], spieler: str, bis: datetime | None) -> bool:
    """Traegt der Beleg des Plugins genau diesen Spieler und dieses Ende (in Sekunden)?"""
    from app.services import spielerseite_db_service as sdb

    if str(vorhanden.get("spieler") or "").lower() != str(spieler or "").lower():
        return False
    da = sdb.als_zeit(vorhanden.get("bis"))
    return da is not None and epoch(da) == epoch(bis)


def soll_ende(db: Session, server_id: int, spieler: str, knoten: str, *,
              ohne_beleg: str | None = None, ohne_eintrag: int | None = None,
              stichtag: datetime | None = None) -> tuple[bool, datetime | None]:
    """Bis wann dieses Recht gelten muss - ueber ALLE Quellen. ``(gedeckt, bis)``.

    DIE EINE RECHNUNG fuer Handeintrag, Beenden und Ruecknahme: Das Plugin setzt genau
    das gesendete Ende, ohne Maximum. Wer nur das Ende SEINER Zeile sendete, kuerzte ein
    bezahltes Recht aus dem Shop.

    Quellen: laufende Mitgliedschaften des Managers (fuer ``freimarken.extra.*``, auch
    von Hand) und die Plaene der Shop-Bestellungen (``rechte_bis``, jeder Knoten, also
    auch Welt und Stufe), die nicht storniert und nicht zurueckgenommen sind.
    ``ohne_beleg`` / ``ohne_eintrag`` nehmen eine Quelle heraus (Ruecknahme, Beenden).

    ``gedeckt`` False: keine Quelle laeuft mehr - das Recht gehoert beendet. ``bis`` None
    bei ``gedeckt`` True heisst unbefristet.
    """
    from app.models.shop_bestellung import ShopBestellung
    from app.services import spielerseite_db_service as sdb

    wann = stichtag or _jetzt()
    kennung = str(spieler or "").lower()
    gedeckt = False
    spaetestes: datetime | None = None
    unbefristet = False

    teile = knoten[len(VORSILBE):].rsplit(".", 1) if knoten.startswith(VORSILBE) else []
    if len(teile) == 2 and teile[1].isdigit():
        for eintrag in db.scalars(select(FreimarkenMitgliedschaft).where(
                FreimarkenMitgliedschaft.server_id == int(server_id),
                FreimarkenMitgliedschaft.spieler_kennung == kennung,
                FreimarkenMitgliedschaft.zuschlag_name == teile[0],
                FreimarkenMitgliedschaft.zuschlag_zahl == int(teile[1]))):
            if ohne_eintrag is not None and eintrag.id == int(ohne_eintrag):
                continue
            if ohne_beleg and (eintrag.zahlung_beleg or "") == ohne_beleg:
                continue
            if not laeuft(eintrag, stichtag=wann):
                continue
            gedeckt = True
            if eintrag.bis is None:
                unbefristet = True
            elif spaetestes is None or _utc(eintrag.bis) > spaetestes:
                spaetestes = _utc(eintrag.bis)

    for bestellung in db.scalars(select(ShopBestellung).where(
            ShopBestellung.empfaenger == kennung,
            ShopBestellung.art == "mitgliedschaft",
            ShopBestellung.storniert_am.is_(None),
            ShopBestellung.rechte_bis.is_not(None))):
        if ohne_beleg and bestellung.nummer == ohne_beleg:
            continue
        if bestellung.zurueckgenommen_am is not None:
            continue
        if bestellung.server_id is not None and bestellung.server_id != int(server_id):
            continue
        try:
            plan = json.loads(bestellung.rechte_bis or "{}")
        except ValueError:
            continue
        ende = sdb.als_zeit(plan.get(knoten)) if isinstance(plan, dict) else None
        if ende is None or ende <= wann:
            continue
        gedeckt = True
        if spaetestes is None or ende > spaetestes:
            spaetestes = ende

    if not gedeckt:
        return False, None
    return True, (None if unbefristet else spaetestes)


def setze_beim_plugin(db: Session, server, *, beleg: str, spieler: str, knoten: str,
                      bis: datetime | None, user_id: int | None) -> str:
    """Eine Zeile senden und am Beleg des Plugins pruefen. Der Satz fuer die Seite. Wirft.

    Steht der Beleg schon da und passt, geht nichts hinaus. Steht er ANDERS da, wird
    nichts gesendet (das Plugin aenderte ohnehin nichts). Gesendet wird mit dem Recht
    des Nutzers - ``freimarken mitglied`` ist Sache des Super-Admins.
    """
    from app.services import audit_service, freimarken_db_service as fdb
    from app.services import freimarken_service, process_service

    befehl = mitgliedsbefehl(beleg, spieler, knoten, bis)
    try:
        vorhanden = beleg_beim_plugin(server, beleg, knoten)
    except fdb.FreimarkenDbFehler as problem:
        raise MitgliedFehler("Die Datenbank des Plugins antwortet nicht - nichts gesendet: "
                             + str(problem)) from problem
    if vorhanden is not None:
        if passt(vorhanden, spieler, bis):
            return knoten + ": stand beim Plugin schon so da."
        raise MitgliedFehler(
            "Beim Plugin steht der Beleg " + beleg + " fuer " + knoten + " mit anderem "
            "Spieler oder Ende - nichts gesendet. Bitte von Hand pruefen.")
    if not process_service.is_running(server.id):
        raise MitgliedFehler("Der Server " + server.name + " laeuft nicht - nichts "
                             "gesendet. Sobald er laeuft, erneut senden.")
    ok, meldung = process_service.send_console_command(db, server, befehl, user_id,
                                                       system_fallback=False)
    if not ok:
        raise MitgliedFehler("Nicht gesendet: " + str(meldung))
    audit_service.log_action(
        db, action=freimarken_service.AKTION_MITGLIED, user_id=user_id, server_id=server.id,
        details=(befehl + freimarken_service.TRENNER_GRUND + "Beleg " + beleg
                 + " | gesendet: ja"))
    for pause in (0.0,) + tuple(WARTEN_AUF_BELEG):
        if pause:
            time.sleep(pause)
        try:
            vorhanden = beleg_beim_plugin(server, beleg, knoten)
        except fdb.FreimarkenDbFehler:
            vorhanden = None
        if vorhanden is not None:
            break
    if vorhanden is None:
        return (knoten + ": gesendet, aber noch kein Beleg beim Plugin - der Ausgang steht "
                "in der Serverkonsole hinter 'Mitglied " + beleg + "'.")
    if not passt(vorhanden, spieler, bis):
        raise MitgliedFehler("Gesendet, aber beim Plugin steht der Beleg " + beleg
                             + " mit anderem Inhalt - bitte von Hand pruefen.")
    return knoten + ": beim Plugin gesetzt."


def sende_eintrag(db: Session, server, eintrag_id: int, *,
                  user_id: int | None) -> str:
    """Eine Zeile der Mitgliederliste beim Plugin wirksam machen. Der Satz. Wirft.

    Laeuft sie: Beleg ``HAND-<id>`` mit dem Ende aus ``soll_ende`` (also nie kuerzer als
    eine andere Quelle desselben Knotens). Ist sie beendet: Beleg ``HAND-<id>-E`` mit dem
    Ende der uebrigen Quellen - oder, wenn keine mehr laeuft, mit ihrem eigenen
    gespeicherten Ende (dasselbe bei jeder Wiederholung).
    """
    from app.services import shop_service as shop

    # UNTER DEM SCHLOSS, das auch der Shop-Takt beim Senden und die Ruecknahme halten
    # (Prueferbefund P21): Sonst rechnete der Takt sein Ziel, das Beenden saendete
    # HAND-x-E, und danach ueberschriebe die Zeile des Takts das Ende wieder. Der Commit
    # leert die Identitaetstabelle - gelesen wird frisch.
    with shop.SCHLOSS_VERTRAG:
        db.commit()
        eintrag = db.scalars(select(FreimarkenMitgliedschaft).where(
            FreimarkenMitgliedschaft.id == int(eintrag_id),
            FreimarkenMitgliedschaft.server_id == int(server.id))).first()
        if eintrag is None:
            raise MitgliedFehler("Diese Mitgliedschaft gibt es an diesem Server nicht.")
        knoten = rechtename(eintrag.zuschlag_name, eintrag.zuschlag_zahl)
        if laeuft(eintrag):
            _, bis = soll_ende(db, server.id, eintrag.spieler_kennung, knoten)
            beleg = "HAND-" + str(eintrag.id)
        else:
            ohne = (eintrag.zahlung_beleg if eintrag.zahlung_herkunft == HERKUNFT_SHOP
                    else None)
            gedeckt, bis = soll_ende(db, server.id, eintrag.spieler_kennung, knoten,
                                     ohne_eintrag=eintrag.id, ohne_beleg=ohne)
            if not gedeckt:
                bis = _als_utc(eintrag.bis)
            beleg = "HAND-" + str(eintrag.id) + "-E"
        return setze_beim_plugin(db, server, beleg=beleg, spieler=eintrag.spieler_kennung,
                                 knoten=knoten, bis=bis, user_id=user_id)


def laeuft_bald_ab(db: Session, server_id: int, *, in_tagen: int = 7,
                   stichtag: datetime | None = None) -> list[dict[str, Any]]:
    """Welche laufende Mitgliedschaft in den naechsten Tagen endet.

    Damit eine Verlaengerung ANGESPROCHEN werden kann, bevor der Zuschlag weg ist.
    Ohne diese Liste erfaehrt der Betreiber vom Ablauf erst, wenn der Spieler sich
    beschwert - und das ist die Enttaeuschung, gegen die Plan 8.5 geschrieben ist.

    Unbefristete Mitgliedschaften stehen NICHT darin: Sie laufen nicht ab.
    """
    wann = stichtag or _jetzt()
    grenze = wann + timedelta(days=max(int(in_tagen), 0))
    raus = []
    for eintrag in liste(db, server_id, nur_laufende=True, grenze=5000):
        if eintrag["bis"] is None or _utc(eintrag["bis"]) > grenze:
            continue
        rest = _utc(eintrag["bis"]) - wann
        raus.append(dict(eintrag, tage_rest=max(rest.days, 0),
                         dauer=dauer_text(eintrag["bis"], stichtag=wann)))
    return sorted(raus, key=lambda e: e["bis"])


# ------------------------------------------------- Abgleich Soll gegen Ist [P21]

ABGLEICH_FEHLT = "fehlt beim Plugin"
ABGLEICH_ENDE = "anderes Ende"
ABGLEICH_OHNE_QUELLE = "beim Plugin ohne Quelle"


def abgleich(db: Session, server, *, stichtag: datetime | None = None) -> dict[str, Any]:
    """Soll (Manager, ``soll_ende``) gegen Ist (``mitgliedsrechte`` des Plugins) - nur Anzeige.

    Die Paare (Spieler, Knoten) kommen aus BEIDEN Seiten: laufende Mitgliedszeilen und
    Shop-Plaene (nicht storniert, nicht zurueckgenommen, dieser Server oder keiner) und
    jede Zeile des Plugins. Je Paar die EINE Rechnung ``soll_ende``. Abweichend ist:
    Soll laeuft, Ist fehlt oder ist vorbei; beide laufen mit anderem Ende (Sekunden);
    Ist laeuft ohne Quelle im Manager. Wirft ``FreimarkenDbFehler``, wenn das Plugin
    nicht antwortet.
    """
    from app.models.shop_bestellung import ShopBestellung
    from app.services import freimarken_db_service as fdb
    from app.services import spielerseite_db_service as sdb

    wann = stichtag or _jetzt()
    ist: dict[tuple[str, str], datetime | None] = {}
    for zeile in fdb.frage(server, "SELECT spieler, knoten, bis FROM mitgliedsrechte",
                           grenze=5000):
        ist[(str(zeile.get("spieler") or "").lower(), str(zeile.get("knoten") or ""))] = \
            sdb.als_zeit(zeile.get("bis"))

    namen: dict[str, str] = {}
    paare: set[tuple[str, str]] = set(ist)
    for eintrag in liste(db, server.id, nur_laufende=True, grenze=5000):
        paare.add((eintrag["kennung"].lower(), eintrag["recht"]))
        namen.setdefault(eintrag["kennung"].lower(), eintrag["name"])
    for bestellung in db.scalars(select(ShopBestellung).where(
            ShopBestellung.art == "mitgliedschaft",
            ShopBestellung.storniert_am.is_(None),
            ShopBestellung.zurueckgenommen_am.is_(None),
            ShopBestellung.rechte_bis.is_not(None))):
        if bestellung.server_id is not None and bestellung.server_id != int(server.id):
            continue
        try:
            plan = json.loads(bestellung.rechte_bis or "{}")
        except ValueError:
            continue
        kennung = str(bestellung.empfaenger or "").lower()
        for knoten, ende in (plan.items() if isinstance(plan, dict) else []):
            zeit = sdb.als_zeit(ende)
            if zeit is not None and zeit > wann:
                paare.add((kennung, str(knoten)))
                if bestellung.empfaenger_name:
                    namen.setdefault(kennung, bestellung.empfaenger_name)

    zeilen = []
    passend = 0
    for kennung, knoten in sorted(paare):
        gedeckt, soll = soll_ende(db, server.id, kennung, knoten, stichtag=wann)
        da = ist.get((kennung, knoten))
        laeuft_da = da is not None and _utc(da) > wann
        if gedeckt and not laeuft_da:
            befund = ABGLEICH_FEHLT
        elif gedeckt and epoch(da) != epoch(soll):
            befund = ABGLEICH_ENDE
        elif not gedeckt and laeuft_da:
            befund = ABGLEICH_OHNE_QUELLE
        else:
            if gedeckt:
                passend += 1
            continue
        zeilen.append({"kennung": kennung, "name": namen.get(kennung, kennung[:8]),
                       "knoten": knoten, "soll": soll if gedeckt else None,
                       "soll_laeuft": gedeckt, "ist": da if laeuft_da else None,
                       "befund": befund})
    return {"zeilen": zeilen, "passend": passend}
