from typing import Annotated

from fastapi import APIRouter, Depends, Form, HTTPException, Request, status
from fastapi.responses import RedirectResponse
from sqlalchemy.orm import Session

from app.core.constants import UserRole
from app.db.session import get_db
from app.services import datei_vorlage_service, template_service
from app.services.auth_service import get_current_user_from_session
from app.services.java_profile_service import list_java_profiles
from app.services.memory_settings_service import validate_memory_bounds
from app.services.provisioning_service import ProvisioningService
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


def _form_payload(
    name: str,
    server_type: str,
    mc_version: str,
    loader_version: str | None,
    java_profile_id: str | None,
    memory_min_mb: str | None,
    memory_max_mb: str | None,
    port_min: str | None,
    port_max: str | None,
    start_parameters: str | None,
    default_properties_json: str | None,
    is_default: str | None,
) -> dict[str, object]:
    parsed_memory_min_mb, parsed_memory_max_mb = validate_memory_bounds(
        _to_optional_int(memory_min_mb),
        _to_optional_int(memory_max_mb),
    )
    return {
        "name": name.strip(),
        "server_type": server_type.strip().lower(),
        "mc_version": mc_version.strip(),
        "loader_version": (loader_version or "").strip() or None,
        "java_profile_id": _to_optional_int(java_profile_id),
        "memory_min_mb": parsed_memory_min_mb,
        "memory_max_mb": parsed_memory_max_mb,
        "port_min": _to_optional_int(port_min),
        "port_max": _to_optional_int(port_max),
        "start_parameters": (start_parameters or "").strip() or None,
        "default_properties_json": (default_properties_json or "").strip() or None,
        "is_default": bool(is_default),
    }


def _datei_eintraege(
    datei_properties: str | None,
    datei_pfad: list[str],
    datei_inhalt: list[str],
) -> dict[str, str] | None:
    """Die Datei-Vorlagen aus dem Formular - None, wenn das Formular keine mitschickt.

    None heisst "nicht anfassen": Ein Aufruf ohne diese Felder (alte Formulare, Skripte)
    loescht keine gespeicherten Datei-Vorlagen.
    """
    if datei_properties is None and not datei_pfad:
        return None
    eintraege: list[tuple[str, str]] = []
    if datei_properties is not None:
        eintraege.append((datei_vorlage_service.SERVER_PROPERTIES, datei_properties))
    for index, pfad in enumerate(datei_pfad):
        inhalt = datei_inhalt[index] if index < len(datei_inhalt) else ""
        eintraege.append((pfad, inhalt))
    return datei_vorlage_service.pruefe_eintraege(eintraege)


@router.get("/templates")
def list_templates_page(
    request: Request,
    db: Session = Depends(get_db),
):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    server_types = provisioning_service.list_available_server_types()
    selected_type = server_types[0] if server_types else "vanilla"
    versions = provisioning_service.list_versions(selected_type)

    return templates.TemplateResponse(
        request,
        "templates.html",
        build_context(
            request,
            current_user=current_user,
            page_title="Templates",
            templates=template_service.list_templates(db),
            server_types=server_types,
            versions=versions,
            selected_type=selected_type,
            java_profiles=list_java_profiles(db),
            datei_namen=datei_vorlage_service.datei_namen_je_template(db),
            bekannte_dateien=datei_vorlage_service.BEKANNTE_DATEIEN,
            geschuetzte_schluessel=sorted(datei_vorlage_service.GESCHUETZTE_SCHLUESSEL),
        ),
    )


@router.post("/templates")
def create_template_action(
    request: Request,
    name: Annotated[str, Form()],
    server_type: Annotated[str, Form()],
    mc_version: Annotated[str, Form()],
    loader_version: Annotated[str | None, Form()] = None,
    java_profile_id: Annotated[str | None, Form()] = None,
    memory_min_mb: Annotated[str | None, Form()] = None,
    memory_max_mb: Annotated[str | None, Form()] = None,
    port_min: Annotated[str | None, Form()] = None,
    port_max: Annotated[str | None, Form()] = None,
    start_parameters: Annotated[str | None, Form()] = None,
    default_properties_json: Annotated[str | None, Form()] = None,
    is_default: Annotated[str | None, Form()] = None,
    datei_properties: Annotated[str | None, Form()] = None,
    datei_pfad: Annotated[list[str], Form()] = [],  # noqa: B006 - FastAPI kopiert den Standard
    datei_inhalt: Annotated[list[str], Form()] = [],  # noqa: B006
    db: Session = Depends(get_db),
):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    try:
        # ERST pruefen, dann speichern: ein falscher Dateipfad darf kein halbes Template
        # hinterlassen.
        dateien = _datei_eintraege(datei_properties, datei_pfad, datei_inhalt)
        neu = template_service.create_template(
            db,
            _form_payload(
                name,
                server_type,
                mc_version,
                loader_version,
                java_profile_id,
                memory_min_mb,
                memory_max_mb,
                port_min,
                port_max,
                start_parameters,
                default_properties_json,
                is_default,
            ),
        )
        if dateien is not None:
            datei_vorlage_service.speichere_dateien(db, neu, dateien)
    except Exception as exc:
        push_flash(request, f"Template konnte nicht erstellt werden: {exc}", "error")
        return RedirectResponse(url="/templates", status_code=303)

    push_flash(request, "Template gespeichert.", "success")
    return RedirectResponse(url="/templates", status_code=303)


@router.get("/templates/{template_id}")
def edit_template_page(
    request: Request,
    template_id: int,
    db: Session = Depends(get_db),
):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    template = template_service.get_template(db, template_id)
    if template is None:
        push_flash(request, "Template nicht gefunden.", "error")
        return RedirectResponse(url="/templates", status_code=303)

    server_types = provisioning_service.list_available_server_types()
    selected_type = template.server_type
    versions = provisioning_service.list_versions(selected_type)
    dateien = datei_vorlage_service.vorlage_dateien(db, template)

    return templates.TemplateResponse(
        request,
        "template_edit.html",
        build_context(
            request,
            current_user=current_user,
            page_title="Template bearbeiten",
            template=template,
            server_types=server_types,
            versions=versions,
            selected_type=selected_type,
            java_profiles=list_java_profiles(db),
            # Das alte JSON-Feld erscheint hier als Text der server.properties-Vorlage -
            # beim Speichern wird es dorthin uebernommen.
            datei_properties=dateien.pop(datei_vorlage_service.SERVER_PROPERTIES, ""),
            weitere_dateien=sorted(dateien.items()),
            bekannte_dateien=datei_vorlage_service.BEKANNTE_DATEIEN,
            geschuetzte_schluessel=sorted(datei_vorlage_service.GESCHUETZTE_SCHLUESSEL),
        ),
    )


@router.post("/templates/{template_id}")
def update_template_action(
    request: Request,
    template_id: int,
    name: Annotated[str, Form()],
    server_type: Annotated[str, Form()],
    mc_version: Annotated[str, Form()],
    loader_version: Annotated[str | None, Form()] = None,
    java_profile_id: Annotated[str | None, Form()] = None,
    memory_min_mb: Annotated[str | None, Form()] = None,
    memory_max_mb: Annotated[str | None, Form()] = None,
    port_min: Annotated[str | None, Form()] = None,
    port_max: Annotated[str | None, Form()] = None,
    start_parameters: Annotated[str | None, Form()] = None,
    default_properties_json: Annotated[str | None, Form()] = None,
    is_default: Annotated[str | None, Form()] = None,
    datei_properties: Annotated[str | None, Form()] = None,
    datei_pfad: Annotated[list[str], Form()] = [],  # noqa: B006 - FastAPI kopiert den Standard
    datei_inhalt: Annotated[list[str], Form()] = [],  # noqa: B006
    db: Session = Depends(get_db),
):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    template = template_service.get_template(db, template_id)
    if template is None:
        push_flash(request, "Template nicht gefunden.", "error")
        return RedirectResponse(url="/templates", status_code=303)

    try:
        dateien = _datei_eintraege(datei_properties, datei_pfad, datei_inhalt)
        payload = _form_payload(
            name,
            server_type,
            mc_version,
            loader_version,
            java_profile_id,
            memory_min_mb,
            memory_max_mb,
            port_min,
            port_max,
            start_parameters,
            default_properties_json,
            is_default,
        )
        if not payload["default_properties_json"] and dateien is None:
            # Ohne Datei-Felder bleibt das alte JSON-Feld, wie es war. MIT ihnen steht sein
            # Inhalt schon im server.properties-Text (Bearbeiten-Seite) - dann faellt es weg.
            payload["default_properties_json"] = template.default_properties_json
        template_service.update_template(db, template, payload)
        if dateien is not None:
            datei_vorlage_service.speichere_dateien(db, template, dateien)
    except Exception as exc:
        push_flash(request, f"Template konnte nicht gespeichert werden: {exc}", "error")
        return RedirectResponse(url=f"/templates/{template_id}", status_code=303)

    push_flash(request, "Template aktualisiert.", "success")
    return RedirectResponse(url="/templates", status_code=303)


@router.post("/templates/{template_id}/delete")
def delete_template_action(
    request: Request,
    template_id: int,
    db: Session = Depends(get_db),
):
    current_user = _require_super_admin(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    template = template_service.get_template(db, template_id)
    if template is None:
        push_flash(request, "Template nicht gefunden.", "error")
        return RedirectResponse(url="/templates", status_code=303)

    template_service.delete_template(db, template)
    push_flash(request, "Template geloescht.", "success")
    return RedirectResponse(url="/templates", status_code=303)
