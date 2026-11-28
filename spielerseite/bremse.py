"""Die Bremse der Code-Eingabe - nur im Arbeitsspeicher des Prozesses.

Ein Code hat acht Zeichen aus 32; durchprobieren lässt er sich nur, wenn niemand bremst.
Gezählt werden FEHLVERSUCHE (ein Code, den es nicht gibt, der abgelaufen oder schon
eingelöst ist), und zwar

- je Client-Adresse: höchstens ``je_adresse`` im Fenster,
- über alle Adressen zusammen: höchstens ``gesamt`` im Fenster - gegen jemanden, der
  viele Adressen hat.

Ein Versuch zählt, solange er jünger ist als das Fenster; genau ``fenster`` Sekunden
danach ist er verfallen.

KEINE IP-ADRESSE IN DER DATENBANK UND NICHTS AUF PLATTE (Plan 12b.6). Nach einem
Neustart ist alles vergessen. Der Speicher wächst nicht unbegrenzt: Je Adresse liegen
höchstens ``je_adresse`` Zeitpunkte, insgesamt höchstens ``gesamt``, und gemerkt werden
höchstens ``adressen_hoechstens`` Adressen; verfallene Einträge räumt jeder neue
Fehlversuch weg, und ist die Tafel trotzdem voll, fällt die am längsten ruhige Adresse
heraus. Die Gesamtgrenze bleibt davon unberührt.

Die Zeit kommt über die Uhr-Naht, damit die Proben das Fenster ablaufen lassen können.
"""
from __future__ import annotations

import threading
from collections import OrderedDict, deque
from enum import Enum

from spielerseite.uhr import Uhr


class Sperre(Enum):
    ADRESSE = "adresse"
    GESAMT = "gesamt"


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
        self._schloss = threading.Lock()

    def sperre(self, adresse: str) -> Sperre | None:
        """Ist diese Adresse gerade gesperrt - und wenn ja, warum?"""
        jetzt = self._uhr().timestamp()
        with self._schloss:
            self._verfallen_lassen(self._alle, jetzt)
            if len(self._alle) >= self.gesamt:
                return Sperre.GESAMT
            eigene = self._je.get(adresse)
            if eigene is not None:
                self._verfallen_lassen(eigene, jetzt)
                if len(eigene) >= self.je_adresse:
                    return Sperre.ADRESSE
        return None

    def merke_fehlschlag(self, adresse: str) -> None:
        jetzt = self._uhr().timestamp()
        with self._schloss:
            self._alle.append(jetzt)
            eigene = self._je.get(adresse)
            if eigene is None:
                eigene = deque(maxlen=self.je_adresse)
                self._je[adresse] = eigene
            eigene.append(jetzt)
            self._je.move_to_end(adresse)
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
