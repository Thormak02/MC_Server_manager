package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Gegnerwerte.Ortsregel;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Minibosse Rest B [13.12.2026, G47]: die Rechnungen der Einzelfaehigkeiten, Ortsregel im Takt. */
@DisplayName("Gegner Rest B (Bahn G47)")
class GegnerBahnG47Test {

    private static final double EPS = 1e-9;

    @Test
    @DisplayName("47g-1 Schwaeche: nur die genannten Ursachen mal Prozent, Grenze 0..1000 %")
    void schwaeche() {
        Set<String> feuer = Set.of("fire", "fire_tick", "lava");
        assertEquals(15.0, Bausteinrechnung.schwaeche(10.0, "fire", feuer, 150), EPS);
        assertEquals(15.0, Bausteinrechnung.schwaeche(10.0, "FIRE_TICK", feuer, 150), EPS);
        assertEquals(10.0, Bausteinrechnung.schwaeche(10.0, "entity_attack", feuer, 150), EPS);
        assertEquals(10.0, Bausteinrechnung.schwaeche(10.0, null, feuer, 150), EPS);
        assertEquals(10.0, Bausteinrechnung.schwaeche(10.0, "fire", null, 150), EPS);
        assertEquals(100.0, Bausteinrechnung.schwaeche(10.0, "fire", feuer, 5000), EPS);
        assertEquals(0.0, Bausteinrechnung.schwaeche(10.0, "fire", feuer, -20), EPS);
    }

    @Test
    @DisplayName("47g-2 Rueckschlag: Grund mal Prozent (6 x 200 % = 12), nie die 1000 von Vanilla")
    void rueckschlag() {
        assertEquals(12.0, Bausteinrechnung.rueckschlag(6.0, 200), EPS);
        assertEquals(6.0, Bausteinrechnung.rueckschlag(6.0, 100), EPS);
        assertEquals(60.0, Bausteinrechnung.rueckschlag(6.0, 99_999), EPS);
        assertEquals(0.0, Bausteinrechnung.rueckschlag(-3.0, 200), EPS);
    }

    @Test
    @DisplayName("47g-3 Knall: voll in der Mitte, linear bis 0 am Rand, draussen nichts")
    void knall() {
        assertEquals(8.0, Bausteinrechnung.knall(8.0, 4.0, 0.0), EPS);
        assertEquals(4.0, Bausteinrechnung.knall(8.0, 4.0, 2.0), EPS);
        assertEquals(0.0, Bausteinrechnung.knall(8.0, 4.0, 4.0), EPS);
        assertEquals(0.0, Bausteinrechnung.knall(8.0, 4.0, 9.0), EPS);
        assertEquals(0.0, Bausteinrechnung.knall(8.0, 0.0, 0.0), EPS);
        assertEquals(0.0, Bausteinrechnung.knall(-1.0, 4.0, 0.0), EPS);
    }

    @Test
    @DisplayName("47g-4 Unsichtbar: solange niemand naeher als der Abstand ist")
    void verborgen() {
        assertTrue(Bausteinrechnung.verborgen(-1.0, 6.0), "niemand in Reichweite");
        assertTrue(Bausteinrechnung.verborgen(6.5, 6.0));
        assertFalse(Bausteinrechnung.verborgen(6.0, 6.0), "genau am Abstand: sichtbar");
        assertFalse(Bausteinrechnung.verborgen(2.0, 6.0));
    }

    @Test
    @DisplayName("47g-5 Wachreichweite: groesste Reichweite der Takt-Bausteine, mindestens 16")
    void wachReichweite() {
        Gegnerwerte.Baustein nah = new Gegnerwerte.Baustein("abstand", "flucht",
                Map.of("reichweite", 5));
        Gegnerwerte.Baustein weit = new Gegnerwerte.Baustein("schatten", "unsichtbar",
                Map.of("reichweite", 64));
        Gegnerwerte.Baustein ohne = new Gegnerwerte.Baustein("stampf", "kreis", Map.of());
        assertEquals(16, Bausteinrechnung.wachReichweite(List.of()));
        assertEquals(16, Bausteinrechnung.wachReichweite(List.of(nah)));
        assertEquals(16, Bausteinrechnung.wachReichweite(List.of(ohne)), "Vorgabe der Zeile 16");
        assertEquals(64, Bausteinrechnung.wachReichweite(List.of(nah, weit)));
    }

    private static Gegnerort.Lage lage(BiFunction<Integer, Integer, Optional<Einheit>> einheit,
                                       boolean meer, boolean frieden) {
        return new Gegnerort.Lage() {
            @Override
            public Optional<Einheit> einheit(int x, int z) {
                return einheit.apply(x, z);
            }

            @Override
            public boolean ganzGebaut() {
                return false;
            }

            @Override
            public boolean imFrieden() {
                return frieden;
            }

            @Override
            public boolean istEigen(Einheit e, UUID spieler, int x, int z) {
                throw new AssertionError("Im Takt wird nicht nach dem Eigentum gefragt");
            }

            @Override
            public boolean offenesMeer(int x, int z) {
                return meer;
            }
        };
    }

    @Test
    @DisplayName("47g-6 Ortsregel im Takt OFFEN/MEER: der Punkt, an dem er GERADE steht")
    void bleibtOffenUndMeer() {
        Einheit grund = new Einheit("grundstueck", 7);
        // Zwischen den neun Pruefpunkten des Erscheinens liegt ein Grundstueck (x 10..12).
        Gegnerort.Lage luecke = lage((x, z) -> x >= 10 && x <= 12 ? Optional.of(grund)
                : Optional.empty(), false, false);
        assertTrue(Gegnerort.erlaubt(luecke, 0, 0, 24, Ortsregel.OFFEN, null),
                "die neun Punkte sehen das Grundstueck nicht");
        assertTrue(Gegnerort.bleibt(luecke, 0, 0, 5, 0, Ortsregel.OFFEN));
        assertFalse(Gegnerort.bleibt(luecke, 0, 0, 11, 0, Ortsregel.OFFEN),
                "im Takt faellt es auf");
        Gegnerort.Lage meer = lage((x, z) -> Optional.empty(), true, false);
        Gegnerort.Lage land = lage((x, z) -> Optional.empty(), false, false);
        assertTrue(Gegnerort.bleibt(meer, 0, 0, 3, 3, Ortsregel.MEER));
        assertFalse(Gegnerort.bleibt(land, 0, 0, 3, 3, Ortsregel.MEER));
        assertFalse(Gegnerort.bleibt(lage((x, z) -> Optional.empty(), false, true), 0, 0, 1, 1,
                Ortsregel.OFFEN), "Frieden");
    }

    @Test
    @DisplayName("47g-7 Ortsregel im Takt EIGENE EINHEIT: dieselbe Einheit wie der Kampfort; Stoerung = nein")
    void bleibtEigeneEinheit() {
        Einheit insel = new Einheit("wolke", 3);
        Einheit fremd = new Einheit("wolke", 4);
        Gegnerort.Lage zwei = lage((x, z) -> x > 50 ? Optional.of(fremd)
                : x < -50 ? Optional.empty() : Optional.of(insel), false, false);
        assertTrue(Gegnerort.bleibt(zwei, 0, 0, 20, 0, Ortsregel.EIGENE_EINHEIT));
        assertFalse(Gegnerort.bleibt(zwei, 0, 0, 60, 0, Ortsregel.EIGENE_EINHEIT),
                "fremde Insel");
        assertFalse(Gegnerort.bleibt(zwei, 0, 0, -60, 0, Ortsregel.EIGENE_EINHEIT), "Leere");
        Gegnerort.Lage stoerung = lage((x, z) -> {
            throw new IllegalStateException("Ablage gestoert");
        }, true, false);
        for (Ortsregel r : Ortsregel.values()) {
            assertFalse(Gegnerort.bleibt(stoerung, 0, 0, 1, 1, r), r.name());
            assertFalse(Gegnerort.bleibt(null, 0, 0, 1, 1, r), "ohne Lage " + r.name());
        }
        assertFalse(Gegnerort.bleibt(zwei, 0, 0, 1, 1, null));
    }
}
