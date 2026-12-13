"""Zehn Leser, eine Regel [M44, 12.12.2026]: Wer eine Java-Properties-Datei liest, liest
sie ueber ``properties_service`` - je Dienst eine Probe mit genau der Gestalt, die der
eigene Zerleger vorher NICHT sah: ``schluessel: wert``, ``schluessel = wert``, ein
Kommentar, eine Fortsetzungszeile, ein gefluchteter Wert, der letzte Eintrag gewinnt.
"""
from __future__ import annotations

from pathlib import Path
from types import SimpleNamespace


def _datei(tmp_path: Path, inhalt: str) -> Path:
    tmp_path.mkdir(parents=True, exist_ok=True)
    (tmp_path / "server.properties").write_text(inhalt, encoding="utf-8")
    return tmp_path


def test_werte_aus_text_liest_wie_java():
    from app.services import properties_service as ps

    werte = ps.werte_aus_text("# kommentar=nein\nwhite-list: true\nmotd = A\\u00e4\\\nB\n"
                              "max-players=5\nmax-players=7\n")
    assert werte == {"white-list": "true", "motd": "AäB", "max-players": "7"}
    # Rundweg: was zeile_fuer schreibt, liest Java (und werte_aus_text) unveraendert.
    for wert in (" a=b:c", "C:\\pfad\\", "\u00e4 # !"):
        assert ps.werte_aus_text(ps.zeile_fuer("motd", wert)) == {"motd": wert}
    assert ps.werte_aus_text(None) == {}


def test_ai_config_properties_und_parse_inhalt(tmp_path):
    from app.services import ai_config_service as ac

    basis = _datei(tmp_path / "a", "max-players : 20\n! kommentar\nmotd=Hallo \n")
    assert ac._properties(SimpleNamespace(base_path=str(basis))) == {
        "max-players": "20", "motd": "Hallo"}
    assert ac._parse_inhalt("server.properties", "white-list: true\npvp = false\n") == {
        "white-list": "true", "pvp": "false"}
    assert ac._parse_inhalt("config.yml", "a=b") == {}


def test_ai_agent_setzt_auch_eine_zeile_mit_doppelpunkt(monkeypatch):
    from app.services import ai_agent_service as ag
    from app.services import ai_config_service, file_service

    geschrieben: list[str] = []
    monkeypatch.setattr(file_service, "read_text_file", lambda server, pfad: SimpleNamespace(
        content="motd = Alt\nmax-players : 10\n"))
    monkeypatch.setattr(file_service, "write_text_file",
                        lambda server, pfad, inhalt: geschrieben.append(inhalt))
    monkeypatch.setattr(ai_config_service, "pruefe_vorschlaege", lambda vorschlaege, da: {
        "aenderungen": [{"schluessel": "max-players", "wert": "20",
                         "alt": da.get("max-players")}], "abgelehnt": []})
    ergebnis = ag._tue_einstellung(None, None, SimpleNamespace(base_path="."),
                                   {"schluessel": "max-players", "wert": "20"})
    assert geschrieben == ["motd = Alt\nmax-players=20\n"]
    assert "10" in ergebnis["meldung"]


def test_file_service_eula_mit_leerzeichen():
    from app.services import file_service

    nutzlast = file_service.get_assistant_payload("eula.txt", "#hinweis\neula = true\n")
    assert nutzlast["fields"][0]["value"] == "true"
    nutzlast = file_service.get_assistant_payload("eula.txt", "eula=true\neula: false\n")
    assert nutzlast["fields"][0]["value"] == "false"


def test_hub_capture_liest_mit_doppelpunkt(tmp_path):
    from app.services import hub_capture_service as hc

    basis = _datei(tmp_path, "online-mode: false\nnetwork-compression-threshold = 256\n")
    assert hc._read_property(str(basis), "online-mode") == "false"
    assert hc._read_property(str(basis), "network-compression-threshold") == "256"
    assert hc._read_property(str(tmp_path / "fehlt"), "online-mode") is None


def test_process_max_players_und_whitelist(tmp_path):
    from app.services import process_service as pr

    basis = _datei(tmp_path, "max-players = 20\n")
    assert pr._read_max_players_from_server_properties(str(basis)) == 20
    _datei(tmp_path, "max-players=abc\n")
    assert pr._read_max_players_from_server_properties(str(basis)) is None
    # "white-list: true" ist fuer Minecraft an - das Abschalten braucht den Admin.
    assert pr.whitelist_wird_abgeschaltet("server.properties", "white-list: true\n",
                                          "white-list=false\n")
    # Der letzte Eintrag gilt: zuletzt "false" heisst, sie war gar nicht an.
    assert not pr.whitelist_wird_abgeschaltet(
        "server.properties", "white-list=true\nwhite-list=false\n", "white-list=false\n")
    # "true " mit Rand ist fuer Boolean.valueOf falsch - also abgeschaltet.
    assert pr.whitelist_wird_abgeschaltet("server.properties", "white-list=true\n",
                                          "white-list=true \n")


def test_server_import_port_mit_leerzeichen(tmp_path):
    from app.services import server_import_service as si

    assert si.detect_server_port(_datei(tmp_path / "a", "server-port : 25570\n")) == 25570
    assert si.detect_server_port(_datei(tmp_path / "b", "server-port=99999\n")) is None
    assert si.detect_server_port(_datei(tmp_path / "c", "# server-port=1\n")) is None


def test_server_service_erkennt_den_loopback_bind_mit_leerzeichen(tmp_path, monkeypatch):
    from app.services import server_service as ss

    gesetzt: list[tuple[str, str]] = []
    monkeypatch.setattr(ss, "_upsert_server_property",
                        lambda server, k, v: gesetzt.append((k, v)))
    basis = _datei(tmp_path, "server-ip = 127.0.0.1\n")
    ss.cleanup_velocity_leftovers(SimpleNamespace(base_path=str(basis)))
    assert ("online-mode", "true") in gesetzt and ("server-ip", "") in gesetzt


def test_transfer_kopiert_entfluchtet(tmp_path, monkeypatch):
    from app.services import server_service as ss
    from app.services import transfer_service as ts

    gesetzt: dict[str, str] = {}
    monkeypatch.setattr(ss, "_upsert_server_property",
                        lambda server, k, v: gesetzt.__setitem__(k, v))
    quelle = SimpleNamespace(base_path=str(_datei(
        tmp_path / "q", "difficulty : hard\nresource-pack=A\\\\B\nserver-port=25565\n")))
    ts._kopiere_properties(quelle, SimpleNamespace(base_path=str(tmp_path / "z")))
    assert gesetzt.get("difficulty") == "hard"
    assert gesetzt.get("resource-pack") == "A\\B"
    assert "server-port" not in gesetzt


# ------------------------------------------------------- Behebung nach der Pruefung

def test_44m_b1_der_schluessel_wird_entfluchtet_wie_bei_java(tmp_path):
    """44m-B1: Java entflucht auch den SCHLUESSEL (loadConvert), und eine
    Fortsetzungszeile verliert ihren fuehrenden Zwischenraum. Las der Riegel anders,
    schaltete ``white\\-list=false`` die Whitelist ohne Admin ab."""
    from app.services import process_service as pr
    from app.services import properties_service as ps

    alt = "white-list=true\n"
    for angehaengt in ("white\\-list=false", "white\\u002dlist=false",
                       "\\u0077hite-list=false", "white-\\\n   list=false",
                       "white\\\n\t\f-list : false"):
        neu = alt + angehaengt + "\n"
        assert ps.werte_aus_text(neu)["white-list"] == "false", angehaengt
        assert pr.whitelist_wird_abgeschaltet("server.properties", alt, neu), angehaengt
    # "\t" im Schluessel ist ein Tabulator, kein "t": "whi\te-list" ist ein ANDERER
    # Schluessel, die Whitelist bleibt an.
    neu = alt + "whi\\te-list=false\n"
    assert ps.werte_aus_text(neu)["white-list"] == "true"
    assert ps.werte_aus_text(neu)["whi\te-list"] == "false"
    assert not pr.whitelist_wird_abgeschaltet("server.properties", alt, neu)
    # Der Schreiber trifft denselben Eintrag wie der Leser, statt einen zweiten anzuhaengen.
    datei = _datei(tmp_path, "white\\-list=false\nmotd=x\n") / "server.properties"
    assert ps.schreibe_wert(datei, "white-list", "true") is None
    assert datei.read_text(encoding="utf-8") == "white-list=true\nmotd=x\n"


def _agent_mit_datei(monkeypatch, vorher: str, schluessel: str, wert: str) -> list[str]:
    from app.services import ai_config_service, file_service

    geschrieben: list[str] = []
    monkeypatch.setattr(file_service, "read_text_file",
                        lambda server, pfad: SimpleNamespace(content=vorher))
    monkeypatch.setattr(file_service, "write_text_file",
                        lambda server, pfad, inhalt: geschrieben.append(inhalt))
    monkeypatch.setattr(ai_config_service, "pruefe_vorschlaege", lambda vorschlaege, da: {
        "aenderungen": [{"schluessel": schluessel, "wert": wert,
                         "alt": da.get(schluessel)}], "abgelehnt": []})
    return geschrieben


def test_44m_b2_agent_schreibt_ueber_logische_zeilen(monkeypatch):
    """44m-B2: Eine Fortsetzungszeile ist fuer Java ein Stueck des Wertes darueber. Das
    Agent-Werkzeug zerlegte physische Zeilen, ersetzte nur ``motd=Hallo\\`` und liess
    ``white-list=false`` als eigenen Eintrag stehen - die Whitelist war danach aus."""
    from app.services import ai_agent_service as ag
    from app.services import properties_service as ps

    vorher = "white-list=true\nmotd=Hallo\\\nwhite-list=false\n"
    assert ps.werte_aus_text(vorher)["white-list"] == "true"
    geschrieben = _agent_mit_datei(monkeypatch, vorher, "motd", "Neu")
    ag._tue_einstellung(None, None, SimpleNamespace(base_path="."),
                        {"schluessel": "motd", "wert": "Neu"})
    assert geschrieben == ["white-list=true\nmotd=Neu\n"]
    assert ps.werte_aus_text(geschrieben[0])["white-list"] == "true"


def test_44m_b2_agent_fragt_den_riegel_ueber_die_ganze_datei(monkeypatch):
    """44m-B2: Was immer der Schreiber aus der Datei macht - schaltet das Ergebnis die
    Whitelist ab, braucht es den Admin. Gefragt wird der Riegel ueber die GANZE Datei."""
    import pytest

    from app.services import ai_agent_service as ag
    from app.services import properties_service as ps

    vorher = "white-list=true\nmotd=Alt\n"
    geschrieben = _agent_mit_datei(monkeypatch, vorher, "motd", "Neu")
    monkeypatch.setattr(ps, "setze_im_text",
                        lambda text, schluessel, wert, **_: "white-list=false\nmotd=Neu\n")
    for person in (None, SimpleNamespace(role="moderator")):
        with pytest.raises(ag.AgentFehler, match="Admin-Rechte"):
            ag._tue_einstellung(None, person, SimpleNamespace(base_path="."),
                                {"schluessel": "motd", "wert": "Neu"})
    assert geschrieben == []
    ag._tue_einstellung(None, SimpleNamespace(role="admin"), SimpleNamespace(base_path="."),
                        {"schluessel": "motd", "wert": "Neu"})
    assert geschrieben == ["white-list=false\nmotd=Neu\n"]
