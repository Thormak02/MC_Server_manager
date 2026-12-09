package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;

import de.freimarken.kern.MitgliedsVertrag;
import de.freimarken.kern.Mitgliedsablage;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Derselbe Vertrag der Mitgliedsrechte gegen die echte Datenbank [08.12.2026, Teil 8 M1].
 * Ohne Zugangsdaten uebersprungen (wie {@link MariaFreischaltungenTest}).
 */
@DisplayName("Mitgliedsrechte in MariaDB")
class MariaMitgliederTest extends MitgliedsVertrag {

    private static Datenbank datenbank;
    private static MariaMitglieder ablage;

    @BeforeAll
    static void verbinden() throws SQLException {
        String url = System.getProperty("freimarken.db.url", "");
        Assumptions.assumeFalse(url.isBlank(),
                "Keine Zugangsdaten - data/freimarken/datenbank.properties fehlt. "
                        + "Erst skripte/mariadb_einrichten.bat ausfuehren.");
        datenbank = new Datenbank(url,
                System.getProperty("freimarken.db.benutzer"),
                System.getProperty("freimarken.db.passwort"));
        datenbank.migriere();
        ablage = new MariaMitglieder(datenbank);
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

    @Override
    protected Mitgliedsablage ablage() {
        return ablage;
    }

    @Test
    @DisplayName("Beleg und Recht in einem Zug; die Wiederholung schreibt keine Zeile")
    void belegUndRechtRoh() throws SQLException {
        ablage.setze(beleg("FM-AAAA2222", ANNA, IN_30_TAGEN));
        ablage.setze(beleg("FM-AAAA2222", ANNA, IN_30_TAGEN));
        // Roh gelesen, wie der Manager es tut.
        assertEquals(1L, zahl("SELECT COUNT(*) FROM mitgliedsbelege WHERE beleg ="
                + " 'FM-AAAA2222' AND knoten = '" + STIFTER + "' AND spieler = '" + ANNA
                + "'"));
        assertEquals(1L, zahl("SELECT COUNT(*) FROM mitgliedsrechte WHERE spieler = '"
                + ANNA + "' AND beleg = 'FM-AAAA2222'"));
    }

    private static long zahl(String sql) throws SQLException {
        try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(sql);
             ResultSet ergebnis = anfrage.executeQuery()) {
            ergebnis.next();
            return ergebnis.getLong(1);
        }
    }
}
