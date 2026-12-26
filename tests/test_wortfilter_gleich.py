"""Der Wortfilter steht zweimal: im Plugin (Chat) und auf der Spielerseite (Gruesse im Shop)."""
from __future__ import annotations

from pathlib import Path

import yaml

WURZEL = Path(__file__).resolve().parents[1]


def test_plugin_und_spielerseite_haben_ab_werk_dieselbe_liste():
    config = yaml.safe_load((WURZEL / "freimarken/paper/src/main/resources/config.yml").read_text(
        encoding="utf-8"))
    seite = [z.split("#", 1)[0].strip() for z in (WURZEL / "spielerseite/wortfilter.txt").read_text(
        encoding="utf-8").splitlines()]
    assert config["moderation"]["wortfilter"]["woerter"] == [z for z in seite if z]
    assert config["moderation"]["wortfilter"]["an"] is True
