"""Die Vorlagen - Jinja2 mit eingeschaltetem Autoescape.

Autoescape ist hier TRAGEND: Spielernamen, Meldegründe und später Stadtbeschreibungen
kommen von Spielern und sind nicht vertrauenswürdig (Plan 12b.5). Darum baut die Seite
ihre Umgebung selbst und schaltet es ausdrücklich ein, statt sich auf eine Vorgabe zu
verlassen. Eine Probe hält fest, dass keine Vorlage ``|safe`` oder ``autoescape false``
benutzt.

Jede Seite rendert über ``zeige``; dort kommen die Werte hinein, die der Rahmen
(``base.html``) braucht: Seitenname, Impressum, ob ein Sitzungscookie da ist und ob die
Auskunft an ist (der gemerkte Stand ``Laufzeit.auskunft_an``, keine Abfrage).
"""
from __future__ import annotations

from pathlib import Path
from typing import Any

import jinja2
from fastapi.templating import Jinja2Templates
from starlette.requests import Request
from starlette.responses import HTMLResponse

from spielerseite import bilder
from spielerseite.anzeige import filter_fuer
from spielerseite.einstellungen import Einstellungen
from spielerseite.laufzeit import von
from spielerseite.sitzung import COOKIE

VORLAGEN = Path(__file__).resolve().parent / "vorlagen"


def baue_vorlagen(einstellungen: Einstellungen) -> Jinja2Templates:
    umgebung = jinja2.Environment(
        loader=jinja2.FileSystemLoader(str(VORLAGEN)),
        autoescape=True,
        undefined=jinja2.StrictUndefined,
        trim_blocks=True,
        lstrip_blocks=True,
    )
    umgebung.filters.update(filter_fuer(einstellungen.zone))
    # Bilder nur über geprüfte Schlüssel (bilder.py); die Vorlage setzt den festen Präfix.
    umgebung.globals.update(ortsbild=bilder.hole, titelbild=bilder.titel,
                            bild_zum_ort=bilder.zum_ort)
    # Stand des Stylesheets im Verweis: Nach einer Aenderung holt der Browser die neue Fassung
    # statt einer alten aus seinem Zwischenspeicher.
    umgebung.globals["css_stand"] = _css_stand()
    return Jinja2Templates(env=umgebung)


def _css_stand() -> str:
    try:
        return str(int((VORLAGEN.parent / "statisch" / "css" / "seite.css").stat().st_mtime))
    except OSError:
        return "0"


def zeige(request: Request, vorlage: str, *, status_code: int = 200,
          **werte: Any) -> HTMLResponse:
    """Rendert eine Seite. Die Navigation sagt "Profil", sobald ein Sitzungscookie da ist -
    ob es noch gilt, prüft erst ``/profil`` (so kostet keine öffentliche Seite eine
    Datenbankabfrage)."""
    laufzeit = von(request)
    einstellungen = laufzeit.einstellungen
    kontext: dict[str, Any] = {
        "seitenname": einstellungen.seitenname,
        "impressum": "/impressum",
        "angemeldet": bool(request.cookies.get(COOKIE)),
        # Der Eintrag "Auskunft" in der Navigation - aus dem Arbeitsspeicher, nie eine Abfrage.
        "auskunft_an": laufzeit.auskunft_an,
        "pfad": request.url.path,
        "titel": "",
        "fehler": "",
    }
    kontext.update(werte)
    return laufzeit.vorlagen.TemplateResponse(request, vorlage, kontext,
                                              status_code=status_code)
