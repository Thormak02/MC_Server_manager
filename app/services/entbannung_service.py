"""Entbannungsantraege von der Spielerseite - lesen und beantworten (40g).

Die Antraege schreibt die SEITE (``entbannungsantraege``, spielerseite/entbannung.py); der
Manager liest sie und schreibt nur die Antwort (``entbannungsstand``) - eine Tabelle, ein
Schreiber (spielerseite/eigene_tabellen.json). Alles geht ueber
``spielerseite_db_service`` und dessen weisse Liste.

ANNEHMEN HEBT DEN BANN NICHT HIER AUF. Aufgehoben wird ausschliesslich im Plugin mit
``/strafe aufheben <nummer> <grund>`` (Ansage, Rechteriegel, Protokoll - siehe
``freimarken_moderation_service``). Der Manager schickt GENAU diesen Befehl an die Konsole
des gewaehlten Servers, und zwar ueber ``process_service.send_console_command`` (dieselbe
Engstelle mit Rollenpruefung und Protokoll wie jede Konsolenzeile). Darf der Bearbeiter
die Konsole nicht bedienen oder laeuft der Server nicht, bleibt der Vermerk stehen, und
die Seite zeigt den Befehl zum Kopieren. Ob das Plugin aufgehoben hat, sagt die Konsole -
diese Seite erfaehrt es nicht.
"""
from __future__ import annotations

import re
from typing import Any

from app.services import process_service
from app.services import spielerseite_db_service as sdb

GRENZE = 200
ANTWORT_HOECHSTENS = 1000
ZUSTAENDE = ("angenommen", "abgelehnt", "verworfen")
# "verworfen": ein fremder Antrag. Zaehlt nicht gegen die Grenze je Bann, der Antragsteller
# liest keine Antwort, und die Seite loescht ihn im naechsten Takt (spielerseite/entbannung.py).
MUSTER_NUMMER = re.compile(r"EB-[23456789ABCDEFGHJKLMNPQRSTUVWXYZ]{8}")
AKTION = "entbannung.antwort"

SQL_LISTE = (
    "SELECT a.nummer, a.spieler, a.name, a.strafe, a.text, a.eingegangen_am, s.zustand, "
    "s.antwort, s.bearbeiter, s.geaendert_am FROM entbannungsantraege a "
    "LEFT JOIN entbannungsstand s ON s.nummer = a.nummer "
    "ORDER BY CASE WHEN s.nummer IS NULL THEN 0 ELSE 1 END, a.eingegangen_am DESC "
    "LIMIT :grenze")
SQL_EINER = ("SELECT a.nummer, a.spieler, a.name, a.strafe, s.zustand "
             "FROM entbannungsantraege a LEFT JOIN entbannungsstand s ON s.nummer = a.nummer "
             "WHERE a.nummer = :nummer")
SQL_OFFENE_ZAHL = ("SELECT COUNT(*) AS zahl FROM entbannungsantraege a WHERE a.nummer NOT IN "
                   "(SELECT s.nummer FROM entbannungsstand s)")
SQL_ANTWORTEN = (
    "INSERT INTO entbannungsstand (nummer, zustand, antwort, bearbeiter, geaendert_am) "
    "SELECT a.nummer, :zustand, :antwort, :bearbeiter, :jetzt FROM entbannungsantraege a "
    "WHERE a.nummer = :nummer AND a.nummer NOT IN (SELECT s.nummer FROM entbannungsstand s)")
# Die Seite loescht einen Antrag (Frist: spielerseite/entbannung.py); die Antwort geht mit ihm.
SQL_VERWAISTE_LOESCHEN = ("DELETE FROM entbannungsstand WHERE nummer NOT IN "
                          "(SELECT nummer FROM entbannungsantraege)")


def liste() -> list[dict[str, Any]]:
    """Offene zuerst, dann die neuesten. Nur lesend - aufgeraeumt wird im Takt."""
    return sdb.lies(SQL_LISTE, {"grenze": GRENZE}, grenze=GRENZE)


def raeume_verwaiste_auf() -> int:
    """Antworten, deren Antrag die Seite geloescht hat. Ruft der Takt des Managers
    (``shop_takt_service.planer_takt``)."""
    return sdb.schreibe(SQL_VERWAISTE_LOESCHEN)


def offene_zahl() -> int:
    zeilen = sdb.lies(SQL_OFFENE_ZAHL, grenze=1)
    return int(zeilen[0].get("zahl") or 0) if zeilen else 0


def befehl(strafe: int, nummer: str) -> str:
    """Der Befehl des Plugins - ohne Schraegstrich, so wie die Konsole ihn nimmt."""
    return "strafe aufheben " + str(int(strafe)) + " Entbannungsantrag " + nummer + " angenommen"


def antworte(db, *, nummer: str, zustand: str, antwort: str, bearbeiter: str, user_id: int,
             server=None) -> tuple[bool, str, str]:
    """Vermerkt die Antwort. Bei ``angenommen`` und einem Server geht der Befehl an dessen
    Konsole. Gibt (ok, Satz, Befehl zum Kopieren oder "")."""
    nummer = (nummer or "").strip().upper()
    if not MUSTER_NUMMER.fullmatch(nummer):
        return False, "Unbekannte Antragsnummer.", ""
    if zustand not in ZUSTAENDE:
        return False, "Bitte annehmen, ablehnen oder verwerfen.", ""
    text = " ".join("".join(z if z.isprintable() else " " for z in antwort or "").split())
    zeilen = sdb.lies(SQL_EINER, {"nummer": nummer}, grenze=1)
    if not zeilen:
        return False, "Diesen Antrag gibt es nicht (mehr) - der Bann ist vielleicht vorbei.", ""
    if zeilen[0].get("zustand"):
        return False, "Dieser Antrag ist schon beantwortet.", ""
    geschrieben = sdb.schreibe(SQL_ANTWORTEN, {
        "nummer": nummer, "zustand": zustand, "antwort": text[:ANTWORT_HOECHSTENS],
        "bearbeiter": (bearbeiter or "")[:80], "jetzt": sdb.fuer_datenbank()})
    if geschrieben != 1:
        return False, "Dieser Antrag ist schon beantwortet.", ""
    if zustand == "verworfen":
        return True, ("Verworfen. Der Antrag zaehlt nicht gegen den Bann, und die Seite "
                      "loescht ihn."), ""
    if zustand != "angenommen":
        return True, "Abgelehnt und vermerkt. Der Spieler liest die Antwort mit seiner Nummer.", ""
    zeile = befehl(int(zeilen[0]["strafe"]), nummer)
    if server is None:
        return True, "Angenommen und vermerkt. Den Bann hebt dieser Befehl auf:", zeile
    ok, meldung = process_service.send_console_command(db, server, zeile, user_id)
    if not ok:
        return True, ("Angenommen und vermerkt, aber nicht gesendet (" + meldung + "). Den "
                      "Bann hebt dieser Befehl auf:"), zeile
    return True, ("Angenommen, vermerkt und an die Konsole gesendet. Ob das Plugin den Bann "
                  "aufgehoben hat, steht in der Serverkonsole."), zeile
