package de.freimarken.paper;

import de.freimarken.kern.Quader;
import de.freimarken.kern.Tat;
import io.papermc.paper.event.entity.EntityKnockbackEvent;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.Boss;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockFormEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.block.LeavesDecayEvent;
import org.bukkit.event.entity.AreaEffectCloudApplyEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.PortalCreateEvent;
import org.bukkit.event.world.StructureGrowEvent;

/**
 * Der Schutz der Ankunftshaeuser [R61a] - in jeder Welt derselbe, auch dort, wo sonst jeder
 * bauen darf.
 *
 * <p>Zwei Haelften: Als {@link Schutzwache.Ortsregel} steht sie ganz vorn in der Kette und
 * sagt dem SPIELER nein - bauen, abbauen, Eimer, Behaelter, Rahmen. Als Zuhoerer haelt sie
 * alles, was ohne Spieler geschieht: Sprengung, Feuer, Fluessigkeit, Kolben, Werfer, Wesen.
 * Die Weltregeln der config.yml gelten daneben weiter; dieser Schutz haengt an keiner.
 *
 * <p><b>Wer im Haus steht, ist unverwundbar und harmlos.</b> Beides zusammen: Nur das erste
 * waere ein Unterstand, aus dem man schiesst. Leere und {@code /kill} toeten weiter.
 *
 * <p><b>Die Kosten:</b> Schaden, Zielwahl und Ausbreitung feuern hundertfach je Tick. Darum
 * zuerst die Welt - ein Vergleich je Haus -, dann sechs Zahlen, und kein {@code Location}
 * auf dem Weg dorthin.
 */
final class Ankunftsschutz implements Schutzwache.Ortsregel, Listener {

    /** Woran ein Spieler auch im Haus stirbt. */
    private static final Set<EntityDamageEvent.DamageCause> TOEDLICH = Set.of(
            EntityDamageEvent.DamageCause.VOID, EntityDamageEvent.DamageCause.KILL,
            EntityDamageEvent.DamageCause.SUICIDE,
            EntityDamageEvent.DamageCause.WORLD_BORDER);

    /** So weit um das Haus werden Monster gefragt, ob sie jemanden darin jagen. */
    private static final double UMKREIS = 32.0;

    private record Zone(World welt, Ankunftsort ort, Quader haus, Quader vorplatz) {

        boolean enthaelt(int x, int y, int z) {
            return haus.enthaelt(x, y, z) || vorplatz.enthaelt(x, y, z);
        }
    }

    private final Zone[] zonen;
    private final Sprache sprache;

    /** @param haeuser je Welt das Haus, das dort steht */
    Ankunftsschutz(Map<World, Ankunftsort> haeuser, Sprache sprache) {
        this.zonen = haeuser.entrySet().stream()
                .map(e -> new Zone(e.getKey(), e.getValue(), e.getValue().schutzHaus(),
                        e.getValue().schutzVorplatz()))
                .toArray(Zone[]::new);
        this.sprache = sprache;
    }

    // === Wo =================================================================

    /** Das Ankunftshaus dieser Welt - fuer jeden, der wissen will, wo die Figur steht. */
    Optional<Ankunftsort> haus(World welt) {
        for (Zone zone : zonen) {
            if (zone.welt() == welt) {
                return Optional.of(zone.ort());
            }
        }
        return Optional.empty();
    }

    /** Liegt dieser Block im geschuetzten Bereich eines Hauses? */
    boolean geschuetzt(World welt, int x, int y, int z) {
        for (Zone zone : zonen) {
            // Dieselbe Welt ist auf einem Server immer dasselbe Objekt.
            if (zone.welt() == welt) {
                return zone.enthaelt(x, y, z);
            }
        }
        return false;
    }

    private boolean geschuetzt(Block block) {
        return geschuetzt(block.getWorld(), block.getX(), block.getY(), block.getZ());
    }

    private boolean darin(Entity wesen) {
        return geschuetzt(wesen.getWorld(), Location.locToBlock(wesen.getX()),
                Location.locToBlock(wesen.getY()), Location.locToBlock(wesen.getZ()));
    }

    private boolean geschuetzterSpieler(Entity wesen) {
        return wesen instanceof Player && darin(wesen);
    }

    // === Die Ortsregel ======================================================

    @Override
    public Urteil pruefe(Player spieler, Tat tat, Location ort) {
        return zustaendig(ort) ? Urteil.VERBOTEN : Urteil.NICHT_ZUSTAENDIG;
    }

    @Override
    public Component grund(Player spieler, Tat tat, Location ort) {
        return Schutztext.ankunftshausBalken(sprache);
    }

    @Override
    public boolean zustaendig(Location ort) {
        return geschuetzt(ort.getWorld(), ort.getBlockX(), ort.getBlockY(), ort.getBlockZ());
    }

    // === Bloecke ============================================================

    /** Auch der Drache: Was er zerfliegt, kommt als Sprengung. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimSprengen(EntityExplodeEvent ereignis) {
        ereignis.blockList().removeIf(this::geschuetzt);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimBlocksprengen(BlockExplodeEvent ereignis) {
        ereignis.blockList().removeIf(this::geschuetzt);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimAbbrennen(BlockBurnEvent ereignis) {
        if (geschuetzt(ereignis.getBlock())) {
            ereignis.setCancelled(true);
        }
    }

    /**
     * Anzuenden durch einen Spieler ist BAUEN und gehoert der Schutzwache - mit Teamrecht.
     * Hier nur, was sie nicht sieht: aus dem Haus HINAUS.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimEntzuenden(BlockIgniteEvent ereignis) {
        Player spieler = ereignis.getPlayer();
        if (spieler == null ? geschuetzt(ereignis.getBlock())
                : hinausVerboten(spieler, ereignis.getBlock())) {
            ereignis.setCancelled(true);
        }
    }

    /** Lava vor die Tuer giessen - ihr Schaden nennt keinen Verursacher. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimAusgiessen(PlayerBucketEmptyEvent ereignis) {
        if (ereignis.getBucket() == Material.LAVA_BUCKET
                && hinausVerboten(ereignis.getPlayer(), ereignis.getBlock())) {
            ereignis.setCancelled(true);
        }
    }

    /** Bett und Seelenanker sprengen in der falschen Welt - auch das ohne Verursacher. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimKlicken(PlayerInteractEvent ereignis) {
        Block block = ereignis.getClickedBlock();
        if (block != null && ereignis.getAction() == Action.RIGHT_CLICK_BLOCK
                && sprengtBeimKlick(block.getType())
                && hinausVerboten(ereignis.getPlayer(), block)) {
            ereignis.setUseInteractedBlock(Event.Result.DENY);
        }
    }

    private static boolean sprengtBeimKlick(Material art) {
        return art == Material.RESPAWN_ANCHOR || art.name().endsWith("_BED");
    }

    /**
     * Steht der Spieler im Haus und meint einen Block draussen? Dann waere er unverwundbar
     * und sein Opfer nicht. Sagt es ihm auch.
     *
     * <p>Nicht ueber die {@link Schutzwache.Ortsregel}: Deren Kette sucht den Grund ueber den
     * ORT, und der liegt ausserhalb. Und nicht fuer jedes Bauen: Wer am Vorplatz eingemauert
     * wird, muss sich hinausgraben koennen.
     */
    private boolean hinausVerboten(Player spieler, Block block) {
        if (!darin(spieler) || geschuetzt(block)
                || spieler.hasPermission(Schutzwache.UEBERALL)) {
            return false;
        }
        spieler.sendActionBar(Schutztext.ankunftshausBalken(sprache));
        return true;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimAusbreiten(BlockSpreadEvent ereignis) {
        if (geschuetzt(ereignis.getBlock())) {
            ereignis.setCancelled(true);
        }
    }

    /** Schnee, Eis und erstarrte Lava - auch durch Wesen (Schneegolem, Frostlaeufer). */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimEntstehen(BlockFormEvent ereignis) {
        if (geschuetzt(ereignis.getBlock())) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimVergehen(BlockFadeEvent ereignis) {
        if (geschuetzt(ereignis.getBlock())) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimLaubfall(LeavesDecayEvent ereignis) {
        if (geschuetzt(ereignis.getBlock())) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimFliessen(BlockFromToEvent ereignis) {
        if (geschuetzt(ereignis.getToBlock())) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimKolbenSchieben(BlockPistonExtendEvent ereignis) {
        if (kolbenTrifft(ereignis.getBlock(), ereignis.getBlocks(), ereignis.getDirection())) {
            ereignis.setCancelled(true);
        }
    }

    /** {@code getDirection} ist die Blickrichtung des Kolbens; gezogen wird zu ihm hin. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimKolbenZiehen(BlockPistonRetractEvent ereignis) {
        if (kolbenTrifft(ereignis.getBlock(), ereignis.getBlocks(),
                ereignis.getDirection().getOppositeFace())) {
            ereignis.setCancelled(true);
        }
    }

    /** Bewegt dieser Kolben einen Block aus dem Haus, hinein, oder seinen Kopf hinein? */
    boolean kolbenTrifft(Block kolben, List<Block> bewegte, BlockFace richtung) {
        if (geschuetzt(kolben.getWorld(), kolben.getX() + richtung.getModX(),
                kolben.getY() + richtung.getModY(), kolben.getZ() + richtung.getModZ())) {
            return true;
        }
        for (Block block : bewegte) {
            if (geschuetzt(block) || geschuetzt(block.getWorld(),
                    block.getX() + richtung.getModX(), block.getY() + richtung.getModY(),
                    block.getZ() + richtung.getModZ())) {
                return true;
            }
        }
        return false;
    }

    /** Ein Werfer direkt an der Grenze - Eimer, Feuerzeug, Shulkerkiste, Pfeil. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimAusgeben(BlockDispenseEvent ereignis) {
        Block werfer = ereignis.getBlock();
        if (haus(werfer.getWorld()).isPresent()
                && werfer.getBlockData() instanceof Directional richtung
                && geschuetzt(werfer.getRelative(richtung.getFacing()))) {
            ereignis.setCancelled(true);
        }
    }

    /** Enderman, Ziege, Silberfisch, Wither, fallender Sand - nicht der Spieler selbst. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimWesenblock(EntityChangeBlockEvent ereignis) {
        if (!(ereignis.getEntity() instanceof Player) && geschuetzt(ereignis.getBlock())) {
            ereignis.setCancelled(true);
        }
    }

    /** Einen Rahmen, den ein Spieler abnimmt, regelt die Schutzwache. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimHaengenden(HangingBreakEvent ereignis) {
        boolean sprengung = ereignis.getCause() == HangingBreakEvent.RemoveCause.EXPLOSION;
        boolean fremdeHand = ereignis instanceof HangingBreakByEntityEvent durch
                && !(durch.getRemover() instanceof Player);
        if ((sprengung || fremdeHand) && darin(ereignis.getEntity())) {
            ereignis.setCancelled(true);
        }
    }

    /** Boote, Loren, Ruestungsstaender und Endkristalle - die Schutzwache sieht sie nicht. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimPlatzieren(EntityPlaceEvent ereignis) {
        if (darin(ereignis.getEntity()) && (ereignis.getPlayer() == null
                || !ereignis.getPlayer().hasPermission(Schutzwache.UEBERALL))) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimWachsen(StructureGrowEvent ereignis) {
        if (trifft(ereignis.getWorld(), ereignis.getBlocks())) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimPortal(PortalCreateEvent ereignis) {
        if (trifft(ereignis.getWorld(), ereignis.getBlocks())) {
            ereignis.setCancelled(true);
        }
    }

    private boolean trifft(World welt, List<BlockState> bloecke) {
        for (BlockState block : bloecke) {
            if (geschuetzt(welt, block.getX(), block.getY(), block.getZ())) {
                return true;
            }
        }
        return false;
    }

    // === Spieler und Wesen ==================================================

    /** Kein Monster entsteht im Haus - ausser ein Plugin setzt es ausdruecklich dorthin. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimEntstehenEinesWesens(CreatureSpawnEvent ereignis) {
        if (ereignis.getSpawnReason() != CreatureSpawnEvent.SpawnReason.CUSTOM
                && ereignis.getEntity() instanceof Enemy && darin(ereignis.getEntity())) {
            ereignis.setCancelled(true);
        }
    }

    /**
     * Wer im Haus steht, nimmt keinen Schaden - und wer darin steht, macht keinen.
     *
     * <p>LOW: vor allen Wachen, die an einem Treffer etwas buchen.
     */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void beimSchaden(EntityDamageEvent ereignis) {
        if (TOEDLICH.contains(ereignis.getCause())) {
            return;
        }
        if (geschuetzterSpieler(ereignis.getEntity())
                || ereignis instanceof EntityDamageByEntityEvent
                && ausDemHaus(ereignis)) {
            ereignis.setCancelled(true);
        }
    }

    /**
     * Der Verursacher und nicht der Pfeil: Der Schuetze steht drin, sein Pfeil nicht. Beim
     * zahmen Tier zaehlt sein Besitzer - ein Wolf waere sonst der verlaengerte Arm.
     */
    private boolean ausDemHaus(EntityDamageEvent ereignis) {
        Entity taeter = ereignis.getDamageSource().getCausingEntity();
        if (taeter instanceof Player) {
            return taeter != ereignis.getEntity() && darin(taeter);
        }
        return taeter instanceof Tameable tier && haus(tier.getWorld()).isPresent()
                && tier.getOwner() instanceof Player besitzer && darin(besitzer);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void beimAnzuenden(EntityCombustEvent ereignis) {
        if (geschuetzterSpieler(ereignis.getEntity())) {
            ereignis.setCancelled(true);
        }
    }

    /** Ein Wurftrank wirkt im Haus nur auf den, der ihn warf - von dort hinaus auf niemand. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void beimWurftrank(PotionSplashEvent ereignis) {
        Object werfer = ereignis.getPotion().getShooter();
        boolean vonDrinnen = werfer instanceof Player spieler && darin(spieler);
        for (LivingEntity getroffen : ereignis.getAffectedEntities()) {
            if (getroffen != werfer && (vonDrinnen || geschuetzterSpieler(getroffen))) {
                ereignis.setIntensity(getroffen, 0.0);
            }
        }
    }

    /** Dieselbe Regel fuer die Wolke eines Verweiltranks - gefragt, wo der Werfer JETZT steht. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void beiTrankwolke(AreaEffectCloudApplyEvent ereignis) {
        Object werfer = ereignis.getEntity().getSource();
        boolean vonDrinnen = werfer instanceof Player spieler && darin(spieler);
        ereignis.getAffectedEntities().removeIf(getroffen -> getroffen != werfer
                && (vonDrinnen || geschuetzterSpieler(getroffen)));
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void beimStoss(EntityKnockbackEvent ereignis) {
        if (geschuetzterSpieler(ereignis.getEntity())) {
            ereignis.setCancelled(true);
        }
    }

    /** Die Angel zieht niemanden aus dem Haus. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void beimAngeln(PlayerFishEvent ereignis) {
        if (ereignis.getCaught() != null && geschuetzterSpieler(ereignis.getCaught())) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void beimZielen(EntityTargetEvent ereignis) {
        if (ereignis.getTarget() != null && geschuetzterSpieler(ereignis.getTarget())) {
            ereignis.setCancelled(true);
        }
    }

    /**
     * Der langsame Takt: Wer VOR dem Eintreten gejagt wurde, wird es danach nicht mehr, und
     * was hineingelaufen ist, verschwindet.
     *
     * <p>Nur mit einem Spieler im Haus - sonst stoert dort niemanden etwas. Benannte
     * Monster, Bosse und alles vom Plugin bleiben; sie verlieren nur ihr Ziel.
     */
    void takt() {
        for (Zone zone : zonen) {
            boolean besucht = false;
            for (Player spieler : zone.welt().getPlayers()) {
                if (darin(spieler)) {
                    besucht = true;
                    break;
                }
            }
            if (!besucht) {
                continue;
            }
            Ankunftsort ort = zone.ort();
            Location mitte = new Location(zone.welt(), ort.ankunftX(), ort.ankunftY(),
                    ort.ankunftZ());
            for (Mob wesen : mitte.getNearbyEntitiesByType(Mob.class, UMKREIS)) {
                if (wesen.getTarget() != null && geschuetzterSpieler(wesen.getTarget())) {
                    wesen.setTarget(null);
                }
                if (darfWeg(wesen) && darin(wesen)) {
                    wesen.remove();
                }
            }
        }
    }

    /** Ein wildes Monster - ohne Namen, kein Boss und nicht vom Plugin gestellt. */
    private static boolean darfWeg(Mob wesen) {
        if (!(wesen instanceof Enemy) || wesen instanceof Boss || wesen.customName() != null) {
            return false;
        }
        for (String etikett : wesen.getScoreboardTags()) {
            if (etikett.startsWith(Strukturgriff.MERKVORSILBE)) {
                return false;
            }
        }
        return wesen.getPersistentDataContainer().getKeys().stream()
                .noneMatch(k -> Strukturgriff.SCHLUESSELRAUM.equals(k.getNamespace()));
    }
}
