package de.freimarken.kern;

/** "Steht jetzt" nur einmal [09.12.2026, D22] - der Vertrag im Arbeitsspeicher. */
class GedenkBahnDGemeldetTest extends GedenkBahnDGemeldetVertrag {

    @Override
    protected Gedenkablage ablage() {
        return new SpeicherGedenken();
    }
}
