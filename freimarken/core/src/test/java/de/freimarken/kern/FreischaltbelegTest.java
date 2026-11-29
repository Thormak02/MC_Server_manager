package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Beleg einer Freischaltung und die Form der Bestellnummer (Vertrag 3 und 9). */
@DisplayName("Der Freischaltbeleg")
class FreischaltbelegTest {

    private static final Instant MITTAGS = Instant.parse("2026-11-29T12:00:00Z");

    private static final String HASH =
            "7cf629bb82226bfb6356859edb341b8f36a74d8997c4fe385dbef6dc85c5c4bb";

    @Test
    @DisplayName("1 - eine Bestellnummer ist FM- und acht Zeichen aus dem Alphabet")
    void bestellnummer() {
        assertTrue(Freischaltbeleg.istBestellnummer("FM-ABCD2345"));
        assertTrue(Freischaltbeleg.istBestellnummer("FM-23456789"));
        // Je Abweichung eine Zeile, und jede ist eine, die ueber die Konsole kommen
        // koennte: zu kurz, zu lang, klein, ohne Vorwort, ein Zeichen zum Verwechseln.
        for (String falsch : new String[] {
                "FM-ABCD234", "FM-ABCD23456", "fm-ABCD2345", "FM-abcd2345",
                "XX-ABCD2345", "FMABCD23456", "FM-ABCD2340", "FM-ABCD234O", "", null}) {
            assertFalse(Freischaltbeleg.istBestellnummer(falsch), String.valueOf(falsch));
        }
    }

    @Test
    @DisplayName("2 - Gold traegt einen Spieler und keinen Code, ein Gutschein umgekehrt")
    void artUndInhalt() {
        UUID anna = UUID.randomUUID();
        assertEquals(Freischaltbeleg.Art.GOLD,
                Freischaltbeleg.gold("FM-ABCD2345", anna, 55L, MITTAGS).art());
        assertEquals(Freischaltbeleg.Art.GUTSCHEIN,
                Freischaltbeleg.gutschein("FM-ABCD2345", HASH, 25L, MITTAGS).art());

        assertThrows(IllegalArgumentException.class, () -> new Freischaltbeleg(
                "FM-ABCD2345", Freischaltbeleg.Art.GOLD, anna, HASH, 55L, MITTAGS));
        assertThrows(IllegalArgumentException.class, () -> new Freischaltbeleg(
                "FM-ABCD2345", Freischaltbeleg.Art.GOLD, null, null, 55L, MITTAGS));
        assertThrows(IllegalArgumentException.class, () -> new Freischaltbeleg(
                "FM-ABCD2345", Freischaltbeleg.Art.GUTSCHEIN, anna, HASH, 25L, MITTAGS));
        assertThrows(IllegalArgumentException.class, () -> new Freischaltbeleg(
                "FM-ABCD2345", Freischaltbeleg.Art.GUTSCHEIN, null, null, 25L, MITTAGS));
    }

    @Test
    @DisplayName("3 - kein Beleg ueber null Goldmark, ohne Zeit oder mit falscher Nummer")
    void pflichten() {
        UUID anna = UUID.randomUUID();
        assertThrows(IllegalArgumentException.class,
                () -> Freischaltbeleg.gold("FM-ABCD2345", anna, 0L, MITTAGS));
        assertThrows(IllegalArgumentException.class,
                () -> Freischaltbeleg.gold("FM-ABCD2345", anna, -5L, MITTAGS));
        assertThrows(IllegalArgumentException.class,
                () -> Freischaltbeleg.gold("FM-ABCD2345", anna, 55L, null));
        assertThrows(IllegalArgumentException.class,
                () -> Freischaltbeleg.gold("FM-ABCD", anna, 55L, MITTAGS));
        // Und die Grenze nach unten in BEIDE Richtungen: eine Goldmark geht.
        assertEquals(1L, Freischaltbeleg.gold("FM-ABCD2345", anna, 1L, MITTAGS)
                .goldmark());
    }

    @Test
    @DisplayName("4 - die Art steht als kleiner Schluessel in der Spalte und kommt zurueck")
    void schluessel() {
        assertEquals("gold", Freischaltbeleg.Art.GOLD.schluessel());
        assertEquals("gutschein", Freischaltbeleg.Art.GUTSCHEIN.schluessel());
        for (Freischaltbeleg.Art art : Freischaltbeleg.Art.values()) {
            assertEquals(art, Freischaltbeleg.Art.ausSchluessel(art.schluessel()));
        }
        assertThrows(IllegalStateException.class,
                () -> Freischaltbeleg.Art.ausSchluessel("mitgliedschaft"));
    }
}
