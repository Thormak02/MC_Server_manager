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
 * "Steht jetzt" nur einmal [09.12.2026, D22, Pruefer 20] - was JEDE Umsetzung von
 * {@link Gedenkablage} halten muss (Arbeitsspeicher und MariaDB): merkeNeu merkt nur, wenn
 * der Stifter "steht" nie gehoert hat (vermerkeStill); gelesen heisst gemeldet.
 */
public abstract class GedenkBahnDGemeldetVertrag {

    protected static final Instant T0 = Instant.parse("2026-12-09T07:00:00.123Z");

    /** Eine frische, leere Ablage. */
    protected abstract Gedenkablage ablage();

    private static long stehend(Gedenkablage a, UUID stifter, String platz) {
        long nr = a.beantrage(Gedenkwerte.STATUE, stifter, "wilhelm", "", 10L, T0);
        assertTrue(a.setzePlatz(nr, platz, null, T0));
        return nr;
    }

    @Test
    @DisplayName("31na-99 - Still gelesen: merkeNeu merkt genau einmal; nach dem Lesen (gemeldet)"
            + " merkt es nie wieder")
    void stillDannEinmal() {
        Gedenkablage a = ablage();
        UUID anna = UUID.randomUUID();
        long nr = stehend(a, anna, "s1");
        assertTrue(a.vermerkeStill(nr, Gedenkablage.STEHT));
        assertFalse(a.lies(nr).orElseThrow().stifterUngelesen());
        assertFalse(a.vermerkeStill(nr, Gedenkablage.STEHT), "zweimal -> einmal");
        assertTrue(a.merkeNeu(nr));
        assertFalse(a.merkeNeu(nr), "schon ungelesen");
        assertEquals(List.of(nr), a.ungeleseneVon(anna).stream()
                .map(Gedenkablage.Eintrag::id).toList());
        assertTrue(a.vermerkeGelesen(nr, Gedenkablage.STEHT));
        assertFalse(a.merkeNeu(nr), "gemeldet: die Reparatur bleibt still");
        assertFalse(a.lies(nr).orElseThrow().stifterUngelesen());
        assertEquals(List.of(), a.ungeleseneVon(anna));
    }

    @Test
    @DisplayName("31na-100 - Normal gelesen (Altbestand und gelungene Freigabe) = gemeldet:"
            + " merkeNeu merkt nie; vermerkeStill nur im genannten Zustand")
    void normalGemeldet() {
        Gedenkablage a = ablage();
        UUID anna = UUID.randomUUID();
        long gemeldet = stehend(a, anna, "s1");
        assertTrue(a.vermerkeGelesen(gemeldet, Gedenkablage.STEHT));
        assertFalse(a.merkeNeu(gemeldet));
        assertFalse(a.lies(gemeldet).orElseThrow().stifterUngelesen());
        long anders = stehend(a, anna, "s2");
        assertFalse(a.vermerkeStill(anders, Gedenkablage.BEANTRAGT), "falscher Zustand");
        assertFalse(a.merkeNeu(anders), "noch ungelesen");
        assertTrue(a.lies(anders).orElseThrow().stifterUngelesen());
        assertFalse(a.vermerkeStill(anders + 1000L, Gedenkablage.STEHT), "unbekannt");
    }

    @Test
    @DisplayName("31na-101 - Still gelesen, dann entfernt: merkeNeu merkt nicht (nur steht);"
            + " der Beitritt liest die Entfernung")
    void stillDannEntfernt() {
        Gedenkablage a = ablage();
        UUID anna = UUID.randomUUID();
        long nr = stehend(a, anna, "s1");
        assertTrue(a.vermerkeStill(nr, Gedenkablage.STEHT));
        assertTrue(a.entscheide(nr, Gedenkablage.STEHT, Gedenkablage.ENTFERNT, null, T0));
        assertFalse(a.merkeNeu(nr));
        assertTrue(a.lies(nr).orElseThrow().stifterUngelesen());
        assertTrue(a.vermerkeGelesen(nr, Gedenkablage.ENTFERNT));
    }
}
