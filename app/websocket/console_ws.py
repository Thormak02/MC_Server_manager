import asyncio
from urllib.parse import urlsplit

from fastapi import APIRouter, WebSocket, WebSocketDisconnect
from starlette.concurrency import run_in_threadpool

from app.models.user import User
from app.services import anmeldung_service
from app.services.console_service import console_service
from app.services.server_service import can_view_server, get_server_by_id


router = APIRouter(include_in_schema=False)

# So oft fragt eine offene Konsole nach, ob ihre Anmeldung noch gilt. Ohne das liefe sie nach
# dem Abmelden oder einem neuen Passwort weiter, bis jemand das Fenster schliesst.
ANMELDUNG_PRUEFEN = 5.0


def _eigene_seite(websocket: WebSocket) -> bool:
    """Ein Browser schickt sein Cookie auch mit, wenn eine FREMDE Seite die Verbindung
    aufmacht; woher sie kommt, sagt nur Origin. Ohne Origin ist es kein Browser."""
    herkunft = websocket.headers.get("origin")
    if herkunft is None:
        return True
    try:
        return urlsplit(herkunft).netloc.lower() == websocket.headers.get("host", "").lower()
    except ValueError:
        return False


def _darf_noch(user_id, token, server_id: int) -> bool:
    from app.db.session import SessionLocal

    with SessionLocal() as db:
        sitzung, rest = anmeldung_service.pruefe_sitzung(db, user_id, token)
        user = db.get(User, sitzung.user_id) if sitzung is not None and rest > 0 else None
        if user is None or not user.is_active:
            return False
        server = get_server_by_id(db, server_id)
        return server is not None and can_view_server(db, user, server)


async def _bis_zum_ende(websocket: WebSocket, user_id, token, server_id: int) -> None:
    """Haelt die Verbindung, solange beide Seiten sie wollen."""
    async def lies() -> None:
        while True:
            await websocket.receive_text()

    leser = asyncio.create_task(lies())
    try:
        while True:
            fertig, _ = await asyncio.wait({leser}, timeout=ANMELDUNG_PRUEFEN)
            if fertig:
                leser.result()
                return
            if not await run_in_threadpool(_darf_noch, user_id, token, server_id):
                await websocket.close(code=1008)
                return
    finally:
        leser.cancel()


@router.websocket("/ws/servers/{server_id}/console")
async def console_websocket(websocket: WebSocket, server_id: int) -> None:
    await websocket.accept()
    if not _eigene_seite(websocket):
        await websocket.close(code=1008)
        return

    from app.db.session import SessionLocal

    with SessionLocal() as db:
        try:
            session = websocket.session
        except AssertionError:
            session = None
        raw_user_id = session.get("user_id") if session else None
        if raw_user_id is None:
            # Kein Text vorweg: console.js leert die Ausgabe bei der ersten Nachricht
            # (Vorgeschichte) und meldet 1008 selbst - eine Zeile hier loeschte die
            # sichtbare Vorgeschichte, bevor die Absage kommt.
            await websocket.close(code=1008)
            return

        try:
            user_id = int(raw_user_id)
        except (TypeError, ValueError):
            await websocket.close(code=1008)
            return

        token = session.get("sitzung")
        sitzung, rest = anmeldung_service.pruefe_sitzung(db, user_id, token)
        user = db.get(User, user_id)
        if sitzung is None or rest <= 0 or user is None or not user.is_active:
            await websocket.close(code=1008)
            return

        server = get_server_by_id(db, server_id)
        if server is None or not can_view_server(db, user, server):
            await websocket.close(code=1008)
            return

    console_service.register_websocket(server_id, websocket)
    try:
        # So viele Zeilen wie die Konsolenseite selbst zeigt (console.py, 400): Die
        # Seite leert ihre Ausgabe beim Verbinden und baut sie aus dieser Vorgeschichte
        # neu auf - sonst stuende jede Zeile doppelt da, und nach einem Abriss fehlte,
        # was waehrenddessen kam.
        for line in console_service.get_recent_lines(server_id, limit=400):
            await websocket.send_text(line)

        await _bis_zum_ende(websocket, user_id, token, server_id)
    except WebSocketDisconnect:
        pass
    finally:
        console_service.unregister_websocket(server_id, websocket)
