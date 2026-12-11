"""Anhaenge fuer den KI-Assistenten: Bilder und Links (TODO "bilder und links einlesen").

**Bilder** kommen aus dem Browser (hochgeladen oder eingefuegt) als Base64. Geglaubt wird
davon nichts: die Art steht in den ersten Bytes, nicht im mitgeschickten Typ, und Groesse
und Zahl sind gedeckelt. Hinaus gehen sie als ``image``-Block mit Base64-Quelle - nie als
URL, sonst holte der Anbieter eine Adresse, die der Manager nicht geprueft hat.

**Links** liest der MANAGER, nicht das Modell, und nur die, die der Nutzer selbst in seine
Nachricht geschrieben hat. Ein Werkzeug "Link lesen" waere bequemer, aber gefaehrlich:
Eine Logzeile oder eine gelesene Seite koennte das Modell dazu bringen, eine Adresse wie
``https://boese.example/?q=<Konfiguration>`` aufzurufen - ein Abfluss von Serverdaten, an
dem keine Rechtepruefung etwas aendert.

Abwehr gegen SSRF (der Manager steht im Heimnetz, neben NAS, Router und Datenbank):

* nur ``http``/``https`` auf den Standardports 80 und 443, keine Zugangsdaten in der URL;
* JEDE aufgeloeste Adresse muss oeffentlich sein (``is_global``, auch die IPv4 hinter
  einer ``::ffff:``-Adresse) - sonst wird gar nicht verbunden;
* verbunden wird mit genau der GEPRUEFTEN Adresse, nicht mit dem Namen. Sonst koennte
  ein DNS-Eintrag zwischen Pruefung und Verbindung auf 127.0.0.1 umspringen
  (DNS-Rebinding). TLS prueft trotzdem das Zertifikat des Namens (SNI);
* keine Umgebungs-Proxys (``http.client`` kennt keine) und keine automatische
  Weiterleitung: jede der hoechstens drei Weiterleitungen wird neu geprueft;
* hoechstens 2 MB, hoechstens 10 Sekunden insgesamt - auch gegen eine Gegenstelle, die
  Byte fuer Byte troepfelt (ein Waechter kappt die Verbindung bei Fristende);
* fremde Inhaltsarten (Archive, Programme, Videos) werden abgelehnt, ohne sie zu laden.

Nicht geholt werden Links im ERGEBNISTEIL eines Folgezugs (zwischen ERGEBNIS_ANFANG und
ERGEBNIS_ENDE): Dort steht Konsolenausgabe, also auch Spieler-Chat. Ein Spieler koennte
sonst eine Seite unterschieben, die der Manager im Namen des Nutzers abruft.
"""

from __future__ import annotations

import base64
import binascii
import http.client
import ipaddress
import re
import socket
import ssl
import threading
import time
from html.parser import HTMLParser
from urllib.parse import quote, urljoin, urlsplit

# ------------------------------------------------------------------------ Bilder

# Was die Messages-API annimmt. Andere Arten (BMP, TIFF, SVG) lehnt sie ab - lieber hier
# mit einer verstaendlichen Meldung als dort mit einem 400.
BILD_ARTEN = ("image/png", "image/jpeg", "image/gif", "image/webp")
MAX_BILDER = 4
# Die API nimmt hoechstens 5 MB je Bild in Base64 an; Base64 ist ein Drittel groesser.
MAX_BILD_BYTES = 3_750_000


class AnhangFehler(ValueError):
    """Ein Anhang ist unbrauchbar. Die Meldung ist fuer den Nutzer."""


def bildart(daten: bytes) -> str | None:
    """Die Bildart aus den ersten Bytes - nicht aus Dateiname oder mitgeschicktem Typ."""
    if daten.startswith(b"\x89PNG\r\n\x1a\n"):
        return "image/png"
    if daten.startswith(b"\xff\xd8\xff"):
        return "image/jpeg"
    if daten[:6] in (b"GIF87a", b"GIF89a"):
        return "image/gif"
    if len(daten) >= 12 and daten[:4] == b"RIFF" and daten[8:12] == b"WEBP":
        return "image/webp"
    return None


def bild_block(daten: bytes) -> dict:
    """Ein gepruefter ``image``-Block. Wirft AnhangFehler."""
    if not daten:
        raise AnhangFehler("Das Bild ist leer.")
    if len(daten) > MAX_BILD_BYTES:
        raise AnhangFehler(f"Das Bild ist zu gross ({len(daten) // 1024} KB, hoechstens "
                           f"{MAX_BILD_BYTES // 1024} KB).")
    art = bildart(daten)
    if art is None:
        raise AnhangFehler("Das ist kein PNG-, JPEG-, GIF- oder WebP-Bild.")
    return {"type": "image", "source": {
        "type": "base64", "media_type": art,
        "data": base64.standard_b64encode(daten).decode("ascii")}}


def pruefe_bilder(roh) -> list[dict]:
    """Bilder aus dem Browser pruefen. Rueckgabe: ``image``-Bloecke. Wirft AnhangFehler.

    ``roh`` ist eine Liste aus ``{"name": ..., "daten": "<base64 oder data:-URL>"}``.
    """
    if not roh:
        return []
    if not isinstance(roh, list):
        raise AnhangFehler("Die Bilder kamen in einer unbekannten Form an.")
    if len(roh) > MAX_BILDER:
        raise AnhangFehler(f"Hoechstens {MAX_BILDER} Bilder je Nachricht.")
    bloecke = []
    for eintrag in roh:
        text = str((eintrag or {}).get("daten") if isinstance(eintrag, dict)
                   else eintrag or "")
        if text.startswith("data:"):
            text = text.split(",", 1)[-1]
        # Vor dem Dekodieren deckeln: 4/3 der Hoechstgroesse plus Rand.
        if len(text) > MAX_BILD_BYTES * 4 // 3 + 16:
            raise AnhangFehler(f"Ein Bild ist zu gross (hoechstens "
                               f"{MAX_BILD_BYTES // 1024} KB).")
        try:
            daten = base64.b64decode(text, validate=True)
        except (binascii.Error, ValueError):
            raise AnhangFehler("Ein Bild liess sich nicht lesen.") from None
        bloecke.append(bild_block(daten))
    return bloecke


# ------------------------------------------------------------------------- Links

MAX_LINKS = 3
MAX_LINK_BYTES = 2_000_000
LINK_ZEITLIMIT = 10.0
MAX_WEITERLEITUNGEN = 3
MAX_LINK_ZEICHEN = 30_000
ERLAUBTE_PORTS = {"http": 80, "https": 443}
_KENNUNG = "MC-Server-Manager-KI/1.0 (+Link auf Wunsch eines Nutzers)"

# Eine URL endet am ersten Leerraum oder an Zeichen, die in Fliesstext um sie herum stehen.
_LINK_MUSTER = re.compile(r"""https?://[^\s<>"'`\]\[{}|\\^]+""", re.IGNORECASE)

# Rahmen um Konsolenausgabe in einem Folgezug (die Seite setzt sie). Links darin hat nicht
# der Nutzer geschrieben. Eckige Klammern beenden im Muster oben jede URL.
ERGEBNIS_ANFANG = "[Ergebnis-Anfang]"
ERGEBNIS_ENDE = "[Ergebnis-Ende]"

# Zeichen, die im Pfad und in der Query unkodiert bleiben duerfen (``%`` auch, damit schon
# kodierte Adressen nicht doppelt kodiert werden).
_URL_SICHER = "/%?=&:@!$'()*+,;~-._"

_TEXT_ARTEN = ("text/html", "application/xhtml+xml", "text/plain", "text/markdown",
               "application/json", "text/xml", "application/xml", "text/csv",
               "application/x-yaml", "application/yaml", "text/yaml", "application/toml")


def ohne_ergebnisteil(text: str) -> str:
    """Den Text ohne den Ergebnisteil eines Folgezugs.

    Vom ERSTEN Anfang bis zum LETZTEN Ende: Ein Spieler, der selbst ein Ende-Zeichen in
    den Chat schreibt, kommt so nicht aus dem Rahmen heraus. Fehlt das Ende (gekuerzt),
    zaehlt alles ab dem Anfang als Ergebnis.
    """
    text = text or ""
    anfang = text.find(ERGEBNIS_ANFANG)
    if anfang < 0:
        return text
    ende = text.rfind(ERGEBNIS_ENDE)
    if ende < anfang:
        return text[:anfang]
    return text[:anfang] + " " + text[ende + len(ERGEBNIS_ENDE):]


def finde_links(text: str) -> list[str]:
    """Die Links in einer Nachricht, ohne Doppelte, hoechstens MAX_LINKS.

    Links im Ergebnisteil eines Folgezugs zaehlen nicht (siehe ohne_ergebnisteil).
    """
    gefunden: list[str] = []
    for treffer in _LINK_MUSTER.findall(ohne_ergebnisteil(text)):
        url = treffer.rstrip(".,;:!?)")
        if url not in gefunden:
            gefunden.append(url)
    return gefunden[:MAX_LINKS]


def _aufloesen(host: str, port: int) -> list[str]:
    """Hier ersetzbar fuer Tests; im Betrieb das System-DNS."""
    return [info[4][0] for info in socket.getaddrinfo(host, port, type=socket.SOCK_STREAM)]


def _ist_oeffentlich(adresse: str) -> bool:
    try:
        ip = ipaddress.ip_address(adresse.split("%", 1)[0])
    except ValueError:
        return False
    if isinstance(ip, ipaddress.IPv6Address):
        for innen in (ip.ipv4_mapped, ip.sixtofour):
            if innen is not None and not _ist_oeffentlich(str(innen)):
                return False
    return bool(ip.is_global) and not ip.is_multicast and not ip.is_reserved


def _pruefe_url(url: str) -> tuple[str, str, int, str]:
    """(Schema, Host, Port, Pfad) einer erlaubten URL. Wirft AnhangFehler."""
    try:
        teile = urlsplit(url)
        port = teile.port
    except ValueError:
        raise AnhangFehler("Die Adresse ist ungueltig.") from None
    schema = (teile.scheme or "").lower()
    if schema not in ERLAUBTE_PORTS:
        raise AnhangFehler("Nur http- und https-Adressen werden gelesen.")
    if teile.username or teile.password or "@" in (teile.netloc or ""):
        raise AnhangFehler("Adressen mit Zugangsdaten werden nicht gelesen.")
    host = (teile.hostname or "").strip().rstrip(".")
    if not host:
        raise AnhangFehler("Die Adresse nennt keinen Rechner.")
    try:
        # Umlaut-Domains (IDN) in ASCII-Form: so gehen Host-Kopf, SNI und DNS gleich.
        host = host.encode("idna").decode("ascii")
    except UnicodeError:
        raise AnhangFehler("Der Rechnername ist ungueltig.") from None
    if port is not None and port != ERLAUBTE_PORTS[schema]:
        raise AnhangFehler("Gelesen werden nur Adressen auf den Standardports 80 und 443.")
    # http.client nimmt nur ASCII - ein Umlaut im Pfad (de.wikipedia.org/wiki/Muell mit
    # ue) liesse sonst einen UnicodeError bis in die Route durchschlagen.
    pfad = quote(teile.path or "/", safe=_URL_SICHER)
    if teile.query:
        pfad += "?" + quote(teile.query, safe=_URL_SICHER)
    return schema, host, ERLAUBTE_PORTS[schema], pfad


def _geprueft_aufloesen(host: str, port: int) -> str:
    """Die Adresse, mit der verbunden werden darf. Wirft AnhangFehler.

    ALLE Antworten muessen oeffentlich sein, nicht nur die erste: sonst haenge es vom
    Zufall der Reihenfolge ab, ob eine interne Adresse benutzt wird.
    """
    try:
        adressen = _aufloesen(host, port)
    except (OSError, UnicodeError):
        raise AnhangFehler(f"Der Rechner '{host}' ist nicht bekannt.") from None
    if not adressen:
        raise AnhangFehler(f"Der Rechner '{host}' ist nicht bekannt.")
    if not all(_ist_oeffentlich(a) for a in adressen):
        raise AnhangFehler("Adressen im eigenen Netz (Heimnetz, localhost, NAS) werden "
                           "nicht gelesen.")
    return adressen[0]


class _FesteVerbindung(http.client.HTTPConnection):
    """HTTP zu einer FESTEN, vorher geprueften Adresse; Host-Kopf bleibt der Name."""

    def __init__(self, host: str, port: int, ip: str, timeout: float):
        super().__init__(host, port, timeout=timeout)
        self._ziel_ip = ip

    def connect(self):  # noqa: D102
        self.sock = socket.create_connection((self._ziel_ip, self.port), self.timeout)


class _FesteTlsVerbindung(http.client.HTTPSConnection):
    """HTTPS zu einer festen Adresse - das Zertifikat wird gegen den NAMEN geprueft."""

    def __init__(self, host: str, port: int, ip: str, timeout: float):
        super().__init__(host, port, timeout=timeout, context=ssl.create_default_context())
        self._ziel_ip = ip

    def connect(self):  # noqa: D102
        roh = socket.create_connection((self._ziel_ip, self.port), self.timeout)
        # Erst die Verbindung festhalten, dann der Handschlag: so kann der Waechter in
        # _hole_einmal auch einen troepfelnden Handschlag kappen.
        self.sock = self._context.wrap_socket(roh, server_hostname=self.host,
                                              do_handshake_on_connect=False)
        self.sock.do_handshake()


def _art(kopf: dict) -> str:
    return (kopf.get("content-type") or "").split(";", 1)[0].strip().lower()


def _art_erlaubt(art: str) -> bool:
    """Seiten, Texte und Bilder. Ohne Angabe wird nach dem Laden geschnueffelt."""
    return (not art or art.startswith("image/") or art.startswith("text/")
            or art in _TEXT_ARTEN)


def _art_abgelehnt(art: str) -> AnhangFehler:
    return AnhangFehler(f"Inhalte der Art '{art}' werden nicht eingelesen (nur Seiten, "
                        f"Texte und Bilder).")


def _kappen(verbindung, abgelaufen: threading.Event) -> None:
    """Waechter bei Fristende: die Verbindung hart schliessen.

    Ein Socket-Timeout allein reicht nicht - er beginnt mit jedem empfangenen Byte neu.
    ``shutdown`` (nicht nur ``close``) weckt auch ein ``recv`` in einem anderen Faden.
    Beim TLS-Socket die Methode der Basisklasse, sonst raeumte SSLSocket erst sein
    TLS-Objekt ab, waehrend der andere Faden noch darin liest.
    """
    abgelaufen.set()
    sock = getattr(verbindung, "sock", None)
    if sock is None:
        return
    try:
        socket.socket.shutdown(sock, socket.SHUT_RDWR)
    except (OSError, TypeError, ValueError):
        pass


def _hole_einmal(schema: str, host: str, port: int, pfad: str, ip: str,
                 frist: float) -> tuple[int, dict, bytes, bool]:
    """Ein GET ohne Weiterleitung. Rueckgabe: (Status, Kopf, Daten, abgeschnitten)."""
    rest = max(0.5, frist - time.monotonic())
    klasse = _FesteTlsVerbindung if schema == "https" else _FesteVerbindung
    verbindung = klasse(host, port, ip, timeout=min(rest, LINK_ZEITLIMIT))
    abgelaufen = threading.Event()
    zu_spaet = AnhangFehler(f"Die Seite hat laenger als {LINK_ZEITLIMIT:.0f} Sekunden "
                            f"gebraucht.")
    waechter = threading.Timer(rest, _kappen, args=(verbindung, abgelaufen))
    waechter.daemon = True
    waechter.start()
    try:
        verbindung.request("GET", pfad, headers={
            "User-Agent": _KENNUNG, "Accept-Encoding": "identity",
            "Accept": "text/html,text/plain,application/json,image/*;q=0.8,*/*;q=0.1"})
        antwort = verbindung.getresponse()
        if abgelaufen.is_set():
            raise zu_spaet
        kopf = {k.lower(): v for k, v in antwort.getheaders()}
        if 300 <= antwort.status < 400:
            return antwort.status, kopf, b"", False
        art = _art(kopf)
        if 200 <= antwort.status < 300 and not _art_erlaubt(art) \
                and art != "application/octet-stream":
            # Vor dem Koerper: ein Link auf eine .jar oder ein Video laedt nichts.
            raise _art_abgelehnt(art)
        try:
            angekuendigt = int(kopf.get("content-length") or 0)
        except ValueError:
            angekuendigt = 0
        if angekuendigt > MAX_LINK_BYTES * 5:
            raise AnhangFehler("Die Seite ist zu gross, um sie einzulesen.")
        daten = bytearray()
        abgeschnitten = False
        while True:
            rest = frist - time.monotonic()
            if rest <= 0 or abgelaufen.is_set():
                raise zu_spaet
            sock = getattr(verbindung, "sock", None)
            if sock is not None:
                sock.settimeout(max(0.1, rest))
            # read1: hoechstens EIN Empfang je Aufruf. read(n) wartete, bis n Bytes da
            # sind - bei einem Byte je paar Sekunden beliebig lange.
            stueck = antwort.read1(65_536)
            if abgelaufen.is_set():
                raise zu_spaet  # gekappt: das leere Stueck ist kein echtes Ende
            if not stueck:
                break
            daten += stueck
            if (art == "application/octet-stream" and len(daten) >= 16
                    and bildart(bytes(daten[:16])) is None):
                raise _art_abgelehnt(art)
            if len(daten) > MAX_LINK_BYTES:
                del daten[MAX_LINK_BYTES:]
                abgeschnitten = True
                break
        return antwort.status, kopf, bytes(daten), abgeschnitten
    except AnhangFehler:
        raise
    except (OSError, http.client.HTTPException, ssl.SSLError, UnicodeError,
            ValueError) as exc:
        if abgelaufen.is_set():
            raise zu_spaet from None
        if isinstance(exc, socket.timeout):
            raise AnhangFehler("Die Seite hat nicht rechtzeitig geantwortet.") from None
        if isinstance(exc, (UnicodeError, ValueError)):
            raise AnhangFehler("Die Adresse enthaelt Zeichen, die sich nicht senden "
                               "lassen.") from None
        raise AnhangFehler(f"Die Seite war nicht erreichbar ({type(exc).__name__}).") \
            from None
    finally:
        waechter.cancel()
        verbindung.close()


class _TextAusHtml(HTMLParser):
    """Sichtbarer Text einer Seite - ohne Skripte, Stile und Navigation."""

    _WEG = {"script", "style", "noscript", "svg", "template", "iframe", "head"}
    _BLOCK = {"p", "div", "br", "li", "tr", "h1", "h2", "h3", "h4", "h5", "h6", "pre",
              "section", "article", "table", "ul", "ol", "blockquote", "hr"}

    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.teile: list[str] = []
        self.titel = ""
        self._tiefe_weg = 0
        self._im_titel = False

    def handle_starttag(self, tag, attrs):
        if tag == "title":
            self._im_titel = True
        elif tag in self._WEG:
            self._tiefe_weg += 1
        elif tag in self._BLOCK:
            self.teile.append("\n")

    def handle_endtag(self, tag):
        if tag == "title":
            self._im_titel = False
        elif tag in self._WEG:
            self._tiefe_weg = max(0, self._tiefe_weg - 1)
        elif tag in self._BLOCK:
            self.teile.append("\n")

    def handle_data(self, data):
        if self._im_titel:
            self.titel += data
        elif not self._tiefe_weg:
            self.teile.append(data)

    def text(self) -> str:
        roh = "".join(self.teile)
        zeilen = [" ".join(z.split()) for z in roh.splitlines()]
        return re.sub(r"\n{3,}", "\n\n", "\n".join(zeilen)).strip()


def _zeichensatz(kopf: dict) -> str:
    treffer = re.search(r"charset=([\w.-]+)", kopf.get("content-type") or "", re.I)
    return treffer.group(1) if treffer else "utf-8"


def _auswerten(url: str, kopf: dict, daten: bytes, abgeschnitten: bool) -> dict:
    art = _art(kopf)
    if art.startswith("image/") or bildart(daten[:16]):
        if abgeschnitten:
            raise AnhangFehler("Das Bild ist zu gross, um es einzulesen.")
        return {"url": url, "titel": "", "text": "", "bild": bild_block(daten),
                "gekuerzt": False}
    if not _art_erlaubt(art):
        raise _art_abgelehnt(art)
    try:
        roh = daten.decode(_zeichensatz(kopf), errors="replace")
    except LookupError:
        roh = daten.decode("utf-8", errors="replace")
    titel = ""
    if art in ("text/html", "application/xhtml+xml") or roh.lstrip()[:15].lower() in (
            "<!doctype html>",) or "<html" in roh[:500].lower():
        leser = _TextAusHtml()
        try:
            leser.feed(roh)
            leser.close()
        except Exception:  # noqa: BLE001 - kaputtes HTML liefert eben weniger Text
            pass
        roh, titel = leser.text(), " ".join(leser.titel.split())
    gekuerzt = abgeschnitten
    if len(roh) > MAX_LINK_ZEICHEN:
        roh, gekuerzt = roh[:MAX_LINK_ZEICHEN], True
    return {"url": url, "titel": titel, "text": roh, "bild": None, "gekuerzt": gekuerzt}


def lade_link(url: str) -> dict:
    """Eine Seite holen und als Text (oder Bild) zurueckgeben. Wirft AnhangFehler."""
    frist = time.monotonic() + LINK_ZEITLIMIT
    aktuell = url
    for _ in range(MAX_WEITERLEITUNGEN + 1):
        schema, host, port, pfad = _pruefe_url(aktuell)
        ip = _geprueft_aufloesen(host, port)
        status, kopf, daten, abgeschnitten = _hole_einmal(schema, host, port, pfad, ip,
                                                          frist)
        if status in (301, 302, 303, 307, 308):
            ziel = (kopf.get("location") or "").strip()
            if not ziel:
                raise AnhangFehler("Die Seite leitet weiter, nennt aber kein Ziel.")
            try:
                # http.client liest Kopfzeilen als Latin-1; Server schicken UTF-8.
                ziel = ziel.encode("latin-1").decode("utf-8")
            except UnicodeError:
                pass
            aktuell = urljoin(aktuell, ziel)
            continue
        if status >= 400:
            raise AnhangFehler(f"Die Seite antwortet mit Fehler {status}.")
        return _auswerten(aktuell, kopf, daten, abgeschnitten)
    raise AnhangFehler("Zu viele Weiterleitungen.")


def lies_links(text: str) -> tuple[list[dict], list[str], list[str]]:
    """Die Links einer Nachricht lesen.

    Rueckgabe: (Bloecke fuer die Anfrage, Hinweise fuer den Nutzer, Rechner fuers Audit).
    Ein Link, der nicht klappt, wird dem Modell als solcher gemeldet - sonst wuerde es so
    tun, als kenne es die Seite. Fuers Audit zaehlt der Rechner, von dem WIRKLICH gelesen
    wurde (das Ziel einer Weiterleitung), und auch ein nicht gelesener Link.
    """
    import logging

    from app.services import ai_privacy_service

    bloecke: list[dict] = []
    hinweise: list[str] = []
    rechner: list[str] = []
    for url in finde_links(text):
        try:
            start = urlsplit(url).hostname or ""
        except ValueError:
            start = ""
        try:
            gelesen = lade_link(url)
        except Exception as exc:  # noqa: BLE001 - ein Link darf nie den Auftrag kippen
            if not isinstance(exc, AnhangFehler):
                logging.getLogger(__name__).warning("Link %s: %r", url, exc)
                exc = AnhangFehler("Unerwarteter Fehler beim Lesen.")
            hinweise.append(f"Link nicht gelesen ({url}): {exc}")
            bloecke.append({"type": "text", "text":
                            f"--- Link {url} konnte NICHT gelesen werden: {exc} ---"})
            rechner.append(f"{start} (nicht gelesen)")
            continue
        ziel = urlsplit(gelesen["url"]).hostname or ""
        rechner.append(ziel if ziel == start else f"{ziel} (Link: {start})")
        if gelesen["bild"]:
            bloecke.append({"type": "text", "text": f"--- Bild von {gelesen['url']} ---"})
            bloecke.append(gelesen["bild"])
            hinweise.append(f"Bild aus dem Link gelesen: {url}")
            continue
        sauber, _ = ai_privacy_service.saeubere(gelesen["text"] or "(keine Textinhalte)")
        kopfzeile = f"--- Inhalt von {gelesen['url']}"
        if gelesen["titel"]:
            kopfzeile += f" (Titel: {gelesen['titel'][:200]})"
        if gelesen["gekuerzt"]:
            kopfzeile += " - gekuerzt"
        bloecke.append({"type": "text", "text": f"{kopfzeile} ---\n{sauber}"})
        hinweise.append(f"Link gelesen: {url}" + (" (gekuerzt)" if gelesen["gekuerzt"]
                                                   else ""))
    return bloecke, hinweise, rechner
