package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Bankfach;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Bankfaecher gegen die echte Datenbank (_test-Schema) [07.12.2026, C3]. */
class MariaBankfaecherTest {

    private static Datenbank datenbank;
    private static MariaBankfaecher ablage;
    private static final Instant T0 = Instant.parse("2026-12-07T23:55:00.123Z");
    private static final LocalDate BIS = LocalDate.of(2026, 12, 13);

    @BeforeAll
    static void verbinden() throws SQLException {
        String url = System.getProperty("freimarken.db.url", "");
        Assumptions.assumeFalse(url.isBlank(),
                "Keine Zugangsdaten - data/freimarken/datenbank.properties fehlt.");
        datenbank = new Datenbank(url,
                System.getProperty("freimarken.db.benutzer"),
                System.getProperty("freimarken.db.passwort"));
        datenbank.migriere();
        ablage = new MariaBankfaecher(datenbank);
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

    private static Bankfach neu(UUID wer, int nr) {
        return new Bankfach(0L, wer, nr, "klein", 27, 1_500L, BIS, 0, "", 0L, T0, null);
    }

    @Test
    @DisplayName("Anlegen, Nummer je Spieler eindeutig, Lesen mit allen Spalten")
    void anlegenUndLesen() {
        UUID anna = UUID.randomUUID();
        UUID bert = UUID.randomUUID();
        Bankfach a = ablage.lege(neu(anna, 1)).orElseThrow();
        assertTrue(a.id() > 0L);
        assertTrue(ablage.lege(neu(anna, 1)).isEmpty(), "Nummer 1 schon belegt");
        assertTrue(ablage.lege(neu(bert, 1)).isPresent(), "anderer Spieler");
        Bankfach gelesen = ablage.vonSpieler(anna).get(0);
        assertEquals(a, gelesen);
        assertEquals(T0, gelesen.gemietetAm());
        assertEquals(BIS, gelesen.bezahltBis());
        assertNull(gelesen.geraeumtAm());
        assertEquals(2, ablage.aktive().size());
    }

    @Test
    @DisplayName("Miete bedingt: der zweite Schreiber mit altem Stand aendert nichts")
    void mieteBedingt() {
        UUID anna = UUID.randomUUID();
        Bankfach a = ablage.lege(neu(anna, 1)).orElseThrow();
        assertTrue(ablage.setzeMiete(a, BIS.plusDays(7), 0));
        assertFalse(ablage.setzeMiete(a, BIS.plusDays(7), 0), "alter Stand");
        Bankfach b = ablage.vonSpieler(anna).get(0);
        assertEquals(BIS.plusDays(7), b.bezahltBis());
        assertTrue(ablage.setzeMiete(b, BIS.plusDays(14), 1));
        assertEquals(1, ablage.vonSpieler(anna).get(0).ausfaelle());
    }

    @Test
    @DisplayName("Raeumen, Loeschen und Vergessen: Version, Besitzer und Zustand in der Bedingung")
    void raeumenLoeschenVergessen() {
        UUID anna = UUID.randomUUID();
        UUID bert = UUID.randomUUID();
        Bankfach a = ablage.lege(new Bankfach(0L, anna, 1, "klein", 27, 1_500L, BIS, 3,
                "0:eA==:AAA", 0L, T0, null)).orElseThrow();
        Bankfach fremd = new Bankfach(a.id(), bert, 1, "klein", 27, 1_500L, BIS, 3, "", 0L,
                T0, null);
        assertFalse(ablage.raeume(fremd, T0), "fremder Besitzer");
        assertFalse(ablage.loesche(fremd));
        assertTrue(ablage.raeume(a, T0.plusSeconds(60)));
        assertFalse(ablage.raeume(a, T0.plusSeconds(60)), "genau einmal");
        Bankfach g = ablage.vonSpieler(anna).get(0);
        assertEquals("", g.inhalt());
        assertEquals(1L, g.version());
        assertEquals(T0.plusSeconds(60), g.geraeumtAm());
        assertTrue(ablage.aktive().isEmpty());
        assertFalse(ablage.loesche(g), "geraeumt wird nicht gekuendigt");
        assertFalse(ablage.vergiss(fremd));
        assertTrue(ablage.vergiss(g));
        assertTrue(ablage.vonSpieler(anna).isEmpty());
        Bankfach c = ablage.lege(neu(anna, 1)).orElseThrow();
        assertTrue(ablage.loesche(c));
        assertTrue(ablage.vonSpieler(anna).isEmpty());
    }

    @Test
    @DisplayName("Fensterinhalt bedingt auf Version, Besitzer und laufendes Fach [J5]")
    void inhaltBedingt() {
        UUID anna = UUID.randomUUID();
        UUID bert = UUID.randomUUID();
        Bankfach a = ablage.lege(neu(anna, 1)).orElseThrow();
        Bankfach neu = ablage.schreibeInhalt(a, "0:eA==:AAA").orElseThrow();
        assertEquals(a.version() + 1L, neu.version());
        assertEquals("0:eA==:AAA", ablage.vonSpieler(anna).get(0).inhalt());
        assertTrue(ablage.schreibeInhalt(a, "").isEmpty(), "alte Version");
        assertTrue(ablage.schreibeInhalt(new Bankfach(a.id(), bert, 1, "klein", 27, 1_500L,
                BIS, 0, "", neu.version(), T0, null), "").isEmpty(), "fremder Besitzer");
        assertTrue(ablage.raeume(neu, T0));
        Bankfach geraeumt = ablage.vonSpieler(anna).get(0);
        assertTrue(ablage.schreibeInhalt(geraeumt, "0:eA==:AAA").isEmpty(), "geraeumt");
        assertEquals("", ablage.vonSpieler(anna).get(0).inhalt());
    }

    @Test
    @DisplayName("Restschuld: mehren addiert, tilgen nur beim gelesenen Betrag [C3]")
    void restschuld() {
        UUID anna = UUID.randomUUID();
        assertEquals(0L, ablage.restschuld(anna));
        ablage.mehreRestschuld(anna, 4_500L);
        ablage.mehreRestschuld(anna, 1_500L);
        assertEquals(6_000L, ablage.restschuld(anna));
        assertFalse(ablage.tilgeRestschuld(anna, 4_500L), "veralteter Betrag");
        assertTrue(ablage.tilgeRestschuld(anna, 6_000L));
        assertFalse(ablage.tilgeRestschuld(anna, 6_000L), "genau einmal");
        assertEquals(0L, ablage.restschuld(anna));
    }
}
