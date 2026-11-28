"""Proben der Spielerseite - mit eigenem conftest, unabhängig von tests/ des Managers.

Lauf aus dem Repo-Wurzelordner:
    .venv/Scripts/python.exe -m pytest spielerseite/tests -q -p no:cacheprovider

Das ``__init__.py`` macht den Ordner zum Paket ``spielerseite.tests``. So kollidieren
gleichnamige Probendateien nicht mit denen unter ``tests/``, falls jemand beide Bäume in
einem Lauf sammelt.
"""
