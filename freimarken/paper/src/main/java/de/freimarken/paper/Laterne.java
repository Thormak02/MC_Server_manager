package de.freimarken.paper;

import de.freimarken.kern.Werkzeugart;
import de.freimarken.kern.Werkzeugbuch;
import de.freimarken.kern.Werkzeugwerte;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Levelled;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

/**
 * Die Laterne des Wanderers [08.12.2026, E3, J6].
 *
 * <p><b>Licht nur beim Client</b>: Liegt sie in Haupt- oder Nebenhand, bekommt NUR ihr
 * Traeger am Kopf einen Lichtblock (Stufe 15) als Paket - und nur, wo in der Welt Luft ist.
 * Die Welt selbst aendert sich nie: kein Spawnschutz, nichts zu klauen, nichts zu
 * vervielfaeltigen. Ein EINZIGER Takt fuer alle ({@code spezialwerkzeuge.laterne.takt-ticks})
 * zieht das Licht nach
 * und setzt die alte Stelle auf das zurueck, was dort WIRKLICH steht. Jeder Weg, auf dem das
 * Licht endet (Hand gewechselt, Abmelden, Weltwechsel, Teleport, Tod), setzt zurueck.
 *
 * <p><b>Abnutzung</b>: 1 Nutzung je Leuchtminute (ein Zaehler je Spieler, der beim
 * Weglegen NICHT zurueckgeht), 5 je Wegweisung - beides durch das EINE Tor
 * {@link Werkzeugbuch#nutze}. Stumpf, erloschen oder fremd: kein Licht.
 *
 * <p><b>Wegweisung</b>: Schleichen + Rechtsklick -> {@code weg-sekunden} s ein
 * Partikelpfad nur fuer ihn zum letzten Todesort in DIESER Welt, sonst zum ersten
 * Heimatpunkt in dieser Welt. Kein Ziel: ein Rauchwoelkchen, keine Abnutzung.
 */
final class Laterne implements Listener, Runnable {

    /**
     * Takt, Wegweisung und Lichtstufe aus {@code spezialwerkzeuge.laterne} [08.12.2026, F5] -
     * ohne Werkzeugbuch die Vorgabe.
     */
    private Werkzeugwerte.Licht lichtwerte() {
        Werkzeugbuch b = buch.get();
        return b == null ? Werkzeugwerte.Licht.VORGABE : b.werte().licht();
    }

    /** Die Ticks seit dem Start - der Takt der Datei schneidet daraus seine Schritte. */
    private long ticks;

    private final Plugin plugin;
    private final Supplier<Werkzeugbuch> buch;
    private final Function<Player, Location> heimat;
    private final LongSupplier uhr;
    private final Map<UUID, Location> licht = new HashMap<>();
    private final Map<UUID, Integer> takte = new HashMap<>();
    private final Map<UUID, BukkitTask> wege = new HashMap<>();
    private final Map<UUID, Long> pauseBis = new HashMap<>();
    /** Wer den Stumpf-Satz im Lichttakt schon hat [F5] - faellt bei Reparatur und Abmelden. */
    private final java.util.Set<UUID> stumpfGesagt = new java.util.HashSet<>();
    /** Die Sprache fuer den Stumpf-Satz [F5] - ohne sie bleibt die Laterne still. */
    private Supplier<Sprache> sprache = () -> null;
    private BlockData lichtblock;

    Laterne(Plugin plugin, Supplier<Werkzeugbuch> buch, Function<Player, Location> heimat,
            LongSupplier uhr) {
        this.plugin = plugin;
        this.buch = buch;
        this.heimat = heimat;
        this.uhr = uhr;
    }

    /** Die Sprache fuer den Stumpf-Satz [08.12.2026, F5]. */
    void setzeSprache(Supplier<Sprache> quelle) {
        this.sprache = quelle == null ? () -> null : quelle;
    }

    /** Den EINEN Takt anwerfen. */
    void starte() {
        // Jeden Tick gerufen, gearbeitet nur je takt-ticks: Das Werkzeugbuch (und mit ihm
        // die Datei) steht erst NACH diesem Start [F5].
        plugin.getServer().getScheduler().runTaskTimer(plugin, this, 1L, 1L);
    }

    /** Die Marke einer Laterne in Haupt- oder Nebenhand - oder {@code null}. */
    static Werkzeugbuch.Marke inDerHand(Player p) {
        Werkzeugbuch.Marke m = Werkzeughand.marke(p.getInventory().getItemInMainHand());
        if (m != null && m.art() == Werkzeugart.LATERNE) {
            return m;
        }
        m = Werkzeughand.marke(p.getInventory().getItemInOffHand());
        return m != null && m.art() == Werkzeugart.LATERNE ? m : null;
    }

    /** Ob dort echtes Licht hinpasst, ohne etwas zu verdecken: nur Luft. */
    static boolean frei(Material echt) {
        return echt == Material.AIR || echt == Material.CAVE_AIR;
    }

    @Override
    public void run() {
        Werkzeugwerte.Licht w = lichtwerte();
        if (++ticks % w.taktTicks() != 0L) {
            return;
        }
        Werkzeugbuch b = buch.get();
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            Werkzeugbuch.Marke m = b == null ? null : inDerHand(p);
            if (m == null || b.pruefe(id, m) != Werkzeugbuch.Gueltigkeit.GUELTIG) {
                aus(p);
                continue;
            }
            int t = takte.merge(id, 1, Integer::sum);
            if (t >= w.takteJeMinute()) {
                takte.put(id, 0);
                Werkzeugbuch.Nutzung n = b.nutze(id, m, 1);
                if (Werkzeughand.stumpfEinmal(stumpfGesagt, id, n)) {
                    Werkzeughand.sagStumpf(p, sprache);
                }
                if (n != Werkzeugbuch.Nutzung.GENUTZT) {
                    aus(p);
                    continue;
                }
            }
            // Stumpf leuchtet nicht [F5]: pruefe() sieht die Abnutzung nicht, und bis zur
            // naechsten Leuchtminute fragt niemand die Ablage - der Merker haelt es dunkel.
            // Erst die Minute nach einer Reparatur (GENUTZT) nimmt ihn zurueck.
            if (stumpfGesagt.contains(id)) {
                aus(p);
                continue;
            }
            Location kopf = p.getEyeLocation().getBlock().getLocation();
            Location alt = licht.get(id);
            if (!frei(kopf.getBlock().getType())) {
                aus(p);
                continue;
            }
            if (alt != null && !alt.equals(kopf)) {
                zuruecksetzen(p, alt);
            }
            p.sendBlockChange(kopf, licht());
            licht.put(id, kopf);
        }
    }

    private BlockData licht() {
        if (lichtblock == null) {
            BlockData d = Material.LIGHT.createBlockData();
            if (d instanceof Levelled stufe) {
                stufe.setLevel(Math.min(lichtwerte().lichtstufe(), stufe.getMaximumLevel()));
            }
            lichtblock = d;
        }
        return lichtblock;
    }

    /** Licht weg: die alte Stelle zeigt wieder, was dort wirklich steht. */
    void aus(Player p) {
        Location alt = licht.remove(p.getUniqueId());
        if (alt != null) {
            zuruecksetzen(p, alt);
        }
    }

    private static void zuruecksetzen(Player p, Location alt) {
        if (alt.getWorld() != null && alt.getWorld().equals(p.getWorld())) {
            p.sendBlockChange(alt, alt.getBlock().getBlockData());
        }
    }

    /**
     * Beim Abschalten [08.12.2026, F3]: jedes Licht zurueck auf das, was wirklich dort steht.
     * Ueber das Ereignis und nicht in onDisable - Bukkit ruft es VOR onDisable, solange die
     * Spieler noch da sind, und der Abschaltweg bleibt unberuehrt.
     */
    @EventHandler
    public void beimAbschalten(org.bukkit.event.server.PluginDisableEvent ereignis) {
        if (ereignis.getPlugin() == plugin) {
            alleAus();
        }
    }

    /** Jedes Licht aus - paketweit fuer die Probe. */
    void alleAus() {
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            aus(p);
        }
        licht.clear();
        takte.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimAbmelden(PlayerQuitEvent ereignis) {
        UUID id = ereignis.getPlayer().getUniqueId();
        licht.remove(id);
        takte.remove(id);
        pauseBis.remove(id);
        stumpfGesagt.remove(id);
        BukkitTask weg = wege.remove(id);
        if (weg != null) {
            weg.cancel();
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimTeleport(PlayerTeleportEvent ereignis) {
        aus(ereignis.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimWeltwechsel(PlayerChangedWorldEvent ereignis) {
        // Die alte Stelle liegt in der ALTEN Welt - der Client hat sie ohnehin verworfen.
        licht.remove(ereignis.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimTod(PlayerDeathEvent ereignis) {
        aus(ereignis.getPlayer());
    }

    /** Schleichen + Rechtsklick mit der Laterne - aus {@link Werkzeughand}. */
    void beimKlick(PlayerInteractEvent ereignis, Werkzeugbuch.Marke m) {
        Player p = ereignis.getPlayer();
        Werkzeugbuch b = buch.get();
        if (!p.isSneaking() || b == null) {
            return;
        }
        UUID id = p.getUniqueId();
        long jetzt = uhr.getAsLong();
        Long bis = pauseBis.get(id);
        if (bis != null && jetzt < bis) {
            return;
        }
        // Beide Haende loesen je ein Ereignis aus - ohne Pause kostete EINE Wegweisung zwei.
        pauseBis.put(id, jetzt + 1_000L);
        if (b.pruefe(id, m) != Werkzeugbuch.Gueltigkeit.GUELTIG) {
            return;
        }
        Location ziel = ziel(p);
        if (ziel == null) {
            Location auge = p.getEyeLocation();
            p.spawnParticle(Particle.SMOKE, auge.add(auge.getDirection().multiply(0.8)), 6,
                    0.1, 0.1, 0.1, 0.0);
            return;
        }
        Werkzeugwerte.Licht w = lichtwerte();
        Werkzeugbuch.Nutzung n = b.nutze(id, m, w.wegweisungAbnutzung());
        if (n != Werkzeugbuch.Nutzung.GENUTZT) {
            // Die Wegweisung sagt es JEDES Mal - sie ist ein bewusster Klick [F5].
            if (n == Werkzeugbuch.Nutzung.STUMPF) {
                Werkzeughand.sagStumpf(p, sprache);
            }
            return;
        }
        BukkitTask alt = wege.remove(id);
        if (alt != null) {
            alt.cancel();
        }
        int[] runden = {0};
        BukkitTask[] selbst = new BukkitTask[1];
        selbst[0] = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            Player wer = plugin.getServer().getPlayer(id);
            if (wer == null || !wer.isOnline() || ++runden[0] > w.wegSekunden() * 2
                    || !ziel.getWorld().equals(wer.getWorld())) {
                selbst[0].cancel();
                wege.remove(id, selbst[0]);
                return;
            }
            zeichnePfad(wer, ziel);
        }, 0L, 10L);
        wege.put(id, selbst[0]);
    }

    /** Der letzte Todesort in dieser Welt, sonst der erste Heimatpunkt in dieser Welt. */
    private Location ziel(Player p) {
        Location tod = p.getLastDeathLocation();
        if (tod != null && tod.getWorld() != null && tod.getWorld().equals(p.getWorld())) {
            return tod;
        }
        Location heim;
        try {
            heim = heimat == null ? null : heimat.apply(p);
        } catch (RuntimeException stoerung) {
            heim = null;
        }
        return heim != null && heim.getWorld() != null && heim.getWorld().equals(p.getWorld())
                ? heim : null;
    }

    /** Ein Pfad aus Punkten vom Spieler zum Ziel - die ersten 18 Bloecke. */
    private static void zeichnePfad(Player p, Location ziel) {
        Location start = p.getLocation().add(0.0, 1.0, 0.0);
        Vector weg = ziel.toVector().add(new Vector(0.5, 0.5, 0.5)).subtract(start.toVector());
        double laenge = weg.length();
        if (laenge < 1.0) {
            p.spawnParticle(Particle.END_ROD, ziel.clone().add(0.5, 1.0, 0.5), 8, 0.2, 0.4,
                    0.2, 0.0);
            return;
        }
        Vector schritt = weg.normalize().multiply(1.5);
        int punkte = (int) Math.min(12, laenge / 1.5);
        for (int i = 1; i <= punkte; i++) {
            p.spawnParticle(Particle.END_ROD, start.clone().add(schritt.clone().multiply(i)), 1,
                    0.0, 0.0, 0.0, 0.0);
        }
    }
}
