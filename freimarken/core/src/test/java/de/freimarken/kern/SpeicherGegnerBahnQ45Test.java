package de.freimarken.kern;

import org.junit.jupiter.api.DisplayName;

/** SpeicherGegner haelt den Gegnervertrag [Q45]. */
@DisplayName("Gegnerablage im Speicher (Bahn Q45)")
class SpeicherGegnerBahnQ45Test extends GegnerVertrag {

    @Override
    protected Gegnerablage ablage() {
        return new SpeicherGegner();
    }
}
