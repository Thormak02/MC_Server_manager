"""Der Takt, der wegräumt, was eine Frist hat - unabhängig vom Verkehr.

Ohne ihn hinge jede Löschung an einem Besucher: die Adresse in der Bremse an einem neuen
Fehlversuch, verfallene Sitzungen und alte Code-Hashes an einer neuen Verknüpfung. Kommt
keiner, bliebe alles stehen - länger, als die Datenschutzerklärung zusagt.

- Alle ``BREMSE_TAKT_SEKUNDEN`` vergisst die Bremse jede Adresse, deren Fenster vorbei ist
  (``Bremse.raeume_auf``). Eine Adresse steht also höchstens so lange über ihr Fenster
  hinaus im Arbeitsspeicher. Im selben Takt gehen die abgelaufenen Codes aus den Mails
  (``vorgaenge.raeume_auf``).
- Gleich nach dem Start und dann alle ``EIGEN_TAKT_SEKUNDEN`` löscht er im eigenen Schema
  die abgelaufenen Sitzungen (``Sitzungen.raeume_auf``: Leerlauf ODER Höchstdauer), die
  Geräte nach ``FMS_GERAET_TAGE`` (``konten.raeume_geraete_auf``) und die
  Hashes eingelöster Codes nach ``FMS_CODES_AUFBEWAHREN_TAGE`` (``raeume_codes_auf``), dazu
  die nie bezahlten Bestellungen, die länger als ``FMS_STORNIERTE_LOESCHEN_TAGE`` storniert
  sind (``shop.raeume_stornierte_auf``) und mit ihnen ihre Widerrufe und Kündigungen
  (``vertrag.raeume_verwaiste_auf``), dazu in bezahlten Bestellungen nach
  ``FMS_BELEGE_AUFBEWAHREN_JAHRE`` die Angaben zur Person (``shop.leere_alte_belege``),
  dazu die Entbannungsantraege: unbeantwortete, deren
  Bann nicht mehr gilt, beantwortete nach ``FMS_ENTBANNUNG_ANTWORT_TAGE``, verworfene sofort
  (``entbannung.raeume_auf``), dazu die Fragen an die Auskunft nach
  ``auskunft.AUFBEWAHRUNG`` (``auskunft.raeume_auf``; ihre Antworten löscht der Manager,
  ihr Schreiber), dazu die Zahlwünsche nach ``zahlung.AUFBEWAHRUNG``
  (``zahlung.raeume_auf``). Eine Zeile steht also höchstens so lange über ihre
  Frist hinaus in der Datenbank.
- Gleich nach dem Start und dann alle ``SCHALTER_TAKT`` liest er, ob die Auskunft an ist
  (``auskunft.lies_schalter``), und merkt es in ``Laufzeit.auskunft_an`` - für den Eintrag in
  der Navigation, damit ``darstellung.zeige`` keine Datenbank fragt. Kein Aufräumen, aber
  derselbe Ort für die Takte der Seite. Scheitert das Lesen, bleibt der alte Stand.

Das ist der EINZIGE Weg dieser Fristen: Das Anlegen einer Sitzung und das Einlösen eines
Codes räumen nichts weg. Ein Fehler im Takt wird protokolliert (mit seinem Typ, ohne
Adressen und Kennungen), und der Takt läuft weiter. Die Datenbankarbeit läuft in einem
Arbeitsfaden, nicht im Eventloop der Seite.

``main.lebenslauf`` startet die Takte (``starte``) und bricht sie beim Herunterfahren ab
(``beende``).
"""
from __future__ import annotations

import asyncio
import logging
from datetime import timedelta
from functools import partial
from pathlib import Path
from typing import Callable

from starlette.concurrency import run_in_threadpool

from spielerseite import auskunft, entbannung, konten, vorgaenge, zahlung
from spielerseite.datenbank import DatenFehler
from spielerseite.laufzeit import Laufzeit
from spielerseite.shop import (leere_alte_belege, raeume_stornierte_auf,
                               raeume_verwaiste_angaben_auf)
from spielerseite.verknuepfung import raeume_codes_auf
from spielerseite.vertrag import raeume_verwaiste_auf

log = logging.getLogger("spielerseite.aufraeumen")

# Die Bremse liegt nur im Arbeitsspeicher; der Lauf kostet keine Abfrage.
BREMSE_TAKT_SEKUNDEN = 60
# Vier DELETE im eigenen Schema; die Fristen dort zählen in Tagen.
EIGEN_TAKT_SEKUNDEN = 3600
# So oft liest die Seite den Schalter der Auskunft (eine Zeile, ein SELECT) - so lange steht
# der Navigationseintrag nach dem Ein- oder Ausschalten im Manager höchstens falsch. Ohne
# Einheit im Namen: keine Frist über Daten, die Datenschutzerklärung nennt sie nicht.
SCHALTER_TAKT = timedelta(minutes=1)


def starte(laufzeit: Laufzeit) -> list[asyncio.Task[None]]:
    """Startet die drei Takte im laufenden Eventloop - aus ``main.lebenslauf``."""
    return [asyncio.create_task(_bremse_takt(laufzeit), name="aufraeumen-bremse"),
            asyncio.create_task(_eigen_takt(laufzeit), name="aufraeumen-eigen"),
            asyncio.create_task(_schalter_takt(laufzeit), name="auskunft-schalter")]


async def beende(aufgaben: list[asyncio.Task[None]]) -> None:
    """Bricht die Takte ab und wartet, bis sie wirklich stehen."""
    for aufgabe in aufgaben:
        aufgabe.cancel()
    await asyncio.gather(*aufgaben, return_exceptions=True)


def _vorgaenge(laufzeit: Laufzeit) -> None:
    vorgaenge.raeume_auf(laufzeit.quelle, laufzeit.uhr())


def _geraete(laufzeit: Laufzeit) -> None:
    konten.raeume_geraete_auf(laufzeit.quelle, laufzeit.uhr(),
                              laufzeit.einstellungen.geraet_tage)
    konten.raeume_verwaiste_kennwoerter_auf(laufzeit.quelle)


async def _bremse_takt(laufzeit: Laufzeit) -> None:
    while True:
        await asyncio.sleep(BREMSE_TAKT_SEKUNDEN)
        await _einmal("der Bremse", laufzeit.bremse.raeume_auf, im_faden=False)
        await _einmal("der Vertragsbremse", laufzeit.vertragsbremse.raeume_auf, im_faden=False)
        await _einmal("der Antragsbremse", laufzeit.antragsbremse.raeume_auf, im_faden=False)
        await _einmal("der Fragebremse", laufzeit.fragebremse.raeume_auf, im_faden=False)
        await _einmal("der Anmeldebremse", laufzeit.anmeldebremse.raeume_auf, im_faden=False)
        await _einmal("der Kontobremse", laufzeit.kontobremse.raeume_auf, im_faden=False)
        await _einmal("der Mailbremse", laufzeit.mailbremse.raeume_auf, im_faden=False)
        await _einmal("der Codebremse", laufzeit.codebremse.raeume_auf, im_faden=False)
        # Codes gelten Minuten: Abgelaufene gehen in diesem kurzen Takt, nicht im stündlichen.
        await _einmal("der Codes per Mail", partial(_vorgaenge, laufzeit), im_faden=True)


async def _eigen_takt(laufzeit: Laufzeit) -> None:
    codes = partial(raeume_codes_auf, laufzeit.quelle, laufzeit.uhr,
                    laufzeit.einstellungen.codes_aufbewahren_tage)
    stornierte = partial(raeume_stornierte_auf, laufzeit.quelle, laufzeit.uhr,
                         laufzeit.einstellungen.stornierte_loeschen_tage)
    verwaiste = partial(raeume_verwaiste_auf, laufzeit.quelle)
    angaben = partial(raeume_verwaiste_angaben_auf, laufzeit.quelle, laufzeit.uhr)
    belege = partial(leere_alte_belege, laufzeit.quelle, laufzeit.uhr,
                     laufzeit.einstellungen.belege_aufbewahren_jahre)
    antraege = partial(entbannung.raeume_auf, laufzeit.quelle, laufzeit.uhr,
                       laufzeit.einstellungen.entbannung_antwort_tage)
    fragen = partial(auskunft.raeume_auf, laufzeit.quelle, laufzeit.uhr)
    wuensche = partial(zahlung.raeume_auf, laufzeit.quelle, laufzeit.uhr)
    while True:
        # Erst räumen, dann schlafen: der erste Lauf kommt gleich nach dem Start.
        await _einmal("der Sitzungen", laufzeit.sitzungen.raeume_auf, im_faden=True)
        await _einmal("der Geraete", partial(_geraete, laufzeit), im_faden=True)
        await _einmal("der eingeloesten Codes", codes, im_faden=True)
        await _einmal("der stornierten Bestellungen", stornierte, im_faden=True)
        await _einmal("der verwaisten Erklaerungen", verwaiste, im_faden=True)
        await _einmal("der Angaben ohne Bestellung", angaben, im_faden=True)
        await _einmal("der alten Belege", belege, im_faden=True)
        await _einmal("der Entbannungsantraege", antraege, im_faden=True)
        await _einmal("der Fragen an die Auskunft", fragen, im_faden=True)
        await _einmal("der Zahlwuensche", wuensche, im_faden=True)
        await asyncio.sleep(EIGEN_TAKT_SEKUNDEN)


def merke_schalter(laufzeit: Laufzeit) -> None:
    """Liest, ob die Auskunft an ist, und merkt es für die Navigation."""
    schalter = auskunft.lies_schalter(laufzeit.quelle)
    laufzeit.auskunft_an = schalter.an
    laufzeit.auskunft_erklaerung = schalter.in_erklaerung


async def _schalter_takt(laufzeit: Laufzeit) -> None:
    while True:
        await _einmal("(Schalter der Auskunft lesen)", partial(merke_schalter, laufzeit),
                      im_faden=True)
        await asyncio.sleep(SCHALTER_TAKT.total_seconds())


async def _einmal(was: str, arbeit: Callable[[], object], *, im_faden: bool) -> None:
    """Ein Lauf; jeder Fehler wird eine Zeile, und der Takt läuft weiter."""
    try:
        if im_faden:
            await run_in_threadpool(arbeit)
        else:
            arbeit()
    except DatenFehler as fehler:
        log.warning("Aufraeumen %s gescheitert (%s): %s - der Takt laeuft weiter",
                    was, type(fehler).__name__, fehler.genauer)
    except Exception as fehler:  # noqa: BLE001 - der Takt darf nicht still enden
        # Typ und Stelle, NICHT die Meldung: Die Bremse führt Adressen als Schlüssel, und
        # ein KeyError trüge eine ins Protokoll.
        log.error("Programmfehler beim Aufraeumen %s: %s bei %s - der Takt laeuft weiter",
                  was, type(fehler).__name__, _stelle(fehler))


def _stelle(fehler: BaseException) -> str:
    """Datei und Zeile, an der der Fehler entstand."""
    rahmen = fehler.__traceback__
    while rahmen is not None and rahmen.tb_next is not None:
        rahmen = rahmen.tb_next
    if rahmen is None:
        return "?"
    return Path(rahmen.tb_frame.f_code.co_filename).name + ":" + str(rahmen.tb_lineno)
