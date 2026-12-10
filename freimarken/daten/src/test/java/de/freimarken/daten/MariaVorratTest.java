package de.freimarken.daten;

import de.freimarken.kern.VorratVertrag;
import de.freimarken.kern.Vorratsablage;
import java.sql.SQLException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;

/** MariaVorrat haelt den Vorratsvertrag [A28] - nur mit Datenbank (Merge faehrt _test). */
@DisplayName("Vorrat in MariaDB (Bahn A, A28)")
class MariaVorratTest extends VorratVertrag {

    private static Datenbank datenbank;
    private static MariaVorrat vorrat;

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
        vorrat = new MariaVorrat(datenbank);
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
    protected Vorratsablage ablage() {
        return vorrat;
    }
}
