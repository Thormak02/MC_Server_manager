"""Das Impressum der Spielerseite kommt von der Hauptseite - als Text, taeglich, im Betrieb."""
from __future__ import annotations

from datetime import datetime, timedelta, timezone

import pytest

import shop_attrappe as sa

SEITE = """<h1>Impressum</h1><p>Vorspann</p>
<h2 id="anbieter">Angaben gem&auml;&szlig; § 5 DDG</h2>
<address>
  Anna Probe<br>
  Weg Eins
</address>
<h2 id="kontakt">Kontakt</h2>
<p>Telefon: <a href="tel:1">0123 456</a><br>
<!--email_off-->E-Mail: <a href="#">anna%sprobe.example</a><!--/email_off--></p>
<h2 id="bildnachweise">Bildnachweise</h2><p>Foto</p>""" % chr(64)
TEXT = ("## Angaben gemäß § 5 DDG\n\nAnna Probe\nWeg Eins\n\n## Kontakt\n\n"
        "Telefon: 0123 456\nE-Mail: anna" + chr(64) + "probe.example")


@pytest.fixture
def dienst(client, monkeypatch):
    from app.services import impressum_service, spielerseite_bereitstellung_service

    monkeypatch.setattr(impressum_service, "_wieder_ab", None)
    monkeypatch.setattr(impressum_service, "_hole", lambda url: SEITE)
    monkeypatch.setattr(spielerseite_bereitstellung_service, "laeuft_als_system", lambda: True)
    return impressum_service


def _zeilen(engine):
    return {z["schluessel"]: z["inhalt"] for z in sa.zeilen(engine, "SELECT * FROM impressum")}


def test_nur_das_impressum_und_als_text(dienst):
    assert dienst.lies_text(SEITE, "anbieter", "bildnachweise") == TEXT


@pytest.mark.parametrize("html", ["", "<h2 id='anbieter'>Wartung</h2><p>Gleich zurueck</p>",
                                  SEITE.replace("Telefon", "Fax")])
def test_was_kein_impressum_ist_kommt_nicht_hinein(dienst, html):
    assert dienst.lies_text(html, "anbieter", "bildnachweise") == ""


def test_uebernommen_wird_einmal_am_tag_und_nie_der_eigene_text(dienst, monkeypatch):
    from app.services import shop_service

    engine = sa.baue_seite(monkeypatch)
    shop_service.speichere_impressum("Eigener Text")
    assert dienst.uebernimm() is True
    assert _zeilen(engine) == {"seite": "Eigener Text", "haupt": TEXT}
    assert dienst.uebernimm() is False, "erst morgen wieder"
    monkeypatch.setattr(dienst, "_wieder_ab", datetime.now(timezone.utc) - timedelta(seconds=1))
    assert dienst.uebernimm() is True


def test_eine_kaputte_hauptseite_laesst_den_alten_text_stehen(dienst, monkeypatch):
    engine = sa.baue_seite(monkeypatch)
    dienst.uebernimm()
    monkeypatch.setattr(dienst, "_wieder_ab", None)
    monkeypatch.setattr(dienst, "_hole", lambda url: "<p>Fehler</p>")
    assert dienst.uebernimm() is False
    assert _zeilen(engine) == {"haupt": TEXT}


def test_nur_im_betrieb(dienst, monkeypatch):
    from app.services import spielerseite_bereitstellung_service

    monkeypatch.setattr(spielerseite_bereitstellung_service, "laeuft_als_system", lambda: False)
    monkeypatch.setattr(dienst, "_hole", lambda url: pytest.fail("kein Abruf"))
    assert dienst.uebernimm() is False
