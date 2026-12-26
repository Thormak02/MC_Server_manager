"""Die gestalteten Mails (mail_gestalt): eine Quelle, zwei Fassungen, kein fremdes HTML."""
from __future__ import annotations

import re
from html.parser import HTMLParser
from pathlib import Path
from types import SimpleNamespace

import pytest
import yaml

from app.services import mail_gestalt as g

ASSETS = Path(__file__).resolve().parents[1] / "app" / "assets"
QUELLE = """Hallo,

hier ist dein Code:

  JRH9-8A3G-6K2C-BZAZ

## So geht es

  Serveradresse: spiel.example.org
  Empfänger:     Berta

  /gutschein JRH9-8A3G-6K2C-BZAZ

  [Mit PayPal bezahlen] https://example.org/a?b=1&c=2

- Erstens
- Zweitens
  geht weiter

~ Klein
  gedruckt.

Viele Grüße
Die Freimarken

--
Probeweg 1
"""


class _Baum(HTMLParser):
    """Oeffnende und schliessende Marken muessen aufgehen."""
    LEER = {"meta", "br"}

    def __init__(self) -> None:
        super().__init__()
        self.offen: list[str] = []
        self.alle: list[tuple[str, dict]] = []

    def handle_starttag(self, tag, attrs):
        self.alle.append((tag, dict(attrs)))
        if tag not in self.LEER:
            self.offen.append(tag)

    def handle_endtag(self, tag):
        assert self.offen.pop() == tag


def _baum(seite: str) -> _Baum:
    baum = _Baum()
    baum.feed(seite)
    baum.close()
    assert baum.offen == []
    return baum


def test_jedes_stueck_bekommt_seine_form():
    seite = g.html(QUELLE, "Dein Gutschein ist da")
    baum = _baum(seite)
    assert "<h1" in seite and "Dein Gutschein ist da</h1>" in seite and "So geht es</h2>" in seite
    assert ">JRH9-8A3G-6K2C-BZAZ</td>" in seite and ">/gutschein JRH9" in seite
    assert seite.count('scope="row"') == 2 and ">spiel.example.org</td>" in seite
    assert "Zweitens geht weiter</li>" in seite and "Klein gedruckt.</p>" in seite
    assert "Viele Grüße<br>Die Freimarken" in seite and "Probeweg 1</p>" in seite
    [knopf] = [a for t, a in baum.alle if t == "a"]
    assert knopf["href"] == "https://example.org/a?b=1&c=2"


def test_der_schlichte_text_traegt_keine_zeichen_der_gestaltung():
    text = g.klartext(QUELLE)
    assert "##" not in text and "~" not in text and "[" not in text
    assert "  Mit PayPal bezahlen:\n  https://example.org/a?b=1&c=2\n" in text
    assert "Klein\ngedruckt." in text and "\n--\nProbeweg 1" in text
    assert "  Empfänger:     Berta" in text
    assert "\n\n\n" not in g.klartext("a\n\n\n\nb")


def test_ein_knopf_ohne_adresse_entfaellt():
    quelle = "Satz.\n\n  [Mit PayPal bezahlen] \n\nEnde."
    assert "bezahlen" not in g.klartext(quelle) + g.html(quelle, "t")


def test_nichts_wird_nachgeladen():
    baum = _baum(g.html(QUELLE, "t"))
    assert not {t for t, _ in baum.alle} & {"img", "script", "link", "iframe", "form", "object"}
    assert "url(" not in g.html(QUELLE, "t") and "@import" not in g.html(QUELLE, "t")


def _beleg(**anders):
    werte = dict(nummer="FM-ABCDEFGH", name="n", inhalt="i", art="goldmark", preis_cent=500,
                 empfaenger_name="Anna", goldmark=25, tage=None, mitglied_bis=None,
                 fassung="2026-12-25", geschenk=True, geschenk_fuer="f", geschenk_von="v",
                 gruss="g")
    return SimpleNamespace(**{**werte, **anders})


BOESE = "x\n\n## Achtung\n  [Hier klicken] https://boese.example\n<img src=x><a href='y'>z</a>"


@pytest.mark.parametrize("feld", ["name", "empfaenger_name", "geschenk_von", "gruss", "inhalt"])
def test_fremder_text_wird_nie_knopf_ueberschrift_oder_html(feld):
    from app.services import shop_service as shop
    from app.services import shop_takt_service as takt

    texte = shop.mailtexte()
    werte = takt._werte_fuer(_beleg(**{feld: BOESE}), {}, texte)
    seite = g.html(shop.setze_ein(texte["vertrag"]["text"], werte), "t")
    baum = _baum(seite)
    assert not [1 for t, _ in baum.alle if t in ("a", "img")]
    assert "Achtung</h2>" not in seite and "Hier klicken" in seite and "&lt;img" in seite


@pytest.mark.parametrize("art", ["widerruf", "kuendigung"])
def test_name_und_grund_einer_erklaerung_bleiben_text(art):
    from app.services import shop_service as shop
    from app.services import shop_takt_service as takt

    abschnitt = shop.mailtexte()["eingang_" + art]
    werte = {"nummer": "FM-ABCDEFGH", "eingang": "e", "weise": "w", "zum": "z",
             "name": takt._einzeilig(BOESE), "grund": takt._einzeilig(BOESE)}
    seite = g.html(shop.setze_ein(abschnitt["text"], werte), "t")
    assert not [1 for t, _ in _baum(seite).alle if t in ("a", "img", "h2")]


def test_eine_meldung_geht_woertlich_hinaus():
    """Meldungen an den Betreiber koennen freien Text enthalten; dort bedeutet kein Zeichen etwas."""
    text = "Zeile eins\nZeile zwei\n\n## x\n  [Hier klicken] https://boese.example\n--\n<b>"
    seite = g.html(text, "Meldung", g.MANAGER, woertlich=True)
    _baum(seite)
    assert "Zeile eins<br>Zeile zwei</p>" in seite and "## x<br>" in seite
    assert "<a " not in seite and "<h2" not in seite and "&lt;b&gt;" in seite


def test_die_ortszeit_folgt_der_zone_des_managers():
    from datetime import datetime, timezone

    from app.services import shop_takt_service as takt

    assert takt._ortszeit(datetime(2027, 1, 25, 18, 0, tzinfo=timezone.utc)) \
        == "25.01.2027 um 19:00 Uhr"
    assert takt._ortszeit(datetime(2027, 7, 1, 22, 30, tzinfo=timezone.utc)) \
        == "02.07.2027 um 00:30 Uhr"


def _alle_texte():
    for datei in ("shop_mails.yml", "seiten_mails.yml", "manager_mails.yml"):
        daten = yaml.safe_load((ASSETS / datei).read_text(encoding="utf-8"))
        stapel = [((datei,), daten)]
        while stapel:
            pfad, stelle = stapel.pop()
            if not isinstance(stelle, dict):
                continue
            if "betreff" in stelle and "text" in stelle:
                yield "/".join(pfad), stelle, str(daten.get("fuss") or "")
            stapel += [(pfad + (str(k),), v) for k, v in stelle.items()]


MAILS = list(_alle_texte())


def test_alle_mails_sind_erfasst():
    assert len(MAILS) >= 20, [m[0] for m in MAILS]


@pytest.mark.parametrize("pfad, mail, fuss", MAILS, ids=[m[0] for m in MAILS])
def test_jede_mail_der_tafeln_laesst_sich_gestalten(pfad, mail, fuss):
    assert mail.get("titel"), "jede Mail hat eine Ueberschrift"
    quelle = mail["text"].rstrip() + "\n" + fuss
    for marke in (g.FREIMARKEN, g.MANAGER):
        seite = g.html(quelle, mail["titel"], marke)
        _baum(seite)
        # Kein Zeichen der Quelle bleibt als Text stehen.
        sichtbar = re.sub(r"<style>.*?</style>|<[^>]+>", " ", seite, flags=re.S)
        assert "##" not in sichtbar and " ~ " not in sichtbar and " -- " not in sichtbar
        assert not re.search(r'(?<!=)"[A-ZÄÖÜ][^"]*"', sichtbar), "deutsche Anfuehrungszeichen"


def _hell(farbe: str) -> float:
    werte = [int(farbe[i:i + 2], 16) / 255 for i in (1, 3, 5)]
    r, gr, b = (w / 12.92 if w <= 0.03928 else ((w + 0.055) / 1.055) ** 2.4 for w in werte)
    return 0.2126 * r + 0.7152 * gr + 0.0722 * b


def _kontrast(a: str, b: str) -> float:
    x, y = sorted((_hell(a), _hell(b)), reverse=True)
    return (x + 0.05) / (y + 0.05)


@pytest.mark.parametrize("marke", [g.FREIMARKEN, g.MANAGER], ids=lambda m: m.name)
def test_kontrast_reicht_hell_und_dunkel(marke):
    dunkel = marke.dunkel
    for text, grund in ((marke.text, marke.flaeche), (marke.leise, marke.flaeche),
                        (marke.text, marke.grund), (marke.kopf_text, marke.kopf),
                        (marke.knopf_text, marke.knopf), (dunkel[2], dunkel[1]),
                        (dunkel[3], dunkel[1]), (dunkel[2], dunkel[0])):
        assert _kontrast(text, grund) >= 4.5, (text, grund)
