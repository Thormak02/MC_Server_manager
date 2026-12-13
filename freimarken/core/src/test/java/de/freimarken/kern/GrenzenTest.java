package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Grenzfrage des Vermesserstabs [J6] - je Grundstuecksart das Rechteck. */
class GrenzenTest {

    private static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");

    @Test
    @DisplayName("Markstadt-Parzelle: Rasterplan, auch bei negativen Nummern")
    void parzelle() {
        Rasterplan plan = Rasterplan.alt();
        for (int[] stelle : new int[][] {{5, 7}, {-1, -1}, {-300, 450}}) {
            int x = stelle[0];
            int z = stelle[1];
            Grenzen.Grenze g = Grenzen.imRaster(Grenzen.Art.PARZELLE, plan.rasterWeiteX(),
                    plan.rasterWeiteZ(), plan.parzellenBreite(), plan.parzellenTiefe(),
                    plan.parzelleX(x), plan.parzelleZ(z), A, null);
            assertEquals(plan.ursprungX(plan.parzelleX(x)), g.vonX());
            assertEquals(plan.ursprungZ(plan.parzelleZ(z)), g.vonZ());
            assertEquals(plan.parzellenBreite(), g.bisX() - g.vonX() + 1);
            assertEquals(plan.parzellenTiefe(), g.bisZ() - g.vonZ() + 1);
            // Jede Stelle INNERHALB des Rechtecks liegt laut Plan auf Bauland.
            assertEquals(Rasterplan.Feld.PARZELLE, plan.feldBei(g.vonX(), g.vonZ()));
            assertEquals(Rasterplan.Feld.PARZELLE, plan.feldBei(g.bisX(), g.bisZ()));
            assertTrue(plan.feldBei(g.bisX() + 1, g.vonZ()) != Rasterplan.Feld.PARZELLE,
                    "dahinter Mauer oder Weg");
        }
    }

    @Test
    @DisplayName("Insel/Wolke/Freistadt: Feldrechnung, Kante statt Rasterweite")
    void feld() {
        Grenzen.Grenze g = Grenzen.imRaster(Grenzen.Art.INSEL, 256, 128, -2, 3, null, null);
        assertEquals(-512, g.vonX());
        assertEquals(-512 + 127, g.bisX());
        assertEquals(768, g.vonZ());
        assertEquals(768 + 127, g.bisZ());
        assertTrue(g.frei());
        assertTrue(g.enthaelt(-512, 768) && g.enthaelt(-385, 895));
        assertFalse(g.enthaelt(-384, 800), "das Meer gehoert nicht dazu");
        assertThrows(IllegalArgumentException.class,
                () -> Grenzen.imRaster(Grenzen.Art.WOLKE, 100, 101, 0, 0, null, null));
    }

    @Test
    @DisplayName("Grundstueck aus Zellen, Ladeneinheit aus ihrem Quader")
    void zellenUndLaden() {
        Grenzen.Grenze g = Grenzen.ausZellen(new Zellquader(-2, 1, 0, 3), 16, A);
        assertEquals(Grenzen.Art.GRUNDSTUECK, g.art());
        assertEquals(-32, g.vonX());
        assertEquals(15, g.bisX());
        assertEquals(16, g.vonZ());
        assertEquals(63, g.bisZ());
        assertEquals(A, g.besitzer());
        Ladeneinheit e = new Ladeneinheit("stand-1", new Quader(-10, -60, 4, -6, -57, 8),
                -8, -60, 6);
        Grenzen.Grenze l = Grenzen.ausLaden(e, null);
        assertEquals(Grenzen.Art.LADEN, l.art());
        assertEquals(-10, l.vonX());
        assertEquals(-6, l.bisX());
        assertEquals(4, l.vonZ());
        assertEquals(8, l.bisZ());
        assertEquals("stand-1", l.name());
        assertTrue(l.frei());
    }

    @Test
    @DisplayName("am: die erste zustaendige Frage gilt, die spaeteren werden nicht gefragt")
    void reihenfolge() {
        List<String> gefragt = new ArrayList<>();
        Grenzen.Grenze laden = new Grenzen.Grenze(Grenzen.Art.LADEN, 0, 0, 3, 3, A, "x");
        Grenzen.Grenze parzelle = new Grenzen.Grenze(Grenzen.Art.PARZELLE, 0, 0, 9, 9, null,
                null);
        Grenzen.Frage leer = (x, y, z) -> {
            gefragt.add("leer");
            return Optional.empty();
        };
        Grenzen.Frage l = (x, y, z) -> {
            gefragt.add("laden");
            return Optional.of(laden);
        };
        Grenzen.Frage p = (x, y, z) -> {
            gefragt.add("buch");
            return Optional.of(parzelle);
        };
        assertEquals(Optional.of(laden), Grenzen.am(java.util.Arrays.asList(leer, null, l, p),
                1, 2, 3));
        assertEquals(List.of("leer", "laden"), gefragt, "das Buch nach dem Laden ungefragt");
        assertEquals(Optional.of(parzelle), Grenzen.am(List.of(leer, p), 1, 2, 3));
        assertEquals(Optional.empty(), Grenzen.am(List.of(leer), 1, 2, 3));
        // Eine Stoerung fliegt hinaus - "frei" waere erfunden.
        Grenzen.Frage kaputt = (x, y, z) -> {
            throw new IllegalStateException("Datenbankfehler");
        };
        assertThrows(IllegalStateException.class, () -> Grenzen.am(List.of(kaputt, p), 0, 0, 0));
    }

    @Test
    @DisplayName("Rahmen: hoechstens so viele Punkte je Seite")
    void schritt() {
        assertEquals(1, Grenzen.schritt(0, 15, 48));
        assertEquals(3, Grenzen.schritt(0, 127, 48));
        assertTrue((127 + 1) / Grenzen.schritt(0, 127, 48) <= 48);
        assertEquals(1, Grenzen.schritt(5, 5, 48));
    }
}
