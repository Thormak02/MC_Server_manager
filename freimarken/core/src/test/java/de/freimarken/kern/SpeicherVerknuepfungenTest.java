package de.freimarken.kern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;

/**
 * Die fluechtige Ablage der Verknuepfungscodes - sie haelt denselben Vertrag wie die
 * MariaDB-Fassung.
 */
@DisplayName("Die Verknuepfungscodes im Speicher")
class SpeicherVerknuepfungenTest {

    @Nested
    @DisplayName("halten den Vertrag")
    class HaltenDenVertrag extends VerknuepfVertrag {

        @Override
        protected Verknuepfablage ablage() {
            return new SpeicherVerknuepfungen();
        }
    }
}
