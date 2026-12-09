package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.bukkit.event.EventHandler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Werkzeugschutz [08.12.2026, E3, J5b]. */
class WerkzeugschutzTest {

    private static String quelle(String name) {
        for (java.nio.file.Path datei : Quellen.alle()) {
            if (datei.getFileName().toString().equals(name)) {
                return Quellen.text(datei);
            }
        }
        throw new AssertionError(name + " nicht gefunden");
    }

    @Test
    @DisplayName("1 - Weissliste: nur eigene Inventare und ECHTE Truhen, Faesser, Shulkerkisten")
    void weissliste() {
        assertTrue(Werkzeugschutz.erlaubt("PLAYER", false));
        assertTrue(Werkzeugschutz.erlaubt("CRAFTING", false));
        assertTrue(Werkzeugschutz.erlaubt("ENDER_CHEST", false));
        assertTrue(Werkzeugschutz.erlaubt("CHEST", true));
        assertTrue(Werkzeugschutz.erlaubt("BARREL", true));
        assertTrue(Werkzeugschutz.erlaubt("SHULKER_BOX", true));
        // Ein Fenster des Plugins ist als Truhe gezeichnet - Handel, Menue.
        assertFalse(Werkzeugschutz.erlaubt("CHEST", false), "Fenster des Plugins");
        assertFalse(Werkzeugschutz.erlaubt("CHEST", false, false), "Fenster des Plugins");
        // Ausnahme des Nutzers: das EIGENE Bankfach - und nur der Bankfach-Halter oeffnet sie.
        assertTrue(Werkzeugschutz.erlaubt("CHEST", false, true), "eigenes Bankfach");
        assertFalse(Werkzeugschutz.erlaubt("MERCHANT", false, false), "Gegenbeispiel");
        for (String art : List.of("CARTOGRAPHY", "MERCHANT", "ANVIL", "GRINDSTONE", "SMITHING",
                "WORKBENCH", "LOOM", "STONECUTTER", "FURNACE", "HOPPER", "DISPENSER", "DROPPER",
                "CRAFTER", "ENCHANTING", "BREWING", "LECTERN", "BEACON", "COMPOSTER")) {
            assertFalse(Werkzeugschutz.erlaubt(art, true), art);
        }
        // Die Naht fragt den HALTER, nicht nur die Art.
        String q = quelle("Werkzeugschutz.java");
        assertTrue(q.contains("halter instanceof BlockState || halter instanceof DoubleChest"));
        assertTrue(q.contains("erlaubt(ereignis.getView().getTopInventory())"));
        assertTrue(q.contains("halter instanceof Bankfachfenster.Halter"),
                "die Naht reicht den Bankfach-Halter herein");
        // Eigen ist das Fach nur, weil es genau EINEN Weg zum Fachfenster gibt - mit der
        // Kennung des Betrachters.
        String fenster = quelle("Bankfachfenster.java");
        assertTrue(fenster.contains("e = buch.zumOeffnen(id, nr);"));
        assertTrue(fenster.contains("UUID id = wer.getUniqueId();"));
        assertEquals(1, fenster.split(java.util.regex.Pattern.quote("new Halter("), -1).length
                - 1, "ein Weg zum Halter");
    }

    @Test
    @DisplayName("J6 - Werkzeughand angemeldet; jede Abnutzung nur ueber das EINE Tor")
    void werkzeughand() {
        String plugin = quelle("FreimarkenPlugin.java");
        // Regel ohne Anschluss: alle drei Hoerer angemeldet, der Takt der Laterne laeuft,
        // und der Vermesserstab hat seine Grenzfrage.
        for (String anschluss : List.of("Werkzeughand werkzeughand = new Werkzeughand(",
                "registerEvents(werkzeughand, this)", "registerEvents(laterne, this)",
                "laterne.starte();", "registerEvents(new Sammelbeutel(",
                "werkzeughand.setzeVermesser(this, this::grenzeAm,",
                "werkzeughand.setzeLaterne(laterne);")) {
            assertTrue(plugin.contains(anschluss), anschluss);
        }
        String hand = quelle("Werkzeughand.java");
        int tor = hand.indexOf("b.nutze(wer.getUniqueId(), m, 1)");
        int strahl = hand.indexOf("Vector richtung");
        assertTrue(tor > 0 && strahl > tor, "erst abnutzen, dann wirken");
        assertTrue(hand.contains("Werkzeugbuch.Gueltigkeit.GUELTIG"));
        // Die Ablage-Abnutzung ruft nur das Werkzeugbuch - kein zweiter Weg an pruefe vorbei.
        for (java.nio.file.Path datei : Quellen.alle()) {
            String n = datei.getFileName().toString();
            if (Quellen.text(datei).contains("ablage.nutze(") || Quellen.text(datei)
                    .contains("Ablage.nutze(")) {
                assertTrue(n.equals("Werkzeugbuch.java"), n);
            }
        }
    }

    @Test
    @DisplayName("J6 - Vermesserstab, Laterne, Beutel: erst abnutzen, dann wirken")
    void torVorWirkung() {
        String hand = quelle("Werkzeughand.java");
        int mess = hand.indexOf("private void vermesse(");
        int tor = hand.indexOf("b.nutze(wer.getUniqueId(), m, 1)", mess);
        assertTrue(mess > 0 && tor > mess && hand.indexOf("zeigeRahmen(wer", tor) > tor
                && hand.indexOf("wer.sendActionBar(auskunft", tor) > tor, "Vermesser");
        // Die Verteilung schickt den Stab zum Vermesser und die Laterne zu ihrem Klick.
        assertTrue(hand.contains("case VERMESSERSTAB -> {") && hand.contains(
                "laterne.beimKlick(ereignis, m);"));
        String lat = quelle("Laterne.java");
        int weg = lat.indexOf("b.nutze(id, m, w.wegweisungAbnutzung())");
        assertTrue(weg > 0 && lat.indexOf("zeichnePfad(wer, ziel)", weg) > weg, "Weg");
        int minute = lat.indexOf("b.nutze(id, m, 1)");
        assertTrue(minute > 0 && lat.indexOf("p.sendBlockChange(kopf, licht())", minute)
                > minute, "Leuchtminute vor dem Licht");
        String beutel = quelle("Sammelbeutel.java");
        int bereit = beutel.indexOf("b.nutze(p.getUniqueId(), m, 1)");
        assertTrue(bereit > 0 && beutel.indexOf("inDenRucksack(p, x)") > bereit, "Beutel");
    }

    @Test
    @DisplayName("J6 - Laterne setzt nie einen echten Block, nur ein Paket an Luft")
    void laterneNurPaket() {
        String lat = quelle("Laterne.java");
        for (String verboten : List.of("setType(", "setBlockData(", "breakNaturally(",
                ".update(", "setBlock(")) {
            assertFalse(lat.contains(verboten), verboten);
        }
        assertTrue(Laterne.frei(org.bukkit.Material.AIR));
        assertTrue(Laterne.frei(org.bukkit.Material.CAVE_AIR));
        assertFalse(Laterne.frei(org.bukkit.Material.WATER), "Wasser verdeckt er nicht");
        assertFalse(Laterne.frei(org.bukkit.Material.STONE));
        assertFalse(Laterne.frei(org.bukkit.Material.LIGHT), "echtes Licht bleibt");
        // Jeder Weg, auf dem das Licht endet, setzt zurueck oder verwirft die alte Stelle.
        for (String ende : List.of("PlayerQuitEvent ereignis", "PlayerTeleportEvent ereignis",
                "PlayerChangedWorldEvent ereignis", "PlayerDeathEvent ereignis")) {
            assertTrue(lat.contains(ende), ende);
        }
        // Zurueck auf das, was WIRKLICH dort steht - nie auf Luft.
        assertTrue(lat.contains("p.sendBlockChange(alt, alt.getBlock().getBlockData())"));
        assertEquals(300, de.freimarken.kern.Werkzeugwerte.Licht.VORGABE.takteJeMinute(),
                "eine Leuchtminute");
    }

    @Test
    @DisplayName("J6 - Sammelbeutel: kein Abbruch, keine Spielerbeute, Leihgaben unberuehrt")
    void beutelOhneDupe() {
        String beutel = quelle("Sammelbeutel.java");
        assertFalse(beutel.contains("setCancelled("), "das Ereignis bleibt");
        assertTrue(beutel.contains("if (ereignis.getEntity() instanceof Player) {"),
                "nie die Beute eines getoeteten Spielers");
        assertTrue(beutel.contains("Leihgaben.istLeihgabe(s)")
                && beutel.contains("Werkzeughand.marke(s) != null"));
        assertEquals(2, beutel.split(java.util.regex.Pattern.quote(
                "@EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)"), -1)
                .length - 1, "beide Hoerer spaet und nur ungebrochen");
        // Die EINE Teilung: was fallen soll, ersetzt den Drop, nie ein zusaetzlicher.
        assertTrue(beutel.contains("it.remove();") && beutel.contains("fund.setItemStack(rest);")
                && beutel.contains("drops.remove(i);") && beutel.contains("drops.set(i, rest);"));
        assertFalse(beutel.contains("dropItem"), "kein zweiter Drop");
        assertFalse(beutel.contains("BundleMeta"), "kein Lager");
    }

    @Test
    @DisplayName("2 - Die EINE Frage schaut in Kisten und Buendel, mit Tiefengrenze")
    void tiefe() {
        // Ein Baum aus Namen: "w" ist markiert, die Kinder stehen in der Tafel.
        Map<String, List<String>> baum = Map.of(
                "kiste", List.of("stein", "buendel"),
                "buendel", List.of("w"),
                "leer", List.of("stein"),
                "tief1", List.of("tief2"), "tief2", List.of("tief3"),
                "tief3", List.of("tief4"), "tief4", List.of("tief5"), "tief5", List.of("w"));
        java.util.function.Function<String, List<String>> inhalt =
                s -> baum.getOrDefault(s, List.of());
        assertTrue(Werkzeugschutz.enthaelt("w", "w"::equals, inhalt, 4), "selbst");
        assertTrue(Werkzeugschutz.enthaelt("kiste", "w"::equals, inhalt, 4), "Kiste > Buendel");
        assertFalse(Werkzeugschutz.enthaelt("leer", "w"::equals, inhalt, 4));
        assertFalse(Werkzeugschutz.enthaelt(null, "w"::equals, inhalt, 4));
        assertFalse(Werkzeugschutz.enthaelt("tief1", "w"::equals, inhalt, 4), "Grenze");
        assertTrue(Werkzeugschutz.enthaelt("tief1", "w"::equals, inhalt, 5));
    }

    @Test
    @DisplayName("3 - Jede Tat aus Entwurf 1d hat ihren Hoerer, und der Schutz ist angemeldet")
    void hoerer() {
        Set<String> da = new TreeSet<>();
        for (Method m : Werkzeugschutz.class.getDeclaredMethods()) {
            if (m.isAnnotationPresent(EventHandler.class)) {
                da.add(m.getParameterTypes()[0].getSimpleName());
            }
        }
        assertEquals(new TreeSet<>(List.of("InventoryClickEvent", "InventoryDragEvent",
                "InventoryMoveItemEvent", "InventoryPickupItemEvent", "PrepareItemCraftEvent",
                "PrepareAnvilEvent", "PrepareGrindstoneEvent", "PrepareSmithingEvent",
                "CrafterCraftEvent", "PlayerItemDamageEvent", "PlayerItemMendEvent",
                "FurnaceBurnEvent", "PlayerDropItemEvent", "PlayerInteractEntityEvent",
                "PlayerArmorStandManipulateEvent", "PlayerInteractEvent", "PlayerDeathEvent")),
                da);
        assertTrue(quelle("FreimarkenPlugin.java")
                .contains("registerEvents(new Werkzeugschutz(), this);"));
    }

    @Test
    @DisplayName("4 - Warenpruefungen: Kistenshop und Bund-Ankauf (passt), freie Truhe zweimal")
    void waren() {
        String shop = quelle("Shopware.java");
        String passt = shop.substring(shop.indexOf("private static boolean passt("));
        passt = passt.substring(0, passt.indexOf("}"));
        assertTrue(passt.contains("!Werkzeugschutz.ist(stapel)"), passt);
        String truhe = quelle("Truhenwache.java");
        assertEquals(2, truhe.split("Werkzeugschutz[.]ist[(]stapel[)]", -1).length - 1);
    }

    @Test
    @DisplayName("5 - Tod: nur das Stueck selbst bleibt; Beitritt: nur ERLOSCHEN zerfaellt")
    void todUndBeitritt() {
        String q = quelle("Werkzeugschutz.java");
        String tod = q.substring(q.indexOf("public void beimTod("));
        assertTrue(tod.contains("istSelbst(s)") && !tod.contains(" ist(s)"),
                "eine Shulkerkiste mit Werkzeug faellt normal");
        assertTrue(tod.contains("getItemsToKeep().addAll(behalten)"));
        String s = quelle("SchmiedBefehle.java");
        String beitritt = s.substring(s.indexOf("public void beimBeitritt("),
                s.indexOf("public void beimBenutzen("));
        assertTrue(beitritt.contains("== Werkzeugbuch.Gueltigkeit.ERLOSCHEN"));
        assertFalse(beitritt.contains("FREMD"), "ein fremdes Stueck bleibt");
    }

    @Test
    @DisplayName("6 - Bloecke, die aus der Hand nehmen: nur diese, der Rechtsklick bleibt sonst frei")
    void bloecke() {
        for (String art : List.of("DECORATED_POT", "LECTERN", "JUKEBOX", "COMPOSTER",
                "CHISELED_BOOKSHELF", "OAK_SHELF")) {
            assertTrue(Werkzeugschutz.nimmtAusDerHand(art), art);
        }
        for (String art : List.of("STONE", "CHEST", "OAK_DOOR", "BOOKSHELF")) {
            assertFalse(Werkzeugschutz.nimmtAusDerHand(art), art);
        }
    }
}
