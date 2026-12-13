package de.freimarken.paper;

import com.destroystokyo.paper.event.entity.EndermanAttackPlayerEvent;
import de.freimarken.kern.Bausteinrechnung;
import de.freimarken.kern.Bausteintakt;
import de.freimarken.kern.Gegnerablage;
import de.freimarken.kern.Gegnerbeute;
import de.freimarken.kern.Gegnerbuch;
import de.freimarken.kern.Gegnerort;
import de.freimarken.kern.Gegnertopf;
import de.freimarken.kern.Gegnerwerte;
import de.freimarken.kern.Gegnerwerte.Art;
import de.freimarken.kern.Gegnerwerte.Auftritt;
import de.freimarken.kern.Gegnerwerte.Ortsregel;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.damage.DamageSource;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.Hoglin;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.PiglinAbstract;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityBreedEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.EntityTameEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.entity.ExplosionPrimeEvent;
import org.bukkit.event.entity.PlayerLeashEntityEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerShearEntityEvent;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.EntitiesUnloadEvent;
import org.bukkit.event.world.LootGenerateEvent;
import org.bukkit.inventory.BlockInventoryHolder;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

/**
 * DIE GEGNERWACHE [12.12.2026, Q45, Minibosse G2] - die Laufzeit: drei Wege des
 * Erscheinens (wild, Lockmittel, Truhenwache), ein Takt fuer alle Kaempfe (Bausteine,
 * Leine, Rettungsnetz, Bossleiste, Rueckzug), der Sieg mit Topf und persoenlicher Beute,
 * die Sperren (Zaehmen, Zucht, Anleinen, Scheren, Umbenennen, Reiten) und der Riegel
 * "kein Block": Ein markiertes Wesen und seine Geschosse aendern nie einen Block.
 *
 * <p><b>Das heisse Ereignis</b> ({@code CreatureSpawnEvent}) fragt in dieser Reihenfolge:
 * Welt, Grundart, Wurf, Abklingzeit (Speicher), erst dann die Ortsregel - nie die Datenbank.
 * Jeder Weg fragt dieselbe {@link Gegnerort}-Regel.
 *
 * <p><b>Ein Neustart</b> laesst die Kampfzeile OFFEN: Der naechste Start erstattet das
 * Lockmittel ({@link Gegnerbuch#erstatteNachNeustart}). Bosse werden nie gespeichert
 * ({@code setPersistent(false)}); eine Waise aus einem frueheren Lauf entfernt das Laden.
 */
final class Gegnerwache implements Listener, Bausteintafel.Kampfhand {

    /** Was die Ortsregel und die Insel-Stufe wissen muessen - das Plugin fuellt es. */
    interface Ortsfrage {
        /** Die Lage einer Welt (Name wie unter welten:) - null, wenn es keine gibt. */
        Gegnerort.Lage lage(String welt);

        /** Die Stufe der Insel an diesem Ort, wenn sie diesem Spieler gehoert - sonst -1. */
        int inselstufe(String welt, int x, int z, UUID spieler);
    }

    /**
     * Was die Wache vom Rest des Plugins braucht [Q45 G4] - gesetzt ueber
     * {@link #gibAnbindung}; ohne sie gilt: keine Zweitkonten bekannt, niemand ist Jaeger,
     * kein Abholfach (dann liegt der Ueberlauf zu Fuessen).
     */
    interface Anbindung {
        /** Die ANDEREN Konten mit gemeinsamer Adresse - darf blockieren (asynchron gerufen). */
        default java.util.Set<UUID> teilen(UUID spieler) {
            return java.util.Set.of();
        }

        /** Ob dieser Spieler diesen Beruf haelt (Zwischenspeicher, synchron). */
        default boolean haeltBeruf(UUID spieler, String beruf) {
            return false;
        }

        /**
         * Schaltet diese Titel (Kosmetik-Posten) frei [Q45 G3] - im Hauptfaden; die Antwort
         * nennt die NEU freigeschalteten.
         */
        default List<String> verleihe(UUID spieler, List<String> kosmetik) {
            return List.of();
        }

        /** Legt Stuecke ins Abholfach - wirft bei einer Stoerung. */
        default void insFach(UUID spieler, List<ItemStack> stuecke) {
            throw new IllegalStateException("kein Abholfach");
        }
    }

    private volatile Anbindung anbindung = new Anbindung() {
    };
    private final Plugin plugin;
    private final Supplier<Gegnerwerte> werte;
    private final Gegnerbuch buch;
    private final Supplier<Sprache> sprache;
    private final Function<World, String> weltname;
    private final Ortsfrage ortsfrage;
    private final LongSupplier millis;
    private final Supplier<Instant> jetzt;
    private final Logger log;
    private final Random zufall = new Random();
    /** Je Serverlauf neu - ein Boss mit anderer Generation ist eine Waise. */
    private final String generation = Long.toString(new Random().nextLong() & Long.MAX_VALUE,
            36);
    private final Map<UUID, Gegnerkampf> kaempfe = new LinkedHashMap<>();
    private final Map<UUID, Gegnerkampf> gefolgeZu = new HashMap<>();
    private final Map<UUID, Gegnerkampf> gluecks = new LinkedHashMap<>();
    private final Map<UUID, Long> gluecksBis = new HashMap<>();
    /**
     * DER ELITE-TAKT [13.12.2026, G47]: die geladenen besonderen Mobs, je ein Eintrag OHNE
     * Kampfzeile (wie die Glueckstiere). Eingetragen beim Aufwerten und beim Laden eines
     * Chunks (gespeicherte Wesen kommen nach Entladen und Neustart zurueck), ausgetragen beim
     * Tod, beim Entladen, wenn ungueltig und beim Abschalten - das Wesen selbst bleibt (es
     * ist ein normales, gespeichertes Wesen). Ihr Takt laeuft nur, wenn ein Spieler in der
     * groessten Reichweite ihrer Takt-Bausteine ist; Gefolge rufen sie nie.
     */
    private final Map<UUID, Gegnerkampf> elite = new LinkedHashMap<>();
    /**
     * Wer gerade ein Lockmittel im Vorlauf hat [Q45 Nachtlauf]: je Spieler EIN Vorlauf, und
     * jeder belegt einen Platz unter hoechstens-gleichzeitig ({@link #belegt}). Sonst
     * verbraucht ein gehaltener Rechtsklick mehrere Lockmittel und ruft mehrere Bosse.
     */
    private final java.util.Set<UUID> imVorlauf = new java.util.HashSet<>();
    /** Nur fuer Proben: plant statt des Bukkit-Planers (null = Bukkit). */
    private java.util.function.ObjLongConsumer<Runnable> planer;
    private BukkitTask takt;

    Gegnerwache(Plugin plugin, Supplier<Gegnerwerte> werte, Gegnerbuch buch,
                Supplier<Sprache> sprache, Function<World, String> weltname,
                Ortsfrage ortsfrage, LongSupplier millis, Supplier<Instant> jetzt, Logger log) {
        this.plugin = plugin;
        this.werte = werte;
        this.buch = buch;
        this.sprache = sprache;
        this.weltname = weltname;
        this.ortsfrage = ortsfrage;
        this.millis = millis;
        this.jetzt = jetzt;
        this.log = log;
    }

    /** Die Anbindung an Zweitkonten, Berufe und Abholfach [Q45 G4] - einmal beim Start. */
    void gibAnbindung(Anbindung neu) {
        if (neu != null) {
            anbindung = neu;
        }
    }

    /** Startet den Takt - einmal. */
    void starte() {
        long ticks = Math.max(1, werte.get().taktTicks());
        takt = Bukkit.getScheduler().runTaskTimer(plugin, this::takt, ticks, ticks);
    }

    /**
     * Beendet alles - Bosse und Gefolge verschwinden, die Kampfzeilen bleiben OFFEN (der
     * naechste Start erstattet Lockmittel).
     */
    void beende() {
        if (takt != null) {
            takt.cancel();
            takt = null;
        }
        for (Gegnerkampf k : new ArrayList<>(kaempfe.values())) {
            entferne(k);
        }
        kaempfe.clear();
        gefolgeZu.clear();
        for (Gegnerkampf e : elite.values()) {
            endeElite(e);
        }
        elite.clear();
        for (Gegnerkampf g : gluecks.values()) {
            g.boss.remove();
        }
        gluecks.clear();
        gluecksBis.clear();
    }

    int laufende() {
        return kaempfe.size();
    }

    /** Wie viele besondere Mobs im Elite-Takt stehen [G47] - fuer Proben. */
    int eliteImTakt() {
        return elite.size();
    }

    /** Belegte Plaetze: laufende Kaempfe UND Lockmittel im Vorlauf - fuer jeden Weg. */
    private int belegt() {
        return kaempfe.size() + imVorlauf.size();
    }

    /** Nur fuer Proben: ein eigener Planer statt Bukkit.getScheduler. */
    void gibPlaner(java.util.function.ObjLongConsumer<Runnable> neu) {
        planer = neu;
    }

    // ------------------------------------------------------------------ Kampfhand

    @Override
    public List<Player> teilnehmer(Gegnerkampf k) {
        Location hier = k.boss.getLocation();
        double r = werte.get().leine() * 2.0;
        double r2 = r * r;
        List<Player> aus = new ArrayList<>();
        for (Player p : hier.getWorld().getPlayers()) {
            if (p.isDead() || p.getGameMode() == GameMode.SPECTATOR
                    || p.getGameMode() == GameMode.CREATIVE) {
                continue;
            }
            if (p.getLocation().distanceSquared(hier) <= r2) {
                aus.add(p);
            }
        }
        return aus;
    }

    @Override
    public void spaeter(long ticks, Runnable tat) {
        if (planer != null) {
            planer.accept(tat, Math.max(1L, ticks));
            return;
        }
        Bukkit.getScheduler().runTaskLater(plugin, tat, Math.max(1L, ticks));
    }

    @Override
    public LivingEntity rufe(Gegnerkampf k, EntityType typ, Location wo, double groesse,
                             int lebensdauerSekunden) {
        Entity e = wo.getWorld().spawnEntity(wo, typ, CreatureSpawnEvent.SpawnReason.CUSTOM,
                x -> {
                    Gegnermarke.markiereGegner(x, k.art.name(), generation, true);
                    x.setPersistent(false);
                    if (x instanceof LivingEntity l && groesse > 0.0 && groesse != 1.0) {
                        Bausteintafel.setze(l, "scale", groesse);
                    }
                    if (x instanceof Hoglin h) {
                        h.setImmuneToZombification(true);
                    }
                    if (x instanceof PiglinAbstract pa) {
                        pa.setImmuneToZombification(true);
                    }
                });
        if (!(e instanceof LivingEntity l)) {
            e.remove();
            return null;
        }
        k.gefolge.add(l.getUniqueId());
        k.gefolgeBis.put(l.getUniqueId(), jetztMs() + 1000L * Math.max(5, lebensdauerSekunden));
        gefolgeZu.put(l.getUniqueId(), k);
        if (l instanceof Mob mob) {
            Player ziel = Bausteintafel.ziel(this, k, werte.get().leine() * 2, false);
            if (ziel != null) {
                mob.setTarget(ziel);
            }
        }
        return l;
    }

    @Override
    public long jetztMs() {
        return millis.getAsLong();
    }

    // ------------------------------------------------------------------ Erscheinen

    /** WILD: ein natuerlicher Spawn wird selten ersetzt (Boss) oder aufgewertet (Elite). */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimErscheinen(CreatureSpawnEvent ereignis) {
        if (ereignis.getSpawnReason() != CreatureSpawnEvent.SpawnReason.NATURAL) {
            return;
        }
        Gegnerwerte w = werte.get();
        if (!w.an()) {
            return;
        }
        Location wo = ereignis.getLocation();
        String welt = weltname.apply(wo.getWorld());
        Map<String, Auftritt> liste = welt == null ? null : w.welten().get(welt);
        if (liste == null || liste.isEmpty()) {
            return;
        }
        String wesen = ereignis.getEntityType().getKey().getKey();
        World ww = wo.getWorld();
        String biom = ww.getBiome(wo).getKey().getKey();
        boolean nacht = !ww.isDayTime();
        boolean gewitter = ww.isThundering();
        for (Auftritt a : liste.values()) {
            if (a.wild() == null || !a.wild().passt(wesen, biom, wo.getBlockY(), nacht,
                    gewitter)) {
                continue;
            }
            if (zufall.nextInt(1000) >= a.wild().chancePromille()) {
                continue;
            }
            Art art = w.arten().get(a.art());
            if (art == null) {
                continue;
            }
            if (art.stufe().istBoss()) {
                if (versucheWild(w, welt, a, art, wo)) {
                    ereignis.setCancelled(true);
                    return;
                }
                continue;
            }
            if (art.stufe() == Gegnerwerte.Stufe.GLUECKSTIER && hatGlueckstier(welt)) {
                continue;
            }
            if (a.ort() != Ortsregel.OFFEN) {
                Player naechster = naechster(wo, w.leine() * 3);
                if (!Gegnerort.erlaubt(ortsfrage.lage(welt), wo.getBlockX(), wo.getBlockZ(), 0,
                        a.ort(), naechster == null ? null : naechster.getUniqueId())) {
                    continue;
                }
            }
            werteAuf(ereignis.getEntity(), art, welt);
            return;
        }
    }

    private boolean versucheWild(Gegnerwerte w, String welt, Auftritt a, Art art, Location wo) {
        if (belegt() >= w.hoechstensGleichzeitig()) {
            return false;
        }
        Instant nun = jetzt.get();
        if (!buch.frei(welt, art.name(), nun)) {
            return false;
        }
        Player naechster = naechster(wo, w.leine() * 3);
        if (naechster == null) {
            return false;
        }
        if (!ortErlaubt(w, welt, a, wo, naechster.getUniqueId())) {
            return false;
        }
        if (!starteBoss(w, art, a, welt, wo, Gegnerablage.Weg.WILD, null, 0L, null)) {
            return false;
        }
        buch.verbrauche(welt, art.name(), nun, a.abklingzeitMinuten());
        return true;
    }

    /** Die Ortsregel samt Insel-Stufe - EIN Ort fuer alle drei Wege. */
    private boolean ortErlaubt(Gegnerwerte w, String welt, Auftritt a, Location wo, UUID wer) {
        if (!Gegnerort.erlaubt(ortsfrage.lage(welt), wo.getBlockX(), wo.getBlockZ(), w.leine(),
                a.ort(), wer)) {
            return false;
        }
        if (a.mindestInselstufe() > 0) {
            return wer != null && ortsfrage.inselstufe(welt, wo.getBlockX(), wo.getBlockZ(), wer)
                    >= a.mindestInselstufe();
        }
        return true;
    }

    /** LOCKMITTEL: Rechtsklick mit einem Lockmittel ruft den Boss - nach dem Vorlauf. */
    @EventHandler(priority = EventPriority.NORMAL)
    public void beimLocken(PlayerInteractEvent ereignis) {
        if (ereignis.getAction() != Action.RIGHT_CLICK_AIR
                && ereignis.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        ItemStack stueck = ereignis.getItem();
        String artname = Gegnermarke.lockmittel(stueck);
        if (artname == null) {
            return;
        }
        // Beide Haende sperren den Vanilla-Gebrauch des Grundgegenstands [Q45 G4]; locken
        // geht nur mit der Haupthand.
        ereignis.setCancelled(true);
        if (ereignis.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Player p = ereignis.getPlayer();
        // Je Spieler EIN Vorlauf [Q45 Nachtlauf]: ein gehaltener Rechtsklick wiederholt den
        // Gebrauch etwa alle 4 Ticks - jede Wiederholung naehme sonst ein Stueck mehr.
        if (imVorlauf.contains(p.getUniqueId())) {
            sende(p, GegnerSatz.LOCKMITTEL_LAEUFT, Einsatz.keine());
            return;
        }
        Gegnerwerte w = werte.get();
        String welt = weltname.apply(p.getWorld());
        Auftritt a = welt == null ? null : w.auftritt(welt, artname);
        Art art = w.arten().get(artname);
        if (!w.an() || a == null || art == null || !a.lockmittel() || !art.hatLockmittel()) {
            sende(p, GegnerSatz.LOCKMITTEL_WELT, Einsatz.keine());
            return;
        }
        if (belegt() >= w.hoechstensGleichzeitig()) {
            sende(p, GegnerSatz.LOCKMITTEL_VOLL, Einsatz.keine());
            return;
        }
        Location wo = p.getLocation();
        if (a.mindestInselstufe() > 0 && ortsfrage.inselstufe(welt, wo.getBlockX(),
                wo.getBlockZ(), p.getUniqueId()) < a.mindestInselstufe()) {
            sende(p, GegnerSatz.LOCKMITTEL_INSELSTUFE, Einsatz.von("stufe",
                    a.mindestInselstufe()));
            return;
        }
        if (!ortErlaubt(w, welt, a, wo, p.getUniqueId())) {
            sende(p, GegnerSatz.LOCKMITTEL_ORT, Einsatz.keine());
            return;
        }
        // Die Kampfzeile ZUERST [Q45 G4], OFFEN mit dem bezahlten Preis: Endet der Server im
        // Vorlauf, erstattet der naechste Start den Preis - das Stueck geht nie verloren.
        long preis = Gegnermarke.lockmittelPreis(stueck, art.lockmittelPreis());
        UUID kampf;
        try {
            kampf = buch.beginne(welt, art.name(), Gegnerablage.Weg.LOCKMITTEL,
                    p.getUniqueId(), preis, jetzt.get());
        } catch (RuntimeException fehler) {
            log.log(Level.WARNING, "Gegner: Lockmittel-Kampf nicht angelegt (" + fehler
                    .getClass().getSimpleName() + ") - das Lockmittel bleibt.", fehler);
            sende(p, GegnerSatz.LOCKMITTEL_STOERUNG, Einsatz.keine());
            return;
        }
        UUID wer = p.getUniqueId();
        imVorlauf.add(wer);
        // Das Lockmittel geht JETZT weg (ein Stueck); scheitert der Boss, kommt es zurueck.
        ItemStack eins = stueck.clone();
        eins.setAmount(1);
        stueck.setAmount(stueck.getAmount() - 1);
        int sekunden = w.vorlaufSekunden();
        sende(p, GegnerSatz.LOCKMITTEL_VORLAUF, Einsatz.von("name", art.anzeige())
                .mit("sekunden", sekunden));
        Location fest = wo.clone();
        for (int s = 0; s < sekunden; s++) {
            spaeter(20L * s + 1L, () -> fest.getWorld().spawnParticle(Particle.WITCH, fest, 30,
                    1.5, 1.0, 1.5, 0.0));
        }
        spaeter(20L * sekunden + 1L, () -> {
            // Den eigenen Platz ZUERST freigeben - auch wenn danach etwas wirft.
            imVorlauf.remove(wer);
            Gegnerwerte jetzt = werte.get();
            Player da = Bukkit.getPlayer(wer);
            boolean gut = da != null && belegt() < jetzt.hoechstensGleichzeitig()
                    && ortErlaubt(jetzt, welt, a, fest, wer)
                    && starteBoss(jetzt, art, a, welt, fest, Gegnerablage.Weg.LOCKMITTEL,
                    wer, preis, kampf);
            if (!gut) {
                zurueck(wer, kampf, eins);
            }
        });
    }

    /**
     * Der Vorlauf scheiterte [Q45 G4]: Erst die Zeile schliessen, DANN das Stueck zurueck.
     * Schliesst sie nicht (Stoerung oder schon zu), bleibt sie OFFEN, und der naechste Start
     * erstattet den Preis - das Stueck dazu zurueck waere doppelt.
     */
    private void zurueck(UUID wer, UUID kampf, ItemStack eins) {
        boolean zu;
        try {
            zu = buch.rueckzug(kampf);
        } catch (RuntimeException fehler) {
            log.log(Level.WARNING, "Gegner: Lockmittel-Kampf nicht geschlossen (" + fehler
                    .getClass().getSimpleName() + ") - der naechste Start erstattet den"
                    + " Preis.", fehler);
            return;
        }
        if (!zu) {
            return;
        }
        Player p = Bukkit.getPlayer(wer);
        if (p != null) {
            gib(p, List.of(eins));
            sende(p, GegnerSatz.LOCKMITTEL_ORT, Einsatz.keine());
            return;
        }
        // Abgemeldet im Vorlauf: ins Abholfach. (singletonList: die Probe 45q-p14 gibt
        // kein echtes Stueck herein und muss den Aufruf trotzdem sehen.)
        try {
            anbindung.insFach(wer, java.util.Collections.singletonList(eins));
        } catch (RuntimeException fehler) {
            log.log(Level.SEVERE, "Gegner: Lockmittel " + Gegnermarke.lockmittel(eins) + " von "
                    + wer + " kam nicht ins Abholfach (" + fehler.getClass().getSimpleName()
                    + ") - bitte von Hand zurueckgeben.", fehler);
        }
    }

    /** TRUHENWACHE: das ERSTE Fuellen einer Strukturtruhe (je Truhe einmal). */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimFuellen(LootGenerateEvent ereignis) {
        if (ereignis.isPlugin() || !(ereignis.getEntity() instanceof Player p)) {
            return;
        }
        Gegnerwerte w = werte.get();
        String welt = weltname.apply(ereignis.getWorld());
        Map<String, Auftritt> liste = welt == null ? null : w.welten().get(welt);
        if (!w.an() || liste == null) {
            return;
        }
        String tabelle = ereignis.getLootTable().getKey().getKey();
        Location wo = ort(ereignis.getInventoryHolder(), p);
        for (Auftritt a : liste.values()) {
            if (a.truhenwache() == null || !a.truhenwache().truhen().contains(tabelle)) {
                continue;
            }
            if (zufall.nextInt(100) >= a.truhenwache().prozent()) {
                continue;
            }
            Art art = w.arten().get(a.art());
            Instant nun = jetzt.get();
            if (art == null || belegt() >= w.hoechstensGleichzeitig()
                    || !buch.frei(welt, art.name(), nun)
                    || !ortErlaubt(w, welt, a, wo, p.getUniqueId())) {
                continue;
            }
            if (starteBoss(w, art, a, welt, wo, Gegnerablage.Weg.TRUHENWACHE, null, 0L, null)) {
                buch.verbrauche(welt, art.name(), nun, a.abklingzeitMinuten());
                return;
            }
        }
    }

    private static Location ort(InventoryHolder halter, Player p) {
        if (halter instanceof BlockInventoryHolder b) {
            Location ueber = b.getBlock().getLocation().add(0.5, 1.0, 0.5);
            if (ueber.getBlock().isPassable() && ueber.clone().add(0, 1, 0).getBlock().isPassable()) {
                return ueber;
            }
        }
        return p.getLocation();
    }

    /**
     * Setzt einen Boss - Kampfzeile ZUERST (sonst gaebe es nichts zu erstatten). Das
     * Lockmittel bringt seine Zeile schon mit ({@code vorhanden}, seit dem Rechtsklick
     * OFFEN); scheitert der Boss dann, schliesst {@link #zurueck} sie.
     */
    private boolean starteBoss(Gegnerwerte w, Art art, Auftritt a, String welt, Location wo,
                               Gegnerablage.Weg weg, UUID beschwoerer, long preis,
                               UUID vorhanden) {
        EntityType typ = EntityType.fromName(art.basis());
        if (typ == null || !typ.isAlive()) {
            return false;
        }
        UUID id = vorhanden;
        if (id == null) {
            try {
                id = buch.beginne(welt, art.name(), weg, beschwoerer, preis, jetzt.get());
            } catch (RuntimeException fehler) {
                log.log(Level.WARNING, "Gegner: Kampf nicht angelegt (" + fehler.getClass()
                        .getSimpleName() + ") - kein Boss.", fehler);
                return false;
            }
        }
        Entity e = wo.getWorld().spawnEntity(wo, typ, CreatureSpawnEvent.SpawnReason.CUSTOM,
                x -> {
                    Gegnermarke.markiereGegner(x, art.name(), generation, false);
                    x.setPersistent(false);
                    if (x instanceof LivingEntity l) {
                        ruesteAus(l, art);
                        l.setRemoveWhenFarAway(false);
                    }
                });
        if (!(e instanceof LivingEntity boss) || !e.isValid()) {
            e.remove();
            if (vorhanden == null) {
                buch.rueckzug(id);
            }
            return false;
        }
        BossBar leiste = BossBar.bossBar(Component.text(art.anzeige()), 1.0F,
                BossBar.Color.RED, BossBar.Overlay.PROGRESS);
        // Der Anker steht auf festem Boden - ein Flieger, der in der Luft erschien, haette
        // sonst Leine und Rettungsnetz in der Luft.
        Gegnerkampf k = new Gegnerkampf(id, art, a, welt, weg, beschwoerer, boss,
                aufBoden(wo), leiste, w.netzWelten().contains(welt), jetztMs());
        kaempfe.put(boss.getUniqueId(), k);
        double r2 = Math.pow(w.ankuendigungRadius(), 2);
        for (Player p : wo.getWorld().getPlayers()) {
            if (p.getLocation().distanceSquared(wo) <= r2) {
                sende(p, GegnerSatz.ANKUENDIGUNG, Einsatz.von("name", art.anzeige()));
            }
        }
        return true;
    }

    /** Der Ort auf dem festen Boden darunter (bis 48 Bloecke) - sonst der Ort selbst. */
    static Location aufBoden(Location wo) {
        Location l = wo.clone();
        int unten = Math.max(wo.getWorld().getMinHeight(), wo.getBlockY() - 48);
        for (int y = wo.getBlockY(); y >= unten; y--) {
            l.setY(y);
            if (l.getBlock().getType().isSolid()) {
                return new Location(wo.getWorld(), wo.getX(), y + 1.0, wo.getZ());
            }
        }
        return wo.clone();
    }

    /** Attribute, Ausruestung, Name - fuer Bosse und besondere Mobs. */
    private static void ruesteAus(LivingEntity l, Art art) {
        art.attribute().forEach((name, wert) -> Bausteintafel.setze(l, name, wert));
        AttributeInstance max = l.getAttribute(Attribute.MAX_HEALTH);
        if (max != null) {
            l.setHealth(max.getValue());
        }
        EntityEquipment ausr = l.getEquipment();
        if (ausr != null) {
            Material kopf = Material.matchMaterial(art.ausruestung().getOrDefault("kopf", ""));
            if (kopf != null && kopf.isItem()) {
                ausr.setHelmet(new ItemStack(kopf));
                ausr.setHelmetDropChance(0.0F);
            }
            Material hand = Material.matchMaterial(art.ausruestung().getOrDefault("hand", ""));
            if (hand != null && hand.isItem()) {
                ausr.setItemInMainHand(new ItemStack(hand));
                ausr.setItemInMainHandDropChance(0.0F);
            }
        }
        l.customName(Component.text(art.anzeige()));
        l.setCustomNameVisible(true);
        if (l instanceof Hoglin h) {
            h.setImmuneToZombification(true);
        }
        if (l instanceof PiglinAbstract pa) {
            pa.setImmuneToZombification(true);
        }
    }

    /** Ein natuerliches Wesen wird besonderer Mob oder Glueckstier. */
    private void werteAuf(LivingEntity l, Art art, String welt) {
        Gegnermarke.markiereElite(l, art.name(), art.lohnFaktor());
        ruesteAus(l, art);
        if (art.stufe() == Gegnerwerte.Stufe.ELITE) {
            trageEliteEin(l, art, welt);
        }
        if (art.stufe() == Gegnerwerte.Stufe.GLUECKSTIER) {
            Gegnerkampf g = new Gegnerkampf(null, art, null, welt, Gegnerablage.Weg.WILD, null,
                    l, l.getLocation(), null, false, jetztMs());
            gluecks.put(l.getUniqueId(), g);
            gluecksBis.put(l.getUniqueId(), jetztMs() + 1000L * Math.max(10,
                    art.lebensdauerSekunden()));
        }
    }

    /**
     * Ein besonderer Mob in den Elite-Takt [G47] - ohne Kampfzeile, ohne Leine. In einer
     * Welt mit Rettungsnetz gilt auch fuer ihn: stoss nie, zug nie ueber einem Abgrund.
     */
    private void trageEliteEin(LivingEntity l, Art art, String welt) {
        boolean netz = welt != null && werte.get().netzWelten().contains(welt);
        elite.put(l.getUniqueId(), new Gegnerkampf(null, art, null, welt,
                Gegnerablage.Weg.WILD, null, l, l.getLocation(), null, netz, jetztMs()));
    }

    /** Ein besonderer Mob verlaesst den Takt: Reste seiner Wirkungen weg (nicht er selbst). */
    private void endeElite(Gegnerkampf e) {
        if (!e.boss.isValid()) {
            return;
        }
        for (Gegnerwerte.Baustein b : e.art.bausteine()) {
            Bausteintafel.Wirkung wirkung = Bausteintafel.TAFEL.get(b.typ());
            if (wirkung == null) {
                continue;
            }
            try {
                wirkung.ende(e.boss, b);
            } catch (RuntimeException fehler) {
                log.log(Level.FINE, "Gegner: Ende des Bausteins " + b.typ() + " gestoert",
                        fehler);
            }
        }
    }

    private boolean hatGlueckstier(String welt) {
        for (Gegnerkampf g : gluecks.values()) {
            if (welt.equals(g.welt) && g.boss.isValid()) {
                return true;
            }
        }
        return false;
    }

    private static Player naechster(Location wo, double radius) {
        double r2 = radius * radius;
        Player best = null;
        double bestD = Double.MAX_VALUE;
        for (Player p : wo.getWorld().getPlayers()) {
            double d = p.getLocation().distanceSquared(wo);
            if (d <= r2 && d < bestD && p.getGameMode() != GameMode.SPECTATOR) {
                best = p;
                bestD = d;
            }
        }
        return best;
    }

    // ------------------------------------------------------------------ Takt

    void takt() {
        Gegnerwerte w = werte.get();
        long nun = jetztMs();
        for (Gegnerkampf k : new ArrayList<>(kaempfe.values())) {
            try {
                taktKampf(w, k, nun);
            } catch (RuntimeException fehler) {
                log.log(Level.WARNING, "Gegner: Takt eines Kampfes gestoert ("
                        + fehler.getClass().getSimpleName() + ")", fehler);
            }
        }
        for (Map.Entry<UUID, Gegnerkampf> e : new ArrayList<>(elite.entrySet())) {
            // Je besonderem Mob geschuetzt [G47], wie die Glueckstiere.
            try {
                taktElite(e.getKey(), e.getValue(), nun);
            } catch (RuntimeException fehler) {
                log.log(Level.WARNING, "Gegner: Takt eines besonderen Mobs gestoert ("
                        + fehler.getClass().getSimpleName() + ")", fehler);
            }
        }
        for (Map.Entry<UUID, Gegnerkampf> e : new ArrayList<>(gluecks.entrySet())) {
            // Je Glueckstier geschuetzt [Q45 G4]: ein Wurf bricht nicht den ganzen Takt ab.
            try {
                taktGlueck(e.getKey(), e.getValue(), nun);
            } catch (RuntimeException fehler) {
                log.log(Level.WARNING, "Gegner: Takt eines Glueckstiers gestoert ("
                        + fehler.getClass().getSimpleName() + ")", fehler);
            }
        }
    }

    private void taktGlueck(UUID u, Gegnerkampf g, long nun) {
        if (!g.boss.isValid() || nun >= gluecksBis.getOrDefault(u, 0L)) {
            gluecks.remove(u);
            gluecksBis.remove(u);
            if (g.boss.isValid()) {
                g.boss.getWorld().spawnParticle(Particle.POOF, g.boss.getLocation(), 15,
                        0.4, 0.4, 0.4, 0.02);
                g.boss.remove();
            }
            return;
        }
        bausteine(g, nun, 100.0, false);
        partikel(g);
    }

    /**
     * Der Takt EINES besonderen Mobs [G47]: ungueltig -> ausgetragen; kein Spieler in der
     * Wachreichweite -> nichts (eine Frage); sonst seine Takt-Bausteine (ohne Ruf) und seine
     * Partikel.
     */
    private void taktElite(UUID u, Gegnerkampf e, long nun) {
        if (!e.boss.isValid()) {
            elite.remove(u);
            return;
        }
        int wach = Bausteinrechnung.wachReichweite(Bausteintafel.imTakt(e.art));
        if (naechster(e.boss.getLocation(), wach) == null) {
            return;
        }
        AttributeInstance max = e.boss.getAttribute(Attribute.MAX_HEALTH);
        double hoechst = max == null ? e.boss.getHealth() : max.getValue();
        bausteine(e, nun, e.lebenProzent(e.boss.getHealth(), hoechst), false);
        partikel(e);
    }

    private void taktKampf(Gegnerwerte w, Gegnerkampf k, long nun) {
        if (!k.boss.isValid()) {
            // Chunk entladen oder von aussen entfernt: Rueckzug ohne Auszahlung. Paper
            // meldet einen entladenen Boss auch als isDead (zum Entfernen markiert) - darum
            // KEINE Unterscheidung danach: Ein echter Sieg hat den Kampf in beimTod schon
            // synchron aus kaempfe genommen, der Takt sieht ihn nie.
            beende(k);
            return;
        }
        List<Player> dabei = teilnehmer(k);
        if (dabei.isEmpty()) {
            if (nun - k.letzterSpielerMs > 1000L * w.rueckzugSekunden()) {
                beende(k);
            }
            return;
        }
        k.letzterSpielerMs = nun;
        long taktMs = 50L * Math.max(1, w.taktTicks());
        for (Player p : dabei) {
            frageAdressen(k, p.getUniqueId());
            Gegnerkampf.Beitrag b = k.von(p.getUniqueId());
            b.anwesendMs += taktMs;
            b.anwesendMinuten = (int) (b.anwesendMs / 60_000L);
            p.showBossBar(k.leiste);
        }
        // Gruppenzuschlag: mehr Leben je weiterem Teilnehmer, der Topf bleibt.
        int n = Math.min(dabei.size(), Math.max(1, w.gruppenzuschlagBis()));
        AttributeInstance max = k.boss.getAttribute(Attribute.MAX_HEALTH);
        if (max != null && n > k.teilnehmerFuerLeben) {
            double neu = k.grundleben * (1.0 + w.gruppenzuschlagProzent() * (n - 1) / 100.0);
            double dazu = neu - max.getBaseValue();
            if (dazu > 0.0) {
                max.setBaseValue(neu);
                k.boss.setHealth(Math.min(neu, k.boss.getHealth() + dazu));
            }
            k.teilnehmerFuerLeben = n;
        }
        // Die Leine: zu weit weg -> zurueck an den Ort, voll geheilt.
        Location hier = k.boss.getLocation();
        double dx = hier.getX() - k.anker.getX();
        double dz = hier.getZ() - k.anker.getZ();
        if (!hier.getWorld().equals(k.anker.getWorld())
                || dx * dx + dz * dz > (double) w.leine() * w.leine()
                || hier.getY() < k.anker.getY() - 20.0) {
            k.boss.teleport(k.anker);
            if (max != null) {
                k.boss.setHealth(max.getValue());
            }
            for (Player p : dabei) {
                sende(p, GegnerSatz.LEINE, Einsatz.von("name", k.art.anzeige()));
            }
        } else if (!bleibt(k, hier)) {
            // Die Ortsregel im Takt [G47]: Der Punkt, an dem er GERADE steht, ist nicht
            // (mehr) erlaubt - er kehrt um, ohne Heilung (ein Flieger am Inselrand soll nicht
            // bei jedem Bogen voll heilen).
            k.boss.teleport(k.anker);
        }
        // Das Rettungsnetz: wer tief unter den Kampfort faellt, landet am Kampfort.
        if (k.netz) {
            double r = w.leine() * 2.0;
            for (Player p : k.anker.getWorld().getPlayers()) {
                Location pl = p.getLocation();
                double hx = pl.getX() - k.anker.getX();
                double hz = pl.getZ() - k.anker.getZ();
                if (k.beitraege.containsKey(p.getUniqueId()) && hx * hx + hz * hz <= r * r
                        && pl.getY() < k.anker.getY() - 30.0
                        && p.getVelocity().getY() < -0.5) {
                    rette(w, k, p);
                }
            }
        }
        double hoechst = max == null ? k.boss.getHealth() : max.getValue();
        double prozent = k.lebenProzent(k.boss.getHealth(), hoechst);
        bausteine(k, nun, prozent, true);
        k.leiste.progress((float) Math.max(0.0, Math.min(1.0, prozent / 100.0)));
        partikel(k);
        // Abgelaufenes Gefolge.
        for (UUID g : new ArrayList<>(k.gefolge)) {
            Entity e = Bukkit.getEntity(g);
            if (e == null || !e.isValid() || nun >= k.gefolgeBis.getOrDefault(g, 0L)) {
                if (e != null) {
                    e.remove();
                }
                k.gefolge.remove(g);
                k.gefolgeBis.remove(g);
                gefolgeZu.remove(g);
                continue;
            }
            // Die Leine des Gefolges [G47]: dieselbe Leine und dieselbe Ortsregel wie der
            // Boss - es folgt keinem Spieler auf fremden Grund. Zurueck an den Kampfort.
            Location gl = e.getLocation();
            double gx = gl.getX() - k.anker.getX();
            double gz = gl.getZ() - k.anker.getZ();
            if (!gl.getWorld().equals(k.anker.getWorld())
                    || gx * gx + gz * gz > (double) w.leine() * w.leine()
                    || !bleibt(k, gl)) {
                e.teleport(k.anker);
            }
        }
    }

    /**
     * Darf ein Wesen dieses Kampfes an diesem Punkt bleiben [G47]? Die EINE Ortsregel
     * ({@link Gegnerort#bleibt}); ohne Ortsfrage (nur Proben) und ohne Auftritt gibt es nichts
     * zu fragen.
     */
    private boolean bleibt(Gegnerkampf k, Location wo) {
        if (ortsfrage == null || k.auftritt == null) {
            return true;
        }
        return Gegnerort.bleibt(ortsfrage.lage(k.welt), k.anker.getBlockX(),
                k.anker.getBlockZ(), wo.getBlockX(), wo.getBlockZ(), k.auftritt.ort());
    }

    /**
     * Die Zweitkonten eines Teilnehmers [Q45 G4] - einmal je Kampf, ASYNCHRON (eine
     * Datenbankfrage gehoert nicht in ein Ereignis); die Antwort kommt im Hauptfaden an.
     * Bis dahin ist er seine eigene Gruppe.
     */
    private void frageAdressen(Gegnerkampf k, UUID spieler) {
        if (plugin == null || !k.angefragt.add(spieler)) {
            return;
        }
        Anbindung an = anbindung;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            java.util.Set<UUID> andere;
            try {
                andere = java.util.Set.copyOf(an.teilen(spieler));
            } catch (RuntimeException fehler) {
                log.log(Level.FINE, "Gegner: Zweitkonten von " + spieler + " nicht gelesen ("
                        + fehler.getClass().getSimpleName() + ")", fehler);
                return;
            }
            Bukkit.getScheduler().runTask(plugin, () -> k.adressen.put(spieler, andere));
        });
    }

    private void bausteine(Gegnerkampf k, long nun, double prozent, boolean mitGefolge) {
        for (Gegnerwerte.Baustein b : k.art.bausteine()) {
            Bausteintafel.Wirkung wirkung = Bausteintafel.TAFEL.get(b.typ());
            if (wirkung == null || !wirkung.imTakt()
                    || (!mitGefolge && wirkung.ruftGefolge())) {
                continue;
            }
            long letzte = k.zuletzt.getOrDefault(b.name(), -1L);
            if (!Bausteintakt.faellig(nun, letzte, b, prozent)) {
                continue;
            }
            k.zuletzt.put(b.name(), nun);
            try {
                wirkung.takt(this, k, b);
            } catch (RuntimeException fehler) {
                log.log(Level.FINE, "Gegner: Baustein " + b.typ() + " gestoert", fehler);
            }
        }
    }

    private static void partikel(Gegnerkampf k) {
        Particle art = Bausteintafel.partikel(k.art.partikel());
        if (art != null) {
            k.boss.getWorld().spawnParticle(art, k.boss.getEyeLocation(), 4, 0.4, 0.4, 0.4, 0.0);
        }
    }

    private void rette(Gegnerwerte w, Gegnerkampf k, Player p) {
        int mal = k.netzZaehler.merge(p.getUniqueId(), 1, Integer::sum);
        if (mal > w.netzHoechstens()) {
            if (mal == w.netzHoechstens() + 1) {
                sende(p, GegnerSatz.NETZ_AUS, Einsatz.keine());
            }
            return;
        }
        double winkel = zufall.nextDouble() * Math.PI * 2.0;
        Location ziel = k.anker.clone().add(Math.cos(winkel) * 3.0, 1.0, Math.sin(winkel) * 3.0);
        if (!ziel.getBlock().isPassable() || !Bausteintafel.bodenUnter(ziel)) {
            ziel = k.anker.clone().add(0.0, 1.0, 0.0);
        }
        p.setFallDistance(0.0F);
        p.setVelocity(new org.bukkit.util.Vector(0, 0, 0));
        p.teleport(ziel);
        p.setHealth(Math.max(1.0, p.getHealth() - w.netzSchaden()));
        sende(p, GegnerSatz.NETZ, Einsatz.von("rest", w.netzHoechstens() - mal));
    }

    /** Rueckzug ohne Auszahlung - die Abklingzeit bleibt verbraucht. */
    private void beende(Gegnerkampf k) {
        kaempfe.remove(k.boss.getUniqueId());
        for (Player p : teilnehmerOderAlle(k)) {
            sende(p, GegnerSatz.RUECKZUG, Einsatz.von("name", k.art.anzeige()));
        }
        entferne(k);
        try {
            buch.rueckzug(k.id);
        } catch (RuntimeException fehler) {
            log.log(Level.WARNING, "Gegner: Rueckzug nicht vermerkt (" + fehler.getClass()
                    .getSimpleName() + ") - der naechste Start schliesst die Zeile.", fehler);
        }
    }

    private List<Player> teilnehmerOderAlle(Gegnerkampf k) {
        List<Player> aus = new ArrayList<>();
        for (UUID u : k.beitraege.keySet()) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) {
                aus.add(p);
            }
        }
        return aus;
    }

    /** Boss, Gefolge und Bossleiste weg - ohne Buchung. */
    private void entferne(Gegnerkampf k) {
        for (UUID g : k.gefolge) {
            Entity e = Bukkit.getEntity(g);
            if (e != null) {
                e.remove();
            }
            gefolgeZu.remove(g);
        }
        k.gefolge.clear();
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.hideBossBar(k.leiste);
        }
        if (k.boss.isValid()) {
            k.boss.remove();
        }
    }

    // ------------------------------------------------------------------ Schaden

    /** Immunitaeten, Leere und Schild - vor allen anderen. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimSchaden(EntityDamageEvent ereignis) {
        Entity opfer = ereignis.getEntity();
        String ursache = ereignis.getCause().name().toLowerCase(Locale.ROOT);
        Art art = artVon(opfer);
        if (art != null) {
            if (art.immun().contains(ursache)) {
                ereignis.setCancelled(true);
                return;
            }
            Gegnerkampf k = kaempfe.get(opfer.getUniqueId());
            if (k != null && ereignis.getCause() == EntityDamageEvent.DamageCause.VOID) {
                ereignis.setCancelled(true);
                k.boss.teleport(k.anker);
                return;
            }
            // Boss ODER besonderer Mob im Elite-Takt [G47]: Schild, Schwaeche, Rueckschlag.
            Gegnerkampf ziel = k != null ? k : elite.get(opfer.getUniqueId());
            if (ziel != null) {
                Entity von = ereignis instanceof EntityDamageByEntityEvent d ? d.getDamager()
                        : null;
                Bausteintafel.Schlag schlag = new Bausteintafel.Schlag(ursache,
                        von instanceof Projectile, zurueckgeschlagen(von),
                        jetztMs());
                double schaden = ereignis.getDamage();
                for (Gegnerwerte.Baustein b : art.bausteine()) {
                    Bausteintafel.Wirkung wirkung = Bausteintafel.TAFEL.get(b.typ());
                    if (wirkung != null) {
                        schaden = wirkung.getroffen(ziel, b, schaden, schlag);
                    }
                }
                ereignis.setDamage(Math.max(0.0, schaden));
            }
            return;
        }
        if (opfer instanceof Player p && ereignis.getCause() == EntityDamageEvent.DamageCause.VOID) {
            Gegnerwerte w = werte.get();
            for (Gegnerkampf k : kaempfe.values()) {
                if (k.netz && k.beitraege.containsKey(p.getUniqueId())
                        && k.netzZaehler.getOrDefault(p.getUniqueId(), 0) < w.netzHoechstens()) {
                    ereignis.setCancelled(true);
                    rette(w, k, p);
                    return;
                }
            }
        }
    }

    /** Beitraege zaehlen und Treffer-Bausteine wirken - nach allen Entscheidungen. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void nachSchaden(EntityDamageEvent ereignis) {
        Entity opfer = ereignis.getEntity();
        double schaden = ereignis.getFinalDamage();
        Gegnerkampf k = kaempfe.get(opfer.getUniqueId());
        if (k != null) {
            k.schadenGesamt += schaden;
            if (ereignis instanceof EntityDamageByEntityEvent d) {
                Player wer = spielerHinter(d.getDamager());
                if (wer != null) {
                    frageAdressen(k, wer.getUniqueId());
                    Gegnerkampf.Beitrag b = k.von(wer.getUniqueId());
                    b.schaden += schaden;
                    b.letzterTrefferMs = jetztMs();
                }
            }
            return;
        }
        if (!(opfer instanceof Player p) || !(ereignis instanceof EntityDamageByEntityEvent d)) {
            return;
        }
        Entity quelle = d.getDamager();
        if (quelle instanceof Projectile pr && pr.getShooter() instanceof Entity schuetze) {
            quelle = schuetze;
        }
        Gegnerkampf von = kaempfe.get(quelle.getUniqueId());
        if (von == null) {
            von = gefolgeZu.get(quelle.getUniqueId());
        }
        if (von != null) {
            Gegnerkampf.Beitrag b = von.von(p.getUniqueId());
            b.abgewehrt += schaden;
            b.letzterTrefferMs = jetztMs();
        }
        Art art = artVon(quelle);
        // Boss oder besonderer Mob (Gefolge hat keine Art): seine Treffer-Bausteine.
        if (art != null && quelle instanceof LivingEntity l) {
            for (Gegnerwerte.Baustein bs : art.bausteine()) {
                Bausteintafel.Wirkung wirkung = Bausteintafel.TAFEL.get(bs.typ());
                if (wirkung != null) {
                    wirkung.treffer(l, bs, p);
                }
            }
        }
    }

    /** Heilung anderer Teilnehmer per Spritztrank zaehlt zum Beitrag des Werfers. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimTrank(PotionSplashEvent ereignis) {
        if (!(ereignis.getPotion().getShooter() instanceof Player werfer)) {
            return;
        }
        int staerke = -1;
        for (PotionEffect e : ereignis.getPotion().getEffects()) {
            if (e.getType().equals(PotionEffectType.INSTANT_HEALTH)) {
                staerke = Math.max(staerke, e.getAmplifier());
            }
        }
        if (staerke < 0) {
            return;
        }
        long nun = jetztMs();
        for (LivingEntity l : ereignis.getAffectedEntities()) {
            if (!(l instanceof Player p) || p.equals(werfer)) {
                continue;
            }
            for (Gegnerkampf k : kaempfe.values()) {
                Gegnerkampf.Beitrag b = k.beitraege.get(p.getUniqueId());
                if (b == null || nun - b.letzterTrefferMs > 10_000L) {
                    continue;
                }
                AttributeInstance max = p.getAttribute(Attribute.MAX_HEALTH);
                double fehlt = (max == null ? 20.0 : max.getValue()) - p.getHealth();
                double heil = Math.min(fehlt, (4 << staerke) * ereignis.getIntensity(p));
                if (heil > 0.0) {
                    k.von(werfer.getUniqueId()).heilung += heil;
                }
            }
        }
    }

    /**
     * Ein ZURUECKGESCHLAGENER Feuerball [G47]: ein Feuerball mit der Marke eines Gegners,
     * dessen Schuetze jetzt ein Spieler ist - sein Aufprall UND seine Explosion. Vanilla gibt
     * beiden 1000 Schaden (Ball direkt, Spieler als Verursacher); welcher Teil wie viel
     * zaehlt, sagt der Baustein rueckschlag an der Ursache.
     */
    static boolean zurueckgeschlagen(Entity von) {
        return von instanceof Fireball f && Gegnermarke.istGeschoss(f)
                && f.getShooter() instanceof Player;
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

    /** Die Art eines markierten Wesens (Boss, Gefolge: die Art des Bosses; Elite) - oder null. */
    private Art artVon(Entity e) {
        String name = null;
        String wert = Gegnermarke.gegner(e);
        if (wert != null) {
            int i = wert.lastIndexOf(':');
            name = i < 0 ? wert : wert.substring(0, i);
            if (name.endsWith(Gegnermarke.GEFOLGE)) {
                // Gefolge: kein Immun- und Bausteinschutz des Bosses.
                return null;
            }
        } else if (Gegnermarke.istElite(e)) {
            name = e.getPersistentDataContainer().get(Gegnermarke.ELITE,
                    org.bukkit.persistence.PersistentDataType.STRING);
        }
        return name == null ? null : werte.get().arten().get(name);
    }

    // ------------------------------------------------------------------ Tod

    @EventHandler(priority = EventPriority.HIGH)
    public void beimTod(EntityDeathEvent ereignis) {
        LivingEntity tot = ereignis.getEntity();
        UUID u = tot.getUniqueId();
        Gegnerkampf k = kaempfe.remove(u);
        if (k != null) {
            ereignis.getDrops().clear();
            ereignis.setDroppedExp(0);
            try {
                sieg(k);
            } catch (RuntimeException fehler) {
                log.log(Level.SEVERE, "Gegner: Sieg ueber " + k.art.name() + " nicht ausgezahlt ("
                        + fehler.getClass().getSimpleName() + ") - die Kampfzeile bleibt OFFEN.",
                        fehler);
            }
            return;
        }
        Gegnerkampf von = gefolgeZu.remove(u);
        if (von != null || Gegnermarke.istGegner(tot)) {
            if (von != null) {
                von.gefolge.remove(u);
            }
            ereignis.getDrops().clear();
            ereignis.setDroppedExp(0);
            return;
        }
        Art art = artVon(tot);
        if (art != null && Gegnermarke.istElite(tot)) {
            gluecks.remove(u);
            gluecksBis.remove(u);
            elite.remove(u);
            for (Gegnerwerte.Baustein b : art.bausteine()) {
                Bausteintafel.Wirkung wirkung = Bausteintafel.TAFEL.get(b.typ());
                if (wirkung != null) {
                    wirkung.tod(tot, b);
                }
            }
            for (Gegnerbeute.Fund f : Gegnerbeute.wirf(werte.get().beute().get(art.beute()),
                    zufall::nextInt)) {
                ItemStack s = stueck(f);
                if (s != null) {
                    ereignis.getDrops().add(s);
                }
            }
        }
    }

    /** Der Sieg: Topf teilen, im Zug auszahlen, persoenliche Beute. */
    private void sieg(Gegnerkampf k) {
        Gegnerwerte w = werte.get();
        entferne(k);
        List<Gegnertopf.Beitrag> liste = new ArrayList<>();
        // Zweitkonten als EINE Gruppe, Jaeger mit Faktor [Q45 G4].
        Map<UUID, String> gruppe = Gegnertopf.gruppen(k.beitraege.keySet(), k.adressen);
        Anbindung an = anbindung;
        String jaegerBeruf = w.anteil().jaegerBeruf();
        k.beitraege.forEach((spieler, b) -> liste.add(new Gegnertopf.Beitrag(spieler,
                gruppe.get(spieler), b.schaden, b.heilung, b.abgewehrt, b.anwesendMinuten,
                jaeger(an, spieler, jaegerBeruf))));
        Gegnertopf.Teilung t = Gegnertopf.teile(liste, k.schadenGesamt, k.art.topf(), w.anteil());
        if (!buch.sieg(k.id, t.anteile(), t.verfallen())) {
            return;
        }
        Gegnerwerte.Beutetabelle tabelle = w.beute().get(k.art.beute());
        for (Gegnertopf.Anteil a : t.anteile()) {
            Player p = Bukkit.getPlayer(a.spieler());
            if (p == null) {
                continue;
            }
            if (a.mark() > 0L) {
                sende(p, GegnerSatz.SIEG, Einsatz.von("name", k.art.anzeige())
                        .mit("mark", sprache.get().betrag(a.mark())));
            } else {
                sende(p, GegnerSatz.SIEG_OHNE_GELD, Einsatz.von("name", k.art.anzeige()));
            }
            List<ItemStack> beute = new ArrayList<>();
            for (Gegnerbeute.Fund f : Gegnerbeute.wirf(tabelle, zufall::nextInt)) {
                ItemStack s = stueck(f);
                if (s != null) {
                    beute.add(s);
                }
            }
            gib(p, beute);
        }
        if (!t.verfallen()) {
            titel(k, t.anteile());
        }
    }

    /**
     * Die Titelstufen [Q45 G3]: je Anteil die Siege in der Titelwelt zaehlen (Nebenfaden,
     * lesende Verbindung), freischalten im Hauptfaden. Ein verfallener Topf zaehlt nicht.
     */
    private void titel(Gegnerkampf k, List<Gegnertopf.Anteil> anteile) {
        Gegnerwerte.Titelwerte tw = werte.get().titel();
        String titelwelt = tw.titelwelt(k.welt);
        if (plugin == null || tw.welten().getOrDefault(titelwelt, List.of()).isEmpty()) {
            return;
        }
        java.util.Set<String> welten = tw.weltenFuer(titelwelt);
        Anbindung an = anbindung;
        for (Gegnertopf.Anteil a : anteile) {
            UUID wer = a.spieler();
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                int siege;
                try {
                    siege = buch.ablage().siege(wer, welten);
                } catch (RuntimeException fehler) {
                    log.log(Level.WARNING, "Gegner: Siege von " + wer + " nicht gelesen ("
                            + fehler.getClass().getSimpleName() + ") - Titel beim naechsten"
                            + " Sieg.", fehler);
                    return;
                }
                List<String> zu = tw.zustehend(titelwelt, siege);
                if (zu.isEmpty()) {
                    return;
                }
                Bukkit.getScheduler().runTask(plugin, () -> {
                    List<String> neu;
                    try {
                        neu = an.verleihe(wer, zu);
                    } catch (RuntimeException fehler) {
                        log.log(Level.WARNING, "Gegner: Titel fuer " + wer + " nicht"
                                + " freigeschaltet (" + fehler.getClass().getSimpleName()
                                + ") - beim naechsten Sieg erneut.", fehler);
                        return;
                    }
                    Player p = Bukkit.getPlayer(wer);
                    if (p != null && !neu.isEmpty()) {
                        sende(p, GegnerSatz.TITEL_NEU, Einsatz.von("siege", (long) siege));
                    }
                });
            });
        }
    }

    /** Haelt er den Jaeger-Beruf? Eine Stoerung heisst nein (kein Faktor). */
    private static boolean jaeger(Anbindung an, UUID spieler, String beruf) {
        try {
            return an.haeltBeruf(spieler, beruf);
        } catch (RuntimeException fehler) {
            return false;
        }
    }

    /**
     * Ins Inventar; was nicht passt, ins ABHOLFACH [Q45 G4]. Nur wenn das Fach gestoert ist,
     * liegt der Rest zu Fuessen - mit eigenem Satz.
     */
    private void gib(Player p, List<ItemStack> stuecke) {
        if (stuecke.isEmpty()) {
            return;
        }
        Map<Integer, ItemStack> rest = p.getInventory().addItem(stuecke.toArray(ItemStack[]::new));
        if (rest.isEmpty()) {
            return;
        }
        List<ItemStack> uebrig = new ArrayList<>(rest.values());
        try {
            anbindung.insFach(p.getUniqueId(), uebrig);
            sende(p, GegnerSatz.BEUTE_VOLL, Einsatz.keine());
        } catch (RuntimeException fehler) {
            log.log(Level.WARNING, "Gegner: Beute fuer " + p.getName() + " kam nicht ins"
                    + " Abholfach (" + fehler.getClass().getSimpleName() + ") - sie liegt zu"
                    + " seinen Fuessen.", fehler);
            for (ItemStack s : uebrig) {
                p.getWorld().dropItem(p.getLocation(), s);
            }
            sende(p, GegnerSatz.BEUTE_BODEN, Einsatz.keine());
        }
    }

    /** Ein Fund als Gegenstand - Material erst HIER (Naht), Anzeigename und Verzauberung. */
    static ItemStack stueck(Gegnerbeute.Fund f) {
        Material m = Material.matchMaterial(f.zeile().gegenstand());
        if (m == null || !m.isItem()) {
            return null;
        }
        ItemStack s = new ItemStack(m, Math.min(m.getMaxStackSize(), Math.max(1, f.menge())));
        ItemMeta meta = s.getItemMeta();
        if (meta != null) {
            if (!f.zeile().anzeige().isEmpty()) {
                meta.displayName(Component.text(f.zeile().anzeige()));
            }
            f.zeile().verzauberungen().forEach((name, stufe) -> {
                Enchantment e = RegistryAccess.registryAccess()
                        .getRegistry(RegistryKey.ENCHANTMENT)
                        .get(NamespacedKey.minecraft(name));
                if (e != null) {
                    meta.addEnchant(e, stufe, true);
                }
            });
            s.setItemMeta(meta);
        }
        return s;
    }

    // ------------------------------------------------------------------ Sperren

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimZaehmen(EntityTameEvent ereignis) {
        if (Gegnermarke.markiert(ereignis.getEntity())) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimZuechten(EntityBreedEvent ereignis) {
        if (Gegnermarke.markiert(ereignis.getMother()) || Gegnermarke.markiert(ereignis.getFather())) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimAnleinen(PlayerLeashEntityEvent ereignis) {
        if (Gegnermarke.markiert(ereignis.getEntity())) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimScheren(PlayerShearEntityEvent ereignis) {
        if (Gegnermarke.markiert(ereignis.getEntity())) {
            ereignis.setCancelled(true);
        }
    }

    /** Umbenennen, Futter, Sattel - jede Hand am markierten Wesen. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimAnfassen(PlayerInteractEntityEvent ereignis) {
        if (Gegnermarke.markiert(ereignis.getRightClicked())) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimReiten(EntityMountEvent ereignis) {
        if (Gegnermarke.markiert(ereignis.getMount())) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimVerwandeln(EntityTransformEvent ereignis) {
        if (Gegnermarke.markiert(ereignis.getEntity())) {
            ereignis.setCancelled(true);
        }
    }

    // ------------------------------------------------------------------ Kein Block

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void beimExplodieren(EntityExplodeEvent ereignis) {
        if (Gegnermarke.markiertOderGeschoss(ereignis.getEntity())) {
            ereignis.blockList().clear();
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void beimZuenden(ExplosionPrimeEvent ereignis) {
        Entity e = ereignis.getEntity();
        if (!Gegnermarke.markiertOderGeschoss(e)) {
            return;
        }
        ereignis.setFire(false);
        // Der Knall ohne Rueckstoss [G47]: KEINE Vanilla-Explosion - Schaden ohne Explosion,
        // dann ist das Wesen weg (wie ein Creeper nach dem Knall).
        if (e instanceof LivingEntity l) {
            Gegnerwerte.Baustein b = Bausteintafel.erster(artVon(l),
                    Bausteintafel.Wirkung::ersetztExplosion);
            if (b != null) {
                ereignis.setCancelled(true);
                try {
                    Bausteintafel.TAFEL.get(b.typ()).explosion(l, b);
                } finally {
                    elite.remove(l.getUniqueId());
                    l.remove();
                }
            }
        }
    }

    /**
     * Jedes Geschoss eines markierten Wesens bekommt die Geschossmarke [G47] - auch die der
     * Vanilla-KI (Ghast, Lohe, Skelett). Zurueckgeschlagen bleibt sie: Der Riegel "kein
     * Block" und der Rueckschlag erkennen den Feuerball dann trotz neuem Schuetzen.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimAbschuss(ProjectileLaunchEvent ereignis) {
        if (ereignis.getEntity().getShooter() instanceof Entity schuetze
                && Gegnermarke.markiert(schuetze)) {
            Gegnermarke.markiereGeschoss(ereignis.getEntity());
        }
    }

    /** Wird beim Ansehen nicht wuetend [G47]: der Baustein gelassen sagt den Angriff ab. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimAnstarren(EndermanAttackPlayerEvent ereignis) {
        if (Bausteintafel.erster(artVon(ereignis.getEntity()),
                Bausteintafel.Wirkung::gelassen) != null) {
            ereignis.setCancelled(true);
        }
    }

    /**
     * Das Boot kommt zurueck [G47, Hafenwerder]: Zerstoert ein Gegner mit dem Baustein boot
     * (oder sein Gefolge, oder ihr Geschoss) ein Boot, bricht es NICHT (kein Vanilla-Drop im
     * Wasser): Mit einem Spieler am Ruder wird es entfernt und kommt als Gegenstand zu ihm
     * (Inventar, sonst Abholfach). Ein Kistenboot und ein Boot ohne Spieler bleiben heil -
     * keine Ladung geht verloren.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimBootBruch(VehicleDestroyEvent ereignis) {
        if (!(ereignis.getVehicle() instanceof Boat boot)) {
            return;
        }
        DamageSource q = ereignis.getDamageSource();
        Art art = kampfArt(ereignis.getAttacker());
        if (art == null && q != null) {
            art = kampfArt(q.getCausingEntity());
            if (art == null) {
                art = kampfArt(q.getDirectEntity());
            }
        }
        if (Bausteintafel.erster(art, Bausteintafel.Wirkung::schuetztBoot) == null) {
            return;
        }
        ereignis.setCancelled(true);
        if (boot instanceof InventoryHolder) {
            return;
        }
        Player fahrer = null;
        for (Entity e : boot.getPassengers()) {
            if (e instanceof Player p) {
                fahrer = p;
                break;
            }
        }
        if (fahrer == null) {
            return;
        }
        Material m = boot.getBoatMaterial();
        boot.eject();
        boot.remove();
        gib(fahrer, List.of(new ItemStack(m)));
    }

    /**
     * Die Art hinter einem Wesen oder Geschoss [G47]: Boss, Gefolge (die Art seines Bosses)
     * oder besonderer Mob - oder null. Ein zurueckgeschlagenes Geschoss gehoert dem Spieler.
     */
    private Art kampfArt(Entity e) {
        if (e instanceof Projectile pr && pr.getShooter() instanceof Entity schuetze) {
            e = schuetze;
        }
        if (e == null) {
            return null;
        }
        Gegnerkampf k = kaempfe.get(e.getUniqueId());
        if (k == null) {
            k = gefolgeZu.get(e.getUniqueId());
        }
        return k != null ? k.art : artVon(e);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void beimBlockAendern(EntityChangeBlockEvent ereignis) {
        if (Gegnermarke.markiertOderGeschoss(ereignis.getEntity())) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void beimBrand(BlockIgniteEvent ereignis) {
        if (Gegnermarke.markiertOderGeschoss(ereignis.getIgnitingEntity())) {
            ereignis.setCancelled(true);
        }
    }

    // ------------------------------------------------------------------ Waisen

    /** Ein Boss oder Gefolge aus einem frueheren Lauf ist eine Waise - weg damit. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimLaden(EntitiesLoadEvent ereignis) {
        String welt = null;
        for (Entity e : ereignis.getEntities()) {
            String wert = Gegnermarke.gegner(e);
            if (wert != null && !generation.equals(Gegnermarke.generation(wert))) {
                e.remove();
                continue;
            }
            // Ein gespeicherter besonderer Mob kommt zurueck in den Elite-Takt [G47]. Ob er
            // schon gueltig ist, fragt erst der Takt (sonst haengt es an der Reihenfolge des
            // Ladens).
            if (e instanceof LivingEntity l && Gegnermarke.istElite(e)) {
                Art art = artVon(e);
                if (art != null && art.stufe() == Gegnerwerte.Stufe.ELITE
                        && !elite.containsKey(e.getUniqueId())) {
                    if (welt == null) {
                        welt = weltname.apply(e.getWorld());
                    }
                    trageEliteEin(l, art, welt);
                }
            }
        }
    }

    /** Entladen: besondere Mobs verlassen den Elite-Takt, ihre Wirkungen enden [G47]. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimEntladen(EntitiesUnloadEvent ereignis) {
        for (Entity e : ereignis.getEntities()) {
            Gegnerkampf g = elite.remove(e.getUniqueId());
            if (g != null) {
                endeElite(g);
            }
        }
    }

    private void sende(Player p, Satz satz, Einsatz einsatz) {
        Sprache s = sprache.get();
        if (s != null) {
            s.bau(satz, 1L, einsatz).forEach(p::sendMessage);
        }
    }
}
