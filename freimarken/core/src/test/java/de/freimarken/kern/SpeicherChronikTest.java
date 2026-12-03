package de.freimarken.kern;

import org.junit.jupiter.api.DisplayName;

@DisplayName("Chronik im Arbeitsspeicher")
class SpeicherChronikTest extends ChronikVertrag {

    @Override
    protected Chronikablage ablage() {
        return new SpeicherChronik();
    }
}
