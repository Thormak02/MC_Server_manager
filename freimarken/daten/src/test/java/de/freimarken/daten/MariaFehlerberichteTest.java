package de.freimarken.daten;

import de.freimarken.kern.Fehlerablage;
import de.freimarken.kern.FehlerablageVertrag;
import java.sql.SQLException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;

/** MariaFehlerberichte haelt den Vertrag - nur mit Datenbank, sonst uebersprungen. */
@DisplayName("Fehlerberichte in MariaDB")
class MariaFehlerberichteTest extends FehlerablageVertrag {

    private static Datenbank datenbank;

    @BeforeAll
    static void verbinden() throws SQLException {
        String url = System.getProperty("freimarken.db.url", "");
        Assumptions.assumeFalse(url.isBlank(),
                "Keine Zugangsdaten - data/freimarken/datenbank.properties fehlt.");
        datenbank = new Datenbank(url, System.getProperty("freimarken.db.benutzer"),
                System.getProperty("freimarken.db.passwort"));
        datenbank.migriere();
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
    protected Fehlerablage ablage() {
        return new MariaFehlerberichte(datenbank);
    }
}
