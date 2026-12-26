"""Einen Abzug der Plugin-Datenbank ziehen - und ihn wieder einspielen koennen.

WARUM ES DAS GIBT [26.11.2026]: Der Sicherungsdienst zippte Dateien aus dem
Serverordner. Die Plugin-Datenbank liegt nicht dort - sie laeuft als MariaDB-Dienst -, und
damit lagen Parzellen, Guthaben, Laeden, Freistaedte, Inseln, Straftaten, Meldungen,
Teamrollen, Mitgliedschaften und das Blockbuch in KEINER Sicherung. Ein Plattenschaden
haette alles gekostet, und zwar unwiederbringlich: Weltdateien lassen sich notfalls neu
generieren, ein Guthaben nicht.

DREI ENTSCHEIDUNGEN TRAGEN DIESES MODUL.

**Der Abzug enthaelt KEIN ``CREATE DATABASE``** - ``mysqldump`` wird ohne
``--databases`` gerufen. Das ist die wichtigste Zeile hier, und zwar aus einem
handfesten Grund: Mit jener Option traegt der Abzug den Namen seines Schemas in sich,
und ein Einspielen landet IMMER dort. Die Wiederherstellungsprobe dieses Moduls haette
damit das Betriebsschema ueberschrieben - also genau den Schaden angerichtet, gegen den
die Sicherung gebaut ist. Ohne die Option bestimmt der EINSPIELBEFEHL das Ziel, und ein
Abzug aus dem Betrieb laesst sich gefahrlos in ein Testschema legen.

**Das Kennwort steht nie auf der Kommandozeile.** Ein ``-p<kennwort>`` ist auf diesem
Rechner fuer jeden sichtbar, der die Prozessliste lesen kann - und bei einem Dienst, der
laufend sichert, steht es dort laufend. Gereicht wird es darum ueber eine
``--defaults-extra-file``, die unmittelbar danach geloescht wird. Dieselbe Haltung wie in
``freimarken_einrichtung_service``: Eine Meldung von dort nennt den Rechner und das
Schema, nie den Benutzer und nie das Kennwort.

**Eingespielt wird NICHT automatisch.** Ein Abzug dieses Schemas gehoert ALLEN Servern
gemeinsam - es gibt genau eine Plugin-Datenbank, und mehrere Server koennen sie teilen.
Ein Wiederherstellen, das sie stillschweigend ueberschreibt, nimmt dem zweiten Server
seinen Stand, waehrend der Betreiber den ersten zurueckholt. Die Wiederherstellung legt
den Abzug darum als DATEI zurueck und nennt die fertige Zeile; einspielen muss der
Betreiber. Dieselbe Haltung wie bei den Rechten der Mitgliedschaften: Der Manager NENNT,
was zu tun ist, und tut es nicht hinter dem Ruecken.
"""
from __future__ import annotations

import os
import shutil
import subprocess
import tempfile
from pathlib import Path

# Der Name, unter dem der Abzug im Sicherungsarchiv liegt.
#
# Der Ordner mit dem Unterstrich davor sagt, dass er nicht vom Spielserver kommt:
# Beim Wiederherstellen wird das Archiv in den Serverordner entpackt, und dort soll
# niemand eine .sql-Datei fuer eine Minecraft-Datei halten. Minecraft selbst sieht
# unbekannte Ordner nicht an.
ORDNER_IM_ARCHIV = "_manager"
NAME_IM_ARCHIV = ORDNER_IM_ARCHIV + "/freimarken-datenbank.sql"

# Wo nach dem Abzugwerkzeug gesucht wird, in dieser Reihenfolge.
#
# ``mariadb-dump`` zuerst: Es ist der neue Name, ``mysqldump`` die Bruecke zurueck. Beide
# koennen ueber die Umgebungsvariable ueberschrieben werden - damit braucht dieser Dienst
# keine eigene Einstellungsdatei, und ein Betreiber mit einer Anlage an ungewohnter Stelle
# ist nicht ausgeschlossen.
UMGEBUNGSVARIABLE = "MC_MANAGER_MARIADB_DUMP"
UMGEBUNGSVARIABLE_EINSPIELEN = "MC_MANAGER_MARIADB_CLIENT"
WERKZEUGNAMEN = ("mariadb-dump", "mysqldump")
WERKZEUGNAMEN_EINSPIELEN = ("mariadb", "mysql")

# Tabellen, deren ZEILEN nicht in den Abzug gehoeren - ihr Geruest aber schon.
#
# verknuepfcodes [28.11.2026]: Dort stehen die SHA-256 der Einmalcodes von /verknuepfen.
# Ein Code hat nur 2^40 Moeglichkeiten und keinen Schluessel; wer eine Sicherung liest,
# solange ein Code gilt, probiert den Hash in Minuten zurueck und meldet sich auf der
# Spielerseite als dieser Spieler an. Nach hoechstens einer Stunde sind die Zeilen
# ohnehin wertlos - es geht also nichts verloren, wenn sie fehlen.
#
# DAS GERUEST BLEIBT, und das ist der Grund fuer die Option mit "-data": Ohne die
# Tabelle fehlte sie nach einer Wiederherstellung ganz, und das Plugin legte sie NICHT
# wieder an - schema_stand fuehrt ihren Schritt dann schon als erledigt. Darum nicht die
# Option, die die ganze Tabelle auslaesst.
TABELLEN_OHNE_ZEILEN = ("verknuepfcodes",)

# Tabellen, deren ZEILEN in jeden Abzug gehoeren - ausdruecklich, weil sie dieselbe
# Gestalt haben wie die Codes oben und darum zum Weglassen einladen [29.11.2026].
#
# gutscheine: SHA-256 eines Gutscheincodes - aber ueber 80 Bit aus einem HMAC mit
# Geheimnis, nicht ueber 2^40 Moeglichkeiten. Zurueckrechnen laesst sich das nicht, und
# ein Gutschein VERFAELLT NICHT: Fehlte die Zeile nach einer Wiederherstellung, waere
# der bezahlte Code wertlos. freischaltungen: der Beleg, dass eine Bestellung schon
# freigeschaltet ist. Ohne ihn schaltete der Shop-Takt nach einer Wiederherstellung
# jede Bestellung ein zweites Mal frei. mitgliedsrechte und mitgliedsbelege [09.12.2026,
# Teil 8 P1]: die bezahlten Mitgliedsrechte und ihr Beleg - fehlten sie, waere die
# Mitgliedschaft weg, und der Shop-Takt saehe keinen Beleg mehr.
TABELLEN_MIT_ZEILEN = ("gutscheine", "freischaltungen", "mitgliedsrechte", "mitgliedsbelege")

SUCHORTE = (
    r"C:\Program Files\MariaDB*\bin",
    r"C:\Program Files\MySQL\*\bin",
    r"C:\xampp\mysql\bin",
    "/usr/bin",
    "/usr/local/bin",
    "/opt/homebrew/bin",
)


def _gefunden(namen: tuple[str, ...], variable: str) -> Path | None:
    """Das erste Werkzeug aus ``namen`` - Umgebungsvariable, PATH, dann die Suchorte."""
    eigen = (os.environ.get(variable) or "").strip().strip('"')
    if eigen:
        pfad = Path(eigen)
        # Ein gesetzter, aber falscher Pfad gibt None und keine stille PATH-Suche: Wer
        # die Variable setzt, soll den Fehler sehen und nicht ein anderes Werkzeug
        # bekommen, als er gemeint hat.
        return pfad if pfad.is_file() else None
    for name in namen:
        imPfad = shutil.which(name)
        if imPfad:
            return Path(imPfad)
    # DAS glob-MODUL und NICHT Path.glob [Fund 26.11.2026 auf dem Serverrechner]:
    #
    # Hier stand ``Path(ort).parent.glob(Path(ort).name)``, und das interpretiert nur
    # das MUSTER - nicht den Basispfad. Bei "C:/Program Files/MariaDB*/bin" ist die
    # Basis "C:/Program Files/MariaDB*", also ein Verzeichnis mit einem Stern im
    # Namen, das es nicht gibt. Gemessen:
    #
    #     Path("C:/Program Files/MariaDB*").glob("bin")  ->  []
    #     Path("C:/xampp/mysql").glob("bin")             ->  [.../bin]
    #
    # Damit waren die zwei Suchorte MIT Stern wirkungslos - und genau die treffen
    # eine per winget installierte MariaDB, die ihre Fassung in den Ordnernamen
    # schreibt. Dass es auf dem Entwicklungsrechner trotzdem lief, lag allein an
    # XAMPP: kein Stern, also kein Fehler. Der Betreiber sah auf dem Serverrechner
    # "Werkzeug: None", obwohl dort eine MariaDB als Dienst laeuft.
    #
    # glob.glob loest Sterne an JEDER Stelle des Pfades auf. Die Treffer werden
    # sortiert, damit bei zwei Fassungen nebeneinander immer dieselbe gewinnt - eine
    # Suche, die heute 11.4 und morgen 10.11 nimmt, ist keine.
    import glob as globmuster

    for ort in SUCHORTE:
        for name in namen:
            for endung in ("", ".exe"):
                try:
                    treffer = sorted(globmuster.glob(
                        ort.rstrip("/\\") + "/" + name + endung))
                except (OSError, ValueError):
                    continue
                for kandidat in treffer:
                    if Path(kandidat).is_file():
                        return Path(kandidat)
    return None


def werkzeug() -> Path | None:
    """Womit ein Abzug gezogen wird - oder ``None``."""
    return _gefunden(WERKZEUGNAMEN, UMGEBUNGSVARIABLE)


def werkzeug_einspielen() -> Path | None:
    """Womit ein Abzug eingespielt wird - oder ``None``."""
    return _gefunden(WERKZEUGNAMEN_EINSPIELEN, UMGEBUNGSVARIABLE_EINSPIELEN)


def _zugang(*, test: bool = False) -> dict[str, str] | None:
    """Rechner, Port, Schema, Benutzer und Kennwort - oder ``None``.

    ZWEI GETRENNTE QUELLEN und kein Schluessel als Parameter: ``lies_zugangsdaten``
    gibt ``url.test`` mit Absicht nicht heraus (sonst zeigte der Betrieb womoeglich
    auf die Anlage, die die Java-Proben vor jedem Lauf leeren), und
    ``lies_testadresse`` nennt im Namen, was sie liefert. Ein Zeichenkettenparameter
    dazwischen waere die Stelle, an der ein Tippfehler den Betrieb trifft.
    """
    from app.services.freimarken_einrichtung_service import (lies_testadresse,
                                                             lies_zugangsdaten,
                                                             zerlege_url)

    zugang = lies_testadresse() if test else lies_zugangsdaten()
    teile = zerlege_url(zugang.get("url", ""))
    if teile is None or not zugang.get("benutzer"):
        return None
    return {
        "rechner": teile["rechner"],
        "port": teile["port"],
        "schema": teile["schema"],
        "benutzer": zugang["benutzer"],
        "passwort": zugang.get("passwort", ""),
    }


def _kennwortdatei(benutzer: str, passwort: str) -> Path:
    """Eine Wegwerfdatei mit den Anmeldedaten - fuer ``--defaults-extra-file``.

    DAS KENNWORT GEHOERT NICHT AUF DIE KOMMANDOZEILE: Dort ist es fuer jeden sichtbar,
    der die Prozessliste lesen kann, und bei einem Dienst, der laufend sichert, steht es
    dort laufend. Die Datei entsteht im privaten Temp-Verzeichnis des Benutzers und wird
    unmittelbar nach dem Aufruf geloescht.
    """
    griff, name = tempfile.mkstemp(prefix="mcm-db-", suffix=".cnf", text=True)
    with os.fdopen(griff, "w", encoding="utf-8", newline="\n") as datei:
        datei.write("[client]\n")
        datei.write("user=" + benutzer + "\n")
        datei.write("password=" + passwort + "\n")
    return Path(name)


def _lauf(werkzeugpfad: Path, zugang: dict[str, str], weitere: list[str], *,
          hinein: Path | None = None,
          heraus: Path | None = None) -> tuple[bool, str]:
    """Ruft das Werkzeug mit der Kennwortdatei. Gibt (gelungen, Meldung OHNE Kennwort).

    ``--defaults-extra-file`` MUSS die erste Option sein - MariaDB und MySQL lesen sie
    nur dort. Steht sie hinter einer anderen, wird sie mit einer Warnung uebergangen,
    und der Aufruf fragt nach einem Kennwort, das niemand tippt: Er haengt, bis die
    Zeitgrenze greift.
    """
    datei = _kennwortdatei(zugang["benutzer"], zugang["passwort"])
    befehl = [
        str(werkzeugpfad),
        "--defaults-extra-file=" + str(datei),
        "--host=" + zugang["rechner"],
        "--port=" + zugang["port"],
        *weitere,
    ]
    try:
        with open(heraus, "wb") if heraus else _nichts() as ausgabe, \
                open(hinein, "rb") if hinein else _nichts() as eingabe:
            ergebnis = subprocess.run(
                befehl,
                stdin=eingabe if hinein else subprocess.DEVNULL,
                stdout=ausgabe if heraus else subprocess.PIPE,
                stderr=subprocess.PIPE,
                timeout=900)
    except (OSError, subprocess.SubprocessError) as fehler:
        return False, (type(fehler).__name__
                       + " beim Aufruf des Datenbankwerkzeugs - der Grund steht im"
                       + " Protokoll des Managers")
    finally:
        # AUCH BEI EINEM WURF: Eine liegengebliebene Kennwortdatei ist genau das, was
        # dieser Umweg vermeiden soll.
        try:
            datei.unlink()
        except OSError:
            pass

    if ergebnis.returncode == 0:
        return True, ""
    # Die Fehlerausgabe KANN den Benutzernamen nennen (nie das Kennwort - das stand in
    # der Datei). Durchgegeben wird sie trotzdem: Ohne sie raet der Betreiber, und ein
    # "es ging nicht" ist bei einer Sicherung die unbrauchbarste aller Meldungen.
    text = (ergebnis.stderr or b"").decode("utf-8", errors="replace").strip()
    # rpartition: Gesucht ist DIE LETZTE ZEILE, und das sagt rpartition direkt -
    # der Umweg ueber eine ganze Liste von Zeilen braucht es hier nicht.
    #
    # Nebenbei faellt diese Funktion damit nicht mehr in
    # test_kein_neuer_eigener_properties_zerleger: Jene Tafel sucht Funktionen, die
    # Zeilen SELBST trennen und ein "=" mitbringen, und beides traf hier zufaellig
    # zusammen (die Fehlerausgabe und die Kommandozeilen-Optionen). Geschaerft wurde
    # nicht die fremde Tafel, sondern diese Zeile.
    #
    # UND DIESER KOMMENTAR NENNT DIE ALTE FORM NICHT MEHR: Die Tafel sucht mit einer
    # TEXTSUCHE im Quelltext, und Kommentare nimmt sie nicht aus - der erste Entwurf
    # dieser Zeilen schrieb das alte Verfahren hin und wurde darum selbst getroffen.
    # Dasselbe war am 26.11.2026 schon einem Javadoc passiert, das die Abwesenheit
    # einer mysqldump-Option begruendete.
    letzte = text.rpartition(chr(10))[2].strip() or text
    return False, (letzte[:300] if text
                   else "Abbruch mit Code " + str(ergebnis.returncode))


class _nichts:
    """Ein Kontextwaechter, der nichts tut - damit der ``with``-Satz einheitlich bleibt."""

    def __enter__(self):
        return None

    def __exit__(self, *_):
        return False


def schreibe_abzug(ziel: Path) -> tuple[bool, str]:
    """Zieht einen Abzug des BETRIEBSSCHEMAS nach ``ziel``.

    Gibt ``(gelungen, Meldung)``. Eine Meldung kommt in BEIDEN Faellen: Beim Erfolg
    nennt sie die Groesse, beim Misserfolg den Grund - ein Betreiber, der "Sicherung
    fertig" liest, soll wissen, ob die Datenbank dabei war.

    OHNE ``--databases``, und das ist die tragende Zeile dieses Moduls - siehe den Kopf.
    Dazu:
      * ``--single-transaction`` gibt einen in sich stimmigen Abzug, ohne die Tabellen zu
        sperren. Der Spielserver laeuft waehrend der Sicherung weiter, und ein Abzug mit
        halb gebuchtem Geld waere schlimmer als keiner.
      * ``--add-drop-table`` macht den Abzug in ein NICHT leeres Schema einspielbar.
        Ohne ihn scheitert das Einspielen an der ersten vorhandenen Tabelle - also genau
        dann, wenn man es braucht.
      * KEINE ``--routines``/``--events``: Dieses Schema hat keine (``Datenbank.SCHRITTE``
        legt nur Tabellen und Spalten an), und der Plugin-Benutzer hat die Rechte dafuer
        womoeglich nicht - ein Abzug, der an einer fehlenden Berechtigung scheitert,
        waere ein Fehlschlag ohne Gegenstand.
    """
    zugang = _zugang()
    if zugang is None:
        return False, ("Keine Plugin-Datenbank eingerichtet (keine lesbare Adresse in"
                       " datenbank.properties) - es gibt nichts zu sichern.")
    pfad = werkzeug()
    if pfad is None:
        return False, ("Kein mariadb-dump oder mysqldump gefunden. Gesucht wurde in"
                       " PATH und in " + ", ".join(SUCHORTE) + ". Wo es liegt, sagt die"
                       " Umgebungsvariable " + UMGEBUNGSVARIABLE + ".")
    ziel.parent.mkdir(parents=True, exist_ok=True)
    # Die Zeilen von TABELLEN_OHNE_ZEILEN bleiben draussen, das Geruest kommt mit -
    # Grund siehe dort. Gemessen am 28.11.2026 mit mysqldump aus MariaDB 10.4.32:
    #
    #   * Die Option wirkt NUR, wenn das GANZE Schema gezogen wird. Mit Tabellennamen
    #     hinter dem Schema ueberging das Werkzeug sie stumm, und die Zeilen standen
    #     wieder drin. Darum endet die Liste auf dem Schema und nennt keine Tabelle.
    #   * Fehlt die Tabelle (ein Schema vor ihrem Schritt), laeuft der Abzug ohne
    #     Klage durch.
    #   * Der mysqldump von Oracle-MySQL kennt die Option laut Herstellerdoku nicht
    #     (nicht gemessen); ein unbekannter Schalter bricht den Aufruf ab. Die Meldung
    #     reicht _lauf durch, die Dateisicherung gelingt trotzdem; Abhilfe ist ein
    #     mariadb-dump ueber UMGEBUNGSVARIABLE. Ein stiller Rueckfall auf einen Abzug
    #     MIT den Codes waere genau die Luecke.
    ohne_zeilen = ["--ignore-table-data=" + zugang["schema"] + "." + tabelle
                   for tabelle in TABELLEN_OHNE_ZEILEN]
    gelungen, meldung = _lauf(pfad, zugang, [
        "--single-transaction",
        "--quick",
        "--add-drop-table",
        "--default-character-set=utf8mb4",
        *ohne_zeilen,
        zugang["schema"],
    ], heraus=ziel)
    if not gelungen:
        # Eine halbe Datei ist schlimmer als keine: Sie sieht wie eine Sicherung aus.
        try:
            ziel.unlink()
        except OSError:
            pass
        return False, "Abzug der Plugin-Datenbank fehlgeschlagen: " + meldung
    groesse = ziel.stat().st_size if ziel.is_file() else 0
    if groesse <= 0:
        try:
            ziel.unlink()
        except OSError:
            pass
        return False, ("Der Abzug der Plugin-Datenbank blieb leer - das Werkzeug hat"
                       " nichts geschrieben.")
    return True, ("Plugin-Datenbank gesichert: Schema " + zugang["schema"] + " von "
                  + zugang["rechner"] + ", " + str(groesse) + " Bytes.")


def einspielbefehl(pfad_im_serverordner: str) -> str:
    """Die fertige Zeile, die diesen Abzug einspielt - zum Kopieren.

    Der BENUTZER steht darin, das Kennwort nicht: Es wird abgefragt (``-p`` ohne Wert).
    Eine Zeile mit Kennwort waere eine, die in der Zwischenablage und in der
    Befehlsgeschichte landet.
    """
    zugang = _zugang()
    if zugang is None:
        return ""
    werkzeugname = (werkzeug_einspielen() or Path("mariadb")).name
    return (werkzeugname + " --host=" + zugang["rechner"] + " --port=" + zugang["port"]
            + " -u " + zugang["benutzer"] + " -p " + zugang["schema"]
            + ' < "' + pfad_im_serverordner + '"')


# ------------------------------------------------ das Schema der Spielerseite [40a-1]
#
# WARUM ES DAS GIBT [11.12.2026]: Im Schema der Spielerseite liegen die Bestellungen und
# die Vertragserklaerungen (Widerruf, Kuendigung) - beides mit Aufbewahrungspflicht. Bis
# heute lag es in KEINER Sicherung; gesichert wurde nur das Schema des Plugins.
#
# GEZOGEN MIT DEM KONTO DES MANAGERS (``spielerseite_manager``), und das ist eine
# Entscheidung: Es liest genau die Tabellen, die zaehlen (TABELLEN_LESEN in
# spielerseite_db_service - Bestellungen, Erklaerungen, Bestellstand, Sortiment,
# Einstellungen, Mitgliederspiegel, Impressum). Die drei anderen fehlen MIT ABSICHT:
# ``sitzungen`` und ``eingeloeste_codes`` tragen Hashes von Anmeldungen (derselbe Grund
# wie bei den verknuepfcodes oben), und ``schema_stand`` fuehrt die Seite selbst - sie
# legt ihre Tabellen bei jedem Start an. Von den Konten kommt nur ``webkonten`` mit
# (Mailadresse, Spieler): Kennwoerter, Sitzungen und Geraete liest der Manager nicht. Nach
# einer Wiederherstellung setzt jeder ueber "Passwort vergessen" ein neues. Eine Wiederherstellung laeuft darum so: erst
# die Seite (oder datenbank_einrichten.ps1) die Tabellen anlegen lassen, dann diesen
# Abzug einspielen.
#
# DIE TABELLEN STEHEN AUSDRUECKLICH HINTER DEM SCHEMA: Ohne Liste versuchte das
# Werkzeug alle zehn, und an der ersten ohne Leserecht bricht es ab.
#
# EINGESPIELT WIRD MIT ROOT: Der Abzug traegt ``DROP TABLE``, und keines der beiden
# Konten der Seite darf DROP.
#
# NICHT IM ARCHIV DER SICHERUNG [Pruefer 40]: Die Zip laedt, wer Dateirecht auf den
# Server hat; Kundendaten sieht im Manager erst ein Admin. Der Abzug liegt darum NEBEN
# der Zip (``backup_service.seitenabzug_pfad``), ohne Web-Download.


NICHT_IM_ABZUG = frozenset({"mail_auftraege", "mail_stand", "zahlwuensche", "zahlungen"})


def tabellen_spielerseite() -> tuple[str, ...]:
    """Die Tabellen des Abzugs - die Liste, die der Manager lesen darf, ohne die Mails, die
    gerade hinausgehen: Darin stehen Codes im Klartext, und sie gelten nur Minuten."""
    from app.services.spielerseite_db_service import TABELLEN_LESEN

    return tuple(sorted(TABELLEN_LESEN - NICHT_IM_ABZUG))


def _zugang_spielerseite() -> dict[str, str] | None:
    """Der Zugang des Managers zum Schema der Seite - oder ``None`` ohne Zugangsdatei.

    Wirft ``SpielerseiteDbFehler``, wenn die Datei da, aber unbrauchbar ist: Das ist
    ein Befund, kein "nicht eingerichtet".
    """
    from app.services import spielerseite_db_service as sdb

    if not sdb.pfad_zugang().is_file():
        return None
    zugang = sdb.lies_zugang()
    return {"rechner": zugang.host, "port": str(zugang.port), "schema": zugang.schema,
            "benutzer": zugang.benutzer, "passwort": zugang.passwort}


def schreibe_abzug_spielerseite(ziel: Path) -> tuple[bool | None, str | None]:
    """Zieht einen Abzug des Schemas der Spielerseite nach ``ziel`` [40a-1].

    ``(None, None)``: keine Spielerseite eingerichtet - die Frage stellt sich nicht, und
    die Sicherung bekommt keinen Satz dazu. Sonst ``(gelungen, Satz)`` wie
    ``schreibe_abzug``: Ein Fehlschlag laesst die Sicherung gelingen und steht im
    Hinweis.

    Dieselben Optionen wie beim Plugin-Schema (``--single-transaction``,
    ``--add-drop-table``, kein Schalter fuer ganze Datenbanken) - nur stehen hier die
    Tabellen hinter dem Schema, siehe oben.
    """
    from app.services.spielerseite_db_service import SpielerseiteDbFehler

    try:
        zugang = _zugang_spielerseite()
    except SpielerseiteDbFehler as fehler:
        return False, "Abzug der Spielerseite nicht möglich: " + str(fehler)
    if zugang is None:
        return None, None
    pfad = werkzeug()
    if pfad is None:
        return False, ("Spielerseite nicht gesichert: kein mariadb-dump oder mysqldump"
                       " gefunden (Umgebungsvariable " + UMGEBUNGSVARIABLE + ").")
    ziel.parent.mkdir(parents=True, exist_ok=True)
    gelungen, meldung = _lauf(pfad, zugang, [
        "--single-transaction",
        "--quick",
        "--add-drop-table",
        "--default-character-set=utf8mb4",
        zugang["schema"],
        *tabellen_spielerseite(),
    ], heraus=ziel)
    if not gelungen:
        try:
            ziel.unlink()
        except OSError:
            pass
        return False, "Abzug der Spielerseite fehlgeschlagen: " + meldung
    groesse = ziel.stat().st_size if ziel.is_file() else 0
    if groesse <= 0:
        try:
            ziel.unlink()
        except OSError:
            pass
        return False, "Der Abzug der Spielerseite blieb leer."
    return True, ("Spielerseite gesichert: Schema " + zugang["schema"] + ", "
                  + str(len(tabellen_spielerseite())) + " Tabellen, " + str(groesse)
                  + " Bytes.")


def einspielbefehl_spielerseite(pfad_im_serverordner: str) -> str:
    """Die Zeile, die den Abzug der Seite einspielt - als ROOT, ohne Kennwort [40a-1]."""
    try:
        zugang = _zugang_spielerseite()
    except Exception:  # noqa: BLE001 - eine Zeile zum Kopieren darf nichts kippen
        zugang = None
    if zugang is None:
        return ""
    werkzeugname = (werkzeug_einspielen() or Path("mariadb")).name
    return (werkzeugname + " --host=" + zugang["rechner"] + " --port=" + zugang["port"]
            + " -u root -p " + zugang["schema"] + ' < "' + pfad_im_serverordner + '"')


def spiele_ein_ins_testschema(quelle: Path) -> tuple[bool, str]:
    """Spielt einen Abzug in das TESTSCHEMA ein - und kann nichts anderes.

    DIESE FUNKTION KANN DEN BETRIEB NICHT UEBERSCHREIBEN, und das ist ihr ganzer Zweck:
    Das Ziel kommt aus ``url.test`` und aus keinem Parameter. Eine allgemeine
    Einspielfunktion waere ein Weg, mit einem falschen Argument die Spielerdaten aller
    Server zu loeschen - und sie wuerde genau einmal falsch aufgerufen.

    Gebraucht wird sie fuer den Nachweis, auf den es bei einer Sicherung ankommt: dass
    der Abzug sich EINSPIELEN laesst. Ein Abzug, der nicht zurueckkommt, ist keine
    Sicherung, sondern eine Datei.

    Der zweite Riegel sitzt am NAMEN: Endet das Schema aus ``url.test`` nicht auf
    ``_test``, wird abgesagt. Dieselbe Regel wie in den Java-Proben, und aus demselben
    Grund - wer dort versehentlich die Betriebsadresse eintraegt, verliert sonst alles.
    """
    if not quelle.is_file():
        return False, "Den Abzug gibt es nicht: " + str(quelle)
    zugang = _zugang(test=True)
    if zugang is None:
        return False, ("Keine Testadresse in datenbank.properties (url.test) - ohne sie"
                       " gibt es kein Schema, in das gefahrlos eingespielt werden"
                       " kann.")
    if not zugang["schema"].endswith("_test"):
        return False, ("Das Schema aus url.test heisst \"" + zugang["schema"]
                       + "\" und nicht auf _test - abgesagt. Diese Funktion spielt nur"
                       " in ein Testschema ein, und der Name ist der Riegel dafür.")
    pfad = werkzeug_einspielen()
    if pfad is None:
        return False, ("Kein mariadb oder mysql gefunden. Wo es liegt, sagt die"
                       " Umgebungsvariable " + UMGEBUNGSVARIABLE_EINSPIELEN + ".")
    gelungen, meldung = _lauf(pfad, zugang, [zugang["schema"]], hinein=quelle)
    if not gelungen:
        return False, "Einspielen ins Testschema fehlgeschlagen: " + meldung
    return True, "In " + zugang["schema"] + " eingespielt."


def zaehle_im_testschema(tabelle: str) -> int | None:
    """Wie viele Zeilen diese Tabelle im TESTSCHEMA hat - oder ``None``.

    Nur fuer den Nachweis, dass ein eingespielter Abzug wirklich Zeilen zurueckbringt.
    Dieselben zwei Riegel wie beim Einspielen, und der Tabellenname wird gegen eine
    Weissliste von Zeichen geprueft: Er kommt aus dem Programm und nicht von aussen,
    aber eine Zeichenkette, die in ein SQL wandert, wird in diesem Haus geprueft.
    """
    if not tabelle or not all(z.isalnum() or z == "_" for z in tabelle):
        return None
    zugang = _zugang(test=True)
    if zugang is None or not zugang["schema"].endswith("_test"):
        return None
    pfad = werkzeug_einspielen()
    if pfad is None:
        return None
    datei = _kennwortdatei(zugang["benutzer"], zugang["passwort"])
    try:
        ergebnis = subprocess.run(
            [str(pfad), "--defaults-extra-file=" + str(datei),
             "--host=" + zugang["rechner"], "--port=" + zugang["port"],
             "--batch", "--skip-column-names", "--execute",
             "SELECT COUNT(*) FROM `" + tabelle + "`", zugang["schema"]],
            stdin=subprocess.DEVNULL, capture_output=True, timeout=120)
    except (OSError, subprocess.SubprocessError):
        return None
    finally:
        try:
            datei.unlink()
        except OSError:
            pass
    if ergebnis.returncode != 0:
        return None
    text = (ergebnis.stdout or b"").decode("utf-8", errors="replace").strip()
    try:
        return int(text)
    except ValueError:
        return None
