package de.freimarken.paper;

import de.freimarken.kern.Regattabuch;
import de.freimarken.kern.Rennablage;
import de.freimarken.kern.Rennbuch;
import de.freimarken.kern.Rennlauf;
import de.freimarken.kern.Rennplan;
import de.freimarken.kern.Rennstrecke;
import de.freimarken.kern.Rennwerte;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.boat.OakBoat;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.vehicle.VehicleDamageEvent;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.bukkit.event.vehicle.VehicleEnterEvent;
import org.bukkit.event.vehicle.VehicleMoveEvent;
import org.bukkit.inventory.EquipmentSlot;

/**
 * Die Rennleitung - wer gerade faehrt, wo seine Zeit steht und wo sein Boot liegt
 * [05.12.2026]. Zeitfahren und geplantes Bootsrennen gehen durch dieselben Haende.
 *
 * <p><b>EIN Weg zum Abbruch</b> ({@link #brecheAb(Fahrt, Abbruch)}), und alle Tueren fuehren
 * dorthin: {@code /rennen abbrechen}, Aussteigen aus dem Boot, Abmelden, Tod, Weltwechsel,
 * jeder Teleport, den die Leitung nicht selbst ausgeloest hat (Heimatpunkt, Enderperle,
 * {@code /tpa}), Fliegen und Gleiten beim Lauf und das Zeitlimit. Gezahlt wird Geld fuer
 * ein Ziel - also darf keine Abkuerzung durch die Luft dorthin fuehren.
 *
 * <p><b>Erst austragen, dann das Boot entfernen.</b> Das Entfernen loest ein Absteigen aus,
 * und das ist eine der Tueren zum Abbruch; steht die Fahrt dann noch da, kaeme sie ein
 * zweites Mal an. Dieselbe Reihenfolge im Ziel.
 *
 * <p><b>Der Zeitgeber laeuft nur, solange es etwas zu tun gibt</b> - eine Fahrt oder ein
 * geplantes Rennen, dessen Anmeldung offen ist. Er zeigt Zeit und Tore im Handbalken, zaehlt
 * vor dem Start herunter und bricht ab, was zu lange dauert. Die Minutenarbeit (Wochenwechsel,
 * Anmeldung oeffnen, Kalender) faehrt im Spielzeittakt mit ({@link Renntakt}).
 *
 * <p>Die Entscheidungen liegen im Kern ({@link Rennlauf}, {@link Rennbuch},
 * {@link Regattabuch}); hier steht nur, was Bukkit braucht.
 */
final class Rennleitung implements Listener {

    /** So oft schlaegt der Zeitgeber - alle zwei Ticks, eine zehntel Sekunde. */
    static final long TAKT_TICKS = 2L;

    /** So lange steht ein Hinweis im Handbalken, bevor wieder die Zeit kommt. */
    static final long HINWEIS_MS = 1_500L;

    /** So lange vor dem Startsignal nimmt die Strecke kein Zeitfahren mehr an. */
    static final long SPERRE_VOR_REGATTA_MS = 120_000L;

    /** So weit darf ein Boot im Countdown von seinem Liegeplatz treiben. */
    static final double FEHLSTART_ABSTAND = 1.5;

    /** So lange schweigt der Hinweis am Startbereich, nachdem ihn jemand gelesen hat. */
    static final long HINWEIS_PAUSE_MS = 60_000L;

    /** Woher der Zeitgeber kommt - dieselbe Naht wie bei der Verdienstwache. */
    interface Taktquelle {

        /** @return was diesen Zeitgeber wieder abmeldet - nie {@code null} */
        Runnable stelle(Runnable schlag, long abstandTicks);
    }

    /** Die Boote - eine Naht, denn ohne Server laesst sich kein Wesen setzen. */
    interface Werft {

        /** Setzt ein Boot auf den Liegeplatz und den Fahrer hinein - {@code null}, wenn es nicht geht. */
        Boat setze(World welt, Rennstrecke.Punkt platz, Player fahrer);

        /** Ob dort schon ein fremdes Boot liegt. */
        boolean belegt(World welt, Rennstrecke.Punkt platz);

        /**
         * Setzt ein geliehenes Pferd (markiert, gezaehmt, gesattelt, feste Werte, nie
         * dauerhaft) auf den Platz und den Reiter darauf - {@code null}, wenn es nicht geht.
         */
        default Entity pferd(World welt, Rennstrecke.Punkt platz, Player reiter,
                             Rennwerte.Pferd werte) {
            return null;
        }

        /**
         * Wie oben, mit Fell und Abzeichen des eigenen Pferdes [C10] - {@code null} laesst
         * das Leihpferd, wie es ist. Ab Werk ohne beides.
         */
        default Entity pferd(World welt, Rennstrecke.Punkt platz, Player reiter,
                             Rennwerte.Pferd werte, String fell, String abzeichen) {
            return pferd(welt, platz, reiter, werte);
        }

        /**
         * Setzt den Fahrer trocken an Land - an den Ausstieg der Strecke, sonst am
         * Startbereich auf den ersten festen Block ueber dem Wasser, nahe der Mitte. Einen
         * Takt spaeter: Mitten im Absteigen nimmt der Server keinen Teleport an.
         *
         * @param nochFrei beim AUSFUEHREN gefragt: Hat der Fahrer bis dahin eine neue Fahrt
         *                 (etwa im Boot des geplanten Rennens), bleibt er, wo er ist - sonst
         *                 risse der Teleport ihn aus dieser heraus
         */
        void anLand(Player fahrer, World welt, Rennstrecke strecke,
                    java.util.function.BooleanSupplier nochFrei);

        /**
         * Wo man am Start einer Strecke sicher steht - fuer {@code /rennen nochmal} und
         * {@code /rennen zurueck} [06.12.2026]. Dieselbe Suche wie beim Anlandsetzen.
         */
        default Location startplatz(World welt, Rennstrecke strecke) {
            return Werft.amStart(welt, strecke.start());
        }

        /** Die echte Werft. */
        static Werft ueberBukkit(org.bukkit.plugin.Plugin plugin) {
            return new Werft() {
                @Override
                public void anLand(Player fahrer, World welt, Rennstrecke strecke,
                                   java.util.function.BooleanSupplier nochFrei) {
                    Location ziel = strecke.ausstieg().map(punkt -> ort(welt, punkt))
                            .orElseGet(() -> amStart(welt, strecke.start()));
                    plugin.getServer().getScheduler().runTask(plugin, () -> {
                        if (fahrer.isOnline() && nochFrei.getAsBoolean()) {
                            fahrer.teleport(ziel);
                        }
                    });
                }

                @Override
                public Boat setze(World welt, Rennstrecke.Punkt platz, Player fahrer) {
                    Location ort = ort(welt, platz);
                    // NICHT dauerhaft: Ein Boot, das ein Absturz des Servers stehen liesse,
                    // laege fuer immer am Anleger und belegte einen Liegeplatz.
                    OakBoat boot = welt.spawn(ort, OakBoat.class,
                            neu -> neu.setPersistent(false));
                    fahrer.teleport(ort);
                    if (!boot.addPassenger(fahrer)) {
                        boot.remove();
                        return null;
                    }
                    return boot;
                }

                @Override
                public boolean belegt(World welt, Rennstrecke.Punkt platz) {
                    return !welt.getNearbyEntities(ort(welt, platz), 0.9, 1.0, 0.9,
                            wesen -> wesen instanceof Boat
                                    || wesen instanceof org.bukkit.entity.AbstractHorse)
                            .isEmpty();
                }

                @Override
                public Entity pferd(World welt, Rennstrecke.Punkt platz, Player reiter,
                                    Rennwerte.Pferd werte) {
                    return pferd(welt, platz, reiter, werte, null, null);
                }

                @Override
                public Entity pferd(World welt, Rennstrecke.Punkt platz, Player reiter,
                                    Rennwerte.Pferd werte, String fell, String abzeichen) {
                    Location ort = ort(welt, platz);
                    org.bukkit.entity.Horse pferd = welt.spawn(ort, org.bukkit.entity.Horse.class,
                            neu -> {
                                // NIE dauerhaft und markiert: Was ein Absturz liegen liesse,
                                // raeumen die Leihgaben beim Laden ab.
                                neu.setPersistent(false);
                                Leihgaben.markiere(neu);
                                neu.setAdult();
                                neu.setAgeLock(true);
                                neu.setBreed(false);
                                neu.setTamed(true);
                                neu.setOwner(reiter);
                                neu.setInvulnerable(true);
                                neu.getInventory().setSaddle(
                                        org.bukkit.inventory.ItemStack.of(
                                                org.bukkit.Material.SADDLE));
                                setze(neu, org.bukkit.attribute.Attribute.MOVEMENT_SPEED,
                                        werte.tempo());
                                setze(neu, org.bukkit.attribute.Attribute.JUMP_STRENGTH,
                                        werte.sprung());
                                setze(neu, org.bukkit.attribute.Attribute.MAX_HEALTH,
                                        werte.leben());
                                neu.setHealth(werte.leben());
                                Begleiterwache.kleide(neu, fell, abzeichen);
                            });
                    reiter.teleport(ort);
                    if (!pferd.addPassenger(reiter)) {
                        pferd.remove();
                        return null;
                    }
                    return pferd;
                }

                private void setze(org.bukkit.entity.LivingEntity wesen,
                                   org.bukkit.attribute.Attribute was, double wert) {
                    org.bukkit.attribute.AttributeInstance eigenschaft = wesen.getAttribute(was);
                    if (eigenschaft != null) {
                        eigenschaft.setBaseValue(wert);
                    }
                }

            };
        }

        /**
         * Der erste feste Block ueber dem Wasser im Startbereich - von der Mitte nach aussen
         * gesucht, je Saeule von unten nach oben, mit zwei freien Bloecken darueber. Findet
         * sich keiner, die hoechste Stelle der Mitte.
         */
        private static Location amStart(World welt, de.freimarken.kern.Quader start) {
            int mx = start.mitteX();
            int mz = start.mitteZ();
            int weite = Math.max(start.bisX() - start.vonX(), start.bisZ() - start.vonZ());
            for (int ring = 0; ring <= weite; ring++) {
                for (int x = mx - ring; x <= mx + ring; x++) {
                    for (int z = mz - ring; z <= mz + ring; z++) {
                        if (Math.max(Math.abs(x - mx), Math.abs(z - mz)) != ring
                                || x < start.vonX() || x > start.bisX()
                                || z < start.vonZ() || z > start.bisZ()) {
                            continue;
                        }
                        for (int y = start.vonY(); y <= start.bisY() + 2; y++) {
                            org.bukkit.block.Block boden = welt.getBlockAt(x, y, z);
                            if (boden.getType().isSolid() && !boden.isLiquid()
                                    && boden.getRelative(0, 1, 0).isPassable()
                                    && !boden.getRelative(0, 1, 0).isLiquid()
                                    && boden.getRelative(0, 2, 0).isPassable()) {
                                return new Location(welt, x + 0.5, y + 1.0, z + 0.5);
                            }
                        }
                    }
                }
            }
            return new Location(welt, mx + 0.5, welt.getHighestBlockYAt(mx, mz) + 1.0,
                    mz + 0.5);
        }

        private static Location ort(World welt, Rennstrecke.Punkt platz) {
            return new Location(welt, platz.x() + 0.5, platz.y(), platz.z() + 0.5,
                    platz.blick(), 0f);
        }
    }

    /** Die Klaenge - nur fuer den Fahrer. */
    enum Klang {
        TOR, ZIEL, ABSTURZ, COUNTDOWN, LOS, TREFFER,
        /** Ringflug: ein F-Schub oder ein Schubring [06.12.2026]. */
        SCHUB
    }

    /** Warum eine Fahrt endet, ohne im Ziel zu sein. */
    enum Abbruch {
        BEFEHL, AUSGESTIEGEN, VERLASSEN, ZEITLIMIT, FLIEGEN, SCHWUNG, STILL,
        /** Beim Ringflug: auf dem Boden oder im Wasser ausserhalb von Start und Ziel. */
        GELANDET,
        /** Am Schiessstand: den Stand verlassen. */
        STAND
    }

    /** So lange zaehlt der Schiessstand herunter, bevor die Zeit laeuft. */
    static final long COUNTDOWN_SCHIESSEN_MS = 3_000L;

    /** Eine laufende Fahrt. */
    private static final class Fahrt {
        final UUID spieler;
        final Rennstrecke strecke;
        final boolean regatta;
        final Location rueckpunkt;
        final long begonnenMs;
        Rennlauf lauf;
        /** Das Boot oder das Leihpferd. */
        Entity boot;
        /** Pferd [C10]: die Tempostufe des eigenen Pferdes beim Aufsitzen - sonst null. */
        Integer pferdStufe;
        /** Pferd: wo es beim letzten Schlag stand - der Schritt geht durch den Zeitgeber. */
        Location zuletzt;
        /** Schiessstand: wann der Countdown endet, und die zuletzt gezeigte Sekunde. */
        long countdownBisMs;
        long letzteSekunde = -1L;
        /** Schiessstand: die verschossenen Leihpfeile - am Ende weg. */
        final List<Entity> pfeile = new ArrayList<>();
        int liegeplatz = -1;
        boolean eigeneBewegung;
        /**
         * Ein Absturz hat das Ziel des Schrittes umgesetzt; der Server macht daraus einen
         * Teleport, und der ist UNSERER - er darf den Lauf nicht abbrechen. Verbraucht vom
         * Teleport oder vom naechsten Schritt.
         */
        boolean ruecksetzung;
        /**
         * Ein fremder Teleport (Enderperle, Heimatpunkt, /tpa) hat die Fahrt beendet - sein
         * Ziel gilt, der Ringflug setzt dann nicht selbst noch ab.
         */
        boolean fremderTeleport;
        /** Klappscheiben: die noch offenen Scheiben, die leuchtende (-1 keine), bis wann. */
        java.util.BitSet offen;
        int licht = -1;
        long lichtBisMs;
        /** Klappscheiben: die Strafzeit bisher - sie zaehlt zur Zeit. */
        long strafeMs;
        int abschnitt;
        /** Ringflug: die uebrigen F-Schuebe dieses Laufs [06.12.2026]. */
        int schuebe;
        /**
         * Ringflug: die F-Schuebe beim Passieren des Ringes, dessen Ruecksetzpunkt gerade gilt
         * - eine Landung gibt sie zurueck [06.12.2026]. Absichtlich abstuerzen bringt keinen
         * Schub, ein Absturz kostet keinen.
         */
        int schuebeAmPunkt;
        /**
         * Ringflug: nach einer Landung zurueckgesetzt - im naechsten Takt beginnt der
         * Gleitflug neu, mit einem Anfangsschub in diese Richtung (Grad wie Minecraft).
         */
        boolean neuGleiten;
        float neuBlick;
        Component hinweis;
        long hinweisBisMs;
        /**
         * Ein Wertungslauf zaehlt fuer Bestenliste, Woche und erstes Ziel; ein Training nicht
         * [07.12.2026, B4]. Ein geplantes Rennen zaehlt immer.
         */
        boolean wertung = true;
        /**
         * Das bezahlte Startgeld dieses Laufs; 0 bei Training, Gratisstrecke oder schon
         * erstattet. Beendet der SERVER den Lauf (Bootsrennen, Abschalten), geht es genau
         * einmal zurueck - danach steht hier 0 [07.12.2026].
         */
        long bezahlt;

        Fahrt(UUID spieler, Rennstrecke strecke, boolean regatta, Location rueckpunkt,
              long begonnenMs) {
            this.spieler = spieler;
            this.strecke = strecke;
            this.regatta = regatta;
            this.rueckpunkt = rueckpunkt;
            this.begonnenMs = begonnenMs;
        }
    }

    /** Ein geplantes Rennen, das die Leitung gerade fuehrt. */
    private static final class Regattalauf {
        final Rennplan.Regatta regatta;
        final Rennstrecke strecke;
        boolean gestartet;
        boolean los;
        long countdownBisMs;
        long letzteSekunde = -1L;
        final Set<UUID> starter = new HashSet<>();
        final List<UUID> ziel = new ArrayList<>();
        final Map<UUID, Long> zeiten = new HashMap<>();

        Regattalauf(Rennplan.Regatta regatta, Rennstrecke strecke) {
            this.regatta = regatta;
            this.strecke = strecke;
        }
    }

    private final Rennbuch buch;
    private final Regattabuch regatten;
    private final World welt;
    private final Sprache sprache;
    private final Werft werft;

    /** Wie ein Spieler die Welt wechselt - ein Weg mit Namen fuer die Reisezeile. */
    @FunctionalInterface
    interface Weltwechsel {
        void fuehre(Player wer, Location ort, String name);
    }

    /**
     * Der Weltwechsel an den Start [08.12.2026, F3]: im Plugin ueber {@code Reise.fuehre}
     * mit {@code Reise.FREI} (Wartezeit, Rueckweg und Ankunft wie jede Reise, ohne Kosten).
     * Ab Werk der blanke Teleport - so bleibt die Rennleitung ohne Reise pruefbar.
     */
    private volatile Weltwechsel weltwechsel = (wer, ort, name) -> wer.teleport(ort);

    /** Das eigene Pferd [C10]: sein Stand je Start - ab Werk keins. */
    private volatile Function<UUID, Optional<de.freimarken.kern.Pferdestand>> eigenesPferd =
            wer -> Optional.empty();

    /** Der eigene Begleiter geht beim Rennstart heim [C10] - ab Werk niemand. */
    private volatile java.util.function.Consumer<UUID> begleiterHeim = wer -> { };

    /** Den Stall hereingeben [C10] - einmal beim Start (richteBahnCEin). */
    void gibStall(Function<UUID, Optional<de.freimarken.kern.Pferdestand>> stand,
                  java.util.function.Consumer<UUID> heim) {
        if (stand == null || heim == null) {
            throw new IllegalArgumentException("Ohne Stand und Heimweg gibt es keinen Stall");
        }
        this.eigenesPferd = stand;
        this.begleiterHeim = heim;
    }

    /** Die Pferdekosmetik des Reiters [C14] - ab Werk nichts. */
    private volatile Function<UUID, Pferdekosmetik.Stand> pferdeschmuck =
            wer -> Pferdekosmetik.Stand.KEINE;

    /** Die Pferdekosmetik hereingeben [C14] - einmal beim Start (richteBahnCEin). */
    void gibPferdeschmuck(Function<UUID, Pferdekosmetik.Stand> quelle) {
        if (quelle == null) {
            throw new IllegalArgumentException("Ohne Quelle heisst: nichts angelegt");
        }
        this.pferdeschmuck = quelle;
    }

    /**
     * Das Rennpferd traegt Name und Schmuck des eigenen Pferdes [C14] - ueber DIE EINE
     * Stelle {@link Pferdekosmetik#trageAuf}. Eine Stoerung kostet nur den Schmuck.
     */
    private void schmueckeRennpferd(org.bukkit.entity.Horse pferd, UUID reiter,
                                    de.freimarken.kern.Pferdestand eigenes) {
        try {
            Optional.ofNullable(eigenes)
                    .filter(stand -> !stand.istVerletzt())
                    .map(de.freimarken.kern.Pferdestand::name)
                    .filter(name -> !name.isBlank())
                    .ifPresent(name -> {
                        pferd.customName(net.kyori.adventure.text.Component.text(name));
                        pferd.setCustomNameVisible(true);
                    });
            Pferdekosmetik.trageAuf(pferd, pferdeschmuck.apply(reiter));
        } catch (RuntimeException fehler) {
            protokoll.warning("Rennen: Schmuck des Pferdes von " + reiter + " nicht"
                    + " gesetzt (" + fehler.getClass().getSimpleName() + ")");
        }
    }

    /**
     * Das Pferd fuer diesen Reiter [C10] - Pferdewerte.rennpferd, die eine Rechnung. Eine
     * Stoerung beim Lesen des Standes kostet nur den Bonus.
     */
    private de.freimarken.kern.Pferdestand standVon(UUID reiter) {
        de.freimarken.kern.Pferdestand stand = null;
        try {
            stand = eigenesPferd.apply(reiter).orElse(null);
        } catch (RuntimeException fehler) {
            protokoll.warning("Rennen: Stand des eigenen Pferdes von " + reiter
                    + " nicht lesbar (" + fehler.getClass().getSimpleName()
                    + ") - es gilt das Leihpferd.");
        }
        return stand;
    }

    /** Den Weltwechsel hereingeben - einmal beim Start. */
    void gibWeltwechsel(Weltwechsel wechsel) {
        if (wechsel == null) {
            throw new IllegalArgumentException("Ohne Weltwechsel gibt es keinen");
        }
        this.weltwechsel = wechsel;
    }
    private final Taktquelle taktquelle;
    private final LongSupplier millis;
    private final Clock uhr;
    private final BiConsumer<Player, Klang> klang;
    private final Predicate<Block> startknopf;
    private final Function<UUID, Player> spieler;
    private final Supplier<? extends Collection<? extends Player>> alle;
    private final Blocktext.Namensgeber namen;
    private final java.util.Random zufall;
    private final Logger protokoll;
    /** Die Leihgaben - {@code null} heisst: Ringflug und Schiessstand starten nicht. */
    private final Leihgaben leihgaben;

    private final Map<UUID, Fahrt> fahrten = new HashMap<>();
    private final Map<UUID, UUID> bootZuFahrer = new HashMap<>();
    private final Map<UUID, Long> hingewiesen = new HashMap<>();
    /** Der Rueckweg nach dem Ziel je Spieler [06.12.2026] - fluechtig, weg beim Abmelden. */
    private final Map<UUID, Rueckweg> rueckwege = new HashMap<>();
    private Regattalauf regatta;

    /**
     * Das zuletzt erledigte geplante Rennen - gelaufen, ausgefallen oder ohne Anmeldung.
     * Fluechtig: Ein abgerechnetes erkennt nach einem Neustart die Ablage; ein Rennen ohne
     * Anmeldung hat dort keine Zeile und soll trotzdem nicht in jedem Takt neu ausfallen.
     */
    private String erledigt;
    private Runnable stoppe;
    /** Wie der Schiessstand zaehlt - ohne Konfiguration wie bisher: jede Scheibe zaehlt. */
    private Schiessregel schiessregel = Schiessregel.OHNE_KLAPP;
    /** Wer nach einem Zieleinlauf Bescheid will - die Bestenlisten-Tafeln. */
    private java.util.function.Consumer<Rennstrecke> nachZiel = strecke -> { };
    /** Der Haken im Ziel [A33] - Konfetti aus dem Vorrat; ohne Anschluss tut er nichts. */
    private java.util.function.Consumer<Player> imZielHaken = wer -> { };

    /**
     * @param welt       die Welt der Strecken - darf {@code null} sein, dann startet nichts
     * @param millis     eine fortlaufende Uhr in Millisekunden fuer die Zeitmessung
     * @param uhr        die Uhr fuer die Zeiten der geplanten Rennen
     * @param startknopf ob ein angeklickter Block ein Startschild oder -knopf ist - eine
     *                   Naht, denn die Schild- und Knopflisten des Spiels gibt es nur mit
     *                   Server
     */
    Rennleitung(Rennbuch buch, Regattabuch regatten, World welt, Sprache sprache, Werft werft,
                Taktquelle taktquelle, LongSupplier millis, Clock uhr,
                BiConsumer<Player, Klang> klang, Predicate<Block> startknopf,
                Function<UUID, Player> spieler,
                Supplier<? extends Collection<? extends Player>> alle,
                Blocktext.Namensgeber namen, java.util.Random zufall, Logger protokoll) {
        this(buch, regatten, welt, sprache, werft, taktquelle, millis, uhr, klang, startknopf,
                spieler, alle, namen, zufall, protokoll, null);
    }

    /** Mit den Leihgaben fuer Ringflug und Schiessstand. */
    Rennleitung(Rennbuch buch, Regattabuch regatten, World welt, Sprache sprache, Werft werft,
                Taktquelle taktquelle, LongSupplier millis, Clock uhr,
                BiConsumer<Player, Klang> klang, Predicate<Block> startknopf,
                Function<UUID, Player> spieler,
                Supplier<? extends Collection<? extends Player>> alle,
                Blocktext.Namensgeber namen, java.util.Random zufall, Logger protokoll,
                Leihgaben leihgaben) {
        if (buch == null || regatten == null || sprache == null || werft == null
                || taktquelle == null || millis == null || uhr == null || klang == null
                || startknopf == null || spieler == null || alle == null || namen == null
                || zufall == null || protokoll == null) {
            throw new IllegalArgumentException("Die Rennleitung braucht Buch, Regatten,"
                    + " Sprache, Werft, Takt, Uhren, Klang, Startknopf, Spielernaehte, Namen"
                    + " und Protokoll");
        }
        this.buch = buch;
        this.regatten = regatten;
        this.welt = welt;
        this.sprache = sprache;
        this.werft = werft;
        this.taktquelle = taktquelle;
        this.millis = millis;
        this.uhr = uhr;
        this.klang = klang;
        this.startknopf = startknopf;
        this.spieler = spieler;
        this.alle = alle;
        this.namen = namen;
        this.zufall = zufall;
        this.protokoll = protokoll;
        this.leihgaben = leihgaben;
    }

    /** Stellt die Regel des Schiessstands (rennen.schiessen) - beim Start. */
    void stelleSchiessregel(Schiessregel regel) {
        if (regel == null) {
            throw new IllegalArgumentException("Eine Schiessregel ist keine Lucke");
        }
        this.schiessregel = regel;
    }

    /** Wer nach jedem eingetragenen Zieleinlauf Bescheid bekommt - die Tafeln. */
    void nachZiel(java.util.function.Consumer<Rennstrecke> horcher) {
        this.nachZiel = horcher == null ? strecke -> { } : horcher;
    }

    /** Wer jeden Spieler im Ziel bekommt [A33] - das Konfetti; null nimmt den Haken weg. */
    void gibZielhaken(java.util.function.Consumer<Player> haken) {
        this.imZielHaken = haken == null ? wer -> { } : haken;
    }

    /** Ob es ueberhaupt eine Strecke gibt - sonst braucht sich niemand anzumelden. */
    boolean hatStrecken() {
        return welt != null && !buch.verzeichnis().leer();
    }

    /** Ob dieser Spieler gerade faehrt. */
    boolean faehrt(UUID wer) {
        return fahrten.containsKey(wer);
    }

    /** Der Schluessel des geplanten Rennens, das die Leitung gerade fuehrt. */
    Optional<String> laufendeRegatta() {
        return regatta == null ? Optional.empty() : Optional.of(regatta.regatta.schluessel());
    }

    // --- Starten und Abbrechen ------------------------------------------------------

    /**
     * Startet ein Zeitfahren - fuer den Befehl und fuer ein Startschild. Gibt die Zeilen
     * zurueck, die der Spieler liest.
     */
    List<Component> starte(Player wer, String name) {
        Rennstrecke strecke = buch.verzeichnis().mitNamen(name);
        if (strecke == null) {
            return satz(RennSatz.UNBEKANNT, Einsatz.von("name", name));
        }
        return starte(wer, strecke, null);
    }

    /**
     * {@code /rennen training} und {@code /rennen wertung} [07.12.2026, B4]: startet die
     * gewaehlte Art. Der Wertungslauf bucht sein Startgeld erst, wenn der Lauf wirklich
     * beginnt.
     */
    List<Component> starte(Player wer, String name, boolean wertung) {
        Rennstrecke strecke = buch.verzeichnis().mitNamen(name);
        if (strecke == null) {
            return satz(RennSatz.UNBEKANNT, Einsatz.von("name", name));
        }
        return starte(wer, strecke, wertung);
    }

    /**
     * Der EINE Start eines Zeitfahrens - Schild, Befehl und Nochmal.
     *
     * @param gewaehlt Wertungslauf, Training oder {@code null}: noch nicht gewaehlt. Dann
     *                 fragt die Leitung, sobald ein Startgeld gilt; ohne Startgeld zaehlt
     *                 jeder Lauf wie bisher
     */
    private List<Component> starte(Player wer, Rennstrecke strecke, Boolean gewaehlt) {
        Einsatz titel = Einsatz.von("titel", strecke.titel());
        if (welt == null) {
            return satz(RennSatz.WELT_FEHLT, Einsatz.keine());
        }
        Fahrt laufende = fahrten.get(wer.getUniqueId());
        if (laufende != null) {
            return satz(RennSatz.SCHON_UNTERWEGS, Einsatz.von("titel", laufende.strecke.titel()));
        }
        if (regattaBelegt(strecke)) {
            return satz(RennSatz.REGATTA_BELEGT, titel);
        }
        Location ort = wer.getLocation();
        if (!welt.equals(wer.getWorld())
                || !strecke.imStart(ort.getBlockX(), ort.getBlockY(), ort.getBlockZ())) {
            return satz(RennSatz.NICHT_IM_START, titel);
        }
        if (wer.isFlying() || wer.isGliding() || wer.isInsideVehicle()) {
            return satz(RennSatz.START_FLIEGEN, Einsatz.keine());
        }
        boolean leihe = strecke.art() == Rennstrecke.Art.FLUG
                || strecke.art() == Rennstrecke.Art.SCHIESSEN;
        if (leihe) {
            if (leihgaben == null) {
                return satz(RennSatz.WELT_FEHLT, Einsatz.keine());
            }
            // Im Kreativmodus liesse sich eine Leihgabe kopieren - geliehen wird nur dem,
            // der ueberlebt oder abenteuert.
            if (wer.getGameMode() != org.bukkit.GameMode.SURVIVAL
                    && wer.getGameMode() != org.bukkit.GameMode.ADVENTURE) {
                return satz(RennSatz.START_SPIELMODUS, Einsatz.keine());
            }
            if (strecke.art() == Rennstrecke.Art.FLUG && !Leihgaben.brustplatzFrei(wer)) {
                return satz(RennSatz.START_BRUSTPLATZ, Einsatz.keine());
            }
            if (strecke.art() == Rennstrecke.Art.SCHIESSEN && !Leihgaben.platzFuerBogen(wer)) {
                return satz(RennSatz.START_RUCKSACK, Einsatz.keine());
            }
        }
        long startgeld = buch.startgeld(strecke);
        if (gewaehlt == null && startgeld > 0L) {
            return wahl(strecke, startgeld);
        }
        boolean wertung = gewaehlt == null || gewaehlt;
        long jetzt = millis.getAsLong();
        Fahrt fahrt = new Fahrt(wer.getUniqueId(), strecke, false, ort, jetzt);
        fahrt.wertung = wertung;
        if (strecke.art().mitPlaetzen()) {
            int platz = freierLiegeplatz(strecke);
            if (platz < 0 || !setzeInsBoot(fahrt, wer, platz)) {
                return satz(RennSatz.KEIN_PLATZ, titel);
            }
        }
        // DAS STARTGELD ERST JETZT [07.12.2026, B4]: alle Pruefungen bestanden, Boot oder
        // Pferd liegt bereit. Reicht das Geld nicht, geht das Boot wieder - gebucht ist nichts.
        long bezahlt = 0L;
        if (wertung) {
            Rennbuch.Zahlung zahlung = buch.zahleStartgeld(wer.getUniqueId(), strecke);
            if (zahlung == Rennbuch.Zahlung.ZU_WENIG || zahlung == Rennbuch.Zahlung.GESTOERT) {
                entferneBoot(fahrt);
                return zahlung == Rennbuch.Zahlung.ZU_WENIG
                        ? satz(RennSatz.START_ZU_WENIG, Einsatz.von("betrag",
                                sprache.betrag(startgeld)))
                        : satz(RennSatz.START_GESTOERT, Einsatz.keine());
            }
            if (zahlung == Rennbuch.Zahlung.BEZAHLT) {
                bezahlt = startgeld;
            }
        }
        fahrt.bezahlt = bezahlt;
        if (strecke.art() == Rennstrecke.Art.SCHIESSEN) {
            // Erst der Countdown, dann laeuft die Zeit - der Lauf entsteht beim LOS.
            fahrt.countdownBisMs = jetzt + COUNTDOWN_SCHIESSEN_MS;
        } else {
            fahrt.lauf = Rennlauf.zeitfahren(strecke);
            fahrt.abschnitt = fahrt.lauf.abschnitt();
        }
        fahrt.schuebe = buch.werte().flug().schuebe();
        fahrt.schuebeAmPunkt = fahrt.schuebe;
        fahrten.put(fahrt.spieler, fahrt);
        try {
            if (strecke.art() == Rennstrecke.Art.FLUG) {
                leihgaben.gibElytra(wer);
            } else if (strecke.art() == Rennstrecke.Art.SCHIESSEN) {
                leihgaben.gibBogen(wer);
            }
        } catch (RuntimeException fehler) {
            // Der Lauf kann technisch nicht beginnen - das Startgeld geht ganz zurueck.
            protokoll.log(Level.WARNING, "Rennen: keine Leihgabe fuer " + wer.getName() + " ("
                    + fehler.getClass().getSimpleName() + ")", fehler);
            trageAus(fahrt);
            if (fahrt.bezahlt <= 0L) {
                // Nichts bezahlt (Training, gratis) - die Zeile spricht nicht von Geld.
                return satz(RennSatz.START_NICHT_BEGONNEN, Einsatz.keine());
            }
            long zurueck = fahrt.bezahlt;
            return erstatteVomServer(fahrt)
                    ? satz(RennSatz.START_ERSTATTET, Einsatz.von("betrag",
                            sprache.betrag(zurueck)))
                    : satz(RennSatz.ERSTATTUNG_GESTOERT, Einsatz.keine());
        }
        starteTakt();
        List<Component> zeilen = new ArrayList<>();
        if (!wertung) {
            zeilen.addAll(satz(RennSatz.START_TRAINING, Einsatz.keine()));
        } else if (bezahlt > 0L) {
            zeilen.addAll(satz(RennSatz.START_WERTUNG, Einsatz.von("betrag",
                    sprache.betrag(bezahlt))));
        }
        if (strecke.art() == Rennstrecke.Art.LAUF && strecke.anzahlTore() == 0) {
            zeilen.addAll(satz(RennSatz.BEREIT_IRRGARTEN, titel));
            return List.copyOf(zeilen);
        }
        if (strecke.art() == Rennstrecke.Art.SCHIESSEN && schiessregel.klapp()) {
            zeilen.addAll(satz(RennSatz.BEREIT_KLAPP, titel.mit("tore", strecke.anzahlTore())
                    .mit("fenster", sekunden(schiessregel.fensterMs()))
                    .mit("strafe", sekunden(schiessregel.strafeMs()))));
            return List.copyOf(zeilen);
        }
        RennSatz bereit = switch (strecke.art()) {
            case BOOT -> RennSatz.BEREIT_BOOT;
            case LAUF -> RennSatz.BEREIT_LAUF;
            case PFERD -> RennSatz.BEREIT_PFERD;
            case FLUG -> RennSatz.BEREIT_FLUG;
            case SCHIESSEN -> RennSatz.BEREIT_SCHIESSEN;
        };
        zeilen.addAll(satz(bereit, titel.mit("tore", strecke.anzahlTore())
                .mit("schuebe", (long) fahrt.schuebe)));
        return List.copyOf(zeilen);
    }

    /** Die Frage am Start: Training oder Wertungslauf - zwei Klicktexte [07.12.2026, B4]. */
    List<Component> wahl(Rennstrecke strecke, long startgeld) {
        List<Component> zeilen = new ArrayList<>(satz(RennSatz.START_WAHL,
                Einsatz.von("titel", strecke.titel())));
        String befehl = "/" + RennBefehle.ARGUMENT + " ";
        zeilen.add(Component.text("  ")
                .append(sprache.eineZeile(RennSatz.WAHL_TRAINING, Einsatz.keine())
                        .clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand(
                                befehl + RennBefehle.TRAINING + " " + strecke.schluessel())))
                .append(Component.text(" "))
                .append(sprache.eineZeile(RennSatz.WAHL_WERTUNG, Einsatz.von("betrag",
                                sprache.betrag(startgeld)))
                        .clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand(
                                befehl + RennBefehle.WERTUNG + " " + strecke.schluessel()))));
        return List.copyOf(zeilen);
    }

    /**
     * Das Startgeld eines Laufs zurueck, den nicht der Spieler beendet hat (Leihgabe
     * gescheitert, Bootsrennen, Abschalten) - GENAU EINMAL: der Betrag wird vor der Buchung
     * auf 0 gesetzt [07.12.2026]. Nichts bezahlt: true, nichts zu tun.
     *
     * @return ob das Geld gutgeschrieben ist; false, wenn die Kasse gestoert war
     */
    private boolean erstatteVomServer(Fahrt fahrt) {
        long betrag = fahrt.bezahlt;
        fahrt.bezahlt = 0L;
        if (betrag <= 0L) {
            return true;
        }
        if (buch.erstatteStartgeld(fahrt.spieler, betrag)) {
            return true;
        }
        protokoll.warning("Rennen: Startgeld von " + betrag + " fuer " + fahrt.spieler
                + " NICHT erstattet - bitte von Hand gutschreiben (RENNEN_WERTUNG_ERSTATTET).");
        return false;
    }

    /**
     * Der Server beendet einen laufenden Wertungslauf - das Startgeld geht zurueck, und der
     * Fahrer erfaehrt es, falls er da ist.
     */
    private void erstatteLaufendem(Fahrt fahrt) {
        long betrag = fahrt.bezahlt;
        if (betrag <= 0L) {
            return;
        }
        boolean geklappt = erstatteVomServer(fahrt);
        Player wer = spieler.apply(fahrt.spieler);
        if (wer != null) {
            sende(wer, geklappt
                    ? satz(RennSatz.LAUF_ERSTATTET, Einsatz.von("betrag", sprache.betrag(betrag)))
                    : satz(RennSatz.ERSTATTUNG_GESTOERT, Einsatz.keine()));
        }
    }

    /** Nimmt das eben gesetzte Boot oder Pferd wieder weg - vor dem Eintragen der Fahrt. */
    private void entferneBoot(Fahrt fahrt) {
        if (fahrt.boot == null) {
            return;
        }
        bootZuFahrer.remove(fahrt.boot.getUniqueId());
        fahrt.eigeneBewegung = true;
        try {
            fahrt.boot.remove();
        } catch (RuntimeException fehler) {
            protokoll.warning("Rennen: Boot von " + fahrt.spieler + " nicht entfernt ("
                    + fehler.getClass().getSimpleName() + ")");
        }
        fahrt.boot = null;
    }

    /** Der erste Liegeplatz, an dem weder eine Fahrt noch ein fremdes Boot liegt - oder -1. */
    private int freierLiegeplatz(Rennstrecke strecke) {
        Set<Integer> vergeben = new HashSet<>();
        for (Fahrt fahrt : fahrten.values()) {
            if (fahrt.strecke.schluessel().equals(strecke.schluessel())) {
                vergeben.add(fahrt.liegeplatz);
            }
        }
        for (int platz = 0; platz < strecke.boote().size(); platz++) {
            if (!vergeben.contains(platz) && !werft.belegt(welt, strecke.boote().get(platz))) {
                return platz;
            }
        }
        return -1;
    }

    private boolean setzeInsBoot(Fahrt fahrt, Player wer, int platz) {
        // Rennstart [C10]: Der eigene Begleiter geht heim - auf der Bahn reitet jeder ein
        // frisches, markiertes Leihpferd.
        try {
            begleiterHeim.accept(wer.getUniqueId());
        } catch (RuntimeException fehler) {
            protokoll.warning("Rennen: Begleiter von " + wer.getName() + " nicht heim ("
                    + fehler.getClass().getSimpleName() + ")");
        }
        Entity boot;
        try {
            if (fahrt.strecke.art() == Rennstrecke.Art.PFERD) {
                // DIE EINE Stelle des Rennpferdes [C10]: Bonus, Fell und Abzeichen des
                // eigenen Pferdes; die Stufe geht mit der Zeit ins Buch.
                // Der Stand EINMAL je Start [C14]: Rechnung und Schmuck lesen denselben.
                de.freimarken.kern.Pferdestand eigenes = standVon(wer.getUniqueId());
                de.freimarken.kern.Pferdewerte.Rennpferd rennpferd =
                        de.freimarken.kern.Pferdewerte.rennpferd(buch.werte().pferd(), eigenes);
                fahrt.pferdStufe = rennpferd.stufe();
                boot = werft.pferd(welt, fahrt.strecke.boote().get(platz), wer,
                        rennpferd.werte(), rennpferd.fell(), rennpferd.abzeichen());
                if (boot instanceof org.bukkit.entity.Horse rennpferdWesen) {
                    schmueckeRennpferd(rennpferdWesen, wer.getUniqueId(), eigenes);
                }
            } else {
                boot = werft.setze(welt, fahrt.strecke.boote().get(platz), wer);
            }
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Rennen: kein Boot fuer " + wer.getName() + " ("
                    + fehler.getClass().getSimpleName() + ")", fehler);
            return false;
        }
        if (boot == null) {
            return false;
        }
        fahrt.boot = boot;
        fahrt.liegeplatz = platz;
        bootZuFahrer.put(boot.getUniqueId(), fahrt.spieler);
        return true;
    }

    /** {@code /rennen abbrechen}. */
    List<Component> brecheAb(Player wer) {
        Fahrt fahrt = fahrten.get(wer.getUniqueId());
        if (fahrt == null) {
            return satz(RennSatz.NICHTS_ABZUBRECHEN, Einsatz.keine());
        }
        return beende(fahrt, Abbruch.BEFEHL);
    }

    /**
     * DER EINE WEG ZUM ABBRUCH. Austragen zuerst, dann das Boot - siehe den Klassenkopf.
     *
     * @return die Zeilen fuer den Fahrer; leer bei {@link Abbruch#STILL}
     */
    private List<Component> beende(Fahrt fahrt, Abbruch grund) {
        trageAus(fahrt);
        // Im Ringflug JEDES Ende [06.12.2026]: Die Leih-Elytra ist weg, und wer in der Luft
        // ist (Windladung, Spielmodus, Abmelden, als Passagier "gelandet"), fiele sonst ohne
        // sie. Wer am Boden oder im Wasser ist, bleibt dort - das prueft bringeAnLand.
        if (grund == Abbruch.BEFEHL || grund == Abbruch.AUSGESTIEGEN
                || grund == Abbruch.ZEITLIMIT || fahrt.strecke.art() == Rennstrecke.Art.FLUG) {
            bringeAnLand(fahrt);
        }
        Einsatz titel = Einsatz.von("titel", fahrt.strecke.titel());
        return switch (grund) {
            case BEFEHL -> satz(RennSatz.ABBRUCH_BEFEHL, titel);
            case AUSGESTIEGEN -> satz(RennSatz.ABBRUCH_AUSGESTIEGEN, titel);
            case VERLASSEN -> satz(RennSatz.ABBRUCH_VERLASSEN, titel);
            case ZEITLIMIT -> satz(RennSatz.ABBRUCH_ZEITLIMIT, titel.mit("minuten",
                    fahrt.regatta ? regatten.plan().hoechstensMinuten()
                            : buch.werte().zeitlimit().toMinutes()));
            case FLIEGEN -> satz(RennSatz.ABBRUCH_FLIEGEN, titel);
            case SCHWUNG -> satz(RennSatz.ABBRUCH_SCHWUNG, titel);
            case GELANDET -> satz(RennSatz.ABBRUCH_GELANDET, titel);
            case STAND -> satz(RennSatz.ABBRUCH_STAND, titel);
            case STILL -> List.of();
        };
    }

    /** Bricht ab und sendet die Zeilen an den Fahrer, wenn er da ist. */
    private void brecheAb(Fahrt fahrt, Abbruch grund) {
        List<Component> zeilen = beende(fahrt, grund);
        Player wer = spieler.apply(fahrt.spieler);
        if (wer != null) {
            sende(wer, zeilen);
        }
    }

    /** Traegt die Fahrt aus und entfernt ihr Boot - in dieser Reihenfolge. */
    private void trageAus(Fahrt fahrt) {
        fahrten.remove(fahrt.spieler);
        if (fahrt.boot != null) {
            bootZuFahrer.remove(fahrt.boot.getUniqueId());
            fahrt.eigeneBewegung = true;
            try {
                fahrt.boot.remove();
            } catch (RuntimeException fehler) {
                protokoll.warning("Rennen: Boot von " + fahrt.spieler + " nicht entfernt ("
                        + fehler.getClass().getSimpleName() + ")");
            }
            fahrt.boot = null;
        }
        for (Entity pfeil : fahrt.pfeile) {
            try {
                pfeil.remove();
            } catch (RuntimeException fehler) {
                // Ein Pfeil, der nicht geht, verschwindet beim naechsten Laden.
            }
        }
        fahrt.pfeile.clear();
        // JEDES Ende eines Laufs nimmt die Leihgaben zurueck - auch das stille.
        Player wer = spieler.apply(fahrt.spieler);
        if (leihgaben != null && wer != null) {
            try {
                leihgaben.nimmZurueck(wer);
            } catch (RuntimeException fehler) {
                protokoll.warning("Rennen: Leihgaben von " + fahrt.spieler + " nicht"
                        + " zurueckgenommen (" + fehler.getClass().getSimpleName() + ") - beim"
                        + " naechsten Beitreten.");
            }
        }
    }

    /**
     * Nach Ziel, Abbruch oder Zeitlimit im Boot: trocken an Land statt im Wasser. Erst NACH
     * dem Austragen - der Teleport ist dann keiner, der eine Fahrt abbricht.
     */
    private void bringeAnLand(Fahrt fahrt) {
        if (fahrt.strecke.art() == Rennstrecke.Art.FLUG && welt != null) {
            // Ohne Elytra in der Luft fiele er - sanft auf den Boden darunter. Nicht, wer tot
            // ist, wer die Welt gewechselt hat (er kaeme zurueck nach Altfurt) und wer
            // gerade woandershin teleportiert wird (dessen Ziel gilt).
            Player wer = spieler.apply(fahrt.spieler);
            if (wer == null || wer.isDead()) {
                return;
            }
            wer.setFallDistance(0f);
            if (!fahrt.fremderTeleport && welt.equals(wer.getWorld()) && !wer.isInWater()
                    && !amBoden(wer, wer.getLocation())) {
                Leihgaben.setzeAb(wer);
            }
            return;
        }
        if (fahrt.strecke.art() != Rennstrecke.Art.BOOT || welt == null) {
            return;
        }
        Player wer = spieler.apply(fahrt.spieler);
        if (wer == null) {
            return;
        }
        try {
            UUID kennung = fahrt.spieler;
            werft.anLand(wer, welt, fahrt.strecke, () -> !fahrten.containsKey(kennung));
        } catch (RuntimeException fehler) {
            protokoll.warning("Rennen: " + wer.getName() + " nicht an Land gesetzt ("
                    + fehler.getClass().getSimpleName() + ")");
        }
    }

    /** Beim Abschalten: jede Fahrt still beenden, jedes Boot entfernen, den Zeitgeber anhalten. */
    void beende() {
        for (Fahrt fahrt : List.copyOf(fahrten.values())) {
            trageAus(fahrt);
            erstatteLaufendem(fahrt);
            if (fahrt.strecke.art() == Rennstrecke.Art.FLUG) {
                // Auch beim Abschalten: Ohne Elytra in der Luft gespeichert, fiele er beim
                // naechsten Beitreten.
                bringeAnLand(fahrt);
            }
        }
        regatta = null;
        stoppeTakt();
    }

    // --- Bewegung -------------------------------------------------------------------

    /**
     * Ein Schritt des Laeufers - oder der Hinweis, wer gerade einen Startbereich betritt.
     *
     * <p>{@link EventPriority#HIGH}, weil ein Absturz das Ziel des Schrittes umsetzt
     * ({@code setTo}); MONITOR darf das nicht.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimSchritt(PlayerMoveEvent ereignis) {
        Location zu = ereignis.getTo();
        if (welt == null || !welt.equals(zu.getWorld())) {
            return;
        }
        Player wer = ereignis.getPlayer();
        Fahrt fahrt = fahrten.get(wer.getUniqueId());
        if (fahrt == null) {
            if (ereignis.hasExplicitlyChangedBlock()) {
                weiseHin(wer, ereignis.getFrom(), zu);
            }
            return;
        }
        if (fahrt.strecke.art() == Rennstrecke.Art.SCHIESSEN) {
            if (!amStand(fahrt, wer, zu)) {
                brecheAb(fahrt, Abbruch.STAND);
            }
            return;
        }
        if (fahrt.strecke.art() == Rennstrecke.Art.FLUG && fahrt.lauf != null) {
            fliege(fahrt, wer, ereignis, zu);
            return;
        }
        if (fahrt.strecke.art() != Rennstrecke.Art.LAUF || fahrt.lauf == null) {
            return;
        }
        fahrt.ruecksetzung = false;
        // VOR dem Schritt: Wer fliegt, gleitet oder sich vom Dreizack ziehen laesst, kuerzt
        // ab - ein Tor, das er so erreicht, zaehlt nicht, weil der Lauf vorher endet.
        if (wer.isFlying() || wer.isGliding()) {
            brecheAb(fahrt, Abbruch.FLIEGEN);
            return;
        }
        if (wer.isRiptiding()) {
            brecheAb(fahrt, Abbruch.SCHWUNG);
            return;
        }
        if (abgestuerzt(fahrt, wer, zu)) {
            fahrt.ruecksetzung = true;
            ereignis.setTo(ruecksetzpunkt(fahrt));
            wer.setFallDistance(0f);
            zeigeHinweis(fahrt, RennSatz.HANDBALKEN_ZURUECK, Einsatz.keine());
            klinge(wer, Klang.ABSTURZ);
            return;
        }
        schritt(fahrt, wer, ereignis.getFrom(), zu);
    }

    /**
     * Ein Schritt im Ringflug. Gleiten ist hier der Sinn - Fliegen (Kreativ, /fly) und der
     * Dreizack nicht. ERST der Schritt (er kann das Ziel sein), DANN die Landung: Wer nach
     * dem Start auf dem Boden oder im Wasser ist, ausserhalb von Start und Ziel, ist
     * gelandet. Der freie Fall vor dem Aufspannen der Elytra ist keine Landung.
     *
     * <p>Seit dem 06.12.2026 ist eine Landung bei {@code rennen.flug.landung: zurueck} kein
     * Ende mehr: zurueck zum Ruecksetzpunkt des letzten Ringes, der einen traegt, und weiter
     * gleiten - siehe {@link #setzeFliegerZurueck}.
     */
    private void fliege(Fahrt fahrt, Player wer, PlayerMoveEvent ereignis, Location zu) {
        Location von = ereignis.getFrom();
        // Wie beim Lauf: Ein Merker der letzten Ruecksetzung gilt nur bis zum naechsten
        // Schritt - sonst schluckte er spaeter einen fremden Teleport (Enderperle).
        fahrt.ruecksetzung = false;
        if (wer.isFlying()) {
            brecheAb(fahrt, Abbruch.FLIEGEN);
            return;
        }
        if (wer.isRiptiding()) {
            brecheAb(fahrt, Abbruch.SCHWUNG);
            return;
        }
        schritt(fahrt, wer, von, zu);
        if (fahrten.get(fahrt.spieler) != fahrt || fahrt.lauf.phase() != Rennlauf.Phase.LAEUFT) {
            return;
        }
        if (gelandet(fahrt.strecke, wer.isGliding(), amBoden(wer, zu), wer.isInWater(),
                zu.getBlockX(), zu.getBlockY(), zu.getBlockZ())) {
            if (buch.werte().flug().landung() == Rennwerte.Landung.ABBRUCH) {
                brecheAb(fahrt, Abbruch.GELANDET);
                return;
            }
            Location ziel = setzeFliegerZurueck(fahrt, wer);
            fahrt.ruecksetzung = true;
            ereignis.setTo(ziel);
        }
    }

    /**
     * Eine Landung im Ringflug bei {@code landung: zurueck} [06.12.2026]. Mit einem
     * Ruecksetzpunkt: dorthin (freie Luft), die Zeit laeuft weiter, die F-Schuebe wie beim
     * Passieren seines Ringes ({@link #merkeSchuebe}), und im naechsten Takt beginnt der
     * Gleitflug neu ({@link #gleiteWeiter}). Vor dem ersten Punkt: zurueck an den
     * Ort des Starts, der Lauf beginnt von vorn (die Zeit ab dem Verlassen des Starts, die
     * Schuebe wieder voll) - wer am Absprung landet, hat noch nichts geschafft.
     *
     * <p>Fallhoehe 0 und keine Geschwindigkeit - auch wenn der Stadtfrieden allen Schaden
     * abfaengt, verlaesst sich der Ringflug nicht darauf.
     *
     * @return wohin der Schritt umgesetzt wird
     */
    private Location setzeFliegerZurueck(Fahrt fahrt, Player wer) {
        Optional<Rennstrecke.Punkt> punkt = fahrt.lauf.zurueck();
        Location ziel;
        if (punkt.isPresent()) {
            Rennstrecke.Punkt p = punkt.get();
            ziel = new Location(welt, p.x() + 0.5, p.y(), p.z() + 0.5, p.blick(), 0f);
            // Die Schuebe wie beim Passieren dieses Ringes - siehe merkeSchuebe.
            fahrt.schuebe = fahrt.schuebeAmPunkt;
            fahrt.neuGleiten = true;
            fahrt.neuBlick = p.blick();
            zeigeHinweis(fahrt, RennSatz.HANDBALKEN_FLUG_ZURUECK, Einsatz.von("schuebe",
                    (long) fahrt.schuebe));
        } else {
            ziel = fahrt.rueckpunkt.clone();
            fahrt.lauf = Rennlauf.zeitfahren(fahrt.strecke);
            fahrt.abschnitt = fahrt.lauf.abschnitt();
            fahrt.schuebe = buch.werte().flug().schuebe();
            fahrt.schuebeAmPunkt = fahrt.schuebe;
            fahrt.neuGleiten = false;
            zeigeHinweis(fahrt, RennSatz.HANDBALKEN_FLUG_NEU, Einsatz.keine());
        }
        wer.setFallDistance(0f);
        wer.setVelocity(new org.bukkit.util.Vector());
        klinge(wer, Klang.ABSTURZ);
        return ziel;
    }

    /**
     * Im Takt nach einer Ruecksetzung: Gleitflug an und ein Anfangsschub nach vorn - in die
     * Blickrichtung des Ruecksetzpunktes, leicht abwaerts.
     */
    private void gleiteWeiter(Fahrt fahrt, Player wer) {
        fahrt.neuGleiten = false;
        wer.setFallDistance(0f);
        wer.setGliding(true);
        double bogen = Math.toRadians(fahrt.neuBlick);
        wer.setVelocity(new org.bukkit.util.Vector(-Math.sin(bogen), -0.1, Math.cos(bogen))
                .multiply(ANFANGSSCHUB));
    }

    /** So schnell geht es nach einer Ruecksetzung los - Bloecke je Tick. */
    static final double ANFANGSSCHUB = 0.8;

    /**
     * Ein Aufwind im Takt: Wer darin gleitet, wird nach oben gedrueckt - je Takt die Haelfte
     * der Staerke dazu, hoechstens bis zur Staerke. Paketweit fuer die Probe.
     *
     * @return die neue Steiggeschwindigkeit
     */
    static double hebe(double steigen, double staerke) {
        if (steigen >= staerke) {
            return steigen;
        }
        return Math.min(staerke, steigen + staerke * 0.5);
    }

    /** Der Aufwind, in dem der Flieger gerade gleitet - und die Wolken, die er sieht. */
    private void aufwind(Fahrt fahrt, Player wer) {
        if (fahrt.strecke.aufwinde().isEmpty()) {
            return;
        }
        Location hier = wer.getLocation();
        zeigeAufwinde(fahrt.strecke, wer, hier, zufall);
        if (!wer.isGliding()) {
            return;
        }
        Optional<Rennstrecke.Aufwind> zone = fahrt.strecke.aufwindAn(hier.getBlockX(),
                hier.getBlockY(), hier.getBlockZ());
        if (zone.isEmpty()) {
            return;
        }
        double staerke = zone.get().staerke() > 0.0 ? zone.get().staerke()
                : buch.werte().flug().aufwindStaerke();
        org.bukkit.util.Vector tempo = wer.getVelocity();
        double neu = hebe(tempo.getY(), staerke);
        if (neu != tempo.getY()) {
            wer.setVelocity(tempo.setY(neu));
        }
    }

    /** So weit sieht ein Flieger die Wolken eines Aufwinds - Bloecke. */
    static final double AUFWIND_SICHT = 96.0;

    /** So viele Wolkenteilchen je Aufwind und Takt. */
    static final int AUFWIND_TEILCHEN = 6;

    /**
     * Die Wolken der Aufwinde in Sichtweite - nur fuer diesen Flieger. Faengt alles: Ohne
     * Server gibt es keine Partikel, und Wolken halten keinen Flug auf.
     */
    private static void zeigeAufwinde(Rennstrecke strecke, Player wer, Location hier,
                                      java.util.Random zufall) {
        try {
            for (Rennstrecke.Aufwind aufwind : strecke.aufwinde()) {
                de.freimarken.kern.Quader q = aufwind.bereich();
                double dx = q.mitteX() - hier.getX();
                double dz = q.mitteZ() - hier.getZ();
                if (dx * dx + dz * dz > AUFWIND_SICHT * AUFWIND_SICHT) {
                    continue;
                }
                for (int teil = 0; teil < AUFWIND_TEILCHEN; teil++) {
                    double x = q.vonX() + zufall.nextDouble() * (q.bisX() - q.vonX() + 1);
                    double y = q.vonY() + zufall.nextDouble() * (q.bisY() - q.vonY() + 1);
                    double z = q.vonZ() + zufall.nextDouble() * (q.bisZ() - q.vonZ() + 1);
                    wer.spawnParticle(org.bukkit.Particle.CLOUD, x, y, z, 0, 0.0, 0.25, 0.0,
                            1.0);
                }
            }
        } catch (RuntimeException | LinkageError ohneServer) {
            // Keine Wolken - der Aufwind wirkt trotzdem.
        }
    }

    /**
     * Ob der Flieger auf dem Boden steht. {@code isOnGround} meldet sein SPIEL (am Spieler
     * ist auch die Fassung an {@link Entity} dieselbe Methode; gerufen wird sie ueber die
     * Entity-Referenz, weil nur die Spieler-Fassung als veraltet markiert ist [C23] - dieselbe
     * virtuelle Methode, gleiches Verhalten, keine Warnung) - ein veraendertes meldet
     * dauerhaft "in der Luft" und liefe ueber den Boden, ohne je zu landen. Darum zaehlt
     * dazu, was der Server selbst sieht: Klettern (Leiter, Ranke - dort gleitet niemand) und
     * ein fester Block unmittelbar unter den Fuessen.
     */
    private static boolean amBoden(Player wer, Location hier) {
        Block darunter = hier.getWorld() == null ? null : hier.getWorld().getBlockAt(
                hier.getBlockX(), (int) Math.floor(hier.getY() - 0.05), hier.getBlockZ());
        Entity koerper = wer;
        return amBoden(koerper.isOnGround(), wer.isClimbing(),
                darunter != null && !darunter.isPassable());
    }

    /** Die Regel dazu - paketweit sichtbar fuer die Probe. */
    static boolean amBoden(boolean gemeldet, boolean klettert, boolean festDarunter) {
        return gemeldet || klettert || festDarunter;
    }

    /** Die Landeregel des Ringflugs - paketweit sichtbar fuer die Probe. */
    static boolean gelandet(Rennstrecke strecke, boolean gleitet, boolean amBoden,
                            boolean imWasser, int x, int y, int z) {
        if (gleitet && !imWasser) {
            return false;
        }
        if (!amBoden && !imWasser) {
            return false;
        }
        return !strecke.imStart(x, y, z) && !strecke.ziel().enthaelt(x, y, z);
    }

    /** Ob der Laeufer gefallen ist - unter die Absturzhoehe oder ins Wasser. */
    private static boolean abgestuerzt(Fahrt fahrt, Player wer, Location zu) {
        if (fahrt.strecke.absturz().isPresent()
                && zu.getY() < fahrt.strecke.absturz().getAsInt()) {
            return true;
        }
        return wer.isInWater();
    }

    /** Der letzte Kontrollpunkt - vor dem ersten Tor der Ort, an dem der Lauf begann. */
    private Location ruecksetzpunkt(Fahrt fahrt) {
        Optional<Rennstrecke.Punkt> punkt = fahrt.lauf.zurueck();
        if (punkt.isEmpty()) {
            return fahrt.rueckpunkt.clone();
        }
        Rennstrecke.Punkt ziel = punkt.get();
        return new Location(welt, ziel.x() + 0.5, ziel.y(), ziel.z() + 0.5, ziel.blick(), 0f);
    }

    /** Ein Boot bewegt sich - gefragt wird nur ein Rennboot. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimFahren(VehicleMoveEvent ereignis) {
        UUID fahrer = bootZuFahrer.get(ereignis.getVehicle().getUniqueId());
        if (fahrer == null) {
            return;
        }
        Fahrt fahrt = fahrten.get(fahrer);
        Player wer = spieler.apply(fahrer);
        if (fahrt == null || wer == null || fahrt.strecke.art() == Rennstrecke.Art.PFERD) {
            // Das Pferd geht durch den Zeitgeber - siehe pruefe.
            return;
        }
        if (fahrt.lauf == null) {
            // IM COUNTDOWN: Wer losfaehrt, wird zurueckgesetzt - ein Fehlstart.
            Rennstrecke.Punkt platz = fahrt.strecke.boote().get(fahrt.liegeplatz);
            Location zu = ereignis.getTo();
            double dx = zu.getX() - (platz.x() + 0.5);
            double dz = zu.getZ() - (platz.z() + 0.5);
            if (dx * dx + dz * dz > FEHLSTART_ABSTAND * FEHLSTART_ABSTAND) {
                // Ein NEUES Boot am Liegeplatz statt das alte zu versetzen: Ein Boot samt
                // Fahrer zu teleportieren geht nur ueber eine Kennung, die Paper zum
                // Entfernen vorgemerkt hat.
                boolean sitzt;
                fahrt.eigeneBewegung = true;
                try {
                    Entity alt = fahrt.boot;
                    bootZuFahrer.remove(alt.getUniqueId());
                    fahrt.boot = null;
                    alt.remove();
                    sitzt = setzeInsBoot(fahrt, wer, fahrt.liegeplatz);
                } finally {
                    fahrt.eigeneBewegung = false;
                }
                if (!sitzt) {
                    brecheAb(fahrt, Abbruch.AUSGESTIEGEN);
                    return;
                }
                zeigeHinweis(fahrt, RennSatz.REGATTA_FEHLSTART, Einsatz.keine());
            }
            return;
        }
        schritt(fahrt, wer, ereignis.getFrom(), ereignis.getTo());
    }

    /**
     * Ein Schritt durch den Kern - und was daraus folgt. Paketweit sichtbar, damit die Probe
     * einen Lauf ohne Ereignis durchgehen kann.
     */
    void schritt(UUID wer, Location von, Location zu) {
        Fahrt fahrt = fahrten.get(wer);
        Player spielerZurFahrt = spieler.apply(wer);
        if (fahrt != null && fahrt.lauf != null && spielerZurFahrt != null) {
            schritt(fahrt, spielerZurFahrt, von, zu);
        }
    }

    private void schritt(Fahrt fahrt, Player wer, Location von, Location zu) {
        int vorher = fahrt.lauf.naechstesTor();
        Rennlauf.Ereignis ereignis = fahrt.lauf.schritt(von.getX(), von.getY(), von.getZ(),
                zu.getX(), zu.getY(), zu.getZ(), millis.getAsLong());
        if (fahrt.strecke.art() == Rennstrecke.Art.FLUG) {
            merkeSchuebe(fahrt, vorher, fahrt.lauf.naechstesTor());
        }
        switch (ereignis) {
            case NICHTS, GESTARTET -> {
                // Der Handbalken zeigt es im naechsten Schlag.
            }
            case TOR -> {
                klinge(wer, Klang.TOR);
                if (fahrt.strecke.art() == Rennstrecke.Art.FLUG) {
                    schubring(fahrt, wer, vorher, fahrt.lauf.naechstesTor());
                }
                if (fahrt.strecke.art() == Rennstrecke.Art.LAUF
                        && fahrt.lauf.abschnitt() != fahrt.abschnitt) {
                    fahrt.abschnitt = fahrt.lauf.abschnitt();
                    zeigeHinweis(fahrt, RennSatz.HANDBALKEN_ABSCHNITT,
                            Einsatz.von("abschnitt", fahrt.abschnitt));
                }
            }
            case ZIEL -> imZiel(fahrt, wer);
        }
    }

    /**
     * Ringflug: Traegt einer der gerade passierten Ringe einen Ruecksetzpunkt, gilt ab jetzt
     * seiner - dieselbe Zuordnung wie {@link Rennlauf#zurueck()}. Dann merkt sich die Fahrt
     * die F-Schuebe dieses Moments; eine Landung gibt sie zurueck ({@link #setzeFliegerZurueck}).
     * Ein Ring ohne Punkt aendert nichts - der Ruecksetzpunkt bleibt der alte.
     */
    private static void merkeSchuebe(Fahrt fahrt, int von, int bis) {
        for (int nummer = von; nummer < bis && nummer < fahrt.strecke.tore().size(); nummer++) {
            if (fahrt.strecke.tore().get(nummer).zurueck().isPresent()) {
                fahrt.schuebeAmPunkt = fahrt.schuebe;
                return;
            }
        }
    }

    /**
     * Die Schubringe unter den gerade durchflogenen Ringen [06.12.2026]: Der staerkste
     * zaehlt - die Geschwindigkeit mal seinen Faktor, in Blickrichtung, mindestens ein Block
     * je Tick vor dem Faktor und hoechstens {@link Rennwerte.Flug#SCHUB_BIS}.
     */
    private void schubring(Fahrt fahrt, Player wer, int von, int bis) {
        double faktor = 0.0;
        for (int nummer = von; nummer < bis && nummer < fahrt.strecke.tore().size(); nummer++) {
            faktor = Math.max(faktor, fahrt.strecke.tore().get(nummer).schub());
        }
        if (faktor <= 0.0) {
            return;
        }
        double tempo = Math.min(Rennwerte.Flug.SCHUB_BIS,
                Math.max(1.0, wer.getVelocity().length()) * faktor);
        wer.setVelocity(wer.getLocation().getDirection().multiply(tempo));
        klinge(wer, Klang.SCHUB);
    }

    /**
     * Die F-Taste (Haende tauschen) im Gleitflug des Ringflugs [06.12.2026]: statt des
     * Tauschs ein Schub wie von einer Rakete - {@code rennen.flug.schub-staerke} in
     * Blickrichtung, hoechstens {@code rennen.flug.schuebe} Mal je Lauf. Echte Raketen bleiben
     * gesperrt ({@link #beimRaketenschub}).
     *
     * <p><b>Die EINE Stelle der F-Regel.</b> {@link Leihgaben#beimTausch} sperrt nur einen
     * Tausch, an dem eine Leihgabe in einer HAND beteiligt ist; die Leih-Elytra sitzt im
     * Brustplatz, dort gilt sie also nicht. {@code ignoreCancelled = false}: Eine fruehere
     * Absage (Leihgaben, Stadtfrieden) darf den Schub nicht schlucken - abgesagt wird der
     * Tausch hier ohnehin. Am Boden oder ausserhalb eines Ringflugs bleibt der Tausch, wie er
     * ist.
     */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = false)
    public void beimTausch(org.bukkit.event.player.PlayerSwapHandItemsEvent ereignis) {
        Player wer = ereignis.getPlayer();
        Fahrt fahrt = fahrten.get(wer.getUniqueId());
        if (fahrt == null || fahrt.strecke.art() != Rennstrecke.Art.FLUG || fahrt.lauf == null
                || !wer.isGliding()) {
            return;
        }
        ereignis.setCancelled(true);
        if (fahrt.lauf.phase() == Rennlauf.Phase.ZIEL) {
            return;
        }
        if (fahrt.schuebe <= 0) {
            zeigeHinweis(fahrt, RennSatz.HANDBALKEN_SCHUB_LEER, Einsatz.keine());
            return;
        }
        fahrt.schuebe--;
        wer.setVelocity(wer.getLocation().getDirection()
                .multiply(buch.werte().flug().schubStaerke()));
        klinge(wer, Klang.SCHUB);
        zeigeHinweis(fahrt, RennSatz.HANDBALKEN_SCHUB, Einsatz.von("schuebe",
                (long) fahrt.schuebe));
    }

    /** Im Ziel: austragen, Boot weg, eintragen und melden. */
    private void imZiel(Fahrt fahrt, Player wer) {
        long zeit = fahrt.lauf.zeit(millis.getAsLong()) + fahrt.strafeMs;
        trageAus(fahrt);
        bringeAnLand(fahrt);
        try {
            // Der Haken [A33]: Konfetti. Ein Wurf haelt das Ziel nicht auf.
            imZielHaken.accept(wer);
        } catch (RuntimeException fehler) {
            protokoll.warning("Rennen: Haken im Ziel gestoert ("
                    + fehler.getClass().getSimpleName() + ")");
        }
        if (fahrt.regatta && regatta != null && regatta.starter.contains(fahrt.spieler)) {
            regatta.ziel.add(fahrt.spieler);
            regatta.zeiten.put(fahrt.spieler, zeit);
        }
        if (!fahrt.regatta && !fahrt.wertung) {
            // TRAINING [07.12.2026, B4]: nichts eingetragen - keine Bestzeit, keine Woche,
            // kein erstes Ziel. Nur die Zeit fuer den Fahrer.
            klinge(wer, Klang.ZIEL);
            List<Component> zeilen = new ArrayList<>(satz(RennSatz.ZIEL, Einsatz.von("titel",
                    fahrt.strecke.titel()).mit("zeit", Rennzeit.text(zeit))));
            zeilen.addAll(satz(RennSatz.ZIEL_TRAINING, Einsatz.keine()));
            sende(wer, zeilen);
            rueckwege.put(fahrt.spieler, new Rueckweg(fahrt.strecke.schluessel(),
                    millis.getAsLong(), false));
            sende(wer, List.of(rueckwegZeile(0L)));
            return;
        }
        Rennbuch.Zieleinlauf einlauf = buch.ziel(fahrt.spieler, fahrt.strecke, zeit,
                fahrt.pferdStufe);
        if (einlauf.bescheid() == Rennbuch.Bescheid.EINGETRAGEN) {
            try {
                nachZiel.accept(fahrt.strecke);
            } catch (RuntimeException fehler) {
                protokoll.warning("Rennen: Tafel nach dem Ziel nicht erneuert - " + fehler);
            }
        }
        protokolliere(wer.getName(), einlauf);
        klinge(wer, Klang.ZIEL);
        sende(wer, zielzeilen(einlauf));
        if (!fahrt.regatta) {
            // Der Rueckweg [06.12.2026]: [Nochmal] und [Zurueck] - fuer DIESE Strecke und
            // eine Weile (rennen.rueckweg-minuten), nie als freier Teleport.
            rueckwege.put(fahrt.spieler, new Rueckweg(fahrt.strecke.schluessel(),
                    millis.getAsLong(), true));
            sende(wer, List.of(rueckwegZeile(buch.startgeld(fahrt.strecke))));
        }
    }

    /**
     * Die Strecke, die ein Spieler zuletzt beendet hat, wann - und ob als Wertungslauf:
     * {@code /rennen nochmal} wiederholt dieselbe Art und zahlt bei einer Wertung erneut.
     */
    private record Rueckweg(String strecke, long imZielMs, boolean wertung) {
    }

    /**
     * Die Zeile mit den zwei Klicktexten - die Befehle stehen hier, nie in der Sprachdatei.
     * Kostet [Nochmal] Startgeld (nach einem Wertungslauf), steht der Betrag darauf.
     */
    Component rueckwegZeile(long startgeld) {
        return Component.text("  ")
                .append((startgeld > 0L
                        ? sprache.eineZeile(RennSatz.RUECKWEG_NOCHMAL_WERTUNG,
                                Einsatz.von("betrag", sprache.betrag(startgeld)))
                        : sprache.eineZeile(RennSatz.RUECKWEG_NOCHMAL, Einsatz.keine()))
                        .clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand(
                                "/" + RennBefehle.ARGUMENT + " " + RennBefehle.NOCHMAL)))
                .append(Component.text(" "))
                .append(sprache.eineZeile(RennSatz.RUECKWEG_ZURUECK, Einsatz.keine())
                        .clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand(
                                "/" + RennBefehle.ARGUMENT + " " + RennBefehle.ZURUECK)));
    }

    /** Die Strecke des Rueckwegs - oder {@code null}, wenn keiner (mehr) gilt. */
    private Rennstrecke rueckweg(Player wer) {
        Rueckweg weg = rueckwege.get(wer.getUniqueId());
        if (weg == null || welt == null || !welt.equals(wer.getWorld())
                || millis.getAsLong() - weg.imZielMs() > buch.werte().rueckweg().toMillis()) {
            return null;
        }
        return buch.verzeichnis().mitNamen(weg.strecke());
    }

    /**
     * {@code /rennen nochmal}: dieselbe Strecke noch einmal - wer nicht im Start steht, kommt
     * erst dorthin. Nur fuer die zuletzt beendete Strecke, nur in ihrer Welt und nur eine
     * Weile nach dem Ziel.
     */
    List<Component> nochmal(Player wer) {
        Rennstrecke strecke = rueckweg(wer);
        if (strecke == null) {
            return satz(RennSatz.RUECKWEG_KEINER, Einsatz.keine());
        }
        Fahrt laufende = fahrten.get(wer.getUniqueId());
        if (laufende != null) {
            return satz(RennSatz.SCHON_UNTERWEGS, Einsatz.von("titel",
                    laufende.strecke.titel()));
        }
        Location ort = wer.getLocation();
        if (!strecke.imStart(ort.getBlockX(), ort.getBlockY(), ort.getBlockZ())) {
            wer.setFallDistance(0f);
            wer.teleport(werft.startplatz(welt, strecke));
        }
        return starte(wer, strecke, rueckwege.get(wer.getUniqueId()).wertung());
    }

    /**
     * Der Rennleiter an seiner Strecke [07.12.2026, O2]: Training und Wertungslauf aus dem
     * Menue stellen den Spieler zuerst an den Start - wie {@code /rennen zurueck}, nur fuer
     * die Strecke der Figur. Gestartet wird danach ueber den Befehl; leer heisst "steht".
     */
    List<Component> anDenStart(Player wer, String name) {
        Rennstrecke strecke = buch.verzeichnis().mitNamen(name);
        if (strecke == null) {
            return satz(RennSatz.UNBEKANNT, Einsatz.von("name", name));
        }
        if (welt == null) {
            return satz(RennSatz.WELT_FEHLT, Einsatz.keine());
        }
        Fahrt laufende = fahrten.get(wer.getUniqueId());
        if (laufende != null) {
            return satz(RennSatz.SCHON_UNTERWEGS, Einsatz.von("titel",
                    laufende.strecke.titel()));
        }
        Location ort = wer.getLocation();
        if (!welt.equals(wer.getWorld())) {
            // Aus einer anderen Welt: eine Reise wie jede andere, frei [08.12.2026, F3].
            wer.setFallDistance(0f);
            weltwechsel.fuehre(wer, werft.startplatz(welt, strecke), strecke.titel());
        } else if (!strecke.imStart(ort.getBlockX(), ort.getBlockY(), ort.getBlockZ())) {
            wer.setFallDistance(0f);
            wer.teleport(werft.startplatz(welt, strecke));
        }
        return List.of();
    }

    /** {@code /rennen zurueck}: an den Start der zuletzt beendeten Strecke - dieselben Grenzen. */
    List<Component> zumStart(Player wer) {
        Rennstrecke strecke = rueckweg(wer);
        if (strecke == null) {
            return satz(RennSatz.RUECKWEG_KEINER, Einsatz.keine());
        }
        Fahrt laufende = fahrten.get(wer.getUniqueId());
        if (laufende != null) {
            return satz(RennSatz.SCHON_UNTERWEGS, Einsatz.von("titel",
                    laufende.strecke.titel()));
        }
        wer.setFallDistance(0f);
        wer.teleport(werft.startplatz(welt, strecke));
        return satz(RennSatz.RUECKWEG_DA, Einsatz.von("titel", strecke.titel())
                .mit("name", strecke.schluessel()));
    }

    /** Was ein Spieler im Ziel liest - paketweit sichtbar fuer die Probe. */
    List<Component> zielzeilen(Rennbuch.Zieleinlauf einlauf) {
        String zeit = Rennzeit.text(einlauf.zeitMs());
        if (einlauf.bescheid() == Rennbuch.Bescheid.GESTOERT) {
            return satz(RennSatz.ZIEL_GESTOERT, Einsatz.von("zeit", zeit));
        }
        List<Component> zeilen = new ArrayList<>(satz(RennSatz.ZIEL,
                Einsatz.von("titel", einlauf.strecke().titel()).mit("zeit", zeit)));
        if (einlauf.vorher().isPresent()) {
            zeilen.addAll(einlauf.bestzeit()
                    ? satz(RennSatz.ZIEL_BESTZEIT, Einsatz.von("vorher",
                            Rennzeit.text(einlauf.vorher().get())))
                    : satz(RennSatz.ZIEL_KEINE_BESTZEIT, Einsatz.von("bestzeit",
                            Rennzeit.text(einlauf.vorher().get()))));
        }
        if (einlauf.platz() > 0) {
            zeilen.addAll(satz(RennSatz.ZIEL_PLATZ, Einsatz.von("platz", einlauf.platz())
                    .mit("fahrer", einlauf.fahrer())));
        }
        if (einlauf.mark() > 0L) {
            zeilen.addAll(satz(RennSatz.ZIEL_BELOHNUNG,
                    Einsatz.von("betrag", sprache.betrag(einlauf.mark()))));
        }
        einlauf.kosmetik().ifPresent(posten -> zeilen.addAll(freigeschaltet(posten)));
        return List.copyOf(zeilen);
    }

    /** Die Zeile einer freigeschalteten Kosmetik - auch fuer den Wochenpreis. */
    List<Component> freigeschaltet(String posten) {
        return satz(RennSatz.FREIGESCHALTET, Einsatz.von("name",
                sprache.wort(new Muenzname(posten), Einsatz.keine())).mit("posten", posten));
    }

    private void protokolliere(String name, Rennbuch.Zieleinlauf einlauf) {
        String strecke = einlauf.strecke().schluessel();
        if (einlauf.bescheid() == Rennbuch.Bescheid.GESTOERT) {
            protokoll.warning("Rennen " + strecke + ": Zieleinlauf von " + name + " ("
                    + einlauf.zeitMs() + " ms) nicht eingetragen - " + einlauf.stoerung()
                    .map(fehler -> fehler.getClass().getSimpleName() + ": "
                            + fehler.getMessage()).orElse("?"));
            return;
        }
        if (einlauf.erstesZiel()) {
            protokoll.info(name + " ist zum ersten Mal im Ziel von " + strecke + " ("
                    + Rennzeit.text(einlauf.zeitMs()) + "): " + einlauf.mark() + " Mark"
                    + einlauf.kosmetik().map(posten -> " + " + posten).orElse(""));
        }
        if (!einlauf.nichtVergeben().isEmpty()) {
            protokoll.warning("Rennen " + strecke + " fuer " + name + ": Die Kosmetik "
                    + einlauf.nichtVergeben() + " steht in rennen.belohnung, aber nicht (mehr)"
                    + " in muenzhaus.kosmetik.posten - nicht vergeben.");
        }
    }

    // --- Die uebrigen Tueren zum Abbruch -----------------------------------------------

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimAbsteigen(EntityDismountEvent ereignis) {
        if (!(ereignis.getEntity() instanceof Player wer)) {
            return;
        }
        Fahrt fahrt = fahrten.get(wer.getUniqueId());
        if (fahrt == null || fahrt.boot == null || fahrt.eigeneBewegung
                || !fahrt.boot.getUniqueId().equals(ereignis.getDismounted().getUniqueId())) {
            return;
        }
        brecheAb(fahrt, Abbruch.AUSGESTIEGEN);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimTeleport(PlayerTeleportEvent ereignis) {
        Fahrt fahrt = fahrten.get(ereignis.getPlayer().getUniqueId());
        if (fahrt == null || fahrt.eigeneBewegung) {
            return;
        }
        if (fahrt.ruecksetzung) {
            fahrt.ruecksetzung = false;
            return;
        }
        fahrt.fremderTeleport = true;
        brecheAb(fahrt, ereignis.getCause() == PlayerTeleportEvent.TeleportCause.DISMOUNT
                ? Abbruch.AUSGESTIEGEN : Abbruch.VERLASSEN);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimWeltwechsel(PlayerChangedWorldEvent ereignis) {
        Fahrt fahrt = fahrten.get(ereignis.getPlayer().getUniqueId());
        if (fahrt != null) {
            brecheAb(fahrt, Abbruch.VERLASSEN);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimTod(PlayerDeathEvent ereignis) {
        Fahrt fahrt = fahrten.get(ereignis.getEntity().getUniqueId());
        if (fahrt != null) {
            brecheAb(fahrt, Abbruch.VERLASSEN);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimAbmelden(PlayerQuitEvent ereignis) {
        hingewiesen.remove(ereignis.getPlayer().getUniqueId());
        rueckwege.remove(ereignis.getPlayer().getUniqueId());
        Fahrt fahrt = fahrten.get(ereignis.getPlayer().getUniqueId());
        if (fahrt != null) {
            beende(fahrt, Abbruch.STILL);
        }
    }

    /** Der Sog des Dreizacks beim Lauf - eine Abkuerzung durch die Luft. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimSog(org.bukkit.event.player.PlayerRiptideEvent ereignis) {
        brecheLaufAb(ereignis.getPlayer(), Abbruch.SCHWUNG);
    }

    /** Wer beim Lauf eine Windladung wirft, schleudert sich ueber die Strecke. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimWerfen(org.bukkit.event.entity.ProjectileLaunchEvent ereignis) {
        if (ereignis.getEntity() instanceof org.bukkit.entity.AbstractWindCharge ladung
                && ladung.getShooter() instanceof Player wer) {
            brecheLaufAb(wer, Abbruch.SCHWUNG);
        }
    }

    /**
     * Ein Stoss durch eine Explosion (Windladung, auch eines anderen) beim Lauf. Beim
     * Pferderennen nicht: Dort trifft der Stoss das Leihpferd, und den weisen die
     * Leihgaben ab - ein Dritter soll niemanden aus dem Rennen werfen koennen.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimStoss(io.papermc.paper.event.entity.EntityKnockbackEvent ereignis) {
        if (ereignis.getCause() == io.papermc.paper.event.entity.EntityKnockbackEvent
                .Cause.EXPLOSION && ereignis.getEntity() instanceof Player wer) {
            Fahrt fahrt = fahrten.get(wer.getUniqueId());
            if (fahrt != null && fahrt.strecke.art() != Rennstrecke.Art.PFERD) {
                brecheLaufAb(wer, Abbruch.SCHWUNG);
            }
        }
    }

    /**
     * Bricht einen LAUF, RINGFLUG oder ein PFERDERENNEN ab - im Boot gibt es weder Sog noch
     * Windladung, die zaehlten. Im Sattel wirft man eine Windladung und schleudert das
     * Leihpferd weit nach vorn [06.12.2026].
     */
    void brecheLaufAb(Player wer, Abbruch grund) {
        Fahrt fahrt = fahrten.get(wer.getUniqueId());
        if (fahrt != null && (fahrt.strecke.art() == Rennstrecke.Art.LAUF
                || fahrt.strecke.art() == Rennstrecke.Art.FLUG
                || fahrt.strecke.art() == Rennstrecke.Art.PFERD)) {
            brecheAb(fahrt, grund);
        }
    }

    /** Keine Rakete im Ringflug - reiner Gleitflug ist fair. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void beimRaketenschub(com.destroystokyo.paper.event.player.PlayerElytraBoostEvent
                                         ereignis) {
        Fahrt fahrt = fahrten.get(ereignis.getPlayer().getUniqueId());
        if (fahrt != null && fahrt.strecke.art() == Rennstrecke.Art.FLUG) {
            ereignis.setCancelled(true);
            ereignis.setShouldConsume(false);
        }
    }

    /** Wer mitten im Lauf den Spielmodus wechselt, hat die Strecke verlassen. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimSpielmodus(org.bukkit.event.player.PlayerGameModeChangeEvent ereignis) {
        Fahrt fahrt = fahrten.get(ereignis.getPlayer().getUniqueId());
        if (fahrt != null) {
            brecheAb(fahrt, Abbruch.VERLASSEN);
        }
    }

    /** Am Schiessstand: kein Schuss im Countdown; jeder Leihpfeil wird gemerkt. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void beimSchiessen(org.bukkit.event.entity.EntityShootBowEvent ereignis) {
        if (!(ereignis.getEntity() instanceof Player wer)) {
            return;
        }
        Fahrt fahrt = fahrten.get(wer.getUniqueId());
        if (fahrt == null || fahrt.strecke.art() != Rennstrecke.Art.SCHIESSEN) {
            return;
        }
        if (fahrt.lauf == null) {
            ereignis.setCancelled(true);
            return;
        }
        if (!amStand(fahrt, wer, wer.getLocation())) {
            ereignis.setCancelled(true);
            brecheAb(fahrt, Abbruch.STAND);
            return;
        }
        // Am Stand schiesst nur der Leihbogen [06.12.2026] - eine eigene Armbrust mit
        // Mehrfachschuss machte aus dem Leihpfeil drei zaehlende Pfeile.
        if (!Leihgaben.istLeihgabe(ereignis.getBow())) {
            ereignis.setCancelled(true);
            return;
        }
        fahrt.pfeile.add(ereignis.getProjectile());
    }

    /**
     * Ob der Schuetze im Stand steht - auf eigenen Fuessen. Als Passagier (Pferd, Boot) gibt
     * es keinen eigenen Schritt, und vom Pferd aus liesse sich jede Scheibe aus naechster
     * Naehe treffen; darum fragt auch der Zeitgeber [06.12.2026].
     */
    private boolean amStand(Fahrt fahrt, Player wer, Location ort) {
        return !wer.isInsideVehicle() && welt != null && welt.equals(ort.getWorld())
                && fahrt.strecke.imStart(ort.getBlockX(), ort.getBlockY(), ort.getBlockZ());
    }

    /** Ein Pfeil trifft - zaehlt er auf einer Scheibe dieses Schuetzen? */
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void beimTreffer(org.bukkit.event.entity.ProjectileHitEvent ereignis) {
        Block block = ereignis.getHitBlock();
        if (!(ereignis.getEntity().getShooter() instanceof Player wer)
                || !Leihgaben.istLeihgabe(ereignis.getEntity())) {
            return;
        }
        Fahrt fahrt = fahrten.get(wer.getUniqueId());
        if (fahrt == null || fahrt.lauf == null
                || fahrt.strecke.art() != Rennstrecke.Art.SCHIESSEN
                || !fahrt.pfeile.contains(ereignis.getEntity())) {
            return;
        }
        if (block == null) {
            // Ein Wesen getroffen statt einer Scheibe - bei den Klappscheiben ein Fehlschuss.
            fehlschuss(wer.getUniqueId());
            return;
        }
        int vorher = fahrt.lauf.toreGeschafft();
        treffer(wer.getUniqueId(), block.getX(), block.getY(), block.getZ());
        if (fahrt.lauf.toreGeschafft() == vorher) {
            // Kein zaehlender Treffer - kein Funke.
            return;
        }
        if (fahrten.containsKey(wer.getUniqueId())) {
            try {
                wer.spawnParticle(org.bukkit.Particle.HAPPY_VILLAGER,
                        block.getLocation().add(0.5, 0.5, 0.5), 12, 0.4, 0.4, 0.4);
            } catch (RuntimeException fehler) {
                // Ein Funke, der nicht spruehen will, haelt keinen Durchgang auf.
            }
        }
    }

    /**
     * Ein Treffer auf diesen Block - paketweit sichtbar, damit die Probe einen Durchgang
     * ohne Ereignis gehen kann.
     */
    void treffer(UUID schuetze, int x, int y, int z) {
        Fahrt fahrt = fahrten.get(schuetze);
        Player wer = spieler.apply(schuetze);
        if (fahrt == null || fahrt.lauf == null || wer == null) {
            return;
        }
        int scheibe = fahrt.strecke.scheibeAn(x, y, z);
        long jetzt = millis.getAsLong();
        if (schiessregel.klapp() && fahrt.strecke.art() == Rennstrecke.Art.SCHIESSEN) {
            // Klappscheiben: nur die leuchtende zaehlt; eine dunkle oder daneben kostet.
            if (scheibe < 0 || scheibe != fahrt.licht || jetzt >= fahrt.lichtBisMs) {
                strafe(fahrt, wer);
                return;
            }
        }
        switch (fahrt.lauf.treffer(scheibe, jetzt)) {
            case TOR -> {
                klinge(wer, Klang.TREFFER);
                if (fahrt.offen != null) {
                    fahrt.offen.clear(scheibe);
                    waehleLicht(fahrt, jetzt);
                }
            }
            case ZIEL -> imZiel(fahrt, wer);
            default -> {
                // Keine Scheibe oder schon getroffen.
            }
        }
    }

    /** Ein Pfeil ohne Block (ein Wesen getroffen) - paketweit sichtbar fuer die Probe. */
    void fehlschuss(UUID schuetze) {
        Fahrt fahrt = fahrten.get(schuetze);
        Player wer = spieler.apply(schuetze);
        if (fahrt == null || fahrt.lauf == null || wer == null || !schiessregel.klapp()
                || fahrt.strecke.art() != Rennstrecke.Art.SCHIESSEN) {
            return;
        }
        strafe(fahrt, wer);
    }

    /** Klappscheiben: die Strafzeit dazu und ein Hinweis im Handbalken. */
    private void strafe(Fahrt fahrt, Player wer) {
        if (fahrt.lauf.phase() != Rennlauf.Phase.LAEUFT) {
            return;
        }
        fahrt.strafeMs += schiessregel.strafeMs();
        zeigeHinweis(fahrt, RennSatz.HANDBALKEN_STRAFE,
                Einsatz.von("sekunden", sekunden(schiessregel.strafeMs())));
    }

    /**
     * Klappscheiben: eine zufaellige noch offene Scheibe leuchtet auf - moeglichst nicht
     * dieselbe wie eben. Paketweit sichtbar ueber {@link #licht(UUID)}.
     */
    private void waehleLicht(Fahrt fahrt, long jetzt) {
        int offene = fahrt.offen.cardinality();
        if (offene == 0) {
            fahrt.licht = -1;
            return;
        }
        int ausser = offene > 1 && fahrt.licht >= 0 && fahrt.offen.get(fahrt.licht)
                ? fahrt.licht : -1;
        int wahl = zufall.nextInt(ausser < 0 ? offene : offene - 1);
        int scheibe = fahrt.offen.nextSetBit(0);
        while (true) {
            if (scheibe != ausser) {
                if (wahl == 0) {
                    break;
                }
                wahl--;
            }
            scheibe = fahrt.offen.nextSetBit(scheibe + 1);
        }
        fahrt.licht = scheibe;
        fahrt.lichtBisMs = jetzt + schiessregel.fensterMs();
    }

    /** Die leuchtende Klappscheibe dieses Schuetzen - -1 keine. Fuer die Probe. */
    int licht(UUID schuetze) {
        Fahrt fahrt = fahrten.get(schuetze);
        return fahrt == null ? -1 : fahrt.licht;
    }

    /** Klappscheiben im Takt: abgelaufenes Fenster weiterschalten, die Scheibe leuchten. */
    private void leuchte(Fahrt fahrt, Player wer, long jetzt) {
        if (fahrt.offen == null || fahrt.lauf.phase() != Rennlauf.Phase.LAEUFT) {
            return;
        }
        if (fahrt.licht < 0 || jetzt >= fahrt.lichtBisMs) {
            waehleLicht(fahrt, jetzt);
        }
        if (fahrt.licht < 0) {
            return;
        }
        de.freimarken.kern.Quader bereich = fahrt.strecke.tore().get(fahrt.licht).bereich();
        try {
            // Nur der Schuetze sieht das Leuchten - kein Wesen, nichts aufzuraeumen.
            wer.spawnParticle(org.bukkit.Particle.END_ROD, new Location(welt,
                    bereich.vonX() + 0.5, bereich.vonY() + 0.5, bereich.vonZ() + 0.5),
                    4, 0.35, 0.35, 0.35, 0.0);
        } catch (RuntimeException fehler) {
            // Ein Funke, der nicht spruehen will, haelt keinen Durchgang auf.
        }
    }

    /** Millisekunden als ganze Sekunden fuer eine Meldung. */
    private static long sekunden(long ms) {
        return (ms + 999L) / 1_000L;
    }

    /** Kein Fallschaden waehrend eines Laufs - wer faellt, kommt zum Kontrollpunkt. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void beimSchaden(EntityDamageEvent ereignis) {
        if (!(ereignis.getEntity() instanceof Player wer)) {
            return;
        }
        Fahrt fahrt = fahrten.get(wer.getUniqueId());
        if (fahrt == null) {
            return;
        }
        if (ereignis.getCause() == EntityDamageEvent.DamageCause.FALL
                || (fahrt.strecke.art() == Rennstrecke.Art.FLUG && ereignis.getCause()
                        == EntityDamageEvent.DamageCause.FLY_INTO_WALL)) {
            ereignis.setCancelled(true);
        }
    }

    /** Ein Rennboot gehoert seinem Fahrer - niemand steigt dazu. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void beimEinsteigen(VehicleEnterEvent ereignis) {
        UUID fahrer = bootZuFahrer.get(ereignis.getVehicle().getUniqueId());
        if (fahrer != null && !fahrer.equals(ereignis.getEntered().getUniqueId())) {
            ereignis.setCancelled(true);
        }
    }

    /** Ein Rennboot zerbricht nicht - sonst endete die Fahrt an einem Steg. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void beimBootschaden(VehicleDamageEvent ereignis) {
        if (bootZuFahrer.containsKey(ereignis.getVehicle().getUniqueId())) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void beimBootbruch(VehicleDestroyEvent ereignis) {
        if (bootZuFahrer.containsKey(ereignis.getVehicle().getUniqueId())) {
            ereignis.setCancelled(true);
        }
    }

    /**
     * Ein Schild oder Knopf im Startbereich startet das Zeitfahren - derselbe Weg wie der
     * Befehl und mit DEMSELBEN Recht. Abgebrochen wird der Klick, damit kein Schutz danach
     * eine Absage in den Handbalken schreibt; {@code ignoreCancelled = false}, denn Altfurt
     * ist geschuetzt, und gestartet wird trotzdem.
     */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void beimKlicken(PlayerInteractEvent ereignis) {
        if (ereignis.getAction() != Action.RIGHT_CLICK_BLOCK
                || ereignis.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Block block = ereignis.getClickedBlock();
        if (block == null || welt == null || !welt.equals(block.getWorld())) {
            return;
        }
        Rennstrecke strecke = buch.verzeichnis().startAm(block.getX(), block.getY(),
                block.getZ());
        if (strecke == null || !startknopf.test(block)) {
            return;
        }
        ereignis.setCancelled(true);
        Player wer = ereignis.getPlayer();
        if (!wer.hasPermission(RennBefehle.RECHT)) {
            return;
        }
        sende(wer, starte(wer, strecke, null));
    }

    /**
     * Wer einen Startbereich betritt, liest, wie man startet - beim Betreten, und danach eine
     * Minute lang nicht wieder: Wer auf dem Anleger hin und her geht, soll nicht jedes Mal
     * dieselbe Zeile lesen.
     */
    private void weiseHin(Player wer, Location von, Location zu) {
        Rennstrecke strecke = buch.verzeichnis().startBetreten(von.getBlockX(),
                von.getBlockY(), von.getBlockZ(), zu.getBlockX(), zu.getBlockY(),
                zu.getBlockZ());
        if (strecke == null || !wer.hasPermission(RennBefehle.RECHT)) {
            return;
        }
        long jetzt = millis.getAsLong();
        Long zuletzt = hingewiesen.get(wer.getUniqueId());
        if (zuletzt != null && jetzt - zuletzt < HINWEIS_PAUSE_MS) {
            return;
        }
        hingewiesen.put(wer.getUniqueId(), jetzt);
        sende(wer, satz(RennSatz.HINWEIS_START, Einsatz.von("titel", strecke.titel())
                .mit("name", strecke.schluessel())));
    }

    // --- Der Zeitgeber --------------------------------------------------------------

    private void starteTakt() {
        if (stoppe == null) {
            stoppe = taktquelle.stelle(this::schlag, TAKT_TICKS);
        }
    }

    private void stoppeTakt() {
        if (stoppe != null) {
            stoppe.run();
            stoppe = null;
        }
    }

    /**
     * Ein Schlag des Zeitgebers. Faengt alles: Eine Ausnahme beendete sonst den Zeitgeber, und
     * jede laufende Fahrt bliebe ohne Handbalken und ohne Zeitlimit stehen.
     */
    void schlag() {
        try {
            long jetzt = millis.getAsLong();
            for (Fahrt fahrt : List.copyOf(fahrten.values())) {
                pruefe(fahrt, jetzt);
            }
            if (regatta != null) {
                fuehreRegatta(jetzt, uhr.instant());
            }
            if (fahrten.isEmpty() && regatta == null) {
                stoppeTakt();
            }
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Die Rennleitung ist in einen Fehler gelaufen ("
                    + fehler.getClass().getSimpleName() + ") - der Zeitgeber laeuft weiter.",
                    fehler);
        }
    }

    private void pruefe(Fahrt fahrt, long jetzt) {
        Player wer = spieler.apply(fahrt.spieler);
        if (wer == null) {
            beende(fahrt, Abbruch.STILL);
            return;
        }
        if (fahrt.strecke.art() == Rennstrecke.Art.SCHIESSEN
                && !amStand(fahrt, wer, wer.getLocation())) {
            // Auch im Countdown, und ohne Schritt: Wer aufsteigt oder geritten wird,
            // schickt kein PlayerMoveEvent.
            brecheAb(fahrt, Abbruch.STAND);
            return;
        }
        if (fahrt.lauf == null && fahrt.strecke.art() == Rennstrecke.Art.SCHIESSEN) {
            zaehleHerunter(fahrt, wer, jetzt);
            return;
        }
        if (fahrt.lauf == null) {
            // Im Countdown zeigt die Regatta den Handbalken.
            return;
        }
        if (!fahrt.regatta && jetzt - fahrt.begonnenMs > buch.werte().zeitlimit().toMillis()) {
            brecheAb(fahrt, Abbruch.ZEITLIMIT);
            return;
        }
        if (fahrt.strecke.art() == Rennstrecke.Art.LAUF && (wer.isFlying() || wer.isGliding())) {
            brecheAb(fahrt, Abbruch.FLIEGEN);
            return;
        }
        if (fahrt.strecke.art() == Rennstrecke.Art.FLUG && wer.isFlying()) {
            brecheAb(fahrt, Abbruch.FLIEGEN);
            return;
        }
        if (fahrt.strecke.art() == Rennstrecke.Art.FLUG && wer.isInsideVehicle()) {
            // Als Passagier gibt es keinen Gleitflug und kein PlayerMoveEvent - das ist eine
            // Landung [06.12.2026].
            brecheAb(fahrt, Abbruch.GELANDET);
            return;
        }
        if (fahrt.strecke.art() == Rennstrecke.Art.FLUG) {
            // Nach einer Ruecksetzung gleitet er im naechsten Takt weiter; dann der Aufwind.
            if (fahrt.neuGleiten) {
                gleiteWeiter(fahrt, wer);
            }
            aufwind(fahrt, wer);
        }
        if (fahrt.strecke.art() == Rennstrecke.Art.PFERD && fahrt.boot != null) {
            // Ein Reiter schickt keine eigenen Schritte - der Zeitgeber fragt das Pferd.
            Location hier = fahrt.boot.getLocation();
            if (fahrt.zuletzt != null) {
                schritt(fahrt, wer, fahrt.zuletzt, hier);
                if (fahrten.get(fahrt.spieler) != fahrt) {
                    return;
                }
            }
            fahrt.zuletzt = hier;
        }
        if (fahrt.offen != null) {
            leuchte(fahrt, wer, jetzt);
        }
        if (fahrt.hinweis != null && jetzt < fahrt.hinweisBisMs) {
            zeige(wer, fahrt.hinweis);
            return;
        }
        fahrt.hinweis = null;
        zeige(wer, handbalken(fahrt, jetzt));
    }

    /** Der Countdown am Schiessstand - dann LOS, und die Zeit laeuft. */
    private void zaehleHerunter(Fahrt fahrt, Player wer, long jetzt) {
        long rest = fahrt.countdownBisMs - jetzt;
        if (rest > 0L) {
            long sekunden = (rest + 999L) / 1_000L;
            if (sekunden != fahrt.letzteSekunde) {
                fahrt.letzteSekunde = sekunden;
                zeige(wer, sprache.eineZeile(RennSatz.REGATTA_COUNTDOWN,
                        Einsatz.von("sekunden", sekunden)));
                klinge(wer, Klang.COUNTDOWN);
            }
            return;
        }
        fahrt.lauf = Rennlauf.schiessen(fahrt.strecke, jetzt);
        if (schiessregel.klapp()) {
            fahrt.offen = new java.util.BitSet(fahrt.strecke.anzahlTore());
            fahrt.offen.set(0, fahrt.strecke.anzahlTore());
            waehleLicht(fahrt, jetzt);
        }
        zeigeHinweis(fahrt, RennSatz.REGATTA_LOS, Einsatz.keine());
        klinge(wer, Klang.LOS);
    }

    /** Der Handbalken einer Fahrt - paketweit sichtbar fuer die Probe. */
    Component handbalken(UUID wer, long jetzt) {
        Fahrt fahrt = fahrten.get(wer);
        return fahrt == null || fahrt.lauf == null ? Component.empty()
                : handbalken(fahrt, jetzt);
    }

    private Component handbalken(Fahrt fahrt, long jetzt) {
        Rennlauf lauf = fahrt.lauf;
        Einsatz titel = Einsatz.von("titel", fahrt.strecke.titel());
        if (lauf.phase() == Rennlauf.Phase.BEREIT) {
            return sprache.eineZeile(RennSatz.HANDBALKEN_BEREIT, titel);
        }
        Einsatz werte = titel.mit("zeit", Rennzeit.text(lauf.zeit(jetzt) + fahrt.strafeMs))
                .mit("tor", lauf.toreGeschafft()).mit("tore", fahrt.strecke.anzahlTore());
        if (fahrt.strecke.art() == Rennstrecke.Art.LAUF && fahrt.strecke.anzahlTore() == 0) {
            return sprache.eineZeile(RennSatz.HANDBALKEN_IRRGARTEN, werte);
        }
        if (fahrt.offen != null) {
            return sprache.eineZeile(RennSatz.HANDBALKEN_KLAPP,
                    werte.mit("strafe", sekunden(fahrt.strafeMs)));
        }
        return switch (fahrt.strecke.art()) {
            case LAUF -> sprache.eineZeile(RennSatz.HANDBALKEN_LAUF,
                    werte.mit("abschnitt", lauf.abschnitt()));
            case FLUG -> sprache.eineZeile(RennSatz.HANDBALKEN_FLUG,
                    werte.mit("schuebe", (long) fahrt.schuebe));
            case SCHIESSEN -> sprache.eineZeile(RennSatz.HANDBALKEN_SCHIESSEN, werte);
            case BOOT, PFERD -> sprache.eineZeile(RennSatz.HANDBALKEN_BOOT, werte);
        };
    }

    private void zeigeHinweis(Fahrt fahrt, RennSatz satz, Einsatz werte) {
        fahrt.hinweis = sprache.eineZeile(satz, werte);
        fahrt.hinweisBisMs = millis.getAsLong() + HINWEIS_MS;
        Player wer = spieler.apply(fahrt.spieler);
        if (wer != null) {
            zeige(wer, fahrt.hinweis);
        }
    }

    // --- Das geplante Bootsrennen ----------------------------------------------------

    /**
     * Uebernimmt ein geplantes Rennen, dessen Anmeldung offen ist oder das laeuft - aus dem
     * Spielzeittakt. Ein abgerechnetes wird nicht noch einmal gefuehrt.
     */
    void bereite(Rennplan.Regatta naechstes) {
        if (welt == null || naechstes.schluessel().equals(erledigt) || (regatta != null
                && regatta.regatta.schluessel().equals(naechstes.schluessel()))) {
            return;
        }
        if (regatta != null && regatta.gestartet) {
            // Das laufende Rennen wird zu Ende gefahren; das naechste kommt im naechsten Takt.
            return;
        }
        Optional<Rennstrecke> strecke = regatten.strecke();
        try {
            if (strecke.isEmpty() || regatten.abgerechnet(naechstes)) {
                return;
            }
        } catch (RuntimeException fehler) {
            // Der naechste Takt fragt erneut.
            return;
        }
        regatta = new Regattalauf(naechstes, strecke.get());
        starteTakt();
    }

    /** Ob die Strecke gerade einem geplanten Rennen gehoert - kurz davor und waehrenddessen. */
    private boolean regattaBelegt(Rennstrecke strecke) {
        if (regatta == null || !regatta.strecke.schluessel().equals(strecke.schluessel())) {
            return false;
        }
        return regatta.gestartet || !uhr.instant().isBefore(
                regatta.regatta.beginn().minusMillis(SPERRE_VOR_REGATTA_MS));
    }

    private void fuehreRegatta(long jetztMs, Instant jetzt) {
        Regattalauf lauf = regatta;
        if (!lauf.gestartet) {
            if (!jetzt.isBefore(lauf.regatta.ende())) {
                // Nie gestartet und schon vorbei - die Nachlese erstattet.
                erledige(lauf);
                return;
            }
            if (!jetzt.isBefore(lauf.regatta.beginn())) {
                starteRegatta(lauf, jetztMs);
            }
            return;
        }
        if (!lauf.los) {
            long rest = lauf.countdownBisMs - jetztMs;
            if (rest > 0L) {
                long sekunden = (rest + 999L) / 1_000L;
                if (sekunden != lauf.letzteSekunde) {
                    lauf.letzteSekunde = sekunden;
                    for (Fahrt fahrt : starterFahrten(lauf)) {
                        Player wer = spieler.apply(fahrt.spieler);
                        if (wer != null) {
                            zeige(wer, sprache.eineZeile(RennSatz.REGATTA_COUNTDOWN,
                                    Einsatz.von("sekunden", sekunden)));
                            klinge(wer, Klang.COUNTDOWN);
                        }
                    }
                }
                return;
            }
            lauf.los = true;
            for (Fahrt fahrt : starterFahrten(lauf)) {
                // DIESELBE Uhr wie beim Zeitfahren: Sie laeuft erst, wenn DIESES Boot den
                // Start verlaesst - die Liegeplaetze liegen verschieden weit von der Linie.
                fahrt.lauf = Rennlauf.zeitfahren(lauf.strecke);
                zeigeHinweis(fahrt, RennSatz.REGATTA_LOS, Einsatz.keine());
                Player wer = spieler.apply(fahrt.spieler);
                if (wer != null) {
                    klinge(wer, Klang.LOS);
                }
            }
            return;
        }
        if (starterFahrten(lauf).isEmpty() || !jetzt.isBefore(lauf.regatta.ende())) {
            beendeRegatta(lauf);
        }
    }

    private List<Fahrt> starterFahrten(Regattalauf lauf) {
        List<Fahrt> unterwegs = new ArrayList<>();
        for (Fahrt fahrt : fahrten.values()) {
            if (fahrt.regatta && lauf.starter.contains(fahrt.spieler)) {
                unterwegs.add(fahrt);
            }
        }
        return unterwegs;
    }

    /** Das Startsignal: wer angemeldet und da ist, kommt ins Boot - oder das Rennen faellt aus. */
    private void starteRegatta(Regattalauf lauf, long jetztMs) {
        lauf.gestartet = true;
        List<Rennablage.Anmeldung> angemeldet;
        try {
            angemeldet = regatten.anmeldungen(lauf.regatta);
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Bootsrennen " + lauf.regatta.schluessel() + ":"
                    + " Anmeldungen nicht lesbar - es faellt aus, die Nachlese erstattet.",
                    fehler);
            erledige(lauf);
            return;
        }
        if (angemeldet.isEmpty()) {
            // Niemand wollte - nichts zu erstatten und nichts anzusagen.
            protokoll.info("Bootsrennen " + lauf.regatta.schluessel() + ": niemand"
                    + " angemeldet.");
            erledige(lauf);
            return;
        }
        List<Player> da = new ArrayList<>();
        for (Rennablage.Anmeldung anmeldung : angemeldet) {
            Player wer = spieler.apply(anmeldung.spieler());
            if (wer != null && !wer.isDead()) {
                da.add(wer);
            }
        }
        if (da.size() < regatten.plan().mindestens()) {
            sageAb(lauf, da.size() + " von " + angemeldet.size() + " Angemeldeten da");
            return;
        }
        // ERST JETZT, nach der Ausfallpruefung: Wer auf DIESER Strecke im Zeitfahren ist,
        // macht den Liegeplaetzen Platz. Faellt das Rennen aus, faehrt er weiter.
        for (Fahrt fahrt : List.copyOf(fahrten.values())) {
            if (!fahrt.regatta && fahrt.strecke.schluessel().equals(lauf.strecke.schluessel())) {
                beende(fahrt, Abbruch.STILL);
                bringeAnLand(fahrt);
                Player wer = spieler.apply(fahrt.spieler);
                if (wer != null) {
                    sende(wer, satz(RennSatz.REGATTA_BELEGT,
                            Einsatz.von("titel", lauf.strecke.titel())));
                }
                erstatteLaufendem(fahrt);
            }
        }
        // Die Liegeplaetze werden AUSGELOST - wer sich zuerst anmeldet, liegt nicht vorn.
        java.util.Collections.shuffle(da, zufall);
        int platz = 0;
        List<Player> ohneBoot = new ArrayList<>();
        for (Player wer : da) {
            Fahrt laufende = fahrten.get(wer.getUniqueId());
            if (laufende != null) {
                beende(laufende, Abbruch.STILL);
                erstatteLaufendem(laufende);
            }
            if (platz >= lauf.strecke.boote().size()) {
                ohneBoot.add(wer);
                continue;
            }
            Fahrt fahrt = new Fahrt(wer.getUniqueId(), lauf.strecke, true, wer.getLocation(),
                    jetztMs);
            fahrt.eigeneBewegung = true;
            boolean sitzt = setzeInsBoot(fahrt, wer, platz);
            fahrt.eigeneBewegung = false;
            if (!sitzt) {
                ohneBoot.add(wer);
                continue;
            }
            platz++;
            fahrten.put(fahrt.spieler, fahrt);
            lauf.starter.add(fahrt.spieler);
        }
        // Wer kein Boot bekam, faehrt nicht mit - sein Startgeld geht zurueck.
        for (Player wer : ohneBoot) {
            Regattabuch.Entscheid zurueck = regatten.gibZurueck(lauf.regatta,
                    wer.getUniqueId());
            protokoll.warning("Bootsrennen " + lauf.regatta.schluessel() + ": kein Boot fuer "
                    + wer.getName() + " - " + zurueck.bescheid());
            sende(wer, satz(RennSatz.REGATTA_KEIN_BOOT, Einsatz.von("betrag",
                    sprache.betrag(zurueck.erstattet().getOrDefault(wer.getUniqueId(), 0L)))));
        }
        if (lauf.starter.size() < regatten.plan().mindestens()) {
            // Nach dem Einsetzen zaehlt, wer WIRKLICH im Boot sitzt.
            for (Fahrt fahrt : starterFahrten(lauf)) {
                beende(fahrt, Abbruch.STILL);
                bringeAnLand(fahrt);
            }
            sageAb(lauf, lauf.starter.size() + " im Boot");
            return;
        }
        for (Fahrt fahrt : starterFahrten(lauf)) {
            Player wer = spieler.apply(fahrt.spieler);
            if (wer != null) {
                sende(wer, satz(RennSatz.REGATTA_AUFRUF, Einsatz.von("titel",
                        lauf.strecke.titel()).mit("sekunden",
                        regatten.plan().countdownSekunden())));
            }
        }
        lauf.countdownBisMs = jetztMs + regatten.plan().countdownSekunden() * 1_000L;
        protokoll.info("Bootsrennen " + lauf.regatta.schluessel() + ": " + lauf.starter.size()
                + " Starter in den Booten, Countdown " + regatten.plan().countdownSekunden()
                + " s.");
    }

    /** Zu wenige Starter: absagen ueber den EINEN Weg, der erstattet. */
    private void sageAb(Regattalauf lauf, String warum) {
        Regattabuch.Entscheid entscheid = regatten.erstatte(lauf.regatta);
        protokoll.info("Bootsrennen " + lauf.regatta.schluessel() + " faellt aus: " + warum
                + ", gebraucht " + regatten.plan().mindestens() + " - "
                + entscheid.bescheid());
        sendeAnAlle(satz(RennSatz.REGATTA_ABGESAGT, Einsatz.von("titel",
                lauf.strecke.titel()).mit("mindestens", regatten.plan().mindestens())));
        meldeErstattung(entscheid);
        erledige(lauf);
    }

    /**
     * Wer ein abgerechnetes Bootsrennen im Ziel beendet hat [J44] - der Verdienst-Haken
     * (Ereignis bootsrennen). Ohne Haken (Proben): niemand verdient.
     */
    private volatile java.util.function.BiConsumer<UUID, Player> rennlohn = (wer, da) -> { };

    /** Setzt den Verdienst-Haken fuer Bootsrennen [J44] - einmal beim Start. */
    void gibRennlohn(java.util.function.BiConsumer<UUID, Player> haken) {
        rennlohn = haken == null ? (wer, da) -> { } : haken;
    }

    /** Ende des Rennens: wer noch faehrt, scheidet aus; dann wird abgerechnet. */
    private void beendeRegatta(Regattalauf lauf) {
        for (Fahrt fahrt : starterFahrten(lauf)) {
            brecheAb(fahrt, Abbruch.ZEITLIMIT);
        }
        erledige(lauf);
        // Platziert wird nach der ZEIT, nicht nach der Reihenfolge im Ziel: Jedes Boot hat
        // seine Uhr ab der Startlinie. Bei gleicher Zeit zaehlt, wer zuerst im Ziel war.
        List<UUID> nachZeit = new ArrayList<>(lauf.ziel);
        nachZeit.sort(java.util.Comparator.comparingLong(
                wer -> lauf.zeiten.getOrDefault(wer, Long.MAX_VALUE)));
        Regattabuch.Entscheid entscheid = regatten.rechneAb(lauf.regatta, nachZeit);
        StringBuilder zeile = new StringBuilder("Bootsrennen " + lauf.regatta.schluessel()
                + ": " + entscheid.bescheid() + ", Topf " + entscheid.topf() + " Mark");
        entscheid.gewinner().forEach(gewinner -> zeile.append(" - ").append(gewinner.platz())
                .append(". ").append(gewinner.spieler()).append(" (")
                .append(gewinner.preis()).append(" Mark)"));
        protokoll.info(zeile.toString());
        switch (entscheid.bescheid()) {
            case ABGERECHNET -> {
                List<Component> zeilen = new ArrayList<>(satz(RennSatz.REGATTA_ERGEBNIS,
                        Einsatz.von("titel", lauf.strecke.titel())
                                .mit("topf", sprache.betrag(entscheid.topf()))));
                for (Regattabuch.Gewinner gewinner : entscheid.gewinner()) {
                    zeilen.addAll(satz(RennSatz.REGATTA_PLATZ, Einsatz.von("platz",
                                    gewinner.platz()).mit("name", namen.von(gewinner.spieler()))
                            .mit("zeit", Rennzeit.text(lauf.zeiten.getOrDefault(
                                    gewinner.spieler(), 0L)))
                            .mit("preis", sprache.betrag(gewinner.preis()))));
                }
                sendeAnAlle(zeilen);
                for (Regattabuch.Gewinner gewinner : entscheid.gewinner()) {
                    Player wer = spieler.apply(gewinner.spieler());
                    if (wer != null && gewinner.preis() > 0L) {
                        sende(wer, satz(RennSatz.REGATTA_GEWONNEN, Einsatz.von("platz",
                                gewinner.platz()).mit("preis",
                                        sprache.betrag(gewinner.preis()))));
                    }
                }
                // Verdienst-Ereignis bootsrennen [J44]: JEDER im Ziel, nicht nur die
                // Plaetze mit Preis - nur bei ABGERECHNET (ein ausgefallenes Rennen
                // erstattet und zahlt keinen Lohn). Einmal je Rennen: Die Abrechnung
                // laeuft genau einmal (Regattabuch-Riegel).
                for (UUID imZielGewesen : nachZeit) {
                    rennlohn.accept(imZielGewesen, spieler.apply(imZielGewesen));
                }
            }
            case ERSTATTET -> {
                sendeAnAlle(satz(RennSatz.REGATTA_NIEMAND, Einsatz.von("titel",
                        lauf.strecke.titel())));
                meldeErstattung(entscheid);
            }
            default -> protokoll.warning("Bootsrennen " + lauf.regatta.schluessel()
                    + " nicht abgerechnet (" + entscheid.bescheid() + ") - die Nachlese"
                    + " erstattet, wenn es offen bleibt.");
        }
    }

    /** Das Rennen ist durch - die Leitung fuehrt es nicht noch einmal. */
    private void erledige(Regattalauf lauf) {
        erledigt = lauf.regatta.schluessel();
        regatta = null;
    }

    /** Jedem Erstatteten, der da ist, seine Zeile - mit dem Betrag, den er zurueckbekam. */
    void meldeErstattung(Regattabuch.Entscheid entscheid) {
        if (entscheid.bescheid() != Regattabuch.Bescheid.ERSTATTET) {
            return;
        }
        entscheid.erstattet().forEach((wer, betrag) -> {
            Player da = spieler.apply(wer);
            if (da != null && betrag > 0L) {
                sende(da, satz(RennSatz.REGATTA_ERSTATTET, Einsatz.von("betrag",
                        sprache.betrag(betrag))));
            }
        });
    }

    // --- Klang und Senden -----------------------------------------------------------

    private void klinge(Player wer, Klang art) {
        try {
            klang.accept(wer, art);
        } catch (RuntimeException fehler) {
            // Ein Klang, der nicht spielt, haelt kein Rennen auf.
        }
    }

    /** Die echten Klaenge - nur im Betrieb, {@link Sound} gibt es ohne Server nicht. */
    static void spieleKlang(Player wer, Klang art) {
        Location bei = wer.getLocation();
        switch (art) {
            case TOR -> wer.playSound(bei, Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 1.6f);
            case ZIEL -> wer.playSound(bei, Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
            case ABSTURZ -> wer.playSound(bei, Sound.BLOCK_NOTE_BLOCK_BASS, 1.0f, 0.7f);
            case COUNTDOWN -> wer.playSound(bei, Sound.BLOCK_NOTE_BLOCK_HAT, 1.0f, 1.0f);
            case LOS -> wer.playSound(bei, Sound.BLOCK_NOTE_BLOCK_BELL, 1.0f, 1.4f);
            case TREFFER -> wer.playSound(bei, Sound.BLOCK_NOTE_BLOCK_CHIME, 1.0f, 1.5f);
            case SCHUB -> wer.playSound(bei, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 1.0f, 1.0f);
        }
    }

    /** Ob ein Block ein Startschild oder Startknopf ist - nur im Betrieb. */
    static boolean istStartknopf(Block block) {
        return org.bukkit.Tag.BUTTONS.isTagged(block.getType())
                || org.bukkit.Tag.ALL_SIGNS.isTagged(block.getType());
    }

    private List<Component> satz(RennSatz satz, Einsatz werte) {
        return sprache.bau(satz, 1L, werte);
    }

    private void sendeAnAlle(List<Component> zeilen) {
        for (Player wer : alle.get()) {
            sende(wer, zeilen);
        }
    }

    /** Die EINE Sendestelle des Handbalkens dieser Klasse. */
    private static void zeige(Player wer, Component zeile) {
        wer.sendActionBar(zeile);
    }

    /** Die EINE Sendestelle der Chatzeilen dieser Klasse. */
    private static void sende(Player wer, List<Component> zeilen) {
        zeilen.forEach(wer::sendMessage);
    }

    /** Nur fuer die Probe: ein Wesen, das als Rennboot gilt. */
    boolean istRennboot(Entity wesen) {
        return bootZuFahrer.containsKey(wesen.getUniqueId());
    }
}
