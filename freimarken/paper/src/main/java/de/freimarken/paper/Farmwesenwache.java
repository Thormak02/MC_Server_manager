package de.freimarken.paper;

import com.destroystokyo.paper.event.entity.ThrownEggHatchEvent;
import de.freimarken.kern.Farmentstehwerte;
import de.freimarken.kern.Farmentstehwerte.Schritt;
import de.freimarken.kern.Farmschutzwerte;
import de.freimarken.kern.Farmregel;
import de.freimarken.kern.Kreischerruhe;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.BiPredicate;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.entity.Egg;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockShearEntityEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.entity.ItemMergeEvent;
import org.bukkit.event.entity.SpawnerSpawnEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

/**
 * DIE FARMWESENWACHE [13.12.2026, R49 Bahn D, Plan 2.4/2.5]: was Farmen speist, entsteht
 * nicht - Spawngruende (entstehen, dazu das Ei aus dem Werfer), gebauter Boden (boden,
 * nie fuer den Waerter), natuerliche Spawner mit Vorrat
 * (spawner, spawner-ertrag), die Kreischer-Ruhe nach dem Tod eines Waerters (kreischer),
 * das Scheren per Spender (schur) und der Piglin-Tausch per Werfer (piglin-hand).
 *
 * <p>Ob eine REGEL in einer Welt gilt, fragt die Wache eine Naht ({@code gilt}, im Betrieb
 * {@code farmschutz::gilt}); eine Sperre meldet sie ueber {@code melder} (im Betrieb
 * {@code farmschutz::melde}: Satz, Rauch, gedrosselt). Die Wache entscheidet nie selbst,
 * welche Regel wo gilt, und sie sendet nichts selbst.
 *
 * <p>Was das Plugin selbst setzt (Grund {@code custom}), wird nie gesperrt, und eine
 * benannte Figur ({@code Ortsfiguren.istFigur}) nie angefasst.
 *
 * <p><b>Spawner:</b> Jeder Spawner in einem FARMGEBIET ist ein Server-Spawner - ohne
 * Vorrat, nie still. Alle anderen geben {@code vorrat} Wesen und werden dann einmal
 * stillgelegt (Reichweite 0, nie negativ). Der Ursprungswert steht im Block; eine Aenderung
 * der Regel oder des Vorrats holt den Spawner beim naechsten Laden des Chunks zurueck.
 */
final class Farmwesenwache implements Listener {

    /** Im Chunk: der Fingerabdruck der Werte, mit denen ein Spawner still wurde. */
    static final NamespacedKey CHUNKMARKE = new NamespacedKey("farmschutz",
            "stille-spawner");

    /**
     * Am Wesen: ob sein Spawner in einem Farmgebiet stand, gesetzt BEIM ENTSTEHEN [R50 C50]
     * (1 = Farmgebiet, 0 = nicht). Der Spawner-Block ist die Herkunft, nicht der Ort des
     * Wesens: Es entsteht bis zu vier Bloecke daneben und stirbt irgendwo.
     */
    static final NamespacedKey HERKUNFTSMARKE = new NamespacedKey("farmschutz",
            "spawner-im-farmgebiet");

    private final Supplier<Farmentstehwerte> werte;
    private final Supplier<Farmschutzwerte> gebiete;
    private final BiPredicate<World, Farmregel> gilt;
    private final Farmmelder melder;
    private final Predicate<Entity> istFigur;
    private final Predicate<Block> gebaut;
    private final Supplier<? extends Collection<World>> welten;
    private final LongSupplier uhr;
    private final Kreischerruhe ruhe = new Kreischerruhe();

    /**
     * @param werte    die geltenden Werte (neuladbar - bei jedem Ereignis gefragt)
     * @param gebiete  die Werte des Farmschutzes - die Farmgebiete stehen NUR dort
     * @param gilt     ob eine Farmregel in einer Welt gilt ({@code farmschutz::gilt})
     * @param melder   wohin eine Sperre gemeldet wird ({@code farmschutz::melde})
     * @param istFigur ob ein Wesen eine benannte Figur des Plugins ist
     * @param gebaut   ob unter einem Block ein Spieler gebaut hat (Blockmarke)
     * @param welten   die geladenen Welten - fuer das Neuladen der stillen Spawner
     * @param uhr      die Zeit in Millisekunden
     */
    Farmwesenwache(Supplier<Farmentstehwerte> werte, Supplier<Farmschutzwerte> gebiete,
            BiPredicate<World, Farmregel> gilt,
            Farmmelder melder, Predicate<Entity> istFigur, Predicate<Block> gebaut,
            Supplier<? extends Collection<World>> welten, LongSupplier uhr) {
        if (werte == null || gebiete == null || gilt == null || melder == null || istFigur == null
                || gebaut == null || welten == null || uhr == null) {
            throw new IllegalArgumentException("Ohne Werte, Regelfrage, Melder, Figurenfrage,"
                    + " Bodenfrage, Welten und Uhr entscheidet die Farmwesenwache nichts");
        }
        this.werte = werte;
        this.gebiete = gebiete;
        this.gilt = gilt;
        this.melder = melder;
        this.istFigur = istFigur;
        this.gebaut = gebaut;
        this.welten = welten;
        this.uhr = uhr;
    }

    /** Die kleinen Namen der Aufzaehlungen - einmal gerechnet: Das Entstehen ist heiss. */
    private static final java.util.Map<Enum<?>, String> KLEIN =
            new java.util.concurrent.ConcurrentHashMap<>();

    private static String klein(Enum<?> wert) {
        return KLEIN.computeIfAbsent(wert, e -> e.name().toLowerCase(Locale.ROOT));
    }

    // ------------------------------------------------------------------ Entstehen

    /** entstehen, kreischer und boden - der erste Vergleich ist der Enum-Grund. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimEntstehen(CreatureSpawnEvent ereignis) {
        SpawnReason anlass = ereignis.getSpawnReason();
        if (anlass == SpawnReason.CUSTOM) {
            return;
        }
        Farmentstehwerte w = werte.get();
        String grund = klein(anlass);
        LivingEntity wesen = ereignis.getEntity();
        Location ort = ereignis.getLocation();
        World welt = ort.getWorld();
        if (w.kenntGrund(grund)) {
            String art = wesen.getType().getKey().getKey();
            if (w.grundGesperrt(grund, art) && gilt.test(welt, Farmregel.ENTSTEHEN)
                    && !istFigur.test(wesen)) {
                ereignis.setCancelled(true);
                melder.melde(Farmregel.ENTSTEHEN, FarmwesenSatz.ENTSTEHEN,
                        Einsatz.von("art", art.replace('_', ' ')), ort, null);
                return;
            }
        }
        if (anlass != SpawnReason.NATURAL) {
            return;
        }
        if (wesen.getType() == EntityType.WARDEN) {
            if (gilt.test(welt, Farmregel.KREISCHER)) {
                int minuten = ruhe.verbleibendeMinuten(welt.key().asString(), ort.getBlockX(),
                        ort.getBlockZ(), uhr.getAsLong(), w.ruheMinuten(), w.ruheUmkreis());
                if (minuten > 0 && !istFigur.test(wesen)) {
                    ereignis.setCancelled(true);
                    melder.melde(Farmregel.KREISCHER, FarmwesenSatz.KREISCHER,
                            Einsatz.von("minuten", minuten), ort, null);
                }
            }
            // Den Waerter ruft ein Kreischer (Grund natural): fuer ihn gilt nur die Ruhe
            // oben, nie boden - sonst hielte Wolle zum Schleichen ihn ab (Plan 1.4).
            return;
        }
        // Billig zuerst: Grund und Kategorie gegen die Liste, dann die Regel, erst dann
        // der Block unter dem Wesen.
        String kategorie = klein(wesen.getSpawnCategory());
        if (w.bodenGesperrt(grund, kategorie, true) && gilt.test(welt, Farmregel.BODEN)
                && !istFigur.test(wesen)
                && gebaut.test(ort.getBlock().getRelative(BlockFace.DOWN))) {
            ereignis.setCancelled(true);
            melder.melde(Farmregel.BODEN, FarmwesenSatz.BODEN, Einsatz.keine(), ort, null);
        }
    }

    // ------------------------------------------------------------------ Tod

    /**
     * Merkt den Tod eines Waerters (kreischer) und nimmt Spawner-Wesen den Ertrag
     * (spawner-ertrag). Ohne Killer zahlt die Verdienstwache nichts.
     */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void beimTod(org.bukkit.event.entity.EntityDeathEvent ereignis) {
        LivingEntity wesen = ereignis.getEntity();
        if (wesen.getType() == EntityType.WARDEN) {
            World welt = wesen.getWorld();
            if (gilt.test(welt, Farmregel.KREISCHER)) {
                Location ort = wesen.getLocation();
                ruhe.merkeTod(welt.key().asString(), ort.getBlockX(), ort.getBlockZ(),
                        uhr.getAsLong());
            }
            return;
        }
        if (!ausSpawner(wesen)) {
            return;
        }
        World welt = wesen.getWorld();
        if (!gilt.test(welt, Farmregel.SPAWNER_ERTRAG) || istFigur.test(wesen)
                || imFarmgebiet(wesen)) {
            return;
        }
        nimmErtrag(ereignis);
        melder.melde(Farmregel.SPAWNER_ERTRAG, FarmwesenSatz.SPAWNER_KEIN_ERTRAG,
                Einsatz.keine(), wesen.getLocation(), wesen.getKiller());
    }

    /**
     * Ein Wesen aus einem Spawner im Farmgebiet - dort gilt spawner-ertrag nie. Die HERKUNFT
     * entscheidet [R50 C50]: erst die Marke vom Entstehen (Ort des Spawner-Blocks), nur ohne
     * Marke (Wesen von vor dieser Fassung) der Ursprungsort des Wesens - nie der Todesort.
     */
    private boolean imFarmgebiet(LivingEntity wesen) {
        return herkunftImFarmgebiet(wesen, gebiete.get());
    }

    /**
     * Die EINE Frage "kommt dieses Spawner-Wesen aus einem Farmgebiet?" [R50 C50] - fuer
     * dieses Urteil und fuer {@link Farmschutz}: die Marke vom Entstehen, sonst der
     * Ursprungsort, sonst (ohne beides) der Ort des Wesens.
     */
    static boolean herkunftImFarmgebiet(LivingEntity wesen, Farmschutzwerte gebiete) {
        org.bukkit.persistence.PersistentDataContainer marken =
                wesen.getPersistentDataContainer();
        if (marken != null) {
            Byte marke = marken.get(HERKUNFTSMARKE, PersistentDataType.BYTE);
            if (marke != null) {
                return marke == 1;
            }
        }
        Location ort = wesen.getOrigin() != null ? wesen.getOrigin() : wesen.getLocation();
        return gebiete.istServerSpawner(wesen.getWorld().key().asString(),
                ort.getBlockX(), ort.getBlockY(), ort.getBlockZ());
    }

    /**
     * Ob ein Wesen aus einem Spawner stammt [R52 H52]: selbst aus ihm entstanden (Grund
     * SPAWNER) oder mit der Herkunftsmarke - die bekommt jedes Spawner-Wesen beim Entstehen,
     * und sie geht bei jeder Verwandlung mit ({@link #beimVerwandeln}). Sonst entkam ein
     * Spawner-Zombie, im Wasser zum Ertrunkenen geworden (Grund DROWNED), oder ein geteilter
     * Spawner-Magmawuerfel (SLIME_SPLIT) dem spawner-ertrag und gab volle Beute.
     */
    static boolean ausSpawner(LivingEntity wesen) {
        if (wesen.getEntitySpawnReason() == SpawnReason.SPAWNER) {
            return true;
        }
        org.bukkit.persistence.PersistentDataContainer marken =
                wesen.getPersistentDataContainer();
        return marken != null && marken.get(HERKUNFTSMARKE, PersistentDataType.BYTE) != null;
    }

    /**
     * Die Herkunftsmarke geht bei JEDER Verwandlung mit [R52 H52] - Teilung, Ertrinken,
     * Blitz, Zombifizierung: Das neue Wesen stammt aus demselben Spawner. MONITOR und nur
     * was geschah: eine abgebrochene Verwandlung bringt keine neuen Wesen.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimVerwandeln(EntityTransformEvent ereignis) {
        org.bukkit.persistence.PersistentDataContainer marken =
                ereignis.getEntity().getPersistentDataContainer();
        Byte marke = marken == null ? null : marken.get(HERKUNFTSMARKE, PersistentDataType.BYTE);
        if (marke == null) {
            return;
        }
        for (Entity neu : ereignis.getTransformedEntities()) {
            neu.getPersistentDataContainer().set(HERKUNFTSMARKE, PersistentDataType.BYTE,
                    marke);
        }
    }

    /** Schreibt die Herkunftsmarke ans frisch entstandene Wesen [R50 C50]. */
    void markiereHerkunft(Entity wesen, boolean imFarmgebiet) {
        if (wesen == null) {
            return;
        }
        wesen.getPersistentDataContainer().set(HERKUNFTSMARKE, PersistentDataType.BYTE,
                (byte) (imFarmgebiet ? 1 : 0));
    }

    /** Leert die Beute, ausser getragenem Besitz; Erfahrung 0; kein Killer. */
    private static void nimmErtrag(EntityDeathEvent ereignis) {
        LivingEntity wesen = ereignis.getEntity();
        List<ItemStack> besitz = new ArrayList<>();
        EntityEquipment ausruestung = wesen.getEquipment();
        if (ausruestung != null) {
            for (EquipmentSlot platz : EquipmentSlot.values()) {
                ItemStack stueck = ausruestung.getItem(platz);
                if (!stueck.isEmpty() && ausruestung.getDropChance(platz) >= 1.0f) {
                    besitz.add(stueck);
                }
            }
        }
        ereignis.getDrops().removeIf(drop -> besitz.stream().noneMatch(
                stueck -> stueck == drop || (stueck.getType() == drop.getType()
                        && stueck.isSimilar(drop))));
        ereignis.setDroppedExp(0);
        wesen.setKiller(null);
    }

    // ------------------------------------------------------------------ Spawner

    /** Der Vorrat eines natuerlichen Spawners; im Farmgebiet nie. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimSpawnerWesen(SpawnerSpawnEvent ereignis) {
        CreatureSpawner angabe = ereignis.getSpawner();
        if (angabe == null) {
            return;
        }
        Location ort = angabe.getLocation();
        World welt = ort.getWorld();
        Farmentstehwerte w = werte.get();
        boolean serverSpawner = gebiete.get().istServerSpawner(welt.key().asString(),
                ort.getBlockX(), ort.getBlockY(), ort.getBlockZ());
        // [R50 C50] Die Herkunft ans Wesen, ob die Regeln gelten oder nicht: spawner-ertrag
        // kann spaeter eingeschaltet werden, das Wesen lebt dann schon.
        markiereHerkunft(ereignis.getEntity(), serverSpawner);
        if (serverSpawner || !gilt.test(welt, Farmregel.SPAWNER)) {
            return;
        }
        // Der LEBENDE Block und nicht die Angabe des Ereignisses: Nur er nimmt das
        // Schreiben (Zaehler, Reichweite) an.
        if (!(welt.getBlockAt(ort).getState() instanceof CreatureSpawner lebend)) {
            return;
        }
        Schritt schritt = zaehleSpawner(Spawnerzelle.vonBlock(lebend), w, true,
                welt.key().asString());
        if (schritt == Schritt.FREI) {
            return;
        }
        lebend.getChunk().getPersistentDataContainer().set(CHUNKMARKE,
                PersistentDataType.INTEGER, fassung(welt, w));
        if (schritt == Schritt.ERSCHOEPFT) {
            ereignis.setCancelled(true);
        } else {
            melder.melde(Farmregel.SPAWNER, FarmwesenSatz.SPAWNER_LEER, Einsatz.keine(), ort,
                    null);
        }
    }

    /**
     * Zaehlt ein erzeugtes Wesen eines Spawners und legt ihn nach dem letzten still.
     *
     * @param regelGilt ob die Regel spawner in dieser Welt gilt
     * @return der Schritt; {@link Schritt#FREI} auch, wenn nichts zu zaehlen ist (Gebiet,
     *         Regel aus)
     */
    Schritt zaehleSpawner(Spawnerzelle zelle, Farmentstehwerte w, boolean regelGilt,
            String weltschluessel) {
        Location ort = zelle.ort();
        if (!regelGilt || gebiete.get().istServerSpawner(weltschluessel, ort.getBlockX(),
                ort.getBlockY(), ort.getBlockZ())) {
            return Schritt.FREI;
        }
        int bisher = zelle.verbraucht();
        Schritt schritt = w.schritt(bisher);
        if (schritt == Schritt.FREI) {
            zelle.setzeVerbraucht(bisher + 1);
            zelle.speichere();
            return schritt;
        }
        if (schritt == Schritt.LETZTES) {
            zelle.setzeVerbraucht(bisher + 1);
        }
        legeStill(zelle);
        return schritt;
    }

    /** Reichweite 0, der Ursprungswert bleibt im Block. Ein stiller Spawner bleibt, wie er ist. */
    private static void legeStill(Spawnerzelle zelle) {
        if (zelle.ursprung() == null) {
            zelle.setzeUrsprung(zelle.reichweite());
        }
        zelle.setzeReichweite(0);
        zelle.speichere();
    }

    /**
     * Soll dieser still gelegte Spawner still BLEIBEN? Sonst bekommt er seinen Ursprungswert
     * zurueck: die Regel ist aus, der Vorrat gestiegen, oder er liegt jetzt in einem
     * Farmgebiet.
     *
     * @return ob er still bleibt
     */
    boolean haeltStill(Spawnerzelle zelle, Farmentstehwerte w, boolean regelGilt,
            String weltschluessel) {
        Integer ursprung = zelle.ursprung();
        if (ursprung == null) {
            return false;
        }
        Location ort = zelle.ort();
        boolean still = regelGilt
                && !gebiete.get().istServerSpawner(weltschluessel, ort.getBlockX(),
                        ort.getBlockY(), ort.getBlockZ())
                && w.erschoepft(zelle.verbraucht());
        if (!still) {
            zelle.setzeReichweite(ursprung);
            zelle.loescheUrsprung();
            zelle.speichere();
        }
        return still;
    }

    /** Der Fingerabdruck, mit dem ein Chunk seine stillen Spawner merkt. */
    int fassung(World welt, Farmentstehwerte w) {
        return w.fingerabdruck(gebiete.get()) * 31 + (gilt.test(welt, Farmregel.SPAWNER) ? 1 : 0);
    }

    /** Beim Laden eines Chunks mit stillen Spawnern: stimmt der Fingerabdruck noch? */
    @EventHandler(priority = EventPriority.NORMAL)
    public void beimLaden(ChunkLoadEvent ereignis) {
        if (!ereignis.isNewChunk()) {
            sieheNach(ereignis.getChunk());
        }
    }

    /**
     * Geht einen Chunk durch - aber nur, wenn er stille Spawner merkt UND sich die Werte
     * seit dem Stilllegen geaendert haben. Kein Durchsuchen bei jedem Laden.
     */
    void sieheNach(Chunk chunk) {
        Integer gemerkt = chunk.getPersistentDataContainer().get(CHUNKMARKE,
                PersistentDataType.INTEGER);
        if (gemerkt == null) {
            return;
        }
        World welt = chunk.getWorld();
        Farmentstehwerte w = werte.get();
        int jetzt = fassung(welt, w);
        if (gemerkt == jetzt) {
            return;
        }
        boolean regel = gilt.test(welt, Farmregel.SPAWNER);
        boolean nochStill = false;
        for (BlockState zustand : chunk.getTileEntities()) {
            if (zustand instanceof CreatureSpawner spawner) {
                nochStill |= haeltStill(Spawnerzelle.vonBlock(spawner), w, regel,
                        welt.key().asString());
            }
        }
        if (nochStill) {
            chunk.getPersistentDataContainer().set(CHUNKMARKE, PersistentDataType.INTEGER,
                    jetzt);
        } else {
            chunk.getPersistentDataContainer().remove(CHUNKMARKE);
        }
    }

    /**
     * Nach {@code /freimarken neuladen}: auch die schon geladenen Chunks sehen nach - der
     * Fingerabdruck ist in ihnen eine Zeile, die Suche nur dort, wo er nicht mehr stimmt.
     *
     * @return wie viele Chunks durchgesehen wurden
     */
    int sieheGeladeneNach() {
        int anzahl = 0;
        for (World welt : welten.get()) {
            for (Chunk chunk : welt.getLoadedChunks()) {
                sieheNach(chunk);
                anzahl++;
            }
        }
        return anzahl;
    }

    // ------------------------------------------------------------------ Schur, Piglin

    /** Ein Spender schert nicht. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimScheren(BlockShearEntityEvent ereignis) {
        Entity tier = ereignis.getEntity();
        if (gilt.test(tier.getWorld(), Farmregel.SCHUR) && !istFigur.test(tier)) {
            ereignis.setCancelled(true);
            melder.melde(Farmregel.SCHUR, FarmwesenSatz.SCHUR, Einsatz.keine(),
                    tier.getLocation(), null);
        }
    }

    /** Ein Piglin nimmt Gold nur aus Spielerhand: Ein Werfer setzt keinen Werfer. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimAufheben(EntityPickupItemEvent ereignis) {
        if (ereignis.getEntity().getType() != EntityType.PIGLIN) {
            return;
        }
        Item gegenstand = ereignis.getItem();
        if (gegenstand.getItemStack().getType() != Material.GOLD_INGOT
                || gegenstand.getThrower() != null) {
            return;
        }
        LivingEntity piglin = ereignis.getEntity();
        if (gilt.test(piglin.getWorld(), Farmregel.PIGLIN_HAND) && !istFigur.test(piglin)) {
            ereignis.setCancelled(true);
            melder.melde(Farmregel.PIGLIN_HAND, FarmwesenSatz.PIGLIN_HAND, Einsatz.keine(),
                    piglin.getLocation(), null);
        }
    }

    /**
     * Werfer-Gold verschmilzt nicht mit Gold aus Spielerhand (piglin-hand): Der Zielstapel
     * behaelt seinen Werfer, und ein Werfer speiste sonst einen einmal geworfenen
     * Spielerstapel ohne Ende. Nur wenn genau EIN Stapel keinen Werfer hat; ohne Meldung -
     * das Verschmelzen wird laufend neu versucht.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimVerschmelzen(ItemMergeEvent ereignis) {
        Item quelle = ereignis.getEntity();
        Item ziel = ereignis.getTarget();
        if (quelle.getItemStack().getType() != Material.GOLD_INGOT
                || ziel.getItemStack().getType() != Material.GOLD_INGOT
                || (quelle.getThrower() == null) == (ziel.getThrower() == null)) {
            return;
        }
        if (gilt.test(ziel.getWorld(), Farmregel.PIGLIN_HAND)) {
            ereignis.setCancelled(true);
        }
    }

    // ------------------------------------------------------------------ Eier

    /** Der Grund in entstehen.gruende, der auch das Ei aus dem Werfer schaltet. */
    static final String GRUND_WERFER_EI = "dispense_egg";

    /**
     * Ein Ei aus dem Werfer schluepft nicht (Huehner-Kocher, Regel entstehen): Das Kueken
     * kommt mit dem Grund egg wie aus Spielerhand, darum entscheidet der Schuetze. Geschaltet
     * ueber {@code dispense_egg} unter entstehen.gruende; ein Ei aus Spielerhand schluepft.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void beimSchluepfen(ThrownEggHatchEvent ereignis) {
        EntityType typ = ereignis.getHatchingType();
        Egg ei = ereignis.getEgg();
        if (!ereignis.isHatching() || typ == null || ei.getShooter() instanceof Player) {
            return;
        }
        String art = typ.getKey().getKey();
        if (werte.get().grundGesperrt(GRUND_WERFER_EI, art)
                && gilt.test(ei.getWorld(), Farmregel.ENTSTEHEN)) {
            ereignis.setHatching(false);
            melder.melde(Farmregel.ENTSTEHEN, FarmwesenSatz.ENTSTEHEN,
                    Einsatz.von("art", art.replace('_', ' ')), ei.getLocation(), null);
        }
    }
}
