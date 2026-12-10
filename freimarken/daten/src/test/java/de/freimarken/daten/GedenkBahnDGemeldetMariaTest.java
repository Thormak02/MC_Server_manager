package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.GedenkBahnDGemeldetVertrag;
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
 * "Steht jetzt" nur einmal [09.12.2026, D22] gegen die echte Datenbank (_test-Schema):
 * derselbe Vertrag wie im Arbeitsspeicher - die Spalte {@code stifter_gemeldet} (Schritt 103)
 * im selben bedingten UPDATE wie {@code stifter_ungelesen}. Ohne Zugangsdaten sichtbar
 * uebersprungen.
 */
@DisplayName("Gedenken gemeldet in MariaDB")
class GedenkBahnDGemeldetMariaTest extends GedenkBahnDGemeldetVertrag {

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

    @Test
    @DisplayName("31na-102 - Altbestand = gemeldet: eine Zeile ohne die Spalte im INSERT traegt"
            + " stifter_gemeldet TRUE")
    void altbestandGemeldet() throws SQLException {
        long nr = ablage().beantrage(Gedenkwerte.STATUE, UUID.randomUUID(), "wilhelm", "", 10L,
                T0);
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(
                "SELECT stifter_gemeldet FROM gedenken WHERE id = ?")) {
            a.setLong(1, nr);
            try (ResultSet r = a.executeQuery()) {
                assertTrue(r.next());
                assertTrue(r.getBoolean(1));
            }
        }
    }
}
