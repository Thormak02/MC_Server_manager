package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.freimarken.kern.Preisstaffel;
import de.freimarken.kern.Wirtschaftsstand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.List;
import java.util.function.Consumer;
import net.kyori.adventure.audience.Audience;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.permissions.Permissible;

/**
 * Der Befehlsbaum von {@code /freimarken} - und die zwei Zweige, die ein Spieler liest.
 *
 * <p><b>Eine eigene Klasse seit dem 06.11.2026, und der Grund ist eine Probe.</b> Dieser
 * Baum war der letzte, der in {@link FreimarkenPlugin} selbst stand - alle sechs anderen
 * Befehlsgruppen haben laengst ihre eigene Klasse ({@code ParzellenBefehle},
 * {@code WarpBefehle}, {@code RueckwegBefehle}, {@code AnfragenBefehle},
 * {@code SpielzeitBefehle}). Solange er dort stand, liess er sich nicht TIPPEN: Ein
 * {@code JavaPlugin} prueft in seinem Konstruktor, ob es von einem
 * {@code ConfiguredPluginClassLoader} geladen wurde, und wirft sonst
 * {@code IllegalStateException} - im Bytecode nachgesehen, nicht vermutet. Damit war
 * {@code /freimarken} der einzige Befehl ohne Durchlaufprobe.
 *
 * <p><b>Was hier NICHT hereinzieht, ist der Betreibertext.</b> Die vier
 * Verwaltungszweige - {@code welt}, {@code vorgenerieren}, {@code neuladen} und
 * {@code parzelle} - lesen die laufende Welt, die Vorgenerierung und die
 * Einstellungsdatei; sie bleiben im Plugin und kommen als {@link Betreiberzweig}
 * beziehungsweise {@link Versetzung} herein. Diese Klasse kennt damit die WEICHE und die
 * zwei Spielerzweige, und sonst nichts. Dass der Betreibertext im Programm bleibt, ist
 * eine Entscheidung und steht so im Kopf der Sprachdatei.
 *
 * <p><b>Gebaut wird sie im Ereignis und nicht im {@code onEnable}:</b> Paper fragt den
 * Befehlsbaum erst im Lebenslauf-Ereignis {@code COMMANDS} ab, und bis dahin stehen alle
 * Felder des Plugins - auch {@code fluechtig}. Darum darf {@link Stand} ein Wert sein und
 * muss kein Lieferant sein.
 */
final class BundBefehle {

    /** Wer nachsehen und sich versetzen darf - nicht jeder Spieler. */
    static final String RECHT_VERWALTEN = "freimarken.verwalten";

    /**
     * Wer Geld von Hand buchen darf - ein EIGENES Recht.
     *
     * <p>Nicht {@link #RECHT_VERWALTEN}, und der Grund steht im Kommentar an
     * {@code neuladen}: Jene Zweige zeigen etwas oder tauschen Einstellwerte aus - "der
     * Befehl kann Werte austauschen, keine Buchung aendern". Dieser aendert eine Buchung,
     * und das ist der Unterschied, auf den sich jene Begruendung stuetzt. Wer Welten
     * anlegen soll, soll nicht zugleich Konten fuellen koennen.
     */
    static final String RECHT_GELD = "freimarken.geld";

    /**
     * Besitz umschreiben - ein eigenes Recht neben {@link #RECHT_GELD}.
     *
     * <p>Getrennt, weil es zwei verschiedene Schaeden sind: Eine falsche Buchung laesst
     * sich mit einer Gegenbuchung heilen, ein freigegebener Besitz nicht - die Stelle
     * ist wieder Bauland, und der Naechste nimmt sie.
     */
    static final String RECHT_BESITZ = "freimarken.besitz";

    /**
     * Bestellungen des Shops ohne Abo freischalten - nur fuer den MANAGER an der
     * Konsole [Plan 12b.7].
     *
     * <p>Ein eigenes Recht und nicht {@link #RECHT_GELD}: Jenes bucht eine Korrektur,
     * dieses schaltet eine BEZAHLTE Bestellung frei und legt Gutscheine an. Das Recht
     * allein reicht ausserdem nicht - der Zweig nimmt nur die Konsole an (siehe
     * {@link #nurKonsole}). Ein Operator im Spiel kann sich so keinen Gutschein
     * ausstellen, und die Freischaltung laeuft nur ueber den Weg, auf dem der Manager
     * die Zahlung vorher bestaetigt hat.
     */
    static final String RECHT_FREISCHALTUNG = "freimarken.freischaltung";

    /**
     * Spezialwerkzeuge von Hand geben oder ersetzen - OHNE Geld [08.12.2026, F5]. Ein eigenes
     * Recht (op): Es schreibt die Werkzeugablage, und das ist weder Verwalten noch Geld.
     */
    static final String RECHT_WERKZEUG = "freimarken.werkzeug.verwalten";

    /**
     * Was die Standzeile nennt - vier einfache Werte, ohne Server und ohne Plugin.
     *
     * @param version     der Stand des Plugins
     * @param javaFassung die Hauptnummer der Java-Ausgabe
     * @param minecraft   die Fassung des Servers
     * @param fluechtig   ob die Ablage den Neustart nicht uebersteht
     */
    record Stand(String version, String javaFassung, String minecraft,
                 boolean fluechtig) { }

    /**
     * Ein Zweig, der dem BETREIBER antwortet - sein Text bleibt im Programm.
     *
     * <p>{@code wer} ist der Name des Absenders; nur {@code neuladen} schreibt ihn ins
     * Protokoll, die anderen zwei lassen ihn liegen. Eine zweite Schnittstelle fuer die
     * zwei waere ein Unterschied ohne Unterschied.
     */
    interface Betreiberzweig {
        void tue(Audience empfaenger, String wer);
    }

    /** Der Zweig mit zwei Zahlen: {@code /freimarken parzelle <x> <z>}. */
    interface Versetzung {
        void tue(Audience empfaenger, int parzelleX, int parzelleZ);
    }

    /**
     * Der Team-Zweig {@code /freimarken boden <x> <z> [ok]} [11.12.2026, F37]: zieht den Weg
     * um eine Rasterzelle der Ablage nach; ohne ok nur die Vorschau. Eingehaengt ueber
     * {@link #bodenEinhaengen}; bis dahin "nicht bereit".
     */
    interface Bodenzweig {
        void tue(Audience empfaenger, String wer, int parzelleX, int parzelleZ, boolean ok);
    }

    /**
     * Der Team-Zweig {@code /freimarken spawner <wesen>} [13.12.2026, R49 Bahn D]: setzt in
     * einem Farmgebiet einen Server-Spawner der Wesenart auf den Block, auf den das Team
     * schaut. Der Befehl ist der RUECKFALL; ein Menue folgt. Eingehaengt ueber
     * {@link #spawnerEinhaengen}; bis dahin zeigt er die Benutzung.
     */
    interface Spawnerzweig {
        void tue(Audience empfaenger, String wesen);
    }

    /**
     * Der Team-Zweig {@code /freimarken werkzeug geben|ersetzen <spieler> <art>} [08.12.2026,
     * F5] - ohne Geld; {@code wer} gehoert in das Protokoll. Eingehaengt ueber
     * {@link #werkzeugEinhaengen}; bis dahin zeigt jede Form nur die Benutzung.
     */
    interface Werkzeugzweig {

        /** @param ersetzen {@code false}: geben (neue Zeile), {@code true}: ersetzen */
        void tue(Audience empfaenger, String wer, boolean ersetzen, String spieler,
                 String art);

        /** Die Benutzung - fuer jede unvollstaendige Form des Zweigs. */
        void hilfe(Audience empfaenger);
    }

    /**
     * Der Zweig, der Geld bucht: {@code /freimarken geld <spieler> <betrag>}.
     *
     * <p>ZWEI Methoden und kein Sonderwert fuer "Angaben fehlen": Ein {@code null} als
     * Name waere ein Zeichen, das der Aufgerufene erraten muss, und beim naechsten Zweig
     * erraet es jemand falsch.
     *
     * <p>{@code wer} ist der Name des Absenders. Er gehoert in das Protokoll und nicht in
     * die Antwort: Wer, wann, was - bei Geld ist das keine Formalie, sondern der
     * Unterschied zwischen "der Betreiber hat es korrigiert" und "mir fehlen 50.000
     * Mark".
     */
    interface Geldzweig {

        void tue(Audience empfaenger, String wer, String spieler, long betrag,
                 Betreibergeld.Waehrung waehrung);

        /** Die Benutzung - fuer jede unvollstaendige Form des Zweigs. */
        void hilfe(Audience empfaenger, Betreibergeld.Waehrung waehrung);
    }

    /**
     * Der Zweig, der Besitz umschreibt: {@code /freimarken besitz ...}.
     *
     * <p>DREI Methoden und kein Sonderwert fuer "Angaben fehlen" - dieselbe Bauart wie
     * {@link Geldzweig}, und aus demselben Grund: Ein {@code null} als Name waere ein
     * Zeichen, das der Aufgerufene erraten muss.
     *
     * <p>{@code wer} ist der Name des Absenders und gehoert in das Protokoll, nicht in
     * die Antwort. Bei Besitz ist das keine Formalie: Eine Parzelle, die ihren
     * Eigentuemer ohne Zeile im Protokoll wechselt, ist von einem Diebstahl nicht zu
     * unterscheiden.
     */
    interface Besitzzweig {

        void uebertrage(Audience empfaenger, String wer, int parzelleX, int parzelleZ,
                        String anName);

        void gibFrei(Audience empfaenger, String wer, int parzelleX, int parzelleZ);

        /** Die Benutzung - fuer jede unvollstaendige Form des Zweigs. */
        void hilfe(Audience empfaenger);
    }

    /**
     * Der Zweig, den der Manager nach der bestaetigten Zahlung sendet:
     * {@code /freimarken freischaltung gold|gutschein ...} [Plan 12b.7].
     *
     * <p>VIER Methoden, dieselbe Bauart wie {@link Geldzweig}: je Tat eine, die
     * Benutzung fuer jede unvollstaendige Form, und die Absage an jeden Absender, der
     * nicht die Konsole ist. {@code wer} ist der Name des Absenders und gehoert in das
     * Protokoll.
     */
    interface Freischaltzweig {

        void gold(Audience empfaenger, String wer, String bestellung, String spieler,
                  long goldmark);

        void gutschein(Audience empfaenger, String wer, String bestellung,
                       String codeHash, long goldmark);

        /** Die Benutzung - fuer jede unvollstaendige Form des Zweigs. */
        void hilfe(Audience empfaenger);

        /** Die Absage an jeden, der nicht die Konsole ist. */
        void nurKonsole(Audience empfaenger);
    }

    /**
     * Der Zweig der Mitgliedsrechte [08.12.2026, Teil 8 M1]:
     * {@code /freimarken mitglied setze <beleg> <uuid> <knoten> <bis>} - nur die Konsole,
     * gesendet vom Manager. Dieselbe Bauart wie {@link Freischaltzweig}; {@code wer} gehoert
     * in das Protokoll, auch bei der Absage an einen Spieler.
     *
     * <p>Eingehaengt wird er NACH dem Bau ueber {@link #mitgliedEinhaengen}; bis dahin
     * antwortet der Zweig "nicht bereit" (die Konsolenwache gilt trotzdem).
     */
    interface Mitgliedszweig {

        void setze(Audience empfaenger, String wer, String beleg, String spieler,
                   String knoten, long bis);

        /** Die Benutzung - fuer jede unvollstaendige Form des Zweigs. */
        void hilfe(Audience empfaenger);

        /** Die Absage an jeden, der nicht die Konsole ist - mit Protokollzeile. */
        void nurKonsole(Audience empfaenger, String wer);
    }

    /**
     * Der Rueckweg der Auskunft [19.12.2026, R56 Bahn J56, Entwurf 10.3]:
     * {@code freimarken ki-antwort <nummer> <nutzlast>} - nur die Konsole, gesendet vom
     * Manager. Eingehaengt ueber {@link #kiAntwortEinhaengen}; bis dahin "nicht bereit".
     *
     * <p><b>Fuer jeden anderen Absender gibt es den Zweig nicht</b> (requires auf
     * {@code ConsoleCommandSender}): Er antwortet wie ein unbekannter Befehl, auch einem
     * Operator - anders als Freischaltung und Mitglied, die einem Berechtigten im Spiel
     * sagen, warum es nicht geht. Hier gibt es im Spiel nichts zu erklaeren, und die
     * Nutzlast laege sonst als Vorschlag im Tab-Fenster offen.
     */
    interface KiAntwortzweig {

        /** Nummer und Nutzlast ROH - die Pruefung steht im Zweig. */
        void antworte(Audience empfaenger, String nummer, String nutzlast);

        /** Die Benutzung - fuer jede unvollstaendige Form des Zweigs. */
        void hilfe(Audience empfaenger);
    }

    /**
     * Die Nachricht an den Empfaenger eines Shop-Kaufs [24.12.2026]:
     * {@code freimarken geschenk <bestellung> <spieler-uuid> <nutzlast>}. Fuer jeden ausser
     * der Konsole gibt es den Zweig nicht, wie {@link KiAntwortzweig}. Eingehaengt ueber
     * {@link #geschenkEinhaengen}; bis dahin "nicht bereit".
     */
    interface Geschenkzweig {

        /** Alle drei Angaben ROH - die Pruefung steht im Zweig. */
        void nimm(Audience empfaenger, String bestellung, String spieler, String nutzlast);

        /** Die Benutzung - fuer jede unvollstaendige Form des Zweigs. */
        void hilfe(Audience empfaenger);
    }

    /**
     * Stand und Antwort zu einem Fehlerbericht [27.12.2026]:
     * {@code freimarken bugreport <nummer> <spieler-uuid> <nutzlast>}. Nur die Konsole, wie
     * {@link Geschenkzweig}; eingehaengt ueber {@link #fehlerEinhaengen}.
     */
    interface Fehlerzweig {

        void nimm(Audience empfaenger, long nummer, String spieler, String nutzlast);

        /** Die Benutzung - fuer jede unvollstaendige Form des Zweigs. */
        void hilfe(Audience empfaenger);
    }

    /** Das letzte darstellbare Ende einer DATETIME-Spalte, in Epochsekunden. */
    static final long MITGLIED_BIS_HOECHSTENS = 253402300799L;

    /**
     * Der Zweig, der Altfurt sichert: {@code /freimarken altfurt sichern}.
     *
     * <p>DREI Methoden, dieselbe Bauart wie {@link Geldzweig} und {@link Besitzzweig}:
     * Tun, Namen nennen, Benutzung zeigen. Die Namen werden GEFRAGT und nicht
     * hereingegeben, denn {@code /freimarken neuladen} kann sie aendern - eine Liste, die
     * beim Anmelden des Befehls einmal kopiert wurde, zeigte danach die alte.
     *
     * <p>{@code wer} gehoert in das Protokoll: Sichern ueberschreibt Dateien, und wer eine
     * Handarbeit verliert, soll in der Protokollzeile lesen koennen, wer sie ersetzt hat.
     */
    interface Altfurtzweig {

        /**
         * @param bau        der Name eines Baus, oder {@code null} fuer alle
         * @param bestaetigt ob eine VORHANDENE Datei ueberschrieben werden darf
         */
        void sichere(Audience empfaenger, String wer, String bau, boolean bestaetigt);

        /**
         * Die Namen der Bauten, die mit diesem Anfang beginnen.
         *
         * <p>GEFILTERT hereingegeben und nicht hier gefiltert: Brigadier filtert
         * {@code bauer.suggest} NICHT - wer alle Namen hineinlegt, sieht nach "zunf"
         * weiter beide. Die Regel liegt im Kern ({@code Namensvorschlag}).
         */
        List<String> namen(String angefangen);

        /** Die Benutzung - fuer jede unvollstaendige Form des Zweigs. */
        void hilfe(Audience empfaenger);
    }

    private final Sprache sprache;
    private final Stand stand;
    private final Wirtschaftsstand wirtschaft;
    private final LiteralArgumentBuilder<CommandSourceStack> spielzeit;

    /**
     * Der Zweig des Blockbuchs - ebenfalls als BAUER, dieselbe Bauart wie
     * {@link #spielzeit}.
     *
     * <p>Ein Zweig und kein eigener Befehl, aus demselben Grund: Plan 11.1 fuehrt eine
     * feste Liste von Befehlen, und {@code /blockbuch} steht nicht darunter.
     *
     * <p>Sein eigenes Recht steckt im Zweig, und es ist ausdruecklich NICHT
     * {@link #darfVerwalten()}: Das Blockbuch zu lesen ist eine Moderationsaufgabe, keine
     * Verwaltung. Wer es bekommen soll, soll nicht gleichzeitig Welten anlegen und
     * Spieler quer durch die Stadt versetzen koennen.
     */
    private final LiteralArgumentBuilder<CommandSourceStack> blockbuch;

    /** Der Zweig von {@code ChronikBefehle}, mit seinem Recht. */
    private final LiteralArgumentBuilder<CommandSourceStack> chronik;

    private final Betreiberzweig welt;
    private final Betreiberzweig vorgenerieren;
    private final Betreiberzweig neuladen;
    private final Betreiberzweig messstelle;
    private final Versetzung versetzung;
    private final Geldzweig geld;
    private final Besitzzweig besitz;
    private final Altfurtzweig altfurt;
    private final Freischaltzweig freischaltung;
    /** Der Werkzeugzweig [F5] - {@code null} bis zum Einhaengen. */
    private volatile Werkzeugzweig werkzeug;
    /** Der Mitgliedszweig - bis zum Einhaengen die Antwort "nicht bereit". */
    private volatile Mitgliedszweig mitglied = Mitgliedskonsole.NICHT_BEREIT;
    private final Betreiberzweig figuren;
    private final int von;
    private final int bis;

    /**
     * @param spielzeit der Zweig von {@code SpielzeitBefehle} als BAUER und nicht als
     *                  Knoten - so gibt jene Klasse ihn heraus; er haengt
     *                  hier und bekommt keinen eigenen Befehl (Plan 11.1)
     * @param blockbuch der Zweig von {@code BlockBefehle}, ebenso als Bauer
     * @param chronik   der Zweig von {@code ChronikBefehle}, ebenso
     * @param von       kleinste Parzellennummer, die {@code parzelle} annimmt
     * @param bis       groesste - die Grenzen kommen aus der Stadt und nicht aus einer
     *                  geratenen Zahl
     * @param figuren   {@code /freimarken figuren neu} - stellt die Dorfbewohner neu
     */
    BundBefehle(Sprache sprache, Stand stand, Wirtschaftsstand wirtschaft,
                LiteralArgumentBuilder<CommandSourceStack> spielzeit,
                LiteralArgumentBuilder<CommandSourceStack> blockbuch,
                LiteralArgumentBuilder<CommandSourceStack> chronik,
                Betreiberzweig welt,
                Betreiberzweig vorgenerieren, Betreiberzweig neuladen,
                Betreiberzweig messstelle, Versetzung versetzung, Geldzweig geld,
                Besitzzweig besitz, Altfurtzweig altfurt,
                Freischaltzweig freischaltung, int von, int bis, Betreiberzweig figuren) {
        this.blockbuch = blockbuch;
        this.chronik = chronik;
        this.sprache = sprache;
        this.boden = Bodennachzug.nichtBereit(() -> sprache);
        this.spawner = (an, wesen) -> spawnerHilfe(an);
        this.stand = stand;
        this.wirtschaft = wirtschaft;
        this.spielzeit = spielzeit;
        this.welt = welt;
        this.vorgenerieren = vorgenerieren;
        this.neuladen = neuladen;
        this.messstelle = messstelle;
        this.versetzung = versetzung;
        this.geld = geld;
        this.besitz = besitz;
        this.altfurt = altfurt;
        this.freischaltung = freischaltung;
        this.figuren = figuren;
        this.von = von;
        this.bis = bis;
    }

    /**
     * Haengt den Mitgliedszweig ein [08.12.2026, Teil 8 M1] - ein Setter, damit der
     * Konstruktor und alle seine Aufrufe unveraendert bleiben. {@code null} laesst den
     * Zweig "nicht bereit".
     *
     * @return dieselben Befehle, fuer den Aufruf am Ende des Baus
     */
    BundBefehle mitgliedEinhaengen(Mitgliedszweig zweig) {
        if (zweig != null) {
            this.mitglied = zweig;
        }
        return this;
    }

    /** Der Zweig {@code ki-antwort} [R56 J56] - bis zum Einhaengen "nicht bereit". */
    private volatile KiAntwortzweig kiAntwort = Kiauskunft.NICHT_BEREIT;

    /**
     * Haengt den Rueckweg der Auskunft ein [19.12.2026, R56 Bahn J56] - dieselbe Bauart wie
     * {@link #mitgliedEinhaengen}; {@code null} laesst den Zweig "nicht bereit".
     *
     * @return dieselben Befehle, fuer den Aufruf am Ende des Baus
     */
    BundBefehle kiAntwortEinhaengen(KiAntwortzweig zweig) {
        if (zweig != null) {
            this.kiAntwort = zweig;
        }
        return this;
    }

    /** Der Zweig {@code geschenk} - bis zum Einhaengen "nicht bereit". */
    private volatile Geschenkzweig geschenk = Geschenkbote.NICHT_BEREIT;

    /**
     * Haengt die Geschenknachricht ein - dieselbe Bauart wie {@link #kiAntwortEinhaengen}.
     *
     * @return dieselben Befehle, fuer den Aufruf am Ende des Baus
     */
    BundBefehle geschenkEinhaengen(Geschenkzweig zweig) {
        if (zweig != null) {
            this.geschenk = zweig;
        }
        return this;
    }

    /** Der Zweig {@code bugreport} - bis zum Einhaengen "nicht bereit". */
    private volatile Fehlerzweig fehlerzweig = Fehlerbote.NICHT_BEREIT;

    /** Haengt den Rueckweg der Fehlerberichte ein, wie {@link #geschenkEinhaengen}. */
    BundBefehle fehlerEinhaengen(Fehlerzweig zweig) {
        if (zweig != null) {
            this.fehlerzweig = zweig;
        }
        return this;
    }

    /** {@code /freimarken vorgaben} (zeigen) [F28] - bis zum Einhaengen "nicht bereit". */
    private volatile Betreiberzweig vorgabenZeigen = Vorgabeabgleich.NICHT_BEREIT;
    /** {@code /freimarken vorgaben ok} [F28] - bis zum Einhaengen "nicht bereit". */
    private volatile Betreiberzweig vorgabenOk = Vorgabeabgleich.NICHT_BEREIT;

    /**
     * Haengt die Zweige von {@code /freimarken vorgaben} ein [10.12.2026, F28] - dieselbe
     * Bauart wie {@link #mitgliedEinhaengen}; {@code null} laesst den Zweig "nicht bereit".
     *
     * @return dieselben Befehle, fuer den Aufruf am Ende des Baus
     */
    BundBefehle vorgabenEinhaengen(Betreiberzweig zeigen, Betreiberzweig ok) {
        if (zeigen != null) {
            this.vorgabenZeigen = zeigen;
        }
        if (ok != null) {
            this.vorgabenOk = ok;
        }
        return this;
    }

    /** {@code /freimarken spawner} [R49 D] - bis zum Einhaengen die Benutzung. */
    private volatile Spawnerzweig spawner;

    /**
     * Haengt den Zweig von {@code /freimarken spawner} ein [13.12.2026, R49 Bahn D] -
     * dieselbe Bauart wie {@link #bodenEinhaengen}; {@code null} laesst ihn bei der
     * Benutzung.
     *
     * @return dieselben Befehle, fuer den Aufruf am Ende des Baus
     */
    BundBefehle spawnerEinhaengen(Spawnerzweig zweig) {
        if (zweig != null) {
            this.spawner = zweig;
        }
        return this;
    }

    /** {@code /freimarken boden} [F37] - bis zum Einhaengen "nicht bereit". */
    private volatile Bodenzweig boden;

    /**
     * Haengt den Zweig von {@code /freimarken boden} ein [11.12.2026, F37] - dieselbe Bauart
     * wie {@link #vorgabenEinhaengen}; {@code null} laesst ihn "nicht bereit".
     *
     * @return dieselben Befehle, fuer den Aufruf am Ende des Baus
     */
    BundBefehle bodenEinhaengen(Bodenzweig zweig) {
        if (zweig != null) {
            this.boden = zweig;
        }
        return this;
    }

    /**
     * Haengt den Team-Zweig der Spezialwerkzeuge ein [08.12.2026, F5]; {@code null} laesst
     * ihn bei der Benutzung.
     *
     * @return dieselben Befehle, fuer den Aufruf am Ende des Baus
     */
    BundBefehle werkzeugEinhaengen(Werkzeugzweig zweig) {
        this.werkzeug = zweig;
        return this;
    }

    LiteralCommandNode<CommandSourceStack> freimarken() {
        return Commands.literal("freimarken")
                .executes(z -> {
                    zeigeStand(z.getSource().getSender());
                    return Command.SINGLE_SUCCESS;
                })
                .then(Commands.literal("preis")
                        .then(Commands.argument("besessen",
                                        IntegerArgumentType.integer(0, 64))
                                .executes(z -> {
                                    zeigePreis(z.getSource().getSender(),
                                            IntegerArgumentType.getInteger(z, "besessen"));
                                    return Command.SINGLE_SUCCESS;
                                })))
                // Rechte je Zweig: Stand und Preise sind fuer alle, Nachsehen und
                // Versetzen nicht. Ohne das hatte jeder Spieler einen kostenlosen Teleport
                // quer durch die Markstadt - und das unterlaeuft die Rangleiter, an der
                // Heimatpunkte und Warps spaeter haengen sollen, bevor sie gebaut ist.
                // Ein Zweig und kein eigener Befehl: Plan 11.1 fuehrt sechzehn Befehle, und
                // /spielzeit steht nicht darunter. Das eigene Recht steckt im Zweig.
                .then(spielzeit)
                // Das Blockbuch, mit eigenem Recht im Zweig - siehe das Feld. Es steht
                // hier und nicht bei den Verwaltungszweigen darunter, weil es eine
                // AUSKUNFT ist und nichts aendert: dieselbe Art Zweig wie /spielzeit,
                // nur fuer eine andere Frage.
                .then(blockbuch)
                .then(chronik)
                .then(Commands.literal("welt")
                        .requires(darfVerwalten())
                        .executes(z -> rufe(z, welt)))
                .then(Commands.literal("vorgenerieren")
                        .requires(darfVerwalten())
                        .executes(z -> rufe(z, vorgenerieren)))
                // Kein eigenes Recht: Plan 1544-1547 begruendet, warum es keinen zweiten
                // Ort fuer Rechte geben soll. Der Befehl kann Werte austauschen, keine
                // Buchung aendern - und wer die Datei nicht aendern kann, aendert damit
                // auch nichts.
                .then(Commands.literal("neuladen")
                        .requires(darfVerwalten())
                        .executes(z -> rufe(z, neuladen)))
                // VORGABEN BESTAETIGEN [10.12.2026, F28]: "Vorgabe geaendert" kommt bei
                // jedem Start wieder, bis ok die Ablage fortschreibt. Recht wie neuladen.
                // Die nackte Form ZEIGT nur - bestaetigt wird nie ohne das ok.
                .then(Commands.literal("vorgaben")
                        .requires(darfVerwalten())
                        .executes(z -> rufe(z, vorgabenZeigen))
                        .then(Commands.literal("ok")
                                .executes(z -> rufe(z, vorgabenOk))))
                // Die Messstelle aus Teil G: Sie ZEIGT und greift nicht ein, also ist der
                // Zweig eine Auskunft wie "welt". Beim Verwalter und nicht bei allen: Er
                // nennt, was jeder anwesende Spieler gerade tut, und das ist nichts, was
                // ein Mitspieler lesen soll.
                .then(Commands.literal("messstelle")
                        .requires(darfVerwalten())
                        .executes(z -> rufe(z, messstelle)))
                // DIE FARBPALETTE [11.12.2026, E37]: die acht Farbrollen der Sprachdatei
                // mit Wert und einer Probe in ihrer Farbe. Eine Auskunft wie messstelle,
                // mit demselben Recht; gezeigt wird die GELTENDE Tafel, nach einem
                // Neuladen also die neue.
                .then(Commands.literal("farben")
                        .requires(darfVerwalten())
                        .executes(z -> {
                            sprache.farbtafel().palette()
                                    .forEach(z.getSource().getSender()::sendMessage);
                            return Command.SINGLE_SUCCESS;
                        }))
                // DIE FIGUREN NEU STELLEN [07.12.2026, O1]: liest figuren: frisch aus der
                // Datei und stellt jeden Dorfbewohner neu. Beim Verwalter - er SETZT Wesen.
                .then(Commands.literal("figuren")
                        .requires(darfVerwalten())
                        .executes(z -> rufe(z, figuren))
                        .then(Commands.literal("neu")
                                .executes(z -> rufe(z, figuren))))
                // ALTFURT SICHERN: Der Gegenweg zum Bauen. Was von Hand im Quader steht,
                // wird in eine Datei geschrieben und beim naechsten Start gesetzt statt
                // gerechnet.
                //
                // Kein eigener Befehl: Plan 11.1 fuehrt eine feste Liste, und
                // /altfurt steht nicht darunter. Beim Verwalter, denn der Zweig
                // SCHREIBT - in den Ordner des Plugins.
                //
                // Jede unvollstaendige Form hat ihr eigenes .executes: Sonst endet
                // "/freimarken altfurt" in Brigadiers englischem "Unknown or incomplete
                // command", und der Betreiber sucht den Fehler bei sich.
                .then(Commands.literal("altfurt")
                        .requires(darfVerwalten())
                        .executes(z -> {
                            altfurt.hilfe(z.getSource().getSender());
                            return Command.SINGLE_SUCCESS;
                        })
                        .then(Commands.literal("sichern")
                                .executes(z -> sichere(z, null, false))
                                .then(Commands.argument("bau",
                                                StringArgumentType.word())
                                        .suggests((z, bauer) -> {
                                            altfurt.namen(bauer.getRemaining())
                                                    .forEach(bauer::suggest);
                                            return bauer.buildFuture();
                                        })
                                        .executes(z -> sichere(z,
                                                StringArgumentType.getString(z, "bau"),
                                                false))
                                        // BESTAETIGEN steht unter dem NAMEN und nicht
                                        // daneben: "alle ueberschreiben" ist der einzige
                                        // Schritt, den nichts heilt, und den soll
                                        // niemand in einem Befehl haben. Wer eine
                                        // vorhandene Datei ersetzen will, nennt sie.
                                        .then(Commands.literal("bestaetigen")
                                                .executes(z -> sichere(z,
                                                        StringArgumentType.getString(z,
                                                                "bau"), true))))))
                // GELD VON HAND, und mit einem EIGENEN Recht: Die vier Zweige darueber
                // zeigen etwas oder tauschen Einstellwerte aus; dieser aendert eine
                // Buchung. Drei .executes, eines je unvollstaendiger Form - sonst endet
                // "/freimarken geld" in Brigadiers englischem "Unknown or incomplete
                // command", und der Betreiber sucht den Fehler bei sich.
                .then(geldbaum(Betreibergeld.Waehrung.MARK, geld))
                // EIN EIGENES LITERAL und kein Waehrungswort neben <spieler>: Ein Literal
                // neben einem Wortargument konkurriert mit ihm und braucht eigene
                // .executes, sonst antwortet Brigadier englisch - dieselbe Falle, die der
                // Kommentar darueber schon nennt. So bleiben ausserdem der heutige
                // Befehl, der Manager-Pfad und das Muskelgedaechtnis unveraendert.
                .then(geldbaum(Betreibergeld.Waehrung.GOLDMARK, geld))
                .then(Commands.literal("besitz")
                        // EIGENES Recht, nicht freimarken.geld und nicht
                        // freimarken.verwalten: Welten anlegen, Konten fuellen und
                        // Besitz umschreiben sind drei Vollmachten. Wer eine braucht,
                        // soll nicht die anderen zwei dazubekommen.
                        .requires(quelle -> quelle.getSender()
                                .hasPermission(RECHT_BESITZ))
                        .executes(z -> {
                            besitz.hilfe(z.getSource().getSender());
                            return Command.SINGLE_SUCCESS;
                        })
                        .then(Commands.literal("uebertragen")
                                .executes(z -> {
                                    besitz.hilfe(z.getSource().getSender());
                                    return Command.SINGLE_SUCCESS;
                                })
                                .then(Commands.argument("x",
                                                IntegerArgumentType.integer(von, bis))
                                        .executes(z -> {
                                            besitz.hilfe(z.getSource().getSender());
                                            return Command.SINGLE_SUCCESS;
                                        })
                                        .then(Commands.argument("z",
                                                        IntegerArgumentType.integer(von,
                                                                bis))
                                                .executes(z -> {
                                                    besitz.hilfe(
                                                            z.getSource().getSender());
                                                    return Command.SINGLE_SUCCESS;
                                                })
                                                .then(Commands.argument("spieler",
                                                                StringArgumentType.word())
                                                        .executes(z -> {
                                                            besitz.uebertrage(
                                                                    z.getSource()
                                                                            .getSender(),
                                                                    z.getSource()
                                                                            .getSender()
                                                                            .getName(),
                                                                    IntegerArgumentType
                                                                            .getInteger(z,
                                                                                    "x"),
                                                                    IntegerArgumentType
                                                                            .getInteger(z,
                                                                                    "z"),
                                                                    StringArgumentType
                                                                            .getString(z,
                                                                                    "spieler"));
                                                            return Command.SINGLE_SUCCESS;
                                                        })))))
                        // Freigeben verlangt BESTAETIGEN: Es loescht Besitz ohne
                        // Rueckzahlung, und /parzelle aufgeben verlangt es aus demselben
                        // Grund. Ein Tippfehler in der Nummer traefe sonst die Parzelle
                        // eines Unbeteiligten.
                        .then(Commands.literal("freigeben")
                                .executes(z -> {
                                    besitz.hilfe(z.getSource().getSender());
                                    return Command.SINGLE_SUCCESS;
                                })
                                .then(Commands.argument("x",
                                                IntegerArgumentType.integer(von, bis))
                                        .executes(z -> {
                                            besitz.hilfe(z.getSource().getSender());
                                            return Command.SINGLE_SUCCESS;
                                        })
                                        .then(Commands.argument("z",
                                                        IntegerArgumentType.integer(von,
                                                                bis))
                                                .executes(z -> {
                                                    besitz.hilfe(
                                                            z.getSource().getSender());
                                                    return Command.SINGLE_SUCCESS;
                                                })
                                                .then(Commands.literal("bestaetigen")
                                                        .executes(z -> {
                                                            besitz.gibFrei(
                                                                    z.getSource()
                                                                            .getSender(),
                                                                    z.getSource()
                                                                            .getSender()
                                                                            .getName(),
                                                                    IntegerArgumentType
                                                                            .getInteger(z,
                                                                                    "x"),
                                                                    IntegerArgumentType
                                                                            .getInteger(z,
                                                                                    "z"));
                                                            return Command.SINGLE_SUCCESS;
                                                        }))))))
                // DIE FREISCHALTUNG DES SHOPS OHNE ABO [Plan 12b.7]: nur der Manager,
                // nur die Konsole. Jede unvollstaendige Form hat ihr eigenes .executes -
                // sonst bekaeme der Manager Brigadiers englische Zeile, die er nicht
                // liest. Bestellnummer, Kennung und Hash als word(): Keines davon traegt
                // ein Leerzeichen, und die Pruefung ihrer Form steht in Freischaltung.
                .then(Commands.literal("freischaltung")
                        .requires(quelle -> quelle.getSender()
                                .hasPermission(RECHT_FREISCHALTUNG))
                        .executes(z -> nurKonsole(z, freischaltung::hilfe))
                        .then(Commands.literal("gold")
                                .executes(z -> nurKonsole(z, freischaltung::hilfe))
                                .then(Commands.argument("bestellung",
                                                StringArgumentType.word())
                                        .executes(z -> nurKonsole(z,
                                                freischaltung::hilfe))
                                        .then(Commands.argument("spieler",
                                                        StringArgumentType.word())
                                                .executes(z -> nurKonsole(z,
                                                        freischaltung::hilfe))
                                                .then(Commands.argument("goldmark",
                                                                goldmarkArgument())
                                                        .executes(this::goldFreischalten)))))
                        .then(Commands.literal("gutschein")
                                .executes(z -> nurKonsole(z, freischaltung::hilfe))
                                .then(Commands.argument("bestellung",
                                                StringArgumentType.word())
                                        .executes(z -> nurKonsole(z,
                                                freischaltung::hilfe))
                                        .then(Commands.argument("hash",
                                                        StringArgumentType.word())
                                                .executes(z -> nurKonsole(z,
                                                        freischaltung::hilfe))
                                                .then(Commands.argument("goldmark",
                                                                goldmarkArgument())
                                                        .executes(this::gutscheinFreischalten))))))
                // DIE MITGLIEDSRECHTE [08.12.2026, Teil 8 M1]: nur der Manager, nur die
                // Konsole, dasselbe Recht wie die Freischaltung. Jede unvollstaendige Form
                // hat ihr eigenes .executes (Benutzung statt Brigadiers englischer Zeile).
                .then(Commands.literal("mitglied")
                        .requires(quelle -> quelle.getSender()
                                .hasPermission(RECHT_FREISCHALTUNG))
                        .executes(z -> nurKonsoleMitglied(z, an -> mitglied.hilfe(an)))
                        .then(Commands.literal("setze")
                                .executes(z -> nurKonsoleMitglied(z,
                                        an -> mitglied.hilfe(an)))
                                .then(Commands.argument("beleg", StringArgumentType.word())
                                        .executes(z -> nurKonsoleMitglied(z,
                                                an -> mitglied.hilfe(an)))
                                        .then(Commands.argument("uuid",
                                                        StringArgumentType.word())
                                                .executes(z -> nurKonsoleMitglied(z,
                                                        an -> mitglied.hilfe(an)))
                                                .then(Commands.argument("knoten",
                                                                StringArgumentType.word())
                                                        .executes(z -> nurKonsoleMitglied(z,
                                                                an -> mitglied.hilfe(an)))
                                                        .then(Commands.argument("bis",
                                                                        LongArgumentType.longArg(
                                                                                0L,
                                                                                MITGLIED_BIS_HOECHSTENS))
                                                                .executes(this::mitgliedSetzen)))))))
                // DER RUECKWEG DER AUSKUNFT [19.12.2026, R56 Bahn J56, Entwurf 10.3]: nur die
                // Konsole - fuer jeden anderen gibt es den Zweig nicht. Die Nutzlast als
                // greedyString und erst im Zweig geprueft: Brigadier zeigte bei einem
                // Fehler ein Stueck davon, und eine kaputte Nutzlast soll nur eine Zeile
                // ohne Inhalt ins Protokoll schreiben.
                .then(Commands.literal("ki-antwort")
                        .requires(quelle -> quelle.getSender() instanceof ConsoleCommandSender)
                        .executes(z -> kiAntwortHilfe(z))
                        .then(Commands.argument("nummer", StringArgumentType.word())
                                .executes(z -> kiAntwortHilfe(z))
                                .then(Commands.argument("nutzlast",
                                                StringArgumentType.greedyString())
                                        .executes(this::kiAntworten))))
                // DIE NACHRICHT ZUM SHOP-KAUF [24.12.2026]: nur die Konsole, und die Nutzlast
                // als greedyString aus demselben Grund wie bei ki-antwort.
                .then(Commands.literal("geschenk")
                        .requires(quelle -> quelle.getSender() instanceof ConsoleCommandSender)
                        .executes(z -> geschenkHilfe(z))
                        .then(Commands.argument("bestellung", StringArgumentType.word())
                                .executes(z -> geschenkHilfe(z))
                                .then(Commands.argument("spieler", StringArgumentType.word())
                                        .executes(z -> geschenkHilfe(z))
                                        .then(Commands.argument("nutzlast",
                                                        StringArgumentType.greedyString())
                                                .executes(this::geschenkNehmen)))))
                // DIE ANTWORT AUF EINEN FEHLERBERICHT [27.12.2026]: nur die Konsole, die
                // Nutzlast wie bei geschenk.
                .then(Commands.literal("bugreport")
                        .requires(quelle -> quelle.getSender() instanceof ConsoleCommandSender)
                        .executes(z -> fehlerHilfe(z))
                        .then(Commands.argument("nummer", LongArgumentType.longArg(1L))
                                .executes(z -> fehlerHilfe(z))
                                .then(Commands.argument("spieler", StringArgumentType.word())
                                        .executes(z -> fehlerHilfe(z))
                                        .then(Commands.argument("nutzlast",
                                                        StringArgumentType.greedyString())
                                                .executes(this::fehlerNehmen)))))
                // DER TEAM-WEG DER SPEZIALWERKZEUGE [08.12.2026, F5]: ohne Geld, eigenes
                // Recht. Jede unvollstaendige Form hat ihr eigenes .executes (Benutzung).
                .then(werkzeugbaum())
                .then(Commands.literal("parzelle")
                        .requires(darfVerwalten())
                        // Die Grenzen kommen aus der Stadt, nicht aus einer geratenen
                        // Zahl: mitteX(64) laege 3.085 Bloecke jenseits der Weltgrenze.
                        .then(Commands.argument("x",
                                        IntegerArgumentType.integer(von, bis))
                                .then(Commands.argument("z",
                                                IntegerArgumentType.integer(von, bis))
                                        .executes(z -> {
                                            versetzung.tue(z.getSource().getSender(),
                                                    IntegerArgumentType.getInteger(z, "x"),
                                                    IntegerArgumentType.getInteger(z, "z"));
                                            return Command.SINGLE_SUCCESS;
                                        }))))
                // DEN BODEN NACHZIEHEN [11.12.2026, F37]: nach einem abgebrochenen
                // Zurueckbau kennt die Ablage die Gruppe nicht mehr - hier zieht das Team
                // den Weg um eine Zelle nach. Ohne ok nur die Vorschau; jede
                // unvollstaendige Form hat ihr eigenes .executes (Benutzung).
                .then(Commands.literal("boden")
                        .requires(darfVerwalten())
                        .executes(z -> bodenHilfe(z))
                        .then(Commands.argument("x", IntegerArgumentType.integer(von, bis))
                                .executes(z -> bodenHilfe(z))
                                .then(Commands.argument("z",
                                                IntegerArgumentType.integer(von, bis))
                                        .executes(z -> rufeBoden(z, false))
                                        .then(Commands.literal("ok")
                                                .executes(z -> rufeBoden(z, true))))))
                // EINEN SERVER-SPAWNER SETZEN [13.12.2026, R49 Bahn D]: nur in einem Farmgebiet
                // (config.yml farmschutz.farmgebiete). Beim Verwalter, denn der Zweig SETZT
                // einen Block. Der Befehl ist der Rueckfall - ein Menue folgt. Jede
                // unvollstaendige Form hat ihr eigenes .executes (Benutzung).
                .then(Commands.literal("spawner")
                        .requires(darfVerwalten())
                        .executes(z -> rufeSpawner(z, null))
                        .then(Commands.argument("wesen", StringArgumentType.word())
                                .executes(z -> rufeSpawner(z,
                                        StringArgumentType.getString(z, "wesen")))))
                .build();
    }

    private int rufeBoden(com.mojang.brigadier.context.CommandContext<CommandSourceStack> z,
                          boolean ok) {
        boden.tue(z.getSource().getSender(), z.getSource().getSender().getName(),
                IntegerArgumentType.getInteger(z, "x"), IntegerArgumentType.getInteger(z, "z"),
                ok);
        return Command.SINGLE_SUCCESS;
    }

    private int bodenHilfe(
            com.mojang.brigadier.context.CommandContext<CommandSourceStack> z) {
        Bodennachzug.sende(z.getSource().getSender(), Bodennachzug.hilfeZeilen(sprache));
        return Command.SINGLE_SUCCESS;
    }

    /**
     * Der Geldzweig fuer eine Waehrung - EINMAL gebaut, zweimal angehaengt [23.11.2026].
     *
     * <p>Das Befehlswort und die Schranke kommen aus {@link Betreibergeld.Waehrung}: Es
     * ist ein Paar, und wer es an zwei Stellen fuehrt, laesst es auseinanderlaufen.
     *
     * <p>Dasselbe Recht fuer beide Waehrungen: {@code RECHT_GELD} ist die Vollmacht
     * "Konten fuellen". Die drei Rechte dieses Baums trennen Welten, Konten und Besitz -
     * nicht Waehrungen. Ein zweites Recht fuer dieselbe Vollmacht waere ein zweiter Ort
     * fuer dieselbe Regel.
     *
     * <p>Diese Methode SENDET nichts - sie baut nur den Baum. Was der Betreiber liest,
     * kommt aus dem {@link Geldzweig}, und darum bleibt die Zahl der Sendestellen in
     * dieser Klasse unveraendert.
     */
    private static LiteralArgumentBuilder<CommandSourceStack> geldbaum(
            Betreibergeld.Waehrung waehrung, Geldzweig geld) {
        return Commands.literal(waehrung.befehlswort())
                .requires(quelle -> quelle.getSender()
                        .hasPermission(RECHT_GELD))
                .executes(z -> {
                    geld.hilfe(z.getSource().getSender(), waehrung);
                    return Command.SINGLE_SUCCESS;
                })
                .then(Commands.argument("spieler", StringArgumentType.word())
                        .executes(z -> {
                            geld.hilfe(z.getSource().getSender(), waehrung);
                            return Command.SINGLE_SUCCESS;
                        })
                        .then(Commands.argument("betrag",
                                        LongArgumentType.longArg(
                                                -waehrung.hoechstens(),
                                                waehrung.hoechstens()))
                                .executes(z -> {
                                    geld.tue(z.getSource().getSender(),
                                            z.getSource().getSender().getName(),
                                            StringArgumentType.getString(z, "spieler"),
                                            LongArgumentType.getLong(z, "betrag"),
                                            waehrung);
                                    return Command.SINGLE_SUCCESS;
                                })));
    }

    /**
     * Die Wache der drei Verwaltungszweige - EINE Stelle und keine drei Abschriften.
     *
     * <p>Dreimal dieselbe Bedingung hingeschrieben waere dreimal die Gelegenheit, sie
     * beim naechsten Mal zu vergessen. {@code getSender} und nicht {@code getExecutor}:
     * Diese Zweige antworten dem Betreiber, und der sitzt auch auf der Konsole.
     */
    private static java.util.function.Predicate<CommandSourceStack> darfVerwalten() {
        return quelle -> quelle.getSender().hasPermission(RECHT_VERWALTEN);
    }

    /**
     * Die Wache des Freischaltzweigs: NUR die Konsole - EINE Stelle fuer alle Formen.
     *
     * <p>Im {@code .executes} und nicht im {@code requires}: Wer das Recht hat und im
     * Spiel tippt, soll LESEN, warum es nicht geht, statt Brigadiers "unbekannter
     * Befehl". Das {@code requires} fragt das Recht; diese Stelle fragt den Absender, und
     * jede Form des Zweigs - auch die Benutzung - geht durch sie.
     */
    private int nurKonsole(
            com.mojang.brigadier.context.CommandContext<CommandSourceStack> z,
            Consumer<CommandSender> tat) {
        CommandSender absender = z.getSource().getSender();
        if (absender instanceof ConsoleCommandSender) {
            tat.accept(absender);
        } else {
            freischaltung.nurKonsole(absender);
        }
        return Command.SINGLE_SUCCESS;
    }

    /**
     * Die Goldmark einer Freischaltung - dieselben Grenzen wie {@code goldgeld}, ab 1.
     *
     * <p>Nach unten 1 und nicht 0: Eine Freischaltung ueber nichts ist keine. Nach oben
     * die Schranke aus {@link Betreibergeld#HOECHSTENS_GOLD} - ein Tippfehler mit drei
     * Nullen zu viel kommt so gar nicht erst bei der Regel an.
     */
    private static LongArgumentType goldmarkArgument() {
        return LongArgumentType.longArg(1L, Betreibergeld.HOECHSTENS_GOLD);
    }

    /** {@code freischaltung gold <bestellung> <spieler> <goldmark>} - nur die Konsole. */
    private int goldFreischalten(
            com.mojang.brigadier.context.CommandContext<CommandSourceStack> z) {
        return nurKonsole(z, an -> freischaltung.gold(an, an.getName(),
                StringArgumentType.getString(z, "bestellung"),
                StringArgumentType.getString(z, "spieler"),
                LongArgumentType.getLong(z, "goldmark")));
    }

    /** {@code freischaltung gutschein <bestellung> <hash> <goldmark>} - nur die Konsole. */
    private int gutscheinFreischalten(
            com.mojang.brigadier.context.CommandContext<CommandSourceStack> z) {
        return nurKonsole(z, an -> freischaltung.gutschein(an, an.getName(),
                StringArgumentType.getString(z, "bestellung"),
                StringArgumentType.getString(z, "hash"),
                LongArgumentType.getLong(z, "goldmark")));
    }

    /**
     * Die Wache des Mitgliedszweigs: NUR die Konsole - wie {@link #nurKonsole}, aber mit
     * der Absage und Protokollzeile des Mitgliedszweigs.
     */
    private int nurKonsoleMitglied(
            com.mojang.brigadier.context.CommandContext<CommandSourceStack> z,
            Consumer<CommandSender> tat) {
        CommandSender absender = z.getSource().getSender();
        if (absender instanceof ConsoleCommandSender) {
            tat.accept(absender);
        } else {
            mitglied.nurKonsole(absender, absender.getName());
        }
        return Command.SINGLE_SUCCESS;
    }

    /** {@code mitglied setze <beleg> <uuid> <knoten> <bis>} - nur die Konsole. */
    private int mitgliedSetzen(
            com.mojang.brigadier.context.CommandContext<CommandSourceStack> z) {
        return nurKonsoleMitglied(z, an -> mitglied.setze(an, an.getName(),
                StringArgumentType.getString(z, "beleg"),
                StringArgumentType.getString(z, "uuid"),
                StringArgumentType.getString(z, "knoten"),
                LongArgumentType.getLong(z, "bis")));
    }

    /** {@code ki-antwort} ohne Nutzlast - die Benutzung (nur die Konsole kommt hierher). */
    private int kiAntwortHilfe(
            com.mojang.brigadier.context.CommandContext<CommandSourceStack> z) {
        kiAntwort.hilfe(z.getSource().getSender());
        return Command.SINGLE_SUCCESS;
    }

    /** {@code ki-antwort <nummer> <nutzlast>} - nur die Konsole (requires am Literal). */
    private int kiAntworten(
            com.mojang.brigadier.context.CommandContext<CommandSourceStack> z) {
        kiAntwort.antworte(z.getSource().getSender(),
                StringArgumentType.getString(z, "nummer"),
                StringArgumentType.getString(z, "nutzlast"));
        return Command.SINGLE_SUCCESS;
    }

    /** {@code geschenk} ohne Nutzlast - die Benutzung (nur die Konsole kommt hierher). */
    private int geschenkHilfe(
            com.mojang.brigadier.context.CommandContext<CommandSourceStack> z) {
        geschenk.hilfe(z.getSource().getSender());
        return Command.SINGLE_SUCCESS;
    }

    /** {@code geschenk <bestellung> <spieler> <nutzlast>} - nur die Konsole (requires). */
    private int geschenkNehmen(
            com.mojang.brigadier.context.CommandContext<CommandSourceStack> z) {
        geschenk.nimm(z.getSource().getSender(),
                StringArgumentType.getString(z, "bestellung"),
                StringArgumentType.getString(z, "spieler"),
                StringArgumentType.getString(z, "nutzlast"));
        return Command.SINGLE_SUCCESS;
    }

    /** {@code bugreport} unvollstaendig - die Benutzung. */
    private int fehlerHilfe(
            com.mojang.brigadier.context.CommandContext<CommandSourceStack> z) {
        fehlerzweig.hilfe(z.getSource().getSender());
        return Command.SINGLE_SUCCESS;
    }

    /** {@code bugreport <nummer> <spieler> <nutzlast>} - nur die Konsole (requires). */
    private int fehlerNehmen(
            com.mojang.brigadier.context.CommandContext<CommandSourceStack> z) {
        fehlerzweig.nimm(z.getSource().getSender(), LongArgumentType.getLong(z, "nummer"),
                StringArgumentType.getString(z, "spieler"),
                StringArgumentType.getString(z, "nutzlast"));
        return Command.SINGLE_SUCCESS;
    }

    /** {@code werkzeug geben|ersetzen <spieler> <art>} - Recht {@link #RECHT_WERKZEUG}. */
    private LiteralArgumentBuilder<CommandSourceStack> werkzeugbaum() {
        return Commands.literal("werkzeug")
                .requires(quelle -> quelle.getSender().hasPermission(RECHT_WERKZEUG))
                .executes(this::werkzeugHilfe)
                .then(werkzeugtat("geben", false))
                .then(werkzeugtat("ersetzen", true));
    }

    private LiteralArgumentBuilder<CommandSourceStack> werkzeugtat(String wort,
                                                                    boolean ersetzen) {
        return Commands.literal(wort)
                .executes(this::werkzeugHilfe)
                .then(Commands.argument("spieler", StringArgumentType.word())
                        .executes(this::werkzeugHilfe)
                        .then(Commands.argument("art", StringArgumentType.word())
                                .executes(z -> werkzeugTun(z, ersetzen))));
    }

    private int werkzeugHilfe(
            com.mojang.brigadier.context.CommandContext<CommandSourceStack> z) {
        Werkzeugzweig zweig = werkzeug;
        if (zweig != null) {
            zweig.hilfe(z.getSource().getSender());
        }
        return Command.SINGLE_SUCCESS;
    }

    private int werkzeugTun(com.mojang.brigadier.context.CommandContext<CommandSourceStack> z,
                            boolean ersetzen) {
        Werkzeugzweig zweig = werkzeug;
        if (zweig != null) {
            CommandSender an = z.getSource().getSender();
            zweig.tue(an, an.getName(), ersetzen, StringArgumentType.getString(z, "spieler"),
                    StringArgumentType.getString(z, "art"));
        }
        return Command.SINGLE_SUCCESS;
    }

    /** Ruft den Altfurtzweig - alle Formen gehen durch diese eine Stelle. */
    private int sichere(com.mojang.brigadier.context.CommandContext<CommandSourceStack> z,
                        String bau, boolean bestaetigt) {
        altfurt.sichere(z.getSource().getSender(), z.getSource().getSender().getName(),
                bau, bestaetigt);
        return Command.SINGLE_SUCCESS;
    }

    /** Ruft einen Betreiberzweig mit Empfaenger und Namen - die drei tun dasselbe. */
    private static int rufe(com.mojang.brigadier.context.CommandContext<CommandSourceStack> z,
                            Betreiberzweig zweig) {
        zweig.tue(z.getSource().getSender(), z.getSource().getSender().getName());
        return Command.SINGLE_SUCCESS;
    }

    /**
     * Die Antwort auf das nackte {@code /freimarken} - gebaut in {@link Bundtext}.
     *
     * <p>Seit Bauschritt 7 stehen die Worte unter {@code stand} in
     * {@code sprache-vorlage.yml}, und hier wird nur noch gesendet. WELCHE der zwei
     * Ablagezeilen kommt und ob die Verwaltungszeile dazugehoert, entscheidet die Naht
     * an den zwei Wahrheitswerten - und dort prueft {@code SendewegTest} jede Lage als
     * Bild, ohne Server.
     */
    private void zeigeStand(Audience empfaenger) {
        Bundtext.standZeilen(sprache, stand.version(), stand.javaFassung(),
                        stand.minecraft(), stand.fluechtig(),
                        empfaenger instanceof Permissible darf
                                && darf.hasPermission(RECHT_VERWALTEN))
                .forEach(empfaenger::sendMessage);
    }

    /**
     * Was die naechste Parzelle kostet - gebaut in {@link Bundtext}.
     *
     * <p>Die Staffel kommt bei JEDEM Aufruf frisch aus den Wirtschaftswerten und nicht
     * aus einem Feld: {@code /freimarken neuladen} tauscht sie aus, und ein gemerkter
     * Stand nannte danach die alten Preise. Die zwei Zahlen gehen als nackte
     * {@code long} in die Naht, und das Geldwort holt sie bei {@link Sprache#betrag}.
     */
    private void zeigePreis(Audience empfaenger, int besessen) {
        Preisstaffel preise = wirtschaft.werte().preise();
        Bundtext.preisZeilen(sprache, besessen, preise.preisFuerNaechste(besessen),
                        preise.gesamtpreisFuer(besessen))
                .forEach(empfaenger::sendMessage);
    }

    private int rufeSpawner(
            com.mojang.brigadier.context.CommandContext<CommandSourceStack> z, String wesen) {
        Spawnerzweig zweig = spawner;
        if (wesen == null) {
            spawnerHilfe(z.getSource().getSender());
        } else {
            zweig.tue(z.getSource().getSender(), wesen);
        }
        return Command.SINGLE_SUCCESS;
    }

    /** Die Benutzung von {@code /freimarken spawner} - die EINE Sendestelle dafuer. */
    private void spawnerHilfe(Audience an) {
        sprache.sende(an, FarmwesenSatz.BEFEHL_HILFE, Einsatz.keine());
    }
}
