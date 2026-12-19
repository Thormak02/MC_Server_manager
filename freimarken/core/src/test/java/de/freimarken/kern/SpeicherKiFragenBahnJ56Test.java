package de.freimarken.kern;

import org.junit.jupiter.api.DisplayName;

/** SpeicherKiFragen haelt den Vertrag der Auskunft [R56 Bahn J56]. */
@DisplayName("Fragen an die Auskunft im Speicher (Bahn J56)")
class SpeicherKiFragenBahnJ56Test extends KiFrageVertrag {

    @Override
    protected Kifrageablage ablage() {
        return new SpeicherKiFragen();
    }
}
