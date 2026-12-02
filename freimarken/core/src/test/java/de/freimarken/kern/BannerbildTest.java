package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Das Bild eines Stadtbanners - als PNG geschrieben, zurueckgelesen und Punkt fuer Punkt
 * geprueft [Plan 15 Zeile 18a, K7].
 *
 * <p>Die Punkte sind von Hand gewaehlt, die Farben und Kennungen stehen als Literale da:
 * die Kennungen gerechnet mit SHA-256 ausserhalb dieses Programms (Python, hashlib), nicht
 * mit der geprueften Methode.
 */
@DisplayName("Das Bannerbild")
class BannerbildTest {

    private static final int ROT = 0x8c3431;
    private static final int GOLD = 0xc6a15b;
    private static final int DUNKEL = 0x2b2b2b;

    /** Das ausgelieferte Banner: goldenes Kreuz auf Rot, darueber ein dunkler Rand. */
    private static Kosmetikposten.Stadtbanner kreuzMitRand() {
        return new Kosmetikposten.Stadtbanner("#8c3431", List.of(
                new Kosmetikposten.Zeichen(Bannerform.KREUZ, "#c6a15b"),
                new Kosmetikposten.Zeichen(Bannerform.RAND, "#2b2b2b")));
    }

    @Test
    @DisplayName("1 - das PNG zurueckgelesen: Groesse, Grund, Zeichen, und das spaetere liegt oben")
    void pngZurueckgelesen() throws Exception {
        BufferedImage bild = ImageIO.read(new ByteArrayInputStream(
                Bannerbild.png(kreuzMitRand(), 2)));

        assertEquals(40, bild.getWidth(), "20 Punkte, je 2 breit");
        assertEquals(80, bild.getHeight(), "40 Punkte, je 2 hoch");
        // Punkt (5, 5): weder Kreuz noch Rand - der Grund. Beide Pixel des Quadrats.
        assertEquals(ROT, farbe(bild, 10, 10));
        assertEquals(ROT, farbe(bild, 11, 11));
        // Punkt (10, 20): die Mitte des Kreuzes.
        assertEquals(GOLD, farbe(bild, 20, 40));
        assertEquals(GOLD, farbe(bild, 21, 41));
        // Punkt (0, 0): nur der Rand.
        assertEquals(DUNKEL, farbe(bild, 0, 0));
        // Punkt (10, 1): Kreuz UND Rand bedecken ihn - der Rand steht in der Datei
        // spaeter, also liegt er oben.
        assertEquals(DUNKEL, farbe(bild, 20, 2));
        assertEquals(DUNKEL, farbe(bild, 21, 3));
        // Punkt (10, 2): nur noch das Kreuz.
        assertEquals(GOLD, farbe(bild, 20, 4));
    }

    @Test
    @DisplayName("2 - die Reihenfolge der Zeichen entscheidet, was oben liegt")
    void reihenfolgeEntscheidet() {
        BufferedImage umgekehrt = Bannerbild.bild(new Kosmetikposten.Stadtbanner("#8c3431",
                List.of(new Kosmetikposten.Zeichen(Bannerform.RAND, "#2b2b2b"),
                        new Kosmetikposten.Zeichen(Bannerform.KREUZ, "#c6a15b"))), 1);

        assertEquals(20, umgekehrt.getWidth());
        assertEquals(40, umgekehrt.getHeight());
        assertEquals(GOLD, farbe(umgekehrt, 10, 1), "jetzt liegt das Kreuz oben");
        assertEquals(DUNKEL, farbe(umgekehrt, 0, 0));
    }

    @Test
    @DisplayName("3 - groesste Vergroesserung: 80 mal 160, jeder Punkt ein Quadrat von 4")
    void groessteVergroesserung() {
        BufferedImage bild = Bannerbild.bild(kreuzMitRand(), 4);

        assertEquals(80, bild.getWidth());
        assertEquals(160, bild.getHeight());
        assertEquals(ROT, farbe(bild, 20, 20), "Punkt (5, 5)");
        assertEquals(ROT, farbe(bild, 23, 23), "das ganze Quadrat");
        assertEquals(DUNKEL, farbe(bild, 79, 159), "die letzte Ecke ist Rand");
    }

    @Test
    @DisplayName("4 - die Kennung ist stabil und aendert sich mit dem Entwurf")
    void kennung() {
        assertEquals("02e62b95", Bannerbild.kennung(kreuzMitRand()));
        assertEquals("02e62b95", Bannerbild.kennung(kreuzMitRand()), "derselbe Entwurf");
        assertEquals("50ef4388", Bannerbild.kennung(new Kosmetikposten.Stadtbanner("#8c3431",
                List.of(new Kosmetikposten.Zeichen(Bannerform.RAND, "#2b2b2b"),
                        new Kosmetikposten.Zeichen(Bannerform.KREUZ, "#c6a15b")))),
                "andere Reihenfolge");
        assertEquals("c3f52c23", Bannerbild.kennung(new Kosmetikposten.Stadtbanner("#8c3432",
                List.of(new Kosmetikposten.Zeichen(Bannerform.KREUZ, "#c6a15b"),
                        new Kosmetikposten.Zeichen(Bannerform.RAND, "#2b2b2b")))),
                "ein Punkt anderer Grund");
        assertNotEquals(Bannerbild.dateiname(kreuzMitRand(), 2),
                Bannerbild.dateiname(kreuzMitRand(), 3));
    }

    @Test
    @DisplayName("5 - der Dateiname traegt Kennung UND Groesse")
    void dateiname() {
        // Eine Datei, die schon da ist, schreibt die Karte nicht neu - ohne die Groesse im
        // Namen stuende nach einer geaenderten banner-groesse weiter das alte Bild.
        assertEquals("freimarken-banner-02e62b95-2.png", Bannerbild.dateiname(kreuzMitRand(), 2));
        assertEquals("freimarken-banner-02e62b95-4.png", Bannerbild.dateiname(kreuzMitRand(), 4));
    }

    /** Die Farbe eines Pixels ohne Deckkraft - {@code 0xRRGGBB}. */
    private static int farbe(BufferedImage bild, int x, int y) {
        return bild.getRGB(x, y) & 0xffffff;
    }
}
