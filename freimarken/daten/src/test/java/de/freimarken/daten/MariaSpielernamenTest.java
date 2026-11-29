package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;

import de.freimarken.kern.Namensablage;
import de.freimarken.kern.Namenseintrag;
import de.freimarken.kern.NamensVertrag;
import java.sql.SQLException;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Derselbe Namensvertrag wie im Arbeitsspeicher - diesmal gegen die echte Datenbank.
 *
 * <p>Ohne Zugangsdaten werden die Tests uebersprungen; sind sie da und die Datenbank
 * antwortet nicht, scheitern sie. Gleiche Linie wie bei {@link MariaAnmeldungenTest}.
 *
 * <p>Hier oben drauf steht, was nur die Datenbank beweisen kann: eine Zeile je
 * Spieler, der Zeitpunkt in UTC in der Spalte, und dass leereAlles die Tabelle mitnimmt.
 */
@DisplayName("Spielernamen in MariaDB")
class MariaSpielernamenTest extends NamensVertrag {

    private static Datenbank datenbank;
    private static MariaSpielernamen namen;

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
        namen = new MariaSpielernamen(datenbank);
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
    protected Namensablage ablage() {
        return namen;
    }

    @Test
    @DisplayName("Ein Namenswechsel schreibt DIESELBE Zeile fort")
    void namenswechselSchreibtDieselbeZeile() throws SQLException {
        UUID anna = UUID.randomUUID();

        namen.schreibe(new Namenseintrag(anna, "Anna", MITTAGS));
        namen.schreibe(new Namenseintrag(anna, "Annabell", SPAETER));

        // In der Tabelle nachgesehen: Mit einem Schluessel ueber (spieler, name)
        // staenden hier zwei Zeilen, und die Seite zeigte den Spieler zweimal.
        assertEquals(1, zeilen(anna), "es darf genau EINE Zeile geben");
        assertEquals("Annabell", namen.lies(anna).orElseThrow().name());
    }

    @Test
    @DisplayName("Der Zeitpunkt steht OHNE Zonenversatz in der Spalte")
    void zeitpunktOhneZonenversatz() throws SQLException {
        UUID anna = UUID.randomUUID();

        namen.schreibe(new Namenseintrag(anna, "Anna", MITTAGS));

        // Die Seite liest die Spalte ohne Java - steht dort die Ortszeit, stimmt
        // "zuletzt gesehen" um den Zonenversatz nicht.
        assertEquals("2026-11-28 12:00:00.000", alsText(anna),
                "in der Spalte muss die UTC-Zeit stehen und nicht die Ortszeit");
        assertEquals(MITTAGS, namen.lies(anna).orElseThrow().zuletzt());
    }

    @Test
    @DisplayName("Nachtragen: OHNE Zonenversatz, und ueber eine vorhandene Zeile bleibt es EINE")
    void nachtragenInDerSpalte() throws SQLException {
        // Die zweite Anweisung (INSERT IGNORE) bindet ihren Zeitpunkt selbst - sie
        // braucht den UTC-Kalender genauso wie das Schreiben beim Beitritt.
        UUID anna = UUID.randomUUID();
        UUID bert = UUID.randomUUID();
        namen.schreibe(new Namenseintrag(anna, "Anna", SPAETER));

        namen.schreibeWennNeu(new Namenseintrag(anna, "Alt", MITTAGS));
        namen.schreibeWennNeu(new Namenseintrag(bert, "Bert", MITTAGS));

        assertEquals(1, zeilen(anna), "das Nachtragen legt keine zweite Zeile an");
        assertEquals("2026-11-28 13:00:00.000", alsText(anna),
                "die vorhandene Zeile ist unberuehrt");
        assertEquals("2026-11-28 12:00:00.000", alsText(bert),
                "in der Spalte muss die UTC-Zeit stehen und nicht die Ortszeit");
    }

    @Test
    @DisplayName("leereAlles raeumt die Namen mit weg")
    void leereAllesRaeumtMitWeg() throws SQLException {
        UUID anna = UUID.randomUUID();
        namen.schreibe(new Namenseintrag(anna, "Anna", MITTAGS));

        datenbank.leereAlles();

        assertEquals(0, zeilen(anna));
    }

    /** Wie viele Zeilen dieser Spieler in der Tabelle hat - mit rohem SQL gezaehlt. */
    private static int zeilen(UUID spieler) throws SQLException {
        try (var anfrage = datenbank.verbindung().prepareStatement(
                "SELECT COUNT(*) FROM spielernamen WHERE spieler = ?")) {
            anfrage.setString(1, spieler.toString());
            try (var ergebnis = anfrage.executeQuery()) {
                ergebnis.next();
                return ergebnis.getInt(1);
            }
        }
    }

    /** Der Zeitpunkt, wie die Spalte ihn als TEXT traegt - ohne jede Umrechnung. */
    private static String alsText(UUID spieler) throws SQLException {
        try (var anfrage = datenbank.verbindung().prepareStatement(
                "SELECT CAST(zuletzt AS CHAR) FROM spielernamen WHERE spieler = ?")) {
            anfrage.setString(1, spieler.toString());
            try (var ergebnis = anfrage.executeQuery()) {
                ergebnis.next();
                return ergebnis.getString(1);
            }
        }
    }
}
