package de.freimarken.daten;

import de.freimarken.kern.GeschenkgrussVertrag;
import de.freimarken.kern.Geschenkgrussablage;
import java.sql.SQLException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;

/**
 * MariaGeschenkgruesse haelt den Vertrag [24.12.2026] - nur mit Datenbank (Merge
 * faehrt _test). Ohne Zugangsdaten uebersprungen; dann ist Schritt 128 nur am Quelltext
 * geprueft ({@code SchemaTest}).
 */
@DisplayName("Geschenknachrichten in MariaDB")
class MariaGeschenkgruesseTest extends GeschenkgrussVertrag {

    private static Datenbank datenbank;
    private static MariaGeschenkgruesse ablage;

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
        ablage = new MariaGeschenkgruesse(datenbank);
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
    protected Geschenkgrussablage ablage() {
        return ablage;
    }
}
