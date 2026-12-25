"""Welches Ereignis meldet der Manager auf welchem Weg - Mail, Handy (ntfy), beides, keiner.

Eingestellt unter Einstellungen -> Meldungen. ``meldung_service.melde`` fragt hier nach, wenn
der Aufrufer sein Ereignis nennt. In die Texte gehoeren nur Servername und Ereignis: ntfy ist
ein fremder Dienst.
"""
from __future__ import annotations

import logging
from dataclasses import dataclass

from sqlalchemy import select
from sqlalchemy.orm import Session

from app.models.app_setting import AppSetting

LOG = logging.getLogger("benachrichtigung")
PRAEFIX = "meldung."
WEGE = ("mail", "handy")


@dataclass(frozen=True)
class Ereignis:
    name: str
    satz: str
    vorgabe: bool
    # Frueherer Schalter unter "Start und Wartung": Seine Wahl gilt weiter, bis hier eine steht.
    frueher: str = ""


EREIGNISSE: dict[str, Ereignis] = {
    "absturz": Ereignis("Server abgestürzt", "Ein Server ist von selbst ausgegangen.", True,
                        "betrieb.meldung_absturz"),
    "start": Ereignis("Server gestartet", "Ein Server ist fertig hochgefahren.", False,
                      "betrieb.meldung_start"),
    "stopp": Ereignis("Server gestoppt", "Ein Server wurde beendet.", False,
                      "betrieb.meldung_stopp"),
    "lag": Ereignis("Server ruckelt", "Die TPS liegen länger unter der eingestellten Schwelle "
                    "(nur Paper, Purpur und Spigot).", False),
    "backup_fehler": Ereignis("Backup fehlgeschlagen", "Von Hand gestartet oder nach Zeitplan.",
                              True),
    "backup_fertig": Ereignis("Backup fertig", "Jedes gelungene Backup, auch nach Zeitplan.",
                              False),
    "bestellung": Ereignis("Shop", "Neue Bestellungen, Stornos, Widerrufe und Kündigungen.", True),
    "betrieb": Ereignis("Freimarken-Betrieb", "Bundesprojekt am Ziel, Karte oder Spielerseite "
                        "nicht eingerichtet.", True),
}


def _lies(db: Session, schluessel: str) -> str | None:
    return db.scalar(select(AppSetting.value).where(AppSetting.key == schluessel))


def an(db: Session, ereignis: str, weg: str) -> bool:
    eintrag = EREIGNISSE[ereignis]
    wert = _lies(db, PRAEFIX + ereignis + "." + weg)
    if wert is None and eintrag.frueher:
        wert = _lies(db, eintrag.frueher)
    return eintrag.vorgabe if wert is None else wert.strip() == "1"


def wege(db: Session, ereignis: str) -> set[str]:
    return {weg for weg in WEGE if an(db, ereignis, weg)}


def tabelle(db: Session) -> list[dict[str, object]]:
    return [{"schluessel": k, "name": e.name, "satz": e.satz,
             "mail": an(db, k, "mail"), "handy": an(db, k, "handy")}
            for k, e in EREIGNISSE.items()]


def speichere(db: Session, angehakt: set[str]) -> None:
    """``angehakt``: Namen wie ``absturz.mail``. Was fehlt, ist aus."""
    for ereignis in EREIGNISSE:
        for weg in WEGE:
            schluessel = PRAEFIX + ereignis + "." + weg
            zeile = db.scalar(select(AppSetting).where(AppSetting.key == schluessel))
            if zeile is None:
                zeile = AppSetting(key=schluessel)
                db.add(zeile)
            zeile.value = "1" if ereignis + "." + weg in angehakt else "0"
    db.commit()


def melde_ereignis(db: Session, ereignis: str, titel: str, text: str) -> bool:
    """Im Hintergrund melden, wenn ein Weg an ist. Wirft nie - daran haengt nur eine Nachricht."""
    try:
        if not wege(db, ereignis):
            return False
        from app.services import betrieb_service

        betrieb_service._starte_meldefaden(titel, text, ereignis)
        return True
    except Exception:  # noqa: BLE001
        LOG.warning("Meldung %s nicht angestossen", ereignis, exc_info=True)
        return False
