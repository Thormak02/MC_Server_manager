"""Die Sitzung eines verknüpften Spielers.

- Im Cookie ``fm_sitzung`` steht ein zufälliges Token (``secrets.token_urlsafe(32)``),
  ``HttpOnly``, ``Secure`` (abschaltbar nur über ``FMS_COOKIE_SICHER`` für Proben),
  ``SameSite=Lax``, ``Path=/``.
- In der Tabelle ``sitzungen`` steht NUR der SHA-256 des Tokens. Wer die Tabelle liest,
  kann sich damit nicht anmelden.
- Eine Sitzung endet nach LEERLAUF (``zuletzt_am`` länger her als die Einstellung) und
  nach einer festen HÖCHSTDAUER (``angelegt_am``). Genau an der Grenze gilt sie noch, eine
  Millisekunde danach nicht mehr. Gerechnet wird in Python mit der Uhr-Naht, nicht im SQL.
- Verfallene Zeilen löscht ``raeume_auf`` - gerufen vom Takt in ``aufraeumen.py``, gleich
  nach dem Start und dann alle ``EIGEN_TAKT_SEKUNDEN``. Das ist der einzige Weg dieser
  Fristen; das Anlegen einer Sitzung räumt nichts weg (nach dem Einlösen eines Codes darf
  nichts mehr scheitern, was nicht nötig ist). ``pruefe`` löscht zusätzlich die eine
  verfallene Zeile, deren Cookie gerade hereinkommt.
- ``/abmelden`` löscht Zeile und Cookie.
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

EIGEN_SITZUNG_ANLEGEN = ("INSERT INTO sitzungen (token_hash, spieler, angelegt_am, zuletzt_am) "
                         "VALUES (:h, :spieler, :jetzt, :jetzt)")
EIGEN_SITZUNG_HOLEN = ("SELECT spieler, angelegt_am, zuletzt_am FROM sitzungen "
                       "WHERE token_hash = :h")
EIGEN_SITZUNG_BERUEHREN = "UPDATE sitzungen SET zuletzt_am = :jetzt WHERE token_hash = :h"
EIGEN_SITZUNG_LOESCHEN = "DELETE FROM sitzungen WHERE token_hash = :h"
# Strikt kleiner: Eine Sitzung genau an der Grenze gilt noch (siehe gueltig).
EIGEN_SITZUNGEN_AUFRAEUMEN = ("DELETE FROM sitzungen WHERE zuletzt_am < :leerlauf_grenze "
                              "OR angelegt_am < :hoechst_grenze")


def neues_token() -> str:
    return secrets.token_urlsafe(32)


def token_hash(token: str) -> str:
    return hashlib.sha256(token.encode("ascii")).hexdigest()


@dataclass(frozen=True)
class Sitzung:
    spieler: str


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

    def lege_an(self, spieler: str) -> str:
        """Neue Sitzung; gibt das Token für das Cookie. EIN Schreibsatz, sonst nichts."""
        token = neues_token()
        jetzt = fuer_datenbank(self._uhr())
        self._quelle.schreibe_eigen(EIGEN_SITZUNG_ANLEGEN,
                                    {"h": token_hash(token), "spieler": spieler, "jetzt": jetzt})
        return token

    def raeume_auf(self) -> int:
        """Löscht jede Sitzung, deren Leerlauf ODER Höchstdauer vorbei ist; genau an der
        Grenze bleibt sie (wie in ``gueltig``). Gibt die Zahl der Zeilen. Datenbankfehler
        gehen an den Aufrufer, den Takt."""
        jetzt = fuer_datenbank(self._uhr())
        return self._quelle.schreibe_eigen(EIGEN_SITZUNGEN_AUFRAEUMEN, {
            "leerlauf_grenze": jetzt - self.leerlauf,
            "hoechst_grenze": jetzt - self.hoechstdauer,
        })

    def pruefe(self, token: str | None) -> Sitzung | None:
        """Die Sitzung zu diesem Token - oder None. Datenbankfehler gehen nach oben."""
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
        return Sitzung(spieler=str(zeile["spieler"]))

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
