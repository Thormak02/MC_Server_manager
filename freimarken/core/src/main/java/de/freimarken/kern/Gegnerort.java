package de.freimarken.kern;

import de.freimarken.kern.Gegnerwerte.Ortsregel;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * DIE ORTSREGEL DER GEGNER [12.12.2026, Q45] - die EINZIGE Stelle, die entscheidet, ob ein
 * Boss hier stehen darf. Jeder Weg fragt sie beim Erscheinen: wild, Lockmittel, Truhenwache.
 * Die Leine haelt den Boss danach in GENAU dem Kreis, den diese Regel geprueft hat.
 *
 * <p>Gefragt wird der Mittelpunkt UND acht Punkte auf dem Leinenkreis - ein Boss am Rand
 * eines Grundstuecks laeuft sonst mit seiner Leine hinein.
 * <ul>
 *   <li>{@code OFFEN}: kein Punkt gehoert einer Einheit (Parzelle, Grundstueck, Insel,
 *       Wolke und seit R49 die Hochwald-Sicherung - die Bukkit-Seite meldet sie ueber
 *       {@link Lage#einheit}, Art {@code sicherung}).</li>
 *   <li>{@code MEER}: alle Punkte liegen im offenen Meer nach der Inselplan-GEOMETRIE, nicht
 *       nach dem Besitz - ein unverkauftes Inselfeld ist morgen verkauft.</li>
 *   <li>{@code EIGENE_EINHEIT}: alle Punkte gehoeren DERSELBEN Einheit, und der Beschwoerer
 *       ist dort Eigentuemer oder Mitglied.</li>
 * </ul>
 * Eine ganz gebaute Welt und eine Welt im Frieden sind nie erlaubt. <b>Eine Stoerung heisst
 * NEIN</b> (Muster Zustaendigkeit): Ein Netzfehler darf keinen Boss auf fremden Grund setzen.
 */
public final class Gegnerort {

    private Gegnerort() {
    }

    /** Was die Regel ueber den Ort wissen muss - die Bukkit-Seite fuellt es. */
    public interface Lage {
        /** Die Einheit an diesem Punkt - wirft bei einer Stoerung der Ablage. */
        Optional<Einheit> einheit(int x, int z);

        /** Ganz gebaute Welt (Altfurt)? */
        boolean ganzGebaut();

        /** Steht die Welt im Frieden? */
        boolean imFrieden();

        /** Darf dieser Spieler auf dieser Einheit beschwoeren (Eigentuemer oder Mitglied)? */
        boolean istEigen(Einheit einheit, UUID spieler, int x, int z);

        /** Liegt dieser Punkt im offenen Meer (Inselplan)? */
        boolean offenesMeer(int x, int z);

        /**
         * Der Abtastschritt fuer {@link #fremderBesitz} [R49 Bahn B]: hoechstens die
         * kleinste Kante einer Einheit in dieser Welt (im Hochwald die Feldgroesse). Dann
         * trifft das Raster jede Einheit, die das Rechteck schneidet.
         */
        default int abtastschritt() {
            return SCHRITT;
        }
    }

    /** Der Abtastschritt ab Werk - kleiner als jede Einheit der Bauwelten. */
    public static final int SCHRITT = 8;

    /** Die neun Punkte: Mittelpunkt und acht auf dem Kreis mit diesem Radius. */
    public static int[][] punkte(int x, int z, int radius) {
        int d = (int) Math.round(radius / Math.sqrt(2.0));
        return new int[][] {
            {x, z}, {x + radius, z}, {x - radius, z}, {x, z + radius}, {x, z - radius},
            {x + d, z + d}, {x + d, z - d}, {x - d, z + d}, {x - d, z - d}};
    }

    /**
     * Ob ein Boss mit dieser Leine hier stehen darf.
     *
     * @param beschwoerer nur fuer {@code EIGENE_EINHEIT}; null heisst dort immer nein
     */
    public static boolean erlaubt(Lage lage, int x, int z, int radius, Ortsregel regel,
                                  UUID beschwoerer) {
        if (lage == null || regel == null) {
            return false;
        }
        try {
            if (lage.ganzGebaut() || lage.imFrieden()) {
                return false;
            }
            int[][] punkte = punkte(x, z, radius);
            return switch (regel) {
                case OFFEN -> alleOffen(lage, punkte);
                case MEER -> alleOffen(lage, punkte) && allesMeer(lage, punkte);
                case EIGENE_EINHEIT -> eigeneEinheit(lage, punkte, beschwoerer);
            };
        } catch (RuntimeException stoerung) {
            return false;
        }
    }

    /**
     * DIE ORTSREGEL IM TAKT [13.12.2026, G47]: Darf ein Boss (oder sein Gefolge) an diesem
     * Punkt BLEIBEN? Beim Erscheinen prueft {@link #erlaubt} neun Punkte; dazwischen kann ein
     * Grundstueck liegen, und eine Einheit kann waehrend des Kampfes entstehen. Darum fragt
     * der Takt den Punkt, an dem das Wesen GERADE steht.
     * <ul>
     *   <li>{@code OFFEN}: der Punkt gehoert keiner Einheit.</li>
     *   <li>{@code MEER}: dazu offenes Meer nach dem Inselplan.</li>
     *   <li>{@code EIGENE_EINHEIT}: der Punkt gehoert DERSELBEN Einheit wie der Kampfort
     *       (wer beschwor, hat {@link #erlaubt} schon beantwortet; ein wilder Boss hat keinen
     *       Beschwoerer, er bleibt nur auf seiner Insel).</li>
     * </ul>
     * Eine Stoerung oder keine Lage heisst NEIN - das Wesen kehrt an den Kampfort zurueck.
     */
    public static boolean bleibt(Lage lage, int ankerX, int ankerZ, int x, int z,
                                 Ortsregel regel) {
        if (lage == null || regel == null) {
            return false;
        }
        try {
            if (lage.ganzGebaut() || lage.imFrieden()) {
                return false;
            }
            return switch (regel) {
                case OFFEN -> lage.einheit(x, z).isEmpty();
                case MEER -> lage.einheit(x, z).isEmpty() && lage.offenesMeer(x, z);
                case EIGENE_EINHEIT -> {
                    Optional<Einheit> hier = lage.einheit(x, z);
                    yield hier.isPresent() && hier.equals(lage.einheit(ankerX, ankerZ));
                }
            };
        } catch (RuntimeException stoerung) {
            return false;
        }
    }

    /**
     * FREMDER BESITZ IM RECHTECK [13.12.2026, R49 Bahn B - die Naht fuer die Ueberfaelle]:
     * Liegt im Quadrat {@code x +- radius, z +- radius} eine Einheit, auf der dieser Spieler
     * NICHT Eigentuemer oder Mitglied ist?
     *
     * <p>Kein Kreis aus neun Punkten wie bei {@link #erlaubt} - zwischen ihnen laege bei
     * Umkreis 112 ein ganzes Feld. Abgetastet wird ein Raster im {@link Lage#abtastschritt}
     * samt beiden Raendern: Ist der Schritt hoechstens die kleinste Kante einer Einheit,
     * liegt in jeder Einheit, die das Quadrat schneidet, mindestens ein Punkt. Jede Einheit
     * wird EINMAL nach dem Eigentum gefragt.
     *
     * <p>Die EIGENE Einheit ist nicht fremd. Eine ganz gebaute Welt, eine Welt im Frieden,
     * kein Spieler, keine Lage und eine Stoerung heissen JA - die strenge Richtung.
     */
    public static boolean fremderBesitz(Lage lage, int x, int z, int radius, UUID spieler) {
        if (lage == null || spieler == null || radius < 0) {
            return true;
        }
        try {
            if (lage.ganzGebaut() || lage.imFrieden()) {
                return true;
            }
            int schritt = Math.max(1, lage.abtastschritt());
            Set<Einheit> geprueft = new HashSet<>();
            for (long px = (long) x - radius; ; px = Math.min(px + schritt, (long) x + radius)) {
                for (long pz = (long) z - radius; ; pz = Math.min(pz + schritt,
                        (long) z + radius)) {
                    Optional<Einheit> e = lage.einheit((int) px, (int) pz);
                    if (e.isPresent() && geprueft.add(e.get())
                            && !lage.istEigen(e.get(), spieler, (int) px, (int) pz)) {
                        return true;
                    }
                    if (pz >= (long) z + radius) {
                        break;
                    }
                }
                if (px >= (long) x + radius) {
                    break;
                }
            }
            return false;
        } catch (RuntimeException stoerung) {
            return true;
        }
    }

    private static boolean alleOffen(Lage lage, int[][] punkte) {
        for (int[] p : punkte) {
            if (lage.einheit(p[0], p[1]).isPresent()) {
                return false;
            }
        }
        return true;
    }

    private static boolean allesMeer(Lage lage, int[][] punkte) {
        for (int[] p : punkte) {
            if (!lage.offenesMeer(p[0], p[1])) {
                return false;
            }
        }
        return true;
    }

    private static boolean eigeneEinheit(Lage lage, int[][] punkte, UUID beschwoerer) {
        if (beschwoerer == null) {
            return false;
        }
        Einheit erste = null;
        for (int[] p : punkte) {
            Optional<Einheit> e = lage.einheit(p[0], p[1]);
            if (e.isEmpty()) {
                return false;
            }
            if (erste == null) {
                erste = e.get();
                if (!lage.istEigen(erste, beschwoerer, p[0], p[1])) {
                    return false;
                }
            } else if (!erste.equals(e.get())) {
                return false;
            }
        }
        return true;
    }
}
