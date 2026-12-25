"""Ordner, die der Manager selbst im Serverordner fuehrt.

Sie liegen dort und nicht unter data/, weil Verschieben nur auf demselben Laufwerk ohne Kopie
geht - eine Welt mit 20 GB waere sonst erst nach Minuten im Papierkorb. Jeder Dateiweg sperrt
sie (file_service._nicht_im_managerordner), Sicherung und Duplikat lassen sie aus: Wer hier
schreiben duerfte, setzte beim naechsten Start beliebige Dateien ein.
"""
from __future__ import annotations

PAPIERKORB = ".manager-papierkorb"
VORGEMERKT = ".manager-vorgemerkt"
HOCHLADEN = ".manager-hochladen"
ALLE = frozenset({PAPIERKORB, VORGEMERKT, HOCHLADEN})


def ist_manager_ordner(erster_teil: str) -> bool:
    """Windows streicht Punkte und Leerzeichen am Ende und kennt Datenstroeme (``x::$DATA``)."""
    return (erster_teil or "").split(":", 1)[0].rstrip(". ").lower() in ALLE
