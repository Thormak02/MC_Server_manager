"""Kennwörter der Konten: Regeln für ein neues und der Argon2id-Hash.

Es rechnen höchstens ``GLEICHZEITIG`` Hashes auf einmal: Jeder belegt 64 MB, und die Seite
teilt sich den Rechner mit der Datenbank und dem Spielserver.

``pruefe`` rechnet auch dann, wenn es kein Konto oder kein Kennwort gibt (gegen einen festen
Ersatz) - sonst verriete die Antwortzeit, welche Mailadressen ein Konto haben.
"""
from __future__ import annotations

import secrets
import threading
import unicodedata
from functools import lru_cache

from argon2 import PasswordHasher
from argon2.exceptions import Argon2Error, InvalidHashError

GLEICHZEITIG = 2
MINDESTENS = 10
HOECHSTENS = 128

SATZ_KURZ = "Das Passwort braucht mindestens " + str(MINDESTENS) + " Zeichen."
SATZ_LANG = "Das Passwort darf höchstens " + str(HOECHSTENS) + " Zeichen haben."
SATZ_EINFACH = ("Dieses Passwort ist zu leicht zu erraten – nimm eines ohne deine Mailadresse "
                "und mit mehr verschiedenen Zeichen.")

_HASHER = PasswordHasher()
_PLAETZE = threading.BoundedSemaphore(GLEICHZEITIG)
# Reihen, die niemand ernsthaft als Kennwort nimmt - vorwärts und rückwärts geprüft.
_REIHEN = ("01234567890123456789", "abcdefghijklmnopqrstuvwxyz", "qwertzuiopasdfghjklyxcvbnm",
           "qwertyuiopasdfghjklzxcvbnm")


def _form(kennwort: str) -> str:
    """Dieselben Zeichen in EINER Schreibweise - ein ä kommt je nach Gerät anders an."""
    return unicodedata.normalize("NFC", kennwort)


def pruefe_neu(kennwort: str, mail: str) -> str:
    """"" für ein brauchbares neues Kennwort, sonst der Satz, warum nicht."""
    wert = _form(kennwort)
    if len(wert) < MINDESTENS:
        return SATZ_KURZ
    if len(wert) > HOECHSTENS:
        return SATZ_LANG
    klein = wert.lower()
    vorne = mail.partition(chr(64))[0].lower()
    if len(set(klein)) < 5 or (len(vorne) >= 4 and vorne in klein):
        return SATZ_EINFACH
    if any(klein in reihe or klein[::-1] in reihe for reihe in _REIHEN):
        return SATZ_EINFACH
    return ""


def hashe(kennwort: str) -> str:
    with _PLAETZE:
        return _HASHER.hash(_form(kennwort))


@lru_cache(maxsize=1)
def _ersatz() -> str:
    return hashe(secrets.token_urlsafe(24))


def pruefe(kennwort: str, abgelegt: str | None) -> bool:
    """Passt das Kennwort? Ohne abgelegten Hash immer nein - nach derselben Rechenzeit."""
    ziel = abgelegt or _ersatz()
    if len(kennwort) > HOECHSTENS:
        kennwort = ""
    try:
        with _PLAETZE:
            stimmt = _HASHER.verify(ziel, _form(kennwort))
    except (Argon2Error, InvalidHashError):
        return False
    return stimmt and bool(abgelegt)
