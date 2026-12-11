package de.freimarken.daten;

import de.freimarken.kern.BuendnisVertrag;
import de.freimarken.kern.Buendnisablage;
import java.sql.SQLException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;

/** Der Buendnisvertrag gegen MariaDB [A39] - nur mit Zugangsdaten, sonst uebersprungen. */
@DisplayName("Buendnisse in MariaDB (Bahn A, A39)")
class MariaBuendnisseTest extends BuendnisVertrag {

    private static Datenbank datenbank;
    private static MariaBuendnisse ablage;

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
        ablage = new MariaBuendnisse(datenbank);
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
    protected Buendnisablage ablage() {
        return ablage;
    }
}
