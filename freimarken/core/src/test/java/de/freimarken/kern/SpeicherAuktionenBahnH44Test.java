package de.freimarken.kern;

import org.junit.jupiter.api.DisplayName;

/** SpeicherAuktionen haelt den Auktionsvertrag [H44]. */
@DisplayName("Auktionen im Speicher (Bahn H44)")
class SpeicherAuktionenBahnH44Test extends AuktionVertrag {

    @Override
    protected Auktionsablage ablage() {
        return new SpeicherAuktionen();
    }
}
