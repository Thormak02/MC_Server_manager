package de.freimarken.kern;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Wo die Beitrittshinweise an Stadtbesitzer liegen [13.12.2026, N48] - Tabelle
 * {@code stadt_hinweise}. Muster {@link Haushinweisablage} (Meldewesen, Lehre
 * antwort-als-zustand): anlegen beim Ereignis, lesen beim Beitritt, gelesen vermerken NACH
 * dem Senden. Wirft {@link IllegalArgumentException} bei fehlenden Angaben und
 * {@link IllegalStateException}, wenn nicht gelesen oder geschrieben werden konnte.
 */
public interface Stadthinweisablage {

    /** Legt einen ungelesenen Hinweis an. */
    void lege(UUID spieler, long stadt, String name, Stadthinweis.Art art, Instant am);

    /** Die ungelesenen Hinweise eines Spielers, der aelteste zuerst - leer, wenn keine. */
    List<Stadthinweis> ungelesen(UUID spieler);

    /**
     * Vermerkt die genannten Hinweise als gelesen - nur die EIGENEN (der Spieler steht in der
     * Bedingung; eine Nummer kann nach einem Neustart wiederkommen).
     *
     * @return wie viele es wirklich waren
     */
    int vermerkeGelesen(UUID spieler, List<Long> ids);
}
