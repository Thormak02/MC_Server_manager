package de.freimarken.paper;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
import org.bukkit.entity.Entity;
import org.bukkit.entity.Horse;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityBreedEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.EntityEnterLoveModeEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.EntityPortalEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.PlayerLeashEntityEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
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
 * <p>Diese Klasse sendet nichts - sie weist ab, traegt aus und raeumt.
 */
final class Begleiterwache implements Listener {

    /** Die Marke jedes gerufenen Begleiters - Wert {@code besitzer:generation}. */
    static final NamespacedKey MARKE = new NamespacedKey("freimarken", "begleiter");

    /** Warum ein Begleiter heim geht - fuer das Protokoll und die Abklingzeit. */
    enum Grund {
        ABGESTIEGEN, TOD, BESITZER_TOD, ABGEMELDET, WELTWECHSEL, ENTLADEN, PORTAL, ERSETZT,
        PLUGINENDE, BEFEHL,
        /** Der Ruf kam nicht zu Ende (Aufsitzen gescheitert, nicht bezahlt) [C8]. */
        RUF_GESCHEITERT,
        /** Ein markiertes Wesen, das nicht das aktive ist (Absturz, alte Generation). */
        FREMD,
        /** Der Besitzer startet ein Rennen - auf der Bahn reitet jeder ein Leihpferd [C10]. */
        RENNEN
    }

    /** Ein aktiver Begleiter - das Wesen und seine volle Marke. */
    private record Aktiv(Entity wesen, String marke) {
    }

    private final Map<UUID, Aktiv> aktive = new HashMap<>();
    private final Map<UUID, Instant> gesperrtBis = new HashMap<>();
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
        Aktiv aktiv = aktive.get(besitzer.get());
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
        if (istAktiv(wesen)) {
            heim(besitzerAus(markeVon(wesen)).orElseThrow(), grund);
        } else {
            wesen.remove();
        }
    }

    /** Alle heim - beim Ende des Plugins. */
    void alleHeim(Grund grund) {
        for (UUID besitzer : new ArrayList<>(aktive.keySet())) {
            heim(besitzer, grund);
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
        UNGEWISS
    }

    /** Die Antwort: Bescheid, Preis und (bei WARTEN) die verbleibende Zeit. */
    record Rufantwort(Rufbescheid bescheid, long preis, Duration warten) {

        static Rufantwort nur(Rufbescheid bescheid) {
            return new Rufantwort(bescheid, 0L, Duration.ZERO);
        }
    }

    /**
     * Die Rufwerte aus {@code stall.rufen} und {@code stall.ruf-welten}. Die Abklingzeit
     * liest die Wache ueber ihren eigenen Zulieferer (Neuladen wirkt sofort).
     */
    record Rufwerte(long preis, long abklingzeitSekunden, List<String> welten) {

        /** Die Vorgabe - dieselben Zahlen wie {@code stall:} in der config.yml des Jars. */
        static final Rufwerte VORGABE = new Rufwerte(50L, 120L, List.of("altfurt",
                "grundstuecke", "freistaedte", "kornmark", "vogtei", "stollenberg"));

        Rufwerte {
            if (preis < 0L || abklingzeitSekunden < 0L || welten == null || welten.isEmpty()) {
                throw new IllegalArgumentException("Rufwerte: Preis und Abklingzeit ab 0,"
                        + " mindestens eine Welt");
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
        World welt = spieler.getWorld();
        String hier = welt == null ? null : welt.getKey().asString();
        if (hier == null || w.welten().stream().map(a.weltschluessel())
                .noneMatch(hier::equals)) {
            return Rufantwort.nur(Rufbescheid.FALSCHE_WELT);
        }
        if (spieler.isInWater()) {
            return Rufantwort.nur(Rufbescheid.WASSER);
        }
        // Im Fahrzeug nur auf dem EIGENEN aktiven Begleiter - sonst ist Ersetzen unerreichbar.
        Entity fahrzeug = spieler.getVehicle();
        if (fahrzeug != null && !(istAktiv(fahrzeug)
                && begleiterVon(wer).map(e -> e == fahrzeug).orElse(false))) {
            return Rufantwort.nur(Rufbescheid.FAHRZEUG);
        }
        if (a.imRennen().test(wer)) {
            return Rufantwort.nur(Rufbescheid.RENNEN);
        }
        Optional<Pferdestand> stand = a.stand().apply(wer);
        if (stand.isEmpty()) {
            return Rufantwort.nur(Rufbescheid.KEIN_PFERD);
        }
        // Verletzt VOR der Abklingzeit [C9]: Nach dem Tod gelten beide - der Spieler soll
        // zuerst vom Tierarzt hoeren, nicht "erschoepft".
        if (stand.get().istVerletzt()) {
            return Rufantwort.nur(Rufbescheid.VERLETZT);
        }
        Optional<Duration> warten = wartezeit(wer);
        if (warten.isPresent()) {
            return new Rufantwort(Rufbescheid.WARTEN, w.preis(), warten.get());
        }
        long preis = w.preis();
        if (preis > 0L && a.kasse().guthaben(wer) < preis) {
            return new Rufantwort(Rufbescheid.ZU_WENIG_GELD, preis, Duration.ZERO);
        }
        String marke = marke(wer, neueGeneration());
        Pferdestand st = stand.get();
        Pferdewerte.Wirkung wirkung = a.werte().get().werteFuer(st);
        Pferdekosmetik.Stand schmuck = schmuckVon(wer);
        Entity pferd = a.erscheinen().erscheine(spieler, neu -> {
            statte(neu, spieler, st, wirkung, marke);
            Pferdekosmetik.trageAuf(neu, schmuck);
        });
        if (pferd == null) {
            return Rufantwort.nur(Rufbescheid.KEIN_PLATZ);
        }
        // VOR dem Aufsitzen eintragen: Riegel 8 sperrt jedes nicht aktive Wesen.
        trageEin(wer, pferd, marke);
        if (!pferd.addPassenger(spieler)) {
            heim(wer, Grund.RUF_GESCHEITERT);
            return Rufantwort.nur(Rufbescheid.AUFSITZEN_GESCHEITERT);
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

    private static Location freierStand(Location bei) {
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

    /** Riegel 5: Tod - keine Beute, keine Erfahrung, heim mit Abklingzeit, verletzt [C9]. */
    @EventHandler(priority = EventPriority.HIGH)
    public void beimTod(EntityDeathEvent ereignis) {
        if (ereignis instanceof PlayerDeathEvent tod) {
            // Riegel 15: Der Besitzer stirbt.
            heim(tod.getEntity().getUniqueId(), Grund.BESITZER_TOD);
            return;
        }
        if (!istBegleiter(ereignis.getEntity())) {
            return;
        }
        ereignis.getDrops().clear();
        ereignis.setDroppedExp(0);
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
        Entity wesen = ereignis.getEntity();
        if (istAktiv(wesen)) {
            besitzerAus(markeVon(wesen)).ifPresent(wer -> aktive.remove(wer));
        }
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
        heim(ereignis.getPlayer().getUniqueId(), Grund.WELTWECHSEL);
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
