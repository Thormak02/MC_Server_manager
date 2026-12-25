import json
import re
import subprocess
import os
from dataclasses import dataclass, field
from datetime import datetime, timezone
from pathlib import Path
from threading import Event, RLock, Thread
from time import monotonic, sleep

from sqlalchemy import or_, select
from sqlalchemy.orm import Session

from app.core.config import get_settings
from app.db.session import SessionLocal
from app.models.server import Server
from app.services import audit_service
from app.services.console_service import console_service
from app.services.java_runtime_service import prepare_server_java_runtime
from app.services.log_maske import schwaerze_befehlszeile

try:
    import psutil  # type: ignore[import-not-found]
except Exception:  # pragma: no cover
    psutil = None  # type: ignore[assignment]


@dataclass
class ManagedProcess:
    process: subprocess.Popen[str]
    log_file_path: str
    started_at: datetime
    ready: bool = False
    max_players: int | None = None
    players: set[str] = field(default_factory=set)
    player_count_hint: int | None = None


_PROCESS_REGISTRY: dict[int, ManagedProcess] = {}
_PROCESS_LOCK = RLock()

_PENDING_RESTARTS: dict[int, Event] = {}
_RESTART_LOCK = RLock()
_START_SLOTS: set[int] = set()
_START_LOCK = RLock()
_START_PROGRESS: dict[int, dict[str, object]] = {}
_START_PROGRESS_LOCK = RLock()

# Der Neustart im Spiel: die Befehlszeile, die Paper und Spigot VOR der Ausfuehrung und
# vor jeder Rechtepruefung auf stdout schreiben (ohne ANSI und ohne Prompt, gemessen an
# einem Mitschnitt des Managers):
#     [19:09:34 INFO]: Anna issued server command: /restart
# Gebunden an den ZEILENANFANG (match, nicht search): Der Vorspann "[...]: " kommt vom
# Server, alles dahinter kann ein Spieler schreiben. Ohne Anker loeste jede Chatzeile mit
# dem Text einen Neustart aus, und ein Anker nur am Namen liesse sich in eine /msg-Zeile
# einbetten ("/msg Bob ]: <Op> issued server command: /restart"). Einen neuen
# Zeilenanfang schleust kein Spieler ein: Umbrueche und Steuerzeichen lehnt der Client
# ab. Der Name ist ein Java-Spielername, mit Punkt davor fuer Bedrock (Floodgate);
# hinter "restart" steht nur Leerraum.
# "executed command: /restart" stand hier bis zum 29.11.2026 daneben, ohne Quelle -
# weder Paper noch ein Mitschnitt schreibt diese Form. Gestrichen.
_INGAME_RESTART = re.compile(
    r"\[[^\]\r\n]*\]: (?P<name>\.?[A-Za-z0-9_]{1,16}) issued server command: "
    r"/(?:[a-z0-9_.\-]+:)?restart\s*$",
    re.IGNORECASE | re.ASCII)
_PLAYER_JOIN_PATTERN = re.compile(r"]:\s*(?P<name>.+?) joined the game", re.IGNORECASE)
_PLAYER_LEFT_PATTERN = re.compile(r"]:\s*(?P<name>.+?) left the game", re.IGNORECASE)
_PLAYER_LIST_PATTERN = re.compile(
    r"There are\s+(?P<current>\d+)\s+of a max of\s+(?P<max>\d+)\s+players online",
    re.IGNORECASE,
)
_SERVER_READY_TEXT = 'for help, type "help"'
_CLIENT_ONLY_MOD_KEYS = {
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
_MANAGER_RESTART_ACTIVE_STATUSES = {"running", "starting", "restarting", "stopping"}


def _now_iso() -> str:
    return datetime.now(timezone.utc).isoformat()


def _set_start_progress(
    server_id: int,
    *,
    active: bool | None = None,
    stage: str | None = None,
    message: str | None = None,
    percent: int | None = None,
    reset_installer_counters: bool = False,
) -> dict[str, object]:
    with _START_PROGRESS_LOCK:
        payload = dict(_START_PROGRESS.get(server_id) or {})
        payload.setdefault("active", False)
        payload.setdefault("stage", "")
        payload.setdefault("message", "")
        payload.setdefault("percent", None)
        payload.setdefault("installer_total", 0)
        payload.setdefault("installer_done", 0)
        if active is not None:
            payload["active"] = bool(active)
        if stage is not None:
            payload["stage"] = str(stage)
        if message is not None:
            payload["message"] = str(message)
        if percent is not None:
            payload["percent"] = max(0, min(100, int(percent)))
        if reset_installer_counters:
            payload["installer_total"] = 0
            payload["installer_done"] = 0
        payload["updated_at"] = _now_iso()
        _START_PROGRESS[server_id] = payload
        return dict(payload)


def report_progress(
    server_id: int,
    *,
    active: bool | None = None,
    stage: str | None = None,
    message: str | None = None,
    percent: int | None = None,
) -> dict[str, object]:
    """Oeffentlicher Fortschritts-Setter - nutzt dieselbe Anzeige wie der Startvorgang.
    Wird z.B. beim Server-Duplizieren fuer den Kopier-Fortschritt verwendet."""
    return _set_start_progress(
        server_id, active=active, stage=stage, message=message, percent=percent
    )


def get_start_progress(server_id: int) -> dict[str, object]:
    with _START_PROGRESS_LOCK:
        payload = dict(_START_PROGRESS.get(server_id) or {})
    if not payload:
        return {
            "active": False,
            "stage": "",
            "message": "",
            "percent": None,
            "installer_total": 0,
            "installer_done": 0,
            "updated_at": _now_iso(),
        }
    payload.setdefault("active", False)
    payload.setdefault("stage", "")
    payload.setdefault("message", "")
    payload.setdefault("percent", None)
    payload.setdefault("installer_total", 0)
    payload.setdefault("installer_done", 0)
    payload.setdefault("updated_at", _now_iso())
    return payload


def _consume_start_progress_output(server_id: int, *, tag: str, line: str) -> None:
    normalized_tag = (tag or "").strip().lower()
    if normalized_tag not in {"neoforge-install", "forge-install"}:
        return
    if not line:
        return

    with _START_PROGRESS_LOCK:
        payload = dict(_START_PROGRESS.get(server_id) or {})
        payload.setdefault("active", True)
        payload["stage"] = "loader_install"
        payload.setdefault("installer_total", 0)
        payload.setdefault("installer_done", 0)
        payload.setdefault("percent", 25)

        if "Considering library " in line:
            payload["installer_total"] = int(payload.get("installer_total") or 0) + 1
        if (
            "Download completed: Checksum validated." in line
            or "exists. Checksum valid." in line
        ):
            payload["installer_done"] = int(payload.get("installer_done") or 0) + 1

        total = int(payload.get("installer_total") or 0)
        done = int(payload.get("installer_done") or 0)
        if total > 0:
            estimated = max(25, min(95, int((done / total) * 95)))
            payload["percent"] = max(int(payload.get("percent") or 0), estimated)

        payload["message"] = line
        payload["updated_at"] = _now_iso()
        _START_PROGRESS[server_id] = payload


def _normalize_mod_file_key(value: str) -> str:
    return re.sub(r"[^a-z0-9]+", "", value.lower())


def _quarantine_known_client_only_mods(base_path: Path) -> list[str]:
    mods_dir = (base_path / "mods").resolve()
    if not mods_dir.exists() or not mods_dir.is_dir():
        return []

    quarantined_dir = (mods_dir / "_disabled_client_only").resolve()
    if mods_dir not in [quarantined_dir, *quarantined_dir.parents]:
        return []
    quarantined_dir.mkdir(parents=True, exist_ok=True)

    moved: list[str] = []
    for jar_path in mods_dir.glob("*.jar"):
        key = _normalize_mod_file_key(jar_path.stem)
        if not any(token in key for token in _CLIENT_ONLY_MOD_KEYS):
            continue
        target = (quarantined_dir / jar_path.name).resolve()
        if quarantined_dir not in [target, *target.parents]:
            continue
        if target.exists():
            suffix = datetime.now().strftime("%Y%m%d%H%M%S")
            target = (quarantined_dir / f"{jar_path.stem}-{suffix}{jar_path.suffix}").resolve()
        try:
            jar_path.replace(target)
            moved.append(jar_path.name)
        except Exception:
            continue
    return moved


def _build_creation_flags() -> int:
    flags = 0
    if hasattr(subprocess, "CREATE_NEW_PROCESS_GROUP"):
        flags |= subprocess.CREATE_NEW_PROCESS_GROUP  # type: ignore[attr-defined]
    if hasattr(subprocess, "CREATE_NO_WINDOW"):
        flags |= subprocess.CREATE_NO_WINDOW  # type: ignore[attr-defined]
    return flags


def _terminate_process_tree(
    process: subprocess.Popen[str],
    *,
    timeout_seconds: float = 5.0,
    force: bool = False,
) -> None:
    if process.poll() is not None:
        return

    if psutil is not None:
        try:
            root = psutil.Process(process.pid)
            children = root.children(recursive=True)
            if force:
                for child in children:
                    try:
                        child.kill()
                    except Exception:
                        pass
                try:
                    root.kill()
                except Exception:
                    pass
            else:
                for child in children:
                    try:
                        child.terminate()
                    except Exception:
                        pass
                try:
                    root.terminate()
                except Exception:
                    pass

            wait_targets = [*children, root]
            _, alive = psutil.wait_procs(wait_targets, timeout=timeout_seconds)
            if alive:
                for proc in alive:
                    try:
                        proc.kill()
                    except Exception:
                        pass
                psutil.wait_procs(alive, timeout=2.0)
            return
        except Exception:
            pass

    taskkill_cmd = ["taskkill", "/PID", str(process.pid), "/T"]
    if force:
        taskkill_cmd.append("/F")
    try:
        subprocess.run(
            taskkill_cmd,
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
            check=False,
            creationflags=_build_creation_flags(),
            timeout=max(1.0, timeout_seconds + 1.0),
        )
    except Exception:
        pass


def _cmd_quote(value: str) -> str:
    return '"' + value.replace('"', '""') + '"'


def _normalize_windows_path(value: str) -> str:
    return value.replace("/", "\\")


def _normalize_windows_path_lower(value: str) -> str:
    return _normalize_windows_path(value).lower()


def _normalized_server_path_key(base_path: Path | str) -> str:
    try:
        resolved = Path(base_path).expanduser().resolve()
    except Exception:
        resolved = Path(base_path).expanduser()
    return _normalize_windows_path_lower(str(resolved)).rstrip("\\")


def _process_matches_server_path(proc: object, target_path: str) -> bool:
    if not target_path:
        return False
    try:
        info = getattr(proc, "info", {}) or {}
        cwd_raw = str(info.get("cwd") or "").strip()
        cmdline_tokens = [
            str(item)
            for item in (info.get("cmdline") or [])
            if str(item).strip()
        ]
    except Exception:
        return False

    if cwd_raw:
        normalized_cwd = _normalize_windows_path_lower(cwd_raw).rstrip("\\")
        if normalized_cwd == target_path or normalized_cwd.startswith(f"{target_path}\\"):
            return True

    if cmdline_tokens:
        joined = _normalize_windows_path_lower(" ".join(cmdline_tokens))
        if target_path in joined:
            return True
    return False


def find_process_ids_for_server_path(base_path: Path | str) -> list[int]:
    if psutil is None:
        return []

    target = _normalized_server_path_key(base_path)
    if not target:
        return []

    own_pid = os.getpid()
    matches: list[int] = []
    for proc in psutil.process_iter(["pid", "cmdline", "cwd"]):
        try:
            pid = int(proc.info.get("pid") or 0)
            if pid <= 0 or pid == own_pid:
                continue
            if _process_matches_server_path(proc, target):
                matches.append(pid)
        except Exception:
            continue
    return matches


def _is_unc_path(path: Path | str) -> bool:
    return _normalize_windows_path(str(path)).startswith("\\\\")


def _escape_cmd_token(value: str) -> str:
    escaped: list[str] = []
    for ch in value:
        if ch in {" ", "^", "&", "|", "<", ">", "(", ")"}:
            escaped.append("^" + ch)
        else:
            escaped.append(ch)
    return "".join(escaped)


def _ensure_nogui(command: str) -> str:
    if re.search(r"(?<!\S)nogui(?!\S)", command, flags=re.IGNORECASE):
        return command
    return f"{command.strip()} nogui".strip()


def _resolve_start_bat_path(server: Server, base_path: Path) -> Path:
    start_bat_path = Path(server.start_bat_path or str(base_path / "start.bat")).expanduser()
    if not start_bat_path.is_absolute():
        start_bat_path = base_path / start_bat_path
    return start_bat_path.resolve()


def _read_max_players_from_server_properties(base_path: str) -> int | None:
    properties = Path(base_path).expanduser().resolve() / "server.properties"
    if not properties.exists() or not properties.is_file():
        return None
    from app.services import properties_service

    try:
        value = properties_service.lies_wert(properties, "max-players")
        return int(value.strip()) if value is not None else None
    except Exception:
        return None


def _command_for_server(server: Server, base_path: Path) -> list[str]:
    base_path_value = _normalize_windows_path(str(base_path))
    use_pushd = _is_unc_path(base_path)
    pushd_prefix = ""
    if use_pushd:
        pushd_prefix = f"pushd {_escape_cmd_token(base_path_value)} && "

    if server.start_mode == "command":
        if not server.start_command:
            raise ValueError("Startbefehl fehlt.")
        command = _ensure_nogui(server.start_command.strip())
        return ["cmd", "/d", "/c", pushd_prefix + command]

    if server.start_mode == "bat":
        start_bat_path = _resolve_start_bat_path(server, base_path)
        if not start_bat_path.exists():
            raise ValueError(f"Startdatei nicht gefunden: {start_bat_path}")

        try:
            bat_target = _normalize_windows_path(str(start_bat_path.relative_to(base_path)))
        except ValueError:
            bat_target = _normalize_windows_path(str(start_bat_path))

        bat_cmd = _escape_cmd_token(bat_target)
        return ["cmd", "/d", "/c", pushd_prefix + f"call {bat_cmd}"]

    raise ValueError(f"Unbekannter Startmodus: {server.start_mode}")


def _append_subprocess_output(server_id: int, text: str, *, tag: str) -> None:
    for raw_line in text.splitlines():
        line = raw_line.strip()
        if line:
            console_service.append_output(server_id, f"[{tag}] {line}")
            _consume_start_progress_output(server_id, tag=tag, line=line)


def _generate_legacy_forge_run_bat(
    server: Server, base_path: Path, run_bat_path: Path
) -> bool:
    """Fuer altes Forge (<1.17) erzeugt ``--installServer`` KEIN ``run.bat``,
    sondern eine ``forge-<mc>-<loader>-universal.jar`` (bzw. bei 1.13-1.16 eine
    ``forge-<mc>-<loader>.jar``). Daraus generieren wir ein ``run.bat`` mit
    literalen Speicher-Flags (Java 8 kennt kein ``@argfile``), damit der Manager
    den Server wie gewohnt ueber die Startdatei starten kann.

    Rueckgabe: ``True`` wenn ein run.bat erzeugt wurde.
    """
    candidates = [
        path
        for path in sorted(base_path.glob("forge-*.jar"))
        if "installer" not in path.name.lower()
    ]
    universal = [path for path in candidates if path.name.lower().endswith("-universal.jar")]
    forge_jar = universal[0] if universal else (candidates[0] if candidates else None)
    if forge_jar is None:
        return False

    memory = ""
    try:
        xms = max(0, int(server.memory_min_mb or 0))
    except (TypeError, ValueError):
        xms = 0
    try:
        xmx = max(0, int(server.memory_max_mb or 0))
    except (TypeError, ValueError):
        xmx = 0
    if xms:
        memory += f"-Xms{xms}M "
    if xmx:
        memory += f"-Xmx{xmx}M "

    run_bat_path.write_text(
        "@echo off\n" f"java {memory}-jar {forge_jar.name} nogui %*\n",
        encoding="utf-8",
    )
    console_service.append_output(
        server.id,
        f"Legacy-Forge erkannt – Startdatei run.bat für {forge_jar.name} erzeugt.",
    )
    return True


def _prepare_buildtools_if_needed(
    server: Server,
    base_path: Path,
    runtime_env: dict[str, str] | None,
) -> tuple[bool, str]:
    """CraftBukkit/Spigot bei Bedarf mit BuildTools bauen (beim ersten Start).

    Der Bukkit-/Spigot-Provider laedt nur BuildTools.jar herunter, die eigentliche
    Server-Jar entsteht erst durch einen BuildTools-Lauf (Minuten, braucht ein JDK).
    Fehlt die Jar, wird BuildTools hier ausgefuehrt und die erzeugte Jar in den
    Serverordner kopiert.
    """
    server_type = (server.server_type or "").strip().lower()
    if server_type not in {"bukkit", "spigot"}:
        return True, ""
    mc = (server.mc_version or "").strip()
    if not mc:
        return True, ""

    jar_name = f"{'craftbukkit' if server_type == 'bukkit' else 'spigot'}-{mc}.jar"
    target_jar = (base_path / jar_name).resolve()
    if target_jar.exists():
        return True, ""  # bereits gebaut

    display = "CraftBukkit" if server_type == "bukkit" else "Spigot"

    from app.providers.server.common import download_file, offline_mode_enabled

    if offline_mode_enabled():
        # BuildTools klont die Spigot-Repos und laedt Maven -> ohne Netz unmoeglich.
        return False, (
            f"{display} kann im Offline-Modus nicht gebaut werden: {jar_name} fehlt "
            "und BuildTools benötigt Internetzugang."
        )

    _set_start_progress(
        server.id,
        active=True,
        stage="buildtools",
        message=f"{display} wird mit BuildTools gebaut (kann einige Minuten dauern) ...",
        percent=30,
        reset_installer_counters=True,
    )
    console_service.append_output(
        server.id,
        f"{display} wird mit BuildTools gebaut (--rev {mc}). Das dauert einige Minuten "
        "und benötigt ein JDK ...",
    )

    buildtools_dir = (base_path / "buildtools").resolve()
    buildtools_jar = buildtools_dir / "BuildTools.jar"
    if not buildtools_jar.exists():
        try:
            download_file(
                "https://hub.spigotmc.org/jenkins/job/BuildTools/lastSuccessfulBuild/artifact/target/BuildTools.jar",
                buildtools_jar,
            )
        except Exception as exc:  # noqa: BLE001
            return False, f"BuildTools konnte nicht geladen werden: {exc}"

    compile_arg = " --compile craftbukkit" if server_type == "bukkit" else ""
    use_pushd = _is_unc_path(buildtools_dir)
    build_cmd = f"java -jar BuildTools.jar --rev {mc}{compile_arg}"
    if use_pushd:
        step = f"pushd {_escape_cmd_token(_normalize_windows_path(str(buildtools_dir)))} && {build_cmd}"
    else:
        step = build_cmd

    # BuildTools laeuft mehrere Minuten (erster Lauf klont Repos + laedt Maven).
    # Ausgabe live streamen (Reader-Thread) und den Fortschrittsbalken per
    # Heartbeat bewegen, damit die Konsole nicht "eingefroren" wirkt.
    try:
        process = subprocess.Popen(
            ["cmd", "/d", "/c", step],
            cwd=None if use_pushd else str(buildtools_dir),
            env=runtime_env,
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            text=True,
            encoding="utf-8",
            errors="replace",
            bufsize=1,
            creationflags=_build_creation_flags(),
        )
    except Exception as exc:  # noqa: BLE001
        return False, f"{display} BuildTools fehlgeschlagen: {exc}"

    def _pump_output(stream) -> None:
        try:
            for raw_line in stream:
                text = raw_line.rstrip("\r\n")
                if text.strip():
                    _append_subprocess_output(server.id, text, tag="buildtools")
        except Exception:  # noqa: BLE001 - Reader darf den Build nie stoppen
            pass

    build_done = Event()

    def _heartbeat() -> None:
        percent = 30
        while not build_done.wait(12):
            if percent < 88:
                percent += 2
            _set_start_progress(
                server.id,
                active=True,
                stage="buildtools",
                message=f"{display} wird mit BuildTools gebaut (läuft) ...",
                percent=percent,
            )

    reader = Thread(target=_pump_output, args=(process.stdout,), daemon=True)
    heartbeat = Thread(target=_heartbeat, daemon=True)
    reader.start()
    heartbeat.start()

    try:
        returncode = process.wait(timeout=1800)
    except subprocess.TimeoutExpired:
        try:
            process.kill()
        except Exception:  # noqa: BLE001
            pass
        build_done.set()
        reader.join(timeout=10)
        heartbeat.join(timeout=3)
        return False, f"{display} BuildTools: Timeout nach 30 Minuten."
    finally:
        build_done.set()

    reader.join(timeout=10)
    heartbeat.join(timeout=3)

    if returncode != 0:
        console_service.append_output(
            server.id, f"[buildtools] BuildTools beendet mit Exit-Code {returncode}."
        )

    # Erzeugte Jar liegt im buildtools-Ordner -> in den Serverordner uebernehmen.
    produced = buildtools_dir / jar_name
    if produced.exists():
        try:
            import shutil

            shutil.copyfile(produced, target_jar)
        except OSError as exc:
            return False, f"{display} Jar konnte nicht kopiert werden: {exc}"
    if target_jar.exists():
        console_service.append_output(server.id, f"{display} erfolgreich gebaut: {jar_name}")
        return True, ""

    return False, (
        f"{display} BuildTools ist durchgelaufen, aber {jar_name} fehlt. Möglich: "
        f"BuildTools unterstützt {mc} noch nicht, oder es fehlt ein passendes JDK "
        "(BuildTools braucht javac; für sehr neue Versionen ggf. ein neueres JDK)."
    )


def _prepare_loader_runtime_if_needed(
    server: Server,
    base_path: Path,
    runtime_env: dict[str, str] | None,
) -> tuple[bool, str]:
    if server.server_type not in {"forge", "neoforge"} or server.start_mode != "bat":
        return True, ""

    start_bat_path = _resolve_start_bat_path(server, base_path)
    if start_bat_path.exists():
        return True, ""

    is_neoforge = server.server_type == "neoforge"
    install_script_name = "install_neoforge.bat" if is_neoforge else "install_forge.bat"
    display_name = "NeoForge" if is_neoforge else "Forge"
    install_tag = "neoforge-install" if is_neoforge else "forge-install"

    install_script = (base_path / install_script_name).resolve()
    if not install_script.exists():
        return False, f"Startdatei nicht gefunden: {start_bat_path}"

    _set_start_progress(
        server.id,
        active=True,
        stage="loader_install",
        message=f"{display_name} Installation wird vorbereitet ...",
        percent=45,
        reset_installer_counters=True,
    )
    console_service.append_output(server.id, f"{display_name} Installation wird vorbereitet ...")
    use_pushd = _is_unc_path(base_path)
    if use_pushd:
        install_step = f"pushd {_escape_cmd_token(_normalize_windows_path(str(base_path)))} && call {install_script_name}"
    else:
        install_step = f"call {install_script_name}"

    install_command = ["cmd", "/d", "/c", install_step]
    max_attempts = 3
    last_returncode: int | None = None
    for attempt in range(1, max_attempts + 1):
        if attempt > 1:
            console_service.append_output(
                server.id,
                f"{display_name} Installation: erneuter Versuch {attempt}/{max_attempts} ...",
            )
        try:
            completed = subprocess.run(
                install_command,
                cwd=None if use_pushd else str(base_path),
                env=runtime_env,
                stdout=subprocess.PIPE,
                stderr=subprocess.STDOUT,
                text=True,
                encoding="utf-8",
                errors="replace",
                timeout=900,
                creationflags=_build_creation_flags(),
            )
        except subprocess.TimeoutExpired as exc:
            _append_subprocess_output(server.id, exc.stdout or "", tag=install_tag)
            last_returncode = None
            if attempt < max_attempts:
                sleep(min(8, attempt * 2))
                continue
            return False, f"{display_name} Installation fehlgeschlagen: Timeout nach 900 Sekunden."
        except Exception as exc:
            if attempt < max_attempts:
                console_service.append_output(
                    server.id,
                    f"{display_name} Installation fehlgeschlagen ({exc}); erneuter Versuch folgt.",
                )
                sleep(min(8, attempt * 2))
                continue
            return False, f"{display_name} Installation fehlgeschlagen: {exc}"

        _append_subprocess_output(server.id, completed.stdout or "", tag=install_tag)
        last_returncode = completed.returncode
        if completed.returncode == 0 and not start_bat_path.exists() and not is_neoforge:
            # Altes Forge (<1.17) liefert kein run.bat -> aus der Server-Jar erzeugen.
            _generate_legacy_forge_run_bat(server, base_path, start_bat_path)
        if completed.returncode == 0 and start_bat_path.exists():
            break
        if attempt < max_attempts:
            sleep(min(8, attempt * 2))

    if last_returncode != 0:
        return False, f"{display_name} Installation fehlgeschlagen (Exit-Code {last_returncode})."
    if not start_bat_path.exists():
        return False, f"{display_name} Installation abgeschlossen, aber Startdatei fehlt weiterhin: {start_bat_path}"

    _set_start_progress(
        server.id,
        active=True,
        stage="loader_install",
        message=f"{display_name} Installation abgeschlossen.",
        percent=94,
    )
    console_service.append_output(server.id, f"{display_name} Installation abgeschlossen.")
    return True, ""


def _server_log_dir(server_id: int) -> Path:
    # Basis-Log-Verzeichnis kommt aus central_storage_service: NAS (falls gesetzt +
    # beschreibbar), sonst lokal data/logs. So landen Server-Konsolen-Logs auf der NAS.
    from app.services import central_storage_service

    log_dir = central_storage_service.logs_dir() / f"server_{server_id}"
    log_dir.mkdir(parents=True, exist_ok=True)
    return log_dir


def _create_session_log_file(server_id: int) -> Path:
    timestamp = datetime.now().strftime("%Y%m%d-%H%M%S")
    return _server_log_dir(server_id) / f"session-{timestamp}.log"


def _cleanup_process_registry(
    server_id: int,
    *,
    expected_process: subprocess.Popen[str] | None = None,
) -> bool:
    with _PROCESS_LOCK:
        managed = _PROCESS_REGISTRY.get(server_id)
        if managed is None:
            return False
        if expected_process is not None and managed.process is not expected_process:
            return False
        _PROCESS_REGISTRY.pop(server_id, None)
        return True


def _cancel_pending_restart(server_id: int) -> None:
    with _RESTART_LOCK:
        cancel_event = _PENDING_RESTARTS.pop(server_id, None)
    if cancel_event:
        cancel_event.set()


def _mark_server_stopped(server_id: int, exit_code: int | None) -> None:
    with SessionLocal() as db:
        server = db.get(Server, server_id)
        if not server:
            return
        # Meldung bei Stopp und Absturz [40a-4]: am Zustandswechsel, nicht an der Ursache.
        ereignis = None
        vorher = server.status
        if server.status == "stopping":
            server.status = "stopped"
            ereignis = "stopp"
        elif server.status == "restarting":
            server.status = "restarting"
        elif server.status in {"starting", "running"}:
            server.status = "crashed"
            # Exit-Code 0 aus "running" ist ein /stop im Spiel, kein Absturz [Pruefer 40]
            # - sonst ginge ein Fehlalarm ueber ntfy und Mail.
            ereignis = "stopp" if exit_code == 0 and vorher == "running" else "absturz"
        elif server.status == "backup_running":
            server.status = "stopped"
        elif server.status == "provisioning":
            server.status = "error"
        else:
            server.status = "stopped"
        db.add(server)
        db.commit()
        audit_service.log_action(
            db,
            action="server.process_exit",
            server_id=server_id,
            details=f"exit_code={exit_code}",
        )
        if ereignis:
            from app.services import betrieb_service

            betrieb_service.melde_server(db, server, ereignis, code=exit_code)


def _looks_like_ingame_restart(line: str, *, server_id: int,
                               server_ordner: Path | None) -> bool:
    """Hat ein OPERATOR im Spiel /restart getippt?

    Paper schreibt die Zeile, bevor es das Recht prueft - ohne die Frage nach dem
    Absender loeste jeder Spieler ohne Rechte einen Neustart aus, nach jedem Neustart
    wieder. Operator ist, wer in der ops.json des Serverordners steht (Gross/Klein egal)
    oder ein fester Operator des Managers ist. Die Datei wird erst gelesen, wenn die
    Zeile passt - das ist selten.
    """
    treffer = _INGAME_RESTART.match(line.rstrip())
    if not treffer:
        return False
    return _ist_operator(treffer.group("name"), server_id=server_id,
                         server_ordner=server_ordner)


def _ist_operator(name: str, *, server_id: int, server_ordner: Path | None) -> bool:
    """Steht ``name`` unter den Operatoren dieses Servers?

    Fehlt die ops.json oder ist sie unlesbar, gibt es keinen Neustart: Eine Datei, die
    sich nicht lesen laesst, ist keine Erlaubnis. Das steht dann als eine Zeile im
    Protokoll, damit ein Betreiber, dessen /restart nichts tut, den Grund findet.
    """
    from app.services import global_access_service

    klein = name.lower()
    if any(str(fest.get("name", "")).lower() == klein
           for fest in global_access_service.geschuetzte_ops()):
        return True
    try:
        if server_ordner is None:
            raise FileNotFoundError("kein Serverordner bekannt")
        eintraege = json.loads(
            (Path(server_ordner) / "ops.json").read_text(encoding="utf-8-sig"))
        namen = {str(eintrag.get("name", "")).lower() for eintrag in eintraege}
    except (OSError, ValueError, TypeError, AttributeError) as fehler:
        try:
            with SessionLocal() as db:
                audit_service.log_action(
                    db,
                    action="server.ingame_restart_ignored",
                    server_id=server_id,
                    details=(f"name={name} ops.json nicht lesbar"
                             f" ({type(fehler).__name__}: {fehler})"))
        except Exception:  # noqa: BLE001 - darf den Konsolenleser nie kippen
            pass
        return False
    return klein in namen


def _line_indicates_server_ready(line: str) -> bool:
    text = line.strip().lower()
    if not text:
        return False
    if " done (" not in text:
        return False
    return _SERVER_READY_TEXT in text


def _mark_server_running(server_id: int) -> None:
    with _PROCESS_LOCK:
        runtime = _PROCESS_REGISTRY.get(server_id)
        if runtime is None or runtime.process.poll() is not None:
            return
        if runtime.ready:
            return
        runtime.ready = True

    with SessionLocal() as db:
        server = db.get(Server, server_id)
        if server is None:
            return
        if server.status in {"stopping", "restarting"}:
            return
        if server.status != "running":
            server.status = "running"
            db.add(server)
            db.commit()
        # Meldung "gestartet" [40a-4] - im eigenen Faden, hier laeuft die Konsole.
        from app.services import betrieb_service

        betrieb_service.melde_server(db, server, "start")

    _set_start_progress(
        server_id,
        active=False,
        stage="running",
        message="Server läuft.",
        percent=100,
    )


def _update_player_runtime(server_id: int, line: str) -> None:
    with _PROCESS_LOCK:
        runtime = _PROCESS_REGISTRY.get(server_id)
        if runtime is None:
            return

        list_match = _PLAYER_LIST_PATTERN.search(line)
        if list_match:
            runtime.player_count_hint = int(list_match.group("current"))
            runtime.max_players = int(list_match.group("max"))
            return

        join_match = _PLAYER_JOIN_PATTERN.search(line)
        if join_match:
            runtime.players.add(join_match.group("name"))
            runtime.player_count_hint = max(
                runtime.player_count_hint or 0,
                len(runtime.players),
            )
            return

        left_match = _PLAYER_LEFT_PATTERN.search(line)
        if left_match:
            runtime.players.discard(left_match.group("name"))
            runtime.player_count_hint = len(runtime.players)


def _schuetze_feste_ops(server_id: int, line: str) -> None:
    """Wird ein fest hinterlegter Operator ge-deopt, sofort zurueck-oppen.

    In einem eigenen Thread: ``send_console_command`` oeffnet eine DB-Sitzung und
    schreibt auf stdin des Serverprozesses. Direkt hier wuerde das den Leser der
    Konsolenausgabe anhalten - und der haelt dann auch Spielerliste, Startzustand
    und Ingame-Neustart auf.
    """
    try:
        from app.services import global_access_service

        name = global_access_service.erkenne_deop(line)
        if not name:
            return
        Thread(
            target=global_access_service.erzwinge_op,
            args=(server_id, name),
            daemon=True,
            name=f"mcsm-reop-{server_id}",
        ).start()
    except Exception:  # noqa: BLE001 - darf den Konsolenleser nie kippen
        pass


def _stream_output(server_id: int, process: subprocess.Popen[str], log_file_path: Path,
                   server_ordner: Path | None = None) -> None:
    try:
        with log_file_path.open("a", encoding="utf-8", errors="ignore") as log_file:
            stdout = process.stdout
            if stdout:
                for line in iter(stdout.readline, ""):
                    if not line:
                        break
                    # Der Mitschnitt liegt auf der Platte und geht mit dem Abgleich auf
                    # die NAS - darum geschwaerzt VOR dem Schreiben. Den Puffer schwaerzt
                    # append_output selbst; die Erkennung unten liest die Zeile, wie sie
                    # kam (die /restart-Zeile aendert die Schwaerzung ohnehin nicht).
                    log_file.write(schwaerze_befehlszeile(line))
                    log_file.flush()
                    console_service.append_output(server_id, line)
                    _update_player_runtime(server_id, line)
                    if _line_indicates_server_ready(line):
                        _mark_server_running(server_id)
                    _schuetze_feste_ops(server_id, line)
                    if _looks_like_ingame_restart(line, server_id=server_id,
                                                  server_ordner=server_ordner):
                        request_restart_by_server_id(
                            server_id,
                            initiated_by_user_id=None,
                            delay_seconds=get_settings().ingame_restart_delay_seconds,
                            warning_message=get_settings().ingame_restart_warning_message,
                            source="ingame_command",
                        )
    finally:
        try:
            exit_code = process.wait(timeout=1.0)
        except Exception:
            exit_code = process.poll()
        removed_current_process = _cleanup_process_registry(
            server_id,
            expected_process=process,
        )
        if removed_current_process:
            _mark_server_stopped(server_id, exit_code)


def is_running(server_id: int) -> bool:
    with _PROCESS_LOCK:
        managed = _PROCESS_REGISTRY.get(server_id)
        if not managed:
            return False
        return managed.process.poll() is None


def is_server_ready(server_id: int) -> bool:
    """True, wenn der Serverprozess laeuft UND die Bereitschaftsmeldung
    ('Done') gesehen wurde (Welt geladen, Logins moeglich)."""
    with _PROCESS_LOCK:
        managed = _PROCESS_REGISTRY.get(server_id)
        if not managed:
            return False
        return managed.process.poll() is None and managed.ready


def refresh_runtime_states(db: Session, servers: list[Server]) -> None:
    changed = False
    for server in servers:
        currently_running = is_running(server.id)
        external_running = False
        if not currently_running:
            external_running = bool(find_process_ids_for_server_path(server.base_path))
        with _PROCESS_LOCK:
            runtime = _PROCESS_REGISTRY.get(server.id)
            runtime_ready = bool(
                runtime is not None and runtime.process.poll() is None and runtime.ready
            )
        if currently_running or external_running:
            if server.status in {"stopping", "restarting"}:
                continue
            if server.status == "starting" and not runtime_ready:
                continue
            if server.status != "running":
                server.status = "running"
                db.add(server)
                changed = True
        else:
            # "starting" wird hier bewusst NICHT als crashed markiert: waehrend
            # des Startfensters ist der Prozess kurz noch nicht sichtbar. Der
            # tatsaechliche Absturz wird ueber _mark_server_stopped (Ausgabe-
            # Thread) erkannt.
            if server.status == "running":
                server.status = "crashed"
                db.add(server)
                changed = True
                # Ein Absturz, den erst der Abgleich bemerkt (fremder Prozess) [40a-4].
                from app.services import betrieb_service

                betrieb_service.melde_server(db, server, "absturz")
            elif server.status == "stopping":
                server.status = "stopped"
                db.add(server)
                changed = True
                # Kam der Abgleich dem Ausgabe-Faden zuvor, meldet jener keinen Stopp
                # mehr (der Status ist schon "stopped") [Pruefer 40].
                from app.services import betrieb_service

                betrieb_service.melde_server(db, server, "stopp")

        if not currently_running:
            _cleanup_process_registry(server.id)

    if changed:
        db.commit()


def reconcile_runtime_states_on_manager_startup() -> None:
    with SessionLocal() as db:
        servers = list(db.scalars(select(Server).order_by(Server.name.asc())).all())
        if servers:
            refresh_runtime_states(db, servers)


def _autostart_servers_worker() -> None:
    # Kandidaten: Server mit Auto-Start ODER solche, die nach reconcile noch als
    # aktiv gelten (laufende Waisen-Prozesse eines vorherigen Manager-Laufs).
    # Nach einem Reboot bleiben nicht-auto-start-Server bewusst gestoppt -
    # das respektiert die auto_start_with_manager-Einstellung des Nutzers.
    with SessionLocal() as db:
        server_ids = list(
            db.scalars(
                select(Server.id)
                .where(
                    or_(
                        Server.auto_start_with_manager.is_(True),
                        Server.status.in_(_MANAGER_RESTART_ACTIVE_STATUSES),
                    )
                )
                .order_by(Server.name.asc())
            ).all()
        )

    for server_id in server_ids:
        # A1: ein fehlschlagender Server darf die uebrigen nicht blockieren.
        try:
            with SessionLocal() as db:
                server = db.get(Server, server_id)
                if server is None:
                    continue
                was_active_before_restart = (
                    server.status in _MANAGER_RESTART_ACTIVE_STATUSES
                )
                terminated = 0
                if was_active_before_restart:
                    # Verwaisten Prozess des vorherigen Manager-Laufs beenden,
                    # damit der Server sauber unter Manager-Kontrolle (stdin/
                    # Konsole) neu startet.
                    terminated = terminate_processes_for_server_path(server.base_path)
                    _cleanup_process_registry(server.id)
                    server.status = "stopped"
                    db.add(server)
                    db.commit()
                ok, message = start_server(db, server, initiated_by_user_id=None)
                audit_service.log_action(
                    db,
                    action="server.autostart_on_manager_start",
                    user_id=None,
                    server_id=server.id,
                    details=(
                        f"ok={ok} message={message} "
                        f"was_active_before_restart={was_active_before_restart} "
                        f"terminated_processes={terminated}"
                    ),
                )
        except Exception as exc:  # noqa: BLE001 - Robustheit ueber Genauigkeit
            try:
                with SessionLocal() as db:
                    audit_service.log_action(
                        db,
                        action="server.autostart_on_manager_start",
                        user_id=None,
                        server_id=server_id,
                        details=f"ok=False error={exc!r}",
                    )
            except Exception:
                pass


def start_servers_marked_for_manager_startup() -> None:
    worker = Thread(
        target=_autostart_servers_worker,
        daemon=True,
        name="manager-server-autostart",
    )
    worker.start()


def get_player_counts(server: Server) -> tuple[int | None, int | None]:
    with _PROCESS_LOCK:
        runtime = _PROCESS_REGISTRY.get(server.id)
        if runtime and runtime.process.poll() is None:
            current = runtime.player_count_hint
            if current is None:
                current = len(runtime.players)
            return current, runtime.max_players
    return 0, _read_max_players_from_server_properties(server.base_path)


def get_online_player_names(server_id: int) -> list[str]:
    with _PROCESS_LOCK:
        runtime = _PROCESS_REGISTRY.get(server_id)
        if runtime and runtime.process.poll() is None:
            return sorted(runtime.players, key=lambda name: name.lower())
    return []


# Gemerkte psutil-Prozessobjekte je PID.
#
# Zwei Gruende, sie nicht jedes Mal neu zu bauen:
#
# 1. ``cpu_percent(interval=None)`` vergleicht mit dem Stand beim LETZTEN Aufruf AM
#    SELBEN OBJEKT. Ein frisch gebautes Objekt liefert deshalb immer 0,0 - die
#    CPU-Anzeige stand also dauerhaft auf null, ohne dass es auffiel.
# 2. Die Objekte merken sich die Startzeit des Prozesses. Wird eine PID nach einem
#    Neustart wiederverwendet, meldet ``is_running()`` korrekt False statt die Zahlen
#    eines fremden Prozesses zu liefern.
_PSUTIL_CACHE: dict[int, object] = {}
_PSUTIL_LOCK = RLock()

# Obergrenze fuer den Prozessbaum. Ein Minecraft-Server hat ein paar Kinder, nicht
# tausende - die Grenze schuetzt nur davor, dass eine Messung zur Dauerbeschaeftigung
# wird.
_BAUM_MAX = 64


def _psutil_prozess(pid: int):
    """Ein gemerktes psutil-Objekt zu dieser PID, oder None."""
    if psutil is None:
        return None
    with _PSUTIL_LOCK:
        gemerkt = _PSUTIL_CACHE.get(pid)
        if gemerkt is not None:
            try:
                if gemerkt.is_running():  # type: ignore[attr-defined]
                    return gemerkt
            except Exception:  # noqa: BLE001
                pass
            _PSUTIL_CACHE.pop(pid, None)
        try:
            neu = psutil.Process(pid)
        except Exception:  # noqa: BLE001
            return None
        if len(_PSUTIL_CACHE) > 256:
            # Nur BEENDETE Prozesse wegraeumen. Ein vollstaendiges Leeren nahm allen
            # laufenden Servern die Vergleichsbasis fuer cpu_percent - die CPU-Spalte
            # stand danach einen Durchgang lang fuer alle auf 0,0 %, obwohl sie Last
            # hatten.
            for kennung in [k for k, v in _PSUTIL_CACHE.items()
                            if not _laeuft_noch(v)]:
                _PSUTIL_CACHE.pop(kennung, None)
            if len(_PSUTIL_CACHE) > 512:
                # Wenn selbst dann noch zu viele leben, ist etwas grundsaetzlich anders
                # als gedacht - dann lieber leeren als unbegrenzt wachsen.
                _PSUTIL_CACHE.clear()
        _PSUTIL_CACHE[pid] = neu
        return neu


def _laeuft_noch(prozess) -> bool:
    try:
        return bool(prozess.is_running())
    except Exception:  # noqa: BLE001
        return False


# Wie lange die Liste der Kindprozesse eines Servers gilt, bevor sie neu erhoben wird.
#
# ``children(recursive=True)`` liest jedes Mal die KOMPLETTE Prozesstabelle des Rechners
# (gemessen 12-16 ms). Bei 20 Servern und mehreren offenen Tabs, die alle fuenf Sekunden
# aktualisieren, summiert sich das. Der Prozessbaum eines laufenden Servers aendert sich
# aber praktisch nie - Java startet seine Kinder beim Hochlaufen und dann nicht mehr.
KINDER_GUELTIG_SEKUNDEN = 20.0
_KINDER_CACHE: dict[int, tuple[float, list[int]]] = {}


def _baum_pids(pid: int, wurzel) -> list[int]:
    """Die PIDs des Prozessbaums - fuer kurze Zeit gemerkt."""
    jetzt = monotonic()
    gemerkt = _KINDER_CACHE.get(pid)
    if gemerkt is not None and jetzt - gemerkt[0] < KINDER_GUELTIG_SEKUNDEN:
        return gemerkt[1]
    pids = [pid]
    try:
        pids += [kind.pid for kind in wurzel.children(recursive=True)][:_BAUM_MAX]
    except Exception:  # noqa: BLE001 - ohne Kinder messen wir eben nur die Wurzel
        pass
    with _PSUTIL_LOCK:
        if len(_KINDER_CACHE) > 256:
            _KINDER_CACHE.clear()
        _KINDER_CACHE[pid] = (jetzt, pids)
    return pids


def _baum_verbrauch(pid: int) -> tuple[float, float]:
    """CPU-Prozent und Arbeitsspeicher des ganzen Prozessbaums.

    Der Manager startet JEDEN Server ueber ``cmd /d /c ...`` (siehe
    _command_for_server) - gemessen wurde damit die Huelle cmd.exe und nicht Java.
    Angezeigt wurden deshalb konstant etwa 5 MB und 0 % CPU, egal was der Server
    tatsaechlich belegte. Dass beim BEENDEN der ganze Baum behandelt wird
    (_terminate_process_tree), beim MESSEN aber nicht, war der Fehler.

    Rueckgabe: (cpu_percent, memory_mb). Die CPU-Prozente sind ueber alle Kerne
    aufsummiert und koennen daher 100 uebersteigen - bei einem Server, der vier Kerne
    beschaeftigt, sind 400 richtig und nicht kaputt.
    """
    wurzel = _psutil_prozess(pid)
    if wurzel is None:
        return 0.0, 0.0

    pids = _baum_pids(pid, wurzel)

    cpu = 0.0
    speicher = 0.0
    for kennung in pids:
        prozess = _psutil_prozess(kennung)
        if prozess is None:
            continue
        # Getrennt abfragen: scheitert eine der beiden Angaben (etwa die CPU-Zeit bei
        # einem Prozess, auf den wir nicht genug Rechte haben), soll die andere trotzdem
        # zaehlen. Zusammen in einem try haette ein einzelner Fehlschlag den ganzen
        # Prozess aus der Summe geworfen - und bei der Wurzel die ganze Messung.
        try:
            cpu += float(prozess.cpu_percent(interval=None))  # type: ignore[attr-defined]
        except Exception:  # noqa: BLE001
            pass
        try:
            speicher += float(prozess.memory_info().rss)  # type: ignore[attr-defined]
        except Exception:  # noqa: BLE001
            pass
    return cpu, speicher / (1024 * 1024)


def get_process_resource_usage(server_id: int) -> dict[str, float | int | None]:
    with _PROCESS_LOCK:
        managed = _PROCESS_REGISTRY.get(server_id)
        if not managed or managed.process.poll() is not None:
            return {
                "running": False,
                "pid": None,
                "cpu_percent": 0.0,
                "memory_mb": 0.0,
                "uptime_seconds": None,
            }
        pid = managed.process.pid
        started_at = managed.started_at

    cpu_percent, memory_mb = _baum_verbrauch(pid)

    uptime = (datetime.now(timezone.utc) - started_at).total_seconds()
    return {
        "running": True,
        "pid": pid,
        "cpu_percent": cpu_percent,
        "memory_mb": memory_mb,
        "uptime_seconds": max(0.0, uptime),
    }


def _dateien_in_arbeit(server_id: int) -> str:
    """Leer = Start und Neustart duerfen. Sonst arbeitet jemand an den Dateien des Servers."""
    from app.services import explorer_transfer_service, server_service

    if server_service.is_active_duplication_source(server_id):
        return "An den Dateien des Servers wird gerade gearbeitet - bitte warten."
    if explorer_transfer_service.laedt_gerade(server_id):
        return "Gerade werden Dateien für den Server hochgeladen - bitte warten."
    return ""


def startet_gerade(server_id: int) -> bool:
    with _START_LOCK:
        return server_id in _START_SLOTS


def start_server(
    db: Session,
    server: Server,
    initiated_by_user_id: int | None,
    *,
    allow_restarting: bool = False,
    von_hand: bool | None = None,
) -> tuple[bool, str]:
    """``von_hand``: Ohne Angabe gilt ein Start mit Nutzer-ID als von Hand. Wege, die eine
    Nutzer-ID mitgeben und trotzdem automatisch starten (Wiederanlauf nach einer Sicherung,
    KI-Agent, Hub-Aufnahme), setzen ``von_hand=False`` - das zaehlt nur in einer
    Wartungspause [R58]."""
    with _START_LOCK:
        if server.id in _START_SLOTS:
            return False, "Startvorgang läuft bereits."
        _START_SLOTS.add(server.id)
    try:
        _set_start_progress(
            server.id,
            active=True,
            stage="starting",
            message="Startvorgang initialisiert ...",
            percent=5,
            reset_installer_counters=True,
        )
        if is_running(server.id):
            if server.status == "starting":
                _set_start_progress(
                    server.id,
                    active=True,
                    stage="starting",
                    message="Server startet bereits.",
                    percent=97,
                )
                return False, "Server startet bereits."
            _set_start_progress(
                server.id,
                active=False,
                stage="running",
                message="Server läuft bereits.",
                percent=100,
            )
            return False, "Server läuft bereits."
        blocked_statuses = {"starting", "provisioning", "backup_running"}
        if server.status in blocked_statuses or (
            server.status == "restarting" and not allow_restarting
        ):
            _set_start_progress(
                server.id,
                active=True,
                stage="starting",
                message="Server ist gerade in einem Start-/Wartungsvorgang.",
                percent=10,
            )
            return False, "Server ist gerade in einem Start-/Wartungsvorgang."

        # Waehrend dieser Server gerade als Duplizier-Quelle kopiert wird, darf er nicht starten
        # (sonst sperrt/veraendert er Welt-Dateien und die Kopie wird inkonsistent).
        # Dasselbe beim Entpacken und Hochladen (is_active_duplication_source(server.id)).
        grund = _dateien_in_arbeit(server.id)
        if grund:
            if server.status == "restarting":
                # Er ist schon gestoppt; "restarting" sperrte sonst auch den Start von Hand.
                server.status = "stopped"
                db.add(server)
                db.commit()
            _set_start_progress(
                server.id,
                active=False,
                stage="stopped",
                message=grund,
                percent=0,
            )
            return False, grund

        base_path = Path(server.base_path).expanduser().resolve()
        if not base_path.exists() or not base_path.is_dir():
            server.status = "error"
            db.add(server)
            db.commit()
            _set_start_progress(
                server.id,
                active=False,
                stage="error",
                message="Serverordner existiert nicht.",
            )
            return False, "Serverordner existiert nicht."

        external_pids = find_process_ids_for_server_path(base_path)
        if external_pids:
            server.status = "running"
            db.add(server)
            db.commit()
            pid_preview = ", ".join(str(pid) for pid in external_pids[:3])
            if len(external_pids) > 3:
                pid_preview = f"{pid_preview}, +{len(external_pids) - 3} weitere"
            message = (
                "Serverprozess läuft bereits ausserhalb des Managers "
                f"(PID: {pid_preview})."
            )
            console_service.append_output(server.id, message)
            _set_start_progress(
                server.id,
                active=False,
                stage="running",
                message=message,
                percent=100,
            )
            return False, message

        # Wartungspause [R58]: VOR dem Status "starting" und den Freimarken-Haken. Automatische
        # Starts (Autostart, Sleep-Proxy, Zeitplan, Lobby, /restart, Wiederanlauf) bleiben
        # aus; von Hand spielt wartung_service vorher die Ruecklieferung ein. Eine Absage
        # laesst den Server "stopped" - restart_server hat vorher "restarting" gesetzt, und
        # das sperrte sonst den naechsten Start von Hand.
        from app.services import wartung_service

        if wartung_service.in_wartung(server):
            if von_hand is None:
                von_hand = initiated_by_user_id is not None
            if not von_hand:
                darf, zeilen, satz = False, [], wartung_service.SPERRE
                wartung_service.protokolliere(server, ["Start abgewiesen (automatisch): "
                                                       + satz])
            else:
                _set_start_progress(server.id, active=True, stage="starting",
                                    message="Wartungspause: Rücklieferung wird geprüft ...",
                                    percent=8)
                try:
                    darf, zeilen, satz = wartung_service.vor_dem_start(server)
                except Exception as exc:  # noqa: BLE001 - im Zweifel NICHT starten
                    darf, zeilen = False, []
                    satz = ("Wartungspause: Prüfung gescheitert (" + type(exc).__name__
                            + ") - nicht gestartet.")
                    wartung_service.protokolliere(server, [satz])
            for zeile in zeilen:
                console_service.append_output(server.id, zeile)
            if not darf:
                if server.status in {"restarting", "starting"}:
                    server.status = "stopped"
                    db.add(server)
                    db.commit()
                if satz not in zeilen:
                    console_service.append_output(server.id, satz)
                _set_start_progress(server.id, active=False, stage="stopped", message=satz,
                                    percent=0)
                return False, satz
        # Der Antwort-Faden der Wartungsanzeige haelt den Port: vor JEDEM Start weg, auch wenn
        # der Zustand von Hand geloescht wurde.
        wartung_service.anzeige_aus(server.id)

        if getattr(server, "bleibt_aus", False):
            from app.services import sleep_proxy_service

            sleep_proxy_service.gib_frei(db, server)

        server.status = "starting"
        db.add(server)
        db.commit()

        # Modpack-Imports werden beim ersten Start installiert.
        from app.services import modpack_service, modpack_update_service

        # Riss ein Update mittendrin ab (Manager beendet, Strom weg), kommt zuerst der alte
        # Stand zurueck - sonst startete der Server mit halb getauschten Mods.
        try:
            if modpack_update_service.raeume_vor_dem_start(db, server):
                console_service.append_output(
                    server.id, "Ein abgebrochenes Modpack-Update wurde zurückgenommen - "
                               "der vorige Stand ist wieder da.")
        except Exception as exc:
            server.status = "error"
            db.add(server)
            db.commit()
            message = f"Abgebrochenes Modpack-Update nicht zurückgenommen: {exc}"
            console_service.append_output(server.id, message)
            _set_start_progress(server.id, active=False, stage="error", message=message)
            return False, message

        pending_install = modpack_service.get_pending_install(db, server.id)
        if pending_install is not None:
            _set_start_progress(
                server.id,
                active=True,
                stage="modpack_install",
                message=f"Modpack wird installiert: {pending_install.pack_name}",
                percent=15,
            )
            console_service.append_output(
                server.id,
                f"Modpack-Installation wird vor dem Start ausgeführt: {pending_install.pack_name}",
            )
            try:
                install_result = modpack_service.run_pending_install_for_server(
                    db,
                    server=server,
                    initiated_by_user_id=initiated_by_user_id,
                    vor_start=True,
                )
                if install_result is not None:
                    console_service.append_output(
                        server.id,
                        (
                            "Modpack-Installation abgeschlossen "
                            f"({install_result.installed_count} Inhalte, {install_result.overrides_copied} Overrides)."
                        ),
                    )
                    for note in install_result.notes:
                        console_service.append_output(server.id, f"[modpack] {note}")
                    for warning in install_result.warnings:
                        console_service.append_output(server.id, f"[modpack-warn] {warning}")
                _set_start_progress(
                    server.id,
                    active=True,
                    stage="modpack_install",
                    message="Modpack-Installation abgeschlossen.",
                    percent=35,
                )
            except modpack_update_service.ModpackWartetAufFreigabe as exc:
                console_service.append_output(
                    server.id, f"{exc} Der Server startet mit dem bisherigen Pack.")
            except modpack_update_service.ModpackZurueckgerollt as exc:
                console_service.append_output(
                    server.id, f"Modpack-Update nicht eingespielt: {exc} "
                               "Der Server startet mit dem bisherigen Pack.")
            except Exception as exc:
                server.status = "error"
                db.add(server)
                db.commit()
                message = f"Modpack-Installation vor dem Start fehlgeschlagen: {exc}"
                console_service.append_output(server.id, message)
                _set_start_progress(
                    server.id,
                    active=False,
                    stage="error",
                    message=message,
                )
                return False, message

        # Was im Explorer bei laufendem Server vorgemerkt wurde (Mods, Plugins): jetzt hinein.
        # Vor der Frage nach fehlenden Mods - vielleicht ist die fehlende gerade dabei.
        from app.services import explorer_service

        try:
            for zeile in explorer_service.setze_vorgemerktes_ein(server):
                console_service.append_output(server.id, zeile)
        except Exception as exc:  # noqa: BLE001 - darf den Start nie verhindern
            console_service.append_output(server.id, f"Vorgemerkte Dateien übersprungen: {exc}")

        # Fehlt eine Mod, die das Pack verlangt, startet NIEMAND - auch nicht Autostart,
        # Aufwecken oder Zeitplan. Hier und nicht am Anfang: Oft hat gerade erst die
        # Installation oben festgestellt, dass sie fehlt.
        from app.services import fehlende_service

        satz = fehlende_service.startsperre(db, server)
        if satz:
            server.status = "stopped"
            db.add(server)
            db.commit()
            console_service.append_output(server.id, satz)
            _set_start_progress(server.id, active=False, stage="stopped", message=satz,
                                percent=0)
            return False, satz

        _set_start_progress(
            server.id,
            active=True,
            stage="java_check",
            message="Java-Laufzeit wird vorbereitet ...",
            percent=40,
        )

        def _java_progress(message: str) -> None:
            # Auto-Download der Java-Laufzeit im Konsolen-/Fortschrittsfenster zeigen.
            console_service.append_output(server.id, message)
            _set_start_progress(
                server.id,
                active=True,
                stage="java_install",
                message=message,
                percent=42,
            )

        java_ok, java_message, runtime_env = prepare_server_java_runtime(
            db, server, on_progress=_java_progress
        )
        if not java_ok:
            server.status = "error"
            db.add(server)
            db.commit()
            _set_start_progress(
                server.id,
                active=False,
                stage="error",
                message=java_message,
            )
            return False, java_message
        java_message_clean = (java_message or "").strip()
        if java_message_clean:
            console_service.append_output(server.id, java_message)

        quarantined_mods = _quarantine_known_client_only_mods(base_path)
        if quarantined_mods:
            moved_list = ", ".join(quarantined_mods[:8])
            if len(quarantined_mods) > 8:
                moved_list = f"{moved_list}, +{len(quarantined_mods) - 8} weitere"
            console_service.append_output(
                server.id,
                (
                    "Bekannte Client-only Mods wurden vor dem Start deaktiviert: "
                    f"{moved_list} (mods/_disabled_client_only)."
                ),
            )

        prepared, prepare_message = _prepare_loader_runtime_if_needed(server, base_path, runtime_env)
        if not prepared:
            server.status = "error"
            db.add(server)
            db.commit()
            _set_start_progress(
                server.id,
                active=False,
                stage="error",
                message=prepare_message,
            )
            return False, prepare_message

        # CraftBukkit/Spigot bei Bedarf mit BuildTools bauen (erzeugt die Server-Jar).
        built, build_message = _prepare_buildtools_if_needed(server, base_path, runtime_env)
        if not built:
            server.status = "error"
            db.add(server)
            db.commit()
            _set_start_progress(
                server.id,
                active=False,
                stage="error",
                message=build_message,
            )
            return False, build_message

        # Port-Konflikte automatisch aufloesen + server.properties angleichen
        # (interner Port fuer Sleep-/Gateway-Server, nie der Gateway-Port).
        try:
            from app.services import server_service

            for note in server_service.prepare_ports_before_start(db, server):
                if note:
                    console_service.append_output(server.id, note)
        except Exception as exc:  # noqa: BLE001 - Start nicht am Port-Abgleich scheitern lassen
            console_service.append_output(server.id, f"Port-Abgleich übersprungen: {exc}")

        # Velocity-Backend? Dann Modern Forwarding SCHREIBEN (online-mode=false,
        # loopback, paper-global velocity+secret). Sonst Alt-Reste aus der Velocity-Zeit
        # bereinigen (online-mode=true, oeffentlicher Bind), damit Nicht-Backends und
        # Modded-Transfer-Ziele nicht faelschlich auf loopback stranden.
        try:
            from app.services import app_setting_service, server_service

            _net_mode = app_setting_service.get_network_mode(db)
            if server_service.is_velocity_backend(server, network_mode=_net_mode):
                _secret = app_setting_service.ensure_velocity_forwarding_secret(db)
                # Modus global aus den Backends ableiten (legacy sobald ein Spigot/Bukkit dabei ist).
                _fwd_mode = server_service.velocity_forwarding_mode(db)
                for note in server_service.apply_velocity_backend_forwarding(
                    server, _secret, mode=_fwd_mode):
                    if note:
                        console_service.append_output(server.id, note)
            else:
                for note in server_service.cleanup_velocity_leftovers(server):
                    if note:
                        console_service.append_output(server.id, note)
        except Exception as exc:  # noqa: BLE001
            console_service.append_output(server.id, f"Velocity-Forwarding übersprungen: {exc}")

        # Transfer-Plugin (MCSMLobby) auf den frischesten Stand bringen - jetzt ist der
        # Server aus, das Jar also nicht gesperrt. So zieht ein Deploy per Neustart
        # (Jar + config mit aktuellen Sleep-Flags/ping_port).
        try:
            from app.services import lobby_service

            lobby_service.refresh_plugin_for_server(db, server)
        except Exception:  # noqa: BLE001
            pass

        # Nach einem Update: das neue Freimarken-Plugin und neue Rollenrechte.
        try:
            from app.services import freimarken_einrichtung_service

            for zeile in freimarken_einrichtung_service.vor_dem_start(db, server):
                console_service.append_output(server.id, zeile)
        except Exception as exc:  # noqa: BLE001 - darf den Start nie verhindern
            console_service.append_output(
                server.id, f"Freimarken-Plugin nicht aktualisiert: {type(exc).__name__}")

        # Live-Start automatisch [E41]: Bauseite (bei geaenderter Lieferung) und neue bzw.
        # ausgemusterte config-Schluessel - NACH dem Jar, denn beide lesen dessen Vorgabe.
        # Ein eigener Haken: vor_dem_start oben endet frueh, wenn das Jar schon stimmt.
        try:
            from app.services import live_start_service

            for zeile in live_start_service.vor_dem_start(db, server):
                console_service.append_output(server.id, zeile)
        except Exception as exc:  # noqa: BLE001 - darf den Start nie verhindern
            console_service.append_output(
                server.id, f"Live-Start-Automatik übersprungen: {type(exc).__name__}")

        # Die Karte (BlueMap) eines Freimarken-Servers: fehlt sie, kommt sie jetzt von
        # Modrinth (geheftete Fassung), und ihre Dateien werden gesetzt - der Server ist aus.
        try:
            from app.services import bluemap_service

            bluemap_service.vor_dem_start(db, server)
        except Exception:  # noqa: BLE001
            pass

        # Betrieb eines Freimarken-Servers [40a-2/3]: log-ips und Paper-Anti-Xray,
        # je nach Schalter im Manager (Freimarken -> Start und Wartung). Der Server ist aus.
        try:
            from app.services import betrieb_service

            for zeile in betrieb_service.vor_dem_start(db, server):
                console_service.append_output(server.id, zeile)
        except Exception:  # noqa: BLE001 - darf den Start nie verhindern
            pass

        # Gateway-Netzwerk: Server transfer-bereit machen (accept-transfers=true), damit
        # eine Transfer-Lobby (1.20.5+) Spieler direkt hierher schicken kann. Harmlos
        # fuer aeltere Versionen (unbekannte Property wird ignoriert).
        try:
            from app.services import app_setting_service, server_service

            if getattr(server, "gateway_enabled", False) and (
                app_setting_service.get_network_mode(db) in ("gateway", "velocity")
            ):
                server_service.enable_accept_transfers(server)
        except Exception as exc:  # noqa: BLE001
            console_service.append_output(server.id, f"Transfer-Bereitschaft übersprungen: {exc}")

        # Minecrafts eigenes Pausieren abschalten - der Manager hat seinen eigenen
        # Schlafmodus. Eine Pause laesst den Port offen: der Server gilt ueberall als
        # erreichbar und nimmt trotzdem niemanden mehr auf.
        try:
            from app.services import server_service as _srv

            if _srv.disable_server_pause(server):
                console_service.append_output(
                    server.id,
                    "Minecrafts 'pause-when-empty' abgeschaltet - der Schlafmodus des "
                    "Managers übernimmt das (eine Pause lässt den Port offen und "
                    "blockiert stattdessen den Beitritt).")
        except Exception as exc:  # noqa: BLE001 - darf den Start nie verhindern
            console_service.append_output(server.id, f"Pause-Einstellung übersprungen: {exc}")

        # Managerweite Zugriffslisten durchsetzen. GENAU HIER, weil der Server noch
        # aus ist: Minecraft liest ops.json/whitelist.json/banned-*.json beim
        # Hochfahren und schreibt sie spaeter selbst - waehrend des Betriebs
        # geaenderte Eintraege wuerden wieder ueberschrieben.
        try:
            from app.services import global_access_service

            for hinweis in global_access_service.auf_server_anwenden(db, server):
                console_service.append_output(server.id, hinweis)
        except Exception as exc:  # noqa: BLE001 - darf den Start nie verhindern
            console_service.append_output(
                server.id, f"Managerweite Zugriffslisten übersprungen: {exc}"
            )

        _set_start_progress(
            server.id,
            active=True,
            stage="launch",
            message="Startbefehl wird vorbereitet ...",
            percent=96,
        )
        try:
            command = _command_for_server(server, base_path)
        except ValueError as exc:
            server.status = "error"
            db.add(server)
            db.commit()
            _set_start_progress(
                server.id,
                active=False,
                stage="error",
                message=str(exc),
            )
            return False, str(exc)

        use_pushd = _is_unc_path(base_path)

        log_file_path = _create_session_log_file(server.id)
        try:
            process = subprocess.Popen(
                command,
                cwd=None if use_pushd else str(base_path),
                env=runtime_env,
                stdin=subprocess.PIPE,
                stdout=subprocess.PIPE,
                stderr=subprocess.STDOUT,
                text=True,
                encoding="utf-8",
                errors="replace",
                creationflags=_build_creation_flags(),
                bufsize=1,
            )
        except Exception as exc:
            server.status = "error"
            db.add(server)
            db.commit()
            _set_start_progress(
                server.id,
                active=False,
                stage="error",
                message=f"Start fehlgeschlagen: {exc}",
            )
            return False, f"Start fehlgeschlagen: {exc}"

        with _PROCESS_LOCK:
            _PROCESS_REGISTRY[server.id] = ManagedProcess(
                process=process,
                log_file_path=str(log_file_path),
                started_at=datetime.now(timezone.utc),
                max_players=_read_max_players_from_server_properties(server.base_path),
            )
        try:
            explorer_service.neustart_getan(db, server.id)
        except Exception:  # noqa: BLE001 - nur der Hinweis bliebe stehen
            db.rollback()

        stream_thread = Thread(
            target=_stream_output,
            # Der Serverordner fuer die ops.json: /restart im Spiel nur von einem Op.
            args=(server.id, process, log_file_path, base_path),
            daemon=True,
            name=f"server-{server.id}-stdout",
        )
        stream_thread.start()

        audit_service.log_action(
            db,
            action="server.start",
            user_id=initiated_by_user_id,
            server_id=server.id,
            details=f"pid={process.pid}",
        )
        console_service.append_output(server.id, "Serverprozess gestartet, warte auf Initialisierung ...")
        message = "Serverprozess gestartet, Initialisierung läuft."
        if java_message_clean:
            message = f"{message} {java_message_clean}"
        _set_start_progress(
            server.id,
            active=True,
            stage="starting",
            message=message,
            percent=97,
        )
        return True, message
    finally:
        with _START_LOCK:
            _START_SLOTS.discard(server.id)


def _send_server_message(server: Server, message: str) -> None:
    """Eine Zeile in den Chat des Servers - GEGLAETTET, nicht abgewiesen.

    Die Warnung kommt aus einem Formularfeld (``warning_message`` an
    ``POST /servers/{id}/restart``) und aus einem Zeitplan-Job. Gesendet wird sie mit
    ``initiated_by_user_id=None`` und damit unter ``system_fallback=True`` - der Manager
    handelt aus sich heraus, und ``_darf_befehl`` prueft dann KEINE Rolle. Ein
    Zeilenumbruch in dieser Warnung waere darum ein Befehl mit Konsolenrechten, den
    niemand geprueft hat, und bei 300 Sekunden Vorlauf zehnmal je Neustart [Fund
    22.11.2026].

    GEGLAETTET und nicht abgewiesen: Eine Warnung ist eine Chatzeile und soll ankommen.
    Wuerde ``send_console_command`` sie wegen des Umbruchs verweigern, bliebe die Warnung
    stumm aus - und die Spieler stehen ohne Vorankuendigung im Neustart.
    """
    geglaettet = " ".join(str(message or "").split())
    if not geglaettet:
        return
    with SessionLocal() as db:
        send_console_command(db, server, f"say {geglaettet}",
                             initiated_by_user_id=None)


def _warn_checkpoints(delay_seconds: int) -> list[int]:
    markers = [300, 120, 60, 30, 10, 5, 4, 3, 2, 1]
    return [value for value in markers if 0 < value < delay_seconds]


def _claim_restart_slot(server_id: int) -> Event | None:
    with _RESTART_LOCK:
        if server_id in _PENDING_RESTARTS:
            return None
        event = Event()
        _PENDING_RESTARTS[server_id] = event
        return event


def _release_restart_slot(server_id: int, token: Event) -> None:
    with _RESTART_LOCK:
        current = _PENDING_RESTARTS.get(server_id)
        if current is token:
            _PENDING_RESTARTS.pop(server_id, None)


def _restart_worker(
    server_id: int,
    token: Event,
    initiated_by_user_id: int | None,
    delay_seconds: int,
    warning_message: str,
    source: str,
) -> None:
    try:
        with SessionLocal() as db:
            server = db.get(Server, server_id)
            if server is None:
                return

            if delay_seconds > 0:
                _send_server_message(server, warning_message.format(seconds=delay_seconds))
                checkpoints = set(_warn_checkpoints(delay_seconds))
                for seconds_left in range(delay_seconds - 1, -1, -1):
                    if token.is_set():
                        return
                    sleep(1)
                    if seconds_left in checkpoints:
                        _send_server_message(server, warning_message.format(seconds=seconds_left))
            elif warning_message.strip():
                _send_server_message(server, warning_message.format(seconds=0))

        if token.is_set():
            return

        with SessionLocal() as db:
            server = db.get(Server, server_id)
            if server is None:
                return
            restart_server(db, server, initiated_by_user_id)
            audit_service.log_action(
                db,
                action="server.restart_requested",
                user_id=initiated_by_user_id,
                server_id=server_id,
                details=f"source={source} delay={delay_seconds}",
            )
    finally:
        _release_restart_slot(server_id, token)


def queue_restart(
    db: Session,
    server: Server,
    initiated_by_user_id: int | None,
    *,
    delay_seconds: int = 0,
    warning_message: str | None = None,
    source: str = "manual",
) -> tuple[bool, str]:
    safe_delay = max(0, int(delay_seconds))
    grund = _dateien_in_arbeit(server.id) if not safe_delay else ""
    if grund:
        return False, grund
    template = (warning_message or "").strip()
    if safe_delay > 0 and not template:
        template = "Server restartet in {seconds} Sekunden."

    token = _claim_restart_slot(server.id)
    if token is None:
        return False, "Es ist bereits ein Neustart geplant."

    worker = Thread(
        target=_restart_worker,
        args=(server.id, token, initiated_by_user_id, safe_delay, template, source),
        daemon=True,
        name=f"server-{server.id}-restart",
    )
    worker.start()

    if safe_delay > 0:
        return True, f"Neustart geplant in {safe_delay} Sekunden."
    return True, "Neustart wird ausgeführt."


def request_restart_by_server_id(
    server_id: int,
    *,
    initiated_by_user_id: int | None,
    delay_seconds: int = 0,
    warning_message: str | None = None,
    source: str = "manual",
) -> tuple[bool, str]:
    with SessionLocal() as db:
        server = db.get(Server, server_id)
        if server is None:
            return False, "Server nicht gefunden."
        return queue_restart(
            db,
            server,
            initiated_by_user_id,
            delay_seconds=delay_seconds,
            warning_message=warning_message,
            source=source,
        )


# Konsolenbefehle, die Rechte VERGEBEN oder Zugangssperren aufheben. Sie duerfen nur von
# Admins ausgefuehrt werden - ein Moderator darf einen Server steuern, aber nicht
# bestimmen, wer Operator wird oder wer wieder hereinkommt.
#
# ``pardon-ip`` steht mit dabei, weil es dieselbe Tat fuer IP-Sperren ist; eine Regel, die
# nur ``pardon`` nennt, waere mit einem Bindestrich umgehbar.
RECHTE_BEFEHLE = frozenset({"op", "deop", "pardon", "pardon-ip"})

# ``whitelist`` ist nur in einer Form gesperrt: "off" oeffnet den Server fuer alle.
# Hinzufuegen und Nachsehen bleibt Moderatorenarbeit.
WHITELIST_GESPERRT = frozenset({"off"})

# Die beiden Stufen, die ein Befehl verlangen kann.
STUFE_ADMIN = "admin"
STUFE_SUPER_ADMIN = "super_admin"

# Konsolenbefehle, die GELD oder BESITZ eines Spielers aendern - sie sind auch einem
# ADMIN verwehrt. [22.11.2026]
#
# Warum eine zweite Stufe und nicht RECHTE_BEFEHLE: Dort steht, was Rechte vergibt oder
# eine Sperre aufhebt, und das darf ein Admin. Plan 12a.4 stellt Geld- und
# Besitzkorrekturen ausdruecklich auf Super-Admin, und der Grund ist der Schaden: Eine
# Buchung aendert, was einem Spieler gehoert, und eine Freigabe nimmt es ihm weg.
#
# Gefunden wurde die Luecke am Weg dorthin: ``can_control_server`` genuegt schon mit
# ``can_restart`` ODER ``can_console`` ODER ``can_manage``
# (app/services/server_service.py). Ohne diese Liste war ein Neustart-Recht an einem
# Freimarken-Server ein Gelddruckrecht.
#
# DAS KUERZEL STEHT MIT DABEI: Der Befehlsbaum ``/freimarken`` ist auch als ``/fm``
# angemeldet (FreimarkenPlugin.java, register(..., List.of("fm"))). Eine Regel, die nur
# "freimarken" nennt, waere mit ``/fm geld`` umgehbar - derselbe Grund, aus dem
# ``pardon-ip`` neben ``pardon`` steht.
#
# JEDER SCHLUESSEL IST EINE ECHTE WURZEL: das Wort, das in ``Commands.literal(...)`` an
# der Spitze des Baums steht, oder ein Zweitname aus ``List.of(...)`` daneben. Die
# Sprachdatei liefert dort nur die BESCHREIBUNG (``sprache.wort(BundSatz.BEFEHL_...)``),
# nicht den Namen. Darunter steht je Zweig das zweite Wort. Die Tafel
# ``test_die_tafel_sitzt_an_den_echten_wurzeln`` liest beides aus dem Quelltext des
# Plugins nach. Dieselbe blinde Stelle wie ``braucht_admin`` bleibt: ein Befehl in
# einer Datapack-Funktion.
#
# "goldgeld" steht seit dem 23.11.2026 daneben, und es ist der wichtigere der beiden:
# 1 Goldmark ist 800 Mark (Plan 8.1). Ein Zweig, der hier fehlt, ist kein kleineres Loch
# als "geld", sondern ein achthundertmal groesseres.
#
# "team" seit dem 26.11.2026, und es war das groesste der Loecher: Wer Konsolenrecht
# hat, aber kein Super-Admin ist, tippte "team gib <sich> verwalter" und hatte danach
# freimarken.besitz - also genau die Vollmacht, die der Zweig "besitz" hier schuetzt.
# IM SPIEL traegt derselbe Weg ZWEI Riegel (das Recht freimarken.team.vergeben, und das
# Teambuch vergibt eine Rolle nur an jemanden, der JEDES ihrer Rechte selbst hat). An
# der Konsole traegt er keinen: TeamBefehle.rechteVon gibt fuer sie null, "darf alles".
#
# /team IST EINE EIGENE WURZEL (TeamBefehle.ARGUMENT, ohne Zweitnamen angemeldet) und
# kein Zweig von /freimarken. Bis zum 29.11.2026 stand der Eintrag unter "freimarken":
# Gesperrt war damit nur "freimarken team gib", eine Zeile, auf die Paper "Unknown
# command" antwortet - die echte Form ging frei an die Konsole. Gesperrt sind GIB und
# NIMM; "team", "team zeigen" und "team rollen" zeigen nur. Das Vanilla-/team
# (``minecraft:team add`` und so weiter) kennt weder gib noch nimm und bleibt frei; der
# Namensraum wird ohnehin abgeschnitten, ``freimarken:team gib`` ist also gesperrt.
#
# JE ZWEIG SEIN EIGENER GRUND: Der Grund stand bis zum 26.11.2026 fest formuliert als
# "aendert Geld oder Besitz eines Spielers". Fuer team ist das falsch, und eine Absage
# mit dem falschen Grund schickt den Betreiber an die falsche Stelle.
_GRUND_TEAM = ("vergibt Teamrollen und damit Rechte - über eine Verwalterrolle"
               " auch freimarken.besitz")
SUPER_ADMIN_ZWEIGE: dict[str, dict[str, str]] = {
    "team": {"gib": _GRUND_TEAM, "nimm": _GRUND_TEAM},
    "freimarken": {
        "geld": "ändert das Guthaben eines Spielers",
        "goldgeld": ("ändert das Goldguthaben eines Spielers - eine Goldmark"
                     " ist 800 Mark"),
        "besitz": "verschiebt fremdes Eigentum",
        # FREISCHALTUNG [29.11.2026]: der Weg des Shops. "gold" bucht Goldmark auf ein
        # Konto, "gutschein" legt einen einloesbaren Code an - beides Geld, nur ohne
        # Gegenbuchung im Spiel. Das Plugin laesst den Zweig zwar nur von der Konsole
        # zu, aber an die Konsole kommt ueber den Manager jeder mit Konsolenrecht.
        "freischaltung": ("schaltet eine Shop-Bestellung frei - bucht Goldmark auf ein"
                          " Konto oder legt einen einlösbaren Gutschein an"),
        # GESCHENK [24.12.2026]: die Nachricht an den Empfaenger eines Shop-Kaufs. Name und
        # Text kommen aus der Zeile - offen koennte jeder mit Konsolenrecht einem Spieler
        # etwas im Namen eines anderen schreiben.
        "geschenk": ("schreibt einem Spieler eine Shop-Nachricht im Namen eines"
                     " anderen"),
        # MITGLIEDSRECHTE [09.12.2026, Teil 8 P1]: der Weg des Shops, des Handeintrags und
        # der Ruecknahme. Er setzt Zuschlaege, Premiumwelten und die Mitgliedsstufe -
        # bezahlte Leistung, also Sache des Super-Admins wie die Freischaltung.
        "mitglied": ("setzt Mitgliedsrechte eines Spielers - Zuschläge, Mitgliederwelt"
                     " und Stufe, also bezahlte Leistung"),
    },
}
# Das Kuerzel traegt dieselben Zweige. EINE Quelle und keine zweite Liste: Zwei
# Abschriften laufen auseinander, und dann ist ein Weg offen, den niemand sucht.
SUPER_ADMIN_ZWEIGE["fm"] = SUPER_ADMIN_ZWEIGE["freimarken"]

# GANZE WURZELN, die Sache des Super-Admins sind [01.12.2026, Entscheidung des
# Betreibers].
#
# LuckPerms vergibt BELIEBIGE Rechte: "lp user <sich> permission set * true" oder
# "... set freimarken.besitz true" ist genau die Vollmacht, die die Zweige oben
# schuetzen. Bis zu diesem Tag stand lp in keiner Liste - ein Moderator mit blossem
# Neustartrecht gab sich ueber die Konsole jedes Recht. Gesperrt ist die GANZE Wurzel,
# auch das Lesen (info, permission check): eine Ausnahme fuer lesende Zweige waere mehr
# Bau und weniger dicht.
#
# Alle Namen, unter denen LuckPerms sich anmeldet: luckperms und die Zweitnamen lp, perm,
# perms, permission, permissions. Den Namensraum (luckperms:lp) schneidet
# _befehl_wortfolge ab.
#
# EINE EIGENE TAFEL und keine Eintraege in SUPER_ADMIN_ZWEIGE: Dort ist jeder Schluessel
# eine Wurzel des Freimarken-Plugins, und test_die_tafel_sitzt_an_den_echten_wurzeln
# liest das im Quelltext des Plugins nach.
#
# Der Manager selbst sendet KEINE lp-Zeilen mehr [09.12.2026, Teil 8 P1]: Das Plugin
# fuehrt die Mitgliedsrechte selbst (Zweig "freimarken mitglied" oben). Die Sperre bleibt,
# denn ein installiertes LuckPerms vergaebe weiter beliebige Rechte.
_GRUND_LUCKPERMS = "vergibt über LuckPerms beliebige Rechte - auch freimarken.besitz -"
SUPER_ADMIN_WURZELN: dict[str, str] = {
    name: _GRUND_LUCKPERMS
    for name in ("luckperms", "lp", "perm", "perms", "permission", "permissions")}


# DER RUECKWEG DES BLOCKBUCHS IST ADMIN-SACHE [12.12.2026, Entscheidung des Betreibers]:
# Ein Moderator SUCHT im Blockbuch, zurueckrollen darf nur ein Admin. Die Rueckrollung
# setzt Bloecke und Truheninhalte, ohne zu fragen, wem sie gehoeren. Im Spiel traegt das
# ein eigenes Recht (freimarken.blockbuch.zurueck, default op); an der Konsole traegt es
# keins - und an die Konsole kommt ueber den Manager jeder mit Konsolenrecht. Die
# Manager-Seite des Blockbuchs sendet ueber denselben Weg, also gilt diese Regel auch dort.
#
# DREI WORTE und eine eigene Tafel: "blockbuch" allein ist die SUCHE und bleibt frei,
# erst "blockbuch zurueck" greift ein. SUPER_ADMIN_ZWEIGE ist die falsche Stufe, und ihre
# Schluessel liest test_die_tafel_sitzt_an_den_echten_wurzeln als Wurzeln nach.
ADMIN_UNTERZWEIGE: dict[str, dict[str, dict[str, str]]] = {
    "freimarken": {"blockbuch": {"zurueck": ("rollt Blöcke und Truheninhalte in einem"
                                             " Bereich zurück")}},
}
ADMIN_UNTERZWEIGE["fm"] = ADMIN_UNTERZWEIGE["freimarken"]

# Dateien im Serverhauptordner, die Minecraft beim Start liest. Wer sie schreibt, tut
# dasselbe wie mit dem Konsolenbefehl daneben - nur dauerhaft und ueber einen Neustart
# hinweg. Zugeordnet wird deshalb der BEFEHL und nicht ein eigener Grund: eine zweite
# Liste wuerde irgendwann von RECHTE_BEFEHLE abweichen, und dann ist wieder ein Weg offen.
RECHTE_DATEIEN = {
    "ops.json": "op",
    "banned-players.json": "pardon",
    "banned-ips.json": "pardon-ip",
}

# Der Schalter in server.properties, der die Whitelist abschaltet.
WHITELIST_SCHALTER = "white-list"


def _dateiname_im_hauptordner(relativer_pfad: str) -> str:
    """Der Dateiname, wenn die Datei direkt im Serverordner liegt - sonst leer.

    Minecraft liest nur ``<Serverordner>/ops.json``. Eine ``backups/ops.json`` oder eine
    Plugin-Datei gleichen Namens vergibt keine Rechte und wird deshalb nicht gesperrt.
    """
    pfad = (relativer_pfad or "").replace("\\", "/").strip()
    while pfad.startswith("./"):
        pfad = pfad[2:]
    pfad = pfad.strip("/")
    if not pfad or "/" in pfad:
        return ""
    # [R50] Windows legt "ops.json." und "ops.json::$DATA" als ops.json ab. Fehlt die
    # Datei noch, kann resolve() den Namen nicht auf den Langnamen bringen - darum hier
    # dieselbe Schreibweisen-Regel wie bei der Geheimnisdatei.
    return pfad.split(":", 1)[0].rstrip(". ").lower()


def datei_braucht_admin(relativer_pfad: str) -> str:
    """Ist diese Datei der dauerhafte Weg zu op/deop/pardon? Rueckgabe: der Grund, sonst "".
    """
    befehl = RECHTE_DATEIEN.get(_dateiname_im_hauptordner(relativer_pfad))
    return braucht_admin(befehl) if befehl else ""


def _whitelist_wert(inhalt: str) -> str:
    """Der Wert von white-list, so wie Minecraft ihn liest (Javas Regeln, der LETZTE
    Eintrag gilt, "white-list: true" zaehlt mit) - klein, aber NICHT gestutzt: Java
    nimmt Zwischenraum am Ende in den Wert, und "true " ist fuer Boolean.valueOf falsch."""
    from app.services import properties_service

    return (properties_service.werte_aus_text(inhalt).get(WHITELIST_SCHALTER) or "").lower()


def whitelist_wird_abgeschaltet(relativer_pfad: str, alt: str, neu: str) -> str:
    """Schaltet diese Aenderung an server.properties die Whitelist ab?

    Nicht die Datei als Ganzes ist Admin-Sache - ``motd`` darf jeder Moderator aendern.
    Admin-Sache ist genau der Uebergang von an nach aus, also dasselbe wie
    ``whitelist off``. Ein fehlender Schluessel zaehlt als aus (so liest es Minecraft),
    damit auch das Loeschen der Datei erkannt wird.
    """
    if _dateiname_im_hauptordner(relativer_pfad) != "server.properties":
        return ""
    # Vorsichtig in beide Richtungen: "an" war es schon mit Rand, "an" bleibt es nur ohne.
    if _whitelist_wert(alt).strip() != "true" or _whitelist_wert(neu) == "true":
        return ""
    return braucht_admin("whitelist off")


def _befehl_wortfolge(command: str) -> list[str]:
    """Den Befehl in Kleinbuchstaben zerlegen, ohne Schraegstrich und Namensraum.

    Minecraft nimmt ``/op X``, ``op X`` und auf Paper auch ``minecraft:op X`` - alle drei
    sind dieselbe Tat. Ohne das Abschneiden des Namensraums waere die Sperre mit einem
    Praefix umgehbar.

    Der Schraegstrich faellt an JEDEM Wort, nicht nur am ersten: Ein weitergereichter
    Befehl (``sudo X /op Y``, ``sudo X c:/op Y`` - ein Chat mit "/" ist wieder ein
    Befehl) beginnt mitten in der Zeile, und die Sperre fragt ihn dort.
    """
    roh = (command or "").strip().lstrip("/")
    teile = roh.split()
    return [t.split(":")[-1].lstrip("/").lower() for t in teile]


# Befehle, die hinter ``run`` einen weiteren Befehl ausfuehren. Gezaehlt am Paper-Jar
# 26.3: Ein Zeichenketten-Literal "run" tragen dort nur ExecuteCommand, ReturnCommand,
# TestCommand und LevelTicks. ``test run`` startet Spieltests und keinen Befehl,
# LevelTicks ist ein Name im Profiler - Weiterleiter sind also genau diese zwei.
# ``return run`` (Vanilla seit 1.20.3) leitet an die Wurzel weiter und behaelt die
# Quelle: An der Konsole ist der Absender danach weiter die Konsole.
_WEITERLEITER = frozenset({"execute", "return"})

# Befehle von PLUGINS, die einen weiteren Befehl ausfuehren - als ein Spieler. Der Wert
# ist die Stelle, an der der weitergereichte Befehl beginnt [01.12.2026, Punkt 26]:
#
#   sudo <spieler> <befehl ...>        EssentialsX, Zweitname esudo
#   cmi sudo <spieler> <befehl ...>    CMI
#
# "sudo Owner op Me" laesst den Spieler Owner "op Me" ausfuehren, und ist er Operator,
# wirkt es. Bis zu diesem Tag sah die Sperre nur Wort 1 und 2 und liess die Zeile durch.
# Der weitergereichte Befehl wird mit DERSELBEN Regel geprueft, auch wenn er wieder
# weiterreicht ("sudo X execute as @a run op Y", "sudo X sudo Y op Z"). EssentialsX
# liest "c:" davor als Chatnachricht, und ein Chat mit "/" ist wieder ein Befehl - das
# "c:" faellt mit dem Namensraum, der Schraegstrich in _befehl_wortfolge. Eine
# Chatnachricht "c:op leute" wird dabei wie "op leute" gelesen; lieber eine Zeile zu
# viel abgewiesen als eine zu wenig.
#
# Weiterleiter von Plugins, die hier nicht stehen, sieht die Sperre nicht - dieselbe
# blinde Stelle wie eine Datapack-Funktion.
_PLUGIN_WEITERLEITER: dict[tuple[str, ...], int] = {
    ("sudo",): 2,
    ("esudo",): 2,
    ("cmi", "sudo"): 3,
}


def stufe_fuer_befehl(command: str) -> tuple[str, str]:
    """Welche Stufe dieser Befehl verlangt und warum. Rueckgabe: ("", "") heisst: keine.

    Geprueft wird das erste Wort UND, wenn es ein Weiterleiter ist (``_WEITERLEITER``:
    ``execute`` und ``return``), die Stelle hinter JEDEM ``run`` - damit weder
    ``execute as @a run op X`` noch ``return run op X`` an der Sperre vorbeikommt,
    auch nicht verschachtelt (``return run execute as @a run op X``). Ebenso die Stelle,
    an der ein Plugin-Weiterleiter (``_PLUGIN_WEITERLEITER``: ``sudo X op Y``) seinen
    Befehl beginnen laesst - mit derselben Regel, also auch dort wieder Weiterleiter.
    Der Namensraum (``minecraft:return``) ist da schon abgeschnitten. Was NICHT erkannt
    wird: ein Befehl, der ueber eine Datapack-Funktion ausgefuehrt wird
    (``function ns:tut_was``) - dort steht der eigentliche Befehl in einer Datei und ist
    von hier aus nicht sichtbar -, und der Weiterleiter eines Plugins, das in
    ``_PLUGIN_WEITERLEITER`` fehlt.

    Zwei Stufen an EINER Stelle: ``STUFE_ADMIN`` fuer alles, was Rechte vergibt oder eine
    Sperre aufhebt, ``STUFE_SUPER_ADMIN`` fuer Geld, Besitz und LuckPerms. Die staerkere
    gewinnt - geprueft wird sie zuerst, damit ein Befehl, der in beide Listen geriete,
    nicht versehentlich die schwaechere Antwort bekommt.
    """
    worte = _befehl_wortfolge(command)
    if not worte:
        return "", ""

    def _pruefe(wort: str, danach: str | None, drittes: str | None) -> tuple[str, str]:
        grund_wurzel = SUPER_ADMIN_WURZELN.get(wort)
        if grund_wurzel:
            return STUFE_SUPER_ADMIN, (
                f"'{wort}' {grund_wurzel} und ist Sache des Super-Admins.")
        zweige = SUPER_ADMIN_ZWEIGE.get(wort)
        grund_zweig = (zweige or {}).get(danach or "")
        if grund_zweig:
            return STUFE_SUPER_ADMIN, (
                f"'{wort} {danach}' {grund_zweig} und ist "
                f"Sache des Super-Admins.")
        grund_unter = ((ADMIN_UNTERZWEIGE.get(wort) or {}).get(danach or "")
                       or {}).get(drittes or "")
        if grund_unter:
            return STUFE_ADMIN, (
                f"'{wort} {danach} {drittes}' {grund_unter} und ist Admin-Sache.")
        if wort in RECHTE_BEFEHLE:
            return STUFE_ADMIN, (
                f"'{wort}' vergibt Rechte oder hebt eine Sperre auf und ist "
                f"Admin-Sache.")
        if wort == "whitelist" and (danach or "") in WHITELIST_GESPERRT:
            return STUFE_ADMIN, (
                "'whitelist off' öffnet den Server für alle und ist Admin-Sache.")
        return "", ""

    # Wo ein Befehl beginnt: am Anfang; hinter jedem "run", sobald davor ein
    # Weiterleiter (execute, return) begonnen hat; und an der Stelle, die ein
    # Plugin-Weiterleiter nennt. Hinter "run" wird nur dann gesucht - vorher wurde
    # ueberall danach gesucht, und eine Chatnachricht wie "say wer will run op werden?"
    # war gesperrt, mit der irrefuehrenden Begruendung, sie vergebe Rechte. Bis zum
    # 29.11.2026 stand hier nur "execute": "return run freimarken freischaltung ..."
    # ging damit als freier Befehl an die Konsole.
    #
    # EIN Durchgang von links nach rechts: Jeder weitergereichte Befehl steht rechts von
    # dem, der ihn weiterreicht. Ein rekursiver Abstieg je "run" verdoppelte bei einer
    # Zeile aus lauter "execute run" die Arbeit mit jedem Paar - eine lange Zeile haette
    # den Dienst angehalten.
    anfang = [False] * len(worte)
    anfang[0] = True
    run_leitet_weiter = False
    for i, wort in enumerate(worte):
        if run_leitet_weiter and wort == "run" and i + 1 < len(worte):
            anfang[i + 1] = True
        if not anfang[i]:
            continue
        stufe, grund = _pruefe(wort, worte[i + 1] if i + 1 < len(worte) else None,
                               worte[i + 2] if i + 2 < len(worte) else None)
        if stufe:
            return stufe, grund
        if wort in _WEITERLEITER:
            run_leitet_weiter = True
        for folge, stelle in _PLUGIN_WEITERLEITER.items():
            if tuple(worte[i:i + len(folge)]) == folge and i + stelle < len(worte):
                anfang[i + stelle] = True
    return "", ""


def braucht_admin(command: str) -> str:
    """Verlangt dieser Befehl eine erhoehte Stufe? Rueckgabe: der Grund, sonst "".

    Die Frage der Dateiregel (``datei_braucht_admin``, ``whitelist_wird_abgeschaltet``),
    und sie lautet "darf das nicht jeder". WELCHE Stufe es ist, beantwortet
    stufe_fuer_befehl; ob DIESER Nutzer darf, beantwortet ``_darf_befehl``. Wer einen
    Befehl vorab prueft, fragt dort und nicht hier - mit dem Grund allein und einer
    eigenen Rollenabfrage fragten Zeitplan, KI-Agent und Zugriffsseite bis zum
    01.12.2026 nur "Admin", waehrend die Durchsetzung fuer LuckPerms den Super-Admin
    verlangt.
    """
    return stufe_fuer_befehl(command)[1]


def _darf_befehl(db: Session, user_id: int | None, command: str,
                system_fallback: bool = True) -> str:
    """Darf dieser Nutzer diesen Befehl senden? Rueckgabe: Absage-Text, sonst "".

    Die EINE Absage fuer einen Konsolenbefehl - Zeilenumbruch UND Rechte. Geprueft wird
    hier, nicht in der Oberflaeche: sonst waere die Konsolenseite der Weg an der Sperre
    vorbei, und der KI-Agent haette eine strengere Regel als ein Klick. Die
    Vorpruefungen (Zeitplan beim Anlegen, Vorschlag des KI-Agenten, Zugriffsseite)
    fragen DIESE Funktion mit ``system_fallback=False``, die Durchsetzung
    (``send_console_command``) mit genau der Zeile, die sie schreibt - EINE Regel fuer
    Vorpruefung und Durchsetzung, damit nichts angenommen wird, was spaeter scheitert.
    Bis zum 01.12.2026 stand der Zeilenumbruch nur in der Durchsetzung: Ein Zeitplan-Job
    aus "save-all", Umbruch, "op X" wurde angenommen und scheiterte bei jedem Lauf, und
    der Agent legte ihn als moeglich vor (Gutachten r1 Fund 3).

    ``user_id is None`` bedeutet je nach Aufrufer Verschiedenes, deshalb
    ``system_fallback``:

    * ``True`` - der Manager handelt aus sich heraus (Automatik ohne Nutzerbezug). Er darf.
    * ``False`` - es GAB einen Nutzer, er ist nur nicht bekannt (ein Zeitplan-Job aus der
      Zeit vor der Spalte ``created_by_user_id``). Dann wird abgewiesen. Dass beides
      vorher dasselbe ``None`` war, war das Loch: ein Job mit ``op`` lief als "Manager
      selbst" und umging die Sperre vollstaendig.

    Der Zeilenumbruch gilt fuer beide: Auch der Manager selbst sendet keine zwei Befehle
    in einer Zeile (seine Neustartwarnung glaettet ``_send_server_message`` vorher).
    """
    # EIN BEFEHL IST EINE ZEILE [Fund 22.11.2026].
    #
    # ``send_console_command`` schreibt ``normalized + "\n"`` auf stdin, und der
    # Serverprozess liest seine Konsole ZEILENWEISE. Ein eingebetteter Umbruch ist damit
    # ein zweiter Befehl - und den hat keine Pruefung gesehen: ``_befehl_wortfolge``
    # zerlegt mit ``split()`` ueber jeden Leerraum und ``stufe_fuer_befehl`` beurteilt
    # davon nur die ersten zwei Woerter. ``list\nop Spieler`` kam so an der Admin-Sperre
    # vorbei, ``list\nfreimarken geld X 1000000`` an der Super-Admin-Stufe. Ein
    # Wagenruecklauf allein zaehlt mit: Javas readLine beendet die Zeile auch dort.
    #
    # Der Riegel steht hier und nicht in der Zerlegung: Eine Zerlegung, die jede Zeile
    # einzeln beurteilte, liesse die zweite Zeile trotzdem durch, wenn sie fuer sich
    # erlaubt waere. Ein Formular fuer EINEN Befehl soll keine zwei senden. Gestutzt wird
    # wie in ``send_console_command``: Ein Umbruch am Ende ist kein zweiter Befehl, der
    # Lauf schneidet ihn ab, und die Vorpruefung darf nicht abweisen, was er sendet.
    zeile = (command or "").strip()
    if "\n" in zeile or "\r" in zeile:
        return ("Ein Befehl ist eine Zeile: Diese Eingabe enthält einen Zeilenumbruch "
                "und damit einen zweiten Befehl. Bitte jeden Befehl einzeln eingeben.")
    stufe, grund = stufe_fuer_befehl(command)
    if not stufe:
        return ""
    wort = ("Super-Admin-Rechte" if stufe == STUFE_SUPER_ADMIN else "Admin-Rechte")
    if user_id is None:
        if system_fallback:
            return ""
        return (f"Dafür braucht es {wort}: {grund} Bei diesem Zeitplan-Job ist "
                f"nicht hinterlegt, wer ihn angelegt hat - bitte neu anlegen.")
    from app.core.constants import UserRole
    from app.models.user import User

    person = db.get(User, int(user_id))
    rolle = (getattr(person, "role", "") or "") if person else ""
    erlaubt = ({UserRole.SUPER_ADMIN.value} if stufe == STUFE_SUPER_ADMIN
               else {UserRole.SUPER_ADMIN.value, UserRole.ADMIN.value})
    if rolle in erlaubt:
        return ""
    return f"Dafür braucht es {wort}: {grund}"


def send_console_command(
    db: Session,
    server: Server,
    command: str,
    initiated_by_user_id: int | None,
    *,
    system_fallback: bool = True,
    leise: str = "",
) -> tuple[bool, str]:
    """Eine Zeile an die Konsole des Servers.

    ``leise`` (Spieler-Auskunft, Entwurf 2.2/10.3): Die Zeile traegt eine Nutzlast, die
    nicht ins Buch gehoert - den Antworttext an einen Spieler, Base64URL-kodiert. Mit
    ``leise`` steht im Audit NUR dieser Text (etwa "ki-antwort #17"), das Konsolen-Echo
    zeigt die ersten drei Woerter und "...", und auf die Antwort des Servers wird nicht
    gewartet (sie wird nicht ausgewertet, und der Takt soll nicht je Antwort eine Sekunde
    stehen). Bei 250 Antworten am Tag stuenden sonst die Antworttexte dauerhaft im Audit
    und verdraengten die echten Eintraege. Die Pruefung ``_darf_befehl`` laeuft unveraendert
    mit der vollen Zeile.
    """
    normalized = command.strip()
    if not normalized:
        return False, "Leerer Befehl."
    # Was ins Audit kommt: die Zeile - oder bei ``leise`` nur ihr Kurzname.
    eintrag = str(leise or "").strip()
    buchzeile = eintrag if eintrag else f"command={normalized}"

    # EIN BEFEHL IST EINE ZEILE, und die Rechte: Beides beantwortet ``_darf_befehl`` -
    # dieselbe Funktion, die die Vorpruefungen fragen, hier mit genau der Zeile, die
    # unten auf stdin geht. Eine zweite Pruefung daneben gibt es mit Absicht nicht: Sie
    # machte die eine unpruefbar (Gutachten r1 Fund 3, der Umbruch stand bis zum
    # 01.12.2026 nur hier).
    #
    # Abgewiesen wird ueber denselben Weg wie eine fehlende Rolle, damit der Versuch im
    # Buch steht: Wer das probiert, probiert es nicht aus Versehen.
    absage = _darf_befehl(db, initiated_by_user_id, normalized,
                          system_fallback=system_fallback)
    if absage:
        audit_service.log_action(
            db, action="server.console_command_denied",
            user_id=initiated_by_user_id, server_id=server.id,
            details=buchzeile)
        return False, absage

    if normalized.lower() in {"/restart", "restart"}:
        return queue_restart(
            db,
            server,
            initiated_by_user_id,
            delay_seconds=get_settings().ingame_restart_delay_seconds,
            warning_message=get_settings().ingame_restart_warning_message,
            source="console_command",
        )
    if normalized.lower() in {"/stop", "stop"} and server.status == "running":
        server.status = "stopping"
        db.add(server)
        db.commit()

    with _PROCESS_LOCK:
        managed = _PROCESS_REGISTRY.get(server.id)

    if not managed or managed.process.poll() is not None:
        return False, "Server ist nicht aktiv."
    if not managed.process.stdin:
        return False, "Serverprozess akzeptiert keine Konsolenbefehle."

    # DIE MARKE VOR DEM SENDEN [26.11.2026]. Bis heute meldete diese Funktion
    # "Befehl gesendet", sobald die Zeile in stdin stand - was der Server
    # darauf sagte, sah niemand. Ein "/freimarken geld Ana 5000" mit einem
    # Tippfehler im Namen meldete also ERFOLG, und der Betreiber glaubte, die
    # Korrektur sei gebucht. Genau bei Geld und Besitz ist eine falsche
    # Erfolgsmeldung am teuersten.
    marke = console_service.gezaehlt(server.id)
    try:
        managed.process.stdin.write(normalized + "\n")
        managed.process.stdin.flush()
    except Exception as exc:
        return False, f"Befehl konnte nicht gesendet werden: {exc}"

    if eintrag:
        console_service.append_output(
            server.id, "> " + " ".join(normalized.split()[:3]) + " ...")
    else:
        console_service.append_output(server.id, f"> {normalized}")
    audit_service.log_action(
        db,
        action="server.console_command",
        user_id=initiated_by_user_id,
        server_id=server.id,
        details=buchzeile,
    )
    if eintrag:
        return True, "Gesendet."
    return True, _antwort_abwarten(server.id, marke)


# Wie lange auf die Antwort des Servers gewartet wird, und in welchen Schritten.
#
# Eine Sekunde, weil ein Minecraft-Befehl im Hauptfaden laeuft und dort auf den
# naechsten Takt wartet - 50 ms im Normalfall, mehr unter Last. Laenger zu
# warten hiesse, einen Web-Request fuer eine Antwort anzuhalten, die bei
# stillen Befehlen (say, kick) nie kommt.
ANTWORT_WARTEN_SEKUNDEN = 1.0
ANTWORT_SCHRITT_SEKUNDEN = 0.05
# Nach der ERSTEN neuen Zeile noch so lange nachwarten: Eine Auskunft ist oft
# mehrzeilig (das Blockbuch antwortet mit Kopf und zehn Zeilen), und eine
# Meldung, die nur die erste zeigt, waere irrefuehrend.
ANTWORT_NACHWARTEN_SEKUNDEN = 0.25
# Wie viele Zeilen in die Meldung kommen. Zehn, weil der Manager sie in einem
# Hinweisfeld zeigt; alles weitere steht ohnehin in der Konsolenansicht.
ANTWORT_ZEILEN = 10


def _antwort_abwarten(server_id: int, marke: int) -> str:
    """Was der Server auf den Befehl geantwortet hat - oder dass er schwieg.

    EIN SCHWEIGEN WIRD NICHT ALS ERFOLG VERKAUFT, und das ist der Zweck dieser
    Funktion: Viele Befehle antworten nichts (``say``, ``kick``), und das ist in
    Ordnung - aber ein ``/freimarken geld Ana 5000`` antwortet \"Spieler unbekannt\",
    und bis heute las der Betreiber trotzdem \"Befehl gesendet\". Die Meldung sagt
    darum beides: was kam, und wenn nichts kam, dass das kein Beweis ist.

    Die eigene Zeile ``> befehl`` wird herausgenommen - sie ist die Frage und
    nicht die Antwort."""
    gewartet = 0.0
    while gewartet < ANTWORT_WARTEN_SEKUNDEN:
        sleep(ANTWORT_SCHRITT_SEKUNDEN)
        gewartet += ANTWORT_SCHRITT_SEKUNDEN
        # Die eigene Zeile zaehlt nicht als Antwort: Sie ist selbst eine der
        # gezaehlten, und ohne diese Schwelle waere JEDER Befehl sofort
        # \"beantwortet\".
        if console_service.gezaehlt(server_id) - marke > 1:
            sleep(ANTWORT_NACHWARTEN_SEKUNDEN)
            break
    zeilen = [z for z in console_service.seit(server_id, marke, ANTWORT_ZEILEN)
              if "] > " not in z]
    if not zeilen:
        return ("Gesendet. Der Server hat in einer Sekunde nichts geantwortet -"
                " viele Befehle tun das. Das ist KEIN Beweis, dass es geklappt"
                " hat; was wirklich geschah, steht in der Konsolenansicht.")
    return "Gesendet. Der Server antwortet: " + " | ".join(
        z.split("] ", 1)[-1] for z in zeilen)


def stop_server(
    db: Session,
    server: Server,
    initiated_by_user_id: int | None,
    *,
    force: bool = False,
    graceful_timeout_seconds: float = 12.0,
    for_restart: bool = False,
) -> tuple[bool, str]:
    _cancel_pending_restart(server.id)

    with _PROCESS_LOCK:
        managed = _PROCESS_REGISTRY.get(server.id)

    if not managed:
        terminated = terminate_processes_for_server_path(server.base_path)
        server.status = "restarting" if for_restart else "stopped"
        db.add(server)
        db.commit()
        if terminated > 0:
            audit_service.log_action(
                db,
                action="server.stop_external",
                user_id=initiated_by_user_id,
                server_id=server.id,
                details=f"terminated_processes={terminated}",
            )
            message = f"Externer Serverprozess gestoppt ({terminated} Prozess(e))."
            console_service.append_output(server.id, message)
            _set_start_progress(
                server.id,
                active=False,
                stage="stopped",
                message="Server gestoppt.",
            )
            return True, message
        return True, "Server war nicht aktiv."

    process = managed.process
    if process.poll() is not None:
        _cleanup_process_registry(server.id)
        server.status = "restarting" if for_restart else "stopped"
        db.add(server)
        db.commit()
        return True, "Server war bereits beendet."

    if for_restart:
        if server.status != "restarting":
            server.status = "restarting"
            db.add(server)
            db.commit()
    else:
        if server.status != "stopping":
            server.status = "stopping"
            db.add(server)
            db.commit()

    if not force and process.stdin:
        try:
            process.stdin.write("stop\n")
            process.stdin.flush()
            process.wait(timeout=graceful_timeout_seconds)
        except Exception:
            pass

    if process.poll() is None:
        _terminate_process_tree(process, timeout_seconds=5.0, force=False)
    if process.poll() is None:
        _terminate_process_tree(process, timeout_seconds=5.0, force=True)
    if process.poll() is None:
        try:
            process.kill()
        except Exception:
            pass

    _cleanup_process_registry(server.id)
    server.status = "restarting" if for_restart else "stopped"
    db.add(server)
    db.commit()

    audit_service.log_action(
        db,
        action="server.stop",
        user_id=initiated_by_user_id,
        server_id=server.id,
        details=f"force={force} at={datetime.now(timezone.utc).isoformat()}",
    )
    console_service.append_output(server.id, "Serverprozess gestoppt.")
    _set_start_progress(
        server.id,
        active=False,
        stage="stopped",
        message="Server gestoppt.",
    )
    return True, "Server gestoppt."


def terminate_processes_for_server_path(base_path: Path | str) -> int:
    if psutil is None:
        return 0

    target = _normalize_windows_path_lower(str(Path(base_path).expanduser().resolve())).rstrip("\\")
    if not target:
        return 0

    def _is_related_path(value: str) -> bool:
        normalized = _normalize_windows_path_lower(value).rstrip("\\")
        return normalized == target or normalized.startswith(f"{target}\\")

    def _is_related_cmdline(tokens: list[str]) -> bool:
        if not tokens:
            return False
        joined = _normalize_windows_path_lower(" ".join(tokens))
        return target in joined

    terminated = 0
    for proc in psutil.process_iter(["pid", "cmdline", "cwd"]):
        try:
            if int(proc.info.get("pid") or 0) == os.getpid():
                continue
            cwd_raw = str(proc.info.get("cwd") or "").strip()
            cmdline_tokens = [str(item) for item in (proc.info.get("cmdline") or []) if str(item).strip()]
            if not _is_related_path(cwd_raw) and not _is_related_cmdline(cmdline_tokens):
                continue

            children = proc.children(recursive=True)
            for child in children:
                try:
                    child.terminate()
                except Exception:
                    pass
            try:
                proc.terminate()
            except Exception:
                pass

            _, alive = psutil.wait_procs([*children, proc], timeout=2.5)
            for stuck in alive:
                try:
                    stuck.kill()
                except Exception:
                    pass
            if alive:
                psutil.wait_procs(alive, timeout=1.5)
            terminated += 1
        except Exception:
            continue
    return terminated


def restart_server(db: Session, server: Server, initiated_by_user_id: int | None, *,
                   von_hand: bool | None = None) -> tuple[bool, str]:
    # von_hand nur weiterreichen, wenn gesetzt: Probe-Attrappen von start_server kennen es nicht.
    wie = {} if von_hand is None else {"von_hand": von_hand}
    # VOR dem Stoppen fragen: Danach liesse der Start ihn nicht mehr hoch.
    grund = _dateien_in_arbeit(server.id)
    if grund:
        return False, grund
    server.status = "restarting"
    db.add(server)
    db.commit()
    stopped, message = stop_server(
        db,
        server,
        initiated_by_user_id,
        force=False,
        for_restart=True,
    )
    if not stopped:
        return False, message
    db.refresh(server)
    return start_server(
        db,
        server,
        initiated_by_user_id,
        allow_restarting=True,
        **wie,
    )


def shutdown_all_managed_processes(
    *,
    graceful_timeout_seconds: float = 3.0,
    preserve_for_restart: bool = False,
) -> None:
    with _PROCESS_LOCK:
        server_ids = list(_PROCESS_REGISTRY.keys())
    if not server_ids:
        return

    for server_id in server_ids:
        with SessionLocal() as db:
            server = db.get(Server, server_id)
            if server is None:
                _cleanup_process_registry(server_id)
                continue
            try:
                stop_server(
                    db,
                    server,
                    initiated_by_user_id=None,
                    force=False,
                    graceful_timeout_seconds=graceful_timeout_seconds,
                    for_restart=preserve_for_restart,
                )
            except Exception:
                try:
                    stop_server(
                        db,
                        server,
                        initiated_by_user_id=None,
                        force=True,
                        graceful_timeout_seconds=0.0,
                        for_restart=preserve_for_restart,
                    )
                except Exception:
                    _cleanup_process_registry(server_id)


def get_log_directory_for_server(server_id: int) -> Path:
    return _server_log_dir(server_id)
