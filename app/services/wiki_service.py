"""Das Team-Wiki: Seiten anlegen, aendern, loeschen, suchen, importieren.

Die Inhalte liegen in der Manager-Datenbank (wiki_seiten, wiki_versionen) und NICHT im
Repo - das Repo ist oeffentlich. Der Erstinhalt kommt aus Markdown-Dateien in
data/wiki_team/ (data/ ist nicht versioniert); der Import legt nur FEHLENDE Seiten an
und ueberschreibt nie eine vorhandene, auch keine geloeschte.

Dateiformat fuer den Import: Dateiname = Slug (a-z, 0-9, Bindestrich), oben ein Kopf
    titel: Der Titel
    kategorie: Moderation
    ---
und danach der Markdown-Text.
"""
from __future__ import annotations

import re
from datetime import datetime, timezone
from pathlib import Path

from sqlalchemy import select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session
from sqlalchemy.orm.exc import StaleDataError

from app.models.wiki_seite import WikiSeite, WikiVersion

KATEGORIEN = (
    "Moderation",
    "Betrieb",
    "Wirtschaft-Stellschrauben",
    "Altfurt-Pflege",
    "Notfaelle",
)
SLUG = re.compile(r"^[a-z0-9][a-z0-9-]{0,79}$")
TITEL_HOECHSTENS = 160
INHALT_HOECHSTENS = 200_000
ORDNER_NAME = "wiki_team"

AKTION_ANGELEGT = "wiki.angelegt"
AKTION_GEAENDERT = "wiki.geaendert"
AKTION_GELOESCHT = "wiki.geloescht"
AKTION_WIEDERHERGESTELLT = "wiki.wiederhergestellt"
AKTION_IMPORT = "wiki.import"
AKTION_GETILGT = "wiki.fassung_getilgt"
GETILGT = "getilgt"


class WikiFehler(ValueError):
    """Eine Eingabe, die nicht gespeichert wird - der Text geht an den Nutzer."""


def jetzt() -> datetime:
    return datetime.now(timezone.utc)


def slug_aus(text: str) -> str:
    ersatz = {"ae": "ä", "oe": "ö", "ue": "ü", "ss": "ß"}
    klein = (text or "").strip().lower()
    for lat, um in ersatz.items():
        klein = klein.replace(um, lat)
    klein = re.sub(r"[^a-z0-9]+", "-", klein).strip("-")
    return klein[:80].rstrip("-")


def _pruefe(titel: str, kategorie: str, inhalt: str) -> tuple[str, str, str]:
    titel = (titel or "").strip()
    kategorie = (kategorie or "").strip()
    inhalt = (inhalt or "").replace("\r\n", "\n")
    if not titel:
        raise WikiFehler("Der Titel fehlt.")
    if len(titel) > TITEL_HOECHSTENS:
        raise WikiFehler(f"Der Titel ist laenger als {TITEL_HOECHSTENS} Zeichen.")
    if kategorie not in KATEGORIEN:
        raise WikiFehler("Unbekannte Kategorie.")
    if len(inhalt) > INHALT_HOECHSTENS:
        raise WikiFehler("Der Text ist zu lang.")
    return titel, kategorie, inhalt


def _version(db: Session, seite: WikiSeite, aktion: str, autor: str) -> None:
    db.add(WikiVersion(seite_id=seite.id, version=seite.version, titel=seite.titel,
                       kategorie=seite.kategorie, inhalt=seite.inhalt, aktion=aktion,
                       autor=autor, zeitpunkt=jetzt()))


def _speichern(db: Session, seite: WikiSeite) -> None:
    """commit mit Versionsschutz: Hat inzwischen jemand anders gespeichert (UPDATE trifft
    wegen version_id_col keine Zeile, oder die Fassungsnummer ist schon vergeben), wird
    zurueckgerollt und abgelehnt - nie stumm ueberschrieben."""
    try:
        db.commit()
    except (StaleDataError, IntegrityError):
        db.rollback()
        raise WikiFehler("Die Seite wurde inzwischen geaendert. "
                         "Bitte neu laden und erneut bearbeiten.") from None


def hole(db: Session, slug: str) -> WikiSeite | None:
    return db.scalar(select(WikiSeite).where(WikiSeite.slug == slug))


def liste(db: Session, *, suche: str = "", kategorie: str = "",
          mit_geloeschten: bool = False) -> list[WikiSeite]:
    """Seiten nach Kategorie und Titel; die Suche ist ein Teilwort ohne Gross/Klein,
    in Titel und Text. In Python statt LIKE - so braucht % und _ keine Sonderbehandlung."""
    seiten = list(db.scalars(select(WikiSeite)))
    if not mit_geloeschten:
        seiten = [s for s in seiten if s.geloescht_am is None]
    if kategorie:
        seiten = [s for s in seiten if s.kategorie == kategorie]
    wort = (suche or "").strip().lower()
    if wort:
        seiten = [s for s in seiten if wort in s.titel.lower() or wort in (s.inhalt or "").lower()]
    rang = {k: i for i, k in enumerate(KATEGORIEN)}
    seiten.sort(key=lambda s: (rang.get(s.kategorie, 99), s.titel.lower()))
    return seiten


def ausschnitt(seite: WikiSeite, suche: str, breite: int = 80) -> str:
    """Ein Stueck Klartext um den ersten Treffer - fuer die Suchliste."""
    from app.services.wiki_markdown import klartext

    text = " ".join(klartext(seite.inhalt).split())
    wort = (suche or "").strip().lower()
    stelle = text.lower().find(wort) if wort else -1
    if stelle < 0:
        return text[: breite * 2] + ("..." if len(text) > breite * 2 else "")
    anfang = max(0, stelle - breite)
    ende = min(len(text), stelle + len(wort) + breite)
    return ("..." if anfang else "") + text[anfang:ende] + ("..." if ende < len(text) else "")


def anlegen(db: Session, *, slug: str, titel: str, kategorie: str, inhalt: str,
            autor: str, aktion: str = "angelegt") -> WikiSeite:
    titel, kategorie, inhalt = _pruefe(titel, kategorie, inhalt)
    slug = (slug or "").strip().lower() or slug_aus(titel)
    if not SLUG.match(slug):
        raise WikiFehler("Die Kurzadresse darf nur a-z, 0-9 und Bindestriche enthalten.")
    if hole(db, slug) is not None:
        raise WikiFehler("Eine Seite mit dieser Kurzadresse gibt es schon "
                         "(vielleicht geloescht - dann wiederherstellen).")
    zeit = jetzt()
    seite = WikiSeite(slug=slug, titel=titel, kategorie=kategorie, inhalt=inhalt,
                      version=1, erstellt_von=autor, erstellt_am=zeit,
                      geaendert_von=autor, geaendert_am=zeit)
    db.add(seite)
    db.flush()
    _version(db, seite, aktion, autor)
    db.commit()
    return seite


def aendern(db: Session, seite: WikiSeite, *, titel: str, kategorie: str, inhalt: str,
            autor: str, basis_version: int) -> bool:
    """False, wenn sich nichts geaendert hat. Wirft, wenn inzwischen jemand anders
    gespeichert hat - die zweite Fassung ueberschriebe sonst stumm die erste."""
    if seite.geloescht_am is not None:
        raise WikiFehler("Die Seite ist geloescht.")
    if basis_version != seite.version:
        raise WikiFehler("Die Seite wurde inzwischen geaendert (jetzt Fassung "
                         f"{seite.version}). Bitte neu laden und erneut bearbeiten.")
    titel, kategorie, inhalt = _pruefe(titel, kategorie, inhalt)
    if (titel, kategorie, inhalt) == (seite.titel, seite.kategorie, seite.inhalt):
        return False
    seite.titel, seite.kategorie, seite.inhalt = titel, kategorie, inhalt
    seite.version += 1
    seite.geaendert_von, seite.geaendert_am = autor, jetzt()
    _version(db, seite, "geaendert", autor)
    _speichern(db, seite)
    return True


def loeschen(db: Session, seite: WikiSeite, autor: str) -> bool:
    """False, wenn die Seite schon geloescht war (dann gibt es nichts zu vermerken)."""
    if seite.geloescht_am is not None:
        return False
    seite.geloescht_am, seite.geloescht_von = jetzt(), autor
    seite.version += 1
    _version(db, seite, "geloescht", autor)
    _speichern(db, seite)
    return True


def wiederherstellen(db: Session, seite: WikiSeite, autor: str) -> bool:
    """False, wenn die Seite gar nicht geloescht war (dann gibt es nichts zu vermerken)."""
    if seite.geloescht_am is None:
        return False
    seite.geloescht_am, seite.geloescht_von = None, ""
    seite.version += 1
    seite.geaendert_von, seite.geaendert_am = autor, jetzt()
    _version(db, seite, "wiederhergestellt", autor)
    _speichern(db, seite)
    return True


def fassung_tilgen(db: Session, seite: WikiSeite, nummer: int) -> bool:
    """Leert den Text einer ALTEN Fassung endgueltig - fuer Versehen wie ein eingefuegtes
    Passwort. Die Zeile bleibt (Nummer, Zeit, Autor, Titel), der Text ist weg und die
    Aktion heisst danach "getilgt". Die laufende Fassung geht nicht: erst die Seite
    korrigieren, dann die alte Fassung tilgen. False, wenn schon getilgt."""
    if nummer == seite.version:
        raise WikiFehler("Die laufende Fassung laesst sich nicht tilgen - "
                         "erst die Seite korrigieren, dann die alte Fassung tilgen.")
    fassung = version(db, seite, nummer)
    if fassung is None:
        raise WikiFehler("Diese Fassung gibt es nicht.")
    if fassung.aktion == GETILGT and not fassung.inhalt:
        return False
    fassung.inhalt, fassung.aktion = "", GETILGT
    db.commit()
    return True


def versionen(db: Session, seite: WikiSeite) -> list[WikiVersion]:
    return list(db.scalars(select(WikiVersion).where(WikiVersion.seite_id == seite.id)
                           .order_by(WikiVersion.version.desc())))


def version(db: Session, seite: WikiSeite, nummer: int) -> WikiVersion | None:
    return db.scalar(select(WikiVersion).where(WikiVersion.seite_id == seite.id,
                                               WikiVersion.version == nummer))


# ------------------------------------------------------------------ Import

def lies_datei(pfad: Path) -> tuple[str, str, str]:
    """(titel, kategorie, inhalt) aus einer Importdatei. Ohne Kopf: Titel aus dem Namen."""
    text = pfad.read_text(encoding="utf-8").replace("\r\n", "\n")
    titel, kategorie = pfad.stem.replace("-", " ").capitalize(), KATEGORIEN[1]
    kopf, trenner, rumpf = text.partition("\n---\n")
    if trenner and all(":" in z for z in kopf.strip().splitlines() if z.strip()):
        for zeile in kopf.splitlines():
            schluessel, _, wert = zeile.partition(":")
            schluessel = schluessel.strip().lower()
            if schluessel == "titel" and wert.strip():
                titel = wert.strip()
            elif schluessel == "kategorie" and wert.strip():
                kategorie = wert.strip()
        text = rumpf
    return titel, kategorie, text.lstrip("\n")


def importieren(db: Session, ordner: Path, autor: str) -> dict[str, list[str]]:
    """Legt jede FEHLENDE Seite aus ordner/*.md an. Vorhandene (auch geloeschte) bleiben
    unberuehrt. Rueckgabe: angelegt, vorhanden, fehler (je Liste von Slugs/Saetzen)."""
    ergebnis: dict[str, list[str]] = {"angelegt": [], "vorhanden": [], "fehler": []}
    if not ordner.is_dir():
        ergebnis["fehler"].append(f"Ordner {ORDNER_NAME}/ fehlt im Datenordner.")
        return ergebnis
    for pfad in sorted(ordner.glob("*.md")):
        slug = pfad.stem
        if not SLUG.match(slug):
            ergebnis["fehler"].append(f"{pfad.name}: Dateiname ist keine gueltige Kurzadresse.")
            continue
        if hole(db, slug) is not None:
            ergebnis["vorhanden"].append(slug)
            continue
        try:
            titel, kategorie, inhalt = lies_datei(pfad)
            anlegen(db, slug=slug, titel=titel, kategorie=kategorie, inhalt=inhalt,
                    autor=autor, aktion="importiert")
        except (WikiFehler, OSError, UnicodeDecodeError) as fehler:
            db.rollback()
            ergebnis["fehler"].append(f"{pfad.name}: {fehler}")
            continue
        ergebnis["angelegt"].append(slug)
    return ergebnis


def import_ordner() -> Path:
    from app.core.config import get_settings

    return Path(get_settings().data_dir) / ORDNER_NAME
