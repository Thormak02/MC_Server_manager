"""Die Seiten der Spielerseite - je Bereich ein Modul mit einem ``router``.

SO HÄNGT SICH EINE NEUE SEITE EIN (Ranglisten, Städte, Bann- und Teamliste):

1. Ein Modul ``spielerseite/seiten/<bereich>.py`` mit ``router = APIRouter()`` und
   gewöhnlichen ``def``-Routen (uvicorn führt sie in einem Arbeitsfaden aus; die
   Datenbankfristen schützen ihn).
2. Das Modul in ``ALLE`` unten eintragen. ``main.create_app`` bindet genau diese Liste ein.
3. Daten nur über ``.frage(SQL_..., werte, grenze=...)`` - öffentliche Seiten über
   ``von(request).oeffentlich`` (den Zwischenspeicher), die Seiten EINES Spielers über
   ``von(request).quelle``:
   - Jede Abfrage ist eine Modulkonstante ``SQL_<NAME>``, die mit ``SELECT`` beginnt. Die
     Probe gegen das echte Probenschema findet sie daran und führt jede einmal aus, und
     eine Quelltextprobe hält fest, dass jeder Aufruf eine solche Konstante nennt.
   - Jede Tabelle und Spalte, die ein Satz liest, steht in ``lesrechte.json``; liest er
     mehr als eine Tabelle, trägt jede Spalte ihren Alias (``g.eigentuemer``).
   - Wer ein ``LIMIT :grenze`` führt, reicht DIESELBE Zahl als ``grenze`` herein.
   - Zeiten als ``:jetzt`` aus der Uhr (``fuer_datenbank(von(request).uhr())``), nie
     ``NOW()``; über den Zwischenspeicher mit ``oeffentlich.stichzeit(...)``.
   - Namen über ``namen.oeffentliche_namen(leser, kennungen, einstellungen)`` - nur Bann- und
     Teamliste nehmen ``namen_fuer``.
4. Rendern über ``darstellung.zeige(request, "<vorlage>.html", titel=..., ...)``; die
   Vorlage erweitert ``base.html``. Scheitert die Datenbank, ``except DatenFehler as f``
   und ``fehler=f.satz`` mitgeben - die Seite zeigt dann den Satz statt der Daten.
5. Öffentliche Seiten brauchen keine Sitzung. Seiten mit Daten EINES Spielers gehören in
   ``konto.py`` (oder prüfen die Sitzung mit dessen ``_angemeldet``, wie ``shop.py``) und
   in ``PRIVATE_PFADE`` (main.py), damit nichts davon zwischengespeichert wird.
6. Die Navigation in ``base.html`` nennt die Pfade: ``/termine``, ``/ranglisten``,
   ``/staedte``, ``/chronik``, ``/bannliste``, ``/team``, ``/shop``, ``/altfurt``, ``/bundesprojekte``, ``/auftragsbrett``, ``/markt``, ``/wiki``, ``/karten``; ``/karte/``
   liefert Caddy (BlueMap). ``/fragen`` (die Auskunft) nur, solange sie an ist
   (``Laufzeit.auskunft_an``).
7. Daten aus dem EIGENEN Schema (Shop, Abzeichen) über ``.frage_eigen(EIGEN_..., werte,
   grenze=...)`` - öffentlich ebenfalls über den Zwischenspeicher.
"""
from __future__ import annotations

from fastapi import APIRouter

from spielerseite.seiten import (allgemein, altfurt, anmeldung, auftragsbrett, aushang, bundesprojekte,
                                 chronik, entbannung, fragen, konto, markt, ranglisten, shop,
                                 staedte, termine, vertrag, wiki)

ALLE: list[APIRouter] = [allgemein.router, ranglisten.router, staedte.router, aushang.router,
                         termine.router, chronik.router, anmeldung.router, konto.router, shop.router, vertrag.router,
                         altfurt.router, bundesprojekte.router, wiki.router, auftragsbrett.router,
                         entbannung.router, markt.router, fragen.router]
