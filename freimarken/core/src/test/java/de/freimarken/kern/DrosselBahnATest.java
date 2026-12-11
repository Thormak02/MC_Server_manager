package de.freimarken.kern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;

/** Drosselzeiten Kern [11.12.2026, A37]: SpeicherDrossel haelt den Vertrag. */
@DisplayName("Drosselzeiten - Speicher (Bahn A, A37)")
class DrosselBahnATest {

    @Nested
    @DisplayName("SpeicherDrossel haelt den Drosselvertrag ein")
    class Vertrag extends DrosselVertrag {
        @Override
        protected Drosselablage ablage() {
            return new SpeicherDrossel();
        }
    }
}
