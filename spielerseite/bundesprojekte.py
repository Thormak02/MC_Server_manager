"""Die Bundesprojekte - ``GET /bundesprojekte``: offene Projekte mit Balken, erreichte und
gebaute als Geschichte, je Projekt die groessten Spender.

Die Tabellen ``bundesprojekte`` und ``bundesprojekt_spenden`` fuellt allein das Plugin
(Datenbank.java, Schritte 73 und 74). Die Seite liest nur.

Zwei Regeln, die das Plugin vorgibt:
- Spenden sind nach oben offen: ``stand`` kann ueber ``ziel`` liegen. Der Balken bleibt
  voll, die Zahl darunter nennt den wahren Stand.
- Ein geschlossenes Projekt hat jede Spende zurueckgezahlt (``erstattet``). Fuer so ein
  Projekt steht hier KEINE Spenderliste: Wer zurueckbekam, was er gab, hat nichts gespendet.
Namen laufen wie ueberall ueber ``oeffentliche_namen`` (ohne Namen steht dort nichts).
"""
from __future__ import annotations

from typing import Any

from spielerseite.einstellungen import Einstellungen
from spielerseite.namen import oeffentliche_namen

SQL_BUNDESPROJEKTE = (
    "SELECT id, schluessel, name, beschreibung, ziel, stand, zustand, erstattet, "
    "eroeffnet_am, erreicht_am, beendet_am FROM bundesprojekte "
    "ORDER BY eroeffnet_am DESC, id DESC LIMIT :grenze")

SQL_SPENDER = (
    "SELECT spieler, summe FROM bundesprojekt_spenden WHERE projekt_id = :projekt "
    "ORDER BY summe DESC, zuletzt_am, spieler LIMIT :grenze")

# Die Schluessel sind die von Bundesprojekt.java (Zustand). Ein Wort, das hier fehlt,
# schreibt ein neueres Plugin - die Seite zeigt dann den Rohwert, nie nichts.
ZUSTAENDE = {
    "offen": "Spenden willkommen",
    "erreicht": "Ziel erreicht",
    "gebaut": "Gebaut",
    "geschlossen": "Abgebrochen",
}
# Offen heisst: sie nehmen noch Spenden - die Reihenfolge der Seite.
LAUFENDE = ("offen", "erreicht")

SPENDER_HOECHSTENS = 10


def prozent(stand: int, ziel: int) -> int:
    """Ganze Prozent des Ziels, nach unten (99,9 sind noch keine 100). Ein Ziel von 0 gibt es
    im Plugin nicht; hier wuerde es 100 heissen und nicht durch null teilen."""
    if ziel <= 0:
        return 100
    return max(0, stand * 100 // ziel)


def lies_projekte(leser: Any, *, einstellungen: Einstellungen) -> dict[str, list[dict[str, Any]]]:
    """``{"laufend": [...], "geschichte": [...]}``. Ein DatenFehler geht an den Aufrufer."""
    grenze = einstellungen.listen_hoechstens
    zeilen = leser.frage(SQL_BUNDESPROJEKTE, {"grenze": grenze}, grenze=grenze)
    projekte: list[dict[str, Any]] = []
    for z in zeilen:
        stand, ziel = int(z.get("stand") or 0), int(z.get("ziel") or 0)
        zustand = str(z.get("zustand") or "")
        projekte.append({
            "id": z.get("id"),
            "name": z.get("name") or z.get("schluessel") or "",
            "beschreibung": z.get("beschreibung") or "",
            "ziel": ziel,
            "stand": stand,
            "prozent": prozent(stand, ziel),
            "voll": min(stand, ziel),
            "zustand": zustand,
            "zustand_wort": ZUSTAENDE.get(zustand) or zustand,
            "laufend": zustand in LAUFENDE,
            "erstattet": bool(z.get("erstattet")),
            "eroeffnet_am": z.get("eroeffnet_am"),
            "erreicht_am": z.get("erreicht_am"),
            "beendet_am": z.get("beendet_am"),
            "spender": [],
        })
    # Pro Projekt eine Abfrage: ein Projekt ist selten und die Zeilen gehen durch den
    # Zwischenspeicher. Ein erstattetes Projekt wird gar nicht erst gefragt.
    for p in projekte:
        if p["erstattet"]:
            continue
        zeilen = leser.frage(SQL_SPENDER, {"projekt": p["id"], "grenze": SPENDER_HOECHSTENS},
                             grenze=SPENDER_HOECHSTENS)
        namen = oeffentliche_namen(leser, [z.get("spieler") for z in zeilen], einstellungen)
        p["spender"] = [{"platz": platz,
                         "name": namen.get(str(z.get("spieler") or ""), ""),
                         "summe": int(z.get("summe") or 0)}
                        for platz, z in enumerate(zeilen, start=1)]
    return {"laufend": [p for p in projekte if p["laufend"]],
            "geschichte": [p for p in projekte if not p["laufend"]]}
