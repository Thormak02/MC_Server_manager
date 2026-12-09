package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Bundesprojekt;
import de.freimarken.kern.Bundesprojektablage;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Bundesprojekte und Spenden gegen die echte Datenbank (_test-Schema). */
class MariaBundesprojekteTest {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-0000000000b2");
    private static final Instant T0 = Instant.parse("2026-12-07T00:05:00.123Z");

    private static Datenbank datenbank;
    private static MariaBundesprojekte ablage;

    @BeforeAll
    static void verbinden() throws SQLException {
        String url = System.getProperty("freimarken.db.url", "");
        Assumptions.assumeFalse(url.isBlank(),
                "Keine Zugangsdaten - data/freimarken/datenbank.properties fehlt.");
        datenbank = new Datenbank(url,
                System.getProperty("freimarken.db.benutzer"),
                System.getProperty("freimarken.db.passwort"));
        datenbank.migriere();
        ablage = new MariaBundesprojekte(datenbank);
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

    @Test
    @DisplayName("Ueber das Ziel weiter, erreicht gelingt genau einmal; Zeiten in UTC")
    void nachObenOffen() {
        long id = ablage.lege("turm", "Leuchtturm", "", 1_000L, T0);
        assertEquals(-1L, ablage.lege("turm", "Zweiter", "", 1_000L, T0), "Schluessel belegt");
        assertTrue(ablage.erhoehe(id, 600L));
        assertFalse(ablage.markiereErreicht(id, T0), "600 von 1000 ist nicht erreicht");
        assertTrue(ablage.erhoehe(id, 600L));
        assertTrue(ablage.markiereErreicht(id, T0));
        assertFalse(ablage.markiereErreicht(id, T0), "genau einmal");
        assertTrue(ablage.erhoehe(id, 500L), "erreicht nimmt weiter");
        Bundesprojekt p = ablage.projekt("turm").orElseThrow();
        assertEquals(1_700L, p.stand());
        assertEquals(Bundesprojekt.Zustand.ERREICHT, p.zustand());
        assertEquals(T0, p.erreicht());
        assertEquals(T0, p.eroeffnet());
        assertTrue(ablage.markiereGebaut(id, T0));
        assertFalse(ablage.erhoehe(id, 100L), "gebaut nimmt nichts");
        assertFalse(ablage.schliesse(id, T0), "gebaut ist nicht schliessbar");
    }

    @Test
    @DisplayName("Spenden summieren, Groesste zuerst; geschlossen zaehlt nicht, Meldung einmal")
    void spendenUndErstattung() {
        long id = ablage.lege("turm", "Leuchtturm", "", 1_000L, T0);
        ablage.bucheSpende(id, ANNA, 300L, T0);
        ablage.bucheSpende(id, BERT, 500L, T0.plusSeconds(1));
        ablage.bucheSpende(id, ANNA, 400L, T0.plusSeconds(2));
        assertEquals(700L, ablage.summe(id, ANNA));
        assertEquals(700L, ablage.summeGesamt(ANNA));
        assertEquals(List.of(new Bundesprojektablage.Spender(ANNA, 700L),
                new Bundesprojektablage.Spender(BERT, 500L)), ablage.spender(id, 5));
        assertEquals(2, ablage.spenderzahl(id));
        assertTrue(ablage.schliesse(id, T0));
        assertFalse(ablage.schliesse(id, T0), "nie zweimal");
        assertTrue(ablage.projekt("turm").orElseThrow().erstattet());
        assertEquals(0L, ablage.summeGesamt(ANNA), "erstattet zaehlt nicht fuer Titel");
        assertEquals(List.of(), ablage.offeneErstattungen(ANNA));
        ablage.merkeErstattung(id);
        assertEquals(List.of(new Bundesprojektablage.Erstattung(id, "Leuchtturm", 700L)),
                ablage.offeneErstattungen(ANNA));
        assertTrue(ablage.quittiere(id, ANNA));
        assertFalse(ablage.quittiere(id, ANNA), "nie zweimal gemeldet");
        assertEquals(List.of(), ablage.offeneErstattungen(ANNA));
        assertEquals(1, ablage.offeneErstattungen(BERT).size());
    }

    @Test
    @DisplayName("Beschreibung setzen - auch zweimal dieselbe; ein unbekanntes Projekt nicht")
    void beschreibung() {
        long id = ablage.lege("turm", "Leuchtturm", "", 1_000L, T0);
        assertTrue(ablage.beschreibe(id, "Am Hafen"));
        assertTrue(ablage.beschreibe(id, "Am Hafen"));
        assertFalse(ablage.beschreibe(id + 99L, "x"));
        assertEquals("Am Hafen", ablage.projekt("turm").orElseThrow().beschreibung());
    }
}
