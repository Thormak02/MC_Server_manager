package de.freimarken.daten;

import de.freimarken.kern.KiFrageVertrag;
import de.freimarken.kern.Kifrageablage;
import java.sql.SQLException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;

/**
 * MariaKiFragen haelt den Vertrag der Auskunft [R56 Bahn J56] - nur mit Datenbank (Merge
 * faehrt _test). Ohne Zugangsdaten uebersprungen; dann ist Schritt 127 nur am Quelltext
 * geprueft ({@code SchemaTest}).
 */
@DisplayName("Fragen an die Auskunft in MariaDB (Bahn J56)")
class MariaKiFragenTest extends KiFrageVertrag {

    private static Datenbank datenbank;
    private static MariaKiFragen ablage;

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
        ablage = new MariaKiFragen(datenbank);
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
    protected Kifrageablage ablage() {
        return ablage;
    }
}
