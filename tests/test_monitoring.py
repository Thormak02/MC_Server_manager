"""Proben fuer das Monitoring: TPS lesen, Verlauf verdichten, Lag-Berichte, Absturzanalyse,
Rechte der Schnittstelle. Es wird nirgends ein echter Konsolenbefehl gesendet."""
from pathlib import Path

import pytest


@pytest.fixture()
def mon(tmp_path, monkeypatch):
    """Monitoring-Datenbank im tmp-Ordner, leerer Speicherzustand."""
    from app.services import monitoring_service as ms

    monkeypatch.setattr(ms, "db_pfad", lambda: tmp_path / "mon.db")
    monkeypatch.setattr(ms, "_host_last", lambda: (35.0, 50.0))
    ms._setze_zustand_fuer_proben()
    yield ms
    ms._setze_zustand_fuer_proben()


def _login(client, name="admin", passwort="admin123!"):
    antwort = client.post("/login", data={"username": name, "password": passwort},
                          follow_redirects=False)
    assert antwort.status_code == 303


def _server(db, base: Path, *, name="Mon", slug="mon", typ="paper"):
    from app.models.server import Server

    base.mkdir(parents=True, exist_ok=True)
    srv = Server(name=name, slug=slug, server_type=typ, mc_version="1.21.11",
                 base_path=str(base), port=25601, status="stopped", start_mode="command",
                 memory_max_mb=4096)
    db.add(srv)
    db.commit()
    db.refresh(srv)
    return srv


# ------------------------------------------------------------------ TPS lesen

def test_tps_antwort_mit_farben_stern_und_mspt(mon):
    zeilen = [
        "[12:00:00] [12:00:00 INFO]: \u00a76TPS from last 1m, 5m, 15m: \u00a7a*20.03, \u00a7a19.5, \u00a7a18.0",
        "[12:00:00] [12:00:00 INFO]: \x1b[0;33mServer tick times (avg/min/max) from last 5s, 10s, 1m:\x1b[m",
        "[12:00:00] [12:00:00 INFO]: \u25f4 \x1b[0;32m1.2/0.4/3.0, 1.4/0.4/5.0, 2.5/0.3/40.1\x1b[m",
    ]
    werte = mon.lies_tps_antwort(zeilen)
    assert werte == {"tps_1m": 20.0, "tps_5m": 19.5, "mspt": 2.5}


def test_tps_antwort_ohne_mspt_kopf_nimmt_keine_fremde_zeile(mon):
    zeilen = ["[x] TPS from last 1m, 5m, 15m: 12.0, 14.0, 16.0",
              "[x] Spieler 1/2/3, 4/5/6, 7/8/9 irgendwas"]
    werte = mon.lies_tps_antwort(zeilen)
    assert werte["tps_1m"] == 12.0 and werte["mspt"] is None


def test_tps_nur_fuer_paper_purpur_spigot(mon):
    assert mon.tps_befehle("Paper") == ("tps", "mspt")
    assert mon.tps_befehle("spigot") == ("tps",)
    for typ in ("vanilla", "forge", "neoforge", "fabric", "folia", "bukkit", None):
        assert mon.tps_befehle(typ) == ()


def test_frage_tps_sendet_nichts_an_einen_nicht_bereiten_server(mon):
    # Kein Prozess in der Registry -> keine Abfrage, kein Wert.
    assert mon.frage_tps(987654, "paper") is None


# ------------------------------------------------------------------ Verlauf

def test_verlauf_und_verdichtung(mon):
    jetzt = 1_800_000_000
    alt = jetzt - 50 * 3600  # aelter als 48 h
    for i in range(120):  # zwei Stunden Minutenwerte, alt
        mon.speichere_messwert(1, alt + i * 60, cpu=10.0 + (i % 2) * 10, ram_mb=1000.0,
                               spieler=i % 5, tps=19.0 if i % 10 else 12.0)
    for i in range(30):  # frische Werte
        mon.speichere_messwert(1, jetzt - i * 60, cpu=50.0, ram_mb=2000.0, spieler=3)
    mon.speichere_messwert(1, jetzt - 40 * 86400, cpu=1.0, ram_mb=1.0, spieler=0)  # zu alt

    ergebnis = mon.verdichte(jetzt, bekannte_server={1})
    assert ergebnis["verdichtet"] == 120
    assert ergebnis["geloescht"] >= 1

    with mon._db() as con:
        stufen = dict(con.execute(
            "SELECT stufe, COUNT(*) FROM messwerte WHERE server_id = 1 GROUP BY stufe").fetchall())
        std = con.execute("SELECT * FROM messwerte WHERE stufe = 'std' ORDER BY ts").fetchall()
    assert stufen["min"] == 30
    assert stufen["std"] in (2, 3)  # zwei Stunden, je nach Stundengrenze drei Eimer
    assert all(abs(z["cpu"] - 15.0) < 5.1 for z in std)
    assert min(z["tps_min"] for z in std) == 12.0
    assert max(z["spieler"] for z in std) == 4

    v = mon.verlauf(1, "1h", jetzt=jetzt)
    assert len(v["punkte"]) == 30 and v["eimer"] == 60
    v7 = mon.verlauf(1, "7d", jetzt=jetzt)
    assert 1 <= len(v7["punkte"]) <= mon.PUNKTE_HOECHSTENS
    assert mon.verlauf(1, "unsinn", jetzt=jetzt)["zeitraum"] == "24h"


def test_verdichtung_raeumt_geloeschte_server(mon):
    mon.speichere_messwert(7, 1_800_000_000, cpu=1.0, ram_mb=1.0, spieler=0)
    mon.speichere_einstellungen(7, dict(mon.VORGABEN))
    assert mon.verdichte(1_800_000_000, bekannte_server={1})["verwaist"] == 1
    assert mon.lies_einstellungen(7) == mon.VORGABEN


# ------------------------------------------------------------------ Lag

def test_lag_genau_ein_bericht_je_phase(mon):
    einst = {"tps_an": True, "tps_minuten": 5, "schwelle": 18.0, "lag_minuten": 10}
    t = 1_800_000_000
    for i in range(6):
        mon.speichere_messwert(3, t + i * 300, cpu=150.0, ram_mb=3900.0, spieler=4,
                               tps=12.0 + i * 0.1)
    assert mon.pruefe_lag(3, 12.0, t, einst, ram_limit_mb=4096) is None  # erst einmal unter
    erste = mon.pruefe_lag(3, 12.1, t + 300, einst, ram_limit_mb=4096)
    assert erste is not None
    assert mon.pruefe_lag(3, 11.0, t + 600, einst, ram_limit_mb=4096) == erste
    assert mon.lag_zustand(3)["aktiv"] is True
    assert mon.pruefe_lag(3, 19.9, t + 900, einst) is None  # erholt
    assert mon.lag_zustand(3)["aktiv"] is False

    berichte = mon.lag_berichte(3)
    assert len(berichte) == 1
    b = berichte[0]
    assert b["ende"] == t + 900 and b["beginn"] == t - 300
    assert "unter 18,0" in b["text"] and "Speicherbereinigung" in b["text"]

    # Neue Phase -> zweiter Bericht
    mon.pruefe_lag(3, 10.0, t + 1200, einst)
    mon.pruefe_lag(3, 10.0, t + 1500, einst)
    assert len(mon.lag_berichte(3)) == 2


def test_lag_ende_wenn_server_aus(mon):
    einst = {"tps_an": True, "tps_minuten": 1, "schwelle": 18.0, "lag_minuten": 1}
    mon.speichere_messwert(4, 100, cpu=1.0, ram_mb=1.0, spieler=0, tps=5.0)
    bericht = mon.pruefe_lag(4, 5.0, 100, einst)
    assert bericht is not None
    mon.beende_lag(4, 160)
    assert mon.lag_berichte(4)[0]["ende"] == 160
    assert "ohne Spieler" in mon.lag_berichte(4)[0]["text"]


def test_einstellungen_pruefen(mon):
    werte = mon.pruefe_einstellungen("1", "5", "17,5", "10")
    assert werte == {"tps_an": True, "tps_minuten": 5, "schwelle": 17.5, "lag_minuten": 10}
    assert mon.pruefe_einstellungen(None, "5", "18", "10")["tps_an"] is False
    for falsch in (("1", "0", "18", "10"), ("1", "5", "25", "10"), ("1", "5", "abc", "10"),
                   ("1", "5", "nan", "10"), ("1", "5", "18", "999")):
        with pytest.raises(ValueError):
            mon.pruefe_einstellungen(*falsch)


def test_takt_misst_nur_laufende_server(mon, client, tmp_path, monkeypatch):
    from app.db.session import SessionLocal
    from app.services import process_service as ps

    with SessionLocal() as db:
        an = _server(db, tmp_path / "an", name="An", slug="an", typ="vanilla")
        aus = _server(db, tmp_path / "aus", name="Aus", slug="aus")
    nutzung = {an.id: {"running": True, "cpu_percent": 42.0, "memory_mb": 1234.0}}
    monkeypatch.setattr(ps, "get_process_resource_usage",
                        lambda sid: nutzung.get(sid, {"running": False}))
    gefragt = []
    monkeypatch.setattr(mon, "frage_tps", lambda *a: gefragt.append(a))
    assert mon.takt(jetzt=1_800_000_000) == 1
    punkte = mon.verlauf(an.id, "1h", jetzt=1_800_000_000)["punkte"]
    assert punkte[0]["cpu"] == 42.0 and punkte[0]["tps"] is None
    assert mon.verlauf(aus.id, "1h", jetzt=1_800_000_000)["punkte"] == []
    assert gefragt == []  # vanilla: keine TPS-Abfrage


# ------------------------------------------------------------------ Absturzanalyse

FORGE = """---- Minecraft Crash Report ----
// Who set us up the TNT?

Time: 2026-12-10 21:14:03
Description: Exception in server tick loop

java.lang.NullPointerException: Cannot invoke "Object.toString()" because "x" is null
\tat TRANSFORMER/create@0.5.1.f/com.simibubi.create.Foo.tick(Foo.java:12) ~[create-1.20.1-0.5.1.f.jar%23200!/:0.5.1.f] {re:classloading}
\tat TRANSFORMER/minecraft@1.20.1/net.minecraft.server.MinecraftServer.tick(MinecraftServer.java:1) ~[server.jar:?] {}

A detailed walkthrough of the error, its code path and all known details is as follows:
---------------------------------------------------------------------------------------

-- Head --
Thread: Server thread
Suspected Mod:
\tCreate (create), Version: 0.5.1.f
\t\tIssue tracker URL: https://example.invalid/issues
\t\tat TRANSFORMER/create@0.5.1.f/com.simibubi.create.Foo.tick(Foo.java:12)
Stacktrace:

-- System Details --
Details:
\tMinecraft Version: 1.20.1
\tJava Version: 17.0.9, Eclipse Adoptium
\tJVM Flags: 2 total; -Xmx8G -Dgeheim=abc
"""

NEO = """---- Minecraft Crash Report ----
Time: 2026-12-10 21:14:03
Description: Ticking entity

java.lang.IllegalStateException: Kaputt
\tat net.minecraft.world.entity.Entity.tick(Entity.java:1) ~[neoforge-21.1.jar:?]
Caused by: java.lang.ArithmeticException: / by zero
\tat knot//net.minecraft.Foo.bar(Foo.java:1)
\tat knot//me.jellysquid.mods.sodium.Render.go(Render.java:5)

-- Head --
Suspected Mods: NONE
"""

FABRIC_MIXIN = """---- Minecraft Crash Report ----
Description: Exception in server tick loop

java.lang.RuntimeException: Boom
\tat net.minecraft.server.MinecraftServer.handler$zza000$lithium$onTick(MinecraftServer.java:1)
"""

PAPER_PLUGIN = """---- Minecraft Crash Report ----
Description: Exception ticking world

java.util.ConcurrentModificationException
\tat java.base/java.util.ArrayList$Itr.next(ArrayList.java:1)
\tat MeinPlugin-1.0.jar//de.beispiel.meinplugin.Lauscher.tick(Lauscher.java:42)
"""

HS_OOM = """#
# There is insufficient memory for the Java Runtime Environment to continue.
# Native memory allocation (malloc) failed to allocate 1048576 bytes for AllocateHeap
# Possible reasons:
#
#  Out of Memory Error (os_windows.cpp:3600), pid=4711, tid=815
#
# JRE version: OpenJDK Runtime Environment (21.0.5+11) (build 21.0.5+11-LTS)
# Java VM: OpenJDK 64-Bit Server VM
---------------  S U M M A R Y ------------

Command Line: -Xmx8G -Dgeheim=abc net.minecraft.server.Main nogui
"""

HS_ABSTURZ = """#
# A fatal error has been detected by the Java Runtime Environment:
#
#  EXCEPTION_ACCESS_VIOLATION (0xc0000005) at pc=0x00007ff, pid=1234, tid=5678
#
# JRE version: OpenJDK Runtime Environment (17.0.9+9) (build 17.0.9+9)
# Problematic frame:
# C  [lwjgl.dll+0x1234]
#
"""


def test_crash_forge_mod_laut_report(mon):
    from app.services import crash_analyse_service as cas

    d = cas.analysiere_crash_report(FORGE.splitlines())
    assert d["beschreibung"] == "Exception in server tick loop"
    assert d["ausnahme"].startswith("java.lang.NullPointerException")
    assert d["verursacher"] == "Create (create), Version: 0.5.1.f"
    assert d["verursacher_sicher"] is True
    assert d["minecraft"] == "1.20.1"
    assert "geheim" not in str(d) and "Xmx" not in str(d)


def test_crash_neoforge_ursache_und_vermutung(mon):
    from app.services import crash_analyse_service as cas

    d = cas.analysiere_crash_report(NEO.splitlines())
    assert d["ursache"] == "java.lang.ArithmeticException: / by zero"
    assert d["verursacher"] == "Paket me.jellysquid.mods"
    assert d["verursacher_sicher"] is False


def test_crash_fabric_mixin_und_paper_plugin(mon):
    from app.services import crash_analyse_service as cas

    assert cas.analysiere_crash_report(FABRIC_MIXIN.splitlines())["verursacher"] == \
        "Mod 'lithium' (Mixin)"
    d = cas.analysiere_crash_report(PAPER_PLUGIN.splitlines())
    assert d["ausnahme"] == "java.util.ConcurrentModificationException"
    assert d["verursacher"] == "Paket de.beispiel.meinplugin"


def test_hs_err_oom_und_nativer_rahmen(mon):
    from app.services import crash_analyse_service as cas

    oom = cas.analysiere_hs_err(HS_OOM.splitlines())
    assert oom["art"] == "Zu wenig Arbeitsspeicher (nativ)"
    assert oom["fehler"].startswith("Native memory allocation")
    assert "Xmx senken" in oom["hinweis"]
    assert "geheim" not in str(oom)
    absturz = cas.analysiere_hs_err(HS_ABSTURZ.splitlines())
    assert absturz["art"] == "Absturz der Java-Laufzeit"
    assert absturz["fehler"].startswith("EXCEPTION_ACCESS_VIOLATION")
    assert absturz["rahmen"] == "C  [lwjgl.dll+0x1234]"
    assert "nativem Code" in absturz["hinweis"]


def test_analysiere_server_neueste_zuerst(tmp_path, mon):
    import os

    from app.services import crash_analyse_service as cas

    ordner = tmp_path / "srv"
    (ordner / "crash-reports").mkdir(parents=True)
    alt = ordner / "crash-reports" / "crash-2026-12-01_10.00.00-server.txt"
    neu = ordner / "crash-reports" / "crash-2026-12-10_21.14.03-server.txt"
    alt.write_text(NEO, encoding="utf-8")
    neu.write_text(FORGE, encoding="utf-8")
    os.utime(alt, (1_700_000_000, 1_700_000_000))
    (ordner / "hs_err_pid4711.log").write_text(HS_OOM, encoding="utf-8")
    (ordner / "crash-reports" / "notiz.md").write_text("x", encoding="utf-8")

    d = cas.analysiere_server(str(ordner))
    assert d["crash_gesamt"] == 2
    assert [b["datei"] for b in d["crash_reports"]] == [neu.name, alt.name]
    assert d["hs_err"][0]["datei"] == "hs_err_pid4711.log"
    assert cas.analysiere_server(str(tmp_path / "gibtsnicht")) == {
        "crash_reports": [], "crash_gesamt": 0, "hs_err": [], "hs_err_gesamt": 0}


# ------------------------------------------------------------------ Schnittstelle

def test_api_rechte_und_einstellungen(client, tmp_path, mon):
    from sqlalchemy import select

    from app.core.security import hash_password
    from app.db.session import SessionLocal
    from app.models.audit_log import AuditLog
    from app.models.user import User

    with SessionLocal() as db:
        srv = _server(db, tmp_path / "srv")
        db.add(User(username="gast", password_hash=hash_password("Gast12345!x"),
                    role="view_only", is_active=True))
        db.commit()
    sid = srv.id

    assert client.get(f"/api/servers/{sid}/monitoring").status_code == 401
    assert client.get(f"/api/servers/{sid}/monitoring/absturz").status_code == 401

    _login(client)
    daten = client.get(f"/api/servers/{sid}/monitoring?zeitraum=6h").json()
    assert daten["zeitraum"] == "6h" and daten["tps_moeglich"] is True
    assert daten["einstellungen"] == mon.VORGABEN and daten["darf_steuern"] is True
    assert client.get(f"/api/servers/{sid}/monitoring/absturz").json()["crash_reports"] == []
    assert client.get("/api/servers/999999/monitoring").status_code == 404

    antwort = client.post(f"/servers/{sid}/monitoring/einstellungen",
                          data={"tps_an": "1", "tps_minuten": "2", "schwelle": "16",
                                "lag_minuten": "6"}, follow_redirects=False)
    assert antwort.status_code == 303
    assert mon.lies_einstellungen(sid) == {"tps_an": True, "tps_minuten": 2,
                                           "schwelle": 16.0, "lag_minuten": 6}
    with SessionLocal() as db:
        eintrag = db.scalar(select(AuditLog).where(AuditLog.action == "server.monitoring_settings"))
        assert eintrag is not None and "schwelle=16.0" in eintrag.details
    client.post(f"/servers/{sid}/monitoring/einstellungen",
                data={"tps_minuten": "0", "schwelle": "16", "lag_minuten": "6"})
    assert mon.lies_einstellungen(sid)["tps_minuten"] == 2  # Unsinn wird nicht gespeichert

    seite = client.get(f"/servers/{sid}")
    assert seite.status_code == 200
    assert 'id="monitoring"' in seite.text and "monitoring/einstellungen" in seite.text
    assert seite.text.count('id="monitoring"') == 1

    client.post("/logout", follow_redirects=False)
    client.cookies.clear()
    _login(client, "gast", "Gast12345!x")
    assert client.get(f"/api/servers/{sid}/monitoring").status_code == 403
    assert client.post(f"/servers/{sid}/monitoring/einstellungen",
                       data={"tps_minuten": "3", "schwelle": "16", "lag_minuten": "6"},
                       follow_redirects=False).status_code == 403

    # Sehen ja, steuern nein: Verlauf lesbar, Einstellungen nicht, kein Formular.
    from app.models.server_permission import ServerPermission

    with SessionLocal() as db:
        gast = db.scalar(select(User).where(User.username == "gast"))
        db.add(ServerPermission(user_id=gast.id, server_id=sid, can_view=True))
        db.commit()
    daten = client.get(f"/api/servers/{sid}/monitoring")
    assert daten.status_code == 200 and daten.json()["darf_steuern"] is False
    assert client.get(f"/api/servers/{sid}/monitoring/absturz").status_code == 200
    assert client.post(f"/servers/{sid}/monitoring/einstellungen",
                       data={"tps_minuten": "3", "schwelle": "16", "lag_minuten": "6"},
                       follow_redirects=False).status_code == 403
    assert mon.lies_einstellungen(sid)["tps_minuten"] == 2
    seite = client.get(f"/servers/{sid}")
    assert seite.status_code == 200
    assert seite.text.count('id="monitoring"') == 1
    assert "monitoring/einstellungen" not in seite.text


def test_hs_err_rueckfall_zeigt_keine_kommandozeile(mon):
    from app.services import crash_analyse_service as cas

    text = ("#\n# Etwas ging schief\n#\n---------------  S U M M A R Y ------------\n\n"
            "Command Line: -XX:+HeapDumpOnOutOfMemoryError -Dgeheim=abc -Xmx8G Main nogui\n"
            "jvm_args: -Dgeheim=abc -XX:+HeapDumpOnOutOfMemoryError\n")
    ergebnis = cas.analysiere_hs_err(text.splitlines())
    assert "geheim" not in str(ergebnis) and "Xmx" not in str(ergebnis)


def test_server_mit_verlauf_laesst_sich_loeschen(client, tmp_path, mon):
    from app.db.session import SessionLocal
    from app.models.server import Server

    with SessionLocal() as db:
        srv = _server(db, tmp_path / "weg", name="Weg", slug="weg")
    mon.speichere_messwert(srv.id, 1_800_000_000, cpu=1.0, ram_mb=1.0, spieler=0)
    _login(client)
    antwort = client.post(f"/servers/{srv.id}/delete", data={"confirm_name": "Weg", "confirm_delete": "true", "keep_folder": "true"},
                          follow_redirects=False)
    assert antwort.status_code == 303
    with SessionLocal() as db:
        assert db.get(Server, srv.id) is None
    # Der Loeschpfad raeumt selbst (die id kann wiederkommen) - nichts bleibt verwaist.
    assert mon.verlauf(srv.id, "30d", jetzt=1_800_000_060)["punkte"] == []
    assert mon.verdichte(1_800_000_000, bekannte_server=set())["verwaist"] == 0


# ------------------------------------------------------------------ Behebung (Pruefer-Befunde)

def test_absturzanalyse_schwaerzt_gutscheincode(tmp_path, mon):
    from app.services import crash_analyse_service as cas

    ordner = tmp_path / "srv"
    (ordner / "crash-reports").mkdir(parents=True)
    (ordner / "crash-reports" / "crash-2026-12-11_01.00.00-server.txt").write_text(
        "---- Minecraft Crash Report ----\n"
        "Description: Unhandled exception executing command gutschein ABCD-EFGH-JKLM-NPQR\n\n"
        "java.lang.RuntimeException: Unhandled exception executing command gutschein"
        " ABCD-EFGH-JKLM-NPQR\n"
        "\tat net.minecraft.server.MinecraftServer.run(MinecraftServer.java:1)\n"
        "Caused by: java.lang.IllegalStateException: Code ABCD EFGH JKLM NPQR\n"
        "\tat com.example.shop.Gutschein.einloesen(Gutschein.java:42)\n",
        encoding="utf-8")
    (ordner / "hs_err_pid1.log").write_text(
        "#\n# A fatal error has been detected by the Java Runtime Environment:\n#\n"
        "#  EXCEPTION_ACCESS_VIOLATION bei ABCD-EFGH-JKLM-NPQR\n#\n", encoding="utf-8")
    d = cas.analysiere_server(str(ordner))
    assert "ABCD" not in str(d) and "NPQR" not in str(d)
    bericht = d["crash_reports"][0]
    assert bericht["ausnahme"].startswith("java.lang.RuntimeException")
    assert "****" in bericht["ausnahme"] and "****" in bericht["ursache"]
    assert bericht["datei"] == "crash-2026-12-11_01.00.00-server.txt"


def test_lag_endet_wenn_tps_abfrage_abgeschaltet(mon):
    einst = {"tps_an": True, "tps_minuten": 1, "schwelle": 18.0, "lag_minuten": 1}
    mon.speichere_messwert(5, 100, cpu=1.0, ram_mb=1.0, spieler=1, tps=5.0)
    assert mon.pruefe_lag(5, 5.0, 100, einst) is not None
    assert mon.lag_zustand(5)["aktiv"] is True
    mon.speichere_einstellungen(5, dict(einst, tps_an=False))
    assert mon.lag_zustand(5)["aktiv"] is False
    assert mon.lag_berichte(5)[0]["ende"] is not None


def test_lag_endet_wenn_keine_tps_antwort_mehr_kommt(mon):
    einst = {"tps_an": True, "tps_minuten": 5, "schwelle": 18.0, "lag_minuten": 5}
    mon.speichere_messwert(6, 1000, cpu=1.0, ram_mb=1.0, spieler=1, tps=5.0)
    assert mon.pruefe_lag(6, 5.0, 1000, einst) is not None
    mon._schliesse_ohne_werte(6, 1000 + 9 * 60, einst, True)  # noch im Abfragetakt
    assert mon.lag_zustand(6)["aktiv"] is True
    mon._schliesse_ohne_werte(6, 1000 + 11 * 60, einst, True)  # > 2 Spannen still
    assert mon.lag_zustand(6)["aktiv"] is False
    assert mon.lag_berichte(6)[0]["ende"] == 1000
    # Abfrage aus (z. B. direkt in der Datenbank) -> der Takt schliesst sofort.
    mon.pruefe_lag(6, 5.0, 5000, einst)
    mon._schliesse_ohne_werte(6, 5060, dict(einst, tps_an=False), True)
    assert mon.lag_zustand(6)["aktiv"] is False


def test_vergiss_server_raeumt_alles(mon):
    einst = {"tps_an": True, "tps_minuten": 1, "schwelle": 18.0, "lag_minuten": 1}
    mon.speichere_messwert(8, 100, cpu=1.0, ram_mb=1.0, spieler=0, tps=5.0)
    mon.speichere_einstellungen(8, dict(einst, schwelle=12.0))
    mon.pruefe_lag(8, 5.0, 100, einst)
    mon._LETZTE_TPS[8] = 100.0
    mon.vergiss_server(8)
    assert mon.verlauf(8, "30d", jetzt=200)["punkte"] == []
    assert mon.lag_berichte(8) == []
    assert mon.lies_einstellungen(8) == mon.VORGABEN
    assert mon.lag_zustand(8)["aktiv"] is False and 8 not in mon._LETZTE_TPS


def test_verdichtung_nur_volle_stunden(mon):
    t0 = 1_800_000_000  # volle Stunde
    for i in range(180):  # drei Stunden Minutenwerte
        mon.speichere_messwert(9, t0 + i * 60, cpu=float(i), ram_mb=1.0, spieler=0)
    jetzt = t0 + 48 * 3600 + 30 * 60  # Grenze mitten in der ersten Stunde
    mon.verdichte(jetzt)
    mon.verdichte(jetzt + 3600)
    mon.verdichte(jetzt + 7200)
    with mon._db() as con:
        doppelt = con.execute(
            "SELECT ts, COUNT(*) AS n FROM messwerte WHERE server_id = 9 AND stufe = 'std'"
            " GROUP BY ts HAVING n > 1").fetchall()
        std = con.execute("SELECT ts, cpu FROM messwerte WHERE server_id = 9"
                          " AND stufe = 'std' ORDER BY ts").fetchall()
    assert doppelt == []
    assert [z["ts"] for z in std] == [t0, t0 + 3600]
    assert std[0]["cpu"] == pytest.approx(29.5)


def test_absturzanalyse_schwaerzt_auch_an_der_schnittkante(tmp_path, mon):
    """Der Code steht dort, wo die Beschreibung auf 300 Zeichen gekuerzt wird."""
    from app.services import crash_analyse_service as cas

    ordner = tmp_path / "srv"
    (ordner / "crash-reports").mkdir(parents=True)
    vorne = "Unhandled exception executing command gutschein " + "x" * 240 + " "
    (ordner / "crash-reports" / "crash-2026-12-11_02.00.00-server.txt").write_text(
        "Description: " + vorne + "ABCD-EFGH-JKLM-NPQR weiter\n", encoding="utf-8")
    d = cas.analysiere_server(str(ordner))
    beschreibung = d["crash_reports"][0]["beschreibung"]
    assert "****" in beschreibung  # geschwaerzt statt angeschnitten
    assert "ABCD" not in beschreibung and "EFGH" not in beschreibung
