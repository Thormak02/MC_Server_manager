"""[S48] Das gemeinsame Geheimnis der Verknuepf- und Gutscheincodes (code_geheimnis_service).

Die festen Werte sind eine Absprache mit dem Plugin (CodegeheimnisTest.java,
GutscheinregelTest.java) und der Seite (spielerseite/tests/test_verknuepfung.py).
"""
from __future__ import annotations

import zipfile
from pathlib import Path
from types import SimpleNamespace

import pytest

from app.services import code_geheimnis_service as G

TESTGEHEIMNIS = bytes.fromhex(
    "00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff")
# HMAC-SHA256(TESTGEHEIMNIS, "ABCDEFGHJKLMNPQR") - so schickt der Manager den Gutschein,
# und so findet ihn /gutschein (GutscheinregelTest 48s-7).
HMAC_GUTSCHEIN = "9cf698be3ccfc5b167671fac48c49ccaf3bdd1a8ab9fba350d27a8aeeaef22e5"
SHA_GUTSCHEIN = "7cf629bb82226bfb6356859edb341b8f36a74d8997c4fe385dbef6dc85c5c4bb"
LF = chr(10)


# Woran der Manager ein Jar erkennt, das das Geheimnis kennt (Codegeheimnis.java im Kern,
# ohne Umbenennung in die Jar gepackt - freimarken/paper/build.gradle.kts).
KLASSE_S48 = "de/freimarken/kern/Codegeheimnis.class"


def _jar(server, *, mit_geheimnis: bool = True) -> Path:
    """Ein Plugin-Jar unter plugins/ - mit Codegeheimnis (ab S48) oder ohne (davor)."""
    jar = Path(server.base_path) / "plugins" / "Freimarken.jar"
    with zipfile.ZipFile(jar, "w") as aus:
        aus.writestr("plugin.yml", "name: Freimarken" + LF)
        aus.writestr("de/freimarken/kern/Verknuepfcode.class", b"")
        if mit_geheimnis:
            aus.writestr(KLASSE_S48, b"")
    return jar


def _server(tmp_path: Path, name: str = "fm", *, jar: bool = True) -> SimpleNamespace:
    basis = tmp_path / name
    (basis / "plugins" / "Freimarken").mkdir(parents=True)
    server = SimpleNamespace(base_path=str(basis), name=name, id=1, freimarken_enabled=True)
    if jar:
        _jar(server)
    return server


def _abschrift(server) -> Path:
    return Path(server.base_path) / G.PLUGIN_DATEI


def test_48s_der_dateiname_ist_die_absprache_mit_dem_plugin():
    java = (Path(__file__).resolve().parents[1] / "freimarken" / "core" / "src" / "main"
            / "java" / "de" / "freimarken" / "kern" / "Codegeheimnis.java")
    assert 'DATEI = "' + G.DATEINAME + '";' in java.read_text(encoding="utf-8")
    assert G.PLUGIN_DATEI == "plugins/Freimarken/code.geheimnis"


def test_48s_form_wie_plugin_und_seite():
    hexa = TESTGEHEIMNIS.hex()
    assert G.aus_text(" " + hexa.upper() + LF) == TESTGEHEIMNIS
    for roh in ("", hexa[:62], hexa + "a", hexa[:2] + "  " + hexa[2:], "zz" * 32, None):
        assert G.aus_text(roh) is None, roh


def test_48s_manager_gutschein_ende_zu_ende_fester_wert():
    """Der Hash, den der Manager mit dem Geheimnis schickt, ist der, den /gutschein im
    Plugin mit demselben Geheimnis sucht (GutscheinregelTest 48s-7)."""
    from app.services import shop_service as shop

    assert shop.code_hash("ABCD-EFGH-JKLM-NPQR", TESTGEHEIMNIS) == HMAC_GUTSCHEIN
    assert shop.code_hash("ABCD-EFGH-JKLM-NPQR") == SHA_GUTSCHEIN
    assert shop.code_formen("ABCDEFGHJKLMNPQR", TESTGEHEIMNIS) == [HMAC_GUTSCHEIN,
                                                                   SHA_GUTSCHEIN]
    assert shop.code_formen("ABCDEFGHJKLMNPQR") == [SHA_GUTSCHEIN]
    assert shop.passt_code_hash(SHA_GUTSCHEIN.upper(), "ABCDEFGHJKLMNPQR", TESTGEHEIMNIS)
    assert shop.passt_code_hash(HMAC_GUTSCHEIN, "ABCDEFGHJKLMNPQR", TESTGEHEIMNIS)
    assert not shop.passt_code_hash(HMAC_GUTSCHEIN, "ABCDEFGHJKLMNPQR", None)


def test_48s_befehl_mit_abschrift_schickt_hmac_und_alter_beleg_passt(tmp_path, monkeypatch):
    from app.services import shop_service as shop
    from app.services import shop_takt_service as takt

    monkeypatch.setattr(shop, "gutschein_geheimnis", lambda db: b"probe")
    monkeypatch.setattr(shop, "leite_code_ab", lambda geheimnis, nummer: "ABCDEFGHJKLMNPQR")
    server = _server(tmp_path)
    beleg = SimpleNamespace(nummer="FM-WXYZ6789", art="gutschein", empfaenger="",
                            goldmark=25)

    zeile, erwartet = takt._befehl_und_erwartung(None, beleg, server)
    assert zeile.endswith(" " + SHA_GUTSCHEIN + " 25"), "ohne Abschrift: SHA-256 wie bisher"

    _abschrift(server).write_text(TESTGEHEIMNIS.hex() + LF, encoding="ascii")
    zeile, erwartet = takt._befehl_und_erwartung(None, beleg, server)
    assert zeile == "freimarken freischaltung gutschein FM-WXYZ6789 " + HMAC_GUTSCHEIN + " 25"
    assert erwartet["code_hash"] == HMAC_GUTSCHEIN
    assert erwartet["code_hash_alt"] == [SHA_GUTSCHEIN]
    # Ein Beleg aus der Zeit vor dem Geheimnis passt weiter - kein Neusenden, kein Anhalten.
    assert takt._passt({"art": "gutschein", "code_hash": SHA_GUTSCHEIN, "goldmark": 25},
                       erwartet)
    assert takt._passt({"art": "gutschein", "code_hash": HMAC_GUTSCHEIN, "goldmark": 25},
                       erwartet)
    assert not takt._passt({"art": "gutschein", "code_hash": "0" * 64, "goldmark": 25},
                           erwartet)


def test_48s_hmac_beleg_passt_auch_ohne_abschrift(tmp_path, monkeypatch):
    """Nach einer Wiederherstellung fehlt die Abschrift (Sicherungen tragen sie nie): Ein
    Beleg in HMAC-Form passt dann ueber die Quelle - kein "anderer Inhalt", kein Anhalten.
    Gesendet wuerde trotzdem nur die Form der Abschrift (hier SHA-256)."""
    from app.services import shop_service as shop
    from app.services import shop_takt_service as takt

    monkeypatch.setattr(shop, "gutschein_geheimnis", lambda db: b"probe")
    monkeypatch.setattr(shop, "leite_code_ab", lambda geheimnis, nummer: "ABCDEFGHJKLMNPQR")
    G.ablage_datei().parent.mkdir(parents=True)
    G.ablage_datei().write_text(TESTGEHEIMNIS.hex() + LF, encoding="ascii")
    server = _server(tmp_path)
    beleg = SimpleNamespace(nummer="FM-WXYZ6789", art="gutschein", empfaenger="",
                            goldmark=25)
    zeile, erwartet = takt._befehl_und_erwartung(None, beleg, server)
    assert zeile.endswith(" " + SHA_GUTSCHEIN + " 25")
    assert takt._passt({"art": "gutschein", "code_hash": HMAC_GUTSCHEIN, "goldmark": 25},
                       erwartet)
    monkeypatch.setattr(takt, "_beleg_beim_plugin",
                        lambda s, n: {"code_hash": HMAC_GUTSCHEIN})
    assert takt._code_fuer_mail(None, beleg, server) == "ABCD-EFGH-JKLM-NPQR"


def test_48s_einmal_angelegt_nie_ersetzt(tmp_path):
    wert, zeilen = G.sichere()
    assert wert is not None and len(wert) == 32
    assert any("angelegt (neu erzeugt)" in z for z in zeilen)
    inhalt = G.ablage_datei().read_bytes()
    assert inhalt == (wert.hex() + LF).encode("ascii"), "eine Zeile, LF"
    assert G.sichere() == (wert, [])
    assert G.ablage_datei().read_bytes() == inhalt

    # Unbrauchbare Quelle: nicht ersetzt, Warnzeile, SHA-256 bleibt.
    G.ablage_datei().write_text("kaputt", encoding="ascii")
    wert2, zeilen2 = G.sichere()
    assert wert2 is None and "unbrauchbar" in zeilen2[0]
    assert G.ablage_datei().read_text(encoding="ascii") == "kaputt"


def test_48s_quelle_aus_der_abschrift_vor_der_seite(tmp_path):
    """Gutscheine leben lange: Fehlt die Quelle, gilt zuerst die Abschrift des Plugins."""
    server = _server(tmp_path)
    _abschrift(server).write_text(TESTGEHEIMNIS.hex() + LF, encoding="ascii")
    G.seiten_zugang().parent.mkdir(parents=True)
    G.seiten_zugang().write_text("passwort=x" + LF + "code.geheimnis=" + "cd" * 32 + LF,
                                 encoding="utf-8")
    wert, zeilen = G.sichere(server)
    assert wert == TESTGEHEIMNIS
    assert "Abschrift dieses Servers" in zeilen[0]


def test_48s_quelle_aus_der_zugangsdatei_der_seite(tmp_path):
    G.seiten_zugang().parent.mkdir(parents=True)
    G.seiten_zugang().write_text("code.geheimnis=" + TESTGEHEIMNIS.hex() + LF,
                                 encoding="utf-8")
    wert, zeilen = G.sichere(_server(tmp_path))
    assert wert == TESTGEHEIMNIS and "Zugangsdatei der Spielerseite" in zeilen[0]


def test_48s_vor_dem_start_verteilt_an_plugin_und_seite_ohne_wert_in_zeilen(tmp_path):
    server = _server(tmp_path)
    G.seiten_zugang().parent.mkdir(parents=True)
    G.seiten_zugang().write_text("benutzer=spielerseite" + LF + "passwort=geheim123",
                                 encoding="utf-8")

    zeilen = G.vor_dem_start(server)
    wert = G.lies()
    assert wert is not None
    assert _abschrift(server).read_bytes() == (wert.hex() + LF).encode("ascii")
    seite = G.seiten_zugang().read_text(encoding="utf-8")
    assert seite.startswith("benutzer=spielerseite" + LF + "passwort=geheim123" + LF)
    assert seite.endswith("code.geheimnis=" + wert.hex() + LF)
    assert len(zeilen) == 3
    assert all(wert.hex() not in z and wert.hex()[:16] not in z for z in zeilen)

    # Zweiter Start: nichts mehr zu tun.
    assert G.vor_dem_start(server) == []
    assert "HMAC" in G.stand(server)


def test_48s_abweichende_abschriften_werden_nie_ersetzt(tmp_path):
    server = _server(tmp_path)
    G.sichere()
    fremd = "ab" * 32
    _abschrift(server).write_text(fremd + LF, encoding="ascii")
    G.seiten_zugang().parent.mkdir(parents=True)
    G.seiten_zugang().write_text("code.geheimnis=" + "cd" * 32 + LF, encoding="utf-8")

    zeilen = G.vor_dem_start(server)
    assert len(zeilen) == 2 and all(z.startswith("WARNUNG Codegeheimnis") for z in zeilen)
    assert _abschrift(server).read_text(encoding="ascii") == fremd + LF
    assert G.seiten_zugang().read_text(encoding="utf-8") == "code.geheimnis=" + "cd" * 32 + LF
    # Gutscheine dieses Servers gehen in der Form, die SEIN Plugin kennt.
    assert any("ANDERES code.geheimnis" in z for z in zeilen)
    assert G.fuer_server(server) == bytes.fromhex(fremd)
    assert "weicht ab" in G.stand(server)


def test_48s_altes_jar_bekommt_weder_abschrift_noch_hmac(tmp_path, monkeypatch):
    """[S48-Behebung] Rueckweg (plugin-sperre.txt) oder gescheiterter Bau: Unter plugins/
    liegt ein Jar von vor S48. Es kennt das Geheimnis nicht, /gutschein sucht dort nur
    SHA-256. Also keine erste Abschrift und keine HMAC-Gutscheine - auch nicht, wenn die
    Abschrift vom S48-Jar davor noch liegt -, bis wieder ein Jar mit Codegeheimnis liegt."""
    from app.services import shop_service as shop
    from app.services import shop_takt_service as takt

    monkeypatch.setattr(shop, "gutschein_geheimnis", lambda db: b"probe")
    monkeypatch.setattr(shop, "leite_code_ab", lambda geheimnis, nummer: "ABCDEFGHJKLMNPQR")
    beleg = SimpleNamespace(nummer="FM-WXYZ6789", art="gutschein", empfaenger="",
                            goldmark=25)
    server = _server(tmp_path, jar=False)
    jar = _jar(server, mit_geheimnis=False)

    zeilen = G.vor_dem_start(server)
    assert G.lies() is not None, "die Quelle entsteht trotzdem"
    assert not _abschrift(server).exists(), "Jar ohne Codegeheimnis: keine Abschrift"
    assert any("noch NICHT abgelegt" in z and "Jar" in z for z in zeilen)

    # Rueckweg: Die Abschrift stammt vom S48-Jar davor - gesendet wird trotzdem SHA-256.
    _abschrift(server).write_text(TESTGEHEIMNIS.hex() + LF, encoding="ascii")
    assert G.fuer_server(server) is None
    zeile, erwartet = takt._befehl_und_erwartung(None, beleg, server)
    assert zeile.endswith(" " + SHA_GUTSCHEIN + " 25")
    assert erwartet["code_hash"] == SHA_GUTSCHEIN
    assert "Jar" in G.stand(server)
    assert _abschrift(server).read_text(encoding="ascii") == TESTGEHEIMNIS.hex() + LF

    # Kein Jar oder ein kaputtes: ebenso SHA-256.
    jar.write_bytes(b"kein zip")
    assert G.fuer_server(server) is None
    jar.unlink()
    assert G.fuer_server(server) is None

    # Wieder ein Jar mit Codegeheimnis: HMAC mit der Abschrift, die das Plugin liest.
    _jar(server)
    assert G.fuer_server(server) == TESTGEHEIMNIS
    zeile, _ = takt._befehl_und_erwartung(None, beleg, server)
    assert zeile.endswith(" " + HMAC_GUTSCHEIN + " 25")


def test_48s_quelle_aus_der_abschrift_auch_unter_altem_jar(tmp_path):
    """Die Abschrift bleibt Saat der Quelle, auch wenn gerade ein altes Jar liegt: Gutscheine
    des S48-Jars davor haengen an ihr - ein neues Geheimnis machte sie uneinloesbar."""
    server = _server(tmp_path, jar=False)
    _jar(server, mit_geheimnis=False)
    _abschrift(server).write_text(TESTGEHEIMNIS.hex() + LF, encoding="ascii")
    wert, zeilen = G.sichere(server)
    assert wert == TESTGEHEIMNIS and "Abschrift dieses Servers" in zeilen[0]


def test_48s_die_klasse_im_jar_ist_die_absprache_mit_dem_plugin():
    """Woran der Manager das Jar erkennt: der Klassenname im Kern, ohne Umbenennung."""
    wurzel = Path(__file__).resolve().parents[1] / "freimarken"
    java = (wurzel / "core" / "src" / "main" / "java" / "de" / "freimarken" / "kern"
            / "Codegeheimnis.java").read_text(encoding="utf-8")
    assert java.startswith("package de.freimarken.kern;")
    assert "public final class Codegeheimnis {" in java
    assert G.KLASSE_IM_JAR == KLASSE_S48
    bau = (wurzel / "paper" / "build.gradle.kts").read_text(encoding="utf-8")
    assert "zipTree" in bau and "relocate" not in bau


def test_48s_der_live_start_ruft_den_schritt(tmp_path, monkeypatch):
    from app.services import live_start_service as L

    server = _server(tmp_path)
    for name in ("weltumzug_vor_dem_start", "bauseite_vor_dem_start",
                 "schluessel_vor_dem_start", "nachtrag_vor_dem_start",
                 "gegner_vor_dem_start", "weltart_vor_dem_start", "raster_vor_dem_start"):
        monkeypatch.setattr(L, name, lambda s: [])
    monkeypatch.setattr(L, "code_geheimnis_vor_dem_start", G.vor_dem_start)
    zeilen = L.vor_dem_start(None, server)
    assert any("Codegeheimnis fuer das Plugin abgelegt" in z for z in zeilen)
    assert _abschrift(server).is_file()
    protokoll = L.protokoll_datei().read_text(encoding="utf-8")
    assert G.lies().hex() not in protokoll
    assert "code_geheimnis_vor_dem_start" in Path(L.__file__).read_text(encoding="utf-8")


def test_48s_ohne_dieselbe_seite_keine_erste_abschrift_fuer_das_plugin(tmp_path, monkeypatch):
    """Uebergang ohne Bruch: Kann der Manager die Zugangsdatei der Seite nicht schreiben
    (oder hat sie ein anderes Geheimnis), bekommt ein Plugin OHNE Abschrift keine - es
    schriebe sonst HMAC-Verknuepfcodes, die die Seite nie findet. Eine vorhandene
    Abschrift bleibt unberuehrt."""
    server = _server(tmp_path)
    monkeypatch.setattr(G, "_seitenwert", lambda: (None, "gesperrt"))
    zeilen = G.vor_dem_start(server)
    assert not _abschrift(server).exists()
    assert any("noch NICHT abgelegt" in z for z in zeilen)
    assert any("nicht lesbar" in z for z in zeilen)

    G.seiten_zugang().parent.mkdir(parents=True)
    G.seiten_zugang().write_text("code.geheimnis=" + "cd" * 32 + LF, encoding="utf-8")
    monkeypatch.undo()
    monkeypatch.setattr(G, "ablage_datei", lambda: tmp_path / "s48-daten" / "freimarken"
                        / "code.geheimnis")
    monkeypatch.setattr(G, "seiten_zugang", lambda: tmp_path / "s48-daten" / "spielerseite"
                        / "zugang.properties")
    zeilen = G.vor_dem_start(server)
    assert not _abschrift(server).exists() and any("ANDERES" in z for z in zeilen)


# ------------------------------------------------------------ nirgends ausgeliefert

def test_48s_dateimanager_und_assistent_sperren_die_abschrift(tmp_path):
    from app.services import file_service

    server = _server(tmp_path)
    _abschrift(server).write_text(TESTGEHEIMNIS.hex() + LF, encoding="ascii")
    (Path(server.base_path) / "plugins" / "Freimarken" / "config.yml").write_text(
        "a: 1" + LF, encoding="utf-8")
    for weg in (G.PLUGIN_DATEI, "plugins/Freimarken/CODE.GEHEIMNIS",
                "plugins/Freimarken/../Freimarken/code.geheimnis"):
        with pytest.raises(ValueError, match="gesperrt"):
            file_service.get_download_file(server, weg)
        with pytest.raises(ValueError, match="gesperrt"):
            file_service.resolve_server_path(server, weg, must_exist=False)
    with pytest.raises(ValueError, match="gesperrt"):
        file_service.delete_path(server, G.PLUGIN_DATEI)
    with pytest.raises(ValueError, match="gesperrt"):
        file_service.create_text_file(server, "plugins/Freimarken/code.geheimnis", "ab")
    with pytest.raises(ValueError, match="gesperrt"):
        file_service.write_text_file(server, G.PLUGIN_DATEI, "ab")
    with pytest.raises(ValueError, match="gesperrt"):
        file_service.upload_file(server, target_dir="plugins/Freimarken",
                                 original_filename="code.geheimnis", content_bytes=b"ab",
                                 overwrite=True)
    assert _abschrift(server).read_text(encoding="ascii") == TESTGEHEIMNIS.hex() + LF
    assert _abschrift(server).is_file()
    assert all(not G.ist_geheimnisdatei(p) for p in file_service.list_files(server, 0))


def test_48s_pfadzugriff_der_super_admins_bleibt_zu(tmp_path):
    from app.services import admin_path_service as A

    for name in ("code.geheimnis", "zugang.properties", "manager_zugang.properties",
                 "datenbank.properties"):
        datei = tmp_path / "daten" / name
        datei.parent.mkdir(exist_ok=True)
        datei.write_text("x", encoding="utf-8")
        with pytest.raises(A.PfadFehler, match="bleibt auch fuer Super-Admins zu"):
            A.pruefe(str(datei), zweck="lesen")


def test_48s_sicherung_kopie_und_vorlage_lassen_sie_aus(tmp_path):
    from app.services import backup_service, datei_vorlage_service
    from app.services.server_service import _robust_copy_tree

    server = _server(tmp_path)
    basis = Path(server.base_path)
    _abschrift(server).write_text(TESTGEHEIMNIS.hex() + LF, encoding="ascii")
    (basis / "plugins" / "Freimarken" / "config.yml").write_text("a: 1" + LF,
                                                                 encoding="utf-8")
    for umfang in ("full", "config"):
        namen = [p.name for p in backup_service._iter_backup_files(basis, umfang)]
        assert "config.yml" in namen and G.DATEINAME not in namen, umfang

    ziel = tmp_path / "kopie"
    _robust_copy_tree(basis, ziel)
    assert (ziel / "plugins" / "Freimarken" / "config.yml").is_file()
    assert not (ziel / G.PLUGIN_DATEI).exists()

    with pytest.raises(datei_vorlage_service.DateiVorlageFehler):
        datei_vorlage_service.normalisiere_pfad(G.PLUGIN_DATEI)


def test_48s_der_schluessel_wird_fuer_die_ki_geschwaerzt():
    from app.services import ai_privacy_service

    text, _ = ai_privacy_service.saeubere("code.geheimnis=" + TESTGEHEIMNIS.hex())
    assert TESTGEHEIMNIS.hex() not in text and "code.geheimnis" in text


def test_48s_der_assistent_liest_sie_nicht_aus_einem_archiv(tmp_path):
    from app.services import ai_agent_service as aas

    with pytest.raises(aas.AgentFehler, match="bleibt zu"):
        aas._tue_archiv_ansehen(None, None, None, {"pfad": str(tmp_path / "x.zip"),
                                                   "eintrag": G.PLUGIN_DATEI})


# ---------------------------------------------------------------- [R50 E50] Punkt am Ende

@pytest.mark.parametrize("name", ["code.geheimnis.", "code.geheimnis..", "CODE.GEHEIMNIS. ",
                                  "code.geheimnis ::$DATA", "code.geheimnis::$DATA"])
def test_r50_e50_name_mit_punkt_am_ende_ist_dieselbe_datei(name):
    # Windows legt "code.geheimnis." unter "code.geheimnis" ab - ein Upload darunter
    # haette das Geheimnis ersetzt. Ohne die Namensnormalisierung ist diese Probe rot.
    assert G.ist_geheimnisdatei(name)
    assert G.ist_geheimnisdatei("plugins/Freimarken/" + name)


def test_r50_e50_aehnliche_namen_bleiben_frei():
    for name in ("code.geheimnis.bak", "mein.code.geheimnis", "code.geheimnisse", "code"):
        assert not G.ist_geheimnisdatei(name)


def test_r50_e50_upload_mit_punktname_wird_abgewiesen(tmp_path):
    from app.services import file_service

    server = _server(tmp_path)
    _abschrift(server).write_text(TESTGEHEIMNIS.hex() + LF, encoding="ascii")
    for name in ("code.geheimnis.", "code.geheimnis. "):
        with pytest.raises(ValueError, match="gesperrt"):
            file_service.upload_file(server, target_dir="plugins/Freimarken",
                                     original_filename=name, content_bytes=b"ab",
                                     overwrite=True)
    assert _abschrift(server).read_text(encoding="ascii") == TESTGEHEIMNIS.hex() + LF


def _kurzname(pfad: Path) -> str | None:
    """Der 8.3-Kurzname der Datei (nur Windows, nur wenn das Volume ihn fuehrt)."""
    import sys

    if sys.platform != "win32":
        return None
    import ctypes

    puffer = ctypes.create_unicode_buffer(520)
    n = ctypes.windll.kernel32.GetShortPathNameW(str(pfad), puffer, 520)
    kurz = Path(puffer.value).name if n else ""
    return kurz if kurz and kurz.lower() != pfad.name.lower() else None


def test_r50_e50_upload_mit_8_3_kurzname_ersetzt_die_abschrift_nicht(tmp_path):
    # Der rohe Name "CODE~1.GEH" besteht die Namenspruefung; erst das aufgeloeste Ziel
    # ist die Geheimnisdatei. Ohne die Pruefung nach resolve() ist diese Probe rot.
    from app.services import file_service

    server = _server(tmp_path)
    _abschrift(server).write_text(TESTGEHEIMNIS.hex() + LF, encoding="ascii")
    kurz = _kurzname(_abschrift(server))
    if kurz is None:
        pytest.skip("Das Volume fuehrt keine 8.3-Kurznamen")
    with pytest.raises(ValueError, match="gesperrt"):
        file_service.upload_file(server, target_dir="plugins/Freimarken",
                                 original_filename=kurz, content_bytes=b"ab",
                                 overwrite=True)
    assert _abschrift(server).read_text(encoding="ascii") == TESTGEHEIMNIS.hex() + LF
