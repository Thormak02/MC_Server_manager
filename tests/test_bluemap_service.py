"""Die Karte (BlueMap) richtet der Manager selbst ein - app/services/bluemap_service.py.

Die Probendaten sind Auszuege der Dateien, die BlueMap 5.29 beim ersten Start anlegt
(Vorlagen unter common/src/main/resources/de/bluecolored/bluemap/config/ zum Tag v5.29,
Platzhalter so gefuellt, wie BlueMapConfigManager es auf Paper tut): dieselben Schluessel,
dieselbe Einrueckung, dieselben Kommentarformen.
"""
from __future__ import annotations

import hashlib
import io
import re
import zipfile
from pathlib import Path
from types import SimpleNamespace

import pytest

from app.services import bluemap_service as B

WURZEL = Path(__file__).resolve().parents[1]
NL = chr(10)

CORE = NL.join([
    "##                          ##",
    "##         BlueMap          ##",
    "##       Core-Config        ##",
    "##                          ##",
    "# 2026-12-01T12:34:56",
    "",
    "# By changing the setting (accept-download) below to TRUE you are indicating that you have",
    "# accepted mojang's EULA (https://account.mojang.com/documents/minecraft_eula).",
    "accept-download: false",
    "",
    'data: "bluemap"',
    "",
    "log: {",
    '  file: "bluemap/logs/debug.log"',
    '  #file: "bluemap/logs/debug_%1$tF_%<tH-%<tM-%<tS.log"',
    "  append: false",
    "}",
    "",
])
PLUGIN = NL.join([
    "# If the server should send live-player-updates",
    "live-player-markers: true",
    "",
    "# If this is true, players that are in a different world than the map will not be",
    "# displayed on that map.",
    "hide-different-world: false",
    "",
    "# Download the skin from mojang-serves when a player joins your server",
    "skin-download: true",
    "",
])
WEBAPP = NL.join([
    "enabled: true",
    "",
    'webroot: "bluemap/web"',
    "",
    "update-settings-file: true",
    "",
    "# Default is true",
    "use-cookies: true",
    "",
    "scripts: [",
    '  #"js/my-custom-script.js"',
    "]",
    "",
    "styles: [",
    '  #"css/my-custom-style.css"',
    "]",
    "",
])
WEBSERVER = NL.join([
    "enabled: true",
    "",
    'webroot: "bluemap/web"',
    "",
    "port: 8100",
    "",
    "additional-headers: {",
    '  "Cache-Control": "public, max-age=86400, stale-if-error=604800"',
    "}",
    "",
    "log: {",
    "  # Comment out to disable the logging completely.",
    '  file: "bluemap/logs/webserver.log"',
    '  #file: "bluemap/logs/webserver_%1$tF_%<tH-%<tM-%<tS.log"',
    "  append: false",
    '  format: "%1$s \\"%3$s %4$s %5$s\\" %6$s %7$s"',
    "}",
    "",
])


def _karte(dimension: str, name: str, sorting: int, typ: str | None = None) -> str:
    zeilen = [
        "# The path to the save folder of the world to render.",
        'world: "world"',
        "",
        "# The dimension of the world.",
        f'dimension: "{dimension}"',
    ]
    if typ:
        zeilen += ["# The dimension-type of the world.", f'dimension-type: "{typ}"']
    zeilen += [
        "# The display name of this map (how this map will be named on the webapp).",
        f'name: "{name}"',
        "",
        f"sorting: {sorting}",
        "",
        "start-pos: { x: 0, z: 0 }",
        'sky-color: "#7dabff"',
        "ambient-light: 0.1",
        "",
    ]
    return NL.join(zeilen)


WELTEN = {
    "freimarken:altfurt": "Altfurt",
    "freimarken:markstadt": "Markstadt",
    "freimarken:freistaedte": "Freistädte",
}


def _zeilen(text: str, muster: str) -> list[str]:
    return [z for z in text.splitlines() if re.match(muster, z)]


# ----------------------------------------------------------------- Vorgabe


def test_karte_yml_ist_gueltig_und_geheftet():
    vorgabe = B.lies_vorgabe()
    assert vorgabe.fassung == "5.29"
    assert (vorgabe.projekt, vorgabe.fassung_id) == ("swbUV1cr", "uHQIrUdf")
    assert re.fullmatch(r"[0-9a-f]{128}", vorgabe.sha512)
    assert list(vorgabe.welten) == [
        "freimarken:altfurt", "freimarken:markstadt", "freimarken:freistaedte",
        "freimarken:hafenwerder", "freimarken:wolkenwerder", "freimarken:hochwald",
        "freimarken:kornmark", "freimarken:stollenberg", "freimarken:vogtei",
        "freimarken:nether", "freimarken:end"]
    assert vorgabe.umgebungen == {"freimarken:nether": "minecraft:the_nether",
                                  "freimarken:end": "minecraft:the_end"}
    # Jede Welt gibt es im Plugin: Name wie unter "welten:" in seiner config.yml.
    config = (WURZEL / "freimarken" / "paper" / "src" / "main" / "resources"
              / "config.yml").read_text(encoding="utf-8")
    for dimension in vorgabe.welten:
        assert re.search(rf"^  {dimension.split(':')[1]}:$", config, re.M), dimension
    # Und keine Welt des Plugins bleibt ohne Karte (Nutzer 24.12.2026).
    abschnitt = config.split(NL + "welten:" + NL)[1]
    abschnitt = re.split(r"^[a-z]", abschnitt, maxsplit=1, flags=re.M)[0]
    assert {"freimarken:" + w for w in re.findall(r"^  ([a-z]+):$", abschnitt, re.M)} == set(
        vorgabe.welten)
    # Der Namensraum ist der des Plugins (NamespacedKey(plugin, ...), plugin.yml name).
    plugin_yml = (WURZEL / "freimarken" / "paper" / "src" / "main" / "resources"
                  / "plugin.yml").read_text(encoding="utf-8")
    assert re.search(r"^name: Freimarken$", plugin_yml, re.M)


@pytest.mark.parametrize("zeile, satz", [
    ('sha512: "abc"', "sha512 ist keine SHA-512-Pruefsumme"),
    ('modrinth-fassung: ""', "modrinth-fassung fehlt"),
])
def test_karte_yml_falsch_sagt_warum(tmp_path, zeile, satz):
    text = B.KARTE_DATEI.read_text(encoding="utf-8")
    schluessel = zeile.split(":")[0]
    text = re.sub(rf"^{schluessel}:.*$", zeile, text, flags=re.M)
    datei = tmp_path / "karte.yml"
    datei.write_text(text, encoding="utf-8")
    with pytest.raises(B.BlueMapFehler, match=satz):
        B.lies_vorgabe(datei)


def test_die_spielerseite_nennt_dieselben_karten():
    """Naht: /karten verlinkt genau die Karten, die der Manager einrichtet, unter der ID, die
    BlueMap bildet."""
    from spielerseite import weltkarten
    from spielerseite.einstellungen import Einstellungen

    vorgabe = B.lies_vorgabe()
    assert {"freimarken:" + k.welt: k.name for k in weltkarten.ALLE} == vorgabe.welten
    vorsilbe = Einstellungen.model_fields["karten_vorsilbe"].default
    for karte in weltkarten.ALLE:
        assert karte.ziel(vorsilbe) == "/karte/#" + B.karten_id("world", "freimarken:" + karte.welt)


def test_karte_yml_mit_falscher_umgebung(tmp_path):
    datei = tmp_path / "karte.yml"
    datei.write_text(B.KARTE_DATEI.read_text(encoding="utf-8").replace(
        "umgebung: nether }", "umgebung: hoelle }"), encoding="utf-8")
    with pytest.raises(B.BlueMapFehler, match="normal, nether oder ende"):
        B.lies_vorgabe(datei)


def test_karte_yml_mit_falscher_dimension(tmp_path):
    datei = tmp_path / "karte.yml"
    text = B.KARTE_DATEI.read_text(encoding="utf-8").replace('"freimarken:altfurt"', '"altfurt"')
    datei.write_text(text, encoding="utf-8")
    with pytest.raises(B.BlueMapFehler, match="keine Dimension"):
        B.lies_vorgabe(datei)


# ----------------------------------------------------------- Zeilen setzen


def test_setze_ersetzt_oberste_ebene_und_haengt_sonst_an():
    text = "a: 1" + NL + "  b: 2" + NL + "#b: 3" + NL
    assert B.setze(text, "a", "5") == "a: 5" + NL + "  b: 2" + NL + "#b: 3" + NL
    # eingerueckt und auskommentiert zaehlt nicht: angehaengt, einmal
    neu = B.setze(text, "b", "9")
    assert neu.endswith("#b: 3" + NL + "b: 9" + NL) and neu.count("b: 9") == 1
    assert B.setze(neu, "b", "9") == neu
    # "=" ist gleichwertig, und jede Zeile bekommt den Wert (der spaetere gewinnt ohnehin)
    assert B.setze("x = 1" + NL + "x: 2" + NL, "x", "3") == "x: 3" + NL + "x: 3" + NL
    # Gross und Klein zaehlt: Ein anderer Schluessel ist es nicht.
    assert B.setze("Port: 1" + NL, "port", "8100") == "Port: 1" + NL + "port: 8100" + NL


def test_setze_haelt_crlf_und_eine_letzte_zeile_ohne_umbruch():
    crlf = "a: 1\r\nb: 2"
    assert B.setze(crlf, "c", "3") == "a: 1\r\nb: 2\r\nc: 3\r\n"
    assert B.setze(crlf, "a", "7") == "a: 7\r\nb: 2"


def test_zugriffsprotokoll_wird_auskommentiert_nur_einmal():
    neu = B.passe_an("webserver.conf", WEBSERVER)
    assert '  # file: "bluemap/logs/webserver.log"' in neu
    assert '  #file: "bluemap/logs/webserver_%1$tF_%<tH-%<tM-%<tS.log"' in neu
    assert not _zeilen(neu, r"^\s*(log\.)?file\s*[:=]")
    assert B.passe_an("webserver.conf", neu) == neu


def test_webserver_nur_lokal_auf_dem_port_von_caddy():
    neu = B.passe_an("webserver.conf", WEBSERVER)
    assert _zeilen(neu, r"^ip\s*[:=]") == ['ip: "127.0.0.1"']
    assert _zeilen(neu, r"^port\s*[:=]") == ["port: 8100"]
    assert _zeilen(neu, r"^enabled\s*[:=]") == ["enabled: true"]
    # Caddy reicht /karte/ an genau diese Adresse weiter.
    caddy = (WURZEL / "deploy" / "Caddyfile").read_text(encoding="utf-8")
    assert "reverse_proxy 127.0.0.1:" + B.EINSTELLUNGEN["webserver.conf"]["port"] in caddy


@pytest.mark.parametrize("anders", ['"."', '".."', '"C:/Windows"', '"bluemap/web2"'])
def test_webroot_ist_fest(anders):
    """Gutachten 01.12.: webroot kam aus einer Datei des Servers; "." lieferte unter /karte/
    den ganzen Serverordner aus, samt Kennwoertern. Beide Dateien bekommen bluemap/web."""
    for name, text in (("webapp.conf", WEBAPP), ("webserver.conf", WEBSERVER)):
        neu = B.passe_an(name, text.replace('webroot: "bluemap/web"', "webroot: " + anders))
        assert _zeilen(neu, r"^webroot\s*[:=]") == ['webroot: "bluemap/web"'], name
    assert B.WEBROOT == "bluemap/web"


def test_core_plugin_webapp():
    core = B.passe_an("core.conf", CORE)
    assert _zeilen(core, r"^accept-download") == ["accept-download: true"]
    # Das Debug-Protokoll in core.conf ist kein Zugriffsprotokoll und bleibt.
    assert '  file: "bluemap/logs/debug.log"' in core
    plugin = B.passe_an("plugin.conf", PLUGIN)
    assert _zeilen(plugin, r"^(live-player-markers|hide-different-world|skin-download)") == [
        "live-player-markers: true", "hide-different-world: true", "skin-download: true"]
    webapp = B.passe_an("webapp.conf", WEBAPP)
    assert _zeilen(webapp, r"^(update-settings-file|use-cookies)") == [
        "update-settings-file: true", "use-cookies: false"]
    assert webapp.count('"freimarken-hinweis.js"') == 1
    assert 'scripts: [' + NL + '  "freimarken-hinweis.js"' + NL + '  #"js/my-custom-script.js"' in webapp
    for name, text in (("core.conf", core), ("plugin.conf", plugin), ("webapp.conf", webapp)):
        assert B.passe_an(name, text) == text, name


@pytest.mark.parametrize("vorher, nachher", [
    ('scripts: ["a.js"]', 'scripts: ["freimarken-hinweis.js", "a.js"]'),
    ("scripts: []", 'scripts: ["freimarken-hinweis.js"]'),
    ('scripts = [ "a.js", "b.js" ] # zwei', 'scripts = [ "freimarken-hinweis.js", "a.js", "b.js" ] # zwei'),
    ('scripts: ["freimarken-hinweis.js"]', 'scripts: ["freimarken-hinweis.js"]'),
    ("scripts [" + NL + '  "a.js"' + NL + "]", "scripts [" + NL + '  "freimarken-hinweis.js"' + NL
     + '  "a.js"' + NL + "]"),
    ("scripts: [" + NL + '  #"freimarken-hinweis.js"' + NL + "]", "scripts: [" + NL
     + '  "freimarken-hinweis.js"' + NL + '  #"freimarken-hinweis.js"' + NL + "]"),
    ("styles: []", "styles: []" + NL + "scripts: [" + NL + '  "freimarken-hinweis.js"' + NL + "]" + NL),
])
def test_skriptliste_in_jeder_form(vorher, nachher):
    """Bericht 01.12.: Ein Einfuegen nach "scripts: [" in eine EINZEILIGE Liste ergaebe zwei
    Strings ohne Trenner - HOCON verkettet sie zu einem."""
    assert B.mit_skript(vorher, "freimarken-hinweis.js") == nachher
    assert B.mit_skript(nachher, "freimarken-hinweis.js") == nachher


# ------------------------------------------------------------- Kartendateien


def _maps(ordner: Path, dateien: dict[str, str]) -> Path:
    karten = ordner / "maps"
    karten.mkdir(parents=True)
    for name, text in dateien.items():
        (karten / name).write_text(text, encoding="utf-8", newline="")
    return karten


def test_karten_nach_dimension_nicht_nach_dateiname(tmp_path):
    """Auf Paper heisst die Karte von altfurt world_freimarken_altfurt.conf - die Auswahl
    der alten Doku nach dem Dateinamen haette alle verworfen."""
    karten = _maps(tmp_path, {
        "world.conf": _karte("minecraft:overworld", "world", 0),
        "world_the_nether.conf": _karte("minecraft:the_nether", "world (minecraft:the_nether)", 100),
        "world_freimarken_altfurt.conf": _karte("freimarken:altfurt", "world (freimarken:altfurt)",
                                                300, "minecraft:overworld"),
        "zweite_altfurt.conf": _karte("freimarken:altfurt", "doppelt", 1),
    })
    zeilen, fehler, geaendert = B.ordne_karten(tmp_path, WELTEN)
    assert fehler == [] and geaendert
    assert sorted(p.name for p in karten.iterdir()) == [
        "world_freimarken_altfurt.conf", "world_freimarken_freistaedte.conf",
        "world_freimarken_markstadt.conf"]
    assert sorted(p.name for p in (tmp_path / "maps-aus").iterdir()) == [
        "world.conf", "world_the_nether.conf", "zweite_altfurt.conf"]
    for reihe, (dimension, name) in enumerate(WELTEN.items()):
        datei = karten / ("world_" + dimension.replace(":", "_") + ".conf")
        text = datei.read_text(encoding="utf-8")
        assert B.dimension_aus(text) == dimension
        assert _zeilen(text, r"^name\s*[:=]") == [f'name: "{name}"']
        assert _zeilen(text, r"^sorting\s*[:=]") == [f"sorting: {reihe}"]
        assert _zeilen(text, r"^world\s*[:=]") == ['world: "world"']
    # Die Vorlage ist die Karte der Oberwelt - aus maps-aus, denn sie selbst hat keine Karte.
    assert "Karte world_freimarken_markstadt.conf fuer freimarken:markstadt aus world.conf angelegt" in zeilen
    # Ein zweiter Lauf findet nichts mehr.
    assert B.ordne_karten(tmp_path, WELTEN) == ([], [], False)


def _nether(dimension: str, hoehlen: str, typ: str | None = None) -> str:
    return _karte(dimension, "x", 100, typ) + NL + "remove-caves-below-y: " + hoehlen + NL


def test_nether_und_ende_nach_ihrer_eigenen_vorlage(tmp_path):
    """BlueMap legt freimarken:nether wie eine Oberwelt an - mit Decke, also ein graues Brett.
    So eine Karte weicht der Vorlage des Nethers; eine von Hand geaenderte bleibt."""
    welten = {"freimarken:altfurt": "Altfurt", "freimarken:nether": "Nether",
              "freimarken:end": "Ende"}
    umgebungen = {"freimarken:nether": "minecraft:the_nether",
                  "freimarken:end": "minecraft:the_end"}
    karten = _maps(tmp_path, {
        "world.conf": _nether("minecraft:overworld", "55"),
        "world_the_nether.conf": _nether("minecraft:the_nether", "-10000"),
        "world_the_end.conf": _nether("minecraft:the_end", "-10000"),
        "world_freimarken_altfurt.conf": _nether("freimarken:altfurt", "55"),
        "world_freimarken_nether.conf": _nether("freimarken:nether", "55", "minecraft:the_nether"),
    })
    _, fehler, geaendert = B.ordne_karten(tmp_path, welten, umgebungen)
    assert fehler == [] and geaendert
    assert sorted(p.name for p in karten.iterdir()) == [
        "world_freimarken_altfurt.conf", "world_freimarken_end.conf",
        "world_freimarken_nether.conf"]
    for welt, typ in (("nether", "minecraft:the_nether"), ("end", "minecraft:the_end")):
        text = (karten / f"world_freimarken_{welt}.conf").read_text(encoding="utf-8")
        assert B.dimension_aus(text) == "freimarken:" + welt
        assert _zeilen(text, r"^dimension-type") == [f'dimension-type: "{typ}"']
        assert _zeilen(text, r"^remove-caves") == ["remove-caves-below-y: -10000"]
    # Altfurt ist eine Oberwelt und bleibt, wie BlueMap sie angelegt hat.
    assert "remove-caves-below-y: 55" in (karten / "world_freimarken_altfurt.conf").read_text()
    assert B.ordne_karten(tmp_path, welten, umgebungen) == ([], [], False)
    # Von Hand geaendert: bleibt.
    datei = karten / "world_freimarken_nether.conf"
    datei.write_text(datei.read_text(encoding="utf-8").replace("-10000", "40"), encoding="utf-8")
    assert B.ordne_karten(tmp_path, welten, umgebungen) == ([], [], False)


def test_ohne_vorlage_des_nethers_ein_fehler_und_die_vorhandene_karte_bleibt(tmp_path):
    karten = _maps(tmp_path, {
        "world.conf": _nether("minecraft:overworld", "55"),
        "world_freimarken_nether.conf": _nether("freimarken:nether", "55")})
    welten = {"freimarken:nether": "Nether", "freimarken:end": "Ende"}
    _, fehler, _ = B.ordne_karten(tmp_path, welten, {
        "freimarken:nether": "minecraft:the_nether", "freimarken:end": "minecraft:the_end"})
    assert fehler == ["Keine Karte fuer freimarken:end und keine Karte des Endes als Vorlage "
                      "(maps/ oder maps-aus/)."]
    assert [p.name for p in karten.iterdir()] == ["world_freimarken_nether.conf"]


def test_ohne_karte_der_oberwelt_ein_fehler(tmp_path):
    _maps(tmp_path, {"world_freimarken_altfurt.conf": _karte("freimarken:altfurt", "x", 300)})
    zeilen, fehler, geaendert = B.ordne_karten(tmp_path, WELTEN)
    assert geaendert
    assert fehler == [
        "Keine Karte fuer freimarken:markstadt und keine Karte der Oberwelt als Vorlage "
        "(maps/ oder maps-aus/).",
        "Keine Karte fuer freimarken:freistaedte und keine Karte der Oberwelt als Vorlage "
        "(maps/ oder maps-aus/)."]


def test_ohne_maps_nichts_zu_tun(tmp_path):
    assert B.ordne_karten(tmp_path, WELTEN) == (
        ["Noch kein Ordner maps/ - BlueMap legt ihn beim ersten Start an."], [], False)


def test_verschieben_ueberschreibt_nichts_in_maps_aus(tmp_path):
    _maps(tmp_path, {"world.conf": _karte("minecraft:overworld", "world", 0)})
    aus = tmp_path / "maps-aus"
    aus.mkdir()
    (aus / "world.conf").write_text("alt", encoding="utf-8")
    B.ordne_karten(tmp_path, {"freimarken:altfurt": "Altfurt"})
    assert (aus / "world.conf").read_text(encoding="utf-8") == "alt"
    assert B.dimension_aus((aus / "world.2.conf").read_text(encoding="utf-8")) == "minecraft:overworld"


@pytest.mark.parametrize("zeile, dimension", [
    ('dimension: "freimarken:altfurt"', "freimarken:altfurt"),
    ("dimension = freimarken:altfurt", "freimarken:altfurt"),
    ('dimension: "minecraft:overworld" # Kommentar', "minecraft:overworld"),
    ('dimension: "minecraft:overworld"\r', "minecraft:overworld"),
    ('  dimension: "x:y"', None),
    ('dimension-type: "minecraft:overworld"', None),
])
def test_dimension_lesen(zeile, dimension):
    assert B.dimension_aus("a: 1" + NL + zeile + NL) == dimension


# ---------------------------------------------------------------- Jar-Dateien


def _jar(name: str = "BlueMap", fassung: str = "5.29", datei: str = "plugin.yml") -> bytes:
    """Eine kleine Jar wie die echte: plugin.yml mit name, main, version."""
    puffer = io.BytesIO()
    with zipfile.ZipFile(puffer, "w") as archiv:
        archiv.writestr(datei, f"name: {name}" + NL + "main: de.bluecolored.bluemap.bukkit."
                        "BukkitPlugin" + NL + f'version: "{fassung}"' + NL)
        archiv.writestr("de/x.class", b"\xca\xfe")
    return puffer.getvalue()


JAR = _jar()
JAR_SHA = hashlib.sha512(JAR).hexdigest()


@pytest.mark.parametrize("inhalt, ist", [
    (JAR, True),
    (_jar(datei="paper-plugin.yml"), True),
    (_jar(name='"BlueMap"'), True),
    (_jar(name="BlueMapBanners"), False),
    (_jar(name="Freimarken"), False),
    (b"keine jar", False),
], ids=["bluemap", "paper-plugin-yml", "in-anfuehrung", "zusatzplugin", "anderes-plugin",
        "keine-jar"])
def test_bluemap_an_der_plugin_yml_nicht_am_namen(tmp_path, inhalt, ist):
    """Gutachten 01.12.: Am Dateinamen hinge auch ein Zusatz wie BlueMapBanners - dann kaeme
    BlueMap selbst nie."""
    datei = tmp_path / "bluemap-irgendwas.jar"
    datei.write_bytes(inhalt)
    assert B.ist_bluemap(datei) is ist


def test_fremde_und_doppelte_jars_werden_abgelegt(tmp_path):
    plugins = tmp_path / "plugins"
    plugins.mkdir()
    (plugins / "bluemap-5.28-paper.jar").write_bytes(_jar(fassung="5.28"))
    (plugins / "bluemap-5.29-paper.jar").write_bytes(JAR)
    (plugins / "zweite.jar").write_bytes(JAR)
    (plugins / "BlueMapBanners.jar").write_bytes(_jar(name="BlueMapBanners"))
    zeilen, da = B.ordne_jars(plugins, _vorgabe(JAR_SHA))
    assert da
    assert sorted(p.name for p in plugins.glob("*.jar")) == ["BlueMapBanners.jar", "bluemap-5.29-paper.jar"]
    assert sorted(p.name for p in (plugins / "bluemap-abgelegt").iterdir()) == [
        "bluemap-5.28-paper.jar", "zweite.jar"]
    assert zeilen == ["bluemap-5.28-paper.jar weicht von karte.yml ab - nach plugins/bluemap-abgelegt/"
                      "bluemap-5.28-paper.jar",
                      "zweite.jar doppelt - nach plugins/bluemap-abgelegt/zweite.jar"]
    assert B.ordne_jars(plugins, _vorgabe(JAR_SHA)) == ([], True)


class _Modrinth:
    """Attrappe nur an den Netzraendern von content_service. Die Mitschrift entsteht VOR
    der Antwort, damit auch ein Aufruf, der wirft, zu sehen ist."""

    def __init__(self, monkeypatch, *, inhalt: bytes = JAR, projekt: str = "swbUV1cr",
                 wirft_nach_schreiben: bool = False, abgeschaltet: bool = False):
        from app.services import content_service

        self.aufrufe: list[str] = []

        def kopf():
            self.aufrufe.append("kopf")
            if abgeschaltet:
                raise ValueError("Modrinth Provider ist deaktiviert.")
            return {"User-Agent": "probe"}

        def frage(adresse, kopf=None):
            self.aufrufe.append(adresse)
            return {"project_id": projekt, "files": [
                {"primary": True, "filename": "bluemap-5.29-paper.jar",
                 "url": "https://cdn.modrinth.com/data/swbUV1cr/versions/uHQIrUdf/bluemap-5.29-paper.jar"}]}

        def lade(adresse, ziel, kopf=None):
            self.aufrufe.append("lade " + Path(ziel).name)
            Path(ziel).write_bytes(inhalt)
            if wirft_nach_schreiben:
                raise OSError("Verbindung abgebrochen")

        monkeypatch.setattr(content_service, "_modrinth_headers", kopf)
        monkeypatch.setattr(content_service, "_request_json", frage)
        monkeypatch.setattr(content_service, "_download_file", lade)
        monkeypatch.setattr(content_service, "install_modrinth",
                            lambda *a, **k: pytest.fail("nie ueber install_modrinth"))


@pytest.mark.parametrize("fall", ["passt", "falsche_summe", "wirft_nach_schreiben",
                                  "fremdes_projekt", "abgeschaltet"])
def test_download_legt_nur_die_geheftete_jar_hinein(tmp_path, monkeypatch, fall):
    """Gutachten 01.12.: install_modrinth schrieb direkt nach plugins/ und verglich keinen
    Hash; warf es danach, lag eine ungepruefte Jar da und wurde beim Start geladen."""
    plugins = tmp_path / "plugins"
    modrinth = _Modrinth(monkeypatch, inhalt=JAR if fall != "falsche_summe" else _jar(fassung="5.30"),
                         projekt="anderes" if fall == "fremdes_projekt" else "swbUV1cr",
                         wirft_nach_schreiben=fall == "wirft_nach_schreiben",
                         abgeschaltet=fall == "abgeschaltet")
    vorgabe = _vorgabe(JAR_SHA)
    if fall == "passt":
        assert B.lade_herunter(plugins, vorgabe) == (
            "BlueMap 5.29 von Modrinth installiert (bluemap-5.29-paper.jar, Pruefsumme stimmt)")
        assert [p.name for p in plugins.iterdir()] == ["bluemap-5.29-paper.jar"]
        assert (plugins / "bluemap-5.29-paper.jar").read_bytes() == JAR
        assert modrinth.aufrufe == ["kopf", "https://api.modrinth.com/v2/version/uHQIrUdf",
                                    "lade .bluemap-5.29-paper.jar.manager-download"]
        return
    with pytest.raises(Exception) as fehler:
        B.lade_herunter(plugins, vorgabe)
    # Nichts Ungeprueftes in plugins/, auch keine Zwischendatei.
    assert not plugins.exists() or list(plugins.iterdir()) == []
    if fall == "falsche_summe":
        assert str(fehler.value) == ("Die Pruefsumme von bluemap-5.29-paper.jar stimmt nicht mit "
                                     "karte.yml ueberein - nichts installiert.")
    if fall == "fremdes_projekt":
        assert "gehoert nicht zum Projekt swbUV1cr" in str(fehler.value)


# ---------------------------------------------------------------- Einrichten


def _server(tmp_path: Path, *, bluemap: bool = True, jar: bytes | None = JAR,
            webapp: str = WEBAPP, nummer: int = 7,
            jar_name: str = "bluemap-5.29-paper.jar") -> SimpleNamespace:
    basis = tmp_path / f"server{nummer}"
    plugins = basis / "plugins"
    plugins.mkdir(parents=True)
    if jar is not None:
        (plugins / jar_name).write_bytes(jar)
    if bluemap:
        ordner = plugins / "BlueMap"
        ordner.mkdir()
        for name, text in (("core.conf", CORE), ("plugin.conf", PLUGIN),
                           ("webapp.conf", webapp), ("webserver.conf", WEBSERVER)):
            (ordner / name).write_text(text, encoding="utf-8", newline="")
        _maps(ordner, {"world.conf": _karte("minecraft:overworld", "world", 0)})
    return SimpleNamespace(id=nummer, name=f"Freimarken{nummer}", base_path=str(basis),
                           freimarken_enabled=True)


def _vorgabe(sha512: str = JAR_SHA) -> B.Vorgabe:
    return B.Vorgabe(fassung="5.29", projekt="swbUV1cr", fassung_id="uHQIrUdf", sha512=sha512,
                     welten=dict(WELTEN))


@pytest.fixture
def sauber(monkeypatch):
    """Modulzustand je Probe frisch: Lage, Fehlerlage, Drossel, Kennungen."""
    for name in ("_LETZTE_LAGE", "_LETZTE_FEHLER", "_DOWNLOAD_GESCHEITERT", "_LETZTES_NEULADEN",
                 "_JAR_KENNUNG"):
        monkeypatch.setattr(B, name, {})


def test_richte_ein_setzt_alles_und_dann_nichts_mehr(tmp_path, sauber):
    server = _server(tmp_path)
    ergebnis = B.richte_ein(None, server, laeuft=True, vorgabe=_vorgabe())
    assert ergebnis.fehler == [] and ergebnis.neu_laden
    ordner = Path(server.base_path) / "plugins" / "BlueMap"
    for name in B.EINSTELLUNGEN:
        text = (ordner / name).read_text(encoding="utf-8")
        for schluessel, wert in B.EINSTELLUNGEN[name].items():
            assert _zeilen(text, rf"^{re.escape(schluessel)}\s*[:=]") == [f"{schluessel}: {wert}"], name
    hinweis = Path(server.base_path) / "bluemap" / "web" / "freimarken-hinweis.js"
    assert hinweis.read_bytes() == B.HINWEIS_DATEI.read_bytes()
    assert not list(ordner.rglob("*.manager-neu")) and not list(hinweis.parent.glob("*.manager-neu"))
    # Die angelegten Karten tragen den Typ der Oberwelt (sonst WARN "using fallback").
    for dimension in list(WELTEN)[1:]:
        text = (ordner / "maps" / ("world_" + dimension.replace(":", "_") + ".conf")).read_text(encoding="utf-8")
        assert _zeilen(text, r"^dimension-type\s*[:=]") == ['dimension-type: "minecraft:overworld"']
    zweit = B.richte_ein(None, server, laeuft=True, vorgabe=_vorgabe())
    assert (zweit.zeilen, zweit.fehler, zweit.neu_laden) == ([], [], False)


def test_richte_ein_nur_fuer_freimarken_server(tmp_path, sauber):
    server = _server(tmp_path)
    server.freimarken_enabled = False
    ergebnis = B.richte_ein(None, server, laeuft=False, vorgabe=_vorgabe())
    assert (ergebnis.zeilen, ergebnis.fehler) == ([], [])
    assert "accept-download: false" in (Path(server.base_path) / "plugins" / "BlueMap"
                                        / "core.conf").read_text(encoding="utf-8")


def test_ein_anderer_freimarken_server_schaltet_nur_den_webserver_ab(tmp_path, sauber):
    """Gutachten 01.12.: Ein Klon uebernimmt freimarken_enabled und plugins/BlueMap; mit
    Port 8100 auf beiden zeigte Caddy unter /karte/ womoeglich die Welt des Klons."""
    server = _server(tmp_path, jar=None)
    ergebnis = B.richte_ein(None, server, laeuft=False, karte=False, vorgabe=_vorgabe())
    ordner = Path(server.base_path) / "plugins" / "BlueMap"
    webserver = (ordner / "webserver.conf").read_text(encoding="utf-8")
    assert _zeilen(webserver, r"^enabled\s*[:=]") == ["enabled: false"]
    assert webserver == WEBSERVER.replace("enabled: true", "enabled: false")
    # Sonst nichts: keine Installation, keine anderen Dateien, keine Karten.
    assert (ordner / "core.conf").read_text(encoding="utf-8") == CORE
    assert not list((Path(server.base_path) / "plugins").glob("*.jar"))
    assert sorted(p.name for p in (ordner / "maps").iterdir()) == ["world.conf"]
    assert ergebnis.neu_laden and ergebnis.fehler == []


def test_richte_ein_wirft_nie(tmp_path, sauber):
    server = SimpleNamespace(id=1, name="x", base_path=None, freimarken_enabled=True)
    ergebnis = B.richte_ein(None, server, laeuft=True, vorgabe=_vorgabe())
    assert ergebnis.fehler == ["Einrichtung abgebrochen: TypeError"]


def test_bei_laufendem_server_wird_nichts_installiert(tmp_path, monkeypatch, sauber):
    server = _server(tmp_path, jar=_jar(fassung="5.28"), bluemap=False,
                     jar_name="bluemap-5.28-paper.jar")
    from app.services import content_service

    monkeypatch.setattr(content_service, "_download_file",
                        lambda *a, **k: pytest.fail("bei laufendem Server nie herunterladen"))
    ergebnis = B.richte_ein(None, server, laeuft=True, vorgabe=_vorgabe())
    assert ergebnis.zeilen == [
        "BlueMap 5.29 fehlt oder weicht ab - es wird vor dem naechsten Start eingesetzt.",
        "plugins/BlueMap/ entsteht beim ersten Start mit BlueMap; danach setzt der Takt die Dateien."]
    # Die abweichende Jar bleibt, solange der Server laeuft.
    assert (Path(server.base_path) / "plugins" / "bluemap-5.28-paper.jar").is_file()


def test_gestoppt_wird_getauscht_und_geholt(tmp_path, monkeypatch, sauber):
    server = _server(tmp_path, jar=_jar(fassung="5.28"), bluemap=False,
                     jar_name="bluemap-5.28-paper.jar")
    _Modrinth(monkeypatch)
    ergebnis = B.richte_ein(None, server, laeuft=False, vorgabe=_vorgabe())
    plugins = Path(server.base_path) / "plugins"
    assert ergebnis.fehler == []
    assert ergebnis.zeilen[:2] == [
        "bluemap-5.28-paper.jar weicht von karte.yml ab - nach plugins/bluemap-abgelegt/"
        "bluemap-5.28-paper.jar",
        "BlueMap 5.29 von Modrinth installiert (bluemap-5.29-paper.jar, Pruefsumme stimmt)"]
    assert [p.name for p in plugins.glob("*.jar")] == ["bluemap-5.29-paper.jar"]


@pytest.mark.echte_karte
def test_gescheiterter_download_wird_gedrosselt_und_einmal_gemeldet(client, tmp_path, monkeypatch, sauber):
    """Gutachten 01.12.: Sonst wartete jeder Start (auch jedes Aufwecken aus dem Schlafmodus)
    auf die Zeitgrenzen von Modrinth, und jeder Start schickte eine Meldung."""
    from app.services import meldung_service, shop_service

    server = _server(tmp_path, jar=None, bluemap=False)
    modrinth = _Modrinth(monkeypatch, wirft_nach_schreiben=True)
    gemeldet = []
    monkeypatch.setattr(meldung_service, "melde", lambda titel, inhalt, **k: gemeldet.append(inhalt) or (True, ""))
    monkeypatch.setattr(B, "protokoll_datei", lambda: tmp_path / "logs" / "bluemap.log")
    monkeypatch.setattr(B, "lies_vorgabe", lambda pfad=None: _vorgabe())
    monkeypatch.setattr(shop_service, "shop_server", lambda db: server)
    B.vor_dem_start(None, server)
    B.vor_dem_start(None, server)
    assert [a for a in modrinth.aufrufe if a.startswith("lade")] == [
        "lade .bluemap-5.29-paper.jar.manager-download"]
    assert len(gemeldet) == 1
    assert "BlueMap liess sich nicht installieren: OSError" in gemeldet[0]
    assert not list((Path(server.base_path) / "plugins").iterdir())
    protokoll = (tmp_path / "logs" / "bluemap.log").read_text(encoding="utf-8")
    assert "neuer Versuch in etwa 6 Stunde(n)" in protokoll


@pytest.mark.echte_karte
def test_vor_dem_start_richtet_den_kartenserver_ein(client, tmp_path, monkeypatch, sauber):
    from app.services import shop_service

    karte = _server(tmp_path, jar=None, nummer=7)
    klon = _server(tmp_path, jar=None, nummer=8)
    _Modrinth(monkeypatch)
    monkeypatch.setattr(B, "protokoll_datei", lambda: tmp_path / "logs" / "bluemap.log")
    monkeypatch.setattr(B, "lies_vorgabe", lambda pfad=None: _vorgabe())
    monkeypatch.setattr(shop_service, "shop_server", lambda db: karte)
    B.vor_dem_start(None, karte)
    B.vor_dem_start(None, klon)
    assert (Path(karte.base_path) / "plugins" / "bluemap-5.29-paper.jar").is_file()
    assert "accept-download: true" in (Path(karte.base_path) / "plugins" / "BlueMap"
                                       / "core.conf").read_text(encoding="utf-8")
    assert not list((Path(klon.base_path) / "plugins").glob("*.jar"))
    assert "enabled: false" in (Path(klon.base_path) / "plugins" / "BlueMap"
                                / "webserver.conf").read_text(encoding="utf-8")


@pytest.mark.echte_karte
@pytest.mark.parametrize("shop, alle, erwartet", [(7, [7, 8], 7), (None, [7], 7), (None, [7, 8], None),
                                                   (None, [], None)])
def test_kartenserver(monkeypatch, shop, alle, erwartet):
    from app.services import shop_service

    server = {n: SimpleNamespace(id=n) for n in (7, 8)}
    monkeypatch.setattr(shop_service, "shop_server", lambda db: server.get(shop))
    monkeypatch.setattr(shop_service, "freimarken_server", lambda db: [server[n] for n in alle])
    assert B.karten_server_id(None) == erwartet


# ------------------------------------------------------------------ Takt


@pytest.fixture
def takt_aufbau(client, tmp_path, monkeypatch, sauber):
    from app.services import process_service, shop_service

    stand = {"bereit": {7}, "antwortet": True, "gesendet": [], "senden_klappt": True}
    server = _server(tmp_path)
    monkeypatch.setattr(B, "protokoll_datei", lambda: tmp_path / "logs" / "bluemap.log")
    monkeypatch.setattr(B, "lies_vorgabe", lambda pfad=None: _vorgabe())
    monkeypatch.setattr(B, "_antwortet", lambda port: stand["antwortet"])
    monkeypatch.setattr(shop_service, "freimarken_server", lambda db: [server])
    monkeypatch.setattr(shop_service, "shop_server", lambda db: server)
    monkeypatch.setattr(process_service, "is_server_ready", lambda sid: sid in stand["bereit"])

    def senden(db, srv, befehl, nutzer):
        stand["gesendet"].append((srv.id, befehl, nutzer))
        return (True, "") if stand["senden_klappt"] else (False, "Server ist nicht aktiv.")

    monkeypatch.setattr(process_service, "send_console_command", senden)
    stand["server"] = server
    stand["protokoll"] = tmp_path / "logs" / "bluemap.log"
    return stand


@pytest.mark.echte_karte
def test_takt_setzt_einmal_und_laedt_einmal_neu(takt_aufbau):
    B.takt()
    B.takt()
    assert takt_aufbau["gesendet"] == [(7, "bluemap reload", None)]
    protokoll = takt_aufbau["protokoll"].read_text(encoding="utf-8")
    assert protokoll.count("Freimarken7 (Takt)") == 1 and "bluemap reload gesendet" in protokoll


@pytest.mark.echte_karte
def test_antwortet_bluemap_nicht_wird_gedrosselt_erneut_geladen(takt_aufbau, monkeypatch):
    """Gutachten 01.12.: Scheiterte das Neuladen (Download des Clients, belegter Port), blieb
    die Karte bis zum naechsten Neustart dunkel - die Dateien waren ja schon gesetzt."""
    from app.services import meldung_service

    gemeldet = []
    monkeypatch.setattr(meldung_service, "melde", lambda titel, inhalt, **k: gemeldet.append(inhalt) or (True, ""))
    B.takt()
    takt_aufbau["antwortet"] = False
    B.takt()                                  # eben erst geladen: noch nicht erneut
    assert len(takt_aufbau["gesendet"]) == 1
    def frist_um():
        B._LETZTES_NEULADEN[7] = B.time.monotonic() - B.NEULADEN_FRUEHESTENS_SEKUNDEN

    frist_um()
    B.takt()                                  # erneut geladen, gemeldet
    B.takt()                                  # gedrosselt
    frist_um()
    B.takt()                                  # erneut geladen, NICHT noch einmal gemeldet
    assert len(takt_aufbau["gesendet"]) == 3
    assert len(gemeldet) == 1 and "BlueMap antwortet nicht auf 127.0.0.1:8100" in gemeldet[0]
    # Antwortet sie wieder, vergisst ein ruhiger Lauf die Lage; ein neuer Ausfall meldet neu.
    takt_aufbau["antwortet"] = True
    B.takt()
    takt_aufbau["antwortet"] = False
    frist_um()
    B.takt()
    assert len(gemeldet) == 2


@pytest.mark.echte_karte
def test_stoppt_der_server_im_takt_kein_fehler(takt_aufbau, monkeypatch):
    from app.services import process_service

    takt_aufbau["senden_klappt"] = False
    bereit = iter([True, False])
    monkeypatch.setattr(process_service, "is_server_ready", lambda sid: next(bereit, False))
    B.takt()
    protokoll = takt_aufbau["protokoll"].read_text(encoding="utf-8")
    assert "der Server stoppte" in protokoll and "FEHLER" not in protokoll


@pytest.mark.echte_karte
def test_takt_laesst_gestoppte_server_aus(takt_aufbau, monkeypatch):
    takt_aufbau["bereit"].clear()
    monkeypatch.setattr(B, "richte_ein", lambda *a, **k: pytest.fail("gestoppt: nichts tun"))
    B.takt()


@pytest.mark.echte_karte
def test_abgeschaltet_tut_nichts(takt_aufbau, monkeypatch):
    from app.core.config import get_settings

    monkeypatch.setattr(get_settings(), "bluemap_einrichten", False)
    monkeypatch.setattr(B, "richte_ein", lambda *a, **k: pytest.fail("abgeschaltet"))
    B.vor_dem_start(None, takt_aufbau["server"])
    B.takt()
    assert takt_aufbau["gesendet"] == []


def test_der_planer_traegt_den_takt_ein(client, _nie_wirklich_karte):
    from datetime import timedelta

    from app.tasks.scheduler import get_scheduler

    job = get_scheduler().get_job(B.JOB_ID)
    assert job is not None, "der lifespan muss den Takt eintragen"
    assert job.trigger.interval == timedelta(seconds=300)
    job.func()
    assert _nie_wirklich_karte["planer"] == 1


def test_haken_sitzt_in_start_server_vor_dem_prozess():
    """Der Haken laeuft, solange der Server aus ist: nach den Riegeln gegen einen laufenden
    oder fremden Prozess, vor Popen, in einem eigenen try."""
    text = (WURZEL / "app" / "services" / "process_service.py").read_text(encoding="utf-8")
    start = text.index("def start_server(")
    rumpf = text[start:text.index(NL + "def ", start + 1)]
    haken = rumpf.index("bluemap_service.vor_dem_start(db, server)")
    assert rumpf.index("is_running(") < haken < rumpf.index("Popen(")
    assert rumpf.rindex("try:", 0, haken) > rumpf.rindex(NL + "        except", 0, haken)
    main = (WURZEL / "app" / "main.py").read_text(encoding="utf-8")
    assert "bluemap_service.melde_beim_planer_an()" in main


# ------------------------------------------------------------- Stadtkarte [H42]

# Der Vertrag mit dem Plugin - ZEICHENGLEICH die Datei aus StadtkarteTest 42h-1
# (Bannerform 20 x 40, Bannergroesse 3: Anker 30/120).
STADTKARTE_JSON = (
    '{\n'
    '  "fassung": 1,\n'
    '  "dimension": "freimarken:freistaedte",\n'
    '  "ebene": "freimarken-freistaedte",\n'
    '  "name": "Freistaedte",\n'
    '  "an": true,\n'
    '  "hoehe": 63.0,\n'
    '  "deckkraft": 0.4,\n'
    '  "linie": 0.7,\n'
    '  "staedte": [\n'
    '    {"id": "stadt-00000000-0000-0000-0000-00000000000a", "name": "carastadt", "detail":'
    ' "carastadt - 2 Stadtbuerger", "x1": 864, "z1": 1152, "x2": 1120, "z2": 1408, "farbe":'
    ' "#395948", "symbol": {"id": "banner-00000000-0000-0000-0000-00000000000a", "bild":'
    ' "banner.png", "x": 991.5, "z": 1279.5, "anker_x": 30, "anker_y": 120}},\n'
    '    {"id": "stadt-00000000-0000-0000-0000-00000000000b", "name": "dorfheim", "detail":'
    ' "dorfheim - 0 Stadtbuerger", "x1": -288, "z1": -576, "x2": -32, "z2": -320, "farbe":'
    ' "#9aa5ab"}\n'
    '  ]\n'
    '}\n')


def _stadtkarte_server(tmp_path: Path, inhalt: str = STADTKARTE_JSON) -> tuple[Path, Path]:
    basis = tmp_path / "server"
    karte = basis / "plugins" / "Freimarken" / "karte"
    (karte / "bilder").mkdir(parents=True)
    (karte / "freistaedte.json").write_text(inhalt, encoding="utf-8", newline="")
    (karte / "bilder" / "banner.png").write_bytes(b"\x89PNG-probe")
    ordner = basis / "plugins" / "BlueMap"
    _maps(ordner, {
        "world_freimarken_freistaedte.conf": _karte("freimarken:freistaedte", "Freistädte", 2)
        + "marker-sets: {\n}\n",
        "world_freimarken_altfurt.conf": _karte("freimarken:altfurt", "Altfurt", 0),
    })
    return basis, ordner


def _srv(basis: Path) -> SimpleNamespace:
    return SimpleNamespace(id=1, name="x", base_path=str(basis))


def _junction(verknuepfung: Path, ziel: Path) -> bool:
    """Eine Windows-Abzweigung anlegen. False, wenn das System das nicht hergibt."""
    import subprocess

    verknuepfung.parent.mkdir(parents=True, exist_ok=True)
    fertig = subprocess.run(["cmd", "/c", "mklink", "/J", str(verknuepfung), str(ziel)],
                            capture_output=True, text=True)
    return fertig.returncode == 0 and verknuepfung.exists()


def test_42h_bilder_verweis_nach_draussen_wird_nicht_gelesen(tmp_path):
    """Pruefer H42: bilder/ als Junction auf einen fremden Ordner - SYSTEM darf dort nichts
    lesen und in den oeffentlichen webroot legen."""
    basis, ordner = _stadtkarte_server(tmp_path)
    draussen = tmp_path / "geschuetzt"
    draussen.mkdir()
    (draussen / "banner.png").write_bytes(b"GEHEIM")
    bilder = basis / B.STADTKARTE_BILDER
    (bilder / "banner.png").unlink()
    bilder.rmdir()
    if not _junction(bilder, draussen):
        pytest.skip("Abzweigung laesst sich hier nicht anlegen")
    ergebnis = B.Ergebnis()
    B.uebertrage_stadtkarte(_srv(basis), ordner, ergebnis)
    assert not (basis / B.WEBROOT / B.STADTKARTE_WEB / "banner.png").exists()
    assert any("banner.png" in f for f in ergebnis.fehler)


def test_42h_webordner_verweis_nach_draussen_wird_nicht_beschrieben(tmp_path):
    """Pruefer H42: web/freimarken-karte als Junction - SYSTEM schreibt nicht ausserhalb."""
    basis, ordner = _stadtkarte_server(tmp_path)
    draussen = tmp_path / "fremd"
    draussen.mkdir()
    if not _junction(basis / B.WEBROOT / B.STADTKARTE_WEB, draussen):
        pytest.skip("Abzweigung laesst sich hier nicht anlegen")
    ergebnis = B.Ergebnis()
    B.uebertrage_stadtkarte(_srv(basis), ordner, ergebnis)
    assert list(draussen.iterdir()) == []
    assert any(B.STADTKARTE_WEB in f for f in ergebnis.fehler)
    # Die Kartendatei bekommt ihren Block trotzdem.
    assert ergebnis.neu_laden


def test_42h_markersatz_aus_dem_vertrag():
    stand = B.lies_stadtkarte_text(STADTKARTE_JSON)
    block = B.markersatz(stand)
    assert block.startswith(B._BLOCK_ANFANG + "\nmarker-sets: {\n  freimarken-freistaedte: {\n")
    assert block.endswith("}\n" + B._BLOCK_ENDE + "\n")
    assert 'label: "Freistaedte"' in block
    assert ("      stadt-00000000-0000-0000-0000-00000000000a: {\n        type: \"shape\"\n"
            "        label: \"carastadt\"\n        detail: \"carastadt - 2 Stadtbuerger\"\n"
            "        position: { x: 992, y: 63, z: 1280 }\n"
            "        shape: [ { x: 864, z: 1152 }, { x: 1120, z: 1152 }, { x: 1120, z: 1408 },"
            " { x: 864, z: 1408 } ]\n        shape-y: 63\n"
            "        fill-color: { r: 57, g: 89, b: 72, a: 0.4 }\n"
            "        line-color: { r: 57, g: 89, b: 72, a: 0.7 }\n"
            "        depth-test: false\n      }\n") in block
    assert ("      banner-00000000-0000-0000-0000-00000000000a: {\n        type: \"poi\"\n"
            "        label: \"carastadt\"\n        detail: \"carastadt - 2 Stadtbuerger\"\n"
            "        position: { x: 991.5, y: 63, z: 1279.5 }\n"
            "        icon: \"freimarken-karte/banner.png\"\n"
            "        anchor: { x: 30, y: 120 }\n      }\n") in block
    assert block.count('type: "shape"') == 2 and block.count('type: "poi"') == 1


def test_42h_beschriftung_maskiert_bild_und_kennung_geprueft():
    stand = B.lies_stadtkarte_text(STADTKARTE_JSON)
    stand["staedte"][0]["name"] = '<b>x</b> & "y"'
    stand["staedte"][0]["symbol"]["bild"] = "../../core.conf"
    stand["staedte"][1]["id"] = "boese: { }"
    block = B.markersatz(stand)
    assert 'label: "&lt;b&gt;x&lt;/b&gt; &amp; \\"y\\""' in block
    assert "core.conf" not in block and 'type: "poi"' not in block
    assert "boese" not in block and block.count('type: "shape"') == 1


def test_42h_aus_oder_ohne_datei_kein_block():
    stand = B.lies_stadtkarte_text(STADTKARTE_JSON)
    stand["an"] = False
    assert B.markersatz(stand) == ""
    assert B.lies_stadtkarte_text(STADTKARTE_JSON.replace('"fassung": 1', '"fassung": 2')) is None
    assert B.lies_stadtkarte_text("{ kaputt") is None


def test_42h_takt_traegt_ein_einmal_und_nur_in_die_karte_der_welt(tmp_path):
    basis, ordner = _stadtkarte_server(tmp_path)
    ergebnis = B.Ergebnis()
    B.uebertrage_stadtkarte(_srv(basis), ordner, ergebnis)
    frei = (ordner / "maps" / "world_freimarken_freistaedte.conf").read_text(encoding="utf-8")
    alt = (ordner / "maps" / "world_freimarken_altfurt.conf").read_text(encoding="utf-8")
    assert ergebnis.neu_laden and frei.count(B._BLOCK_ANFANG) == 1
    assert frei.startswith(_karte("freimarken:freistaedte", "Freistädte", 2) + "marker-sets: {\n}\n")
    assert B._BLOCK_ANFANG not in alt
    assert (basis / "bluemap" / "web" / "freimarken-karte" / "banner.png").read_bytes() == b"\x89PNG-probe"
    # Ein zweiter Lauf ohne Aenderung: kein Neuladen.
    zweiter = B.Ergebnis()
    B.uebertrage_stadtkarte(_srv(basis), ordner, zweiter)
    assert not zweiter.neu_laden and zweiter.zeilen == []
    # Ebene aus: der Block geht wieder, der Rest der Datei bleibt.
    (basis / B.STADTKARTE_DATEI).write_text(STADTKARTE_JSON.replace('"an": true', '"an": false'),
                                            encoding="utf-8", newline="")
    dritter = B.Ergebnis()
    B.uebertrage_stadtkarte(_srv(basis), ordner, dritter)
    assert dritter.neu_laden
    assert (ordner / "maps" / "world_freimarken_freistaedte.conf").read_text(encoding="utf-8") \
        == _karte("freimarken:freistaedte", "Freistädte", 2) + "marker-sets: {\n}\n"


def test_42h_crlf_bleibt():
    text = "dimension: \"freimarken:freistaedte\"\r\nname: \"x\"\r\n"
    block = B._BLOCK_ANFANG + "\nx: 1\n" + B._BLOCK_ENDE + "\n"
    neu = B.mit_markersatz(text, block)
    assert neu == text + block.replace("\n", "\r\n")
    assert B.mit_markersatz(neu, "") == text


def test_43g_fehlende_endmarke_schneidet_nichts_ab(tmp_path):
    basis, ordner = _stadtkarte_server(tmp_path)
    datei = ordner / "maps" / "world_freimarken_freistaedte.conf"
    kaputt = datei.read_text(encoding="utf-8") + B._BLOCK_ANFANG + "\nx: 1\n# Zeile des Betreibers\n"
    datei.write_text(kaputt, encoding="utf-8", newline="")
    with pytest.raises(B.MarkerFehler):
        B.mit_markersatz(kaputt, "")
    ergebnis = B.Ergebnis()
    B.uebertrage_stadtkarte(_srv(basis), ordner, ergebnis)
    assert datei.read_text(encoding="utf-8") == kaputt, "die Datei bleibt unveraendert"
    assert any("Endmarke" in f and datei.name in f for f in ergebnis.fehler)


def test_43g_die_hinweisleiste_geht_nicht_durch_einen_gelegten_verweis(tmp_path):
    text = Path(B.__file__).read_text(encoding="utf-8")
    assert "zwischen.write_bytes" not in text, "Zwischendatei nur exklusiv anlegen"


def test_44m_detail_ist_reiner_text_mit_zeilenumbruch():
    """Stadt- und Buendnisnamen in den Detailzeilen: nur <br> ueberlebt als Markup -
    auch wenn die Datei nicht vom Plugin kommt. Die Ausgabe des Plugins bleibt gleich."""
    stand = B.lies_stadtkarte_text(STADTKARTE_JSON)
    stand["staedte"][0]["detail"] = ('Stadt &lt;b&gt;x&lt;/b&gt;<br><img src=x onerror=alert(1)>'
                                     '<br>Bund "A" &amp; B<br><script>y</script>')
    block = B.markersatz(stand)
    assert "<img" not in block and "<script" not in block
    assert ('detail: "Stadt &lt;b&gt;x&lt;/b&gt;<br>&lt;img src=x onerror=alert(1)&gt;'
            '<br>Bund &quot;A&quot; &amp; B<br>&lt;script&gt;y&lt;/script&gt;"') in block
    assert B.nur_text_detail("carastadt - 2 Stadtbuerger") == "carastadt - 2 Stadtbuerger"
    assert B.nur_text_detail("a &#39;b&#39;<br>c") == "a &#x27;b&#x27;<br>c"
    assert B.nur_text_detail(None) == ""
