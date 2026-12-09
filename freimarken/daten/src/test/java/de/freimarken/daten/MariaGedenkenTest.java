package de.freimarken.daten;

import de.freimarken.kern.GedenkVertrag;
import de.freimarken.kern.Gedenkablage;
import java.sql.SQLException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;

/**
 * Derselbe Gedenkvertrag wie im Arbeitsspeicher - gegen die echte Datenbank (_test-Schema)
 * [D11]. Ohne Zugangsdaten uebersprungen. Hier beweist sich, dass {@code AND platz IS NULL}
 * und {@code UNIQUE (art, platz)} eine zweite Freigabe abweisen.
 */
@DisplayName("Gedenken in MariaDB")
class MariaGedenkenTest extends GedenkVertrag {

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
    protected Gedenkablage ablage() {
        return new MariaGedenken(datenbank);
    }
}
