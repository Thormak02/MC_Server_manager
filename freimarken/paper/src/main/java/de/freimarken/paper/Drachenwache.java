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
        // [R52 B52] Fuer /termine und die Drachenwartin: ein kampffaehiger Drache (nicht im
        // Sterben) oder ein Weckablauf - dann heisst es nach einem Fall wieder "laeuft".
        boolean kampffaehig = lebt
                && kampf.getEnderDragon().getPhase() != EnderDragon.Phase.DYING;
        // [R55 G55] Ohne Spieler im Ende ist das Drachenwesen entladen (getEnderDragon null,
        // auch wenn er lebt) - dann bleibt der Merker, wie er ist (drachenSicht).
        merkeDrachenDa(name, arenaGeladen(welt, kampf.getEndPortalLocation()), kampffaehig,
                kampf.getRespawnPhase() != DragonBattle.RespawnPhase.NONE, fenster.ende());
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
            merkeGefallen(ereignis.getEntity().getWorld()); // [R52 B52]
        }
    }

    /**
     * Die Zeilen fuer den Startbericht [R49 F, V49 2]: je Drachenwelt der Live-Zustand -
     * Erstdrache lebt, besiegt, Phase, Tore. Null-sicher. [R55 G55] Dazu bei
     * {@code erstsieg-ei: ausstellen} das Ei-Podest ({@link #podestBericht}) - beim Start und
     * bei {@code /freimarken neuladen} (FreimarkenPlugin.berichtRunde49 laeuft an beiden
     * Stellen).
     */
    List<String> bericht() {
        java.util.ArrayList<String> aus = new java.util.ArrayList<>();
        Gegnerwerte w = werte.get();
        for (World welt : Bukkit.getWorlds()) {
            Gegnerwerte.Auftritt a = auftritt(w, welt);
            if (a == null) {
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
            if (a.uebernahme() != null) {
                String podest = podestBericht(welt.getName(), a.uebernahme().erstsiegEi(),
                        a.uebernahme().eiPodest(), kampf.hasBeenPreviouslyKilled());
                if (podest != null) {
                    aus.add(podest);
                }
            }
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
     * bekommt er es (Inventar, sonst Abholfach) und am Portal entsteht keins. [R51 E51] Ist
     * ein Podest gemerkt (erstsieg-ei: ausstellen, gueltiger Sieg), steht das Ei ERST auf dem
     * Podest, DANN entsteht keins am Portal. Sonst bleibt es am Portal - nie verloren, nie
     * doppelt.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimEi(io.papermc.paper.event.block.DragonEggFormEvent ereignis) {
        if (gegnerwache.gibErstsiegEi(ereignis.getBlock().getWorld().getUID(),
                new ItemStack(Material.DRAGON_EGG))) {
            ereignis.setCancelled(true);
        } else if (stelleAus(gegnerwache.nimmPodest(ereignis.getBlock().getWorld().getUID()))) {
            ereignis.setCancelled(true);
        }
    }

    // ------------------------------------------------- [R51 E51] Das Ei auf dem Podest

    /**
     * Setzt das Ei auf das Podest [R51 E51] - null, wenn es dort steht, sonst der Grund.
     * Die Probe gibt eine Attrappe herein; im Spiel {@link #setzeEiAufPodest}.
     */
    interface Podestsetzer {
        String setze(Gegnerwerte.Eipodest podest);
    }

    private Podestsetzer podestsetzer = this::setzeEiAufPodest;

    /** Fuer die Probe [R51 E51]: ein anderer Podestsetzer. */
    void gibPodestsetzer(Podestsetzer setzer) {
        this.podestsetzer = setzer;
    }

    /**
     * Stellt das Ei des Erstsiegs auf das Podest [R51 E51]. True nur, wenn es DORT steht -
     * erst dann bricht {@link #beimEi} das Ei am Portal ab. Ohne Podest: false. Scheitert das
     * Setzen: false und WARNING mit Grund - das Ei bleibt am Portal.
     */
    boolean stelleAus(Gegnerwerte.Eipodest podest) {
        if (podest == null) {
            return false;
        }
        String grund;
        try {
            grund = podestsetzer.setze(podest);
        } catch (RuntimeException fehler) {
            grund = "Stoerung " + fehler.getClass().getSimpleName();
        }
        if (grund != null) {
            log.warning("Drachenabend: Drachenei des Erstsiegs NICHT ausgestellt auf "
                    + podest.text() + " (" + grund + ") - es bleibt am Portal.");
            return false;
        }
        log.info("Drachenabend: Drachenei des Erstsiegs ausgestellt auf " + podest.text()
                + ".");
        return true;
    }

    /**
     * Was die Pruefung des Podests ergab [R55 G55]: {@code grund} null - bereit, {@code block}
     * ist der Platz des Eies (Luft, darunter tragend). Sonst der Grund; {@code weltFehlt}: die
     * Welt ist (noch) nicht geladen - im Bericht kein Fehlalarm, geprueft wird beim Erstsieg.
     */
    record Podestbefund(org.bukkit.block.Block block, String grund, boolean weltFehlt) {
        /** Ein Hindernis an einer geladenen Welt (oder eine Stoerung). */
        static Podestbefund hindernis(String grund) {
            return new Podestbefund(null, grund, false);
        }
    }

    /**
     * Prueft das Podest, OHNE etwas zu setzen [R55 G55] - fuer den Bericht bei Start und
     * {@code /freimarken neuladen}. Die Probe gibt eine Attrappe herein; im Spiel
     * {@link #pruefePodest}.
     */
    interface Podestpruefer {
        Podestbefund pruefe(Gegnerwerte.Eipodest podest);
    }

    private Podestpruefer podestpruefer = this::pruefePodest;

    /** Fuer die Probe [R55 G55]: ein anderer Podestpruefer. */
    void gibPodestpruefer(Podestpruefer pruefer) {
        this.podestpruefer = pruefer;
    }

    /**
     * Die Pruefung des Podests [R51 E51, R55 G55 herausgezogen] - setzt nichts: Welt nach dem
     * Namen (geladen), Hoehe und Weltgrenze, der Block Luft (laedt den Chunk), darunter ein
     * tragender Block (sonst fiele das Ei). Beim Erstsieg aus {@link #setzeEiAufPodest}, fuer
     * den Bericht ueber {@link #podestBericht}.
     */
    Podestbefund pruefePodest(Gegnerwerte.Eipodest p) {
        World welt = null;
        for (World w : Bukkit.getWorlds()) {
            if (p.welt().equals(weltname.apply(w))) {
                welt = w;
                break;
            }
        }
        if (welt == null) {
            return new Podestbefund(null, "Welt " + p.welt() + " nicht geladen", true);
        }
        if (p.y() <= welt.getMinHeight() || p.y() >= welt.getMaxHeight()) {
            return Podestbefund.hindernis("Hoehe " + p.y() + " ausserhalb der Welt");
        }
        if (!welt.getWorldBorder().isInside(new Location(welt, p.x() + 0.5, p.y(),
                p.z() + 0.5))) {
            return Podestbefund.hindernis("ausserhalb der Weltgrenze");
        }
        org.bukkit.block.Block block = welt.getBlockAt(p.x(), p.y(), p.z());
        if (!block.isEmpty()) {
            return Podestbefund.hindernis("dort steht " + block.getType().getKey().getKey()
                    + ", keine Luft");
        }
        org.bukkit.block.Block unten = block.getRelative(org.bukkit.block.BlockFace.DOWN);
        if (unten.isEmpty() || unten.isLiquid() || unten.isReplaceable()) {
            return Podestbefund.hindernis("darunter " + unten.getType().getKey().getKey()
                    + " - das Ei fiele");
        }
        return new Podestbefund(block, null, false);
    }

    /**
     * Das Ei auf das Podest [R51 E51]: erst {@link #pruefePodest} [R55 G55], dann setzen und
     * nachlesen. Null, wenn das Ei dort steht, sonst der Grund.
     */
    private String setzeEiAufPodest(Gegnerwerte.Eipodest p) {
        Podestbefund befund = pruefePodest(p);
        if (befund.grund() != null) {
            return befund.grund();
        }
        org.bukkit.block.Block block = befund.block();
        RuntimeException stoerung = null;
        try {
            block.setType(Material.DRAGON_EGG);
        } catch (RuntimeException fehler) {
            // [R51 Nachlese] Wirft es erst NACH dem Schreiben, steht das Ei schon - dann gilt
            // es als gesetzt, sonst bliebe auch das Portal-Ei (zwei Eier).
            stoerung = fehler;
        }
        if (block.getType() == Material.DRAGON_EGG) {
            if (stoerung != null) {
                log.warning("Drachenabend: Stoerung " + stoerung.getClass().getSimpleName()
                        + " beim Setzen des Eies auf " + p.text() + " - es steht trotzdem.");
            }
            return null;
        }
        return stoerung == null ? "Block nicht gesetzt"
                : "Stoerung " + stoerung.getClass().getSimpleName();
    }

    /**
     * Ob der Bericht das Podest prueft [R55 G55] - rein. Dieselbe Bedingung wie
     * {@link Gegnerwache#eiAusstellen} ohne den Sieg: {@code ausstellen}, ein Podest, der
     * Drache nie besiegt (danach gibt es kein Ei mehr).
     */
    static boolean podestGefragt(Gegnerwerte.Erstsiegei modus, Gegnerwerte.Eipodest podest,
                                 boolean vorherBesiegt) {
        return modus == Gegnerwerte.Erstsiegei.AUSSTELLEN && podest != null && !vorherBesiegt;
    }

    /**
     * Die Zeile zum Ei-Podest im Bericht [R55 G55] - rein. Bereit; die Welt (noch) nicht
     * geladen: ein neutraler Hinweis, kein Fehlalarm (geprueft wird beim Erstsieg); sonst der
     * Grund und dass das Ei beim Erstsieg am Portal bliebe.
     */
    static String podestZeile(String drachenwelt, Gegnerwerte.Eipodest p, Podestbefund b) {
        String kopf = "Drachenabend " + drachenwelt + ": Ei-Podest " + p.text();
        if (b.grund() == null) {
            return kopf + " bereit";
        }
        if (b.weltFehlt()) {
            return kopf + " - " + b.grund() + ", geprueft wird beim Erstsieg";
        }
        return kopf + " NICHT bereit (" + b.grund() + ") - beim Erstsieg bliebe das Ei am Portal";
    }

    /**
     * Das Ei-Podest im Bericht [R55 G55] - beim Start und bei {@code /freimarken neuladen}
     * (beide rufen {@link #bericht}), nicht erst beim Erstsieg. Null, wenn nicht gefragt
     * ({@link #podestGefragt}). Setzt nichts. Ein echtes Hindernis zusaetzlich als WARNING;
     * fehlt nur die Welt, keins. Eine Stoerung beim Pruefen gilt als Hindernis.
     */
    String podestBericht(String drachenwelt, Gegnerwerte.Erstsiegei modus,
                         Gegnerwerte.Eipodest podest, boolean vorherBesiegt) {
        if (!podestGefragt(modus, podest, vorherBesiegt)) {
            return null;
        }
        Podestbefund befund;
        try {
            befund = podestpruefer.pruefe(podest);
        } catch (RuntimeException fehler) {
            befund = Podestbefund.hindernis("Stoerung " + fehler.getClass().getSimpleName());
        }
        String zeile = podestZeile(drachenwelt, podest, befund);
        if (befund.grund() != null && !befund.weltFehlt()) {
            log.warning(zeile + " (gegner.yml ei-podest pruefen).");
        }
        return zeile;
    }

    /**
     * Der Stand des Drachenabends [R49b F49b] fuer /termine und die Drachenwartin: der
     * angezeigte Termin (das laufende Fenster, sonst der naechste Beginn), das laufende
     * Fenster (oder null), Dauer, Topf, Mindestanteil und Rettungsnetz.
     */
    record Abendstand(Instant termin, Gegnerwerte.Fenster laeuft, int minuten, long topf,
                      int mindestProzent, int netz, boolean besiegt, boolean vorbei) {
        /** [R50 B50] Ohne "heute schon besiegt" - wie bisher. */
        Abendstand(Instant termin, Gegnerwerte.Fenster laeuft, int minuten, long topf,
                   int mindestProzent, int netz) {
            this(termin, laeuft, minuten, topf, mindestProzent, netz, false, false);
        }

        /** [R52 B52] Ohne "heute vorbei" (Drache gefallen, Topf verfallen) - wie in R50. */
        Abendstand(Instant termin, Gegnerwerte.Fenster laeuft, int minuten, long topf,
                   int mindestProzent, int netz, boolean besiegt) {
            this(termin, laeuft, minuten, topf, mindestProzent, netz, besiegt, false);
        }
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

    /**
     * Der Stand jetzt [R49b F49b] - [R50 B50] mit "heute schon besiegt": der Platz im
     * Gegnerbuch ist im Fenster VERBRAUCHT (Speicher, keine Datenbank). [R52 B52] Mit "heute
     * vorbei": geweckt, gefallen, kein Kampf (Platz nicht BELEGT), kein Drache da - alles
     * aus dem Speicher (Gegnerbuch und Takt), die Welt wird hier nicht gefragt.
     */
    Abendstand abendstand() {
        Instant nun = jetzt.get();
        ZoneId z = zone.get();
        return stand(werte.get(), nun, z, a -> new Abendwissen(
                buch.platz(a, nun, z) == Gegnerbuch.Platzstand.VERBRAUCHT,
                schonGeweckt(buch, a.welt(), a.art(), nun),
                schonGefallen(buch, a.welt(), a.art(), nun),
                buch.platz(a, nun, z) == Gegnerbuch.Platzstand.BELEGT,
                drachenDa(a.welt(), nun)));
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

    // ------------------------------------------------------------------ [R50 B50]
    // Der Rest des Drachenabends: "heute schon besiegt", Blockschutz im Kampfgebiet,
    // das Ei auf dem Podest.

    /** Der Drachenauftritt mit Termin [R50 B50] - wie {@link #abendstand(Gegnerwerte,
     * Instant, ZoneId)} ihn waehlt (erste Welt nach Namen); null ohne Drachenabend. */
    static Gegnerwerte.Auftritt abendAuftritt(Gegnerwerte w) {
        if (w == null || !w.an()) {
            return null;
        }
        for (String welt : new java.util.TreeSet<>(w.welten().keySet())) {
            Gegnerwerte.Auftritt a = Gegnerwache.vanillaAuftritt(w, welt, "ender_dragon");
            if (a != null && a.takt().form() == Gegnerwerte.Taktform.TERMIN) {
                return a;
            }
        }
        return null;
    }

    /**
     * Der Stand mit "heute schon besiegt" [R50 B50] - rein. Ist der Platz im laufenden
     * Fenster verbraucht ({@code verbraucht}: ein gueltiger Sieg mit Topf), laeuft nichts
     * mehr: kein "Geh ins Ende!", sondern der NAECHSTE Termin und {@code besiegt}. Ein Sieg
     * unter 70 % (VERFALLEN) verbraucht den Platz nicht und zaehlt hier nicht (dafuer
     * [R52 B52] {@link #stand}: "heute vorbei").
     */
    static Abendstand abendstand(Gegnerwerte w, Instant nun, ZoneId z,
                                 java.util.function.Predicate<Gegnerwerte.Auftritt> verbraucht) {
        return verbraucht == null ? abendstand(w, nun, z) : stand(w, nun, z,
                a -> new Abendwissen(verbraucht.test(a), false, false, false, false));
    }

    /** Ob der Drachenabend heute schon besiegt ist [R50 B50] - fuer /termine. */
    boolean heuteBesiegt() {
        Abendstand a = abendstand();
        return a != null && a.besiegt();
    }

    // ------------------------------------------------------------------ [R52 B52]
    // Der Drachenabend nach einem VERFALLENEN Sieg: "heute vorbei" statt "Geh ins Ende!".

    /** Was /termine und die Drachenwartin zeigen [R52 B52] - siehe {@link #lage}. */
    enum Abendlage { KEIN_FENSTER, LAEUFT, BESIEGT, VORBEI }

    /**
     * Die Lage des Drachenabends [R52 B52] - rein, fuer /termine und die Drachenwartin.
     * Ausserhalb des Fensters: KEIN_FENSTER (der naechste Termin). Platz verbraucht (ein
     * gueltiger Sieg mit Topf): BESIEGT. In diesem Fenster geweckt UND gefallen (Phase DYING),
     * kein Kampf haelt den Platz und kein Drache ist da (lebend oder im Weckablauf): VORBEI -
     * der Takt weckt an diesem Abend keinen zweiten (der Topf ist verfallen). Sonst LAEUFT:
     * solange ein Drache lebt oder ein Kampf laeuft, und nach einer Flucht (der Drache lebt,
     * nur gefallen zaehlt).
     */
    static Abendlage lage(boolean fensterOffen, boolean verbraucht, boolean geweckt,
                          boolean gefallen, boolean kampfLaeuft, boolean drachenDa) {
        if (!fensterOffen) {
            return Abendlage.KEIN_FENSTER;
        }
        if (verbraucht) {
            return Abendlage.BESIEGT;
        }
        if (geweckt && gefallen && !kampfLaeuft && !drachenDa) {
            return Abendlage.VORBEI;
        }
        return Abendlage.LAEUFT;
    }

    /**
     * Was der Speicher im offenen Fenster weiss [R52 B52]: Platz VERBRAUCHT, schon geweckt
     * ({@link #schonGeweckt}), schon gefallen ({@link #schonGefallen}), ein Kampf haelt den
     * Platz (BELEGT), ein Drache da (der letzte Takt, {@link #drachenDa}).
     */
    record Abendwissen(boolean verbraucht, boolean geweckt, boolean gefallen,
                       boolean kampfLaeuft, boolean drachenDa) {
    }

    /**
     * Der Stand mit "heute schon besiegt" und "heute vorbei" [R52 B52] - rein. Nur im
     * offenen Fenster fragt er {@code wissen}; BESIEGT und VORBEI zeigen den NAECHSTEN Termin
     * (laeuft = null), damit nennen /termine und der Knopf der Wartin ihn von selbst.
     */
    static Abendstand stand(Gegnerwerte w, Instant nun, ZoneId z,
                            Function<Gegnerwerte.Auftritt, Abendwissen> wissen) {
        Abendstand a = abendstand(w, nun, z);
        if (a == null || a.laeuft() == null || wissen == null) {
            return a;
        }
        Gegnerwerte.Auftritt auf = abendAuftritt(w);
        Abendwissen s = auf == null ? null : wissen.apply(auf);
        Abendlage l = s == null ? Abendlage.LAEUFT : lage(true, s.verbraucht(), s.geweckt(),
                s.gefallen(), s.kampfLaeuft(), s.drachenDa());
        if (l != Abendlage.BESIEGT && l != Abendlage.VORBEI) {
            return a;
        }
        return new Abendstand(auf.takt().termin().naechsterBeginn(nun, z), null, a.minuten(),
                a.topf(), a.mindestProzent(), a.netz(), l == Abendlage.BESIEGT,
                l == Abendlage.VORBEI);
    }

    /** Ob der Drachenabend heute vorbei ist [R52 B52] - gefallen, Topf verfallen; /termine. */
    boolean heuteVorbei() {
        Abendstand a = abendstand();
        return a != null && a.vorbei();
    }

    /** Der Schluessel der Zeile "in diesem Fenster fiel der Drache" [R52 B52]. */
    static String gefallen(String art) {
        return art + "#gefallen";
    }

    /**
     * Merkt neustartfest (Abklingzeile bis Fensterende), dass der Drache in diesem Fenster
     * gefallen ist [R52 B52] - wie {@link #merkeDrache}. Gelesen wird nur der Speicher.
     */
    static void merkeGefallen(Gegnerbuch buch, String welt, String art, Instant nun,
                              Instant fensterEnde) {
        if (!buch.frei(welt, gefallen(art), nun)) {
            return;
        }
        long sekunden = Math.max(60L, fensterEnde.getEpochSecond() - nun.getEpochSecond());
        buch.verbrauche(welt, gefallen(art), nun, (int) Math.min(Integer.MAX_VALUE,
                (sekunden + 59L) / 60L));
    }

    /** Ob der Drache in diesem Fenster schon gefallen ist [R52 B52]. */
    static boolean schonGefallen(Gegnerbuch buch, String welt, String art, Instant nun) {
        return !buch.frei(welt, gefallen(art), nun);
    }

    /**
     * Der Drache dieser Welt erreicht die Phase DYING [R52 B52]: gleich ob gueltig, verfallen
     * oder ohne Kampf - im offenen Fenster gemerkt (VERBRAUCHT geht in {@link #lage} vor).
     * Der Sterbende zaehlt ab jetzt nicht mehr als "Drache da". Ausserhalb des Fensters nichts.
     */
    void merkeGefallen(World welt) {
        Gegnerwerte w = werte.get();
        Gegnerwerte.Auftritt a = welt == null || w == null || !w.an() ? null : auftritt(w, welt);
        if (a == null || a.takt().form() != Gegnerwerte.Taktform.TERMIN) {
            return;
        }
        Instant nun = jetzt.get();
        Gegnerwerte.Fenster f = a.takt().termin().fenster(nun, zone.get(),
                a.kampfHoechstensMinuten());
        if (f == null) {
            return;
        }
        String name = weltname.apply(welt);
        drachenDaBis.remove(name);
        merkeGefallen(buch, name, a.art(), nun, f.ende());
    }

    /**
     * Je Welt: bis wann (Fensterende) der letzte Takt einen kampffaehigen Drachen oder einen
     * Weckablauf sah [R52 B52] - nur im Speicher, fuer {@link #lage}.
     */
    private final Map<String, Instant> drachenDaBis =
            new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Was der Takt ueber den Drachen weiss [R55 G55] - rein. Ein kampffaehiger Drache (nicht
     * im Sterben) oder ein Weckablauf: TRUE, da. Sonst nur bei geladener Arena
     * ({@link #arenaGeladen}) FALSE, keiner da. Ist die Arena entladen (niemand im Ende),
     * gibt {@code getEnderDragon()} null, auch wenn der Drache lebt: null - unbekannt, der
     * Merker bleibt, wie er ist. Den Fall merkt weiter {@link #merkeGefallen(World)} (DYING).
     *
     * <p>Bekannte Grenzen: Verschwindet der Drache OHNE die Phase DYING (etwa {@code /kill})
     * oder bricht ein Weckablauf ab, merkt das niemand als Fall; verlassen danach alle das Ende
     * vor dem naechsten Takt, bleibt "da" bis Fensterende. Der Merker liegt nur im Speicher:
     * Neustart im Fenster, ein zweiter Drache lebt, niemand im Ende - dann zeigen /termine und
     * die Wartin "heute vorbei", bis jemand das Ende betritt und ein Takt ihn sieht.
     */
    static Boolean drachenSicht(boolean arenaGeladen, boolean kampffaehig, boolean weckablauf) {
        if (kampffaehig || weckablauf) {
            return Boolean.TRUE;
        }
        return arenaGeladen ? Boolean.FALSE : null;
    }

    /**
     * Ob die Arena geladen ist [R55 G55]: der Chunk des End-Portals (ohne Portal: Chunk 0,0)
     * UND seine Wesen. Erst {@code isChunkLoaded}, dann {@code getChunkAt} - umgekehrt laede
     * schon die Frage den Chunk.
     */
    static boolean arenaGeladen(World welt, Location portal) {
        int cx = portal == null ? 0 : portal.getBlockX() >> 4;
        int cz = portal == null ? 0 : portal.getBlockZ() >> 4;
        return welt.isChunkLoaded(cx, cz) && welt.getChunkAt(cx, cz).isEntitiesLoaded();
    }

    /** Was der Takt sah [R55 G55]: Arena, Drache, Weckablauf - siehe {@link #drachenSicht}. */
    void merkeDrachenDa(String welt, boolean arenaGeladen, boolean kampffaehig,
                        boolean weckablauf, Instant fensterEnde) {
        merkeDrachenDa(welt, drachenSicht(arenaGeladen, kampffaehig, weckablauf), fensterEnde);
    }

    /**
     * Was der Takt sah [R52 B52]: ein Drache da (bis Fensterende) - oder keiner. [R55 G55]
     * null: unbekannt (Arena entladen) - der Merker bleibt, wie er ist.
     */
    void merkeDrachenDa(String welt, Boolean da, Instant fensterEnde) {
        if (welt == null || da == null) {
            return;
        }
        if (da && fensterEnde != null) {
            drachenDaBis.put(welt, fensterEnde);
        } else {
            drachenDaBis.remove(welt);
        }
    }

    /** Ob der letzte Takt in diesem Fenster einen Drachen sah [R52 B52]. */
    boolean drachenDa(String welt, Instant nun) {
        Instant bis = welt == null ? null : drachenDaBis.get(welt);
        return bis != null && nun.isBefore(bis);
    }

    /**
     * Ob die Bloecke hier heil bleiben [R50 B50] - rein: Schalter {@code bloecke} der Art
     * enderdrache nicht {@code vanilla} (ab Werk {@code nie}) und der Ort im Kampfgebiet.
     */
    static boolean schuetzt(Gegnerwerte.Bloecke schalter, boolean imKampfgebiet) {
        return imKampfgebiet && schalter != Gegnerwerte.Bloecke.VANILLA;
    }

    /**
     * Der Blockschutz im Kampfgebiet [R50 B50] - WELTSCHUTZ, keine Kampfregel: immer, auch
     * ausserhalb des Abends und ohne lebenden Drachen. Kampfgebiet = {@code kampf-radius}
     * (waagerecht) um das End-Portal einer Welt mit Drachenauftritt.
     */
    boolean blockschutz(Location wo) {
        if (wo == null || wo.getWorld() == null) {
            return false;
        }
        Gegnerwerte w = werte.get();
        if (w == null || !w.an()) {
            return false;
        }
        World welt = wo.getWorld();
        Gegnerwerte.Auftritt a = auftritt(w, welt);
        Gegnerwerte.Art art = a == null ? null : w.arten().get(a.art());
        DragonBattle kampf = welt.getEnderDragonBattle();
        if (art == null || a.uebernahme() == null || kampf == null
                || kampf.getEndPortalLocation() == null) {
            return false;
        }
        Location portal = kampf.getEndPortalLocation();
        return schuetzt(art.schalter().bloecke(), amPortal(portal.getX(), portal.getZ(),
                wo.getX(), wo.getZ(), Math.max(1, a.uebernahme().kampfRadius())));
    }

    /**
     * Bett und Seelenanker im Kampfgebiet [R50 B50]: eine Explosion ohne Wesen als Quelle
     * ist ein BlockExplodeEvent (javap ServerExplosion: ohne source callBlockExplodeEvent).
     * Die Bloecke bleiben heil (Liste leeren, nicht abbrechen) - der Schaden an Spielern und
     * am Drachen bleibt.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimBlockKnall(org.bukkit.event.block.BlockExplodeEvent ereignis) {
        if (blockschutz(ereignis.getBlock().getLocation())) {
            ereignis.blockList().clear();
        }
    }

    /**
     * Endkristalle im Kampfgebiet [R50 B50] - selbst gesetzte wie die der Saeulen: ihre
     * Explosion hat den Kristall als Quelle (EntityExplodeEvent). Bloecke heil, Schaden bleibt.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimKristallKnall(org.bukkit.event.entity.EntityExplodeEvent ereignis) {
        if (ereignis.getEntity() instanceof EnderCrystal
                && blockschutz(ereignis.getLocation())) {
            ereignis.blockList().clear();
        }
    }

    /**
     * Kein Explosionsfeuer im Kampfgebiet [R50 B50]: Ursache EXPLOSION (javap
     * CraftEventFactory.callBlockIgniteEvent(Level, BlockPos, Explosion) aus
     * ServerExplosion.createFire) - Bettfeuer. Das Feuer der Saeulenkristalle (Ursache
     * ENDER_CRYSTAL) bleibt wie in Minecraft.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimKnallfeuer(org.bukkit.event.block.BlockIgniteEvent ereignis) {
        if (ereignis.getCause() == org.bukkit.event.block.BlockIgniteEvent.IgniteCause.EXPLOSION
                && blockschutz(ereignis.getBlock().getLocation())) {
            ereignis.setCancelled(true);
        }
    }
}
