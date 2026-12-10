package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.block.ChiseledBookshelf;
import org.bukkit.block.DecoratedPot;
import org.bukkit.block.Jukebox;
import org.bukkit.block.Lectern;
import org.bukkit.inventory.ChiseledBookshelfInventory;
import org.bukkit.inventory.DecoratedPotInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.JukeboxInventory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

/** Der Rueckbau gibt den Gegenstand vollstaendig zurueck [09.12.2026, B11, geld-0/1]. */
class HausBahnBRueckgabeTest {

    private static Rueckbau.Stueck stueck(String material, int anzahl) {
        return new Rueckbau.Stueck(material, anzahl);
    }

    @Test
    @DisplayName("31pq - zweite Haelfte EINE Regel: Treppe und Falltuer oben geben ihren"
            + " Gegenstand, Tuer oben und Bettkopf keinen, ein Bett genau einmal")
    void zweiteHaelfte() {
        assertEquals(List.of(stueck("OAK_STAIRS", 1)), Rueckbau.stuecke(
                "minecraft:oak_stairs[facing=east,half=top,shape=straight,waterlogged=false]",
                "OAK_STAIRS"), "Treppe kopfueber");
        assertEquals(List.of(stueck("OAK_TRAPDOOR", 1)), Rueckbau.stuecke(
                "minecraft:oak_trapdoor[facing=north,half=top,open=false,powered=false,"
                        + "waterlogged=false]", "OAK_TRAPDOOR"), "Falltuer oben");
        assertEquals(List.of(), Rueckbau.stuecke(
                "minecraft:oak_door[facing=north,half=upper,hinge=left,open=false,"
                        + "powered=false]", "OAK_DOOR"), "Tuer oben");
        assertEquals(List.of(stueck("OAK_DOOR", 1)), Rueckbau.stuecke(
                "minecraft:oak_door[facing=north,half=lower,hinge=left,open=false,"
                        + "powered=false]", "OAK_DOOR"), "Tuer unten");
        assertEquals(List.of(), Rueckbau.stuecke(
                "minecraft:tall_grass[half=upper]", "TALL_GRASS"), "hohe Pflanze oben");
        List<Rueckbau.Stueck> bett = new ArrayList<>();
        bett.addAll(Rueckbau.stuecke("minecraft:red_bed[facing=east,occupied=false,part=foot]",
                "RED_BED"));
        bett.addAll(Rueckbau.stuecke("minecraft:red_bed[facing=east,occupied=false,part=head]",
                "RED_BED"));
        assertEquals(List.of(stueck("RED_BED", 1)), bett, "genau ein Bett je Bett");
        assertTrue(Ausbauwache.zweiteHaelfte("minecraft:peony[half=upper]"));
        assertFalse(Ausbauwache.zweiteHaelfte("minecraft:peony[half=lower]"));
        assertFalse(Ausbauwache.zweiteHaelfte("minecraft:oak_stairs[facing=east,half=top]"));
        assertFalse(Ausbauwache.zweiteHaelfte(null));
    }

    @Test
    @DisplayName("31pr - Stueckzahl je Art aus dem BlockData-Text, auch 1")
    void stueckzahl() {
        assertEquals(2, Rueckbau.stueckzahl("minecraft:oak_slab[type=double,waterlogged=false]"));
        assertEquals(1, Rueckbau.stueckzahl("minecraft:oak_slab[type=bottom,waterlogged=false]"));
        assertEquals(1, Rueckbau.stueckzahl("minecraft:chest[facing=north,type=single,"
                + "waterlogged=false]"), "Kiste type=single");
        assertEquals(3, Rueckbau.stueckzahl("minecraft:candle[candles=3,lit=false,"
                + "waterlogged=false]"));
        assertEquals(4, Rueckbau.stueckzahl("minecraft:sea_pickle[pickles=4,waterlogged=true]"));
        assertEquals(2, Rueckbau.stueckzahl("minecraft:turtle_egg[eggs=2,hatch=0]"));
        assertEquals(4, Rueckbau.stueckzahl("minecraft:pink_petals[facing=north,"
                + "flower_amount=4]"));
        assertEquals(3, Rueckbau.stueckzahl("minecraft:leaf_litter[facing=north,"
                + "segment_amount=3]"));
        assertEquals(5, Rueckbau.stueckzahl("minecraft:snow[layers=5]"));
        assertEquals(1, Rueckbau.stueckzahl("minecraft:snow[layers=1]"));
        assertEquals(1, Rueckbau.stueckzahl("minecraft:stone"));
        assertEquals(1, Rueckbau.stueckzahl("minecraft:candle[candles=-3]"), "kein Vorzeichen");
        assertEquals(1, Rueckbau.stueckzahl(null));
        assertEquals(List.of(stueck("CANDLE", 3)), Rueckbau.stuecke(
                "minecraft:candle[candles=3,lit=false,waterlogged=false]", "CANDLE"));
        assertEquals(List.of(stueck("OAK_SLAB", 2)), Rueckbau.stuecke(
                "minecraft:oak_slab[type=double,waterlogged=false]", "OAK_SLAB"));
    }

    @Test
    @DisplayName("31ps - potted_X gibt Topf UND Pflanze; jede Topfpflanze des Spiels traegt"
            + " einen Materialnamen (Ausnahmen als Liste)")
    void topfpflanzen() {
        assertEquals(List.of(stueck("FLOWER_POT", 1), stueck("FERN", 1)),
                Rueckbau.stuecke("minecraft:potted_fern", "FLOWER_POT"));
        assertEquals(List.of(stueck("FLOWER_POT", 1), stueck("AZALEA", 1)),
                Rueckbau.stuecke("minecraft:potted_azalea_bush", "FLOWER_POT"));
        assertEquals(List.of(stueck("FLOWER_POT", 1), stueck("FLOWERING_AZALEA", 1)),
                Rueckbau.stuecke("minecraft:potted_flowering_azalea_bush", "FLOWER_POT"));
        assertEquals(List.of(stueck("FLOWER_POT", 1)),
                Rueckbau.stuecke("minecraft:flower_pot", "FLOWER_POT"), "leerer Topf");
        int toepfe = 0;
        for (Material m : Material.values()) {
            if (!m.name().startsWith("POTTED_")) {
                continue;
            }
            toepfe++;
            List<Rueckbau.Stueck> s = Rueckbau.stuecke(
                    "minecraft:" + m.name().toLowerCase(Locale.ROOT), "FLOWER_POT");
            assertEquals(2, s.size(), m.name());
            for (Rueckbau.Stueck teil : s) {
                assertNotNull(Material.getMaterial(teil.material()), m.name() + " -> "
                        + teil.material());
            }
        }
        assertTrue(toepfe >= 30, "Topfpflanzen gefunden: " + toepfe);
    }

    /** Je Art ihr eigenes Inventar - Jukebox.getInventory gibt ein JukeboxInventory. */
    private static Inventory inventar(String name, Class<?> art) {
        return (Inventory) Proxy.newProxyInstance(HausBahnBRueckgabeTest.class.getClassLoader(),
                new Class<?>[] {art}, (eigen, methode, werte) -> switch (
                        methode.getName()) {
                    case "toString" -> name;
                    case "hashCode" -> name.hashCode();
                    case "equals" -> eigen == werte[0];
                    default -> throw new UnsupportedOperationException(methode.getName());
                });
    }

    private static BlockState zustand(Class<?> art, Inventory ganz, Inventory haelfte) {
        return (BlockState) Proxy.newProxyInstance(
                HausBahnBRueckgabeTest.class.getClassLoader(), new Class<?>[] {art},
                (eigen, methode, werte) -> switch (methode.getName()) {
                    case "getInventory" -> ganz;
                    case "getBlockInventory" -> haelfte;
                    case "toString" -> art.getSimpleName();
                    case "hashCode" -> 7;
                    case "equals" -> eigen == werte[0];
                    default -> throw new UnsupportedOperationException(methode.getName());
                });
    }

    @Test
    @DisplayName("31pt - Inhalt: Lesepult, Plattenspieler, Buecherregal und Krug geben ihr"
            + " Inventar, die Kiste nur ihre Haelfte; gut nimmt die eine Regel, setze leert zuerst")
    void inhaltUndNaht() throws Exception {
        Map<Class<?>, Class<?>> arten = Map.of(Lectern.class, Inventory.class,
                Jukebox.class, JukeboxInventory.class,
                ChiseledBookshelf.class, ChiseledBookshelfInventory.class,
                DecoratedPot.class, DecoratedPotInventory.class);
        arten.forEach((art, inv) -> {
            Inventory eigenes = inventar(art.getSimpleName(), inv);
            assertSame(eigenes, Rueckbau.ImSpiel.inhalt(zustand(art, eigenes, null)),
                    art.getSimpleName());
        });
        Inventory buch = inventar("Doppelkiste", Inventory.class);
        Inventory haelfte = inventar("Haelfte", Inventory.class);
        assertSame(haelfte, Rueckbau.ImSpiel.inhalt(zustand(Chest.class, buch, haelfte)));
        assertNull(Rueckbau.ImSpiel.inhalt(zustand(BlockState.class, null, null)));
        String text = null;
        for (Path datei : Quellen.alle()) {
            if (datei.getFileName().toString().equals("Rueckbau.java")) {
                text = Quellen.text(datei);
            }
        }
        assertNotNull(text);
        int gut = text.indexOf("public List<Abholgut> gut(Haus.Punkt ort)");
        String rumpf = text.substring(gut, text.indexOf("public void setze(", gut));
        assertTrue(rumpf.contains("stuecke(daten.getAsString(), daten.getPlacementMaterial()"
                + ".name())"), "gut fragt die eine Regel");
        assertTrue(rumpf.contains("!als.isItem()"), "Material ist kein Gegenstand - an der Naht");
        assertTrue(rumpf.contains("uebernimmTeile(zustand, stapel)"));
        assertFalse(text.contains("Bisected"), "kein zweiter Haelften-Test");
        assertFalse(text.contains("Bed.Part"), "kein zweiter Haelften-Test");
        int setze = text.indexOf("public void setze(");
        // [B15] Geleert wird ueber leere (Behaelter UND Lagerfeuer), VOR dem Setzen.
        String s = text.substring(setze, text.indexOf("static List<ItemStack> inhaltStapel(",
                setze));
        assertTrue(s.indexOf("leere(block.getState(false));") > 0
                && s.indexOf("leere(block.getState(false));") < s.indexOf("block.setBlockData("),
                "leeren VOR dem Setzen");
        int leere = text.indexOf("static void leere(BlockState zustand)");
        assertTrue(leere > 0 && text.indexOf("inhalt.clear();", leere) > leere,
                "leere leert den Behaelter");
    }
}
