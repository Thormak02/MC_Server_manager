package de.freimarken.kern;

import org.junit.jupiter.api.DisplayName;

/** SpeicherDrachen haelt den Drachenvertrag [E40]. */
@DisplayName("Drachenflug-Freischaltung im Speicher (Bahn E, E40)")
class SpeicherDrachenBahnETest extends DrachenVertrag {

    @Override
    protected Drachenablage ablage() {
        return new SpeicherDrachen();
    }
}
