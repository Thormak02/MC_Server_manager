package de.freimarken.paper;

import org.bukkit.entity.LivingEntity;

/**
 * DER ELITE-HAKEN [13.12.2026, R49 Plan 3.3; Geruest N49] - macht ein schon lebendes Wesen
 * zur Elite-Art aus gegner.yml, auch wenn es nicht NATURAL entstand. Heute wertet die
 * Gegnerwache nur natuerliche Spawns auf; die Hauptleute eines Ueberfalls (Bahn G) kommen
 * ueber diesen Haken dazu.
 *
 * <p>Bahn F setzt ihn in der Gegnerwache um, Bahn G ruft ihn. Bis F gemergt ist, gilt
 * {@link #KEINER}: Er tut nichts und sagt {@code false}. Das Plugin haelt den Haken im Feld
 * {@code elitehaken}; wer ihn braucht, fragt es beim GEBRAUCH (Lieferant), nicht beim Bau -
 * F und G laufen parallel, die Reihenfolge ihrer Einrichtung entscheidet so nichts.
 */
interface Elitehaken {

    /** Die Vorgabe: tut nichts. */
    Elitehaken KEINER = new Elitehaken() {
    };

    /**
     * Wertet {@code wesen} zur Elite-Art {@code art} auf (gegner.yml {@code arten.<art>},
     * Stufe elite) - in der Welt {@code welt} (Name wie unter welten:).
     *
     * @return {@code true}, wenn das Wesen danach Elite ist; die Vorgabe: {@code false}
     */
    default boolean werteAuf(LivingEntity wesen, String art, String welt) {
        return false;
    }
}
