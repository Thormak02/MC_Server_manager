package de.freimarken.daten;

import de.freimarken.kern.DrosselVertrag;
import de.freimarken.kern.Drosselablage;
import java.sql.SQLException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;

/** MariaDrossel haelt den Drosselvertrag [A37] - nur mit Datenbank (Merge faehrt _test). */
@DisplayName("Drosselzeiten in MariaDB (Bahn A, A37)")
class MariaDrosselTest extends DrosselVertrag {

    private static Datenbank datenbank;
    private static MariaDrossel drossel;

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
        drossel = new MariaDrossel(datenbank);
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
    protected Drosselablage ablage() {
        return drossel;
    }
}
