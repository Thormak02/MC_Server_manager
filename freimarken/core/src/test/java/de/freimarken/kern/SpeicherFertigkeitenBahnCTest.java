package de.freimarken.kern;

import org.junit.jupiter.api.DisplayName;

/** SpeicherFertigkeiten haelt den Fertigkeitsvertrag [C39]. */
@DisplayName("Fertigkeiten im Speicher (Bahn C, C39)")
class SpeicherFertigkeitenBahnCTest extends FertigkeitsVertrag {

    @Override
    protected Fertigkeitsablage ablage() {
        return new SpeicherFertigkeiten();
    }
}
