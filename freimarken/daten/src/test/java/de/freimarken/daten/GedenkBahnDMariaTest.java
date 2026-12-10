package de.freimarken.daten;

import de.freimarken.kern.GedenkBahnDGrundVertrag;
import de.freimarken.kern.Gedenkablage;
import java.sql.SQLException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;

/**
 * Der gespeicherte Ablehnungsgrund [09.12.2026, D16] gegen die echte Datenbank (_test-Schema):
 * derselbe Vertrag wie im Arbeitsspeicher - die Spalte {@code grund}, LEFT(?, 256) im
 * bedingten UPDATE. Ohne Zugangsdaten sichtbar uebersprungen.
 */
@DisplayName("Gedenken-Grund in MariaDB")
class GedenkBahnDMariaTest extends GedenkBahnDGrundVertrag {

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
