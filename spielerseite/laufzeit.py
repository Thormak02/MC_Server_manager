"""Was eine Seite zur Laufzeit braucht - an EINER Stelle, in ``app.state.laufzeit``.

Die Proben bauen die App mit einer eigenen Uhr und einer Attrappe der Datenquelle
(``create_app(einstellungen, quelle=..., uhr=...)``); die Seiten holen sich beides über
``von(request)`` und kennen keinen anderen Weg.
"""
from __future__ import annotations

from dataclasses import dataclass

from fastapi.templating import Jinja2Templates
from starlette.requests import Request

from spielerseite.bremse import Bremse
from spielerseite.datenbank import Quelle
from spielerseite.einstellungen import Einstellungen
from spielerseite.sitzung import Sitzungen
from spielerseite.uhr import Uhr


@dataclass
class Laufzeit:
    einstellungen: Einstellungen
    quelle: Quelle
    uhr: Uhr
    bremse: Bremse
    sitzungen: Sitzungen
    vorlagen: Jinja2Templates


def von(request: Request) -> Laufzeit:
    return request.app.state.laufzeit
