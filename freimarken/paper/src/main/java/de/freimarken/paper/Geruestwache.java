package de.freimarken.paper;

import com.destroystokyo.paper.event.block.BlockDestroyEvent;
import de.freimarken.kern.Faehigkeitsart;
import de.freimarken.kern.Faehigkeitswerte;
import de.freimarken.kern.Geruestliste;
import de.freimarken.kern.Geruestregister;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntitySpawnEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

/**
 * Das Geruest des Baumeisters [08.12.2026, J4g] - ECHTE Geruestbloecke aus einem
 * Leihstapel, und JEDER gesetzte Block verschwindet einzeln {@code lebenszeit} Sekunden
 * nach dem Setzen.
 *
 * <p><b>Register im Chunk, nicht in der Datenbank</b> (Muster {@link Chunkmarken}): Block
 * und Eintrag liegen in derselben Weltdatei - ein Absturz verliert beide oder keinen; eine
 * Datenbankzeile liefe nach einem Rueckspielen auseinander, und ein Geruest ohne Ablauf waere
 * ewiges Baumaterial. Abgeraeumt wird im Takt, beim Laden eines Chunks (was waehrend der
 * Abwesenheit ablief, sofort) und damit auch nach jedem Neustart.
 *
 * <p><b>Nie ein echtes Geruest in die Welt</b> - jeder Weg, auf dem ein eingetragener
 * Block zu einem Gegenstand oder Fallblock wuerde, hat hier seinen Hoerer: Abbau (zurueck
 * in den Leihstapel), Zerfall, Fall, Kolben, Explosion, Brand, Wesen; dazu der Rueckhalt
 * am Erscheinen jedes Geruest-Gegenstands. Lohn: Setzen zahlt nicht (Setzwache), Abbauen
 * nicht (die Position ist markiert).
 */
final class Geruestwache implements Listener {

    /** Der Schluessel im Chunk - fest, er steht in jeder Weltdatei. */
    static final NamespacedKey SCHLUESSEL = new NamespacedKey("freimarken", "geruest");
    /** Alle 5 Sekunden wird abgeraeumt. */
    static final long TAKT = 100L;

    private final Plugin plugin;
    private final Supplier<Leihgaben> leihgaben;
    private final LongSupplier jetzt;
    private final Geruestregister register = new Geruestregister();
    /** Je Spieler der Beginn des laufenden Einsatzes (Millisekunden). */
    private final Map<UUID, Long> einsatz = new ConcurrentHashMap<>();
    private volatile Faehigkeiten faehigkeiten;

    Geruestwache(Plugin plugin, Supplier<Leihgaben> leihgaben, LongSupplier jetzt) {
        this.plugin = plugin;
        this.leihgaben = leihgaben;
        this.jetzt = jetzt;
    }

    void setzeFaehigkeiten(Faehigkeiten f) {
        this.faehigkeiten = f;
    }

    /** Beim Start: alle geladenen Chunks lesen, den Takt anwerfen. */
    void starte() {
        for (World w : plugin.getServer().getWorlds()) {
            for (Chunk c : w.getLoadedChunks()) {
                lade(c);
            }
        }
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::raeumeFaellige, TAKT,
                TAKT);
    }

    // --- Die Faehigkeit ------------------------------------------------------------------

    /** Vor dem Start: Ohne freien Platz in der Schnellleiste gibt es nichts (Abklingzeit frei). */
    BerufSatz vorab(Player wer) {
        return Leihgaben.freierPlatzInLeiste(wer.getInventory().getStorageContents(),
                ItemStack::isEmpty) < 0 ? BerufSatz.FAEHIGKEIT_GERUEST_PLATZ : null;
    }

    /** Der Start: ein Leihstapel in den freien Platz der Schnellleiste. */
    void gib(Player wer, Faehigkeitswerte.Einstellung e) {
        einsatz.put(wer.getUniqueId(), jetzt.getAsLong());
        Leihgaben l = leihgaben.get();
        int platz = Leihgaben.freierPlatzInLeiste(wer.getInventory().getStorageContents(),
                ItemStack::isEmpty);
        if (l == null || platz < 0) {
            return;
        }
        wer.getInventory().setItem(platz, l.neu(Leihgaben.Stueck.GERUEST, e.zahl("stapel"),
                name()));
    }

    /** Der Ende-Haken: der Leihstapel geht zurueck - die Bloecke stehen bis zu IHREM Ablauf. */
    void beende(Player wer) {
        einsatz.remove(wer.getUniqueId());
        Leihgaben l = leihgaben.get();
        if (l != null) {
            l.nimmZurueck(wer, Leihgaben.Stueck.GERUEST);
        }
    }

    private String name() {
        Faehigkeiten f = faehigkeiten;
        return f == null ? "" : f.name(Faehigkeitsart.GERUEST,
                f.faehigkeiten().stelle(Faehigkeitsart.GERUEST).orElse(null));
    }

    private Faehigkeitswerte.Einstellung werte() {
        Faehigkeiten f = faehigkeiten;
        return f == null ? Faehigkeitswerte.Einstellung.vorgabe(Faehigkeitsart.GERUEST)
                : f.faehigkeiten().einstellung(Faehigkeitsart.GERUEST);
    }

    /** Ob dieser Stapel Leih-Geruest ist. */
    static boolean istLeihgeruest(ItemStack stapel) {
        return stapel != null && stapel.getType() == Material.SCAFFOLDING
                && Leihgaben.istLeihgabe(stapel);
    }

    // --- Register ------------------------------------------------------------------------

    private static Geruestregister.Chunk chunkVon(Chunk c) {
        return new Geruestregister.Chunk(c.getWorld().getUID(), c.getX(), c.getZ());
    }

    /** Liest das Geruest eines Chunks ins Register - und sagt, ob er welches traegt. */
    private boolean lade(Chunk c) {
        long[] feld = c.getPersistentDataContainer().get(SCHLUESSEL,
                PersistentDataType.LONG_ARRAY);
        if (feld != null) {
            register.lade(chunkVon(c), feld);
        }
        return feld != null && feld.length > 0;
    }

    private static void schreibe(Chunk c, long[] feld) {
        PersistentDataContainer p = c.getPersistentDataContainer();
        if (feld == null || feld.length == 0) {
            p.remove(SCHLUESSEL);
        } else {
            p.set(SCHLUESSEL, PersistentDataType.LONG_ARRAY, feld);
        }
    }

    private Geruestliste.Eintrag eintrag(Block b) {
        return register.eintrag(b.getWorld().getUID(), b.getX(), b.getY(), b.getZ());
    }

    /** Streicht den Eintrag (der Block ist schon weg oder geht gerade). */
    private void vergiss(Block b) {
        schreibe(b.getChunk(), register.vergiss(b.getWorld().getUID(), b.getX(), b.getY(),
                b.getZ(), plugin.getServer().getCurrentTick()));
    }

    /** Laesst den Block verschwinden - nur, wenn dort noch Geruest steht; ohne Physik. */
    private void entferne(Block b) {
        if (b.getType() == Material.SCAFFOLDING) {
            b.setType(Material.AIR, false);
            sanfterFall(b);
        }
        vergiss(b);
    }

    /** Der Umkreis um einen verschwindenden Block, in dem der Sanfte Fall wirkt. */
    static final int UMKREIS = 2;

    /**
     * Ein Leih-Block verschwindet unter jemandem [08.12.2026, Gutachten]: Jeder Spieler im
     * Umkreis und darueber in derselben Saeule bekommt Sanften Fall - sonst stuerzt er aus
     * der Hoehe eines ablaufenden Turms. NUR beim Verschwinden und beim Zerfall, nie beim
     * Abbau von Hand (sonst gaebe Setzen-Abbauen beliebig oft Sanften Fall).
     */
    private void sanfterFall(Block b) {
        int sekunden = werte().zahl("sanfter-fall");
        if (sekunden <= 0) {
            return;
        }
        for (Player p : b.getWorld().getPlayers()) {
            org.bukkit.Location o = p.getLocation();
            if (Geruestregister.betroffen(b.getX(), b.getY(), b.getZ(), o.getX(), o.getY(),
                    o.getZ(), UMKREIS)) {
                p.addPotionEffect(new org.bukkit.potion.PotionEffect(
                        org.bukkit.potion.PotionEffectType.SLOW_FALLING, sekunden * 20, 0,
                        false, false, true));
            }
        }
    }

    /** Ein abgebauter oder zerfallener Block geht in den Leihstapel des Besitzers zurueck. */
    private void rueckgabe(Geruestliste.Eintrag e) {
        Player besitzer = plugin.getServer().getPlayer(e.besitzer());
        Faehigkeiten f = faehigkeiten;
        Leihgaben l = leihgaben.get();
        if (besitzer == null || f == null || l == null) {
            return;
        }
        if (Geruestliste.zurueck(e, werte().zahl("rueckgabe-beim-abbau") == 1,
                f.wirkt(besitzer.getUniqueId(), Faehigkeitsart.GERUEST),
                einsatz.get(besitzer.getUniqueId()))) {
            l.gibZurueck(besitzer, Leihgaben.Stueck.GERUEST, name());
        }
    }

    /** Der Takt: jeder faellige Block der geladenen Chunks, oben zuerst. */
    void raeumeFaellige() {
        raeume(register.faellig(jetzt.getAsLong()));
        register.raeumeEben(plugin.getServer().getCurrentTick());
    }

    private void raeume(List<Geruestregister.Faellig> faellig) {
        for (Geruestregister.Faellig f : faellig) {
            World w = plugin.getServer().getWorld(f.chunk().welt());
            if (w != null && w.isChunkLoaded(f.chunk().x(), f.chunk().z())) {
                entferne(w.getBlockAt(f.eintrag().x(), f.eintrag().y(), f.eintrag().z()));
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimLaden(ChunkLoadEvent ereignis) {
        Chunk c = ereignis.getChunk();
        // Nur ein Chunk MIT Geruest plant eine Aufgabe [08.12.2026, Gutachten last] - sonst
        // je geladenem Chunk eine, auch beim Vorgenerieren und in Farmwelten.
        if (!lade(c)) {
            return;
        }
        Geruestregister.Chunk k = chunkVon(c);
        // Was waehrend der Abwesenheit ablief: im naechsten Tick (nicht mitten im Laden).
        plugin.getServer().getScheduler().runTask(plugin,
                () -> raeume(register.faellig(k, jetzt.getAsLong())));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimEntladen(ChunkUnloadEvent ereignis) {
        register.entlade(chunkVon(ereignis.getChunk()));
    }

    // --- Die Wege zur selben Tat ---------------------------------------------------------

    /** Setzen mit dem Leihstapel: eintragen (die Schutzwache hat vorher entschieden). */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimSetzen(BlockPlaceEvent ereignis) {
        if (!istLeihgeruest(ereignis.getItemInHand())) {
            return;
        }
        Block b = ereignis.getBlock();
        long nun = jetzt.getAsLong();
        schreibe(b.getChunk(), register.registriere(b.getWorld().getUID(), b.getX(), b.getY(),
                b.getZ(), nun, nun + werte().zahl("lebenszeit") * 1000L,
                ereignis.getPlayer().getUniqueId()));
    }

    /** Abbau von Hand (auch Kettenabbau): kein Drop, zurueck in den Leihstapel. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimAbbau(BlockBreakEvent ereignis) {
        Geruestliste.Eintrag e = eintrag(ereignis.getBlock());
        if (e == null) {
            return;
        }
        ereignis.setDropItems(false);
        vergiss(ereignis.getBlock());
        rueckgabe(e);
    }

    /**
     * Rueckhalt am Abbau: Geruest faellt hier nie als Gegenstand - nur dort, wo ein
     * Leih-Geruest steht oder eben stand (ein echtes Stueck darunter faellt normal).
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void beimFallenlassen(BlockDropItemEvent ereignis) {
        Block b = ereignis.getBlock();
        if (register.haeltZurueck(b.getWorld().getUID(), b.getX(), b.getY(), b.getZ(),
                plugin.getServer().getCurrentTick())) {
            ereignis.getItems().removeIf(i -> i.getItemStack().getType() == Material.SCAFFOLDING);
        }
    }

    /** Zerfall (der Block darunter fehlt): kein Drop, zurueck in den Leihstapel. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimZerfall(BlockDestroyEvent ereignis) {
        Geruestliste.Eintrag e = eintrag(ereignis.getBlock());
        if (e == null) {
            return;
        }
        ereignis.setWillDrop(false);
        sanfterFall(ereignis.getBlock());
        vergiss(ereignis.getBlock());
        rueckgabe(e);
    }

    /**
     * Ein Wesen aendert den Block: nie. Beginnt er zu FALLEN (Abstand zu gross), wird der
     * Fall abgebrochen und der Block verschwindet im naechsten Tick.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimWandel(EntityChangeBlockEvent ereignis) {
        Block b = ereignis.getBlock();
        if (eintrag(b) == null) {
            return;
        }
        ereignis.setCancelled(true);
        if (ereignis.getEntity() instanceof FallingBlock) {
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (eintrag(b) != null) {
                    entferne(b);
                }
            });
        }
    }

    /** Rueckhalt am Fall: Ein Fallblock aus einem eingetragenen Geruest entsteht nie. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimErscheinenFallblock(EntitySpawnEvent ereignis) {
        if (!(ereignis.getEntity() instanceof FallingBlock fall)
                || fall.getBlockData().getMaterial() != Material.SCAFFOLDING) {
            return;
        }
        Block b = fall.getLocation().getBlock();
        if (eintrag(b) != null) {
            fall.setDropItem(false);
            ereignis.setCancelled(true);
            vergiss(b);
        }
    }

    /** Kolben schiebt: abgebrochen, sobald er einen eingetragenen Block beruehrt. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimSchieben(BlockPistonExtendEvent ereignis) {
        BlockFace richtung = ereignis.getDirection();
        boolean trifft = eintrag(ereignis.getBlock().getRelative(richtung)) != null;
        for (Block b : ereignis.getBlocks()) {
            trifft |= eintrag(b) != null || eintrag(b.getRelative(richtung)) != null;
        }
        if (trifft) {
            ereignis.setCancelled(true);
        }
    }

    /** Kolben zieht: getDirection zeigt WEG vom Kolben, der Block wandert zurueck. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimZiehen(BlockPistonRetractEvent ereignis) {
        BlockFace zurueck = ereignis.getDirection().getOppositeFace();
        boolean trifft = false;
        for (Block b : ereignis.getBlocks()) {
            trifft |= eintrag(b) != null || eintrag(b.getRelative(zurueck)) != null;
        }
        if (trifft) {
            ereignis.setCancelled(true);
        }
    }

    /** Explosion eines Wesens: eingetragene Bloecke verschwinden ohne Drop. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void beimSprengen(EntityExplodeEvent ereignis) {
        sprenge(ereignis.blockList());
    }

    /** Explosion eines Blocks (Bett, Ankerkern): ebenso. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void beimSprengenBlock(BlockExplodeEvent ereignis) {
        sprenge(ereignis.blockList());
    }

    private void sprenge(List<Block> liste) {
        liste.removeIf(b -> {
            if (eintrag(b) == null) {
                return false;
            }
            entferne(b);
            return true;
        });
    }

    /** Brand: Feuer droppt nichts - nur der Eintrag geht. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimBrand(BlockBurnEvent ereignis) {
        if (eintrag(ereignis.getBlock()) != null) {
            vergiss(ereignis.getBlock());
        }
    }

    /**
     * Der letzte Riegel: Ein Geruest-Gegenstand der Menge 1, den kein Spieler wirft,
     * erscheint nie an einem Ort, an dem ein Leih-Geruest steht, oder an (oder unmittelbar
     * unter) einem, an dem eben eines stand.
     */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void beimErscheinen(ItemSpawnEvent ereignis) {
        Item ding = ereignis.getEntity();
        if (ding.getItemStack().getType() != Material.SCAFFOLDING || ding.getThrower() != null) {
            return;
        }
        Block b = ding.getLocation().getBlock();
        if (register.haeltZurueck(b.getWorld().getUID(), b.getX(), b.getY(), b.getZ(),
                plugin.getServer().getCurrentTick(), ding.getItemStack().getAmount())) {
            ereignis.setCancelled(true);
        }
    }
}
