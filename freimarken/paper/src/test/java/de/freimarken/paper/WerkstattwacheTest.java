package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Werkstattregel;
import de.freimarken.kern.Werkstattregel.Stueck;
import de.freimarken.kern.Werkstattregel.Weg;
import io.papermc.paper.event.player.PlayerPurchaseEvent;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.BrushableBlock;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.block.BlockDispenseLootEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Wolf;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.event.inventory.PrepareGrindstoneEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerItemMendEvent;
import org.bukkit.event.world.LootGenerateEvent;
import org.bukkit.inventory.AnvilInventory;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.CraftingRecipe;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.GrindstoneInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.inventory.SmithingInventory;
import org.bukkit.inventory.view.AnvilView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Werkstatt-Sperren [07.12.2026, E10/E4] - je Weg eine Ereignisprobe ohne Server.
 *
 * <p>Jede Probe laeuft ZWEIMAL: mit {@code an: true} greift der Riegel, mit {@code an: false}
 * (der Vorgabe) bleibt alles wie in Minecraft. Ohne den zweiten Lauf waere eine Probe gruen,
 * auch wenn der Zweig gar nicht fragte (Lehre riegel-braucht-seinen-zustand).
 *
 * <p>Die {@link Werkstattwache.Hand} ist hier eine Tafel: Jeder Probestapel bekommt sein
 * {@link Stueck} von Hand - Haltbarkeit und Verzauberungen sind ohne Server nicht zu lesen.
 */
@DisplayName("Die Werkstattwache")
class WerkstattwacheTest {

    private final Map<ItemStack, Stueck> tafel = new IdentityHashMap<>();
    /**
     * Rezept und Handelsangebot legen von ihrem Ergebnis ein ABBILD an - dafuer gilt das
     * zuletzt angelegte Stueck derselben Art.
     */
    private final Map<Material, Stueck> nachArt = new HashMap<>();
    private final Map<ItemStack, ItemStack> ohneMending = new IdentityHashMap<>();
    private final List<ItemStack> gefragtOhneMending = new ArrayList<>();
    private Spielerprobe anna;

    private final Werkstattwache.Hand hand = new Werkstattwache.Hand() {
        @Override
        public Stueck lies(ItemStack stueck) {
            if (stueck == null) {
                return Stueck.LEER;
            }
            Stueck gelesen = tafel.get(stueck);
            return gelesen != null ? gelesen
                    : nachArt.getOrDefault(stueck.getType(), Stueck.LEER);
        }

        @Override
        public ItemStack ohneMending(ItemStack stueck) {
            gefragtOhneMending.add(stueck);
            return ohneMending.get(stueck);
        }

        /** Die Probe kann keine Verzauberung bauen - {@code null} steht fuer Mending. */
        @Override
        public boolean istMending(Enchantment verzauberung) {
            return verzauberung == null;
        }

        @Override
        public boolean graviert(ItemStack stueck) {
            return graviert.contains(stueck);
        }

        @Override
        public String name(ItemStack stueck) {
            return stueck == null ? "" : namen.getOrDefault(stueck, "");
        }

        /** Die Wappenmarke prueft WappenBahnAKopieTest [A11]; hier traegt keiner eine. */
        @Override
        public String wappenmarke(ItemStack stueck) {
            return null;
        }

        @Override
        public ItemStack[] crafterRaster(Block crafter) {
            return new ItemStack[0];
        }
    };
    /** Die gravierten Probestapel und die eigenen Namen - je Stapel, nicht je Art. */
    private final java.util.Set<ItemStack> graviert =
            java.util.Collections.newSetFromMap(new IdentityHashMap<>());
    private final Map<ItemStack, String> namen = new IdentityHashMap<>();

    @BeforeEach
    void anna() {
        anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(7));
    }

    private Werkstattwache wache(boolean an) {
        return new Werkstattwache(new Werkstattregel.Werte(an, EnumSet.allOf(Weg.class), ""),
                hand, Sprachprobe.spracheAusDemJar());
    }

    private ItemStack stapel(Material art, Stueck wie) {
        ItemStack stueck = new Wesenprobe.Probestapel(art);
        tafel.put(stueck, wie);
        nachArt.put(art, wie);
        return stueck;
    }

    private ItemStack werkzeug(int schaden, boolean mending) {
        return stapel(Material.DIAMOND_PICKAXE,
                new Stueck("diamond_pickaxe", true, schaden, mending));
    }

    private ItemStack vorlage() {
        return stapel(Material.SENTRY_ARMOR_TRIM_SMITHING_TEMPLATE,
                new Stueck("sentry_armor_trim_smithing_template", false, 0, false));
    }

    private ItemStack mendingBuch() {
        return stapel(Material.ENCHANTED_BOOK, new Stueck("enchanted_book", false, 0, true));
    }

    private ItemStack schlicht(Material art) {
        return stapel(art, new Stueck(art.name().toLowerCase(java.util.Locale.ROOT), false, 0,
                false));
    }

    @SuppressWarnings("unchecked")
    private static <T> T stell(Class<T> art, Map<String, Function<Object[], Object>> antworten) {
        return (T) Proxy.newProxyInstance(WerkstattwacheTest.class.getClassLoader(),
                new Class<?>[] {art}, (eigen, methode, werte) -> {
                    var antwort = antworten.get(methode.getName());
                    if (antwort != null) {
                        return antwort.apply(werte);
                    }
                    return switch (methode.getName()) {
                        case "toString" -> art.getSimpleName() + "-Probe";
                        case "hashCode" -> System.identityHashCode(eigen);
                        case "equals" -> eigen == (werte == null ? null : werte[0]);
                        default -> throw new UnsupportedOperationException(
                                "WerkstattwacheTest beantwortet " + art.getSimpleName() + "."
                                        + methode.getName() + " nicht");
                    };
                });
    }

    private <T extends InventoryView> T sicht(Class<T> art, Inventory oben) {
        Map<String, Function<Object[], Object>> antworten = new HashMap<>();
        antworten.put("getPlayer", w -> anna.spieler());
        antworten.put("getTopInventory", w -> oben);
        return stell(art, antworten);
    }

    private static Block block() {
        return stell(Block.class, Map.of());
    }

    // --- Amboss -------------------------------------------------------------------

    private PrepareAnvilEvent amboss(ItemStack erst, ItemStack ergebnis) {
        return amboss(erst, null, ergebnis);
    }

    private PrepareAnvilEvent amboss(ItemStack erst, ItemStack zweit, ItemStack ergebnis) {
        Map<String, Function<Object[], Object>> antworten = new HashMap<>();
        antworten.put("getFirstItem", w -> erst);
        antworten.put("getSecondItem", w -> zweit);
        AnvilInventory inventar = stell(AnvilInventory.class, antworten);
        return new PrepareAnvilEvent(sicht(AnvilView.class, inventar), ergebnis);
    }

    @Test
    @DisplayName("Amboss: der Uebertrag beschaedigt -> frisch ist gesperrt, frisch + frisch und"
            + " Buch bleiben")
    void ambossUebertrag() {
        var uebertrag = amboss(werkzeug(0, false), werkzeug(1500, false), werkzeug(0, false));
        wache(true).beimAmboss(uebertrag);
        assertNull(uebertrag.getResult());
        assertEquals(List.of("&#e3c57eReparieren kann hier nur der Schmied in Altfurt"),
                anna.handbalkenBild());

        ItemStack zusammen = werkzeug(0, false);
        var frisch = amboss(werkzeug(0, false), werkzeug(0, false), zusammen);
        wache(true).beimAmboss(frisch);
        assertSame(zusammen, frisch.getResult());

        ItemStack mitBuch = werkzeug(500, false);
        var buch = amboss(werkzeug(500, false), schlicht(Material.ENCHANTED_BOOK), mitBuch);
        wache(true).beimAmboss(buch);
        assertSame(mitBuch, buch.getResult());
    }

    @Test
    @DisplayName("Vorlagen-Sperre beim Tod NUR beim Grossen Waechter - ein Spieler behaelt seine Beute")
    void nurGrosserWaechter() {
        LivingEntity gestorben = stell(org.bukkit.entity.Player.class, Map.of());
        ItemStack fisch = schlicht(Material.COD);
        var sterben = new EntityDeathEvent(gestorben, null,
                new ArrayList<>(List.of(vorlage(), fisch)));
        wache(true).beimTod(sterben);
        assertEquals(2, sterben.getDrops().size(), "der Spieler behaelt seine Vorlage in der Beute");
        assertFalse(Werkstattwache.nurGrosserWaechter(stell(org.bukkit.entity.Zombie.class,
                Map.of())));
        assertTrue(Werkstattwache.nurGrosserWaechter(stell(org.bukkit.entity.ElderGuardian.class,
                Map.of())));
        String quelle = Quellen.text(Quellen.alleDateien().stream()
                .filter(d -> d.getFileName().toString().equals("Werkstattwache.java"))
                .findFirst().orElseThrow());
        int tod = quelle.indexOf("public void beimTod(EntityDeathEvent ereignis) {");
        assertTrue(tod > 0);
        int frage = quelle.indexOf("nurGrosserWaechter(ereignis.getEntity())", tod);
        int sperre = quelle.indexOf("werte.sperrt(Weg.VORLAGEN_MOBS)", tod);
        assertTrue(frage > tod && frage < sperre, "die Frage steht VOR der Sperre");
    }

    @Test
    @DisplayName("Amboss: ein graviertes Stueck wird nicht umbenannt - ein Buch darauf bleibt")
    void ambossGravur() {
        ItemStack schwert = werkzeug(0, false);
        graviert.add(schwert);
        namen.put(schwert, "Klinge");
        ItemStack umbenannt = werkzeug(0, false);
        namen.put(umbenannt, "Anders");
        var an = amboss(schwert, umbenannt);
        wache(true).beimAmboss(an);
        assertNull(an.getResult());
        assertEquals(List.of("&#e3c57eEin graviertes Stueck behaelt seinen Namen - der Schmied"
                + " nimmt die Gravur ab"), anna.handbalkenBild());

        ItemStack mitBuch = werkzeug(0, false);
        namen.put(mitBuch, "Klinge");
        var buch = amboss(schwert, schlicht(Material.ENCHANTED_BOOK), mitBuch);
        wache(true).beimAmboss(buch);
        assertSame(mitBuch, buch.getResult());

        // Ohne Gravur darf umbenannt werden.
        ItemStack frei = werkzeug(0, false);
        ItemStack neu = werkzeug(0, false);
        namen.put(neu, "Anders");
        var ungraviert = amboss(frei, neu);
        wache(true).beimAmboss(ungraviert);
        assertSame(neu, ungraviert.getResult());

        ItemStack aus = werkzeug(0, false);
        namen.put(aus, "Anders");
        var ohne = amboss(schwert, aus);
        wache(false).beimAmboss(ohne);
        assertSame(aus, ohne.getResult());
    }

    private PlayerInteractEntityEvent wolfsklick(ItemStack inHand, ItemStack panzer,
                                                 EquipmentSlot welche, boolean wolf) {
        PlayerInventory inventar = stell(PlayerInventory.class,
                Map.of("getItem", w -> w[0] == welche ? inHand : null));
        Map<String, Function<Object[], Object>> spieler = new HashMap<>();
        spieler.put("getInventory", w -> inventar);
        spieler.put("getUniqueId", w -> anna.spieler().getUniqueId());
        spieler.put("sendActionBar", w -> {
            anna.spieler().sendActionBar((net.kyori.adventure.text.Component) w[0]);
            return null;
        });
        EntityEquipment ausruestung = stell(EntityEquipment.class,
                Map.of("getItem", w -> w[0] == EquipmentSlot.BODY ? panzer : null));
        Entity ziel = wolf ? stell(Wolf.class, Map.of("getEquipment", w -> ausruestung))
                : stell(Entity.class, Map.of());
        return new PlayerInteractEntityEvent(stell(Player.class, spieler), ziel, welche);
    }

    @Test
    @DisplayName("Wolf: Hornschild auf beschaedigten Panzer gesperrt, mit beiden Haenden -"
            + " sonst bleibt der Klick")
    void wolfspanzer() {
        ItemStack panzer = stapel(Material.WOLF_ARMOR, new Stueck("wolf_armor", true, 20, false));
        Werkstattwache eine = wache(true);
        for (EquipmentSlot welche : List.of(EquipmentSlot.HAND, EquipmentSlot.OFF_HAND)) {
            var klick = wolfsklick(schlicht(Material.ARMADILLO_SCUTE), panzer, welche, true);
            eine.beimWolf(klick);
            assertTrue(klick.isCancelled(), welche.name());
        }
        assertEquals(List.of("&#e3c57eReparieren kann hier nur der Schmied in Altfurt"),
                anna.handbalkenBild());
        // Heiler Panzer, anderer Gegenstand, kein Wolf, Werkstatt aus: bleibt.
        ItemStack heil = stapel(Material.WOLF_ARMOR, new Stueck("wolf_armor", true, 0, false));
        var heilKlick = wolfsklick(schlicht(Material.ARMADILLO_SCUTE), heil,
                EquipmentSlot.HAND, true);
        wache(true).beimWolf(heilKlick);
        assertFalse(heilKlick.isCancelled());
        var knochen = wolfsklick(schlicht(Material.BONE), panzer, EquipmentSlot.HAND, true);
        wache(true).beimWolf(knochen);
        assertFalse(knochen.isCancelled());
        var anderes = wolfsklick(schlicht(Material.ARMADILLO_SCUTE), panzer,
                EquipmentSlot.HAND, false);
        wache(true).beimWolf(anderes);
        assertFalse(anderes.isCancelled());
        var aus = wolfsklick(schlicht(Material.ARMADILLO_SCUTE), panzer, EquipmentSlot.HAND,
                true);
        wache(false).beimWolf(aus);
        assertFalse(aus.isCancelled());
    }

    @Test
    @DisplayName("Amboss: Ausbessern ist gesperrt, mit Hinweis auf den Schmied - aus laesst es")
    void ambossReparatur() {
        var an = amboss(werkzeug(500, false), werkzeug(0, false));
        wache(true).beimAmboss(an);
        assertNull(an.getResult());
        assertEquals(List.of("&#e3c57eReparieren kann hier nur der Schmied in Altfurt"),
                anna.handbalkenBild());

        ItemStack ergebnis = werkzeug(0, false);
        var aus = amboss(werkzeug(500, false), ergebnis);
        wache(false).beimAmboss(aus);
        assertSame(ergebnis, aus.getResult());
    }

    @Test
    @DisplayName("Amboss: Umbenennen und Buch ohne Mending bleiben")
    void ambossUmbenennen() {
        ItemStack ergebnis = werkzeug(500, false);
        var ereignis = amboss(werkzeug(500, false), ergebnis);
        wache(true).beimAmboss(ereignis);
        assertSame(ergebnis, ereignis.getResult());
        assertEquals(List.of(), anna.handbalkenBild());
    }

    @Test
    @DisplayName("Amboss: ein Mending-Buch auf ein Stueck ohne Mending ist gesperrt")
    void ambossMending() {
        var an = amboss(werkzeug(0, false), werkzeug(0, true));
        wache(true).beimAmboss(an);
        assertNull(an.getResult());
        assertEquals(List.of("&#e3c57eMending wirkt hier nicht - der Schmied in Altfurt"
                + " repariert"), anna.handbalkenBild());

        ItemStack ergebnis = werkzeug(0, true);
        var aus = amboss(werkzeug(0, false), ergebnis);
        wache(false).beimAmboss(aus);
        assertSame(ergebnis, aus.getResult());
    }

    // --- Schleifstein -------------------------------------------------------------

    private PrepareGrindstoneEvent schleifstein(ItemStack oben, ItemStack unten,
                                                ItemStack ergebnis) {
        GrindstoneInventory inventar = stell(GrindstoneInventory.class,
                Map.of("getUpperItem", w -> oben, "getLowerItem", w -> unten));
        return new PrepareGrindstoneEvent(sicht(InventoryView.class, inventar), ergebnis);
    }

    @Test
    @DisplayName("Schleifstein: zwei Stuecke sind gesperrt, eines allein entzaubert")
    void schleifstein() {
        var zwei = schleifstein(werkzeug(0, false), werkzeug(900, false), werkzeug(0, false));
        wache(true).beimSchleifstein(zwei);
        assertNull(zwei.getResult());
        assertEquals(1, anna.handbalkenBild().size());

        ItemStack ergebnis = werkzeug(300, false);
        var eines = schleifstein(werkzeug(300, true), null, ergebnis);
        wache(true).beimSchleifstein(eines);
        assertSame(ergebnis, eines.getResult());

        ItemStack frei = werkzeug(0, false);
        var aus = schleifstein(werkzeug(0, false), werkzeug(900, false), frei);
        wache(false).beimSchleifstein(aus);
        assertSame(frei, aus.getResult());
    }

    // --- Werkbank -----------------------------------------------------------------

    private final List<Object> gesetzt = new ArrayList<>();

    private PrepareItemCraftEvent werkbank(ItemStack ergebnis, boolean reparatur) {
        Map<String, Function<Object[], Object>> antworten = new HashMap<>();
        antworten.put("getResult", w -> ergebnis);
        antworten.put("getMatrix", w -> new ItemStack[0]);
        antworten.put("setResult", w -> {
            gesetzt.add(w[0] == null ? "leer" : w[0]);
            return null;
        });
        CraftingInventory inventar = stell(CraftingInventory.class, antworten);
        return new PrepareItemCraftEvent(inventar, sicht(InventoryView.class, inventar),
                reparatur);
    }

    @Test
    @DisplayName("Werkbank: das Reparaturrezept ist gesperrt")
    void werkbankReparatur() {
        wache(true).beimBasteln(werkbank(werkzeug(0, false), true));
        assertEquals(List.of("leer"), gesetzt);
        assertEquals(List.of("&#e3c57eReparieren kann hier nur der Schmied in Altfurt"),
                anna.handbalkenBild());
        wache(false).beimBasteln(werkbank(werkzeug(0, false), true));
        assertEquals(List.of("leer"), gesetzt);
        // Ein gewoehnliches Rezept bleibt.
        wache(true).beimBasteln(werkbank(werkzeug(0, false), false));
        assertEquals(List.of("leer"), gesetzt);
    }

    @Test
    @DisplayName("Werkbank: eine Vorlage vervielfaeltigen ist gesperrt")
    void werkbankVorlage() {
        wache(true).beimBasteln(werkbank(vorlage(), false));
        assertEquals(List.of("leer"), gesetzt);
        assertEquals(List.of("&#e3c57eVerzierungen bringt der Schmied in Altfurt an"),
                anna.handbalkenBild());
        wache(false).beimBasteln(werkbank(vorlage(), false));
        // Die Netherit-Aufwertung bleibt kopierbar.
        wache(true).beimBasteln(werkbank(schlicht(Material.NETHERITE_UPGRADE_SMITHING_TEMPLATE),
                false));
        assertEquals(List.of("leer"), gesetzt);
    }

    // --- Crafter ------------------------------------------------------------------

    private static CraftingRecipe rezept(String schluessel, ItemStack ergebnis) {
        return new CraftingRecipe(NamespacedKey.fromString(schluessel), ergebnis) {
        };
    }

    @Test
    @DisplayName("Crafter: Reparaturrezept und Vorlage sind gesperrt, anderes bleibt")
    void crafter() {
        ItemStack heil = werkzeug(0, false);
        var reparatur = new CrafterCraftEvent(block(), rezept("minecraft:repair_item", heil),
                heil);
        wache(true).beimCrafter(reparatur);
        assertTrue(reparatur.isCancelled());

        ItemStack kopie = vorlage();
        var vorlage = new CrafterCraftEvent(block(),
                rezept("minecraft:sentry_armor_trim_smithing_template", kopie), kopie);
        wache(true).beimCrafter(vorlage);
        assertTrue(vorlage.isCancelled());

        ItemStack brot = schlicht(Material.BREAD);
        var anderes = new CrafterCraftEvent(block(), rezept("minecraft:bread", brot), brot);
        wache(true).beimCrafter(anderes);
        assertFalse(anderes.isCancelled());

        var aus = new CrafterCraftEvent(block(), rezept("minecraft:repair_item", heil), heil);
        wache(false).beimCrafter(aus);
        assertFalse(aus.isCancelled());
    }

    // --- Mending ------------------------------------------------------------------

    @Test
    @DisplayName("Mending-Wirkung: abgebrochen, der Hinweis kommt selten")
    void mendingWirkung() {
        Werkstattwache wache = wache(true);
        var erste = new PlayerItemMendEvent(anna.spieler(), werkzeug(100, true),
                EquipmentSlot.HAND, null, 2, 1);
        wache.beimAusbessern(erste);
        assertTrue(erste.isCancelled());
        var zweite = new PlayerItemMendEvent(anna.spieler(), werkzeug(98, true),
                EquipmentSlot.HAND, null, 2, 1);
        wache.beimAusbessern(zweite);
        assertTrue(zweite.isCancelled());
        assertEquals(List.of("&#e3c57eMending wirkt hier nicht - der Schmied in Altfurt"
                + " repariert"), anna.handbalkenBild());

        var aus = new PlayerItemMendEvent(anna.spieler(), werkzeug(100, true),
                EquipmentSlot.HAND, null, 2, 1);
        wache(false).beimAusbessern(aus);
        assertFalse(aus.isCancelled());
    }

    @Test
    @DisplayName("Handel: ein Angebot mit Mending wird nicht verkauft")
    void handel() {
        var mending = new PlayerPurchaseEvent(anna.spieler(), null,
                new MerchantRecipe(mendingBuch(), 1), true, true);
        wache(true).beimHandel(mending);
        assertTrue(mending.isCancelled());

        var anderes = new PlayerPurchaseEvent(anna.spieler(), null,
                new MerchantRecipe(schlicht(Material.BREAD), 1), true, true);
        wache(true).beimHandel(anderes);
        assertFalse(anderes.isCancelled());

        var aus = new PlayerPurchaseEvent(anna.spieler(), null,
                new MerchantRecipe(mendingBuch(), 1), true, true);
        wache(false).beimHandel(aus);
        assertFalse(aus.isCancelled());
    }

    @Test
    @DisplayName("Verzauberungstisch: Mending faellt aus dem Angebot")
    void verzauberungstisch() {
        Map<Enchantment, Integer> angebot = new HashMap<>();
        angebot.put(null, 1);
        var ereignis = new EnchantItemEvent(anna.spieler(), null, block(), werkzeug(0, false),
                30, angebot, null, 1, 2);
        wache(true).beimVerzaubern(ereignis);
        assertTrue(ereignis.getEnchantsToAdd().isEmpty());
        assertTrue(ereignis.isCancelled());

        Map<Enchantment, Integer> aus = new HashMap<>();
        aus.put(null, 1);
        var ungesperrt = new EnchantItemEvent(anna.spieler(), null, block(),
                werkzeug(0, false), 30, aus, null, 1, 2);
        wache(false).beimVerzaubern(ungesperrt);
        assertEquals(1, ungesperrt.getEnchantsToAdd().size());
        assertFalse(ungesperrt.isCancelled());
    }

    private Item fang(ItemStack drin, List<String> mitschrift) {
        ItemStack[] stapel = {drin};
        Map<String, Function<Object[], Object>> antworten = new HashMap<>();
        antworten.put("getItemStack", w -> stapel[0]);
        antworten.put("setItemStack", w -> {
            stapel[0] = (ItemStack) w[0];
            mitschrift.add("gesetzt");
            return null;
        });
        antworten.put("remove", w -> {
            mitschrift.add("entfernt");
            return null;
        });
        return stell(Item.class, antworten);
    }

    @Test
    @DisplayName("Angeln: Mending wird ersetzt, ein Buch ohne Ersatz faellt weg")
    void angeln() {
        ItemStack buch = mendingBuch();
        ItemStack ersatz = schlicht(Material.ENCHANTED_BOOK);
        ohneMending.put(buch, ersatz);
        List<String> mitschrift = new ArrayList<>();
        Item gefangen = fang(buch, mitschrift);
        wache(true).beimAngeln(new PlayerFishEvent(anna.spieler(), gefangen,
                Wesenprobe.angel(true), PlayerFishEvent.State.CAUGHT_FISH));
        assertSame(ersatz, gefangen.getItemStack());

        List<String> weg = new ArrayList<>();
        wache(true).beimAngeln(new PlayerFishEvent(anna.spieler(), fang(mendingBuch(), weg),
                Wesenprobe.angel(true), PlayerFishEvent.State.CAUGHT_FISH));
        assertEquals(List.of("entfernt"), weg);

        List<String> aus = new ArrayList<>();
        wache(false).beimAngeln(new PlayerFishEvent(anna.spieler(), fang(mendingBuch(), aus),
                Wesenprobe.angel(true), PlayerFishEvent.State.CAUGHT_FISH));
        assertEquals(List.of(), aus);
    }

    // --- Beute --------------------------------------------------------------------

    @Test
    @DisplayName("Strukturtruhe: Vorlagen heraus, Mending ersetzt, anderes bleibt")
    void beute() {
        ItemStack brot = schlicht(Material.BREAD);
        ItemStack buch = mendingBuch();
        ItemStack ersatz = schlicht(Material.ENCHANTED_BOOK);
        ohneMending.put(buch, ersatz);
        var ereignis = new LootGenerateEvent(null, null, null, null, null,
                new ArrayList<>(List.of(brot, vorlage(), buch, mendingBuch())), false);
        wache(true).beimBeutefuellen(ereignis);
        assertEquals(List.of(brot, ersatz), ereignis.getLoot());

        List<ItemStack> unberuehrt = new ArrayList<>(List.of(brot, vorlage(), buch));
        var aus = new LootGenerateEvent(null, null, null, null, null, unberuehrt, false);
        wache(false).beimBeutefuellen(aus);
        assertEquals(3, aus.getLoot().size());
    }

    @Test
    @DisplayName("Tresor der Pruefkammer: Vorlagen und Mending heraus")
    void tresor() {
        ItemStack brot = schlicht(Material.BREAD);
        var ereignis = new BlockDispenseLootEvent(anna.spieler(), block(),
                new ArrayList<>(List.of(vorlage(), brot, mendingBuch())), null);
        wache(true).beimTresor(ereignis);
        assertEquals(List.of(brot), ereignis.getDispensedLoot());

        var aus = new BlockDispenseLootEvent(anna.spieler(), block(),
                new ArrayList<>(List.of(vorlage(), brot)), null);
        wache(false).beimTresor(aus);
        assertEquals(2, aus.getDispensedLoot().size());
    }

    @Test
    @DisplayName("Grosser Waechter: die Vorlage faellt nicht")
    void mobs() {
        LivingEntity waechter = stell(org.bukkit.entity.ElderGuardian.class, Map.of());
        ItemStack fisch = schlicht(Material.COD);
        var ereignis = new EntityDeathEvent(waechter, null,
                new ArrayList<>(List.of(vorlage(), fisch)));
        wache(true).beimTod(ereignis);
        assertEquals(List.of(fisch), ereignis.getDrops());

        var aus = new EntityDeathEvent(waechter, null,
                new ArrayList<>(List.of(vorlage(), fisch)));
        wache(false).beimTod(aus);
        assertEquals(2, aus.getDrops().size());
    }

    @Test
    @DisplayName("Archaeologie: die Vorlage aus verdaechtigem Sand faellt nicht")
    void archaeologie() {
        Item vorlage = fang(vorlage(), new ArrayList<>());
        Item scherbe = fang(schlicht(Material.ANGLER_POTTERY_SHERD), new ArrayList<>());
        BrushableBlock sand = stell(BrushableBlock.class, Map.of());
        var ereignis = new BlockDropItemEvent(block(), sand, anna.spieler(),
                new ArrayList<>(List.of(vorlage, scherbe)));
        wache(true).beimBlockfund(ereignis);
        assertEquals(List.of(scherbe), ereignis.getItems());

        // Eine abgebaute Kiste mit einer alten Vorlage: Die bleibt - keine Enteignung.
        var kiste = new BlockDropItemEvent(block(), stell(BlockState.class, Map.of()),
                anna.spieler(), new ArrayList<>(List.of(vorlage, scherbe)));
        wache(true).beimBlockfund(kiste);
        assertEquals(2, kiste.getItems().size());

        var aus = new BlockDropItemEvent(block(), sand, anna.spieler(),
                new ArrayList<>(List.of(vorlage, scherbe)));
        wache(false).beimBlockfund(aus);
        assertEquals(2, aus.getItems().size());
    }

    // --- Schmiedetisch ------------------------------------------------------------

    private PrepareSmithingEvent schmiedetisch(ItemStack vorlage, ItemStack ergebnis) {
        SmithingInventory inventar = stell(SmithingInventory.class,
                Map.of("getInputTemplate", w -> vorlage));
        return new PrepareSmithingEvent(sicht(InventoryView.class, inventar), ergebnis);
    }

    @Test
    @DisplayName("Schmiedetisch: Verzieren gesperrt, Netherit-Aufwertung bleibt")
    void schmiedetisch() {
        var verzieren = schmiedetisch(vorlage(), werkzeug(0, false));
        wache(true).beimSchmiedetisch(verzieren);
        assertNull(verzieren.getResult());
        assertEquals(List.of("&#e3c57eVerzierungen bringt der Schmied in Altfurt an"),
                anna.handbalkenBild());

        ItemStack netherit = werkzeug(0, false);
        var aufwerten = schmiedetisch(schlicht(Material.NETHERITE_UPGRADE_SMITHING_TEMPLATE),
                netherit);
        wache(true).beimSchmiedetisch(aufwerten);
        assertSame(netherit, aufwerten.getResult());

        ItemStack frei = werkzeug(0, false);
        var aus = schmiedetisch(vorlage(), frei);
        wache(false).beimSchmiedetisch(aus);
        assertSame(frei, aus.getResult());
    }

    // --- Datei und Anschluss -----------------------------------------------------

    private static YamlConfiguration jarConfig() throws Exception {
        try (var strom = WerkstattwacheTest.class.getResourceAsStream("/config.yml")) {
            assertNotNull(strom, "config.yml liegt bei den Ressourcen");
            return YamlConfiguration.loadConfiguration(
                    new InputStreamReader(strom, StandardCharsets.UTF_8));
        }
    }

    @Test
    @DisplayName("Vorgabe: AN seit dem Schmied (J2), Reparatur und Mending eingetragen,"
            + " Ersatz unbreaking")
    void vorgabe() throws Exception {
        List<String> klagen = new ArrayList<>();
        var werte = Werkstattwache.werteAus(jarConfig().getConfigurationSection("werkstatt"),
                klagen);
        assertEquals(List.of(), klagen);
        // Seit J2 steht der Schmied - die Sperren gelten ab Werk.
        assertTrue(werte.an());
        // Die Verzierungs-Wege seit dem Verzieren beim Schmied (J3) - die Archaeologie erst
        // nach der Messung am Probeserver.
        assertEquals(EnumSet.of(Weg.AMBOSS_REPARATUR, Weg.SCHLEIFSTEIN, Weg.WERKBANK_REPARATUR,
                Weg.CRAFTER_REPARATUR, Weg.MENDING_WIRKUNG, Weg.MENDING_AMBOSS,
                Weg.MENDING_BEUTE, Weg.MENDING_ANGELN, Weg.MENDING_TRESOR, Weg.MENDING_HANDEL,
                Weg.MENDING_VERZAUBERUNGSTISCH, Weg.VORLAGEN_BEUTE, Weg.VORLAGEN_TRESOR,
                Weg.VORLAGEN_MOBS, Weg.VORLAGEN_WERKBANK, Weg.VORLAGEN_CRAFTER,
                Weg.SCHMIEDETISCH_VERZIERUNG, Weg.WOLFSPANZER_SCHUPPE, Weg.GRAVUR_UMBENENNEN),
                EnumSet.copyOf(werte.gesperrt()));
        assertEquals("unbreaking", werte.mendingErsatz());
        for (Weg weg : Weg.values()) {
            assertEquals(werte.gesperrt().contains(weg), werte.sperrt(weg), weg.datei());
        }
    }

    @Test
    @DisplayName("Datei: ohne Abschnitt aus; ein falsches an-Wort wird beklagt")
    void datei() {
        List<String> klagen = new ArrayList<>();
        assertFalse(Werkstattwache.werteAus(null, klagen).an());
        assertEquals(List.of(), klagen);
        YamlConfiguration datei = new YamlConfiguration();
        datei.set("werkstatt.an", "ja");
        datei.set("werkstatt.sperren", List.of("schleifstein", "zauber"));
        var werte = Werkstattwache.werteAus(datei.getConfigurationSection("werkstatt"),
                klagen);
        assertFalse(werte.an());
        assertEquals(2, klagen.size(), klagen.toString());
        assertTrue(klagen.get(0).startsWith("werkstatt.an: 'ja'"), klagen.get(0));
        assertTrue(klagen.get(1).startsWith("werkstatt.sperren: 'zauber'"), klagen.get(1));
    }

    /** Welcher Zuhoerer welche Wege fragt - ein vertauschter Weg macht die Tafel rot. */
    private static final Map<String, List<String>> WEGE_JE_ZUHOERER = Map.ofEntries(
            Map.entry("beimAmboss", List.of("AMBOSS_REPARATUR", "MENDING_AMBOSS",
                    "GRAVUR_UMBENENNEN")),
            Map.entry("beimWolf", List.of("WOLFSPANZER_SCHUPPE")),
            Map.entry("beimSchleifstein", List.of("SCHLEIFSTEIN")),
            Map.entry("beimBasteln", List.of("WERKBANK_REPARATUR", "VORLAGEN_WERKBANK")),
            Map.entry("beimCrafter", List.of("CRAFTER_REPARATUR", "VORLAGEN_CRAFTER")),
            Map.entry("beimAusbessern", List.of("MENDING_WIRKUNG")),
            Map.entry("beimHandel", List.of("MENDING_HANDEL")),
            Map.entry("beimVerzaubern", List.of("MENDING_VERZAUBERUNGSTISCH")),
            Map.entry("beimAngeln", List.of("MENDING_ANGELN")),
            Map.entry("beimBeutefuellen", List.of("VORLAGEN_BEUTE", "MENDING_BEUTE")),
            Map.entry("beimTresor", List.of("VORLAGEN_TRESOR", "MENDING_TRESOR")),
            Map.entry("beimTod", List.of("VORLAGEN_MOBS")),
            Map.entry("beimBlockfund", List.of("VORLAGEN_ARCHAEOLOGIE")),
            Map.entry("beimSchmiedetisch", List.of("SCHMIEDETISCH_VERZIERUNG")));

    @Test
    @DisplayName("Jeder Weg hat genau einen Zuhoerer")
    void jederWegEinmal() {
        List<String> alle = new ArrayList<>();
        WEGE_JE_ZUHOERER.values().forEach(alle::addAll);
        assertEquals(Weg.values().length, alle.size());
        for (Weg weg : Weg.values()) {
            assertTrue(alle.contains(weg.name()), weg.name());
        }
    }

    /**
     * Jeder Zuhoerer fragt die Regel UND greift ein - und das Plugin meldet die Wache an
     * (Lehre regel-ohne-anschluss). Die Zahl der Zuhoerer steht hier, damit ein neuer Weg
     * diese Tafel rot macht.
     */
    @Test
    @DisplayName("Anschluss: 14 Zuhoerer fragen werte.sperrt, das Plugin meldet die Wache an")
    void anschluss() throws Exception {
        List<String> zuhoerer = new ArrayList<>();
        for (Method methode : Werkstattwache.class.getDeclaredMethods()) {
            if (methode.isAnnotationPresent(EventHandler.class)) {
                zuhoerer.add(methode.getName());
            }
        }
        assertEquals(14, zuhoerer.size(), zuhoerer.toString());
        String quelle = Files.readString(Path.of("src/main/java/de/freimarken/paper/"
                + "Werkstattwache.java"));
        for (String name : zuhoerer) {
            Matcher rumpf = Pattern.compile("public void " + name
                    + "\\([^)]*\\) \\{(.*?)\\n    \\}\\n", Pattern.DOTALL).matcher(quelle);
            assertTrue(rumpf.find(), name);
            String text = rumpf.group(1);
            List<String> gefragt = new ArrayList<>();
            Matcher weg = Pattern.compile("Weg\\.([A-Z_]+)").matcher(text);
            while (weg.find()) {
                gefragt.add(weg.group(1));
            }
            assertEquals(WEGE_JE_ZUHOERER.get(name), gefragt, name);
            assertTrue(text.contains("werte.sperrt(Weg.") || text.contains("bereinige("),
                    name + " fragt keinen Weg");
            assertTrue(text.contains("setCancelled(true)") || text.contains("setResult(null)")
                    || text.contains("removeIf(") || text.contains("setLoot(")
                    || text.contains("setDispensedLoot(") || text.contains("setItemStack("),
                    name + " greift nicht ein");
        }
        String plugin = Files.readString(Path.of("src/main/java/de/freimarken/paper/"
                + "FreimarkenPlugin.java"));
        assertTrue(plugin.contains("new Werkstattwache(werte, hand, sprache), this)"));
        assertTrue(plugin.contains("        richteWerkstattEin();\n"));
    }
}
