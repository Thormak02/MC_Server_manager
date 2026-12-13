package de.freimarken.kern;

import org.junit.jupiter.api.DisplayName;

@DisplayName("Hochwald-Sicherungen im Speicher")
class SpeicherSicherungenTest extends SicherungsablageVertrag {

    private SpeicherSicherungen ablage;

    @Override
    protected void leeren() {
        ablage = new SpeicherSicherungen();
    }

    @Override
    protected Sicherungsablage ablage() {
        return ablage;
    }
}
