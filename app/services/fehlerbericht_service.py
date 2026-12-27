"""Fehlerberichte der Spieler (/bugreport) - ein kleines Ticketsystem [27.12.2026].

ZWEI SCHREIBER, ZWEI TABELLEN. Den Bericht und den Stand, den der Spieler sieht, schreibt nur
das Plugin (``fehlerberichte``); der Manager liest dort ueber ``freimarken_db_service.frage``.
Bearbeiter, interne Notiz und der gewuenschte Stand stehen in ``FehlerTicket`` (Manager).

DER RUECKWEG ist ``freimarken bugreport <nummer> <uuid> <nutzlast>`` an der Konsole
(FehlerNutzlast im Plugin). Ob er ankam, sagt die Zeile des Plugins: Der Takt schickt, bis sie
Stand und Antwort zeigt. Laeuft der Server nicht, wartet das Ticket bis zum naechsten Start.
"""
from __future__ import annotations

import base64
import re
from datetime import datetime, timedelta, timezone
from typing import Any

from sqlalchemy import select
from sqlalchemy.orm import Session

from app.models.fehler_ticket import FehlerTicket
from app.models.server import Server
from app.services import freimarken_db_service as fdb
from app.services import freimarken_spieldaten_service as spieldaten

GRENZE = 200
ANTWORT_HOECHSTENS = 256      # Fehlerbericht.LAENGSTER_TEXT im Plugin
NOTIZ_HOECHSTENS = 2000
ERNEUT_NACH = timedelta(seconds=60)
AKTION = "fehlerbericht.bearbeitet"

# Fehlerstand im Plugin -> Wort im Manager.
STAENDE = {"OFFEN": "Offen", "IN_ARBEIT": "In Arbeit", "BEHOBEN": "Behoben",
           "KEIN_FEHLER": "Kein Fehler"}
FERTIG = ("BEHOBEN", "KEIN_FEHLER")
FILTER = ("offen", "erledigt")

_UUID = re.compile(r"[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}")
_SPALTEN = ("nummer, melder, text, welt, x, y, z, umgebung, gemeldet_am, stand, antwort, "
            "geaendert_am")


def _jetzt() -> datetime:
    return datetime.now(timezone.utc)


def _einzeilig(text: str) -> str:
    return " ".join("".join(z if z.isprintable() else " " for z in text or "").split())


def _tickets(db: Session, server_id: int) -> dict[tuple[int, str], FehlerTicket]:
    return {(t.nummer, t.melder): t for t in db.scalars(
        select(FehlerTicket).where(FehlerTicket.server_id == server_id))}


def _offene_im_spiel(server: Server, tickets: dict[tuple[int, str], FehlerTicket],
                     spalten: str, grenze: int) -> list[dict[str, Any]]:
    """Was im Spiel offen steht, dazu was der Manager wieder geoeffnet hat und das Plugin noch
    nicht weiss (Server gestoppt)."""
    wieder = [n for (n, _), t in tickets.items()
              if t.zugestellt_am is None and t.stand not in FERTIG][:100]
    werte = {"n" + str(i): n for i, n in enumerate(wieder)}
    dazu = " OR nummer IN (" + ", ".join(":" + k for k in werte) + ")" if werte else ""
    return fdb.frage(server, "SELECT " + spalten + " FROM fehlerberichte "
                             "WHERE stand IN ('OFFEN', 'IN_ARBEIT')" + dazu
                             + " ORDER BY nummer", werte, grenze=grenze)


def offene_zahl(db: Session, server: Server) -> int:
    """Offen ist, was der Manager nicht schon erledigt hat - eine Antwort, die noch auf den
    Serverstart wartet, ist keine Arbeit mehr."""
    tickets = _tickets(db, server.id)
    fertig = {k for k, t in tickets.items() if t.stand in FERTIG}
    return sum((int(z["nummer"]), str(z["melder"])) not in fertig
               for z in _offene_im_spiel(server, tickets, "nummer, melder", 5000))


def liste(db: Session, server: Server, welche: str = "offen") -> list[dict[str, Any]]:
    """Offene: aelteste zuerst, sie warten am laengsten. Erledigte: neueste zuerst."""
    tickets = _tickets(db, server.id)
    # Ein Ticket kann dem Plugin voraus sein: darum beide Filter ueber den Stand des Tickets,
    # nicht im SQL allein.
    if welche == "erledigt":
        zeilen = fdb.frage(server, "SELECT " + _SPALTEN + " FROM fehlerberichte "
                                   "ORDER BY nummer DESC", grenze=GRENZE * 5)
    else:
        zeilen = _offene_im_spiel(server, tickets, _SPALTEN, GRENZE * 5)
    namen = spieldaten.namen(server) if zeilen else {}
    raus: list[dict[str, Any]] = []
    for z in zeilen:
        melder = str(z.get("melder") or "")
        ticket = tickets.get((int(z["nummer"]), melder))
        stand = ticket.stand if ticket else str(z.get("stand") or "")
        if (stand in FERTIG) != (welche == "erledigt"):
            continue
        ort = f"{z.get('x')} {z.get('y')} {z.get('z')}"
        raus.append({
            "nummer": int(z["nummer"]), "melder": melder,
            "melder_name": spieldaten.beschriftung(melder, namen),
            "text": str(z.get("text") or ""), "umgebung": str(z.get("umgebung") or ""),
            "welt": str(z.get("welt") or ""), "ort": ort,
            "gemeldet_am": z.get("gemeldet_am"),
            "stand": stand, "stand_wort": STAENDE.get(stand, stand),
            "antwort": ticket.antwort if ticket else str(z.get("antwort") or ""),
            "notiz": ticket.notiz if ticket else "",
            "bearbeiter": ticket.bearbeiter if ticket else "",
            "geaendert_am": ticket.geaendert_am if ticket else z.get("geaendert_am"),
            "wartet": ticket is not None and ticket.zugestellt_am is None,
        })
        if len(raus) >= GRENZE:
            break
    return raus


def bearbeite(db: Session, server: Server, *, nummer: int, melder: str, stand: str,
              antwort: str, notiz: str, bearbeiter: str) -> tuple[bool, str]:
    """Speichert die Bearbeitung und schickt sie gleich los. ``(ok, Satz fuer die Seite)``."""
    if stand not in STAENDE:
        return False, "Bitte einen Stand auswählen."
    text = _einzeilig(antwort)
    if len(text) > ANTWORT_HOECHSTENS:
        return False, f"Die Antwort ist zu lang: höchstens {ANTWORT_HOECHSTENS} Zeichen."
    if not _UUID.fullmatch(melder):
        return False, "Diesen Bericht gibt es nicht."
    da = fdb.frage(server, "SELECT stand, antwort FROM fehlerberichte WHERE nummer = :nummer "
                           "AND melder = :melder", {"nummer": nummer, "melder": melder}, grenze=1)
    if not da:
        return False, "Diesen Bericht gibt es nicht."
    ticket = db.scalar(select(FehlerTicket).where(
        FehlerTicket.server_id == server.id, FehlerTicket.nummer == nummer,
        FehlerTicket.melder == melder))
    if ticket is None:
        ticket = FehlerTicket(server_id=server.id, nummer=nummer, melder=melder)
        db.add(ticket)
    ticket.stand, ticket.antwort = stand, text
    ticket.notiz = (notiz or "").strip()[:NOTIZ_HOECHSTENS]
    ticket.bearbeiter = (bearbeiter or "")[:80]
    ticket.geaendert_am = _jetzt()
    ticket.gesendet_am = None
    # Nur eine interne Notiz geaendert: Dann gibt es im Spiel nichts zu tun.
    gleich = (str(da[0].get("stand")), str(da[0].get("antwort") or "")) == (stand, text)
    ticket.zugestellt_am = _jetzt() if gleich else None
    db.commit()
    if gleich:
        return True, f"Bericht {nummer} gespeichert."
    nachricht = stand in FERTIG or bool(text)
    if _sende(db, server, ticket):
        return True, (f"Bericht {nummer} gespeichert. Der Spieler liest es jetzt oder beim "
                      "nächsten Betreten." if nachricht else f"Bericht {nummer} gespeichert.")
    return True, (f"Bericht {nummer} gespeichert. Der Server läuft gerade nicht; ins Spiel geht "
                  "es nach dem nächsten Start.")


def konsolenzeile(ticket: FehlerTicket) -> str:
    """Die Antwort ist freier Text und darum Base64URL (die Konsole liest zeilenweise)."""
    if ticket.stand not in STAENDE or not _UUID.fullmatch(ticket.melder):
        raise ValueError("Kein gültiges Ticket")
    roh = (ticket.stand + chr(10) + _einzeilig(ticket.antwort)).encode("utf-8")
    return ("freimarken bugreport " + str(int(ticket.nummer)) + " " + ticket.melder + " "
            + base64.urlsafe_b64encode(roh).decode("ascii").rstrip("="))


def _sende(db: Session, server: Server, ticket: FehlerTicket) -> bool:
    from app.services import process_service

    if not process_service.is_running(server.id):
        return False
    ok, _ = process_service.send_console_command(
        db, server, konsolenzeile(ticket), None, system_fallback=True,
        leise="bugreport " + str(ticket.nummer))
    if ok:
        ticket.gesendet_am = _jetzt()
        db.commit()
    return ok


def takt() -> None:
    """Prueft, was angekommen ist, und schickt den Rest noch einmal. Ohne wartende Tickets nur
    eine Abfrage an die SQLite des Managers."""
    from app.db.session import SessionLocal
    from app.services import process_service

    with SessionLocal() as db:
        for ticket in list(db.scalars(select(FehlerTicket).where(
                FehlerTicket.zugestellt_am.is_(None)).order_by(FehlerTicket.id).limit(50))):
            server = db.get(Server, ticket.server_id)
            if server is None or not process_service.is_running(server.id):
                continue
            da = fdb.frage(server, "SELECT stand, antwort FROM fehlerberichte "
                                   "WHERE nummer = :nummer AND melder = :melder",
                           {"nummer": ticket.nummer, "melder": ticket.melder}, grenze=1)
            # Ohne Zeile (Datenbank neu aufgesetzt) gibt es niemanden mehr, der wartet.
            if not da or (str(da[0].get("stand")), str(da[0].get("antwort") or "")) == (
                    ticket.stand, ticket.antwort):
                ticket.zugestellt_am = _jetzt()
                db.commit()
                continue
            zuletzt = ticket.gesendet_am
            if zuletzt is not None and zuletzt.tzinfo is None:
                zuletzt = zuletzt.replace(tzinfo=timezone.utc)
            if zuletzt is None or _jetzt() - zuletzt >= ERNEUT_NACH:
                _sende(db, server, ticket)
