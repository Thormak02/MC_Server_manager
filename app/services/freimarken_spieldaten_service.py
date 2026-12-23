"""Die Spieldaten des Plugins lesen: Besitz und Konten.

NUR LESEN. Der Weg hinein steht in ``freimarken_db_service`` und weist jede Abfrage ab,
die nicht mit SELECT beginnt. Geaendert wird ueber das Plugin (Plan 12a.2 Regel 2) -
``/freimarken geld`` und ``/freimarken besitz``, gesendet ueber die Konsole.

DIE UUID IST DER SCHLUESSEL, DER NAME NUR DIE BESCHRIFTUNG
Die Plugin-Tabellen fuehren Spieler ausschliesslich als ``CHAR(36)``. Einen Namen dazu
gibt es nur in der ``usercache.json`` des Servers, und der ist der Name vom letzten
Login - nach einer Umbenennung veraltet. Darum bleibt die UUID ueberall der Schluessel:
Gruppiert, sortiert und verglichen wird nach ihr, nie nach dem Namen. Derselbe Mensch kann
sonst unter zwei Kennungen stehen (eine echte und eine selbst erzeugte), und eine Liste,
die nach Namen zusammenzaehlt, verschmilzt zwei Konten zu einem.

DER RUECKFALL IST NIE LEER
Kennt der Server den Namen nicht - weil der Besitz aus einem Umzug stammt oder der Spieler
nie auf DIESEM Server war -, zeigt die Seite die ersten acht Zeichen der Kennung. Das ist
das Hausmass des Plugins (``Spielername.ZEICHEN_DER_KENNUNG``). Eine leere Zelle saehe wie
ein Fehler aus.

KEIN NETZ IM ANFRAGEPFAD
Es wird NICHT bei Mojang gefragt. ``avatar_service._uuid_zu_name`` fragt ohnehin in die
andere Richtung (Name -> Kennung), und ein Namensaufruf blockiert fuenf Sekunden ohne
Sammelabfrage: Eine Uebersicht mit fuenfzig Zeilen loeste fuenfzig Einzelanfragen
hintereinander aus. Was die Datei nicht weiss, bleibt eine Kennung.
"""
from __future__ import annotations

from datetime import timedelta
from pathlib import Path
from typing import Any

from app.models.server import Server
from app.services import freimarken_db_service as fdb

# So viele Zeichen der Kennung zeigt der Rueckfall - dieselbe Zahl wie
# Spielername.ZEICHEN_DER_KENNUNG im Plugin.
ZEICHEN_DER_KENNUNG = 8

# Hoechstens so viele Zeilen je Seite. Die Plugin-Tabellen haben keinen Index auf jeder
# Spalte, nach der man gern sortiert (der Quelltext nennt mehrere mit dem Zusatz "hat
# heute keinen Leser"), und eine Seite mit zehntausend Zeilen liest ohnehin niemand.
GRENZE = 200

# Die Arten einer Besitzzeile - die vollstaendige ENUM-Liste aus Datenbank.java Schritt 29.
#
# VOLLSTAENDIG aufgezaehlt, und das ist der Punkt: Wer nur 'parzelle' und 'gruppe' kennt,
# zeigt eine Wolkeninsel als Parzelle an. Eine neue Art des Plugins faellt hier nicht
# stumm durch, sondern erscheint mit ihrem Rohwert in Klammern - dann sieht man, dass hier
# etwas nachzutragen ist.
ARTEN = {
    "parzelle": "Parzelle",
    "gruppe": "Grundstueck",
    "werder": "Hafenwerder-Insel",
    "freistadt": "Freistadt",
    "ladeneinheit": "Ladeneinheit",
    "wolke": "Wolkeninsel",
}

ZUSTAENDE = {
    "aktiv": "aktiv",
    "gekuendigt": "gekuendigt",
    "verfallen": "verfallen",
}

# Die Buchungsgruende, die das Plugin NUR auf ein Stadtkonto bucht - so geschrieben, wie
# sie in ``buchungen.grund`` stehen. Die Quelle ist Buchungsgrund.java (freimarken/core),
# und WELCHE dazugehoeren, entscheiden die Aufrufe an ``Stadtkasse`` (Freistadtbuch.java,
# Grundstuecksbuch.java). Der Manager kennt die Gruende sonst nirgends. Darum liest
# ``test_freimarken_spieldaten`` beide Stellen im Java-Quelltext, und zwei Tafeln und ein
# Riegel halten die Liste dort zusammen. Die erste Tafel wird rot, wenn an einer
# Stadtkasse, die in derselben Datei mit genau einem Namen als Feld, Variable oder
# Parameter deklariert ist, ein Grund dazukommt oder ein Grund dort und zugleich anderswo
# steht. Die zweite wird rot bei Wegen, die die erste nicht sieht: wenn das Plugin
# ausserhalb von Stadtkasse.java den Typ Stadtkasse in einer anderen Gestalt nennt - etwa
# die Kontonummer ueber die Klasse, eine Methode, die eine Stadtkasse zurueckgibt, oder
# eine Deklaration mit einem zweiten Namen hinter dem Typnamen -, wenn Stadtkasse.java
# ihn anderswo nennt als im Klassenkopf und als Namen eines Konstruktors, oder wenn das
# Plugin die Kasse einer Parzelle in eine Buchung der Kasse reicht. In Stadtkasse.java
# haelt der Riegel, dass der Name Buchungsgrund nur als Parameter einer Methode oder
# eines Konstruktors steht (oder in einer import-Zeile ohne static): Nennt die Datei
# dort einen Grund selbst - als Konstante, statischer Import, Feld oder Variable -, wird
# der Riegel rot, auch wenn sie das Konto ueber die Kontonummer der Klasse bildet. Was
# die Tafeln nicht sehen, zaehlt die Probendatei bei ``_stadtgruende_im_plugin`` auf,
# was der Riegel nicht sieht, bei
# ``test_die_stadtkasse_nennt_buchungsgrund_nur_als_parameter``.
#
# NICHT dabei ist 'stadtkasse_ausgezahlt'. Er traegt die Stadtkasse im Namen, steht aber
# auf dem Konto des SPIELERS, der das Geld aus der Kasse bekommt. Mit ihm stuende jeder
# Stadtbesitzer, der einmal abgehoben hat, als "Stadtkasse" in der Liste.
STADTKONTO_GRUENDE = (
    "stadtkasse_gebuehr",
    "stadtkasse_ladengebuehr",
    "stadtkasse_zurueck",  # nur noch in alten Buchungen
    "stadtkasse_abgehoben",
    "stadtrecht",
    "stadtkasse_grundsteuer",
    "freistadt_ausbau",
    "stadtkasse_fest",  # Stadtfest gebucht [E17]
    "stadtkasse_fest_zurueck",  # Stadtfest abgesagt, Erstattung [E17]
    "stadtkasse_an_buendnis",  # in die Buendniskasse eingezahlt [C40]
    "stadtkasse_von_buendnis",  # aus der Buendniskasse, auch bei der Aufloesung [C40]
)

# Hoechstens so viele Stadtkassen je Abfrage, fuer beide Wege in ``_stadtkassen``. Weit
# ueber jeder denkbaren Zahl an Staedten - die Grenze ist nur da, weil ``frage`` eine will.
GRENZE_STADTKASSEN = 10_000

# Das Treuhandkonto des Auftragsbretts (Treuhand.java): feste Kennung, nie ein Spieler.
TREUHAND_KENNUNG = "00000000-0000-0000-7472-657568616e64"
TREUHAND_NAME = "Treuhand (Auftragsbrett)"


def art_wort(roh: Any) -> str:
    """Die Art als Wort. Eine unbekannte Art wird BENANNT und nicht geraten."""
    schluessel = str(roh or "").strip().lower()
    bekannt = ARTEN.get(schluessel)
    if bekannt:
        return bekannt
    return "unbekannte Art (" + (schluessel or "leer") + ")"


def zustand_wort(roh: Any) -> str:
    schluessel = str(roh or "").strip().lower()
    return ZUSTAENDE.get(schluessel) or ("unbekannt (" + (schluessel or "leer") + ")")


def namen(server: Server) -> dict[str, str]:
    """Kennung -> Name, aus den Dateien dieses Servers. Die EINE Stelle, die ihn holt.

    Dieselbe Haltung wie ``Spielername`` im Plugin ("die EINE Stelle, die ihn holt"). Drei
    Quellen in dieser Reihenfolge, spaetere ergaenzen nur, was fehlt:

    1. ``usercache.json`` - die einzige Zuordnung, die ein Server von sich aus fuehrt.
    2. die drei Zugangslisten im Serverordner (``whitelist.json``, ``ops.json``,
       ``banned-players.json``); dort stehen Kennung und Name ohnehin nebeneinander.

    Was der Zwischenspeicher NICHT ist: ein Archiv. Das Format fuehrt ein
    ``expiresOn``, das ``lade_usercache`` nicht liest - abgelaufene und gueltige Eintraege
    sind damit nicht unterscheidbar, und ein lange abwesender Spieler kann aus der Datei
    verschwinden. Fuer eine Beschriftung genuegt das; als Grundlage einer Entscheidung
    nicht, und darum wird hier nichts entschieden.
    """
    from app.services.world_identity_service import lade_usercache

    basis = Path(str(server.base_path or ""))
    gefunden: dict[str, str] = {}
    try:
        gefunden.update(lade_usercache(basis))
    except Exception:  # noqa: BLE001 - eine kaputte Datei ist kein Fehlerfall
        pass

    import json

    for datei in ("whitelist.json", "ops.json", "banned-players.json"):
        pfad = basis / datei
        if not pfad.is_file():
            continue
        try:
            daten = json.loads(pfad.read_text(encoding="utf-8", errors="ignore"))
        except Exception:  # noqa: BLE001
            continue
        if not isinstance(daten, list):
            continue
        for eintrag in daten:
            if not isinstance(eintrag, dict):
                continue
            kennung = str(eintrag.get("uuid") or "").strip().lower()
            name = str(eintrag.get("name") or "").strip()
            # setdefault und nicht zuweisen: Der Zwischenspeicher ist aktueller als eine
            # Zugangsliste, in der ein Name seit dem Eintrag stehen geblieben ist.
            if kennung and name:
                gefunden.setdefault(kennung, name)
    return gefunden


def beschriftung(kennung: Any, bekannt: dict[str, str]) -> str:
    """Der Name zu einer Kennung - oder ihre ersten acht Zeichen."""
    roh = str(kennung or "").strip()
    if not roh:
        return "(ohne Kennung)"
    name = bekannt.get(roh.lower())
    if name:
        return name
    return roh[:ZEICHEN_DER_KENNUNG]


def _stadtkassen(server: Server) -> set[str]:
    """Die Kontonummern, die einer STADT gehoeren und keinem Menschen.

    ``parzellen.kasse`` ist eine Kennung, die in ``kassen.spieler`` und
    ``buchungen.spieler`` steht - eine Stadtkasse sieht in der Kontenliste also wie ein
    Spieler aus, und eine Namensauflesung findet fuer sie niemanden. Ohne diese Frage
    stuenden Staedte als Spieler mit einem achtstelligen Kuerzel in der Liste.

    ZWEI WEGE. Heute genuegt der zweite allein, der erste ist Vorsorge:

    1. ``parzellen.kasse`` fuer die Stadt, die es noch gibt. Heute ist dieser Weg
       DOPPELT: Jede Kassenzeile einer Stadt entsteht zusammen mit einer Buchung aus
       ``STADTKONTO_GRUENDE``. ``Stadtkasse.eroeffne`` hat im Plugin keinen Aufrufer, das
       Konto legt erst die erste Buchung an (``MariaKasse.stelleKontoSicher`` in derselben
       Transaktion), und ein ungedecktes Abbuchen rollt beides zurueck. Eine Stadt ohne
       Buchung hat also keine Zeile in ``kassen`` und steht in ``konten`` gar nicht. Der
       Weg bleibt fuer den Fall, dass ``eroeffne`` einmal beim Gruenden verdrahtet wird:
       Dann stuende im Buch einer lebenden Stadt nur die Eroeffnung, und die traegt jedes
       Konto.
    2. ``buchungen`` mit einem Grund aus ``STADTKONTO_GRUENDE`` - fuer die AUFGELOESTE
       Stadt der einzige Weg. ``Freistadtbuch.beende`` bucht ihren Stand ab und loescht
       die Stadtzeile; ihre Zeile in ``kassen`` bleibt, weil das Buch sie per
       Fremdschluessel festhaelt. Ohne diesen Weg stuende sie als unbekannter Spieler mit
       0 Mark in der Liste.

    Kosten: ``buchungen`` hat keinen Schluessel auf ``grund``, die zweite Frage liest die
    Tabelle also ganz. Gefragt wird nur beim Aufruf der Kontenliste.
    """
    lebende = fdb.frage(
        server,
        "SELECT DISTINCT kasse FROM parzellen WHERE kasse IS NOT NULL",
        grenze=GRENZE_STADTKASSEN)
    # Je Grund ein Platzhalter, die Worte gehen als Parameter mit: Auch feste Konstanten
    # werden nicht in den SQL-Text geschrieben.
    gruende = {"grund" + str(nummer): grund
               for nummer, grund in enumerate(STADTKONTO_GRUENDE)}
    gebuchte = fdb.frage(
        server,
        "SELECT DISTINCT spieler FROM buchungen WHERE grund IN ("
        + ", ".join(":" + name for name in gruende) + ")",
        gruende, grenze=GRENZE_STADTKASSEN)
    return ({str(zeile.get("kasse") or "").strip().lower()
             for zeile in lebende if zeile.get("kasse")}
            | {str(zeile.get("spieler") or "").strip().lower()
               for zeile in gebuchte if zeile.get("spieler")})


def besitz(server: Server, *, welt: str = "", eigentuemer: str = "",
           grenze: int = GRENZE) -> list[dict[str, Any]]:
    """Alle Besitzzeilen - Parzellen, Grundstuecke, Inseln, Freistaedte, Wolken.

    EINE Tabelle, unterschieden ueber die Spalte ``art``. Die Kinder einer Gruppe werden
    MITGEZAEHLT und nicht weggelassen: Sie tragen Eigentuemer und Mitbauer vollstaendig,
    und eine Liste, die sie verschweigt, zeigt ein Grundstueck aus acht Feldern als eine
    Zeile - der Betreiber sucht dann die sieben anderen.

    ``x`` und ``z`` sind NULL-faehig: Eine Gruppe hat keine Rasterzelle, ihr Bereich ergibt
    sich aus den Kindern. Darum kommen sie als ``None`` heraus und nicht als 0/0 - eine
    Null ist eine Stelle, ein Fehlen ist keine.
    """
    bedingungen = ["1 = 1"]
    werte: dict[str, Any] = {}
    if welt:
        bedingungen.append("welt = :welt")
        werte["welt"] = welt
    if eigentuemer:
        bedingungen.append("eigentuemer = :eigentuemer")
        werte["eigentuemer"] = eigentuemer

    zeilen = fdb.frage(
        server,
        "SELECT id, welt, x, z, eigentuemer, preis, erworben_am, art, eltern_id, "
        "zustand, name, kasse FROM parzellen WHERE " + " AND ".join(bedingungen)
        # Nach der Nummer und nicht nach welt/x/z: Die Nummer ist eindeutig, x und z sind
        # NULL-faehig, und MariaDB sortiert NULL je Richtung anders an das Ende.
        + " ORDER BY welt, art, id",
        werte, grenze=grenze)

    bekannt = namen(server)
    raus: list[dict[str, Any]] = []
    for zeile in zeilen:
        kennung = str(zeile.get("eigentuemer") or "")
        raus.append({
            "id": zeile.get("id"),
            "welt": zeile.get("welt"),
            "x": zeile.get("x"),
            "z": zeile.get("z"),
            "stelle": (str(zeile.get("x")) + "/" + str(zeile.get("z"))
                       if zeile.get("x") is not None and zeile.get("z") is not None
                       else ""),
            "eigentuemer": kennung,
            "eigentuemer_name": beschriftung(kennung, bekannt),
            "preis": zeile.get("preis"),
            "erworben_am": zeile.get("erworben_am"),
            "art": art_wort(zeile.get("art")),
            "art_roh": str(zeile.get("art") or ""),
            "eltern_id": zeile.get("eltern_id"),
            "gehoert_zu_gruppe": zeile.get("eltern_id") is not None,
            "zustand": zustand_wort(zeile.get("zustand")),
            "name": zeile.get("name") or "",
            "kasse": zeile.get("kasse") or "",
        })
    return raus


def konten(server: Server, *, grenze: int = GRENZE) -> list[dict[str, Any]]:
    """Alle Konten mit Stand - Mark und Goldmark, je Kennung eine Zeile.

    ZWEI PAARE UND KEINE WAEHRUNGSSPALTE: Das Plugin fuehrt Mark in ``kassen``/
    ``buchungen`` und Goldmark in ``goldkassen``/``goldbuchungen``. Die tragende Zusage
    "Summe aller Buchungen = Stand" gilt JE WAEHRUNG und nie ueber beide zusammen, darum
    werden sie hier zusammengestellt und nicht addiert.

    Ein Konto kann in nur einer der beiden Tabellen stehen; dann fehlt der andere Stand,
    und er wird als ``None`` gezeigt und nicht als 0. Ein Konto mit 0 Goldmark und gar
    kein Goldkonto sind zwei verschiedene Dinge: Das erste ist eroeffnet, das zweite nicht.
    """
    mark = fdb.frage(server, "SELECT spieler, mark FROM kassen ORDER BY mark DESC",
                     grenze=grenze)
    gold = fdb.frage(server,
                     "SELECT spieler, goldmark FROM goldkassen ORDER BY goldmark DESC",
                     grenze=grenze)

    staedte = _stadtkassen(server)
    bekannt = namen(server)

    nach_kennung: dict[str, dict[str, Any]] = {}
    for zeile in mark:
        kennung = str(zeile.get("spieler") or "")
        nach_kennung[kennung] = {"kennung": kennung, "mark": zeile.get("mark"),
                                 "goldmark": None}
    for zeile in gold:
        kennung = str(zeile.get("spieler") or "")
        eintrag = nach_kennung.setdefault(
            kennung, {"kennung": kennung, "mark": None, "goldmark": None})
        eintrag["goldmark"] = zeile.get("goldmark")

    raus = []
    for kennung, eintrag in nach_kennung.items():
        ist_stadt = kennung.strip().lower() in staedte
        ist_treuhand = kennung.strip().lower() == TREUHAND_KENNUNG
        raus.append({
            **eintrag,
            # Eine Stadtkasse wird BENANNT und nicht mit einem Kuerzel beschriftet: Sonst
            # steht sie als Spieler in der Liste, den niemand kennt.
            "name": (TREUHAND_NAME if ist_treuhand else "Stadtkasse" if ist_stadt
                     else beschriftung(kennung, bekannt)),
            "ist_stadtkasse": ist_stadt,
            "ist_treuhand": ist_treuhand,
        })
    # Nach dem Markstand, absteigend - und bei Gleichstand nach der Kennung, damit die
    # Reihenfolge zwischen zwei Aufrufen dieselbe ist. None zaehlt als kleinster Wert.
    raus.sort(key=lambda e: (-(e["mark"] or 0), e["kennung"]))
    return raus[:grenze]


def verlauf(server: Server, kennung: str, *, gold: bool = False,
            grenze: int = GRENZE) -> list[dict[str, Any]]:
    """Die Buchungen eines Kontos, neueste zuerst.

    ``ORDER BY zeitpunkt DESC, id DESC`` und NICHT nur nach dem Zeitpunkt: Der Schluessel
    heisst ``nach_spieler (spieler, zeitpunkt, id)``, und zwei Buchungen im selben
    Millisekundenschritt kaemen sonst in beliebiger Reihenfolge - bei einem Kauf samt
    Gebuehr sieht das aus, als waere die Gebuehr vor dem Kauf gebucht worden.

    ``betrag`` ist VORZEICHENBEHAFTET: Eine Ausgabe steht negativ im Buch. Hier wird
    darum nichts umgerechnet und nichts gefiltert - die Zahl geht so an die Seite, wie sie
    dasteht.
    """
    tabelle = "goldbuchungen" if gold else "buchungen"
    zeilen = fdb.frage(
        server,
        "SELECT id, zeitpunkt, grund, betrag, stand_nachher FROM " + tabelle
        + " WHERE spieler = :spieler ORDER BY zeitpunkt DESC, id DESC",
        {"spieler": kennung}, grenze=grenze)
    return zeilen


def _wochenbericht(server: Server) -> dict[str, Any] | None:
    """Die Geldmenge der SPIELER aus dem Wirtschaftsbericht des Plugins, ohne Stadtkassen.

    ``None``, solange es keinen Bericht gibt - auch bei einem aelteren Plugin ohne die
    Tabelle.
    """
    abfrage = "SELECT von, bis, geldmenge, aktive FROM wirtschaft_woche"
    try:
        letzte = fdb.frage(server, abfrage + " ORDER BY bis DESC", grenze=1)
        if not letzte:
            return None
        woche = letzte[0]
        davor = fdb.frage(server, abfrage + " WHERE bis <= :tag ORDER BY bis DESC",
                          {"tag": woche["bis"] - timedelta(weeks=4)}, grenze=1)
    except fdb.FreimarkenDbFehler:
        return None
    return {
        "bis": woche["bis"],
        "geldmenge": woche["geldmenge"],
        "davor": davor[0]["geldmenge"] if davor else None,
        "je_aktivem": (woche["geldmenge"] // woche["aktive"] if woche["aktive"] else None),
        # Der allererste Eintrag ist ein Stichtag (von = bis, ein einziger Tag): Die Zahl der
        # Aktiven umfasst dann nur diesen Tag, nicht eine Woche - der Schnitt faellt zu hoch aus.
        "je_aktivem_nur_tag": bool(woche.get("von") is not None and woche["von"] == woche["bis"]),
    }


def zusammenfassung(server: Server) -> dict[str, Any]:
    """Was die Uebersicht zeigt - wenige Zahlen, eine Abfrage je Zahl.

    ``COUNT(*)`` je Art und nicht eine Liste, die der Manager zaehlt: Die Tabelle kann
    zehntausende Zeilen haben, und die Uebersicht braucht nur die Zahlen.
    """
    nach_art = fdb.frage(
        server,
        "SELECT art, COUNT(*) AS zahl FROM parzellen GROUP BY art",
        grenze=50)
    konten_zahl = fdb.frage(server, "SELECT COUNT(*) AS zahl FROM kassen", grenze=1)
    gold_zahl = fdb.frage(server, "SELECT COUNT(*) AS zahl FROM goldkassen", grenze=1)
    # Das Treuhandkonto (hinterlegte Belohnungen des Auftragsbretts) ist KEIN Spielergeld:
    # Der Bericht des Plugins nimmt es aus der Geldmenge, und diese Summe tut es auch. Sie
    # steht getrennt als "mark_treuhand". Die Kennung geht als Parameter, nicht in den Text.
    summe = fdb.frage(
        server,
        "SELECT SUM(CASE WHEN LOWER(spieler) = :treuhand THEN 0 ELSE mark END) AS summe,"
        " SUM(CASE WHEN LOWER(spieler) = :treuhand THEN mark ELSE 0 END) AS treuhand"
        " FROM kassen",
        {"treuhand": TREUHAND_KENNUNG}, grenze=1)

    return {
        "nach_art": [{"art": art_wort(z.get("art")), "zahl": z.get("zahl")}
                     for z in nach_art],
        "konten": (konten_zahl[0].get("zahl") if konten_zahl else 0),
        "goldkonten": (gold_zahl[0].get("zahl") if gold_zahl else 0),
        # SUM ueber eine leere Tabelle gibt NULL, nicht 0 - und None in einer Vorlage
        # schreibt "None" in die Seite.
        "mark_gesamt": ((summe[0].get("summe") if summe else None) or 0),
        # Davon getrennt: was im Treuhandkonto liegt (nicht in mark_gesamt enthalten).
        "mark_treuhand": ((summe[0].get("treuhand") if summe else None) or 0),
        "wochenbericht": _wochenbericht(server),
    }


def spielerzahl(server: Server) -> int:
    """Wie viele Spieler je da waren - eine Zeile je Kennung in ``spielernamen``. Nicht aus
    ``kassen`` gezaehlt: Dort stehen auch Stadtkassen und das Treuhandkonto."""
    zeilen = fdb.frage(server, "SELECT COUNT(*) AS zahl FROM spielernamen", grenze=1)
    return int((zeilen[0].get("zahl") if zeilen else 0) or 0)


# Die Zustaende eines Bundesprojekts - die Schluessel sind die von Bundesprojekt.java.
# Ein neuer Zustand des Plugins erscheint mit dem Rohwert, nie stumm.
PROJEKT_ZUSTAENDE = {
    "offen": "offen (nimmt Spenden)",
    "erreicht": "Ziel erreicht (nimmt weiter Spenden)",
    "gebaut": "gebaut",
    "geschlossen": "abgebrochen (alles zurueckgezahlt)",
}

# So viele der groessten Spender je Projekt zeigt die Datenseite.
PROJEKT_SPENDER = 10


def bundesprojekte(server: Server, *, grenze: int = GRENZE) -> list[dict[str, Any]]:
    """Alle Bundesprojekte mit Stand, Prozent, Spenderzahl und den groessten Spendern.

    NUR SELECT. ``stand`` kann ueber ``ziel`` liegen (Spenden sind nach oben offen); der
    Prozentwert ist dann ueber hundert, und das ist richtig so. Bei einem abgebrochenen
    Projekt (``erstattet``) steht die Summe der Spender als zurueckgezahlt da: Die Zeilen
    bleiben im Plugin stehen, das Geld ist aber wieder bei den Spielern.
    """
    projekte = fdb.frage(
        server,
        "SELECT id, schluessel, name, beschreibung, ziel, stand, zustand, erstattet, "
        "eroeffnet_am, erreicht_am, beendet_am FROM bundesprojekte "
        "ORDER BY eroeffnet_am DESC, id DESC", grenze=grenze)
    zahlen = {z.get("projekt_id"): int(z.get("zahl") or 0) for z in fdb.frage(
        server,
        "SELECT projekt_id, COUNT(*) AS zahl FROM bundesprojekt_spenden GROUP BY projekt_id",
        grenze=grenze)}
    bekannt = namen(server) if projekte else {}
    raus = []
    for p in projekte:
        stand, ziel = int(p.get("stand") or 0), int(p.get("ziel") or 0)
        spender = fdb.frage(
            server,
            "SELECT spieler, summe, anzahl, zuletzt_am FROM bundesprojekt_spenden "
            "WHERE projekt_id = :projekt ORDER BY summe DESC, zuletzt_am ASC, spieler",
            {"projekt": p.get("id")}, grenze=PROJEKT_SPENDER)
        zustand = str(p.get("zustand") or "")
        raus.append({
            **p,
            "zustand_wort": PROJEKT_ZUSTAENDE.get(zustand) or "(" + zustand + ")",
            "prozent": (stand * 100 // ziel) if ziel > 0 else None,
            "spender_zahl": zahlen.get(p.get("id"), 0),
            "erstattet": bool(p.get("erstattet")),
            "spender": [{"kennung": str(s.get("spieler") or ""),
                         "name": beschriftung(s.get("spieler"), bekannt),
                         "summe": s.get("summe"), "anzahl": s.get("anzahl"),
                         "zuletzt_am": s.get("zuletzt_am")} for s in spender],
        })
    return raus


# Die Buchungsgruende des Schmieds - die Schluessel sind die von Buchungsgrund.java.
SCHMIED_GRUENDE = ("schmied_reparatur", "schmied_zaehler", "schmied_muster", "schmied_zier",
                   "schmied_gravur", "werkzeug_kauf", "werkzeug_ersatz")
SCHMIED_TAGE = 7
# Die Buchungsgruende der Hausmiete (Buchungsgrund.java) - die Einnahmen der Seite.
HAUS_GRUENDE = ("haus_miete", "haus_kaution", "haus_kaution_zurueck")
BANKFACH_TAGE = 30
WERBUNG_TAGE = 7
# So viele Restschuldner zeigt die Seite - wie die Spenderlisten der Bundesprojekte.
SCHULDNER_ZAHL = 10


# Stufe -> Name: Rueckfall, wenn die sprache.yml des Servers keinen kennt (die Namen stehen
# dort unter beruf.stufe.name - Spielwerte gehoeren in die Datei, nicht in den Code).
BERUFSSTUFEN_NAMEN = {1: "Geselle", 2: "Meister", 3: "Altmeister"}


def berufsstufen_namen(server: Server) -> dict[int, str]:
    """Die Stufennamen des Servers aus plugins/Freimarken/sprache.yml (beruf.stufe.name);
    je fehlender Nummer gilt der Rueckfall BERUFSSTUFEN_NAMEN."""
    namen = dict(BERUFSSTUFEN_NAMEN)
    try:
        import yaml

        pfad = Path(str(server.base_path or "")) / "plugins" / "Freimarken" / "sprache.yml"
        gelesen = yaml.safe_load(pfad.read_text(encoding="utf-8", errors="replace")) or {}
        for nr, wort in (((gelesen.get("beruf") or {}).get("stufe") or {}).get("name") or {}).items():
            if str(wort or "").strip():
                namen[int(nr)] = str(wort).strip()
    except Exception:  # noqa: BLE001 - fehlende oder kaputte Datei: der Rueckfall genuegt
        pass
    return namen


def haus_stufen(server: Server) -> dict[str, str]:
    """Haus -> Stufe aus plugins/Freimarken/config.yml (hausmiete.haeuser.<haus>.stufe).

    Die Tabelle ``hausmiete`` kennt die Stufe nicht, nur die Miete des Vertrags; die Stufe
    steht in der Datei. Fehlt sie oder ist sie kaputt, ist die Karte leer."""
    try:
        import yaml

        pfad = Path(str(server.base_path or "")) / "plugins" / "Freimarken" / "config.yml"
        gelesen = yaml.safe_load(pfad.read_text(encoding="utf-8", errors="replace")) or {}
        haeuser = (gelesen.get("hausmiete") or {}).get("haeuser") or {}
        return {str(k): str((v or {}).get("stufe") or "") for k, v in haeuser.items()
                if isinstance(v, dict)}
    except Exception:  # noqa: BLE001 - fehlende oder kaputte Datei: die Stufe bleibt unbekannt
        return {}


def _utc_vor(tage: int) -> Any:
    """Die Grenze als naive UTC-Zeit - so liegen die Zeitspalten des Plugins in der Datenbank."""
    from datetime import datetime, timezone
    return (datetime.now(timezone.utc) - timedelta(days=tage)).replace(tzinfo=None)


def dienste(server: Server) -> dict[str, Any]:
    """Bankfaecher, Schmied und Verzierungen auf einer Seite - NUR SELECT.

    Jeder Block liest fuer sich: Faellt einer aus (aelteres Plugin ohne die Tabelle), steht
    er als ``None`` da und die uebrigen bleiben. Fallen ALLE aus, ist die Datenbank selbst
    das Problem, und der Fehler geht weiter nach oben - die Seite sagt dann, warum.
    Summen tragen keine Namen; nur die Restschuldner stehen einzeln da (wie die Spender
    der Bundesprojekte).
    """
    ergebnis: dict[str, Any] = {}
    letzter: fdb.FreimarkenDbFehler | None = None

    def block(schluessel: str, lesen) -> None:
        nonlocal letzter
        try:
            ergebnis[schluessel] = lesen()
        except fdb.FreimarkenDbFehler as problem:
            letzter = problem
            ergebnis[schluessel] = None

    def faecher() -> dict[str, Any]:
        je_groesse = fdb.frage(
            server,
            "SELECT groesse, COUNT(*) AS anzahl, "
            "SUM(CASE WHEN ausfaelle > 0 THEN 1 ELSE 0 END) AS gesperrt "
            "FROM bankfaecher WHERE geraeumt_am IS NULL GROUP BY groesse ORDER BY groesse",
            grenze=50)
        geraeumt = fdb.frage(
            server,
            "SELECT COUNT(*) AS zahl FROM bankfaecher WHERE geraeumt_am IS NOT NULL "
            "AND geraeumt_am >= :ab", {"ab": _utc_vor(BANKFACH_TAGE)}, grenze=1)
        schuld = fdb.frage(
            server, "SELECT COUNT(*) AS zahl, SUM(betrag) AS summe FROM bankfach_schuld",
            grenze=1)
        zeilen = [{"groesse": str(z.get("groesse") or ""), "anzahl": int(z.get("anzahl") or 0),
                   "gesperrt": int(z.get("gesperrt") or 0)} for z in je_groesse]
        s = schuld[0] if schuld else {}
        return {
            "je_groesse": zeilen,
            "gesamt": sum(z["anzahl"] for z in zeilen),
            "gesperrt": sum(z["gesperrt"] for z in zeilen),
            "geraeumt": int((geraeumt[0].get("zahl") if geraeumt else 0) or 0),
            "tage": BANKFACH_TAGE,
            "schuld_zahl": int(s.get("zahl") or 0),
            "schuld_summe": int(s.get("summe") or 0),
        }

    def schuldner() -> list[dict[str, Any]]:
        zeilen = fdb.frage(
            server, "SELECT spieler, betrag FROM bankfach_schuld "
            "ORDER BY betrag DESC, spieler", grenze=SCHULDNER_ZAHL)
        bekannt = namen(server) if zeilen else {}
        return [{"kennung": str(z.get("spieler") or ""),
                 "name": beschriftung(z.get("spieler"), bekannt),
                 "betrag": int(z.get("betrag") or 0)} for z in zeilen]

    def schmied() -> list[dict[str, Any]]:
        marken = ", ".join(":g" + str(i) for i in range(len(SCHMIED_GRUENDE)))
        werte: dict[str, Any] = {"g" + str(i): g for i, g in enumerate(SCHMIED_GRUENDE)}
        werte["ab"] = _utc_vor(SCHMIED_TAGE)
        gelesen = {z.get("grund"): z for z in fdb.frage(
            server,
            "SELECT grund, COUNT(*) AS anzahl, SUM(ABS(betrag)) AS summe FROM buchungen "
            "WHERE grund IN (" + marken + ") AND zeitpunkt >= :ab GROUP BY grund",
            werte, grenze=20)}
        # Jeder Grund steht da, auch mit 0 - eine fehlende Zeile saehe wie ein Lesefehler aus.
        return [{"grund": g, "anzahl": int((gelesen.get(g) or {}).get("anzahl") or 0),
                 "summe": int((gelesen.get(g) or {}).get("summe") or 0)}
                for g in SCHMIED_GRUENDE]

    def verzierungen() -> list[dict[str, Any]]:
        return [{"muster": str(z.get("muster") or ""), "anzahl": int(z.get("anzahl") or 0)}
                for z in fdb.frage(
                    server,
                    "SELECT muster, COUNT(*) AS anzahl FROM verzierung_frei "
                    "GROUP BY muster ORDER BY anzahl DESC, muster", grenze=100)]

    def werbung() -> dict[str, Any]:
        laufend = {str(z.get("art")): int(z.get("anzahl") or 0) for z in fdb.frage(
            server,
            "SELECT art, COUNT(*) AS anzahl FROM werbung "
            "WHERE entfernt IS NULL AND bis > :jetzt GROUP BY art",
            {"jetzt": _utc_vor(0)}, grenze=10)}
        einnahmen = fdb.frage(
            server,
            "SELECT COUNT(*) AS anzahl, SUM(ABS(betrag)) AS summe FROM buchungen "
            "WHERE grund = :g AND zeitpunkt >= :ab",
            {"g": "werbung", "ab": _utc_vor(WERBUNG_TAGE)}, grenze=1)
        e = einnahmen[0] if einnahmen else {}
        return {"markt": laufend.get("markt", 0), "aushang": laufend.get("aushang", 0),
                "anzahl": int(e.get("anzahl") or 0), "summe": int(e.get("summe") or 0),
                "tage": WERBUNG_TAGE}

    def berufsstufen() -> dict[str, Any]:
        je_stufe = {int(z.get("stufe") or 0): int(z.get("anzahl") or 0) for z in fdb.frage(
            server, "SELECT stufe, COUNT(*) AS anzahl FROM berufsstufen "
            "WHERE stufe > 0 GROUP BY stufe", grenze=20)}
        einnahmen = fdb.frage(
            server,
            "SELECT COUNT(*) AS anzahl, SUM(ABS(betrag)) AS summe FROM buchungen "
            "WHERE grund = :g AND zeitpunkt >= :ab",
            {"g": "berufsstufe", "ab": _utc_vor(SCHMIED_TAGE)}, grenze=1)
        e = einnahmen[0] if einnahmen else {}
        # Stufe 1-3 stehen immer da (auch mit 0); eine weitere Stufe aus den Werten kaeme mit.
        namen = berufsstufen_namen(server)
        stufen = sorted(set(namen) | set(je_stufe))
        return {"je_stufe": [{"stufe": s, "name": namen.get(s, "Stufe " + str(s)),
                              "anzahl": je_stufe.get(s, 0)} for s in stufen],
                "anzahl": int(e.get("anzahl") or 0), "summe": int(e.get("summe") or 0),
                "tage": SCHMIED_TAGE}

    def werkzeuge() -> dict[str, Any]:
        je_art = [{"art": str(z.get("art") or ""), "anzahl": int(z.get("anzahl") or 0)}
                  for z in fdb.frage(
                      server, "SELECT art, COUNT(*) AS anzahl FROM werkzeuge "
                      "GROUP BY art ORDER BY art", grenze=50)]
        gelesen = {z.get("grund"): z for z in fdb.frage(
            server,
            "SELECT grund, COUNT(*) AS anzahl, SUM(ABS(betrag)) AS summe FROM buchungen "
            "WHERE grund IN (:k, :e) AND zeitpunkt >= :ab GROUP BY grund",
            {"k": "werkzeug_kauf", "e": "werkzeug_ersatz", "ab": _utc_vor(SCHMIED_TAGE)},
            grenze=5)}
        return {"je_art": je_art, "gesamt": sum(z["anzahl"] for z in je_art),
                "einnahmen": [{"grund": g, "anzahl": int((gelesen.get(g) or {}).get("anzahl") or 0),
                               "summe": int((gelesen.get(g) or {}).get("summe") or 0)}
                              for g in ("werkzeug_kauf", "werkzeug_ersatz")],
                "tage": SCHMIED_TAGE}

    def haeuser() -> dict[str, Any]:
        vertraege = fdb.frage(
            server, "SELECT haus, gesperrt, gekuendigt FROM hausmiete ORDER BY haus",
            grenze=500)
        schuld = fdb.frage(
            server, "SELECT COUNT(*) AS zahl, SUM(betrag) AS summe FROM haus_schuld", grenze=1)
        marken = ", ".join(":g" + str(i) for i in range(len(HAUS_GRUENDE)))
        werte: dict[str, Any] = {"g" + str(i): g for i, g in enumerate(HAUS_GRUENDE)}
        werte["ab"] = _utc_vor(SCHMIED_TAGE)
        gelesen = {z.get("grund"): z for z in fdb.frage(
            server,
            "SELECT grund, COUNT(*) AS anzahl, SUM(ABS(betrag)) AS summe FROM buchungen "
            "WHERE grund IN (" + marken + ") AND zeitpunkt >= :ab GROUP BY grund",
            werte, grenze=10)}
        stufen = haus_stufen(server)
        je_stufe: dict[str, dict[str, int]] = {}
        for v in vertraege:
            z = je_stufe.setdefault(stufen.get(str(v.get("haus"))) or "", {"vermietet": 0,
                                                                          "gesperrt": 0,
                                                                          "gekuendigt": 0})
            z["vermietet"] += 1
            z["gesperrt"] += 1 if v.get("gesperrt") else 0
            z["gekuendigt"] += 1 if v.get("gekuendigt") else 0
        s = schuld[0] if schuld else {}
        return {
            "je_stufe": [{"stufe": k, **je_stufe[k]} for k in sorted(je_stufe)],
            "vermietet": len(vertraege),
            "gesamt": len(stufen),
            "schuld_zahl": int(s.get("zahl") or 0),
            "schuld_summe": int(s.get("summe") or 0),
            "einnahmen": [{"grund": g, "anzahl": int((gelesen.get(g) or {}).get("anzahl") or 0),
                           "summe": int((gelesen.get(g) or {}).get("summe") or 0)}
                          for g in HAUS_GRUENDE],
            "tage": SCHMIED_TAGE,
        }

    block("faecher", faecher)
    block("schuldner", schuldner)
    block("schmied", schmied)
    block("verzierungen", verzierungen)
    block("werbung", werbung)
    block("berufsstufen", berufsstufen)
    block("werkzeuge", werkzeuge)
    block("haeuser", haeuser)
    if letzter is not None and all(ergebnis[k] is None for k in ergebnis):
        raise letzter
    ergebnis["schmied_tage"] = SCHMIED_TAGE
    return ergebnis
