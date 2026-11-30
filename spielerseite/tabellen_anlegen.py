"""Legt die eigenen Tabellen der Seite an, ohne die Seite zu starten.

``skripte/datenbank_einrichten.ps1`` ruft das auf, gleich nachdem das Konto der Seite seine
Rechte hat. Dann stehen die Tabellen schon, wenn das Konto des Managers seine Rechte
bekommt - MariaDB weist ein Recht ohne CREATE auf eine fehlende Tabelle ab -, und EIN Lauf
des Skripts reicht. Es ist derselbe Weg wie beim Start der Seite (``Datenquelle.richte_ein``
mit den Schritten aus ``schema.SCHRITTE``), keine zweite Liste.

Angelegt wird im eigenen Schema (``url``) und im Probenschema (``url.test``): Das Konto des
Managers bekommt auf beiden seine Rechte, und das Probenschema legt sonst nur ein Probenlauf
an. Eine Zeile je Schema; Exit 0, wenn beide stehen, sonst 1. Kein Kennwort in der Ausgabe
(``genauer_satz`` nennt nur Rechner, Schema und Fehlernummer).

    python -m spielerseite.tabellen_anlegen
"""
from __future__ import annotations

import sys

from spielerseite.datenbank import DatenFehler, Datenquelle
from spielerseite.einstellungen import Einstellungen


def lege_an(einstellungen: Einstellungen) -> str | None:
    """Die eigenen Tabellen eines Schemas. Gibt den Fehlersatz oder None."""
    quelle = Datenquelle(einstellungen)
    try:
        quelle.richte_ein()
    except DatenFehler as fehler:
        return fehler.genauer or str(fehler)
    finally:
        quelle.verwirf()
    return None


def main() -> int:
    gescheitert = 0
    for name, probenbetrieb in (("eigenes Schema", False), ("Probenschema", True)):
        try:
            fehler = lege_an(Einstellungen(probenbetrieb=probenbetrieb))
        except ValueError as falsch:  # eine Einstellung der Seite ist ungueltig
            fehler = "Einstellungen der Seite: " + str(falsch).splitlines()[0]
        if fehler is None:
            print("Tabellen der Seite stehen (" + name + ").")
        else:
            gescheitert += 1
            print("Tabellen der Seite NICHT angelegt (" + name + "): " + fehler)
    return 1 if gescheitert else 0


if __name__ == "__main__":
    sys.exit(main())
