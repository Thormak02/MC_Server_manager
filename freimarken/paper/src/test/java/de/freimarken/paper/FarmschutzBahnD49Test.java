package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Dorfwerte;
import de.freimarken.kern.Farmentstehwerte;
import de.freimarken.kern.Farmentstehwerte.Schritt;
import de.freimarken.kern.Farmregel;
import de.freimarken.kern.Farmschutzwerte;
import de.freimarken.kern.Farmschutzwerte.Farmgebiet;
import com.destroystokyo.paper.event.entity.ThrownEggHatchEvent;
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
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import net.kyori.adventure.key.Key;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Cow;
import org.bukkit.entity.Egg;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.entity.WanderingTrader;
import org.bukkit.entity.ZombieVillager;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.block.BlockShearEntityEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.event.entity.EntityBreedEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemMergeEvent;
import org.bukkit.event.entity.VillagerCareerChangeEvent;
import org.bukkit.event.entity.VillagerReplenishTradeEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Merchant;
import org.bukkit.inventory.MerchantInventory;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.projectiles.BlockProjectileSource;
import org.bukkit.projectiles.ProjectileSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Bahn D der Runde 49 [13.12.2026]: Farmwesenwache und Dorfwache, ohne Server.
 *
 * <p>Jede Probe laeuft mit der Regel AN und mit der Regel AUS - ohne den zweiten Lauf waere
 * sie gruen, auch wenn der Zweig die Regel gar nicht fragte. Die Fassade ist hier eine Tafel
 * ({@code an}): die Wachen fragen eine Naht und nie selbst.
 */
class FarmschutzBahnD49Test {

    private static final String HOCHWALD = "freimarken:hochwald";

    private final Set<Farmregel> an = EnumSet.noneOf(Farmregel.class);
    private final List<String> meldungen = new ArrayList<>();
    private final Set<UUID> figuren = new java.util.HashSet<>();
    private final Set<String> gebaut = new java.util.HashSet<>();
    private final long[] zeit = {0L};
    private final int[] bodenFragen = {0};
    private Farmentstehwerte werte = Farmentstehwerte.VORGABE;
    /** Die Farmgebiete: EIN Datentyp, EIN Leser (K49) - hier die Werte des Farmschutzes. */
    private Farmschutzwerte gebiete = Farmschutzwerte.AUS;
    private World welt;

    @BeforeEach
    void vorbereiten() {
        an.clear();
        meldungen.clear();
        figuren.clear();
        gebaut.clear();
        zeit[0] = 0L;
        bodenFragen[0] = 0;
        werte = Farmentstehwerte.VORGABE;
        gebiete = Farmschutzwerte.AUS;
        welt = welt(HOCHWALD);
    }

    // ------------------------------------------------------------------ Attrappen

    @SuppressWarnings("unchecked")
    static <T> T attrappe(Class<T> typ, Map<String, Function<Object[], Object>> antworten) {
        return (T) Proxy.newProxyInstance(typ.getClassLoader(), new Class<?>[] {typ},
                (p, m, a) -> {
                    Function<Object[], Object> f = antworten.get(m.getName());
                    if (f != null) {
                        return f.apply(a == null ? new Object[0] : a);
                    }
                    switch (m.getName()) {
                        case "hashCode":
                            return System.identityHashCode(p);
                        case "equals":
                            return p == a[0];
                        case "toString":
                            return typ.getSimpleName();
                        default:
                            break;
                    }
                    Class<?> r = m.getReturnType();
                    if (r == boolean.class) {
                        return false;
                    }
                    if (r == int.class) {
                        return 0;
                    }
                    if (r == long.class) {
                        return 0L;
                    }
                    if (r == float.class) {
                        return 0f;
                    }
                    if (r == double.class) {
                        return 0d;
                    }
                    return null;
                });
    }

    private World welt(String schluessel) {
        Block[] block = new Block[1];
        block[0] = attrappe(Block.class, Map.of(
                "getRelative", a -> block[0],
                "getType", a -> Material.STONE));
        Map<String, Function<Object[], Object>> m = new HashMap<>();
        m.put("key", a -> Key.key(schluessel));
        m.put("getBlockAt", a -> block[0]);
        m.put("getName", a -> schluessel);
        return attrappe(World.class, m);
    }

    /** Ein Wesen mit Marke zur Unterscheidung; {@code mit} ergaenzt oder ueberschreibt. */
    private <T extends LivingEntity> T wesen(Class<T> typ, EntityType art, int x, int z,
            Map<String, Function<Object[], Object>> mit) {
        UUID id = UUID.randomUUID();
        Map<String, Function<Object[], Object>> m = new HashMap<>();
        m.put("getType", a -> art);
        m.put("getUniqueId", a -> id);
        m.put("getLocation", a -> new Location(welt, x + 0.5, 65, z + 0.5));
        m.put("getWorld", a -> welt);
        m.put("getSpawnCategory", a -> org.bukkit.entity.SpawnCategory.MONSTER);
        m.putAll(mit);
        return attrappe(typ, m);
    }

    private LivingEntity zombie(int x, int z) {
        return wesen(LivingEntity.class, EntityType.ZOMBIE, x, z, Map.of());
    }

    private Farmwesenwache wache() {
        return new Farmwesenwache(() -> werte, () -> gebiete, (w, r) -> an.contains(r),
                (regel, satz, einsatz, ort, taeter) -> meldungen.add(regel.schluessel() + ":"
                        + satz.pfad()),
                e -> figuren.contains(e.getUniqueId()), block -> {
                    bodenFragen[0]++;
                    return !gebaut.isEmpty();
                }, () -> List.of(welt), () -> zeit[0]);
    }

    private CreatureSpawnEvent spawn(LivingEntity wesen, SpawnReason grund) {
        return new CreatureSpawnEvent(wesen, grund);
    }

    // ------------------------------------------------------------------ entstehen

    @Test
    @DisplayName("D49-20: ein gesperrter Grund haelt den Eisengolem an - nur mit der Regel")
    void entstehenSperrtGrund() {
        LivingEntity golem = wesen(LivingEntity.class, EntityType.IRON_GOLEM, 0, 0, Map.of());
        for (boolean regel : new boolean[] {true, false}) {
            an.clear();
            meldungen.clear();
            if (regel) {
                an.add(Farmregel.ENTSTEHEN);
            }
            CreatureSpawnEvent e = spawn(golem, SpawnReason.VILLAGE_DEFENSE);
            wache().beimEntstehen(e);
            assertEquals(regel, e.isCancelled(), "Regel " + regel);
            assertEquals(regel ? List.of("entstehen:farmwesen.entstehen") : List.of(),
                    meldungen);
        }
    }

    @Test
    @DisplayName("D49-21: custom nie, eine andere Art desselben Grundes nie, eine Figur nie")
    void entstehenAusnahmen() {
        an.add(Farmregel.ENTSTEHEN);
        an.add(Farmregel.BODEN);
        gebaut.add("x");
        LivingEntity golem = wesen(LivingEntity.class, EntityType.IRON_GOLEM, 0, 0, Map.of());
        CreatureSpawnEvent eigen = spawn(golem, SpawnReason.CUSTOM);
        wache().beimEntstehen(eigen);
        assertFalse(eigen.isCancelled(), "was das Plugin setzt, wird nie gesperrt");
        CreatureSpawnEvent anderer = spawn(zombie(0, 0), SpawnReason.VILLAGE_DEFENSE);
        wache().beimEntstehen(anderer);
        assertFalse(anderer.isCancelled(), "village_defense sperrt nur den Eisengolem");
        figuren.add(golem.getUniqueId());
        CreatureSpawnEvent figur = spawn(golem, SpawnReason.VILLAGE_DEFENSE);
        wache().beimEntstehen(figur);
        assertFalse(figur.isCancelled(), "eine benannte Figur wird nie angefasst");
        // [] heisst alle Arten: das Portal sperrt auch ein Schwein.
        LivingEntity schwein = wesen(LivingEntity.class, EntityType.PIG, 0, 0, Map.of());
        CreatureSpawnEvent portal = spawn(schwein, SpawnReason.NETHER_PORTAL);
        wache().beimEntstehen(portal);
        assertTrue(portal.isCancelled());
    }

    // ------------------------------------------------------------------ boden

    @Test
    @DisplayName("D49-22: auf gebautem Boden entsteht kein natuerliches Monster - Marke, Regel, Art")
    void bodenSperrt() {
        gebaut.add("x");
        for (boolean regel : new boolean[] {true, false}) {
            an.clear();
            if (regel) {
                an.add(Farmregel.BODEN);
            }
            CreatureSpawnEvent e = spawn(zombie(0, 0), SpawnReason.NATURAL);
            wache().beimEntstehen(e);
            assertEquals(regel, e.isCancelled(), "Regel " + regel);
        }
        an.add(Farmregel.BODEN);
        // Ein Tier ist kein Monster.
        LivingEntity kuh = wesen(LivingEntity.class, EntityType.COW, 0, 0, Map.of(
                "getSpawnCategory", a -> org.bukkit.entity.SpawnCategory.ANIMAL));
        CreatureSpawnEvent tier = spawn(kuh, SpawnReason.NATURAL);
        wache().beimEntstehen(tier);
        assertFalse(tier.isCancelled());
        // Ein anderer Grund (Spawner) trifft der Boden nicht.
        CreatureSpawnEvent spawner = spawn(zombie(0, 0), SpawnReason.SPAWNER);
        wache().beimEntstehen(spawner);
        assertFalse(spawner.isCancelled());
        // Ohne Marke unter dem Block entsteht es.
        gebaut.clear();
        CreatureSpawnEvent natur = spawn(zombie(0, 0), SpawnReason.NATURAL);
        wache().beimEntstehen(natur);
        assertFalse(natur.isCancelled(), "gewachsener Boden bleibt frei");
    }

    @Test
    @DisplayName("D49-23: der Block unter dem Wesen wird nur gefragt, wenn alles andere passt")
    void bodenFragtBilligZuerst() {
        gebaut.add("x");
        // Regel aus: keine Frage an die Weltdatei.
        wache().beimEntstehen(spawn(zombie(0, 0), SpawnReason.NATURAL));
        assertEquals(0, bodenFragen[0]);
        an.add(Farmregel.BODEN);
        wache().beimEntstehen(spawn(wesen(LivingEntity.class, EntityType.COW, 0, 0, Map.of(
                "getSpawnCategory", a -> org.bukkit.entity.SpawnCategory.ANIMAL)),
                SpawnReason.NATURAL));
        wache().beimEntstehen(spawn(zombie(0, 0), SpawnReason.SPAWNER));
        assertEquals(0, bodenFragen[0], "Tier und anderer Grund fragen den Boden nie");
        wache().beimEntstehen(spawn(zombie(0, 0), SpawnReason.NATURAL));
        assertEquals(1, bodenFragen[0]);
    }

    // ------------------------------------------------------------------ kreischer

    private EntityDeathEvent tod(LivingEntity wesen) {
        return new EntityDeathEvent(wesen, null, new ArrayList<>());
    }

    @Test
    @DisplayName("D49-24: die Ruhe haengt am TOD eines Waerters, nicht am Erscheinen")
    void kreischerRuhtNachTod() {
        an.add(Farmregel.KREISCHER);
        Farmwesenwache wache = wache();
        LivingEntity waerter = wesen(LivingEntity.class, EntityType.WARDEN, 100, 100, Map.of(
                "getEntitySpawnReason", a -> SpawnReason.NATURAL));
        // Ein Waerter erscheint und ist noch nicht gestorben: der naechste darf.
        CreatureSpawnEvent erster = spawn(waerter, SpawnReason.NATURAL);
        wache.beimEntstehen(erster);
        assertFalse(erster.isCancelled());
        // Er stirbt: im Umkreis 128 ruht die Tiefe 30 Minuten.
        wache.beimTod(tod(waerter));
        zeit[0] = 10 * 60_000L;
        LivingEntity naher = wesen(LivingEntity.class, EntityType.WARDEN, 200, 100, Map.of());
        CreatureSpawnEvent zweiter = spawn(naher, SpawnReason.NATURAL);
        wache.beimEntstehen(zweiter);
        assertTrue(zweiter.isCancelled());
        assertEquals(List.of("kreischer:farmwesen.kreischer"), meldungen);
        LivingEntity ferner = wesen(LivingEntity.class, EntityType.WARDEN, 400, 100, Map.of());
        CreatureSpawnEvent dritter = spawn(ferner, SpawnReason.NATURAL);
        wache.beimEntstehen(dritter);
        assertFalse(dritter.isCancelled(), "ausserhalb des Umkreises");
        zeit[0] = 31 * 60_000L;
        CreatureSpawnEvent vierter = spawn(naher, SpawnReason.NATURAL);
        wache.beimEntstehen(vierter);
        assertFalse(vierter.isCancelled(), "nach 30 Minuten erwacht wieder einer");
        // Ein Zombie in der Naehe ist nie betroffen.
        zeit[0] = 11 * 60_000L;
        wache.beimTod(tod(waerter));
        CreatureSpawnEvent zombie = spawn(zombie(110, 100), SpawnReason.NATURAL);
        wache.beimEntstehen(zombie);
        assertFalse(zombie.isCancelled());
    }

    @Test
    @DisplayName("D49-25: ohne die Regel merkt sich keiner einen Tod und keiner ruht")
    void kreischerAus() {
        Farmwesenwache wache = wache();
        LivingEntity waerter = wesen(LivingEntity.class, EntityType.WARDEN, 0, 0, Map.of(
                "getEntitySpawnReason", a -> SpawnReason.NATURAL));
        wache.beimTod(tod(waerter));
        an.add(Farmregel.KREISCHER);
        CreatureSpawnEvent e = spawn(waerter, SpawnReason.NATURAL);
        wache.beimEntstehen(e);
        assertFalse(e.isCancelled(), "der Tod bei ausgeschalteter Regel zaehlt nicht");
        an.clear();
        wache.beimTod(tod(waerter));
        an.add(Farmregel.KREISCHER);
        CreatureSpawnEvent f = spawn(waerter, SpawnReason.NATURAL);
        wache.beimEntstehen(f);
        assertFalse(f.isCancelled());
    }

    // ------------------------------------------------------------------ spawner

    /** Ein Spawner als Tafel. */
    private static final class Tafel implements Spawnerzelle {
        int verbraucht;
        Integer ursprung;
        int reichweite = 16;
        int geschrieben;
        final Location ort;

        Tafel(World welt, int x, int y, int z) {
            ort = new Location(welt, x, y, z);
        }

        @Override
        public int verbraucht() {
            return verbraucht;
        }

        @Override
        public void setzeVerbraucht(int anzahl) {
            verbraucht = anzahl;
        }

        @Override
        public Integer ursprung() {
            return ursprung;
        }

        @Override
        public void setzeUrsprung(int r) {
            ursprung = r;
        }

        @Override
        public void loescheUrsprung() {
            ursprung = null;
        }

        @Override
        public int reichweite() {
            return reichweite;
        }

        @Override
        public void setzeReichweite(int r) {
            assertTrue(r >= 0, "nie negativ: -1 hiesse immer aktiv");
            reichweite = r;
        }

        @Override
        public void speichere() {
            geschrieben++;
        }

        @Override
        public Location ort() {
            return ort;
        }
    }

    @Test
    @DisplayName("D49-26: ein Spawner gibt 64 Wesen, das letzte legt ihn still (Reichweite 0)")
    void spawnerVorrat() {
        Farmwesenwache wache = wache();
        Tafel spawner = new Tafel(welt, 5, 5, 5);
        for (int i = 0; i < 63; i++) {
            assertEquals(Schritt.FREI, wache.zaehleSpawner(spawner, werte, true, HOCHWALD));
        }
        assertEquals(63, spawner.verbraucht);
        assertEquals(16, spawner.reichweite, "bis zum letzten Wesen laeuft er");
        assertNull(spawner.ursprung);
        assertEquals(Schritt.LETZTES, wache.zaehleSpawner(spawner, werte, true, HOCHWALD));
        assertEquals(0, spawner.reichweite);
        assertEquals(16, spawner.ursprung, "der Ursprungswert steht im Block");
        assertEquals(Schritt.ERSCHOEPFT, wache.zaehleSpawner(spawner, werte, true, HOCHWALD));
        assertEquals(0, spawner.reichweite);
        assertEquals(16, spawner.ursprung, "der Ursprungswert bleibt der erste");
        assertEquals(64, spawner.verbraucht, "ein erschoepfter Spawner zaehlt nicht weiter");
    }

    @Test
    @DisplayName("D49-27: mit der Regel aus oder im Farmgebiet zaehlt nichts und stoppt nichts")
    void spawnerRegelUndGebiet() {
        Farmwesenwache wache = wache();
        Tafel aus = new Tafel(welt, 5, 5, 5);
        for (int i = 0; i < 100; i++) {
            assertEquals(Schritt.FREI, wache.zaehleSpawner(aus, werte, false, HOCHWALD));
        }
        assertEquals(0, aus.verbraucht);
        assertEquals(16, aus.reichweite);
        gebiete = Farmschutzwerte.AUS.mitFarmgebieten(List.of(new Farmgebiet("eisen", HOCHWALD,
                0, 0, 0, 10, 10, 10)));
        Tafel server = new Tafel(welt, 5, 5, 5);
        for (int i = 0; i < 100; i++) {
            assertEquals(Schritt.FREI, wache.zaehleSpawner(server, werte, true, HOCHWALD));
        }
        assertEquals(0, server.verbraucht, "ein Server-Spawner erschoepft nie");
        Tafel draussen = new Tafel(welt, 50, 5, 50);
        for (int i = 0; i < 64; i++) {
            wache.zaehleSpawner(draussen, werte, true, HOCHWALD);
        }
        assertEquals(0, draussen.reichweite, "ausserhalb des Gebiets gilt der Vorrat");
    }

    @Test
    @DisplayName("D49-28: Rueckweg - Regel aus, Vorrat gestiegen, Farmgebiet: der Spawner laeuft wieder")
    void spawnerRueckweg() {
        Farmwesenwache wache = wache();
        Tafel s = new Tafel(welt, 5, 5, 5);
        for (int i = 0; i < 64; i++) {
            wache.zaehleSpawner(s, werte, true, HOCHWALD);
        }
        assertEquals(0, s.reichweite);
        // Nichts hat sich geaendert: er bleibt still.
        assertTrue(wache.haeltStill(s, werte, true, HOCHWALD));
        assertEquals(0, s.reichweite);
        // Der Vorrat steigt: er laeuft wieder, die 64 sind schon verbraucht.
        Farmentstehwerte mehr = new Farmentstehwerte(werte.gruende(), werte.bodenGruende(),
                werte.bodenKategorien(), 100, 30, 128);
        assertFalse(wache.haeltStill(s, mehr, true, HOCHWALD));
        assertEquals(16, s.reichweite);
        assertNull(s.ursprung);
        assertEquals(64, s.verbraucht, "der Zaehler bleibt - es sind noch 36 Wesen");
        assertEquals(Schritt.FREI, wache.zaehleSpawner(s, mehr, true, HOCHWALD));
        // Die Regel faellt aus.
        Tafel t = new Tafel(welt, 5, 5, 5);
        for (int i = 0; i < 64; i++) {
            wache.zaehleSpawner(t, werte, true, HOCHWALD);
        }
        assertFalse(wache.haeltStill(t, werte, false, HOCHWALD));
        assertEquals(16, t.reichweite);
        // Ein Farmgebiet entsteht ueber ihm.
        Tafel u = new Tafel(welt, 5, 5, 5);
        for (int i = 0; i < 64; i++) {
            wache.zaehleSpawner(u, werte, true, HOCHWALD);
        }
        gebiete = Farmschutzwerte.AUS.mitFarmgebieten(
                List.of(new Farmgebiet("g", HOCHWALD, 0, 0, 0, 10, 10, 10)));
        assertFalse(wache.haeltStill(u, werte, true, HOCHWALD));
        assertEquals(16, u.reichweite);
        // Ein Spawner, der nie still war, wird nicht angefasst.
        Tafel frei = new Tafel(welt, 5, 5, 5);
        assertFalse(wache.haeltStill(frei, werte, true, HOCHWALD));
        assertEquals(0, frei.geschrieben);
    }

    // ------------------------------------------------------------------ spawner-ertrag

    @Test
    @DisplayName("D49-29: spawner-ertrag - nichts faellt, Besitz bleibt, kein Killer; im Farmgebiet nie")
    void spawnerErtrag() {
        ItemStack beute = new Wesenprobe.Probestapel(Material.ROTTEN_FLESH);
        ItemStack besitz = new Wesenprobe.Probestapel(Material.DIAMOND_SWORD);
        Player killer = attrappe(Player.class, Map.of());
        Player[] merker = {killer};
        EntityEquipment ausruestung = attrappe(EntityEquipment.class, Map.of(
                "getItem", a -> a[0] == EquipmentSlot.HAND ? besitz : new Wesenprobe.Probestapel(Material.AIR),
                "getDropChance", a -> 2.0f));
        LivingEntity wesen = wesen(LivingEntity.class, EntityType.ZOMBIE, 5, 5, Map.of(
                "getEntitySpawnReason", a -> SpawnReason.SPAWNER,
                "getEquipment", a -> ausruestung,
                "getKiller", a -> merker[0],
                "setKiller", a -> {
                    merker[0] = (Player) a[0];
                    return null;
                },
                "getOrigin", a -> new Location(welt, 5, 65, 5)));
        for (boolean regel : new boolean[] {true, false}) {
            an.clear();
            meldungen.clear();
            merker[0] = killer;
            if (regel) {
                an.add(Farmregel.SPAWNER_ERTRAG);
            }
            EntityDeathEvent e = new EntityDeathEvent(wesen, null,
                    new ArrayList<>(List.of(beute, besitz)), 7);
            wache().beimTod(e);
            if (regel) {
                assertEquals(List.of(besitz), e.getDrops(), "getragener Besitz bleibt");
                assertEquals(0, e.getDroppedExp());
                assertNull(merker[0], "ohne Killer zahlt die Verdienstwache nichts");
                assertEquals(List.of("spawner-ertrag:farmwesen.spawner-kein-ertrag"),
                        meldungen);
            } else {
                assertEquals(2, e.getDrops().size());
                assertEquals(7, e.getDroppedExp());
                assertEquals(killer, merker[0]);
            }
        }
        // Im Farmgebiet gibt der Spawner Ertrag nach der Ertragsregel.
        an.add(Farmregel.SPAWNER_ERTRAG);
        gebiete = Farmschutzwerte.AUS.mitFarmgebieten(
                List.of(new Farmgebiet("g", HOCHWALD, 0, 0, 0, 10, 100, 10)));
        merker[0] = killer;
        EntityDeathEvent imGebiet = new EntityDeathEvent(wesen, null,
                new ArrayList<>(List.of(beute)), 7);
        wache().beimTod(imGebiet);
        assertEquals(1, imGebiet.getDrops().size());
        assertEquals(killer, merker[0]);
        // Ein Zombie aus der Natur ist nie betroffen.
        LivingEntity natuerlich = wesen(LivingEntity.class, EntityType.ZOMBIE, 5, 5, Map.of(
                "getEntitySpawnReason", a -> SpawnReason.NATURAL));
        EntityDeathEvent natur = new EntityDeathEvent(natuerlich, null,
                new ArrayList<>(List.of(beute)), 7);
        wache().beimTod(natur);
        assertEquals(1, natur.getDrops().size());
    }

    // ------------------------------------------------------------------ schur, piglin

    @Test
    @DisplayName("D49-30: ein Spender schert nicht - nur mit der Regel")
    void schur() {
        Entity schaf = wesen(LivingEntity.class, EntityType.SHEEP, 0, 0, Map.of());
        Block block = attrappe(Block.class, Map.of("getWorld", a -> welt));
        for (boolean regel : new boolean[] {true, false}) {
            an.clear();
            if (regel) {
                an.add(Farmregel.SCHUR);
            }
            BlockShearEntityEvent e = new BlockShearEntityEvent(block, schaf,
                    new Wesenprobe.Probestapel(Material.SHEARS), new ArrayList<>());
            wache().beimScheren(e);
            assertEquals(regel, e.isCancelled());
        }
    }

    @Test
    @DisplayName("D49-31: ein Piglin nimmt Gold nur aus Spielerhand - nur mit der Regel")
    void piglinHand() {
        LivingEntity piglin = wesen(LivingEntity.class, EntityType.PIGLIN, 0, 0, Map.of());
        UUID werfer = UUID.randomUUID();
        for (boolean regel : new boolean[] {true, false}) {
            an.clear();
            if (regel) {
                an.add(Farmregel.PIGLIN_HAND);
            }
            Item vomWerfer = attrappe(Item.class, Map.of(
                    "getItemStack", a -> new Wesenprobe.Probestapel(Material.GOLD_INGOT),
                    "getThrower", a -> null));
            EntityPickupItemEvent ohne = new EntityPickupItemEvent(piglin, vomWerfer, 0);
            wache().beimAufheben(ohne);
            assertEquals(regel, ohne.isCancelled(), "ein Werfer setzt keinen Werfer");
            Item vonHand = attrappe(Item.class, Map.of(
                    "getItemStack", a -> new Wesenprobe.Probestapel(Material.GOLD_INGOT),
                    "getThrower", a -> werfer));
            EntityPickupItemEvent mit = new EntityPickupItemEvent(piglin, vonHand, 0);
            wache().beimAufheben(mit);
            assertFalse(mit.isCancelled(), "ein Spieler warf es");
        }
        an.add(Farmregel.PIGLIN_HAND);
        Item stein = attrappe(Item.class, Map.of(
                "getItemStack", a -> new Wesenprobe.Probestapel(Material.COBBLESTONE),
                "getThrower", a -> null));
        EntityPickupItemEvent anderes = new EntityPickupItemEvent(piglin, stein, 0);
        wache().beimAufheben(anderes);
        assertFalse(anderes.isCancelled(), "nur Gold");
        LivingEntity zombie = zombie(0, 0);
        Item gold = attrappe(Item.class, Map.of(
                "getItemStack", a -> new Wesenprobe.Probestapel(Material.GOLD_INGOT),
                "getThrower", a -> null));
        EntityPickupItemEvent anderer = new EntityPickupItemEvent(zombie, gold, 0);
        wache().beimAufheben(anderer);
        assertFalse(anderer.isCancelled(), "nur Piglins");
    }

    // ------------------------------------------------------------------ Behebung D49

    /**
     * Ruft jede Methode mit {@code @EventHandler}, die dieses Ereignis nimmt - so wie Bukkit
     * beim Anmelden. Fehlt der Empfaenger oder seine Marke, geschieht nichts, und die Probe
     * ist rot statt unuebersetzbar.
     */
    private static void feuere(Object wache, Event ereignis) throws Exception {
        for (Method m : wache.getClass().getDeclaredMethods()) {
            if (m.isAnnotationPresent(EventHandler.class) && m.getParameterCount() == 1
                    && m.getParameterTypes()[0].isAssignableFrom(ereignis.getClass())) {
                m.setAccessible(true);
                m.invoke(wache, ereignis);
            }
        }
    }

    private Item stapel(Material stoff, UUID werfer) {
        return attrappe(Item.class, Map.of(
                "getItemStack", a -> new Wesenprobe.Probestapel(stoff),
                "getThrower", a -> werfer,
                "getWorld", a -> welt,
                "getLocation", a -> new Location(welt, 0.5, 65, 0.5)));
    }

    @Test
    @DisplayName("D49-57: Werfer-Gold verschmilzt nicht mit Gold aus Spielerhand - beide Richtungen, nur mit der Regel")
    void piglinHandVerschmelzen() throws Exception {
        UUID spieler = UUID.randomUUID();
        for (boolean regel : new boolean[] {true, false}) {
            an.clear();
            if (regel) {
                an.add(Farmregel.PIGLIN_HAND);
            }
            ItemMergeEvent hinein = new ItemMergeEvent(stapel(Material.GOLD_INGOT, null),
                    stapel(Material.GOLD_INGOT, spieler));
            feuere(wache(), hinein);
            assertEquals(regel, hinein.isCancelled(),
                    "Werfer-Gold in den Spielerstapel, Regel " + regel);
            ItemMergeEvent heraus = new ItemMergeEvent(stapel(Material.GOLD_INGOT, spieler),
                    stapel(Material.GOLD_INGOT, null));
            feuere(wache(), heraus);
            assertEquals(regel, heraus.isCancelled(),
                    "Spielergold in den Werferstapel, Regel " + regel);
        }
        an.add(Farmregel.PIGLIN_HAND);
        ItemMergeEvent gleich = new ItemMergeEvent(stapel(Material.GOLD_INGOT, spieler),
                stapel(Material.GOLD_INGOT, spieler));
        feuere(wache(), gleich);
        assertFalse(gleich.isCancelled(), "Gold desselben Spielers verschmilzt");
        ItemMergeEvent werfer = new ItemMergeEvent(stapel(Material.GOLD_INGOT, null),
                stapel(Material.GOLD_INGOT, null));
        feuere(wache(), werfer);
        assertFalse(werfer.isCancelled(), "Werfer-Gold unter sich verschmilzt");
        ItemMergeEvent stein = new ItemMergeEvent(stapel(Material.COBBLESTONE, null),
                stapel(Material.COBBLESTONE, spieler));
        feuere(wache(), stein);
        assertFalse(stein.isCancelled(), "nur Gold");
        assertEquals(List.of(), meldungen, "ein Verschmelzen meldet nichts");
    }

    private Egg ei(ProjectileSource schuetze) {
        return attrappe(Egg.class, Map.of(
                "getShooter", a -> schuetze,
                "getWorld", a -> welt,
                "getLocation", a -> new Location(welt, 0.5, 65, 0.5)));
    }

    private static ThrownEggHatchEvent schluepft(Egg ei) {
        return new ThrownEggHatchEvent(ei, true, (byte) 1, EntityType.CHICKEN);
    }

    @Test
    @DisplayName("D49-58: ein Ei aus dem Werfer schluepft nicht (dispense_egg), eines aus Spielerhand schon")
    void eiAusDemWerfer() throws Exception {
        BlockProjectileSource werfer = attrappe(BlockProjectileSource.class, Map.of());
        Player spieler = attrappe(Player.class, Map.of());
        for (boolean regel : new boolean[] {true, false}) {
            an.clear();
            meldungen.clear();
            if (regel) {
                an.add(Farmregel.ENTSTEHEN);
            }
            ThrownEggHatchEvent ausWerfer = schluepft(ei(werfer));
            feuere(wache(), ausWerfer);
            assertEquals(!regel, ausWerfer.isHatching(), "Ei aus dem Werfer, Regel " + regel);
            assertEquals(regel ? List.of("entstehen:farmwesen.entstehen") : List.of(),
                    meldungen);
            ThrownEggHatchEvent ohneSchuetze = schluepft(ei(null));
            feuere(wache(), ohneSchuetze);
            assertEquals(!regel, ohneSchuetze.isHatching(), "ohne Schuetze, Regel " + regel);
            ThrownEggHatchEvent vonHand = schluepft(ei(spieler));
            feuere(wache(), vonHand);
            assertTrue(vonHand.isHatching(), "ein Spieler warf es, Regel " + regel);
        }
        an.add(Farmregel.ENTSTEHEN);
        meldungen.clear();
        // Ein Ei, das ohnehin nicht schluepft, meldet nichts.
        ThrownEggHatchEvent leer = new ThrownEggHatchEvent(ei(werfer), false, (byte) 0,
                EntityType.CHICKEN);
        feuere(wache(), leer);
        assertFalse(leer.isHatching());
        assertEquals(List.of(), meldungen);
        // dispense_egg aus der Datei genommen: das Ei aus dem Werfer schluepft wieder.
        Map<String, Set<String>> ohne = new HashMap<>(werte.gruende());
        ohne.remove("dispense_egg");
        werte = new Farmentstehwerte(ohne, werte.bodenGruende(), werte.bodenKategorien(),
                64, 30, 128);
        ThrownEggHatchEvent frei = schluepft(ei(werfer));
        feuere(wache(), frei);
        assertTrue(frei.isHatching(), "ohne dispense_egg in gruende");
    }

    @Test
    @DisplayName("D49-59: der Boden trifft den Waerter nicht - fuer ihn gilt nur die Kreischer-Ruhe")
    void bodenNichtFuerWaerter() {
        gebaut.add("x");
        for (boolean kreischer : new boolean[] {true, false}) {
            an.clear();
            an.add(Farmregel.BODEN);
            if (kreischer) {
                an.add(Farmregel.KREISCHER);
            }
            bodenFragen[0] = 0;
            LivingEntity waerter = wesen(LivingEntity.class, EntityType.WARDEN, 0, 0, Map.of());
            CreatureSpawnEvent e = spawn(waerter, SpawnReason.NATURAL);
            wache().beimEntstehen(e);
            assertFalse(e.isCancelled(),
                    "gesetzte Bloecke am Kreischer halten keinen Waerter ab, kreischer "
                            + kreischer);
            assertEquals(0, bodenFragen[0], "fuer den Waerter wird der Boden nie gefragt");
        }
        CreatureSpawnEvent zombie = spawn(zombie(0, 0), SpawnReason.NATURAL);
        wache().beimEntstehen(zombie);
        assertTrue(zombie.isCancelled(), "ein Zombie am selben Ort bleibt gesperrt");
    }

    // ================================================================== Dorf

    private Dorfwache dorf() {
        return new Dorfwache(() -> Dorfwerte.VORGABE, (w, r) -> an.contains(r),
                (regel, satz, einsatz, ort, taeter) -> meldungen.add(regel.schluessel() + ":"
                        + satz.pfad()),
                e -> figuren.contains(e.getUniqueId()));
    }

    /** Ein einfacher Datenbehaelter im Speicher. */
    private static PersistentDataContainer behaelter() {
        Map<NamespacedKey, Object> inhalt = new HashMap<>();
        return attrappe(PersistentDataContainer.class, Map.of(
                "has", a -> inhalt.containsKey(a[0]),
                "set", a -> {
                    inhalt.put((NamespacedKey) a[0], a[2]);
                    return null;
                },
                "remove", a -> {
                    inhalt.remove(a[0]);
                    return null;
                }));
    }

    private final List<MerchantRecipe> angebote = new ArrayList<>();
    private PersistentDataContainer dorfDaten = behaelter();

    private void angebote(int anzahl, float faktor) {
        angebote.clear();
        for (int i = 0; i < anzahl; i++) {
            angebote.add(new MerchantRecipe(new Wesenprobe.Probestapel(Material.EMERALD), 0, 12, true, 1,
                    faktor));
        }
        dorfDaten = behaelter();
    }

    private Villager dorfbewohner(Map<String, Function<Object[], Object>> mit) {
        Map<String, Function<Object[], Object>> m = new HashMap<>();
        m.put("getRecipeCount", a -> angebote.size());
        m.put("getRecipe", a -> angebote.get((Integer) a[0]));
        m.put("getPersistentDataContainer", a -> dorfDaten);
        m.putAll(mit);
        return wesen(Villager.class, EntityType.VILLAGER, 3, 3, m);
    }

    @Test
    @DisplayName("D49-40: zucht - kein Dorfbewohner-Kind; eine Kuh und eine Figur bleiben")
    void zucht() {
        Villager kind = dorfbewohner(Map.of());
        for (boolean regel : new boolean[] {true, false}) {
            an.clear();
            meldungen.clear();
            if (regel) {
                an.add(Farmregel.ZUCHT);
            }
            EntityBreedEvent e = new EntityBreedEvent(kind, kind, kind, null, null, 0);
            dorf().beimZuechten(e);
            assertEquals(regel, e.isCancelled());
            assertEquals(regel ? List.of("zucht:dorfschutz.zucht") : List.of(), meldungen);
        }
        an.add(Farmregel.ZUCHT);
        Cow kalb = wesen(Cow.class, EntityType.COW, 0, 0, Map.of());
        EntityBreedEvent kuh = new EntityBreedEvent(kalb, kalb, kalb, null, null, 0);
        dorf().beimZuechten(kuh);
        assertFalse(kuh.isCancelled(), "Kuhzucht zahlt weiter");
        figuren.add(kind.getUniqueId());
        EntityBreedEvent figur = new EntityBreedEvent(kind, kind, kind, null, null, 0);
        dorf().beimZuechten(figur);
        assertFalse(figur.isCancelled());
        // Der Rueckfall: das Kind selbst.
        figuren.clear();
        CreatureSpawnEvent geboren = new CreatureSpawnEvent(kind, SpawnReason.BREEDING);
        dorf().beimGeboren(geboren);
        assertTrue(geboren.isCancelled());
        CreatureSpawnEvent kalbGeboren = new CreatureSpawnEvent(kalb, SpawnReason.BREEDING);
        dorf().beimGeboren(kalbGeboren);
        assertFalse(kalbGeboren.isCancelled());
    }

    private Player spieler(UUID id, boolean held) {
        return attrappe(Player.class, Map.of(
                "getUniqueId", a -> id,
                "getActivePotionEffects", a -> List.of(),
                "isOp", a -> held));
    }

    /** Eine Dorfwache, in der der Spieler "Held des Dorfes" ist, wenn er isOp meldet. */
    private Dorfwache dorfMitHeld() {
        Dorfwache wache = dorf();
        wache.heldFrage = Player::isOp;
        return wache;
    }

    private static com.destroystokyo.paper.entity.villager.Reputation ruf(String art,
            int wert) {
        Map<com.destroystokyo.paper.entity.villager.ReputationType, Integer> m =
                new HashMap<>();
        m.put(com.destroystokyo.paper.entity.villager.ReputationType.valueOf(
                art.toUpperCase(java.util.Locale.ROOT)), wert);
        return new com.destroystokyo.paper.entity.villager.Reputation(m);
    }

    @Test
    @DisplayName("D49-41: rabatt - kein Nachlass, aber der Aufschlag bei schlechtem Ruf bleibt")
    void rabattAufschlagBleibt() {
        UUID id = UUID.randomUUID();
        angebote(3, 0.05f);
        // Schlechter Ruf (major_negative 2 = -10): Vanilla verlangt 1 mehr je Angebot.
        Villager schlecht = dorfbewohner(Map.of("getReputation",
                a -> ruf("major_negative", 2)));
        an.add(Farmregel.RABATT);
        dorf().tragAufschlagEin(schlecht, spieler(id, false));
        for (MerchantRecipe r : angebote) {
            assertTrue(r.shouldIgnoreDiscounts());
            assertEquals(1, r.getSpecialPrice(), "der Aufschlag bleibt");
        }
        assertEquals(List.of(), meldungen, "kein Nachlass entgangen - kein Satz");
        // Guter Ruf (major_positive 4 = +20): Vanilla gaebe 1 Nachlass - hier 0, und ein Satz.
        angebote(3, 0.05f);
        Villager gut = dorfbewohner(Map.of("getReputation", a -> ruf("major_positive", 4)));
        dorf().tragAufschlagEin(gut, spieler(id, false));
        for (MerchantRecipe r : angebote) {
            assertTrue(r.shouldIgnoreDiscounts());
            assertEquals(0, r.getSpecialPrice(), "nie ein Nachlass");
        }
        assertEquals(List.of("rabatt:dorfschutz.rabatt"), meldungen);
        // Held des Dorfes ohne Ruf: ebenfalls der Satz.
        meldungen.clear();
        angebote(1, 0.05f);
        dorfMitHeld().tragAufschlagEin(dorfbewohner(Map.of("getReputation", a -> null)),
                spieler(id, true));
        assertEquals(List.of("rabatt:dorfschutz.rabatt"), meldungen);
        assertEquals(0, angebote.get(0).getSpecialPrice());
    }

    private InventoryOpenEvent oeffnen(Merchant haendler, Player spieler) {
        MerchantInventory inventar = attrappe(MerchantInventory.class,
                Map.of("getMerchant", a -> haendler));
        InventoryView sicht = attrappe(InventoryView.class, Map.of(
                "getTopInventory", a -> inventar,
                "getPlayer", a -> spieler));
        return new InventoryOpenEvent(sicht);
    }

    @Test
    @DisplayName("D49-42: beim Oeffnen - handel sperrt, rabatt traegt den Aufschlag ein, Figur nie")
    void oeffnen() {
        UUID id = UUID.randomUUID();
        angebote(2, 0.05f);
        Villager dorf = dorfbewohner(Map.of("getReputation", a -> ruf("major_negative", 2)));
        // Alles aus: nichts geschieht.
        InventoryOpenEvent aus = oeffnen(dorf, spieler(id, false));
        dorf().beimOeffnen(aus);
        assertFalse(aus.isCancelled());
        assertEquals(0, angebote.get(0).getSpecialPrice());
        assertFalse(angebote.get(0).shouldIgnoreDiscounts());
        // rabatt an.
        an.add(Farmregel.RABATT);
        InventoryOpenEvent rabatt = oeffnen(dorf, spieler(id, false));
        dorf().beimOeffnen(rabatt);
        assertFalse(rabatt.isCancelled());
        assertEquals(1, angebote.get(1).getSpecialPrice());
        // handel an: das Fenster bleibt zu.
        an.add(Farmregel.HANDEL);
        InventoryOpenEvent handel = oeffnen(dorf, spieler(id, false));
        dorf().beimOeffnen(handel);
        assertTrue(handel.isCancelled());
        // Eine Figur nie.
        figuren.add(dorf.getUniqueId());
        InventoryOpenEvent figur = oeffnen(dorf, spieler(id, false));
        dorf().beimOeffnen(figur);
        assertFalse(figur.isCancelled());
    }

    @Test
    @DisplayName("D49-43: der Wanderhaendler bleibt Vanilla - ausser wanderhaendler ist gesetzt")
    void wanderhaendler() {
        WanderingTrader haendler = wesen(WanderingTrader.class, EntityType.WANDERING_TRADER,
                0, 0, Map.of());
        an.add(Farmregel.HANDEL);
        an.add(Farmregel.RABATT);
        InventoryOpenEvent frei = oeffnen(haendler, spieler(UUID.randomUUID(), false));
        dorf().beimOeffnen(frei);
        assertFalse(frei.isCancelled(), "handel gilt nur fuer Dorfbewohner");
        an.add(Farmregel.WANDERHAENDLER);
        InventoryOpenEvent zu = oeffnen(haendler, spieler(UUID.randomUUID(), false));
        dorf().beimOeffnen(zu);
        assertTrue(zu.isCancelled());
    }

    @Test
    @DisplayName("D49-44: der Schalter wird beim Anklicken gesetzt und bei Regel aus zurueckgenommen")
    void rabattSchalterUmkehrbar() {
        angebote(3, 0.05f);
        Villager dorf = dorfbewohner(Map.of());
        Dorfwache wache = dorf();
        wache.stelleRabattEin(dorf);
        assertFalse(angebote.get(0).shouldIgnoreDiscounts(), "Regel aus: Vanilla");
        an.add(Farmregel.RABATT);
        wache.stelleRabattEin(dorf);
        angebote.forEach(r -> assertTrue(r.shouldIgnoreDiscounts()));
        assertTrue(dorfDaten.has(Dorfwache.RABATT_MARKE, PersistentDataType.BYTE));
        assertEquals("farmschutz", Dorfwache.RABATT_MARKE.getNamespace(),
                "nie im Raum freimarken: sonst zaehlte er als Plugin-Wesen");
        an.clear();
        wache.stelleRabattEin(dorf);
        angebote.forEach(r -> assertFalse(r.shouldIgnoreDiscounts(), "der Rabatt kehrt zurueck"));
        assertFalse(dorfDaten.has(Dorfwache.RABATT_MARKE, PersistentDataType.BYTE));
        // Ein Dorfbewohner, den das Plugin nie anfasste, wird bei Regel aus nicht angefasst.
        angebote.get(0).setIgnoreDiscounts(true);
        wache.stelleRabattEin(dorf);
        assertTrue(angebote.get(0).shouldIgnoreDiscounts());
    }

    @Test
    @DisplayName("D49-45: nachschub - ein verbrauchtes Angebot bleibt verbraucht")
    void nachschub() {
        angebote(1, 0.05f);
        Villager dorf = dorfbewohner(Map.of());
        for (boolean regel : new boolean[] {true, false}) {
            an.clear();
            if (regel) {
                an.add(Farmregel.NACHSCHUB);
            }
            VillagerReplenishTradeEvent e = new VillagerReplenishTradeEvent(dorf,
                    angebote.get(0));
            dorf().beimNachfuellen(e);
            assertEquals(regel, e.isCancelled());
        }
        an.add(Farmregel.NACHSCHUB);
        WanderingTrader haendler = wesen(WanderingTrader.class, EntityType.WANDERING_TRADER,
                0, 0, Map.of());
        VillagerReplenishTradeEvent e = new VillagerReplenishTradeEvent(haendler,
                angebote.get(0));
        dorf().beimNachfuellen(e);
        assertFalse(e.isCancelled(), "der Wanderhaendler fuellt Vanilla nach");
    }

    @Test
    @DisplayName("D49-46: neuwurf - der Beruf bleibt, die Erfahrung macht ihn fest; EMPLOYED bleibt")
    void neuwurf() {
        int[] erfahrung = {0};
        Villager dorf = dorfbewohner(Map.of(
                "getVillagerExperience", a -> erfahrung[0],
                "setVillagerExperience", a -> {
                    erfahrung[0] = (Integer) a[0];
                    return null;
                }));
        an.add(Farmregel.NEUWURF);
        VillagerCareerChangeEvent verlust = new VillagerCareerChangeEvent(dorf, null,
                VillagerCareerChangeEvent.ChangeReason.LOSING_JOB);
        dorf().beimBerufswechsel(verlust);
        assertTrue(verlust.isCancelled());
        assertEquals(1, erfahrung[0]);
        VillagerCareerChangeEvent neuer = new VillagerCareerChangeEvent(dorf, null,
                VillagerCareerChangeEvent.ChangeReason.EMPLOYED);
        dorf().beimBerufswechsel(neuer);
        assertFalse(neuer.isCancelled(), "ein Arbeitsloser bekommt weiter einen Beruf");
        an.clear();
        erfahrung[0] = 0;
        VillagerCareerChangeEvent aus = new VillagerCareerChangeEvent(dorf, null,
                VillagerCareerChangeEvent.ChangeReason.LOSING_JOB);
        dorf().beimBerufswechsel(aus);
        assertFalse(aus.isCancelled());
        assertEquals(0, erfahrung[0]);
    }

    @Test
    @DisplayName("D49-47: heilen - der Goldapfel bleibt in der Hand; andere Dinge gehen")
    void heilen() {
        ZombieVillager zombie = wesen(ZombieVillager.class, EntityType.ZOMBIE_VILLAGER, 0, 0,
                Map.of());
        for (boolean regel : new boolean[] {true, false}) {
            an.clear();
            if (regel) {
                an.add(Farmregel.HEILEN);
            }
            PlayerInteractEntityEvent apfel = new PlayerInteractEntityEvent(
                    mitHand(Material.GOLDEN_APPLE), zombie, EquipmentSlot.HAND);
            dorf().beimAnklicken(apfel);
            assertEquals(regel, apfel.isCancelled());
            PlayerInteractEntityEvent brot = new PlayerInteractEntityEvent(
                    mitHand(Material.BREAD), zombie, EquipmentSlot.HAND);
            dorf().beimAnklicken(brot);
            assertFalse(brot.isCancelled());
        }
    }

    private Player mitHand(Material art) {
        PlayerInventory inventar = attrappe(PlayerInventory.class, Map.of(
                "getItem", a -> new Wesenprobe.Probestapel(art)));
        return attrappe(Player.class, Map.of("getInventory", a -> inventar,
                "getUniqueId", a -> UUID.randomUUID()));
    }

    @Test
    @DisplayName("D49-48: handels-xp - die Frage der Dorfwache und der Riegel der Werkstattwache")
    void handelsXp() {
        Villager dorf = dorfbewohner(Map.of());
        MerchantRecipe angebot = new MerchantRecipe(new Wesenprobe.Probestapel(Material.EMERALD), 5);
        Player spieler = spieler(UUID.randomUUID(), false);
        for (boolean regel : new boolean[] {true, false}) {
            an.clear();
            meldungen.clear();
            if (regel) {
                an.add(Farmregel.HANDELS_XP);
            }
            PlayerPurchaseEvent e = new PlayerPurchaseEvent(spieler, dorf, angebot, true, true);
            assertEquals(regel, dorf().sperrtHandelsXp(e));
            assertEquals(regel ? List.of("handels-xp:dorfschutz.handels-xp") : List.of(),
                    meldungen);
        }
        an.add(Farmregel.HANDELS_XP);
        WanderingTrader haendler = wesen(WanderingTrader.class, EntityType.WANDERING_TRADER,
                0, 0, Map.of());
        assertFalse(dorf().sperrtHandelsXp(new PlayerPurchaseEvent(spieler, haendler, angebot,
                true, true)), "der Wanderhaendler gibt Vanilla-Erfahrung");
        figuren.add(dorf.getUniqueId());
        assertFalse(dorf().sperrtHandelsXp(new PlayerPurchaseEvent(spieler, dorf, angebot,
                true, true)));
    }

    // ================================================================== Leser und Datei

    private static YamlConfiguration ausgeliefert() throws Exception {
        try (var ein = FarmschutzBahnD49Test.class.getClassLoader()
                .getResourceAsStream("config.yml")) {
            assertNotNull(ein, "config.yml liegt nicht in der Jar");
            return YamlConfiguration.loadConfiguration(
                    new InputStreamReader(ein, StandardCharsets.UTF_8));
        }
    }

    private static String schluessel(String name) {
        return "freimarken:" + name;
    }

    @Test
    @DisplayName("D49-50: die ausgelieferte Datei liest sich ohne Klage zur Vorgabe")
    void ausgelieferteDatei() throws Exception {
        YamlConfiguration datei = ausgeliefert();
        Farmentstehliste.Ergebnis e = Farmentstehliste.ausKonfiguration(datei);
        assertEquals(List.of(), e.klagen());
        assertEquals(Farmentstehwerte.VORGABE, e.werte());
        Dorfliste.Ergebnis d = Dorfliste.ausKonfiguration(datei);
        assertEquals(List.of(), d.klagen());
        assertEquals(Dorfwerte.VORGABE, d.werte());
        assertEquals(List.of("rabatt"), datei.getStringList("farmschutz.regeln").stream()
                .filter(n -> Farmregel.vonName(n, "x", null).bereich()
                        == Farmregel.Bereich.DORF).toList(),
                "ab Werk gilt vom Dorf nur rabatt");
        assertTrue(datei.getConfigurationSection("farmschutz.farmgebiete").getKeys(false)
                .isEmpty(), "ab Werk keine Farmgebiete");
    }

    @Test
    @DisplayName("D49-51: der Leser klagt mit Pfad und nimmt die Vorgabe")
    void leserKlagt() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("farmschutz.entstehen.gruende.keingrund", List.of("iron_golem"));
        y.set("farmschutz.entstehen.gruende.custom", List.of());
        y.set("farmschutz.entstehen.gruende.breeding", List.of("shulker", "keinetier"));
        y.set("farmschutz.entstehen.boden-kategorien", List.of("monster", "quatsch"));
        y.set("farmschutz.spawner.vorrat", 0);
        y.set("farmschutz.waerter.ruhe-minuten", "viel");
        Farmentstehliste.Ergebnis e = Farmentstehliste.ausKonfiguration(y);
        String alles = String.join("\n", e.klagen());
        assertTrue(alles.contains("keingrund"), alles);
        assertTrue(alles.contains("custom"), alles);
        assertTrue(alles.contains("keinetier"), alles);
        assertTrue(alles.contains("quatsch"), alles);
        assertTrue(alles.contains("farmschutz.spawner.vorrat"), alles);
        assertTrue(alles.contains("farmschutz.waerter.ruhe-minuten"), alles);
        assertEquals(64, e.werte().vorrat());
        assertEquals(30, e.werte().ruheMinuten());
        assertTrue(e.werte().grundGesperrt("breeding", "shulker"));
        assertFalse(e.werte().grundGesperrt("custom", "zombie"));
        assertEquals(Set.of("monster"), e.werte().bodenKategorien());
    }

    @Test
    @DisplayName("D49-52: Farmgebiete aus der Datei (der EINE Leser) - Welt, Ecken, Klagen, Ueberschneidung")
    void farmgebieteLesen() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("farmschutz.farmgebiete.eisen.welt", "hochwald");
        y.set("farmschutz.farmgebiete.eisen.von", List.of(100, 60, 100));
        y.set("farmschutz.farmgebiete.eisen.bis", List.of(140, 90, 140));
        y.set("farmschutz.farmgebiete.nirgends.welt", "mond");
        y.set("farmschutz.farmgebiete.nirgends.von", List.of(0, 0, 0));
        y.set("farmschutz.farmgebiete.nirgends.bis", List.of(1, 1, 1));
        y.set("farmschutz.farmgebiete.kaputt.welt", "kornmark");
        y.set("farmschutz.farmgebiete.kaputt.von", List.of(0, 0));
        y.set("farmschutz.farmgebiete.kaputt.bis", List.of(1, 1, 1));
        y.set("farmschutz.farmgebiete.doppelt.welt", "hochwald");
        y.set("farmschutz.farmgebiete.doppelt.von", List.of(120, 70, 120));
        y.set("farmschutz.farmgebiete.doppelt.bis", List.of(150, 80, 150));
        y.createSection("welten.hochwald");
        y.createSection("welten.kornmark");
        de.freimarken.kern.Farmschutzleser.Ergebnis e = Farmschutz.lies(y,
                FarmschutzBahnD49Test::schluessel);
        assertEquals(2, e.werte().farmgebiete().size());
        assertTrue(e.werte().istServerSpawner(HOCHWALD, 120, 70, 120));
        assertFalse(e.werte().istServerSpawner("freimarken:kornmark", 0, 0, 0));
        String alles = String.join("\n", e.klagen());
        assertTrue(alles.contains("mond"), alles);
        assertTrue(alles.contains("farmgebiete.kaputt"), alles);
        assertTrue(alles.contains("schneiden sich"), alles);
        // Ein Abschnitt, der keiner ist, gibt eine Klage und keine Gebiete.
        YamlConfiguration falsch = new YamlConfiguration();
        falsch.set("farmschutz.farmgebiete", "viele");
        falsch.createSection("welten.hochwald");
        de.freimarken.kern.Farmschutzleser.Ergebnis f = Farmschutz.lies(falsch,
                FarmschutzBahnD49Test::schluessel);
        assertTrue(f.werte().farmgebiete().isEmpty());
        assertFalse(f.klagen().isEmpty());
    }

    @Test
    @DisplayName("D49-53: die Dorfwerte - Gewichte, Klage bei Tippfehler")
    void dorfLeser() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("farmschutz.dorf.ruf-gewichte.major_negative", -7);
        y.set("farmschutz.dorf.ruf-gewichte.irgendwas", 3);
        y.set("farmschutz.dorf.ruf-gewichte.trading", "viel");
        y.set("farmschutz.dorf.neuwurf-erfahrung", 0);
        Dorfliste.Ergebnis d = Dorfliste.ausKonfiguration(y);
        assertEquals(-7, d.werte().rufGewichte().get("major_negative"));
        assertEquals(1, d.werte().rufGewichte().get("trading"));
        assertEquals(1, d.werte().neuwurfErfahrung());
        String alles = String.join("\n", d.klagen());
        assertTrue(alles.contains("irgendwas") && alles.contains("trading")
                && alles.contains("neuwurf-erfahrung"), alles);
        assertFalse(Dorfliste.neuladezeilen(Dorfwerte.VORGABE, d.werte()).isEmpty());
    }

    @Test
    @DisplayName("D49-54: die Wesenart des Befehls - bekannt, ohne Namensraum, nur Lebendes")
    void wesenart() {
        assertEquals(EntityType.ZOMBIE, Farmspawnerzweig.wesenart("zombie"));
        assertEquals(EntityType.ZOMBIE, Farmspawnerzweig.wesenart(" Minecraft:ZOMBIE "));
        assertNull(Farmspawnerzweig.wesenart("keinwesen"));
        assertNull(Farmspawnerzweig.wesenart("arrow"), "ein Pfeil lebt nicht");
        assertNull(Farmspawnerzweig.wesenart("player"));
        assertNull(Farmspawnerzweig.wesenart(null));
        assertNull(Farmspawnerzweig.wesenart("../x"));
    }

    @Test
    @DisplayName("D49-55: Naehte - Anmeldung, Beenden, Haken und Befehl stehen im Plugin")
    void naehte() throws Exception {
        String plugin = Files.readString(Path.of("src/main/java/de/freimarken/paper/"
                + "FreimarkenPlugin.java"));
        assertTrue(plugin.contains("        richteFarmwesenEin();\n"));
        assertTrue(plugin.contains("Werkstattwache.handelsXpSperre = dorfwache::sperrtHandelsXp;"));
        assertTrue(plugin.contains("Chunkgrenzwache.vollMelder = farmschutz::melde;"));
        assertTrue(plugin.contains("Werkstattwache.handelsXpSperre = null;"));
        assertTrue(plugin.contains("Chunkgrenzwache.vollMelder = null;"));
        assertTrue(plugin.contains(".spawnerEinhaengen(new Farmspawnerzweig("));
        assertTrue(plugin.contains("geaendert.addAll(uebernimmFarmwesen(datei, false));"));
        String grenze = Files.readString(Path.of("src/main/java/de/freimarken/paper/"
                + "Chunkgrenzwache.java"));
        assertTrue(grenze.contains("FarmwesenSatz.CHUNK_VOLL"),
                "die Wesengrenze meldet ihren Abbruch ueber den Farmschutz");
        // Die Wachen fragen die Fassade und nicht eine eigene Weltliste.
        assertTrue(plugin.replaceAll("\\s+", " ").contains(
                "farmschutz::gilt, farmschutz::melde, Ortsfiguren::istFigur"));
    }

    @Test
    @DisplayName("D49-56: die Wachen fragen nie Strukturgriff.vomPlugin (jede freimarken-Marke wuerde ausnehmen)")
    void keinVomPlugin() throws Exception {
        for (String name : List.of("Farmwesenwache", "Dorfwache")) {
            String text = Files.readString(Path.of("src/main/java/de/freimarken/paper/" + name
                    + ".java"));
            assertFalse(text.replaceAll("(?s)/\\*.*?\\*/", "").contains("vomPlugin"), name);
        }
    }

    // ------------------------------------------------------------------ [R50 C50] Herkunft

    private static org.bukkit.persistence.PersistentDataContainer pdcC50(
            Map<NamespacedKey, Object> werte) {
        return (org.bukkit.persistence.PersistentDataContainer) Proxy.newProxyInstance(
                FarmschutzBahnD49Test.class.getClassLoader(),
                new Class<?>[] {org.bukkit.persistence.PersistentDataContainer.class},
                (eigen, m, a) -> switch (m.getName()) {
                    case "get" -> werte.get(a[0]);
                    case "set" -> {
                        werte.put((NamespacedKey) a[0], a[2]);
                        yield null;
                    }
                    default -> throw new UnsupportedOperationException(m.getName());
                });
    }

    /** Ein Spawner-Zombie, gestorben bei (x, z), mit gesetzter Herkunftsmarke. */
    private LivingEntity spawnerZombieC50(int x, int z, Byte marke, Location herkunft) {
        Map<NamespacedKey, Object> pdc = new HashMap<>();
        if (marke != null) {
            pdc.put(Farmwesenwache.HERKUNFTSMARKE, marke);
        }
        return wesen(LivingEntity.class, EntityType.ZOMBIE, x, z, Map.of(
                "getEntitySpawnReason", a -> SpawnReason.SPAWNER,
                "getPersistentDataContainer", a -> pdcC50(pdc),
                "getOrigin", a -> herkunft));
    }

    private int beuteNachTodC50(LivingEntity wesen) {
        EntityDeathEvent e = new EntityDeathEvent(wesen, null, new ArrayList<>(List.of(
                new Wesenprobe.Probestapel(Material.ROTTEN_FLESH))), 7);
        wache().beimTod(e);
        return e.getDrops().size();
    }

    @Test
    @DisplayName("50c-3: spawner-ertrag - die HERKUNFT (Marke vom Entstehen) entscheidet,"
            + " nicht der Todesort und nicht der Ursprungsort")
    void spawnerErtragHerkunftC50() {
        an.add(Farmregel.SPAWNER_ERTRAG);
        gebiete = Farmschutzwerte.AUS.mitFarmgebieten(
                List.of(new Farmgebiet("g", HOCHWALD, 0, 0, 0, 10, 100, 10)));
        // Aus dem Farmgebiets-Spawner, gestorben weit draussen, Ursprung am Rand draussen:
        // Marke 1 - Ertrag wie in der Ertragsregel (die Beute bleibt).
        assertEquals(1, beuteNachTodC50(spawnerZombieC50(500, 500, (byte) 1,
                new Location(welt, 12, 65, 12))));
        // Aus einem Spawner AUSSERHALB, gestorben im Gebiet, Ursprung am Rand im Gebiet:
        // Marke 0 - kein Ertrag.
        assertEquals(0, beuteNachTodC50(spawnerZombieC50(5, 5, (byte) 0,
                new Location(welt, 5, 65, 5))));
        // Ohne Marke (Wesen von vorher): der Ursprungsort gilt, nie der Todesort.
        assertEquals(1, beuteNachTodC50(spawnerZombieC50(500, 500, null,
                new Location(welt, 5, 65, 5))));
        assertEquals(0, beuteNachTodC50(spawnerZombieC50(5, 5, null,
                new Location(welt, 500, 65, 500))));
    }

    @Test
    @DisplayName("50c-4: die Marke wird beim Entstehen geschrieben - und der Spawnerlauf ruft"
            + " sie, auch wenn die Regeln nicht gelten")
    void herkunftsmarkeWirdGeschriebenC50() throws Exception {
        Map<NamespacedKey, Object> pdc = new HashMap<>();
        Entity wesen = wesen(LivingEntity.class, EntityType.ZOMBIE, 0, 0, Map.of(
                "getPersistentDataContainer", a -> pdcC50(pdc)));
        wache().markiereHerkunft(wesen, true);
        assertEquals((byte) 1, pdc.get(Farmwesenwache.HERKUNFTSMARKE));
        wache().markiereHerkunft(wesen, false);
        assertEquals((byte) 0, pdc.get(Farmwesenwache.HERKUNFTSMARKE));
        String quelle = Quellen.text(java.nio.file.Path.of(
                "src/main/java/de/freimarken/paper/Farmwesenwache.java"));
        int a = quelle.indexOf("public void beimSpawnerWesen(");
        int b = quelle.indexOf("markiereHerkunft(ereignis.getEntity(), serverSpawner)", a);
        int c = quelle.indexOf("!gilt.test(welt, Farmregel.SPAWNER)", a);
        assertTrue(a > 0 && b > a && c > b,
                "die Marke steht VOR dem Regel-Riegel des Spawnerlaufs");
    }

    // ------------------------------------------------------------------ [R52 H52] Verwandlung

    /** Ein Wesen mit eigener Markenablage und Entstehungsgrund [R52 H52]. */
    private LivingEntity mitMarkeH52(EntityType art, int x, int z, SpawnReason grund,
                                     Map<NamespacedKey, Object> pdc) {
        return wesen(LivingEntity.class, art, x, z, Map.of(
                "getEntitySpawnReason", a -> grund,
                "getPersistentDataContainer", a -> pdcC50(pdc),
                "getOrigin", a -> new Location(welt, x + 0.5, 65, z + 0.5)));
    }

    @Test
    @DisplayName("52h-1: die Herkunftsmarke geht bei jeder Verwandlung mit - der ertrunkene"
            + " Spawner-Zombie und die Sprosse eines Spawner-Magmawuerfels geben keinen Ertrag")
    void verwandlungTraegtHerkunftH52() {
        an.add(Farmregel.SPAWNER_ERTRAG);
        gebiete = Farmschutzwerte.AUS.mitFarmgebieten(
                List.of(new Farmgebiet("g", HOCHWALD, 0, 0, 0, 10, 100, 10)));
        for (byte marke : new byte[] {0, 1}) {
            Map<NamespacedKey, Object> zombiePdc = new HashMap<>();
            zombiePdc.put(Farmwesenwache.HERKUNFTSMARKE, marke);
            LivingEntity zombie = mitMarkeH52(EntityType.ZOMBIE, 500, 500, SpawnReason.SPAWNER,
                    zombiePdc);
            Map<NamespacedKey, Object> ertrunkenPdc = new HashMap<>();
            LivingEntity ertrunken = mitMarkeH52(EntityType.DROWNED, 500, 500,
                    SpawnReason.DROWNED, ertrunkenPdc);
            wache().beimVerwandeln(new org.bukkit.event.entity.EntityTransformEvent(zombie,
                    List.of(ertrunken),
                    org.bukkit.event.entity.EntityTransformEvent.TransformReason.DROWNED));
            assertEquals(marke, ertrunkenPdc.get(Farmwesenwache.HERKUNFTSMARKE));
            assertTrue(Farmwesenwache.ausSpawner(ertrunken));
            // Marke 0 (fremder Spawner): kein Ertrag; Marke 1 (Farmgebiets-Spawner): Ertrag.
            assertEquals(marke == 1 ? 1 : 0, beuteNachTodC50(ertrunken), "Marke " + marke);
        }
        // Teilung: jeder Spross bekommt die Marke des Elters.
        Map<NamespacedKey, Object> elterPdc = new HashMap<>();
        elterPdc.put(Farmwesenwache.HERKUNFTSMARKE, (byte) 0);
        LivingEntity elter = mitMarkeH52(EntityType.MAGMA_CUBE, 500, 500, SpawnReason.SPAWNER,
                elterPdc);
        List<Map<NamespacedKey, Object>> sprossPdc = new ArrayList<>();
        List<Entity> sprosse = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Map<NamespacedKey, Object> p = new HashMap<>();
            sprossPdc.add(p);
            sprosse.add(mitMarkeH52(EntityType.MAGMA_CUBE, 500, 500, SpawnReason.SLIME_SPLIT,
                    p));
        }
        wache().beimVerwandeln(new org.bukkit.event.entity.EntityTransformEvent(elter, sprosse,
                org.bukkit.event.entity.EntityTransformEvent.TransformReason.SPLIT));
        for (Map<NamespacedKey, Object> p : sprossPdc) {
            assertEquals((byte) 0, p.get(Farmwesenwache.HERKUNFTSMARKE));
        }
        assertEquals(0, beuteNachTodC50((LivingEntity) sprosse.get(0)));
        // Ohne Marke (kein Spawner-Wesen): nichts geschrieben, volle Beute wie bisher.
        Map<NamespacedKey, Object> wildPdc = new HashMap<>();
        LivingEntity wild = mitMarkeH52(EntityType.ZOMBIE, 500, 500, SpawnReason.NATURAL,
                wildPdc);
        Map<NamespacedKey, Object> wildNeuPdc = new HashMap<>();
        LivingEntity wildNeu = mitMarkeH52(EntityType.DROWNED, 500, 500, SpawnReason.DROWNED,
                wildNeuPdc);
        wache().beimVerwandeln(new org.bukkit.event.entity.EntityTransformEvent(wild,
                List.of(wildNeu),
                org.bukkit.event.entity.EntityTransformEvent.TransformReason.DROWNED));
        assertTrue(wildNeuPdc.isEmpty());
        assertFalse(Farmwesenwache.ausSpawner(wildNeu));
        assertEquals(1, beuteNachTodC50(wildNeu));
    }

    @Test
    @DisplayName("52h-2: Farmschutz und Farmwesenwache fragen dieselbe Spawnerfrage, der"
            + " Verwandlungshoerer ist ein MONITOR")
    void eineSpawnerfrageH52() throws Exception {
        String schutz = Quellen.text(java.nio.file.Path.of(
                "src/main/java/de/freimarken/paper/Farmschutz.java"));
        assertTrue(schutz.contains("spawnerGilt && Farmwesenwache.ausSpawner(wesen)"));
        assertFalse(schutz.contains("SpawnReason.SPAWNER"));
        String wache = Quellen.text(java.nio.file.Path.of(
                "src/main/java/de/freimarken/paper/Farmwesenwache.java"));
        assertEquals(1, Quellen.zaehle(wache, "SpawnReason.SPAWNER"), "nur in ausSpawner");
        assertTrue(wache.contains("if (!ausSpawner(wesen)) {"));
        assertTrue(wache.contains("@EventHandler(priority = EventPriority.MONITOR,"
                + " ignoreCancelled = true)\n    public void beimVerwandeln("));
    }
}
