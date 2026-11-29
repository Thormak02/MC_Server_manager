"""Die Bremse der Code-Eingabe - nur im Arbeitsspeicher des Prozesses.

Ein Code hat acht Zeichen aus 32; durchprobieren lässt er sich nur, wenn niemand bremst.
Gezählt werden FEHLVERSUCHE (ein Code, den es nicht gibt, der abgelaufen oder schon
eingelöst ist), und zwar

- je Client-Adresse: höchstens ``je_adresse`` im Fenster,
- über alle Adressen zusammen: höchstens ``gesamt`` im Fenster - gegen jemanden, der
  viele Adressen hat.

Eine IPv6-Adresse zählt je /64 (``schluessel``): So viel bekommt ein Anschluss
gewöhnlich, und jede Adresse darin wäre sonst ein frischer Zähler. IPv4 zählt je volle
Adresse; was keine Adresse ist, zählt als Text.

PRÜFEN UND VORMERKEN IN EINEM SCHRITT
``versuch(adresse)`` prüft beide Grenzen und merkt einen Versuch, der durchgeht, unter
demselben Schloss sofort vor. ``fertig(adresse, fehlschlag)`` löst die Vormerkung wieder
und trägt nur einen Fehlschlag ein; ein Datenbankfehler und ein Erfolg sind keiner. Was
gerade läuft, zählt gegen beide Grenzen mit: Jede Anfrage läuft in einem eigenen
Arbeitsfaden, und ohne Vormerkung kämen gleichzeitige Anfragen alle durch die Prüfung,
bevor der erste Fehlversuch gezählt ist.

Ein Versuch zählt, solange er jünger ist als das Fenster; genau ``fenster`` Sekunden
danach ist er verfallen.

KEINE IP-ADRESSE IN DER DATENBANK, NICHTS AUF PLATTE, KEINE IM PROTOKOLL (Plan 12b.6).
Nach einem Neustart ist alles vergessen. Der Speicher wächst nicht unbegrenzt: Je Adresse
liegen höchstens ``je_adresse`` Zeitpunkte, insgesamt höchstens ``gesamt``, und gemerkt
werden höchstens ``adressen_hoechstens`` Adressen; ist die Tafel voll, fällt die am
längsten ruhige Adresse heraus. Die Gesamtgrenze bleibt davon unberührt. Verfallene
Adressen räumt jeder neue Fehlversuch weg und, unabhängig vom Verkehr, ``raeume_auf`` -
das ruft der Takt in ``aufraeumen.py`` alle ``BREMSE_TAKT_SEKUNDEN``. Eine Adresse ist
also spätestens so lange nach dem Ende ihres Fensters vergessen.

Die Zeit kommt über die Uhr-Naht, damit die Proben das Fenster ablaufen lassen können.
"""
from __future__ import annotations

import ipaddress
import logging
import threading
from collections import OrderedDict, deque
from enum import Enum

from spielerseite.uhr import Uhr

log = logging.getLogger("spielerseite.bremse")

# So viel eines IPv6-Raums gilt als EIN Anschluss.
IPV6_PRAEFIX = 64


class Sperre(Enum):
    ADRESSE = "adresse"
    GESAMT = "gesamt"


def schluessel(adresse: str) -> str:
    """Wofür gezählt wird: IPv4 je Adresse, IPv6 je /64, Unlesbares als Text."""
    try:
        ip = ipaddress.ip_address(adresse)
    except ValueError:
        return adresse
    if isinstance(ip, ipaddress.IPv6Address):
        if ip.ipv4_mapped is not None:
            # ::ffff:a.b.c.d ist ein IPv4-Anschluss. Je /64 lägen sonst ALLE IPv4-Besucher
            # eines Dual-Stack-Sockels in einem einzigen Topf.
            return str(ip.ipv4_mapped)
        return str(ipaddress.IPv6Network((int(ip), IPV6_PRAEFIX), strict=False))
    return str(ip)


class Bremse:
    def __init__(self, *, fenster_sekunden: int, je_adresse: int, gesamt: int,
                 adressen_hoechstens: int, uhr: Uhr) -> None:
        if min(fenster_sekunden, je_adresse, gesamt, adressen_hoechstens) < 1:
            raise ValueError("Jede Zahl der Bremse muss mindestens 1 sein")
        self.fenster = float(fenster_sekunden)
        self.je_adresse = je_adresse
        self.gesamt = gesamt
        self.adressen_hoechstens = adressen_hoechstens
        self._uhr = uhr
        self._je: OrderedDict[str, deque[float]] = OrderedDict()
        self._alle: deque[float] = deque(maxlen=gesamt)
        # Versuche zwischen versuch() und fertig() - je Schlüssel und insgesamt.
        self._laufend_je: dict[str, int] = {}
        self._laufend = 0
        # Die Gesamtsperre wird EINMAL gemeldet, wenn sie einsetzt - nicht je Anfrage.
        self._gesamt_gemeldet = False
        self._schloss = threading.Lock()

    def versuch(self, adresse: str) -> Sperre | None:
        """Darf dieser Versuch laufen? None heißt ja: Er ist dann schon vorgemerkt, und der
        Aufrufer ruft danach GENAU EINMAL ``fertig`` (in einem finally). Sonst der Grund."""
        wer = schluessel(adresse)
        jetzt = self._uhr().timestamp()
        melden = False
        with self._schloss:
            self._verfallen_lassen(self._alle, jetzt)
            if len(self._alle) + self._laufend >= self.gesamt:
                melden = not self._gesamt_gemeldet
                self._gesamt_gemeldet = True
                sperre: Sperre | None = Sperre.GESAMT
            else:
                self._gesamt_gemeldet = False
                eigene = self._je.get(wer)
                bisher = 0
                if eigene is not None:
                    self._verfallen_lassen(eigene, jetzt)
                    bisher = len(eigene)
                if bisher + self._laufend_je.get(wer, 0) >= self.je_adresse:
                    sperre = Sperre.ADRESSE
                else:
                    self._laufend_je[wer] = self._laufend_je.get(wer, 0) + 1
                    self._laufend += 1
                    sperre = None
        if melden:
            # Ohne Adresse: Wer den Schwall schickt, steht hier nicht.
            log.warning("Bremse: %d Fehlversuche im Fenster von %d Sekunden ueber alle "
                        "Adressen - die Code-Eingabe ist fuer alle gesperrt, bis sie verfallen",
                        self.gesamt, int(self.fenster))
        return sperre

    def fertig(self, adresse: str, fehlschlag: bool) -> None:
        """Löst die Vormerkung aus ``versuch``; nur ein Fehlschlag wird eingetragen."""
        wer = schluessel(adresse)
        jetzt = self._uhr().timestamp()
        with self._schloss:
            laufend = self._laufend_je.get(wer, 0)
            if laufend < 1:
                raise ValueError("fertig ohne vorherigen versuch")
            if laufend == 1:
                del self._laufend_je[wer]
            else:
                self._laufend_je[wer] = laufend - 1
            self._laufend -= 1
            if not fehlschlag:
                return
            self._alle.append(jetzt)
            eigene = self._je.get(wer)
            if eigene is None:
                eigene = deque(maxlen=self.je_adresse)
                self._je[wer] = eigene
            eigene.append(jetzt)
            self._je.move_to_end(wer)
            self._aufraeumen(jetzt)

    def raeume_auf(self) -> None:
        """Vergisst jede Adresse, deren letzter Fehlversuch verfallen ist, samt Schlüssel.
        Läuft im Takt (``aufraeumen.py``), damit das an keiner neuen Code-Eingabe hängt."""
        jetzt = self._uhr().timestamp()
        with self._schloss:
            self._verfallen_lassen(self._alle, jetzt)
            self._aufraeumen(jetzt)

    def adressen(self) -> int:
        """Wie viele Adressen gerade gemerkt sind - für die Proben."""
        with self._schloss:
            return len(self._je)

    def _verfallen_lassen(self, zeiten: deque[float], jetzt: float) -> None:
        while zeiten and jetzt - zeiten[0] >= self.fenster:
            zeiten.popleft()

    def _aufraeumen(self, jetzt: float) -> None:
        # Vorn stehen die Adressen, deren letzter Fehlversuch am längsten her ist.
        while self._je:
            erste, zeiten = next(iter(self._je.items()))
            if zeiten and jetzt - zeiten[-1] < self.fenster:
                break
            del self._je[erste]
        while len(self._je) > self.adressen_hoechstens:
            self._je.popitem(last=False)
