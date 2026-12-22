"""Eine Lieferung fuer den NAS-Eingang freigeben [R58]. Laeuft auf dem Entwickler-PC.

Aufruf:  python -I scripts/eingang_freigeben.py <quelle> <ziel> [--basis <hex>]

Spiegelt ``quelle`` nach ``ziel`` (neue und geaenderte Dateien kopieren, Dateien in ``ziel``
loeschen, die es in ``quelle`` nicht gibt) und schreibt ALS LETZTES die Fertig-Marke
``fertig.txt``: Zeile 1 der Abdruck des Inhalts, danach optional ``basis: <hex>`` und
``freigegeben: <Zeit>``. Eine alte Marke faellt vorher weg - ein Spiegel, der mitten im
Kopieren abgegriffen wird, sieht so nie eine Marke zu halbem Inhalt.
"""
from __future__ import annotations

import argparse
import shutil
import sys
import time
from pathlib import Path

# Mit -I ist das Arbeitsverzeichnis nicht im Suchpfad.
sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

from app.services import eingang_service as E  # noqa: E402

AUSLASSEN = ("werkzeug", "__pycache__")


def _zaehlt(rel: Path) -> bool:
    return not (any(t in AUSLASSEN for t in rel.parts) or rel.suffix == ".pyc"
                or rel.name == E.MARKE)


def _dateien(ordner: Path) -> dict[str, Path]:
    return {p.relative_to(ordner).as_posix(): p for p in sorted(ordner.rglob("*"))
            if p.is_file() and _zaehlt(p.relative_to(ordner))}


def spiegle(quelle: Path, ziel: Path) -> None:
    ziel.mkdir(parents=True, exist_ok=True)
    gewollt = _dateien(quelle)
    for rel, datei in gewollt.items():
        bild = ziel / rel
        if bild.is_file() and bild.read_bytes() == datei.read_bytes():
            continue
        bild.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(datei, bild)
    # Alles in ziel ohne Gegenstueck in quelle weg (Marke ist schon entfernt).
    for datei in sorted(ziel.rglob("*"), reverse=True):
        if datei.is_file() and datei.relative_to(ziel).as_posix() not in gewollt:
            datei.unlink()
    for ordner in sorted((p for p in ziel.rglob("*") if p.is_dir()), reverse=True):
        if not any(ordner.iterdir()):
            ordner.rmdir()


def freigeben(quelle: Path, ziel: Path, basis: str | None = None) -> tuple[int, int, str]:
    (ziel / E.MARKE).unlink(missing_ok=True)
    spiegle(quelle, ziel)
    abdruck = E.ordner_abdruck(ziel)
    zeilen = [abdruck]
    if basis:
        zeilen.append("basis: " + basis)
    zeilen.append("freigegeben: " + time.strftime("%Y-%m-%dT%H:%M:%S"))
    # Als Letztes: erst mit der Marke gilt die Lieferung.
    (ziel / E.MARKE).write_text("\n".join(zeilen) + "\n", encoding="utf-8", newline="\n")
    if E.vollstaendig(ziel) is None:
        raise RuntimeError("Gegenpruefung gescheitert: Inhalt passt nicht zur Marke.")
    gesamt = list(_dateien(ziel).values())
    return len(gesamt), sum(p.stat().st_size for p in gesamt), abdruck


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description="Lieferung fuer den NAS-Eingang freigeben")
    ap.add_argument("quelle")
    ap.add_argument("ziel")
    ap.add_argument("--basis", default=None, help="Abdruck der Live-Welt, aus der sie entstand")
    args = ap.parse_args(argv)
    quelle, ziel = Path(args.quelle), Path(args.ziel)
    try:
        if not quelle.is_dir():
            raise RuntimeError("Quelle ist kein Ordner: " + str(quelle))
        if quelle.resolve() == ziel.resolve():
            raise RuntimeError("Quelle und Ziel sind derselbe Ordner.")
        n, groesse, abdruck = freigeben(quelle, ziel, args.basis)
    except Exception as fehler:  # noqa: BLE001
        print("FEHLER: " + str(fehler), file=sys.stderr)
        return 1
    print("Freigegeben: %d Dateien, %d Bytes, Abdruck %s... -> %s" % (n, groesse, abdruck[:12], ziel))
    return 0


if __name__ == "__main__":
    sys.exit(main())
