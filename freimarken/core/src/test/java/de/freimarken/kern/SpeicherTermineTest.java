package de.freimarken.kern;

import org.junit.jupiter.api.DisplayName;

@DisplayName("Termine im Arbeitsspeicher")
class SpeicherTermineTest extends TerminVertrag {

    @Override
    protected Terminablage ablage() {
        return new SpeicherTermine();
    }
}
