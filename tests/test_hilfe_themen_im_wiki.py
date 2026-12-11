"""Kreuzprobe Plugin <-> Spielerseite: jedes Thema des Mini-Wikis hat seine Wiki-Seite.

/hilfe <thema> und /wiki <thema> im Plugin verlinken <hilfe.wiki-adresse>/<thema>. Die
Spielerseite liefert /wiki/<name> nur fuer eine Datei spielerseite/wiki/<name>.md - ein
Thema ohne Datei waere ein Link auf "Nicht gefunden", und keine Gradle-Probe sieht es.
"""
from __future__ import annotations

from pathlib import Path

import yaml

WURZEL = Path(__file__).resolve().parents[1]
CONFIG = WURZEL / "freimarken" / "paper" / "src" / "main" / "resources" / "config.yml"
WIKI = WURZEL / "spielerseite" / "wiki"


def themen(config: Path = CONFIG) -> list[str]:
    daten = yaml.safe_load(config.read_text(encoding="utf-8"))
    return list(((daten.get("hilfe") or {}).get("themen") or {}).keys())


def ohne_seite(liste: list[str], wiki: Path = WIKI) -> list[str]:
    return [t for t in liste if not (wiki / f"{t}.md").is_file()]


def test_es_gibt_themen():
    # Leer liefe die zweite Probe immer gruen.
    assert len(themen()) >= 5


def test_jedes_thema_hat_eine_wiki_seite():
    assert ohne_seite(themen()) == []
