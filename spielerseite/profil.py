"""Was ein verknüpfter Spieler über sich sieht - gelesen aus dem Spielschema.

JEDE Abfrage trägt ``:ich``, und ``ich`` ist IMMER die Kennung aus der Sitzung - nie ein
Wert aus der Anfrage. Die Spalten sind in ``Datenbank.java`` des Plugins nachgesehen
(Schemaschritte in Klammern):

- ``anmeldungen.angenommen_am`` (34) - "dabei seit": die Annahme der Regeln.
- ``spielzeit`` (9, 11) - ``tag`` ist ein ORTSDATUM unter der Zone des Plugins; "heute"
  wird darum in ``FMS_ZEITZONE`` gerechnet. Vorlage: ``MariaSpielzeit.LESEN``.
- ``raenge`` (31) - KEINE Zeile heißt unterste Stufe.
- ``kassen`` (3) und ``goldkassen`` (32) - getrennt, nie addiert. Ein fehlendes Konto
  ist "keins" und nicht 0.
- ``berufe`` (10) mit ``zustand = 'aktiv'``. Stufen gibt es nicht.
- ``parzellen`` (1, 4, 19, 24, 28): Parzellen und Gruppen; die Kinder einer Gruppe tragen
  ``eltern_id`` und zählen zur Gruppe. Freistädte mit ``zustand = 'aktiv'``. Inseln sind
  ``werder`` (Hafenwerder) und ``wolke`` (Wolkenwerder).
- ``grundstuecke`` (20) mit dem Namen der Stadt aus ``parzellen``.
- ``wolkeninsel`` (29) für die Punkte, ``wolke_herausforderung`` (30) für die Stufe
  (Zahl der Zeilen).
- ``tagesbonus`` (12) - ``letzter_tag`` ist ein Ortsdatum.

Die Rangfortschritte, Berufsstufen und Mitgliedschaften stehen NICHT in der Datenbank
und darum nicht hier (Plan 12b.6, "Nicht in Schritt 17").
"""
from __future__ import annotations

from datetime import datetime
from typing import Any

from spielerseite.datenbank import Quelle
from spielerseite.einstellungen import Einstellungen
from spielerseite.namen import SQL_NAME, anzeigename
from spielerseite.uhr import ortsdatum

# Höchstens so viele Zeilen je Liste. Gefragt wird eine mehr - mit DERSELBEN Zahl im
# LIMIT und in der Lesefunktion -, damit "gekürzt" gewusst und nicht geraten wird.
LISTE = 100

SQL_DABEI_SEIT = "SELECT angenommen_am FROM anmeldungen WHERE spieler = :ich"

SQL_SPIELZEIT = (
    "SELECT COALESCE(SUM(CASE WHEN tag = :heute THEN sekunden END), 0) AS heute, "
    "COALESCE(SUM(sekunden), 0) AS gesamt, "
    "COALESCE(SUM(CASE WHEN tag = :heute THEN taetig_sekunden END), 0) AS taetig_heute, "
    "COALESCE(SUM(taetig_sekunden), 0) AS taetig_gesamt "
    "FROM spielzeit WHERE spieler = :ich")

SQL_RANG = "SELECT rang, erreicht_am FROM raenge WHERE spieler = :ich"

SQL_MARK = "SELECT mark FROM kassen WHERE spieler = :ich"

SQL_GOLDMARK = "SELECT goldmark FROM goldkassen WHERE spieler = :ich"

SQL_BERUFE = ("SELECT beruf, geaendert_am FROM berufe "
              "WHERE spieler = :ich AND zustand = 'aktiv' ORDER BY beruf LIMIT :grenze")

SQL_PARZELLEN = ("SELECT id, welt, x, z, art, eltern_id, name, erworben_am FROM parzellen "
                 "WHERE eigentuemer = :ich AND art IN ('parzelle', 'gruppe') "
                 "ORDER BY welt, id LIMIT :grenze")

SQL_FREISTAEDTE = ("SELECT id, name, welt, erworben_am FROM parzellen "
                   "WHERE eigentuemer = :ich AND art = 'freistadt' AND zustand = 'aktiv' "
                   "ORDER BY name, id LIMIT :grenze")

SQL_GRUNDSTUECKE = (
    "SELECT g.id, g.welt, g.von_x, g.von_z, g.bis_x, g.bis_z, g.erworben_am, "
    "s.id AS stadt_id, s.name AS stadt "
    "FROM grundstuecke g JOIN parzellen s ON s.id = g.stadt_id "
    "WHERE g.eigentuemer = :ich ORDER BY s.name, g.id LIMIT :grenze")

SQL_INSELN = (
    "SELECT p.id, p.art, p.welt, p.name, p.erworben_am, w.punkte, "
    "(SELECT COUNT(*) FROM wolke_herausforderung h WHERE h.parzelle_id = p.id) AS stufe "
    "FROM parzellen p LEFT JOIN wolkeninsel w ON w.parzelle_id = p.id "
    "WHERE p.eigentuemer = :ich AND p.art IN ('werder', 'wolke') "
    "ORDER BY p.art, p.id LIMIT :grenze")

SQL_TAGESBONUS = "SELECT serie, laengste_serie, letzter_tag FROM tagesbonus WHERE spieler = :ich"

INSELART = {"werder": "Hafenwerder", "wolke": "Wolkenwerder"}


def _liste(quelle: Quelle, sql: str, ich: str) -> tuple[list[dict[str, Any]], bool]:
    """Eine Liste mit "gekürzt"-Merker. LIMIT und Lesegrenze sind DIESELBE Zahl."""
    grenze = LISTE + 1
    zeilen = quelle.frage(sql, {"ich": ich, "grenze": grenze}, grenze=grenze)
    return zeilen[:LISTE], len(zeilen) > LISTE


def _eine(quelle: Quelle, sql: str, werte: dict[str, Any]) -> dict[str, Any] | None:
    zeilen = quelle.frage(sql, werte, grenze=1)
    return zeilen[0] if zeilen else None


def _zahl(wert: Any) -> int:
    # SUM liefert bei MariaDB ein Decimal.
    return int(wert or 0)


def lies_profil(quelle: Quelle, ich: str, *, jetzt: datetime,
                einstellungen: Einstellungen) -> dict[str, Any]:
    """Alles für die Profilseite. Ein DatenFehler geht an den Aufrufer."""
    heute = ortsdatum(jetzt, einstellungen.zone)
    gekuerzt: list[str] = []

    name = _eine(quelle, SQL_NAME, {"ich": ich})
    dabei = _eine(quelle, SQL_DABEI_SEIT, {"ich": ich})
    zeit = _eine(quelle, SQL_SPIELZEIT, {"ich": ich, "heute": heute}) or {}
    rang = _eine(quelle, SQL_RANG, {"ich": ich})
    mark = _eine(quelle, SQL_MARK, {"ich": ich})
    gold = _eine(quelle, SQL_GOLDMARK, {"ich": ich})
    bonus = _eine(quelle, SQL_TAGESBONUS, {"ich": ich})

    berufe, mehr = _liste(quelle, SQL_BERUFE, ich)
    if mehr:
        gekuerzt.append("Berufe")

    parzellen_roh, mehr = _liste(quelle, SQL_PARZELLEN, ich)
    if mehr:
        gekuerzt.append("Parzellen")
    gruppen = {z["id"] for z in parzellen_roh if z.get("art") == "gruppe"}
    felder: dict[Any, int] = {}
    for z in parzellen_roh:
        if z.get("eltern_id") in gruppen:
            felder[z["eltern_id"]] = felder.get(z["eltern_id"], 0) + 1
    parzellen = []
    for z in parzellen_roh:
        if z.get("eltern_id") in gruppen:
            continue  # zählt zu ihrer Gruppe
        ist_gruppe = z.get("art") == "gruppe"
        parzellen.append({
            "welt": z.get("welt") or "",
            "name": z.get("name") or "",
            "gruppe": ist_gruppe,
            "felder": felder.get(z["id"], 0) if ist_gruppe else 1,
            "stelle": (str(z["x"]) + "/" + str(z["z"])
                       if z.get("x") is not None and z.get("z") is not None else ""),
            "seit": z.get("erworben_am"),
        })

    staedte, mehr = _liste(quelle, SQL_FREISTAEDTE, ich)
    if mehr:
        gekuerzt.append("Freistädte")
    grundstuecke, mehr = _liste(quelle, SQL_GRUNDSTUECKE, ich)
    if mehr:
        gekuerzt.append("Grundstücke")
    inseln_roh, mehr = _liste(quelle, SQL_INSELN, ich)
    if mehr:
        gekuerzt.append("Inseln")

    inseln = [{
        "art": INSELART.get(str(z.get("art")), str(z.get("art") or "")),
        "wolke": z.get("art") == "wolke",
        "welt": z.get("welt") or "",
        "name": z.get("name") or "",
        "seit": z.get("erworben_am"),
        "punkte": _zahl(z.get("punkte")),
        "stufe": _zahl(z.get("stufe")),
    } for z in inseln_roh]

    return {
        "kennung": ich,
        "name": anzeigename(ich, name.get("name") if name else None),
        "dabei_seit": dabei.get("angenommen_am") if dabei else None,
        "spielzeit": {
            "gesamt": _zahl(zeit.get("gesamt")),
            "taetig_gesamt": _zahl(zeit.get("taetig_gesamt")),
            "heute": _zahl(zeit.get("heute")),
            "taetig_heute": _zahl(zeit.get("taetig_heute")),
        },
        "rang": einstellungen.rangname(rang.get("rang") if rang else None),
        "rang_seit": rang.get("erreicht_am") if rang else None,
        "mark": None if mark is None else _zahl(mark.get("mark")),
        "goldmark": None if gold is None else _zahl(gold.get("goldmark")),
        "berufe": [{"beruf": str(z.get("beruf") or ""), "seit": z.get("geaendert_am")}
                   for z in berufe],
        "parzellen": parzellen,
        "staedte": [{"name": z.get("name") or ("Freistadt " + str(z.get("id"))),
                     "welt": z.get("welt") or "", "seit": z.get("erworben_am")}
                    for z in staedte],
        "grundstuecke": [{
            "stadt": z.get("stadt") or ("Freistadt " + str(z.get("stadt_id"))),
            "welt": z.get("welt") or "",
            "zellen": ((_zahl(z.get("bis_x")) - _zahl(z.get("von_x")) + 1)
                       * (_zahl(z.get("bis_z")) - _zahl(z.get("von_z")) + 1)),
            "seit": z.get("erworben_am"),
        } for z in grundstuecke],
        "inseln": inseln,
        "tagesbonus": None if bonus is None else {
            "serie": _zahl(bonus.get("serie")),
            "laengste": _zahl(bonus.get("laengste_serie")),
            "letzter_tag": bonus.get("letzter_tag"),
        },
        "gekuerzt": gekuerzt,
    }
