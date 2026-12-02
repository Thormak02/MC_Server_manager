package de.freimarken.kern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;

/**
 * Die fluechtige Ablage der Kosmetik - sie haelt denselben Vertrag wie die
 * MariaDB-Fassung, und zwar mit den Regeln der Tabellen von Hand nachgebildet.
 */
@DisplayName("Die Kosmetik im Speicher")
class SpeicherKosmetikTest {

    @Nested
    @DisplayName("haelt den Vertrag")
    class HaeltDenVertrag extends KosmetikVertrag {

        @Override
        protected Kosmetikablage ablage() {
            return new SpeicherKosmetik();
        }
    }
}
