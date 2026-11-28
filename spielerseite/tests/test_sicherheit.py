"""Kopfzeilen auf jeder Antwort und die Same-Origin-Prüfung für jeden POST."""
from __future__ import annotations

import pytest
from fastapi.routing import APIRoute

from spielerseite import verknuepfung as V
from spielerseite.sicherheit import CSP, SATZ_FREMD, SATZ_PROGRAMMFEHLER
from spielerseite.tests.hilfen import ADRESSE, FREMD, SPIELER_A, baue, sende, verknuepfe

ERWARTET = {
    "content-security-policy":
        "default-src 'self'; frame-ancestors 'none'; form-action 'self'; base-uri 'none'",
    "x-content-type-options": "nosniff",
    "referrer-policy": "same-origin",
}

# Die GET-Seiten dieses Bauabschnitts - gegen die NAMEN geprüft, nicht gegen "nicht leer".
GET_SEITEN = {"/", "/datenschutz", "/verknuepfen", "/profil", "/meldungen"}


def _kopf_pruefen(antwort, was: str) -> None:
    for name, wert in ERWARTET.items():
        assert antwort.headers.get(name) == wert, (was, name)


def test_csp_wie_festgelegt():
    assert CSP == ERWARTET["content-security-policy"]


def test_kopfzeilen_auf_jeder_get_seite():
    a = baue()
    seiten = {r.path for r in a.app.routes
              if isinstance(r, APIRoute) and "GET" in r.methods and "{" not in r.path}
    assert seiten == GET_SEITEN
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
    for pfad in ("/profil", "/meldungen", "/verknuepfen"):          # ohne Sitzung
        assert a.client.get(pfad).headers.get("cache-control") == "private, no-store", pfad
    verknuepfe(a, SPIELER_A)
    for pfad in ("/profil", "/meldungen"):                           # mit Sitzung
        antwort = a.client.get(pfad)
        assert antwort.status_code == 200
        assert antwort.headers.get("cache-control") == "private, no-store", pfad
    assert sende(a.client, "/abmelden").headers.get("cache-control") == "private, no-store"
    # Gegenrichtung: öffentliche Seiten tragen die Kopfzeile nicht.
    for pfad in ("/", "/datenschutz"):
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
    assert sende(a.client, "/verknuepfen", {"code": "ABCD-2345"},
                 origin="https://testserver").status_code == 403
    assert sende(a.client, "/verknuepfen", {"code": "ABCD-2345"},
                 origin="https://andere.probe").status_code == 400
