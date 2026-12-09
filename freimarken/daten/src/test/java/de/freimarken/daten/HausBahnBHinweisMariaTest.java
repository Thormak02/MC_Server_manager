package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;

import de.freimarken.kern.Haushinweis;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Beitrittshinweise gegen die echte Datenbank (_test) [09.12.2026, B8]. */
@DisplayName("Haushinweise in MariaDB")
class HausBahnBHinweisMariaTest {

    private static final Instant T0 = Instant.parse("2026-12-09T23:55:00.123Z");
    private static Datenbank datenbank;
    private static MariaHaushinweise ablage;

    @BeforeAll
    static void verbinden() throws SQLException {
        String url = System.getProperty("freimarken.db.url", "");
        Assumptions.assumeFalse(url.isBlank(),
                "Keine Zugangsdaten - data/freimarken/datenbank.properties fehlt.");
        datenbank = new Datenbank(url,
                System.getProperty("freimarken.db.benutzer"),
                System.getProperty("freimarken.db.passwort"));
        datenbank.migriere();
        ablage = new MariaHaushinweise(datenbank);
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
    @DisplayName("Anlegen, ungelesen in Reihenfolge mit allen Spalten, nur eigene vermerken")
    void hinUndZurueck() {
        UUID anna = UUID.randomUUID();
        UUID bert = UUID.randomUUID();
        ablage.lege(anna, "anker", Haushinweis.Art.SPERRE, T0);
        ablage.lege(anna, "anker", Haushinweis.Art.RAEUMUNG, T0.plusSeconds(1));
        ablage.lege(bert, "kate", Haushinweis.Art.ENDE, T0);
        List<Haushinweis> annas = ablage.ungelesen(anna);
        assertEquals(2, annas.size());
        assertEquals(Haushinweis.Art.SPERRE, annas.get(0).art());
        assertEquals("anker", annas.get(0).haus());
        assertEquals(T0, annas.get(0).am(), "Millisekunden ohne Zonenreise");
        assertEquals(0, ablage.vermerkeGelesen(bert, List.of(annas.get(0).id())));
        assertEquals(1, ablage.vermerkeGelesen(anna, List.of(annas.get(0).id())));
        assertEquals(0, ablage.vermerkeGelesen(anna, List.of(annas.get(0).id())));
        assertEquals(List.of(annas.get(1)), ablage.ungelesen(anna));
        assertEquals(1, ablage.ungelesen(bert).size());
    }
}
