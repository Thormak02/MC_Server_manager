"""Die Kennzahlen der Startseite - was die Datenbank sicher weiß.

- Spieler: die Zeilen in ``spielernamen``, also jeder, den der Server mit Namen kennt.
  Das Plugin trägt auf drei Wegen ein: bei jedem Beitritt; bei einem im Vorab-Ereignis
  mit ``KICK_BANNED`` abgewiesenen Anmeldeversuch, bei keinem anders abgewiesenen (im
  Plugin setzt das nur die Strafwache, ein Plugin-Bann; ein Nachbarplugin, das mit
  ``KICK_BANNED`` abweist, zählt mit); und einmal beim Start aus den Spielern, die der
  Server kennt, für jeden, der noch keine Zeile hat. Darum zählt auch, wer zuletzt vor
  diesem Schemaschritt da war. Bricht das Nachtragen ab, fehlen die übrigen bis zum
  nächsten Start. Ein Bann allein in ``banned-players.json`` schreibt keine Zeile (Paper
  prüft ihn erst nach dem Vorab-Ereignis) - die Bannliste der Seite zeigt ohnehin nur
  Plugin-Strafen.
- Freistädte: die aktiven, mit derselben Bedingung wie das Verzeichnis
  (``staedte.AKTIVE_STADT``).

NICHT darunter: "gerade online". Das weiß die Datenbank nicht, und die Seite liest nur sie
(Plan 12b.5) - eine Zahl daraus wäre geraten.

COUNT über die Schlüsselspalte und nicht ``COUNT(*)``: Bei einem spaltenweise vergebenen
Leserecht ist dann eindeutig, welche Spalte gelesen wird (``lesrechte.json``).
"""
from __future__ import annotations

from typing import Any

from spielerseite.staedte import AKTIVE_STADT

SQL_SPIELER_ZAHL = "SELECT COUNT(spieler) AS zahl FROM spielernamen"

SQL_FREISTAEDTE_ZAHL = "SELECT COUNT(s.id) AS zahl FROM parzellen s WHERE " + AKTIVE_STADT


def _zahl(zeilen: list[dict[str, Any]]) -> int:
    return int(zeilen[0].get("zahl") or 0) if zeilen else 0


def lies_kennzahlen(leser: Any) -> dict[str, int]:
    """``{"spieler": ..., "freistaedte": ...}`` - ein DatenFehler geht an den Aufrufer."""
    return {
        "spieler": _zahl(leser.frage(SQL_SPIELER_ZAHL, grenze=1)),
        "freistaedte": _zahl(leser.frage(SQL_FREISTAEDTE_ZAHL, grenze=1)),
    }
