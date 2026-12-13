package de.freimarken.daten;

import de.freimarken.kern.ShopmeldungVertrag;
import de.freimarken.kern.Shopmeldeablage;
import java.sql.SQLException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;

/**
 * Derselbe Shopmeldungsvertrag gegen die echte Datenbank [13.12.2026, K44 Nacharbeit] -
 * Aufzaehlen und Abziehen. Ohne Zugangsdaten sichtbar uebersprungen; laeuft im Merge.
 */
@DisplayName("Shopmeldung in MariaDB")
class MariaShopmeldungK44Test extends ShopmeldungVertrag {

    private static Datenbank datenbank;
    private static MariaShopmeldungen ablage;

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
        ablage = new MariaShopmeldungen(datenbank);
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
    protected Shopmeldeablage ablage() {
        return ablage;
    }
}
