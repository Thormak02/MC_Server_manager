package de.freimarken.paper;

import com.destroystokyo.paper.event.block.BlockDestroyEvent;
import de.freimarken.kern.Farmregel;
import de.freimarken.kern.Handspur;
import de.freimarken.kern.Pflanzenurteil;
import de.freimarken.kern.Pflanzenwerte;
import io.papermc.paper.event.block.BlockBreakBlockEvent;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockFertilizeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.projectiles.BlockProjectileSource;

/**
 * DIE PFLANZENWACHE [13.12.2026, R49 Plan 2.5, Bahn E] - Farmen aus Pflanzen entstehen
 * nicht, und was Maschinen ernten, gibt nichts.
 *
 * <p>Zwei Linien. Die ERSTE haelt den Ausloeser an (Kolbenhub, Fluss, Wachstum, Ausgabe
 * des Spenders, Dorfbewohner), und nichts verschwindet heimlich: Der Kolben bleibt stehen,
 * das Wasser steht vor dem Feld. Das NETZ darunter nimmt nur den Ertrag: Ein Nachbruch ohne
 * Spielerhand ({@code BlockDestroyEvent}), ein Kolben- oder Wasserbruch
 * ({@code BlockBreakBlockEvent}) und eine Sprengung ohne Spieler fallen ohne Beute.
 *
 * <p>Jede Regel ist ein Name in {@code farmschutz.regeln} (je Welt auch STATT dort in
 * {@code farmschutz.welten}); ob sie in einer Welt gilt, antwortet allein die Fassade
 * {@link Farmschutz#gilt} - diese Wache fuehrt keine eigene Weltliste. Jeder Abbruch ruft
 * {@code merkeAngehalten} (das Blockbuch schreibt dafuer nichts) und {@code melde} (Rauch
 * und Satz, gedrosselt von der Fassade).
 *
 * <p><b>Nie getroffen:</b> Handanbau, Erntesichel, Giesskanne, Kettenabbau (ein echtes
 * {@code BlockBreakEvent}), Knochenmehl von Hand, Rechtsklick-Ernte, Stein-Generatoren,
 * Kolbentueren (nur {@code arten} zaehlt), Plugin-Figuren ({@link Ortsfiguren#istFigur}).
 *
 * <p><b>Die Handspur</b> ({@link Handspur}) deckt den Nachbruch derselben Saeule nach einer
 * Spielerhandlung. Kolbenbrueche fragen sie NIE - sonst oeffnete ein Spieler, der neben
 * einer Farm einen Block bricht, die ganze Farm.
 *
 * <p><b>Last:</b> Die heissen Wege ({@code BlockFromToEvent}, {@code BlockGrowEvent},
 * {@code EntityChangeBlockEvent}) pruefen zuerst eine Enum- oder Typfrage; die Fassade
 * wird erst gefragt, wenn sie trifft. Kein Hoerer auf {@code BlockPhysicsEvent},
 * {@code ItemSpawnEvent} oder {@code InventoryPickupItemEvent}.
 */
final class Pflanzenwache implements Listener {

    /** Die aufgeloesten Werte: Namen sind schon Material - einmal gerechnet, nicht je Block. */
    record Stand(Pflanzenwerte werte, Set<Material> arten, Set<Material> spender,
            Set<Material> stock, Set<Material> bauBloecke) {

        static final Stand LEER = new Stand(Pflanzenwerte.VORGABE, EnumSet.noneOf(Material.class),
                EnumSet.noneOf(Material.class), EnumSet.noneOf(Material.class),
                EnumSet.noneOf(Material.class));
    }

    /** Die Sammelworte, die es als Sammlung auch ohne laufenden Server gibt (Proben). */
    private static final Map<String, Set<Material>> SAMMELWORTE = Map.of("crops",
            EnumSet.of(Material.WHEAT, Material.CARROTS, Material.POTATOES, Material.BEETROOTS,
                    Material.TORCHFLOWER_CROP, Material.PITCHER_CROP, Material.MELON_STEM,
                    Material.PUMPKIN_STEM, Material.ATTACHED_MELON_STEM,
                    Material.ATTACHED_PUMPKIN_STEM));

    private static final BlockFace[] WAAGRECHT = {BlockFace.NORTH, BlockFace.EAST,
            BlockFace.SOUTH, BlockFace.WEST};
    private static final BlockFace[] ALLE_SEITEN = {BlockFace.UP, BlockFace.DOWN,
            BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST};

    private final BiPredicate<World, Farmregel> gilt;
    private final Farmschutz farmschutz;
    private final Supplier<Sprache> sprache;
    private final LongSupplier tick;
    private final LongSupplier millis;
    private final Handspur spur = new Handspur();
    private final Map<UUID, Long> bauhinweise = new HashMap<>();
    private volatile Stand stand = Stand.LEER;

    Pflanzenwache(Farmschutz farmschutz, Supplier<Sprache> sprache) {
        this(farmschutz::gilt, farmschutz, sprache, () -> Bukkit.getCurrentTick(),
                System::currentTimeMillis);
    }

    /** Mit eigener Antwort auf "gilt" und eigener Uhr - fuer die Proben. */
    Pflanzenwache(BiPredicate<World, Farmregel> gilt, Farmschutz farmschutz,
            Supplier<Sprache> sprache, LongSupplier tick, LongSupplier millis) {
        if (gilt == null || farmschutz == null || sprache == null || tick == null
                || millis == null) {
            throw new IllegalArgumentException("Ohne Fassade, Sprache und Uhr schuetzt die"
                    + " Pflanzenwache nichts");
        }
        this.gilt = gilt;
        this.farmschutz = farmschutz;
        this.sprache = sprache;
        this.tick = tick;
        this.millis = millis;
    }

    // ------------------------------------------------------------------ Werte

    /** Nimmt neue Werte - beim Start und bei jedem Neuladen. Klagen gehen in {@code klagen}. */
    void setze(Pflanzenwerte werte, List<String> klagen) {
        stand = loese(werte, klagen);
    }

    /** Der aktuelle Stand - fuer den Startbericht und die Proben. */
    Stand stand() {
        return stand;
    }

    /**
     * Macht aus den Namen Materialien. {@code arten} nur Bloecke; ein Sammelwort ist ein
     * Block-Tag von Minecraft (oder ein eingebautes). Ein Name, den es nicht gibt, klagt
     * mit Pfad und faellt weg.
     */
    static Stand loese(Pflanzenwerte werte, List<String> klagen) {
        return loese(werte, klagen, Pflanzenwache::sammlung);
    }

    /** Wie {@link #loese(Pflanzenwerte, List)}, mit eigener Antwort auf ein Sammelwort. */
    static Stand loese(Pflanzenwerte werte, List<String> klagen,
            Function<String, Set<Material>> sammelwort) {
        return new Stand(werte,
                materialien(werte.arten(), Pflanzenwerte.PFAD + ".arten", true, klagen,
                        sammelwort),
                materialien(werte.spenderGegenstaende(),
                        Pflanzenwerte.PFAD + ".spender-gegenstaende", false, klagen,
                        sammelwort),
                materialien(werte.stockGegenstaende(),
                        Pflanzenwerte.PFAD + ".stock-gegenstaende", false, klagen,
                        sammelwort),
                materialien(werte.bauhinweisBloecke(),
                        Pflanzenwerte.PFAD + ".bauhinweis-bloecke", true, klagen,
                        sammelwort));
    }

    private static Set<Material> materialien(Set<String> namen, String pfad, boolean block,
            List<String> klagen, Function<String, Set<Material>> sammelwort) {
        Set<Material> raus = EnumSet.noneOf(Material.class);
        for (String name : namen) {
            Material einzeln = Material.matchMaterial(name);
            if (einzeln != null && (!block || istBlock(einzeln))) {
                raus.add(einzeln);
                continue;
            }
            Set<Material> sammlung = block ? sammelwort.apply(name) : null;
            if (sammlung != null) {
                raus.addAll(sammlung);
            } else {
                klagen.add("config.yml " + pfad + ": \"" + name + "\" ist "
                        + (block ? "keine Blockart und kein Sammelwort" : "kein Gegenstand")
                        + " von Minecraft - er faellt weg.");
            }
        }
        return raus;
    }

    /**
     * Ob die Art ein Block ist. {@code Material#isBlock} fragt die Registratur des Servers;
     * ohne Server (die Proben) wirft das einen {@code LinkageError} - dort gilt jede Art als
     * Block, auf dem Server ist die Frage echt.
     */
    private static boolean istBlock(Material art) {
        try {
            return art.isBlock();
        } catch (LinkageError ohneServer) {
            return true;
        }
    }

    private static Set<Material> sammlung(String name) {
        // Erst die eingebauten Sammelworte: Sie brauchen keinen Server (und die Proben auch
        // keinen). Erst danach die Block-Tags von Minecraft, falls einer laeuft.
        Set<Material> eingebaut = SAMMELWORTE.get(name);
        if (eingebaut != null) {
            return eingebaut;
        }
        if (Bukkit.getServer() == null) {
            return null;
        }
        NamespacedKey schluessel = NamespacedKey.fromString(name);
        Tag<Material> tag = schluessel == null ? null
                : Bukkit.getTag(Tag.REGISTRY_BLOCKS, schluessel, Material.class);
        return tag == null ? null : tag.getValues();
    }

    // --------------------------------------------------------------- Kolben

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimKolbenAus(BlockPistonExtendEvent ereignis) {
        kolben(ereignis, ereignis.getBlocks(), ereignis.getBlock());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimKolbenEin(BlockPistonRetractEvent ereignis) {
        kolben(ereignis, ereignis.getBlocks(), ereignis.getBlock());
    }

    private void kolben(org.bukkit.event.block.BlockPistonEvent ereignis, List<Block> bloecke,
            Block kolben) {
        Stand s = stand;
        if (s.arten.isEmpty() || bloecke.isEmpty()) {
            return;
        }
        List<Material> arten = new ArrayList<>(bloecke.size());
        for (Block b : bloecke) {
            arten.add(b.getType());
        }
        if (!Pflanzenurteil.kolbenHaelt(arten, s.arten)
                || !gilt.test(kolben.getWorld(), Farmregel.KOLBENERNTE)) {
            return;
        }
        ereignis.setCancelled(true);
        angehalten(ereignis, Farmregel.KOLBENERNTE, PflanzenschutzSatz.KOLBEN,
                kolben.getLocation(), null);
    }

    /** Das Netz: Ein Kolben- oder Wasserbruch einer Pflanze gibt weder Beute noch Erfahrung. */
    @EventHandler(priority = EventPriority.HIGH)
    public void beimBruchDurchBlock(BlockBreakBlockEvent ereignis) {
        Stand s = stand;
        Material pflanze = ereignis.getBlock().getType();
        if (!s.arten.contains(pflanze)) {
            return;
        }
        Material quelle = ereignis.getSource().getType();
        boolean kolben = quelle == Material.PISTON || quelle == Material.STICKY_PISTON
                || quelle == Material.MOVING_PISTON || quelle == Material.PISTON_HEAD;
        boolean wasser = quelle == Material.WATER;
        World welt = ereignis.getBlock().getWorld();
        Farmregel regel = kolben ? Farmregel.KOLBENERNTE : Farmregel.WASSERERNTE;
        if (!Pflanzenurteil.bruchOhneDrop(pflanze, s.arten, kolben || wasser)
                || !gilt.test(welt, regel)) {
            return;
        }
        ereignis.getDrops().clear();
        ereignis.setExpToDrop(0);
        melde(regel, kolben ? PflanzenschutzSatz.KOLBEN : PflanzenschutzSatz.WASSER,
                ereignis.getBlock().getLocation(), null);
    }

    // ---------------------------------------------------------------- Wasser

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimFliessen(BlockFromToEvent ereignis) {
        // Der heisseste Weg: jeder Fliessschritt. Erst Typfragen, dann die Fassade.
        if (ereignis.getBlock().getType() != Material.WATER) {
            return;
        }
        Stand s = stand;
        Material ziel = ereignis.getToBlock().getType();
        if (!Pflanzenurteil.wasserHaelt(true, ziel, s.arten)
                || !gilt.test(ereignis.getBlock().getWorld(), Farmregel.WASSERERNTE)) {
            return;
        }
        ereignis.setCancelled(true);
        angehalten(ereignis, Farmregel.WASSERERNTE, PflanzenschutzSatz.WASSER,
                ereignis.getToBlock().getLocation(), null);
    }

    // ---------------------------------------------------------------- Kaktus

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimWachsen(BlockGrowEvent ereignis) {
        // Erste Pruefung: der neue Zustand. Alles ausser einem neuen Kaktus ist sofort durch.
        if (ereignis.getNewState().getType() != Material.CACTUS) {
            return;
        }
        Block block = ereignis.getBlock();
        if (!Pflanzenurteil.kaktusHaelt(block.getType().isAir(), true, festerNachbar(block))
                || !gilt.test(block.getWorld(), Farmregel.KAKTUSFARM)) {
            return;
        }
        ereignis.setCancelled(true);
        angehalten(ereignis, Farmregel.KAKTUSFARM, PflanzenschutzSatz.KAKTUS,
                block.getLocation(), null);
    }

    private static boolean festerNachbar(Block block) {
        for (BlockFace seite : WAAGRECHT) {
            Material m = block.getRelative(seite).getType();
            if (m.isSolid() || m == Material.LAVA) {
                return true;
            }
        }
        return false;
    }

    // --------------------------------------------------------------- Spender

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimAusgeben(BlockDispenseEvent ereignis) {
        Stand s = stand;
        Material gegenstand = ereignis.getItem().getType();
        boolean duenger = s.spender.contains(gegenstand);
        boolean stock = s.stock.contains(gegenstand);
        if ((!duenger && !stock) || ereignis.getBlock().getType() != Material.DISPENSER) {
            return;
        }
        Block spender = ereignis.getBlock();
        if (!(spender.getBlockData() instanceof Directional richtung)) {
            return;
        }
        Block ziel = spender.getRelative(richtung.getFacing());
        Material zielart = ziel.getType();
        if (duenger && Pflanzenurteil.spenderHaelt(gegenstand, s.spender, zielart.isAir(),
                ziel.getState(false) instanceof InventoryHolder)
                && gilt.test(spender.getWorld(), Farmregel.SPENDERDUENGER)) {
            ereignis.setCancelled(true);
            angehalten(ereignis, Farmregel.SPENDERDUENGER, PflanzenschutzSatz.SPENDER,
                    spender.getLocation(), null);
            return;
        }
        if (stock && Pflanzenurteil.stockHaelt(gegenstand, s.stock,
                zielart == Material.BEEHIVE || zielart == Material.BEE_NEST)
                && gilt.test(spender.getWorld(), Farmregel.SPENDERSTOCK)) {
            ereignis.setCancelled(true);
            angehalten(ereignis, Farmregel.SPENDERSTOCK, PflanzenschutzSatz.BIENENSTOCK,
                    spender.getLocation(), null);
        }
    }

    /** Der Rueckhalt: Duengen ohne Spieler ist immer ein Spender. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimDuengen(BlockFertilizeEvent ereignis) {
        if (ereignis.getPlayer() != null
                || !gilt.test(ereignis.getBlock().getWorld(), Farmregel.SPENDERDUENGER)) {
            return;
        }
        ereignis.setCancelled(true);
        angehalten(ereignis, Farmregel.SPENDERDUENGER, PflanzenschutzSatz.SPENDER,
                ereignis.getBlock().getLocation(), null);
    }

    // ------------------------------------------------------- Wesen und Pfeile

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimWandeln(EntityChangeBlockEvent ereignis) {
        // Die Wesenart zuerst: Fallende Bloecke und Co. gehen sofort durch.
        EntityType art = ereignis.getEntityType();
        Farmregel regel;
        PflanzenschutzSatz satz;
        if (art == EntityType.VILLAGER) {
            regel = Farmregel.BAUERN;
            satz = PflanzenschutzSatz.DORFBEWOHNER;
        } else if (art == EntityType.FOX) {
            regel = Farmregel.FUCHS;
            satz = PflanzenschutzSatz.FUCHS;
        } else if (ereignis.getEntity() instanceof AbstractArrow pfeil
                && pfeil.getShooter() instanceof BlockProjectileSource) {
            regel = Farmregel.SPENDERPFEIL;
            satz = PflanzenschutzSatz.SPENDERPFEIL;
        } else {
            return;
        }
        Stand s = stand;
        Material alt = ereignis.getBlock().getType();
        Material neu = ereignis.getTo();
        boolean figur = Ortsfiguren.istFigur(ereignis.getEntity());
        boolean haelt = regel == Farmregel.SPENDERPFEIL
                ? Pflanzenurteil.pfeilHaelt(true, alt, s.arten)
                : Pflanzenurteil.wesenHaelt(alt, neu, s.arten, figur);
        if (!haelt || !gilt.test(ereignis.getBlock().getWorld(), regel)) {
            return;
        }
        ereignis.setCancelled(true);
        angehalten(ereignis, regel, satz, ereignis.getBlock().getLocation(), null);
    }

    // -------------------------------------------------------------- Sprengung

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimSprengen(EntityExplodeEvent ereignis) {
        Stand s = stand;
        if (s.arten.isEmpty() || ereignis.blockList().isEmpty()
                || !gilt.test(ereignis.getEntity().getWorld(), Farmregel.SPRENGERNTE)) {
            return;
        }
        // Der Spieler hinter einer Ursache (Zuender, Schuetze, Besitzer): Seine Sprengung
        // erntet wie vorher. Ohne ihn fallen die Pflanzen der Sprengliste ohne Beute.
        if (farmschutz.spielerHinter(ereignis.getEntity()) != null) {
            return;
        }
        Location ort = null;
        Iterator<Block> es = ereignis.blockList().iterator();
        while (es.hasNext()) {
            Block block = es.next();
            if (s.arten.contains(block.getType())) {
                es.remove();
                block.setType(Material.AIR, false);
                if (ort == null) {
                    ort = block.getLocation();
                }
            }
        }
        if (ort != null) {
            melde(Farmregel.SPRENGERNTE, PflanzenschutzSatz.SPRENGERNTE, ort, null);
        }
    }

    // -------------------------------------------------------------- Zerfall

    /** Der Nachbruch ohne Spieler: ohne Beute, ausser die Handspur deckt ihn. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimZerfall(BlockDestroyEvent ereignis) {
        if (!ereignis.willDrop()) {
            return;
        }
        Block block = ereignis.getBlock();
        Stand s = stand;
        if (!s.arten.contains(block.getType())
                || !gilt.test(block.getWorld(), Farmregel.ZERFALL)) {
            return;
        }
        boolean gedeckt = spur.deckt(block.getWorld().getName(), block.getX(), block.getY(),
                block.getZ(), tick.getAsLong());
        if (!Pflanzenurteil.zerfallOhneDrop(block.getType(), s.arten, gedeckt)) {
            return;
        }
        ereignis.setWillDrop(false);
        ereignis.setExpToDrop(0);
        melde(Farmregel.ZERFALL, PflanzenschutzSatz.ZERFALL, block.getLocation(), null);
    }

    // --------------------------------------------------------------- Handspur

    /** Bricht ein Spieler eine Pflanze oder ihren Halt, deckt die Spur den Nachbruch. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimAbbau(BlockBreakEvent ereignis) {
        Stand s = stand;
        if (s.arten.isEmpty()) {
            return;
        }
        Block block = ereignis.getBlock();
        if (!gilt.test(block.getWorld(), Farmregel.ZERFALL)) {
            return;
        }
        legeSpurAn(s, block, ALLE_SEITEN, false);
    }

    /** Ein gesetzter Block neben einem Kaktus - der Kaktus bricht dann, der Spieler war es. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimSetzen(BlockPlaceEvent ereignis) {
        Stand s = stand;
        if (s.arten.isEmpty()) {
            return;
        }
        Block block = ereignis.getBlockPlaced();
        if (gilt.test(block.getWorld(), Farmregel.ZERFALL)) {
            legeSpurAn(s, block, WAAGRECHT, true);
        }
        bauhinweis(ereignis.getPlayer(), s, block);
    }

    /** Wer das Ackerland zertrampelt, loest den Nachbruch der Pflanze darueber aus. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimBetreten(PlayerInteractEvent ereignis) {
        if (ereignis.getAction() != Action.PHYSICAL || ereignis.getClickedBlock() == null
                || ereignis.getClickedBlock().getType() != Material.FARMLAND) {
            return;
        }
        Block block = ereignis.getClickedBlock();
        if (stand.arten.isEmpty() || !gilt.test(block.getWorld(), Farmregel.ZERFALL)) {
            return;
        }
        Pflanzenwerte w = stand.werte;
        spur.lege(block.getWorld().getName(), block.getX(), block.getY(), block.getZ(),
                w.handspurWeite(), w.handspurHoehe(), tick.getAsLong(), w.handspurTicks());
    }

    /**
     * Legt eine Spur an jeden Block unter {@code seiten}, der eine Pflanze ist - und an den
     * Block selbst, wenn er eine ist. Die Weite waechst bei Chorus und Kakao.
     */
    private void legeSpurAn(Stand s, Block block, BlockFace[] seiten, boolean gesetzt) {
        Material m = block.getType();
        boolean selbst = s.arten.contains(m);
        boolean chorus = chorus(m);
        boolean kakao = m == Material.COCOA;
        boolean nah = selbst;
        boolean kaktusNebenan = false;
        for (BlockFace seite : seiten) {
            Material nachbar = block.getRelative(seite).getType();
            if (s.arten.contains(nachbar)) {
                nah = true;
                kaktusNebenan |= nachbar == Material.CACTUS;
                chorus |= chorus(nachbar);
                kakao |= nachbar == Material.COCOA;
            }
        }
        if (!nah) {
            return;
        }
        Pflanzenwerte w = s.werte;
        spur.lege(block.getWorld().getName(), block.getX(), block.getY(), block.getZ(),
                spurWeite(w.spurWeite(chorus, kakao), gesetzt, kaktusNebenan),
                w.handspurHoehe(), tick.getAsLong(),
                w.handspurTicks());
    }

    /**
     * Ein gesetzter Block neben einem Kaktus steht in der Nachbarsaeule des Kaktus: die Spur
     * muss mindestens eine Saeule weit reichen, sonst deckt sie den Kaktus nicht.
     */
    static int spurWeite(int weite, boolean gesetzt, boolean kaktusNebenan) {
        return gesetzt && kaktusNebenan ? Math.max(weite, 1) : weite;
    }

    private static boolean chorus(Material m) {
        return m == Material.CHORUS_PLANT || m == Material.CHORUS_FLOWER;
    }

    // -------------------------------------------------------------- Bauhinweis

    /** Ein Satz beim Bau einer Maschine neben einer Pflanze - nichts wird abgebrochen. */
    private void bauhinweis(Player spieler, Stand s, Block gesetzt) {
        if (!Pflanzenurteil.bauhinweisBlock(gesetzt.getType(), s.bauBloecke)
                || !gilt.test(gesetzt.getWorld(), Farmregel.BAUHINWEIS)) {
            return;
        }
        int r = s.werte.bauhinweisAbstand();
        boolean pflanze = false;
        for (int dx = -r; dx <= r && !pflanze; dx++) {
            for (int dy = -r; dy <= r && !pflanze; dy++) {
                for (int dz = -r; dz <= r && !pflanze; dz++) {
                    pflanze = s.arten.contains(gesetzt.getRelative(dx, dy, dz).getType());
                }
            }
        }
        if (!pflanze) {
            return;
        }
        long jetzt = millis.getAsLong();
        Long letzte = bauhinweise.get(spieler.getUniqueId());
        if (!Pflanzenurteil.bauhinweisFaellig(letzte, jetzt, s.werte.bauhinweisMinuten())) {
            return;
        }
        bauhinweise.put(spieler.getUniqueId(), jetzt);
        sprache.get().sende(spieler, PflanzenschutzSatz.BAUHINWEIS, Einsatz.keine());
    }

    /** Vergisst, wann ein Spieler den Bauhinweis zuletzt sah - beim Verlassen. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimGehen(PlayerQuitEvent ereignis) {
        bauhinweise.remove(ereignis.getPlayer().getUniqueId());
    }

    // ----------------------------------------------------------------- Melden

    private void angehalten(Event ereignis, Farmregel regel, PflanzenschutzSatz satz,
            Location ort, Player taeter) {
        farmschutz.merkeAngehalten(ereignis);
        melde(regel, satz, ort, taeter);
    }

    private void melde(Farmregel regel, PflanzenschutzSatz satz, Location ort,
            Player taeter) {
        farmschutz.melde(regel, satz, Einsatz.keine(), ort, taeter);
    }

    /** Wie viele Spuren stehen - fuer die Proben. */
    int spuren() {
        return spur.anzahl(tick.getAsLong());
    }

    /** Fuer den Startbericht: wie viele Arten gelten. */
    int artenZahl() {
        return stand.arten.size();
    }
}
