package de.freimarken.daten;

import de.freimarken.kern.MitgliedseinstellungVertrag;
import de.freimarken.kern.Mitgliedseinstellungsablage;
import java.sql.SQLException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;

/**
 * Derselbe Einstellungsvertrag gegen die echte Datenbank [09.12.2026, C11] - darunter die
 * NULL-Zeit (setNull). Ohne Zugangsdaten sichtbar uebersprungen; laeuft im Merge.
 */
@DisplayName("Mitgliedseinstellung in MariaDB")
class MariaMitgliedseinstellungBahnCTest extends MitgliedseinstellungVertrag {

    private static Datenbank datenbank;
    private static MariaMitgliedseinstellungen ablage;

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
        ablage = new MariaMitgliedseinstellungen(datenbank);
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
    protected Mitgliedseinstellungsablage ablage() {
        return ablage;
    }
}
