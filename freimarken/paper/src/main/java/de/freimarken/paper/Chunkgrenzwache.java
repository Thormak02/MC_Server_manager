package de.freimarken.paper;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;
import org.bukkit.Chunk;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;

/**
 * Die Grenzen je Chunk [11.12.2026, F40]: Trichter, Beobachter, Kolben, Redstone-Bauteile
 * und lebende Wesen. Die Werte und Entscheidungen stehen in {@link Chunkgrenze}; hier wird
 * gezaehlt und abgebrochen.
 *
 * <p>Ein Block, der zu einer Gruppe gehoert, wird nach dem Setzen gezaehlt (er steht dann
 * schon in der Welt). Zaehlt die Gruppe im Chunk mehr als {@code hoechstens}, wird das
 * Setzen abgebrochen, und der Spieler liest Gruppe und Grenze. Gezaehlt wird nur, wenn der
 * gesetzte Block zu einer Gruppe gehoert - jeder andere Block kostet nichts.
 *
 * <p>Wesen: Bei den eingestellten Gruenden (Zucht, Spawn-Ei, Spawner ...) entsteht kein
 * Wesen mehr, wenn im Chunk schon {@code wesen-hoechstens} lebende Wesen stehen. Spieler
 * und Wesen des Plugins zaehlen nicht mit, und was das Plugin selbst setzt (Grund
 * {@code custom}), wird nie gesperrt.
 */
final class Chunkgrenzwache implements Listener {

    /**
     * Wohin die Wesengrenze ihren Abbruch meldet [13.12.2026, R49 Bahn D]: {@code
     * farmschutz::melde}, gesetzt bei der Anmeldung der Runde 49, geleert beim Beenden. Ohne
     * ihn bricht die Grenze wie bisher still ab.
     */
    static volatile Farmmelder vollMelder;

    private final Supplier<Chunkgrenze.Werte> werte;
    private final Supplier<Sprache> sprache;

    /** Je Werte-Stand die Materialien jeder Gruppe - einmal gerechnet, nicht je Block. */
    private volatile Chunkgrenze.Werte gerechnetFuer;
    private volatile java.util.Map<String, Set<Material>> stoffe = java.util.Map.of();

    Chunkgrenzwache(Supplier<Chunkgrenze.Werte> werte, Supplier<Sprache> sprache) {
        if (werte == null || sprache == null) {
            throw new IllegalArgumentException("Ohne Werte und Sprache zaehlt die"
                    + " Chunkgrenze nichts");
        }
        this.werte = werte;
        this.sprache = sprache;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimSetzen(BlockPlaceEvent ereignis) {
        Chunkgrenze.Werte w = werte.get();
        World welt = ereignis.getBlockPlaced().getWorld();
        if (!w.zaehlt(welt.key().asString())) {
            return;
        }
        Material art = ereignis.getBlockPlaced().getType();
        Chunkgrenze.Gruppe gruppe = w.gruppe(art.name().toLowerCase(Locale.ROOT));
        if (gruppe == null) {
            return;
        }
        int anzahl = zaehle(ereignis.getBlockPlaced().getChunk(), stoffe(w, gruppe),
                gruppe.hoechstens() + 1);
        if (Chunkgrenze.zuViele(anzahl, gruppe.hoechstens())) {
            ereignis.setCancelled(true);
            Player wer = ereignis.getPlayer();
            sprache.get().sende(wer, ChunkgrenzeSatz.ZU_VIELE, Einsatz.von("gruppe",
                    gruppe.anzeige()).mit("hoechstens", gruppe.hoechstens()));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimEntstehen(CreatureSpawnEvent ereignis) {
        Chunkgrenze.Werte w = werte.get();
        Entity neu = ereignis.getEntity();
        if (!w.zaehlt(neu.getWorld().key().asString())) {
            return;
        }
        String grund = ereignis.getSpawnReason().name().toLowerCase(Locale.ROOT);
        if (!w.wesenGruende().contains(grund)) {
            return;
        }
        int anzahl = 0;
        for (Entity da : neu.getLocation().getChunk().getEntities()) {
            if (zaehltAlsWesen(da, neu)) {
                anzahl++;
            }
        }
        if (w.wesenGesperrt(grund, anzahl)) {
            ereignis.setCancelled(true);
            // [R49 Bahn D] Die Sperre ist nicht mehr stumm: Der Farmschutz zeigt sie am Ort.
            Farmmelder melder = vollMelder;
            if (melder != null) {
                melder.melde(de.freimarken.kern.Farmregel.ENTSTEHEN, FarmwesenSatz.CHUNK_VOLL,
                        Einsatz.keine(), neu.getLocation(), null);
            }
        }
    }

    /**
     * Zaehlt {@code da} gegen die Wesengrenze? [43f-2] Lebende Wesen ohne Spieler, ohne das
     * neue selbst, ohne Wesen des Plugins - und OHNE Ruestungsstaender: Sie sind
     * {@code LivingEntity}, aber Deko (Altfurt stellt sie hin) und kein Tier, das sich
     * vermehrt; ein Chunk voller Staender sperrte sonst Zucht und Spawn-Ei.
     */
    static boolean zaehltAlsWesen(Entity da, Entity neu) {
        return da != neu && da instanceof LivingEntity && !(da instanceof Player)
                && !(da instanceof org.bukkit.entity.ArmorStand) && !vomPlugin(da);
    }

    private static boolean vomPlugin(Entity wesen) {
        Set<String> raeume = new HashSet<>();
        for (org.bukkit.NamespacedKey k : wesen.getPersistentDataContainer().getKeys()) {
            raeume.add(k.getNamespace());
        }
        return Strukturgriff.vomPlugin(wesen.getScoreboardTags(), raeume);
    }

    private Set<Material> stoffe(Chunkgrenze.Werte w, Chunkgrenze.Gruppe gruppe) {
        if (gerechnetFuer != w) {
            java.util.Map<String, Set<Material>> neu = new java.util.HashMap<>();
            for (Chunkgrenze.Gruppe g : w.gruppen()) {
                Set<Material> menge = EnumSet.noneOf(Material.class);
                for (String name : g.arten()) {
                    Material m = Material.matchMaterial(name);
                    if (m != null) {
                        menge.add(m);
                    }
                }
                neu.put(g.schluessel(), menge);
            }
            stoffe = neu;
            gerechnetFuer = w;
        }
        return stoffe.getOrDefault(gruppe.schluessel(), Set.of());
    }

    /**
     * Zaehlt die Bloecke dieser Arten im Chunk - leere Abschnitte werden uebersprungen, und
     * bei {@code genug} wird aufgehoert: mehr braucht die Frage nicht.
     */
    private static int zaehle(Chunk chunk, Set<Material> arten, int genug) {
        if (arten.isEmpty()) {
            return 0;
        }
        World welt = chunk.getWorld();
        return zaehle(chunk.getChunkSnapshot(false, false, false), welt.getMinHeight(),
                welt.getMaxHeight(), arten, genug);
    }

    /** Das Zaehlen selbst, auf einem Abbild des Chunks - ohne Server pruefbar. */
    static int zaehle(ChunkSnapshot bild, int unten, int oben, Set<Material> arten,
            int genug) {
        if (arten.isEmpty()) {
            return 0;
        }
        int anzahl = 0;
        for (int abschnitt = unten; abschnitt < oben; abschnitt += 16) {
            if (bild.isSectionEmpty((abschnitt - unten) >> 4)) {
                continue;
            }
            for (int y = abschnitt; y < abschnitt + 16 && y < oben; y++) {
                for (int x = 0; x < 16; x++) {
                    for (int z = 0; z < 16; z++) {
                        if (arten.contains(bild.getBlockType(x, y, z)) && ++anzahl >= genug) {
                            return anzahl;
                        }
                    }
                }
            }
        }
        return anzahl;
    }
}
