"""Der Melder der Bundesprojekte: sagt dem Betreiber, wenn ein Projekt sein Ziel erreicht hat.

Ein erreichtes Projekt wartet auf das Team: Es muss gebaut und im Spiel mit
``/bundesprojekt gebaut`` abgeschlossen werden. Darum meldet dieser Takt (alle 300 s) jedes
Projekt im Zustand ``erreicht`` GENAU EINMAL ueber ``meldung_service.melde`` (Mail und ntfy).

NUR LESEN am Plugin: Die Projekte kommen ueber ``freimarken_spieldaten_service.
bundesprojekte`` (nur SELECT). Was schon gemeldet ist, merkt sich der Manager selbst in
``app_settings`` (``bundesprojekte.gemeldet.<server_id>``, Werte ``<id>:<erreicht_am>``,
mit Komma getrennt) - nie in der Plugin-Datenbank, an der er nichts schreibt.

DER TEXT NENNT KEINEN SPIELER. Ein Projektname, der Stand und das Ziel stehen darin, und der
Name des Servers - die Meldung geht an ein Postfach und an einen ntfy-Kanal, und beides ist
kein Ort fuer Namen von Mitspielern.

GEMERKT WIRD NUR, WAS ANGEKOMMEN IST: Scheitert die Meldung (kein Weg eingerichtet, Postfach
gestoert), bleibt das Projekt ungemeldet und der naechste Takt versucht es noch einmal. Ein
Token, dessen Projekt nicht mehr ``erreicht`` ist, wird vergessen - ein Projekt geht nie
zurueck, die Liste waechst also nicht.
"""
from __future__ import annotations

import logging
from typing import Any

JOB_ID = "bundesprojekte_takt"
TAKT_SEKUNDEN = 300
EINSTELLUNG = "bundesprojekte.gemeldet"
TITEL = "Bundesprojekt erreicht"

log = logging.getLogger("bundesprojekte_takt")


def schluessel(server_id: int) -> str:
    return EINSTELLUNG + "." + str(server_id)


def marke(projekt: dict[str, Any]) -> str:
    """``<id>:<erreicht_am>`` - ein Projekt erreicht sein Ziel nur einmal."""
    am = projekt.get("erreicht_am")
    return str(projekt.get("id")) + ":" + (am.isoformat() if hasattr(am, "isoformat") else str(am))


def text(projekt: dict[str, Any], servername: str) -> str:
    """Der Meldetext - OHNE Spielernamen."""
    return ("Das Bundesprojekt \"" + str(projekt.get("name") or projekt.get("schluessel") or "")
            + "\" auf " + servername + " hat sein Ziel erreicht: "
            + str(projekt.get("stand")) + " von " + str(projekt.get("ziel")) + " Mark. "
            "Es kann gebaut werden; danach im Spiel /bundesprojekt gebaut.")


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


def takt() -> dict[str, Any]:
    """Ein Lauf ueber alle Freimarken-Server. Gibt einen Bericht zurueck, wirft nie."""
    from app.db.session import SessionLocal

    bericht: dict[str, Any] = {"gemeldet": 0, "fehler": []}
    try:
        with SessionLocal() as db:
            from app.services import shop_service

            for server in shop_service.freimarken_server(db):
                try:
                    _eine_runde(db, server, bericht)
                except Exception as fehler:  # noqa: BLE001 - ein Server nimmt nie den Takt mit
                    bericht["fehler"].append(str(server.id) + ": " + str(fehler))
    except Exception as fehler:  # noqa: BLE001
        bericht["fehler"].append(str(fehler))
    for satz in bericht["fehler"]:
        log.warning("Bundesprojekte-Melder: %s", satz)
    return bericht


def _eine_runde(db, server, bericht: dict[str, Any]) -> None:
    from app.services import freimarken_db_service as fdb
    from app.services import freimarken_spieldaten_service as spieldaten
    from app.services import meldung_service
    from app.services.app_setting_service import _get_setting_row, _set_or_clear

    try:
        projekte = spieldaten.bundesprojekte(server)
    except fdb.FreimarkenDbFehler:
        # Kein Zugang, keine Tabelle (aelteres Plugin), Rechner nicht erreichbar: kein
        # Fehler des Managers, und es gibt auch nichts zu melden.
        return
    erreicht = [p for p in projekte if p.get("zustand") == "erreicht" and p.get("erreicht_am")]
    zeile = _get_setting_row(db, schluessel(server.id))
    bekannt = {t for t in str(zeile.value if zeile else "").split(",") if t}
    jetzt = {marke(p) for p in erreicht}
    gemerkt = bekannt & jetzt
    for projekt in erreicht:
        if marke(projekt) in bekannt:
            continue
        angekommen, satz = meldung_service.melde(TITEL, text(projekt, str(server.name)), db=db,
                                               ereignis="betrieb")
        if angekommen:
            gemerkt.add(marke(projekt))
            bericht["gemeldet"] += 1
        else:
            bericht["fehler"].append(str(server.id) + ": " + satz)
    if gemerkt != bekannt:
        _set_or_clear(db, schluessel(server.id), ",".join(sorted(gemerkt)))
