package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * SchemaLauf gegen das TESTSCHEMA [35j-1]: leeres Schema, zweiter Lauf, fehlende Datei,
 * besetzte Sperre.
 */
@DisplayName("SchemaLauf (Datenbank)")
class SchemaLaufMariaTest {

    private static Datenbank datenbank;
    private static String url;
    private static String benutzer;
    private static String passwort;

    @TempDir
    Path ordner;

    @BeforeAll
    static void verbinden() throws SQLException {
        url = System.getProperty("freimarken.db.url", "");
        Assumptions.assumeFalse(url.isBlank(),
                "Keine Zugangsdaten - data/freimarken/datenbank.properties fehlt.");
        benutzer = System.getProperty("freimarken.db.benutzer", "");
        passwort = System.getProperty("freimarken.db.passwort", "");
        datenbank = new Datenbank(url, benutzer, passwort);
        // Dieselbe Sperre wie leereAlles: Hier werden TABELLEN geworfen.
        assertTrue(datenbank.schemaName().endsWith("_test"),
                "SchemaLaufMariaTest laeuft nur gegen ein Testschema");
    }

    @AfterAll
    static void trennen() throws SQLException {
        if (datenbank != null) {
            // Was auch geschah: Die naechste Probenklasse findet das volle Schema vor.
            datenbank.migriere();
            datenbank.close();
        }
    }

    private Path zugangsdatei(String urlWert) throws IOException {
        Properties angaben = new Properties();
        angaben.setProperty("url", urlWert);
        angaben.setProperty("benutzer", benutzer);
        angaben.setProperty("passwort", passwort);
        Path datei = ordner.resolve("datenbank.properties");
        try (var strom = Files.newOutputStream(datei)) {
            angaben.store(strom, null);
        }
        return datei;
    }

    private record Ergebnis(int code, String aus, String fehler) {
    }

    private static Ergebnis lauf(String... argumente) {
        var aus = new ByteArrayOutputStream();
        var fehler = new ByteArrayOutputStream();
        int code = SchemaLauf.lauf(argumente,
                new PrintStream(aus, true, StandardCharsets.UTF_8),
                new PrintStream(fehler, true, StandardCharsets.UTF_8));
        return new Ergebnis(code, aus.toString(StandardCharsets.UTF_8),
                fehler.toString(StandardCharsets.UTF_8));
    }

    private static void wirfAlleTabellen() throws SQLException {
        Connection c = datenbank.verbindung();
        List<String> namen = new ArrayList<>();
        try (Statement anweisung = c.createStatement();
             var ergebnis = anweisung.executeQuery("SELECT table_name FROM"
                     + " information_schema.tables WHERE table_schema = DATABASE()")) {
            while (ergebnis.next()) {
                namen.add(ergebnis.getString(1));
            }
        }
        try (Statement anweisung = c.createStatement()) {
            anweisung.execute("SET FOREIGN_KEY_CHECKS = 0");
            for (String name : namen) {
                anweisung.execute("DROP TABLE IF EXISTS `" + name.replace("`", "``") + "`");
            }
            anweisung.execute("SET FOREIGN_KEY_CHECKS = 1");
        }
        assertEquals(0, datenbank.schemaStand());
    }

    @Test
    @DisplayName("35j-1a: leeres Schema -> hoechster Stand; zweiter Lauf tut nichts")
    void leeresSchemaUndZweiterLauf() throws Exception {
        wirfAlleTabellen();
        Path datei = zugangsdatei(url);
        int hoechste = Datenbank.hoechsteFassung();

        Ergebnis erster = lauf("--properties", datei.toString());
        assertEquals(0, erster.code(), erster.fehler());
        assertEquals("Schema vorher 0, nachher " + hoechste, erster.aus().strip());
        assertEquals(hoechste, datenbank.schemaStand());

        Ergebnis zweiter = lauf("--properties", datei.toString());
        assertEquals(0, zweiter.code(), zweiter.fehler());
        assertEquals("Schema vorher " + hoechste + ", nachher " + hoechste,
                zweiter.aus().strip());
        // Keine Zugangsdaten in der Ausgabe.
        assertFalse(erster.aus().contains(url) || zweiter.aus().contains(url));
    }

    @Test
    @DisplayName("35j-1b: fehlende Datei, fehlende url, kein Argument -> Exit 2")
    void einstellungFehlt() throws Exception {
        assertEquals(2, lauf("--properties", ordner.resolve("fehlt.properties").toString())
                .code());
        assertEquals(2, lauf().code());
        Ergebnis ohneUrl = lauf("--properties", zugangsdatei("").toString());
        assertEquals(2, ohneUrl.code());
        assertTrue(ohneUrl.fehler().contains("url"), ohneUrl.fehler());
    }

    @Test
    @DisplayName("35j-1c: falsches Kennwort -> Exit 1, Meldung ohne Zugangsdaten")
    void fehlerOhneZugang() throws Exception {
        Properties angaben = new Properties();
        angaben.setProperty("url", url);
        angaben.setProperty("benutzer", benutzer);
        angaben.setProperty("passwort", "falsch-35j-kennwort");
        Path datei = ordner.resolve("falsch.properties");
        try (var strom = Files.newOutputStream(datei)) {
            angaben.store(strom, null);
        }
        Ergebnis e = lauf("--properties", datei.toString());
        assertEquals(1, e.code(), e.fehler());
        assertTrue(e.fehler().startsWith("SchemaLauf: "), e.fehler());
        assertFalse(e.fehler().contains("falsch-35j-kennwort"), e.fehler());
        assertFalse(e.fehler().contains(url), e.fehler());
        assertEquals(1, e.fehler().strip().lines().count(), e.fehler());
    }

    @Test
    @DisplayName("35j-1d: besetzte Schema-Sperre -> migriere wirft, statt ohne sie zu laufen")
    void besetzteSperre() throws Exception {
        try (Datenbank andere = new Datenbank(url, benutzer, passwort)) {
            try (var anweisung = andere.verbindung().prepareStatement(
                    "SELECT GET_LOCK(CONCAT(DATABASE(), '.', ?), 0)")) {
                anweisung.setString(1, Datenbank.SCHEMA_SPERRE);
                try (var ergebnis = anweisung.executeQuery()) {
                    assertTrue(ergebnis.next());
                    assertEquals(1, ergebnis.getInt(1));
                }
            }
            try (Datenbank wartend = new Datenbank(url, benutzer, passwort)) {
                wartend.setzeSperrversuche(1);
                SQLException wurf = assertThrows(SQLException.class, wartend::migriere);
                assertTrue(wurf.getMessage().contains("Schema-Sperre"), wurf.getMessage());
            }
        }
        // Freigegeben mit der Verbindung - und nach einem erfolgreichen Lauf auch so.
        datenbank.migriere();
        try (Statement anweisung = datenbank.verbindung().createStatement();
             var ergebnis = anweisung.executeQuery("SELECT IS_FREE_LOCK(CONCAT(DATABASE(),"
                     + " '.', '" + Datenbank.SCHEMA_SPERRE + "'))")) {
            assertTrue(ergebnis.next());
            assertEquals(1, ergebnis.getInt(1));
        }
    }
}
