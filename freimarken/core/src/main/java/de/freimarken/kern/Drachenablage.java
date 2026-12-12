package de.freimarken.kern;

import java.time.Instant;
import java.util.UUID;

/**
 * Wer die Drachenfluege freigeschaltet hat [11.12.2026, E40] - Tabelle
 * {@code drachenflug_frei}, eine Zeile je Spieler.
 */
public interface Drachenablage {

    /** Eine Freischaltung, wie sie bezahlt wurde (Goldmark). */
    record Freischaltung(UUID spieler, long goldmark, Instant am) {
        public Freischaltung {
            if (spieler == null || am == null || goldmark < 0L) {
                throw new IllegalArgumentException("Eine Freischaltung braucht Spieler, Preis"
                        + " und Zeit");
            }
        }
    }

    /**
     * Traegt die Freischaltung ein - GENAU EINMAL je Spieler.
     *
     * @return false, wenn der Spieler schon frei war; dann darf nicht gebucht werden
     */
    boolean schalteFrei(Freischaltung freischaltung);

    /** Ob der Spieler die Drachenfluege freigeschaltet hat. */
    boolean istFrei(UUID spieler);
}
