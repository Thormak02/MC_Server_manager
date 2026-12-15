package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die reinen Entscheidungen der Pflanzenwache [13.12.2026, R49 Bahn E, Plan 2.5]. */
@DisplayName("Pflanzenurteil - halten oder nicht")
class PflanzenurteilTest {

    private static final Set<String> ARTEN = Set.of("sugar_cane", "wheat", "cactus");

    @Test
    @DisplayName("E49-U1: der Kolben haelt bei einer Pflanze, sonst nie")
    void kolben() {
        assertTrue(Pflanzenurteil.kolbenHaelt(List.of("stone", "sugar_cane"), ARTEN));
        assertFalse(Pflanzenurteil.kolbenHaelt(List.of("stone", "dirt", "poppy"), ARTEN));
        assertFalse(Pflanzenurteil.kolbenHaelt(List.of(), ARTEN));
        assertFalse(Pflanzenurteil.kolbenHaelt(null, ARTEN));
        assertFalse(Pflanzenurteil.kolbenHaelt(List.of("wheat"), Set.<String>of()));
    }

    @Test
    @DisplayName("E49-U2: nur Wasser haelt vor einer Pflanze, Lava nie")
    void wasser() {
        assertTrue(Pflanzenurteil.wasserHaelt(true, "wheat", ARTEN));
        assertFalse(Pflanzenurteil.wasserHaelt(false, "wheat", ARTEN));
        assertFalse(Pflanzenurteil.wasserHaelt(true, "stone", ARTEN));
        assertFalse(Pflanzenurteil.wasserHaelt(true, null, ARTEN));
    }

    @Test
    @DisplayName("E49-U3: der Kaktus haelt nur bei Luft -> Kaktus neben festem Block")
    void kaktus() {
        assertTrue(Pflanzenurteil.kaktusHaelt(true, true, true));
        // Giesskanne und Erntesegen: der Block war schon Kaktus (Altersaenderung).
        assertFalse(Pflanzenurteil.kaktusHaelt(false, true, true));
        assertFalse(Pflanzenurteil.kaktusHaelt(true, true, false));
        assertFalse(Pflanzenurteil.kaktusHaelt(true, false, true));
    }

    @Test
    @DisplayName("E49-U4: der Spender haelt nur gegen eine Pflanze, nie gegen Luft und Behaelter")
    void spender() {
        Set<String> mehl = Set.of("bone_meal");
        assertTrue(Pflanzenurteil.spenderHaelt("bone_meal", mehl, false, false));
        assertFalse(Pflanzenurteil.spenderHaelt("bone_meal", mehl, true, false));
        assertFalse(Pflanzenurteil.spenderHaelt("bone_meal", mehl, false, true));
        assertFalse(Pflanzenurteil.spenderHaelt("arrow", mehl, false, false));
        assertFalse(Pflanzenurteil.spenderHaelt(null, mehl, false, false));
    }

    @Test
    @DisplayName("E49-U5: am Bienenstock haelt der Spender mit Schere und Flasche")
    void stock() {
        Set<String> geraet = Set.of("shears", "glass_bottle");
        assertTrue(Pflanzenurteil.stockHaelt("shears", geraet, true));
        assertFalse(Pflanzenurteil.stockHaelt("shears", geraet, false));
        assertFalse(Pflanzenurteil.stockHaelt("bone_meal", geraet, true));
    }

    @Test
    @DisplayName("E49-U6: ein Bauer haelt beim Ernten und Pflanzen, eine Figur nie")
    void wesen() {
        assertTrue(Pflanzenurteil.wesenHaelt("wheat", "air", ARTEN, false));
        assertTrue(Pflanzenurteil.wesenHaelt("air", "wheat", ARTEN, false));
        assertFalse(Pflanzenurteil.wesenHaelt("wheat", "air", ARTEN, true));
        assertFalse(Pflanzenurteil.wesenHaelt("farmland", "dirt", ARTEN, false));
    }

    @Test
    @DisplayName("E49-U7: nur ein Spender-Pfeil haelt, ein Spielerpfeil geht durch")
    void pfeil() {
        Set<String> chorus = Set.of("chorus_flower");
        assertTrue(Pflanzenurteil.pfeilHaelt(true, "chorus_flower", chorus));
        assertFalse(Pflanzenurteil.pfeilHaelt(false, "chorus_flower", chorus));
        assertFalse(Pflanzenurteil.pfeilHaelt(true, "stone", chorus));
    }

    @Test
    @DisplayName("E49-U8: der Nachbruch faellt ohne Drop, ausser die Spur deckt ihn")
    void zerfall() {
        assertTrue(Pflanzenurteil.zerfallOhneDrop("sugar_cane", ARTEN, false));
        assertFalse(Pflanzenurteil.zerfallOhneDrop("sugar_cane", ARTEN, true));
        assertFalse(Pflanzenurteil.zerfallOhneDrop("poppy", ARTEN, false));
    }

    @Test
    @DisplayName("E49-U9: ein Kolben- oder Wasserbruch faellt ohne Drop, ein anderer Bruch nie")
    void bruch() {
        assertTrue(Pflanzenurteil.bruchOhneDrop("wheat", ARTEN, true));
        assertFalse(Pflanzenurteil.bruchOhneDrop("wheat", ARTEN, false));
        assertFalse(Pflanzenurteil.bruchOhneDrop("poppy", ARTEN, true));
    }

    @Test
    @DisplayName("E49-U10: der Bauhinweis kommt fuer Maschinen und hoechstens je Intervall")
    void bauhinweis() {
        Set<String> maschinen = Set.of("piston", "observer");
        assertTrue(Pflanzenurteil.bauhinweisBlock("piston", maschinen));
        assertFalse(Pflanzenurteil.bauhinweisBlock("stone", maschinen));
        assertFalse(Pflanzenurteil.bauhinweisBlock(null, maschinen));
        assertTrue(Pflanzenurteil.bauhinweisFaellig(null, 1_000L, 30));
        assertFalse(Pflanzenurteil.bauhinweisFaellig(0L, 29 * 60_000L, 30));
        assertTrue(Pflanzenurteil.bauhinweisFaellig(0L, 30 * 60_000L, 30));
    }
}
