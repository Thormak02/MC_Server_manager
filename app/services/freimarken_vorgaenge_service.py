"""Vorgaenge des Plugins lesen: Streitfaelle, Gedenk-Antraege, Stadtfeste [Teil 5/6 P1].

NUR LESEN - Muster ``freimarken_spieldaten_service``: Der Weg hinein ist
``freimarken_db_service.frage``, und der weist jede Abfrage ab, die nicht mit SELECT
beginnt. Entschieden wird im Spiel (``/auftrag entscheiden``, Gedenk-Freigabe, Absage
eines Festes) - hier steht nur, was offen ist und was entschieden wurde.

Die UUID bleibt der Schluessel, der Name nur die Beschriftung: ``spieldaten.namen`` und
``spieldaten.beschriftung`` sind die EINE Stelle, die Namen holt (Rueckfall: die ersten
acht Zeichen der Kennung). Zeiten kommen als UTC (``fdb.frage`` kennzeichnet sie).

Die Spalten stehen in Datenbank.java: ``auftraege`` (Schritt 91), ``gedenken``
(Schritte 99, 101, 103), ``stadtfeste`` (Schritt 102). Die Zustaende in Auftrag.java,
Gedenkablage.java und Festablage.java. Ein unbekannter Zustand erscheint mit seinem
Rohwert in Klammern, statt still durchzufallen.
"""
from __future__ import annotations

from typing import Any

from app.models.server import Server
from app.services import freimarken_db_service as fdb
from app.services import freimarken_spieldaten_service as spieldaten

GRENZE = spieldaten.GRENZE

# Auftrag.Zustand: nur die beiden Zustaende eines Streits [A13].
STREIT_ZUSTAENDE = {
    "streit": "offen (wartet auf das Team)",
    "entschieden": "entschieden",
}

# Gedenkablage: BEANTRAGT, STEHT, ABGELEHNT, ENTFERNT.
GEDENK_ZUSTAENDE = {
    "beantragt": "beantragt (wartet auf das Team)",
    "steht": "steht",
    "abgelehnt": "abgelehnt",
    "entfernt": "entfernt",
}

# Gedenkwerte: TAFEL, STATUE.
GEDENK_ARTEN = {"tafel": "Gedenktafel", "statue": "Statue"}

# Festablage: GEPLANT, LAEUFT, VORBEI, ABGESAGT.
FEST_ZUSTAENDE = {
    "geplant": "geplant",
    "laeuft": "laeuft",
    "vorbei": "vorbei",
    "abgesagt": "abgesagt",
}


def _wort(tafel: dict[str, str], roh: Any) -> str:
    schluessel = str(roh or "")
    return tafel.get(schluessel) or "(" + schluessel + ")"


def streitfaelle(server: Server, *, grenze: int = GRENZE) -> list[dict[str, Any]]:
    """Dienstauftraege im Streit oder entschieden - offene zuerst, sonst neueste zuerst."""
    zeilen = fdb.frage(
        server,
        "SELECT id, geber, nehmer, text, belohnung, rest, gebuehr, zustand, eingestellt, "
        "frist, fertig_am, entschieden_von, vermerk FROM auftraege "
        "WHERE zustand = 'streit' OR zustand = 'entschieden' "
        "ORDER BY CASE WHEN zustand = 'streit' THEN 0 ELSE 1 END, fertig_am DESC, id DESC "
        "LIMIT :grenze", {"grenze": grenze}, grenze=grenze)
    bekannt = spieldaten.namen(server) if zeilen else {}
    return [{
        **z,
        "offen": str(z.get("zustand") or "") == "streit",
        "zustand_wort": _wort(STREIT_ZUSTAENDE, z.get("zustand")),
        "geber_name": spieldaten.beschriftung(z.get("geber"), bekannt),
        "nehmer_name": spieldaten.beschriftung(z.get("nehmer"), bekannt),
        "entschieden_von_name": (spieldaten.beschriftung(z.get("entschieden_von"), bekannt)
                                 if z.get("entschieden_von") else ""),
    } for z in zeilen]


def gedenk_antraege(server: Server, *, grenze: int = GRENZE) -> list[dict[str, Any]]:
    """Alle Gedenk-Antraege - beantragte zuerst, sonst neueste zuerst."""
    zeilen = fdb.frage(
        server,
        "SELECT id, art, stifter, vorlage, text, preis, platz, zustand, beantragt, "
        "entschieden, entschieden_von, grund FROM gedenken "
        "ORDER BY CASE WHEN zustand = 'beantragt' THEN 0 ELSE 1 END, beantragt DESC, id DESC "
        "LIMIT :grenze", {"grenze": grenze}, grenze=grenze)
    bekannt = spieldaten.namen(server) if zeilen else {}
    return [{
        **z,
        "offen": str(z.get("zustand") or "") == "beantragt",
        "art_wort": _wort(GEDENK_ARTEN, z.get("art")),
        "zustand_wort": _wort(GEDENK_ZUSTAENDE, z.get("zustand")),
        "stifter_name": spieldaten.beschriftung(z.get("stifter"), bekannt),
        "entschieden_von_name": (spieldaten.beschriftung(z.get("entschieden_von"), bekannt)
                                 if z.get("entschieden_von") else ""),
        "grund": z.get("grund") or "",
    } for z in zeilen]


def feste(server: Server, *, grenze: int = GRENZE) -> list[dict[str, Any]]:
    """Alle Stadtfeste - laufende und geplante zuerst, sonst neuester Beginn zuerst.

    ``stadt`` ist der Name zur Zeit der Buchung (so speichert ihn das Plugin), ``kasse``
    die Kennung des Stadtkontos.
    """
    zeilen = fdb.frage(
        server,
        "SELECT id, kasse, stadt, paket, preis, welt, x, y, z, beginn, ende, zustand, termin "
        "FROM stadtfeste ORDER BY CASE WHEN zustand = 'laeuft' THEN 0 "
        "WHEN zustand = 'geplant' THEN 1 ELSE 2 END, beginn DESC, id DESC LIMIT :grenze",
        {"grenze": grenze}, grenze=grenze)
    return [{
        **z,
        "offen": str(z.get("zustand") or "") in ("geplant", "laeuft"),
        "zustand_wort": _wort(FEST_ZUSTAENDE, z.get("zustand")),
        "ort": (str(z.get("welt") or "") + " " + str(z.get("x")) + " " + str(z.get("y"))
                + " " + str(z.get("z"))),
    } for z in zeilen]


def offene_zahlen(server: Server) -> dict[str, int]:
    """Offene Streitfaelle und Gedenk-Antraege fuer die Uebersicht - gezaehlt von der
    Datenbank, ohne die Listen und ohne Namen. Wirft ``FreimarkenDbFehler``."""
    zeilen = fdb.frage(
        server,
        "SELECT (SELECT COUNT(*) FROM auftraege WHERE zustand = 'streit') AS streitfaelle, "
        "(SELECT COUNT(*) FROM gedenken WHERE zustand = 'beantragt') AS gedenken",
        grenze=1)
    erste = zeilen[0] if zeilen else {}
    return {name: int(erste.get(name) or 0) for name in ("streitfaelle", "gedenken")}


def stand(server: Server) -> dict[str, Any]:
    """Alle drei Listen, die Zahl der offenen je Liste und ob eine Liste abgeschnitten ist.

    Wirft ``FreimarkenDbFehler``.

    DIE GRENZE WIRD GENANNT (Befund Pruefer 24, Muster Blockbuch): Gedenken und Feste
    lesen die ganze Geschichte, und eine Liste, die bei GRENZE Zeilen still endet, liest
    sich wie vollstaendig. Gefragt wird darum eine Zeile MEHR als gezeigt wird - so ist
    ``abgeschnitten`` belegt und nicht an ``len >= GRENZE`` geraten (genau GRENZE Treffer
    waeren sonst ein Rest, den es nicht gibt). Die offenen stehen zuerst; bei mehr als
    GRENZE offenen ist auch deren Zahl nur eine Untergrenze, das sagt die Vorlage.
    """
    listen = {
        "streitfaelle": streitfaelle(server, grenze=GRENZE + 1),
        "gedenken": gedenk_antraege(server, grenze=GRENZE + 1),
        "feste": feste(server, grenze=GRENZE + 1),
    }
    abgeschnitten = {name: len(zeilen) > GRENZE for name, zeilen in listen.items()}
    listen = {name: zeilen[:GRENZE] for name, zeilen in listen.items()}
    return {
        **listen,
        "grenze": GRENZE,
        "abgeschnitten": abgeschnitten,
        "offen": {name: sum(1 for z in zeilen if z["offen"]) for name, zeilen in listen.items()},
    }
