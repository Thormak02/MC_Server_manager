import io
import json
import zipfile


def _csrf_headers(path: str) -> dict[str, str]:
    return {"referer": f"http://testserver{path}"}


def _login_admin(client):
    response = client.post(
        "/login",
        data={"username": "admin", "password": "admin123!"},
        follow_redirects=False,
    )
    assert response.status_code == 303


def _build_local_mrpack(mc_version: str = "1.21", loader_version: str = "51.0.33") -> bytes:
    payload = io.BytesIO()
    with zipfile.ZipFile(payload, mode="w", compression=zipfile.ZIP_DEFLATED) as zipped:
        index = {
            "formatVersion": 1,
            "game": "minecraft",
            "versionId": "1.0.0",
            "name": "Phase6 Test Pack",
            "dependencies": {"minecraft": mc_version, "forge": loader_version},
            "files": [],
        }
        zipped.writestr("modrinth.index.json", json.dumps(index))
        zipped.writestr("overrides/config/phase6-test.txt", "hello-phase6")
    return payload.getvalue()


def _build_local_neoforge_mrpack(mc_version: str = "1.21.1", loader_version: str = "21.1.200") -> bytes:
    payload = io.BytesIO()
    with zipfile.ZipFile(payload, mode="w", compression=zipfile.ZIP_DEFLATED) as zipped:
        index = {
            "formatVersion": 1,
            "game": "minecraft",
            "versionId": "1.0.0",
            "name": "NeoForge Test Pack",
            "dependencies": {"minecraft": mc_version, "neoforge": loader_version},
            "files": [],
        }
        zipped.writestr("modrinth.index.json", json.dumps(index))
    return payload.getvalue()


def _build_local_curseforge_pack(files: list[dict] | None = None) -> bytes:
    payload = io.BytesIO()
    manifest = {
        "minecraft": {
            "version": "1.21.1",
            "modLoaders": [{"id": "neoforge-21.1.221", "primary": True}],
        },
        "manifestType": "minecraftModpack",
        "manifestVersion": 1,
        "name": "Curse Pack Test",
        "version": "1.0.0",
        "author": "tests",
        "files": files
        or [
            {"projectID": 111, "fileID": 1001, "required": False},
            {"projectID": 222, "fileID": 2002, "required": True},
        ],
        "overrides": "overrides",
    }
    with zipfile.ZipFile(payload, mode="w", compression=zipfile.ZIP_DEFLATED) as zipped:
        zipped.writestr("manifest.json", json.dumps(manifest))
        zipped.writestr("overrides/config/test.txt", "hello")
    return payload.getvalue()


def test_modpack_import_preview_and_execute_creates_new_server(client, tmp_path):
    _login_admin(client)

    archive_bytes = _build_local_mrpack()
    preview_response = client.post(
        "/api/modpacks/import-preview",
        data={"source": "local_archive"},
        files={"archive_file": ("pack.mrpack", archive_bytes, "application/zip")},
        headers=_csrf_headers("/modpacks/import"),
    )
    assert preview_response.status_code == 200
    preview_payload = preview_response.json()
    assert preview_payload["pack_name"] == "Phase6 Test Pack"
    assert preview_payload["recommended_server_type"] == "forge"
    token = preview_payload["token"]
    assert token

    new_server_dir = tmp_path / "created_by_modpack"
    execute_response = client.post(
        "/api/modpacks/import-execute",
        data={
            "preview_token": token,
            "new_server_name": "Created By Modpack",
            "new_server_path": str(new_server_dir),
            "port": "25570",
        },
        headers=_csrf_headers("/modpacks/import"),
    )
    assert execute_response.status_code == 200
    execute_payload = execute_response.json()
    assert execute_payload["created_server"] is True
    assert execute_payload["server_id"] > 0
    assert execute_payload["server_name"] == "Created By Modpack"
    assert execute_payload["installed_count"] == 0
    assert execute_payload["overrides_copied"] == 0
    assert any("ersten serverstart" in note.lower() for note in execute_payload["notes"])
    assert (new_server_dir / "eula.txt").exists()
    assert not (new_server_dir / "config" / "phase6-test.txt").exists()

    from app.db.session import SessionLocal
    from app.models.pending_modpack_install import PendingModpackInstall
    from app.models.server_modpack_state import ServerModpackState

    with SessionLocal() as db:
        pending = (
            db.query(PendingModpackInstall)
            .filter(PendingModpackInstall.server_id == int(execute_payload["server_id"]))
            .first()
        )
        assert pending is not None
        assert pending.pack_name == "Phase6 Test Pack"
        state = (
            db.query(ServerModpackState)
            .filter(ServerModpackState.server_id == int(execute_payload["server_id"]))
            .first()
        )
        assert state is not None
        assert state.pack_name == "Phase6 Test Pack"
        assert state.pending_version_id is None


def test_modpack_preview_recommends_neoforge_for_neoforge_loader(client):
    _login_admin(client)

    archive_bytes = _build_local_neoforge_mrpack()
    response = client.post(
        "/api/modpacks/import-preview",
        data={"source": "local_archive"},
        files={"archive_file": ("neo-pack.mrpack", archive_bytes, "application/zip")},
        headers=_csrf_headers("/modpacks/import"),
    )
    assert response.status_code == 200
    payload = response.json()
    assert payload["pack_name"] == "NeoForge Test Pack"
    assert payload["recommended_server_type"] == "neoforge"
    assert payload["loader"] == "neoforge"


def test_modpack_import_page_requires_super_admin(client):
    response = client.get("/modpacks/import", follow_redirects=False)
    assert response.status_code == 303
    assert response.headers["location"] == "/login?weiter=/modpacks/import"


def test_modpack_import_page_renders_for_super_admin(client):
    _login_admin(client)
    response = client.get("/modpacks/import")
    assert response.status_code == 200
    assert "Modpack suchen" in response.text


def test_modpack_search_endpoints_accept_modpack_content_type(client, monkeypatch):
    _login_admin(client)

    from app.api.routers import content as content_router

    def fake_search_modrinth(
        query,
        mc_version,
        loader,
        content_type,
        release_channel,
        sort_by="relevance",
        categories=None,
    ):
        assert query == "better"
        assert content_type == "modpack"
        return [
            {
                "id": "better-pack",
                "title": "Better Pack",
                "description": "Test pack",
                "provider": "modrinth",
            }
        ]

    def fake_curseforge_versions(mod_id, mc_version, loader, content_type, release_channel):
        assert mod_id == 123
        assert content_type == "modpack"
        return [{"id": 999, "name": "Pack v1", "release_channel": "release"}]

    monkeypatch.setattr(content_router.content_service, "search_modrinth", fake_search_modrinth)
    monkeypatch.setattr(content_router.content_service, "list_curseforge_versions", fake_curseforge_versions)

    search_response = client.get(
        "/api/content/search",
        params={
            "provider": "modrinth",
            "query": "better",
            "content_type": "modpack",
        },
        headers=_csrf_headers("/modpacks/import"),
    )
    assert search_response.status_code == 200
    search_payload = search_response.json()
    assert search_payload["results"][0]["id"] == "better-pack"

    versions_response = client.get(
        "/api/content/curseforge/versions",
        params={
            "project_id": 123,
            "content_type": "modpack",
        },
        headers=_csrf_headers("/modpacks/import"),
    )
    assert versions_response.status_code == 200
    versions_payload = versions_response.json()
    assert versions_payload["versions"][0]["id"] == 999


def test_modrinth_download_archive_accepts_single_reference_version_id(monkeypatch, tmp_path):
    from app.services import modpack_service

    archive_target = tmp_path / "modrinth-pack.mrpack"
    captured: dict[str, str] = {}

    def fake_request_json(url, headers=None):
        if "/project/AbCdEfGh/version" in url:
            raise ValueError("HTTP 404: Not Found")
        if "/version/AbCdEfGh" in url:
            return {
                "id": "AbCdEfGh",
                "files": [{"url": "https://example.invalid/modrinth-pack.mrpack", "primary": True}],
            }
        raise AssertionError(f"Unexpected URL: {url}")

    def fake_download_file(url, target, headers=None):
        captured["url"] = url
        target.write_bytes(b"modrinth-pack")

    monkeypatch.setattr(modpack_service.content_service, "_modrinth_headers", lambda: {})
    monkeypatch.setattr(modpack_service.content_service, "_request_json", fake_request_json)
    monkeypatch.setattr(modpack_service.content_service, "_download_file", fake_download_file)

    version_id = modpack_service._download_modrinth_archive(
        archive_target,
        reference="AbCdEfGh",
        explicit_version_id=None,
    )
    assert version_id == "AbCdEfGh"
    assert captured["url"] == "https://example.invalid/modrinth-pack.mrpack"
    assert archive_target.read_bytes() == b"modrinth-pack"


def test_modrinth_download_archive_prefers_server_pack_when_available(monkeypatch, tmp_path):
    from app.services import modpack_service

    archive_target = tmp_path / "modrinth-server-pack.mrpack"
    captured: dict[str, str] = {}

    def fake_request_json(url, headers=None):
        if "/project/atm/version" in url:
            return [
                {
                    "id": "client-new",
                    "date_published": "2026-03-01T00:00:00Z",
                    "name": "ATM10 Client",
                    "files": [
                        {
                            "url": "https://example.invalid/client-new.mrpack",
                            "filename": "ATM10-client.mrpack",
                            "primary": True,
                        }
                    ],
                },
                {
                    "id": "server-good",
                    "date_published": "2026-02-01T00:00:00Z",
                    "name": "ATM10 Server Files",
                    "files": [
                        {
                            "url": "https://example.invalid/server-good.mrpack",
                            "filename": "ATM10-server.mrpack",
                            "primary": True,
                        }
                    ],
                },
            ]
        raise AssertionError(f"Unexpected URL: {url}")

    def fake_download_file(url, target, headers=None):
        captured["url"] = url
        target.write_bytes(b"modrinth-server-pack")

    monkeypatch.setattr(modpack_service.content_service, "_modrinth_headers", lambda: {})
    monkeypatch.setattr(modpack_service.content_service, "_request_json", fake_request_json)
    monkeypatch.setattr(modpack_service.content_service, "_download_file", fake_download_file)

    decision: dict[str, object] = {}
    version_id = modpack_service._download_modrinth_archive(
        archive_target,
        reference="atm",
        explicit_version_id=None,
        decision=decision,
    )
    assert version_id == "server-good"
    assert captured["url"] == "https://example.invalid/server-good.mrpack"
    assert decision.get("server_pack_selected") is True
    assert decision.get("client_filter_fallback") is False
    assert archive_target.read_bytes() == b"modrinth-server-pack"


def test_parse_curseforge_reference_does_not_treat_profile_code_as_file_id():
    from app.services import modpack_service

    project_id, file_id = modpack_service._parse_curseforge_reference("2VcBaQ-J")
    assert project_id is None
    assert file_id is None


def test_create_preview_accepts_curseforge_profile_code(monkeypatch):
    from app.services import modpack_service

    archive_bytes = _build_local_curseforge_pack()
    captured: dict[str, str] = {}

    def fake_download_file(url, target, headers=None):
        captured["url"] = url
        target.write_bytes(archive_bytes)

    monkeypatch.setattr(modpack_service.content_service, "_download_file", fake_download_file)

    preview = modpack_service.create_preview(
        source="curseforge",
        curseforge_reference="u0aAKxeg",
    )
    assert preview.source_ref == "shared:u0aAKxeg"
    assert "/v1/shared-profile/u0aAKxeg" in captured["url"]
    assert any("fallback" in warning.lower() for warning in preview.warnings)


def test_create_preview_accepts_curseforge_direct_link(monkeypatch):
    from app.services import modpack_service

    archive_bytes = _build_local_curseforge_pack()
    captured: dict[str, str] = {}

    def fake_download_file(url, target, headers=None):
        captured["url"] = url
        target.write_bytes(archive_bytes)

    monkeypatch.setattr(modpack_service.content_service, "_download_file", fake_download_file)

    preview = modpack_service.create_preview(
        source="curseforge",
        curseforge_reference="https://example.invalid/my-custom-pack.zip",
    )
    assert preview.source_ref == "url:https://example.invalid/my-custom-pack.zip"
    assert captured["url"] == "https://example.invalid/my-custom-pack.zip"
    assert any("fallback" in warning.lower() for warning in preview.warnings)


def test_curseforge_download_archive_accepts_file_id_only(monkeypatch, tmp_path):
    from app.services import modpack_service

    archive_target = tmp_path / "curseforge-pack.zip"
    captured: dict[str, str] = {}

    def fake_request_json(url, headers=None):
        if "/v1/mods/files/9876543" in url:
            return {
                "data": {
                    "id": 9876543,
                    "modId": 123456,
                    "downloadUrl": "https://example.invalid/curseforge-pack.zip",
                }
            }
        raise AssertionError(f"Unexpected URL: {url}")

    def fake_download_file(url, target, headers=None):
        captured["url"] = url
        target.write_bytes(b"curseforge-pack")

    monkeypatch.setattr(modpack_service.content_service, "_curseforge_headers", lambda: {})
    monkeypatch.setattr(modpack_service.content_service, "_request_json", fake_request_json)
    monkeypatch.setattr(modpack_service.content_service, "_download_file", fake_download_file)

    project_id, file_id = modpack_service._download_curseforge_archive(
        archive_target,
        project_id=None,
        file_id=9876543,
        reference=None,
    )
    assert project_id == 123456
    assert file_id == 9876543
    assert captured["url"] == "https://example.invalid/curseforge-pack.zip"
    assert archive_target.read_bytes() == b"curseforge-pack"


def test_curseforge_download_archive_prefers_linked_server_pack(monkeypatch, tmp_path):
    from app.services import modpack_service

    archive_target = tmp_path / "curseforge-linked-server-pack.zip"
    captured: dict[str, str] = {}

    def fake_request_json(url, headers=None):
        if "/v1/mods/123456/files/9876543" in url:
            return {
                "data": {
                    "id": 9876543,
                    "modId": 123456,
                    "serverPackFileId": 9877777,
                    "downloadUrl": "https://example.invalid/client-pack.zip",
                }
            }
        if "/v1/mods/123456/files/9877777" in url:
            return {
                "data": {
                    "id": 9877777,
                    "modId": 123456,
                    "isServerPack": True,
                    "downloadUrl": "https://example.invalid/server-pack.zip",
                }
            }
        raise AssertionError(f"Unexpected URL: {url}")

    def fake_download_file(url, target, headers=None):
        captured["url"] = url
        target.write_bytes(b"curseforge-server-pack")

    monkeypatch.setattr(modpack_service.content_service, "_curseforge_headers", lambda: {})
    monkeypatch.setattr(modpack_service.content_service, "_request_json", fake_request_json)
    monkeypatch.setattr(modpack_service.content_service, "_download_file", fake_download_file)

    decision: dict[str, object] = {}
    project_id, file_id = modpack_service._download_curseforge_archive(
        archive_target,
        project_id=123456,
        file_id=9876543,
        reference=None,
        decision=decision,
    )
    assert project_id == 123456
    assert file_id == 9877777
    assert captured["url"] == "https://example.invalid/server-pack.zip"
    assert decision.get("server_pack_selected") is True
    assert decision.get("client_filter_fallback") is False
    assert archive_target.read_bytes() == b"curseforge-server-pack"


def test_curseforge_download_archive_accepts_project_id_only(monkeypatch, tmp_path):
    from app.services import modpack_service

    archive_target = tmp_path / "curseforge-project-only.zip"
    captured: dict[str, str] = {}

    def fake_request_json(url, headers=None):
        if "/v1/mods/123456/files?pageSize=50&index=0" in url:
            return {
                "data": [
                    {"id": 101, "releaseType": 3, "fileDate": "2026-01-01T00:00:00Z"},
                    {"id": 102, "releaseType": 1, "fileDate": "2025-12-31T23:59:59Z"},
                    {
                        "id": 103,
                        "releaseType": 1,
                        "fileDate": "2026-02-01T12:00:00Z",
                        "downloadUrl": "https://example.invalid/curseforge-latest.zip",
                    },
                ]
            }
        raise AssertionError(f"Unexpected URL: {url}")

    def fake_download_file(url, target, headers=None):
        captured["url"] = url
        target.write_bytes(b"curseforge-project")

    monkeypatch.setattr(modpack_service.content_service, "_curseforge_headers", lambda: {})
    monkeypatch.setattr(modpack_service.content_service, "_request_json", fake_request_json)
    monkeypatch.setattr(modpack_service.content_service, "_download_file", fake_download_file)

    project_id, file_id = modpack_service._download_curseforge_archive(
        archive_target,
        project_id=123456,
        file_id=None,
        reference=None,
    )
    assert project_id == 123456
    assert file_id == 103
    assert captured["url"] == "https://example.invalid/curseforge-latest.zip"
    assert archive_target.read_bytes() == b"curseforge-project"


def test_curseforge_preview_preserves_required_flags(client):
    _login_admin(client)

    archive_bytes = _build_local_curseforge_pack(
        files=[
            {"projectID": 100, "fileID": 1, "required": False},
            {"projectID": 200, "fileID": 2, "required": True},
        ]
    )
    response = client.post(
        "/api/modpacks/import-preview",
        data={"source": "local_archive"},
        files={"archive_file": ("curse-pack.zip", archive_bytes, "application/zip")},
        headers=_csrf_headers("/modpacks/import"),
    )
    assert response.status_code == 200
    payload = response.json()
    entries = payload["entries"]
    assert len(entries) == 2
    assert entries[0]["required"] is False
    assert entries[1]["required"] is True


def test_modpack_execute_processes_optional_curseforge_entries(client, monkeypatch, tmp_path):
    _login_admin(client)

    from app.services import modpack_service
    from app.db.session import SessionLocal
    from app.models.server import Server

    called: list[tuple[int, int]] = []

    def fake_install_curseforge(db, server, mod_id, file_id, content_type, user_id, **kwargs):
        called.append((int(mod_id), int(file_id)))
        assert kwargs.get("resolve_dependencies") is True
        assert kwargs.get("enforce_compatibility") is False
        assert kwargs.get("keep_existing_dependency_version") is True
        assert kwargs.get("client_filter_fallback") is True
        assert kwargs.get("dependency_resolution_optional") is True
        return None

    monkeypatch.setattr(modpack_service.content_service, "install_curseforge", fake_install_curseforge)

    archive_bytes = _build_local_curseforge_pack(
        files=[
            {"projectID": 101, "fileID": 1001, "required": False},
            {"projectID": 202, "fileID": 2002, "required": True},
        ]
    )
    preview_response = client.post(
        "/api/modpacks/import-preview",
        data={"source": "local_archive"},
        files={"archive_file": ("curse-pack.zip", archive_bytes, "application/zip")},
        headers=_csrf_headers("/modpacks/import"),
    )
    assert preview_response.status_code == 200
    token = preview_response.json()["token"]

    new_server_dir = tmp_path / "curseforge_optional_skip"
    execute_response = client.post(
        "/api/modpacks/import-execute",
        data={
            "preview_token": token,
            "new_server_name": "Curseforge Optional Process",
            "new_server_path": str(new_server_dir),
        },
        headers=_csrf_headers("/modpacks/import"),
    )
    assert execute_response.status_code == 200
    server_id = int(execute_response.json()["server_id"])

    with SessionLocal() as db:
        server = db.get(Server, server_id)
        assert server is not None
        result = modpack_service.run_pending_install_for_server(
            db,
            server=server,
            initiated_by_user_id=1,
        )
        assert result is not None
        assert result.installed_count == 2
        assert result.warnings == []

    assert called == [(101, 1001), (202, 2002)]


def test_install_curseforge_optional_dependency_failure_is_not_fatal(
    client, monkeypatch, tmp_path
):
    import pytest

    _login_admin(client)

    from app.services import content_service
    from app.db.session import SessionLocal
    from app.models.server import Server

    # Eine vollstaendige Server-Zeile ueber den Modpack-Import erzeugen.
    # (import-execute verzoegert die eigentliche Installation -> kein Fake noetig.)
    archive_bytes = _build_local_curseforge_pack(
        files=[{"projectID": 101, "fileID": 1001, "required": True}]
    )
    token = client.post(
        "/api/modpacks/import-preview",
        data={"source": "local_archive"},
        files={"archive_file": ("curse-pack.zip", archive_bytes, "application/zip")},
        headers=_csrf_headers("/modpacks/import"),
    ).json()["token"]
    server_id = int(
        client.post(
            "/api/modpacks/import-execute",
            data={
                "preview_token": token,
                "new_server_name": "Dep Fail Server",
                "new_server_path": str(tmp_path / "depfail"),
            },
            headers=_csrf_headers("/modpacks/import"),
        ).json()["server_id"]
    )

    # HTTP-Schicht faken: Haupt-Mod ok, Pflicht-Dependency 426558 nicht
    # standalone aufloesbar (list_curseforge_versions -> []).
    def fake_request_json(url, headers=None, **kwargs):
        if "/files/" in url:
            return {
                "data": {
                    "gameVersions": ["1.21.1", "NeoForge"],
                    "downloadUrl": "http://example/mod.jar",
                    "fileName": "themod.jar",
                    "displayName": "The Mod 1.0",
                }
            }
        return {"data": {"classId": 6, "name": "The Mod", "allowModDistribution": True}}

    monkeypatch.setattr(content_service, "_request_json", fake_request_json)
    monkeypatch.setattr(
        content_service,
        "_curseforge_required_dependencies",
        lambda data: [{"mod_id": 426558, "file_id": None}],
    )
    monkeypatch.setattr(content_service, "list_curseforge_versions", lambda *a, **k: [])
    monkeypatch.setattr(content_service, "_download_file", lambda *a, **k: None)

    with SessionLocal() as db:
        server = db.get(Server, server_id)
        assert server is not None

        # optional=True -> Dependency-Fehler nicht fatal, Haupt-Mod installiert.
        entry = content_service.install_curseforge(
            db, server, 556448, 999, "mod", 1,
            resolve_dependencies=True,
            enforce_compatibility=False,
            dependency_resolution_optional=True,
        )
        assert entry is not None
        assert entry.external_project_id == "556448"

        # optional=False -> harter Fehler wie zuvor (Regressionsschutz).
        with pytest.raises(ValueError, match="426558"):
            content_service.install_curseforge(
                db, server, 556449, 999, "mod", 1,
                resolve_dependencies=True,
                enforce_compatibility=False,
                dependency_resolution_optional=False,
            )


def test_run_pending_install_updates_server_modpack_state(client, tmp_path):
    _login_admin(client)

    from app.db.session import SessionLocal
    from app.models.pending_modpack_install import PendingModpackInstall
    from app.models.server import Server
    from app.models.server_modpack_state import ServerModpackState
    from app.services import modpack_service

    archive_bytes = _build_local_mrpack()
    preview_response = client.post(
        "/api/modpacks/import-preview",
        data={"source": "local_archive"},
        files={"archive_file": ("pack.mrpack", archive_bytes, "application/zip")},
        headers=_csrf_headers("/modpacks/import"),
    )
    assert preview_response.status_code == 200
    token = preview_response.json()["token"]

    new_server_dir = tmp_path / "state_update_server"
    execute_response = client.post(
        "/api/modpacks/import-execute",
        data={
            "preview_token": token,
            "new_server_name": "State Update Server",
            "new_server_path": str(new_server_dir),
        },
        headers=_csrf_headers("/modpacks/import"),
    )
    assert execute_response.status_code == 200
    server_id = int(execute_response.json()["server_id"])

    with SessionLocal() as db:
        pending = (
            db.query(PendingModpackInstall)
            .filter(PendingModpackInstall.server_id == server_id)
            .first()
        )
        assert pending is not None

        snapshot = modpack_service.load_preview(pending.preview_token)
        snapshot.source = "modrinth"
        snapshot.source_ref = "version-2"
        snapshot.upstream_project_id = "project-abc"
        snapshot.upstream_version_id = "version-2"
        snapshot.upstream_reference = "project-abc"
        modpack_service._write_snapshot(snapshot)

        server = db.get(Server, server_id)
        assert server is not None
        modpack_service.upsert_server_modpack_state_from_snapshot(
            db,
            server=server,
            snapshot=snapshot,
            set_pending=True,
        )
        result = modpack_service.run_pending_install_for_server(
            db,
            server=server,
            initiated_by_user_id=1,
        )
        assert result is not None

        state = (
            db.query(ServerModpackState)
            .filter(ServerModpackState.server_id == server_id)
            .first()
        )
        assert state is not None
        assert state.current_version_id == "version-2"
        assert state.pending_version_id is None
        assert state.last_check_error is None


def test_modpack_execute_aborts_on_required_entry_failure(client, monkeypatch, tmp_path):
    _login_admin(client)

    from app.services import modpack_service
    from app.db.session import SessionLocal
    from app.models.pending_modpack_install import PendingModpackInstall
    from app.models.server import Server

    def fake_install_curseforge(db, server, mod_id, file_id, content_type, user_id, **kwargs):
        assert kwargs.get("resolve_dependencies") is True
        assert kwargs.get("enforce_compatibility") is False
        assert kwargs.get("keep_existing_dependency_version") is True
        raise ValueError("Dependency konnte nicht aufgeloest werden")

    monkeypatch.setattr(modpack_service.content_service, "install_curseforge", fake_install_curseforge)

    archive_bytes = _build_local_curseforge_pack(
        files=[{"projectID": 303, "fileID": 3003, "required": True}]
    )
    preview_response = client.post(
        "/api/modpacks/import-preview",
        data={"source": "local_archive"},
        files={"archive_file": ("curse-pack.zip", archive_bytes, "application/zip")},
        headers=_csrf_headers("/modpacks/import"),
    )
    assert preview_response.status_code == 200
    token = preview_response.json()["token"]

    new_server_dir = tmp_path / "curseforge_required_failure"
    execute_response = client.post(
        "/api/modpacks/import-execute",
        data={
            "preview_token": token,
            "new_server_name": "Curseforge Required Failure",
            "new_server_path": str(new_server_dir),
        },
        headers=_csrf_headers("/modpacks/import"),
    )
    assert execute_response.status_code == 200
    server_id = int(execute_response.json()["server_id"])

    with SessionLocal() as db:
        server = db.get(Server, server_id)
        assert server is not None
        try:
            modpack_service.run_pending_install_for_server(
                db,
                server=server,
                initiated_by_user_id=1,
            )
            assert False, "Expected ValueError for required mod failure"
        except ValueError as exc:
            assert "Pflicht-Eintrag fehlgeschlagen" in str(exc)

        pending = (
            db.query(PendingModpackInstall)
            .filter(PendingModpackInstall.server_id == server_id)
            .first()
        )
        assert pending is not None
        assert pending.last_error is not None and pending.last_error != ""


def test_modpack_execute_skips_required_non_server_curseforge_entry(client, monkeypatch, tmp_path):
    _login_admin(client)

    from app.services import modpack_service
    from app.db.session import SessionLocal
    from app.models.server import Server

    def fake_install_curseforge(db, server, mod_id, file_id, content_type, user_id, **kwargs):
        raise ValueError("Nicht serverrelevanter CurseForge-Inhalt (classId=12).")

    monkeypatch.setattr(modpack_service.content_service, "install_curseforge", fake_install_curseforge)

    archive_bytes = _build_local_curseforge_pack(
        files=[{"projectID": 616555, "fileID": 5623665, "required": True}]
    )
    preview_response = client.post(
        "/api/modpacks/import-preview",
        data={"source": "local_archive"},
        files={"archive_file": ("curse-pack.zip", archive_bytes, "application/zip")},
        headers=_csrf_headers("/modpacks/import"),
    )
    assert preview_response.status_code == 200
    token = preview_response.json()["token"]

    new_server_dir = tmp_path / "curseforge_non_server_required"
    execute_response = client.post(
        "/api/modpacks/import-execute",
        data={
            "preview_token": token,
            "new_server_name": "Curseforge Non-Server Required",
            "new_server_path": str(new_server_dir),
        },
        headers=_csrf_headers("/modpacks/import"),
    )
    assert execute_response.status_code == 200
    server_id = int(execute_response.json()["server_id"])

    with SessionLocal() as db:
        server = db.get(Server, server_id)
        assert server is not None
        result = modpack_service.run_pending_install_for_server(
            db,
            server=server,
            initiated_by_user_id=1,
        )
        assert result is not None
        assert result.installed_count == 0
        assert any("nicht serverrelevant" in warning.lower() for warning in result.warnings)


def test_modpack_execute_skips_required_curseforge_distribution_blocked_entry(client, monkeypatch, tmp_path):
    _login_admin(client)

    from app.services import modpack_service
    from app.db.session import SessionLocal
    from app.models.server import Server

    from app.services import fehlende_service, modrinth_ersatz_service

    def fake_install_curseforge(db, server, mod_id, file_id, content_type, user_id, **kwargs):
        raise modpack_service.content_service.CurseforgeNichtLadbar(
            "nicht erlaubt (allowModDistribution=false).",
            modrinth_ersatz_service.Gesucht(projekt_id=str(mod_id), datei_id=str(file_id),
                                            name="Gesperrte Mod", datei="gesperrt.jar"))

    monkeypatch.setattr(modrinth_ersatz_service, "suche", lambda *a, **k: None)
    monkeypatch.setattr(modpack_service.content_service, "install_curseforge", fake_install_curseforge)

    archive_bytes = _build_local_curseforge_pack(
        files=[{"projectID": 391382, "fileID": 1234567, "required": True}]
    )
    preview_response = client.post(
        "/api/modpacks/import-preview",
        data={"source": "local_archive"},
        files={"archive_file": ("curse-pack.zip", archive_bytes, "application/zip")},
        headers=_csrf_headers("/modpacks/import"),
    )
    assert preview_response.status_code == 200
    token = preview_response.json()["token"]

    new_server_dir = tmp_path / "curseforge_distribution_blocked_required"
    execute_response = client.post(
        "/api/modpacks/import-execute",
        data={
            "preview_token": token,
            "new_server_name": "Curseforge Distribution Blocked",
            "new_server_path": str(new_server_dir),
        },
        headers=_csrf_headers("/modpacks/import"),
    )
    assert execute_response.status_code == 200
    server_id = int(execute_response.json()["server_id"])

    with SessionLocal() as db:
        server = db.get(Server, server_id)
        assert server is not None
        result = modpack_service.run_pending_install_for_server(
            db,
            server=server,
            initiated_by_user_id=1,
        )
        assert result is not None
        assert result.installed_count == 0
        assert any("Gesperrte Mod" in warning for warning in result.warnings)
        assert [z.datei for z in fehlende_service.offene(db, server_id)] == ["gesperrt.jar"]


def test_modpack_execute_skips_required_curseforge_client_only_entry_in_fallback(client, monkeypatch, tmp_path):
    _login_admin(client)

    from app.services import modpack_service
    from app.db.session import SessionLocal
    from app.models.pending_modpack_install import PendingModpackInstall
    from app.models.server import Server

    def fake_install_curseforge(db, server, mod_id, file_id, content_type, user_id, **kwargs):
        raise ValueError("Client-only CurseForge-Inhalt (nur Client-Distribution).")

    monkeypatch.setattr(modpack_service.content_service, "install_curseforge", fake_install_curseforge)

    archive_bytes = _build_local_curseforge_pack(
        files=[{"projectID": 900001, "fileID": 900002, "required": True}]
    )
    preview_response = client.post(
        "/api/modpacks/import-preview",
        data={"source": "local_archive"},
        files={"archive_file": ("curse-pack.zip", archive_bytes, "application/zip")},
        headers=_csrf_headers("/modpacks/import"),
    )
    assert preview_response.status_code == 200
    token = preview_response.json()["token"]

    new_server_dir = tmp_path / "curseforge_client_only_fallback"
    execute_response = client.post(
        "/api/modpacks/import-execute",
        data={
            "preview_token": token,
            "new_server_name": "Curseforge ClientOnly Fallback",
            "new_server_path": str(new_server_dir),
        },
        headers=_csrf_headers("/modpacks/import"),
    )
    assert execute_response.status_code == 200
    server_id = int(execute_response.json()["server_id"])

    with SessionLocal() as db:
        pending = (
            db.query(PendingModpackInstall)
            .filter(PendingModpackInstall.server_id == server_id)
            .first()
        )
        assert pending is not None

        snapshot = modpack_service.load_preview(pending.preview_token)
        snapshot.client_filter_fallback = True
        modpack_service._write_snapshot(snapshot)

        server = db.get(Server, server_id)
        assert server is not None
        result = modpack_service.run_pending_install_for_server(
            db,
            server=server,
            initiated_by_user_id=1,
        )
        assert result is not None
        assert result.installed_count == 0
        assert any("client-only" in warning.lower() for warning in result.warnings)


def test_curseforge_share_code_extraction():
    """Regression: CurseForge-Share-Codes duerfen Unterstriche enthalten, und generische
    Pfad-Segmente (z.B. 'share') duerfen NICHT als Code durchgehen - sonst wurde
    /v1/shared-profile/share angefragt -> HTTP 404."""
    from app.services.modpack_service import _extract_curseforge_shared_profile_code as ex

    # Share-Link mit Unterstrich im Code (bisher: 'share' -> 404)
    assert ex("https://www.curseforge.com/minecraft/share/Q_wueWrr") == "Q_wueWrr"
    # Blanker Code - so wird er als source_ref spaeter erneut aufgeloest ("Update pruefen")
    assert ex("Q_wueWrr") == "Q_wueWrr"
    # Alternative Pfadform + Query-Parameter
    assert ex("https://www.curseforge.com/minecraft/shared-profile/Q_wueWrr") == "Q_wueWrr"
    assert ex("https://www.curseforge.com/x?code=Q_wueWrr") == "Q_wueWrr"
    # Generische Segmente sind keine Share-Codes
    assert ex("https://www.curseforge.com/minecraft/share/") is None
    for keyword in ("share", "minecraft", "modpacks", "files"):
        assert ex(keyword) is None
