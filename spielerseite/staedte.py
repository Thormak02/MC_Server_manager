"""Das Städteverzeichnis - jede aktive Freistadt, und je Stadt eine Seite.

Gezeigt wird nur, was die Datenbank schon hat (Plan 12b.6): Name, Besitzer, Gründung,
Stadtbürger, freie Grundstücke und der Regeltext. KEINE Beschreibung, kein Bild, keine
Lage auf der Karte - die kommen später mit Galerie und Meldefunktion, und das Raster in
Blöcke umrechnen kann nur das Plugin.

DIE STADT steht in ``parzellen`` mit ``art = 'freistadt'``; gezeigt werden nur Städte mit
``zustand = 'aktiv'`` (``AKTIVE_STADT``). Eine gekündigte oder verfallene Stadt hat keine
Seite mehr. Das weicht bewusst von ``/freistadt liste`` im Spiel ab, das auch verfallene
nennt: Verfallen ist eine Stadt ohne Bürger, die lange niemand besucht hat (ab Werk 365
Tage, ``freistaedte.verfall.unbesucht-tage``), und dort baut niemand mehr, auch ihr
Besitzer nicht (Plan 16). Das Verzeichnis lädt Besucher und Käufer ein - es schickte sie
in eine Stadt, in der nichts geht. Ihr BESITZER sieht sie in seinem Profil, mit Vermerk
(``profil.SQL_FREISTAEDTE``).

STADTBÜRGER - dieselbe Regel wie ``Stadtbuergerschaft`` im Plugin, an EINER Stelle
(``BUERGERZAHL`` und ``KEIN_STADTBESITZER``): Bürger ist, wem in der Stadt ein Grundstück
GEHÖRT (``grundstuecke.eigentuemer``), jeder nur einmal, und der Stadtbesitzer nicht -
jedes frisch zugeschnittene Grundstück gehört zunächst ihm. Ein Mitbauer ist kein Bürger;
``grundstuecke_mitbauer`` wird darum gar nicht gelesen. Die Bürgerliste ist geordnet wie
im Plugin: nach dem ältesten Grundstück, bei Gleichstand nach der Kennung.

FREIE GRUNDSTÜCKE sind die mit ``angebotspreis IS NOT NULL``. NULL heißt "nicht zu
verkaufen", 0 heißt "verschenkt" - zwei verschiedene Dinge (Datenbank.java, Schritt 22).
Geordnet nach Preis, dann nach Nummer, wie ``MariaGrundstuecke.LESEN_ANGEBOTE``.

DER REGELTEXT (``parzellen.regeln``, Schritt 26) ist EINE Zeile Klartext mit höchstens 256
Zeichen, im Spiel mit ``/freistadt regeln <text>`` gesetzt und dort als Text eingesetzt,
nicht als Formatierung. NULL heißt "noch keine Regeln". Er kommt vom Stadtbesitzer und ist
nicht vertrauenswürdig: Die Vorlage maskiert ihn wie jeden Namen.
"""
from __future__ import annotations

from datetime import datetime
from typing import Any

from spielerseite.abzeichen import abzeichen_fuer
from spielerseite.einstellungen import Einstellungen
from spielerseite.klartext import anzeigetext
from spielerseite.namen import oeffentliche_namen

# Welche Stadt überhaupt erscheint - in jedem Satz, der Städte zeigt oder zählt.
AKTIVE_STADT = "s.art = 'freistadt' AND s.zustand = 'aktiv'"

# Wer kein Bürger seiner eigenen Stadt ist (Stadtbuergerschaft.istBuerger).
KEIN_STADTBESITZER = "g.eigentuemer <> s.eigentuemer"

# Die Zahl der Stadtbürger der Stadt ``s`` - für das Verzeichnis und die Rangliste.
BUERGERZAHL = ("(SELECT COUNT(DISTINCT g.eigentuemer) FROM grundstuecke g "
               "WHERE g.stadt_id = s.id AND " + KEIN_STADTBESITZER + ")")

SQL_STAEDTE = (
    "SELECT s.id, s.name, s.eigentuemer, s.erworben_am, " + BUERGERZAHL + " AS buerger, "
    "(SELECT COUNT(a.id) FROM grundstuecke a "
    "WHERE a.stadt_id = s.id AND a.angebotspreis IS NOT NULL) AS frei, "
    "(SELECT MIN(a.angebotspreis) FROM grundstuecke a WHERE a.stadt_id = s.id) AS ab_preis "
    "FROM parzellen s WHERE " + AKTIVE_STADT + " ORDER BY s.name, s.id LIMIT :grenze")

SQL_STADT = ("SELECT s.id, s.name, s.eigentuemer, s.erworben_am, s.regeln FROM parzellen s "
             "WHERE s.id = :stadt AND " + AKTIVE_STADT)

SQL_STADT_BUERGER = (
    "SELECT g.eigentuemer AS spieler, COUNT(g.id) AS grundstuecke, "
    "MIN(g.erworben_am) AS seit "
    "FROM grundstuecke g JOIN parzellen s ON s.id = g.stadt_id "
    "WHERE s.id = :stadt AND " + AKTIVE_STADT + " AND " + KEIN_STADTBESITZER + " "
    "GROUP BY g.eigentuemer ORDER BY seit, g.eigentuemer LIMIT :grenze")

SQL_STADT_ANGEBOTE = (
    "SELECT g.id, g.eigentuemer, g.von_x, g.von_z, g.bis_x, g.bis_z, g.angebotspreis "
    "FROM grundstuecke g WHERE g.stadt_id = :stadt AND g.angebotspreis IS NOT NULL "
    "ORDER BY g.angebotspreis, g.id LIMIT :grenze")


def _zahl(wert: Any) -> int:
    return int(wert or 0)


def _zellen(zeile: dict[str, Any]) -> int:
    # Von und bis zählen beide mit (Zellquader.zellen).
    return ((_zahl(zeile.get("bis_x")) - _zahl(zeile.get("von_x")) + 1)
            * (_zahl(zeile.get("bis_z")) - _zahl(zeile.get("von_z")) + 1))


def stadtname(zeile: dict[str, Any]) -> str:
    return str(zeile.get("name") or ("Freistadt " + str(zeile.get("id"))))


def lies_verzeichnis(leser: Any, *, hoechstens: int, stichzeit: datetime,
                     einstellungen: Einstellungen) -> tuple[list[dict[str, Any]], bool]:
    """Alle aktiven Freistädte nach Namen, und ob die Liste gekürzt ist."""
    grenze = hoechstens + 1
    zeilen = leser.frage(SQL_STAEDTE, {"grenze": grenze}, grenze=grenze)
    gekuerzt = len(zeilen) > hoechstens
    zeilen = zeilen[:hoechstens]
    namen = oeffentliche_namen(leser, [z.get("eigentuemer") for z in zeilen], einstellungen)
    abzeichen = abzeichen_fuer(leser, [z.get("eigentuemer") for z in zeilen], jetzt=stichzeit,
                               einstellungen=einstellungen)
    return [{
        "id": z.get("id"),
        "name": stadtname(z),
        "besitzer": namen.get(str(z.get("eigentuemer") or ""), ""),
        "besitzer_abzeichen": abzeichen.get(str(z.get("eigentuemer") or ""), ""),
        "gegruendet": z.get("erworben_am"),
        "buerger": _zahl(z.get("buerger")),
        "frei": _zahl(z.get("frei")),
        "ab_preis": None if z.get("ab_preis") is None else _zahl(z.get("ab_preis")),
    } for z in zeilen], gekuerzt


def lies_stadt(leser: Any, nummer: int, *, hoechstens: int, stichzeit: datetime,
               einstellungen: Einstellungen) -> dict[str, Any] | None:
    """Eine Stadt mit Bürgern und Angeboten - oder None, wenn es sie (aktiv) nicht gibt."""
    kopf = leser.frage(SQL_STADT, {"stadt": nummer}, grenze=1)
    if not kopf:
        return None
    stadt = kopf[0]
    grenze = hoechstens + 1
    buerger = leser.frage(SQL_STADT_BUERGER, {"stadt": nummer, "grenze": grenze},
                          grenze=grenze)
    angebote = leser.frage(SQL_STADT_ANGEBOTE, {"stadt": nummer, "grenze": grenze},
                           grenze=grenze)
    gekuerzt = []
    if len(buerger) > hoechstens:
        gekuerzt.append("Stadtbürger")
    if len(angebote) > hoechstens:
        gekuerzt.append("Grundstücke")
    buerger, angebote = buerger[:hoechstens], angebote[:hoechstens]
    kennungen = ([stadt.get("eigentuemer")] + [z.get("spieler") for z in buerger]
                 + [z.get("eigentuemer") for z in angebote])
    namen = oeffentliche_namen(leser, kennungen, einstellungen)
    abzeichen = abzeichen_fuer(leser, kennungen, jetzt=stichzeit, einstellungen=einstellungen)
    besitzer = str(stadt.get("eigentuemer") or "")
    regeln = anzeigetext(stadt.get("regeln"))
    return {
        "id": stadt.get("id"),
        "name": stadtname(stadt),
        "besitzer": namen.get(besitzer, ""),
        "besitzer_abzeichen": abzeichen.get(besitzer, ""),
        "gegruendet": stadt.get("erworben_am"),
        "regeln": regeln,
        # Ohne "seit": Das älteste Grundstück ordnet nur. Ein Kauf setzt erworben_am neu,
        # und "Bürger seit" wäre daraus nicht ehrlich zu lesen (Stadtbuergerschaft.Buerger).
        "buerger": [{
            "name": namen.get(str(z.get("spieler") or ""), ""),
            "abzeichen": abzeichen.get(str(z.get("spieler") or ""), ""),
            "grundstuecke": _zahl(z.get("grundstuecke")),
        } for z in buerger],
        "angebote": [{
            "nummer": z.get("id"),
            "zellen": _zellen(z),
            "preis": _zahl(z.get("angebotspreis")),
            "anbieter": namen.get(str(z.get("eigentuemer") or ""), ""),
            "anbieter_abzeichen": abzeichen.get(str(z.get("eigentuemer") or ""), ""),
            "von_der_stadt": str(z.get("eigentuemer") or "") == besitzer,
        } for z in angebote],
        "gekuerzt": gekuerzt,
    }
