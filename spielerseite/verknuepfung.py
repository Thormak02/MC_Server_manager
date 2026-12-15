"""Der Verknüpfungscode - Normalisieren, Hash, Einlösen.

GEMEINSAME FESTLEGUNG MIT DEM PLUGIN (beide Seiten setzen sie gleich um):
- Alphabet aus 32 Zeichen ohne 0, O, 1 und I: ``23456789ABCDEFGHJKLMNPQRSTUVWXYZ``.
- Ein Code hat 8 Zeichen, gezeigt als ``XXXX-XXXX``.
- In ``verknuepfcodes`` steht nie der Klartext, sondern ``code_hash``: SHA-256 über die 8
  Zeichen in Großbuchstaben OHNE Strich, als ASCII, hexadezimal in Kleinbuchstaben.
  Festes Beispiel: ``ABCD-2345`` ergibt sha256("ABCD2345").
  [S48] Mit dem gemeinsamen Geheimnis (``code.geheimnis``) legt das Plugin HMAC-SHA256 ab;
  die Seite fragt erst nach dieser Form, dann nach SHA-256 (``frageformen``).

EINLÖSEN (POST /verknuepfen)
1. Normalisieren: Zwischenraum und Striche heraus, Großbuchstaben. Sind es danach nicht
   genau 8 Zeichen aus dem Alphabet, ist die Eingabe ungültig - ohne Datenbankabfrage.
2. Bremse fragen und den Versuch dabei vormerken (``bremse.versuch``); am Ende
   ``bremse.fertig`` - nur ein Fehlschlag zählt, ein Datenbankfehler nicht.
3. Im Spielschema: gibt es den Hash, und gilt er noch (``gilt_bis > :jetzt``)?
4. Den Hash in ``eingeloeste_codes`` eintragen. Der Primärschlüssel verhindert die zweite
   Einlösung - ein Duplikat heißt: schon benutzt.
5. Erst dann entsteht die Sitzung (``seiten/konto.py``). Scheitert sie, nimmt
   ``nimm_zurueck`` den Eintrag wieder heraus: Der Code bleibt einlösbar, und ein
   Fehlversuch war es nicht.

Nach dem festgeschriebenen Eintrag geschieht hier nichts mehr, was scheitern und den Code
damit verbrennen kann. Alte Hashes räumt der Takt weg (``raeume_codes_auf``, gerufen aus
``aufraeumen.py``), nicht das Einlösen.

Abgelaufen, unbekannt und schon benutzt bekommen DENSELBEN Satz: Er verrät nicht, ob es
einen Code je gab.
"""
from __future__ import annotations

import hashlib
import hmac
import math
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
# Strikt kleiner: Ein Hash genau an der Frist bleibt noch.
EIGEN_CODES_AUFRAEUMEN = "DELETE FROM eingeloeste_codes WHERE eingeloest_am < :grenze"
EIGEN_CODE_ZURUECKNEHMEN = "DELETE FROM eingeloeste_codes WHERE code_hash = :h"
# Der Umstieg [M44]: Eine Einloesung aus der Zeit vor dem Geheimnis steht als SHA-256 da.
# Beim naechsten Versuch mit demselben Code wird sie auf die HMAC-Form umgeschrieben -
# danach scheitert das INSERT am Primaerschluessel wie immer. Ohne diesen Schritt waere
# ein vor dem Umstieg eingeloester Code ein zweites Mal einloesbar.
EIGEN_CODE_UMSCHREIBEN = "UPDATE eingeloeste_codes SET code_hash = :neu WHERE code_hash = :alt"

SATZ_FORMAT = ("Ein Code hat acht Zeichen wie ABCD-2345 (ohne 0, O, 1 und I) – tippe ihn "
               "so ab, wie das Spiel ihn zeigt.")
SATZ_UNGUELTIG = ("Der Code ist abgelaufen oder falsch – hol dir im Spiel mit /verknuepfen "
                  "einen neuen.")


def wartezeit_minuten(fenster_sekunden: float) -> int:
    """Die Wartezeit fuer den Satz: AUFGERUNDET, mindestens 1.

    Gerundet nach Python-Art naennte der Satz bei 150 Sekunden "2 Minuten" - wer dann
    wieder versucht, steht noch in der Sperre.
    """
    return max(1, math.ceil(fenster_sekunden / 60))


def satz_gesperrt(sperre: Sperre, minuten: int) -> str:
    dauer = str(minuten) + (" Minute" if minuten == 1 else " Minuten")
    if sperre is Sperre.GESAMT:
        return ("Gerade gehen zu viele falsche Codes ein – versuch es in " + dauer
                + " noch einmal.")
    return ("Zu viele falsche Codes von deinem Anschluss – warte " + dauer
            + " und hol dir dann im Spiel mit /verknuepfen einen neuen.")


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


def ablage_hash(code: str, geheimnis: bytes | None) -> str:
    """Wie die SEITE einen eingeloesten Code in ``eingeloeste_codes`` ablegt [M44].

    Mit Geheimnis HMAC-SHA256 (dieselbe Technik wie ``shop.nummernzeichen``): Wer eine
    Sicherung des eigenen Schemas hat, kann die 2^40 Codes dann nicht durchprobieren. Ohne
    Geheimnis SHA-256 wie bisher. Beide Formen sind 64 Hexziffern - kein Schemaschritt.
    Fuer die Frage an ``verknuepfcodes`` (schreibt das PLUGIN) siehe ``frageformen``."""
    if not geheimnis:
        return hashlib.sha256(code.encode("ascii")).hexdigest()
    return hmac.new(geheimnis, code.encode("ascii"), hashlib.sha256).hexdigest()


def frageformen(code: str, geteilt: bytes | None) -> list[str]:
    """Nach welchen Hashes ``verknuepfcodes`` gefragt wird [S48]: mit dem gemeinsamen
    Geheimnis erst HMAC-SHA256 (so legt das Plugin seit S48 ab), dann SHA-256 - ein Code,
    den das Plugin vor dem Geheimnis ausgestellt hat (Frist etwa 10 Minuten), oder ein
    Plugin ohne Geheimnis. Ohne gemeinsames Geheimnis nur SHA-256."""
    formen = [hashlib.sha256(code.encode("ascii")).hexdigest()]
    if geteilt:
        formen.insert(0, hmac.new(geteilt, code.encode("ascii"), hashlib.sha256).hexdigest())
    return formen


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
    # Nur bei VERKNUEPFT: der Hash, der jetzt in eingeloeste_codes steht (für nimm_zurueck).
    code_hash: str = ""


def loese_ein(eingabe: str | None, adresse: str, *, quelle: Quelle, bremse: Bremse,
              uhr: Uhr, geheimnis: bytes | None = None, geteilt: bytes | None = None,
              frueher: tuple[bytes, ...] = ()) -> Ergebnis:
    """Löst einen Code ein. Datenbankfehler gehen als DatenFehler an den Aufrufer.

    ``geheimnis``: Ablage in ``eingeloeste_codes``. ``geteilt``: das gemeinsame Geheimnis
    mit dem Plugin, fuer die Frage an ``verknuepfcodes`` [S48]. ``frueher``: fruehere
    Ablage-Geheimnisse, deren Zeilen umgeschrieben werden (Kennwort-Ableitung)."""
    code = normalisiere(eingabe)
    if code is None:
        return Ergebnis(Ausgang.FORMAT, satz=SATZ_FORMAT)

    sperre = bremse.versuch(adresse)
    if sperre is not None:
        minuten = wartezeit_minuten(bremse.fenster)
        return Ergebnis(Ausgang.GESPERRT, satz=satz_gesperrt(sperre, minuten))

    fehlschlag = False
    try:
        h = hashlib.sha256(code.encode("ascii")).hexdigest()
        jetzt = fuer_datenbank(uhr())
        spieler = ""
        for form in frageformen(code, geteilt):
            zeilen = quelle.frage(SQL_CODE_PRUEFEN, {"h": form, "jetzt": jetzt}, grenze=1)
            spieler = str(zeilen[0].get("spieler") or "") if zeilen else ""
            if spieler:
                break
        if not MUSTER_KENNUNG.match(spieler):
            fehlschlag = True
            return Ergebnis(Ausgang.UNGUELTIG, satz=SATZ_UNGUELTIG)

        abgelegt = ablage_hash(code, geheimnis)
        alte = [h] + [ablage_hash(code, k) for k in frueher if k]
        try:
            for alt in dict.fromkeys(alte):
                if alt != abgelegt:
                    quelle.schreibe_eigen(EIGEN_CODE_UMSCHREIBEN, {"alt": alt, "neu": abgelegt})
            quelle.schreibe_eigen(EIGEN_CODE_EINTRAGEN,
                                  {"h": abgelegt, "spieler": spieler, "jetzt": jetzt})
        except Doppelt:
            fehlschlag = True
            return Ergebnis(Ausgang.UNGUELTIG, satz=SATZ_UNGUELTIG)
        return Ergebnis(Ausgang.VERKNUEPFT, spieler=spieler, code_hash=abgelegt)
    finally:
        # Genau einmal je durchgelassenem Versuch - auch wenn die Datenbank wirft.
        bremse.fertig(adresse, fehlschlag)


def nimm_zurueck(quelle: Quelle, ergebnis: Ergebnis) -> None:
    """Nimmt eine Einlösung zurück, nach der die Sitzung nicht entstand - der Code bleibt
    dann einlösbar. Nur mit ``code_hash``, und den setzt ``loese_ein`` allein bei
    VERKNUEPFT: Bei jedem anderen Ausgang gehört ein vorhandener Eintrag einem ANDEREN
    Einlöser. Datenbankfehler gehen an den Aufrufer."""
    if not ergebnis.code_hash:
        raise ValueError("Zurückgenommen wird nur eine eigene Einlösung")
    quelle.schreibe_eigen(EIGEN_CODE_ZURUECKNEHMEN, {"h": ergebnis.code_hash})


def raeume_codes_auf(quelle: Quelle, uhr: Uhr, aufbewahren_tage: int) -> int:
    """Löscht die Hashes, die länger als ``aufbewahren_tage`` eingelöst sind: Älter als
    jede Code-Frist, schützen sie nichts mehr. Ruft der Takt (``aufraeumen.py``) - der
    einzige Weg dieser Frist. Datenbankfehler gehen an den Aufrufer."""
    grenze = fuer_datenbank(uhr()) - timedelta(days=aufbewahren_tage)
    return quelle.schreibe_eigen(EIGEN_CODES_AUFRAEUMEN, {"grenze": grenze})
