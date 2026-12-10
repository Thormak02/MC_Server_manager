package de.freimarken.kern;

/** Der Merker "nie gebaut" [10.12.2026, D27] - der Vertrag im Arbeitsspeicher. */
class GedenkNieGebautBahnDTest extends GedenkNieGebautBahnDVertrag {

    @Override
    protected Gedenkablage ablage() {
        return new SpeicherGedenken();
    }
}
