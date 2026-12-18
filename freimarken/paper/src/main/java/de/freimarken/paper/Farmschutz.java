package de.freimarken.paper;

import de.freimarken.kern.Farmregel;
import de.freimarken.kern.Farmschutzwerte;
import de.freimarken.kern.Farmurteil;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.function.ToDoubleFunction;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Allay;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.ChestedHorse;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Fox;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.Tameable;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

/**
 * DER FARMSCHUTZ - die Fassade [13.12.2026, R49 Plan 2.2; Geruest N49, gefuellt Bahn C].
 *
 * <p>Die Regel: Ertrag nur von Spielerhand, und was Farmen speist, entsteht nicht. Diese
 * Klasse ist die EINE Stelle, die die drei Wachen ({@link Farmwesenwache},
 * {@link Dorfwache}, {@link Pflanzenwache}) fragen - keine Wache entscheidet selbst, ob
 * eine Regel in einer Welt gilt oder wer hinter einer Ursache steht.
 *
 * <p><b>Was sie selbst tut (Bahn C):</b> Sie zaehlt die Treffer von Spielerhand
 * (MONITOR) und faellt beim Tod das Urteil (LOWEST): Gibt das Wesen keinen Ertrag, werden
 * die Drops geleert (getragener Besitz bleibt), die Erfahrung wird 0, es raucht, und ein
 * Satz sagt warum. Das Urteil steht danach AM WESEN ({@link #URTEIL}) - jeder spaetere
 * Hoerer liest es nur ({@link #erlaubt}, {@link #ohneErtrag}).
 *
 * <p><b>Ohne Werte still:</b> Eine frisch gebaute Fassade haelt {@link Farmschutzwerte#AUS}
 * und keine Sprache - dann gilt keine Regel, und {@link #melde} tut nichts. Das Plugin
 * gibt Werte, Sprache und Takt beim Start hinein; die Instanz wird nie ersetzt.
 * Unterschriften nur ERWEITERN, nie aendern - D, E, F und G uebersetzen gegen sie.
 */
final class Farmschutz implements Listener {

    /**
     * Wer einen Wither gebaut hat [R49 Plan 1.1] - die UUID des Erbauers als Text, am
     * Wesen (Bahn F setzt sie beim Erscheinen). Die Blockwache liest sie fuer den Taeter
     * im Blockbuch, auch ueber den Schuetzen eines Geschosses. Fest und nicht aus dem
     * Plugin genommen, wie {@link Gegnermarke#GEGNER}.
     */
    static final NamespacedKey ERBAUER = new NamespacedKey("freimarken", "erbauer");

    /**
     * Ein uebernommener Vanilla-Boss [R49 Plan 2.8] - Bahn F setzt die Marke, der
     * Farmschutz stellt so markierte Wesen FREI (kein Leeren der Beute).
     */
    static final NamespacedKey VANILLA = new NamespacedKey("freimarken", "vanilla");

    /**
     * Das gefaellte Urteil am sterbenden Wesen: 1 = kein Ertrag, 0 = erlaubt. Gesetzt auf
     * LOWEST, gelesen von jedem spaeteren Hoerer - auch von {@link Verdienstwache#zahltWesen}
     * (Lohn, Faehrte, Saubere und Reiche Beute), die statisch fragt.
     */
    static final NamespacedKey URTEIL = new NamespacedKey("freimarken", "farmurteil");

    /**
     * Der Stammort eines Schleim-/Magmawuerfel-Sprosses [Behebung 2 C49]: Welt, x und z,
     * wo der STAMM starb, und ob er dort ruhte - als Text {@code welt|x|z|0/1}
     * ({@link Farmurteil.Stammort}). Gesetzt bei der Teilung ({@link #beimTeilen}), von
     * Spross zu Spross weitergereicht; die Dichte des Sprosses fragt damit am Stammort.
     *
     * <p>Mit Absicht NICHT im Raum {@code freimarken}: Ein Datenschluessel dort macht ein
     * Wesen zum Wesen des Plugins ({@link Strukturgriff#vomPlugin}) - der lebende Spross
     * zaehlte dann nicht mehr gegen die Wesengrenze ({@link Chunkgrenzwache}).
     */
    static final NamespacedKey STAMMORT = new NamespacedKey("freimarken_farmschutz", "stammort");

    /** Der Rauch: hoechstens einmal je Sekunde und Chunk. */
    static final long RAUCH_MS = 1000L;

    private volatile Farmschutzwerte werte = Farmschutzwerte.AUS;
    private volatile Supplier<Sprache> sprache;
    private volatile LongSupplier takt = () -> System.currentTimeMillis() / 50L;
    private volatile LongSupplier uhr = System::currentTimeMillis;
    private volatile ToDoubleFunction<LivingEntity> vollesLeben = Farmschutz::vollesLebenVon;

    private final Farmurteil.Trefferkarte treffer = new Farmurteil.Trefferkarte();
    private final Farmurteil.Dichtezaehler dichte = new Farmurteil.Dichtezaehler();
    private final Map<String, Long> rauchBis = new HashMap<>();
    private final Map<String, Long> chunkBis = new HashMap<>();
    private final Map<String, Long> spielerBis = new HashMap<>();
    private final Set<Event> angehalten = Collections.newSetFromMap(new IdentityHashMap<>());
    private long angehaltenTakt = Long.MIN_VALUE;

    /** Ohne Werte still - das Plugin gibt sie ueber die gib-Methoden hinein. */
    Farmschutz() {
    }

    // ------------------------------------------------------------------ Anbindung

    /** Die Werte aus {@code farmschutz:} - beim Start und bei jedem Neuladen. */
    void setzeWerte(Farmschutzwerte neu) {
        werte = neu == null ? Farmschutzwerte.AUS : neu;
    }

    /** Was gerade gilt. */
    Farmschutzwerte werte() {
        return werte;
    }

    /** Die Sprache - ohne sie sendet {@link #melde} nichts. */
    void gibSprache(Supplier<Sprache> quelle) {
        sprache = quelle;
    }

    /** Der Servertakt (Ticks) - fuer Nachwirkung und Angehalten. */
    void gibTakt(LongSupplier quelle) {
        if (quelle != null) {
            takt = quelle;
        }
    }

    /** Die Uhr (Millisekunden) - fuer Drosseln, Dichte und das Altern. */
    void gibUhr(LongSupplier quelle) {
        if (quelle != null) {
            uhr = quelle;
        }
    }

    /** Das volle Leben eines Wesens - die Naht fuer die Proben (das Attribut braucht den Server). */
    void gibVollesLeben(ToDoubleFunction<LivingEntity> quelle) {
        if (quelle != null) {
            vollesLeben = quelle;
        }
    }

    /** Vergisst Treffer, Dichte und Drosseln - beim Abschalten. */
    void vergiss() {
        treffer.leere();
        dichte.leere();
        rauchBis.clear();
        chunkBis.clear();
        spielerBis.clear();
        angehalten.clear();
    }

    /** Die Zeilen fuer Start- und Neuladebericht ("Farmschutz je Welt"). */
    List<String> bericht() {
        return werte.bericht();
    }

    // ------------------------------------------------------------------ Fragen

    /**
     * Ob diese Regel in dieser Welt gilt ({@code farmschutz.welten.<welt>} STATT
     * {@code farmschutz.regeln}).
     */
    boolean gilt(World welt, Farmregel regel) {
        return welt != null && regel != null && werte.gilt(welt.key().asString(), regel);
    }

    /**
     * Der Spieler hinter einer Ursache - der Spieler selbst, der Schuetze eines Geschosses,
     * der Zuender eines TNT (auch ueber einen Brandpfeil), der Werfer einer Trankwolke, der
     * Besitzer eines zahmen Wolfs. Sonst {@code null}.
     */
    Player spielerHinter(Entity ursache) {
        return spielerVon(ursache);
    }

    /** Dieselbe Frage, statisch - fuer Stellen ohne Fassade. */
    static Player spielerVon(Entity ursache) {
        if (ursache == null) {
            return null;
        }
        if (ursache instanceof Player p) {
            return p;
        }
        if (ursache instanceof Projectile geschoss) {
            return geschoss.getShooter() instanceof Player p ? p : null;
        }
        if (ursache instanceof TNTPrimed tnt) {
            Entity quelle = tnt.getSource();
            if (quelle instanceof Player p) {
                return p;
            }
            if (quelle instanceof Projectile pfeil && pfeil.getShooter() instanceof Player p) {
                return p;
            }
            return null;
        }
        if (ursache instanceof AreaEffectCloud wolke) {
            return wolke.getSource() instanceof Player p ? p : null;
        }
        if (ursache instanceof Tameable zahm && zahm.isTamed()
                && zahm.getOwner() instanceof Player p) {
            return p;
        }
        return null;
    }

    /**
     * Ob dieses gestorbene Wesen Ertrag geben darf (Beute, Erfahrung, Lohn) - das Urteil
     * "von Spielerhand", gefaellt einmal je Tod auf LOWEST. Wird nie nachgerechnet: Ohne
     * gefaelltes Urteil (lebendes Wesen, Regel aus, FREI) heisst die Antwort ja.
     */
    boolean erlaubt(LivingEntity wesen) {
        return !ohneErtrag(wesen);
    }

    /** Ob am Wesen das Urteil "kein Ertrag" steht - statisch, fuer zahltWesen. */
    static boolean ohneErtrag(Entity wesen) {
        if (wesen == null) {
            return false;
        }
        Byte b = wesen.getPersistentDataContainer().get(URTEIL, PersistentDataType.BYTE);
        return b != null && b == (byte) 1;
    }

    /** Das Farmgebiet an diesem Ort - sein Name, oder {@code null}. Fuer Bahn D (Server-Spawner). */
    String farmgebiet(Location ort) {
        if (ort == null || ort.getWorld() == null) {
            return null;
        }
        Farmschutzwerte.Farmgebiet g = werte.farmgebiet(ort.getWorld().key().asString(),
                ort.getBlockX(), ort.getBlockY(), ort.getBlockZ());
        return g == null ? null : g.name();
    }

    // ------------------------------------------------------------------ Hinweisweg

    /**
     * Zeigt eine Sperre am Ort: Rauch (hoechstens 1x je Sekunde und Chunk), dann der Satz
     * an den Taeter - oder, ohne Taeter, an die Spieler im Umkreis; diese Suche erst nach
     * der Drossel je Chunk und Regel. Je Spieler und Regel noch einmal gedrosselt. Den
     * Satz bringt die fragende Wache mit; ein {@link Satz.Art#HANDBALKEN} geht ueber den
     * Gegenstandsgurt, jeder andere in den Chat. {@code taeter} darf {@code null} sein.
     */
    void melde(Farmregel regel, Satz satz, Einsatz einsatz, Location ort, Player taeter) {
        Supplier<Sprache> quelle = sprache;
        if (quelle == null || regel == null || ort == null) {
            return;
        }
        World welt = ort.getWorld();
        if (welt == null) {
            return;
        }
        Farmschutzwerte.Hinweis h = werte.hinweis();
        long jetzt = uhr.getAsLong();
        String chunk = welt.key().asString() + ':' + (ort.getBlockX() >> 4) + ':'
                + (ort.getBlockZ() >> 4);
        if (frei(rauchBis, chunk, jetzt, RAUCH_MS)) {
            rauche(welt, ort, h.partikel());
        }
        if (satz == null) {
            return;
        }
        Collection<Player> an;
        if (taeter != null) {
            an = List.of(taeter);
        } else {
            if (!frei(chunkBis, chunk + '|' + regel.schluessel(), jetzt,
                    h.chunkSekunden() * 1000L)) {
                return;
            }
            an = welt.getNearbyPlayers(ort, h.umkreis());
        }
        Sprache s = quelle.get();
        if (s == null) {
            return;
        }
        Einsatz werteImSatz = einsatz == null ? Einsatz.keine() : einsatz;
        for (Player p : an) {
            if (!frei(spielerBis, p.getUniqueId() + "|" + regel.schluessel(), jetzt,
                    h.spielerSekunden() * 1000L)) {
                continue;
            }
            if (satz.art() == Satz.Art.HANDBALKEN) {
                p.sendActionBar(s.eineZeile(satz, werteImSatz));
            } else {
                s.sende(p, satz, werteImSatz);
            }
        }
    }

    /** Eine Drossel: frei, wenn nichts oder nur Abgelaufenes eingetragen ist - dann neu belegt. */
    private static boolean frei(Map<String, Long> drossel, String schluessel, long jetzt,
                                long dauerMs) {
        Long bis = drossel.get(schluessel);
        if (bis != null && bis > jetzt) {
            return false;
        }
        if (drossel.size() > 4096) {
            drossel.values().removeIf(b -> b <= jetzt);
        }
        drossel.put(schluessel, jetzt + Math.max(0L, dauerMs));
        return true;
    }

    private static void rauche(World welt, Location ort, String partikel) {
        org.bukkit.Particle p = partikelVon(partikel);
        if (p == null) {
            return;
        }
        welt.spawnParticle(p, ort.clone().add(0.0, 0.5, 0.0), 12, 0.3, 0.4, 0.3, 0.01);
    }

    /** Ein Partikel ohne Zusatzdaten nach Namen - oder {@code null}. */
    static org.bukkit.Particle partikelVon(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        try {
            org.bukkit.Particle p = org.bukkit.Particle.valueOf(
                    name.trim().toUpperCase(Locale.ROOT));
            return p.getDataType() == Void.class ? p : null;
        } catch (IllegalArgumentException unbekannt) {
            return null;
        }
    }

    /** Fuer den Leser: taugt dieser Partikelname? */
    static boolean partikelBekannt(String name) {
        return partikelVon(name) != null;
    }

    // ------------------------------------------------------------------ Angehalten

    /**
     * Merkt sich, dass der Farmschutz dieses Ereignis angehalten hat - das Blockbuch
     * schreibt dafuer keine Zeile. Nach Identitaet, nur fuer den laufenden Takt: Ein
     * Ereignis lebt nur in seinem Takt, und ein neuer Takt leert die Liste.
     */
    void merkeAngehalten(Event ereignis) {
        if (ereignis == null) {
            return;
        }
        long t = takt.getAsLong();
        if (t != angehaltenTakt) {
            angehalten.clear();
            angehaltenTakt = t;
        }
        angehalten.add(ereignis);
    }

    /**
     * Ob der Farmschutz dieses Ereignis angehalten hat - und es noch angehalten IST (ein
     * anderer Hoerer koennte es wieder freigegeben haben; dann ist es geschehen und gehoert
     * ins Buch).
     */
    boolean hatAngehalten(Event ereignis) {
        if (ereignis == null || angehalten.isEmpty()) {
            return false;
        }
        if (takt.getAsLong() != angehaltenTakt) {
            angehalten.clear();
            return false;
        }
        return angehalten.contains(ereignis)
                && (!(ereignis instanceof Cancellable c) || c.isCancelled());
    }

    // ------------------------------------------------------------------ Ertrag

    /**
     * Zaehlt die Treffer - nach allen Entscheidungen (MONITOR, nur was geschah).
     *
     * <p>Der heisse Weg: zuerst zwei Typvergleiche, geschrieben wird NUR bei einem Spieler
     * hinter dem Schaden; ein Schaden ohne Spieler sieht nur nach einem vorhandenen
     * Eintrag (Nachwirkung).
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void nachSchaden(EntityDamageEvent ereignis) {
        if (!(ereignis.getEntity() instanceof LivingEntity wesen) || wesen instanceof Player
                || wesen instanceof ArmorStand) {
            return;
        }
        Entity von = ereignis instanceof EntityDamageByEntityEvent d ? d.getDamager() : null;
        zaehle(wesen, von, ereignis.getCause(), ereignis.getFinalDamage());
    }

    /** Die Naht des Zaehlens - ohne Ereignis pruefbar (jenes braucht den Server). */
    void zaehle(LivingEntity wesen, Entity von, EntityDamageEvent.DamageCause ursache,
                double schaden) {
        Player spieler = spielerVon(von);
        if (spieler != null) {
            treffer.spieler(wesen.getUniqueId(), wesen.getHealth(), schaden,
                    takt.getAsLong(), uhr.getAsLong());
            return;
        }
        if (ursache == null || !treffer.hat(wesen.getUniqueId())) {
            return;
        }
        treffer.fremd(wesen.getUniqueId(), ursache.name().toLowerCase(Locale.ROOT),
                wesen.getHealth(), schaden, takt.getAsLong(), uhr.getAsLong(),
                werte.ertrag());
    }

    /**
     * Die Teilung eines Schleims oder Magmawuerfels [Behebung 2 C49]: Jeder Spross erbt den
     * {@link #STAMMORT} - die Marke des Elters, wenn er sie traegt (ein Stamm nach seinem
     * Urteil, oder selbst ein Spross), sonst den Ort des Elters. Ohne sie fand eine Farm,
     * die die kleinen weit wegtraegt, am Todesort keinen Stamm. MONITOR und nur was geschah:
     * eine abgebrochene Teilung (Gegner, Figuren, Begleiter) bringt keine Sprosse.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimTeilen(EntityTransformEvent ereignis) {
        if (ereignis.getTransformReason() != EntityTransformEvent.TransformReason.SPLIT) {
            return;
        }
        Entity elter = ereignis.getEntity();
        String stammort = elter.getPersistentDataContainer().get(STAMMORT,
                PersistentDataType.STRING);
        if (Farmurteil.Stammort.aus(stammort) == null) {
            Location ort = elter.getLocation();
            World welt = ort.getWorld();
            if (welt == null) {
                return;
            }
            stammort = new Farmurteil.Stammort(welt.key().asString(), ort.getBlockX(),
                    ort.getBlockZ(), false).text();
        }
        for (Entity kind : ereignis.getTransformedEntities()) {
            kind.getPersistentDataContainer().set(STAMMORT, PersistentDataType.STRING,
                    stammort);
        }
    }

    /** Das Urteil - als ERSTES beim Tod, damit alle spaeteren Hoerer es lesen. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void beimTod(EntityDeathEvent ereignis) {
        richte(ereignis);
    }

    /**
     * Faellt das Urteil und setzt es um. Gibt den Grund zurueck - {@code null}, wenn keine
     * Regel fragte (Spieler, Ruestungsstaender, FREI, Regel aus).
     */
    Farmurteil.Grund richte(EntityDeathEvent ereignis) {
        LivingEntity wesen = ereignis.getEntity();
        if (wesen instanceof Player || wesen instanceof ArmorStand) {
            return null;
        }
        Farmurteil.Treffer tr = treffer.nimm(wesen.getUniqueId());
        Farmschutzwerte w = werte;
        if (!w.giltIrgendwo()) {
            return null;
        }
        Location ort = wesen.getLocation();
        World welt = ort.getWorld();
        String ws = welt == null ? null : welt.key().asString();
        boolean ertrag = w.gilt(ws, Farmregel.ERTRAG);
        boolean dichteGilt = w.gilt(ws, Farmregel.DICHTE);
        boolean herkunftGilt = w.gilt(ws, Farmregel.HERKUNFT);
        boolean spawnerGilt = w.gilt(ws, Farmregel.SPAWNER_ERTRAG);
        if (!(ertrag || dichteGilt || herkunftGilt || spawnerGilt) || frei(wesen, w)) {
            return null;
        }
        Player toeter = wesen.getKiller();
        int anteil = Farmurteil.anteilProzent(tr == null ? 0.0 : tr.spielerSchaden(),
                vollesLeben.applyAsDouble(wesen));
        boolean imGebiet = dichteGilt
                && w.farmgebiet(ws, ort.getBlockX(), ort.getBlockY(), ort.getBlockZ()) != null;
        // [R50 C50] spawner-ertrag wertet die HERKUNFT (Marke vom Entstehen), nicht den
        // Todesort: ein Wesen aus einem Farmgebiets-Spawner gibt Ertrag, wo es auch stirbt;
        // eines aus einem anderen Spawner nie, auch nicht im Farmgebiet.
        // [R52 H52] "aus dem Spawner" auch nach einer Verwandlung (Herkunftsmarke).
        boolean ausSpawner = spawnerGilt && Farmwesenwache.ausSpawner(wesen)
                && !Farmwesenwache.herkunftImFarmgebiet(wesen, w);
        boolean zuWeit = herkunftGilt && zuWeit(wesen.getOrigin(), ort,
                w.herkunft().bloecke());
        String art = wesen.getType().name().toLowerCase(Locale.ROOT);
        // Der Entstehungsgrund lenkt die Dichte [Behebung C49]: Schleim-Sprosse zaehlen
        // nicht am Stammort (ruhen aber mit ihrem Stamm), gezuechtete Tiere sind frei.
        CreatureSpawnEvent.SpawnReason entstehung = wesen.getEntitySpawnReason();
        Farmurteil.Dichteweg weg = Farmurteil.dichteweg(
                entstehung == null ? null : entstehung.name());
        // Ein Schleim-Stamm zaehlt auch OHNE Spieler: Sonst teilte eine Farm die grossen
        // ohne Spieler (Fall, Golem), und die Sprosse von Hand blieben ungezaehlt.
        boolean stamm = weg == Farmurteil.Dichteweg.ZAEHLT
                && wesen instanceof org.bukkit.entity.Slime;
        // Der Spross fragt an SEINEM Stammort [Behebung 2 C49]: Eine Farm teilte die grossen
        // bei A und liess die kleinen weit weg bei B erschlagen - B fand keinen Stamm.
        Farmurteil.Stammort stammort = weg == Farmurteil.Dichteweg.FOLGT
                ? Farmurteil.Stammort.aus(wesen.getPersistentDataContainer().get(STAMMORT,
                        PersistentDataType.STRING))
                : null;
        int bx = ort.getBlockX();
        int bz = ort.getBlockZ();
        boolean voll = dichteGilt && !imGebiet && (toeter != null || stamm)
                && weg != Farmurteil.Dichteweg.FREI
                && (weg == Farmurteil.Dichteweg.FOLGT
                        ? dichte.spross(stammort, ws, art, bx, bz, uhr.getAsLong(), w.dichte())
                        : dichte.zaehle(ws, art, bx, bz, uhr.getAsLong(), w.dichte()));
        if (stamm && ws != null) {
            // Der Stamm haelt seinen Todesort und sein Dichte-Urteil fest - die Teilung
            // (beimTeilen) reicht beides an die Sprosse weiter.
            wesen.getPersistentDataContainer().set(STAMMORT, PersistentDataType.STRING,
                    new Farmurteil.Stammort(ws, bx, bz, voll).text());
        }
        Farmurteil.Grund grund = Farmurteil.urteil(ertrag, toeter != null, anteil,
                w.ertrag().mindestProzent(), ausSpawner, zuWeit, voll);
        wesen.getPersistentDataContainer().set(URTEIL, PersistentDataType.BYTE,
                grund == Farmurteil.Grund.ERLAUBT ? (byte) 0 : (byte) 1);
        if (grund == Farmurteil.Grund.ERLAUBT) {
            return grund;
        }
        if (leere(ereignis, wesen, w)) {
            switch (grund) {
                case OHNE_SPIELER -> melde(Farmregel.ERTRAG,
                        FarmschutzSatz.KEIN_ERTRAG_UMGEBUNG, Einsatz.keine(), ort, null);
                case ANTEIL -> melde(Farmregel.ERTRAG, FarmschutzSatz.KEIN_ERTRAG,
                        Einsatz.von("anteil", anteil).mit("mindest",
                                w.ertrag().mindestProzent()), ort, toeter);
                case SPAWNER -> melde(Farmregel.SPAWNER_ERTRAG, FarmschutzSatz.SPAWNER_ERTRAG,
                        Einsatz.keine(), ort, toeter);
                case HERKUNFT -> melde(Farmregel.HERKUNFT, FarmschutzSatz.HERKUNFT,
                        Einsatz.von("bloecke", w.herkunft().bloecke()), ort, toeter);
                case DICHTE -> melde(Farmregel.DICHTE, FarmschutzSatz.DICHTE,
                        Einsatz.von("art", art.replace('_', ' ')), ort, toeter);
                default -> {
                    // ERLAUBT ist oben schon zurueck.
                }
            }
        }
        return grund;
    }

    /** Herkunft: zu weit vom Entstehungsort? Ohne bekannten Ort: nein. */
    private static boolean zuWeit(Location herkunft, Location tod, int bloecke) {
        if (herkunft == null || tod == null) {
            return false;
        }
        boolean gleich = herkunft.getWorld() != null && herkunft.getWorld().equals(tod.getWorld());
        return Farmurteil.zuWeit(gleich, herkunft.getX() - tod.getX(),
                herkunft.getY() - tod.getY(), herkunft.getZ() - tod.getZ(), bloecke);
    }

    /**
     * FREI - nie getroffen [Plan 2.8]: Spieler, Ruestungsstaender, Haustiere (gezaehmt),
     * die frei-arten, Figuren ({@link Ortsfiguren#istFigur}), Gegner-Boss und Gefolge,
     * uebernommene Vanilla-Bosse ({@link #VANILLA}), Begleiter und Leihgaben. NUR ueber
     * benannte Marken - nie ueber "irgendeine freimarken-Marke", sonst waere jede Marke ein
     * Schlupfloch.
     */
    static boolean frei(LivingEntity wesen, Farmschutzwerte w) {
        if (wesen instanceof Player || wesen instanceof ArmorStand) {
            return true;
        }
        if (wesen instanceof Tameable zahm && zahm.isTamed()) {
            return true;
        }
        if (w.ertrag().freiArten().contains(wesen.getType().name().toLowerCase(Locale.ROOT))) {
            return true;
        }
        if (Ortsfiguren.istFigur(wesen)) {
            return true;
        }
        return wesen.getPersistentDataContainer().has(VANILLA)
                || Gegnermarke.istGegner(wesen)
                || Begleiterwache.istBegleiter(wesen)
                || Leihgaben.istLeihgabe(wesen);
    }

    /**
     * Leert die Beute: Jeder Drop geht, ausser getragenem Besitz und den
     * frei-gegenstaenden; die Erfahrung wird 0. Es wird NUR genommen, nie etwas
     * dazugelegt. Sagt, ob etwas genommen wurde (dann kommt Rauch und Satz).
     */
    static boolean leere(EntityDeathEvent ereignis, LivingEntity wesen, Farmschutzwerte w) {
        Map<Material, Integer> besitz = besitz(wesen, w.ertrag());
        boolean genommen = false;
        for (Iterator<ItemStack> it = ereignis.getDrops().iterator(); it.hasNext(); ) {
            ItemStack stueck = it.next();
            if (stueck == null) {
                continue;
            }
            Material m = stueck.getType();
            if (w.ertrag().freiGegenstaende().contains(m.name().toLowerCase(Locale.ROOT))) {
                continue;
            }
            int rest = besitz.getOrDefault(m, 0);
            if (rest > 0) {
                int menge = stueck.getAmount();
                if (menge > rest) {
                    stueck.setAmount(rest);
                    genommen = true;
                }
                besitz.put(m, Math.max(0, rest - menge));
                continue;
            }
            it.remove();
            genommen = true;
        }
        if (ereignis.getDroppedExp() > 0) {
            ereignis.setDroppedExp(0);
            genommen = true;
        }
        return genommen;
    }

    /**
     * Der getragene Besitz - was ein Spieler dem Wesen gab oder es aufhob: Ausruestung mit
     * sicherem Fall (Dropchance mindestens 1, so setzt das Spiel aufgehobene Stuecke),
     * Sattel und Koerperruestung, das Inventar eines Pferdes samt Truhe, der Handgegenstand
     * von Fuchs und Hilfsgeist und das Inventar eines Wesens, das eines traegt. Je Art die
     * Menge, die bleiben darf.
     *
     * <p><b>Nie Besitz</b> [Behebung C49]: Manches gibt das Spiel schon beim Entstehen mit
     * sicherem Fall (Dropchance 2.0) - die Nautilusschale des Drowned, das Banner des
     * Hauptmanns. Die Dropchance allein unterscheidet das nicht vom aufgehobenen Stueck;
     * darum nennt {@code ertrag.nie-besitz} je Art, was trotz sicherem Fall Ertrag ist.
     */
    static Map<Material, Integer> besitz(LivingEntity wesen) {
        return besitz(wesen, Farmschutzwerte.ERTRAG_VORGABE);
    }

    /** Wie {@link #besitz(LivingEntity)}, mit nie-besitz aus diesen Werten. */
    static Map<Material, Integer> besitz(LivingEntity wesen, Farmschutzwerte.Ertrag e) {
        Map<Material, Integer> b = new HashMap<>();
        Set<String> nie = e == null ? Set.of()
                : e.nieBesitz(wesen.getType().name().toLowerCase(Locale.ROOT));
        EntityEquipment ausruestung = wesen.getEquipment();
        if (ausruestung != null) {
            for (EquipmentSlot platz : EquipmentSlot.values()) {
                boolean immer = platz == EquipmentSlot.SADDLE || platz == EquipmentSlot.BODY
                        || (platz == EquipmentSlot.HAND
                        && (wesen instanceof Fox || wesen instanceof Allay));
                if (!immer) {
                    float chance;
                    try {
                        chance = ausruestung.getDropChance(platz);
                    } catch (IllegalArgumentException kein) {
                        continue;
                    }
                    if (chance < 1.0f) {
                        continue;
                    }
                }
                ItemStack s;
                try {
                    s = ausruestung.getItem(platz);
                } catch (IllegalArgumentException kein) {
                    continue;
                }
                if (!immer && s != null && !nie.isEmpty()
                        && nie.contains(s.getType().name().toLowerCase(Locale.ROOT))) {
                    continue;
                }
                zaehleDazu(b, s);
            }
        }
        if (wesen instanceof ChestedHorse truhe && truhe.isCarryingChest()) {
            b.merge(Material.CHEST, 1, Integer::sum);
        }
        // Pferd, Esel und Lama (Sattel, Truhe), Hilfsgeist, Piglin: ihr Inventar.
        if (wesen instanceof InventoryHolder halter && halter.getInventory() != null) {
            for (ItemStack s : halter.getInventory().getContents()) {
                zaehleDazu(b, s);
            }
        }
        return b;
    }

    private static void zaehleDazu(Map<Material, Integer> b, ItemStack s) {
        if (s != null && !s.isEmpty()) {
            b.merge(s.getType(), s.getAmount(), Integer::sum);
        }
    }

    /** Das volle Leben aus dem Attribut - ohne Attribut das jetzige. */
    private static double vollesLebenVon(LivingEntity wesen) {
        org.bukkit.attribute.AttributeInstance max =
                wesen.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
        return max == null ? wesen.getHealth() : max.getValue();
    }

    /**
     * Liest {@code farmschutz:} aus der ganzen Datei - die Welten aus {@code welten:}, die
     * Namen ueber den Schluesselmacher des Plugins zu Weltschluesseln, Partikel, Ursachen,
     * Wesen und Gegenstaende gegen das Spiel geprueft.
     */
    static de.freimarken.kern.Farmschutzleser.Ergebnis lies(
            org.bukkit.configuration.ConfigurationSection datei,
            java.util.function.Function<String, String> weltschluessel) {
        org.bukkit.configuration.ConfigurationSection welten =
                datei == null ? null : datei.getConfigurationSection("welten");
        Set<String> namen = welten == null ? Set.of() : welten.getKeys(false);
        org.bukkit.configuration.ConfigurationSection abschnitt =
                datei == null ? null : datei.getConfigurationSection("farmschutz");
        return de.freimarken.kern.Farmschutzleser.lies(
                abschnitt == null ? null : alsKarte(abschnitt), namen, weltschluessel,
                Farmschutz::partikelBekannt, Gegnerwerk::ursacheBekannt,
                Gegnerwerk::wesenBekannt,
                name -> Material.getMaterial(name.toUpperCase(Locale.ROOT)) != null);
    }

    /** Ein Bukkit-Abschnitt als Karte - verschachtelte Abschnitte ebenso. */
    private static Map<String, Object> alsKarte(org.bukkit.configuration.ConfigurationSection s) {
        Map<String, Object> aus = new java.util.LinkedHashMap<>();
        for (String k : s.getKeys(false)) {
            Object v = s.get(k);
            aus.put(k, v instanceof org.bukkit.configuration.ConfigurationSection c
                    ? alsKarte(c) : v);
        }
        return aus;
    }

    /** Fuer die Proben: wie viele Wesen gerade gezaehlt werden. */
    int gezaehlt() {
        return treffer.groesse();
    }
}
