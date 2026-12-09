package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Marke des Wappenbanners ueberlebt Setzen und Abbauen [09.12.2026, A12, Pruefer 11
 * Befund 2]. Ohne Server pruefbar sind die Regel und der Anschluss; ob Paper das Block-PDC
 * haelt und das Ereignis bei jedem Abbau kommt, misst der Probeserver.
 */
@DisplayName("Wappenbanner - Marke ueber Setzen und Abbauen (Bahn A, A12)")
class WappenBahnAMarkeTest {

    private static final String MARKE = "00000000-0000-0000-0000-000000000031";

    private static String datei(String name) {
        return Quellen.text(Quellen.alleDateien().stream()
                .filter(d -> d.getFileName().toString().equals(name))
                .findFirst().orElseThrow());
    }

    private static String koerper(String roh, String kopf) {
        int anfang = roh.indexOf(kopf);
        assertTrue(anfang >= 0, kopf);
        int ende = roh.indexOf("\n    }\n", anfang);
        return String.join(" ", roh.substring(anfang, ende).split("\\s+"));
    }

    @Test
    @DisplayName("31kb-17 - markeFuerAbwurf: ein Banner bekommt die Marke des Blocks; ohne"
            + " Marke, leere Marke oder kein Banner: keine")
    void regel() {
        assertEquals(MARKE, Wappenbanner.markeFuerAbwurf("red_banner", MARKE));
        assertEquals(MARKE, Wappenbanner.markeFuerAbwurf("white_banner", MARKE));
        assertNull(Wappenbanner.markeFuerAbwurf("red_banner", null));
        assertNull(Wappenbanner.markeFuerAbwurf("red_banner", " "));
        assertNull(Wappenbanner.markeFuerAbwurf("shield", MARKE), "ein Schild bleibt ohne");
        assertNull(Wappenbanner.markeFuerAbwurf("stick", MARKE), "Beifang vom Block");
        assertNull(Wappenbanner.markeFuerAbwurf(null, MARKE));
    }

    @Test
    @DisplayName("31kb-18 - eine Stelle: nur Wappenbanner.markiere schreibt die Marke;"
            + " gegenstand, Setzen und Abbau rufen sie; die Wache ist im Plugin angemeldet")
    void anschluss() {
        String banner = datei("Wappenbanner.java");
        assertEquals(1, banner.split("\\.set\\(", -1).length - 1, "genau ein Schreiben");
        assertTrue(koerper(banner, "static void markiere(").contains(
                "pdc.set(SCHLUESSEL, org.bukkit.persistence.PersistentDataType.STRING, marke);"));
        assertTrue(koerper(banner, "static org.bukkit.inventory.ItemStack gegenstand(")
                .contains("markiere(meta.getPersistentDataContainer(), traeger.toString());"));
        assertTrue(koerper(banner, "static boolean markeVomBlock(").contains(
                "markiere(meta.getPersistentDataContainer(), marke);"));
        for (Path d : Quellen.alleDateien()) {
            String text = Quellen.text(d);
            if (!d.getFileName().toString().equals("Wappenbanner.java")) {
                assertFalse(text.contains("fromString(Wappenbanner.MARKE)")
                        && text.contains(".set(WAPPENMARKE"), d.toString());
            }
        }

        String wache = datei("Wappenbannerwache.java");
        String setzen = koerper(wache, "public void beimSetzen(BlockPlaceEvent ereignis) {");
        assertTrue(setzen.contains("Wappenbanner.istWappenbanner(hand.getType().getKey()"
                + ".getKey(), marke)"), setzen);
        assertTrue(setzen.contains("Wappenbanner.markiere(block.getPersistentDataContainer(),"
                + " marke); block.update(true, false);"), setzen);
        String abbau = koerper(wache, "public void beimAbbau(BlockDropItemEvent ereignis) {");
        assertTrue(abbau.contains("if (Wappenbanner.markeVomBlock(zustand,"
                + " stueck.getType().getKey().getKey(), meta)) { stueck.setItemMeta(meta);"
                + " fallend.setItemStack(stueck); }"), abbau);
        for (String kopf : List.of("@EventHandler(priority = EventPriority.MONITOR,"
                + " ignoreCancelled = true) public void beimSetzen(",
                "@EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)"
                + " public void beimAbbau(")) {
            assertTrue(String.join(" ", wache.split("\\s+")).contains(kopf), kopf);
        }

        String bahn = koerper(datei("FreimarkenPlugin.java"), "private void richteBahnAEin() {");
        assertTrue(bahn.contains("getServer().getPluginManager().registerEvents(new"
                + " Wappenbannerwache(), this);"), bahn);
    }
}
