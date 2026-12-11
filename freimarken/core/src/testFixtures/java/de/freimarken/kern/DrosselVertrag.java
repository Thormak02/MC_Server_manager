package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Was JEDE {@link Drosselablage} halten muss [11.12.2026, A37] - SpeicherDrossel und
 * MariaDrossel erben diese Proben.
 */
public abstract class DrosselVertrag {

    /** Ein Zeitpunkt mit Millisekunden - sie muessen zurueckkommen. */
    public static final Instant JETZT = Instant.parse("2026-12-11T10:15:30.123Z");

    /** Eine frische, leere Ablage. */
    protected abstract Drosselablage ablage();

    @Test
    @DisplayName("37a-1 Drossel: ein unbekannter Schluessel ist leer, eine unbekannte Art auch")
    void unbekannt() {
        Drosselablage a = ablage();
        assertEquals(Optional.empty(), a.lies(Drosselablage.AUSRUF, Drosselablage.SERVER));
        assertEquals(Map.of(), a.alle(Drosselablage.FEST_ANSAGE));
    }

    @Test
    @DisplayName("37a-2 Drossel: merke ueberschreibt, die Zeit kommt auf die Millisekunde"
            + " zurueck")
    void ueberschreibtMitMillisekunden() {
        Drosselablage a = ablage();
        a.merke(Drosselablage.AUSRUF, Drosselablage.SERVER, JETZT);
        assertEquals(Optional.of(JETZT), a.lies(Drosselablage.AUSRUF, Drosselablage.SERVER));
        Instant spaeter = JETZT.plusSeconds(3600).plusMillis(7);
        a.merke(Drosselablage.AUSRUF, Drosselablage.SERVER, spaeter);
        assertEquals(Optional.of(spaeter), a.lies(Drosselablage.AUSRUF, Drosselablage.SERVER));
        assertEquals(Map.of(Drosselablage.SERVER, spaeter), a.alle(Drosselablage.AUSRUF));
    }

    @Test
    @DisplayName("37a-3 Drossel: Arten sind getrennt - derselbe Schluessel in zwei Arten, alle"
            + " nennt nur die eigene")
    void artenGetrennt() {
        Drosselablage a = ablage();
        Instant andere = JETZT.minusSeconds(60);
        a.merke(Drosselablage.FEST_ANSAGE, "k1", JETZT);
        a.merke(Drosselablage.FEST_ANSAGE, "k2", andere);
        a.merke(Drosselablage.FEST_GEBUCHT, "k1", andere);
        assertEquals(Map.of("k1", JETZT, "k2", andere), a.alle(Drosselablage.FEST_ANSAGE));
        assertEquals(Map.of("k1", andere), a.alle(Drosselablage.FEST_GEBUCHT));
        assertEquals(Optional.empty(), a.lies(Drosselablage.AUSRUF, "k1"));
    }

    @Test
    @DisplayName("37a-4 Drossel: vergiss nimmt genau einen Eintrag; ein fehlender ist kein"
            + " Fehler")
    void vergissEinen() {
        Drosselablage a = ablage();
        a.merke(Drosselablage.FEST_GEBUCHT, "k:1", JETZT);
        a.merke(Drosselablage.FEST_GEBUCHT, "k:2", JETZT);
        a.merke(Drosselablage.FEST_ANSAGE, "k:1", JETZT);
        a.vergiss(Drosselablage.FEST_GEBUCHT, "k:1");
        a.vergiss(Drosselablage.FEST_GEBUCHT, "k:9");
        assertEquals(Map.of("k:2", JETZT), a.alle(Drosselablage.FEST_GEBUCHT));
        assertEquals(Optional.of(JETZT), a.lies(Drosselablage.FEST_ANSAGE, "k:1"));
    }

    @Test
    @DisplayName("37a-5 Drossel: leere, zu lange Art oder Schluessel und eine fehlende Zeit"
            + " werfen und legen nichts an")
    void ungueltigWirft() {
        Drosselablage a = ablage();
        String lang = "x".repeat(Drosselablage.SCHLUESSEL_LAENGE + 1);
        assertThrows(IllegalArgumentException.class, () -> a.merke("", "k", JETZT));
        assertThrows(IllegalArgumentException.class,
                () -> a.merke("y".repeat(Drosselablage.ART_LAENGE + 1), "k", JETZT));
        assertThrows(IllegalArgumentException.class,
                () -> a.merke(Drosselablage.AUSRUF, " ", JETZT));
        assertThrows(IllegalArgumentException.class,
                () -> a.merke(Drosselablage.AUSRUF, lang, JETZT));
        assertThrows(NullPointerException.class,
                () -> a.merke(Drosselablage.AUSRUF, "k", null));
        assertTrue(a.alle(Drosselablage.AUSRUF).isEmpty());
        // Die laengsten erlaubten gehen.
        String art = "a".repeat(Drosselablage.ART_LAENGE);
        String schluessel = "s".repeat(Drosselablage.SCHLUESSEL_LAENGE);
        a.merke(art, schluessel, JETZT);
        assertEquals(Optional.of(JETZT), a.lies(art, schluessel));
    }
}
