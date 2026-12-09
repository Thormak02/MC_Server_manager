package de.freimarken.kern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;

/** Die Gedenk-Antraege im Arbeitsspeicher halten den Vertrag [D11]. */
@DisplayName("Gedenken im Arbeitsspeicher")
class SpeicherGedenkenTest {

    @Nested
    @DisplayName("Haelt den Gedenkvertrag ein")
    class Vertrag extends GedenkVertrag {
        @Override
        protected Gedenkablage ablage() {
            return new SpeicherGedenken();
        }
    }
}
