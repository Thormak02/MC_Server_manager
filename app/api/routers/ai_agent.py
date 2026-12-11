"""Routen fuer den freien KI-Agenten.

Zwei Endpunkte, und der Unterschied zwischen ihnen ist der ganze Punkt:

* ``/api/ki/auftrag`` laesst den Agenten nachsehen und antworten. Er kann dabei eine
  Aktion VORSCHLAGEN, aber keine ausfuehren.
* ``/api/ki/ausfuehren`` fuehrt eine Aktion aus, die der Nutzer bestaetigt hat. Dieser
  Endpunkt glaubt dem Browser nichts: er prueft Werkzeugname, Server und Recht neu.

Deshalb gibt es keinen "bestaetigt"-Marker, kein Token und keine zwischengespeicherte
Zusage. Wer den Vorschlag im Browser manipuliert, landet an derselben Rechtepruefung wie
bei einem Klick in der Oberflaeche.
"""

from fastapi import APIRouter, Depends, Request
from fastapi.responses import HTMLResponse, JSONResponse, RedirectResponse
from sqlalchemy.orm import Session
from starlette.concurrency import run_in_threadpool

from app.db.session import get_db
from app.services import (
    ai_agent_service,
    ai_anhang_service,
    ai_budget_service,
    ai_chat_service,
    ai_provider_service,
    ai_service,
)
from app.services.auth_service import get_current_user_from_session
from app.web.routes.pages import build_context, templates


router = APIRouter(include_in_schema=False)

def _ki_nutzer(request: Request, db: Session):
    """Angemeldeter Nutzer MIT KI-Berechtigung, sonst (None, Antwort).

    Die Rolle wurde vorher erst in ``ai_service.frage`` geprueft - also NACH dem
    Anlegen des Gespraechs und dem Festhalten der Frage. Ein Nutzer ohne jedes KI-Recht
    beschrieb damit bei jedem Versuch drei Tabellen, und die Routen unter
    /api/ki/chats* fragten die Rolle gar nicht ab. Jetzt steht die Pruefung vor dem
    ersten Schreiben, an einer Stelle fuer alle Routen dieses Moduls.
    """
    from app.core.constants import UserRole

    current_user = get_current_user_from_session(request, db)
    if current_user is None:
        return None, JSONResponse(status_code=401,
                                  content={"detail": "Not authenticated"})
    if (current_user.role or "") == UserRole.VIEW_ONLY.value:
        return None, JSONResponse(status_code=403, content={
            "detail": "Fuer KI-Funktionen braucht es mindestens Moderator-Rechte."})
    return current_user, None


def _nutzer(request: Request, db: Session):
    return get_current_user_from_session(request, db)


@router.get("/ki", response_class=HTMLResponse)
def ki_seite(request: Request, db: Session = Depends(get_db)):
    from app.services import ai_settings_service

    current_user = _nutzer(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    einstellungen = ai_settings_service.hole_einstellungen(db)
    return templates.TemplateResponse(
        request,
        "ki_agent.html",
        build_context(
            request,
            current_user=current_user,
            page_title="KI-Assistent",
            ki_aktiv=bool(einstellungen.get("aktiv")),
            ki_schluessel=bool(einstellungen.get("schluessel_hinterlegt")),
            ki_agent_an=bool((einstellungen.get("funktionen") or {}).get("agent", True)),
            ki_auto_runden=int(einstellungen.get("agent_auto_runden") or 0),
            ki_max_bilder=ai_anhang_service.MAX_BILDER,
            ki_max_bild_kb=ai_anhang_service.MAX_BILD_BYTES // 1024,
            ki_max_zeichen=ai_service.MAX_FRAGE_ZEICHEN,
            ki_ergebnis_anfang=ai_anhang_service.ERGEBNIS_ANFANG,
            ki_ergebnis_ende=ai_anhang_service.ERGEBNIS_ENDE,
            werkzeuge=list(ai_agent_service.WERKZEUGE.values()),
        ),
    )


@router.post("/api/ki/auftrag", response_class=JSONResponse)
async def ki_auftrag(request: Request, db: Session = Depends(get_db)):
    """Nachsehen und antworten. Fuehrt nichts aus, was etwas veraendert.

    Der Zusammenhang kommt aus der DATENBANK, nicht aus dem Browser: mitgeschickt wird
    nur eine ``chat_id``. Vorher sandte die Seite den ganzen Verlauf mit und konnte ihn
    damit frei erfinden - ausfuehren liess sich so nichts, aber das Modell liess sich mit
    erfundenen Werkzeugergebnissen fuettern.
    """
    current_user, absage = _ki_nutzer(request, db)
    if current_user is None:
        return absage

    try:
        nutzlast = await request.json()
    except Exception:  # noqa: BLE001
        nutzlast = {}
    nachricht = str((nutzlast or {}).get("nachricht") or "").strip()
    if not nachricht:
        return JSONResponse(status_code=400, content={"detail": "Es fehlt die Frage."})
    if len(nachricht) > ai_service.MAX_FRAGE_ZEICHEN:
        return JSONResponse(status_code=400, content={
            "detail": f"Die Frage ist zu lang (max. {ai_service.MAX_FRAGE_ZEICHEN} "
                      f"Zeichen)."})
    try:
        bilder = ai_anhang_service.pruefe_bilder((nutzlast or {}).get("bilder"))
    except ai_anhang_service.AnhangFehler as exc:
        return JSONResponse(status_code=400, content={"detail": str(exc)})
    lauf_id = str((nutzlast or {}).get("lauf_id") or "").strip()[:64] or None
    # Ein automatischer Folgezug besteht aus Konsolenausgabe, nicht aus Getipptem: Links
    # darin (z. B. aus dem Spieler-Chat) holt der Manager nicht.
    automatisch = (nutzlast or {}).get("automatisch") is True

    roh_id = (nutzlast or {}).get("chat_id")
    chat = None
    verlauf: list[dict] = []
    if roh_id:
        try:
            chat = ai_chat_service._chat_holen(db, current_user, int(roh_id))
            verlauf = ai_chat_service.verlauf_fuer_ki(db, user=current_user,
                                                      chat_id=chat.id)
        except (ai_chat_service.ChatFehler, TypeError, ValueError):
            return JSONResponse(status_code=404,
                                content={"detail": "Dieses Gespraech gibt es nicht."})
    else:
        chat = ai_chat_service.erstelle(db, user=current_user,
                                        erste_nachricht=nachricht)

    # Die Frage wird VOR dem Aufruf festgehalten. Sonst waere sie bei einem Fehler oder
    # einem Abbruch verloren, und der Nutzer muesste sie neu tippen. Bilder gehen NICHT
    # ins Gespraech (Megabytes je Zug, und jeder spaetere Zug wuerde sie neu bezahlen) -
    # dort steht nur, dass welche dabei waren.
    ai_chat_service.haenge_an(
        db, chat=chat, rolle="nutzer",
        inhalt=nachricht + (f"\n\n[{len(bilder)} Bild(er) angehaengt]" if bilder else ""))

    try:
        ergebnis = await run_in_threadpool(
            _auftrag_ausfuehren, db, current_user, nachricht, verlauf, bilder, lauf_id,
            automatisch)
    except ai_service.KiAbgelehnt as exc:
        return JSONResponse(status_code=409, content={
            "detail": str(exc), "abgelehnt": True, "chat_id": chat.id})
    except ai_provider_service.KiFehler as exc:
        return JSONResponse(status_code=502, content={"detail": str(exc),
                                                      "chat_id": chat.id})

    finally:
        ai_agent_service.vergiss_abbruch(current_user.id, lauf_id)

    ai_chat_service.haenge_an(
        db, chat=chat, rolle="assistent", inhalt=ergebnis.get("text") or "",
        modell=ergebnis.get("modell"), kosten_cent=ergebnis.get("kosten_cent") or 0.0,
        schritte=ergebnis.get("schritte") or None)

    # Der interne Verlauf enthaelt Inhaltsbloecke (Werkzeugaufrufe und -ergebnisse). Die
    # gehen NICHT an den Browser: dort braucht man sie nicht, sie koennen Serverdaten
    # enthalten, und der Zusammenhang kommt beim naechsten Zug aus der Datenbank.
    ergebnis.pop("verlauf", None)
    ergebnis["chat_id"] = chat.id
    ergebnis["chat_titel"] = chat.titel
    return JSONResponse(ergebnis)


def _auftrag_ausfuehren(db: Session, user, nachricht: str, verlauf: list[dict],
                        bilder: list[dict], lauf_id: str | None,
                        automatisch: bool = False) -> dict:
    """Links lesen und den Agenten arbeiten lassen - in einem Faden des Webservers.

    Bis zum 11.12.2026 lief der Agent direkt in der async-Route und hielt damit den
    ganzen Manager an, solange der Anbieter rechnete (bei zwoelf Runden Minuten).
    """
    from app.services import ai_settings_service, audit_service

    # Erst das Thema, dann die Links: Eine Frage, die ohnehin abgewiesen wird, soll
    # keine fremde Seite abrufen. Die Pruefung im Agenten laeuft danach erneut und
    # besteht dann ohne Protokolleintrag.
    ai_service.pruefe_thema(db, user=user, nachricht=nachricht, verlauf=verlauf)
    anhaenge = list(bilder)
    link_hinweise: list[str] = []
    # Nur Links, die der Nutzer selbst geschrieben hat: nicht aus automatischen Folgezuegen
    # und nicht aus dem Ergebnisteil eines vorbefuellten (finde_links laesst ihn aus).
    if not automatisch and ai_anhang_service.finde_links(nachricht):
        einstellungen = ai_settings_service.hole_einstellungen(db)
        try:
            ai_budget_service.pruefe_erlaubt(db, user=user, funktion="agent",
                                             einstellungen=einstellungen)
        except ai_budget_service.BudgetGesperrt:
            pass  # frage() lehnt gleich mit der richtigen Meldung ab; nichts abrufen
        else:
            bloecke, link_hinweise, rechner = ai_anhang_service.lies_links(nachricht)
            anhaenge += bloecke
            for host in rechner:
                aktion = ("ai.agent.link_nicht_gelesen" if host.endswith("(nicht gelesen)")
                          else "ai.agent.link_gelesen")
                audit_service.log_action(db, action=aktion, user_id=user.id,
                                         details=f"host={host}"[:400])
    ergebnis = ai_agent_service.beauftrage(
        db, user=user, nachricht=nachricht, verlauf=verlauf, anhaenge=anhaenge or None,
        abgebrochen=lambda: ai_agent_service.ist_abgebrochen(user.id, lauf_id))
    if link_hinweise:
        ergebnis["hinweise"] = [*link_hinweise, *(ergebnis.get("hinweise") or [])]
    return ergebnis


@router.post("/api/ki/abbrechen", response_class=JSONResponse)
async def ki_abbrechen(request: Request, db: Session = Depends(get_db)):
    """Einen laufenden Auftrag anhalten - vor seiner naechsten Runde.

    Nur der eigene: der Schluessel enthaelt die Nutzer-ID, eine fremde Lauf-Kennung
    trifft also nichts.
    """
    current_user, absage = _ki_nutzer(request, db)
    if current_user is None:
        return absage
    try:
        nutzlast = await request.json()
    except Exception:  # noqa: BLE001
        nutzlast = {}
    lauf_id = str((nutzlast or {}).get("lauf_id") or "").strip()[:64]
    if not lauf_id:
        return JSONResponse(status_code=400, content={"detail": "Es fehlt die Lauf-Kennung."})
    ai_agent_service.fordere_abbruch(current_user.id, lauf_id)
    return JSONResponse({"abgebrochen": lauf_id})


@router.get("/api/ki/verbrauch", response_class=JSONResponse)
def ki_verbrauch(request: Request, db: Session = Depends(get_db)):
    """Monatsbudget und eigenes Kontingent - fuer die Anzeige ueber dem Gespraech."""
    from app.services import ai_settings_service

    current_user, absage = _ki_nutzer(request, db)
    if current_user is None:
        return absage
    einstellungen = ai_settings_service.hole_einstellungen(db)
    stand = ai_budget_service.budget_stand(db, einstellungen)
    stand.pop("je_funktion", None)
    return JSONResponse({
        "budget": stand,
        "kontingent": ai_budget_service.kontingent(db, user=current_user,
                                                   einstellungen=einstellungen),
        "max_runden": int(einstellungen.get("agent_max_schritte") or 0),
        "max_tokens": int(einstellungen.get("agent_max_tokens") or 0),
        "modell": ai_settings_service.modell_fuer(einstellungen, "agent"),
    })


@router.get("/api/ki/serverstatus/{server_id}", response_class=JSONResponse)
def ki_serverstatus(request: Request, server_id: int, db: Session = Depends(get_db)):
    """Status eines Servers - damit die Seite nach Start/Stopp abwarten kann, bis die
    Aktion WIRKLICH fertig ist, bevor sie dem Assistenten das Ergebnis meldet."""
    current_user, absage = _ki_nutzer(request, db)
    if current_user is None:
        return absage
    try:
        server = ai_agent_service._server_holen(db, current_user, server_id)
    except ai_agent_service.AgentFehler as exc:
        return JSONResponse(status_code=404, content={"detail": str(exc)})
    db.refresh(server)
    return JSONResponse({"server_id": server.id, "status": server.status or ""})


@router.post("/api/ki/ausfuehren", response_class=JSONResponse)
async def ki_ausfuehren(request: Request, db: Session = Depends(get_db)):
    """Eine bestaetigte Aktion ausfuehren - mit vollstaendig neuer Pruefung."""
    current_user, absage = _ki_nutzer(request, db)
    if current_user is None:
        return absage

    try:
        nutzlast = await request.json()
    except Exception:  # noqa: BLE001
        nutzlast = {}
    werkzeug = str((nutzlast or {}).get("werkzeug") or "").strip()
    parameter = (nutzlast or {}).get("parameter")
    if not isinstance(parameter, dict):
        parameter = {}

    try:
        ergebnis = ai_agent_service.fuehre_aus(
            db, user=current_user, werkzeug_name=werkzeug, parameter=parameter)
    except ai_agent_service.AgentFehler as exc:
        return JSONResponse(status_code=400, content={"detail": str(exc)})
    except ValueError as exc:
        return JSONResponse(status_code=400, content={"detail": str(exc)})
    except Exception as exc:  # noqa: BLE001
        db.rollback()
        return JSONResponse(status_code=500,
                            content={"detail": f"Die Aktion ist fehlgeschlagen: {exc}"})
    return JSONResponse(ergebnis)


# ------------------------------------------------------- Gespraeche aufbewahren

@router.get("/api/ki/chats", response_class=JSONResponse)
def ki_chats(request: Request, db: Session = Depends(get_db)):
    """Die eigenen Gespraeche auflisten."""
    current_user, absage = _ki_nutzer(request, db)
    if current_user is None:
        return absage
    return JSONResponse({"chats": ai_chat_service.liste(db, user=current_user)})


@router.get("/api/ki/chats/{chat_id}", response_class=JSONResponse)
def ki_chat_laden(request: Request, chat_id: int, db: Session = Depends(get_db)):
    """Ein Gespraech mit allen Zuegen laden."""
    current_user, absage = _ki_nutzer(request, db)
    if current_user is None:
        return absage
    try:
        return JSONResponse(ai_chat_service.lade(db, user=current_user,
                                                 chat_id=chat_id))
    except ai_chat_service.ChatFehler as exc:
        return JSONResponse(status_code=404, content={"detail": str(exc)})


@router.post("/api/ki/chats/{chat_id}/loeschen", response_class=JSONResponse)
def ki_chat_loeschen(request: Request, chat_id: int, db: Session = Depends(get_db)):
    current_user, absage = _ki_nutzer(request, db)
    if current_user is None:
        return absage
    try:
        ai_chat_service.loesche(db, user=current_user, chat_id=chat_id)
    except ai_chat_service.ChatFehler as exc:
        return JSONResponse(status_code=404, content={"detail": str(exc)})
    return JSONResponse({"geloescht": chat_id})


@router.post("/api/ki/chats/{chat_id}/titel", response_class=JSONResponse)
async def ki_chat_umbenennen(request: Request, chat_id: int,
                             db: Session = Depends(get_db)):
    current_user, absage = _ki_nutzer(request, db)
    if current_user is None:
        return absage
    try:
        nutzlast = await request.json()
    except Exception:  # noqa: BLE001
        nutzlast = {}
    try:
        chat = ai_chat_service.benenne_um(
            db, user=current_user, chat_id=chat_id,
            titel=str((nutzlast or {}).get("titel") or ""))
    except ai_chat_service.ChatFehler as exc:
        return JSONResponse(status_code=400, content={"detail": str(exc)})
    return JSONResponse({"id": chat.id, "titel": chat.titel})


@router.post("/api/ki/chats/{chat_id}/anheften", response_class=JSONResponse)
async def ki_chat_anheften(request: Request, chat_id: int,
                           db: Session = Depends(get_db)):
    current_user, absage = _ki_nutzer(request, db)
    if current_user is None:
        return absage
    try:
        nutzlast = await request.json()
    except Exception:  # noqa: BLE001
        nutzlast = {}
    try:
        chat = ai_chat_service.hefte_an(db, user=current_user, chat_id=chat_id,
                                        an=bool((nutzlast or {}).get("an")))
    except ai_chat_service.ChatFehler as exc:
        return JSONResponse(status_code=404, content={"detail": str(exc)})
    return JSONResponse({"id": chat.id, "angeheftet": chat.angeheftet})
