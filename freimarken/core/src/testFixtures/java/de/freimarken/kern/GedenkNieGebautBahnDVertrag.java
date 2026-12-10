package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der haltbare Merker "nie gebaut" [10.12.2026, D27, Pruefer 25] - was JEDE Umsetzung von
 * {@link Gedenkablage} halten muss (Arbeitsspeicher und MariaDB): setzePlatz setzt ihn bei
 * einer Statue im selben Schreiben wie steht, gebaut loescht ihn genau einmal und nur im
 * Zustand steht; Tafeln, unbekannte Nummern und offene Antraege tragen ihn nie.
 */
public abstract class GedenkNieGebautBahnDVertrag {

    protected static final Instant T0 = Instant.parse("2026-12-10T07:00:00.123Z");

    /** Eine frische, leere Ablage. */
    protected abstract Gedenkablage ablage();

    @Test
    @DisplayName("31na-130 - setzePlatz setzt 'nie gebaut' bei einer Statue (nicht vorher, nicht"
            + " bei einer Tafel); gebaut loescht genau einmal")
    void setzenUndLoeschen() {
        Gedenkablage a = ablage();
        UUID anna = UUID.randomUUID();
        long statue = a.beantrage(Gedenkwerte.STATUE, anna, "wilhelm", "", 10L, T0);
        long tafel = a.beantrage(Gedenkwerte.TAFEL, anna, "Von Anna", 10L, T0);
        assertFalse(a.nieGebaut(statue), "beantragt: noch nicht");
        assertFalse(a.gebaut(statue), "beantragt: nichts zu loeschen");
        assertTrue(a.setzePlatz(statue, "s1", null, T0));
        assertTrue(a.setzePlatz(tafel, "t1", null, T0));
        assertTrue(a.nieGebaut(statue), "im selben Schreiben wie steht");
        assertFalse(a.nieGebaut(tafel), "eine Tafel traegt ihn nie");
        assertFalse(a.gebaut(tafel));
        assertTrue(a.gebaut(statue));
        assertFalse(a.nieGebaut(statue));
        assertFalse(a.gebaut(statue), "zweimal -> einmal");
        assertFalse(a.nieGebaut(statue + 1000L), "unbekannt");
        assertFalse(a.gebaut(statue + 1000L), "unbekannt");
    }

    @Test
    @DisplayName("31na-131 - gebaut nur im Zustand steht: eine entfernte Statue behaelt den"
            + " Merker; ein gescheitertes setzePlatz setzt nichts")
    void nurStehend() {
        Gedenkablage a = ablage();
        UUID anna = UUID.randomUUID();
        long nr = a.beantrage(Gedenkwerte.STATUE, anna, "wilhelm", "", 10L, T0);
        assertTrue(a.setzePlatz(nr, "s1", null, T0));
        assertTrue(a.entscheide(nr, Gedenkablage.STEHT, Gedenkablage.ENTFERNT, null, T0));
        assertFalse(a.gebaut(nr), "entfernt: nicht geloescht");
        long zweite = a.beantrage(Gedenkwerte.STATUE, anna, "wilhelm", "", 10L, T0);
        assertTrue(a.entscheide(zweite, Gedenkablage.BEANTRAGT, Gedenkablage.ABGELEHNT, null,
                T0));
        assertFalse(a.setzePlatz(zweite, "s2", null, T0));
        assertFalse(a.nieGebaut(zweite), "nicht freigegeben: kein Merker");
    }
}
