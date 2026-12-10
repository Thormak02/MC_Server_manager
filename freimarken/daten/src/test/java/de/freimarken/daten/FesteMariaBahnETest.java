package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Festablage;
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

/** Die Stadtfeste gegen die echte Datenbank (_test) [09.12.2026, E17]. */
@DisplayName("Stadtfeste in MariaDB (Bahn E17)")
class FesteMariaBahnETest {

    private static Datenbank datenbank;
    private static MariaFeste feste;

    @BeforeAll
    static void verbinden() throws SQLException {
        String url = System.getProperty("freimarken.db.url", "");
        Assumptions.assumeFalse(url.isBlank(),
                "Keine Zugangsdaten - data/freimarken/datenbank.properties fehlt.");
        datenbank = new Datenbank(url,
                System.getProperty("freimarken.db.benutzer"),
                System.getProperty("freimarken.db.passwort"));
        datenbank.migriere();
        feste = new MariaFeste(datenbank);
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
    @DisplayName("31ua-38 - anlegen/lesen mit Zeiten in UTC; Fenster ohne abgesagte; offene"
            + " nach Beginn; Zustand nur mit altem Zustand (doppelt -> einmal)")
    void anlegenFensterZustand() {
        UUID kasse = UUID.randomUUID();
        Instant beginn = Instant.parse("2026-12-09T20:00:00.123Z");
        Instant ende = beginn.plusSeconds(300);
        long a = feste.lege(kasse, "annastadt", "klein", 25_000L, "freimarken:freistaedte",
                -1234, 63, 5, beginn, ende);
        long b = feste.lege(kasse, "annastadt", "gross", 100_000L, "freimarken:freistaedte",
                1, 2, 3, beginn.minusSeconds(3600), beginn.minusSeconds(3000));
        Festablage.Fest gelesen = feste.lies(a).orElseThrow();
        assertEquals(new Festablage.Fest(a, kasse, "annastadt", "klein", 25_000L,
                "freimarken:freistaedte", -1234, 63, 5, beginn, ende, Festablage.GEPLANT),
                gelesen);
        assertEquals(List.of(b, a), feste.offene().stream().map(Festablage.Fest::id).toList(),
                "offene nach Beginn");
        assertEquals(List.of(a), feste.imFenster(ende.minusSeconds(1), ende.plusSeconds(60))
                .stream().map(Festablage.Fest::id).toList());
        assertTrue(feste.imFenster(ende, ende.plusSeconds(60)).isEmpty(),
                "ende > von: ein Fest, das genau bei von endet, liegt nicht im Fenster");
        assertTrue(feste.setzeZustand(a, Festablage.GEPLANT, Festablage.ABGESAGT));
        assertFalse(feste.setzeZustand(a, Festablage.GEPLANT, Festablage.ABGESAGT),
                "doppelte Absage wirkt einmal");
        assertTrue(feste.imFenster(beginn, ende).isEmpty(), "abgesagt liegt nie im Weg");
        assertEquals(List.of(b), feste.offene().stream().map(Festablage.Fest::id).toList());
        assertTrue(feste.setzeZustand(b, Festablage.GEPLANT, Festablage.LAEUFT));
        assertTrue(feste.setzeZustand(b, Festablage.LAEUFT, Festablage.VORBEI));
        assertTrue(feste.offene().isEmpty());
        assertEquals(1, feste.imFenster(beginn.minusSeconds(4000), beginn).size(),
                "vorbei liegt weiter im Fenster (Abstand nach einem Fest)");
    }
}
