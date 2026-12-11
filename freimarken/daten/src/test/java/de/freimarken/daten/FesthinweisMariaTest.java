package de.freimarken.daten;

import de.freimarken.kern.Festablage;
import de.freimarken.kern.FesthinweisVertrag;
import java.sql.SQLException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;

/** Der Besitzerhinweis gegen die echte Datenbank (_test) [10.12.2026, Abschluss 34]. */
@DisplayName("Stadtfeste in MariaDB - Besitzerhinweis (Abschluss 34)")
class FesthinweisMariaTest extends FesthinweisVertrag {

    private static Datenbank datenbank;

    @BeforeAll
    static void verbinden() throws SQLException {
        String url = System.getProperty("freimarken.db.url", "");
        Assumptions.assumeFalse(url.isBlank(),
                "Keine Zugangsdaten - data/freimarken/datenbank.properties fehlt.");
        datenbank = new Datenbank(url,
                System.getProperty("freimarken.db.benutzer"),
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
    protected Festablage ablage() {
        return new MariaFeste(datenbank);
    }
}
