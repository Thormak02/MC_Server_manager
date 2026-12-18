package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ChronikzeileTest {

    private static final Instant AM = Instant.parse("2026-12-03T12:00:00Z");

    private static Chronikzeile zeile(Chronikart art, String bezug, Instant am, String name) {
        return Chronikzeile.mitName(art, bezug, am, name, null);
    }

    @Test
    @DisplayName("Die Grenzen sind die der Spalten")
    void grenzen() {
        assertEquals(40, zeile(Chronikart.TERMIN, "b".repeat(40), AM, "").bezug().length());
        assertEquals(48, zeile(Chronikart.TERMIN, "1", AM, "n".repeat(48)).name().length());

        assertAbgewiesen(Chronikart.TERMIN, "b".repeat(41), AM, "");
        assertAbgewiesen(Chronikart.TERMIN, "1", AM, "n".repeat(49));
        assertAbgewiesen(Chronikart.TERMIN, " ", AM, "");
        assertAbgewiesen(Chronikart.TERMIN, null, AM, "");
        assertAbgewiesen(Chronikart.TERMIN, "1", AM, null);
        assertAbgewiesen(Chronikart.TERMIN, "1", null, "");
        assertAbgewiesen(null, "1", AM, "");
        assertAbgewiesen(Chronikart.TERMIN, "1", AM, "a\tb");
    }

    private static void assertAbgewiesen(Chronikart art, String bezug, Instant am, String name) {
        assertThrows(IllegalArgumentException.class, () -> zeile(art, bezug, am, name));
    }

    @Test
    @DisplayName("Die Schluessel stehen so in der Datenbank und auf der Spielerseite")
    void schluessel() {
        assertEquals(List.of("stadt_gegruendet", "stadt_aufgeloest", "termin", "angelsieger",
                        "angelrekord", "inselspitze", "gegner_sieg",
                        "erstbezwingung"), // [R50 B50]
                Stream.of(Chronikart.values()).map(Chronikart::schluessel).toList());
        for (Chronikart art : Chronikart.values()) {
            assertEquals(Optional.of(art), Chronikart.ausSchluessel(art.schluessel()));
            assertTrue(art.schluessel().length() <= 24, "die Spalte fasst 24 Zeichen");
        }
        assertEquals(Optional.empty(), Chronikart.ausSchluessel("von-morgen"));
        assertEquals(Optional.empty(), Chronikart.ausSchluessel(null));
    }
}
