from pathlib import Path

from fastapi import APIRouter, Request
from fastapi.responses import JSONResponse, RedirectResponse
from fastapi.templating import Jinja2Templates

from app.core.constants import ROLE_LABELS, UserRole


router = APIRouter(include_in_schema=False)

templates = Jinja2Templates(
    directory=str(Path(__file__).resolve().parents[1] / "templates")
)


def _server_status_view(server: object) -> dict[str, str]:
    from app.services.server_service import server_status_view

    return server_status_view(server)


def _darf_server_steuern(request: Request, user: object | None, server: object) -> bool:
    """Fuer den Serverkopf auf jeder Unterseite - je Anfrage und Server einmal gerechnet."""
    from sqlalchemy.orm import object_session

    from app.services.server_service import can_control_server

    if user is None or user.role == UserRole.VIEW_ONLY.value:
        return False
    merker = getattr(request.state, "darf_steuern", None)
    if merker is None:
        merker = request.state.darf_steuern = {}
    if server.id not in merker:
        db = object_session(server)
        merker[server.id] = db is not None and can_control_server(db, user, server)
    return merker[server.id]


def _darf_dateien(request: Request, user: object | None, server: object) -> bool:
    from sqlalchemy.orm import object_session

    from app.services.server_service import can_edit_server_files

    db = object_session(server)
    return user is not None and db is not None and can_edit_server_files(db, user, server)


def _sleep_delay_parts(seconds: object) -> dict[str, object]:
    from app.services.server_service import split_sleep_delay_seconds

    return split_sleep_delay_seconds(seconds)


def _freimarken_leiste(request: Request, current_user: object | None) -> dict | None:
    """Die Leiste des Freimarken-Bereichs fuer diese Seite - None ausserhalb davon.

    Als GLOBAL und nicht als Kontextwert: base.html zeigt sie auf rund 40 Seiten aus acht
    Routern; sie in jeder Route nachzureichen vergisst die naechste neue. Gerechnet wird je
    Anfrage einmal - base.html und server_nav.html fragen beide. Wirft nie.
    """
    from app.services.freimarken_leiste_service import leiste_oder_nichts

    if not hasattr(request.state, "freimarken_leiste"):
        request.state.freimarken_leiste = leiste_oder_nichts(current_user, request.url.path)
    return request.state.freimarken_leiste


def _neustart_hinweis(current_user: object | None, server: object | None) -> dict | None:
    """Aenderungen, die erst nach dem Neustart gelten (explorer_service). ``server`` darf auch
    seine Nummer sein. Fuer die Serverseiten und den Freimarken-Bereich; wirft nie."""
    from sqlalchemy.orm import object_session

    from app.models.server import Server
    from app.services import explorer_service

    if current_user is None or not server or current_user.role == UserRole.VIEW_ONLY.value:
        return None
    try:
        db = object_session(current_user)
        if isinstance(server, int):
            server = db.get(Server, server)
        hinweis = explorer_service.neustart_hinweis(db, server)
        return None if hinweis is None else {**hinweis, "server": server}
    except Exception:  # noqa: BLE001 - ein Hinweis ist keinen Absturz wert
        return None


def _freimarken_seitenname(seite: dict) -> str:
    from app.services.freimarken_leiste_service import seitenname

    return seitenname(seite)


def _offene_bestellungen() -> int | None:
    """Die Zahl offener Shop-Bestellungen fuer das Menue - aus dem Zwischenwert des Takts.

    KEINE ABFRAGE beim Rendern: base.html rendert jede Seite, und eine gestoerte
    Datenbank kostete sonst auf JEDER Seite ihre Frist. Wirft nie; None heisst
    "unbekannt", und dann zeigt das Menue keine Zahl.
    """
    try:
        from app.services.shop_takt_service import offene_bestellungen

        return offene_bestellungen()
    except Exception:  # noqa: BLE001 - ein Menuezaehler ist keinen Absturz wert
        return None


# In Templates verfuegbar: {{ server_status_view(server).color }} etc.
templates.env.globals["server_status_view"] = _server_status_view
templates.env.globals["darf_server_steuern"] = _darf_server_steuern
templates.env.globals["darf_dateien"] = _darf_dateien
templates.env.globals["sleep_delay_parts"] = _sleep_delay_parts
templates.env.globals["freimarken_leiste"] = _freimarken_leiste
templates.env.globals["freimarken_seitenname"] = _freimarken_seitenname
templates.env.globals["neustart_hinweis"] = _neustart_hinweis
templates.env.globals["offene_bestellungen"] = _offene_bestellungen


def _avatar_schluessel(wert: object, ersatz: object = None) -> str | None:
    """Fuer das Kopf-Icon: brauchbarer Schluessel - sonst None (= kein Icon).

    Reihenfolge: eine ECHTE Mojang-UUID (Version 4) ist am genauesten, weil sie
    eine Umbenennung ueberlebt. Eine Offline-Mode-UUID (Version 3, aus dem Namen
    gehasht) kennt Mojang dagegen nicht - mit ihr zu fragen liefert garantiert
    nichts, also nehmen wir dann den Namen. Genau dieser Fall liess denselben
    Spieler in der Whitelist anders aussehen als in der OP-Liste.

    Verworfen wird alles, was gar kein Spieler sein kann. Die Online-Liste kommt
    aus dem Konsolen-Log, und die Join-Regex ist gierig: schreibt jemand
    "xy joined the game" in den CHAT, landet "<Name> xy" als vermeintlicher
    Spieler in der Liste. Auch Plugin-Praefixe ("[Essentials] Name"), Farbcodes
    und IP-Banns kommen so an - fuer die soll gar kein Kopf erscheinen.
    """
    from app.services.avatar_service import ist_online_uuid, normalisiere

    haupt = normalisiere(str(wert or ""))
    zweit = normalisiere(str(ersatz or ""))
    if haupt and len(haupt) == 32 and not ist_online_uuid(haupt):
        return zweit or haupt
    return haupt or zweit


def _zeitpunkt(wert: object, ersatz: str = "-") -> str:
    """``25.12.2026, 10:25`` in der Zeitzone des Managers. Ohne Angabe gilt die Zeit als UTC -
    so schreibt die Datenbank ihre Vorgaben (func.now)."""
    from datetime import datetime, timezone
    from zoneinfo import ZoneInfo

    from app.core.config import get_settings

    if isinstance(wert, str):
        try:
            wert = datetime.fromisoformat(wert)
        except ValueError:
            return wert or ersatz
    if not isinstance(wert, datetime):
        return ersatz
    if wert.tzinfo is None:
        wert = wert.replace(tzinfo=timezone.utc)
    return wert.astimezone(ZoneInfo(get_settings().scheduler_timezone)).strftime("%d.%m.%Y, %H:%M")


def _groesse(zahl: object) -> str:
    """Bytes lesbar: ``812 KB``, ``5,4 MB``, ``1,2 GB``."""
    wert = float(zahl or 0)
    for einheit in ("Bytes", "KB", "MB", "GB"):
        if wert < 1024 or einheit == "GB":
            break
        wert /= 1024
    text = f"{wert:.0f}" if einheit in ("Bytes", "KB") else f"{wert:.1f}"
    return text.replace(".", ",") + " " + einheit


templates.env.filters["zeitpunkt"] = _zeitpunkt
templates.env.filters["groesse"] = _groesse
templates.env.globals["avatar_schluessel"] = _avatar_schluessel


def push_flash(request: Request, message: str, kind: str = "info") -> None:
    request.session["_flash"] = {"message": message, "kind": kind}


def pop_flash(request: Request) -> dict[str, str] | None:
    return request.session.pop("_flash", None)


def build_context(
    request: Request,
    *,
    current_user: object | None = None,
    **extra: object,
) -> dict[str, object]:
    context: dict[str, object] = {
        "request": request,
        "current_user": current_user,
        "flash": pop_flash(request),
        "role_labels": ROLE_LABELS,
        "all_roles": [role.value for role in UserRole],
    }
    context.update(extra)
    return context


@router.get("/manifest.webmanifest")
def manifest(request: Request) -> JSONResponse:
    """Als App auf den Startbildschirm. Ohne Service Worker: Der Manager zeigt nur Live-Daten,
    eine zwischengespeicherte Seite waere falsch."""
    def bild(name: str, groesse: int, zweck: str) -> dict[str, str]:
        return {"src": request.url_for("static", path=f"icons/{name}").path + "?v=1",
                "sizes": f"{groesse}x{groesse}", "type": "image/png", "purpose": zweck}

    return JSONResponse(
        {"id": "/dashboard", "name": "MC Server Manager", "short_name": "Manager", "lang": "de",
         "start_url": "/dashboard", "scope": "/", "display": "standalone",
         "background_color": "#f3f6fb", "theme_color": "#0f7f70",
         "icons": [bild("app-192.png", 192, "any"), bild("app-512.png", 512, "any"),
                   bild("app-maske-512.png", 512, "maskable")]},
        media_type="application/manifest+json", headers={"Cache-Control": "max-age=3600"})


@router.get("/")
def home(request: Request) -> RedirectResponse:
    # /dashboard schickt selbst zur Anmeldung, wenn die Sitzung nicht mehr gilt.
    ziel = "/dashboard" if request.session.get("user_id") else "/login"
    return RedirectResponse(url=ziel, status_code=303)
