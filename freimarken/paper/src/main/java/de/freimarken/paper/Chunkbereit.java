package de.freimarken.paper;

import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.World;

/**
 * Laedt den Chunk an einer Stelle und macht danach im Hauptfaden weiter [R61b].
 *
 * <p>Ein fernes Ziel liegt oft in einem Chunk, den es noch gar nicht gibt. Ihn im Hauptfaden
 * zu erzeugen hielte den ganzen Server an - darum erst laden, dann nach Boden sehen.
 */
@FunctionalInterface
interface Chunkbereit {

    /** {@code weiter} bekommt false, wenn das Laden misslang. */
    void dann(World welt, int blockX, int blockZ, Consumer<Boolean> weiter);

    /**
     * Der echte Server: Paper ruft den Rueckweg im Hauptfaden. Was dort wirft, verschluckte
     * die Zukunft ohne ein Wort - darum steht es hier im Protokoll.
     */
    static Chunkbereit server(Logger protokoll) {
        return (welt, x, z, weiter) -> welt.getChunkAtAsync(x >> 4, z >> 4)
                .whenComplete((chunk, fehler) -> {
                    try {
                        weiter.accept(fehler == null && chunk != null);
                    } catch (RuntimeException wurf) {
                        protokoll.log(Level.SEVERE, "Nach dem Laden eines Chunks in "
                                + welt.key().asString() + " ist etwas schiefgegangen", wurf);
                    }
                });
    }
}
