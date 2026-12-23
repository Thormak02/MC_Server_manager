package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Tat;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Wolf;
import org.bukkit.entity.Zombie;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.entity.AreaEffectCloudApplyEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Schutz der Ankunftshaeuser [R61a] - Ortsregel, Bloecke, Schaden. */
class AnkunftsschutzTest {

    private final World welt = attrappe(World.class, Map.of());
    private final World andere = attrappe(World.class, Map.of());
    /** Haus 0..14 / 64..77 / 0..14, Vorplatz x 4..10, z 15..19. */
    private final Ankunftsort ort = new Ankunftsort(0, 64, 0);
    private final Ankunftsschutz schutz = new Ankunftsschutz(Map.of(welt, ort),
            Sprachprobe.spracheAusDemJar());

    @SuppressWarnings("unchecked")
    private static <T> T attrappe(Class<T> art, Map<String, Object> antworten) {
        return (T) Proxy.newProxyInstance(AnkunftsschutzTest.class.getClassLoader(),
                new Class<?>[] {art}, (eigen, m, a) -> switch (m.getName()) {
                    case "hashCode" -> System.identityHashCode(eigen);
                    case "equals" -> eigen == a[0];
                    case "toString" -> art.getSimpleName() + antworten;
                    default -> {
                        if (antworten.containsKey(m.getName())) {
                            yield antworten.get(m.getName());
                        }
                        Class<?> r = m.getReturnType();
                        yield r == boolean.class ? (Object) false : r == int.class
                                ? (Object) 0 : r == double.class ? (Object) 0.0 : null;
                    }
                });
    }

    private Block block(World wo, int x, int y, int z) {
        return attrappe(Block.class, Map.of("getWorld", wo, "getX", x, "getY", y, "getZ", z,
                "getType", Material.STONE));
    }

    private <T extends Entity> T wesen(Class<T> art, World wo, double x, double y, double z) {
        return attrappe(art, Map.of("getWorld", wo, "getX", x, "getY", y, "getZ", z));
    }

    @Test
    @DisplayName("Die Ortsregel verbietet JEDE Tat im Haus und auf dem Vorplatz - sonst nichts")
    void ortsregel() {
        for (Tat tat : Tat.values()) {
            for (int[] s : new int[][] {{7, 65, 4}, {0, 64, 0}, {14, 77, 14}, {-1, 70, 7},
                    {7, 65, 19}, {4, 64, 17}, {7, 81, 7}, {7, 60, 7}}) {
                assertEquals(Schutzwache.Ortsregel.Urteil.VERBOTEN, schutz.pruefe(null, tat,
                        new Location(welt, s[0], s[1], s[2])), tat + " " + s[0] + "/" + s[1]
                        + "/" + s[2]);
            }
            for (int[] s : new int[][] {{-2, 70, 7}, {7, 65, 20}, {3, 65, 17}, {7, 82, 7},
                    {7, 59, 7}}) {
                assertEquals(Schutzwache.Ortsregel.Urteil.NICHT_ZUSTAENDIG, schutz.pruefe(
                        null, tat, new Location(welt, s[0], s[1], s[2])));
            }
        }
        assertFalse(schutz.zustaendig(new Location(andere, 7, 65, 4)), "nur in ihrer Welt");
        assertFalse(schutz.zustaendig(new Location(null, 7, 65, 4)));
        assertEquals(ort, schutz.haus(welt).orElseThrow());
        assertTrue(schutz.haus(andere).isEmpty());
    }

    @Test
    @DisplayName("Sprengung: die Bloecke des Hauses fallen aus der Liste, die anderen bleiben")
    void sprengung() {
        Block drin = block(welt, 7, 64, 7);
        Block draussen = block(welt, 40, 64, 7);
        List<Block> liste = new ArrayList<>(List.of(drin, draussen));
        schutz.beimBlocksprengen(new BlockExplodeEvent(draussen, draussen.getState(), liste, 1F,
                org.bukkit.ExplosionResult.DESTROY));
        assertEquals(List.of(draussen), liste);
    }

    @Test
    @DisplayName("Kolben: hinein, heraus und mit dem Kopf - alles faellt; daneben nicht")
    void kolben() {
        Block weit = block(welt, 20, 65, 7);
        assertTrue(schutz.kolbenTrifft(weit, List.of(block(welt, 16, 65, 7)), BlockFace.WEST),
                "der geschobene Block landet auf dem Rand");
        assertTrue(schutz.kolbenTrifft(weit, List.of(block(welt, 15, 65, 7)), BlockFace.EAST),
                "der gezogene Block kommt aus dem Haus");
        assertTrue(schutz.kolbenTrifft(block(welt, 16, 65, 7), List.of(), BlockFace.WEST),
                "der Kopf selbst");
        assertFalse(schutz.kolbenTrifft(weit, List.of(block(welt, 19, 65, 7)), BlockFace.WEST));
    }

    @Test
    @DisplayName("Feuer und Fluessigkeit: im Haus abgebrochen, daneben nicht")
    void feuerUndWasser() {
        var brand = new BlockBurnEvent(block(welt, 3, 66, 3), null);
        schutz.beimAbbrennen(brand);
        assertTrue(brand.isCancelled());

        var hinein = new BlockFromToEvent(block(welt, 16, 65, 3), block(welt, 15, 65, 3));
        schutz.beimFliessen(hinein);
        assertTrue(hinein.isCancelled());
        var vorbei = new BlockFromToEvent(block(welt, 17, 65, 3), block(welt, 16, 65, 3));
        schutz.beimFliessen(vorbei);
        assertFalse(vorbei.isCancelled());
    }

    // Ohne Server gibt es fuer diese Ereignisse nur die alten Konstruktoren.
    @SuppressWarnings({"deprecation", "removal"})
    private static EntityDamageEvent treffer(Entity taeter, Entity opfer,
                                             EntityDamageEvent.DamageCause ursache) {
        Map<EntityDamageEvent.DamageModifier, Double> mod =
                new EnumMap<>(EntityDamageEvent.DamageModifier.class);
        mod.put(EntityDamageEvent.DamageModifier.BASE, 4.0);
        Map<EntityDamageEvent.DamageModifier,
                com.google.common.base.Function<? super Double, Double>> fn =
                new EnumMap<>(EntityDamageEvent.DamageModifier.class);
        fn.put(EntityDamageEvent.DamageModifier.BASE, x -> 0.0);
        var quelle = attrappe(org.bukkit.damage.DamageSource.class, taeter == null
                ? Map.of() : Map.of("getCausingEntity", taeter));
        return taeter == null ? new EntityDamageEvent(opfer, ursache, quelle, mod, fn)
                : new EntityDamageByEntityEvent(taeter, opfer, ursache, quelle, mod, fn);
    }

    private boolean faellt(Entity taeter, Entity opfer, EntityDamageEvent.DamageCause ursache) {
        var ereignis = treffer(taeter, opfer, ursache);
        schutz.beimSchaden(ereignis);
        return ereignis.isCancelled();
    }

    @Test
    @DisplayName("Schaden: niemand trifft hinein und niemand hinaus; Leere und /kill toeten")
    void schaden() {
        Player drin = wesen(Player.class, welt, 7.5, 65, 9.5);
        Player draussen = wesen(Player.class, welt, 40, 65, 9.5);
        Zombie zombie = wesen(Zombie.class, welt, 41, 65, 9.5);
        var schlag = EntityDamageEvent.DamageCause.ENTITY_ATTACK;
        var pfeil = EntityDamageEvent.DamageCause.PROJECTILE;

        assertTrue(faellt(draussen, drin, schlag));
        assertTrue(faellt(draussen, drin, pfeil), "auch von weitem");
        assertTrue(faellt(zombie, drin, schlag));
        assertTrue(faellt(null, drin, EntityDamageEvent.DamageCause.FALL));
        assertTrue(faellt(drin, draussen, pfeil), "aus dem Haus schiesst niemand");
        assertTrue(faellt(drin, zombie, pfeil));

        assertFalse(faellt(draussen, zombie, schlag), "draussen ist alles wie immer");
        assertFalse(faellt(zombie, draussen, schlag));
        assertFalse(faellt(null, drin, EntityDamageEvent.DamageCause.VOID));
        assertFalse(faellt(null, drin, EntityDamageEvent.DamageCause.KILL));
        Player woanders = wesen(Player.class, andere, 7.5, 65, 9.5);
        assertFalse(faellt(zombie, woanders, schlag), "andere Welt, gleiche Zahlen");
    }

    @Test
    @DisplayName("Zahme Tiere: der Wolf dessen, der im Haus steht, beisst draussen niemanden")
    void zahmerWolf() {
        Player drin = wesen(Player.class, welt, 7.5, 65, 9.5);
        Player draussen = wesen(Player.class, welt, 40, 65, 9.5);
        var schlag = EntityDamageEvent.DamageCause.ENTITY_ATTACK;
        assertTrue(faellt(wolf(drin), draussen, schlag));
        assertFalse(faellt(wolf(draussen), wesen(Zombie.class, welt, 41, 65, 9.5), schlag));
        assertFalse(faellt(wolf(null), draussen, schlag), "ein wilder Wolf");
    }

    private Wolf wolf(Player besitzer) {
        Map<String, Object> antworten = new java.util.HashMap<>(Map.of("getWorld", welt,
                "getX", 40.0, "getY", 65.0, "getZ", 9.5));
        antworten.put("getOwner", besitzer);
        return attrappe(Wolf.class, antworten);
    }

    private List<LivingEntity> wolke(Player werfer, LivingEntity... getroffen) {
        List<LivingEntity> liste = new ArrayList<>(List.of(getroffen));
        schutz.beiTrankwolke(new AreaEffectCloudApplyEvent(
                attrappe(AreaEffectCloud.class, Map.of("getSource", werfer)), liste));
        return liste;
    }

    @Test
    @DisplayName("Verweiltrank: von drinnen geworfen wirkt er nur auf den Werfer selbst")
    void trankwolke() {
        Player drin = wesen(Player.class, welt, 7.5, 65, 9.5);
        Player nebenan = wesen(Player.class, welt, 6.5, 65, 9.5);
        Player draussen = wesen(Player.class, welt, 40, 65, 9.5);
        Player werfer = wesen(Player.class, welt, 45, 65, 9.5);
        assertEquals(List.of(drin), wolke(drin, drin, nebenan, draussen));
        assertEquals(List.of(draussen), wolke(werfer, nebenan, draussen));
    }

    private boolean gegossen(Player wer, Block ziel, Material eimer) {
        var ereignis = new PlayerBucketEmptyEvent(wer, ziel, ziel, BlockFace.UP, eimer, null,
                EquipmentSlot.HAND);
        schutz.beimAusgiessen(ereignis);
        return ereignis.isCancelled();
    }

    private boolean gezuendet(Player wer, Block ziel) {
        var ereignis = new BlockIgniteEvent(ziel, BlockIgniteEvent.IgniteCause.FLINT_AND_STEEL,
                wer);
        schutz.beimEntzuenden(ereignis);
        return ereignis.isCancelled();
    }

    private Event.Result geklickt(Player wer, Material art) {
        Block ziel = attrappe(Block.class, Map.of("getWorld", welt, "getX", 7, "getY", 65,
                "getZ", 21, "getType", art));
        var ereignis = new PlayerInteractEvent(wer, Action.RIGHT_CLICK_BLOCK, null, ziel,
                BlockFace.UP, EquipmentSlot.HAND);
        schutz.beimKlicken(ereignis);
        return ereignis.useInteractedBlock();
    }

    @Test
    @DisplayName("Vom Vorplatz hinaus: keine Lava, kein Feuer, kein sprengendes Bett")
    void hinausKaempfen() {
        Player drin = wesen(Player.class, welt, 7.5, 65, 19.5);
        Player draussen = wesen(Player.class, welt, 7.5, 65, 23.5);
        Player team = attrappe(Player.class, Map.of("getWorld", welt, "getX", 7.5, "getY",
                65.0, "getZ", 19.5, "hasPermission", true));
        Block davor = block(welt, 7, 65, 21);

        assertTrue(gegossen(drin, davor, Material.LAVA_BUCKET));
        assertFalse(gegossen(drin, davor, Material.WATER_BUCKET), "Wasser schadet niemandem");
        assertFalse(gegossen(draussen, davor, Material.LAVA_BUCKET));
        assertFalse(gegossen(team, davor, Material.LAVA_BUCKET));

        assertTrue(gezuendet(drin, davor));
        assertFalse(gezuendet(draussen, davor));
        assertTrue(gezuendet(null, block(welt, 7, 65, 7)), "ohne Spieler wie bisher");
        assertFalse(gezuendet(null, davor));

        assertEquals(Event.Result.DENY, geklickt(drin, Material.RED_BED));
        assertEquals(Event.Result.DENY, geklickt(drin, Material.RESPAWN_ANCHOR));
        assertEquals(Event.Result.ALLOW, geklickt(drin, Material.CHEST));
        assertEquals(Event.Result.ALLOW, geklickt(draussen, Material.RED_BED));
    }

    @Test
    @DisplayName("Zielwahl: wer im Haus steht, wird nicht gejagt")
    void zielwahl() {
        Zombie zombie = wesen(Zombie.class, welt, 41, 65, 9.5);
        var drin = new EntityTargetEvent(zombie, wesen(Player.class, welt, 7.5, 65, 9.5),
                EntityTargetEvent.TargetReason.CLOSEST_PLAYER);
        schutz.beimZielen(drin);
        assertTrue(drin.isCancelled());
        var draussen = new EntityTargetEvent(zombie, wesen(Player.class, welt, 40, 65, 9.5),
                EntityTargetEvent.TargetReason.CLOSEST_PLAYER);
        schutz.beimZielen(draussen);
        assertFalse(draussen.isCancelled());
    }

    @Test
    @DisplayName("Der Schutz steht als ERSTES Glied der Ortsregelkette")
    void erstesGlied() {
        String plugin = Quellen.text(Quellen.ordner().resolve("FreimarkenPlugin.java"));
        int kette = plugin.indexOf("Schutzwache.Ortsregel.nacheinander(");
        String danach = plugin.substring(kette + "Schutzwache.Ortsregel.nacheinander(".length())
                .strip();
        assertTrue(danach.startsWith("Schutzwache.Ortsregel.spaet(() -> ankunftsschutz)"),
                danach.substring(0, 80));
    }
}
