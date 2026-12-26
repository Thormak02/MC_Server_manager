"""Einstieg der Spielerseite: ``uvicorn spielerseite.main:app`` auf 127.0.0.1:8001.

Die App-Fabrik ist die des Managers OHNE dessen Lebenslauf: kein Serverstart, kein
Gateway, kein Stoppen von Prozessen - die Seite ist öffentlich und darf fast nichts
(Plan 12b.1). Ihr eigener Lebenslauf legt die eigenen Tabellen an; scheitert das
(Datenbank aus, Zugangsdatei fehlt), startet die Seite trotzdem und versucht es beim
ersten Gebrauch erneut. Danach startet er den Aufräumtakt (``aufraeumen.py``) und bricht
ihn beim Herunterfahren ab.

PROTOKOLL
Beim echten Start (``uvicorn spielerseite.main:app``, siehe ``echter_start``) gehen die
Meldungen der Seite in ``data/spielerseite/protokoll/seite.log``: höchstens
``PROTOKOLL_GROESSE`` Bytes, dazu ``PROTOKOLL_VORGAENGER`` ältere Datei. Die Warnungen
fremder Bibliotheken (etwa ``python_multipart``) gehen über einen EIGENEN Handler an der
Wurzel nach ``bibliotheken.log`` im selben Ordner, mit eigener Grenze
(``BIBLIOTHEKEN_GROESSE``, ``BIBLIOTHEKEN_VORGAENGER``): Wer je Anfrage eine solche Warnung
auslöst, rollt nur diese Datei, nie die Meldungen der Seite hinaus.
uvicorns eigene Zeilen bleiben in uvicorn.err.log; die Datei hat bis zum nächsten Start von
uvicorn keine Grenze (der Starter legt sie vor jedem Start beiseite). Darum startet der
Starter uvicorn mit ``--log-level error`` und dem Parser ``--http httptools``: Auf WARNING
schriebe uvicorn je Anfrage eine Zeile, die sein Parser abweist (eine Methode, die er nicht
kennt, ``CONNECT``, rohe Nicht-ASCII-Bytes im Ziel - Caddy reicht all das weiter) oder die
einen ``Upgrade``-Kopf ohne ``websocket`` trägt. Auf ERROR schreiben diese Anfragen, ein
WebSocket-Handschlag und ein gewöhnliches GET keine Zeile (gemessen an uvicorn 0.35 mit den
Argumenten des Starters). Je Anfrage bleibt dort nur ein Programmfehler der Seite, nachdem
ihre Antwort begonnen hat: ``ASGI callable returned without completing response.``, ohne
Adresse und Pfad (nach dem Quelltext von httptools und websockets in uvicorn). Mit dem
Parser h11 gilt das nicht in jedem Fall. Dass Caddy jede Anfrage mit ``Upgrade``-Kopf
selbst mit 400 beantwortet (deploy/Caddyfile, die Seite hat keine WebSocket-Route), nimmt
der Seite nur Arbeit ab.
Eingerichtet wird das auf Modulebene, nicht in ``create_app`` - sonst hinge jede Probe
einen Handler an, und eine Probe, die ``main`` nur importiert, schriebe in die echte Datei.
Keine Meldung der Seite nennt eine Adresse, einen Code, ein Token oder einen Hash; ein
Programmfehler steht nur mit Methode, Schablone der Route, Art und Stelle darin
(``sicherheit.Kopfzeilen``).

Keine API-Doku: ``/docs``, ``/redoc`` und ``/openapi.json`` gibt es nicht.

Die Kommandozeile des Prozesses darf das Muster des Managers (``app`` Punkt ``main``)
nicht enthalten - dessen Stopp- und Neustartwege beenden jeden passenden Prozess.
``spielerseite.main`` trifft es nicht.
"""
from __future__ import annotations

import logging
import mimetypes
import secrets
import sys
from contextlib import asynccontextmanager
from logging.handlers import RotatingFileHandler
from pathlib import Path
from typing import AsyncIterator, Sequence

from fastapi import FastAPI
from starlette.concurrency import run_in_threadpool
from starlette.exceptions import HTTPException as StarletteHTTPException
from starlette.requests import Request
from starlette.responses import Response
from starlette.staticfiles import StaticFiles

from spielerseite import aufraeumen, seiten, vorgaenge
from spielerseite.bremse import Bremse
from spielerseite.darstellung import baue_vorlagen, zeige
from spielerseite.datenbank import DatenFehler, Datenquelle, Quelle
from spielerseite.einstellungen import DATENORDNER, Einstellungen
from spielerseite.laufzeit import Laufzeit
from spielerseite.sicherheit import GleicheHerkunft, Kopfzeilen
from spielerseite.sitzung import Sitzungen
from spielerseite.uhr import Uhr, systemuhr
from spielerseite.zwischenspeicher import Zwischenspeicher

# Python kennt .webp unter Windows nicht; ohne die Zeile ginge jedes Bild als text/plain
# (mit nosniff) hinaus und bliebe kaputt.
mimetypes.add_type("image/webp", ".webp")

log = logging.getLogger("spielerseite")

STATISCH = Path(__file__).resolve().parent / "statisch"

# Seiten mit den Daten EINES Spielers: nie zwischenspeichern (Cache-Control private,
# no-store). Die Anmeldung und das Konto tragen Mailadresse, Geräte und Cookies. Die
# Code-Eingabe und das Abmelden setzen bzw. löschen das Sitzungscookie. Die
# Bestellstrecke des Shops trägt Mailadresse und Bestellungen des Spielers, Widerruf und
# Kündigung Name und Mailadresse, der Entbannungsantrag Name und Text, die Auskunft die
# eigenen Fragen. Verglichen wird der Pfad genau: Eine einzelne Frage (/fragen/<nummer>)
# setzt ihre Kopfzeile darum selbst (seiten/fragen.py).
PRIVATE_PFADE = ("/profil", "/meldungen", "/verknuepfen", "/abmelden", "/shop/bestellen",
                 "/shop/uebersicht", "/shop/bestellt", "/shop/bestellungen",
                 "/shop/zahlen", "/shop/zahlung",
                 "/vertrag/widerrufen", "/vertrag/widerrufen/bestaetigen", "/vertrag/kuendigen",
                 "/entbannung", "/entbannung/stand", "/fragen", "/anmelden", "/anmelden/code",
                 "/anmelden/code/neu", "/anmelden/gast", "/registrieren", "/anmelden/vergessen", "/konto",
                 "/konto/passwort", "/konto/geraet", "/konto/geraete", "/konto/trennen",
                 "/konto/loeschen")

# So startet scripts/spielerseite_starten.ps1 die Seite: python -m uvicorn ZIEL ...
ZIEL = "spielerseite.main:app"
# Das Protokoll der Seite - neben den Dateien, die der Starter dort anlegt.
PROTOKOLL_DATEI = DATENORDNER / "protokoll" / "seite.log"
# Wie start.log im Starter: 1 MB, dann rollt die Datei nach seite.log.1.
PROTOKOLL_GROESSE = 1_000_000
PROTOKOLL_VORGAENGER = 1
# Die Warnungen fremder Bibliotheken: eigene Datei neben seite.log, eigene Grenze. Teilten
# sie sich seite.log, rollte ein Schwall davon die Meldungen der Seite hinaus.
BIBLIOTHEKEN_NAME = "bibliotheken.log"
BIBLIOTHEKEN_GROESSE = 1_000_000
BIBLIOTHEKEN_VORGAENGER = 1


def _codegeheimnisse(einstellungen: Einstellungen):
    """[S48] Die Geheimnisse der Codes, neu gelesen bei jeder Aenderung der Zugangsdatei.
    Fehlt das gemeinsame, sagt es EINE Zeile je Stand (ohne Wert)."""
    from spielerseite.zugang import SCHLUESSEL_CODE_GEHEIMNIS, Codegeheimnisse

    def melde() -> None:
        log.warning("Kein %s in der Zugangsdatei - Verknuepfcodes nur in der alten Form "
                    "(SHA-256); der Manager traegt es vor dem naechsten Spielserverstart ein.",
                    SCHLUESSEL_CODE_GEHEIMNIS)

    geheimnisse = Codegeheimnisse(einstellungen.zugang_datei, melde)
    geheimnisse.stand()  # Die Warnzeile schon beim Start, nicht erst beim ersten Versuch.
    return geheimnisse


def create_app(einstellungen: Einstellungen | None = None, *, quelle: Quelle | None = None,
               uhr: Uhr | None = None, schluessel: bytes | None = None,
               code_geheimnis: bytes | None = None) -> FastAPI:
    """``schluessel`` und ``code_geheimnis`` setzen nur die Proben; sonst zieht jeder Lauf
    seinen eigenen Schluessel (``Laufzeit.schluessel``), und die Geheimnisse der Codes
    kommen aus der Zugangsdatei (``zugang.Codegeheimnisse``, neu gelesen bei Aenderung)."""
    einstellungen = einstellungen or Einstellungen()
    uhr = uhr or systemuhr
    eigene_quelle = quelle is None
    if quelle is None:
        quelle = Datenquelle(einstellungen, uhr=uhr)

    @asynccontextmanager
    async def lebenslauf(app_: FastAPI) -> AsyncIterator[None]:
        richte_ein = getattr(quelle, "richte_ein", None)
        if callable(richte_ein):
            try:
                await run_in_threadpool(richte_ein)
            except DatenFehler as fehler:
                log.warning("Eigene Tabellen nicht angelegt (spaeter erneut): %s",
                            fehler.genauer)
        # Gleich nach richte_ein: der erste Lauf über das eigene Schema, dann im Takt.
        aufgaben = aufraeumen.starte(app_.state.laufzeit)
        app_.state.aufraeumen = aufgaben
        try:
            yield
        finally:
            # Erst die Takte anhalten, dann die Verbindungen schliessen.
            await aufraeumen.beende(aufgaben)
            verwirf = getattr(quelle, "verwirf", None)
            if eigene_quelle and callable(verwirf):
                verwirf()

    app = FastAPI(title=einstellungen.seitenname, docs_url=None, redoc_url=None,
                  openapi_url=None, lifespan=lebenslauf)
    app.state.laufzeit = Laufzeit(
        einstellungen=einstellungen,
        quelle=quelle,
        uhr=uhr,
        schluessel=schluessel if schluessel is not None else secrets.token_bytes(32),
        code_geheimnis=code_geheimnis,
        codegeheimnisse=(_codegeheimnisse(einstellungen)
                         if code_geheimnis is None and eigene_quelle else None),
        bremse=Bremse(fenster_sekunden=einstellungen.bremse_fenster_sekunden,
                      je_adresse=einstellungen.bremse_je_adresse,
                      gesamt=einstellungen.bremse_gesamt,
                      adressen_hoechstens=einstellungen.bremse_adressen_hoechstens,
                      uhr=uhr),
        vertragsbremse=Bremse(
            fenster_sekunden=einstellungen.bremse_fenster_sekunden,
            je_adresse=einstellungen.bremse_je_adresse,
            gesamt=einstellungen.bremse_je_adresse * einstellungen.bremse_adressen_hoechstens,
            adressen_hoechstens=einstellungen.bremse_adressen_hoechstens, uhr=uhr),
        antragsbremse=Bremse(
            fenster_sekunden=einstellungen.bremse_fenster_sekunden,
            je_adresse=einstellungen.bremse_je_adresse,
            gesamt=einstellungen.bremse_je_adresse * einstellungen.bremse_adressen_hoechstens,
            adressen_hoechstens=einstellungen.bremse_adressen_hoechstens, uhr=uhr),
        fragebremse=Bremse(
            fenster_sekunden=einstellungen.bremse_fenster_sekunden,
            je_adresse=einstellungen.bremse_je_adresse,
            gesamt=einstellungen.bremse_je_adresse * einstellungen.bremse_adressen_hoechstens,
            adressen_hoechstens=einstellungen.bremse_adressen_hoechstens, uhr=uhr),
        anmeldebremse=Bremse(
            fenster_sekunden=einstellungen.bremse_fenster_sekunden,
            je_adresse=einstellungen.bremse_je_adresse,
            gesamt=einstellungen.bremse_je_adresse * einstellungen.bremse_adressen_hoechstens,
            adressen_hoechstens=einstellungen.bremse_adressen_hoechstens, uhr=uhr),
        kontobremse=Bremse(
            fenster_sekunden=einstellungen.bremse_fenster_sekunden,
            je_adresse=einstellungen.bremse_je_konto,
            gesamt=einstellungen.bremse_je_konto * einstellungen.bremse_adressen_hoechstens,
            adressen_hoechstens=einstellungen.bremse_adressen_hoechstens, uhr=uhr),
        mailbremse=Bremse(
            fenster_sekunden=einstellungen.bremse_fenster_sekunden,
            je_adresse=einstellungen.bremse_je_adresse,
            gesamt=einstellungen.bremse_je_adresse * einstellungen.bremse_adressen_hoechstens,
            adressen_hoechstens=einstellungen.bremse_adressen_hoechstens, uhr=uhr),
        codebremse=Bremse(
            fenster_sekunden=int(vorgaenge.AUFBEWAHREN.total_seconds()),
            je_adresse=einstellungen.codes_je_anschluss_und_mail,
            gesamt=(einstellungen.codes_je_anschluss_und_mail
                    * einstellungen.bremse_adressen_hoechstens),
            adressen_hoechstens=einstellungen.bremse_adressen_hoechstens, uhr=uhr),
        sitzungen=Sitzungen(quelle, einstellungen, uhr),
        vorlagen=baue_vorlagen(einstellungen),
        oeffentlich=Zwischenspeicher(quelle, uhr,
                                     sekunden=einstellungen.zwischenspeicher_sekunden,
                                     hoechstens=einstellungen.zwischenspeicher_hoechstens),
    )

    app.mount("/statisch", StaticFiles(directory=str(STATISCH)), name="statisch")
    for router in seiten.ALLE:
        app.include_router(router)

    @app.exception_handler(StarletteHTTPException)
    async def http_fehler(request: Request, fehler: StarletteHTTPException) -> Response:
        if fehler.status_code == 404:
            return zeige(request, "fehler.html", titel="Nicht gefunden", status_code=404,
                         satz="Diese Seite gibt es nicht – vielleicht hilft die "
                              "Navigation oben weiter.")
        if fehler.status_code == 405:
            return zeige(request, "fehler.html", titel="Nicht erlaubt", status_code=405,
                         satz="So lässt sich diese Seite nicht aufrufen.")
        return zeige(request, "fehler.html", titel="Fehler", status_code=fehler.status_code,
                     satz="Diese Anfrage kann die Seite nicht beantworten.")

    # Die zuletzt angemeldete Schicht liegt aussen: Kopfzeilen umschliessen alles,
    # auch die 403-Absage der Herkunftsprüfung.
    app.add_middleware(GleicheHerkunft, herkunft=einstellungen.herkunft)
    app.add_middleware(Kopfzeilen, private_pfade=PRIVATE_PFADE)
    return app


def echter_start(argumente: Sequence[str]) -> bool:
    """Wurde DIESER Prozess für die Seite gestartet (``python -m uvicorn ZIEL``) - und
    nicht von einer Probe, die ``main`` nur importiert?"""
    return ZIEL in argumente[1:]


def _rollende_datei(datei: Path, groesse: int, vorgaenger: int) -> RotatingFileHandler:
    handler = RotatingFileHandler(datei, maxBytes=groesse, backupCount=vorgaenger,
                                  encoding="utf-8")
    handler.setFormatter(logging.Formatter("%(asctime)s %(levelname)s %(name)s: %(message)s"))
    return handler


def richte_protokoll_ein(datei: Path = PROTOKOLL_DATEI) -> RotatingFileHandler | None:
    """Hängt an den Logger ``spielerseite`` die Datei ``datei`` und an die Wurzel eine
    zweite, ``BIBLIOTHEKEN_NAME`` im selben Ordner - jede mit eigener fester Größe und
    Anzahl. Gibt den Handler der Seite zurück.

    An der Wurzel fängt der zweite Handler die Warnungen fremder Bibliotheken ohne eigenen
    Handler (etwa ``python_multipart``, eine Zeile je Anfrage mit Daten nach der
    Schlussgrenze, geparst noch vor jeder Bremse). Sonst gingen sie über
    ``logging.lastResort`` nach stderr, also in uvicorn.err.log, das während eines Laufs
    ohne Grenze wächst. In seite.log haben sie nichts zu suchen: Dort rollten sie die
    Meldungen der Seite hinaus. Doppelt steht nichts: ``spielerseite`` hat
    ``propagate = False``, und uvicorns Logger geben nichts an die Wurzel weiter
    (``uvicorn`` und ``uvicorn.access`` mit ``propagate`` False in dessen
    ``LOGGING_CONFIG``, ``uvicorn.error`` darunter). Lässt sich seite.log nicht öffnen,
    hängt nichts an, und die Seite startet trotzdem. Dann gehen nur Warnungen und Fehler nach
    stderr (über ``logging.lastResort``, ab WARNING); die INFO-Zeilen der Seite gehen
    verloren - das sagt dann die erste Zeile dort. Lässt sich nur bibliotheken.log nicht
    öffnen, gehen nur die fremden Warnungen nach stderr; das steht dann in seite.log.
    """
    seite = logging.getLogger("spielerseite")
    try:
        datei.parent.mkdir(parents=True, exist_ok=True)
        handler = _rollende_datei(datei, PROTOKOLL_GROESSE, PROTOKOLL_VORGAENGER)
    except OSError as fehler:
        seite.warning("Protokolldatei nicht nutzbar (%s) - nur Warnungen und Fehler gehen nach "
                      "stderr", type(fehler).__name__)
        return None
    seite.addHandler(handler)
    seite.setLevel(logging.INFO)
    seite.propagate = False
    try:
        fremde = _rollende_datei(datei.with_name(BIBLIOTHEKEN_NAME), BIBLIOTHEKEN_GROESSE,
                                 BIBLIOTHEKEN_VORGAENGER)
    except OSError as fehler:
        seite.warning("%s nicht nutzbar (%s) - die Warnungen fremder Bibliotheken gehen nach "
                      "stderr", BIBLIOTHEKEN_NAME, type(fehler).__name__)
    else:
        logging.getLogger().addHandler(fremde)
    return handler


if echter_start(sys.argv):
    richte_protokoll_ein()
app = create_app()
