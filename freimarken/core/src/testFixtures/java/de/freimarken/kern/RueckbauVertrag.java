package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Vertrag jeder {@link Rueckbauablage} [09.12.2026, B8] - die fluechtige und die
 * Datenbankfassung bestehen dieselben Proben.
 */
public abstract class RueckbauVertrag {

    /** Ein Zeitpunkt mit Millisekunden, weit weg von jeder Tagesgrenze. */
    protected static final Instant WANN = Instant.parse("2026-12-09T14:30:00.123Z");

    /** Eine frische, leere Ablage. */
    protected abstract Rueckbauablage ablage();

    protected static Haus.Punkt p(int x, int y, int z) {
        return new Haus.Punkt(x, y, z);
    }

    protected static Rueckbaueintrag zeile(String haus, Haus.Punkt ort, String ursprung) {
        return new Rueckbaueintrag(haus, ort, ursprung, WANN);
    }

    @Test
    @DisplayName("31nn - Rueckbauablage: der ERSTE Ursprung bleibt, zweites und drittes Merken aendern nichts")
    void ersterUrsprungBleibt() {
        Rueckbauablage ablage = ablage();
        Haus.Punkt ort = p(-210, -60, 35);

        assertTrue(ablage.merke(zeile("anker", ort, "minecraft:air")));
        assertFalse(ablage.merke(new Rueckbaueintrag("anker", ort, "minecraft:oak_planks",
                WANN.plusSeconds(60))));
        assertFalse(ablage.merke(new Rueckbaueintrag("anker", ort, "minecraft:stone",
                WANN.plusSeconds(120))));

        assertEquals(List.of(zeile("anker", ort, "minecraft:air")), ablage.vonHaus("anker"),
                "Ursprung UND Zeitpunkt der ersten Zeile");
    }

    @Test
    @DisplayName("31no - Rueckbauablage: jedes Haus sieht nur seine Orte, sortiert nach y, x, z; alle() nach Haus")
    void nurEigenesHausSortiert() {
        Rueckbauablage ablage = ablage();
        // Eingefuegt in einer Reihenfolge, die von der Sortierung abweicht - sonst ist die
        // Sortierung nie geprueft. Derselbe Ort in zwei Haeusern ist zwei Zeilen.
        ablage.merke(zeile("kate", p(1, -59, 1), "minecraft:stone"));
        ablage.merke(zeile("anker", p(5, -58, 0), "minecraft:air"));
        ablage.merke(zeile("anker", p(-3, -60, 9), "minecraft:oak_stairs[facing=east]"));
        ablage.merke(zeile("anker", p(-3, -60, 2), "minecraft:air"));
        ablage.merke(zeile("anker", p(1, -59, 1), "minecraft:glass"));

        assertEquals(List.of(
                zeile("anker", p(-3, -60, 2), "minecraft:air"),
                zeile("anker", p(-3, -60, 9), "minecraft:oak_stairs[facing=east]"),
                zeile("anker", p(1, -59, 1), "minecraft:glass"),
                zeile("anker", p(5, -58, 0), "minecraft:air")), ablage.vonHaus("anker"));
        assertEquals(List.of(zeile("kate", p(1, -59, 1), "minecraft:stone")),
                ablage.vonHaus("kate"));
        assertEquals(List.of(), ablage.vonHaus("muehle"), "unbekanntes Haus ist leer");
        assertEquals(5, ablage.alle().size());
        assertEquals("anker", ablage.alle().get(0).haus());
        assertEquals(zeile("kate", p(1, -59, 1), "minecraft:stone"), ablage.alle().get(4));
    }

    @Test
    @DisplayName("31np - Rueckbauablage: vergiss trifft nur den einen Ort des einen Hauses; danach merkt der Ort neu")
    void vergissNurEinenOrt() {
        Rueckbauablage ablage = ablage();
        ablage.merke(zeile("anker", p(1, -60, 1), "minecraft:air"));
        ablage.merke(zeile("anker", p(2, -60, 1), "minecraft:air"));
        ablage.merke(zeile("kate", p(1, -60, 1), "minecraft:stone"));

        assertTrue(ablage.vergiss("anker", p(1, -60, 1)));
        assertFalse(ablage.vergiss("anker", p(1, -60, 1)), "schon vergessen");
        assertFalse(ablage.vergiss("muehle", p(2, -60, 1)), "fremdes Haus");

        assertEquals(List.of(zeile("anker", p(2, -60, 1), "minecraft:air")),
                ablage.vonHaus("anker"));
        assertEquals(1, ablage.vonHaus("kate").size(), "das andere Haus bleibt");
        assertTrue(ablage.merke(zeile("anker", p(1, -60, 1), "minecraft:glass")),
                "nach dem Rueckbau ist der Ort wieder frei");
    }

    @Test
    @DisplayName("31nq - Rueckbauablage: lange Ursprungstexte bis 1024 Zeichen kommen ganz zurueck, laengere und fehlende Angaben werfen")
    void grenzen() {
        Rueckbauablage ablage = ablage();
        String lang = "minecraft:chest[facing=north,type=single,waterlogged=false]"
                + "x".repeat(Rueckbaueintrag.HOECHSTE_URSPRUNGSLAENGE - 59);
        assertEquals(Rueckbaueintrag.HOECHSTE_URSPRUNGSLAENGE, lang.length());
        String hausLang = "h".repeat(Rueckbaueintrag.HOECHSTE_HAUSLAENGE);

        assertTrue(ablage.merke(zeile(hausLang, p(0, 0, 0), lang)));
        assertEquals(lang, ablage.vonHaus(hausLang).get(0).ursprung());

        assertThrows(IllegalArgumentException.class,
                () -> zeile("anker", p(0, 0, 0), lang + "x"));
        assertThrows(IllegalArgumentException.class,
                () -> zeile(hausLang + "h", p(0, 0, 0), "minecraft:air"));
        assertThrows(IllegalArgumentException.class, () -> ablage.merke(null));
        assertThrows(IllegalArgumentException.class, () -> ablage.vonHaus(null));
        assertThrows(IllegalArgumentException.class, () -> ablage.vergiss("anker", null));
    }

    @Test
    @DisplayName("31pj - Rueckbauablage: der Mieter je Zeile kommt aus alle() und vonHaus() zurueck, null bleibt null")
    void mieterKommtZurueck() {
        Rueckbauablage ablage = ablage();
        UUID maria = UUID.fromString("00000000-0000-0000-0000-0000000000b1");
        ablage.merke(new Rueckbaueintrag("anker", p(1, -60, 1), "minecraft:air", WANN, maria));
        ablage.merke(zeile("anker", p(2, -60, 1), "minecraft:stone"));

        List<Rueckbaueintrag> zeilen = ablage.vonHaus("anker");
        assertEquals(maria, zeilen.get(0).mieter(), "die Spalte mieter kommt ganz zurueck");
        assertEquals(null, zeilen.get(1).mieter(), "eine Zeile von vor Schritt 95");
        assertEquals(maria, ablage.alle().get(0).mieter());
    }
}
