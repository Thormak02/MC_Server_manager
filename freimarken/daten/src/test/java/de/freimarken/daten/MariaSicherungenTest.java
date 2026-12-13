package de.freimarken.daten;

import de.freimarken.kern.Sicherungsablage;
import de.freimarken.kern.SicherungsablageVertrag;
import java.sql.SQLException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;

@DisplayName("Hochwald-Sicherungen in MariaDB")
class MariaSicherungenTest extends SicherungsablageVertrag {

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
    protected Sicherungsablage ablage() {
        return new MariaSicherungen(datenbank);
    }
}
