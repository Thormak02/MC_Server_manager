package de.freimarken.paper;

import de.freimarken.kern.Quader;
import de.freimarken.kern.Reisekasse;
import de.freimarken.kern.Reisekostenwerte;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;

/**
 * Die eine Stelle, an der ein Spieler die Welt wechselt.
 *
 * <p>Jeder Teleport laeuft hier durch: {@code /warp}, das Tor am Bundesmarkt,
 * {@code /zurueck}, {@code /tpaccept} und {@code /freimarken parzelle}. Das ist kein
 * Schoenheitsfehler, sondern die Projektregel „alle Wege zur selben Tat": Zwei Fassungen
 * derselben Pruefungen heissen, dass eine davon ohne Abklingzeit oder ohne Standprobe
 * reist, und gemerkt wird es an dem Tag, an dem jemand unter Wasser erscheint.
 *
 * <p>Zwei Eingaenge, weil es zwei Fragen sind. {@link #fuehre(Player, World, String)}
 * fuehrt in eine WELT und sucht sich den Ankunftsplatz an ihrem Erscheinungspunkt;
 * {@link #fuehre(Player, Location, String)} fuehrt an einen ORT, der schon feststeht, und
 * sucht <b>nichts</b> - er prueft und sagt ab. Dieser Unterschied ist nicht Feinschliff:
 * Eine Suche am Zielort schickte einen Rueckweg aus einer Hoehle an die Oberflaeche und
 * eine Todesstelle neben einem Lavasee aufs Netherdach.
 *
 * <p>Hier wird auch der Rueckweg gemerkt - vor jedem Teleport, an einer Stelle. Das
 * erspart einen Zuhoerer auf {@code PlayerTeleportEvent} und damit die Frage, welche
 * Teleportursachen zaehlen; ein Anti-Cheat, das einen Spieler zuruecksetzt, meldet
 * {@code PLUGIN} und haette den Rueckweg sonst ueberschrieben.
 *
 * <p>Die Reihenfolge der Pruefungen ist Absicht. Die Abklingzeit kommt <b>zuletzt</b>:
 * {@link Abklingzeit#restNs} antwortet und vermerkt in einem Zug, und wer sie vor den
 * uebrigen Pruefungen fragt, verbrennt die Sperre fuer eine Reise, die danach ohnehin
 * abgelehnt wird.
 *
 * <p>Danach kommt die {@link Aufwaermzeit} - drei Sekunden, in denen der Spieler bleiben
 * muss, wo er ist. Deshalb wird <b>zweimal</b> geprueft: einmal, bevor gewartet wird, und
 * einmal, wenn es losgeht. In drei Sekunden kann der Boden am Ziel abgebaut, Lava
 * geflossen oder die Welt entladen worden sein, und die erste Pruefung sagt darueber
 * nichts mehr aus.
 */
final class Reise {

    /**
     * Abstand zwischen zwei Reisen.
     *
     * <p>Nicht gegen Missbrauch, sondern gegen die Platte: Jede Reise liest den
     * Zielchunk, und ein Spieler, der zwischen zwei Toren hin und her laeuft, laesst den
     * Server Chunks in zwei Welten nachladen.
     */
    private static final Duration ZWISCHEN_ZWEI_REISEN = Duration.ofSeconds(3);

    private final Abklingzeit abklingzeit = new Abklingzeit(ZWISCHEN_ZWEI_REISEN);
    private final Logger protokoll;
    private final Rueckweg rueckweg;
    private final Aufwaermzeit aufwaermzeit;

    /**
     * Die Saetze dieses Plugins - verdrahtet, bevor der erste Satz umzieht.
     *
     * <p>Warum alle elf Sender dieses Feld in EINEM Zug bekommen und nicht je
     * Bauschritt, steht dort, wo sie gebaut werden: {@code FreimarkenPlugin.onEnable}.
     */
    private final Sprache sprache;

    /**
     * Ob dieser Spieler in diese Welt darf - eine Zeile, keine Weltenliste.
     *
     * <p>{@code Weltangabe} kommt in dieser Klasse nicht vor, und das soll so
     * bleiben: Eine Reise weiss, wohin sie geht, nicht wie die Welt eingetragen
     * ist. Der Aufrufer gibt die Frage herein (im Plugin ein Blick in
     * {@code nachSchluessel}, in einer Probe ein Lambda), und damit laeuft jede
     * Rechtelage ohne Server durch.
     */
    private final Zutritt zutritt;

    /**
     * Wer reist, ohne je etwas zu zahlen - fuer Betreiber und ihre Werkzeuge.
     *
     * <p>Angemeldet mit {@code default: op}. Darum sieht ein Spieltest mit Operatorrechten
     * KEINE Reisekosten - zum Pruefen ohne Op spielen.
     */
    static final String RECHT_REISEKOSTEN_FREI = "freimarken.reisekosten.frei";

    /** Das Geld der Komfortreisen - {@code null} heisst: jede Reise ist frei. */
    private final Reisekasse reisekasse;

    /** Was gerade gilt - beim Gebrauch gefragt, damit ein Neuladen wirkt. */
    private final Supplier<Reisekostenwerte> reisekosten;

    /** {@code reisen.ankunftswelt}: Der Warp dorthin ist immer frei. */
    private final String ankunftswelt;

    /** Ab Werk reist niemand frei - die Freifahrt kommt erst mit {@link #gibFreifahrt}. */
    static final BiPredicate<Reisekostenwerte.Weg, Location> NIE_FREI = (weg, ziel) -> false;

    /**
     * Die Freifahrt zum Stadtfest [09.12.2026, E21, D3]: ob dieser Weg zu diesem Ziel gerade
     * nichts kostet. Gefragt an EINER Stelle in {@link #anteile(List, String, Location)}.
     */
    private volatile BiPredicate<Reisekostenwerte.Weg, Location> freifahrt = NIE_FREI;

    /** Eine Reise ohne Kasse: Jeder Weg ist frei. Fuer Proben, die nur Absagen pruefen. */
    Reise(Logger protokoll, Rueckweg rueckweg, Aufwaermzeit aufwaermzeit,
          Sprache sprache, Zutritt zutritt) {
        this(protokoll, rueckweg, aufwaermzeit, sprache, zutritt, null,
                () -> Reisekostenwerte.FREI, "");
    }

    Reise(Logger protokoll, Rueckweg rueckweg, Aufwaermzeit aufwaermzeit,
          Sprache sprache, Zutritt zutritt, Reisekasse reisekasse,
          Supplier<Reisekostenwerte> reisekosten, String ankunftswelt) {
        // [35j-5] Hier und nicht in fuehre: Ohne Aufwaermzeit warf JEDER reisende Zweig
        // erst beim Reisen - beim Start faellt es auf, im Spiel nie.
        if (aufwaermzeit == null) {
            throw new IllegalArgumentException("Die Reise braucht eine Aufwaermzeit");
        }
        this.sprache = sprache;
        this.protokoll = protokoll;
        this.rueckweg = rueckweg;
        this.aufwaermzeit = aufwaermzeit;
        this.zutritt = zutritt;
        this.reisekasse = reisekasse;
        this.reisekosten = reisekosten;
        this.ankunftswelt = ankunftswelt == null ? "" : ankunftswelt;
    }

    /** Die Freifahrt hereingeben - einmal beim Start (Bahn E); {@code null} heisst nie frei. */
    void gibFreifahrt(BiPredicate<Reisekostenwerte.Weg, Location> frage) {
        this.freifahrt = frage == null ? NIE_FREI : frage;
    }

    /** Ab Werk steht nirgends ein Ankunftshaus [R61a]. */
    private volatile Predicate<Location> imAnkunftshaus = ort -> false;

    /** Die Frage, ob ein Ort im Schutz eines Ankunftshauses liegt - einmal beim Start. */
    void gibAnkunftshaus(Predicate<Location> frage) {
        this.imAnkunftshaus = frage;
    }

    /**
     * Wer die Fahrt zum EIGENEN Grund zahlt [R61b]: aus dem Ankunftshaus derselben Welt
     * niemand - dorthin bringt der Warp, und der ist schon bezahlt. Sonst {@code wer}.
     */
    List<Zahler> zumEigenen(Player wer, World zielwelt, Reisekostenwerte.Weg weg) {
        Location hier = wer.getLocation();
        return zielwelt != null && zielwelt.equals(hier.getWorld()) && imAnkunftshaus.test(hier)
                ? FREI : List.of(new Zahler(wer, weg));
    }

    /** Ab Werk kennt die Reise keinen Anzeigenamen - Saetze nennen dann den Schluessel. */
    static final Function<World, String> OHNE_WELTNAMEN = welt -> null;

    /**
     * Wie eine Welt als Reiseziel in Saetzen heisst [37d]: {@code welten.<w>.anzeigename},
     * sonst {@code null}. Gefragt an EINER Stelle, {@link #weltname(World, String)}, und nur
     * von der Welt-Fassung von {@code fuehre} - dort ist das Ziel die Welt selbst (Tor,
     * {@code /warp <welt>}). Ein Spielername ({@code /tpa}) oder eine Aufschrift laufen
     * durch die Ort-Fassung und bleiben, wie sie sind.
     */
    private volatile Function<World, String> weltnamen = OHNE_WELTNAMEN;

    /** Die Anzeigenamen hereingeben - einmal beim Start; {@code null} heisst keine. */
    void gibWeltnamen(Function<World, String> frage) {
        this.weltnamen = frage == null ? OHNE_WELTNAMEN : frage;
    }

    /**
     * Das eigene Stallpferd unter dem Reisenden [18.12.2026, R53] - die Naht zur
     * {@code Begleiterwache}. Die Reise weiss nicht, was ein Begleiter ist; sie fragt nur.
     *
     * <p>Eingestallt und neu gerufen wird ueber die EINEN Wege der Wache (heim, Erscheinen),
     * nicht hier: Hier faellt allein die Entscheidung {@link #mitreise(boolean, boolean,
     * boolean, boolean)} und die Reihenfolge im Sprung.
     */
    interface Stallpferd {
        /** Sitzt er auf seinem EIGENEN, gerufenen Pferd? */
        boolean reitetEigenes(Player spieler);

        /** Darf in dieser Welt das Pferd gerufen werden? */
        boolean stallwelt(World welt);

        /** Faehrt er gerade ein Rennen? */
        boolean imRennen(Player spieler);

        /** Absteigen und einstallen - das Leben des Pferdes zurueck (NaN ohne Pferd). */
        double stalleEin(Player spieler);

        /** Das Pferd neben ihm erscheinen lassen und ihn aufsitzen - ohne Preis. Gelungen? */
        boolean holeHervor(Player spieler, double leben);
    }

    /** Ab Werk: kein Stall - jedes Reittier ist ein Hindernis, wie vor R53. */
    static final Stallpferd OHNE_STALL = new Stallpferd() {
        @Override
        public boolean reitetEigenes(Player spieler) {
            return false;
        }

        @Override
        public boolean stallwelt(World welt) {
            return false;
        }

        @Override
        public boolean imRennen(Player spieler) {
            return false;
        }

        @Override
        public double stalleEin(Player spieler) {
            return Double.NaN;
        }

        @Override
        public boolean holeHervor(Player spieler, double leben) {
            return false;
        }
    };

    private volatile Stallpferd stallpferd = OHNE_STALL;

    /** Das Stallpferd hereingeben - einmal beim Start (richteBahnCEin); {@code null}: keins. */
    void gibStallpferd(Stallpferd pferd) {
        this.stallpferd = pferd == null ? OHNE_STALL : pferd;
    }

    /**
     * Was mit dem Reittier unter dem Reisenden geschieht [R53] - ohne ein einziges Wort.
     *
     * <p>{@link #ZU_FUSS}: nichts. {@link #ABLEHNEN}: ein fremdes Reittier, die Absage
     * {@link Hindernis#ZU_PFERD} wie bisher. {@link #MITNEHMEN}: das eigene Pferd in eine
     * Ruf-Welt. {@link #EINSTALLEN}: das eigene Pferd, aber das Ziel ist keine Ruf-Welt oder
     * er faehrt ein Rennen - er reist ohne, das Pferd steht im Stall.
     */
    enum Mitreise { ZU_FUSS, MITNEHMEN, EINSTALLEN, ABLEHNEN }

    /**
     * Die Entscheidung als Tafel [R53] - rein, ohne Server pruefbar.
     *
     * @param sitzt         sitzt er auf irgendetwas?
     * @param eigenesPferd  ist es sein eigenes, gerufenes Pferd?
     * @param zielStallwelt darf am Ziel gerufen werden?
     * @param imRennen      faehrt er ein Rennen? Dort ruft niemand sein Pferd - also kommt
     *                      es auch per Reise nicht.
     */
    static Mitreise mitreise(boolean sitzt, boolean eigenesPferd, boolean zielStallwelt,
                             boolean imRennen) {
        if (!sitzt) {
            return Mitreise.ZU_FUSS;
        }
        if (!eigenesPferd) {
            return Mitreise.ABLEHNEN;
        }
        return zielStallwelt && !imRennen ? Mitreise.MITNEHMEN : Mitreise.EINSTALLEN;
    }

    /** Die Tafel fuer diesen Spieler und dieses Ziel - gefragt bei der Naht. */
    private Mitreise mitreise(Player spieler, World ziel) {
        Stallpferd pferd = stallpferd;
        boolean sitzt = spieler.getVehicle() != null;
        boolean eigenes = sitzt && pferd.reitetEigenes(spieler);
        return mitreise(sitzt, eigenes, eigenes && pferd.stallwelt(ziel),
                eigenes && pferd.imRennen(spieler));
    }

    /** Was der Sprung mitnimmt: den Plan und das Leben des eingestallten Pferdes. */
    private record Pferdegepaeck(Mitreise plan, double leben) {
    }

    /**
     * Wessen Pferd fuer GENAU EINEN Sprung im Stall steht [R53] - gesetzt in
     * {@link #vorDemSprung}, genommen in {@link #nachDemSprung}. Jeder Sprung setzt oder
     * raeumt seinen Eintrag, bevor er springt: Ein alter Eintrag gilt nie fuer eine spaetere
     * Reise zu Fuss.
     */
    private final Map<UUID, Pferdegepaeck> unterwegs = new ConcurrentHashMap<>();

    /**
     * Der Name einer Welt fuer die Saetze der Reise: ihr Anzeigename, sonst {@code name}.
     *
     * <p>NUR fuer Saetze. Der Preis rechnet weiter mit dem Schluessel - unter dem
     * Anzeigenamen faende {@code Reisekostenwerte.preis} keinen eigenen Preis und naehme
     * still den allgemeinen.
     */
    String weltname(World ziel, String name) {
        String anzeige = ziel == null ? null : weltnamen.apply(ziel);
        return anzeige == null || anzeige.isBlank() ? name : anzeige;
    }

    /**
     * Wer fuer eine Reise zahlt und ueber welchen Weg [06.12.2026, B3].
     *
     * <p>Bei {@code /tpahere} sind es ZWEI - der Einladende und der Geholte. Die leere
     * Liste ({@link #FREI}) ist jede Reise, die nichts kostet: Tore, Portale, Meldungen,
     * Parzelle und die erste Fahrt auf eine eben genommene Wolkeninsel (/wolke heim kostet).
     */
    record Zahler(Player wer, Reisekostenwerte.Weg weg) {
    }

    /** Niemand zahlt. */
    static final List<Zahler> FREI = List.of();

    /** Ein Zahler mit seinem fertigen Preis - der Preis ist dann schon gerechnet. */
    record Anteil(Player wer, long betrag) {
    }

    /**
     * Die Zutrittsfrage, wie {@link Reise} sie stellt.
     *
     * <p>Antwortet mit einer {@link Zutrittsregel.Absage} oder mit nichts. Die
     * REGEL steht in {@link Zutrittsregel} und ist dort ohne Server pruefbar;
     * diese Schnittstelle traegt nur die zwei Dinge hinein, die eine Reise hat.
     */
    interface Zutritt {
        Optional<Zutrittsregel.Absage> absage(Player spieler, World welt);
    }

    /**
     * Bringt den Spieler in diese Welt - oder sagt ihm, warum nicht.
     *
     * <p>Der Ankunftsplatz wird am Erscheinungspunkt der Welt GESUCHT, ringweise. Das ist
     * hier richtig, weil kein bestimmter Ort gemeint ist: Gewollt ist „nach Kornmark",
     * nicht „auf diesen Block".
     *
     * @param ziel die Zielwelt
     * @param name der Name, unter dem der Spieler sie kennt (ohne Namensraum)
     */
    void fuehre(Player spieler, World ziel, String name) {
        fuehre(spieler, ziel, name, null);
    }

    /** Wie {@link #fuehre(Player, World, String)}, mit einem eigenen Aufwaermbereich. */
    void fuehre(Player spieler, World ziel, String name, Quader bleibeIn) {
        fuehre(spieler, ziel, name, bleibeIn, FREI);
    }

    /** Wie {@link #fuehre(Player, World, String, Quader)} - und diese Zahler zahlen. */
    void fuehre(Player spieler, World ziel, String name, Quader bleibeIn,
                List<Zahler> zahler) {
        // [37d] Das Ziel IST die Welt: Jeder Satz dieser Reise nennt ihren Anzeigenamen,
        // der Preis rechnet weiter mit dem Schluessel (name).
        String anzeige = weltname(ziel, name);
        if (ziel.equals(spieler.getWorld())) {
            sendeSchonDa(sprache, spieler, anzeige);
            return;
        }
        Optional<Location> ankunft = ankunftIn(ziel);
        if (ankunft.isEmpty()) {
            sendeKeinPlatzAmErscheinungspunkt(sprache, spieler, anzeige);
            protokoll.warning("Keine Ankunft in " + ziel.key().asString()
                    + ": am Erscheinungspunkt " + ziel.getSpawnLocation().getBlockX() + "/"
                    + ziel.getSpawnLocation().getBlockZ() + " steht in " + Ankunftspunkt.RINGE
                    + " Ringen kein tragfaehiger Boden mit Platz darueber."
                    + " /setworldspawn in " + ziel.key().asString() + " setzen.");
            return;
        }
        fuehre(spieler, ankunft.get(), name, anzeige, bleibeIn, zahler, NACHHER_NICHTS);
    }

    /** Wie {@link #fuehre(Player, Location, String, Quader)}, mit dem eigenen Block. */
    void fuehre(Player spieler, Location ziel, String name) {
        fuehre(spieler, ziel, name, null);
    }

    /**
     * Bringt den Spieler an genau diesen Ort - oder sagt ihm, warum nicht.
     *
     * <p>Fuer {@code /zurueck}, {@code /tpaccept} und {@code /freimarken parzelle}: Der
     * Ort steht fest, und es wird <b>nicht</b> gesucht. Wer hier suchte, verschoebe das
     * Ziel - und zwar am liebsten dorthin, wo es am wenigsten gewollt ist: aus einer
     * Hoehle an die Oberflaeche, von der Todesstelle neben dem Lavasee aufs Netherdach.
     *
     * @param name wie das Ziel in einer Meldung heisst, etwa „Kornmark" oder „Anna"
     */
    void fuehre(Player spieler, Location ziel, String name, Quader bleibeIn) {
        fuehre(spieler, ziel, name, bleibeIn, FREI);
    }

    /**
     * Wie {@link #fuehre(Player, Location, String, Quader)} - und diese Zahler zahlen.
     *
     * @param zahler wer zahlt; {@link #FREI} fuer Tore, Portale und alles Kostenlose
     */
    void fuehre(Player spieler, Location ziel, String name, Quader bleibeIn,
                List<Zahler> zahler) {
        fuehre(spieler, ziel, name, bleibeIn, zahler, NACHHER_NICHTS);
    }

    /** Fuer die Fassungen ohne Rueckruf [B24]: nach dem Sprung geschieht nichts weiter. */
    static final Consumer<Boolean> NACHHER_NICHTS = geklappt -> { };

    /**
     * Wie {@link #fuehre(Player, Location, String, Quader, List)} - und {@code nachher}
     * erfaehrt den Ausgang des Sprungs [B24, Heim-Klang]: GENAU einmal, in
     * {@link #nachDemSprung(Boolean, Player, String, String, List, Consumer)}, nach Quittung
     * bzw. Absage und Erstattung, auf dem Hauptfaden. Endet die Reise VORHER - Wartezeit
     * laeuft schon, Zutritt, Geld, Hindernis, Abklingzeit, Abbruch in der Wartezeit, die
     * zweite Pruefung oder das Abbuchen im Sprung -, wird {@code nachher} NIE gerufen: Die
     * Reise hat ihren Satz dann schon gesagt, ein Klang dazu waere ein zweiter Bescheid.
     */
    void fuehre(Player spieler, Location ziel, String name, Quader bleibeIn,
                List<Zahler> zahler, Consumer<Boolean> nachher) {
        fuehre(spieler, ziel, name, name, bleibeIn, zahler, nachher);
    }

    /**
     * Der Kern - mit dem Namen fuer den PREIS und dem fuer die SAETZE getrennt [37d].
     *
     * <p>Die Welt-Fassung gibt den Weltschluessel als {@code preisziel} und den
     * Anzeigenamen als {@code name}; jede Ort-Fassung beide gleich.
     *
     * @param preisziel wonach {@link Reisekostenwerte#preis} den Preis sucht
     * @param name      wie das Ziel in jedem Satz dieser Reise heisst
     */
    void fuehre(Player spieler, Location ziel, String preisziel, String name,
                Quader bleibeIn, List<Zahler> zahler, Consumer<Boolean> nachher) {
        reise(spieler, ziel, name, bleibeIn, () -> anteile(zahler, preisziel, ziel), TELEPORT,
                nachher);
    }

    /**
     * Wie der Sprung geschieht [11.12.2026, E40]: ab Werk {@link #TELEPORT}; der Drachenflug
     * setzt seinen Flug ein, dessen Zukunft erst bei der LANDUNG erfuellt wird. Alle Riegel
     * davor (Zutritt, Geld, Hindernis, Abklingzeit, Aufwaermzeit, zweite Pruefung, Abbuchen,
     * Rueckweg) und die Erstattung danach bleiben an dieser einen Stelle.
     */
    @FunctionalInterface
    interface Sprung {
        CompletableFuture<Boolean> springe(Player spieler, Location ziel);
    }

    /** Der gewoehnliche Sprung: ein Teleport. */
    static final Sprung TELEPORT = (spieler, ziel) -> spieler.teleportAsync(ziel,
            PlayerTeleportEvent.TeleportCause.COMMAND);

    /**
     * Der Drachenflug [E40]: eine Reise an diesen Landeplatz zu einem FESTEN Preis (die Route
     * nennt ihn) mit eigenem Sprung. Wer {@link #RECHT_REISEKOSTEN_FREI} hat oder ohne
     * Reisekasse reist, zahlt nichts - dieselbe Regel wie bei jeder Reise.
     */
    void fliege(Player spieler, Location landung, String name, long preis, Sprung sprung,
                Consumer<Boolean> nachher) {
        reise(spieler, landung, name, null, () -> festerAnteil(spieler, preis), sprung,
                nachher);
    }

    /** Der Anteil eines festen Preises - leer ohne Kasse, mit Freirecht oder bei 0 Mark. */
    List<Anteil> festerAnteil(Player spieler, long preis) {
        if (reisekasse == null || preis <= 0L
                || spieler.hasPermission(RECHT_REISEKOSTEN_FREI)) {
            return List.of();
        }
        return List.of(new Anteil(spieler, preis));
    }

    private void reise(Player spieler, Location ziel, String name, Quader bleibeIn,
                       Supplier<List<Anteil>> preise, Sprung sprung,
                       Consumer<Boolean> nachher) {
        // Laeuft schon eine Wartezeit, ist nichts zu tun und nichts zu melden: Der
        // Spieler hat „stehen bleiben" gelesen. Ohne diese Zeile wuerde jeder Schritt im
        // Tor eine zweite Reise anstossen, die dann an der Abklingzeit scheitert - zwei
        // Meldungen fuer einen Schritt.
        if (aufwaermzeit.laeuft(spieler.getUniqueId())) {
            return;
        }
        // DIE ZUTRITTSFRAGE ZUERST, und das aus drei Gruenden - der dritte ist
        // gemessen und der eigentliche:
        //
        // 1. Wer dort nicht hin darf, soll ueber den Zustand des Ziels nichts
        //    erfahren. "Dort ist kein Platz zum Stehen mehr" ist eine Auskunft
        //    ueber eine Welt, in die er nicht gehoert.
        // 2. Vor der Abklingzeit, damit eine abgewiesene Reise sie nicht
        //    verbraucht - dieselbe Reihenfolge wie bei den Hindernissen.
        // 3. HINTER pruefe waere dieser Riegel in keiner Probe erreichbar: pruefe
        //    fragt ueber Ankunftspunkt.taugt den Boden, und Material.isSolid geht in
        //    die Bukkit-Registry - die wirft ohne laufenden Server. Genau daran ist
        //    die Probe 41k in WarpBefehlTest gescheitert. Ein Riegel, dessen WIRKUNG
        //    keine Probe sehen kann, ist eine Zusage im Quelltext und kein Zeuge.
        //
        // EINMAL gefragt und nicht wie pruefe zweimal: Jene laeuft wieder, weil sich
        // in drei Sekunden der Boden am Ziel aendern kann. Ein Recht aendert sich in
        // dieser Zeit nicht von selbst, und wer es waehrend des Aufwaermens verliert,
        // hat den Weg vorher begonnen.
        //
        // ziel kann null sein (pruefe faengt es zwei Zeilen weiter) - dann gibt es
        // keine Welt und keine Schranke, und die Absage kommt von dort.
        Optional<Zutrittsregel.Absage> absage =
                zutritt.absage(spieler, ziel == null ? null : ziel.getWorld());
        if (absage.isPresent()) {
            zutrittZeilen(sprache, absage.get(), name).forEach(spieler::sendMessage);
            return;
        }
        // DAS GELD NACH DEM ZUTRITT UND VOR pruefe [06.12.2026, B3]: Wer nicht hinein
        // darf, erfaehrt keinen Preis; und hinter pruefe waere die Absage in keiner Probe
        // erreichbar (siehe 3. oben). Hier wird nur GEFRAGT - abgebucht wird erst im
        // Sprung, damit ein abgebrochenes Aufwaermen nichts kostet.
        List<Anteil> anteile = preise.get();
        if (!gedeckt(anteile, name)) {
            return;
        }
        Optional<Hindernis> klage = pruefe(spieler, ziel);
        if (klage.isPresent()) {
            hindernisZeilen(sprache, klage.get()).forEach(spieler::sendMessage);
            return;
        }
        if (zuSchnellHintereinander(spieler)) {
            return;
        }
        World welt = ziel.getWorld();
        if (!welt.equals(spieler.getWorld()) && fuehrtEinTier(spieler)) {
            leineReisstZeilen(sprache).forEach(spieler::sendMessage);
        }
        // [R53] Im Sattel des eigenen Pferdes sagt die Reise VOR der Wartezeit, was mit ihm
        // geschieht - wie bei der Leine: Wer es nicht in den Stall schicken will, reitet
        // weiter, und die Reise bricht ab. Entschieden wird im Sprung (vorDemSprung).
        Mitreise plan = mitreise(spieler, welt);
        if (plan == Mitreise.MITNEHMEN || plan == Mitreise.EINSTALLEN) {
            pferdZeilen(sprache, plan, weltname(welt, welt.key().value()))
                    .forEach(spieler::sendMessage);
        }
        Quader bereich = bleibeIn != null ? bleibeIn : Aufwaermzeit.seinBlock(spieler);
        aufwaermzeit.beginne(spieler, name, bereich,
                () -> springe(spieler, ziel, name, anteile, sprung, nachher));
    }

    /**
     * Alles, was gegen diesen Teleport spricht - oder nichts.
     *
     * <p>Eine eigene Methode, weil sie <b>zweimal</b> laeuft: vor der Wartezeit und
     * wieder, wenn es losgeht. In drei Sekunden kann der Boden am Ziel abgebaut, Lava
     * geflossen oder die Welt entladen worden sein.
     */
    private Optional<Hindernis> pruefe(Player spieler, Location ziel) {
        if (ziel == null || !ziel.isWorldLoaded()) {
            return Optional.of(Hindernis.WELT_NICHT_GELADEN);
        }
        World welt = ziel.getWorld();
        // Zu Pferd geht es nicht, und das sagt man besser vorher als nachher:
        // teleportAsync gibt ueber Weltgrenzen hinweg false zurueck, und RETAIN_VEHICLE
        // ist seit 1.21.10 abgekuendigt und wirkt nicht. Ausgenommen allein das EIGENE
        // Stallpferd [R53]: Es reitet nicht mit, es geht im Sprung in den Stall und kommt
        // am Ziel neu (vorDemSprung, nachDemSprung) - der Spieler springt zu Fuss.
        if (spieler.getVehicle() != null && mitreise(spieler, welt) == Mitreise.ABLEHNEN) {
            return Optional.of(Hindernis.ZU_PFERD);
        }
        // Zwei Pruefungen gegen PaperMC/Paper#13186: Ein Teleport jenseits der
        // Weltkoordinaten hat Paper noch 2025 zum Absturz gebracht, und ein gemerkter Ort
        // aus einer Sicherung oder ein vertippter Quader reicht dafuer.
        if (ziel.getBlockY() < welt.getMinHeight()
                || ziel.getBlockY() > welt.getMaxHeight() - 2) {
            return Optional.of(Hindernis.AUSSERHALB_DER_WELTHOEHE);
        }
        if (!welt.getWorldBorder().isInside(ziel)) {
            return Optional.of(Hindernis.AUSSERHALB_DER_WELTGRENZE);
        }
        if (!Ankunftspunkt.taugt(Ankunftspunkt.griffAuf(welt), ziel.getBlockX(),
                ziel.getBlockY(), ziel.getBlockZ())) {
            // Abgesagt und nicht verschoben: Der Ort war gemeint. Hat sich dort etwas
            // geaendert - Boden abgebaut, Wasser gelaufen, Lava geflossen -, ist das eine
            // Nachricht und kein Grund, woanders hinzuspringen.
            return Optional.of(Hindernis.KEIN_PLATZ_MEHR);
        }
        return Optional.empty();
    }

    /** Der Sprung selbst - nach der Wartezeit, und erst nach einer zweiten Pruefung. */
    private void springe(Player spieler, Location ziel, String name, List<Anteil> anteile,
                         Sprung sprung, Consumer<Boolean> nachher) {
        Optional<Hindernis> klage = pruefe(spieler, ziel);
        if (klage.isPresent()) {
            hindernisZeilen(sprache, klage.get()).forEach(spieler::sendMessage);
            return;
        }
        // Abgebucht erst JETZT, nach der zweiten Pruefung: Was davor scheitert, kostet
        // nichts. Alle Zahler oder keiner - das haelt Reisekasse.bezahle.
        if (!bezahle(anteile, name)) {
            return;
        }
        // [R53] Das eigene Pferd geht JETZT in den Stall - absteigen, einstallen -, nach dem
        // Bezahlen (was davor scheitert, laesst es, wo es ist) und vor dem Rueckweg: So merkt
        // er den Platz am Boden und nicht den im Sattel. Zurueck kommt es in nachDemSprung.
        vorDemSprung(spieler, ziel.getWorld());
        // Der Rueckweg, an der einen Stelle, an der jeder Teleport vorbeikommt - und erst
        // hier: Ein abgebrochenes Aufwaermen soll keinen Rueckweg hinterlassen.
        rueckweg.merken(spieler.getUniqueId(), spieler.getLocation());
        String weltschluessel = ziel.getWorld().key().asString();
        werteAus(sprung.springe(spieler, ziel),
                spieler, name, weltschluessel, anteile, nachher);
    }

    /**
     * Das eigene Pferd vor dem Sprung [R53]: entschieden mit derselben Tafel wie in
     * {@link #pruefe}, aber JETZT - in den drei Sekunden kann er abgestiegen sein. Zu Fuss
     * raeumt es einen alten Eintrag; mit eigenem Pferd stallt die Wache es ein (absteigen,
     * heim) und der Plan wartet auf {@link #nachDemSprung}. Paketsichtbar, weil
     * {@link #springe} hinter {@link #pruefe} liegt und keine Probe dorthin kommt.
     */
    Mitreise vorDemSprung(Player spieler, World ziel) {
        Mitreise plan = mitreise(spieler, ziel);
        UUID wer = spieler.getUniqueId();
        if (plan != Mitreise.MITNEHMEN && plan != Mitreise.EINSTALLEN) {
            unterwegs.remove(wer);
            return plan;
        }
        double leben = stallpferd.stalleEin(spieler);
        unterwegs.put(wer, new Pferdegepaeck(plan, leben));
        return plan;
    }

    /**
     * Das Pferd nach dem Sprung [R53] - nur fuer den Sprung, der es eingestallt hat.
     *
     * <p>Gelungen und {@link Mitreise#MITNEHMEN}: Es kommt am Ziel neben ihm wieder. Gelungen
     * und {@link Mitreise#EINSTALLEN}: Es bleibt im Stall - gesagt hat das die Reise vor der
     * Wartezeit. Abgelehnt: Er steht noch am Start, und es kommt dort wieder. Kommt es nicht
     * (kein Platz, Wasser, Rennen, verletzt, ein Wurf), steht es im Stall, und er liest, wie
     * er es ruft - verloren ist es nie, verdoppelt auch nicht: Eingestallt wurde ueber heim,
     * gerufen wird ueber das eine Erscheinen der Wache. Wer inzwischen gegangen ist, bekommt
     * nichts - sein Pferd steht im Stall.
     */
    private void pferdNachDemSprung(boolean geklappt, Player spieler) {
        if (unterwegs.isEmpty()) {
            return;
        }
        Pferdegepaeck gepaeck = unterwegs.remove(spieler.getUniqueId());
        if (gepaeck == null || !spieler.isOnline()) {
            return;
        }
        if (geklappt && gepaeck.plan() != Mitreise.MITNEHMEN) {
            return;
        }
        boolean da;
        try {
            da = stallpferd.holeHervor(spieler, gepaeck.leben());
        } catch (RuntimeException | LinkageError fehler) {
            protokoll.log(Level.WARNING, "Pferd von " + spieler.getName() + " kam nach der"
                    + " Reise nicht (" + fehler.getClass().getSimpleName() + ") - es steht im"
                    + " Stall.", fehler);
            da = false;
        }
        if (!da) {
            pferdImStallZeilen(sprache).forEach(spieler::sendMessage);
        }
    }

    /**
     * Wie der Rueckruf des Teleports in den Hauptfaden kommt [F14 Befund 1, 09.12.2026].
     * Eine Naht nur, damit eine Probe den fremden Faden spielen kann.
     */
    interface Faden {
        /** Laeuft der Aufrufer schon im Hauptfaden? */
        boolean imHauptfaden();

        /** Reiht den Auftrag in den Hauptfaden ein (naechster Tick). */
        void reiheEin(Runnable auftrag);
    }

    /** Der echte Faden: Bukkit fragt und reiht ueber den Planer ein. */
    static final Faden BUKKIT_FADEN = new Faden() {
        @Override
        public boolean imHauptfaden() {
            return org.bukkit.Bukkit.isPrimaryThread();
        }

        @Override
        public void reiheEin(Runnable auftrag) {
            org.bukkit.Bukkit.getScheduler().runTask(
                    org.bukkit.plugin.java.JavaPlugin.getProvidingPlugin(Reise.class), auftrag);
        }
    };

    /** Nur Proben setzen ihn um; sonst immer {@link #BUKKIT_FADEN}. */
    private Faden faden = BUKKIT_FADEN;

    /** Fuer Proben: einen anderen Faden einsetzen. */
    void mitFaden(Faden anderer) {
        this.faden = anderer;
    }

    /**
     * Haengt die Auswertung an den Teleport - auch an einen, der mit einer AUSNAHME endet
     * [Gutachten W1, 07.12.2026].
     *
     * <p>{@code whenComplete} und nicht {@code thenAccept}: Jenes liefe bei einem Wurf
     * (Chunk nicht ladbar, Welt beim Wechsel entladen) gar nicht - der Spieler haette
     * bezahlt, bliebe stehen und laese nichts, und kein Protokoll zeigte es. Ein Wurf
     * zaehlt darum wie eine Ablehnung: Absage und Erstattung. Paketsichtbar, weil
     * {@link #springe} hinter {@link #pruefe} liegt.
     *
     * <p>Der Rueckruf kann auf einem fremden Faden kommen; die Erstattung schreibt in die
     * Datenbank und sendet Zeilen. Darum laeuft die Auswertung nur im Hauptfaden - sonst
     * wird sie dorthin eingereiht [F14 Befund 1].
     */
    void werteAus(CompletableFuture<Boolean> sprung, Player spieler, String name,
                  String weltschluessel, List<Anteil> anteile) {
        werteAus(sprung, spieler, name, weltschluessel, anteile, NACHHER_NICHTS);
    }

    /** Wie {@link #werteAus(CompletableFuture, Player, String, String, List)}, mit Rueckruf. */
    void werteAus(CompletableFuture<Boolean> sprung, Player spieler, String name,
                  String weltschluessel, List<Anteil> anteile, Consumer<Boolean> nachher) {
        sprung.whenComplete((geklappt, fehler) -> {
            if (fehler != null) {
                protokoll.log(Level.WARNING, "Teleport von " + spieler.getName() + " nach "
                        + weltschluessel + " warf " + fehler.getClass().getSimpleName(),
                        fehler);
            }
            Boolean ergebnis = fehler == null ? geklappt : Boolean.FALSE;
            Runnable auswertung = () -> nachDemSprung(ergebnis, spieler, name,
                    weltschluessel, anteile, nachher);
            if (faden.imHauptfaden()) {
                auswertung.run();
                return;
            }
            try {
                faden.reiheEin(auswertung);
            } catch (RuntimeException | LinkageError wurf) {
                // Plugin schon abgeschaltet: Die Posten ins Protokoll, von Hand ausgleichen.
                protokoll.log(Level.SEVERE, "Teleport-Auswertung nicht eingereiht ("
                        + wurf.getClass().getSimpleName() + "), Reisekosten NICHT erstattet: "
                        + posten(anteile), wurf);
            }
        });
    }

    /**
     * Was nach dem Teleport kommt - gelungen: die Quittung; abgelehnt: Absage und
     * ERSTATTUNG.
     *
     * <p>Herausgezogen und paketsichtbar, weil {@link #springe} hinter {@link #pruefe}
     * liegt und keine Probe dorthin kommt. Hier kann eine Probe beide Ausgaenge mit
     * Stellvertretern aufrufen.
     *
     * <p>Danach das eigene Pferd [R53], und zwar auch dann, wenn Quittung oder Erstattung
     * warfen: Ein eingestalltes Pferd ohne Bescheid saehe aus wie ein verlorenes.
     */
    void nachDemSprung(Boolean geklappt, Player spieler, String name, String weltschluessel,
                       List<Anteil> anteile) {
        try {
            quittiere(geklappt, spieler, name, weltschluessel, anteile);
        } finally {
            pferdNachDemSprung(Boolean.TRUE.equals(geklappt), spieler);
        }
    }

    /** Quittung - oder Absage und Erstattung: der Rumpf von nachDemSprung bis R53. */
    private void quittiere(Boolean geklappt, Player spieler, String name, String weltschluessel,
                           List<Anteil> anteile) {
        if (!Boolean.TRUE.equals(geklappt)) {
            // Ohne diese Auswertung bliebe der Spieler stehen und haette "stehen
            // bleiben" gelesen.
            sendeNichtGeklappt(sprache, spieler, name);
            protokoll.warning("Teleport von " + spieler.getName() + " nach "
                    + weltschluessel + " abgelehnt.");
            if (!anteile.isEmpty() && reisekasse != null) {
                try {
                    reisekasse.erstatte(posten(anteile));
                } catch (de.freimarken.kern.Zug.Ungewiss ungewiss) {
                    protokoll.log(Level.SEVERE, "Reisekosten VIELLEICHT erstattet - vor einem"
                            + " Ausgleich die Buchungen pruefen: " + posten(anteile), ungewiss);
                    return;
                } catch (RuntimeException | LinkageError fehler) {
                    // Im Rueckruf schluckte das Future den Wurf still - das Geld waere
                    // weg, und keine Zeile zeigte es. Die Posten in die Zeile: Von Hand
                    // gleicht der Betreiber danach aus.
                    protokoll.log(Level.SEVERE, "Reisekosten NICHT erstattet ("
                            + fehler.getClass().getSimpleName() + "): " + posten(anteile),
                            fehler);
                    return;
                }
                for (Anteil anteil : anteile) {
                    erstattetZeilen(sprache, anteil.betrag())
                            .forEach(anteil.wer()::sendMessage);
                }
            }
            return;
        }
        for (Anteil anteil : anteile) {
            bezahltZeilen(sprache, anteil.betrag()).forEach(anteil.wer()::sendMessage);
        }
    }

    /**
     * Wie {@link #nachDemSprung(Boolean, Player, String, String, List)} - danach erfaehrt
     * {@code nachher} den Ausgang [B24]. ERST nach Quittung bzw. Absage und Erstattung: Ein
     * Wurf im Rueckruf kann so kein Geld kosten. Die EINE Stelle, an der er gerufen wird.
     */
    void nachDemSprung(Boolean geklappt, Player spieler, String name, String weltschluessel,
                       List<Anteil> anteile, Consumer<Boolean> nachher) {
        nachDemSprung(geklappt, spieler, name, weltschluessel, anteile);
        nachher.accept(Boolean.TRUE.equals(geklappt));
    }

    /**
     * Was jeder Zahler fuer diese Reise zahlt - die EINE Stelle, an der das Recht
     * {@link #RECHT_REISEKOSTEN_FREI} gefragt wird. Posten von 0 Mark fallen heraus, damit
     * keine Nullzeile ins Buch kommt.
     *
     * @param zielwelt der Name des Ziels; zaehlt nur bei {@code /warp <welt>}
     */
    List<Anteil> anteile(List<Zahler> zahler, String zielwelt) {
        return anteile(zahler, zielwelt, null);
    }

    /**
     * Wie {@link #anteile(List, String)} - mit dem Zielort fuer die Freifahrt zum Stadtfest
     * [E21]: Sagt die Freifahrt fuer Weg und Ort ja, zahlt dieser Zahler nichts.
     *
     * @param ziel der Zielort; {@code null} heisst keine Freifahrt
     */
    List<Anteil> anteile(List<Zahler> zahler, String zielwelt, Location ziel) {
        List<Anteil> anteile = new ArrayList<>();
        if (reisekasse == null || zahler == null) {
            return anteile;
        }
        Reisekostenwerte werte = reisekosten.get();
        for (Zahler einer : zahler) {
            if (einer.wer().hasPermission(RECHT_REISEKOSTEN_FREI)) {
                continue;
            }
            if (ziel != null && freifahrt.test(einer.weg(), ziel)) {
                continue;
            }
            long preis = werte.preis(einer.weg(), zielwelt, ankunftswelt);
            if (preis > 0L) {
                anteile.add(new Anteil(einer.wer(), preis));
            }
        }
        return List.copyOf(anteile);
    }

    private static List<Reisekasse.Posten> posten(List<Anteil> anteile) {
        return anteile.stream()
                .map(a -> new Reisekasse.Posten(a.wer().getUniqueId(), a.betrag()))
                .toList();
    }

    /** Haben alle genug? Sonst die Absage an ALLE Zahler - und nichts ist gebucht. */
    private boolean gedeckt(List<Anteil> anteile, String name) {
        if (anteile.isEmpty()) {
            return true;
        }
        Optional<Reisekasse.Posten> fehlt = reisekasse.fehlt(posten(anteile));
        if (fehlt.isEmpty()) {
            return true;
        }
        meldeZuWenig(anteile, fehlt.get(), name);
        return false;
    }

    /** Bucht ab - alle oder keiner. Bei {@code false} ist die Absage schon gesendet. */
    private boolean bezahle(List<Anteil> anteile, String name) {
        if (anteile.isEmpty()) {
            return true;
        }
        List<Reisekasse.Posten> posten = posten(anteile);
        try {
            if (reisekasse.bezahle(posten)) {
                return true;
            }
        } catch (de.freimarken.kern.Zug.Ungewiss ungewiss) {
            // Vielleicht gebucht [08.12.2026]: kein Teleport, keine Erstattung, eigener
            // Satz - der Spieler sieht im Verlauf nach. Nie "nicht geklappt".
            protokoll.log(Level.SEVERE, "Reisekosten UNGEWISS (vielleicht gebucht): "
                    + posten, ungewiss);
            for (Anteil anteil : anteile) {
                sprache.bau(MarkSatz.UNGEWISS, 1L, Einsatz.keine())
                        .forEach(anteil.wer()::sendMessage);
            }
            return false;
        } catch (RuntimeException fehler) {
            protokoll.log(Level.SEVERE, "Reisekosten nicht buchbar: " + posten, fehler);
            for (Anteil anteil : anteile) {
                sendeNichtGeklappt(sprache, anteil.wer(), name);
            }
            return false;
        }
        // In den drei Sekunden hat einer sein Geld ausgegeben.
        reisekasse.fehlt(posten).ifPresent(einer -> meldeZuWenig(anteile, einer, name));
        return false;
    }

    private void meldeZuWenig(List<Anteil> anteile, Reisekasse.Posten fehlt, String name) {
        Anteil knapp = anteile.stream()
                .filter(a -> a.wer().getUniqueId().equals(fehlt.wer()))
                .findFirst().orElse(anteile.get(0));
        sendeZuWenig(sprache, anteile, knapp, name);
    }

    /**
     * Wo man in dieser Welt ankommt.
     *
     * <p>Der Erscheinungspunkt der Welt und nichts anderes - Plan 4.3 verbietet eine
     * zweite Liste von Ankunftspunkten ausdruecklich: „Eine zweite Liste von
     * Ankunftspunkten waere eine zweite Wahrheit." Nur der Stand wird geprueft, denn der
     * Punkt verspricht keinen Boden. Im Ankunftshaus ist es der Punkt selbst und nicht das
     * Dach darueber [R61a].
     */
    private Optional<Location> ankunftIn(World ziel) {
        return Ankunftspunkt.fuer(ziel, imAnkunftshaus);
    }

    /** Ob der Spieler ein Tier an der Leine fuehrt. */
    private boolean fuehrtEinTier(Player spieler) {
        return spieler.getNearbyEntities(12, 12, 12).stream()
                .anyMatch(wesen -> wesen instanceof LivingEntity tier
                        && tier.isLeashed()
                        && spieler.equals(tier.getLeashHolder()));
    }

    /**
     * Zu schnell hintereinander?
     *
     * <p>Genau ein Aufruf je Reise, und zwar hier - erst wenn feststeht, dass die Reise
     * sonst durchgeht. {@code restNs} antwortet und vermerkt zugleich.
     */
    private boolean zuSchnellHintereinander(Player spieler) {
        long rest = abklingzeit.restNs(spieler.getUniqueId(), System.nanoTime());
        if (rest <= 0L) {
            return false;
        }
        long sekunden = (rest + 999_999_999L) / 1_000_000_000L;
        zuSchnellZeilen(sprache, sekunden).forEach(spieler::sendMessage);
        return true;
    }

    // --- Die Naht: was gesendet wird, ohne Player und ohne Bukkit ---------------
    //
    // Je Zweig eine reine Methode. Der Zweig entscheidet und sendet, der Satz entsteht
    // hier - und nur hier kann eine Probe ihn ohne laufenden Server ansehen. Ohne diese
    // Trennung gibt es fuer diese Datei ueberhaupt keinen Zeugen: Es gibt keinen
    // Stellvertreter fuer Reise, und keine Probe des Projekts nannte bis zu diesem
    // Schritt einen ihrer Wortlaute.
    //
    // Die drei Methoden mit {ziel} tragen zusaetzlich einen EIGENEN Sendeweg
    // (sendeSchonDa, sendeKeinPlatzAmErscheinungspunkt, sendeNichtGeklappt). Der Grund
    // ist derselbe wie bei AnfragenBefehle.sendeStellen, nur spiegelbildlich: Dort lesen
    // ZWEI Spieler je eine Zeile, hier liest EINER eine Zeile, in der der Name eines
    // ANDEREN steht. Bei /tpaccept reist Anna und liest Berts Namen - wer Empfaenger und
    // Name vertauscht, laesst sie ihren eigenen lesen. Eine reine Zeilen-Methode allein
    // sieht den Empfaenger nicht; mit dem Sendeweg kann AufrufstelleTest 34p zwei
    // getrennte Mitschriften fuehren und festhalten, dass GENAU EINER liest.

    /**
     * Woran eine Reise scheitert - ohne ein einziges Wort.
     *
     * <p>Eine Aufzaehlung und nicht fuenf Rueckgaben von Components: {@link #pruefe}
     * entscheidet damit nur noch, WAS im Weg ist, und {@link #hindernisZeilen} allein
     * sagt es. Das ist dieselbe Trennung, mit der {@code Besitzbuch.Bescheid} und
     * {@code ParzellenBefehle.absageZeilen} arbeiten, und sie bringt denselben Zeugen
     * mit: Eine Probe kann ueber {@code values()} laufen und faengt damit einen
     * weggefallenen Zweig des {@code switch} ({@code SendewegTest} 33ac).
     *
     * <p>Fuenf Konstanten fuer fuenf Wachen, obwohl zwei der Saetze sich in genau einem
     * Wort unterscheiden ({@link #AUSSERHALB_DER_WELTHOEHE} gegen
     * {@link #AUSSERHALB_DER_WELTGRENZE}): Es sind zwei verschiedene Sachverhalte, und
     * ein gemeinsamer Satz mit einem Wortstueck liesse den Betreiber ihn faerben, aber
     * nicht umstellen - so entschieden im Javadoc von
     * {@link AnfragenSatz#ABLEHNEN_ABGELEHNT}.
     */
    enum Hindernis {
        /** Die Welt ist entladen. Der Satz sagt „nicht mehr" - sie WAR da. */
        WELT_NICHT_GELADEN,
        /** Der Spieler sitzt auf etwas, das nicht sein eigenes Stallpferd ist [R53]. */
        ZU_PFERD,
        /** Ueber oder unter der Welthoehe - EIN Satz fuer beide Richtungen. */
        AUSSERHALB_DER_WELTHOEHE,
        /** Jenseits der Weltgrenze. */
        AUSSERHALB_DER_WELTGRENZE,
        /** Am Zielort steht kein tragfaehiger Boden mehr mit Platz darueber. */
        KEIN_PLATZ_MEHR
    }

    /** {@link ReiseSatz#SCHON_DA} - nur aus der WELT-Fassung erreichbar. */
    static List<Component> schonDaZeilen(Sprache sprache, String ziel) {
        return sprache.bau(ReiseSatz.SCHON_DA, 1L, Einsatz.von("ziel", ziel));
    }

    /**
     * Am Erscheinungspunkt der Zielwelt ist kein Platz - ein BETREIBERFEHLER.
     *
     * <p>Nicht zu verwechseln mit {@link Hindernis#KEIN_PLATZ_MEHR}: Dort hat sich an
     * einem gewollten Ort etwas geaendert, hier taugt der Erscheinungspunkt einer ganzen
     * Welt nicht. Darum sagt dieser Satz „das kannst du nicht beheben", und darum steht
     * neben seinem Sendeort ein {@code protokoll.warning} mit dem Rat zu
     * {@code /setworldspawn} - die Diagnose bleibt im Programm.
     */
    static List<Component> keinPlatzAmErscheinungspunktZeilen(Sprache sprache,
                                                              String ziel) {
        return sprache.bau(ReiseSatz.KEIN_PLATZ_AM_ERSCHEINUNGSPUNKT, 1L,
                Einsatz.von("ziel", ziel));
    }

    /**
     * Der Satz zu einem {@link Hindernis} - EINE Stelle fuer ZWEI Sendeorte.
     *
     * <p>{@link #pruefe} laeuft zweimal, und beide Aufrufer schicken ihr Ergebnis hier
     * durch. Darum tragen die fuenf Saetze je GENAU EINEN Schluessel: Zehn waeren derselbe
     * Satz an zwei Orten, und keine Probe faende das - {@code GrenzeTest} 30 bliebe gruen,
     * weil beide benutzt wuerden.
     */
    static List<Component> hindernisZeilen(Sprache sprache, Hindernis hindernis) {
        return sprache.bau(switch (hindernis) {
            case WELT_NICHT_GELADEN -> ReiseSatz.HINDERNIS_WELT_NICHT_GELADEN;
            case ZU_PFERD -> ReiseSatz.HINDERNIS_ZU_PFERD;
            case AUSSERHALB_DER_WELTHOEHE ->
                    ReiseSatz.HINDERNIS_AUSSERHALB_DER_WELTHOEHE;
            case AUSSERHALB_DER_WELTGRENZE ->
                    ReiseSatz.HINDERNIS_AUSSERHALB_DER_WELTGRENZE;
            case KEIN_PLATZ_MEHR -> ReiseSatz.HINDERNIS_KEIN_PLATZ_MEHR;
        }, 1L, Einsatz.keine());
    }

    /**
     * Der Satz zu einer {@link Zutrittsregel.Absage} - die EINE Stelle.
     *
     * <p>{@code ziel} ist der Name, unter dem die Reise angetreten wurde - bei
     * {@code /tpa} also ein Spielername. Das ist Absicht: Wer Anna folgen will und
     * abgewiesen wird, soll "zu Anna" lesen und nicht den Schluessel der Welt, in
     * der sie gerade steht. Ist das Ziel die Welt selbst (Tor, {@code /warp}), ist
     * {@code ziel} schon ihr Anzeigename - das macht {@link #weltname} [37d].
     */
    static List<Component> zutrittZeilen(Sprache sprache,
                                        Zutrittsregel.Absage absage, String ziel) {
        return switch (absage.grund()) {
            // {welt} ist der Anzeigename der Welt [08.12.2026, Teil 8 M2] - fehlt er in
            // der Absage, das Reiseziel. Ohne {ziel} [37d]: Bei /warp und Tor ist das
            // Ziel die Welt selbst, und ihr Name stuende zweimal im Satz.
            case NUR_FUER_MITGLIEDER -> sprache.bau(
                    ReiseSatz.ZUTRITT_NUR_FUER_MITGLIEDER, 1L,
                    Einsatz.von("welt", absage.welt().isEmpty() ? ziel : absage.welt()));
            case RANG_ZU_NIEDRIG -> sprache.bau(
                    ReiseSatz.ZUTRITT_RANG_ZU_NIEDRIG, 1L,
                    Einsatz.von("ziel", ziel).mit("rang", absage.rang()));
        };
    }

    /** Keine Absage - die Reise laeuft danach weiter. Nur bei Weltwechsel MIT Tier. */
    static List<Component> leineReisstZeilen(Sprache sprache) {
        return sprache.bau(ReiseSatz.LEINE_REISST, 1L, Einsatz.keine());
    }

    /**
     * Was die Reise VOR der Wartezeit ueber das eigene Pferd sagt [R53] - keine Absage, die
     * Reise laeuft weiter. Zu Fuss und bei einem fremden Reittier nichts (dort spricht
     * {@link #hindernisZeilen}).
     *
     * @param welt wie die Zielwelt heisst - ihr Anzeigename, sonst ihr Schluessel; NICHT
     *             das Reiseziel, das bei {@code /tpaccept} ein Spielername ist
     */
    static List<Component> pferdZeilen(Sprache sprache, Mitreise plan, String welt) {
        return switch (plan) {
            case MITNEHMEN -> sprache.bau(ReiseSatz.PFERD_KOMMT_MIT, 1L, Einsatz.keine());
            case EINSTALLEN -> sprache.bau(ReiseSatz.PFERD_BLEIBT_IM_STALL, 1L,
                    Einsatz.von("welt", welt));
            case ZU_FUSS, ABLEHNEN -> List.of();
        };
    }

    /** Nach dem Sprung: Das Pferd kam nicht wieder und steht im Stall [R53]. */
    static List<Component> pferdImStallZeilen(Sprache sprache) {
        return sprache.bau(ReiseSatz.PFERD_IM_STALL, 1L, Einsatz.keine());
    }

    /** {@link ReiseSatz#KOSTEN_ZU_WENIG_GELD} - an den, der nicht zahlen kann. */
    static List<Component> zuWenigGeldZeilen(Sprache sprache, long preis, String ziel) {
        return sprache.bau(ReiseSatz.KOSTEN_ZU_WENIG_GELD, 1L,
                Einsatz.von("preis", sprache.betrag(preis)).mit("ziel", ziel));
    }

    /** {@link ReiseSatz#KOSTEN_ANDERER_ZAHLT_NICHT} - an jeden anderen Zahler. */
    static List<Component> andererZahltNichtZeilen(Sprache sprache, String wer) {
        return sprache.bau(ReiseSatz.KOSTEN_ANDERER_ZAHLT_NICHT, 1L,
                Einsatz.von("wer", wer));
    }

    /** {@link ReiseSatz#KOSTEN_BEZAHLT} - die Quittung nach dem Sprung. */
    static List<Component> bezahltZeilen(Sprache sprache, long preis) {
        return sprache.bau(ReiseSatz.KOSTEN_BEZAHLT, 1L,
                Einsatz.von("preis", sprache.betrag(preis)));
    }

    /** {@link ReiseSatz#KOSTEN_ERSTATTET} - der Teleport scheiterte, das Geld kommt zurueck. */
    static List<Component> erstattetZeilen(Sprache sprache, long preis) {
        return sprache.bau(ReiseSatz.KOSTEN_ERSTATTET, 1L,
                Einsatz.von("preis", sprache.betrag(preis)));
    }

    /** Der Server hat den Teleport abgelehnt - gesendet aus dem Rueckruf von teleportAsync. */
    static List<Component> nichtGeklapptZeilen(Sprache sprache, String ziel) {
        return sprache.bau(ReiseSatz.NICHT_GEKLAPPT, 1L, Einsatz.von("ziel", ziel));
    }

    /**
     * Die Abklingzeit, mit Einzahl und Mehrzahl.
     *
     * <p>Die Null kann hier nicht ankommen, und die Wache dafuer bleibt in
     * {@link #zuSchnellHintereinander}: Sie entscheidet dort nicht nur ueber den Satz,
     * sondern auch darueber, ob die Reise weiterlaeuft. Anders als bei
     * {@code ParzellenBefehle.zuSchnellZeilen} kann sie darum nicht mit in die reine
     * Methode wandern.
     */
    static List<Component> zuSchnellZeilen(Sprache sprache, long sekunden) {
        return sprache.bau(ReiseSatz.ABKLINGZEIT, sekunden,
                Einsatz.von("anzahl", String.valueOf(sekunden)));
    }

    // --- Die Sendewege: genau EIN Leser, und der reist ------------------------

    static void sendeSchonDa(Sprache sprache, Player spieler, String ziel) {
        schonDaZeilen(sprache, ziel).forEach(spieler::sendMessage);
    }

    static void sendeKeinPlatzAmErscheinungspunkt(Sprache sprache, Player spieler,
                                                  String ziel) {
        keinPlatzAmErscheinungspunktZeilen(sprache, ziel)
                .forEach(spieler::sendMessage);
    }

    static void sendeNichtGeklappt(Sprache sprache, Player spieler, String ziel) {
        nichtGeklapptZeilen(sprache, ziel).forEach(spieler::sendMessage);
    }

    /**
     * Die Absage "zu wenig Geld" - an ALLE Zahler, und jeder liest seine eigene Zeile:
     * der Knappe seinen Preis, jeder andere den Namen des Knappen.
     */
    static void sendeZuWenig(Sprache sprache, List<Anteil> anteile, Anteil knapp,
                             String ziel) {
        for (Anteil anteil : anteile) {
            if (anteil.equals(knapp)) {
                zuWenigGeldZeilen(sprache, knapp.betrag(), ziel)
                        .forEach(anteil.wer()::sendMessage);
            } else {
                andererZahltNichtZeilen(sprache, knapp.wer().getName())
                        .forEach(anteil.wer()::sendMessage);
            }
        }
    }
}
