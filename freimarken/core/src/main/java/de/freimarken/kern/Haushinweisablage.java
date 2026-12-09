package de.freimarken.kern;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Wo die Beitrittshinweise der Hausmiete liegen [09.12.2026, B8 Block 2] - Tabelle
 * {@code haus_hinweise}. Muster Meldewesen (Lehre antwort-als-zustand): anlegen beim
 * Ereignis, lesen beim Beitritt, gelesen vermerken NACH dem Senden. Wirft
 * {@link IllegalArgumentException} bei fehlenden Angaben und {@link IllegalStateException},
 * wenn nicht gelesen oder geschrieben werden konnte.
 */
public interface Haushinweisablage {

    /** Legt einen ungelesenen Hinweis an. */
    void lege(UUID spieler, String haus, Haushinweis.Art art, Instant am);

    /** Die ungelesenen Hinweise eines Spielers, der aelteste zuerst - leer, wenn keine. */
    List<Haushinweis> ungelesen(UUID spieler);

    /**
     * Vermerkt die genannten Hinweise als gelesen - nur die EIGENEN (der Spieler steht in der
     * Bedingung; eine Nummer kann nach einem Neustart wiederkommen).
     *
     * @return wie viele es wirklich waren
     */
    int vermerkeGelesen(UUID spieler, List<Long> ids);
}
