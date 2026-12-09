package de.freimarken.paper;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityBreedEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.PlayerLeashEntityEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerPickupArrowEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataHolder;
import org.bukkit.persistence.PersistentDataType;

/**
 * Die Leihgaben der Rennleitung - Elytra (Ringflug), Bogen und Pfeil (Schiessstand) und das
 * Leihpferd [06.12.2026]. Sicherheitsrelevant: Eine Leihgabe ist umsonst, und ein Stueck,
 * das beim Spieler bliebe, waere eine Elytra aus dem Nichts.
 *
 * <p><b>Jedes Stueck traegt die Marke</b> {@link #MARKE} im PersistentDataContainer, und
 * jede Regel fragt NUR nach der Marke - nicht nach Art oder Name. Darum gilt sie auch fuer
 * eine Kopie (Kreativ-Mittelklick kopiert die Marke mit).
 *
 * <p><b>Nie behalten, nie in die Welt:</b> Jeder Klick, an dem ein markiertes Stueck
 * beteiligt ist, wird abgewiesen - in jeder Ansicht, auch im eigenen Rucksack. Damit kommt
 * es in keine Truhe, keinen Amboss, kein Handwerksfeld und kein Buendel. Dazu: kein
 * Wegwerfen, kein Tausch in die Nebenhand, kein Rahmen, kein Ruestungsstaender, kein
 * Hilfsgeist, kein Block, der Gegenstaende annimmt (Topf, Regal). Beim Tod faellt es aus der
 * Beute. Als letzter Riegel wird jeder markierte Gegenstand, der als Wesen in die Welt
 * kaeme, gar nicht erst erzeugt.
 *
 * <p><b>Abgeraeumt wird an jeder Tuer:</b> beim Ende jedes Laufs (die Rennleitung ruft
 * {@link #nimmZurueck(Player)}), beim Abmelden, beim Beitreten (ein Absturz des Servers
 * mitten im Lauf liesse sonst eine Elytra zurueck), beim Weltwechsel, beim Wiederbeleben und
 * beim Start und Ende des Plugins. Geliehene Pferde und verschossene Pfeile sind nie
 * dauerhaft; was dennoch mit der Marke geladen wird, verschwindet.
 *
 * <p>Diese Klasse sendet nichts - sie weist nur ab und raeumt.
 */
class Leihgaben implements Listener {

    /** Die Marke jeder Leihgabe - Gegenstand, Pferd und Pfeil. */
    static final NamespacedKey MARKE = new NamespacedKey("freimarken", "leihgabe");

    /**
     * Am SPIELER: Ihm wurde die Leih-Elytra genommen [06.12.2026]. Der Datenbehaelter wird mit
     * ihm gespeichert - auch nach dem Abmelden, wo ein Teleport womoeglich nicht mehr greift.
     * Beim naechsten Beitreten wird er, wenn er dann hoch in der Luft steht, abgesetzt.
     */
    static final NamespacedKey OHNE_ELYTRA = new NamespacedKey("freimarken", "ohne-elytra");

    /** Was verliehen wird. */
    enum Stueck {
        ELYTRA, BOGEN, PFEIL,
        /** Das Geruest des Baumeisters [J4g] - ein Stapel, kein Einzelstueck. */
        GERUEST
    }

    private final Sprache sprache;
    private final Logger protokoll;

    Leihgaben(Sprache sprache, Logger protokoll) {
        if (sprache == null || protokoll == null) {
            throw new IllegalArgumentException("Die Leihgaben brauchen Sprache und Protokoll");
        }
        this.sprache = sprache;
        this.protokoll = protokoll;
    }

    // --- Die reinen Regeln (ohne Server pruefbar) ----------------------------------------

    /** Ob unter diesen Stuecken eines markiert ist - {@code null} zaehlt als leer. */
    @SafeVarargs
    static <T> boolean beteiligt(Predicate<T> markiert, T... stuecke) {
        for (T stueck : stuecke) {
            if (stueck != null && markiert.test(stueck)) {
                return true;
            }
        }
        return false;
    }

    /** Die Stellen eines Inhalts, an denen ein markiertes Stueck liegt. */
    static <T> List<Integer> markierteStellen(T[] inhalt, Predicate<T> markiert) {
        List<Integer> stellen = new ArrayList<>();
        for (int stelle = 0; stelle < inhalt.length; stelle++) {
            if (inhalt[stelle] != null && markiert.test(inhalt[stelle])) {
                stellen.add(stelle);
            }
        }
        return stellen;
    }

    /** Wie viele Plaetze eines Inhalts frei sind. */
    static <T> int freiePlaetze(T[] inhalt, Predicate<T> leer) {
        int frei = 0;
        for (T stueck : inhalt) {
            if (stueck == null || leer.test(stueck)) {
                frei++;
            }
        }
        return frei;
    }

    // --- Marke ---------------------------------------------------------------------------

    /** Ob dieser Gegenstand eine Leihgabe ist. */
    static boolean istLeihgabe(ItemStack stueck) {
        return stueck != null && !stueck.isEmpty() && stueck.hasItemMeta()
                && stueck.getItemMeta().getPersistentDataContainer().has(MARKE);
    }

    /** Ob dieses Wesen (Pferd, Pfeil) eine Leihgabe ist. */
    static boolean istLeihgabe(PersistentDataHolder wesen) {
        return wesen != null && wesen.getPersistentDataContainer().has(MARKE);
    }

    /** Markiert ein Wesen als Leihgabe. */
    static void markiere(PersistentDataHolder wesen) {
        wesen.getPersistentDataContainer().set(MARKE, PersistentDataType.BYTE, (byte) 1);
    }

    /** Ein neues, markiertes Stueck - unzerbrechlich, mit dem Namen aus der Sprachdatei. */
    ItemStack neu(Stueck was) {
        RennSatz name = switch (was) {
            case ELYTRA -> RennSatz.LEIHGABE_ELYTRA;
            case BOGEN -> RennSatz.LEIHGABE_BOGEN;
            case PFEIL -> RennSatz.LEIHGABE_PFEIL;
            case GERUEST -> null;
        };
        return neu(was, 1, name == null ? "" : sprache.wort(name, Einsatz.keine()));
    }

    /** Das Material eines Stuecks. */
    static Material material(Stueck was) {
        return switch (was) {
            case ELYTRA -> Material.ELYTRA;
            case BOGEN -> Material.BOW;
            case PFEIL -> Material.ARROW;
            case GERUEST -> Material.SCAFFOLDING;
        };
    }

    /**
     * Ein neuer, markierter Stapel - {@code menge} Stueck, {@code text} als Name (leer =
     * der Name des Spiels). Das Geruest [J4g] traegt den Namen seiner Faehigkeit.
     */
    ItemStack neu(Stueck was, int menge, String text) {
        ItemStack stueck = ItemStack.of(material(was), Math.max(1, menge));
        stueck.editMeta(meta -> {
            meta.getPersistentDataContainer().set(MARKE, PersistentDataType.BYTE, (byte) 1);
            meta.setUnbreakable(true);
            if (text != null && !text.isBlank()) {
                meta.displayName(Component.text(text));
            }
            if (was == Stueck.BOGEN) {
                meta.addEnchant(Enchantment.INFINITY, 1, true);
            }
        });
        return stueck;
    }

    // --- Verleihen -----------------------------------------------------------------------

    /** Ob der Brustplatz leer ist - sonst gibt es keine Elytra (kein Tausch). */
    static boolean brustplatzFrei(Player wer) {
        ItemStack brust = wer.getInventory().getChestplate();
        return brust == null || brust.isEmpty();
    }

    /** Ob im Rucksack zwei Plaetze frei sind - fuer Bogen und Pfeil. */
    static boolean platzFuerBogen(Player wer) {
        return freiePlaetze(wer.getInventory().getStorageContents(), ItemStack::isEmpty) >= 2;
    }

    /** Legt die Leih-Elytra in den (leeren) Brustplatz. */
    void gibElytra(Player wer) {
        wer.getInventory().setChestplate(neu(Stueck.ELYTRA));
    }

    /** Gibt Leihbogen und einen Leihpfeil - es muessen zwei Plaetze frei sein. */
    void gibBogen(Player wer) {
        PlayerInventory rucksack = wer.getInventory();
        rucksack.addItem(neu(Stueck.BOGEN), neu(Stueck.PFEIL));
    }

    /**
     * Nimmt jede Leihgabe zurueck - Rucksack, Ruestung, Nebenhand, Mauszeiger und das kleine
     * Handwerksfeld (auch das einer offenen Werkbank - gefragt wird die Art des Fensters,
     * nicht sein Name, denn die Aufzaehlung der Fensterarten laedt ohne Server nicht).
     *
     * @return wie viele Stuecke entfernt wurden
     */
    int nimmZurueck(Player wer) {
        if (istLeihgabe(wer.getInventory().getChestplate())) {
            wer.getPersistentDataContainer().set(OHNE_ELYTRA, PersistentDataType.BYTE,
                    (byte) 1);
        }
        return nimmZurueck(wer, Leihgaben::istLeihgabe);
    }

    /**
     * Nimmt nur die Leihgaben EINER Art zurueck [J4g] - das Ende des Geruests laesst eine
     * Leihgabe der Rennleitung liegen (und umgekehrt nimmt {@link #nimmZurueck(Player)}
     * alles). Dieselben Orte: Rucksack, Mauszeiger, kleines Handwerksfeld.
     */
    int nimmZurueck(Player wer, Stueck was) {
        Material m = material(was);
        return nimmZurueck(wer, x -> istLeihgabe(x) && x.getType() == m);
    }

    private static int nimmZurueck(Player wer, Predicate<ItemStack> weg) {
        int entfernt = raeume(wer.getInventory(), weg);
        if (weg.test(wer.getItemOnCursor())) {
            wer.setItemOnCursor(null);
            entfernt++;
        }
        Inventory oben = wer.getOpenInventory().getTopInventory();
        if (oben instanceof CraftingInventory) {
            entfernt += raeume(oben, weg);
        }
        return entfernt;
    }

    /**
     * Ein Stueck zurueck in den Leihstapel [J4g, Geruest] - auf einen markierten Stapel
     * derselben Art, sonst als neuer Stapel. Kein Platz: nichts (es faellt NIE in die Welt).
     */
    void gibZurueck(Player wer, Stueck was, String text) {
        PlayerInventory rucksack = wer.getInventory();
        Material m = material(was);
        for (int platz = 0; platz < rucksack.getSize(); platz++) {
            ItemStack x = rucksack.getItem(platz);
            if (x != null && x.getType() == m && istLeihgabe(x)
                    && x.getAmount() < x.getMaxStackSize()) {
                x.setAmount(x.getAmount() + 1);
                rucksack.setItem(platz, x);
                return;
            }
        }
        int frei = rucksack.firstEmpty();
        if (frei >= 0) {
            rucksack.setItem(frei, neu(was, 1, text));
        }
    }

    /** Der erste freie Platz der Schnellleiste (0 bis 8) - oder -1. Pruefbar. */
    static <T> int freierPlatzInLeiste(T[] inhalt, Predicate<T> leer) {
        for (int platz = 0; platz < Math.min(9, inhalt.length); platz++) {
            if (inhalt[platz] == null || leer.test(inhalt[platz])) {
                return platz;
            }
        }
        return -1;
    }

    /**
     * Ob er hoch ueber dem Boden schwebt - am Server gemessen (die Oberflaeche seiner Saeule)
     * und nicht nach dem, was sein Spiel als "am Boden" meldet. Paketweit fuer die Probe.
     */
    static boolean hochUeberDemBoden(double y, int oberflaeche) {
        return y > oberflaeche + 1.5;
    }

    /**
     * Setzt einen Spieler, der ohne Elytra in der Luft ist, auf die Oberflaeche unter ihm -
     * ohne Fallhoehe. Der eine Weg fuer die Rennleitung (Ende eines Ringflugs) und fuer das
     * Abraeumen an den Tueren (Beitreten nach einem Absturz, Abmelden, Plugin-Ende).
     */
    static void setzeAb(Player wer) {
        Location hier = wer.getLocation();
        World welt = wer.getWorld();
        int x = hier.getBlockX();
        int z = hier.getBlockZ();
        Location boden = new Location(welt, x + 0.5, welt.getHighestBlockYAt(x, z) + 1.0,
                z + 0.5, hier.getYaw(), hier.getPitch());
        wer.teleport(boden);
        wer.setFallDistance(0f);
    }

    private static int raeume(Inventory inhalt, Predicate<ItemStack> weg) {
        List<Integer> stellen = markierteStellen(inhalt.getContents(), weg);
        for (int stelle : stellen) {
            inhalt.setItem(stelle, null);
        }
        return stellen.size();
    }

    /** Beim Start und Ende des Plugins: jeder Spieler, jedes markierte Wesen. */
    void raeumeAlle(Iterable<? extends Player> spieler, Iterable<World> welten) {
        for (Player wer : spieler) {
            nimmZurueckMitZeile(wer, "beim Start oder Ende des Plugins", true);
        }
        int wesen = 0;
        for (World welt : welten) {
            for (Entity ding : welt.getEntities()) {
                if (istLeihgabe(ding)) {
                    ding.remove();
                    wesen++;
                }
            }
        }
        if (wesen > 0) {
            protokoll.info("Leihgaben: " + wesen + " liegengebliebene Wesen (Pferd, Pfeil)"
                    + " entfernt.");
        }
    }

    /**
     * @param absetzen ob einer, dem die Leih-Elytra genommen wurde (jetzt oder frueher, siehe
     *                 {@link #OHNE_ELYTRA}), hoch in der Luft auf den Boden gesetzt wird -
     *                 sonst fiele er ohne sie und verloere sein Inventar. Nicht beim
     *                 Wiederbeleben (dort steht der Ort noch nicht fest) und nicht beim
     *                 Abmelden (ob ein Teleport dann noch greift, ist nicht gesichert - die
     *                 Marke bleibt fuer das naechste Beitreten stehen).
     */
    private void nimmZurueckMitZeile(Player wer, String wann, boolean absetzen) {
        int entfernt = nimmZurueck(wer);
        if (entfernt > 0) {
            protokoll.info("Leihgaben: " + entfernt + " Stueck(e) von " + wer.getName()
                    + " zurueckgenommen (" + wann + ").");
        }
        if (!absetzen || wer.isDead()
                || !wer.getPersistentDataContainer().has(OHNE_ELYTRA)) {
            return;
        }
        wer.getPersistentDataContainer().remove(OHNE_ELYTRA);
        if (wer.isInWater()) {
            return;
        }
        Location hier = wer.getLocation();
        if (hochUeberDemBoden(hier.getY(), wer.getWorld().getHighestBlockYAt(
                hier.getBlockX(), hier.getBlockZ()))) {
            setzeAb(wer);
            protokoll.info("Leihgaben: " + wer.getName() + " ohne Elytra in der Luft - auf"
                    + " den Boden gesetzt (" + wann + ").");
        } else {
            wer.setFallDistance(0f);
        }
    }

    // --- Die Tueren, durch die nichts hinaus darf -------------------------------------------

    /** Jeder Klick mit einer Leihgabe - in jeder Ansicht, auch per Zifferntaste und Nebenhand. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void beimKlick(InventoryClickEvent ereignis) {
        ItemStack ziffer = null;
        if (ereignis.getClick() == ClickType.NUMBER_KEY && ereignis.getHotbarButton() >= 0) {
            ziffer = ereignis.getWhoClicked().getInventory().getItem(ereignis.getHotbarButton());
        }
        ItemStack nebenhand = ereignis.getClick() == ClickType.SWAP_OFFHAND
                ? ereignis.getWhoClicked().getInventory().getItemInOffHand() : null;
        if (beteiligt(Leihgaben::istLeihgabe, ereignis.getCurrentItem(), ereignis.getCursor(),
                ziffer, nebenhand)) {
            ereignis.setCancelled(true);
            ereignis.setResult(Event.Result.DENY);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void beimZiehen(InventoryDragEvent ereignis) {
        if (beteiligt(Leihgaben::istLeihgabe, ereignis.getOldCursor(), ereignis.getCursor())) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void beimWegwerfen(PlayerDropItemEvent ereignis) {
        if (istLeihgabe(ereignis.getItemDrop().getItemStack())) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void beimTausch(PlayerSwapHandItemsEvent ereignis) {
        if (beteiligt(Leihgaben::istLeihgabe, ereignis.getMainHandItem(),
                ereignis.getOffHandItem())) {
            ereignis.setCancelled(true);
        }
    }

    /**
     * Rahmen, Hilfsgeist, Ruestungsstaender (dessen Ereignis ist eine Unterart hiervon) - und
     * jede Beruehrung eines Leihpferdes durch irgendwen: kein Ausruesten, kein Fuettern.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void beimWesen(PlayerInteractEntityEvent ereignis) {
        ItemStack inHand = ereignis.getPlayer().getInventory().getItem(ereignis.getHand());
        if (istLeihgabe(inHand) || istLeihgabe(ereignis.getRightClicked())) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void beimStaender(PlayerArmorStandManipulateEvent ereignis) {
        if (beteiligt(Leihgaben::istLeihgabe, ereignis.getPlayerItem(),
                ereignis.getArmorStandItem())) {
            ereignis.setCancelled(true);
        }
    }

    /**
     * Ein Block, der Gegenstaende annimmt (Topf, Regal) - der Bogen bleibt spannbar. Und
     * solange die Leih-Elytra getragen wird, benutzt die Hand nichts: Ein Rechtsklick mit
     * einem Brustpanzer tauschte sie sonst in die Hand.
     *
     * <p>Gefragt wird die GANZE Schnellleiste, nicht nur die Hand [06.12.2026]: Ein
     * bestromtes Regal tauscht beim Rechtsklick mehrere Plaetze der Leiste auf einmal - mit
     * Brot in der Hand wanderte der Leihbogen vom Nachbarplatz ins Regal.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void beimBlock(PlayerInteractEvent ereignis) {
        boolean rechts = ereignis.getAction() == Action.RIGHT_CLICK_BLOCK
                || ereignis.getAction() == Action.RIGHT_CLICK_AIR;
        if (!rechts) {
            return;
        }
        if (ereignis.getAction() == Action.RIGHT_CLICK_BLOCK && (istLeihgabe(ereignis.getItem())
                || schnellleisteMarkiert(ereignis.getPlayer().getInventory()))) {
            ereignis.setUseInteractedBlock(Event.Result.DENY);
        }
        if (ereignis.getItem() != null
                && istLeihgabe(ereignis.getPlayer().getInventory().getChestplate())) {
            ereignis.setUseItemInHand(Event.Result.DENY);
        }
    }

    /** Ob auf einem der neun Plaetze der Schnellleiste eine Leihgabe liegt. */
    private static boolean schnellleisteMarkiert(PlayerInventory rucksack) {
        for (int platz = 0; platz < 9; platz++) {
            if (istLeihgabe(rucksack.getItem(platz))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Der Leihpfeil kommt in keine Armbrust [06.12.2026]: Geschossen wird am Stand nur mit
     * dem Leihbogen - eine eigene Armbrust mit Mehrfachschuss machte aus dem einen Leihpfeil
     * drei zaehlende, und der geladene Pfeil saesse in einem Stueck, das niemand abraeumt.
     * Wer keinen Leihpfeil traegt, laedt wie immer.
     */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void beimArmbrustLaden(io.papermc.paper.event.entity.EntityLoadCrossbowEvent
                                          ereignis) {
        if (!(ereignis.getEntity() instanceof Player wer)) {
            return;
        }
        for (ItemStack stapel : wer.getInventory().getContents()) {
            if (stapel != null && stapel.getType() == Material.ARROW && istLeihgabe(stapel)) {
                ereignis.setCancelled(true);
                return;
            }
        }
    }

    /** Beim Tod: aus der Beute UND aus dem Behaltenen, dann aus dem Rucksack. */
    @EventHandler(priority = EventPriority.HIGH)
    public void beimTod(PlayerDeathEvent ereignis) {
        ereignis.getDrops().removeIf(Leihgaben::istLeihgabe);
        ereignis.getItemsToKeep().removeIf(Leihgaben::istLeihgabe);
        nimmZurueck(ereignis.getEntity());
    }

    /** Der letzte Riegel: Eine Leihgabe wird nie ein Gegenstand in der Welt. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void beimErscheinen(ItemSpawnEvent ereignis) {
        if (istLeihgabe(ereignis.getEntity().getItemStack())) {
            ereignis.setCancelled(true);
        }
    }

    /** Ein Pfeil aus dem Leihbogen ist markiert und nicht aufhebbar. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimSchuss(EntityShootBowEvent ereignis) {
        // Auch der Leihpfeil aus einem EIGENEN Bogen: Sonst laege ein aufhebbarer Pfeil da.
        if (!istLeihgabe(ereignis.getBow()) && !istLeihgabe(ereignis.getConsumable())) {
            return;
        }
        markiere(ereignis.getProjectile());
        if (ereignis.getProjectile() instanceof AbstractArrow pfeil) {
            pfeil.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void beimAufheben(PlayerPickupArrowEvent ereignis) {
        if (istLeihgabe(ereignis.getArrow())) {
            ereignis.setCancelled(true);
        }
    }

    /** Ein Leihpfeil bleibt nirgends stecken - nach dem Treffer ist er weg. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimEinschlag(ProjectileHitEvent ereignis) {
        if (istLeihgabe(ereignis.getEntity())) {
            ereignis.getEntity().remove();
        }
    }

    /** Das Leihpferd: kein Schaden, keine Beute, kein Nachwuchs, keine Leine, keine Truhe. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void beimPferdeschaden(EntityDamageEvent ereignis) {
        if (istLeihgabe(ereignis.getEntity())) {
            ereignis.setCancelled(true);
        }
    }

    /**
     * Kein Stoss am Leihpferd [06.12.2026] - eine Windladung (auch die eines anderen) oder
     * eine Explosion schleuderte es samt Reiter ueber Zaun und Hindernis. Die Werte sollen
     * fuer alle gleich sein.
     */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void beimStoss(io.papermc.paper.event.entity.EntityKnockbackEvent ereignis) {
        if (istLeihgabe(ereignis.getEntity())) {
            ereignis.setCancelled(true);
        }
    }

    /**
     * Kein Trank am Leihpferd [06.12.2026]: Schnelligkeit oder Sprungkraft aus einem Wurf-
     * oder Verweiltrank hoebe die festen Werte aus.
     */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void beimTrank(org.bukkit.event.entity.EntityPotionEffectEvent ereignis) {
        if (istLeihgabe(ereignis.getEntity())
                && (ereignis.getAction() == org.bukkit.event.entity.EntityPotionEffectEvent
                        .Action.ADDED || ereignis.getAction() == org.bukkit.event.entity
                        .EntityPotionEffectEvent.Action.CHANGED)) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void beimPferdetod(EntityDeathEvent ereignis) {
        if (istLeihgabe(ereignis.getEntity())) {
            ereignis.getDrops().clear();
            ereignis.setDroppedExp(0);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void beimNachwuchs(EntityBreedEvent ereignis) {
        if (istLeihgabe(ereignis.getMother()) || istLeihgabe(ereignis.getFather())) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void beimAnleinen(PlayerLeashEntityEvent ereignis) {
        if (istLeihgabe(ereignis.getEntity())) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void beimOeffnen(InventoryOpenEvent ereignis) {
        if (ereignis.getInventory().getHolder(false) instanceof Entity wesen
                && istLeihgabe(wesen)) {
            ereignis.setCancelled(true);
        }
    }

    /** Was mit der Marke geladen wird, ist liegengeblieben - Pferde und Pfeile sind nie dauerhaft. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimLaden(EntitiesLoadEvent ereignis) {
        for (Entity ding : ereignis.getEntities()) {
            if (istLeihgabe(ding)) {
                ding.remove();
            }
        }
    }

    // --- Die Tueren, an denen abgeraeumt wird ------------------------------------------------

    @EventHandler(priority = EventPriority.LOWEST)
    public void beimBeitritt(PlayerJoinEvent ereignis) {
        nimmZurueckMitZeile(ereignis.getPlayer(), "beim Beitreten", true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimAbmelden(PlayerQuitEvent ereignis) {
        nimmZurueckMitZeile(ereignis.getPlayer(), "beim Abmelden", false);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimWeltwechsel(PlayerChangedWorldEvent ereignis) {
        nimmZurueckMitZeile(ereignis.getPlayer(), "beim Weltwechsel", true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimWiederbeleben(PlayerRespawnEvent ereignis) {
        nimmZurueckMitZeile(ereignis.getPlayer(), "beim Wiederbeleben", false);
    }
}
