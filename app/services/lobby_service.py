"""Auto-Lobby: mit einem Klick einen fertig konfigurierten Gateway-Lobby-Server
anlegen (Paper, stabiles 1.21.x), als Gateway-Default markieren (die blanke Domain
landet dort) und eine ruhige Lobby-Welt setzen.
"""

from __future__ import annotations

import shutil
from dataclasses import dataclass
from pathlib import Path

from sqlalchemy.orm import Session

from app.services import join_match_service, mc_ping

# Kurz genug, damit ein Menue-Klick nicht haengt; lang genug fuer einen lokalen Ping.
_JOIN_CHECK_PING_TIMEOUT = 1.5

# Die Bereitschaftspruefung laeuft in der Lobby-Warteschleife alle 5 s - dort zaehlt
# jede Sekunde doppelt, deshalb knapper als der Ping fuer die Spielerzahlen.
_INTERNAL_PING_TIMEOUT = 1.0

# Fertig kompiliertes Transfer-Plugin (siehe app/assets/lobby_plugin/BUILD.md).
_PLUGIN_ASSET_DIR = Path(__file__).resolve().parents[1] / "assets" / "lobby_plugin"
_PLUGIN_JAR = _PLUGIN_ASSET_DIR / "MCSMLobby.jar"


def _plugin_jar() -> Path:
    """Bevorzugt das vom Manager selbst gebaute Jar (data/plugin-build), sonst das
    mitgelieferte Asset - so wird nach einem Auto-Build die frische Version deployt."""
    try:
        from app.services import plugin_build_service

        return plugin_build_service.preferred_plugin_jar()
    except Exception:  # noqa: BLE001
        return _PLUGIN_JAR

# Item-Palette fuer die GUI (nur Optik) - je nach Servertyp.
_TYPE_MATERIAL = {
    "paper": "PAPER",
    "purpur": "PURPUR_BLOCK",
    "spigot": "GRASS_BLOCK",
    "bukkit": "GRASS_BLOCK",
    "vanilla": "GRASS_BLOCK",
    "forge": "ANVIL",
    "neoforge": "ANVIL",
    "fabric": "LOOM",
    "quilt": "LOOM",
}

# Servertypen, die Bukkit-Plugins laden koennen -> hier laesst sich MCSMLobby (fuer
# /lobby, /server, Kompass) installieren. Vanilla/Forge/Fabric koennen das nicht.
_BUKKIT_TYPES = {"paper", "purpur", "spigot", "bukkit", "folia"}

# Ruhige Lobby-Welt (Flat, kein Kampf/Monster) via server.properties.
_LOBBY_PROPERTIES = {
    "level-type": "minecraft:flat",
    "gamemode": "adventure",
    "force-gamemode": "true",
    "difficulty": "peaceful",
    "spawn-monsters": "false",
    "spawn-animals": "false",
    "pvp": "false",
    "allow-nether": "false",
    "generate-structures": "false",
    "spawn-protection": "16",
    "max-players": "100",
    "motd": "Willkommen in der Lobby",
}


def _latest_stable_lobby_version() -> str:
    """Neueste stabile Paper-1.21.x-Version."""
    try:
        from app.providers.server.paper_provider import PaperProvider

        for entry in PaperProvider().list_versions("release"):
            if str(entry.id).startswith("1.21."):
                return str(entry.id)
    except Exception:  # noqa: BLE001
        pass
    return "1.21.1"


def _newest_stable_version() -> str:
    """Absolut neueste stabile Paper-Version (z.B. 26.2) - fuer die Velocity-Lobby.

    Anders als ``_latest_stable_lobby_version`` NICHT auf 1.21.x beschraenkt: die
    Velocity-Lobby muss die neueste Version sprechen, damit 26.2-Clients nativ landen
    und alle aelteren per ViaBackwards ABWAERTS uebersetzt werden (die reife Richtung)."""
    try:
        from app.providers.server.paper_provider import PaperProvider

        versions = PaperProvider().list_versions("release")  # neueste zuerst
        if versions:
            return str(versions[0].id)
    except Exception:  # noqa: BLE001
        pass
    return _latest_stable_lobby_version()


def _free_gateway_alias(db: Session, preferred: str = "lobby") -> str:
    from app.services import server_service

    if not server_service.gateway_hostname_taken(db, preferred):
        return preferred
    index = 2
    while server_service.gateway_hostname_taken(db, f"{preferred}{index}"):
        index += 1
    return f"{preferred}{index}"


def _write_setup_readme(base_path: Path, member_aliases: list[str]) -> None:
    servers = ", ".join(member_aliases) if member_aliases else "(noch keine weiteren)"
    text = (
        "LOBBY - Gateway-Netzwerk\n"
        "========================\n\n"
        "Diese Lobby ist als Gateway-Default markiert: Verbindungen mit der blanken\n"
        "Domain landen hier. Alle Server laufen parallel und bleiben direkt erreichbar.\n\n"
        "Server erreichen:\n"
        "  - <alias>.<deine-domain>   (über das Gateway zum passenden Server)\n"
        "  - <server-ip>:<port>       (Direktverbindung, parallel)\n\n"
        f"Aktuelle Gateway-Aliase: {servers}\n\n"
        "Begehbare Transfer-Lobby (Plugin MCSMLobby, ab Client 1.20.5):\n"
        "  - Kompass (Rechtsklick) öffnet das Server-Menü\n"
        "  - /server <alias>, /hub, /servers\n"
        "  - Schild bauen: Zeile 1 [server], Zeile 2 = Alias -> Rechtsklick\n"
        "  - Begehbare Portale: plugins/MCSMLobby/config.yml unter 'regions' Quader\n"
        "    (world, min:[x,y,z], max:[x,y,z], target: <alias>) eintragen -> reinlaufen\n"
        "Die Server-Liste im Menü erzeugt der Manager automatisch aus den Aliassen.\n"
    )
    try:
        (base_path / "LOBBY-SETUP.txt").write_text(text, encoding="utf-8")
    except Exception:  # noqa: BLE001
        pass


# Nur die Paper-Familie ist ein Velocity-Backend (loopback hinter dem Proxy) -> Menue-Ziel
# ist der Proxy-Port (forced-host routet) + internes Umschalten per "Connect". Modded-,
# Vanilla- und Spigot-Ziele sind KEINE Backends -> eigenstaendige online-mode-Server, per
# nativem Transfer direkt angesprungen (echte UUID auch bei Direktverbindung).
_BACKEND_TYPES_VELOCITY = {"paper", "purpur", "folia"}


def _ist_velocity_backend(srv) -> bool:
    """Schreibt proxy_service diesen Server als Backend in die velocity.toml?

    Die Antwort MUSS dieselbe sein wie dort (``velocity_backends``), sonst steht in der
    Plugin-Konfiguration ein ``velocity_name``, den Velocity nicht kennt - und ein
    "Connect" darauf verwirft der Proxy wortlos. Genau diese zweite, eigene Regel hat
    gefehlt: der Rueckweg ``/lobby`` setzte den Namen allein anhand des Netzwerkmodus.
    """
    return bool(
        srv is not None
        and str(getattr(srv, "server_type", "") or "").lower() in _BACKEND_TYPES_VELOCITY
        and getattr(srv, "port", None)
    )


def _build_plugin_servers(db: Session, exclude_id: int) -> tuple[list[dict], list[str]]:
    """Server-Eintraege fuer die Plugin-config aus den Gateway-Routen bauen.

    Ziel jeder Verbindung ist die Gateway-Subdomain ``<alias>.<domain>`` auf dem
    Netzwerk-Port - so laeuft der Transfer ueber dasselbe Gateway (jeder Servertyp,
    Direktverbindung + Sleep-Wake bleiben erhalten). ``exclude_id`` ist der Server, auf
    dem das Plugin laeuft (er darf sich nicht selbst im Menue anbieten). Gibt zusaetzlich
    die Namen der Server zurueck, die mangels Domain/Alias uebersprungen wurden.

    WICHTIG: eine **Liste** (jeder Eintrag mit ``key``-Feld), KEINE Map mit Alias als
    Schluessel. Bukkit-YAML behandelt '.' im Schluessel als Pfad-Trenner - ein Alias
    wie ``1.21.11-spigot`` als Map-Key wuerde im Plugin in ``1 -> 21 -> 11-spigot``
    zerfallen und nie geladen. Als Listen-Wert bleibt der Alias intakt.
    """
    from sqlalchemy import select

    from app.models.server import Server as _Server
    from app.services import app_setting_service, gateway_service

    domain = gateway_service.clean_hostname(app_setting_service.get_network_domain(db))
    network_port = app_setting_service.get_network_port(db)
    mode = app_setting_service.get_network_mode(db)

    servers: list[dict] = []
    skipped: list[str] = []
    rows = db.scalars(
        select(_Server).where(_Server.gateway_enabled.is_(True))
    ).all()
    for srv in rows:
        if srv.id == exclude_id:
            continue
        alias = gateway_service.clean_hostname(srv.gateway_hostname)
        # Ohne Port hat das Gateway keine Route (build_gateway_routes ueberspringt
        # portlose Server) -> ein Menue-Eintrag wuerde nur zur Lobby zurueckwerfen.
        if not alias or not domain or not srv.port:
            skipped.append(srv.name)
            continue
        material = _TYPE_MATERIAL.get(str(srv.server_type or "").lower(), "GRASS_BLOCK")
        label = f"&a{srv.name}"
        if srv.mc_version:
            label += f" &7({srv.server_type} {srv.mc_version})"
        is_backend = _ist_velocity_backend(srv)
        if mode == "velocity" and not is_backend:
            target_port = int(srv.port)          # nativer Transfer DIREKT zum Modserver
        else:
            target_port = int(network_port)       # ueber Gateway/Velocity-Proxy
        # Velocity-Backends INTERN umschalten (BungeeCord 'Connect'), NICHT per Client-Transfer:
        # ein Transfer verbindet den Client neu zum online-mode-Proxy -> Re-Auth schlaegt fehl
        # ("target server is in online mode"). velocity_name = Backend-Name in der velocity.toml.
        velocity_name = alias if (mode == "velocity" and is_backend) else ""
        servers.append({
            "id": int(srv.id),                  # fuer die Vorab-Pruefung (Graceful Rejection)
            "key": alias,
            "display": label,
            "host": f"{alias}.{domain}",
            "port": target_port,
            "ping_port": int(srv.port),         # Status-Ping direkt (kein Proxy-Hop)
            "material": material,
            "sleep": bool(srv.sleep_enabled),
            "velocity_name": velocity_name,
        })
    return servers, skipped


def get_menu_servers(db: Session, exclude_id: int | None = None) -> list[dict]:
    """Oeffentliche, DB-getriebene Server-Auswahlliste fuers Lobby-Menue.

    Dieselbe Quelle wie das Java-Lobby-Plugin (``_build_plugin_servers``), damit der
    Python-Universal-Hub UND die Bukkit-Lobby identische Server mit identischen
    Transfer-Zielen (``<alias>.<domain>:<network_port>``) anbieten. ``exclude_id`` laesst
    den eigenen Server aus (None = keinen ausschliessen)."""
    servers, _skipped = _build_plugin_servers(db, exclude_id if exclude_id is not None else -1)
    return servers


def _jar_weicht_ab(quelle: Path, ziel: Path) -> bool:
    """Liegt im Serverordner eine ANDERE Fassung als die aktuelle? Im Zweifel ja."""
    try:
        if not ziel.is_file():
            return True
        if quelle.stat().st_size != ziel.stat().st_size:
            return True
        return quelle.read_bytes() != ziel.read_bytes()
    except OSError:
        return True


def _melde_veraltetes_plugin(db: Session, server) -> None:
    """Ins Protokoll, nicht nur in einen Hinweistext, der im Zweifel niemand liest."""
    try:
        from app.services import audit_service

        audit_service.log_action(
            db, action="lobby.plugin_veraltet", user_id=None,
            server_id=getattr(server, "id", None),
            details=("Das Jar konnte nicht ersetzt werden (Server läuft). Die alte "
                     "Plugin-Fassung bleibt aktiv, bis der Server neu startet - neue "
                     "Felder in der config.yml wirken bis dahin nicht."))
    except Exception:  # noqa: BLE001 - darf den Deploy nie stoeren
        pass


def plugin_ist_veraltet(server) -> bool:
    """Laeuft dieser Server mit einer anderen Plugin-Fassung als der aktuellen?"""
    try:
        quelle = _plugin_jar()
        if not quelle.exists():
            return False
        ziel = Path(server.base_path).expanduser().resolve() / "plugins" / "MCSMLobby.jar"
        if not ziel.is_file():
            return False   # gar nicht installiert ist kein "veraltet"
        return _jar_weicht_ab(quelle, ziel)
    except Exception:  # noqa: BLE001
        return False


def refresh_plugin_for_server(db: Session, server) -> None:
    """Jar **und** config des Transfer-Plugins beim Serverstart auffrischen.

    Wird beim Serverstart aufgerufen - da ist der Server noch aus, das Jar also
    nicht gesperrt. So zieht ein Deploy per Neustart die aktuelle Plugin-Version UND
    eine frische config (Sleep-Flags, ping_port, Struktur), ohne dass der Nutzer erst
    „stoppen -> Sync -> starten" machen muss. Nur fuer bereits installierte
    Gateway-Bukkit-Server; vorhandene ``regions`` bleiben erhalten.
    """
    if not getattr(server, "gateway_enabled", False):
        return
    if str(getattr(server, "server_type", "") or "").lower() not in _BUKKIT_TYPES:
        return
    if not _plugin_jar().exists():
        return
    plugins = Path(server.base_path).expanduser().resolve() / "plugins"
    # Nur auffrischen, wenn das Plugin schon installiert ist -> keinen Plugin-Ordner
    # ungefragt anlegen.
    if not (plugins / "MCSMLobby").exists() and not (plugins / "MCSMLobby.jar").exists():
        return
    try:
        _write_plugin_for_server(
            db,
            server,
            is_lobby=bool(getattr(server, "gateway_is_default", False)),
            lobby_target=_lobby_transfer_target(db),
        )
    except Exception:  # noqa: BLE001 - darf den Start nie stoeren
        pass


def _lobby_transfer_target(db: Session) -> dict | None:
    """Adresse der Default-Lobby fuer ``/lobby`` (``<alias>.<domain>:<network_port>``).

    None, wenn keine Lobby / kein Alias / keine Domain gesetzt ist.
    """
    from sqlalchemy import select

    from app.models.server import Server as _Server
    from app.services import app_setting_service, gateway_service

    lobby = db.scalar(select(_Server).where(_Server.gateway_is_default.is_(True)))
    if lobby is None:
        return None
    alias = gateway_service.clean_hostname(lobby.gateway_hostname)
    domain = gateway_service.clean_hostname(app_setting_service.get_network_domain(db))
    if not alias or not domain:
        return None
    # Die Lobby ist ein Paper-Velocity-Backend -> /lobby von anderen Backends aus intern
    # umschalten (Connect), nicht per Client-Transfer (Re-Auth-Fehler). velocity_name = Alias.
    #
    # Hier stand nur die Modusabfrage - ohne zu pruefen, ob proxy_service die Lobby
    # ueberhaupt als Backend in die velocity.toml schreibt. Waere die Default-Lobby ein
    # Spigot-Server oder haette sie keinen Port, stuende in jeder Plugin-Konfiguration ein
    # velocity_name, den Velocity nicht kennt - und "Connect" darauf verwirft der Proxy
    # wortlos. Dieselbe Frage gehoert an dieselbe Stelle beantwortet wie oben.
    velocity_name = (
        alias if (app_setting_service.get_network_mode(db) == "velocity"
                  and _ist_velocity_backend(lobby)) else ""
    )
    return {
        "id": lobby.id,
        "host": f"{alias}.{domain}",
        "port": int(app_setting_service.get_network_port(db)),
        "velocity_name": velocity_name,
    }


def _write_plugin_for_server(db: Session, server, *, is_lobby: bool, lobby_target: dict | None) -> tuple[bool, str]:
    """Jar + config.yml fuer EINEN Gateway-Bukkit-Server schreiben (idempotent).

    - Kompass nur auf der Lobby (auf Gameplay-Servern nervt ein Auto-Kompass).
    - ``/lobby`` ueberall wo ein Ziel bekannt ist und der Server nicht selbst die
      Lobby ist.
    - Bestehende ``regions``/``cooldown_ms`` bleiben erhalten; bei kaputter config
      wird abgebrochen statt ueberschrieben (schuetzt Nutzer-Portale).
    """
    import yaml

    base = Path(server.base_path).expanduser().resolve()
    plugins_dir = base / "plugins"
    data_dir = plugins_dir / "MCSMLobby"
    try:
        data_dir.mkdir(parents=True, exist_ok=True)
    except Exception as exc:  # noqa: BLE001
        return False, f"{server.name}: Plugin-Ordner nicht erstellbar: {exc}"

    notes: list[str] = []
    _jar = _plugin_jar()
    if _jar.exists():
        ziel_jar = plugins_dir / "MCSMLobby.jar"
        try:
            shutil.copy2(_jar, ziel_jar)
        except (PermissionError, OSError):
            # Windows sperrt die Datei, solange der Server laeuft - bei einer 24/7-Lobby
            # also der Normalfall. Nur: die config.yml daneben wird trotzdem frisch
            # geschrieben. Kennt die laufende Fassung ein neues Feld nicht (zuletzt
            # velocity_name), tut sie stillschweigend etwas anderes als gedacht. Deshalb
            # wird hier GEPRUEFT, ob die Fassungen wirklich auseinanderliegen, und nur dann
            # deutlich gemeldet - samt Protokolleintrag, damit es auffindbar bleibt.
            if _jar_weicht_ab(_jar, ziel_jar):
                notes.append("VERALTET: Jar gesperrt (Server läuft) - die alte "
                             "Plugin-Fassung bleibt aktiv bis zum Neustart")
                _melde_veraltetes_plugin(db, server)
    else:
        notes.append("MCSMLobby.jar fehlt (weder gebaut noch als Asset)")

    cfg_path = data_dir / "config.yml"
    existing: dict = {}
    if cfg_path.exists():
        try:
            raw = cfg_path.read_text(encoding="utf-8")
        except OSError as exc:
            return False, f"{server.name}: config.yml nicht lesbar ({exc}) - nicht überschrieben."
        try:
            parsed = yaml.safe_load(raw)
        except yaml.YAMLError as exc:
            return False, f"{server.name}: config.yml YAML-Fehler ({exc}) - nicht überschrieben."
        existing = parsed if isinstance(parsed, dict) else {}

    servers, _skipped = _build_plugin_servers(db, server.id)
    # /lobby-Ziel: nur wenn dieser Server NICHT selbst die Lobby ist.
    lobby_cfg = {"host": "", "port": 25565, "velocity_name": "", "id": 0}
    if lobby_target and not is_lobby:
        lobby_cfg = {"host": lobby_target["host"], "port": lobby_target["port"],
                     "velocity_name": lobby_target.get("velocity_name", ""),
                     # id -> auch der Rueckweg laeuft durch die Vorab-Pruefung
                     "id": int(lobby_target.get("id") or 0)}

    status_cfg = existing.get("status")
    if not isinstance(status_cfg, dict):
        status_cfg = {"enabled": True, "interval_seconds": 8}

    # Presence-Bridge (Avatar-Spiegelung): NUR auf der Default-Lobby (Vanilla-Instanz hinter
    # Velocity) und nur im velocity-Modus + wenn die Bridge an ist. Dann laedt der Manager
    # auch packetevents (Runtime) in diesen plugins-Ordner.
    bridge_cfg = {"enabled": False, "host": "127.0.0.1", "port": 25606, "token": ""}
    try:
        from app.services import app_setting_service as _A

        if is_lobby and _A.get_network_mode(db) == "velocity" and _A.get_presence_bridge_enabled(db):
            _pb = _A.get_presence_bridge_runtime()
            bridge_cfg = {"enabled": True, "host": "127.0.0.1",
                          "port": int(_pb["port"]), "token": str(_pb["token"])}
            from app.services import plugin_build_service

            plugin_build_service.download_packetevents_runtime(plugins_dir)
    except Exception:  # noqa: BLE001 - Bridge/Download darf den Plugin-Sync nie stoeren
        pass

    # Vorab-Pruefung (Graceful Rejection): das Plugin fragt VOR jedem Transfer beim
    # Manager nach. Immer an - sonst verhielte sich die Bukkit-Lobby anders als der
    # Python-Hub, und je nach Client bekaeme man eine andere Antwort.
    join_check_cfg = {"enabled": False, "host": "127.0.0.1", "port": 25607,
                      "token": "", "timeout_ms": 5000}
    try:
        from app.services import app_setting_service as _A

        _api = _A.get_lobby_api_runtime()
        join_check_cfg.update(enabled=True, port=int(_api["port"]), token=str(_api["token"]))
    except Exception:  # noqa: BLE001 - ohne Endpoint laesst das Plugin durch (fail-open)
        pass

    config = {
        "cooldown_ms": existing.get("cooldown_ms", 3000),
        "messages": {"transfer": "&aVerbinde zu &e%server%&a..."},
        "compass": {"enabled": bool(is_lobby), "slot": 4, "name": "&bServer-Auswahl &7(Rechtsklick)"},
        "gui": {"title": "Server auswählen", "rows": 3},
        "lobby": lobby_cfg,
        "status": status_cfg,
        "servers": servers,
        "regions": existing.get("regions", []) or [],
        "bridge": bridge_cfg,
        "join_check": join_check_cfg,
        # Friedliche Lobby: kein Schaden/PvP/Rueckstoss + keine Spieler-Kollision (Schubsen).
        # Nur auf der Lobby - auf Gameplay-Servern soll normal gekaempft werden koennen.
        "peaceful": bool(is_lobby),
        # Bei (Re-)Join immer an den Welt-Spawn + Adventure (Nicht-Operatoren). So landet man
        # nach dem Zurueckwechseln wieder am Lobby-Spawn; Operatoren bleiben zum Bauen unberuehrt.
        "reset_on_join": bool(is_lobby),
    }
    try:
        cfg_path.write_text(
            yaml.safe_dump(config, sort_keys=False, allow_unicode=True), encoding="utf-8"
        )
    except Exception as exc:  # noqa: BLE001
        return False, f"{server.name}: config nicht schreibbar: {exc}"

    suffix = f" ({'; '.join(notes)})" if notes else ""
    return True, f"{server.name}: {len(servers)} Server im Menü{suffix}"


def sync_lobby_plugin(db: Session) -> tuple[bool, str]:
    """Transfer-Plugin (MCSMLobby) auf ALLEN Gateway-Bukkit-Servern angleichen.

    - Lobby: Kompass-Menue + /server/hub, alle anderen Server im Menue.
    - Andere Bukkit-Server (Paper/Spigot/Purpur/...): ``/lobby`` zurueck zur Lobby,
      plus /server/hub-Menue; Kompass aus. So kommt man von ueberall zurueck.
    - Vanilla/Forge/Fabric koennen keine Plugins laden -> werden uebersprungen.

    No-op, wenn keine Default-Lobby existiert. Idempotent.
    """
    from sqlalchemy import select

    from app.models.server import Server as _Server

    lobby = db.scalar(select(_Server).where(_Server.gateway_is_default.is_(True)))
    if lobby is None:
        return False, "Keine Gateway-Lobby vorhanden."

    lobby_target = _lobby_transfer_target(db)
    rows = db.scalars(select(_Server).where(_Server.gateway_enabled.is_(True))).all()

    # Laufende Bukkit-Server nach dem Schreiben live neu laden lassen (Plugin liest config.yml
    # sonst nur beim Start -> ein frisch aktivierter Server taucht sonst erst nach Lobby-Neustart
    # im Kompass-Menue auf). Das Plugin hat dafuer den Konsolenbefehl `mcsmlobby reload`.
    from app.services.process_service import is_running, send_console_command

    done: list[str] = []
    failed: list[str] = []
    non_bukkit: list[str] = []
    reloaded = 0
    for srv in rows:
        if str(srv.server_type or "").lower() not in _BUKKIT_TYPES:
            non_bukkit.append(srv.name)
            continue
        ok, detail = _write_plugin_for_server(
            db, srv, is_lobby=(srv.id == lobby.id), lobby_target=lobby_target
        )
        (done if ok else failed).append(detail)
        if ok and is_running(srv.id):
            try:
                send_console_command(db, srv, "mcsmlobby reload", None)
                reloaded += 1
            except Exception:  # noqa: BLE001 - Live-Reload darf den Sync nie kippen
                pass

    msg = f"Transfer-Plugin auf {len(done)} Bukkit-Server(n) aktualisiert."
    if reloaded:
        msg += f" {reloaded} laufende(r) Server live neu geladen."
    if non_bukkit:
        msg += f" Kein Plugin möglich (Vanilla/Forge/Fabric): {', '.join(non_bukkit)}."
    if failed:
        msg += " Fehler: " + " | ".join(failed)
    ok_overall = bool(done) or not failed
    return ok_overall, msg


def create_auto_lobby(db: Session, *, initiated_by_user_id: int | None) -> tuple[bool, str, int | None]:
    """Erstellt (oder findet) einen fertig konfigurierten Gateway-Lobby-Server.

    Idempotent: existiert bereits eine Lobby (gateway_is_default), wird sie
    wiederverwendet. Der Netzwerk-Modus wird ERST nach erfolgreichem Anlegen auf
    ``gateway`` gestellt.
    """
    from sqlalchemy import select

    from app.models.server import Server as _Server
    from app.schemas.provider import ProvisionServerRequest
    from app.services import app_setting_service, audit_service, server_service
    from app.services.provisioning_service import ProvisioningService

    existing = db.scalar(select(_Server).where(_Server.gateway_is_default.is_(True)))
    if existing is not None:
        app_setting_service.set_network_mode(db, "gateway")
        try:
            from app.services import gateway_service

            gateway_service.reconcile_gateway()
        except Exception:  # noqa: BLE001
            pass
        try:
            sync_lobby_plugin(db)
        except Exception:  # noqa: BLE001
            pass
        return (
            True,
            f"Lobby '{existing.name}' ist bereits eingerichtet (Netzwerk-Modus: gateway).",
            existing.id,
        )

    alias = _free_gateway_alias(db, "lobby")
    version = _latest_stable_lobby_version()

    # Lobby-Port darf nicht der Gateway-Port sein (den belegt das Gateway).
    from app.services import port_service

    network_port = app_setting_service.get_network_port(db)
    try:
        lobby_port = port_service.allocate_server_port(db, exclude={network_port})
    except ValueError:
        lobby_port = None

    try:
        server, _notes = ProvisioningService().create_server_instance(
            db,
            ProvisionServerRequest(
                name="Lobby",
                server_type="paper",
                mc_version=version,
                target_path="",
                memory_min_mb=1024,
                memory_max_mb=2048,
                port=lobby_port,
            ),
        )
    except Exception as exc:  # noqa: BLE001
        return False, f"Lobby-Server konnte nicht erstellt werden: {exc}", None

    try:
        _srv, warnings = server_service.update_server_settings(
            db,
            server,
            mc_version=version,
            loader_version=None,
            java_profile_id=server.java_profile_id,
            memory_min_mb=server.memory_min_mb,
            memory_max_mb=server.memory_max_mb,
            port=server.port,
            auto_restart=False,
            auto_start_with_manager=True,
            start_mode=server.start_mode,
            start_command=server.start_command,
            start_bat_path=server.start_bat_path,
            sleep_enabled=False,
            sleep_delay_seconds=None,
            gateway_enabled=True,
            gateway_hostname=alias,
            gateway_is_default=True,
        )
    except Exception as exc:  # noqa: BLE001
        return False, f"Lobby '{server.name}' angelegt, aber Konfiguration fehlgeschlagen: {exc}", server.id
    db.refresh(server)

    if not server.gateway_enabled or not server.gateway_is_default:
        detail = "; ".join(warnings) if warnings else "unbekannter Grund"
        return (
            False,
            f"Lobby '{server.name}' angelegt, aber Gateway-Konfiguration fehlgeschlagen: {detail}",
            server.id,
        )

    try:
        base_path = Path(server.base_path).expanduser().resolve()
        for key, value in _LOBBY_PROPERTIES.items():
            server_service._upsert_server_property(server, key, value)
        member_aliases = [
            s.gateway_hostname
            for s in db.scalars(select(_Server).where(_Server.gateway_enabled.is_(True))).all()
            if s.id != server.id and s.gateway_hostname
        ]
        _write_setup_readme(base_path, member_aliases)
    except Exception:  # noqa: BLE001
        pass

    app_setting_service.set_network_mode(db, "gateway")
    try:
        from app.services import gateway_service

        gateway_service.reconcile_gateway()
    except Exception:  # noqa: BLE001
        pass
    try:
        sync_lobby_plugin(db)
    except Exception:  # noqa: BLE001
        pass
    # Multi-Version (ViaVersion) best-effort mitliefern, damit sich JEDE Client-Version
    # mit der Lobby verbinden kann. Nur online (im Offline-/Test-Modus ueberspringen).
    via_note = ""
    try:
        from app.providers.server.common import offline_mode_enabled
        from app.services import viaversion_service

        if not offline_mode_enabled():
            ok_via, _ = viaversion_service.install_multiversion(server.base_path, version)
            via_note = " Multi-Version (ViaVersion) installiert." if ok_via else ""
    except Exception:  # noqa: BLE001
        pass

    audit_service.log_action(
        db,
        action="lobby.auto_create",
        user_id=initiated_by_user_id,
        server_id=server.id,
        details=f"version={version} alias={alias}",
    )

    warn_suffix = f" Hinweise: {'; '.join(warnings)}." if warnings else ""
    message = (
        f"Lobby '{server.name}' erstellt (Paper {version}), als Gateway-Default markiert "
        f"(Alias '{alias}'). Jetzt starten – erreichbar über die blanke Domain oder "
        f"'{alias}.<domain>'.{via_note}{warn_suffix}"
    )
    return True, message, server.id


def _demote_other_default_lobbies(db: Session, keep_id: int) -> None:
    """Nur EIN Server bleibt Default-Lobby (der neue). Alte Default-Lobbys werden AUCH
    aus dem Netzwerk genommen (gateway_enabled=False) - sonst wuerde eine 1.21.x-Alt-Lobby
    im Velocity-Modus zum (kaputten, weil ohne Forwarding gestarteten) Backend + Doppel-
    Eintrag im Menue. Wer sie behalten will, aktiviert sie bewusst neu."""
    from sqlalchemy import select

    from app.models.server import Server as _Server

    for srv in db.scalars(select(_Server).where(_Server.gateway_is_default.is_(True))).all():
        if srv.id != keep_id:
            srv.gateway_is_default = False
            srv.gateway_enabled = False
            db.add(srv)
    db.commit()


_LOBBY_WORLD_ASSET = Path(__file__).resolve().parents[1] / "assets" / "lobby_world"


def _find_world_root(asset: Path) -> Path | None:
    """Den eigentlichen Welt-Ordner (mit level.dat) finden: direkt im Asset-Ordner ODER in einem
    einzelnen Unterordner (z.B. 'world'). So ist es egal, ob die Welt als .../lobby_world/level.dat
    oder .../lobby_world/world/level.dat abgelegt wurde."""
    if not asset.is_dir():
        return None
    if (asset / "level.dat").is_file():
        return asset
    for sub in sorted(asset.iterdir()):
        if sub.is_dir() and (sub / "level.dat").is_file():
            return sub
    return None


def _level_name(base: Path) -> str:
    """level-name aus server.properties (Default 'world') - EIN Leser fuer alle.

    Hier stand bis zum 23.11.2026 ein eigener Zerleger mit zwei Loechern:
    ``read_text(encoding="utf-8")`` OHNE ``errors=``, und gefangen wurde nur ``OSError``.
    Ein ``UnicodeDecodeError`` ist aber ein ``ValueError`` - eine Latin-1-Datei (ein Umlaut
    in der MOTD genuegt, der Weltname darf reines ASCII sein) warf bis in den Router
    ``POST /settings/lobby/deploy-world``, der kein ``try`` hat: HTTP 500 statt einer
    Meldung, und der Betreiber erfaehrt nicht, dass es an einem Umlaut liegt.

    Diese EINE Stelle zu heilen hat den Wurf nur verschoben: Auf demselben Weg liest
    ``_apply_lobby_properties`` dieselbe Datei noch einmal, und zwar NACH ``rmtree`` und
    ``copytree``. Der 500 kam danach mit getauschter Welt. Beide Leser gehen seit dem
    23.11.2026 ueber ``properties_service`` - ein Riegel an einer von zwei Lesestellen ist
    kein Riegel.

    Das zweite Loch war schwerer: Es fehlte die Namenspruefung. ``deploy_lobby_world``
    macht aus dem Wert ``world_dir = base / level_name`` und ruft darauf
    ``shutil.rmtree`` - mit ``level-name=../woanders`` raeumte das einen Ordner NEBEN dem
    Serverordner aus. Der Riegel sitzt im gemeinsamen Leser, also gilt er jetzt auch hier.
    """
    from app.services.transfer_service import weltname_aus_ordner

    return weltname_aus_ordner(base)


LOBBY_EINSTELLUNGEN = {"gamemode": "adventure", "pvp": "false",
                       "spawn-monsters": "false", "difficulty": "peaceful"}


def _apply_lobby_properties(base: Path) -> list[str]:
    """Lobby-taugliche server.properties: Adventure (normale Spieler bauen nicht; Operatoren per
    /gamemode creative), PvP aus, keine Monster/friedlich. Nur diese Keys werden gesetzt.

    Rueckgabe: die Warnungen, die beim Setzen angefallen sind - leer heisst, alle vier Keys
    stehen. Der Aufrufer MUSS sie weitergeben: Eine Lobby, in der diese vier Keys nicht
    stehen, laeuft in Survival mit PvP und Monstern, und das sieht man erst, wenn ein
    Spieler darin abbaut.

    Hier stand bis zum 23.11.2026 ein eigener Zerleger mit demselben Loch wie in
    ``_level_name``: ``read_text(encoding="utf-8")`` ohne ``errors=``, gefangen nur
    ``OSError``. Ein Umlaut in der MOTD (Latin-1, wie der Windows-Editor schreibt) warf also
    einen ``UnicodeDecodeError`` - ein ``ValueError`` - durch ``deploy_lobby_world`` bis in
    den Router. Dass ``_level_name`` am selben Tag geheilt wurde, machte es SCHLIMMER: Der
    Wurf kam danach erst NACH ``shutil.rmtree`` und ``copytree``, also mit geloeschter alter
    und hingelegter neuer Welt, ohne eine einzige Meldung an den Betreiber.

    ``properties_service.schreibe_wert`` haelt dabei die Kodierung der Datei (es schreibt
    mit ``encode(kodierung)`` zurueck) und kennt Javas Trennzeichen - ein
    ``gamemode: survival`` mit Doppelpunkt fand der alte Zerleger nicht, und der Key stand
    danach zweimal in der Datei.
    """
    from app.services import properties_service

    props = base / "server.properties"
    warnungen: list[str] = []
    for schluessel, wert in LOBBY_EINSTELLUNGEN.items():
        warnung = properties_service.schreibe_wert(props, schluessel, wert)
        if warnung:
            warnungen.append(warnung)
    return warnungen


def default_lobby_world_dir() -> str | None:
    """Welt-Ordner der Default-Lobby (``<base_path>/<level-name>``) als String, oder None, wenn
    keine Default-Lobby existiert bzw. der Ordner (mit level.dat) noch nicht angelegt ist. Vom
    Hub-Bake genutzt: DIESE live Welt ist die Source of Truth (Option B)."""
    from sqlalchemy import select

    from app.db.session import SessionLocal
    from app.models.server import Server as _Server

    try:
        with SessionLocal() as db:
            lobby = db.scalar(select(_Server).where(_Server.gateway_is_default.is_(True)))
            if lobby is None:
                return None
            base = Path(lobby.base_path).expanduser().resolve()
            world_dir = base / _level_name(base)
            if not (world_dir / "level.dat").is_file():
                return None
            return str(world_dir)
    except Exception:  # noqa: BLE001 - DB/FS-Problem soll den Hub-Start nicht kippen
        return None


def deploy_lobby_world(db: Session, *, overwrite: bool = True) -> tuple[bool, str]:
    """Vorgebaute Lobby-Welt (``app/assets/lobby_world``, im 1.21-Format) in den Welt-Ordner der
    Default-Lobby (Paper) kopieren. Paper 26.x upgradet sie beim Laden automatisch; der Hub nutzt
    dieselbe Welt spaeter NATIV (Option B: keine 26->1.21-Umwandlung). Setzt die Lobby auf
    Adventure + friedlich.

    overwrite=True ERSETZT eine vorhandene Welt (Austauschen) - die Lobby muss GESTOPPT sein,
    sonst ist der Welt-Ordner gesperrt. overwrite=False nur beim Erst-Setup (keine Welt da).
    """
    from sqlalchemy import select

    from app.models.server import Server as _Server

    world_root = _find_world_root(_LOBBY_WORLD_ASSET)
    if world_root is None:
        return False, (f"Keine Lobby-Welt (level.dat) gefunden - bitte die Welt nach "
                       f"{_LOBBY_WORLD_ASSET} (oder .../world/) legen.")
    lobby = db.scalar(select(_Server).where(_Server.gateway_is_default.is_(True)))
    if lobby is None:
        return False, "Keine Default-Lobby gesetzt. Erst das Velocity-Netzwerk einrichten."

    base = Path(lobby.base_path).expanduser().resolve()
    level_name = _level_name(base)
    world_dir = base / level_name
    if world_dir.exists() and not overwrite:
        return False, f"Welt-Ordner '{level_name}' existiert bereits (nicht überschrieben)."
    try:
        if world_dir.exists():
            shutil.rmtree(world_dir)
        # session.lock nicht mitkopieren (stale Lock koennte Paper stoeren; wird neu erzeugt).
        shutil.copytree(world_root, world_dir,
                        ignore=shutil.ignore_patterns("session.lock"))
    except (OSError, PermissionError) as exc:
        return False, f"Welt kopieren fehlgeschlagen - läuft die Lobby noch? Bitte stoppen. ({exc})"

    warnungen = _apply_lobby_properties(base)
    if warnungen:
        # Die Welt IST getauscht - das muss in der Meldung stehen, sonst sucht der Betreiber
        # den Fehler vor dem Loeschen. Und die vier Keys stehen NICHT: eine Lobby in Survival
        # mit PvP und Monstern faellt erst auf, wenn ein Spieler darin abbaut. Darum False:
        # eine gruene Meldung ueber eine halb uebernommene Lobby liest niemand zu Ende.
        return False, (f"Lobby-Welt nach '{level_name}' übernommen, aber die "
                       f"Lobby-Einstellungen stehen NICHT: " + " ".join(warnungen)
                       + " Die Lobby läuft sonst in Survival mit PvP und Monstern - "
                       "bitte server.properties von Hand prüfen.")
    return True, (f"Lobby-Welt nach '{level_name}' übernommen (Adventure + friedlich gesetzt). "
                  f"Lobby (neu) starten, damit sie geladen wird.")


def create_velocity_lobby(
    db: Session, *, initiated_by_user_id: int | None
) -> tuple[bool, str, int | None]:
    """Velocity-Netzwerk mit einem Klick einrichten: neueste-Version-Paper-Lobby als
    Backend hinter einem echten Velocity-Proxy - so landet JEDE Client-Version
    (1.7.10 .. neueste) in der EINEN Lobby.

    - Lobby = neueste stabile Paper-Version (26.x). 26.x-Clients nativ, alle aelteren
      per ViaBackwards/ViaRewind auf dem Proxy (abwaerts = reife Via-Richtung).
    - Java (25 fuer 26.x) wird beim ersten Serverstart automatisch installiert.
    - Via-Plugins liegen auf dem PROXY (nicht auf der Lobby) -> keine Doppel-Uebersetzung.
    - Netzwerk-Modus wird auf 'velocity' gestellt; Velocity uebernimmt den network_port.

    Idempotent: eine vorhandene Lobby (gateway_is_default) mit bereits neuester Version
    wird wiederverwendet.
    """
    from sqlalchemy import select

    from app.models.server import Server as _Server
    from app.schemas.provider import ProvisionServerRequest
    from app.services import app_setting_service, audit_service, port_service, server_service
    from app.services.provisioning_service import ProvisioningService

    version = _newest_stable_version()
    warnings: list[str] = []

    def _apply_velocity_mode(lobby_id: int) -> None:
        # UNIVERSAL-Modus: Gateway VORN + Hub (modded) + Velocity+Paper (vanilla) + Bridge.
        app_setting_service.set_network_mode(db, "velocity")
        app_setting_service.ensure_velocity_forwarding_secret(db)
        app_setting_service.set_dispatcher_enabled(db, True)     # modded/vanilla-Split
        app_setting_service.set_hub_lobby_enabled(db, True)      # Python-Hub (modded)
        app_setting_service.set_presence_bridge_enabled(db, True)  # Avatare spiegeln
        _demote_other_default_lobbies(db, lobby_id)
        # Alle drei Fronten angleichen: Gateway (Eingang), Hub (modded), Velocity (vanilla).
        try:
            from app.services import gateway_service, hub_lobby_service, proxy_service

            gateway_service.reconcile_gateway()
            hub_lobby_service.reconcile_hub_lobby()
            proxy_service.reconcile_velocity_async()   # Download blockiert die Antwort nicht
        except Exception:  # noqa: BLE001
            pass
        try:
            sync_lobby_plugin(db)
        except Exception:  # noqa: BLE001
            pass

    # Wiederverwenden, wenn schon eine Default-Lobby auf der neuesten Version existiert.
    existing = db.scalar(select(_Server).where(_Server.gateway_is_default.is_(True)))
    if existing is not None and str(existing.mc_version or "") == version:
        _apply_velocity_mode(existing.id)
        return (
            True,
            f"Velocity-Netzwerk aktiv: vorhandene Lobby '{existing.name}' (Paper {version}) "
            f"als Backend, Modus 'velocity'. Lobby neu starten, damit das Modern Forwarding "
            f"greift.",
            existing.id,
        )

    alias = _free_gateway_alias(db, "lobby")
    network_port = app_setting_service.get_network_port(db)
    try:
        lobby_port = port_service.allocate_server_port(db, exclude={network_port})
    except ValueError:
        lobby_port = None
    if not lobby_port:
        # Ohne Port ist die Lobby kein Velocity-Backend (velocity_backends ueberspringt
        # portlose Server) -> Velocity haette keinen try-Server. Harter Abbruch statt
        # stillschweigend unbrauchbarer Lobby.
        return (
            False,
            "Kein freier Port für die Velocity-Lobby verfügbar (Port-Bereich ausgeschöpft). "
            "Bitte den Server-Port-Bereich in den Einstellungen erweitern.",
            None,
        )

    try:
        server, _notes = ProvisioningService().create_server_instance(
            db,
            ProvisionServerRequest(
                name="Velocity-Lobby",
                server_type="paper",
                mc_version=version,
                target_path="",
                memory_min_mb=1024,
                memory_max_mb=2048,
                port=lobby_port,
            ),
        )
    except Exception as exc:  # noqa: BLE001
        return False, f"Velocity-Lobby konnte nicht erstellt werden: {exc}", None

    try:
        _srv, warns = server_service.update_server_settings(
            db,
            server,
            mc_version=version,
            loader_version=None,
            java_profile_id=server.java_profile_id,
            memory_min_mb=server.memory_min_mb,
            memory_max_mb=server.memory_max_mb,
            port=server.port,
            auto_restart=False,
            auto_start_with_manager=True,
            start_mode=server.start_mode,
            start_command=server.start_command,
            start_bat_path=server.start_bat_path,
            sleep_enabled=False,
            sleep_delay_seconds=None,
            gateway_enabled=True,
            gateway_hostname=alias,
            gateway_is_default=True,
        )
        warnings.extend(warns or [])
    except Exception as exc:  # noqa: BLE001
        return False, f"Velocity-Lobby '{server.name}' angelegt, aber Konfiguration fehlgeschlagen: {exc}", server.id
    db.refresh(server)

    try:
        base_path = Path(server.base_path).expanduser().resolve()
        for key, value in _LOBBY_PROPERTIES.items():
            server_service._upsert_server_property(server, key, value)
        _write_setup_readme(base_path, [])
    except Exception:  # noqa: BLE001
        pass

    _apply_velocity_mode(server.id)

    # Modded-Hub-Status sichtbar machen: laeuft er nicht (meist fehlendes Modpack-Replay),
    # koennen modded Clients die Lobby (noch) nicht erreichen -> als Hinweis mitgeben.
    try:
        from app.services import hub_lobby_service

        if not hub_lobby_service.is_running():
            warnings.append(
                "Der modded-Hub läuft noch nicht (meist fehlt ein gültiges Modpack-Replay) "
                "- modded Clients erreichen die Lobby erst, sobald er läuft."
            )
    except Exception:  # noqa: BLE001
        pass

    audit_service.log_action(
        db,
        action="velocity.auto_create",
        user_id=initiated_by_user_id,
        server_id=server.id,
        details=f"version={version} alias={alias}",
    )

    warn_suffix = f" Hinweise: {'; '.join(warnings)}." if warnings else ""
    message = (
        f"Velocity-Netzwerk eingerichtet: Lobby '{server.name}' (Paper {version}) als Backend, "
        f"Modus 'velocity'. Beim ersten Start lädt der Manager Java 25, Paper {version}, Velocity "
        f"und die Via-Plugins automatisch. Danach verbindet sich JEDE Client-Version über "
        f"die Domain.{warn_suffix}"
    )
    return True, message, server.id


# --------------------------------------------------------------------------- #
# Graceful Rejection: VOR dem Transfer pruefen, ob der Spieler auf dem Ziel-Server
# ueberhaupt landen darf. Ein nativer Transfer trennt die Verbindung zur Lobby - ein
# abgelehnter Spieler landet sonst im Disconnect-Screen statt zurueck in der Lobby.
# --------------------------------------------------------------------------- #
def _access_names(server, list_key: str) -> set[str]:
    """Namen einer Zugriffsliste (whitelist/banned_players) in Kleinschreibung."""
    from app.services import file_service

    names: set[str] = set()
    try:
        for entry in file_service.list_access_entries(server, list_key):
            name = str((entry or {}).get("name") or "").strip().lower()
            if name:
                names.add(name)
    except Exception:  # noqa: BLE001 - unlesbare Datei darf NICHT aussperren
        return set()
    return names


def _ban_reason(server, player_name: str) -> str:
    from app.services import file_service

    try:
        for entry in file_service.list_access_entries(server, "banned_players"):
            if str((entry or {}).get("name") or "").strip().lower() == player_name.strip().lower():
                return str((entry or {}).get("reason") or "").strip()
    except Exception:  # noqa: BLE001
        pass
    return ""


def _bind_host(server) -> str:
    """``server-ip`` aus server.properties (leer = an alle Adressen gebunden)."""
    from app.services import file_service

    try:
        target = file_service.resolve_server_path(
            server, "server.properties", must_exist=False, expect_file=None
        )
        if not target.exists():
            return ""
        values, _ = file_service._parse_properties(
            target.read_text(encoding="utf-8", errors="replace")
        )
        return str(values.get("server-ip", "")).strip()
    except Exception:  # noqa: BLE001 - nicht lesbar -> einfach ohne Bind-Adresse pruefen
        return ""


def _ping_port(server, port, *, timeout: float = _JOIN_CHECK_PING_TIMEOUT) -> dict | None:
    """Status-Ping auf EINEN Port des Servers (None = antwortet nicht).

    Erst 127.0.0.1; haengt der Server per ``server-ip`` an einer bestimmten Adresse,
    wird die als Zweitversuch geprueft - sonst laese man so eine Bindung faelschlich
    als "startet noch" und sperrte alle aus.
    """
    try:
        port = int(port or 0)
    except (TypeError, ValueError):
        return None
    if port <= 0:
        return None
    hosts = ["127.0.0.1"]
    bind = _bind_host(server)
    if bind and bind not in hosts:
        hosts.append(bind)
    for host in hosts:
        status = mc_ping.ping(host, port, timeout=timeout)
        if status is not None:
            return status
    return None


def _ping_local(server) -> dict | None:
    """Status-Ping auf den OEFFENTLICHEN Port - Quelle der Spielerzahlen."""
    return _ping_port(server, getattr(server, "port", 0))


def _ping_internal(server) -> dict | None:
    """Status-Ping auf den INTERNEN Port (``sleep_internal_port``, sonst ``port``).

    Auf dem oeffentlichen Port antwortet im Schlaf der Sleep-Proxy selbst
    ("Sleeping") - ein Ping dorthin wuerde also auch einen schlafenden Server als
    "nimmt Logins an" melden. Nur der interne Port gehoert wirklich dem Server.
    Knapper Timeout, weil diese Pruefung in einer 5-s-Warteschleife wiederholt wird.
    """
    port = getattr(server, "sleep_internal_port", None) or getattr(server, "port", 0)
    return _ping_port(server, port, timeout=_INTERNAL_PING_TIMEOUT)


def _accepts_logins(server) -> bool:
    """Nimmt der Server WIRKLICH schon Logins an?

    BEIDE Quellen sind Pflicht: ``is_server_ready`` ist kostenlos (Blick in die
    Prozess-Registry plus gesehene Done-Zeile), kennt aber nur vom Manager selbst
    gestartete Prozesse - ein von aussen gestarteter Server wird dort NIE ready und
    haenge ohne den Ping ewig auf "startet noch". Der Ping ist der Rueckfall, weil er
    Netzwerk und Zeit kostet.
    """
    from app.services import process_service

    try:
        if process_service.is_server_ready(server.id):
            return True
    except Exception:  # noqa: BLE001 - Registry-Problem -> auf den Ping zurueckfallen
        pass
    return _ping_internal(server) is not None


@dataclass(frozen=True)
class JoinVerdict:
    """Urteil der Vorab-Pruefung.

    ``ok=False`` mit ``confirm=True`` ist eine RUECKFRAGE: sie stammt aus dem
    Client-Abgleich und laesst sich mit ``override=True`` ueberstimmen. ``ok=False`` ohne
    ``confirm`` ist hart und bleibt es auch mit override - sonst waere die Rueckfrage ein
    Generalschluessel an Ban und Whitelist vorbei. ``note`` haelt nie auf, sie wird nur
    mitgegeben.

    ``retry=True`` (immer zusammen mit ``ok=False``) heisst NOCH NICHT, nicht NEIN:
    die Lobby behaelt den Spieler und fragt gleich wieder. Default False, damit kein
    bestehender Aufrufer bricht.
    """

    ok: bool
    reason: str = ""
    confirm: bool = False
    note: str = ""
    code: str = "ok"
    retry: bool = False


_VERDICT_OK = JoinVerdict(True)


def _hard_join_verdict(server, player_name: str) -> JoinVerdict:
    """Die harten Gruende: Server weg, offline, Ban, Whitelist, startet noch, voll.

    Bewusst FAIL-OPEN: ist etwas nicht lesbar (Ordner weg, kaputte JSON), wird der
    Wechsel erlaubt - eine kaputte Pruefung darf niemanden aussperren. Geprueft wird nur,
    was der Manager sicher weiss (Serverzustand, Bans, Whitelist, voll).
    """
    from app.services import file_service, process_service

    if server is None:
        return JoinVerdict(False, "Server nicht gefunden.", code="missing")

    name = (player_name or "").strip()
    running = False
    try:
        running = process_service.is_running(server.id)
    except Exception:  # noqa: BLE001
        running = False

    # Offline UND kein Sleep-Wake -> Transfer wuerde ins Leere laufen. Dieser Zweig
    # bleibt HART: ohne sleep_enabled gibt es keinen Weck-Pfad, wer solche Server in
    # eine Warteschleife schickt, laesst den Spieler endlos warten.
    # Wartungspause [R58]: nicht wecken und den Spieler nicht in der Lobby warten lassen -
    # gestartet wird nur von Hand, das kann dauern.
    if not running:
        try:
            from app.services import wartung_service

            if wartung_service.in_wartung(server):
                return JoinVerdict(False, wartung_service.meldung_fuer(server.id),
                                   code="wartung")
        except Exception:  # noqa: BLE001 - fail-open wie die uebrigen Gruende
            pass
    sleeping = (not running and bool(getattr(server, "sleep_enabled", False))
                and not getattr(server, "bleibt_aus", False))
    if not running and not sleeping:
        return JoinVerdict(False, f"{server.name} ist offline.", code="offline")

    if name:
        if name.lower() in _access_names(server, "banned_players"):
            reason = _ban_reason(server, name)
            return JoinVerdict(
                False,
                (f"Du bist auf {server.name} gebannt."
                 + (f" Grund: {reason}" if reason else "")),
                code="banned",
            )
        try:
            whitelist_on = file_service.get_whitelist_enabled(server)
        except Exception:  # noqa: BLE001
            whitelist_on = False
        if whitelist_on:
            allowed = _access_names(server, "whitelist")
            # Leere/unlesbare Whitelist -> nicht aussperren (fail-open).
            if allowed and name.lower() not in allowed:
                return JoinVerdict(
                    False,
                    f"Du stehst nicht auf der Whitelist von {server.name}.",
                    code="whitelist",
                )

    # Schlaefer wecken und den Spieler in der Lobby HALTEN. Die Reihenfolge ist tragend:
    # erst nach Ban/Whitelist, damit kein gebannter Spieler einen minutenlangen Start
    # ausloest und damit er "gebannt" hoert statt "warte". Und VOR _ping_local, weil das
    # bis zu 2 x 1,5 s kostet und jeder 5-s-Poll das multipliziert, bis der
    # JoinCheck-Timeout reisst - und der faellt FAIL-OPEN durch, also mitten in genau
    # den Timeout, den wir beseitigen wollen.
    if sleeping:
        # Lazy importiert, weil sleep_proxy_service seinerseits auf die Join-Pruefung
        # schaut (Import-Zyklus).
        from app.services import sleep_proxy_service

        # Startet im HINTERGRUND und kehrt sofort zurueck - ein synchroner Start
        # (Modpack-Install, Java-Prep, Mod-Quarantaene) wuerde den API-Timeout reissen,
        # die Pruefung fiele fail-open durch und erlaubte genau den Transfer, den wir
        # verhindern wollen.
        sleep_proxy_service.request_wake(server.id)
        return JoinVerdict(
            False,
            f"{server.name} wird gestartet - bleib in der Lobby, "
            "du wirst automatisch verbunden.",
            code="waking",
            retry=True,
        )

    # Nimmt der Server WIRKLICH Verbindungen an? "Prozess laeuft" heisst noch lange nicht
    # "Port offen" - waehrend des Startens (Welt laden, Mods) liefe der Transfer ins Leere
    # und der Spieler flaeche aus der Lobby. Der Status-Ping ist auth-frei und hat keine
    # Nebenwirkungen (kein Login, kein Playerdata, kein Eintrag in der Spielerliste).
    status = _ping_local(server)
    online: int | None = None
    maximum: int | None = None
    if status is None:
        # Antwortet der oeffentliche Port nicht, kann der Server trotzdem schon Logins
        # annehmen (interner Port, ausserhalb des Managers gestartet) - deshalb
        # _accepts_logins statt des Ping-Ergebnisses. Sonst retry: die Lobby haelt den
        # Spieler und fragt gleich wieder, statt ihn in einen Timeout zu transferieren.
        if running and not _accepts_logins(server):
            return JoinVerdict(
                False,
                f"{server.name} startet noch ...",
                code="waking",
                retry=True,
            )
    else:
        # Zahlen vom Server selbst schlagen jede Schaetzung des Managers.
        online, maximum = mc_ping.player_counts(status)

    # Voll? Ohne Ping-Zahlen auf die Prozess-Sicht zurueckfallen - aber nur bei laufendem
    # Server, sonst sind die Zahlen bedeutungslos.
    if (online is None or maximum is None) and running:
        try:
            online, maximum = process_service.get_player_counts(server)
        except Exception:  # noqa: BLE001
            online, maximum = None, None

    if online is not None and maximum is not None and maximum > 0 and online >= maximum:
        return JoinVerdict(False, f"{server.name} ist voll ({online}/{maximum}).", code="full")

    return _VERDICT_OK


def evaluate_join(
    db: Session, server, player_name: str, *, client=None, override: bool = False
) -> JoinVerdict:
    """Vollstaendiges Urteil ueber einen Serverwechsel.

    Die Reihenfolge ist Absicht: zuerst die HARTEN Gruende (offline, Ban, Whitelist,
    startet noch, voll) - sie gelten immer und sind auch mit ``override`` nicht
    ueberstimmbar. Erst danach der Client-Abgleich, der hoechstens eine Rueckfrage
    erzeugt. Andersherum koennte ein gefaelschter Client-Brand einen Ban in eine
    ueberstimmbare Rueckfrage verwandeln.

    ``client=None`` (kein Client bekannt) oder ``db=None`` (keine Session, etwa im
    Unit-Test) schaltet den Client-Teil ab; ``override=True`` ueberspringt NUR ihn.
    Faellt im Client-Teil irgendetwas um, bleibt das harte Urteil stehen.
    """
    verdict = _hard_join_verdict(server, player_name)
    if not verdict.ok or client is None or override or db is None:
        return verdict

    try:
        fit = join_match_service.evaluate_fit(db, server, client)
        if fit.level == join_match_service.LEVEL_CONFIRM:
            return JoinVerdict(False, fit.text, confirm=True, code=fit.code)
        if fit.note:
            return JoinVerdict(True, note=fit.note, code=fit.code)
    except Exception:  # noqa: BLE001 - ein Client-Signal darf nie ueber das harte Urteil siegen
        pass
    return verdict


def evaluate_join_by_id(
    server_id: int, player_name: str, *, client=None, override: bool = False
) -> JoinVerdict:
    """Wie evaluate_join, oeffnet aber eine eigene DB-Session (fuer Hub-/Endpoint-Threads).

    Bei JEDER Exception fail-open: der Wechsel wird erlaubt.
    """
    try:
        from app.db.session import SessionLocal
        from app.models.server import Server as _Server

        with SessionLocal() as db:
            return evaluate_join(
                db,
                db.get(_Server, int(server_id)),
                player_name,
                client=client,
                override=override,
            )
    except Exception:  # noqa: BLE001 - Pruefung darf den Wechsel nie blockieren
        return _VERDICT_OK


def evaluate_fit_by_id(server_id: int, client) -> join_match_service.Fit:
    """Nur der Client-Abgleich fuer EIN Ziel - fuer die Marker im Server-Menue.

    Eigene DB-Session; bei jedem Fehler ein leeres (= passendes) Fit. Ein Marker, der
    nicht zu ermitteln ist, darf keinen Server faelschlich als unpassend ausweisen.
    """
    try:
        from app.db.session import SessionLocal
        from app.models.server import Server as _Server

        with SessionLocal() as db:
            return join_match_service.evaluate_fit(
                db, db.get(_Server, int(server_id)), client
            )
    except Exception:  # noqa: BLE001
        return join_match_service.Fit()


def evaluate_fits_by_ids(server_ids, client) -> dict:
    """Client-Abgleich fuer MEHRERE Ziele in EINER DB-Session -> {server_id: Fit}.

    Ein Menue-Oeffnen fragt bis zu 27 Eintraege ab; einzeln waeren das 27 Sessions,
    nur um Marker zu faerben. Enthalten sind nur Treffer (level != "ok") - ein
    fehlender Eintrag heisst "passt", und das ist zugleich das Fail-open-Verhalten.
    """
    found: dict = {}
    try:
        from app.db.session import SessionLocal
        from app.models.server import Server as _Server

        wanted = []
        for raw in server_ids or ():
            try:
                wanted.append(int(raw))
            except (TypeError, ValueError):
                continue
        if not wanted:
            return found
        with SessionLocal() as db:
            for server_id in wanted:
                try:
                    fit = join_match_service.evaluate_fit(db, db.get(_Server, server_id), client)
                except Exception:  # noqa: BLE001 - ein kaputter Eintrag kippt nicht das Menue
                    continue
                if fit is not None and fit.level != join_match_service.LEVEL_OK:
                    found[server_id] = fit
    except Exception:  # noqa: BLE001 - ohne Marker sieht das Menue aus wie bisher
        return {}
    return found


def check_join_allowed(db: Session, server, player_name: str) -> tuple[bool, str]:
    """Darf ``player_name`` auf ``server`` wechseln? Rueckgabe ``(ok, grund)``.

    Duenner Wrapper um ``evaluate_join`` OHNE Client-Abgleich - fuer alle Aufrufer, die
    nur ja/nein brauchen.
    """
    verdict = evaluate_join(db, server, player_name)
    return verdict.ok, verdict.reason


def check_join_allowed_by_id(server_id: int, player_name: str) -> tuple[bool, str]:
    """Wie check_join_allowed, oeffnet aber eine eigene DB-Session (fuer den Hub-Thread)."""
    verdict = evaluate_join_by_id(server_id, player_name)
    return verdict.ok, verdict.reason

