"""Das Spieler-Wiki - ``GET /wiki`` (Übersicht und Suche ``?q=``) und ``GET /wiki/<seite>``.

Öffentlich, ohne Datenbank: Die Seiten sind Dateien unter ``spielerseite/wiki/``
(Aufbau in ``wikitexte.py``). Eine Adresse wird nur gegen die geladenen Namen geprüft -
nie zu einem Dateipfad zusammengesetzt.
"""
from __future__ import annotations

from fastapi import APIRouter
from starlette.requests import Request
from starlette.responses import HTMLResponse

from spielerseite import wikitexte as W
from spielerseite.darstellung import zeige

router = APIRouter()

SATZ_UNBEKANNT = "Diese Wiki-Seite gibt es nicht. Die Übersicht zeigt alle Seiten."


@router.get("/wiki", response_class=HTMLResponse)
def wiki(request: Request, q: str = "") -> HTMLResponse:
    w = W.lade()
    anfrage = q.strip()[:W.SUCHE_HOECHSTENS_ZEICHEN]
    treffer = W.suche(w, anfrage) if anfrage else None
    return zeige(request, "wiki.html", titel="Wiki", wiki=w, anfrage=anfrage,
                 treffer=treffer)


@router.get("/wiki/{seite}", response_class=HTMLResponse)
def wiki_seite(request: Request, seite: str) -> HTMLResponse:
    w = W.lade()
    s = w.seiten.get(seite) if W.MUSTER_NAME.fullmatch(seite) else None
    if s is None:
        return zeige(request, "fehler.html", titel="Nicht gefunden", status_code=404,
                     satz=SATZ_UNBEKANNT)
    vorige, naechste = w.nachbarn(s.name)
    nachbarschaft = next(k.seiten for k in w.kategorien if k.name == s.kategorie)
    return zeige(request, "wiki_seite.html", titel=s.titel, seite=s, vorige=vorige,
                 naechste=naechste, nachbarschaft=nachbarschaft)
