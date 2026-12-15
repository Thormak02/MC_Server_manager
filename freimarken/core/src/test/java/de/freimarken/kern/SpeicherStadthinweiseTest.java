package de.freimarken.kern;

import org.junit.jupiter.api.DisplayName;

@DisplayName("Stadthinweise im Speicher")
class SpeicherStadthinweiseTest extends StadthinweisVertrag {

    private SpeicherStadthinweise ablage;

    @Override
    protected void leeren() {
        ablage = new SpeicherStadthinweise();
    }

    @Override
    protected Stadthinweisablage ablage() {
        return ablage;
    }
}
