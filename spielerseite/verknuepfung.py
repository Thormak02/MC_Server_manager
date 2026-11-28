"""Der Verknüpfungscode - Normalisieren, Hash, Einlösen.

GEMEINSAME FESTLEGUNG MIT DEM PLUGIN (beide Seiten setzen sie gleich um):
- Alphabet aus 32 Zeichen ohne 0, O, 1 und I: ``23456789ABCDEFGHJKLMNPQRSTUVWXYZ``.
- Ein Code hat 8 Zeichen, gezeigt als ``XXXX-XXXX``.
- In ``verknuepfcodes`` steht nie der Klartext, sondern ``code_hash``: SHA-256 über die 8
  Zeichen in Großbuchstaben OHNE Strich, als ASCII, hexadezimal in Kleinbuchstaben.
  Festes Beispiel: ``ABCD-2345`` ergibt sha256("ABCD2345").

EINLÖSEN (POST /verknuepfen)
1. Normalisieren: Zwischenraum und Striche heraus, Großbuchstaben. Sind es danach nicht
   genau 8 Zeichen aus dem Alphabet, ist die Eingabe ungültig - ohne Datenbankabfrage.
2. Bremse fragen (``bremse.py``).
3. Im Spielschema: gibt es den Hash, und gilt er noch (``gilt_bis > :jetzt``)?
4. Den Hash in ``eingeloeste_codes`` eintragen. Der Primärschlüssel verhindert die zweite
   Einlösung - ein Duplikat heißt: schon benutzt.
5. Erst dann entsteht die Sitzung.

Abgelaufen, unbekannt und schon benutzt bekommen DENSELBEN Satz: Er verrät nicht, ob es
einen Code je gab.
"""
from __future__ import annotations

import hashlib
import re
from dataclasses import dataclass
from datetime import timedelta
from enum import Enum

from spielerseite.bremse import Bremse, Sperre
from spielerseite.datenbank import Doppelt, Quelle
from spielerseite.uhr import Uhr, fuer_datenbank

ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"
LAENGE = 8

# Zwischenraum jeder Art und die Striche, die beim Abtippen oder Einfügen vorkommen.
_WEG = re.compile("[" + re.escape("-" + chr(0x2010) + chr(0x2011) + chr(0x2012)
                                  + chr(0x2013) + chr(0x2014)) + r"\s]+")
_ERLAUBT = frozenset(ALPHABET)
MUSTER_KENNUNG = re.compile(
    r"^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

# Eine Eingabe, die länger ist, ist nie ein Code - und wird gar nicht erst bearbeitet.
HOECHSTE_EINGABE = 64

SQL_CODE_PRUEFEN = ("SELECT spieler FROM verknuepfcodes "
                    "WHERE code_hash = :h AND gilt_bis > :jetzt")

EIGEN_CODE_EINTRAGEN = ("INSERT INTO eingeloeste_codes (code_hash, spieler, eingeloest_am) "
                        "VALUES (:h, :spieler, :jetzt)")
EIGEN_CODES_AUFRAEUMEN = "DELETE FROM eingeloeste_codes WHERE eingeloest_am < :grenze"

SATZ_FORMAT = ("Ein Code hat acht Zeichen wie ABCD-2345 (ohne 0, O, 1 und I) – tippe ihn "
               "so ab, wie das Spiel ihn zeigt.")
SATZ_UNGUELTIG = ("Der Code ist abgelaufen oder falsch – hol dir im Spiel mit /verknuepfen "
                  "einen neuen.")


def satz_gesperrt(sperre: Sperre, minuten: int) -> str:
    if sperre is Sperre.GESAMT:
        return ("Gerade gehen zu viele falsche Codes ein – versuch es in " + str(minuten)
                + " Minuten noch einmal.")
    return ("Zu viele falsche Codes von deinem Anschluss – warte " + str(minuten)
            + " Minuten und hol dir dann im Spiel mit /verknuepfen einen neuen.")


def normalisiere(eingabe: str | None) -> str | None:
    """Die 8 Zeichen eines Codes - oder None, wenn die Eingabe keiner ist."""
    if eingabe is None or len(eingabe) > HOECHSTE_EINGABE:
        return None
    code = _WEG.sub("", eingabe).upper()
    if len(code) != LAENGE or any(zeichen not in _ERLAUBT for zeichen in code):
        return None
    return code


def code_hash(eingabe: str) -> str:
    """Der SHA-256 eines Codes, so wie das Plugin ihn ablegt."""
    code = normalisiere(eingabe)
    if code is None:
        raise ValueError("kein gültiger Code")
    return hashlib.sha256(code.encode("ascii")).hexdigest()


class Ausgang(Enum):
    VERKNUEPFT = "verknuepft"
    FORMAT = "format"
    UNGUELTIG = "ungueltig"
    GESPERRT = "gesperrt"


@dataclass(frozen=True)
class Ergebnis:
    ausgang: Ausgang
    spieler: str | None = None
    satz: str = ""


def loese_ein(eingabe: str | None, adresse: str, *, quelle: Quelle, bremse: Bremse,
              uhr: Uhr, aufbewahren_tage: int) -> Ergebnis:
    """Löst einen Code ein. Datenbankfehler gehen als DatenFehler an den Aufrufer."""
    code = normalisiere(eingabe)
    if code is None:
        return Ergebnis(Ausgang.FORMAT, satz=SATZ_FORMAT)

    sperre = bremse.sperre(adresse)
    if sperre is not None:
        minuten = max(1, int(round(bremse.fenster / 60)))
        return Ergebnis(Ausgang.GESPERRT, satz=satz_gesperrt(sperre, minuten))

    h = hashlib.sha256(code.encode("ascii")).hexdigest()
    jetzt = fuer_datenbank(uhr())
    zeilen = quelle.frage(SQL_CODE_PRUEFEN, {"h": h, "jetzt": jetzt}, grenze=1)
    spieler = str(zeilen[0].get("spieler") or "") if zeilen else ""
    if not MUSTER_KENNUNG.match(spieler):
        bremse.merke_fehlschlag(adresse)
        return Ergebnis(Ausgang.UNGUELTIG, satz=SATZ_UNGUELTIG)

    try:
        quelle.schreibe_eigen(EIGEN_CODE_EINTRAGEN, {"h": h, "spieler": spieler, "jetzt": jetzt})
    except Doppelt:
        bremse.merke_fehlschlag(adresse)
        return Ergebnis(Ausgang.UNGUELTIG, satz=SATZ_UNGUELTIG)

    # Aufräumen bei Gelegenheit: Ein Hash, der älter ist als jede Code-Frist, schützt
    # nichts mehr.
    quelle.schreibe_eigen(EIGEN_CODES_AUFRAEUMEN,
                          {"grenze": jetzt - timedelta(days=aufbewahren_tage)})
    return Ergebnis(Ausgang.VERKNUEPFT, spieler=spieler)
