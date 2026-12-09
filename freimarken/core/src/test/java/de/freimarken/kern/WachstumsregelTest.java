package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Wachstumsschub [08.12.2026, J4a] und der Setzling zum Stamm - ohne Bukkit. */
class WachstumsregelTest {

    private static final Set<String> FELD = Set.copyOf(Wachstumsregel.FELDFRUECHTE);

    /** Ein Feld: je Ort Material, Alter, Hoechstalter; sonst Luft. */
    private static final class Feld implements Wachstumsregel.Feld {
        final Map<Kettensuche.Ort, Object[]> bloecke = new HashMap<>();

        Feld setze(int x, int y, int z, String material, int alter, int max) {
            bloecke.put(new Kettensuche.Ort(x, y, z), new Object[] {material, alter, max});
            return this;
        }

        private Object[] b(int x, int y, int z) {
            return bloecke.getOrDefault(new Kettensuche.Ort(x, y, z),
                    new Object[] {"air", 0, 0});
        }

        @Override
        public String material(int x, int y, int z) {
            return (String) b(x, y, z)[0];
        }

        @Override
        public int alter(int x, int y, int z) {
            return (Integer) b(x, y, z)[1];
        }

        @Override
        public int hoechstesAlter(int x, int y, int z) {
            return (Integer) b(x, y, z)[2];
        }
    }

    private static final Kettensuche.Ort MITTE = new Kettensuche.Ort(0, -60, 0);

    @Test
    @DisplayName("1 - Rand genau am Radius, einen weiter nicht; Hoehe +-1, +-2 nicht")
    void rand() {
        Feld f = new Feld().setze(2, -60, -2, "wheat", 0, 7).setze(3, -60, 0, "wheat", 0, 7)
                .setze(0, -59, 0, "carrots", 1, 7).setze(0, -62, 0, "wheat", 0, 7);
        List<Wachstumsregel.Schub> s = Wachstumsregel.auswahl(MITTE, 2, 2, f, FELD);
        assertEquals(List.of(new Wachstumsregel.Schub(new Kettensuche.Ort(2, -60, -2), 2),
                new Wachstumsregel.Schub(new Kettensuche.Ort(0, -59, 0), 3)), s);
    }

    @Test
    @DisplayName("2 - Stufen gedeckelt am Hoechstalter; 0 = reif; reife bleiben aus")
    void stufen() {
        Feld f = new Feld().setze(0, -60, 0, "wheat", 6, 7).setze(1, -60, 0, "beetroots", 3, 3)
                .setze(-1, -60, 0, "nether_wart", 0, 3);
        assertEquals(List.of(new Wachstumsregel.Schub(new Kettensuche.Ort(-1, -60, 0), 2),
                        new Wachstumsregel.Schub(new Kettensuche.Ort(0, -60, 0), 7)),
                Wachstumsregel.auswahl(MITTE, 1, 2, f, FELD));
        assertEquals(List.of(new Wachstumsregel.Schub(new Kettensuche.Ort(-1, -60, 0), 3),
                        new Wachstumsregel.Schub(new Kettensuche.Ort(0, -60, 0), 7)),
                Wachstumsregel.auswahl(MITTE, 1, 0, f, FELD));
    }

    @Test
    @DisplayName("3 - Nur die Liste der Art UND nur Feldfruechte: Staengel bleibt, auch wenn gelistet")
    void liste() {
        Feld f = new Feld().setze(0, -60, 0, "melon_stem", 0, 7).setze(1, -60, 0, "wheat", 0, 7)
                .setze(-1, -60, 0, "carrots", 0, 7);
        assertEquals(List.of(new Wachstumsregel.Schub(new Kettensuche.Ort(1, -60, 0), 7)),
                Wachstumsregel.auswahl(MITTE, 1, 0, f, Set.of("wheat", "melon_stem")));
    }

    @Test
    @DisplayName("4 - Setzling zum Stamm; Nether, entrindet, Holz: keiner")
    void setzling() {
        assertEquals(Optional.of("oak_sapling"), Wachstumsregel.setzling("oak_log"));
        assertEquals(Optional.of("dark_oak_sapling"), Wachstumsregel.setzling("dark_oak_log"));
        assertEquals(Optional.of("mangrove_propagule"), Wachstumsregel.setzling("mangrove_log"));
        for (String nichts : List.of("crimson_stem", "stripped_oak_log", "oak_wood",
                "oak_planks")) {
            assertTrue(Wachstumsregel.setzling(nichts).isEmpty(), nichts);
        }
    }
}
