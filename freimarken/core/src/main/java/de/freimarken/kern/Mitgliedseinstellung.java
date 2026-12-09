package de.freimarken.kern;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Was ein Mitglied fuer sich eingestellt hat [09.12.2026, C11, Schema 98
 * {@code mitglied_einstellung}]: ob sein Abzeichen gezeigt wird, ob er auf der Stiftertafel
 * steht, und wann er zuletzt an das Ende erinnert wurde.
 *
 * @param spieler    wessen Einstellung
 * @param abzeichen  ob das Abzeichen gezeigt wird - ab Werk ja
 * @param tafel      ob er auf der Stiftertafel steht - ab Werk nein (Zustimmung noetig)
 * @param erinnertAm wann zuletzt erinnert; leer = nie
 */
public record Mitgliedseinstellung(UUID spieler, boolean abzeichen, boolean tafel,
                                   Optional<Instant> erinnertAm) {

    public Mitgliedseinstellung {
        if (spieler == null || erinnertAm == null) {
            throw new IllegalArgumentException("Eine Mitgliedseinstellung braucht den Spieler;"
                    + " nie erinnert ist Optional.empty(), null nicht");
        }
    }

    /** Die Einstellung ab Werk - Abzeichen an, Tafel aus, nie erinnert. */
    public static Mitgliedseinstellung abWerk(UUID spieler) {
        return new Mitgliedseinstellung(spieler, true, false, Optional.empty());
    }
}
