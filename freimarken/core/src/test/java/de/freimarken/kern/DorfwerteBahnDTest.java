package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Ruf und der Aufschlag [13.12.2026, R49 Bahn D] - die Vanilla-Rechnung ohne Nachlass. */
class DorfwerteBahnDTest {

    private static final Dorfwerte W = Dorfwerte.VORGABE;

    @Test
    @DisplayName("D49-10: der Ruf ist die Summe aus Wert mal Gewicht (Vanilla-Gewichte)")
    void ruf() {
        assertEquals(0, W.ruf(Map.of()));
        assertEquals(5, W.ruf(Map.of("major_positive", 1)));
        assertEquals(-10, W.ruf(Map.of("major_negative", 2)));
        Map<String, Integer> gemischt = new HashMap<>();
        gemischt.put("major_negative", 1);
        gemischt.put("minor_positive", 20);
        gemischt.put("trading", 3);
        gemischt.put("major_positive", 2);
        // -5 + 20 + 3 + 10
        assertEquals(28, W.ruf(gemischt));
    }

    @Test
    @DisplayName("D49-11: nur der Aufschlag bleibt - ein Nachlass wird nie gewaehrt")
    void aufschlag() {
        // Vanilla: -floor(ruf * faktor). Schlechter Ruf = Aufschlag, guter Ruf = Nachlass.
        assertEquals(1, Dorfwerte.aufschlag(-10, 0.05f));
        assertEquals(2, Dorfwerte.aufschlag(-40, 0.05f));
        assertEquals(0, Dorfwerte.aufschlag(0, 0.05f));
        assertEquals(0, Dorfwerte.aufschlag(10, 0.05f), "guter Ruf: kein Nachlass");
        assertEquals(0, Dorfwerte.aufschlag(500, 2.0f));
        assertEquals(10, Dorfwerte.aufschlag(-5, 2.0f));
    }

    @Test
    @DisplayName("D49-12: die Werte pruefen ihre Grenzen")
    void grenzen() {
        assertThrows(IllegalArgumentException.class, () -> new Dorfwerte(Map.of(), 1));
        assertThrows(IllegalArgumentException.class,
                () -> new Dorfwerte(W.rufGewichte(), 0));
        Map<String, Integer> zuGross = new HashMap<>(W.rufGewichte());
        zuGross.put("trading", 101);
        assertThrows(IllegalArgumentException.class, () -> new Dorfwerte(zuGross, 1));
        assertEquals(1, W.neuwurfErfahrung());
        assertEquals(-5, W.rufGewichte().get("major_negative"));
    }
}
