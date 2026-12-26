"""Die Mails zum Konto der Spielerseite: Auftraege der Seite alle paar Sekunden senden.

Die Seite hat kein Postfach und kennt sein Kennwort nicht. Sie schreibt in ``mail_auftraege``
nur Art, Adresse und Code; den Text baut der Manager aus ``app/assets/seiten_mails.yml``. Eine
Art, die dort nicht steht, wird nie gesendet - wer die Seite uebernimmt, kann also keine
eigenen Texte verschicken.

EIN AUFTRAG GEHT HOECHSTENS EINMAL HINAUS: Vor dem Senden steht 'laeuft' in ``mail_stand``.
Bricht der Manager dabei ab, bleibt es stehen, und der Auftrag laeuft ab - der Spieler fordert
dann einen neuen Code an. Ein doppelter Code waere harmlos, eine Mail je Takt nicht.
Scheitert das Senden eines Codes, folgen bis zu ``VERSUCHE`` im Abstand ``PAUSE``, dann
'gescheitert' - das zeigt die Seite auf der Code-Eingabe. Eine Nachricht OHNE Code (Passwort
geaendert, Verknuepfung weg) ist eine Warnung: Sie wird mit wachsender Pause bis zu ihrem Ende
versucht. Lehnt das Postfach die Adresse endgueltig ab, ist sofort Schluss.

NACH ``gueltig_bis`` WIRD NICHTS MEHR GESENDET, und je Stunde hoechstens ``JE_STUNDE`` Mails:
Dahinter steht dasselbe Postfach, ueber das die Mails des Shops gehen. ``NUR_GERAET`` davon
sind Codes fuer ein neues Geraet vorbehalten, und die gehen vor: Sie setzen das richtige
Passwort voraus - ein Schwall erfundener Registrierungen haelt so niemanden vom Anmelden ab.

OHNE POSTFACH ODER OHNE SPIELERSEITE tut der Takt nichts. Eine Stoerung steht EINMAL im
Protokoll, nicht alle fuenf Sekunden.
"""
from __future__ import annotations

import logging
import re
from collections import deque
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Any

import yaml
from sqlalchemy.orm import Session

from app.services import spielerseite_db_service as sdb

log = logging.getLogger("seitenmail")

JOB_ID = "seitenmail_takt"
TAKT_SEKUNDEN = 5
JE_LAUF = 10
JE_STUNDE = 150
NUR_GERAET = 30
VERSUCHE = 3
PAUSE = timedelta(seconds=20)
PAUSE_HOECHSTENS = timedelta(hours=1)
STAND_AUFBEWAHREN = timedelta(days=2)
AUFRAEUMEN_ALLE = timedelta(hours=1)

PFAD_TEXTE = Path(__file__).resolve().parents[1] / "assets" / "seiten_mails.yml"
MIT_CODE = frozenset({"registrieren", "geraet", "kennwort", "gast"})
_CODE = re.compile(r"[0-9]{6}")

SQL_OFFENE = (
    "SELECT a.auftrag, a.art, a.mail, a.code, a.angelegt_am, a.gueltig_bis, s.zustand, "
    "s.versuche FROM mail_auftraege a "
    "LEFT JOIN mail_stand s ON s.auftrag = a.auftrag "
    "WHERE a.gueltig_bis >= :jetzt AND (s.zustand IS NULL OR (s.zustand = 'wartet' "
    "AND s.wieder_am <= :jetzt)) "
    "ORDER BY CASE WHEN a.art = 'geraet' THEN 0 ELSE 1 END, a.angelegt_am LIMIT :grenze")
SQL_ANFANGEN = ("INSERT INTO mail_stand (auftrag, zustand, versuche, geaendert_am) "
                "VALUES (:auftrag, 'laeuft', 1, :jetzt)")
SQL_WIEDER = ("UPDATE mail_stand SET zustand = 'laeuft', versuche = versuche + 1, "
              "geaendert_am = :jetzt WHERE auftrag = :auftrag AND zustand = 'wartet'")
SQL_ERGEBNIS = ("UPDATE mail_stand SET zustand = :zustand, wieder_am = :wieder, "
                "geaendert_am = :jetzt "
                "WHERE auftrag = :auftrag")
SQL_ALTE_LOESCHEN = "DELETE FROM mail_stand WHERE geaendert_am < :grenze"

# Zeitpunkte der gesendeten Mails der letzten Stunde, die letzte Stoerung und das letzte
# Aufraeumen - nur im Speicher.
_GESENDET: deque[datetime] = deque()
_STAND: dict[str, Any] = {"stoerung": "", "aufgeraeumt": None}


def zuruecksetzen() -> None:
    _GESENDET.clear()
    _STAND.update(stoerung="", aufgeraeumt=None)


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


def _jetzt() -> datetime:
    return datetime.now(timezone.utc)


def _melde_stoerung(satz: str) -> None:
    """Eine neue Stoerung einmal ins Protokoll - und einmal, dass sie vorbei ist."""
    if satz == _STAND["stoerung"]:
        return
    if satz:
        log.warning("Kontomails: %s", satz)
    else:
        log.info("Kontomails: wieder in Ordnung")
    _STAND["stoerung"] = satz


def texte() -> dict[str, Any]:
    return yaml.safe_load(PFAD_TEXTE.read_text(encoding="utf-8"))


def baue(art: str, code: str, minuten: int,
         einstellungen: dict[str, Any]) -> tuple[str, str, str] | None:
    """(Betreff, Text, Ueberschrift) - oder None fuer eine Art, die es nicht gibt, oder einen Code, der
    keiner ist."""
    from app.services import shop_service as shop

    alle = texte()
    vorlage = (alle.get("arten") or {}).get(art)
    if not vorlage or (art in MIT_CODE and not _CODE.fullmatch(code or "")):
        return None
    werte = {"code": code, "minuten": minuten,
             **{s: str(einstellungen.get(s) or "").strip()
                for s in ("betreiber_name", "betreiber_anschrift", "betreiber_mail")}}
    return (shop.setze_ein(vorlage["betreff"], werte),
            shop.setze_ein(vorlage["text"] + alle["fuss"], werte), str(vorlage["titel"]))


def takt() -> dict[str, Any]:
    """Ein Lauf. Gibt einen Bericht zurueck (fuer Proben), wirft nie."""
    from app.db.session import SessionLocal
    from app.services import meldung_service

    bericht: dict[str, Any] = {"gesendet": 0, "gescheitert": 0, "stoerung": ""}
    try:
        if not sdb.pfad_zugang().is_file():
            return bericht
        with SessionLocal() as db:
            if not meldung_service.einstellungen(db)["postfach_eingerichtet"]:
                return bericht
            _sende_offene(db, bericht)
        _raeume_auf()
    except sdb.SpielerseiteDbFehler as fehler:
        bericht["stoerung"] = str(fehler)
    except Exception as fehler:  # noqa: BLE001 - der Planer darf nie sterben
        bericht["stoerung"] = "unerwartet (" + type(fehler).__name__ + ")"
    _melde_stoerung(bericht["stoerung"])
    return bericht


def _sende_offene(db: Session, bericht: dict[str, Any]) -> None:
    from app.services import meldung_service
    from app.services import shop_service as shop

    jetzt = _jetzt()
    while _GESENDET and _GESENDET[0] <= jetzt - timedelta(hours=1):
        _GESENDET.popleft()
    zeilen = sdb.lies(SQL_OFFENE, {"jetzt": sdb.fuer_datenbank(jetzt), "grenze": JE_LAUF},
                      grenze=JE_LAUF)
    if not zeilen:
        return
    einstellungen = shop.lies_shop_einstellungen() or {}
    for z in zeilen:
        if len(_GESENDET) >= (JE_STUNDE if z["art"] == "geraet" else JE_STUNDE - NUR_GERAET):
            bericht["stoerung"] = ("Grenze der Mails je Stunde erreicht (" + str(JE_STUNDE)
                                   + "), die übrigen warten.")
            return
        werte = {"auftrag": z["auftrag"], "jetzt": sdb.fuer_datenbank(_jetzt())}
        if z["zustand"] is None:
            sdb.schreibe(SQL_ANFANGEN, werte)
        elif not sdb.schreibe(SQL_WIEDER, werte):
            continue
        dauer = sdb.als_zeit(z["gueltig_bis"]) - sdb.als_zeit(z["angelegt_am"])
        minuten = max(1, round(dauer.total_seconds() / 60))
        mail = baue(str(z["art"]), str(z["code"] or ""), minuten, einstellungen)
        # Ohne Antwortadresse: Die des Betreibers steht am Ende der Mail (Spamfilter).
        ok, satz = (False, "unbekannte Art") if mail is None else meldung_service.sende_mail(
            db, str(z["mail"]), mail[0], mail[1], titel=mail[2],
            absender=meldung_service.ABSENDER_FREIMARKEN)
        _GESENDET.append(_jetzt())
        versuche = int(z["versuche"] or 0) + 1
        am_ende = (mail is None or satz == meldung_service.SATZ_EMPFAENGER_ABGELEHNT
                   or (z["art"] in MIT_CODE and versuche >= VERSUCHE))
        pause = PAUSE if z["art"] in MIT_CODE else min(PAUSE_HOECHSTENS,
                                                       PAUSE * 2 ** min(versuche - 1, 10))
        zustand = "gesendet" if ok else "gescheitert" if am_ende else "wartet"
        sdb.schreibe(SQL_ERGEBNIS, {"auftrag": z["auftrag"], "zustand": zustand,
                                    "wieder": (sdb.fuer_datenbank(_jetzt() + pause)
                                               if zustand == "wartet" else None),
                                    "jetzt": sdb.fuer_datenbank(_jetzt())})
        if ok:
            bericht["gesendet"] += 1
        else:
            bericht["gescheitert"] += 1
            bericht["stoerung"] = satz


def _raeume_auf() -> None:
    jetzt = _jetzt()
    zuletzt = _STAND["aufgeraeumt"]
    if zuletzt is not None and jetzt - zuletzt < AUFRAEUMEN_ALLE:
        return
    sdb.schreibe(SQL_ALTE_LOESCHEN, {"grenze": sdb.fuer_datenbank(jetzt - STAND_AUFBEWAHREN)})
    _STAND["aufgeraeumt"] = jetzt
