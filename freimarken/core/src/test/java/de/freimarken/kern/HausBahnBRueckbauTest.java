package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Der Kern des Rueckbau-Journals [09.12.2026, B8 Block 1]: erster Ursprung je Ort, nur das
 * eigene Haus, und ein Rueckbauplan, der jeden Ort zuruecksetzt und den Mieterblock als
 * Gut nennt. Bauen im Haus ist noch AUS - hier gibt es keine Spielwirkung.
 */
class HausBahnBRueckbauTest {

    private static final Instant WANN = Instant.parse("2026-12-09T14:30:00Z");

    private static Haus.Punkt p(int x, int y, int z) {
        return new Haus.Punkt(x, y, z);
    }

    @Nested
    @DisplayName("Haelt den Rueckbauvertrag ein (Arbeitsspeicher)")
    class Vertrag extends RueckbauVertrag {
        @Override
        protected Rueckbauablage ablage() {
            return new SpeicherRueckbau();
        }
    }

    @Test
    @DisplayName("31nr - Journal: zweite und dritte Aenderung am selben Ort merken nichts, der erste Ursprung bleibt")
    void nurBeimErstenMal() {
        Rueckbaujournal journal = new Rueckbaujournal();
        Haus.Punkt ort = p(-210, -60, 35);

        assertTrue(journal.merke("anker", ort, "minecraft:stone"));
        assertFalse(journal.merke("anker", ort, "minecraft:air"));
        assertFalse(journal.merke("anker", ort, "minecraft:oak_planks"));

        assertEquals(Optional.of("minecraft:stone"), journal.ursprung("anker", ort));
        assertEquals(List.of(ort), journal.orte("anker"));
    }

    @Test
    @DisplayName("31ns - Journal: orte(haus) nennt nur das eigene Haus, sortiert nach y, x, z")
    void nurEigenesHaus() {
        Rueckbaujournal journal = new Rueckbaujournal();
        journal.merke("anker", p(4, -58, 0), "minecraft:air");
        journal.merke("kate", p(9, -60, 9), "minecraft:air");
        journal.merke("anker", p(-1, -60, 7), "minecraft:air");
        journal.merke("anker", p(-1, -60, 3), "minecraft:air");
        // Derselbe Ort in einem anderen Haus ist ein anderer Eintrag.
        journal.merke("kate", p(4, -58, 0), "minecraft:stone");

        assertEquals(List.of(p(-1, -60, 3), p(-1, -60, 7), p(4, -58, 0)),
                journal.orte("anker"));
        assertEquals(List.of(p(9, -60, 9), p(4, -58, 0)), journal.orte("kate"));
        assertEquals(List.of(), journal.orte("muehle"));
        assertEquals(Optional.of("minecraft:air"), journal.ursprung("anker", p(4, -58, 0)));
        assertEquals(Optional.of("minecraft:stone"), journal.ursprung("kate", p(4, -58, 0)));
    }

    @Test
    @DisplayName("31nt - Rueckbauplan: jeder Ort zurueck auf den Ursprung; Mieterblock ist Gut (auch auf Luft-Ursprung), Luft ist keins")
    void rueckbauplan() {
        Rueckbaujournal journal = new Rueckbaujournal();
        // Die vier Faelle der Rechnung im Kopf von Rueckbaujournal, je an eigenem Ort.
        Haus.Punkt luftZuBrett = p(0, -60, 0);
        Haus.Punkt steinZuBrett = p(1, -60, 0);
        Haus.Punkt steinZuStein = p(2, -60, 0);
        Haus.Punkt steinZuLuft = p(3, -60, 0);
        Haus.Punkt luftZuLuft = p(4, -60, 0);
        journal.merke("anker", luftZuBrett, "minecraft:air");
        journal.merke("anker", steinZuBrett, "minecraft:stone");
        journal.merke("anker", steinZuStein, "minecraft:stone");
        journal.merke("anker", steinZuLuft, "minecraft:stone");
        journal.merke("anker", luftZuLuft, "minecraft:cave_air");
        journal.merke("kate", p(9, -60, 9), "minecraft:air");
        Map<Haus.Punkt, String> welt = Map.of(
                luftZuBrett, "minecraft:oak_planks",
                steinZuBrett, "minecraft:spruce_planks",
                steinZuStein, "minecraft:stone",
                steinZuLuft, "minecraft:air",
                p(9, -60, 9), "minecraft:glass");

        List<Rueckbaujournal.Schritt> plan = journal.rueckbauplan("anker", welt::get);

        assertEquals(List.of(
                new Rueckbaujournal.Schritt(luftZuBrett, "minecraft:air",
                        Optional.of("minecraft:oak_planks")),
                new Rueckbaujournal.Schritt(steinZuBrett, "minecraft:stone",
                        Optional.of("minecraft:spruce_planks")),
                new Rueckbaujournal.Schritt(steinZuStein, "minecraft:stone",
                        Optional.of("minecraft:stone")),
                new Rueckbaujournal.Schritt(steinZuLuft, "minecraft:stone", Optional.empty()),
                new Rueckbaujournal.Schritt(luftZuLuft, "minecraft:cave_air",
                        Optional.empty())), plan, "nur anker, jeder Ort, in Reihenfolge");
        assertEquals(1, journal.rueckbauplan("kate", welt::get).size());
        assertEquals(List.of(), journal.rueckbauplan("muehle", welt::get));
    }

    @Test
    @DisplayName("31nu - Journal: Luft erkennen; aus gespeicherten Zeilen laden (erste Zeile gilt); vergiss; Grenzen")
    void luftLadenVergessen() {
        assertTrue(Rueckbaujournal.istLuft("minecraft:air"));
        assertTrue(Rueckbaujournal.istLuft("cave_air"));
        assertTrue(Rueckbaujournal.istLuft("minecraft:void_air"));
        assertTrue(Rueckbaujournal.istLuft(null));
        assertTrue(Rueckbaujournal.istLuft(""));
        assertFalse(Rueckbaujournal.istLuft("minecraft:airship"));
        assertFalse(Rueckbaujournal.istLuft("minecraft:stone"));
        assertFalse(Rueckbaujournal.istLuft("minecraft:oak_stairs[facing=east]"));

        Rueckbaujournal journal = Rueckbaujournal.aus(List.of(
                new Rueckbaueintrag("anker", p(1, 2, 3), "minecraft:stone", WANN),
                new Rueckbaueintrag("anker", p(1, 2, 3), "minecraft:glass", WANN),
                new Rueckbaueintrag("kate", p(1, 2, 3), "minecraft:dirt", WANN)));
        assertEquals(Optional.of("minecraft:stone"), journal.ursprung("anker", p(1, 2, 3)));
        assertFalse(journal.merke("anker", p(1, 2, 3), "minecraft:air"),
                "geladen zaehlt als schon gemerkt");

        assertTrue(journal.vergiss("anker", p(1, 2, 3)));
        assertFalse(journal.vergiss("anker", p(1, 2, 3)));
        assertEquals(List.of(), journal.orte("anker"));
        assertEquals(List.of(p(1, 2, 3)), journal.orte("kate"), "das andere Haus bleibt");
        assertTrue(journal.merke("anker", p(1, 2, 3), "minecraft:oak_planks"),
                "nach dem Rueckbau merkt der Ort neu");

        assertThrows(IllegalArgumentException.class,
                () -> journal.merke("anker", p(0, 0, 0), ""));
        assertThrows(IllegalArgumentException.class,
                () -> journal.merke("anker", null, "minecraft:air"));
        assertThrows(IllegalArgumentException.class,
                () -> journal.merke("h".repeat(33), p(0, 0, 0), "minecraft:air"));
        assertThrows(IllegalArgumentException.class,
                () -> journal.rueckbauplan("anker", null));
    }
}
