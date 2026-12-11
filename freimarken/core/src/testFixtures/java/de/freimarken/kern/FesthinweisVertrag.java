package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Was JEDE {@link Festablage} fuer den Hinweis an den Stadtbesitzer halten muss [10.12.2026,
 * Abschluss 34] - SpeicherFeste und MariaFeste erben diese Probe.
 */
public abstract class FesthinweisVertrag {

    private static final Instant BEGINN = Instant.parse("2026-12-11T20:00:00Z");

    /** Eine frische, leere Ablage. */
    protected abstract Festablage ablage();

    @Test
    @DisplayName("31ub-1 Besitzerhinweis: nur beim ersten Mal gemerkt (auch nach dem Lesen nie"
            + " wieder); gelistet ohne abgesagte, nach Beginn; gelesen nur mit Nummer UND Kasse,"
            + " einmal")
    void besitzerhinweis() {
        Festablage feste = ablage();
        UUID kasse = UUID.randomUUID();
        UUID fremd = UUID.randomUUID();
        long a = feste.lege(kasse, "annastadt", "gross", 100_000L, "freimarken:freistaedte",
                1, 64, 1, BEGINN, BEGINN.plusSeconds(900));
        long b = feste.lege(fremd, "bertstadt", "gross", 100_000L, "freimarken:freistaedte",
                2, 64, 2, BEGINN.minusSeconds(3600), BEGINN.minusSeconds(2700));
        long c = feste.lege(fremd, "carlstadt", "gross", 100_000L, "freimarken:freistaedte",
                3, 64, 3, BEGINN.minusSeconds(7200), BEGINN.minusSeconds(6300));
        assertEquals(List.of(), feste.besitzerhinweise(), "ohne Merken keiner");
        assertTrue(feste.merkeBesitzerhinweis(a));
        assertFalse(feste.merkeBesitzerhinweis(a), "je Fest hoechstens EIN Hinweis");
        assertTrue(feste.merkeBesitzerhinweis(b));
        assertTrue(feste.merkeBesitzerhinweis(c));
        assertFalse(feste.merkeBesitzerhinweis(999_999L), "unbekannt");
        assertTrue(feste.setzeZustand(c, Festablage.GEPLANT, Festablage.ABGESAGT));
        assertEquals(List.of(b, a), feste.besitzerhinweise().stream().map(Festablage.Fest::id)
                .toList(), "nach Beginn, ohne abgesagte");
        assertFalse(feste.besitzerhinweisGelesen(a, fremd), "fremde Kasse vermerkt nichts");
        assertEquals(2, feste.besitzerhinweise().size());
        assertTrue(feste.besitzerhinweisGelesen(a, kasse));
        assertFalse(feste.besitzerhinweisGelesen(a, kasse), "zweimal gelesen wirkt einmal");
        assertFalse(feste.merkeBesitzerhinweis(a), "nach dem Lesen nie wieder");
        assertEquals(List.of(b), feste.besitzerhinweise().stream().map(Festablage.Fest::id)
                .toList());
        assertTrue(feste.setzeZustand(b, Festablage.GEPLANT, Festablage.LAEUFT));
        assertEquals(List.of(b), feste.besitzerhinweise().stream().map(Festablage.Fest::id)
                .toList(), "ein laufendes Fest behaelt seinen Hinweis");
    }
}
