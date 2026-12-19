"""Attrappen fuer die Proben der Spieler-Auskunft (test_ki_spieler, test_ki_spieler_takt).

* WISSEN aus einem synthetischen Wiki in tmp_path - nie die echte config.yml.
* SPIELSCHEMA als SQLite im Speicher mit ``ki_fragen`` (10.2) und ``spielernamen``;
  ``freimarken_db_service.frage`` zeigt darauf und haelt denselben SELECT-Riegel.
* ANBIETER: ``AnthropicAnbieter.frage`` schreibt jede Anfrage mit und antwortet mit dem
  naechsten Eintrag aus ``antworten`` (Vorgabe: eine gueltige JSON-Antwort). Nie Netz.
* KONSOLE: ``process_service.is_running`` und ``send_console_command`` (mit ``leise``).
"""
from __future__ import annotations

import json
import sqlite3
from datetime import datetime, timedelta, timezone

from app.services.ai_provider_service import KiAntwort

SCHEMA_SPIEL = (
    "CREATE TABLE ki_fragen (nummer INTEGER PRIMARY KEY AUTOINCREMENT,"
    " spieler TEXT NOT NULL, text TEXT NOT NULL, gestellt_am TEXT NOT NULL,"
    " zustand TEXT NOT NULL, antwort TEXT NULL, seite TEXT NULL,"
    " beantwortet_am TEXT NULL, zugestellt_am TEXT NULL)",
    "CREATE TABLE ki_hinweis (spieler TEXT NOT NULL PRIMARY KEY, bestaetigt_am TEXT NOT NULL)",
    "CREATE TABLE spielernamen (spieler TEXT, name TEXT, zuletzt TEXT)",
    "CREATE TABLE mitgliedsrechte (spieler TEXT NOT NULL, knoten TEXT NOT NULL,"
    " bis TEXT NOT NULL, beleg TEXT NOT NULL, geaendert_am TEXT NOT NULL,"
    " PRIMARY KEY (spieler, knoten))",
)

ANNA = "11111111-aaaa-4aaa-8aaa-111111111111"
BERT = "22222222-bbbb-4bbb-8bbb-222222222222"

WIKI = {
    "geld": "---\ntitel: Geld\nkategorie: Handel\nreihenfolge: 1\n---\n"
            "Mark verdienst du mit deinem Beruf. Am Markt verkaufst du Waren.\n",
    "berufe": "---\ntitel: Berufe\nkategorie: Arbeit\nreihenfolge: 2\n---\n"
              "Waehle einen Beruf mit /beruf.\n",
    "regeln": "---\ntitel: Regeln\nkategorie: Bund\nreihenfolge: 3\n---\nSei freundlich.\n",
}


def zeit_text(wann: datetime | None = None) -> str:
    zeit = wann or datetime.now(timezone.utc)
    return zeit.astimezone(timezone.utc).replace(tzinfo=None).isoformat(" ")


def baue_wissen(tmp_path):
    from app.services import ki_wissen_service as kw

    ordner = tmp_path / "wiki_ki"
    ordner.mkdir(exist_ok=True)
    for name, text in WIKI.items():
        (ordner / (name + ".md")).write_text(text, encoding="utf-8", newline="\n")
    return kw.baue(wiki_ordner=ordner, vorlage_text=None, sprache_text=None,
                   config_text="kasse:\n  startguthaben: 50000\n")


def json_antwort(antwort: str = "Mit deinem Beruf verdienst du Mark.",
                 seiten=("geld",), thema: str = "spiel", **mehr) -> KiAntwort:
    werte = dict(text=json.dumps({"thema": thema, "antwort": antwort,
                                  "seiten": list(seiten)}),
                 modell="claude-haiku-5-5", tokens_ein=120, tokens_aus=80,
                 abbruchgrund="ende", cache_lesen=40_000, cache_schreiben=0)
    werte.update(mehr)
    return KiAntwort(**werte)


class Anbieter:
    """Ersetzt AnthropicAnbieter.frage - kein Netz."""

    def __init__(self, monkeypatch):
        from app.services import ai_provider_service as p

        self.anfragen: list = []
        self.antworten: list = []
        self.fehler: Exception | None = None

        def frage(_selbst, anfrage, schluessel, *, zeitlimit=600.0):
            self.anfragen.append({"anfrage": anfrage, "schluessel": schluessel,
                                  "zeitlimit": zeitlimit})
            if self.fehler is not None:
                raise self.fehler
            if self.antworten:
                return self.antworten.pop(0)
            return json_antwort()

        monkeypatch.setattr(p.AnthropicAnbieter, "frage", frage)


class Spiel:
    """Das Spielschema eines Freimarken-Servers und seine Konsole."""

    def __init__(self, monkeypatch):
        from app.services import freimarken_db_service as fdb
        from app.services import process_service

        self.db = sqlite3.connect(":memory:", check_same_thread=False)
        for satz in SCHEMA_SPIEL:
            self.db.execute(satz)
        self.laeuft = True
        self.gesendet: list[dict] = []
        self.abfragen: list[str] = []

        def frage(server, sql, werte=None, *, grenze=500):
            assert sql.strip().lower().startswith("select"), sql
            self.abfragen.append(sql)
            zeiger = self.db.execute(sql.strip(), werte or {})
            spalten = [b[0] for b in zeiger.description]
            return [dict(zip(spalten, z)) for z in zeiger.fetchmany(grenze)]

        def sende(db, server, befehl, user_id, *, system_fallback=True, leise=""):
            self.gesendet.append({"befehl": befehl, "user_id": user_id, "leise": leise,
                                  "system_fallback": system_fallback,
                                  "server_id": server.id})
            if not self.laeuft:
                return False, "Server ist nicht aktiv."
            return True, "Gesendet."

        monkeypatch.setattr(fdb, "frage", frage)
        monkeypatch.setattr(process_service, "send_console_command", sende)
        monkeypatch.setattr(process_service, "is_running", lambda server_id: self.laeuft)

    def frage(self, spieler: str, text: str, wann: datetime | None = None) -> int:
        zeiger = self.db.execute(
            "INSERT INTO ki_fragen (spieler, text, gestellt_am, zustand) VALUES (?, ?, ?, ?)",
            (spieler, text, zeit_text(wann), "offen"))
        self.db.commit()
        return int(zeiger.lastrowid)

    def name(self, spieler: str, name: str) -> None:
        self.db.execute("INSERT INTO spielernamen VALUES (?, ?, ?)",
                        (spieler, name, "2026-12-01"))
        self.db.commit()


def seitenfrage(engine, nummer: str, spieler: str, text: str,
                wann: datetime | None = None) -> None:
    with engine.begin() as v:
        v.exec_driver_sql("INSERT INTO ki_fragen VALUES (?, ?, ?, ?)",
                          (nummer, spieler, text, zeit_text(wann)))


def mitglied(engine, spieler: str, *, tage: int = 10) -> None:
    with engine.begin() as v:
        v.exec_driver_sql("INSERT INTO mitglieder_spiegel VALUES (?, ?, ?)",
                          (spieler, "foerderer",
                           zeit_text(datetime.now(timezone.utc) + timedelta(days=tage))))


def einschalten(db, *, seite: bool = True, chat: bool = True, schluessel: bool = True,
                **grenzen) -> None:
    """Global an, Funktion an, Kanaele nach Wunsch - und ein Schluessel als Platzhalter
    (``hole_schluessel`` ersetzt die Probe selbst)."""
    from app.models.app_setting import AppSetting
    from app.services import ai_settings_service as s

    werte = {"aktiv": True, "funktion_spieler_assistent": True,
             "spieler_assistent_kanal_seite": seite, "spieler_assistent_kanal_chat": chat}
    werte.update({"spieler_assistent_" + k: v for k, v in grenzen.items()})
    s.speichere(db, werte)
    if schluessel and db.query(AppSetting).filter(AppSetting.key == s.SCHLUESSEL_KEY).first() \
            is None:
        db.add(AppSetting(key=s.SCHLUESSEL_KEY, value="platzhalter"))
        db.commit()


def lege_server(db, tmp_path, name: str = "stadt", port: int = 25933):
    from app.models.server import Server

    server = Server(name=name, slug=name, server_type="paper", mc_version="26.3",
                    base_path=str(tmp_path / name), port=port, status="running",
                    start_mode="command", start_command="x", freimarken_enabled=True)
    db.add(server)
    db.commit()
    db.refresh(server)
    return server
