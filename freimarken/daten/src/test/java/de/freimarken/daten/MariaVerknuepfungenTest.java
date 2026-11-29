package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Verknuepfablage;
import de.freimarken.kern.Verknuepfcode;
import de.freimarken.kern.Verknuepfeintrag;
import de.freimarken.kern.VerknuepfVertrag;
import java.sql.SQLException;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Derselbe Vertrag der Verknuepfungscodes wie im Arbeitsspeicher - diesmal gegen die
 * echte Datenbank.
 *
 * <p>Ohne Zugangsdaten werden die Tests uebersprungen; sind sie da und die Datenbank
 * antwortet nicht, scheitern sie. Gleiche Linie wie bei {@link MariaAnmeldungenTest}.
 *
 * <p>Der geerbte Fall "ein Hash eines ANDEREN wird abgewiesen" ist hier der wichtigste:
 * Er ist der einzige, in dem das Ersetzen mitten in seiner Transaktion scheitert, und er
 * prueft damit das {@code rollback} gegen die echte Datenbank.
 */
@DisplayName("Verknuepfungscodes in MariaDB")
class MariaVerknuepfungenTest extends VerknuepfVertrag {

    private static Datenbank datenbank;
    private static MariaVerknuepfungen codes;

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
        codes = new MariaVerknuepfungen(datenbank);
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
    protected Verknuepfablage ablage() {
        return codes;
    }

    @Test
    @DisplayName("Zweimal ausgestellt: genau EINE Zeile, und sie traegt den Hash")
    void eineZeileMitHash() throws SQLException {
        UUID anna = UUID.randomUUID();

        codes.ersetze(new Verknuepfeintrag(ERSTER, anna, MITTAGS, ABLAUF));
        codes.ersetze(new Verknuepfeintrag(ZWEITER, anna, MITTAGS, ABLAUF));

        assertEquals(1, zeilen(anna), "ein Code je Spieler");
        String gespeichert = textAus("SELECT code_hash FROM verknuepfcodes WHERE spieler = ?",
                anna);
        assertEquals(ZWEITER, gespeichert);
        assertTrue(Verknuepfcode.istHash(gespeichert),
                "in der Spalte steht ein Hash und kein Klartext: " + gespeichert);
    }

    @Test
    @DisplayName("Nach dem Zusammenstoss gilt autoCommit wieder - der naechste Schreibzug haelt")
    void nachDemZusammenstossGehtEsWeiter() throws SQLException {
        // Das finally stellt autoCommit zurueck. Blieb es aus, landete der naechste
        // Schreibzug in einer Transaktion, die niemand bestaetigt - und verschwaende
        // beim Verwerfen der Verbindung stumm.
        UUID anna = UUID.randomUUID();
        UUID bert = UUID.randomUUID();
        codes.ersetze(new Verknuepfeintrag(ERSTER, anna, MITTAGS, ABLAUF));
        assertThrows(IllegalStateException.class,
                () -> codes.ersetze(new Verknuepfeintrag(ERSTER, bert, MITTAGS, ABLAUF)));

        // An DERSELBEN Verbindung gefragt, vor jedem weiteren Schreibzug und vor dem
        // Verwerfen: Eine frisch gebaute Verbindung steht ab Werk auf autoCommit und
        // saehe den Fehler nie.
        assertTrue(datenbank.verbindung().getAutoCommit(),
                "autoCommit muss zurueckstehen, auch wenn das Ersetzen geworfen hat");

        // Der naechste Schreibzug ist eine EINZELANWEISUNG ohne eigenes commit - ein
        // ersetze bestaetigte sich selbst und hielte das Verwerfen auch ohne den Riegel.
        assertEquals(1, codes.raeumeAb(ABLAUF), "Annas Code ist zu ABLAUF abgelaufen");
        datenbank.verwerfen();

        assertEquals(0, zeilen(anna), "das Raeumen hat das Verwerfen der Verbindung"
                + " ueberlebt - es war wirklich bestaetigt");
    }

    @Test
    @DisplayName("Beide Zeiten stehen OHNE Zonenversatz in der Spalte")
    void zeitenOhneZonenversatz() throws SQLException {
        // Die Seite liest gilt_bis ohne Java und vergleicht mit ihrer UTC-Uhr. Stuende
        // hier die Ortszeit, galte ein Code eine Stunde zu lang oder gar nicht.
        UUID anna = UUID.randomUUID();

        codes.ersetze(new Verknuepfeintrag(ERSTER, anna, MITTAGS, ABLAUF));

        assertEquals("2026-11-28 12:00:00.000", textAus(
                "SELECT CAST(ausgestellt_am AS CHAR) FROM verknuepfcodes WHERE spieler = ?",
                anna));
        assertEquals("2026-11-28 12:10:00.000", textAus(
                "SELECT CAST(gilt_bis AS CHAR) FROM verknuepfcodes WHERE spieler = ?",
                anna));
    }

    @Test
    @DisplayName("leereAlles raeumt die Codes mit weg")
    void leereAllesRaeumtMitWeg() throws SQLException {
        UUID anna = UUID.randomUUID();
        codes.ersetze(new Verknuepfeintrag(ERSTER, anna, MITTAGS, ABLAUF));

        datenbank.leereAlles();

        assertEquals(0, zeilen(anna));
    }

    /** Wie viele Zeilen dieser Spieler in der Tabelle hat - mit rohem SQL gezaehlt. */
    private static int zeilen(UUID spieler) throws SQLException {
        try (var anfrage = datenbank.verbindung().prepareStatement(
                "SELECT COUNT(*) FROM verknuepfcodes WHERE spieler = ?")) {
            anfrage.setString(1, spieler.toString());
            try (var ergebnis = anfrage.executeQuery()) {
                ergebnis.next();
                return ergebnis.getInt(1);
            }
        }
    }

    /** Ein Wert als TEXT, ohne jede Umrechnung. */
    private static String textAus(String sql, UUID spieler) throws SQLException {
        try (var anfrage = datenbank.verbindung().prepareStatement(sql)) {
            anfrage.setString(1, spieler.toString());
            try (var ergebnis = anfrage.executeQuery()) {
                ergebnis.next();
                return ergebnis.getString(1);
            }
        }
    }
}
