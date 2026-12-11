package de.freimarken.daten;

import de.freimarken.kern.FertigkeitsVertrag;
import de.freimarken.kern.Fertigkeitsablage;
import java.sql.SQLException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;

/** MariaFertigkeiten haelt den Fertigkeitsvertrag [C39] - nur mit Datenbank (Merge faehrt _test). */
@DisplayName("Fertigkeiten in MariaDB (Bahn C, C39)")
class MariaFertigkeitenTest extends FertigkeitsVertrag {

    private static Datenbank datenbank;
    private static MariaFertigkeiten ablage;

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
        ablage = new MariaFertigkeiten(datenbank);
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
    protected Fertigkeitsablage ablage() {
        return ablage;
    }
}
