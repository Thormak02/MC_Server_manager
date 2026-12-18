"""Das gemeinsame Geheimnis der Verknuepf- und Gutscheincodes [S48, Nutzerentscheid 13.12.2026].

WARUM
In ``verknuepfcodes`` (Plugin schreibt, Spielerseite liest) und ``gutscheine.code_hash``
(Manager schickt, Plugin loest ein) steht nur ein Hash des Codes. Als blosser SHA-256 liesse
er sich aus einem gestohlenen Datenbankabzug durchprobieren. Mit HMAC-SHA256 und einem
Geheimnis, das NICHT in der Datenbank steht, geht das nicht mehr.

DREI KENNEN DASSELBE GEHEIMNIS - eine Quelle, Abschriften daneben:
* QUELLE: ``data/freimarken/code.geheimnis`` (eine Zeile, Hex; ``ablage_datei``). Nicht im
  Repo, nicht in der config.yml - die zeigt der Manager im Dateieditor, im Assistenten, in
  Vorlagen und Exporten.
* PLUGIN: ``plugins/Freimarken/code.geheimnis`` (``PLUGIN_DATEI``), vor JEDEM Start eines
  Freimarken-Servers aus der Quelle hingelegt (``vor_dem_start``, ein Schritt des
  Live-Starts). Das Plugin liest sie beim Start (``Codegeheimnis.java``). Nur wenn das Jar
  unter plugins/ diese Klasse enthaelt (``jar_kennt_es``) - ein Jar von vor S48 (Rueckweg,
  gescheiterter Bau) bekommt keine Abschrift und Gutscheine als SHA-256.
* SPIELERSEITE: der Schluessel ``code.geheimnis`` in ihrer Zugangsdatei
  (``spielerseite/zugang.py``). Fehlt er, traegt ihn dieser Dienst ein, wenn er die Datei
  schreiben darf; sonst ``datenbank_einrichten.ps1`` (laeuft als Administrator und nimmt
  denselben Wert aus der Quelle).

EINMAL ERZEUGT, NIE ERSETZT
Fehlt die Quelle, wird sie EINMAL angelegt - aus der Abschrift dieses Servers (Gutscheine
leben lange; ein neues Geheimnis machte sie uneinloesbar), sonst aus der Zugangsdatei der
Seite, sonst neu. Eine abweichende Abschrift wird NIE ueberschrieben: Es kommt eine
Warnzeile, und fuer diesen Server schickt der Manager Gutscheine weiter in der Form, die
sein Plugin kennt (``fuer_server``).

DER WERT steht in keiner Zeile, keinem Protokoll und keiner Ausnahme dieses Moduls.
"""
from __future__ import annotations

import hashlib
import hmac
import re
import secrets
import zipfile
from pathlib import Path, PurePath

from app.core.config import get_settings

# Der Dateiname - eine Absprache mit dem Plugin (Codegeheimnis.DATEI). Dieselbe Datei ist
# in jeder Ansicht des Managers gesperrt (``ist_geheimnisdatei``).
DATEINAME = "code.geheimnis"
PLUGIN_DATEI = "plugins/Freimarken/" + DATEINAME
# Der Schluessel in der Zugangsdatei der Spielerseite (zugang.SCHLUESSEL_CODE_GEHEIMNIS).
SCHLUESSEL_SEITE = "code.geheimnis"
# Wie im Plugin und in der Seite: mindestens 32 Byte als Hex, gerade Anzahl.
MINDESTENS_HEX = 64
BYTES_NEU = 32
_NUR_HEX = re.compile(r"[0-9a-fA-F]+")
# Woran der Manager ein Jar erkennt, das das Geheimnis liest: Codegeheimnis.java im Kern,
# ohne Umbenennung in die Jar gepackt (freimarken/paper/build.gradle.kts).
KLASSE_IM_JAR = "de/freimarken/kern/Codegeheimnis.class"


def ablage_datei() -> Path:
    return Path(get_settings().data_dir) / "freimarken" / DATEINAME


def seiten_zugang() -> Path:
    return Path(get_settings().data_dir) / "spielerseite" / "zugang.properties"


def ist_geheimnisdatei(pfad) -> bool:
    """Ist das die Geheimnisdatei (gleich wo)? Die EINE Regel fuer jede Ansicht."""
    name = PurePath(str(pfad or "").replace(chr(92), "/")).name
    # [R50 E50] Windows streicht Punkte und Leerzeichen am Ende ("code.geheimnis." ist
    # dort DIESELBE Datei) und kennt Datenstroeme ("code.geheimnis::$DATA"). Der blanke
    # Namensvergleich liess beides durch: ein Upload unter dem Punktnamen haette die
    # Geheimnisdatei ueberschrieben. Das faengt Schreibweisen ab; einen 8.3-Kurznamen
    # (CODE~1.GEH) erkennt erst der Vergleich am AUFGELOESTEN Pfad (resolve liefert den
    # Langnamen) - darum pruefen Upload und resolve_server_path nach dem Aufloesen.
    name = name.split(":", 1)[0].rstrip(". ")
    return name.lower() == DATEINAME


def aus_text(text: str | None) -> bytes | None:
    """Wie Plugin und Seite: Rand weg, mindestens 64 Hexziffern, gerade Anzahl."""
    rein = str(text or "").strip()
    # Nur Hexziffern: bytes.fromhex nimmt auch Zwischenraum IN der Zahl, Java nicht.
    if len(rein) < MINDESTENS_HEX or len(rein) % 2 or not _NUR_HEX.fullmatch(rein):
        return None
    return bytes.fromhex(rein)


def hash_hex(geheimnis: bytes | None, normalisiert: str) -> str:
    """HMAC-SHA256 mit Geheimnis, sonst SHA-256 - hex klein, ueber die ASCII-Form."""
    roh = normalisiert.encode("ascii")
    if geheimnis:
        return hmac.new(geheimnis, roh, hashlib.sha256).hexdigest()
    return hashlib.sha256(roh).hexdigest()


def gleich(a, b) -> bool:
    """Zeitkonstant, ohne Gross-/Kleinschreibung."""
    return hmac.compare_digest(str(a or "").lower().encode("ascii", "replace"),
                               str(b or "").lower().encode("ascii", "replace"))


def _lies(datei: Path) -> bytes | None:
    try:
        return aus_text(datei.read_text(encoding="utf-8", errors="replace"))
    except OSError:
        return None


def lies() -> bytes | None:
    """Die Quelle - oder None."""
    return _lies(ablage_datei())


def _abschrift(server) -> bytes | None:
    """Die Abschrift unter plugins/Freimarken/ - roh, gleich welches Jar daneben liegt."""
    basis = str(getattr(server, "base_path", "") or "").strip()
    if not basis:
        return None
    return _lies(Path(basis) / PLUGIN_DATEI)


def jar_kennt_es(server) -> bool:
    """Kennt das Jar unter plugins/ das Geheimnis (``KLASSE_IM_JAR``)? Ein Jar von vor S48
    (Rueckweg mit plugin-sperre.txt, gescheiterter Bau) liest die Abschrift nicht und sucht
    Gutscheine nur als SHA-256. Kein Jar, kein Zip: nein."""
    from app.services import freimarken_einrichtung_service as einrichtung

    basis = str(getattr(server, "base_path", "") or "").strip()
    if not basis:
        return False
    jar = Path(basis) / einrichtung.PLUGIN_ORDNER / einrichtung.PLUGIN_DATEI
    try:
        with zipfile.ZipFile(jar) as offen:
            return KLASSE_IM_JAR in offen.namelist()
    except (OSError, zipfile.BadZipFile):
        return False


def fuer_server(server) -> bytes | None:
    """Das Geheimnis, das das Plugin DIESES Servers kennt - seine Abschrift.

    Fuer Gutscheine zaehlt sie und nicht die Quelle: Das Plugin hat sie beim Start gelesen.
    Fehlt sie (Server noch nie mit diesem Stand gestartet) oder kennt das Jar unter plugins/
    sie nicht (``jar_kennt_es``), bleibt es bei SHA-256 - das findet jedes Plugin.
    """
    if not jar_kennt_es(server):
        return None
    return _abschrift(server)


def _seitenwert() -> tuple[bytes | None, str]:
    """(Wert, Lage) aus der Zugangsdatei der Seite: "fehlt", "ohne", "da", "gesperrt"."""
    from app.services import properties_service

    datei = seiten_zugang()
    if not datei.is_file():
        return None, "fehlt"
    try:
        werte = properties_service.lies_alle(datei)
    except OSError:
        return None, "gesperrt"
    wert = aus_text(werte.get(SCHLUESSEL_SEITE))
    return wert, ("da" if wert else "ohne")


def _schreibe_neu(datei: Path, wert: bytes) -> bool:
    """Legt eine Datei NUR an, wenn es sie nicht gibt. False: gab es schon."""
    datei.parent.mkdir(parents=True, exist_ok=True)
    try:
        with datei.open("x", encoding="ascii", newline="\n") as aus:
            aus.write(wert.hex() + "\n")
    except FileExistsError:
        return False
    return True


def sichere(server=None) -> tuple[bytes | None, list[str]]:
    """Die Quelle - und wenn sie fehlt, EINMAL angelegt. Ersetzt nie etwas."""
    datei = ablage_datei()
    if datei.exists():
        wert = lies()
        if wert is None:
            return None, ["Codegeheimnis: data/freimarken/" + DATEINAME + " ist unbrauchbar "
                          "(nicht ersetzt) - Codes bleiben SHA-256, bis das geklaert ist."]
        return wert, []
    herkunft = "neu erzeugt"
    # Roh, nicht fuer_server: Auch unter einem alten Jar (Rueckweg) haengen Gutscheine des
    # S48-Jars davor an dieser Abschrift.
    wert = _abschrift(server) if server is not None else None
    if wert is not None:
        herkunft = "aus der Abschrift dieses Servers uebernommen"
    else:
        wert, _lage = _seitenwert()
        if wert is not None:
            herkunft = "aus der Zugangsdatei der Spielerseite uebernommen"
        else:
            wert = secrets.token_bytes(BYTES_NEU)
    if not _schreibe_neu(datei, wert):
        # Ein zweiter Start war schneller - sein Wert gilt.
        wert = lies()
        return wert, ([] if wert else ["Codegeheimnis: Quelle nicht lesbar."])
    return wert, ["Codegeheimnis angelegt (" + herkunft + "): data/freimarken/" + DATEINAME
                  + " - nicht im Repo, nie ersetzt."]


def _an_seite(wert: bytes) -> tuple[bool, list[str]]:
    """Traegt den Schluessel in die Zugangsdatei der Seite ein, wenn er dort fehlt.

    Erstes Glied: Kennt die Seite danach DENSELBEN Wert (oder gibt es keine Seite)? Nur dann
    bekommt ein Plugin seine erste Abschrift - sonst schriebe es HMAC-Verknuepfcodes, die
    die Seite nie findet."""
    vorhanden, lage = _seitenwert()
    if lage == "fehlt":
        return True, []
    if lage == "gesperrt":
        return False, ["Codegeheimnis: Die Zugangsdatei der Spielerseite ist fuer den Manager "
                       "nicht lesbar - datenbank_einrichten.ps1 (als Administrator) traegt es "
                       "dort ein."]
    if lage == "da":
        if gleich(vorhanden.hex(), wert.hex()):
            return True, []
        return False, ["WARNUNG Codegeheimnis: Die Zugangsdatei der Spielerseite hat ein "
                       "ANDERES " + SCHLUESSEL_SEITE + " (nicht ersetzt) - den Schluessel dort "
                       "von Hand angleichen."]
    datei = seiten_zugang()
    try:
        # Anhaengen statt neu schreiben: Die Datei behaelt ihre Dateirechte.
        inhalt = datei.read_bytes()
        with datei.open("a", encoding="utf-8", newline="\n") as aus:
            if inhalt and not inhalt.endswith(b"\n"):
                aus.write("\n")
            aus.write("# Gemeinsames Geheimnis der Codes mit Plugin und Manager [S48].\n")
            aus.write(SCHLUESSEL_SEITE + "=" + wert.hex() + "\n")
    except OSError:
        return False, ["Codegeheimnis: Die Zugangsdatei der Spielerseite ist fuer den Manager "
                       "nicht schreibbar - datenbank_einrichten.ps1 (als Administrator) traegt "
                       "es dort ein."]
    return True, ["Codegeheimnis in die Zugangsdatei der Spielerseite eingetragen - die Seite "
                  "liest es beim naechsten Verknuepfversuch."]


def _an_plugin(server, wert: bytes, *, neu_erlaubt: bool = True) -> list[str]:
    basis = str(getattr(server, "base_path", "") or "").strip()
    if not basis:
        return []
    datei = Path(basis) / PLUGIN_DATEI
    if not jar_kennt_es(server):
        # Rueckweg oder gescheiterter Bau: Eine liegende Abschrift bleibt (Gutscheine des
        # S48-Jars davor haengen an ihr), aber gesendet wird SHA-256 (``fuer_server``).
        return ["Codegeheimnis fuer das Plugin noch NICHT abgelegt bzw. nicht genutzt: Das "
                "Jar unter plugins/ kennt es nicht (aelterer Stand, etwa nach einem "
                "Rueckweg). Gutscheine dieses Servers gehen als SHA-256, bis wieder ein Jar "
                "mit Codegeheimnis liegt."]
    if datei.exists():
        vorhanden = _lies(datei)
        if vorhanden is not None and gleich(vorhanden.hex(), wert.hex()):
            return []
        return ["WARNUNG Codegeheimnis: " + PLUGIN_DATEI + " weicht von der Quelle ab "
                "(nicht ersetzt - Gutscheine dieses Servers haengen daran). Der Manager "
                "schickt diesem Server Gutscheine in der Form, die sein Plugin kennt."]
    if not neu_erlaubt:
        return ["Codegeheimnis fuer das Plugin noch NICHT abgelegt: Erst muss die Spielerseite "
                "denselben Wert haben (sonst faende sie keinen Verknuepfcode). Codes dieses "
                "Servers bleiben bis dahin SHA-256."]
    try:
        _schreibe_neu(datei, wert)
    except OSError as fehler:
        return ["Codegeheimnis fuer das Plugin nicht abgelegt (" + type(fehler).__name__
                + ") - Codes dieses Servers bleiben SHA-256."]
    return ["Codegeheimnis fuer das Plugin abgelegt (" + PLUGIN_DATEI + ")."]


def vor_dem_start(server) -> list[str]:
    """Schritt des Live-Starts: Quelle sichern, Abschriften fuer Plugin und Seite. Wirft nie
    absichtlich; der Live-Start faengt trotzdem jede Ausnahme."""
    wert, zeilen = sichere(server)
    if wert is None:
        return zeilen
    # ERST die Seite, dann das Plugin: Eine erste Abschrift fuer das Plugin gibt es nur, wenn
    # die Seite denselben Wert kennt oder es keine Seite gibt (Uebergang ohne Bruch).
    seite_gleich, seite = _an_seite(wert)
    return zeilen + seite + _an_plugin(server, wert, neu_erlaubt=seite_gleich)


def stand(server) -> str:
    """Fuer den Startcheck - nur lesen, ohne Wert."""
    if lies() is None:
        return "wird vor dem naechsten Start angelegt"
    if not jar_kennt_es(server):
        return "Jar unter plugins/ kennt es nicht (aelterer Stand) - Gutscheine als SHA-256"
    eigen = fuer_server(server)
    if eigen is None:
        return "wird vor dem naechsten Start fuer das Plugin abgelegt"
    if gleich(eigen.hex(), lies().hex()):
        return "Plugin hat es (HMAC fuer Verknuepf- und Gutscheincodes)"
    return "Abschrift des Plugins weicht ab - siehe live-start.log"
