package de.freimarken.paper;

import de.freimarken.kern.Drachenwerte;
import de.freimarken.kern.Flugbahn;
import io.papermc.paper.entity.TeleportFlag;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

/**
 * Der Drachenflug selbst [11.12.2026, E40] - der Spieler sitzt auf einem Anzeigemodell
 * ({@link ItemDisplay}, ab Werk ein Drachenkopf), das dieser Takt Tick fuer Tick entlang der
 * {@link Flugbahn} bewegt. Kein Enderdrache: der braechte Boss-Leiste, Blockschaden und Laerm.
 *
 * <p><b>Der Weg dorthin ist eine Reise</b> ({@link Reise#fliege}): Zutritt, Geld, Landeplatz,
 * Abklingzeit, Aufwaermzeit, Abbuchen, Rueckweg und Erstattung stehen dort, an der einen
 * Stelle. Dieser Teil ist nur der {@link Reise.Sprung}: Seine Zukunft wird erst bei der
 * Landung erfuellt - {@code false} (und damit erstattet) nur, wenn der Flug gar nicht erst
 * abhebt. Die Riegel VOR der Reise (laeuft schon, voll, Rennen, Kampf) stehen in
 * {@link #riegel} - ohne Server pruefbar.
 *
 * <p><b>Die Kanten.</b> Abmelden, Neuladen und Abschalten mitten im Flug: sicher am
 * Landeplatz absetzen (Fallhoehe 0). Tod und Weltwechsel: nur aufraeumen. Shift: das
 * Absteigen wird abgebrochen. Schaden am Fliegenden faellt aus, nach der Landung schuetzt
 * {@code landeschutz-sekunden} vor Fallschaden. Ein Absturz des Servers: Der Landeplatz
 * steht im Spieler (PersistentData) und setzt ihn beim naechsten Beitritt ab; das Modell
 * ist nicht dauerhaft und verschwindet mit dem Chunk. Die Chunks der Bahn halten
 * Plugin-Tickets (gezaehlt, weil sich Fluege Chunks teilen).
 */
final class Drachenflug implements Listener {

    /** Eine Absage vor der Reise. */
    record Absage(Satz satz, Einsatz einsatz) {
    }

    /** Wie lange der Spieler noch im Kampf ist - leer heisst: nicht im Kampf. */
    @FunctionalInterface
    interface Kampfrest {
        Optional<Duration> rest(UUID wer, long sekunden);
    }

    /** Wie ein Flug endet. */
    enum Ende {
        /** Am Ziel: absetzen, "gelandet". */
        GELANDET,
        /** Unterwegs abgebrochen (Abmelden, Neuladen, Abschalten): absetzen, "notgelandet". */
        NOTLANDUNG,
        /** Tod, Weltwechsel, fremder Teleport: nur aufraeumen. */
        AUFGERAEUMT
    }

    private static final class Flug {
        final UUID wer;
        final Drachenwerte.Route route;
        final Flugbahn bahn;
        final ItemDisplay sitz;
        final Location landung;
        final CompletableFuture<Boolean> ende;
        final long ticks;
        final List<long[]> chunks;
        long tick;
        boolean landet;

        Flug(UUID wer, Drachenwerte.Route route, Flugbahn bahn, ItemDisplay sitz,
             Location landung, CompletableFuture<Boolean> ende, long ticks, List<long[]> chunks) {
            this.wer = wer;
            this.route = route;
            this.bahn = bahn;
            this.sitz = sitz;
            this.landung = landung;
            this.ende = ende;
            this.ticks = ticks;
            this.chunks = chunks;
        }
    }

    private final Plugin plugin;
    private final Supplier<Drachenwerte> werte;
    private final Sprache sprache;
    private final Kampfrest kampf;
    private final Predicate<UUID> imRennen;
    private final Function<String, World> weltVon;
    private final Supplier<Reise> reise;
    private final LongSupplier jetztMs;
    private final Logger protokoll;
    private final NamespacedKey merker;
    private final Map<UUID, Flug> fluege = new HashMap<>();
    private final Map<UUID, Long> landeschutzBis = new HashMap<>();
    private final Map<String, Integer> tickets = new HashMap<>();
    /** Waehrend des Aufsitzens: Ereignisse dieses Spielers beenden den Flug nicht. */
    private UUID steigtAuf;

    Drachenflug(Plugin plugin, Supplier<Drachenwerte> werte, Sprache sprache, Kampfrest kampf,
                Predicate<UUID> imRennen, Function<String, World> weltVon,
                Supplier<Reise> reise, LongSupplier jetztMs, Logger protokoll) {
        if (werte == null || sprache == null || kampf == null || imRennen == null
                || weltVon == null || reise == null || jetztMs == null) {
            throw new IllegalArgumentException("Der Drachenflug braucht alle Teile");
        }
        this.plugin = plugin;
        this.werte = werte;
        this.sprache = sprache;
        this.kampf = kampf;
        this.imRennen = imRennen;
        this.weltVon = weltVon;
        this.reise = reise;
        this.jetztMs = jetztMs;
        this.protokoll = protokoll;
        this.merker = plugin == null ? null : new NamespacedKey(plugin, "drachenflug-landung");
    }

    /** Ob dieser Spieler gerade fliegt (null: niemand). */
    boolean fliegt(UUID wer) {
        return wer != null && fluege.containsKey(wer);
    }

    /** Wie viele gerade fliegen. */
    int anzahl() {
        return fluege.size();
    }

    /**
     * Die Riegel VOR der Reise - die eine Stelle, ohne Server: schon im Flug, alle Drachen
     * unterwegs, im Rennen, im Kampf. Leer heisst: weiter zur Reise.
     */
    Optional<Absage> riegel(UUID wer) {
        Drachenwerte w = werte.get();
        if (fluege.containsKey(wer)) {
            return Optional.of(new Absage(DrachenSatz.SCHON_IM_FLUG, Einsatz.keine()));
        }
        if (w.hoechstensGleichzeitig() > 0 && fluege.size() >= w.hoechstensGleichzeitig()) {
            return Optional.of(new Absage(DrachenSatz.VOLL, Einsatz.keine()));
        }
        if (imRennen.test(wer)) {
            return Optional.of(new Absage(DrachenSatz.RENNEN, Einsatz.keine()));
        }
        Optional<Duration> rest = kampf.rest(wer, w.kampfSekunden());
        if (rest.isPresent()) {
            long s = Math.max(1L, (rest.get().toMillis() + 999L) / 1000L);
            return Optional.of(new Absage(DrachenSatz.KAMPF, Einsatz.von("sekunden", s)));
        }
        return Optional.empty();
    }

    /** Der Abflug aus dem Menue: Riegel, dann die Reise mit dem Flug als Sprung. */
    void fliege(Player wer, Drachenwerte.Route route) {
        Optional<Absage> absage = riegel(wer.getUniqueId());
        if (absage.isPresent()) {
            sprache.bau(absage.get().satz(), 1L, absage.get().einsatz())
                    .forEach(wer::sendMessage);
            return;
        }
        World welt = weltVon.apply(route.welt());
        if (welt == null || !welt.equals(wer.getWorld())) {
            sprache.bau(DrachenSatz.FALSCHE_WELT, 1L, Einsatz.keine()).forEach(wer::sendMessage);
            return;
        }
        Reise r = reise.get();
        if (r == null) {
            sprache.bau(DrachenSatz.GESTOERT, 1L, Einsatz.keine()).forEach(wer::sendMessage);
            return;
        }
        Drachenwerte.Punkt l = route.landung();
        Location landung = new Location(welt, l.x() + 0.5, l.y(), l.z() + 0.5, route.blick(),
                0.0f);
        r.fliege(wer, landung, route.name(), route.preis(),
                (spieler, ziel) -> starte(spieler, route, ziel), Reise.NACHHER_NICHTS);
    }

    /** Der Sprung: aufsitzen und abheben - {@code false} nur, wenn er nicht abhebt. */
    CompletableFuture<Boolean> starte(Player spieler, Drachenwerte.Route route,
                                      Location landung) {
        UUID wer = spieler.getUniqueId();
        Drachenwerte w = werte.get();
        if (fluege.containsKey(wer) || (w.hoechstensGleichzeitig() > 0
                && fluege.size() >= w.hoechstensGleichzeitig())) {
            return CompletableFuture.completedFuture(Boolean.FALSE);
        }
        World welt = landung.getWorld();
        Flugbahn bahn = new Flugbahn(route.punkte());
        Drachenwerte.Punkt p = bahn.bei(0.0);
        Location start = new Location(welt, p.x(), p.y(), p.z(), bahn.richtung(0.0), 0.0f);
        ItemDisplay sitz;
        try {
            Material art = Material.matchMaterial(w.modell());
            float g = (float) w.groesse();
            sitz = welt.spawn(start, ItemDisplay.class, d -> {
                d.setPersistent(false);
                d.setItemStack(new ItemStack(art == null ? Material.DRAGON_HEAD : art));
                d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(),
                        new Vector3f(g, g, g), new AxisAngle4f()));
                d.setTeleportDuration(2);
                d.setBillboard(Display.Billboard.FIXED);
            });
            steigtAuf = wer;
            boolean sitzt;
            try {
                sitzt = sitz.addPassenger(spieler);
            } finally {
                steigtAuf = null;
            }
            if (!sitzt) {
                sitz.remove();
                return CompletableFuture.completedFuture(Boolean.FALSE);
            }
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Drachenflug von " + spieler.getName()
                    + " hob nicht ab: " + fehler.getClass().getSimpleName(), fehler);
            return CompletableFuture.completedFuture(Boolean.FALSE);
        }
        List<long[]> chunks = chunksDer(bahn);
        halte(welt, chunks);
        merke(spieler, route, landung);
        CompletableFuture<Boolean> ende = new CompletableFuture<>();
        fluege.put(wer, new Flug(wer, route, bahn, sitz, landung, ende,
                Math.max(1L, route.sekunden() * 20L), chunks));
        sprache.bau(DrachenSatz.START, 1L, Einsatz.von("ziel", route.name())
                .mit("sekunden", route.sekunden())).forEach(spieler::sendMessage);
        return ende;
    }

    /** Ein Tick: jeden Sitz ein Stueck weiter; am Ende landen. */
    void takt() {
        for (Flug f : new ArrayList<>(fluege.values())) {
            Player p = plugin.getServer().getPlayer(f.wer);
            if (p == null || !f.sitz.isValid() || !f.sitz.getPassengers().contains(p)) {
                beende(f, p, Ende.NOTLANDUNG);
                continue;
            }
            f.tick++;
            double anteil = Math.min(1.0, (double) f.tick / f.ticks);
            Drachenwerte.Punkt q = f.bahn.bei(anteil);
            // [removal] EntityState.RETAIN_PASSENGERS (Paper seit 1.21.10) bleibt bewusst: Die
            // API nennt keinen Ersatz, und ohne die Flagge liesse sich nicht messen, ob der
            // Reiter auf dem Sitz bleibt - das geht nur am Probeserver.
            f.sitz.teleport(new Location(f.sitz.getWorld(), q.x(), q.y(), q.z(),
                    f.bahn.richtung(anteil), 0.0f), TeleportFlag.EntityState.RETAIN_PASSENGERS);
            if (anteil >= 1.0) {
                beende(f, p, Ende.GELANDET);
            }
        }
    }

    /** Alle Fluege sicher absetzen - beim Abschalten. */
    void landeAlle() {
        for (Flug f : new ArrayList<>(fluege.values())) {
            beende(f, plugin.getServer().getPlayer(f.wer), Ende.NOTLANDUNG);
        }
    }

    private void beende(Flug f, Player p, Ende ende) {
        if (f.landet) {
            return;
        }
        f.landet = true;
        fluege.remove(f.wer);
        try {
            if (p != null) {
                f.sitz.removePassenger(p);
            }
            f.sitz.remove();
            lasse(f.sitz.getWorld(), f.chunks);
            if (p != null && ende != Ende.AUFGERAEUMT) {
                p.setFallDistance(0.0f);
                p.teleport(f.landung, PlayerTeleportEvent.TeleportCause.PLUGIN);
                schuetze(f.wer);
                sprache.bau(ende == Ende.GELANDET ? DrachenSatz.GELANDET : DrachenSatz.NOTLANDUNG,
                        1L, Einsatz.von("ziel", f.route.name())).forEach(p::sendMessage);
            }
            if (p != null) {
                vergiss(p);
            }
        } finally {
            f.ende.complete(Boolean.TRUE);
        }
    }

    private void schuetze(UUID wer) {
        long s = werte.get().landeschutzSekunden();
        if (s > 0) {
            landeschutzBis.put(wer, jetztMs.getAsLong() + s * 1000L);
        }
    }

    /** Ob der Landeschutz noch gilt - und raeumt ihn ab, wenn nicht. */
    boolean geschuetzt(UUID wer) {
        Long bis = landeschutzBis.get(wer);
        if (bis == null) {
            return false;
        }
        if (jetztMs.getAsLong() >= bis) {
            landeschutzBis.remove(wer);
            return false;
        }
        return true;
    }

    // --- Ereignisse ---------------------------------------------------------------------

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimGehen(PlayerQuitEvent ereignis) {
        Flug f = fluege.get(ereignis.getPlayer().getUniqueId());
        if (f != null) {
            beende(f, ereignis.getPlayer(), Ende.NOTLANDUNG);
        }
        landeschutzBis.remove(ereignis.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimTod(PlayerDeathEvent ereignis) {
        Flug f = fluege.get(ereignis.getEntity().getUniqueId());
        if (f != null) {
            beende(f, ereignis.getEntity(), Ende.AUFGERAEUMT);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimWeltwechsel(PlayerChangedWorldEvent ereignis) {
        Flug f = fluege.get(ereignis.getPlayer().getUniqueId());
        if (f != null) {
            beende(f, ereignis.getPlayer(), Ende.AUFGERAEUMT);
        }
    }

    /** Ein fremder Teleport mitten im Flug (Team, Plugin) beendet ihn - ohne Absetzen. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimTeleport(PlayerTeleportEvent ereignis) {
        UUID wer = ereignis.getPlayer().getUniqueId();
        Flug f = fluege.get(wer);
        if (f != null && !f.landet && !wer.equals(steigtAuf)) {
            beende(f, ereignis.getPlayer(), Ende.AUFGERAEUMT);
        }
    }

    /** Shift: Absteigen mitten im Flug geht nicht. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void beimAbsteigen(EntityDismountEvent ereignis) {
        if (!(ereignis.getEntity() instanceof Player p)) {
            return;
        }
        Flug f = fluege.get(p.getUniqueId());
        if (f != null && !f.landet && ereignis.getDismounted().equals(f.sitz)
                && ereignis.isCancellable()) {
            ereignis.setCancelled(true);
        }
    }

    /** Kein Schaden im Flug; nach der Landung kein Fallschaden. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void beimSchaden(EntityDamageEvent ereignis) {
        if (!(ereignis.getEntity() instanceof Player p)) {
            return;
        }
        UUID wer = p.getUniqueId();
        if (fluege.containsKey(wer) || (ereignis.getCause() == EntityDamageEvent.DamageCause.FALL
                && geschuetzt(wer))) {
            ereignis.setCancelled(true);
        }
    }

    /**
     * Wer im Flug sitzt, teilt auch nichts aus [E40-Behebung]: unverwundbar UND wehrlos.
     * Sonst schlaegt oder schiesst er in Bodennaehe ohne eigenes Risiko. LOW, nicht LOWEST:
     * Das Kosmetikfeuerwerk bricht seinen Schaden auf LOWEST zuerst ab (GrenzeTest 31eu).
     */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void beimAngriff(EntityDamageByEntityEvent ereignis) {
        if (fliegt(werGreiftAn(ereignis.getDamager()))) {
            ereignis.setCancelled(true);
        }
    }

    /** Im Flug fliegt kein Geschoss ab - Pfeil, Trank, Schneeball, Enderperle. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void beimAbschuss(ProjectileLaunchEvent ereignis) {
        if (fliegt(werGreiftAn(ereignis.getEntity()))) {
            ereignis.setCancelled(true);
        }
    }

    /**
     * Kein eigener Sprung aus dem Flug (Enderperle, Chorusfrucht): Der Flug ist keine
     * Abwurfplattform ueber der Stadt. Team- und Plugin-Teleporte bleiben erlaubt und
     * beenden den Flug ({@link #beimTeleport}).
     */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void beimSprung(PlayerTeleportEvent ereignis) {
        if (sperrtImFlug(ereignis.getCause()) && fliegt(ereignis.getPlayer().getUniqueId())) {
            ereignis.setCancelled(true);
        }
    }

    /** Der Spieler hinter einem Schlag oder Geschoss - null, wenn es keiner ist. */
    static UUID werGreiftAn(Entity wer) {
        if (wer instanceof Player p) {
            return p.getUniqueId();
        }
        if (wer instanceof Projectile g && g.getShooter() instanceof Player p) {
            return p.getUniqueId();
        }
        return null;
    }

    /** Die Teleport-Anlaesse, die ein Fliegender selbst ausloest - nach Namen, je Version. */
    static boolean sperrtImFlug(PlayerTeleportEvent.TeleportCause anlass) {
        return anlass != null && SPRUENGE.contains(anlass.name());
    }

    private static final java.util.Set<String> SPRUENGE =
            java.util.Set.of("ENDER_PEARL", "CHORUS_FRUIT", "CONSUMABLE_EFFECT");

    /** Nach einem Absturz mitten im Flug: beim Beitritt am gemerkten Landeplatz absetzen. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimBeitritt(PlayerJoinEvent ereignis) {
        Player p = ereignis.getPlayer();
        if (merker == null || fluege.containsKey(p.getUniqueId())) {
            return;
        }
        String text = p.getPersistentDataContainer().get(merker, PersistentDataType.STRING);
        if (text == null) {
            return;
        }
        Optional<Location> ort = landeplatz(text, weltVon);
        vergiss(p);
        p.setFallDistance(0.0f);
        schuetze(p.getUniqueId());
        if (ort.isEmpty()) {
            // Kein Landeplatz: wenigstens der Landeschutz faengt den Sturz ab - und eine Zeile.
            if (protokoll != null) {
                protokoll.warning("Drachenflug: Landemerker von " + p.getName()
                        + " nicht lesbar (" + text + ") - nur Landeschutz, kein Absetzen.");
            }
            return;
        }
        p.teleport(ort.get(), PlayerTeleportEvent.TeleportCause.PLUGIN);
    }

    private void merke(Player p, Drachenwerte.Route route, Location landung) {
        if (merker != null) {
            p.getPersistentDataContainer().set(merker, PersistentDataType.STRING,
                    merkertextFuer(route, landung));
        }
    }

    /**
     * Der Merkertext eines Flugs - mit dem KURZEN Weltnamen der Route ({@code altfurt}),
     * denn beim Beitritt sucht {@link #weltVon} danach. NICHT {@code getWorld().getName()}:
     * Die Welten dieses Plugins tragen dort den Namensraum als Ordnerpfad, die Suche fand
     * nach einem Absturz keine Welt, und der Spieler fiel aus Flughoehe [E40-Behebung].
     */
    static String merkertextFuer(Drachenwerte.Route route, Location landung) {
        return merkertext(route.welt(), landung.getX(), landung.getY(), landung.getZ(),
                landung.getYaw());
    }

    private void vergiss(Player p) {
        if (merker != null) {
            p.getPersistentDataContainer().remove(merker);
        }
    }

    /** Der Landeplatz als Merkertext: {@code welt;x;y;z;blick}. */
    static String merkertext(String welt, double x, double y, double z, float blick) {
        return welt + ";" + x + ";" + y + ";" + z + ";" + blick;
    }

    /** Liest einen Merkertext - leer bei Unsinn oder unbekannter Welt. */
    static Optional<Location> landeplatz(String text, Function<String, World> weltVon) {
        String[] t = text == null ? new String[0] : text.split(";", -1);
        if (t.length != 5) {
            return Optional.empty();
        }
        try {
            World welt = weltVon.apply(t[0]);
            if (welt == null) {
                return Optional.empty();
            }
            return Optional.of(new Location(welt, Double.parseDouble(t[1]),
                    Double.parseDouble(t[2]), Double.parseDouble(t[3]), Float.parseFloat(t[4]),
                    0.0f));
        } catch (IllegalArgumentException kaputt) {
            // Zahlen (NumberFormatException) wie Weltschluessel mit falschen Zeichen.
            return Optional.empty();
        }
    }

    // --- Chunks -------------------------------------------------------------------------

    /** Die Chunks der Bahn - alle vier Bloecke abgetastet, jeder einmal. */
    static List<long[]> chunksDer(Flugbahn bahn) {
        Map<String, long[]> alle = new java.util.LinkedHashMap<>();
        int schritte = Math.max(1, (int) Math.ceil(bahn.laenge() / 4.0));
        for (int i = 0; i <= schritte; i++) {
            Drachenwerte.Punkt p = bahn.bei((double) i / schritte);
            long cx = Math.floorDiv((long) Math.floor(p.x()), 16L);
            long cz = Math.floorDiv((long) Math.floor(p.z()), 16L);
            alle.putIfAbsent(cx + "/" + cz, new long[] {cx, cz});
        }
        return List.copyOf(alle.values());
    }

    private void halte(World welt, List<long[]> chunks) {
        for (long[] c : chunks) {
            String k = welt.getName() + "/" + c[0] + "/" + c[1];
            if (tickets.merge(k, 1, Integer::sum) == 1) {
                welt.addPluginChunkTicket((int) c[0], (int) c[1], plugin);
            }
        }
    }

    private void lasse(World welt, List<long[]> chunks) {
        for (long[] c : chunks) {
            String k = welt.getName() + "/" + c[0] + "/" + c[1];
            Integer n = tickets.get(k);
            if (n == null) {
                continue;
            }
            if (n <= 1) {
                tickets.remove(k);
                welt.removePluginChunkTicket((int) c[0], (int) c[1], plugin);
            } else {
                tickets.put(k, n - 1);
            }
        }
    }
}
