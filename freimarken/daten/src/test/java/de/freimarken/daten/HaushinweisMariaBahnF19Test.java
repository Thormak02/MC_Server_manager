package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;

import de.freimarken.kern.Haushinweis;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Das Vermerken "gelesen" direkt an der Ablage [09.12.2026, Bahn F19]: F16-2 ging ueber
 * Hausbuch.vermerkeHinweis, das vorher ueber die ungelesenen Hinweise filtert - die
 * Bedingung "gelesen = FALSE" in MariaHaushinweise war von dort aus unerreichbar. Hier ruft
 * die Probe vermerkeGelesen selbst. Ohne Zugangsdaten sichtbar uebersprungen; im Merge
 * laeuft sie gegen _test.
 *
 * <p>Unterscheidbar ist der Waechter nur, weil der Treiber (Connector/J 3.x, ohne
 * useAffectedRows) GEFUNDENE Zeilen meldet. F19-3 misst genau das; wird sie rot, haben
 * F19-1 und F19-2 ihre Trennschaerfe verloren.
 */
@DisplayName("Bahn F19: Haushinweis gelesen direkt an der Ablage")
class HaushinweisMariaBahnF19Test {

    private static final Instant T0 = Instant.parse("2026-12-09T18:30:00.250Z");
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-0000000f190a");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-0000000f190b");
    private static Datenbank datenbank;

    private MariaHaushinweise ablage;

    @BeforeAll
    static void verbinden() throws SQLException {
        String url = System.getProperty("freimarken.db.url", "");
        Assumptions.assumeFalse(url.isBlank(),
                "Keine Zugangsdaten - data/freimarken/datenbank.properties fehlt.");
        datenbank = new Datenbank(url,
                System.getProperty("freimarken.db.benutzer"),
                System.getProperty("freimarken.db.passwort"));
        datenbank.migriere();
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
        ablage = new MariaHaushinweise(datenbank);
    }

    /** Die Rohzeilen (haus/art/gelesen) eines Spielers, nach id. */
    private static List<String> rohzeilen(UUID spieler) throws SQLException {
        List<String> zeilen = new ArrayList<>();
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(
                "SELECT haus, art, gelesen FROM haus_hinweise WHERE spieler = ? ORDER BY id")) {
            a.setString(1, spieler.toString());
            try (ResultSet e = a.executeQuery()) {
                while (e.next()) {
                    zeilen.add(e.getString(1) + "/" + e.getString(2) + "/" + e.getBoolean(3));
                }
            }
        }
        return zeilen;
    }

    /** Die eine ungelesene Nummer eines Spielers - aus der Ablage, nicht ueber das Hausbuch. */
    private long einzigeNummer(UUID spieler) {
        List<Haushinweis> liste = ablage.ungelesen(spieler);
        assertEquals(1, liste.size(), liste.toString());
        return liste.get(0).id();
    }

    @Test
    @DisplayName("F19-1 - vermerkeGelesen an der Ablage: erst 1 und gelesen=true, dann 0;"
            + " dieselbe Nummer zweimal in einem Aufruf zaehlt einmal")
    void einmalVermerktAnDerAblage() throws SQLException {
        ablage.lege(ANNA, "anker", Haushinweis.Art.SPERRE, T0);
        long nummer = einzigeNummer(ANNA);
        assertEquals(List.of("anker/sperre/false"), rohzeilen(ANNA));
        assertEquals(1, ablage.vermerkeGelesen(ANNA, List.of(nummer)));
        assertEquals(List.of("anker/sperre/true"), rohzeilen(ANNA));
        assertEquals(List.of(), ablage.ungelesen(ANNA));
        assertEquals(0, ablage.vermerkeGelesen(ANNA, List.of(nummer)),
                "schon gelesen - das zweite Vermerken an der Ablage zaehlt nicht mehr");
        assertEquals(List.of("anker/sperre/true"), rohzeilen(ANNA));

        // Zweite Zeile: dieselbe Nummer doppelt in EINEM Aufruf (der zweite Durchlauf trifft
        // eine schon gelesene Zeile).
        ablage.lege(ANNA, "anker", Haushinweis.Art.ENDE, T0.plusSeconds(60));
        long zweite = einzigeNummer(ANNA);
        assertEquals(1, ablage.vermerkeGelesen(ANNA, List.of(zweite, zweite)));
        assertEquals(List.of("anker/sperre/true", "anker/ende/true"), rohzeilen(ANNA));
    }

    @Test
    @DisplayName("F19-2 - fremder Spieler mit Annas Nummer vermerkt nichts (Zeile noch"
            + " ungelesen); danach vermerkt Anna selbst")
    void fremderVermerktNichts() throws SQLException {
        ablage.lege(ANNA, "anker", Haushinweis.Art.RAEUMUNG, T0);
        ablage.lege(BERT, "kate", Haushinweis.Art.RAEUMUNG, T0);
        long annas = einzigeNummer(ANNA);
        // Solange die Zeile UNGELESEN ist, haelt nur "spieler = ?" - sonst verdeckte
        // "gelesen = FALSE" das Fehlen der Spielerbedingung.
        assertEquals(0, ablage.vermerkeGelesen(BERT, List.of(annas)),
                "Annas Nummer mit Bert in der Bedingung");
        assertEquals(List.of("anker/raeumung/false"), rohzeilen(ANNA));
        assertEquals(List.of("kate/raeumung/false"), rohzeilen(BERT));
        // Gegenrichtung: die Richtige vermerkt, Berts Zeile bleibt.
        assertEquals(1, ablage.vermerkeGelesen(ANNA, List.of(annas)));
        assertEquals(List.of("anker/raeumung/true"), rohzeilen(ANNA));
        assertEquals(List.of("kate/raeumung/false"), rohzeilen(BERT));
    }

    @Test
    @DisplayName("F19-3 - Kontrolle: der Treiber meldet gefundene Zeilen (ein UPDATE ohne"
            + " Waechter auf eine schon gelesene Zeile zaehlt 1)")
    void treiberMeldetGefundeneZeilen() throws SQLException {
        ablage.lege(ANNA, "anker", Haushinweis.Art.SPERRE, T0);
        long nummer = einzigeNummer(ANNA);
        assertEquals(1, ablage.vermerkeGelesen(ANNA, List.of(nummer)));
        int gezaehlt;
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(
                "UPDATE haus_hinweise SET gelesen = TRUE WHERE id = ?")) {
            a.setLong(1, nummer);
            gezaehlt = a.executeUpdate();
        }
        assertEquals(1, gezaehlt, "Grenze: der Treiber zaehlt geaenderte statt gefundene"
                + " Zeilen - der Waechter 'gelesen = FALSE' ist dann von aussen nicht"
                + " unterscheidbar, F19-1 haelt ihn nicht mehr");
        assertEquals(List.of("anker/sperre/true"), rohzeilen(ANNA));
    }
}
