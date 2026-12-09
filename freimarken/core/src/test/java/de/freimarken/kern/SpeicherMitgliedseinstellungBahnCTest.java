package de.freimarken.kern;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;

/** Der Einstellungsvertrag gegen den Speicher [09.12.2026, C11]. */
@DisplayName("Mitgliedseinstellung im Speicher")
class SpeicherMitgliedseinstellungBahnCTest extends MitgliedseinstellungVertrag {

    private Mitgliedseinstellungsablage ablage;

    @BeforeEach
    void neu() {
        ablage = new SpeicherMitgliedseinstellungen();
    }

    @Override
    protected Mitgliedseinstellungsablage ablage() {
        return ablage;
    }
}
