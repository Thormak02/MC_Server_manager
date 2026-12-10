package de.freimarken.kern;

import java.util.Optional;
import java.util.UUID;

/**
 * Wo die Mitgliedseinstellungen liegen [09.12.2026, C11] - nur Lesen und Setzen.
 */
public interface Mitgliedseinstellungsablage {

    /** Die Einstellung dieses Spielers - leer, wenn er nie etwas eingestellt hat. */
    Optional<Mitgliedseinstellung> lies(UUID spieler);

    /** Setzt die Einstellung (anlegen oder ersetzen). */
    void setze(Mitgliedseinstellung einstellung);

    /**
     * Alle Spieler, die der Stiftertafel zugestimmt haben ({@code tafel} an), nach Kennung
     * sortiert [A23, A8] - ob ihre Stufe noch gilt, fragt der Aufrufer.
     */
    java.util.List<UUID> mitTafel();
}
