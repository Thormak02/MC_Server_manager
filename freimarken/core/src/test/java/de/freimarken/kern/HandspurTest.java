package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Handspur [13.12.2026, R49 Bahn E]: Saeule, Weite, Hoehe, Ablauf, Deckel. */
@DisplayName("Handspur - der Nachbruch nach einer Spielerhandlung")
class HandspurTest {

    @Test
    @DisplayName("E49-H1: die Saeule ist gedeckt, nach oben und unten, seitlich nicht")
    void saeule() {
        Handspur s = new Handspur();
        s.lege("hochwald", 10, 64, 10, 0, 32, 100, 60);
        assertTrue(s.deckt("hochwald", 10, 64, 10, 100));
        assertTrue(s.deckt("hochwald", 10, 90, 10, 100));
        assertTrue(s.deckt("hochwald", 10, 33, 10, 100));
        assertFalse(s.deckt("hochwald", 10, 97, 10, 100));
        assertFalse(s.deckt("hochwald", 10, 31, 10, 100));
        assertFalse(s.deckt("hochwald", 11, 64, 10, 100));
        assertFalse(s.deckt("hochwald", 10, 64, 9, 100));
    }

    @Test
    @DisplayName("E49-H2: eine andere Welt ist nie gedeckt")
    void andereWelt() {
        Handspur s = new Handspur();
        s.lege("hochwald", 0, 64, 0, 4, 32, 0, 60);
        assertFalse(s.deckt("kornmark", 0, 64, 0, 0));
    }

    @Test
    @DisplayName("E49-H3: die Weite gilt als Wuerfelabstand")
    void weite() {
        Handspur s = new Handspur();
        s.lege("w", 0, 64, 0, 8, 32, 0, 60);
        assertTrue(s.deckt("w", 8, 64, -8, 0));
        assertFalse(s.deckt("w", 9, 64, 0, 0));
        assertFalse(s.deckt("w", 0, 64, 9, 0));
    }

    @Test
    @DisplayName("E49-H4: die Spur gilt bis zum letzten Tick und ist dann weg")
    void ablauf() {
        Handspur s = new Handspur();
        s.lege("w", 0, 64, 0, 0, 32, 100, 60);
        assertTrue(s.deckt("w", 0, 64, 0, 160));
        assertFalse(s.deckt("w", 0, 64, 0, 161));
        assertEquals(0, s.anzahl(161));
    }

    @Test
    @DisplayName("E49-H5: der Speicher ist gedeckelt, die aeltesten fallen zuerst")
    void deckel() {
        Handspur s = new Handspur();
        for (int i = 0; i < Handspur.HOECHSTENS + 50; i++) {
            s.lege("w", i * 100, 64, 0, 0, 1, 0, 1000);
        }
        assertEquals(Handspur.HOECHSTENS, s.anzahl(0));
        assertFalse(s.deckt("w", 0, 64, 0, 0));
        assertTrue(s.deckt("w", (Handspur.HOECHSTENS + 49) * 100, 64, 0, 0));
    }

    @Test
    @DisplayName("E49-H6: eine Spur an anderer Stelle oeffnet die Farm nicht")
    void nachbarFarm() {
        Handspur s = new Handspur();
        s.lege("w", 100, 64, 100, 0, 32, 0, 60);
        // Eine Maschine ein paar Bloecke weiter bekommt keinen Drop.
        assertFalse(s.deckt("w", 103, 64, 100, 0));
        assertFalse(s.deckt("w", 100, 64, 104, 0));
    }
}
