"""Probenumgebung der Spielerseite - EIGENE, nicht tests/conftest.py des Managers.

Dessen Autouse-Fixtures laden Module des Managers für jede Probe; hier darf davon nichts
in den Prozess (Plan 12b.6). Die Bausteine stehen in ``hilfen.py``.
"""
from __future__ import annotations

import os

import pytest

from spielerseite.tests.hilfen import Aufbau, baue


@pytest.fixture(autouse=True)
def _ohne_fms_umgebung(monkeypatch: pytest.MonkeyPatch) -> None:
    """Eine FMS_-Variable aus der Umgebung des Rechners darf keine Probe verstellen."""
    for name in list(os.environ):
        if name.upper().startswith("FMS_"):
            monkeypatch.delenv(name)


@pytest.fixture
def aufbau() -> Aufbau:
    return baue()
