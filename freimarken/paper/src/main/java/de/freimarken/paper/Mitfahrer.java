package de.freimarken.paper;

import java.util.logging.Level;
import java.util.logging.Logger;

/** Fuer die Mitfahrer des Spielzeittakts: Was einer wirft, haelt weder Takt noch Nachbarn auf. */
final class Mitfahrer {

    private Mitfahrer() {
    }

    /** @param was wer hier arbeitet, als Anfang von "... ging nicht" */
    static void versuche(Logger protokoll, String was, Runnable tat) {
        try {
            tat.run();
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, was + " ging nicht: "
                    + fehler.getClass().getSimpleName(), fehler);
        }
    }
}
