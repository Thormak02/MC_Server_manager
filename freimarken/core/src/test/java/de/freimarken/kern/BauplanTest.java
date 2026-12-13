package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Form eines Hansehauses - giebelstaendig, mit Treppengiebel.
 *
 * <p>Die Erwartungen sind GERECHNET und nicht aus {@link Bauplan} geholt: Eine Probe, die
 * ihre Zahl aus der geprueften Funktion nimmt, faengt kein Vertauschen.
 *
 * <p>Das Haus der Proben ist das Buergeramt der ausgelieferten Datei: elf tief, sieben
 * breit, vierzehn hoch, Tuer nach OST. Daraus folgt alles Weitere:
 * {@code (7 - 1) / 2 = 3} Giebelstufen, Dachansatz auf {@code -48 - 3 = -51}.
 */
@DisplayName("Die Form eines Platzhalterbaus")
class BauplanTest {

    /** Das Buergeramt der ausgelieferten Datei. */
    private static Platzhalterbau haus() {
        return haus(Richtung.OST);
    }

    private static Platzhalterbau haus(Richtung tuer) {
        return new Platzhalterbau("buergeramt", new Quader(48, -61, 3, 58, -48, 9),
                tuer, Baustil.BACKSTEIN, Dachart.ZIEGEL);
    }

    /** Dasselbe Haus, aber aus einer VORLAGE - nur die dreht sich. */
    private static Platzhalterbau vorlagenhaus(Richtung tuer) {
        return new Platzhalterbau("buergeramt", new Quader(48, -61, 3, 58, -48, 9),
                tuer, Baustil.BACKSTEIN, Dachart.ZIEGEL, "hansehaus-mittel");
    }

    @Test
    @DisplayName("Die Drehung folgt aus der Tuerseite - vier Seiten, vier Grade")
    void drehung() {
        // Eine gespeicherte Struktur wird mit der Tuer nach NORDEN gebaut
        // (STRUKTUR_BLICKT). Daraus folgt die Drehung jedes Baus.
        assertEquals(Richtung.NORD, Bauplan.STRUKTUR_BLICKT);
        assertEquals(0, Bauplan.drehungsgrade(Richtung.NORD));
        assertEquals(90, Bauplan.drehungsgrade(Richtung.OST));
        assertEquals(180, Bauplan.drehungsgrade(Richtung.SUED));
        assertEquals(270, Bauplan.drehungsgrade(Richtung.WEST));
        // VIER VERSCHIEDENE - ohne das waere eine Richtung ohne Wirkung.
        assertEquals(4, java.util.Arrays.stream(Richtung.values())
                .map(Bauplan::drehungsgrade).distinct().count());
        assertThrows(IllegalArgumentException.class,
                () -> Bauplan.drehungsgrade(null));
    }

    @Test
    @DisplayName("Die EIGENE Datei dreht sich nicht, die VORLAGE schon")
    void dateilage() {
        // DER FEHLER, DEN DAS AUFLOEST [am Server gesehen, 23.11.2026]: Eine gesicherte
        // Datei entstand aus genau diesem Quader - sie steht schon richtig. Wurde sie
        // trotzdem gedreht, war sie 7x14x11 statt 11x14x7 und passte nicht mehr in ihren
        // EIGENEN Quader; vier von neun Haeusern wurden darum gerechnet statt gesetzt.
        for (Richtung tuer : Richtung.values()) {
            Bauplan.Dateilage eigen = Bauplan.dateilage(haus(tuer));

            assertEquals("buergeramt", eigen.datei(),
                    "ohne vorlage: die Datei heisst wie der Bau");
            assertEquals(0, eigen.grad(),
                    tuer + ": eine Datei aus der Weltlage dreht sich NIE");
        }
        // Mit Vorlage: der Name der Vorlage, und die Drehung aus der Tuerseite.
        for (Richtung tuer : Richtung.values()) {
            Bauplan.Dateilage lage = Bauplan.dateilage(vorlagenhaus(tuer));

            assertEquals("hansehaus-mittel", lage.datei());
            assertEquals(Bauplan.drehungsgrade(tuer), lage.grad(),
                    tuer + ": eine Vorlage steht in der Normlage und dreht sich");
        }
        assertThrows(IllegalArgumentException.class, () -> Bauplan.dateilage(null));
    }

    @Test
    @DisplayName("Bei 90 und 270 Grad TAUSCHEN Breite und Tiefe")
    void passtNicht() {
        // DAS IST DER FEHLER, den man sonst erst im Spiel sieht: Eine Struktur von 7
        // breit und 11 tief passt in einen Quader von 7x11 - nach 90 Grad Drehung aber
        // braucht sie 11 breit und 7 tief.
        //
        // Das Haus hier ist 11 (X) x 14 (Y) x 7 (Z), Tuer nach OST - eine VORLAGE wird
        // dafuer um 90 Grad gedreht.
        Platzhalterbau nachOsten = vorlagenhaus(Richtung.OST);
        // Ungedreht 7x14x11 -> gedreht 11x14x7 -> passt genau.
        assertNull(Bauplan.passtNicht(nachOsten, 7, 14, 11));
        // Ungedreht 11x14x7 -> gedreht 7x14x11 -> passt NICHT (11 tief in 7 Tiefe).
        String klage = Bauplan.passtNicht(nachOsten, 11, 14, 7);
        assertNotNull(klage, "ohne Tausch waere dies faelschlich erlaubt");
        assertTrue(klage.contains("90 Grad"), klage);
        assertTrue(klage.contains("buergeramt"), klage);

        // Nach NORDEN dreht sich nichts - dieselben Masse, andere Antwort.
        Platzhalterbau nachNorden = vorlagenhaus(Richtung.NORD);
        assertNull(Bauplan.passtNicht(nachNorden, 11, 14, 7));
        assertNotNull(Bauplan.passtNicht(nachNorden, 7, 14, 11));

        // UND DIE EIGENE DATEI DREHT SICH NIE: Dasselbe Haus ohne Vorlage nimmt genau
        // die Masse seines Quaders an - das war am laufenden Server der Fehler, der vier
        // von neun Haeusern rechnen liess, obwohl ihre Datei dalag.
        Platzhalterbau eigen = haus(Richtung.OST);
        assertNull(Bauplan.passtNicht(eigen, 11, 14, 7),
                "ein gesicherter Quader passt in sich selbst");
        assertNotNull(Bauplan.passtNicht(eigen, 7, 14, 11),
                "und die gedrehte Form passt dann NICHT");

        // Kleiner passt immer, zu hoch nie.
        assertNull(Bauplan.passtNicht(nachOsten, 5, 10, 9));
        assertNotNull(Bauplan.passtNicht(nachOsten, 7, 15, 11));
    }

    /** Die Breite der Probestruktur, mit der am 23.11.2026 gemessen wurde. */
    private static final int MESS_BREITE = 3;

    /** Die Tiefe derselben Probestruktur - absichtlich NICHT gleich der Breite. */
    private static final int MESS_TIEFE = 5;

    /** Ihre Hoehe. Die Drehung dreht um die Y-Achse, die Hoehe aendert sich also nie. */
    private static final int MESS_HOEHE = 3;

    /**
     * Eine Zeile der Messung vom 23.11.2026 - ein Bau, eine Drehung, drei Markenbloecke.
     *
     * <p>Gemessen am laufenden Server: Dieselbe Probestruktur lag unter vier Namen im
     * Ordner {@code bauten}, einer je Tuerrichtung, und wurde beim Start gesetzt.
     * Danach wurde die Bodenebene jedes Quaders samt sechs Bloecken Rand Feld fuer Feld
     * abgefragt, bis die drei Marken gefunden waren. Die Zahlen hier sind diese Funde.
     *
     * <p>Gold lag in der Datei auf der lokalen Ecke 0/0/0 und liegt damit GENAU auf der
     * Setzstelle - darum ist die gemessene Goldstelle die Erwartung und keine
     * Nachrechnung. Diamant lag am Ende der Breite, Smaragd am Ende der Tiefe; zusammen
     * sind das drei Ecken der Grundflaeche und damit ihre ganze Spanne.
     */
    private record Messung(String bau, Richtung tuer, int grad, int vonX, int vonZ,
            int bisX, int bisZ, int goldX, int goldZ, int diamantX, int diamantZ,
            int smaragdX, int smaragdZ) {

        /** Der Quader des Baus. Die Hoehe ist fuer die Drehung ohne Belang. */
        Quader quader() {
            return new Quader(vonX, -61, vonZ, bisX, -46, bisZ);
        }

        /**
         * Der Bau dazu - MIT Vorlage, denn nur eine Vorlage dreht sich.
         *
         * <p>Gemessen wurde mit einer selbst geschriebenen Datei in der Normlage, also
         * mit genau dem, was eine Vorlage ist. Stil und Dach spielen keine Rolle.
         */
        Platzhalterbau als() {
            return new Platzhalterbau(bau, quader(), tuer, Baustil.BACKSTEIN,
                    Dachart.ZIEGEL, "probestruktur");
        }
    }

    private static final Messung[] GEMESSEN = {
        new Messung("bundesratshaus", Richtung.NORD, 0, 64, 26, 80, 38,
                64, 26, 66, 26, 64, 30),
        new Messung("buergeramt", Richtung.OST, 90, 48, 3, 58, 9,
                52, 3, 52, 5, 48, 3),
        new Messung("forsttor", Richtung.SUED, 180, 70, -7, 72, -1,
                72, -3, 70, -3, 72, -7),
        new Messung("muenzhaus", Richtung.WEST, 270, 86, 3, 96, 9,
                86, 5, 86, 3, 90, 5),
    };

    @Test
    @DisplayName("Die Setzstelle ist die am Server gemessene - in allen vier Drehungen")
    void gemesseneSetzstelle() {
        for (Messung m : GEMESSEN) {
            assertEquals(m.grad(), Bauplan.dateilage(m.als()).grad(),
                    m.bau() + ": gemessen wurde mit der Tuer nach " + m.tuer());
            assertEquals("probestruktur", Bauplan.dateilage(m.als()).datei(),
                    "gemessen wurde mit EINER Datei fuer alle vier Lagen");
            assertEquals(m.goldX(),
                    Bauplan.setzstelleX(m.quader(), m.grad(), MESS_BREITE, MESS_TIEFE),
                    m.bau() + " bei " + m.grad() + " Grad: X der Setzstelle, gemessen am"
                            + " Goldblock");
            assertEquals(m.goldZ(),
                    Bauplan.setzstelleZ(m.quader(), m.grad(), MESS_BREITE, MESS_TIEFE),
                    m.bau() + " bei " + m.grad() + " Grad: Z der Setzstelle, gemessen am"
                            + " Goldblock");
        }
        assertEquals(4, GEMESSEN.length, "vier Drehungen, vier Messungen");
    }

    @Test
    @DisplayName("Die gemessene Flaeche beginnt an der genannten Ecke des Quaders")
    void gemesseneFlaecheSitztInDerEcke() {
        for (Messung m : GEMESSEN) {
            int kleinstesX = Math.min(m.goldX(), Math.min(m.diamantX(), m.smaragdX()));
            int kleinstesZ = Math.min(m.goldZ(), Math.min(m.diamantZ(), m.smaragdZ()));
            int groesstesX = Math.max(m.goldX(), Math.max(m.diamantX(), m.smaragdX()));
            int groesstesZ = Math.max(m.goldZ(), Math.max(m.diamantZ(), m.smaragdZ()));

            // Der ganze Zweck des Ausgleichs: Das Haus steht IM Quader, an der Ecke, die
            // die Datei nennt - und nicht daneben, nicht an der fernen Ecke und nicht
            // mittig.
            assertEquals(m.vonX(), kleinstesX, m.bau() + ": kleinstes gemessenes X");
            assertEquals(m.vonZ(), kleinstesZ, m.bau() + ": kleinstes gemessenes Z");
            assertTrue(groesstesX <= m.bisX(), m.bau() + ": groesstes X " + groesstesX
                    + " ragt ueber " + m.bisX() + " hinaus");
            assertTrue(groesstesZ <= m.bisZ(), m.bau() + ": groesstes Z " + groesstesZ
                    + " ragt ueber " + m.bisZ() + " hinaus");

            // Und der Tausch, den passtNicht annimmt, ist derselbe, der gemessen wurde:
            // bei 90 und 270 Grad liegt die Tiefe nach X.
            boolean quer = m.grad() == 90 || m.grad() == 270;
            assertEquals(quer ? MESS_TIEFE : MESS_BREITE, groesstesX - kleinstesX + 1,
                    m.bau() + ": gemessene Spanne nach X");
            assertEquals(quer ? MESS_BREITE : MESS_TIEFE, groesstesZ - kleinstesZ + 1,
                    m.bau() + ": gemessene Spanne nach Z");
            assertNull(Bauplan.passtNicht(m.als(), MESS_BREITE, MESS_HOEHE, MESS_TIEFE),
                    m.bau() + ": die gemessene Struktur passt in ihren Quader");

            // Scharf wird diese Zusage erst mit einer Struktur, die den Quader GENAU
            // fuellt: Die Probestruktur ist so klein, dass sie auch vertauscht noch
            // hineinpasste. Eine quaderfuellende passt nur in der gemessenen Lage.
            int hatX = m.bisX() - m.vonX() + 1;
            int hatZ = m.bisZ() - m.vonZ() + 1;
            int fuellendeBreite = quer ? hatZ : hatX;
            int fuellendeTiefe = quer ? hatX : hatZ;
            assertNull(Bauplan.passtNicht(m.als(), fuellendeBreite, MESS_HOEHE,
                            fuellendeTiefe),
                    m.bau() + ": " + fuellendeBreite + " breit und " + fuellendeTiefe
                            + " tief fuellt den Quader nach " + m.grad() + " Grad genau");
            assertNotEquals(hatX, hatZ, m.bau() + ": nur ein ungleicher Quader kann den"
                    + " Tausch ueberhaupt zeigen");
            assertNotNull(Bauplan.passtNicht(m.als(), fuellendeTiefe, MESS_HOEHE,
                            fuellendeBreite),
                    m.bau() + ": vertauscht darf dieselbe Struktur NICHT mehr passen");
        }
    }

    @Test
    @DisplayName("Eine Setzstelle ohne Quader, ohne Vierteldrehung oder ohne Masse wirft")
    void setzstelleWirft() {
        Quader q = new Quader(10, -61, 20, 30, -46, 40);

        assertThrows(IllegalArgumentException.class,
                () -> Bauplan.setzstelleX(null, 0, 3, 5), "ohne Quader");
        assertThrows(IllegalArgumentException.class,
                () -> Bauplan.setzstelleZ(null, 0, 3, 5), "ohne Quader");
        // 45 Grad faellt sonst stumm auf die ungedrehte Ecke - und das Haus stuende
        // schief, ohne dass es jemand meldet.
        IllegalArgumentException schief = assertThrows(IllegalArgumentException.class,
                () -> Bauplan.setzstelleX(q, 45, 3, 5));
        assertTrue(schief.getMessage().contains("45"), schief.getMessage());
        assertThrows(IllegalArgumentException.class, () -> Bauplan.setzstelleZ(q, 45, 3, 5));
        assertThrows(IllegalArgumentException.class, () -> Bauplan.setzstelleX(q, -90, 3, 5),
                "auch gegen den Uhrzeigersinn gezaehlte Grade nicht");
        assertThrows(IllegalArgumentException.class, () -> Bauplan.setzstelleX(q, 0, 0, 5),
                "eine Struktur ohne Breite gibt es nicht");
        assertThrows(IllegalArgumentException.class, () -> Bauplan.setzstelleZ(q, 0, 3, 0),
                "und ohne Tiefe auch nicht");
    }






}
