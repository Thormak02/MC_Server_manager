package de.freimarken.daten;

import de.freimarken.kern.EheVertrag;
import de.freimarken.kern.Eheablage;
import java.sql.SQLException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;

/** MariaEhe haelt den Ehevertrag [B39] - nur mit Datenbank (Merge faehrt _test). */
@DisplayName("Ehen in MariaDB (Bahn B, B39)")
class MariaEheTest extends EheVertrag {

    private static Datenbank datenbank;
    private static MariaEhe ehen;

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
        ehen = new MariaEhe(datenbank);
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
    protected Eheablage ablage() {
        return ehen;
    }
}
