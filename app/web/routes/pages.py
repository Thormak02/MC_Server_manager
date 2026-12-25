from pathlib import Path

from fastapi import APIRouter, Request
from fastapi.responses import RedirectResponse
from fastapi.templating import Jinja2Templates

from app.core.constants import ROLE_LABELS, UserRole


router = APIRouter(include_in_schema=False)

templates = Jinja2Templates(
    directory=str(Path(__file__).resolve().parents[1] / "templates")
)


def _server_status_view(server: object) -> dict[str, str]:
    from app.services.server_service import server_status_view

    return server_status_view(server)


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
templates.env.globals["sleep_delay_parts"] = _sleep_delay_parts
templates.env.globals["freimarken_leiste"] = _freimarken_leiste
templates.env.globals["freimarken_seitenname"] = _freimarken_seitenname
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


@router.get("/")
def home(request: Request) -> RedirectResponse:
    # /dashboard schickt selbst zur Anmeldung, wenn die Sitzung nicht mehr gilt.
    ziel = "/dashboard" if request.session.get("user_id") else "/login"
    return RedirectResponse(url=ziel, status_code=303)
