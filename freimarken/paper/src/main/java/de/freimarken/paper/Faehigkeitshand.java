package de.freimarken.paper;

import de.freimarken.kern.Faehigkeitsart;
import de.freimarken.kern.Faehigkeitsregel;
import de.freimarken.kern.Faehigkeitswerte;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

/**
 * Die Bukkit-Seite der Faehigkeiten [08.12.2026, E2, J2] - Merker im Spieler-PDC und die
 * vier gebauten Wirkungen. Keine Entscheidung hier; die faellt in {@link Faehigkeitsregel}.
 */
final class Faehigkeitshand implements Faehigkeiten.Hand, Listener {

    private final Plugin plugin;
    private final Function<Player, Faehigkeitsregel.Lage> lage;
    /** Ob ein Block gesetzt wurde (Blockmarke) - gesetzte Erze leuchten nicht. */
    private final Predicate<Block> gesetzt;
    /** Je Spieler: welches Wesen ihm beim Toeten Lohn zahlt. */
    private final Function<Player, Predicate<LivingEntity>> beute;
    /**
     * Ob er an diesem Ort BAUEN duerfte - dieselbe Frage wie die Schutzwache. Erzspuersinn
     * und Faehrte ueberspringen fremde Orte: Was er dort nicht abbauen oder erlegen darf,
     * zeigen sie ihm auch nicht.
     */
    private final java.util.function.BiPredicate<Player, Location> darf;
    /** Der EINE Wachstumsschub - Giesskanne und Erntesegen. */
    private final Wachstum wachstum;
    /** Grubenlicht, Kraftschlag, Tiefseefang, Messband [J4]. */
    private final Faehigkeitswirkung wirkung;
    private final NamespacedKey glueck;
    private final NamespacedKey leuchte;
    private final Map<UUID, List<Entity>> leuchten = new ConcurrentHashMap<>();
    private final Map<UUID, BukkitTask> faehrten = new ConcurrentHashMap<>();

    Faehigkeitshand(Plugin plugin, Function<Player, Faehigkeitsregel.Lage> lage,
                    Predicate<Block> gesetzt, Function<Player, Predicate<LivingEntity>> beute,
                    java.util.function.BiPredicate<Player, Location> darf) {
        this.plugin = plugin;
        this.lage = lage;
        this.gesetzt = gesetzt;
        this.beute = beute;
        this.darf = darf;
        this.wachstum = new Wachstum(darf, ereignis -> {
            plugin.getServer().getPluginManager().callEvent(ereignis);
            return !ereignis.isCancelled();
        });
        this.wirkung = new Faehigkeitswirkung(plugin, darf);
        this.glueck = new NamespacedKey(plugin, "faehigkeit-glueck");
        this.leuchte = new NamespacedKey(plugin, "faehigkeit-leuchte");
    }

    private NamespacedKey abkling(Faehigkeitsart art) {
        return new NamespacedKey(plugin, "abklingzeit-" + art.schluessel());
    }

    @Override
    public Instant bereitAb(Player wer, Faehigkeitsart art) {
        Long ms = wer.getPersistentDataContainer().get(abkling(art), PersistentDataType.LONG);
        return ms == null ? null : Instant.ofEpochMilli(ms);
    }

    @Override
    public void merkeBereitAb(Player wer, Faehigkeitsart art, Instant ab) {
        wer.getPersistentDataContainer().set(abkling(art), PersistentDataType.LONG,
                ab.toEpochMilli());
    }

    @Override
    public Faehigkeitsregel.Lage lage(Player wer) {
        return lage.apply(wer);
    }

    @Override
    public void spaeter(Runnable was, long ticks) {
        plugin.getServer().getScheduler().runTaskLater(plugin, was, Math.max(1L, ticks));
    }

    @Override
    public void starte(Player wer, Faehigkeitsart art, Faehigkeitswerte.Einstellung e) {
        switch (art) {
            case ERZSPUERSINN -> erzspuersinn(wer, e);
            case FAEHRTE -> faehrte(wer, e);
            case GLUECKSKOEDER -> {
                // Ein EIGENER Modifikator auf dem Glueck, kein Trank: So nimmt das Ende nur
                // unseren weg, und ein Glueckstrank des Spielers bleibt. Fluechtig - ein
                // Absturz hinterlaesst nichts. glueck = Stufe des alten Tranks (+1 je Stufe).
                AttributeInstance a = wer.getAttribute(Attribute.LUCK);
                if (a != null) {
                    a.removeModifier(glueck);
                    a.addTransientModifier(new AttributeModifier(glueck, e.zahl("glueck"),
                            AttributeModifier.Operation.ADD_NUMBER));
                }
            }
            case GRUBENLICHT, MESSBAND, LOCKRUF, FELDWERKBANK -> wirkung.starte(wer, art, e);
            case GERUEST -> {
                Geruestwache g = geruest;
                if (g != null) {
                    g.gib(wer, e);
                }
            }
            case GIESSKANNE, ERNTESEGEN -> {
                // Mitte: der Block, auf den er schaut - sonst sein Standblock.
                Block ziel = wer.getTargetBlockExact(e.zahl("reichweite"));
                wachstum.schub(wer, ziel != null ? ziel.getLocation() : wer.getLocation(),
                        e.zahl("radius"), e.zahl("stufen"), e.liste());
            }
            default -> {
                // Schnellbiss wirkt beim Auswerfen (Faehigkeitswache), der Massenabbau beim
                // Abbauen (Kettenabbau), Kraftschlag und Tiefseefang am Ereignis
                // (Faehigkeitswirkung); die anderen sind nicht gebaut und kommen nie hier
                // an (Faehigkeitsregel).
            }
        }
    }

    /** Der Kettenabbau [J3] - sein Lauf endet mit der Wirkung. */
    private volatile Kettenabbau kette;

    /** Die Faehigkeiten - fuer die Frage "wirkt sie?" am Ort der Wirkung (Saubere Beute). */
    private volatile Faehigkeiten faehigkeiten;

    /** Setzt die Faehigkeiten - einmal beim Start. */
    void setzeFaehigkeiten(Faehigkeiten f) {
        this.faehigkeiten = f;
        wirkung.setzeFaehigkeiten(f);
    }

    @Override
    public BerufSatz vorab(Player wer, Faehigkeitsart art, Faehigkeitswerte.Einstellung e) {
        if (art == Faehigkeitsart.GERUEST) {
            Geruestwache g = geruest;
            return g == null ? null : g.vorab(wer);
        }
        return art == Faehigkeitsart.LOCKRUF ? wirkung.vorab(wer, e) : null;
    }

    /** Das Geruest [J4g] - Leihstapel und Register; einmal beim Start. */
    private volatile Geruestwache geruest;

    /** Setzt die Geruestwache - einmal beim Start. */
    void setzeGeruest(Geruestwache g) {
        this.geruest = g;
    }

    @Override
    public void waehle(Player wer, Faehigkeitsart art, String wahl) {
        if (art == Faehigkeitsart.FELDWERKBANK) {
            wirkung.waehle(wer, wahl);
        }
    }

    /** Ob seine Stundenmenge toeten voll ist - dann ruht die Saubere Beute. */
    private volatile Predicate<UUID> stundeVoll = wer -> false;

    /** Setzt die Frage nach der vollen Stundenmenge - einmal beim Start. */
    void setzeStundeVoll(Predicate<UUID> frage) {
        this.stundeVoll = frage == null ? wer -> false : frage;
    }

    /** Die Wirkungen mit eigenen Hoerern - beim Start angemeldet. */
    Faehigkeitswirkung wirkung() {
        return wirkung;
    }

    /**
     * Der Wurf der Reichen Beute [P44] - (Spieler, Wesen) gibt bei Treffer die Beuteliste,
     * sonst eine leere; ohne Fertigkeiten (Proben, kein Verdienst) nie.
     */
    private volatile java.util.function.BiFunction<Player, LivingEntity, List<String>>
            reicheBeute = (wer, wesen) -> List.of();

    /** Setzt den Wurf der Reichen Beute [P44] - einmal beim Start; null = nie. */
    void setzeReicheBeute(
            java.util.function.BiFunction<Player, LivingEntity, List<String>> wurf) {
        this.reicheBeute = wurf == null ? (wer, wesen) -> List.of() : wurf;
    }

    /** Welcher Zweig am Toeten wirkt [P44]. */
    enum Beutezweig { KEINER, SAUBERE_BEUTE, REICHE_BEUTE }

    /**
     * Die Zweigwahl am Toeten [P44] - EINE Stelle fuer die Riegel und den Ausschluss: volle
     * Stunde, kein Lohn fuer dieses Wesen (Spawner, Zucht, Ei, Haustier) oder fremder Grund
     * geben keinen Zweig; sonst geht eine AKTIVE Saubere Beute vor (auch wenn ihr eigener
     * Wurf dann verfehlt), und nur ohne sie wuerfelt die Reiche Beute. Nie beide - und das
     * haengt nicht an der Reihenfolge zweier Hoerer.
     */
    static Beutezweig beutezweig(boolean stundeVoll, java.util.function.BooleanSupplier zahlt,
                                 java.util.function.BooleanSupplier darfHier,
                                 boolean saubereAktiv) {
        if (stundeVoll || !zahlt.getAsBoolean() || !darfHier.getAsBoolean()) {
            return Beutezweig.KEINER;
        }
        return saubereAktiv ? Beutezweig.SAUBERE_BEUTE : Beutezweig.REICHE_BEUTE;
    }

    /**
     * Welcher Drop bei getroffener Reicher Beute ein Stueck mehr bekommt [P44] - der Wurf
     * ist schon gefallen, darum hier sicher; -1, wenn keiner der Liste mit Platz faellt.
     * Dieselbe Rechnung wie die Saubere Beute: +1, nie das Doppelte.
     */
    static int reicheBeuteZiel(List<String> drops, List<Boolean> voll, List<String> liste) {
        if (liste.isEmpty()) {
            return -1;
        }
        return de.freimarken.kern.Beuteregel.zusatz(drops, voll, new HashSet<>(liste), 0, 100);
    }

    /**
     * Saubere Beute [J4a]: Ein erlegtes Wesen, das IHM Lohn zahlt (dieselbe Frage wie die
     * Faehrte, also kein Haustier), an einem Ort, an dem er bauen darf, gibt mit Chance
     * ein Stueck mehr eines VORHANDENEN Drops der Liste und mehr Erfahrung. HIGH, damit
     * MONITOR-Hoerer die fertigen Drops sehen. Der Lohn bleibt unberuehrt.
     *
     * <p>Reiche Beute [P44]: im SELBEN Hoerer, hinter denselben Riegeln - siehe
     * {@link #beutezweig}.
     */
    @EventHandler(priority = org.bukkit.event.EventPriority.HIGH, ignoreCancelled = true)
    public void beimToeten(org.bukkit.event.entity.EntityDeathEvent ereignis) {
        Faehigkeiten f = faehigkeiten;
        LivingEntity wesen = ereignis.getEntity();
        Player wer = wesen.getKiller();
        if (wer == null) {
            return;
        }
        Beutezweig zweig = beutezweig(stundeVoll.test(wer.getUniqueId()),
                () -> beute.apply(wer).test(wesen), () -> darf.test(wer, wesen.getLocation()),
                f != null && f.wirkt(wer.getUniqueId(), Faehigkeitsart.SAUBERE_BEUTE));
        if (zweig == Beutezweig.REICHE_BEUTE) {
            List<String> liste = reicheBeute.apply(wer, wesen);
            if (liste.isEmpty()) {
                return;
            }
            List<org.bukkit.inventory.ItemStack> drops = ereignis.getDrops();
            List<String> namen = new ArrayList<>();
            List<Boolean> voll = new ArrayList<>();
            for (org.bukkit.inventory.ItemStack d : drops) {
                namen.add(d.getType().name().toLowerCase(java.util.Locale.ROOT));
                voll.add(d.getAmount() >= d.getMaxStackSize());
            }
            int i = reicheBeuteZiel(namen, voll, liste);
            if (i >= 0) {
                drops.get(i).setAmount(drops.get(i).getAmount() + 1);
            }
            return;
        }
        if (zweig != Beutezweig.SAUBERE_BEUTE) {
            return;
        }
        Faehigkeitswerte.Einstellung e = f.faehigkeiten()
                .einstellung(Faehigkeitsart.SAUBERE_BEUTE);
        List<org.bukkit.inventory.ItemStack> drops = ereignis.getDrops();
        List<String> namen = new ArrayList<>();
        List<Boolean> voll = new ArrayList<>();
        for (org.bukkit.inventory.ItemStack d : drops) {
            namen.add(d.getType().name().toLowerCase(java.util.Locale.ROOT));
            voll.add(d.getAmount() >= d.getMaxStackSize());
        }
        int i = de.freimarken.kern.Beuteregel.zusatz(namen, voll, new HashSet<>(e.liste()),
                java.util.concurrent.ThreadLocalRandom.current().nextInt(100),
                e.zahl("chance-prozent"));
        if (i >= 0) {
            drops.get(i).setAmount(drops.get(i).getAmount() + 1);
        }
        ereignis.setDroppedExp(de.freimarken.kern.Beuteregel.erfahrung(
                ereignis.getDroppedExp(), e.zahl("erfahrung-prozent")));
    }

    /**
     * Nachpflanzen [J4a]: Faellt waehrend der Wirkung der UNTERSTE Stammblock (darunter ein
     * Boden der Liste), setzt er im naechsten Tick einen passenden Setzling aus seinem
     * Rucksack. MONITOR mit ignoreCancelled: Ein verbotener Abbau (fremder Grund) pflanzt
     * nichts.
     */
    @EventHandler(priority = org.bukkit.event.EventPriority.MONITOR, ignoreCancelled = true)
    public void beimFaellen(org.bukkit.event.block.BlockBreakEvent ereignis) {
        Faehigkeiten f = faehigkeiten;
        Player wer = ereignis.getPlayer();
        if (f == null || !f.wirkt(wer.getUniqueId(), Faehigkeitsart.NACHPFLANZEN)) {
            return;
        }
        Block b = ereignis.getBlock();
        java.util.Optional<String> setzling = de.freimarken.kern.Wachstumsregel.setzling(
                b.getType().name().toLowerCase(java.util.Locale.ROOT));
        String boden = b.getRelative(org.bukkit.block.BlockFace.DOWN).getType().name()
                .toLowerCase(java.util.Locale.ROOT);
        if (setzling.isEmpty() || !f.faehigkeiten().einstellung(Faehigkeitsart.NACHPFLANZEN)
                .liste().contains(boden)) {
            return;
        }
        plugin.getServer().getScheduler().runTask(plugin, () -> pflanze(wer, b,
                setzling.get()));
    }

    private void pflanze(Player wer, Block b, String setzling) {
        org.bukkit.Material m = org.bukkit.Material.matchMaterial(setzling);
        if (!wer.isOnline() || m == null || !b.getType().isAir()) {
            return;
        }
        org.bukkit.inventory.PlayerInventory inv = wer.getInventory();
        int fach = inv.first(m);
        if (fach < 0) {
            return;
        }
        org.bukkit.inventory.ItemStack stapel = inv.getItem(fach);
        org.bukkit.block.BlockState vorher = b.getState();
        pflanzeInOrdnung(() -> {
            b.setType(m, false);
            org.bukkit.event.block.BlockPlaceEvent setzen =
                    new org.bukkit.event.block.BlockPlaceEvent(b, vorher,
                            b.getRelative(org.bukkit.block.BlockFace.DOWN), stapel, wer, true,
                            org.bukkit.inventory.EquipmentSlot.HAND);
            plugin.getServer().getPluginManager().callEvent(setzen);
            return !setzen.isCancelled() && setzen.canBuild();
        }, () -> vorher.update(true, false), () -> {
            int rest = stapel.getAmount() - 1;
            if (rest <= 0) {
                inv.setItem(fach, null);
            } else {
                stapel.setAmount(rest);
                inv.setItem(fach, stapel);
            }
        });
    }

    /**
     * Die Reihenfolge des Nachpflanzens - pruefbar: setzen und das ECHTE Setz-Ereignis
     * fragen (Schutzwache, Setzwache mit Marke und Setzlohn, Blockbuch); abgebrochen -&gt;
     * zurueck, und der Setzling bleibt im Rucksack. Erst danach wird genommen.
     */
    static boolean pflanzeInOrdnung(java.util.function.BooleanSupplier setzeUndFrage,
                                    Runnable zurueck, Runnable nimm) {
        if (!setzeUndFrage.getAsBoolean()) {
            zurueck.run();
            return false;
        }
        nimm.run();
        return true;
    }

    /** Haengt den Kettenabbau an den Ende-Haken - einmal beim Start. */
    void setzeKette(Kettenabbau kette) {
        this.kette = kette;
    }

    @Override
    public void beende(Player wer, Faehigkeitsart art, Faehigkeiten.Endgrund grund) {
        UUID id = wer.getUniqueId();
        switch (art) {
            case ADERABBAU, GANZER_STAMM, ERNTESICHEL -> {
                Kettenabbau k = kette;
                if (k != null) {
                    k.beende(wer, art);
                }
            }
            case GRUBENLICHT, MESSBAND, LOCKRUF, FELDWERKBANK -> wirkung.beende(wer, art);
            case GERUEST -> {
                // Der Leihstapel geht bei JEDEM Ende zurueck; die Bloecke stehen bis zu
                // ihrem eigenen Ablauf.
                Geruestwache g = geruest;
                if (g != null) {
                    g.beende(wer);
                }
            }
            case ERZSPUERSINN -> {
                List<Entity> alt = leuchten.remove(id);
                if (alt != null) {
                    alt.forEach(Entity::remove);
                }
            }
            case FAEHRTE -> {
                BukkitTask t = faehrten.remove(id);
                if (t != null) {
                    t.cancel();
                }
            }
            case GLUECKSKOEDER -> {
                // Nur UNSER Modifikator - ein Glueckstrank des Spielers bleibt.
                AttributeInstance a = wer.getAttribute(Attribute.LUCK);
                if (a != null) {
                    a.removeModifier(glueck);
                }
                // Die alte Marke aus der Trank-Zeit: nur die Marke, nie der Trank.
                wer.getPersistentDataContainer().remove(glueck);
            }
            default -> {
            }
        }
    }

    /**
     * Ob von einer Wirkung noch etwas am Spieler haengt, auch ohne Eintrag (nach einem
     * Neuladen des Plugins ist die Liste leer, der Modifikator aber nicht).
     */
    @Override
    public boolean haengtNoch(Player wer, Faehigkeitsart art) {
        if (art != Faehigkeitsart.GLUECKSKOEDER) {
            return false;
        }
        AttributeInstance a = wer.getAttribute(Attribute.LUCK);
        return a != null && a.getModifier(glueck) != null;
    }

    private void erzspuersinn(Player wer, Faehigkeitswerte.Einstellung e) {
        int r = e.zahl("radius");
        int hoechstens = e.zahl("hoechstens");
        Set<String> erze = new HashSet<>(e.liste());
        Location mitte = wer.getLocation();
        World welt = wer.getWorld();
        List<Entity> neu = new ArrayList<>();
        int cx = mitte.getBlockX();
        int cy = mitte.getBlockY();
        int cz = mitte.getBlockZ();
        suche:
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    int y = cy + dy;
                    if (y < welt.getMinHeight() || y >= welt.getMaxHeight()) {
                        continue;
                    }
                    Block b = welt.getBlockAt(cx + dx, y, cz + dz);
                    if (!erze.contains(b.getType().name().toLowerCase(java.util.Locale.ROOT))
                            || gesetzt.test(b) || !darf.test(wer, b.getLocation())) {
                        // Die Bauwache zuletzt: nur fuer die wenigen Erze gefragt.
                        continue;
                    }
                    BlockDisplay d = welt.spawn(b.getLocation(), BlockDisplay.class, x -> {
                        x.setBlock(b.getBlockData());
                        x.setGlowing(true);
                        x.setVisibleByDefault(false);
                        x.setPersistent(false);
                        x.getPersistentDataContainer().set(leuchte, PersistentDataType.BYTE,
                                (byte) 1);
                    });
                    wer.showEntity(plugin, d);
                    neu.add(d);
                    if (neu.size() >= hoechstens) {
                        break suche;
                    }
                }
            }
        }
        List<Entity> alt = leuchten.put(wer.getUniqueId(), neu);
        if (alt != null) {
            alt.forEach(Entity::remove);
        }
    }

    private void faehrte(Player wer, Faehigkeitswerte.Einstellung e) {
        int r = e.zahl("radius");
        Predicate<LivingEntity> zahlt = beute.apply(wer);
        BukkitTask alt = faehrten.put(wer.getUniqueId(),
                plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
                    if (!wer.isOnline()) {
                        return;
                    }
                    List<LivingEntity> kandidaten = new ArrayList<>();
                    for (Entity x : wer.getNearbyEntities(r, r, r)) {
                        if (x instanceof LivingEntity l && !(x instanceof Player)
                                && zahlt.test(l)) {
                            kandidaten.add(l);
                        }
                    }
                    Location hier = wer.getLocation();
                    kandidaten.sort(java.util.Comparator.comparingDouble(
                            l -> l.getLocation().distanceSquared(hier)));
                    LivingEntity ziel = null;
                    for (LivingEntity l : kandidaten) {
                        // Die Bauwache nur bis zum ersten erlaubten - der naechste zuerst.
                        if (darf.test(wer, l.getLocation())) {
                            ziel = l;
                            break;
                        }
                    }
                    if (ziel != null) {
                        spur(wer, ziel.getLocation().add(0, 0.5, 0));
                    }
                }, 0L, 10L));
        if (alt != null) {
            alt.cancel();
        }
    }

    /** Eine Punktreihe vom Spieler zum Ziel, hoechstens 16 Bloecke weit - nur fuer ihn. */
    private static void spur(Player wer, Location ziel) {
        Location von = wer.getLocation().add(0, 1.0, 0);
        Vector weg = ziel.toVector().subtract(von.toVector());
        double laenge = Math.min(16.0, weg.length());
        if (laenge < 0.5) {
            return;
        }
        Vector schritt = weg.normalize();
        for (double t = 1.0; t <= laenge; t += 1.0) {
            Particle.HAPPY_VILLAGER.builder()
                    .location(von.clone().add(schritt.clone().multiply(t)))
                    .count(1).offset(0, 0, 0).speed(0).force(true).receivers(wer).spawn();
        }
    }

    /** Leuchtende Erze aus einem Absturz: nicht bestaendig, trotzdem beim Laden raeumen. */
    @EventHandler
    public void beimLaden(org.bukkit.event.world.EntitiesLoadEvent ereignis) {
        for (Entity x : ereignis.getEntities()) {
            if (x.getPersistentDataContainer().has(leuchte, PersistentDataType.BYTE)) {
                x.remove();
            }
        }
    }
}
