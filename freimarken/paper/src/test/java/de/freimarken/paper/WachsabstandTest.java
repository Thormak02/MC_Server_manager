package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der wachsende Abstand [43c-n] - die EINE Regel fuer Handelsklaerung und Schmuck-Nachholen. */
@DisplayName("Wachsender Abstand (43c-n)")
class WachsabstandTest {

    @Test
    @DisplayName("43c-n2 Immer vergeblich: versucht in den Takten 1, 3, 6, 11, 20, 36, 52, 68;"
            + " der Deckel meldet sich genau einmal; gelungen setzt zurueck")
    void folgeUndDeckel() {
        Wachsabstand abstand = new Wachsabstand();
        List<Integer> versucht = new ArrayList<>();
        List<Integer> deckel = new ArrayList<>();
        for (int takt = 1; takt <= 80; takt++) {
            if (abstand.versuchen()) {
                versucht.add(takt);
                if (abstand.vergeblich()) {
                    deckel.add(takt);
                }
            }
        }
        assertEquals(List.of(1, 3, 6, 11, 20, 36, 52, 68), versucht);
        assertEquals(List.of(20), deckel, "eine Zeile, nicht je Versuch");
        abstand.gelungen();
        assertTrue(abstand.versuchen(), "nach dem Gelingen wieder jeden Takt");
        assertTrue(abstand.versuchen());
    }

    @Test
    @DisplayName("43c-n3 sofort: der naechste Takt versucht, der Abstand selbst bleibt")
    void sofort() {
        Wachsabstand abstand = new Wachsabstand();
        abstand.vergeblich();
        abstand.vergeblich();
        abstand.sofort();
        assertTrue(abstand.versuchen(), "sofort");
        abstand.vergeblich();
        int ausgelassen = 0;
        while (!abstand.versuchen()) {
            ausgelassen++;
        }
        assertEquals(4, ausgelassen, "der Abstand wuchs weiter: 1, 2, dann 4");
    }
}
