"""Die Anzeige-Regel gegen die Tabelle der Java-Probe KlartextSichtbarTest."""

import pytest

from spielerseite.klartext import (anzeigetext, eingabe_brauchbar, sichtbar_brauchbar,
                                   sichtbares_zeichen)

UNSICHTBAR = [0x115F, 0x1160, 0x3164, 0xFFA0, 0x2800, 0x00A0, 0x2007, 0x202F, 0x3000,
              0x034F, 0x0301, 0x17B4, 0x17B5, 0x180B, 0x20DD, 0xFE00, 0xFE0F, 0xE0100, 0xE01EF]
ECHT = ["Zaun streichen", "M\u00fchle 7", "Stra\u00dfe", "\ud55c\uad6d\uc5b4", "\u1100\u1161",
        "\u2803\u2817\u2801\u280a\u2807\u2807\u2811", "\u2764\ufe0f",
        "\U0001F600\ufe0f Gruss", "e\u0301t\u0301e\u0301", "\u0e01\u0e34\u0e19",
        "Zaun\u3164", "\u3164" * 30 + "Zaun", "Holz\u2800\u2800Bau", "\u5e73", "7"]
LEER = []
for z in UNSICHTBAR:
    c = chr(z)
    LEER += [c, c * 3, " " + c * 2 + " "]
LEER.append("\u3164\u3164\u00a0\u00a0\ufe0f\u0301")


@pytest.mark.parametrize("text", LEER)
def test_nichts_sichtbares_erscheint_wie_keins(text):
    assert not sichtbar_brauchbar(text)
    assert not eingabe_brauchbar(text, 1, 200)
    assert eingabe_brauchbar(text, 0, 200) == (text.strip(" \u00a0\u2007\u202f\u3000") == "")
    assert anzeigetext(text) == ""


@pytest.mark.parametrize("text", ECHT)
def test_echter_text_bleibt(text):
    assert sichtbar_brauchbar(text) and eingabe_brauchbar(text, 1, 200)
    assert anzeigetext(f"  {text}\u00a0") == text


@pytest.mark.parametrize("z", [0x202E, 0x200F, 0x2066, 0x200B, 0x200D, 0x00AD, 0xA7, 0x0A, 0x7F])
def test_umkehr_format_abschnitt_abgewiesen(z):
    t = "Holz" + chr(z) + "tlaz"
    assert anzeigetext(t) == ""
    assert not eingabe_brauchbar(t, 0, 200)


def test_grenzen_und_einzelzeichen():
    assert eingabe_brauchbar("", 0, 200) and eingabe_brauchbar("   ", 0, 200)
    assert not eingabe_brauchbar("", 1, 200)
    assert not eingabe_brauchbar("abcd", 1, 3)
    assert not eingabe_brauchbar("a\u00a7cb", 1, 200)
    assert not eingabe_brauchbar("ab", 3, 200)
    assert eingabe_brauchbar("abc", 3, 200)
    assert not eingabe_brauchbar(None) and anzeigetext(None) == "" and anzeigetext("  ") == ""
    assert sichtbares_zeichen("\u2801") and sichtbares_zeichen("\uac00")
    assert not sichtbares_zeichen("\u2800")
