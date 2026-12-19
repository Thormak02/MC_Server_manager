"""Das Wissenspaket der Spieler-Auskunft (Bauplan Schritt 2).

NUR SYNTHETISCHE QUELLEN (tmp_path): Die echte config.yml eines Servers enthaelt das
Kennwort der Datenbank - keine Probe liest sie.
"""
from __future__ import annotations

from datetime import datetime, timezone
from pathlib import Path

import pytest

VORLAGE = """befehl:
  beschreibung:
    mark: "Dein Guthaben in Mark"
    freimarken: "Stand und <betont>Preise</betont> - /freimarken preis \\\\<anzahl>"
hilfe:
  kopf: "<kopf>Alle Befehle</kopf>"
  thema:
    geld:
      name: "Geld"
      text: "<fliesstext>Mark verdienst du mit deinem Beruf.</fliesstext>"
anderes:
  geheim: "steht nie im Paket"
"""

CONFIG = """datenbank:
  url: "jdbc:mariadb://rechner:3306/schema"
  benutzer: "freimarken"
  passwort: "Sehr-Geheim-123"
kasse:
  startguthaben: 50000
  token: 99
laeden:
  lizenz: 50000
  miete-je-tag: 500
  name: "Markthalle"
wechsel:
  mark-je-goldmark: 1000
  api-token: 12345678
  zugang-passwort: 5
hilfe:
  wiki-adresse: "https://beispiel.invalid/wiki"
"""

SEITE_GELD = """---
titel: Geld – Mark und Goldmark
kategorie: Geld und Handel
reihenfolge: 100
kurz: Wie du Mark verdienst.
---
Im Freimarkenbund zahlst du mit **Mark**.

![Altfurt](/statisch/bilder/orte/altfurt.webp "Der Marktplatz")

Beispiel: ![Lohenstaub](/statisch/bilder/gegenstand/blaze_powder.webp) Glut.
Vorgabe: 500 Mark. Siehe [Berufe](/wiki/berufe).
"""

SEITE_BERUFE = """---
titel: Berufe
kategorie: Arbeit
reihenfolge: 10
---
Beim Spendenverwalter Albrecht kannst du spenden.
"""


@pytest.fixture
def quellen(tmp_path):
    wiki = tmp_path / "wiki"
    wiki.mkdir()
    (wiki / "geld.md").write_text(SEITE_GELD, encoding="utf-8", newline="\n")
    (wiki / "berufe.md").write_text(SEITE_BERUFE, encoding="utf-8", newline="\n")
    (wiki / "_entwurf.md").write_text("---\ntitel: x\n---\nnie", encoding="utf-8")
    return wiki


def _baue(wiki, **mehr):
    from app.services import ki_wissen_service as kw

    werte = dict(wiki_ordner=wiki, vorlage_text=VORLAGE, sprache_text=None,
                 config_text=CONFIG, jetzt=datetime(2026, 12, 19, tzinfo=timezone.utc))
    werte.update(mehr)
    return kw.baue(**werte)


def test_gleiche_quellen_gleiche_bytes(quellen):
    eins = _baue(quellen)
    zwei = _baue(quellen, jetzt=datetime(2027, 1, 1, tzinfo=timezone.utc))
    assert eins.text.encode("utf-8") == zwei.text.encode("utf-8")
    assert eins.regeln == zwei.regeln and eins.hash == zwei.hash
    assert "\r" not in eins.text and "2026" not in eins.text
    (quellen / "berufe.md").write_text(SEITE_BERUFE + "Neu.\n", encoding="utf-8")
    assert _baue(quellen).hash != eins.hash


def test_reihenfolge_und_seiten(quellen):
    wissen = _baue(quellen)
    text = wissen.text
    a = text.index("Aktuelle Einstellwerte")
    b = text.index("Befehle (Kurzbeschreibung)")
    c = text.index("=== Wiki-Seite: berufe ===")
    d = text.index("=== Wiki-Seite: geld ===")
    assert a < b < c < d
    assert wissen.seiten == frozenset({"geld", "berufe"})
    assert "_entwurf" not in text and "\nnie" not in text


def test_allow_liste_ohne_geheimes(quellen):
    from app.services import ki_wissen_service as kw

    for eintrag in kw.FREIGEGEBEN:
        for wort in ("datenbank", "passwort", "geheimnis", "token"):
            assert wort not in eintrag.lower(), eintrag
    wissen = _baue(quellen)
    for verboten in ("Sehr-Geheim", "jdbc", "rechner", "12345678", "passwort", "token",
                     "beispiel.invalid", "Markthalle", "datenbank"):
        assert verboten not in wissen.text, verboten
    assert "kasse.startguthaben: 50000" in wissen.text
    assert "laeden.lizenz: 50000" in wissen.text
    assert "wechsel.mark-je-goldmark: 1000" in wissen.text


def test_tags_und_bildzeilen_weg(quellen):
    wissen = _baue(quellen)
    text = wissen.text
    assert "<betont>" not in text and "<fliesstext>" not in text and "<kopf>" not in text
    assert "/freimarken preis <anzahl>" in text            # \< ist ein Zeichen, kein Tag
    assert "Mark verdienst du mit deinem Beruf." in text
    assert "/statisch/bilder" not in text and "Der Marktplatz" not in text
    assert "Lohenstaub Glut." in text                      # Ikone bleibt als Alt-Text
    assert "Titel: Geld – Mark und Goldmark" in text
    assert "kategorie" not in text and "reihenfolge" not in text and "kurz:" not in text
    assert "steht nie im Paket" not in text


def test_sprache_yml_geht_ueber_die_vorlage(quellen):
    eigene = 'befehl:\n  beschreibung:\n    mark: "Was du hast"\n'
    wissen = _baue(quellen, sprache_text=eigene)
    assert "/mark: Was du hast" in wissen.text
    kaputt = _baue(quellen, sprache_text="befehl: [kaputt")
    assert "/mark: Dein Guthaben in Mark" in kaputt.text
    assert any("sprache.yml" in h for h in kaputt.hinweise)


def test_kaputte_dateien_nennen_keinen_inhalt(quellen):
    from app.services import ki_wissen_service as kw

    with pytest.raises(kw.WissenFehler) as fehler:
        _baue(quellen, vorlage_text="befehl: [Sehr-Geheim-123")
    assert "Sehr-Geheim" not in str(fehler.value)
    wissen = _baue(quellen, config_text="datenbank:\n  passwort: [Sehr-Geheim-123")
    assert "Sehr-Geheim" not in wissen.text + " ".join(wissen.hinweise)
    assert "Aktuelle Einstellwerte" not in wissen.text


def test_zu_gross_wird_abgewiesen(quellen):
    from app.services import ki_wissen_service as kw

    wissen = _baue(quellen)
    assert wissen.token_geschaetzt > 0
    with pytest.raises(kw.WissenFehler, match="zu gross"):
        _baue(quellen, grenze_token=wissen.token_geschaetzt - 1)
    assert kw.GRENZE_TOKEN == 80_000


def test_ein_saeubere_treffer_sperrt(quellen):
    from app.services import ki_wissen_service as kw

    # Die Codefenster-Regel (Spendenverwalter = 16 Buchstaben ohne I/O) sperrt NICHT.
    assert "Spendenverwalter Albrecht" in _baue(quellen).text
    (quellen / "ip.md").write_text("---\ntitel: x\n---\nServer: 192.168.12.34 offen\n",
                                   encoding="utf-8")
    with pytest.raises(kw.WissenFehler, match="1 IP-Adresse"):
        _baue(quellen)
    (quellen / "ip.md").unlink()
    (quellen / "geheim.md").write_text("---\ntitel: x\n---\npasswort: hunter2hunter\n",
                                       encoding="utf-8")
    with pytest.raises(kw.WissenFehler, match="Geheimnis") as fehler:
        _baue(quellen)
    assert "hunter2" not in str(fehler.value)


def test_lade_baut_nur_bei_aenderung_neu(quellen, monkeypatch):
    from app.services import ki_wissen_service as kw

    kw.vergiss()
    monkeypatch.setattr(kw, "wissens_server", lambda db: None)
    gebaut = []
    echt = kw.baue
    monkeypatch.setattr(kw, "baue", lambda **k: gebaut.append(1) or echt(**k))
    eins = kw.lade(None, wiki_ordner=quellen)
    assert kw.lade(None, wiki_ordner=quellen) is eins and len(gebaut) == 1
    stand = kw.stand()
    assert stand["hash"] == eins.hash and stand["token"] == eins.token_geschaetzt
    assert stand["seiten"] == 2 and stand["fehler"] is None
    (quellen / "neu.md").write_text("---\ntitel: Neu\n---\nText\n", encoding="utf-8")
    zwei = kw.lade(None, wiki_ordner=quellen)
    assert zwei is not eins and len(gebaut) == 2 and "neu" in zwei.seiten
    # Ohne Server: Hilfe und Einstellungen fehlen, das Wiki allein baut.
    assert any("sprache-vorlage" in h for h in zwei.hinweise)
    kw.vergiss()


def test_das_echte_wiki_liegt_im_repo():
    """Der Ordner, den die laufende Spielerseite liest (sie laeuft aus dem Repo)."""
    from app.services import ki_wissen_service as kw

    assert kw.WIKI_ORDNER == Path(__file__).resolve().parents[1] / "spielerseite" / "wiki"
    assert len(list(kw.WIKI_ORDNER.glob("*.md"))) >= 20
