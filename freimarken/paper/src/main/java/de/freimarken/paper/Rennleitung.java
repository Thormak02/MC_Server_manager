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
        TOR, ZIEL, ABSTURZ, COUNTDOWN, LOS, TREFFER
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
        int abschnitt;
        Component hinweis;
        long hinweisBisMs;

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
    private Regattalauf regatta;

    /**
     * Das zuletzt erledigte geplante Rennen - gelaufen, ausgefallen oder ohne Anmeldung.
     * Fluechtig: Ein abgerechnetes erkennt nach einem Neustart die Ablage; ein Rennen ohne
     * Anmeldung hat dort keine Zeile und soll trotzdem nicht in jedem Takt neu ausfallen.
     */
    private String erledigt;
    private Runnable stoppe;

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
        return starte(wer, strecke);
    }

    private List<Component> starte(Player wer, Rennstrecke strecke) {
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
        long jetzt = millis.getAsLong();
        Fahrt fahrt = new Fahrt(wer.getUniqueId(), strecke, false, ort, jetzt);
        if (strecke.art().mitPlaetzen()) {
            int platz = freierLiegeplatz(strecke);
            if (platz < 0 || !setzeInsBoot(fahrt, wer, platz)) {
                return satz(RennSatz.KEIN_PLATZ, titel);
            }
        }
        if (strecke.art() == Rennstrecke.Art.SCHIESSEN) {
            // Erst der Countdown, dann laeuft die Zeit - der Lauf entsteht beim LOS.
            fahrt.countdownBisMs = jetzt + COUNTDOWN_SCHIESSEN_MS;
        } else {
            fahrt.lauf = Rennlauf.zeitfahren(strecke);
            fahrt.abschnitt = fahrt.lauf.abschnitt();
        }
        fahrten.put(fahrt.spieler, fahrt);
        if (strecke.art() == Rennstrecke.Art.FLUG) {
            leihgaben.gibElytra(wer);
        } else if (strecke.art() == Rennstrecke.Art.SCHIESSEN) {
            leihgaben.gibBogen(wer);
        }
        starteTakt();
        RennSatz bereit = switch (strecke.art()) {
            case BOOT -> RennSatz.BEREIT_BOOT;
            case LAUF -> RennSatz.BEREIT_LAUF;
            case PFERD -> RennSatz.BEREIT_PFERD;
            case FLUG -> RennSatz.BEREIT_FLUG;
            case SCHIESSEN -> RennSatz.BEREIT_SCHIESSEN;
        };
        return satz(bereit, titel.mit("tore", strecke.anzahlTore()));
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
        Entity boot;
        try {
            boot = fahrt.strecke.art() == Rennstrecke.Art.PFERD
                    ? werft.pferd(welt, fahrt.strecke.boote().get(platz), wer,
                            buch.werte().pferd())
                    : werft.setze(welt, fahrt.strecke.boote().get(platz), wer);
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
            fliege(fahrt, wer, ereignis.getFrom(), zu);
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
     */
    private void fliege(Fahrt fahrt, Player wer, Location von, Location zu) {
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
            brecheAb(fahrt, Abbruch.GELANDET);
        }
    }

    /**
     * Ob der Flieger auf dem Boden steht. {@code isOnGround} meldet sein SPIEL (am Spieler
     * ist auch die Fassung an {@link Entity} dieselbe Methode) - ein veraendertes meldet
     * dauerhaft "in der Luft" und liefe ueber den Boden, ohne je zu landen. Darum zaehlt
     * dazu, was der Server selbst sieht: Klettern (Leiter, Ranke - dort gleitet niemand) und
     * ein fester Block unmittelbar unter den Fuessen.
     */
    private static boolean amBoden(Player wer, Location hier) {
        Block darunter = hier.getWorld() == null ? null : hier.getWorld().getBlockAt(
                hier.getBlockX(), (int) Math.floor(hier.getY() - 0.05), hier.getBlockZ());
        return amBoden(wer.isOnGround(), wer.isClimbing(),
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
        Rennlauf.Ereignis ereignis = fahrt.lauf.schritt(von.getX(), von.getY(), von.getZ(),
                zu.getX(), zu.getY(), zu.getZ(), millis.getAsLong());
        switch (ereignis) {
            case NICHTS, GESTARTET -> {
                // Der Handbalken zeigt es im naechsten Schlag.
            }
            case TOR -> {
                klinge(wer, Klang.TOR);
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

    /** Im Ziel: austragen, Boot weg, eintragen und melden. */
    private void imZiel(Fahrt fahrt, Player wer) {
        long zeit = fahrt.lauf.zeit(millis.getAsLong());
        trageAus(fahrt);
        bringeAnLand(fahrt);
        if (fahrt.regatta && regatta != null && regatta.starter.contains(fahrt.spieler)) {
            regatta.ziel.add(fahrt.spieler);
            regatta.zeiten.put(fahrt.spieler, zeit);
        }
        Rennbuch.Zieleinlauf einlauf = buch.ziel(fahrt.spieler, fahrt.strecke, zeit);
        protokolliere(wer.getName(), einlauf);
        klinge(wer, Klang.ZIEL);
        sende(wer, zielzeilen(einlauf));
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
        if (block == null || !(ereignis.getEntity().getShooter() instanceof Player wer)
                || !Leihgaben.istLeihgabe(ereignis.getEntity())) {
            return;
        }
        Fahrt fahrt = fahrten.get(wer.getUniqueId());
        if (fahrt == null || fahrt.lauf == null
                || fahrt.strecke.art() != Rennstrecke.Art.SCHIESSEN
                || !fahrt.pfeile.contains(ereignis.getEntity())) {
            return;
        }
        treffer(wer.getUniqueId(), block.getX(), block.getY(), block.getZ());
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
        switch (fahrt.lauf.treffer(scheibe, millis.getAsLong())) {
            case TOR -> klinge(wer, Klang.TREFFER);
            case ZIEL -> imZiel(fahrt, wer);
            default -> {
                // Keine Scheibe oder schon getroffen.
            }
        }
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
        sende(wer, starte(wer, strecke));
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
        Einsatz werte = titel.mit("zeit", Rennzeit.text(lauf.zeit(jetzt)))
                .mit("tor", lauf.toreGeschafft()).mit("tore", fahrt.strecke.anzahlTore());
        return switch (fahrt.strecke.art()) {
            case LAUF -> sprache.eineZeile(RennSatz.HANDBALKEN_LAUF,
                    werte.mit("abschnitt", lauf.abschnitt()));
            case FLUG -> sprache.eineZeile(RennSatz.HANDBALKEN_FLUG, werte);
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
