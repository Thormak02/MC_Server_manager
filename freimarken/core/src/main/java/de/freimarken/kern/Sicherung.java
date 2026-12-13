package de.freimarken.kern;

import java.time.Instant;
import java.util.UUID;

/**
 * Eine Hochwald-Sicherung [13.12.2026, V45, Plan 8.2] - ein Feld im festen Raster der
 * Freibauwelt, in dem nur der Eigentuemer baut, abbaut und oeffnet.
 *
 * <p>Die Zelle und nicht ein Mittelpunkt: Im Raster gibt es keine Ueberlappung, und der
 * EINDEUTIGE Schluessel (welt, zelleX, zelleZ) in der Ablage verhindert einen
 * Doppelkauf desselben Feldes schon in der Datenbank.
 */
public record Sicherung(long id, String welt, int zelleX, int zelleZ, UUID eigentuemer,
                        long preis, Instant erworbenAm) {

    public Sicherung {
        if (welt == null || welt.isBlank()) {
            throw new IllegalArgumentException("Weltschluessel fehlt");
        }
        if (eigentuemer == null) {
            throw new IllegalArgumentException("Eine Sicherung ohne Eigentuemer schuetzt"
                    + " fuer niemanden");
        }
        if (preis < 0) {
            throw new IllegalArgumentException("Negativer Preis: " + preis);
        }
        if (erworbenAm == null) {
            throw new IllegalArgumentException("Erwerbszeit fehlt");
        }
    }

    /** Ob dieser Spieler NICHT der Eigentuemer ist. */
    public boolean gehoertNicht(UUID spieler) {
        return !eigentuemer.equals(spieler);
    }

    /** Ob dieser Spieler hier bauen darf - heute nur der Eigentuemer. */
    public boolean darfBauen(UUID spieler) {
        return eigentuemer.equals(spieler);
    }
}
