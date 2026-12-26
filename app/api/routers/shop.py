"""Shop und Bestellungen im Manager (Plan 12b.7).

EIGENE PFADE /shop UND /bestellungen und nicht unter /freimarken/<id>/...: Jene Seiten
gehoeren je einem Server, der Shop gehoert dem ganzen Netz. Unter /freimarken stiessen
sie ausserdem auf die allgemeine Route /freimarken/{server_id}/{seite}, die mit einer
Ganzzahl im Pfad rechnet.

RECHTE
* /shop - Sortiment, Preise, Rechte je Artikel, Schalter, Testmail - nur Super-Admin.
  Hier entsteht, was Spieler bezahlen und was der Manager danach in die Konsole sendet.
* /bestellungen lesen ab Admin. Zahlung bestaetigen, stornieren und erneut versuchen
  (auch die Stornomail) nur Super-Admin: Die Bestaetigung ist der Ausloeser einer
  Goldmark-Buchung (Plan 12a.4).

Die Tore stehen in DIESEM Modul und rufen get_current_user_from_session - die
Waechterprobe tests/test_login_barrier.py verfolgt nur Helfer des eigenen Moduls.
Kein Formular sendet etwas: Mail, ntfy und Konsole laufen aus dem Takt.
"""
from __future__ import annotations

from fastapi import APIRouter, Depends, HTTPException, Request, status
from fastapi.responses import HTMLResponse, RedirectResponse, Response
from sqlalchemy.orm import Session
from starlette.concurrency import run_in_threadpool

from app.core.constants import UserRole
from app.core.permissions import has_minimum_role
from app.db.session import get_db
from app.models.user import User
from app.services import (audit_service, meldung_service, paypal_service, shop_service,
                          shop_takt_service, zahlung_takt_service)
from app.services import spielerseite_db_service as sdb
from app.services.auth_service import get_current_user_from_session
from app.web.routes.pages import build_context, push_flash, templates

router = APIRouter(include_in_schema=False)


def _tor(request: Request, db: Session, mindestens: str) -> User | None:
    """``None`` heisst "nicht angemeldet" (Umleitung auf /login), 403 "zu niedrige Rolle"."""
    user = get_current_user_from_session(request, db)
    if user is None:
        return None
    if not has_minimum_role(user.role, mindestens):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Forbidden")
    return user


def _fuer_shop(request: Request, db: Session) -> User | None:
    """Das Tor der Shop-Pflege: nur Super-Admin."""
    return _tor(request, db, UserRole.SUPER_ADMIN.value)


def _fuer_bestellungen(request: Request, db: Session) -> User | None:
    """Das Tor der Bestellliste: lesen ab Admin."""
    return _tor(request, db, UserRole.ADMIN.value)


def _zurueck(request: Request, satz: str, art: str, ziel: str = "/shop") -> RedirectResponse:
    push_flash(request, satz, art)
    return RedirectResponse(url=ziel, status_code=303)


# ------------------------------------------------------------------- /shop

@router.get("/shop", response_class=HTMLResponse)
def shop_seite(request: Request, db: Session = Depends(get_db)):
    current_user = _fuer_shop(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)

    einstellungen = None
    sortiment: list[dict] = []
    impressum = ""
    db_fehler = ""
    gesaet = 0
    try:
        # Die Werksvorgabe kommt NUR in ein leeres Sortiment (Vertrag Abschnitt 2).
        shop_service.stelle_einstellungen_sicher()
        gesaet = shop_service.saeen_wenn_leer()
        einstellungen = shop_service.lies_shop_einstellungen()
        sortiment = shop_service.lies_sortiment()
        impressum = shop_service.lies_impressum()
    except (sdb.SpielerseiteDbFehler, shop_service.ShopFehler) as fehler:
        db_fehler = str(fehler)

    for artikel in sortiment:
        artikel["preis_text"] = shop_service.betrag_text(artikel.get("preis_cent")).replace(
            " EUR", "")

    return templates.TemplateResponse(
        "shop.html",
        build_context(
            request, current_user=current_user, page_title="Shop",
            impressum=impressum, impressum_hoechstens=shop_service.IMPRESSUM_HOECHSTENS,
            einstellungen=einstellungen or {}, sortiment=sortiment, db_fehler=db_fehler,
            gesaet=gesaet, arten=shop_service.ARTEN, stufen=_stufen(),
            fassungen=shop_service.fassungen(),
            fassung_gilt=shop_service.fassung_gilt((einstellungen or {}).get("fassung")),
            meldeweg=meldung_service.einstellungen(db),
            paypal=paypal_service.einstellungen(db),
            paypal_fassung=paypal_service.kennt_checkout((einstellungen or {}).get("fassung")),
            paypal_stoerung=zahlung_takt_service.stoerung(),
            server_liste=shop_service.freimarken_server(db),
            shop_server=shop_service.shop_server(db), takt_an=shop_service.takt_an(db),
            bericht=shop_takt_service.letzter_bericht(),
            betrag=shop_service.betrag_text),
    )


def _stufen() -> list[str]:
    try:
        return shop_service.stufen()
    except shop_service.ShopFehler:
        return []


@router.post("/shop/einstellungen")
async def shop_einstellungen_speichern(request: Request, db: Session = Depends(get_db)):
    current_user = _fuer_shop(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    form = await request.form()
    werte = {feld: str(form.get(feld) or "") for feld in (
        "offen", "paypal_link", "bearbeitungszeit", "monatskosten", "max_offene",
        "kaffee_min", "kaffee_max", "fassung", "betreiber_name", "betreiber_anschrift",
        "betreiber_mail", "betreiber_telefon")}
    try:
        # IM FADENVORRAT, wie jeder Satz an die Seiten-DB aus einer async-Route: Haengt sie,
        # wartete hier sonst jede andere Seite mit (Aufbau- und Antwortfrist je Satz).
        gespeichert = await run_in_threadpool(shop_service.speichere_shop_einstellungen,
                                              werte)
    except (shop_service.ShopFehler, sdb.SpielerseiteDbFehler) as fehler:
        return _zurueck(request, str(fehler), "error")
    # Keine Betreiberangaben ins Audit - Anschrift und Mail sind Personendaten.
    audit_service.log_action(
        db, action=shop_service.AKTION_EINSTELLUNGEN, user_id=current_user.id,
        details=("offen=" + str(gespeichert["offen"]) + " fassung="
                 + (gespeichert["fassung"] or "-") + " max_offene="
                 + str(gespeichert["max_offene"])))
    return _zurueck(request, "Shop-Einstellungen gespeichert.", "success")


@router.post("/shop/impressum")
async def shop_impressum_speichern(request: Request, db: Session = Depends(get_db)):
    current_user = _fuer_shop(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    form = await request.form()
    try:
        await run_in_threadpool(shop_service.speichere_impressum,
                                str(form.get("impressum") or ""))
    except (shop_service.ShopFehler, sdb.SpielerseiteDbFehler) as fehler:
        return _zurueck(request, str(fehler), "error")
    audit_service.log_action(db, action=shop_service.AKTION_EINSTELLUNGEN,
                             user_id=current_user.id, details="impressum")
    return _zurueck(request, "Impressum gespeichert.", "success")


@router.post("/shop/artikel")
async def shop_artikel_speichern(request: Request, db: Session = Depends(get_db)):
    current_user = _fuer_shop(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    form = await request.form()
    werte = {feld: str(form.get(feld) or "") for feld in (
        "artikel", "art", "name", "inhalt", "preis", "goldmark", "tage", "stufe", "rechte",
        "verschenkbar", "aktiv", "reihenfolge")}
    neu = str(form.get("neu") or "") == "1"
    try:
        # Ein Weltrecht wird beim SPEICHERN gegen die Welten mit premium: true des
        # Shop-Servers gehalten - nicht beim Freischalten, sonst hinge die Lieferung am
        # Lesen der config.yml. Im Fadenvorrat: Seiten-DB UND die config.yml (womoeglich
        # auf einer Freigabe) hielten sonst die Ereignisschleife an. db wird dabei nur
        # nacheinander benutzt.
        gespeichert = await run_in_threadpool(
            lambda: shop_service.speichere_artikel(
                werte, neu=neu, premiumwelten=lambda: shop_service.premium_welten(db)))
    except (shop_service.ShopFehler, sdb.SpielerseiteDbFehler) as fehler:
        return _zurueck(request, str(fehler), "error")
    audit_service.log_action(
        db, action=shop_service.AKTION_SORTIMENT, user_id=current_user.id,
        details=(("angelegt: " if neu else "geändert: ") + gespeichert["artikel"] + " "
                 + gespeichert["art"] + " " + str(gespeichert["preis_cent"]) + " Cent"
                 + (" rechte=" + gespeichert["rechte"] if gespeichert["rechte"] else "")
                 + " aktiv=" + str(gespeichert["aktiv"])))
    return _zurueck(request, "Artikel " + gespeichert["artikel"] + " gespeichert.", "success")


@router.post("/shop/qr")
async def shop_qr_hochladen(request: Request, db: Session = Depends(get_db)):
    current_user = _fuer_shop(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    form = await request.form()
    datei = form.get("qr")
    if datei is None or not hasattr(datei, "read"):
        return _zurueck(request, "Es kam keine Datei an.", "error")
    # Eine Bytegrenze ueber dem Erlaubten lesen: So faellt eine zu grosse Datei auf,
    # ohne dass sie ganz im Speicher landet.
    daten = await datei.read(shop_service.QR_HOECHSTENS + 1)
    try:
        await run_in_threadpool(shop_service.setze_qr, daten)
    except (shop_service.ShopFehler, sdb.SpielerseiteDbFehler) as fehler:
        return _zurueck(request, str(fehler), "error")
    audit_service.log_action(db, action=shop_service.AKTION_EINSTELLUNGEN,
                             user_id=current_user.id,
                             details="qr: " + str(len(daten)) + " Bytes")
    return _zurueck(request, "QR-Bild gespeichert.", "success")


@router.get("/shop/qr.png")
def shop_qr_bild(request: Request, db: Session = Depends(get_db)):
    current_user = _fuer_shop(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    try:
        daten = shop_service.lies_qr()
    except sdb.SpielerseiteDbFehler:
        daten = None
    if daten is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Not found")
    return Response(content=daten, media_type="image/png",
                    headers={"Cache-Control": "no-store",
                             "X-Content-Type-Options": "nosniff"})


@router.post("/shop/takt")
async def shop_takt_schalten(request: Request, db: Session = Depends(get_db)):
    current_user = _fuer_shop(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    form = await request.form()
    try:
        shop_service.setze_shop_server(db, str(form.get("server_id") or ""))
    except shop_service.ShopFehler as fehler:
        return _zurueck(request, str(fehler), "error")
    an = str(form.get("takt_an") or "") == "true"
    shop_service.setze_takt(db, an)
    audit_service.log_action(db, action=shop_service.AKTION_EINSTELLUNGEN,
                             user_id=current_user.id,
                             details="takt=" + ("an" if an else "aus") + " server="
                                     + (str(form.get("server_id") or "") or "-"))
    return _zurueck(request, "Takt " + ("eingeschaltet" if an else "ausgeschaltet") + ".",
                    "success")


@router.post("/shop/paypal/zugang")
async def shop_paypal_zugang(request: Request, db: Session = Depends(get_db)):
    """PayPal-Zugangsdaten speichern oder entfernen. Danach ist Checkout aus."""
    current_user = _fuer_shop(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    form = await request.form()
    ziel = "/shop#paypal-checkout"
    entfernen = str(form.get("loeschen") or "") == "1"
    # Ein neues Secret zur selben App geht immer - ist das alte gesperrt, haengt genau davon ab,
    # dass eine laufende Zahlung zu Ende kommt.
    dieselbe = not entfernen and str(form.get("client_id") or "").strip() == (
        paypal_service.einstellungen(db)["client_id"])
    if not dieselbe and zahlung_takt_service.geld_unterwegs(db):
        return _zurueck(request, "Gerade läuft noch eine Zahlung über PayPal. Wechsle das Konto "
                                 "erst, wenn sie abgeschlossen ist.", "error", ziel)
    try:
        if entfernen:
            paypal_service.loesche_zugang(db)
        else:
            paypal_service.setze_zugang(db, str(form.get("client_id") or ""),
                                        str(form.get("geheimnis") or ""))
    except paypal_service.PayPalFehler as fehler:
        return _zurueck(request, str(fehler), "error", ziel)
    if not dieselbe:
        zahlung_takt_service.beende_offene(db)
    audit_service.log_action(db, action=shop_service.AKTION_EINSTELLUNGEN,
                             user_id=current_user.id, details="paypal-zugang "
                             + ("entfernt" if entfernen else "geändert"))
    return _zurueck(request, "PayPal-Zugang entfernt. Käufer zahlen wieder über den Link."
                    if entfernen else "PayPal-Zugang gespeichert. Prüfe ihn jetzt.",
                    "success", ziel)


@router.post("/shop/paypal/pruefen")
async def shop_paypal_pruefen(request: Request, db: Session = Depends(get_db)):
    current_user = _fuer_shop(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    try:
        await run_in_threadpool(paypal_service.pruefe_zugang, db)
    except paypal_service.PayPalFehler as fehler:
        return _zurueck(request, str(fehler), "error", "/shop#paypal-checkout")
    return _zurueck(request, "PayPal nimmt den Zugang an. Du kannst PayPal Checkout jetzt "
                             "einschalten.", "success", "/shop#paypal-checkout")


@router.post("/shop/paypal/schalter")
async def shop_paypal_schalter(request: Request, db: Session = Depends(get_db)):
    """Ein und aus. Wer einschaltet, mit dessen Recht schaltet der Takt danach frei."""
    current_user = _fuer_shop(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    form = await request.form()
    an = str(form.get("an") or "") == "1"
    try:
        paypal_service.schalte(db, an, current_user.id)
    except paypal_service.PayPalFehler as fehler:
        return _zurueck(request, str(fehler), "error", "/shop#paypal-checkout")
    audit_service.log_action(db, action=shop_service.AKTION_EINSTELLUNGEN,
                             user_id=current_user.id,
                             details="paypal-checkout=" + ("an" if an else "aus"))
    return _zurueck(request, "PayPal Checkout ist an." if an else
                    "PayPal Checkout ist aus. Käufer zahlen wieder über den Link.", "success",
                    "/shop#paypal-checkout")


@router.post("/shop/meldeweg/test")
async def shop_meldeweg_test(request: Request, db: Session = Depends(get_db)):
    current_user = _fuer_shop(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    form = await request.form()
    try:
        satz = meldung_service.starte_test(str(form.get("art") or ""))
    except meldung_service.MeldewegFehler as fehler:
        return _zurueck(request, str(fehler), "error")
    return _zurueck(request, satz, "info")


# ------------------------------------------------------------------- /bestellungen

@router.get("/bestellungen", response_class=HTMLResponse)
def bestellungen_seite(request: Request, db: Session = Depends(get_db)):
    current_user = _fuer_bestellungen(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    alle = str(request.query_params.get("alle") or "") == "1"
    belege = shop_service.liste_belege(db, nur_offene=not alle)
    paypal_an = paypal_service.ist_an(db)
    return templates.TemplateResponse(
        "bestellungen.html",
        build_context(request, current_user=current_user, page_title="Bestellungen",
                      belege=belege, alle=alle, stand=shop_service.stand,
                      betrag=shop_service.betrag_text, art_name=shop_service.art_name,
                      grenze_versuche=shop_takt_service.GRENZE_VERSUCHE,
                      darf_bestaetigen=(current_user.role == UserRole.SUPER_ADMIN.value),
                      takt_an=shop_service.takt_an(db), paypal_an=paypal_an,
                      checkout={b.nummer for b in belege
                                if paypal_an and paypal_service.kennt_checkout(b.fassung)},
                      zahlungen=zahlung_takt_service.letzte_zahlungen(
                          db, [b.nummer for b in belege]),
                      abweichung=zahlung_takt_service.VORSATZ_ABWEICHUNG,
                      erklaerungen=shop_service.liste_erklaerungen(db)),
    )


async def _nummer(request: Request) -> str:
    form = await request.form()
    return str(form.get("nummer") or "").strip().upper()


@router.post("/bestellungen/bezahlt")
async def bestellung_bezahlt(request: Request, db: Session = Depends(get_db)):
    current_user = _fuer_shop(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    nummer = await _nummer(request)
    # IM FADENVORRAT, wie storniere: Sie wartet am selben Schloss.
    ok, satz = await run_in_threadpool(shop_service.bestaetige_zahlung, db, nummer,
                                       current_user.id)
    if ok:
        audit_service.log_action(db, action=shop_service.AKTION_ZAHLUNG,
                                 user_id=current_user.id, details="bezahlt: " + nummer)
    return _zurueck(request, satz, "success" if ok else "error", "/bestellungen")


@router.post("/bestellungen/zahlung-zulassen")
async def bestellung_zahlung_zulassen(request: Request, db: Session = Depends(get_db)):
    """Die Bestellung weicht vom Sortiment ab - der Betreiber laesst die Zahlung trotzdem zu."""
    current_user = _fuer_shop(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    nummer = await _nummer(request)
    ok, satz = zahlung_takt_service.lasse_zu(db, nummer)
    if ok:
        audit_service.log_action(db, action=shop_service.AKTION_ZAHLUNG,
                                 user_id=current_user.id,
                                 details="Zahlung trotz Abweichung zugelassen: " + nummer)
    return _zurueck(request, satz, "success" if ok else "error", "/bestellungen")


@router.post("/bestellungen/zahlung-geklaert")
async def bestellung_zahlung_geklaert(request: Request, db: Session = Depends(get_db)):
    current_user = _fuer_shop(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    nummer = await _nummer(request)
    ok, satz = zahlung_takt_service.geklaert(db, nummer)
    if ok:
        audit_service.log_action(db, action=shop_service.AKTION_ZAHLUNG,
                                 user_id=current_user.id, details="Zahlung geklärt: " + nummer)
    return _zurueck(request, satz, "success" if ok else "error", "/bestellungen")


@router.post("/bestellungen/storniert")
async def bestellung_storniert(request: Request, db: Session = Depends(get_db)):
    current_user = _fuer_shop(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    nummer = await _nummer(request)
    # IM FADENVORRAT: storniere wartet an SCHLOSS_VERTRAG, solange der Takt die
    # Vertragsbestaetigung sendet (SMTP, Frist je Schritt). Hier in der Ereignisschleife
    # gewartet, stuenden so lange alle Seiten und Konsolen.
    ok, satz = await run_in_threadpool(shop_service.storniere, db, nummer, current_user.id)
    if ok:
        audit_service.log_action(db, action=shop_service.AKTION_STORNO,
                                 user_id=current_user.id, details="storniert: " + nummer)
    return _zurueck(request, satz, "success" if ok else "error", "/bestellungen")


@router.post("/bestellungen/zuruecknehmen")
async def bestellung_zuruecknehmen(request: Request, db: Session = Depends(get_db)):
    """Die Leistung einer Mitgliedschaft zuruecknehmen (Widerruf, Kuendigung,
    Rueckbuchung) - neues Ende je Knoten ohne diesen Beleg, Beleg <nummer>-R."""
    from app.services import shop_takt_service

    current_user = _fuer_shop(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    nummer = await _nummer(request)
    ok, satz = await run_in_threadpool(shop_takt_service.nimm_zurueck, db, nummer,
                                       current_user.id)
    return _zurueck(request, satz, "success" if ok else "error", "/bestellungen")


@router.post("/bestellungen/erneut")
async def bestellung_erneut(request: Request, db: Session = Depends(get_db)):
    current_user = _fuer_shop(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    nummer = await _nummer(request)
    # Der Klickende wird Bestaetiger: Mit seiner user_id sendet der Takt danach.
    ok, satz = shop_service.erneut_versuchen(db, nummer, current_user.id)
    if ok:
        audit_service.log_action(db, action=shop_service.AKTION_ZAHLUNG,
                                 user_id=current_user.id, details="erneut: " + nummer)
    return _zurueck(request, satz, "success" if ok else "error", "/bestellungen")


@router.post("/bestellungen/gruss")
async def bestellung_gruss(request: Request, db: Session = Depends(get_db)):
    """Den Gruss eines Geschenks streichen (vor der Freischaltung)."""
    current_user = _fuer_shop(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    nummer = await _nummer(request)
    ok, satz = shop_service.entferne_gruss(db, nummer)
    if ok:
        audit_service.log_action(db, action="shop.gruss", user_id=current_user.id,
                                 details="Gruss gestrichen: " + nummer)
    return _zurueck(request, satz, "success" if ok else "error", "/bestellungen")


@router.post("/bestellungen/stornomail")
async def bestellung_stornomail(request: Request, db: Session = Depends(get_db)):
    """Eine aufgegebene Stornomail noch einmal versuchen - senden wird sie der Takt."""
    current_user = _fuer_shop(request, db)
    if current_user is None:
        return RedirectResponse(url="/login", status_code=303)
    nummer = await _nummer(request)
    ok, satz = shop_service.stornomail_erneut(db, nummer)
    if ok:
        audit_service.log_action(db, action=shop_service.AKTION_STORNO,
                                 user_id=current_user.id, details="stornomail erneut: " + nummer)
    return _zurueck(request, satz, "success" if ok else "error", "/bestellungen")
