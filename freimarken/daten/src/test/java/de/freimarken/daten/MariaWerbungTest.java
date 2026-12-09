package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Werbebuch;
import de.freimarken.kern.Werbung;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Marktwerbung gegen die echte Datenbank (_test-Schema) [07.12.2026, C4]. */
class MariaWerbungTest {

    private static Datenbank datenbank;
    private static MariaWerbung ablage;
    /** Mit Nanosekunden - die Spalte haelt Millisekunden, das Ende muss trotzdem passen. */
    private static final Instant T0 = Instant.parse("2026-12-07T23:55:00.123456789Z");

    @BeforeAll
    static void verbinden() throws SQLException {
        String url = System.getProperty("freimarken.db.url", "");
        Assumptions.assumeFalse(url.isBlank(),
                "Keine Zugangsdaten - data/freimarken/datenbank.properties fehlt.");
        datenbank = new Datenbank(url,
                System.getProperty("freimarken.db.benutzer"),
                System.getProperty("freimarken.db.passwort"));
        datenbank.migriere();
        ablage = new MariaWerbung(datenbank);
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

    private static Werbung markt(UUID wer, Instant bis) {
        return new Werbung(0L, Werbebuch.MARKT, wer, "altfurt", -12, -60, 7, null, T0, bis,
                1_000L, null);
    }

    @Test
    @DisplayName("Anlegen und Lesen mit allen Spalten; nur laufende der Art, nach id")
    void anlegenUndLesen() {
        UUID anna = UUID.randomUUID();
        Werbung a = ablage.lege(markt(anna, T0.plus(Duration.ofDays(1))));
        Werbung b = ablage.lege(new Werbung(0L, Werbebuch.AUSHANG, anna, null, 0, 0, 0,
                "Gute Aexte am Tor", T0, T0.plus(Duration.ofDays(7)), 2_500L, null));
        ablage.lege(markt(anna, T0.minusSeconds(1)));
        assertTrue(a.id() > 0L && b.id() > a.id());
        assertEquals(List.of(a), ablage.laufende(Werbebuch.MARKT, T0));
        assertEquals(List.of(b), ablage.laufende(Werbebuch.AUSHANG, T0));
        assertEquals(List.of(), ablage.laufende(Werbebuch.MARKT,
                T0.plus(Duration.ofDays(1))), "bis ist das Ende, ausschliesslich");
    }

    @Test
    @DisplayName("Verlaengern bedingt auf das gelesene bis: der zweite mit altem Stand aendert nichts")
    void verlaengernBedingt() {
        UUID anna = UUID.randomUUID();
        ablage.lege(markt(anna, T0.plus(Duration.ofDays(1))));
        Werbung gelesen = ablage.laufende(Werbebuch.MARKT, T0).get(0);
        Instant neu = gelesen.bis().plus(Duration.ofDays(2));
        assertTrue(ablage.verlaengere(gelesen, neu, 3_000L));
        assertFalse(ablage.verlaengere(gelesen, neu.plusSeconds(5), 4_000L), "alter Stand");
        assertFalse(ablage.verlaengere(new Werbung(gelesen.id(), gelesen.art(),
                UUID.randomUUID(), gelesen.welt(), 0, 0, 0, null, T0, neu, 0L, null),
                neu.plusSeconds(5), 4_000L), "fremder Spieler");
        Werbung jetzt = ablage.laufende(Werbebuch.MARKT, T0).get(0);
        assertEquals(neu, jetzt.bis());
        assertEquals(3_000L, jetzt.bezahlt());
    }

    @Test
    @DisplayName("Entfernen nur einmal; entfernt laeuft nicht und verlaengert nicht")
    void entfernen() {
        UUID anna = UUID.randomUUID();
        UUID team = UUID.randomUUID();
        Werbung a = ablage.lege(markt(anna, T0.plus(Duration.ofDays(1))));
        assertFalse(ablage.entferne(a.id(), Werbebuch.AUSHANG, team), "falsche Art");
        assertEquals(1, ablage.laufende(Werbebuch.MARKT, T0).size(), "laeuft weiter");
        assertTrue(ablage.entferne(a.id(), Werbebuch.MARKT, team));
        assertFalse(ablage.entferne(a.id(), Werbebuch.MARKT, team), "schon entfernt");
        assertEquals(List.of(), ablage.laufende(Werbebuch.MARKT, T0));
        assertFalse(ablage.verlaengere(a, a.bis().plusSeconds(60), 2_000L));
    }

    @Test
    @DisplayName("Abraeumen loescht nur, was vor der Grenze endete")
    void raeumeAb() {
        UUID anna = UUID.randomUUID();
        ablage.lege(markt(anna, T0.minus(Duration.ofDays(31))));
        Werbung bleibt = ablage.lege(markt(anna, T0.plus(Duration.ofDays(1))));
        assertEquals(1, ablage.raeumeAb(T0.minus(Duration.ofDays(30))));
        assertEquals(0, ablage.raeumeAb(T0.minus(Duration.ofDays(30))));
        assertEquals(List.of(bleibt), ablage.laufende(Werbebuch.MARKT, T0));
    }
}
