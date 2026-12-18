package de.freimarken.paper;

import com.destroystokyo.paper.event.entity.EndermanAttackPlayerEvent;
import de.freimarken.kern.Bausteinrechnung;
import de.freimarken.kern.Bausteintakt;
import de.freimarken.kern.Gegnerablage;
import de.freimarken.kern.Gegnerbeute;
import de.freimarken.kern.Gegnerbuch;
import de.freimarken.kern.Gegnerleser;
import de.freimarken.kern.Gegnerort;
import de.freimarken.kern.Gegnertopf;
import de.freimarken.kern.Gegnerwerte;
import de.freimarken.kern.Gegnerwerte.Art;
import de.freimarken.kern.Gegnerwerte.Auftritt;
import de.freimarken.kern.Gegnerwerte.Ortsregel;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import java.time.Instant;
import java.time.ZoneId;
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
import java.util.function.Predicate;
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
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.EntityBlockFormEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityBreedEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityDropItemEvent;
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
import org.bukkit.persistence.PersistentDataType;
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
    /** [R49 F] Das Ertragsurteil des Farmschutzes (LOWEST) - die Elite-Beute fragt es. */
    private volatile Predicate<LivingEntity> ertragErlaubt = l -> true;
    /**
     * [F49 Behebung] Die Werkstatt-Sperre vorlagen-mobs: welche Vanilla-Beute nie zum
     * Bezwinger geht (Proben: keine). Die Werkstattwache filtert nur die Drops - die
     * Gegnerwache leert sie vorher und gibt die Beute direkt.
     */
    private volatile Predicate<ItemStack> beuteGesperrt = s -> false;
    /** [R49 F] Die Zone der Termine und Tagestoepfe (config.yml zeit.zone). */
    private volatile Supplier<ZoneId> zone = () -> ZoneId.of("Europe/Berlin");
    /** [R49 F] Die zuletzt gesetzten Witherschaedel - daraus der Erbauer eines Withers. */
    private final java.util.ArrayDeque<Schaedel> schaedel = new java.util.ArrayDeque<>();
    /** [R49 F] Ein Wither, dessen Bau HIGH erlaubt hat - sein Erbauer bis MONITOR. */
    private final Map<UUID, UUID> witherErbauer = new HashMap<>();

    /** Ein gesetzter Witherschaedel [R49 F]. */
    private record Schaedel(UUID welt, int x, int y, int z, UUID wer, long ms) {
    }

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

    /** [R49 F] Das Urteil des Farmschutzes - einmal beim Start (Proben: jedes erlaubt). */
    void gibFarmschutz(Predicate<LivingEntity> urteil) {
        if (urteil != null) {
            ertragErlaubt = urteil;
        }
    }

    /** [F49 Behebung] Die Vorlagen-Sperre der Werkstatt - einmal beim Start. */
    void gibVorlagenSperre(Predicate<ItemStack> gesperrt) {
        if (gesperrt != null) {
            beuteGesperrt = gesperrt;
        }
    }

    /** Die Vanilla-Beute ohne gesperrte Stuecke [F49 Behebung] - neu, die Drops bleiben. */
    static <T> List<T> ohneGesperrte(List<T> drops, Predicate<? super T> gesperrt) {
        List<T> aus = new ArrayList<>(drops);
        aus.removeIf(gesperrt);
        return aus;
    }

    /** [R49 F] Die Zone der Termine - einmal beim Start. */
    void gibZone(Supplier<ZoneId> neu) {
        if (neu != null) {
            zone = neu;
        }
    }

    /** Die Anbindung - fuer den Wochenbesten Bezwinger, der Titel ebenso verleiht [B48]. */
    Anbindung anbindung() {
        return anbindung;
    }

    /** Startet den Takt - einmal. */
    void starte() {
        long ticks = Math.max(1, werte.get().taktTicks());
        takt = Bukkit.getScheduler().runTaskTimer(plugin, this::takt, ticks, ticks);
    }

    /**
     * Beendet alles - Bosse und Gefolge verschwinden. [R50 B50] Ein Kampf mit
     * {@code erstattung} (Wither mit Erbauer) wird dabei ERSTATTET geschlossen und die
     * Erstattung geht ins Fach ({@code erstatteBeimAbschalten}); alle anderen Kampfzeilen
     * bleiben OFFEN (der naechste Start erstattet Lockmittel, der Rest geht auf RUECKZUG).
     */
    void beende() {
        if (takt != null) {
            takt.cancel();
            takt = null;
        }
        for (Gegnerkampf k : new ArrayList<>(kaempfe.values())) {
            erstatteBeimAbschalten(k);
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
        double r = kampfweite(k, werte.get());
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
        if (ereignis.getSpawnReason() == CreatureSpawnEvent.SpawnReason.BUILD_WITHER) {
            witherBau(ereignis);
            return;
        }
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
        // [R49 F] Die Hoechstdauer ist um: Der Kampf laeuft ohne Topf weiter - dann zahlt der
        // Boss wieder Jaegerlohn (Topf ODER Lohn).
        if (k.mitPlatz && !buch.haeltPlatz(k.id, jetzt.get())) {
            k.mitPlatz = false;
            Gegnermarke.setzeTopf(k.boss, false);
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
            if (k.art.schalter().leiste() != Gegnerwerte.Leiste.VANILLA) {
                p.showBossBar(k.leiste);
            }
        }
        // Gruppenzuschlag: mehr Leben je weiterem Teilnehmer, der Topf bleibt.
        int n = Math.min(dabei.size(), Math.max(1, w.gruppenzuschlagBis()));
        AttributeInstance max = k.boss.getAttribute(Attribute.MAX_HEALTH);
        if (max != null && n > k.teilnehmerFuerLeben && k.art.schalter().gruppenzuschlag()) {
            double neu = k.grundleben * (1.0 + w.gruppenzuschlagProzent() * (n - 1) / 100.0);
            double dazu = neu - max.getBaseValue();
            if (dazu > 0.0) {
                max.setBaseValue(neu);
                k.boss.setHealth(Math.min(neu, k.boss.getHealth() + dazu));
            }
            k.teilnehmerFuerLeben = n;
        }
        // Die Leine: zu weit weg -> zurueck an den Ort, voll geheilt. [R49 F] Leine und Tiefe
        // je Art (0 = keine Leine, der Drache), die Tiefe aus der Datei statt fest 20.
        int leine = k.art.leine(w.leine());
        int tiefe = k.art.leineTiefe(w.leineTiefe());
        Location hier = k.boss.getLocation();
        double dx = hier.getX() - k.anker.getX();
        double dz = hier.getZ() - k.anker.getZ();
        if (leine <= 0) {
            // keine Leine: der Kampf bleibt im Kampfgebiet (Kampfradius), der Boss fliegt frei
        } else if (!hier.getWorld().equals(k.anker.getWorld())
                || dx * dx + dz * dz > (double) leine * leine
                || hier.getY() < k.anker.getY() - tiefe) {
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
            double r = kampfweite(k, w);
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
            double gleine = leine > 0 ? leine : kampfweite(k, w) / 2.0;
            if (!gl.getWorld().equals(k.anker.getWorld())
                    || gx * gx + gz * gz > gleine * gleine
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
            // [R49b F49c] bei-phase: VOR dem Merken - ein einmal-Baustein brennt sonst ab.
            if (!Bausteintafel.phasePasst(b, Bausteintafel.drachenphase(k.boss))) {
                continue;
            }
            long letzte = k.zuletzt.getOrDefault(b.name(), -1L);
            if (!Bausteintakt.faellig(nun, letzte, b, prozent)) {
                continue;
            }
            k.zuletzt.put(b.name(), nun);
            try {
                wirkung.takt(this, k, b);
                if (mitGefolge && letzte < 0L) {
                    sagAn(k, b); // [R49b F49c] ansage: beim ersten Wirken je Kampf
                }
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
        if (mal > netzHoechstens(k, w)) {
            if (mal == netzHoechstens(k, w) + 1) {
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
        sende(p, GegnerSatz.NETZ, Einsatz.von("rest", netzHoechstens(k, w) - mal));
    }

    /**
     * Was ein Kampf beim Abschalten seinem Erbauer erstattet [F49 Behebung]: nur eine
     * Uebernahme ohne {@code bleibt} (der Wither verschwindet) mit Erbauer - die
     * {@code erstattung} der Auftrittszeile. Sonst leer.
     */
    static Map<String, Integer> erstattungBeimAbschalten(Gegnerkampf k) {
        if (k == null || k.weg != Gegnerablage.Weg.UEBERNAHME || k.beschwoerer == null
                || k.art.schalter().bleibt() || k.auftritt == null
                || k.auftritt.uebernahme() == null) {
            return Map.of();
        }
        return k.auftritt.uebernahme().erstattung();
    }

    private void erstatteBeimAbschalten(Gegnerkampf k) {
        Map<String, Integer> erstattung = erstattungBeimAbschalten(k);
        if (erstattung.isEmpty() || !schliesseErstattet(k)) {
            return;
        }
        // Alles im try: ein Fehler hier darf das Abschalten der uebrigen Kaempfe nie stoppen.
        try {
            List<ItemStack> stuecke = new ArrayList<>();
            for (Map.Entry<String, Integer> e : erstattung.entrySet()) {
                Material m = Material.matchMaterial(e.getKey());
                if (m != null && e.getValue() != null && e.getValue() > 0) {
                    stuecke.add(new ItemStack(m, e.getValue()));
                }
            }
            anbindung.insFach(k.beschwoerer, stuecke);
            log.info("Gegner: Erstattung fuer " + k.art.name() + " an " + k.beschwoerer
                    + " ins Abholfach (Abschalten).");
        } catch (RuntimeException fehler) {
            log.log(Level.SEVERE, "Gegner: Erstattung fuer " + k.art.name() + " an "
                    + k.beschwoerer + " kam nicht ins Abholfach (" + fehler.getClass()
                    .getSimpleName() + ") - bitte von Hand: " + erstattung, fehler);
        }
    }

    /**
     * [R49b F49c] Schliesst die Kampfzeile ERSTATTET, BEVOR die Erstattung ins Fach geht -
     * true nur, wenn sie eben noch OFFEN war. Dann erstattet der naechste Start
     * ({@code Gegnerwerk.erstatteNachAbsturz}) sie nicht noch einmal. Eine Stoerung: nichts
     * jetzt - die Zeile bleibt offen, der naechste Start erstattet.
     */
    private boolean schliesseErstattet(Gegnerkampf k) {
        try {
            return buch.ablage().schliesse(k.id, Gegnerablage.Stand.ERSTATTET);
        } catch (RuntimeException fehler) {
            log.log(Level.WARNING, "Gegner: Erstattung fuer " + k.art.name() + " nicht vermerkt ("
                    + fehler.getClass().getSimpleName() + ") - der naechste Start erstattet.",
                    fehler);
            return false;
        }
    }

    /**
     * [R49b F49c] Die Ansage eines Bausteins ({@code ansage:} in gegner.yml, wie geschrieben -
     * nicht klein) - oder null.
     */
    static String ansage(Gegnerwerte.Baustein b) {
        Object roh = b == null ? null : b.werte().get("ansage");
        if (roh == null || String.valueOf(roh).isBlank()) {
            return null;
        }
        return String.valueOf(roh).trim();
    }

    /** [R49b F49c] Sagt die Ansage eines Bausteins den Teilnehmern - ohne Ansage nichts. */
    private void sagAn(Gegnerkampf k, Gegnerwerte.Baustein b) {
        String text = ansage(b);
        if (text == null) {
            return;
        }
        for (Player p : teilnehmer(k)) {
            sende(p, GegnerSatz.PHASE, Einsatz.von("name", k.art.anzeige()).mit("text", text));
        }
    }

    /**
     * [R49b F49c] Der Satz zu einem abgesagten Witherbau mit den Werten aus gegner.yml: ohne
     * Mindestabstand (oder ohne Wither in der Welt) kein "mindestens 0 Bloecke"; die Grenze
     * nennt je-erbauer bzw. hoechstens-je-welt statt fester Zahlen.
     */
    static Satz witherSatz(Satz grund, Auftritt a, boolean erbauerVoll) {
        if (grund == GegnerSatz.VANILLA_WITHER_ORT
                && (a == null || a.uebernahme() == null || a.uebernahme().ankunftAbstand() <= 0)) {
            return GegnerSatz.VANILLA_WITHER_ORT_FREI;
        }
        if (grund == GegnerSatz.VANILLA_WITHER_GRENZE && !erbauerVoll) {
            return GegnerSatz.VANILLA_WITHER_GRENZE_WELT;
        }
        return grund;
    }

    private void sendeWitherGrund(Player p, Satz grund, Auftritt a, String welt, UUID erbauer) {
        boolean erbauerVoll = false;
        if (grund == GegnerSatz.VANILLA_WITHER_GRENZE && a != null && a.uebernahme() != null
                && a.uebernahme().jeErbauer() > 0) {
            int n = 0;
            for (Gegnerkampf k : kaempfe.values()) {
                if (k.art.name().equals(a.art()) && welt != null && welt.equals(k.welt)
                        && erbauer != null && erbauer.equals(k.beschwoerer)) {
                    n++;
                }
            }
            erbauerVoll = n >= a.uebernahme().jeErbauer();
        }
        Satz satz = witherSatz(grund, a, erbauerVoll);
        if (satz == GegnerSatz.VANILLA_WITHER_ORT) {
            sende(p, satz, Einsatz.von("abstand", (long) a.uebernahme().ankunftAbstand()));
        } else if (satz == GegnerSatz.VANILLA_WITHER_GRENZE
                || satz == GegnerSatz.VANILLA_WITHER_GRENZE_WELT) {
            sende(p, satz, Einsatz.von("anzahl", (long) (erbauerVoll
                    ? a.uebernahme().jeErbauer() : a.uebernahme().hoechstensJeWelt())));
        } else {
            sende(p, satz, Einsatz.keine());
        }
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
            // [R50 B50] Der naechste Start schliesst die Zeile - wie nach einem Absturz: ein
            // Wither mit Erbauer wird dann erstattet, ein Lockmittel ebenso.
            log.log(Level.WARNING, "Gegner: Rueckzug nicht vermerkt (" + fehler.getClass()
                    .getSimpleName() + ") - die Zeile bleibt OFFEN; der naechste Start schliesst"
                    + " sie wie nach einem Absturz (ein Wither mit Erbauer wird dann erstattet).",
                    fehler);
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
        entferne(k, false);
    }

    /**
     * Gefolge und Bossleiste weg; der Boss selbst [R49 F]: ein Miniboss immer, ein
     * Vanilla-Boss NIE beim Sieg (er stirbt selbst - Portal, Ei, Schwamm), sonst nur ohne
     * {@code bleibt}. Ein bleibender Vanilla-Boss (Drache, Grosser Waechter) wird wieder
     * ganz Vanilla: Marken ab, Grundleben zurueck, voll geheilt - nie {@code remove()}.
     */
    private void entferne(Gegnerkampf k, boolean sieg) {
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
        if (k.art.stufe().istVanilla()) {
            if (sieg) {
                return;
            }
            if (k.art.schalter().bleibt()) {
                gibFrei(k.boss, k.grundleben, k.art.anzeige());
                return;
            }
        }
        if (k.boss.isValid()) {
            k.boss.remove();
        }
    }

    /**
     * Der Rueckweg eines bleibenden Vanilla-Bosses [R49 F]: Marken ab, Grundleben zurueck,
     * voll geheilt, der Name der Vanilla-Leiste weg. Nie {@code remove()}.
     */
    static void gibFrei(LivingEntity l, double grundleben, String anzeige) {
        Gegnermarke.loeseVanilla(l);
        if (grundleben > 0.0) {
            AttributeInstance max = l.getAttribute(Attribute.MAX_HEALTH);
            if (max != null) {
                max.setBaseValue(grundleben);
                l.setHealth(max.getValue());
            }
        }
        if (anzeige != null && Component.text(anzeige).equals(l.customName())) {
            l.customName(null);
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
                // Absage vor allem anderen [G48]: Schaden 0 setzte lastHurt auf 0.
                for (Gegnerwerte.Baustein b : art.bausteine()) {
                    Bausteintafel.Wirkung wirkung = Bausteintafel.TAFEL.get(b.typ());
                    if (wirkung != null && wirkung.sagtAb(b, schlag)) {
                        ereignis.setCancelled(true);
                        return;
                    }
                }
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
                        && k.netzZaehler.getOrDefault(p.getUniqueId(), 0) < netzHoechstens(k, w)) {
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
        if (k == null && opfer instanceof LivingEntity lv && !(opfer instanceof Player)
                && ereignis instanceof EntityDamageByEntityEvent erst) {
            // [R49 F] Die Uebernahme beim ersten Spielertreffer (Waerter, Grosser Waechter,
            // Drache im Fenster) - der Treffer zaehlt schon.
            // [R50 B50] auch der Zuender eines Endkristalls am Drachen (ersterAusloeser).
            Player erster = ersterAusloeser(lv, erst.getDamager(), ereignis.getDamageSource());
            if (erster != null) {
                k = versucheUebernahme(lv, erster);
            }
        }
        if (k != null) {
            Player wer = ereignis instanceof EntityDamageByEntityEvent d
                    ? spielerHinter(d.getDamager()) : null;
            if (wer == null && ereignis instanceof EntityDamageByEntityEvent d
                    && kristallAmDrachen(k.boss, d.getDamager())) {
                // [R49b F49d] Plan: Explosionsschaden zaehlt fuer den Ausloeser, wenn Paper ihn
                // nennt - beim Endkristall ist das der Zuender (Bett und Anker nennen keinen).
                DamageSource q = ereignis.getDamageSource();
                wer = q != null && q.getCausingEntity() instanceof Player p ? p : null;
            }
            if (wer != null) {
                frageAdressen(k, wer.getUniqueId());
            }
            zaehle(k, schaden, ereignis.getCause().name().toLowerCase(Locale.ROOT),
                    wer == null ? null : wer.getUniqueId(), jetztMs(), werte.get().anteil());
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

    /**
     * Ein Treffer am Boss zaehlt [G48]: immer in {@code schadenGesamt}; ein Spieler dahinter
     * ({@code wer}: Nahkampf, eigenes Geschoss, auch Dornen) bekommt ihn als Beitrag. Nur
     * ein EIGENER Schlag ({@link Gegnertopf#eigenerSchlag}: mit Schaden, Ursache aus
     * {@code anteil.schlag-ursachen} - nicht Dornen, nicht ein Ei ohne Schaden) wird
     * vermerkt ({@code letzterSchlagMs} - nicht {@code letzterTrefferMs}, den auch Einstecken
     * setzt). Ohne Spieler zaehlt Brandschaden fuer den, der zuletzt selbst traf
     * ({@link Gegnertopf#brandVon}) - ohne neuen Beitrag, ohne neuen Vermerk; sonst fuer
     * niemanden.
     */
    static void zaehle(Gegnerkampf k, double schaden, String ursache, UUID wer, long nun,
                       Gegnerwerte.Anteilwerte w) {
        k.schadenGesamt += schaden;
        if (wer != null) {
            Gegnerkampf.Beitrag b = k.von(wer);
            b.schaden += schaden;
            b.letzterTrefferMs = nun;
            if (Gegnertopf.eigenerSchlag(ursache, schaden, w)) {
                k.letzterSchlagMs.put(wer, nun);
            }
            return;
        }
        UUID brand = Gegnertopf.brandVon(ursache, k.letzterSchlagMs, nun, w);
        Gegnerkampf.Beitrag b = brand == null ? null : k.beitraege.get(brand);
        if (b != null) {
            b.schaden += schaden;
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
        } else if (Gegnermarke.istVanilla(e)) {
            name = Gegnermarke.vanilla(e);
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
            // [R49 F] Die Vanilla-Beute und -Erfahrung VOR dem Leeren merken - sie gibt es
            // nur bei einem gueltigen Sieg, ins Inventar oder Abholfach.
            boolean vanilla = k.art.stufe().istVanilla();
            // [F49 Behebung] Ohne die von der Werkstatt gesperrten Vorlagen (vorlagen-mobs).
            List<ItemStack> vanillaBeute = vanilla
                    ? ohneGesperrte(ereignis.getDrops(), beuteGesperrt) : List.of();
            int vanillaXp = vanilla ? ereignis.getDroppedExp() : 0;
            ereignis.getDrops().clear();
            ereignis.setDroppedExp(0);
            try {
                boolean gueltig = sieg(k, vanillaBeute, vanillaXp, tot.getKiller());
                if (vanilla && gueltig) {
                    if (k.art.schalter().vanillaBeute() == Gegnerwerte.Vanillabeute.BODEN) {
                        ereignis.getDrops().addAll(vanillaBeute);
                    }
                    if (k.art.schalter().erfahrung() == Gegnerwerte.Erfahrung.VANILLA) {
                        ereignis.setDroppedExp(vanillaXp);
                    }
                }
            } catch (RuntimeException fehler) {
                log.log(Level.SEVERE, "Gegner: Sieg ueber " + k.art.name() + " nicht ausgezahlt ("
                        + fehler.getClass().getSimpleName() + ") - die Kampfzeile bleibt OFFEN;"
                        + " der naechste Start schliesst sie wie nach einem Absturz.", // [R50 B50]
                        fehler);
            }
            return;
        }
        if (Gegnermarke.istVanilla(tot)) {
            // [R49 F] Uebernommen, aber ohne laufenden Kampf (Absturz, Neustart): kein
            // gueltiger Sieg - keine Vanilla-Beute (Schwamm, Netherstern), keine Erfahrung.
            ereignis.getDrops().clear();
            ereignis.setDroppedExp(0);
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
            // [R49 F] Die Elite-Beute fragt das Urteil des Farmschutzes (LOWEST): Elite in
            // Lava oder im Fallturm gibt nichts - sonst kaeme sie hier zurueck.
            if (!ertragErlaubt.test(tot)) {
                return;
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
        sieg(k, List.of(), 0, null);
    }

    /**
     * Der Sieg [R49 F, mit Vanilla-Bossen]: Topf teilen, im Zug auszahlen, persoenliche
     * Beute. Ein Vanilla-Boss geht den Ablauf von A49: erst {@code verbrauchePlatz}, dann
     * SIEG (mit Topf und persoenlicher Beute) oder SIEG_OHNE_PLATZ (0 Mark, keine
     * persoenliche Beute); unter 70 % VERFALLEN (der Takt bleibt frei). Die Vanilla-Beute
     * und -Erfahrung nur bei einem gueltigen Sieg.
     *
     * @return ob der Sieg gueltig war (gebucht und nicht verfallen)
     */
    private boolean sieg(Gegnerkampf k, List<ItemStack> vanillaBeute, int vanillaXp,
                         Player toeter) {
        Gegnerwerte w = werte.get();
        entferne(k, true);
        List<Gegnertopf.Beitrag> liste = new ArrayList<>();
        // Zweitkonten als EINE Gruppe, Jaeger mit Faktor [Q45 G4].
        Map<UUID, String> gruppe = Gegnertopf.gruppen(k.beitraege.keySet(), k.adressen);
        Anbindung an = anbindung;
        String jaegerBeruf = w.anteil().jaegerBeruf();
        k.beitraege.forEach((spieler, b) -> liste.add(new Gegnertopf.Beitrag(spieler,
                gruppe.get(spieler), b.schaden, b.heilung, b.abgewehrt, b.anwesendMinuten,
                jaeger(an, spieler, jaegerBeruf))));
        Gegnertopf.Teilung t = Gegnertopf.teile(liste, k.schadenGesamt, k.art.topf(),
                anteilwerte(w, k.art));
        boolean vanilla = k.art.stufe().istVanilla();
        boolean mitPlatz = true;
        List<Gegnertopf.Anteil> anteile = t.anteile();
        if (vanilla) {
            if (t.verfallen()) {
                Gegnermarke.setzeOhneLohn(k.boss); // [R49b F49c] unter 70 %: kein Jaegerlohn
                if (!buch.sieg(k.id, anteile, Gegnerablage.Stand.VERFALLEN)) {
                    return false;
                }
            } else {
                mitPlatz = buch.verbrauchePlatz(k.id, jetzt.get(), zone.get());
                if (!mitPlatz) {
                    anteile = ohneMark(anteile);
                }
                if (!buch.sieg(k.id, anteile, mitPlatz ? Gegnerablage.Stand.SIEG
                        : Gegnerablage.Stand.SIEG_OHNE_PLATZ)) {
                    return false;
                }
            }
        } else if (!buch.sieg(k.id, t.anteile(), t.verfallen())) {
            return false;
        }
        Gegnerwerte.Beutetabelle tabelle = w.beute().get(k.art.beute());
        for (Gegnertopf.Anteil a : anteile) {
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
            if (vanilla && (!mitPlatz || t.verfallen())) {
                // [R49 F] Ohne Platz und unter 70 %: keine persoenliche Beute.
                continue;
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
        if (vanilla && !t.verfallen()) {
            vanillaLohn(k, anteile, vanillaBeute, vanillaXp, toeter);
        }
        if (!t.verfallen()) {
            titel(k, anteile);
        }
        return !t.verfallen();
    }

    /** Die Anteilwerte mit dem Mindestanteil der Art [R49 F] (Drache 1 %). */
    private static Gegnerwerte.Anteilwerte anteilwerte(Gegnerwerte w, Art art) {
        Gegnerwerte.Anteilwerte a = w.anteil();
        int mindest = art.mindestProzent(a.mindestProzent());
        if (mindest == a.mindestProzent()) {
            return a;
        }
        return new Gegnerwerte.Anteilwerte(a.gewichtSchaden(), a.gewichtHeilung(),
                a.gewichtAbgewehrt(), a.anwesenheitJeMinute(), a.anwesenheitHoechstensProzent(),
                mindest, a.spielerSchadenMindestProzent(), a.jaegerFaktorProzent(),
                a.jaegerBeruf(), a.brandFristSekunden(), a.brandUrsachen(), a.schlagUrsachen());
    }

    /** Dieselben Anteile mit 0 Mark [R49 F] - fuer SIEG_OHNE_PLATZ. */
    static List<Gegnertopf.Anteil> ohneMark(List<Gegnertopf.Anteil> anteile) {
        List<Gegnertopf.Anteil> aus = new ArrayList<>();
        for (Gegnertopf.Anteil a : anteile) {
            aus.add(new Gegnertopf.Anteil(a.spieler(), a.punkte(), a.promille(), 0L));
        }
        return aus;
    }

    /**
     * Wer die Vanilla-Beute bekommt [R49 F]: ERBAUER - der Erbauer, wenn er einen Anteil
     * hat; sonst (und bei BEZWINGER) der Toeter, wenn er einen Anteil hat, sonst der
     * groesste Anteil. Null ohne Anteile.
     */
    static UUID beuteFuer(Gegnerwerte.Vanillabeute wohin, UUID erbauer, UUID toeter,
                          List<Gegnertopf.Anteil> anteile) {
        java.util.Set<UUID> dabei = new java.util.HashSet<>();
        Gegnertopf.Anteil groesster = null;
        for (Gegnertopf.Anteil a : anteile) {
            dabei.add(a.spieler());
            if (groesster == null || a.punkte() > groesster.punkte()) {
                groesster = a;
            }
        }
        if (wohin == Gegnerwerte.Vanillabeute.ERBAUER && erbauer != null && dabei.contains(erbauer)) {
            return erbauer;
        }
        if (toeter != null && dabei.contains(toeter)) {
            return toeter;
        }
        return groesster == null ? null : groesster.spieler();
    }

    /** Vanilla-Beute und Erfahrung nach den Schaltern der Art [R49 F]. */
    private void vanillaLohn(Gegnerkampf k, List<Gegnertopf.Anteil> anteile,
                             List<ItemStack> vanillaBeute, int vanillaXp, Player toeter) {
        Gegnerwerte.Schalter s = k.art.schalter();
        if (s.vanillaBeute() != Gegnerwerte.Vanillabeute.BODEN && !vanillaBeute.isEmpty()) {
            UUID an = beuteFuer(s.vanillaBeute(), k.beschwoerer,
                    toeter == null ? null : toeter.getUniqueId(), anteile);
            if (an != null) {
                Player p = Bukkit.getPlayer(an);
                if (p != null) {
                    gib(p, vanillaBeute);
                } else {
                    try {
                        anbindung.insFach(an, vanillaBeute);
                    } catch (RuntimeException fehler) {
                        log.log(Level.SEVERE, "Gegner: Vanilla-Beute von " + k.art.name()
                                + " fuer " + an + " kam nicht ins Abholfach ("
                                + fehler.getClass().getSimpleName() + ") - bitte von Hand.",
                                fehler);
                    }
                }
            }
        }
        if (s.erfahrung() == Gegnerwerte.Erfahrung.ANTEIL && vanillaXp > 0) {
            for (Gegnertopf.Anteil a : anteile) {
                Player p = Bukkit.getPlayer(a.spieler());
                int xp = (int) Math.round(vanillaXp * a.promille() / 1000.0);
                if (p != null && xp > 0) {
                    p.giveExp(xp);
                }
            }
        }
        // [R49b F49b] Das Drachenei des Erstsiegs: Empfaenger merken, das Ei entsteht spaeter.
        merkeErstsiegEi(k, anteile, toeter);
        // [R50 B50] Die Chronikzeile "Erste Bezwingung des Enderdrachen" - einmal.
        meldeErstbezwingung(k, anteile, toeter);
    }

    /**
     * Die Titelstufen [Q45 G3]: je Anteil die Siege in der Titelwelt zaehlen (Nebenfaden,
     * lesende Verbindung), freischalten im Hauptfaden. Ein verfallener Topf zaehlt nicht.
     */
    private void titel(Gegnerkampf k, List<Gegnertopf.Anteil> anteile) {
        Gegnerwerte.Titelwerte tw = werte.get().titel();
        String titelwelt = tw.titelwelt(k.welt);
        boolean weltTitel = !tw.welten().getOrDefault(titelwelt, List.of()).isEmpty();
        // [R49 F] Die Titelleiter je Art (1/10/50, titel.arten) neben den Welttiteln.
        boolean artTitel = !tw.zustehendArt(k.art.name(), Integer.MAX_VALUE).isEmpty();
        if (plugin == null || (!weltTitel && !artTitel)) {
            return;
        }
        java.util.Set<String> welten = tw.weltenFuer(titelwelt);
        Anbindung an = anbindung;
        for (Gegnertopf.Anteil a : anteile) {
            UUID wer = a.spieler();
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                int siege;
                List<String> zu = new ArrayList<>();
                try {
                    siege = weltTitel ? buch.ablage().siege(wer, welten) : 0;
                    if (weltTitel) {
                        zu.addAll(tw.zustehend(titelwelt, siege));
                    }
                    if (artTitel) {
                        int artSiege = buch.ablage().siegeArten(wer,
                                java.util.Set.of(k.art.name()));
                        zu.addAll(tw.zustehendArt(k.art.name(), artSiege));
                        siege = weltTitel ? siege : artSiege;
                    }
                } catch (RuntimeException fehler) {
                    log.log(Level.WARNING, "Gegner: Siege von " + wer + " nicht gelesen ("
                            + fehler.getClass().getSimpleName() + ") - Titel beim naechsten"
                            + " Sieg.", fehler);
                    return;
                }
                if (zu.isEmpty()) {
                    return;
                }
                int gezaehlt = siege;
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
                        sende(p, GegnerSatz.TITEL_NEU, Einsatz.von("siege", (long) gezaehlt));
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
        if (laesstBloecke(ereignis.getEntity())) {
            return;
        }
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
        if (laesstBloecke(e)) {
            // [R49 F] bloecke: vanilla - die Explosion wie in Vanilla, aber ohne Feuer.
            return;
        }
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
        if (laesstBloecke(ereignis.getEntity())) {
            return;
        }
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
            if (e instanceof LivingEntity lv && Gegnermarke.istVanilla(e)
                    && !kaempfe.containsKey(e.getUniqueId())) {
                ladeVanilla(lv);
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

    // ------------------------------------------------------------------ Vanilla-Bosse [R49 F]

    /**
     * Wie weit ein Kampf reicht [R49 F]: die doppelte Leine der Art; ohne Leine (Drache) der
     * Kampfradius der Uebernahme, sonst die doppelte allgemeine Leine.
     */
    static double kampfweite(Gegnerkampf k, Gegnerwerte w) {
        int leine = k.art.leine(w.leine());
        if (leine > 0) {
            return leine * 2.0;
        }
        Gegnerwerte.Uebernahme u = k.auftritt == null ? null : k.auftritt.uebernahme();
        return u != null && u.kampfRadius() > 0 ? u.kampfRadius() : w.leine() * 2.0;
    }

    /** Gibt es eine Vanilla-Art mit dieser Basis [R49 F]? */
    static boolean gibtVanilla(Gegnerwerte w, String basis) {
        for (Art a : w.arten().values()) {
            if (a.stufe().istVanilla() && basis.equals(a.basis())) {
                return true;
            }
        }
        return false;
    }

    /** Der Auftritt einer Vanilla-Art dieser Basis in dieser Welt - oder null [R49 F]. */
    static Auftritt vanillaAuftritt(Gegnerwerte w, String welt, String basis) {
        Map<String, Auftritt> liste = welt == null ? null : w.welten().get(welt);
        if (liste == null) {
            return null;
        }
        for (Auftritt a : liste.values()) {
            Art art = w.arten().get(a.art());
            if (art != null && art.stufe().istVanilla() && basis.equals(art.basis())
                    && a.uebernahme() != null) {
                return a;
            }
        }
        return null;
    }

    /**
     * Uebernimmt einen Vanilla-Boss [R49 F] - die EINE Stelle fuer alle vier. Ausserhalb
     * des Termins (AUSSERHALB) gibt es keinen Kampf (Nutzerentscheid: kein beginne()). Sonst:
     * Kampfzeile, Platz belegen (sonst "ohne Topf"), Marken VOR jedem Tod (Farmschutz FREI),
     * nie {@code remove()} ausser ohne {@code bleibt} beim Rueckzug.
     *
     * @return der Kampf - oder null (ausserhalb, Stoerung)
     */
    Gegnerkampf uebernimm(LivingEntity l, Art art, Auftritt a, String welt, UUID beschwoerer) {
        Gegnerwerte w = werte.get();
        Instant nun = jetzt.get();
        ZoneId z = zone.get();
        if (buch.platz(a, nun, z) == Gegnerbuch.Platzstand.AUSSERHALB) {
            return null;
        }
        UUID id;
        try {
            id = buch.beginne(welt, art.name(), Gegnerablage.Weg.UEBERNAHME, beschwoerer, 0L,
                    nun);
        } catch (RuntimeException fehler) {
            log.log(Level.WARNING, "Gegner: Uebernahme von " + art.name() + " nicht angelegt ("
                    + fehler.getClass().getSimpleName() + ") - er bleibt Vanilla.", fehler);
            return null;
        }
        boolean platz = buch.belege(id, a, nun, z);
        AttributeInstance max = l.getAttribute(Attribute.MAX_HEALTH);
        double grund = max == null ? l.getHealth() : max.getBaseValue();
        Gegnermarke.markiereVanilla(l, art.name(), platz, grund);
        l.setRemoveWhenFarAway(false);
        if (!art.schalter().bleibt()) {
            l.setPersistent(false);
        }
        if (art.schalter().leiste() == Gegnerwerte.Leiste.VANILLA && l.customName() == null) {
            l.customName(Component.text(art.anzeige()));
        }
        BossBar leiste = BossBar.bossBar(Component.text(art.anzeige()), 1.0F,
                BossBar.Color.RED, BossBar.Overlay.PROGRESS);
        Gegnerkampf k = new Gegnerkampf(id, art, a, welt, Gegnerablage.Weg.UEBERNAHME,
                beschwoerer, l, vanillaAnker(l, a), leiste, w.netzWelten().contains(welt),
                jetztMs());
        k.grundleben = grund;
        k.mitPlatz = platz;
        kaempfe.put(l.getUniqueId(), k);
        if (l.getWorld() != null) {
            double r = kampfweite(k, w);
            Location hier = l.getLocation();
            for (Player p : l.getWorld().getPlayers()) {
                if (p.getLocation().distanceSquared(hier) <= r * r) {
                    sende(p, platz ? GegnerSatz.ANKUENDIGUNG : GegnerSatz.VANILLA_OHNE_TOPF,
                            Einsatz.von("name", art.anzeige()));
                }
            }
        }
        return k;
    }

    /** Der Anker eines Vanilla-Kampfes [R49 F]: am End-Portal (Drache), sonst am Boden. */
    private static Location vanillaAnker(LivingEntity l, Auftritt a) {
        World welt = l.getWorld();
        if (welt != null && a.uebernahme() != null && a.uebernahme().kampfRadius() > 0
                && welt.getEnvironment() == World.Environment.THE_END
                && welt.getEnderDragonBattle() != null
                && welt.getEnderDragonBattle().getEndPortalLocation() != null) {
            return welt.getEnderDragonBattle().getEndPortalLocation().clone().add(0.5, 1.0, 0.5);
        }
        return l.getLocation() == null ? null : aufBoden(l.getLocation());
    }

    /**
     * Die Uebernahme beim ersten Spielertreffer [R49 F]: Auftritt dieser Basis in dieser
     * Welt, Spawngrund aus {@code gruende} (leer = jeder), im Bauwerk aus {@code struktur}
     * (Monument), Ortsregel samt Leinenkreis. Der Wither wird beim Bau uebernommen, nicht hier
     * (sein Grund build_wither steht nur dort).
     */
    private Gegnerkampf versucheUebernahme(LivingEntity l, Player wer) {
        if (Gegnermarke.markiert(l)) {
            return null;
        }
        Gegnerwerte w = werte.get();
        if (!w.an()) {
            return null;
        }
        String welt = weltname.apply(l.getWorld());
        Auftritt a = vanillaAuftritt(w, welt, l.getType().getKey().getKey());
        if (a == null) {
            return null;
        }
        Art art = w.arten().get(a.art());
        Gegnerwerte.Uebernahme u = a.uebernahme();
        if (!u.gruende().isEmpty() && !u.gruende().contains(
                l.getEntitySpawnReason().name().toLowerCase(Locale.ROOT))) {
            return null;
        }
        Location wo = l.getLocation();
        if (u.struktur() != null && !u.struktur().isBlank() && !imBauwerk(wo, u.struktur())) {
            return null;
        }
        if (ortsfrage != null && !Gegnerort.erlaubt(ortsfrage.lage(welt), wo.getBlockX(),
                wo.getBlockZ(), Math.max(0, art.leine(w.leine())), a.ort(), wer.getUniqueId())) {
            return null;
        }
        Gegnerkampf k = uebernimm(l, art, a, welt, null);
        if (k != null) {
            // [F49 Behebung] Was vor dem ersten Spielertreffer schon fehlt (Betten, TNT, Lava),
            // zaehlt als Schaden ohne Spieler - sonst umgeht ein letzter Pfeil die 70-%-Regel.
            AttributeInstance max = l.getAttribute(Attribute.MAX_HEALTH);
            k.schadenGesamt += vorschaden(max == null ? k.grundleben : max.getValue(),
                    l.getHealth());
        }
        return k;
    }

    /** Das schon fehlende Leben bei der Uebernahme [F49 Behebung] - nie negativ. */
    static double vorschaden(double maxLeben, double leben) {
        return Math.max(0.0, maxLeben - leben);
    }

    /** Steht der Ort in einem Bauwerk dieses Schluessels (z. B. monument) [R49 F]? */
    private static boolean imBauwerk(Location wo, String struktur) {
        try {
            for (org.bukkit.generator.structure.GeneratedStructure s : wo.getWorld()
                    .getStructures(wo.getBlockX() >> 4, wo.getBlockZ() >> 4)) {
                NamespacedKey key = RegistryAccess.registryAccess()
                        .getRegistry(RegistryKey.STRUCTURE).getKey(s.getStructure());
                if (key != null && key.getKey().equals(struktur)
                        && s.getBoundingBox().clone().expand(8.0).contains(wo.toVector())) {
                    return true;
                }
            }
        } catch (RuntimeException fehler) {
            return false;
        }
        return false;
    }

    /** Ein Witherschaedel wurde gesetzt - der moegliche Erbauer [R49 F]. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimSchaedel(BlockPlaceEvent ereignis) {
        Material m = ereignis.getBlockPlaced().getType();
        if (m != Material.WITHER_SKELETON_SKULL && m != Material.WITHER_SKELETON_WALL_SKULL) {
            return;
        }
        merkeSchaedel(ereignis.getBlockPlaced().getWorld().getUID(),
                ereignis.getBlockPlaced().getX(), ereignis.getBlockPlaced().getY(),
                ereignis.getBlockPlaced().getZ(), ereignis.getPlayer().getUniqueId());
    }

    void merkeSchaedel(UUID welt, int x, int y, int z, UUID wer) {
        schaedel.addFirst(new Schaedel(welt, x, y, z, wer, jetztMs()));
        while (schaedel.size() > 32) {
            schaedel.removeLast();
        }
    }

    /** Der Erbauer: der letzte Schaedel derselben Welt, hoechstens 3 Bloecke, 1 s alt. */
    UUID erbauer(UUID welt, int x, int y, int z) {
        long nun = jetztMs();
        for (Schaedel s : schaedel) {
            if (s.welt().equals(welt) && Math.abs(s.x() - x) <= 3 && Math.abs(s.y() - y) <= 3
                    && Math.abs(s.z() - z) <= 3 && nun - s.ms() <= 1000L) {
                return s.wer();
            }
        }
        return null;
    }

    /**
     * Der Witherbau [R49 F], HIGH: nur in der Welt seines Auftritts (Nether), ab
     * {@code ankunft-abstand} Bloecken von der Ankunft, mit Erbauer (kein Werfer), unter den
     * Grenzen je Erbauer und je Welt. Abgesagt bleiben Seelensand und Schaedel stehen (V49).
     * Ohne Vanilla-Wither in der gegner.yml bleibt der Bau Vanilla.
     */
    private void witherBau(CreatureSpawnEvent ereignis) {
        Gegnerwerte w = werte.get();
        if (!w.an() || !gibtVanilla(w, "wither")) {
            return;
        }
        Location wo = ereignis.getLocation();
        String welt = weltname.apply(wo.getWorld());
        Auftritt a = vanillaAuftritt(w, welt, "wither");
        UUID erbauer = erbauer(wo.getWorld().getUID(), wo.getBlockX(), wo.getBlockY(),
                wo.getBlockZ());
        Satz grund = witherGrund(w, a, welt, wo, erbauer);
        if (grund != null) {
            ereignis.setCancelled(true);
            Player p = erbauer == null ? null : Bukkit.getPlayer(erbauer);
            if (p != null) {
                sendeWitherGrund(p, grund, a, welt, erbauer); // [R49b F49c]
            }
            return;
        }
        if (witherErbauer.size() > 64) {
            witherErbauer.clear();
        }
        witherErbauer.put(ereignis.getEntity().getUniqueId(), erbauer);
    }

    /** Warum ein Witherbau abgesagt wird - oder null [R49 F]. */
    Satz witherGrund(Gegnerwerte w, Auftritt a, String welt, Location wo, UUID erbauer) {
        if (a == null || (!a.uebernahme().gruende().isEmpty()
                && !a.uebernahme().gruende().contains("build_wither"))) {
            return GegnerSatz.VANILLA_WITHER_ORT;
        }
        Location ankunft = wo.getWorld().getSpawnLocation();
        double dx = wo.getX() - ankunft.getX();
        double dz = wo.getZ() - ankunft.getZ();
        int abstand = a.uebernahme().ankunftAbstand();
        if (dx * dx + dz * dz < (double) abstand * abstand) {
            return GegnerSatz.VANILLA_WITHER_ORT;
        }
        if (erbauer == null) {
            return GegnerSatz.VANILLA_WITHER_ORT;
        }
        if (ortsfrage != null && !ortErlaubt(w, welt, a, wo, erbauer)) {
            return GegnerSatz.VANILLA_WITHER_ORT;
        }
        int jeErbauer = 0;
        int jeWelt = 0;
        for (Gegnerkampf k : kaempfe.values()) {
            if (k.art.name().equals(a.art()) && welt.equals(k.welt)) {
                jeWelt++;
                if (erbauer.equals(k.beschwoerer)) {
                    jeErbauer++;
                }
            }
        }
        if ((a.uebernahme().jeErbauer() > 0 && jeErbauer >= a.uebernahme().jeErbauer())
                || (a.uebernahme().hoechstensJeWelt() > 0
                && jeWelt >= a.uebernahme().hoechstensJeWelt())) {
            return GegnerSatz.VANILLA_WITHER_GRENZE;
        }
        return null;
    }

    /** Der erlaubte Witherbau steht [R49 F], MONITOR: Erbauer-Marke und Uebernahme. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void nachWitherBau(CreatureSpawnEvent ereignis) {
        if (ereignis.getSpawnReason() != CreatureSpawnEvent.SpawnReason.BUILD_WITHER) {
            return;
        }
        LivingEntity l = ereignis.getEntity();
        UUID erbauer = witherErbauer.remove(l.getUniqueId());
        if (erbauer == null) {
            return;
        }
        l.getPersistentDataContainer().set(Farmschutz.ERBAUER, PersistentDataType.STRING,
                erbauer.toString());
        Gegnerwerte w = werte.get();
        String welt = weltname.apply(l.getWorld());
        Auftritt a = vanillaAuftritt(w, welt, "wither");
        Art art = a == null ? null : w.arten().get(a.art());
        if (art == null || uebernimm(l, art, a, welt, erbauer) == null) {
            return;
        }
        if (art.schalter().bloecke() == Gegnerwerte.Bloecke.VANILLA) {
            Player p = Bukkit.getPlayer(erbauer);
            String name = p == null ? erbauer.toString() : p.getName();
            double r = kampfweite(kaempfe.get(l.getUniqueId()), w);
            for (Player q : l.getWorld().getPlayers()) {
                if (q.getLocation().distanceSquared(l.getLocation()) <= r * r) {
                    sende(q, GegnerSatz.VANILLA_WITHER_KRATER, Einsatz.von("erbauer", name));
                }
            }
        }
    }

    /**
     * {@code bloecke: vanilla} [R49 F]: der Wither (oder sein Schaedel, ueber den Schuetzen)
     * eines LAUFENDEN Kampfes darf Bloecke aendern - [R50 B50] ebenso der uebernommene
     * Enderdrache (sein Flug). Sonst - und ohne Kampf - gilt nie.
     */
    boolean laesstBloecke(Entity e) {
        Entity wer = e instanceof Projectile pr && pr.getShooter() instanceof Entity s ? s : e;
        if (wer == null) {
            return false;
        }
        Gegnerkampf k = kaempfe.get(wer.getUniqueId());
        return k != null && k.art.stufe().istVanilla()
                && k.art.schalter().bloecke() == Gegnerwerte.Bloecke.VANILLA;
    }

    /** Die Witherrose als Block [R49 F, V49 6]: nie - die Rosenfarm ist eine Witherfarm. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimRosenblock(EntityBlockFormEvent ereignis) {
        if (ereignis.getNewState().getType() == Material.WITHER_ROSE && rosenSperre()) {
            ereignis.setCancelled(true);
        }
    }

    /**
     * Die Witherrose als Gegenstand [R49 F, V49 6]: das sterbende Opfer laesst keine fallen
     * (auch nicht nach einem abgesagten Block). Ein Fuchs, der eine Rose fallen laesst, lebt.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimRosenfall(EntityDropItemEvent ereignis) {
        if (ereignis.getItemDrop().getItemStack().getType() == Material.WITHER_ROSE
                && ereignis.getEntity() instanceof LivingEntity l
                && (l.isDead() || l.getHealth() <= 0.0) && rosenSperre()) {
            ereignis.setCancelled(true);
        }
    }

    private boolean rosenSperre() {
        Gegnerwerte w = werte.get();
        return w.an() && gibtVanilla(w, "wither");
    }

    /**
     * Ein Vanilla-Boss mit Marke, aber ohne Kampf, wird geladen [R49 F] (Absturz, Neustart):
     * mit {@code bleibt} wieder ganz Vanilla (nie entfernt), ohne - er waere nie gespeichert
     * worden - weg.
     */
    private void ladeVanilla(LivingEntity l) {
        Art art = artVon(l);
        if (art != null && !art.schalter().bleibt()) {
            l.remove();
            return;
        }
        gibFrei(l, Gegnermarke.vanillaLeben(l), art == null ? null : art.anzeige());
    }

    /**
     * Ein Sieg ohne Tod [R49 F]: der Drache in der Phase DYING (Portal, Tor und Ei entstehen
     * danach selbst). Nie {@code remove()}; die Marken gehen ab, ein spaeteres Todesereignis
     * sieht einen gewoehnlichen Drachen.
     */
    void siegOhneTod(LivingEntity l) {
        Gegnerkampf k = kaempfe.remove(l.getUniqueId());
        if (k == null) {
            return;
        }
        try {
            sieg(k, List.of(), 0, l.getKiller());
        } catch (RuntimeException fehler) {
            log.log(Level.SEVERE, "Gegner: Sieg ueber " + k.art.name() + " nicht ausgezahlt ("
                    + fehler.getClass().getSimpleName() + ") - die Kampfzeile bleibt OFFEN;"
                    + " der naechste Start schliesst sie wie nach einem Absturz.", // [R50 B50]
                    fehler);
        }
        Gegnermarke.loeseVanilla(l);
    }

    /** Der Name einer Welt wie unter welten: - oder null [R49 F]. */
    String weltVon(World w) {
        return w == null ? null : weltname.apply(w);
    }

    /** Ob dieses Wesen gerade einen Kampf hat [R49 F]. */
    boolean imKampf(UUID wesen) {
        return kaempfe.containsKey(wesen);
    }

    /** Ein Satz an einen Spieler [R49 F] - die Drachenwache sendet ueber diese Stelle. */
    void sendeAn(Player p, Satz satz, Einsatz einsatz) {
        sende(p, satz, einsatz);
    }

    /**
     * DER ELITE-HAKEN [R49 F]: wertet ein lebendes Wesen zur Elite-Art auf (Hauptleute
     * eines Ueberfalls) - nur Stufe elite, nur die Basis der Art, nie ein markiertes Wesen.
     */
    boolean werteAufHaken(LivingEntity wesen, String artName, String welt) {
        Gegnerwerte w = werte.get();
        Art art = artName == null ? null : w.arten().get(artName);
        if (wesen == null || !wesen.isValid() || art == null
                || art.stufe() != Gegnerwerte.Stufe.ELITE || Gegnermarke.markiert(wesen)) {
            return false;
        }
        EntityType typ = EntityType.fromName(art.basis());
        if (typ != null && typ != wesen.getType()) {
            return false;
        }
        werteAuf(wesen, art, welt);
        return true;
    }

    /** Der Elite-Haken fuer das Plugin-Feld {@code elitehaken} [R49 F]. */
    Elitehaken elitehaken() {
        return new Elitehaken() {
            @Override
            public boolean werteAuf(LivingEntity wesen, String art, String welt) {
                return werteAufHaken(wesen, art, welt);
            }
        };
    }

    private void sende(Player p, Satz satz, Einsatz einsatz) {
        Sprache s = sprache.get();
        if (s != null) {
            s.bau(satz, 1L, einsatz).forEach(p::sendMessage);
        }
    }

    // ------------------------------------------------------------------ [R49b F49b]
    // Der Rand des Drachenabends: Rettungsnetz je Uebernahme, Drachenei des Erstsiegs,
    // zerstoerter Heilkristall als Beitrag.

    /**
     * Ein zerstoerter Heilkristall der Saeulen als Beitrag [R49b F49b]: so viel
     * "abgewehrt" - mal {@code anteil.gewicht-abgewehrt} (ab Werk 40) sind das 1000 Punkte,
     * so viel wie 10 Schaden mal {@code gewicht-schaden} 100 (Plan: "gewicht-kristall
     * 1000"). Abgewehrt, nicht Schaden: die 70-%-Regel zaehlt nur Schaden.
     */
    static final double KRISTALL_ABGEWEHRT = Gegnerleser.KRISTALL_BEITRAG;

    /**
     * Ob ein Endkristall den Drachen traf [R49b F49d] - nur dann zaehlt der Zuender aus der
     * Schadensquelle (Plan: "nur beim Drachen"). Bett und Seelenanker sind Blockexplosionen
     * ohne Wesen und kommen hier nicht an; TNT und andere Wesen bleiben wie bisher.
     */
    static boolean kristallAmDrachen(Entity boss, Entity schaediger) {
        return boss instanceof org.bukkit.entity.EnderDragon
                && schaediger instanceof org.bukkit.entity.EnderCrystal;
    }

    /** "abgewehrt" je Heilkristall in diesem Kampf [R49b F49d] - aus gegner.yml. */
    static double kristallMenge(Gegnerkampf k) {
        return k.auftritt == null || k.auftritt.uebernahme() == null ? KRISTALL_ABGEWEHRT
                : k.auftritt.uebernahme().kristallBeitrag();
    }
    /** Wie lange ein gemerkter Ei-Empfaenger gilt [R49b F49b] - das Ei entsteht 10 s nach DYING. */
    static final long EI_FRIST_MS = 120_000L;

    /** Wer das Drachenei einer Welt bekommt [R49b F49b], bis wann. */
    private record Eiempfang(UUID spieler, long bisMs) {
    }

    /** Je Welt (UID) der Empfaenger des Erstsieg-Eies [R49b F49b]. */
    private final Map<UUID, Eiempfang> eiFuer = new HashMap<>();
    /** Schon gezaehlte Heilkristalle [R49b F49b] - einer zaehlt einmal. */
    private final java.util.Set<UUID> gezaehlteKristalle = new java.util.LinkedHashSet<>();

    /**
     * Wie oft das Rettungsnetz in DIESEM Kampf faengt [R49b F49b]: bei einer Uebernahme
     * {@code netz-hoechstens} der Auftrittszeile, 0 (oder ohne Zeile) =
     * {@code rettungsnetz.hoechstens}.
     */
    static int netzHoechstens(Gegnerkampf k, Gegnerwerte w) {
        if (k != null && k.weg == Gegnerablage.Weg.UEBERNAHME && k.auftritt != null
                && k.auftritt.uebernahme() != null
                && k.auftritt.uebernahme().netzHoechstens() > 0) {
            return k.auftritt.uebernahme().netzHoechstens();
        }
        return w.netzHoechstens();
    }

    /**
     * Wer das Ei des ERSTEN Sieges bekommt [R49b F49b] - rein. Nur bei {@code bezwinger} und
     * nur, solange der Drache nie besiegt war; dann der Toeter mit Anteil, sonst der
     * groesste Anteil ({@link #beuteFuer}). Sonst null: das Ei bleibt am Portal (vanilla) -
     * [R51 E51] bei ausstellen entscheidet {@link #eiAusstellen}.
     */
    static UUID eiEmpfaenger(Gegnerwerte.Erstsiegei modus, boolean vorherBesiegt, UUID toeter,
                             List<Gegnertopf.Anteil> anteile) {
        if (modus != Gegnerwerte.Erstsiegei.BEZWINGER || vorherBesiegt || anteile == null
                || anteile.isEmpty()) {
            return null;
        }
        return beuteFuer(Gegnerwerte.Vanillabeute.BEZWINGER, null, toeter, anteile);
    }

    /** Merkt beim gueltigen Drachensieg den Empfaenger des Eies [R49b F49b]. */
    private void merkeErstsiegEi(Gegnerkampf k, List<Gegnertopf.Anteil> anteile, Player toeter) {
        if (k.boss == null || k.boss.getType() != EntityType.ENDER_DRAGON || k.auftritt == null
                || k.auftritt.uebernahme() == null || k.boss.getWorld() == null) {
            return;
        }
        org.bukkit.boss.DragonBattle kampf = k.boss.getWorld().getEnderDragonBattle();
        if (kampf == null) {
            return;
        }
        UUID an = eiEmpfaenger(k.auftritt.uebernahme().erstsiegEi(),
                kampf.hasBeenPreviouslyKilled(), toeter == null ? null : toeter.getUniqueId(),
                anteile);
        if (an != null) {
            merkeEiFuer(k.boss.getWorld().getUID(), an);
        } else if (eiAusstellen(k.auftritt.uebernahme().erstsiegEi(),
                k.auftritt.uebernahme().eiPodest(), kampf.hasBeenPreviouslyKilled(), anteile)) {
            // [R51 E51] Das Ei kommt auf das Podest - gemerkt bis zum Ei-Ereignis.
            merkePodestFuer(k.boss.getWorld().getUID(), k.auftritt.uebernahme().eiPodest());
        }
    }

    // ------------------------------------------------- [R51 E51] Das Ei auf dem Podest

    /**
     * Ob das Ei des ERSTEN Sieges auf das Podest kommt [R51 E51] - rein. Dieselbe Bedingung
     * wie das Ei an den Bezwinger ({@link #eiEmpfaenger}): gueltiger Sieg (Anteile),
     * vorher nie besiegt; dazu {@code ausstellen} mit Podest.
     */
    static boolean eiAusstellen(Gegnerwerte.Erstsiegei modus, Gegnerwerte.Eipodest podest,
                                boolean vorherBesiegt, List<Gegnertopf.Anteil> anteile) {
        return modus == Gegnerwerte.Erstsiegei.AUSSTELLEN && podest != null && !vorherBesiegt
                && anteile != null && !anteile.isEmpty();
    }

    /** Je Welt (UID) das Podest des Erstsieg-Eies [R51 E51], bis wann. */
    private record Podestmerk(Gegnerwerte.Eipodest podest, long bisMs) {
    }

    private final Map<UUID, Podestmerk> podestFuer = new HashMap<>();

    /** Merkt das Podest einer Welt fuer {@link #EI_FRIST_MS} [R51 E51]. */
    void merkePodestFuer(UUID welt, Gegnerwerte.Eipodest podest) {
        podestFuer.put(welt, new Podestmerk(podest, jetztMs() + EI_FRIST_MS));
    }

    /**
     * Nimmt das gemerkte Podest einer Welt [R51 E51] - einmal je Sieg; null ohne Merker oder
     * nach der Frist. Das Ei setzt die Drachenwache (keine Wache der Gegner setzt Bloecke).
     */
    Gegnerwerte.Eipodest nimmPodest(UUID welt) {
        Podestmerk m = podestFuer.remove(welt);
        return m == null || m.bisMs() < jetztMs() ? null : m.podest();
    }

    /** Merkt den Ei-Empfaenger einer Welt fuer {@link #EI_FRIST_MS} [R49b F49b]. */
    void merkeEiFuer(UUID welt, UUID spieler) {
        eiFuer.put(welt, new Eiempfang(spieler, jetztMs() + EI_FRIST_MS));
    }

    /**
     * Gibt das Ei des Erstsiegs in dieser Welt an den gemerkten Bezwinger [R49b F49b] -
     * Inventar, sonst Abholfach. Ohne Empfaenger, nach der Frist oder bei einer Stoerung:
     * false - dann bleibt das Ei am Portal (kein Ei-Verlust). Einmal je Sieg.
     */
    boolean gibErstsiegEi(UUID welt, ItemStack ei) {
        Eiempfang e = eiFuer.remove(welt);
        if (e == null || ei == null || e.bisMs() < jetztMs()) {
            return false;
        }
        Player p = Bukkit.getPlayer(e.spieler());
        if (!uebergibEi(p, e.spieler(), ei)) {
            return false;
        }
        if (p != null) {
            try {
                sende(p, GegnerSatz.DRACHE_EI, Einsatz.keine());
            } catch (RuntimeException fehler) {
                log.log(Level.FINE, "Gegner: Satz zum Drachenei nicht gesendet", fehler);
            }
        }
        return true;
    }

    /**
     * Das Ei selbst [R49b F49b]: ins Inventar (online), was nicht passt oder wer offline ist,
     * ins Abholfach - nie auf den Boden (im Ende waere das die Leere). Ein Ei ist ein
     * Stapel: entweder ganz im Inventar oder ganz im Rest. False nur, wenn es nirgends
     * ankam - dann entsteht es am Portal.
     */
    private boolean uebergibEi(Player p, UUID an, ItemStack ei) {
        try {
            List<ItemStack> rest = p == null ? List.of(ei)
                    : new ArrayList<>(p.getInventory().addItem(ei.clone()).values());
            if (!rest.isEmpty()) {
                anbindung.insFach(an, rest);
            }
            return true;
        } catch (RuntimeException fehler) {
            log.log(Level.SEVERE, "Gegner: Drachenei fuer " + an + " nicht gegeben ("
                    + fehler.getClass().getSimpleName() + ") - es bleibt am Portal.", fehler);
            return false;
        }
    }

    /** Ob fuer diese Welt ein Ei-Empfaenger gemerkt ist [R49b F49b] (Probe, Startbericht). */
    boolean eiGemerkt(UUID welt) {
        return eiFuer.containsKey(welt);
    }

    /**
     * Ein Spieler zerstoerte einen Heilkristall der Saeulen [R49b F49b]: Beitrag im
     * uebernommenen Kampf des Drachen. Ohne Kampf versucht er die Uebernahme wie ein erster
     * Treffer (ausserhalb des Termins gibt es keine - dann zaehlt nichts). Einmal je Kristall.
     */
    void heilkristallZerstoert(LivingEntity drache, Player wer, UUID kristall) {
        if (drache == null || wer == null || kristall == null
                || !gezaehlteKristalle.add(kristall)) {
            return;
        }
        while (gezaehlteKristalle.size() > 64) {
            gezaehlteKristalle.remove(gezaehlteKristalle.iterator().next());
        }
        Gegnerkampf k = kaempfe.get(drache.getUniqueId());
        if (k == null) {
            k = versucheUebernahme(drache, wer);
        }
        if (k == null || !kristallFrei(drache.getUniqueId())) {
            return;
        }
        frageAdressen(k, wer.getUniqueId());
        kristallBeitrag(k, wer.getUniqueId(), jetztMs());
    }

    /**
     * Hoechstens so viele Heilkristalle zaehlen je Drache [R49b F49b Behebung] - die
     * End-Insel hat 10 Saeulen mit je einem Kristall. Zweite Sperre hinter der Marke
     * "selbst gesetzt": was davor auf einer Saeule stand, bringt nie mehr als die Saeulen.
     */
    static final int KRISTALLE_JE_DRACHE = 10;
    /** Gezaehlte Heilkristalle je Drache (Kennung) [R49b F49b Behebung]. */
    private final Map<UUID, Integer> kristalleJeDrache = new LinkedHashMap<>();

    /**
     * Darf fuer diesen Drachen noch ein Heilkristall zaehlen [R49b F49b Behebung]? Zaehlt
     * mit, wenn ja. Gemerkt werden hoechstens 16 Drachen (die aeltesten fallen heraus).
     */
    boolean kristallFrei(UUID drache) {
        int bisher = kristalleJeDrache.getOrDefault(drache, 0);
        if (bisher >= KRISTALLE_JE_DRACHE) {
            return false;
        }
        kristalleJeDrache.put(drache, bisher + 1);
        while (kristalleJeDrache.size() > 16) {
            kristalleJeDrache.remove(kristalleJeDrache.keySet().iterator().next());
        }
        return true;
    }

    /**
     * Der Beitrag fuer einen Heilkristall [R49b F49b] - abgewehrt, nie Schaden. Wie viel:
     * {@code kristall-beitrag} der Auftrittszeile [R49b F49d], ohne Zeile die Vorgabe.
     */
    static void kristallBeitrag(Gegnerkampf k, UUID wer, long nun) {
        Gegnerkampf.Beitrag b = k.von(wer);
        b.abgewehrt += kristallMenge(k);
        b.letzterTrefferMs = nun;
    }

    // ------------------------------------------------------------------ [R50 B50]
    // Erste Bezwingung des Enderdrachen in der Chronik; der Zuender eines Endkristalls
    // uebernimmt den Kampf wie ein erster Treffer.

    /**
     * Wer den Kampf mit dem ersten Treffer uebernimmt [R50 B50]: der Spieler hinter dem
     * Schaediger (Nahkampf, eigenes Geschoss) - beim Drachen auch der Zuender eines
     * Endkristalls, wie ihn Paper in der Schadensquelle nennt (Bett und Seelenanker nennen
     * keinen). Sonst null.
     */
    static Player ersterAusloeser(Entity opfer, Entity schaediger, DamageSource quelle) {
        Player p = spielerHinter(schaediger);
        if (p != null) {
            return p;
        }
        return kristallAmDrachen(opfer, schaediger) && quelle != null
                && quelle.getCausingEntity() instanceof Player zuender ? zuender : null;
    }

    /** Nimmt die Chronikzeile der ersten Bezwingung (Hauptfaden, vom Plugin) [R50 B50]. */
    private volatile java.util.function.Consumer<de.freimarken.kern.Chronikzeile>
            erstbezwingung = zeile -> { };

    /** Der Weg in die Chronik fuer die erste Bezwingung [R50 B50] - vom Plugin. */
    void gibErstbezwingung(java.util.function.Consumer<de.freimarken.kern.Chronikzeile> weg) {
        this.erstbezwingung = weg == null ? zeile -> { } : weg;
    }

    /**
     * Die Zeile "Erste Bezwingung des Enderdrachen" [R50 B50] - rein. Nur beim Drachen und
     * nur, wenn er vor diesem Sieg nie besiegt war ({@code hasBeenPreviouslyKilled} false);
     * mit dem Bezwinger (Toeter mit Anteil, sonst der groesste Anteil - wie das Ei). Bezug
     * ist der Kampf: Die Ablage nimmt dieselbe Zeile nie zweimal. Sonst null.
     */
    static de.freimarken.kern.Chronikzeile erstbezwingung(boolean drache, boolean vorherBesiegt,
                                                          UUID kampf, UUID toeter,
                                                          List<Gegnertopf.Anteil> anteile,
                                                          Instant am) {
        if (!drache || vorherBesiegt || kampf == null || anteile == null || anteile.isEmpty()
                || am == null) {
            return null;
        }
        UUID wer = beuteFuer(Gegnerwerte.Vanillabeute.BEZWINGER, null, toeter, anteile);
        return wer == null ? null : new de.freimarken.kern.Chronikzeile(
                de.freimarken.kern.Chronikzeile.KEINE_NUMMER,
                de.freimarken.kern.Chronikart.ERSTBEZWINGUNG, kampf.toString(), am, "", null,
                wer, null, false);
    }

    /**
     * Beim gueltigen Drachensieg (dieselbe Stelle und Bedingung wie das Ei des Erstsiegs)
     * [R50 B50]: vor dem Sieg nie besiegt -> die Zeile an den Weg des Plugins. Eine Stoerung
     * kostet nur die Zeile, nie den Sieg.
     */
    private void meldeErstbezwingung(Gegnerkampf k, List<Gegnertopf.Anteil> anteile,
                                     Player toeter) {
        if (k.boss == null || k.boss.getType() != EntityType.ENDER_DRAGON
                || k.boss.getWorld() == null) {
            return;
        }
        org.bukkit.boss.DragonBattle kampf = k.boss.getWorld().getEnderDragonBattle();
        if (kampf == null) {
            return;
        }
        de.freimarken.kern.Chronikzeile zeile = erstbezwingung(true,
                kampf.hasBeenPreviouslyKilled(), k.id,
                toeter == null ? null : toeter.getUniqueId(), anteile, jetzt.get());
        if (zeile == null) {
            return;
        }
        try {
            erstbezwingung.accept(zeile);
        } catch (RuntimeException fehler) {
            log.log(Level.SEVERE, "Gegner: Chronikzeile 'Erste Bezwingung' fuer " + zeile.spieler()
                    + " nicht weitergegeben (" + fehler.getClass().getSimpleName()
                    + ") - bitte von Hand.", fehler);
        }
    }
}
