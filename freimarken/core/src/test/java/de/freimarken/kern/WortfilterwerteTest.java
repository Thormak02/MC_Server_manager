package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Wortfilter - dieselben Beispiele wie spielerseite/tests/test_wortfilter.py. */
class WortfilterwerteTest {

    private static final Wortfilterwerte V = Wortfilterwerte.VORGABE;

    @Test
    @DisplayName("Wortfilter: grobe Woerter, auch verkleidet")
    void grob() {
        for (String text : List.of("du Arschloch", "ARSCH", "4rschl0ch", "A.r.s.c.h",
                "a r s c h", "Du Hurensohn!", "hurens\u00f6hne", "fiiiick dich", "f1ck dich",
                "Wixxxer Wichser", "ein n1gger", "Sieg   Heil", "sieg-heil", "bring dich um",
                "T\u00f6te dich", "toete dich", "P\u00e4dophiler", "\u0430rsch", "Schlampen",
                "what the fuck", "HEIL HITLER", "ar\u200bsch")) {
            assertTrue(V.treffer(text).isPresent(), text);
        }
    }

    @Test
    @DisplayName("Wortfilter: Harmloses geht durch")
    void harmlos() {
        for (String text : List.of("", "Alles Gute zum Geburtstag!",
                "Klasse Bau, viel Spa\u00df!", "Gr\u00fc\u00dfe aus Niger und Nigeria",
                "Assen und Essex", "Hurra, Hurrikan", "Dickes Danke", "Analyse und Sextant",
                "Herr Fickert", "F\u00fcr 5 Tage auf der Insel", "1000 Dank", "Heil angekommen?",
                "Bring dich in Stimmung", "Lass dich dr\u00fccken, du Idiot", "Marsch!",
                "Kirsche", "Mein Schatz", "Hitze", "Rapunzel", "Trapez", "I h r seid toll",
                "Fotograf", "Bitcoin", "Mongolei", "Vergasermotor", "/home 12 64 -300")) {
            assertEquals(Optional.empty(), V.treffer(text), text);
        }
        assertEquals(Optional.empty(), V.treffer(null));
        assertEquals(Optional.empty(), Wortfilterwerte.AUS.treffer("Arsch"));
    }

    @Test
    @DisplayName("Wortfilter: jeder Eintrag trifft sich selbst, zu kurze weist er ab")
    void eintraege() {
        for (String eintrag : V.woerter()) {
            assertTrue(V.treffer(eintrag.replace("*", "")).isPresent(), eintrag);
        }
        assertThrows(IllegalArgumentException.class,
                () -> new Wortfilterwerte(true, List.of("ab")));
        assertThrows(IllegalArgumentException.class,
                () -> new Wortfilterwerte(true, List.of("**")));
        assertThrows(IllegalArgumentException.class, () -> new Wortfilterwerte(true, null));
    }
}
