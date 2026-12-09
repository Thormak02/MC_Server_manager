package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Zahlen des Stalls [C3] - Wirkung, Deckel, Preise. */
class PferdewerteTest {

    private static final UUID ANNA = new UUID(0L, 1L);
    private static final Instant T0 = Instant.parse("2026-12-08T22:00:00Z");

    private static Pferdestand stufen(int tempo, int sprung, int leben) {
        return new Pferdestand(ANNA, null, 0, "white", "none", tempo, sprung, leben, null,
                Pferdestand.GESUND, null, T0, T0);
    }

    /** Werte mit eigenen Grenzen - die Probe haengt nicht an der Vorgabe. */
    private static Pferdewerte werte(Pferdewerte.Wirkung unten, Pferdewerte.Wirkung oben) {
        return new Pferdewerte(true, 100L, 5, unten, oben,
                Map.of(Pferdestand.Eigenschaft.TEMPO, 40L, Pferdestand.Eigenschaft.SPRUNG, 30L,
                        Pferdestand.Eigenschaft.LEBEN, 20L),
                Map.of("iron_horse_armor", 60L), List.of("white"), List.of("none"),
                10L, 4L, 25L, 6);
    }

    @Test
    @DisplayName("Stufe 0 und 5 sind die Grenzen, dazwischen linear")
    void grenzenUndLinear() {
        Pferdewerte w = werte(new Pferdewerte.Wirkung(0.2, 0.5, 20.0),
                new Pferdewerte.Wirkung(0.3, 1.0, 30.0));
        assertEquals(new Pferdewerte.Wirkung(0.2, 0.5, 20.0), w.werteFuer(stufen(0, 0, 0)));
        assertEquals(new Pferdewerte.Wirkung(0.3, 1.0, 30.0), w.werteFuer(stufen(5, 5, 5)));
        Pferdewerte.Wirkung mitte = w.werteFuer(stufen(2, 1, 4));
        assertEquals(0.24, mitte.tempo(), 1e-9);
        assertEquals(0.6, mitte.sprung(), 1e-9);
        assertEquals(28.0, mitte.leben(), 1e-9);
    }

    @Test
    @DisplayName("Nie ueber dem Wildpferd - auch wenn stufe-5 hoeher steht")
    void wildpferdDeckel() {
        Pferdewerte w = werte(new Pferdewerte.Wirkung(0.2, 0.5, 20.0),
                new Pferdewerte.Wirkung(0.5, 2.0, 60.0));
        assertEquals(new Pferdewerte.Wirkung(0.3375, 1.0, 30.0), w.werteFuer(stufen(5, 5, 5)));
        // Stufe 1 liegt noch unter dem Deckel und bleibt ungekappt.
        assertEquals(0.26, w.werteFuer(stufen(1, 0, 0)).tempo(), 1e-9);
        assertEquals(new Pferdewerte.Wirkung(0.3375, 1.0, 30.0),
                Pferdewerte.VORGABE.werteFuer(stufen(5, 5, 5)));
    }

    @Test
    @DisplayName("Die k-te Stufe kostet preis * 2^(k-1); ueber der Hoechststufe gibt es keine")
    void stufenpreis() {
        Pferdewerte w = Pferdewerte.VORGABE;
        assertEquals(4000L, w.stufenpreis(Pferdestand.Eigenschaft.TEMPO, 1));
        assertEquals(8000L, w.stufenpreis(Pferdestand.Eigenschaft.TEMPO, 2));
        assertEquals(64000L, w.stufenpreis(Pferdestand.Eigenschaft.TEMPO, 5));
        assertEquals(48000L, w.stufenpreis(Pferdestand.Eigenschaft.SPRUNG, 5));
        assertEquals(-1L, w.stufenpreis(Pferdestand.Eigenschaft.LEBEN, 6));
        assertEquals(-1L, w.stufenpreis(Pferdestand.Eigenschaft.LEBEN, 0));
        long summe = 0L;
        for (Pferdestand.Eigenschaft e : Pferdestand.Eigenschaft.values()) {
            for (int k = 1; k <= 5; k++) {
                summe += w.stufenpreis(e, k);
            }
        }
        assertEquals(279_000L, summe);
    }

    @Test
    @DisplayName("Ruestung aus der Liste, Name: erster frei, Tierarzt je Stufe")
    void preise() {
        Pferdewerte w = Pferdewerte.VORGABE;
        assertEquals(List.of("leather_horse_armor", "iron_horse_armor", "golden_horse_armor",
                "diamond_horse_armor"), List.copyOf(w.ruestung().keySet()));
        assertEquals(25000L, w.ruestungspreis("diamond_horse_armor"));
        assertEquals(-1L, w.ruestungspreis("netherite_horse_armor"));
        assertEquals(0L, w.namenspreis(stufen(0, 0, 0)));
        Pferdestand benannt = stufen(0, 0, 0).mitName("blitz", T0);
        assertEquals(2500L, w.namenspreis(benannt));
        assertEquals(1000L + 400L * 6, w.tierarzt(stufen(1, 2, 3)));
    }

    @Test
    @DisplayName("Stand: Stufen 0..5, sonst wirft der Konstruktor")
    void standGrenzen() {
        assertThrows(IllegalArgumentException.class, () -> stufen(6, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> stufen(0, -1, 0));
        assertEquals(5, stufen(0, 0, 4).mitStufe(Pferdestand.Eigenschaft.LEBEN, T0).leben());
    }
}
