package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die neuen Streckenarten [06.12.2026]: Pferderennen, Ringflug, Schiessstand. */
@DisplayName("Die neuen Streckenarten")
class NeueStreckenTest {

    private static final Quader STAND = new Quader(0, -60, 0, 4, -57, 4);

    private static Rennstrecke.Tor scheibe(int x, int y, int z) {
        return Rennstrecke.Tor.boot(new Quader(x, y, z, x, y, z));
    }

    private static Rennstrecke stand() {
        return new Rennstrecke("schiessstand", Rennstrecke.Art.SCHIESSEN, "Schiessstand", STAND,
                List.of(), List.of(scheibe(20, -58, 2), scheibe(30, -56, 0),
                        scheibe(40, -55, 4)), STAND, OptionalInt.empty());
    }

    @Test
    @DisplayName("Schiessstand: jede Scheibe zaehlt einmal, beliebige Reihenfolge, alle = Ziel")
    void schiessenZaehltTreffer() {
        Rennstrecke strecke = stand();
        Rennlauf lauf = Rennlauf.schiessen(strecke, 1_000L);
        assertEquals(Rennlauf.Phase.LAEUFT, lauf.phase());
        assertEquals(Rennlauf.Ereignis.TOR, lauf.treffer(strecke.scheibeAn(40, -55, 4), 2_000L));
        // Dieselbe Scheibe ein zweites Mal zaehlt nicht.
        assertEquals(Rennlauf.Ereignis.NICHTS,
                lauf.treffer(strecke.scheibeAn(40, -55, 4), 2_500L));
        // Kein Block einer Scheibe: -1, zaehlt nicht.
        assertEquals(-1, strecke.scheibeAn(41, -55, 4));
        assertEquals(Rennlauf.Ereignis.NICHTS, lauf.treffer(-1, 2_600L));
        assertEquals(1, lauf.toreGeschafft());
        assertEquals(Rennlauf.Ereignis.TOR, lauf.treffer(strecke.scheibeAn(20, -58, 2), 3_000L));
        assertEquals(Rennlauf.Ereignis.ZIEL,
                lauf.treffer(strecke.scheibeAn(30, -56, 0), 7_250L));
        assertEquals(6_250L, lauf.zeit(99_999L));
        assertEquals(Rennlauf.Phase.ZIEL, lauf.phase());
    }

    @Test
    @DisplayName("Schiessstand: Laufen zaehlt nie - auch nicht 'ins Ziel', das der Stand ist")
    void schiessenOhneSchritte() {
        Rennlauf lauf = Rennlauf.schiessen(stand(), 0L);
        assertEquals(Rennlauf.Ereignis.NICHTS, lauf.schritt(1.5, -59, 1.5, 2.5, -59, 2.5, 10L));
        assertEquals(Rennlauf.Ereignis.NICHTS,
                lauf.schritt(10.5, -59, 1.5, 20.5, -58, 2.5, 20L));
        assertEquals(0, lauf.toreGeschafft());
    }

    @Test
    @DisplayName("Ein Treffer zaehlt bei keiner anderen Art")
    void trefferNurAmStand() {
        Rennstrecke flug = new Rennstrecke("ringflug", Rennstrecke.Art.FLUG, "Ringflug", STAND,
                List.of(), List.of(Rennstrecke.Tor.boot(new Quader(10, -50, 0, 10, -45, 5))),
                new Quader(30, -60, 0, 40, -55, 10), OptionalInt.empty());
        Rennlauf lauf = Rennlauf.zeitfahren(flug);
        assertEquals(Rennlauf.Ereignis.NICHTS, lauf.treffer(0, 5L));
        assertEquals(-1, flug.scheibeAn(10, -50, 0));
        assertThrows(IllegalArgumentException.class, () -> Rennlauf.schiessen(flug, 0L));
    }

    @Test
    @DisplayName("Pferd braucht Plaetze, Flug und Schiessen haben keine; Absturz nur beim Lauf")
    void regelnJeArt() {
        Quader tor = new Quader(10, -60, 0, 10, -57, 5);
        assertThrows(IllegalArgumentException.class, () -> new Rennstrecke("koppel",
                Rennstrecke.Art.PFERD, "Koppel", STAND, List.of(),
                List.of(Rennstrecke.Tor.boot(tor)), STAND, OptionalInt.empty()));
        Rennstrecke koppel = new Rennstrecke("koppel", Rennstrecke.Art.PFERD, "Koppel", STAND,
                List.of(new Rennstrecke.Punkt(1, -60, 1, 90f)),
                List.of(Rennstrecke.Tor.boot(tor)), STAND, OptionalInt.empty());
        assertEquals(1, koppel.boote().size());
        assertThrows(IllegalArgumentException.class, () -> new Rennstrecke("ringflug",
                Rennstrecke.Art.FLUG, "Ringflug", STAND,
                List.of(new Rennstrecke.Punkt(1, -60, 1, 90f)),
                List.of(Rennstrecke.Tor.boot(tor)), STAND, OptionalInt.empty()));
        assertThrows(IllegalArgumentException.class, () -> new Rennstrecke("ringflug",
                Rennstrecke.Art.FLUG, "Ringflug", STAND, List.of(),
                List.of(Rennstrecke.Tor.boot(tor)), STAND, OptionalInt.of(-70)));
        assertThrows(IllegalArgumentException.class, () -> new Rennstrecke("koppel",
                Rennstrecke.Art.PFERD, "Koppel", STAND,
                List.of(new Rennstrecke.Punkt(1, -60, 1, 90f)),
                List.of(Rennstrecke.Tor.boot(tor)), STAND, OptionalInt.empty(),
                Optional.of(new Rennstrecke.Punkt(1, -60, 1, 0f))));
        // Eine Scheibe ist genau ein Block.
        assertThrows(IllegalArgumentException.class, () -> new Rennstrecke("stand",
                Rennstrecke.Art.SCHIESSEN, "Stand", STAND, List.of(),
                List.of(Rennstrecke.Tor.boot(tor)), STAND, OptionalInt.empty()));
    }

    @Test
    @DisplayName("Belohnungen ab Werk fuer die neuen Arten - mit ihren Titeln")
    void belohnungenAbWerk() {
        assertEquals(new Rennwerte.Paar(new Rennwerte.Belohnung(500L), new Rennwerte.Belohnung(
                1_500L, Optional.of("titel-reiter"))),
                Rennwerte.VORGABE.jeArt().get(Rennstrecke.Art.PFERD));
        assertEquals(new Rennwerte.Paar(new Rennwerte.Belohnung(750L), new Rennwerte.Belohnung(
                1_500L, Optional.of("titel-himmelsstuermer"))),
                Rennwerte.VORGABE.jeArt().get(Rennstrecke.Art.FLUG));
        assertEquals(new Rennwerte.Paar(new Rennwerte.Belohnung(500L), new Rennwerte.Belohnung(
                1_500L, Optional.of("titel-meisterschuetze"))),
                Rennwerte.VORGABE.jeArt().get(Rennstrecke.Art.SCHIESSEN));
        assertEquals(Rennwerte.Pferd.VORGABE, Rennwerte.VORGABE.pferd());
        assertThrows(IllegalArgumentException.class, () -> new Rennwerte.Pferd(2.0, 0.7, 20.0));
        assertThrows(IllegalArgumentException.class,
                () -> new Rennwerte.Pferd(0.3, 0.7, Double.NaN));
    }

    /**
     * Die Sprunghoehe eines Pferdes in Bloecken - die Naeherung aus dem Minecraft-Wiki
     * (Horse, "Jump strength"): 0.7 sind rund 2.9 Bloecke, 0.5 rund 1.6, 0.45 rund 1.35.
     */
    private static double sprunghoehe(double sprung) {
        return -0.1817584952 * sprung * sprung * sprung + 3.689713992 * sprung * sprung
                + 2.128599134 * sprung - 0.343930367;
    }

    @Test
    @DisplayName("Das Leihpferd ab Werk springt nicht ueber den Koppelzaun (1.5 Bloecke),"
            + " aber eine Stufe hinauf")
    void leihpferdBleibtAufDerBahn() {
        // DER BEFUND DER PRUEFUNG [06.12.2026]: Mit 0.7 sprang jedes Leihpferd fast drei
        // Bloecke hoch - ueber den einfachen Eichenzaun der Koppel und quer durchs
        // Innenfeld zum naechsten Tor.
        double hoehe = sprunghoehe(Rennwerte.Pferd.VORGABE.sprung());
        assertTrue(hoehe < 1.5, "ueber einen Zaun (1.5): " + hoehe);
        assertTrue(hoehe > 1.0, "eine Stufe hinauf muss gehen: " + hoehe);
    }
}
