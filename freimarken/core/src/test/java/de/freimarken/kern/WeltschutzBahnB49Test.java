package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * R49 Bahn B - die Ortsregel der Gegner lernt die Hochwald-Sicherungen, und der Dienst
 * "fremder Besitz im Rechteck" fuer die Ueberfaelle (Bahn G).
 */
@DisplayName("R49 Bahn B: Gegnerort mit Sicherungen und fremder Besitz im Rechteck")
class WeltschutzBahnB49Test {

    private static final UUID ANNA = new UUID(0L, 1L);
    private static final UUID BERT = new UUID(0L, 2L);

    /** Ein Hochwald im Feldraster: Felder (fx/fz) gehoeren je einem Spieler. */
    private static final class Raster implements Gegnerort.Lage {
        final int kante;
        final Map<String, UUID> felder = new HashMap<>();
        final Map<String, Long> nummern = new HashMap<>();
        boolean gestoert;
        boolean ganzGebaut;
        boolean frieden;
        int gefragt;

        Raster(int kante) {
            this.kante = kante;
        }

        Raster sichere(int fx, int fz, UUID wem) {
            felder.put(fx + "/" + fz, wem);
            nummern.put(fx + "/" + fz, (long) nummern.size() + 1);
            return this;
        }

        private String feld(int x, int z) {
            return Math.floorDiv(x, kante) + "/" + Math.floorDiv(z, kante);
        }

        @Override
        public Optional<Einheit> einheit(int x, int z) {
            gefragt++;
            if (gestoert) {
                throw new IllegalStateException("Ablage weg");
            }
            Long nummer = nummern.get(feld(x, z));
            return nummer == null ? Optional.empty()
                    : Optional.of(new Einheit("sicherung", nummer));
        }

        @Override
        public boolean ganzGebaut() {
            return ganzGebaut;
        }

        @Override
        public boolean imFrieden() {
            return frieden;
        }

        @Override
        public boolean istEigen(Einheit einheit, UUID spieler, int x, int z) {
            return spieler.equals(felder.get(feld(x, z)));
        }

        @Override
        public boolean offenesMeer(int x, int z) {
            return false;
        }

        @Override
        public int abtastschritt() {
            return kante;
        }
    }

    @Test
    @DisplayName("B49-01 Ohne Einheit im Quadrat ist nichts fremd")
    void leererHochwald() {
        assertFalse(Gegnerort.fremderBesitz(new Raster(16), 0, 0, 112, ANNA));
    }

    @Test
    @DisplayName("B49-02 Ein Feld ZWISCHEN den neun Kreispunkten wird gefunden")
    void feldZwischenDenKreispunkten() {
        // Feld (3/1) = x 48..63, z 16..31: kein Punkt des Kreises (Radius 112) und nicht
        // die Mitte liegt darin - die neun Punkte von erlaubt() saehen es nie.
        Raster hochwald = new Raster(16).sichere(3, 1, BERT);
        for (int[] p : Gegnerort.punkte(0, 0, 112)) {
            assertTrue(hochwald.einheit(p[0], p[1]).isEmpty(), "Kreispunkt im Feld");
        }
        assertTrue(Gegnerort.fremderBesitz(hochwald, 0, 0, 112, ANNA));
    }

    @Test
    @DisplayName("B49-03 Die eigene Sicherung ist nicht fremd - eine fremde daneben schon")
    void eigeneUndFremde() {
        Raster hochwald = new Raster(16).sichere(0, 0, ANNA);
        assertFalse(Gegnerort.fremderBesitz(hochwald, 8, 8, 112, ANNA));
        hochwald.sichere(-7, 6, BERT);
        assertTrue(Gegnerort.fremderBesitz(hochwald, 8, 8, 112, ANNA));
    }

    @Test
    @DisplayName("B49-04 Der Rand zaehlt: ein Feld, das nur die Kante beruehrt, ist drin")
    void randBeruehrt() {
        // Quadrat 0 +- 112 = -112..112; Feld 7 (x 112..127) beruehrt nur die Spalte 112.
        Raster hochwald = new Raster(16).sichere(7, 0, BERT);
        assertTrue(Gegnerort.fremderBesitz(hochwald, 0, 0, 112, ANNA));
        Raster daneben = new Raster(16).sichere(8, 0, BERT);
        assertFalse(Gegnerort.fremderBesitz(daneben, 0, 0, 112, ANNA),
                "Feld 8 beginnt bei 128 - ausserhalb");
    }

    @Test
    @DisplayName("B49-05 Jede Einheit wird nur einmal nach dem Eigentum gefragt")
    void schrittUndAufwand() {
        Raster hochwald = new Raster(16).sichere(0, 0, ANNA);
        Gegnerort.fremderBesitz(hochwald, 0, 0, 112, ANNA);
        // 225 / 16 -> 15 Spalten je Richtung samt Rand: hoechstens 16 x 16 Fragen.
        assertTrue(hochwald.gefragt <= 16 * 16, "gefragt: " + hochwald.gefragt);
    }

    @Test
    @DisplayName("B49-06 Stoerung, kein Spieler, ganz gebaut, Frieden: JA (streng)")
    void strengeRichtung() {
        Raster gestoert = new Raster(16);
        gestoert.gestoert = true;
        assertTrue(Gegnerort.fremderBesitz(gestoert, 0, 0, 112, ANNA));
        assertTrue(Gegnerort.fremderBesitz(new Raster(16), 0, 0, 112, null));
        assertTrue(Gegnerort.fremderBesitz(null, 0, 0, 112, ANNA));
        Raster altfurt = new Raster(16);
        altfurt.ganzGebaut = true;
        assertTrue(Gegnerort.fremderBesitz(altfurt, 0, 0, 112, ANNA));
        Raster frieden = new Raster(16);
        frieden.frieden = true;
        assertTrue(Gegnerort.fremderBesitz(frieden, 0, 0, 112, ANNA));
    }

    @Test
    @DisplayName("B49-07 Der Abtastschritt ab Werk ist 8 - die Vorgabe der Lage")
    void schrittAbWerk() {
        Gegnerort.Lage ohne = new Gegnerort.Lage() {
            @Override
            public Optional<Einheit> einheit(int x, int z) {
                return Optional.empty();
            }

            @Override
            public boolean ganzGebaut() {
                return false;
            }

            @Override
            public boolean imFrieden() {
                return false;
            }

            @Override
            public boolean istEigen(Einheit einheit, UUID spieler, int x, int z) {
                return false;
            }

            @Override
            public boolean offenesMeer(int x, int z) {
                return false;
            }
        };
        assertEquals(8, Gegnerort.SCHRITT);
        assertEquals(Gegnerort.SCHRITT, ohne.abtastschritt());
        assertFalse(Gegnerort.fremderBesitz(ohne, 5, 5, 0, ANNA), "Radius 0: nur die Mitte");
    }

    @Test
    @DisplayName("B49-08 Gegnerort meidet Sicherungen: OFFEN und bleibt sagen nein")
    void gegnerMeidenSicherungen() {
        Raster hochwald = new Raster(16).sichere(1, 0, BERT);
        // Leine 20 um x=0: der Punkt (20/0) liegt in Feld 1.
        assertFalse(Gegnerort.erlaubt(hochwald, 0, 0, 20, Gegnerwerte.Ortsregel.OFFEN, null));
        assertTrue(Gegnerort.erlaubt(hochwald, -100, 0, 20, Gegnerwerte.Ortsregel.OFFEN,
                null));
        assertFalse(Gegnerort.bleibt(hochwald, -100, 0, 20, 5, Gegnerwerte.Ortsregel.OFFEN));
    }
}
