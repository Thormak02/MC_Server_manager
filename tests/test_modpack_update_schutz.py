"""Der Schutz beim Modpack-Update (app/services/modpack_update_service.py) [24.12.2026].

Die Packs sind kleine echte ZIPs, geladen wird nichts: ``_download_curseforge_archive`` legt
das gewuenschte Archiv hin. Alles danach - Vormerken, Freigabe, Sicherung, Tausch, Rueckweg -
laeuft wirklich, auf einem echten Ordner.
"""
import io
import json
import os
import zipfile
from pathlib import Path

import pytest

from app.services import modpack_service as MS
from app.services import modpack_update_service as MU

PROJEKT = "253026"


def _jar(kennung: str, *, braucht: str = "", salz: str = "") -> bytes:
    puffer = io.BytesIO()
    toml = f'modLoader="javafml"\n[[mods]]\nmodId="{kennung}"\n'
    if braucht:
        toml += f'[[dependencies.{kennung}]]\nmodId="{braucht}"\n'
    with zipfile.ZipFile(puffer, "w") as z:
        z.writestr("META-INF/neoforge.mods.toml", toml)
        z.writestr("salz.txt", salz)
    return puffer.getvalue()


def _pack(dateien: dict[str, bytes | str], *, mc: str = "1.21.1", loader: str = "21.1.200") -> bytes:
    puffer = io.BytesIO()
    with zipfile.ZipFile(puffer, "w") as z:
        z.writestr("variables.txt",
                   f"MINECRAFT_VERSION={mc}\nMODLOADER=NeoForge\nMODLOADER_VERSION={loader}\n")
        for name, inhalt in dateien.items():
            z.writestr(name, inhalt)
    return puffer.getvalue()


ALT = {"mods/create-1.jar": _jar("create", salz="1"), "mods/weg-1.jar": _jar("weg"),
       "kubejs/server_scripts/alt.js": "alt", "kubejs/server_scripts/bleibt.js": "eins",
       "config/create.toml": "a=1", "config/nur_alt.toml": "x", "config/nur_alt_mein.toml": "x",
       "world/level.dat": "packwelt", "server.properties": "motd=Pack"}
NEU = {"mods/create-2.jar": _jar("create", salz="2"), "mods/neu-1.jar": _jar("neu"),
       "kubejs/server_scripts/bleibt.js": "zwei", "config/create.toml": "a=2",
       "config/neu.toml": "n", "world/level.dat": "neue packwelt",
       "server.properties": "motd=Neues Pack", "ops.json": "[]"}


def _bild(ordner: Path) -> dict[str, bytes]:
    return {p.relative_to(ordner).as_posix(): p.read_bytes()
            for p in ordner.rglob("*") if p.is_file()}


class Aufbau:
    def __init__(self, db, server, basis, archive):
        self.db, self.server, self.basis, self.archive = db, server, basis, archive

    def zeilen(self):
        from app.models.installed_content import InstalledContent
        self.db.expire_all()
        return sorted((z.name, z.file_name, z.provider_name, z.installed_at)
                      for z in self.db.query(InstalledContent)
                      .filter(InstalledContent.server_id == self.server.id))

    def state(self):
        self.db.expire_all()
        return MS.get_server_modpack_state(self.db, self.server.id)

    def merke_vor(self, version="200"):
        return MS.queue_modpack_update_for_server(
            self.db, server=self.server, requested_by_user_id=None, target_version_id=version)

    def spiele_ein(self):
        return MS.run_pending_install_for_server(self.db, server=self.server,
                                                 initiated_by_user_id=None)


@pytest.fixture
def pack(client, tmp_path, monkeypatch):
    """Ein Server mit installiertem altem Pack, eigener Welt und eigenen Zutaten."""
    from app.db.session import SessionLocal
    from app.models.installed_content import InstalledContent
    from app.models.server import Server
    from app.models.server_modpack_state import ServerModpackState

    archive = {"100": _pack(ALT), "200": _pack(NEU)}
    versionen = [
        {"id": 199, "name": "Pack 2.0", "date": "2026-12-20", "release_channel": "release",
         "mc_versions": ["1.21.1", "NeoForge"], "server_pack_file_id": 200},
        {"id": 99, "name": "Pack 1.0", "date": "2026-12-01", "release_channel": "release",
         "mc_versions": ["1.21.1"], "server_pack_file_id": 100}]

    def lade(ziel, *, project_id, file_id, reference, decision=None):
        nummer = {"199": "200", "99": "100"}.get(str(file_id), str(file_id))
        if nummer not in archive:
            raise ValueError("HTTP 404")
        ziel.write_bytes(archive[nummer])
        if decision is not None:
            decision.update(server_pack_selected=True, client_filter_fallback=False,
                            upstream_project_id=str(project_id), upstream_version_id=nummer,
                            upstream_reference=reference)
        return int(project_id), int(nummer)

    monkeypatch.setattr(MS, "_download_curseforge_archive", lade)
    # Nie im echten data/ aufraeumen.
    (tmp_path / "vorschau").mkdir()
    monkeypatch.setattr(MS, "_preview_store_root", lambda: tmp_path / "vorschau")
    monkeypatch.setattr(MS.content_service, "list_curseforge_versions",
                        lambda *a, **k: [dict(v) for v in versionen])
    basis = tmp_path / "packserver"
    basis.mkdir()
    db = SessionLocal()
    server = Server(name="Pack", slug=f"pack-{tmp_path.name}"[:60], server_type="neoforge",
                    mc_version="1.21.1", loader_version="21.1.200", base_path=str(basis),
                    port=25990, status="stopped", start_mode="bat",
                    start_bat_path=str(basis / "run.bat"))
    db.add(server)
    db.commit()
    for name, inhalt in ALT.items():
        ziel = basis / name
        ziel.parent.mkdir(parents=True, exist_ok=True)
        ziel.write_bytes(inhalt if isinstance(inhalt, bytes) else inhalt.encode())
    db.add(ServerModpackState(server_id=server.id, source="curseforge", pack_name="Mein Pack",
                              pack_version="1.0", upstream_project_id=PROJEKT,
                              source_ref=f"{PROJEKT}:100", current_version_id="100"))
    # Was der Betreiber selbst getan hat.
    (basis / "world" / "level.dat").write_text("meine welt")
    (basis / "world" / "region").mkdir()
    (basis / "world" / "region" / "r.0.0.mca").write_text("mein haus")
    (basis / "server.properties").write_text("motd=Meiner")
    (basis / "ops.json").write_text('[{"name":"ich"}]')
    (basis / "run.bat").write_text("java @libraries/alt")
    (basis / "config" / "nur_alt_mein.toml").write_text("mein wert")
    (basis / "config" / "create.toml").write_text("a=meins")
    (basis / "mods" / "eigen.jar").write_bytes(_jar("eigen", braucht="create"))
    (basis / "mods" / "eigen2.jar").write_bytes(_jar("neu", salz="aelter"))
    (basis / "mods" / "daten").mkdir()
    (basis / "mods" / "daten" / "stand.txt").write_text("daten einer mod")
    for datei, projekt in (("eigen.jar", "900"), ("eigen2.jar", "901")):
        db.add(InstalledContent(server_id=server.id, provider_name="curseforge",
                                content_type="mod", external_project_id=projekt,
                                external_version_id="1", name=f"Mod {projekt}", file_name=datei))
    db.commit()
    try:
        yield Aufbau(db, server, basis, archive)
    finally:
        db.close()


# --- Welche Version ist ein Update? ---------------------------------------------------------

def _v(nr, datum, kanal="release", mc=("1.10.2",), serverpaket=None):
    return {"id": nr, "name": f"V{nr}", "date": datum, "release_channel": kanal,
            "mc_versions": list(mc), "server_pack_file_id": serverpaket}


class _S:
    mc_version = "1.10.2"


def test_serverpaket_der_neuesten_version_ist_kein_update():
    """Der echte Fall "Forever Stranded": installiert 5222157 (Serverpaket), neueste 5222135
    (Clientpaket derselben Version) - die Seite meldete das ewig als Update."""
    mit = [_v(5222135, "2024-03-29", serverpaket=5222157), _v(5000000, "2024-01-01")]
    ohne = [_v(5222135, "2024-03-29"), _v(5000000, "2024-01-01")]      # Verknuepfung fehlt
    for liste in (mit, ohne):
        assert MU.ist_neuer(MU.auswahl(_S, liste, None)[0], liste, "5222157") is False
        assert MU.ist_neuer(MU.auswahl(_S, liste, None)[0], liste, "5000001") is True


def test_nur_releases_und_beta_nur_auf_wunsch():
    liste = [_v(3, "2026-03", "alpha"), _v(2, "2026-02", "beta"), _v(1, "2026-01")]
    assert [MU.auswahl(_S, liste, k)[0]["id"] for k in (None, "release", "beta", "alpha", "unsinn")
            ] == [1, 1, 2, 3, 1]
    # Ein fertiges Release bleibt auch im Beta-Kanal im Angebot.
    assert MU.auswahl(_S, [_v(5, "2026-05"), *liste], "beta")[0]["id"] == 5
    # Installiert ist eine Beta, neuestes Release ist aelter: kein Update "zurueck".
    assert MU.ist_neuer(MU.auswahl(_S, liste, "release")[0], liste, "2") is False


def test_nachzuegler_fuer_aeltere_minecraft_version_ist_kein_update():
    liste = [_v(9, "2026-09", mc=["1.9.4"]), _v(8, "2026-08", mc=["1.12.2"]), _v(7, "2026-07")]
    assert [e["id"] for e in MU.auswahl(_S, liste, None)] == [8, 7]


def test_pruefung_und_update_waehlen_dieselbe_datei(pack):
    stand = MS.build_modpack_state_payload(pack.db, server=pack.server, include_latest=True)
    assert stand["update_available"] is True and stand["latest_version_label"] == "Pack 2.0"
    MS.queue_modpack_update_for_server(pack.db, server=pack.server, requested_by_user_id=None)
    assert pack.state().pending_version_id == "200"
    MU.gib_frei(pack.db, pack.server, behalten=[], versionswechsel_ok=False)
    pack.spiele_ein()
    stand = MS.build_modpack_state_payload(pack.db, server=pack.server, include_latest=True)
    assert stand["update_available"] is False
    assert (stand["pack_name"], stand["pack_version"]) == ("Mein Pack", "Pack 2.0")


# --- Vorher fragen --------------------------------------------------------------------------

def test_eigene_mods_werden_vorher_genannt(pack):
    pack.merke_vor()
    stand = MS.build_modpack_state_payload(pack.db, server=pack.server)
    assert stand["braucht_freigabe"] is True
    v = stand["vorschau"]
    assert v["herkunft_bekannt"] is True and v["versionswechsel"] is None
    # eigen.jar BRAUCHT create, IST es aber nicht; eigen2.jar ist dieselbe Mod wie neu-1.jar.
    assert v["eigene"] == [
        {"datei": "mods/eigen.jar", "name": "Mod 900", "im_neuen_pack": False},
        {"datei": "mods/eigen2.jar", "name": "Mod 901", "im_neuen_pack": True}]
    # Vorgemerkt ist nicht installiert: Name und Version bleiben die alten.
    assert (pack.state().pack_name, pack.state().pack_version) == ("Mein Pack", "1.0")


def test_ohne_freigabe_kein_update(pack):
    pack.merke_vor()
    vorher = _bild(pack.basis)
    with pytest.raises(MU.ModpackWartetAufFreigabe):
        pack.spiele_ein()
    assert _bild(pack.basis) == vorher
    assert MS.get_pending_install(pack.db, pack.server.id) is not None


def test_freigabe_nimmt_nur_genannte_mods(pack):
    pack.merke_vor()
    with pytest.raises(ValueError, match="Nicht in der Liste"):
        MU.gib_frei(pack.db, pack.server, behalten=["mods/create-1.jar"], versionswechsel_ok=True)
    with pytest.raises(MU.ModpackWartetAufFreigabe):
        pack.spiele_ein()


def test_ohne_eigene_mods_und_wechsel_keine_frage(pack):
    for name in ("eigen.jar", "eigen2.jar"):
        (pack.basis / "mods" / name).unlink()
    pack.merke_vor()
    assert MS.build_modpack_state_payload(pack.db, server=pack.server)["braucht_freigabe"] is False
    assert pack.spiele_ein() is not None


def test_herkunft_unbekannt_wenn_das_alte_pack_nicht_mehr_zu_haben_ist(pack):
    del pack.archive["100"]
    pack.merke_vor()
    v = MS.build_modpack_state_payload(pack.db, server=pack.server)["vorschau"]
    assert v["herkunft_bekannt"] is False
    assert {e["datei"] for e in v["eigene"]} == {
        "mods/create-1.jar", "mods/weg-1.jar", "mods/eigen.jar", "mods/eigen2.jar"}
    MU.gib_frei(pack.db, pack.server, behalten=["mods/eigen.jar"], versionswechsel_ok=False)
    pack.spiele_ein()
    # Ausserhalb von mods weiss niemand, wem die Datei gehoert - sie bleibt liegen.
    assert (pack.basis / "kubejs/server_scripts/alt.js").read_text() == "alt"
    assert {p.name for p in (pack.basis / "mods").glob("*.jar")} == {
        "create-2.jar", "neu-1.jar", "eigen.jar"}


# --- Das Update selbst ----------------------------------------------------------------------

def test_update_tauscht_das_pack_und_laesst_eigenes_stehen(pack):
    from app.models.backup import Backup

    pack.merke_vor()
    MU.gib_frei(pack.db, pack.server, behalten=["mods/eigen.jar"], versionswechsel_ok=False)
    ergebnis = pack.spiele_ein()
    b = pack.basis
    lies = lambda r: (b / r).read_text()  # noqa: E731
    # Neues Pack da, altes weg.
    assert {p.name for p in (b / "mods").glob("*.jar")} == {"create-2.jar", "neu-1.jar", "eigen.jar"}
    assert not (b / "kubejs/server_scripts/alt.js").exists()
    assert lies("kubejs/server_scripts/bleibt.js") == "zwei" and lies("config/neu.toml") == "n"
    # Eigenes unberuehrt.
    assert lies("world/level.dat") == "meine welt" and lies("world/region/r.0.0.mca") == "mein haus"
    assert lies("server.properties") == "motd=Meiner" and "ich" in lies("ops.json")
    assert lies("mods/daten/stand.txt") == "daten einer mod" and "alt" in lies("run.bat")
    # Ablage: Entfallenes und Geaendertes, aber nicht die blosse alte Fassung einer Packdatei.
    ordner = [p for p in (b / MU.ABLAGE).iterdir()]
    assert len(ordner) == 1
    abgelegt = set(_bild(ordner[0])) - {"liste.txt"}
    assert abgelegt == {"mods/create-1.jar", "mods/weg-1.jar", "mods/eigen2.jar",
                        "kubejs/server_scripts/alt.js", "config/nur_alt.toml",
                        "config/nur_alt_mein.toml", "config/create.toml"}
    assert (ordner[0] / "config/create.toml").read_text() == "a=meins"
    liste = (ordner[0] / "liste.txt").read_text(encoding="utf-8")
    geaendert = liste.split("Vom alten Pack")[0]
    assert "config/nur_alt_mein.toml" in geaendert and "mods/eigen2.jar" in geaendert
    assert "config/nur_alt.toml" not in geaendert
    assert any("3 geänderte oder eigene Dateien" in w for w in ergebnis.warnings), ergebnis.warnings
    assert any("Nicht vom Pack überschrieben" in n and "world" in n for n in ergebnis.notes)
    # Bestandsliste, Zeilen, Zustand, Sicherung.
    assert "mods/eigen.jar" not in MU.lies_manifest(b)
    assert {"mods/create-2.jar", "config/neu.toml"} <= set(MU.lies_manifest(b))
    assert [z[1] for z in pack.zeilen()] == ["eigen.jar"]
    s = pack.state()
    assert (s.current_version_id, s.pending_version_id, s.pack_version) == ("200", None, "Pack 2.0")
    sicherungen = pack.db.query(Backup).filter(Backup.server_id == pack.server.id).all()
    assert [x.status for x in sicherungen] == ["success"]
    with zipfile.ZipFile(sicherungen[0].storage_path) as z:
        assert z.read("mods/create-1.jar") == ALT["mods/create-1.jar"]
        assert z.read("world/level.dat") == b"meine welt"
    assert pack.server.status == "stopped"


def test_ablage_begrenzt_und_nicht_in_der_sicherung(pack):
    from app.services import backup_service

    for tag in ("01", "02", "03"):
        d = pack.basis / MU.ABLAGE / f"2026-01-{tag}_00-00-00"
        d.mkdir(parents=True)
        (d / "x.jar").write_text("x")
    pack.merke_vor()
    MU.gib_frei(pack.db, pack.server, behalten=[], versionswechsel_ok=False)
    pack.spiele_ein()
    namen = sorted(p.name for p in (pack.basis / MU.ABLAGE).iterdir())
    assert len(namen) == 2 and namen[0] == "2026-01-03_00-00-00"
    assert not [p for p in backup_service._iter_backup_files(pack.basis, "full")
                if MU.ABLAGE in p.as_posix()]


def test_gescheiterte_sicherung_kein_update(pack, monkeypatch):
    from app.services import backup_service

    def platte_voll(*a, **k):
        raise ValueError("Platte voll")

    pack.merke_vor()
    MU.gib_frei(pack.db, pack.server, behalten=[], versionswechsel_ok=False)
    vorher, zeilen = _bild(pack.basis), pack.zeilen()
    monkeypatch.setattr(backup_service, "create_backup", platte_voll)
    with pytest.raises(MU.ModpackZurueckgerollt, match="Platte voll"):
        pack.spiele_ein()
    assert _bild(pack.basis) == vorher and pack.zeilen() == zeilen
    assert MS.get_pending_install(pack.db, pack.server.id) is None
    assert "Platte voll" in pack.state().last_check_error


# --- Rueckweg -------------------------------------------------------------------------------

class Absturz(BaseException):
    """Kein Exception: So reisst auch der Rueckweg im selben Lauf ab, wie beim Stromausfall."""


def _ohne_buch(bild: dict[str, bytes]) -> dict[str, bytes]:
    return {k: v for k, v in bild.items() if not k.startswith(MU.ABLAGE + "/")}


def _zaehler(monkeypatch, bei: int, fehler):
    """Der ``bei``-te Eingriff in Dateien scheitert - gezaehlt ueber alle Arten."""
    stand = {"n": 0}

    def huelle(echt):
        def ruf(*a, **k):
            stand["n"] += 1
            if stand["n"] == bei:
                raise fehler("Eingriff " + str(bei))
            return echt(*a, **k)
        return ruf

    monkeypatch.setattr(os, "replace", huelle(os.replace))
    monkeypatch.setattr(Path, "unlink", huelle(Path.unlink))
    monkeypatch.setattr(Path, "write_text", huelle(Path.write_text))
    monkeypatch.setattr(MU.shutil, "copy2", huelle(MU.shutil.copy2))
    monkeypatch.setattr(MS.shutil, "copyfileobj", huelle(MS.shutil.copyfileobj))
    return stand


@pytest.mark.parametrize("fehler", [OSError, Absturz])
def test_abbruch_an_jeder_stelle_bringt_den_alten_stand_zurueck(pack, monkeypatch, fehler):
    """Jeder Eingriff einmal: Danach liegt entweder der alte Stand Byte fuer Byte da oder -
    nach ``fertig`` - das neue Pack. Nie etwas dazwischen."""
    from app.services import backup_service

    class Sicherung:
        backup_name = "x"

    monkeypatch.setattr(backup_service, "create_backup", lambda *a, **k: Sicherung)
    pack.merke_vor()
    alt, zeilen = _bild(pack.basis), pack.zeilen()
    ergebnisse = []
    for bei in range(1, 200):
        if MS.get_pending_install(pack.db, pack.server.id) is None:
            pack.merke_vor()
        MU.gib_frei(pack.db, pack.server, behalten=["mods/eigen.jar"], versionswechsel_ok=False)
        with monkeypatch.context() as m:
            zahl = _zaehler(m, bei, fehler)
            try:
                pack.spiele_ein()
                durch = True
            except (MU.ModpackZurueckgerollt, Absturz):
                durch = False
        pack.db.rollback()
        if fehler is Absturz and not durch:
            assert not MU.laeuft(pack.server.id)
            MU.stelle_wieder_her(pack.db, pack.server)     # was der naechste Start tut
        jetzt = _ohne_buch(_bild(pack.basis))
        if pack.basis.joinpath("mods/create-2.jar").exists():
            ergebnisse.append("neu")
            assert not (pack.basis / "mods/create-1.jar").exists()
            assert (pack.basis / "config/neu.toml").read_text() == "n", bei
            break
        ergebnisse.append("alt")
        assert jetzt == _ohne_buch(alt), (bei, set(jetzt) ^ set(alt))
        assert pack.zeilen() == zeilen, bei
        assert not (pack.basis / MU.LAUFEND).exists(), bei
        assert zahl["n"] >= bei
    # Der Lauf hat wirklich viele Stellen durchprobiert und kam am Ende an.
    assert ergebnisse[-1] == "neu" and ergebnisse.count("alt") >= 20, ergebnisse


def test_absturz_mitten_in_der_ruecknahme_ist_wiederholbar(pack, monkeypatch):
    from app.services import backup_service

    monkeypatch.setattr(backup_service, "create_backup",
                        lambda *a, **k: type("S", (), {"backup_name": "x"}))
    pack.merke_vor()
    MU.gib_frei(pack.db, pack.server, behalten=[], versionswechsel_ok=False)
    alt, zeilen = _ohne_buch(_bild(pack.basis)), pack.zeilen()

    def reisst_ab(*a, **k):
        raise Absturz("vor dem Aufraeumen der Reste")

    with monkeypatch.context() as m:
        m.setattr(MU.Lauf, "raeume_reste", reisst_ab)      # alles Neue liegt schon da
        with pytest.raises(Absturz):
            pack.spiele_ein()
    pack.db.rollback()
    assert (pack.basis / "mods/create-2.jar").exists()
    for bei in range(1, 60):
        with monkeypatch.context() as m:
            _zaehler(m, bei, Absturz)
            try:
                MU.stelle_wieder_her(pack.db, pack.server)
                break
            except Absturz:
                pack.db.rollback()
    assert bei > 3
    assert _ohne_buch(_bild(pack.basis)) == alt and pack.zeilen() == zeilen


def test_kaputte_bestandsliste_fuehrt_nicht_aus_dem_serverordner(pack, tmp_path):
    fremd = tmp_path / "fremd.txt"
    fremd.write_text("nicht anfassen")
    pfade = {"../fremd.txt": "x", str(fremd): "x", "config/nur_alt.toml": "x"}
    MU.schreibe_manifest(pack.basis, pfade, version_id="100")
    assert set(MU.lies_manifest(pack.basis)) == {"config/nur_alt.toml"}
    pack.merke_vor()
    MU.gib_frei(pack.db, pack.server, behalten=[], versionswechsel_ok=False)
    pack.spiele_ein()
    assert fremd.read_text() == "nicht anfassen"


# --- Versionswechsel ------------------------------------------------------------------------

def test_versionswechsel_nur_mit_ja_und_mit_neuem_loader(pack):
    pack.archive["200"] = _pack(NEU, mc="1.21.4", loader="21.4.100")
    pack.merke_vor()
    v = MS.build_modpack_state_payload(pack.db, server=pack.server)["vorschau"]
    assert v["versionswechsel"] == {"minecraft": "1.21.1 → 1.21.4",
                                    "loader_version": "21.1.200 → 21.4.100"}
    with pytest.raises(ValueError, match="Versionswechsel"):
        MU.gib_frei(pack.db, pack.server, behalten=[], versionswechsel_ok=False)
    MU.gib_frei(pack.db, pack.server, behalten=[], versionswechsel_ok=True)
    pack.spiele_ein()
    pack.db.refresh(pack.server)
    assert (pack.server.mc_version, pack.server.loader_version) == ("1.21.4", "21.4.100")
    # Die alte Startdatei zeigt auf den alten Loader: Sie muss weg, sonst laeuft er weiter.
    assert "alt" not in (pack.basis / "run.bat").read_text() \
        if (pack.basis / "run.bat").exists() else True


def test_gescheiterter_versionswechsel_nimmt_auch_die_serverangaben_zurueck(pack, monkeypatch):
    from app.services.provisioning_service import ProvisioningService

    def halb(self, server, **k):
        (pack.basis / "neoforge-neu-installer.jar").write_text("halb")
        server.mc_version, server.start_bat_path = "1.21.4", "C:/falsch.bat"
        raise ValueError("Installer nicht erreichbar")

    monkeypatch.setattr(ProvisioningService, "reprovision_existing_server", halb)
    pack.archive["200"] = _pack(NEU, mc="1.21.4", loader="21.4.100")
    pack.merke_vor()
    MU.gib_frei(pack.db, pack.server, behalten=[], versionswechsel_ok=True)
    alt = _ohne_buch(_bild(pack.basis))
    with pytest.raises(MU.ModpackZurueckgerollt, match="Installer nicht erreichbar"):
        pack.spiele_ein()
    pack.db.refresh(pack.server)
    assert (pack.server.mc_version, pack.server.start_bat_path) == (
        "1.21.1", str(pack.basis / "run.bat"))
    assert _ohne_buch(_bild(pack.basis)) == alt


# --- Seite und Start ------------------------------------------------------------------------

def _anmelden(client):
    antwort = client.post("/login", data={"username": "admin", "password": "admin123!"},
                          follow_redirects=False)
    assert antwort.status_code == 303


def test_wege_der_seite(client, pack):
    nr = pack.server.id
    kopf = {"referer": f"http://testserver/servers/{nr}"}
    weg = f"/api/servers/{nr}/modpack/"
    for ziel in ("freigabe", "verwerfen", "kanal"):
        assert client.post(weg + ziel, data={"release_channel": "beta"},
                           headers=kopf).status_code == 401, ziel
    _anmelden(client)
    assert client.post(weg + "kanal", data={"release_channel": "beta"},
                       headers=kopf).json() == {"release_channel": "beta"}
    assert client.get(weg + "state").json()["release_channel"] == "beta"
    vor = client.post(weg + "update", data={"apply_now": "true"}, headers=kopf).json()
    assert vor["applied"] is False and vor["modpack_state"]["braucht_freigabe"] is True
    assert client.post(weg + "verwerfen", headers=kopf).json() == {"verworfen": True}
    assert client.get(weg + "state").json()["pending_install"] is False
    client.post(weg + "update", headers=kopf)
    fertig = client.post(weg + "freigabe", headers=kopf, data={
        "behalten": ["mods/eigen.jar", "mods/eigen2.jar"], "apply_now": "true"}).json()
    assert fertig["applied"] is True, fertig
    assert (pack.basis / "mods/eigen2.jar").exists()
    seite = client.get(f"/servers/{nr}").text
    karte = seite.split('id="modpack-update"')[1].split("</section>")[0]
    for wort in ("ueber", "fuer ", "verfueg", "naechst", "Pending"):
        assert wort not in karte, wort


def test_start_nimmt_ein_abgerissenes_update_zuerst_zurueck_und_wartet_auf_die_freigabe():
    """Reihenfolge im Startweg: zuruecknehmen, dann erst Vorgemerktes; ohne Ja oder nach
    einem Rueckweg startet der Server mit dem alten Pack statt in "error" zu enden."""
    text = Path("app/services/process_service.py").read_text(encoding="utf-8")
    a = text.index("modpack_update_service.raeume_vor_dem_start(db, server)")
    b = text.index("modpack_service.run_pending_install_for_server(")
    c = text.index("except modpack_update_service.ModpackWartetAufFreigabe")
    d = text.index("except modpack_update_service.ModpackZurueckgerollt")
    e = text.index("Modpack-Installation vor dem Start fehlgeschlagen")
    assert text.index("is_active_duplication_source(server.id)") < a < b < c < d < e
    assert "vor_start=True" in text[b:c]
    assert 'status = "error"' not in text[c:text.index("except Exception as exc:", d)]


def test_erstinstallation_darf_welt_und_einstellungen_mitbringen(pack, tmp_path):
    leer = tmp_path / "neu"
    leer.mkdir()
    (leer / "server.properties").write_text("motd=Vorgabe")
    pack.server.base_path = str(leer)
    pack.db.commit()
    pack.state().current_version_id = None
    pack.db.commit()
    pack.merke_vor()
    assert pack.spiele_ein() is not None
    assert (leer / "world/level.dat").read_text() == "neue packwelt"
    assert (leer / "server.properties").read_text() == "motd=Neues Pack"
    assert json.loads((leer / MU.MANIFEST).read_text(encoding="utf-8"))["version_id"] == "200"


# --- Funde der Pruefung vom 24.12.2026 ------------------------------------------------------

def _frei(pack, behalten=("mods/eigen.jar", "mods/eigen2.jar"), version="200", wechsel=False):
    pack.merke_vor(version)
    MU.gib_frei(pack.db, pack.server, behalten=behalten, versionswechsel_ok=wechsel)


def test_schreibgeschuetzte_datei_bleibt_und_haelt_nichts_auf(pack, monkeypatch):
    """Schreibschutz ist ein ueblicher Trick, um eine Einstellung zu behalten. Vorher scheiterte
    daran das Update UND der Rueckweg, und der Server startete nie wieder."""
    config, mod = pack.basis / "config/create.toml", pack.basis / "mods/create-1.jar"
    for p in (config, mod):
        p.chmod(0o444)
    _frei(pack)
    alt = _bild(pack.basis)

    def bricht(*a, **k):
        raise ValueError("kaputt")

    with monkeypatch.context() as m:
        m.setattr(MU.Lauf, "raeume_reste", bricht)
        with pytest.raises(MU.ModpackZurueckgerollt):
            pack.spiele_ein()
    assert _ohne_buch(_bild(pack.basis)) == alt and not (pack.basis / MU.LAUFEND).exists()
    _frei(pack)
    ergebnis = pack.spiele_ein()
    assert config.read_text() == "a=meins" and not mod.exists()
    assert any("config" in n for n in ergebnis.notes if "Nicht vom Pack" in n)
    config.chmod(0o666)


def test_wartendes_update_ueberlebt_das_aufraeumen(pack):
    import time

    pack.merke_vor()
    wurzel = MS._preview_store_root()
    alter = time.time() - 3 * 24 * 3600
    (wurzel / "verwaist").mkdir()
    for p in wurzel.iterdir():
        os.utime(p, (alter, alter))
    MS._cleanup_stale_previews()
    token = MS.get_pending_install(pack.db, pack.server.id).preview_token
    assert [p.name for p in wurzel.iterdir()] == [token]


def test_fehlendes_archiv_laesst_den_server_mit_dem_alten_pack_starten(pack):
    _frei(pack)
    vorher = _bild(pack.basis)
    MS.discard_preview(MS.get_pending_install(pack.db, pack.server.id).preview_token)
    with pytest.raises(MU.ModpackZurueckgerollt, match="neu vorbereiten"):
        pack.spiele_ein()                         # start_server startet danach weiter
    assert _bild(pack.basis) == vorher
    assert MS.get_pending_install(pack.db, pack.server.id) is None


def test_mods_werden_gegen_die_neue_version_geprueft(pack, monkeypatch):
    pack.archive["200"] = _pack(NEU, mc="1.21.4", loader="21.4.100")
    _frei(pack, wechsel=True)
    gesehen = []
    echt = MS.execute_preview

    def schau(db, **k):
        gesehen.append((k["server"].mc_version, k["server"].loader_version))
        return echt(db, **k)

    monkeypatch.setattr(MS, "execute_preview", schau)
    pack.spiele_ein()
    assert gesehen == [("1.21.4", "21.4.100")]


@pytest.mark.parametrize("wie", ["status", "prozess", "kopie"])
def test_kein_update_auf_einen_laufenden_oder_gesperrten_server(pack, monkeypatch, wie):
    from app.services import process_service, server_service

    _frei(pack)
    vorher = _bild(pack.basis)
    if wie == "status":
        pack.server.status = "running"
        pack.db.commit()
    elif wie == "prozess":
        monkeypatch.setattr(process_service, "is_running", lambda nr: True)
    else:
        assert server_service.try_lock_servers_for_file_copy([pack.server.id])
    try:
        with pytest.raises(ValueError, match="läuft gerade|gearbeitet"):
            pack.spiele_ein()
    finally:
        if wie == "kopie":
            server_service.unlock_server_for_file_copy(pack.server.id)
    assert _bild(pack.basis) == vorher
    assert MS.get_pending_install(pack.db, pack.server.id) is not None


def test_waehrend_des_tauschs_ist_der_server_fuer_alle_gesperrt(pack, monkeypatch):
    from app.services import backup_service, process_service, server_service

    _frei(pack)
    gesehen = {}
    echt = MS.execute_preview

    def schau(db, **k):
        gesehen["status"] = pack.server.status
        gesehen["start"] = process_service.start_server(db, pack.server, 1)[0]
        for name, ruf in (("sichern", lambda: backup_service.create_backup(
                               db, server=pack.server, initiated_by_user_id=None)),
                          ("duplizieren", lambda: server_service.duplicate_server(
                              db, pack.server, 1))):
            try:
                ruf()
                gesehen[name] = "lief"
            except (ValueError, TypeError) as fehler:
                gesehen[name] = str(fehler)
        return echt(db, **k)

    monkeypatch.setattr(MS, "execute_preview", schau)
    pack.spiele_ein()
    assert gesehen["status"] == "provisioning" and gesehen["start"] is False
    assert "aktualisiert" in gesehen["sichern"] and gesehen["duplizieren"] != "lief"
    pack.db.refresh(pack.server)
    assert pack.server.status == "stopped"
    assert not server_service.is_active_duplication_source(pack.server.id)


def test_nach_der_freigabe_dazugelegte_mod_wird_noch_einmal_gefragt(pack):
    _frei(pack)
    (pack.basis / "mods/spaet.jar").write_bytes(_jar("spaet"))
    vorher = _bild(pack.basis)
    with pytest.raises(MU.ModpackWartetAufFreigabe, match="geändert"):
        pack.spiele_ein()
    assert _bild(pack.basis) == vorher
    v = MS.build_modpack_state_payload(pack.db, server=pack.server)["vorschau"]
    assert "mods/spaet.jar" in [e["datei"] for e in v["eigene"]]


def _reisse_ab(pack, monkeypatch):
    def ab(*a, **k):
        raise Absturz("mitten im Tausch")

    _frei(pack)
    with monkeypatch.context() as m:
        m.setattr(MU.Lauf, "raeume_reste", ab)
        with pytest.raises(Absturz):
            pack.spiele_ein()
    pack.db.rollback()


def test_spaete_ruecknahme_loescht_nichts_von_hand_dazugelegtes(pack, monkeypatch):
    alt = _bild(pack.basis)
    _reisse_ab(pack, monkeypatch)
    (pack.basis / "mods/von_hand.jar").write_text("nach dem Absturz")
    monkeypatch.setattr(MU, "_raeume", lambda ordner: None)          # Ordner liegt noch offen
    assert MU.raeume_vor_dem_start(pack.db, pack.server) is True
    assert {k: v for k, v in _ohne_buch(_bild(pack.basis)).items() if k in alt} == alt
    ablage = [p for p in (pack.basis / MU.ABLAGE).rglob("von_hand.jar")]
    assert len(ablage) == 1 and ablage[0].read_text() == "nach dem Absturz"
    # Noch einmal: Der Ordner blieb liegen, aber zurueckgenommen ist zurueckgenommen.
    (pack.basis / "mods/daten/neu.yml").write_text("seither entstanden")
    assert MU.raeume_vor_dem_start(pack.db, pack.server) is False
    assert (pack.basis / "mods/daten/neu.yml").exists()


def test_managerstart_raeumt_auf_und_die_sicherung_danach_ist_ganz(pack, monkeypatch):
    alt, zeilen = _bild(pack.basis), pack.zeilen()
    _reisse_ab(pack, monkeypatch)
    MU.raeume_beim_managerstart()
    pack.db.expire_all()
    # Die Bestandsliste (nachgebaut beim Vormerken) kam dazu, sonst alles wie vorher.
    jetzt = _ohne_buch(_bild(pack.basis))
    assert {k: v for k, v in jetzt.items() if k != MU.MANIFEST} == alt
    assert pack.zeilen() == zeilen


def test_doppelte_datei_im_pack_bleibt_nach_dem_rueckweg_nicht_liegen(pack, monkeypatch):
    """overrides und server-overrides duerfen dieselbe Datei nennen."""
    _frei(pack)
    alt = _bild(pack.basis)

    def zweimal(db, *, haken, **k):
        for rel in ("mods/zusatz.jar", "kubejs/neu.js"):
            for text in ("eins", "zwei"):
                assert haken.vor_schreiben(rel)
                (pack.basis / rel).write_text(text)
                haken.nach_schreiben(rel)
        raise ValueError("danach kaputt")

    monkeypatch.setattr(MS, "execute_preview", zweimal)
    with pytest.raises(MU.ModpackZurueckgerollt):
        pack.spiele_ein()
    assert _ohne_buch(_bild(pack.basis)) == _ohne_buch(alt)


def test_dateimanager_sperrt_mitschrift_und_bestandsliste(pack):
    from app.services import file_service

    (pack.basis / MU.LAUFEND).mkdir(parents=True)
    for pfad in (MU.LAUFEND + "/stand.json", ".MODPACK-Ablage/_L/z/ops.json", MU.MANIFEST,
                 "mods/../" + MU.MANIFEST):
        with pytest.raises(ValueError, match="gesperrt"):
            file_service.resolve_server_path(pack.server, pfad, must_exist=False)
    # Die Ablage selbst darf man ansehen und ausraeumen.
    assert file_service.resolve_server_path(
        pack.server, MU.ABLAGE + "/2026-01-01_00-00-00/liste.txt", must_exist=False)


def test_unvollstaendige_sicherung_kein_update(pack, monkeypatch):
    from app.services import backup_service

    _frei(pack)
    vorher = _bild(pack.basis)
    echt = backup_service._write_zip
    monkeypatch.setattr(backup_service, "_write_zip",
                        lambda *a, **k: (*echt(*a, **k)[:2], 1))
    with pytest.raises(MU.ModpackZurueckgerollt, match="1 Dateien waren gesperrt"):
        pack.spiele_ein()
    assert _bild(pack.basis) == vorher


def test_kein_update_fuer_einen_anderen_loader():
    class S:
        mc_version, server_type = "1.21.1", "neoforge"

    neo = {"id": "n2", "date": "2026-05-01", "release_channel": "release",
           "mc_versions": ["1.21.1"], "loaders": ["neoforge"]}
    fabric = {**neo, "id": "f2", "date": "2026-05-02", "loaders": ["fabric"]}
    ohne = {**neo, "id": "x", "date": "2026-04-01", "loaders": []}
    assert [e["id"] for e in MU.auswahl(S, [neo, fabric, ohne], None)] == ["n2", "x"]
    assert MU.ist_neuer(MU.auswahl(S, [neo, fabric], None)[0], [neo, fabric], "n2") is False
    # CurseForge nennt den Loader zwischen den Spielversionen.
    cf = {**ohne, "mc_versions": ["1.21.1", "Fabric"]}
    assert MU.auswahl(S, [cf], None) == []


def test_startskript_und_seine_laufzeit_bleiben_zusammen(pack):
    alt = {**ALT, "run.bat": "java @libraries/x", "libraries/x/args.txt": "x", "server.jar": "s"}
    pack.archive["100"] = _pack(alt)
    for name in ("run.bat", "libraries/x/args.txt", "server.jar"):
        ziel = pack.basis / name
        ziel.parent.mkdir(parents=True, exist_ok=True)
        ziel.write_text(alt[name])
    _frei(pack)
    pack.spiele_ein()
    for name in ("run.bat", "libraries/x/args.txt", "server.jar"):
        assert (pack.basis / name).read_text() == alt[name], name


def test_schreibweisen_umgehen_den_schutz_nicht(pack):
    lauf = MU.Lauf(pack.basis, ist_update=True)
    for rel in ("world/level.dat", "./world/level.dat", "world./level.dat", "WORLD/level.dat",
                "server.properties", "server.properties.", "OPS.json"):
        assert lauf.geschuetzt(rel), rel
    assert not lauf.geschuetzt("config/neu.toml") and not lauf.geschuetzt("worldgen.txt")
    for rel in ("..", "../x", "a/../../x", ".. /x", "C:/x", "/x", ""):
        assert not MU._sicherer_pfad(rel), rel


def test_eigene_mod_zwischen_zwei_packzeilen_bleibt_eigen(pack):
    from datetime import datetime, timedelta
    from types import SimpleNamespace as N

    from app.models.installed_content import InstalledContent

    start = datetime(2026, 11, 1, 12, 0)
    for datei, projekt, wann in (("p1.jar", "1", 0), ("dep.jar", "2", 10),
                                 ("mein.jar", "3", 86400 * 5), ("p2.jar", "4", 86400 * 9)):
        (pack.basis / "mods" / datei).write_text(datei)
        pack.db.add(InstalledContent(
            server_id=pack.server.id, provider_name="curseforge", content_type="mod",
            external_project_id=projekt, external_version_id="1", name=datei, file_name=datei,
            installed_at=start + timedelta(seconds=wann)))
    pack.db.commit()
    eintraege = [N(provider_name="curseforge", project_id=p, version_id="1", path="")
                 for p in ("1", "4")]
    dateien = MU._pack_dateien_aus_eintraegen(
        pack.db, pack.server, N(entries=eintraege), pack.basis)
    assert set(dateien) == {"mods/p1.jar", "mods/dep.jar", "mods/p2.jar"}
