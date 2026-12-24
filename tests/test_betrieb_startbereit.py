"""Startbereitschaft des Citybuild-Betriebs [40a, 11.12.2026].

Proben ohne Datenbank: Abzug der Spielerseite (40a-1), Anti-Xray (40a-2), Loeschfrist und
log-ips (40a-3), Servermeldungen (40a-4), Startcheck und Seite (40a-5), Rueckweg vor dem
Jar-Wechsel (40a-6). Die Stellen, die nach aussen sprechen (mysqldump, Meldefaden),
ersetzt conftest; wer den echten Weg prueft, setzt hier das Original wieder ein.
"""
from __future__ import annotations

import json
import os
import time
import zipfile
from pathlib import Path

import pytest
import yaml

SEITE_ZUGANG = {"rechner": "127.0.0.1", "port": "3306", "schema": "spielerseite",
                "benutzer": "spielerseite_manager", "passwort": "geheim-nur-probe-40a"}


def _anmelden(client, rolle, name):
    from app.core.security import hash_password
    from app.db.session import SessionLocal
    from app.models.user import User

    with SessionLocal() as db:
        db.add(User(username=name, password_hash=hash_password("Egal12345!"), role=rolle,
                    is_active=True))
        db.commit()
    assert client.post("/login", data={"username": name, "password": "Egal12345!"},
                       follow_redirects=False).status_code == 303


def _server(tmp_path: Path, slug: str, port: int, *, freimarken: bool = True,
            status: str = "stopped"):
    from app.db.session import SessionLocal
    from app.models.server import Server
    from app.services.app_setting_service import set_backup_storage_root

    basis = tmp_path / slug
    (basis / "world").mkdir(parents=True, exist_ok=True)
    (basis / "world" / "level.dat").write_bytes(b"x" * 32)
    # Sicherungen in den Probeordner - nie ins echte data/backups [Merge 40].
    with SessionLocal() as einstellung:
        set_backup_storage_root(einstellung, str(tmp_path / "sicherungen"))
    (basis / "server.properties").write_text("level-name=world\n", encoding="utf-8",
                                             newline="\n")
    db = SessionLocal()
    server = Server(name=slug, slug=slug, server_type="paper", mc_version="26.3",
                    base_path=str(basis), port=port, status=status, start_mode="command",
                    start_command="java -jar server.jar", freimarken_enabled=freimarken)
    db.add(server)
    db.commit()
    db.refresh(server)
    return server, db


def _gestellt(ziel: Path, text: str = "-- gestellt\n") -> tuple[bool, str]:
    ziel.parent.mkdir(parents=True, exist_ok=True)
    ziel.write_text(text, encoding="utf-8", newline="\n")
    return True, "gesichert (gestellt)."


# ------------------------------------------------------- 40a-1 Spielerseite sichern

def test_40a_1_abzug_der_seite_traegt_bestellungen_und_erklaerungen(monkeypatch, tmp_path):
    """[40a-1] Die aufbewahrungspflichtigen Tabellen stehen ausdruecklich im Aufruf,
    Sitzungen und eingeloeste Codes (Anmelde-Hashes) nicht."""
    from app.services import datenbanksicherung_service as d

    angekommen: list[list[str]] = []

    def beobachtet(werkzeugpfad, zugang, weitere, *, hinein=None, heraus=None):
        angekommen.append(list(weitere))
        assert zugang["benutzer"] == "spielerseite_manager"
        Path(heraus).write_text("-- gestellt\n", encoding="utf-8", newline="\n")
        return True, ""

    monkeypatch.setattr(d, "_zugang_spielerseite", lambda: dict(SEITE_ZUGANG))
    monkeypatch.setattr(d, "werkzeug", lambda: tmp_path / "mariadb-dump.exe")
    monkeypatch.setattr(d, "_lauf", beobachtet)

    gelungen, satz = d.schreibe_abzug_spielerseite(tmp_path / "seite.sql")

    assert gelungen is True and "Spielerseite gesichert" in satz, satz
    weitere = angekommen[0]
    assert "--single-transaction" in weitere and "--add-drop-table" in weitere
    assert "--databases" not in weitere, "sonst landet jedes Einspielen im Betriebsschema"
    schema = weitere.index("spielerseite")
    tabellen = weitere[schema + 1:]
    for pflicht in ("bestellungen", "vertragserklaerungen", "bestellstand",
                    "shop_sortiment"):
        assert pflicht in tabellen, (pflicht, tabellen)
    for nie in ("sitzungen", "eingeloeste_codes"):
        assert nie not in tabellen, nie
    assert "geheim-nur-probe-40a" not in " ".join(weitere)


def test_40a_1_jede_tabelle_des_abzugs_gibt_es_in_der_seite():
    """[40a-1] Eine umbenannte Tabelle fehlte sonst stumm im Abzug."""
    from app.services import datenbanksicherung_service as d

    eigene = json.loads(Path("spielerseite/eigene_tabellen.json").read_text(
        encoding="utf-8"))["tabellen"]
    for tabelle in d.tabellen_spielerseite():
        assert tabelle in eigene, tabelle


def test_40a_1_ohne_spielerseite_kein_satz(tmp_path):
    """[40a-1] Keine Zugangsdatei: die Frage stellt sich nicht - kein Hinweis."""
    from app.services import datenbanksicherung_service as d

    assert d.schreibe_abzug_spielerseite(tmp_path / "x.sql") == (None, None)
    assert not (tmp_path / "x.sql").exists()


def test_40a_1_einspielzeile_als_root_ohne_kennwort(monkeypatch):
    """[40a-1] Der Abzug traegt DROP TABLE - keines der Seitenkonten darf das."""
    from app.services import datenbanksicherung_service as d

    monkeypatch.setattr(d, "_zugang_spielerseite", lambda: dict(SEITE_ZUGANG))
    zeile = d.einspielbefehl_spielerseite("_manager/spielerseite-datenbank.sql")
    assert " -u root -p spielerseite " in zeile, zeile
    assert "geheim-nur-probe-40a" not in zeile and "spielerseite_manager" not in zeile


SEITE_IM_ARCHIV = "_manager/spielerseite-datenbank.sql"


def test_40a_1_vollsicherung_und_wiederherstellung(monkeypatch, tmp_path, client):
    """[40a-1, Pruefer 40] Der Plugin-Abzug liegt im Archiv, der Abzug der Seite NEBEN
    der Zip (Kundendaten - die Zip laedt schon, wer Dateirecht hat). Der Hinweis nennt
    beide, die Wiederherstellung die Einspielzeile; in den Serverordner kommt die Seite
    nie, und Loeschen der Sicherung loescht sie mit."""
    from app.services import backup_service, datenbanksicherung_service as d

    monkeypatch.setattr(d, "schreibe_abzug", lambda ziel: _gestellt(ziel))
    monkeypatch.setattr(d, "schreibe_abzug_spielerseite",
                        lambda ziel: _gestellt(ziel, "-- bestellungen\n"))
    monkeypatch.setattr(d, "_zugang_spielerseite", lambda: dict(SEITE_ZUGANG))
    server, db = _server(tmp_path, "seite-voll", 25961)
    try:
        sicherung = backup_service.create_backup(
            db, server=server, initiated_by_user_id=None, backup_scope="full")
        with zipfile.ZipFile(sicherung.storage_path) as archiv:
            namen = archiv.namelist()
        seite = backup_service.seitenabzug_pfad(sicherung.storage_path)
        inhalt = seite.read_text(encoding="utf-8")
        hinweis = sicherung.datenbank_hinweis or ""
        zeile = backup_service.restore_backup(
            db, server=server, backup=sicherung, initiated_by_user_id=None)
        notizen = zeile.notes or ""
        im_server = list(Path(server.base_path).rglob("*spielerseite*"))
        backup_service.delete_backup(db, backup=sicherung, initiated_by_user_id=None)
        nach_loeschen = seite.exists()
    finally:
        db.close()

    assert d.NAME_IM_ARCHIV in namen and SEITE_IM_ARCHIV not in namen, namen
    assert not any("spielerseite" in n for n in namen), namen
    assert seite.parent == Path(sicherung.storage_path).parent
    assert "bestellungen" in inhalt
    assert hinweis.count("gesichert") == 2, hinweis
    assert im_server == [], "Kundendaten nie in den Serverordner"
    assert "Spielerseite wurde NICHT eingespielt" in notizen, notizen
    assert seite.name in notizen and "-u root -p spielerseite" in notizen, notizen
    assert not nach_loeschen, "der Seitenabzug geht mit der Sicherung"


def test_40a_1_fremder_server_ohne_bestelldaten(monkeypatch, tmp_path, client):
    """[40a-1] Bestelldaten (Mail, Name) gehoeren nicht in die Sicherung eines
    fremden Servers - nur Freimarken-Server ziehen den Abzug der Seite."""
    from app.services import backup_service, datenbanksicherung_service as d

    gerufen = []
    monkeypatch.setattr(d, "schreibe_abzug", lambda ziel: _gestellt(ziel))
    monkeypatch.setattr(d, "schreibe_abzug_spielerseite",
                        lambda ziel: (gerufen.append(ziel), _gestellt(ziel))[1])
    server, db = _server(tmp_path, "fremd", 25962, freimarken=False)
    try:
        sicherung = backup_service.create_backup(
            db, server=server, initiated_by_user_id=None, backup_scope="full")
        with zipfile.ZipFile(sicherung.storage_path) as archiv:
            namen = archiv.namelist()
    finally:
        db.close()
    assert gerufen == []
    assert SEITE_IM_ARCHIV not in namen


def test_40a_1_gescheiterter_seitenabzug_laesst_die_sicherung_gelingen(monkeypatch,
                                                                       tmp_path, client):
    from app.services import backup_service, datenbanksicherung_service as d

    monkeypatch.setattr(d, "schreibe_abzug", lambda ziel: _gestellt(ziel))
    monkeypatch.setattr(d, "schreibe_abzug_spielerseite",
                        lambda ziel: (False, "Abzug der Spielerseite fehlgeschlagen: x"))
    server, db = _server(tmp_path, "seite-kaputt", 25963)
    try:
        sicherung = backup_service.create_backup(
            db, server=server, initiated_by_user_id=None, backup_scope="full")
        status, hinweis = sicherung.status, sicherung.datenbank_hinweis or ""
    finally:
        db.close()
    assert status == "success"
    assert "Spielerseite fehlgeschlagen" in hinweis, hinweis


def test_40a_1_managerordner_im_dateimanager_gesperrt(tmp_path, client):
    """[Pruefer 40] Eine Wiederherstellung entpackt den Plugin-Abzug nach _manager/; die
    Dateiansicht laedt fuer jeden, der den Server nur sieht. Jeder Dateiweg geht durch
    resolve_server_path - dort ist _manager gesperrt, auch ueber Umwege."""
    from app.services import file_service

    server, db = _server(tmp_path, "mgr-ordner", 25990)
    db.close()
    ordner = Path(server.base_path) / "_manager"
    ordner.mkdir()
    (ordner / "freimarken-datenbank.sql").write_text("-- spieler", encoding="utf-8")
    for pfad in ("_manager/freimarken-datenbank.sql", "world/../_manager/freimarken-datenbank.sql",
                 "_MANAGER/freimarken-datenbank.sql", "_manager"):
        with pytest.raises(ValueError, match="gesperrt"):
            file_service.resolve_server_path(server, pfad, must_exist=False)
    with pytest.raises(ValueError, match="gesperrt"):
        file_service.get_download_file(server, "_manager/freimarken-datenbank.sql")
    assert file_service.get_download_file(server, "server.properties").name == "server.properties"


def test_40a_1_seitenabzug_auch_bei_fehlschlag_weg(monkeypatch, tmp_path, client):
    """[Pruefer 40] Scheitert die Sicherung, bleibt kein Seitenabzug ohne Zeile liegen."""
    from app.services import backup_service, datenbanksicherung_service as d

    monkeypatch.setattr(d, "schreibe_abzug", lambda ziel: _gestellt(ziel))
    monkeypatch.setattr(d, "schreibe_abzug_spielerseite", lambda ziel: _gestellt(ziel))

    def kaputt(*a, **k):
        raise OSError("Platte voll")

    monkeypatch.setattr(backup_service, "_write_zip", kaputt)
    server, db = _server(tmp_path, "seite-fehl", 25991)
    try:
        with pytest.raises(ValueError):
            backup_service.create_backup(db, server=server, initiated_by_user_id=None,
                                         backup_scope="full")
        from app.models.backup import Backup
        from sqlalchemy import select

        zeile = db.scalars(select(Backup).where(Backup.server_id == server.id)).first()
        seite = backup_service.seitenabzug_pfad(zeile.storage_path)
    finally:
        db.close()
    assert not seite.exists()


# --------------------------------------------------------------- 40a-2 Anti-Xray

LOHN_CONFIG = """
berufe:
  loehne:
    bergmann:
      abbauen:
        stone: 40
        coal_ore: 150
        diamond_ore: 2200
        deepslate_diamond_ore: 2400
        ancient_debris: 9000
    steinmetz:
      abbauen:
        amethyst_cluster: 800
welten:
  markstadt:
    art: raster
    anzeigename: "Markstadt"
  hochwald:
    art: gewoehnlich
"""

PAPER_WELT = """_version: 31
anticheat:
  anti-xray:
    enabled: false
    engine-mode: 1
    lava-obscures: false
    update-radius: 2
  obfuscation:
    items:
      hide-durability: false
chunks:
  auto-save-interval: default
"""


def _paper_server(tmp_path, slug, port, *, welt=True, config=True):
    server, db = _server(tmp_path, slug, port)
    basis = Path(server.base_path)
    if config:
        (basis / "plugins" / "Freimarken").mkdir(parents=True, exist_ok=True)
        (basis / "plugins" / "Freimarken" / "config.yml").write_text(
            LOHN_CONFIG, encoding="utf-8", newline="\n")
    if welt:
        (basis / "config").mkdir(parents=True, exist_ok=True)
        (basis / "config" / "paper-world-defaults.yml").write_text(
            PAPER_WELT, encoding="utf-8", newline="\n")
    return server, db


def test_40a_2_anti_xray_aus_der_lohntafel(tmp_path, client):
    """[40a-2] Versteckt werden die Erze der Lohntafel, nicht Stein; andere Schluessel
    und die Fassungsnummer von Paper bleiben stehen."""
    from app.services import betrieb_service as b

    server, db = _paper_server(tmp_path, "xray", 25964)
    try:
        satz = b.setze_anti_xray(db, server)
        zweiter = b.setze_anti_xray(db, server)
    finally:
        db.close()
    daten = yaml.safe_load((Path(server.base_path) / b.PAPER_WELT).read_text(
        encoding="utf-8"))
    xray = daten["anticheat"]["anti-xray"]
    assert "Anti-Xray gesetzt" in satz, satz
    assert zweiter == "", "ein zweiter Lauf ohne Aenderung schreibt nichts"
    assert xray["enabled"] is True and xray["engine-mode"] == 2
    assert xray["max-block-height"] == 256  # Nutzerentscheid 12.12. (vorher 64)
    assert set(xray["hidden-blocks"]) == {"coal_ore", "diamond_ore",
                                          "deepslate_diamond_ore", "ancient_debris"}
    assert "stone" in xray["replacement-blocks"]
    assert xray["update-radius"] == 2, "fremde Schluessel bleiben"
    assert daten["_version"] == 31 and daten["chunks"]["auto-save-interval"] == "default"
    assert daten["anticheat"]["obfuscation"]["items"]["hide-durability"] is False


def test_40a_2_ab_lohn_und_einstellungen(tmp_path, client):
    """[40a-2] Die Schwelle und der Modus kommen aus den Einstellungen."""
    from app.services import betrieb_service as b

    server, db = _paper_server(tmp_path, "xray-lohn", 25965)
    try:
        werte = {k: str(int(v)) if isinstance(v, bool) else str(v)
                 for k, v in b.alle(db).items()}
        werte.update({"anti_xray_ab_lohn": "2300", "anti_xray_modus": "3",
                      "anti_xray_hoehe": "40"})
        b.speichere(db, werte)
        b.setze_anti_xray(db, server)
    finally:
        db.close()
    xray = yaml.safe_load((Path(server.base_path) / b.PAPER_WELT).read_text(
        encoding="utf-8"))["anticheat"]["anti-xray"]
    assert set(xray["hidden-blocks"]) == {"deepslate_diamond_ore", "ancient_debris"}
    assert xray["engine-mode"] == 3 and xray["max-block-height"] == 40


def test_40a_2_ohne_paper_datei_wird_sie_mit_anti_xray_angelegt(tmp_path, client):
    """[A59] Fehlt die Datei (erster Start), legt der Manager sie an: nur
    anticheat.anti-xray, kein _version (Paper ergaenzt den Rest selbst)."""
    from app.services import betrieb_service as b

    server, db = _paper_server(tmp_path, "xray-neu", 25966, welt=False)
    try:
        satz = b.setze_anti_xray(db, server)
        soll = b.anti_xray_werte(db, server)
    finally:
        db.close()
    assert "angelegt" in satz, satz
    daten = yaml.safe_load((Path(server.base_path) / b.PAPER_WELT).read_text(
        encoding="utf-8"))
    assert daten == {"anticheat": {"anti-xray": soll}}
    assert "_version" not in daten


def test_a59_schalter_aus_legt_keine_datei_an(tmp_path, client):
    from app.services import betrieb_service as b

    server, db = _paper_server(tmp_path, "xray-neu-aus", 25971, welt=False)
    try:
        werte = {k: str(int(v)) if isinstance(v, bool) else str(v)
                 for k, v in b.alle(db).items()}
        werte.pop("anti_xray")
        b.speichere(db, werte)
        b.vor_dem_start(db, server)
    finally:
        db.close()
    assert not (Path(server.base_path) / b.PAPER_WELT).exists()


def test_a59_vor_dem_start_legt_die_datei_an_und_meldet_es(tmp_path, client):
    """[A59] Der Weg des Server-Starts: Datei fehlt, Schalter an -> angelegt + Startzeile."""
    from app.services import betrieb_service as b

    server, db = _paper_server(tmp_path, "xray-haken-neu", 25975, welt=False)
    try:
        zeilen = b.vor_dem_start(db, server)
        soll = b.anti_xray_werte(db, server)
    finally:
        db.close()
    assert any("Anti-Xray angelegt" in z for z in zeilen), zeilen
    daten = yaml.safe_load((Path(server.base_path) / b.PAPER_WELT).read_text(
        encoding="utf-8"))
    assert daten == {"anticheat": {"anti-xray": soll}}


def test_a59_startcheck_sagt_dass_der_manager_die_datei_anlegt(tmp_path, client):
    from app.services import betrieb_service as b

    server, db = _paper_server(tmp_path, "xray-check-neu", 25976, welt=False)
    try:
        punkte = {p["titel"]: p for p in b.startcheck(db, server)}
    finally:
        db.close()
    assert punkte["Anti-Xray"]["stufe"] == "warnung"
    assert "legt" in punkte["Anti-Xray"]["text"] and "an" in punkte["Anti-Xray"]["text"]
    assert "Paper legt" not in punkte["Anti-Xray"]["text"]
    assert not (Path(server.base_path) / b.PAPER_WELT).exists()


@pytest.mark.parametrize("inhalt", ["", "a: [unclosed\n", "- nur\n- eine Liste\n"])
def test_a59_leere_oder_kaputte_vorhandene_datei_wie_bisher(tmp_path, client, inhalt):
    """Vorhandene Datei: leer wird ergaenzt (nicht 'angelegt'), kaputt/Liste bleibt
    unberuehrt mit Hinweis."""
    from app.services import betrieb_service as b

    server, db = _paper_server(tmp_path, "xray-kaputt-" + str(len(inhalt)), 25977 + len(inhalt),
                               welt=False)
    pfad = Path(server.base_path) / b.PAPER_WELT
    pfad.parent.mkdir(parents=True, exist_ok=True)
    pfad.write_text(inhalt, encoding="utf-8", newline="\n")
    try:
        satz = b.setze_anti_xray(db, server)
    finally:
        db.close()
    if inhalt == "":
        assert satz.startswith("Anti-Xray gesetzt"), satz
        assert "anti-xray" in yaml.safe_load(pfad.read_text(encoding="utf-8"))["anticheat"]
    else:
        assert satz.startswith("Anti-Xray nicht gesetzt"), satz
        assert pfad.read_text(encoding="utf-8") == inhalt


def test_40a_2_ohne_lohntafel_der_rueckfall(tmp_path, client):
    from app.services import betrieb_service as b

    server, db = _paper_server(tmp_path, "xray-rueck", 25967, config=False)
    try:
        werte = b.anti_xray_werte(db, server)
    finally:
        db.close()
    assert werte["hidden-blocks"] == list(b.ERZE_RUECKFALL)


def test_40a_2_und_3_vor_dem_start(tmp_path, client):
    """[40a-2/3] Der Haken setzt log-ips und Anti-Xray; ausgeschaltet bleibt die
    Datei unberuehrt; ein fremder Server bekommt nichts."""
    from app.services import betrieb_service as b
    from app.services import properties_service

    server, db = _paper_server(tmp_path, "haken", 25968)
    fremd, db2 = _server(tmp_path, "haken-fremd", 25969, freimarken=False)
    try:
        zeilen = b.vor_dem_start(db, server)
        assert b.vor_dem_start(db2, fremd) == []
        werte = {k: str(int(v)) if isinstance(v, bool) else str(v)
                 for k, v in b.alle(db).items()}
        werte.pop("anti_xray")
        werte.pop("log_ips")
        b.speichere(db, werte)
        server2, db3 = _paper_server(tmp_path, "haken-aus", 25970)
        try:
            vorher = (Path(server2.base_path) / b.PAPER_WELT).read_text(encoding="utf-8")
            zeilen_aus = b.vor_dem_start(db3, server2)
            # Nochmal: Steht der Wert schon, wird nichts gemeldet und nichts geschrieben.
            assert b.vor_dem_start(db3, server2) == []
            nachher = (Path(server2.base_path) / b.PAPER_WELT).read_text(encoding="utf-8")
        finally:
            db3.close()
    finally:
        db.close()
        db2.close()
    assert properties_service.lies_wert(Path(server.base_path) / "server.properties",
                                        "log-ips") == "true"
    assert properties_service.lies_wert(Path(server2.base_path) / "server.properties",
                                        "log-ips") == "false"
    assert zeilen_aus == ["log-ips=false gesetzt (IP-Adressen werden nicht gespeichert)."]
    assert any("Anti-Xray gesetzt" in z for z in zeilen), zeilen
    assert properties_service.lies_wert(Path(fremd.base_path) / "server.properties",
                                        "log-ips") is None
    assert vorher == nachher


def test_40a_2_nether_und_ende_in_den_ersatzbloecken(tmp_path, client):
    """[Pruefer 40] In Modus 2 verschleiert Paper nur Ersatz- und versteckte Bloecke -
    ohne Netherrack stuende jedes Nether-Erz (ancient_debris) sichtbar an seiner Stelle."""
    from app.services import betrieb_service as b

    server, db = _paper_server(tmp_path, "nether", 25992)
    try:
        ersatz = b.anti_xray_werte(db, server)["replacement-blocks"]
    finally:
        db.close()
    for block in ("netherrack", "basalt", "blackstone", "end_stone", "stone", "deepslate"):
        assert block in ersatz, ersatz


def test_40a_2_paperdatei_atomar(monkeypatch, tmp_path, client):
    """[Pruefer 40] Bricht das Schreiben ab, bleibt die alte Datei ganz (keine halbe YAML)
    und keine .tmp liegen."""
    import yaml as yaml_modul

    from app.services import betrieb_service as b

    server, db = _paper_server(tmp_path, "atomar", 25993)
    pfad = Path(server.base_path) / b.PAPER_WELT
    vorher = pfad.read_text(encoding="utf-8")

    def voll(*a, **k):
        raise OSError("Platte voll")

    monkeypatch.setattr(yaml_modul, "safe_dump", voll)
    try:
        satz = b.setze_anti_xray(db, server)
    finally:
        db.close()
    assert "nicht gesetzt" in satz, satz
    assert pfad.read_text(encoding="utf-8") == vorher
    assert not list(pfad.parent.glob("*.tmp"))


def test_40a_2_der_starthaken_ruft_den_betrieb():
    """[40a-2] Der Haken steht im Start - neben BlueMap, nach dem Plugin."""
    quelle = Path("app/services/process_service.py").read_text(encoding="utf-8")
    assert "betrieb_service.vor_dem_start(db, server)" in quelle
    assert quelle.index("bluemap_service.vor_dem_start(db, server)") < quelle.index(
        "betrieb_service.vor_dem_start(db, server)")


# ---------------------------------------------------- 40a-3 Loeschfrist fuer Logs

def _alt_machen(pfad: Path, tage: int) -> None:
    zeit = time.time() - tage * 86400
    os.utime(pfad, (zeit, zeit))


def test_40a_3_loeschfrist(monkeypatch, tmp_path, client):
    """[40a-3] Alte Session-Logs und gedrehte Serverlogs gehen, latest.log und
    frische Dateien bleiben; Frist 0 loescht nichts."""
    from app.services import betrieb_service as b
    from app.services import central_storage_service

    lokal = tmp_path / "logs-lokal"
    zentral = tmp_path / "logs-zentral"
    monkeypatch.setattr(b, "_proxy_arbeitsordner", lambda: [])  # nie data/ des Rechners
    monkeypatch.setattr(central_storage_service, "_local_logs_dir", lambda: lokal)
    monkeypatch.setattr(central_storage_service, "logs_dir", lambda: zentral)
    dateien = {}
    for name, ordner in (("lokal", lokal), ("zentral", zentral)):
        (ordner / "server_1").mkdir(parents=True)
        alt = ordner / "server_1" / "session-20260101-000000.log"
        neu = ordner / "server_1" / "session-20261210-000000.log"
        alt.write_text("1.2.3.4 joined", encoding="utf-8")
        neu.write_text("neu", encoding="utf-8")
        _alt_machen(alt, 40)
        dateien[name] = (alt, neu)
    server, db = _server(tmp_path, "logs", 25971)
    logs = Path(server.base_path) / "logs"
    logs.mkdir()
    gz_alt, gz_neu, latest = logs / "2026-01-01-1.log.gz", logs / "2026-12-10-1.log.gz", \
        logs / "latest.log"
    for datei in (gz_alt, gz_neu, latest):
        datei.write_bytes(b"x")
    _alt_machen(gz_alt, 40)
    _alt_machen(latest, 40)
    try:
        werte = {k: str(int(v)) if isinstance(v, bool) else str(v)
                 for k, v in b.alle(db).items()}
        werte["log_frist_tage"] = "0"
        b.speichere(db, werte)
        assert b.loesche_alte_logs(db) == 0
        werte["log_frist_tage"] = "30"
        b.speichere(db, werte)
        zahl = b.loesche_alte_logs(db)
    finally:
        db.close()
    assert zahl == 3, zahl
    for alt, neu in dateien.values():
        assert not alt.exists() and neu.exists()
    assert not gz_alt.exists() and gz_neu.exists()
    assert latest.exists(), "latest.log schreibt der laufende Server"


def test_40a_3_proxy_logs_gedreht_und_geloescht(monkeypatch, tmp_path, client):
    """[Pruefer 40] velocity.log waechst mit "ab" endlos (IPs), ihr Alter ist immer frisch.
    Beim Start wird sie gedreht; die gedrehten fallen unter die Frist, die aktive nie."""
    from app.services import betrieb_service as b
    from app.services import central_storage_service

    monkeypatch.setattr(b, "drehe_log", b.ORIGINAL["drehe_log"])
    lokal = tmp_path / "plogs"
    via = tmp_path / "viaproxy"
    via.mkdir()
    via_alt = via / "viaproxy-20260101-000000.log"
    via_alt.write_text("5.6.7.8", encoding="utf-8")
    _alt_machen(via_alt, 40)
    monkeypatch.setattr(b, "_proxy_arbeitsordner", lambda: [(via, "viaproxy-*.log")])
    monkeypatch.setattr(central_storage_service, "_local_logs_dir", lambda: lokal)
    monkeypatch.setattr(central_storage_service, "logs_dir", lambda: lokal)
    velo = lokal / "velocity"
    velo.mkdir(parents=True)
    aktiv = velo / "velocity.log"
    aktiv.write_text("1.2.3.4 verbunden", encoding="utf-8")
    _alt_machen(aktiv, 40)
    b.drehe_log(aktiv)
    gedreht = list(velo.glob("velocity-*.log"))
    assert not aktiv.exists() and len(gedreht) == 1, gedreht
    os.utime(gedreht[0], (time.time() - 40 * 86400,) * 2)
    aktiv.write_text("neu", encoding="utf-8")
    _alt_machen(aktiv, 40)
    b.drehe_log(velo / "fehlt.log")  # wirft nie
    with __import__("app.db.session", fromlist=["SessionLocal"]).SessionLocal() as db:
        zahl = b.loesche_alte_logs(db)
    assert zahl == 2 and not gedreht[0].exists() and not via_alt.exists(), zahl
    assert aktiv.exists(), "die aktive Datei haelt der laufende Proxy offen"


def test_40a_3_proxy_start_dreht_vorher():
    """Beide Proxy-Starts drehen ihr Log, bevor sie es mit "ab" oeffnen."""
    for datei, oeffnen in (("app/services/proxy_service.py", 'open(_proxy_log_path(), "ab")'),
                           ("app/services/viaproxy_service.py", 'open(wd / "viaproxy.log", "ab")')):
        quelle = Path(datei).read_text(encoding="utf-8")
        assert quelle.index("betrieb_service.drehe_log(") < quelle.index(oeffnen), datei


def test_40a_3_vorgabe_dreissig_tage(client):
    from app.db.session import SessionLocal
    from app.services import betrieb_service as b

    with SessionLocal() as db:
        assert b.lies(db, "log_frist_tage") == 30
        assert b.lies(db, "log_ips") is True


def test_40a_3_der_leerlauftakt_ruft_die_frist():
    quelle = Path("app/services/sleep_proxy_service.py").read_text(encoding="utf-8")
    assert "betrieb_service.maybe_loesche_alte_logs()" in quelle


# ------------------------------------------------------- 40a-4 Servermeldungen

def test_40a_4_absturz_ab_werk_start_und_stopp_nicht(client, tmp_path, _nie_wirklich_betrieb):
    """[40a-4] Absturz meldet ab Werk, Start und Stopp erst nach dem Einschalten."""
    from app.services import betrieb_service as b

    server, db = _server(tmp_path, "meldung", 25972)
    try:
        assert b.melde_server(db, server, "absturz", code=137) is True
        assert b.melde_server(db, server, "start") is False
        assert b.melde_server(db, server, "stopp") is False
        werte = {k: str(int(v)) if isinstance(v, bool) else str(v)
                 for k, v in b.alle(db).items()}
        werte.update({"meldung_start": "1", "meldung_stopp": "1"})
        werte.pop("meldung_absturz")
        b.speichere(db, werte)
        assert b.melde_server(db, server, "start") is True
        assert b.melde_server(db, server, "stopp") is True
        assert b.melde_server(db, server, "absturz") is False
    finally:
        db.close()
    meldungen = _nie_wirklich_betrieb["meldung"]
    assert meldungen[0] == ("Server abgestuerzt: meldung",
                            "meldung ist abgestuerzt (Exit-Code 137).")
    assert [m[0] for m in meldungen[1:]] == ["Server gestartet: meldung",
                                             "Server gestoppt: meldung"]


@pytest.mark.parametrize("vorher, erwartet", [("running", "Server abgestuerzt"),
                                               ("starting", "Server abgestuerzt"),
                                               ("stopping", None),
                                               ("restarting", None)])
def test_40a_4_am_zustandswechsel(client, tmp_path, _nie_wirklich_betrieb, vorher,
                                  erwartet):
    """[40a-4] _mark_server_stopped meldet den Absturz; ein Stopp ist ab Werk still,
    ein Neustart immer."""
    from app.services import process_service

    server, db = _server(tmp_path, "wechsel-" + vorher, 25973, status=vorher)
    nummer = server.id
    db.close()
    process_service._mark_server_stopped(nummer, 1)
    titel = [m[0] for m in _nie_wirklich_betrieb["meldung"]]
    if erwartet is None:
        assert titel == []
    else:
        assert titel == [erwartet + ": wechsel-" + vorher]


def test_40a_4_exit_code_null_ist_kein_absturz(client, tmp_path, _nie_wirklich_betrieb):
    """[Pruefer 40] /stop im Spiel: Exit-Code 0 aus "running" ist ein Stopp - ab Werk
    still, kein Absturz-Alarm. Mit Schalter an: Stoppmeldung."""
    from app.db.session import SessionLocal
    from app.services import betrieb_service as b
    from app.services import process_service

    server, db = _server(tmp_path, "stop-im-spiel", 25994, status="running")
    nummer = server.id
    db.close()
    process_service._mark_server_stopped(nummer, 0)
    assert _nie_wirklich_betrieb["meldung"] == []
    with SessionLocal() as db:
        werte = {k: str(int(v)) if isinstance(v, bool) else str(v)
                 for k, v in b.alle(db).items()}
        werte["meldung_stopp"] = "1"
        b.speichere(db, werte)
        from app.models.server import Server

        db.get(Server, nummer).status = "running"
        db.commit()
    process_service._mark_server_stopped(nummer, 0)
    assert [m[0] for m in _nie_wirklich_betrieb["meldung"]] == [
        "Server gestoppt: stop-im-spiel"]


def test_40a_4_abgleich_meldet_den_stopp(client, tmp_path, _nie_wirklich_betrieb,
                                         monkeypatch):
    """[Pruefer 40] Kommt der Abgleich dem Ausgabe-Faden zuvor (stopping -> stopped),
    meldet ER den Stopp - sonst ginge er verloren."""
    from app.services import betrieb_service as b
    from app.services import process_service

    monkeypatch.setattr(process_service, "find_process_ids_for_server_path", lambda p: [])
    server, db = _server(tmp_path, "abgleich-stopp", 25995, status="stopping")
    try:
        werte = {k: str(int(v)) if isinstance(v, bool) else str(v)
                 for k, v in b.alle(db).items()}
        werte["meldung_stopp"] = "1"
        b.speichere(db, werte)
        process_service.refresh_runtime_states(db, [server])
        status = server.status
    finally:
        db.close()
    assert status == "stopped"
    assert [m[0] for m in _nie_wirklich_betrieb["meldung"]] == [
        "Server gestoppt: abgleich-stopp"]


def test_40a_4_der_echte_faden_spricht_ueber_melde(monkeypatch):
    """[40a-4] Der Faden ruft meldung_service.melde - und ein Wurf dort kippt nichts."""
    from app.services import betrieb_service as b
    from app.services import meldung_service

    gesehen = []

    def melde(titel, text, **_):
        gesehen.append((titel, text))
        raise RuntimeError("Postfach weg")

    monkeypatch.setattr(meldung_service, "melde", melde)
    b._sende("T", "X")
    assert gesehen == [("T", "X")]


# ------------------------------------------------- 40a-5 Startcheck und Seite

def test_40a_5_startcheck_nennt_was_fehlt(tmp_path, client):
    """[40a-5] Welt ohne anzeigename, Op aus der Manager-Liste, log-ips, Anti-Xray -
    und die Spieldatenbank fehlt (Satz, kein Wurf)."""
    from app.services import betrieb_service as b
    from app.services import global_access_service

    server, db = _paper_server(tmp_path, "check", 25974)
    basis = Path(server.base_path)
    fest = global_access_service.geschuetzte_ops()[0]["name"]
    (basis / "ops.json").write_text(json.dumps([{"name": fest, "level": 4},
                                                {"name": "Gast", "level": 4}]),
                                    encoding="utf-8")
    try:
        punkte = {p["titel"]: p for p in b.startcheck(db, server)}
    finally:
        db.close()
    assert punkte["Welten"]["stufe"] == "warnung" and "hochwald" in punkte["Welten"]["text"]
    assert "markstadt" not in punkte["Welten"]["text"]
    assert punkte["Operatoren"]["stufe"] == "warnung"
    assert "Gast" in punkte["Operatoren"]["text"]
    assert fest not in punkte["Operatoren"]["text"]
    assert punkte["log-ips"]["stufe"] == "warnung"
    assert punkte["Anti-Xray"]["stufe"] == "warnung"
    assert punkte["Spielschema"]["stufe"] == "fehler"
    # ohne Zugangsdatei "warnung"; mit (nach dem Merge) sperrt conftest die Verbindung
    assert punkte["Spielerseite"]["stufe"] in ("warnung", "fehler")
    assert "Testdaten" in punkte


def test_40a_5_der_feste_operator_ist_kein_punkt(tmp_path, client):
    """Entscheid 24.12.2026: Er ist immer Op, ein Hinweis darauf ist nur Laerm."""
    from app.services import betrieb_service as b
    from app.services import global_access_service

    server, db = _paper_server(tmp_path, "check-op", 25976)
    fest = global_access_service.geschuetzte_ops()[0]["name"]
    (Path(server.base_path) / "ops.json").write_text(
        json.dumps([{"name": fest.upper(), "level": 4}]), encoding="utf-8")
    try:
        titel = [p["titel"] for p in b.startcheck(db, server)]
    finally:
        db.close()
    assert "Operatoren" not in titel


def test_40a_5_startcheck_aendert_nichts(tmp_path, client):
    from app.services import betrieb_service as b

    server, db = _paper_server(tmp_path, "check-ruhig", 25975)
    basis = Path(server.base_path)
    vorher = {p: p.read_bytes() for p in basis.rglob("*") if p.is_file()}
    try:
        b.startcheck(db, server)
    finally:
        db.close()
    nachher = {p: p.read_bytes() for p in basis.rglob("*") if p.is_file()}
    assert vorher == nachher


def test_40a_5_seite_und_rechte(client, tmp_path):
    """[40a-5] Admin sieht die Seite und den Startcheck, aendern darf nur Super-Admin."""
    server, db = _paper_server(tmp_path, "seite", 25976)
    db.close()
    _anmelden(client, "admin", "verwalter")
    seite = client.get("/freimarken/betrieb")
    assert seite.status_code == 200 and "Startcheck" in seite.text
    assert 'href="/freimarken/betrieb"' in seite.text
    assert client.get("/freimarken/betrieb?pruefen=1").status_code == 200
    abgewiesen = client.post("/freimarken/betrieb/einstellungen",
                             data={"log_frist_tage": "7"}, follow_redirects=False)
    assert abgewiesen.status_code == 403
    client.post("/logout")
    _anmelden(client, "super_admin", "chef")
    geprueft = client.get("/freimarken/betrieb?pruefen=1").text
    assert "ohne anzeigename: hochwald" in geprueft, "der Startcheck steht auf der Seite"
    client.post("/logout")
    _anmelden(client, "moderator", "moder")
    assert client.get("/freimarken/betrieb").status_code == 403


def test_40a_5_speichern(client):
    from app.db.session import SessionLocal
    from app.services import betrieb_service as b

    _anmelden(client, "super_admin", "chef")
    with SessionLocal() as db:
        werte = {k: str(int(v)) if isinstance(v, bool) else str(v)
                 for k, v in b.alle(db).items()}
    werte["log_frist_tage"] = "abc"
    antwort = client.post("/freimarken/betrieb/einstellungen", data=werte,
                          follow_redirects=False)
    assert antwort.status_code == 303
    with SessionLocal() as db:
        assert b.lies(db, "log_frist_tage") == 30, "nichts halb gespeichert"
    werte["log_frist_tage"] = "14"
    werte.pop("meldung_absturz")
    client.post("/freimarken/betrieb/einstellungen", data=werte, follow_redirects=False)
    with SessionLocal() as db:
        assert b.lies(db, "log_frist_tage") == 14
        assert b.lies(db, "meldung_absturz") is False


def test_40a_5_wiki_seiten_sind_verlinkt():
    ordner = Path("app/assets/wiki_team")
    start = (ordner / "start.md").read_text(encoding="utf-8")
    for slug in ("erster-live-start", "plugin-rueckweg"):
        assert (ordner / (slug + ".md")).is_file(), slug
        assert "[[" + slug + "]]" in start, slug
    ablauf = (ordner / "erster-live-start.md").read_text(encoding="utf-8")
    stelle = 0
    # Seit E41 automatisch; die Whitelist-Phase ist ein Schalter im Betrieb.
    for schritt in ("## 1. Plugin (automatisch)", "spielerseite_bereitstellen.ps1",
                    "datenbank_einrichten.ps1", "## 3. Bauseite (automatisch)",
                    "anzeigename", "## 5. Team-Wiki (automatisch)", "Hafenwerder",
                    "Vorgabe 256", "Probephase (Whitelist per Schalter)"):
        stelle = ablauf.index(schritt, stelle)  # wirft, wenn die Reihenfolge nicht stimmt


# ------------------------------------------------- 40a-6 Rueckweg vor Jar-Wechsel

@pytest.fixture()
def rueckweg(monkeypatch, tmp_path, client):
    """Das Original statt der Attrappe, die Wurzel im tmp, der Abzug gestellt."""
    from app.services import betrieb_service as b
    from app.services import datenbanksicherung_service as d

    monkeypatch.setattr(b, "sichere_vor_jarwechsel", b.ORIGINAL["sichere_vor_jarwechsel"])
    wurzel = tmp_path / "sicherungen" / b.RUECKWEG_ORDNER
    monkeypatch.setattr(b, "rueckweg_wurzel", lambda db: wurzel)
    abzuege = []
    monkeypatch.setattr(d, "schreibe_abzug",
                        lambda ziel: (abzuege.append(ziel), _gestellt(ziel))[1])
    return {"wurzel": wurzel, "abzuege": abzuege}


def _jar(pfad: Path, inhalt: bytes) -> Path:
    pfad.parent.mkdir(parents=True, exist_ok=True)
    pfad.write_bytes(inhalt)
    return pfad


def test_40a_6_ein_abzug_je_neuem_jar(rueckweg, tmp_path):
    """[40a-6] Altes Jar je Server, EIN Abzug je neuem Jar; gleiches Jar: nichts."""
    from app.services import betrieb_service as b

    class S:
        def __init__(self, slug):
            self.slug, self.id = slug, slug

    neu = _jar(tmp_path / "gebaut" / "Freimarken.jar", b"NEU")
    alt_a = _jar(tmp_path / "a" / "plugins" / "Freimarken.jar", b"ALT")
    alt_b = _jar(tmp_path / "b" / "plugins" / "Freimarken.jar", b"ALT")

    satz_a = b.sichere_vor_jarwechsel(neu, server=S("a"), altes_jar=alt_a)
    satz_b = b.sichere_vor_jarwechsel(neu, server=S("b"), altes_jar=alt_b)
    gleich = b.sichere_vor_jarwechsel(neu, server=S("c"), altes_jar=neu)

    ordner = list(rueckweg["wurzel"].iterdir())
    assert len(ordner) == 1, ordner
    assert len(rueckweg["abzuege"]) == 1, "die Datenbank teilen sich alle Server"
    assert (ordner[0] / b.RUECKWEG_ABZUG).is_file()
    assert (ordner[0] / "Freimarken-vorher-a.jar.alt").read_bytes() == b"ALT"
    assert (ordner[0] / "Freimarken-vorher-b.jar.alt").is_file()
    assert not list(ordner[0].glob("*.jar")), "nie als .jar - Paper laedt jedes Jar"
    assert "Datenbankabzug gezogen" in satz_a and "Datenbankabzug" not in satz_b
    assert gleich == ""


def test_40a_6_nur_die_letzten_behalten(rueckweg, tmp_path):
    from app.services import betrieb_service as b

    for nummer in range(5):
        alt = rueckweg["wurzel"] / f"2026010{nummer}-000000-{nummer:012d}"
        alt.mkdir(parents=True)
    neu = _jar(tmp_path / "Freimarken.jar", b"NEU2")
    b.sichere_vor_jarwechsel(neu)
    namen = sorted(p.name for p in rueckweg["wurzel"].iterdir())
    assert len(namen) == 3 and not namen[0].startswith("20260100"), namen


def test_40a_6_ohne_abzug_laut_aber_kein_halt(rueckweg, monkeypatch, tmp_path):
    from app.services import betrieb_service as b
    from app.services import datenbanksicherung_service as d

    monkeypatch.setattr(d, "schreibe_abzug", lambda ziel: (False, "MariaDB schweigt"))
    neu = _jar(tmp_path / "Freimarken.jar", b"NEU3")
    satz = b.sichere_vor_jarwechsel(neu)
    assert "ACHTUNG: KEIN Datenbankabzug" in satz and "MariaDB schweigt" in satz


def test_40a_6_schalter_aus(rueckweg, tmp_path, client):
    from app.db.session import SessionLocal
    from app.services import betrieb_service as b

    with SessionLocal() as db:
        werte = {k: str(int(v)) if isinstance(v, bool) else str(v)
                 for k, v in b.alle(db).items()}
        werte.pop("jar_abzug")
        b.speichere(db, werte)
    neu = _jar(tmp_path / "Freimarken.jar", b"NEU4")
    assert b.sichere_vor_jarwechsel(neu) == ""
    assert rueckweg["abzuege"] == []


def test_40a_6_lege_jar_ab_sichert_vorher_und_achtet_die_sperre(monkeypatch, tmp_path,
                                                                 client,
                                                                 _nie_wirklich_betrieb):
    """[40a-6] Der Rueckweg kommt VOR dem Kopieren; mit plugin-sperre.txt kein Wechsel,
    und vor_dem_start baut dann gar nicht erst."""
    from app.services import freimarken_einrichtung_service as e

    server, db = _server(tmp_path, "jar", 25977)
    db.close()
    neu = _jar(tmp_path / "gebaut" / "Freimarken.jar", b"NEU5")
    alt = _jar(Path(server.base_path) / "plugins" / "Freimarken.jar", b"ALT5")
    monkeypatch.setattr(e, "jar_pfad", lambda: neu)
    monkeypatch.setattr(e, "_neue_rechte", lambda *a: "")

    ok, satz = e.lege_jar_ab(server)
    assert ok, satz
    assert _nie_wirklich_betrieb["jar"] == [(neu, server.id, alt)]
    assert alt.read_bytes() == b"NEU5"

    sperre = Path(server.base_path) / e.SPERR_DATEI
    sperre.parent.mkdir(parents=True, exist_ok=True)
    sperre.write_text("x", encoding="utf-8")
    alt.write_bytes(b"ALT5")
    ok, satz = e.lege_jar_ab(server)
    assert not ok and "gesperrt" in satz and alt.read_bytes() == b"ALT5"

    monkeypatch.setattr(e, "baue_plugin",
                        lambda db: pytest.fail("bei Sperre wird nicht gebaut"))
    assert e.vor_dem_start(None, server) == ["Gesperrt bei: jar. " + e.SPERR_SATZ]


def _schemalauf_attrappen(monkeypatch, tmp_path, e, reihe):
    import subprocess

    zugang = tmp_path / "zugang.properties"
    zugang.write_text("x=1\n", encoding="utf-8")
    jar = _jar(tmp_path / "gebaut" / "Freimarken.jar", b"NEU-S")
    monkeypatch.setattr(e, "PFAD_ZUGANG", zugang)
    monkeypatch.setattr(e, "jar_pfad", lambda: jar)
    monkeypatch.setattr(e, "_java_heim", lambda db: str(tmp_path / "jdk"))

    def lauf(befehl, **_):
        reihe.append("schemalauf")
        return subprocess.CompletedProcess(befehl, 1, "", "")

    monkeypatch.setattr(e.subprocess, "run", lauf)
    return jar


def test_40a_6_der_schemalauf_sichert_vorher(monkeypatch, tmp_path, client,
                                             _nie_wirklich_betrieb):
    """[40a-6] Der SchemaLauf hebt das Schema - der Abzug liegt DAVOR (Aufruf, nicht
    Quelltextsuche)."""
    from app.services import betrieb_service as b
    from app.services import freimarken_einrichtung_service as e

    reihe: list[str] = []
    jar = _schemalauf_attrappen(monkeypatch, tmp_path, e, reihe)
    monkeypatch.setattr(b, "sichere_vor_jarwechsel",
                        lambda neu, **k: (reihe.append("abzug:" + neu.name), "")[1])
    from app.db.session import SessionLocal

    with SessionLocal() as db:
        code, _ = e.lege_schema_an(db, bauen=False)
    assert code == 1 and reihe == ["abzug:" + jar.name, "schemalauf"], reihe


def test_40a_6_sperre_irgendwo_haelt_schemalauf_und_jar(monkeypatch, tmp_path, client,
                                                       _nie_wirklich_betrieb):
    """[Pruefer 40, hoch] Die Sperre EINES Freimarken-Servers haelt den SchemaLauf (das
    Schema gehoert allen) und das Ablegen auf jedem anderen Server auf."""
    from app.services import freimarken_einrichtung_service as e

    reihe: list[str] = []
    _schemalauf_attrappen(monkeypatch, tmp_path, e, reihe)
    monkeypatch.setattr(e, "_neue_rechte", lambda *a: "")
    gesperrt, db = _server(tmp_path, "zurueck", 25996)
    anderer, db2 = _server(tmp_path, "zweiter", 25997)
    db2.close()
    monkeypatch.setattr(e, "baue_plugin",
                        lambda db: pytest.fail("bei Sperre wird nicht gebaut"))
    try:
        alt = _jar(Path(anderer.base_path) / "plugins" / "Freimarken.jar", b"ALT-Z")
        sperre = Path(gesperrt.base_path) / e.SPERR_DATEI
        sperre.parent.mkdir(parents=True, exist_ok=True)
        sperre.write_text("x", encoding="utf-8")
        code, text = e.lege_schema_an(db, bauen=True)
        anderer = db.get(type(anderer), anderer.id)
        ok, satz = e.lege_jar_ab(anderer)
        sperre.unlink()
        code_frei, _ = e.lege_schema_an(db, bauen=False)
    finally:
        db.close()
    assert code == 1 and e.SPERR_SATZ in text and "zurueck" in text, text
    assert not ok and "zurueck" in satz and alt.read_bytes() == b"ALT-Z", satz
    assert reihe == ["schemalauf"], "erst ohne Sperre laeuft der SchemaLauf"
    assert code_frei == 1


def test_40a_6_wiederholter_wechsel_bekommt_frischen_abzug(rueckweg, tmp_path, client):
    """[Pruefer 40] A->B, Rueckweg zu A, spaeter wieder B: neuer Ordner, frischer Abzug -
    sonst ginge die Spielzeit seit dem ersten Wechsel beim zweiten Rueckweg verloren."""
    from app.services import betrieb_service as b

    server, db = _server(tmp_path, "wieder", 25998)
    db.close()
    neu = _jar(tmp_path / "gebaut" / "Freimarken.jar", b"JAR-B")
    plugin = _jar(Path(server.base_path) / "plugins" / "Freimarken.jar", b"JAR-A")

    erst = b.sichere_vor_jarwechsel(neu, server=server, altes_jar=plugin)
    plugin.write_bytes(b"JAR-B")                     # Wechsel A -> B
    assert b.sichere_vor_jarwechsel(neu, server=server, altes_jar=plugin) == ""
    plugin.write_bytes(b"JAR-A")                     # Rueckweg von Hand
    schema = b.sichere_vor_jarwechsel(neu)           # SchemaLauf vor dem zweiten B
    zweit = b.sichere_vor_jarwechsel(neu, server=server, altes_jar=plugin)

    ordner = sorted(p for p in rueckweg["wurzel"].iterdir() if p.is_dir())
    assert len(ordner) == 2, ordner
    assert len(rueckweg["abzuege"]) == 2, rueckweg["abzuege"]
    assert "Datenbankabzug gezogen" in erst and "Datenbankabzug gezogen" in schema
    assert "altes Jar aufgehoben" in zweit and "Datenbankabzug" not in zweit
    assert (ordner[1] / ("Freimarken-vorher-" + server.slug + ".jar.alt")).is_file()


def test_40a_6_gescheiterter_abzug_wird_nicht_nachgezogen(rueckweg, monkeypatch,
                                                         tmp_path, client):
    """[Pruefer 40] Scheitert der Abzug vor dem SchemaLauf, waere ein spaeterer Abzug im
    selben Ordner schon NACH der Hebung - er wird nicht gezogen, der Ordner sagt es."""
    from app.services import betrieb_service as b
    from app.services import datenbanksicherung_service as d

    class S:
        slug, id = "spaet", "spaet"

    monkeypatch.setattr(d, "schreibe_abzug", lambda ziel: (False, "Frist"))
    neu = _jar(tmp_path / "Freimarken.jar", b"NEU-F")
    erst = b.sichere_vor_jarwechsel(neu)
    monkeypatch.setattr(d, "schreibe_abzug",
                        lambda ziel: (rueckweg["abzuege"].append(ziel), _gestellt(ziel))[1])
    alt = _jar(tmp_path / "s" / "plugins" / "Freimarken.jar", b"ALT-F")
    spaeter = b.sichere_vor_jarwechsel(neu, server=S(), altes_jar=alt)
    ordner = list(rueckweg["wurzel"].iterdir())
    assert "ACHTUNG: KEIN Datenbankabzug" in erst
    assert rueckweg["abzuege"] == [] and not (ordner[0] / b.RUECKWEG_ABZUG).exists()
    assert (ordner[0] / b.RUECKWEG_ABZUG_FEHLT).is_file()
    assert "KEIN Datenbankabzug von vor dem Wechsel" in spaeter, spaeter


def test_40a_6_ersteinrichtung_ohne_rueckweg(rueckweg, tmp_path):
    """[40a-6] Ohne altes Jar (erste Einrichtung) gibt es keinen Stand zum Zurueckkehren."""
    from app.services import betrieb_service as b

    class S:
        slug, id = "neu", 1

    neu = _jar(tmp_path / "Freimarken.jar", b"NEU6")
    assert b.sichere_vor_jarwechsel(neu, server=S(), altes_jar=tmp_path / "fehlt.jar") == ""
    assert rueckweg["abzuege"] == []
