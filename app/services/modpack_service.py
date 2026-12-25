from __future__ import annotations

import json
import re
import secrets
import shutil
import time
import urllib.parse
import zipfile
from collections import Counter
from pathlib import Path, PurePosixPath
from typing import Iterable

from sqlalchemy import delete, select
from sqlalchemy.orm import Session

from app.core.config import get_settings
from app.models.installed_content import InstalledContent
from app.models.pending_modpack_install import PendingModpackInstall
from app.models.server import Server
from app.models.server_modpack_state import ServerModpackState
from app.schemas.modpack import (
    ModpackExecuteResponse,
    ModpackImportEntry,
    ModpackPreviewResponse,
    ModpackPreviewSnapshot,
)
from app.services import audit_service, content_service, modpack_update_service


_MODRINTH_VERSION_URL_RE = re.compile(
    r"/data/(?P<project>[^/]+)/versions/(?P<version>[^/]+)/",
    re.IGNORECASE,
)
_VALID_IMPORT_SOURCES = {"local_archive", "modrinth", "curseforge"}
_SUPPORTED_SERVER_TYPES = {"vanilla", "paper", "spigot", "fabric", "forge", "neoforge"}
_MAX_PREVIEW_AGE_SECONDS = 24 * 60 * 60


def _preview_store_root() -> Path:
    settings = get_settings()
    root = settings.data_dir / "modpack_previews"
    root.mkdir(parents=True, exist_ok=True)
    return root


def _token_dir(token: str) -> Path:
    return _preview_store_root() / token


def _snapshot_file(token: str) -> Path:
    return _token_dir(token) / "snapshot.json"


def _archive_file(token: str) -> Path:
    return _token_dir(token) / "archive.zip"


def _cleanup_stale_previews() -> None:
    root = _preview_store_root()
    now_ts = time.time()
    # Vorgemerktes nie: Ein Update darf Tage auf seine Freigabe oder den naechsten Start
    # warten. Ist die Datenbank nicht zu fragen, wird gar nicht aufgeraeumt.
    try:
        from app.db.session import SessionLocal

        with SessionLocal() as db:
            vorgemerkt = set(db.scalars(select(PendingModpackInstall.preview_token)))
    except Exception:  # noqa: BLE001
        return
    for child in root.iterdir():
        if not child.is_dir() or child.name in vorgemerkt:
            continue
        try:
            age = now_ts - child.stat().st_mtime
        except OSError:
            continue
        if age <= _MAX_PREVIEW_AGE_SECONDS:
            continue
        shutil.rmtree(child, ignore_errors=True)


def _safe_relative_path(raw_path: str) -> Path:
    normalized = raw_path.replace("\\", "/").strip()
    if not normalized:
        raise ValueError("Leerer relativer Pfad.")
    pure = PurePosixPath(normalized)
    if pure.is_absolute():
        raise ValueError("Absolute Pfade sind nicht erlaubt.")
    parts = [part for part in pure.parts if part not in {"", "."}]
    if any(part == ".." for part in parts):
        raise ValueError("Pfad darf nicht aus dem Zielordner ausbrechen.")
    if not parts:
        raise ValueError("Ungültiger relativer Pfad.")
    return Path(*parts)


def _recommended_server_type(loader: str | None) -> str:
    normalized = (loader or "").strip().lower()
    if normalized in _SUPPORTED_SERVER_TYPES:
        return normalized
    if normalized == "quilt":
        return "fabric"
    return "vanilla"


def _parse_loader_id(loader_id: str | None) -> tuple[str | None, str | None]:
    if not loader_id:
        return None, None
    normalized = loader_id.strip()
    lower = normalized.lower()
    known_prefixes = (
        "forge-",
        "fabric-loader-",
        "fabric-",
        "quilt-loader-",
        "quilt-",
        "neoforge-",
        "paper-",
        "spigot-",
        "vanilla-",
    )
    for prefix in known_prefixes:
        if lower.startswith(prefix):
            loader = prefix.replace("-loader", "").rstrip("-")
            version = normalized[len(prefix) :].strip() or None
            return loader, version
    return lower, None


def _modrinth_loader_and_version(dependencies: dict[str, object]) -> tuple[str | None, str | None]:
    keys = (
        ("forge", "forge"),
        ("fabric-loader", "fabric"),
        ("quilt-loader", "quilt"),
        ("neoforge", "neoforge"),
        ("paper", "paper"),
        ("spigot", "spigot"),
    )
    for key, loader_name in keys:
        value = dependencies.get(key)
        if value:
            return loader_name, str(value)
    return None, None


def _extract_modrinth_ids_from_url(url: str) -> tuple[str | None, str | None]:
    parsed = urllib.parse.urlparse(url)
    match = _MODRINTH_VERSION_URL_RE.search(parsed.path)
    if not match:
        parts = [part for part in parsed.path.split("/") if part]
        if not parts:
            return None, None
        lower_parts = [part.lower() for part in parts]

        project_id: str | None = None
        version_id: str | None = None

        if "version" in lower_parts:
            index = lower_parts.index("version")
            if index + 1 < len(parts):
                version_id = parts[index + 1]
            if index - 1 >= 0:
                parent = parts[index - 1]
                parent_lower = parent.lower()
                if parent_lower not in {"project", "mod", "modpack", "plugin", "resourcepack", "shader", "datapack"}:
                    project_id = parent

        if not project_id and len(parts) >= 2:
            if lower_parts[0] in {"project", "mod", "modpack", "plugin", "resourcepack", "shader", "datapack"}:
                project_id = parts[1]

        return project_id, version_id
    return match.group("project"), match.group("version")


def _is_http_404_error(exc: Exception) -> bool:
    return "HTTP 404" in str(exc).upper()


def _looks_like_server_pack_name(value: str) -> bool:
    normalized = value.strip().lower()
    if not normalized:
        return False
    markers = ("server", "serverpack", "server-pack", "serverfiles", "server-files")
    return any(marker in normalized for marker in markers)


def _pick_modrinth_archive_file(files: list[dict], *, prefer_server_pack: bool) -> tuple[dict | None, bool]:
    candidates = [item for item in files if isinstance(item, dict)]
    if not candidates:
        return None, False

    if prefer_server_pack:
        for item in candidates:
            file_name = str(item.get("filename") or item.get("name") or "").strip()
            if _looks_like_server_pack_name(file_name):
                return item, True

    primary = next((item for item in candidates if bool(item.get("primary"))), candidates[0])
    file_name = str(primary.get("filename") or primary.get("name") or "").strip()
    return primary, _looks_like_server_pack_name(file_name)


def _modrinth_version_has_server_pack(version_payload: dict) -> bool:
    if not isinstance(version_payload, dict):
        return False
    files = version_payload.get("files")
    if isinstance(files, list):
        for item in files:
            if not isinstance(item, dict):
                continue
            file_name = str(item.get("filename") or item.get("name") or "").strip()
            if _looks_like_server_pack_name(file_name):
                return True
    version_name = str(version_payload.get("name") or version_payload.get("version_number") or "").strip()
    return _looks_like_server_pack_name(version_name)


def _is_modrinth_client_only_entry(file_item: dict) -> bool:
    if not isinstance(file_item, dict):
        return False
    env = file_item.get("env")
    if not isinstance(env, dict):
        return False
    server = str(env.get("server") or "").strip().lower()
    return server == "unsupported"


def _is_curseforge_server_pack_file(file_payload: dict[str, object]) -> bool:
    if not isinstance(file_payload, dict):
        return False
    return bool(file_payload.get("isServerPack"))


def _count_files_under_roots(zip_file: zipfile.ZipFile, roots: Iterable[str]) -> int:
    prefixes = [f"{root.strip('/').replace('\\', '/')}/" for root in roots if root.strip("/")]
    if not prefixes:
        return 0
    count = 0
    for info in zip_file.infolist():
        if info.is_dir():
            continue
        normalized = info.filename.replace("\\", "/")
        if any(normalized.startswith(prefix) for prefix in prefixes):
            count += 1
    return count


def _parse_modrinth_archive(
    token: str,
    archive_path: Path,
    source: str,
    source_ref: str | None,
    *,
    client_filter_fallback: bool = False,
) -> ModpackPreviewSnapshot:
    warnings: list[str] = []
    with zipfile.ZipFile(archive_path, "r") as zipped:
        try:
            index_raw = zipped.read("modrinth.index.json")
        except KeyError as exc:
            raise ValueError("modrinth.index.json fehlt im Archiv.") from exc

        index_payload = json.loads(index_raw.decode("utf-8"))
        dependencies = index_payload.get("dependencies") or {}
        if not isinstance(dependencies, dict):
            dependencies = {}

        loader, loader_version = _modrinth_loader_and_version(dependencies)
        mc_version = str(dependencies.get("minecraft") or "") or None
        files = index_payload.get("files") or []
        if not isinstance(files, list):
            files = []

        entries: list[ModpackImportEntry] = []
        for file_item in files:
            if not isinstance(file_item, dict):
                continue
            raw_path = str(file_item.get("path") or "").strip()
            if not raw_path:
                continue
            try:
                safe_path = _safe_relative_path(raw_path)
            except ValueError:
                warnings.append(f"Datei mit ungültigem Pfad übersprungen: {raw_path}")
                continue

            normalized_path = safe_path.as_posix().lower()
            if not (normalized_path.startswith("mods/") or normalized_path.startswith("plugins/")):
                continue
            if client_filter_fallback and _is_modrinth_client_only_entry(file_item):
                warnings.append(f"Client-only Datei übersprungen: {safe_path.as_posix()}")
                continue

            downloads = file_item.get("downloads") or []
            if not isinstance(downloads, list):
                downloads = []
            download_url = next(
                (
                    str(item).strip()
                    for item in downloads
                    if str(item).strip().startswith(("http://", "https://"))
                ),
                "",
            )
            if not download_url:
                warnings.append(f"Keine Download-URL für {safe_path.as_posix()}.")
                continue

            project_id, version_id = _extract_modrinth_ids_from_url(download_url)
            entries.append(
                ModpackImportEntry(
                    name=safe_path.name,
                    path=safe_path.as_posix(),
                    provider_name="modrinth",
                    content_type="plugin" if normalized_path.startswith("plugins/") else "mod",
                    required=True,
                    project_id=project_id,
                    version_id=version_id,
                    download_url=download_url,
                )
            )

        override_roots = [root for root in ("overrides", "server-overrides") if _count_files_under_roots(zipped, [root]) > 0]
        override_file_count = _count_files_under_roots(zipped, override_roots)

        return ModpackPreviewSnapshot(
            token=token,
            source=source,
            source_ref=source_ref,
            pack_format="modrinth",
            pack_name=str(index_payload.get("name") or "Modrinth Modpack"),
            pack_version=str(index_payload.get("versionId") or "") or None,
            mc_version=mc_version,
            loader=loader,
            loader_version=loader_version,
            recommended_server_type=_recommended_server_type(loader),
            entries=entries,
            override_roots=override_roots,
            override_file_count=override_file_count,
            client_filter_fallback=client_filter_fallback,
            warnings=warnings,
        )


def _parse_curseforge_archive(
    token: str,
    archive_path: Path,
    source: str,
    source_ref: str | None,
    *,
    client_filter_fallback: bool = False,
) -> ModpackPreviewSnapshot:
    warnings: list[str] = []
    with zipfile.ZipFile(archive_path, "r") as zipped:
        try:
            manifest_raw = zipped.read("manifest.json")
        except KeyError as exc:
            raise ValueError("manifest.json fehlt im CurseForge-Archiv.") from exc

        manifest_payload = json.loads(manifest_raw.decode("utf-8"))
        minecraft = manifest_payload.get("minecraft") or {}
        if not isinstance(minecraft, dict):
            minecraft = {}

        mc_version = str(minecraft.get("version") or "") or None
        mod_loaders = minecraft.get("modLoaders") or []
        if not isinstance(mod_loaders, list):
            mod_loaders = []
        loader_id = None
        for item in mod_loaders:
            if not isinstance(item, dict):
                continue
            if bool(item.get("primary")):
                loader_id = str(item.get("id") or "").strip()
                break
        if not loader_id and mod_loaders and isinstance(mod_loaders[0], dict):
            loader_id = str(mod_loaders[0].get("id") or "").strip()
        loader, loader_version = _parse_loader_id(loader_id)

        files = manifest_payload.get("files") or []
        if not isinstance(files, list):
            files = []
        entries: list[ModpackImportEntry] = []
        for file_item in files:
            if not isinstance(file_item, dict):
                continue
            project_id = int(file_item.get("projectID") or 0)
            file_id = int(file_item.get("fileID") or 0)
            if project_id <= 0 or file_id <= 0:
                continue
            entries.append(
                ModpackImportEntry(
                    name=f"project-{project_id}",
                    path=f"mods/{project_id}-{file_id}.jar",
                    provider_name="curseforge",
                    content_type="mod",
                    required=bool(file_item.get("required", True)),
                    project_id=str(project_id),
                    version_id=str(file_id),
                )
            )

        overrides_root = str(manifest_payload.get("overrides") or "overrides").strip()
        override_roots = [overrides_root] if overrides_root else []
        override_file_count = _count_files_under_roots(zipped, override_roots)

        return ModpackPreviewSnapshot(
            token=token,
            source=source,
            source_ref=source_ref,
            pack_format="curseforge",
            pack_name=str(manifest_payload.get("name") or "CurseForge Modpack"),
            pack_version=str(manifest_payload.get("version") or "") or None,
            mc_version=mc_version,
            loader=loader,
            loader_version=loader_version,
            recommended_server_type=_recommended_server_type(loader),
            entries=entries,
            override_roots=override_roots,
            override_file_count=override_file_count,
            client_filter_fallback=client_filter_fallback,
            warnings=warnings,
        )


# --------------------------------------------------------------------------- #
# Prebuilt Server-Packs (z.B. CurseForge/ServerPackCreator-Format)
# --------------------------------------------------------------------------- #
# Diese Archive enthalten KEINE manifest.json/modrinth.index.json, sondern ein
# fertiges Server-Verzeichnis (mods/, config/, world/, Start-Skripte). Der Import
# uebernimmt den Inhalt 1:1; Loader/Version werden aus variables.txt bzw. den
# Jar-Namen erkannt.
_SERVER_PACK_CONTENT_DIRS = {
    "mods",
    "config",
    "defaultconfigs",
    "kubejs",
    "scripts",
    "world",
    "resourcepacks",
    "shaderpacks",
    "libraries",
}
_SERVER_PACK_MARKER_FILES = {
    "variables.txt",
    "server.properties",
    "start.sh",
    "start.bat",
    "start.ps1",
    "run.sh",
    "run.bat",
    "startserver.bat",
    "serverstart.bat",
    "serverstart.sh",
}
_LOADER_JAR_RE = re.compile(r"^(neoforge|forge|fabric|quilt)[-_].*\.jar$", re.IGNORECASE)


def _normalize_server_pack_loader(value: str | None) -> str | None:
    normalized = (value or "").strip().lower()
    if not normalized:
        return None
    if normalized.startswith("neoforge") or normalized.startswith("neo-forge"):
        return "neoforge"
    if normalized.startswith("forge"):
        return "forge"
    if normalized.startswith("legacyfabric") or normalized.startswith("fabric"):
        return "fabric"
    if normalized.startswith("quilt"):
        return "quilt"
    return None


def _looks_like_server_pack(names: Iterable[str]) -> bool:
    lowered = [str(name).replace("\\", "/").lower() for name in names]
    for norm in lowered:
        base = norm.rsplit("/", 1)[-1]
        if base in _SERVER_PACK_MARKER_FILES:
            return True
        if _LOADER_JAR_RE.match(base):
            return True
        if ("/" + norm).find("/mods/") >= 0 and norm.endswith(".jar"):
            return True
    return False


def _server_pack_base_prefix(names: Iterable[str]) -> str:
    """Einzelnen Wrapper-Ordner erkennen (z.B. ``Pack/mods/...``) und zurueckgeben.

    Liegt der Inhalt direkt im Archiv-Root, wird ``""`` zurueckgegeben.
    """
    tops: set[str] = set()
    has_root_file = False
    for raw in names:
        norm = str(raw).replace("\\", "/").strip("/")
        if not norm:
            continue
        parts = norm.split("/")
        tops.add(parts[0])
        if len(parts) == 1 and not str(raw).endswith("/"):
            has_root_file = True
    if any(top.lower() in _SERVER_PACK_CONTENT_DIRS for top in tops):
        return ""
    if any(top.lower() in _SERVER_PACK_MARKER_FILES for top in tops):
        return ""
    if len(tops) == 1 and not has_root_file:
        return f"{next(iter(tops))}/"
    return ""


def _read_server_pack_variables(zipped: zipfile.ZipFile, names: Iterable[str]) -> dict[str, str]:
    member = next(
        (
            name
            for name in names
            if str(name).replace("\\", "/").rsplit("/", 1)[-1].lower() == "variables.txt"
        ),
        None,
    )
    if not member:
        return {}
    try:
        # utf-8-sig entfernt ein evtl. vorhandenes BOM (Windows-Editoren), sonst
        # bekaeme der erste Schluessel (MINECRAFT_VERSION) ein fuehrendes U+FEFF.
        text = zipped.read(member).decode("utf-8-sig", "ignore")
    except (KeyError, OSError):
        return {}
    values: dict[str, str] = {}
    for line in text.splitlines():
        stripped = line.strip()
        if not stripped or stripped.startswith("#") or "=" not in stripped:
            continue
        key, value = stripped.split("=", 1)
        values[key.strip().upper()] = value.strip().strip('"').strip("'")
    return values


def _detect_server_pack_metadata(
    zipped: zipfile.ZipFile, names: list[str]
) -> tuple[str | None, str | None, str | None]:
    variables = _read_server_pack_variables(zipped, names)
    mc_version = (variables.get("MINECRAFT_VERSION") or "").strip() or None
    loader = _normalize_server_pack_loader(variables.get("MODLOADER"))
    loader_version = (variables.get("MODLOADER_VERSION") or "").strip() or None

    if not loader:
        for raw in names:
            match = _LOADER_JAR_RE.match(str(raw).replace("\\", "/").rsplit("/", 1)[-1])
            if match:
                loader = _normalize_server_pack_loader(match.group(1))
                break

    if not mc_version:
        # Nur echte Mod-Jars beruecksichtigen (Loader-/Library-Jars tragen ihre
        # eigene Version, z.B. neoforge-21.1.66 -> darf NICHT als MC 1.1.66 zaehlen).
        mod_jar_names: list[str] = []
        for raw in names:
            lowered = str(raw).replace("\\", "/").lower()
            if not lowered.endswith(".jar"):
                continue
            if ("/" + lowered).find("/mods/") < 0:
                continue
            base = str(raw).replace("\\", "/").rsplit("/", 1)[-1]
            if _LOADER_JAR_RE.match(base):
                continue
            mod_jar_names.append(base)
        # Nur eigenstaendige 1.x(.y)-Tokens: das vorangestellte (?<!\d) verhindert
        # Treffer INNERHALB laengerer Versionen (21.1.66, guava-31.1, ...).
        tokens = re.findall(r"(?<!\d)1\.\d{1,2}(?:\.\d{1,2})?", " ".join(mod_jar_names))
        if tokens:
            mc_version = Counter(tokens).most_common(1)[0][0]

    return mc_version, loader, loader_version


def _parse_server_pack_archive(
    token: str,
    archive_path: Path,
    source: str,
    source_ref: str | None,
) -> ModpackPreviewSnapshot:
    warnings: list[str] = []
    with zipfile.ZipFile(archive_path, "r") as zipped:
        names = list(zipped.namelist())
        base_prefix = _server_pack_base_prefix(names)
        mc_version, loader, loader_version = _detect_server_pack_metadata(zipped, names)

        file_count = 0
        for info in zipped.infolist():
            if info.is_dir():
                continue
            normalized = info.filename.replace("\\", "/")
            if base_prefix and not normalized.startswith(base_prefix):
                continue
            file_count += 1

    warnings.append(
        "Dediziertes Server-Pack erkannt: enthält fertige Mods/Konfiguration. "
        "Der Inhalt wird 1:1 übernommen; einzelne Mods werden nicht separat verwaltet."
    )
    if not mc_version:
        warnings.append(
            "Minecraft-Version nicht automatisch erkannt – bitte im Formular setzen."
        )
    if not loader:
        warnings.append(
            "Modloader nicht automatisch erkannt – bitte Servertyp im Formular wählen."
        )

    return ModpackPreviewSnapshot(
        token=token,
        source=source,
        source_ref=source_ref,
        pack_format="server_pack",
        pack_name="Server-Pack",
        pack_version=None,
        mc_version=mc_version,
        loader=loader,
        loader_version=loader_version,
        recommended_server_type=_recommended_server_type(loader),
        entries=[],
        override_roots=[base_prefix.rstrip("/")] if base_prefix else [],
        override_file_count=file_count,
        client_filter_fallback=False,
        warnings=warnings,
    )


def _parse_archive(
    token: str,
    archive_path: Path,
    source: str,
    source_ref: str | None,
    *,
    client_filter_fallback: bool = False,
) -> ModpackPreviewSnapshot:
    try:
        with zipfile.ZipFile(archive_path, "r") as zipped:
            names = {name.replace("\\", "/") for name in zipped.namelist()}
    except zipfile.BadZipFile as exc:
        raise ValueError("Ungültiges Archiv. Bitte ZIP/MRPACK verwenden.") from exc

    if "modrinth.index.json" in names:
        return _parse_modrinth_archive(
            token,
            archive_path,
            source,
            source_ref,
            client_filter_fallback=client_filter_fallback,
        )
    if "manifest.json" in names:
        return _parse_curseforge_archive(
            token,
            archive_path,
            source,
            source_ref,
            client_filter_fallback=client_filter_fallback,
        )
    if _looks_like_server_pack(names):
        # Fertiges Server-Pack ohne Manifest -> Inhalt direkt uebernehmen.
        return _parse_server_pack_archive(token, archive_path, source, source_ref)
    raise ValueError("Archiv enthält weder modrinth.index.json noch manifest.json.")


def _download_modrinth_archive(
    preview_archive_path: Path,
    reference: str | None,
    explicit_version_id: str | None,
    *,
    decision: dict[str, object] | None = None,
) -> str:
    version_id = (explicit_version_id or "").strip()
    source_ref = (reference or "").strip() or None
    if source_ref and "modrinth.com" in source_ref.lower():
        parsed_project_id, parsed_version_id = _extract_modrinth_ids_from_url(source_ref)
        if parsed_version_id and not version_id:
            version_id = parsed_version_id
        if parsed_project_id:
            source_ref = parsed_project_id

    def _load_version_payload(resolved_version_id: str) -> dict:
        payload = content_service._request_json(
            f"{content_service.MODRINTH_BASE}/version/{resolved_version_id}",
            headers=content_service._modrinth_headers(),
        )
        if not isinstance(payload, dict):
            raise ValueError("Ungültige Antwort von Modrinth (Version).")
        return payload

    selected_server_pack = False
    project_id_hint: str | None = None
    if version_id:
        version_payload = _load_version_payload(version_id)
    else:
        project_ref = (source_ref or "").strip()
        if not project_ref:
            raise ValueError("Modrinth Referenz oder Version-ID ist erforderlich.")
        try:
            versions_payload = content_service._request_json(
                f"{content_service.MODRINTH_BASE}/project/{project_ref}/version",
                headers=content_service._modrinth_headers(),
            )
            versions = versions_payload if isinstance(versions_payload, list) else []
            if not versions:
                raise ValueError("Keine Modrinth-Versionen für dieses Projekt gefunden.")
            versions.sort(key=lambda item: str(item.get("date_published") or ""), reverse=True)
            server_versions = [item for item in versions if _modrinth_version_has_server_pack(item)]
            if server_versions:
                version_payload = server_versions[0]
                selected_server_pack = True
            else:
                version_payload = versions[0]
            version_id = str(version_payload.get("id") or "").strip()
            project_id_hint = str(version_payload.get("project_id") or project_ref or "").strip() or None
            if not version_id:
                raise ValueError("Modrinth Version-ID konnte nicht ermittelt werden.")
        except ValueError as exc:
            # Fallback: einzelne Referenz kann auch direkt eine Version-ID sein.
            if not _is_http_404_error(exc):
                raise
            try:
                version_payload = _load_version_payload(project_ref)
                version_id = project_ref
                project_id_hint = str(version_payload.get("project_id") or "").strip() or None
            except ValueError as version_exc:
                raise ValueError(
                    "Modrinth Referenz konnte weder als Projekt noch als Version-ID aufgelöst werden."
                ) from version_exc

    files = version_payload.get("files") or []
    if not isinstance(files, list) or not files:
        raise ValueError("Die Modrinth-Version enthält keine herunterladbare Datei.")
    selected_file, file_is_server = _pick_modrinth_archive_file(files, prefer_server_pack=True)
    if not isinstance(selected_file, dict):
        raise ValueError("Modrinth Archivdatei konnte nicht gelesen werden.")
    selected_server_pack = selected_server_pack or file_is_server
    download_url = str(selected_file.get("url") or "").strip()
    if not download_url:
        raise ValueError("Download-URL für Modrinth Modpack fehlt.")
    content_service._download_file(download_url, preview_archive_path, headers=content_service._modrinth_headers())
    if decision is not None:
        decision["server_pack_selected"] = bool(selected_server_pack)
        decision["client_filter_fallback"] = not bool(selected_server_pack)
        decision["upstream_project_id"] = project_id_hint or str(version_payload.get("project_id") or "").strip() or None
        decision["upstream_version_id"] = version_id
        decision["upstream_reference"] = source_ref
    return version_id


def _parse_curseforge_reference(reference: str | None) -> tuple[int | None, int | None]:
    raw = (reference or "").strip()
    if not raw:
        return None, None
    lowered = raw.lower()
    explicit_project_hint = "/projects/" in lowered or "project-id" in lowered or "projectid" in lowered
    explicit_file_hint = "/files/" in lowered or "file-id" in lowered or "fileid" in lowered
    if re.search(r"[a-z]", lowered) and not explicit_project_hint and not explicit_file_hint:
        return None, None
    numbers = [int(match) for match in re.findall(r"\d+", raw)]
    if len(numbers) >= 2:
        return numbers[-2], numbers[-1]
    if len(numbers) == 1:
        single = numbers[0]
        if explicit_project_hint:
            return single, None
        if explicit_file_hint:
            return None, single
        # Ohne klare URL-Hinweise ist eine einzelne Zahl meist die Datei-ID.
        return None, single
    if len(numbers) < 1:
        return None, None
    return None, None


def _looks_like_http_url(value: str | None) -> bool:
    raw = (value or "").strip()
    if not raw:
        return False
    parsed = urllib.parse.urlparse(raw)
    return parsed.scheme in {"http", "https"} and bool(parsed.netloc)


# Pfad-/Domain-Segmente von CurseForge-Links, die nie ein Share-Code sein koennen.
_CURSEFORGE_PATH_KEYWORDS = {
    "curseforge", "curseforge.com", "www.curseforge.com", "legacy.curseforge.com",
    "minecraft", "share", "shared-profile", "shared-profiles", "modpacks", "mc-mods",
    "projects", "project", "files", "file", "download", "downloads", "install",
}


def _extract_curseforge_shared_profile_code(reference: str | None) -> str | None:
    raw = (reference or "").strip()
    if not raw:
        return None

    def _normalize_candidate(value: str) -> str:
        cleaned = (value or "").strip().strip("/").strip()
        cleaned = cleaned.strip(".,;:()[]{}<>\"'")
        return cleaned

    def _is_valid_code(value: str) -> bool:
        if not value:
            return False
        if value.isdigit():
            return False
        # Generische Pfad-/Domain-Segmente sind KEINE Share-Codes (sonst wird z.B. aus
        # ".../minecraft/share/<code>" faelschlich "share" als Code genommen -> HTTP 404).
        if value.lower() in _CURSEFORGE_PATH_KEYWORDS:
            return False
        # Share-Codes duerfen Unterstriche enthalten (z.B. "Q_wueWrr").
        if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9_-]{4,63}", value):
            return False
        return bool(re.search(r"[A-Za-z]", value))

    parsed = urllib.parse.urlparse(raw)
    if parsed.scheme in {"http", "https", "curseforge"}:
        query_params = urllib.parse.parse_qs(parsed.query)
        for key in ("code", "profileCode", "profile_code", "shareCode", "share_code"):
            values = query_params.get(key) or query_params.get(key.lower()) or []
            for value in values:
                candidate = _normalize_candidate(str(value))
                if _is_valid_code(candidate):
                    return candidate

        path_parts = [part for part in parsed.path.split("/") if part]
        lower_parts = [part.lower() for part in path_parts]
        # Bekannte Share-Pfade: /minecraft/share/<code> und /.../shared-profile/<code>
        for marker in ("shared-profile", "shared-profiles", "share"):
            if marker in lower_parts:
                idx = lower_parts.index(marker)
                if idx + 1 < len(path_parts):
                    candidate = _normalize_candidate(path_parts[idx + 1])
                    if _is_valid_code(candidate):
                        return candidate

        for part in reversed(path_parts):
            candidate = _normalize_candidate(part)
            if _is_valid_code(candidate):
                return candidate
        return None

    candidate = _normalize_candidate(raw)
    if _is_valid_code(candidate):
        return candidate
    return None


def _download_curseforge_shared_profile_archive(preview_archive_path: Path, profile_code: str) -> str:
    normalized_code = (profile_code or "").strip()
    if not normalized_code:
        raise ValueError("CurseForge Profilcode fehlt.")
    url = f"{content_service.CURSEFORGE_BASE}/v1/shared-profile/{urllib.parse.quote(normalized_code)}"
    try:
        content_service._download_file(url, preview_archive_path)
    except Exception as exc:
        raise ValueError(f"CurseForge Profilcode konnte nicht heruntergeladen werden: {exc}") from exc
    return normalized_code


def _download_direct_archive_url(preview_archive_path: Path, reference_url: str) -> str:
    normalized = (reference_url or "").strip()
    if not _looks_like_http_url(normalized):
        raise ValueError("Direktlink ist ungültig.")
    try:
        content_service._download_file(normalized, preview_archive_path)
    except Exception as exc:
        raise ValueError(f"Download per Direktlink fehlgeschlagen: {exc}") from exc
    return normalized


def _pick_curseforge_latest_file(files: list[dict], *, prefer_server_pack: bool = False) -> tuple[dict | None, bool]:
    best: dict | None = None
    best_key: tuple[int, int, str, int] | None = None
    channel_weight = {1: 3, 2: 2, 3: 1}

    for item in files:
        if not isinstance(item, dict):
            continue
        file_id = int(item.get("id") or 0)
        if file_id <= 0:
            continue
        release_type = int(item.get("releaseType") or 3)
        weight = channel_weight.get(release_type, 0)
        server_weight = 1 if bool(item.get("isServerPack")) else 0
        if not prefer_server_pack:
            server_weight = 0
        file_date = str(item.get("fileDate") or "")
        key = (server_weight, weight, file_date, file_id)
        if best is None or (best_key is not None and key > best_key):
            best = item
            best_key = key

    return best, bool(best and best.get("isServerPack"))


def _download_curseforge_archive(
    preview_archive_path: Path,
    *,
    project_id: int | None,
    file_id: int | None,
    reference: str | None,
    decision: dict[str, object] | None = None,
) -> tuple[int, int]:
    ref_project_id, ref_file_id = _parse_curseforge_reference(reference)
    resolved_project_id = int(project_id or 0) or int(ref_project_id or 0)
    resolved_file_id = int(file_id or 0) or int(ref_file_id or 0)
    if resolved_project_id <= 0 and resolved_file_id <= 0:
        raise ValueError("CurseForge: Projekt-ID, Datei-ID oder URL ist erforderlich.")

    headers = content_service._curseforge_headers()
    resolved_file_payload: dict[str, object] = {}
    selected_server_pack = False

    if resolved_file_id > 0 and resolved_project_id <= 0:
        file_payload = content_service._request_json(
            f"{content_service.CURSEFORGE_BASE}/v1/mods/files/{resolved_file_id}",
            headers=headers,
        )
        data = file_payload.get("data") if isinstance(file_payload, dict) else {}
        resolved_file_payload = data if isinstance(data, dict) else {}
        resolved_project_id = int(resolved_file_payload.get("modId") or 0)
        if resolved_project_id <= 0:
            raise ValueError("CurseForge Projekt-ID konnte aus Datei-ID nicht ermittelt werden.")
    elif resolved_project_id > 0 and resolved_file_id <= 0:
        files_payload = content_service._request_json(
            f"{content_service.CURSEFORGE_BASE}/v1/mods/{resolved_project_id}/files?pageSize=50&index=0",
            headers=headers,
        )
        files_data = files_payload.get("data") if isinstance(files_payload, dict) else []
        files = files_data if isinstance(files_data, list) else []
        latest, selected_server_pack = _pick_curseforge_latest_file(files, prefer_server_pack=True)
        if latest is None:
            raise ValueError("Keine CurseForge Dateien für das Projekt gefunden.")
        resolved_file_payload = latest
        resolved_file_id = int(latest.get("id") or 0)
        if resolved_file_id <= 0:
            raise ValueError("CurseForge Datei-ID konnte nicht ermittelt werden.")
    else:
        try:
            file_payload = content_service._request_json(
                f"{content_service.CURSEFORGE_BASE}/v1/mods/{resolved_project_id}/files/{resolved_file_id}",
                headers=headers,
            )
            data = file_payload.get("data") if isinstance(file_payload, dict) else {}
            resolved_file_payload = data if isinstance(data, dict) else {}
        except ValueError:
            # Fallback fuer Referenzen, die nur eine Datei-ID liefern.
            file_payload = content_service._request_json(
                f"{content_service.CURSEFORGE_BASE}/v1/mods/files/{resolved_file_id}",
                headers=headers,
            )
            data = file_payload.get("data") if isinstance(file_payload, dict) else {}
            resolved_file_payload = data if isinstance(data, dict) else {}
            payload_project_id = int(resolved_file_payload.get("modId") or 0)
            if payload_project_id > 0:
                resolved_project_id = payload_project_id

    if resolved_project_id <= 0 or resolved_file_id <= 0:
        raise ValueError("CurseForge Projekt-/Datei-ID konnte nicht aufgelöst werden.")

    selected_server_pack = selected_server_pack or _is_curseforge_server_pack_file(resolved_file_payload)
    server_pack_file_id = int(resolved_file_payload.get("serverPackFileId") or 0)
    if not selected_server_pack and server_pack_file_id > 0:
        server_payload = content_service._request_json(
            f"{content_service.CURSEFORGE_BASE}/v1/mods/{resolved_project_id}/files/{server_pack_file_id}",
            headers=headers,
        )
        server_data = server_payload.get("data") if isinstance(server_payload, dict) else {}
        if isinstance(server_data, dict) and int(server_data.get("id") or 0) > 0:
            resolved_file_payload = server_data
            resolved_file_id = int(server_data.get("id") or 0)
            selected_server_pack = _is_curseforge_server_pack_file(server_data) or True

    download_url = str(resolved_file_payload.get("downloadUrl") or "").strip()
    if not download_url:
        url_payload = content_service._request_json(
            f"{content_service.CURSEFORGE_BASE}/v1/mods/{resolved_project_id}/files/{resolved_file_id}/download-url",
            headers=headers,
        )
        data2 = url_payload.get("data") if isinstance(url_payload, dict) else {}
        if isinstance(data2, dict):
            download_url = str(data2.get("url") or "").strip()
    if not download_url:
        raise ValueError("CurseForge Download-URL konnte nicht ermittelt werden.")
    content_service._download_file(download_url, preview_archive_path, headers=headers)
    if decision is not None:
        decision["server_pack_selected"] = bool(selected_server_pack)
        decision["client_filter_fallback"] = not bool(selected_server_pack)
        decision["upstream_project_id"] = str(resolved_project_id)
        decision["upstream_version_id"] = str(resolved_file_id)
        decision["upstream_reference"] = reference
    return resolved_project_id, resolved_file_id


def _write_snapshot(snapshot: ModpackPreviewSnapshot) -> None:
    snapshot_path = _snapshot_file(snapshot.token)
    snapshot_path.parent.mkdir(parents=True, exist_ok=True)
    snapshot_path.write_text(snapshot.model_dump_json(indent=2), encoding="utf-8")


def _snapshot_to_response(snapshot: ModpackPreviewSnapshot) -> ModpackPreviewResponse:
    return ModpackPreviewResponse(
        token=snapshot.token,
        source=snapshot.source,
        source_ref=snapshot.source_ref,
        pack_name=snapshot.pack_name,
        pack_version=snapshot.pack_version,
        mc_version=snapshot.mc_version,
        loader=snapshot.loader,
        loader_version=snapshot.loader_version,
        recommended_server_type=snapshot.recommended_server_type,
        entry_count=len(snapshot.entries),
        entries=snapshot.entries,
        override_file_count=snapshot.override_file_count,
        warnings=snapshot.warnings,
    )


def create_preview(
    *,
    source: str,
    modrinth_reference: str | None = None,
    modrinth_version_id: str | None = None,
    curseforge_project_id: int | None = None,
    curseforge_file_id: int | None = None,
    curseforge_reference: str | None = None,
    local_archive_name: str | None = None,
    local_archive_bytes: bytes | None = None,
) -> ModpackPreviewResponse:
    normalized_source = (source or "").strip().lower()
    if normalized_source not in _VALID_IMPORT_SOURCES:
        raise ValueError("Ungültige Modpack-Quelle.")

    _cleanup_stale_previews()
    token = secrets.token_urlsafe(18).replace("-", "").replace("_", "")
    preview_dir = _token_dir(token)
    preview_dir.mkdir(parents=True, exist_ok=True)
    preview_archive = _archive_file(token)

    source_ref: str | None = None
    client_filter_fallback = False
    upstream_project_id: str | None = None
    upstream_version_id: str | None = None
    upstream_reference: str | None = None
    try:
        if normalized_source == "local_archive":
            if not local_archive_bytes:
                raise ValueError("Bitte eine lokale ZIP/MRPACK-Datei hochladen.")
            preview_archive.write_bytes(local_archive_bytes)
            source_ref = (local_archive_name or "local_archive").strip() or "local_archive"
            upstream_reference = source_ref
        elif normalized_source == "modrinth":
            modrinth_decision: dict[str, object] = {}
            resolved_version_id = _download_modrinth_archive(
                preview_archive,
                reference=modrinth_reference,
                explicit_version_id=modrinth_version_id,
                decision=modrinth_decision,
            )
            source_ref = resolved_version_id
            client_filter_fallback = bool(modrinth_decision.get("client_filter_fallback"))
            upstream_project_id = str(modrinth_decision.get("upstream_project_id") or "").strip() or None
            upstream_version_id = str(modrinth_decision.get("upstream_version_id") or "").strip() or source_ref
            upstream_reference = str(modrinth_decision.get("upstream_reference") or modrinth_reference or "").strip() or None
        else:
            has_explicit_ids = bool(int(curseforge_project_id or 0) > 0 or int(curseforge_file_id or 0) > 0)
            ref_project_id, ref_file_id = _parse_curseforge_reference(curseforge_reference)
            has_reference_ids = bool(int(ref_project_id or 0) > 0 or int(ref_file_id or 0) > 0)

            if not has_explicit_ids and not has_reference_ids:
                shared_code = _extract_curseforge_shared_profile_code(curseforge_reference)
                if shared_code:
                    resolved_code = _download_curseforge_shared_profile_archive(preview_archive, shared_code)
                    source_ref = f"shared:{resolved_code}"
                    client_filter_fallback = True
                    upstream_reference = resolved_code
                elif _looks_like_http_url(curseforge_reference):
                    resolved_url = _download_direct_archive_url(preview_archive, str(curseforge_reference or ""))
                    source_ref = f"url:{resolved_url}"
                    client_filter_fallback = True
                    upstream_reference = resolved_url
                else:
                    raise ValueError(
                        "CurseForge: Bitte Projekt-ID/Datei-ID, Share-Link oder Import-Code angeben."
                    )
            else:
                curseforge_decision: dict[str, object] = {}
                project_id, file_id = _download_curseforge_archive(
                    preview_archive,
                    project_id=curseforge_project_id,
                    file_id=curseforge_file_id,
                    reference=curseforge_reference,
                    decision=curseforge_decision,
                )
                source_ref = f"{project_id}:{file_id}"
                client_filter_fallback = bool(curseforge_decision.get("client_filter_fallback"))
                upstream_project_id = str(curseforge_decision.get("upstream_project_id") or "").strip() or str(project_id)
                upstream_version_id = str(curseforge_decision.get("upstream_version_id") or "").strip() or str(file_id)
                upstream_reference = str(curseforge_decision.get("upstream_reference") or curseforge_reference or "").strip() or None

        snapshot = _parse_archive(
            token,
            preview_archive,
            normalized_source,
            source_ref,
            client_filter_fallback=client_filter_fallback,
        )
        snapshot.upstream_project_id = upstream_project_id
        snapshot.upstream_version_id = upstream_version_id
        snapshot.upstream_reference = upstream_reference
        if client_filter_fallback:
            snapshot.warnings.append(
                "Kein dediziertes Server-Modpack gefunden; Fallback auf Client-Pack mit Client-only-Filter."
            )
        _write_snapshot(snapshot)
        return _snapshot_to_response(snapshot)
    except Exception:
        shutil.rmtree(preview_dir, ignore_errors=True)
        raise


def load_preview(token: str) -> ModpackPreviewSnapshot:
    normalized = (token or "").strip()
    if not normalized:
        raise ValueError("Preview-Token fehlt.")
    snapshot_path = _snapshot_file(normalized)
    if not snapshot_path.exists():
        raise ValueError("Preview nicht gefunden oder abgelaufen.")
    payload = snapshot_path.read_text(encoding="utf-8")
    snapshot = ModpackPreviewSnapshot.model_validate_json(payload)
    if snapshot.token != normalized:
        raise ValueError("Preview-Token ungültig.")
    return snapshot


def discard_preview(token: str) -> None:
    normalized = (token or "").strip()
    if not normalized:
        return
    shutil.rmtree(_token_dir(normalized), ignore_errors=True)


def get_server_modpack_state(db: Session, server_id: int) -> ServerModpackState | None:
    return db.scalar(
        select(ServerModpackState).where(ServerModpackState.server_id == int(server_id))
    )


def _parse_curseforge_source_ref_ids(value: str | None) -> tuple[str | None, str | None]:
    raw = (value or "").strip()
    if not raw:
        return None, None
    if ":" not in raw:
        return None, None
    left, right = raw.split(":", 1)
    project_id = left.strip()
    version_id = right.strip()
    if project_id.isdigit() and version_id.isdigit():
        return project_id, version_id
    return None, None


def _snapshot_upstream_identity(snapshot: ModpackPreviewSnapshot) -> tuple[str | None, str | None, str | None]:
    upstream_project_id = (snapshot.upstream_project_id or "").strip() or None
    upstream_version_id = (snapshot.upstream_version_id or "").strip() or None
    upstream_reference = (snapshot.upstream_reference or snapshot.source_ref or "").strip() or None

    if snapshot.source == "curseforge" and not upstream_project_id:
        project_id, version_id = _parse_curseforge_source_ref_ids(snapshot.source_ref)
        upstream_project_id = upstream_project_id or project_id
        upstream_version_id = upstream_version_id or version_id
    if snapshot.source == "modrinth" and not upstream_version_id:
        upstream_version_id = (snapshot.source_ref or "").strip() or None

    return upstream_project_id, upstream_version_id, upstream_reference


def upsert_server_modpack_state_from_snapshot(
    db: Session,
    *,
    server: Server,
    snapshot: ModpackPreviewSnapshot,
    set_pending: bool,
) -> ServerModpackState:
    state = get_server_modpack_state(db, server.id)
    if state is None:
        state = ServerModpackState(server_id=server.id, source=snapshot.source)

    upstream_project_id, upstream_version_id, upstream_reference = _snapshot_upstream_identity(snapshot)
    if not (set_pending and str(state.current_version_id or "").strip()):
        # Nur vorgemerkt heisst: Installiert ist noch das alte Pack - seine Angaben bleiben,
        # bis das Update wirklich gelaufen ist.
        name = str(snapshot.pack_name or "").strip()
        if not (state.pack_name and name.lower() in _GENERIC_PACK_NAMES):
            state.pack_name = snapshot.pack_name
        state.source = snapshot.source
        state.pack_version = (snapshot.pack_version or snapshot.versions_name or "")[:128] or None
        state.source_ref = upstream_reference
        state.upstream_project_id = upstream_project_id
    if set_pending:
        state.pending_version_id = upstream_version_id
    state.last_check_error = None

    db.add(state)
    db.commit()
    db.refresh(state)
    return state


def _set_server_modpack_state_error(
    db: Session,
    *,
    server_id: int,
    message: str,
) -> None:
    state = get_server_modpack_state(db, server_id)
    if state is None:
        return
    state.last_check_error = message
    db.add(state)
    db.commit()


def _modpack_versions_for_state(*, state: ServerModpackState) -> list[dict]:
    """ALLE Versionen des Packs, ungefiltert. Was davon angeboten wird, entscheidet
    ``modpack_update_service.auswahl`` - fuer die Pruefung und das Update dieselbe Regel."""
    source = (state.source or "").strip().lower()
    project_id = (state.upstream_project_id or "").strip()
    if source == "modrinth":
        if not project_id:
            raise ValueError("Modrinth-Projektreferenz fehlt. Bitte Referenz manuell setzen.")
        return content_service.list_modrinth_versions(
            project_id=project_id, mc_version=None, loader=None, release_channel="all")
    if source == "curseforge":
        if not project_id or not project_id.isdigit():
            raise ValueError("CurseForge Projekt-ID fehlt. Bitte Referenz/Code manuell setzen.")
        return content_service.list_curseforge_versions(
            int(project_id), None, None, "modpack", release_channel="all")
    raise ValueError("Diese Modpack-Quelle unterstützt keine Versionsabfrage.")


def setze_kanal(db: Session, server: Server, kanal: str | None) -> str:
    """Welche Versionen dieser Server angeboten bekommt - Vorgabe: nur Releases."""
    state = get_server_modpack_state(db, server.id)
    if state is None:
        raise ValueError("Kein Modpack für diesen Server hinterlegt.")
    state.release_channel = modpack_update_service.normalisiere_kanal(kanal)
    db.add(state)
    db.commit()
    return state.release_channel


def build_modpack_state_payload(
    db: Session,
    *,
    server: Server,
    include_latest: bool = False,
    release_channel: str | None = None,
) -> dict[str, object]:
    state = get_server_modpack_state(db, server.id)
    pending = get_pending_install(db, server.id)
    freigabe = _freigabe_payload(db, server, pending)
    if state is None:
        return {
            "has_modpack": False,
            "pending_install": pending is not None,
            "pending_pack_name": pending.pack_name if pending else None,
            **freigabe,
        }

    payload: dict[str, object] = {
        "has_modpack": True,
        "source": state.source,
        "pack_name": state.pack_name,
        "pack_version": state.pack_version,
        "source_ref": state.source_ref,
        "project_id": state.upstream_project_id,
        "current_version_id": state.current_version_id,
        "pending_version_id": state.pending_version_id,
        "pending_install": pending is not None,
        "pending_pack_name": pending.pack_name if pending else None,
        "last_known_version_id": state.last_known_version_id,
        "last_known_version_label": state.last_known_version_label,
        "last_check_error": state.last_check_error,
        "can_check_updates": state.source in {"modrinth", "curseforge"} and bool(state.upstream_project_id),
        "release_channel": modpack_update_service.normalisiere_kanal(
            release_channel or state.release_channel),
        **freigabe,
    }

    if not include_latest:
        return payload

    try:
        alle = _modpack_versions_for_state(state=state)
        versions = modpack_update_service.auswahl(server, alle, str(payload["release_channel"]))
        latest = versions[0] if versions else None
        installiert = modpack_update_service.finde_installierte(alle, state.current_version_id)
        payload["current_version_label"] = str(
            (installiert or {}).get("name") or state.pack_version or "").strip() or None
        if latest:
            latest_id = str(latest.get("id") or "").strip() or None
            latest_label = str(
                latest.get("name") or latest.get("version_number") or latest.get("id") or ""
            ).strip() or latest_id
            payload["latest_version_id"] = latest_id
            payload["latest_version_label"] = latest_label
            payload["update_available"] = modpack_update_service.ist_neuer(
                latest, alle, state.current_version_id)
            state.last_known_version_id = latest_id
            state.last_known_version_label = latest_label
            state.last_check_error = None
            db.add(state)
            db.commit()
        else:
            payload["latest_version_id"] = None
            payload["latest_version_label"] = None
            payload["update_available"] = False
    except Exception as exc:
        message = str(exc)
        payload["latest_version_id"] = None
        payload["latest_version_label"] = None
        payload["update_available"] = False
        payload["latest_error"] = message
        state.last_check_error = message
        db.add(state)
        db.commit()

    return payload


def list_modpack_update_versions(
    *,
    server: Server,
    state: ServerModpackState,
    release_channel: str | None = None,
) -> list[dict]:
    return modpack_update_service.auswahl(
        server, _modpack_versions_for_state(state=state), release_channel or state.release_channel)


def _freigabe_payload(db: Session, server: Server, pending) -> dict[str, object]:
    """Wartet ein vorgemerktes Update auf ein Ja des Betreibers - und wozu?"""
    leer: dict[str, object] = {"braucht_freigabe": False, "vorschau": None}
    if pending is None:
        return leer
    try:
        snapshot = load_preview(pending.preview_token)
        if snapshot.freigegeben or not modpack_update_service.hat_bestand(server):
            return leer
        if snapshot.update_vorschau is None:
            # Vorgemerkt vor dem Entscheid vom 24.12.2026.
            modpack_update_service.bereite_vor(db, server, snapshot)
            if snapshot.freigegeben:
                return leer
        return {"braucht_freigabe": True, "vorschau": snapshot.update_vorschau}
    except Exception as exc:  # noqa: BLE001 - die Seite soll trotzdem laden
        return {"braucht_freigabe": False, "vorschau": None, "vorschau_fehler": str(exc)}


def queue_modpack_update_for_server(
    db: Session,
    *,
    server: Server,
    requested_by_user_id: int | None,
    target_version_id: str | None = None,
    reference_override: str | None = None,
) -> ModpackPreviewResponse:
    state = get_server_modpack_state(db, server.id)
    normalized_target = (target_version_id or "").strip() or None
    normalized_reference = (reference_override or "").strip() or None

    ziel_name: str | None = None

    def _queue_preview(preview: ModpackPreviewResponse) -> ModpackPreviewResponse:
        snapshot = load_preview(preview.token)
        try:
            modpack_update_service.bereite_vor(db, server, snapshot, versions_name=ziel_name)
        except Exception:
            discard_preview(preview.token)
            raise
        queue_pending_install(
            db,
            server=server,
            snapshot=snapshot,
            requested_by_user_id=requested_by_user_id,
        )
        return preview

    if state is not None and not normalized_reference and str(state.upstream_project_id or "").strip():
        # "Neueste" ist, was die Pruefung meldet - nicht, was der Anbieter zuerst nennt.
        try:
            alle = _modpack_versions_for_state(state=state)
        except Exception:
            if normalized_target is None:
                raise
            alle = []
        if normalized_target is None:
            angebot = modpack_update_service.auswahl(server, alle, state.release_channel)
            if not angebot:
                raise ValueError("Keine passende Version gefunden (Release-Kanal prüfen).")
            normalized_target = str(angebot[0].get("id") or "").strip() or None
        ziel = modpack_update_service.finde_installierte(alle, normalized_target)
        ziel_name = str((ziel or {}).get("name") or "").strip() or None

    if state is None:
        if not normalized_reference:
            raise ValueError(
                "Dieser Server hat keine gespeicherten Modpack-Metadaten. "
                "Bitte Referenz (CurseForge/Modrinth) angeben."
            )

        fallback_errors: list[str] = []
        try:
            return _queue_preview(
                create_preview(
                    source="modrinth",
                    modrinth_reference=normalized_reference,
                    modrinth_version_id=normalized_target,
                )
            )
        except Exception as exc:
            fallback_errors.append(f"Modrinth: {exc}")

        file_id = int(normalized_target) if normalized_target and normalized_target.isdigit() else None
        if normalized_target and file_id is None:
            fallback_errors.append("CurseForge: Zielversion muss numerische Datei-ID sein.")
        else:
            try:
                return _queue_preview(
                    create_preview(
                        source="curseforge",
                        curseforge_reference=normalized_reference,
                        curseforge_file_id=file_id,
                    )
                )
            except Exception as exc:
                fallback_errors.append(f"CurseForge: {exc}")

        raise ValueError(
            "Modpack-Referenz konnte nicht aufgelöst werden. "
            + " | ".join(fallback_errors)
        )

    source = (state.source or "").strip().lower()
    if source == "modrinth":
        modrinth_reference = normalized_reference or (state.upstream_project_id or "").strip() or (state.source_ref or "").strip()
        if not modrinth_reference:
            raise ValueError("Modrinth Referenz fehlt. Bitte Projekt-ID/Slug oder URL angeben.")
        preview = create_preview(
            source="modrinth",
            modrinth_reference=modrinth_reference,
            modrinth_version_id=normalized_target,
        )
    elif source == "curseforge":
        project_raw = (state.upstream_project_id or "").strip()
        project_id = int(project_raw) if project_raw.isdigit() else None
        file_id = int(normalized_target) if normalized_target and normalized_target.isdigit() else None
        if normalized_target and file_id is None:
            raise ValueError("Für CurseForge muss die Zielversion eine numerische Datei-ID sein.")

        if normalized_reference:
            preview = create_preview(
                source="curseforge",
                curseforge_reference=normalized_reference,
                curseforge_project_id=project_id,
                curseforge_file_id=file_id,
            )
        elif project_id is not None:
            preview = create_preview(
                source="curseforge",
                curseforge_project_id=project_id,
                curseforge_file_id=file_id,
            )
        else:
            raise ValueError("CurseForge Projekt-ID fehlt. Bitte Referenz/Code/Link angeben.")
    else:
        raise ValueError("Updates werden für diese Modpack-Quelle nicht unterstützt.")

    return _queue_preview(preview)


def get_pending_install(db: Session, server_id: int) -> PendingModpackInstall | None:
    return db.scalar(
        select(PendingModpackInstall).where(PendingModpackInstall.server_id == int(server_id))
    )


def queue_pending_install(
    db: Session,
    *,
    server: Server,
    snapshot: ModpackPreviewSnapshot,
    requested_by_user_id: int | None,
) -> PendingModpackInstall:
    pending = get_pending_install(db, server.id)
    previous_token: str | None = None
    if pending is None:
        pending = PendingModpackInstall(
            server_id=server.id,
            preview_token=snapshot.token,
            pack_name=snapshot.pack_name,
            requested_by_user_id=requested_by_user_id,
            last_error=None,
        )
    else:
        previous_token = pending.preview_token
        pending.preview_token = snapshot.token
        pending.pack_name = snapshot.pack_name
        pending.requested_by_user_id = requested_by_user_id
        pending.last_error = None
    db.add(pending)
    db.commit()
    db.refresh(pending)
    if previous_token and previous_token != snapshot.token:
        discard_preview(previous_token)
    upsert_server_modpack_state_from_snapshot(
        db,
        server=server,
        snapshot=snapshot,
        set_pending=True,
    )
    audit_service.log_action(
        db,
        action="modpack.install_queued",
        user_id=requested_by_user_id,
        server_id=server.id,
        details=f"pack={snapshot.pack_name} token={snapshot.token}",
    )
    return pending


def delete_pending_install_for_server(
    db: Session,
    server_id: int,
    *,
    discard_preview_archive: bool = True,
) -> str | None:
    pending = get_pending_install(db, server_id)
    if pending is None:
        return None
    token = pending.preview_token
    db.delete(pending)
    state = get_server_modpack_state(db, server_id)
    if state is not None and str(state.current_version_id or "").strip():
        state.pending_version_id = None
        db.add(state)
    db.commit()
    if discard_preview_archive:
        discard_preview(token)
    return token


def run_pending_install_for_server(
    db: Session,
    *,
    server: Server,
    initiated_by_user_id: int | None,
    vor_start: bool = False,
) -> ModpackExecuteResponse | None:
    pending = get_pending_install(db, server.id)
    if pending is None:
        return None

    try:
        snapshot = load_preview(pending.preview_token)
        if not _archive_file(snapshot.token).exists():
            raise ValueError("Import-Archiv nicht mehr verfügbar.")
    except Exception as exc:
        if modpack_update_service.hat_bestand(server):
            # Hier laeuft schon ein Pack: Das Update faellt aus, nicht der Server.
            delete_pending_install_for_server(db, server.id)
            satz = "Das vorbereitete Pack ist nicht mehr da. Bitte das Update neu vorbereiten."
            _set_server_modpack_state_error(db, server_id=server.id, message=satz)
            raise modpack_update_service.ModpackZurueckgerollt(satz) from exc
        pending.last_error = str(exc)
        db.add(pending)
        db.commit()
        _set_server_modpack_state_error(
            db,
            server_id=server.id,
            message=str(exc),
        )
        raise ValueError(f"Modpack-Preview nicht mehr verfügbar: {exc}") from exc

    try:
        result = modpack_update_service.fuehre_aus(
            db,
            server,
            snapshot,
            user_id=initiated_by_user_id,
            notizen=[],
            vor_start=vor_start,
        )
    except modpack_update_service.ModpackWartetAufFreigabe:
        raise
    except modpack_update_service.ModpackZurueckgerollt as exc:
        # Der alte Stand laeuft weiter. Bliebe die Vormerkung, scheiterte jeder Start wieder.
        delete_pending_install_for_server(db, server.id)
        _set_server_modpack_state_error(
            db, server_id=server.id, message=f"Update nicht eingespielt: {exc}")
        raise
    except Exception as exc:
        pending.last_error = str(exc)
        db.add(pending)
        db.commit()
        _set_server_modpack_state_error(
            db,
            server_id=server.id,
            message=str(exc),
        )
        raise

    token = pending.preview_token
    db.delete(pending)
    db.commit()
    discard_preview(token)

    state = upsert_server_modpack_state_from_snapshot(
        db,
        server=server,
        snapshot=snapshot,
        set_pending=False,
    )
    _, upstream_version_id, _ = _snapshot_upstream_identity(snapshot)
    if upstream_version_id:
        state.current_version_id = upstream_version_id
    state.pending_version_id = None
    state.last_check_error = None
    db.add(state)
    db.commit()
    return result


def _download_direct_entry(entry: ModpackImportEntry, target_file: Path) -> None:
    target_file.parent.mkdir(parents=True, exist_ok=True)
    url = (entry.download_url or "").strip()
    if not url:
        raise ValueError("Direkte Download-URL fehlt.")
    headers: dict[str, str] | None = None
    if entry.provider_name == "modrinth":
        headers = content_service._modrinth_headers()
    content_service._download_file(url, target_file, headers=headers)


def _upsert_direct_installed_entry(
    db: Session,
    *,
    server: Server,
    entry: ModpackImportEntry,
    target_file: Path,
    user_id: int | None,
) -> None:
    if entry.content_type not in {"mod", "plugin"}:
        return
    file_name = target_file.name
    external_project_id = entry.project_id or entry.path
    external_version_id = entry.version_id or (entry.download_url or "")

    db.execute(
        delete(InstalledContent)
        .where(InstalledContent.server_id == server.id)
        .where(InstalledContent.file_name == file_name)
    )

    installed_entry = InstalledContent(
        server_id=server.id,
        provider_name=entry.provider_name or "modpack",
        content_type=entry.content_type,
        external_project_id=str(external_project_id),
        external_version_id=str(external_version_id),
        name=entry.name or file_name,
        version_label=entry.version_id,
        file_name=file_name,
        installed_by_user_id=user_id,
    )
    db.add(installed_entry)
    db.commit()


def override_ziele(
    snapshot: ModpackPreviewSnapshot, zipped: zipfile.ZipFile, warnings: list[str] | None = None
) -> Iterable[tuple[str, zipfile.ZipInfo]]:
    """(Zielpfad im Serverordner, Eintrag) fuer jede Datei, die das Pack direkt mitbringt.

    Serverpaket: der ganze Inhalt, ggf. unter einem einzelnen Wrapper-Ordner. Sonst: was
    unter den Override-Ordnern liegt. Unsichere Pfade fallen weg."""
    roots = [root.strip("/").replace("\\", "/") for root in snapshot.override_roots if root.strip("/")]
    ganz = snapshot.pack_format == "server_pack" and not roots
    if snapshot.pack_format == "server_pack":
        roots = roots[:1]
    for info in zipped.infolist():
        if info.is_dir():
            continue
        normalized = info.filename.replace("\\", "/")
        if ganz:
            relative = normalized
        else:
            root = next((r for r in roots if normalized.startswith(f"{r}/")), None)
            if root is None:
                continue
            relative = normalized[len(root) + 1:]
        if not relative:
            continue
        try:
            yield _safe_relative_path(relative).as_posix(), info
        except ValueError:
            if warnings is not None:
                warnings.append(f"Override-Pfad übersprungen: {relative}")


def _apply_overrides(
    *,
    snapshot: ModpackPreviewSnapshot,
    archive_path: Path,
    server: Server,
    haken=None,
) -> tuple[int, list[str]]:
    """``haken`` (modpack_update_service.Lauf) sagt je Datei, ob sie geschrieben werden darf,
    und legt vorher zurueck, was dort liegt."""
    warnings: list[str] = []
    copied = 0
    base_path = Path(server.base_path).expanduser().resolve()
    with zipfile.ZipFile(archive_path, "r") as zipped:
        for relative, info in override_ziele(snapshot, zipped, warnings):
            target = (base_path / relative).resolve()
            if base_path not in [target, *target.parents]:
                warnings.append(f"Unsicherer Override-Pfad übersprungen: {relative}")
                continue
            if haken is not None and not haken.vor_schreiben(relative):
                continue
            target.parent.mkdir(parents=True, exist_ok=True)
            with zipped.open(info, "r") as source_fp:
                with target.open("wb") as target_fp:
                    shutil.copyfileobj(source_fp, target_fp)
            if haken is not None:
                haken.nach_schreiben(relative)
            copied += 1
    return copied, warnings


def execute_preview(
    db: Session,
    *,
    snapshot: ModpackPreviewSnapshot,
    server: Server,
    initiated_by_user_id: int | None,
    created_server: bool = False,
    notes: list[str] | None = None,
    haken=None,
) -> ModpackExecuteResponse:
    archive_path = _archive_file(snapshot.token)
    if not archive_path.exists():
        raise ValueError("Import-Archiv nicht mehr verfügbar.")

    warnings = list(snapshot.warnings)
    resolved_notes = list(notes or [])
    installed_count = 0
    nicht_wie_verlangt: list[dict[str, object]] = []

    for entry in snapshot.entries:
        is_required = bool(entry.required)
        try:
            if (
                entry.provider_name == "modrinth"
                and entry.project_id
                and entry.version_id
            ):
                content_service.install_modrinth(
                    db,
                    server,
                    entry.project_id,
                    entry.version_id,
                    entry.content_type,
                    initiated_by_user_id,
                )
                installed_count += 1
                continue

            if (
                entry.provider_name == "curseforge"
                and entry.project_id
                and entry.version_id
            ):
                apply_client_filter = bool(snapshot.client_filter_fallback or snapshot.pack_format == "curseforge")
                content_service.install_curseforge(
                    db,
                    server,
                    int(entry.project_id),
                    int(entry.version_id),
                    entry.content_type,
                    initiated_by_user_id,
                    resolve_dependencies=True,
                    enforce_compatibility=False,
                    keep_existing_dependency_version=True,
                    client_filter_fallback=apply_client_filter,
                    dependency_resolution_optional=True,
                )
                installed_count += 1
                continue

            relative_path = _safe_relative_path(entry.path)
            server_base = Path(server.base_path).expanduser().resolve()
            target_file = (server_base / relative_path).resolve()
            if server_base not in [target_file, *target_file.parents]:
                raise ValueError("Zielpfad liegt ausserhalb des Serverordners.")
            if haken is not None and not haken.vor_schreiben(relative_path.as_posix()):
                continue
            _download_direct_entry(entry, target_file)
            if haken is not None:
                haken.nach_schreiben(relative_path.as_posix())
            _upsert_direct_installed_entry(
                db,
                server=server,
                entry=entry,
                target_file=target_file,
                user_id=initiated_by_user_id,
            )
            installed_count += 1
        except Exception as exc:
            message = str(exc or "")
            if (
                entry.provider_name == "curseforge"
                and "Nicht serverrelevanter CurseForge-Inhalt" in message
            ):
                warnings.append(
                    f"Eintrag übersprungen ({entry.name}): nicht serverrelevant ({message})."
                )
                continue
            if (
                snapshot.client_filter_fallback
                and entry.provider_name == "curseforge"
                and "Client-only CurseForge-Inhalt" in message
            ):
                warnings.append(
                    f"Eintrag übersprungen ({entry.name}): client-only Mod im Fallback ({message})."
                )
                continue
            if isinstance(exc, content_service.CurseforgeNichtLadbar):
                # Dieselbe Mod bei Modrinth - sonst auf die Liste, die der Betreiber abarbeitet.
                from app.services import fehlende_service, modrinth_ersatz_service

                gesucht = exc.gesucht
                name = gesucht.name or entry.name
                weg = modrinth_ersatz_service.ersetze(
                    db, server, gesucht, user_id=initiated_by_user_id)
                nicht_wie_verlangt.append(
                    fehlende_service.zeile(gesucht, pflicht=is_required, weg=weg))
                if weg:
                    installed_count += 1
                    resolved_notes.append(
                        f"{name} kam von Modrinth"
                        + (" (genau dieselbe Datei)." if weg == "gleich"
                           else " (gleiche Version, andere Datei)."))
                else:
                    warnings.append(
                        f"{name} ({gesucht.fassung or gesucht.datei or entry.version_id}) lässt "
                        "sich weder bei CurseForge noch bei Modrinth laden. Bitte lade sie selbst "
                        "herunter und füge sie auf der Seite Details hinzu.")
                continue
            if is_required:
                raise ValueError(f"Pflicht-Eintrag fehlgeschlagen ({entry.name}): {exc}") from exc
            warnings.append(f"Optionaler Eintrag fehlgeschlagen ({entry.name}): {exc}")

    overrides_copied, override_warnings = _apply_overrides(
        snapshot=snapshot,
        archive_path=archive_path,
        server=server,
        haken=haken,
    )
    warnings.extend(override_warnings)

    audit_service.log_action(
        db,
        action="modpack.import_execute",
        user_id=initiated_by_user_id,
        server_id=server.id,
        details=(
            f"source={snapshot.source} pack={snapshot.pack_name} "
            f"installed={installed_count} overrides={overrides_copied} warnings={len(warnings)}"
        ),
    )

    return ModpackExecuteResponse(
        server_id=server.id,
        server_name=server.name,
        created_server=created_server,
        installed_count=installed_count,
        overrides_copied=overrides_copied,
        warnings=warnings,
        notes=resolved_notes,
        nicht_wie_verlangt=nicht_wie_verlangt,
    )


# Namen, die nichts ueber das Pack aussagen -> lieber neutral formulieren.
_GENERIC_PACK_NAMES = {"server-pack", "serverpack", "modpack", "pack", "server", "modpack-server"}


def client_pack_hint(db: Session, server_id: int) -> tuple[str, str]:
    """(Bezeichnung, Bezugsweg) des Modpacks - fuer die Meldung an den Spieler.

    Beides leer, wenn kein Modpack importiert wurde. Bewusst ein reiner SELECT:
    das laeuft im heissen Pfad eines Menue-Klicks, also kein HTTP zu Modrinth/
    CurseForge und kein db.commit (anders als build_modpack_state_payload).
    """
    try:
        state = get_server_modpack_state(db, int(server_id))
    except Exception:  # noqa: BLE001
        return "", ""
    if state is None:
        return "", ""

    name = str(state.pack_name or "").strip()
    if not name or name.lower() in _GENERIC_PACK_NAMES:
        label = "Das Modpack des Servers"
    else:
        version = str(state.pack_version or "").strip()
        label = f'"{name}"' + (f" {version}" if version else "")

    source = str(state.source or "").strip().lower()
    ref = str(state.source_ref or "").strip()
    link = ""
    if source == "modrinth":
        project = str(state.upstream_project_id or "").strip() or ref
        if project:
            link = f"https://modrinth.com/modpack/{project}"
    elif source == "curseforge":
        project_id, _file_id = _parse_curseforge_source_ref_ids(ref)
        project_id = project_id or str(state.upstream_project_id or "").strip()
        if project_id and project_id.isdigit():
            link = f"https://www.curseforge.com/projects/{project_id}"
        elif ref:
            # Kein Projekt, aber ein Profilcode -> der Weg ueber die CurseForge-App.
            link = f"In der CurseForge-App: Import > Code: {ref}"
    return label, link
