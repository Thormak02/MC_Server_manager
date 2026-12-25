"""Eine Mod, die CurseForge nicht herausgibt, bei Modrinth finden [25.12.2026].

ERST DIESELBE DATEI: CurseForge nennt die SHA-1 auch fuer gesperrte Dateien; Modrinth sucht
danach. SONST DIESELBE MOD IN DERSELBEN VERSION, passend zu Minecraft-Version und Loader. Eine
Zuordnung zwischen beiden Seiten gibt es nicht, und ein gleicher Name beweist nichts - unter ihm
koennte ein fremdes Jar auf den Server kommen. Verlangt wird darum: gleicher Name UND entweder
derselbe Dateiname oder dieselbe Versionsnummer vom selben Autor. Reicht das nicht, kommt die
Mod auf die Liste der fehlenden.
"""
from __future__ import annotations

import hashlib
import json
import logging
import os
import re
import urllib.parse
import urllib.request
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any

from app.services import content_service as cs

LOG = logging.getLogger(__name__)
KANDIDATEN = 5
_LOADER = ("neoforge", "forge", "fabric", "quilt", "mc", "minecraft")


@dataclass(frozen=True)
class Gesucht:
    """Was CurseForge ueber die Datei sagt, die es nicht herausgibt."""

    projekt_id: str
    datei_id: str
    content_type: str = "mod"
    name: str = ""
    slug: str = ""
    fassung: str = ""
    datei: str = ""
    sha1: str = ""
    groesse: int = 0
    link: str = ""
    autoren: tuple[str, ...] = field(default_factory=tuple)


@dataclass(frozen=True)
class Treffer:
    art: str            # "gleich" | "version"
    projekt_id: str
    version_id: str
    fassung: str
    datei: str
    url: str
    sha1: str
    sha512: str


def _norm(wert: object) -> str:
    return re.sub(r"[^a-z0-9]+", "", str(wert or "").lower())


def _kern_version(wert: str, mc_version: str) -> str:
    """``1.20.1-forge-4.3.2`` -> ``4.3.2``: ohne Minecraft-Version und Loader."""
    text = str(wert or "").lower()
    if mc_version:
        text = re.sub(r"(?<![\d.])" + re.escape(mc_version.lower()) + r"(?![\d.]*\d)", " ", text)
    for wort in _LOADER:
        text = re.sub(rf"(?<![a-z]){wort}(?![a-z])", " ", text)
    zahlen = re.findall(r"\d+(?:\.\d+)+(?:[-+.]?(?:alpha|beta|rc|build|a|b|r)?[-.]?\d+)*", text)
    return zahlen[0] if len(zahlen) == 1 else ""


def _treffer(art: str, version: dict[str, Any], datei: dict[str, Any]) -> Treffer | None:
    url = str(datei.get("url") or "")
    summen = datei.get("hashes") or {}
    name = Path(str(datei.get("filename") or "")).name
    if not url.startswith("https://") or not name or not (summen.get("sha512") or summen.get("sha1")):
        return None
    return Treffer(art=art, projekt_id=str(version.get("project_id") or ""),
                   version_id=str(version.get("id") or ""),
                   fassung=str(version.get("version_number") or ""), datei=name, url=url,
                   sha1=str(summen.get("sha1") or "").lower(),
                   sha512=str(summen.get("sha512") or "").lower())


def _dieselbe_datei(g: Gesucht) -> Treffer | None:
    if not g.sha1:
        return None
    version = cs.find_modrinth_versions_by_hashes([g.sha1]).get(g.sha1.lower())
    if not isinstance(version, dict):
        return None
    # Nicht die Hauptdatei der Version, sondern genau die mit dieser Summe.
    for datei in version.get("files") or []:
        if str((datei.get("hashes") or {}).get("sha1") or "").lower() == g.sha1.lower():
            return _treffer("gleich", version, datei)
    return None


def _projekte(g: Gesucht) -> list[dict[str, Any]]:
    kopf = cs._modrinth_headers()
    gefunden: dict[str, dict[str, Any]] = {}
    if g.slug:
        try:
            projekt = cs._request_json(
                f"{cs.MODRINTH_BASE}/project/{urllib.parse.quote(g.slug, safe='')}", kopf)
            if isinstance(projekt, dict) and projekt.get("id"):
                gefunden[str(projekt["id"])] = projekt
        except ValueError as fehler:
            if "HTTP 404" not in str(fehler):
                raise
    if g.name:
        anfrage = urllib.parse.urlencode({
            "query": g.name, "limit": KANDIDATEN,
            "facets": json.dumps([[f"project_type:{g.content_type}"]])})
        antwort = cs._request_json(f"{cs.MODRINTH_BASE}/search?{anfrage}", kopf)
        for treffer in (antwort.get("hits") or []) if isinstance(antwort, dict) else []:
            nummer = str(treffer.get("project_id") or "")
            if nummer:
                gefunden.setdefault(nummer, {**treffer, "id": nummer})
    return [p for p in gefunden.values() if _norm(p.get("title")) == _norm(g.name)]


def _gleicher_autor(projekt_id: str, g: Gesucht) -> bool:
    if not g.autoren:
        return False
    team = cs._request_json(
        f"{cs.MODRINTH_BASE}/project/{urllib.parse.quote(projekt_id, safe='')}/members",
        cs._modrinth_headers())
    namen = {_norm((m.get("user") or {}).get(feld)) for m in team if isinstance(m, dict)
             for feld in ("username", "name")} if isinstance(team, list) else set()
    return bool({_norm(a) for a in g.autoren if _norm(a)} & (namen - {""}))


def _dieselbe_version(g: Gesucht, mc_version: str, loader: str) -> Treffer | None:
    if not (g.name and mc_version and loader):
        return None
    gesucht = _kern_version(g.datei, mc_version) or _kern_version(g.fassung, mc_version)
    for projekt in _projekte(g):
        nummer = str(projekt["id"])
        frage = urllib.parse.urlencode({"loaders": json.dumps([loader]),
                                        "game_versions": json.dumps([mc_version])})
        versionen = cs._request_json(
            f"{cs.MODRINTH_BASE}/project/{urllib.parse.quote(nummer, safe='')}/version?{frage}",
            cs._modrinth_headers())
        versionen = [v for v in versionen if isinstance(v, dict)] if isinstance(versionen, list) else []
        for version in versionen:
            for datei in version.get("files") or []:
                if g.datei and str(datei.get("filename") or "").lower() == g.datei.lower():
                    return _treffer("version", version, datei)
        gleiche = [v for v in versionen if gesucht
                   and _kern_version(str(v.get("version_number") or ""), mc_version) == gesucht]
        if len(gleiche) == 1 and _gleicher_autor(nummer, g):
            dateien = gleiche[0].get("files") or []
            haupt = next((d for d in dateien if d.get("primary")), dateien[0] if dateien else None)
            if haupt:
                return _treffer("version", gleiche[0], haupt)
    return None


def suche(g: Gesucht, *, mc_version: str | None, loader: str | None) -> Treffer | None:
    """Der Ersatz bei Modrinth oder ``None``. Eine Stoerung dort ist kein Fehler des Imports."""
    try:
        return _dieselbe_datei(g) or _dieselbe_version(g, str(mc_version or ""), str(loader or ""))
    except Exception as fehler:  # noqa: BLE001 - dann steht die Mod eben auf der Liste
        LOG.warning("Modrinth-Suche nach %s gescheitert: %s", g.name or g.projekt_id, fehler)
        return None


def lade(treffer: Treffer, ziel: Path) -> None:
    """Herunterladen und Summe pruefen; erst danach liegt die Datei unter ihrem Namen."""
    ziel.parent.mkdir(parents=True, exist_ok=True)
    halb = ziel.with_name(ziel.name + ".teil")
    h512, h1 = hashlib.sha512(), hashlib.sha1()
    try:
        anfrage = urllib.request.Request(treffer.url, headers=cs._modrinth_headers())
        with urllib.request.urlopen(anfrage, timeout=60, context=cs._tls_context()) as quelle, \
                halb.open("wb") as datei:
            while stueck := quelle.read(1 << 20):
                h512.update(stueck)
                h1.update(stueck)
                datei.write(stueck)
        ist, soll = (h512.hexdigest(), treffer.sha512) if treffer.sha512 else (h1.hexdigest(),
                                                                               treffer.sha1)
        if ist != soll:
            raise ValueError("Prüfsumme stimmt nicht überein.")
        os.replace(halb, ziel)
    finally:
        halb.unlink(missing_ok=True)


def ersetze(db, server, g: Gesucht, *, user_id: int | None, zeile=None) -> str:
    """Suchen, laden, eintragen. Rueckgabe: ``gleich``, ``version`` oder leer (kein Ersatz).
    ``zeile``: die Zeile der Liste, die damit erledigt ist (erneuter Versuch)."""
    from app.models.installed_content import InstalledContent

    treffer = suche(g, mc_version=cs._expected_server_mc_version(server),
                    loader=cs._expected_server_loader(server, g.content_type))
    if treffer is None:
        return ""
    ziel = cs._content_file_path(server, g.content_type, treffer.datei)
    try:
        lade(treffer, ziel)
    except Exception as fehler:  # noqa: BLE001 - dann steht die Mod auf der Liste
        LOG.warning("Ersatz fuer %s nicht geladen: %s", g.name, fehler)
        return ""
    if zeile is not None:
        from app.services import fehlende_service

        fehlende_service._hake_ab(db, server, zeile, ziel, treffer.art, user_id)
        return treffer.art
    db.add(InstalledContent(
        server_id=server.id, provider_name="modrinth", content_type=g.content_type,
        external_project_id=treffer.projekt_id, external_version_id=treffer.version_id,
        name=g.name or treffer.datei, version_label=treffer.fassung or None,
        file_name=ziel.name, installed_by_user_id=user_id))
    db.commit()
    return treffer.art
