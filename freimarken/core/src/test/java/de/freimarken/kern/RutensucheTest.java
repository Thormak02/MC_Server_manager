package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Suche der Wuenschelrute [J6]. */
class RutensucheTest {

    private static final Set<String> ERZE = Set.of("diamond_ore", "gold_ore");

    private static Rutensuche.Bloecke welt(Map<List<Integer>, String> bloecke) {
        return (x, y, z) -> bloecke.get(List.of(x, y, z));
    }

    @Test
    @DisplayName("Staerke genau an den Grenzen 8 und 16; ausserhalb des Radius nichts")
    void staerke() {
        assertEquals(Rutensuche.Staerke.STARK, Rutensuche.staerke(7.99, 32));
        assertEquals(Rutensuche.Staerke.MITTEL, Rutensuche.staerke(8.0, 32));
        assertEquals(Rutensuche.Staerke.MITTEL, Rutensuche.staerke(15.99, 32));
        assertEquals(Rutensuche.Staerke.SCHWACH, Rutensuche.staerke(16.0, 32));
        assertEquals(Rutensuche.Staerke.SCHWACH, Rutensuche.staerke(32.0, 32));
        assertNull(Rutensuche.staerke(32.01, 32));
    }

    @Test
    @DisplayName("Naechstes Erz der Liste; anderes Material nie; der naechste erlaubte gewinnt")
    void naechstesErlaubtes() {
        Map<List<Integer>, String> b = new HashMap<>();
        b.put(List.of(3, 0, 0), "chest");
        b.put(List.of(5, 0, 0), "diamond_ore");
        b.put(List.of(0, 0, 10), "gold_ore");
        b.put(List.of(1, 0, 0), "iron_ore");
        Rutensuche.Treffer t = Rutensuche.suche(welt(b), 0, 0, 0, 20, 1_000_000, -64, 320, ERZE,
                (x, y, z) -> true);
        assertEquals(5, t.x());
        assertEquals(Rutensuche.Staerke.STARK, t.staerke());
        // Fremder Grund (oder gesetzt) am naechsten - der zweitnaechste erlaubte kommt.
        Rutensuche.Treffer u = Rutensuche.suche(welt(b), 0, 0, 0, 20, 1_000_000, -64, 320,
                ERZE, (x, y, z) -> x != 5);
        assertEquals(10, u.z());
        assertEquals(Rutensuche.Staerke.MITTEL, u.staerke());
        assertNull(Rutensuche.suche(welt(b), 0, 0, 0, 20, 1_000_000, -64, 320, ERZE,
                (x, y, z) -> false), "nirgends erlaubt");
    }

    @Test
    @DisplayName("Harte Obergrenze: der Radius schrumpft, bis der Wuerfel passt")
    void obergrenze() {
        assertEquals(32, Rutensuche.radius(32, 300_000));
        assertEquals(31, Rutensuche.radius(32, 274_624), "65^3 = 274.625 - eins zu viel");
        assertEquals(0, Rutensuche.radius(32, 1));
        Map<List<Integer>, String> b = new HashMap<>();
        b.put(List.of(6, 0, 0), "diamond_ore");
        assertNull(Rutensuche.suche(welt(b), 0, 0, 0, 20, 125, -64, 320, ERZE, (x, y, z) -> true),
                "Radius 2 - das Erz bei 6 liegt ausserhalb");
        assertEquals(6, Rutensuche.suche(welt(b), 0, 0, 0, 20, 2_197, -64, 320, ERZE,
                (x, y, z) -> true).x(), "Radius 6 - genau getroffen");
        int[] besucht = {0};
        Rutensuche.suche((x, y, z) -> {
            besucht[0]++;
            return null;
        }, 0, 0, 0, 32, 1_000, -64, 320, ERZE, (x, y, z) -> true);
        assertTrue(besucht[0] <= 1_000, "besucht " + besucht[0]);
    }

    @Test
    @DisplayName("Leser-Riegel der Rute: nur *_ore und ancient_debris")
    void nurErze() {
        assertTrue(Werkzeugwerte.Rute.erlaubtesErz("deepslate_diamond_ore"));
        assertTrue(Werkzeugwerte.Rute.erlaubtesErz("ancient_debris"));
        assertFalse(Werkzeugwerte.Rute.erlaubtesErz("chest"));
        assertFalse(Werkzeugwerte.Rute.erlaubtesErz("spawner"));
        assertFalse(Werkzeugwerte.Rute.erlaubtesErz("ore"));
        assertThrows(IllegalArgumentException.class, () -> new Werkzeugwerte.Rute(32, 1_000,
                0L, List.of("chest")));
    }
}
