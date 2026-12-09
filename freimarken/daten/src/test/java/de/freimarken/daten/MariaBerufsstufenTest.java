package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Berufsstufen in MariaDB [08.12.2026, E2, J1] - nur gegen ein Schema mit _test. */
class MariaBerufsstufenTest {

    private static Datenbank datenbank;
    private static MariaBerufsstufen ablage;
    private static final Instant T0 = Instant.parse("2026-12-08T10:00:00.123Z");

    @BeforeAll
    static void verbinden() throws SQLException {
        String url = System.getProperty("freimarken.db.url", "");
        Assumptions.assumeFalse(url.isBlank(),
                "Keine Zugangsdaten - data/freimarken/datenbank.properties fehlt.");
        datenbank = new Datenbank(url,
                System.getProperty("freimarken.db.benutzer"),
                System.getProperty("freimarken.db.passwort"));
        datenbank.migriere();
        ablage = new MariaBerufsstufen(datenbank);
    }

    @AfterAll
    static void trennen() {
        if (datenbank != null) {
            datenbank.close();
        }
    }

    @BeforeEach
    void leeren() throws SQLException {
        datenbank.leereAlles();
    }

    @Test
    @DisplayName("Nur der Reihe nach und bedingt auf die gelesene Stufe; Spieler getrennt")
    void reiheUndRiegel() {
        UUID anna = UUID.randomUUID();
        UUID bert = UUID.randomUUID();
        assertEquals(Map.of(), ablage.stufen(anna));
        assertTrue(ablage.hebe(anna, "bergmann", 0, T0));
        assertFalse(ablage.hebe(anna, "bergmann", 0, T0), "zweite erste Stufe: Riegel");
        assertFalse(ablage.hebe(anna, "bergmann", 2, T0), "falsche bisherige Stufe");
        assertTrue(ablage.hebe(anna, "bergmann", 1, T0));
        assertTrue(ablage.hebe(anna, "fischer", 0, T0));
        assertEquals(Map.of("bergmann", 2, "fischer", 1), ablage.stufen(anna));
        assertEquals(Map.of(), ablage.stufen(bert));
    }
}
