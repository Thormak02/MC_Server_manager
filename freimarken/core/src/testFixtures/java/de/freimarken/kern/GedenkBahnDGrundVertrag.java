package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der gespeicherte Ablehnungsgrund [09.12.2026, D16] - was JEDE Umsetzung von
 * {@link Gedenkablage} halten muss (Arbeitsspeicher und MariaDB): im selben bedingten
 * Schreiben wie der Zustand, gedeckelt auf 256 Zeichen, und er ueberlebt das Lesen.
 */
public abstract class GedenkBahnDGrundVertrag {

    protected static final Instant T0 = Instant.parse("2026-12-09T07:00:00.123Z");

    /** Eine frische, leere Ablage. */
    protected abstract Gedenkablage ablage();

    @Test
    @DisplayName("31na-59 - Ablehnen speichert den Grund; ohne Grund bleibt er NULL")
    void grundGespeichert() {
        Gedenkablage a = ablage();
        UUID anna = UUID.randomUUID();
        long mit = a.beantrage(Gedenkwerte.TAFEL, anna, "Mit", 10L, T0);
        long ohne = a.beantrage(Gedenkwerte.TAFEL, anna, "Ohne", 10L, T0);
        assertTrue(a.entscheide(mit, Gedenkablage.BEANTRAGT, Gedenkablage.ABGELEHNT, null, T0,
                "unpassend"));
        assertTrue(a.entscheide(ohne, Gedenkablage.BEANTRAGT, Gedenkablage.ABGELEHNT, null,
                T0));
        assertEquals("unpassend", a.lies(mit).orElseThrow().grund());
        assertNull(a.lies(ohne).orElseThrow().grund());
        // Ein offener Antrag hat keinen Grund.
        long offen = a.beantrage(Gedenkwerte.TAFEL, anna, "Offen", 10L, T0);
        assertNull(a.lies(offen).orElseThrow().grund());
    }

    @Test
    @DisplayName("31na-60 - 300 Zeichen -> 256 (Zeichen, nicht Bytes), im Speicher wie in der DB")
    void grundGedeckelt() {
        Gedenkablage a = ablage();
        long nr = a.beantrage(Gedenkwerte.TAFEL, UUID.randomUUID(), "Lang", 10L, T0);
        String lang = "\u00e4".repeat(250) + "x".repeat(50);
        assertTrue(a.entscheide(nr, Gedenkablage.BEANTRAGT, Gedenkablage.ABGELEHNT, null, T0,
                lang));
        String gespeichert = a.lies(nr).orElseThrow().grund();
        assertEquals("\u00e4".repeat(250) + "x".repeat(6), gespeichert);
        assertEquals(256, gespeichert.codePointCount(0, gespeichert.length()));
    }

    @Test
    @DisplayName("31na-61 - Ein zweites Entscheiden schreibt nichts: der erste Grund bleibt")
    void zweitesEntscheiden() {
        Gedenkablage a = ablage();
        long nr = a.beantrage(Gedenkwerte.TAFEL, UUID.randomUUID(), "Eins", 10L, T0);
        assertTrue(a.entscheide(nr, Gedenkablage.BEANTRAGT, Gedenkablage.ABGELEHNT, null, T0,
                "erster"));
        assertFalse(a.entscheide(nr, Gedenkablage.BEANTRAGT, Gedenkablage.ABGELEHNT, null,
                T0.plusSeconds(1), "zweiter"));
        Gedenkablage.Eintrag e = a.lies(nr).orElseThrow();
        assertEquals("erster", e.grund());
        assertEquals(T0, e.entschieden());
    }

    @Test
    @DisplayName("31na-62 - ENTFERNT mit Grund; der Grund ueberlebt Platz und Lesen, Altes bleibt ungelesen")
    void entferntUndGelesen() {
        Gedenkablage a = ablage();
        UUID anna = UUID.randomUUID();
        long nr = a.beantrage(Gedenkwerte.TAFEL, anna, "Steht", 10L, T0);
        assertTrue(a.setzePlatz(nr, "t1", null, T0));
        Gedenkablage.Eintrag gesehen = a.lies(nr).orElseThrow();
        assertNull(gesehen.grund());
        assertTrue(a.entscheide(nr, Gedenkablage.STEHT, Gedenkablage.ENTFERNT, null, T0,
                "verfallen"));
        // Wer noch "steht" gesehen hat, vermerkt nichts: die neuere Entscheidung bleibt.
        assertFalse(a.vermerkeGelesen(nr, gesehen.zustand()));
        assertEquals(List.of("verfallen"), a.ungeleseneVon(anna).stream()
                .map(Gedenkablage.Eintrag::grund).toList());
        assertTrue(a.vermerkeGelesen(nr, Gedenkablage.ENTFERNT));
        Gedenkablage.Eintrag e = a.lies(nr).orElseThrow();
        assertFalse(e.stifterUngelesen());
        assertEquals("verfallen", e.grund());
        assertEquals(Gedenkablage.ENTFERNT, e.zustand());
    }
}
