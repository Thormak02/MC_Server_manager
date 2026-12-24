"""Der druckbare Geschenkgutschein: Aufbau der PDF-Datei, Inhalt und Raender."""
from __future__ import annotations

import inspect
import re

import pytest

from app.services import gutschein_pdf as pdf

CODE = "ABCD-EFGH-JKLM-NPQR"
GRUND = {"code": CODE, "goldmark": 55}
BETREIBER = "Erika Beispiel\nBeispielweg 1\n12345 Beispielstadt\nkontakt@example.org"
FAELLE = {
    "leer": dict(GRUND),
    "voll": dict(GRUND, goldmark=999999, fuer="W" * 40, von="W" * 40, gruss="W" * 200,
                 server="W" * 80, adresse="W" * 80, betreiber="\n".join(["W" * 200] * 8)),
    "gestreckt": dict(GRUND, fuer="㎉" * 40, von="㎉" * 40, gruss="㎉" * 200,
                      server="㎉" * 80, adresse="㎉" * 80),
    "breiteste": dict(GRUND, fuer="‰" * 40, von="—" * 40, gruss="‰" * 200),
    "woerter": dict(GRUND, fuer="Wolfgang " * 8, von="WWWW " * 8, gruss="WWW " * 60,
                    server="Die Freimarken", adresse="spielen.example.org",
                    betreiber=BETREIBER),
    "umlaute": dict(GRUND, fuer="Jörg Müßig", von="Änne Öhler",
                    gruss="Schöne Grüße – viel Spaß beim Bauen, „Großmeister“!",
                    server="Die Freimarken", adresse="spielen.example.org",
                    betreiber=BETREIBER),
    "tuerkisch": dict(GRUND, fuer="Şeyma Işık Çağlar", von="Łukasz Dvořák",
                      gruss="İyi oyunlar, sevgili dostum! Zażółć gęślą jaźń.",
                      server="Die Freimarken", adresse="spielen.example.org"),
    "klammern": dict(GRUND, fuer="a) (b \\ c", von="))) \\", gruss="(Klammer) \\n auf ( zu",
                     server="S (1)", adresse="host\\name"),
}


@pytest.mark.parametrize("fall", FAELLE)
def test_aufbau_xref_und_ende(fall):
    daten = pdf.baue(**FAELLE[fall])
    assert daten.startswith(b"%PDF-1.4\n") and daten.endswith(b"%%EOF\n")
    xref = int(re.search(rb"startxref\n(\d+)\n", daten).group(1))
    assert daten[xref:xref + 4] == b"xref"
    anzahl = int(re.match(rb"xref\n0 (\d+)\n", daten[xref:]).group(1))
    eintraege = re.findall(rb"(\d{10}) 00000 n \n", daten[xref:])
    assert len(eintraege) == anzahl - 1
    for nummer, versatz in enumerate(eintraege, 1):
        assert daten[int(versatz):].startswith(b"%d 0 obj\n" % nummer)
    laenge = re.search(rb"/Length (\d+) >>\nstream\n", daten)
    assert daten[laenge.end() + int(laenge.group(1)):].startswith(b"\nendstream")


@pytest.mark.parametrize("fall", FAELLE)
def test_nichts_laeuft_ueber_den_rand_oder_ineinander(fall):
    zuege = pdf._setze(**{**dict.fromkeys(
        ("fuer", "von", "gruss", "server", "adresse", "betreiber"), ""),
        **FAELLE[fall]}).schriftzuege
    for z in zuege:
        unten, oben = z.y - 0.25 * z.groesse, z.y + 0.75 * z.groesse
        if z.y > pdf.FALZ:
            links, fuss, rechts, kopf = pdf.KARTE
            assert links + 10 <= z.x and z.x + z.breite <= rechts - 10, z
            assert fuss + 8 <= unten and oben <= kopf - 8, z
        else:
            assert 36 <= z.x and z.x + z.breite <= pdf.SEITE_B - 36, z
            assert 24 <= unten and oben <= pdf.FALZ - 8, z
    # Untereinander: je zwei Zeilen, die sich waagrecht treffen, halten Abstand.
    for i, a in enumerate(zuege):
        for b in zuege[i + 1:]:
            if a.x < b.x + b.breite and b.x < a.x + a.breite:
                assert abs(a.y - b.y) >= 0.75 * min(a.groesse, b.groesse), (a, b)


@pytest.mark.parametrize("fall", FAELLE)
def test_wappen_und_codekasten_im_rahmen(fall):
    daten = pdf.baue(**FAELLE[fall])
    _, fuss, _, kopf = pdf.KARTE
    oben = float(re.search(rb"q 1\.35 0 0 -1\.35 [\d.]+ ([\d.]+) cm", daten).group(1))
    kasten = [float(y) for y in re.findall(rb"1\.4 w [\d.]+ ([\d.]+) [\d.]+ 58\.00 re", daten)]
    assert oben <= kopf - 8 and len(kasten) == 1 and kasten[0] >= fuss + 8


def test_code_und_betrag_stehen_drin():
    daten = pdf.baue(**GRUND)
    assert b"(" + CODE.encode() + b") Tj" in daten
    assert b"(/gutschein " + CODE.encode() + b") Tj" in daten
    assert "(Gutschein über 55 Goldmark) Tj".encode("cp1252") in daten


def test_code_in_der_form_der_mail():
    from app.services.shop_service import anzeigeform

    roh = "abcdefghjklmnpqr"
    assert anzeigeform(roh).encode() in pdf.baue(code=roh, goldmark=1)


def test_keine_bestellnummer_kein_preis_keine_mail():
    parameter = set(inspect.signature(pdf.baue).parameters)
    assert parameter == {"code", "goldmark", "fuer", "von", "gruss", "server",
                         "adresse", "betreiber"}
    daten = pdf.baue(**GRUND)
    assert not re.search(rb"FM-[A-Z0-9]{8}|Bestell|EUR|\x80|@", daten[15:])
    assert b"/CreationDate" not in daten and b"/ID" not in daten


def test_deterministisch():
    for fall in FAELLE.values():
        assert pdf.baue(**fall) == pdf.baue(**fall)


def test_leere_zeilen_entfallen():
    daten = pdf.baue(**GRUND)
    for wort in ("(Für ", "(von ", "(„", "Serveradresse"):
        assert wort.encode("cp1252") not in daten
    assert b"geh auf den Server.) Tj" in daten


def test_umschreibung_und_einzeilig():
    assert pdf._zeile("Şeyma Işık İğ Łódź Đ", 40) == "Seyma Isik Ig Lódz D"
    assert pdf._zeile("Zoë „ü“ ß €", 40) == "Zoë „ü“ ß €"
    assert pdf._zeile("Jo\u0308rg\r\n\tX\x00Y 漢 \U0001F600", 40) == "Jörg X Y ? ?"
    assert len(pdf._zeile("x" * 100, 40)) == 40
    assert len(pdf._zeile("㎉" * 40, 40)) == 40


def test_klammern_und_backslash_maskiert():
    daten = pdf.baue(**GRUND, fuer="a) (b \\ c")
    assert b"(F\xfcr a\\) \\(b \\\\ c) Tj" in daten
