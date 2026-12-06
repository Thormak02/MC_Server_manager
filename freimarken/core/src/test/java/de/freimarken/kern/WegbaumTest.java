package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Wegbaum - naechster Punkt, der Kette folgen, Restlaenge, Pruefung der Ketten.
 *
 * <p>Der Baum der Proben ist ein "T": Eine Strasse von x=0 bis x=10 (Punkte 0 bis 5, je
 * zwei Bloecke, Ziel ist Punkt 5), dazu ein Abzweig von Norden bei x=4 (Punkte 6 und 7 auf
 * z=-2 und z=-4, die zu Punkt 2 fuehren).
 */
@DisplayName("Der Wegbaum")
class WegbaumTest {

    private static Wegbaum baum() {
        List<Rundgangsweg.Punkt> punkte = new ArrayList<>();
        for (int x = 0; x <= 10; x += 2) {
            punkte.add(new Rundgangsweg.Punkt(x, -60, 0));
        }
        punkte.add(new Rundgangsweg.Punkt(4, -60, -2));
        punkte.add(new Rundgangsweg.Punkt(4, -60, -4));
        return new Wegbaum(punkte, List.of(1, 2, 3, 4, 5, -1, 2, 6));
    }

    @Test
    @DisplayName("1 - der naechste Punkt: der Abstand entscheidet, auch im Abzweig")
    void naechster() {
        assertEquals(2, baum().naechster(4.5, -60, 0.5));
        assertEquals(7, baum().naechster(4.5, -60, -3.9));
    }

    @Test
    @DisplayName("2 - auf der Strasse: der Kette nach, so viele Orte wie verlangt")
    void aufDerStrasse() {
        var spur = baum().spur(4.5, -60, 0.5, 3, 24);

        assertEquals(Rundgangsweg.Lage.AUF_DEM_WEG, spur.lage());
        assertEquals(List.of(new Rundgangsweg.Ort(4.5, -60, 0.5),
                new Rundgangsweg.Ort(6.5, -60, 0.5),
                new Rundgangsweg.Ort(8.5, -60, 0.5)), spur.orte());
        assertEquals(6, spur.restweg());
    }

    @Test
    @DisplayName("3 - im Abzweig: erst zur Strasse, dann dem Ziel entgegen")
    void imAbzweig() {
        var spur = baum().spur(4.5, -60, -3.5, 4, 24);

        assertEquals(List.of(new Rundgangsweg.Ort(4.5, -60, -3.5),
                new Rundgangsweg.Ort(4.5, -60, -1.5),
                new Rundgangsweg.Ort(4.5, -60, 0.5),
                new Rundgangsweg.Ort(6.5, -60, 0.5)), spur.orte());
    }

    @Test
    @DisplayName("4 - die Restlaenge laeuft entlang des Baums, nicht in Luftlinie")
    void restlaenge() {
        // Vom Ende des Abzweigs (4/-4): 2 + 2 hinauf zur Strasse, dann 6 bis x=10.
        assertEquals(10.0, baum().laengeAb(7), 1e-9);
        assertEquals(0.0, baum().laengeAb(5), 1e-9);
        assertEquals(10, baum().spur(4.5, -60, -3.5, 2, 24).restweg());
    }

    @Test
    @DisplayName("5 - hinter dem Punkt: der Folgepunkt ist der naechste, nicht der zurueck")
    void ueberholt() {
        // Zwischen Punkt 2 (x=4) und Punkt 3 (x=6), naeher an 3 als 2 an 3 liegt.
        var spur = baum().spur(5.9, -60, 0.5, 2, 24);

        assertEquals(new Rundgangsweg.Ort(6.5, -60, 0.5), spur.orte().get(0));
    }

    @Test
    @DisplayName("6 - weit weg: Luftlinie zum naechsten Punkt, Rest zaehlt den Baum mit")
    void abseits() {
        var spur = baum().spur(4.5, -60, 40.5, 3, 24);

        assertEquals(Rundgangsweg.Lage.ABSEITS, spur.lage());
        assertEquals(3, spur.orte().size());
        assertTrue(spur.restweg() >= 46);
    }

    @Test
    @DisplayName("7 - ein Zyklus verwirft den Baum")
    void zyklus() {
        List<Rundgangsweg.Punkt> p = List.of(new Rundgangsweg.Punkt(0, 0, 0),
                new Rundgangsweg.Punkt(2, 0, 0), new Rundgangsweg.Punkt(4, 0, 0));
        assertThrows(IllegalArgumentException.class,
                () -> new Wegbaum(p, List.of(1, 2, 0)));
        assertThrows(IllegalArgumentException.class,
                () -> new Wegbaum(p, List.of(-1, 2, 1)));
        assertThrows(IllegalArgumentException.class,
                () -> new Wegbaum(p, List.of(1, 1, -1)));
    }

    @Test
    @DisplayName("8 - Index ausserhalb, Laengen und leere Listen werden abgelehnt")
    void indexpruefung() {
        List<Rundgangsweg.Punkt> p = List.of(new Rundgangsweg.Punkt(0, 0, 0),
                new Rundgangsweg.Punkt(2, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new Wegbaum(p, List.of(2, -1)));
        assertThrows(IllegalArgumentException.class, () -> new Wegbaum(p, List.of(-2, -1)));
        assertThrows(IllegalArgumentException.class, () -> new Wegbaum(p, List.of(1)));
        assertThrows(IllegalArgumentException.class,
                () -> new Wegbaum(List.of(), List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> baum().spur(0, 0, 0, 0, 24));
    }

    @Test
    @DisplayName("9 - mehrere Wurzeln sind erlaubt, ein Ziel prueft Farbe und Kasten")
    void ziel() {
        List<Rundgangsweg.Punkt> p = List.of(new Rundgangsweg.Punkt(0, 0, 0),
                new Rundgangsweg.Punkt(2, 0, 0));
        Wegbaum zwei = new Wegbaum(p, List.of(-1, -1));
        Wegziel ziel = new Wegziel("kornmark", "Kornmark", Wegziel.Art.PORTAL,
                Optional.of("#ffd84a"), new Quader(0, 0, 0, 3, 3, 3), zwei);

        assertTrue(ziel.angekommen(1, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> new Wegziel("Korn Mark",
                "x", Wegziel.Art.ORT, Optional.empty(), ziel.kasten(), zwei));
        assertThrows(IllegalArgumentException.class, () -> new Wegziel("k", "x",
                Wegziel.Art.ORT, Optional.of("gelb"), ziel.kasten(), zwei));
    }
}
