package de.freimarken.paper;

import de.freimarken.kern.Quader;
import java.util.Collection;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.event.world.EntitiesLoadEvent;

/**
 * Wo von selbst kein Wesen erscheint [Nutzer 23.12.2026]: auf den Ankunftsfeldern von
 * Hafenwerder, Wolkenwerder und den Freistaedten, und in jeder Welt, deren Spielregel
 * {@code spawn_mobs} unter {@code weltschutz.spielregeln} auf false steht (die Markstadt).
 *
 * <p>Nur was VON SELBST kommt. Zucht, Spawn-Ei, Spawner, Befehl und Plugin gehen weiter -
 * wer Tiere auf seine Parzelle holt, behaelt sie.
 *
 * <p>Neben der Spielregel, weil sie nicht alles haelt: Katzen, Haendler und das, was beim
 * Erzeugen eines Chunks entsteht, laufen in Minecraft an eigenen Zweigen.
 */
final class Wesenruhe implements Listener {

    /** Was ohne Zutun eines Spielers geschieht. */
    private static final Set<SpawnReason> VON_SELBST = EnumSet.of(SpawnReason.NATURAL,
            SpawnReason.CHUNK_GEN, SpawnReason.PATROL, SpawnReason.VILLAGE_INVASION,
            SpawnReason.REINFORCEMENTS, SpawnReason.JOCKEY, SpawnReason.MOUNT,
            SpawnReason.LIGHTNING, SpawnReason.TRAP, SpawnReason.NETHER_PORTAL);

    private final Map<World, Quader> felder;
    private final Predicate<World> ruhig;

    /**
     * @param felder je Welt das Ankunftsfeld
     * @param ruhig  ob in der ganzen Welt nichts erscheint - beim Ereignis gefragt, damit
     *               ein Neuladen wirkt
     */
    Wesenruhe(Map<World, Quader> felder, Predicate<World> ruhig) {
        this.felder = Map.copyOf(felder);
        this.ruhig = ruhig;
    }

    /** Ob an dieser Stelle von selbst nichts erscheint. */
    boolean gilt(World welt, double x, double z) {
        Quader feld = felder.get(welt);
        return feld != null && feld.enthaelt(Location.locToBlock(x), 0,
                Location.locToBlock(z)) || ruhig.test(welt);
    }

    private boolean gilt(Entity wesen) {
        return gilt(wesen.getWorld(), wesen.getX(), wesen.getZ());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void beimErscheinen(CreatureSpawnEvent ereignis) {
        if (VON_SELBST.contains(ereignis.getSpawnReason()) && gilt(ereignis.getEntity())) {
            ereignis.setCancelled(true);
        }
    }

    /** Monster aus der Zeit davor - sie stehen in den gespeicherten Chunks. */
    @EventHandler
    public void beimLaden(EntitiesLoadEvent ereignis) {
        raeume(ereignis.getEntities());
    }

    /** Einmal beim Start: Was jetzt schon geladen ist, meldet kein Ereignis mehr. */
    void raeumeGeladenes(Collection<World> welten) {
        for (World welt : welten) {
            if (felder.containsKey(welt) || ruhig.test(welt)) {
                raeume(welt.getEntities());
            }
        }
    }

    /** Der langsame Takt: was auf ein besuchtes Ankunftsfeld gelaufen oder geschwommen ist. */
    void takt() {
        felder.forEach((welt, feld) -> {
            for (Player spieler : welt.getPlayers()) {
                if (gilt(spieler)) {
                    raeume(welt.getEntitiesByClass(Mob.class));
                    return;
                }
            }
        });
    }

    private void raeume(Collection<? extends Entity> wesen) {
        for (Entity eines : wesen) {
            if (eines instanceof Mob mob && Ankunftsschutz.darfWeg(mob) && gilt(mob)) {
                mob.remove();
            }
        }
    }
}
