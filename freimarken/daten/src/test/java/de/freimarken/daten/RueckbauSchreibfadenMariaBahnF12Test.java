package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Haus;
import de.freimarken.kern.Rueckbaueintrag;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Zwei Faeden gegen die echte Datenbank (_test) [09.12.2026, Bahn F12, last-0]: Der
 * Hauptfaden haelt auf der gemeinsamen Verbindung eine Transaktion und rollt sie zurueck,
 * waehrend der Schreibfaden eine Journalzeile merkt - die Zeile steht danach. Ohne
 * Zugangsdaten sichtbar uebersprungen (Muster {@link HausBahnBRueckbauMariaTest}).
 */
@DisplayName("Bahn F12: Journalzeile ueberlebt das rollback des Hauptfadens (MariaDB)")
class RueckbauSchreibfadenMariaBahnF12Test {

    private static final Haus.Punkt ORT = new Haus.Punkt(4, -60, 2);
    private static final Rueckbaueintrag ZEILE = new Rueckbaueintrag("anker", ORT,
            "minecraft:air", Instant.parse("2026-12-09T10:00:00Z"),
            UUID.fromString("00000000-0000-0000-0000-000000000029"));

    private static Datenbank datenbank;
    private static MariaRueckbau ablage;

    @BeforeAll
    static void verbinden() throws SQLException {
        String url = System.getProperty("freimarken.db.url", "");
        Assumptions.assumeFalse(url.isBlank(),
                "Keine Zugangsdaten - data/freimarken/datenbank.properties fehlt.");
        datenbank = new Datenbank(url,
                System.getProperty("freimarken.db.benutzer"),
                System.getProperty("freimarken.db.passwort"));
        datenbank.migriere();
        ablage = new MariaRueckbau(datenbank);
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
    @DisplayName("F12-6 - INSERT im Schreibfaden, waehrend der Hauptfaden zurueckrollt:"
            + " die Zeile steht danach")
    void zeileUeberlebtFremdesRollback() throws Exception {
        Connection gemeinsam = datenbank.verbindung();
        gemeinsam.setAutoCommit(false);
        ExecutorService faden = Executors.newSingleThreadExecutor();
        try {
            // Wie im Betrieb: ein eigener Faden, ausserhalb jedes Zuges.
            boolean gemerkt = faden.submit(() -> ablage.merke(ZEILE)).get(20, TimeUnit.SECONDS);
            assertTrue(gemerkt, "gemerkt");
            gemeinsam.rollback();
        } finally {
            gemeinsam.setAutoCommit(true);
            faden.shutdown();
            assertTrue(faden.awaitTermination(10, TimeUnit.SECONDS));
        }
        List<Rueckbaueintrag> danach = ablage.vonHaus("anker");
        assertEquals(1, danach.size(), "die Journalzeile steht noch: " + danach);
        assertEquals(ORT, danach.get(0).ort());
    }
}
