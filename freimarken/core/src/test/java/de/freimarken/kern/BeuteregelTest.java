package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Saubere Beute [08.12.2026, J4a] - ohne Bukkit. */
class BeuteregelTest {

    private static final Set<String> LISTE = Set.of("leather", "bone");

    @Test
    @DisplayName("1 - Chance: Wurf unter der Chance trifft, gleich ihr nicht; 0 und 100")
    void chance() {
        List<String> d = List.of("beef", "leather");
        List<Boolean> v = List.of(false, false);
        assertEquals(1, Beuteregel.zusatz(d, v, LISTE, 24, 25));
        assertEquals(-1, Beuteregel.zusatz(d, v, LISTE, 25, 25));
        assertEquals(-1, Beuteregel.zusatz(d, v, LISTE, 0, 0));
        assertEquals(1, Beuteregel.zusatz(d, v, LISTE, 99, 100));
    }

    @Test
    @DisplayName("2 - Nur vorhandene Drops der Liste, nur mit Platz im Stapel")
    void nurVorhandene() {
        assertEquals(-1, Beuteregel.zusatz(List.of("beef", "rotten_flesh"),
                List.of(false, false), LISTE, 0, 100));
        assertEquals(2, Beuteregel.zusatz(List.of("leather", "beef", "bone"),
                List.of(true, false, false), LISTE, 0, 100));
        assertEquals(-1, Beuteregel.zusatz(List.of(), List.of(), LISTE, 0, 100));
    }

    @Test
    @DisplayName("3 - Erfahrung: +50 % abgerundet, 0 bleibt 0")
    void erfahrung() {
        assertEquals(7, Beuteregel.erfahrung(5, 50));
        assertEquals(5, Beuteregel.erfahrung(5, 0));
        assertEquals(0, Beuteregel.erfahrung(0, 200));
    }
}
