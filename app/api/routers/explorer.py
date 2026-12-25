"""Der Datei-Explorer: alles ausser der Seite selbst und dem Texteditor (die stehen in files.py).

Jede Antwort traegt bei einem Fehler ``detail`` als fertigen Satz. 409 mit ``vorhanden`` heisst:
Am Ziel liegt schon etwas - dieselbe Anfrage mit ``ersetzen`` geht durch.
"""
from collections.abc import Callable
from typing import Annotated

from fastapi import APIRouter, Depends, Form, HTTPException, Query, Request
from fastapi.concurrency import run_in_threadpool
from fastapi.responses import JSONResponse, RedirectResponse, StreamingResponse
from pydantic import BaseModel, Field
from sqlalchemy.orm import Session

from app.core.constants import UserRole
from app.db.session import get_db
from app.models.server import Server
from app.services import audit_service
from app.services import explorer_service as ex
from app.services import explorer_transfer_service as xt
from app.services.auth_service import get_current_user_from_session
from app.services.log_maske import anhang_kopf
from app.services.server_service import can_edit_server_files, get_server_by_id
from app.web.routes.pages import push_flash

router = APIRouter(include_in_schema=False)
API = "/api/servers/{server_id}/explorer"
STUECK_HOECHSTENS = 64 * 1024 ** 2


class Zugriff:
    """Wer arbeitet an welchem Server - und darf er das? Alles hier braucht das Dateirecht."""

    def __init__(self, request: Request, server_id: int, db: Session = Depends(get_db)) -> None:
        self.request, self.db = request, db
        user = get_current_user_from_session(request, db)
        if user is None:
            if not request.url.path.startswith("/api/"):
                raise HTTPException(status_code=303, headers={"Location": "/login"})
            raise HTTPException(status_code=401, detail="Bitte melde dich neu an.")
        server = get_server_by_id(db, server_id)
        if server is None:
            raise HTTPException(status_code=404, detail="Diesen Server gibt es nicht.")
        if not can_edit_server_files(db, user, server):
            raise HTTPException(status_code=403, detail="Du darfst die Dateien dieses Servers nur "
                                                        "ansehen.")
        self.user, self.server, self.user_id = user, server, user.id
        self.wer = user.username
        self.admin = (user.role or "") in {UserRole.SUPER_ADMIN.value, UserRole.ADMIN.value}

    def protokoll(self, action: str, details: str) -> None:
        audit_service.log_action(self.db, action=action, user_id=self.user_id,
                                 server_id=self.server.id, details=details[:1000])

    def melde(self, action: str, erg: ex.Ergebnis, details: str = "") -> dict[str, object]:
        """Protokoll, Neustarthinweis und die Antwort an den Browser."""
        ex.merke_aenderung(self.db, self.server, erg.geaendert)
        namen = erg.geaendert + erg.vorgemerkt
        self.protokoll(action, " ".join(filter(None, [
            details, f"zahl={len(namen)}", "vorgemerkt=ja" if erg.vorgemerkt else "",
            "unvollstaendig=ja" if erg.fehler else "",
            "pfade=" + ", ".join(namen[:12]) + (" ..." if len(namen) > 12 else "")])))
        return {"geaendert": erg.geaendert[:50], "vorgemerkt": erg.vorgemerkt[:50],
                "papierkorb": erg.papierkorb, "fehler": erg.fehler}

    def fehler(self, exc: Exception) -> JSONResponse:
        if isinstance(exc, ex.KeinRecht):
            self.protokoll("server.access_change_denied", f"datei={exc.pfad}")
            return JSONResponse(status_code=403, content={"detail": str(exc)})
        if isinstance(exc, ex.Vorhanden):
            return JSONResponse(status_code=409, content={
                "detail": str(exc), "vorhanden": exc.pfade[:20], "zahl": len(exc.pfade)})
        if isinstance(exc, xt.FalscheStelle):
            return JSONResponse(status_code=409, content={"detail": str(exc), "ab": exc.ab})
        if isinstance(exc, ex.Gesperrt):
            return JSONResponse(status_code=423, content={"detail": str(exc)})
        if isinstance(exc, ValueError):
            return JSONResponse(status_code=400, content={"detail": str(exc)})
        return JSONResponse(status_code=500, content={
            "detail": "Das Laufwerk hat einen Fehler gemeldet. Ist die Datei gerade geöffnet?"})

    def tue(self, arbeit: Callable[[], object]) -> JSONResponse:
        try:
            return JSONResponse(arbeit())
        except (ValueError, OSError) as exc:
            return self.fehler(exc)


Zug = Annotated[Zugriff, Depends(Zugriff)]


class Pfade(BaseModel):
    pfade: list[str] = Field(min_length=1, max_length=2000)


class Verschieben(Pfade):
    ordner: str = ""
    ersetzen: bool = False


class Umbenennen(BaseModel):
    pfad: str
    name: str
    ersetzen: bool = False


class NeuerOrdner(BaseModel):
    ordner: str = ""
    name: str


class Ersetzen(BaseModel):
    ersetzen: bool = False


class Entpacken(BaseModel):
    pfad: str
    ordner: str = ""
    ersetzen: bool = False


class Datei(BaseModel):
    name: str
    groesse: int = Field(ge=0)


class Vorhaben(BaseModel):
    ordner: str = ""
    vorgang: str = Field("", max_length=32)
    dateien: list[Datei] = Field(min_length=1, max_length=50_000)


# ------------------------------------------------------------------ Ordnen

@router.get(API + "/ordner")
def ordner_liste(z: Zug, pfad: str = "") -> JSONResponse:
    return z.tue(lambda: {"ordner": ex.unterordner(z.server, pfad)})


@router.post(API + "/groesse")
def groesse(z: Zug, was: Pfade) -> JSONResponse:
    return z.tue(lambda: ex.groesse(z.server, was.pfade))


@router.post(API + "/ordner")
def neuer_ordner(z: Zug, was: NeuerOrdner) -> JSONResponse:
    def arbeit() -> dict[str, object]:
        pfad = ex.lege_ordner_an(z.server, was.ordner, was.name)
        z.protokoll("server.directory_create", f"path={pfad}")
        return {"pfad": pfad}
    return z.tue(arbeit)


@router.post(API + "/umbenennen")
def umbenennen(z: Zug, was: Umbenennen) -> JSONResponse:
    return z.tue(lambda: z.melde("server.file_rename", ex.benenne_um(
        z.server, was.pfad, was.name, admin=z.admin, wer=z.wer, ersetzen=was.ersetzen)))


@router.post(API + "/verschieben")
def verschieben(z: Zug, was: Verschieben) -> JSONResponse:
    return z.tue(lambda: z.melde("server.file_move", ex.verschiebe(
        z.server, was.pfade, was.ordner, admin=z.admin, wer=z.wer, ersetzen=was.ersetzen)))


@router.post(API + "/loeschen")
def loeschen(z: Zug, was: Pfade) -> JSONResponse:
    return z.tue(lambda: z.melde("server.file_delete", ex.loesche(
        z.server, was.pfade, admin=z.admin, wer=z.wer)))


@router.post(API + "/papierkorb/{kennung}/zurueck")
def zurueckholen(z: Zug, kennung: str, was: Ersetzen) -> JSONResponse:
    return z.tue(lambda: z.melde("server.file_restore", ex.hole_zurueck(
        z.server, kennung, admin=z.admin, wer=z.wer, ersetzen=was.ersetzen)))


# ------------------------------------------------------------------ Hochladen

@router.post(API + "/pruefen")
def pruefen(z: Zug, was: Vorhaben) -> JSONResponse:
    return z.tue(lambda: xt.pruefe(z.server, was.ordner, [(d.name, d.groesse) for d in was.dateien],
                                   admin=z.admin, vorgang=was.vorgang))


@router.post(API + "/hochladen-ende/{vorgang}")
def hochladen_ende(z: Zug, vorgang: str) -> JSONResponse:
    """Fertig oder abgebrochen: Der Server darf wieder starten."""
    xt.gib_start_frei(z.server.id, vorgang)
    return JSONResponse({})


@router.get(API + "/datei")
def schon_da(z: Zug, ordner: str, name: str, groesse: Annotated[int, Query(ge=0)],
             geaendert: int = 0) -> JSONResponse:
    """Wie viel von dieser Datei liegt schon hier? Dort geht es weiter."""
    return z.tue(lambda: {"ab": xt.liegt_schon(
        z.server, ex.zielpfad(z.server, ordner, name), groesse=groesse, geaendert=geaendert,
        user_id=z.user_id)})


@router.put(API + "/datei")
async def datei(z: Zug, ordner: str, name: str, groesse: Annotated[int, Query(ge=0)],
                geaendert: int = 0, ab: Annotated[int, Query(ge=0)] = 0, ersetzen: bool = False,
                vorgang: str = "") -> JSONResponse:
    """Der Koerper ist das Stueck ab ``ab``. Mit dem letzten kommt die Datei an ihren Platz."""
    def anfang() -> xt.Hochladen | tuple[str, bool]:
        ziel = ex.zielpfad(z.server, ordner, name)
        stueck = xt.Hochladen(z.server, ziel, groesse=groesse, geaendert=geaendert, ab=ab,
                              user_id=z.user_id, vorgang=vorgang)
        if war := stueck.schon_fertig():
            return war
        ex.pruefe_recht(z.server, ziel, None, z.admin)
        ex.vormerken_noetig(z.server, ziel)
        if not ersetzen and ex._belegt(z.server, ziel):
            raise ex.Vorhanden([ex.rel(z.server, ziel)])
        return stueck

    try:
        stueck = await run_in_threadpool(anfang)
        if isinstance(stueck, tuple):
            async for _teil in z.request.stream():
                pass
            return JSONResponse({"fertig": True, "pfad": stueck[0], "vorgemerkt": stueck[1]})
        with stueck:
            async for teil in z.request.stream():
                if stueck.hat - ab > STUECK_HOECHSTENS:
                    raise ValueError("Das Stück ist zu groß.")
                await run_in_threadpool(stueck.schreibe, teil)
            if not stueck.fertig():
                return JSONResponse({"fertig": False, "ab": stueck.hat})
            spaeter = await run_in_threadpool(
                lambda: ex.lege_ab(z.server, stueck.teil, stueck.ziel, admin=z.admin, wer=z.wer,
                                   ersetzen=ersetzen, vorgang=vorgang))
            pfad = ex.rel(z.server, stueck.ziel)
            stueck.merke_fertig(pfad, spaeter)
        if not spaeter:
            ex.merke_aenderung(z.db, z.server, [pfad])
        z.protokoll("server.file_upload", f"path={pfad} size={groesse}"
                                          + (" vorgemerkt=ja" if spaeter else ""))
        return JSONResponse({"fertig": True, "pfad": pfad, "vorgemerkt": spaeter})
    except (ValueError, OSError) as exc:
        return z.fehler(exc)


# ------------------------------------------------------------------ ZIP

@router.post(API + "/entpacken")
def entpacken(z: Zug, was: Entpacken) -> JSONResponse:
    wer, user_id, server_id = z.wer, z.user_id, z.server.id

    def danach(a: xt.Auftrag) -> None:
        # Eigene Sitzung: Der Faden ueberlebt die Anfrage.
        from app.db.session import SessionLocal

        with SessionLocal() as db:
            server = db.get(Server, server_id)
            if server is None:
                return
            ex.merke_aenderung(db, server, a.ergebnis.geaendert)
            audit_service.log_action(
                db, action="server.zip_extract", user_id=user_id, server_id=server_id,
                details=f"zip={was.pfad} ziel={was.ordner or '.'} stand={a.stand} "
                        f"dateien={len(a.ergebnis.geaendert) + len(a.ergebnis.vorgemerkt)}")

    def arbeit() -> dict[str, object]:
        z.db.expunge(z.server)         # Der Faden liest ihn weiter, wenn die Sitzung zu ist.
        a = xt.entpacke(z.server, was.pfad, was.ordner, admin=z.admin, wer=wer,
                        ersetzen=was.ersetzen, danach=danach)
        return {"auftrag": a.kennung}
    return z.tue(arbeit)


@router.get(API + "/auftrag/{kennung}")
def auftrag(z: Zug, kennung: str) -> JSONResponse:
    a = xt.auftrag(z.server, kennung)
    if a is None:
        return JSONResponse(status_code=404, content={
            "detail": "Von diesem Auftrag weiß der Manager nichts mehr. Er wurde wohl neu "
                      "gestartet; bitte sieh im Ordner nach."})
    return JSONResponse({"stand": a.stand, "satz": a.satz,
                         "prozent": min(100, a.fertig * 100 // a.gesamt)})


@router.post("/servers/{server_id}/files/zip")
def als_zip(z: Zug, pfad: Annotated[list[str], Form()], name: Annotated[str, Form()] = ""):
    """Ein Formular und kein fetch: So speichert der Browser gleich auf die Platte."""
    try:
        strom = xt.zip_strom(z.server, pfad)
    except ValueError as exc:
        push_flash(z.request, str(exc), "error")
        return RedirectResponse(url=f"/servers/{z.server.id}/files", status_code=303)
    z.protokoll("server.file_download", f"zip zahl={len(pfad)} pfade={', '.join(pfad[:12])}")
    sauber = "".join(c if c.isalnum() or c in " ._-" else "_" for c in name).strip(" .")[:80]
    return StreamingResponse(strom, media_type="application/zip",
                             headers=anhang_kopf((sauber or z.server.slug or "dateien") + ".zip"))


# ------------------------------------------------------------------ Formulare ohne Skript

@router.post("/servers/{server_id}/vorgemerkt/{kennung}/streichen")
def streichen(z: Zug, kennung: str, zurueck: Annotated[str, Form()] = ""):
    try:
        pfad = ex.streiche(z.server, kennung, wer=z.wer)
        z.protokoll("server.file_unqueue", f"path={pfad}")
        push_flash(z.request, f"{pfad} bleibt, wie es ist.", "success")
    except (ValueError, OSError) as exc:
        push_flash(z.request, str(exc), "error")
    ziel = f"/servers/{z.server.id}/files"
    return RedirectResponse(url=zurueck if zurueck.startswith(ziel) else ziel, status_code=303)


@router.post("/servers/{server_id}/papierkorb/leeren")
def leeren(z: Zug, kennung: Annotated[str, Form()] = ""):
    try:
        if kennung:
            ex.leere_eintrag(z.server, kennung)
            satz = "Endgültig gelöscht."
        else:
            zahl = ex.raeume_papierkorb(z.server, alles=True)
            satz = "Der Papierkorb ist leer." if zahl else "Der Papierkorb war schon leer."
        z.protokoll("server.trash_empty", f"eintrag={kennung or 'alle'}")
        push_flash(z.request, satz, "success")
    except (ValueError, OSError) as exc:
        push_flash(z.request, str(exc), "error")
    return RedirectResponse(url=f"/servers/{z.server.id}/files?ansicht=papierkorb", status_code=303)
