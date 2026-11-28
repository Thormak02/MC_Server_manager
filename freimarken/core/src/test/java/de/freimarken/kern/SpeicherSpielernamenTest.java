package de.freimarken.kern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;

/**
 * Die fluechtige Namensablage - sie haelt denselben Vertrag wie die MariaDB-Fassung.
 *
 * <p>Nichts ausser dem geerbten Vertrag, wie bei {@code SpeicherAnmeldungenTest}: Jede
 * Zusage steht EINMAL in {@link NamensVertrag} und gilt damit fuer beide Umsetzungen.
 */
@DisplayName("Die Spielernamen im Speicher")
class SpeicherSpielernamenTest {

    @Nested
    @DisplayName("halten den Vertrag")
    class HaltenDenVertrag extends NamensVertrag {

        @Override
        protected Namensablage ablage() {
            return new SpeicherSpielernamen();
        }
    }
}
