package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Suche des Massenabbaus [08.12.2026, E2, J3] - ohne Server, ueber eine Blocknaht. */
class KettensucheTest {

    /** Eine kleine Welt: Material je Ort, sonst Stein; Marken, persistente Blaetter, unreif. */
    private static final class Welt implements Kettensuche.Naht {
        final Map<Kettensuche.Ort, String> bloecke = new HashMap<>();
        final Set<Kettensuche.Ort> marken = new HashSet<>();
        final Set<Kettensuche.Ort> gesetzteBlaetter = new HashSet<>();
        final Set<Kettensuche.Ort> unreif = new HashSet<>();

        void setze(int x, int y, int z, String m) {
            bloecke.put(new Kettensuche.Ort(x, y, z), m);
        }

        @Override
        public String material(int x, int y, int z) {
            return bloecke.getOrDefault(new Kettensuche.Ort(x, y, z), "stone");
        }

        @Override
        public boolean markiert(int x, int y, int z) {
            return marken.contains(new Kettensuche.Ort(x, y, z));
        }

        @Override
        public boolean natuerlichesBlatt(int x, int y, int z) {
            Kettensuche.Ort o = new Kettensuche.Ort(x, y, z);
            return material(x, y, z).endsWith("_leaves") && !gesetzteBlaetter.contains(o);
        }

        @Override
        public boolean reif(int x, int y, int z) {
            return !unreif.contains(new Kettensuche.Ort(x, y, z));
        }
    }

    private static final Kettensuche.Ort NULL = new Kettensuche.Ort(0, 0, 0);
    private static final Set<String> ERZE = Set.of("iron_ore", "deepslate_iron_ore", "gold_ore");

    /** Eine gerade Ader von {@code n} Bloecken ab dem Nullpunkt in x-Richtung. */
    private static Welt ader(int n) {
        Welt w = new Welt();
        for (int i = 0; i < n; i++) {
            w.setze(i, 0, 0, i % 2 == 0 ? "iron_ore" : "deepslate_iron_ore");
        }
        return w;
    }

    private static List<Kettensuche.Ort> ader(Welt w, int hoechstens) {
        return Kettensuche.suche(Kettensuche.Form.ADER, NULL, w, ERZE, hoechstens, 0, 0);
    }

    @Test
    @DisplayName("1 - Ader 5 -> 4 Zusatzbloecke (Tiefenschiefer gleichgestellt), Ader 20 -> 12")
    void aderUndHoechstzahl() {
        assertEquals(4, ader(ader(5), 12).size());
        List<Kettensuche.Ort> zwanzig = ader(ader(20), 12);
        assertEquals(12, zwanzig.size());
        assertEquals(new Kettensuche.Ort(1, 0, 0), zwanzig.get(0), "die naechsten zuerst");
        assertFalse(zwanzig.contains(NULL), "der Hand-Block zaehlt nicht mit");
    }

    @Test
    @DisplayName("2 - Ein markierter Block trennt die Ader; anderes Erz gehoert nicht dazu")
    void markeTrennt() {
        Welt w = ader(6);
        w.marken.add(new Kettensuche.Ort(2, 0, 0));
        assertEquals(List.of(new Kettensuche.Ort(1, 0, 0)), ader(w, 12));
        Welt gemischt = ader(2);
        gemischt.setze(2, 0, 0, "gold_ore");
        assertEquals(List.of(new Kettensuche.Ort(1, 0, 0)), ader(gemischt, 12));
    }

    @Test
    @DisplayName("3 - Gesetzter Start oder Material ausser Liste: keine Kette")
    void startRiegel() {
        Welt w = ader(5);
        w.marken.add(NULL);
        assertEquals(List.of(), ader(w, 12));
        assertEquals(List.of(), Kettensuche.suche(Kettensuche.Form.ADER, NULL, ader(5),
                Set.of("gold_ore"), 12, 0, 0));
    }

    /** Ein Baum: Stamm 5 hoch, Krone aus Blaettern um die Spitze. */
    private static Welt baum(boolean blaetterGesetzt) {
        Welt w = new Welt();
        for (int y = 0; y < 5; y++) {
            w.setze(0, y, 0, "oak_log");
        }
        int[][] um = {{1, 4, 0}, {-1, 4, 0}, {0, 4, 1}, {0, 4, -1}, {0, 5, 0}};
        for (int[] b : um) {
            w.setze(b[0], b[1], b[2], "oak_leaves");
            if (blaetterGesetzt) {
                w.gesetzteBlaetter.add(new Kettensuche.Ort(b[0], b[1], b[2]));
            }
        }
        return w;
    }

    private static List<Kettensuche.Ort> stamm(Welt w, int hoechstens, int blaetter) {
        return Kettensuche.suche(Kettensuche.Form.STAMM, NULL, w, Set.of("oak_log"),
                hoechstens, blaetter, 0);
    }

    @Test
    @DisplayName("4 - Baum mit natuerlichen Blaettern faellt; nur aufwaerts; Hoechstzahl greift")
    void baumFaellt() {
        assertEquals(4, stamm(baum(false), 48, 4).size());
        assertEquals(2, stamm(baum(false), 2, 1).size());
        Welt w = baum(false);
        w.setze(0, -1, 0, "oak_log");
        assertFalse(stamm(w, 48, 4).contains(new Kettensuche.Ort(0, -1, 0)), "nie abwaerts");
    }

    @Test
    @DisplayName("5 - Fachwerk ohne Blaetter, gesetzte Blaetter, zu wenig Blaetter: nichts faellt")
    void keinBaum() {
        Welt fachwerk = new Welt();
        for (int y = 0; y < 5; y++) {
            fachwerk.setze(0, y, 0, "oak_log");
        }
        assertEquals(List.of(), stamm(fachwerk, 48, 4));
        assertEquals(List.of(), stamm(baum(true), 48, 4));
        assertEquals(List.of(), stamm(baum(false), 48, 6), "5 Blaetter, 6 verlangt");
        Welt haus = baum(false);
        haus.marken.add(new Kettensuche.Ort(0, 2, 0));
        assertEquals(List.of(new Kettensuche.Ort(0, 1, 0)), stamm(haus, 48, 0),
                "gesetzter Balken trennt");
    }

    @Test
    @DisplayName("6 - Sichel 3x3: nur reife gleiche Pflanzen, gleiche Hoehe; unreifer Start = nichts")
    void sichel() {
        Welt feld = new Welt();
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                feld.setze(x, 0, z, "wheat");
            }
        }
        feld.setze(1, 0, 1, "carrots");
        feld.unreif.add(new Kettensuche.Ort(-1, 0, 0));
        feld.marken.add(new Kettensuche.Ort(0, 0, 1));
        feld.setze(0, 1, 0, "wheat");
        List<Kettensuche.Ort> r = Kettensuche.suche(Kettensuche.Form.SICHEL, NULL, feld,
                Set.of("wheat", "carrots"), 8, 0, 1);
        assertEquals(5, r.size(), r.toString());
        assertFalse(r.contains(new Kettensuche.Ort(2, 0, 0)), "Rand genau 1");
        assertFalse(r.contains(new Kettensuche.Ort(0, 1, 0)), "gleiche Hoehe");
        assertEquals(21, Kettensuche.suche(Kettensuche.Form.SICHEL, NULL, feld,
                Set.of("wheat"), 24, 0, 2).size(), "radius 2 = 5x5 ohne Mitte, Karotte,"
                + " unreif, Marke");
        feld.unreif.add(NULL);
        assertEquals(List.of(), Kettensuche.suche(Kettensuche.Form.SICHEL, NULL, feld,
                Set.of("wheat"), 8, 0, 1));
    }

    @Test
    @DisplayName("7 - Budget je Tick: 12 Bloecke bei 4 je Tick = drei Ticks")
    void budget() {
        Kettensuche.Lauf l = new Kettensuche.Lauf(ader(ader(20), 12), 4);
        assertEquals(4, l.naechste().size());
        assertEquals(4, l.naechste().size());
        assertFalse(l.fertig());
        assertEquals(4, l.naechste().size());
        assertTrue(l.fertig());
        assertEquals(List.of(), l.naechste());
    }

    @Test
    @DisplayName("8 - Kettenanteil: 100 wie ohne, 50 halbiert, 0 zahlt nichts - EINE Rechenstelle")
    void kettenanteil() {
        Verdienstwerte w = Verdienstwerte.VORGABE.mitLoehnen(Lohntafel.ausLoehnen(List.of(
                new Lohntafel.Lohn("bergmann", Taetigkeit.ABBAUEN, "iron_ore", 501L))));
        Set<String> berufe = Set.of("bergmann");
        long voll = Verdienstregel.pfennige(w, berufe, Taetigkeit.ABBAUEN, "iron_ore", 0, false);
        assertEquals(501L, voll);
        assertEquals(voll, Verdienstregel.pfennige(w, berufe, Taetigkeit.ABBAUEN, "iron_ore", 0,
                false, Map.of(), 100));
        assertEquals(250L, Verdienstregel.pfennige(w, berufe, Taetigkeit.ABBAUEN,
                "iron_ore", 0, false, Map.of(), 50));
        assertEquals(0L, Verdienstregel.pfennige(w, berufe, Taetigkeit.ABBAUEN, "iron_ore", 0,
                false, Map.of(), 0));
    }
}
