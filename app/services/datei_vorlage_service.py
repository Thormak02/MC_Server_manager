"""Datei-Vorlagen: was ein Template in die Konfigurationsdateien eines Servers schreibt.

Zwei Arten, nach der Endung:

* ``*.properties`` wird SCHLUESSELWEISE zusammengefuehrt. Gesetzt werden nur die
  Schluessel der Vorlage, alles andere in der Datei bleibt Zeichen fuer Zeichen stehen -
  geschrieben ueber ``properties_service.schreibe_wert``, also mit Javas Regeln und
  Nachkontrolle. Was ein Server fuer sich allein hat (Port, Weltname, Seed, ...), steht in
  ``GESCHUETZTE_SCHLUESSEL`` und wird nie aus einer Vorlage uebernommen.
* Jede andere Datei (YAML, JSON, TOML, ...) wird GANZ ersetzt. Ein Zusammenfuehren mit
  YAML-Kommentaren kann PyYAML nicht verlustfrei; ein halbes Zusammenfuehren waere eine
  Ueberraschung. Darum zeigt die Vorschau den vollen Unterschied.

Beim ERSTELLEN eines Servers wird die Vorlage ohne Rueckfrage angewendet - der Ordner ist
frisch, es gibt nichts zu verlieren. An einem BESTEHENDEN Server nie stumm: erst
``plane`` (Vorschau), dann ``wende_an`` mit dem Stand der Vorschau. Hat sich eine Datei
dazwischen geaendert, wird nichts geschrieben.
"""

from __future__ import annotations

import difflib
import hashlib
import json
from pathlib import Path, PurePosixPath
from typing import Any

from sqlalchemy import delete, select
from sqlalchemy.orm import Session

from app.models.server import Server
from app.models.server_template import ServerTemplate
from app.models.server_template_file import ServerTemplateFile
from app.services import properties_service
from app.services import transfer_service as _transfer

SERVER_PROPERTIES = "server.properties"

# Serverspezifisch: kommt nie aus einer Vorlage. KEINE eigene Liste - dieselbe Regel wie
# beim Config-Transfer (transfer_service.EIGENE_PROPERTIES): Port, Weltname, Seed, RCON,
# online-mode, Proxy-Schutz, Whitelist, level-type/generator-settings. Ein online-mode=false
# aus der Vorlage eines Velocity-Backends machte einen eigenstaendigen Server offen fuer
# jeden Namen. Ausgenommen ist nur, wofuer eine Vorlage da ist (VORLAGE_ERLAUBT): Spielerzahl,
# MOTD und die Spielregeln Nether/End/Hardcore - beim Transfer gesperrt, weil sie dort die
# mitgebrachte Welt betreffen, nicht weil sie serverspezifisch waeren.
VORLAGE_ERLAUBT = frozenset({"max-players", "motd", "allow-nether", "allow-end", "hardcore"})
GESCHUETZTE_SCHLUESSEL = frozenset(_transfer.EIGENE_PROPERTIES - VORLAGE_ERLAUBT)

# YAML-Stellen des Netzwerk-Setups (velocity.secret, bungeecord, ...) - auch hier dieselbe
# Liste wie beim Transfer. Eine Vorlage, die sie setzt, wird schon beim Speichern abgelehnt:
# Diese Werte richtet der Manager je Server selbst ein (Lobby/Velocity).
NETZWERK_YAML = _transfer.NETZWERK_YAML

# Vorschlaege fuer das Pfadfeld - die Konfigurationsdateien, die der Manager kennt.
BEKANNTE_DATEIEN = [
    "spigot.yml",
    "bukkit.yml",
    "paper.yml",
    "config/paper-global.yml",
    "config/paper-world-defaults.yml",
    "purpur.yml",
    "pufferfish.yml",
    "commands.yml",
    "help.yml",
    "permissions.yml",
    "whitelist.json",
    "ops.json",
    "banned-players.json",
    "banned-ips.json",
]

ERLAUBTE_ENDUNGEN = frozenset({
    ".properties", ".yml", ".yaml", ".json", ".toml", ".txt", ".cfg", ".conf", ".ini",
    ".xml",
})

# Diese Dateien schreibt der Manager selbst (RAM-Flags) - eine Vorlage dort wuerde beim
# naechsten Speichern der Servereinstellungen wieder ueberschrieben.
VERWALTETE_DATEIEN = frozenset({"user_jvm_args.txt", "eula.txt"})

MAX_DIFF_ZEILEN = 400
MAX_INHALT_ZEICHEN = 512 * 1024


class DateiVorlageFehler(ValueError):
    pass


# ---------------------------------------------------------------- Pfade und Inhalte


def normalisiere_pfad(roh: str | None) -> str:
    """Relativer Pfad mit ``/`` - oder DateiVorlageFehler.

    Kein absoluter Pfad, kein ``..``, nur Konfigurationsendungen: Eine Vorlage schreibt in
    den Serverordner und nirgends sonst hin.
    """
    text = (roh or "").strip().replace("\\", "/")
    while text.startswith("./"):
        text = text[2:]
    if not text:
        raise DateiVorlageFehler("Dateipfad fehlt.")
    if text.startswith("/") or (len(text) > 1 and text[1] == ":"):
        raise DateiVorlageFehler(f"'{roh}': nur Pfade relativ zum Serverordner.")
    teile = text.split("/")
    if any(teil in ("", ".", "..") for teil in teile):
        raise DateiVorlageFehler(f"'{roh}': ungültiger Pfad.")
    if len(text) > 255:
        raise DateiVorlageFehler(f"'{roh}': Pfad zu lang.")
    pfad = PurePosixPath(text)
    if pfad.suffix.lower() not in ERLAUBTE_ENDUNGEN:
        raise DateiVorlageFehler(
            f"'{text}': nur Konfigurationsdateien ({', '.join(sorted(ERLAUBTE_ENDUNGEN))}).")
    if text.lower() in VERWALTETE_DATEIEN:
        raise DateiVorlageFehler(f"'{text}' schreibt der Manager selbst.")
    from app.services.code_geheimnis_service import ist_geheimnisdatei
    from app.services.manager_ordner import ist_manager_ordner

    if ist_manager_ordner(text.split("/", 1)[0]):
        raise DateiVorlageFehler(f"'{text}': Diesen Ordner führt der Manager selbst.")
    if ist_geheimnisdatei(text):
        raise DateiVorlageFehler(f"'{text}' legt der Manager selbst hin (Geheimnis).")
    return text


def ist_properties(pfad: str) -> bool:
    return pfad.lower().endswith(".properties")


def _einheitliche_zeilen(text: str) -> str:
    return (text or "").replace("\r\n", "\n").replace("\r", "\n")


def properties_paare(text: str) -> dict[str, str]:
    """Schluessel und entfluchtete Werte eines properties-Textes - wie Java sie liest."""
    raus: dict[str, str] = {}
    zeilen = properties_service._zeilen(text or "")  # noqa: SLF001 - EIN Leser fuer alles
    for zeile in properties_service._mit_fortsetzung(zeilen):  # noqa: SLF001
        zerlegt = properties_service.zerlege_zeile(zeile)
        if zerlegt is not None and zerlegt[0]:
            raus[zerlegt[0]] = properties_service.entflucht(zerlegt[1])
    return raus


def properties_aus_json(roh: str | None) -> str:
    """Das alte Feld ``default_properties_json`` als properties-Text."""
    if not roh or not roh.strip():
        return ""
    try:
        daten = json.loads(roh)
    except ValueError:
        return ""
    if not isinstance(daten, dict):
        return ""
    zeilen = []
    for schluessel, wert in daten.items():
        if isinstance(wert, bool):
            wert = "true" if wert else "false"
        elif wert is None:
            wert = ""
        zeilen.append(f"{schluessel}={properties_service.fluchte(str(wert))}")
    return "\n".join(zeilen) + ("\n" if zeilen else "")


def pruefe_eintraege(eintraege: list[tuple[str, str]]) -> dict[str, str]:
    """Formularzeilen (Pfad, Inhalt) pruefen. Leerer Inhalt = Datei nicht in der Vorlage.

    Rueckgabe: Pfad -> Inhalt (Zeilenenden als ``\\n``). Wirft DateiVorlageFehler, BEVOR
    irgendetwas gespeichert ist.
    """
    raus: dict[str, str] = {}
    for roh_pfad, inhalt in eintraege:
        inhalt = _einheitliche_zeilen(inhalt or "")
        if not inhalt.strip() and not (roh_pfad or "").strip():
            continue
        if not inhalt.strip():
            continue
        pfad = normalisiere_pfad(roh_pfad)
        schluessel = pfad.lower()
        if any(p.lower() == schluessel for p in raus):
            raise DateiVorlageFehler(f"'{pfad}' steht doppelt in der Vorlage.")
        if len(inhalt) > MAX_INHALT_ZEICHEN:
            raise DateiVorlageFehler(f"'{pfad}' ist zu gross für eine Vorlage.")
        if not inhalt.endswith("\n"):
            inhalt += "\n"
        _pruefe_netzwerk_yaml(pfad, inhalt)
        raus[pfad] = inhalt
    return raus


def _pruefe_netzwerk_yaml(pfad: str, inhalt: str) -> None:
    """Setzt die Vorlage eine Netzwerk-Stelle (bungeecord, velocity.secret, ...)? -> ablehnen."""
    pfade = [stelle for datei, stelle in NETZWERK_YAML if datei.lower() == pfad.lower()]
    if not pfade:
        return
    import yaml

    try:
        daten = yaml.safe_load(inhalt)
    except yaml.YAMLError as exc:
        raise DateiVorlageFehler(f"'{pfad}' ist kein gültiges YAML ({exc}).") from exc
    gesetzt = [".".join(stelle) for stelle in pfade
               if _transfer._yaml_tiefenwert(daten, stelle) is not None]
    if gesetzt:
        raise DateiVorlageFehler(
            f"'{pfad}' setzt das Netzwerk-Setup ({', '.join(gesetzt)}). Das richtet der Manager "
            "je Server selbst ein - bitte diese Stellen aus der Vorlage entfernen.")


# ---------------------------------------------------------------- Speichern


def dateien_von(db: Session, template_id: int) -> list[ServerTemplateFile]:
    eintraege = list(db.scalars(
        select(ServerTemplateFile).where(ServerTemplateFile.template_id == template_id)))
    return sorted(eintraege, key=lambda e: (e.rel_path != SERVER_PROPERTIES, e.rel_path))


def datei_namen_je_template(db: Session) -> dict[int, list[str]]:
    raus: dict[int, list[str]] = {}
    for eintrag in db.scalars(select(ServerTemplateFile)):
        raus.setdefault(eintrag.template_id, []).append(eintrag.rel_path)
    for namen in raus.values():
        namen.sort(key=lambda n: (n != SERVER_PROPERTIES, n))
    return raus


def speichere_dateien(db: Session, template: ServerTemplate, dateien: dict[str, str]) -> None:
    """Die Datei-Vorlagen eines Templates ersetzen (Ergebnis von ``pruefe_eintraege``)."""
    db.execute(delete(ServerTemplateFile).where(ServerTemplateFile.template_id == template.id))
    for pfad, inhalt in dateien.items():
        db.add(ServerTemplateFile(template_id=template.id, rel_path=pfad, content=inhalt))
    db.commit()


def loesche_dateien(db: Session, template_id: int) -> None:
    db.execute(delete(ServerTemplateFile).where(ServerTemplateFile.template_id == template_id))


def vorlage_dateien(db: Session, template: ServerTemplate | None) -> dict[str, str]:
    """Alle Dateien, die dieses Template schreibt - einschliesslich des alten JSON-Felds.

    Das JSON-Feld kommt VOR den Text der server.properties-Vorlage: Bei doppeltem
    Schluessel gewinnt wie bei Java der letzte, also die Datei-Vorlage.
    """
    if template is None:
        return {}
    raus = {e.rel_path: e.content or "" for e in dateien_von(db, template.id)}
    alt = properties_aus_json(template.default_properties_json)
    if alt:
        raus[SERVER_PROPERTIES] = alt + raus.get(SERVER_PROPERTIES, "")
    return raus


# ---------------------------------------------------------------- Vorschau


def _ziel(server: Server, pfad: str) -> Path:
    basis = Path(server.base_path).expanduser().resolve()
    ziel = (basis / pfad).resolve()
    if not ziel.is_relative_to(basis):
        raise DateiVorlageFehler(f"'{pfad}' liegt ausserhalb des Serverordners.")
    return ziel


def _lies(ziel: Path) -> tuple[bytes | None, str]:
    if not ziel.is_file():
        return None, ""
    roh = ziel.read_bytes()
    text, _kodierung = properties_service.dekodiere(roh)
    return roh, text


def _stand(roh: bytes | None) -> str:
    if roh is None:
        return "fehlt"
    return hashlib.sha256(roh).hexdigest()[:16]


def plane(server: Server, dateien: dict[str, str]) -> list[dict[str, Any]]:
    """Was die Vorlage an diesem Server aendern wuerde - je Datei ein Eintrag.

    ``status``: "neu" (Datei fehlt), "aenderung" oder "gleich".
    """
    plan: list[dict[str, Any]] = []
    for pfad in sorted(dateien, key=lambda n: (n != SERVER_PROPERTIES, n)):
        inhalt = dateien[pfad]
        ziel = _ziel(server, pfad)
        roh, alt_text = _lies(ziel)
        eintrag: dict[str, Any] = {
            "pfad": pfad,
            "existiert": roh is not None,
            "stand": _stand(roh),
            "aenderungen": [],
            "uebersprungen": [],
            "diff": [],
        }
        if ist_properties(pfad):
            eintrag["art"] = "properties"
            vorher = properties_paare(alt_text) if roh is not None else {}
            for schluessel, wert in properties_paare(inhalt).items():
                if schluessel in GESCHUETZTE_SCHLUESSEL:
                    eintrag["uebersprungen"].append(schluessel)
                    continue
                alt = vorher.get(schluessel)
                if alt != wert:
                    eintrag["aenderungen"].append(
                        {"schluessel": schluessel, "alt": alt, "neu": wert})
            geaendert = bool(eintrag["aenderungen"])
        else:
            eintrag["art"] = "ganz"
            alt_norm = _einheitliche_zeilen(alt_text)
            geaendert = roh is None or alt_norm != inhalt
            if geaendert:
                diff = list(difflib.unified_diff(
                    alt_norm.splitlines(), inhalt.splitlines(),
                    fromfile=f"{pfad} (jetzt)", tofile=f"{pfad} (Vorlage)",
                    lineterm="", n=2))
                if len(diff) > MAX_DIFF_ZEILEN:
                    rest = len(diff) - MAX_DIFF_ZEILEN
                    diff = diff[:MAX_DIFF_ZEILEN] + [f"... {rest} weitere Zeilen"]
                eintrag["diff"] = diff
        if roh is None:
            eintrag["status"] = "neu" if geaendert else "gleich"
        else:
            eintrag["status"] = "aenderung" if geaendert else "gleich"
        plan.append(eintrag)
    return plan


def stand_von(plan: list[dict[str, Any]]) -> str:
    """Ein Fingerabdruck aller Zieldateien zum Zeitpunkt der Vorschau."""
    teile = "|".join(f"{e['pfad']}:{e['stand']}" for e in plan)
    return hashlib.sha256(teile.encode("utf-8")).hexdigest()[:24]


# ---------------------------------------------------------------- Anwenden


def _schreibe_ganz(ziel: Path, inhalt: str, alt_roh: bytes | None) -> None:
    text = inhalt
    if alt_roh is not None and b"\r\n" in alt_roh:
        text = text.replace("\n", "\r\n")   # Zeilenenden der vorhandenen Datei behalten
    ziel.parent.mkdir(parents=True, exist_ok=True)
    ziel.write_bytes(text.encode("utf-8"))


def wende_an(
    server: Server,
    dateien: dict[str, str],
    *,
    auswahl: set[str] | None = None,
    erwarteter_stand: str | None = None,
) -> tuple[list[str], list[str]]:
    """Die Vorlage schreiben. Rueckgabe: (geschriebene Dateien, Warnungen).

    ``erwarteter_stand`` aus der Vorschau: Weicht der Stand ab, wird NICHTS geschrieben.
    ``auswahl``: nur diese Pfade (None = alle).
    """
    plan = plane(server, dateien)
    if erwarteter_stand is not None and stand_von(plan) != erwarteter_stand:
        raise DateiVorlageFehler(
            "Die Dateien haben sich seit der Vorschau geändert - bitte die Vorschau neu "
            "laden und erneut prüfen.")
    geschrieben: list[str] = []
    warnungen: list[str] = []
    for eintrag in plan:
        pfad = eintrag["pfad"]
        if auswahl is not None and pfad not in auswahl:
            continue
        if eintrag["status"] == "gleich":
            continue
        ziel = _ziel(server, pfad)
        try:
            if eintrag["art"] == "properties":
                for aenderung in eintrag["aenderungen"]:
                    warnung = properties_service.schreibe_wert(
                        ziel, aenderung["schluessel"], aenderung["neu"])
                    if warnung:
                        warnungen.append(f"{pfad}: {warnung}")
            else:
                alt_roh, _ = _lies(ziel)
                _schreibe_ganz(ziel, dateien[pfad], alt_roh)
        except OSError as exc:
            warnungen.append(f"{pfad}: nicht schreibbar ({exc})")
            continue
        geschrieben.append(pfad)
    return geschrieben, warnungen


def wende_bei_erstellung_an(db: Session, server: Server, template: ServerTemplate | None) -> list[str]:
    """Nach dem Erstellen: die Datei-Vorlagen des Templates schreiben. Rueckgabe: Hinweise."""
    dateien = vorlage_dateien(db, template)
    if not dateien:
        return []
    try:
        geschrieben, warnungen = wende_an(server, dateien)
    except (OSError, DateiVorlageFehler) as exc:
        return [f"Datei-Vorlagen nicht angewendet: {exc}"]
    hinweise: list[str] = []
    if geschrieben:
        hinweise.append(
            f"Datei-Vorlagen aus Template '{template.name}' angewendet: "
            + ", ".join(geschrieben))
    hinweise.extend(warnungen)
    return hinweise
