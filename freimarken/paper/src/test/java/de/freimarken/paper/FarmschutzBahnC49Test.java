package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Farmregel;
import de.freimarken.kern.Farmschutzwerte;
import de.freimarken.kern.Farmurteil;
import java.io.InputStreamReader;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.Tameable;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Farmschutz-Kern [13.12.2026, R49 Bahn C] - Fassade, Urteil am Tod, Lohn, Blockbuch.
 *
 * <p>Die Wesen sind eigene Stellvertreter: Sie beantworten Leben, Ausruestung, Ort und
 * Marken (lesen UND setzen) - mehr als {@link Wesenprobe}, die nur liest.
 */
class FarmschutzBahnC49Test {

    private static final String HOCHWALD = "freimarken:hochwald";

    private final AtomicLong takt = new AtomicLong(1000L);
    private final AtomicLong uhr = new AtomicLong(5_000_000L);
    private final List<String> rauch = new ArrayList<>();
    private Farmschutz schutz;
    private World welt;

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    @BeforeEach
    void vorher() {
        rauch.clear();
        welt = welt(HOCHWALD);
        schutz = new Farmschutz();
        schutz.setzeWerte(Farmschutzwerte.VORGABE);
        schutz.gibTakt(takt::get);
        schutz.gibUhr(uhr::get);
        schutz.gibVollesLeben(w -> 20.0);
    }

    // ------------------------------------------------------------------ Stellvertreter

    private World welt(String schluessel) {
        NamespacedKey name = NamespacedKey.fromString(schluessel);
        return (World) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {World.class}, (eigen, m, a) -> switch (m.getName()) {
                    case "key", "getKey" -> name;
                    case "spawnParticle" -> {
                        rauch.add(String.valueOf(a[0]));
                        yield null;
                    }
                    case "getNearbyPlayers" -> List.of();
                    case "hashCode" -> name.hashCode();
                    case "equals" -> eigen == a[0];
                    case "toString" -> "Welt " + schluessel;
                    default -> throw new UnsupportedOperationException("Welt." + m.getName());
                });
    }

    private static PersistentDataContainer marken(Map<NamespacedKey, Object> werte) {
        return (PersistentDataContainer) Proxy.newProxyInstance(
                FarmschutzBahnC49Test.class.getClassLoader(),
                new Class<?>[] {PersistentDataContainer.class}, (eigen, m, a) ->
                        switch (m.getName()) {
                            case "has" -> werte.containsKey(a[0]);
                            case "getKeys" -> java.util.Set.copyOf(werte.keySet());
                            case "get" -> werte.get(a[0]);
                            case "set" -> {
                                werte.put((NamespacedKey) a[0], a[2]);
                                yield null;
                            }
                            case "remove" -> {
                                werte.remove(a[0]);
                                yield null;
                            }
                            default -> throw new UnsupportedOperationException(
                                    "Marken." + m.getName());
                        });
    }

    /** Ein Wesen mit allem, was Zaehlen und Urteil lesen. */
    private final class Wesen {
        final UUID kennung = UUID.randomUUID();
        final Map<NamespacedKey, Object> pdc = new HashMap<>();
        EntityType art = EntityType.ZOMBIE;
        Player toeter;
        double leben = 20.0;
        CreatureSpawnEvent.SpawnReason grund = CreatureSpawnEvent.SpawnReason.NATURAL;
        Location herkunft;
        Map<EquipmentSlot, ItemStack> ausruestung = new HashMap<>();
        Map<EquipmentSlot, Float> chance = new HashMap<>();
        boolean zahm;
        Player besitzer;
        Set<String> marken = Set.of();
        /** Der Ort - beweglich [Behebung 2]: Wasser traegt Sprosse weg. */
        double x = 10.5;
        double z = 10.5;
        private LivingEntity gebaut;

        /** Dasselbe Wesen ueber Teilung und Tod - einmal gebaut. */
        LivingEntity ding() {
            if (gebaut == null) {
                gebaut = bau();
            }
            return gebaut;
        }

        LivingEntity bau() {
            EntityEquipment ausr = (EntityEquipment) Proxy.newProxyInstance(
                    getClass().getClassLoader(), new Class<?>[] {EntityEquipment.class},
                    (eigen, m, a) -> switch (m.getName()) {
                        case "getDropChance" -> chance.getOrDefault(a[0], 0.085f);
                        case "getItem" -> ausruestung.get(a[0]);
                        default -> throw new UnsupportedOperationException(
                                "Ausruestung." + m.getName());
                    });
            Class<?>[] arten = zahm || besitzer != null
                    ? new Class<?>[] {LivingEntity.class, Tameable.class}
                    : art == EntityType.SLIME
                    ? new Class<?>[] {org.bukkit.entity.Slime.class}
                    : art == EntityType.MAGMA_CUBE
                    ? new Class<?>[] {org.bukkit.entity.MagmaCube.class}
                    : new Class<?>[] {LivingEntity.class};
            return (LivingEntity) Proxy.newProxyInstance(getClass().getClassLoader(), arten,
                    (eigen, m, a) -> switch (m.getName()) {
                        case "getType" -> art;
                        case "getKiller" -> toeter;
                        case "getUniqueId" -> kennung;
                        case "getHealth" -> leben;
                        case "getPersistentDataContainer" -> marken(pdc);
                        case "getLocation" -> new Location(welt, x, 64.0, z);
                        case "getWorld" -> welt;
                        case "getScoreboardTags" -> marken;
                        case "getEquipment" -> ausr;
                        case "getEntitySpawnReason" -> grund;
                        case "getOrigin" -> herkunft;
                        case "isTamed" -> zahm;
                        case "getOwner" -> besitzer;
                        case "customName" -> null;
                        case "isLeashed" -> false;
                        case "hashCode" -> kennung.hashCode();
                        case "equals" -> eigen == a[0];
                        case "toString" -> "Wesen " + art;
                        default -> throw new UnsupportedOperationException(
                                "Wesen." + m.getName());
                    });
        }
    }

    private static Entity geschoss(Class<? extends Entity> art, Object schuetze) {
        return (Entity) Proxy.newProxyInstance(FarmschutzBahnC49Test.class.getClassLoader(),
                new Class<?>[] {art}, (eigen, m, a) -> switch (m.getName()) {
                    case "getShooter", "getSource" -> schuetze;
                    case "getPersistentDataContainer" -> marken(new HashMap<>());
                    case "hashCode" -> 7;
                    case "equals" -> eigen == a[0];
                    case "toString" -> "Geschoss " + art.getSimpleName();
                    default -> throw new UnsupportedOperationException(m.getName());
                });
    }

    private static List<ItemStack> drops(ItemStack... stuecke) {
        return new ArrayList<>(List.of(stuecke));
    }

    private static List<String> namen(List<ItemStack> drops) {
        List<String> n = new ArrayList<>();
        for (ItemStack s : drops) {
            n.add(s.getType().name().toLowerCase() + " x" + s.getAmount());
        }
        return n;
    }

    private Player cara() {
        return new Spielerprobe("Cara", Spielerprobe.kennungAus(1)).spieler();
    }

    // ------------------------------------------------------------------ Proben

    @Test
    @DisplayName("C49-1: Fallturm mit einem Schlag - leer, Erfahrung 0, Besitz bleibt, kein Lohn")
    void fallturmLeertBesitzBleibt() {
        Player spieler = cara();
        Wesen w = new Wesen();
        w.toeter = spieler;
        w.ausruestung.put(EquipmentSlot.HAND, new Wesenprobe.Probestapel(Material.IRON_SWORD));
        w.chance.put(EquipmentSlot.HAND, 2.0f);
        w.ausruestung.put(EquipmentSlot.SADDLE, new Wesenprobe.Probestapel(Material.SADDLE));
        w.ausruestung.put(EquipmentSlot.HEAD,
                new Wesenprobe.Probestapel(Material.IRON_HELMET));
        LivingEntity wesen = w.bau();
        // 19 Fallschaden vorher (ohne Spieler) - danach EIN Schlag auf 1 Leben.
        w.leben = 20.0;
        schutz.zaehle(wesen, null, EntityDamageEvent.DamageCause.FALL, 19.0);
        w.leben = 1.0;
        schutz.zaehle(wesen, spieler, EntityDamageEvent.DamageCause.ENTITY_ATTACK, 7.0);
        EntityDeathEvent tod = new EntityDeathEvent(wesen, null, drops(
                new Wesenprobe.Probestapel(Material.ROTTEN_FLESH, 2),
                new Wesenprobe.Probestapel(Material.IRON_SWORD),
                new Wesenprobe.Probestapel(Material.SADDLE),
                new Wesenprobe.Probestapel(Material.IRON_HELMET)), 5);
        assertEquals(Farmurteil.Grund.ANTEIL, schutz.richte(tod));
        // Der Helm hatte die gewoehnliche Chance (gewuerfelt) - Ertrag, weg.
        assertEquals(List.of("iron_sword x1", "saddle x1"), namen(tod.getDrops()));
        assertEquals(0, tod.getDroppedExp());
        assertFalse(schutz.erlaubt(wesen));
        assertTrue(Farmschutz.ohneErtrag(wesen));
        assertFalse(Verdienstwache.zahltWesen(de.freimarken.kern.Verdienstwerte.VORGABE,
                wesen), "kein Lohn, keine Saubere und Reiche Beute");
        assertEquals(0, schutz.gezaehlt(), "der Eintrag ist mit dem Tod weg");
    }

    @Test
    @DisplayName("C49-2: Schwert von vollem Leben - Ertrag wie in Vanilla, Lohn zahlt")
    void schwertGibtErtrag() {
        Player spieler = cara();
        Wesen w = new Wesen();
        w.toeter = spieler;
        LivingEntity wesen = w.bau();
        schutz.zaehle(wesen, spieler, EntityDamageEvent.DamageCause.ENTITY_ATTACK, 7.0);
        w.leben = 13.0;
        // Feueraspekt: Brand 20 Ticks spaeter zaehlt fuer den Spieler.
        takt.addAndGet(20L);
        schutz.zaehle(wesen, null, EntityDamageEvent.DamageCause.FIRE_TICK, 1.0);
        w.leben = 12.0;
        schutz.zaehle(wesen, geschoss(Projectile.class, spieler),
                EntityDamageEvent.DamageCause.PROJECTILE, 30.0);
        EntityDeathEvent tod = new EntityDeathEvent(wesen, null, drops(
                new Wesenprobe.Probestapel(Material.ROTTEN_FLESH, 2)), 5);
        assertEquals(Farmurteil.Grund.ERLAUBT, schutz.richte(tod));
        assertEquals(List.of("rotten_flesh x2"), namen(tod.getDrops()));
        assertEquals(5, tod.getDroppedExp());
        assertTrue(schutz.erlaubt(wesen));
        assertTrue(Verdienstwache.zahltWesen(de.freimarken.kern.Verdienstwerte.VORGABE,
                wesen));
    }

    @Test
    @DisplayName("C49-3: ohne Spieler (Lava, Cramming) - leer, Rauch; Regel aus - unberuehrt")
    void ohneSpielerUndRegelAus() {
        schutz.gibSprache(Sprachprobe::spracheAusDemJar);
        LivingEntity wesen = new Wesen().bau();
        EntityDeathEvent tod = new EntityDeathEvent(wesen, null, drops(
                new Wesenprobe.Probestapel(Material.BONE)), 3);
        assertEquals(Farmurteil.Grund.OHNE_SPIELER, schutz.richte(tod));
        assertEquals(List.of(), tod.getDrops());
        assertEquals(1, rauch.size(), "Rauch am Ort");

        schutz.setzeWerte(new Farmschutzwerte(Set.of(), Map.of(),
                Farmschutzwerte.HINWEIS_VORGABE, Farmschutzwerte.ERTRAG_VORGABE,
                Farmschutzwerte.DICHTE_VORGABE, Farmschutzwerte.HERKUNFT_VORGABE, List.of()));
        LivingEntity zweites = new Wesen().bau();
        EntityDeathEvent aus = new EntityDeathEvent(zweites, null, drops(
                new Wesenprobe.Probestapel(Material.BONE)), 3);
        assertNull(schutz.richte(aus));
        assertEquals(List.of("bone x1"), namen(aus.getDrops()));
        assertTrue(schutz.erlaubt(zweites), "ohne Urteil: ja");
    }

    @Test
    @DisplayName("C49-4: FREI - Spielertod, Vanilla-Boss, zahmes Tier, frei-arten")
    void frei() {
        Player spieler = cara();
        EntityDeathEvent spielertod = new EntityDeathEvent(spieler, null, drops(
                new Wesenprobe.Probestapel(Material.DIAMOND)), 7);
        assertNull(schutz.richte(spielertod));
        assertEquals(1, spielertod.getDrops().size());

        Wesen boss = new Wesen();
        boss.art = EntityType.WARDEN;
        boss.pdc.put(Farmschutz.VANILLA, "warden");
        EntityDeathEvent bt = new EntityDeathEvent(boss.bau(), null, drops(
                new Wesenprobe.Probestapel(Material.SCULK_CATALYST)), 5);
        assertNull(schutz.richte(bt));
        assertEquals(1, bt.getDrops().size());

        Wesen hund = new Wesen();
        hund.art = EntityType.WOLF;
        hund.zahm = true;
        assertNull(schutz.richte(new EntityDeathEvent(hund.bau(), null, drops(), 1)));

        Wesen drache = new Wesen();
        drache.art = EntityType.ENDER_DRAGON;
        assertNull(schutz.richte(new EntityDeathEvent(drache.bau(), null, drops(), 500)));

        // Begleiter, Leihgabe (Pferd), Gegner (Boss und Gefolge) und Figur: nie geleert -
        // sonst raeumte das Urteil auf LOWEST, bevor ihre eigenen Hoerer (HIGH) es tun.
        for (NamespacedKey marke : List.of(Begleiterwache.MARKE, Leihgaben.MARKE,
                Gegnermarke.GEGNER)) {
            Wesen w = new Wesen();
            w.pdc.put(marke, "probe");
            EntityDeathEvent e = new EntityDeathEvent(w.bau(), null, drops(
                    new Wesenprobe.Probestapel(Material.LEATHER)), 2);
            assertNull(schutz.richte(e), marke.asString());
            assertEquals(1, e.getDrops().size(), marke.asString());
        }
        Wesen figur = new Wesen();
        figur.art = EntityType.VILLAGER;
        figur.marken = Set.of(Ortsfiguren.MERKZEICHEN);
        assertNull(schutz.richte(new EntityDeathEvent(figur.bau(), null, drops(), 0)));
        // Gegenprobe: dasselbe Wesen OHNE Marke wird geleert.
        Wesen ohne = new Wesen();
        EntityDeathEvent e = new EntityDeathEvent(ohne.bau(), null, drops(
                new Wesenprobe.Probestapel(Material.LEATHER)), 2);
        assertEquals(Farmurteil.Grund.OHNE_SPIELER, schutz.richte(e));
        assertEquals(0, e.getDrops().size());
    }

    @Test
    @DisplayName("C49-5: Spieler hinter der Ursache - Pfeil, TNT, Brandpfeil-TNT, Wolf")
    void spielerHinter() {
        Player spieler = cara();
        assertSame(spieler, schutz.spielerHinter(spieler));
        assertSame(spieler, schutz.spielerHinter(geschoss(Projectile.class, spieler)));
        assertSame(spieler, schutz.spielerHinter(geschoss(TNTPrimed.class, spieler)));
        assertSame(spieler, schutz.spielerHinter(geschoss(TNTPrimed.class,
                geschoss(Projectile.class, spieler))));
        assertNull(schutz.spielerHinter(geschoss(TNTPrimed.class, null)), "Spender-TNT");
        Wesen wolf = new Wesen();
        wolf.art = EntityType.WOLF;
        wolf.zahm = true;
        wolf.besitzer = spieler;
        assertSame(spieler, schutz.spielerHinter(wolf.bau()));
        Wesen wild = new Wesen();
        wild.art = EntityType.WOLF;
        wild.besitzer = spieler;
        assertNull(schutz.spielerHinter(wild.bau()), "nicht zahm");
        assertNull(schutz.spielerHinter(null));
    }

    @Test
    @DisplayName("C49-6: Dichte und Spawner - im Farmgebiet gelten sie nicht")
    void dichteUndFarmgebiet() {
        Player spieler = cara();
        schutz.setzeWerte(werteMit(Set.of(Farmregel.ERTRAG, Farmregel.DICHTE,
                Farmregel.SPAWNER_ERTRAG), List.of()));
        Farmurteil.Grund letzter = null;
        for (int i = 1; i <= 41; i++) {
            Wesen w = new Wesen();
            w.toeter = spieler;
            LivingEntity wesen = w.bau();
            schutz.zaehle(wesen, spieler, EntityDamageEvent.DamageCause.ENTITY_ATTACK, 20.0);
            letzter = schutz.richte(new EntityDeathEvent(wesen, null, drops(
                    new Wesenprobe.Probestapel(Material.ROTTEN_FLESH)), 5));
            if (i == 40) {
                assertEquals(Farmurteil.Grund.ERLAUBT, letzter, "der 40. gibt noch");
            }
        }
        assertEquals(Farmurteil.Grund.DICHTE, letzter, "der 41. ruht");

        Wesen ausSpawner = new Wesen();
        ausSpawner.art = EntityType.SKELETON;
        ausSpawner.toeter = spieler;
        ausSpawner.grund = CreatureSpawnEvent.SpawnReason.SPAWNER;
        LivingEntity s = ausSpawner.bau();
        schutz.zaehle(s, spieler, EntityDamageEvent.DamageCause.ENTITY_ATTACK, 20.0);
        assertEquals(Farmurteil.Grund.SPAWNER, schutz.richte(new EntityDeathEvent(s, null,
                drops(new Wesenprobe.Probestapel(Material.BONE)), 5)));

        // Dasselbe im Farmgebiet: Dichte und Spawner frei, die Ertragsregel gilt weiter.
        schutz.setzeWerte(werteMit(Set.of(Farmregel.ERTRAG, Farmregel.DICHTE,
                Farmregel.SPAWNER_ERTRAG), List.of(new Farmschutzwerte.Farmgebiet("xp",
                HOCHWALD, 0, 0, 0, 20, 0, 20, false))));
        for (int i = 1; i <= 50; i++) {
            Wesen w = new Wesen();
            w.toeter = spieler;
            w.grund = CreatureSpawnEvent.SpawnReason.SPAWNER;
            LivingEntity wesen = w.bau();
            schutz.zaehle(wesen, spieler, EntityDamageEvent.DamageCause.ENTITY_ATTACK, 20.0);
            assertEquals(Farmurteil.Grund.ERLAUBT, schutz.richte(new EntityDeathEvent(wesen,
                    null, drops(), 5)), "Tod " + i + " im Farmgebiet");
        }
        assertEquals("xp", schutz.farmgebiet(new Location(welt, 5, 70, 5)));
        Wesen ohneHand = new Wesen();
        ohneHand.toeter = spieler;
        assertEquals(Farmurteil.Grund.ANTEIL, schutz.richte(new EntityDeathEvent(
                ohneHand.bau(), null, drops(), 5)), "Spielerhand gilt im Farmgebiet weiter");
    }

    private static Farmschutzwerte werteMit(Set<Farmregel> regeln,
                                            List<Farmschutzwerte.Farmgebiet> gebiete) {
        return new Farmschutzwerte(regeln, Map.of(), Farmschutzwerte.HINWEIS_VORGABE,
                Farmschutzwerte.ERTRAG_VORGABE, Farmschutzwerte.DICHTE_VORGABE,
                Farmschutzwerte.HERKUNFT_VORGABE, gebiete);
    }

    @Test
    @DisplayName("C49-7: melde - Satz an den Taeter, gedrosselt je Spieler und Regel")
    void meldeDrosselt() {
        Spielerprobe probe = new Spielerprobe("Cara", Spielerprobe.kennungAus(1));
        Player spieler = probe.spieler();
        schutz.gibSprache(Sprachprobe::spracheAusDemJar);
        Location ort = new Location(welt, 1, 64, 1);
        schutz.melde(Farmregel.ERTRAG, FarmschutzSatz.KEIN_ERTRAG,
                Einsatz.von("anteil", 5).mit("mindest", 50), ort, spieler);
        assertEquals(1, probe.chatBild().size(), probe.chatBild().toString());
        assertTrue(probe.chatBild().get(0).contains("Dein Anteil: 5 % (noetig 50 %)"),
                probe.chatBild().toString());
        schutz.melde(Farmregel.ERTRAG, FarmschutzSatz.KEIN_ERTRAG,
                Einsatz.von("anteil", 5).mit("mindest", 50), ort, spieler);
        assertEquals(1, probe.chatBild().size(), "binnen spieler-sekunden kein zweiter Satz");
        assertEquals(1, rauch.size(), "Rauch hoechstens 1x je Sekunde und Chunk");
        uhr.addAndGet(121_000L);
        schutz.melde(Farmregel.ERTRAG, FarmschutzSatz.KEIN_ERTRAG,
                Einsatz.von("anteil", 5).mit("mindest", 50), ort, spieler);
        assertEquals(2, probe.chatBild().size());
        assertEquals(2, rauch.size());
        // Ohne Sprache (frische Fassade) still.
        new Farmschutz().melde(Farmregel.ERTRAG, FarmschutzSatz.KEIN_ERTRAG, Einsatz.keine(),
                ort, spieler);
        assertEquals(2, probe.chatBild().size());
    }

    /** Ein Ereignis, das sich abbrechen laesst - ohne Server gebaut. */
    private static final class Probeereignis extends Event implements Cancellable {
        private static final HandlerList HANDLERS = new HandlerList();
        private boolean abgebrochen;

        @Override
        public boolean isCancelled() {
            return abgebrochen;
        }

        @Override
        public void setCancelled(boolean ja) {
            abgebrochen = ja;
        }

        @Override
        public HandlerList getHandlers() {
            return HANDLERS;
        }
    }

    @Test
    @DisplayName("C49-8: hatAngehalten - nach Identitaet, nur im Takt, nur solange abgebrochen")
    void angehalten() {
        Probeereignis farm = new Probeereignis();
        Probeereignis weltwache = new Probeereignis();
        farm.setCancelled(true);
        weltwache.setCancelled(true);
        schutz.merkeAngehalten(farm);
        assertTrue(schutz.hatAngehalten(farm));
        assertFalse(schutz.hatAngehalten(weltwache),
                "von der Weltwache angehalten - bleibt im Buch");
        farm.setCancelled(false);
        assertFalse(schutz.hatAngehalten(farm), "wieder freigegeben - geschehen, ins Buch");
        farm.setCancelled(true);
        takt.incrementAndGet();
        assertFalse(schutz.hatAngehalten(farm), "ein neuer Takt vergisst");
    }

    @Test
    @DisplayName("C49-9: Blockbuch - Wither-Erbauer als Taeter, auch ueber den Schaedel")
    void blockbuchErbauer() {
        UUID erbauer = UUID.randomUUID();
        Wesen wither = new Wesen();
        wither.art = EntityType.WITHER;
        wither.pdc.put(Farmschutz.ERBAUER, erbauer.toString());
        LivingEntity w = wither.bau();
        assertEquals(erbauer, Blockwache.taeterVon(w));
        assertEquals(erbauer, Blockwache.taeterVon(geschoss(Projectile.class, w)));
        Wesen creeper = new Wesen();
        creeper.art = EntityType.CREEPER;
        assertEquals(de.freimarken.kern.Blockzeile.NIEMAND,
                Blockwache.taeterVon(creeper.bau()));
        wither.pdc.put(Farmschutz.ERBAUER, "kein-uuid");
        assertEquals(de.freimarken.kern.Blockzeile.NIEMAND, Blockwache.taeterVon(w));
    }

    @Test
    @DisplayName("C49-10: Blockbuch - Kolben, Fluss und Wesenblock fragen hatAngehalten")
    void blockbuchFragtAngehalten() {
        String quelle = Quellen.text(Quellen.alle().stream()
                .filter(d -> d.getFileName().toString().equals("Blockwache.java"))
                .findFirst().orElseThrow());
        for (String zweig : List.of("beimKolbenSchieben", "beimKolbenZiehen",
                "beimFliessen", "beimWesenblock")) {
            int ab = quelle.indexOf(" " + zweig + "(");
            assertTrue(ab > 0, zweig);
            String rumpf = quelle.substring(ab, quelle.indexOf("\n    }", ab));
            assertTrue(rumpf.contains("vomFarmschutz(ereignis)"), zweig + ":\n" + rumpf);
        }
        // Und keine anderen: Abbau, Setzen und Sprengen schreibt das Buch immer.
        assertEquals(4, quelle.split("vomFarmschutz\\(ereignis\\)", -1).length - 1);
    }

    @Test
    @DisplayName("C49-11: die ausgelieferte config.yml liest sich ohne Klage zur Vorgabe")
    void ausgelieferteDatei() throws Exception {
        YamlConfiguration datei;
        try (var ein = getClass().getClassLoader().getResourceAsStream("config.yml")) {
            datei = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(ein, StandardCharsets.UTF_8));
        }
        var gelesen = Farmschutz.lies(datei, name -> "freimarken:" + name);
        assertEquals(List.of(), gelesen.klagen());
        assertEquals(List.of(), Farmschutzwerte.neuladezeilen(Farmschutzwerte.VORGABE,
                gelesen.werte()));
        assertEquals(Farmschutzwerte.VORGABE.ertrag(), gelesen.werte().ertrag());
        assertEquals(Farmschutzwerte.VORGABE.dichte(), gelesen.werte().dichte());
        assertEquals(Farmschutzwerte.VORGABE.herkunft(), gelesen.werte().herkunft());
    }

    @Test
    @DisplayName("C49-12: natuerlicher Sicher-Drop ist kein Besitz - Drowned-Schale, Hauptmann-Banner")
    void sicherDropIstKeinBesitz() {
        // Der Drowned entsteht mit der Schale in der Nebenhand (Vanilla: 3 %, Chance 2.0)
        // und stirbt in der Lava der Farm: die Schale geht mit der Beute.
        Wesen drowned = new Wesen();
        drowned.art = EntityType.DROWNED;
        drowned.ausruestung.put(EquipmentSlot.OFF_HAND,
                new Wesenprobe.Probestapel(Material.NAUTILUS_SHELL));
        drowned.chance.put(EquipmentSlot.OFF_HAND, 2.0f);
        EntityDeathEvent tod = new EntityDeathEvent(drowned.bau(), null, drops(
                new Wesenprobe.Probestapel(Material.ROTTEN_FLESH),
                new Wesenprobe.Probestapel(Material.COPPER_INGOT),
                new Wesenprobe.Probestapel(Material.NAUTILUS_SHELL)), 5);
        assertEquals(Farmurteil.Grund.OHNE_SPIELER, schutz.richte(tod));
        assertEquals(List.of(), namen(tod.getDrops()), "die Farm liefert keine Schale");

        // Der Hauptmann traegt das Banner am Kopf (Chance 2.0) - ebenso.
        Wesen hauptmann = new Wesen();
        hauptmann.art = EntityType.PILLAGER;
        hauptmann.ausruestung.put(EquipmentSlot.HEAD,
                new Wesenprobe.Probestapel(Material.WHITE_BANNER));
        hauptmann.chance.put(EquipmentSlot.HEAD, 2.0f);
        EntityDeathEvent ht = new EntityDeathEvent(hauptmann.bau(), null, drops(
                new Wesenprobe.Probestapel(Material.WHITE_BANNER)), 5);
        assertEquals(Farmurteil.Grund.OHNE_SPIELER, schutz.richte(ht));
        assertEquals(List.of(), namen(ht.getDrops()), "kein Banner aus der Raidfarm");

        // Gegenprobe: dieselbe Schale, von einem Zombie aufgehoben (Chance 2.0), bleibt
        // Besitz - die Liste gilt je Art, nicht fuer das Material ueberall.
        Wesen zombie = new Wesen();
        zombie.ausruestung.put(EquipmentSlot.HAND,
                new Wesenprobe.Probestapel(Material.NAUTILUS_SHELL));
        zombie.chance.put(EquipmentSlot.HAND, 2.0f);
        EntityDeathEvent zt = new EntityDeathEvent(zombie.bau(), null, drops(
                new Wesenprobe.Probestapel(Material.ROTTEN_FLESH),
                new Wesenprobe.Probestapel(Material.NAUTILUS_SHELL)), 5);
        assertEquals(Farmurteil.Grund.OHNE_SPIELER, schutz.richte(zt));
        assertEquals(List.of("nautilus_shell x1"), namen(zt.getDrops()));
    }

    /** Ein Wesen, das der Spieler mit vollem Schaden erschlaegt - das Urteil dazu. */
    private Farmurteil.Grund erschlagen(Player spieler, EntityType art,
                                        CreatureSpawnEvent.SpawnReason grund) {
        Wesen w = new Wesen();
        w.art = art;
        w.toeter = spieler;
        w.grund = grund;
        LivingEntity wesen = w.bau();
        schutz.zaehle(wesen, spieler, EntityDamageEvent.DamageCause.ENTITY_ATTACK, 20.0);
        return schutz.richte(new EntityDeathEvent(wesen, null, drops(
                new Wesenprobe.Probestapel(Material.SLIME_BALL)), 1));
    }

    @Test
    @DisplayName("C49-13: Dichte - nur der Stammschleim zaehlt, seine Sprosse folgen ihm")
    void schleimSprosseZaehlenNicht() {
        Player spieler = cara();
        // Vier grosse Schleime von Hand, je 3 mittlere und 9 kleine: 52 Tode - alle Ertrag.
        for (int stamm = 1; stamm <= 4; stamm++) {
            assertEquals(Farmurteil.Grund.ERLAUBT, erschlagen(spieler, EntityType.SLIME,
                    CreatureSpawnEvent.SpawnReason.NATURAL), "Stamm " + stamm);
            for (int s = 1; s <= 12; s++) {
                assertEquals(Farmurteil.Grund.ERLAUBT, erschlagen(spieler, EntityType.SLIME,
                        CreatureSpawnEvent.SpawnReason.SLIME_SPLIT),
                        "Stamm " + stamm + ", Spross " + s);
            }
        }
        // Gegenprobe (keine Ausnahme ohne Grenze): Ist der Ort voll (der 41. Stamm), ruhen
        // auch die Sprosse - sonst liefe eine Schleimfarm ueber die kleinen Schleime weiter.
        Farmurteil.Grund stamm = null;
        for (int i = 5; i <= 41; i++) {
            stamm = erschlagen(spieler, EntityType.SLIME,
                    CreatureSpawnEvent.SpawnReason.NATURAL);
            if (i == 40) {
                assertEquals(Farmurteil.Grund.ERLAUBT, stamm, "der 40. Stamm gibt noch");
            }
        }
        assertEquals(Farmurteil.Grund.DICHTE, stamm, "der 41. Stamm ruht");
        assertEquals(Farmurteil.Grund.DICHTE, erschlagen(spieler, EntityType.SLIME,
                CreatureSpawnEvent.SpawnReason.SLIME_SPLIT), "sein Spross ruht mit");
        // Magmawuerfel: dieselbe Teilung, dieselbe Regel.
        for (int s = 1; s <= 45; s++) {
            assertEquals(Farmurteil.Grund.ERLAUBT, erschlagen(spieler, EntityType.MAGMA_CUBE,
                    CreatureSpawnEvent.SpawnReason.SLIME_SPLIT), "Magma-Spross " + s);
        }
    }

    @Test
    @DisplayName("C49-15: Schleimfarm teilt OHNE Spieler - der Stamm zaehlt trotzdem, Sprosse ruhen")
    void schleimStammOhneSpielerZaehlt() {
        Player spieler = cara();
        // Die Farm teilt die grossen ohne Spieler (Fall, Golem); der Spieler schlaegt nur
        // die kleinen. Ohne Stammzaehlung bliebe der Ort ewig leer - die Sprosse liefen frei.
        for (int i = 1; i <= 41; i++) {
            Wesen stamm = new Wesen();
            stamm.art = EntityType.SLIME;
            assertEquals(Farmurteil.Grund.OHNE_SPIELER, schutz.richte(new EntityDeathEvent(
                    stamm.bau(), null, drops(), 0)), "Stamm " + i + " ohne Spieler");
            if (i == 40) {
                assertEquals(Farmurteil.Grund.ERLAUBT, erschlagen(spieler, EntityType.SLIME,
                        CreatureSpawnEvent.SpawnReason.SLIME_SPLIT), "Spross des 40. gibt");
            }
        }
        assertEquals(Farmurteil.Grund.DICHTE, erschlagen(spieler, EntityType.SLIME,
                CreatureSpawnEvent.SpawnReason.SLIME_SPLIT), "Spross des 41. ruht");
        // Andere Arten zaehlen ohne Spieler weiter NICHT (Dichte = Fang zum Spieler).
        for (int i = 1; i <= 45; i++) {
            Wesen z = new Wesen();
            assertEquals(Farmurteil.Grund.OHNE_SPIELER, schutz.richte(new EntityDeathEvent(
                    z.bau(), null, drops(), 0)));
        }
        assertEquals(Farmurteil.Grund.ERLAUBT, erschlagen(spieler, EntityType.ZOMBIE,
                CreatureSpawnEvent.SpawnReason.NATURAL), "Zombie: Tode ohne Spieler zaehlen nicht");
    }

    @Test
    @DisplayName("C49-14: Dichte - von Hand gezuechtete Tiere frei, Ei-Kueken zaehlen weiter")
    void handzuchtFreiEierNicht() {
        Player spieler = cara();
        // Plan 2.8 "Tierzucht per Hand: Beute ja" - 50 gezuechtete Kuehe am selben Gehege.
        for (int i = 1; i <= 50; i++) {
            assertEquals(Farmurteil.Grund.ERLAUBT, erschlagen(spieler, EntityType.COW,
                    CreatureSpawnEvent.SpawnReason.BREEDING), "Kuh " + i);
        }
        // Gegenprobe: Huehner aus Eiern (Spender-Eier-Farm) zaehlen weiter.
        Farmurteil.Grund letztes = null;
        for (int i = 1; i <= 41; i++) {
            letztes = erschlagen(spieler, EntityType.CHICKEN,
                    CreatureSpawnEvent.SpawnReason.EGG);
            if (i == 40) {
                assertEquals(Farmurteil.Grund.ERLAUBT, letztes, "das 40. Huhn gibt noch");
            }
        }
        assertEquals(Farmurteil.Grund.DICHTE, letztes, "das 41. Ei-Huhn ruht");
        // Und wilde Kuehe derselben Stelle zaehlen weiter fuer sich (Zucht leert nichts).
        for (int i = 1; i <= 40; i++) {
            assertEquals(Farmurteil.Grund.ERLAUBT, erschlagen(spieler, EntityType.COW,
                    CreatureSpawnEvent.SpawnReason.NATURAL), "wilde Kuh " + i);
        }
        assertEquals(Farmurteil.Grund.DICHTE, erschlagen(spieler, EntityType.COW,
                CreatureSpawnEvent.SpawnReason.NATURAL), "die 41. wilde Kuh ruht");
    }

    // ------------------------------------------------------------------ Behebung 2: Stammort

    /** Ein Schleim am Ort (x, z) - Stamm (NATURAL) oder Spross (SLIME_SPLIT). */
    private Wesen schleim(CreatureSpawnEvent.SpawnReason grund, double x, double z) {
        Wesen w = new Wesen();
        w.art = EntityType.SLIME;
        w.grund = grund;
        w.x = x;
        w.z = z;
        return w;
    }

    /** Der Tod am jetzigen Ort: mit Spieler ein voller Schlag, ohne Spieler ein Farmtod. */
    private Farmurteil.Grund stirbt(Wesen w, Player spieler) {
        w.toeter = spieler;
        LivingEntity wesen = w.ding();
        if (spieler != null) {
            schutz.zaehle(wesen, spieler, EntityDamageEvent.DamageCause.ENTITY_ATTACK, 20.0);
        }
        return schutz.richte(new EntityDeathEvent(wesen, null, drops(
                new Wesenprobe.Probestapel(Material.SLIME_BALL)), 1));
    }

    /** Der tote Elter teilt sich an seinem Ort - ueber das echte EntityTransformEvent. */
    private List<Wesen> teile(Wesen elter, int anzahl) {
        List<Wesen> kinder = new ArrayList<>();
        List<Entity> neu = new ArrayList<>();
        for (int i = 0; i < anzahl; i++) {
            Wesen k = schleim(CreatureSpawnEvent.SpawnReason.SLIME_SPLIT, elter.x, elter.z);
            k.art = elter.art;
            kinder.add(k);
            neu.add(k.ding());
        }
        schutz.beimTeilen(new EntityTransformEvent(elter.ding(), neu,
                EntityTransformEvent.TransformReason.SPLIT));
        return kinder;
    }

    @Test
    @DisplayName("C49-16: Schleimfarm traegt die Sprosse weit weg - dort zaehlen sie selbst")
    void schleimSprosseWeitWegZaehlen() {
        Player spieler = cara();
        // Die Farm teilt die grossen bei A OHNE Spieler (Magmaboden, Kaktus, Golem), Wasser
        // traegt die kleinen 70 Bloecke nach B, dort erschlaegt sie ein Spieler. Ohne
        // Stammort fand B keinen Stamm - jeder Spross gab Ertrag, ohne Grenze.
        List<Wesen> sprosse = new ArrayList<>();
        for (int i = 1; i <= 3; i++) {
            Wesen stamm = schleim(CreatureSpawnEvent.SpawnReason.NATURAL, 10.5, 10.5);
            assertEquals(Farmurteil.Grund.OHNE_SPIELER, stirbt(stamm, null), "Stamm " + i);
            sprosse.addAll(teile(stamm, 15));
        }
        for (int i = 1; i <= sprosse.size(); i++) {
            Wesen s = sprosse.get(i - 1);
            s.z = 80.5;
            assertEquals(i <= 40 ? Farmurteil.Grund.ERLAUBT : Farmurteil.Grund.DICHTE,
                    stirbt(s, spieler), "Spross " + i + " bei B, 70 Bloecke vom Stammort");
        }
        // Gegenprobe: Sprosse, die nur 20 Bloecke vom Stammort sterben (huepfen, Wasser im
        // selben Gehege), zaehlen NICHT selbst - drei Staemme, 45 Sprosse: alle Ertrag.
        List<Wesen> nah = new ArrayList<>();
        for (int i = 1; i <= 3; i++) {
            Wesen stamm = schleim(CreatureSpawnEvent.SpawnReason.NATURAL, 500.5, 10.5);
            stirbt(stamm, null);
            nah.addAll(teile(stamm, 15));
        }
        for (int i = 1; i <= nah.size(); i++) {
            Wesen s = nah.get(i - 1);
            s.z = 30.5;
            assertEquals(Farmurteil.Grund.ERLAUBT, stirbt(s, spieler),
                    "Spross " + i + " 20 Bloecke vom Stammort");
        }
    }

    @Test
    @DisplayName("C49-17: Stammort durch die Kette; Sprosse eines ruhenden Stammes ruhen auch spaeter")
    void stammortKetteUndLager() {
        Player spieler = cara();
        // Kette: gross stirbt bei A (ohne Spieler), der mittlere stirbt bei B und teilt sich
        // dort - die kleinen tragen weiter den Ort des STAMMES, nicht den des mittleren.
        Wesen gross = schleim(CreatureSpawnEvent.SpawnReason.NATURAL, 10.5, 10.5);
        stirbt(gross, null);
        Object stammort = gross.pdc.get(Farmschutz.STAMMORT);
        assertNotNull(stammort, "der Stamm traegt seinen Todesort");
        assertEquals(HOCHWALD + "|10|10|0", stammort);
        Wesen mittel = teile(gross, 1).get(0);
        assertEquals(stammort, mittel.pdc.get(Farmschutz.STAMMORT), "der mittlere erbt");
        mittel.z = 80.5;
        assertEquals(Farmurteil.Grund.ERLAUBT, stirbt(mittel, spieler));
        for (Wesen klein : teile(mittel, 4)) {
            assertEquals(stammort, klein.pdc.get(Farmschutz.STAMMORT),
                    "der kleine traegt den Ort des Stammes (A), nicht den des mittleren (B)");
        }
        // Ohne Marke am Elter (etwa ein Stamm, ueber den kein Urteil fiel): sein Ort.
        Wesen ohne = schleim(CreatureSpawnEvent.SpawnReason.NATURAL, -40.5, 7.5);
        assertEquals(HOCHWALD + "|-41|7|0",
                teile(ohne, 1).get(0).pdc.get(Farmschutz.STAMMORT));

        // Lager: 41 Staemme ohne Spieler an C - der 41. ruht -, je ein Spross. Die Farm haelt
        // die Sprosse elf Minuten fest, bis die Tode am Ort vergessen sind, und erschlaegt
        // sie dann am Stammort. Der Spross des ruhenden Stammes ruht trotzdem.
        List<Wesen> lager = new ArrayList<>();
        for (int i = 1; i <= 41; i++) {
            Wesen stamm = schleim(CreatureSpawnEvent.SpawnReason.NATURAL, 1000.5, 10.5);
            stirbt(stamm, null);
            lager.addAll(teile(stamm, 1));
        }
        uhr.addAndGet(11 * 60_000L);
        for (int i = 1; i <= 41; i++) {
            assertEquals(i <= 40 ? Farmurteil.Grund.ERLAUBT : Farmurteil.Grund.DICHTE,
                    stirbt(lager.get(i - 1), spieler), "Spross des " + i + ". nach dem Warten");
        }
    }

    @Test
    @DisplayName("C49-18: Gegenprobe - Handjagd mit Teilung ruht nicht frueher als ohne Stammort")
    void handjagdMitTeilungWieBisher() {
        Player spieler = cara();
        // Die Zahlen von C49-13, jetzt mit echter Teilung: der Spieler erschlaegt Stamm,
        // mittlere und kleine an einem Ort; die mittleren huepfen 10, die kleinen 22 Bloecke
        // weit (innerhalb des Umkreises 32). 4 Staemme + je 12 Sprosse = 52 Tode, alle Ertrag.
        for (int st = 1; st <= 4; st++) {
            Wesen gross = schleim(CreatureSpawnEvent.SpawnReason.NATURAL, 10.5, 10.5);
            assertEquals(Farmurteil.Grund.ERLAUBT, stirbt(gross, spieler), "Stamm " + st);
            int s = 0;
            for (Wesen mittel : teile(gross, 3)) {
                mittel.x = 20.5;
                assertEquals(Farmurteil.Grund.ERLAUBT, stirbt(mittel, spieler),
                        "Stamm " + st + ", Spross " + (++s));
                for (Wesen klein : teile(mittel, 3)) {
                    klein.z = 30.5;
                    assertEquals(Farmurteil.Grund.ERLAUBT, stirbt(klein, spieler),
                            "Stamm " + st + ", Spross " + (++s));
                }
            }
            assertEquals(12, s);
        }
        // Weiter wie heute: der 40. Stamm gibt noch (die Sprosse zaehlten nicht mit), der
        // 41. ruht und sein Spross mit ihm.
        Wesen letzter = null;
        for (int i = 5; i <= 41; i++) {
            letzter = schleim(CreatureSpawnEvent.SpawnReason.NATURAL, 10.5, 10.5);
            Farmurteil.Grund g = stirbt(letzter, spieler);
            assertEquals(i <= 40 ? Farmurteil.Grund.ERLAUBT : Farmurteil.Grund.DICHTE, g,
                    "Stamm " + i);
        }
        assertEquals(Farmurteil.Grund.DICHTE, stirbt(teile(letzter, 1).get(0), spieler),
                "der Spross des 41. ruht mit");
        // Magmawuerfel von Hand: ein Stamm, 45 Sprosse am selben Ort - alle Ertrag.
        Wesen magma = schleim(CreatureSpawnEvent.SpawnReason.NATURAL, 10.5, 10.5);
        magma.art = EntityType.MAGMA_CUBE;
        assertEquals(Farmurteil.Grund.ERLAUBT, stirbt(magma, spieler));
        int m = 0;
        for (Wesen spross : teile(magma, 45)) {
            assertEquals(Farmurteil.Grund.ERLAUBT, stirbt(spross, spieler),
                    "Magma-Spross " + (++m));
        }
    }

    @Test
    @DisplayName("C49-19: die Stammort-Marke macht den Spross nicht zum Plugin-Wesen (Chunkgrenze)")
    void stammortIstKeinPluginWesen() {
        // Die Chunkgrenze und die Bauhand halten jedes Wesen mit einem Datenschluessel im
        // Raum "freimarken" fuer ein Wesen des Plugins (Figur, Tafel) - es zaehlte nicht
        // mehr gegen die Wesengrenze. Lebende Sprosse tragen die Marke: Sie muessen zaehlen.
        Wesen stamm = schleim(CreatureSpawnEvent.SpawnReason.NATURAL, 10.5, 10.5);
        stirbt(stamm, null);
        Wesen spross = teile(stamm, 1).get(0);
        assertTrue(spross.pdc.containsKey(Farmschutz.STAMMORT), "der Spross traegt die Marke");
        LivingEntity neu = new Wesen().bau();
        assertTrue(Chunkgrenzwache.zaehltAlsWesen(spross.ding(), neu),
                "der markierte Spross zaehlt gegen die Wesengrenze");
        assertFalse(Strukturgriff.vomPlugin(Set.of(),
                Set.of(Farmschutz.STAMMORT.getNamespace())), "kein Merkzeichen des Plugins");
    }

    // ------------------------------------------------------------------ [R50 C50]

    private Farmurteil.Grund spawnerTodC50(double x, Byte marke, Location herkunft,
                                           Player spieler) {
        Wesen w = new Wesen();
        w.toeter = spieler;
        w.grund = CreatureSpawnEvent.SpawnReason.SPAWNER;
        w.x = x;
        w.herkunft = herkunft;
        if (marke != null) {
            w.pdc.put(Farmwesenwache.HERKUNFTSMARKE, marke);
        }
        LivingEntity wesen = w.bau();
        schutz.zaehle(wesen, spieler, EntityDamageEvent.DamageCause.ENTITY_ATTACK, 20.0);
        return schutz.richte(new EntityDeathEvent(wesen, null, drops(), 5));
    }

    @Test
    @DisplayName("C50-1: spawner-ertrag wertet die HERKUNFT - nicht den Todesort")
    void spawnerErtragNachHerkunft() {
        Player spieler = cara();
        // Das Farmgebiet liegt bei x 0..20 (z 0..20); gestorben wird drinnen (10) oder
        // draussen (500).
        schutz.setzeWerte(werteMit(Set.of(Farmregel.SPAWNER_ERTRAG),
                List.of(new Farmschutzwerte.Farmgebiet("xp", HOCHWALD, 0, 0, 0, 20, 0, 20,
                        false))));
        // Aus einem Farmgebiets-Spawner (Marke 1), draussen gestorben: Ertrag bleibt.
        assertEquals(Farmurteil.Grund.ERLAUBT, spawnerTodC50(500.5, (byte) 1, null, spieler));
        // Aus einem Spawner ausserhalb (Marke 0), im Farmgebiet gestorben: kein Ertrag.
        assertEquals(Farmurteil.Grund.SPAWNER, spawnerTodC50(10.5, (byte) 0, null, spieler));
        // Ohne Marke zaehlt der Ursprungsort: draussen entstanden, im Gebiet gestorben.
        assertEquals(Farmurteil.Grund.SPAWNER, spawnerTodC50(10.5, null,
                new Location(welt, 500, 64, 500), spieler));
        // Im Gebiet entstanden, draussen gestorben.
        assertEquals(Farmurteil.Grund.ERLAUBT, spawnerTodC50(500.5, null,
                new Location(welt, 10, 64, 10), spieler));
    }
}
