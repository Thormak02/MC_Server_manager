package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Farmregel;
import de.freimarken.kern.Pflanzenwerte;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Pflanzenwache [13.12.2026, R49 Bahn E].
 *
 * <p>Wie bei {@code WeltwacheTest}: Ein Kolben-, Fluss- oder Wachstumsereignis laesst sich
 * ohne laufenden Server nicht bauen. Geprueft werden darum (1) die ausgelieferte Datei und
 * ihre Namen, (2) die reinen Entscheidungen in {@code Pflanzenurteil} (core), (3) die
 * VERDRAHTUNG - gibt es jeden Hoerer auf der richtigen Ebene, fragt jeder VOR dem Abbrechen
 * seine Regel, und fragt der Kolbenbruch nie die Handspur.
 */
@DisplayName("Die Pflanzenwache")
class PflanzenwacheE49Test {

    private static Map<String, Object> ausgeliefert() throws Exception {
        try (var ein = PflanzenwacheE49Test.class.getClassLoader()
                .getResourceAsStream("config.yml")) {
            assertNotNull(ein, "config.yml liegt nicht in der Jar");
            YamlConfiguration y = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(ein, StandardCharsets.UTF_8));
            ConfigurationSection s = y.getConfigurationSection(Pflanzenwerte.PFAD);
            assertNotNull(s, "farmschutz.pflanzen fehlt in der config.yml");
            return alsMap(s);
        }
    }

    private static Map<String, Object> alsMap(ConfigurationSection s) {
        Map<String, Object> raus = new LinkedHashMap<>();
        for (String k : s.getKeys(false)) {
            Object v = s.get(k);
            raus.put(k, v instanceof ConfigurationSection sub ? alsMap(sub) : v);
        }
        return raus;
    }

    @Test
    @DisplayName("E49-P1: die ausgelieferte Datei liest sich ohne Klage und loest jeden Namen auf")
    void dateiLiestSich() throws Exception {
        Pflanzenwerte.Ergebnis e = Pflanzenwerte.lies(ausgeliefert());
        assertEquals(List.of(), e.klagen());
        List<String> klagen = new ArrayList<>();
        Pflanzenwache.Stand s = Pflanzenwache.loese(e.werte(), klagen);
        assertEquals(List.of(), klagen);
        for (Material m : List.of(Material.SUGAR_CANE, Material.BAMBOO, Material.CACTUS,
                Material.WHEAT, Material.CARROTS, Material.POTATOES, Material.BEETROOTS,
                Material.PUMPKIN, Material.MELON, Material.COCOA, Material.NETHER_WART,
                Material.SWEET_BERRY_BUSH, Material.CHORUS_PLANT, Material.CHORUS_FLOWER,
                Material.KELP, Material.KELP_PLANT, Material.CAVE_VINES,
                Material.TWISTING_VINES, Material.WEEPING_VINES, Material.BROWN_MUSHROOM,
                Material.RED_MUSHROOM, Material.SEA_PICKLE, Material.AMETHYST_CLUSTER)) {
            assertTrue(s.arten().contains(m), m.name());
        }
        // Gras, Farn, Blumen, Ackerland und Stein-Generatoren sind NIE betroffen.
        for (Material m : List.of(Material.SHORT_GRASS, Material.FERN, Material.POPPY,
                Material.FARMLAND, Material.COBBLESTONE, Material.STONE, Material.PISTON,
                Material.WATER)) {
            assertFalse(s.arten().contains(m), m.name());
        }
        assertEquals(Set.of(Material.BONE_MEAL), s.spender());
        assertEquals(Set.of(Material.SHEARS, Material.GLASS_BOTTLE), s.stock());
        assertTrue(s.bauBloecke().containsAll(Set.of(Material.PISTON, Material.STICKY_PISTON,
                Material.OBSERVER, Material.DISPENSER)));
    }

    @Test
    @DisplayName("[27.12.2026] Fehlt der Abschnitt in der Datei, schuetzt die Vorgabe des Jars - nicht nichts")
    void fehlenderAbschnittNimmtVorgabe() throws Exception {
        org.bukkit.configuration.file.YamlConfiguration jar;
        try (var rein = getClass().getResourceAsStream("/config.yml")) {
            jar = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(
                    new java.io.InputStreamReader(rein,
                            java.nio.charset.StandardCharsets.UTF_8));
        }
        var alt = new org.bukkit.configuration.file.YamlConfiguration();
        alt.setDefaults(jar);
        Pflanzenwerte voll = Pflanzenwerte.lies(ausgeliefert()).werte();
        assertEquals(voll, Pflanzenwerte.lies(FreimarkenPlugin.pflanzenAbschnitt(alt)).werte());

        // Ein einzelner Schluessel der Datei gilt, der Rest kommt weiter aus dem Jar.
        alt.set("farmschutz.pflanzen.bauhinweis-minuten", 7);
        Pflanzenwerte gemischt = Pflanzenwerte.lies(FreimarkenPlugin.pflanzenAbschnitt(alt))
                .werte();
        assertEquals(voll.arten(), gemischt.arten());
        assertEquals(7, gemischt.bauhinweisMinuten());

        // Und die bewusste leere Liste heisst weiter: nichts geschuetzt.
        alt.set("farmschutz.pflanzen.arten", List.of());
        assertEquals(Set.of(), Pflanzenwerte.lies(FreimarkenPlugin.pflanzenAbschnitt(alt))
                .werte().arten());
    }

    @Test
    @DisplayName("E49-P2: ein unbekannter Name klagt mit Pfad und faellt weg")
    void unbekannterName() {
        Pflanzenwerte w = new Pflanzenwerte(Set.of("sugar_cane", "zuckerrohr"),
                Set.of("bone_meal", "knochenmehl"), Set.of(), 60, 32, 0, 8, 30,
                Set.of("piston"), 2);
        List<String> klagen = new ArrayList<>();
        Pflanzenwache.Stand s = Pflanzenwache.loese(w, klagen, name -> null);
        // Ein Gegenstand statt einer Blockart (stone_axe) klagt nur MIT Server - ohne ihn
        // laesst sich Material#isBlock nicht fragen.
        assertEquals(2, klagen.size(), klagen.toString());
        assertTrue(klagen.stream().anyMatch(k -> k.contains("farmschutz.pflanzen.arten")
                && k.contains("zuckerrohr")));
        assertTrue(klagen.stream().anyMatch(k -> k.contains("spender-gegenstaende")
                && k.contains("knochenmehl")));
        assertEquals(Set.of(Material.SUGAR_CANE), s.arten());
        assertEquals(Set.of(Material.BONE_MEAL), s.spender());
    }

    @Test
    @DisplayName("E49-P3: jede Pflanzenregel des Farmschutzes hat in der Wache ihren Zweig")
    void jedeRegelHatIhrenZweig() throws Exception {
        String quelle = Quellen.text(Quellen.ordner().resolve("Pflanzenwache.java"));
        int gezaehlt = 0;
        for (Farmregel regel : Farmregel.values()) {
            if (regel.bereich() == Farmregel.Bereich.PFLANZEN) {
                gezaehlt++;
                assertTrue(quelle.contains("Farmregel." + regel.name()),
                        regel.schluessel() + " hat in der Pflanzenwache keinen Zweig");
            }
        }
        assertEquals(11, gezaehlt, "die Pflanzenregeln sind nicht mehr elf - diese Tafel"
                + " und die Wache nachziehen");
    }

    /** Je Hoerer: Ereignis, Ebene, ignoreCancelled und das Wort, das er vor dem Abbruch fragt. */
    private record Haken(String ereignis, EventPriority ebene, boolean ignoriere,
            String fragt) {
    }

    private static Map<String, Haken> erwartet() {
        Map<String, Haken> m = new LinkedHashMap<>();
        m.put("beimKolbenAus", new Haken("BlockPistonExtendEvent", EventPriority.HIGH, true,
                " kolben("));
        m.put("beimKolbenEin", new Haken("BlockPistonRetractEvent", EventPriority.HIGH, true,
                " kolben("));
        m.put("beimBruchDurchBlock", new Haken("BlockBreakBlockEvent", EventPriority.HIGH,
                false, "gilt.test("));
        m.put("beimFliessen", new Haken("BlockFromToEvent", EventPriority.HIGH, true,
                "Farmregel.WASSERERNTE"));
        m.put("beimWachsen", new Haken("BlockGrowEvent", EventPriority.HIGH, true,
                "Farmregel.KAKTUSFARM"));
        m.put("beimAusgeben", new Haken("BlockDispenseEvent", EventPriority.HIGH, true,
                "Farmregel.SPENDERDUENGER"));
        m.put("beimDuengen", new Haken("BlockFertilizeEvent", EventPriority.HIGH, true,
                "Farmregel.SPENDERDUENGER"));
        m.put("beimWandeln", new Haken("EntityChangeBlockEvent", EventPriority.HIGH, true,
                "gilt.test("));
        m.put("beimSprengen", new Haken("EntityExplodeEvent", EventPriority.HIGH, true,
                "Farmregel.SPRENGERNTE"));
        m.put("beimZerfall", new Haken("BlockDestroyEvent", EventPriority.HIGH, true,
                "Farmregel.ZERFALL"));
        m.put("beimAbbau", new Haken("BlockBreakEvent", EventPriority.MONITOR, true,
                "Farmregel.ZERFALL"));
        m.put("beimSetzen", new Haken("BlockPlaceEvent", EventPriority.MONITOR, true,
                "Farmregel.ZERFALL"));
        m.put("beimBetreten", new Haken("PlayerInteractEvent", EventPriority.MONITOR, true,
                "Farmregel.ZERFALL"));
        m.put("beimGehen", new Haken("PlayerQuitEvent", EventPriority.MONITOR, false,
                "bauhinweise.remove("));
        return m;
    }

    @Test
    @DisplayName("E49-P4: vierzehn Hoerer, je auf der richtigen Ebene und mit dem richtigen Ereignis")
    void hakenRichtigEingestellt() {
        Map<String, Haken> soll = erwartet();
        Set<String> gesehen = new TreeSet<>();
        for (Method methode : Pflanzenwache.class.getDeclaredMethods()) {
            EventHandler a = methode.getAnnotation(EventHandler.class);
            if (a == null) {
                continue;
            }
            Haken h = soll.get(methode.getName());
            assertNotNull(h, methode.getName() + " steht nicht in der Tafel - eintragen");
            gesehen.add(methode.getName());
            assertEquals(1, methode.getParameterCount(), methode.getName());
            assertEquals(h.ereignis(), methode.getParameterTypes()[0].getSimpleName(),
                    methode.getName());
            assertEquals(h.ebene(), a.priority(), methode.getName());
            assertEquals(h.ignoriere(), a.ignoreCancelled(), methode.getName());
        }
        assertEquals(new TreeSet<>(soll.keySet()), gesehen);
    }

    /** Das Stueck Quelltext eines Hoerers, abgeschnitten am Ende seiner Methode. */
    private static Map<String, String> rumpf() throws Exception {
        String quelle = Quellen.text(Quellen.ordner().resolve("Pflanzenwache.java"));
        String[] stuecke = quelle.split("@EventHandler");
        Map<String, String> raus = new LinkedHashMap<>();
        for (int i = 1; i < stuecke.length; i++) {
            int ende = stuecke[i].indexOf("\n    }");
            assertTrue(ende > 0, "Zweig " + i + " endet nicht auf der Ebene einer Methode");
            String text = stuecke[i].substring(0, ende);
            for (String name : erwartet().keySet()) {
                if (text.contains(" " + name + "(")) {
                    raus.put(name, text);
                }
            }
        }
        return raus;
    }

    @Test
    @DisplayName("E49-P5: jeder Hoerer fragt SEINE Regel, und die Fassade erst nach der billigen Frage")
    void jederZweigFragtSeineRegel() throws Exception {
        Map<String, String> rumpf = rumpf();
        assertEquals(erwartet().keySet(), rumpf.keySet());
        for (Map.Entry<String, Haken> e : erwartet().entrySet()) {
            assertTrue(rumpf.get(e.getKey()).contains(e.getValue().fragt()),
                    e.getKey() + " fragt nicht " + e.getValue().fragt());
        }
        // Die heissen Wege: erst der Typ, dann die Fassade.
        String fliessen = rumpf.get("beimFliessen");
        assertTrue(fliessen.indexOf("Material.WATER") < fliessen.indexOf("gilt.test("),
                "beimFliessen fragt die Fassade vor der Typfrage");
        String wachsen = rumpf.get("beimWachsen");
        assertTrue(wachsen.indexOf("Material.CACTUS") < wachsen.indexOf("gilt.test("),
                "beimWachsen fragt die Fassade vor der Typfrage");
        String wandeln = rumpf.get("beimWandeln");
        assertTrue(wandeln.indexOf("EntityType.VILLAGER") < wandeln.indexOf("gilt.test("),
                "beimWandeln fragt die Fassade vor der Wesenart");
    }

    @Test
    @DisplayName("E49-P6: Kolbenbrueche fragen die Handspur NIE, der Nachbruch fragt sie")
    void kolbenFragtDieSpurNie() throws Exception {
        Map<String, String> rumpf = rumpf();
        assertFalse(rumpf.get("beimBruchDurchBlock").contains("spur"),
                "ein Kolbenbruch darf die Handspur nicht fragen");
        assertTrue(rumpf.get("beimZerfall").contains("spur.deckt("));
    }

    @Test
    @DisplayName("E49-P7: ein Bauer, der eine Figur ist, wird ueber istFigur ausgenommen, nie ueber vomPlugin")
    void figurenUeberBenannteMarke() throws Exception {
        Map<String, String> rumpf = rumpf();
        assertTrue(rumpf.get("beimWandeln").contains("Ortsfiguren.istFigur("));
        String quelle = Quellen.text(Quellen.ordner().resolve("Pflanzenwache.java"));
        assertFalse(quelle.contains("vomPlugin"));
    }

    @Test
    @DisplayName("E49-P8: jeder Abbruch meldet sich und merkt sich, dass er angehalten hat")
    void jederAbbruchMeldet() throws Exception {
        for (Map.Entry<String, String> e : rumpf().entrySet()) {
            String r = e.getValue();
            if (r.contains("setCancelled(true)")) {
                assertTrue(r.contains("angehalten(") || r.contains("kolben("),
                        e.getKey() + " bricht ab, ohne zu melden");
            }
        }
        String quelle = Quellen.text(Quellen.ordner().resolve("Pflanzenwache.java"));
        assertTrue(quelle.contains("farmschutz.merkeAngehalten(ereignis)"));
        assertTrue(quelle.contains("farmschutz.melde("));
    }

    @Test
    @DisplayName("E49-P9: die Wache fuehrt keine eigene Weltliste und fragt nur die Fassade")
    void keineEigeneWeltliste() throws Exception {
        String quelle = Quellen.text(Quellen.ordner().resolve("Pflanzenwache.java"));
        assertFalse(quelle.contains("getName().equals"));
        assertFalse(quelle.contains("\"welten\""));
        assertTrue(quelle.contains("this(farmschutz::gilt"));
    }

    @Test
    @DisplayName("E49-P10: ein gesetzter Block neben einem Kaktus bekommt eine Spur, die den Kaktus deckt")
    void gesetzterBlockNebenKaktus() {
        Pflanzenwerte w = Pflanzenwerte.lies(new LinkedHashMap<>()).werte();
        // Ohne die Behebung blieb es bei dieser Weite: nur die eigene Saeule, Kaktus bei |dx|=1.
        assertEquals(0, w.spurWeite(false, false));
        assertEquals(1, Pflanzenwache.spurWeite(w.spurWeite(false, false), true, true));
        // Weder beim Abbau noch ohne Kaktus aendert sich etwas; eine breitere Weite bleibt.
        assertEquals(0, Pflanzenwache.spurWeite(0, false, true));
        assertEquals(0, Pflanzenwache.spurWeite(0, true, false));
        assertEquals(3, Pflanzenwache.spurWeite(3, true, true));
    }
}
