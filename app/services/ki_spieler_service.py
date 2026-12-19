"""Der Kern der Spieler-Auskunft: Schranken, Anfrage, Antwortpruefung, Buchung.

docs/entwurf_ki_assistent.md Abschnitte 5, 6 und 10 (R56, eingefroren). Der Takt
(ki_spieler_takt_service) liest die Fragen beider Kanaele und ruft hier; dieser Dienst
spricht mit keiner Datenbank der Seite oder des Plugins ausser fuer zwei Leseanfragen
(Mitgliederspiegel, Spielernamen).

BEWUSST NEBEN ai_service.frage(): Jene verlangt einen Manager-``User`` mit Rolle und stellt
den Server-Admin-Auftrag voran. Gemeinsam genutzt werden der Anbieter, das Budget
(``pruefe_deckel_und_reserviere``/``buche_ab``) und ai_privacy_service.

SCHRANKEN in der Reihenfolge von Abschnitt 5 - alle laufen, bevor Geld fliesst:

1. Schalter: ``ai.aktiv``, Funktion ``spieler_assistent``, Kanal Seite/Chat -> ``geschlossen``.
2. Laenge: Seite 500, Chat 200 Zeichen.
3. Abklingzeit: Chat 30 s (die Seite hat ihre Bremse je Adresse).
4. Je Spieler und Kalendertag (Europe/Berlin), beide Kanaele zusammen: 20, Mitglieder 40
   -> ``tagesgrenze``.
5. Alle Spieler je Tag: 1.000 -> ``alle_grenze``.
6./7. Unterdeckel der Funktion (25 $) und Monatsdeckel (200 $) -> ``pause``.

Eine zu lange Frage oder eine zu schnelle zweite im Chat kommt am Manager nur an, wenn
Seite oder Plugin ihre eigene Vorabpruefung umgangen haben. 10.4 hat dafuer keinen
Zustand; sie wird ``stoerung`` (zaehlt nicht, kein Aufruf).

GEZAEHLT wird nach UUID in den Fragen, die der Manager entschieden hat
(``ki_spieler_vorgaenge``, beide Kanaele), nach den Regeln aus 10.4 - nicht ueber
``ai_usages``: ``pruefe_erlaubt`` lehnt jede Rolle unter Moderator ab, und
``aufrufe_seit(None)`` liefert 0. Eine Frage, deren Aufruf gerade laeuft (``in_arbeit``),
zaehlt vorlaeufig mit. Massgeblich ist der Tag der FRAGE (``gestellt_am``).

WAS HINAUSGEHT (6.3): allein der Fragetext - Steuerzeichen und spitze Klammern ersetzt,
Namen bekannter Spieler als ganze Woerter zu "ein Spieler" (ausser Woertern, die im
Wissenspaket vorkommen: ein Spieler namens "Markt" verstuemmelte sonst jede Frage), dann
``saeubere`` (IPs, Geheimnisse). Kein Name, keine UUID, kein Rang, kein Kontostand.

DIE ANFRAGE ist modellneutral fuer Haiku 5.5 und Sonnet 5.5: nie ``thinking``,
``output_config.effort`` immer ausdruecklich ``low``, kein ``tools``/``tool_choice``,
keine Vorbefuellung des Assistenten, strukturierte Ausgabe ueber ``output_config.format``.
Der Kanal steht HINTER der Cache-Marke als ``<kanal>`` im Nutzerzug - der Praefix bis zur
Marke ist fuer Seite und Chat byte-gleich.
"""
from __future__ import annotations

import json
import re
from dataclasses import dataclass
from datetime import datetime, timedelta, timezone
from typing import Any
from zoneinfo import ZoneInfo

from sqlalchemy import func, select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session

from app.models.ki_spieler_vorgang import KiSpielerVorgang

FUNKTION = "spieler_assistent"
ZONE = ZoneInfo("Europe/Berlin")

# Die Zustaende aus 10.4 - und was gegen die Tagesgrenze zaehlt.
ZUSTAENDE = ("beantwortet", "fremd", "abgelehnt", "tagesgrenze", "alle_grenze", "pause",
             "geschlossen", "zu_lang", "stoerung")
ZAEHLEND = frozenset({"beantwortet", "fremd", "abgelehnt"})
IN_ARBEIT = "in_arbeit"

KANAELE = ("seite", "chat")
LAENGE_FRAGE = {"seite": 500, "chat": 200}
LAENGE_ANTWORT = {"seite": 1200, "chat": 350}
SEITEN_HOECHSTENS = {"seite": 3, "chat": 1}
ABKLINGZEIT_CHAT = timedelta(seconds=30)

MAX_TOKENS = 2048
EFFORT = "low"
ZEITLIMIT_SEKUNDEN = 30.0

# Strukturierte Ausgabe - so schlicht wie das Beispiel der Dokumentation, ohne Laengen und
# ohne enum: Was die API davon annimmt, ist gegen die echte API noch UNGEPRUEFT (Schritt 8).
# Die Laengen setzt der Manager selbst durch (6.2).
AUSGABESCHEMA: dict = {
    "type": "object",
    "properties": {
        "thema": {"type": "string"},
        "antwort": {"type": "string"},
        "seiten": {"type": "array", "items": {"type": "string"}},
    },
    "required": ["thema", "antwort", "seiten"],
    "additionalProperties": False,
}

# Rueckfall, falls die strukturierte Ausgabe nicht greift (6.2): der vorhandene Marker.
ABLEHNUNG = "THEMA_ABGELEHNT"

MUSTER_SEITE = re.compile(r"[a-z0-9-]{1,64}")
# Die Fragenummern. Seite: TEXT bis 16 Zeichen (die Seite vergibt "KI-" und 8 Zeichen) -
# nie als Zahl behandelt. Chat: BIGINT des Plugins (10.2), nur ASCII-Ziffern - str.isdigit
# naehme auch "²". Geprueft wird, BEVOR eine Nummer irgendwo eingesetzt wird.
MUSTER_NUMMER = {"seite": re.compile(r"[A-Za-z0-9-]{1,16}"),
                 "chat": re.compile(r"[0-9]{1,19}")}
_STEUERZEICHEN = re.compile(r"[\u0000-\u0008\u000b-\u001f\u007f-\u009f​-‏"
                            r"  ‪-‮⁠-⁤﻿]")
_FARBCODE = re.compile(r"[§&][0-9a-fk-orx]", re.IGNORECASE)
_TAG = re.compile(r"<[^<>]*>")
_URL = re.compile(r"(?i)\b(?:https?://|ftp://|www\.)\S+|\b[a-z0-9-]+(?:\.[a-z0-9-]+)*"
                  r"\.(?:de|com|net|org|eu|io|gg|me|info|xyz|ru|cn)\b(?:/\S*)?")
_WORT = re.compile(r"[A-Za-z0-9_]{3,16}")
_SATZENDE = re.compile(r"[.!?…](?=\s|$)")


class KiSpielerFehler(Exception):
    """Ein interner Fehler der Auskunft - der Spieler liest "stoerung"."""


def nummer_gueltig(kanal: str, nummer: Any) -> bool:
    """Folgt die Nummer dem festen Muster ihres Kanals? (Seite Text, Chat Ziffern)"""
    muster = MUSTER_NUMMER.get(kanal)
    return muster is not None and isinstance(nummer, str) and bool(muster.fullmatch(nummer))


@dataclass(frozen=True)
class Frage:
    kanal: str
    server_id: int
    nummer: str
    spieler: str
    text: str
    gestellt_am: datetime


@dataclass(frozen=True)
class Ergebnis:
    zustand: str
    antwort: str = ""
    seiten: tuple[str, ...] = ()


@dataclass
class Aufruf:
    """Was ein Faden braucht, um EINE Anfrage zu stellen - ohne Datenbanksitzung."""
    frage: Frage
    vorgang_id: int
    buchung: int
    modell: str
    anfrage: Any
    ergebnis: Any = None
    fehler: str = ""


# --------------------------------------------------------------- Zeit und Zaehlen

def utc(wert: datetime | None) -> datetime | None:
    if wert is None:
        return None
    return wert.replace(tzinfo=timezone.utc) if wert.tzinfo is None else wert.astimezone(
        timezone.utc)


def tag_grenzen(zeit: datetime) -> tuple[datetime, datetime]:
    """Anfang und Ende (UTC) des Kalendertags in Europe/Berlin, in den ``zeit`` faellt."""
    ortszeit = utc(zeit).astimezone(ZONE)
    morgen = ortszeit.date() + timedelta(days=1)
    # Mitternacht ist in Berlin nie mehrdeutig (umgestellt wird um 2 bzw. 3 Uhr); ein Tag
    # hat darum 23, 24 oder 25 Stunden - nicht "Anfang plus 24 h".
    anfang = datetime(ortszeit.year, ortszeit.month, ortszeit.day, tzinfo=ZONE)
    ende = datetime(morgen.year, morgen.month, morgen.day, tzinfo=ZONE)
    return anfang.astimezone(timezone.utc), ende.astimezone(timezone.utc)


def zaehle_spieler(db: Session, spieler: str, zeit: datetime) -> int:
    """Zaehlende Fragen dieses Spielers am Kalendertag von ``zeit`` - beide Kanaele."""
    anfang, ende = tag_grenzen(zeit)
    return int(db.scalar(select(func.count(KiSpielerVorgang.id)).where(
        KiSpielerVorgang.spieler == spieler, KiSpielerVorgang.zaehlt.is_(True),
        KiSpielerVorgang.gestellt_am >= anfang, KiSpielerVorgang.gestellt_am < ende)) or 0)


def zaehle_alle(db: Session, zeit: datetime) -> int:
    anfang, ende = tag_grenzen(zeit)
    return int(db.scalar(select(func.count(KiSpielerVorgang.id)).where(
        KiSpielerVorgang.zaehlt.is_(True),
        KiSpielerVorgang.gestellt_am >= anfang, KiSpielerVorgang.gestellt_am < ende)) or 0)


def ist_mitglied(spieler: str, *, jetzt: datetime | None = None) -> bool:
    """Laufende Mitgliedsstufe (10.6): eine Zeile in ``mitglieder_spiegel`` mit ``bis`` in
    der Zukunft. Selbst geprueft - der Spiegel wird nur geraeumt, wenn der Shop-Takt laeuft.
    Nicht lesbar: kein Mitglied (die kleinere Grenze ist die sichere Seite)."""
    from app.services import spielerseite_db_service as sdb

    try:
        zeilen = sdb.lies("SELECT stufe, bis FROM mitglieder_spiegel WHERE spieler = :spieler",
                          {"spieler": spieler}, grenze=1)
    except sdb.SpielerseiteDbFehler:
        return False
    bezug = utc(jetzt) or datetime.now(timezone.utc)
    for zeile in zeilen:
        bis = sdb.als_zeit(zeile.get("bis"))
        if zeile.get("stufe") and bis is not None and bis > bezug:
            return True
    return False


def mitglieds_abweichungen(server, *, jetzt: datetime | None = None) -> list[dict]:
    """Wo Plugin und Manager verschieden sehen, wer Mitglied ist (10.6: gemeldet, nicht
    verdeckt). Fuer die Oberflaeche; aendert nichts.

    Plugin: laufende Stufenknoten ``freimarken.mitgliedsstufe.<stufe>`` in
    ``mitgliedsrechte`` (nur SELECT) - daraus rechnet ``Mitgliedsfrage`` die Vorabpruefung
    im Spiel. Manager: ``mitglieder_spiegel`` mit ``bis`` in der Zukunft. Typischer Fall
    einer Abweichung: eine an der Konsole VON HAND gesetzte Stufe (``freimarken mitglied
    setze ... freimarken.mitgliedsstufe.<stufe> ...``) - die kennt der Manager nicht, und es
    gilt der Manager (20 statt 40). Ebenso ein Spiegel, der hinterherhinkt, weil der
    Shop-Takt aus ist. Je Eintrag: ``{"spieler", "plugin", "manager"}`` (Stufe oder None).
    Wirft FreimarkenDbFehler bzw. SpielerseiteDbFehler, wenn eine Seite nicht lesbar ist.
    """
    from app.services import freimarken_db_service as fdb
    from app.services import freimarken_mitglied_service as fms
    from app.services import spielerseite_db_service as sdb

    bezug = utc(jetzt) or datetime.now(timezone.utc)
    plugin: dict[str, str] = {}
    for z in fdb.frage(server, "SELECT spieler, knoten, bis FROM mitgliedsrechte "
                               "WHERE knoten LIKE :vorsilbe",
                       {"vorsilbe": fms.VORSILBE_STUFE + "%"}, grenze=5000):
        bis = sdb.als_zeit(z.get("bis"))
        if bis is not None and bis > bezug:
            stufe = str(z.get("knoten") or "")[len(fms.VORSILBE_STUFE):]
            alt = plugin.get(str(z["spieler"]))
            plugin[str(z["spieler"])] = min(stufe, alt) if alt else stufe
    manager: dict[str, str] = {}
    for z in sdb.lies("SELECT spieler, stufe, bis FROM mitglieder_spiegel", grenze=5000):
        bis = sdb.als_zeit(z.get("bis"))
        if bis is not None and bis > bezug and z.get("stufe"):
            manager[str(z["spieler"])] = str(z["stufe"])
    return [{"spieler": s, "plugin": plugin.get(s), "manager": manager.get(s)}
            for s in sorted(set(plugin) | set(manager))
            if (s in plugin) != (s in manager)]


# ----------------------------------------------------------------- Schranken

def werte(einstellungen: dict) -> dict:
    """Die Werte der Auskunft aus ``hole_einstellungen`` - mit den Vorgaben aus 10.7."""
    from app.services.ai_settings_service import SPIELER_GRENZEN, SPIELER_SCHALTER

    eigene = dict(einstellungen.get("spieler_assistent") or {})
    for name, vorgabe in SPIELER_SCHALTER.items():
        eigene.setdefault(name, vorgabe)
    for name, (vorgabe, _, _) in SPIELER_GRENZEN.items():
        eigene.setdefault(name, vorgabe)
    return eigene


def funktion_an(einstellungen: dict) -> bool:
    return bool(einstellungen.get("aktiv")) and bool(
        (einstellungen.get("funktionen") or {}).get(FUNKTION, False))


def kanal_an(einstellungen: dict, kanal: str) -> bool:
    return funktion_an(einstellungen) and bool(werte(einstellungen).get("kanal_" + kanal))


def schranke(db: Session, frage: Frage, einstellungen: dict, *,
             mitglied: bool | None = None) -> str | None:
    """Die Schranken 1-5 aus Abschnitt 5. Rueckgabe: der Zustand der Absage - oder None.

    Die Deckel (6/7) prueft ``reserviere_aufruf`` unter der Buchungssperre.
    """
    if not kanal_an(einstellungen, frage.kanal):
        return "geschlossen"
    if len(frage.text or "") > LAENGE_FRAGE.get(frage.kanal, 0) or not (frage.text or "").strip():
        return "stoerung"
    if frage.kanal == "chat":
        zuletzt = db.scalar(select(func.max(KiSpielerVorgang.gestellt_am)).where(
            KiSpielerVorgang.kanal == "chat", KiSpielerVorgang.spieler == frage.spieler,
            KiSpielerVorgang.zaehlt.is_(True),
            KiSpielerVorgang.gestellt_am < frage.gestellt_am))
        if zuletzt is not None and utc(frage.gestellt_am) - utc(zuletzt) < ABKLINGZEIT_CHAT:
            return "stoerung"
    eigene = werte(einstellungen)
    if mitglied is None:
        mitglied = ist_mitglied(frage.spieler)
    grenze = int(eigene["tagesgrenze_mitglied"] if mitglied else eigene["tagesgrenze"])
    if zaehle_spieler(db, frage.spieler, frage.gestellt_am) >= grenze:
        return "tagesgrenze"
    if zaehle_alle(db, frage.gestellt_am) >= int(eigene["tagesdeckel_alle"]):
        return "alle_grenze"
    return None


def deckel_erreicht(db: Session, einstellungen: dict) -> bool:
    """Unter- oder Monatsdeckel erreicht? Fuer ``ki_einstellungen.pause`` - ohne Buchung."""
    from app.services import ai_budget_service

    try:
        if ai_budget_service.verbrauch_funktion_monat_cent(db, FUNKTION) >= int(
                werte(einstellungen)["deckel_cent"]):
            return True
        return bool(ai_budget_service.budget_stand(db, einstellungen)["gesperrt"])
    except Exception:  # noqa: BLE001 - im Zweifel keine Pause melden; die Buchung prueft
        return False


# ------------------------------------------------------------- Was hinausgeht

def ersetze_namen(text: str, namen: set[str], wissen_woerter: frozenset[str]) -> str:
    """Bekannte Spielernamen als ganze Woerter zu "ein Spieler" - ausser Woertern, die im
    Wissenspaket vorkommen ("Markt", "Gold"). Gross/klein egal, wie Minecraft-Namen."""
    weg = {n.lower() for n in namen if n and n.lower() not in wissen_woerter}
    if not weg:
        return text

    def ersetze(treffer: re.Match) -> str:
        return "ein Spieler" if treffer.group(0).lower() in weg else treffer.group(0)

    return re.sub(r"(?<![A-Za-z0-9_])[A-Za-z0-9_]{3,16}(?![A-Za-z0-9_])", ersetze, text)


def kandidaten(text: str, wissen_woerter: frozenset[str]) -> list[str]:
    """Woerter der Frage, die ein Spielername sein KOENNTEN und nicht im Wissen stehen."""
    return sorted({w.lower() for w in _WORT.findall(text or "")} - set(wissen_woerter))[:60]


def bekannte_namen(server, woerter: list[str]) -> set[str]:
    """Welche dieser Woerter sind Namen aus ``spielernamen`` (Spielschema, nur SELECT)?
    Nicht lesbar: keine (die Zusage lautet ohnehin "schreib keine persoenlichen Angaben")."""
    if server is None or not woerter:
        return set()
    from app.services import freimarken_db_service as fdb

    platz = ", ".join(":n" + str(i) for i in range(len(woerter)))
    try:
        zeilen = fdb.frage(server, "SELECT name FROM spielernamen WHERE LOWER(name) IN ("
                           + platz + ")", {"n" + str(i): w for i, w in enumerate(woerter)},
                           grenze=len(woerter) + 5)
    except Exception:  # noqa: BLE001 - FreimarkenDbFehler und jede andere Stoerung
        return set()
    return {str(z.get("name") or "") for z in zeilen if z.get("name")}


def fragetext(frage: Frage, wissen, namen: set[str]) -> str:
    """Der Nutzerzug, wie er hinausgeht: ``<kanal>`` und ``<frage>`` - sonst nichts."""
    from app.services import ai_privacy_service

    text = _STEUERZEICHEN.sub(" ", str(frage.text or "")).replace("\r", " ").replace("\n", " ")
    text = text.replace("<", "‹").replace(">", "›")
    text = ersetze_namen(text, namen, wissen.woerter)
    text, _ = ai_privacy_service.saeubere(text)
    text = " ".join(text.split())[:LAENGE_FRAGE.get(frage.kanal, 500)]
    return "<kanal>" + frage.kanal + "</kanal>\n<frage>" + text + "</frage>"


def baue_anfrage(frage: Frage, wissen, modell: str, namen: set[str]):
    from app.services.ai_provider_service import KiAnfrage

    return KiAnfrage(auftrag=wissen.regeln, wissen=wissen.text, cache_ttl="1h",
                     nachrichten=[{"rolle": "nutzer",
                                   "inhalt": fragetext(frage, wissen, namen)}],
                     modell=modell, max_tokens=MAX_TOKENS, effort=EFFORT,
                     ausgabeschema=AUSGABESCHEMA)


# ------------------------------------------------------------- Antwortpruefung

def kuerze(text: str, hoechstens: int) -> str:
    """Am letzten Satzende vor der Grenze kuerzen; ohne Satzende am letzten Wort."""
    if len(text) <= hoechstens:
        return text
    stueck = text[:hoechstens]
    enden = [t.end() for t in _SATZENDE.finditer(stueck)]
    if enden and enden[-1] >= hoechstens // 3:
        return stueck[:enden[-1]].rstrip()
    wort = stueck.rsplit(" ", 1)[0].rstrip(" ,;:-")
    return (wort or stueck[:hoechstens - 1]).rstrip() + "…"


def saeubere_antwort(text: str, kanal: str) -> str:
    """6.2 Schritt 5: Steuerzeichen, Farbcodes, ``<...>`` und Adressen weg, dann auf die
    Laenge des Kanals. Im Chat EINE Zeile - die Nutzlast trennt mit Zeilenumbruechen."""
    roh = str(text or "").replace("\r\n", "\n").replace("\r", "\n")
    roh = _STEUERZEICHEN.sub("", roh)
    roh = _FARBCODE.sub("", roh).replace("§", "")
    roh = _TAG.sub("", roh).replace("<", "").replace(">", "")
    roh = _URL.sub("", roh)
    roh = re.sub(r"[*_`#]{2,}", "", roh)
    if kanal == "chat":
        roh = " ".join(roh.split())
    else:
        absaetze = [" ".join(a.split()) for a in re.split(r"\n\s*\n", roh)]
        roh = "\n\n".join(a for a in absaetze if a)
    return kuerze(roh.strip(), LAENGE_ANTWORT.get(kanal, 350))


def pruefe_seiten(roh: Any, kanal: str, vorhandene: frozenset[str]) -> tuple[str, ...]:
    """6.2 Schritt 4: nur die Schnittmenge mit den Wiki-Namen, Chat 1, Seite 3."""
    if not isinstance(roh, list):
        return ()
    ergebnis: list[str] = []
    for eintrag in roh:
        name = str(eintrag or "").strip().lower()
        if MUSTER_SEITE.fullmatch(name) and name in vorhandene and name not in ergebnis:
            ergebnis.append(name)
    return tuple(ergebnis[:SEITEN_HOECHSTENS.get(kanal, 1)])


def pruefe_antwort(antwort, kanal: str, wissen) -> Ergebnis:
    """6.2: was aus einer Modellantwort wird. Feste Texte setzen Seite und Plugin selbst -
    hier entsteht nur der Zustand, und eine Antwort NUR bei ``beantwortet``."""
    grund = str(getattr(antwort, "abbruchgrund", "") or "")
    if grund == "refusal":
        return Ergebnis("abgelehnt")
    if grund == "laenge":
        return Ergebnis("zu_lang")
    text = str(getattr(antwort, "text", "") or "").strip()
    try:
        daten = json.loads(text)
    except (ValueError, RecursionError):
        daten = None
    if not isinstance(daten, dict):
        if ABLEHNUNG in text:
            return Ergebnis("fremd")
        return Ergebnis("stoerung")
    thema = str(daten.get("thema") or "").strip().lower()
    if thema == "fremd":
        return Ergebnis("fremd")
    if not isinstance(daten.get("antwort"), str):
        return Ergebnis("stoerung")
    sauber = saeubere_antwort(daten["antwort"], kanal)
    if not sauber:
        return Ergebnis("stoerung")
    return Ergebnis("beantwortet", sauber,
                    pruefe_seiten(daten.get("seiten"), kanal, wissen.seiten))


# ------------------------------------------------------- Vorgang, Buchung, Aufruf

def lege_vorgang_an(db: Session, frage: Frage, zustand: str = IN_ARBEIT) -> int | None:
    """Die Zeile im Arbeitsbuch - VOR dem Aufruf. None: gibt es schon (ein anderer Lauf,
    ein Neustart) - dann geschieht mit dieser Frage hier nichts. Eine Nummer, die nicht
    dem festen Muster ihres Kanals folgt, bekommt nie einen Vorgang (und keine Antwort)."""
    if not nummer_gueltig(frage.kanal, frage.nummer):
        return None
    jetzt = datetime.now(timezone.utc)
    zeile = KiSpielerVorgang(
        kanal=frage.kanal, server_id=int(frage.server_id or 0), nummer=str(frage.nummer),
        spieler=str(frage.spieler), gestellt_am=utc(frage.gestellt_am), zustand=zustand,
        zaehlt=(zustand == IN_ARBEIT or zustand in ZAEHLEND), angelegt_am=jetzt,
        entschieden_am=None if zustand == IN_ARBEIT else jetzt)
    try:
        db.add(zeile)
        db.commit()
    except IntegrityError:
        db.rollback()
        return None
    db.refresh(zeile)
    return int(zeile.id)


def entscheide(db: Session, vorgang_id: int, zustand: str, *, antwort=None,
               kosten: float = 0.0) -> None:
    """Den Zustand eintragen - mit dem Verbrauch, aber ohne Text."""
    zeile = db.get(KiSpielerVorgang, int(vorgang_id))
    if zeile is None:
        return
    zeile.zustand = zustand
    zeile.zaehlt = zustand in ZAEHLEND
    zeile.entschieden_am = datetime.now(timezone.utc)
    if antwort is not None:
        zeile.modell = str(getattr(antwort, "modell", "") or "")[:64]
        zeile.tokens_ein = int(getattr(antwort, "tokens_ein", 0) or 0)
        zeile.tokens_aus = int(getattr(antwort, "tokens_aus", 0) or 0)
        zeile.cache_lesen = int(getattr(antwort, "cache_lesen", 0) or 0)
        zeile.cache_schreiben = int(getattr(antwort, "cache_schreiben", 0) or 0) + int(
            getattr(antwort, "cache_schreiben_5m", 0) or 0)
        zeile.kosten_cent = float(kosten or 0.0)
    db.add(zeile)
    db.commit()


def reserviere_aufruf(db: Session, frage: Frage, einstellungen: dict, wissen, *,
                      namen: set[str]) -> Aufruf | str:
    """Vorgang anlegen, Deckel pruefen und vorbuchen. Rueckgabe: der Aufruf - oder der
    Zustand, wenn es nicht dazu kommt (``pause``, ``stoerung``). ``""``: die Frage hat
    schon einen Vorgang (nichts tun)."""
    from app.services import ai_budget_service, ai_settings_service

    modell = ai_settings_service.modell_fuer(einstellungen, FUNKTION)
    anfrage = baue_anfrage(frage, wissen, modell, namen)
    geschaetzt = ai_budget_service.schaetze_cent(
        modell, len(wissen.regeln) + sum(len(str(n.get("inhalt") or ""))
                                         for n in anfrage.nachrichten),
        MAX_TOKENS, einstellungen.get("preise"), cache_tokens=wissen.token_geschaetzt)
    vorgang = lege_vorgang_an(db, frage)
    if vorgang is None:
        return ""
    try:
        buchung = ai_budget_service.pruefe_deckel_und_reserviere(
            db, funktion=FUNKTION, einstellungen=einstellungen, modell=modell,
            geschaetzt_cent=geschaetzt,
            unterdeckel_cent=int(werte(einstellungen)["deckel_cent"]))
    except ai_budget_service.DeckelErreicht:
        entscheide(db, vorgang, "pause")
        return "pause"
    except ai_budget_service.BudgetGesperrt:
        entscheide(db, vorgang, "stoerung")
        return "stoerung"
    return Aufruf(frage=frage, vorgang_id=vorgang, buchung=buchung, modell=modell,
                  anfrage=anfrage)


def stelle(aufruf: Aufruf, schluessel: str, anbieter_name: str = "anthropic") -> Aufruf:
    """Der eine HTTP-Aufruf - ohne Datenbank, darum in einem Faden des Takts sicher."""
    from app.services.ai_provider_service import KiFehler, hole_anbieter

    try:
        aufruf.ergebnis = hole_anbieter(anbieter_name).frage(
            aufruf.anfrage, schluessel, zeitlimit=ZEITLIMIT_SEKUNDEN)
    except KiFehler as fehler:
        aufruf.fehler = str(fehler) or "Anbieter-Fehler"
    except Exception as fehler:  # noqa: BLE001 - ein Faden darf nie werfen
        aufruf.fehler = "Unerwarteter Fehler: " + type(fehler).__name__
    return aufruf


def werte_aus(db: Session, aufruf: Aufruf, einstellungen: dict, wissen) -> Ergebnis:
    """Buchen mit den echten Zahlen, dann 6.2 - in dieser Reihenfolge: Ein bezahlter
    Aufruf wird auch gezaehlt, wenn die Auswertung scheitert."""
    from app.services import ai_budget_service
    from app.services.ai_provider_service import kosten_cent

    if aufruf.fehler or aufruf.ergebnis is None:
        ai_budget_service.verwirf_reservierung(db, aufruf.buchung,
                                               hinweis=(aufruf.fehler or "kein Ergebnis")[:300])
        entscheide(db, aufruf.vorgang_id, "stoerung")
        return Ergebnis("stoerung")
    antwort = aufruf.ergebnis
    cent = kosten_cent(antwort.modell, antwort.tokens_ein, antwort.tokens_aus,
                       einstellungen.get("preise"), cache_lesen=antwort.cache_lesen,
                       cache_schreiben=antwort.cache_schreiben,
                       cache_schreiben_5m=antwort.cache_schreiben_5m)
    try:
        ergebnis = pruefe_antwort(antwort, aufruf.frage.kanal, wissen)
    except Exception:  # noqa: BLE001 - gebucht wird trotzdem
        ergebnis = Ergebnis("stoerung")
    status = {"beantwortet": "ok", "zu_lang": "ok", "fremd": "abgelehnt",
              "abgelehnt": "abgelehnt"}.get(ergebnis.zustand, "fehler")
    ai_budget_service.buche_ab(
        db, aufruf.buchung, modell=antwort.modell,
        tokens_ein=antwort.tokens_ein + antwort.cache_lesen + antwort.cache_schreiben
        + antwort.cache_schreiben_5m,
        tokens_aus=antwort.tokens_aus, kosten_cent=cent, status=status,
        hinweis=("Zustand " + ergebnis.zustand + "; Cache gelesen "
                 + str(antwort.cache_lesen) + ", geschrieben "
                 + str(antwort.cache_schreiben + antwort.cache_schreiben_5m)))
    entscheide(db, aufruf.vorgang_id, ergebnis.zustand, antwort=antwort, kosten=cent)
    return ergebnis


# ------------------------------------------------------------ Zahlen fuer die UI

def verbrauch_monat(db: Session, einstellungen: dict | None = None) -> dict:
    """Verbrauch der Auskunft im Kalendermonat (UTC, wie der Monatsdeckel) und ihr
    Unterdeckel: ``{"cent", "aufrufe", "deckel_cent", "anteil"}``."""
    from app.models.ai_usage import AiUsage
    from app.services import ai_budget_service, ai_settings_service

    werte_ = werte(einstellungen or ai_settings_service.hole_einstellungen(db))
    cent = ai_budget_service.verbrauch_funktion_monat_cent(db, FUNKTION)
    anfang = datetime.now(timezone.utc).replace(day=1, hour=0, minute=0, second=0,
                                                microsecond=0)
    aufrufe = int(db.scalar(select(func.count(AiUsage.id)).where(
        AiUsage.funktion == FUNKTION, AiUsage.created_at >= anfang)) or 0)
    deckel = int(werte_["deckel_cent"])
    return {"cent": cent, "aufrufe": aufrufe, "deckel_cent": deckel,
            "anteil": (cent / deckel) if deckel > 0 else 1.0}


def fragen_heute(db: Session, *, jetzt: datetime | None = None) -> dict:
    """Fragen des heutigen Kalendertags (Europe/Berlin): ``{"gesamt", "zaehlend",
    "seite", "chat", "je_zustand": {zustand: zahl}}``."""
    anfang, ende = tag_grenzen(jetzt or datetime.now(timezone.utc))
    zeilen = db.execute(select(KiSpielerVorgang.kanal, KiSpielerVorgang.zustand,
                               KiSpielerVorgang.zaehlt).where(
        KiSpielerVorgang.gestellt_am >= anfang, KiSpielerVorgang.gestellt_am < ende)).all()
    je: dict[str, int] = {}
    for _, zustand, _ in zeilen:
        je[zustand] = je.get(zustand, 0) + 1
    return {"gesamt": len(zeilen), "zaehlend": sum(1 for z in zeilen if z[2]),
            "seite": sum(1 for z in zeilen if z[0] == "seite"),
            "chat": sum(1 for z in zeilen if z[0] == "chat"), "je_zustand": je}


def cache_trefferquote(db: Session, *, tage: int = 30) -> dict:
    """Wie gut der Cache greift, ueber die Aufrufe der letzten ``tage``:
    ``{"aufrufe", "mit_treffer", "anteil_aufrufe", "anteil_token"}`` - ``None``-Anteile
    ohne Aufrufe. Ab der zweiten Frage im Abstand unter 1 h soll gelesen werden."""
    seit = datetime.now(timezone.utc) - timedelta(days=tage)
    zeilen = db.execute(select(KiSpielerVorgang.cache_lesen,
                               KiSpielerVorgang.cache_schreiben).where(
        KiSpielerVorgang.angelegt_am >= seit,
        (KiSpielerVorgang.cache_lesen > 0) | (KiSpielerVorgang.cache_schreiben > 0))).all()
    gelesen = sum(int(z[0] or 0) for z in zeilen)
    geschrieben = sum(int(z[1] or 0) for z in zeilen)
    return {"aufrufe": len(zeilen), "mit_treffer": sum(1 for z in zeilen if z[0]),
            "anteil_aufrufe": (sum(1 for z in zeilen if z[0]) / len(zeilen)) if zeilen
            else None,
            "anteil_token": (gelesen / (gelesen + geschrieben)) if (gelesen + geschrieben)
            else None}


def wissensstand() -> dict:
    """Hash, Token (geschaetzt), Datum, Seitenzahl, Hinweise oder Fehler des Pakets -
    ohne Bau und ohne Abfrage (ki_wissen_service.stand)."""
    from app.services import ki_wissen_service

    return ki_wissen_service.stand()


def letzte_fragen(db: Session, *, grenze: int = 20) -> list[dict]:
    """Die letzten Fragen samt Antwort aus 30 Tagen - NUR FUER ADMINS (Entscheidung 9.1/8);
    die Rechtepruefung macht der Aufrufer. Die Texte stehen nur bei Seite und Plugin und
    werden hier gelesen; fehlt eine Quelle, sind ``frage``/``antwort`` None.
    Je Eintrag: kanal, nummer, spieler, gestellt_am, zustand, frage, antwort, seiten."""
    from app.models.server import Server
    from app.services import freimarken_db_service as fdb
    from app.services import spielerseite_db_service as sdb

    seit = datetime.now(timezone.utc) - timedelta(days=30)
    vorgaenge = list(db.scalars(select(KiSpielerVorgang).where(
        KiSpielerVorgang.gestellt_am >= seit).order_by(
        KiSpielerVorgang.gestellt_am.desc(), KiSpielerVorgang.id.desc()).limit(
        max(1, min(int(grenze), 200)))))
    texte: dict[tuple[str, int, str], dict] = {}
    seite = [v.nummer for v in vorgaenge
             if v.kanal == "seite" and nummer_gueltig("seite", v.nummer)]
    if seite:
        platz = ", ".join(":n" + str(i) for i in range(len(seite)))
        try:
            for z in sdb.lies("SELECT f.nummer, f.text, a.antwort, a.seiten FROM ki_fragen f "
                              "LEFT JOIN ki_antworten a ON a.nummer = f.nummer "
                              "WHERE f.nummer IN (" + platz + ")",
                              {"n" + str(i): n for i, n in enumerate(seite)},
                              grenze=len(seite)):
                texte[("seite", 0, str(z["nummer"]))] = z
        except sdb.SpielerseiteDbFehler:
            pass
    for server_id in sorted({v.server_id for v in vorgaenge if v.kanal == "chat"}):
        server = db.get(Server, server_id)
        nummern = [v.nummer for v in vorgaenge if v.kanal == "chat"
                   and v.server_id == server_id and nummer_gueltig("chat", v.nummer)]
        if server is None or not nummern:
            continue
        platz = ", ".join(":n" + str(i) for i in range(len(nummern)))
        try:
            for z in fdb.frage(server, "SELECT nummer, text, antwort, seite AS seiten "
                                       "FROM ki_fragen WHERE nummer IN (" + platz + ")",
                               {"n" + str(i): int(n) for i, n in enumerate(nummern)},
                               grenze=len(nummern)):
                texte[("chat", server_id, str(z["nummer"]))] = z
        except Exception:  # noqa: BLE001
            pass
    ergebnis = []
    for v in vorgaenge:
        z = texte.get((v.kanal, v.server_id if v.kanal == "chat" else 0, v.nummer), {})
        ergebnis.append({"kanal": v.kanal, "nummer": v.nummer, "spieler": v.spieler,
                         "gestellt_am": utc(v.gestellt_am), "zustand": v.zustand,
                         "frage": z.get("text"), "antwort": z.get("antwort"),
                         "seiten": z.get("seiten")})
    return ergebnis
