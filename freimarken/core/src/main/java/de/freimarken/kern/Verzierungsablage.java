package de.freimarken.kern;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/**
 * Welche Verzierungsmuster ein Spieler freigeschaltet hat [07.12.2026, E4] - Tabelle
 * {@code verzierung_frei}, eine Zeile je Spieler und Muster.
 */
public interface Verzierungsablage {

    /** Eine Freischaltung, wie sie bezahlt wurde. */
    record Freischaltung(UUID spieler, String muster, Verzierungswerte.Waehrung waehrung,
                         long preis, Instant am) {
        public Freischaltung {
            if (spieler == null || muster == null || waehrung == null || am == null) {
                throw new IllegalArgumentException("Eine Freischaltung braucht Spieler,"
                        + " Muster, Waehrung und Zeit");
            }
        }
    }

    /**
     * Traegt die Freischaltung ein - GENAU EINMAL je Spieler und Muster.
     *
     * @return false, wenn das Muster schon frei war; dann darf nicht gebucht werden
     */
    boolean schalteFrei(Freischaltung freischaltung);

    /** Die freigeschalteten Muster des Spielers. */
    Set<String> freie(UUID spieler);

    default boolean istFrei(UUID spieler, String muster) {
        return freie(spieler).contains(muster);
    }
}
