"""Die Einstellungen der Spielerseite - eigene, mit eigenem Präfix und eigener Datei.

Präfix ``FMS_`` und die Datei ``data/spielerseite/.env`` (``data/`` steht in .gitignore).
Nichts davon wird mit dem Manager geteilt: nicht dessen ``.env``, nicht ``MCSM_`` und
nicht dessen Geheimnis (Plan 12b.6, Abschnitt "nicht teilen").

Jede Zahl, die das Verhalten bestimmt, steht hier und nicht im Code: die Bremse, die
Dauer einer Sitzung, die Aufbewahrung der eingelösten Codes, der Name der untersten
Rangstufe. Die Proben setzen ihre Werte selbst und hängen nicht an diesen Vorgaben.
"""
from __future__ import annotations

import re
from pathlib import Path
from typing import Annotated, Any
from urllib.parse import urlsplit
from zoneinfo import ZoneInfo, ZoneInfoNotFoundError

from pydantic import Field, ValidationInfo, field_validator
from pydantic_settings import BaseSettings, NoDecode, SettingsConfigDict

WURZEL = Path(__file__).resolve().parent.parent
DATENORDNER = WURZEL / "data" / "spielerseite"

_MUSTER_SCHEMA = re.compile(r"^[A-Za-z0-9_]{1,64}$")
# Eine Spielerkennung, wie sie in mitglieder_spiegel steht: UUID, klein, mit Strichen.
_MUSTER_KENNUNG = re.compile(r"[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
# Ein Stufenname wie im Plugin (Stiftertafel.stufen).
_MUSTER_STUFE = re.compile(r"[a-z0-9-]+")


def herkunft_von(adresse: str | None) -> str | None:
    """``schema://rechner[:port]`` einer Adresse in Kleinbuchstaben - oder None.

    So vergleicht ein Browser die Herkunft: ohne Pfad, und der Standardport (443 bei
    https, 80 bei http) fällt weg. Ein ``Origin: null`` oder eine Adresse ohne Rechner
    ergibt None und passt damit auf nichts.
    """
    if not adresse:
        return None
    try:
        teile = urlsplit(adresse.strip())
        port = teile.port
    except ValueError:
        return None
    schema = (teile.scheme or "").lower()
    rechner = (teile.hostname or "").lower()
    if schema not in ("http", "https") or not rechner:
        return None
    if port is None or (schema, port) in (("https", 443), ("http", 80)):
        return schema + "://" + rechner
    return schema + "://" + rechner + ":" + str(port)


class Einstellungen(BaseSettings):
    """Alles, was der Betreiber ohne Codeänderung einstellt."""

    model_config = SettingsConfigDict(
        env_prefix="FMS_",
        env_file=DATENORDNER / ".env",
        env_file_encoding="utf-8",
        case_sensitive=False,
        extra="ignore",
    )

    # --- Auftritt -----------------------------------------------------------------
    seitenname: str = "Die Freimarken"
    # Die öffentliche Adresse. Gegen sie prüft die Same-Origin-Prüfung JEDEN POST.
    adresse: str = "https://die-freimarken.mc.friedrich-dietrich.de"
    # Dorthin leitet /impressum weiter, solange der Manager keinen eigenen Text führt.
    impressum: str = "https://friedrich-dietrich.de/impressum.html"
    # Muss zu zeit.zone in der config.yml des Plugins passen: spielzeit.tag ist ein
    # ORTSDATUM unter dieser Zone, und "heute" heißt auf der Seite dasselbe wie im Spiel.
    zeitzone: str = "Europe/Berlin"

    # Womit die ID jeder Weltkarte beginnt (weltkarten.py): der Hauptweltordner des Servers
    # (level-name) und der Namensraum des Plugins, wie BlueMap sie zusammensetzt.
    karten_vorsilbe: str = Field(default="world_freimarken_", pattern=r"^[A-Za-z0-9_]{1,80}$")

    # --- Datenbank ----------------------------------------------------------------
    # url, url.test, benutzer, passwort - siehe zugang.py. Liegt nie im Repo.
    zugang_datei: Path = DATENORDNER / "zugang.properties"
    # Aus diesem Schema wird NUR gelesen.
    spielschema: str = "freimarken"
    # Probenbetrieb: url.test für das eigene Schema und spielschema_probe für das
    # Spielschema. Beide müssen dann auf _test enden, sonst verbindet sich die Seite nicht.
    probenbetrieb: bool = False
    spielschema_probe: str = "freimarken_test"

    # --- Sitzung ------------------------------------------------------------------
    # Abschalten NUR für Proben ohne https; im Betrieb bleibt das Cookie Secure.
    cookie_sicher: bool = True
    sitzung_leerlauf_tage: int = Field(default=14, gt=0)
    sitzung_hoechstdauer_tage: int = Field(default=60, gt=0)
    # Wie lange der Hash eines eingelösten Codes aufgehoben wird. Muss länger sein als
    # verknuepfung.frist-minuten im Plugin, sonst wäre ein Code nach dem Aufräumen ein
    # zweites Mal einlösbar.
    codes_aufbewahren_tage: int = Field(default=7, gt=0)

    # --- Konto --------------------------------------------------------------------
    # So lange braucht ein bestätigtes Gerät beim Anmelden keinen Code; jede Anmeldung
    # beginnt die Frist neu.
    geraet_tage: int = Field(default=90, gt=0)
    # So lange gilt ein Code aus der Mail.
    code_minuten: int = Field(default=15, gt=0)
    code_versuche: int = Field(default=5, gt=0)
    # Falsche Kennwörter je Konto im Fenster der Bremse. Ein bestätigtes Gerät ist davon
    # ausgenommen - sonst sperrte ein Fremder den Inhaber aus.
    bremse_je_konto: int = Field(default=10, gt=0)
    # Codes je Mailadresse und Zweck, und alle zusammen: Gegen Mailbomben, und damit das
    # Postfach für die Mails des Shops frei bleibt. Gezählt in der Datenbank.
    codes_je_mail_stunde: int = Field(default=5, gt=0)
    codes_je_mail_tag: int = Field(default=12, gt=0)
    # Davon je Anschluss für EINE Adresse am Tag: Sonst füllte ein einzelner Fremder das
    # Kontingent, und der Inhaber käme nicht mehr an "Passwort vergessen".
    codes_je_anschluss_und_mail: int = Field(default=4, gt=0)
    codes_gesamt_stunde: int = Field(default=60, gt=0)

    # --- Bremse der Code-Eingabe ----------------------------------------------------
    bremse_fenster_sekunden: int = Field(default=900, gt=0)
    bremse_je_adresse: int = Field(default=5, gt=0)
    # Soll verteiltes Durchprobieren über viele Adressen bremsen, darf aber nicht schon von
    # einer Handvoll Adressen ausgelöst werden - sie sperrt die Code-Eingabe für ALLE.
    # Gegen das Durchprobieren selbst trägt sie wenig: 32^8 Codes (rund 10^12) machen es
    # ohnehin aussichtslos.
    bremse_gesamt: int = Field(default=200, gt=0)
    # Obergrenze der gemerkten Adressen - damit der Speicher nicht unbegrenzt wächst.
    bremse_adressen_hoechstens: int = Field(default=10000, gt=0)

    # --- Anzeige ------------------------------------------------------------------
    # KEINE Zeile in raenge heißt: unterste Stufe der Leiter. Ihr Anzeigename steht hier,
    # weil die Leiter in der config.yml des Plugins steht und sich ändern kann.
    unterste_stufe: str = "Reisender"
    # Anzeigenamen für Rangschlüssel; fehlt einer, gilt der Schlüssel mit großem Anfang.
    rangnamen: dict[str, str] = Field(default_factory=lambda: {"buerger": "Bürger"})
    # Anzeigenamen der Berufsstufen (Nummer -> Name), wie in der sprache.yml des Plugins unter
    # beruf.stufe.name; fehlt eine Nummer, zeigt die Seite "Stufe <Nummer>".
    stufennamen: dict[int, str] = Field(
        default_factory=lambda: {1: "Geselle", 2: "Meister", 3: "Altmeister"})
    # Anzeigenamen der Miethäuser (Schlüssel -> Name), wie hausmiete.haeuser.<schlüssel>.name
    # in der config.yml des Plugins; fehlt einer, gilt der Schlüssel mit großem Anfang.
    hausnamen: dict[str, str] = Field(default_factory=dict)
    # Die Adresse, unter der man den Spielserver betritt - für die Startseite. Leer: der
    # Rechnername aus ``adresse``, denn Seite und Spielserver teilen sich ihn (Entscheid
    # 28.11.2026). "-" blendet die Zeile aus.
    spieladresse: str = ""

    # --- Öffentliche Seiten -----------------------------------------------------------
    # So lange gilt eine öffentliche Abfrage als frisch (Plan 12b.5: minütlich erneuert).
    # 0 schaltet den Zwischenspeicher ab. Die Seiten EINES Spielers gehen nie hindurch.
    zwischenspeicher_sekunden: int = Field(default=60, ge=0)
    # Höchstens so viele verschiedene Abfragen merkt er sich - sonst wüchse der Speicher
    # mit jeder erfundenen Stadtnummer in der Adresszeile.
    zwischenspeicher_hoechstens: int = Field(default=2000, gt=0)
    # Plätze je Rangliste (Plan 12b.6).
    ranglisten_plaetze: int = Field(default=50, gt=0)
    # Plaetze je Bestzeiten-Liste einer Rennstrecke (Wochenbeste und Allzeit).
    bestzeiten_plaetze: int = Field(default=10, gt=0)
    # Höchstens so viele Zeilen zeigen Städteverzeichnis, Bannliste, Teamliste und die
    # Listen einer Stadt; was darüber hinausgeht, meldet die Seite als gekürzt.
    listen_hoechstens: int = Field(default=500, gt=0)
    # So viele Zeilen zeigen die vergangenen Termine, die Angelsieger, die Chronik und die
    # Wochen im Wirtschaftsbericht.
    termine_vergangene: int = Field(default=30, gt=0)
    angelsieger_zeilen: int = Field(default=7, gt=0)
    chronik_eintraege: int = Field(default=200, gt=0)
    # [Y47-B] Die Siege über Gegner zählen nicht in chronik_eintraege: Von ihnen zeigt die
    # Chronik die neuesten so viele - sonst verdrängten sie Städte, Termine und Rekorde.
    chronik_siege: int = Field(default=30, gt=0)
    wirtschaft_berichte: int = Field(default=12, gt=0)
    # Die Welt der Wolkeninseln - muss zu wolken.welt in der config.yml des Plugins
    # passen. Die Rangliste im Spiel fragt nach Welt UND Art, und die Seite tut dasselbe.
    wolkenwelt: str = "wolkenwerder"
    # Spielerkennungen, deren NAMEN Ranglisten, Städte, Termine und Chronik nicht zeigen - der
    # Weg für einen Widerspruch (Datenschutz, Abschnitt 11). Dort steht "ein Mitspieler"
    # (namen.oeffentliche_namen), ohne Abzeichen (ohne_abzeichen). Bann- und Teamliste zeigen
    # den Namen weiter. Geschrieben und gelesen wie abzeichen_ausgeblendet.
    namen_ausgeblendet: Annotated[frozenset[str], NoDecode] = frozenset()

    # --- Shop ohne Abo (Plan 12b.7) ----------------------------------------------------
    # Die Rechtstexte: je freigegebene Fassung ein Ordner ``<recht_ordner>/<fassung>/``,
    # der Entwurf in ``<recht_ordner>/entwurf/``. Die Proben setzen einen eigenen Ordner.
    recht_ordner: Path = WURZEL / "spielerseite" / "recht"
    # So lange nach der Stornierung bleibt eine NIE bezahlte Bestellung in der Datenbank der
    # Seite; danach löscht sie der Takt (aufraeumen.py). Bezahlte bleiben (Aufbewahrung).
    stornierte_loeschen_tage: int = Field(default=30, gt=0)
    # 44m-n: So viele volle Jahre nach dem Ende des Jahres der Zahlung bleibt eine BEZAHLTE
    # Bestellung mit ihren Angaben zur Person stehen (Aufbewahrung, Paragraf 147 AO / 257
    # HGB); danach leert der Takt Kennungen, Name und Mail (shop.leere_alte_belege). 0 = aus,
    # etwa solange das Finanzamt prueft. Der Manager hat dieselbe Zahl in
    # shop_vorgabe.yml (fristen.belege_aufbewahren_jahre): beide gemeinsam aendern.
    belege_aufbewahren_jahre: int = Field(default=10, ge=0, le=30)
    # Das Wort für ein Abzeichen je Stufe der Mitgliedschaft; fehlt eine, gilt die Stufe
    # mit großem Anfang.
    abzeichen_namen: dict[str, str] = Field(
        default_factory=lambda: {"foerderer": "Förderer", "stifter": "Stifter"})
    # Spielerkennungen, deren Abzeichen die öffentlichen Seiten NICHT zeigen - der Weg für
    # einen Widerspruch gegen das Abzeichen (Datenschutz, Abschnitt 14). Komma-Liste, leer =
    # niemand; groß geschrieben wird klein gelesen, wie die Kennungen in mitglieder_spiegel
    # stehen (abzeichen.abzeichen_fuer vergleicht genau). Etwas anderes als eine Kennung
    # hält die Seite beim Start an. Gilt ab dem nächsten Start der Seite; das eigene Profil
    # zeigt die Mitgliedschaft weiter. Dazu nimmt der Shop keine Mitgliedschaft als Geschenk
    # an einen Spieler dieser Liste an (seiten/shop.py _vorlauf) - eine Absage, die weder
    # Stufe noch Laufzeit verrät; andere Geschenke und seine eigenen Bestellungen gehen weiter.
    # Steht er auch in namen_ausgeblendet, entfällt die Absage: Sie verriete seinen Namen.
    abzeichen_ausgeblendet: Annotated[frozenset[str], NoDecode] = frozenset()
    # Die Stufen der Mitgliedschaft, die auf die Stiftertafel in der Spendenhalle kommen -
    # wie mitgliedschaft.stiftertafel-stufen in der config.yml des Plugins (Stiftertafel.java,
    # Vorgabe [stifter]). Komma-Liste; leer = niemand. Nur für den Satz im eigenen Profil:
    # Wer zugestimmt hat, ohne eine dieser Stufen zu tragen, liest dort dasselbe wie im
    # Spiel (stiftertafel.ohne-stufe). Ein Name außer a-z, 0-9 und Strich hält die Seite
    # beim Start an.
    stiftertafel_stufen: Annotated[tuple[str, ...], NoDecode] = ("stifter",)

    # --- Entbannungsantrag (entbannung.py) ------------------------------------------------
    # Ob die Seite Antraege annimmt. Ab Werk AUS: Erst muss die Datenschutzerklaerung den
    # Zweck nennen (Antrag mit Spielername und Text; Loeschfristen siehe unten).
    entbannung_offen: bool = False
    # Hoechstens so viele Zeichen Text je Antrag (die Spalte fasst 2000).
    entbannung_text_hoechstens: int = Field(default=1000, gt=0, le=2000)
    # Hoechstens so viele unbeantwortete Antraege je Spieler.
    entbannung_offene_hoechstens: int = Field(default=2, gt=0)
    # Hoechstens so viele Antraege je Bann insgesamt (beantwortete eingeschlossen, verworfene
    # - fremde - nicht).
    entbannung_je_bann_hoechstens: int = Field(default=5, gt=0)
    # So viele Tage nach der Antwort loescht der Takt einen beantworteten Antrag - auch bei
    # dauerhaftem Bann. Unbeantwortete gehen, sobald der Bann endet. Diese Frist gehoert in
    # die Datenschutzerklaerung.
    entbannung_antwort_tage: int = Field(default=14, gt=0, le=365)

    @field_validator("stiftertafel_stufen", mode="before")
    @classmethod
    def _tafelstufen_lesen(cls, wert: Any) -> tuple[str, ...]:
        teile = wert.split(",") if isinstance(wert, str) else list(wert or ())
        stufen: list[str] = []
        for teil in teile:
            stufe = str(teil).strip()
            if not stufe:
                continue
            if not _MUSTER_STUFE.fullmatch(stufe):
                raise ValueError("FMS_STIFTERTAFEL_STUFEN: kein Stufenname: " + stufe[:40])
            if stufe not in stufen:
                stufen.append(stufe)
        return tuple(stufen)

    @field_validator("abzeichen_ausgeblendet", "namen_ausgeblendet", mode="before")
    @classmethod
    def _ausgeblendet_lesen(cls, wert: Any, info: ValidationInfo) -> frozenset[str]:
        teile = wert.split(",") if isinstance(wert, str) else list(wert or ())
        kennungen = set()
        for teil in teile:
            kennung = str(teil).strip().lower()
            if not kennung:
                continue
            if not _MUSTER_KENNUNG.fullmatch(kennung):
                raise ValueError("FMS_" + str(info.field_name).upper() + ": keine "
                                 "Spielerkennung (UUID mit Strichen): " + kennung[:40])
            kennungen.add(kennung)
        return frozenset(kennungen)

    @field_validator("adresse")
    @classmethod
    def _adresse_pruefen(cls, wert: str) -> str:
        if herkunft_von(wert) is None:
            raise ValueError("FMS_ADRESSE muss eine http- oder https-Adresse mit Rechner sein")
        return wert.strip()

    @field_validator("zeitzone")
    @classmethod
    def _zone_pruefen(cls, wert: str) -> str:
        try:
            ZoneInfo(wert)
        except (ZoneInfoNotFoundError, ValueError) as fehler:
            raise ValueError("FMS_ZEITZONE ist keine bekannte Zeitzone: " + wert) from fehler
        return wert

    @field_validator("spielschema", "spielschema_probe")
    @classmethod
    def _schema_pruefen(cls, wert: str) -> str:
        if not _MUSTER_SCHEMA.match(wert):
            raise ValueError("Ein Schemaname besteht nur aus Buchstaben, Ziffern und _")
        return wert

    @field_validator("wolkenwelt")
    @classmethod
    def _welt_pruefen(cls, wert: str) -> str:
        wert = wert.strip()
        if not wert:
            raise ValueError("FMS_WOLKENWELT darf nicht leer sein")
        return wert

    @field_validator("spieladresse")
    @classmethod
    def _spieladresse_pruefen(cls, wert: str) -> str:
        return wert.strip()

    @property
    def herkunft(self) -> str:
        """Die erwartete Herkunft jedes POST - aus ``adresse`` gerechnet."""
        ergebnis = herkunft_von(self.adresse)
        assert ergebnis is not None  # der Prüfer oben lässt nichts anderes durch
        return ergebnis

    @property
    def spieladresse_gezeigt(self) -> str:
        """Was die Startseite nennt - ``""`` heißt: keine Zeile."""
        if self.spieladresse == "-":
            return ""
        return self.spieladresse or (urlsplit(self.adresse).hostname or "")

    @property
    def zone(self) -> ZoneInfo:
        return ZoneInfo(self.zeitzone)

    @property
    def ohne_abzeichen(self) -> frozenset[str]:
        """Wer öffentlich kein Abzeichen trägt. Ein ausgeblendeter NAME zählt mit: "ein
        Mitspieler, Stifter" wäre bei wenigen Stiftern wieder ein Name."""
        return self.abzeichen_ausgeblendet | self.namen_ausgeblendet

    def rangname(self, schluessel: str | None) -> str:
        """Der Anzeigename eines Rangs; None heißt unterste Stufe (keine Zeile)."""
        if not schluessel:
            return self.unterste_stufe
        if schluessel in self.rangnamen:
            return self.rangnamen[schluessel]
        return schluessel[:1].upper() + schluessel[1:]

    def hausname(self, schluessel: str) -> str:
        """Der Anzeigename eines Miethauses; unbekannt heißt der Schlüssel mit großem Anfang."""
        if schluessel in self.hausnamen:
            return self.hausnamen[schluessel]
        return schluessel[:1].upper() + schluessel[1:]

    def stufenname(self, nummer: int) -> str:
        """Der Anzeigename einer Berufsstufe; unbekannt heisst "Stufe <Nummer>"."""
        return self.stufennamen.get(nummer, "Stufe " + str(nummer))

    def abzeichen(self, stufe: str | None) -> str:
        """Das Wort für das Abzeichen einer Stufe - leer ohne Stufe."""
        if not stufe:
            return ""
        if stufe in self.abzeichen_namen:
            return self.abzeichen_namen[stufe]
        return stufe[:1].upper() + stufe[1:]
