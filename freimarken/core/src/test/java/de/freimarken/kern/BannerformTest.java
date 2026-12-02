package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Formen der Stadtbanner - ihr Wort in der Datei und welche Punkte sie bedecken.
 *
 * <p>Die Punkte sind von Hand gewaehlt und stehen als Zahlen da: je Form einer, der
 * bedeckt ist, und einer knapp daneben, der es nicht ist. So faellt eine vertauschte Seite
 * auf, und ein {@code <} statt {@code <=} an der Kante auch.
 */
@DisplayName("Die Bannerform")
class BannerformTest {

    @Test
    @DisplayName("1 - die neunzehn Woerter der Datei, in dieser Folge")
    void woerter() {
        assertEquals(List.of("streifen-oben", "streifen-unten", "streifen-links",
                "streifen-rechts", "balken", "pfahl", "kreuz", "schraegkreuz",
                "schraeg-links", "schraeg-rechts", "rand", "kreis", "raute", "halb-oben",
                "halb-unten", "halb-links", "halb-rechts", "dreieck-oben", "dreieck-unten"),
                Bannerform.alleSchluessel());
        for (Bannerform form : Bannerform.values()) {
            assertEquals(Optional.of(form), Bannerform.ausSchluessel(
                    " " + form.schluessel().toUpperCase(java.util.Locale.ROOT) + " "));
        }
        assertEquals(Optional.empty(), Bannerform.ausSchluessel("stern"));
        assertEquals(Optional.empty(), Bannerform.ausSchluessel(null));
    }

    @Test
    @DisplayName("2 - je Form ein bedeckter Punkt und ein freier daneben")
    void punkte() {
        // {form, x innen, y innen, x aussen, y aussen}
        Object[][] tafel = {
                {Bannerform.STREIFEN_OBEN, 10, 12, 10, 13},
                {Bannerform.STREIFEN_UNTEN, 10, 27, 10, 26},
                {Bannerform.STREIFEN_LINKS, 6, 20, 7, 20},
                {Bannerform.STREIFEN_RECHTS, 13, 20, 12, 20},
                {Bannerform.BALKEN, 10, 13, 10, 12},
                {Bannerform.PFAHL, 7, 5, 6, 5},
                {Bannerform.KREUZ, 8, 0, 7, 0},
                {Bannerform.KREUZ, 0, 21, 0, 22},
                {Bannerform.SCHRAEGKREUZ, 0, 0, 10, 2},
                {Bannerform.SCHRAEGKREUZ, 19, 0, 10, 37},
                {Bannerform.SCHRAEG_RECHTS, 0, 0, 19, 0},
                {Bannerform.SCHRAEG_LINKS, 19, 0, 0, 0},
                {Bannerform.RAND, 1, 20, 2, 20},
                {Bannerform.RAND, 10, 38, 10, 37},
                {Bannerform.KREIS, 10, 25, 10, 26},
                {Bannerform.RAUTE, 10, 34, 10, 35},
                {Bannerform.HALB_OBEN, 0, 19, 0, 20},
                {Bannerform.HALB_UNTEN, 0, 20, 0, 19},
                {Bannerform.HALB_LINKS, 9, 0, 10, 0},
                {Bannerform.HALB_RECHTS, 10, 0, 9, 0},
                {Bannerform.DREIECK_OBEN, 10, 18, 10, 19},
                {Bannerform.DREIECK_OBEN, 0, 0, 0, 1},
                {Bannerform.DREIECK_UNTEN, 10, 21, 10, 20},
                {Bannerform.DREIECK_UNTEN, 0, 39, 0, 38},
        };
        for (Object[] zeile : tafel) {
            Bannerform form = (Bannerform) zeile[0];
            assertTrue(form.deckt((int) zeile[1], (int) zeile[2]),
                    form.schluessel() + " muss " + zeile[1] + "," + zeile[2] + " bedecken");
            assertFalse(form.deckt((int) zeile[3], (int) zeile[4]),
                    form.schluessel() + " darf " + zeile[3] + "," + zeile[4]
                            + " nicht bedecken");
        }
    }

    @Test
    @DisplayName("3 - keine Form ist leer oder voll, keine deckt ausserhalb des Rasters")
    void wederLeerNochVoll() {
        List<String> falsch = new ArrayList<>();
        for (Bannerform form : Bannerform.values()) {
            int bedeckt = 0;
            for (int x = 0; x < Bannerform.BREITE; x++) {
                for (int y = 0; y < Bannerform.HOEHE; y++) {
                    if (form.deckt(x, y)) {
                        bedeckt++;
                    }
                }
            }
            if (bedeckt == 0 || bedeckt == 20 * 40) {
                falsch.add(form.schluessel() + " " + bedeckt);
            }
            assertFalse(form.deckt(-1, 0) || form.deckt(20, 0) || form.deckt(0, -1)
                    || form.deckt(0, 40), form.schluessel() + " deckt ausserhalb");
        }
        assertEquals(List.of(), falsch);
        assertEquals(20, Bannerform.BREITE);
        assertEquals(40, Bannerform.HOEHE);
    }
}
