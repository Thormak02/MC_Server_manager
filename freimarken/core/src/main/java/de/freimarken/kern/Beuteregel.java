package de.freimarken.kern;

import java.util.List;
import java.util.Set;

/**
 * Saubere Beute (Jaeger, Stufe 2) [08.12.2026, J4a] - ohne Bukkit. Nur ein VORHANDENER
 * Grunddrop der Liste bekommt ein Stueck mehr; nie ein neuer Gegenstand, nie ein Lohn
 * (der Verdienst zahlt je Wesen, nicht je Drop).
 */
public final class Beuteregel {

    private Beuteregel() {
    }

    /**
     * Welcher Drop ein Stueck mehr bekommt - der erste der Liste, der noch Platz im Stapel
     * hat - oder -1.
     *
     * @param drops   die Materialien der Drops, klein, in ihrer Reihenfolge
     * @param voll    je Drop, ob sein Stapel schon voll ist
     * @param wurf100 ein Wurf 0 bis 99
     * @param chance  Prozent 0 bis 100
     */
    public static int zusatz(List<String> drops, List<Boolean> voll, Set<String> liste,
                             int wurf100, int chance) {
        if (wurf100 >= chance) {
            return -1;
        }
        for (int i = 0; i < drops.size(); i++) {
            if (liste.contains(drops.get(i)) && !voll.get(i)) {
                return i;
            }
        }
        return -1;
    }

    /** Die Erfahrung mit Aufschlag in Prozent (abgerundet). */
    public static int erfahrung(int erfahrung, int prozent) {
        if (erfahrung <= 0) {
            return Math.max(0, erfahrung);
        }
        return erfahrung + (int) ((long) erfahrung * prozent / 100L);
    }
}
