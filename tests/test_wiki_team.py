"""Das Team-Wiki (/wiki): wer es sieht, wer schreibt, was der Darsteller durchlaesst.

Rollen: ohne Anmeldung -> /login, View-Only 403, Moderator liest, Admin bearbeitet.
Der Import legt nur fehlende Seiten an - nie eine vorhandene, nie eine geloeschte.
Alle Inhalte hier sind ERFUNDEN: das Repo ist oeffentlich. Die Startseiten liegen in
app/assets/wiki_team (ebenfalls oeffentlich), die gepflegten Seiten in der Manager-Datenbank.
"""
from __future__ import annotations

import time

import pytest

from app.services import wiki_markdown as md


def _anmelden(client, rolle, name):
    from app.core.security import hash_password
    from app.db.session import SessionLocal
    from app.models.user import User

    with SessionLocal() as db:
        db.add(User(username=name, password_hash=hash_password("Egal12345!"), role=rolle,
                    is_active=True))
        db.commit()
    assert client.post("/login", data={"username": name, "password": "Egal12345!"},
                       follow_redirects=False).status_code == 303


def _seite(slug="probe", titel="Probeseite", inhalt="Hallo **Welt**", kategorie="Betrieb"):
    from app.db.session import SessionLocal
    from app.services import wiki_service as ws

    with SessionLocal() as db:
        ws.anlegen(db, slug=slug, titel=titel, kategorie=kategorie, inhalt=inhalt,
                   autor="vorbereitung")


def _neu(client, **werte):
    daten = {"slug": "", "titel": "T", "kategorie": "Moderation", "inhalt": ""}
    daten.update(werte)
    return client.post("/wiki/neu", data=daten, follow_redirects=False)


# ------------------------------------------------------------------ Rollen

@pytest.mark.parametrize("pfad", ["/wiki", "/wiki/seite/probe", "/wiki/neu",
                                  "/wiki/seite/probe/versionen"])
def test_wiki_ohne_anmeldung_geht_es_zur_anmeldung(client, pfad):
    antwort = client.get(pfad, follow_redirects=False)
    assert antwort.status_code == 303 and antwort.headers["location"].split("?")[0] == "/login"


@pytest.mark.parametrize("pfad", ["/wiki", "/wiki/seite/probe"])
def test_wiki_view_only_sieht_nichts(client, pfad):
    _seite()
    _anmelden(client, "view_only", "gast")
    assert client.get(pfad, follow_redirects=False).status_code == 403
    assert _neu(client, titel="X").status_code == 403


def test_wiki_moderator_liest_aber_schreibt_nicht(client):
    _seite()
    _anmelden(client, "moderator", "mod")
    start = client.get("/wiki")
    assert start.status_code == 200 and "Probeseite" in start.text
    assert "Neue Seite" not in start.text and "/wiki/import" not in start.text
    seite = client.get("/wiki/seite/probe")
    assert seite.status_code == 200 and "<strong>Welt</strong>" in seite.text
    assert "/bearbeiten" not in seite.text
    assert client.get("/wiki/seite/probe/versionen").status_code == 200
    assert client.get("/wiki/seite/probe/versionen/1").status_code == 200
    # Jeder Schreibweg ist zu.
    assert client.get("/wiki/neu", follow_redirects=False).status_code == 403
    assert _neu(client, titel="X").status_code == 403
    assert client.post("/wiki/seite/probe/bearbeiten", data={"titel": "Y", "kategorie": "Betrieb",
                       "inhalt": "", "basis_version": "1"}).status_code == 403
    assert client.post("/wiki/seite/probe/loeschen").status_code == 403
    assert client.post("/wiki/seite/probe/wiederherstellen").status_code == 403
    assert client.post("/wiki/import").status_code == 403


def test_wiki_menue_zeigt_den_link_ab_moderator(client):
    """Seit dem 10.12. ein Reiter im Freimarken-Bereich, kein eigener Menuepunkt."""
    _anmelden(client, "moderator", "mod")
    assert 'href="/wiki"' in client.get("/freimarken").text
    seite = client.get("/wiki").text
    assert 'href="/wiki"' in seite
    assert '<a href="/freimarken" class="active">Freimarken</a>' in seite


def test_wiki_admin_legt_an_bearbeitet_und_loescht(client):
    _anmelden(client, "admin", "chef")
    antwort = _neu(client, titel="Erste Seite", inhalt="eins")
    assert antwort.status_code == 303
    assert antwort.headers["location"] == "/wiki/seite/erste-seite"

    antwort = client.post("/wiki/seite/erste-seite/bearbeiten", data={
        "titel": "Erste Seite", "kategorie": "Notfaelle", "inhalt": "zwei", "basis_version": "1"},
        follow_redirects=False)
    assert antwort.status_code == 303
    seite = client.get("/wiki/seite/erste-seite").text
    assert "zwei" in seite and "Fassung 2" in seite

    versionen = client.get("/wiki/seite/erste-seite/versionen").text
    assert "chef" in versionen and "angelegt" in versionen and "geändert" in versionen
    assert "eins" in client.get("/wiki/seite/erste-seite/versionen/1").text

    assert client.post("/wiki/seite/erste-seite/loeschen",
                       follow_redirects=False).status_code == 303
    assert "Keine Treffer" in client.get("/wiki?q=zwei").text
    # Der Admin sieht die geloeschte Seite noch und holt sie zurueck.
    assert client.get("/wiki/seite/erste-seite").status_code == 200
    client.post("/wiki/seite/erste-seite/wiederherstellen")
    assert "Erste Seite" in client.get("/wiki?q=zwei").text


def test_wiki_moderator_sieht_geloeschte_seite_nicht(client):
    from app.db.session import SessionLocal
    from app.services import wiki_service as ws

    _seite()
    with SessionLocal() as db:
        ws.loeschen(db, ws.hole(db, "probe"), "jemand")
    _anmelden(client, "moderator", "mod")
    assert client.get("/wiki/seite/probe").status_code == 404


def test_wiki_zwei_bearbeiter_ueberschreiben_sich_nicht_stumm(client):
    _seite()
    _anmelden(client, "super_admin", "oben")
    daten = {"titel": "Probeseite", "kategorie": "Betrieb", "basis_version": "1"}
    assert client.post("/wiki/seite/probe/bearbeiten", data={**daten, "inhalt": "A"},
                       follow_redirects=False).status_code == 303
    zweite = client.post("/wiki/seite/probe/bearbeiten", data={**daten, "inhalt": "B"},
                         follow_redirects=False)
    assert zweite.status_code == 400 and "inzwischen" in zweite.text
    assert "<p>A</p>" in client.get("/wiki/seite/probe").text


def test_wiki_ungueltige_eingaben(client):
    _anmelden(client, "admin", "chef")
    assert _neu(client, titel="").status_code == 400
    assert _neu(client, titel="X", kategorie="Geheim").status_code == 400
    assert _neu(client, titel="X", slug="../boese").status_code == 400
    assert _neu(client, titel="Doppelt").status_code == 303
    assert _neu(client, titel="Doppelt").status_code == 400


def test_wiki_suche_und_kategorie(client):
    _seite("a", "Alpha", "der Schluessel steht hier", "Betrieb")
    _seite("b", "Beta", "nichts", "Moderation")
    _anmelden(client, "moderator", "mod")
    treffer = client.get("/wiki?q=SCHLUESSEL").text
    assert "Alpha" in treffer and "Beta" not in treffer and "steht hier" in treffer
    nur = client.get("/wiki?kategorie=Moderation").text
    assert "Beta" in nur and "Alpha" not in nur
    # % und _ sind gewoehnliche Zeichen, kein Platzhalter.
    assert "Alpha" not in client.get("/wiki?q=%25").text


def test_wiki_audit_vermerkt_aenderungen(client):
    from sqlalchemy import select

    from app.db.session import SessionLocal
    from app.models.audit_log import AuditLog

    _anmelden(client, "admin", "chef")
    _neu(client, titel="Vermerkt")
    with SessionLocal() as db:
        aktionen = [a.action for a in db.scalars(select(AuditLog))]
    assert "wiki.angelegt" in aktionen


# ------------------------------------------------------------------ XSS

BOESE = [
    "<script>alert(1)</script>",
    '<img src=x onerror="alert(1)">',
    "[klick](javascript:alert(1))",
    "[klick](JaVaScRiPt:alert(1))",
    "[klick](data:text/html;base64,PHNjcmlwdD4=)",
    "[klick](//fremd.example/x)",
    '[klick](https://ok.example/"onmouseover="alert(1))',
    "[klick](/pfad\\@fremd)",
    "`<b>im code</b>`",
    "```\n<script>x</script>\n```",
    "| <svg onload=alert(1)> | b |\n|---|---|\n| c | d |",
    "# <iframe src=x>",
    "> <a href=javascript:x>",
    "[[slug|<script>x</script>]]",
]


@pytest.mark.parametrize("text", BOESE)
def test_wiki_darsteller_laesst_kein_html_durch(text):
    aus = md.rendern(text)
    klein = aus.lower()
    for verboten in ("<script", "<img", "<svg", "<iframe", "<a href=javascript",
                     'href="javascript', 'href="data:', 'href="//'):
        assert verboten not in klein, (text, aus)
    assert 'onmouseover="' not in klein and "onerror=\"" not in klein


def test_wiki_darsteller_baut_die_erlaubten_auszeichnungen():
    aus = md.rendern("## Kopf\n\n- eins\n- **zwei**\n\n1. a\n2. b\n\n"
                     "[extern](https://beispiel.example/) [intern](/wiki) [[andere-seite]]\n\n"
                     "| A | B |\n|---|---|\n| `x` | *y* |")
    assert "<h3>Kopf</h3>" in aus
    assert "<ul><li>eins</li><li><strong>zwei</strong></li></ul>" in aus
    assert "<ol><li>a</li><li>b</li></ol>" in aus
    assert '<a href="https://beispiel.example/" rel="noopener noreferrer" target="_blank">' in aus
    assert '<a href="/wiki">intern</a>' in aus
    assert '<a href="/wiki/seite/andere-seite">andere-seite</a>' in aus
    assert "<th>A</th>" in aus and "<td><code>x</code></td>" in aus and "<em>y</em>" in aus


def test_wiki_seite_zeigt_boesen_text_nur_als_text(client):
    _seite(inhalt="<script>alert('x')</script>", titel="<b>Titel</b>")
    _anmelden(client, "moderator", "mod")
    seite = client.get("/wiki/seite/probe").text
    assert "<script>alert" not in seite and "&lt;script&gt;" in seite
    assert "<b>Titel</b>" not in seite


def test_wiki_darsteller_friert_bei_langen_zeilen_nicht_ein():
    nl = chr(10)
    stuecke = ["*" * 20000, "`" + "a" * 50000, "[" * 20000, "**a" * 10000,
               "[x](" + "a" * 20000, "[[" + "a" * 20000,
               # ReDoS-Faelle: langer Leerraum mit einem Zeichen dahinter, je Zeilenmuster.
               "# a" + " " * 5000 + "x", "#### a" + " #" * 20000 + "x",
               "# a" + chr(9) * 5000 + "x",
               "| a |" + nl + "|-" + " " * 20000 + "x",
               "| a |" + nl + "|" + "- | " * 20000 + "x",
               "---" + " " * 20000 + "x", "-" * 20000 + " " * 20000 + "x",
               "-" + " " * 50000 + "x", "1." + " " * 50000 + "x", ">" + " " * 50000 + "x",
               "[a](" * 20000, "[[a|" * 20000, ("[" + "a" * 199) * 500]
    for stueck in stuecke:
        t0 = time.perf_counter()
        md.rendern(stueck)
        assert time.perf_counter() - t0 < 1.0, stueck[:10]


def test_wiki_ueberschrift_schneidet_nur_schliessende_rauten_ab():
    assert "<h3>Kopf</h3>" in md.rendern("## Kopf ##")
    assert "<h2>C#</h2>" in md.rendern("# C#")
    assert "<h2>a  b</h2>" in md.rendern("#  a  b  #  ")
    assert "<h" not in md.rendern("# ")
    nl = chr(10)
    assert "<th>a</th>" in md.rendern("| a | b |" + nl + "| :-- | --: |" + nl + "| c | d |")
    assert "<th>" not in md.rendern("| a |" + nl + "| - x |")


# ------------------------------------------------------------------ Versionsschutz

def test_wiki_versionsschutz_haelt_auch_bei_veralteter_kopie(client):
    """Zwei Bearbeiter laden Fassung 1; der zweite prueft gegen seine alte Kopie
    (1 == 1). Das UPDATE traegt WHERE version = 1 und trifft nichts: Ablehnung,
    keine zweite Fassung 2, kein stilles Ueberschreiben."""
    from sqlalchemy import select

    from app.db.session import SessionLocal
    from app.models.wiki_seite import WikiVersion
    from app.services import wiki_service as ws

    _seite()
    with SessionLocal() as a, SessionLocal() as b:
        seite_a, seite_b = ws.hole(a, "probe"), ws.hole(b, "probe")
        assert seite_a.version == seite_b.version == 1
        assert ws.aendern(a, seite_a, titel="Probeseite", kategorie="Betrieb", inhalt="A",
                          autor="a", basis_version=1)
        with pytest.raises(ws.WikiFehler):
            ws.aendern(b, seite_b, titel="Probeseite", kategorie="Betrieb", inhalt="B",
                       autor="b", basis_version=1)
    with SessionLocal() as db:
        seite = ws.hole(db, "probe")
        assert seite.inhalt == "A" and seite.version == 2
        nummern = [v.version for v in db.scalars(select(WikiVersion))]
        assert sorted(nummern) == [1, 2]


def test_wiki_wiederherstellen_ohne_loeschung_vermerkt_nichts(client):
    from sqlalchemy import select

    from app.db.session import SessionLocal
    from app.models.audit_log import AuditLog

    _seite()
    _anmelden(client, "admin", "chef")
    assert client.post("/wiki/seite/probe/wiederherstellen",
                       follow_redirects=False).status_code == 303
    with SessionLocal() as db:
        aktionen = [a.action for a in db.scalars(select(AuditLog))]
    assert "wiki.wiederhergestellt" not in aktionen


def test_wiki_alte_fassung_tilgen(client):
    from sqlalchemy import select

    from app.db.session import SessionLocal
    from app.models.audit_log import AuditLog

    _seite(inhalt="passwort-geheim-123")
    _anmelden(client, "admin", "chef")
    client.post("/wiki/seite/probe/bearbeiten", data={
        "titel": "Probeseite", "kategorie": "Betrieb", "inhalt": "sauber", "basis_version": "1"})
    assert "/versionen/1/tilgen" in client.get("/wiki/seite/probe/versionen").text
    # Die laufende Fassung geht nicht, die alte schon.
    client.post("/wiki/seite/probe/versionen/2/tilgen")
    assert "sauber" in client.get("/wiki/seite/probe/versionen/2").text
    assert client.post("/wiki/seite/probe/versionen/1/tilgen",
                       follow_redirects=False).status_code == 303
    alt = client.get("/wiki/seite/probe/versionen/1").text
    assert "passwort-geheim-123" not in alt
    assert "Text entfernt" in client.get("/wiki/seite/probe/versionen").text
    with SessionLocal() as db:
        vermerke = [a.details for a in db.scalars(select(AuditLog))
                    if a.action == "wiki.fassung_getilgt"]
    assert vermerke and "passwort" not in vermerke[0]


def test_wiki_tilgen_nur_admin(client):
    _seite()
    _anmelden(client, "moderator", "mod")
    assert "/tilgen" not in client.get("/wiki/seite/probe/versionen").text
    assert client.post("/wiki/seite/probe/versionen/1/tilgen").status_code == 403


# ------------------------------------------------------------------ Import

def _ordner(tmp_path):
    ordner = tmp_path / "wiki_team"
    ordner.mkdir()
    (ordner / "erste.md").write_text("titel: Erste\nkategorie: Moderation\n---\n# Kopf\nText eins",
                                     encoding="utf-8")
    (ordner / "zweite.md").write_text("ohne Kopf", encoding="utf-8")
    (ordner / "Boese Datei.md").write_text("x", encoding="utf-8")
    return ordner


def test_wiki_import_ist_idempotent_und_ueberschreibt_nie(client, tmp_path):
    from app.db.session import SessionLocal
    from app.services import wiki_service as ws

    ordner = _ordner(tmp_path)
    with SessionLocal() as db:
        erst = ws.importieren(db, ordner, "admin")
        assert sorted(erst["angelegt"]) == ["erste", "zweite"]
        assert len(erst["fehler"]) == 1  # der Dateiname mit Leerzeichen
        seite = ws.hole(db, "erste")
        assert seite.titel == "Erste" and seite.kategorie == "Moderation"
        assert seite.inhalt.startswith("# Kopf")
        assert ws.hole(db, "zweite").kategorie == "Betrieb"

        # Bearbeitet, dann geloescht: ein zweiter Import laesst beides stehen.
        ws.aendern(db, seite, titel="Erste", kategorie="Moderation", inhalt="von Hand",
                   autor="admin", basis_version=1)
        ws.loeschen(db, ws.hole(db, "zweite"), "admin")
        zweit = ws.importieren(db, ordner, "admin")
        assert zweit["angelegt"] == []
        assert sorted(zweit["vorhanden"]) == ["erste", "zweite"]
        assert ws.hole(db, "erste").inhalt == "von Hand"
        assert ws.hole(db, "zweite").geloescht_am is not None
        assert [v.aktion for v in ws.versionen(db, ws.hole(db, "erste"))] == [
            "geaendert", "importiert"]


def test_wiki_import_knopf_nimmt_den_datenordner(client, tmp_path, monkeypatch):
    from app.services import wiki_service as ws

    ordner = _ordner(tmp_path)
    monkeypatch.setattr(ws, "import_ordner", lambda: ordner)
    _anmelden(client, "admin", "chef")
    client.post("/wiki/import")
    assert "Erste" in client.get("/wiki").text
    client.post("/wiki/import")
    from app.db.session import SessionLocal

    with SessionLocal() as db:
        assert len(ws.liste(db)) == 2


def test_wiki_import_ohne_jeden_ordner_meldet_es(client, tmp_path):
    from app.db.session import SessionLocal
    from app.services import wiki_service as ws

    with SessionLocal() as db:
        ergebnis = ws.importieren(db, [tmp_path / "fehlt", tmp_path / "auch"], "admin")
    assert ergebnis["angelegt"] == [] and ergebnis["fehler"]


def test_wiki_startseiten_liegen_im_paket(client, tmp_path):
    """Ohne wiki_team im Datenordner kommen alle Startseiten aus app/assets/wiki_team -
    ohne Fehler, jede mit gelesenem Kopf (Titel, gueltige Kategorie, Text ohne Kopfzeilen)."""
    from app.db.session import SessionLocal
    from app.services import wiki_service as ws

    paket = ws.PAKET_ORDNER
    assert paket.is_absolute() and paket.is_dir()
    quellen = ws.startseiten_ordner(tmp_path)  # tmp_path hat keinen Ordner wiki_team
    assert quellen[0] == paket and not quellen[1].exists()
    namen = sorted(p.stem for p in paket.glob("*.md"))
    assert "start" in namen
    with SessionLocal() as db:
        ergebnis = ws.importieren(db, quellen, "admin")
        assert ergebnis["fehler"] == []
        assert sorted(ergebnis["angelegt"]) == namen
        for slug in namen:
            seite = ws.hole(db, slug)
            assert seite.kategorie in ws.KATEGORIEN
            kopf = (paket / f"{slug}.md").read_text(encoding="utf-8").split("\n---\n")[0]
            assert f"titel: {seite.titel}" in kopf.splitlines(), slug
            assert not seite.inhalt.startswith(("---", "titel:", "kategorie:")), slug


def test_wiki_datenordner_ueberstimmt_das_paket(client, tmp_path):
    from app.db.session import SessionLocal
    from app.services import wiki_service as ws

    paket = tmp_path / "paket"
    paket.mkdir()
    (paket / "start.md").write_text("titel: Aus dem Paket\nkategorie: Betrieb\n---\nPaket",
                                    encoding="utf-8")
    (paket / "nur-paket.md").write_text("titel: Nur Paket\nkategorie: Betrieb\n---\nP",
                                        encoding="utf-8")
    daten = tmp_path / "daten" / "wiki_team"
    daten.mkdir(parents=True)
    (daten / "start.md").write_text("titel: Aus den Daten\nkategorie: Notfaelle\n---\nDaten",
                                    encoding="utf-8")
    with SessionLocal() as db:
        ergebnis = ws.importieren(db, [paket, daten], "admin")
        assert ergebnis["fehler"] == []
        assert sorted(ergebnis["angelegt"]) == ["nur-paket", "start"]
        start = ws.hole(db, "start")
        assert (start.titel, start.kategorie, start.inhalt) == ("Aus den Daten", "Notfaelle",
                                                                "Daten")


def test_wiki_fehlender_datenordner_ist_kein_fehler(client, tmp_path):
    from app.db.session import SessionLocal
    from app.services import wiki_service as ws

    paket = tmp_path / "paket"
    paket.mkdir()
    (paket / "eins.md").write_text("titel: Eins\nkategorie: Betrieb\n---\nText", encoding="utf-8")
    with SessionLocal() as db:
        ergebnis = ws.importieren(db, [paket, tmp_path / "daten" / "wiki_team"], "admin")
    assert ergebnis == {"angelegt": ["eins"], "vorhanden": [], "fehler": [],
                        "nachgezogen": [], "neue_fassung": []}


def test_wiki_kopf_mit_trenner_oben_wird_gelesen(tmp_path):
    from app.services import wiki_service as ws

    datei = tmp_path / "oben.md"
    datei.write_bytes(b"---\ntitel: Mit Trenner\nkategorie: Moderation\n---\n# Text\n")
    assert ws.lies_datei(datei) == ("Mit Trenner", "Moderation", "# Text\n")
    ohne = tmp_path / "linie.md"
    ohne.write_bytes(b"---\nNur eine Linie oben\n")
    assert ws.lies_datei(ohne)[2] == "---\nNur eine Linie oben\n"


# ------------------------------------------------------- Import beim Start des Managers


def test_start_legt_fehlende_startseiten_an_und_ueberschreibt_nie(client, tmp_path,
                                                                    monkeypatch, capsys):
    from app.core.config import get_settings
    from app.db.session import SessionLocal
    from app.models.audit_log import AuditLog
    from app.services import wiki_service as ws

    ordner = _ordner(tmp_path)
    monkeypatch.setattr(get_settings(), "wiki_startseiten_importieren", True)
    monkeypatch.setattr(ws, "import_ordner", lambda: [ordner])
    erst = ws.importiere_beim_start()
    assert sorted(erst["angelegt"]) == ["erste", "zweite"]
    assert "2 angelegt" in capsys.readouterr().out
    with SessionLocal() as db:
        seite = ws.hole(db, "erste")
        ws.aendern(db, seite, titel="Erste", kategorie="Moderation", inhalt="von Hand",
                   autor="admin", basis_version=1)
        assert ws.versionen(db, seite)[-1].autor == ws.AUTOR_START
        assert db.query(AuditLog).filter(AuditLog.action == ws.AKTION_IMPORT).count() == 1
    zweit = ws.importiere_beim_start()
    assert zweit["angelegt"] == [] and sorted(zweit["vorhanden"]) == ["erste", "zweite"]
    with SessionLocal() as db:
        assert ws.hole(db, "erste").inhalt == "von Hand"


def test_start_import_abgeschaltet_oder_kaputt_stoert_nie(client, monkeypatch, capsys):
    from app.core.config import get_settings
    from app.services import wiki_service as ws

    monkeypatch.setattr(ws, "importieren", lambda *a: 1 / 0)
    monkeypatch.setattr(get_settings(), "wiki_startseiten_importieren", False)
    assert ws.importiere_beim_start() is None
    monkeypatch.setattr(get_settings(), "wiki_startseiten_importieren", True)
    assert ws.importiere_beim_start() is None
    assert "ZeroDivisionError" in capsys.readouterr().out


def test_der_start_ruft_den_import_und_die_echten_startseiten_gehen_durch(client):
    from pathlib import Path

    from app.db.session import SessionLocal
    from app.services import wiki_service as ws

    start = (Path(__file__).resolve().parents[1] / "app" / "main.py").read_text(encoding="utf-8")
    assert "wiki_service.importiere_beim_start()" in start
    with SessionLocal() as db:
        ergebnis = ws.importieren(db, [ws.PAKET_ORDNER], ws.AUTOR_START)
    assert ergebnis["angelegt"] and ergebnis["fehler"] == []


def test_strafkatalog_nennt_gebaute_werkzeuge_nicht_als_offen():
    """Werbebremse und Zweitkonten-Hinweis sind gebaut (D40) - der Strafkatalog darf sie
    nicht als fehlend fuehren, weder im Paket noch in der Kopie im Datenordner."""
    from pathlib import Path

    from app.services import wiki_service as ws

    wurzel = Path(__file__).resolve().parents[1]
    for pfad in (ws.PAKET_ORDNER / "strafkatalog.md",
                 wurzel / "data" / "wiki_team" / "strafkatalog.md"):
        if not pfad.exists():
            continue
        for zeile in pfad.read_text(encoding="utf-8").splitlines():
            if "noch nicht" in zeile:
                assert "Werbebremse/" not in zeile and "Werbebremse (" not in zeile, zeile
                assert "Erkennungsmittel fuer Zweitkonten" not in zeile, zeile


def test_pruefliste_r50_fischer_handarbeit_stimmt_mit_dem_plugin():
    """[R50 F50] Figuren liest das Plugin nur beim Start und bei `/freimarken figuren neu`,
    nie bei `neuladen`; config-altfurt.yml ist nur die Lieferdatei. Die Pruefliste darf den
    Fischer-Wechsel nicht als 'bearbeiten + neuladen' beschreiben."""
    from app.services import wiki_service as ws

    text = (ws.PAKET_ORDNER / "pruefliste-r50.md").read_text(encoding="utf-8")
    zeile = next(z for z in text.splitlines() if "Fischer Gunther" in z)
    assert "danach `/freimarken neuladen`" not in zeile
    assert "neu starten" in zeile and "liest Figuren NICHT" in zeile
    # [R50] Der Weg ueber die config.yml des Servers ist Pflicht, kein "Schnelltest":
    # mit Mietern in Altfurt spielt der Manager die Lieferdatei nicht mehr ein.
    assert "`config.yml` des Servers" in zeile and "Schnell" not in text
    assert "nicht eingespielt" in text
    assert "figuren.fischer.menue" in text and "/freimarken figuren neu" in text
    assert "ueberschreibt den Block `figuren`" in text
