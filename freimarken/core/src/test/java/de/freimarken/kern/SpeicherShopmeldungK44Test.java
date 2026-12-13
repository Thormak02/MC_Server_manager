package de.freimarken.kern;

import org.junit.jupiter.api.DisplayName;

/** Der Shopmeldungs-Vertrag gegen den Speicher [13.12.2026, K44 Nacharbeit]. */
@DisplayName("Shopmeldung im Speicher")
class SpeicherShopmeldungK44Test extends ShopmeldungVertrag {

    private final SpeicherShopmeldungen ablage = new SpeicherShopmeldungen();

    @Override
    protected Shopmeldeablage ablage() {
        return ablage;
    }
}
