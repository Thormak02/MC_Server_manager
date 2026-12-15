package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Schemaschritt 126 (bis Merge 48: 124) [U44, Bahnnummer 126]: der Weltname der Grundstuecksstadt zieht in jeder Spalte um.
 *
 * <p>UMZUG-ALT-DATEI: Diese Probe nennt den alten Namen als QUELLE - die mechanische
 * Umbenennung laesst die ganze Datei aus, sonst stuende hier neu gegen neu und die Probe
 * waere mit und ohne Schritt gruen.
 *
 * <p>Ausgefuehrt wird der ECHTE Schritttext aus {@link Datenbank#SCHRITTE}, gefunden am
 * Inhalt und nicht an der Nummer (der Merge verschiebt ihn).
 */
@DisplayName("44u Weltumzug im Schema (Datenbank)")
class WeltumzugMariaBahnUTest {

    private static final String ALT_LANG = "freimarken:marktstadt";
    private static final String NEU_LANG = "freimarken:markstadt";
    private static final String ALT_KURZ = "marktstadt";
    private static final String NEU_KURZ = "markstadt";
    private static final String BESITZER = "00000000-0000-0000-0000-0000000000a1";
    private static final String GAST = "00000000-0000-0000-0000-0000000000b2";

    private static Datenbank datenbank;

    @BeforeAll
    static void verbinden() throws SQLException {
        Assumptions.assumeFalse(System.getProperty("freimarken.db.url", "").isBlank(),
                "Keine Zugangsdaten - data/freimarken/datenbank.properties fehlt.");
        datenbank = new Datenbank(System.getProperty("freimarken.db.url"),
                System.getProperty("freimarken.db.benutzer"),
                System.getProperty("freimarken.db.passwort"));
        datenbank.migriere();
    }

    @AfterAll
    static void trennen() throws SQLException {
        if (datenbank != null) {
            datenbank.leereAlles();
            datenbank.close();
        }
    }

    @BeforeEach
    void leeren() throws SQLException {
        datenbank.leereAlles();
    }

    private static String schritt() {
        return Datenbank.SCHRITTE.stream()
                .filter(s -> s.contains("UPDATE kistenshop_freigabe SET welt"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("kein Schemaschritt zieht die Welt um"));
    }

    private static void fuehreAus(String sql) throws SQLException {
        try (Statement anweisung = datenbank.verbindung().createStatement()) {
            anweisung.execute(sql);
        }
    }

    private static String einWert(String sql) throws SQLException {
        try (Statement anweisung = datenbank.verbindung().createStatement();
             ResultSet zeilen = anweisung.executeQuery(sql)) {
            return zeilen.next() ? zeilen.getString(1) : null;
        }
    }

    private static int zahl(String sql) throws SQLException {
        return Integer.parseInt(einWert(sql));
    }

    private static void shop(String welt, int x) throws SQLException {
        fuehreAus("INSERT INTO kistenshop (welt, schild_x, schild_y, schild_z, kiste_x, kiste_y,"
                + " kiste_z, besitzer, menge, kaufpreis, verkaufpreis, warenname, ware) VALUES ('"
                + welt + "', " + x + ", 64, 5, " + x + ", 63, 5, '" + BESITZER
                + "', 1, 10, 0, 'Stein', '')");
        fuehreAus("INSERT INTO kistenshop_freigabe (welt, schild_x, schild_y, schild_z, spieler)"
                + " VALUES ('" + welt + "', " + x + ", 64, 5, '" + GAST + "')");
    }

    private static void meldung(String welt) throws SQLException {
        fuehreAus("INSERT INTO meldungen (melder, betroffener, grund, welt, x, y, z, gemeldet_am,"
                + " stand, vermerk, gelesen) VALUES ('" + BESITZER + "', '" + GAST + "', 'g', '"
                + welt + "', 1, 2, 3, UTC_TIMESTAMP(3), 'offen', '', 0)");
    }

    @Test
    @DisplayName("44u-1 Shop MIT Freigabe zieht um - Fremdschluessel ohne ON UPDATE haelt"
            + " ihn nicht auf, beide Formen, zweiter Lauf aendert nichts")
    void shopMitFreigabeZiehtUm() throws SQLException {
        shop(ALT_LANG, 1);
        shop(ALT_KURZ, 2);
        // Gegenbeispiele: aehnliche Namen bleiben (kein LIKE), fremde Welt bleibt.
        shop("freimarken:nebenmarktstadt", 3);
        shop("freimarken:altfurt", 4);
        meldung(ALT_LANG);
        meldung(ALT_KURZ);
        meldung("freimarken:marktstadt2");

        fuehreAus(schritt());

        assertEquals(1, zahl("SELECT COUNT(*) FROM kistenshop WHERE welt = '" + NEU_LANG + "'"));
        assertEquals(1, zahl("SELECT COUNT(*) FROM kistenshop WHERE welt = '" + NEU_KURZ + "'"));
        assertEquals(1, zahl("SELECT COUNT(*) FROM kistenshop_freigabe WHERE welt = '"
                + NEU_LANG + "' AND schild_x = 1"));
        assertEquals(1, zahl("SELECT COUNT(*) FROM kistenshop_freigabe WHERE welt = '"
                + NEU_KURZ + "' AND schild_x = 2"));
        assertEquals(0, zahl("SELECT COUNT(*) FROM kistenshop WHERE welt IN ('" + ALT_LANG
                + "', '" + ALT_KURZ + "')"));
        assertEquals(0, zahl("SELECT COUNT(*) FROM kistenshop_freigabe WHERE welt IN ('"
                + ALT_LANG + "', '" + ALT_KURZ + "')"));
        assertEquals(1, zahl("SELECT COUNT(*) FROM kistenshop WHERE welt ="
                + " 'freimarken:nebenmarktstadt'"));
        assertEquals(1, zahl("SELECT COUNT(*) FROM kistenshop WHERE welt = 'freimarken:altfurt'"));
        assertEquals(1, zahl("SELECT COUNT(*) FROM meldungen WHERE welt = '" + NEU_LANG + "'"));
        assertEquals(1, zahl("SELECT COUNT(*) FROM meldungen WHERE welt = '" + NEU_KURZ + "'"));
        assertEquals(1, zahl("SELECT COUNT(*) FROM meldungen WHERE welt ="
                + " 'freimarken:marktstadt2'"));
        assertEquals("1", einWert("SELECT @@SESSION.foreign_key_checks"),
                "die Pruefung der Fremdschluessel muss danach wieder an sein");
        // Der Fremdschluessel haengt danach am NEUEN Namen: Abbau nimmt die Freigabe mit.
        fuehreAus("DELETE FROM kistenshop WHERE welt = '" + NEU_LANG + "'");
        assertEquals(0, zahl("SELECT COUNT(*) FROM kistenshop_freigabe WHERE welt = '"
                + NEU_LANG + "'"));

        fuehreAus(schritt());
        assertEquals(1, zahl("SELECT COUNT(*) FROM kistenshop WHERE welt = '" + NEU_KURZ + "'"));
        assertEquals(1, zahl("SELECT COUNT(*) FROM meldungen WHERE welt = '" + NEU_LANG + "'"));
    }

    @Test
    @DisplayName("44u-2 Beide Namen an derselben Stelle: lauter Abbruch, und die Pruefung"
            + " der Fremdschluessel ist danach trotzdem wieder an")
    void konfliktBrichtLautAbUndSchaltetPruefungWiederAn() throws SQLException {
        shop(ALT_LANG, 7);
        shop(NEU_LANG, 7);
        Connection verbindung = datenbank.verbindung();
        assertThrows(SQLException.class, () -> {
            try (Statement anweisung = verbindung.createStatement()) {
                anweisung.execute(schritt());
            }
        });
        assertEquals("1", einWert("SELECT @@SESSION.foreign_key_checks"),
                "nach dem Abbruch muss die Pruefung der Fremdschluessel wieder an sein -"
                        + " die Verbindung ist geteilt");
        assertEquals(1, zahl("SELECT COUNT(*) FROM kistenshop WHERE welt = '" + ALT_LANG + "'"));
    }
}
