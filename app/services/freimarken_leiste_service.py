"""Die EINE Leiste des Freimarken-Bereichs [R62].

Wunsch des Nutzers: keine Trennung mehr zwischen Verwaltung (Shop, Bestellungen ...),
Server (Konsole, Backups ...) und Einstellungen (Wirtschaft, Raenge ...). Eine Leiste mit
Gruppen, auf jeder Freimarken-Seite gleich - base.html zeigt sie, keine Seite bindet sie
selbst ein. Hier entsteht nur das Modell (``leiste``), die Vorlage
(_freimarken_leiste.html) malt es; die Proben lesen dasselbe Modell.

JEDER EINTRAG NUR FUER DIE STUFE, DIE SEINE ROUTE HEREINLAESST - sonst ein Reiter, der mit
403 antwortet. Die Stufen stehen in GRUPPEN und spiegeln die Tore der Routen (freimarken.py,
shop.py, dsgvo.py, entbannung.py, wiki.py, datei_vorlagen.py); die Probe
test_freimarken_leiste ruft je Rolle jedes Ziel wirklich auf.

KOSTEN: hoechstens zwei kleine Abfragen an die Datenbank des MANAGERS (welcher Server, darf
der Nutzer ihn sehen) und nur auf Seiten des Bereichs. Nie die Spieldatenbank, nie die der
Spielerseite: Diese Leiste rendert jede Seite, eine tote Datenbank kostete dort ihre Frist.
"""
from __future__ import annotations

import logging
import re
from typing import Any

from sqlalchemy.orm import Session

from app.core.constants import UserRole
from app.core.permissions import has_minimum_role

LOG = logging.getLogger(__name__)

_LESEN = UserRole.VIEW_ONLY.value
_MODERATOR = UserRole.MODERATOR.value
_ADMIN = UserRole.ADMIN.value
_SUPER = UserRole.SUPER_ADMIN.value

UEBERSICHT = "/freimarken"

# Je Eintrag (Art, Ziel, Name, Stufe). Arten:
#   global   - feste Adresse, ohne Server
#   server   - /servers/<id> + Ziel; verlangt can_view_server
#   katalog  - /freimarken/<id>/<Ziel>; verlangt can_view_server; der Name kommt aus dem
#              Feldkatalog (None), ausser er waere dort zweideutig
GRUPPEN: tuple[tuple[str, str, tuple[tuple[str, str, str | None, str], ...]], ...] = (
    ("uebersicht", "Uebersicht", (
        ("global", UEBERSICHT, "Uebersicht", _MODERATOR),
    )),
    ("server", "Server", (
        ("server", "", "Server Details", _LESEN),
        ("server", "/console", "Konsole", _LESEN),
        ("server", "/logs", "Logs", _LESEN),
        ("server", "/schedules", "Scheduling", _LESEN),
        ("server", "/backups", "Backups", _LESEN),
        ("server", "/files", "Dateien", _LESEN),
        ("server", "/content", "Mods & Inhalte", _LESEN),
        ("server", "/access", "OP/Bans/Whitelist", _LESEN),
        ("server", "/vorlage", "Vorlage", _SUPER),
        ("global", "/freimarken/betrieb", "Start und Wartung", _ADMIN),
        ("katalog", "betrieb", None, _MODERATOR),
    )),
    ("spielwelt", "Spielwelt", (
        ("katalog", "welten", None, _MODERATOR),
        ("katalog", "farmschutz", None, _MODERATOR),
        ("katalog", "gegner", None, _MODERATOR),
        ("katalog", "spiele", None, _MODERATOR),
        ("katalog", "gedenken", None, _MODERATOR),
        ("katalog", "projekte", None, _MODERATOR),
        ("katalog", "texte", None, _MODERATOR),
    )),
    ("wirtschaft", "Wirtschaft", (
        ("katalog", "wirtschaft", None, _MODERATOR),
        ("katalog", "waehrung", None, _MODERATOR),
        ("katalog", "laeden", None, _MODERATOR),
        ("katalog", "berufe", None, _MODERATOR),
        ("katalog", "raenge", None, _MODERATOR),
        ("katalog", "konten", None, _MODERATOR),
        ("katalog", "besitz", None, _MODERATOR),
        ("katalog", "dienste", None, _MODERATOR),
    )),
    ("spieler", "Spieler", (
        ("katalog", "moderation", None, _MODERATOR),
        ("katalog", "strafen", None, _MODERATOR),
        ("katalog", "blockbuch", None, _MODERATOR),
        ("katalog", "vorgaenge", None, _MODERATOR),
        ("global", "/entbannungen", "Entbannungsantraege", _MODERATOR),
        ("katalog", "mitglieder", None, _MODERATOR),
        ("katalog", "protokoll", None, _MODERATOR),
    )),
    ("shop", "Shop", (
        ("global", "/shop", "Shop", _SUPER),
        ("global", "/bestellungen", "Bestellungen", _ADMIN),
        ("global", "/dsgvo", "Datenschutz", _SUPER),
    )),
    # Hier landet jede Katalogseite, die oben niemand eingeordnet hat - eine neue Seite in
    # freimarken_felder.yml darf nicht verschwinden, nur weil sie hier fehlt.
    ("weitere", "Weitere", ()),
    ("wiki", "Team-Wiki", (
        ("global", "/wiki", "Team-Wiki", _MODERATOR),
    )),
)
AUFFANG = "weitere"

# "Betrieb" gab es zweimal: diese Katalogseite (Schalter in der config.yml des Plugins) und
# /freimarken/betrieb (Startcheck, Wartungspause, Probephase). Der Katalog behaelt seinen
# Namen, gezeigt wird ueberall dieser.
KATALOGNAMEN = {"betrieb": "Betrieb-Einstellungen"}

# Was zum Bereich gehoert, ohne dass ein Server gefragt werden muss.
_BEREICH = ("/freimarken", "/shop", "/bestellungen", "/dsgvo", "/entbannungen", "/wiki")
_SERVERSEITE = re.compile(r"^/servers/(\d+)(?:/|$)")

ZUSTAND_WORT = {
    "running": "laeuft", "stopped": "steht", "offline": "steht", "starting": "startet",
    "stopping": "stoppt", "restarting": "startet neu", "crashed": "abgestuerzt",
    "error": "Fehler", "backup_running": "Backup laeuft", "provisioning": "wird eingerichtet",
    "sleeping": "schlaeft",
}


def seitenname(seite: dict[str, Any]) -> str:
    """Der Anzeigename einer Katalogseite - in der Leiste und in ihrer Ueberschrift."""
    schluessel = str(seite.get("schluessel") or "")
    return KATALOGNAMEN.get(schluessel) or str(seite.get("name") or schluessel)


def zustand(server: Any) -> dict[str, str]:
    """``text`` (laeuft, steht ...) und ``farbe`` (Klasse status-dot-...)."""
    from app.services.server_service import server_status_view

    ansicht = server_status_view(server)
    return {"text": ZUSTAND_WORT.get(ansicht["status"], ansicht["status"]),
            "farbe": ansicht["color"]}


def _liegt_auf(ziel: str, pfad: str) -> bool:
    return pfad == ziel or pfad.startswith(ziel + "/")


def _katalog() -> list[dict[str, Any]]:
    """Ein unlesbarer Katalog nimmt nur seine Eintraege mit, nicht die Leiste."""
    try:
        from app.services.freimarken_service import seiten

        return seiten()
    except Exception:  # noqa: BLE001 - eine Leiste ist keinen Absturz wert
        LOG.exception("Freimarken-Leiste: Feldkatalog nicht lesbar")
        return []


def gruppen_fuer(rolle: str, server_id: int | None, pfad: str = "",
                 seiten: list[dict[str, Any]] | None = None,
                 offene_bestellungen: int | None = None) -> list[dict[str, Any]]:
    """Die Gruppen mit ihren Eintraegen fuer diese Rolle - leere fehlen.

    ``server_id`` ist ``None``, wenn es keinen Freimarken-Server gibt oder der Nutzer ihn
    nicht sehen darf: Dann fehlen alle Eintraege, die ihn brauchen.
    """
    katalog = {str(s.get("schluessel") or ""): s
               for s in (_katalog() if seiten is None else seiten)}
    eingeordnet = {ziel for _, _, eintraege in GRUPPEN
                   for art, ziel, _, _ in eintraege if art == "katalog"}
    rest = tuple(("katalog", schluessel, None, _MODERATOR)
                 for schluessel in katalog if schluessel and schluessel not in eingeordnet)

    raus: list[dict[str, Any]] = []
    for schluessel, name, eintraege in GRUPPEN:
        sichtbar: list[dict[str, Any]] = []
        for art, ziel, titel, stufe in (rest if schluessel == AUFFANG else eintraege):
            if not has_minimum_role(rolle, stufe):
                continue
            if art != "global" and server_id is None:
                continue
            if art == "katalog":
                if ziel not in katalog:
                    continue
                titel = seitenname(katalog[ziel])
                adresse = f"/freimarken/{server_id}/{ziel}"
            elif art == "server":
                adresse = f"/servers/{server_id}{ziel}"
            else:
                adresse = ziel
            sichtbar.append({
                "ziel": adresse, "name": titel, "aktiv": False,
                "zahl": (offene_bestellungen or None) if ziel == "/bestellungen" else None})
        if sichtbar:
            raus.append({"schluessel": schluessel, "name": name, "eintraege": sichtbar,
                         "aktiv": False,
                         "zahl": next((e["zahl"] for e in sichtbar if e["zahl"]), None)})

    # Aktiv ist genau EIN Eintrag, der mit dem laengsten passenden Ziel: /servers/3/console
    # liegt auch auf /servers/3 (Server Details). Die Uebersicht gilt nur woertlich - unter
    # ihrer Adresse liegt der halbe Bereich.
    treffer = [(len(e["ziel"]), g, e) for g in raus for e in g["eintraege"]
               if (pfad == UEBERSICHT if e["ziel"] == UEBERSICHT else _liegt_auf(e["ziel"], pfad))]
    if treffer:
        _, gruppe, eintrag = max(treffer, key=lambda t: t[0])
        gruppe["aktiv"] = eintrag["aktiv"] = True
    return raus


def leiste(db: Session, user: Any, pfad: str) -> dict[str, Any] | None:
    """Das Modell der Leiste fuer diese Seite - oder ``None``, wenn die Seite nicht zum
    Bereich gehoert (Dashboard, gewoehnliche Server, Einstellungen des Managers ...).

    Ein ZWEITER Server mit Freimarken-Zeichen (Altbestand) bekommt sie auf seinen
    Serverseiten NICHT: Ihre Links fuehrten zum anderen Server. Er behaelt die gewoehnliche
    Serverleiste und bleibt damit bedienbar und loeschbar.
    """
    from app.services.server_service import can_view_server, der_freimarken_server

    serverseite = _SERVERSEITE.match(pfad)
    if not serverseite and not any(_liegt_auf(teil, pfad) for teil in _BEREICH):
        return None
    server = der_freimarken_server(db)
    if serverseite and (server is None or int(serverseite.group(1)) != server.id):
        return None
    if server is not None and not can_view_server(db, user, server):
        server = None

    offen = None
    if has_minimum_role(user.role, _ADMIN):
        from app.services.shop_takt_service import offene_bestellungen

        offen = offene_bestellungen()  # Zwischenwert des Takts, keine Abfrage
    gruppen = gruppen_fuer(user.role, server.id if server is not None else None, pfad,
                           offene_bestellungen=offen)
    return {"server_id": server.id if server is not None else None,
            "zustand": zustand(server) if server is not None else None,
            "gruppen": gruppen,
            # Ein Nutzer ohne Zugang zum Bereich (view_only) bekaeme hinter "Freimarken" 403.
            "start": UEBERSICHT if has_minimum_role(user.role, _MODERATOR) else None}


def leiste_oder_nichts(user: Any, pfad: str) -> dict[str, Any] | None:
    """``leiste`` fuer base.html: wirft nie. Benutzt die Sitzung der Anfrage (die, aus der
    der angemeldete Nutzer stammt), sonst eine eigene."""
    if user is None:
        return None
    try:
        from sqlalchemy.orm import object_session
        from sqlalchemy.orm.exc import UnmappedInstanceError

        try:
            db = object_session(user)
        except UnmappedInstanceError:
            db = None
        if db is not None:
            return leiste(db, user, pfad)
        # Im Rumpf und nicht oben: die Proben laden app.db.session je Test neu.
        from app.db.session import SessionLocal

        with SessionLocal() as eigene:
            return leiste(eigene, user, pfad)
    except Exception:  # noqa: BLE001 - eine Leiste ist keinen Absturz wert
        LOG.exception("Freimarken-Leiste nicht gebaut")
        return None
