"""Der Markt von außen - ``GET /markt``, öffentlich: wer handelt was zu welchem Preis.

Dieselbe Auskunft wie ``/markt suchen <Gegenstand>`` im Spiel (``Warensuche`` im Plugin,
gebaut 11.12.2026), aus der Tabelle ``kistenshop``, die allein das Plugin füllt. Gelesen
werden Ort (Welt, Schildstelle), Besitzer, Menge, die zwei Preise und die Ware - nie die
Kistenstelle, nie der Warenname des Schildes (er ist gekürzt und wird auch im Plugin nie
verglichen) und nie die Freigaben.

DIE WARE steht wie beim Auftragsbrett als Muster in ``ware`` (``Ladenware.alsText``);
gelesen wird nur ihre Kennung über ``auftragsbrett.ware_aus_muster`` - EINE Stelle für das
Lesen eines Musters. Was nicht lesbar ist, fällt aus der Suche heraus. Ein langes Muster
liefert die Datenbank gar nicht erst aus (``CASE`` im Satz).

DIE REIHENFOLGE wie im Spiel: erst wer VERKAUFT, nach Preis je Stück aufsteigend, dann wer
nur ANKAUFT, nach Ankauf je Stück absteigend; bei Gleichstand nach der Stelle.

DER BESTAND (wie viel in der Kiste liegt) steht nicht in der Datenbank - ihn kennt nur der
laufende Server. Die Seite nennt ihn darum nicht.
"""
from __future__ import annotations

import re
from functools import cmp_to_key, lru_cache
from typing import Any

from spielerseite.auftragsbrett import MUSTER_HOECHST, ware_aus_muster, warenname
from spielerseite.einstellungen import Einstellungen
from spielerseite.namen import oeffentliche_namen

# So viele Shops liest die Seite höchstens - die Suche läuft danach in Python.
SHOPS_HOECHST = 5000

SQL_SHOPS = (
    "SELECT welt, schild_x, schild_y, schild_z, besitzer, menge, kaufpreis, verkaufpreis, "
    "CASE WHEN LENGTH(ware) <= " + str(MUSTER_HOECHST) + " THEN ware END AS ware "
    "FROM kistenshop ORDER BY welt, schild_x, schild_y, schild_z LIMIT :grenze")

# Was als gesuchter Gegenstand gilt - wie eine Kennung ohne ``minecraft:``.
MUSTER_GESUCHT = re.compile(r"[a-z0-9_]{1,64}")


@lru_cache(maxsize=SHOPS_HOECHST)
def _ware(muster: Any) -> tuple[str, bool] | None:
    """``ware_aus_muster`` mit Gedächtnis [B40]: Ein Muster ist unveränderlich, sein
    Ergebnis also auch. Ohne Merker lief je ``GET /markt`` für JEDEN Shop base64, gzip und
    der NBT-Lauf neu - anonyme Anfragen in Folge banden CPU im Verhältnis zur Shopzahl."""
    return ware_aus_muster(muster)


def _zahl(wert: Any) -> int:
    return int(wert or 0)


def gesucht_aus(roh: Any) -> str:
    """Das Suchwort klein und ohne ``minecraft:`` - leer, wenn es keines ist."""
    if not isinstance(roh, str):
        return ""
    wort = roh.strip().lower()
    if wort.startswith("minecraft:"):
        wort = wort[len("minecraft:"):]
    return wort if MUSTER_GESUCHT.fullmatch(wort) else ""


def _vergleich(a: dict[str, Any], b: dict[str, Any]) -> int:
    # Über Kreuz gerechnet wie Warensuche.REIHENFOLGE - eine Division rundete.
    if (a["kauf"] > 0) != (b["kauf"] > 0):
        return -1 if a["kauf"] > 0 else 1
    if a["kauf"] > 0:
        links, rechts = a["kauf"] * b["menge"], b["kauf"] * a["menge"]
    else:
        links, rechts = b["ankauf"] * a["menge"], a["ankauf"] * b["menge"]
    if links != rechts:
        return -1 if links < rechts else 1
    return -1 if a["stelle"] < b["stelle"] else (1 if a["stelle"] > b["stelle"] else 0)


def lies_markt(leser: Any, gesucht: str, *, hoechstens: int,
               einstellungen: Einstellungen) -> dict[str, Any]:
    """Die Gegenstände im Handel (je mit Zahl der Shops) und - bei einem Suchwort - die
    Treffer in der Reihenfolge des Spiels, höchstens ``hoechstens``."""
    grenze = SHOPS_HOECHST + 1
    zeilen = leser.frage(SQL_SHOPS, {"grenze": grenze}, grenze=grenze)
    unvollstaendig = len(zeilen) > SHOPS_HOECHST
    gegenstaende: dict[str, int] = {}
    treffer: list[dict[str, Any]] = []
    for z in zeilen[:SHOPS_HOECHST]:
        muster = z.get("ware")
        hashbar = isinstance(muster, (str, bytes, type(None)))
        ware = _ware(muster) if hashbar else ware_aus_muster(muster)
        if ware is None:
            continue
        kennung, besonders = ware
        kauf, ankauf = _zahl(z.get("kaufpreis")), _zahl(z.get("verkaufpreis"))
        if kauf <= 0 and ankauf <= 0:
            continue
        gegenstaende[kennung] = gegenstaende.get(kennung, 0) + 1
        if kennung != gesucht:
            continue
        welt = str(z.get("welt") or "")
        treffer.append({
            "welt": welt.split(":", 1)[-1],
            "x": _zahl(z.get("schild_x")), "y": _zahl(z.get("schild_y")),
            "z": _zahl(z.get("schild_z")),
            "stelle": (welt, _zahl(z.get("schild_x")), _zahl(z.get("schild_y")),
                       _zahl(z.get("schild_z"))),
            "besitzer_kennung": z.get("besitzer"),
            "menge": max(1, _zahl(z.get("menge"))),
            "kauf": kauf, "ankauf": ankauf, "besonders": besonders,
        })
    treffer.sort(key=cmp_to_key(_vergleich))
    gekuerzt = len(treffer) > hoechstens
    treffer = treffer[:hoechstens]
    namen = oeffentliche_namen(leser, [t["besitzer_kennung"] for t in treffer
                                       if t["besitzer_kennung"]], einstellungen)
    for t in treffer:
        kennung = t.pop("besitzer_kennung")
        t["besitzer"] = namen.get(str(kennung), "") if kennung else ""
        t["bund"] = not kennung
        del t["stelle"]
    return {
        "gesucht": gesucht,
        "gesucht_name": warenname(gesucht) if gesucht else "",
        "treffer": treffer,
        "gekuerzt": gekuerzt,
        "unvollstaendig": unvollstaendig,
        "gegenstaende": [{"kennung": k, "name": warenname(k), "shops": n}
                         for k, n in sorted(gegenstaende.items())],
    }


