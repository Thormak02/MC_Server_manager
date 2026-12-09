package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Verzierungsablage;
import de.freimarken.kern.Verzierungswerte;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Freigeschaltete Verzierungsmuster gegen die echte Datenbank (_test-Schema). */
class MariaVerzierungenTest {

    private static Datenbank datenbank;
    private static MariaVerzierungen ablage;
    private static final Instant T0 = Instant.parse("2026-12-07T23:55:00.123Z");

    @BeforeAll
    static void verbinden() throws SQLException {
        String url = System.getProperty("freimarken.db.url", "");
        Assumptions.assumeFalse(url.isBlank(),
                "Keine Zugangsdaten - data/freimarken/datenbank.properties fehlt.");
        datenbank = new Datenbank(url,
                System.getProperty("freimarken.db.benutzer"),
                System.getProperty("freimarken.db.passwort"));
        datenbank.migriere();
        ablage = new MariaVerzierungen(datenbank);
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
    @DisplayName("Genau einmal je Spieler und Muster; ein anderer Spieler ist getrennt")
    void genauEinmal() {
        UUID anna = UUID.randomUUID();
        UUID bert = UUID.randomUUID();
        assertTrue(ablage.schalteFrei(new Verzierungsablage.Freischaltung(anna, "vex",
                Verzierungswerte.Waehrung.GOLDMARK, 10L, T0)));
        assertFalse(ablage.schalteFrei(new Verzierungsablage.Freischaltung(anna, "vex",
                Verzierungswerte.Waehrung.MARK, 5_000L, T0)), "zweites Mal");
        assertTrue(ablage.schalteFrei(new Verzierungsablage.Freischaltung(anna, "dune",
                Verzierungswerte.Waehrung.MARK, 5_000L, T0)));
        assertEquals(Set.of("dune", "vex"), ablage.freie(anna));
        assertEquals(Set.of(), ablage.freie(bert));
        assertTrue(ablage.istFrei(anna, "vex"));
        assertFalse(ablage.istFrei(bert, "vex"));
    }
}
