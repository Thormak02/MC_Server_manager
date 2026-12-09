package de.freimarken.paper;

import de.freimarken.kern.Grenzen;
import de.freimarken.kern.Rutensuche;
import de.freimarken.kern.Werkzeugart;
import de.freimarken.kern.Werkzeugbuch;
import de.freimarken.kern.Werkzeugwerte;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

/**
 * Die Funktionen der Spezialwerkzeuge [08.12.2026, E3, J6] - Wuenschelrute, Vermesserstab
 * und der Klick der Laterne; ihr Licht und der Sammelbeutel haben eigene Klassen
 * ({@link Laterne}, {@link Sammelbeutel}).
 *
 * <p><b>EIN Tor</b>: Jede Wirkung geht durch {@link Werkzeugbuch#nutze} - gueltig (eigen,
 * nicht erloschen), nicht stumpf, Abnutzung in der Ablage, DANN wirken. Die Marke kommt aus
 * dem Stapel der Hand, die geklickt hat - Haupt- ODER Nebenhand.
 *
 * <p><b>Wuenschelrute</b>: Rechtsklick -> naechstes Erz der Liste im Radius, nur auf Grund,
 * auf dem der Spieler handeln darf, und nie ein gesetzter Block - DIESELBE Frage wie der
 * Erzspuersinn ({@code darf}, {@code gesetzt} aus FreimarkenPlugin). Nur in den
 * Verdienstwelten ausserhalb des Stadtfriedens (also nie in Altfurt) - dieselbe Lage wie die
 * Berufsfaehigkeiten. Ausschlag als Partikelstrahl NUR fuer ihn, Staerke in drei Stufen
 * (Partikelart), keine Koordinaten. Abnutzung nur bei einem Ausschlag; ohne Treffer ein
 * Rauchwoelkchen.
 */
final class Werkzeughand implements Listener {

    /** Ob der Spieler in seiner Welt suchen darf (Verdienstwelt, kein Stadtfrieden). */
    private final Predicate<Player> weltErlaubt;
    private final BiPredicate<Player, Location> darf;
    private final Predicate<org.bukkit.block.Block> gesetzt;
    private final Supplier<Werkzeugbuch> buch;
    private final LongSupplier uhr;
    private final Map<UUID, Long> pauseBis = new HashMap<>();
    /** Vermesserstab: Grenzfrage, Satzquelle, Planer und der laufende Rahmen je Spieler. */
    private Function<Location, Optional<Grenzen.Grenze>> grenzen;
    private Supplier<Sprache> sprache;
    private Plugin plugin;
    private final Map<UUID, BukkitTask> rahmen = new HashMap<>();
    private final Map<UUID, Long> messpauseBis = new HashMap<>();
    /** Die Laterne - ihr Klick (Wegweisung) kommt ueber diese Hand herein. */
    private Laterne laterne;

    /**
     * Rahmen und Messpause aus {@code spezialwerkzeuge.vermesserstab} [08.12.2026, F5] -
     * ohne Werkzeugbuch die Vorgabe.
     */
    private Werkzeugwerte.Rahmen rahmenwerte() {
        Werkzeugbuch b = buch.get();
        return b == null ? Werkzeugwerte.Rahmen.VORGABE : b.werte().rahmen();
    }

    Werkzeughand(Predicate<Player> weltErlaubt, BiPredicate<Player, Location> darf,
                 Predicate<org.bukkit.block.Block> gesetzt, Supplier<Werkzeugbuch> buch,
                 LongSupplier uhr) {
        this.weltErlaubt = weltErlaubt;
        this.darf = darf;
        this.gesetzt = gesetzt;
        this.buch = buch;
        this.uhr = uhr;
    }

    /** Den Vermesserstab anschliessen - ohne ihn tut er nichts. */
    void setzeVermesser(Plugin plugin, Function<Location, Optional<Grenzen.Grenze>> grenzen,
                        Supplier<Sprache> sprache) {
        this.plugin = plugin;
        this.grenzen = grenzen;
        this.sprache = sprache;
    }

    /** Die Laterne anschliessen (Wegweisung per Schleichen + Rechtsklick). */
    void setzeLaterne(Laterne laterne) {
        this.laterne = laterne;
    }

    /** Die Marke eines Stapels - oder {@code null}. */
    static Werkzeugbuch.Marke marke(ItemStack stapel) {
        if (stapel == null || stapel.isEmpty() || !stapel.hasItemMeta()) {
            return null;
        }
        ItemMeta bauplan = stapel.getItemMeta();
        return bauplan == null ? null : Werkzeugbuch.Marke.lies(bauplan
                .getPersistentDataContainer().get(SchmiedBefehle.WERKZEUGMARKE,
                        PersistentDataType.STRING));
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void beimRechtsklick(PlayerInteractEvent ereignis) {
        if (ereignis.getAction() != Action.RIGHT_CLICK_AIR
                && ereignis.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Werkzeugbuch.Marke m = marke(ereignis.getItem());
        if (m == null) {
            return;
        }
        switch (m.art()) {
            case VERMESSERSTAB -> {
                vermesse(ereignis, m);
                return;
            }
            case LATERNE -> {
                if (laterne != null) {
                    laterne.beimKlick(ereignis, m);
                }
                return;
            }
            case WUENSCHELRUTE -> {
            }
            default -> {
                return;
            }
        }
        Werkzeugbuch b = buch.get();
        if (b == null) {
            return;
        }
        Player wer = ereignis.getPlayer();
        long jetzt = uhr.getAsLong();
        Long bis = pauseBis.get(wer.getUniqueId());
        if (bis != null && jetzt < bis) {
            return;
        }
        if (b.pruefe(wer.getUniqueId(), m) != Werkzeugbuch.Gueltigkeit.GUELTIG
                || !weltErlaubt.test(wer)) {
            return;
        }
        Werkzeugwerte.Rute r = b.werte().rute();
        pauseBis.put(wer.getUniqueId(), jetzt + r.pauseMs());
        if (pauseBis.size() > 500) {
            pauseBis.values().removeIf(x -> x <= jetzt);
        }
        Location hier = wer.getLocation();
        World welt = wer.getWorld();
        Rutensuche.Treffer t = Rutensuche.suche(new Schnappschuesse(welt, r.erze()),
                hier.getBlockX(), hier.getBlockY(), hier.getBlockZ(), r.radius(),
                r.hoechstens(), welt.getMinHeight(), welt.getMaxHeight(),
                new HashSet<>(r.erze()), (x, y, z) -> {
                    org.bukkit.block.Block block = welt.getBlockAt(x, y, z);
                    return !gesetzt.test(block) && darf.test(wer, block.getLocation());
                });
        Location auge = wer.getEyeLocation();
        if (t == null) {
            wer.spawnParticle(Particle.SMOKE, auge.add(auge.getDirection().multiply(0.8)), 6,
                    0.1, 0.1, 0.1, 0.0);
            return;
        }
        // Erst abnutzen, dann wirken - stumpf oder eben ersetzt: nichts (stumpf mit Satz).
        if (!genutzt(wer, b.nutze(wer.getUniqueId(), m, 1))) {
            return;
        }
        Particle art = switch (t.staerke()) {
            case STARK -> Particle.FLAME;
            case MITTEL -> Particle.ENCHANT;
            case SCHWACH -> Particle.SMOKE;
        };
        Vector richtung = new Vector(t.x() + 0.5 - auge.getX(), t.y() + 0.5 - auge.getY(),
                t.z() + 0.5 - auge.getZ()).normalize();
        for (int i = 1; i <= 10; i++) {
            wer.spawnParticle(art, auge.clone().add(richtung.clone().multiply(0.4 * i)), 2,
                    0.02, 0.02, 0.02, 0.0);
        }
    }

    /**
     * Vermesserstab: Rechtsklick auf einen Block -> die Grenze des Grundes dort als
     * Partikelrahmen NUR fuer ihn ({@code rahmen-sekunden}) und wem er gehoert (oder
     * dass er frei ist) im Handbalken - dieselben Saetze wie die Schutzwache. Liest nur;
     * darf darum ueberall, auch in Altfurt (Ladeneinheiten). Abnutzung nur bei einem
     * Treffer, durch das EINE Tor.
     */
    private void vermesse(PlayerInteractEvent ereignis, Werkzeugbuch.Marke m) {
        Werkzeugbuch b = buch.get();
        if (ereignis.getAction() != Action.RIGHT_CLICK_BLOCK || ereignis.getClickedBlock() == null
                || b == null || grenzen == null || plugin == null) {
            return;
        }
        Player wer = ereignis.getPlayer();
        long jetzt = uhr.getAsLong();
        Long bis = messpauseBis.get(wer.getUniqueId());
        if (bis != null && jetzt < bis) {
            return;
        }
        messpauseBis.put(wer.getUniqueId(), jetzt + rahmenwerte().pauseSekunden() * 1_000L);
        if (messpauseBis.size() > 500) {
            messpauseBis.values().removeIf(x -> x <= jetzt);
        }
        if (b.pruefe(wer.getUniqueId(), m) != Werkzeugbuch.Gueltigkeit.GUELTIG) {
            return;
        }
        Location ort = ereignis.getClickedBlock().getLocation();
        Optional<Grenzen.Grenze> g;
        try {
            g = grenzen.apply(ort);
        } catch (RuntimeException stoerung) {
            return;
        }
        if (g.isEmpty()) {
            Location auge = wer.getEyeLocation();
            wer.spawnParticle(Particle.SMOKE, auge.add(auge.getDirection().multiply(0.8)), 6,
                    0.1, 0.1, 0.1, 0.0);
            return;
        }
        // Erst abnutzen, dann wirken - stumpf oder eben ersetzt: nichts (stumpf mit Satz).
        if (!genutzt(wer, b.nutze(wer.getUniqueId(), m, 1))) {
            return;
        }
        Grenzen.Grenze grenze = g.get();
        Sprache s = sprache == null ? null : sprache.get();
        if (s != null) {
            wer.sendActionBar(auskunft(s, grenze));
        }
        zeigeRahmen(wer, grenze, ort.getBlockY() + 1);
    }

    /**
     * Ob die Nutzung wirken darf; bei STUMPF sagt die Balkenzeile warum [08.12.2026, F4] -
     * sonst stuende ein stummes Werkzeug in der Hand.
     */
    private boolean genutzt(Player wer, Werkzeugbuch.Nutzung n) {
        if (n == Werkzeugbuch.Nutzung.GENUTZT) {
            return true;
        }
        if (n == Werkzeugbuch.Nutzung.STUMPF) {
            sagStumpf(wer, sprache);
        }
        return false;
    }

    /**
     * Die EINE Stelle, die den Stumpf-Satz als Balkenzeile sendet - auch fuer Laterne und
     * Sammelbeutel [08.12.2026, F5]. Ohne Sprache still.
     */
    static void sagStumpf(Player wer, Supplier<Sprache> sprache) {
        Sprache s = sprache == null ? null : sprache.get();
        if (s != null) {
            wer.sendActionBar(stumpfZeile(s));
        }
    }

    /**
     * Ob der Stumpf-Satz bei einer DAUERNUTZUNG (Lichttakt, Beutel je Block) jetzt kommt
     * [08.12.2026, F5]: bei STUMPF einmal je Spieler und Stumpf-Zustand; GENUTZT (repariert)
     * nimmt den Merker zurueck, UNGUELTIG (Stoerung, fremd, erloschen) laesst ihn stehen und
     * sagt nichts.
     */
    static boolean stumpfEinmal(Set<UUID> gesagt, UUID wer, Werkzeugbuch.Nutzung n) {
        if (n == Werkzeugbuch.Nutzung.STUMPF) {
            return gesagt.add(wer);
        }
        if (n == Werkzeugbuch.Nutzung.GENUTZT) {
            gesagt.remove(wer);
        }
        return false;
    }

    /** Die Balkenzeile fuer ein stumpfes Werkzeug. */
    static net.kyori.adventure.text.Component stumpfZeile(Sprache s) {
        return s.eineZeile(SchmiedSatz.WZ_STUMPF, Einsatz.keine());
    }

    /** Was der Stab ueber den Grund sagt - die Saetze der Schutzwache. */
    static net.kyori.adventure.text.Component auskunft(Sprache s, Grenzen.Grenze g) {
        String wem = g.frei() ? null : Spielername.von(g.besitzer());
        return switch (g.art()) {
            case PARZELLE -> g.frei() ? Schutztext.parzelleFreiBalken(s)
                    : Schutztext.fremdeParzelleBalken(s, wem);
            case STADT -> Schutztext.fremdeStadtBalken(s, g.name() == null ? "" : g.name(),
                    g.frei() ? "" : wem);
            case GRUNDSTUECK -> Schutztext.fremdesGrundstueckBalken(s, g.frei() ? "" : wem);
            case INSEL -> g.frei() ? s.eineZeile(WacheSatz.SCHUTZ_INSEL_FREI, Einsatz.keine())
                    : s.eineZeile(WacheSatz.SCHUTZ_FREMDE_INSEL, Einsatz.von("eigentuemer", wem));
            case WOLKE -> g.frei() ? s.eineZeile(WacheSatz.SCHUTZ_WOLKE_FREI, Einsatz.keine())
                    : s.eineZeile(WacheSatz.SCHUTZ_FREMDE_INSEL, Einsatz.von("eigentuemer", wem));
            case LADEN -> g.frei() ? Schutztext.ladenFreiBalken(s)
                    : Schutztext.fremderLadenBalken(s, g.name(), wem);
        };
    }

    /** Der Rahmen: je Sekunde neu gezeichnet, nur beim Spieler, ein Rahmen je Spieler. */
    private void zeigeRahmen(Player wer, Grenzen.Grenze g, int hoehe) {
        BukkitTask alt = rahmen.remove(wer.getUniqueId());
        if (alt != null) {
            alt.cancel();
        }
        UUID id = wer.getUniqueId();
        Werkzeugwerte.Rahmen r = rahmenwerte();
        int[] runden = {0};
        BukkitTask[] selbst = new BukkitTask[1];
        selbst[0] = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            Player p = plugin.getServer().getPlayer(id);
            if (p == null || !p.isOnline() || ++runden[0] > r.sekunden()) {
                selbst[0].cancel();
                rahmen.remove(id, selbst[0]);
                return;
            }
            zeichne(p, g, hoehe, r.punkteJeSeite());
        }, 0L, 20L);
        rahmen.put(id, selbst[0]);
    }

    private static void zeichne(Player p, Grenzen.Grenze g, int hoehe, int punkteJeSeite) {
        World w = p.getWorld();
        int sx = Grenzen.schritt(g.vonX(), g.bisX(), punkteJeSeite);
        int sz = Grenzen.schritt(g.vonZ(), g.bisZ(), punkteJeSeite);
        for (int x = g.vonX(); x <= g.bisX() + 1; x += sx) {
            int xx = Math.min(x, g.bisX() + 1);
            p.spawnParticle(Particle.HAPPY_VILLAGER, new Location(w, xx, hoehe, g.vonZ()), 1);
            p.spawnParticle(Particle.HAPPY_VILLAGER, new Location(w, xx, hoehe, g.bisZ() + 1), 1);
        }
        for (int z = g.vonZ(); z <= g.bisZ() + 1; z += sz) {
            int zz = Math.min(z, g.bisZ() + 1);
            p.spawnParticle(Particle.HAPPY_VILLAGER, new Location(w, g.vonX(), hoehe, zz), 1);
            p.spawnParticle(Particle.HAPPY_VILLAGER, new Location(w, g.bisX() + 1, hoehe, zz), 1);
        }
    }

    /**
     * Die Blocknaht ueber Chunk-Schnappschuesse: nur GELADENE Chunks, und ein Chunk ohne
     * eines der Erze ({@code ChunkSnapshot.contains}) wird gar nicht erst gelesen.
     */
    private static final class Schnappschuesse implements Rutensuche.Bloecke {
        private final World welt;
        private final Set<BlockData> erze = new HashSet<>();
        private final Map<Long, ChunkSnapshot> chunks = new HashMap<>();

        Schnappschuesse(World welt, java.util.List<String> namen) {
            this.welt = welt;
            for (String n : namen) {
                Material mat = Material.matchMaterial(n);
                if (mat != null && mat.isBlock()) {
                    erze.add(mat.createBlockData());
                }
            }
        }

        @Override
        public String material(int x, int y, int z) {
            int cx = x >> 4;
            int cz = z >> 4;
            long schluessel = ((long) cx << 32) ^ (cz & 0xffffffffL);
            ChunkSnapshot s;
            if (chunks.containsKey(schluessel)) {
                s = chunks.get(schluessel);
            } else {
                s = null;
                if (welt.isChunkLoaded(cx, cz)) {
                    ChunkSnapshot frisch = welt.getChunkAt(cx, cz).getChunkSnapshot(false,
                            false, false);
                    for (BlockData d : erze) {
                        if (frisch.contains(d)) {
                            s = frisch;
                            break;
                        }
                    }
                }
                chunks.put(schluessel, s);
            }
            return s == null ? null : s.getBlockType(x & 15, y, z & 15).name()
                    .toLowerCase(java.util.Locale.ROOT);
        }
    }
}
