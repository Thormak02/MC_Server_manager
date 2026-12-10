package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Bahn F28 [10.12.2026, Befund A26]: Ein Text nur aus geschuetzten Leerzeichen war brauchbar -
 * {@code trim} nimmt nur, was bis zum Leerzeichen reicht. Jetzt ist Rand jeder Leerraum
 * ({@code isWhitespace} oder {@code isSpaceChar}), in {@code brauchbar} UND {@code geprueft}.
 * Die Zeichen ausserhalb ASCII sind gebaut, nicht geschrieben.
 */
@DisplayName("Bahn F28: Klartext - geschuetzte Leerzeichen sind Rand")
class BahnF28KlartextTest {

    private static final char NBSP = (char) 0x00A0;
    private static final char ZIFFERNRAUM = (char) 0x2007;
    private static final char SCHMAL = (char) 0x202F;

    @Test
    @DisplayName("F28-5 nur geschuetzte Leerzeichen (auch gemischt) sind nicht brauchbar;"
            + " a + NBSP ist es, Umlaute bleiben")
    void geschuetzteLeerzeichen() {
        for (char z : new char[] {NBSP, ZIFFERNRAUM, SCHMAL}) {
            String rein = String.valueOf(z);
            assertFalse(Klartext.brauchbar(rein, 1, 10), Integer.toHexString(z));
            assertFalse(Klartext.brauchbar(" " + z + " " + z + " ", 1, 10),
                    Integer.toHexString(z));
            assertEquals("", Klartext.geprueft(" " + z + " ", 10, "Grund"));
            assertTrue(Klartext.brauchbar("a" + z, 1, 10), Integer.toHexString(z));
            assertEquals("a", Klartext.geprueft(z + "a" + z, 10, "Grund"));
            // In der Mitte bleibt es stehen - Rand ist nur der Rand.
            assertEquals("a" + z + "b", Klartext.geprueft(" a" + z + "b ", 10, "Grund"));
        }
        // An der Grenze: brauchbar und geprueft zaehlen gleich - sonst sagte brauchbar ja,
        // und geprueft wuerfe danach "laenger als".
        String fuenf = "x".repeat(5) + NBSP;
        assertTrue(Klartext.brauchbar(fuenf, 1, 5));
        assertEquals("xxxxx", Klartext.geprueft(fuenf, 5, "Grund"));
        // Umlaute bleiben unveraendert, alter Rand (Leerzeichen, Tab) wie vorher.
        String gruen = "Gr" + (char) 0x00FC + "n " + (char) 0x00C4 + "rger";
        assertEquals(gruen, Klartext.geprueft("\t " + gruen + " \t", 20, "Grund"));
        assertTrue(Klartext.brauchbar(gruen, 1, 20));
        assertTrue(Klartext.nurSichtbares(gruen));
    }
}
