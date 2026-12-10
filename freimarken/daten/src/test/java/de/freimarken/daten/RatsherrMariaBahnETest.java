package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Ratsherrablage.Ratsherrort;
import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Ratsherr je Stadt gegen die echte Datenbank (_test) [09.12.2026, E15]. */
@DisplayName("Ratsherren-Orte in MariaDB (Bahn E15)")
class RatsherrMariaBahnETest {

    private static Datenbank datenbank;
    private static MariaLager lager;
    private static MariaAusbau ausbau;
    private static MariaRatsherr ratsherr;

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
        ratsherr = new MariaRatsherr(datenbank);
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
                0L, "ratsherr-" + x).id();
    }

    @Test
    @DisplayName("31ua-29 - Ort ohne Zeile legt Stufe 1 an, der erste Ausbau hebt sie und der"
            + " Ort bleibt; Schalter; CASCADE nimmt die Zeile mit")
    void ortStufeSchalterCascade() {
        long id = stadt(1);
        long andere = stadt(2);
        assertTrue(ratsherr.alle().isEmpty(), "keine Zeile heisst Vorgabeort");
        ratsherr.setzeOrt(id, -1234, 63, 5);
        assertEquals(1, ausbau.stufe(id), "die Zeile steht auf Stufe 1");
        assertTrue(ausbau.erhoehe(id, 1), "der erste Ausbau hebt die Stufe-1-Zeile");
        assertEquals(2, ausbau.stufe(id));
        assertEquals(Map.of(id, new Ratsherrort(true, -1234, 63, 5, false)), ratsherr.alle(),
                "der Ort ueberlebt den Ausbau");
        ratsherr.setzeAus(andere, true);
        ratsherr.setzeAus(id, true);
        assertEquals(Map.of(id, new Ratsherrort(true, -1234, 63, 5, true),
                andere, new Ratsherrort(false, 0, 0, 0, true)), ratsherr.alle());
        ratsherr.setzeAus(andere, false);
        assertEquals(1, ausbau.stufe(andere));
        assertEquals(Map.of(id, new Ratsherrort(true, -1234, 63, 5, true)), ratsherr.alle(),
                "wieder an und ohne Ort: wie keine Zeile");
        assertTrue(lager.entfernen(id));
        assertTrue(ratsherr.alle().isEmpty(), "CASCADE nimmt die Zeile mit der Stadt");
    }
}
