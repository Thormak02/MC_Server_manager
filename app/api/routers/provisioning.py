from typing import Annotated

from fastapi import APIRouter, Depends, Form, HTTPException, Request, status
from fastapi.responses import JSONResponse, RedirectResponse
from sqlalchemy.orm import Session

from app.core.constants import UserRole
from app.db.session import get_db
from app.schemas.provider import ProvisionServerRequest
from app.services import audit_service
from app.services.auth_service import get_current_user_from_session
from app.services.provisioning_service import ProvisioningService
from app.services.java_profile_service import list_java_profiles
from app.services.memory_settings_service import validate_memory_bounds
from app.services import template_service
from app.services.app_setting_service import get_server_storage_root
from app.services.server_service import der_freimarken_server
from app.web.routes.pages import build_context, push_flash, templates


router = APIRouter(include_in_schema=False)
provisioning_service = ProvisioningService()


def _require_super_admin(request: Request, db: Session):
    user = get_current_user_from_session(request, db)
    if user is None:
        return None
    if user.role != UserRole.SUPER_ADMIN.value:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")
    return user


def _to_optional_int(value: str | None) -> int | None:
    if value is None:
        return None
    stripped = value.strip()
    if not stripped:
        return None
    return int(stripped)


def _ist_ja(wert: str | None) -> bool:
    """Ob diese Angabe "ja" bedeutet - die EINE Stelle, die das entscheidet.

    Gebraucht an zwei Stellen: beim Abfrageparameter der Formularseite und beim
    Formularfeld beim Senden. Zwei Abschriften derselben Menge liefen eines Tages
    auseinander - dann belegte die Adresse das Haekchen vor, und das Senden machte daraus
    trotzdem einen normalen Server, ohne Fehler und ohne Meldung.

    ``on`` steht mit dabei, weil ein Haekchen ohne ``value`` genau das schickt.
    """
    return str(wert or "").strip().lower() in {"1", "true", "on", "ja"}


def _freier_template_port(db: Session, template) -> int | None:
    """Der erste freie Port im Bereich des Templates - oder None (= automatisch vergeben).

    Vorher kam stur ``port_min``: Seit das Standard-Template von selbst greift, bekaeme
    sonst jeder zweite Server desselben Typs einen schon vergebenen Port.
    """
    if template is None or not template.port_min:
        return None
    from app.services import port_service

    ende = template.port_max if template.port_max and template.port_max >= template.port_min \
        else template.port_min
    vergeben = port_service.used_server_ports(db)
    for kandidat in range(int(template.port_min), int(ende) + 1):
        if kandidat not in vergeben and port_service.is_port_free(kandidat):
            return kandidat
    return None


@router.get("/servers/create")
def create_server_page(
    request: Request,
    freimarken: str = "",
    db: Session = Depends(get_db),
):
    """Das Erstellungsformular. ``?freimarken=1`` belegt die Bereichszugehoerigkeit vor.

    Ein Abfrageparameter und keine zweite Route: Das Formular ist dasselbe, nur ein
    Haekchen steht anders. Eine eigene Route waere eine zweite Fassung derselben
    neunzehn Felder - und die naechste Aenderung traefe nur eine davon.
    """
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    server_types = provisioning_service.list_available_server_types()
    selected_type = server_types[0] if server_types else "vanilla"
    versions = provisioning_service.list_versions(selected_type)
    templates_list = template_service.list_templates(db)
    default_template = template_service.get_default_template(db, selected_type)
    default_server_storage_root = str(get_server_storage_root(db))
    return templates.TemplateResponse(
        request,
        "server_create.html",
        build_context(
            request,
            current_user=current_user,
            page_title="Server erstellen",
            server_types=server_types,
            versions=versions,
            selected_type=selected_type,
            java_profiles=list_java_profiles(db),
            templates=templates_list,
            default_template_id=default_template.id if default_template else None,
            default_server_storage_root=default_server_storage_root,
            # Aus der Adresse vorbelegt: Der Knopf im Freimarken-Bereich ruft
            # /servers/create?freimarken=1. Gelesen wird derselbe Satz an Werten wie
            # beim Senden des Formulars, damit beide Seiten dieselbe Vorstellung von
            # "ja" haben.
            freimarken_vorbelegt=_ist_ja(freimarken),
            freimarken_frei=der_freimarken_server(db) is None,
        ),
    )


@router.get("/servers/create/versions")
def list_versions_endpoint(
    request: Request,
    server_type: str,
    channel: str = "release",
    db: Session = Depends(get_db),
):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="Not authenticated")
    versions = provisioning_service.list_versions(server_type, channel=channel)
    return JSONResponse({"versions": [version.model_dump() for version in versions]})


@router.get("/servers/create/loader-versions")
def list_loader_versions_endpoint(
    request: Request,
    server_type: str,
    mc_version: str,
    channel: str = "all",
    db: Session = Depends(get_db),
):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="Not authenticated")
    versions = provisioning_service.list_loader_versions(server_type, mc_version, channel=channel)
    return JSONResponse({"versions": [version.model_dump() for version in versions]})


@router.post("/servers/create")
def create_server_action(
    request: Request,
    name: Annotated[str, Form()],
    server_type: Annotated[str, Form()],
    mc_version: Annotated[str, Form()],
    loader_version: Annotated[str | None, Form()] = None,
    target_path: Annotated[str, Form()] = "",
    java_profile_id: Annotated[str | None, Form()] = None,
    memory_min_mb: Annotated[str, Form()] = "2048",
    memory_max_mb: Annotated[str, Form()] = "4096",
    port: Annotated[str | None, Form()] = None,
    start_parameters: Annotated[str | None, Form()] = None,
    template_id: Annotated[str | None, Form()] = None,
    freimarken_enabled: Annotated[str | None, Form()] = None,
    db: Session = Depends(get_db),
):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    # Template-Auswahl: eine Id, "none" (ausdruecklich keins) oder leer - leer heisst
    # "Standard-Template des Servertyps", wenn es eins gibt.
    template = None
    template_wahl = (template_id or "").strip().lower()
    if template_wahl and template_wahl != "none":
        try:
            template = template_service.get_template(db, _to_optional_int(template_wahl) or 0)
        except ValueError:
            template = None
        if template is None:
            push_flash(request, "Template nicht gefunden.", "error")
            return RedirectResponse(url="/servers/create", status_code=303)
    elif not template_wahl and server_type.strip():
        template = template_service.get_default_template(db, server_type.strip().lower())
    # Implizit = das Standard-Template, ohne dass das Formular es zeigt (JS greift bei
    # "Automatisch" nicht). Dann nur, was nicht an der Minecraft-Version haengt.
    template_implizit = template is not None and not template_wahl

    parsed_memory_min = _to_optional_int(memory_min_mb)
    parsed_memory_max = _to_optional_int(memory_max_mb)
    parsed_port = _to_optional_int(port)
    parsed_java_profile = _to_optional_int(java_profile_id)

    resolved_server_type = server_type.strip().lower() if server_type.strip() else (template.server_type if template else "")
    resolved_version = mc_version.strip() if mc_version.strip() else (template.mc_version if template else "")
    resolved_memory_min = (
        parsed_memory_min if parsed_memory_min is not None else (template.memory_min_mb if template else 2048)
    )
    resolved_memory_max = (
        parsed_memory_max if parsed_memory_max is not None else (template.memory_max_mb if template else 4096)
    )

    if not resolved_server_type or not resolved_version:
        push_flash(request, "Servertyp und Version sind erforderlich.", "error")
        return RedirectResponse(url="/servers/create", status_code=303)
    try:
        resolved_memory_min, resolved_memory_max = validate_memory_bounds(
            resolved_memory_min,
            resolved_memory_max,
        )
    except ValueError as exc:
        push_flash(request, str(exc), "error")
        return RedirectResponse(url="/servers/create", status_code=303)

    # Loader, Java-Profil und Startparameter (-XX-Flags) gehoeren zur Minecraft-Version des
    # Templates. Passt sie nicht zur gewaehlten, waehlt der Manager selbst
    # (choose_best_java_profile, neuester Loader) - sonst startete ein 1.21-Server mit dem
    # Java 17 einer 1.20-Vorlage. Ein ausdruecklich gewaehltes Template bleibt wie bisher.
    versions_vorlage = template
    if template_implizit and (template.mc_version or "").strip() != resolved_version:
        versions_vorlage = None

    # Ein Port gleich port_min kommt aus dem Formular (das JS hat ihn frueher dort
    # eingetragen): ist er vergeben, gilt der naechste freie im Bereich.
    if template is not None and parsed_port is not None and parsed_port == template.port_min:
        parsed_port = _freier_template_port(db, template) or parsed_port

    payload = ProvisionServerRequest(
        name=name.strip(),
        server_type=resolved_server_type,
        mc_version=resolved_version,
        loader_version=(loader_version or "").strip()
        or (versions_vorlage.loader_version if versions_vorlage else None),
        target_path=target_path.strip(),
        java_profile_id=parsed_java_profile
        if parsed_java_profile is not None
        else (versions_vorlage.java_profile_id if versions_vorlage else None),
        memory_min_mb=resolved_memory_min if resolved_memory_min is not None else 2048,
        memory_max_mb=resolved_memory_max if resolved_memory_max is not None else 4096,
        port=parsed_port if parsed_port is not None else _freier_template_port(db, template),
        start_parameters=(start_parameters or "").strip()
        or (versions_vorlage.start_parameters if versions_vorlage else None),
        # Ein Haekchen schickt der Browser nur, WENN es gesetzt ist - fehlt das Feld,
        # steht hier None, und das heisst "normaler Server". Der Wert wird nicht aus einer
        # Vorlage ergaenzt: ServerTemplate hat kein solches Feld (server_template.py), und
        # ein Plan, der sich darauf stuetzt, haengt in der Luft.
        freimarken_enabled=_ist_ja(freimarken_enabled),
    )

    try:
        server, notes = provisioning_service.create_server_instance(db, payload)
    except Exception as exc:
        push_flash(request, f"Server-Erstellung fehlgeschlagen: {exc}", "error")
        return RedirectResponse(url="/servers/create", status_code=303)

    # Datei-Vorlagen (server.properties, spigot.yml, ...) des Templates. Der Ordner ist
    # frisch - darum ohne Vorschau. Port, Weltname und Seed bleiben dabei unberuehrt.
    from app.services import datei_vorlage_service

    notes = list(notes) + datei_vorlage_service.wende_bei_erstellung_an(db, server, template)
    if template is not None and versions_vorlage is None:
        notes.append(
            f"Standard-Template '{template.name}' ist fuer Minecraft {template.mc_version}: "
            "Loader, Java-Profil und Startparameter wurden darum nicht uebernommen.")

    audit_service.log_action(
        db,
        action="server.create",
        user_id=current_user.id,
        server_id=server.id,
        details=f"type={server.server_type} version={server.mc_version}"
        + (f" template={template.name}" if template else ""),
    )
    # EIN SATZ, zusammengesetzt. push_flash setzt request.session["_flash"], und es gibt
    # genau EINEN Platz: Jeder weitere Aufruf ueberschreibt den vorherigen. Vorher stand
    # hier erst die notes-Meldung und gleich darauf die Erfolgsmeldung - die Hinweise der
    # Bereitstellung hat darum niemand je gelesen.
    teile: list[str] = ["Server '" + server.name + "' wurde erstellt."]
    if notes:
        teile.append(" | ".join(notes))

    if server.freimarken_enabled:
        # DER FADEN LAEUFT WEITER, wenn diese Antwort schon beim Nutzer ist: Plugin bauen
        # und MariaDB einrichten dauern Minuten, und eine Webanfrage, die so lange haengt,
        # laeuft in jedes Zeitlimit. Der Fortschritt steht danach im Freimarken-Bereich -
        # je Schritt eine Zeile.
        from app.services import freimarken_einrichtung_service
        from app.services.freimarken_service import seiten as freimarken_seiten

        freimarken_einrichtung_service.starte(server.id)
        teile.append(
            "Die Einrichtung laeuft jetzt: Plugin bauen, ablegen, config.yml, MariaDB, "
            "Zugangsdaten. Das dauert einige Minuten - der Fortschritt steht auf dieser "
            "Seite.")
        push_flash(request, " ".join(teile), "success")
        # Das Ziel ist BEDINGT: Fuer einen gewoehnlichen Server bleibt die Serverseite
        # richtig, und zwei Proben rechnen die Server-Id aus genau dieser Adresse
        # (test_provisioning, test_runtime_defaults_and_start_commands). Ein
        # Freimarken-Server soll dagegen nicht auf der Seite landen, aus der er heraussoll.
        erste = freimarken_seiten()[0]["schluessel"]
        return RedirectResponse(url=f"/freimarken/{server.id}/{erste}",
                                status_code=303)

    push_flash(request, " ".join(teile), "success")
    return RedirectResponse(url=f"/servers/{server.id}", status_code=303)
