package de.freimarken.daten;

import de.freimarken.kern.StadthinweisVertrag;
import de.freimarken.kern.Stadthinweisablage;
import java.sql.SQLException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;

@DisplayName("Stadthinweise in MariaDB")
class MariaStadthinweiseTest extends StadthinweisVertrag {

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

    @Override
    protected void leeren() {
        try {
            datenbank.leereAlles();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Das Probenschema liess sich nicht leeren",
                    fehler);
        }
    }

    @Override
    protected Stadthinweisablage ablage() {
        return new MariaStadthinweise(datenbank);
    }
}
