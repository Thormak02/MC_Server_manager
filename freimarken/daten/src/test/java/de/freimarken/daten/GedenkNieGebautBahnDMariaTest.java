package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.GedenkNieGebautBahnDVertrag;
import de.freimarken.kern.Gedenkablage;
import de.freimarken.kern.Gedenkwerte;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Merker "nie gebaut" [10.12.2026, D27] gegen die echte Datenbank (_test-Schema):
 * derselbe Vertrag wie im Arbeitsspeicher - die Spalte {@code nie_gebaut} (Schritt 104) im
 * selben bedingten UPDATE wie steht. Ohne Zugangsdaten sichtbar uebersprungen.
 */
@DisplayName("Gedenken nie gebaut in MariaDB")
class GedenkNieGebautBahnDMariaTest extends GedenkNieGebautBahnDVertrag {

    private static Datenbank datenbank;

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
    }

    @Override
    protected Gedenkablage ablage() {
        return new MariaGedenken(datenbank);
    }

    private boolean spalte(long nr) throws SQLException {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(
                "SELECT nie_gebaut FROM gedenken WHERE id = ?")) {
            a.setLong(1, nr);
            try (ResultSet r = a.executeQuery()) {
                assertTrue(r.next());
                return r.getBoolean(1);
            }
        }
    }

    @Test
    @DisplayName("31na-132 - Altbestand = gebaut: eine Zeile ohne die Spalte im INSERT traegt"
            + " nie_gebaut FALSE; die Freigabe setzt die SPALTE, gebaut loescht sie")
    void altbestandUndSpalte() throws SQLException {
        Gedenkablage a = ablage();
        long nr = a.beantrage(Gedenkwerte.STATUE, UUID.randomUUID(), "wilhelm", "", 10L, T0);
        assertFalse(spalte(nr));
        try (PreparedStatement alt = datenbank.verbindung().prepareStatement(
                "UPDATE gedenken SET zustand = ?, platz = ? WHERE id = ?")) {
            alt.setString(1, Gedenkablage.STEHT);
            alt.setString(2, "s9");
            alt.setLong(3, nr);
            assertTrue(alt.executeUpdate() == 1);
        }
        assertFalse(a.nieGebaut(nr), "eine alte stehende Statue gilt als gebaut");
        long neu = a.beantrage(Gedenkwerte.STATUE, UUID.randomUUID(), "wilhelm", "", 10L, T0);
        assertTrue(a.setzePlatz(neu, "s1", null, T0));
        assertTrue(spalte(neu), "im selben UPDATE wie steht");
        assertTrue(a.gebaut(neu));
        assertFalse(spalte(neu));
    }
}
