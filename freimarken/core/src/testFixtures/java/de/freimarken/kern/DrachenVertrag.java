package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Was JEDE {@link Drachenablage} halten muss [11.12.2026, E40] - SpeicherDrachen und
 * MariaDrachen erben diese Proben.
 */
public abstract class DrachenVertrag {

    public static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-000000004001");
    public static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-000000004002");
    private static final Instant T0 = Instant.parse("2026-12-11T12:00:00Z");

    /** Eine frische, leere Ablage. */
    protected abstract Drachenablage ablage();

    @Test
    @DisplayName("40e-v1 Drachenflug: ein unbekannter Spieler ist nicht frei")
    void unbekannt() {
        assertFalse(ablage().istFrei(ANNA));
    }

    @Test
    @DisplayName("40e-v2 Drachenflug: genau einmal je Spieler, der zweite Eintrag sagt false")
    void einmal() {
        Drachenablage a = ablage();
        assertTrue(a.schalteFrei(new Drachenablage.Freischaltung(ANNA, 25L, T0)));
        assertFalse(a.schalteFrei(new Drachenablage.Freischaltung(ANNA, 30L, T0)));
        assertTrue(a.istFrei(ANNA));
    }

    @Test
    @DisplayName("40e-v3 Drachenflug: Spieler sind getrennt")
    void getrennt() {
        Drachenablage a = ablage();
        a.schalteFrei(new Drachenablage.Freischaltung(ANNA, 25L, T0));
        assertFalse(a.istFrei(BERT));
    }
}
