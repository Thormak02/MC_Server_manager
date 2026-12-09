package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Umbenennung;
import java.sql.SQLException;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Namensmerker in MariaDB [08.12.2026, J7-Rest] - nur gegen ein Schema mit _test. */
class MariaNamensmerkerTest {

    private static Datenbank datenbank;
    private static MariaNamensmerker merker;

    @BeforeAll
    static void verbinden() throws SQLException {
        String url = System.getProperty("freimarken.db.url", "");
        Assumptions.assumeFalse(url.isBlank(),
                "Keine Zugangsdaten - data/freimarken/datenbank.properties fehlt.");
        datenbank = new Datenbank(url,
                System.getProperty("freimarken.db.benutzer"),
                System.getProperty("freimarken.db.passwort"));
        datenbank.migriere();
        merker = new MariaNamensmerker(datenbank);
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
    @DisplayName("Je Spieler UND Art; doppelt gemerkt bleibt eine Zeile ohne Wurf")
    void jeSpielerUndArt() {
        UUID anna = UUID.randomUUID();
        UUID bert = UUID.randomUUID();
        assertFalse(merker.hatSchon(anna, Umbenennung.Was.LADEN));
        merker.merke(anna, Umbenennung.Was.LADEN);
        merker.merke(anna, Umbenennung.Was.LADEN);
        assertTrue(merker.hatSchon(anna, Umbenennung.Was.LADEN));
        assertFalse(merker.hatSchon(anna, Umbenennung.Was.INSEL));
        assertFalse(merker.hatSchon(bert, Umbenennung.Was.LADEN));
        merker.merke(anna, Umbenennung.Was.INSEL);
        assertTrue(merker.hatSchon(anna, Umbenennung.Was.INSEL));
    }
}
