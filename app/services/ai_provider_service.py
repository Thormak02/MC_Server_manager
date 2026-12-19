"""Die Schnittstelle zum KI-Anbieter - schmal gehalten, damit ein Wechsel leicht bleibt.

Anforderung des Nutzers: "API-Anbieter einfach aenderbar". Umgesetzt als schmale
Schnittstelle (Anfrage rein, Antwort samt Verbrauch raus) mit Claude als erster Umsetzung.
Ein weiterer Anbieter ist spaeter eine neue Klasse in dieser Datei plus ein Eintrag in
ANBIETER - nichts anderes im Manager muss sich aendern.

Bewusst NICHT das offizielle ``anthropic``-Paket: der Manager soll ohne neue Abhaengigkeit
laufen, und gebraucht wird nur ein HTTP-Aufruf. ``urllib`` liegt bei und wird im Projekt
schon an mehreren Stellen so benutzt (avatar_service, providers/server/common).

**Preise** stehen in MODELLE. Sie sind in US-Cent je Million Token angegeben und stammen aus
oeffentlichen Preisuebersichten vom Oktober 2026 - NICHT von Anthropic selbst bestaetigt.
Deshalb sind sie in den Einstellungen aenderbar: wer mit falschen Preisen rechnet, bekommt
einen falschen Budgetstand, und darauf soll sich niemand blind verlassen.

**Prompt-Caching** (Spieler-Auskunft, docs/entwurf_ki_assistent.md Abschnitt 3): Traegt
eine Anfrage ``wissen``, geht ``system`` als Blockliste hinaus - ``[Auftrag] [Wissen +
cache_control {ephemeral, ttl 1h}]`` -, sonst wie bisher als Zeichenkette. Die Cache-Felder
aus ``usage`` kommen in die Antwort, und ``kosten_cent`` rechnet sie mit eigenen Faktoren:
ohne sie buchte ein Schreibvorgang als 0 Cent, und der Monatsdeckel zaehlte zu wenig.
Alles Neue ist ZUSATZ mit leerer Vorgabe: Die vier vorhandenen Funktionen senden Byte fuer
Byte dasselbe wie vorher (Probe tests/test_ai_provider_cache.py gegen einen Goldstand).
"""

from __future__ import annotations

import json
import urllib.error
import urllib.request
from dataclasses import dataclass, field


class KiFehler(Exception):
    """Der Anbieter hat nicht geantwortet oder einen Fehler gemeldet."""


class KiUeberlastFehler(KiFehler):
    """Der Anbieter ist ueberlastet oder das eigene Kontingent dort ist erschoepft -
    ein spaeterer Versuch kann klappen."""


@dataclass
class KiAnfrage:
    auftrag: str
    """Systemauftrag: legt die Rolle fest und damit die Themen-Sperre."""

    nachrichten: list[dict]
    """[{"rolle": "nutzer"|"assistent", "inhalt": "..."}], aelteste zuerst."""

    modell: str
    max_tokens: int = 2048
    temperatur: float | None = None
    werkzeuge: list[dict] = field(default_factory=list)
    """Werkzeugbeschreibungen fuer den Agenten. Leer = reine Textantwort."""

    werkzeugzwang: str | None = None
    """Name eines Werkzeugs, das das Modell benutzen MUSS.

    Ohne Zwang entscheidet das Modell selbst und antwortet oft in Prosa. Wo die Antwort
    weiterverarbeitet wird - etwa Konfigurationsvorschlaege, die in ein Formular wandern -
    muss sie strukturiert sein, sonst muesste man Prosa parsen und raten."""

    wissen: str = ""
    """Ein grosser, fester Wissensblock fuer ``system`` (Spieler-Auskunft). Gesetzt geht
    ``system`` als Blockliste hinaus, mit der Cache-Marke am Wissen. Leer: wie bisher."""

    cache_ttl: str = "1h"
    """Lebensdauer des Cache-Eintrags am Wissen. 1 h, weil sich die Fragen auf den Abend
    ballen und Luecken ueber fuenf Minuten haeufig sind (Entwurf Abschnitt 3)."""

    effort: str | None = None
    """``output_config.effort``. None: nicht gesendet (wie bisher). Die Spieler-Auskunft
    sendet es IMMER ausdruecklich - die Vorgabe der Modelle ist nicht ueberall dieselbe."""

    ausgabeschema: dict | None = None
    """JSON-Schema fuer ``output_config.format`` (strukturierte Ausgabe). Ersetzt die
    Vorbefuellung des Assistenten, die die 5.5-Modelle mit einem Fehler 400 abweisen."""


@dataclass
class KiAntwort:
    text: str
    modell: str
    tokens_ein: int
    tokens_aus: int
    werkzeug_aufrufe: list[dict] = field(default_factory=list)
    """[{"name": ..., "eingabe": {...}, "id": ...}] - was die KI TUN will. Ausgefuehrt
    wird erst nach Bestaetigung durch den Nutzer; siehe ai_service."""

    abbruchgrund: str = ""
    """Warum die Antwort endete: "ende", "laenge", "werkzeug" - "laenge" heisst
    abgeschnitten, das muss der Nutzer erfahren."""

    bloecke: list[dict] = field(default_factory=list)
    """Die Inhaltsbloecke der Antwort UNVERAENDERT, samt Denkbloecken.

    Gebraucht von der Agenten-Schleife: Spielt sie einen Werkzeugaufruf zurueck, muss der
    Assistenten-Zug so zurueckgehen, wie er kam. Opus 5.5 denkt immer mit, und ein
    Denkblock, der fehlt oder veraendert wurde, bricht die Runde."""

    cache_lesen: int = 0
    """``usage.cache_read_input_tokens`` - aus dem Cache gelesen (billig)."""

    cache_schreiben: int = 0
    """In den Cache geschrieben mit 1 h Lebensdauer (oder ohne Aufschluesselung)."""

    cache_schreiben_5m: int = 0
    """In den Cache geschrieben mit 5 min Lebensdauer - nur wenn ``usage.cache_creation``
    es so aufschluesselt."""


# Name -> Angaben. cent_ein/cent_aus sind US-Cent je 1 Million Token.
#
# Die Cache-Faktoren gelten auf den EINGABEPREIS (Stand Nov. 2026, Entwurf Abschnitt 4):
# Lesen 0,1x bei Haiku 5.5 und 0,05x bei Sonnet/Opus 5.5, Schreiben mit 1 h Lebensdauer 2x,
# mit 5 min 1,25x. Haiku 5.5 kostet ueber 100.000 Prompt-Token (Eingabe samt Cache) das
# Fuenffache - fuer Eingabe UND Ausgabe.
MODELLE: dict[str, dict] = {
    "claude-opus-5-5": {
        "anbieter": "anthropic", "anzeige": "Opus 5.5 (stark, teuer)",
        "cent_ein": 400.0, "cent_aus": 2000.0,
        "faktor_cache_lesen": 0.05, "faktor_cache_schreiben": 2.0,
        "faktor_cache_schreiben_5m": 1.25,
    },
    "claude-sonnet-5-5": {
        "anbieter": "anthropic", "anzeige": "Sonnet 5.5 (ausgewogen)",
        "cent_ein": 200.0, "cent_aus": 1000.0,
        "faktor_cache_lesen": 0.05, "faktor_cache_schreiben": 2.0,
        "faktor_cache_schreiben_5m": 1.25,
    },
    "claude-haiku-5-5": {
        "anbieter": "anthropic", "anzeige": "Haiku 5.5 (schnell, guenstig)",
        "cent_ein": 10.0, "cent_aus": 50.0,
        "faktor_cache_lesen": 0.1, "faktor_cache_schreiben": 2.0,
        "faktor_cache_schreiben_5m": 1.25,
        "langer_prompt_ab": 100_000, "faktor_langer_prompt": 5.0,
    },
}

# Gilt, wenn weder der gespeicherte Preis noch MODELLE einen Faktor kennt. Bewusst die
# TEURERE Seite (Lesen 0,1x statt 0,05x): Ein Deckel, der zu viel zaehlt, haelt.
STANDARD_FAKTOREN: dict[str, float] = {
    "faktor_cache_lesen": 0.1,
    "faktor_cache_schreiben": 2.0,
    "faktor_cache_schreiben_5m": 1.25,
}

# Welches Modell welche Funktion standardmaessig benutzt. Begruendung je Zeile: eine
# Changelog-Zusammenfassung ist Textarbeit und braucht kein starkes Modell, eine
# Crash-Analyse schon, und der Agent trifft Entscheidungen mit Folgen.
STANDARD_MODELLE: dict[str, str] = {
    "crash_analyse": "claude-sonnet-5-5",
    "config_assistent": "claude-sonnet-5-5",
    "changelog": "claude-haiku-5-5",
    "agent": "claude-opus-5-5",
    # Antwortet aus mitgeliefertem Text, ohne lange Schlussketten - und laeuft fuer jeden
    # Spieler. Sonnet nur als Vergleich waehlbar, Opus gesperrt (ai_settings_service).
    "spieler_assistent": "claude-haiku-5-5",
}


def _faktor(angaben: dict, modell: str, name: str, standard: float) -> float:
    """Ein Faktor aus dem gespeicherten Preis, sonst aus MODELLE, sonst ``standard``.

    Der gespeicherte Preis ERSETZT die Angaben aus MODELLE (ai_settings_service mischt
    ``{**MODELLE, **preise}`` je Modell, nicht je Feld). Ein Preis aus der Zeit vor dem
    Caching kennt keine Faktoren - ohne diese Ergaenzung buchte ein Schreibvorgang 0 Cent.
    """
    for quelle in (angaben, MODELLE.get(modell) or {}):
        wert = quelle.get(name)
        if wert is None or wert == "":
            continue
        try:
            return max(0.0, float(wert))
        except (TypeError, ValueError):
            continue
    return standard


def kosten_cent(modell: str, tokens_ein: int, tokens_aus: int,
                preise: dict | None = None, *, cache_lesen: int = 0,
                cache_schreiben: int = 0, cache_schreiben_5m: int = 0) -> float:
    """Kosten eines Aufrufs in US-Cent. Unbekanntes Modell -> 0.0 (lieber nicht rechnen
    als falsch rechnen; der Aufruf steht trotzdem im Protokoll).

    ``tokens_ein`` ist nur der NICHT gecachte Rest der Eingabe; die Cache-Token kommen
    getrennt und werden mit ihren Faktoren auf den Eingabepreis gerechnet. Die Schwelle
    fuer den langen Prompt (Haiku 5.5: ueber 100.000) misst die GANZE Eingabe.
    """
    angaben = (preise or {}).get(modell) or MODELLE.get(modell)
    if not angaben:
        return 0.0
    ein = max(0, int(tokens_ein or 0))
    lesen = max(0, int(cache_lesen or 0))
    schreiben = max(0, int(cache_schreiben or 0))
    schreiben_5m = max(0, int(cache_schreiben_5m or 0))
    gewichtet = (ein
                 + lesen * _faktor(angaben, modell, "faktor_cache_lesen",
                                   STANDARD_FAKTOREN["faktor_cache_lesen"])
                 + schreiben * _faktor(angaben, modell, "faktor_cache_schreiben",
                                       STANDARD_FAKTOREN["faktor_cache_schreiben"])
                 + schreiben_5m * _faktor(angaben, modell, "faktor_cache_schreiben_5m",
                                          STANDARD_FAKTOREN["faktor_cache_schreiben_5m"]))
    ein_cent = float(angaben.get("cent_ein") or 0.0) * gewichtet / 1_000_000
    aus = float(angaben.get("cent_aus") or 0.0) * max(0, tokens_aus) / 1_000_000
    grenze = _faktor(angaben, modell, "langer_prompt_ab", 0.0)
    if grenze and (ein + lesen + schreiben + schreiben_5m) > grenze:
        mal = _faktor(angaben, modell, "faktor_langer_prompt", 1.0)
        return (ein_cent + aus) * mal
    return ein_cent + aus


def _als_inhalt(inhalt) -> list | str:
    """Inhalt eines Zuges immer als Blockliste, sobald er Text hat.

    Die Agenten-Schleife sendet die erste Frage in Runde 1 als Text und ab Runde 2 als
    Textblock (ai_service._als_bloecke). Mit zurueckgespielten Denkbloecken prueft der
    Anbieter, dass die Vorgeschichte unveraendert ist - beide Formen gehen deshalb in
    DERSELBEN Form hinaus, statt sich auf eine Gleichsetzung beim Anbieter zu verlassen.
    """
    if isinstance(inhalt, list):
        return inhalt
    text = str(inhalt or "")
    return [{"type": "text", "text": text}] if text else text


class AnthropicAnbieter:
    """Claude ueber die Messages-API."""

    name = "anthropic"
    anzeige = "Anthropic (Claude)"
    schluessel_hinweis = ("Zu finden unter console.anthropic.com -> API Keys. Beginnt mit "
                          "sk-ant-. Der Schluessel wird verschluesselt abgelegt und danach "
                          "nur noch verkuerzt angezeigt.")
    url = "https://api.anthropic.com/v1/messages"
    api_version = "2023-06-01"

    def modelle(self) -> dict[str, dict]:
        return {name: angaben for name, angaben in MODELLE.items()
                if angaben.get("anbieter") == self.name}

    def pruefe_schluessel(self, schluessel: str) -> tuple[bool, str]:
        """Einen moeglichst billigen Aufruf machen, um den Schluessel zu pruefen."""
        try:
            antwort = self.frage(KiAnfrage(
                auftrag="Antworte mit genau dem Wort: bereit",
                nachrichten=[{"rolle": "nutzer", "inhalt": "bereit?"}],
                modell="claude-haiku-5-5", max_tokens=16), schluessel, zeitlimit=20.0)
        except KiFehler as exc:
            return False, str(exc)
        return True, f"Verbindung steht (Antwort: {antwort.text.strip()[:40]})."

    # Zehn Minuten wie im offiziellen SDK. Mit 120 Sekunden brach eine lange Antwort mit
    # 16000 Token Grenze ab, nachdem sie schon bezahlt war: urllib wartet ohne Streaming
    # auf das erste Byte, und das kommt erst, wenn die ganze Antwort fertig ist.
    def frage(self, anfrage: KiAnfrage, schluessel: str, *,
              zeitlimit: float = 600.0) -> KiAntwort:
        if not (schluessel or "").strip():
            raise KiFehler("Es ist kein API-Schluessel hinterlegt.")

        # Mit Wissen: zwei Bloecke, die Cache-Marke am zweiten. Alles bis zur Marke ist der
        # gemeinsame Praefix beider Kanaele; was je Frage wechselt, steht danach in
        # ``messages``. Ohne Wissen bleibt es die Zeichenkette von vorher.
        system: str | list[dict] = anfrage.auftrag
        if anfrage.wissen:
            system = [{"type": "text", "text": anfrage.auftrag},
                      {"type": "text", "text": anfrage.wissen,
                       "cache_control": {"type": "ephemeral", "ttl": anfrage.cache_ttl}}]
        inhalt: dict = {
            "model": anfrage.modell,
            "max_tokens": max(1, int(anfrage.max_tokens)),
            "system": system,
            "messages": [
                {"role": "assistant" if n.get("rolle") == "assistent" else "user",
                 # Eine Liste sind Inhaltsbloecke (tool_use / tool_result) und wird
                 # unveraendert durchgelassen. Ohne sie koennte ein Agent sein Werkzeug
                 # nicht zurueckmelden: das Modell saehe den eigenen Aufruf nicht und
                 # wuerde ihn beim naechsten Zug wiederholen.
                 "content": _als_inhalt(n.get("inhalt"))}
                for n in anfrage.nachrichten
            ],
        }
        if anfrage.temperatur is not None:
            inhalt["temperature"] = float(anfrage.temperatur)
        if anfrage.werkzeuge:
            inhalt["tools"] = anfrage.werkzeuge
            if anfrage.werkzeugzwang:
                inhalt["tool_choice"] = {"type": "tool",
                                         "name": anfrage.werkzeugzwang}
        ausgabe: dict = {}
        if anfrage.effort:
            ausgabe["effort"] = str(anfrage.effort)
        if anfrage.ausgabeschema:
            ausgabe["format"] = {"type": "json_schema", "schema": anfrage.ausgabeschema}
        if ausgabe:
            inhalt["output_config"] = ausgabe

        daten = json.dumps(inhalt).encode("utf-8")
        kopf = {
            "content-type": "application/json",
            "x-api-key": schluessel.strip(),
            "anthropic-version": self.api_version,
        }
        anfrage_obj = urllib.request.Request(self.url, data=daten, headers=kopf,
                                             method="POST")
        try:
            with urllib.request.urlopen(anfrage_obj, timeout=zeitlimit) as antwort:
                roh = json.loads(antwort.read().decode("utf-8"))
        except urllib.error.HTTPError as exc:
            raise self._http_fehler(exc) from exc
        except urllib.error.URLError as exc:
            raise KiFehler(f"Keine Verbindung zum Anbieter: {exc.reason}") from exc
        except Exception as exc:  # noqa: BLE001
            raise KiFehler(f"Unerwarteter Fehler beim Anbieter: {exc}") from exc

        return self._auswerten(roh, anfrage.modell)

    def _http_fehler(self, exc: urllib.error.HTTPError) -> KiFehler:
        try:
            inhalt = json.loads(exc.read().decode("utf-8"))
            meldung = ((inhalt.get("error") or {}).get("message")
                       or inhalt.get("message") or "")
        except Exception:  # noqa: BLE001
            meldung = ""
        if exc.code == 401:
            return KiFehler("Der API-Schluessel wurde abgelehnt. Bitte in den Einstellungen "
                            "pruefen.")
        if exc.code == 429:
            return KiUeberlastFehler(
                "Der Anbieter hat die Anfrage wegen zu vieler Zugriffe abgewiesen. In einem "
                "Moment erneut versuchen.")
        if exc.code == 400 and "credit" in meldung.lower():
            return KiUeberlastFehler(
                "Das Guthaben beim Anbieter ist erschoepft. Der Monatsdeckel des Managers "
                "ist davon unabhaengig - hier geht es um das Konto bei Anthropic.")
        if exc.code >= 500:
            return KiUeberlastFehler(f"Der Anbieter meldet eine Stoerung ({exc.code}).")
        return KiFehler(f"Anbieter-Fehler {exc.code}: {meldung or exc.reason}")

    def _auswerten(self, roh: dict, modell: str) -> KiAntwort:
        texte: list[str] = []
        werkzeuge: list[dict] = []
        for teil in roh.get("content") or []:
            art = teil.get("type")
            if art == "text":
                texte.append(str(teil.get("text") or ""))
            elif art == "tool_use":
                werkzeuge.append({"name": teil.get("name"),
                                  "eingabe": teil.get("input") or {},
                                  "id": teil.get("id")})
        verbrauch = roh.get("usage") or {}
        # "refusal" bleibt als Rohwert stehen (wie jeder unbekannte Grund bisher); die
        # Spieler-Auskunft macht daraus den Zustand "abgelehnt".
        grund = {"end_turn": "ende", "max_tokens": "laenge",
                 "tool_use": "werkzeug", "stop_sequence": "ende"}.get(
                     str(roh.get("stop_reason") or ""), str(roh.get("stop_reason") or ""))
        lesen, schreiben, schreiben_5m = _cache_felder(verbrauch)
        return KiAntwort(
            text="\n".join(t for t in texte if t).strip(),
            modell=str(roh.get("model") or modell),
            tokens_ein=int(verbrauch.get("input_tokens") or 0),
            tokens_aus=int(verbrauch.get("output_tokens") or 0),
            werkzeug_aufrufe=werkzeuge,
            abbruchgrund=grund,
            bloecke=[dict(teil) for teil in (roh.get("content") or [])
                     if isinstance(teil, dict)],
            cache_lesen=lesen,
            cache_schreiben=schreiben,
            cache_schreiben_5m=schreiben_5m,
        )


def _zahl(wert) -> int:
    try:
        return max(0, int(wert or 0))
    except (TypeError, ValueError):
        return 0


def _cache_felder(verbrauch: dict) -> tuple[int, int, int]:
    """(gelesen, geschrieben 1 h, geschrieben 5 min) aus ``usage``.

    ``cache_creation`` schluesselt die Schreibvorgaenge nach Lebensdauer auf. Fehlt das,
    oder ergibt die Aufschluesselung weniger als die Summe, zaehlt der Rest als 1 h - der
    teurere Satz, denn ein Deckel soll zu viel zaehlen und nie zu wenig.
    """
    lesen = _zahl(verbrauch.get("cache_read_input_tokens"))
    gesamt = _zahl(verbrauch.get("cache_creation_input_tokens"))
    teile = verbrauch.get("cache_creation")
    if not isinstance(teile, dict):
        return lesen, gesamt, 0
    fuenf = _zahl(teile.get("ephemeral_5m_input_tokens"))
    stunde = _zahl(teile.get("ephemeral_1h_input_tokens"))
    stunde += max(0, gesamt - fuenf - stunde)
    return lesen, stunde, fuenf


ANBIETER: dict[str, AnthropicAnbieter] = {"anthropic": AnthropicAnbieter()}


def hole_anbieter(name: str = "anthropic"):
    schluessel = (name or "").strip().lower() or "anthropic"
    anbieter = ANBIETER.get(schluessel)
    if anbieter is None:
        raise KiFehler(f"Unbekannter KI-Anbieter: {name}")
    return anbieter
