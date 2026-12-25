import json
import math
import re
import ssl
from datetime import datetime, timezone
from difflib import SequenceMatcher
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path
import hashlib

from sqlalchemy import delete, select
from sqlalchemy.orm import Session

from app.core.config import get_settings
from app.models.installed_content import InstalledContent
from app.models.server import Server
from app.providers.server.common import list_minecraft_versions
from app.services import audit_service
from app.services.platform_settings_service import (
    get_curseforge_api_key_runtime,
    get_modrinth_user_agent_runtime,
    is_provider_enabled_runtime,
)


MODRINTH_BASE = "https://api.modrinth.com/v2"
CURSEFORGE_BASE = "https://api.curseforge.com"
SPIGET_BASE = "https://api.spiget.org/v2"
MC_GAME_ID = 432
_VALID_RELEASE_CHANNELS = {"all", "release", "beta", "alpha"}
_SEARCH_STOPWORDS = {"a", "an", "and", "for", "of", "the", "to", "with"}
_VALID_SORT_OPTIONS = {"relevance", "downloads", "popularity", "updated", "newest"}
_SEARCH_RESULT_CAP = 200
_CURSEFORGE_CLASS_IDS = {
    "mod": 6,
    "plugin": 5,
    "modpack": 4471,
    "datapack": 6945,
    "resourcepack": 12,
}
_CURSEFORGE_REQUIRED_RELATION_TYPES = {3, 6}
_CURSEFORGE_CLIENT_ONLY_FALLBACK_KEYS = {
    "drippyloadingscreen",
    "fancymenu",
    "iris",
    "euphoriapatcher",
    "borderlesswindow",
    "darkmodeeverywhere",
    "notenoughrecipebook",
    "keybindspurger",
    "keybindbundles",
    "controlling",
    "configured",
    "searchables",
    "mousetweaks",
}
_MAX_DEPENDENCY_DEPTH = 24
_LOADER_ALIASES = {
    "forge": "forge",
    "neo-forge": "neoforge",
    "neo_forge": "neoforge",
    "neo forge": "neoforge",
    "neoforge": "neoforge",
    "fabric": "fabric",
    "fabric-loader": "fabric",
    "quilt": "quilt",
    "quilt-loader": "quilt",
    "paper": "paper",
    "papermc": "paper",
    "spigot": "spigot",
    "bukkit": "bukkit",
}


class CurseforgeNichtLadbar(ValueError):
    """CurseForge kennt die Datei, gibt sie aber nicht heraus. ``gesucht`` sagt, welche es ist
    (modrinth_ersatz_service.Gesucht) - daraus sucht der Modpack-Import Ersatz."""

    def __init__(self, satz: str, gesucht) -> None:
        super().__init__(satz)
        self.gesucht = gesucht


def _gesuchte_datei(mod_id: int, file_id: int, content_type: str, mod_data, data=None):
    from app.services.modrinth_ersatz_service import Gesucht

    mod = mod_data if isinstance(mod_data, dict) else {}
    datei = data if isinstance(data, dict) else {}
    seite = str((mod.get("links") or {}).get("websiteUrl") or "").rstrip("/")
    if not seite.startswith("https://"):
        seite = ""
    sha1 = next((str(h.get("value") or "").lower() for h in datei.get("hashes") or []
                 if isinstance(h, dict) and h.get("algo") == 1), "")
    return Gesucht(
        projekt_id=str(mod_id), datei_id=str(file_id), content_type=content_type,
        name=str(mod.get("name") or ""), slug=str(mod.get("slug") or ""),
        fassung=str(datei.get("displayName") or ""),
        datei=Path(str(datei.get("fileName") or "")).name, sha1=sha1,
        groesse=int(datei.get("fileLength") or 0),
        link=f"{seite}/files/{file_id}" if seite else "",
        autoren=tuple(str(a.get("name") or "") for a in mod.get("authors") or []
                      if isinstance(a, dict)))


def _modrinth_project_types_for_content_type(content_type: str | None) -> list[str]:
    normalized = (content_type or "mod").strip().lower()
    if normalized == "plugin":
        # Modrinth uses both values in the ecosystem.
        return ["plugin", "minecraft_java_server"]
    if normalized == "modpack":
        return ["modpack"]
    if normalized == "datapack":
        return ["datapack"]
    if normalized == "resourcepack":
        return ["resourcepack"]
    return ["mod"]


def _normalize_sort_by(value: str | None) -> str:
    normalized = (value or "relevance").strip().lower()
    if normalized not in _VALID_SORT_OPTIONS:
        return "relevance"
    return normalized


def _normalize_categories(values: list[str] | None) -> list[str]:
    if not values:
        return []
    seen: set[str] = set()
    normalized: list[str] = []
    for raw in values:
        token = str(raw or "").strip()
        if not token:
            continue
        key = token.lower()
        if key in seen:
            continue
        seen.add(key)
        normalized.append(token)
    return normalized


def _normalize_loader(value: str | None) -> str | None:
    token = (value or "").strip().lower()
    if not token:
        return None
    token = re.sub(r"\s+", " ", token)
    alias = _LOADER_ALIASES.get(token)
    if alias:
        return alias

    # CurseForge returns many versioned loader names, e.g. "forge-1.20.1-47.2.0".
    # For filtering we need the canonical loader family.
    normalized = token.replace("_", "-").replace(" ", "-")
    if normalized.startswith("neoforge") or normalized.startswith("neo-forge"):
        return "neoforge"
    if normalized.startswith("forge"):
        return "forge"
    if normalized.startswith("fabric"):
        return "fabric"
    if normalized.startswith("quilt"):
        return "quilt"
    if normalized.startswith("paper"):
        return "paper"
    if normalized.startswith("spigot"):
        return "spigot"
    if normalized.startswith("bukkit"):
        return "bukkit"
    return token


def _normalize_loader_list(value: str | None) -> list[str]:
    return _normalize_filter_values(value, normalize_loader=True)


def _normalize_mc_version_list(value: str | None) -> list[str]:
    return _normalize_filter_values(value, normalize_loader=False)


def _normalize_filter_values(value: str | None, *, normalize_loader: bool = False) -> list[str]:
    if not value:
        return []
    tokens = re.split(r"[,\n;]+", str(value))
    seen: set[str] = set()
    result: list[str] = []
    for raw in tokens:
        token = str(raw or "").strip()
        if not token:
            continue
        if normalize_loader:
            normalized_loader = _normalize_loader(token)
            if not normalized_loader:
                continue
            token = normalized_loader
        key = token.lower()
        if key in seen:
            continue
        seen.add(key)
        result.append(token)
    return result


def _normalized_lookup_key(value: str | None) -> str:
    return re.sub(r"[^a-z0-9]+", "", str(value or "").lower())


def _is_known_client_only_curseforge_mod(mod_data: dict[str, object]) -> bool:
    candidates = [
        str(mod_data.get("slug") or "").strip(),
        str(mod_data.get("name") or "").strip(),
    ]
    for candidate in candidates:
        key = _normalized_lookup_key(candidate)
        if key and key in _CURSEFORGE_CLIENT_ONLY_FALLBACK_KEYS:
            return True
    return False


def _request_json(url: str, headers: dict[str, str] | None = None) -> dict | list:
    req = urllib.request.Request(url, headers=headers or {})
    try:
        with urllib.request.urlopen(req, timeout=30, context=_tls_context()) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as exc:
        message = f"HTTP {exc.code}: {exc.reason}"
        try:
            body = exc.read().decode("utf-8")
            if body:
                message = f"{message} - {body}"
        except Exception:
            pass
        raise ValueError(message) from exc
    except urllib.error.URLError as exc:
        reason = getattr(exc, "reason", exc)
        raise ValueError(f"Netzwerkfehler: {reason}") from exc
    except json.JSONDecodeError as exc:
        raise ValueError("Ungültige API-Antwort (kein JSON).") from exc


def _request_json_post(
    url: str, payload: dict | list, headers: dict[str, str] | None = None, *, timeout: int = 30
) -> dict | list:
    """POST-Variante von _request_json (JSON-Body). Fuer Bulk-Endpunkte, die es nur per POST gibt:
    Modrinth /version_files (Hash-Lookup) und CurseForge /v1/fingerprints. _request_json bleibt
    GET-only, damit die vorhandenen Test-Fakes unveraendert greifen."""
    data = json.dumps(payload).encode("utf-8")
    hdrs = dict(headers or {})
    hdrs.setdefault("Content-Type", "application/json")
    req = urllib.request.Request(url, data=data, headers=hdrs, method="POST")
    try:
        with urllib.request.urlopen(req, timeout=timeout, context=_tls_context()) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as exc:
        message = f"HTTP {exc.code}: {exc.reason}"
        try:
            body = exc.read().decode("utf-8")
            if body:
                message = f"{message} - {body}"
        except Exception:
            pass
        raise ValueError(message) from exc
    except urllib.error.URLError as exc:
        reason = getattr(exc, "reason", exc)
        raise ValueError(f"Netzwerkfehler: {reason}") from exc
    except json.JSONDecodeError as exc:
        raise ValueError("Ungültige API-Antwort (kein JSON).") from exc


def _download_file(url: str, target: Path, headers: dict[str, str] | None = None) -> None:
    target.parent.mkdir(parents=True, exist_ok=True)
    req = urllib.request.Request(url, headers=headers or {})
    with urllib.request.urlopen(req, timeout=60, context=_tls_context()) as resp:
        target.write_bytes(resp.read())


def _tls_context() -> ssl.SSLContext:
    settings = get_settings()
    if settings.tls_skip_verify:
        return ssl._create_unverified_context()

    bundle = str(settings.tls_ca_bundle_path or "").strip()
    if bundle:
        bundle_path = Path(bundle).expanduser().resolve()
        if not bundle_path.exists() or not bundle_path.is_file():
            raise ValueError(f"TLS CA Bundle nicht gefunden: {bundle_path}")
        return ssl.create_default_context(cafile=str(bundle_path))

    try:
        import certifi  # type: ignore

        return ssl.create_default_context(cafile=certifi.where())
    except Exception:
        return ssl.create_default_context()


def _modrinth_headers() -> dict[str, str]:
    if not is_provider_enabled_runtime("modrinth"):
        raise ValueError("Modrinth Provider ist deaktiviert.")
    return {"User-Agent": get_modrinth_user_agent_runtime()}


def _curseforge_headers() -> dict[str, str]:
    if not is_provider_enabled_runtime("curseforge"):
        raise ValueError("CurseForge Provider ist deaktiviert.")
    api_key = get_curseforge_api_key_runtime()
    if not api_key or api_key.upper() in {"CHANGE_ME", "CHANGEME", "YOUR_KEY", "REPLACE_ME"}:
        raise ValueError("CurseForge API Key fehlt oder ist Platzhalter (MCSM_CURSEFORGE_API_KEY).")
    return {"x-api-key": api_key}


def _spiget_headers() -> dict[str, str]:
    return {"User-Agent": "mc-server-manager/1.0"}


def _server_level_name(server: Server) -> str:
    """Weltname aus server.properties (`level-name`), Default `world` - EIN Leser fuer alle.

    ``_safe_file_name`` faellt hier weg, weil ``ist_sicherer_weltname`` im gemeinsamen
    Leser strenger ist: Positivliste statt ``Path(x).name``, keine Windows-Geraetenamen,
    kein abschliessender Punkt, hoechstens 64 Zeichen. (Fuer Dateinamen aus dem Netz bleibt
    ``_safe_file_name`` dort, wo es hingehoert - es hat weiter neun Rufstellen, vier hier
    und fuenf in ``vanillatweaks_service``. Gezaehlt am 23.11.2026; hier stand "fuenf".)

    GEMESSEN am 23.11.2026: Der eigene Zerleger hier las ``level-name:lobby`` nicht (Javas
    zweiter Trenner) und nahm bei doppeltem Schluessel den ersten statt des letzten
    Eintrags. Der Scan suchte die Datapacks dann in einem Ordner, den es nicht gibt, und
    die Liste blieb leer - ohne eine Zeile, die es sagt.

    VERHALTENSAENDERUNG, die zu nennen ist: Ein Weltname MIT Umlaut faellt jetzt auch hier
    auf "world" zurueck, weil die Positivliste ASCII ist. transfer_service und
    backup_service tun das heute schon - ein solcher Server bekommt also schon jetzt ein
    Welt-Backup ohne Welt. Die Liste zu weiten ist eine eigene Entscheidung mit eigener
    Messung (legt Minecraft so einen Ordner an? Windows?).
    """
    from app.services.transfer_service import weltname_aus_ordner

    return weltname_aus_ordner(Path(server.base_path))


def _target_dir(server: Server, content_type: str) -> Path:
    base = Path(server.base_path)
    normalized = (content_type or "").strip().lower()
    if normalized == "plugin":
        return base / "plugins"
    if normalized == "datapack":
        # Datapacks liegen im Welt-Ordner.
        return base / _server_level_name(server) / "datapacks"
    if normalized == "resourcepack":
        # Resource Packs werden ueber server.properties gesetzt, nicht als
        # Datei abgelegt; dieser Ordner dient nur evtl. lokalen Downloads.
        return base / "resourcepacks"
    return base / "mods"


def _default_content_type(server: Server) -> str:
    if server.server_type in {"paper", "spigot", "bukkit"}:
        return "plugin"
    return "mod"


def _expected_server_loader(server: Server, content_type: str | None = None) -> str | None:
    normalized = _normalize_loader(server.server_type)
    if not normalized:
        return None

    normalized_content_type = (content_type or "").strip().lower()
    if normalized_content_type == "mod":
        if normalized in {"forge", "neoforge", "fabric", "quilt"}:
            return normalized
        return None
    if normalized_content_type == "plugin":
        if normalized in {"paper", "spigot", "bukkit"}:
            return normalized
        return None
    if normalized_content_type == "modpack":
        if normalized in {"forge", "neoforge", "fabric", "quilt"}:
            return normalized
        return None
    if normalized_content_type in {"datapack", "resourcepack"}:
        # Datapacks/Resource Packs sind loader-unabhaengig.
        return None

    if normalized in {"forge", "neoforge", "fabric", "quilt", "paper", "spigot", "bukkit"}:
        return normalized
    return None


def _expected_server_mc_version(server: Server) -> str | None:
    value = str(server.mc_version or "").strip()
    if not value or value.lower() == "unknown":
        return None
    return value


def _is_loader_compatible(expected_loader: str, available_loaders: set[str]) -> bool:
    """Passt der Inhalt zum Loader des Servers?

    KEINE Angabe des Providers heisst "nicht beurteilbar", NICHT "inkompatibel".
    CurseForge fuehrt bei Bukkit-Plugins regelmaessig gar keinen Loader in
    ``gameVersions`` (Loader sind ein Forge/Fabric-Begriff) - wer das als Absage
    wertet, sperrt systematisch halb CurseForge aus, obwohl das Plugin laeuft
    (WorldGuard auf Spigot war der gemeldete Fall). Abgelehnt wird nur, wenn der
    Provider Loader NENNT und keiner davon passt.
    """
    if not expected_loader:
        return True
    if not available_loaders:
        return True

    if expected_loader == "paper":
        return bool(available_loaders.intersection({"paper", "spigot", "bukkit"}))
    if expected_loader == "spigot":
        return bool(available_loaders.intersection({"spigot", "bukkit"}))
    if expected_loader == "bukkit":
        return "bukkit" in available_loaders
    return expected_loader in available_loaders


def _is_mc_version_compatible(expected_mc_version: str, available_mc_versions: set[str]) -> bool:
    """Passt der Inhalt zur MC-Version des Servers?

    Wie beim Loader: nennt der Provider keine Version, ist das keine Aussage und
    damit kein Ablehnungsgrund. Abgelehnt wird nur gegen eine NICHT leere Liste.
    """
    if not expected_mc_version:
        return True
    if not available_mc_versions:
        return True
    if expected_mc_version in available_mc_versions:
        return True
    for candidate in available_mc_versions:
        if candidate.startswith(expected_mc_version + "."):
            return True
        if expected_mc_version.startswith(candidate + "."):
            return True
    return False


def _raise_if_incompatible_with_server(
    server: Server,
    content_type: str,
    *,
    provider_name: str,
    available_loaders: set[str],
    available_mc_versions: set[str],
) -> None:
    normalized_content_type = (content_type or "").strip().lower()
    expected_loader = _expected_server_loader(server, content_type)
    expected_mc_version = _expected_server_mc_version(server)

    if normalized_content_type in {"mod", "modpack"} and not expected_loader:
        raise ValueError(
            "Dieser Servertyp unterstützt keine Mod-Installation über den Manager."
        )

    if expected_loader and not _is_loader_compatible(expected_loader, available_loaders):
        supported = ", ".join(sorted(available_loaders)) if available_loaders else "unbekannt"
        raise ValueError(
            f"Inkompatibel für diesen Server-Loader ({expected_loader}). "
            f"Unterstützte Loader laut {provider_name}: {supported}."
        )

    if expected_mc_version and not _is_mc_version_compatible(expected_mc_version, available_mc_versions):
        supported_versions = ", ".join(sorted(available_mc_versions)) if available_mc_versions else "unbekannt"
        raise ValueError(
            f"Inkompatibel für Minecraft {expected_mc_version}. "
            f"Unterstützte Versionen laut {provider_name}: {supported_versions}."
        )


def _normalize_release_channel(value: str | None) -> str:
    normalized = (value or "all").strip().lower()
    if normalized not in _VALID_RELEASE_CHANNELS:
        return "all"
    return normalized


def _matches_release_channel(candidate: str | None, requested: str) -> bool:
    if requested == "all":
        return True
    return (candidate or "release").strip().lower() == requested


def _curseforge_release_channel(release_type: int | None) -> str:
    mapping = {
        1: "release",
        2: "beta",
        3: "alpha",
    }
    return mapping.get(int(release_type or 1), "release")


def _normalize_search_text(value: str | None) -> str:
    cleaned = re.sub(r"[^a-z0-9]+", " ", (value or "").lower())
    return " ".join(cleaned.split())


def _epoch_seconds_to_iso(value: object) -> str | None:
    try:
        seconds = int(float(value))  # type: ignore[arg-type]
    except (TypeError, ValueError):
        return None
    if seconds <= 0:
        return None
    return datetime.fromtimestamp(seconds, tz=timezone.utc).isoformat()


def _build_spiget_project_url(item: dict) -> str:
    resource_id = str(item.get("id") or "").strip()
    file_url = str((item.get("file") or {}).get("url") or "").strip()
    slug = ""
    if file_url.startswith("resources/"):
        match = re.match(r"^resources/([^/?]+)\.", file_url)
        if match:
            slug = str(match.group(1) or "").strip()
    if slug and resource_id:
        return f"https://www.spigotmc.org/resources/{slug}.{resource_id}/"
    if resource_id:
        return f"https://www.spigotmc.org/resources/{resource_id}/"
    return "https://www.spigotmc.org/resources/"


def _compact_search_text(value: str | None) -> str:
    return re.sub(r"[^a-z0-9]+", "", (value or "").lower())


def _tokenize_search_text(value: str | None) -> list[str]:
    normalized = _normalize_search_text(value)
    if not normalized:
        return []
    return [token for token in normalized.split(" ") if token]


def _build_curseforge_query_variants(query: str) -> list[str]:
    base = (query or "").strip()
    if not base:
        return []

    variants: list[str] = [base]
    words = [part for part in re.split(r"[\s\-_]+", base) if part]
    significant_words = [
        word for word in words if _normalize_search_text(word) not in _SEARCH_STOPWORDS
    ]

    if len(significant_words) > 1:
        variants.append(" ".join(significant_words))

    if len(words) > 1:
        acronym_parts: list[str] = []
        for word in words:
            cleaned = re.sub(r"[^a-z0-9]+", "", word.lower())
            if not cleaned:
                continue
            if cleaned.isdigit():
                acronym_parts.append(cleaned)
            else:
                acronym_parts.append(cleaned[:1])
        acronym = "".join(acronym_parts)
        if len(acronym) >= 3:
            variants.append(acronym)

    compact = re.sub(r"[^a-z0-9]+", "", base.lower())
    if len(compact) >= 3:
        variants.append(compact)
        tokenized_compact = re.sub(r"([a-z]+)([0-9]+)$", r"\1 \2", compact)
        if tokenized_compact != compact:
            variants.append(tokenized_compact)

    significant_compact = re.sub(r"[^a-z0-9]+", "", "".join(significant_words).lower())
    if len(significant_compact) >= 3:
        variants.append(significant_compact)

    deduped: list[str] = []
    seen: set[str] = set()
    for variant in variants:
        normalized = variant.strip().lower()
        if not normalized or normalized in seen:
            continue
        seen.add(normalized)
        deduped.append(variant)
    return deduped[:6]


def _score_curseforge_item(
    item: dict,
    *,
    query: str,
    query_tokens: list[str],
    base_query: str,
    base_query_tokens: list[str],
    variant_index: int,
) -> float:
    title = str(item.get("name") or "")
    slug = str(item.get("slug") or "")
    summary = str(item.get("summary") or "")

    title_norm = _normalize_search_text(title)
    slug_norm = _normalize_search_text(slug)
    query_norm = _normalize_search_text(query)
    base_query_norm = _normalize_search_text(base_query)
    title_compact = _compact_search_text(title)
    slug_compact = _compact_search_text(slug)
    query_compact = _compact_search_text(query)
    base_query_compact = _compact_search_text(base_query)

    score = 0.0
    if query_norm and title_norm == query_norm:
        score += 12000
    elif query_norm and title_norm.startswith(query_norm):
        score += 8000
    elif query_norm and query_norm in title_norm:
        score += 5000

    if query_norm and slug_norm == query_norm:
        score += 7000
    elif query_norm and query_norm in slug_norm:
        score += 3500

    if query_compact and title_compact == query_compact:
        score += 9000
    elif query_compact and title_compact.startswith(query_compact):
        score += 6500
    elif query_compact and query_compact in title_compact:
        score += 4200

    if query_compact and slug_compact == query_compact:
        score += 5200
    elif query_compact and query_compact in slug_compact:
        score += 3000

    if base_query_compact and title_compact == base_query_compact:
        score += 2200
    elif base_query_compact and base_query_compact in title_compact:
        score += 1300

    if base_query_norm and title_norm == base_query_norm:
        score += 1800
    elif base_query_norm and base_query_norm in title_norm:
        score += 900

    summary_norm = _normalize_search_text(summary)
    title_tokens = set(_tokenize_search_text(title))
    slug_tokens = set(_tokenize_search_text(slug))
    summary_tokens = set(_tokenize_search_text(summary))

    token_hits = 0
    for token in query_tokens:
        if token in title_tokens:
            score += 850
            token_hits += 1
        elif token in slug_tokens:
            score += 500
            token_hits += 1
        elif token in summary_tokens:
            score += 90
            token_hits += 1
        elif token and token in title_compact:
            score += 220
            token_hits += 1
        elif token and token in slug_compact:
            score += 130
            token_hits += 1

    for token in base_query_tokens:
        if token in title_tokens:
            score += 220
        elif token in slug_tokens:
            score += 140

    if query_tokens and all(token in (title_norm + " " + slug_norm) for token in query_tokens):
        score += 2500

    if (query_tokens or base_query_tokens) and token_hits == 0 and not (
        query_compact and query_compact in (title_compact + slug_compact)
    ):
        score -= 1200

    if query_compact:
        score += SequenceMatcher(None, query_compact, title_compact).ratio() * 1800.0
        score += SequenceMatcher(None, query_compact, slug_compact).ratio() * 1000.0

    if base_query_compact and base_query_compact != query_compact:
        score += SequenceMatcher(None, base_query_compact, title_compact).ratio() * 700.0

    if variant_index == 0:
        score += 400
    elif variant_index == 1:
        score += 150

    try:
        downloads = float(item.get("downloadCount") or 0.0)
    except (TypeError, ValueError):
        downloads = 0.0
    if downloads > 0:
        score += min(300.0, math.log10(downloads + 1.0) * 45.0)

    return score


def _truncate_with_hash(value: str, max_len: int) -> str:
    normalized = str(value or "").strip()
    if not normalized:
        return "local"
    if len(normalized) <= max_len:
        return normalized
    digest = hashlib.sha1(normalized.encode("utf-8", errors="ignore")).hexdigest()[:8]
    keep = max(1, max_len - len(digest) - 1)
    return f"{normalized[:keep]}-{digest}"


def _local_version_from_file_name(file_name: str) -> str | None:
    stem = Path(file_name).stem
    match = re.search(r"(?:^|[\W_])v?(\d+\.\d+(?:\.\d+)?(?:[a-z0-9._-]*)?)$", stem, re.IGNORECASE)
    if match:
        return match.group(1)
    return None


def _sync_local_content_entries(db: Session, server: Server) -> bool:
    # Waehrend eines laufenden Klon-Vorgangs (Ordner wird gerade 1:1 kopiert) nicht scannen -
    # sonst entstehen 'local'-Zeilen fuer halb kopierte Dateien, die spaeter mit den kopierten
    # Provider-Zeilen kollidieren (Dubletten).
    if (server.status or "").strip().lower() == "provisioning":
        return False
    base_path = Path(server.base_path).expanduser().resolve()
    if not base_path.exists() or not base_path.is_dir():
        return False

    folders = [
        ("mod", base_path / "mods"),
        ("plugin", base_path / "plugins"),
        # Datapacks liegen im Welt-Ordner (per-World-Name, nicht hart "world").
        ("datapack", base_path / _server_level_name(server) / "datapacks"),
    ]
    tracked_by_type: dict[str, set[str]] = {"mod": set(), "plugin": set(), "datapack": set()}
    stmt = select(InstalledContent).where(InstalledContent.server_id == server.id)
    existing_entries = list(db.scalars(stmt))
    for entry in existing_entries:
        content_type = (entry.content_type or "").strip().lower()
        if content_type not in tracked_by_type:
            continue
        tracked_by_type[content_type].add((entry.file_name or "").strip().lower())

    changed = False
    for content_type, folder in folders:
        if not folder.exists() or not folder.is_dir():
            continue
        for file_path in sorted(folder.iterdir()):
            if not file_path.is_file():
                continue
            file_name = file_path.name
            if file_path.suffix.lower() not in {".jar", ".zip"}:
                continue
            if len(file_name) > 256:
                continue
            lowered_name = file_name.lower()
            if lowered_name in tracked_by_type[content_type]:
                continue

            local_name = Path(file_name).stem or file_name
            local_version = _local_version_from_file_name(file_name)
            entry = InstalledContent(
                server_id=server.id,
                provider_name="local",
                content_type=content_type,
                external_project_id=_truncate_with_hash(file_name, 128),
                external_version_id=_truncate_with_hash(local_version or "local", 128),
                name=_truncate_with_hash(local_name, 256),
                version_label=_truncate_with_hash(local_version, 128) if local_version else None,
                file_name=file_name,
                installed_by_user_id=None,
            )
            db.add(entry)
            tracked_by_type[content_type].add(lowered_name)
            changed = True

    if changed:
        db.commit()

    return changed


def _safe_file_name(file_name: str) -> str:
    sanitized = Path(file_name).name.strip()
    if not sanitized:
        raise ValueError("Ungültiger Dateiname.")
    return sanitized


def _content_file_path(server: Server, content_type: str, file_name: str) -> Path:
    return _target_dir(server, content_type) / _safe_file_name(file_name)


def _delete_content_file(server: Server, content_type: str, file_name: str) -> None:
    target = _content_file_path(server, content_type, file_name)
    if not target.exists():
        return
    try:
        target.unlink()
    except FileNotFoundError:
        # Race-safe: file disappeared between exists() and unlink().
        return
    except OSError as exc:
        reason = str(exc)
        raise ValueError(
            f"Datei konnte nicht gelöscht werden: {target} ({reason}). "
            "Bitte Server stoppen und erneut versuchen."
        ) from exc


def _remove_existing_project_entries(
    db: Session,
    server: Server,
    *,
    provider_name: str,
    project_id: str,
    content_type: str,
) -> list[int]:
    stmt = (
        select(InstalledContent)
        .where(InstalledContent.server_id == server.id)
        .where(InstalledContent.provider_name == provider_name)
        .where(InstalledContent.external_project_id == project_id)
        .where(InstalledContent.content_type == content_type)
    )
    existing = list(db.scalars(stmt))
    if not existing:
        return []

    removed_ids: list[int] = []
    for entry in existing:
        _delete_content_file(server, entry.content_type, entry.file_name)
        removed_ids.append(entry.id)
        db.delete(entry)
    return removed_ids


def _find_installed_entry(
    db: Session,
    server: Server,
    *,
    provider_name: str,
    project_id: str,
    content_type: str,
) -> InstalledContent | None:
    stmt = (
        select(InstalledContent)
        .where(InstalledContent.server_id == server.id)
        .where(InstalledContent.provider_name == provider_name)
        .where(InstalledContent.external_project_id == project_id)
        .where(InstalledContent.content_type == content_type)
        .order_by(InstalledContent.id.desc())
    )
    return db.scalars(stmt).first()


def _modrinth_required_dependencies(payload: dict) -> list[dict[str, str]]:
    result: list[dict[str, str]] = []
    seen: set[tuple[str, str]] = set()
    for item in payload.get("dependencies") or []:
        if not isinstance(item, dict):
            continue
        dep_type = str(item.get("dependency_type") or "").strip().lower()
        if dep_type != "required":
            continue
        dep_project_id = str(item.get("project_id") or "").strip()
        dep_version_id = str(item.get("version_id") or "").strip()
        if not dep_project_id and not dep_version_id:
            continue
        key = (dep_project_id, dep_version_id)
        if key in seen:
            continue
        seen.add(key)
        result.append(
            {
                "project_id": dep_project_id,
                "version_id": dep_version_id,
            }
        )
    return result


def _curseforge_required_dependencies(file_data: dict) -> list[dict[str, int | None]]:
    result: list[dict[str, int | None]] = []
    seen: set[tuple[int, int | None]] = set()
    for item in file_data.get("dependencies") or []:
        if not isinstance(item, dict):
            continue
        try:
            relation_type = int(item.get("relationType") or 0)
        except (TypeError, ValueError):
            continue
        if relation_type not in _CURSEFORGE_REQUIRED_RELATION_TYPES:
            continue
        try:
            mod_id = int(item.get("modId") or 0)
        except (TypeError, ValueError):
            continue
        if mod_id <= 0:
            continue

        file_id_value = (
            item.get("fileId")
            or item.get("dependencyFileId")
            or item.get("modFileId")
        )
        dep_file_id: int | None
        try:
            dep_file_id = int(file_id_value) if file_id_value is not None else None
        except (TypeError, ValueError):
            dep_file_id = None
        if dep_file_id is not None and dep_file_id <= 0:
            dep_file_id = None

        key = (mod_id, dep_file_id)
        if key in seen:
            continue
        seen.add(key)
        result.append(
            {
                "mod_id": mod_id,
                "file_id": dep_file_id,
            }
        )
    return result


def _modrinth_project_has_channel_match(
    project_id: str,
    mc_versions: list[str],
    loaders: list[str],
    release_channel: str,
) -> bool:
    params: dict[str, str] = {}
    if mc_versions:
        params["game_versions"] = json.dumps(mc_versions)
    if loaders:
        params["loaders"] = json.dumps(loaders)
    query = urllib.parse.urlencode(params)
    url = f"{MODRINTH_BASE}/project/{project_id}/version"
    if query:
        url = f"{url}?{query}"
    payload = _request_json(url, headers=_modrinth_headers())
    if not isinstance(payload, list):
        return False
    for item in payload:
        version_type = str(item.get("version_type") or "release").lower()
        if _matches_release_channel(version_type, release_channel):
            return True
    return False


def _curseforge_project_has_channel_match(
    mod_id: int,
    mc_version: str | None,
    loader: str | None,
    content_type: str,
    release_channel: str,
) -> bool:
    loader = _normalize_loader(loader)
    params: dict[str, str] = {"pageSize": "30"}
    if mc_version:
        params["gameVersion"] = mc_version
    loader_type = _curseforge_loader_type(loader, content_type)
    if loader_type is not None:
        params["modLoaderType"] = str(loader_type)
    url = f"{CURSEFORGE_BASE}/v1/mods/{mod_id}/files?{urllib.parse.urlencode(params)}"
    payload = _request_json(url, headers=_curseforge_headers())
    files = payload.get("data", []) if isinstance(payload, dict) else []
    for item in files:
        channel = _curseforge_release_channel(item.get("releaseType"))
        if _matches_release_channel(channel, release_channel):
            return True
    return False


def search_modrinth(
    query: str,
    mc_version: str | None,
    loader: str | None,
    content_type: str,
    release_channel: str = "all",
    sort_by: str = "relevance",
    categories: list[str] | None = None,
) -> list[dict]:
    release_channel = _normalize_release_channel(release_channel)
    sort_by = _normalize_sort_by(sort_by)
    mc_versions = _normalize_mc_version_list(mc_version)
    loaders = _normalize_loader_list(loader)
    category_tokens = _normalize_categories(categories)
    project_types = _modrinth_project_types_for_content_type(content_type)
    facets: list[list[str]] = [[f"project_type:{project_type}" for project_type in project_types]]
    if mc_versions:
        facets.append([f"versions:{version}" for version in mc_versions])
    if loaders:
        facets.append([f"categories:{item}" for item in loaders])
    if category_tokens:
        facets.append([f"categories:{token}" for token in category_tokens])
    index_mapping = {
        "relevance": "relevance",
        "downloads": "downloads",
        "popularity": "follows",
        "newest": "newest",
        "updated": "updated",
    }
    params = {
        "limit": 30,
        "facets": json.dumps(facets),
        "index": index_mapping.get(sort_by, "relevance"),
    }
    if query.strip():
        params["query"] = query.strip()
    url = f"{MODRINTH_BASE}/search?{urllib.parse.urlencode(params)}"
    payload = _request_json(url, headers=_modrinth_headers())
    results: list[dict] = []
    hits = payload.get("hits", []) if isinstance(payload, dict) else []
    for item in hits:
        project_id = str(item.get("project_id") or "")
        if not project_id:
            continue
        if release_channel != "all":
            try:
                if not _modrinth_project_has_channel_match(
                    project_id,
                    mc_versions,
                    loaders,
                    release_channel,
                ):
                    continue
            except Exception:
                continue
        results.append(
            {
                "id": project_id,
                "title": item.get("title"),
                "description": item.get("description"),
                "downloads": item.get("downloads"),
                "followers": item.get("follows"),
                "icon_url": item.get("icon_url"),
                "updated_at": item.get("date_modified"),
                "author": item.get("author"),
                "categories": item.get("categories") or [],
                "project_url": f"https://modrinth.com/{content_type}/{item.get('slug') or project_id}",
                "provider": "modrinth",
            }
        )
    return results


def list_modrinth_versions(
    project_id: str,
    mc_version: str | None,
    loader: str | None,
    release_channel: str = "all",
) -> list[dict]:
    release_channel = _normalize_release_channel(release_channel)
    mc_versions = _normalize_mc_version_list(mc_version)
    loaders = _normalize_loader_list(loader)
    params: dict[str, str] = {}
    if mc_versions:
        params["game_versions"] = json.dumps(mc_versions)
    if loaders:
        params["loaders"] = json.dumps(loaders)
    query = urllib.parse.urlencode(params)
    url = f"{MODRINTH_BASE}/project/{project_id}/version"
    if query:
        url = f"{url}?{query}"
    payload = _request_json(url, headers=_modrinth_headers())
    versions: list[dict] = []
    items = payload if isinstance(payload, list) else []
    for item in items:
        channel = str(item.get("version_type") or "release").lower()
        if not _matches_release_channel(channel, release_channel):
            continue
        versions.append(
            {
                "id": item.get("id"),
                "name": item.get("name"),
                "version_number": item.get("version_number"),
                "date": item.get("date_published"),
                "release_channel": channel,
                "mc_versions": [str(v) for v in item.get("game_versions") or []],
                "loaders": [str(v) for v in item.get("loaders") or []],
            }
        )
    versions.sort(key=lambda item: str(item.get("date") or ""), reverse=True)
    return versions


def install_modrinth(
    db: Session,
    server: Server,
    project_id: str,
    version_id: str,
    content_type: str,
    user_id: int | None,
    _processing: set[tuple[str, str]] | None = None,
    _dependency_depth: int = 0,
    _is_dependency: bool = False,
    _auto_installed: list[InstalledContent] | None = None,
) -> InstalledContent:
    normalized_project_id = str(project_id).strip()
    normalized_version_id = str(version_id).strip()
    if not normalized_project_id or not normalized_version_id:
        raise ValueError("project_id und version_id erforderlich.")
    if _dependency_depth > _MAX_DEPENDENCY_DEPTH:
        raise ValueError("Abhängigkeitskette zu tief. Bitte manuell prüfen.")

    processing = _processing if _processing is not None else set()
    stack_key = ("modrinth", normalized_project_id)
    if stack_key in processing:
        existing_entry = _find_installed_entry(
            db,
            server,
            provider_name="modrinth",
            project_id=normalized_project_id,
            content_type=content_type,
        )
        if existing_entry is not None:
            return existing_entry
        raise ValueError(f"Abhängigkeitszyklus erkannt (Modrinth: {normalized_project_id}).")

    processing.add(stack_key)
    try:
        url = f"{MODRINTH_BASE}/version/{normalized_version_id}"
        payload = _request_json(url, headers=_modrinth_headers())

        payload_project_id = str(payload.get("project_id") or "").strip()
        if payload_project_id:
            normalized_project_id = payload_project_id

        if content_type == "mod":
            dependencies = _modrinth_required_dependencies(payload if isinstance(payload, dict) else {})
            expected_loader = _expected_server_loader(server, content_type)
            expected_mc_version = _expected_server_mc_version(server)
            for dependency in dependencies:
                dep_project_id = str(dependency.get("project_id") or "").strip()
                dep_version_id = str(dependency.get("version_id") or "").strip()

                if dep_version_id and not dep_project_id:
                    dep_payload = _request_json(
                        f"{MODRINTH_BASE}/version/{dep_version_id}",
                        headers=_modrinth_headers(),
                    )
                    dep_project_id = str(dep_payload.get("project_id") or "").strip()
                if not dep_project_id:
                    continue

                existing_dep = _find_installed_entry(
                    db,
                    server,
                    provider_name="modrinth",
                    project_id=dep_project_id,
                    content_type=content_type,
                )
                if existing_dep is not None and (
                    not dep_version_id or str(existing_dep.external_version_id) == dep_version_id
                ):
                    continue

                if not dep_version_id:
                    dep_versions = list_modrinth_versions(
                        dep_project_id,
                        expected_mc_version,
                        expected_loader,
                        release_channel="all",
                    )
                    if not dep_versions:
                        raise ValueError(
                            f"Abhängigkeit konnte nicht aufgelöst werden (Modrinth: {dep_project_id})."
                        )
                    dep_version_id = str(dep_versions[0].get("id") or "").strip()
                    if not dep_version_id:
                        raise ValueError(
                            f"Abhängigkeit ohne installierbare Version (Modrinth: {dep_project_id})."
                        )

                install_modrinth(
                    db,
                    server,
                    dep_project_id,
                    dep_version_id,
                    content_type,
                    user_id,
                    _processing=processing,
                    _dependency_depth=_dependency_depth + 1,
                    _is_dependency=True,
                    _auto_installed=_auto_installed,
                )

        version_loaders = {
            loader
            for loader in (
                _normalize_loader(str(entry or "")) for entry in (payload.get("loaders") or [])
            )
            if loader
        }
        version_mc_versions = {
            str(entry).strip()
            for entry in (payload.get("game_versions") or [])
            if str(entry).strip()
        }
        _raise_if_incompatible_with_server(
            server,
            content_type,
            provider_name="Modrinth",
            available_loaders=version_loaders,
            available_mc_versions=version_mc_versions,
        )
        files = payload.get("files", [])
        if not files:
            raise ValueError("Keine Dateien für diese Version gefunden.")
        primary = next((item for item in files if item.get("primary")), files[0])
        file_url = primary.get("url")
        file_name = _safe_file_name(str(primary.get("filename") or ""))
        if not file_url or not file_name:
            raise ValueError("Download-URL fehlt.")

        _remove_existing_project_entries(
            db,
            server,
            provider_name="modrinth",
            project_id=normalized_project_id,
            content_type=content_type,
        )

        target = _content_file_path(server, content_type, file_name)
        try:
            _download_file(file_url, target, headers=_modrinth_headers())
        except Exception as exc:
            raise ValueError(f"Download fehlgeschlagen: {exc}") from exc

        project = _request_json(
            f"{MODRINTH_BASE}/project/{normalized_project_id}",
            headers=_modrinth_headers(),
        )

        entry = InstalledContent(
            server_id=server.id,
            provider_name="modrinth",
            content_type=content_type,
            external_project_id=normalized_project_id,
            external_version_id=normalized_version_id,
            name=project.get("title") or normalized_project_id,
            version_label=payload.get("version_number"),
            file_name=file_name,
            installed_by_user_id=user_id,
        )
        db.add(entry)
        db.commit()
        db.refresh(entry)

        audit_service.log_action(
            db,
            action="content.install",
            user_id=user_id,
            server_id=server.id,
            details=(
                f"provider=modrinth project={normalized_project_id} "
                f"version={normalized_version_id} dependency={int(_is_dependency)}"
            ),
        )
        if _is_dependency and _auto_installed is not None:
            _auto_installed.append(entry)
        return entry
    finally:
        processing.discard(stack_key)


def _curseforge_loader_type(loader: str | None, content_type: str) -> int | None:
    loader = _normalize_loader(loader)
    if content_type == "modpack":
        mapping = {"forge": 1, "fabric": 4, "quilt": 5, "neoforge": 6}
        return mapping.get(loader)
    if content_type in {"plugin", "datapack", "resourcepack"}:
        # Bukkit-Plugins (5), Data Packs (6945) und Resource Packs (12) kennen
        # keinen modLoaderType. Ein Loader-Filter wuerde ALLE Ergebnisse
        # herausfiltern -> daher hier keinen Loader-Filter setzen.
        return None
    mapping = {"forge": 1, "fabric": 4, "quilt": 5, "neoforge": 6}
    if loader in mapping:
        return mapping[loader]
    return None


def _curseforge_class_id(content_type: str) -> int:
    normalized = (content_type or "mod").strip().lower()
    return _CURSEFORGE_CLASS_IDS.get(normalized, _CURSEFORGE_CLASS_IDS["mod"])


def _curseforge_sort_field(sort_by: str, *, has_query: bool) -> int | None:
    normalized = _normalize_sort_by(sort_by)
    if normalized == "relevance" and has_query:
        return None
    mapping = {
        "relevance": 2,
        "popularity": 2,
        "updated": 3,
        "newest": 3,
        "downloads": 6,
    }
    return mapping.get(normalized, 2)


def list_modrinth_categories(content_type: str) -> list[dict]:
    allowed_project_types = set(_modrinth_project_types_for_content_type(content_type))
    payload = _request_json(f"{MODRINTH_BASE}/tag/category", headers=_modrinth_headers())
    categories: list[dict] = []
    items = payload if isinstance(payload, list) else []
    for item in items:
        if not isinstance(item, dict):
            continue
        project_type = str(item.get("project_type") or "").strip().lower()
        if project_type not in allowed_project_types:
            continue
        slug = str(item.get("name") or "").strip()
        if not slug:
            continue
        display_label = str(item.get("display_name") or slug).strip()
        if not display_label:
            continue
        label = display_label.replace("_", " ").replace("-", " ").strip()
        if label == label.lower():
            label = label.title()
        categories.append(
            {
                "id": slug,
                "label": label,
                "provider": "modrinth",
            }
        )
    categories.sort(key=lambda item: str(item.get("label") or "").lower())
    return categories


def list_curseforge_categories(content_type: str) -> list[dict]:
    class_id = _curseforge_class_id(content_type)
    params = {
        "gameId": str(MC_GAME_ID),
        "classId": str(class_id),
    }
    url = f"{CURSEFORGE_BASE}/v1/categories?{urllib.parse.urlencode(params)}"
    payload = _request_json(url, headers=_curseforge_headers())
    data = payload.get("data", []) if isinstance(payload, dict) else []
    categories: list[dict] = []
    seen_ids: set[int] = set()
    for item in data:
        if not isinstance(item, dict):
            continue
        try:
            category_id = int(item.get("id") or 0)
        except (TypeError, ValueError):
            continue
        name = str(item.get("name") or "").strip()
        if not name or category_id <= 0:
            continue
        if category_id in seen_ids:
            continue
        seen_ids.add(category_id)
        categories.append(
            {
                "id": str(category_id),
                "label": name,
                "provider": "curseforge",
            }
        )
    categories.sort(key=lambda item: str(item.get("label") or "").lower())
    return categories


def list_modrinth_game_versions() -> list[str]:
    payload = _request_json(f"{MODRINTH_BASE}/tag/game_version", headers=_modrinth_headers())
    values: list[str] = []
    items = payload if isinstance(payload, list) else []
    for item in items:
        if not isinstance(item, dict):
            continue
        version = str(item.get("version") or "").strip()
        version_type = str(item.get("version_type") or "").strip().lower()
        if not version:
            continue
        # Fuer die UI primär stabile Versionen.
        if version_type and version_type not in {"release", "old_beta", "old_alpha"}:
            continue
        values.append(version)
    seen: set[str] = set()
    deduped: list[str] = []
    for value in values:
        if value in seen:
            continue
        seen.add(value)
        deduped.append(value)
    return deduped[:300]


def list_modrinth_loader_types() -> list[str]:
    payload = _request_json(f"{MODRINTH_BASE}/tag/loader", headers=_modrinth_headers())
    values: list[str] = []
    items = payload if isinstance(payload, list) else []
    for item in items:
        if not isinstance(item, dict):
            continue
        loader = str(item.get("name") or "").strip().lower()
        normalized = _normalize_loader(loader)
        if normalized:
            values.append(normalized)
    preferred_order = ["forge", "neoforge", "fabric", "quilt", "paper", "spigot", "bukkit"]
    seen: set[str] = set()
    deduped: list[str] = []
    for item in preferred_order:
        if item in values and item not in seen:
            seen.add(item)
            deduped.append(item)
    for item in values:
        if item in seen:
            continue
        seen.add(item)
        deduped.append(item)
    return deduped


def list_curseforge_game_versions() -> list[str]:
    payload = _request_json(f"{CURSEFORGE_BASE}/v1/minecraft/version", headers=_curseforge_headers())
    data = payload.get("data", []) if isinstance(payload, dict) else []
    values: list[str] = []
    for item in data:
        if not isinstance(item, dict):
            continue
        version = str(item.get("versionString") or "").strip()
        if not version:
            continue
        values.append(version)
    seen: set[str] = set()
    deduped: list[str] = []
    for value in values:
        if value in seen:
            continue
        seen.add(value)
        deduped.append(value)
    return deduped[:300]


def list_curseforge_loader_types(content_type: str) -> list[str]:
    normalized_content_type = (content_type or "mod").strip().lower()
    if normalized_content_type == "plugin":
        return ["paper", "spigot", "bukkit"]

    payload = _request_json(f"{CURSEFORGE_BASE}/v1/minecraft/modloader", headers=_curseforge_headers())
    data = payload.get("data", []) if isinstance(payload, dict) else []
    values: list[str] = []
    for item in data:
        if not isinstance(item, dict):
            continue
        name = str(item.get("name") or "").strip().lower()
        normalized = _normalize_loader(name)
        if normalized:
            values.append(normalized)
    # CurseForge can return many version-specific names and, depending on endpoint behavior,
    # sometimes only a subset. Keep canonical loader families always selectable.
    preferred_order = ["forge", "neoforge", "fabric", "quilt", "paper", "spigot", "bukkit"]
    required_families = ["forge", "neoforge", "fabric", "quilt"]
    for required in required_families:
        if required not in values:
            values.append(required)
    seen: set[str] = set()
    deduped: list[str] = []
    for item in preferred_order:
        if item in values and item not in seen:
            seen.add(item)
            deduped.append(item)
    for item in values:
        if item in seen:
            continue
        seen.add(item)
        deduped.append(item)
    return deduped


def list_bukkit_categories(content_type: str) -> list[dict]:
    if (content_type or "mod").strip().lower() != "plugin":
        return []
    payload = _request_json(f"{SPIGET_BASE}/categories?size=200&page=1&sort=name", headers=_spiget_headers())
    data = payload if isinstance(payload, list) else []
    categories: list[dict] = []
    seen: set[str] = set()
    for item in data:
        if not isinstance(item, dict):
            continue
        category_id = str(item.get("id") or "").strip()
        category_name = str(item.get("name") or "").strip()
        if not category_id or not category_name:
            continue
        if category_id in seen:
            continue
        seen.add(category_id)
        categories.append(
            {
                "id": category_id,
                "label": category_name,
                "provider": "bukkit",
            }
        )
    categories.sort(key=lambda entry: str(entry.get("label") or "").lower())
    return categories


def list_bukkit_game_versions() -> list[str]:
    try:
        return list_minecraft_versions(minimum="1.7.10", channel="release", limit=300)
    except Exception:
        return []


def list_bukkit_loader_types(content_type: str) -> list[str]:
    if (content_type or "mod").strip().lower() != "plugin":
        return []
    return ["paper", "spigot", "bukkit"]


def _spiget_sort(sort_by: str) -> str:
    normalized = _normalize_sort_by(sort_by)
    mapping = {
        "relevance": "-downloads",
        "downloads": "-downloads",
        "popularity": "-likes",
        "updated": "-updateDate",
        "newest": "-releaseDate",
    }
    return mapping.get(normalized, "-downloads")


def search_bukkit(
    query: str,
    mc_version: str | None,
    loader: str | None,
    content_type: str,
    release_channel: str = "all",
    sort_by: str = "relevance",
    categories: list[str] | None = None,
) -> list[dict]:
    normalized_content_type = (content_type or "mod").strip().lower()
    if normalized_content_type != "plugin":
        return []
    release_channel = _normalize_release_channel(release_channel)
    if release_channel not in {"all", "release"}:
        return []

    mc_versions = _normalize_mc_version_list(mc_version)
    expected_mc_version = mc_versions[0] if mc_versions else ""
    category_tokens = {token for token in _normalize_categories(categories)}
    sort_value = _spiget_sort(sort_by)

    query_value = str(query or "").strip()
    if query_value:
        search_target = urllib.parse.quote(query_value, safe="")
        url = f"{SPIGET_BASE}/search/resources/{search_target}?size=200&page=1&sort={urllib.parse.quote(sort_value)}"
    else:
        url = f"{SPIGET_BASE}/resources/free?size=200&page=1&sort={urllib.parse.quote(sort_value)}"
    payload = _request_json(url, headers=_spiget_headers())
    items = payload if isinstance(payload, list) else []
    category_name_by_id: dict[str, str] = {}
    try:
        categories_payload = _request_json(
            f"{SPIGET_BASE}/categories?size=200&page=1&sort=name",
            headers=_spiget_headers(),
        )
        for category in (categories_payload if isinstance(categories_payload, list) else []):
            if not isinstance(category, dict):
                continue
            category_id = str(category.get("id") or "").strip()
            category_name = str(category.get("name") or "").strip()
            if category_id and category_name:
                category_name_by_id[category_id] = category_name
    except Exception:
        category_name_by_id = {}

    results: list[dict] = []
    for item in items:
        if not isinstance(item, dict):
            continue
        resource_id = str(item.get("id") or "").strip()
        if not resource_id:
            continue
        if bool(item.get("premium")):
            continue
        if bool(item.get("external")):
            continue

        item_category_id = str((item.get("category") or {}).get("id") or "").strip()
        if category_tokens and (not item_category_id or item_category_id not in category_tokens):
            continue

        tested_versions = {
            str(version).strip()
            for version in (item.get("testedVersions") or [])
            if str(version).strip()
        }
        if expected_mc_version and tested_versions and not _is_mc_version_compatible(expected_mc_version, tested_versions):
            continue

        resource_name = str(item.get("name") or "").strip()
        icon_url = str((item.get("icon") or {}).get("url") or "").strip()
        if icon_url and not icon_url.startswith("http"):
            icon_url = f"https://www.spigotmc.org/{icon_url.lstrip('/')}"

        author_id = str((item.get("author") or {}).get("id") or "").strip()
        contributors = str(item.get("contributors") or "").strip()
        author_label = contributors or (f"Author #{author_id}" if author_id else "-")

        results.append(
            {
                "id": resource_id,
                "title": resource_name or f"Resource {resource_id}",
                "description": str(item.get("tag") or "").strip(),
                "downloads": item.get("downloads"),
                "followers": item.get("likes"),
                "icon_url": icon_url or None,
                "updated_at": _epoch_seconds_to_iso(item.get("updateDate")),
                "author": author_label,
                "categories": (
                    [category_name_by_id.get(item_category_id, f"Category {item_category_id}")]
                    if item_category_id
                    else []
                ),
                "project_url": _build_spiget_project_url(item),
                "provider": "bukkit",
            }
        )
        if len(results) >= _SEARCH_RESULT_CAP:
            break

    return results


def list_bukkit_versions(
    resource_id: int,
    mc_version: str | None,
    loader: str | None,
    release_channel: str = "all",
) -> list[dict]:
    del loader  # Bukkit/Spigot resources are plugin-only in this provider.
    normalized_channel = _normalize_release_channel(release_channel)
    if normalized_channel not in {"all", "release"}:
        return []

    expected_mc = str(mc_version or "").strip()
    detail_payload = _request_json(f"{SPIGET_BASE}/resources/{int(resource_id)}", headers=_spiget_headers())
    if not isinstance(detail_payload, dict):
        return []
    tested_versions = {
        str(version).strip()
        for version in (detail_payload.get("testedVersions") or [])
        if str(version).strip()
    }
    if expected_mc and tested_versions and not _is_mc_version_compatible(expected_mc, tested_versions):
        return []

    payload = _request_json(
        f"{SPIGET_BASE}/resources/{int(resource_id)}/versions?size=100&page=1&sort=-id",
        headers=_spiget_headers(),
    )
    items = payload if isinstance(payload, list) else []
    versions: list[dict] = []
    for item in items:
        if not isinstance(item, dict):
            continue
        version_id = str(item.get("id") or "").strip()
        if not version_id:
            continue
        name = str(item.get("name") or "").strip() or version_id
        versions.append(
            {
                "id": version_id,
                "name": name,
                "version_number": name,
                "date": _epoch_seconds_to_iso(item.get("releaseDate")),
                "release_channel": "release",
            }
        )
    versions.sort(key=lambda entry: str(entry.get("date") or ""), reverse=True)
    return versions


def search_curseforge(
    query: str,
    mc_version: str | None,
    loader: str | None,
    content_type: str,
    release_channel: str = "all",
    sort_by: str = "relevance",
    categories: list[str] | None = None,
) -> list[dict]:
    release_channel = _normalize_release_channel(release_channel)
    sort_by = _normalize_sort_by(sort_by)
    mc_versions = _normalize_mc_version_list(mc_version)
    loaders = _normalize_loader_list(loader)
    category_tokens = _normalize_categories(categories)
    has_query = bool(query.strip())
    query_variants = _build_curseforge_query_variants(query) if has_query else [""]

    page_size = 50
    if has_query and sort_by == "relevance":
        max_pages_per_variant = 8 if len(query.strip()) >= 6 else 6
    else:
        max_pages_per_variant = 2
    base_params: dict[str, str] = {
        "gameId": str(MC_GAME_ID),
        "pageSize": str(page_size),
    }
    base_params["classId"] = str(_curseforge_class_id(content_type))
    sort_field = _curseforge_sort_field(sort_by, has_query=has_query)
    if sort_field is not None:
        base_params["sortField"] = str(sort_field)
        base_params["sortOrder"] = "desc"

    category_ids: list[int | None] = [None]
    parsed_categories: list[int] = []
    for token in category_tokens:
        try:
            parsed_categories.append(int(token))
        except ValueError:
            continue
    if parsed_categories:
        category_ids = parsed_categories

    mc_candidates: list[str | None] = [None]
    if mc_versions:
        mc_candidates = mc_versions[:4]

    loader_candidates: list[str | None] = [None]
    if loaders:
        loader_candidates = loaders[:4]

    query_tokens = [
        token for token in _tokenize_search_text(query) if token not in _SEARCH_STOPWORDS
    ]
    scored_by_id: dict[int, tuple[float, dict]] = {}
    ordered_items: list[dict] = []
    seen_ordered_ids: set[int] = set()

    for category_id in category_ids:
        for mc_candidate in mc_candidates:
            for loader_candidate in loader_candidates:
                loader_type = _curseforge_loader_type(loader_candidate, content_type)
                for variant_index, variant in enumerate(query_variants):
                    variant_tokens = [
                        token for token in _tokenize_search_text(variant) if token not in _SEARCH_STOPWORDS
                    ]
                    pages_for_variant = max_pages_per_variant
                    if has_query and sort_by == "relevance" and variant_index > 0:
                        pages_for_variant = max(2, max_pages_per_variant - 2)
                    for page in range(pages_for_variant):
                        params = dict(base_params)
                        if mc_candidate:
                            params["gameVersion"] = mc_candidate
                        if loader_type is not None:
                            params["modLoaderType"] = str(loader_type)
                        if has_query and variant:
                            params["searchFilter"] = variant
                        if category_id is not None:
                            params["categoryId"] = str(category_id)
                        params["index"] = str(page * page_size)
                        url = f"{CURSEFORGE_BASE}/v1/mods/search?{urllib.parse.urlencode(params)}"
                        payload = _request_json(url, headers=_curseforge_headers())
                        data = payload.get("data", []) if isinstance(payload, dict) else []
                        if not data:
                            break
                        for item in data:
                            mod_id_raw = item.get("id")
                            try:
                                mod_id = int(mod_id_raw)
                            except (TypeError, ValueError):
                                continue

                            if has_query and sort_by == "relevance":
                                score = _score_curseforge_item(
                                    item,
                                    query=variant or query,
                                    query_tokens=variant_tokens or query_tokens,
                                    base_query=query,
                                    base_query_tokens=query_tokens,
                                    variant_index=variant_index,
                                )
                                existing = scored_by_id.get(mod_id)
                                if existing is None or score > existing[0]:
                                    scored_by_id[mod_id] = (score, item)
                                continue

                            if mod_id in seen_ordered_ids:
                                continue
                            seen_ordered_ids.add(mod_id)
                            ordered_items.append(item)
                        if len(data) < page_size and not (has_query and sort_by == "relevance"):
                            break

    results: list[dict] = []

    def _build_project_url(mod_id: int, item: dict) -> str:
        links = item.get("links") or {}
        if isinstance(links, dict):
            website = str(links.get("websiteUrl") or "").strip()
            if website:
                return website
        slug = str(item.get("slug") or "").strip()
        if content_type == "plugin":
            base = "https://www.curseforge.com/minecraft/bukkit-plugins"
        elif content_type == "modpack":
            base = "https://www.curseforge.com/minecraft/modpacks"
        else:
            base = "https://www.curseforge.com/minecraft/mc-mods"
        if slug:
            return f"{base}/{slug}"
        return f"{base}/{mod_id}"

    if has_query and sort_by == "relevance":
        candidates = [item for _, (_, item) in sorted(scored_by_id.items(), key=lambda entry: entry[1][0], reverse=True)]
    else:
        candidates = ordered_items

    release_check_mc = mc_versions[0] if len(mc_versions) == 1 else None
    release_check_loader = loaders[0] if len(loaders) == 1 else None

    for item in candidates:
        try:
            mod_id = int(item.get("id") or 0)
        except (TypeError, ValueError):
            continue
        if mod_id <= 0:
            continue
        if release_channel != "all":
            try:
                if not _curseforge_project_has_channel_match(
                    mod_id,
                    release_check_mc,
                    release_check_loader,
                    content_type,
                    release_channel,
                ):
                    continue
            except Exception:
                continue
        authors: list[str] = []
        for author in item.get("authors") or []:
            if not isinstance(author, dict):
                continue
            name = str(author.get("name") or "").strip()
            if name:
                authors.append(name)
        category_labels: list[str] = []
        for category in item.get("categories") or []:
            if not isinstance(category, dict):
                continue
            label = str(category.get("name") or "").strip()
            if label:
                category_labels.append(label)
        results.append(
            {
                "id": mod_id,
                "title": item.get("name"),
                "description": item.get("summary"),
                "downloads": item.get("downloadCount"),
                "followers": item.get("thumbsUpCount"),
                "icon_url": (item.get("logo") or {}).get("thumbnailUrl") or (item.get("logo") or {}).get("url"),
                "updated_at": item.get("dateModified"),
                "author": ", ".join(authors),
                "categories": category_labels,
                "project_url": _build_project_url(mod_id, item),
                "provider": "curseforge",
            }
        )
        if len(results) >= _SEARCH_RESULT_CAP:
            break
    return results


def list_curseforge_versions(
    mod_id: int,
    mc_version: str | None,
    loader: str | None,
    content_type: str,
    release_channel: str = "all",
) -> list[dict]:
    release_channel = _normalize_release_channel(release_channel)
    mc_versions = _normalize_mc_version_list(mc_version)
    loaders = _normalize_loader_list(loader)
    mc_candidates: list[str | None] = [None]
    if mc_versions:
        mc_candidates = mc_versions[:4]
    loader_candidates: list[str | None] = [None]
    if loaders:
        loader_candidates = loaders[:4]

    versions: list[dict] = []
    seen_ids: set[str] = set()
    for mc_candidate in mc_candidates:
        for loader_candidate in loader_candidates:
            params: dict[str, str] = {}
            if mc_candidate:
                params["gameVersion"] = mc_candidate
            loader_type = _curseforge_loader_type(loader_candidate, content_type)
            if loader_type is not None:
                params["modLoaderType"] = str(loader_type)
            url = f"{CURSEFORGE_BASE}/v1/mods/{mod_id}/files"
            if params:
                url = f"{url}?{urllib.parse.urlencode(params)}"
            payload = _request_json(url, headers=_curseforge_headers())
            data = payload.get("data", []) if isinstance(payload, dict) else []
            for item in data:
                channel = _curseforge_release_channel(item.get("releaseType"))
                if not _matches_release_channel(channel, release_channel):
                    continue
                version_id = str(item.get("id") or "")
                if version_id in seen_ids:
                    continue
                seen_ids.add(version_id)
                versions.append(
                    {
                        "id": item.get("id"),
                        "name": item.get("displayName") or item.get("fileName"),
                        "version_number": item.get("displayName") or item.get("fileName"),
                        "date": item.get("fileDate"),
                        "release_channel": channel,
                        "mc_versions": [str(v) for v in item.get("gameVersions") or []],
                        "server_pack_file_id": item.get("serverPackFileId"),
                        "is_server_pack": bool(item.get("isServerPack")),
                    }
                )
    versions.sort(key=lambda item: str(item.get("date") or ""), reverse=True)
    return versions


def install_curseforge(
    db: Session,
    server: Server,
    mod_id: int,
    file_id: int,
    content_type: str,
    user_id: int | None,
    resolve_dependencies: bool = True,
    enforce_compatibility: bool = True,
    keep_existing_dependency_version: bool = False,
    client_filter_fallback: bool = False,
    dependency_resolution_optional: bool = False,
    _processing: set[tuple[str, str]] | None = None,
    _dependency_depth: int = 0,
    _is_dependency: bool = False,
    _auto_installed: list[InstalledContent] | None = None,
) -> InstalledContent:
    try:
        normalized_mod_id = int(mod_id)
        normalized_file_id = int(file_id)
    except (TypeError, ValueError):
        raise ValueError("mod_id und file_id müssen numerisch sein.")
    if normalized_mod_id <= 0 or normalized_file_id <= 0:
        raise ValueError("mod_id und file_id müssen > 0 sein.")
    if _dependency_depth > _MAX_DEPENDENCY_DEPTH:
        raise ValueError("Abhängigkeitskette zu tief. Bitte manuell prüfen.")

    processing = _processing if _processing is not None else set()
    stack_key = ("curseforge", str(normalized_mod_id))
    if stack_key in processing:
        existing_entry = _find_installed_entry(
            db,
            server,
            provider_name="curseforge",
            project_id=str(normalized_mod_id),
            content_type=content_type,
        )
        if existing_entry is not None:
            return existing_entry
        raise ValueError(f"Abhängigkeitszyklus erkannt (CurseForge: {normalized_mod_id}).")

    processing.add(stack_key)
    try:
        mod_payload = _request_json(
            f"{CURSEFORGE_BASE}/v1/mods/{normalized_mod_id}",
            headers=_curseforge_headers(),
        )
        mod_data = mod_payload.get("data", {}) if isinstance(mod_payload, dict) else {}
        project_class_id = int(mod_data.get("classId") or 0) if isinstance(mod_data, dict) else 0
        if content_type == "mod" and project_class_id != _CURSEFORGE_CLASS_IDS["mod"]:
            raise ValueError(
                f"Nicht serverrelevanter CurseForge-Inhalt (classId={project_class_id})."
            )
        if (
            client_filter_fallback
            and content_type == "mod"
            and isinstance(mod_data, dict)
            and _is_known_client_only_curseforge_mod(mod_data)
        ):
            raise ValueError("Client-only CurseForge-Inhalt (bekanntes Client-Mod).")

        try:
            file_payload = _request_json(
                f"{CURSEFORGE_BASE}/v1/mods/{normalized_mod_id}/files/{normalized_file_id}",
                headers=_curseforge_headers(),
            )
        except ValueError as exc:
            if "HTTP 404" not in str(exc):
                raise
            raise CurseforgeNichtLadbar(
                "CurseForge hat diese Datei nicht mehr.",
                _gesuchte_datei(normalized_mod_id, normalized_file_id, content_type, mod_data),
            ) from exc
        data = file_payload.get("data", {})
        if not isinstance(data, dict):
            raise ValueError("Ungültige CurseForge Dateidaten.")

        if content_type == "mod" and resolve_dependencies:
            dependencies = _curseforge_required_dependencies(data)
            expected_loader = _expected_server_loader(server, content_type)
            expected_mc_version = _expected_server_mc_version(server)
            for dependency in dependencies:
                dep_mod_id_raw = dependency.get("mod_id")
                dep_file_id_raw = dependency.get("file_id")
                try:
                    dep_mod_id = int(dep_mod_id_raw or 0)
                except (TypeError, ValueError):
                    continue
                dep_file_id: int | None
                try:
                    dep_file_id = int(dep_file_id_raw) if dep_file_id_raw is not None else None
                except (TypeError, ValueError):
                    dep_file_id = None
                if dep_mod_id <= 0:
                    continue
                if dep_file_id is not None and dep_file_id <= 0:
                    dep_file_id = None

                existing_dep = _find_installed_entry(
                    db,
                    server,
                    provider_name="curseforge",
                    project_id=str(dep_mod_id),
                    content_type=content_type,
                )
                if existing_dep is not None and keep_existing_dependency_version:
                    continue
                if existing_dep is not None and (
                    dep_file_id is None or str(existing_dep.external_version_id) == str(dep_file_id)
                ):
                    continue

                try:
                    if dep_file_id is None:
                        dep_versions = list_curseforge_versions(
                            dep_mod_id,
                            expected_mc_version,
                            expected_loader,
                            content_type,
                            release_channel="all",
                        )
                        if not dep_versions:
                            raise ValueError(
                                f"Abhängigkeit konnte nicht aufgelöst werden (CurseForge: {dep_mod_id})."
                            )
                        try:
                            dep_file_id = int(dep_versions[0].get("id") or 0)
                        except (TypeError, ValueError):
                            dep_file_id = 0
                        if dep_file_id <= 0:
                            raise ValueError(
                                f"Abhängigkeit ohne installierbare Version (CurseForge: {dep_mod_id})."
                            )

                    install_curseforge(
                        db,
                        server,
                        dep_mod_id,
                        dep_file_id,
                        content_type,
                        user_id,
                        resolve_dependencies=True,
                        enforce_compatibility=enforce_compatibility,
                        keep_existing_dependency_version=keep_existing_dependency_version,
                        client_filter_fallback=client_filter_fallback,
                        dependency_resolution_optional=dependency_resolution_optional,
                        _processing=processing,
                        _dependency_depth=_dependency_depth + 1,
                        _is_dependency=True,
                        _auto_installed=_auto_installed,
                    )
                except Exception:
                    if not dependency_resolution_optional:
                        raise
                    # Modpack-Kontext: Abhaengigkeiten sind bereits als eigene
                    # Manifest-Eintraege gepinnt oder via JarJar im Parent-Jar
                    # eingebettet. Eine nicht standalone aufloesbare/installier-
                    # bare Dependency darf den Pflicht-Mod nicht scheitern lassen.
                    continue

        raw_game_versions = [
            str(entry).strip()
            for entry in (data.get("gameVersions") or [])
            if str(entry).strip()
        ]
        game_version_tokens = {entry.lower() for entry in raw_game_versions}
        if (
            content_type == "mod"
            and "client" in game_version_tokens
            and "server" not in game_version_tokens
        ):
            raise ValueError("Client-only CurseForge-Inhalt (nur Client-Distribution).")
        available_loaders = {
            normalized
            for normalized in (
                _normalize_loader(entry) for entry in raw_game_versions
            )
            if normalized in {"forge", "neoforge", "fabric", "quilt", "paper", "spigot", "bukkit"}
        }
        available_mc_versions = {
            entry
            for entry in raw_game_versions
            if re.match(r"^\d+\.\d+(\.\d+)?([a-zA-Z0-9._-]*)?$", entry)
        }
        if enforce_compatibility:
            _raise_if_incompatible_with_server(
                server,
                content_type,
                provider_name="CurseForge",
                available_loaders=available_loaders,
                available_mc_versions=available_mc_versions,
            )

        download_url = data.get("downloadUrl")
        file_name = _safe_file_name(str(data.get("fileName") or ""))
        if not download_url:
            try:
                url_payload = _request_json(
                    f"{CURSEFORGE_BASE}/v1/mods/{normalized_mod_id}/files/{normalized_file_id}/download-url",
                    headers=_curseforge_headers(),
                )
                download_url = (url_payload.get("data") or {}).get("url")
            except ValueError as exc:
                gesucht = _gesuchte_datei(normalized_mod_id, normalized_file_id, content_type,
                                          mod_data, data)
                if "HTTP 403" in str(exc):
                    if isinstance(mod_data, dict) and mod_data.get("allowModDistribution") is False:
                        raise CurseforgeNichtLadbar(
                            "Download per CurseForge API für dieses Projekt nicht erlaubt "
                            "(allowModDistribution=false).", gesucht
                        ) from exc
                    raise CurseforgeNichtLadbar(
                        "Download-URL von CurseForge ist nicht per API verfügbar (HTTP 403).",
                        gesucht
                    ) from exc
                if "HTTP 404" in str(exc):
                    raise CurseforgeNichtLadbar("Download-URL fehlt.", gesucht) from exc
                raise
        if not download_url or not file_name:
            raise CurseforgeNichtLadbar(
                "Download-URL fehlt.",
                _gesuchte_datei(normalized_mod_id, normalized_file_id, content_type, mod_data, data))

        _remove_existing_project_entries(
            db,
            server,
            provider_name="curseforge",
            project_id=str(normalized_mod_id),
            content_type=content_type,
        )

        target = _content_file_path(server, content_type, file_name)
        try:
            _download_file(download_url, target, headers=_curseforge_headers())
        except Exception as exc:
            raise CurseforgeNichtLadbar(
                f"Download fehlgeschlagen: {exc}",
                _gesuchte_datei(normalized_mod_id, normalized_file_id, content_type, mod_data,
                                data)) from exc

        entry = InstalledContent(
            server_id=server.id,
            provider_name="curseforge",
            content_type=content_type,
            external_project_id=str(normalized_mod_id),
            external_version_id=str(normalized_file_id),
            name=mod_data.get("name") or str(normalized_mod_id),
            version_label=data.get("displayName") or data.get("fileName"),
            file_name=file_name,
            installed_by_user_id=user_id,
        )
        db.add(entry)
        db.commit()
        db.refresh(entry)

        audit_service.log_action(
            db,
            action="content.install",
            user_id=user_id,
            server_id=server.id,
            details=(
                f"provider=curseforge project={normalized_mod_id} file={normalized_file_id} "
                f"dependency={int(_is_dependency)}"
            ),
        )
        if _is_dependency and _auto_installed is not None:
            _auto_installed.append(entry)
        return entry
    finally:
        processing.discard(stack_key)


def install_bukkit(
    db: Session,
    server: Server,
    resource_id: int,
    version_id: int,
    content_type: str,
    user_id: int | None,
) -> InstalledContent:
    normalized_content_type = (content_type or "mod").strip().lower()
    if normalized_content_type != "plugin":
        raise ValueError("Bukkit-Provider unterstützt nur Plugins.")

    try:
        normalized_resource_id = int(resource_id)
        normalized_version_id = int(version_id)
    except (TypeError, ValueError):
        raise ValueError("resource_id und version_id müssen numerisch sein.")
    if normalized_resource_id <= 0 or normalized_version_id <= 0:
        raise ValueError("resource_id und version_id müssen > 0 sein.")

    resource_payload = _request_json(
        f"{SPIGET_BASE}/resources/{normalized_resource_id}",
        headers=_spiget_headers(),
    )
    if not isinstance(resource_payload, dict):
        raise ValueError("Ungültige Bukkit Ressourcendaten.")
    if bool(resource_payload.get("premium")):
        raise ValueError("Premium-Plugins werden über Bukkit nicht unterstützt.")
    if bool(resource_payload.get("external")):
        raise ValueError("Extern gehostete Bukkit-Plugins werden nicht unterstützt.")

    tested_versions = {
        str(version).strip()
        for version in (resource_payload.get("testedVersions") or [])
        if str(version).strip()
    }
    _raise_if_incompatible_with_server(
        server,
        normalized_content_type,
        provider_name="Bukkit",
        available_loaders={"paper", "spigot", "bukkit"},
        available_mc_versions=tested_versions,
    )

    version_payload = _request_json(
        f"{SPIGET_BASE}/resources/{normalized_resource_id}/versions/{normalized_version_id}",
        headers=_spiget_headers(),
    )
    if not isinstance(version_payload, dict):
        raise ValueError("Ungültige Bukkit Versionsdaten.")

    download_url = f"{SPIGET_BASE}/resources/{normalized_resource_id}/versions/{normalized_version_id}/download"
    resource_name = str(resource_payload.get("name") or normalized_resource_id).strip()
    version_name = str(version_payload.get("name") or normalized_version_id).strip()
    suggested_name = f"{resource_name}-{version_name}.jar"
    file_name = _safe_file_name(suggested_name)
    if not file_name.lower().endswith(".jar"):
        file_name = f"{file_name}.jar"

    _remove_existing_project_entries(
        db,
        server,
        provider_name="bukkit",
        project_id=str(normalized_resource_id),
        content_type=normalized_content_type,
    )

    target = _content_file_path(server, normalized_content_type, file_name)
    try:
        _download_file(download_url, target, headers=_spiget_headers())
    except Exception as exc:
        raise ValueError(f"Download fehlgeschlagen: {exc}") from exc

    entry = InstalledContent(
        server_id=server.id,
        provider_name="bukkit",
        content_type=normalized_content_type,
        external_project_id=str(normalized_resource_id),
        external_version_id=str(normalized_version_id),
        name=resource_name or str(normalized_resource_id),
        version_label=version_name or str(normalized_version_id),
        file_name=file_name,
        installed_by_user_id=user_id,
    )
    db.add(entry)
    db.commit()
    db.refresh(entry)

    audit_service.log_action(
        db,
        action="content.install",
        user_id=user_id,
        server_id=server.id,
        details=(
            f"provider=bukkit project={normalized_resource_id} "
            f"version={normalized_version_id}"
        ),
    )
    return entry


# --------------------------------------------------------------------------- #
# Zuordnung manuell hinzugefuegter Dateien zu einem Upstream-Projekt
# (Modrinth-Hash-Lookup + CurseForge-Fingerprint), damit local-Eintraege
# Versionen laden und aktualisiert werden koennen.
# --------------------------------------------------------------------------- #
_ADOPT_MAX_PER_PASS = 80          # Obergrenze je Auto-Durchlauf (Seitenladung bleibt beschraenkt)
_CF_WHITESPACE_BYTES = bytes((9, 10, 13, 32))    # Tab, LF, CR, Space
_MURMUR2_M = 0x5BD1E995
_MURMUR2_R = 24
# Datapack pack.mcmeta pack_format -> ungefaehre MC-Version (rein informatives Badge).
_PACK_FORMAT_MC = {
    4: "1.13", 5: "1.14", 6: "1.16.1", 7: "1.17", 8: "1.18", 9: "1.18.2",
    10: "1.19", 12: "1.19.4", 15: "1.20.1", 18: "1.20.2", 26: "1.20.5",
    41: "1.21", 48: "1.21.2", 57: "1.21.4", 61: "1.21.5", 71: "1.21.9",
}


def _pack_mcmeta_badge(pack: dict) -> str:
    """Aus dem ``pack``-Block einer pack.mcmeta eine lesbare Versionsangabe bauen.

    Es gibt ZWEI Schemata, und wer nur das alte kennt, liest bei modernen Packs gar
    nichts und laesst einen veralteten Wert stehen:
    - bis MC 1.21.x: ``pack_format`` (eine Zahl), optional ``supported_formats``
      mit ``min_inclusive``/``max_inclusive``.
    - ab MC 26.x:    ``min_format`` / ``max_format`` - KEIN ``pack_format`` mehr.
      ``max_format`` kann dabei eine Liste sein ([107, 1] = Format 107, Unterversion 1).

    Die Formatnummern ab 26.x (101+) stehen bewusst NICHT in _PACK_FORMAT_MC: eine
    erfundene Zuordnung waere schlechter als die ehrliche Angabe "Pack-Format 101".
    """
    def _zahl(wert) -> int | None:
        if isinstance(wert, list) and wert:
            wert = wert[0]
        try:
            return int(wert)
        except (TypeError, ValueError):
            return None

    unten = _zahl(pack.get("pack_format"))
    if unten is None:
        unten = _zahl(pack.get("min_format"))
    unterstuetzt = pack.get("supported_formats")
    oben = _zahl(pack.get("max_format"))
    if oben is None and isinstance(unterstuetzt, dict):
        oben = _zahl(unterstuetzt.get("max_inclusive"))
    if unten is None and isinstance(unterstuetzt, dict):
        unten = _zahl(unterstuetzt.get("min_inclusive"))
    if unten is None:
        return ""

    bekannt = _PACK_FORMAT_MC.get(unten)
    if bekannt:
        return bekannt
    if oben is not None and oben != unten:
        return f"Pack-Format {unten}-{oben}"
    return f"Pack-Format {unten}"


def _file_sha1(path: Path) -> str:
    """SHA1 einer Datei (64 KB-Bloecke). Nur SHA1 - Modrinth-Hash-Lookup nutzt SHA1, und die
    Datei wird auf einer NAS-Freigabe gelesen, also nicht unnoetig ein zweites Mal durchhashen."""
    digest = hashlib.sha1()
    with Path(path).open("rb") as fh:
        for chunk in iter(lambda: fh.read(65536), b""):
            digest.update(chunk)
    return digest.hexdigest()


def _murmur2(data: bytes, seed: int = 1) -> int:
    """MurmurHash2 (32-bit, little-endian) - die von CurseForge fuer Fingerprints genutzte Variante."""
    length = len(data)
    h = (seed ^ length) & 0xFFFFFFFF
    i = 0
    while length >= 4:
        k = data[i] | (data[i + 1] << 8) | (data[i + 2] << 16) | (data[i + 3] << 24)
        k = (k * _MURMUR2_M) & 0xFFFFFFFF
        k ^= k >> _MURMUR2_R
        k = (k * _MURMUR2_M) & 0xFFFFFFFF
        h = (h * _MURMUR2_M) & 0xFFFFFFFF
        h ^= k
        i += 4
        length -= 4
    if length == 3:
        h ^= data[i + 2] << 16
    if length >= 2:
        h ^= data[i + 1] << 8
    if length >= 1:
        h ^= data[i]
        h = (h * _MURMUR2_M) & 0xFFFFFFFF
    h ^= h >> 13
    h = (h * _MURMUR2_M) & 0xFFFFFFFF
    h ^= h >> 15
    return h & 0xFFFFFFFF


def _curseforge_fingerprint(path: Path) -> int:
    """CurseForges Datei-Fingerprint: murmur2(seed=1) ueber die Bytes OHNE Whitespace (Tab/LF/CR/Space)."""
    raw = Path(path).read_bytes()
    normalized = raw.translate(None, _CF_WHITESPACE_BYTES)
    return _murmur2(normalized, 1)


def _parse_plugin_yml(text: str) -> dict:
    """Bukkit plugin.yml: nur die nicht-eingerueckten Skalare name/version/api-version.
    Bewusst ohne YAML-Abhaengigkeit (PyYAML ist nicht in requirements)."""
    out: dict = {}
    for raw_line in text.splitlines():
        if not raw_line or raw_line[0] in (" ", "\t", "#"):
            continue                          # nur Top-Level-Keys, keine verschachtelten
        if ":" not in raw_line:
            continue
        key, _, val = raw_line.partition(":")
        key = key.strip().lower()
        val = val.strip().strip('"').strip("'")
        if not val:
            continue
        if key == "name":
            out["name"] = val
        elif key == "version":
            out["version"] = val
        elif key == "api-version":
            out["mc_version"] = val
    return out


def _mc_range_hint(dep) -> str | None:
    if isinstance(dep, list):
        dep = " ".join(str(x) for x in dep)
    match = re.search(r"1\.\d{1,2}(?:\.\d{1,2})?", str(dep or ""))
    return match.group(0) if match else None


def _merge_mods_toml(text: str, meta: dict) -> None:
    modid = re.search(r'modId\s*=\s*["\']([A-Za-z0-9_\-]+)["\']', text)
    if modid:
        meta.setdefault("modid", modid.group(1))
        meta.setdefault("name", modid.group(1))
    ver = re.search(r'version\s*=\s*["\']([^"\']+)["\']', text)
    if ver and "${" not in ver.group(1):     # ${file.jarVersion} ist ein Build-Platzhalter
        meta.setdefault("version", ver.group(1))


def _read_artifact_metadata(path: Path) -> dict:
    """Best-effort: oeffnet .jar/.zip und liest Identitaets-Metadaten (name/version/mc_version).
    Wirft NIE - eine kaputte/fremde Datei liefert einfach {}."""
    import zipfile

    meta: dict = {}
    try:
        with zipfile.ZipFile(path) as zf:
            names = set(zf.namelist())
            if "plugin.yml" in names:
                try:
                    meta.update(_parse_plugin_yml(zf.read("plugin.yml").decode("utf-8", "ignore")))
                except Exception:
                    pass
            if "fabric.mod.json" in names:
                try:
                    data = json.loads(zf.read("fabric.mod.json").decode("utf-8", "ignore"))
                    meta.setdefault("name", data.get("name") or data.get("id"))
                    if data.get("version"):
                        meta.setdefault("version", str(data["version"]))
                    dep = (data.get("depends") or {}).get("minecraft")
                    if dep and _mc_range_hint(dep):
                        meta.setdefault("mc_version", _mc_range_hint(dep))
                except Exception:
                    pass
            if "quilt.mod.json" in names:
                try:
                    data = json.loads(zf.read("quilt.mod.json").decode("utf-8", "ignore"))
                    loader = data.get("quilt_loader") or {}
                    meta.setdefault("name", (data.get("metadata") or {}).get("name") or loader.get("id"))
                    if loader.get("version"):
                        meta.setdefault("version", str(loader["version"]))
                except Exception:
                    pass
            for toml_name in ("META-INF/neoforge.mods.toml", "META-INF/mods.toml"):
                if toml_name in names:
                    try:
                        _merge_mods_toml(zf.read(toml_name).decode("utf-8", "ignore"), meta)
                    except Exception:
                        pass
                    break
            if "pack.mcmeta" in names:
                try:
                    data = json.loads(zf.read("pack.mcmeta").decode("utf-8-sig", "ignore"))
                    badge = _pack_mcmeta_badge((data.get("pack") or {}))
                    if badge:
                        meta.setdefault("mc_version", badge)
                except Exception:
                    pass
    except Exception:
        return meta
    return meta


def find_modrinth_versions_by_hashes(sha1_hashes, algorithm: str = "sha1") -> dict:
    """Bulk-Lookup Modrinth POST /version_files: gibt {hash(kleingeschrieben): versionObj}
    fuer die gefundenen Hashes zurueck (fehlende Hashes fehlen im Ergebnis)."""
    hashes = sorted({(h or "").lower() for h in sha1_hashes if h})
    if not hashes:
        return {}
    result = _request_json_post(
        f"{MODRINTH_BASE}/version_files",
        {"hashes": hashes, "algorithm": algorithm},
        _modrinth_headers(),
        timeout=15,        # laeuft beim Seitenaufruf -> Ladezeit begrenzen
    )
    return result if isinstance(result, dict) else {}


def find_curseforge_fingerprint_matches(fingerprints):
    """Bulk CurseForge POST /v1/fingerprints -> {fingerprint(int): fileObj} exakter Treffer.

    Rueckgabe ``None``, wenn der Lookup mangels API-Key/deaktiviert NICHT laufen konnte
    (damit der Aufrufer solche Dateien nicht faelschlich als 'unmatched' markiert)."""
    fps = sorted({int(f) for f in fingerprints if f})
    if not fps:
        return {}
    try:
        headers = _curseforge_headers()
    except ValueError:
        return None
    data = _request_json_post(
        f"{CURSEFORGE_BASE}/v1/fingerprints",
        {"fingerprints": fps},
        headers,
        timeout=15,        # laeuft beim Seitenaufruf -> Ladezeit begrenzen
    )
    exact = (((data or {}).get("data") or {}).get("exactMatches")) or []
    out: dict = {}
    for match in exact:
        file_obj = match.get("file") or {}
        fingerprint = file_obj.get("fileFingerprint")
        if fingerprint is not None and file_obj.get("modId") and file_obj.get("id"):
            out[int(fingerprint)] = file_obj
    return out


def _curseforge_mod_name(mod_id, headers: dict) -> str | None:
    try:
        data = _request_json(f"{CURSEFORGE_BASE}/v1/mods/{int(mod_id)}", headers)
        return ((data or {}).get("data") or {}).get("name")
    except Exception:
        return None


def _apply_adoption(entry: InstalledContent, *, provider_name: str, project_id, version_id,
                    name=None, version_label=None) -> None:
    """local-Zeile IN-PLACE zu einer echten Provider-Zeile umschreiben (behaelt file_name/content_type).
    Ab hier greifen Versionsliste, 'Version anwenden' und 'Alle aktualisieren' ohne Sonderweg."""
    entry.provider_name = provider_name
    entry.external_project_id = _truncate_with_hash(str(project_id), 128)
    entry.external_version_id = _truncate_with_hash(str(version_id), 128)
    if name:
        entry.name = _truncate_with_hash(str(name), 256)
    if version_label:
        entry.version_label = _truncate_with_hash(str(version_label), 128)
    entry.local_adopt_state = None


def auto_adopt_local_content(db: Session, server: Server, user_id: int | None, *,
                             content_id: int | None = None, recheck: bool = False) -> dict:
    """Ordnet provider_name='local'-Zeilen ihrem Upstream-Projekt zu:
    Modrinth-Hash (SHA1, exakt, ohne API-Key) und - falls kein Treffer - CurseForge-Fingerprint.
    Die Zeile wird in-place umgeschrieben, damit danach alles Weitere ohne Aenderung funktioniert.

    Idempotent: im Normalfall werden nur noch nicht versuchte Zeilen (local_adopt_state IS NULL)
    bearbeitet und pro Datei Hash/Metadaten einmal persistiert; ``recheck``/``content_id`` erzwingen
    einen erneuten Versuch. Best-effort: Ist ein Provider-Lookup wegen Netzwerk-/Key-Problemen gar
    nicht gelaufen, wird NICHTS als 'unmatched' markiert (naechster Aufruf versucht es erneut)."""
    _sync_local_content_entries(db, server)   # sicherstellen, dass local-Zeilen ueberhaupt existieren

    stmt = select(InstalledContent).where(
        InstalledContent.server_id == server.id,
        InstalledContent.provider_name == "local",
    )
    rows = list(db.scalars(stmt))
    if content_id is not None:
        rows = [r for r in rows if r.id == content_id]
    elif not recheck:
        rows = [r for r in rows if r.local_adopt_state is None][:_ADOPT_MAX_PER_PASS]

    # Metadaten anreichern + SHA1 berechnen. Bereits gespeicherter file_sha1 wird
    # wiederverwendet (kein erneutes Vollstaendig-Lesen der Datei ueber die NAS-Freigabe);
    # nur beim ersten Mal oder bei ``recheck`` (Datei koennte ausgetauscht sein) neu hashen.
    candidates: list[tuple[InstalledContent, Path, str]] = []
    for entry in rows:
        try:
            path = _content_file_path(server, entry.content_type, entry.file_name)
        except ValueError:
            continue
        if not path.exists() or not path.is_file():
            continue
        if recheck or not entry.file_sha1:
            meta = _read_artifact_metadata(path)
            if meta.get("name") and (entry.name or "").strip() in ("", Path(entry.file_name).stem):
                entry.name = _truncate_with_hash(str(meta["name"]), 256)
            if meta.get("mc_version"):
                entry.declared_mc_version = _truncate_with_hash(str(meta["mc_version"]), 64)
            if meta.get("version") and not entry.version_label:
                entry.version_label = _truncate_with_hash(str(meta["version"]), 128)
            try:
                entry.file_sha1 = _file_sha1(path)
            except OSError:
                continue
        candidates.append((entry, path, entry.file_sha1))

    adopted = 0
    warnings: list[str] = []

    # (1) Modrinth: ein Bulk-Lookup ueber alle SHA1. modrinth_available unterscheidet
    # "Provider aus" (permanent) von einem transienten Netzwerkfehler (modrinth_failed).
    modrinth_available = is_provider_enabled_runtime("modrinth")
    modrinth_ran = False
    modrinth_failed = False
    modrinth_map: dict = {}
    if candidates and modrinth_available:
        try:
            modrinth_map = find_modrinth_versions_by_hashes([c[2] for c in candidates], "sha1")
            modrinth_ran = True
        except ValueError as exc:
            modrinth_failed = True
            warnings.append(f"Modrinth-Zuordnung nicht möglich: {exc}")

    # Anzeigename kommt aus den bereits gelesenen Datei-Metadaten (plugin.yml/mods.toml) -
    # der ist meist praeziser als der Modrinth-Projekttitel und spart einen Netzwerk-Request
    # pro Treffer. name=None -> vorhandenen entry.name (Metadaten- oder Dateiname) behalten.
    remaining: list[tuple[InstalledContent, Path, str]] = []
    for entry, path, sha1 in candidates:
        payload = modrinth_map.get(sha1) or modrinth_map.get((sha1 or "").lower())
        if isinstance(payload, dict) and payload.get("project_id") and payload.get("id"):
            _apply_adoption(
                entry,
                provider_name="modrinth",
                project_id=payload["project_id"],
                version_id=payload["id"],
                name=None,
                version_label=payload.get("version_number"),
            )
            adopted += 1
        else:
            remaining.append((entry, path, sha1))

    # (2) CurseForge-Fingerprint fuer die uebrigen Dateien - NUR wenn ein API-Key vorhanden ist.
    # Die Verfuegbarkeit wird ZUERST geprueft, damit ohne Key gar nicht erst jede Datei fuer den
    # Fingerprint komplett gelesen wird (Default-Fall: kein CF-Key).
    cf_headers = None
    cf_available = False
    try:
        cf_headers = _curseforge_headers()
        cf_available = True
    except ValueError:
        cf_available = False

    cf_ran = False
    cf_failed = False
    if remaining and cf_available:
        fp_by_entry: dict[int, int] = {}
        for entry, path, _sha in remaining:
            try:
                fp_by_entry[entry.id] = _curseforge_fingerprint(path)
            except OSError:
                continue
        cf_map: dict = {}
        if fp_by_entry:
            try:
                result = find_curseforge_fingerprint_matches(fp_by_entry.values())
                if result is None:
                    cf_available = False          # Key doch nicht nutzbar -> permanent unverfuegbar
                else:
                    cf_map = result
                    cf_ran = True
            except ValueError as exc:
                cf_failed = True
                warnings.append(f"CurseForge-Zuordnung nicht möglich: {exc}")
        cf_name_cache: dict = {}
        still_remaining: list[tuple[InstalledContent, Path, str]] = []
        for entry, path, sha1 in remaining:
            file_obj = cf_map.get(fp_by_entry.get(entry.id))
            if isinstance(file_obj, dict):
                mod_id = file_obj.get("modId")
                if mod_id not in cf_name_cache:
                    cf_name_cache[mod_id] = _curseforge_mod_name(mod_id, cf_headers)
                _apply_adoption(
                    entry,
                    provider_name="curseforge",
                    project_id=mod_id,
                    version_id=file_obj.get("id"),
                    name=cf_name_cache.get(mod_id) or file_obj.get("displayName"),
                    version_label=file_obj.get("displayName") or file_obj.get("fileName"),
                )
                adopted += 1
            else:
                still_remaining.append((entry, path, sha1))
        remaining = still_remaining

    # (3) VanillaTweaks: uebrige Datapacks per Katalog-Namen zuordnen (VT ist nicht auf Modrinth/CF).
    vt_datapacks = [t for t in remaining if (t[0].content_type or "").strip().lower() == "datapack"]
    vt_ran = False
    vt_failed = False
    if vt_datapacks:
        from app.services import vanillatweaks_service as _vt
        matched_ids: set = set()

        # (3a) Kombinierte Crafting-Tweaks-Datapacks OFFLINE per Manifest 'Selected Packs.txt'
        # erkennen - kein Katalog/Netzwerk noetig (Crafting Tweaks sind EIN Datapack, kein Einzel-Pack).
        for entry, path, _sha1 in vt_datapacks:
            try:
                manifest = _vt.read_selected_packs(path)
            except Exception:  # noqa: BLE001
                manifest = None
            if manifest and manifest.get("kind") == "craftingtweaks":
                ver = manifest.get("version") or _vt.map_vt_version(server.mc_version)
                _apply_adoption(
                    entry, provider_name="vanillatweaks", project_id="vt:craftingtweaks",
                    version_id=ver, name="VanillaTweaks Crafting Tweaks", version_label=ver,
                )
                adopted += 1
                matched_ids.add(entry.id)

        # (3b) Einzel-Datapacks per Katalog-Namensabgleich (braucht das VT-Verzeichnis).
        rest = [t for t in vt_datapacks if t[0].id not in matched_ids]
        if not rest:
            vt_ran = True   # nur kombinierte CT-Packs -> offline definitiv erledigt
        else:
            try:
                vt_lookup = _vt.build_datapack_lookup(_vt.resolve_vt_version(server.mc_version))
                vt_ran = True
            except Exception as exc:  # noqa: BLE001
                vt_lookup = {}
                vt_failed = True
                warnings.append(f"VanillaTweaks-Zuordnung nicht möglich: {exc}")
            if vt_ran:
                for entry, _path, _sha1 in rest:
                    info = vt_lookup.get(_normalized_lookup_key(_vt._pack_name_from_file(entry.file_name)))
                    if info:
                        installed_ver = _vt._pack_version_from_file(entry.file_name) or info["version"]
                        _apply_adoption(
                            entry, provider_name="vanillatweaks", project_id=f"vt:{info['pack_type']}",
                            version_id=installed_ver, name=info["display"], version_label=installed_ver,
                        )
                        adopted += 1
                        matched_ids.add(entry.id)

        if matched_ids:
            remaining = [t for t in remaining if t[0].id not in matched_ids]

    # (4) Uebrige als 'unmatched' markieren - aber NUR, wenn die zustaendigen Provider zu einem
    # definitiven Ergebnis kamen (gelaufen ODER dauerhaft unverfuegbar) und KEIN Lookup transient
    # scheiterte. So blockiert ein einmaliger Netzwerk-/Rate-Limit-Fehler nicht die spaetere Zuordnung.
    modrinth_definitive = modrinth_ran or not modrinth_available
    cf_definitive = cf_ran or not cf_available
    base_definitive = modrinth_definitive and cf_definitive and not modrinth_failed and not cf_failed
    for entry, _path, _sha1 in remaining:
        if (entry.content_type or "").strip().lower() == "datapack":
            # Datapacks zusaetzlich erst nach einem definitiven VT-Lauf endgueltig abschreiben.
            if base_definitive and vt_ran and not vt_failed:
                entry.local_adopt_state = "unmatched"
        elif base_definitive:
            entry.local_adopt_state = "unmatched"

    db.commit()

    if adopted and user_id is not None:
        try:
            audit_service.log_action(
                db, action="content.adopt", user_id=user_id, server_id=server.id,
                details=f"{adopted} Inhalt(e) einem Projekt zugeordnet",
            )
        except Exception:
            pass

    return {"adopted": adopted, "checked": len(candidates), "warnings": warnings}


def list_installed_content(db: Session, server: Server, *,
                           skip_sync: bool = False) -> list[InstalledContent]:
    # skip_sync vermeidet einen doppelten Ordner-Scan, wenn der Aufrufer (z.B. der Content-Seiten-
    # GET nach auto_adopt_local_content) gerade eben schon synchronisiert hat.
    if not skip_sync:
        _sync_local_content_entries(db, server)

    stmt = select(InstalledContent).where(InstalledContent.server_id == server.id)
    entries = list(db.scalars(stmt))
    valid_entries: list[InstalledContent] = []
    removed_any = False

    # Selbstheilung fuer Altbestaende:
    # Wenn ein Datei-Eintrag nicht mehr physisch existiert, wird der DB-Eintrag entfernt.
    for entry in entries:
        if (entry.content_type or "").strip().lower() == "resourcepack":
            # Resource Packs liegen nicht als Datei vor (server.properties).
            valid_entries.append(entry)
            continue
        file_path = _content_file_path(server, entry.content_type, entry.file_name)
        if file_path.exists():
            valid_entries.append(entry)
            continue
        db.delete(entry)
        removed_any = True

    if removed_any:
        db.commit()

    return valid_entries


def _download_sha1(url: str, headers: dict[str, str] | None = None) -> str:
    import os
    import tempfile

    fd, tmp_name = tempfile.mkstemp(suffix=".rp")
    os.close(fd)
    tmp = Path(tmp_name)
    try:
        _download_file(url, tmp, headers=headers)
        digest = hashlib.sha1()
        with tmp.open("rb") as fh:
            for chunk in iter(lambda: fh.read(65536), b""):
                digest.update(chunk)
        return digest.hexdigest()
    finally:
        try:
            tmp.unlink()
        except OSError:
            pass


def set_server_resource_pack(
    db: Session,
    server: Server,
    provider: str,
    project_id: str,
    version_id: str,
    user_id: int | None,
    *,
    require: bool = False,
) -> InstalledContent:
    """Ein Resource/Texture Pack als Server-Resource-Pack setzen.

    Resource Packs werden am Server nicht als Datei abgelegt, sondern ueber
    server.properties (`resource-pack` URL + `resource-pack-sha1`) gesetzt.
    Es gibt genau einen aktiven Server-Resource-Pack.
    """
    provider = (provider or "").strip().lower()
    url = ""
    sha1 = ""
    name = str(project_id)
    version_label = str(version_id)

    if provider == "modrinth":
        version_payload = _request_json(
            f"{MODRINTH_BASE}/version/{version_id}", headers=_modrinth_headers()
        )
        files = version_payload.get("files") or []
        primary = next(
            (f for f in files if isinstance(f, dict) and f.get("primary")),
            files[0] if files and isinstance(files[0], dict) else None,
        )
        if not isinstance(primary, dict):
            raise ValueError("Keine Datei für diese Version gefunden.")
        url = str(primary.get("url") or "")
        sha1 = str((primary.get("hashes") or {}).get("sha1") or "")
        version_label = str(
            version_payload.get("version_number")
            or version_payload.get("name")
            or version_id
        )
        try:
            proj = _request_json(
                f"{MODRINTH_BASE}/project/{project_id}", headers=_modrinth_headers()
            )
            name = str(proj.get("title") or project_id)
        except Exception:
            pass
    elif provider == "curseforge":
        file_payload = _request_json(
            f"{CURSEFORGE_BASE}/v1/mods/{int(project_id)}/files/{int(version_id)}",
            headers=_curseforge_headers(),
        )
        data = file_payload.get("data") or {}
        url = str(data.get("downloadUrl") or "")
        if not url:
            try:
                up = _request_json(
                    f"{CURSEFORGE_BASE}/v1/mods/{int(project_id)}/files/{int(version_id)}/download-url",
                    headers=_curseforge_headers(),
                )
            except ValueError as exc:
                if "HTTP 403" in str(exc):
                    raise ValueError(
                        "CurseForge erlaubt für dieses Resource Pack keinen Download "
                        "über die API (HTTP 403). Bitte ein Modrinth-Pack verwenden "
                        "oder die Resource-Pack-URL manuell in server.properties setzen."
                    ) from exc
                raise
            up_data = up.get("data")
            url = up_data if isinstance(up_data, str) else str((up_data or {}).get("url") or "")
        for entry_hash in (data.get("hashes") or []):
            if isinstance(entry_hash, dict) and int(entry_hash.get("algo") or 0) == 1:
                sha1 = str(entry_hash.get("value") or "")
        version_label = str(data.get("displayName") or data.get("fileName") or version_id)
        try:
            mod = _request_json(
                f"{CURSEFORGE_BASE}/v1/mods/{int(project_id)}", headers=_curseforge_headers()
            )
            name = str((mod.get("data") or {}).get("name") or project_id)
        except Exception:
            pass
    else:
        raise ValueError(
            "Resource Packs werden nur über Modrinth/CurseForge unterstützt."
        )

    if not url:
        raise ValueError("Download-URL für das Resource Pack nicht verfügbar.")
    if not sha1:
        headers = _curseforge_headers() if provider == "curseforge" else _modrinth_headers()
        sha1 = _download_sha1(url, headers=headers)

    return apply_server_resource_pack(
        db,
        server,
        url=url,
        sha1=sha1,
        provider=provider,
        project_id=str(project_id),
        version_id=str(version_id),
        name=name,
        version_label=version_label,
        user_id=user_id,
        require=require,
    )


def public_resource_pack_url(file_name: str) -> str | None:
    """Oeffentliche URL fuer ein selbst-gehostetes Resource Pack (oder None)."""
    from app.services.app_setting_service import get_public_base_url_runtime

    base = (get_public_base_url_runtime() or "").strip().rstrip("/")
    if not base:
        return None
    return f"{base}/resourcepacks/{file_name}"


def apply_server_resource_pack(
    db: Session,
    server: Server,
    *,
    url: str,
    sha1: str,
    provider: str,
    project_id: str,
    version_id: str,
    name: str,
    version_label: str,
    user_id: int | None,
    require: bool = False,
    file_name: str = "",
) -> InstalledContent:
    """server.properties setzen (resource-pack + sha1) und Eintrag fuehren.

    Es gibt genau einen aktiven Server-Resource-Pack.
    """
    from app.services import server_service

    for key, value in (
        ("resource-pack", url),
        ("resource-pack-sha1", sha1),
        ("require-resource-pack", "true" if require else "false"),
    ):
        server_service._upsert_server_property(server, key, value)

    db.execute(
        delete(InstalledContent).where(
            InstalledContent.server_id == server.id,
            InstalledContent.content_type == "resourcepack",
        )
    )
    entry = InstalledContent(
        server_id=server.id,
        provider_name=provider,
        content_type="resourcepack",
        external_project_id=str(project_id),
        external_version_id=str(version_id),
        name=name or "Resource Pack",
        version_label=version_label,
        # Den Dateinamen festhalten, wenn der Aufrufer selbst hostet: sonst ist die
        # Zuordnung Eintrag -> Datei nur noch aus der URL in server.properties zu
        # erraten, und die aendert sich mit der oeffentlichen Manager-Adresse.
        file_name=file_name or "",
        installed_by_user_id=user_id,
    )
    db.add(entry)
    db.commit()
    db.refresh(entry)
    audit_service.log_action(
        db,
        action="content.set_resource_pack",
        user_id=user_id,
        server_id=server.id,
        details=f"provider={provider} project={project_id} version={version_id}",
    )
    return entry


def delete_installed_content(db: Session, server: Server, content: InstalledContent, user_id: int | None) -> None:
    if (content.content_type or "").strip().lower() == "resourcepack":
        # Resource Pack: server.properties leeren statt Datei loeschen.
        from app.services import server_service

        for key in ("resource-pack", "resource-pack-sha1"):
            server_service._upsert_server_property(server, key, "")
        server_service._upsert_server_property(server, "require-resource-pack", "false")
    else:
        _delete_content_file(server, content.content_type, content.file_name)

    db.execute(delete(InstalledContent).where(InstalledContent.id == content.id))
    db.commit()

    audit_service.log_action(
        db,
        action="content.delete",
        user_id=user_id,
        server_id=server.id,
        details=f"provider={content.provider_name} id={content.external_project_id}",
    )


def bulk_update_installed_content(
    db: Session,
    server: Server,
    user_id: int | None,
    *,
    release_channel: str = "release",
    content_types: set[str] | None = None,
) -> tuple[list[str], list[str]]:
    """Installierte Mods/Plugins auf die neueste zum Server passende Version
    bringen.

    - Aktualisiert nur, was tatsaechlich neuer ist (skip, wenn schon aktuell).
    - Abhaengigkeiten werden bei Mods automatisch mitinstalliert.
    - Ein fehlschlagender Eintrag bricht die uebrigen nicht ab.
    - Manuell hochgeladene Inhalte (ohne Provider/Projekt-ID) werden mit Hinweis
      uebersprungen.

    Rueckgabe: (notes, warnings).
    """
    allowed_types = {
        t.strip().lower() for t in (content_types or {"mod", "plugin"})
    }
    expected_mc_version = _expected_server_mc_version(server)

    target_items = [
        item
        for item in list_installed_content(db, server)
        if (item.content_type or "").strip().lower() in allowed_types
    ]

    notes: list[str] = []
    warnings: list[str] = []
    for item in target_items:
        content_type = (item.content_type or "").strip().lower()
        provider = (item.provider_name or "").strip().lower()
        project_id = str(item.external_project_id or "").strip()
        current_version_id = str(item.external_version_id or "").strip()
        display_name = item.name or project_id or content_type
        expected_loader = _expected_server_loader(server, content_type)
        # Datapacks/Resource Packs sind loader-unabhaengig - fuer sie darf der fehlende Loader
        # kein Ausschlusskriterium sein (sonst wird JEDER Datapack faelschlich uebersprungen).
        loader_required = content_type in {"mod", "modpack", "plugin"}
        if not expected_mc_version or (loader_required and not expected_loader):
            missing = "MC-Version" if not expected_mc_version else "Loader"
            warnings.append(
                f"Übersprungen ({display_name}): {missing} unbekannt."
            )
            continue

        try:
            if provider == "vanillatweaks":
                # VanillaTweaks hat keine Versionsliste -> eigener Regenerate-Pfad.
                from app.services import vanillatweaks_service as _vt
                updated, note = _vt.update_installed_vt(db, server, item, user_id)
                if updated:
                    notes.append(note)
                elif note:
                    warnings.append(note)
                continue
            if provider == "modrinth":
                if not project_id:
                    warnings.append(
                        f"Übersprungen ({display_name}): Modrinth Projekt-ID fehlt."
                    )
                    continue
                versions = list_modrinth_versions(
                    project_id, expected_mc_version, expected_loader,
                    release_channel=release_channel,
                )
                if not versions and release_channel != "all":
                    versions = list_modrinth_versions(
                        project_id, expected_mc_version, expected_loader,
                        release_channel="all",
                    )
            elif provider == "curseforge":
                if not project_id.isdigit():
                    warnings.append(
                        f"Übersprungen ({display_name}): ungültige CurseForge Projekt-ID."
                    )
                    continue
                versions = list_curseforge_versions(
                    int(project_id), expected_mc_version, expected_loader,
                    content_type, release_channel=release_channel,
                )
                if not versions and release_channel != "all":
                    versions = list_curseforge_versions(
                        int(project_id), expected_mc_version, expected_loader,
                        content_type, release_channel="all",
                    )
            elif provider == "bukkit":
                if content_type != "plugin":
                    warnings.append(
                        f"Übersprungen ({display_name}): Bukkit unterstützt nur Plugins."
                    )
                    continue
                if not project_id.isdigit():
                    warnings.append(
                        f"Übersprungen ({display_name}): ungültige Bukkit Resource-ID."
                    )
                    continue
                versions = list_bukkit_versions(
                    int(project_id), expected_mc_version, expected_loader,
                    release_channel=release_channel,
                )
                if not versions and release_channel != "all":
                    versions = list_bukkit_versions(
                        int(project_id), expected_mc_version, expected_loader,
                        release_channel="all",
                    )
            else:
                warnings.append(
                    f"Übersprungen ({display_name}): Provider "
                    f"'{item.provider_name}' nicht unterstützt "
                    "(evtl. manuell hochgeladen)."
                )
                continue

            latest = versions[0] if versions else None
            latest_version_id = str((latest or {}).get("id") or "").strip()
            latest_label = str(
                (latest or {}).get("name")
                or (latest or {}).get("version_number")
                or latest_version_id
            ).strip() or latest_version_id
            if not latest_version_id or latest_version_id == current_version_id:
                continue

            if provider == "modrinth":
                updated = install_modrinth(
                    db, server, project_id, latest_version_id, content_type,
                    user_id,
                )
            elif provider == "curseforge":
                if not latest_version_id.isdigit():
                    warnings.append(
                        f"Übersprungen ({display_name}): ungültige CurseForge Datei-ID."
                    )
                    continue
                updated = install_curseforge(
                    db, server, int(project_id), int(latest_version_id),
                    content_type, user_id,
                    resolve_dependencies=(content_type == "mod"),
                    enforce_compatibility=True,
                )
            else:  # bukkit
                if not latest_version_id.isdigit():
                    warnings.append(
                        f"Übersprungen ({display_name}): ungültige Bukkit Versions-ID."
                    )
                    continue
                updated = install_bukkit(
                    db, server, int(project_id), int(latest_version_id),
                    content_type, user_id,
                )
            notes.append(f"Aktualisiert: {updated.name} -> {latest_label}.")
        except Exception as exc:
            warnings.append(f"Update fehlgeschlagen ({display_name}): {exc}")

    return notes, warnings


def auto_update_datapacks_for_server_version(
    db: Session, server: Server, user_id: int | None
) -> tuple[list[str], list[str]]:
    """Datapacks nach einem Versionswechsel nachziehen -> (Notizen, Warnungen).

    Warum ueberhaupt: auto_update_plugins_for_server_version filtert auf
    content_type == "plugin". Beim Sprung 1.21.11 -> 26.2 blieben dadurch alle 22
    VanillaTweaks-Packs auf ihrer alten Gruppe stehen. Ein 1.21-Pack deckt die
    Pack-Formate 48-94 ab, ein 26.x-Server verlangt 101+ - sie luden also einfach
    nicht mehr, und nichts hat davon berichtet.

    Betrifft nur Packs von VanillaTweaks: nur bei denen weiss der Manager, wie er
    sie fuer eine andere Minecraft-Version neu erzeugt. Fremde Datapacks bleiben
    unberuehrt, denn eine Neuerzeugung gibt es dort nicht.
    """
    from app.services import vanillatweaks_service as _vt

    notes: list[str] = []
    warnings: list[str] = []
    try:
        eintraege = [
            e for e in list_installed_content(db, server)
            if (e.content_type or "").strip().lower() in {"datapack", "resourcepack"}
            and (e.provider_name or "").strip().lower() == "vanillatweaks"
        ]
    except Exception as exc:  # noqa: BLE001 - ein Versionswechsel darf daran nicht scheitern
        return [], [f"Datapacks nicht prüfbar: {exc}"]
    if not eintraege:
        return [], []

    for eintrag in eintraege:
        try:
            geaendert, hinweis = _vt.update_installed_vt(db, server, eintrag, user_id)
        except Exception as exc:  # noqa: BLE001 - ein kaputtes Pack kippt nicht den Rest
            warnings.append(f"{eintrag.name or eintrag.file_name}: {exc}")
            continue
        if geaendert:
            art = (eintrag.content_type or "Datapack").strip().lower()
            notes.append(f"{art} aktualisiert: {eintrag.name or eintrag.file_name}")
        elif hinweis:
            warnings.append(hinweis)
    return notes, warnings


def auto_update_content_for_server_version(
    db: Session,
    server: Server,
    user_id: int | None,
    *,
    release_channel: str = "release",
    content_types: tuple[str, ...] = ("plugin", "mod"),
) -> tuple[list[str], list[str]]:
    """Installierte Inhalte auf die neue Minecraft-Version des Servers nachziehen.

    Frueher wurden nur Plugins nachgezogen - Mods blieben beim Versionswechsel auf
    dem alten Build stehen und luden danach nicht mehr.

    Der erwartete Loader haengt am INHALTSTYP, nicht am Server allein: ein
    Forge-Server erwartet fuer "mod" den Loader forge, fuer "plugin" gar keinen
    (er kann keine laden) - solche Eintraege werden uebersprungen.

    Datapacks und Resourcepacks sind hier bewusst NICHT dabei: sie sind
    loader-unabhaengig (_expected_server_loader liefert fuer sie None), und die
    Anbieter-Suche braucht einen Loader. Fuer sie gibt es
    auto_update_datapacks_for_server_version, das die VanillaTweaks-Packs fuer die
    neue Version NEU ERZEUGT - der einzige Weg, der dort ueberhaupt funktioniert.
    """
    expected_mc_version = _expected_server_mc_version(server)
    if not expected_mc_version:
        return [], []

    installed_items = list_installed_content(db, server)
    gewuenscht = {t.strip().lower() for t in content_types}
    # Auf einem Modpack-Server gehoeren die Mods DEM PACK. Sie einzeln beim Anbieter
    # nachzuziehen triebe den Server von seinem Manifest weg: andere Versionen als das
    # Pack vorsieht, fehlende Abhaengigkeiten - und das naechste Pack-Update
    # ueberschreibt ohnehin alles wieder. Der richtige Weg ist das Modpack-Update,
    # das der Manager getrennt anbietet.
    hinweis_modpack = ""
    if "mod" in gewuenscht:
        try:
            from app.services import modpack_service as _mp

            if _mp.get_server_modpack_state(db, server.id) is not None:
                gewuenscht.discard("mod")
                hinweis_modpack = (
                    "Mods nicht einzeln aktualisiert: Dieser Server hängt an einem "
                    "Modpack - dafür bitte das Modpack aktualisieren."
                )
        except Exception:  # noqa: BLE001 - im Zweifel NICHT einzeln anfassen
            gewuenscht.discard("mod")
    plugin_items = [item for item in installed_items
                    if (item.content_type or "").strip().lower() in gewuenscht]
    if not plugin_items:
        return ([hinweis_modpack] if hinweis_modpack else []), []

    notes: list[str] = []
    warnings: list[str] = []
    if hinweis_modpack:
        notes.append(hinweis_modpack)
    for item in plugin_items:
        provider = (item.provider_name or "").strip().lower()
        project_id = str(item.external_project_id or "").strip()
        current_version_id = str(item.external_version_id or "").strip()
        art = (item.content_type or "plugin").strip().lower()
        # Der Loader haengt am Inhaltstyp: "mod" auf Forge -> forge, "plugin" auf
        # Forge -> None (unmoeglich) -> Eintrag ueberspringen statt falsch suchen.
        expected_loader = _expected_server_loader(server, art)
        if not expected_loader:
            continue
        display_name = item.name or project_id or art
        try:
            if provider == "modrinth":
                if not project_id:
                    warnings.append(f"{art} übersprungen ({display_name}): Modrinth Projekt-ID fehlt.")
                    continue
                versions = list_modrinth_versions(
                    project_id,
                    expected_mc_version,
                    expected_loader,
                    release_channel=release_channel,
                )
                if not versions and release_channel != "all":
                    versions = list_modrinth_versions(
                        project_id,
                        expected_mc_version,
                        expected_loader,
                        release_channel="all",
                    )
                latest = versions[0] if versions else None
                latest_version_id = str((latest or {}).get("id") or "").strip()
                latest_label = str(
                    (latest or {}).get("name")
                    or (latest or {}).get("version_number")
                    or latest_version_id
                ).strip() or latest_version_id
                if not latest_version_id:
                    # Kein Build fuer die neue Minecraft-Version. Frueher wurde hier
                    # stillschweigend weitergelaufen - die Meldung listete dann nichts
                    # und der Nutzer las daraus, alles passe, obwohl das Plugin noch
                    # den Build der ALTEN Version hatte.
                    warnings.append(
                        f"{item.name or item.file_name}: kein Build für Minecraft "
                        f"{expected_mc_version} gefunden - bleibt auf der alten Version."
                    )
                    continue
                if latest_version_id == current_version_id:
                    continue
                updated_entry = install_modrinth(
                    db,
                    server,
                    project_id,
                    latest_version_id,
                    art,
                    user_id,
                )
                notes.append(
                    f"{art} aktualisiert: {updated_entry.name} -> {latest_label}."
                )
                continue

            if provider == "curseforge":
                if not project_id.isdigit():
                    warnings.append(
                        f"{art} übersprungen ({display_name}): ungültige CurseForge Projekt-ID."
                    )
                    continue
                versions = list_curseforge_versions(
                    int(project_id),
                    expected_mc_version,
                    expected_loader,
                    art,
                    release_channel=release_channel,
                )
                if not versions and release_channel != "all":
                    versions = list_curseforge_versions(
                        int(project_id),
                        expected_mc_version,
                        expected_loader,
                        art,
                        release_channel="all",
                    )
                latest = versions[0] if versions else None
                latest_version_id = str((latest or {}).get("id") or "").strip()
                latest_label = str(
                    (latest or {}).get("name")
                    or (latest or {}).get("version_number")
                    or latest_version_id
                ).strip() or latest_version_id
                if not latest_version_id or latest_version_id == current_version_id:
                    continue
                if not latest_version_id.isdigit():
                    warnings.append(
                        f"{art} übersprungen ({display_name}): ungültige CurseForge Datei-ID."
                    )
                    continue
                updated_entry = install_curseforge(
                    db,
                    server,
                    int(project_id),
                    int(latest_version_id),
                    art,
                    user_id,
                    resolve_dependencies=False,
                    enforce_compatibility=True,
                )
                notes.append(
                    f"{art} aktualisiert: {updated_entry.name} -> {latest_label}."
                )
                continue

            if provider == "bukkit":
                if not project_id.isdigit():
                    warnings.append(
                        f"{art} übersprungen ({display_name}): ungültige Bukkit Resource-ID."
                    )
                    continue
                versions = list_bukkit_versions(
                    int(project_id),
                    expected_mc_version,
                    expected_loader,
                    release_channel=release_channel,
                )
                if not versions and release_channel != "all":
                    versions = list_bukkit_versions(
                        int(project_id),
                        expected_mc_version,
                        expected_loader,
                        release_channel="all",
                    )
                latest = versions[0] if versions else None
                latest_version_id = str((latest or {}).get("id") or "").strip()
                latest_label = str(
                    (latest or {}).get("name")
                    or (latest or {}).get("version_number")
                    or latest_version_id
                ).strip() or latest_version_id
                if not latest_version_id or latest_version_id == current_version_id:
                    continue
                if not latest_version_id.isdigit():
                    warnings.append(
                        f"{art} übersprungen ({display_name}): ungültige Bukkit Versions-ID."
                    )
                    continue
                updated_entry = install_bukkit(
                    db,
                    server,
                    int(project_id),
                    int(latest_version_id),
                    art,
                    user_id,
                )
                notes.append(
                    f"{art} aktualisiert: {updated_entry.name} -> {latest_label}."
                )
                continue

            warnings.append(
                f"{art} übersprungen ({display_name}): Provider '{item.provider_name}' wird nicht unterstützt."
            )
        except Exception as exc:
            warnings.append(f"Plugin-Update fehlgeschlagen ({display_name}): {exc}")

    return notes, warnings



def auto_update_plugins_for_server_version(
    db: Session, server: Server, user_id: int | None, *,
    release_channel: str = "release",
) -> tuple[list[str], list[str]]:
    """Nur Plugins - duenner Aufruf von auto_update_content_for_server_version."""
    return auto_update_content_for_server_version(
        db, server, user_id, release_channel=release_channel, content_types=("plugin",)
    )
