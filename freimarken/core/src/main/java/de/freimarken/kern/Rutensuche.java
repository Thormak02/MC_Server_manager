package de.freimarken.kern;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Die Suche der Wuenschelrute [08.12.2026, E3, J6] - ohne Bukkit, ueber eine Blocknaht.
 *
 * <p>Sie kennt NUR die Erze ihrer Liste (der Leser laesst nur {@code *_ore} und
 * {@code ancient_debris} zu) - Fundstuecke, Jagdstationen und andere Orte des Plugins sind
 * keine Bloecke dieser Art und kommen darum nie heraus. Die Zahl der besuchten Bloecke ist
 * HART begrenzt: Ist der Wuerfel des Radius groesser als {@code hoechstens}, wird der Radius
 * verkleinert. Gefragt wird nach Grund und Marke ({@link Erlaubt}) erst in der Reihenfolge
 * des Abstands, bis zum ersten erlaubten Treffer - dieselbe Frage wie beim Erzspuersinn.
 */
public final class Rutensuche {

    /** Wie stark die Rute ausschlaegt - nie eine Koordinate. */
    public enum Staerke {
        /** naeher als {@link #STARK_UNTER} Bloecke */
        STARK,
        /** naeher als {@link #MITTEL_UNTER} Bloecke */
        MITTEL,
        /** sonst, innerhalb des Radius */
        SCHWACH
    }

    public static final int STARK_UNTER = 8;
    public static final int MITTEL_UNTER = 16;

    /** Die Naht: der Materialname an einer Stelle - {@code null}, wenn nichts Bekanntes. */
    @FunctionalInterface
    public interface Bloecke {
        String material(int x, int y, int z);
    }

    /** Die Naht: ob der Spieler an dieser Stelle suchen darf (Grund, nicht gesetzt). */
    @FunctionalInterface
    public interface Erlaubt {
        boolean darf(int x, int y, int z);
    }

    /** Der naechste erlaubte Treffer. */
    public record Treffer(int x, int y, int z, double abstand, Staerke staerke) {
    }

    private Rutensuche() {
    }

    /** Der groesste Radius, dessen Wuerfel hoechstens {@code hoechstens} Bloecke hat. */
    public static int radius(int gewuenscht, int hoechstens) {
        int r = Math.max(0, gewuenscht);
        while (r > 0 && (2L * r + 1L) * (2L * r + 1L) * (2L * r + 1L) > hoechstens) {
            r--;
        }
        return r;
    }

    /** Die Staerke nach dem Abstand - {@code null} ausserhalb des Radius. */
    public static Staerke staerke(double abstand, int radius) {
        if (abstand < STARK_UNTER) {
            return Staerke.STARK;
        }
        if (abstand < MITTEL_UNTER) {
            return Staerke.MITTEL;
        }
        return abstand <= radius ? Staerke.SCHWACH : null;
    }

    /**
     * Sucht das naechste erlaubte Erz der Liste.
     *
     * @param minY unterste Hoehe der Welt (eingeschlossen)
     * @param maxY oberste Hoehe der Welt (ausgeschlossen)
     * @return der Treffer - oder {@code null}
     */
    public static Treffer suche(Bloecke bloecke, int mx, int my, int mz, int radius,
                                int hoechstens, int minY, int maxY, Set<String> erze,
                                Erlaubt erlaubt) {
        int r = radius(radius, hoechstens);
        List<int[]> kandidaten = new ArrayList<>();
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                int y = my + dy;
                if (y < minY || y >= maxY) {
                    continue;
                }
                for (int dz = -r; dz <= r; dz++) {
                    String m = bloecke.material(mx + dx, y, mz + dz);
                    if (m != null && erze.contains(m)) {
                        kandidaten.add(new int[] {mx + dx, y, mz + dz, dx * dx + dy * dy + dz * dz});
                    }
                }
            }
        }
        kandidaten.sort(Comparator.comparingInt(k -> k[3]));
        for (int[] k : kandidaten) {
            double abstand = Math.sqrt(k[3]);
            Staerke s = staerke(abstand, r);
            if (s == null) {
                // Die Ecken des Wuerfels liegen ausserhalb der Kugel - nach Abstand
                // sortiert, kommt danach nichts Naeheres mehr.
                return null;
            }
            if (erlaubt.darf(k[0], k[1], k[2])) {
                return new Treffer(k[0], k[1], k[2], abstand, s);
            }
        }
        return null;
    }
}
