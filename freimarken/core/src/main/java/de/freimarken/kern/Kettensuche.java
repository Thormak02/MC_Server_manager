package de.freimarken.kern;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Welche Bloecke eine Massenabbau-Faehigkeit ZUSAETZLICH bricht [08.12.2026, E2, J3] - rein,
 * ueber eine Blocknaht, ohne Server pruefbar. Gebrochen wird woanders, Block fuer Block mit
 * {@code player.breakBlock}: Dann greifen Schutz, Blockbuch, Marken, Lohn, Minderung und
 * Abnutzung von selbst.
 *
 * <p>Gemeinsam: Der von Hand gebrochene Startblock zaehlt NICHT mit ({@code hoechstens} sind
 * Zusatzbloecke); ein gesetzter (markierter) Block wird weder genommen noch durchquert - er
 * trennt. Ist der Startblock selbst gesetzt oder steht sein Material nicht in der Liste,
 * gibt es keine Kette. Die Reihenfolge ist die der Breitensuche: die naechsten zuerst.
 */
public final class Kettensuche {

    /** So weit wird ein Stamm fuer die Blattpruefung hoechstens verfolgt. */
    static final int STAMM_GRENZE = 256;

    private Kettensuche() {
    }

    /** Eine Blockposition. */
    public record Ort(int x, int y, int z) {
    }

    /** Die Welt, so weit die Suche sie braucht - Materialnamen klein, ohne Namensraum. */
    public interface Naht {
        /** Das Material an dieser Stelle, klein ({@code oak_log}); nie {@code null}. */
        String material(int x, int y, int z);

        /** Ob der Block gesetzt wurde (Blockmarke). */
        boolean markiert(int x, int y, int z);

        /** Ob hier ein NATUERLICHES Blatt sitzt (Blaetter mit persistent=false). */
        boolean natuerlichesBlatt(int x, int y, int z);

        /** Ob die Pflanze hier reif ist. */
        boolean reif(int x, int y, int z);
    }

    /** Die drei Formen. */
    public enum Form {
        /** Erzader: alle 26 Nachbarn, gleiches Erz (Tiefenschiefer gleichgestellt). */
        ADER,
        /** Baum: Nachbarn auf gleicher Hoehe und darueber, gleiche Holzart, nur mit Blaettern. */
        STAMM,
        /** Feld: das Quadrat um den Start auf gleicher Hoehe, gleiche reife Pflanze. */
        SICHEL
    }

    /**
     * Die Zusatzbloecke.
     *
     * @param liste           die Materialien, an denen die Form ueberhaupt ansetzt
     * @param hoechstens      wie viele Zusatzbloecke hoechstens
     * @param mindestBlaetter nur STAMM: so viele natuerliche Blaetter muessen am Stamm sitzen
     * @param radius          nur SICHEL: 1 = 3x3
     */
    public static List<Ort> suche(Form form, Ort start, Naht naht, Set<String> liste,
                                  int hoechstens, int mindestBlaetter, int radius) {
        String material = naht.material(start.x(), start.y(), start.z());
        if (hoechstens < 1 || !liste.contains(material)
                || naht.markiert(start.x(), start.y(), start.z())) {
            return List.of();
        }
        return switch (form) {
            case ADER -> breite(start, naht, hoechstens, familie(material), false);
            case STAMM -> stamm(start, naht, hoechstens, material, mindestBlaetter);
            case SICHEL -> sichel(start, naht, hoechstens, material, radius);
        };
    }

    /** Erz und Tiefenschiefer-Erz sind eine Familie. */
    static String familie(String material) {
        return material.startsWith("deepslate_") ? material.substring("deepslate_".length())
                : material;
    }

    private static List<Ort> breite(Ort start, Naht naht, int hoechstens, String gesucht,
                                    boolean nurAufwaerts) {
        List<Ort> gefunden = new ArrayList<>();
        Set<Ort> gesehen = new HashSet<>();
        Deque<Ort> offen = new ArrayDeque<>();
        gesehen.add(start);
        offen.add(start);
        while (!offen.isEmpty() && gefunden.size() < hoechstens) {
            Ort o = offen.poll();
            for (int dy = nurAufwaerts ? 0 : -1; dy <= 1; dy++) {
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) {
                            continue;
                        }
                        Ort n = new Ort(o.x() + dx, o.y() + dy, o.z() + dz);
                        if (!gesehen.add(n)) {
                            continue;
                        }
                        String m = naht.material(n.x(), n.y(), n.z());
                        String f = nurAufwaerts ? m : familie(m);
                        if (!f.equals(gesucht) || naht.markiert(n.x(), n.y(), n.z())) {
                            continue;
                        }
                        if (gefunden.size() < hoechstens) {
                            gefunden.add(n);
                            offen.add(n);
                        }
                    }
                }
            }
        }
        return List.copyOf(gefunden);
    }

    private static List<Ort> stamm(Ort start, Naht naht, int hoechstens, String holz,
                                   int mindestBlaetter) {
        // Die Baumpruefung ueber den GANZEN Stamm (bis STAMM_GRENZE), nicht nur ueber die
        // ersten hoechstens Bloecke: Die Krone sitzt oben. Fachwerk, Dorfhaus und gesetzte
        // Blaetter (persistent) haben keine natuerlichen Blaetter - dort faellt nichts
        // ausser dem Hand-Block.
        List<Ort> stamm = breite(start, naht, Math.max(hoechstens, STAMM_GRENZE), holz, true);
        Set<Ort> blaetter = new HashSet<>();
        List<Ort> alle = new ArrayList<>(stamm);
        alle.add(start);
        int[][] seiten = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (Ort o : alle) {
            for (int[] s : seiten) {
                Ort n = new Ort(o.x() + s[0], o.y() + s[1], o.z() + s[2]);
                if (naht.natuerlichesBlatt(n.x(), n.y(), n.z())) {
                    blaetter.add(n);
                }
            }
        }
        return blaetter.size() >= mindestBlaetter
                ? List.copyOf(stamm.subList(0, Math.min(hoechstens, stamm.size()))) : List.of();
    }

    private static List<Ort> sichel(Ort start, Naht naht, int hoechstens, String pflanze,
                                    int radius) {
        if (!naht.reif(start.x(), start.y(), start.z())) {
            return List.of();
        }
        List<Ort> gefunden = new ArrayList<>();
        for (int ring = 1; ring <= radius; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) {
                        continue;
                    }
                    int x = start.x() + dx;
                    int z = start.z() + dz;
                    int y = start.y();
                    if (gefunden.size() < hoechstens && naht.material(x, y, z).equals(pflanze)
                            && naht.reif(x, y, z) && !naht.markiert(x, y, z)) {
                        gefunden.add(new Ort(x, y, z));
                    }
                }
            }
        }
        return List.copyOf(gefunden);
    }

    /**
     * Ein laufender Abbau: verteilt die Bloecke auf Ticks, {@code jeTick} je Tick.
     */
    public static final class Lauf {
        private final Deque<Ort> rest;
        private final int jeTick;

        public Lauf(List<Ort> bloecke, int jeTick) {
            if (bloecke == null || jeTick < 1) {
                throw new IllegalArgumentException("Lauf ohne Bloecke oder Budget");
            }
            this.rest = new ArrayDeque<>(bloecke);
            this.jeTick = jeTick;
        }

        /** Die Bloecke DIESES Ticks - hoechstens {@code jeTick}. */
        public List<Ort> naechste() {
            List<Ort> jetzt = new ArrayList<>();
            while (!rest.isEmpty() && jetzt.size() < jeTick) {
                jetzt.add(rest.poll());
            }
            return jetzt;
        }

        /** Ob nichts mehr zu brechen ist. */
        public boolean fertig() {
            return rest.isEmpty();
        }
    }
}
