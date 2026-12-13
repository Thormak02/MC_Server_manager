package de.freimarken.daten;

import de.freimarken.kern.AuktionVertrag;
import de.freimarken.kern.Auktionsablage;
import java.sql.SQLException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;

/** MariaAuktionen haelt den Auktionsvertrag [H44] - nur mit Datenbank (Merge faehrt _test). */
@DisplayName("Auktionen in MariaDB (Bahn H44)")
class MariaAuktionenTest extends AuktionVertrag {

    private static Datenbank datenbank;
    private static MariaAuktionen ablage;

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
        ablage = new MariaAuktionen(datenbank);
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
    protected Auktionsablage ablage() {
        return ablage;
    }
}
