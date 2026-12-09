package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Hausvertrag;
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

/** Die Hausmiete gegen die echte Datenbank (_test-Schema) [08.12.2026, D1]. */
class MariaHausmieteTest {

    private static Datenbank datenbank;
    private static MariaHausmiete ablage;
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
        ablage = new MariaHausmiete(datenbank);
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

    private static Hausvertrag neu(String haus, UUID wer) {
        return new Hausvertrag(haus, wer, 50_000L, 50_000L, BIS, 0, false, "", T0, 0L);
    }

    @Test
    @DisplayName("Anlegen, je Haus ein Vertrag, Lesen mit allen Spalten")
    void anlegenUndLesen() {
        UUID anna = UUID.randomUUID();
        UUID bert = UUID.randomUUID();
        assertTrue(ablage.lege(neu("anker", anna)));
        assertFalse(ablage.lege(neu("anker", bert)), "Haus schon vermietet");
        assertTrue(ablage.lege(neu("kate", anna)), "kein UNIQUE auf mieter");
        Hausvertrag gelesen = ablage.vonHaus("anker").orElseThrow();
        assertEquals(neu("anker", anna), gelesen);
        assertEquals(2, ablage.vonMieter(anna).size());
        assertEquals(2, ablage.alle().size());
    }

    @Test
    @DisplayName("Jede Aenderung ist bedingt auf die Version")
    void bedingt() {
        UUID anna = UUID.randomUUID();
        ablage.lege(neu("anker", anna));
        Hausvertrag v = ablage.vonHaus("anker").orElseThrow();
        assertTrue(ablage.setzeMiete(v, BIS.plusDays(7), 1));
        assertFalse(ablage.setzeMiete(v, BIS.plusDays(14), 2), "alte Version");
        Hausvertrag v2 = ablage.vonHaus("anker").orElseThrow();
        assertEquals(1, v2.ausfaelle());
        assertTrue(v2.gesperrt());
        assertFalse(ablage.kuendige(v));
        assertTrue(ablage.kuendige(v2));
        Hausvertrag v3 = ablage.vonHaus("anker").orElseThrow();
        assertTrue(v3.gekuendigt());
        assertFalse(ablage.loesche(v2));
        assertTrue(ablage.loesche(v3));
        assertTrue(ablage.vonHaus("anker").isEmpty());
    }

    @Test
    @DisplayName("Hausschuld: mehren, nur zum gelesenen Betrag tilgen")
    void hausschuld() {
        UUID anna = UUID.randomUUID();
        assertEquals(0L, ablage.hausschuld(anna));
        ablage.mehreHausschuld(anna, 300L, T0);
        ablage.mehreHausschuld(anna, 200L, T0);
        assertEquals(500L, ablage.hausschuld(anna));
        assertFalse(ablage.tilgeHausschuld(anna, 300L));
        assertTrue(ablage.tilgeHausschuld(anna, 500L));
        assertEquals(0L, ablage.hausschuld(anna));
    }

    @Test
    @DisplayName("Gaeste [B2]: nur beim selben Mieter, doppelt nein, sortiert, gehen mit dem Vertrag")
    void gaeste() {
        UUID anna = UUID.randomUUID();
        UUID bert = UUID.fromString("00000000-0000-0000-0000-0000000000b2");
        UUID carl = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
        assertFalse(ablage.fuegeGastHinzu(neu("anker", anna), bert), "kein Vertrag");
        ablage.lege(neu("anker", anna));
        assertFalse(ablage.fuegeGastHinzu(neu("anker", carl), bert), "anderer Mieter");
        assertTrue(ablage.fuegeGastHinzu(neu("anker", anna), bert));
        assertFalse(ablage.fuegeGastHinzu(neu("anker", anna), bert), "schon Gast");
        assertTrue(ablage.fuegeGastHinzu(neu("anker", anna), carl));
        assertEquals(java.util.List.of(carl, bert), ablage.gaeste("anker"));
        assertTrue(ablage.entferneGast("anker", carl));
        assertFalse(ablage.entferneGast("anker", carl));
        assertTrue(ablage.loesche(ablage.vonHaus("anker").orElseThrow()));
        assertEquals(java.util.List.of(), ablage.gaeste("anker"), "ON DELETE CASCADE");
    }
}
