package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Werkzeugablage;
import de.freimarken.kern.Werkzeugart;
import java.sql.SQLException;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Spezialwerkzeuge in MariaDB [08.12.2026, E3, J5a] - nur gegen ein Schema mit _test. */
class MariaWerkzeugeTest {

    private static Datenbank datenbank;
    private static MariaWerkzeuge ablage;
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
        ablage = new MariaWerkzeuge(datenbank);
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
    @DisplayName("Einmal je Art, Ersatz und Reparatur bedingt, Besitzer in der Bedingung")
    void riegel() {
        UUID anna = UUID.randomUUID();
        UUID bert = UUID.randomUUID();
        long nummer = ablage.lege(anna, Werkzeugart.LATERNE, T0);
        assertTrue(nummer > 0L);
        assertEquals(-1L, ablage.lege(anna, Werkzeugart.LATERNE, T0), "zweites Stueck: Riegel");
        assertTrue(ablage.lege(bert, Werkzeugart.LATERNE, T0) > 0L, "Bert darf eines haben");
        // Fremder Besitzer und falsche Generation VOR der Grenze - sonst traefe schon
        // "stumpf" (das Gegenbeispiel muss ankommen).
        assertFalse(ablage.nutze(nummer, bert, 1, 1, 10, T0), "fremder Besitzer nutzt nicht ab");
        assertFalse(ablage.nutze(nummer, anna, 2, 1, 10, T0), "falsche Generation nutzt nicht ab");
        assertEquals(0, ablage.nummer(nummer).orElseThrow().abnutzung());
        assertTrue(ablage.nutze(nummer, anna, 1, 7, 10, T0));
        assertTrue(ablage.nutze(nummer, anna, 1, 7, 10, T0));
        assertEquals(10, ablage.nummer(nummer).orElseThrow().abnutzung(), "gedeckelt");
        assertFalse(ablage.nutze(nummer, anna, 1, 1, 10, T0), "stumpf nutzt nicht mehr ab");
        assertFalse(ablage.repariere(nummer, bert, 10, T0), "fremder Besitzer");
        assertFalse(ablage.repariere(nummer, anna, 9, T0), "veraltete Abnutzung");
        assertTrue(ablage.repariere(nummer, anna, 10, T0));
        assertFalse(ablage.ersetze(nummer, anna, 2, T0));
        assertTrue(ablage.ersetze(nummer, anna, 1, T0));
        Werkzeugablage.Stueck s = ablage.nummer(nummer).orElseThrow();
        assertEquals(new Werkzeugablage.Stueck(nummer, anna, Werkzeugart.LATERNE, 2, 0), s);
        assertEquals(1, ablage.von(anna).size());
        assertTrue(ablage.nummer(nummer + 1_000_000L).isEmpty());
    }
}
