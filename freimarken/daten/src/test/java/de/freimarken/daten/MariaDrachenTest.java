package de.freimarken.daten;

import de.freimarken.kern.DrachenVertrag;
import de.freimarken.kern.Drachenablage;
import java.sql.SQLException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;

/** MariaDrachen haelt den Drachenvertrag [E40] - nur mit Datenbank (Merge faehrt _test). */
@DisplayName("Drachenflug-Freischaltung in MariaDB (Bahn E, E40)")
class MariaDrachenTest extends DrachenVertrag {

    private static Datenbank datenbank;
    private static MariaDrachen ablage;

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
        ablage = new MariaDrachen(datenbank);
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
    protected Drachenablage ablage() {
        return ablage;
    }
}
