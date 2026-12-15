package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Spielzeitablage;
import de.freimarken.kern.SpielzeitVertrag;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Spielzeitvertrag gegen die Fassung des Zwischenstand-Fadens [13.12.2026, H49] -
 * {@link MariaSpielzeit#nebenfaden}, die ueber die eigene Spielzeitverbindung schreibt.
 *
 * <p>Ohne Zugangsdaten uebersprungen, wie {@link MariaSpielzeitTest}; beim Merge laeuft sie
 * gegen das Schema {@code _test}. Der ganze Vertrag und nicht nur eine Stichprobe: Die
 * Fassung teilt den Schreibsatz mit der Hauptfassung, aber nicht die Verbindung - und
 * gerade "alles oder nichts" haengt an der Transaktion auf genau dieser Verbindung.
 */
@DisplayName("Bahn H49: Spielzeit in MariaDB ueber die Spielzeitverbindung")
class MariaSpielzeitNebenfadenBahnH49Test extends SpielzeitVertrag {

    private static final LocalDate HEUTE = LocalDate.of(2026, 12, 13);

    private static Datenbank datenbank;
    private static MariaSpielzeit spielzeit;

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
        spielzeit = MariaSpielzeit.nebenfaden(datenbank);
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
    protected Spielzeitablage ablage() {
        return spielzeit;
    }

    @Test
    @DisplayName("H49-M1 - nach dem Zug steht die Spielzeitverbindung wieder auf autoCommit,"
            + " und die gemeinsame wurde nicht verstellt")
    void autoCommitZurueck() throws SQLException {
        boolean gemeinsamVorher = datenbank.verbindung().getAutoCommit();
        UUID anna = UUID.randomUUID();
        spielzeit.schreibeFort(List.of(Spielzeitablage.Zuschlag.nurAnwesend(anna, HEUTE, 300L)));
        assertTrue(datenbank.spielzeitverbindung().getAutoCommit(),
                "sonst verwirft der naechste Zugriff sie");
        assertEquals(gemeinsamVorher, datenbank.verbindung().getAutoCommit());
        assertEquals(300L, new MariaSpielzeit(datenbank).lies(anna, HEUTE).sekundenHeute(),
                "festgeschrieben, also fuer die gemeinsame Verbindung sichtbar");
    }
}
