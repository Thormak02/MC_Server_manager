package de.freimarken.paper;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.DoubleChest;
import org.bukkit.block.ShulkerBox;
import org.bukkit.entity.Entity;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.FurnaceBurnEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryPickupItemEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareGrindstoneEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerItemMendEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.BundleMeta;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * Der Schutz der Spezialwerkzeuge [08.12.2026, E3, J5b]. Ein Werkzeug ist an seinen Kaeufer
 * gebunden (Entscheidung E3); die Wahrheit ueber Abnutzung und Besitzer steht in der
 * Datenbank. Darum darf das Stueck nur dorthin, wo es niemand anderem nuetzt und kein
 * Vanilla-Weg es veraendert.
 *
 * <p><b>Eine WEISSLISTE statt einer Ausschlussliste</b> (Entwurf 1 d): Das Stueck darf nur
 * in den eigenen Rucksack, das eigene 2x2-Feld (Ergebnis trotzdem leer), die Enderkiste und
 * in ECHTE Truhen, Faesser und Shulkerkisten - echt heisst: Ihr Halter ist ein Block oder
 * ein Wesen (Truhenlore). Jedes Fenster des Plugins hat einen eigenen Halter und ist darum
 * abgewiesen, auch wenn es als Truhe gezeichnet wird: Handel, Menues. Ausnahme (Entscheidung
 * des Nutzers, 08.12.2026): das EIGENE Bankfach. Jede
 * andere Art (Kartentisch - Papier ist dort Zutat -, Amboss, Dorfbewohner, Ofen,
 * Trichter ...) ebenso.
 *
 * <p><b>EINE Frage</b> ({@link #ist}, wie {@code Leihgaben.istLeihgabe}): sie schaut auch
 * IN Shulkerkisten und Buendel, sonst ginge ein gebundenes Werkzeug in einer Kiste ueber
 * den Ladentisch. Die Warenpruefungen ({@code Shopware.passt} fuer Kistenshop und
 * Bund-Ankauf, die freie Truhe) fragen dieselbe Methode.
 *
 * <p>Leise wie die Leihgaben: Ein abgewiesener Klick braucht keinen Satz.
 */
final class Werkzeugschutz implements Listener {

    /** So tief wird in Behaelter geschaut (Buendel im Buendel in der Shulkerkiste). */
    static final int TIEFE = 4;

    /** Diese Arten sind immer erlaubt - sie gehoeren nur dem Spieler selbst. */
    static final Set<String> EIGENE = Set.of("PLAYER", "CRAFTING", "ENDER_CHEST");
    /** Diese Arten nur mit einem echten Halter (Block oder Wesen). */
    static final Set<String> BEHAELTER = Set.of("CHEST", "BARREL", "SHULKER_BOX");

    /**
     * Der Grundstoff JEDES Spezialwerkzeugs - {@link SchmiedBefehle} baut daraus, und der
     * Vorfilter unten fragt ihn [08.12.2026, Gutachten last].
     */
    static final org.bukkit.Material WERKZEUGSTOFF = org.bukkit.Material.PAPER;

    /**
     * Ob ein Stapel dieser Art selbst ein Werkzeug sein kann - der Vorfilter VOR jedem
     * getItemMeta: Trichter und Sortieranlagen bewegen fast nur anderes, und jede
     * Meta-Kopie (bei Shulkerkisten samt 27 Plaetzen) kostet.
     */
    static boolean kannWerkzeugSein(String art) {
        return WERKZEUGSTOFF.name().equals(art);
    }

    /** Ob ein Stapel dieser Art etwas enthalten kann: Shulkerkisten und Buendel jeder Farbe. */
    static boolean kannEnthalten(String art) {
        return art != null && (art.endsWith("SHULKER_BOX") || art.endsWith("BUNDLE"));
    }

    // --- Die EINE Frage ------------------------------------------------------------------

    /** Ob dieser Stapel selbst ein Spezialwerkzeug ist. */
    static boolean istSelbst(ItemStack stapel) {
        if (stapel == null || !kannWerkzeugSein(stapel.getType().name()) || stapel.isEmpty()
                || !stapel.hasItemMeta()) {
            return false;
        }
        ItemMeta bauplan = stapel.getItemMeta();
        return bauplan != null
                && bauplan.getPersistentDataContainer().has(SchmiedBefehle.WERKZEUGMARKE);
    }

    /** Ob dieser Stapel ein Spezialwerkzeug ist ODER eines enthaelt (Shulkerkiste, Buendel). */
    static boolean ist(ItemStack stapel) {
        return enthaelt(stapel, Werkzeugschutz::istSelbst, Werkzeugschutz::inhalt, TIEFE);
    }

    /** Die Regel ohne Bukkit - pruefbar: selbst markiert oder in der Tiefe darin. */
    static <T> boolean enthaelt(T stueck, Predicate<T> markiert, Function<T, List<T>> inhalt,
                                int tiefe) {
        if (stueck == null) {
            return false;
        }
        if (markiert.test(stueck)) {
            return true;
        }
        if (tiefe <= 0) {
            return false;
        }
        for (T darin : inhalt.apply(stueck)) {
            if (enthaelt(darin, markiert, inhalt, tiefe - 1)) {
                return true;
            }
        }
        return false;
    }

    private static List<ItemStack> inhalt(ItemStack stapel) {
        if (stapel == null || !kannEnthalten(stapel.getType().name()) || stapel.isEmpty()
                || !stapel.hasItemMeta()) {
            return List.of();
        }
        ItemMeta bauplan = stapel.getItemMeta();
        if (bauplan instanceof BundleMeta buendel) {
            return buendel.getItems();
        }
        if (bauplan instanceof BlockStateMeta block && block.hasBlockState()
                && block.getBlockState() instanceof ShulkerBox kiste) {
            List<ItemStack> l = new ArrayList<>();
            for (ItemStack s : kiste.getInventory().getContents()) {
                if (s != null) {
                    l.add(s);
                }
            }
            return l;
        }
        return List.of();
    }

    // --- Die Weissliste ------------------------------------------------------------------

    /**
     * Ob ein Werkzeug in ein Inventar dieser Art darf. Als NAME hereingegeben - die Regel
     * ist damit ohne Server pruefbar.
     *
     * @param echt ob der Halter ein Block oder ein Wesen ist (kein Fenster des Plugins)
     */
    static boolean erlaubt(String art, boolean echt) {
        return erlaubt(art, echt, false);
    }

    /**
     * Dieselbe Regel mit der Ausnahme des Nutzers [08.12.2026]: Das EIGENE Bankfach nimmt
     * ein Werkzeug - jede Art, denn das Fachfenster ist ein Fenster des Plugins. Eigen ist
     * es immer: {@code Bankfachfenster.oeffne} oeffnet nur Faecher des Betrachters (es gibt
     * keinen zweiten Weg, der ein Fachfenster oeffnet), und Raeumung oder Kuendigung legen
     * den Inhalt ins Abholfach DESSELBEN Spielers.
     *
     * @param eigenesFach ob das Inventar ein Bankfach-Fenster ist
     */
    static boolean erlaubt(String art, boolean echt, boolean eigenesFach) {
        return eigenesFach || EIGENE.contains(art) || (echt && BEHAELTER.contains(art));
    }

    /** Die Naht: Art und Halter des Inventars. */
    static boolean erlaubt(Inventory inventar) {
        if (inventar == null) {
            return true;
        }
        InventoryHolder halter = inventar.getHolder(false);
        boolean echt = halter instanceof BlockState || halter instanceof DoubleChest
                || halter instanceof Entity;
        return erlaubt(inventar.getType().name(), echt,
                halter instanceof Bankfachfenster.Halter);
    }

    // --- Die Tueren ----------------------------------------------------------------------

    /** Jeder Klick mit einem Werkzeug in einer Ansicht, deren oberes Inventar es nicht nimmt. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void beimKlick(InventoryClickEvent ereignis) {
        if (erlaubt(ereignis.getView().getTopInventory())) {
            return;
        }
        ItemStack ziffer = null;
        if (ereignis.getClick() == ClickType.NUMBER_KEY && ereignis.getHotbarButton() >= 0) {
            ziffer = ereignis.getWhoClicked().getInventory().getItem(ereignis.getHotbarButton());
        }
        ItemStack nebenhand = ereignis.getClick() == ClickType.SWAP_OFFHAND
                ? ereignis.getWhoClicked().getInventory().getItemInOffHand() : null;
        if (Leihgaben.beteiligt(Werkzeugschutz::ist, ereignis.getCurrentItem(),
                ereignis.getCursor(), ziffer, nebenhand)) {
            ereignis.setCancelled(true);
            ereignis.setResult(Event.Result.DENY);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void beimZiehen(InventoryDragEvent ereignis) {
        if (!erlaubt(ereignis.getView().getTopInventory())
                && Leihgaben.beteiligt(Werkzeugschutz::ist, ereignis.getOldCursor(),
                ereignis.getCursor())) {
            ereignis.setCancelled(true);
        }
    }

    /** Trichter, Spender, Crafter: ein Werkzeug wandert nie von selbst. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void beimWandern(InventoryMoveItemEvent ereignis) {
        if (ist(ereignis.getItem())) {
            ereignis.setCancelled(true);
        }
    }

    /** Ein Trichter saugt kein liegendes Werkzeug ein. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void beimEinsaugen(InventoryPickupItemEvent ereignis) {
        if (ist(ereignis.getItem().getItemStack())) {
            ereignis.setCancelled(true);
        }
    }

    /** Das eigene 2x2-Feld ist erlaubt - ein Rezept mit dem Werkzeug ergibt nichts. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void beimBasteln(PrepareItemCraftEvent ereignis) {
        for (ItemStack s : ereignis.getInventory().getMatrix()) {
            if (ist(s)) {
                ereignis.getInventory().setResult(null);
                return;
            }
        }
    }

    /** Amboss: kein Umbenennen, Verzaubern, Kombinieren, Reparieren. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void beimAmboss(PrepareAnvilEvent ereignis) {
        if (liegtDarin(ereignis.getInventory())) {
            ereignis.setResult(null);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void beimSchleifstein(PrepareGrindstoneEvent ereignis) {
        if (liegtDarin(ereignis.getInventory())) {
            ereignis.setResult(null);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void beimSchmiedetisch(PrepareSmithingEvent ereignis) {
        if (liegtDarin(ereignis.getInventory())) {
            ereignis.setResult(null);
        }
    }

    private static boolean liegtDarin(Inventory inventar) {
        for (ItemStack s : inventar.getContents()) {
            if (ist(s)) {
                return true;
            }
        }
        return false;
    }

    /** Crafter: ohne Spieler davor - abgebrochen, sobald ein Werkzeug darin liegt. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void beimCrafter(CrafterCraftEvent ereignis) {
        if (ereignis.getBlock().getState(false) instanceof org.bukkit.block.Crafter c) {
            for (ItemStack s : c.getInventory().getContents()) {
                if (ist(s)) {
                    ereignis.setCancelled(true);
                    return;
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void beimSchaden(PlayerItemDamageEvent ereignis) {
        if (ist(ereignis.getItem())) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void beimAusbessern(PlayerItemMendEvent ereignis) {
        if (ist(ereignis.getItem())) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void beimBrennen(FurnaceBurnEvent ereignis) {
        if (ist(ereignis.getFuel())) {
            ereignis.setCancelled(true);
        }
    }

    /** Nie auf den Boden geworfen - ein Fremder koennte es aufheben. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void beimWegwerfen(PlayerDropItemEvent ereignis) {
        if (ist(ereignis.getItemDrop().getItemStack())) {
            ereignis.setCancelled(true);
        }
    }

    /** Rahmen, Hilfsgeist, Dorfbewohner: das Werkzeug in der Hand wird nie uebergeben. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void beimWesen(PlayerInteractEntityEvent ereignis) {
        if (ist(ereignis.getPlayer().getInventory().getItem(ereignis.getHand()))) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void beimStaender(PlayerArmorStandManipulateEvent ereignis) {
        if (Leihgaben.beteiligt(Werkzeugschutz::ist, ereignis.getPlayerItem(),
                ereignis.getArmorStandItem())) {
            ereignis.setCancelled(true);
        }
    }

    /**
     * Bloecke, die einen Gegenstand aus der Hand nehmen: Topf, Pult, Regal, Musikbox,
     * Komposter. NUR diese - der Rechtsklick mit dem Werkzeug bleibt sonst frei (J6). Ein
     * bestromtes Regal tauscht die ganze Schnellleiste, darum dort die ganze Leiste.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void beimBlock(PlayerInteractEvent ereignis) {
        Block b = ereignis.getClickedBlock();
        if (ereignis.getAction() != Action.RIGHT_CLICK_BLOCK || b == null
                || !nimmtAusDerHand(b.getType().name())) {
            return;
        }
        boolean regal = b.getType().name().endsWith("_SHELF");
        if (ist(ereignis.getItem())
                || (regal && leisteMarkiert(ereignis.getPlayer().getInventory()))) {
            ereignis.setUseInteractedBlock(Event.Result.DENY);
        }
    }

    /** Ob ein Block dieser Art einen Gegenstand aus der Hand aufnimmt. */
    static boolean nimmtAusDerHand(String art) {
        return art.equals("DECORATED_POT") || art.equals("LECTERN") || art.equals("JUKEBOX")
                || art.equals("COMPOSTER") || art.equals("CHISELED_BOOKSHELF")
                || art.endsWith("_SHELF");
    }

    private static boolean leisteMarkiert(PlayerInventory rucksack) {
        for (int platz = 0; platz < 9; platz++) {
            if (ist(rucksack.getItem(platz))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Beim Tod bleibt das Werkzeug beim Besitzer (Entwurf 2.3): aus der Beute in das
     * Behaltene. NUR das Stueck selbst - eine Shulkerkiste mit einem Werkzeug darin faellt
     * normal, sonst behielte jeder seine ganze Kiste.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void beimTod(PlayerDeathEvent ereignis) {
        List<ItemStack> behalten = new ArrayList<>();
        ereignis.getDrops().removeIf(s -> {
            if (istSelbst(s)) {
                behalten.add(s);
                return true;
            }
            return false;
        });
        ereignis.getItemsToKeep().addAll(behalten);
    }
}
