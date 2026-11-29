package de.freimarken.kern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;

/**
 * Die fluechtige Ablage der Freischaltungen und Gutscheine - sie haelt denselben Vertrag
 * wie die MariaDB-Fassung.
 */
@DisplayName("Die Freischaltungen im Speicher")
class SpeicherFreischaltungenTest {

    @Nested
    @DisplayName("halten den Vertrag")
    class HaltenDenVertrag extends FreischaltVertrag {

        @Override
        protected Freischaltablage ablage() {
            return new SpeicherFreischaltungen();
        }
    }
}
