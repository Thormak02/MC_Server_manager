package de.freimarken.daten;

import de.freimarken.kern.Rueckbauablage;
import de.freimarken.kern.RueckbauVertrag;
import java.sql.SQLException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;

/**
 * Derselbe Rueckbauvertrag wie im Arbeitsspeicher - gegen die echte Datenbank (_test)
 * [09.12.2026, B8]. Ohne Zugangsdaten sichtbar uebersprungen (Muster
 * {@link MariaAbholfachTest}).
 */
@DisplayName("Rueckbau-Journal in MariaDB")
class HausBahnBRueckbauMariaTest extends RueckbauVertrag {

    private static Datenbank datenbank;
    private static MariaRueckbau ablage;

    @BeforeAll
    static void verbinden() throws SQLException {
        String url = System.getProperty("freimarken.db.url", "");
        Assumptions.assumeFalse(url.isBlank(),
                "Keine Zugangsdaten - data/freimarken/datenbank.properties fehlt.");
        datenbank = new Datenbank(url,
                System.getProperty("freimarken.db.benutzer"),
                System.getProperty("freimarken.db.passwort"));
        datenbank.migriere();
        ablage = new MariaRueckbau(datenbank);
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
    protected Rueckbauablage ablage() {
        return ablage;
    }
}
