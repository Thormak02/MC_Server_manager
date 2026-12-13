package de.freimarken.kern;

import static de.freimarken.kern.Rasterplan.Feld.MAUER;
import static de.freimarken.kern.Rasterplan.Feld.PARZELLE;
import static de.freimarken.kern.Rasterplan.Feld.WEG;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * [43d] Die Parzelle als Rechteck: 24 x 32, Weg 7 [Nutzerentscheid 12.12.2026].
 *
 * <p>Ein quadratischer Plan kann eine Verwechslung von X und Z nie zeigen - darum hier jede
 * Achse fuer sich, mit Stellen, die nur auf EINER Achse Bauland sind.
 */
class RechteckrasterTest {

    private final Rasterplan plan = Rasterplan.vorgabe();

    @Test
    @DisplayName("Vorgabe 24 x 32, Weg 7: Weiten 31 und 39, Flaeche 768")
    void masze() {
        assertEquals(24, plan.parzellenBreite());
        assertEquals(32, plan.parzellenTiefe());
        assertEquals(7, plan.wegBreite());
        assertEquals(31, plan.rasterWeiteX());
        assertEquals(39, plan.rasterWeiteZ());
        assertEquals(768L, plan.flaeche());
    }

    @Test
    @DisplayName("X und Z sind nicht vertauscht")
    void achsenGetrennt() {
        assertEquals(PARZELLE, plan.feldBei(23, 31));
        assertEquals(MAUER, plan.feldBei(24, 0));
        assertEquals(WEG, plan.feldBei(25, 0));
        assertEquals(MAUER, plan.feldBei(30, 0));
        assertEquals(PARZELLE, plan.feldBei(31, 0));
        // z = 24..31 ist auf Z noch Bauland, auf X waere es schon Mauer und Weg.
        assertEquals(PARZELLE, plan.feldBei(0, 24));
        assertEquals(PARZELLE, plan.feldBei(0, 30));
        assertEquals(MAUER, plan.feldBei(0, 32));
        assertEquals(WEG, plan.feldBei(0, 33));
        assertEquals(MAUER, plan.feldBei(0, 38));
        assertEquals(PARZELLE, plan.feldBei(0, 39));
        assertEquals(WEG, plan.feldBei(26, 34), "Kreuzung: der Weg gewinnt");
    }

    @Test
    @DisplayName("Nummern, Ursprung und Mitte je Achse")
    void nummern() {
        assertEquals(0, plan.parzelleX(30));
        assertEquals(1, plan.parzelleX(31));
        assertEquals(0, plan.parzelleZ(38));
        assertEquals(1, plan.parzelleZ(39));
        assertEquals(-1, plan.parzelleX(-1));
        assertEquals(-1, plan.parzelleZ(-39));
        assertEquals(-2, plan.parzelleZ(-40));
        assertEquals(31, plan.ursprungX(1));
        assertEquals(39, plan.ursprungZ(1));
        assertEquals(12, plan.mitteX(0));
        assertEquals(16, plan.mitteZ(0));
        assertTrue(plan.zwischenZellenX(24));
        assertFalse(plan.zwischenZellenZ(24));
        assertTrue(plan.zwischenZellenZ(32));
    }

    @Test
    @DisplayName("Innen nur, wenn alle anliegenden Zellen dazugehoeren - je Achse")
    void imInneren() {
        Rasterplan.ZellenPruefung zweiAufX = (x, z) -> z == 0 && (x == 0 || x == 1);
        assertTrue(plan.imInneren(27, plan.mitteZ(0), zweiAufX), "Band zwischen 0/0 und 1/0");
        assertFalse(plan.imInneren(plan.mitteX(0), 35, zweiAufX), "Band zu 0/1 gehoert nicht");
        Rasterplan.ZellenPruefung zweiAufZ = (x, z) -> x == 0 && (z == 0 || z == 1);
        assertTrue(plan.imInneren(plan.mitteX(0), 35, zweiAufZ));
        assertFalse(plan.imInneren(27, plan.mitteZ(0), zweiAufZ));
    }

    @Test
    @DisplayName("Kante 3000: 96 x 76 Zellen, Grenze 2983, nur ganze Parzellen innen")
    void grenze3000() {
        Stadtgrenze g = Stadtgrenze.ausKante(plan, 3000);
        assertEquals(96, g.zellenX());
        assertEquals(76, g.zellenZ());
        assertEquals(2983.0, g.kante());
        assertEquals(-3.5, g.mitte());
        assertEquals(-48, g.vonX());
        assertEquals(47, g.bisX());
        assertEquals(-38, g.vonZ());
        assertEquals(37, g.bisZ());
        assertEquals(7296L, g.parzellenZahl());
        assertEquals(-1495, g.kleinsterBlock());
        assertEquals(1487, g.groessterBlock());
        // X: die Grenze faellt genau auf die Aussenkante des Rings.
        assertEquals(g.kleinsterBlock(), plan.ursprungX(g.vonX()) - plan.wegBreite());
        assertEquals(g.groessterBlock(), plan.ursprungX(g.bisX()) + plan.rasterWeiteX() - 1);
        // Z: jede vergebbare Parzelle samt Ring liegt ganz innen.
        assertTrue(plan.ursprungZ(g.vonZ()) - plan.wegBreite() >= g.kleinsterBlock());
        assertTrue(plan.ursprungZ(g.bisZ()) + plan.rasterWeiteZ() - 1 <= g.groessterBlock());
        // Die naechste Zelle auf Z passt nicht mehr ganz hinein und wird nicht vergeben.
        assertTrue(plan.ursprungZ(g.bisZ() + 1) + plan.rasterWeiteZ() - 1 > g.groessterBlock());
        assertFalse(g.enthaeltParzelle(0, g.bisZ() + 1));
        assertTrue(g.enthaeltParzelle(g.bisX(), g.bisZ()));
        assertTrue(g.enthaelt(plan.mitteX(0), plan.mitteZ(0)));
    }

    @Test
    @DisplayName("Kante 2425 (2418 n + 7) landet auf beiden Achsen auf dem Ring")
    void grenzeOhneRest() {
        Stadtgrenze g = Stadtgrenze.ausKante(plan, 2425);
        assertEquals(78, g.zellenX());
        assertEquals(62, g.zellenZ());
        assertEquals(2425.0, g.kante());
        assertEquals(g.kleinsterBlock(), plan.ursprungZ(g.vonZ()) - plan.wegBreite());
        assertEquals(g.groessterBlock(), plan.ursprungZ(g.bisZ()) + plan.rasterWeiteZ() - 1);
    }

    @Test
    @DisplayName("Mindestkante: zwei Zellen auf der weiteren Achse")
    void mindestKante() {
        assertEquals(2 * 39 + 7, Stadtgrenze.mindestKante(plan));
    }

    @Test
    @DisplayName("Grenzen.imRaster mit Rechteck")
    void grenzenRechteck() {
        Grenzen.Grenze r = Grenzen.imRaster(Grenzen.Art.PARZELLE, 31, 39, 24, 32, -1, 2,
                null, null);
        assertEquals(-31, r.vonX());
        assertEquals(-8, r.bisX());
        assertEquals(78, r.vonZ());
        assertEquals(109, r.bisZ());
    }
}
