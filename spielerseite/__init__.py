"""Die Spielerseite der Freimarken - ein eigener Dienst neben dem Manager.

Plan 12b.1 sagt den Grund: Der Manager darf alles und ist nur intern erreichbar, die
Spielerseite ist öffentlich und darf fast nichts. Darum ein eigenes Paket mit eigenem
Prozess (``uvicorn spielerseite.main:app``), eigenen Einstellungen (Präfix ``FMS_``), einem
eigenen Datenbankbenutzer und eigenen Proben unter ``spielerseite/tests``.

Aus dem Paket des Managers wird NICHTS geladen. Schon dessen Sitzungsmodul baut beim
Laden eine Engine auf die Manager-SQLite und liest dessen ``.env``; eine Probe unter
``tests/test_grenzen.py`` hält das über alle Dateien dieses Pakets fest.

Aufbau in einem Satz je Modul:

- ``main``           baut die App (``create_app``) - ohne die Prozessverwaltung des Managers.
- ``einstellungen``  alle Zahlen und Adressen, aus ``data/spielerseite/.env``.
- ``uhr``            die EINE Stelle, an der die Zeit gelesen wird (Naht für die Proben).
- ``zugang``         liest ``data/spielerseite/zugang.properties`` (nie im Repo).
- ``datenbank``      die Lesefunktion fürs Spielschema und der Zugang zum eigenen Schema.
- ``schema``         die Schrittliste der eigenen Tabellen.
- ``sicherheit``     Kopfzeilen und die Same-Origin-Prüfung für jeden POST.
- ``bremse``         die Bremse der Code-Eingabe, nur im Arbeitsspeicher.
- ``verknuepfung``   Code normalisieren, Hash bilden, einlösen.
- ``sitzung``        Sitzungstoken, Cookie, Leerlauf und Höchstdauer.
- ``namen``          Spielernamen aus der Tabelle ``spielernamen``.
- ``profil``, ``meldungen``  was ein verknüpfter Spieler über sich sieht.
- ``anzeige``, ``darstellung``  Jinja-Filter und das Rendern der Vorlagen.
- ``seiten``         die Router; dort hängen sich weitere Seiten ein.
"""
