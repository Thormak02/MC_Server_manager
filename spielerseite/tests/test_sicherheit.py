"""Kopfzeilen auf jeder Antwort, die Same-Origin-Prüfung und die Körpergrenze für jeden
POST - und das Protokoll der Seite."""
from __future__ import annotations

import logging
import re
import sys
from logging.handlers import RotatingFileHandler
from pathlib import Path

import anyio
import pytest
from fastapi.routing import APIRoute

from spielerseite import main
from spielerseite import verknuepfung as V
from spielerseite.sicherheit import CSP, SATZ_FREMD, SATZ_PROGRAMMFEHLER, SATZ_ZU_GROSS
from spielerseite.tests.hilfen import (ADRESSE, FREMD, PAKET, SPIELER_A, baue, melde_an,
                                       sende, starter_argumente, verknuepfe)
from spielerseite.sitzung import COOKIE

ERWARTET = {
    "content-security-policy":
        "default-src 'self'; frame-ancestors 'none'; form-action 'self'; base-uri 'none'",
    "x-content-type-options": "nosniff",
    "referrer-policy": "same-origin",
}

# Die GET-Seiten - gegen die NAMEN geprüft, nicht gegen "nicht leer". Eine Seite mit
# Platzhalter im Pfad wird mit dem Beispiel daneben aufgerufen.
GET_SEITEN = {"/", "/karten", "/datenschutz", "/verknuepfen", "/anmelden", "/anmelden/code",
              "/registrieren", "/anmelden/vergessen", "/anmelden/gast", "/konto", "/profil", "/meldungen",
              "/ranglisten", "/staedte", "/staedte/{nummer}", "/bannliste", "/team",
              "/termine", "/chronik", "/chronik/wirtschaft",
              "/shop", "/shop/bestellen", "/shop/bestellungen", "/shop/zahlung", "/shop/qr.png", "/agb",
              "/widerruf", "/widerruf/formular", "/regeln", "/datenschutz/spielserver", "/impressum",
              "/vertrag/widerrufen", "/vertrag/kuendigen", "/altfurt", "/bundesprojekte",
              "/wiki", "/wiki/{seite}", "/profil/wappen.png", "/auftragsbrett", "/markt",
              "/karte-nicht-erreichbar", "/entbannung", "/fragen", "/fragen/{nummer}"}
BEISPIEL_PFAD = {"/staedte/{nummer}": "/staedte/1", "/wiki/{seite}": "/wiki/erste-schritte",
                 "/fragen/{nummer}": "/fragen/KI-ABCDEFGH"}


def _kopf_pruefen(antwort, was: str) -> None:
    for name, wert in ERWARTET.items():
        assert antwort.headers.get(name) == wert, (was, name)


def test_csp_wie_festgelegt():
    assert CSP == ERWARTET["content-security-policy"]


def test_kopfzeilen_auf_jeder_get_seite():
    a = baue()
    routen = {r.path for r in a.app.routes if isinstance(r, APIRoute) and "GET" in r.methods}
    assert routen == GET_SEITEN
    assert {p for p in routen if "{" in p} == set(BEISPIEL_PFAD)
    seiten = {BEISPIEL_PFAD.get(p, p) for p in routen}
    for pfad in sorted(seiten):
        _kopf_pruefen(a.client.get(pfad), "ohne Sitzung " + pfad)
    verknuepfe(a, SPIELER_A)
    for pfad in sorted(seiten):
        _kopf_pruefen(a.client.get(pfad), "mit Sitzung " + pfad)


@pytest.mark.parametrize("pfad, status", [
    ("/statisch/css/seite.css", 200),
    ("/statisch/fonts/LICENSE.txt", 200),
    ("/statisch/gibt-es-nicht.css", 404),
    ("/gibt-es-nicht", 404),
    ("/docs", 404),
    ("/redoc", 404),
    ("/openapi.json", 404),
])
def test_kopfzeilen_auch_auf_dateien_und_fehlerseiten(pfad, status):
    a = baue()
    antwort = a.client.get(pfad)
    assert antwort.status_code == status
    _kopf_pruefen(antwort, pfad)


def test_kopfzeilen_auf_403_und_auf_einem_programmfehler():
    a = baue()
    antwort = sende(a.client, "/verknuepfen", {"code": "ABCD-2345"}, origin=None)
    assert antwort.status_code == 403
    _kopf_pruefen(antwort, "403")

    def kaputt():
        raise RuntimeError("geheimes Innenleben")

    a.app.add_api_route("/kaputt", kaputt, methods=["GET"])
    antwort = a.neuer_client(fehler_durchreichen=False).get("/kaputt")
    assert antwort.status_code == 500
    _kopf_pruefen(antwort, "500")
    assert antwort.text == SATZ_PROGRAMMFEHLER
    assert "Innenleben" not in antwort.text


def test_private_seiten_werden_nie_zwischengespeichert():
    a = baue()
    for pfad in ("/profil", "/meldungen", "/verknuepfen", "/shop/bestellen", "/anmelden",
                 "/anmelden/code", "/registrieren", "/anmelden/vergessen", "/anmelden/gast", "/konto",
                 "/shop/bestellungen", "/shop/zahlung", "/vertrag/widerrufen",
                 "/vertrag/kuendigen", "/fragen", "/fragen/KI-ABCDEFGH"):                              # ohne Sitzung
        assert a.client.get(pfad).headers.get("cache-control") == "private, no-store", pfad
    verknuepfe(a, SPIELER_A)
    for pfad in ("/profil", "/meldungen", "/shop/bestellungen", "/fragen", "/konto"):
        antwort = a.client.get(pfad)
        assert antwort.status_code == 200
        assert antwort.headers.get("cache-control") == "private, no-store", pfad
    for pfad in ("/shop/bestellen", "/shop/uebersicht", "/shop/bestellt", "/vertrag/widerrufen",
                 "/vertrag/widerrufen/bestaetigen", "/vertrag/kuendigen"):
        assert sende(a.client, pfad).headers.get("cache-control") == "private, no-store", pfad
    assert sende(a.client, "/abmelden").headers.get("cache-control") == "private, no-store"
    # Gegenrichtung: öffentliche Seiten tragen die Kopfzeile nicht; das QR-Bild hat seine
    # eigene (test_shop.py).
    for pfad in ("/", "/datenschutz", "/ranglisten", "/staedte", "/bannliste", "/team",
                 "/termine", "/chronik", "/chronik/wirtschaft", "/shop", "/agb", "/widerruf",
                 "/widerruf/formular", "/altfurt"):
        assert a.client.get(pfad).headers.get("cache-control") is None, pfad


@pytest.mark.parametrize("origin, referer", [
    (None, None),
    (FREMD, None),
    ("null", None),
    (FREMD, ADRESSE + "/verknuepfen"),        # Origin zählt, wenn er da ist
    (None, FREMD + "/verknuepfen"),
    ("http://seite.probe", None),             # anderes Schema
    ("https://seite.probe:8443", None),       # anderer Port
    ("https://seite.probe.boese.probe", None),
    ("https://boese.probe/https://seite.probe", None),
])
def test_post_von_fremder_herkunft_wird_abgewiesen(origin, referer):
    a = baue()
    antwort = sende(a.client, "/verknuepfen", {"code": "ABCD-2345"}, origin=origin,
                    referer=referer)
    assert antwort.status_code == 403
    assert antwort.text == SATZ_FREMD
    # Der Riegel liegt VOR der Datenbank: Sie wurde gar nicht erst gefragt.
    assert a.quelle.aufrufe == []


@pytest.mark.parametrize("origin, referer", [
    (ADRESSE, None),
    ("HTTPS://SEITE.PROBE", None),
    ("https://seite.probe:443", None),
    (None, ADRESSE + "/verknuepfen"),
])
def test_post_von_hier_kommt_durch(origin, referer):
    a = baue()
    melde_an(a)
    antwort = sende(a.client, "/verknuepfen", {"code": "ABCD-2345"}, origin=origin,
                    referer=referer)
    assert antwort.status_code == 400          # unbekannter Code - aber geprüft
    assert len(a.quelle.gefragt(V.SQL_CODE_PRUEFEN)) == 1


def test_jeder_post_auch_auf_unbekanntem_pfad():
    a = baue()
    assert sende(a.client, "/irgendwo", origin=None).status_code == 403
    assert sende(a.client, "/irgendwo", origin=ADRESSE).status_code in (404, 405)
    assert a.client.put("/verknuepfen").status_code == 403
    assert a.client.delete("/profil").status_code == 403


def test_vergleich_mit_der_einstellung_nicht_mit_der_anfrage():
    # Die Anfrage kommt bei "testserver" an; erwartet wird trotzdem nur die Einstellung.
    a = baue(adresse="https://andere.probe")
    melde_an(a)
    assert sende(a.client, "/verknuepfen", {"code": "ABCD-2345"},
                 origin="https://testserver").status_code == 403
    assert sende(a.client, "/verknuepfen", {"code": "ABCD-2345"},
                 origin="https://andere.probe").status_code == 400


# --- Körpergrenze ------------------------------------------------------------------------

FORMULAR = {"origin": ADRESSE, "content-type": "application/x-www-form-urlencoded"}


def _formular(laenge: int) -> bytes:
    """Ein gültiges Formular mit dem Code - auf genau ``laenge`` Bytes aufgefüllt."""
    anfang = b"code=ABCD-2345&rest="
    return anfang + b"x" * (laenge - len(anfang))


def _roh(app, stuecke: list[bytes], laenge: int | None = None, token: str = ""):
    """Eine Anfrage unmittelbar über ASGI, der Körper in diesen Stücken. Gibt Status,
    Kopfzeilen, Körper der Antwort und wie oft receive gerufen wurde."""
    kopf = [(b"host", b"testserver"), (b"origin", ADRESSE.encode()),
            (b"content-type", b"application/x-www-form-urlencoded")]
    if laenge is not None:
        kopf.append((b"content-length", str(laenge).encode()))
    if token:
        kopf.append((b"cookie", (COOKIE + "=" + token).encode()))
    scope = {"type": "http", "http_version": "1.1", "method": "POST", "path": "/verknuepfen",
             "raw_path": b"/verknuepfen", "root_path": "", "scheme": "https",
             "query_string": b"", "headers": kopf, "client": ("203.0.113.7", 50000),
             "server": ("testserver", 443)}
    vorrat = [{"type": "http.request", "body": s, "more_body": i < len(stuecke) - 1}
              for i, s in enumerate(stuecke)]
    gesendet: list[dict] = []
    gelesen = 0

    async def receive():
        nonlocal gelesen
        gelesen += 1
        return vorrat.pop(0) if vorrat else {"type": "http.disconnect"}

    async def send(nachricht):
        gesendet.append(nachricht)

    async def lauf():
        await app(scope, receive, send)

    anyio.run(lauf)
    start = next(n for n in gesendet if n["type"] == "http.response.start")
    koerper = b"".join(n.get("body", b"") for n in gesendet if n["type"] == "http.response.body")
    kopfzeilen = {k.decode().lower(): v.decode() for k, v in start["headers"]}
    return start["status"], kopfzeilen, koerper.decode("utf-8"), gelesen


def test_zu_grosses_content_length_wird_abgewiesen_ohne_ein_byte_zu_lesen():
    a = baue()
    status, kopf, text, gelesen = _roh(a.app, [_formular(4097)], laenge=4097)
    assert status == 413
    assert gelesen == 0
    assert SATZ_ZU_GROSS in text
    for name, wert in ERWARTET.items():
        assert kopf.get(name) == wert, name
    assert a.quelle.aufrufe == []


def test_genau_die_grenze_kommt_durch():
    for laenge in (None, 4096):
        a = baue()
        status, _, _, _ = _roh(a.app, [_formular(4096)], laenge=laenge, token=melde_an(a))
        assert status == 400                     # unbekannter Code - aber geprüft
        assert len(a.quelle.gefragt(V.SQL_CODE_PRUEFEN)) == 1, laenge


def test_ohne_content_length_zaehlt_die_schicht_ueber_alle_stuecke():
    # Jedes Stück für sich passt; erst die Summe ist zu groß. Gelesen wird nur bis dahin.
    a = baue()
    status, _, text, gelesen = _roh(a.app, [b"x" * 1000] * 10)
    assert status == 413 and SATZ_ZU_GROSS in text
    assert gelesen == 5
    assert a.quelle.aufrufe == []
    # Gegenrichtung: in Stücken genau an der Grenze.
    b = baue()
    ganz = _formular(4096)
    status, _, _, _ = _roh(b.app, [ganz[:1000], ganz[1000:3000], ganz[3000:]],
                           token=melde_an(b))
    assert status == 400
    assert len(b.quelle.gefragt(V.SQL_CODE_PRUEFEN)) == 1


def test_grosser_koerper_ueber_den_client_mit_und_ohne_laenge():
    a = baue()
    koerper = _formular(5000)
    mit = a.client.post("/verknuepfen", content=koerper, headers=FORMULAR)
    ohne = a.client.post("/verknuepfen", content=iter([koerper]), headers=FORMULAR)
    for antwort in (mit, ohne):
        assert antwort.status_code == 413
        _kopf_pruefen(antwort, "413")
        assert antwort.headers.get("cache-control") == "private, no-store"
    assert "content-length" not in ohne.request.headers
    assert ohne.request.headers.get("transfer-encoding") == "chunked"
    assert a.quelle.aufrufe == []
    # Ein gewöhnlicher POST geht weiter durch.
    melde_an(a)
    assert a.client.post("/verknuepfen", content=b"code=ABCD-2345",
                         headers=FORMULAR).status_code == 400
    assert len(a.quelle.gefragt(V.SQL_CODE_PRUEFEN)) == 1


# --- Protokoll ---------------------------------------------------------------------------

STARTER = PAKET.parent / "scripts" / "spielerseite_starten.ps1"


def test_create_app_und_lebenslauf_haengen_keinen_handler_an():
    seite = logging.getLogger("spielerseite")
    vorher = list(seite.handlers)
    a = baue()
    with a.client:
        a.client.get("/")
    assert seite.handlers == vorher
    # Auch der Import von main beim Sammeln der Proben hat keinen angehängt - weder an die
    # Seite noch an die Wurzel (und keine Probe hat einen dort zurückgelassen).
    assert not any(isinstance(h, RotatingFileHandler) for h in seite.handlers)
    assert not any(isinstance(h, RotatingFileHandler) for h in logging.getLogger().handlers)
    assert seite.propagate is True


def test_echter_start_nur_fuer_den_prozess_der_seite():
    # Derselbe Leser wie in test_betrieb (Fund R4-dp-8): er meldet auch jede Nennung der
    # Argumente hinter dem Block.
    argumente, befunde = starter_argumente(STARTER.read_text(encoding="utf-8"))
    assert befunde == []
    assert argumente[:3] == ["-m", "uvicorn", "spielerseite.main:app"]
    # So sieht sys.argv im Prozess aus, den der Starter mit python -m uvicorn startet.
    assert main.echter_start(["C:/venv/Lib/site-packages/uvicorn/__main__.py"] + argumente[2:])
    assert not main.echter_start(sys.argv)
    assert not main.echter_start(["pytest", "spielerseite/tests"])
    assert not main.echter_start(["spielerseite.main:app"])     # argv[0] zählt nicht


def test_protokoll_liegt_neben_den_dateien_des_starters():
    text = STARTER.read_text(encoding="utf-8")
    assert '$protokollOrdner = Join-Path $repoRoot "data' + chr(92) + "spielerseite" + chr(92) \
        + 'protokoll"' in text
    assert main.PROTOKOLL_DATEI == PAKET.parent / "data" / "spielerseite" / "protokoll" / "seite.log"
    assert main.PROTOKOLL_DATEI.with_name(main.BIBLIOTHEKEN_NAME) \
        == PAKET.parent / "data" / "spielerseite" / "protokoll" / "bibliotheken.log"


class _Zustand:
    """Logger der Seite und Wurzel vor einer Probe; ``zurueck`` schliesst jeden Handler, der
    seitdem an einem der beiden hängt, und stellt beide wieder her (Notiz
    probe-hinterlaesst-zustand)."""

    def __init__(self) -> None:
        self.seite = logging.getLogger("spielerseite")
        self.wurzel = logging.getLogger()
        self.vorher = (list(self.seite.handlers), self.seite.propagate, self.seite.level,
                       list(self.wurzel.handlers), self.wurzel.level)

    def neu(self) -> tuple[list[logging.Handler], list[logging.Handler]]:
        """Die seit dem Anfang angehängten Handler: (an der Seite, an der Wurzel)."""
        return ([h for h in self.seite.handlers if h not in self.vorher[0]],
                [h for h in self.wurzel.handlers if h not in self.vorher[3]])

    def zurueck(self) -> None:
        seite, wurzel = self.neu()
        for handler in seite + wurzel:
            handler.close()
        self.seite.handlers[:] = self.vorher[0]
        self.seite.propagate = self.vorher[1]
        self.seite.setLevel(self.vorher[2])
        self.wurzel.handlers[:] = self.vorher[3]
        self.wurzel.setLevel(self.vorher[4])


def _zeilen(datei: Path) -> list[str]:
    return datei.read_text(encoding="utf-8").splitlines() if datei.exists() else []


def test_richte_protokoll_ein_setzt_groesse_und_anzahl(tmp_path):
    seite = logging.getLogger("spielerseite")
    zustand = _Zustand()
    datei = tmp_path / "protokoll" / "seite.log"
    handler = main.richte_protokoll_ein(datei)
    try:
        assert isinstance(handler, RotatingFileHandler)
        assert handler.maxBytes == 1_000_000 and handler.backupCount == 1
        assert Path(handler.baseFilename) == datei
        assert handler in seite.handlers and seite.propagate is False
        # Fund R2-betrieb-1: An der Wurzel ein EIGENER Handler, in eine eigene Datei daneben.
        an_seite, an_wurzel = zustand.neu()
        assert an_seite == [handler] and len(an_wurzel) == 1
        fremde = an_wurzel[0]
        assert isinstance(fremde, RotatingFileHandler) and fremde is not handler
        assert Path(fremde.baseFilename) == datei.with_name("bibliotheken.log")
        assert main.BIBLIOTHEKEN_NAME == "bibliotheken.log"
        assert fremde.maxBytes == main.BIBLIOTHEKEN_GROESSE == 1_000_000
        assert fremde.backupCount == main.BIBLIOTHEKEN_VORGAENGER == 1
        logging.getLogger("spielerseite.konto").warning("Probe %s", "Zeile")
        handler.flush()
        zeile = datei.read_text(encoding="utf-8").strip()
        assert re.fullmatch(r"\d{4}-\d\d-\d\d \d\d:\d\d:\d\d,\d{3} WARNING "
                            r"spielerseite\.konto: Probe Zeile", zeile), zeile
    finally:
        zustand.zurueck()
    assert seite.handlers == zustand.vorher[0]
    assert logging.getLogger().handlers == zustand.vorher[3]


def test_fremde_meldungen_gehen_in_eine_eigene_datei_und_nichts_doppelt(tmp_path):
    """Fund N-betrieb-2: Ohne Handler an der Wurzel gingen Warnungen fremder Bibliotheken
    (etwa python_multipart) über logging.lastResort nach stderr, in uvicorn.err.log.
    Fund R2-betrieb-1: nicht nach seite.log, sondern nach bibliotheken.log."""
    wurzel = logging.getLogger()
    zustand = _Zustand()
    datei = tmp_path / "seite.log"
    bibliotheken = tmp_path / "bibliotheken.log"
    handler = main.richte_protokoll_ein(datei)
    try:
        assert handler is not None
        assert wurzel.handlers.count(handler) == 0
        assert logging.getLogger("spielerseite").handlers.count(handler) == 1
        # Beide wie im echten Betrieb: eine Bibliothek ohne eigenen Handler, und die Seite.
        logging.getLogger("python_multipart.multipart").warning("Skipping data after last boundary")
        logging.getLogger("spielerseite.konto").warning("Probe %s", "Seite")
        for h in zustand.neu()[0] + zustand.neu()[1]:
            h.flush()
        # Jede genau einmal, und jede in ihrer Datei: die der Seite nicht ein zweites Mal
        # über die Wurzel.
        assert [z.split(" ", 3)[3] for z in _zeilen(datei)] == ["spielerseite.konto: Probe Seite"]
        assert [z.split(" ", 3)[3] for z in _zeilen(bibliotheken)] == [
            "python_multipart.multipart: Skipping data after last boundary"]
    finally:
        zustand.zurueck()
    assert wurzel.handlers == zustand.vorher[3] and wurzel.level == zustand.vorher[4]


def test_ein_schwall_fremder_warnungen_rollt_seite_log_nicht(tmp_path):
    """Fund R2-betrieb-1: python_multipart warnt je Anfrage mit Daten nach der Schlussgrenze,
    geparst noch vor der Bremse. Teilten sich Seite und Wurzel einen Handler, rollte ein
    Besucher damit seite.log und seite.log.1 voll, und die Meldung der Bremse wäre fort."""
    zustand = _Zustand()
    datei = tmp_path / "seite.log"
    bibliotheken = tmp_path / "bibliotheken.log"
    handler = main.richte_protokoll_ein(datei)
    vorher = "Bremse: Probe - die Code-Eingabe ist fuer alle gesperrt"
    nachher = "Bremse: Probe - danach"
    try:
        assert handler is not None
        logging.getLogger("spielerseite.bremse").warning(vorher)
        fremd = logging.getLogger("python_multipart.multipart")
        satz = "Skipping data after last boundary " + "x" * 900
        # Mehr als das Doppelte dessen, was seite.log samt Vorgängerdatei fasst.
        fasst = main.PROTOKOLL_GROESSE * (main.PROTOKOLL_VORGAENGER + 1)
        anzahl = 2 * fasst // len(satz) + 100
        for _ in range(anzahl):
            fremd.warning(satz)
        logging.getLogger("spielerseite.bremse").warning(nachher)
        for h in zustand.neu()[0] + zustand.neu()[1]:
            h.flush()
        assert anzahl * len(satz) > 2 * fasst
        # seite.log ist nicht gerollt, und beide Zeilen der Seite stehen darin - sonst nichts.
        assert not datei.with_name("seite.log.1").exists()
        assert [z.split(" ", 3)[3] for z in _zeilen(datei)] == [
            "spielerseite.bremse: " + vorher, "spielerseite.bremse: " + nachher]
        # Der Schwall ist wirklich angekommen: bibliotheken.log ist gerollt, hält seine
        # Grenze, und mehr als eine Vorgängerdatei gibt es nicht.
        vorgaenger = bibliotheken.with_name("bibliotheken.log.1")
        assert vorgaenger.exists() and not bibliotheken.with_name("bibliotheken.log.2").exists()
        for f in (bibliotheken, vorgaenger):
            assert 0 < f.stat().st_size <= main.BIBLIOTHEKEN_GROESSE, f
        fremde_zeilen = _zeilen(bibliotheken) + _zeilen(vorgaenger)
        assert len(fremde_zeilen) > 1000
        assert all(" python_multipart.multipart: Skipping data" in z for z in fremde_zeilen)
        assert not [z for z in fremde_zeilen if "spielerseite" in z]
    finally:
        zustand.zurueck()


def test_uvicorn_gibt_nichts_an_die_wurzel_weiter():
    """Sonst stünde jede Zeile von uvicorn ein zweites Mal in seite.log. Gelesen wird nur
    die Vorlage, die uvicorn beim Start einsetzt - am Logging dieses Prozesses ändert die
    Probe nichts."""
    from uvicorn.config import LOGGING_CONFIG

    logger = LOGGING_CONFIG["loggers"]
    assert "root" not in LOGGING_CONFIG and "" not in logger
    assert logger["uvicorn"]["propagate"] is False
    assert logger["uvicorn.access"]["propagate"] is False
    # Jeder weitere Logger von uvicorn liegt unter "uvicorn" und endet dort.
    assert all(name == "uvicorn" or name.startswith("uvicorn.") for name in logger)


def test_ohne_nutzbare_datei_startet_die_seite_trotzdem(tmp_path, caplog):
    caplog.set_level(logging.WARNING, logger="spielerseite")
    seite = logging.getLogger("spielerseite")
    vorher = list(seite.handlers)
    besetzt = tmp_path / "eine-datei"
    besetzt.write_text("x", encoding="utf-8")
    wurzel = list(logging.getLogger().handlers)
    assert main.richte_protokoll_ein(besetzt / "seite.log") is None
    assert seite.handlers == vorher and seite.propagate is True
    assert logging.getLogger().handlers == wurzel
    # Fund R4-dp-1: Nur Warnungen und Fehler gehen dann nach stderr; die INFO-Zeilen der
    # Seite gehen verloren - die Zeile sagt nicht mehr "die Meldungen".
    zeilen = [r.getMessage() for r in caplog.records if "Protokolldatei" in r.getMessage()]
    assert len(zeilen) == 1
    assert re.fullmatch(r"Protokolldatei nicht nutzbar \(\w+\) - nur Warnungen und Fehler gehen "
                        r"nach stderr", zeilen[0]), zeilen


def test_ohne_nutzbare_bibliotheksdatei_bleibt_seite_log(tmp_path):
    """Lässt sich nur bibliotheken.log nicht öffnen, hängt an der Wurzel nichts an (die
    fremden Warnungen gehen wie bisher nach stderr), seite.log aber steht und sagt es."""
    zustand = _Zustand()
    (tmp_path / "bibliotheken.log").mkdir()           # ein Ordner statt einer Datei
    datei = tmp_path / "seite.log"
    handler = main.richte_protokoll_ein(datei)
    try:
        assert isinstance(handler, RotatingFileHandler)
        an_seite, an_wurzel = zustand.neu()
        assert an_seite == [handler] and an_wurzel == []
        handler.flush()
        assert [z.split(" ", 3)[3] for z in _zeilen(datei)] == [
            "spielerseite: bibliotheken.log nicht nutzbar (PermissionError) - die Warnungen "
            "fremder Bibliotheken gehen nach stderr"]
    finally:
        zustand.zurueck()


def test_programmfehler_steht_nur_mit_art_und_stelle_in_seite_log(tmp_path):
    """Der Fehlerfang in ``Kopfzeilen``: in seite.log nur Methode, Schablone der Route, Art
    und Stelle - nicht die Meldung der Ausnahme (sie trüge etwa eine Adresse aus der
    Bremse), kein Traceback und nicht der aufgerufene Pfad samt Abfrage. Ohne Route (hier
    ein Mount wie ``/statisch``) steht gar kein Pfad da. Die Antwort bleibt 500."""
    zustand = _Zustand()
    datei = tmp_path / "seite.log"
    handler = main.richte_protokoll_ein(datei)
    try:
        assert handler is not None
        a = baue()

        def kaputt(wert: str) -> None:
            raise KeyError("203.0.113.7")

        async def roh(scope, receive, send) -> None:
            raise KeyError("203.0.113.7")

        a.app.add_api_route("/kaputt/{wert}", kaputt, methods=["GET"])
        a.app.mount("/roh", roh)
        client = a.neuer_client(fehler_durchreichen=False)
        for pfad in ("/kaputt/geheim-4711?code=ABCD-2345", "/roh/geheim-4711?code=ABCD-2345"):
            antwort = client.get(pfad)
            assert antwort.status_code == 500, pfad
            assert antwort.text == SATZ_PROGRAMMFEHLER, pfad
            _kopf_pruefen(antwort, pfad)
        handler.flush()
        # Die Stelle aus der Probe selbst: die Zeile unter dem def.
        hier = Path(__file__).name + ":"
        stelle_route = hier + str(kaputt.__code__.co_firstlineno + 1)
        stelle_roh = hier + str(roh.__code__.co_firstlineno + 1)
        # Ohne Zeitstempel; eine Zeile ohne ihn (etwa eines Tracebacks) bleibt ganz.
        zeilen = [z.split(" ", 2)[-1] for z in _zeilen(datei)]
        assert zeilen == [
            "ERROR spielerseite: Programmfehler bei GET /kaputt/{wert}: KeyError bei "
            + stelle_route,
            "ERROR spielerseite: Programmfehler bei GET (keine Route): KeyError bei "
            + stelle_roh]
        text = datei.read_text(encoding="utf-8")
        for verboten in ("203.0.113", "geheim-4711", "ABCD-2345", "code=", "Traceback"):
            assert verboten not in text, verboten
    finally:
        zustand.zurueck()
