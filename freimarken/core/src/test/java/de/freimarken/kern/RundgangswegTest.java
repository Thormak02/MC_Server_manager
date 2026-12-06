package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Spur des Rundgangs - welche Punkte ein Spieler sieht und wie weit es noch ist.
 *
 * <p>Der Weg in diesen Proben ist eine gerade Strasse nach Osten: Punkte auf x = 0, 2, 4,
 * ... bei y = -60 und z = 0. So steht jede Erwartung im Kopf nachrechenbar da - ein
 * Punkt liegt in der Blockmitte (x + 0.5), und zwischen zwei Punkten sind es zwei Bloecke.
 */
@DisplayName("Die Spur des Rundgangs")
class RundgangswegTest {

    /** Die Station am Ende der Strasse. */
    private static final Quader ZIEL = new Quader(20, -60, -2, 24, -57, 2);

    /** Elf Punkte von x=0 bis x=20, je zwei Bloecke. */
    private static Rundgangsweg strasse() {
        List<Rundgangsweg.Punkt> punkte = new ArrayList<>();
        for (int x = 0; x <= 20; x += 2) {
            punkte.add(new Rundgangsweg.Punkt(x, -60, 0));
        }
        return new Rundgangsweg(punkte);
    }

    @Test
    @DisplayName("1 - auf dem Weg: ab dem naechsten Punkt, so viele wie verlangt")
    void aufDemWeg() {
        // Er steht genau auf dem Punkt x=4.
        var spur = strasse().spur(ZIEL, 4.5, -60, 0.5, 3, 24);

        assertEquals(Rundgangsweg.Lage.AUF_DEM_WEG, spur.lage());
        assertEquals(List.of(new Rundgangsweg.Ort(4.5, -60, 0.5),
                        new Rundgangsweg.Ort(6.5, -60, 0.5),
                        new Rundgangsweg.Ort(8.5, -60, 0.5)),
                spur.orte());
        // Von x=4 bis x=20 sind es 16 Bloecke am Weg entlang.
        assertEquals(16, spur.restweg());
    }

    @Test
    @DisplayName("2 - ein ueberholter Punkt zeigt nicht zurueck")
    void ueberholterPunkt() {
        // Er steht bei x=5.4 - naeher an x=4 (Mitte 4.5) als an x=6 (Mitte 6.5), aber den
        // Punkt bei x=4 hat er hinter sich: Zum Folgepunkt ist er naeher als jener.
        var spur = strasse().spur(ZIEL, 5.4, -60, 0.5, 2, 24);

        assertEquals(new Rundgangsweg.Ort(6.5, -60, 0.5), spur.orte().get(0),
                "die Spur muss nach vorn zeigen und nicht zum Punkt hinter ihm");
        // 1.1 bis zum Punkt x=6, dann 14 Bloecke bis x=20 - gerundet 15.
        assertEquals(15, spur.restweg());
    }

    @Test
    @DisplayName("3 - am Ende des Weges: nur noch die Punkte, die es gibt")
    void amEnde() {
        var spur = strasse().spur(ZIEL, 18.5, -60, 0.5, 8, 24);

        assertEquals(2, spur.orte().size(), spur.orte().toString());
        assertEquals(new Rundgangsweg.Ort(20.5, -60, 0.5), spur.orte().get(1));
        assertEquals(2, spur.restweg());
    }

    @Test
    @DisplayName("4 - weit vom Weg zeigt die Spur in Luftlinie zum Weg zurueck")
    void abseits() {
        // 30 Bloecke suedlich des Punktes x=10 - mehr als die Abweichung von 24.
        var spur = strasse().spur(ZIEL, 10.5, -60, 30.5, 4, 24);

        assertEquals(Rundgangsweg.Lage.ABSEITS, spur.lage());
        assertEquals(4, spur.orte().size());
        // Die Richtung: geradewegs nach Norden, je zwei Bloecke.
        assertEquals(new Rundgangsweg.Ort(10.5, -60, 28.5), spur.orte().get(0));
        assertEquals(new Rundgangsweg.Ort(10.5, -60, 22.5), spur.orte().get(3));
        // Der Rueckweg zaehlt mit: 30 bis zum Weg, dann 10 bis zum Ende.
        assertEquals(40, spur.restweg());

        // UND DIE GRENZE: Mit einer Abweichung von 30 gilt derselbe Ort als nah.
        assertEquals(Rundgangsweg.Lage.AUF_DEM_WEG,
                strasse().spur(ZIEL, 10.5, -60, 30.5, 4, 30).lage());
    }

    @Test
    @DisplayName("5 - ohne Weg zeigt die Spur in Luftlinie zur Mitte der Station")
    void ohneWeg() {
        // Die Mitte von ZIEL ist x=22, z=0 - als Ort 22.5 / 0.5, auf dem Boden der Station.
        var spur = Rundgangsweg.OHNE.spur(ZIEL, 2.5, -60, 0.5, 3, 24);

        assertEquals(Rundgangsweg.Lage.LUFTLINIE, spur.lage());
        assertEquals(List.of(new Rundgangsweg.Ort(4.5, -60, 0.5),
                        new Rundgangsweg.Ort(6.5, -60, 0.5),
                        new Rundgangsweg.Ort(8.5, -60, 0.5)),
                spur.orte());
        assertEquals(20, spur.restweg());
        // In der Station selbst gibt es nichts mehr zu zeigen - und keinen Wurf.
        assertEquals(List.of(),
                Rundgangsweg.OHNE.spur(ZIEL, 22.5, -60, 0.5, 3, 24).orte());
    }

    @Test
    @DisplayName("6 - die Luftlinie geht nie ueber das Ziel hinaus")
    void luftlinieEndetAmZiel() {
        // 5 Bloecke vor der Mitte, 8 Orte verlangt: Nur die zwei bei 2 und 4 Bloecken
        // liegen davor.
        var spur = Rundgangsweg.OHNE.spur(ZIEL, 17.5, -60, 0.5, 8, 24);

        assertEquals(2, spur.orte().size(), spur.orte().toString());
        assertTrue(spur.orte().stream().allMatch(ort -> ort.x() <= 22.5));
    }

    @Test
    @DisplayName("7 - Grenzen und Pflichten")
    void grenzen() {
        List<Rundgangsweg.Punkt> zuViele = new ArrayList<>();
        for (int i = 0; i <= Rundgangsweg.HOECHSTE_PUNKTE; i++) {
            zuViele.add(new Rundgangsweg.Punkt(i, -60, 0));
        }
        assertThrows(IllegalArgumentException.class, () -> new Rundgangsweg(zuViele));
        assertEquals(Rundgangsweg.HOECHSTE_PUNKTE, new Rundgangsweg(
                zuViele.subList(0, Rundgangsweg.HOECHSTE_PUNKTE)).punkte().size());
        assertThrows(IllegalArgumentException.class, () -> new Rundgangsweg(null));
        List<Rundgangsweg.Punkt> mitLoch = new ArrayList<>();
        mitLoch.add(null);
        assertThrows(IllegalArgumentException.class, () -> new Rundgangsweg(mitLoch));
        assertThrows(IllegalArgumentException.class,
                () -> strasse().spur(null, 0, -60, 0, 3, 24));
        assertThrows(IllegalArgumentException.class,
                () -> strasse().spur(ZIEL, 0, -60, 0, 0, 24));
    }
}
