package de.freimarken.kern;

import java.time.Instant;
import java.util.UUID;

/**
 * Ein Beitrittshinweis zur Hausmiete [09.12.2026, B8 Block 2] (Tabelle
 * {@code haus_hinweise}): Sperre, Raeumung oder Vertragsende, das der Mieter beim naechsten
 * Beitritt EINMAL liest. Gelesen wird erst NACH dem Senden vermerkt.
 *
 * @param id      die Nummer - steigt; beim Vermerken steht der Spieler mit in der Bedingung
 * @param spieler der Mieter
 * @param haus    der Hausschluessel
 * @param art     was geschah
 * @param am      wann
 */
public record Haushinweis(long id, UUID spieler, String haus, Art art, Instant am) {

    /** Was geschah - das Wort steht in der Spalte {@code art}. */
    public enum Art {
        SPERRE("sperre"), RAEUMUNG("raeumung"), ENDE("ende"),
        /** Der Rueckbau nach dem Auszug ist fertig, der Hausrat liegt beim Kaemmerer [B13]. */
        RUECKBAU("rueckbau");

        private final String wort;

        Art(String wort) {
            this.wort = wort;
        }

        public String wort() {
            return wort;
        }

        /** Die Art zum Wort - wirft bei einem unbekannten. */
        public static Art ausWort(String wort) {
            for (Art a : values()) {
                if (a.wort.equals(wort)) {
                    return a;
                }
            }
            throw new IllegalArgumentException("Unbekannte Hinweisart: " + wort);
        }
    }

    public Haushinweis {
        if (id < 1L || spieler == null || art == null || am == null) {
            throw new IllegalArgumentException("Ein Hinweis braucht Nummer, Spieler, Art und"
                    + " Zeitpunkt");
        }
        Rueckbaueintrag.pruefeHaus(haus);
    }
}
