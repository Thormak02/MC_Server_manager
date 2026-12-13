"""Der Shop ohne Abo auf der Seite: Sortiment, Öffnung, Bestellung, eigene Bestellungen.

WER WAS SCHREIBT (Plan 12b.7 - eine Tabelle, ein Schreiber; eigene_tabellen.json)
- Die Seite schreibt NUR ``bestellungen``: den Schnappschuss, den der Käufer gesehen hat.
- ``shop_einstellungen``, ``shop_sortiment``, ``bestellstand`` und ``mitglieder_spiegel``
  schreibt der Manager; die Seite liest sie. ``shop_sortiment.rechte`` liest sie nie: Der
  Anlegesatz kopiert die Spalte nur in der Datenbank nach ``bestellungen.rechte``, damit der
  Manager freischaltet, was bei der Bestellung galt - zurück in Python kommt sie nie.
- Die Seite fasst kein Geld, keine Mail, kein ntfy und keine Konsole an. Sie zeigt den
  PayPal-Link mit Betrag und nimmt die Bestellung an; den Rest tut der Manager.

OFFEN - EINE STELLE (``pruefe_offen``)
Der Bestellknopf im GET und die Annahme im POST fragen dieselbe Funktion. Offen ist der Shop
nur, wenn ALLES gilt: ``offen = 1``; eine freigegebene Fassung der Rechtstexte
(``rechtstexte.fassung_gilt``); ``postfach_bereit = 1``; ein PayPal-Link nach Muster; Name,
Anschrift und Mail des Betreibers eingetragen. Sonst steht ein Satz da, warum zu ist - ohne
Innereien.

DIE BESTELLUNG IST EIN SATZ (``EIGEN_BESTELLUNG_ANLEGEN``)
``INSERT ... SELECT`` übernimmt Preis, Inhalt und Rechte aus ``shop_sortiment`` und riegelt
im selben Satz: gezeigter Preis gleich dem aktuellen (bei der Kaffeekasse: der Betrag in
den Grenzen der Einstellungen), der Artikel im gezeigten Stand (``geaendert_am`` gleich dem
Feld ``stand`` der Übersicht - sonst hätte der Käufer bei gleichem Preis einen anderen
Inhalt gekauft), Artikel aktiv, Shop offen, die gezeigte Fassung gleich der eingetragenen,
PayPal-Link und Betreiber unverändert eingetragen, ein Geschenk nur bei ``verschenkbar``,
weniger offene eigene Bestellungen als ``max_offene`` und - bei einer Mitgliedschaft - kein
Stufenwechsel: Für den Empfänger läuft keine Mitgliedschaft einer ANDEREN Stufe
(``mitglieder_spiegel``, für jeden Käufer), und der Käufer SELBST hat für ihn keine andere
Stufe bestellt, die noch nicht freigeschaltet ist. Ein fremdes, unbezahltes Geschenk sperrt
also niemanden; trifft es beim Freischalten auf eine andere Stufe, hält der Manager an
(``_stufenwechsel``). Dieselbe Stufe verlängert. Greift ein Riegel, kommt 0 Zeilen zurück und
die Seite sagt es mit einem eigenen Satz; den Stufenwechsel sagt sie schon vorher
(``andere_stufe``). Mehrschrittig wäre das nicht atomar: ``schreibe_eigen`` ist je Satz eine
eigene Transaktion.

Die Nummer zieht die Seite selbst (``FM-`` und acht Zeichen aus ``ALPHABET``, ``secrets``),
und zwar schon für die Übersicht: Sie geht als Feld ``nummer`` mit, und ``/shop/bestellt``
legt genau mit ihr an. Ein zweites Abschicken derselben Übersicht trifft so dieselbe Nummer
und legt keine zweite Bestellung an (``lege_an``). Gehört die Nummer einem anderen, zieht
die Seite EINMAL neu. Die Nummer gilt nur mit dem Zeichen ihrer Ausgabe (Felder ``zeichen``
und ``ausgabe``, ``nummernzeichen``): HMAC über Spieler, Nummer und Ausgabezeit mit dem
Schlüssel des Laufs, höchstens ``NUMMER_GILT`` alt. Eine eigene alte Nummer, die das
Aufräumen gelöscht hat, kommt so nicht wieder. Der Spieler kommt IMMER aus der Sitzung, nie
aus der Anfrage; jede Abfrage nach Bestellungen trägt ``:ich``.

NUR GEMEINSAME SYNTAX von MariaDB und SQLite: kein ``ON DUPLICATE KEY``, kein ``INSERT
IGNORE``, kein ``MONTH()``. Die Grenzen des Monats rechnet ``monatsgrenzen`` in Python, in
der Zone der Seite, und reicht sie als naives UTC herein.
"""
from __future__ import annotations

import hashlib
import hmac
import re
import secrets
from dataclasses import dataclass
from datetime import datetime, timedelta
from typing import Any, Mapping
from zoneinfo import ZoneInfo

from spielerseite.anzeige import euro
from spielerseite.datenbank import Doppelt, Quelle
from spielerseite.rechtstexte import fassung_gilt
from spielerseite.uhr import Uhr, fuer_datenbank, ganze_sekunden
from spielerseite.verknuepfung import ALPHABET

NUMMER_VORSILBE = "FM-"
NUMMER_ZEICHEN = 8
# So lange nach der Ausgabe nimmt /shop/bestellt eine Nummer an. Keine Speicherdauer:
# Zeichen und Ausgabezeit stehen nur im Formular, die Seite merkt sich davon nichts.
NUMMER_GILT = timedelta(hours=24)

# Höchstens so viele Artikel zeigt der Shop; LIMIT und Lesegrenze sind dieselbe Zahl.
SORTIMENT_HOECHSTENS = 100
# Höchstens so viele eigene Bestellungen zeigt die Liste - gefragt wird eine mehr.
LISTE = 100

ARTEN = ("goldmark", "gutschein", "mitgliedschaft", "kaffeekasse")
KAFFEEKASSE = "kaffeekasse"

# Die Zustände, die der Manager in bestellstand setzt. Fehlt die Zeile, ist sie "neu".
OFFENE_ZUSTAENDE = ("eingegangen",)
BEZAHLTE_ZUSTAENDE = ("bezahlt", "freigeschaltet")
STAND_WORTE = {
    "": "neu – noch nicht bearbeitet",
    "eingegangen": "eingegangen – wartet auf deine Zahlung",
    "bezahlt": "bezahlt – wird freigeschaltet",
    "freigeschaltet": "freigeschaltet",
    "storniert": "storniert",
}

# Die Magic Bytes einer PNG-Datei. Nur was so beginnt, liefert /shop/qr.png aus - ein SVG
# liefe unter derselben Herkunft wie die Seite.
PNG_KOPF = b"\x89PNG\r\n\x1a\n"

# --- Sätze --------------------------------------------------------------------------------

EIGEN_SHOP_EINSTELLUNGEN = (
    "SELECT offen, paypal_link, qr_geaendert_am, bearbeitungszeit, monatskosten_cent, "
    "max_offene, kaffee_min_cent, kaffee_max_cent, fassung, postfach_bereit, betreiber_name, "
    "betreiber_anschrift, betreiber_mail, betreiber_telefon "
    "FROM shop_einstellungen WHERE schluessel = 'shop'")

EIGEN_SORTIMENT = (
    "SELECT artikel, art, name, inhalt, preis_cent, goldmark, tage, stufe, verschenkbar "
    "FROM shop_sortiment WHERE aktiv = 1 ORDER BY reihenfolge, artikel LIMIT :grenze")

EIGEN_ARTIKEL = (
    "SELECT artikel, art, name, inhalt, preis_cent, goldmark, tage, stufe, verschenkbar, "
    "geaendert_am FROM shop_sortiment WHERE artikel = :artikel AND aktiv = 1")

# Der Stufenwechsel (Betreiberentscheidung, später änderbar): Eine ANDERE Stufe gibt es für
# einen Empfänger erst, wenn seine laufende Mitgliedschaft abgelaufen ist. Dieselben zwei
# Bedingungen stehen im Anlegesatz; diese Sätze geben vorher den freundlichen Satz. Die
# offene Bestellung zählt nur, wenn ICH sie angelegt habe - ein fremdes Geschenk, das nie
# bezahlt wird, sperrte sonst den Beschenkten, bis der Betreiber es storniert.
EIGEN_LAUFENDE_ANDERE_STUFE = (
    "SELECT stufe, bis FROM mitglieder_spiegel "
    "WHERE spieler = :empfaenger AND stufe <> :stufe AND bis > :jetzt")

EIGEN_BESTELLTE_ANDERE_STUFE = (
    "SELECT o.stufe FROM bestellungen o LEFT JOIN bestellstand z ON z.nummer = o.nummer "
    "WHERE o.empfaenger = :empfaenger AND o.spieler = :ich AND o.art = 'mitgliedschaft' "
    "AND o.stufe <> :stufe AND (z.zustand IS NULL OR z.zustand IN ('eingegangen', 'bezahlt'))")

# Ist diese Nummer schon MEINE Bestellung? Dann war es dieselbe Übersicht, zweimal geschickt.
EIGEN_EIGENE_NUMMER = "SELECT nummer FROM bestellungen WHERE nummer = :nummer AND spieler = :ich"

EIGEN_LETZTE_MAIL = ("SELECT mail FROM bestellungen WHERE spieler = :ich "
                     "ORDER BY angelegt_am DESC, nummer DESC LIMIT :grenze")

EIGEN_EIGENE_BESTELLUNGEN = (
    "SELECT b.nummer, b.art, b.name, b.preis_cent, b.empfaenger, b.empfaenger_name, "
    "b.tage, b.angelegt_am, t.zustand, t.bezahlt_am, t.freigeschaltet_am "
    "FROM bestellungen b LEFT JOIN bestellstand t ON t.nummer = b.nummer "
    "WHERE b.spieler = :ich ORDER BY b.angelegt_am DESC, b.nummer DESC LIMIT :grenze")

# Der Kostenbalken: was im laufenden Monat BEZAHLT wurde, gleich welcher Art.
EIGEN_MONAT_BEZAHLT = (
    "SELECT COALESCE(SUM(b.preis_cent), 0) AS summe "
    "FROM bestellungen b JOIN bestellstand t ON t.nummer = b.nummer "
    "WHERE t.zustand IN ('bezahlt', 'freigeschaltet') "
    "AND t.bezahlt_am >= :von AND t.bezahlt_am < :bis")

EIGEN_QR = "SELECT qr_png, qr_geaendert_am FROM shop_einstellungen WHERE schluessel = 'shop'"

# Gilt diese Fassung gerade für neue Bestellungen? Für die Rechtstexte mit ?fassung= aus der
# Übersicht (seiten/shop.py _rechtstext) - je Fassung ein eigener Schlüssel im
# Zwischenspeicher.
EIGEN_GELTENDE_FASSUNG = ("SELECT fassung FROM shop_einstellungen "
                          "WHERE schluessel = 'shop' AND fassung = :fassung")

# Steht eine Bestellung unter dieser Fassung? Dann hat sie gegolten: Der Anlegesatz nimmt
# nur die Fassung aus shop_einstellungen. Für den Hinweis "gilt nicht mehr" derselben
# Rechtstexte; zurück kommt nur die Fassung selbst, keine Bestellung.
EIGEN_UNTER_FASSUNG_BESTELLT = ("SELECT fassung FROM bestellungen WHERE fassung = :fassung "
                                "LIMIT 1")

EIGEN_BESTELLUNG_ANLEGEN = (
    "INSERT INTO bestellungen (nummer, spieler, empfaenger, empfaenger_name, artikel, art, "
    "name, inhalt, preis_cent, goldmark, tage, stufe, rechte, mail, fassung, "
    "zustimmung_beginn, zustimmung_erloeschen, zustimmung_alter, angelegt_am) "
    "SELECT :nummer, :ich, :empfaenger, :empfaenger_name, s.artikel, s.art, s.name, "
    "s.inhalt, CASE WHEN s.art = 'kaffeekasse' THEN :betrag ELSE s.preis_cent END, "
    "s.goldmark, s.tage, s.stufe, s.rechte, :mail, e.fassung, :beginn, :erloeschen, "
    ":volljaehrig, :jetzt "
    "FROM shop_sortiment s JOIN shop_einstellungen e ON e.schluessel = 'shop' "
    "WHERE s.artikel = :artikel AND s.aktiv = 1 AND s.geaendert_am = :stand "
    "AND e.offen = 1 AND e.postfach_bereit = 1 "
    "AND e.fassung = :fassung AND e.fassung <> '' "
    "AND e.paypal_link = :paypal_link "
    "AND e.betreiber_name <> '' AND e.betreiber_anschrift <> '' AND e.betreiber_mail <> '' "
    "AND ((s.art <> 'kaffeekasse' AND s.preis_cent = :gezeigt) "
    "OR (s.art = 'kaffeekasse' AND :betrag = :gezeigt "
    "AND :betrag >= e.kaffee_min_cent AND :betrag <= e.kaffee_max_cent)) "
    "AND (s.verschenkbar = 1 OR :empfaenger = :ich) "
    "AND (s.art <> 'mitgliedschaft' OR (NOT EXISTS (SELECT m.spieler FROM mitglieder_spiegel m "
    "WHERE m.spieler = :empfaenger AND m.stufe <> s.stufe AND m.bis > :jetzt) "
    "AND NOT EXISTS (SELECT w.nummer FROM bestellungen w "
    "LEFT JOIN bestellstand y ON y.nummer = w.nummer "
    "WHERE w.empfaenger = :empfaenger AND w.spieler = :ich AND w.art = 'mitgliedschaft' "
    "AND w.stufe <> s.stufe "
    "AND (y.zustand IS NULL OR y.zustand IN ('eingegangen', 'bezahlt'))))) "
    "AND (SELECT COUNT(o.nummer) FROM bestellungen o "
    "LEFT JOIN bestellstand z ON z.nummer = o.nummer "
    "WHERE o.spieler = :ich AND (z.zustand IS NULL OR z.zustand = 'eingegangen')) "
    "< e.max_offene")

# Nur NIE bezahlte, stornierte Bestellungen: Eine bezahlte ist ein Beleg und bleibt, auch
# wenn sie danach storniert wurde (Aufbewahrung).
EIGEN_STORNIERTE_LOESCHEN = (
    "DELETE FROM bestellungen WHERE nummer IN (SELECT t.nummer FROM bestellstand t "
    "WHERE t.zustand = 'storniert' AND t.bezahlt_am IS NULL AND t.geaendert_am < :grenze)")

# 44m-n (Loeschweg 3a): Nach der Aufbewahrungspflicht (Paragraf 147 AO / 257 HGB) verliert
# eine BEZAHLTE Bestellung ihre Angaben zur Person: Kennungen, Name und Mail werden leer,
# in ihrer Erklaerung (Widerruf, Kuendigung) Name, Mail und Grund. Nummer, Artikel, Preis
# und Zeiten bleiben. Wann bezahlt wurde, steht in bestellstand (Schreiber: der Manager);
# die Grenze rechnet belege_grenze. Eine schon geleerte Zeile trifft kein Lauf erneut.
EIGEN_BELEGE_LEEREN = (
    "UPDATE bestellungen SET spieler = '', empfaenger = '', empfaenger_name = '', mail = '' "
    "WHERE (spieler <> '' OR empfaenger <> '' OR empfaenger_name <> '' OR mail <> '') "
    "AND nummer IN (SELECT t.nummer FROM bestellstand t "
    "WHERE t.bezahlt_am IS NOT NULL AND t.bezahlt_am < :grenze)")
EIGEN_ERKLAERUNGEN_LEEREN = (
    "UPDATE vertragserklaerungen SET name = '', mail = '', grund = '' "
    "WHERE (name <> '' OR mail <> '' OR grund <> '') "
    "AND nummer IN (SELECT t.nummer FROM bestellstand t "
    "WHERE t.bezahlt_am IS NOT NULL AND t.bezahlt_am < :grenze)")

# --- Sätze für den Besucher -----------------------------------------------------------------

SAETZE_ZU = {
    "nicht_eingerichtet": "Der Shop ist noch nicht eingerichtet.",
    "geschlossen": "Der Shop nimmt gerade keine Bestellungen an.",
    "fassung": ("Der Shop nimmt noch keine Bestellungen an: Die Vertragsbedingungen sind "
                "noch nicht in Kraft."),
    "einrichtung": "Der Shop nimmt noch keine Bestellungen an: Er ist noch nicht fertig "
                   "eingerichtet.",
}
SATZ_MAIL = ("Bitte gib eine gültige Mailadresse an – an sie gehen die Bestätigung und die "
             "Vertragsunterlagen.")
SATZ_BETRAG = "Bitte gib einen Betrag zwischen {min} und {max} an."
SATZ_PREIS = ("Der Preis hat sich gerade geändert – unten steht der aktuelle. Bitte prüf die "
              "Bestellung noch einmal.")
SATZ_NAME = "Ein Spielername besteht aus höchstens 16 Buchstaben, Ziffern oder Unterstrichen."
SATZ_UNBEKANNT = ("Diesen Spieler kennt der Server nicht – er muss mindestens einmal "
                  "auf dem Server gewesen sein.")
SATZ_KEIN_GESCHENK = "Diesen Artikel kann man nicht verschenken."
# Ein Spieler, der dem Abzeichen widersprochen hat (FMS_ABZEICHEN_AUSGEBLENDET), bekommt keine
# Mitgliedschaft geschenkt. Derselbe Satz für jedes solche Geschenk: ohne Stufe, Laufzeit und
# ohne, ob bei ihm eine läuft - er verrät nur, dass es an ihn nicht geht.
SATZ_KEIN_MITGLIED_GESCHENK = "An diesen Spieler lässt sich keine Mitgliedschaft verschenken."
SATZ_EMPFAENGER_ANDERS = ("Der Name gehört inzwischen einem anderen Spieler – bitte prüf den "
                          "Empfänger noch einmal.")
SATZ_FASSUNG_ANDERS = ("Die Vertragsbedingungen haben sich gerade geändert – bitte lies sie "
                       "und bestätige noch einmal.")
SATZ_ZUSTIMMUNG = "Bitte bestätige alle vier Punkte – erst dann lässt sich bestellen."
SATZ_RIEGEL = ("Die Bestellung ging nicht durch: Preis oder Angebot haben sich geändert, der "
               "Shop nimmt gerade nichts an, oder du hast schon zu viele offene Bestellungen. "
               "Unten steht der aktuelle Stand.")
SATZ_ARTIKEL = "Diesen Artikel gibt es nicht – oder nicht mehr."
# Der Stufenwechsel. Das Ende einer laufenden Mitgliedschaft nennt der Satz nur dem Spieler
# selbst: Beim Geschenk ist es eine Angabe aus dem Profil des Beschenkten (Datenschutz,
# Abschnitt 6). Bei einer bestellten ist {wer} "dich" oder der Name des Beschenkten.
SATZ_STUFE_LAEUFT = ("Bei dir läuft noch eine Mitgliedschaft der Stufe {stufe} bis {bis}. Eine "
                     "andere Stufe kannst du erst danach bestellen; dieselbe Stufe verlängert "
                     "sie.")
SATZ_STUFE_LAEUFT_GESCHENK = ("Für {name} läuft noch eine Mitgliedschaft der Stufe {stufe}. "
                              "Eine andere Stufe kannst du erst nach ihrem Ende bestellen; "
                              "dieselbe Stufe verlängert sie.")
SATZ_STUFE_BESTELLT = ("Du hast für {wer} schon eine Mitgliedschaft der Stufe {stufe} bestellt; "
                       "eine andere Stufe geht erst, wenn sie abgelaufen oder storniert ist.")
SATZ_NUMMER = ("Die Bestellung ließ sich nicht zuordnen – bitte prüf sie und bestätige noch "
               "einmal.")

# --- Formen ---------------------------------------------------------------------------------

MUSTER_ARTIKEL = re.compile(r"[A-Za-z0-9_.-]{1,32}")
MUSTER_NAME = re.compile(r"[A-Za-z0-9_]{1,16}")
MUSTER_KENNUNG = re.compile(r"[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
MUSTER_PREIS = re.compile(r"[0-9]{1,9}")
MUSTER_NUMMER = re.compile(re.escape(NUMMER_VORSILBE) + "[" + ALPHABET + "]{"
                           + str(NUMMER_ZEICHEN) + "}")
# Das Zeichen der Nummer (HMAC-SHA256 als Hex) und ihre Ausgabezeit in ganzen Sekunden.
MUSTER_ZEICHEN = re.compile(r"[0-9a-f]{64}")
MUSTER_AUSGABE = re.compile(r"[0-9]{1,12}")
# Der Stand eines Artikels im Formular: geaendert_am als naives UTC auf die Millisekunde,
# genau so, wie DATETIME(3) ihn führt.
MUSTER_STAND = re.compile(r"[0-9]{4}-[0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2}:[0-9]{2}\.[0-9]{3}")
MUSTER_BETRAG = re.compile(r"([0-9]{1,6})(?:[.,]([0-9]{1,2}))?")
# Bewusst eng: der übliche Teil vor dem at-Zeichen, Teile eines Rechnernamens, eine Endung
# aus Buchstaben. Leerraum, Anführungen, spitze Klammern und Steuerzeichen kommen nie durch.
MUSTER_MAIL = re.compile(r"[A-Za-z0-9._%+-]{1,64}" "@"
                         r"(?:[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?\.)+[A-Za-z]{2,63}")
MAIL_HOECHSTENS = 254
# Nur diese zwei Formen, der Name nur aus Buchstaben und Ziffern (Vertrag 5).
MUSTER_PAYPAL = re.compile(r"https://(?:paypal\.me|www\.paypal\.com/paypalme)/([A-Za-z0-9]{1,64})")


@dataclass(frozen=True)
class Oeffnung:
    offen: bool
    grund: str                 # "" wenn offen, sonst ein Schlüssel von SAETZE_ZU
    fassung: str               # die geltende Fassung - "" ohne freigegebene
    paypal: str | None         # der Name hinter dem PayPal-Link, None ohne gültigen

    @property
    def satz(self) -> str:
        return SAETZE_ZU.get(self.grund, "")


@dataclass(frozen=True)
class Angaben:
    """Was der Käufer eingegeben hat - geprüft."""
    artikel: str
    gezeigt: int               # der Preis, den er gesehen hat (bei der Kaffeekasse sein Betrag)
    betrag: int                # bei der Kaffeekasse der Betrag, sonst 0
    empfaenger_name: str       # "" heißt: für mich
    mail: str


def _zahl(wert: Any) -> int:
    try:
        return int(wert or 0)
    except (TypeError, ValueError):
        return 0


def paypal_name(link: Any) -> str | None:
    """Der Name hinter einem PayPal-Link nach Muster - sonst None."""
    treffer = MUSTER_PAYPAL.fullmatch(str(link or ""))
    return treffer.group(1) if treffer else None


def betrag_text(cent: int) -> str:
    """Ein Betrag für den PayPal-Link: "10" oder "10.50"."""
    euro, rest = divmod(int(cent), 100)
    return str(euro) if rest == 0 else str(euro) + "." + str(rest).zfill(2)


def zahllink(name: str, cent: int) -> str:
    """``https://paypal.me/<name>/<betrag>EUR`` - aus dem GEPRÜFTEN Namen gebaut."""
    if not re.fullmatch(r"[A-Za-z0-9]{1,64}", name or ""):
        raise ValueError("kein PayPal-Name")
    return "https://paypal.me/" + name + "/" + betrag_text(cent) + "EUR"


def pruefe_offen(zeile: Mapping[str, Any] | None, recht_ordner: Any) -> Oeffnung:
    """Ist der Shop offen? Die EINE Stelle - für den Knopf und für die Annahme."""
    if zeile is None:
        return Oeffnung(False, "nicht_eingerichtet", "", None)
    fassung = str(zeile.get("fassung") or "")
    gilt = fassung_gilt(fassung, recht_ordner)
    name = paypal_name(zeile.get("paypal_link"))
    betreiber = all(str(zeile.get(spalte) or "").strip()
                    for spalte in ("betreiber_name", "betreiber_anschrift", "betreiber_mail"))
    if _zahl(zeile.get("offen")) != 1:
        grund = "geschlossen"
    elif not gilt:
        grund = "fassung"
    elif _zahl(zeile.get("postfach_bereit")) != 1 or name is None or not betreiber:
        grund = "einrichtung"
    else:
        grund = ""
    return Oeffnung(offen=grund == "", grund=grund, fassung=fassung if gilt else "",
                    paypal=name)


def neue_nummer() -> str:
    return NUMMER_VORSILBE + "".join(secrets.choice(ALPHABET) for _ in range(NUMMER_ZEICHEN))


def pruefe_nummer(text: str) -> str | None:
    """Die Nummer aus der Übersicht - nur in der Form, die ``neue_nummer`` zieht."""
    return text if MUSTER_NUMMER.fullmatch(text or "") else None


def nummernzeichen(schluessel: bytes, *, ich: str, nummer: str, ausgabe: int) -> str:
    """Das Zeichen, mit dem die Übersicht eine Nummer ausgibt: HMAC-SHA256 über
    ``ich|nummer|ausgabe`` mit dem Schlüssel des Laufs (``Laufzeit.schluessel``)."""
    text = ich + "|" + nummer + "|" + str(ausgabe)
    return hmac.new(schluessel, text.encode("utf-8"), hashlib.sha256).hexdigest()


def pruefe_zeichen(schluessel: bytes, *, ich: str, nummer: str, ausgabe: str, zeichen: str,
                   jetzt: datetime) -> bool:
    """Hat die Seite DIESEM Spieler diese Nummer ausgegeben, und ist das höchstens
    ``NUMMER_GILT`` her? Fehlt ein Feld, ist es verdorben oder aus der Zukunft: nein."""
    if not MUSTER_AUSGABE.fullmatch(ausgabe or "") or not MUSTER_ZEICHEN.fullmatch(zeichen or ""):
        return False
    erwartet = nummernzeichen(schluessel, ich=ich, nummer=nummer, ausgabe=int(ausgabe))
    if not hmac.compare_digest(erwartet, zeichen):
        return False
    alter = ganze_sekunden(jetzt) - int(ausgabe)
    return 0 <= alter <= NUMMER_GILT.total_seconds()


def stand_text(wert: Any) -> str:
    """``geaendert_am`` eines Artikels für das Feld ``stand`` - "" ohne Zeitpunkt."""
    if not isinstance(wert, datetime):
        return ""
    naiv = fuer_datenbank(wert) if wert.tzinfo is not None else wert
    return naiv.isoformat(sep=" ", timespec="milliseconds")


def stand_aus(text: str) -> datetime | None:
    """Das Feld ``stand`` zurück als naives UTC - der Wert, den der Satz mit ``geaendert_am``
    vergleicht. Als Zeitpunkt (nicht als Text) vergleicht er in MariaDB wie in SQLite exakt."""
    if not MUSTER_STAND.fullmatch(text or ""):
        return None
    try:
        return datetime.strptime(text, "%Y-%m-%d %H:%M:%S.%f")
    except ValueError:
        return None


def cent_aus(text: str) -> int | None:
    """"5", "5,5", "5.50" -> Cent; alles andere None."""
    treffer = MUSTER_BETRAG.fullmatch((text or "").strip())
    if not treffer:
        return None
    nachkomma = (treffer.group(2) or "").ljust(2, "0")
    return int(treffer.group(1)) * 100 + int(nachkomma or "0")


def pruefe_mail(text: str) -> str | None:
    mail = (text or "").strip()
    if len(mail) > MAIL_HOECHSTENS or not MUSTER_MAIL.fullmatch(mail):
        return None
    return mail


def pruefe_angaben(form: Mapping[str, str], artikel: Mapping[str, Any],
                   einstellungen: Mapping[str, Any]) -> tuple[Angaben | None, str]:
    """Jedes Feld serverseitig: Länge, Zeichen, Mailform, Betrag in den Grenzen. Gibt die
    Angaben - oder None und den Satz, warum nicht."""
    mail = pruefe_mail(form.get("mail", ""))
    if mail is None:
        return None, SATZ_MAIL
    name = (form.get("empfaenger_name") or "").strip()
    if name:
        if not MUSTER_NAME.fullmatch(name):
            return None, SATZ_NAME
        if _zahl(artikel.get("verschenkbar")) != 1:
            return None, SATZ_KEIN_GESCHENK
    if artikel.get("art") == KAFFEEKASSE:
        unten = _zahl(einstellungen.get("kaffee_min_cent"))
        oben = _zahl(einstellungen.get("kaffee_max_cent"))
        betrag = cent_aus(form.get("betrag", ""))
        if betrag is None or betrag < unten or betrag > oben or betrag <= 0:
            return None, SATZ_BETRAG.format(min=euro(unten), max=euro(oben))
        return Angaben(str(artikel["artikel"]), betrag, betrag, name, mail), ""
    preis = (form.get("preis") or "").strip()
    if not MUSTER_PREIS.fullmatch(preis) or int(preis) != _zahl(artikel.get("preis_cent")):
        return None, SATZ_PREIS
    return Angaben(str(artikel["artikel"]), int(preis), 0, name, mail), ""


# --- Lesen ----------------------------------------------------------------------------------

def lies_einstellungen(leser: Any) -> dict[str, Any] | None:
    zeilen = leser.frage_eigen(EIGEN_SHOP_EINSTELLUNGEN, {}, grenze=1)
    return zeilen[0] if zeilen else None


def lies_sortiment(leser: Any) -> list[dict[str, Any]]:
    return [_artikel(z) for z in leser.frage_eigen(
        EIGEN_SORTIMENT, {"grenze": SORTIMENT_HOECHSTENS}, grenze=SORTIMENT_HOECHSTENS)]


def lies_artikel(quelle: Quelle, artikel: str) -> dict[str, Any] | None:
    if not MUSTER_ARTIKEL.fullmatch(artikel or ""):
        return None
    zeilen = quelle.frage_eigen(EIGEN_ARTIKEL, {"artikel": artikel}, grenze=1)
    return _artikel(zeilen[0]) if zeilen else None


def _artikel(zeile: Mapping[str, Any]) -> dict[str, Any]:
    return {
        "artikel": str(zeile.get("artikel") or ""),
        "art": str(zeile.get("art") or ""),
        "name": str(zeile.get("name") or ""),
        "inhalt": str(zeile.get("inhalt") or ""),
        "preis_cent": _zahl(zeile.get("preis_cent")),
        "goldmark": _zahl(zeile.get("goldmark")),
        "tage": _zahl(zeile.get("tage")),
        "stufe": str(zeile.get("stufe") or ""),
        "verschenkbar": _zahl(zeile.get("verschenkbar")),
        "stand": stand_text(zeile.get("geaendert_am")),
    }


def andere_stufe(quelle: Quelle, *, ich: str, empfaenger: str, stufe: str,
                 jetzt: datetime) -> tuple[str, datetime | None] | None:
    """Der Stufenwechsel vorab: ``(stufe, bis)`` einer laufenden Mitgliedschaft einer ANDEREN
    Stufe des Empfängers, ``(stufe, None)`` für eine von MIR bestellte, noch nicht
    freigeschaltete - sonst None. Den Riegel selbst trägt der Anlegesatz."""
    zeilen = quelle.frage_eigen(EIGEN_LAUFENDE_ANDERE_STUFE,
                                {"empfaenger": empfaenger, "stufe": stufe,
                                 "jetzt": fuer_datenbank(jetzt)}, grenze=1)
    if zeilen:
        return str(zeilen[0].get("stufe") or ""), zeilen[0].get("bis")
    zeilen = quelle.frage_eigen(EIGEN_BESTELLTE_ANDERE_STUFE,
                                {"empfaenger": empfaenger, "ich": ich, "stufe": stufe}, grenze=1)
    if zeilen:
        return str(zeilen[0].get("stufe") or ""), None
    return None


def satz_stufenwechsel(*, stufe: str, bis: str, name: str) -> str:
    """Der freundliche Satz zum Stufenwechsel. ``name`` nur beim Geschenk, ``bis`` nur bei
    einer laufenden Mitgliedschaft (bei einer bestellten gibt es noch kein Ende). Beim
    Geschenk bleibt das Ende ungenannt."""
    if bis:
        if name:
            return SATZ_STUFE_LAEUFT_GESCHENK.format(name=name, stufe=stufe)
        return SATZ_STUFE_LAEUFT.format(stufe=stufe, bis=bis)
    return SATZ_STUFE_BESTELLT.format(wer=name or "dich", stufe=stufe)


def letzte_mail(quelle: Quelle, ich: str) -> str:
    """Die Mail der letzten eigenen Bestellung - für die Vorbelegung."""
    zeilen = quelle.frage_eigen(EIGEN_LETZTE_MAIL, {"ich": ich, "grenze": 1}, grenze=1)
    return str(zeilen[0].get("mail") or "") if zeilen else ""


def eigene_bestellungen(quelle: Quelle, ich: str) -> tuple[list[dict[str, Any]], bool]:
    """Die eigenen Bestellungen, neueste zuerst, und ob die Liste gekürzt ist."""
    grenze = LISTE + 1
    zeilen = quelle.frage_eigen(EIGEN_EIGENE_BESTELLUNGEN, {"ich": ich, "grenze": grenze},
                                grenze=grenze)
    liste = []
    for z in zeilen[:LISTE]:
        zustand = str(z.get("zustand") or "")
        liste.append({
            "nummer": str(z.get("nummer") or ""),
            "art": str(z.get("art") or ""),
            "name": str(z.get("name") or ""),
            "preis_cent": _zahl(z.get("preis_cent")),
            "tage": _zahl(z.get("tage")),
            "geschenk": str(z.get("empfaenger") or "") != ich,
            "empfaenger_name": str(z.get("empfaenger_name") or ""),
            "angelegt_am": z.get("angelegt_am"),
            "zustand": zustand,
            "stand": STAND_WORTE.get(zustand, zustand),
            "zu_zahlen": zustand in ("",) + OFFENE_ZUSTAENDE,
        })
    return liste, len(zeilen) > LISTE


def monatsgrenzen(jetzt: datetime, zone: ZoneInfo) -> tuple[datetime, datetime]:
    """Anfang dieses und des nächsten Monats in der Zone - als naives UTC."""
    ort = jetzt.astimezone(zone)
    anfang = datetime(ort.year, ort.month, 1, tzinfo=zone)
    folge = datetime(ort.year + (1 if ort.month == 12 else 0), ort.month % 12 + 1, 1,
                     tzinfo=zone)
    return fuer_datenbank(anfang), fuer_datenbank(folge)


def kostenbalken(leser: Any, einstellungen: Mapping[str, Any] | None, *, jetzt: datetime,
                 zone: ZoneInfo) -> int | None:
    """Wie viel Prozent der Monatskosten im laufenden Monat bezahlt sind - gekappt bei 100.
    None ohne Monatskosten."""
    kosten = _zahl((einstellungen or {}).get("monatskosten_cent"))
    if kosten <= 0:
        return None
    von, bis = monatsgrenzen(jetzt, zone)
    zeilen = leser.frage_eigen(EIGEN_MONAT_BEZAHLT, {"von": von, "bis": bis}, grenze=1)
    summe = _zahl(zeilen[0].get("summe")) if zeilen else 0
    return min(100, max(0, summe * 100 // kosten))


def ist_geltende_fassung(leser: Any, fassung: str) -> bool:
    """Steht genau diese Fassung in shop_einstellungen? Nur nach einer gültigen fragen
    (``rechtstexte.fassung_gilt``) - jeder Wert ist ein Schlüssel im Zwischenspeicher."""
    return bool(leser.frage_eigen(EIGEN_GELTENDE_FASSUNG, {"fassung": fassung}, grenze=1))


def unter_fassung_bestellt(leser: Any, fassung: str) -> bool:
    """Wurde unter genau dieser Fassung schon bestellt - hat sie also gegolten? Wie
    ``ist_geltende_fassung`` nur nach einer gültigen fragen."""
    return bool(leser.frage_eigen(EIGEN_UNTER_FASSUNG_BESTELLT, {"fassung": fassung},
                                  grenze=1))


def qr_bild(leser: Any) -> tuple[bytes, str] | None:
    """Das QR-Bild und sein ETag - nur, wenn es mit den Magic Bytes von PNG beginnt. Die
    Route reicht den Zwischenspeicher herein (``Laufzeit.oeffentlich``)."""
    zeilen = leser.frage_eigen(EIGEN_QR, {}, grenze=1)
    if not zeilen:
        return None
    roh = zeilen[0].get("qr_png")
    if isinstance(roh, memoryview):
        roh = roh.tobytes()
    if not isinstance(roh, (bytes, bytearray)) or not bytes(roh).startswith(PNG_KOPF):
        return None
    daten = bytes(roh)
    return daten, '"' + hashlib.sha256(daten).hexdigest()[:32] + '"'


# --- Schreiben ------------------------------------------------------------------------------

def lege_an(quelle: Quelle, *, ich: str, angaben: Angaben, empfaenger: str,
            empfaenger_name: str, fassung: str, paypal_link: str, jetzt: datetime,
            nummer: str, stand: datetime) -> str | None:
    """Legt die Bestellung mit EINEM Satz an - mit der Nummer aus der Übersicht und nur im
    gezeigten Stand des Artikels. Gibt die Nummer - oder None, wenn ein Riegel griff.

    Ist die Nummer schon MEINE Bestellung (dieselbe Übersicht zweimal abgeschickt), kommt
    keine zweite Zeile: Die Nummer kommt zurück, als wäre angelegt. Das gilt auch, wenn der
    zweite Versuch an einem Riegel hängt (etwa der Grenze offener Bestellungen, die die erste
    gerade gefüllt hat). Gehört sie einem anderen, wird EINMAL neu gezogen; ein zweites
    Doppelt geht als DatenFehler an den Aufrufer."""
    werte: dict[str, Any] = {
        "ich": ich,
        "empfaenger": empfaenger,
        "empfaenger_name": empfaenger_name,
        "artikel": angaben.artikel,
        "gezeigt": angaben.gezeigt,
        "betrag": angaben.betrag,
        "mail": angaben.mail,
        "fassung": fassung,
        "paypal_link": paypal_link,
        # Die Route lässt nur mit allen vier Bestätigungen hierher.
        "beginn": 1,
        "erloeschen": 1,
        "volljaehrig": 1,
        "jetzt": fuer_datenbank(jetzt),
        "stand": stand,
        "nummer": nummer,
    }
    try:
        anzahl = quelle.schreibe_eigen(EIGEN_BESTELLUNG_ANLEGEN, werte)
    except Doppelt:
        anzahl = None
    if anzahl == 1:
        return nummer
    if quelle.frage_eigen(EIGEN_EIGENE_NUMMER, {"nummer": nummer, "ich": ich}, grenze=1):
        return nummer
    if anzahl is not None:
        return None
    # Die Nummer gehört einem anderen: einmal neu ziehen.
    werte["nummer"] = neue_nummer()
    anzahl = quelle.schreibe_eigen(EIGEN_BESTELLUNG_ANLEGEN, werte)
    return str(werte["nummer"]) if anzahl == 1 else None


def raeume_stornierte_auf(quelle: Quelle, uhr: Uhr, tage: int) -> int:
    """Löscht die nie bezahlten Bestellungen, die länger als ``tage`` storniert sind. Ruft
    der Takt (``aufraeumen.py``) - der einzige Weg dieser Frist."""
    grenze = fuer_datenbank(uhr()) - timedelta(days=tage)
    return quelle.schreibe_eigen(EIGEN_STORNIERTE_LOESCHEN, {"grenze": grenze})


def belege_grenze(jetzt: datetime, jahre: int) -> datetime:
    """Wer VOR diesem Zeitpunkt bezahlt hat, dessen Aufbewahrung ist um (44m-n).

    Die Frist beginnt mit dem Ende des Jahres der Zahlung und dauert ``jahre`` volle Jahre:
    bezahlt 2026, aufzubewahren bis Ende 2036, frei ab dem 1.1.2037. Gerechnet in UTC; der
    eine Tag Abzug faengt den Jahreswechsel der Ortszeit ab - eine Zahlung vom 31.12. (UTC)
    wartet ein Jahr laenger, keine geht zu frueh. Dieselbe Regel steht im Manager
    (``shop_service.belege_grenze``); tests/test_shop_belegfrist_m44.py haelt beide gleich."""
    return datetime(jetzt.year - jahre, 1, 1, tzinfo=jetzt.tzinfo) - timedelta(days=1)


def leere_alte_belege(quelle: Quelle, uhr: Uhr, jahre: int) -> int:
    """Leert die Angaben zur Person in bezahlten Bestellungen nach der Aufbewahrung und
    in ihren Erklaerungen. Ruft der Takt (``aufraeumen.py``) - der einzige Weg dieser
    Frist. ``jahre`` 0 heisst aus (etwa waehrend einer Pruefung des Finanzamts)."""
    if jahre <= 0:
        return 0
    grenze = fuer_datenbank(belege_grenze(uhr(), jahre))
    anzahl = quelle.schreibe_eigen(EIGEN_BELEGE_LEEREN, {"grenze": grenze})
    quelle.schreibe_eigen(EIGEN_ERKLAERUNGEN_LEEREN, {"grenze": grenze})
    return anzahl
