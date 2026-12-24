"""Die Sitzung eines angemeldeten Kontos.

- Im Cookie ``fm_sitzung`` steht ein zufälliges Token (``secrets.token_urlsafe(32)``),
  ``HttpOnly``, ``Secure`` (abschaltbar nur über ``FMS_COOKIE_SICHER`` für Proben),
  ``SameSite=Lax``, ``Path=/``.
- In der Tabelle ``konto_sitzungen`` steht NUR der SHA-256 des Tokens. Wer die Tabelle liest,
  kann sich damit nicht anmelden.
- Eine Sitzung endet nach LEERLAUF (``zuletzt_am`` länger her als die Einstellung) und
  nach einer festen HÖCHSTDAUER (``angelegt_am``). Genau an der Grenze gilt sie noch, eine
  Millisekunde danach nicht mehr. Gerechnet wird in Python mit der Uhr-Naht, nicht im SQL.
- Verfallene Zeilen löscht ``raeume_auf`` - gerufen vom Takt in ``aufraeumen.py``, gleich
  nach dem Start und dann alle ``EIGEN_TAKT_SEKUNDEN``. Das ist der einzige Weg dieser
  Fristen; das Anlegen einer Sitzung räumt nichts weg (nach dem Einlösen eines Codes darf
  nichts mehr scheitern, was nicht nötig ist). ``pruefe`` löscht zusätzlich die eine
  verfallene Zeile, deren Cookie gerade hereinkommt.
- ``/abmelden`` löscht Zeile und Cookie. Wer ein Gerät abmeldet, beendet auch seine Sitzungen
  (``konten.melde_geraet_ab``).
- Mailadresse und Spieler stehen NICHT in der Sitzung, sondern werden bei jeder Prüfung aus
  ``webkonten`` gelesen: Löst jemand die Verknüpfung oder löscht das Konto, gilt es sofort.
- Eine Sitzung gilt nur, solange ihr GERÄT besteht. Eine Anmeldung, die gerade lief, als der
  Inhaber alle Geräte abmeldete oder das Passwort zurücksetzte, ist damit sofort wertlos.
- Die frühere Tabelle ``sitzungen`` (Anmeldung nur mit dem Code aus dem Spiel) gilt nicht
  mehr; der Takt leert sie.
"""
from __future__ import annotations

import hashlib
import re
import secrets
from dataclasses import dataclass
from datetime import datetime, timedelta

from starlette.responses import Response

from spielerseite.datenbank import Quelle
from spielerseite.einstellungen import Einstellungen
from spielerseite.uhr import Uhr, fuer_datenbank

COOKIE = "fm_sitzung"

# token_urlsafe(32) ergibt 43 Zeichen. Was anders aussieht, ist kein Token von hier und
# erreicht die Datenbank nicht.
MUSTER_TOKEN = re.compile(r"^[A-Za-z0-9_-]{43}$")

EIGEN_SITZUNG_ANLEGEN = ("INSERT INTO konto_sitzungen (token_hash, konto, geraet, angelegt_am, "
                         "zuletzt_am) VALUES (:h, :konto, :geraet, :jetzt, :jetzt)")
EIGEN_SITZUNG_HOLEN = ("SELECT s.konto, s.geraet, s.angelegt_am, s.zuletzt_am, k.mail, k.spieler "
                       "FROM konto_sitzungen s JOIN webkonten k ON k.konto = s.konto "
                       "JOIN konto_geraete g ON g.geraet = s.geraet AND g.konto = s.konto "
                       "WHERE s.token_hash = :h")
EIGEN_SITZUNG_BERUEHREN = "UPDATE konto_sitzungen SET zuletzt_am = :jetzt WHERE token_hash = :h"
EIGEN_SITZUNG_LOESCHEN = "DELETE FROM konto_sitzungen WHERE token_hash = :h"
# Strikt kleiner: Eine Sitzung genau an der Grenze gilt noch (siehe gueltig).
EIGEN_SITZUNGEN_AUFRAEUMEN = ("DELETE FROM konto_sitzungen WHERE zuletzt_am < :leerlauf_grenze "
                              "OR angelegt_am < :hoechst_grenze")
EIGEN_FRUEHERE_SITZUNGEN_LOESCHEN = "DELETE FROM sitzungen WHERE angelegt_am < :jetzt"


def neues_token() -> str:
    return secrets.token_urlsafe(32)


def token_hash(token: str) -> str:
    return hashlib.sha256(token.encode("ascii")).hexdigest()


@dataclass(frozen=True)
class Anmeldung:
    """Wer angemeldet ist. ``spieler`` ist None, solange kein Minecraft-Konto verknüpft ist."""
    konto: str
    geraet: str
    mail: str
    spieler: str | None


@dataclass(frozen=True)
class Sitzung:
    """Eine Anmeldung MIT verknüpftem Minecraft-Konto - ``spieler`` ist nie None."""
    spieler: str
    konto: str
    mail: str


class Sitzungen:
    def __init__(self, quelle: Quelle, einstellungen: Einstellungen, uhr: Uhr) -> None:
        self._quelle = quelle
        self._uhr = uhr
        self.leerlauf = timedelta(days=einstellungen.sitzung_leerlauf_tage)
        self.hoechstdauer = timedelta(days=einstellungen.sitzung_hoechstdauer_tage)
        self.cookie_sicher = einstellungen.cookie_sicher

    def gueltig(self, angelegt_am: datetime, zuletzt_am: datetime, jetzt: datetime) -> bool:
        """Genau an der Grenze gilt die Sitzung noch; danach nicht mehr."""
        return (jetzt - zuletzt_am <= self.leerlauf
                and jetzt - angelegt_am <= self.hoechstdauer)

    def lege_an(self, konto: str, geraet: str) -> str:
        """Neue Sitzung; gibt das Token für das Cookie. EIN Schreibsatz, sonst nichts."""
        token = neues_token()
        jetzt = fuer_datenbank(self._uhr())
        self._quelle.schreibe_eigen(EIGEN_SITZUNG_ANLEGEN,
                                    {"h": token_hash(token), "konto": konto, "geraet": geraet,
                                     "jetzt": jetzt})
        return token

    def raeume_auf(self) -> int:
        """Löscht jede Sitzung, deren Leerlauf ODER Höchstdauer vorbei ist; genau an der
        Grenze bleibt sie (wie in ``gueltig``). Gibt die Zahl der Zeilen. Datenbankfehler
        gehen an den Aufrufer, den Takt."""
        jetzt = fuer_datenbank(self._uhr())
        self._quelle.schreibe_eigen(EIGEN_FRUEHERE_SITZUNGEN_LOESCHEN, {"jetzt": jetzt})
        return self._quelle.schreibe_eigen(EIGEN_SITZUNGEN_AUFRAEUMEN, {
            "leerlauf_grenze": jetzt - self.leerlauf,
            "hoechst_grenze": jetzt - self.hoechstdauer,
        })

    def pruefe(self, token: str | None) -> Anmeldung | None:
        """Die Anmeldung zu diesem Token - oder None. Datenbankfehler gehen nach oben."""
        if not token or not MUSTER_TOKEN.match(token):
            return None
        h = token_hash(token)
        zeilen = self._quelle.frage_eigen(EIGEN_SITZUNG_HOLEN, {"h": h}, grenze=1)
        if not zeilen:
            return None
        zeile = zeilen[0]
        jetzt = self._uhr()
        if not self.gueltig(zeile["angelegt_am"], zeile["zuletzt_am"], jetzt):
            self._quelle.schreibe_eigen(EIGEN_SITZUNG_LOESCHEN, {"h": h})
            return None
        self._quelle.schreibe_eigen(EIGEN_SITZUNG_BERUEHREN,
                                    {"h": h, "jetzt": fuer_datenbank(jetzt)})
        return Anmeldung(konto=str(zeile["konto"]), geraet=str(zeile["geraet"]),
                         mail=str(zeile["mail"]), spieler=str(zeile["spieler"] or "") or None)

    def beende(self, token: str | None) -> None:
        if token and MUSTER_TOKEN.match(token):
            self._quelle.schreibe_eigen(EIGEN_SITZUNG_LOESCHEN, {"h": token_hash(token)})

    def setze_cookie(self, antwort: Response, token: str) -> None:
        antwort.set_cookie(COOKIE, token, max_age=int(self.hoechstdauer.total_seconds()),
                           path="/", secure=self.cookie_sicher, httponly=True,
                           samesite="lax")

    def loesche_cookie(self, antwort: Response) -> None:
        antwort.delete_cookie(COOKIE, path="/", secure=self.cookie_sicher, httponly=True,
                              samesite="lax")
