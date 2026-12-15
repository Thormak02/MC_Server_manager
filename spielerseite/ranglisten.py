"""Die Ranglisten - aktive Spielzeit, Vermögen, Wolkenwerder und Freistädte (Plan 12b.6).

JEDE LISTE IST EIN SATZ mit ``ORDER BY`` und ``LIMIT :grenze``; die Reihenfolge entsteht in
der Datenbank und nirgends sonst. Eine zweite Sortierung in Python würde eine falsche
erste verdecken - darum gibt es keine, und die Proben fahren die Sätze gegen eine echte
SQL-Maschine (``Probenbank``) mit Zeilen, deren Einfügefolge, Kennungsfolge und
Namensfolge alle anders liegen als die erwartete Rangfolge. ``LIMIT`` und die Grenze der
Lesefunktion sind DIESELBE Zahl (``FMS_RANGLISTEN_PLAETZE``).

GLEICHSTAND - der zweite Schlüssel jeder Liste
- Spielzeit und Vermögen: die KENNUNG, aufsteigend. Sie ist eindeutig und ändert sich nie.
  Nach dem Namen ginge es nicht: Ein Name kann wechseln oder ganz fehlen, und die Liste
  spränge dann ohne Grund - und im Satz steht ohnehin nur die Kennung.
- Wolkenwerder: die INSELNUMMER, aufsteigend - genau wie die Rangliste im Spiel
  (``Punktebuch.rangliste``: Punkte absteigend, dann ``insel().id()``). Die ältere Insel
  steht vorn.
- Freistädte: die STADTNUMMER, aufsteigend - aus demselben Grund wie bei den Inseln: Die
  früher gegründete Stadt steht vorn, und der Name einer Stadt ist kein fester Schlüssel.
Die Plätze werden durchgezählt (1, 2, 3 ...), auch bei Gleichstand - wie im Spiel.

DIE LISTEN IM EINZELNEN
- Spielzeit: ``SUM(spielzeit.taetig_sekunden)`` je Spieler - die AKTIVE Zeit, nicht die
  Anwesenheit. ``tag`` ist ein ORTSDATUM unter der Zone des Plugins; die Grenzen werden
  darum als Tage in ``FMS_ZEITZONE`` gerechnet (``grenzen``), nie als Zeitpunkte. "7 Tage"
  sind heute und die sechs Tage davor. Wer im Zeitraum keine aktive Sekunde hat, steht
  nicht in der Liste.
- Vermögen: ``kassen.mark`` - OHNE Stadtkassen. Die stehen in derselben Tabelle wie die
  Spielerkonten (``Stadtkasse``), und ``kassen`` hat nur Kennung und Stand - kein
  Merkmal, das eine Stadt verrät. Darum zwei Riegel, und jeder hat einen Zustand, in dem
  NUR er greift:
  1. ``NOT IN (... parzellen.kasse ...)`` für die Stadt, die es noch gibt - auch mit
     Geld in der Kasse. ``IS NOT NULL`` darin ist tragend: Fast jede Parzelle führt
     ``kasse`` NULL, und ein NULL in der Liste macht ``NOT IN`` für JEDE Zeile unbekannt
     - die Rangliste wäre leer.
  2. ``k.mark > 0`` für die ENTFERNTE Stadt. Ihre Zeile in ``parzellen`` löscht das
     Plugin, ihre Zeile in ``kassen`` nicht (das Buch hält sie per Fremdschlüssel fest),
     und danach greift Riegel 1 nicht mehr. Ihr Stand ist aber immer 0: Der einzige Weg,
     der eine Stadt entfernt (``Freistadtbuch.beende`` - Aufgeben und Räumen durch das
     Team), bucht den Stand VOR dem Löschen ganz ab und bricht ab, wenn das nicht
     gelingt. Das ist eine Zusage über Geld, die das Plugin ohnehin halten muss - sonst
     läge Geld für immer auf einem Konto ohne Stadt.
  Die Folge von Riegel 2 ist gewollt: Wer 0 Mark hat, steht nicht in der Liste - wie bei
  der Spielzeit, wo niemand ohne aktive Sekunde erscheint.
  NICHT über die Buchungsgründe ``stadtkasse_*``: ``buchungen`` steht auf der Sperrliste
  der Seite (``test_lesrechte.NIE_TABELLEN``), und eine Liste von Gründen hier wäre eine
  zweite Fassung von ``Buchungsgrund``, die bei jedem neuen Stadtgrund still veraltet.
  Kosten: keine zusätzlichen - ``kassen`` wird für ``ORDER BY mark`` ohnehin ganz
  gelesen, die Unterabfrage liest ``parzellen`` einmal. Der Manager
  (``freimarken_spieldaten_service._stadtkassen``) darf ``buchungen`` lesen und erkennt
  eine aufgelöste Stadt zusätzlich über ``STADTKONTO_GRUENDE``. Goldmark ist
  gekaufte Währung und erscheint in keiner öffentlichen Liste.
- Wolkenwerder: alle Inseln (``art = 'wolke'``) der Wolkenwelt, wie ``Wolkenbuch.inselnIn``
  - ohne Punktzeile zählt eine Insel 0 Punkte (``MariaWolken.stand``). Die STUFE ist die
  Zahl ihrer Zeilen in ``wolke_herausforderung`` (``Inselstand.stufe``).
- Freistädte: nach der Zahl der Stadtbürger, mit derselben Regel wie das Verzeichnis
  (``staedte.BUERGERZAHL``).
"""
from __future__ import annotations

import json
from dataclasses import dataclass
from datetime import date, datetime, timedelta
from pathlib import Path
from typing import Any
from zoneinfo import ZoneInfo

from spielerseite.abzeichen import abzeichen_fuer
from spielerseite.einstellungen import Einstellungen
from spielerseite.namen import oeffentliche_namen
from spielerseite.staedte import AKTIVE_STADT, BUERGERZAHL, stadtname
from spielerseite.uhr import ortsdatum

SQL_RANG_SPIELZEIT = (
    "SELECT spieler, SUM(taetig_sekunden) AS wert FROM spielzeit "
    "WHERE tag BETWEEN :von AND :bis GROUP BY spieler HAVING wert > 0 "
    "ORDER BY wert DESC, spieler LIMIT :grenze")

SQL_RANG_SPIELZEIT_GESAMT = (
    "SELECT spieler, SUM(taetig_sekunden) AS wert FROM spielzeit "
    "GROUP BY spieler HAVING wert > 0 ORDER BY wert DESC, spieler LIMIT :grenze")

SQL_RANG_VERMOEGEN = (
    "SELECT k.spieler, k.mark AS wert FROM kassen k "
    "WHERE k.mark > 0 "
    "AND k.spieler <> '00000000-0000-0000-7472-657568616e64' "  # Treuhand (Auftragsbrett)
    "AND k.spieler NOT IN (SELECT p.kasse FROM parzellen p WHERE p.kasse IS NOT NULL) "
    # Buendniskassen [C40]: dieselbe Bedingung wie die Geldmenge des Plugins (MariaBericht).
    "AND k.spieler NOT IN (SELECT m.buendnis FROM buendnis_mitglied m) "
    "ORDER BY k.mark DESC, k.spieler LIMIT :grenze")

SQL_RANG_WOLKEN = (
    "SELECT p.id, p.eigentuemer AS spieler, COALESCE(w.punkte, 0) AS wert, "
    "(SELECT COUNT(h.parzelle_id) FROM wolke_herausforderung h "
    "WHERE h.parzelle_id = p.id) AS stufe "
    "FROM parzellen p LEFT JOIN wolkeninsel w ON w.parzelle_id = p.id "
    "WHERE p.welt = :welt AND p.art = 'wolke' "
    "ORDER BY wert DESC, p.id LIMIT :grenze")

SQL_RANG_STAEDTE = (
    "SELECT s.id, s.name, s.eigentuemer AS spieler, " + BUERGERZAHL + " AS wert "
    "FROM parzellen s WHERE " + AKTIVE_STADT + " ORDER BY wert DESC, s.id LIMIT :grenze")

# GOENNER: die Summe aller Spenden an Bundesprojekte (Plugin: ``bundesprojekt_spenden``).
# Ein abgebrochenes Projekt hat alles zurueckgezahlt (``erstattet``) und zaehlt nicht mit -
# so rechnet auch das Plugin die Titel (Bundesprojektbuch).
SQL_RANG_GOENNER = (
    "SELECT s.spieler, SUM(s.summe) AS wert FROM bundesprojekt_spenden s "
    "JOIN bundesprojekte p ON p.id = s.projekt_id WHERE p.erstattet = FALSE "
    "GROUP BY s.spieler HAVING wert > 0 ORDER BY wert DESC, s.spieler LIMIT :grenze")

# BEZWINGER [Q45 G3]: Siege über Minibosse je Spieler (Plugin: ``gegner_kampf``,
# ``gegner_anteil``). Gezählt wird ein Kampf nur im Stand SIEG - ein Sieg mit verfallenem
# Topf (Lava, Leere, Golem) steht als VERFALLEN und zählt nicht. Ein Überfall (Weg
# UEBERFALL, R49) zählt nie, auch im Stand SIEG - wie Wochenbester und Welttitel im
# Plugin (Gegnerablage.wochenbeste). Eine Zeile in
# ``gegner_anteil`` hat nur, wer über dem Mindestanteil lag; Zweitkonten einer Adresse
# haben dort zusammen EINE Zeile.
SQL_RANG_BEZWINGER = (
    "SELECT a.spieler, COUNT(a.kampf) AS wert FROM gegner_anteil a "
    "JOIN gegner_kampf k ON k.id = a.kampf WHERE k.stand = 'SIEG' AND k.weg <> 'UEBERFALL' "
    "GROUP BY a.spieler HAVING wert > 0 ORDER BY wert DESC, a.spieler LIMIT :grenze")


# BESTZEITEN der Rennen in Altfurt (Plugin: ``rennen_bestzeit``, ``rennen_wochenzeit``).
# Die Strecken kommen aus den DATEN, keine Liste im Code. Die Ordnung ist die des Plugins
# (``MariaRennen.ORDNUNG``): Zeit, dann wer sie zuerst gefahren hat, dann Kennung.
SQL_RENNEN_STRECKEN = (
    "SELECT DISTINCT strecke FROM rennen_bestzeit ORDER BY strecke LIMIT :grenze")

SQL_RENNEN_ALLZEIT = (
    "SELECT spieler, zeit_ms AS wert FROM rennen_bestzeit WHERE strecke = :strecke "
    "ORDER BY zeit_ms, gefahren_am, spieler LIMIT :grenze")

SQL_RENNEN_WOCHE = (
    "SELECT spieler, zeit_ms AS wert FROM rennen_wochenzeit "
    "WHERE woche = :woche AND strecke = :strecke "
    "ORDER BY zeit_ms, gefahren_am, spieler LIMIT :grenze")

BESTZEITEN_ZEITRAEUME = (("woche", "Diese Woche"), ("allzeit", "Allzeit"))
VORGABE_BESTZEITEN_ZEITRAUM = "allzeit"


def wochenmontag(jetzt: datetime, zone: ZoneInfo) -> date:
    """Der Montag der Kalenderwoche, in der Zone des Plugins (``Rennbuch.wochenMontag``)."""
    tag = ortsdatum(jetzt, zone)
    return tag - timedelta(days=tag.weekday())


# Die schoenen Strecken-Titel stehen schon in der Karte von Altfurt (Orte mit der Kennung
# ``rennen_<strecke>``, Name = Titel aus ``rennen.json``) - keine zweite Pflege. Fehlt die
# Datei oder der Ort, gilt der Schluessel selbst. Zwischengespeichert nach Aenderungszeit.
KARTE_PFAD = Path(__file__).resolve().parent / "statisch" / "altfurt" / "karte.json"
STRECKE_VORSILBE = "rennen_"
_titel_zwischen: dict[str, Any] = {"stand": None, "titel": {}}


def _sammle_titel(knoten: Any, ziel: dict[str, str]) -> None:
    if isinstance(knoten, dict):
        kennung, name = knoten.get("id"), knoten.get("name")
        if (isinstance(kennung, str) and kennung.startswith(STRECKE_VORSILBE)
                and isinstance(name, str) and name.strip()):
            ziel[kennung[len(STRECKE_VORSILBE):]] = name.strip()
        for wert in knoten.values():
            _sammle_titel(wert, ziel)
    elif isinstance(knoten, list):
        for wert in knoten:
            _sammle_titel(wert, ziel)


def streckentitel(pfad: Path | None = None) -> dict[str, str]:
    """Schluessel -> Titel der Rennstrecken; leer, wenn die Karte fehlt oder kaputt ist."""
    pfad = KARTE_PFAD if pfad is None else pfad
    try:
        info = pfad.stat()
        stand = (str(pfad), info.st_mtime_ns, info.st_size)
    except OSError:
        return {}
    if _titel_zwischen["stand"] == stand:
        return _titel_zwischen["titel"]
    titel: dict[str, str] = {}
    try:
        _sammle_titel(json.loads(pfad.read_text(encoding="utf-8")), titel)
    except (OSError, ValueError):
        return {}
    _titel_zwischen["stand"], _titel_zwischen["titel"] = stand, titel
    return titel


def lies_strecken(leser: Any, *, einstellungen: Einstellungen) -> list[str]:
    grenze = einstellungen.listen_hoechstens
    zeilen = leser.frage(SQL_RENNEN_STRECKEN, {"grenze": grenze}, grenze=grenze)
    return [str(z["strecke"]) for z in zeilen]


def lies_bestzeiten(leser: Any, strecke: str, zeitraum: str, *, jetzt: datetime,
                    stichzeit: datetime, einstellungen: Einstellungen) -> list[dict[str, Any]]:
    """Die Bestzeiten einer Strecke: nur Platz, Name und Zeit in Millisekunden.
    ``zeitraum`` ist ``woche`` oder ``allzeit``; die Strecke prueft der Aufrufer gegen
    ``lies_strecken``."""
    grenze = einstellungen.bestzeiten_plaetze
    if zeitraum == "woche":
        zeilen = leser.frage(SQL_RENNEN_WOCHE,
                             {"woche": wochenmontag(jetzt, einstellungen.zone),
                              "strecke": strecke, "grenze": grenze}, grenze=grenze)
    elif zeitraum == "allzeit":
        zeilen = leser.frage(SQL_RENNEN_ALLZEIT, {"strecke": strecke, "grenze": grenze},
                             grenze=grenze)
    else:
        raise ValueError("Unbekannter Zeitraum: " + zeitraum)
    namen = oeffentliche_namen(leser, [z.get("spieler") for z in zeilen], einstellungen)
    return [{"platz": platz, "name": namen.get(str(z.get("spieler") or ""), ""),
             "wert": int(z.get("wert") or 0)} for platz, z in enumerate(zeilen, start=1)]


@dataclass(frozen=True)
class Liste:
    schluessel: str
    titel: str
    spalte: str         # Kopf der Wertspalte
    zeile: str          # was eine Zeile ist: "Spieler", "Insel", "Freistadt"


LISTEN = (
    Liste("spielzeit", "Aktive Spielzeit", "Aktive Zeit", "Spieler"),
    Liste("vermoegen", "Vermögen", "Mark", "Spieler"),
    Liste("wolkenwerder", "Wolkenwerder", "Punkte", "Besitzer"),
    Liste("freistaedte", "Freistädte", "Stadtbürger", "Freistadt"),
    Liste("bestzeiten", "Bestzeiten", "Zeit", "Spieler"),
    Liste("goenner", "Gönner", "Mark", "Spieler"),
    Liste("bezwinger", "Bezwinger", "Siege", "Spieler"),
)
NACH_SCHLUESSEL = {liste.schluessel: liste for liste in LISTEN}


@dataclass(frozen=True)
class Zeitraum:
    schluessel: str
    titel: str
    tage: int | None    # None heißt: gesamt


ZEITRAEUME = (
    Zeitraum("heute", "Heute", 1),
    Zeitraum("7-tage", "7 Tage", 7),
    Zeitraum("30-tage", "30 Tage", 30),
    Zeitraum("gesamt", "Gesamt", None),
)
ZEITRAUM_NACH_SCHLUESSEL = {z.schluessel: z for z in ZEITRAEUME}

VORGABE_LISTE = "spielzeit"
VORGABE_ZEITRAUM = "7-tage"


def grenzen(jetzt: datetime, zone: ZoneInfo, tage: int) -> tuple[date, date]:
    """Erster und letzter Tag eines Zeitraums - als ORTSDATEN in dieser Zone.

    Gerechnet wird mit Tagen, nicht mit Stunden: "heute" ist das Datum, das in der Zone
    gerade gilt (um 00:30 Uhr in Berlin also schon der neue Tag, obwohl es in UTC noch
    der alte ist), und sieben Tage zurück sind sieben Kalendertage - auch über eine
    Zeitumstellung, an der ein Tag 23 oder 25 Stunden hat.
    """
    bis = ortsdatum(jetzt, zone)
    return bis - timedelta(days=tage - 1), bis


def lies_rangliste(leser: Any, liste: Liste, zeitraum: Zeitraum, *, jetzt: datetime,
                   stichzeit: datetime, einstellungen: Einstellungen) -> list[dict[str, Any]]:
    """Die Zeilen einer Rangliste, mit Platz, Name, Abzeichen und Wert. Ein DatenFehler geht
    weiter. ``stichzeit`` ist der Zeitpunkt für die Abzeichen (``abzeichen.py``)."""
    grenze = einstellungen.ranglisten_plaetze
    if liste.schluessel == "spielzeit":
        if zeitraum.tage is None:
            zeilen = leser.frage(SQL_RANG_SPIELZEIT_GESAMT, {"grenze": grenze}, grenze=grenze)
        else:
            von, bis = grenzen(jetzt, einstellungen.zone, zeitraum.tage)
            zeilen = leser.frage(SQL_RANG_SPIELZEIT,
                                 {"von": von, "bis": bis, "grenze": grenze}, grenze=grenze)
    elif liste.schluessel == "vermoegen":
        zeilen = leser.frage(SQL_RANG_VERMOEGEN, {"grenze": grenze}, grenze=grenze)
    elif liste.schluessel == "wolkenwerder":
        zeilen = leser.frage(SQL_RANG_WOLKEN, {"welt": einstellungen.wolkenwelt,
                                               "grenze": grenze}, grenze=grenze)
    elif liste.schluessel == "freistaedte":
        zeilen = leser.frage(SQL_RANG_STAEDTE, {"grenze": grenze}, grenze=grenze)
    elif liste.schluessel == "goenner":
        zeilen = leser.frage(SQL_RANG_GOENNER, {"grenze": grenze}, grenze=grenze)
    elif liste.schluessel == "bezwinger":
        zeilen = leser.frage(SQL_RANG_BEZWINGER, {"grenze": grenze}, grenze=grenze)
    else:
        raise ValueError("Unbekannte Rangliste: " + liste.schluessel)  # bestzeiten: lies_bestzeiten

    namen = oeffentliche_namen(leser, [z.get("spieler") for z in zeilen], einstellungen)
    abzeichen = abzeichen_fuer(leser, [z.get("spieler") for z in zeilen], jetzt=stichzeit,
                               einstellungen=einstellungen)
    raus = []
    for platz, z in enumerate(zeilen, start=1):
        eintrag: dict[str, Any] = {
            "platz": platz,
            "name": namen.get(str(z.get("spieler") or ""), ""),
            "abzeichen": abzeichen.get(str(z.get("spieler") or ""), ""),
            "wert": int(z.get("wert") or 0),
        }
        if liste.schluessel == "wolkenwerder":
            eintrag["stufe"] = int(z.get("stufe") or 0)
        if liste.schluessel == "freistaedte":
            eintrag["stadt"] = stadtname(z)
            eintrag["stadt_id"] = z.get("id")
        raus.append(eintrag)
    return raus
