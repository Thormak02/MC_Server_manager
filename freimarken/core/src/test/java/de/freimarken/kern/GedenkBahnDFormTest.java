package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Vorlagenschluessel einer Statue ist geformt [09.12.2026, D14, Pruefer 13 Befund 4]. */
class GedenkBahnDFormTest {

    private static Gedenkwerte mit(String vorlage) {
        return new Gedenkwerte(true, 1L, true, false, List.of(), 2L, List.of("s1"),
                List.of(vorlage));
    }

    @Test
    @DisplayName("31na-46 - Vorlagenschluessel nur [a-z0-9_-], 1 bis 32 Zeichen; nie ein Pfad")
    void vorlagenschluessel() {
        assertEquals(List.of("statue_wilhelm_seefahrer"),
                mit("statue_wilhelm_seefahrer").vorlagen());
        assertEquals(1, mit("a".repeat(32)).vorlagen().get(0).length() / 32);
        for (String falsch : List.of("../geheim", "statue.nbt", "a/b", "Gross", "", "a".repeat(33),
                "statue wilhelm")) {
            assertThrows(IllegalArgumentException.class, () -> mit(falsch), falsch);
        }
    }
}
