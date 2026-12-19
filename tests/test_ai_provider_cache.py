"""Der Anbieter cacht und rechnet richtig (Entwurf Spieler-Auskunft, Bauplan Schritt 1).

REGRESSION GEGEN EINEN GOLDSTAND: ``tests/ki_anbieter_goldstand.json`` wurde am 19.12.2026
mit dem UNVERAENDERTEN Anbieter erzeugt (Request-Body Byte fuer Byte, Auswertung, Kosten,
Schaetzung) - fuer reinen Text, Werkzeugzwang, Temperatur und einen Verlauf mit Bloecken.
Die vier vorhandenen KI-Funktionen muessen danach genau dasselbe senden. Einzige gewollte
Abweichung: Haiku 5.5 ueber 100.000 Prompt-Token kostet das Fuenffache.

Kein Aufruf geht ins Netz: ``urllib.request.urlopen`` ist ersetzt.
"""
from __future__ import annotations

import dataclasses
import io
import json
from pathlib import Path

import pytest

GOLD = json.loads((Path(__file__).with_name("ki_anbieter_goldstand.json"))
                  .read_text(encoding="utf-8"))

ANTWORTEN = {
    "ende": {"model": "claude-sonnet-5-5", "stop_reason": "end_turn",
             "content": [{"type": "thinking", "thinking": "", "signature": "sig"},
                         {"type": "text", "text": "Hallo"}, {"type": "text", "text": "Welt"}],
             "usage": {"input_tokens": 1234, "output_tokens": 567}},
    "werkzeug": {"model": "claude-haiku-5-5", "stop_reason": "tool_use",
                 "content": [{"type": "tool_use", "id": "t1", "name": "w", "input": {"a": 1}}],
                 "usage": {"input_tokens": 10, "output_tokens": 20}},
    "laenge": {"stop_reason": "max_tokens", "content": [{"type": "text", "text": "abgeschn"}],
               "usage": {"input_tokens": 5, "output_tokens": 2048}},
    "refusal": {"stop_reason": "refusal", "content": [], "usage": {"input_tokens": 7}},
}

FAELLE = {
    "text": dict(auftrag="Auftrag", nachrichten=[{"rolle": "nutzer", "inhalt": "Frage"}],
                 modell="claude-sonnet-5-5"),
    "zwang": dict(auftrag="A", nachrichten=[{"rolle": "nutzer", "inhalt": "F"}],
                  modell="claude-haiku-5-5", max_tokens=3072,
                  werkzeuge=[{"name": "w", "description": "d",
                              "input_schema": {"type": "object", "properties": {}}}],
                  werkzeugzwang="w"),
    "temperatur": dict(auftrag="A", nachrichten=[{"rolle": "nutzer", "inhalt": "F"}],
                       modell="claude-opus-5-5", temperatur=0.2, max_tokens=16000),
    "bloecke": dict(auftrag="A", modell="claude-opus-5-5", max_tokens=16000, nachrichten=[
        {"rolle": "nutzer", "inhalt": "erste"},
        {"rolle": "assistent", "inhalt": [{"type": "thinking", "thinking": "", "signature": "s"},
                                          {"type": "tool_use", "id": "t1", "name": "w",
                                           "input": {}}]},
        {"rolle": "nutzer", "inhalt": [{"type": "tool_result", "tool_use_id": "t1",
                                        "content": "x"}]},
        {"rolle": "assistent", "inhalt": ""}]),
}


class _Antwort(io.BytesIO):
    def __enter__(self):
        return self

    def __exit__(self, *a):
        return False


@pytest.fixture
def netz(monkeypatch):
    """Ersetzt urlopen: schreibt mit, was hinausginge, und antwortet mit ``roh``."""
    from app.services import ai_provider_service as p

    stand = {"roh": ANTWORTEN["ende"], "gesendet": []}

    def urlopen(anfrage, timeout=None):
        stand["gesendet"].append({
            "roh": anfrage.data.decode("utf-8"), "timeout": timeout,
            "kopf": {k.lower(): v for k, v in anfrage.header_items()
                     if k.lower() != "x-api-key"}})
        return _Antwort(json.dumps(stand["roh"]).encode("utf-8"))

    monkeypatch.setattr(p.urllib.request, "urlopen", urlopen)
    return stand


# ------------------------------------------------------------ Goldstand

@pytest.mark.parametrize("name", sorted(FAELLE))
def test_alte_anfragen_gehen_byte_gleich_hinaus(netz, name):
    from app.services import ai_provider_service as p

    p.AnthropicAnbieter().frage(p.KiAnfrage(**FAELLE[name]), "sk-test", zeitlimit=12.0)
    gesendet = netz["gesendet"][-1]
    gold = GOLD["anfragen"][name]
    assert gesendet["roh"] == gold["roh"]
    assert gesendet["kopf"] == gold["kopf"]
    assert gesendet["timeout"] == gold["timeout"]
    assert "output_config" not in gesendet["roh"] and "cache_control" not in gesendet["roh"]


@pytest.mark.parametrize("name", sorted(ANTWORTEN))
def test_alte_auswertung_bleibt(name):
    from app.services import ai_provider_service as p

    neu = dataclasses.asdict(p.AnthropicAnbieter()._auswerten(ANTWORTEN[name],
                                                              "claude-opus-5-5"))
    gold = GOLD["auswertung"][name]
    assert {k: neu[k] for k in gold} == gold
    assert (neu["cache_lesen"], neu["cache_schreiben"], neu["cache_schreiben_5m"]) == (0, 0, 0)


def test_alte_kosten_und_schaetzung_bleiben_bis_auf_den_langen_haiku_prompt():
    from app.services import ai_budget_service as b
    from app.services import ai_provider_service as p

    for modell, (klein, null, lang, gespeichert) in GOLD["kosten"].items():
        assert p.kosten_cent(modell, 1000, 500) == pytest.approx(klein)
        assert p.kosten_cent(modell, 0, 0) == pytest.approx(null)
        assert p.kosten_cent(modell, 1000, 500, {modell: {"cent_ein": 7.0, "cent_aus": 9.0}}) \
            == pytest.approx(gespeichert)
        faktor = 5.0 if modell == "claude-haiku-5-5" else 1.0
        assert p.kosten_cent(modell, 150_000, 2000) == pytest.approx(lang * faktor)
    for modell, (eins, zwei) in GOLD["schaetzung"].items():
        assert b.schaetze_cent(modell, 4000, 2048) == pytest.approx(eins)
        assert b.schaetze_cent(modell, 0, 16000, {modell: {"cent_ein": 1.0, "cent_aus": 3.0}}) \
            == pytest.approx(zwei)


# --------------------------------------------------------------- Caching

def test_wissen_geht_als_blockliste_mit_cache_marke_hinaus(netz):
    from app.services import ai_provider_service as p

    p.AnthropicAnbieter().frage(p.KiAnfrage(
        auftrag="Regeln", wissen="Wissen", nachrichten=[{"rolle": "nutzer", "inhalt": "F"}],
        modell="claude-haiku-5-5", effort="low",
        ausgabeschema={"type": "object", "properties": {}}), "sk-test", zeitlimit=30.0)
    rumpf = json.loads(netz["gesendet"][-1]["roh"])
    assert rumpf["system"] == [
        {"type": "text", "text": "Regeln"},
        {"type": "text", "text": "Wissen", "cache_control": {"type": "ephemeral", "ttl": "1h"}}]
    assert rumpf["output_config"] == {"effort": "low", "format": {
        "type": "json_schema", "schema": {"type": "object", "properties": {}}}}
    for verboten in ("thinking", "tools", "tool_choice", "temperature"):
        assert verboten not in rumpf
    assert [n["role"] for n in rumpf["messages"]] == ["user"]
    assert netz["gesendet"][-1]["timeout"] == 30.0


def test_cache_felder_werden_gelesen():
    from app.services import ai_provider_service as p

    roh = {"stop_reason": "end_turn", "content": [{"type": "text", "text": "{}"}],
           "usage": {"input_tokens": 100, "output_tokens": 50,
                     "cache_read_input_tokens": 40_000, "cache_creation_input_tokens": 900,
                     "cache_creation": {"ephemeral_5m_input_tokens": 300,
                                        "ephemeral_1h_input_tokens": 500}}}
    antwort = p.AnthropicAnbieter()._auswerten(roh, "claude-haiku-5-5")
    # 100 ohne Aufschluesselung zaehlen als 1 h - der teurere Satz.
    assert (antwort.cache_lesen, antwort.cache_schreiben, antwort.cache_schreiben_5m) == (
        40_000, 600, 300)
    ohne = p.AnthropicAnbieter()._auswerten(
        {"usage": {"cache_creation_input_tokens": 700}}, "claude-haiku-5-5")
    assert (ohne.cache_schreiben, ohne.cache_schreiben_5m) == (700, 0)
    assert p.AnthropicAnbieter()._auswerten(ANTWORTEN["refusal"], "x").abbruchgrund == "refusal"


def test_kosten_mit_cache_preisen():
    from app.services import ai_provider_service as p

    million = 1_000_000
    # Haiku: Eingabe 10 Cent/MTok, Lesen 0,1x, Schreiben 1 h 2x, 5 min 1,25x - unter der
    # Schwelle von 100.000 Prompt-Token.
    assert p.kosten_cent("claude-haiku-5-5", 0, 0, cache_lesen=100_000) == pytest.approx(0.1)
    assert p.kosten_cent("claude-haiku-5-5", 0, 0, cache_schreiben=50_000) \
        == pytest.approx(1.0)
    assert p.kosten_cent("claude-haiku-5-5", 0, 0, cache_schreiben_5m=80_000) \
        == pytest.approx(1.0)
    # Sonnet 5.5 und Opus 5.5 lesen fuer 0,05x.
    assert p.kosten_cent("claude-sonnet-5-5", 0, 0, cache_lesen=million) == pytest.approx(10.0)
    assert p.kosten_cent("claude-opus-5-5", 0, 0, cache_lesen=million) == pytest.approx(20.0)
    # Die Schwelle misst die GANZE Eingabe (frisch + gelesen + geschrieben), und das
    # Fuenffache gilt fuer Eingabe UND Ausgabe.
    # 45k frisch + 50k gelesen = 95k: (45.000 + 5.000) * 10/1e6 + 300 * 50/1e6
    assert p.kosten_cent("claude-haiku-5-5", 45_000, 300, cache_lesen=50_000) \
        == pytest.approx(0.5 + 0.015)
    # 45k frisch + 60k gelesen = 105k: ((45.000 + 6.000) * 10/1e6 + 0,015) * 5
    assert p.kosten_cent("claude-haiku-5-5", 45_000, 300, cache_lesen=60_000) \
        == pytest.approx((0.51 + 0.015) * 5)
    # Genau 100.000 ist noch der kleine Satz ("100K oder weniger").
    assert p.kosten_cent("claude-haiku-5-5", 100_000, 0) == pytest.approx(1.0)


def test_gespeicherter_preis_ohne_faktoren_bucht_schreiben_nicht_als_null():
    """ai_settings_service mischt {**MODELLE, **preise}: ein Preis von vor dem Caching
    ersetzt den ganzen Eintrag. Die Faktoren kommen dann aus MODELLE bzw. der Vorgabe."""
    from app.services import ai_provider_service as p

    alt = {"claude-haiku-5-5": {"cent_ein": 10.0, "cent_aus": 50.0}}
    assert p.kosten_cent("claude-haiku-5-5", 0, 0, alt, cache_schreiben=50_000) \
        == pytest.approx(1.0)
    # ... und die Schwelle des langen Prompts kommt ebenfalls aus MODELLE.
    assert p.kosten_cent("claude-haiku-5-5", 0, 0, alt, cache_schreiben=500_000) \
        == pytest.approx(10.0 * 5)
    fremd = {"anderes-modell": {"cent_ein": 100.0, "cent_aus": 100.0}}
    assert p.kosten_cent("anderes-modell", 0, 0, fremd, cache_schreiben=1_000_000,
                         cache_lesen=1_000_000) == pytest.approx(200.0 + 10.0)


def test_schaetzung_rechnet_den_wissensblock_als_schreibvorgang():
    from app.services import ai_budget_service as b

    ohne = b.schaetze_cent("claude-haiku-5-5", 400, 2048)
    mit = b.schaetze_cent("claude-haiku-5-5", 400, 2048, cache_tokens=50_000)
    assert mit - ohne == pytest.approx(50_000 * 10 * 2 / 1_000_000)


# ------------------------------------------------ Deckel ohne Manager-Nutzer

def test_deckel_und_vorbuchung_ohne_nutzer(client):
    from app.db.session import SessionLocal
    from app.models.ai_usage import AiUsage
    from app.services import ai_budget_service as b

    werte = {"monatsbudget_cent": 20_000}
    with SessionLocal() as db:
        zeile = b.pruefe_deckel_und_reserviere(
            db, funktion="spieler_assistent", einstellungen=werte, modell="claude-haiku-5-5",
            geschaetzt_cent=3.0, unterdeckel_cent=2500)
        gebucht = db.get(AiUsage, zeile)
        assert (gebucht.user_id, gebucht.funktion, gebucht.status) == (
            None, "spieler_assistent", "laeuft")
        # Die laufende Vorbuchung zaehlt mit: ein Unterdeckel von 3 Cent ist erreicht.
        with pytest.raises(b.DeckelErreicht):
            b.pruefe_deckel_und_reserviere(
                db, funktion="spieler_assistent", einstellungen=werte,
                modell="claude-haiku-5-5", geschaetzt_cent=1.0, unterdeckel_cent=3)
        # Monatsdeckel ueber alle Funktionen.
        db.add(AiUsage(funktion="agent", modell="x", kosten_cent=20_000.0, status="ok"))
        db.commit()
        with pytest.raises(b.DeckelErreicht):
            b.pruefe_deckel_und_reserviere(
                db, funktion="spieler_assistent", einstellungen=werte,
                modell="claude-haiku-5-5", geschaetzt_cent=1.0, unterdeckel_cent=2500)


# ---------------------------------------------------------- Einstellungen

def test_spieler_auskunft_ist_ab_werk_aus_und_haiku(client):
    from app.db.session import SessionLocal
    from app.services import ai_settings_service as s

    with SessionLocal() as db:
        werte = s.hole_einstellungen(db)
    assert werte["funktionen"]["spieler_assistent"] is False
    assert all(werte["funktionen"][f] for f in ("crash_analyse", "config_assistent",
                                                "changelog", "agent"))
    assert werte["spieler_assistent"] == {
        "kanal_seite": False, "kanal_chat": False, "tagesgrenze": 20,
        "tagesgrenze_mitglied": 40, "tagesdeckel_alle": 1000, "deckel_cent": 2500}
    assert s.modell_fuer(werte, "spieler_assistent") == "claude-haiku-5-5"
    assert s.FUNKTIONEN["spieler_assistent"] == "Spieler-Auskunft"


def test_opus_ist_fuer_die_auskunft_gesperrt(client):
    from app.db.session import SessionLocal
    from app.services import ai_settings_service as s

    assert s.modell_fuer({"modelle": {"spieler_assistent": "claude-opus-5-5"}},
                         "spieler_assistent") == "claude-haiku-5-5"
    assert s.modell_fuer({"modelle": {"spieler_assistent": "claude-sonnet-5-5"}},
                         "spieler_assistent") == "claude-sonnet-5-5"
    assert s.modell_fuer({"modelle": {"agent": "claude-opus-5-5"}}, "agent") == \
        "claude-opus-5-5"
    assert set(s.modelle_fuer("spieler_assistent")) == {"claude-haiku-5-5",
                                                        "claude-sonnet-5-5"}
    with SessionLocal() as db:
        meldungen = s.speichere(db, {"modell_spieler_assistent": "claude-opus-5-5",
                                     "modell_agent": "claude-sonnet-5-5"})
        werte = s.hole_einstellungen(db)
        assert any("nicht waehlbar" in m for m in meldungen)
        assert werte["modelle"]["spieler_assistent"] == "claude-haiku-5-5"
        assert werte["modelle"]["agent"] == "claude-sonnet-5-5"
        s.speichere(db, {"spieler_assistent_kanal_seite": True,
                         "spieler_assistent_tagesgrenze": "25",
                         "spieler_assistent_deckel_cent": "-5"})
        werte = s.hole_einstellungen(db)
    assert werte["spieler_assistent"]["kanal_seite"] is True
    assert werte["spieler_assistent"]["kanal_chat"] is False
    assert werte["spieler_assistent"]["tagesgrenze"] == 25
    assert werte["spieler_assistent"]["deckel_cent"] == 0
