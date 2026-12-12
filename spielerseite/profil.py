"""Was ein verknüpfter Spieler über sich sieht - gelesen aus dem Spielschema.

JEDE Abfrage trägt ``:ich``, und ``ich`` ist IMMER die Kennung aus der Sitzung - nie ein
Wert aus der Anfrage. Die Spalten sind in ``Datenbank.java`` des Plugins nachgesehen
(Schemaschritte in Klammern):

- "dabei seit" ist der FRÜHESTE belegte Tag: der erste Spieltag (``MIN(spielzeit.tag)``)
  oder, falls früher, die Annahme der Regeln (``anmeldungen.angenommen_am``, 34) als
  Ortsdatum. Die Annahme ALLEIN trägt es nicht: ``MariaAnmeldungen`` überschreibt
  ``angenommen_am``, sobald eine neue Fassung angenommen wird - es ist die Annahme der
  ZULETZT angenommenen Fassung, und "dabei seit" spränge mit jeder Regeländerung nach
  vorn. ``spielzeit`` löscht das Plugin im Betrieb nie (nur ``Datenbank.leereAlles`` der
  Proben). Die Annahme bleibt als zweite Quelle für den Neuling, dessen erste Minuten
  noch nicht geschrieben sind (``Spielzeitwache`` schreibt im Takt).
- ``spielzeit`` (9, 11) - ``tag`` ist ein ORTSDATUM unter der Zone des Plugins; "heute"
  wird darum in ``FMS_ZEITZONE`` gerechnet. Vorlage: ``MariaSpielzeit.LESEN``.
- ``raenge`` (31) - KEINE Zeile heißt unterste Stufe.
- ``kassen`` (3) und ``goldkassen`` (32) - getrennt, nie addiert. Ein fehlendes Konto
  ist "keins" und nicht 0.
- ``berufe`` (10) mit ``zustand = 'aktiv'``; ``berufsstufen`` (80) je Grundberuf (1 Geselle,
  2 Meister, 3 Altmeister; keine Zeile = Stufe 0, abgelegte Berufe behalten ihre Stufe).
- ``parzellen`` (1, 4, 19, 24, 28): Parzellen und Gruppen; die Kinder einer Gruppe tragen
  ``eltern_id`` und zählen zur Gruppe. Die EIGENEN Freistädte in jedem Zustand, mit
  Vermerk: Eine verfallene Stadt bleibt im Spiel Besitz (``staedteVon`` zählt sie gegen
  die Höchstzahl, ``/freistadt liste`` zeigt sie) und wacht auf, sobald ihr Besitzer sie
  betritt (``Freistadtbuch.beleb``). Fehlte sie hier, stünden ihre Grundstücke ohne die
  Stadt da. Das öffentliche Verzeichnis zeigt sie nicht (``staedte.AKTIVE_STADT``).
  Inseln sind ``werder`` (Hafenwerder) und ``wolke`` (Wolkenwerder).
- ``grundstuecke`` (20) mit dem Namen der Stadt aus ``parzellen``.
- ``wolkeninsel`` (29) für die Punkte, ``wolke_herausforderung`` (30) für die Stufe
  (Zahl der Zeilen).
- ``tagesbonus`` (12) - ``letzter_tag`` ist ein Ortsdatum. Die gespeicherte Serie ist
  eine Tatsache BIS ZU diesem Tag, keine laufende: Ob sie heute noch gilt, entscheidet
  ``Serienregel`` im Spiel mit einer frei einstellbaren Lücke. Die Seite rechnet das
  nicht nach (Plan 12b.6: kein zweiter Weg zur selben Regel), sie zeigt "Serie bis zum
  ..." und verweist auf ``/mark``.

- ``hausmiete`` (84) - das gemietete Haus in Altfurt. Die Datenbank kennt nur den
  Schlüssel aus ``hausmiete.haeuser`` der config.yml; den Anzeigenamen nennt
  ``FMS_HAUSNAMEN`` (fehlt er, der Schlüssel mit großem Anfang). Gesperrt ist es wie in
  ``Hausvertrag.gesperrt()``: ``ausfaelle > 0`` (offene Wochen). Gäste (85), Hausschuld (86)
  und Rückbau (93) liest die Seite nicht.
- ``gedenken`` (99, 101, 103) - NUR was steht (``zustand = 'steht'``): Was in der Welt
  steht, ist ohnehin öffentlich. Anträge, Ablehnungen samt ``grund`` und wer entschieden
  hat (``entschieden_von``), liest die Seite nicht.
- ``mitglied_einstellung`` (98) - nur ``tafel``, die Zustimmung zur Stiftertafel (ab Werk
  aus; keine Zeile = aus). Gezeigt nur neben einer laufenden Mitgliedschaft. Auf der Tafel
  steht nur, wer zugestimmt hat UND eine Stufe aus ``FMS_STIFTERTAFEL_STUFEN`` trägt (wie
  ``Stiftertafel`` im Spiel mit ``mitgliedschaft.stiftertafel-stufen``, Vorgabe [stifter]);
  wer ohne gelistete Stufe zugestimmt hat, liest denselben Satz wie im Spiel
  (``stiftertafel.ohne-stufe``), und ihm rät die Seite nicht zu ``/mitglied tafel an``.

- ``ehe`` (110) - NUR die eigene, geschlossene Ehe (``vermerk = 0``): Partner und seit wann.
  Der Scheidungsantrag, der gemeinsame Heimatpunkt und der Scheidungsvermerk (``vermerk = 1``)
  bleiben ungelesen. Der Partner sieht dieselbe Ehe in SEINEM Profil.
- ``fertigkeiten`` (111) - die Erfahrung je Grundberuf; die Stufe rechnet
  ``fertigkeitsstufe`` mit der Kurve aus ``fertigkeit_kurve`` (116), die das Plugin beim Start
  und beim Neuladen schreibt. Fehlt die Zeile oder ist sie nicht lesbar, zeigt die Seite nur
  die Erfahrung (und KEIN "nicht lesbar" - die Erfahrung steht ja).

Die drei Abschnitte Haus, Gestiftet und Stiftertafel (dazu Ehe und Fertigkeiten) fängt die Seite EINZELN ab: Fehlt ein
Leserecht oder eine Tabelle (Plugin oder ``datenbank_einrichten.ps1`` noch nicht nachgezogen),
steht dort "gerade nicht lesbar" statt eines Leer-Satzes, und das übrige Profil bleibt.

Die Rangfortschritte stehen NICHT in der Datenbank und darum nicht hier
(Plan 12b.6, "Nicht in Schritt 17"). Die laufende Mitgliedschaft (Förderer, Stifter) kommt
aus dem EIGENEN Schema: ``mitglieder_spiegel``, geschrieben vom Manager (``abzeichen.py``).
"""
from __future__ import annotations

import logging
from datetime import date, datetime
from typing import Any
from zoneinfo import ZoneInfo

from spielerseite.abzeichen import mitgliedschaft
from spielerseite.datenbank import DatenFehler, Quelle
from spielerseite.einstellungen import Einstellungen
from spielerseite.klartext import anzeigetext
from spielerseite.namen import SQL_NAME, anzeigename
from spielerseite.uhr import ortsdatum

log = logging.getLogger("spielerseite.profil")

# Höchstens so viele Zeilen je Liste. Gefragt wird eine mehr - mit DERSELBEN Zahl im
# LIMIT und in der Lesefunktion -, damit "gekürzt" gewusst und nicht geraten wird.
LISTE = 100

# Ohne GROUP BY gibt MIN immer genau eine Zeile - auch ohne einen Spieltag; die Annahme
# kommt als Unterabfrage mit, damit "dabei seit" EIN Satz bleibt.
SQL_DABEI_SEIT = (
    "SELECT MIN(z.tag) AS erster_tag, "
    "(SELECT a.angenommen_am FROM anmeldungen a WHERE a.spieler = :ich) AS angenommen_am "
    "FROM spielzeit z WHERE z.spieler = :ich")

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

# Berufsstufen (80): je Grundberuf eine Zeile, keine Zeile = Stufe 0. Abgelegte Berufe behalten
# ihre Zeile (die Stufe ruht), darum steht hier jede, nicht nur die der aktiven Berufe.
SQL_BERUFSSTUFEN = ("SELECT beruf, stufe FROM berufsstufen "
                    "WHERE spieler = :ich AND stufe > 0 ORDER BY beruf LIMIT :grenze")

# Die eigene Ehe (110). vermerk = 1 ist keine Ehe, sondern der ungelesene Scheidungsvermerk.
# Der Name des Partners im selben Satz: :ich bleibt die Kennung der Sitzung.
SQL_EHE = ("SELECT e.partner, e.seit, n.name FROM ehe e "
           "LEFT JOIN spielernamen n ON n.spieler = e.partner "
           "WHERE e.spieler = :ich AND e.vermerk = 0")

# Die Fertigkeiten (111): Erfahrung je Grundberuf, eine Zeile erst ab der ersten Erfahrung.
SQL_FERTIGKEITEN = ("SELECT beruf, erfahrung FROM fertigkeiten "
                    "WHERE spieler = :ich AND erfahrung > 0 ORDER BY beruf LIMIT :grenze")

# Die Kurve der Fertigkeitsstufen (116): EINE Zeile, geschrieben vom Plugin.
SQL_FERTIGKEIT_KURVE = ("SELECT basis, zuwachs, hoechststufe FROM fertigkeit_kurve "
                        "WHERE id = 1")

# Die Grenzen wie Fertigkeitsablage.Kurve im Plugin (hoechststufe bis HOECHSTE_STUFE).
KURVE_HOECHSTE_STUFE = 1000

SQL_PARZELLEN = ("SELECT id, welt, x, z, art, eltern_id, name, erworben_am FROM parzellen "
                 "WHERE eigentuemer = :ich AND art IN ('parzelle', 'gruppe') "
                 "ORDER BY welt, id LIMIT :grenze")

# OHNE Bedingung auf zustand - siehe den Kopf: Auch die verfallene Stadt ist seine.
SQL_FREISTAEDTE = ("SELECT id, name, welt, erworben_am, zustand FROM parzellen "
                   "WHERE eigentuemer = :ich AND art = 'freistadt' "
                   "ORDER BY name, id LIMIT :grenze")

SQL_GRUNDSTUECKE = (
    "SELECT g.id, g.welt, g.von_x, g.von_z, g.bis_x, g.bis_z, g.erworben_am, "
    "s.id AS stadt_id, s.name AS stadt "
    "FROM grundstuecke g JOIN parzellen s ON s.id = g.stadt_id "
    "WHERE g.eigentuemer = :ich ORDER BY s.name, g.id LIMIT :grenze")

# COUNT über die Schlüsselspalte statt COUNT(*): Das Leserecht kann spaltenweise vergeben
# sein (lesrechte.json), und dann ist eindeutig, welche Spalte gelesen wird.
SQL_INSELN = (
    "SELECT p.id, p.art, p.welt, p.name, p.erworben_am, w.punkte, "
    "(SELECT COUNT(h.parzelle_id) FROM wolke_herausforderung h "
    "WHERE h.parzelle_id = p.id) AS stufe "
    "FROM parzellen p LEFT JOIN wolkeninsel w ON w.parzelle_id = p.id "
    "WHERE p.eigentuemer = :ich AND p.art IN ('werder', 'wolke') "
    "ORDER BY p.art, p.id LIMIT :grenze")

SQL_TAGESBONUS = "SELECT serie, laengste_serie, letzter_tag FROM tagesbonus WHERE spieler = :ich"

# Nur ob es ein Wappen gibt und wann es zuletzt geaendert wurde (wappen, Schritt 89): das Bild
# selbst liefert wappen.py an einem eigenen Pfad; "geaendert" macht die Adresse neu, wenn es wechselt.
SQL_WAPPEN = "SELECT geaendert FROM wappen WHERE traeger = :ich"

# Das gemietete Haus (84). Ein Spieler hat höchstens eins; die Liste hält trotzdem die Grenze.
SQL_HAUS = ("SELECT haus, schildtext, miete, bezahlt_bis, ausfaelle, gekuendigt, gemietet_am "
            "FROM hausmiete WHERE mieter = :ich ORDER BY haus LIMIT :grenze")

# Gestiftetes, das steht (99) - nie Anträge, Ablehnungsgründe oder wer entschied.
SQL_GEDENKEN = ("SELECT id, art, vorlage, text, entschieden FROM gedenken "
                "WHERE stifter = :ich AND zustand = 'steht' ORDER BY entschieden, id "
                "LIMIT :grenze")

# Die Zustimmung zur Stiftertafel (98); keine Zeile heißt: nicht zugestimmt.
SQL_STIFTERTAFEL = "SELECT tafel FROM mitglied_einstellung WHERE spieler = :ich"

GEDENKART = {"tafel": "Gedenktafel", "statue": "Statue"}

INSELART = {"werder": "Hafenwerder", "wolke": "Wolkenwerder"}

# Was neben einer eigenen Freistadt steht, die nicht aktiv ist. "gekuendigt" setzt bei
# Freistädten heute niemand; steht es doch da, wird es genannt und nicht verschwiegen.
STADTVERMERK = {
    "verfallen": "verfallen – sie wacht wieder auf, sobald du sie betrittst",
    "gekuendigt": "gekündigt",
}


def _liste(quelle: Quelle, sql: str, ich: str) -> tuple[list[dict[str, Any]], bool]:
    """Eine Liste mit "gekürzt"-Merker. LIMIT und Lesegrenze sind DIESELBE Zahl."""
    grenze = LISTE + 1
    zeilen = quelle.frage(sql, {"ich": ich, "grenze": grenze}, grenze=grenze)
    return zeilen[:LISTE], len(zeilen) > LISTE


def _eine(quelle: Quelle, sql: str, werte: dict[str, Any]) -> dict[str, Any] | None:
    zeilen = quelle.frage(sql, werte, grenze=1)
    return zeilen[0] if zeilen else None


def fertigkeitsstufe(kurve: tuple[int, int, int] | None, erfahrung: int) -> int | None:
    """Die Stufe zu einer Erfahrung - wie Fertigkeitswerte.stufe im Plugin; ohne Kurve None."""
    if kurve is None:
        return None
    basis, zuwachs, hoechststufe = kurve
    stufe = 0
    while stufe < hoechststufe:
        s = stufe + 1
        if s * basis + zuwachs * s * (s - 1) // 2 > erfahrung:
            break
        stufe = s
    return stufe


def _kurve(quelle: Quelle) -> tuple[int, int, int] | None:
    """Die Kurve aus fertigkeit_kurve - None ohne Zeile, bei Lesefehler oder ungültigen
    Werten. Ein Fehler hier kostet nur die Stufe, nie den Fertigkeitsabschnitt."""
    try:
        zeile = _eine(quelle, SQL_FERTIGKEIT_KURVE, {})
    except DatenFehler as fehler:
        log.warning("Profil, Fertigkeitskurve nicht lesbar: %s", fehler.genauer)
        return None
    if not zeile:
        return None
    try:
        kurve = (int(zeile["basis"]), int(zeile["zuwachs"]), int(zeile["hoechststufe"]))
    except (KeyError, TypeError, ValueError):
        return None
    basis, zuwachs, hoechststufe = kurve
    if basis < 1 or zuwachs < 0 or not 1 <= hoechststufe <= KURVE_HOECHSTE_STUFE:
        return None
    return kurve


def _abschnitt(name: str, lesen: Any, nicht_lesbar: list[str]) -> Any:
    """Einen der neuen Abschnitte lesen - scheitert er, ist er "nicht lesbar" (None),
    und das übrige Profil bleibt stehen."""
    try:
        return lesen()
    except DatenFehler as fehler:
        log.warning("Profil, Abschnitt %s nicht lesbar: %s", name, fehler.genauer)
        nicht_lesbar.append(name)
        return None


def _stiftertafel(mitglied: dict[str, Any] | None, tafel: dict[str, Any] | None,
                  unlesbar: bool, einstellungen: Einstellungen) -> dict[str, Any] | None:
    """Die Zeile zur Stiftertafel - None ohne laufende Mitgliedschaft (keine Zeile).

    ``zustand``: ``drauf`` (zugestimmt, Stufe gelistet), ``aus`` (Stufe gelistet, nicht
    zugestimmt), ``ohne_stufe`` (Stufe nicht gelistet - mit oder ohne Zustimmung, wie
    ``MitgliedBefehle.ohneStufe`` im Spiel) oder ``unlesbar``.
    """
    if not mitglied:
        return None
    stufen = einstellungen.stiftertafel_stufen
    gelistet = str(mitglied.get("stufe") or "") in stufen
    zugestimmt = bool(tafel and tafel.get("tafel"))
    if unlesbar:
        zustand = "unlesbar"
    elif not gelistet:
        zustand = "ohne_stufe"
    else:
        zustand = "drauf" if zugestimmt else "aus"
    return {"zustand": zustand, "zugestimmt": zugestimmt,
            "stufen": ", ".join(einstellungen.abzeichen(s) for s in stufen)}


def _stand(wert: Any) -> int:
    """Die Änderungszeit als Zahl für die Adresse des Wappens (0, wenn sie kein Zeitpunkt ist)."""
    return int(wert.timestamp() * 1000) if isinstance(wert, datetime) else 0


def _zahl(wert: Any) -> int:
    # SUM liefert bei MariaDB ein Decimal.
    return int(wert or 0)


def _dabei_seit(zeile: dict[str, Any] | None, zone: ZoneInfo) -> date | None:
    """Der früheste belegte Tag - erster Spieltag oder Annahme der Regeln, als Ortsdatum.

    Beide als TAG in der Zone des Plugins: ``spielzeit.tag`` ist schon ein Ortsdatum,
    ``angenommen_am`` ein Zeitpunkt in UTC. Um 00:30 Uhr in Berlin angenommen ist in UTC
    noch der Vortag - verglichen wird darum erst nach dem Umrechnen.
    """
    if not zeile:
        return None
    tage: list[date] = []
    erster = zeile.get("erster_tag")
    if isinstance(erster, datetime):
        tage.append(ortsdatum(erster, zone))
    elif isinstance(erster, date):
        tage.append(erster)
    angenommen = zeile.get("angenommen_am")
    if isinstance(angenommen, datetime) and angenommen.tzinfo is not None:
        tage.append(ortsdatum(angenommen, zone))
    return min(tage) if tage else None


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
    wappen = _eine(quelle, SQL_WAPPEN, {"ich": ich})

    berufe, mehr = _liste(quelle, SQL_BERUFE, ich)
    if mehr:
        gekuerzt.append("Berufe")

    stufen_roh, mehr = _liste(quelle, SQL_BERUFSSTUFEN, ich)
    if mehr:
        gekuerzt.append("Berufsstufen")
    aktive = {str(z.get("beruf") or "") for z in berufe}
    berufsstufen = [{"beruf": str(z.get("beruf") or ""),
                     "stufe": einstellungen.stufenname(_zahl(z.get("stufe"))),
                     "ruht": str(z.get("beruf") or "") not in aktive}
                    for z in stufen_roh]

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

    # Die drei Abschnitte aus Schritt 84/98/99 einzeln abgefangen (Leserechte kommen erst mit
    # datenbank_einrichten.ps1): ein fehlendes Recht verdeckt nicht das ganze Profil.
    nicht_lesbar: list[str] = []
    haus = _abschnitt("haus", lambda: _liste(quelle, SQL_HAUS, ich), nicht_lesbar)
    haeuser_roh, mehr = haus if haus is not None else ([], False)
    if mehr:
        gekuerzt.append("Häuser")
    gestiftet = _abschnitt("gedenken", lambda: _liste(quelle, SQL_GEDENKEN, ich), nicht_lesbar)
    gedenken_roh, mehr = gestiftet if gestiftet is not None else ([], False)
    if mehr:
        gekuerzt.append("Gestiftetes")
    mitglied = mitgliedschaft(quelle, ich, jetzt=jetzt, einstellungen=einstellungen)
    # Immer gefragt (ein Satz je Aufruf, wie die übrigen), gezeigt nur neben einer Mitgliedschaft.
    vorher = len(nicht_lesbar)
    tafel = _abschnitt("stiftertafel", lambda: _eine(quelle, SQL_STIFTERTAFEL, {"ich": ich}),
                       nicht_lesbar)
    tafel_unlesbar = len(nicht_lesbar) > vorher
    ehe = _abschnitt("ehe", lambda: _eine(quelle, SQL_EHE, {"ich": ich}), nicht_lesbar)
    partner = str(ehe.get("partner") or "") if ehe else ""
    fertig = _abschnitt("fertigkeiten", lambda: _liste(quelle, SQL_FERTIGKEITEN, ich),
                        nicht_lesbar)
    fertig_roh, mehr = fertig if fertig is not None else ([], False)
    if mehr:
        gekuerzt.append("Fertigkeiten")
    kurve = _kurve(quelle)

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
        "dabei_seit": _dabei_seit(dabei, einstellungen.zone),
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
        "berufsstufen": berufsstufen,
        "fertigkeiten": [{"beruf": str(z.get("beruf") or ""),
                          "erfahrung": _zahl(z.get("erfahrung")),
                          "stufe": fertigkeitsstufe(kurve, _zahl(z.get("erfahrung")))}
                         for z in fertig_roh],
        "ehe": None if not partner else {"partner": anzeigename(partner, ehe.get("name")),
                                         "seit": ehe.get("seit")},
        "parzellen": parzellen,
        "staedte": [{"name": z.get("name") or ("Freistadt " + str(z.get("id"))),
                     "welt": z.get("welt") or "", "seit": z.get("erworben_am"),
                     "vermerk": ("" if z.get("zustand") == "aktiv"
                                 else STADTVERMERK.get(str(z.get("zustand")),
                                                       str(z.get("zustand") or "")))}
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
        "wappen_stand": _stand(wappen.get("geaendert")) if wappen else None,
        "haeuser": [{
            "name": einstellungen.hausname(str(z.get("haus") or "")),
            "schild": anzeigetext(z.get("schildtext")),
            "miete": _zahl(z.get("miete")),
            "bezahlt_bis": z.get("bezahlt_bis"),
            # Wie Hausvertrag.gesperrt(): offene Wochen über 0 sperren das Haus.
            "offen_wochen": _zahl(z.get("ausfaelle")),
            "gekuendigt": bool(z.get("gekuendigt")),
            "seit": z.get("gemietet_am"),
        } for z in haeuser_roh],
        "gedenken": [{
            "art": GEDENKART.get(str(z.get("art")), str(z.get("art") or "")[:1].upper()
                                 + str(z.get("art") or "")[1:]),
            "figur": (str(z.get("vorlage") or "")[:1].upper() + str(z.get("vorlage") or "")[1:]
                      if z.get("art") == "statue" else ""),
            "text": str(z.get("text") or ""),
            "seit": z.get("entschieden"),
        } for z in gedenken_roh],
        "stiftertafel": _stiftertafel(mitglied, tafel, tafel_unlesbar, einstellungen),
        "nicht_lesbar": nicht_lesbar,
        "mitgliedschaft": mitglied,
        "gekuerzt": gekuerzt,
    }
