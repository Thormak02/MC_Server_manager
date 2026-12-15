package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStreamReader;
import java.io.StringReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Stadtfrieden [06.12.2026]: jede Ursache, jede Sperre, jeder Durchlass. Ohne Server
 * laesst sich kein Ereignis bauen - darum pruefen die Proben die reinen Regeln, die Tafel
 * der Zuhoerer (Ereignis, Prioritaet, ignoreCancelled) und am Quelltext die Stellen, an
 * denen ein Durchlass an der Reihenfolge haengt.
 */
@DisplayName("Der Stadtfrieden")
class StadtfriedenTest {

    private static Stadtfrieden.Werte ausDerDatei() throws Exception {
        try (var strom = StadtfriedenTest.class.getResourceAsStream("/config.yml")) {
            assertNotNull(strom, "config.yml liegt bei den Ressourcen");
            YamlConfiguration datei = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(strom, StandardCharsets.UTF_8));
            return Stadtfrieden.Werte.aus(datei.getConfigurationSection("frieden"));
        }
    }

    @Test
    @DisplayName("Die Vorgabe: altfurt, nur Tueren und Zauntore, /kill bleibt, Regeln gesetzt")
    void vorgabe() throws Exception {
        Stadtfrieden.Werte werte = ausDerDatei();
        assertEquals(List.of("altfurt"), werte.welten());
        assertEquals(List.of("doors", "fence_gates"), werte.erlaubt());
        assertEquals(List.of("kill"), werte.schadenErlaubt());
        assertTrue(werte.wegwerfenGesperrt());
        // [R49 Bahn B] dazu keine Patrouillen und keine Waerter; raids bleibt an.
        assertEquals(Map.of("pvp", false, "fall_damage", false, "drowning_damage", false,
                "spawn_mobs", false, "spawn_monsters", false, "keep_inventory", true,
                "advance_weather", false, "spawn_patrols", false, "spawn_wardens", false),
                werte.spielregeln());
        // VOID steht NICHT in der Ausnahme - sonst fiele der Spieler zu Tode statt zum Spawn.
        assertFalse(werte.schadenErlaubt().contains("void"));
    }

    @Test
    @DisplayName("Jeder Name der Vorgabe ist ein Paper-Wert - nichts wirkt stumm nicht")
    void jederNameBekannt() throws Exception {
        Stadtfrieden.Werte werte = ausDerDatei();
        List<String> unbekannt = new ArrayList<>();
        Set<EntityDamageEvent.DamageCause> schaden = Stadtfrieden.namen(
                EntityDamageEvent.DamageCause.class, werte.schadenErlaubt(), unbekannt);
        // InventoryType laesst sich ohne Server nicht laden - die Namen kommen aus den
        // Feldern der Klasse, ohne sie zu initialisieren.
        Set<String> baenke = new java.util.TreeSet<>();
        for (var feld : Class.forName("org.bukkit.event.inventory.InventoryType", false,
                StadtfriedenTest.class.getClassLoader()).getDeclaredFields()) {
            if (feld.isEnumConstant()) {
                baenke.add(feld.getName().toLowerCase(java.util.Locale.ROOT));
            }
        }
        for (String bank : werte.werkbaenke()) {
            if (!baenke.contains(bank)) {
                unbekannt.add(bank);
            }
        }
        Set<CreatureSpawnEvent.SpawnReason> wesen = Stadtfrieden.namen(
                CreatureSpawnEvent.SpawnReason.class, werte.wesenGesperrt(), unbekannt);
        var stoss = Stadtfrieden.namen(
                io.papermc.paper.event.entity.EntityKnockbackEvent.Cause.class,
                werte.rueckstoss(), unbekannt);
        assertEquals(List.of(), unbekannt);
        assertEquals(Set.of(EntityDamageEvent.DamageCause.KILL), schaden);
        assertTrue(werte.werkbaenke().containsAll(List.of("anvil", "workbench", "grindstone",
                "smithing", "loom", "cartography", "stonecutter", "enchanting")));
        // DURCHLASS: Kein Behaelter unter den Werkbaenken - Freie Truhe, Ladenkisten und
        // Bundesstaende entscheiden ihre eigenen Wachen am Oeffnen.
        for (String kiste : List.of("chest", "barrel", "shulker_box", "hopper", "dispenser",
                "dropper", "furnace", "ender_chest", "player")) {
            assertTrue(baenke.contains(kiste), kiste);
            assertFalse(werte.werkbaenke().contains(kiste), kiste);
        }
        assertTrue(wesen.contains(CreatureSpawnEvent.SpawnReason.SPAWNER_EGG));
        assertTrue(wesen.contains(CreatureSpawnEvent.SpawnReason.EGG));
        assertTrue(stoss.contains(
                io.papermc.paper.event.entity.EntityKnockbackEvent.Cause.EXPLOSION));
        assertTrue(stoss.contains(
                io.papermc.paper.event.entity.EntityKnockbackEvent.Cause.ENTITY_ATTACK));
        assertFalse(stoss.contains(
                io.papermc.paper.event.entity.EntityKnockbackEvent.Cause.PUSH));
    }

    @Test
    @DisplayName("Ein unbekannter Name wird gesammelt, Gross und Klein ist gleich")
    void unbekannteNamen() {
        List<String> unbekannt = new ArrayList<>();
        var gefunden = Stadtfrieden.namen(EntityDamageEvent.DamageCause.class,
                List.of("kill", "VOID", "sturz"), unbekannt);
        assertEquals(Set.of(EntityDamageEvent.DamageCause.KILL,
                EntityDamageEvent.DamageCause.VOID), gefunden);
        assertEquals(List.of("sturz"), unbekannt);
    }

    @Test
    @DisplayName("Ohne Abschnitt: keine Welt, kein Frieden")
    void ohneAbschnitt() {
        Stadtfrieden.Werte leer = Stadtfrieden.Werte.aus(null);
        assertEquals(List.of(), leer.welten());
        Stadtfrieden.Werte klein = Stadtfrieden.Werte.aus(YamlConfiguration.loadConfiguration(
                new StringReader("frieden:\n  welten: [' Altfurt ', '']\n"))
                .getConfigurationSection("frieden"));
        assertEquals(List.of("altfurt"), klein.welten());
        assertTrue(klein.wegwerfenGesperrt(), "Vorgabe ohne Zeile: gesperrt");
    }

    @Test
    @DisplayName("Jede Schadensursache faellt aus - nur kill bleibt, VOID faellt (Spawn)")
    void jedeUrsache() {
        Set<EntityDamageEvent.DamageCause> erlaubt = Set.of(EntityDamageEvent.DamageCause.KILL);
        List<EntityDamageEvent.DamageCause> durch = new ArrayList<>();
        for (EntityDamageEvent.DamageCause ursache : EntityDamageEvent.DamageCause.values()) {
            if (!Stadtfrieden.schadenFaellt(ursache, erlaubt)) {
                durch.add(ursache);
            }
        }
        assertEquals(List.of(EntityDamageEvent.DamageCause.KILL), durch);
        assertTrue(Stadtfrieden.schadenFaellt(EntityDamageEvent.DamageCause.VOID, erlaubt));
        assertTrue(Stadtfrieden.schadenFaellt(EntityDamageEvent.DamageCause.FALL, erlaubt));
        assertTrue(Stadtfrieden.schadenFaellt(EntityDamageEvent.DamageCause.DROWNING, erlaubt));
        assertTrue(Stadtfrieden.schadenFaellt(EntityDamageEvent.DamageCause.STARVATION,
                erlaubt));
    }

    @Test
    @DisplayName("Durchlass Container: Regal, Buecherregal, Krug, Plattenspieler, Lesepult"
            + " sind KEINE Container und werden gesperrt")
    void keineContainer() {
        for (Class<?> art : List.of(org.bukkit.block.Shelf.class,
                org.bukkit.block.ChiseledBookshelf.class, org.bukkit.block.DecoratedPot.class,
                org.bukkit.block.Jukebox.class, org.bukkit.block.Lectern.class)) {
            assertFalse(org.bukkit.block.Container.class.isAssignableFrom(art),
                    art.getSimpleName() + " tauscht ohne InventoryOpenEvent");
        }
        assertTrue(org.bukkit.block.Container.class.isAssignableFrom(
                org.bukkit.block.Chest.class));
        assertTrue(org.bukkit.block.Container.class.isAssignableFrom(
                org.bukkit.block.Barrel.class));
    }

    @Test
    @DisplayName("Blockklick: nur erlaubt oder Behaelter geht durch")
    void blockRegel() {
        assertTrue(Stadtfrieden.blockDurch(true, false), "Tuer");
        assertTrue(Stadtfrieden.blockDurch(false, true), "Kiste - Einrichtungswache");
        assertFalse(Stadtfrieden.blockDurch(false, false), "Knopf, Bett, Amboss");
    }

    @Test
    @DisplayName("Geschoss: Angel und Leihgabe gehen durch, alles andere nicht")
    void geschossRegel() {
        assertTrue(Stadtfrieden.geschossDurch(true, false), "Angel");
        assertTrue(Stadtfrieden.geschossDurch(false, true), "Leihpfeil aus dem Leihbogen");
        assertFalse(Stadtfrieden.geschossDurch(false, false), "Perle, Schneeball, Dreizack");
    }

    @Test
    @DisplayName("Start ohne geladene Welt und mit falschem Namen: zwei Klagen, kein Wurf")
    void startbericht() {
        List<String> zeilen = new ArrayList<>();
        Logger protokoll = Logger.getAnonymousLogger();
        protokoll.setUseParentHandlers(false);
        protokoll.addHandler(new Handler() {
            @Override
            public void publish(LogRecord satz) {
                zeilen.add(satz.getLevel() + " " + satz.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        Stadtfrieden.Werte werte = new Stadtfrieden.Werte(List.of("altfurt"), List.of(),
                List.of("kill", "sturz"), List.of(), List.of(), List.of(), true,
                Map.of());
        Stadtfrieden frieden = Stadtfrieden.baue(werte, name -> "freimarken:" + name,
                name -> null, null, protokoll, Schutzwache.KEINE_ORTSREGEL);
        assertNotNull(frieden);
        assertEquals(2, zeilen.size(), zeilen.toString());
        assertTrue(zeilen.get(0).contains("sturz"), zeilen.get(0));
        assertTrue(zeilen.get(1).contains("altfurt") && zeilen.get(1).contains("nicht geladen"),
                zeilen.get(1));
    }

    /**
     * DIE TAFEL: jeder Zugang mit Prioritaet und ignoreCancelled. Faellt einer weg oder
     * rutscht der Blockklick vor den Shopklick, wird sie rot.
     */
    @Test
    @DisplayName("Jeder Zugang hat seinen Waechter, in der richtigen Reihenfolge")
    void tafel() {
        Map<String, String> zugaenge = new TreeMap<>();
        for (Method methode : Stadtfrieden.class.getDeclaredMethods()) {
            EventHandler kopf = methode.getAnnotation(EventHandler.class);
            if (kopf != null) {
                zugaenge.put(methode.getParameterTypes()[0].getSimpleName(),
                        kopf.priority() + (kopf.ignoreCancelled() ? " ic" : ""));
            }
        }
        Map<String, String> soll = new TreeMap<>(Map.ofEntries(
                Map.entry("CreatureSpawnEvent", "NORMAL ic"),
                Map.entry("EntityDamageByEntityEvent", "LOW ic"),
                Map.entry("EntityDamageEvent", "LOW ic"),
                Map.entry("EntityKnockbackEvent", "LOWEST ic"),
                Map.entry("EntityPlaceEvent", "NORMAL ic"),
                Map.entry("FoodLevelChangeEvent", "LOWEST ic"),
                Map.entry("HangingBreakByEntityEvent", "LOWEST ic"),
                Map.entry("InventoryOpenEvent", "NORMAL ic"),
                Map.entry("PlayerArmorStandManipulateEvent", "NORMAL ic"),
                Map.entry("PlayerDropItemEvent", "NORMAL ic"),
                Map.entry("PlayerFishEvent", "LOWEST ic"),
                Map.entry("PlayerInteractEntityEvent", "NORMAL ic"),
                Map.entry("PlayerInteractEvent", "HIGHEST ic"),
                Map.entry("PlayerLaunchProjectileEvent", "LOWEST ic"),
                Map.entry("PlayerQuitEvent", "NORMAL"),
                Map.entry("ProjectileLaunchEvent", "LOWEST ic"),
                Map.entry("VehicleDamageEvent", "LOWEST ic")));
        assertEquals(soll, zugaenge);
        // DURCHLASS DURCH WEGLASSEN: Einsteigen (Regattaboot, Leihpferd per addPassenger),
        // F-Taste (Ringflug-Schub), Schritte (Rundgang, Tore, Fundstuecke), Portale und
        // Befehle (/weg) hoert der Frieden gar nicht.
        for (String frei : List.of("VehicleEnterEvent", "EntityMountEvent",
                "PlayerSwapHandItemsEvent", "PlayerMoveEvent", "PlayerPortalEvent",
                "EntityPortalEnterEvent", "PlayerCommandPreprocessEvent",
                "EntityPickupItemEvent", "PlayerTeleportEvent")) {
            assertFalse(zugaenge.containsKey(frei), frei);
        }
    }

    private static EventHandler kopf(Class<?> klasse, String methode) {
        for (Method m : klasse.getDeclaredMethods()) {
            if (m.getName().equals(methode) && m.isAnnotationPresent(EventHandler.class)) {
                return m.getAnnotation(EventHandler.class);
            }
        }
        throw new AssertionError(klasse.getSimpleName() + "." + methode + " fehlt");
    }

    @Test
    @DisplayName("Durchlass am Blockklick: Shop, Fundstueck und Startschild sind vorher dran")
    void reihenfolgeAmKlick() {
        EventHandler shop = kopf(Shopklick.class, "beimKlicken");
        assertEquals(EventPriority.HIGH, shop.priority());
        assertTrue(shop.priority().getSlot() < EventPriority.HIGHEST.getSlot());
        for (Class<?> vorher : List.of(Fundwache.class, Rennleitung.class)) {
            EventHandler k = kopf(vorher, "beimKlicken");
            assertEquals(EventPriority.LOWEST, k.priority(), vorher.getSimpleName());
            assertFalse(k.ignoreCancelled(), vorher.getSimpleName()
                    + " muss auch abgesagte Klicks sehen");
        }
        // Die Kisten entscheiden am Oeffnen - und der Frieden laesst Container durch.
        assertEquals(EventPriority.HIGH, kopf(Truhenwache.class, "beimOeffnen").priority());
        kopf(Einrichtungswache.class, "beimOeffnen");
        kopf(Shopwache.class, "beimOeffnen");
    }

    @Test
    @DisplayName("Durchlass am Quelltext: Leihgaben, Angelfang, Container, Schilder still")
    void durchlassImQuelltext() throws Exception {
        String frieden = Quellen.text(Quellen.ordner().resolve("Stadtfrieden.java"));
        // Beide Wurfwege fragen nur nach dem Geschoss selbst [06.12.2026]: Wer eine
        // Leihgabe traegt, wirft trotzdem keine Perle.
        int werfen = frieden.indexOf("public void beimWerfen(");
        int abschuss = frieden.indexOf("public void beimAbschuss(");
        assertTrue(frieden.indexOf("Leihgaben.istLeihgabe(ereignis.getItemStack())", werfen)
                < abschuss);
        assertTrue(frieden.indexOf("Leihgaben.istLeihgabe(geschoss)", abschuss) > abschuss);
        assertFalse(frieden.contains("leihgabeAmLeib"));
        // Kein Leihpfeil verletzt ein Wesen (Haustiere anderer).
        int wesen = frieden.indexOf("public void beimWesenSchaden(");
        int danach = frieden.indexOf("@EventHandler", wesen);
        assertEquals(-1, frieden.substring(wesen, danach).indexOf("istLeihgabe"));
        // Spielregeln aus der Jar-Vorgabe, wenn der Abschnitt in der config.yml fehlt.
        assertTrue(frieden.contains("getConfigurationSection(\"frieden.spielregeln\")"));
        // Nur CAUGHT_ENTITY - der Fisch (CAUGHT_FISH) und das Aufheben bleiben.
        assertTrue(frieden.contains("!= PlayerFishEvent.State.CAUGHT_ENTITY"));
        assertFalse(frieden.contains("CAUGHT_FISH)"));
        // Behaelter durch, Schilder ohne Handbalken, Hand bleibt frei.
        assertTrue(frieden.contains("block.getState(false) instanceof Container"));
        assertTrue(frieden.contains("!Tag.ALL_SIGNS.isTagged(block.getType())"));
        assertFalse(frieden.contains("setUseItemInHand"),
                "Essen, Angeln und Leihbogen bleiben - nur der Block wird abgesagt");
        // VOID setzt an den Spawn.
        assertTrue(frieden.contains("getSpawnLocation()"));
        // Das Team: Teamrecht nur in darfAnfassen, nie im Schaden an Spielern.
        int schaden = frieden.indexOf("public void beimSchaden(");
        int ende = frieden.indexOf("\n    }\n", schaden);
        assertFalse(frieden.substring(schaden, ende).contains("darfAnfassen")
                || frieden.substring(schaden, ende).contains("gesperrt("));
        int wesenEnde = frieden.indexOf("\n    }\n", wesen);
        assertFalse(frieden.substring(wesen, wesenEnde).contains("gesperrt("),
                "auch das Team schlaegt keine Wesen");
        String plugin = Quellen.text(Quellen.ordner().resolve("FreimarkenPlugin.java"));
        assertTrue(plugin.contains("registerEvents(stadtfrieden, this)"));
        int rennen = plugin.indexOf("        richteRennenEin();\n");
        int start = plugin.indexOf("        richteStadtfriedenEin();\n");
        assertTrue(rennen > 0 && start > rennen, "nach den Rennen angemeldet");
    }

    @Test
    @DisplayName("Der Handbalken steht in der Sprachvorlage und ist EINE Zeile")
    void sprachzeile() throws Exception {
        try (var strom = StadtfriedenTest.class.getResourceAsStream("/sprache-vorlage.yml")) {
            assertNotNull(strom);
            YamlConfiguration vorlage = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(strom, StandardCharsets.UTF_8));
            String zeile = vorlage.getString(WacheSatz.FRIEDEN_GESPERRT.pfad());
            assertNotNull(zeile);
            assertFalse(zeile.contains("\n"));
            assertEquals(Satz.Art.HANDBALKEN, WacheSatz.FRIEDEN_GESPERRT.art());
        }
    }
}
