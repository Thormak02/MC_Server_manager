package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.FreischaltVertrag;
import de.freimarken.kern.Freischaltablage;
import de.freimarken.kern.Freischaltbeleg;
import de.freimarken.kern.Gutscheincode;
import java.sql.SQLException;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Derselbe Vertrag der Freischaltungen wie im Arbeitsspeicher - diesmal gegen die echte
 * Datenbank.
 *
 * <p>Ohne Zugangsdaten werden die Tests uebersprungen; sind sie da und die Datenbank
 * antwortet nicht, scheitern sie. Gleiche Linie wie bei {@link MariaVerknuepfungenTest}.
 *
 * <p>Der geerbte Fall "ein Hash, der schon einem Gutschein gehoert" ist hier der
 * wichtigste: Er ist der einzige, in dem das Belegen mitten in seiner Transaktion
 * scheitert, und er prueft damit das {@code rollback} gegen die echte Datenbank.
 */
@DisplayName("Freischaltungen und Gutscheine in MariaDB")
class MariaFreischaltungenTest extends FreischaltVertrag {

    private static Datenbank datenbank;
    private static MariaFreischaltungen ablage;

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
        ablage = new MariaFreischaltungen(datenbank);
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
    protected Freischaltablage ablage() {
        return ablage;
    }

    @Test
    @DisplayName("Ein Goldbeleg: art 'gold', der Spieler, und code_hash ist NULL")
    void goldbelegRoh() throws SQLException {
        UUID anna = UUID.randomUUID();

        ablage.belege(Freischaltbeleg.gold(BESTELLUNG, anna, 55L, MITTAGS));

        // Roh gelesen, wie der Manager es tut - er liest diese Tabelle mit SELECT und
        // kennt die Java-Klassen nicht.
        assertEquals("gold", textAus("SELECT art FROM freischaltungen WHERE bestellung"
                + " = ?", BESTELLUNG));
        assertEquals(anna.toString(), textAus("SELECT spieler FROM freischaltungen"
                + " WHERE bestellung = ?", BESTELLUNG));
        assertNull(textAus("SELECT code_hash FROM freischaltungen WHERE bestellung = ?",
                BESTELLUNG));
        assertEquals("55", textAus("SELECT CAST(goldmark AS CHAR) FROM freischaltungen"
                + " WHERE bestellung = ?", BESTELLUNG));
        assertEquals(0, zeilen("SELECT COUNT(*) FROM gutscheine"),
                "Gold legt keinen Gutschein an");
    }

    @Test
    @DisplayName("Ein Gutschein: in BEIDEN Tabellen derselbe Hash, und kein Klartext")
    void gutscheinRoh() throws SQLException {
        ablage.belege(Freischaltbeleg.gutschein(BESTELLUNG, ERSTER, 25L, MITTAGS));

        String imBeleg = textAus("SELECT code_hash FROM freischaltungen WHERE"
                + " bestellung = ?", BESTELLUNG);
        String imGutschein = textAus("SELECT code_hash FROM gutscheine WHERE"
                + " bestellung = ?", BESTELLUNG);
        assertEquals(ERSTER, imBeleg);
        assertEquals(ERSTER, imGutschein);
        assertTrue(Gutscheincode.istHash(imGutschein), imGutschein);
        assertNull(textAus("SELECT spieler FROM freischaltungen WHERE bestellung = ?",
                BESTELLUNG), "ein Gutschein hat noch keinen Empfaenger");
        assertNull(textAus("SELECT eingeloest_am FROM gutscheine WHERE bestellung = ?",
                BESTELLUNG), "offen heisst NULL - darauf fragt der atomare Griff");
    }

    @Test
    @DisplayName("Alle Zeiten stehen OHNE Zonenversatz in der Spalte")
    void zeitenOhneZonenversatz() throws SQLException {
        // Der Manager liest am ohne Java und vergleicht mit seiner UTC-Uhr.
        ablage.belege(Freischaltbeleg.gutschein(BESTELLUNG, ERSTER, 25L, MITTAGS));
        ablage.beanspruche(ERSTER, UUID.randomUUID(), SPAETER);

        assertEquals("2026-11-29 12:00:00.000", textAus("SELECT CAST(am AS CHAR) FROM"
                + " freischaltungen WHERE bestellung = ?", BESTELLUNG));
        assertEquals("2026-11-29 12:00:00.000", textAus("SELECT CAST(angelegt_am AS"
                + " CHAR) FROM gutscheine WHERE bestellung = ?", BESTELLUNG));
        assertEquals("2026-11-29 13:00:00.000", textAus("SELECT CAST(eingeloest_am AS"
                + " CHAR) FROM gutscheine WHERE bestellung = ?", BESTELLUNG));
    }

    @Test
    @DisplayName("Nach dem Zusammenstoss gilt autoCommit wieder - der naechste Schreibzug haelt")
    void nachDemZusammenstossGehtEsWeiter() throws SQLException {
        // Das finally stellt autoCommit zurueck. Blieb es aus, landete der naechste
        // Schreibzug in einer Transaktion, die niemand bestaetigt - und verschwaende
        // beim Verwerfen der Verbindung stumm.
        ablage.belege(Freischaltbeleg.gutschein(BESTELLUNG, ERSTER, 25L, MITTAGS));
        assertThrows(IllegalStateException.class, () -> ablage.belege(
                Freischaltbeleg.gutschein(ANDERE, ERSTER, 55L, MITTAGS)));

        assertTrue(datenbank.verbindung().getAutoCommit(),
                "autoCommit muss zurueckstehen, auch wenn das Belegen geworfen hat");

        // Der naechste Schreibzug ist eine EINZELANWEISUNG ohne eigenes commit.
        assertTrue(ablage.beanspruche(ERSTER, UUID.randomUUID(), SPAETER));
        datenbank.verwerfen();

        assertEquals(1, zeilen("SELECT COUNT(*) FROM gutscheine WHERE eingeloest_am IS"
                + " NOT NULL"), "das Einloesen hat das Verwerfen der Verbindung"
                + " ueberlebt - es war wirklich bestaetigt");
    }

    @Test
    @DisplayName("leereAlles raeumt Belege und Gutscheine mit weg")
    void leereAllesRaeumtMitWeg() throws SQLException {
        ablage.belege(Freischaltbeleg.gutschein(BESTELLUNG, ERSTER, 25L, MITTAGS));
        ablage.belege(Freischaltbeleg.gold(ANDERE, UUID.randomUUID(), 55L, MITTAGS));

        datenbank.leereAlles();

        assertEquals(0, zeilen("SELECT COUNT(*) FROM freischaltungen"));
        assertEquals(0, zeilen("SELECT COUNT(*) FROM gutscheine"));
    }

    /** Eine Zahl, mit rohem SQL gezaehlt. */
    private static int zeilen(String sql) throws SQLException {
        try (var anfrage = datenbank.verbindung().prepareStatement(sql);
             var ergebnis = anfrage.executeQuery()) {
            ergebnis.next();
            return ergebnis.getInt(1);
        }
    }

    /** Ein Wert als TEXT, ohne jede Umrechnung. */
    private static String textAus(String sql, String bestellung) throws SQLException {
        try (var anfrage = datenbank.verbindung().prepareStatement(sql)) {
            anfrage.setString(1, bestellung);
            try (var ergebnis = anfrage.executeQuery()) {
                ergebnis.next();
                return ergebnis.getString(1);
            }
        }
    }
}
