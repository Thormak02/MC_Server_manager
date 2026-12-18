package de.freimarken.paper;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Logger;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Kasse;
import de.freimarken.kern.Pferdestand;
import de.freimarken.kern.Pferdewerte;
import de.freimarken.kern.Zug;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.Breedable;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Horse;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityBreedEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityDropItemEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.EntityEnterLoveModeEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.EntityPortalEvent;
import org.bukkit.event.entity.EntityRemoveEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.PlayerLeashEntityEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerShearEntityEvent;
import org.bukkit.event.vehicle.VehicleEnterEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.EntitiesUnloadEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

/**
 * Der gerufene Begleiter - das eigene Pferd in der Welt [09.12.2026, C7, Teil 7 D5].
 * Sicherheitsrelevant: Ein Pferd in der Welt ohne ALLE Riegel ist ein Dupe (Ruestung und
 * Sattel sind virtuell, Fohlen erben die Stufen).
 *
 * <p><b>Zwei Wege und keinen dritten:</b> Erscheinen nur ueber {@code rufe}, Verschwinden
 * nur ueber {@link #heim}. Jedes Wesen traegt die Marke {@link #MARKE} mit dem Wert
 * {@code besitzer:generation}; die aktiven Wesen stehen NUR im Speicher. Ein markiertes
 * Wesen, das nicht das aktive seines Besitzers ist (Absturz, fremde Generation), wird beim
 * Laden entfernt. Das Wesen ist nie dauerhaft.
 *
 * <p><b>Die Riegel</b> (je markiertem Wesen; fremde Pferde bleiben unberuehrt): kein Klick
 * (Ausruesten, Fuettern, Namensschild), kein Inventar - auch nicht beim Reiten, keine
 * Schere, keine Liebe und keine Zucht, beim Tod keine Beute und keine Erfahrung, kein
 * Schaden durch einen Spieler oder sein Geschoss, kein Stoss, kein Trank, kein fremder
 * Reiter, keine Leine, kein Fahrzeug, kein Portal. Heim geht es beim Absteigen, beim Tod,
 * beim Entladen von Chunk oder Welt, wenn der Besitzer stirbt, geht oder die Welt wechselt,
 * und beim Ende des Plugins.
 *
 * <p><b>Das Haustier [C15]</b> geht durch DIESELBEN Riegel: gleiche Marke, Wert
 * {@code besitzer:tier-generation}, ein eigener Speicher je Besitzer neben dem Pferd. Es
 * ist ein Jungtier fuer immer, unverwundbar, nie dauerhaft; beim Tod nur heim (kein Stand,
 * nichts verletzt), kein Aufsitzen, nichts fallen lassen.
 *
 * <p><b>Die Mitreise [18.12.2026, R53]</b> ist kein dritter Weg: Vor dem Sprung geht das
 * Pferd ueber {@link #heim} in den Stall, am Ziel erscheint es ueber dasselbe Erscheinen
 * wie beim Ruf ({@link #holeHervor}) - mit denselben Riegeln bis zum Stand, aber ohne Preis
 * und ohne Abklingzeit, denn es war schon draussen.
 *
 * <p>Diese Klasse sendet nichts - sie weist ab, traegt aus und raeumt.
 */
final class Begleiterwache implements Listener, Reise.Stallpferd {

    /** Die Marke jedes gerufenen Begleiters - Wert {@code besitzer:generation}. */
    static final NamespacedKey MARKE = new NamespacedKey("freimarken", "begleiter");

    /** Warum ein Begleiter heim geht - fuer das Protokoll und die Abklingzeit. */
    enum Grund {
        ABGESTIEGEN, TOD, BESITZER_TOD, ABGEMELDET, WELTWECHSEL, ENTLADEN, PORTAL, ERSETZT,
        PLUGINENDE, BEFEHL,
        /** Das Haustier wurde abgelegt [C15]. */
        ABGELEGT,
        /** Der Ruf kam nicht zu Ende (Aufsitzen gescheitert, nicht bezahlt) [C8]. */
        RUF_GESCHEITERT,
        /** Ein markiertes Wesen, das nicht das aktive ist (Absturz, alte Generation). */
        FREMD,
        /** Der Besitzer startet ein Rennen - auf der Bahn reitet jeder ein Leihpferd [C10]. */
        RENNEN,
        /** Niemand ritt es {@code stall.leerlauf-minuten} lang [C17]. */
        LEERLAUF,
        /** Der Besitzer ist fort, in fremder Welt oder weiter als {@code stall.abstand-bloecke}. */
        FERN,
        /** Der Besitzer reist im Sattel [R53]: vor dem Sprung eingestallt, am Ziel neu. */
        REISE
    }

    /** Ein aktiver Begleiter - das Wesen und seine volle Marke. */
    private record Aktiv(Entity wesen, String marke) {
    }

    private final Map<UUID, Aktiv> aktive = new HashMap<>();
    private final Map<UUID, Instant> gesperrtBis = new HashMap<>();
    /** Seit wann das gerufene Pferd ohne Reiter steht [C17] - faellt mit dem Pferd. */
    private final Map<UUID, Instant> leerSeit = new HashMap<>();
    private final String sitzung;
    private long zaehler;
    private final Supplier<Instant> uhr;
    private final LongSupplier abklingzeitSekunden;
    private final Logger protokoll;

    /**
     * @param abklingzeitSekunden je Frage gelesen (Neuladen wirkt sofort); 0 = frei
     */
    Begleiterwache(Supplier<Instant> uhr, LongSupplier abklingzeitSekunden, Logger protokoll) {
        if (uhr == null || abklingzeitSekunden == null || protokoll == null) {
            throw new IllegalArgumentException("Die Begleiterwache braucht Uhr, Abklingzeit"
                    + " und Protokoll");
        }
        this.uhr = uhr;
        this.abklingzeitSekunden = abklingzeitSekunden;
        this.protokoll = protokoll;
        // Je Pluginstart eine neue Sitzung: Ein Wesen aus einem frueheren Lauf traegt nie
        // eine Generation, die heute aktiv ist.
        this.sitzung = Long.toHexString(ThreadLocalRandom.current().nextLong());
    }

    // --- Pferdekosmetik [C14] -------------------------------------------------------------

    /** Was der Besitzer an seinem Pferd traegt - ab Werk nichts. */
    private volatile Function<UUID, Pferdekosmetik.Stand> pferdeschmuck =
            wer -> Pferdekosmetik.Stand.KEINE;

    /** Die Pferdekosmetik hereingeben - einmal beim Start (richteBahnCEin). */
    void gibPferdeschmuck(Function<UUID, Pferdekosmetik.Stand> quelle) {
        if (quelle == null) {
            throw new IllegalArgumentException("Ohne Quelle heisst: nichts angelegt");
        }
        this.pferdeschmuck = quelle;
    }

    /** Der Schmuck des Besitzers - eine Stoerung beim Lesen kostet nur den Schmuck. */
    Pferdekosmetik.Stand schmuckVon(UUID wer) {
        try {
            Pferdekosmetik.Stand stand = pferdeschmuck.apply(wer);
            return stand == null ? Pferdekosmetik.Stand.KEINE : stand;
        } catch (RuntimeException fehler) {
            protokoll.warning("Pferdekosmetik von " + wer + " nicht lesbar ("
                    + fehler.getClass().getSimpleName() + ") - das Pferd bleibt schlicht.");
            return Pferdekosmetik.Stand.KEINE;
        }
    }

    /**
     * Zeichnet das gerufene Pferd neu - nach Anlegen oder Ablegen [C14]. Ohne gerufenes
     * Pferd geschieht nichts.
     */
    void schmuecke(UUID wer) {
        if (wer == null) {
            return;
        }
        Optional<Entity> begleiter = begleiterVon(wer);
        if (begleiter.isPresent() && begleiter.get() instanceof Horse pferd) {
            Pferdekosmetik.trageAuf(pferd, schmuckVon(wer));
        }
    }

    // --- Haustier [C15] -------------------------------------------------------------------

    /** Die Art-Kennung des Haustiers im Wert der Marke - hinter dem Doppelpunkt. */
    static final String TIERKENNUNG = "tier-";

    /** Das Haustier je Besitzer - neben dem Pferd, nie zwei. */
    private final Map<UUID, Aktiv> tiere = new HashMap<>();

    /**
     * Wessen Tier wegen der Lage fehlt [C17], keinen freien Stand fand [C19] oder mit Chunk
     * oder Welt entladen wurde [C20] - es kommt im Takt zurueck, sobald er wieder sichtbar in
     * einer Rufwelt steht und Platz ist. Ein selbst abgelegtes Tier steht hier nie. Der Wert:
     * ob in dieser Wartezeit schon eine Lesestoerung geklagt wurde [C20] - er faellt mit der
     * Merke, ohne eigene Raeumstelle.
     */
    private final Map<UUID, Boolean> wartend = new HashMap<>();

    /**
     * Die Drossel der Rueckkehr nach einem FREMDEN Entfernen [C21]: hoechstens so viele
     * Rueckkehren je Besitzer im Fenster - technisch wie {@code SchmiedBefehle
     * .UNGEWISS_SPERRE_MS}, kein Einstellwert. Entfernt ein fremdes Plugin jedes frische Tier
     * sofort, entsteht so kein Kreislauf je Sekunde.
     */
    static final int RUECKKEHR_HOECHSTENS = 3;
    static final long RUECKKEHR_FENSTER_MS = 60_000L;

    /**
     * Wann das Tier je Besitzer von aussen entfernt wurde [C21] - nur im Fenster. Gewolltes
     * heim, Tod, Abmelden und Weltwechsel zaehlen nie (sie nehmen den Karteneintrag vor dem
     * Entfernen); die Merke faellt mit Abmelden, Tod und Weltwechsel.
     */
    private final Map<UUID, java.util.ArrayDeque<Instant>> entferntUm = new HashMap<>();

    /**
     * Wer im engen Gang wartet, sucht den freien Stand hoechstens alle so viele Takte [C21] -
     * technisch, kein Einstellwert; der Ruf und die anderen Wartenden bleiben je Takt.
     */
    static final int ENG_TAKTE = 2;

    /** Wie viele Takte das Tier nach einem Fehlversuch ohne Stand noch ruht [C21]. */
    private final Map<UUID, Integer> engRuhe = new HashMap<>();

    /** Die Naht zur Welt: ein Tier neben dem Spieler erscheinen lassen. */
    @FunctionalInterface
    interface Tiererscheinen {
        /** Das neue, schon ausgestattete Wesen - {@code null}, wenn es nicht erscheint. */
        Entity erscheine(Player spieler, String tier, Consumer<Entity> ausstattung);
    }

    /** Was das Haustier von aussen braucht - einmal beim Start (richteBahnCEin). */
    record Tieranschluss(Function<UUID, Optional<String>> angelegt,
                         Function<UUID, Player> spielerVon, Tiererscheinen erscheinen,
                         Consumer<Runnable> spaeter, java.util.function.IntSupplier abstand) {

        Tieranschluss {
            if (angelegt == null || spielerVon == null || erscheinen == null
                    || spaeter == null || abstand == null) {
                throw new IllegalArgumentException("Dem Tieranschluss fehlt ein Teil");
            }
        }
    }

    private volatile Tieranschluss tieranschluss;

    /** Schliesst das Haustier an - einmal beim Start. */
    void gibHaustier(Tieranschluss anschluss) {
        this.tieranschluss = anschluss;
    }

    /** Ob ein Markenwert der eines Haustiers ist. */
    static boolean istTiermarke(String marke) {
        int trenner = marke == null ? -1 : marke.indexOf(':');
        return trenner > 0 && marke.startsWith(TIERKENNUNG, trenner + 1);
    }

    /** Ob dieses Wesen ein Haustier ist - nur nach der Marke gefragt. */
    static boolean istTier(Entity wesen) {
        return istTiermarke(markeVon(wesen));
    }

    /** Das Haustier eines Spielers. */
    Optional<Entity> tierVon(UUID besitzer) {
        Aktiv aktiv = tiere.get(besitzer);
        return aktiv == null ? Optional.empty() : Optional.of(aktiv.wesen());
    }

    /**
     * DIE EINE Stelle des Haustiers: angelegt heisst da (dieselbe Art bleibt stehen),
     * abgelegt oder abwesend heisst weg. Gerufen nach Anlegen/Ablegen, beim Beitritt, nach
     * Weltwechsel und Wiederbeleben. Eine Stoerung beim Lesen kostet nur das Tier.
     */
    void zeichneTier(UUID wer) {
        Tieranschluss a = tieranschluss;
        if (a == null || wer == null) {
            return;
        }
        Player spieler = a.spielerVon().apply(wer);
        Optional<String> tier;
        try {
            tier = spieler == null ? Optional.empty() : a.angelegt().apply(wer);
        } catch (RuntimeException fehler) {
            // [C20] Wartet es, versucht der Takt es je Sekunde: eine Warnung je Wartezeit.
            if (!wartend.containsKey(wer) || wartend.replace(wer, Boolean.FALSE, Boolean.TRUE)) {
                protokoll.warning("Haustier von " + wer + " nicht lesbar ("
                        + fehler.getClass().getSimpleName() + ") - es bleibt, wie es ist.");
            }
            return;
        }
        if (tier == null || tier.isEmpty()) {
            heimTier(wer, Grund.ABGELEGT);
            wartend.remove(wer);
            return;
        }
        if (!tierDarf(spieler)) {
            warteTier(wer, Grund.ABGELEGT);
            return;
        }
        Aktiv da = tiere.get(wer);
        if (da != null && da.wesen().isValid()
                && Haustier.typ(tier.get()).map(t -> t == da.wesen().getType()).orElse(false)) {
            return;
        }
        rufeTier(spieler, tier.get());
    }

    /** Laesst das Tier erscheinen - NUR aus zeichneTier; ein altes geht vorher heim. */
    private void rufeTier(Player spieler, String tier) {
        Tieranschluss a = tieranschluss;
        UUID wer = spieler.getUniqueId();
        heimTier(wer, Grund.ERSETZT);
        if (Haustier.typ(tier).isEmpty()) {
            // Unbekannt kommt nie - die Merke faellt sofort, sonst ein Versuch je Sekunde.
            wartend.remove(wer);
            protokoll.warning("Haustier \"" + tier + "\" von " + wer + " ist kein bekanntes"
                    + " Tier - es erscheint nicht.");
            return;
        }
        String marke = marke(wer, TIERKENNUNG + neueGeneration());
        Entity wesen;
        try {
            wesen = a.erscheinen().erscheine(spieler, tier, neu -> statteTier(neu, marke));
        } catch (RuntimeException | LinkageError fehler) {
            // [C20, Pruefer 19] Ein werfendes Erscheinen versucht es nicht je Sekunde wieder:
            // die Merke faellt, eine Klage.
            wartend.remove(wer);
            protokoll.warning("Haustier von " + wer + " erscheint nicht ("
                    + fehler.getClass().getSimpleName() + ") - es wartet nicht weiter.");
            return;
        }
        // [C21] Kein Stand: der Takt ruht, bevor er wieder sucht; ein Erscheinen hebt es auf.
        if (wesen == null) {
            engRuhe.put(wer, ENG_TAKTE - 1);
        } else {
            engRuhe.remove(wer);
        }
        if (wesen != null) {
            // [C19, Gutachten 10] Die Merke faellt erst, wenn es wirklich da ist.
            wartend.remove(wer);
            tiere.put(wer, new Aktiv(wesen, marke));
        } else if (wartend.putIfAbsent(wer, Boolean.FALSE) == null) {
            // Kein freier Stand (enger Gang, Wasser): der Takt versucht es je Sekunde
            // wieder - eine Zeile beim Eintritt, keine je Fehlversuch.
            protokoll.fine("Haustier von " + wer + " findet keinen freien Stand - es kommt,"
                    + " sobald Platz ist.");
        }
    }

    /**
     * Ob das Haustier bei ihm sein darf [C17, Gutachten 8] - DIESELBE Frage wie Spur,
     * Feuerwerk und Pfeil, mit den Welten, in denen das Pferd gerufen werden darf. Wer
     * zusieht, unsichtbar oder versteckt ist, wird von seinem Tier nicht verraten.
     */
    boolean tierDarf(Player spieler) {
        return Effekthand.lage(spieler).erlaubtIn(rufschluessel());
    }

    /**
     * DER Weg zurueck: das Tier still heim und gemerkt, bis die Lage es wieder erlaubt - kein
     * Satz an Unsichtbare. Auch ein entladenes Tier [C20] (ungueltig im Takt, Chunk oder Welt
     * entladen, auf anderem Weg entfernt) kommt so ueber die Rueckkehr im Takt wieder. Ein
     * gewolltes heim (Abmelden, ERSETZT, Weltwechsel, Tod, alleHeim) kommt nie hierher.
     */
    private void warteTier(UUID wer, Grund grund) {
        heimTier(wer, grund);
        wartend.putIfAbsent(wer, Boolean.FALSE);
    }

    /** Ob der Besitzer da ist [C20] - nur dann wartet ein entladenes Tier auf ihn. */
    private boolean besitzerDa(UUID wer) {
        Tieranschluss a = tieranschluss;
        return a != null && a.spielerVon().apply(wer) != null;
    }

    /** Wie viele Tiere auf eine bessere Lage warten - fuer die Probe [C17]. */
    int wartendeTiere() {
        return wartend.size();
    }

    /** Wie viele Leerlauf-Merken stehen - fuer die Probe [C18]; faellt mit dem Pferd. */
    int leerlaufMerken() {
        return leerSeit.size();
    }

    /**
     * Die Ausstattung im Erscheinen - bevor das Tier in der Welt ist: nie dauerhaft,
     * markiert, unverwundbar, Jungtier fuer immer, keine Zucht, hebt nichts auf.
     */
    static void statteTier(Entity neu, String marke) {
        neu.setPersistent(false);
        neu.getPersistentDataContainer().set(MARKE, PersistentDataType.STRING, marke);
        neu.setInvulnerable(true);
        if (neu instanceof Breedable jung) {
            jung.setBaby();
            jung.setAgeLock(true);
            jung.setBreed(false);
        }
        if (neu instanceof LivingEntity lebend) {
            lebend.setCanPickupItems(false);
        }
    }

    /** Das Haustier heim - der einzige Weg des Tiers aus der Welt. */
    boolean heimTier(UUID besitzer, Grund grund) {
        if (besitzer == null) {
            return false;
        }
        Aktiv aktiv = tiere.remove(besitzer);
        if (aktiv == null) {
            return false;
        }
        aktiv.wesen().remove();
        protokoll.fine("Haustier von " + besitzer + " heim (" + grund + ").");
        return true;
    }

    /**
     * Der Takt des Haustiers (je Sekunde): folgt dem Besitzer ueber die Pfadsuche; weiter
     * als {@code stall.haustier-abstand} -> neben ihm neu gestellt. Erlaubt die Lage es
     * nicht mehr (unsichtbar, Zuschauer, versteckt, keine Rufwelt), geht es still heim und
     * kommt zurueck, sobald sie es wieder erlaubt [C17] - genau einmal, ueber zeichneTier.
     */
    void tierTakt() {
        Tieranschluss a = tieranschluss;
        if (a == null) {
            return;
        }
        pferdTakt(a);
        int abstand = Math.max(1, a.abstand().getAsInt());
        for (Map.Entry<UUID, Aktiv> eintrag : new ArrayList<>(tiere.entrySet())) {
            UUID wer = eintrag.getKey();
            Entity wesen = eintrag.getValue().wesen();
            Player spieler = a.spielerVon().apply(wer);
            if (spieler == null) {
                heimTier(wer, Grund.ABGEMELDET);
                continue;
            }
            if (!wesen.isValid()) {
                // [C20] Entladen, nicht gewollt: es kommt ueber die Rueckkehr wieder.
                warteTier(wer, Grund.ENTLADEN);
                continue;
            }
            if (!tierDarf(spieler)) {
                warteTier(wer, Grund.ABGELEGT);
                continue;
            }
            Location hier = wesen.getLocation();
            Location dort = spieler.getLocation();
            if (hier.getWorld() != dort.getWorld()
                    || hier.distanceSquared(dort) > (double) abstand * abstand) {
                Location neu = freierStand(dort);
                if (neu != null) {
                    wesen.teleport(neu);
                }
            } else if (hier.distanceSquared(dort) > 9.0 && wesen instanceof Mob mob) {
                mob.getPathfinder().moveTo(spieler, 1.25);
            }
        }
        // Die Rueckkehr [C17, C19]: wer wegen der Lage oder ohne freien Stand wartet; die
        // Auswahl liest zeichneTier.
        for (UUID wer : new ArrayList<>(wartend.keySet())) {
            try {
                Player spieler = a.spielerVon().apply(wer);
                if (spieler == null) {
                    wartend.remove(wer);
                } else if (ruht(wer)) {
                    continue;
                } else if (tierDarf(spieler)) {
                    zeichneTier(wer);
                }
            } catch (RuntimeException | LinkageError fehler) {
                // [C20, Pruefer 19] Ein Fehler kostet nur DIESES Tier - die anderen Wartenden
                // kommen trotzdem; die Merke faellt, eine Klage statt einer je Takt.
                wartend.remove(wer);
                protokoll.warning("Haustier von " + wer + " kommt nicht zurueck ("
                        + fehler.getClass().getSimpleName() + ") - es wartet nicht weiter.");
            }
        }
    }

    /**
     * Der Takt der gerufenen Pferde [C17], im selben Lauf wie das Haustier: ohne Reiter
     * {@code stall.leerlauf-minuten} lang (0 = nie), Besitzer fort, in fremder Welt oder
     * weiter als {@code stall.abstand-bloecke} -> heim, nur ueber {@link #heim}. Ein
     * ungueltiges Pferd (Chunk entladen, ohne Ereignis fort, Welt entladen) geht ZUERST heim,
     * vor jeder Frage an die Welt [C18] - die Karte und die Leerlauf-Merke fallen mit.
     */
    private void pferdTakt(Tieranschluss a) {
        Rufanschluss r = ruf;
        Rufwerte w = r == null ? Rufwerte.VORGABE : r.rufwerte().get();
        Instant jetzt = uhr.get();
        double weit = (double) w.abstandBloecke() * w.abstandBloecke();
        for (Map.Entry<UUID, Aktiv> eintrag : new ArrayList<>(aktive.entrySet())) {
            UUID wer = eintrag.getKey();
            Entity pferd = eintrag.getValue().wesen();
            if (!pferd.isValid()) {
                heim(wer, Grund.ENTLADEN);
                continue;
            }
            Player besitzer = a.spielerVon().apply(wer);
            if (besitzer == null) {
                heim(wer, Grund.FERN);
                continue;
            }
            Location hier = pferd.getLocation();
            Location dort = besitzer.getLocation();
            if (hier.getWorld() != dort.getWorld() || hier.distanceSquared(dort) > weit) {
                heim(wer, Grund.FERN);
                continue;
            }
            if (!pferd.getPassengers().isEmpty()) {
                leerSeit.remove(wer);
                continue;
            }
            Instant seit = leerSeit.computeIfAbsent(wer, neu -> jetzt);
            if (w.leerlaufMinuten() > 0
                    && !jetzt.isBefore(seit.plus(Duration.ofMinutes(w.leerlaufMinuten())))) {
                heim(wer, Grund.LEERLAUF);
            }
        }
    }

    // --- Marke ---------------------------------------------------------------------------

    /** Der Wert der Marke. */
    static String marke(UUID besitzer, String generation) {
        return besitzer + ":" + generation;
    }

    /** Der Besitzer aus dem Wert einer Marke - leer bei einem kaputten Wert. */
    static Optional<UUID> besitzerAus(String marke) {
        if (marke == null) {
            return Optional.empty();
        }
        int trenner = marke.indexOf(':');
        if (trenner <= 0) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(marke.substring(0, trenner)));
        } catch (IllegalArgumentException kaputt) {
            return Optional.empty();
        }
    }

    /** Ob dieses Wesen ein Begleiter ist - nur nach der Marke gefragt. */
    static boolean istBegleiter(Entity wesen) {
        return wesen != null && wesen.getPersistentDataContainer().has(MARKE);
    }

    /** Der Wert der Marke eines Wesens, oder {@code null}. */
    static String markeVon(Entity wesen) {
        if (!istBegleiter(wesen)) {
            return null;
        }
        return wesen.getPersistentDataContainer().get(MARKE, PersistentDataType.STRING);
    }

    /** Eine neue Generation - je Ruf eine, nie zweimal dieselbe. */
    String neueGeneration() {
        zaehler++;
        return sitzung + "-" + zaehler;
    }

    /** Ob ein Schaediger ein Spieler oder das Geschoss eines Spielers ist. */
    static boolean vonSpieler(Entity schaediger) {
        return schaediger instanceof Player
                || (schaediger instanceof Projectile geschoss
                        && geschoss.getShooter() instanceof Player);
    }

    // --- Speicher ------------------------------------------------------------------------

    /**
     * Traegt ein gerufenes Wesen ein - NUR aus rufe, nach dem Markieren. Ein altes Wesen
     * desselben Besitzers geht vorher heim (nie zwei).
     */
    void trageEin(UUID besitzer, Entity wesen, String marke) {
        if (besitzer == null || wesen == null || marke == null) {
            throw new IllegalArgumentException("trageEin braucht Besitzer, Wesen und Marke");
        }
        heim(besitzer, Grund.ERSETZT);
        aktive.put(besitzer, new Aktiv(wesen, marke));
    }

    /** Ob dieses Wesen der aktive Begleiter seines Besitzers ist (Marke UND Wesen). */
    boolean istAktiv(Entity wesen) {
        String marke = markeVon(wesen);
        Optional<UUID> besitzer = besitzerAus(marke);
        if (besitzer.isEmpty()) {
            return false;
        }
        Aktiv aktiv = (istTiermarke(marke) ? tiere : aktive).get(besitzer.get());
        return aktiv != null && aktiv.wesen() == wesen && aktiv.marke().equals(marke);
    }

    /** Der aktive Begleiter eines Spielers. */
    Optional<Entity> begleiterVon(UUID besitzer) {
        Aktiv aktiv = aktive.get(besitzer);
        return aktiv == null ? Optional.empty() : Optional.of(aktiv.wesen());
    }

    /** Wie viele Begleiter gerade in der Welt sind. */
    int anzahlAktiv() {
        return aktive.size();
    }

    /** Die verbleibende Abklingzeit - leer, wenn gerufen werden darf. */
    Optional<Duration> wartezeit(UUID besitzer) {
        Instant jetzt = uhr.get();
        // [C11, last-4] Abgelaufene Sperren fallen beim Lesen - die Karte waechst nicht.
        gesperrtBis.values().removeIf(ende -> !jetzt.isBefore(ende));
        Instant bis = gesperrtBis.get(besitzer);
        if (bis == null || !jetzt.isBefore(bis)) {
            return Optional.empty();
        }
        return Optional.of(Duration.between(jetzt, bis));
    }

    /** Setzt die Abklingzeit ab jetzt - nach einem Ruf und nach dem Tod. */
    void sperre(UUID besitzer) {
        long sekunden = Math.max(0, abklingzeitSekunden.getAsLong());
        if (sekunden == 0) {
            gesperrtBis.remove(besitzer);
            return;
        }
        gesperrtBis.put(besitzer, uhr.get().plusSeconds(sekunden));
    }

    /**
     * DER einzige Weg aus der Welt: traegt aus und entfernt das Wesen. Beim Tod beginnt die
     * Abklingzeit; den Stand (verletzt) setzt {@link #beimTod} danach [C9].
     *
     * @return ob ein Begleiter heim ging
     */
    boolean heim(UUID besitzer, Grund grund) {
        if (besitzer == null) {
            return false;
        }
        Aktiv aktiv = aktive.remove(besitzer);
        leerSeit.remove(besitzer);
        if (aktiv == null) {
            return false;
        }
        if (grund == Grund.TOD) {
            sperre(besitzer);
        }
        aktiv.wesen().remove();
        protokoll.fine("Begleiter von " + besitzer + " heim (" + grund + ").");
        return true;
    }

    /** Heim fuer ein markiertes Wesen - das aktive ueber seinen Besitzer, ein fremdes sofort. */
    private void heimFuer(Entity wesen, Grund grund) {
        if (!istBegleiter(wesen)) {
            return;
        }
        if (istAktiv(wesen) && istTier(wesen)) {
            UUID wer = besitzerAus(markeVon(wesen)).orElseThrow();
            if (grund == Grund.ENTLADEN && besitzerDa(wer)) {
                // [C20] Chunk oder Welt entladen: es kommt ueber die Rueckkehr wieder.
                warteTier(wer, grund);
            } else {
                heimTier(wer, grund);
            }
        } else if (istAktiv(wesen)) {
            heim(besitzerAus(markeVon(wesen)).orElseThrow(), grund);
        } else if (grund != Grund.ENTLADEN || wesen.isValid()) {
            // [C21] Nach Entfernen -> Entladen ist das Wesen schon fort: kein zweites remove().
            wesen.remove();
        }
    }

    /** Alle heim - beim Ende des Plugins. */
    void alleHeim(Grund grund) {
        for (UUID besitzer : new ArrayList<>(aktive.keySet())) {
            heim(besitzer, grund);
        }
        for (UUID besitzer : new ArrayList<>(tiere.keySet())) {
            heimTier(besitzer, grund);
        }
    }

    // --- Rufen [C8] ----------------------------------------------------------------------

    /** Was {@link #rufe} antwortet. */
    enum Rufbescheid {
        GERUFEN,
        /** Rufen ist (noch) nicht angeschlossen. */
        AUS,
        FALSCHE_WELT, WASSER, FAHRZEUG, RENNEN, WARTEN, KEIN_PFERD, ZU_WENIG_GELD,
        /** Das Pferd ist verletzt - erst zum Tierarzt; nichts erschienen, nichts gebucht. */
        VERLETZT,
        /** Kein freier Stand neben dem Spieler - nichts erschienen. */
        KEIN_PLATZ,
        /** Das Aufsitzen schlug fehl - das Pferd ging heim, nichts gebucht. */
        AUFSITZEN_GESCHEITERT,
        /** Ob die Buchung ankam, ist offen - vielleicht gebucht; das Pferd bleibt. */
        UNGEWISS,
        /** Im Kampf [C17]: erst nach {@code stall.kampf-sekunden}; nichts gebucht. */
        KAMPF
    }

    /** Die Antwort: Bescheid, Preis und (bei WARTEN und KAMPF) die verbleibende Zeit. */
    record Rufantwort(Rufbescheid bescheid, long preis, Duration warten) {

        static Rufantwort nur(Rufbescheid bescheid) {
            return new Rufantwort(bescheid, 0L, Duration.ZERO);
        }
    }

    /**
     * Die Rufwerte aus {@code stall.rufen} und {@code stall.ruf-welten}. Die Abklingzeit
     * liest die Wache ueber ihren eigenen Zulieferer (Neuladen wirkt sofort).
     */
    record Rufwerte(long preis, long abklingzeitSekunden, List<String> welten,
                    int haustierAbstand, int leerlaufMinuten, int abstandBloecke,
                    int kampfSekunden, int hofAbstand) {

        /** Ab Werk [O44n]: 16 Bloecke um den Stallplatz des eigenen Hofs; 0 = Hof-Stall aus. */
        static final int VORGABE_HOF_ABSTAND = 16;

        /** Ab Werk [C17]: 5 Minuten ohne Reiter, 64 Bloecke Abstand, 15 s nach dem Kampf. */
        static final int VORGABE_LEERLAUF = 5;
        static final int VORGABE_ABSTAND = 64;
        static final int VORGABE_KAMPF = 15;

        /** Der Haustier-Abstand ab Werk [C15] - Bloecke, dann steht es neben dem Spieler. */
        static final int VORGABE_HAUSTIER_ABSTAND = 16;

        /** Die Vorgabe - dieselben Zahlen wie {@code stall:} in der config.yml des Jars. */
        static final Rufwerte VORGABE = new Rufwerte(50L, 120L, List.of("altfurt",
                "grundstuecke", "freistaedte", "kornmark", "vogtei", "stollenberg"));

        /** Die Form vor dem Haustier [C8] - Abstand ab Werk. */
        Rufwerte(long preis, long abklingzeitSekunden, List<String> welten) {
            this(preis, abklingzeitSekunden, welten, VORGABE_HAUSTIER_ABSTAND);
        }

        /** Die Form vor dem Pferd-Takt [C15] - Leerlauf, Abstand und Kampf ab Werk. */
        Rufwerte(long preis, long abklingzeitSekunden, List<String> welten,
                 int haustierAbstand) {
            this(preis, abklingzeitSekunden, welten, haustierAbstand, VORGABE_LEERLAUF,
                    VORGABE_ABSTAND, VORGABE_KAMPF);
        }

        /** Die Form vor dem Hof-Stall [C17] - Hof-Abstand ab Werk. */
        Rufwerte(long preis, long abklingzeitSekunden, List<String> welten,
                 int haustierAbstand, int leerlaufMinuten, int abstandBloecke,
                 int kampfSekunden) {
            this(preis, abklingzeitSekunden, welten, haustierAbstand, leerlaufMinuten,
                    abstandBloecke, kampfSekunden, VORGABE_HOF_ABSTAND);
        }

        Rufwerte {
            if (preis < 0L || abklingzeitSekunden < 0L || welten == null || welten.isEmpty()
                    || haustierAbstand < 1 || leerlaufMinuten < 0 || abstandBloecke < 1
                    || kampfSekunden < 0 || hofAbstand < 0) {
                throw new IllegalArgumentException("Rufwerte: Preis, Abklingzeit, Leerlauf und"
                        + " Kampf ab 0, mindestens eine Welt, Abstaende ab 1");
            }
            welten = List.copyOf(welten);
        }
    }

    /** Die Naht zur Welt: das Pferd an einem freien Stand erscheinen lassen. */
    @FunctionalInterface
    interface Erscheinen {
        /** Das neue, schon ausgestattete Wesen - {@code null}, wenn kein Stand frei ist. */
        Entity erscheine(Player spieler, Consumer<Horse> ausstattung);
    }

    /** Was rufe von aussen braucht - einmal beim Start hereingegeben. */
    record Rufanschluss(Function<UUID, Optional<Pferdestand>> stand,
                        Supplier<Pferdewerte> werte, Supplier<Rufwerte> rufwerte,
                        Function<String, String> weltschluessel, Predicate<UUID> imRennen,
                        Kasse kasse, Zug zug, Erscheinen erscheinen) {

        Rufanschluss {
            if (stand == null || werte == null || rufwerte == null || weltschluessel == null
                    || imRennen == null || kasse == null || zug == null || erscheinen == null) {
                throw new IllegalArgumentException("Dem Rufanschluss fehlt ein Teil");
            }
        }
    }

    private volatile Rufanschluss ruf;

    /**
     * Was beim Tod des Begleiters mit dem Stand geschieht [C9]: verletzt machen (und dem
     * Besitzer sagen). Ohne Anschluss nur heim.
     */
    private volatile Consumer<UUID> verletzung;

    /** Schliesst die Verletzung beim Tod an - einmal beim Start. */
    void gibVerletzung(Consumer<UUID> anschluss) {
        this.verletzung = anschluss;
    }

    /** Der Besitzer eines gestorbenen Begleiters - ein Fehler haelt das Ereignis nie auf. */
    private void verletze(UUID besitzer) {
        Consumer<UUID> v = verletzung;
        if (v == null) {
            return;
        }
        try {
            v.accept(besitzer);
        } catch (RuntimeException fehler) {
            protokoll.warning("Pferd von " + besitzer + " nicht als verletzt vermerkt ("
                    + fehler.getClass().getSimpleName() + "): " + fehler.getMessage());
        }
    }

    /** Schliesst das Rufen an - einmal beim Start. */
    void gibRuf(Rufanschluss anschluss) {
        this.ruf = anschluss;
    }

    /** Wer gerade kaempft [C17] - ohne Merker sperrt kein Kampf. */
    private volatile Kampfmerker kampf;

    /** Schliesst den Kampfmerker an - einmal beim Start (richteBahnCEin). */
    void gibKampf(Kampfmerker merker) {
        this.kampf = merker;
    }

    /**
     * Ob der Spieler am Stall seines eigenen Hofs steht [O44n] - ohne Anschluss nie. Die
     * Regel steht in {@link de.freimarken.kern.Hofstall#amStall}; hier nur die Naht.
     */
    private volatile Predicate<Player> hofstall = wer -> false;

    /** Schliesst den Hof-Stall an - einmal beim Start (richteBahnCEin). */
    void gibHofstall(Predicate<Player> amEigenenStall) {
        if (amEigenenStall != null) {
            this.hofstall = amEigenenStall;
        }
    }

    /** Die Hof-Stall-Frage - ein Fehler heisst "kein Stall" und haelt den Ruf nie auf. */
    private boolean amEigenenStall(Player spieler) {
        try {
            return hofstall.test(spieler);
        } catch (RuntimeException fehler) {
            protokoll.warning("Hof-Stall von " + spieler.getUniqueId() + " nicht gefragt ("
                    + fehler.getClass().getSimpleName() + "): " + fehler.getMessage());
            return false;
        }
    }

    /**
     * Die Rufwelten als SCHLUESSEL - DIE EINE Umrechnung fuer Pferd und Haustier [C17].
     * Die Datei nennt Namen, die Welt traegt Schluessel; ohne Rufanschluss keine Welt.
     */
    private Set<String> rufschluessel() {
        Rufanschluss a = ruf;
        if (a == null) {
            return Set.of();
        }
        Set<String> schluessel = new HashSet<>();
        for (String name : a.rufwerte().get().welten()) {
            schluessel.add(a.weltschluessel().apply(name));
        }
        return schluessel;
    }

    /**
     * Ruft das eigene Pferd herbei. Die Reihenfolge IST die Dupe-Sicherheit [bericht_C7]:
     * erst alle Pruefungen, dann erscheinen (markiert, nie dauerhaft), dann eintragen
     * (Riegel 8 laesst nur das aktive Wesen aufsitzen), dann aufsitzen - und ERST DANN
     * buchen. Was davor scheitert, bucht nichts; was nach dem Erscheinen scheitert, geht
     * ueber {@link #heim}. Die Steuerschuld sperrt nicht (wie Reisekosten).
     */
    Rufantwort rufe(Player spieler) {
        Rufanschluss a = ruf;
        if (a == null || spieler == null) {
            return Rufantwort.nur(Rufbescheid.AUS);
        }
        UUID wer = spieler.getUniqueId();
        Rufwerte w = a.rufwerte().get();
        // Welt, Wasser, Fahrzeug, Rennen, Stand, verletzt - an EINER Stelle, die auch die
        // Mitreise fragt [R53]. Was danach kommt (Kampf, Abklingzeit, Kasse), gilt nur hier.
        Vorpruefung vor = vorpruefe(a, spieler);
        if (vor.absage() != null) {
            return Rufantwort.nur(vor.absage());
        }
        // Im Kampf VOR Abklingzeit und Kasse [C17]: nichts gebucht, die Abklingzeit bleibt.
        Kampfmerker merker = kampf;
        Optional<Duration> imKampf = merker == null ? Optional.empty()
                : merker.rest(wer, uhr.get(), w.kampfSekunden());
        if (imKampf.isPresent()) {
            return new Rufantwort(Rufbescheid.KAMPF, w.preis(), imKampf.get());
        }
        // Am Stall des eigenen Hofs [O44n]: das Pferd steht ja hier - keine Abklingzeit.
        // NUR diese Pruefung faellt; Preis, Reihenfolge, Buchung und sperre bleiben.
        Optional<Duration> warten = wartezeit(wer);
        if (warten.isPresent() && !amEigenenStall(spieler)) {
            return new Rufantwort(Rufbescheid.WARTEN, w.preis(), warten.get());
        }
        long preis = w.preis();
        if (preis > 0L && a.kasse().guthaben(wer) < preis) {
            return new Rufantwort(Rufbescheid.ZU_WENIG_GELD, preis, Duration.ZERO);
        }
        Rufbescheid erschienen = erscheineUndSitzeAuf(a, spieler, vor.stand(), VOLLES_LEBEN);
        if (erschienen != Rufbescheid.GERUFEN) {
            return Rufantwort.nur(erschienen);
        }
        if (preis > 0L) {
            boolean bezahlt;
            try {
                bezahlt = a.zug().fuehreAus(() -> {
                    if (a.kasse().guthaben(wer) < preis) {
                        return false;
                    }
                    if (!a.kasse().abbuchen(wer, preis, Buchungsgrund.PFERD_RUFEN)) {
                        throw new IllegalStateException("Rufen nicht gedeckt trotz Pruefung: "
                                + wer);
                    }
                    return true;
                });
            } catch (Zug.Ungewiss ungewiss) {
                // Vielleicht gebucht - das Pferd bleibt, die Abklingzeit gilt.
                sperre(wer);
                return new Rufantwort(Rufbescheid.UNGEWISS, preis, Duration.ZERO);
            }
            if (!bezahlt) {
                heim(wer, Grund.RUF_GESCHEITERT);
                return new Rufantwort(Rufbescheid.ZU_WENIG_GELD, preis, Duration.ZERO);
            }
        }
        sperre(wer);
        return new Rufantwort(Rufbescheid.GERUFEN, preis, Duration.ZERO);
    }

    /** Was die Riegel vor dem Erscheinen ergeben - eine Absage ODER den Stand [R53]. */
    private record Vorpruefung(Rufbescheid absage, Pferdestand stand) {

        static Vorpruefung nein(Rufbescheid absage) {
            return new Vorpruefung(absage, null);
        }
    }

    /**
     * Die Riegel vor dem Erscheinen - fuer {@link #rufe} UND die Mitreise ({@link #holeHervor}),
     * an EINER Stelle [C8, R53]: Ruf-Welt, Wasser, fremdes Fahrzeug, Rennen, kein Pferd,
     * verletzt. Ein verletztes Pferd kommt also auch nach einer Reise nicht.
     */
    private Vorpruefung vorpruefe(Rufanschluss a, Player spieler) {
        UUID wer = spieler.getUniqueId();
        if (!stallwelt(spieler.getWorld())) {
            return Vorpruefung.nein(Rufbescheid.FALSCHE_WELT);
        }
        if (spieler.isInWater()) {
            return Vorpruefung.nein(Rufbescheid.WASSER);
        }
        // Im Fahrzeug nur auf dem EIGENEN aktiven Begleiter - sonst ist Ersetzen unerreichbar.
        if (spieler.getVehicle() != null && !reitetEigenes(spieler)) {
            return Vorpruefung.nein(Rufbescheid.FAHRZEUG);
        }
        if (a.imRennen().test(wer)) {
            return Vorpruefung.nein(Rufbescheid.RENNEN);
        }
        Optional<Pferdestand> stand = a.stand().apply(wer);
        if (stand.isEmpty()) {
            return Vorpruefung.nein(Rufbescheid.KEIN_PFERD);
        }
        // Verletzt VOR der Abklingzeit [C9]: Nach dem Tod gelten beide - der Spieler soll
        // zuerst vom Tierarzt hoeren, nicht "erschoepft".
        if (stand.get().istVerletzt()) {
            return Vorpruefung.nein(Rufbescheid.VERLETZT);
        }
        return new Vorpruefung(null, stand.get());
    }

    /** Beim Ruf bleibt das Leben, wie {@link #statte} es setzt: voll. */
    private static final double VOLLES_LEBEN = Double.NaN;

    /**
     * Erscheinen, eintragen, aufsitzen - fuer {@link #rufe} und die Mitreise [R53]. Die
     * Reihenfolge ist die aus rufe: markiert erscheinen, VOR dem Aufsitzen eintragen
     * (Riegel 8 sperrt jedes nicht aktive Wesen), scheitert das Aufsitzen, geht es heim.
     *
     * @param leben das Leben nach dem Erscheinen - nur, wenn es kleiner ist als das volle
     *              (nach einer Reise, sonst heilte jedes Tor); {@link #VOLLES_LEBEN} beim Ruf
     */
    private Rufbescheid erscheineUndSitzeAuf(Rufanschluss a, Player spieler, Pferdestand st,
                                             double leben) {
        UUID wer = spieler.getUniqueId();
        String marke = marke(wer, neueGeneration());
        Pferdewerte.Wirkung wirkung = a.werte().get().werteFuer(st);
        Pferdekosmetik.Stand schmuck = schmuckVon(wer);
        Entity pferd = a.erscheinen().erscheine(spieler, neu -> {
            statte(neu, spieler, st, wirkung, marke);
            Pferdekosmetik.trageAuf(neu, schmuck);
            lebenNachReise(neu, leben, wirkung.leben());
        });
        if (pferd == null) {
            return Rufbescheid.KEIN_PLATZ;
        }
        // VOR dem Aufsitzen eintragen: Riegel 8 sperrt jedes nicht aktive Wesen.
        trageEin(wer, pferd, marke);
        if (!pferd.addPassenger(spieler)) {
            heim(wer, Grund.RUF_GESCHEITERT);
            return Rufbescheid.AUFSITZEN_GESCHEITERT;
        }
        return Rufbescheid.GERUFEN;
    }

    /**
     * Das Leben nach einer Reise [R53]: das von vorher, wenn es kleiner ist als das volle -
     * sonst bleibt, was {@link #statte} gesetzt hat. Ein Pferd mit drei Herzen kommt mit drei
     * Herzen an; ohne Wert (NaN beim Ruf, 0, mehr als voll) nichts.
     */
    static void lebenNachReise(Horse neu, double leben, double voll) {
        if (leben > 0.0 && leben < voll) {
            neu.setHealth(leben);
        }
    }

    // --- Die Mitreise [18.12.2026, R53] - die Naht fuer Reise ---------------------------

    /** Sitzt er auf seinem EIGENEN, gerufenen Pferd? Dieselbe Frage wie im Ruf (Fahrzeug). */
    @Override
    public boolean reitetEigenes(Player spieler) {
        Entity fahrzeug = spieler == null ? null : spieler.getVehicle();
        return fahrzeug != null && istAktiv(fahrzeug)
                && begleiterVon(spieler.getUniqueId()).map(e -> e == fahrzeug).orElse(false);
    }

    /** Darf in dieser Welt gerufen werden ({@code stall.rufen.welten})? */
    @Override
    public boolean stallwelt(World welt) {
        String hier = welt == null ? null : welt.getKey().asString();
        return hier != null && rufschluessel().contains(hier);
    }

    /** Ist er gerade im Rennen? Ohne Rufanschluss nie. */
    @Override
    public boolean imRennen(Player spieler) {
        Rufanschluss a = ruf;
        return a != null && spieler != null && a.imRennen().test(spieler.getUniqueId());
    }

    /**
     * Vor dem Sprung: absteigen und einstallen [R53]. Das Absteigen ist dasselbe wie von
     * Hand - Riegel 16 ({@link #beimAbsteigen}) stallt ein. Kam das Ereignis nicht an
     * (abgesagt, Probe), stallt {@link #heim} es hier ein; ein zweites heim ist leer. Der
     * Stand im Stall bleibt, wie er ist - heim schreibt keinen.
     *
     * @return das Leben des Pferdes, damit es am Ziel nicht geheilt wiederkommt; NaN ohne Pferd
     */
    @Override
    public double stalleEin(Player spieler) {
        UUID wer = spieler.getUniqueId();
        double leben = begleiterVon(wer).filter(LivingEntity.class::isInstance)
                .map(e -> ((LivingEntity) e).getHealth()).orElse(Double.NaN);
        spieler.leaveVehicle();
        heim(wer, Grund.REISE);
        return leben;
    }

    /** Nach dem Sprung: Kam das Pferd wieder? Siehe {@link #begleite}. */
    @Override
    public boolean holeHervor(Player spieler, double leben) {
        return begleite(spieler, leben) == Rufbescheid.GERUFEN;
    }

    /**
     * Das Pferd kommt nach der Reise wieder [R53] - neben ihm, und er sitzt auf. Dieselben
     * Riegel wie {@link #rufe} bis zum Stand ({@link #vorpruefe}: Ruf-Welt, Wasser, Fahrzeug,
     * Rennen, kein Pferd, verletzt) und dasselbe Erscheinen; KEIN Preis, keine Abklingzeit
     * und keine Kampfsperre: Es ist kein neuer Ruf - das Pferd war schon draussen, und es
     * kommt mit dem Leben von vorher. Was hier absagt, laesst es im Stall.
     */
    Rufbescheid begleite(Player spieler, double leben) {
        Rufanschluss a = ruf;
        if (a == null || spieler == null) {
            return Rufbescheid.AUS;
        }
        Vorpruefung vor = vorpruefe(a, spieler);
        if (vor.absage() != null) {
            protokoll.fine("Pferd von " + spieler.getUniqueId() + " bleibt nach der Reise im"
                    + " Stall (" + vor.absage() + ").");
            return vor.absage();
        }
        return erscheineUndSitzeAuf(a, spieler, vor.stand(), leben);
    }

    /**
     * Die Ausstattung im Erscheinen - bevor das Wesen in der Welt ist: nie dauerhaft,
     * markiert, zahm (traegt Riegel 18), Werte aus dem Stand, Sattel und Ruestung, Name.
     * NICHT unverwundbar: Der Tod ist ein Weg heim (Riegel 5).
     */
    static void statte(Horse neu, Player besitzer, Pferdestand stand,
                       Pferdewerte.Wirkung wirkung, String marke) {
        neu.setPersistent(false);
        neu.getPersistentDataContainer().set(MARKE, PersistentDataType.STRING, marke);
        neu.setAdult();
        neu.setAgeLock(true);
        neu.setBreed(false);
        neu.setTamed(true);
        neu.setOwner(besitzer);
        setze(neu, Attribute.MOVEMENT_SPEED, wirkung.tempo());
        setze(neu, Attribute.JUMP_STRENGTH, wirkung.sprung());
        setze(neu, Attribute.MAX_HEALTH, wirkung.leben());
        neu.setHealth(wirkung.leben());
        neu.getInventory().setSaddle(ItemStack.of(Material.SADDLE));
        Material ruestung = stand.ruestung() == null ? null
                : Material.matchMaterial(stand.ruestung());
        if (ruestung != null && ruestung.isItem()) {
            neu.getInventory().setArmor(ItemStack.of(ruestung));
        }
        if (neu.getEquipment() != null) {
            neu.getEquipment().setDropChance(EquipmentSlot.BODY, 0f);
        }
        if (stand.name() != null && !stand.name().isBlank()) {
            neu.customName(Component.text(stand.name()));
            neu.setCustomNameVisible(true);
        }
        kleide(neu, stand.fell(), stand.abzeichen());
    }

    /**
     * Fell und Abzeichen nach dem config-Wort - fuer den Begleiter und fuer das Rennpferd
     * [C10]. Ein unbekanntes oder fehlendes Wort laesst das Pferd, wie es ist.
     */
    static void kleide(Horse neu, String fell, String abzeichen) {
        Horse.Color farbe = nachWort(Horse.Color.values(), fell);
        if (farbe != null) {
            neu.setColor(farbe);
        }
        Horse.Style stil = nachWort(Horse.Style.values(), abzeichen);
        if (stil != null) {
            neu.setStyle(stil);
        }
    }

    /** Ein Wert nach dem config-Wort ({@code dark_brown}, {@code white_field}). */
    private static <E extends Enum<E>> E nachWort(E[] werte, String wort) {
        if (wort == null) {
            return null;
        }
        String gesucht = wort.replace("_", "").toUpperCase(java.util.Locale.ROOT);
        for (E wert : werte) {
            if (wert.name().replace("_", "").equals(gesucht)) {
                return wert;
            }
        }
        return null;
    }

    private static void setze(Horse wesen, Attribute was, double wert) {
        AttributeInstance eigenschaft = wesen.getAttribute(was);
        if (eigenschaft != null) {
            eigenschaft.setBaseValue(wert);
        }
    }

    /**
     * Das echte Erscheinen: am naechsten freien Stand neben dem Spieler (sein eigener Block
     * zuerst, dann die acht Nachbarn) - frei heisst zwei Bloecke Luft ueber festem Boden.
     * Sitzt er schon auf seinem Begleiter, zaehlt dessen Stand.
     */
    static Entity erscheineNeben(Player spieler, Consumer<Horse> ausstattung) {
        Entity fahrzeug = spieler.getVehicle();
        Location bei = fahrzeug != null ? fahrzeug.getLocation() : spieler.getLocation();
        Location ort = freierStand(bei);
        if (ort == null || ort.getWorld() == null) {
            return null;
        }
        return ort.getWorld().spawn(ort, Horse.class, ausstattung::accept);
    }

    static Location freierStand(Location bei) {
        Block fuss = bei.getBlock();
        int[][] nachbarn = {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1},
            {-1, 1}, {-1, -1}};
        for (int[] n : nachbarn) {
            Block b = fuss.getRelative(n[0], 0, n[1]);
            Block kopf = b.getRelative(0, 1, 0);
            if (b.isPassable() && !b.isLiquid() && kopf.isPassable() && !kopf.isLiquid()
                    && b.getRelative(0, -1, 0).getType().isSolid()) {
                Location ort = b.getLocation().add(0.5, 0.0, 0.5);
                ort.setYaw(bei.getYaw());
                return ort;
            }
        }
        return null;
    }

    // --- Die Riegel ----------------------------------------------------------------------

    /** Riegel 1 und 10: kein Klick - kein Ausruesten, kein Fuettern, kein Namensschild. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void beimWesen(PlayerInteractEntityEvent ereignis) {
        if (istBegleiter(ereignis.getRightClicked())) {
            ereignis.setCancelled(true);
        }
    }

    /** Riegel 10: kein Name ueber das Namensschild (auch wenn der Klick durchkaeme). */
    @EventHandler(priority = EventPriority.LOWEST)
    public void beimBenennen(io.papermc.paper.event.player.PlayerNameEntityEvent ereignis) {
        if (istBegleiter(ereignis.getEntity())) {
            ereignis.setCancelled(true);
        }
    }

    /** Riegel 2: kein Inventar - auch nicht aus dem Sattel (Taste E). */
    @EventHandler(priority = EventPriority.LOWEST)
    public void beimOeffnen(InventoryOpenEvent ereignis) {
        if (gehoertBegleiter(ereignis.getInventory())) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void beimKlick(InventoryClickEvent ereignis) {
        if (gehoertBegleiter(ereignis.getInventory())) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void beimZiehen(InventoryDragEvent ereignis) {
        if (gehoertBegleiter(ereignis.getInventory())) {
            ereignis.setCancelled(true);
        }
    }

    private static boolean gehoertBegleiter(Inventory inventar) {
        return inventar != null && inventar.getHolder(false) instanceof Entity wesen
                && istBegleiter(wesen);
    }

    /** Riegel 3: keine Schere. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void beimScheren(PlayerShearEntityEvent ereignis) {
        if (istBegleiter(ereignis.getEntity())) {
            ereignis.setCancelled(true);
        }
    }

    /**
     * Riegel 3b [C11, last-3]: keine Spender-Schere. Ob ein Spender ein Pferd ueberhaupt
     * schert, ist ungemessen (Probeserver) - der Riegel steht trotzdem, wie bei der Hand.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void beimSpenderScheren(org.bukkit.event.block.BlockShearEntityEvent ereignis) {
        if (istBegleiter(ereignis.getEntity())) {
            ereignis.setCancelled(true);
        }
    }

    /** Riegel 4: keine Liebe ... */
    @EventHandler(priority = EventPriority.LOWEST)
    public void beimVerlieben(EntityEnterLoveModeEvent ereignis) {
        if (istBegleiter(ereignis.getEntity())) {
            ereignis.setCancelled(true);
        }
    }

    /** ... und kein Nachwuchs - ein Fohlen erbte die Stufen. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void beimNachwuchs(EntityBreedEvent ereignis) {
        if (istBegleiter(ereignis.getMother()) || istBegleiter(ereignis.getFather())) {
            ereignis.setCancelled(true);
        }
    }

    /**
     * Riegel 4b [09.12.2026, C16, Pruefer 15]: keine Verwandlung - der Blitz machte aus dem
     * Ferkel einen Zombifizierten Piglin ohne Marke. Zwei Ereignisse, weil Paper sie mit
     * GETRENNTEN Listen sendet: der Blitz (EntityZapEvent - auch das Ferkel, dessen eigene
     * Unterklasse keine eigene Liste hat) und jede andere Verwandlung (EntityTransformEvent).
     * Ob beim Blitz beide kommen, misst der Probeserver.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void beimVerwandeln(org.bukkit.event.entity.EntityTransformEvent ereignis) {
        if (istBegleiter(ereignis.getEntity())) {
            ereignis.setCancelled(true);
        }
    }

    /** ... und der Blitz selbst (Ferkel, Dorfbewohner) - eigene Liste, siehe oben. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void beimBlitz(com.destroystokyo.paper.event.entity.EntityZapEvent ereignis) {
        if (istBegleiter(ereignis.getEntity())) {
            ereignis.setCancelled(true);
        }
    }

    /** Riegel 5: Tod - keine Beute, keine Erfahrung, heim mit Abklingzeit, verletzt [C9]. */
    @EventHandler(priority = EventPriority.HIGH)
    public void beimTod(EntityDeathEvent ereignis) {
        if (ereignis instanceof PlayerDeathEvent tod) {
            // Riegel 15: Der Besitzer stirbt.
            heim(tod.getEntity().getUniqueId(), Grund.BESITZER_TOD);
            heimTier(tod.getEntity().getUniqueId(), Grund.BESITZER_TOD);
            wartend.remove(tod.getEntity().getUniqueId());
            entferntUm.remove(tod.getEntity().getUniqueId());
            return;
        }
        if (!istBegleiter(ereignis.getEntity())) {
            return;
        }
        ereignis.getDrops().clear();
        ereignis.setDroppedExp(0);
        // Das Haustier [C15]: nur heim - kein Stand, nichts verletzt, keine Abklingzeit.
        if (istTier(ereignis.getEntity())) {
            heimFuer(ereignis.getEntity(), Grund.TOD);
            return;
        }
        // Die Abklingzeit gilt unabhaengig davon, ob der Reiter vorher abstieg (dann ist
        // das Wesen schon ausgetragen) - die Reihenfolge der Ereignisse ist nicht gemessen.
        Optional<UUID> besitzer = besitzerAus(markeVon(ereignis.getEntity()));
        besitzer.ifPresent(this::sperre);
        heimFuer(ereignis.getEntity(), Grund.TOD);
        // Der Stand im Stall: verletzt, bis der Tierarzt behandelt [C9].
        besitzer.ifPresent(this::verletze);
    }

    /** Riegel 6: kein Schaden durch einen Spieler oder sein Geschoss. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void beimSchaden(EntityDamageByEntityEvent ereignis) {
        if (istBegleiter(ereignis.getEntity()) && vonSpieler(ereignis.getDamager())) {
            ereignis.setCancelled(true);
        }
    }

    /** Riegel 7: kein Stoss ... */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void beimStoss(io.papermc.paper.event.entity.EntityKnockbackEvent ereignis) {
        if (istBegleiter(ereignis.getEntity())) {
            ereignis.setCancelled(true);
        }
    }

    /** ... und kein Trank: Tempo oder Sprung aus der Flasche hoebe die Stufen aus. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void beimTrank(org.bukkit.event.entity.EntityPotionEffectEvent ereignis) {
        if (istBegleiter(ereignis.getEntity())
                && (ereignis.getAction() == org.bukkit.event.entity.EntityPotionEffectEvent
                        .Action.ADDED || ereignis.getAction() == org.bukkit.event.entity
                        .EntityPotionEffectEvent.Action.CHANGED)) {
            ereignis.setCancelled(true);
        }
    }

    /** Riegel 8: nur der Besitzer sitzt auf - und nur auf seinem aktiven Begleiter. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void beimAufsitzen(EntityMountEvent ereignis) {
        Entity pferd = ereignis.getMount();
        if (!istBegleiter(pferd)) {
            return;
        }
        // Auf ein Haustier sitzt niemand auf [C15].
        if (istTier(pferd)) {
            ereignis.setCancelled(true);
            return;
        }
        boolean besitzer = ereignis.getEntity() instanceof Player wer
                && besitzerAus(markeVon(pferd)).map(wer.getUniqueId()::equals).orElse(false);
        if (!besitzer || !istAktiv(pferd)) {
            ereignis.setCancelled(true);
        }
    }

    /** Riegel 9: keine Leine. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void beimAnleinen(PlayerLeashEntityEvent ereignis) {
        if (istBegleiter(ereignis.getEntity())) {
            ereignis.setCancelled(true);
        }
    }

    /** Riegel 11: in kein Boot und keine Lore. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void beimFahrzeug(VehicleEnterEvent ereignis) {
        if (istBegleiter(ereignis.getEntered())) {
            ereignis.setCancelled(true);
        }
    }

    /** Riegel 12: durch kein Portal - es geht heim. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void beimPortal(EntityPortalEvent ereignis) {
        if (istBegleiter(ereignis.getEntity())) {
            ereignis.setCancelled(true);
            heimFuer(ereignis.getEntity(), Grund.PORTAL);
        }
    }

    /**
     * Riegel 13: Die Wesen eines Chunks werden entladen - heim. Paper entlaedt die Wesen
     * getrennt vom Chunk; dieses Ereignis traegt die Liste selbst (Gegenstueck zum Laden).
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimEntladen(EntitiesUnloadEvent ereignis) {
        for (Entity wesen : ereignis.getEntities()) {
            heimFuer(wesen, Grund.ENTLADEN);
        }
    }

    /** Riegel 13: Welt entladen - heim. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimWeltEntladen(WorldUnloadEvent ereignis) {
        World welt = ereignis.getWorld();
        for (Entity wesen : welt.getEntities()) {
            heimFuer(wesen, Grund.ENTLADEN);
        }
    }

    /** Riegel 13: Was auf anderem Weg aus der Welt geht, wird ausgetragen. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimEntfernen(com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent
                                      ereignis) {
        austragen(ereignis.getEntity(), false);
    }

    /**
     * Riegel 13 [C23]: Ein Entfernen, das der Server selbst als Entladen ausweist
     * ({@link EntityRemoveEvent.Cause#UNLOAD}), traegt aus wie {@link #beimEntfernen}, zaehlt
     * aber NICHT in die Drossel ({@link #rueckkehrFrei}) - es geht den Weg ENTLADEN. Alle
     * anderen Ursachen bleiben beim Fangnetz {@link #beimEntfernen}. Wirkt nur, wenn dieses
     * Ereignis VOR dem Austragen aus der Welt kommt; kommt es danach, ist der Eintrag schon
     * fort und alles bleibt wie vorher.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimEntfernenMitGrund(EntityRemoveEvent ereignis) {
        if (ereignis.getCause() == EntityRemoveEvent.Cause.UNLOAD) {
            austragen(ereignis.getEntity(), true);
        }
    }

    /** Traegt ein aktives Wesen aus; ein Tier wartet, beim Entladen ohne Zaehlen [C23]. */
    private void austragen(Entity wesen, boolean entladen) {
        // Der Riegel "noch in der Karte": ein gewolltes heim nimmt den Eintrag VOR remove().
        if (istAktiv(wesen)) {
            boolean tier = istTier(wesen);
            Map<UUID, Aktiv> karte = tier ? tiere : aktive;
            besitzerAus(markeVon(wesen)).ifPresent(wer -> {
                karte.remove(wer);
                if (tier && besitzerDa(wer) && (entladen || rueckkehrFrei(wer))) {
                    // [C20] Derselbe Weg zurueck - der Eintrag ist schon fort, also kein
                    // zweites remove() mitten im Entfernen.
                    warteTier(wer, Grund.ENTLADEN);
                }
            });
        }
    }

    /** Ob das Tier im engen Gang diesen Takt noch ruht [C21] - zaehlt die Ruhe herunter. */
    private boolean ruht(UUID wer) {
        Integer ruhe = engRuhe.remove(wer);
        if (ruhe == null || ruhe <= 0) {
            return false;
        }
        if (ruhe > 1) {
            engRuhe.put(wer, ruhe - 1);
        }
        return true;
    }

    /**
     * Ob das von aussen entfernte Tier noch einmal zurueckkehrt [C21]: zaehlt dieses
     * Entfernen und sagt nein ab der {@link #RUECKKEHR_HOECHSTENS}+1-ten im Fenster - dann
     * keine Merke, eine Warnzeile, und das Tier kommt erst ueber das naechste Ereignis
     * (Beitritt, Ruf, Weltwechsel, Wiederbeleben). Festgelegt [C22]: auch jedes gesperrte
     * Entfernen zaehlt ins Fenster, es verlaengert sich also, solange von aussen weiter
     * entfernt wird.
     */
    private boolean rueckkehrFrei(UUID wer) {
        Instant jetzt = uhr.get();
        java.util.ArrayDeque<Instant> zeiten =
                entferntUm.computeIfAbsent(wer, k -> new java.util.ArrayDeque<>());
        while (!zeiten.isEmpty()
                && !zeiten.peekFirst().plusMillis(RUECKKEHR_FENSTER_MS).isAfter(jetzt)) {
            zeiten.pollFirst();
        }
        zeiten.addLast(jetzt);
        if (zeiten.size() <= RUECKKEHR_HOECHSTENS) {
            return true;
        }
        protokoll.warning("Haustier von " + wer + " zum " + zeiten.size() + ". Mal in "
                + RUECKKEHR_FENSTER_MS / 1_000L + " s entfernt (entfernt von aussen?) - es"
                + " kommt erst beim naechsten Ruf, Beitritt, Weltwechsel oder Wiederbeleben.");
        return false;
    }

    /** Riegel 14: Ein geladenes markiertes Wesen, das nicht aktiv ist, wird entfernt. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimLaden(EntitiesLoadEvent ereignis) {
        for (Entity wesen : ereignis.getEntities()) {
            if (istBegleiter(wesen) && !istAktiv(wesen)) {
                heimFuer(wesen, Grund.FREMD);
            }
        }
    }

    /** Riegel 15: Der Besitzer geht ... */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimAbmelden(PlayerQuitEvent ereignis) {
        UUID wer = ereignis.getPlayer().getUniqueId();
        heim(wer, Grund.ABGEMELDET);
        heimTier(wer, Grund.ABGEMELDET);
        wartend.remove(wer);
        entferntUm.remove(wer);
        engRuhe.remove(wer);
        // [C11, last-4] Nur eine ABGELAUFENE Sperre faellt beim Gehen - eine laufende
        // bleibt, sonst hebt ein Neuanmelden die Abklingzeit nach dem Tod auf.
        Instant bis = gesperrtBis.get(wer);
        if (bis != null && !uhr.get().isBefore(bis)) {
            gesperrtBis.remove(wer, bis);
        }
    }

    /** Wie viele Sperren gerade gemerkt sind - fuer die Probe [C11]. */
    int gemerkteSperren() {
        return gesperrtBis.size();
    }

    /** ... oder wechselt die Welt. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimWeltwechsel(PlayerChangedWorldEvent ereignis) {
        UUID wer = ereignis.getPlayer().getUniqueId();
        heim(wer, Grund.WELTWECHSEL);
        // Das Haustier [C15]: weg, und in der neuen Welt neu (einen Takt spaeter).
        heimTier(wer, Grund.WELTWECHSEL);
        wartend.remove(wer);
        entferntUm.remove(wer);
        spaeterTier(wer);
    }

    /** Nach dem Wiederbeleben kommt das Haustier wieder [C15] - einen Takt spaeter. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimWiederbeleben(PlayerRespawnEvent ereignis) {
        spaeterTier(ereignis.getPlayer().getUniqueId());
    }

    private void spaeterTier(UUID wer) {
        Tieranschluss a = tieranschluss;
        if (a != null) {
            a.spaeter().accept(() -> zeichneTier(wer));
        }
    }

    /** Riegel 19 [C15]: Ein Begleiter laesst nichts fallen (Huhn-Ei, Fuchs-Beute). */
    @EventHandler(priority = EventPriority.LOWEST)
    public void beimFallenlassen(EntityDropItemEvent ereignis) {
        if (istBegleiter(ereignis.getEntity())) {
            ereignis.setCancelled(true);
        }
    }

    /** Riegel 16: Absteigen des Besitzers - heim. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimAbsteigen(EntityDismountEvent ereignis) {
        Entity pferd = ereignis.getDismounted();
        if (!istAktiv(pferd) || !(ereignis.getEntity() instanceof Player wer)) {
            return;
        }
        if (besitzerAus(markeVon(pferd)).map(wer.getUniqueId()::equals).orElse(false)) {
            heim(wer.getUniqueId(), Grund.ABGESTIEGEN);
        }
    }

    /** Die Liste der Wesen fuer eine Probe - unveraenderlich. */
    List<Entity> aktiveWesen() {
        List<Entity> wesen = new ArrayList<>();
        aktive.values().forEach(a -> wesen.add(a.wesen()));
        return List.copyOf(wesen);
    }
}
