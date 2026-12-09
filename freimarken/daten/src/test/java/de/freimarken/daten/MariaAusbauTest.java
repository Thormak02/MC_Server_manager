package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Ausbaustufe und Verkaufsgebuehr je Freistadt gegen die echte Datenbank (_test-Schema). */
class MariaAusbauTest {

    private static Datenbank datenbank;
    private static MariaLager lager;
    private static MariaAusbau ausbau;

    @BeforeAll
    static void verbinden() throws SQLException {
        String url = System.getProperty("freimarken.db.url", "");
        Assumptions.assumeFalse(url.isBlank(),
                "Keine Zugangsdaten - data/freimarken/datenbank.properties fehlt.");
        datenbank = new Datenbank(url,
                System.getProperty("freimarken.db.benutzer"),
                System.getProperty("freimarken.db.passwort"));
        datenbank.migriere();
        lager = new MariaLager(datenbank);
        ausbau = new MariaAusbau(datenbank);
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

    private long stadt(int x) {
        return lager.freistadtAnlegen("freimarken:freistaedte", x, 4, UUID.randomUUID(),
                0L, "ausbau-" + x).id();
    }

    @Test
    @DisplayName("Gebuehr auf Stufe 1 gesetzt - der erste Ausbau hebt die Zeile trotzdem, genau einmal")
    void ersterAusbauMitGebuehrzeile() {
        long id = stadt(1);
        ausbau.setzeGebuehr(id, 5);
        assertEquals(1, ausbau.stufe(id), "die Zeile steht auf Stufe 1");
        assertEquals(Map.of(id, 5), ausbau.gebuehren());
        assertTrue(ausbau.erhoehe(id, 1));
        assertFalse(ausbau.erhoehe(id, 1), "ein zweites Mal von 1 hebt nichts");
        assertEquals(2, ausbau.stufe(id));
        assertEquals(Map.of(id, 5), ausbau.gebuehren(), "die Gebuehr bleibt");
        ausbau.setzeGebuehr(id, 7);
        assertEquals(2, ausbau.stufe(id), "Setzen laesst die Stufe stehen");
        assertEquals(Map.of(id, 7), ausbau.gebuehren());
    }

    @Test
    @DisplayName("Ohne Zeile: erster Ausbau wie bisher; ohne Gebuehr keine Zeile in gebuehren")
    void ersterAusbauOhneZeile() {
        long id = stadt(2);
        assertTrue(ausbau.erhoehe(id, 1));
        assertFalse(ausbau.erhoehe(id, 1));
        assertTrue(ausbau.erhoehe(id, 2));
        assertEquals(3, ausbau.stufe(id));
        assertTrue(ausbau.gebuehren().isEmpty());
        assertEquals(Map.of(id, 3), ausbau.alle());
    }
}
