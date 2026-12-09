package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Steuerablage;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Grundsteuer gegen die echte Datenbank (_test-Schema). */
class MariaSteuerTest {

    private static Datenbank datenbank;
    private static MariaSteuer steuer;
    private static final Instant JETZT = Instant.parse("2026-12-07T00:05:00Z");

    @BeforeAll
    static void verbinden() throws SQLException {
        String url = System.getProperty("freimarken.db.url", "");
        Assumptions.assumeFalse(url.isBlank(),
                "Keine Zugangsdaten - data/freimarken/datenbank.properties fehlt.");
        datenbank = new Datenbank(url,
                System.getProperty("freimarken.db.benutzer"),
                System.getProperty("freimarken.db.passwort"));
        datenbank.migriere();
        steuer = new MariaSteuer(datenbank);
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
    @DisplayName("Eine Woche je Konto nur einmal, die erste Laufwoche ist die kleinste")
    void wochen() {
        UUID anna = UUID.randomUUID();
        LocalDate woche = LocalDate.parse("2026-11-30");
        assertEquals(Optional.empty(), steuer.ersteLaufwoche());
        assertTrue(steuer.merkeWoche(woche, anna, 1_000L, JETZT));
        assertFalse(steuer.merkeWoche(woche, anna, 1_000L, JETZT));
        assertTrue(steuer.wocheErhoben(woche, anna));
        assertFalse(steuer.wocheErhoben(woche.plusWeeks(1), anna));
        assertTrue(steuer.merkeWoche(woche, Steuerablage.LAUF, 0L, JETZT));
        assertTrue(steuer.merkeWoche(woche.minusWeeks(2), Steuerablage.LAUF, 0L, JETZT));
        assertEquals(Optional.of(woche.minusWeeks(2)), steuer.ersteLaufwoche());
    }

    @Test
    @DisplayName("Schuld setzen, aendern und mit 0 herausnehmen")
    void schuld() {
        UUID bert = UUID.randomUUID();
        assertEquals(0L, steuer.schuld(bert));
        steuer.setzeSchuld(bert, 1_100L, JETZT);
        assertEquals(1_100L, steuer.schuld(bert));
        steuer.setzeSchuld(bert, 2_600L, JETZT);
        assertEquals(2_600L, steuer.schuld(bert));
        steuer.setzeSchuld(bert, 0L, JETZT);
        assertEquals(0L, steuer.schuld(bert));
    }
}
