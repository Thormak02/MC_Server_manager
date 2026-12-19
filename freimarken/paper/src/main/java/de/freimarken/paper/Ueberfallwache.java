package de.freimarken.paper;

import de.freimarken.kern.Gegnerablage;
import de.freimarken.kern.Gegnerbeute;
import de.freimarken.kern.Gegnerbuch;
import de.freimarken.kern.Gegnertopf;
import de.freimarken.kern.Gegnerwerte;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Raid;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Raider;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.raid.RaidFinishEvent;
import org.bukkit.event.raid.RaidSpawnWaveEvent;
import org.bukkit.event.raid.RaidStopEvent;
import org.bukkit.event.raid.RaidTriggerEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.OminousBottleMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * DIE UEBERFALLWACHE [13.12.2026, R49 Plan 3.3 G; Nutzerentscheid 13.12.] - die Ueberfaelle
 * (Raids) im Gegner-System. Der Kampf bleibt Vanilla; die Wache regelt:
 *
 * <ul>
 *   <li><b>Ort</b> ({@code RaidTriggerEvent} HIGH): nur in {@code ueberfall.welten}, hoechstens
 *       {@code hoechstens-gleichzeitig} zugleich (nur ein NEUER Ueberfall zaehlt), kein fremder
 *       Besitz im Umkreis {@code pruef-radius} (Dienst aus B49; die eigene Sicherung ist
 *       nicht fremd). In DIESER Reihenfolge - der Besitzdienst sagt bei jeder Stoerung ja, und
 *       sonst stuende der falsche Grund im Satz. Eine Ausnahme der Wache selbst sagt ab.</li>
 *   <li><b>Abweisung</b> (MONITOR, nur wenn die Absage noch steht): erst das Ueberfall-Omen
 *       ab, DANN eine Unheilvolle Flasche derselben Stufe zurueck (V49 7: Paper nimmt das
 *       Omen nach dem Abbruch selbst; ohne Omen am Spieler gibt es keine Flasche - so kann
 *       nichts doppelt kommen). Die Spielregel raids bleibt ueberall an.</li>
 *   <li><b>Blockriegel</b> (HIGHEST): Jede Blockaenderung eines Wesens mit {@code getRaid() !=
 *       null} faellt aus - Tueren ({@code EntityBreakDoorEvent} ist ein
 *       {@code EntityChangeBlockEvent}), Felder, Laub. In allen Welten, auch ohne Wertung.</li>
 *   <li><b>Beitrag</b> je Ueberfall: Die Kennung des Kampfes steht als {@link #MARKE} am Raid
 *       (PDC, gespeichert mit dem Raid - ein neuer Raid hat beim Ausloesen noch keine
 *       {@code getId()}). Schaden an seinen Angreifern, eingesteckte Treffer, Brand fuer den
 *       letzten Schlag ({@link Gegnertopf#brandVon}).</li>
 *   <li><b>Sieg</b> ({@code RaidFinishEvent}, Status VICTORY): kein Topf (der Jaegerlohn bleibt
 *       der Geldweg). Unter {@code spieler-schaden-mindest-prozent}: VERFALLEN. Sonst
 *       {@code verbrauchePlatz}: mit Platz SIEG und persoenliche Beute, ohne SIEG_OHNE_PLATZ.
 *       Titel (Leiter {@code titel.arten.<ueberfall.art>}) und Chronik (aus der Ablage) fuer
 *       beide; Rangliste und Wochenbester nie (Weg UEBERFALL). Niederlage und Abzug: Rueckzug.</li>
 *   <li><b>Hauptleute</b> ({@code RaidSpawnWaveEvent}): der Hauptmann jeder Welle als Elite
 *       {@code ueberfall.hauptmann}, der der letzten Welle {@code ueberfall.bannerherr} - ueber
 *       den {@link Elitehaken} (Bahn F), gefragt beim Gebrauch.</li>
 * </ul>
 *
 * <p><b>Neustart und Abgleich</b>: Nach einem Neustart bleibt der Kampf OFFEN und der
 * naechste Start schliesst ihn als Rueckzug (Gegnerbuch.erstatteNachNeustart, ohne Geld).
 * [R55 G55] Auch ohne Neustart kann der Lauf vor dem Raid enden: Der Abgleich in
 * {@link #zahl()} schliesst einen Lauf, zu dem es gerade keinen laufenden Raid gibt (Welt
 * entladen, Raid ohne Ereignis beendet), als Rueckzug. In beiden Faellen kann der Raid
 * weiterlaufen (die Welt wird wieder geladen) und traegt seine Marke - sein Sieg zaehlt dann
 * nicht mehr ({@link UeberfallSatz#OHNE_WERTUNG}; der Satz nennt darum beide Faelle:
 * "unterwegs unterbrochen (etwa durch einen Neustart)"); ein zweiter Kampf wird nie angelegt.
 * Der Ertrag einzelner Angreifer laeuft nur ueber den Farmschutz (Regel ertrag), nie hier.
 */
final class Ueberfallwache implements Listener {

    /**
     * Die Marke am Raid: die Kampfkennung. Ein Raid ist kein Wesen - die Wesengrenze
     * ({@code Chunkgrenzwache.vomPlugin}) und die Bauhand sehen sie nie.
     */
    static final NamespacedKey MARKE = new NamespacedKey("freimarken", "ueberfall");

    /**
     * [R50 A50] Der Beginn des Ueberfalls (Epoch-ms, Long) neben der {@link #MARKE} im Raid-PDC -
     * so ueberlebt er einen Neustart (Paper speichert die PDC mit raids.dat).
     */
    static final NamespacedKey START = new NamespacedKey("freimarken", "ueberfall_start");

    /**
     * [R50 A50] Ein laufender Raid, wie ihn die Grenze zaehlt: die Kampfkennung ({@code null}:
     * ohne Marke, vor dem Update), sein Beginn (0: unbekannt) und ob seine Mitte geladen ist.
     */
    record Raidstand(UUID marke, long startMs, boolean geladen) {
    }

    /** Warum ein Ueberfall abgewiesen wurde. */
    enum Grund { WELT, ZAHL, BESITZ, STOERUNG }

    /** Wo ein Gegenstand gelandet ist. */
    enum Ablage { INVENTAR, FACH, BODEN }

    /** Was die Wache von den Welten wissen muss - das Plugin fuellt es. */
    interface Welten {
        /** Der Name wie unter welten: - oder null (keine Freimarken-Welt). */
        String name(World welt);

        /** Der Anzeigename fuer die Saetze. */
        String anzeige(String welt);

        /** B49: liegt im Quadrat mitte +- radius fremder Besitz (Stoerung: ja)? */
        boolean fremderBesitz(Location mitte, int radius, UUID spieler);

        /**
         * [R50 A50] ALLE laufenden Raids (Status ONGOING) der Freimarken-Welten, auch die mit
         * entladener Mitte (die ticken nicht, bleiben aber ONGOING und gespeichert) - als
         * {@link Raidstand}. Die Grenze zaehlt aus DIESER Liste, nicht aus einer eigenen.
         */
        List<Raidstand> raids();

        /** Die Spieler im Umkreis (gleiche Welt). */
        Collection<? extends Player> nahe(Location mitte, int radius);

        /** Der Spieler, wenn er online ist - sonst null. */
        Player spieler(UUID kennung);
    }

    /** Was die Wache in Haende gibt - das Plugin fuellt es (Inventar, Abholfach, Boden). */
    interface Hand {
        /**
         * Nimmt das Ueberfall-Omen ab - sein Verstaerker, oder -1 ohne Omen (dann ist nichts
         * genommen und nichts geht zurueck).
         */
        int nimmOmen(Player wer);

        /** Eine Unheilvolle Flasche mit diesem Verstaerker (0 = Stufe I). */
        Ablage flasche(Player wer, int verstaerker);

        /** Wirft die persoenliche Beute dieser Tabelle und gibt sie - null: nichts geworfen. */
        Ablage beute(Player wer, Gegnerwerte.Beutetabelle tabelle);
    }

    /**
     * Die Hand im Spiel: ins Inventar, der Rest ins Abholfach (wie die Gegnerbeute); nur
     * wenn das Fach gestoert ist, liegt er zu Fuessen.
     */
    static final class Bukkithand implements Hand {
        private final Supplier<Gegnerwache.Anbindung> fach;
        private final Logger log;
        private final java.util.Random zufall = new java.util.Random();

        Bukkithand(Supplier<Gegnerwache.Anbindung> fach, Logger log) {
            this.fach = fach;
            this.log = log;
        }

        @Override
        public int nimmOmen(Player wer) {
            PotionEffect omen = wer.getPotionEffect(PotionEffectType.RAID_OMEN);
            if (omen == null) {
                return -1;
            }
            wer.removePotionEffect(PotionEffectType.RAID_OMEN);
            return Math.max(0, omen.getAmplifier());
        }

        @Override
        public Ablage flasche(Player wer, int verstaerker) {
            ItemStack s = new ItemStack(Material.OMINOUS_BOTTLE);
            if (s.getItemMeta() instanceof OminousBottleMeta meta) {
                meta.setAmplifier(verstaerker);
                s.setItemMeta(meta);
            }
            return gib(wer, List.of(s));
        }

        @Override
        public Ablage beute(Player wer, Gegnerwerte.Beutetabelle tabelle) {
            List<ItemStack> stuecke = new ArrayList<>();
            for (Gegnerbeute.Fund f : Gegnerbeute.wirf(tabelle, zufall::nextInt)) {
                ItemStack s = Gegnerwache.stueck(f);
                if (s != null) {
                    stuecke.add(s);
                }
            }
            return stuecke.isEmpty() ? null : gib(wer, stuecke);
        }

        private Ablage gib(Player p, List<ItemStack> stuecke) {
            Map<Integer, ItemStack> rest = p.getInventory()
                    .addItem(stuecke.toArray(ItemStack[]::new));
            if (rest.isEmpty()) {
                return Ablage.INVENTAR;
            }
            List<ItemStack> uebrig = new ArrayList<>(rest.values());
            try {
                Gegnerwache.Anbindung an = fach.get();
                if (an == null) {
                    throw new IllegalStateException("kein Abholfach");
                }
                an.insFach(p.getUniqueId(), uebrig);
                return Ablage.FACH;
            } catch (RuntimeException fehler) {
                log.log(Level.WARNING, "Ueberfall: Stuecke fuer " + p.getName() + " kamen"
                        + " nicht ins Abholfach (" + fehler.getClass().getSimpleName()
                        + ") - sie liegen zu seinen Fuessen.", fehler);
                for (ItemStack s : uebrig) {
                    p.getWorld().dropItem(p.getLocation(), s);
                }
                return Ablage.BODEN;
            }
        }
    }

    /** Nebenfaden (Datenbank lesen) und Hauptfaden (freischalten, senden). */
    interface Planer {
        void nebenher(Runnable tat);

        void danach(Runnable tat);

        /** In den Proben: beides sofort. */
        Planer SOFORT = new Planer() {
            @Override
            public void nebenher(Runnable tat) {
                tat.run();
            }

            @Override
            public void danach(Runnable tat) {
                tat.run();
            }
        };
    }

    /** Ein Beitrag zu einem Ueberfall. */
    static final class Beitrag {
        double schaden;
        double abgewehrt;
    }

    /** Ein laufender Ueberfall, nur im Speicher (ein Neustart schliesst den Kampf). */
    static final class Lauf {
        final UUID kampf;
        final String welt;
        final boolean platz;
        /** [R50 A50] Beginn in Epoch-ms - 0: unbekannt (zaehlt nie als zu lang). */
        final long startMs;
        double gesamt;
        final Map<UUID, Beitrag> beitraege = new ConcurrentHashMap<>();
        final Map<UUID, Set<UUID>> adressen = new ConcurrentHashMap<>();
        /** Je Angreifer der letzte eigene Schlag: Spieler -> Zeit (fuer Brandschaden). */
        final Map<UUID, Map<UUID, Long>> schlaege = new ConcurrentHashMap<>();

        Lauf(UUID kampf, String welt, boolean platz) {
            this(kampf, welt, platz, 0L);
        }

        Lauf(UUID kampf, String welt, boolean platz, long startMs) {
            this.kampf = kampf;
            this.welt = welt;
            this.platz = platz;
            this.startMs = startMs;
        }

        Beitrag von(UUID spieler) {
            return beitraege.computeIfAbsent(spieler, s -> new Beitrag());
        }

        double spielerSchaden() {
            return beitraege.values().stream().mapToDouble(b -> b.schaden).sum();
        }
    }

    private final Supplier<Gegnerwerte> werte;
    private final Supplier<Gegnerbuch> buch;
    private final Supplier<Sprache> sprache;
    private final Supplier<Elitehaken> haken;
    private final Supplier<Gegnerwache.Anbindung> gegner;
    private final Welten welten;
    private final Hand hand;
    private final Planer planer;
    private final Supplier<Instant> jetzt;
    private final Supplier<ZoneId> zone;
    private final LongSupplier millis;
    private final Logger log;
    private final Map<UUID, Lauf> laeufe = new ConcurrentHashMap<>();
    /** Die eigene Absage zwischen HIGH und MONITOR - nur im Hauptfaden. */
    private RaidTriggerEvent abgewiesen;
    private Grund abgewiesenGrund;

    Ueberfallwache(Supplier<Gegnerwerte> werte, Supplier<Gegnerbuch> buch,
                   Supplier<Sprache> sprache, Supplier<Elitehaken> haken,
                   Supplier<Gegnerwache.Anbindung> gegner, Welten welten, Hand hand,
                   Planer planer, Supplier<Instant> jetzt, Supplier<ZoneId> zone,
                   LongSupplier millis, Logger log) {
        this.werte = werte;
        this.buch = buch;
        this.sprache = sprache;
        this.haken = haken == null ? () -> Elitehaken.KEINER : haken;
        this.gegner = gegner == null ? () -> null : gegner;
        this.welten = welten;
        this.hand = hand;
        this.planer = planer == null ? Planer.SOFORT : planer;
        this.jetzt = jetzt;
        this.zone = zone;
        this.millis = millis;
        this.log = log;
    }

    // ------------------------------------------------------------------ Ort

    /** Prueft den Ausloeser und sagt ab - die Flasche kommt erst auf MONITOR. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimAusloesen(RaidTriggerEvent ereignis) {
        Grund grund;
        try {
            grund = pruefe(ereignis.getRaid(), ereignis.getWorld(), ereignis.getPlayer());
        } catch (RuntimeException fehler) {
            log.log(Level.WARNING, "Ueberfall: Pruefung gestoert ("
                    + fehler.getClass().getSimpleName() + ") - abgewiesen.", fehler);
            grund = Grund.STOERUNG;
        }
        if (grund != null) {
            ereignis.setCancelled(true);
            abgewiesen = ereignis;
            abgewiesenGrund = grund;
        }
    }

    /**
     * Warum dieser Ueberfall nicht beginnen darf - oder null. Reihenfolge: Welt, Zahl (nur
     * ein neuer), Besitz.
     */
    Grund pruefe(Raid raid, World welt, Player wer) {
        Gegnerwerte.Ueberfallwerte u = werte.get().ueberfall();
        String name = welten.name(welt);
        if (name == null || !u.erlaubt(name)) {
            return Grund.WELT;
        }
        if (neu(raid) && zahl() >= u.hoechstensGleichzeitig()) {
            return Grund.ZAHL;
        }
        if (welten.fremderBesitz(raid.getLocation(), u.pruefRadius(), wer.getUniqueId())) {
            return Grund.BESITZ;
        }
        return null;
    }

    /**
     * [R50 A50] Wie viele Ueberfaelle zugleich zaehlen - gezaehlt aus den RAIDS selbst
     * ({@link Welten#raids()}), nicht aus der Liste {@code laeufe}: Ein Raid mit Marke zaehlt,
     * solange er ONGOING ist - auch EINGEFROREN (Mitte entladen) und auch nach einem Neustart
     * (Marke und Beginn stehen im Raid-PDC) -, es sei denn, er besteht laenger als
     * {@code ueberfall.hoechstens-minuten} ({@link Gegnerwerte.Ueberfallwerte#zaehlt}). Ein
     * Raid ohne Marke (vor dem Update) zaehlt nur mit geladener Mitte.
     *
     * <p>SEITENEFFEKT [R55 G55]: Dabei wird die Liste {@code laeufe} abgeglichen - ein
     * Eintrag, zu dem es keinen laufenden Raid mehr gibt (Raid ohne Ereignis beendet, Welt
     * entladen), faellt heraus und sein Kampf wird als Rueckzug geschlossen; er belegt keinen
     * Platz bis zum Neustart. Gerufen aus {@code pruefe} (ein neuer Raid) UND beim Aufbau der
     * Seite "Ueberfaelle" am Lockmittel-Haendler (Ueberfallseite, "laufen") - auch ein Blick
     * ins Menue kann also einen Lauf schliessen. Siegt ein so geschlossener Raid spaeter doch
     * (seine Welt wieder geladen), findet {@link #beimEnde} keinen Lauf mehr und sagt
     * {@link UeberfallSatz#OHNE_WERTUNG} - wie nach einem Neustart.
     */
    int zahl() {
        Gegnerwerte.Ueberfallwerte u = werte.get().ueberfall();
        long nun = jetzt.get().toEpochMilli();
        Set<UUID> markiert = new java.util.HashSet<>();
        int n = 0;
        for (Raidstand r : welten.raids()) {
            if (r.marke() == null) {
                if (r.geladen()) {
                    n++;
                }
                continue;
            }
            markiert.add(r.marke());
            if (u.zaehlt(r.startMs(), nun)) {
                n++;
            }
        }
        for (Lauf l : List.copyOf(laeufe.values())) {
            if (!markiert.contains(l.kampf) && laeufe.remove(l.kampf, l)) {
                schliesse(l);
            }
        }
        return n;
    }

    /**
     * [R50 A50] Die laufenden Raids dieser Liste als {@link Raidstand}: Status ONGOING, ob die
     * Mitte geladen ist, Marke und Beginn aus dem PDC. Ein Raid mit Marke, aber ohne Beginn
     * (aus der Zeit vor dem Update) bekommt hier {@code nunMs} als Beginn gestempelt - er
     * verfaellt dann nach der Hoechstdauer wie jeder andere. Die EINE Stelle, die das
     * Plugin aus {@code World.getRaids()} fuellt (Welten.raids).
     */
    static List<Raidstand> raidstaende(Collection<? extends Raid> raids,
                                       java.util.function.Predicate<Location> geladen,
                                       long nunMs) {
        List<Raidstand> aus = new ArrayList<>();
        for (Raid r : raids) {
            if (r.getStatus() != Raid.RaidStatus.ONGOING) {
                continue;
            }
            UUID marke = marke(r);
            long start = 0L;
            if (marke != null) {
                start = start(r);
                if (start <= 0L) {
                    start = nunMs;
                    r.getPersistentDataContainer().set(START, PersistentDataType.LONG, start);
                }
            }
            aus.add(new Raidstand(marke, start, geladen.test(r.getLocation())));
        }
        return aus;
    }

    /** Der Beginn des Ueberfalls (Epoch-ms) am Raid - oder 0 (nicht gestempelt). */
    static long start(Raid raid) {
        if (raid == null) {
            return 0L;
        }
        Long ms = raid.getPersistentDataContainer().get(START, PersistentDataType.LONG);
        return ms == null ? 0L : ms;
    }

    /** Ein neuer Raid: noch ohne Kennung im Raid-Verzeichnis und ohne Marke. */
    static boolean neu(Raid raid) {
        return raid.getId() < 0 && marke(raid) == null;
    }

    /** Nach allen: Absage -> Omen ab, Flasche zurueck; sonst ein neuer Kampf. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void nachAusloesen(RaidTriggerEvent ereignis) {
        boolean eigen = ereignis == abgewiesen;
        Grund grund = abgewiesenGrund;
        abgewiesen = null;
        abgewiesenGrund = null;
        if (ereignis.isCancelled()) {
            if (eigen) {
                weise(ereignis.getPlayer(), ereignis.getWorld(), grund);
            }
            return;
        }
        if (!neu(ereignis.getRaid())) {
            return;
        }
        try {
            beginne(ereignis.getRaid(), ereignis.getWorld(), ereignis.getPlayer());
        } catch (RuntimeException fehler) {
            log.log(Level.WARNING, "Ueberfall: Kampf nicht angelegt ("
                    + fehler.getClass().getSimpleName() + ") - er laeuft ohne Wertung.",
                    fehler);
        }
    }

    /** Die Abweisung: Satz, dann erst das Omen ab, dann die Flasche. */
    void weise(Player wer, World welt, Grund grund) {
        Gegnerwerte.Ueberfallwerte u = werte.get().ueberfall();
        switch (grund == null ? Grund.STOERUNG : grund) {
            case WELT -> {
                String name = welten.name(welt);
                sende(wer, UeberfallSatz.ABGEWIESEN_WELT, Einsatz.von("welt",
                        name == null ? welt.getName() : welten.anzeige(name)));
            }
            case ZAHL -> sende(wer, UeberfallSatz.ABGEWIESEN_ZAHL,
                    Einsatz.von("zahl", u.hoechstensGleichzeitig()));
            case BESITZ -> sende(wer, UeberfallSatz.ABGEWIESEN_BESITZ,
                    Einsatz.von("umkreis", u.pruefRadius()));
            default -> sende(wer, UeberfallSatz.ABGEWIESEN_STOERUNG, Einsatz.keine());
        }
        if (!u.flascheZurueck()) {
            return;
        }
        // ERST das Omen ab, DANN die Flasche - ohne Omen am Spieler nichts zurueck.
        int omen = hand.nimmOmen(wer);
        if (omen < 0) {
            return;
        }
        int verstaerker = Math.min(4, omen);
        Ablage wo = hand.flasche(wer, verstaerker);
        sende(wer, UeberfallSatz.FLASCHE, Einsatz.von("stufe", verstaerker + 1L));
        melde(wer, wo);
    }

    /** Ein erlaubter neuer Ueberfall: Kampf anlegen, Platz belegen, Marke setzen. */
    void beginne(Raid raid, World welt, Player wer) {
        Gegnerbuch b = buch.get();
        String name = welten.name(welt);
        if (b == null || name == null) {
            return;
        }
        Gegnerwerte.Ueberfallwerte u = werte.get().ueberfall();
        Instant nun = jetzt.get();
        UUID kampf = b.beginne(name, u.art(), Gegnerablage.Weg.UEBERFALL,
                wer == null ? null : wer.getUniqueId(), 0L, nun);
        boolean platz = b.belege(kampf, auftritt(name, u), nun, zone.get());
        raid.getPersistentDataContainer().set(MARKE, PersistentDataType.STRING,
                kampf.toString());
        // [R50 A50] Der Beginn steht neben der Marke im Raid (neustartfest).
        raid.getPersistentDataContainer().set(START, PersistentDataType.LONG,
                nun.toEpochMilli());
        laeufe.put(kampf, new Lauf(kampf, name, platz, nun.toEpochMilli()));
    }

    /** Der Platz der persoenlichen Beute je Welt - ein eigener Auftritt (A49). */
    static Gegnerwerte.Auftritt auftritt(String welt, Gegnerwerte.Ueberfallwerte u) {
        return new Gegnerwerte.Auftritt(welt, u.art(), Gegnerwerte.Ortsregel.OFFEN,
                u.abklingzeitMinuten(), null, false, null, 0,
                Gegnerwerte.Takt.abklingzeit(u.abklingzeitMinuten()),
                u.kampfHoechstensMinuten(), null);
    }

    /** Die Kampfkennung am Raid - oder null. */
    static UUID marke(Raid raid) {
        if (raid == null) {
            return null;
        }
        String text = raid.getPersistentDataContainer().get(MARKE, PersistentDataType.STRING);
        if (text == null) {
            return null;
        }
        try {
            return UUID.fromString(text);
        } catch (IllegalArgumentException kaputt) {
            return null;
        }
    }

    // ------------------------------------------------------------------ Bloecke

    /** Kein Angreifer eines Ueberfalls aendert einen Block - Tueren, Felder, Laub. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void beimBlock(EntityChangeBlockEvent ereignis) {
        if (ereignis.getEntity() instanceof Raider r && r.getRaid() != null) {
            ereignis.setCancelled(true);
        }
    }

    // ------------------------------------------------------------------ Wellen

    /** Jede Welle: Zeile an alle in der Naehe, der Hauptmann wird Elite. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beiWelle(RaidSpawnWaveEvent ereignis) {
        Raid raid = ereignis.getRaid();
        if (marke(raid) == null) {
            return;
        }
        Gegnerwerte w = werte.get();
        Gegnerwerte.Ueberfallwerte u = w.ueberfall();
        int welle = raid.getSpawnedGroups();
        int wellen = raid.getTotalGroups();
        Location mitte = raid.getLocation();
        String name = welten.name(ereignis.getWorld());
        for (Player p : welten.nahe(mitte, u.pruefRadius())) {
            if (welle <= 1) {
                sende(p, UeberfallSatz.BEGINN, Einsatz.von("x",
                        Integer.toString(mitte.getBlockX()))
                        .mit("z", Integer.toString(mitte.getBlockZ()))
                        .mit("welt", name == null ? "" : welten.anzeige(name))
                        .mit("wellen", wellen));
            }
            sende(p, UeberfallSatz.WELLE, Einsatz.von("welle", welle).mit("wellen", wellen));
        }
        String elite = welle >= wellen ? u.bannerherr() : u.hauptmann();
        if (name != null && elite != null && !elite.isBlank()) {
            try {
                Raider wer = hauptmann(ereignis.getPatrolLeader(), ereignis.getRaiders(),
                        w.arten().get(elite));
                if (wer != null) {
                    haken.get().werteAuf(wer, elite, name);
                }
            } catch (RuntimeException fehler) {
                log.log(Level.WARNING, "Ueberfall: Hauptmann nicht aufgewertet ("
                        + fehler.getClass().getSimpleName() + ").", fehler);
            }
        }
    }

    /**
     * Wer Hauptmann wird: der Anfuehrer der Welle, wenn er die Grundart der Elite-Art hat;
     * sonst der erste Angreifer der Welle mit dieser Grundart; sonst niemand.
     */
    static Raider hauptmann(Raider anfuehrer, List<Raider> welle, Gegnerwerte.Art art) {
        if (art == null || art.basis() == null) {
            return null;
        }
        if (anfuehrer != null && passt(anfuehrer, art.basis())) {
            return anfuehrer;
        }
        for (Raider r : welle == null ? List.<Raider>of() : welle) {
            if (r != null && passt(r, art.basis())) {
                return r;
            }
        }
        return null;
    }

    private static boolean passt(Raider r, String basis) {
        return r.getType().name().toLowerCase(Locale.ROOT).equals(basis.toLowerCase(Locale.ROOT));
    }

    // ------------------------------------------------------------------ Beitrag

    /** Schaden an Angreifern und eingesteckte Treffer - nach allen Entscheidungen. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void nachSchaden(EntityDamageEvent ereignis) {
        Entity opfer = ereignis.getEntity();
        if (opfer instanceof Raider r) {
            Lauf l = lauf(r.getRaid());
            if (l == null) {
                return;
            }
            Player wer = ereignis instanceof EntityDamageByEntityEvent d
                    ? spielerHinter(d.getDamager()) : null;
            // Hoechstens das Leben vor dem Treffer (wie der Farmschutz): Ueberschaden eines
            // Golems oder ein Riesenschlag nach dem Fallturm verschoebe sonst die 70 %.
            zaehle(l, opfer.getUniqueId(), Math.min(ereignis.getFinalDamage(),
                    Math.max(0.0, r.getHealth())),
                    ereignis.getCause().name().toLowerCase(Locale.ROOT),
                    wer == null ? null : wer.getUniqueId(), millis.getAsLong(),
                    werte.get().anteil());
            if (wer != null) {
                frageAdressen(l, wer.getUniqueId());
            }
            return;
        }
        if (opfer instanceof Player p && ereignis instanceof EntityDamageByEntityEvent d) {
            Entity quelle = d.getDamager();
            if (quelle instanceof Projectile pr && pr.getShooter() instanceof Entity schuetze) {
                quelle = schuetze;
            }
            if (quelle instanceof Raider r) {
                Lauf l = lauf(r.getRaid());
                if (l != null) {
                    l.von(p.getUniqueId()).abgewehrt += ereignis.getFinalDamage();
                    // [R49b G49b] Auch wer nur Treffer einsteckt, wird nach seiner Adresse
                    // gefragt - sonst zaehlte ein Zweitkonto als eigene Gruppe.
                    frageAdressen(l, p.getUniqueId());
                }
            }
        }
    }

    /**
     * Ein Treffer an einem Angreifer: immer in {@code gesamt}; ein Spieler dahinter bekommt
     * ihn als Beitrag (ein eigener Schlag wird vermerkt). Brandschaden ohne Spieler zaehlt
     * fuer den, der DIESEN Angreifer zuletzt selbst traf, in der Frist - sonst fuer niemanden.
     */
    static void zaehle(Lauf l, UUID angreifer, double schaden, String ursache, UUID wer,
                       long nun, Gegnerwerte.Anteilwerte w) {
        l.gesamt += schaden;
        Map<UUID, Long> schlaege = l.schlaege.computeIfAbsent(angreifer,
                a -> new ConcurrentHashMap<>());
        if (wer != null) {
            l.von(wer).schaden += schaden;
            if (Gegnertopf.eigenerSchlag(ursache, schaden, w)) {
                schlaege.put(wer, nun);
            }
            return;
        }
        UUID brand = Gegnertopf.brandVon(ursache, schlaege, nun, w);
        Beitrag b = brand == null ? null : l.beitraege.get(brand);
        if (b != null) {
            b.schaden += schaden;
        }
    }

    /** Spieler oder Schuetze eines Geschosses - Haustiere und Golems zaehlen nie. */
    static Player spielerHinter(Entity e) {
        if (e instanceof Player p) {
            return p;
        }
        if (e instanceof Projectile pr && pr.getShooter() instanceof Player p) {
            return p;
        }
        return null;
    }

    /** Zweitkonten einmal je Teilnehmer fragen (Nebenfaden) - wie die Gegnerwache. */
    private void frageAdressen(Lauf l, UUID spieler) {
        Gegnerwache.Anbindung an = gegner.get();
        if (an == null || l.adressen.putIfAbsent(spieler, Set.of()) != null) {
            return;
        }
        planer.nebenher(() -> {
            try {
                l.adressen.put(spieler, Set.copyOf(an.teilen(spieler)));
            } catch (RuntimeException fehler) {
                // Unbekannt: eigene Gruppe.
            }
        });
    }

    /**
     * Der laufende Ueberfall dieses Raids - oder null (ohne Marke, nach einem Neustart oder
     * [R55 G55] nach dem Abgleich in {@link #zahl()}).
     */
    Lauf lauf(Raid raid) {
        UUID kampf = marke(raid);
        return kampf == null ? null : laeufe.get(kampf);
    }

    // ------------------------------------------------------------------ Ende

    /** Sieg oder Niederlage (Paper ruft das Ende auch bei LOSS, mit leerer Siegerliste). */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimEnde(RaidFinishEvent ereignis) {
        Raid raid = ereignis.getRaid();
        UUID kampf = marke(raid);
        if (kampf == null) {
            return;
        }
        Lauf l = laeufe.remove(kampf);
        Location mitte = raid.getLocation();
        int umkreis = werte.get().ueberfall().pruefRadius();
        if (raid.getStatus() != Raid.RaidStatus.VICTORY) {
            schliesse(l);
            for (Player p : welten.nahe(mitte, umkreis)) {
                sende(p, UeberfallSatz.NIEDERLAGE, Einsatz.keine());
            }
            return;
        }
        if (l == null) {
            for (Player p : ereignis.getWinners()) {
                sende(p, UeberfallSatz.OHNE_WERTUNG, Einsatz.keine());
            }
            return;
        }
        try {
            werte(l);
        } catch (RuntimeException fehler) {
            log.log(Level.SEVERE, "Ueberfall: Sieg nicht gewertet ("
                    + fehler.getClass().getSimpleName() + ") - die Kampfzeile bleibt OFFEN.",
                    fehler);
        }
    }

    /** Abzug (Zeit, Frieden, kein Platz, kein Dorf) - nach dem Ende ein No-op. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimAbbruch(RaidStopEvent ereignis) {
        UUID kampf = marke(ereignis.getRaid());
        Lauf l = kampf == null ? null : laeufe.remove(kampf);
        if (l == null) {
            return;
        }
        schliesse(l);
        for (UUID wer : l.beitraege.keySet()) {
            Player p = welten.spieler(wer);
            if (p != null) {
                sende(p, UeberfallSatz.ABGEZOGEN, Einsatz.keine());
            }
        }
    }

    private void schliesse(Lauf l) {
        Gegnerbuch b = buch.get();
        if (l != null && b != null) {
            try {
                b.rueckzug(l.kampf);
            } catch (RuntimeException fehler) {
                log.log(Level.WARNING, "Ueberfall: Rueckzug nicht vermerkt ("
                        + fehler.getClass().getSimpleName() + ") - der naechste Start"
                        + " schliesst den Kampf.", fehler);
            }
        }
    }

    /** Der Sieg: Anteile ohne Mark, Platz, Beute, Titel. */
    void werte(Lauf l) {
        Gegnerbuch b = buch.get();
        if (b == null) {
            return;
        }
        Gegnerwerte w = werte.get();
        Gegnerwerte.Ueberfallwerte u = w.ueberfall();
        Map<UUID, String> gruppe = Gegnertopf.gruppen(l.beitraege.keySet(), l.adressen);
        Gegnerwache.Anbindung an = gegner.get();
        String jaegerBeruf = w.anteil().jaegerBeruf();
        List<Gegnertopf.Beitrag> liste = new ArrayList<>();
        l.beitraege.forEach((spieler, bt) -> liste.add(new Gegnertopf.Beitrag(spieler,
                gruppe.get(spieler), bt.schaden, 0.0, bt.abgewehrt, 0,
                jaeger(an, spieler, jaegerBeruf))));
        Gegnertopf.Teilung t = Gegnertopf.teile(liste, l.gesamt, 0L, w.anteil());
        if (t.anteile().isEmpty()) {
            schliesse(l);
            return;
        }
        long anteil = l.gesamt <= 0.0 ? 100L
                : (long) Math.floor(l.spielerSchaden() * 100.0 / l.gesamt);
        boolean verfallen = l.gesamt > 0.0
                && l.spielerSchaden() * 100.0 < l.gesamt * u.spielerSchadenMindestProzent();
        Instant nun = jetzt.get();
        // [R50 A50] Ein Ueberfall, der laenger bestand als die Hoechstdauer, verfaellt fuer
        // Beute und Titel (wie ein Boss nach kampf-hoechstens-minuten) - der Raid selbst bleibt
        // Vanilla. Vor dem Spielerschaden-Satz: der Grund "zu lang" ist der klarere.
        if (!u.zaehlt(l.startMs, nun.toEpochMilli())) {
            if (b.sieg(l.kampf, t.anteile(), Gegnerablage.Stand.VERFALLEN)) {
                for (Gegnertopf.Anteil a : t.anteile()) {
                    Player p = welten.spieler(a.spieler());
                    if (p != null) {
                        sende(p, UeberfallSatz.VERFALLEN_ZEIT, Einsatz.von("minuten",
                                u.hoechstensMinuten()));
                    }
                }
            }
            return;
        }
        if (verfallen) {
            if (b.sieg(l.kampf, t.anteile(), Gegnerablage.Stand.VERFALLEN)) {
                for (Gegnertopf.Anteil a : t.anteile()) {
                    Player p = welten.spieler(a.spieler());
                    if (p != null) {
                        sende(p, UeberfallSatz.VERFALLEN, Einsatz.von("anteil", anteil)
                                .mit("mindest", u.spielerSchadenMindestProzent()));
                    }
                }
            }
            return;
        }
        boolean mitPlatz = b.verbrauchePlatz(l.kampf, nun, zone.get());
        if (!b.sieg(l.kampf, t.anteile(), mitPlatz ? Gegnerablage.Stand.SIEG
                : Gegnerablage.Stand.SIEG_OHNE_PLATZ)) {
            return;
        }
        Gegnerwerte.Beutetabelle tabelle = u.beute() == null ? null : w.beute().get(u.beute());
        for (Gegnertopf.Anteil a : t.anteile()) {
            Player p = welten.spieler(a.spieler());
            if (p == null) {
                continue;
            }
            Einsatz e = Einsatz.von("anteil", a.promille() / 10L);
            if (mitPlatz) {
                sende(p, UeberfallSatz.SIEG, e);
                if (tabelle != null) {
                    melde(p, hand.beute(p, tabelle));
                }
            } else {
                sende(p, UeberfallSatz.SIEG_OHNE_PLATZ, e);
            }
        }
        titel(b, w, u.art(), t.anteile());
    }

    /** Die Leiter titel.arten.<art> - lesen im Nebenfaden, freischalten im Hauptfaden. */
    private void titel(Gegnerbuch b, Gegnerwerte w, String art, List<Gegnertopf.Anteil> anteile) {
        Gegnerwerte.Titelwerte tw = w.titel();
        Gegnerwache.Anbindung an = gegner.get();
        if (an == null || tw.arten().getOrDefault(art, List.of()).isEmpty()) {
            return;
        }
        for (Gegnertopf.Anteil a : anteile) {
            UUID wer = a.spieler();
            planer.nebenher(() -> {
                int siege;
                try {
                    siege = b.ablage().siegeArten(wer, Set.of(art));
                } catch (RuntimeException fehler) {
                    log.log(Level.WARNING, "Ueberfall: Siege von " + wer + " nicht gelesen ("
                            + fehler.getClass().getSimpleName() + ") - Titel beim naechsten"
                            + " Sieg.", fehler);
                    return;
                }
                List<String> zu = tw.zustehendArt(art, siege);
                if (zu.isEmpty()) {
                    return;
                }
                planer.danach(() -> {
                    List<String> neu;
                    try {
                        neu = an.verleihe(wer, zu);
                    } catch (RuntimeException fehler) {
                        log.log(Level.WARNING, "Ueberfall: Titel fuer " + wer + " nicht"
                                + " freigeschaltet (" + fehler.getClass().getSimpleName()
                                + ") - beim naechsten Sieg erneut.", fehler);
                        return;
                    }
                    Player p = welten.spieler(wer);
                    if (p != null && !neu.isEmpty()) {
                        sende(p, UeberfallSatz.TITEL_NEU, Einsatz.von("siege", (long) siege));
                    }
                });
            });
        }
    }

    private static boolean jaeger(Gegnerwache.Anbindung an, UUID spieler, String beruf) {
        try {
            return an != null && an.haeltBeruf(spieler, beruf);
        } catch (RuntimeException fehler) {
            return false;
        }
    }

    /** Wie viele Ueberfaelle diese Wache gerade wertet - fuer Bericht und Seite. */
    int gewertet() {
        return laeufe.size();
    }

    /** Ob in dieser Welt gerade ein gewerteter Ueberfall laeuft - fuer die Seite. */
    boolean laeuftIn(String welt) {
        return laeufe.values().stream().anyMatch(l -> l.welt.equals(welt));
    }

    /** Beim Beenden: die Laeufe vergessen (die Kampfzeilen schliesst der naechste Start). */
    void vergiss() {
        laeufe.clear();
    }

    private void melde(Player p, Ablage wo) {
        if (wo == Ablage.FACH) {
            sende(p, UeberfallSatz.FACH, Einsatz.keine());
        } else if (wo == Ablage.BODEN) {
            sende(p, UeberfallSatz.BODEN, Einsatz.keine());
        }
    }

    /** Die EINE Sendestelle dieser Wache. */
    private void sende(Player p, Satz satz, Einsatz einsatz) {
        Sprache s = sprache.get();
        if (s != null && p != null) {
            s.bau(satz, 1L, einsatz).forEach(p::sendMessage);
        }
    }

    /** Fuer die Proben: einen Lauf ohne Ausloeser anlegen (wie nach beginne). */
    void legeLauf(Lauf l) {
        laeufe.put(l.kampf, l);
    }

    /** Fuer Bericht und Proben. */
    Map<UUID, Lauf> laeufe() {
        return java.util.Collections.unmodifiableMap(laeufe);
    }
}
