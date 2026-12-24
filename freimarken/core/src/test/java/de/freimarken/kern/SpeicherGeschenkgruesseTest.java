package de.freimarken.kern;

import org.junit.jupiter.api.DisplayName;

/** SpeicherGeschenkgruesse haelt den Vertrag [24.12.2026]. */
@DisplayName("Geschenknachrichten im Speicher")
class SpeicherGeschenkgruesseTest extends GeschenkgrussVertrag {

    @Override
    protected Geschenkgrussablage ablage() {
        return new SpeicherGeschenkgruesse();
    }
}
