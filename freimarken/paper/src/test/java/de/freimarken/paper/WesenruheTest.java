package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Quader;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.entity.Cow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Keine wilden Wesen auf den Ankunftsfeldern und in der Markstadt [23.12.2026]. */
class WesenruheTest {

    private final List<Entity> entfernt = new ArrayList<>();
    private final Map<String, Object> hafen = new HashMap<>();
    private final World hafenwerder = attrappe(World.class, hafen);
    private final World markstadt = attrappe(World.class, Map.of());
    private final World kornmark = attrappe(World.class, Map.of());
    private final Quader feld = Ankunftshaus.feld(Ankunftshaus.Lage.INSEL, null).orElseThrow();
    private final Wesenruhe ruhe = new Wesenruhe(Map.of(hafenwerder, feld),
            welt -> welt == markstadt);

    @SuppressWarnings("unchecked")
    private <T> T attrappe(Class<T> art, Map<String, Object> antworten) {
        return (T) Proxy.newProxyInstance(WesenruheTest.class.getClassLoader(),
                new Class<?>[] {art}, (eigen, m, a) -> switch (m.getName()) {
                    case "hashCode" -> System.identityHashCode(eigen);
                    case "equals" -> eigen == a[0];
                    case "toString" -> art.getSimpleName();
                    case "remove" -> {
                        entfernt.add((Entity) eigen);
                        yield null;
                    }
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

    private <T extends Entity> T wesen(Class<T> art, World welt, double x, double z) {
        return attrappe(art, Map.of("getWorld", welt, "getX", x, "getY", 70.0, "getZ", z,
                "getScoreboardTags", java.util.Set.of(), "getPersistentDataContainer",
                attrappe(org.bukkit.persistence.PersistentDataContainer.class,
                        Map.of("isEmpty", true, "getKeys", java.util.Set.of()))));
    }

    private boolean faellt(LivingEntity wesen, SpawnReason grund) {
        var ereignis = new CreatureSpawnEvent(wesen, grund);
        ruhe.beimErscheinen(ereignis);
        return ereignis.isCancelled();
    }

    @Test
    @DisplayName("Hafenwerder: auf der Ankunftsinsel erscheint nichts, einen Block daneben schon")
    void ankunftsfeld() {
        double rand = feld.bisX() + 0.9;
        assertTrue(faellt(wesen(Zombie.class, hafenwerder, feld.vonX(), feld.vonZ()),
                SpawnReason.NATURAL));
        assertTrue(faellt(wesen(Zombie.class, hafenwerder, rand, rand), SpawnReason.NATURAL));
        assertTrue(faellt(wesen(Cow.class, hafenwerder, rand, rand), SpawnReason.CHUNK_GEN));
        assertFalse(faellt(wesen(Zombie.class, hafenwerder, rand + 1, rand),
                SpawnReason.NATURAL), "die naechste Insel");
        assertFalse(faellt(wesen(Zombie.class, hafenwerder, feld.vonX() - 0.1, 0),
                SpawnReason.NATURAL));
        assertFalse(faellt(wesen(Zombie.class, kornmark, 0, 0), SpawnReason.NATURAL));
    }

    @Test
    @DisplayName("Markstadt: ueberall Ruhe - aber Zucht, Spawn-Ei, Spawner und Plugin gehen")
    void markstadtGanz() {
        for (SpawnReason grund : List.of(SpawnReason.NATURAL, SpawnReason.CHUNK_GEN,
                SpawnReason.PATROL, SpawnReason.VILLAGE_INVASION)) {
            assertTrue(faellt(wesen(Zombie.class, markstadt, 9_000, -9_000), grund),
                    grund.name());
        }
        for (SpawnReason grund : List.of(SpawnReason.BREEDING, SpawnReason.SPAWNER_EGG,
                SpawnReason.SPAWNER, SpawnReason.CUSTOM, SpawnReason.COMMAND, SpawnReason.EGG,
                SpawnReason.BUILD_IRONGOLEM, SpawnReason.CURED, SpawnReason.BUCKET)) {
            assertFalse(faellt(wesen(Cow.class, markstadt, 5, 5), grund), grund.name());
        }
    }

    @Test
    @DisplayName("Altbestand: beim Laden verschwindet das wilde Monster, das Tier bleibt")
    void altbestand() {
        Zombie drin = wesen(Zombie.class, markstadt, 5, 5);
        Zombie woanders = wesen(Zombie.class, kornmark, 5, 5);
        Cow kuh = wesen(Cow.class, markstadt, 6, 5);
        ruhe.beimLaden(new EntitiesLoadEvent(attrappe(Chunk.class, Map.of("getWorld",
                markstadt)), List.of(drin, kuh, woanders)));
        assertEquals(List.of(drin), entfernt);
    }

    @Test
    @DisplayName("Takt: was auf ein besuchtes Ankunftsfeld laeuft, geht - ohne Besucher nichts")
    void takt() {
        Zombie drin = wesen(Zombie.class, hafenwerder, 10, 10);
        Zombie draussen = wesen(Zombie.class, hafenwerder, feld.bisX() + 5, 10);
        Collection<Zombie> alle = List.of(drin, draussen);
        hafen.put("getEntitiesByClass", alle);
        hafen.put("getPlayers", List.of(wesen(Player.class, hafenwerder, 5_000, 0)));
        ruhe.takt();
        assertEquals(List.of(), entfernt);
        hafen.put("getPlayers", List.of(wesen(Player.class, hafenwerder, 12, 12)));
        ruhe.takt();
        assertEquals(List.of(drin), entfernt);
    }

    @Test
    @DisplayName("Ein Ankunftsfeld haben genau die drei Felderwelten, und 0/0 liegt darin")
    void felder() {
        var wolken = de.freimarken.kern.Wolkenplan.wolkenwerder();
        for (Ankunftshaus.Lage lage : Ankunftshaus.Lage.values()) {
            var hier = Ankunftshaus.feld(lage, wolken);
            boolean soll = lage == Ankunftshaus.Lage.INSEL || lage == Ankunftshaus.Lage.WOLKE
                    || lage == Ankunftshaus.Lage.STADTFELD;
            assertEquals(soll, hier.isPresent(), lage.name());
            hier.ifPresent(q -> assertTrue(q.enthaelt(0, 0, 0) && q.enthaelt(12, 300, 12)
                    && !q.enthaelt(q.bisX() + 1, 0, 0), lage.name()));
        }
    }
}
