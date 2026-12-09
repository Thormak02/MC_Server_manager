package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Heimatablage;
import de.freimarken.kern.Heimatwerte;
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

/** Heimatpunkte und Plaetze gegen die echte Datenbank (_test-Schema). */
class MariaHeimatTest {

    private static Datenbank datenbank;
    private static MariaHeimat heimat;
    private static final Instant T0 = Instant.parse("2026-12-07T00:05:00.123Z");

    @BeforeAll
    static void verbinden() throws SQLException {
        String url = System.getProperty("freimarken.db.url", "");
        Assumptions.assumeFalse(url.isBlank(),
                "Keine Zugangsdaten - data/freimarken/datenbank.properties fehlt.");
        datenbank = new Datenbank(url,
                System.getProperty("freimarken.db.benutzer"),
                System.getProperty("freimarken.db.passwort"));
        datenbank.migriere();
        heimat = new MariaHeimat(datenbank);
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

    private static Heimatablage.Punkt punkt(UUID wer, String name, double x, Instant zeit) {
        return new Heimatablage.Punkt(wer, Heimatwerte.Art.HEIM, name, "minecraft:altfurt",
                x, -60.0, 3.5, 90f, -10f, zeit);
    }

    @Test
    @DisplayName("Aelteste zuerst - nicht alphabetisch; Versetzen behaelt die Zeit")
    void reihenfolge() {
        UUID anna = UUID.randomUUID();
        // Alphabetisch umgekehrt zur Zeit: z ist der aelteste.
        heimat.setze(punkt(anna, "z", 1.0, T0));
        heimat.setze(punkt(anna, "a", 2.0, T0.plusSeconds(5)));
        assertEquals(List.of("z", "a"), heimat.punkte(anna, Heimatwerte.Art.HEIM).stream()
                .map(Heimatablage.Punkt::name).toList());
        heimat.setze(punkt(anna, "z", 7.0, T0.plusSeconds(99)));
        Heimatablage.Punkt z = heimat.punkte(anna, Heimatwerte.Art.HEIM).get(0);
        assertEquals("z", z.name());
        assertEquals(7.0, z.x());
        assertEquals(T0, z.gesetzt());
        assertEquals(90f, z.yaw());
        assertEquals("minecraft:altfurt", z.welt());
        assertTrue(heimat.punkte(anna, Heimatwerte.Art.WARP).isEmpty());
        assertTrue(heimat.entferne(anna, Heimatwerte.Art.HEIM, "z"));
        assertFalse(heimat.entferne(anna, Heimatwerte.Art.HEIM, "z"));
        assertEquals(1, heimat.punkte(anna, Heimatwerte.Art.HEIM).size());
    }

    @Test
    @DisplayName("Der Platzzaehler waechst nur vom erwarteten Stand aus")
    void zaehler() {
        UUID anna = UUID.randomUUID();
        assertEquals(0, heimat.gekauft(anna, Heimatwerte.Art.WARP));
        assertTrue(heimat.erhoeheGekauft(anna, Heimatwerte.Art.WARP, 0));
        assertFalse(heimat.erhoeheGekauft(anna, Heimatwerte.Art.WARP, 0));
        assertEquals(1, heimat.gekauft(anna, Heimatwerte.Art.WARP));
        assertFalse(heimat.erhoeheGekauft(anna, Heimatwerte.Art.WARP, 2));
        assertTrue(heimat.erhoeheGekauft(anna, Heimatwerte.Art.WARP, 1));
        assertEquals(2, heimat.gekauft(anna, Heimatwerte.Art.WARP));
        assertEquals(0, heimat.gekauft(anna, Heimatwerte.Art.HEIM));
    }
}
