"""Der Freimarken-Bereich: Seiten und JSON-Zwilling.

RECHTE - ZWEI FRAGEN, NICHT EINE
Plan 12a.4 nennt eine Abstufung nach ROLLE: lesen ab Moderator, Stammdaten aendern nur
Admin. Dazu kommt, was der Manager ohnehin kennt, die Frage nach dem SERVER: wer eine
Datei dieses Servers aendern darf (can_edit_server_files). Beide muessen gefragt werden,
denn dieser Bereich ist ein zweiter Weg zu derselben Tat - er schreibt eine Datei im
Serverordner. Fragte er nur die Rolle, waere er der Weg um das Dateirecht herum: ein
Admin ohne Dateirecht fuer diesen Server koennte hier die config.yml aendern.

Die Rangordnung der Rollen kommt aus app/core/permissions.py und wird nicht neu gebaut.
Die Funktion lag bis heute unbenutzt da; eine vierte Rangordnung danebenzustellen waere
die schlechtere Haelfte beider Moeglichkeiten.

WARUM KEIN Depends
Das Haus prueft die Anmeldung im Funktionsrumpf und nicht als Abhaengigkeit; die
Waechterprobe tests/test_login_barrier.py geht jede registrierte Route durch und verlangt
im erreichbaren Quelltext einen der Markernamen. Dieses Modul haelt sich daran, damit die
Probe greift - und _require_stufe ruft get_current_user_from_session, also steht der
Marker in jeder Route.
"""
from __future__ import annotations

from datetime import datetime, timezone

from fastapi import APIRouter, Depends, HTTPException, Request, status
from fastapi.responses import HTMLResponse, RedirectResponse
from sqlalchemy.orm import Session
from starlette.concurrency import run_in_threadpool

from app.core.constants import UserRole
from app.core.permissions import has_minimum_role
from app.db.session import get_db
from app.models.server import Server
from app.models.user import User
from app.services import (
    audit_service,
    betrieb_service,
    freimarken_blockbuch_service,
    freimarken_db_service,
    freimarken_einrichtung_service,
    freimarken_farmschutz_service,
    freimarken_mitglied_service,
    freimarken_moderation_service,
    freimarken_service,
    freimarken_spieldaten_service,
    freimarken_vorgaenge_service,
    wartung_service,
)
from app.services.auth_service import get_current_user_from_session
from app.services.server_service import (
    can_control_server,
    can_edit_server_files,
    can_view_server,
    get_server_by_id,
    list_servers_for_user,
)
from app.web.routes.pages import build_context, push_flash, templates


router = APIRouter(include_in_schema=False)


def _require_stufe(request: Request, db: Session, mindestens: str) -> User | None:
    """``None`` heisst "nicht angemeldet" (die Route leitet auf /login), 403 heisst "zu
    niedrige Rolle". Zwei verschiedene Antworten fuer zwei verschiedene Lagen."""
    user = get_current_user_from_session(request, db)
    if user is None:
        return None
    if not has_minimum_role(user.role, mindestens):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")
    return user


def _fuer_korrektur(request: Request, db: Session,
                    server_id: int) -> tuple[User | None, Server | None]:
    """Die Tore fuer eine KORREKTUR an Spieldaten - Plan 12a.4: nur Super-Admin.

    Eine dritte Stufe neben Lesen (Moderator) und Stammdaten (Admin), und sie hat einen
    eigenen Grund: Eine Buchung aendert, was einem Spieler gehoert.

    ES WIRD NUR DIE ROLLE GEFRAGT, und das ist eine Entscheidung [22.11.2026]. Hier stand
    zusaetzlich ``can_control_server`` - "wer die Konsole dieses Servers nicht bedienen
    darf, soll es auch hier nicht". Gemessen: Jene Funktion gibt fuer einen Super-Admin
    IMMER true zurueck (server_service.py, "SUPER_ADMIN immer"). Die zweite Frage konnte
    also nie "nein" antworten - sie war der doppelte Riegel, der sich selbst unpruefbar
    macht, und eine Probe dafuer waere mit UND ohne ihn gruen.

    Der tragende Riegel liegt ohnehin nicht hier, sondern in ``process_service`` an der
    Sendestelle, durch die alle fuenf Wege gehen. Was hier steht, ist die Oberflaeche:
    ein Formular, das ein Moderator gar nicht sehen soll.
    """
    current_user = _require_stufe(request, db, UserRole.SUPER_ADMIN.value)
    if current_user is None:
        return None, None
    return current_user, _server_oder_404(db, server_id)


def _server_oder_404(db: Session, server_id: int) -> Server:
    server = get_server_by_id(db, server_id)
    if server is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND,
                            detail="Server not found")
    return server


def _fuer_schreiben(request: Request, db: Session, server_id: int,
                    seite: str) -> tuple[User | None, Server | None]:
    """Die Tore, die JEDER schreibende Weg dieses Bereichs durchlaufen muss.

    An einer Stelle, weil es inzwischen zwei Wege gibt (Einstellungen und Texte) und ein
    dritter kommen wird. Eine Kopie der drei Pruefungen in jeder Route ist genau die
    Stelle, an der die vierte sie vergisst.

    ``(None, None)`` heisst "nicht angemeldet" - die Route leitet dann auf /login. Zu
    niedrige Rolle, fehlendes Dateirecht und eine unbekannte Seite werfen.
    """
    current_user = _require_stufe(request, db, UserRole.ADMIN.value)
    if current_user is None:
        return None, None
    server = _server_oder_404(db, server_id)
    if not can_edit_server_files(db, current_user, server):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")
    if freimarken_service.seite(seite) is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Unknown page")
    return current_user, server


def _sichtbare_server(db: Session, user: User) -> list[Server]:
    """Die Freimarken-Server, die dieser Nutzer sehen darf.

    Die Sichtbarkeit beantwortet list_servers_for_user - in SQL und einmal fuer alle, statt
    hier Server fuer Server zu fragen. Die Reihenfolge ist die von dort (nach Namen), damit
    die Uebersicht nicht bei jedem Aufruf anders aussieht.

    GEFRAGT WIRD DAS FELD, nicht die Datei [22.11.2026]. Hier stand
    ``hat_freimarken(server)``, und das liest ``plugins/Freimarken/config.yml`` - eine
    Datei, die das PLUGIN beim ersten Start anlegt. Ein frisch erstellter Server haette
    sie nicht: Er waere aus dem Dashboard schon verschwunden und hier noch nicht
    angekommen, also nirgends - und das ausgerechnet in der Lage, fuer die es den
    Erstellen-Knopf gibt.

    ``hat_freimarken`` bleibt und beantwortet weiter die ANDERE Frage: ob das Plugin
    schon einmal gelaufen ist. Die Seiten brauchen sie, um einen leeren Zustand zu
    erklaeren statt eine Ausnahme zu werfen.
    """
    return [server for server in list_servers_for_user(db, user)
            if server.freimarken_enabled]


@router.get("/freimarken", response_class=HTMLResponse)
def freimarken_uebersicht(request: Request, db: Session = Depends(get_db)):
    current_user = _require_stufe(request, db, UserRole.MODERATOR.value)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    server_liste = _sichtbare_server(db, current_user)
    # HIER STAND EINE ABKUERZUNG: Bei genau einem Server ging es sofort auf dessen erste
    # Seite, "denn das ist ein Klick zu viel". Das stimmte, solange die Uebersicht nichts
    # bot - jetzt traegt sie den Status, die Reiter und den Knopf "Server erstellen". Mit
    # der Abkuerzung waere genau dieser Knopf ab dem ersten Server unerreichbar und beim
    # zweiten wieder da, was wie ein Fehler aussieht.

    return templates.TemplateResponse(
        "freimarken_uebersicht.html",
        build_context(request, current_user=current_user, server_liste=server_liste,
                      seiten=freimarken_service.seiten(),
                      # Die Zielroute laesst nur den Super-Admin herein
                      # (provisioning.py); ein Knopf fuer Moderatoren fuehrte stumm auf
                      # die Anmeldeseite.
                      darf_erstellen=(current_user.role
                                      == UserRole.SUPER_ADMIN.value),
                      # Der Shop gilt fuer alle Freimarken-Server und steht darum hier, nicht
                      # im Hauptmenue. Dieselben Stufen wie die Zielrouten (shop.py): sonst
                      # ein Knopf, den die Route abweist.
                      darf_shop=(current_user.role == UserRole.SUPER_ADMIN.value),
                      darf_bestellungen=(current_user.role in (
                          UserRole.ADMIN.value, UserRole.SUPER_ADMIN.value))),
    )


# ------------------------------------------------------------------- Betrieb [40a]
#
# VOR den Routen mit {server_id}: "/freimarken/betrieb/einstellungen" passte sonst auf
# "/freimarken/{server_id}/{seite}" und endete dort mit 422.

@router.get("/freimarken/betrieb", response_class=HTMLResponse)
def freimarken_betrieb(request: Request, db: Session = Depends(get_db)):
    """Startbereitschaft: Einstellungen und - auf Knopfdruck - der Startcheck. Ab Admin."""
    current_user = _require_stufe(request, db, UserRole.ADMIN.value)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    server_liste = _sichtbare_server(db, current_user)
    # Der Startcheck fragt die Datenbank - nur auf Knopfdruck, nicht bei jedem Aufruf.
    pruefen = request.query_params.get("pruefen") == "1"
    pruefung = ([(server, betrieb_service.startcheck(db, server)) for server in server_liste]
                if pruefen else [])
    # Wartungspause [R58]: liest nur Zustand und Eingang; eine Welt hasht sie nur in der
    # Pause und nur nach geaenderten Dateien.
    wartung = [(server, wartung_service.uebersicht(server)) for server in server_liste]
    return templates.TemplateResponse(
        "freimarken_betrieb.html",
        build_context(request, current_user=current_user, server_liste=server_liste,
                      pruefen=pruefen, pruefung=pruefung, werte=betrieb_service.alle(db),
                      felder=betrieb_service.EINSTELLUNGEN, wartung=wartung,
                      darf_aendern=(current_user.role == UserRole.SUPER_ADMIN.value)),
    )


@router.post("/freimarken/betrieb/einstellungen")
async def freimarken_betrieb_speichern(request: Request, db: Session = Depends(get_db)):
    """Die Schalter und Fristen des Betriebs. Nur Super-Admin."""
    current_user = _require_stufe(request, db, UserRole.SUPER_ADMIN.value)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    form = await request.form()
    vorher_an = bool(betrieb_service.lies(db, "probephase"))
    try:
        satz = betrieb_service.speichere(db, {k: str(v) for k, v in form.items()})
    except betrieb_service.BetriebFehler as fehler:
        push_flash(request, str(fehler), "error")
        return RedirectResponse(url="/freimarken/betrieb", status_code=303)
    audit_service.log_action(
        db, action="freimarken.betrieb", user_id=current_user.id,
        details=", ".join(f"{name}={wert}" for name, wert in betrieb_service.alle(db).items()))
    # Konsolenbefehle warten auf die Antwort des Servers (time.sleep): im Threadpool, sonst
    # stuende die Ereignisschleife des ganzen Managers so lange [R59-Pruefung].
    # Nur, wenn die Probephase an ist oder gerade ausgeschaltet wurde: "whitelist off" geht
    # allein beim Wechsel an -> aus hinaus, nie beim Speichern einer anderen Einstellung.
    jetzt_an = bool(betrieb_service.lies(db, "probephase"))
    zusaetze = (await run_in_threadpool(betrieb_service.wende_probephase_an_laufende, db,
                                        abschalten=vorher_an and not jetzt_an)
                if vorher_an or jetzt_an else [])
    for zusatz in zusaetze:
        satz += " " + zusatz + "."
    push_flash(request, satz, "success")
    return RedirectResponse(url="/freimarken/betrieb", status_code=303)


def _wartung_server(request: Request, db: Session,
                    server_id: int) -> tuple[User | None, Server | None]:
    """Dieselben Tore wie die Einstellungen des Betriebs: nur Super-Admin; CSRF prueft die
    Middleware (gleiche Herkunft). Nur Freimarken-Server haben eine Wartungspause."""
    current_user = _require_stufe(request, db, UserRole.SUPER_ADMIN.value)
    if current_user is None:
        return None, None
    server = _server_oder_404(db, server_id)
    if not server.freimarken_enabled:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Server not found")
    return current_user, server


@router.post("/freimarken/betrieb/wartung/{server_id}/beginnen")
async def freimarken_wartung_beginnen(request: Request, server_id: int,
                                      db: Session = Depends(get_db)):
    """Wartungspause beginnen [R58]: warnen, stoppen, Altfurt exportieren - im Hintergrund."""
    current_user, server = _wartung_server(request, db, server_id)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    form = await request.form()
    roh = str(form.get("minuten") or "").strip()
    minuten = roh if roh else betrieb_service.lies(db, "wartung_vorlauf_minuten")
    ok, satz = wartung_service.beginne(db, server, minuten=minuten, user_id=current_user.id)
    audit_service.log_action(db, action="freimarken.wartung_beginn", user_id=current_user.id,
                             server_id=server.id, details=f"ok={ok} minuten={minuten}")
    push_flash(request, satz, "success" if ok else "error")
    return RedirectResponse(url="/freimarken/betrieb", status_code=303)


@router.post("/freimarken/betrieb/wartung/{server_id}/beenden")
async def freimarken_wartung_beenden(request: Request, server_id: int,
                                     db: Session = Depends(get_db)):
    """Wartungspause beenden ohne Ruecklieferung [R58]. Der Server bleibt aus."""
    current_user, server = _wartung_server(request, db, server_id)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    ok, satz = wartung_service.beende_ohne_ruecklieferung(server)
    audit_service.log_action(db, action="freimarken.wartung_ende", user_id=current_user.id,
                             server_id=server.id, details=f"ok={ok} ohne Ruecklieferung")
    push_flash(request, satz, "success" if ok else "error")
    return RedirectResponse(url="/freimarken/betrieb", status_code=303)


@router.get("/freimarken/{server_id}/{seite}", response_class=HTMLResponse)
def freimarken_seite(request: Request, server_id: int, seite: str,
                     abschnitt: str = "",
                     # Die Suchfelder des Blockbuchs. ALS TEXT und nicht als
                     # int: FastAPI wiese ein x=abc mit 422 ab, also mit einer
                     # weissen Fehlerseite fuer einen Vertipper. Der Dienst
                     # liest sie selbst und klagt ueber Unsinn, statt die
                     # Seite wegzuwerfen.
                     welt: str = "", x: str = "", y: str = "",
                     z: str = "", umkreis: str = "", spieler: str = "",
                     tat: str = "", minuten: str = "",
                     abgewiesen: str = "",
                     db: Session = Depends(get_db)):
    current_user = _require_stufe(request, db, UserRole.MODERATOR.value)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    server = _server_oder_404(db, server_id)
    if not can_view_server(db, current_user, server):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")

    if freimarken_service.seite(seite) is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Unknown page")

    beschreibung = freimarken_service.seite(seite)
    fehler: str | None = None
    inhalt: dict = {"seite": beschreibung, "gruppen": [], "felder_gesamt": 0}
    zeilen: list = []
    sprache: dict = {}
    # ALLE Behaelter werden vorbelegt, auch die, die diese Seite nicht braucht. Jinja
    # laeuft sonst ueber Undefined, und eine einzige leere Zelle reisst die ganze Seite
    # mit - derselbe Grund, aus dem zerlege_protokoll in jedem Zweig dieselben
    # Schluessel zurueckgibt.
    spieldaten: dict = {}
    mitglieder: dict = {}
    moderation: dict = {}
    blockbuch: dict = {}
    vorgaenge: dict = {}
    farm: dict = {}

    if beschreibung.get("quelle") == "audit":
        # Diese Seite liest nicht die config.yml, sondern das Protokoll des Managers.
        zeilen = freimarken_service.protokollzeilen(db, server.id)
    elif beschreibung.get("quelle") == "sprache":
        # Die Sprachdatei hat 770 Saetze. Alle auf einer Seite waeren keine Oberflaeche,
        # darum erst die Abschnitte und dann einer davon.
        try:
            if abschnitt:
                sprache = freimarken_service.sprachfelder(server, abschnitt)
            else:
                sprache = {"abschnitte": freimarken_service.sprachabschnitte(server)}
        except freimarken_service.FreimarkenFehler as problem:
            fehler = str(problem)
        except (OSError, ValueError):
            fehler = ("Die " + freimarken_service.PFAD_VORLAGE + " ist auf diesem Server "
                      "nicht lesbar. Das Plugin schreibt sie bei jedem Start neu - "
                      "starte den Server einmal.")
    elif beschreibung.get("quelle") == "spieldaten":
        # Besitz und Konten kommen aus der Datenbank des PLUGINS. Sie zu lesen kann
        # scheitern, ohne dass etwas kaputt ist: Ein Server ohne datenbank.url speichert
        # nichts, und ein nicht erreichbarer Rechner ist kein Programmfehler. Darum eine
        # Meldung und keine Ausnahme - die Seite bleibt bedienbar.
        # Die ART steht VOR dem Lesen [Fund 22.11.2026]. Haengt sie am Erfolg, faellt
        # die Seite bei einem Lesefehler durch alle Zweige der Vorlage bis zum letzten -
        # und der sagt "kein einziger Wert aus der config.yml", was fuer diese Seite
        # ohnehin nie stimmt. Das Korrekturformular verschwaende mit, obwohl genau dann
        # jemand eingreifen will.
        spieldaten = {"art": seite, "zeilen": [], "zusammen": {}}
        try:
            if seite == "besitz":
                spieldaten["zeilen"] = freimarken_spieldaten_service.besitz(server)
            elif seite == "projekte":
                spieldaten["zeilen"] = freimarken_spieldaten_service.bundesprojekte(server)
            elif seite == "dienste":
                spieldaten["zeilen"] = freimarken_spieldaten_service.dienste(server)
            else:
                spieldaten["zeilen"] = freimarken_spieldaten_service.konten(server)
                spieldaten["zusammen"] = \
                    freimarken_spieldaten_service.zusammenfassung(server)
        except freimarken_db_service.FreimarkenDbFehler as problem:
            fehler = str(problem)
    elif beschreibung.get("quelle") == "moderation":
        # Dieselbe Bauart wie bei den Spieldaten, und aus demselben Grund: Die Zeilen
        # kommen aus der Datenbank des PLUGINS, und die kann fehlen, ohne dass etwas
        # kaputt ist. Ein Server ohne datenbank.url speichert nichts.
        #
        # Im Fehlerfall bleibt moderation leer, und das genuegt: Die Vorlage endet
        # bei einem Lesefehler VOR dem Moderationsblock (anders als bei den
        # Spieldaten, wo das Korrekturformular stehenbleiben muss). Ein zweiter Riegel
        # hier - leere Listen setzen - waere eine zweite Pruefung fuer denselben Fall,
        # und zwei Riegel fuer einen Fall machen sich gegenseitig unpruefbar.
        try:
            moderation = freimarken_moderation_service.stand(server)
        except freimarken_db_service.FreimarkenDbFehler as problem:
            fehler = str(problem)
    elif beschreibung.get("quelle") == "mitglieder":
        # Diese Zeilen stehen im MANAGER. Sie koennen nicht unlesbar sein, und darum gibt
        # es hier auch keinen Fehlerzweig.
        mitglieder = {
            "zeilen": freimarken_mitglied_service.liste(db, server.id),
            "rechte": freimarken_mitglied_service.rechtezeilen(db, server.id),
            "zuschlaege": freimarken_mitglied_service.zuschlaege(),
            # Was bald ablaeuft - damit eine Verlaengerung angesprochen werden kann.
            # Eine "zu entziehen"-Liste gibt es seit dem Plugin-Weg nicht mehr
            # [Teil 8 P1]: Das Plugin fuehrt das Ende selbst, und Beenden sendet es.
            "bald": freimarken_mitglied_service.laeuft_bald_ab(db, server.id),
            "abgleich": None,
            "abgleich_fehler": "",
        }
        # Der Abgleich Soll gegen Ist [P21] liest die Datenbank des PLUGINS - die kann
        # fehlen. Nur dieser Teil bekommt darum einen Fehlerzweig, und nur als Hinweis:
        # Die Zeilen des Managers oben stehen trotzdem.
        try:
            mitglieder["abgleich"] = freimarken_mitglied_service.abgleich(db, server)
        except freimarken_db_service.FreimarkenDbFehler as problem:
            mitglieder["abgleich_fehler"] = str(problem)
    elif beschreibung.get("quelle") == "blockbuch":
        # Dieselbe Bauart wie bei der Moderation, und aus demselben Grund: Die
        # Zeilen kommen aus der Datenbank des PLUGINS, und die kann fehlen,
        # ohne dass etwas kaputt ist. Ein Server ohne datenbank.url schreibt
        # kein Blockbuch.
        #
        # Im Fehlerfall bleibt blockbuch leer, und die Vorlage endet dann VOR
        # dem Blockbuchblock. Das ist hier besonders wichtig: Eine leere
        # Liste unter der Ueberschrift einer Suche hiesse 'da war niemand',
        # und das ist die eine Auskunft, die ein Blockbuch nie falsch geben
        # darf.
        try:
            blockbuch = freimarken_blockbuch_service.stand(
                server, welt=welt, x=x, y=y, z=z, umkreis=umkreis,
                spieler=spieler, tat=tat, minuten=minuten,
                # Die Regel, was als angehakt zaehlt, steht im DIENST - dort
                # erreicht sie eine Probe. bool(abgewiesen) waere auch fuer
                # "?abgewiesen=0" wahr.
                nur_abgewiesen=freimarken_blockbuch_service.haken_an(
                    abgewiesen))
        except freimarken_db_service.FreimarkenDbFehler as problem:
            fehler = str(problem)
    elif beschreibung.get("quelle") == "vorgaenge":
        # Streitfaelle, Gedenk-Antraege, Stadtfeste [Teil 5/6 P1] - dieselbe Bauart wie
        # die Moderation: Die Zeilen kommen aus der Datenbank des PLUGINS, die fehlen kann,
        # ohne dass etwas kaputt ist. Im Fehlerfall bleibt vorgaenge leer, und die Vorlage
        # endet VOR dem Block - drei leere Tabellen hiessen sonst 'nichts offen'.
        # KEIN run_in_threadpool: Diese Route ist ein sync def und laeuft damit schon im
        # Threadpool von FastAPI (wie der Zweig der Moderation).
        try:
            vorgaenge = freimarken_vorgaenge_service.stand(server)
        except freimarken_db_service.FreimarkenDbFehler as problem:
            fehler = str(problem)
    elif beschreibung.get("quelle"):
        pass   # eine Quelle, die es noch nicht gibt - die Vorlage sagt es dem Nutzer
    else:
        try:
            inhalt = freimarken_service.felder_der_seite(server, seite)
        except freimarken_service.FreimarkenFehler as problem:
            fehler = str(problem)
        except (OSError, ValueError):
            fehler = ("Die Datei " + freimarken_service.PFAD_CONFIG + " ist auf diesem "
                      "Server nicht lesbar. Laeuft dort ueberhaupt Freimarken?")
        if seite == "farmschutz" and not fehler:
            # Schalter je Regel und die Farmgebiete haben ihren eigenen Schreiber; das
            # Feldformular zeigt davon nur, was ein einzeiliger Wert ist.
            inhalt = freimarken_farmschutz_service.ohne_sonderfelder(inhalt)
            farm = freimarken_farmschutz_service.seite_dazu(server)

    return templates.TemplateResponse(
        "freimarken_seite.html",
        build_context(request, current_user=current_user, server=server,
                      einrichtung=freimarken_einrichtung_service.stand(server.id),
                      seiten=freimarken_service.seiten(), aktiv=seite,
                      inhalt=inhalt, lesefehler=fehler, zeilen=zeilen,
                      sprache=sprache, abschnitt=abschnitt,
                      spieldaten=spieldaten, mitglieder=mitglieder,
                      moderation=moderation, blockbuch=blockbuch,
                      vorgaenge=vorgaenge, farm=farm,
                      darf_aendern=(has_minimum_role(current_user.role,
                                                     UserRole.ADMIN.value)
                                    and can_edit_server_files(db, current_user, server)),
                      # Blockbuch [12.12.2026]: Moderator sucht, nur ein Admin mit
                      # Konsolenrecht rollt zurueck. Dieselbe Frage wie in der POST-Route
                      # (_darf_zurueckrollen) - die Oberflaeche zeigt, was die Route annimmt.
                      darf_zurueckrollen=_darf_zurueckrollen(db, current_user, server),
                      # Die dritte Stufe, und sie wird GETRENNT gefragt: Ein Admin mit
                      # Dateirecht darf Preise stellen, aber kein Konto berichtigen.
                      darf_korrigieren=has_minimum_role(
                          current_user.role, UserRole.SUPER_ADMIN.value)),
    )


def _darf_zurueckrollen(db: Session, user: User, server: Server) -> bool:
    """Admin UND Konsolenrecht an diesem Server [12.12.2026]. Die Stufe allein traegt
    ``process_service`` (ADMIN_UNTERZWEIGE) an der Sendestelle; das Konsolenrecht fragt
    hier, weil die Route sonst einem Admin ohne Recht an DIESEM Server eine Konsole gaebe."""
    return (has_minimum_role(user.role, UserRole.ADMIN.value)
            and can_control_server(db, user, server))


@router.post("/freimarken/{server_id}/blockbuch/zurueck")
async def freimarken_blockbuch_zurueck(request: Request, server_id: int,
                                       db: Session = Depends(get_db)):
    """Die Rueckrollung aus dem Manager - Vorschau oder Ausfuehrung, nur fuer Admins.

    Der Manager rollt nicht selbst zurueck: Er sendet ``/freimarken blockbuch zurueck
    <radius> <minuten> bei <welt> <x> <y> <z> [bestaetigen [spieler]]`` an die Konsole,
    und das Plugin fuehrt Vorschau, Grenzen und Protokoll wie im Spiel. Ein Moderator
    bekommt 403 - und kaeme er ueber die Konsolenseite, wiese ihn ``send_console_command``
    ab (ADMIN_UNTERZWEIGE), mit einer Zeile im Protokoll.
    """
    current_user = _require_stufe(request, db, UserRole.ADMIN.value)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    server = _server_oder_404(db, server_id)
    if not _darf_zurueckrollen(db, current_user, server):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")

    form = await request.form()
    ziel = "/freimarken/" + str(server_id) + "/blockbuch"
    try:
        befehl = freimarken_blockbuch_service.rueckroll_befehl(
            welt=form.get("welt"), x=form.get("x"), y=form.get("y"), z=form.get("z"),
            radius=form.get("radius"), minuten=form.get("minuten"),
            bestaetigen=freimarken_blockbuch_service.haken_an(form.get("bestaetigen")),
            spieler=form.get("spieler"))
    except freimarken_blockbuch_service.RueckwegFehler as fehler:
        push_flash(request, str(fehler), "error")
        return RedirectResponse(url=ziel, status_code=303)
    ok, meldung = _sende(db, server, befehl, current_user.id, str(form.get("grund") or ""),
                         freimarken_blockbuch_service.AKTION_ZURUECK)
    push_flash(request, meldung, "success" if ok else "error")
    return RedirectResponse(url=ziel, status_code=303)


@router.post("/freimarken/{server_id}/einrichten")
def freimarken_einrichten(request: Request, server_id: int,
                          db: Session = Depends(get_db)):
    """Die Einrichtung (noch einmal) anstossen.

    FOLGENLOS WIEDERHOLBAR, und darauf ist jeder Schritt gebaut: Der Bau ist Gradles
    Sache (UP-TO-DATE), das Jar wird ueberschrieben, die config.yml NICHT (eine
    vorhandene bleibt), die Datenbank wird uebersprungen, wenn sie antwortet, und die
    Zugangsdaten werden auf dieselben Werte gesetzt. Darum braucht es hier keine
    Rueckfrage.

    Gedacht fuer den haeufigsten Fehlschlag: Die Datenbankeinrichtung braucht
    Administratorrechte. Wer den Manager danach mit ihnen startet, soll es nachholen
    koennen, ohne den Server neu anzulegen.
    """
    current_user, server = _fuer_korrektur(request, db, server_id)
    if current_user is None or server is None:
        return RedirectResponse(url="/login", status_code=303)

    erste = freimarken_service.seiten()[0]["schluessel"]
    ziel = "/freimarken/" + str(server_id) + "/" + erste

    if not freimarken_einrichtung_service.starte(server.id):
        push_flash(request, "Die Einrichtung laeuft schon.", "info")
        return RedirectResponse(url=ziel, status_code=303)

    audit_service.log_action(
        db, action=freimarken_service.AKTION_EINRICHTUNG, user_id=current_user.id,
        server_id=server.id, details="Einrichtung angestossen")
    push_flash(request, "Die Einrichtung laeuft - der Fortschritt steht auf dieser "
                        "Seite.", "success")
    return RedirectResponse(url=ziel, status_code=303)


def _sende(db, server, befehl: str, user_id: int, grund: str,
           aktion: str) -> tuple[bool, str]:
    """Einen Korrekturbefehl an den laufenden Server - und die WAHRHEIT darueber.

    Der Weg geht durch ``send_console_command``, also durch dieselbe Engstelle, die die
    Rollenpruefung, den Umbruchriegel und das Protokoll traegt. Ein zweiter Sendeweg
    waere der Weg daran vorbei.

    DIE RUECKMELDUNG IST EHRLICH: ``send_console_command`` kennt den Ausgang nicht - es
    schreibt auf stdin und gibt "Befehl gesendet." zurueck. Antwortet das Plugin
    UNBEKANNTER_SPIELER oder NICHT_GEDECKT, hat es trotzdem gesendet. Darum steht in der
    Meldung "gesendet" und nicht "gebucht", und sie sagt, wo der Ausgang zu lesen ist.

    Der GRUND steht im Manager-Audit und nicht im Befehl: Das Plugin nimmt keinen. Damit
    faellt Plan 12a.2 Regel 3 auf zwei Buecher auseinander - das Was ins Serverlog, das
    Wer und das Warum hierher. Die Protokollzeile nennt beides, damit sie zusammenfuehrbar
    bleiben.
    """
    from app.services.process_service import send_console_command

    ok, meldung = send_console_command(db, server, befehl, user_id)
    audit_service.log_action(
        db, action=aktion, user_id=user_id, server_id=server.id,
        details=(befehl + freimarken_service.TRENNER_GRUND
                 + (grund.strip() or freimarken_service.OHNE_GRUND)
                 + " | gesendet: " + ("ja" if ok else "nein - " + meldung)))
    if not ok:
        return False, meldung
    return True, ("Gesendet: " + befehl + ". Was daraus geworden ist, steht in der "
                  "Serverkonsole hinter dem Wort \"Ausgang\" - diese Seite erfaehrt es "
                  "nicht.")


@router.post("/freimarken/{server_id}/konten")
async def freimarken_konto_korrigieren(request: Request, server_id: int,
                                       db: Session = Depends(get_db)):
    """Geld gutschreiben oder abziehen - ueber das Plugin, nicht ueber die Tabelle.

    Plan 12a.2 Regel 2: Der Manager liest die Spieldaten direkt, aendert sie aber nur
    ueber das Plugin. Eine Zeile, die der Manager in ``kassen`` schriebe, stuende in
    keinem Buch und braeche die tragende Zusage der Kasse ("fuer ein eroeffnetes Konto
    ist die Summe aller Buchungen sein Stand").

    Seit dem 23.11.2026 auch GOLDMARK, ueber ``/freimarken goldgeld``. Bis dahin gab es
    im ganzen Haus keinen Weg, Goldmark auf ein Konto zu buchen: Wer 40 Goldmark verlor,
    bekam auf ``/freimarken geld Anna 40`` vierzig MARK - zum Kurs des Plans ein
    Achthundertstel, und die Antwortzeile war dabei richtig.
    """
    current_user, server = _fuer_korrektur(request, db, server_id)
    if current_user is None or server is None:
        return RedirectResponse(url="/login", status_code=303)

    form = await request.form()
    spieler = str(form.get("spieler") or "").strip()
    betrag = str(form.get("betrag") or "").strip()
    grund = str(form.get("grund") or "")

    ziel = "/freimarken/" + str(server_id) + "/konten"
    if not spieler or not betrag:
        push_flash(request, "Spieler und Betrag muessen beide dastehen.", "error")
        return RedirectResponse(url=ziel, status_code=303)
    # Der Name ist ein Brigadier-Wort: Ein Leerzeichen darin erreicht den Zweig nicht,
    # sondern faellt in Brigadiers englische Fehlerzeile - und die liest hier niemand.
    if " " in spieler:
        push_flash(request, "Ein Spielername hat kein Leerzeichen.", "error")
        return RedirectResponse(url=ziel, status_code=303)
    try:
        zahl = int(betrag)
    except ValueError:
        push_flash(request, "Der Betrag muss eine ganze Zahl sein; ein Minus zieht ab.",
                   "error")
        return RedirectResponse(url=ziel, status_code=303)
    # Die WAEHRUNG entscheidet ueber Befehlswort UND Schranke - sie sind ein Paar
    # (Betreibergeld.Waehrung im Plugin fuehrt es genauso). Die Goldschranke ist viel
    # kleiner: Eine Million Goldmark sind achthundert Millionen Mark.
    waehrung = str(form.get("waehrung") or "mark").strip().lower()
    if waehrung not in ("mark", "goldmark"):
        push_flash(request, "Waehrung ist mark oder goldmark.", "error")
        return RedirectResponse(url=ziel, status_code=303)
    if waehrung == "mark":
        befehlswort, grenze, worte = "freimarken geld", 1_000_000_000, "eine Milliarde"
    else:
        befehlswort, grenze, worte = "freimarken goldgeld", 1_000_000, "eine Million"
    # Dieselbe Schranke wie Betreibergeld.HOECHSTENS bzw. HOECHSTENS_GOLD im Plugin. Sie
    # steht hier, weil eine groessere Zahl den Zweig gar nicht erreicht: Das Argument ist
    # ein LongArgumentType mit Grenzen, und darueber antwortet Brigadier englisch - an
    # eine Konsole, die ihre Antwort ohnehin nicht zurueckgibt.
    if abs(zahl) > grenze:
        push_flash(request, "Hoechstens " + worte + " - darueber nimmt das Plugin den "
                            "Befehl nicht an.", "error")
        return RedirectResponse(url=ziel, status_code=303)

    ok, meldung = _sende(db, server, befehlswort + " " + spieler + " " + str(zahl),
                         current_user.id, grund, freimarken_service.AKTION_KONTO)
    push_flash(request, meldung, "success" if ok else "error")
    return RedirectResponse(url=ziel, status_code=303)


@router.post("/freimarken/{server_id}/besitz")
async def freimarken_besitz_korrigieren(request: Request, server_id: int,
                                        db: Session = Depends(get_db)):
    """Besitz uebertragen oder freigeben - ueber /freimarken besitz.

    Freigeben schickt das Wort ``bestaetigen`` mit, weil der Befehl es verlangt: Es
    loescht Besitz ohne Rueckzahlung, und ein Zahlendreher traefe sonst die Parzelle
    eines Unbeteiligten.
    """
    current_user, server = _fuer_korrektur(request, db, server_id)
    if current_user is None or server is None:
        return RedirectResponse(url="/login", status_code=303)

    form = await request.form()
    aktion = str(form.get("aktion") or "").strip()
    x = str(form.get("x") or "").strip()
    z = str(form.get("z") or "").strip()
    spieler = str(form.get("spieler") or "").strip()
    grund = str(form.get("grund") or "")

    ziel = "/freimarken/" + str(server_id) + "/besitz"
    if aktion not in {"uebertragen", "freigeben"}:
        push_flash(request, "Es gibt nur uebertragen und freigeben.", "error")
        return RedirectResponse(url=ziel, status_code=303)
    try:
        zahl_x = int(x)
        zahl_z = int(z)
    except ValueError:
        push_flash(request, "Die Stelle sind zwei ganze Zahlen - die Parzellennummern, "
                            "wie sie /parzelle info nennt.", "error")
        return RedirectResponse(url=ziel, status_code=303)

    if aktion == "uebertragen":
        if not spieler or " " in spieler:
            push_flash(request, "Fuer das Uebertragen braucht es einen Spielernamen "
                                "ohne Leerzeichen.", "error")
            return RedirectResponse(url=ziel, status_code=303)
        befehl = ("freimarken besitz uebertragen " + str(zahl_x) + " " + str(zahl_z)
                  + " " + spieler)
    else:
        befehl = ("freimarken besitz freigeben " + str(zahl_x) + " " + str(zahl_z)
                  + " bestaetigen")

    ok, meldung = _sende(db, server, befehl, current_user.id, grund,
                         freimarken_service.AKTION_BESITZ)
    push_flash(request, meldung, "success" if ok else "error")
    return RedirectResponse(url=ziel, status_code=303)


@router.post("/freimarken/{server_id}/mitglieder/beenden")
async def freimarken_mitglied_beenden(request: Request, server_id: int,
                                      db: Session = Depends(get_db)):
    """Eine Mitgliedschaft beenden - mit Datum, nicht durch Loeschen.

    Die Zeile ist der Beleg dafuer, dass jemand bezahlt hat. Wer sie entfernt, kann in
    drei Monaten nicht mehr beantworten, warum dieser Spieler damals drei Parzellen mehr
    hatte.
    """
    current_user, server = _fuer_korrektur(request, db, server_id)
    if current_user is None or server is None:
        return RedirectResponse(url="/login", status_code=303)

    form = await request.form()
    ziel = "/freimarken/" + str(server_id) + "/mitglieder"
    try:
        nummer = int(str(form.get("eintrag") or "").strip())
    except ValueError:
        push_flash(request, "Ohne die Nummer der Zeile geht es nicht.", "error")
        return RedirectResponse(url=ziel, status_code=303)

    try:
        eintrag = freimarken_mitglied_service.beende(db, server_id=server.id,
                                                    eintrag_id=nummer)
    except freimarken_mitglied_service.MitgliedFehler as problem:
        push_flash(request, str(problem), "error")
        return RedirectResponse(url=ziel, status_code=303)

    audit_service.log_action(
        db, action=freimarken_service.AKTION_MITGLIED, user_id=current_user.id, server_id=server.id,
        details=("beendet: " + eintrag.spieler_kennung + " " + eintrag.zuschlag_name
                 + "." + str(eintrag.zuschlag_zahl)))
    # DAS PLUGIN FUEHRT DIE RECHTE [Teil 8 P1]: Das Ende geht gleich hinaus - auf das
    # Ende der uebrigen Quellen desselben Knotens, oder jetzt, wenn keine mehr laeuft.
    await _sende_mitglied(request, db, server, eintrag.id, current_user.id,
                          "Beendet. Die Zeile bleibt als Beleg stehen. ")
    return RedirectResponse(url=ziel, status_code=303)


@router.post("/freimarken/{server_id}/mitglieder/senden")
async def freimarken_mitglied_senden(request: Request, server_id: int,
                                     db: Session = Depends(get_db)):
    """Eine Zeile der Mitgliederliste (erneut) an das Plugin senden - etwa nachdem der
    Server beim Eintragen nicht lief. Wiederholbar: Steht der Beleg passend da, geht
    nichts hinaus."""
    current_user, server = _fuer_korrektur(request, db, server_id)
    if current_user is None or server is None:
        return RedirectResponse(url="/login", status_code=303)

    form = await request.form()
    ziel = "/freimarken/" + str(server_id) + "/mitglieder"
    try:
        nummer = int(str(form.get("eintrag") or "").strip())
    except ValueError:
        push_flash(request, "Ohne die Nummer der Zeile geht es nicht.", "error")
        return RedirectResponse(url=ziel, status_code=303)
    # Shop-Zeilen sendet der Shop-Takt unter der Bestellnummer (Bestellungen ->
    # Ruecknahme); hier gaebe es einen zweiten Beleg HAND-<id> [P21]. Der Riegel steht
    # hier und nicht in sende_eintrag: Beenden einer Shop-Zeile sendet weiter.
    # Die EINE Zeile direkt gelesen [P23] - nicht in liste(grenze=...) gesucht: Eine Zeile
    # jenseits der Grenze kaeme sonst am Riegel vorbei.
    from app.models.freimarken_mitgliedschaft import FreimarkenMitgliedschaft

    zeile = db.get(FreimarkenMitgliedschaft, nummer)
    if (zeile is not None and zeile.server_id == server.id
            and zeile.zahlung_herkunft == freimarken_mitglied_service.HERKUNFT_SHOP):
        push_flash(request, "Diese Zeile kommt aus dem Shop - ihr Recht setzt der Shop-Takt "
                            "unter der Bestellnummer " + str(zeile.zahlung_beleg or "")
                   + ". Nichts gesendet.", "error")
        return RedirectResponse(url=ziel, status_code=303)
    await _sende_mitglied(request, db, server, nummer, current_user.id, "")
    return RedirectResponse(url=ziel, status_code=303)


async def _sende_mitglied(request: Request, db: Session, server, eintrag_id: int,
                          user_id: int, vorsatz: str) -> None:
    """Die EINE Stelle, an der eine Seite eine Mitgliederzeile ans Plugin schickt.

    IM FADENVORRAT (Prueferbefund P21): Darunter fragt ``setze_beim_plugin`` die
    Plugin-Datenbank ab und wartet bis zu 3 s mit ``time.sleep`` auf den Beleg. In der
    Ereignisschleife stuenden so lange alle Seiten und Konsolen. ``db`` wird dabei nur
    nacheinander benutzt.
    """
    try:
        satz = await run_in_threadpool(freimarken_mitglied_service.sende_eintrag, db,
                                       server, eintrag_id, user_id=user_id)
    except freimarken_mitglied_service.MitgliedFehler as problem:
        push_flash(request, vorsatz + "Beim Plugin ist es NICHT gesetzt: " + str(problem)
                   + " Mit 'an Server senden' laesst es sich wiederholen.", "error")
        return
    push_flash(request, vorsatz + satz, "success")


def _bis_aus_formular(roh: str) -> datetime | None:
    """Das Datum aus dem Formular als letzter gueltiger Augenblick.

    DER TAG GEHOERT DEM SPIELER. ``bis`` ist der LETZTE GUELTIGE Augenblick
    (``laeuft`` vergleicht mit ``>``), und ein Datumsfeld gibt nur den Tag.
    Wer "bis 31.12." eintraegt, meint den ganzen 31.12. - daraus wird
    23:59:59 und nicht 00:00. Ohne diese Umrechnung waere der bezahlte letzte
    Tag verloren, und das ist der Fehler, den ein Foerderer merkt.

    Gerechnet wird in UTC, wie alles in dieser Datenbank. Fuer einen Betreiber
    in Mitteleuropa endet der Tag damit eine bis zwei Stunden nach
    Mitternacht seiner Uhr - also zugunsten des Spielers, und das ist die
    Richtung, in der eine Rundung hier gehoert.

    Ein leeres Feld gibt ``None`` und heisst "laeuft weiter". Ein unlesbares
    Datum ebenso: Ein Wurf waere hier eine Absage fuer einen Tippfehler in
    einem FREIWILLIGEN Feld, und eine unbefristete Mitgliedschaft laesst sich
    jederzeit beenden.
    """
    text = (roh or "").strip()
    if not text:
        return None
    try:
        tag = datetime.strptime(text, "%Y-%m-%d")
    except ValueError:
        return None
    return tag.replace(hour=23, minute=59, second=59,
                       tzinfo=timezone.utc)


@router.post("/freimarken/{server_id}/mitglieder")
async def freimarken_mitglied_anlegen(request: Request, server_id: int,
                                      db: Session = Depends(get_db)):
    """Eine Mitgliedschaft eintragen - und gleich beim Plugin setzen.

    DAS PLUGIN FUEHRT DIE RECHTE SELBST [Entscheidung des Nutzers 06.12.2026, Teil 8 P1]:
    Der Manager sendet ``freimarken mitglied setze HAND-<id> ...`` mit dem Ende aus
    ``soll_ende`` und liest den Beleg zurueck. Laeuft der Server nicht, bleibt die Zeile
    stehen, und 'an Server senden' holt es nach. Der Zweig ist Sache des Super-Admins
    (process_service.SUPER_ADMIN_ZWEIGE).
    """
    current_user, server = _fuer_korrektur(request, db, server_id)
    if current_user is None or server is None:
        return RedirectResponse(url="/login", status_code=303)

    form = await request.form()
    ziel = "/freimarken/" + str(server_id) + "/mitglieder"
    try:
        eintrag = freimarken_mitglied_service.lege_an(
            db,
            server_id=server.id,
            spieler_kennung=str(form.get("kennung") or ""),
            spieler_name=str(form.get("name") or ""),
            zuschlag_name=str(form.get("zuschlag") or ""),
            zuschlag_zahl=str(form.get("zahl") or ""),
            bis=_bis_aus_formular(str(form.get("bis") or "")),
            zahlung_herkunft=str(form.get("herkunft") or ""),
            zahlung_beleg=str(form.get("beleg") or ""),
            grund=str(form.get("grund") or ""),
            angelegt_von_user_id=current_user.id,
        )
    except freimarken_mitglied_service.MitgliedFehler as problem:
        push_flash(request, str(problem), "error")
        return RedirectResponse(url=ziel, status_code=303)

    audit_service.log_action(
        db, action=freimarken_service.AKTION_MITGLIED, user_id=current_user.id, server_id=server.id,
        details=("angelegt: " + eintrag.spieler_kennung + " " + eintrag.zuschlag_name
                 + "." + str(eintrag.zuschlag_zahl)
                 + freimarken_service.TRENNER_GRUND
                 + (eintrag.grund or freimarken_service.OHNE_GRUND)))
    await _sende_mitglied(request, db, server, eintrag.id, current_user.id, "Eingetragen. ")
    return RedirectResponse(url=ziel, status_code=303)


# Die beiden Texterouten stehen VOR der allgemeinen Speicherroute, und das ist keine
# Geschmacksfrage: Starlette nimmt die erste Route, deren Muster passt, und
# "{seite}" passt auch auf "texte". Stuenden sie danach, landete jedes Speichern von
# Saetzen in der Einstellungsroute - die wuerde sie als unbekannte Pfade der config.yml
# melden. Die Probe test_texte_landet_in_der_texteroute haelt das fest, denn eine
# Reihenfolge im Quelltext ist kein Riegel, den man sieht.
@router.post("/freimarken/{server_id}/texte")
async def freimarken_texte_speichern(request: Request, server_id: int,
                                     db: Session = Depends(get_db)):
    """Wortlaute in die sprache.yml des Betreibers - und nur dorthin.

    Eigene Route und nicht der Weg der Einstellungen: Es ist eine andere Datei, und sie
    wird anders geschrieben. Ein Satz, der noch nicht darin steht, wird ANGELEGT; bei den
    Einstellungen gibt es diesen Fall nicht, dort steht jeder Schluessel schon da. Die
    drei Tore davor sind dieselben und stehen darum an einer Stelle (_fuer_schreiben).
    """
    current_user, server = _fuer_schreiben(request, db, server_id, "texte")
    if current_user is None or server is None:
        return RedirectResponse(url="/login", status_code=303)

    form = await request.form()
    abschnitt = str(form.get("abschnitt") or "").strip()
    ziel = ("/freimarken/" + str(server_id) + "/texte"
            + ("?abschnitt=" + abschnitt if abschnitt else ""))
    grund = str(form.get("grund") or "").strip()
    werte = {schluessel[len("feld:"):]: str(wert)
             for schluessel, wert in form.items()
             if schluessel.startswith("feld:")}

    if not werte:
        push_flash(request, "Es war nichts zu speichern.", "info")
        return RedirectResponse(url=ziel, status_code=303)

    try:
        ergebnis = freimarken_service.speichere_saetze(server, werte)
    except freimarken_service.FreimarkenFehler as problem:
        push_flash(request, str(problem), "error")
        return RedirectResponse(url=ziel, status_code=303)
    except (OSError, ValueError) as problem:
        push_flash(request, "Gespeichert wurde nichts: " + str(problem), "error")
        return RedirectResponse(url=ziel, status_code=303)

    teile: list[str] = []
    art = "success"

    if ergebnis["geschrieben"]:
        audit_service.log_action(
            db,
            action=freimarken_service.AKTION_TEXTE,
            user_id=current_user.id,
            server_id=server.id,
            details=freimarken_service.protokoll_text(ergebnis["geaendert"], grund),
        )
        anzahl = len(ergebnis["geaendert"])
        teile.append("Gespeichert: " + str(anzahl)
                     + (" Satz" if anzahl == 1 else " Saetze") + " in "
                     + freimarken_service.PFAD_SPRACHE + ".")
        if ergebnis.get("angelegt"):
            teile.append(str(len(ergebnis["angelegt"]))
                         + " davon standen noch nicht in deiner Datei und wurden"
                         " angelegt.")
        teile.append("Wirksam mit /freimarken neuladen.")

    if ergebnis["hinweise"]:
        # Hinweise und keine Absagen: Geprueft wird beim Laden, und zwar vom Plugin.
        # Der Manager sagt nur vorher, was ihm auffaellt.
        art = "error"
        teile.extend(ergebnis["hinweise"])

    if ergebnis["unbekannt"]:
        art = "error"
        teile.append("Diese Saetze gibt es in der Vorlage nicht: "
                     + ", ".join(sorted(ergebnis["unbekannt"]))
                     + " - nichts davon wurde geschrieben.")

    if not teile:
        teile.append("Es hat sich nichts geaendert.")
        art = "info"

    push_flash(request, " ".join(teile), art)
    return RedirectResponse(url=ziel, status_code=303)


@router.post("/freimarken/{server_id}/texte/zuruecknehmen")
async def freimarken_satz_zuruecknehmen(request: Request, server_id: int,
                                        db: Session = Depends(get_db)):
    """Eine Ueberschreibung entfernen - danach gilt wieder der ausgelieferte Wortlaut.

    Das ist die Gegenrichtung zum Speichern und gehoert dazu: Ohne sie waere jede
    Aenderung endgueltig, und der Betreiber muesste den alten Wortlaut von Hand aus der
    Vorlage zurueckkopieren - also genau das tun, was diese Oberflaeche ihm ersparen soll.
    """
    current_user, server = _fuer_schreiben(request, db, server_id, "texte")
    if current_user is None or server is None:
        return RedirectResponse(url="/login", status_code=303)

    form = await request.form()
    pfad = str(form.get("pfad") or "").strip()
    abschnitt = str(form.get("abschnitt") or "").strip()
    ziel = ("/freimarken/" + str(server_id) + "/texte"
            + ("?abschnitt=" + abschnitt if abschnitt else ""))

    if not pfad:
        push_flash(request, "Kein Satz angegeben.", "error")
        return RedirectResponse(url=ziel, status_code=303)

    try:
        freimarken_service.nimm_satz_zurueck(server, pfad)
    except freimarken_service.FreimarkenFehler as problem:
        push_flash(request, str(problem), "error")
        return RedirectResponse(url=ziel, status_code=303)
    except (OSError, ValueError) as problem:
        push_flash(request, "Nichts geaendert: " + str(problem), "error")
        return RedirectResponse(url=ziel, status_code=303)

    audit_service.log_action(
        db,
        action=freimarken_service.AKTION_TEXTE,
        user_id=current_user.id,
        server_id=server.id,
        details=pfad + ": zurueckgenommen"
                + freimarken_service.TRENNER_GRUND
                + "wieder der ausgelieferte Wortlaut",
    )
    push_flash(request, "Zurueckgenommen: " + pfad
               + ". Es gilt wieder der ausgelieferte Wortlaut, wirksam mit"
               " /freimarken neuladen.", "success")
    return RedirectResponse(url=ziel, status_code=303)


def _farmschutz_zurueck(request: Request, ziel: str, ergebnis: dict, was: str,
                        grund: str, current_user: User, server: Server,
                        db: Session, alt_text: str, neu_text: str, pfad: str) -> RedirectResponse:
    """Protokoll und Meldung nach einer Farmschutz-Aenderung - an EINER Stelle."""
    if ergebnis["geschrieben"]:
        audit_service.log_action(
            db,
            action=freimarken_service.AKTION_STAMMDATEN,
            user_id=current_user.id,
            server_id=server.id,
            details=freimarken_service.protokoll_text(
                [{"pfad": pfad, "alt": alt_text, "neu": neu_text}], grund),
        )
        push_flash(request, "Gespeichert: " + was + " in "
                   + freimarken_service.PFAD_CONFIG + ". Wirksam mit /freimarken neuladen -"
                   " eine neue Regel vorher den Spielern ankuendigen.", "success")
    else:
        push_flash(request, "Es hat sich nichts geaendert.", "info")
    return RedirectResponse(url=ziel, status_code=303)


@router.post("/freimarken/{server_id}/farmschutz/regeln")
async def freimarken_farmschutz_regeln(request: Request, server_id: int,
                                       db: Session = Depends(get_db)):
    """Die Schalter je Farmregel: schreibt die Liste farmschutz.regeln [R49, Bahn E].

    Eigene Route, weil es ein anderer Schreiber ist als der der Einstellungen (er setzt eine
    ganze Liste und nicht einen Skalar). Dieselben drei Tore davor (_fuer_schreiben).
    """
    current_user, server = _fuer_schreiben(request, db, server_id, "farmschutz")
    if current_user is None or server is None:
        return RedirectResponse(url="/login", status_code=303)
    ziel = "/freimarken/" + str(server_id) + "/farmschutz"
    form = await request.form()
    grund = str(form.get("grund") or "").strip()
    an = [schluessel[len("regel:"):] for schluessel, wert in form.multi_items()
          if schluessel.startswith("regel:") and str(wert) in {"on", "1", "true"}]
    try:
        ergebnis = freimarken_farmschutz_service.setze_regeln(
            server, an, stand=str(form.get("stand") or ""))
    except freimarken_service.FreimarkenFehler as problem:
        push_flash(request, str(problem), "error")
        return RedirectResponse(url=ziel, status_code=303)
    except (OSError, ValueError) as problem:
        push_flash(request, "Gespeichert wurde nichts: " + str(problem), "error")
        return RedirectResponse(url=ziel, status_code=303)
    teile = []
    if ergebnis["geschrieben"]:
        if ergebnis["eingeschaltet"]:
            teile.append("an: " + ", ".join(ergebnis["eingeschaltet"]))
        if ergebnis["ausgeschaltet"]:
            teile.append("aus: " + ", ".join(ergebnis["ausgeschaltet"]))
        if ergebnis["verworfen"]:
            teile.append("unbekannte Namen entfernt: " + ", ".join(ergebnis["verworfen"]))
    return _farmschutz_zurueck(
        request, ziel, ergebnis, "Regeln " + "; ".join(teile), grund, current_user, server,
        db, "[" + ", ".join(ergebnis["alt"]) + "]", "[" + ", ".join(ergebnis["neu"]) + "]",
        freimarken_farmschutz_service.PFAD_PROTOKOLL_REGELN)


@router.post("/freimarken/{server_id}/farmschutz/gebiete")
async def freimarken_farmschutz_gebiete(request: Request, server_id: int,
                                        db: Session = Depends(get_db)):
    """Die Liste der Farmgebiete (Name, Welt, Ecken) bearbeiten [R49, Bahn E]."""
    current_user, server = _fuer_schreiben(request, db, server_id, "farmschutz")
    if current_user is None or server is None:
        return RedirectResponse(url="/login", status_code=303)
    ziel = "/freimarken/" + str(server_id) + "/farmschutz"
    form = await request.form()
    grund = str(form.get("grund") or "").strip()
    namen = [str(w) for w in form.getlist("gebiet_name")]
    welten = [str(w) for w in form.getlist("gebiet_welt")]
    von = [str(w) for w in form.getlist("gebiet_von")]
    bis = [str(w) for w in form.getlist("gebiet_bis")]
    loeschen = {str(w) for w in form.getlist("loeschen")}
    if not (len(namen) == len(welten) == len(von) == len(bis)):
        push_flash(request, "Die Formulardaten sind unvollstaendig - bitte die Seite neu"
                   " laden.", "error")
        return RedirectResponse(url=ziel, status_code=303)
    gebiete = []
    try:
        for index, name in enumerate(namen):
            if str(index) in loeschen:
                continue
            if not name.strip() and not von[index].strip() and not bis[index].strip():
                continue    # die leere Zeile zum Anfuegen
            bezeichnung = "Gebiet \"" + name.strip() + "\""
            gebiete.append({
                "name": name, "welt": welten[index],
                "von": freimarken_farmschutz_service.parse_punkt(
                    von[index], bezeichnung + ", von", flach=True),
                "bis": freimarken_farmschutz_service.parse_punkt(
                    bis[index], bezeichnung + ", bis", flach=True)})
        alt = freimarken_farmschutz_service.lies_gebiete(server)
        ergebnis = freimarken_farmschutz_service.setze_gebiete(
            server, gebiete, stand=str(form.get("stand") or ""))
    except freimarken_service.FreimarkenFehler as problem:
        push_flash(request, str(problem), "error")
        return RedirectResponse(url=ziel, status_code=303)
    except (OSError, ValueError) as problem:
        push_flash(request, "Gespeichert wurde nichts: " + str(problem), "error")
        return RedirectResponse(url=ziel, status_code=303)
    return _farmschutz_zurueck(
        request, ziel, ergebnis, "Farmgebiete", grund, current_user, server, db,
        freimarken_farmschutz_service.gebiete_text(alt["gebiete"]),
        freimarken_farmschutz_service.gebiete_text(ergebnis["neu"]),
        freimarken_farmschutz_service.PFAD_PROTOKOLL_GEBIETE)


@router.post("/freimarken/{server_id}/{seite}")
async def freimarken_speichern(request: Request, server_id: int, seite: str,
                               db: Session = Depends(get_db)):
    # Stammdaten aendern ist Admin-Sache (Plan 12a.4) - lesen reicht hier nicht.
    current_user, server = _fuer_schreiben(request, db, server_id, seite)
    if current_user is None or server is None:
        return RedirectResponse(url="/login", status_code=303)

    ziel = "/freimarken/" + str(server_id) + "/" + seite
    form = await request.form()

    # Nur Felder mit dem Vorsatz sind Einstellungen. Alles andere ist Steuerung des
    # Formulars und darf nicht als Schluessel in der config.yml landen.
    werte = {schluessel[len("feld:"):]: str(wert)
             for schluessel, wert in form.items()
             if schluessel.startswith("feld:")}
    grund = str(form.get("grund") or "").strip()
    bestaetigt = str(form.get("sprung_bestaetigt") or "").strip() in {"1", "true", "on"}

    if not werte:
        push_flash(request, "Es war nichts zu speichern.", "info")
        return RedirectResponse(url=ziel, status_code=303)

    try:
        # [Q45] Die Datei der Seite (gegner.yml) - sonst die config.yml.
        ergebnis = freimarken_service.speichere(
            server, werte, sprung_bestaetigt=bestaetigt,
            datei=freimarken_service.datei_der_seite(freimarken_service.seite(seite)))
    except freimarken_service.FreimarkenFehler as problem:
        push_flash(request, str(problem), "error")
        return RedirectResponse(url=ziel, status_code=303)
    except (OSError, ValueError) as problem:
        push_flash(request, "Gespeichert wurde nichts: " + str(problem), "error")
        return RedirectResponse(url=ziel, status_code=303)

    if ergebnis["warte_auf_bestaetigung"]:
        # Die Rueckfrage. Sie kommt als Seite auf diese POST-Antwort und nicht ueber eine
        # Umleitung mit Sitzungszustand: Was der Nutzer eingetippt hat, reist in verborgenen
        # Feldern weiter. So gibt es keinen halben Vorgang, der in einer Sitzung liegen
        # bleibt, und zwei Leute koennen gleichzeitig verschiedene Werte bestaetigen.
        gesprungen = {eintrag["pfad"] for eintrag in ergebnis["spruenge"]}
        return templates.TemplateResponse(
            "freimarken_rueckfrage.html",
            build_context(request, current_user=current_user, server=server,
                          seiten=freimarken_service.seiten(), aktiv=seite,
                          inhalt={"seite": freimarken_service.seite(seite)},
                          spruenge=ergebnis["spruenge"],
                          andere=[eintrag for eintrag in ergebnis["aenderungen"]
                                  if eintrag["pfad"] not in gesprungen],
                          werte=werte, grund=grund),
        )

    # Es gibt genau EINEN Platz fuer eine Rueckmeldung (die Sitzung haelt einen Flash;
    # ein zweites push_flash im selben Durchlauf ueberschreibt das erste). Darum wird der
    # Satz zusammengesetzt und nicht in Teilen gemeldet - sonst verdeckt der letzte
    # Hinweis den wichtigsten.
    teile: list[str] = []
    art = "success"

    if ergebnis["geschrieben"]:
        # Protokoll VOR der Meldung und ohne Bedingung: Was geschrieben wurde, steht im
        # Buch, auch wenn daneben etwas schiefging. Plan 12a.2 Regel 3.
        audit_service.log_action(
            db,
            action=freimarken_service.AKTION_STAMMDATEN,
            user_id=current_user.id,
            server_id=server.id,
            details=freimarken_service.protokoll_text(ergebnis["aenderungen"], grund),
        )
        anzahl = len(ergebnis["aenderungen"])
        teile.append("Gespeichert: " + str(anzahl)
                     + (" Wert" if anzahl == 1 else " Werte") + " in "
                     + freimarken_service.PFAD_CONFIG + ".")
        if ergebnis["spruenge"]:
            teile.append("Die Bestaetigung fuer den grossen Sprung wurde mitgeschrieben.")
        teile.append("Wirksam wird das beim naechsten Start oder mit "
                     "/freimarken neuladen.")

    if ergebnis["gesperrt"]:
        # Ein gesperrtes Feld ist kein Fehler des Nutzers: Das Formular zeigt es, weil
        # eine gesperrte Einstellung mit Begruendung freundlicher ist als eine fehlende.
        # Geschrieben wird es nie.
        teile.append("Nicht aenderbar und darum uebergangen: "
                     + ", ".join(eintrag["pfad"] for eintrag in ergebnis["gesperrt"])
                     + ".")

    if ergebnis["unbekannt"]:
        # Ein Pfad, den die Datei nicht (mehr) hat - etwa nach einem Plugin-Update, das
        # einen Schluessel umbenannt hat, waehrend im Browser noch die alte Seite stand.
        # Der Dienst sammelt diese Pfade; sie nicht zu melden hiesse, den Nutzer "es hat
        # sich nichts geaendert" lesen zu lassen, wo in Wahrheit ein Name nicht mehr
        # stimmt - und dann sucht er den Fehler bei sich.
        art = "error"
        teile.append("Diese Einstellungen gibt es in der Datei nicht: "
                     + ", ".join(sorted(ergebnis["unbekannt"]))
                     + " - nichts davon wurde geschrieben. Lade die Seite neu;"
                     " womoeglich hat ein Plugin-Update den Namen geaendert.")

    if ergebnis.get("ohne_schluessel"):
        # Eine Luecke im Feldkatalog und keine des Nutzers - darum deutlich und rot.
        art = "error"
        teile.append("ACHTUNG: fuer "
                     + ", ".join(sorted(ergebnis["ohne_schluessel"]))
                     + " ist kein Bestaetigungsschluessel bekannt. Das Plugin wird diesen"
                     " Wert beim naechsten Start verwerfen.")

    if not teile:
        teile.append("Es hat sich nichts geaendert.")
        art = "info"

    push_flash(request, " ".join(teile), art)
    return RedirectResponse(url=ziel, status_code=303)


@router.get("/api/freimarken/{server_id}/{seite}")
def api_freimarken_seite(request: Request, server_id: int, seite: str,
                         db: Session = Depends(get_db)):
    """Derselbe Inhalt als JSON - fuer die KI-Werkzeuge und zum Nachsehen.

    Absichtlich dieselbe Rechtefrage wie die HTML-Seite: Ein API-Pfad, der mehr zeigt als
    die Seite, ist die Luecke, die niemand sucht. Der Unterschied ist nur die Antwort auf
    eine Absage - hier 403, dort eine Umleitung auf /login.
    """
    current_user = _require_stufe(request, db, UserRole.MODERATOR.value)
    if current_user is None:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED,
                            detail="Not authenticated")

    server = _server_oder_404(db, server_id)
    if not can_view_server(db, current_user, server):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")
    if freimarken_service.seite(seite) is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Unknown page")

    try:
        return freimarken_service.felder_der_seite(server, seite)
    except freimarken_service.FreimarkenFehler as problem:
        raise HTTPException(status_code=status.HTTP_409_CONFLICT,
                            detail=str(problem)) from problem
    except (OSError, ValueError) as problem:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND,
                            detail="Keine Freimarken-Konfiguration auf diesem Server"
                            ) from problem
