package de.freimarken.kern;

import org.junit.jupiter.api.DisplayName;

@DisplayName("Adresskonten im Speicher (Bahn D, D40)")
class SpeicherAdressenTest extends AdressVertrag {

    private final SpeicherAdressen ablage = new SpeicherAdressen();

    @Override
    protected Adressablage ablage() {
        return ablage;
    }
}
