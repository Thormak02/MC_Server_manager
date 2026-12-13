package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Vertrag jeder {@link Sicherungsablage} [13.12.2026, V45] - Speicher und MariaDB. */
public abstract class SicherungsablageVertrag {

    protected static final String WELT = "freimarken:hochwald";

    private final UUID anna = UUID.randomUUID();
    private final UUID bert = UUID.randomUUID();

    protected abstract Sicherungsablage ablage();

    protected void leeren() {
    }

    @BeforeEach
    void aufbauen() {
        leeren();
    }

    @Test
    @DisplayName("45v-V1: angelegt kommt mit allen Feldern zurueck - X und Z nicht vertauscht")
    void angelegtUndGelesen() {
        Sicherungsablage ablage = ablage();
        Sicherung neu = ablage.anlegen(WELT, 3, -7, anna, 5_000L);
        List<Sicherung> alle = ablage.alle();
        assertEquals(1, alle.size());
        Sicherung gelesen = alle.get(0);
        assertEquals(neu.id(), gelesen.id());
        assertEquals(WELT, gelesen.welt());
        assertEquals(3, gelesen.zelleX());
        assertEquals(-7, gelesen.zelleZ());
        assertEquals(anna, gelesen.eigentuemer());
        assertEquals(5_000L, gelesen.preis());
    }

    @Test
    @DisplayName("45v-V2: dasselbe Feld zweimal wirft IllegalStateException")
    void doppeltWirft() {
        Sicherungsablage ablage = ablage();
        ablage.anlegen(WELT, 1, 1, anna, 5_000L);
        assertThrows(IllegalStateException.class,
                () -> ablage.anlegen(WELT, 1, 1, bert, 5_000L));
        assertEquals(1, ablage.alle().size());
        // Dasselbe Feld in einer anderen Welt ist ein anderes Feld.
        ablage.anlegen("freimarken:anderswo", 1, 1, bert, 5_000L);
        assertEquals(2, ablage.alle().size());
    }

    @Test
    @DisplayName("45v-V3: entfernen nur mit dem Eigentuemer in der Bedingung")
    void entfernenNurEigentuemer() {
        Sicherungsablage ablage = ablage();
        Sicherung s = ablage.anlegen(WELT, 0, 0, anna, 5_000L);
        assertFalse(ablage.entfernen(s.id(), bert));
        assertEquals(1, ablage.alle().size());
        assertTrue(ablage.entfernen(s.id(), anna));
        assertTrue(ablage.alle().isEmpty());
        assertFalse(ablage.entfernen(s.id(), anna));
    }
}
