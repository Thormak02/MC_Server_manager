package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Spielerhandel.Bescheid;
import de.freimarken.kern.Spielerhandel.Geldstand;
import de.freimarken.kern.Spielerhandel.Posten;
import de.freimarken.kern.Spielerhandel.Zustand;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Ein direkter Handel")
class SpielerhandelTest {

    private static final UUID ANNA = new UUID(0L, 1L);
    private static final UUID BEN = new UUID(0L, 2L);
    private static final long SPERRE = 3L;
    private static final long FREI = 1_000L;

    private final Spielerhandel<String> handel = new Spielerhandel<>(ANNA, BEN,
            Optional.of(new Geldstand(100L, 50L)), 3, SPERRE, 0L);

    @Test
    @DisplayName("Erst die zweite Zustimmung besiegelt, und besiegelt aendert niemand mehr etwas")
    void besiegelt() {
        handel.lege(ANNA, 4, "Erde", 64, true, 0L);

        assertEquals(Bescheid.BESTAETIGT, handel.bestaetige(BEN, FREI));
        assertEquals(Bescheid.BESTAETIGT, handel.bestaetige(BEN, FREI), "er ist nicht zwei");
        assertEquals(Zustand.OFFEN, handel.zustand());
        assertEquals(Bescheid.BESIEGELT, handel.bestaetige(ANNA, FREI));

        assertEquals(Bescheid.NICHT_OFFEN, handel.lege(ANNA, 5, "Sand", 1, true, FREI));
        assertEquals(Bescheid.NICHT_OFFEN, handel.nimmWeg(ANNA, 4, FREI));
        assertEquals(Bescheid.NICHT_OFFEN, handel.mark(BEN, 1L, FREI));
        assertEquals(Bescheid.NICHT_OFFEN, handel.bestaetige(BEN, FREI));
        assertEquals(List.of(new Posten<>(4, 64, "Erde")), handel.posten(ANNA));
        assertEquals(Zustand.BESIEGELT, handel.zustand());
    }

    @Test
    @DisplayName("Jede Aenderung loescht BEIDE Zustimmungen, gleich wer aendert und was")
    void aenderungLoescht() {
        handel.lege(ANNA, 4, "Erde", 64, false, 0L);
        List<Runnable> aenderungen = List.of(
                () -> handel.lege(ANNA, 4, "Erde", 64, false, 0L),
                () -> handel.lege(BEN, 4, "Sand", 64, false, 0L),
                () -> handel.mark(ANNA, 5L, 0L),
                () -> handel.mark(BEN, 5L, 0L),
                () -> handel.nimmWeg(ANNA, 4, 0L));
        for (UUID wer : List.of(ANNA, BEN)) {
            handel.lege(ANNA, 4, "Erde", 64, false, 0L);
            for (Runnable aenderung : aenderungen) {
                handel.bestaetige(wer, FREI);
                assertTrue(handel.bestaetigt(wer));
                aenderung.run();
                assertFalse(handel.bestaetigt(wer));
            }
            handel.nimmWeg(BEN, 4, 0L);
            handel.mark(ANNA, -100L, 0L);
            handel.mark(BEN, -100L, 0L);
        }
    }

    @Test
    @DisplayName("Nach einer Aenderung ist der Knopf gesperrt, genau bis die Frist um ist")
    void sperre() {
        handel.mark(ANNA, 5L, 100L);

        assertEquals(Bescheid.ZU_FRUEH, handel.bestaetige(BEN, 100L + SPERRE - 1L));
        assertFalse(handel.bestaetigt(BEN));
        assertEquals(Bescheid.BESTAETIGT, handel.bestaetige(BEN, 100L + SPERRE));
    }

    @Test
    @DisplayName("Ein Klick ohne Wirkung verlaengert die Sperre nicht und loescht nichts")
    void ohneWirkung() {
        handel.lege(ANNA, 4, "Erde", 2, true, 0L);
        handel.mark(BEN, 50L, 0L);
        handel.bestaetige(BEN, FREI);

        assertEquals(Bescheid.UNVERAENDERT, handel.lege(ANNA, 4, "Erde", 2, true, FREI));
        assertEquals(Bescheid.UNVERAENDERT, handel.lege(ANNA, 4, "Erde", 2, false, FREI));
        assertEquals(Bescheid.UNVERAENDERT, handel.nimmWeg(ANNA, 9, FREI));
        assertEquals(Bescheid.UNVERAENDERT, handel.mark(BEN, 1L, FREI));
        assertEquals(Bescheid.UNVERAENDERT, handel.mark(ANNA, -1L, FREI));
        assertTrue(handel.bestaetigt(BEN));
        assertFalse(handel.gesperrt(FREI));
    }

    @Test
    @DisplayName("Ein Stueck mehr je Klick, hoechstens der Vorrat - und neue Ware zaehlt von vorn")
    void mengen() {
        handel.lege(ANNA, 4, "Erde", 2, false, 0L);
        assertEquals(1, handel.posten(ANNA).getFirst().menge());
        handel.lege(ANNA, 4, "Erde", 2, false, 0L);
        assertEquals(2, handel.posten(ANNA).getFirst().menge());

        handel.lege(ANNA, 4, "Sand", 64, false, 0L);
        assertEquals(List.of(new Posten<>(4, 1, "Sand")), handel.posten(ANNA));
        handel.lege(ANNA, 4, "Sand", 64, true, 0L);
        assertEquals(List.of(new Posten<>(4, 64, "Sand")), handel.posten(ANNA));
    }

    @Test
    @DisplayName("Mehr Posten als Faecher gehen nicht, einen vorhandenen aendern schon")
    void voll() {
        for (int platz = 0; platz < Spielerhandel.FAECHER; platz++) {
            assertEquals(Bescheid.GEAENDERT, handel.lege(ANNA, platz, "Erde", 64, false, 0L));
        }
        assertEquals(Bescheid.VOLL, handel.lege(ANNA, 30, "Erde", 64, false, 0L));
        assertEquals(Bescheid.GEAENDERT, handel.lege(ANNA, 0, "Erde", 64, true, 0L));
        assertEquals(Bescheid.GEAENDERT, handel.lege(BEN, 30, "Erde", 64, true, 0L));
    }

    @Test
    @DisplayName("Die Mark bleibt zwischen null und dem Guthaben, auch bei riesigen Tasten")
    void mark() {
        handel.mark(ANNA, Long.MAX_VALUE, 0L);
        assertEquals(100L, handel.mark(ANNA));
        handel.mark(ANNA, 1L, 0L);
        assertEquals(100L, handel.mark(ANNA));
        handel.mark(ANNA, -30L, 0L);
        assertEquals(70L, handel.mark(ANNA));
        handel.mark(ANNA, Long.MIN_VALUE, 0L);
        assertEquals(0L, handel.mark(ANNA));
        handel.mark(BEN, 60L, 0L);
        assertEquals(50L, handel.mark(BEN), "das eigene Guthaben und nicht das des anderen");
    }

    @Test
    @DisplayName("Ohne Geldstand gibt es keine Mark, Ware schon")
    void ohneKasse() {
        Spielerhandel<String> ohne =
                new Spielerhandel<>(ANNA, BEN, Optional.empty(), 3, SPERRE, 0L);

        assertFalse(ohne.mitMark());
        assertEquals(Bescheid.UNVERAENDERT, ohne.mark(ANNA, 1L, 0L));
        assertEquals(Bescheid.GEAENDERT, ohne.lege(ANNA, 4, "Erde", 1, true, 0L));
    }

    @Test
    @DisplayName("Ein Geschenk geht, zwei leere Seiten nicht")
    void leer() {
        assertEquals(Bescheid.BEIDE_LEER, handel.bestaetige(ANNA, FREI));
        assertFalse(handel.bestaetigt(ANNA));
        handel.mark(BEN, 1L, 0L);
        assertEquals(Bescheid.BESTAETIGT, handel.bestaetige(ANNA, FREI));
    }

    @Test
    @DisplayName("Wieder offen heisst: neu zustimmen, und die Sperre laeuft neu")
    void wiederOffen() {
        handel.mark(BEN, 1L, 0L);
        assertThrows(IllegalStateException.class, () -> handel.oeffneWieder(FREI));
        handel.bestaetige(ANNA, FREI);
        handel.bestaetige(BEN, FREI);

        handel.oeffneWieder(FREI);

        assertEquals(Zustand.OFFEN, handel.zustand());
        assertFalse(handel.bestaetigt(ANNA));
        assertFalse(handel.bestaetigt(BEN));
        assertEquals(Bescheid.ZU_FRUEH, handel.bestaetige(ANNA, FREI));
    }

    @Test
    @DisplayName("Schliessen gilt einmal, und danach geht nichts mehr")
    void schliessen() {
        handel.mark(BEN, 1L, 0L);

        assertTrue(handel.schliesse());
        assertFalse(handel.schliesse());
        assertEquals(Bescheid.NICHT_OFFEN, handel.bestaetige(ANNA, FREI));
        assertThrows(IllegalStateException.class, () -> handel.oeffneWieder(FREI));
    }

    @Test
    @DisplayName("Nur die zwei handeln")
    void fremde() {
        UUID fremd = new UUID(0L, 3L);

        assertEquals(BEN, handel.andere(ANNA));
        assertEquals(ANNA, handel.andere(BEN));
        assertThrows(IllegalArgumentException.class, () -> handel.mark(fremd, 1L, 0L));
        assertThrows(IllegalArgumentException.class, () -> new Spielerhandel<String>(ANNA, ANNA,
                Optional.empty(), 3, SPERRE, 0L));
    }
}
