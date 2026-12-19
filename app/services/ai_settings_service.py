"""Einstellungen der KI-Funktionen - inklusive der verschluesselten Schluessel-Ablage.

Liegt in der vorhandenen ``app_settings``-Tabelle (Schluessel-Wert). Der API-Schluessel ist
der einzige Sonderfall: er wird vor dem Ablegen ueber ``ai_secret_service`` verschluesselt
und nie im Klartext zurueckgegeben - weder an die Oberflaeche noch ins Protokoll. Wer
pruefen will, ob der richtige hinterlegt ist, bekommt die maskierte Form.
"""

from __future__ import annotations

import json

from sqlalchemy import select
from sqlalchemy.orm import Session

from app.models.app_setting import AppSetting
from app.services import ai_secret_service
from app.services.ai_budget_service import (
    STANDARD_LIMIT_STUNDE,
    STANDARD_LIMIT_TAG,
    STANDARD_MONATSBUDGET_CENT,
    STANDARD_WARNSCHWELLE,
)
from app.services.ai_provider_service import MODELLE, STANDARD_MODELLE

PRAEFIX = "ai."
SCHLUESSEL_KEY = f"{PRAEFIX}api_key"

# Grenzen des freien Agenten. Standardwerte hier, damit Einstellungen, Agent und Oberflaeche
# dieselben Zahlen kennen (der Agent importiert sie; umgekehrt waere es ein Kreisimport).
#
# Warum diese Werte (TODO "assistent limit ist zu gering"): Das Modell denkt bei Opus 5.5
# immer mit, und das Denken zaehlt zu max_tokens. 3072 Token schnitten laengere Antworten
# mitten im Satz ab. 16000 ist der empfohlene Wert fuer Anfragen ohne Streaming. Bezahlt
# wird nur, was tatsaechlich erzeugt wird - die Grenze selbst kostet nichts.
# Fuenf Nachsehen-Runden reichten fuer eine Lag-Analyse (Log, Config, Inhalte, Details,
# zweite Config) nicht aus; zwoelf schon. Jede Runde ist eine Anfrage und zaehlt gegen den
# Monatsdeckel - nicht aber gegen das Stundenkontingent, siehe ai_budget_service.
STANDARD_AGENT_SCHRITTE = 12
STANDARD_AGENT_MAX_TOKENS = 16_000
STANDARD_AGENT_AUTO_RUNDEN = 5
AGENT_GRENZEN: dict[str, tuple[int, int, int]] = {
    # Schluessel: (Standard, kleinster, groesster Wert)
    "agent_max_schritte": (STANDARD_AGENT_SCHRITTE, 1, 30),
    # Hoechstens 32.000: ohne Streaming wartet die Verbindung bis zum Ende der Antwort,
    # und eine laengere liefe in das Zeitlimit von zehn Minuten - bezahlt, aber verloren.
    "agent_max_tokens": (STANDARD_AGENT_MAX_TOKENS, 1024, 32_000),
    "agent_auto_runden": (STANDARD_AGENT_AUTO_RUNDEN, 0, 20),
}


def _grenzwert(roh: str, schluessel: str) -> int:
    standard, kleinster, groesster = AGENT_GRENZEN[schluessel]
    try:
        wert = int(str(roh).strip())
    except (TypeError, ValueError):
        return standard
    return min(groesster, max(kleinster, wert))


# Die Funktionen, die es gibt - Reihenfolge wie in der Oberflaeche.
FUNKTIONEN: dict[str, str] = {
    "crash_analyse": "Log- und Crash-Analyse",
    "config_assistent": "Konfigurationsassistent",
    "changelog": "Changelog-Zusammenfassung",
    "agent": "Freier Agent",
    "spieler_assistent": "Spieler-Auskunft",
}

# Funktionen, die ab Werk AUS sind. Die Spieler-Auskunft schickt Fragen von Spielern an
# einen Anbieter in den USA; sie bleibt aus, bis der DPA angenommen und die Rechtstexte
# geprueft sind (Entscheidung 9.1/11). Die uebrigen sind ab Werk an (wie bisher).
AB_WERK_AUS: frozenset[str] = frozenset({"spieler_assistent"})

# Welche Modelle eine Funktion ueberhaupt waehlen darf. Fehlt sie hier, gilt MODELLE.
# Spieler-Auskunft: Haiku ab Werk, Sonnet nur als Qualitaetsvergleich; Opus ist gesperrt,
# denn die Funktion laeuft fuer jeden Spieler und teilt sich den Topf mit allen anderen
# (Entwurf Abschnitt 4, Entscheidung 9.1/1).
ERLAUBTE_MODELLE: dict[str, tuple[str, ...]] = {
    "spieler_assistent": ("claude-haiku-5-5", "claude-sonnet-5-5"),
}

# Die Werte der Spieler-Auskunft (Entwurf 10.7), gespeichert unter ``ai.spieler_assistent.*``.
# Schalter je Kanal ab Werk AUS. Grenzen: (Vorgabe, kleinster, groesster Wert).
SPIELER_SCHALTER: dict[str, bool] = {"kanal_seite": False, "kanal_chat": False}
SPIELER_GRENZEN: dict[str, tuple[int, int, int]] = {
    "tagesgrenze": (20, 1, 1000),
    "tagesgrenze_mitglied": (40, 1, 2000),
    "tagesdeckel_alle": (1000, 1, 1_000_000),
    # 0 heisst hier NICHT "kein Deckel" wie beim Monatsbudget, sondern Pause: Ein
    # Unterdeckel, der sich mit einer Null abschalten liesse, waere keiner.
    "deckel_cent": (2500, 0, 1_000_000),
}


def modelle_fuer(funktion: str) -> dict[str, dict]:
    """Die waehlbaren Modelle einer Funktion - fuer die Auswahl in der Oberflaeche."""
    erlaubt = ERLAUBTE_MODELLE.get(funktion)
    if erlaubt is None:
        return dict(MODELLE)
    return {name: MODELLE[name] for name in erlaubt if name in MODELLE}


def _spieler_grenze(roh: str, name: str) -> int:
    standard, kleinster, groesster = SPIELER_GRENZEN[name]
    try:
        wert = int(str(roh).strip())
    except (TypeError, ValueError):
        return standard
    return min(groesster, max(kleinster, wert))


def _zeile(db: Session, key: str) -> AppSetting | None:
    return db.scalar(select(AppSetting).where(AppSetting.key == key))


def _lies(db: Session, key: str, standard: str = "") -> str:
    zeile = _zeile(db, key)
    return zeile.value if zeile and zeile.value is not None else standard


def _schreib(db: Session, key: str, wert: str | None) -> None:
    zeile = _zeile(db, key)
    text = (wert or "").strip()
    if not text:
        if zeile is not None:
            db.delete(zeile)
            db.commit()
        return
    if zeile is None:
        zeile = AppSetting(key=key, value=text)
    else:
        zeile.value = text
    db.add(zeile)
    db.commit()


def _bool(wert: str, standard: bool) -> bool:
    text = (wert or "").strip().lower()
    if not text:
        return standard
    return text in {"1", "true", "on", "yes"}


def hole_einstellungen(db: Session) -> dict:
    """Alle Einstellungen in der Form, die ai_budget_service und ai_service erwarten.

    Enthaelt NIE den Schluessel im Klartext - nur ob einer hinterlegt ist und seine
    maskierte Form.
    """
    abgelegt = _lies(db, SCHLUESSEL_KEY)
    try:
        modelle = json.loads(_lies(db, f"{PRAEFIX}modelle", "{}")) or {}
    except Exception:  # noqa: BLE001
        modelle = {}
    try:
        preise = json.loads(_lies(db, f"{PRAEFIX}preise", "{}")) or {}
    except Exception:  # noqa: BLE001
        preise = {}

    funktionen = {}
    for name in FUNKTIONEN:
        funktionen[name] = _bool(_lies(db, f"{PRAEFIX}funktion.{name}"),
                                 name not in AB_WERK_AUS)
    spieler: dict = {
        name: _bool(_lies(db, f"{PRAEFIX}spieler_assistent.{name}"), vorgabe)
        for name, vorgabe in SPIELER_SCHALTER.items()}
    for name, werte in SPIELER_GRENZEN.items():
        spieler[name] = _spieler_grenze(
            _lies(db, f"{PRAEFIX}spieler_assistent.{name}", str(werte[0])), name)

    return {
        "aktiv": _bool(_lies(db, f"{PRAEFIX}aktiv"), False),
        "anbieter": _lies(db, f"{PRAEFIX}anbieter", "anthropic"),
        "schluessel_hinterlegt": bool(abgelegt),
        "schluessel_maskiert": _lies(db, f"{PRAEFIX}api_key_maske"),
        "schluessel_verschluesselt": ai_secret_service.ist_verschluesselt(abgelegt),
        "monatsbudget_cent": int(_lies(db, f"{PRAEFIX}monatsbudget_cent",
                                       str(STANDARD_MONATSBUDGET_CENT)) or 0),
        "warnschwelle": float(_lies(db, f"{PRAEFIX}warnschwelle",
                                    str(STANDARD_WARNSCHWELLE)) or 0.8),
        "limit_stunde": int(_lies(db, f"{PRAEFIX}limit_stunde",
                                  str(STANDARD_LIMIT_STUNDE)) or 0),
        "limit_tag": int(_lies(db, f"{PRAEFIX}limit_tag", str(STANDARD_LIMIT_TAG)) or 0),
        "namen_ersetzen": _bool(_lies(db, f"{PRAEFIX}namen_ersetzen"), False),
        "themensperre": _bool(_lies(db, f"{PRAEFIX}themensperre"), True),
        **{name: _grenzwert(_lies(db, f"{PRAEFIX}{name}", str(werte[0])), name)
           for name, werte in AGENT_GRENZEN.items()},
        "funktionen": funktionen,
        "modelle": {**STANDARD_MODELLE, **modelle},
        "preise": {**MODELLE, **preise},
        "spieler_assistent": spieler,
    }


def spieler_auskunft_an(db: Session) -> bool:
    """Ist die Spieler-Auskunft an - global, Funktion und mindestens ein Kanal?

    Fuer den Takt, der alle 3 s fragt: vier kurze Lesezugriffe statt aller Einstellungen.
    Dieselben Vorgaben wie ``hole_einstellungen`` (global aus, Funktion und Kanaele aus).
    """
    if not _bool(_lies(db, f"{PRAEFIX}aktiv"), False):
        return False
    if not _bool(_lies(db, f"{PRAEFIX}funktion.spieler_assistent"),
                 "spieler_assistent" not in AB_WERK_AUS):
        return False
    return any(_bool(_lies(db, f"{PRAEFIX}spieler_assistent.{name}"), vorgabe)
               for name, vorgabe in SPIELER_SCHALTER.items())


def setze_schluessel(db: Session, klartext: str) -> str:
    """Schluessel verschluesselt ablegen. Rueckgabe: die maskierte Form fuer die Anzeige.

    Der Klartext verlaesst diese Funktion nicht und wird nirgends protokolliert.
    """
    wert = (klartext or "").strip()
    if not wert:
        _schreib(db, SCHLUESSEL_KEY, None)
        _schreib(db, f"{PRAEFIX}api_key_maske", None)
        return ""
    verschluesselt = ai_secret_service.verschluessele(wert)
    maske = ai_secret_service.maskiere(wert)
    _schreib(db, SCHLUESSEL_KEY, verschluesselt)
    _schreib(db, f"{PRAEFIX}api_key_maske", maske)
    return maske


def hole_schluessel(db: Session) -> str:
    """Klartext-Schluessel fuer den Aufruf beim Anbieter. Nur hier entschluesseln."""
    return ai_secret_service.entschluessele(_lies(db, SCHLUESSEL_KEY))


def loesche_schluessel(db: Session) -> None:
    _schreib(db, SCHLUESSEL_KEY, None)
    _schreib(db, f"{PRAEFIX}api_key_maske", None)


def speichere(db: Session, werte: dict) -> list[str]:
    """Einstellungen aus dem Formular uebernehmen. Rueckgabe: Meldungen fuer den Nutzer."""
    meldungen: list[str] = []

    if "aktiv" in werte:
        _schreib(db, f"{PRAEFIX}aktiv", "true" if werte["aktiv"] else "false")
    if "namen_ersetzen" in werte:
        _schreib(db, f"{PRAEFIX}namen_ersetzen",
                 "true" if werte["namen_ersetzen"] else "false")
    if "themensperre" in werte:
        _schreib(db, f"{PRAEFIX}themensperre",
                 "true" if werte["themensperre"] else "false")

    for name in FUNKTIONEN:
        feld = f"funktion_{name}"
        if feld in werte:
            _schreib(db, f"{PRAEFIX}funktion.{name}",
                     "true" if werte[feld] else "false")

    if werte.get("monatsbudget_cent") is not None:
        cent = max(0, int(werte["monatsbudget_cent"]))
        _schreib(db, f"{PRAEFIX}monatsbudget_cent", str(cent))
        if cent == 0:
            meldungen.append("Monatsbudget 0 bedeutet: KEIN Deckel. Damit kann eine "
                             "Dauerschleife das Guthaben beim Anbieter aufbrauchen.")
    if werte.get("warnschwelle") is not None:
        schwelle = min(1.0, max(0.0, float(werte["warnschwelle"])))
        _schreib(db, f"{PRAEFIX}warnschwelle", f"{schwelle:.2f}")
    for feld, key in (("limit_stunde", "limit_stunde"), ("limit_tag", "limit_tag")):
        if werte.get(feld) is not None:
            _schreib(db, f"{PRAEFIX}{key}", str(max(1, int(werte[feld]))))

    for name in AGENT_GRENZEN:
        if str(werte.get(name) if werte.get(name) is not None else "").strip():
            _schreib(db, f"{PRAEFIX}{name}", str(_grenzwert(werte[name], name)))

    # Spieler-Auskunft: Schalter je Kanal ("spieler_assistent_kanal_seite") und Grenzen
    # ("spieler_assistent_tagesgrenze"). Fehlt ein Feld, bleibt der gespeicherte Wert.
    for name in SPIELER_SCHALTER:
        feld = f"spieler_assistent_{name}"
        if feld in werte:
            _schreib(db, f"{PRAEFIX}spieler_assistent.{name}",
                     "true" if werte[feld] else "false")
    for name in SPIELER_GRENZEN:
        roh = werte.get(f"spieler_assistent_{name}")
        if roh is not None and str(roh).strip():
            _schreib(db, f"{PRAEFIX}spieler_assistent.{name}",
                     str(_spieler_grenze(roh, name)))

    modelle = {}
    for name in FUNKTIONEN:
        gewaehlt = (werte.get(f"modell_{name}") or "").strip()
        if gewaehlt and gewaehlt in modelle_fuer(name):
            modelle[name] = gewaehlt
        elif gewaehlt and gewaehlt in MODELLE:
            meldungen.append(f"{FUNKTIONEN[name]}: {gewaehlt} ist fuer diese Funktion "
                             f"nicht waehlbar - das bisherige Modell bleibt.")
    if modelle:
        # Zusammenfuehren statt ersetzen: Ein Formular, das nur einen Teil der Funktionen
        # schickt, loescht sonst die Wahl der uebrigen.
        try:
            bisher = json.loads(_lies(db, f"{PRAEFIX}modelle", "{}")) or {}
        except Exception:  # noqa: BLE001
            bisher = {}
        _schreib(db, f"{PRAEFIX}modelle", json.dumps({**bisher, **modelle}))

    if werte.get("preise"):
        _schreib(db, f"{PRAEFIX}preise", json.dumps(werte["preise"]))

    return meldungen


def modell_fuer(einstellungen: dict, funktion: str) -> str:
    """Welches Modell diese Funktion benutzt.

    Die Sperre aus ERLAUBTE_MODELLE gilt HIER, nicht nur beim Speichern: Ein Wert, der
    an der Oberflaeche vorbei in ``ai.modelle`` geriet (von Hand, aus einer alten
    Sicherung), faellt auf die Vorgabe zurueck, statt Opus fuer jeden Spieler zu rufen.
    """
    gewaehlt = ((einstellungen.get("modelle") or {}).get(funktion)
                or STANDARD_MODELLE.get(funktion)
                or "claude-sonnet-5-5")
    erlaubt = ERLAUBTE_MODELLE.get(funktion)
    if erlaubt is not None and gewaehlt not in erlaubt:
        return STANDARD_MODELLE.get(funktion) or erlaubt[0]
    return gewaehlt
