package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Ein gekauftes Stueck Kosmetik - was es braucht und was es nicht annimmt. */
@DisplayName("Das Kosmetikstueck")
class KosmetikstueckTest {

    private static final Instant MITTAGS = Instant.parse("2026-12-01T12:00:00Z");

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");

    private static final UUID KASSE = UUID.fromString("00000000-0000-0000-0000-0000000000c1");

    @Test
    @DisplayName("1 - ein Stadtstueck traegt die Kasse als Traeger und den Besitzer als Zahler")
    void stadtstueck() {
        Kosmetikstueck banner = new Kosmetikstueck(KASSE, Kosmetikart.STADTBANNER,
                "stadtbanner-kreuz", ANNA, 5L, MITTAGS);

        assertEquals(KASSE, banner.traeger());
        assertEquals(ANNA, banner.bezahltVon());
        assertEquals(5L, banner.preis());
    }

    @Test
    @DisplayName("2 - gratis ist ein Kauf, ein Preis unter 0 nicht")
    void preis() {
        assertEquals(0L, new Kosmetikstueck(ANNA, Kosmetikart.TITEL, "titel-wanderer",
                ANNA, 0L, MITTAGS).preis());
        assertThrows(IllegalArgumentException.class, () -> new Kosmetikstueck(ANNA,
                Kosmetikart.TITEL, "titel-wanderer", ANNA, -1L, MITTAGS));
    }

    @Test
    @DisplayName("3 - der Posten folgt der Regel der Einstellungsdatei, bis zur Laenge der Spalte")
    void posten() {
        // 32 Zeichen gehen, 33 nicht - die Spalte ist VARCHAR(32).
        String zweiunddreissig = "titel-" + "a".repeat(26);
        assertEquals(32, new Kosmetikstueck(ANNA, Kosmetikart.TITEL, zweiunddreissig,
                ANNA, 1L, MITTAGS).posten().length());
        for (String falsch : new String[] {zweiunddreissig + "a", "Titel-Wanderer",
                "titel-wanderer ", " titel-wanderer", "1titel", "titel wanderer", "", null}) {
            assertThrows(IllegalArgumentException.class, () -> new Kosmetikstueck(ANNA,
                    Kosmetikart.TITEL, falsch, ANNA, 1L, MITTAGS), String.valueOf(falsch));
        }
    }

    @Test
    @DisplayName("4 - ohne Traeger, Art, Zahler oder Zeitpunkt gibt es kein Stueck")
    void pflichten() {
        assertThrows(IllegalArgumentException.class, () -> new Kosmetikstueck(null,
                Kosmetikart.TITEL, "titel-wanderer", ANNA, 1L, MITTAGS));
        assertThrows(IllegalArgumentException.class, () -> new Kosmetikstueck(ANNA,
                null, "titel-wanderer", ANNA, 1L, MITTAGS));
        assertThrows(IllegalArgumentException.class, () -> new Kosmetikstueck(ANNA,
                Kosmetikart.TITEL, "titel-wanderer", null, 1L, MITTAGS));
        assertThrows(IllegalArgumentException.class, () -> new Kosmetikstueck(ANNA,
                Kosmetikart.TITEL, "titel-wanderer", ANNA, 1L, null));
    }
}
