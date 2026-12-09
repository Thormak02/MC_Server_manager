package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ReisekostenwerteTest {

    @Test
    @DisplayName("Ab Werk: tpa 200, zurueck 250, Welt 250, Freistadt 150")
    void vorgabe() {
        Reisekostenwerte w = Reisekostenwerte.VORGABE;
        assertEquals(200L, w.preis(Reisekostenwerte.Weg.TPA, "kornmark", "altfurt"));
        assertEquals(250L, w.preis(Reisekostenwerte.Weg.ZURUECK, "kornmark", "altfurt"));
        assertEquals(250L, w.preis(Reisekostenwerte.Weg.WARP_WELT, "kornmark", "altfurt"));
        assertEquals(150L, w.preis(Reisekostenwerte.Weg.WARP_FREISTADT, "freistadt",
                "altfurt"));
        assertEquals(200L, w.preis(Reisekostenwerte.Weg.TPAHERE_EINLADENDER, "x", "altfurt"));
        assertEquals(200L, w.preis(Reisekostenwerte.Weg.TPAHERE_GEHOLTER, "x", "altfurt"));
    }

    @Test
    @DisplayName("Jeder Weg liest SEINE Zahl - und nur der Warp kennt Altfurt")
    void jederWegSeineZahl() {
        Reisekostenwerte w = new Reisekostenwerte(1L, 2L, 3L, 4L, 5L, Map.of(), 6L);
        assertEquals(1L, w.preis(Reisekostenwerte.Weg.TPA, "altfurt", "altfurt"));
        assertEquals(2L, w.preis(Reisekostenwerte.Weg.TPAHERE_EINLADENDER, "altfurt",
                "altfurt"));
        assertEquals(3L, w.preis(Reisekostenwerte.Weg.TPAHERE_GEHOLTER, "altfurt",
                "altfurt"));
        // /zurueck nach Altfurt kostet IMMER [Nachentscheidung 06.12.2026].
        assertEquals(4L, w.preis(Reisekostenwerte.Weg.ZURUECK, "altfurt", "altfurt"));
        assertEquals(0L, w.preis(Reisekostenwerte.Weg.WARP_WELT, "altfurt", "altfurt"));
        assertEquals(5L, w.preis(Reisekostenwerte.Weg.WARP_WELT, "kornmark", "altfurt"));
        assertEquals(6L, w.preis(Reisekostenwerte.Weg.WARP_FREISTADT, "altfurt",
                "altfurt"));
    }

    @Test
    @DisplayName("Der Warp in die Ankunftswelt kostet nie etwas - auch gegen die Zieltafel")
    void altfurtIstFrei() {
        Reisekostenwerte w = new Reisekostenwerte(7L, 5L, 6L, 8L, 9L,
                Map.of("Altfurt", 500L, "kornmark", 40L), 11L);
        assertEquals(0L, w.preis(Reisekostenwerte.Weg.WARP_WELT, "ALTFURT", "altfurt"));
        assertEquals(40L, w.preis(Reisekostenwerte.Weg.WARP_WELT, "Kornmark", "altfurt"));
        assertEquals(9L, w.preis(Reisekostenwerte.Weg.WARP_WELT, "farmwelt", "altfurt"));
        // Ohne Ankunftswelt gilt die Tafel.
        assertEquals(500L, w.preis(Reisekostenwerte.Weg.WARP_WELT, "altfurt", ""));
    }

    @Test
    @DisplayName("0 heisst kostenlos; negativ und zu gross werfen")
    void grenzen() {
        Reisekostenwerte frei = new Reisekostenwerte(0L, 0L, 0L, 0L, 0L, Map.of(), 0L);
        assertEquals(0L, frei.preis(Reisekostenwerte.Weg.TPA, "x", "altfurt"));
        assertThrows(IllegalArgumentException.class,
                () -> new Reisekostenwerte(-1L, 0L, 0L, 0L, 0L, Map.of(), 0L));
        assertThrows(IllegalArgumentException.class,
                () -> new Reisekostenwerte(0L, 0L, 0L, 0L, 0L, Map.of("a", -5L), 0L));
        assertThrows(IllegalArgumentException.class, () -> new Reisekostenwerte(0L, 0L, 0L, 0L,
                Reisekostenwerte.HOECHSTER_BETRAG + 1L, Map.of(), 0L));
    }
}
