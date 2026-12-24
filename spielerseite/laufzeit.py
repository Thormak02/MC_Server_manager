"""Was eine Seite zur Laufzeit braucht - an EINER Stelle, in ``app.state.laufzeit``.

Die Proben bauen die App mit einer eigenen Uhr und einer Attrappe der Datenquelle
(``create_app(einstellungen, quelle=..., uhr=...)``); die Seiten holen sich beides über
``von(request)`` und kennen keinen anderen Weg.

ZWEI WEGE IN DIE DATENBANK, UND WER WELCHEN NIMMT
- ``oeffentlich`` - der Zwischenspeicher vor der Quelle. Ihn nehmen die öffentlichen
  Seiten (Start, Ranglisten, Städte, Bann- und Teamliste, Shop, QR-Bild, Rechtstexte,
  Abzeichen): höchstens eine Abfrage je Frist.
- ``quelle`` - unmittelbar. Ihn nehmen die Seiten EINES Spielers (Profil, Meldungen,
  Bestellstrecke des Shops) und die Sitzungen; davon wird nichts geteilt gemerkt.
"""
from __future__ import annotations

from dataclasses import dataclass
from typing import Any

from fastapi.templating import Jinja2Templates
from starlette.requests import Request

from spielerseite.bremse import Bremse
from spielerseite.datenbank import Quelle
from spielerseite.einstellungen import Einstellungen
from spielerseite.sitzung import Sitzungen
from spielerseite.uhr import Uhr
from spielerseite.zwischenspeicher import Zwischenspeicher


@dataclass
class Laufzeit:
    einstellungen: Einstellungen
    quelle: Quelle
    uhr: Uhr
    # Der Schlüssel, mit dem die Übersicht eine Bestellnummer zeichnet (shop.nummernzeichen).
    # Jeder Lauf zieht ihn neu (secrets): Die Seite läuft in EINEM Prozess (der Starter ruft
    # uvicorn ohne --workers). Nach einem Neustart gilt eine offene Übersicht nicht mehr.
    schluessel: bytes
    bremse: Bremse
    # Für Widerruf und Kündigung eine eigene, nur je Adresse: Ein Schwall falscher Codes darf
    # sie nicht für alle sperren (Paragraf 356a und 312k BGB: ständig verfügbar).
    vertragsbremse: Bremse
    # Fuer den Entbannungsantrag eine eigene, nur je Adresse: Jede Abgabe zaehlt.
    antragsbremse: Bremse
    # Fuer die Auskunft (KI-Fragen, auskunft.py) eine eigene, nur je Adresse: Jede Frage
    # zaehlt. Eine gemeinsame mit der Code-Eingabe sperrte deren Gesamtgrenze fuer alle.
    fragebremse: Bremse
    # Das Konto (seiten/anmeldung.py): falsche Kennwörter je Anschluss, falsche Kennwörter je
    # Konto (gezählt unter dem Hash der Mailadresse) und angeforderte Codes je Anschluss.
    anmeldebremse: Bremse
    kontobremse: Bremse
    mailbremse: Bremse
    # Codes je Anschluss UND Adresse über einen Tag (gezählt unter einer Prüfsumme aus beiden).
    codebremse: Bremse
    sitzungen: Sitzungen
    vorlagen: Jinja2Templates
    oeffentlich: Zwischenspeicher
    # Das Geheimnis fuer die Ablage eingeloester Codes (zugang.SCHLUESSEL_CODE_GEHEIMNIS).
    # Anders als ``schluessel`` NICHT je Lauf neu: Abgelegte Werte muessen den Neustart
    # ueberleben. None heisst: wie bisher SHA-256 (verknuepfung.ablage_hash).
    code_geheimnis: bytes | None = None
    # [S48] Liest die Geheimnisse bei jeder Aenderung der Zugangsdatei neu; None nur in
    # Proben (dann gilt code_geheimnis fuer die Ablage und es gibt kein gemeinsames).
    codegeheimnisse: Any = None
    # Ist die Auskunft an (ki_einstellungen, Schreiber Manager)? Der zuletzt gelesene Stand -
    # NUR fuer den Eintrag in der Navigation: ``darstellung.zeige`` fragt dafuer keine
    # Datenbank. Aufgefrischt im Takt (aufraeumen.py) und bei jedem Lesen der Schalter auf
    # /fragen und den Datenschutzseiten. Ab dem Start aus, bis der erste Lauf ihn gelesen hat.
    auskunft_an: bool = False
    # Nennen die Datenschutzerklaerungen die Auskunft (Schalter.in_erklaerung)? Der zuletzt
    # gelesene Stand - nur, wenn die Datenbank beim Rendern nicht antwortet.
    auskunft_erklaerung: bool = False

    def geheimnisse(self) -> tuple[bytes | None, bytes | None, tuple[bytes, ...]]:
        """(ablage, geteilt, frueher) - siehe zugang.Codegeheimnisse."""
        if self.codegeheimnisse is not None:
            return self.codegeheimnisse.stand()
        return self.code_geheimnis, None, ()


def von(request: Request) -> Laufzeit:
    return request.app.state.laufzeit
