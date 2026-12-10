package de.freimarken.paper;

import de.freimarken.kern.Festbuch;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.Reisekostenwerte;
import java.time.Instant;
import java.util.Optional;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Supplier;
import org.bukkit.Location;

/**
 * Die Freifahrt zum Stadtfest [09.12.2026, E21, D3]: Waehrend ein Fest laeuft, kostet
 * {@code /warp freistadt <stadt>} in GENAU diese Stadt nichts. {@code /tpa}, {@code /zurueck}
 * und Heimatpunkte kosten weiter - sie fragen einen anderen Weg.
 *
 * <p>Die Regel steht hier, ohne Server pruefbar; {@link Reise} fragt sie an EINER Stelle.
 */
final class Festfreifahrt {

    private Festfreifahrt() {
    }

    /**
     * Die Frage fuer {@link Reise#gibFreifahrt}.
     *
     * @param stadtAm die Freistadt an einem Ort - leer ausserhalb jeder Stadt
     * @param feste   das Festbuch
     * @param uhr     jetzt
     */
    static BiPredicate<Reisekostenwerte.Weg, Location> frage(
            Function<Location, Optional<Parzelle>> stadtAm, Festbuch feste,
            Supplier<Instant> uhr) {
        return (weg, ziel) -> {
            if (weg != Reisekostenwerte.Weg.WARP_FREISTADT || ziel == null || feste == null) {
                return false;
            }
            try {
                Optional<Parzelle> stadt = stadtAm.apply(ziel);
                return stadt.isPresent() && feste.laeuftIn(stadt.get().kasse(), uhr.get());
            } catch (RuntimeException fehler) {
                // Nicht lesbar: Die Reise kostet wie sonst - nie umgekehrt.
                return false;
            }
        };
    }
}
