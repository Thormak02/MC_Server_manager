package de.freimarken.kern;

import org.junit.jupiter.api.DisplayName;

@DisplayName("Fehlerberichte im Arbeitsspeicher")
class SpeicherFehlerberichteTest extends FehlerablageVertrag {

    private final SpeicherFehlerberichte ablage = new SpeicherFehlerberichte();

    @Override
    protected Fehlerablage ablage() {
        return ablage;
    }
}
