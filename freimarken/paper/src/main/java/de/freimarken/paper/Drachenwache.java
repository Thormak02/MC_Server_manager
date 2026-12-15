package de.freimarken.paper;

import de.freimarken.kern.Gegnerbuch;
import de.freimarken.kern.Gegnerwerte;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.boss.DragonBattle;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EnderDragonChangePhaseEvent;
import org.bukkit.event.entity.EntityDamageByBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * DIE DRACHENWACHE [13.12.2026, R49 Plan 1.2, 3.3 F] - der Drachenabend.
 *
 * <p>Den Drachen weckt nur das Plugin, im Fenster des Termins (gegner.yml
 * {@code welten.end.enderdrache.termin}), mit {@code initiateRespawn(leere Liste)} und nur,
 * wenn ein Spieler im Kampfgebiet ist (V49 3: sonst steht der Ablauf, bis jemand kommt).
 * Nach einem Neustart im Fenster weckt der naechste Takt erneut (Paper bricht den alten
 * Ablauf ab). Geweckt wird nur bei FREIEM Platz - nach einem Sieg ist er verbraucht, es
 * kommt kein zweiter Drache. Das Kristallritual der Spieler ist ohne {@code wecken: ritual}
 * gesperrt (V49 4: abgebrochen vor dem Setzen, der Kristall bleibt in der Hand).
 *
 * <p>Ausserhalb des Abends bleibt ein lebender Drache Vanilla [Nutzerentscheid 13.12.2026]:
 * bekaempfbar, aber ohne Kampf (die Gegnerwache uebernimmt ausserhalb des Termins nicht).
 * Der Sieg kommt ueber die Phase DYING - nie {@code remove()}.
 */
final class Drachenwache implements Listener {

    /** Was der Takt am Termin tut [R49 F] - reine Entscheidung, siehe {@link #entscheide}. */
    enum Weckschritt { NICHTS, ERSTDRACHE, DRACHE_WARTET, WARTE_AUF_SPIELER, WECKEN }

    private static final DateTimeFormatter TERMIN_TEXT =
            DateTimeFormatter.ofPattern("EEEE, HH:mm", Locale.GERMAN);

    private final Gegnerwache gegnerwache;
    private final Supplier<Gegnerwerte> werte;
    private final Gegnerbuch buch;
    private final Function<World, String> weltname;
    private final Supplier<Instant> jetzt;
    private final Supplier<ZoneId> zone;
    private final Logger log;
    /** Je Welt: fuer welchen Terminbeginn schon angesagt bzw. geweckt wurde. */
    private final Map<String, Instant> vorlaufGesagt = new HashMap<>();
    private final Map<String, Instant> abendGesagt = new HashMap<>();
    private BukkitTask takt;

    Drachenwache(Gegnerwache gegnerwache, Supplier<Gegnerwerte> werte, Gegnerbuch buch,
                 Function<World, String> weltname, Supplier<Instant> jetzt,
                 Supplier<ZoneId> zone, Logger log) {
        this.gegnerwache = gegnerwache;
        this.werte = werte;
        this.buch = buch;
        this.weltname = weltname;
        this.jetzt = jetzt;
        this.zone = zone;
        this.log = log;
    }

    /** Startet den Takt (alle 10 Sekunden) - einmal. */
    void starte(Plugin plugin) {
        takt = Bukkit.getScheduler().runTaskTimer(plugin, this::takt, 200L, 200L);
    }

    void beende() {
        if (takt != null) {
            takt.cancel();
            takt = null;
        }
    }

    /**
     * Die Entscheidung am Termin [R49 F] - rein, ohne Bukkit. Ausserhalb des Fensters, ohne
     * freien Platz (nach einem Sieg verbraucht) oder ohne {@code wecken: abend}: nichts. Nie
     * besiegt (Erstdrache): nichts wecken, im Bericht melden. Lebt der Drache: er wartet. Ein
     * Ablauf laeuft schon: nichts. Kein Spieler im Kampfgebiet: warten. Sonst wecken.
     */
    static Weckschritt entscheide(boolean imFenster, Gegnerbuch.Platzstand platz,
                                  boolean weckeAmAbend, boolean vorherBesiegt,
                                  boolean drachenLebt, boolean ablaufRuht, boolean spielerDa) {
        return entscheide(imFenster, platz, weckeAmAbend, vorherBesiegt, drachenLebt,
                ablaufRuht, spielerDa, false);
    }

    /**
     * Wie oben [F49 Behebung]: {@code schonGeweckt} - in diesem Fenster lebte schon ein
     * Drache. Dann weckt der Takt keinen zweiten, auch wenn der erste ohne Topf starb
     * (VERFALLEN, Betten ohne Uebernahme): einmal je Fenster, kein Farmschlupfloch.
     */
    static Weckschritt entscheide(boolean imFenster, Gegnerbuch.Platzstand platz,
                                  boolean weckeAmAbend, boolean vorherBesiegt,
                                  boolean drachenLebt, boolean ablaufRuht, boolean spielerDa,
                                  boolean schonGeweckt) {
        if (!imFenster || platz != Gegnerbuch.Platzstand.FREI || !weckeAmAbend) {
            return Weckschritt.NICHTS;
        }
        if (!vorherBesiegt) {
            return Weckschritt.ERSTDRACHE;
        }
        if (drachenLebt) {
            return Weckschritt.DRACHE_WARTET;
        }
        if (schonGeweckt || !ablaufRuht) {
            return Weckschritt.NICHTS;
        }
        return spielerDa ? Weckschritt.WECKEN : Weckschritt.WARTE_AUF_SPIELER;
    }

    /** Der Schluessel der Zeile "in diesem Fenster lebte ein Drache" [F49 Behebung]. */
    static String geweckt(String art) {
        return art + "#geweckt";
    }

    /**
     * Merkt neustartfest (Abklingzeile bis Fensterende), dass in diesem Fenster ein Drache
     * lebt [F49 Behebung]. Erst der lebende Drache zaehlt, nicht das Wecken: ein Neustart
     * mitten im Ritual (noch kein Drache) weckt neu (V49 3).
     */
    static void merkeDrache(Gegnerbuch buch, String welt, String art, Instant nun,
                            Instant fensterEnde) {
        if (!buch.frei(welt, geweckt(art), nun)) {
            return;
        }
        long sekunden = Math.max(60L, fensterEnde.getEpochSecond() - nun.getEpochSecond());
        buch.verbrauche(welt, geweckt(art), nun, (int) Math.min(Integer.MAX_VALUE,
                (sekunden + 59L) / 60L));
    }

    /** Ob in diesem Fenster schon ein Drache lebte [F49 Behebung]. */
    static boolean schonGeweckt(Gegnerbuch buch, String welt, String art, Instant nun) {
        return !buch.frei(welt, geweckt(art), nun);
    }

    /** Volles Leben fuer den wartenden Drachen zu Fensterbeginn [F49 Nachlese]. */
    static void heileVoll(LivingEntity l) {
        AttributeInstance max = l.getAttribute(Attribute.MAX_HEALTH);
        if (max != null && l.getHealth() < max.getValue()) {
            l.setHealth(max.getValue());
        }
    }

    /** Der Auftritt des Drachen in dieser Welt - oder null. */
    private Gegnerwerte.Auftritt auftritt(Gegnerwerte w, World welt) {
        return Gegnerwache.vanillaAuftritt(w, weltname.apply(welt), "ender_dragon");
    }

    void takt() {
        Gegnerwerte w = werte.get();
        if (!w.an()) {
            return;
        }
        for (World welt : Bukkit.getWorlds()) {
            try {
                taktWelt(w, welt);
            } catch (RuntimeException fehler) {
                log.log(Level.WARNING, "Drachenabend: Takt in " + welt.getName() + " gestoert ("
                        + fehler.getClass().getSimpleName() + ")", fehler);
            }
        }
    }

    private void taktWelt(Gegnerwerte w, World welt) {
        Gegnerwerte.Auftritt a = auftritt(w, welt);
        if (a == null || a.takt().form() != Gegnerwerte.Taktform.TERMIN) {
            return;
        }
        String name = weltname.apply(welt);
        Instant nun = jetzt.get();
        ZoneId z = zone.get();
        Gegnerwerte.Termin termin = a.takt().termin();
        Instant naechster = termin.naechsterBeginn(nun, z);
        if (termin.vorlaufMinuten() > 0 && !naechster.equals(vorlaufGesagt.get(name))
                && !nun.isBefore(naechster.minusSeconds(60L * termin.vorlaufMinuten()))) {
            vorlaufGesagt.put(name, naechster);
            long minuten = Math.max(1L, (naechster.getEpochSecond() - nun.getEpochSecond()) / 60L);
            for (Player p : Bukkit.getOnlinePlayers()) {
                gegnerwache.sendeAn(p, GegnerSatz.DRACHE_VORLAUF, Einsatz.von("minuten", minuten));
            }
        }
        DragonBattle kampf = welt.getEnderDragonBattle();
        Gegnerwerte.Fenster fenster = termin.fenster(nun, z, a.kampfHoechstensMinuten());
        if (kampf == null || fenster == null) {
            return;
        }
        boolean lebt = kampf.getEnderDragon() != null && !kampf.getEnderDragon().isDead();
        if (lebt) {
            EnderDragon drache = kampf.getEnderDragon();
            if (!schonGeweckt(buch, name, a.art(), nun)
                    && !gegnerwache.imKampf(drache.getUniqueId())) {
                // [F49 Nachlese] Schaden von ausserhalb des Abends (Vanilla) verdirbt den
                // Abend nicht: der wartende Drache beginnt das Fenster mit vollem Leben.
                heileVoll(drache);
            }
            merkeDrache(buch, name, a.art(), nun, fenster.ende());
        }
        Weckschritt schritt = entscheide(true, buch.platz(a, nun, z),
                a.uebernahme().weckeAmAbend(), kampf.hasBeenPreviouslyKilled(), lebt,
                kampf.getRespawnPhase() == DragonBattle.RespawnPhase.NONE,
                spielerImKampfgebiet(welt, kampf, a), schonGeweckt(buch, name, a.art(), nun));
        boolean gesagt = fenster.beginn().equals(abendGesagt.get(name));
        switch (schritt) {
            case WECKEN -> {
                if (kampf.initiateRespawn(List.of()) && !gesagt) {
                    abendGesagt.put(name, fenster.beginn());
                    for (Player p : Bukkit.getOnlinePlayers()) {
                        gegnerwache.sendeAn(p, GegnerSatz.DRACHE_ERWACHT, Einsatz.keine());
                    }
                }
            }
            case DRACHE_WARTET, ERSTDRACHE -> {
                // [R49b F49b] Auch der Erstdrache bekommt seine Ansage (statt Schweigen).
                if (!gesagt) {
                    abendGesagt.put(name, fenster.beginn());
                    for (Player p : Bukkit.getOnlinePlayers()) {
                        gegnerwache.sendeAn(p, abendAnsage(schritt), Einsatz.keine());
                    }
                }
            }
            default -> {
                // WARTE_AUF_SPIELER: der naechste Takt; NICHTS: nichts.
            }
        }
    }

    private static boolean spielerImKampfgebiet(World welt, DragonBattle kampf,
                                                Gegnerwerte.Auftritt a) {
        Location portal = kampf.getEndPortalLocation();
        if (portal == null) {
            return false;
        }
        double r = Math.max(1, a.uebernahme().kampfRadius());
        for (Player p : welt.getPlayers()) {
            if (p.getGameMode() != GameMode.SPECTATOR
                    && p.getLocation().distanceSquared(portal) <= r * r) {
                return true;
            }
        }
        return false;
    }

    /**
     * Das Kristallritual [R49 F, V49 4]: Ohne {@code wecken: ritual} wird ein Endkristall im
     * Umkreis {@code ritual-radius} um das Portal nicht gesetzt - vor dem Setzen abgebrochen,
     * der Kristall bleibt in der Hand. Anderswo bleiben Kristalle frei.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimKristall(EntityPlaceEvent ereignis) {
        if (!(ereignis.getEntity() instanceof EnderCrystal)) {
            return;
        }
        Gegnerwerte w = werte.get();
        World welt = ereignis.getEntity().getWorld();
        Gegnerwerte.Auftritt a = w.an() ? auftritt(w, welt) : null;
        DragonBattle kampf = welt.getEnderDragonBattle();
        if (a == null || a.uebernahme().ritualFrei() || kampf == null
                || kampf.getEndPortalLocation() == null) {
            return;
        }
        Location portal = kampf.getEndPortalLocation();
        Location hier = ereignis.getEntity().getLocation();
        if (!amPortal(portal.getX(), portal.getZ(), hier.getX(), hier.getZ(),
                a.uebernahme().ritualRadius())) {
            return;
        }
        ereignis.setCancelled(true);
        Player p = ereignis.getPlayer();
        if (p != null) {
            String text = a.takt().form() == Gegnerwerte.Taktform.TERMIN
                    ? a.takt().termin().naechsterBeginn(jetzt.get(), zone.get())
                    .atZone(zone.get()).format(TERMIN_TEXT) : "-";
            gegnerwache.sendeAn(p, GegnerSatz.DRACHE_RITUAL, Einsatz.von("termin", text));
        }
    }

    /** Liegt der Punkt im waagerechten Umkreis um das Portal [R49 F]? */
    static boolean amPortal(double px, double pz, double x, double z, int radius) {
        double dx = x - px;
        double dz = z - pz;
        return dx * dx + dz * dz <= (double) radius * radius;
    }

    /** Der Sieg ueber DYING [R49 F] - Portal, Tor und Ei entstehen danach wie in Vanilla. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimPhasenwechsel(EnderDragonChangePhaseEvent ereignis) {
        if (ereignis.getNewPhase() == EnderDragon.Phase.DYING) {
            gegnerwache.siegOhneTod(ereignis.getEntity());
        }
    }

    /**
     * Die Zeilen fuer den Startbericht [R49 F, V49 2]: je Drachenwelt der Live-Zustand -
     * Erstdrache lebt, besiegt, Phase, Tore. Null-sicher.
     */
    List<String> bericht() {
        java.util.ArrayList<String> aus = new java.util.ArrayList<>();
        Gegnerwerte w = werte.get();
        for (World welt : Bukkit.getWorlds()) {
            if (auftritt(w, welt) == null) {
                continue;
            }
            DragonBattle kampf = welt.getEnderDragonBattle();
            if (kampf == null) {
                aus.add("Drachenabend " + welt.getName() + ": kein Drachenkampf in dieser Welt");
                continue;
            }
            boolean lebt = kampf.getEnderDragon() != null;
            aus.add("Drachenabend " + welt.getName() + ": "
                    + (!kampf.hasBeenPreviouslyKilled() ? "Erstdrache lebt (nie besiegt) - "
                    + "das Plugin weckt erst nach dem ersten Sieg"
                    : "besiegt" + (lebt ? ", ein Drache ist geladen" : ""))
                    + ", Phase " + kampf.getRespawnPhase() + ", Tore " + kampf.getGatewayCount()
                    + "/20");
        }
        return aus;
    }

    // ------------------------------------------------------------------ [R49b F49b]
    // Der Rand des Drachenabends: Ansage am Termin, Drachenei, Heilkristall, Explosionen,
    // Stand fuer /termine und die Seite der Drachenwartin.

    /** Der Termintext mit Datum [R49b F49b]: "Samstag, 19.12., 20:00" (Ortszeit). */
    private static final DateTimeFormatter TERMIN_DATUM =
            DateTimeFormatter.ofPattern("EEEE, dd.MM., HH:mm", Locale.GERMAN);
    private static final DateTimeFormatter UHRZEIT = DateTimeFormatter.ofPattern("HH:mm");
    /** Wie lange ein zerstoerter Heilkristall als solcher gilt [R49b F49b] (Explosion danach). */
    static final long HEILKRISTALL_MS = 10_000L;
    /** Der Hinweis zur gesperrten Explosion hoechstens so oft je Spieler [R49b F49b]. */
    static final long EXPLOSION_HINWEIS_MS = 30_000L;

    /** Gerade zerstoerte Heilkristalle der Saeulen (Kennung -> ms) [R49b F49b]. */
    private final Map<UUID, Long> heilkristalle = new HashMap<>();
    /** Wann ein Spieler den Explosionshinweis zuletzt las [R49b F49b]. */
    private final Map<UUID, Long> explosionGesagt = new HashMap<>();

    /** Die Ansage am Termin je Schritt [R49b F49b] - oder null (keine). */
    static GegnerSatz abendAnsage(Weckschritt schritt) {
        return switch (schritt) {
            case WECKEN -> GegnerSatz.DRACHE_ERWACHT;
            case DRACHE_WARTET -> GegnerSatz.DRACHE_WARTET;
            case ERSTDRACHE -> GegnerSatz.DRACHE_ERSTDRACHE;
            default -> null;
        };
    }

    /**
     * Ob eine Explosion am Drachen im Kampfgebiet OHNE Schaden bleibt [R49b F49b] - rein.
     * Betten und Seelenanker: Blockexplosion OHNE Wesen als Verursacher (javap
     * CraftEventFactory: bad_respawn_point -> BLOCK_EXPLOSION; gezuendetes TNT ist ebenfalls
     * BLOCK_EXPLOSION, aber mit dem TNT als Verursacher - es bleibt). Endkristalle, ausser
     * den Heilkristallen der Saeulen (deren Explosion und die 10 Schaden ihres Strahls sind
     * Vanilla-Kampf). Anderes (TNT, Feuerball, Waffen) bleibt.
     */
    static boolean explosionOhneSchaden(EntityDamageEvent.DamageCause ursache,
                                        boolean mitWesen, boolean vonKristall,
                                        boolean heilkristall) {
        boolean explosion = ursache == EntityDamageEvent.DamageCause.BLOCK_EXPLOSION
                || ursache == EntityDamageEvent.DamageCause.ENTITY_EXPLOSION;
        if (!explosion) {
            return false;
        }
        if (vonKristall) {
            return !heilkristall;
        }
        return ursache == EntityDamageEvent.DamageCause.BLOCK_EXPLOSION && !mitWesen;
    }

    /**
     * Ob der Kristall gerade einer der Heilkristalle der Saeulen ist [R49b F49b]. Paper
     * zaehlt in {@code getHealingCrystals()} jeden Kristall im Quader einer Saeule - nach
     * Lage, nicht nach Herkunft. Ein selbst gesetzter (Marke {@link #GESETZT}) ist darum
     * nie einer [F49b Behebung], auch wenn er auf einer Saeulenspitze steht.
     */
    static boolean istHeilkristall(DragonBattle kampf, UUID kristall) {
        for (EnderCrystal k : kampf.getHealingCrystals()) {
            if (k.getUniqueId().equals(kristall)) {
                return !selbstGesetzt(k);
            }
        }
        return false;
    }

    /**
     * Die Marke selbst gesetzter Endkristalle [R49b F49b Behebung] - eigener Schluesselraum,
     * NICHT {@code freimarken}: sonst hielte der Strukturgriff den Kristall fuer ein Wesen
     * des Plugins. Die Saeulenkristalle entstehen ohne EntityPlaceEvent (Weltbau, Ablauf).
     */
    static final org.bukkit.NamespacedKey GESETZT =
            new org.bukkit.NamespacedKey("freimarken_drache", "kristall_gesetzt");

    /** Traegt der Kristall die Marke "selbst gesetzt" [R49b F49b Behebung]? */
    static boolean selbstGesetzt(Entity kristall) {
        return kristall.getPersistentDataContainer().has(GESETZT);
    }

    /**
     * Jeder gesetzte Endkristall bekommt die Marke [R49b F49b Behebung] - ohne Bedingung
     * (Welt, Abend, Spieler): jede Bedingung oeffnete das Schlupfloch wieder. MONITOR, nur
     * wenn das Setzen durchgeht; das Wesen ist dann gebaut, aber noch nicht in der Welt.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimKristallGesetzt(EntityPlaceEvent ereignis) {
        if (ereignis.getEntity() instanceof EnderCrystal k) {
            k.getPersistentDataContainer().set(GESETZT,
                    org.bukkit.persistence.PersistentDataType.BYTE, (byte) 1);
        }
    }

    private static Player spielerHinter(Entity e) {
        if (e instanceof Player p) {
            return p;
        }
        if (e instanceof Projectile pr && pr.getShooter() instanceof Player p) {
            return p;
        }
        return null;
    }

    /**
     * Ein Heilkristall der Saeulen wird zerstoert [R49b F49b]: merken (seine Explosion
     * darf den Drachen treffen) und - wenn ein Spieler dahinter steht - Beitrag im
     * uebernommenen Kampf (nur {@code getHealingCrystals()} ohne die Marke {@link #GESETZT}:
     * selbst gesetzte zaehlen nie, auch nicht auf einer Saeule [F49b Behebung]).
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimKristallschaden(EntityDamageEvent ereignis) {
        if (!(ereignis.getEntity() instanceof EnderCrystal kristall)) {
            return;
        }
        DragonBattle kampf = kristall.getWorld().getEnderDragonBattle();
        if (kampf == null || !istHeilkristall(kampf, kristall.getUniqueId())) {
            return;
        }
        long nun = jetzt.get().toEpochMilli();
        heilkristalle.values().removeIf(t -> nun - t > HEILKRISTALL_MS);
        heilkristalle.put(kristall.getUniqueId(), nun);
        Gegnerwerte w = werte.get();
        if (!w.an() || auftritt(w, kristall.getWorld()) == null) {
            return;
        }
        Player wer = ereignis instanceof EntityDamageByEntityEvent d
                ? spielerHinter(d.getDamager()) : null;
        EnderDragon drache = kampf.getEnderDragon();
        if (wer != null && drache != null && !drache.isDead()) {
            gegnerwache.heilkristallZerstoert(drache, wer, kristall.getUniqueId());
        }
    }

    /**
     * Ob die Explosionssperre am Drachen gerade wirkt [R49b F49d]: nur bei {@code explosionen:
     * gesperrt} und nur am Abend (im Fenster oder im uebernommenen Kampf). Sonst - und ab Werk
     * ({@code vanilla}) - schaden Bett, Seelenanker und eigene Kristalle wie in Minecraft
     * (Nutzerentscheid: der Drache bleibt Vanilla); ihr Schaden zaehlt nicht als Spielerschaden.
     */
    static boolean sperreWirkt(Gegnerwerte.Explosionen explosionen, boolean imFenster,
                               boolean imKampf) {
        return explosionen == Gegnerwerte.Explosionen.GESPERRT && (imFenster || imKampf);
    }

    /**
     * Kein Betten-Kaese, wenn gewollt [R49b F49b, F49d]: bei {@code explosionen: gesperrt}
     * schaden Bett, Seelenanker und eigene Endkristalle dem Drachen im Kampfgebiet
     * ({@code kampf-radius} um das Portal) am Abend nicht ({@link #sperreWirkt}). Vor dem
     * Zaehlen (HIGH), der Hinweis geht an Spieler nahe der Explosion.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimExplosionAmDrachen(EntityDamageEvent ereignis) {
        if (!(ereignis.getEntity() instanceof EnderDragon drache)) {
            return;
        }
        Entity von = ereignis instanceof EntityDamageByEntityEvent d ? d.getDamager() : null;
        boolean kristall = von instanceof EnderCrystal;
        if (!explosionOhneSchaden(ereignis.getCause(), von != null, kristall,
                kristall && heilkristalle.containsKey(von.getUniqueId()))) {
            return;
        }
        Gegnerwerte w = werte.get();
        World welt = drache.getWorld();
        Gegnerwerte.Auftritt a = w.an() ? auftritt(w, welt) : null;
        DragonBattle kampf = welt.getEnderDragonBattle();
        if (a == null || kampf == null || kampf.getEndPortalLocation() == null) {
            return;
        }
        boolean imFenster = a.takt() != null && a.takt().termin() != null
                && a.takt().termin().fenster(jetzt.get(), zone.get(),
                a.kampfHoechstensMinuten()) != null;
        if (!sperreWirkt(a.uebernahme().explosionen(), imFenster,
                gegnerwache.imKampf(drache.getUniqueId()))) {
            return;
        }
        Location portal = kampf.getEndPortalLocation();
        Location hier = drache.getLocation();
        if (!amPortal(portal.getX(), portal.getZ(), hier.getX(), hier.getZ(),
                Math.max(1, a.uebernahme().kampfRadius()))) {
            return;
        }
        ereignis.setCancelled(true);
        Location wo = von != null ? von.getLocation()
                : ereignis instanceof EntityDamageByBlockEvent b && b.getDamager() != null
                ? b.getDamager().getLocation() : hier;
        long nun = jetzt.get().toEpochMilli();
        for (Player p : welt.getPlayers()) {
            if (p.getLocation().distanceSquared(wo) > 256.0) {
                continue;
            }
            Long zuletzt = explosionGesagt.get(p.getUniqueId());
            if (zuletzt == null || nun - zuletzt >= EXPLOSION_HINWEIS_MS) {
                explosionGesagt.put(p.getUniqueId(), nun);
                gegnerwache.sendeAn(p, GegnerSatz.DRACHE_EXPLOSION, Einsatz.keine());
            }
        }
    }

    /**
     * Das Drachenei des ERSTEN Sieges [R49b F49b]. Paper ruft das Ereignis bei jedem Sieg,
     * bei spaeteren schon abgebrochen - {@code ignoreCancelled} laesst also nur das Ei des
     * Erstsiegs durch. Ist ein Bezwinger gemerkt (erstsieg-ei: bezwinger, gueltiger Sieg),
     * bekommt er es (Inventar, sonst Abholfach) und am Portal entsteht keins. Sonst bleibt
     * es am Portal - nie verloren, nie doppelt.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimEi(io.papermc.paper.event.block.DragonEggFormEvent ereignis) {
        if (gegnerwache.gibErstsiegEi(ereignis.getBlock().getWorld().getUID(),
                new ItemStack(Material.DRAGON_EGG))) {
            ereignis.setCancelled(true);
        }
    }

    /**
     * Der Stand des Drachenabends [R49b F49b] fuer /termine und die Drachenwartin: der
     * angezeigte Termin (das laufende Fenster, sonst der naechste Beginn), das laufende
     * Fenster (oder null), Dauer, Topf, Mindestanteil und Rettungsnetz.
     */
    record Abendstand(Instant termin, Gegnerwerte.Fenster laeuft, int minuten, long topf,
                      int mindestProzent, int netz) {
    }

    /** Der Stand aus gegner.yml [R49b F49b] - rein; null ohne Drachenabend. */
    static Abendstand abendstand(Gegnerwerte w, Instant nun, ZoneId z) {
        if (w == null || !w.an()) {
            return null;
        }
        for (String welt : new java.util.TreeSet<>(w.welten().keySet())) {
            Gegnerwerte.Auftritt a = Gegnerwache.vanillaAuftritt(w, welt, "ender_dragon");
            if (a == null || a.takt().form() != Gegnerwerte.Taktform.TERMIN) {
                continue;
            }
            Gegnerwerte.Termin t = a.takt().termin();
            Gegnerwerte.Fenster f = t.fenster(nun, z, a.kampfHoechstensMinuten());
            Gegnerwerte.Art art = w.arten().get(a.art());
            int netz = a.uebernahme().netzHoechstens() > 0 ? a.uebernahme().netzHoechstens()
                    : w.netzHoechstens();
            return new Abendstand(f != null ? f.beginn() : t.naechsterBeginn(nun, z), f,
                    a.kampfHoechstensMinuten(), art == null ? 0L : art.topf(),
                    w.anteil().spielerSchadenMindestProzent(), netz);
        }
        return null;
    }

    /** Der Stand jetzt [R49b F49b]. */
    Abendstand abendstand() {
        return abendstand(werte.get(), jetzt.get(), zone.get());
    }

    /** "Samstag, 19.12., 20:00" in Ortszeit [R49b F49b]. */
    static String terminText(Instant termin, ZoneId z) {
        return termin.atZone(z).format(TERMIN_DATUM);
    }

    /** "21:00" in Ortszeit [R49b F49b]. */
    static String uhrzeit(Instant zeit, ZoneId z) {
        return zeit.atZone(z).format(UHRZEIT);
    }

    /** Der Termin fuer die Zeile in /termine [R49b F49b] - null ohne Drachenabend. */
    String terminZeile() {
        Abendstand a = abendstand();
        return a == null ? null : terminText(a.termin(), zone.get());
    }
}
