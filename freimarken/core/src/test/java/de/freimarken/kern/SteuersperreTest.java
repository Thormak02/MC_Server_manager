package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Regel fuer Kaeufe beim Bund und die Steuerweiche [08.12.2026, Gesamtgutachten E3]. */
class SteuersperreTest {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-0000000000a1");

    @Test
    @DisplayName("Kauf beim Bund folgt der Schuld; die Weiche fragt die spaeter gesetzte Quelle")
    void weicheFragtSpaeter() {
        AtomicReference<Steuersperre> quelle = new AtomicReference<>();
        Steuersperre weiche = Steuersperre.ueber(quelle::get);
        assertFalse(weiche.bundkaufGesperrt(ANNA), "vor dem Start: nie gesperrt");
        quelle.set(GesperrteSteuer.spieler(ANNA));
        assertTrue(weiche.bundkaufGesperrt(ANNA), "danach: die echte Sperre");
        assertTrue(weiche.gesperrt(ANNA));
        assertFalse(weiche.bundkaufGesperrt(UUID.randomUUID()));
        assertFalse(Steuersperre.NIE.bundkaufGesperrt(ANNA));
        assertThrows(IllegalArgumentException.class, () -> Steuersperre.ueber(null));
    }
}
